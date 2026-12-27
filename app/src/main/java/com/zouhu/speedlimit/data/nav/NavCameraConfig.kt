package com.zouhu.speedlimit.data.nav

/**
 * Pure configuration and camera-state decision rules for navigation camera height (zoom).
 *
 * Baidu Navi SDK 9.0.2 supports zoom levels `15..21` during guidance (`NAV_MIN_SCALE_LEVEL_GUIDE`
 * to `NAV_MAX_SCALE_LEVEL_GUIDE`). Binary inspection of both daytime (`mode_1/navimap.sty`) and
 * nighttime (`mode_21/navimap.sty`) styles confirms that detailed lane markings, dashed dividers,
 * diversion chevrons, crosswalks, and interchange geometry switch on at `lvl[20]` (`zoom >= 20.0f`).
 *
 * Under [MODE_AUTO], instead of relying on Baidu's black-box `setAutoScale(true)` (which often
 * zooms back out to low-detail levels 17–19), Vela runs a dual close-up adaptive controller
 * locked inside `[AUTO_ZOOM_WIDE_CLOSE, AUTO_ZOOM_NEAR_CLOSE]` (`20.0f .. 20.8f`) via
 * `setFixedLevelEnable(true)` + smooth stepped `setFixedLevel(zoom)`, ensuring detailed lane
 * rendering stays active in both urban and highway driving.
 */
object NavCameraConfig {
    const val MODE_AUTO = "auto"
    const val MODE_HIGH = "high"
    const val MODE_STANDARD = "standard"
    const val MODE_CLOSE = "close"

    /** Fixed zoom levels for explicit user presets. */
    const val ZOOM_HIGH = 16.8f
    const val ZOOM_STANDARD = 18.2f
    const val ZOOM_CLOSE = 20.0f

    /**
     * Dual close-up zoom levels for [MODE_AUTO], measured from real-device night screenshots
     * and verified against `mode_1`/`mode_21` `navimap.sty` `lvl[20]`..`lvl[21]` lane detail bounds:
     * - [AUTO_ZOOM_WIDE_CLOSE]: highway / expressway cruising close-up (still >= 20.0 to preserve
     *   full lane lines, dividers, and interchange detail; never drops to low-detail far zoom).
     * - [AUTO_ZOOM_NEAR_CLOSE]: urban low-speed & approaching-junction close-up (~1.74x wider on
     *   screen than wide-close, staying 0.2 below Baidu's `NAV_MAX_SCALE_LEVEL_GUIDE = 21`).
     */
    const val AUTO_ZOOM_WIDE_CLOSE = 20.0f
    const val AUTO_ZOOM_NEAR_CLOSE = 20.8f
    const val DEFAULT_FALLBACK_ZOOM = AUTO_ZOOM_NEAR_CLOSE

    /** Hysteresis & debounce thresholds for [AutoNavCameraController]. */
    const val WIDE_ENTER_SPEED_KMH = 65
    const val NEAR_ENTER_SPEED_KMH = 45
    const val WIDE_ENTER_TURN_DIST_M = 450
    const val JUNCTION_ENTER_TURN_DIST_M = 260
    const val JUNCTION_LANE_ENTER_TURN_DIST_M = 320
    const val URGENT_JUNCTION_TURN_DIST_M = 200
    const val WIDE_ENTER_DEBOUNCE_MS = 2_500L
    const val LOW_SPEED_ENTER_DEBOUNCE_MS = 2_000L
    const val JUNCTION_ENTER_DEBOUNCE_MS = 600L
    const val MIN_SWITCH_COOLDOWN_MS = 4_000L

    /** Smooth stepped transition timing between [AUTO_ZOOM_WIDE_CLOSE] and [AUTO_ZOOM_NEAR_CLOSE]. */
    const val AUTO_ZOOM_TRANSITION_MS = 650L
    const val AUTO_ZOOM_STEP_INTERVAL_MS = 50L

    enum class AutoCameraTier(val zoom: Float) {
        NEAR_CLOSE(AUTO_ZOOM_NEAR_CLOSE),
        WIDE_CLOSE(AUTO_ZOOM_WIDE_CLOSE),
    }

    data class AutoCameraDecision(
        val tier: AutoCameraTier,
        val changed: Boolean,
        val nextCheckDelayMs: Long?,
    )

    data class Option(
        val id: String,
        val label: String,
        val fixedZoom: Float?,
    )

    val OPTIONS: List<Option> = listOf(
        Option(id = MODE_AUTO, label = "自动", fixedZoom = null),
        Option(id = MODE_HIGH, label = "高视角", fixedZoom = ZOOM_HIGH),
        Option(id = MODE_STANDARD, label = "标准", fixedZoom = ZOOM_STANDARD),
        Option(id = MODE_CLOSE, label = "近景", fixedZoom = ZOOM_CLOSE),
    )

    val VALID_MODES: Set<String> = OPTIONS.mapTo(linkedSetOf()) { it.id }

    fun normalize(raw: String?): String = when (raw?.trim()?.lowercase()) {
        MODE_HIGH -> MODE_HIGH
        MODE_STANDARD -> MODE_STANDARD
        MODE_CLOSE -> MODE_CLOSE
        else -> MODE_AUTO
    }

    /** Returns the static zoom for fixed presets, or `null` when dynamic [MODE_AUTO] is active. */
    fun fixedZoomFor(mode: String?): Float? = when (normalize(mode)) {
        MODE_HIGH -> ZOOM_HIGH
        MODE_STANDARD -> ZOOM_STANDARD
        MODE_CLOSE -> ZOOM_CLOSE
        else -> null
    }

    /** Effective target zoom sent to Baidu's `setFixedLevel` for any camera height mode. */
    fun effectiveTargetZoom(
        mode: String?,
        autoTier: AutoCameraTier = AutoCameraTier.NEAR_CLOSE,
    ): Float = fixedZoomFor(mode) ?: autoTier.zoom

    /**
     * SmoothStep zoom interpolation for transitions between dual close-up tiers,
     * clamped strictly within `[AUTO_ZOOM_WIDE_CLOSE, AUTO_ZOOM_NEAR_CLOSE]`.
     */
    fun interpolateAutoZoom(
        startZoom: Float,
        targetZoom: Float,
        fraction: Float,
    ): Float {
        val t = fraction.coerceIn(0f, 1f)
        val eased = t * t * (3f - 2f * t)
        val raw = startZoom + (targetZoom - startZoom) * eased
        return raw.coerceIn(AUTO_ZOOM_WIDE_CLOSE, AUTO_ZOOM_NEAR_CLOSE)
    }

    /**
     * Returns true when an interrupted auto-zoom transition left [appliedZoom] drifted away from
     * [targetTier]'s zoom level and needs to be smoothly reconciled once camera lock is active.
     */
    fun needsAutoZoomReconcile(
        appliedZoom: Float,
        targetTier: AutoCameraTier,
        tolerance: Float = 0.02f,
    ): Boolean = kotlin.math.abs(appliedZoom - targetTier.zoom) > tolerance

    /**
     * Target zoom level when gliding back from overview or manual/auto recenter.
     *
     * Fixed height modes anchor to their configured zoom level; [MODE_AUTO] anchors to the
     * active dual close-up tier ([activeAutoZoom]) when provided so recenter never falls back
     * to a stale low-detail zoom.
     */
    fun resolveReturnZoom(
        mode: String?,
        savedZoom: Float?,
        fallbackZoom: Float = DEFAULT_FALLBACK_ZOOM,
        activeAutoZoom: Float? = null,
    ): Float = fixedZoomFor(mode) ?: activeAutoZoom ?: savedZoom ?: fallbackZoom

    /**
     * Guard against polluting the saved 3D driving pose with a temporary pinched/panned camera.
     *
     * Overwrite the saved snapshot only while in genuine follow mode (`!wasDetached`) and not
     * already in overview or mid-glide, unless no baseline snapshot exists yet.
     */
    fun shouldCaptureDrivingPose(
        wasFullView: Boolean,
        wasDetached: Boolean,
        isGliding: Boolean,
        hasExistingSnapshot: Boolean,
    ): Boolean {
        if (wasFullView || isGliding) return false
        return !wasDetached || !hasExistingSnapshot
    }

    /**
     * Guard for the post-exit-overview settle runnable in [BaiduNavSource].
     *
     * Never re-lock the C++ engine or re-pin the view if the user has already unlocked browse
     * mode (`nativeBrowseStatus != false`) to pan or zoom the map.
     */
    fun shouldApplyPostExitPin(
        sameSession: Boolean,
        guideActive: Boolean,
        inFullView: Boolean,
        nativeBrowseStatus: Boolean?,
    ): Boolean = sameSession && guideActive && !inFullView && nativeBrowseStatus == false
}

/**
 * Pure, deterministic dual close-up state machine for [NavCameraConfig.MODE_AUTO].
 *
 * Switches smoothly with speed + junction-distance hysteresis, per-transition debounce windows,
 * and minimum switch cooldown so the camera stays rock-steady without oscillating in urban or
 * expressway transition zones.
 */
class AutoNavCameraController {
    var currentTier: NavCameraConfig.AutoCameraTier = NavCameraConfig.AutoCameraTier.NEAR_CLOSE
        private set

    private var pendingTier: NavCameraConfig.AutoCameraTier? = null
    private var pendingSinceMs: Long = Long.MIN_VALUE
    private var lastSwitchMs: Long = Long.MIN_VALUE

    fun reset() {
        currentTier = NavCameraConfig.AutoCameraTier.NEAR_CLOSE
        pendingTier = null
        pendingSinceMs = Long.MIN_VALUE
        lastSwitchMs = Long.MIN_VALUE
    }

    fun evaluate(
        speedKmh: Int,
        turnDistanceM: Int?,
        hasActiveLanes: Boolean,
        nowMs: Long,
    ): NavCameraConfig.AutoCameraDecision {
        val validTurnDist = turnDistanceM?.takeIf { it >= 0 }
        val nearJunction = validTurnDist != null && (
            validTurnDist <= NavCameraConfig.JUNCTION_ENTER_TURN_DIST_M ||
                (hasActiveLanes && validTurnDist <= NavCameraConfig.JUNCTION_LANE_ENTER_TURN_DIST_M)
            )
        val urgentJunction = validTurnDist != null && validTurnDist <= NavCameraConfig.URGENT_JUNCTION_TURN_DIST_M
        val farFromJunction = validTurnDist == null || validTurnDist >= NavCameraConfig.WIDE_ENTER_TURN_DIST_M

        val desiredTier: NavCameraConfig.AutoCameraTier
        val debounceMs: Long
        val bypassCooldown: Boolean

        when (currentTier) {
            NavCameraConfig.AutoCameraTier.NEAR_CLOSE -> {
                val wantsWide = speedKmh >= NavCameraConfig.WIDE_ENTER_SPEED_KMH &&
                    farFromJunction &&
                    (!hasActiveLanes || (validTurnDist != null && validTurnDist >= NavCameraConfig.WIDE_ENTER_TURN_DIST_M))
                if (wantsWide) {
                    desiredTier = NavCameraConfig.AutoCameraTier.WIDE_CLOSE
                    debounceMs = NavCameraConfig.WIDE_ENTER_DEBOUNCE_MS
                    bypassCooldown = false
                } else {
                    pendingTier = null
                    pendingSinceMs = Long.MIN_VALUE
                    return NavCameraConfig.AutoCameraDecision(currentTier, changed = false, nextCheckDelayMs = null)
                }
            }

            NavCameraConfig.AutoCameraTier.WIDE_CLOSE -> {
                if (nearJunction) {
                    desiredTier = NavCameraConfig.AutoCameraTier.NEAR_CLOSE
                    debounceMs = NavCameraConfig.JUNCTION_ENTER_DEBOUNCE_MS
                    bypassCooldown = urgentJunction
                } else if (speedKmh <= NavCameraConfig.NEAR_ENTER_SPEED_KMH) {
                    desiredTier = NavCameraConfig.AutoCameraTier.NEAR_CLOSE
                    debounceMs = NavCameraConfig.LOW_SPEED_ENTER_DEBOUNCE_MS
                    bypassCooldown = false
                } else {
                    pendingTier = null
                    pendingSinceMs = Long.MIN_VALUE
                    return NavCameraConfig.AutoCameraDecision(currentTier, changed = false, nextCheckDelayMs = null)
                }
            }
        }

        if (pendingTier != desiredTier) {
            pendingTier = desiredTier
            pendingSinceMs = nowMs
        }

        val elapsedPending = (nowMs - pendingSinceMs).coerceAtLeast(0L)
        val remainingDebounce = (debounceMs - elapsedPending).coerceAtLeast(0L)
        val remainingCooldown = if (bypassCooldown || lastSwitchMs == Long.MIN_VALUE) {
            0L
        } else {
            (NavCameraConfig.MIN_SWITCH_COOLDOWN_MS - (nowMs - lastSwitchMs).coerceAtLeast(0L)).coerceAtLeast(0L)
        }
        val waitMs = maxOf(remainingDebounce, remainingCooldown)
        if (waitMs > 0L) {
            return NavCameraConfig.AutoCameraDecision(
                tier = currentTier,
                changed = false,
                nextCheckDelayMs = waitMs,
            )
        }

        currentTier = desiredTier
        pendingTier = null
        pendingSinceMs = Long.MIN_VALUE
        lastSwitchMs = nowMs
        return NavCameraConfig.AutoCameraDecision(
            tier = currentTier,
            changed = true,
            nextCheckDelayMs = null,
        )
    }
}
