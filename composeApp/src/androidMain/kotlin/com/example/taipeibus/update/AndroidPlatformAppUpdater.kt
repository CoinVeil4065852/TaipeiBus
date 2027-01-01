package com.example.taipeibus.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.taipeibus.data.NetworkClient
import com.example.taipeibus.platform.PlatformAppUpdater
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class AndroidPlatformAppUpdater(context: Context) : PlatformAppUpdater {
    private val appContext = context.applicationContext

    override val supportsInAppUpdate: Boolean = true

    override suspend fun checkForUpdate(currentVersionName: String): AppUpdateCheckResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = NetworkClient.getClient(appContext)
                val req = Request.Builder()
                    .url(GITHUB_LATEST_RELEASE_URL)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "TaipeiBusAndroid/$currentVersionName")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@runCatching AppUpdateCheckResult.Failed("GitHub API HTTP ${resp.code}")
                    }
                    val body = resp.body.string()
                    parseGitHubReleaseJson(
                        json = body,
                        currentVersionName = currentVersionName,
                        supportedAbis = Build.SUPPORTED_ABIS.toList(),
                    )
                }
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                AppUpdateCheckResult.Failed(err.message ?: "檢查更新失敗")
            }
        }

    override suspend fun downloadUpdateApk(
        info: AppUpdateInfo,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val updatesDir = File(appContext.cacheDir, APK_UPDATES_DIR).apply { mkdirs() }
        val safeName = info.apkAssetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
        val tmpFile = File(updatesDir, "$safeName.tmp")
        val finalFile = File(updatesDir, safeName)
        if (tmpFile.exists()) tmpFile.delete()

        val client = NetworkClient.getClient(appContext)
        val req = Request.Builder()
            .url(info.apkDownloadUrl)
            .cacheControl(APK_DOWNLOAD_CACHE_CONTROL)
            .header("User-Agent", "TaipeiBusAndroid/update")
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("APK 下載失敗 (HTTP ${resp.code})")
                }
                val contentLength =
                    resp.body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastEmitMs = 0L
                onProgress(0L, contentLength)

                resp.body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 60L || (contentLength > 0L && downloaded >= contentLength)) {
                                lastEmitMs = now
                                onProgress(downloaded, contentLength)
                            }
                        }
                        output.flush()
                    }
                }

                onProgress(downloaded, contentLength)

                val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                val expectedSha256 = info.expectedSha256?.lowercase()
                if (expectedSha256 != null && actualSha256 != expectedSha256) {
                    tmpFile.delete()
                    throw IllegalStateException("APK 校驗碼不相符，已中止安裝。")
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            // Remove older APKs
            updatesDir.listFiles()?.forEach { f ->
                if (f != finalFile) f.delete()
            }
            finalFile.absolutePath
        } catch (ce: CancellationException) {
            tmpFile.delete()
            throw ce
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        }
    }

    override fun canRequestPackageInstalls(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                appContext.packageManager.canRequestPackageInstalls()
    }

    override fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(intent) }
        }
    }

    override fun launchApkInstaller(localFilePath: String): Boolean {
        val file = File(localFilePath)
        if (!file.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override fun openReleasePage(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    override fun cleanupDownloadedApks() {
        val updatesDir = File(appContext.cacheDir, APK_UPDATES_DIR)
        if (updatesDir.exists()) {
            updatesDir.listFiles()?.forEach { it.delete() }
        }
    }

    companion object {
        const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/CoinVeil4065852/TaipeiBus/releases/latest"
        private const val APK_UPDATES_DIR = "apk_updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private val APK_DOWNLOAD_CACHE_CONTROL = CacheControl.Builder()
            .noCache()
            .noStore()
            .build()

        internal fun parseGitHubReleaseJson(
            json: String,
            currentVersionName: String,
            supportedAbis: List<String> = emptyList(),
        ): AppUpdateCheckResult {
            val root =
                runCatching { JsonParser.parseString(json) }.getOrNull()?.takeIf { it.isJsonObject }
                    ?.asJsonObject ?: return AppUpdateCheckResult.Failed("無效的更新資訊格式")

            val tagName =
                root.get("tag_name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            if (tagName.isEmpty()) {
                return AppUpdateCheckResult.Failed("找不到最新發布版本標籤")
            }

            if (!AppVersionComparator.isNewerVersion(currentVersionName, tagName)) {
                return AppUpdateCheckResult.UpToDate
            }

            val assets = root.getAsJsonArray("assets")
                ?: return AppUpdateCheckResult.Failed("此版本未附帶可安裝的 APK 檔案")

            data class ApkAsset(val name: String, val url: String, val size: Long)

            val apkAssets = ArrayList<ApkAsset>()
            for (elem in assets) {
                if (!elem.isJsonObject) continue
                val obj = elem.asJsonObject
                val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val url =
                    obj.get("browser_download_url")?.takeIf { !it.isJsonNull }?.asString?.trim()
                        .orEmpty()
                val size = obj.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                    apkAssets.add(ApkAsset(name = name, url = url, size = size))
                }
            }
            if (apkAssets.isEmpty()) {
                return AppUpdateCheckResult.Failed("此版本未附帶可安裝的 APK 檔案")
            }

            val chosenAsset = supportedAbis.firstNotNullOfOrNull { abi ->
                apkAssets.firstOrNull { it.name.contains(abi, ignoreCase = true) }
            } ?: apkAssets.firstOrNull { it.name.contains("universal", ignoreCase = true) }
            ?: apkAssets.first()

            val title = root.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "TaipeiBus $tagName"
            val body = root.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val htmlUrl =
                root.get("html_url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()

            return AppUpdateCheckResult.UpdateAvailable(
                AppUpdateInfo(
                    tagName = tagName,
                    versionName = tagName.removePrefix("v").removePrefix("V"),
                    title = title,
                    releaseNotes = body.trim(),
                    htmlUrl = htmlUrl,
                    apkAssetName = chosenAsset.name,
                    apkDownloadUrl = chosenAsset.url,
                    apkSizeBytes = chosenAsset.size,
                    expectedSha256 = ReleaseSha256Parser.extractSha256(body),
                ),
            )
        }
    }
}
