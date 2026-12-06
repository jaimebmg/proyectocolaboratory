package app.irremote.universal.data

import app.irremote.core.update.UpdateChecker
import app.irremote.core.update.UpdateError
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class UpdateException(val error: UpdateError, detail: String = "") : Exception(detail)

/**
 * Minimal HTTPS client for the in-app updater (no third-party dependency). Only used when the
 * user taps "Check for updates" / "Download and install". Blocking: call from Dispatchers.IO.
 */
object UpdateNetwork {
    private const val USER_AGENT = "IR-Remote-Universal-Updater"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_TEXT_BYTES = 2L * 1024 * 1024

    fun fetchReleasesJson(): String {
        // The API URL is fixed and never redirected (api.github.com is not in the download allow-list).
        val conn = open(UpdateChecker.RELEASES_URL, "application/vnd.github+json", followRedirects = false)
        try {
            return readText(conn)
        } finally {
            conn.disconnect()
        }
    }

    fun fetchSmallText(url: String): String {
        val conn = openFollowing(url, "text/plain")
        try {
            return readText(conn)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Downloads [url] into [dest] (written as `dest.part` first), enforcing [maxBytes], and returns
     * the lower-case hex SHA-256 of the received bytes. Cooperative cancellation between chunks.
     */
    suspend fun download(
        url: String,
        dest: File,
        maxBytes: Long,
        onProgress: (done: Long, total: Long) -> Unit,
    ): String {
        val part = File(dest.parentFile, dest.name + ".part")
        part.parentFile?.mkdirs()
        part.delete()
        val conn = openFollowing(url, "application/octet-stream")
        try {
            val total = conn.contentLengthLong
            if (total > maxBytes) throw UpdateException(UpdateError.TOO_LARGE)
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > maxBytes) throw UpdateException(UpdateError.TOO_LARGE)
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                        onProgress(done, total)
                    }
                }
            }
            if (total > 0 && done != total) throw UpdateException(UpdateError.IO_ERROR, "truncated")
            dest.delete()
            if (!part.renameTo(dest)) throw UpdateException(UpdateError.IO_ERROR, "rename")
            return digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Throwable) {
            part.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, accept: String, followRedirects: Boolean): HttpURLConnection {
        if (!url.startsWith("https://")) throw UpdateException(UpdateError.UNTRUSTED_URL)
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = followRedirects
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", accept)
        return conn
    }

    /** Follows redirects by hand so that every hop is checked against the trusted-host list. */
    private fun openFollowing(startUrl: String, accept: String): HttpURLConnection {
        var url = startUrl
        repeat(MAX_REDIRECTS + 1) {
            if (!UpdateChecker.isTrustedDownloadUrl(url)) throw UpdateException(UpdateError.UNTRUSTED_URL, url)
            val conn = open(url, accept, followRedirects = false)
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                conn.disconnect()
                throw e
            }
            when (code) {
                200 -> return conn
                301, 302, 303, 307, 308 -> {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc.isNullOrBlank()) throw UpdateException(UpdateError.HTTP_ERROR, "redirect")
                    url = URL(URL(url), loc).toString()
                }
                else -> {
                    conn.disconnect()
                    throw UpdateException(UpdateChecker.errorForHttpStatus(code), "HTTP $code")
                }
            }
        }
        throw UpdateException(UpdateError.HTTP_ERROR, "too many redirects")
    }

    private fun readText(conn: HttpURLConnection): String {
        val code = conn.responseCode
        if (code != 200) throw UpdateException(UpdateChecker.errorForHttpStatus(code), "HTTP $code")
        val len = conn.contentLengthLong
        if (len > MAX_TEXT_BYTES) throw UpdateException(UpdateError.BAD_RESPONSE, "too large")
        val bytes = conn.inputStream.use { it.readNBytesCapped(MAX_TEXT_BYTES) }
        return String(bytes, Charsets.UTF_8)
    }

    private fun java.io.InputStream.readNBytesCapped(max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = read(buf)
            if (n < 0) break
            total += n
            if (total > max) throw UpdateException(UpdateError.BAD_RESPONSE, "too large")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
