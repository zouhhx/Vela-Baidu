package com.zouhu.speedlimit.data.nav

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.baidu.navisdk.adapter.BaiduNaviManagerFactory
import com.baidu.navisdk.adapter.BNRoutePlanNode
import com.baidu.navisdk.adapter.BNaviCommonParams
import com.baidu.navisdk.adapter.IBaiduNaviManager
import com.baidu.navisdk.adapter.IBNRouteGuideManager
import com.baidu.navisdk.adapter.IBNRoutePlanManager
import com.baidu.navisdk.adapter.IBNTTSManager
import com.baidu.navisdk.adapter.IBNaviListener
import com.baidu.navisdk.comapi.tts.IBNTTSPlayerListener
import com.baidu.navisdk.comapi.tts.TTSPlayerControl
import com.baidu.navisdk.adapter.struct.BNCameraInfo
import com.baidu.navisdk.adapter.struct.BNGuideConfig
import com.baidu.navisdk.adapter.struct.BNTrafficLight
import com.baidu.navisdk.adapter.struct.BNaviInfo
import com.baidu.navisdk.adapter.struct.BNaviInitConfig
import com.baidu.navisdk.adapter.struct.BNavLineItem
import com.baidu.navisdk.adapter.struct.GuidePanelMessage
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavEta
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTrafficLight
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.domain.model.TrafficLightState
import com.zouhu.speedlimit.data.audio.BeepPlayer
import com.zouhu.speedlimit.data.tts.CompactTtsDispatcher
import com.zouhu.speedlimit.data.tts.NativeTtsDispatcher
import com.zouhu.speedlimit.data.tts.NavSpeaker
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.data.tts.navVoiceCue
import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.di.AppGraph

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Real navigation bridge (Phase 2). Implements the frontend [NavSource] contract on
 * top of Baidu Map-Navi, option B (ADD_MAP=false): no Baidu map is created, our own
 * TextureMapView stays visible and the Velora HUD renders [state].
 *
 * G0 mitigations baked in: lanes via [LaneDrawableMapper], speed/limit via
 * [NavSentinels], per-light countdown only when the SDK actually delivers it.
 */
class BaiduNavSource : NavSource {
    private val _state = MutableStateFlow(NavUiState())
    override val state: StateFlow<NavUiState> = _state.asStateFlow()

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _status = MutableStateFlow("导航未初始化")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _routeTabs = MutableStateFlow<List<RouteTab>>(emptyList())
    val routeTabs: StateFlow<List<RouteTab>> = _routeTabs.asStateFlow()

    private val _selectedRouteIndex = MutableStateFlow(0)
    val selectedRouteIndex: StateFlow<Int> = _selectedRouteIndex.asStateFlow()

    /** Guide view is hosted behind our map so its hidden HUD never steals map gestures. */
    private val _guideView = MutableStateFlow<View?>(null)
    val guideView: StateFlow<View?> = _guideView.asStateFlow()

    /**
     * Incremented whenever navigation ends and the shared native map engine is handed
     * back to cruise. The cruise map re-applies its own camera/style on every bump.
     */
    private val _sceneRevision = MutableStateFlow(0)
    val sceneRevision: StateFlow<Int> = _sceneRevision.asStateFlow()

    private val _sdkNightMode = MutableStateFlow<Boolean?>(null)
    /** SDK-reported night state during active guidance (used when auto night anti-glare is active). */
    val sdkNightMode: StateFlow<Boolean?> = _sdkNightMode.asStateFlow()

    @Volatile
    private var appDark: Boolean = false
    @Volatile
    private var navDark: Boolean = false
    @Volatile
    private var naviAutoMode: Boolean = true
    @Volatile
    private var voiceEnabled: Boolean = true
    @Volatile
    private var voiceSource: String = VoiceConfig.SOURCE_COMPACT
    @Volatile
    private var baiduVoiceMode: String = VoiceConfig.BAIDU_MODE_DETAILED
    @Volatile
    private var cameraHeightMode: String = NavCameraConfig.MODE_AUTO
    private val autoCameraController = AutoNavCameraController()
    @Volatile
    private var appliedAutoZoom: Float = NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE
    @Volatile
    private var userNavBrowseDetached: Boolean = false
    private var pendingAutoZoomEval: Runnable? = null
    private var autoZoomAnimTask: Runnable? = null

    fun currentAutoCameraZoom(): Float = autoCameraController.currentTier.zoom

    private fun effectiveTargetZoom(): Float =
        NavCameraConfig.effectiveTargetZoom(cameraHeightMode, autoCameraController.currentTier)

    private fun cancelAutoZoomTransitions() {
        pendingAutoZoomEval?.let { mainHandler.removeCallbacks(it) }
        pendingAutoZoomEval = null
        autoZoomAnimTask?.let { mainHandler.removeCallbacks(it) }
        autoZoomAnimTask = null
    }

    private fun resetAutoCameraState() {
        cancelAutoZoomTransitions()
        autoCameraController.reset()
        appliedAutoZoom = NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE
        userNavBrowseDetached = false
    }

    private fun isNavCameraLockedForAuto(): Boolean =
        guideActive &&
            guideStarted &&
            cameraHeightMode == NavCameraConfig.MODE_AUTO &&
            !_state.value.fullView &&
            !userNavBrowseDetached &&
            MapSceneController.isNavBrowseStatus() == false

    private fun scheduleAutoZoomEvaluation() {
        if (cameraHeightMode != NavCameraConfig.MODE_AUTO || !guideActive || !guideStarted) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { evaluateAutoZoomOnMain() }
        } else {
            evaluateAutoZoomOnMain()
        }
    }

    private fun evaluateAutoZoomOnMain() {
        pendingAutoZoomEval?.let { mainHandler.removeCallbacks(it) }
        pendingAutoZoomEval = null
        if (!isNavCameraLockedForAuto()) return
        val s = _state.value
        val nowMs = SystemClock.elapsedRealtime()
        val decision = autoCameraController.evaluate(
            speedKmh = s.speedKmh,
            turnDistanceM = s.turn?.distanceM,
            hasActiveLanes = s.lanes.isNotEmpty(),
            nowMs = nowMs,
        )
        val needsReconcile = autoZoomAnimTask == null &&
            NavCameraConfig.needsAutoZoomReconcile(appliedAutoZoom, decision.tier)
        if (decision.changed || needsReconcile) {
            animateAutoZoomTo(
                targetTier = decision.tier,
                speedKmh = s.speedKmh,
                turnDistM = s.turn?.distanceM,
                lanesCount = s.lanes.size,
            )
            return
        }
        val delayMs = decision.nextCheckDelayMs
        if (delayMs != null) {
            val session = guideSession
            val task = Runnable {
                pendingAutoZoomEval = null
                if (session == guideSession) evaluateAutoZoomOnMain()
            }
            pendingAutoZoomEval = task
            mainHandler.postDelayed(task, delayMs.coerceAtLeast(50L))
        }
    }

    private fun animateAutoZoomTo(
        targetTier: NavCameraConfig.AutoCameraTier,
        speedKmh: Int,
        turnDistM: Int?,
        lanesCount: Int,
    ) {
        autoZoomAnimTask?.let { mainHandler.removeCallbacks(it) }
        autoZoomAnimTask = null
        val startZoom = appliedAutoZoom
        val targetZoom = targetTier.zoom
        if (kotlin.math.abs(targetZoom - startZoom) < 0.01f) {
            appliedAutoZoom = targetZoom
            MapSceneController.applyNaviCameraHeight(targetZoom)
            return
        }
        val session = guideSession
        val startMs = SystemClock.elapsedRealtime()
        NavTrace.log(
            "CAM",
            "autoZoom start tier=$targetTier $startZoom->$targetZoom " +
                "speed=$speedKmh turnDist=$turnDistM lanes=$lanesCount ${MapSceneController.currentNavCameraMetrics()}",
        )
        val stepTask = object : Runnable {
            override fun run() {
                if (session != guideSession || !isNavCameraLockedForAuto()) {
                    autoZoomAnimTask = null
                    return
                }
                val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
                val fraction = (elapsed.toFloat() / NavCameraConfig.AUTO_ZOOM_TRANSITION_MS.toFloat()).coerceIn(0f, 1f)
                val nextZoom = NavCameraConfig.interpolateAutoZoom(startZoom, targetZoom, fraction)
                appliedAutoZoom = nextZoom
                if (fraction >= 1f) {
                    autoZoomAnimTask = null
                    MapSceneController.applyNaviCameraHeight(targetZoom)
                    NavTrace.log(
                        "CAM",
                        "autoZoom settled tier=$targetTier target=$targetZoom ${MapSceneController.currentNavCameraMetrics()}",
                    )
                    evaluateAutoZoomOnMain()
                } else {
                    MapSceneController.updateNaviFixedZoomStep(nextZoom)
                    mainHandler.postDelayed(this, NavCameraConfig.AUTO_ZOOM_STEP_INTERVAL_MS)
                }
            }
        }
        autoZoomAnimTask = stepTask
        mainHandler.post(stepTask)
    }

    fun onNavBrowseStateChanged(detached: Boolean) {
        userNavBrowseDetached = detached
        if (detached) {
            cancelAutoZoomTransitions()
        } else if (guideActive && guideStarted && cameraHeightMode == NavCameraConfig.MODE_AUTO) {
            appliedAutoZoom = autoCameraController.currentTier.zoom
            scheduleAutoZoomEvaluation()
        }
    }

    fun setCameraHeightMode(mode: String) {
        val normalized = NavCameraConfig.normalize(mode)
        val changed = cameraHeightMode != normalized
        cameraHeightMode = normalized
        if (!changed) return
        cancelAutoZoomTransitions()
        val targetZoom = effectiveTargetZoom()
        if (normalized == NavCameraConfig.MODE_AUTO) {
            appliedAutoZoom = targetZoom
        }
        NavTrace.log("SCENE", "cameraHeight setting=$normalized targetZoom=$targetZoom")
        if (guideActive && !_state.value.fullView && !userNavBrowseDetached && MapSceneController.isNavBrowseStatus() == false) {
            MapSceneController.pinNaviView(targetZoom)
            if (normalized == NavCameraConfig.MODE_AUTO) {
                scheduleAutoZoomEvaluation()
            }
        }
    }

    fun setVoiceSettings(enabled: Boolean, source: String, baiduMode: String) {
        val normSource = VoiceConfig.normalizeSource(source)
        val normMode = VoiceConfig.normalizeBaiduMode(baiduMode)
        val changed = voiceEnabled != enabled || voiceSource != normSource || baiduVoiceMode != normMode
        voiceEnabled = enabled
        voiceSource = normSource
        baiduVoiceMode = normMode
        if (!changed) return
        NavTrace.log("TTS", "settings enabled=$enabled source=$normSource baiduMode=$normMode")
        if (!enabled || normSource != VoiceConfig.SOURCE_BAIDU_NATIVE || normMode == VoiceConfig.BAIDU_MODE_MUTE) {
            nativeTtsDispatcher?.stopAll()
        }
        if (!enabled || normSource != VoiceConfig.SOURCE_COMPACT) {
            compactTtsDispatcher?.stopAll()
            runCatching { speaker?.stop() }
        }
        if (naviInited) {
            ensureNativeTtsRegistered()
            applyBaiduVoiceMode()
        }
    }

    private fun applyBaiduVoiceMode() {
        val sdkMode = VoiceConfig.effectiveBaiduSdkVoiceMode(
            ttsEnabled = voiceEnabled,
            source = voiceSource,
            baiduMode = baiduVoiceMode,
        )
        val ok = runCatching {
            BaiduNaviManagerFactory.getProfessionalNaviSettingManager().setVoiceMode(sdkMode, 0)
            true
        }.onFailure {
            NavTrace.log("TTS", "setVoiceMode($sdkMode) threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        NavTrace.log("TTS", "applyBaiduVoiceMode sdkMode=$sdkMode ok=$ok")
    }

    private fun ensureNativeTtsRegistered() {
        if (nativeTtsRegistered) return
        val callback = object : IBNTTSManager.IBNOuterTTSPlayerCallback() {
            override fun playTTSText(
                speech: String?,
                id: String?,
                preempt: Int,
                extra: String?,
            ): Int {
                if (!guideActive ||
                    !voiceEnabled ||
                    voiceSource != VoiceConfig.SOURCE_BAIDU_NATIVE ||
                    baiduVoiceMode == VoiceConfig.BAIDU_MODE_MUTE
                ) {
                    return 0
                }
                val accepted = nativeTtsDispatcher?.submit(speech, preempt != 0) == true
                NavTrace.log(
                    "TTS",
                    "native cb preempt=$preempt accepted=$accepted len=${speech?.length ?: 0} " +
                        "preview=${speech?.take(28).orEmpty()}",
                )
                return if (accepted) 1 else 0
            }

            override fun getTTSState(): Int =
                if (nativeTtsDispatcher?.isPlaying == true) {
                    IBNTTSPlayerListener.PLAYER_STATE_PLAYING
                } else {
                    IBNTTSPlayerListener.PLAYER_STATE_IDLE
                }

            override fun stopTTS() {
                nativeTtsDispatcher?.stopAll()
            }

            override fun pauseTTS() {
                nativeTtsDispatcher?.stopAll()
            }

            override fun releaseTTSPlayer() {
                nativeTtsDispatcher?.stopAll()
            }

            override fun hasInitialized(): Boolean = true
        }
        val ok = runCatching {
            val ttsMgr = BaiduNaviManagerFactory.getTTSManager()
            ttsMgr.setRemovePolyphonicPinyin(true)
            ttsMgr.initTTS(callback)
            true
        }.onFailure {
            NavTrace.log("TTS", "initTTS(outerCallback) threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        nativeTtsRegistered = ok
        NavTrace.log("TTS", "register outer TTS callback ok=$ok")
    }

    fun setThemeState(appDark: Boolean, navDark: Boolean, naviAutoMode: Boolean) {
        this.appDark = appDark
        this.navDark = navDark
        this.naviAutoMode = naviAutoMode
        if (guideActive) {
            MapSceneController.applyNaviDayNight(dark = navDark, autoMode = naviAutoMode)
        }
    }

    private var pendingExitFullView: Runnable? = null
    private var pendingPostExitPin: Runnable? = null
    private var exitFullViewPending = false

    private fun cancelPendingPostExitPin() {
        pendingPostExitPin?.let { mainHandler.removeCallbacks(it) }
        pendingPostExitPin = null
    }

    private fun cancelPendingExitFullView() {
        pendingExitFullView?.let { mainHandler.removeCallbacks(it) }
        pendingExitFullView = null
        exitFullViewPending = false
        cancelPendingPostExitPin()
    }

    /**
     * Called when the user touches/pans/pinches the map during active guidance.
     *
     * Cancels any delayed post-exit-overview pin runnable so it can never re-lock C++
     * `browseStatus` to `false` underneath an active finger gesture.
     */
    fun onUserNavGestureStarted() {
        cancelAutoZoomTransitions()
        if (pendingPostExitPin != null) {
            cancelPendingPostExitPin()
            NavTrace.log("GESTURE", "cancelled pending post-exit pin on user touch")
        }
    }

    /**
     * "总览" toggle. The navi engine re-fits the camera to the whole route while it is in
     * full-view mode, which is why a manual zoom used to snap straight back; leaving that
     * mode is the only way to make the driving view stick.
     *
     * When [deferNativeHandover] is true on exit (`on == false`), UI state flips immediately
     * so [MapScreen] can glide smoothly back down to the 3D driving pose before calling
     * [finishExitFullViewHandover] (Baidu's own `RGStateCar3D` snaps with `animatime = 0`).
     * A fallback timer guarantees we never stay stranded in browse mode if the UI coroutine
     * is cancelled mid-glide.
     */
    fun setFullView(on: Boolean, deferNativeHandover: Boolean = false) {
        val manager = guideManager
        NavTrace.log("GUIDE", "fullView=$on defer=$deferNativeHandover manager=${manager != null}")
        if (manager == null) return
        if (on) {
            cancelPendingExitFullView()
            cancelAutoZoomTransitions()
            // Plan A: keep overview auto-zoom interrupted and skip manager.fullView(true) so
            // Baidu's RGStateFullview does not wipe/reload city-wide traffic grids on every
            // toggle. Unlocking browse status lets MapScreen glide symmetrically to the 2D
            // route overview while preserving the main route's live congestion colors.
            MapSceneController.setOverviewAutoZoomInterrupted(true)
            MapSceneController.setNavBrowseStatus(true)
            update { it.copy(fullView = true) }
        } else {
            cancelPendingExitFullView()
            update { it.copy(fullView = false) }
            if (deferNativeHandover) {
                exitFullViewPending = true
                val session = guideSession
                val fallback = Runnable {
                    if (session == guideSession && guideActive && !_state.value.fullView && exitFullViewPending) {
                        finishExitFullViewHandover()
                    }
                }
                pendingExitFullView = fallback
                mainHandler.postDelayed(fallback, EXIT_OVERVIEW_HANDOVER_FALLBACK_MS)
            } else {
                exitFullViewPending = true
                finishExitFullViewHandover()
            }
        }
    }

    /**
     * Complete the native SDK handover after exiting overview (either immediately or once
     * the UI's 3D glide-in animation finishes). Idempotent and session-guarded.
     */
    fun finishExitFullViewHandover() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { finishExitFullViewHandover() }
            return
        }
        val wasPending = exitFullViewPending
        cancelPendingExitFullView()
        if (!wasPending || !guideActive || _state.value.fullView) return
        val manager = guideManager ?: return
        // Hand camera ownership back to the native driving view (3D tilted, configured zoom
        // height, bottom-center car offset).
        val targetZoom = effectiveTargetZoom()
        if (cameraHeightMode == NavCameraConfig.MODE_AUTO) {
            appliedAutoZoom = targetZoom
        }
        MapSceneController.setNavBrowseStatus(false)
        runCatching { manager.fullView(false) }
            .onFailure { NavTrace.log("GUIDE", "fullView(false) threw ${it.javaClass.simpleName}") }
        MapSceneController.pinNaviView(targetZoom)
        val session = guideSession
        val postPin = Runnable {
            pendingPostExitPin = null
            val nativeBrowse = MapSceneController.isNavBrowseStatus()
            if (NavCameraConfig.shouldApplyPostExitPin(
                    sameSession = session == guideSession,
                    guideActive = guideActive,
                    inFullView = _state.value.fullView,
                    nativeBrowseStatus = nativeBrowse,
                )
            ) {
                val postZoom = effectiveTargetZoom()
                if (cameraHeightMode == NavCameraConfig.MODE_AUTO) {
                    appliedAutoZoom = postZoom
                }
                MapSceneController.pinNaviView(postZoom)
                scheduleAutoZoomEvaluation()
            } else {
                NavTrace.log(
                    "GESTURE",
                    "skip post-exit pin active=$guideActive fullView=${_state.value.fullView} browse=$nativeBrowse",
                )
            }
        }
        pendingPostExitPin = postPin
        mainHandler.postDelayed(postPin, 250L)
    }

    data class RouteTab(
        val label: String,
        val lengthM: Int,
        val timeSec: Int,
        val lights: Int,
        val tollYuan: Int = 0,
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    /** VA-N05: every plan response must match the newest request before writing state. */
    private val planOwner = PlanRequestOwner()
    private var planHandler: Handler? = null
    private var captureRetry: Runnable? = null

    /**
     * Voice is driven by the nav source, not by Compose. `collectAsStateWithLifecycle`
     * stops at ON_STOP, which used to silence instructions once the app was backgrounded
     * or the phone locked (VA-F03).
     */
    private val voiceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var voiceJob: Job? = null
    private var compactTtsDispatcher: CompactTtsDispatcher? = null
    private var nativeTtsDispatcher: NativeTtsDispatcher? = null
    private val nativeBeepPlayer = BeepPlayer()
    @Volatile
    private var nativeTtsRegistered = false

    private val wakeLockLock = Any()
    private var navWakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var speaker: NavSpeaker? = null

    private var activity: Activity? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var lifecycleObserver: LifecycleEventObserver? = null

    @Volatile
    private var guideManager: IBNRouteGuideManager? = null
    private var naviInited = false
    private var initStarted = false
    private var pendingPlan: (() -> Unit)? = null
    private var pendingPlanResult: ((Boolean) -> Unit)? = null
    private var routePaths: List<List<NavPoint>> = emptyList()
    private var routeReady = false

    // SDK callbacks arrive on their own threads; these flags/fields are read there.
    @Volatile
    private var guideActive = false

    /** Invalidates delayed guide commands from a previous session (VA-N04). */
    @Volatile
    private var guideSession = 0
    @Volatile
    private var guideStarted = false
    @Volatile
    private var guideResumed = false
    @Volatile
    private var guideInBackground = false
    @Volatile
    private var currentRoad: String = ""
    @Volatile
    private var remainLights: Int = 0
    @Volatile
    private var lastTurnIconName: String? = null
    @Volatile
    private var lastSpeed = Int.MIN_VALUE
    @Volatile
    private var lastLimit = Int.MIN_VALUE
    @Volatile
    private var lastBridgeType = Int.MIN_VALUE
    private var heartbeat: Runnable? = null
    private var restoreVerifyTask: Runnable? = null
    private var stopping = false

    private fun cancelRestoreVerify() {
        restoreVerifyTask?.let { mainHandler.removeCallbacks(it) }
        restoreVerifyTask = null
    }

    /**
     * Attach the speech sink once per screen. [enabled] is evaluated per instruction so a
     * settings change does not need to re-attach.
     */
    fun attachVoice(speaker: NavSpeaker, enabled: () -> Boolean) {
        this.speaker = speaker
        voiceJob?.cancel()
        compactTtsDispatcher?.close()
        nativeTtsDispatcher?.close()
        compactTtsDispatcher = CompactTtsDispatcher(
            scope = voiceScope,
            onSpeakAndWait = { text ->
                speaker.speakAndWait(
                    text = text,
                    enabled = enabled() &&
                        guideActive &&
                        voiceSource == VoiceConfig.SOURCE_COMPACT,
                )
            },
            onStopCurrent = { runCatching { speaker.stop() } },
            onTrace = { msg -> NavTrace.log("TTS", msg) },
        )
        nativeTtsDispatcher = NativeTtsDispatcher(
            scope = voiceScope,
            onSpeakAndWait = { text ->
                speaker.speakAndWait(
                    text = text,
                    enabled = enabled() &&
                        guideActive &&
                        voiceSource == VoiceConfig.SOURCE_BAIDU_NATIVE &&
                        baiduVoiceMode != VoiceConfig.BAIDU_MODE_MUTE,
                )
            },
            onSpeakWithHints = { text, hints ->
                speaker.speakAndWait(
                    text = text,
                    enabled = enabled() &&
                        guideActive &&
                        voiceSource == VoiceConfig.SOURCE_BAIDU_NATIVE &&
                        baiduVoiceMode != VoiceConfig.BAIDU_MODE_MUTE,
                    polyphonicHints = hints,
                )
            },
            onStopCurrent = { runCatching { speaker.stop() } },
            onBeep = { nativeBeepPlayer.beep() },
            onPlayStateChanged = { playing ->
                runCatching { TTSPlayerControl.setTTSPlayStatus(playing) }
            },
            onTrace = { msg -> NavTrace.log("TTS", msg) },
        )
        voiceJob = voiceScope.launch {
            _state.map { navVoiceCue(it) }
                // Dedupe by cue.key so distance ticks inside the same announcement band
                // never trigger redundant submissions; CompactTtsDispatcher handles non-interrupting
                // playback, same-turn cooldown, and urgent preemption.
                .distinctUntilChangedBy { it?.key }
                .collect { cue ->
                    if (cue == null) return@collect
                    // Stay completely hands-off while Baidu native TTS owns the speaker so
                    // compact turn ticks never cut off native speech.
                    if (voiceSource != VoiceConfig.SOURCE_COMPACT || !enabled()) return@collect
                    compactTtsDispatcher?.submit(cue)
                }
        }
    }

    fun detachVoice() {
        voiceJob?.cancel()
        voiceJob = null
        compactTtsDispatcher?.close()
        compactTtsDispatcher = null
        nativeTtsDispatcher?.close()
        nativeTtsDispatcher = null
        nativeBeepPlayer.release()
        runCatching { speaker?.stop() }
        speaker = null
    }

    /**
     * Bind the host Activity and lifecycle observer without starting the heavy native
     * Baidu Navi SDK initialization (which touches disk and loads libapp_BaiduNaviApplib.so).
     */
    fun bindHost(a: Activity) {
        if (activity !== a) {
            activity = a
            (a as? LifecycleOwner)?.let { observeLifecycle(it) }
        }
    }

    fun attach(a: Activity) {
        NavTrace.init(a.applicationContext)
        NavTrace.log("ATTACH", "activity=${a.javaClass.simpleName}")
        bindHost(a)
        ensureInit(a)
    }

    /**
     * Drop every host-owned reference (VA-N07). ON_DESTROY used to call stop() only, so
     * the observer, the Activity and any queued plan stayed reachable from this
     * process-scoped source. The navi SDK init itself is process-level and is kept.
     */
    fun detach() {
        NavTrace.log("DETACH", "activity=${activity?.javaClass?.simpleName}")
        if (guideActive || guideManager != null) stop()
        releaseNavWakeLock("detach")
        lifecycleObserver?.let { observer ->
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
        lifecycleObserver = null
        lifecycleOwner = null
        activity = null
        detachVoice()
        cancelPlan("detach")
        stopHeartbeat()
        _guideView.value = null
        _active.value = false
    }

    private fun observeLifecycle(owner: LifecycleOwner) {
        if (lifecycleOwner === owner) return
        lifecycleObserver?.let { lifecycleOwner?.lifecycle?.removeObserver(it) }
        val observer = LifecycleEventObserver { _, event ->
            NavTrace.log("LIFE", event.name)
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (guideStarted && guideResumed) {
                        runCatching { guideManager?.onPause() }
                            .onFailure { Log.w(TAG, "guide onPause failed: ${it.message}") }
                        guideResumed = false
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    if (guideActive && guideStarted && !guideInBackground) {
                        guideInBackground = true
                        runCatching { guideManager?.onBackground() }
                            .onFailure { Log.w(TAG, "guide onBackground failed: ${it.message}") }
                        NavTrace.log("GUIDE", "onBackground")
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (guideActive && guideStarted && guideInBackground) {
                        guideInBackground = false
                        runCatching { guideManager?.onForeground() }
                            .onFailure { Log.w(TAG, "guide onForeground failed: ${it.message}") }
                        NavTrace.log("GUIDE", "onForeground")
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (guideStarted && !guideResumed) {
                        runCatching { guideManager?.onResume() }
                            .onFailure { Log.w(TAG, "guide onResume failed: ${it.message}") }
                        guideResumed = true
                    }
                }
                Lifecycle.Event.ON_DESTROY -> {
                    stop()
                    detach()
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        lifecycleOwner = owner
        lifecycleObserver = observer
    }

    private fun ensureInit(a: Activity) {
        if (initStarted) return
        initStarted = true
        val naviRoot = java.io.File(a.getExternalFilesDir(null) ?: a.filesDir, "BaiduNaviSDK").apply { mkdirs() }
        val listener = object : IBaiduNaviManager.INaviInitListener {
            override fun onAuthResult(status: Int, msg: String?) {
                val safeMsg = redactAuthMessage(msg)
                Log.i(TAG, "navi auth status=$status msg=$safeMsg")
                NavTrace.log("AUTH", "status=$status msg=$safeMsg")
                _status.value = if (status == 0) "导航授权OK" else "导航授权失败 status=$status"
            }

            override fun initStart() = Unit

            override fun initSuccess() {
                // Marshal onto the main thread so naviInited/pendingPlan are never mutated
                // concurrently with plan() and Compose callbacks always run on main.
                mainHandler.post {
                    // The SDK installs its crash handler during init; take the slot back
                    // before any later SDK callback can throw.
                    NavTrace.arm("navi-init-success")
                    naviInited = true
                    runCatching { BaiduNaviManagerFactory.getCommonSettingManager().setMultiRouteEnable(true) }
                    ensureNativeTtsRegistered()
                    applyBaiduVoiceMode()
                    Log.i(TAG, "navi initSuccess")
                    NavTrace.log("INIT", "success")
                    _status.value = "导航就绪"
                    AppGraph.updateNavRuntime { it.copy(naviInited = true, status = "导航就绪") }
                    val queued = pendingPlan
                    pendingPlan = null
                    pendingPlanResult = null
                    queued?.invoke()
                }
            }

            override fun initFailed(errorCode: Int) {
                mainHandler.post {
                    resetFailedInit("initFailed code=$errorCode")
                    _status.value = "导航初始化失败 code=$errorCode"
                }
            }
        }
        runCatching {
            val config = BNaviInitConfig.Builder()
                .sdcardRootPath(naviRoot.absolutePath)
                .naviInitListener(listener)
                .build()
            BaiduNaviManagerFactory.getBaiduNaviManager().enableOutLog(true)
            BaiduNaviManagerFactory.getBaiduNaviManager().init(a.applicationContext, config)
        }.onFailure {
            resetFailedInit("init throw ${it.javaClass.simpleName}: ${it.message}")
            _status.value = "导航初始化异常: ${it.javaClass.simpleName}"
            Log.w(TAG, "navi init throw: ${it.message}")
        }
    }

    /**
     * A failed init is a terminal state for this attempt, not for the source. Allow the
     * next explicit attach/plan to retry, and tell the queued plan it did not succeed.
     * This deliberately does not auto-retry forever.
     */
    private fun resetFailedInit(reason: String) {
        initStarted = false
        naviInited = false
        pendingPlan = null
        pendingPlanResult?.invoke(false)
        pendingPlanResult = null
        Log.w(TAG, "navi $reason")
        NavTrace.log("INIT", "failed $reason; retry allowed")
        AppGraph.updateNavRuntime { it.copy(naviInited = false, planning = false, status = "初始化失败") }
    }

    fun plan(
        start: NavPoint,
        end: NavPoint,
        endUid: String?,
        endName: String = "终点",
        onResult: (Boolean) -> Unit,
    ) {
        NavTrace.log("ROUTE", "plan request naviInited=$naviInited uid=${!endUid.isNullOrBlank()}")
        AppGraph.updateNavRuntime { it.copy(planning = true, status = "算路中") }
        // Cancel any pending post-stop scene verify so it cannot clear our newly planned route.
        cancelRestoreVerify()
        // A new destination supersedes the old request: drop its handler and its queued
        // callback instead of letting a late SUCCESS overwrite the new route.
        cancelPlan("new-request")
        val generation = planOwner.begin()
        // GPS start is WGS84; Baidu route plan expects bd09. End (POI) is already bd09.
        val (sLat, sLng) = com.zouhu.speedlimit.data.map.baidu.CoordUtil.wgs84ToBd09(start.lat, start.lng)
        val s = BNRoutePlanNode.Builder().name("起点").latitude(sLat).longitude(sLng).build()
        val targetName = endName.trim().ifBlank { "终点" }
        val eb = BNRoutePlanNode.Builder().name(targetName).latitude(end.lat).longitude(end.lng)
        if (!endUid.isNullOrBlank()) eb.id(endUid)
        routeReady = false
        _routeTabs.value = emptyList()
        routePaths = emptyList()
        _selectedRouteIndex.value = 0
        _state.update { it.copy(route = emptyList()) }
        _status.value = "算路中…"
        val handler = object : Handler(Looper.getMainLooper()) {
            private var resultDelivered = false

            override fun handleMessage(msg: Message) {
                runGuardedRouteCallback(
                    isCurrent = { planOwner.isCurrent(generation) },
                    onStale = { NavTrace.log("ROUTE", "drop stale plan message what=${msg.what}") },
                    block = {
                        when (msg.what) {
                            IBNRoutePlanManager.MSG_NAVI_ROUTE_PLAN_SUCCESS -> {
                                NavTrace.log("ROUTE", "SUCCESS")
                                if (captureRoute()) {
                                    _status.value =
                                        "算路成功 ${routePaths.firstOrNull()?.size ?: 0}点 · ${_routeTabs.value.size}条"
                                } else {
                                    _status.value = "算路成功，等待路线数据…"
                                    scheduleCapture(generation)
                                }
                                routeReady = true
                                AppGraph.updateNavRuntime { it.copy(planning = false, status = "算路完成") }
                                resultDelivered = true
                                onResult(true)
                            }

                            IBNRoutePlanManager.MSG_NAVI_ROUTE_PLAN_TO_NAVI -> {
                                NavTrace.log("ROUTE", "TO_NAVI (observed, not a hard gate)")
                                // Route geometry sometimes becomes complete only at TO_NAVI.
                                captureRoute()
                                routeReady = true
                            }

                            IBNRoutePlanManager.MSG_NAVI_ROUTE_PLAN_FAILED,
                            IBNRoutePlanManager.MSG_NAVI_ROUTE_PLAN_CANCELED,
                            -> {
                                NavTrace.log("ROUTE", "FAILED/CANCELED what=${msg.what}")
                                _status.value = "算路失败 msg=${msg.what}"
                                routeReady = false
                                AppGraph.updateNavRuntime { it.copy(planning = false, status = "算路失败") }
                                planHandler = null
                                cancelCaptureRetry()
                                resultDelivered = true
                                onResult(false)
                            }
                        }
                    },
                    onFailure = { t, stillCurrent ->
                        Log.e(TAG, "route plan handleMessage threw", t)
                        NavTrace.log("ROUTE", "handleMessage threw ${t.javaClass.simpleName}: ${t.message}")
                        if (stillCurrent && !resultDelivered) {
                            routeReady = false
                            planHandler = null
                            cancelCaptureRetry()
                            _status.value = "算路异常"
                            resultDelivered = true
                            runCatching { onResult(false) }
                        }
                    },
                )
            }
        }
        planHandler = handler
        val doPlan = {
            if (!planOwner.isCurrent(generation)) {
                NavTrace.log("ROUTE", "skip stale queued plan")
            } else {
                // Keep multi-route planning enabled so search preview can show all route tabs
                // even if a previous guidance session turned multi-route display off.
                runCatching { BaiduNaviManagerFactory.getCommonSettingManager().setMultiRouteEnable(true) }
                val ok = runCatching {
                    BaiduNaviManagerFactory.getRoutePlanManager()
                        .routePlan(
                            listOf(s, eb.build()),
                            IBNRoutePlanManager.RoutePlanPreference.ROUTE_PLAN_PREFERENCE_DEFAULT,
                            Bundle(),
                            handler,
                        )
                }.onFailure { Log.w(TAG, "routePlan throw: ${it.message}") }.getOrDefault(false)
                if (!ok) {
                    _status.value = "算路请求失败"
                    planHandler = null
                    onResult(false)
                }
            }
        }
        // routePlan only works after navi initSuccess; queue until then and retry init if
        // a previous attempt failed.
        if (naviInited) {
            doPlan()
        } else {
            val host = activity
            if (host == null) {
                planHandler = null
                _status.value = "导航宿主未就绪"
                onResult(false)
                return
            }
            // A newer request already cleared the previous queued plan in cancelPlan();
            // dropping its callback is correct (superseded is not a failure).
            pendingPlan = doPlan
            pendingPlanResult = onResult
            if (!initStarted) {
                ensureInit(host)
            }
        }
    }

    /**
     * Drop the in-flight plan handler and its 700 ms retry. The callback is intentionally
     * not invoked: this request was superseded or cancelled, not failed.
     */
    private fun cancelPlan(reason: String) {
        planOwner.cancel()
        planHandler?.let { handler ->
            runCatching {
                BaiduNaviManagerFactory.getRoutePlanManager().removeRequestByHandler(handler)
            }.onFailure {
                NavTrace.log("ROUTE", "removeRequestByHandler threw ${it.javaClass.simpleName}")
            }
        }
        planHandler = null
        cancelCaptureRetry()
        pendingPlan = null
        pendingPlanResult = null
        NavTrace.log("ROUTE", "plan cancelled: $reason")
        if (reason != "new-request") {
            AppGraph.updateNavRuntime { it.copy(planning = false) }
        }
    }

    private fun scheduleCapture(generation: Int) {
        cancelCaptureRetry()
        val retry = Runnable {
            runGuardedRouteCallback(
                isCurrent = { planOwner.isCurrent(generation) },
                block = { captureRoute() },
                onFailure = { t, _ ->
                    Log.e(TAG, "captureRoute retry threw", t)
                    NavTrace.log("ROUTE", "captureRoute retry threw ${t.javaClass.simpleName}: ${t.message}")
                },
            )
        }
        captureRetry = retry
        mainHandler.postDelayed(retry, 700)
    }

    private fun cancelCaptureRetry() {
        captureRetry?.let { mainHandler.removeCallbacks(it) }
        captureRetry = null
    }

    /**
     * Route tabs are real choices, not decoration. Selection updates the preview
     * immediately and asks the navi engine to switch its active route.
     */
    /**
     * Dismissing the search preview must also drop the previewed route from the shared
     * map (VA-M03). This is not a navigation stop: it refuses to touch an active guide.
     * Any in-flight plan is cancelled so a late SUCCESS cannot restore the line.
     */
    fun clearPreviewRoute() {
        if (guideActive || guideManager != null) return
        NavTrace.log("ROUTE", "clear preview route")
        cancelPlan("preview-cancelled")
        routeReady = false
        routePaths = emptyList()
        _routeTabs.value = emptyList()
        _selectedRouteIndex.value = 0
        _state.value = NavUiState()
        _status.value = ""
    }

    fun selectRoute(index: Int) {
        if (index !in _routeTabs.value.indices) return
        NavTrace.log("ROUTE", "selectRoute index=$index tabs=${_routeTabs.value.size} guideActive=$guideActive")
        _selectedRouteIndex.value = index
        routePaths.getOrNull(index)?.let { points ->
            _state.update { it.copy(route = points) }
        }
        _status.value = "已选择路线 ${index + 1}"
        if (guideActive) {
            runCatching { guideManager?.selectRoute(index) }
                .onFailure { Log.w(TAG, "guide selectRoute failed: ${it.message}") }
            // Selecting a tab must also drop the other candidate layers, not just swap
            // the app-drawn polyline.
            applyNaviDisplaySettings(true)
            return
        }
        val listener = object : IBNRoutePlanManager.SelectRouteListener {
            override fun onSelectComplete() {
                mainHandler.post {
                    runGuardedRouteCallback(
                        // A later tap may already have selected another tab; never let the
                        // slower callback overwrite the newer choice (VA-N05).
                        isCurrent = { _selectedRouteIndex.value == index },
                        onStale = { NavTrace.log("ROUTE", "drop stale select callback index=$index") },
                        block = {
                            routePaths.getOrNull(index)?.let { points ->
                                _state.update { it.copy(route = points) }
                            }
                            _status.value = "已选择路线 ${index + 1}"
                        },
                        onFailure = { t, _ ->
                            Log.e(TAG, "selectRoute callback threw", t)
                            NavTrace.log("ROUTE", "selectRoute callback threw ${t.javaClass.simpleName}")
                        },
                    )
                }
            }
        }
        runCatching {
            BaiduNaviManagerFactory.getRoutePlanManager().selectRoute(index, listener)
        }.onFailure {
            Log.w(TAG, "routePlan selectRoute failed: ${it.message}")
            _status.value = "切换路线失败"
        }
    }

    private fun captureRoute(): Boolean {
        val info = runCatching { BaiduNaviManagerFactory.getRoutePlanManager().getRoutePlanInfo() }
            .getOrNull() ?: return false
        val paths = info.routeInfoLatLngLists.orEmpty()
            .map { path ->
                path.orEmpty()
                    .filterNotNull()
                    .flatten()
                    .filterNotNull()
                    .map { NavPoint(it.latitude, it.longitude) }
            }
            .filter { it.size >= 2 }
        if (paths.isNotEmpty()) routePaths = paths
        val tabs = info.routeTabInfos.orEmpty().filterNotNull().mapIndexed { index, tab ->
            RouteTab(
                label = tab.pusLabelName?.takeIf { it.isNotBlank() } ?: "路线 ${index + 1}",
                lengthM = tab.length.toInt(),
                timeSec = tab.passTime.toInt(),
                lights = tab.lights,
                tollYuan = tab.toll.coerceAtLeast(0),
            )
        }
        if (tabs.isNotEmpty()) _routeTabs.value = tabs
        NavTrace.log(
            "ROUTE",
            "capture paths=${routePaths.map { it.size }} tabs=${tabs.map { "${it.label}:${it.lengthM}m/${it.lights}灯/¥${it.tollYuan}" }}",
        )
        val index = _selectedRouteIndex.value.coerceIn(0, (routePaths.size - 1).coerceAtLeast(0))
        val points = routePaths.getOrNull(index).orEmpty()
        if (points.isNotEmpty()) {
            _state.update { it.copy(route = points) }
            return true
        }
        return false
    }

    /**
     * Roll back the shared scene/display settings after a start failure. This does not
     * blindly call a full guide lifecycle on a partially created manager: the SDK's
     * onCreate failure semantics are not proven, so we only restore the global state
     * that this class changed and drop the App-owned view/flags.
     */
    private fun failGuideStart(reason: String): Boolean {
        stopHeartbeat()
        cancelRestoreVerify()
        resetAutoCameraState()
        releaseNavWakeLock("start-failed:$reason")
        val manager = guideManager
        guideManager = null
        guideActive = false
        guideStarted = false
        guideResumed = false
        guideInBackground = false
        guideSession++
        AppGraph.updateNavSpeedLimit(null)
        if (manager != null) {
            runCatching { manager.removeNaviListener(naviListener) }
                .onFailure { NavTrace.log("GUIDE", "failGuideStart removeNaviListener threw ${it.javaClass.simpleName}") }
        }
        applyNaviDisplaySettings(false)
        MapSceneController.restoreCruiseScene("start-failed", dark = appDark)
        _sdkNightMode.value = null
        _sceneRevision.value += 1
        _guideView.value = null
        _active.value = false
        NavTrace.log("GUIDE", "start failed rollback reason=$reason")
        return false
    }

    fun startGuide(): Boolean {
        cancelRestoreVerify()
        val a = activity
        NavTrace.log(
            "GUIDE",
            "start request naviInited=$naviInited routeReady=$routeReady " +
                "route=${_state.value.route.size} paths=${routePaths.size} tabs=${_routeTabs.value.size} " +
                "selected=${_selectedRouteIndex.value} activity=${a?.javaClass?.simpleName}",
        )
        if (a == null) {
            _status.value = "导航宿主未就绪"
            return false
        }
        if (!naviInited) {
            _status.value = "导航 SDK 未就绪"
            return false
        }
        if (!routeReady || _state.value.route.size < 2) {
            _status.value = "请先完成算路"
            return false
        }
        if (guideActive) stop()
        val manager = runCatching { BaiduNaviManagerFactory.getRouteGuideManager() }.getOrElse {
            _status.value = "导航组件不可用"
            Log.w(TAG, "guide manager unavailable: ${it.message}")
            return false
        }
        val bundle = Bundle().apply {
            putBoolean(BNaviCommonParams.ProGuideKey.ADD_MAP, false) // option B: our map
            putBoolean(BNaviCommonParams.ProGuideKey.IS_REALNAVI, true)
            putBoolean(BNaviCommonParams.ProGuideKey.IS_SUPPORT_FULL_SCREEN, false)
        }
        // add_map was A/B tested on 2026-11-15 19:22: false and true fail identically,
        // so the guide-UI crash was never about who owns the map.
        NavTrace.log("GUIDE", "params addMap=false realNavi=true fullScreen=false")
        try {
            // The navi scene owns the shared map engine; set the SDK's day/night setting
            // and initial nav palette before onCreate spawns the guide engine.
            _sdkNightMode.value = null
            MapSceneController.enterNaviScene()
            MapSceneController.applyNaviDayNight(dark = navDark, autoMode = naviAutoMode)
            // Default is to open guidance in "whole route overview". At a standstill the SDK
            // stays there and re-fits the camera on every manual zoom, which is exactly the
            // "map keeps snapping back to the overview" report. Start in driving view and
            // let the user ask for the overview from the HUD.
            val startByFullView = runCatching {
                BaiduNaviManagerFactory.getProfessionalNaviSettingManager().setStartByFullView(false)
            }.onFailure {
                NavTrace.log("GUIDE", "setStartByFullView threw ${it.javaClass.simpleName}")
            }
            NavTrace.log("GUIDE", "setStartByFullView(false) ok=${startByFullView.isSuccess}")
            // Pre-configure fixed dual-close-up / preset zoom and overview-zoom lock BEFORE
            // onCreate so the first guidance frame starts in detailed close-up instead of
            // Baidu's low-detail auto-scale.
            resetAutoCameraState()
            MapSceneController.pinNaviView(effectiveTargetZoom())
            ensureNativeTtsRegistered()
            applyBaiduVoiceMode()
            applyNaviDisplaySettings(true)
            val view = runCatching {
                NavTrace.arm("guide-pre-oncreate")
                NavTrace.log("GUIDE", "onCreate begin")
                manager.onCreate(a, BNGuideConfig.Builder().params(bundle).build())
            }.onFailure {
                Log.e(TAG, "guide onCreate failed", it)
                NavTrace.log("GUIDE", "onCreate failed ${it.javaClass.simpleName}: ${it.message}")
                _status.value = "导航启动失败: ${it.javaClass.simpleName}"
            }.getOrNull()
            if (view == null) {
                NavTrace.log("GUIDE", "onCreate returned null")
                _status.value = "导航启动失败：无法创建导航视图"
                return failGuideStart("onCreate null")
            }
            // onCreate spawns the navi engine; if it throws on its own thread the SDK
            // handler would exit the process silently. Re-arm immediately.
            NavTrace.arm("guide-post-oncreate")
            NavTrace.log("GUIDE", "onCreate returned ${view.javaClass.simpleName}")
            // Guide creation reconfigures the map scene; re-assert the resolved day/night state.
            MapSceneController.applyNaviDayNight(dark = navDark, autoMode = naviAutoMode)

            guideManager = manager
            guideSession++
            guideActive = true
            guideStarted = false
            guideResumed = false
            guideInBackground = false
            lastBridgeType = Int.MIN_VALUE
            AppGraph.updateNavSpeedLimit(null)
            acquireNavWakeLock(a.applicationContext, "startGuide")
            _guideView.value = view
            _active.value = true
            _status.value = "导航启动中…"
            AppGraph.updateNavRuntime { it.copy(planning = false, guideActive = true, status = "引导中") }
            startHeartbeat()
            // Keep the guide view VISIBLE and laid out for the native engine. It is
            // hosted behind the persistent TextureMapView, so its own HUD is covered
            // while callbacks/lifecycle still run.
            view.alpha = 1f
            view.visibility = View.VISIBLE
            view.isClickable = false
            view.isFocusable = false
            Log.i(TAG, "guide view created, attaching visible behind map")
            runCatching {
                manager.setNaviListener(naviListener)
                manager.setTrafficLightListener(trafficLightListener)
            }.onFailure { Log.w(TAG, "guide listener attach failed: ${it.message}") }
            _state.update {
                it.copy(
                    navState = NavState.CRUISE,
                    route = routePaths.getOrNull(_selectedRouteIndex.value).orEmpty(),
                    arrived = false,
                    reroute = false,
                )
            }
            startWhenLaidOut(view, manager, 0)
            return true
        } catch (t: Throwable) {
            Log.e(TAG, "guide start failed", t)
            NavTrace.log("GUIDE", "start failed ${t.javaClass.simpleName}: ${t.message}")
            _status.value = "导航启动失败: ${t.javaClass.simpleName}"
            return failGuideStart(t.javaClass.simpleName)
        }
    }

    /**
     * A 2s heartbeat is the only reliable trace for a native crash: the Java
     * uncaught handler never runs, but the last line in nav-trace.log tells us
     * whether the process died before onCreate, after layout, or during onStart.
     */
    private fun acquireNavWakeLock(context: Context, reason: String) {
        val acquired = synchronized(wakeLockLock) {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return@synchronized false
            val wl = navWakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, NAV_WAKELOCK_TAG).apply {
                setReferenceCounted(false)
                navWakeLock = this
            }
            if (!wl.isHeld) {
                runCatching {
                    wl.acquire(NAV_WAKELOCK_TIMEOUT_MS)
                    true
                }.getOrDefault(false)
            } else {
                false
            }
        }
        if (acquired) {
            NavTrace.log("GUIDE", "wakeLock acquired reason=$reason")
        }
    }

    private fun releaseNavWakeLock(reason: String) {
        val released = synchronized(wakeLockLock) {
            val wl = navWakeLock.also { navWakeLock = null } ?: return@synchronized false
            if (wl.isHeld) {
                runCatching {
                    wl.release()
                    true
                }.getOrDefault(false)
            } else {
                false
            }
        }
        if (released) {
            NavTrace.log("GUIDE", "wakeLock released reason=$reason")
        }
    }

    private fun startHeartbeat() {
        stopHeartbeat()
        val runnable = object : Runnable {
            override fun run() {
                if (!guideActive) return
                // Renew only if the finite WakeLock expired on a 4h+ drive; zero Binder IPC otherwise.
                val needsRenew = synchronized(wakeLockLock) { navWakeLock?.isHeld == false }
                if (needsRenew) {
                    activity?.applicationContext?.let { acquireNavWakeLock(it, "heartbeat-renew") }
                }
                if (cameraHeightMode == NavCameraConfig.MODE_AUTO &&
                    pendingAutoZoomEval == null &&
                    autoZoomAnimTask == null
                ) {
                    evaluateAutoZoomOnMain()
                }
                val v = _guideView.value
                NavTrace.log(
                    "HEARTBEAT",
                    "started=$guideStarted resumed=$guideResumed " +
                        "attached=${v?.isAttachedToWindow} size=${v?.width}x${v?.height} " +
                        "route=${_state.value.route.size} idx=${_selectedRouteIndex.value} " +
                        "state=${_state.value.navState} speed=${_state.value.speedKmh} " +
                        "limit=${_state.value.speedLimit}",
                )
                mainHandler.postDelayed(this, 2_000L)
            }
        }
        heartbeat = runnable
        mainHandler.postDelayed(runnable, 2_000L)
    }

    private fun stopHeartbeat() {
        heartbeat?.let { mainHandler.removeCallbacks(it) }
        heartbeat = null
    }

    private fun hostLifecycle(): HostLifecycle = when (lifecycleOwner?.lifecycle?.currentState) {
        Lifecycle.State.CREATED -> HostLifecycle.CREATED
        Lifecycle.State.STARTED -> HostLifecycle.STARTED
        Lifecycle.State.RESUMED -> HostLifecycle.RESUMED
        Lifecycle.State.DESTROYED -> HostLifecycle.DESTROYED
        else -> HostLifecycle.PAUSED
    }

    /**
     * Abort before onStart: remove the App-owned view and roll back the scene without
     * calling the native onPause/onStop/onDestroy chain on a host that is not RESUMED.
     */
    private fun abortGuideStart(reason: String, view: View) {
        (view.parent as? ViewGroup)?.removeView(view)
        _status.value = "导航启动已取消：$reason"
        failGuideStart(reason)
    }

    private fun startWhenLaidOut(view: View, manager: IBNRouteGuideManager, attempt: Int) {
        mainHandler.postDelayed({
            // A stale runnable from a previous guide must never touch the new one.
            if (_guideView.value !== view) return@postDelayed
            if (!guideActive) return@postDelayed
            val host = hostLifecycle()
            val decision = GuideStartGate.decide(
                active = guideActive,
                viewMatches = true,
                attached = view.isAttachedToWindow,
                width = view.width,
                height = view.height,
                host = host,
            )
            NavTrace.log(
                "GUIDE",
                "layout attempt=$attempt attached=${view.isAttachedToWindow} " +
                    "size=${view.width}x${view.height} host=$host decision=$decision",
            )
            when (decision) {
                GuideStartDecision.ABORT -> {
                    abortGuideStart("host-$host", view)
                    return@postDelayed
                }
                GuideStartDecision.WAIT_FOR_LAYOUT -> {
                    if (attempt < 40) {
                        startWhenLaidOut(view, manager, attempt + 1)
                    } else {
                        _status.value = "导航启动失败：视图未布局"
                        abortGuideStart("layout-timeout", view)
                    }
                    return@postDelayed
                }
                GuideStartDecision.START -> Unit
            }
            // Re-check immediately before handing control to the native guide; this is
            // the last point at which a backgrounded Activity can be rejected safely.
            if (hostLifecycle() != HostLifecycle.RESUMED) {
                abortGuideStart("host-changed", view)
                return@postDelayed
            }
            runCatching {
                NavTrace.arm("guide-pre-onstart")
                NavTrace.log("GUIDE", "onStart begin")
                manager.onStart()
                NavTrace.log("GUIDE", "onResume begin")
                manager.onResume()
            }.onSuccess {
                NavTrace.arm("guide-started")
                guideStarted = true
                guideResumed = true
                _status.value = "导航中"
                NavTrace.log("GUIDE", "started addMap=false")
                Log.i(TAG, "guide started, addMap=false")
                // onStart is when the SDK initializes its auto day/night engine;
                // sync the resolved state again right after it.
                MapSceneController.applyNaviDayNight(dark = navDark, autoMode = naviAutoMode)
                // Re-assert display settings (multiRoute=false + clear popup layers) after
                // the guide is actually running.
                applyBaiduVoiceMode()
                applyNaviDisplaySettings(true)
                // Sync auto-scale/car-lock synchronously right after onStart (not 300ms later)
                // so we never introduce an app-driven secondary zoom/perspective jump. Only exit
                // fullView if the SDK's RouteGuideFSM actually opened in Fullview.
                MapSceneController.setNavBrowseStatus(false)
                val initialZoom = effectiveTargetZoom()
                if (cameraHeightMode == NavCameraConfig.MODE_AUTO) {
                    appliedAutoZoom = initialZoom
                }
                MapSceneController.pinNaviView(initialZoom)
                scheduleAutoZoomEvaluation()
                val glassState = MapSceneController.currentGuideGlassState()
                val exitedFullView = if (MapSceneController.isInGuideFullView()) {
                    runCatching { manager.fullView(false) }.isSuccess
                } else {
                    false
                }
                update { it.copy(fullView = false) }
                // Delayed cleanup only touches popup overlay layers (never camera/scale).
                val startSession = guideSession
                mainHandler.postDelayed({
                    if (startSession != guideSession || !guideActive) return@postDelayed
                    MapSceneController.clearRoutePopupLayers()
                }, 300L)
                NavTrace.log(
                    "GUIDE",
                    "onStart done, glassState=$glassState exitedFullView=$exitedFullView",
                )
                if (_selectedRouteIndex.value > 0) {
                    runCatching { manager.selectRoute(_selectedRouteIndex.value) }
                        .onFailure { Log.w(TAG, "guide selectRoute failed: ${it.message}") }
                    applyNaviDisplaySettings(true)
                }
            }.onFailure {
                Log.e(TAG, "guide start lifecycle failed", it)
                NavTrace.log("GUIDE", "start failed ${it.javaClass.simpleName}: ${it.message}")
                _status.value = "导航启动失败: ${it.javaClass.simpleName}"
                stop()
            }
        }, if (attempt == 0) 30L else 60L)
    }

    /**
     * Guidance display switches.
     *
     * - `setIsOnlyDisplayMainRoute(true)`: the SDK shows the alternative routes and their
     *   "更近/更远 慢N分钟" bubbles by default. Turning it off during guidance is purely a
     *   config change on our side — it is NOT an SDK limitation.
     * - `setMapTrafficLightEnable(true)`: the map's own traffic-light icons were drawn but
     *   without state/countdown because this was never enabled.
     *
     * Both are restored on exit so the next session starts from the SDK defaults.
     */
    private fun applyNaviDisplaySettings(enable: Boolean) {
        // carnavi:9.0.2 lacks JNIGuidanceInterface.setIsOnlyDisplayMainRoute, but the
        // official IBNCommonSetting.setMultiRouteEnable(false) routes through
        // RGMultiRouteModel -> BNRouteGuider.updateInstantConfigParams(isCloseInstant=true)
        // -> native setFuncConfigParams (present in libapp_BaiduNaviApplib.so).
        // Turn multi-route OFF while guiding so only the active route renders, and restore
        // it to ON when leaving guidance so route planning keeps returning multiple tabs.
        val multiRouteEnable = !enable
        val multiRoute = runCatching {
            BaiduNaviManagerFactory.getCommonSettingManager().setMultiRouteEnable(multiRouteEnable)
        }.onFailure {
            NavTrace.log("GUIDE", "setMultiRouteEnable($multiRouteEnable) threw ${it.javaClass.simpleName}")
        }
        val popupCleared = if (enable) MapSceneController.clearRoutePopupLayers() else emptyList()
        val light = runCatching {
            BaiduNaviManagerFactory.getProfessionalNaviSettingManager()
                .setMapTrafficLightEnable(enable)
        }
        NavTrace.log(
            "GUIDE",
            "displaySettings multiRoute=$multiRouteEnable ok=${multiRoute.isSuccess} " +
                "popupCleared=$popupCleared trafficLight=$enable ok=${light.isSuccess}",
        )
    }

    fun stop() {
        // Can be reached from SDK callback threads (onNaviGuideEnd) or from the UI.
        // Removing the guide view off the main thread throws, so marshal first.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            NavTrace.log("GUIDE", "stop off-main thread=${Thread.currentThread().name}, posting")
            mainHandler.post { stop() }
            return
        }
        if (stopping) {
            NavTrace.log("GUIDE", "stop ignored: already stopping")
            return
        }
        stopping = true
        try {
            NavTrace.log("GUIDE", "stop requested active=$guideActive")
            cancelPendingExitFullView()
            resetAutoCameraState()
            // Any route plan still in flight belongs to the session that is ending.
            cancelPlan("nav-stop")
            stopHeartbeat()
            val manager = guideManager
            val view = _guideView.value
            // Mark the session inactive and bump guideSession before any SDK lifecycle
            // call so in-flight SDK callbacks cannot repopulate state after stop().
            guideActive = false
            guideStarted = false
            guideResumed = false
            guideInBackground = false
            guideSession++
            releaseNavWakeLock("stop")
            _guideView.value = null
            if (manager != null) {
                // P1 timing, part 1: drop the navi layers while the engine is still alive.
                // After onDestroy the controller can already be unusable.
                MapSceneController.restoreCruiseScene("pre-destroy", dark = appDark)
                runCatching { manager.removeNaviListener(naviListener) }
                    .onFailure { NavTrace.log("GUIDE", "removeNaviListener threw ${it.javaClass.simpleName}") }
            }
            // Each lifecycle step is isolated: an exception in onPause/onStop must not
            // skip the final onDestroy. There is no proven removeTrafficLightListener,
            // so the listener is only neutralised by guideActive/callback guards.
            if (manager != null) {
                runCatching { manager.onPause() }
                    .onFailure { NavTrace.log("GUIDE", "onPause threw ${it.javaClass.simpleName}") }
                runCatching { manager.onStop() }
                    .onFailure { NavTrace.log("GUIDE", "onStop threw ${it.javaClass.simpleName}") }
                runCatching { manager.onDestroy(false) }
                    .onFailure { NavTrace.log("GUIDE", "onDestroy threw ${it.javaClass.simpleName}") }
            }
            guideManager = null
            val parent = view?.parent as? ViewGroup
            NavTrace.log(
                "HOST",
                "guideView remove parent=${parent?.javaClass?.simpleName ?: "none"} " +
                    "children=${parent?.childCount ?: 0}",
            )
            parent?.removeView(view)
            applyNaviDisplaySettings(false)
            // Part 2 — unconditional on purpose. If `guideManager` was already null (e.g.
            // the SDK ended guidance itself before we got here) the old code skipped the
            // whole restore, which left the destination pin, the navi palette and the
            // guidance zoom on the shared engine until the process restarted.
            MapSceneController.restoreCruiseScene("post-destroy", dark = appDark)
            _sdkNightMode.value = null
            _sceneRevision.value += 1
            val session = guideSession
            cancelRestoreVerify()
            val verifyTask = Runnable {
                // A new guide or route plan within 600 ms owns the scene now; the old verify
                // must not clear a newly planned route or restore cruise over it (VA-N04).
                if (session == guideSession && !guideActive && !routeReady && planHandler == null) {
                    MapSceneController.restoreCruiseScene("verify", dark = appDark)
                }
            }
            restoreVerifyTask = verifyTask
            mainHandler.postDelayed(verifyTask, 600L)
            _active.value = false
            AppGraph.updateNavRuntime {
                it.copy(
                    planning = false,
                    guideActive = false,
                    status = if (naviInited) "空闲" else "未初始化",
                )
            }
            routeReady = false
            pendingPlan = null
            pendingPlanResult = null
            _state.value = NavUiState()
            // Route tabs/paths are per-destination UI state; do not let them reappear
            // in the next search session after a real navigation ends.
            routePaths = emptyList()
            _routeTabs.value = emptyList()
            _selectedRouteIndex.value = 0
            // The next guide may start with the same speed/limit as the previous one;
            // keeping these two values would make onSpeedUpdate drop the first update.
            lastTurnIconName = null
            lastSpeed = Int.MIN_VALUE
            lastLimit = Int.MIN_VALUE
            lastBridgeType = Int.MIN_VALUE
            AppGraph.updateNavSpeedLimit(null)
            _status.value = "导航已结束"
            // Cut any instruction that is still playing; navigation is over.
            compactTtsDispatcher?.stopAll()
            nativeTtsDispatcher?.stopAll()
            mainHandler.post { runCatching { speaker?.stop() } }
        } finally {
            stopping = false
        }
    }

    /**
     * Atomic compound update. Several SDK callbacks can arrive concurrently; a plain
     * `_state.value = f(_state.value)` would lose whichever field the other thread wrote
     * between the read and the write (VA-N06).
     */
    private fun update(f: (NavUiState) -> NavUiState) {
        _state.update(f)
    }

    /**
     * The SDK invokes these callbacks on its own threads, and anything thrown there is
     * "uncaught" from the app's point of view: the navi SDK's handler then exits the
     * process. A HUD-side null must never be able to kill navigation, so every callback
     * body is contained and traced instead.
     */
    private fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            NavTrace.log("CALLBACK", "$what threw ${t.javaClass.name}: ${t.message}")
            NavTrace.log("CALLBACK", t.stackTraceToString())
        }
    }

    private fun updateForSession(session: Int, f: (NavUiState) -> NavUiState) {
        _state.update { cur ->
            if ((!guideActive && guideManager == null) || session != guideSession) cur else f(cur)
        }
    }

    /**
     * A stopped guide can still deliver callbacks. Without this gate a late lane/light
     * event repopulates the state that stop() just cleared, which looks like "导航结束
     * 后 HUD 又亮了一下" and can bleed into the next session (VA-N06).
     */
    private fun guardedActive(what: String, block: (Int) -> Unit) {
        // Capture the session before any blocking NavTrace.log() so a callback that passed
        // entry right before stop() cannot overwrite cleared state after stop() finishes.
        val session = guideSession
        if (!guideActive && guideManager == null) {
            NavTrace.log("CALLBACK", "drop $what session=ended")
            return
        }
        guarded(what) { block(session) }
    }

    private val naviListener = object : IBNaviListener() {
        override fun onGuideInfoUpdate(info: BNaviInfo?, panel: GuidePanelMessage?) = guardedActive("onGuideInfoUpdate") { session ->
            if (info == null) return@guardedActive
            val nextManeuver = parseNavManeuver(info.turnIconName)
            val nextRoad = info.roadName?.takeIf { it.isNotBlank() }
                ?: _state.value.turn?.roadName?.takeIf { it.isNotBlank() }
                ?: currentRoad
            if (info.turnIconName != lastTurnIconName) {
                lastTurnIconName = info.turnIconName
                NavTrace.log(
                    "TURN",
                    "icon=${info.turnIconName} -> $nextManeuver dist=${info.distance} road=$nextRoad",
                )
            }
            updateForSession(session) {
                resolveNavGuideTurnUpdate(
                    current = it,
                    distanceM = info.distance,
                    rawRoadName = info.roadName,
                    fallbackCurrentRoad = currentRoad,
                    turnIconName = info.turnIconName,
                )
            }
            scheduleAutoZoomEvaluation()
        }

        override fun onRoadNameUpdate(name: String?) = guardedActive("onRoadNameUpdate") { _ ->
            currentRoad = name ?: ""
        }

        override fun onRemainInfoUpdate(remainDistance: Int, remainTime: Int) = guardedActive("onRemainInfoUpdate") { session ->
            updateForSession(session) { it.copy(eta = NavEta(remainTime, remainDistance, System.currentTimeMillis() + remainTime * 1000L)) }
        }

        override fun onLaneInfoUpdate(action: IBNaviListener.Action?, items: MutableList<BNavLineItem>?) =
            guardedActive("onLaneInfoUpdate") { session ->
                val names = items.orEmpty().map { it.resName }
                val lanes = if (action != IBNaviListener.Action.HIDE) {
                    LaneDrawableMapper.fromResourceNames(names)
                } else emptyList()
                // Raw resource names + parsed count let us distinguish SDK non-delivery from
                // mapper drops in one log line alongside the active turn distance/maneuver.
                NavTrace.log(
                    "LANE",
                    "action=$action turn=${_state.value.turn?.distanceM}/${_state.value.turn?.maneuver} " +
                        "parsed=${lanes.size} res=${names.joinToString(",")}",
                )
                updateForSession(session) {
                    it.copy(
                        lanes = lanes,
                        navState = if (it.arrived) NavState.ARRIVED else if (lanes.isNotEmpty()) NavState.INTERSECTION else it.navState,
                    )
                }
                scheduleAutoZoomEvaluation()
            }

        override fun onMainSideBridgeUpdate(type: Int) = guardedActive("onMainSideBridgeUpdate") { _ ->
            if (type == lastBridgeType) return@guardedActive
            lastBridgeType = type
            NavTrace.log("BRIDGE", "onMainSideBridgeUpdate type=$type")
        }

        override fun onSpeedUpdate(speed: Int, speedLimit: Int) = guardedActive("onSpeedUpdate") { session ->
            if (speed == lastSpeed && speedLimit == lastLimit) return@guardedActive
            lastSpeed = speed
            lastLimit = speedLimit
            val resolvedLimit = NavSentinels.limit(speedLimit)
            AppGraph.updateNavSpeedLimit(resolvedLimit)
            updateForSession(session) { it.copy(speedKmh = NavSentinels.speed(speed) ?: 0, speedLimit = resolvedLimit) }
            scheduleAutoZoomEvaluation()
        }

        override fun onCameraInfoChanged(list: MutableList<BNCameraInfo>?) = guardedActive("onCameraInfoChanged") { session ->
            // Filter strictly to speed-enforcement cameras so red-light/parking/bus-lane
            // cameras are never mislabeled as speed traps or mask real speed cameras.
            val c = list.orEmpty()
                .filter { CameraType.fromBaiduCode(it.type).isSpeedEnforcement }
                .minByOrNull { it.dist }
            updateForSession(session) {
                it.copy(
                    camera = c?.let { cam ->
                        NavCamera(CameraType.fromBaiduCode(cam.type), cam.dist, NavSentinels.limit(cam.speedLimit))
                    },
                    navState = if (it.arrived) NavState.ARRIVED else if (c != null) NavState.CAMERA else it.navState,
                )
            }
        }

        override fun onRemainLightsUpdate(remainLights: Int, remainTime: Int) = guardedActive("onRemainLightsUpdate") { _ ->
            this@BaiduNavSource.remainLights = remainLights
        }

        override fun onArriveDestination() = guardedActive("onArriveDestination") { session ->
            NavTrace.log("NAVI", "onArriveDestination")
            updateForSession(session) { it.copy(arrived = true, navState = NavState.ARRIVED, turn = null, lanes = emptyList(), camera = null) }
        }

        override fun onStartYawing(reason: String?) = guardedActive("onStartYawing") { session ->
            NavTrace.log("NAVI", "onStartYawing reason=$reason")
            updateForSession(session) { it.copy(reroute = true, navState = NavState.REROUTE, lanes = emptyList()) }
        }

        override fun onYawingSuccess() = guardedActive("onYawingSuccess") { session ->
            NavTrace.log("NAVI", "onYawingSuccess")
            updateForSession(session) { it.copy(reroute = false) }
            // Refresh route polyline/overview bounds and suppress any newly created
            // alternative-route comparison bubbles on the new route.
            mainHandler.post {
                if (guideActive && session == guideSession) {
                    captureRoute()
                    applyNaviDisplaySettings(true)
                }
            }
        }

        override fun onNaviGuideEnd() = guardedActive("onNaviGuideEnd") { _ ->
            NavTrace.log("NAVI", "onNaviGuideEnd")
            // This is the SDK ending guidance on its own (arrival, internal quit, ...).
            // Setting active=false alone left the guide alive and the map engine parked
            // in the nav scene, which is exactly the "exit keeps the black 3D map"
            // symptom. Tear the session down like an explicit exit does.
            stop()
        }

        override fun onDayNightChanged(mode: IBNaviListener.DayNightMode?) = guardedActive("onDayNightChanged") { session ->
            NavTrace.log("SCENE", "onDayNightChanged sdk=$mode auto=$naviAutoMode navDark=$navDark")
            mainHandler.post {
                if (!guideActive || session != guideSession) return@post
                if (naviAutoMode) {
                    // Light / light-system mode with night anti-glare enabled: follow the SDK's
                    // auto sunrise/sunset/tunnel decision and propagate it to our TextureMapView.
                    val sdkNight = when (mode) {
                        IBNaviListener.DayNightMode.NIGHT -> true
                        IBNaviListener.DayNightMode.DAY -> false
                        else -> null
                    }
                    if (sdkNight != null) {
                        val paletteChanged = navDark != sdkNight
                        _sdkNightMode.value = sdkNight
                        navDark = sdkNight
                        if (paletteChanged) {
                            MapSceneController.applyNaviDayNight(dark = sdkNight, autoMode = true)
                        }
                    }
                } else {
                    // Forced dark mode: re-assert locked night palette so the SDK cannot flip to day.
                    MapSceneController.applyNaviDayNight(dark = true, autoMode = false)
                }
            }
        }
    }

    private val trafficLightListener = object : IBNRouteGuideManager.TrafficLightListener {
        override fun onTrafficLightUpdate(lights: ArrayList<BNTrafficLight>?) = guardedActive("onTrafficLightUpdate") { session ->
            val detail = lights.orEmpty().firstOrNull()?.detailList?.firstOrNull { it.isMainFlow }
                ?: lights.orEmpty().firstOrNull()?.detailList?.firstOrNull()
            // Delivery evidence: whether the navi listener actually ships per-light state.
            // "The engine draws a light icon" is not proof that this callback delivered.
            NavTrace.log(
                "NAVI",
                "TL n=${lights?.size ?: 0} main=${detail?.isMainFlow} " +
                    "color=${detail?.color} countdown=${detail?.countdownTime} " +
                    "direction=${detail?.direction}",
            )
            if (detail == null) {
                updateForSession(session) { it.copy(trafficLight = null) }
                return@guardedActive
            }
            updateForSession(session) {
                it.copy(
                    trafficLight = NavTrafficLight(
                        color(detail.color),
                        detail.countdownTime.takeIf { c -> c > 0 },
                        receivedAtMs = System.currentTimeMillis(),
                    ),
                    navState = if (it.arrived || it.reroute) it.navState else NavState.LIGHT,
                )
            }
        }
    }

    // SDK color codes verified against real-device logs in Phase 2; default UNKNOWN.
    private fun color(code: Int): TrafficLightState = when (code) {
        1 -> TrafficLightState.RED
        2 -> TrafficLightState.GREEN
        3 -> TrafficLightState.YELLOW
        else -> TrafficLightState.UNKNOWN
    }

    private companion object {
        const val TAG = "VeloraNav"
        const val EXIT_OVERVIEW_HANDOVER_FALLBACK_MS = 640L
        const val NAV_WAKELOCK_TAG = "Velora:nav-guide"
        const val NAV_WAKELOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L
    }
}

/**
 * Map `carnavi-9.0.2` turn icon names (`turn_*.png` delivered by `BNaviInfo.turnIconName`,
 * as well as `nsdk_drawable_rg_ic_turn_*` / `nsdk_drawable_rg_hud_turn_*` / `nsdk_ic_turn_*`)
 * to [NavManeuver].
 *
 * Bytecode of `com.baidu.navisdk.api.commonresource.data.{a,b,c}` confirms all 96 runtime
 * `BNaviInfo.turnIconName` values use bare `turn_<name>.png` filenames (e.g. `turn_left.png`,
 * `turn_right.png`, `turn_left_front.png`, `turn_na_ring.png`). Stripping both the file
 * extension and the `turn_` prefix is mandatory — otherwise every turn falls through to STRAIGHT.
 *
 * Primary action prefixes are matched before branch suffixes so `turn_front_2branch_left.png`
 * still maps to STRAIGHT rather than LEFT.
 */
internal fun resolveNavGuideTurnUpdate(
    current: NavUiState,
    distanceM: Int,
    rawRoadName: String?,
    fallbackCurrentRoad: String,
    turnIconName: String?,
): NavUiState {
    val nextManeuver = parseNavManeuver(turnIconName)
    // Prefer explicit next-turn road name from BNaviInfo; if transiently null/blank, keep
    // the previous turn's road name before falling back to currentRoad to prevent flicker.
    val nextRoad = rawRoadName?.takeIf { it.isNotBlank() }
        ?: current.turn?.roadName?.takeIf { it.isNotBlank() }
        ?: fallbackCurrentRoad
    // Do NOT clear `current.lanes` here: on straight corridors with intermediate traffic
    // lights, Baidu SDK flips the distant preview icon (e.g. STRAIGHT -> RIGHT at ~1.4 km)
    // while the immediate intersection's lane guidance is still active and valid. Lane
    // visibility is strictly owned by onLaneInfoUpdate(SHOW/UPDATE/HIDE), yawing, arrival,
    // and stop().
    return current.copy(
        navState = if (current.arrived) NavState.ARRIVED else NavState.TURN,
        turn = NavTurn(distanceM, nextRoad, nextManeuver),
    )
}

internal fun parseNavManeuver(turnIconName: String?): NavManeuver {
    val raw = turnIconName.orEmpty().substringAfterLast('/').trim().lowercase()
    if (raw.isBlank()) return NavManeuver.STRAIGHT
    val body = raw
        .removeSuffix(".png")
        .removeSuffix(".webp")
        .removeSuffix("_dark")
        .removePrefix("nsdk_drawable_rg_ic_turn_")
        .removePrefix("nsdk_drawable_rg_hud_turn_")
        .removePrefix("nsdk_ic_turn_")
        .removePrefix("turn_")
    return when {
        body.startsWith("dest") || body.contains("arrive") -> NavManeuver.ARRIVE
        body.startsWith("ring") || body.startsWith("na_ring") || body.contains("round") -> NavManeuver.ROUNDABOUT
        body == "lb_not_back" -> NavManeuver.LEFT
        body == "rb_not_back" -> NavManeuver.RIGHT
        body.startsWith("back") ||
            body.startsWith("left_back") ||
            body.startsWith("right_back") ||
            body.startsWith("lb_") ||
            body.startsWith("rb_") ||
            body.contains("uturn") -> NavManeuver.UTURN
        body.startsWith("front") ||
            body.startsWith("along") ||
            body.startsWith("branch_center") ||
            body.startsWith("start") ||
            body.startsWith("tollgate") ||
            body.startsWith("inferry") ||
            body.startsWith("outferry") ||
            body.startsWith("via") -> NavManeuver.STRAIGHT
        body.startsWith("left_front") ||
            body.startsWith("lf_") ||
            body.startsWith("slight_left") ||
            body.startsWith("left_side") ||
            body.startsWith("left_straight") ||
            body.startsWith("branch_left_straight") -> NavManeuver.SLIGHT_LEFT
        body.startsWith("right_front") ||
            body.startsWith("near_right_front") ||
            body.startsWith("rf_") ||
            body.startsWith("slight_right") ||
            body.startsWith("right_side") ||
            body.startsWith("right_straight") ||
            body.startsWith("branch_right_straight") -> NavManeuver.SLIGHT_RIGHT
        body.startsWith("left") || body.startsWith("branch_left") -> NavManeuver.LEFT
        body.startsWith("right") || body.startsWith("branch_right") -> NavManeuver.RIGHT
        else -> NavManeuver.STRAIGHT
    }
}/** Auth JSON contains ak/sk/token/uid; never write them to logcat or nav-trace. */
private val AUTH_SECRET_PATTERN =
    Regex("(\"(?:ak|sk|token|uid)\"\\s*:\\s*\")[^\"]*(\")")

internal fun redactAuthMessage(msg: String?): String {
    if (msg.isNullOrBlank()) return ""
    val jsonSafe = msg.replace(AUTH_SECRET_PATTERN) { m ->
        m.groupValues[1] + "***" + m.groupValues[2]
    }
    return SecretRedaction.redact(jsonSafe)
}

/**
 * Pure callback guard for route-plan / route-select handlers so an unexpected SDK exception
 * never crashes the Main looper and stale generations are silently dropped without invoking
 * failure recovery.
 */
internal inline fun runGuardedRouteCallback(
    isCurrent: () -> Boolean,
    onStale: () -> Unit = {},
    block: () -> Unit,
    onFailure: (error: Throwable, stillCurrent: Boolean) -> Unit,
) {
    try {
        if (!isCurrent()) {
            onStale()
            return
        }
        block()
    } catch (t: Throwable) {
        onFailure(t, isCurrent())
    }
}


