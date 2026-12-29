package com.mytube.copy.data.updater

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.core.content.FileProvider
import com.google.gson.JsonParser
import com.mytube.copy.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

/**
 * Clean, lightweight in-app GitHub Releases auto-updater for `rohanyadav963/MyTube-Android`.
 *
 * - Compares GitHub's latest release `tag_name` against `BuildConfig.VERSION_NAME`.
 * - Downloads the attached `.apk` asset into app-specific external Downloads with live progress.
 * - Launches Android's package installer safely via [FileProvider] (`application/vnd.android.package-archive`).
 */
@Singleton
class GitHubAppUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): AppReleaseInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MyTube-Android/$currentVersion")
            .get()
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                val release = parseLatestReleaseJson(body) ?: return@use null
                if (isNewerVersion(release.versionName, currentVersion)) release else null
            }
        }.getOrNull()
    }

    suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (percent: Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.cacheDir, "updates")
        if (!downloadsDir.exists()) downloadsDir.mkdirs()

        // Clean older downloaded APKs to keep storage tidy
        downloadsDir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".apk") && file.name != release.apkFileName) {
                runCatching { file.delete() }
            }
        }

        val targetFile = File(downloadsDir, release.apkFileName)
        val tempFile = File(downloadsDir, "${release.apkFileName}.part")

        val request = Request.Builder()
            .url(release.apkDownloadUrl)
            .header("User-Agent", "MyTube-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Download failed (HTTP ${response.code})")
            }
            val body = response.body ?: throw IOException("Empty download response")
            val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes

            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastPercent = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastPercent) {
                                lastPercent = pct
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                    }
                    output.flush()
                }
            }
        }

        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        withContext(Dispatchers.Main) { onProgress(100) }
        targetFile
    }

    fun launchApkInstaller(apkFile: File): Boolean {
        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val REPO_OWNER = "rohanyadav963"
        const val REPO_NAME = "MyTube-Android"
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
        const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L // 12 hours

        /**
         * Pure JVM-testable parser for GitHub's `/releases/latest` JSON payload.
         */
        fun parseLatestReleaseJson(rawJson: String): AppReleaseInfo? {
            if (rawJson.isBlank()) return null
            val root = runCatching { JsonParser.parseString(rawJson).asJsonObject }.getOrNull()
                ?: return null
            val tagName = root.get("tag_name")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return null
            val body = root.get("body")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val htmlUrl = root.get("html_url")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

            val assets = root.getAsJsonArray("assets") ?: return null
            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize = 0L

            for (el in assets) {
                val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val dlUrl = obj.get("browser_download_url")
                    ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (dlUrl.isNotBlank()) {
                    apkUrl = dlUrl
                    apkName = name
                    apkSize = obj.get("size")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L
                    break
                }
            }

            if (apkUrl.isNullOrBlank() || apkName.isNullOrBlank()) return null

            return AppReleaseInfo(
                tagName = tagName,
                versionName = tagName.removePrefix("v").removePrefix("V").trim(),
                releaseNotes = body.ifBlank { "Bug fixes and performance improvements." },
                apkDownloadUrl = apkUrl,
                apkFileName = apkName,
                apkSizeBytes = apkSize,
                htmlUrl = htmlUrl
            )
        }

        /**
         * Returns true if [candidate] is strictly newer than [current] using numeric semver comparison.
         */
        fun isNewerVersion(candidate: String, current: String): Boolean {
            val candParts = parseVersionParts(candidate)
            val currParts = parseVersionParts(current)
            val maxLen = maxOf(candParts.size, currParts.size)
            for (i in 0 until maxLen) {
                val c = candParts.getOrElse(i) { 0 }
                val cur = currParts.getOrElse(i) { 0 }
                if (c != cur) return c > cur
            }
            return false
        }

        private fun parseVersionParts(raw: String): List<Int> {
            return raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .split('.')
                .map { it.toIntOrNull() ?: 0 }
        }
    }
}
