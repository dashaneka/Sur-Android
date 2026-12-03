package io.github.rajnish.sur.data

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    val size: Long = 0L,
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

data class SurUpdateInfo(
    val latestVersion: String,
    val title: String,
    val notes: String,
    val apkUrl: String?,
    val apkSizeBytes: Long,
    val releasePageUrl: String,
    val isUpdateAvailable: Boolean,
)

data class SurUpdateUiState(
    val currentVersion: String = "",
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val info: SurUpdateInfo? = null,
    val statusMessage: String? = null,
    val error: String? = null,
)

/**
 * Checks GitHub Releases (`dashaneka/Sur-Android`) for newer versions, downloads the universal APK
 * into `cacheDir/updates/`, and launches Android's native package installer via FileProvider.
 */
object SurUpdater {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/dashaneka/Sur-Android/releases/latest"
    private val json = Json { ignoreUnknownKeys = true }

    fun currentVersionName(context: Context): String {
        return try {
            val pm = context.packageManager
            val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            pkg.versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    suspend fun checkForUpdate(context: Context): SurUpdateInfo = withContext(Dispatchers.IO) {
        val current = currentVersionName(context)
        val req = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Sur-Android/$current")
            .build()

        YouTubeRepository.sharedHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("GitHub check failed (HTTP ${resp.code})")
            }
            val body = resp.body?.string() ?: throw IOException("Empty update response")
            val dto = json.decodeFromString<GitHubReleaseDto>(body)
            val latestClean = dto.tagName.trim().removePrefix("v").removePrefix("V")
            val apkAsset = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
            val hasNewer = compareSemver(latestClean, current) > 0
            SurUpdateInfo(
                latestVersion = latestClean.ifBlank { dto.tagName },
                title = dto.name.ifBlank { "Sur ${dto.tagName}" },
                notes = dto.body.trim(),
                apkUrl = apkAsset?.downloadUrl?.takeIf { it.isNotBlank() },
                apkSizeBytes = apkAsset?.size ?: 0L,
                releasePageUrl = dto.htmlUrl.ifBlank { "https://github.com/dashaneka/Sur-Android/releases/latest" },
                isUpdateAvailable = hasNewer,
            )
        }
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.applicationContext.cacheDir, "updates").apply { mkdirs() }
        // Clean up any stale previous update APKs first
        updatesDir.listFiles()?.forEach { it.delete() }
        val target = File(updatesDir, "sur-update.apk")

        val req = Request.Builder()
            .url(apkUrl)
            .header("User-Agent", "Sur-Android/${currentVersionName(context)}")
            .build()

        YouTubeRepository.sharedHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Download failed (HTTP ${resp.code})")
            }
            val body = resp.body ?: throw IOException("Empty APK body")
            val total = body.contentLength()
            var copied = 0L
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        copied += read
                        if (total > 0L) {
                            onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }
        }
        onProgress(1f)
        target
    }

    fun launchInstaller(context: Context, apkFile: File) {
        val appCtx = context.applicationContext
        val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appCtx.startActivity(intent)
    }

    fun compareSemver(a: String, b: String): Int {
        val pa = a.trim().removePrefix("v").removePrefix("V").split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val pb = b.trim().removePrefix("v").removePrefix("V").split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
