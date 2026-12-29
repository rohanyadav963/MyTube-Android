package com.mytube.copy

import com.mytube.copy.data.updater.GitHubAppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubAppUpdaterTest {

    @Test
    fun parseLatestReleaseJson_extractsApkAssetAndMetadata() {
        val sampleJson = """
            {
              "tag_name": "v3.1.0",
              "html_url": "https://github.com/rohanyadav963/MyTube-Android/releases/tag/v3.1.0",
              "body": "Migrated to NewPipeExtractor + IFrame Hybrid",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt",
                  "size": 128
                },
                {
                  "name": "MyTube-v3.1.0-release.apk",
                  "browser_download_url": "https://github.com/rohanyadav963/MyTube-Android/releases/download/v3.1.0/MyTube-v3.1.0-release.apk",
                  "size": 6500000
                }
              ]
            }
        """.trimIndent()

        val info = GitHubAppUpdater.parseLatestReleaseJson(sampleJson)
        assertNotNull(info)
        assertEquals("v3.1.0", info!!.tagName)
        assertEquals("3.1.0", info.versionName)
        assertEquals("MyTube-v3.1.0-release.apk", info.apkFileName)
        assertEquals(6500000L, info.apkSizeBytes)
        assertTrue(info.apkDownloadUrl.endsWith("MyTube-v3.1.0-release.apk"))
    }

    @Test
    fun parseLatestReleaseJson_returnsNullWhenNoApkAssetExists() {
        val sampleJson = """
            {
              "tag_name": "v3.1.0",
              "assets": [
                { "name": "notes.txt", "browser_download_url": "https://example.com/notes.txt", "size": 10 }
              ]
            }
        """.trimIndent()
        assertNull(GitHubAppUpdater.parseLatestReleaseJson(sampleJson))
        assertNull(GitHubAppUpdater.parseLatestReleaseJson("{invalid"))
        assertNull(GitHubAppUpdater.parseLatestReleaseJson(""))
    }

    @Test
    fun isNewerVersion_comparesNumericSemverCorrectly() {
        assertTrue(GitHubAppUpdater.isNewerVersion("v3.1.0", "2.0.6"))
        assertTrue(GitHubAppUpdater.isNewerVersion("3.10.0", "3.2.9"))
        assertTrue(GitHubAppUpdater.isNewerVersion("3.1.1", "3.1.0"))
        assertFalse(GitHubAppUpdater.isNewerVersion("v3.1.0", "3.1.0"))
        assertFalse(GitHubAppUpdater.isNewerVersion("2.0.6", "3.1.0"))
        assertFalse(GitHubAppUpdater.isNewerVersion("3.1.0", "3.1.0-beta"))
    }
}
