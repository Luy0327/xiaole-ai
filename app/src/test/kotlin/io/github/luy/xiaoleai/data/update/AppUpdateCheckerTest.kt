package io.github.luy.xiaoleai.data.update

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun updateSourceIsGithubReleasesApi() {
        assertEquals(
            "https://api.github.com/repos/Luy0327/xiaole-ai/releases?per_page=100&sort=created&direction=desc",
            AppUpdateChecker.RELEASES_API_URL,
        )
        assertTrue(AppUpdateChecker.isConfigured)
    }

    @Test
    fun releaseApiSkipsNewestTagWithoutManifestAndSelectsNewestReleaseAsset() {
        val manifestUrl = AppUpdateChecker.parseReleaseManifestUrl("""
            [
              {"tag_name":"v1.2","draft":false,"prerelease":false,"assets":[]},
              {"tag_name":"v1.1-beta","draft":false,"prerelease":true,"assets":[
                {"name":"xiaole-ai-v1.1-beta.apk","browser_download_url":"https://github.com/Luy0327/xiaole-ai/releases/download/v1.1-beta/xiaole-ai-v1.1-beta.apk"},
                {"name":"update.json","browser_download_url":"https://github.com/Luy0327/xiaole-ai/releases/download/v1.1-beta/update.json"}
              ]},
              {"tag_name":"v1.0","draft":false,"assets":[
                {"name":"update.json","browser_download_url":"https://github.com/Luy0327/xiaole-ai/releases/download/v1.0/update.json"}
              ]}
            ]
        """.trimIndent())
        assertEquals(
            "https://github.com/Luy0327/xiaole-ai/releases/download/v1.1-beta/update.json",
            manifestUrl,
        )
    }

    @Test
    fun releaseApiSkipsDraftsAndRejectsManifestUrlsOutsideTheRepository() {
        val manifestUrl = AppUpdateChecker.parseReleaseManifestUrl("""
            [
              {"tag_name":"v9.0-draft","draft":true,"assets":[
                {"name":"update.json","browser_download_url":"https://github.com/Luy0327/xiaole-ai/releases/download/v9.0-draft/update.json"}
              ]},
              {"tag_name":"v8.0","draft":false,"assets":[
                {"name":"update.json","browser_download_url":"https://example.invalid/update.json"}
              ]},
              {"tag_name":"v1.0","draft":false,"assets":[
                {"name":"update.json","browser_download_url":"https://github.com/Luy0327/xiaole-ai/releases/download/v1.0/update.json"}
              ]}
            ]
        """.trimIndent())
        assertEquals("https://github.com/Luy0327/xiaole-ai/releases/download/v1.0/update.json", manifestUrl)
    }

    @Test
    fun releaseApiRejectsInvalidJsonAndListsWithoutManifestAssets() {
        assertThrows(IOException::class.java) {
            AppUpdateChecker.parseReleaseManifestUrl("not-json")
        }
        assertThrows(IOException::class.java) {
            AppUpdateChecker.parseReleaseManifestUrl("""[{"tag_name":"v1.2","draft":false,"assets":[]}]""")
        }
    }

    @Test
    fun githubAddressesFallBackToMirrorsAfterTheOfficialOne() {
        val url = "https://github.com/Luy0327/xiaole-ai/releases/download/v1.0.1/xiaole-ai-v1.0.1.apk"
        val candidates = AppUpdateChecker.downloadCandidates(url)
        assertEquals(url, candidates.first())
        assertTrue(candidates.size > 1)
        assertTrue(candidates.drop(1).all { it.endsWith(url) && it != url })
        assertEquals(listOf("https://example.invalid/a.apk"), AppUpdateChecker.downloadCandidates("https://example.invalid/a.apk"))
    }

    @Test
    fun blankReleaseApiUrlFailsWithoutNetworkRequest() {
        assertThrows(IOException::class.java) { AppUpdateChecker.fetchLatest("") }
        assertThrows(IOException::class.java) { AppUpdateChecker.fetchLatest("   ") }
    }

    @Test
    fun manifestParsesVersionUrlAndNotes() {
        val release = AppUpdateChecker.parseManifest(
            """{"version":" v1.0.1 ","url":"https://example.invalid/maple-code/1.0.1","notes":" 修复若干问题 "}""",
        )
        assertEquals(
            AppLatestRelease(
                version = "1.0.1",
                url = "https://example.invalid/maple-code/1.0.1",
                notes = "修复若干问题",
            ),
            release,
        )
    }

    @Test
    fun manifestNotesAreOptional() {
        val release = AppUpdateChecker.parseManifest(
            """{"version":"1.2.0","url":"https://example.invalid/maple-code.apk"}""",
        )
        assertEquals("1.2.0", release.version)
        assertEquals("", release.notes)
    }

    @Test
    fun manifestMissingVersionOrUrlIsRejected() {
        assertThrows(IOException::class.java) {
            AppUpdateChecker.parseManifest("""{"url":"https://example.invalid/maple-code.apk"}""")
        }
        assertThrows(IOException::class.java) {
            AppUpdateChecker.parseManifest("""{"version":"1.0.1","url":"  "}""")
        }
    }

    @Test
    fun invalidManifestJsonIsRejected() {
        assertThrows(IOException::class.java) { AppUpdateChecker.parseManifest("<html></html>") }
    }

    @Test
    fun newerPatchVersionIsNewer() {
        assertTrue(AppUpdateChecker.isNewer("3.0.7", "3.0.6"))
    }

    @Test
    fun sameVersionIsNotNewer() {
        assertFalse(AppUpdateChecker.isNewer("3.0.6", "3.0.6"))
    }

    @Test
    fun olderVersionIsNotNewer() {
        assertFalse(AppUpdateChecker.isNewer("3.0.5", "3.0.6"))
    }

    @Test
    fun missingSegmentsCountAsZero() {
        assertTrue(AppUpdateChecker.isNewer("3.1", "3.0.9"))
        assertFalse(AppUpdateChecker.isNewer("3.0", "3.0.1"))
    }

    @Test
    fun vPrefixIsIgnored() {
        assertTrue(AppUpdateChecker.isNewer("v3.1.0", "3.0.6"))
        assertFalse(AppUpdateChecker.isNewer("v3.0.6", "3.0.6"))
    }

    @Test
    fun debugSuffixIsIgnored() {
        assertFalse(AppUpdateChecker.isNewer("3.0.6", "3.0.6-debug"))
        assertTrue(AppUpdateChecker.isNewer("3.0.10", "3.0.9-debug"))
    }

    @Test
    fun buildMetadataIsIgnored() {
        assertFalse(AppUpdateChecker.isNewer("3.0.6", "3.0.6+a1b2c3d"))
        assertFalse(AppUpdateChecker.isNewer("3.0.6", "3.0.6-debug+a1b2c3d"))
        assertTrue(AppUpdateChecker.isNewer("3.0.7", "3.0.6+a1b2c3d"))
    }

    @Test
    fun sameVersionNameUsesAndroidVersionCodeForIncrementalReleases() {
        val release = AppUpdateChecker.parseManifest("""{"version":"3.0.5","url":"https://example.invalid/a.apk","version_code":2026121601}""")
        assertEquals(2026121601L, release.versionCode)
        assertTrue(AppUpdateChecker.isNewer(release, "3.0.5", 2026121504L))
        assertTrue(AppUpdateChecker.isNewer(release, "3.0.5+abc1234", 2026121504L))
        assertFalse(AppUpdateChecker.isNewer(release, "3.0.5", 2026121601L))
        assertFalse(AppUpdateChecker.isNewer(release, "3.0.5", 2026121602L))
        assertFalse(AppUpdateChecker.isNewer(release, "3.0.6", 2026121504L))
        assertFalse(AppUpdateChecker.isNewer(release.copy(versionCode = null), "3.0.5", 2026121504L))
    }

    @Test
    fun invalidAndroidVersionCodesDoNotBypassManifestValidation() {
        listOf("0", "-1", "2100000001", "1.5", "\"abc\"", "true").forEach { value ->
            assertThrows(IOException::class.java) {
                AppUpdateChecker.parseManifest("""{"version":"3.0.5","url":"https://example.invalid/a.apk","version_code":$value}""")
            }
        }
    }
}
