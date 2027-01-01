package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers

/**
 * Display-only camera follow controller for the cruise/browse map (shared by the home corner
 * mini-map and the expanded full-screen browse map).
 *
 * Strictly confined to `LiveBaiduMap` visual camera rendering:
 * - Never writes back into `LocationRepository`, speed limits, cameras, lanes, or route matching.
 * - Inactive during active navigation (`navActive == true`) and route preview (`preview || fitRoute`).
 *
 * Why this exists:
 * Previously, `LiveBaiduMap` used a 20 m+ deadband (`maxOf(20.0, accuracyM * 0.8)`) followed by a
 * 450 ms `animateMapStatus(newLatLng)` jump while `BrowseCarMarkerSmoother` glided the car dot
 * continuously over ~1000 ms. That caused the dot to drift 10–20 m off center before the map
 * abruptly lurched back to center every 1–3 seconds.
 *
 * Strategy:
 * - During normal driving (or stationary with good GNSS `accuracyM <= 25 m`), deadband is 0: the
 *   camera tracks the exact smoothed [MarkerGeoPoint] from `BrowseCarMarkerSmoother` on the same
 *   vsync frame, keeping the car dot locked to map center while the road network glides smoothly.
 * - When stationary with poor GPS (`accuracyM > 25 m`, e.g. indoors/garage), holds the camera
 *   steady inside `accuracyM * 0.8` so noisy indoor jumps do not shake the map.
 * - Whenever follow resumes with a residual offset (after pinch-zoom, recenter/collapse animation,
 *   coarse->good lock transition, or leaving a poor-accuracy hold), smoothly decays the offset
 *   (`cam(t) = markerPos(t) + offset0 * (1 - u)^3`) over [CATCHUP_DURATION_MS] while simultaneously
 *   tracking the moving marker so there is never a snap or trailing lag.
 * - Respects expanded browse-map user gestures: panning detaches follow until recenter, collapse to
 *   home, or navigation exit; pinching/zooming pauses writes while touching/animating and preserves
 *   the user's new zoom level on resume.
 */
internal class BrowseMapCameraFollower {
    private var lastApplied: MarkerGeoPoint? = null
    private var offsetLat: Double = 0.0
    private var offsetLng: Double = 0.0
    private var catchupStartMs: Long = 0L
    private var catchupDurationMs: Long = 0L

    private var snapNext: Boolean = true
    private var needsReconcileFromMap: Boolean = false
    private var heldByDeadband: Boolean = false
    private var userDetached: Boolean = false
    private var touching: Boolean = false
    private var gestureAnimating: Boolean = false
    private var programmaticAnimActive: Boolean = false
    private var programmaticAnimStartMs: Long = 0L
    private var programmaticAnimUntilMs: Long = 0L

    val isUserDetached: Boolean
        get() = userDetached

    val isAnimating: Boolean
        get() = catchupDurationMs > 0L

    val currentCameraCenter: MarkerGeoPoint?
        get() = lastApplied

    /** True while follow writes must be suppressed due to touch, gesture inertia, or recenter anim. */
    fun isSuppressed(nowMs: Long): Boolean {
        expireProgrammaticAnimIfNeeded(nowMs)
        return userDetached || touching || gestureAnimating || programmaticAnimActive
    }

    /**
     * Resolves the camera center to apply on the current frame for the smoothed [markerPos],
     * or returns `null` if no camera write should be performed on this frame.
     *
     * [actualMapCenter] is queried lazily only when reconciling after a pause/detach/recenter
     * so normal 60/120 Hz follow frames pay zero map-status readback overhead.
     */
    fun step(
        markerPos: MarkerGeoPoint,
        nowMs: Long,
        follow: Boolean,
        moving: Boolean,
        accuracyM: Float,
        reducedMotion: Boolean,
        markerHardSnapped: Boolean,
        actualMapCenter: () -> MarkerGeoPoint?,
    ): MarkerGeoPoint? {
        expireProgrammaticAnimIfNeeded(nowMs)

        if (!follow) {
            clearCatchup()
            heldByDeadband = false
            needsReconcileFromMap = true
            return null
        }

        if (userDetached || touching || gestureAnimating || programmaticAnimActive) {
            clearCatchup()
            heldByDeadband = false
            needsReconcileFromMap = true
            return null
        }

        val currentAnchor = if (needsReconcileFromMap) {
            actualMapCenter() ?: lastApplied
        } else {
            lastApplied
        }

        val deadbandM = resolveStationaryDeadbandM(moving = moving, accuracyM = accuracyM)
        if (deadbandM > 0.0 && currentAnchor != null && !snapNext && !markerHardSnapped) {
            val anchorDistM = BaiduMappers.haversine(
                currentAnchor.lat,
                currentAnchor.lng,
                markerPos.lat,
                markerPos.lng,
            )
            if (anchorDistM.isFinite() && anchorDistM < deadbandM) {
                clearCatchup()
                heldByDeadband = true
                return null
            }
        }

        val wasHeldByDeadband = heldByDeadband
        heldByDeadband = false
        if (needsReconcileFromMap || wasHeldByDeadband) {
            val reconcileFrom = if (needsReconcileFromMap) currentAnchor else lastApplied
            needsReconcileFromMap = false
            if (reconcileFrom != null && !snapNext && !reducedMotion && !markerHardSnapped) {
                startCatchupIfNeeded(fromCamera = reconcileFrom, toMarker = markerPos, nowMs = nowMs)
            } else {
                clearCatchup()
            }
        }

        val shouldHardSnap = snapNext || reducedMotion || markerHardSnapped || lastApplied == null
        if (shouldHardSnap) {
            snapNext = false
            clearCatchup()
            lastApplied = markerPos
            return markerPos
        }

        val resolved = if (catchupDurationMs > 0L) {
            val elapsed = (nowMs - catchupStartMs).coerceAtLeast(0L)
            if (elapsed >= catchupDurationMs) {
                clearCatchup()
                markerPos
            } else {
                val u = elapsed.toDouble() / catchupDurationMs.toDouble()
                val oneMinusU = 1.0 - u
                val remain = oneMinusU * oneMinusU * oneMinusU
                MarkerGeoPoint(
                    lat = markerPos.lat + offsetLat * remain,
                    lng = markerPos.lng + offsetLng * remain,
                )
            }
        } else {
            markerPos
        }

        val prevApplied = lastApplied
        if (prevApplied != null && !isAnimating) {
            val stepM = BaiduMappers.haversine(prevApplied.lat, prevApplied.lng, resolved.lat, resolved.lng)
            if (stepM.isFinite() && stepM < MIN_IDLE_WRITE_DISTANCE_M) {
                return null
            }
        }

        lastApplied = resolved
        return resolved
    }

    /** Called when an external snap sets the browse camera directly (first fix / post-nav reset). */
    fun onExternalCameraReset(center: MarkerGeoPoint?) {
        clearCatchup()
        lastApplied = center
        snapNext = center == null
        needsReconcileFromMap = false
        heldByDeadband = false
        userDetached = false
        touching = false
        gestureAnimating = false
        programmaticAnimActive = false
    }

    /** User touched down on the interactive expanded browse map. */
    fun onBrowseTouchDown() {
        touching = true
        clearCatchup()
        needsReconcileFromMap = true
        // User touch immediately overrides any in-flight recenter/collapse animation.
        programmaticAnimActive = false
    }

    /** User single-finger panned the interactive expanded browse map past touch slop. */
    fun onUserPan() {
        userDetached = true
        clearCatchup()
        needsReconcileFromMap = true
        programmaticAnimActive = false
    }

    /**
     * User lifted fingers on the interactive expanded browse map.
     * Returns true when follow is still attached and should wake up to reconcile/resume.
     */
    fun onBrowseTouchUp(): Boolean {
        val wasTouching = touching
        touching = false
        return wasTouching && !userDetached && !gestureAnimating && !programmaticAnimActive
    }

    /** Baidu reported `onMapStatusChangeStart(..., REASON_GESTURE)` in browse mode. */
    fun onGestureStatusStart() {
        gestureAnimating = true
        clearCatchup()
        needsReconcileFromMap = true
    }

    /**
     * Baidu reported `onMapStatusChangeFinish` in browse mode.
     * Returns true ONLY when a gesture or programmatic animation actually completed and follow
     * should wake up (never triggers during our own steady per-frame follow writes).
     */
    fun onMapStatusChangeFinish(nowMs: Long): Boolean {
        var woke = false
        if (gestureAnimating) {
            gestureAnimating = false
            needsReconcileFromMap = true
            woke = true
        }
        if (programmaticAnimActive && nowMs - programmaticAnimStartMs >= MIN_ANIM_FINISH_GUARD_MS) {
            programmaticAnimActive = false
            needsReconcileFromMap = true
            woke = true
        }
        return woke && !userDetached && !touching
    }

    /** User tapped Recenter in expanded browse map. Re-attaches follow and waits for animation. */
    fun onProgrammaticRecenterStart(nowMs: Long, durationMs: Int) {
        userDetached = false
        clearCatchup()
        snapNext = false
        needsReconcileFromMap = true
        programmaticAnimActive = true
        programmaticAnimStartMs = nowMs
        programmaticAnimUntilMs = nowMs + durationMs.coerceAtLeast(0)
    }

    /**
     * Expanded browse map is collapsing back to the home corner mini-map.
     * Always re-attaches follow; suspends only if a home camera restore animation was started.
     * Returns true if follow should wake up immediately (no restore animation in flight).
     */
    fun onCollapseToHome(nowMs: Long, animatedRestore: Boolean, durationMs: Int): Boolean {
        val shouldWake = userDetached || touching || gestureAnimating || programmaticAnimActive
        userDetached = false
        touching = false
        gestureAnimating = false
        clearCatchup()
        snapNext = false
        needsReconcileFromMap = true
        if (animatedRestore) {
            programmaticAnimActive = true
            programmaticAnimStartMs = nowMs
            programmaticAnimUntilMs = nowMs + durationMs.coerceAtLeast(0)
            return false
        }
        programmaticAnimActive = false
        return shouldWake
    }

    /** Called after a programmatic animation coroutine delay completes as a guaranteed wake-up. */
    fun onProgrammaticAnimCompleted(): Boolean {
        if (!programmaticAnimActive) return false
        programmaticAnimActive = false
        needsReconcileFromMap = true
        return !userDetached && !touching && !gestureAnimating
    }

    /** Called on Activity `ON_STOP` (screen lock / background). */
    fun onPaused() {
        clearCatchup()
        snapNext = true
        needsReconcileFromMap = false
        heldByDeadband = false
        touching = false
        gestureAnimating = false
        programmaticAnimActive = false
    }

    /** Full reset when entering navigation (`navActive == true`) or tearing down the map. */
    fun reset() {
        lastApplied = null
        clearCatchup()
        snapNext = true
        needsReconcileFromMap = false
        heldByDeadband = false
        userDetached = false
        touching = false
        gestureAnimating = false
        programmaticAnimActive = false
        programmaticAnimStartMs = 0L
        programmaticAnimUntilMs = 0L
    }

    private fun startCatchupIfNeeded(
        fromCamera: MarkerGeoPoint,
        toMarker: MarkerGeoPoint,
        nowMs: Long,
    ) {
        val distM = BaiduMappers.haversine(fromCamera.lat, fromCamera.lng, toMarker.lat, toMarker.lng)
        if (!distM.isFinite() || distM <= MIN_CATCHUP_DISTANCE_M || distM > MAX_SMOOTH_CATCHUP_M) {
            clearCatchup()
            return
        }
        offsetLat = fromCamera.lat - toMarker.lat
        offsetLng = fromCamera.lng - toMarker.lng
        catchupStartMs = nowMs
        catchupDurationMs = CATCHUP_DURATION_MS
    }

    private fun expireProgrammaticAnimIfNeeded(nowMs: Long) {
        if (programmaticAnimActive && nowMs >= programmaticAnimUntilMs) {
            programmaticAnimActive = false
            needsReconcileFromMap = true
        }
    }

    private fun clearCatchup() {
        offsetLat = 0.0
        offsetLng = 0.0
        catchupStartMs = 0L
        catchupDurationMs = 0L
    }

    companion object {
        /** Outdoor GNSS accuracy ceiling below which stationary deadband is disabled. */
        internal const val GOOD_GPS_ACCURACY_M = 25.0f

        /** Minimum offset distance worth smoothing during a catch-up blend. */
        internal const val MIN_CATCHUP_DISTANCE_M = 0.6

        /** Above this distance (tunnel exit / coarse-to-good jump), snap instead of gliding across the map. */
        internal const val MAX_SMOOTH_CATCHUP_M = BrowseCarMarkerSmoother.MAX_GLIDE_DISTANCE_M

        /** Sub-pixel threshold below which idle camera writes are skipped to save JNI calls. */
        internal const val MIN_IDLE_WRITE_DISTANCE_M = 0.15

        /** Smooth cubic-out residual offset decay duration when re-locking camera onto moving marker. */
        internal const val CATCHUP_DURATION_MS = 420L

        /** Guard against stale synchronous onMapStatusChangeFinish fired when starting animateMapStatus. */
        internal const val MIN_ANIM_FINISH_GUARD_MS = 80L

        internal fun resolveStationaryDeadbandM(moving: Boolean, accuracyM: Float): Double {
            if (moving) return 0.0
            if (!accuracyM.isFinite() || accuracyM <= GOOD_GPS_ACCURACY_M) return 0.0
            return accuracyM.toDouble() * 0.8
        }
    }
}
