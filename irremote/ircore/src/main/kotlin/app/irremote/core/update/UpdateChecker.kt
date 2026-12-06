package app.irremote.core.update

import app.irremote.core.json.Json

/** Everything the app needs to offer (and verify) one downloadable release. */
data class ReleaseInfo(
    val tag: String,
    val versionName: String,
    val versionCode: Int,
    val notes: String,
    val apkUrl: String,
    /** Size in bytes reported by GitHub for the APK asset (0 when unknown). */
    val sizeBytes: Long,
    /** Lower-case hex SHA-256 when it could be read from the release body or the asset digest. */
    val sha256: String?,
    /** URL of the `IR-Remote-Universal.apk.sha256` asset, used when [sha256] is null. */
    val sha256Url: String?,
    val prerelease: Boolean,
)

enum class UpdateError {
    /** The body is not JSON, or not the expected GitHub shape. */
    BAD_RESPONSE,
    /** HTTP 403/429 from the GitHub API (anonymous rate limit). */
    RATE_LIMITED,
    /** Other HTTP failure (404, 5xx...). */
    HTTP_ERROR,
    /** No connectivity / DNS / timeout. */
    NO_NETWORK,
    /** The newest release has no installable APK, or its URL is not trusted. */
    NO_APK,
    /** Download problems (app side). */
    TOO_LARGE,
    UNTRUSTED_URL,
    NO_SHA,
    HASH_MISMATCH,
    IO_ERROR,
}

sealed class UpdateCheck {
    data class Available(val release: ReleaseInfo) : UpdateCheck()

    /** [latestVersionCode] is null when no `irremote-v*` release exists at all. */
    data class UpToDate(val latestVersionCode: Int?) : UpdateCheck()

    data class Failed(val error: UpdateError, val detail: String = "") : UpdateCheck()
}

/**
 * Pure (no Android, no network) logic of the in-app updater: parses the JSON returned by
 * `GET /repos/jaimebmg/proyectocolaboratory/releases?per_page=20`, picks the newest
 * `irremote-v*` release and compares its versionCode with the installed one.
 */
object UpdateChecker {
    const val RELEASES_URL = "https://api.github.com/repos/jaimebmg/proyectocolaboratory/releases?per_page=20"
    const val TAG_PREFIX = "irremote-v"
    const val APK_ASSET_NAME = "IR-Remote-Universal.apk"
    const val SHA_ASSET_NAME = "IR-Remote-Universal.apk.sha256"
    const val MAX_APK_BYTES: Long = 100L * 1024 * 1024
    const val MAX_NOTES_CHARS = 2000
    private const val REPO_PATH_PREFIX = "/jaimebmg/proyectocolaboratory/"

    private val versionCodeLine = Regex("""(?im)^[ \t]*versionCode[ \t]*:[ \t]*(\d{1,9})[ \t]*$""")
    private val shaLine = Regex("""(?im)^[ \t]*sha-?256[ \t]*:[ \t]*([0-9a-f]{64})[ \t]*$""")
    private val tagVersionCode = Regex("""^irremote-v\d+\.\d+\.(\d{1,9})$""")
    private val hex64 = Regex("""^[0-9a-f]{64}$""")

    fun errorForHttpStatus(status: Int): UpdateError =
        if (status == 403 || status == 429) UpdateError.RATE_LIMITED else UpdateError.HTTP_ERROR

    /** Hosts GitHub serves release assets from (exact match; user-content hosts such as raw./gist. are NOT trusted). */
    private val cdnHosts = setOf(
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )
    private val hostChars = Regex("""^[a-z0-9.-]+$""")

    /** True only for https URLs on GitHub hosts (repo release downloads and their CDN). */
    fun isTrustedDownloadUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val rest = url.removePrefix("https://")
        val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (end < 0) rest else rest.substring(0, end)
        val path = if (end < 0) "" else rest.substring(end)
        if (authority.isEmpty() || '@' in authority || ':' in authority) return false
        val host = authority.lowercase()
        if (!hostChars.matches(host)) return false
        return when {
            host == "github.com" ->
                path.startsWith(REPO_PATH_PREFIX) && !path.contains("..") &&
                    !path.contains("%2e", ignoreCase = true) && !path.contains('\\')
            host in cdnHosts -> true
            else -> false
        }
    }

    fun extractVersionCode(tag: String, body: String): Int? {
        versionCodeLine.find(body)?.groupValues?.get(1)?.toIntOrNull()?.let { if (it > 0) return it }
        return tagVersionCode.find(tag)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    fun check(json: String, installedVersionCode: Int): UpdateCheck {
        val root = try {
            Json.parse(json)
        } catch (e: Exception) {
            return UpdateCheck.Failed(UpdateError.BAD_RESPONSE, e.message ?: "")
        }
        if (root !is List<*>) return UpdateCheck.Failed(UpdateError.BAD_RESPONSE, "not an array")

        var best: Candidate? = null
        for (item in root) {
            val c = candidate(item) ?: continue
            if (best == null || c.versionCode > best.versionCode) best = c
        }
        val newest = best ?: return UpdateCheck.UpToDate(null)
        if (newest.versionCode <= installedVersionCode) return UpdateCheck.UpToDate(newest.versionCode)
        val info = newest.info ?: return UpdateCheck.Failed(UpdateError.NO_APK, newest.tag)
        return UpdateCheck.Available(info)
    }

    private class Candidate(val tag: String, val versionCode: Int, val info: ReleaseInfo?)

    private fun candidate(item: Any?): Candidate? {
        val rel = item as? Map<*, *> ?: return null
        if (rel["draft"] == true) return null
        val tag = rel["tag_name"] as? String ?: return null
        if (!tag.startsWith(TAG_PREFIX)) return null
        val body = rel["body"] as? String ?: ""
        val code = extractVersionCode(tag, body) ?: return null

        val assets = (rel["assets"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val apk = assets.firstOrNull { it["name"] == APK_ASSET_NAME }
        val url = apk?.get("browser_download_url") as? String
        val size = (apk?.get("size") as? Number)?.toLong() ?: 0L
        val valid = apk != null && url != null && isTrustedDownloadUrl(url) && size <= MAX_APK_BYTES
        if (!valid) return Candidate(tag, code, null)

        val digest = (apk?.get("digest") as? String)?.lowercase()?.removePrefix("sha256:")?.takeIf { hex64.matches(it) }
        val sha = shaLine.find(body)?.groupValues?.get(1)?.lowercase() ?: digest
        val shaUrl = assets.firstOrNull { it["name"] == SHA_ASSET_NAME }
            ?.get("browser_download_url")?.let { it as? String }?.takeIf { isTrustedDownloadUrl(it) }

        val name = tag.removePrefix(TAG_PREFIX)
        return Candidate(
            tag, code,
            ReleaseInfo(
                tag = tag, versionName = name, versionCode = code, notes = cleanNotes(body),
                apkUrl = url!!, sizeBytes = size, sha256 = sha, sha256Url = shaUrl,
                prerelease = rel["prerelease"] == true,
            ),
        )
    }

    /** Release notes without the machine-readable lines, trimmed and length-capped. */
    internal fun cleanNotes(body: String): String =
        body.lines()
            .filterNot { versionCodeLine.matches(it) || shaLine.matches(it) }
            .joinToString("\n").trim().take(MAX_NOTES_CHARS)

    /** Parses the content of the `.sha256` asset ("<hex>  filename" or just "<hex>"). */
    fun parseSha256File(text: String): String? {
        val token = text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase() ?: return null
        return token.takeIf { hex64.matches(it) }
    }
}
