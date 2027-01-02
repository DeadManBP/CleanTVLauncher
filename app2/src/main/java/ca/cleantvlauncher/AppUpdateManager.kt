package ca.cleantvlauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

data class ReleaseInfo(
    val tagName: String,
    val title: String,
    val versionCode: Long,
    val notes: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo, val installedCode: Long) : UpdateCheckResult()
    data class UpToDate(val latest: ReleaseInfo?, val installedCode: Long) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

sealed class InstallTriggerResult {
    object LaunchedInstaller : InstallTriggerResult()
    object NeedsUnknownSourcesPermission : InstallTriggerResult()
    data class Failed(val message: String) : InstallTriggerResult()
}

/**
 * Checks GitHub Releases on DeadManBP/CleanTVLauncher for CleanTV 2.0 APK updates,
 * matches the installed flavour (.dev vs release), downloads over HTTPS, and invokes
 * Android's package installer.
 */
object AppUpdateManager {

    private const val RELEASES_API =
        "https://api.github.com/repos/DeadManBP/CleanTVLauncher/releases?per_page=100"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/DeadManBP/CleanTVLauncher/releases/latest"
    private const val DEV_ASSET_NAME = "CleanTV-2.0-dev-signed.apk"
    private const val RELEASE_ASSET_NAME = "CleanTV-2.0-release-signed.apk"

    fun updatesDir(context: Context): File =
        File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    fun downloadedApkFile(context: Context): File =
        File(updatesDir(context), "cleantv-update.apk")

    fun clearCachedApks(context: Context) {
        File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() }
    }

    fun checkForUpdate(context: Context): UpdateCheckResult {
        val installedCode = CleanTVTheme.installedVersionCode(context)
        val isDevFlavor = context.packageName.endsWith(".dev")
        return try {
            val releasesJson = fetchString(RELEASES_API)
            val latestJson = try {
                fetchString(LATEST_RELEASE_API)
            } catch (_: Exception) {
                null
            }
            findLatestUpdateFromJson(releasesJson, installedCode, isDevFlavor, latestJson)
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "Unable to reach GitHub Releases")
        }
    }

    internal fun findLatestUpdateFromJson(
        releasesJson: String,
        installedCode: Long,
        isDevFlavor: Boolean,
        latestReleaseJson: String? = null
    ): UpdateCheckResult {
        val releases = JSONArray(releasesJson)
        var newestMatching: ReleaseInfo? = null
        fun consider(obj: JSONObject?) {
            if (obj == null) return
            if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) return
            val parsed = parseCleanTv2Release(obj, isDevFlavor) ?: return
            if (newestMatching == null || parsed.versionCode > newestMatching!!.versionCode) {
                newestMatching = parsed
            }
        }
        for (i in 0 until releases.length()) {
            consider(releases.optJSONObject(i))
        }
        if (!latestReleaseJson.isNullOrBlank()) {
            consider(runCatching { JSONObject(latestReleaseJson) }.getOrNull())
        }
        return when {
            newestMatching == null -> UpdateCheckResult.UpToDate(null, installedCode)
            newestMatching!!.versionCode > installedCode ->
                UpdateCheckResult.UpdateAvailable(newestMatching!!, installedCode)
            else -> UpdateCheckResult.UpToDate(newestMatching, installedCode)
        }
    }

    internal fun parseCleanTv2Release(obj: JSONObject, isDevFlavor: Boolean): ReleaseInfo? {
        val tag = obj.optString("tag_name", "").trim()
        val body = obj.optString("body", "")
        val title = obj.optString("name", tag).ifBlank { tag }
        val assets = obj.optJSONArray("assets") ?: return null
        val matchedAsset = findMatchingAsset(assets, isDevFlavor) ?: return null

        val downloadUrl = matchedAsset.optString("browser_download_url", "")
        if (!downloadUrl.startsWith("https://")) return null

        val versionCode = extractVersionCode(tag, body) ?: return null
        val notes = body.trim().ifBlank { "Automated CleanTV 3.0 release ($tag)." }
        return ReleaseInfo(
            tagName = tag,
            title = title,
            versionCode = versionCode,
            notes = notes,
            assetName = matchedAsset.optString("name", "update.apk"),
            downloadUrl = downloadUrl,
            sizeBytes = matchedAsset.optLong("size", 0L)
        )
    }

    private fun findMatchingAsset(assets: JSONArray, isDevFlavor: Boolean): JSONObject? {
        val targetExact = if (isDevFlavor) DEV_ASSET_NAME else RELEASE_ASSET_NAME
        val fallbackExact = if (isDevFlavor) "app2-debug.apk" else "app2-release.apk"
        var fallback: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (name.equals(targetExact, ignoreCase = true)) return asset
            if (name.equals(fallbackExact, ignoreCase = true)) {
                fallback = asset
                continue
            }
            val lower = name.lowercase()
            if (isDevFlavor && (lower.contains("3.0") || lower.contains("2.0") || lower.contains("app2")) &&
                (lower.contains("dev") || lower.contains("debug"))
            ) {
                if (fallback == null) fallback = asset
            } else if (!isDevFlavor && (lower.contains("3.0") || lower.contains("2.0") || lower.contains("app2")) &&
                lower.contains("release") && !lower.contains("dev") && !lower.contains("debug")
            ) {
                if (fallback == null) fallback = asset
            }
        }
        return fallback
    }

    internal fun extractVersionCode(tag: String, body: String): Long? {
        Regex("versionCode\\s*[:=]?\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.get(1)?.toLongOrNull()?.let { return it }
        if (tag.startsWith("v3", ignoreCase = true) ||
            tag.contains("3.0", ignoreCase = true) ||
            tag.startsWith("v2", ignoreCase = true) ||
            tag.contains("2.0", ignoreCase = true)
        ) {
            Regex("(\\d+)\\s*$").find(tag)?.groupValues?.get(1)?.toLongOrNull()?.let { return it }
        }
        return null
    }

    fun downloadReleaseApk(
        context: Context,
        release: ReleaseInfo,
        cancelled: AtomicBoolean = AtomicBoolean(false),
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File {
        clearCachedApks(context)
        val partFile = File(updatesDir(context), "cleantv-update.apk.part")
        val finalFile = downloadedApkFile(context)

        var currentUrl = release.downloadUrl
        var connection: HttpURLConnection? = null
        try {
            var redirects = 0
            while (true) {
                if (cancelled.get()) throw InterruptedException("Download cancelled")
                if (!currentUrl.startsWith("https://")) {
                    throw IllegalStateException("Refusing non-HTTPS download URL")
                }
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "CleanTVLauncher/3.0 (Android TV)")
                    setRequestProperty("Accept", "application/octet-stream")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val next = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (next.isNullOrBlank() || redirects >= 5) {
                        throw IllegalStateException("Too many redirects ($code)")
                    }
                    currentUrl = URL(URL(currentUrl), next).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                connection = conn
                break
            }

            val headerLength = connection!!.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            val total = headerLength.takeIf { it > 0 } ?: release.sizeBytes
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var lastReport = 0L
                    while (true) {
                        if (cancelled.get()) throw InterruptedException("Download cancelled")
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReport >= 65_536L || downloaded == total) {
                            lastReport = downloaded
                            onProgress(downloaded, total)
                        }
                    }
                }
            }
            if (!partFile.exists() || partFile.length() <= 0L) {
                throw IllegalStateException("Downloaded APK is empty")
            }
            if (release.sizeBytes > 0L && partFile.length() != release.sizeBytes) {
                throw IllegalStateException("Incomplete APK download")
            }
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            return finalFile
        } finally {
            connection?.disconnect()
            if (partFile.exists() && !finalFile.exists()) {
                partFile.delete()
            }
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
                // Fall back to security settings on restricted TV ROMs.
            }
        }
        return try {
            context.startActivity(
                Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun triggerApkInstall(context: Context): InstallTriggerResult {
        val apkFile = downloadedApkFile(context)
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return InstallTriggerResult.Failed("Downloaded APK was not found.")
        }
        if (!canInstallPackages(context)) {
            return InstallTriggerResult.NeedsUnknownSourcesPermission
        }
        return try {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                ApkUpdateProvider.contentUri(context.packageName)
            } else {
                Uri.fromFile(apkFile)
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, ApkUpdateProvider.APK_MIME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            InstallTriggerResult.LaunchedInstaller
        } catch (e: Exception) {
            InstallTriggerResult.Failed(e.message ?: "Could not launch Android package installer.")
        }
    }

    private fun fetchString(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "CleanTVLauncher/3.0 (Android TV)")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub API returned HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
