package com.smarttvsafety.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import android.graphics.Bitmap
import android.graphics.Matrix
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Plays a video full screen like a TV. The front camera is analysed ON THE DEVICE ONLY:
 * no preview, no image is saved or sent. Only one number (face width / image width) is used.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var video: VideoView
    private lateinit var ui: ScreenUi
    private val controller = ProximityController()
    private val lightWatch = LightWatch()
    // Camera-blind guard: says out loud when the lens is covered or the permission is gone.
    private val blindWatch = BlindWatch()
    @Volatile private var blind = BlindState.CLEAR
    @Volatile private var hasCamPerm = false
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    /**
     * The executor the camera and ML Kit are handed. Their results can arrive after this activity is
     * gone, and a task that can no longer be run is dropped instead of crashing the app with a
     * RejectedExecutionException. A cancelled frame is fine; a crash is not.
     */
    private val executor = DroppingExecutor(analysisExecutor)
    private val detectorDelegate = lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder().enableTracking()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.1f).build()
        )
    }
    private val detector: com.google.mlkit.vision.face.FaceDetector get() = detectorDelegate.value
    private val tracker = ScoreTracker()
    // Updates run on their own thread so they can never delay the camera analysis thread or the UI.
    private val checkExecutor = Executors.newSingleThreadExecutor()
    private val releaseFetcher = ReleaseFetcher()
    private var verifiedRelease: UpdateInfo? = null // check worker only
    private var pendingUpdate: UpdateInfo? = null
    private var rejectedUpdate: UpdateInfo? = null
    private var downloadedApk: java.io.File? = null
    private var downloading = false
    private var downloadStatus = ""
    private var foreground = false
    private var checkRequest: Future<*>? = null
    private var existingFileCheck: Future<*>? = null
    private var checkGeneration = 0L
    private var manualCheck = false
    private val updatePoll = object : Runnable {
        override fun run() {
            if (!foreground || !autoUpdateOn) return
            checkForUpdate(manual = false)
            handler.postDelayed(this, UPDATE_POLL_INTERVAL_MS)
        }
    }
    private var classifier: AgeClassifier? = null
    private var classifierError: String? = null
    private val slowGuard = SlowGuard()
    @Volatile private var mode = Mode.ALL
    private val hideRunnable = Runnable { ui.showControls(false) }
    private var lastOff = false
    // Spoken distance warnings: pure decision logic plus the player that ducks the video.
    private val warnings = VoiceWarnings()
    private var proximityAlertSettings = ProximityAlertSettings()
    /** The quiet pause after he leaves the danger screen before it may cover the picture again. */
    private val dangerGrace = DangerGrace()
    /** Automatic update check and download, with its own switch. */
    @Volatile private var autoUpdateOn = true
    /** Open the installer by itself once the download is ready: off by default, a separate choice. */
    @Volatile private var autoInstallOn = false
    /** He asked for this download himself, so it may run even with automatic updates switched off. */
    @Volatile private var installRequested = false
    /** The distance alert's own switch: off means no distance-based alert, everything else unchanged. */
    @Volatile private var distanceAlertOn = true
    private var appSoundSettings = AppSoundSettings()
    private val proximityVoice = ProximityVoice()
    private var player: WarningPlayer? = null
    /** One voice at a time: every spoken line asks here before it starts. */
    private val arbiter = LineArbiter()
    /** The video's volume, held down while either of the two speakers is talking. */
    private val duck = DuckMixer()
    private var videoPlayer: android.media.MediaPlayer? = null
    private var currentVideoUri: Uri? = null
    private var currentVideoIsDemo = false
    /** Position retained across Activity recreation and process death until the new player is prepared. */
    private var pendingVideoPositionMs = 0
    private var videoPrepared = false
    private var artwork: StartupArtwork? = null
    @Volatile private var launchSafetyPending = false
    private var proximityNoticePending = false
    private var proximityNoticeUntilUptimeMs = 0L
    private var currentStatusNotice: String? = null
    // The shipped changelog: shown once by itself after an update, and any time from settings.
    private var pendingChangelog: ChangelogRelease? = null
    // The download screen: only the update he started opens it; a background download stays quiet.
    private var progressOpen = false
    private var downloadListener: ((DownloadUiState?) -> Unit)? = null
    private var downloadPercent = 0
    // The line the app speaks, in the device's own Arabic voice. The recording stays as the fallback.
    private var warningText = WarningText.DEFAULT
    private var spokenWarning: SpokenWarning? = null
    private var installAfterPermission = false
    private var installLaunched = false
    private val clearProximityNotice = Runnable {
        proximityNoticeUntilUptimeMs = 0L
        ui.showNotice(currentStatusNotice)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        val prefs = getSharedPreferences("tvdim", Context.MODE_PRIVATE)
        // 0.4.19 sets the alert in centimetres and every install starts at 15 cm. A saved abstract
        // sensitivity is deliberately not carried over: 15 cm is the number he asked for by name.
        controller.distanceCm = prefs.getFloat(DISTANCE_KEY, ProximityController.DEFAULT_DISTANCE_CM)
        proximityAlertSettings = ProximityAlertSettings(
            enabled = prefs.getBoolean("proximity_alert_enabled", true),
            mode = ProximityAlertMode.fromPreference(prefs.getString("proximity_alert_mode", "both")),
            // One switch per behaviour: the black screen, the dimming and the spoken line are separate.
            dangerScreen = prefs.getBoolean(DANGER_SCREEN_KEY, true),
            distanceVoice = prefs.getBoolean(DISTANCE_ON_KEY, true),
            dimming = prefs.getBoolean(DIMMING_KEY, true),
            adjustFromDangerScreen = prefs.getBoolean(DANGER_ESCAPE_KEY, true),
        )
        distanceAlertOn = proximityAlertSettings.distanceVoice
        autoUpdateOn = prefs.getBoolean(AUTO_UPDATE_KEY, true)
        autoInstallOn = prefs.getBoolean(AUTO_INSTALL_KEY, false)
        warningText = WarningText.sanitize(prefs.getString(WARNING_TEXT_KEY, null))
        // The alert sounds are one choice: the saved sound, or the first one on a device with none yet.
        appSoundSettings = AppSoundSettings.fromPreference(
            prefs.getString(VOICE_TONE_KEY, null),
        ) { sound -> prefs.getBoolean("sound_group_${sound.preferenceKey}", true) }
        if (!prefs.getBoolean(PROXIMITY_NOTICE_SHOWN_KEY, false)) {
            if (proximityAlertSettings.enabled) proximityNoticePending = true
            else prefs.edit().putBoolean(PROXIMITY_NOTICE_SHOWN_KEY, true).apply()
        }
        mode = if (prefs.getString("mode", "all") == "child") Mode.CHILD_ONLY else Mode.ALL

        // A stored code that differs from the installed one means the app was updated: show what changed.
        // No stored code at all is also an update, because every version before this screen lacks the key.
        val installedCode = installedVersionCode().toInt()
        val installedRelease = Changelog.load(this)[installedCode]
        if (installedRelease != null &&
            Changelog.shouldShowOnLaunch(prefs.getInt(CHANGELOG_SEEN_KEY, -1).takeIf { it > 0 }, installedCode, true)
        ) {
            pendingChangelog = installedRelease
            // Marked before it is drawn, so it can never come back for the same version.
            prefs.edit().putInt(CHANGELOG_SEEN_KEY, installedCode).apply()
        }

        video = VideoView(this)
        ui = ScreenUi(this, video)
        // VideoView is the full-screen child and may consume taps before they reach the root.
        // Make a tap on the picture explicitly reveal the playback controls.
        video.setOnClickListener { pokeControls() }
        ui.setMode(mode)
        ui.setProximityAlertSettings(proximityAlertSettings)
        ui.setAppSoundSettings(appSoundSettings)
        ui.onVoiceToneSelected { tone ->
            appSoundSettings = appSoundSettings.withChoice(tone)
            prefs.edit().putString(VOICE_TONE_KEY, tone.preferenceValue).apply()
            player?.style = VoiceStyle.FUNNY.forTone(tone)
            warnings.reset(); proximityVoice.reset(); arbiter.reset()
            player?.stopDistanceWarning(); spokenWarning?.stop()
            pokeControls(30000)
        }
        ui.setWarningText(warningText)
        ui.setDangerScreenEnabled(proximityAlertSettings.dangerScreen)
        ui.setDangerEscapeEnabled(proximityAlertSettings.adjustFromDangerScreen)
        ui.setDimmingEnabled(proximityAlertSettings.dimming)
        ui.setLowLightEnabled(prefs.getBoolean(LOW_LIGHT_KEY, true))
        ui.setAutoUpdateEnabled(autoUpdateOn)
        ui.setAutoInstallEnabled(autoInstallOn)
        ui.setDistanceAlertEnabled(distanceAlertOn)
        ui.setDistanceLabel(controller.distanceCm)
        ui.onDistanceAlertToggle { on ->
            distanceAlertOn = on
            proximityAlertSettings = proximityAlertSettings.copy(distanceVoice = on)
            prefs.edit().putBoolean(DISTANCE_ON_KEY, on).apply()
            // Stop only distance/proximity alerts; the independent camera-blind warning must continue.
            controller.reset()
            proximityVoice.reset()
            warnings.reset()
            arbiter.finished(LineKind.DISTANCE)
            arbiter.finished(LineKind.PROXIMITY)
            player?.stopProximityAlert()
            player?.stopDistanceWarning()
            spokenWarning?.stopTag(LineKind.DISTANCE.tag, LineKind.PROXIMITY.tag)
            ui.render(UiState(), animate = false)
            pokeControls(30000)
        }
        // The screen-off, praise and camera alerts keep their own independent switches.
        ui.onAppSoundToggled { sound, enabled ->
            appSoundSettings = appSoundSettings.withEnabled(sound, enabled)
            prefs.edit().putBoolean("sound_group_${sound.preferenceKey}", enabled).apply()
            if (!enabled) {
                // Stop only the recording/TTS belonging to this switch; distance and camera cadence stay intact.
                when (sound) {
                    AppAlertSound.OFF -> {
                        spokenWarning?.stopTag(LineKind.SCREEN_OFF.tag)
                        player?.stopScreenOffWarning()
                    }
                    AppAlertSound.PRAISE -> {
                        spokenWarning?.stopTag(LineKind.COURTESY.tag)
                        player?.stopCourtesyWarning()
                    }
                    AppAlertSound.BLIND_COVERED, AppAlertSound.BLIND_PERMISSION -> {
                        spokenWarning?.stopTag(LineKind.BLIND.tag)
                        player?.stopBlindWarning()
                    }
                    else -> Unit
                }
            }
            pokeControls(30000)
        }
        ui.onModeSelected { setMode(it); pokeControls() }
        ui.onMenuButton { ui.onMenuToggle(); pokeControls(30000) }
        ui.onMenuSettings {
            ui.onSettingsToggle(); ui.setDistanceText(controller.distanceCm, force = true)
            ui.setDistanceLabel(controller.distanceCm); pokeControls(30000)
        }
        ui.setDockCollapsed(prefs.getBoolean("dock_collapsed", false), animate = false)
        ui.onDockToggle { c ->
            prefs.edit().putBoolean("dock_collapsed", c).apply()
            handler.removeCallbacks(hideRunnable)
            pokeControls()
        }
        ui.onHide { ui.showControls(false) }
        warnings.enabled = true
        hasCamPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val warningPlayer = WarningPlayer(this) { ducked ->
            duck.setRecording(ducked)
            // The recording is over: the line is free to be replaced, unless the voice is still talking.
            if (!ducked && !duck.ducked) arbiter.finished()
            applyDuck()
        }
        // The device's own Arabic voice reads his line. If it has none, the recording below speaks instead.
        val speech = SpokenWarning(this) { speaking ->
            duck.setSpeech(speaking)
            // The line is over only when nothing else is still talking: a recording may outlast the voice.
            if (!speaking && !duck.ducked) arbiter.finished()
            applyDuck()
        }
        spokenWarning = speech
        speech.start { voice ->
            runOnUiThread {
                ui.setSpeechVoice(voice)
                if (voice == SpeechVoice.NO_ARABIC) {
                    updateStatusNotice("مفيش صوت عربي على الجهاز، فالتحذير هيتشغل بالتسجيل الموجود")
                }
                pokeControls(30000)
            }
        }
        ui.onWarningTextCommitted { text -> saveWarningText(text, syncField = true); pokeControls(30000) }
        ui.onWarningTextTry { text ->
            // A test line never talks over a real alert: it waits its turn, and says so plainly.
            val line = WarningText.sanitize(text)
            val played = say(LineKind.COURTESY, line) { warningPlayer.playProximityAlert(preview = true) == true }
            updateStatusNotice(when {
                !played -> "استنى التحذير يخلص وجرّب تاني"
                speech.voice != SpeechVoice.ARABIC -> "مفيش صوت عربي على الجهاز، فالتطبيق قال التحذير المسجّل"
                else -> null
            })
            pokeControls(30000)
        }
        ui.onDangerScreenToggle { on ->
            proximityAlertSettings = proximityAlertSettings.copy(dangerScreen = on)
            prefs.edit().putBoolean(DANGER_SCREEN_KEY, on).apply()
            pokeControls(30000)
        }
        // The way out of the danger screen: a normal feature, on unless he turns it off here.
        ui.onDangerEscapeToggle { on ->
            proximityAlertSettings = proximityAlertSettings.copy(adjustFromDangerScreen = on)
            prefs.edit().putBoolean(DANGER_ESCAPE_KEY, on).apply()
            if (!on) dangerGrace.reset()
            pokeControls(30000)
        }
        // Dimming is its own behaviour, separate from the black screen and from the spoken line.
        ui.onDimmingToggle { on ->
            proximityAlertSettings = proximityAlertSettings.copy(dimming = on)
            prefs.edit().putBoolean(DIMMING_KEY, on).apply()
            pokeControls(30000)
        }
        ui.onLowLightToggle { on ->
            prefs.edit().putBoolean(LOW_LIGHT_KEY, on).apply()
            pokeControls(30000)
        }
        // With this off the app never checks or downloads on its own; only a check he asks for.
        ui.onAutoUpdateToggle { on ->
            autoUpdateOn = on
            prefs.edit().putBoolean(AUTO_UPDATE_KEY, on).apply()
            handler.removeCallbacks(updatePoll)
            if (on && foreground) updatePoll.run()
            pokeControls(30000)
        }
        // Separate from download: opening the installer is its own consent and starts off.
        ui.onAutoInstallToggle { on ->
            autoInstallOn = on
            prefs.edit().putBoolean(AUTO_INSTALL_KEY, on).apply()
            pokeControls(30000)
        }
        ui.onDangerExit { onDangerExitHeld() }
        player = warningPlayer
        ui.onProximityAlertToggle { on ->
            proximityAlertSettings = proximityAlertSettings.copy(enabled = on)
            prefs.edit().putBoolean("proximity_alert_enabled", on).apply()
            proximityVoice.reset()
            if (on) {
                warningPlayer.stopDistanceWarning()
                spokenWarning?.stopTag(LineKind.DISTANCE.tag)
                arbiter.finished(LineKind.DISTANCE)
            } else {
                // This switch owns proximity audio only; camera and screen-off alerts remain independent.
                warningPlayer.stopProximityAlert()
                spokenWarning?.stopTag(LineKind.PROXIMITY.tag)
                arbiter.finished(LineKind.PROXIMITY)
            }
            pokeControls(30000)
        }
        ui.onProximityAlertModeSelected { selected ->
            proximityAlertSettings = proximityAlertSettings.copy(mode = selected)
            prefs.edit().putString("proximity_alert_mode", selected.preferenceValue).apply()
            if (!selected.playsVoice) { proximityVoice.reset(); warningPlayer.stopProximityAlert() }
            pokeControls(30000)
        }
        // The same line the alert itself says, so the test is the sound he will actually hear.
        ui.onProximityAlertTest {
            if (!say(LineKind.COURTESY, warningText) { warningPlayer.playProximityAlert(preview = true) == true })
                updateStatusNotice("استنى الإنذار يخلص وجرب تاني")
            pokeControls(30000)
        }
        // The bundled recordings are the fallback for a device with no Arabic voice, and they follow the
        // tone he picked: «صوت حازم» never falls back to the soft clips.
        warningPlayer.style = VoiceStyle.FUNNY.forTone(appSoundSettings.choice)
        ui.onDemo { playUri(demoUri()) }
        ui.onPick {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "video/*" }, 7)
        }
        ui.onTapBackground { pokeControls() }
        ui.onCheck { pokeControls(30000); checkForUpdate(manual = true) }
        ui.onWhatsNew { pokeControls(60000); showChangelog() }
        ui.onWhatsNewClose { pokeControls() }
        ui.onUpdateProgressAction { onProgressAction() }
        ui.onUpdateProgressLater { progressOpen = false; pokeControls() }
        downloadListener = { state -> runOnUiThread { onDownloadState(state) } }
        downloadListener?.let { DownloadCenter.listen(it) }
        restoreDownload()
        ui.onUpdateLater { ui.hideUpdate() }
        ui.onUpdateInstall { startUpdateInstall() }
        ui.seek.progress = ProximityController.progressFromDistance(controller.distanceCm)
        ui.setDistanceText(controller.distanceCm, force = true)
        ui.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, u: Boolean) {
                saveDistance(ProximityController.distanceFromProgress(p))
            }
            override fun onStartTrackingTouch(sb: SeekBar) {
                handler.removeCallbacks(hideRunnable)
                // Touching the slider makes it the one he is setting: the field commits what he typed, then follows.
                ui.distanceField.clearFocus()
            }
            override fun onStopTrackingTouch(sb: SeekBar) { pokeControls(30000) }
        })
        ui.onDistanceTyped { text, commit ->
            // Typing takes longer than the auto-hide delay, so keep the controls up while he is in the field.
            handler.removeCallbacks(hideRunnable)
            handler.postDelayed(hideRunnable, 60000)
            val typed = ProximityController.parseDistance(text)
            if (typed == null) {
                // Not a number yet: leave what he is typing alone, and put the real value back when he stops.
                if (commit) ui.setDistanceText(controller.distanceCm, force = true)
            } else {
                saveDistance(typed)
                if (commit) ui.setDistanceText(typed, force = true)
            }
            if (commit) ui.hideKeyboard()
        }
        ui.setUpdateBadge(false)
        setContentView(ui.root)
        ui.render(UiState(), animate = false)
        updateStatusNotice(null)
        pokeControls()

        video.setOnPreparedListener {
            // VideoView hands us its own MediaPlayer here; that is what the warning ducking turns down.
            videoPrepared = true
            videoPlayer = it
            if (pendingVideoPositionMs > 0) {
                it.seekTo(pendingVideoPositionMs)
                pendingVideoPositionMs = 0
            }
            it.isLooping = true
            // The bundled demo has an embedded soundtrack; keep it silent. User-selected videos
            // retain their original audio, which is lowered only while an alert is speaking.
            applyDuck()
            // A prepared callback arriving after an unsafe result must not start playback beneath it.
            if (lastOff) video.pause()
        }
        video.setOnErrorListener { _, _, _ ->
            val failedUri = currentVideoUri
            if (failedUri != null && failedUri != demoUri()) {
                // VideoView reports most decoder and revoked-URI failures asynchronously.
                // Fall back once to the bundled demo instead of leaving a blank player.
                updateStatusNotice("تعذر تشغيل الفيديو المختار، جاري تشغيل الفيديو التجريبي")
                playUri(demoUri())
            } else {
                updateStatusNotice("تعذر تشغيل الفيديو التجريبي. أعد فتح التطبيق أو اختر فيديو آخر")
            }
            true
        }
        val saved = savedInstanceState?.getString(VIDEO_URI_STATE_KEY) ?: prefs.getString("uri", null)
        pendingVideoPositionMs = (savedInstanceState?.getInt(VIDEO_POSITION_STATE_KEY)
            ?: prefs.getInt(VIDEO_POSITION_KEY, 0)).coerceAtLeast(0)
        playUri(if (saved != null) Uri.parse(saved) else demoUri(), pendingVideoPositionMs)

        val cameraGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        launchSafetyPending = StartupSafetyGate.shouldEnable(
            cameraGranted,
            isRestored = savedInstanceState != null,
            animationsEnabled = android.animation.ValueAnimator.areAnimatorsEnabled()
        )
        if (cameraGranted) {
            if (launchSafetyPending) {
                val overlay = StartupArtwork(this)
                artwork = overlay
                overlay.onDismiss = ::dismissArtwork
                ui.root.addView(overlay, android.widget.FrameLayout.LayoutParams(-1, -1))
                overlay.start()
            }
            startCamera()
        } else {
            // No artwork is shown behind the permission prompt. Never leave the launch fast-path latched.
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1)
            if (pendingChangelog != null) revealChangelog()
        }
    }

    private fun dismissArtwork() {
        launchSafetyPending = false
        if (pendingChangelog != null) revealChangelog()
        artwork?.let { view ->
            artwork = null
            view.onDismiss = null
            ui.root.removeView(view)
        }
    }

    /**
     * Stores his warning sentence in one place: the field, the saved preference and the memory the
     * voice reads can never disagree. On lifecycle pauses the field is left alone so an unfinished
     * edit is not rewritten under his cursor, but the saved line still moves with it.
     */
    private fun saveWarningText(raw: String, syncField: Boolean) {
        warningText = WarningText.sanitize(raw)
        getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit()
            .putString(WARNING_TEXT_KEY, warningText)
            .apply()
        if (syncField) ui.setWarningText(warningText, force = true)
    }

    override fun onStop() {
        if (::ui.isInitialized) saveWarningText(ui.warningText(), syncField = false)
        dismissArtwork()
        super.onStop()
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun updateStatusNotice(message: String?) {
        currentStatusNotice = message
        if (message == null && proximityNoticePending) {
            proximityNoticePending = false
            proximityNoticeUntilUptimeMs = android.os.SystemClock.uptimeMillis() + PROXIMITY_NOTICE_DURATION_MS
            getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit()
                .putBoolean(PROXIMITY_NOTICE_SHOWN_KEY, true).apply()
            handler.removeCallbacks(clearProximityNotice)
            handler.postDelayed(clearProximityNotice, PROXIMITY_NOTICE_DURATION_MS)
        }
        val oneTimeNotice = if (android.os.SystemClock.uptimeMillis() < proximityNoticeUntilUptimeMs)
            PROXIMITY_ENABLED_NOTICE else null
        ui.showNotice(message ?: oneTimeNotice)
    }

    /**
     * The one place that writes the setting: the slider, the number field and the saved value can never drift
     * apart. Whole centimetres, saved under its own key; the alert is re-armed from the new distance at once.
     */
    private fun saveDistance(v: Float) {
        val cm = ProximityController.quantizeDistance(v)
        controller.distanceCm = cm
        getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit().putFloat(DISTANCE_KEY, cm).apply()
        ui.seek.progress = ProximityController.progressFromDistance(cm)
        ui.setDistanceText(cm)
        ui.setDistanceLabel(cm)
        controller.reset(); warnings.reset(); proximityVoice.reset()
    }
    /**
     * He held the control on the danger screen. The overlay steps aside, the picture comes back and
     * the settings open; the grace period keeps the black screen from slamming back over them.
     */
    private fun onDangerExitHeld() {
        dangerGrace.arm(android.os.SystemClock.uptimeMillis())
        ui.openSettings()
        ui.setDistanceText(controller.distanceCm, force = true)
        ui.setDistanceLabel(controller.distanceCm)
        pokeControls(60_000)
    }

    private fun pokeControls(ms: Long = 6000) {
        ui.showControls(true); handler.removeCallbacks(hideRunnable); handler.postDelayed(hideRunnable, ms)
    }

    private fun setMode(m: Mode) {
        mode = m
        getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit().putString("mode", if (m == Mode.CHILD_ONLY) "child" else "all").apply()
        controller.reset(); tracker.clear(); slowGuard.reset(); ui.setMode(m)
        if (m == Mode.CHILD_ONLY) executor.execute { ensureClassifier() }
    }

    @Synchronized private fun ensureClassifier(): AgeClassifier? {
        if (classifier == null && classifierError == null) {
            try { classifier = AgeClassifier(this) } catch (e: Throwable) { classifierError = e.message ?: "error" }
        }
        return classifier
    }

    private sealed interface CheckResult {
        data object Failed : CheckResult
        data object Current : CheckResult
        data class Incompatible(val info: UpdateInfo) : CheckResult
        data class Available(val info: UpdateInfo) : CheckResult
    }

    /** Manual taps get immediate feedback and join an already-running check rather than duplicating it. */
    private fun checkForUpdate(manual: Boolean) {
        if (!foreground) return
        if (manual) {
            manualCheck = true
            ui.setCheckStatus(CheckStatus.CHECKING)
        }
        if (checkRequest != null) return
        if (isFinishing || isDestroyed) return
        val generation = ++checkGeneration
        val submitted = try { checkExecutor.submit {
            if (Thread.currentThread().isInterrupted) return@submit
            val result = try { getUpdateCheckResult() } catch (_: Exception) { CheckResult.Failed }
            runOnUiThread {
                if (generation != checkGeneration || !foreground || isFinishing || isDestroyed) return@runOnUiThread
                checkRequest = null
                val showFeedback = manualCheck
                manualCheck = false
                applyUpdateCheckResult(result, showFeedback)
            }
        } } catch (_: java.util.concurrent.RejectedExecutionException) {
            // The activity is gone: there is nothing left to report to.
            null
        }
        checkRequest = submitted
    }

    private fun getUpdateCheckResult(): CheckResult {
        val info = releaseFetcher.fetch(Build.SUPPORTED_ABIS.toList()) ?: return CheckResult.Failed
        // The label is not a substitute for Android's versionCode, even if the tag looks newer.
        if (info.versionCode == null) return CheckResult.Failed
        if (!UpdateLogic.offerNewer(info, installedVersionCode())) return CheckResult.Current
        if (info == verifiedRelease) return CheckResult.Available(info)
        if (Thread.currentThread().isInterrupted) return CheckResult.Failed
        val published = Updater.fetchSignerSha256(info)
        return when (UpdateLogic.signerVerdict(published, Updater.installedSignerSha256(this))) {
            SignerVerdict.MATCH -> {
                verifiedRelease = info
                CheckResult.Available(info)
            }
            SignerVerdict.MISMATCH -> CheckResult.Incompatible(info)
            SignerVerdict.UNAVAILABLE -> CheckResult.Failed
        }
    }

    private fun applyUpdateCheckResult(result: CheckResult, manual: Boolean) {
        when (result) {
            CheckResult.Failed -> if (manual) ui.setCheckStatus(CheckStatus.FAILED)
            CheckResult.Current -> {
                pendingUpdate = null; rejectedUpdate = null; downloadedApk = null; downloadStatus = ""
                ui.hideUpdate()
                ui.setCheckStatus(CheckStatus.CURRENT); refreshUpdateBadge()
            }
            is CheckResult.Incompatible -> {
                val show = manual || rejectedUpdate != result.info
                rejectedUpdate = result.info
                pendingUpdate = null; downloadedApk = null; downloadStatus = ""
                ui.setCheckStatus(CheckStatus.INCOMPATIBLE)
                if (show) ui.showUpdate(result.info.version, result.info.notes,
                    "التحديث ده موقّع بمفتاح مختلف، مش هينفع يتثبت فوق النسخة الحالية", false)
            }
            is CheckResult.Available -> {
                val info = result.info
                val changed = pendingUpdate != info
                rejectedUpdate = null
                ui.setCheckStatus(CheckStatus.FOUND)
                if (changed) {
                    pendingUpdate = info
                    downloadedApk = null
                    downloadStatus = ""
                }
                if (downloadedApk != null && Updater.canInstall(this)) {
                    showDownloadStatus("جاهز. اضغط تثبيت", true)
                }
                if (manual || changed) ui.showUpdate(info.version, info.notes, downloadStatus, downloadedApk != null)
                refreshUpdateBadge()
                // Failed downloads resume on the next check. A ready or active download isn't restarted.
                if (downloadedApk == null && !downloading) downloadInBackground(info)
            }
        }
    }

    private fun installedVersionCode(): Long {
        val pi = packageManager.getPackageInfo(packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }

    private fun showDownloadStatus(status: String, ready: Boolean) {
        downloadStatus = status
        ui.setUpdateStatus(status, ready)
        refreshUpdateBadge()
    }

    /** Green dot on the update row: a newer version exists and is not downloaded or downloading yet. */
    private fun refreshUpdateBadge() {
        ui.setUpdateBadge(pendingUpdate != null && downloadedApk == null && !downloading)
    }

    /** The transfer runs in a foreground service, so closing the app does not lose it. */
    private fun downloadInBackground(info: UpdateInfo, installAfter: Boolean = false) {
        // Automatic updates off: nothing is fetched unless he asked for this download himself.
        if (!autoUpdateOn && !installRequested) return
        downloadedApk?.takeIf { it.isFile }?.let { ready ->
            if (installAfter) launchInstaller(ready)
            return
        }
        if (!foreground || existingFileCheck?.isDone == false) return
        // SHA-256 and APK signer inspection can read a 140 MB file; never do that on the UI thread.
        existingFileCheck = try {
            checkExecutor.submit {
                val ready = Updater.existingFile(applicationContext, info)
                runOnUiThread {
                    existingFileCheck = null
                    if (isDestroyed || !foreground) return@runOnUiThread
                    if (ready != null) {
                        downloadedApk = ready
                        downloading = false
                        if (progressOpen) ui.showUpdateProgress(UpdateProgressUi.Ready(info.version))
                        showDownloadStatus("جاهز. بنفتح التثبيت", true)
                        if ((installAfter || installRequested || autoInstallOn) && !installLaunched) {
                            installLaunched = true
                            launchInstaller(ready)
                        }
                    } else {
                        startDownloadService(info)
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            null
        }
    }

    private fun startDownloadService(info: UpdateInfo) {
        try {
            val intent = UpdateDownloadService.intentFor(this, info)
            if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(this, intent) else startService(intent)
        } catch (_: Throwable) {
            showDownloadStatus("مقدرناش نبدأ التنزيل", false)
        }
    }

    /** Every figure on the download screen comes from the service, never from a second copy. */
    private fun onDownloadState(state: DownloadUiState?) {
        when (state) {
            null -> Unit
            is DownloadUiState.Running -> {
                downloading = true
                downloadPercent = TransferFormat.percent(state.bytes, state.total)
                showDownloadStatus(if (state.waitingForNetwork) "مستني الشبكة…" else "بينزّل… ${fmtPercent(downloadPercent)}", false)
                if (progressOpen) ui.showUpdateProgress(
                    UpdateProgressUi.Downloading(state.version, state.bytes, state.total, state.bytesPerSecond, state.waitingForNetwork)
                )
            }
            is DownloadUiState.Ready -> {
                downloading = false
                downloadPercent = 100
                // Ready is emitted only after the service has verified the digest and installed signer.
                // Re-check the file on disk (hash + signer + version) off the UI thread before installing.
                val info = pendingUpdate
                showDownloadStatus("التحديث نزل", false)
                if (progressOpen) ui.showUpdateProgress(UpdateProgressUi.Ready(state.version))
                if (info == null) return
                try {
                    checkExecutor.submit {
                        val ready = Updater.existingFile(applicationContext, info)
                        runOnUiThread {
                            if (isDestroyed) return@runOnUiThread
                            downloadedApk = ready
                            showDownloadStatus(if (ready != null) "جاهز. بنفتح التثبيت" else "التحديث نزل", ready != null)
                            if (progressOpen) ui.showUpdateProgress(UpdateProgressUi.Ready(state.version))
                            // Opening the installer needs his consent: the auto-install switch or his own tap.
                            if (ready != null && !installLaunched && (autoInstallOn || installRequested || installAfterPermission)) {
                                installLaunched = true
                                launchInstaller(ready)
                            }
                        }
                    }
                } catch (_: java.util.concurrent.RejectedExecutionException) {}
            }
            is DownloadUiState.Failed -> {
                downloading = false
                showDownloadStatus("مقدرتش أنزّل التحديث", false)
                if (progressOpen) ui.showUpdateProgress(UpdateProgressUi.Failed(state.version, state.failure))
            }
        }
    }

    /** A transfer that was running when the app closed is shown again and picks up where it stopped. */
    private fun restoreDownload() {
        val record = UpdateDownloadService.record(this) ?: return
        if (record.state != DownloadRecord.RUNNING) return
        val info = record.toInfo()
        if (pendingUpdate == null) pendingUpdate = info
        downloading = true
        progressOpen = true
        ui.showUpdateProgress(UpdateProgressUi.Downloading(info.version))
        startDownloadService(info)
    }

    /** He tapped install: open the download screen, then use the existing download, not a second one. */
    private fun startUpdateInstall() {
        installRequested = true
        val info = pendingUpdate ?: return
        val ready = downloadedApk
        if (ready != null) {
            progressOpen = true
            ui.showUpdateProgress(UpdateProgressUi.Ready(info.version))
            return
        }
        if (!Updater.canInstall(this)) {
            // Android blocks installs from this app: go straight to this app's own permission page.
            ui.setUpdateStatus("افتح الإعداد واسمح بالتثبيت من التطبيق، وبعدها التثبيت هيكمل لوحده", false)
            if (!Updater.openUnknownSources(this)) {
                // The permission page did not open: there is no install left to finish, so the
                // request must not keep the automatic download alive.
                installAfterPermission = false
                installLaunched = false
                installRequested = false
                updateStatusNotice("مقدرتش أفتح شاشة السماح بالتثبيت، افتحها من إعدادات الجهاز")
            } else {
                installAfterPermission = true
            }
            return
        }
        progressOpen = true
        ui.hideUpdate()
        ui.showUpdateProgress(UpdateProgressUi.Downloading(info.version))
        installLaunched = false
        downloadInBackground(info)
    }

    /** The one button on the download screen: install when the file is ready, retry when it is not. */
    private fun onProgressAction() {
        installRequested = true
        val file = downloadedApk
        if (file != null) { launchInstaller(file); return }
        val info = pendingUpdate ?: return
        progressOpen = true
        ui.showUpdateProgress(UpdateProgressUi.Downloading(info.version))
        downloadInBackground(info)
    }

    /** The changelog of the version on this device, opened by hand from settings. */
    private fun showChangelog() {
        val release = Changelog.load(this)[installedVersionCode().toInt()] ?: return
        if (ui.settingsShown()) ui.onSettingsToggle()
        ui.showWhatsNew(release)
    }

    /** The same screen, opened by itself on the first launch after an update. */
    private fun revealChangelog() {
        val release = pendingChangelog ?: return
        pendingChangelog = null
        ui.showWhatsNew(release)
    }

    private fun launchInstaller(f: java.io.File) {
        if (!Updater.canInstall(this)) {
            // This app is not allowed to install yet: open its own «install unknown apps» page, and
            // finish the install on the way back once he allows it there.
            installAfterPermission = true
            ui.setUpdateStatus("اسمح بالتثبيت من التطبيق ده في الشاشة اللي هتفتح، والتثبيت هيكمل لوحده", true)
            if (!Updater.openUnknownSources(this)) {
                installAfterPermission = false
                installLaunched = false
                installRequested = false
                ui.setUpdateStatus("افتح إعدادات الجهاز واسمح بالتثبيت من التطبيق ده", true)
                updateStatusNotice("مقدرتش أفتح شاشة السماح بالتثبيت، افتحها من إعدادات الجهاز")
            }
            return
        }
        installAfterPermission = false
        installLaunched = true
        ui.setUpdateStatus("تم التنزيل. اضغط تثبيت في شاشة أندرويد", true)
        try {
            startActivity(Updater.installIntent(this, f))
        } catch (e: Exception) {
            // The installer never opened: the user's request is over, not pending forever.
            installLaunched = false
            installRequested = false
            ui.setUpdateStatus("مقدرتش أفتح شاشة التثبيت", true)
        }
    }

    /** The video is quiet while any warning speaks, from either the recording or the device's voice. */
    private fun applyDuck() {
        try {
            val volume = PlaybackAudioPolicy.videoVolume(currentVideoIsDemo, duck.ducked)
            videoPlayer?.setVolume(volume, volume)
        } catch (_: Throwable) {}
    }

    /** Says one line in the device's own Arabic voice. False means: fall back to the bundled recording. */
    private fun speakLine(line: String, tag: String): Boolean {
        val speech = spokenWarning ?: return false
        if (speech.voice != SpeechVoice.ARABIC) return false
        return speech.speak(line, appSoundSettings.choice, tag)
    }

    /**
     * The one door every spoken line goes through: nothing talks over anything else, the newest
     * relevant line wins, and a line that cannot be said now is dropped rather than queued.
     * [recorded] is the bundled clip, used only when the device has no Arabic voice.
     */
    private fun say(kind: LineKind, line: String, recorded: (() -> Boolean)? = null): Boolean {
        if (!arbiter.mayStart(kind)) return false
        if (speakLine(line, kind.tag)) { arbiter.started(kind); return true }
        if (recorded != null && recorded()) { arbiter.started(kind); return true }
        return false
    }

    private fun demoUri() = Uri.parse("android.resource://$packageName/${R.raw.demo}")

    private fun playUri(u: Uri, startPositionMs: Int = 0) {
        currentVideoUri = u
        currentVideoIsDemo = u == demoUri()
        pendingVideoPositionMs = startPositionMs.coerceAtLeast(0)
        videoPrepared = false
        videoPlayer = null
        getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit()
            .putString("uri", u.toString())
            .putInt(VIDEO_POSITION_KEY, pendingVideoPositionMs)
            .apply()
        try {
            video.setVideoURI(u)
            if (!lastOff) video.start()
        } catch (e: Exception) {
            if (u != demoUri()) {
                updateStatusNotice("تعذر فتح الفيديو المختار، جاري تشغيل الفيديو التجريبي")
                playUri(demoUri())
            } else {
                updateStatusNotice("تعذر فتح الفيديو التجريبي على هذا الجهاز")
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7 && resultCode == RESULT_OK && data?.data != null) {
            try { contentResolver.takePersistableUriPermission(data.data!!, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            playUri(data.data!!)
        }
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) {
            // Permission was requested after launch, so no startup artwork is present.
            launchSafetyPending = false
            hasCamPerm = true
            blindWatch.reset()
            blind = BlindState.CLEAR
            startCamera()
        } else {
            launchSafetyPending = false
            hasCamPerm = false
            val now = android.os.SystemClock.elapsedRealtime()
            val state = blindWatch.update(null, false, false, now)
            blind = state.state
            if (appSoundSettings.isEnabled(AppAlertSound.BLIND_PERMISSION)) {
                say(LineKind.BLIND, GentleLines.BLIND_PERMISSION) { player?.playBlind(true) == true }
            }
            updateStatusNotice("محتاج إذن الكاميرا عشان يعرف الطفل قرب قد إيه")
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetResolution(android.util.Size(640, 480)).build()
            analysis.setAnalyzer(executor) { proxy -> analyze(proxy) }
            try {
                val provider = future.get()
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (e: Exception) { dismissArtwork(); updateStatusNotice("الكاميرا الأمامية مش شغالة") }
        }, ContextCompat.getMainExecutor(this))
    }

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) { proxy.close(); return }
        // Real scene brightness of this frame, read from the camera's own luma plane before ML Kit sees it.
        val luma = averageLuma(media)
        val rot = proxy.imageInfo.rotationDegrees
        val uprightW = if (rot % 180 == 0) proxy.width else proxy.height
        val input = InputImage.fromMediaImage(media, rot)
        try {
        detector.process(input)
            .addOnSuccessListener(executor) { faces ->
                if (!foreground || isDestroyed) return@addOnSuccessListener
                val now = android.os.SystemClock.elapsedRealtime()
                val m = mode
                // During launch, unknown ages already count as children. Publish an unsafe result
                // before attempting potentially slow age inference on this frame.
                val startupFraction = if (launchSafetyPending) faces.maxOfOrNull { faceFraction(it.boundingBox, uprightW) } else null
                if (startupFraction != null && controller.isInitiallyNear(startupFraction)) {
                    val startupState = controller.update(startupFraction, now)
                    runOnUiThread { if (foreground && !isDestroyed) render(startupState, startupFraction, null, false) }
                    return@addOnSuccessListener
                }
                var upright: Bitmap? = null
                val obs = ArrayList<FaceObs>()
                var label: String? = null
                val sorted = faces.sortedByDescending { it.boundingBox.width() }
                var classifiedThisFrame = false
                for ((idx, f) in sorted.withIndex()) {
                    val frac = faceFraction(f.boundingBox, uprightW)
                    val id = f.trackingId ?: (-1 - idx)
                    tracker.seen(id, now)
                    if (m == Mode.CHILD_ONLY && !slowGuard.tripped && !classifiedThisFrame && frac >= 0.10f && tracker.due(id, now)) {
                        val clf = ensureClassifier()
                        if (clf != null) {
                            try {
                                if (upright == null) upright = uprightBitmap(proxy, rot)
                                val crop = cropFace(upright, f.boundingBox)
                                if (crop != null) {
                                    val t0 = android.os.SystemClock.elapsedRealtime()
                                    try {
                                        tracker.add(id, clf.childScore(crop), now)
                                        slowGuard.record(android.os.SystemClock.elapsedRealtime() - t0)
                                    } finally {
                                        crop.recycle()
                                    }
                                }
                                classifiedThisFrame = true
                            } catch (e: Throwable) { classifierError = e.message ?: "error" }
                        }
                    }
                    obs.add(FaceObs(id, frac, if (m == Mode.CHILD_ONLY && !slowGuard.tripped) tracker.mean(id) else null))
                }
                upright?.let { if (!it.isRecycled) it.recycle() }
                tracker.prune(now)
                if (m == Mode.CHILD_ONLY && obs.isNotEmpty()) {
                    val b = obs.first()
                    label = when {
                        classifierError != null || slowGuard.tripped -> "الموديل مش شغال"
                        b.childScore == null -> "بيحلل…"
                        ModeSelector.isChild(b.childScore) -> "طفل ${fmtPercent((b.childScore * 100).toInt())}"
                        else -> "كبير ${fmtPercent(((1 - b.childScore) * 100).toInt())}"
                    }
                }
                val nearFraction = ProximityController.faceFractionForDistance(controller.distanceCm)
                val frac = ModeSelector.pick(m, obs, nearFraction)
                val st = controller.update(frac, now)
                val light = lightWatch.update(luma, faces.isNotEmpty(), now)
                val blindInfo = blindWatch.update(luma, faces.isNotEmpty(), hasCamPerm, now)
                blind = blindInfo.state
                if (blindInfo.speak) {
                    val noPerm = blindInfo.state == BlindState.NO_PERMISSION
                    val sound = if (noPerm) AppAlertSound.BLIND_PERMISSION else AppAlertSound.BLIND_COVERED
                    if (appSoundSettings.isEnabled(sound)) runOnUiThread {
                        if (!foreground || isDestroyed) return@runOnUiThread
                        // The camera warning matters more than anything else being said, so it takes over.
                        val line = if (noPerm) GentleLines.BLIND_PERMISSION else GentleLines.BLIND_COVERED
                        say(LineKind.BLIND, line) { player?.playBlind(noPerm) == true }
                    }
                }
                val shown = obs.firstOrNull()?.fraction
                runOnUiThread { if (foreground && !isDestroyed) render(st, shown, label, light.warn) }
            }
            .addOnCompleteListener(ContextCompat.getMainExecutor(this)) { proxy.close() } // cleanup must survive analyzer shutdown
        } catch (e: Throwable) {
            // The detector is closed, or the activity is going away: this frame no longer matters.
            proxy.close()
        }
    }

    /** Average brightness of the camera frame's Y plane, 0 = black and 1 = white. Sampled on a grid, never stored or sent. */
    private fun averageLuma(image: android.media.Image): Float {
        val plane = image.planes[0]
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val w = image.width; val h = image.height
        if (w <= 0 || h <= 0 || rowStride <= 0 || pixelStride <= 0) return 1f
        val stepX = (w / 64).coerceAtLeast(1)
        val stepY = (h / 48).coerceAtLeast(1)
        var sum = 0L; var count = 0
        var y = 0
        while (y < h) {
            val rowStart = y * rowStride
            var x = 0
            while (x < w) {
                val idx = rowStart + x * pixelStride
                if (idx < buf.limit()) { sum += buf.get(idx).toInt() and 0xFF; count++ }
                x += stepX
            }
            y += stepY
        }
        return if (count == 0) 1f else (sum.toFloat() / count) / 255f
    }

    /**
     * A face box that runs into both sides of the frame is cut off: the real face is wider than the
     * picture, which is exactly the very-close case the alert exists for. Reading that as the full
     * frame width keeps a child who fills the camera from reading as merely half the frame - or from
     * being lost by the detector entirely, which is how a close child used to slip through.
     */
    private fun faceFraction(box: android.graphics.Rect, frameWidth: Int): Float {
        if (frameWidth <= 0) return 0f
        if (box.left <= 0 && box.right >= frameWidth) return 1f
        return box.width().toFloat() / frameWidth
    }

    private fun uprightBitmap(proxy: ImageProxy, rot: Int): Bitmap {
        val bmp = proxy.toBitmap()
        if (rot == 0) return bmp
        return try {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
        } finally {
            // createBitmap allocates a rotated copy; release the original frame bitmap immediately.
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun cropFace(src: Bitmap, box: android.graphics.Rect): Bitmap? {
        val mx = (box.width() * 0.1f).toInt(); val my = (box.height() * 0.1f).toInt()
        val l = (box.left - mx).coerceAtLeast(0); val t = (box.top - my).coerceAtLeast(0)
        val r = (box.right + mx).coerceAtMost(src.width); val b = (box.bottom + my).coerceAtMost(src.height)
        if (r - l < 16 || b - t < 16) return null
        return Bitmap.createBitmap(src, l, t, r - l, b - t)
    }

    private fun render(raw: DimState, frac: Float?, label: String?, lowLightWarn: Boolean) {
        // With the low-light switch off nothing about that warning stays active, not even the chrome.
        val lowLight = lowLightWarn && ui.lowLightEnabled()
        // The dimming and the black screen are separate switches; the voice warns at its own threshold.
        val st = proximityAlertSettings.shownState(raw)
        val now = android.os.SystemClock.uptimeMillis()
        // Never over the app's own screens: the views are read live, every frame, and the grace period
        // keeps it away for a moment after he leaves it through its own control.
        val ownUi = OwnUiState(ui.ownControlsOnScreen(), foreground)
        val allowed = DangerOverlayPolicy.showsOverlay(
            st.off, proximityAlertSettings.adjustFromDangerScreen, ownUi, dangerGrace.active(now),
        )
        val shown = if (allowed) st else st.copy(dim = 0f, off = false)
        val interruptsArtwork = PlaybackChrome.Safety.from(shown.off, shown.dim, lowLight) != PlaybackChrome.Safety.CLEAR
        val wasCovering = artwork != null
        if (interruptsArtwork && wasCovering) dismissArtwork()
        if (shown.off && !lastOff) video.pause()
        else if (!shown.off && lastOff) video.start()
        lastOff = shown.off
        // 1.0 is the distance he set; the spoken line starts at 70% of it, the screen at 100%.
        val closeness = if (distanceAlertOn) controller.closeness(raw.smoothed).coerceIn(0f, 1f) else 0f
        val proximityVoiceEnabled = distanceAlertOn && proximityAlertSettings.enabled &&
            proximityAlertSettings.mode.playsVoice
        val proximityActive = ProximityWarning.isActive(closeness, proximityVoiceEnabled)
        val speech = spokenWarning
        val voiceBusy = arbiter.busy || player?.isBusy == true || speech?.isSpeaking == true
        // Backed off: the warning stops at once; it is said only while the child is close.
        if (!proximityActive) {
            player?.stopProximityAlert()
            speech?.stopTag(LineKind.PROXIMITY.tag)
        }
        // One source only: his sentence through the proximity cadence, never the staged extra lines.
        val line = proximityVoice.lineFor(proximityActive, now, voiceBusy, warningText)
        if (line != null && !say(LineKind.PROXIMITY, line) { player?.playProximityAlert() == true }) {
            proximityVoice.reset()
        }

        val dangerScreen = proximityAlertSettings.showsDangerScreen
        ui.render(UiState(dim = shown.dim, off = shown.off, cm = frac?.let { ProximityController.estimateCm(it).toInt() },
            hasFace = frac != null, label = label, closeness = closeness, lowLight = lowLight,
            danger = dangerScreen), animate = !(interruptsArtwork && wasCovering))
        updateStatusNotice(when {
            blind == BlindState.COVERED -> "الكاميرا متغطية. الحماية متوقفة."
            blind == BlindState.DARK -> "الأوضة ضلمة والكاميرا مش شايفة."
            blind == BlindState.NO_PERMISSION -> "إذن الكاميرا متوقف. التطبيق مش شايف."
            mode == Mode.CHILD_ONLY && classifierError != null -> "موديل العمر مش شغال، بيتعامل مع الكل"
            mode == Mode.CHILD_ONLY && slowGuard.tripped -> "موديل العمر بطيء على الجهاز ده، اتوقف وبيتعامل مع الكل"
            else -> null
        })
    }

    companion object {
        /** The spoken line starts at 70% of the distance he set; the danger screen at 100% of it. */
        const val PROXIMITY_WARNING_THRESHOLD = ProximityWarning.THRESHOLD
        const val PROXIMITY_ENABLED_NOTICE = "إنذار القرب اتفعّل، تقدر تقفله من الإعدادات"
        /** The distance in centimetres at which the alert fires. */
        internal const val DISTANCE_KEY = "alert_distance_cm"
        /** The distance alert's own switch, independent of the danger screen and the master switch. */
        internal const val DISTANCE_ON_KEY = "distance_alert_enabled"
        /** The voice every alert is said in: soft (the default) or firm. */
        internal const val VOICE_TONE_KEY = "voice_tone"
        /** versionCode whose changelog has already been shown by itself. */
        private const val CHANGELOG_SEEN_KEY = "changelog_seen_code"
        private const val PROXIMITY_NOTICE_SHOWN_KEY = "proximity_alert_notice_shown"
        /** The line the app says out loud, typed by him. */
        internal const val WARNING_TEXT_KEY = "warning_text"
        /** The black danger screen's own switch, independent of the voice. */
        internal const val DANGER_SCREEN_KEY = "danger_screen"
        /** The way out of the danger screen: on by default, and switchable from settings. */
        internal const val DANGER_ESCAPE_KEY = "danger_screen_settings_escape"
        /** Dimming the picture, separate from the black screen and from the spoken line. */
        internal const val DIMMING_KEY = "dimming_enabled"
        /** The amber chip that says the room is too dark to trust. */
        internal const val LOW_LIGHT_KEY = "low_light_warning"
        /** The update check and download that run on their own. */
        internal const val AUTO_UPDATE_KEY = "auto_update_enabled"
        /** Open the installer automatically when the download is ready; off unless he turns it on. */
        internal const val AUTO_INSTALL_KEY = "auto_install_enabled"
        private const val VIDEO_POSITION_KEY = "video_position_ms"
        private const val VIDEO_URI_STATE_KEY = "video_uri_state"
        private const val VIDEO_POSITION_STATE_KEY = "video_position_state"
        private const val PROXIMITY_NOTICE_DURATION_MS = 5_000L
        internal const val UPDATE_POLL_INTERVAL_MS = 10 * 60_000L
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (autoUpdateOn) updatePoll.run()
        // Back from the installer without a new version means he cancelled it or it failed. Drop
        // the request so it cannot keep downloading or relaunch the installer on its own.
        if (installLaunched && !installAfterPermission) {
            installLaunched = false
            installRequested = false
        }
        // He may have just allowed installs from this app: finish the install he already asked for.
        if (installAfterPermission) {
            installAfterPermission = false
            if (Updater.canInstall(this)) {
                val file = downloadedApk
                if (file != null) {
                    launchInstaller(file)
                } else {
                    pendingUpdate?.let { info ->
                        installLaunched = false
                        progressOpen = true
                        ui.showUpdateProgress(UpdateProgressUi.Downloading(info.version))
                        downloadInBackground(info, installAfter = true)
                    }
                }
            } else {
                // Came back from the permission page without granting it: the request is cancelled.
                installLaunched = false
                installRequested = false
            }
        }
        // The permission can be taken away while the app is in the background.
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted != hasCamPerm) {
            hasCamPerm = granted
            blindWatch.reset()
            if (granted) {
                blind = BlindState.CLEAR
                startCamera()
            } else {
                val now = android.os.SystemClock.elapsedRealtime()
                val state = blindWatch.update(null, false, false, now)
                blind = state.state
                if (appSoundSettings.isEnabled(AppAlertSound.BLIND_PERMISSION)) {
                    say(LineKind.BLIND, GentleLines.BLIND_PERMISSION) { player?.playBlind(true) == true }
                }
                updateStatusNotice("إذن الكاميرا متوقف. التطبيق مش شايف.")
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val prefs = getSharedPreferences("tvdim", Context.MODE_PRIVATE)
        val position = if (videoPrepared && ::video.isInitialized) video.currentPosition else pendingVideoPositionMs
        val uri = currentVideoUri?.toString() ?: prefs.getString("uri", null)
        if (uri != null) outState.putString(VIDEO_URI_STATE_KEY, uri)
        outState.putInt(VIDEO_POSITION_STATE_KEY, position.coerceAtLeast(0))
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        foreground = false
        // A sentence typed but not yet finished is still his setting: keep it before we can be killed.
        if (::ui.isInitialized) saveWarningText(ui.warningText(), syncField = false)
        // Persist the last rendered frame before the Activity or process can be recreated.
        val position = if (videoPrepared && ::video.isInitialized) video.currentPosition else pendingVideoPositionMs
        getSharedPreferences("tvdim", Context.MODE_PRIVATE).edit()
            .putInt(VIDEO_POSITION_KEY, position.coerceAtLeast(0))
            .apply()
        // Nothing keeps talking once the app is not in front of the child.
        player?.stop()
        spokenWarning?.stop()
        arbiter.reset()
        duck.reset()
        applyDuck()
        handler.removeCallbacks(updatePoll)
        // Discard results from this foreground session and don't start its second (signer) request after pause.
        checkGeneration++
        checkRequest?.cancel(true)
        checkRequest = null
        if (manualCheck) ui.setCheckStatus(CheckStatus.IDLE)
        manualCheck = false
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null); player?.release(); spokenWarning?.release(); super.onDestroy()
        downloadListener?.let { DownloadCenter.stopListening(it) }
        analysisExecutor.shutdown(); checkExecutor.shutdownNow()
        if (detectorDelegate.isInitialized()) detector.close()
        try { classifier?.close() } catch (_: Throwable) {}
    }
}
