package ca.cleantvlauncher

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun `matches dev and release apk assets separately and skips v1 releases`() {
        val json = """
            [
              {
                "tag_name": "v70",
                "name": "Clean TV Build 70",
                "draft": false,
                "prerelease": false,
                "body": "v1 release",
                "assets": [
                  {
                    "name": "app-release.apk",
                    "size": 100000,
                    "browser_download_url": "https://github.com/DeadManBP/CleanTVLauncher/releases/download/v70/app-release.apk"
                  }
                ]
              },
              {
                "tag_name": "v2.1.147",
                "name": "Clean TV 2.0 Build 147",
                "draft": false,
                "prerelease": false,
                "body": "Automated CleanTV 2.0 signed build (versionCode 147, versionName 2.1.147).",
                "assets": [
                  {
                    "name": "CleanTV-2.0-dev-signed.apk",
                    "size": 945000,
                    "browser_download_url": "https://github.com/DeadManBP/CleanTVLauncher/releases/download/v2.1.147/CleanTV-2.0-dev-signed.apk"
                  },
                  {
                    "name": "CleanTV-2.0-release-signed.apk",
                    "size": 725000,
                    "browser_download_url": "https://github.com/DeadManBP/CleanTVLauncher/releases/download/v2.1.147/CleanTV-2.0-release-signed.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val devUpdate = AppUpdateManager.findLatestUpdateFromJson(json, installedCode = 146L, isDevFlavor = true)
        assertTrue(devUpdate is UpdateCheckResult.UpdateAvailable)
        val devRelease = (devUpdate as UpdateCheckResult.UpdateAvailable).release
        assertEquals("CleanTV-2.0-dev-signed.apk", devRelease.assetName)
        assertEquals(147L, devRelease.versionCode)

        val prodUpdate = AppUpdateManager.findLatestUpdateFromJson(json, installedCode = 146L, isDevFlavor = false)
        assertTrue(prodUpdate is UpdateCheckResult.UpdateAvailable)
        val prodRelease = (prodUpdate as UpdateCheckResult.UpdateAvailable).release
        assertEquals("CleanTV-2.0-release-signed.apk", prodRelease.assetName)
        assertEquals(147L, prodRelease.versionCode)

        val upToDate = AppUpdateManager.findLatestUpdateFromJson(json, installedCode = 147L, isDevFlavor = false)
        assertTrue(upToDate is UpdateCheckResult.UpToDate)
    }

    @Test
    fun `ignores draft, prerelease, and non-https asset urls`() {
        val json = """
            [
              {
                "tag_name": "v2.1.200",
                "name": "Draft",
                "draft": true,
                "prerelease": false,
                "body": "versionCode 200",
                "assets": [
                  {
                    "name": "CleanTV-2.0-release-signed.apk",
                    "size": 700000,
                    "browser_download_url": "https://github.com/example/a.apk"
                  }
                ]
              },
              {
                "tag_name": "v2.1.199",
                "name": "Insecure",
                "draft": false,
                "prerelease": false,
                "body": "versionCode 199",
                "assets": [
                  {
                    "name": "CleanTV-2.0-release-signed.apk",
                    "size": 700000,
                    "browser_download_url": "http://example.com/a.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val result = AppUpdateManager.findLatestUpdateFromJson(json, installedCode = 1L, isDevFlavor = false)
        assertTrue(result is UpdateCheckResult.UpToDate)
        assertNull((result as UpdateCheckResult.UpToDate).latest)
    }

    @Test
    fun `extracts versionCode from body or v2 tag`() {
        assertEquals(146L, AppUpdateManager.extractVersionCode("v2.1.146", ""))
        assertEquals(155L, AppUpdateManager.extractVersionCode("custom-tag", "Release build versionCode: 155"))
        assertNull(AppUpdateManager.extractVersionCode("v69", "CleanTV v1"))

        val obj = JSONObject(
            """
            {
              "tag_name": "v2.1.150",
              "name": "Build 150",
              "body": "",
              "assets": [
                {
                  "name": "app2-debug.apk",
                  "size": 500000,
                  "browser_download_url": "https://github.com/DeadManBP/CleanTVLauncher/releases/download/v2.1.150/app2-debug.apk"
                }
              ]
            }
            """.trimIndent()
        )
        val parsed = AppUpdateManager.parseCleanTv2Release(obj, isDevFlavor = true)
        assertNotNull(parsed)
        assertEquals(150L, parsed!!.versionCode)
        assertEquals("app2-debug.apk", parsed.assetName)
    }
}
