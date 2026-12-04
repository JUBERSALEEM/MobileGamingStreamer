package com.arcstream.studio.capture

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Screen sharing for a scene source.
 *
 * ## Why this file exists
 *
 * A `SCREEN` source used to be a grey rectangle with a glyph in it: there was no route from "add a
 * screen share" to an actual display, so the source could be placed, named, resized and saved and still
 * show nothing. This module is that route. It turns a tap into a real, live [MediaProjection] — the
 * Android API for reading a device's own display — and keeps it alive while the source exists.
 *
 * ## What the app is allowed to do, and what it is not
 *
 * `MediaProjection` is granted by the **system consent dialog**, per session, and can be revoked by the
 * user or the system at any time. Nothing here asks for a broad permission: there is no
 * `READ_FRAME_BUFFER`, no accessibility service and no hidden capture. The user sees the standard
 * "Start recording or casting?" sheet and can decline; declining is a normal outcome that the UI reports
 * rather than retries.
 *
 * On Android 14+ a projection is only usable while a foreground service of type `mediaProjection` is
 * running, which is why the capture session starts one. That is also the honest behaviour for a
 * broadcast app: a screen read is never a background sampler.
 */
object ScreenCapture {

    /**
     * Where a projection is in its life.
     *
     * Modelled as a value rather than as a few booleans because the UI has to answer "can I add a screen
     * source right now?" — and the answer differs for each of these. [DENIED] is separated from [IDLE]
     * on purpose: a declined dialog must be *reported* once, not forgotten, or the tap appears to have
     * done nothing at all.
     */
    enum class State {
        /** No projection, and none has been requested this session. */
        IDLE,

        /** The system dialog is on screen. */
        REQUESTING,

        /** A projection is live and its frames are being read. */
        LIVE,

        /** The user declined the system dialog. */
        DENIED,

        /** A projection that was live has stopped — by the user, by the system, or by the source leaving. */
        ENDED
    }

    /** A live projection, or the reason there is not one. */
    data class Session(
        val state: State = State.IDLE,
        /** The display's own pixel size at the moment consent was given; zero until the service reports. */
        val width: Int = 0,
        val height: Int = 0
    ) {
        /** Width ÷ height of the display being shared, for stretching the frame into its box. */
        val aspect: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 16f / 9f

        /** The line a source card shows. Never claims a projection that is not live. */
        val statusLine: String
            get() = when (state) {
                State.IDLE -> "Not sharing. Tap to choose this screen."
                State.REQUESTING -> "Waiting for system consent…"
                State.LIVE ->
                    if (width > 0) "Sharing this display · ${width}×${height}"
                    else "Sharing this display · starting…"
                State.DENIED -> "Permission declined. Tap to try again."
                State.ENDED -> "Sharing stopped. Tap to restart."
            }
    }

    /**
     * The projection manager, or null on a device that does not offer one.
     *
     * `MediaProjectionManager` is a system service; it is absent on some builds and in restricted
     * profiles. Everything therefore treats "no capture on this device" as a state, not a crash.
     */
    fun manager(context: Context): MediaProjectionManager? =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager

    /** The intent that shows the system consent dialog. */
    fun requestIntent(context: Context): Intent? = manager(context)?.createScreenCaptureIntent()

    /** The foreground-service permission a projection needs on Android 14+, if any. */
    val foregroundServicePermission: String?
        get() = if (Build.VERSION.SDK_INT >= 34) {
            Manifest.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION
        } else {
            null
        }

    /**
     * `POST_NOTIFICATIONS` on 33+, or null where it does not exist.
     *
     * This is not optional decoration. On 33+ a foreground service still **runs** without this
     * permission, but its notification is never posted: the share appears only in the FGS Task Manager
     * and there is no visible control anywhere in the shade. That is exactly the report — the status bar
     * showed a capture indicator, the notification panel showed nothing — and it was caused by this build
     * launching the consent dialog without ever asking for the notification permission first.
     */
    val notificationPermission: String?
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null

    /** Whether the share's notification can actually be shown. Always true below 33. */
    fun canPostNotifications(context: Context): Boolean {
        val permission = notificationPermission ?: return true
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * The system notification settings for this app.
     *
     * The escape hatch for the one case a runtime request cannot fix: the user tapped "Don't allow"
     * twice, or denied it on an earlier build, after which the system no longer shows the dialog at all.
     * A setting that silently does nothing is worse than one that explains itself and offers the route.
     */
    fun notificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Whether the projection service may be started.
     *
     * The type permission is normal on 34+ and granted at install, but it is checked anyway: a share that
     * fails deep inside `startForeground` throws and takes the app with it, whereas a check here fails
     * with a sentence the user can act on.
     */
    fun canStartService(context: Context): Boolean {
        val permission = foregroundServicePermission ?: return true
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Stop a projection.
     *
     * Called from every exit path. A projection dropped without stopping keeps the system's
     * screen-capture indicator on — the one visible lie this module can tell — so nothing here relies on
     * the garbage collector.
     */
    fun stop(projection: MediaProjection?) {
        runCatching { projection?.stop() }
    }
}

/**
 * The screen-share handle: state plus three actions.
 *
 * It is a value, not an event bus, so a caller never keeps a parallel copy of "did it work".
 */
class ScreenShareHandle internal constructor(
    val session: () -> ScreenCapture.Session,
    val request: () -> Unit,
    val stop: () -> Unit,
    /** True when a share can run but its notification is blocked by the system. */
    val notificationsBlocked: () -> Boolean = { false },
    /** Opens this app's notification settings — the only fix once the dialog has stopped appearing. */
    val openNotificationSettings: () -> Unit = {}
)

/**
 * Wires the system consent flow into Compose.
 *
 * The consent dialog is an activity result, so this must be composed at a scope that survives the dialog
 * — the editor page, exactly like the gallery picker beside it. Requesting it from a sheet that is being
 * removed would lose the answer.
 *
 * @param onStateChange told on every transition, so a page can report a decline once.
 */
@Composable
fun rememberScreenShare(
    onStateChange: (ScreenCapture.State) -> Unit = {}
): ScreenShareHandle {
    val context = LocalContext.current
    val currentOnStateChange by rememberUpdatedState(onStateChange)
    var session by remember {
        val activeSize = ScreenCaptureRegistry.displaySize
        val active = ScreenCaptureRegistry.diagnostics.value.sessionState == "capturing"
        mutableStateOf(
            if (active) ScreenCapture.Session(
                state = ScreenCapture.State.LIVE,
                width = activeSize?.first ?: 0,
                height = activeSize?.second ?: 0
            ) else ScreenCapture.Session()
        )
    }

    var grantedNotifications by remember { mutableStateOf(ScreenCapture.canPostNotifications(context)) }
    var pendingRequest by remember { mutableStateOf(false) }
    /**
     * The consent launch itself, remembered so the permission callback can invoke it.
     *
     * The permission dialog is answered on a later frame than the tap, and a composable-local lambda
     * captured directly by that callback would be a stale closure over the state at tap time.
     */
    var consentLauncher: (() -> Unit)? = null

    val contextForPermission = context
    // The notification permission is asked **first**, and the consent dialog only after it is answered.
    //
    // Order matters: the foreground service must post its notification the moment it starts, and on 33+
    // the permission can only be requested by an activity that is in the foreground. Asking afterwards
    // (or not at all, as this build did) leaves a running projection with no visible control — the
    // complaint that started this change.
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Granted or not, the share proceeds: the projection is legal either way. What changes is whether
        // the user can see and stop it from the shade, so a refusal is surfaced in the editor instead of
        // being allowed to block a feature it does not actually gate.
        grantedNotifications = ScreenCapture.canPostNotifications(contextForPermission)
        if (pendingRequest) {
            pendingRequest = false
            consentLauncher?.invoke()
        }
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null || ScreenCapture.manager(context) == null) {
            session = ScreenCapture.Session(state = ScreenCapture.State.DENIED)
            return@rememberLauncherForActivityResult
        }
        // The consent result is handed to the **service**, not turned into a projection here. On 14+ a
        // projection is only valid while the foreground service runs, and creating it in the composable
        // first leaves a window in which the system can revoke it before anything is allowed to use it.
        val started = runCatching {
            ContextCompat.startForegroundService(
                context,
                ScreenCaptureService.intentFor(context, result.resultCode, data)
            )
        }
        if (started.isFailure) {
            session = ScreenCapture.Session(state = ScreenCapture.State.DENIED)
            return@rememberLauncherForActivityResult
        }
        session = ScreenCapture.Session(state = ScreenCapture.State.REQUESTING)
    }

    // The service is the shared source authority, not whichever scene was opened last.
    // Observe lifecycle/size only (not every frame), including a share started by another editor.
    val sharedSession by remember { derivedStateOf {
        val state = ScreenCaptureRegistry.diagnostics.value.sessionState
        val size = ScreenCaptureRegistry.displaySize
        ScreenCapture.Session(when (state) {
            "capturing" -> ScreenCapture.State.LIVE
            "starting" -> ScreenCapture.State.REQUESTING
            "stopped" -> ScreenCapture.State.ENDED
            else -> ScreenCapture.State.IDLE
        }, size?.first ?: 0, size?.second ?: 0)
    } }
    LaunchedEffect(sharedSession) {
        if (sharedSession.state != ScreenCapture.State.IDLE) session = sharedSession
    }
    LaunchedEffect(session.state) { currentOnStateChange(session.state) }

    fun reuseSharedCapture(): Boolean {
        val state = ScreenCaptureRegistry.diagnostics.value.sessionState
        if (state != "capturing" && state != "starting") return false
        val size = ScreenCaptureRegistry.displaySize
        session = ScreenCapture.Session(if (state == "capturing") ScreenCapture.State.LIVE
            else ScreenCapture.State.REQUESTING, size?.first ?: 0, size?.second ?: 0)
        return true
    }

    // The consent launch, as one action both the tap and the permission callback can call. Assigned
    // rather than remembered: it is a plain function value used inside callbacks, not composable state.
    consentLauncher = consent@{
        if (reuseSharedCapture()) return@consent
        val intent = ScreenCapture.requestIntent(context)
        if (intent == null) {
            session = ScreenCapture.Session(state = ScreenCapture.State.DENIED)
        } else {
            session = ScreenCapture.Session(state = ScreenCapture.State.REQUESTING)
            runCatching { launcher.launch(intent) }.onFailure {
                session = ScreenCapture.Session(state = ScreenCapture.State.DENIED)
            }
        }
    }

    return ScreenShareHandle(
        session = { session },
        request = {
            when {
                reuseSharedCapture() -> Unit
                session.state == ScreenCapture.State.REQUESTING || pendingRequest -> Unit

                // No projection service on this device: report it rather than launching a dialog whose
                // answer could never be used.
                ScreenCapture.requestIntent(context) == null || !ScreenCapture.canStartService(context) ->
                    session = ScreenCapture.Session(state = ScreenCapture.State.DENIED)

                // The notification permission is answered first. Without it the share runs invisibly, so
                // this is part of the share flow, not a separate onboarding step.
                !ScreenCapture.canPostNotifications(context) -> {
                    pendingRequest = true
                    notificationLauncher.launch(ScreenCapture.notificationPermission!!)
                }

                else -> consentLauncher?.invoke()
            }
        },
        stop = {
            ScreenCaptureRegistry.ended("sharing stopped by user")
            runCatching { ScreenCaptureService.stop(context) }
            session = ScreenCapture.Session(state = ScreenCapture.State.ENDED)
        },
        notificationsBlocked = { !grantedNotifications },
        openNotificationSettings = {
            runCatching { context.startActivity(ScreenCapture.notificationSettingsIntent(context)) }
        }
    )
}
