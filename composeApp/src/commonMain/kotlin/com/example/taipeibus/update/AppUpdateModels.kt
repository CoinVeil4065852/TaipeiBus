package com.example.taipeibus.update

data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
)

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateCheckResult
    data object UpToDate : AppUpdateCheckResult
    data class Failed(val message: String) : AppUpdateCheckResult
}

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data class UpToDate(val checkedAtMillis: Long) : AppUpdateStatus
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateStatus
    data class Downloading(
        val info: AppUpdateInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : AppUpdateStatus

    data class NeedsInstallPermission(
        val info: AppUpdateInfo,
        val localFilePath: String,
    ) : AppUpdateStatus

    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val localFilePath: String,
    ) : AppUpdateStatus

    data class Error(
        val message: String,
        val info: AppUpdateInfo? = null,
    ) : AppUpdateStatus
}

data class AppUpdateState(
    val status: AppUpdateStatus = AppUpdateStatus.Idle,
    val showDialog: Boolean = false,
    val dismissedVersionTag: String? = null,
)

object AppVersionComparator {
    fun isNewerVersion(currentVersion: String, latestVersion: String): Boolean {
        val currentParts = parseNumericSegments(currentVersion)
        val latestParts = parseNumericSegments(latestVersion)
        if (currentParts.isEmpty() || latestParts.isEmpty()) return false

        val maxLen = maxOf(currentParts.size, latestParts.size)
        for (i in 0 until maxLen) {
            val c = currentParts.getOrElse(i) { 0 }
            val l = latestParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseNumericSegments(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (cleaned.isEmpty()) return emptyList()
        val segments = cleaned.split('.')
        val out = ArrayList<Int>(segments.size)
        for (seg in segments) {
            val n = seg.trim().toIntOrNull() ?: return emptyList()
            out.add(n)
        }
        return out
    }
}

object ReleaseSha256Parser {
    private val SHA256_REGEX = Regex(
        """SHA-256[:*\s`]+([0-9a-fA-F]{64})""",
        RegexOption.IGNORE_CASE,
    )

    fun extractSha256(releaseBody: String?): String? {
        if (releaseBody.isNullOrBlank()) return null
        return SHA256_REGEX.find(releaseBody)?.groupValues?.get(1)?.lowercase()
    }
}
