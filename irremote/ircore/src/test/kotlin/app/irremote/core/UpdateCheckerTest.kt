package app.irremote.core

import app.irremote.core.update.UpdateCheck
import app.irremote.core.update.UpdateChecker
import app.irremote.core.update.UpdateError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateCheckerTest {
    private val sha = "a".repeat(64)
    private val base = "https://github.com/jaimebmg/proyectocolaboratory/releases/download"

    private fun release(
        tag: String,
        body: String = "",
        assets: String? = null,
        prerelease: Boolean = true,
        draft: Boolean = false,
    ): String {
        val a = assets ?: """[
          {"name":"IR-Remote-Universal.apk","size":5000000,"browser_download_url":"$base/$tag/IR-Remote-Universal.apk"},
          {"name":"IR-Remote-Universal.apk.sha256","size":100,"browser_download_url":"$base/$tag/IR-Remote-Universal.apk.sha256"}
        ]"""
        val b = Regex("[\\\\\"]").replace(body) { "\\" + it.value }.replace("\n", "\\n")
        return """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"body":"$b","assets":$a}"""
    }

    private fun list(vararg r: String) = "[" + r.joinToString(",") + "]"

    @Test fun newerReleaseIsOffered() {
        val json = list(release("irremote-v1.0.120", "Cambios\nversionCode: 120\nsha256: $sha"))
        val r = UpdateChecker.check(json, 110)
        val info = assertIs<UpdateCheck.Available>(r).release
        assertEquals(120, info.versionCode)
        assertEquals("1.0.120", info.versionName)
        assertEquals(sha, info.sha256)
        assertEquals("Cambios", info.notes)
        assertEquals(5000000L, info.sizeBytes)
        assertTrue(info.apkUrl.endsWith("IR-Remote-Universal.apk"))
        assertTrue(info.sha256Url!!.endsWith(".sha256"))
    }

    @Test fun equalOrLowerIsUpToDate() {
        val json = list(release("irremote-v1.0.120", "versionCode: 120"))
        assertEquals(UpdateCheck.UpToDate(120), UpdateChecker.check(json, 120))
        assertEquals(UpdateCheck.UpToDate(120), UpdateChecker.check(json, 500))
    }

    @Test fun highestVersionCodeWinsRegardlessOfOrder() {
        val json = list(
            release("irremote-v1.0.101", "versionCode: 101"),
            release("irremote-v1.0.130", "versionCode: 130"),
            release("irremote-v1.0.125", "versionCode: 125"),
        )
        assertEquals(130, assertIs<UpdateCheck.Available>(UpdateChecker.check(json, 1)).release.versionCode)
    }

    @Test fun versionCodeFallsBackToTag() {
        val json = list(release("irremote-v1.0.150", "sin linea parseable"))
        assertEquals(150, assertIs<UpdateCheck.Available>(UpdateChecker.check(json, 1)).release.versionCode)
    }

    @Test fun bodyVersionCodeBeatsTag() {
        val json = list(release("irremote-v1.0.150", "versionCode: 200"))
        assertEquals(200, assertIs<UpdateCheck.Available>(UpdateChecker.check(json, 1)).release.versionCode)
    }

    @Test fun otherProjectsAndDraftsAreIgnored() {
        val json = list(
            release("v9.9.9", "versionCode: 999"),
            release("other-app-v1.0.999", "versionCode: 999"),
            release("irremote-v1.0.300", "versionCode: 300", draft = true),
            release("irremote-v1.0.50", "versionCode: 50"),
        )
        assertEquals(UpdateCheck.UpToDate(50), UpdateChecker.check(json, 50))
        assertEquals(50, assertIs<UpdateCheck.Available>(UpdateChecker.check(json, 10)).release.versionCode)
    }

    @Test fun prereleaseIsAccepted() {
        val json = list(release("irremote-v1.0.60", "versionCode: 60", prerelease = true))
        assertTrue(assertIs<UpdateCheck.Available>(UpdateChecker.check(json, 1)).release.prerelease)
    }

    @Test fun emptyListMeansNoReleases() {
        assertEquals(UpdateCheck.UpToDate(null), UpdateChecker.check("[]", 5))
        assertEquals(UpdateCheck.UpToDate(null), UpdateChecker.check(list(release("v1", "")), 5))
    }

    @Test fun releaseWithoutApkAssetFailsWithNoApk() {
        val json = list(release("irremote-v1.0.70", "versionCode: 70", assets = """[{"name":"notes.txt","size":1,"browser_download_url":"$base/x/notes.txt"}]"""))
        val r = assertIs<UpdateCheck.Failed>(UpdateChecker.check(json, 1))
        assertEquals(UpdateError.NO_APK, r.error)
        // but not when it is not newer
        assertEquals(UpdateCheck.UpToDate(70), UpdateChecker.check(json, 70))
    }

    @Test fun untrustedOrOversizedApkIsRejected() {
        val evil = """[{"name":"IR-Remote-Universal.apk","size":10,"browser_download_url":"https://evil.example.com/IR-Remote-Universal.apk"}]"""
        assertEquals(UpdateError.NO_APK, assertIs<UpdateCheck.Failed>(UpdateChecker.check(list(release("irremote-v1.0.80", "versionCode: 80", assets = evil)), 1)).error)
        val big = """[{"name":"IR-Remote-Universal.apk","size":${UpdateChecker.MAX_APK_BYTES + 1},"browser_download_url":"$base/t/IR-Remote-Universal.apk"}]"""
        assertEquals(UpdateError.NO_APK, assertIs<UpdateCheck.Failed>(UpdateChecker.check(list(release("irremote-v1.0.80", "versionCode: 80", assets = big)), 1)).error)
    }

    @Test fun shaFromAssetDigestWhenBodyHasNone() {
        val assets = """[{"name":"IR-Remote-Universal.apk","size":10,"digest":"sha256:${"B".repeat(64)}","browser_download_url":"$base/t/IR-Remote-Universal.apk"}]"""
        val info = assertIs<UpdateCheck.Available>(UpdateChecker.check(list(release("irremote-v1.0.90", "versionCode: 90", assets = assets)), 1)).release
        assertEquals("b".repeat(64), info.sha256)
        assertNull(info.sha256Url)
    }

    @Test fun brokenJsonAndWrongShapes() {
        for (bad in listOf("", "   ", "{", "<html>", "null", "{\"message\":\"Not Found\"}", "[1,2", "\"x\"")) {
            val r = UpdateChecker.check(bad, 1)
            assertEquals(UpdateError.BAD_RESPONSE, assertIs<UpdateCheck.Failed>(r).error, "input: $bad")
        }
        // garbage items inside a valid array are skipped
        assertEquals(UpdateCheck.UpToDate(null), UpdateChecker.check("[1,null,\"a\",{},{\"tag_name\":5}]", 1))
    }

    @Test fun httpStatusMapping() {
        assertEquals(UpdateError.RATE_LIMITED, UpdateChecker.errorForHttpStatus(403))
        assertEquals(UpdateError.RATE_LIMITED, UpdateChecker.errorForHttpStatus(429))
        assertEquals(UpdateError.HTTP_ERROR, UpdateChecker.errorForHttpStatus(404))
        assertEquals(UpdateError.HTTP_ERROR, UpdateChecker.errorForHttpStatus(500))
    }

    @Test fun trustedUrls() {
        assertTrue(UpdateChecker.isTrustedDownloadUrl("$base/t/IR-Remote-Universal.apk"))
        assertTrue(UpdateChecker.isTrustedDownloadUrl("https://objects.githubusercontent.com/github-production/x?y=1"))
        assertTrue(UpdateChecker.isTrustedDownloadUrl("https://release-assets.githubusercontent.com/a/b"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("http://github.com/jaimebmg/proyectocolaboratory/releases/download/t/a.apk"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://github.com/otro/repo/releases/download/t/a.apk"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://github.com.evil.com/jaimebmg/proyectocolaboratory/x"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://evilgithubusercontent.com/x"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://github.com@evil.com/jaimebmg/proyectocolaboratory/x"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://.githubusercontent.com/x"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("ftp://github.com/jaimebmg/proyectocolaboratory/x"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl(""))
    }

    @Test fun sha256FileParsing() {
        assertEquals(sha, UpdateChecker.parseSha256File("${sha.uppercase()}  IR-Remote-Universal.apk\n"))
        assertEquals(sha, UpdateChecker.parseSha256File(sha))
        assertNull(UpdateChecker.parseSha256File(""))
        assertNull(UpdateChecker.parseSha256File("zzz file"))
        assertNull(UpdateChecker.parseSha256File("abc"))
    }

    @Test fun versionCodeExtraction() {
        assertEquals(7, UpdateChecker.extractVersionCode("irremote-v1.0.7", ""))
        assertEquals(9, UpdateChecker.extractVersionCode("x", "foo\n  versionCode:   9  \nbar"))
        assertNull(UpdateChecker.extractVersionCode("irremote-vfoo", "versionCode: abc"))
        assertNull(UpdateChecker.extractVersionCode("irremote-v1.0.0", ""))
    }
}
