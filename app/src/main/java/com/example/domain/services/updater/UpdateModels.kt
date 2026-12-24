package com.example.domain.services.updater

import java.io.File
import java.util.Locale

data class GitHubRelease(
    val id: Long,
    val tagName: String,
    val name: String,
    val body: String,
    val publishedAt: String,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val assetName: String,
    val assetSizeBytes: Long,
    val downloadUrl: String,
    val formattedSize: String,
    val formattedDate: String
)

data class ValidationResult(
    val isValid: Boolean,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isPackageMatch: Boolean,
    val isSignatureMatch: Boolean,
    val statusMessage: String
)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class ReleasesLoaded(
        val releases: List<GitHubRelease>,
        val currentVersionName: String,
        val currentVersionCode: Long,
        val lastChecked: Long = System.currentTimeMillis()
    ) : UpdateState()
    data class NoReleases(
        val currentVersionName: String,
        val currentVersionCode: Long
    ) : UpdateState()
    data class Downloading(
        val release: GitHubRelease,
        val progress: Float,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long = 0L
    ) : UpdateState()
    data object Validating : UpdateState()
    data class ReadyToInstall(
        val release: GitHubRelease,
        val apkFile: File,
        val validation: ValidationResult
    ) : UpdateState()
    data object Installing : UpdateState()
    data class Error(val message: String) : UpdateState()
}

fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    bytes > 0L -> "$bytes B"
    else -> "Unknown size"
}

fun formatDownloadSpeed(bytesPerSec: Long): String = when {
    bytesPerSec >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
    bytesPerSec >= 1024L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
    bytesPerSec > 0L -> "$bytesPerSec B/s"
    else -> "-- MB/s"
}
