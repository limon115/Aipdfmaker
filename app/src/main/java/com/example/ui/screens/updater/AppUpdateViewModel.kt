package com.example.ui.screens.updater

import android.app.Application
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.datastore.AiSettingsDataStore
import com.example.domain.services.updater.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class AppUpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val dataStore = AiSettingsDataStore(application)
    private val releaseService = GitHubReleaseService()
    private val validationService = ApkValidationService(application)
    private val installerService = ApkInstallerService(application)

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _githubToken = MutableStateFlow("")
    private val _includePrereleases = MutableStateFlow(true)
    val includePrereleases: StateFlow<Boolean> = _includePrereleases.asStateFlow()

    val currentVersionName: String
    val currentVersionCode: Long

    init {
        val info = runCatching { application.packageManager.getPackageInfo(application.packageName, 0) }.getOrNull()
        currentVersionName = info?.versionName ?: "1.0"
        currentVersionCode = info?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 1L
        ApkInstallerService.cleanupUpdatesDir(application)
        viewModelScope.launch {
            dataStore.aiSettingsFlow.collectLatest { s ->
                _githubToken.value = s.githubToken
                _includePrereleases.value = s.preReleaseUpdates
            }
        }
    }

    fun checkForUpdates() {
        val cur = _updateState.value
        if (cur is UpdateState.Checking || cur is UpdateState.Downloading) return
        _updateState.value = UpdateState.Checking
        viewModelScope.launch {
            releaseService.fetchReleases(_includePrereleases.value, _githubToken.value)
                .onSuccess { list ->
                    _updateState.value = if (list.isEmpty()) {
                        UpdateState.NoReleases(currentVersionName, currentVersionCode)
                    } else {
                        UpdateState.ReleasesLoaded(list, currentVersionName, currentVersionCode)
                    }
                }
                .onFailure { e ->
                    _updateState.value = UpdateState.Error(e.message ?: "Failed to check GitHub Releases.")
                }
        }
    }

    fun downloadAndPrepareRelease(release: GitHubRelease) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val dir = File(ctx.filesDir, "updates").apply { mkdirs() }
            val apk = File(dir, "DocMorph-${release.tagName}.apk")
            _updateState.value = UpdateState.Downloading(release, 0f, 0L, release.assetSizeBytes)

            val dl = releaseService.downloadReleaseApk(release, apk, _githubToken.value) { done, total, speed ->
                val p = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _updateState.value = UpdateState.Downloading(release, p, done, total, speed)
            }
            if (dl.isFailure) {
                _updateState.value = UpdateState.Error(dl.exceptionOrNull()?.message ?: "Download failed.")
                return@launch
            }

            _updateState.value = UpdateState.Validating
            val v = validationService.validateApk(apk)
            if (!v.isValid) {
                apk.delete()
                _updateState.value = UpdateState.Error("APK validation failed: ${v.statusMessage}")
                return@launch
            }
            _updateState.value = UpdateState.ReadyToInstall(release, apk, v)
        }
    }

    fun installApk(apkFile: File) {
        if (!installerService.canRequestPackageInstalls()) {
            installerService.openUnknownSourcesSettings()
            return
        }
        _updateState.value = UpdateState.Installing
        installerService.installApk(apkFile).onFailure { e ->
            _updateState.value = UpdateState.Error("Installation failed: ${e.message}")
        }
    }

    fun onResumeCheck() {
        val ctx = getApplication<Application>()
        val code = runCatching {
            PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
        }.getOrDefault(currentVersionCode)
        if (code > currentVersionCode) ApkInstallerService.cleanupUpdatesDir(ctx)
    }

    fun canRequestPackageInstalls(): Boolean = installerService.canRequestPackageInstalls()
    fun openInstallPermissionSettings() = installerService.openUnknownSourcesSettings()
    fun resetState() {
        ApkInstallerService.cleanupUpdatesDir(getApplication())
        _updateState.value = UpdateState.Idle
    }
}
