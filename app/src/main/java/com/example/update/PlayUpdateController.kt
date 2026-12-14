package com.example.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.BuildConfig
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class UpdateCheckStatus {
    SILENT_IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_REQUIRED
}

data class PlayUpdateUiState(
    val isUpdateLocked: Boolean = false,
    val status: UpdateCheckStatus = UpdateCheckStatus.SILENT_IDLE,
    val isLaunchingFlow: Boolean = false,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val requiredVersionCode: Int? = null,
    val closedTestingUrl: String = PlayUpdateController.CLOSED_TESTING_URL
)

/**
 * Native Google Play In-App Updates controller with zero external server dependency.
 *
 * Lifecycle guarantees:
 * 1. On startup & every foreground resume, queries Google Play directly (including Closed Testing track).
 * 2. If offline and no newer build was previously recorded -> sleeps silently without interrupting the user.
 * 3. As soon as Play reports a newer versionCode -> immediately persists the required version locally
 *    and activates the mandatory update lock (survives offline restarts until the app is actually updated).
 * 4. Tapping "Update App" launches Google Play's native in-app update flow first, falling back seamlessly
 *    to the embedded Google Play Closed Testing opt-in / store page whenever needed.
 */
class PlayUpdateController(context: Context) {

    private val appContext = context.applicationContext
    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(appContext)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedUpdateInfo: AppUpdateInfo? = null

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<PlayUpdateUiState> = _state.asStateFlow()

    private fun loadInitialState(): PlayUpdateUiState {
        val currentCode = BuildConfig.VERSION_CODE
        val persistedRequired = prefs.getInt(KEY_REQUIRED_VERSION_CODE, 0)

        return if (persistedRequired > currentCode) {
            PlayUpdateUiState(
                isUpdateLocked = true,
                status = UpdateCheckStatus.UPDATE_REQUIRED,
                currentVersionCode = currentCode,
                currentVersionName = BuildConfig.VERSION_NAME,
                requiredVersionCode = persistedRequired
            )
        } else {
            if (persistedRequired in 1..currentCode) {
                prefs.edit().remove(KEY_REQUIRED_VERSION_CODE).apply()
            }
            PlayUpdateUiState(
                isUpdateLocked = false,
                status = UpdateCheckStatus.SILENT_IDLE,
                currentVersionCode = currentCode,
                currentVersionName = BuildConfig.VERSION_NAME,
                requiredVersionCode = null
            )
        }
    }

    /**
     * Queries Google Play directly (including Closed Testing track).
     * Never blocks or shows errors if offline and no update was previously recorded.
     */
    fun checkForUpdate(
        resumeStalledUpdate: Boolean = true,
        updateFlowLauncher: ActivityResultLauncher<IntentSenderRequest>? = null,
        manualCheck: Boolean = false
    ) {
        val currentCode = BuildConfig.VERSION_CODE

        if (manualCheck) {
            _state.update { it.copy(status = UpdateCheckStatus.CHECKING) }
        }

        appUpdateManager.appUpdateInfo
            .addOnSuccessListener { info ->
                cachedUpdateInfo = info
                val availability = info.updateAvailability()
                val availableCode = info.availableVersionCode()

                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    runCatching { appUpdateManager.completeUpdate() }
                }

                val isNewerAvailable =
                    availability == UpdateAvailability.UPDATE_AVAILABLE ||
                        availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ||
                        availableCode > currentCode

                if (isNewerAvailable) {
                    val targetCode = maxOf(availableCode, currentCode + 1)
                    persistRequiredVersion(targetCode)
                    _state.update {
                        it.copy(
                            isUpdateLocked = true,
                            status = UpdateCheckStatus.UPDATE_REQUIRED,
                            requiredVersionCode = targetCode
                        )
                    }

                    // If an immediate in-app update was already started and stalled, resume it automatically.
                    if (
                        resumeStalledUpdate &&
                        availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS &&
                        updateFlowLauncher != null
                    ) {
                        startInAppFlowInternal(info, updateFlowLauncher, fallbackToStoreOnFailure = false)
                    }
                } else if (availability == UpdateAvailability.UPDATE_NOT_AVAILABLE && availableCode <= currentCode) {
                    clearRequiredVersion()
                    _state.update {
                        it.copy(
                            isUpdateLocked = false,
                            status = UpdateCheckStatus.UP_TO_DATE,
                            requiredVersionCode = null
                        )
                    }
                } else {
                    // Preserve persisted lock if it exists; otherwise sleep silently.
                    val persisted = prefs.getInt(KEY_REQUIRED_VERSION_CODE, 0)
                    val locked = persisted > currentCode
                    _state.update {
                        it.copy(
                            isUpdateLocked = locked,
                            status = if (locked) UpdateCheckStatus.UPDATE_REQUIRED else UpdateCheckStatus.SILENT_IDLE,
                            requiredVersionCode = if (locked) persisted else null
                        )
                    }
                }
            }
            .addOnFailureListener {
                // Offline, Play Store unavailable, or sideloaded build:
                // Sleep silently if no update was recorded; preserve lock if previously detected.
                val persisted = prefs.getInt(KEY_REQUIRED_VERSION_CODE, 0)
                val locked = persisted > currentCode
                _state.update {
                    it.copy(
                        isUpdateLocked = locked,
                        status = if (locked) UpdateCheckStatus.UPDATE_REQUIRED else UpdateCheckStatus.SILENT_IDLE,
                        requiredVersionCode = if (locked) persisted else null,
                        isLaunchingFlow = false
                    )
                }
            }
    }

    /**
     * Primary button action ("Оновити додаток" / "Update App"):
     * 1. Attempts Google Play native In-App Update flow inside the app first.
     * 2. Falls back to opening the Closed Testing track page in Google Play if needed.
     */
    fun triggerPrimaryUpdate(
        context: Context,
        updateFlowLauncher: ActivityResultLauncher<IntentSenderRequest>
    ) {
        _state.update { it.copy(isLaunchingFlow = true) }

        val existing = cachedUpdateInfo
        if (existing != null && canLaunchInAppFlow(existing)) {
            val started = startInAppFlowInternal(existing, updateFlowLauncher, fallbackToStoreOnFailure = false)
            if (started) return
        }

        // Refresh AppUpdateInfo live from Google Play, then launch in-app flow or open Closed Testing page.
        appUpdateManager.appUpdateInfo
            .addOnSuccessListener { info ->
                cachedUpdateInfo = info
                if (canLaunchInAppFlow(info)) {
                    val started = startInAppFlowInternal(info, updateFlowLauncher, fallbackToStoreOnFailure = false)
                    if (!started) {
                        _state.update { it.copy(isLaunchingFlow = false) }
                        openClosedTestingPage(context)
                    }
                } else {
                    _state.update { it.copy(isLaunchingFlow = false) }
                    openClosedTestingPage(context)
                }
            }
            .addOnFailureListener {
                _state.update { it.copy(isLaunchingFlow = false) }
                openClosedTestingPage(context)
            }
    }

    fun onInAppUpdateResult(
        resultCode: Int,
        updateFlowLauncher: ActivityResultLauncher<IntentSenderRequest>
    ) {
        _state.update { it.copy(isLaunchingFlow = false) }
        if (resultCode == Activity.RESULT_OK) {
            checkForUpdate(resumeStalledUpdate = false, updateFlowLauncher = updateFlowLauncher)
        } else {
            // User cancelled or Play flow returned an error: keep lock active and refresh info quietly.
            checkForUpdate(resumeStalledUpdate = false, updateFlowLauncher = updateFlowLauncher)
        }
    }

    /**
     * Opens the embedded Google Play Closed Testing track link, with safe fallback to Play Store listing.
     */
    fun openClosedTestingPage(context: Context) {
        val candidates = listOf(
            CLOSED_TESTING_URL,
            "market://details?id=${BuildConfig.APPLICATION_ID}",
            "https://play.google.com/store/apps/details?id=${BuildConfig.APPLICATION_ID}"
        )
        for (url in candidates) {
            val launched = runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return
        }
    }

    private fun canLaunchInAppFlow(info: AppUpdateInfo): Boolean {
        val avail = info.updateAvailability()
        val eligibleState =
            avail == UpdateAvailability.UPDATE_AVAILABLE ||
                avail == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
        return eligibleState && (
            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) ||
                info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
            )
    }

    private fun startInAppFlowInternal(
        info: AppUpdateInfo,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        fallbackToStoreOnFailure: Boolean
    ): Boolean {
        val updateType = when {
            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
            else -> return false
        }
        return runCatching {
            val options = AppUpdateOptions.newBuilder(updateType).build()
            appUpdateManager.startUpdateFlowForResult(info, launcher, options)
        }.getOrElse {
            _state.update { it.copy(isLaunchingFlow = false) }
            if (fallbackToStoreOnFailure) {
                openClosedTestingPage(appContext)
            }
            false
        }
    }

    private fun persistRequiredVersion(versionCode: Int) {
        val existing = prefs.getInt(KEY_REQUIRED_VERSION_CODE, 0)
        if (versionCode > existing) {
            prefs.edit().putInt(KEY_REQUIRED_VERSION_CODE, versionCode).apply()
        }
    }

    private fun clearRequiredVersion() {
        prefs.edit().remove(KEY_REQUIRED_VERSION_CODE).apply()
    }

    companion object {
        private const val PREFS_NAME = "foliodesk_play_update_gate"
        private const val KEY_REQUIRED_VERSION_CODE = "required_version_code"

        /**
         * Canonical Google Play Closed Testing opt-in & update URL bound to this app's package ID.
         */
        const val CLOSED_TESTING_URL: String =
            "https://play.google.com/apps/testing/${BuildConfig.APPLICATION_ID}"
    }
}
