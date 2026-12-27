package com.dculus.vesper.core.update

import android.annotation.SuppressLint
import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/**
 * Google Play in-app updates for one activity: a flexible offer normally, and an immediate update when this version is
 * below the minimum ([UpdateGate]). Create it before `super.onCreate` finishes (it registers an
 * activity-result launcher), then show [UpdatePrompt] from the content. It checks on every resume, so it also picks
 * up an update that finished downloading while the app was in the background.
 *
 * Does nothing when the app was not installed from Play (Dev builds, sideloads): Play answers "not available".
 */
class InAppUpdateController(
    private val activity: ComponentActivity,
) : DefaultLifecycleObserver {
    private val manager: AppUpdateManager = AppUpdateManagerFactory.create(activity)
    private val _ui = MutableStateFlow(UpdateUi.NONE)
    val ui: StateFlow<UpdateUi> = _ui.asStateFlow()

    private val _required = MutableStateFlow(false)
    val required: StateFlow<Boolean> = _required.asStateFlow()

    private var info: AppUpdateInfo? = null

    // Kept while a fresh info is loading (or a check fails), so the required screen does not flicker away.
    private var snapshot: UpdateSnapshot? = null
    private var minimumVersion: Long? = null

    // A tap on "Update" that is waiting for a fresh info.
    private var startWhenChecked = false
    private var checking = false
    private val installedFromPlay = activity.isInstalledFromPlay()
    private val minimumSource = MinimumVersionSource(activity.applicationContext)
    private val installedVersion =
        PackageInfoCompat.getLongVersionCode(activity.packageManager.getPackageInfo(activity.packageName, 0))

    // Both apps use a plain ComponentActivity (no fragments), so lint's Fragment-version check does not apply.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val launcher =
        activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            when (result.resultCode) {
                Activity.RESULT_OK -> {
                    Unit
                }

                // The person said no in Play's dialog: stay quiet for this version until the next launch.
                // A cancel that carries the send exception is Play failing to open, not a decline.
                Activity.RESULT_CANCELED -> {
                    if (result.data?.hasExtra(
                            ActivityResultContracts.StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION,
                        ) ==
                        true
                    ) {
                        retry()
                    } else {
                        dismiss()
                    }
                }

                // Play could not confirm (not a decline): offer it again.
                else -> {
                    retry()
                }
            }
        }

    private val listener =
        InstallStateUpdatedListener { state ->
            when (state.installStatus()) {
                InstallStatus.DOWNLOADING, InstallStatus.PENDING -> _ui.value = UpdateUi.DOWNLOADING
                InstallStatus.DOWNLOADED -> _ui.value = UpdateUi.DOWNLOADED
                InstallStatus.FAILED, InstallStatus.CANCELED -> _ui.value = UpdateUi.NONE
                else -> Unit
            }
        }

    init {
        activity.lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        manager.registerListener(listener)
        minimumSource.start {
            minimumVersion = it
            refreshRequired()
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        manager.unregisterListener(listener)
        minimumSource.stop()
    }

    override fun onResume(owner: LifecycleOwner) = check()

    /** Asks Play again; every retry needs a fresh [AppUpdateInfo], an used one is rejected. */
    private fun check() {
        // One at a time: the running check serves a pending tap, and no other can drop it.
        if (checking) return
        checking = true
        manager
            .appUpdateInfo
            .addOnSuccessListener { latest ->
                checking = false
                info = latest
                val current = latest.toSnapshot()
                snapshot = current
                refreshRequired()
                val next = updateUi(current, declinedVersion)
                // A check that started before the download finished must not hide the restart prompt.
                if (!(_ui.value == UpdateUi.DOWNLOADED && next != UpdateUi.DOWNLOADED)) _ui.value = next
                if (startWhenChecked) {
                    startWhenChecked = false
                    if (_required.value) startRequiredUpdate()
                }
            }.addOnFailureListener {
                checking = false
                startWhenChecked = false
                Timber.d(it, "In-app update check failed")
            }
    }

    private fun refreshRequired() {
        _required.value = installedFromPlay && updateRequired(installedVersion, minimumVersion, snapshot)
    }

    /** The used info cannot start another flow: drop it and offer again only once Play returns a fresh one. */
    private fun retry() {
        info = null
        if (_ui.value == UpdateUi.AVAILABLE) _ui.value = UpdateUi.NONE
        check()
    }

    /** Starts the background download; Play shows its own confirmation first. */
    fun startUpdate() {
        val latest = info ?: return
        val started =
            runCatching {
                manager.startUpdateFlowForResult(
                    latest,
                    launcher,
                    AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build(),
                )
            }.onFailure { Timber.w(it, "Could not start the in-app update") }.getOrDefault(false)
        // Hide the sheet while Play's dialog is up; if the flow did not start, check again for a fresh offer.
        if (started) _ui.value = UpdateUi.NONE else retry()
    }

    /** Play's full-screen update; it downloads, installs and restarts the app. */
    fun startRequiredUpdate() {
        if (snapshot?.downloaded == true) {
            completeUpdate()
            return
        }
        val latest = info
        if (latest == null) {
            startWhenChecked = true
            check()
            return
        }
        runCatching {
            manager.startUpdateFlowForResult(
                latest,
                launcher,
                AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build(),
            )
        }.onFailure { Timber.w(it, "Could not start the required update") }
        // The info is used up either way.
        retry()
    }

    /** Installs the downloaded update and restarts the app. */
    fun completeUpdate() {
        manager.completeUpdate()
    }

    /** "Not now": hides the sheet and does not offer the same version again until the next launch. */
    fun dismiss() {
        // No offer loaded yet (the activity was recreated while Play's dialog was open): nothing to remember.
        info?.availableVersionCode()?.let { declinedVersion = it }
        // Also closes the restart sheet; it returns on the next resume, the update stays downloaded.
        if (_ui.value == UpdateUi.AVAILABLE || _ui.value == UpdateUi.DOWNLOADED) _ui.value = UpdateUi.NONE
    }

    private fun AppUpdateInfo.toSnapshot() =
        UpdateSnapshot(
            updateAvailable = updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE,
            flexibleAllowed = isUpdateTypeAllowed(AppUpdateType.FLEXIBLE),
            downloading = installStatus() == InstallStatus.DOWNLOADING || installStatus() == InstallStatus.PENDING,
            downloaded = installStatus() == InstallStatus.DOWNLOADED,
            availableVersionCode = availableVersionCode(),
            immediateAllowed = isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
            // Stays set while it downloads, so leaving Play's screen does not open the app up again.
            immediateInProgress = updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS,
        )
}

// Process-wide, so a rotation (a new controller) does not bring a declined offer back.
private var declinedVersion: Int? = null
