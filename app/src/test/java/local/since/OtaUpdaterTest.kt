package local.since

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OtaUpdaterTest {

    @Test
    fun testSemVerNumericAndPrereleaseComparison() {
        val v1_9_2 = SemVer.parse("v1.9.2")!!
        val v1_10_0 = SemVer.parse("v1.10.0")!!
        val v2_0_0_beta1 = SemVer.parse("2.0.0-beta.1")!!
        val v2_0_0_beta2 = SemVer.parse("2.0.0-beta.2")!!
        val v2_0_0 = SemVer.parse("V2.0.0")!!

        assertTrue(v1_10_0 > v1_9_2)
        assertTrue(v2_0_0 > v2_0_0_beta2)
        assertTrue(v2_0_0_beta2 > v2_0_0_beta1)
        assertTrue(v2_0_0_beta1 > v1_10_0)
        assertEquals(SemVer(1, 0, 0), SemVer.parse("1.0"))
        assertNull(SemVer.parse("invalid-tag"))
    }

    @Test
    fun testAbiAssetSelectionPriority() {
        val arm64 = ReleaseAsset("since-arm64-v8a.apk", "https://github.com/santjsx/since/releases/download/v1.1.0/since-arm64-v8a.apk", 1000)
        val arm32 = ReleaseAsset("since-armeabi-v7a.apk", "https://github.com/santjsx/since/releases/download/v1.1.0/since-armeabi-v7a.apk", 1000)
        val universal = ReleaseAsset("since-universal.apk", "https://github.com/santjsx/since/releases/download/v1.1.0/since-universal.apk", 1200)
        val notes = ReleaseAsset("checksums.txt", "https://github.com/santjsx/since/releases/download/v1.1.0/checksums.txt", 120)

        val assets = listOf(notes, arm32, universal, arm64)
        assertEquals(arm64, selectBestApkAsset(assets, arrayOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(arm32, selectBestApkAsset(assets, arrayOf("armeabi-v7a")))
        assertEquals(universal, selectBestApkAsset(assets, arrayOf("x86_64")))
    }

    @Test
    fun testHostAllowlistBlocksUntrustedOrHttpUrls() {
        assertTrue(isAllowedGithubHttpsUrl("https://api.github.com/repos/santjsx/since/releases/latest"))
        assertTrue(isAllowedGithubHttpsUrl("https://github.com/santjsx/since/releases/download/v1.1.0/app.apk"))
        assertTrue(isAllowedGithubHttpsUrl("https://objects.githubusercontent.com/abc/app.apk"))
        assertTrue(isAllowedGithubHttpsUrl("https://release-assets.githubusercontent.com/abc/app.apk"))
        assertFalse(isAllowedGithubHttpsUrl("http://github.com/santjsx/since/releases/download/v1.1.0/app.apk"))
        assertFalse(isAllowedGithubHttpsUrl("https://evil.example.com/app.apk"))
        assertFalse(isAllowedGithubHttpsUrl("https://github.com.evil.example/app.apk"))
    }

    @Test
    fun testChecksumParsingFromNotesAndFile() {
        val hash = "a3f1b2c4d5e6f708192a3b4c5d6e7f8091a2b3c4d5e6f708192a3b4c5d6e7f80"
        assertEquals(hash, parseInlineSha256("Bug fixes\nSHA256: $hash\nEnjoy"))
        assertEquals(hash, parseInlineSha256("sha-256 = ${hash.uppercase()}"))

        val checksumFile = """
            $hash  Since-1.1.0.apk
            0000000000000000000000000000000000000000000000000000000000000000  other.apk
        """.trimIndent()
        assertEquals(hash, parseSha256FromChecksumFile(checksumFile, "Since-1.1.0.apk"))
        assertNull(parseSha256FromChecksumFile(checksumFile, "missing.apk"))
        assertEquals(hash, parseSha256FromChecksumFile(hash, "Since-1.1.0.apk"))
    }

    @Test
    fun testForceUpdateTagAndMinSupportedVersion() {
        val current = SemVer(1, 0, 0)
        assertTrue(isForceUpdateRequired("Security patch [FORCE_UPDATE]", current))
        assertTrue(isForceUpdateRequired("min_supported_version: 1.2.0", current))
        assertFalse(isForceUpdateRequired("min_supported_version: 1.0.0", current))
        assertFalse(isForceUpdateRequired("Routine polish release", current))
    }

    @Test
    fun testReleaseJsonParserIgnoresDraftsAndOlderVersions() {
        val draft = JSONObject().apply {
            put("draft", true)
            put("tag_name", "v2.0.0")
            put("assets", JSONArray())
        }
        assertNull(parseReleaseJson(draft, SemVer(1, 0, 0), arrayOf("arm64-v8a")))

        val valid = JSONObject().apply {
            put("draft", false)
            put("prerelease", false)
            put("tag_name", "v1.1.0")
            put("published_at", "2026-12-27T12:00:00Z")
            put("body", "Faster startup\nmin_supported_version: 1.1.0")
            put("assets", JSONArray().apply {
                put(JSONObject().apply {
                    put("name", "Since-1.1.0.apk")
                    put("browser_download_url", "https://github.com/santjsx/since/releases/download/v1.1.0/Since-1.1.0.apk")
                    put("size", 1_400_000L)
                })
                put(JSONObject().apply {
                    put("name", "checksums.txt")
                    put("browser_download_url", "https://github.com/santjsx/since/releases/download/v1.1.0/checksums.txt")
                    put("size", 96L)
                })
            })
        }
        val info = parseReleaseJson(valid, SemVer(1, 0, 0), arrayOf("arm64-v8a"))
        assertNotNull(info)
        assertEquals(SemVer(1, 1, 0), info!!.version)
        assertTrue(info.isForced)
        assertEquals("Since-1.1.0.apk", info.apkAsset.name)
        assertNotNull(info.checksumAsset)
    }

    @Test
    fun testFormatHelpers() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("10 KB", formatBytes(10 * 1024))
        assertEquals("1.3 MB", formatBytes((1.3 * 1024 * 1024).toLong()))
        assertEquals("12s left", formatEta(12))
        assertEquals("1m 5s left", formatEta(65))
    }

    @Test
    fun testUrlAllowlistBlocksUserInfoAndCustomPorts() {
        assertTrue(isAllowedGithubHttpsUrl("https://github.com:443/santjsx/since/releases/download/v1.1.0/app.apk"))
        assertFalse(isAllowedGithubHttpsUrl("https://github.com:8443/santjsx/since/releases/download/v1.1.0/app.apk"))
        assertFalse(isAllowedGithubHttpsUrl("https://user:pass@github.com/santjsx/since/releases/download/v1.1.0/app.apk"))
        assertFalse(isAllowedGithubHttpsUrl("https://github.com@evil.example/app.apk"))
    }

    @Test
    fun testSafeAssetFileNameBlocksTraversalAndControlChars() {
        assertTrue(isSafeAssetFileName("Since-1.0.3-arm64-v8a.apk"))
        assertTrue(isSafeAssetFileName("checksums.txt"))
        assertFalse(isSafeAssetFileName(""))
        assertFalse(isSafeAssetFileName(".."))
        assertFalse(isSafeAssetFileName("../evil.apk"))
        assertFalse(isSafeAssetFileName("sub/app.apk"))
        assertFalse(isSafeAssetFileName("sub\\app.apk"))
        assertFalse(isSafeAssetFileName("app\u0000.apk"))
        assertFalse(isSafeAssetFileName("app\n.apk"))
        assertFalse(isSafeAssetFileName("a".repeat(181) + ".apk"))
    }

    @Test
    fun testReleaseJsonParserRejectsTraversalAndNegativeSizeAssets() {
        val malicious = JSONObject().apply {
            put("draft", false)
            put("prerelease", false)
            put("tag_name", "v1.2.0")
            put("assets", JSONArray().apply {
                put(JSONObject().apply {
                    put("name", "../Since-1.2.0.apk")
                    put("browser_download_url", "https://github.com/santjsx/since/releases/download/v1.2.0/Since-1.2.0.apk")
                    put("size", 1_000L)
                })
                put(JSONObject().apply {
                    put("name", "Since-1.2.0-neg.apk")
                    put("browser_download_url", "https://github.com/santjsx/since/releases/download/v1.2.0/Since-1.2.0-neg.apk")
                    put("size", -10L)
                })
            })
        }
        assertNull(parseReleaseJson(malicious, SemVer(1, 0, 0), arrayOf("arm64-v8a")))
    }

    @Test
    fun testSemVerBuildMetadataNumericOrderAndOverflow() {
        assertEquals(SemVer(1, 2, 3), SemVer.parse("1.2.3+build.45"))
        assertTrue(SemVer.parse("1.0.0-1")!! < SemVer.parse("1.0.0-alpha")!!)
        assertNull(SemVer.parse("99999999999999999.0.0"))
    }
}
