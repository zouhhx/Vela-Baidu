package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers

/** Pure BD-09 coordinate holder used exclusively for display-layer browse marker smoothing. */
internal data class MarkerGeoPoint(
    val lat: Double,
    val lng: Double,
)

/**
 * Display-only linear interpolator for the cruise/browse blue-dot marker.
 *
 * Strictly confined to `LiveBaiduMap` visual rendering: interpolated coordinates are never
 * fed back into `LocationRepository`, speed limits, cameras, lanes, or route matching, and
 * active navigation (`navActive == true`) tears down the browse marker completely.
 *
 * Guards:
 * - First fix, post-nav re-entry, post-background/lock-screen return (`onPaused`), reduced motion,
 *   large jumps (> [MAX_GLIDE_DISTANCE_M], e.g. tunnel exit), and stale gaps (> [MAX_GLIDE_GAP_MS])
 *   snap immediately with zero animation.
 * - Sub-meter stationary jitter (< [MIN_GLIDE_DISTANCE_M]) snaps directly without spinning a frame loop.
 * - Consecutive 1–2 Hz driving fixes glide linearly from the exact currently displayed point across
 *   the observed sample interval (clamped to [[MIN_GLIDE_DURATION_MS], [MAX_GLIDE_DURATION_MS]]) so
 *   adjacent segments stitch together at steady velocity without pulsing or snap-back.
 */
internal class BrowseCarMarkerSmoother {
    private var displayed: MarkerGeoPoint? = null
    private var from: MarkerGeoPoint? = null
    private var to: MarkerGeoPoint? = null
    private var startMs: Long = 0L
    private var durationMs: Long = 0L
    private var lastFixMs: Long = 0L
    private var lastAcceptedTarget: MarkerGeoPoint? = null
    private var snapNextTarget: Boolean = false
    private var lastHardSnap: Boolean = false

    val isAnimating: Boolean
        get() = durationMs > 0L && from != null && to != null

    val currentPosition: MarkerGeoPoint?
        get() = displayed

    /** True when the most recent [onNewTarget] call performed a hard snap (not a sub-meter wobble or glide). */
    val lastTargetHardSnapped: Boolean
        get() = lastHardSnap

    /**
     * Feeds a new real BD-09 target fix and returns the coordinate that should be applied to the
     * marker immediately at [nowMs]. When [isAnimating] is true after this call, the UI layer
     * should drive [sampleAt] on vsync frames until [isAnimating] becomes false.
     */
    fun onNewTarget(
        target: MarkerGeoPoint,
        nowMs: Long,
        reducedMotion: Boolean,
    ): MarkerGeoPoint {
        val current = if (isAnimating) sampleAt(nowMs) else displayed

        // Ignore duplicate target notifications (e.g. unrelated Compose recompositions or resuming
        // from lock screen before a fresh GPS fix has arrived) without disrupting an active glide
        // or consuming `snapNextTarget`.
        if (lastAcceptedTarget == target && current != null) {
            if (reducedMotion && isAnimating) {
                lastHardSnap = true
                return snapTo(target, nowMs, updateFixTime = false)
            }
            lastHardSnap = false
            return current
        }

        val prevFixMs = lastFixMs
        val gapMs = if (prevFixMs > 0L && nowMs >= prevFixMs) nowMs - prevFixMs else Long.MAX_VALUE
        lastAcceptedTarget = target

        val shouldSnap = current == null ||
            reducedMotion ||
            snapNextTarget ||
            gapMs > MAX_GLIDE_GAP_MS

        if (shouldSnap) {
            snapNextTarget = false
            lastHardSnap = true
            return snapTo(target, nowMs, updateFixTime = true)
        }

        val distM = BaiduMappers.haversine(current.lat, current.lng, target.lat, target.lng)
        if (!distM.isFinite() || distM < MIN_GLIDE_DISTANCE_M || distM > MAX_GLIDE_DISTANCE_M) {
            lastHardSnap = !distM.isFinite() || distM > MAX_GLIDE_DISTANCE_M
            return snapTo(target, nowMs, updateFixTime = true)
        }

        lastHardSnap = false
        lastFixMs = nowMs
        from = current
        to = target
        startMs = nowMs
        durationMs = resolveGlideDurationMs(gapMs)
        displayed = current
        return current
    }

    /**
     * Samples the smoothed display position at [nowMs]. Ends the glide cleanly once elapsed time
     * reaches [durationMs] so the marker rests on the exact final target coordinate.
     */
    fun sampleAt(nowMs: Long): MarkerGeoPoint? {
        val startPt = from
        val endPt = to
        val dur = durationMs
        if (startPt == null || endPt == null || dur <= 0L) {
            return displayed
        }
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        if (elapsed >= dur) {
            displayed = endPt
            from = endPt
            durationMs = 0L
            return endPt
        }
        val t = elapsed.toDouble() / dur.toDouble()
        val interpolated = MarkerGeoPoint(
            lat = startPt.lat + (endPt.lat - startPt.lat) * t,
            lng = startPt.lng + (endPt.lng - startPt.lng) * t,
        )
        displayed = interpolated
        return interpolated
    }

    /**
     * Called on Activity `ON_STOP` (screen lock / background): halts any in-flight glide so zero
     * frames run in background, snaps internal state to the latest target, and forces the first
     * new fix after resume to snap rather than animate across the background gap.
     */
    fun onPaused(): MarkerGeoPoint? {
        val endPt = to ?: displayed
        displayed = endPt
        from = endPt
        durationMs = 0L
        snapNextTarget = true
        return endPt
    }

    /**
     * Full reset when entering navigation (`navActive == true`), losing position, or disposing
     * the map so re-entry snaps cleanly to the first fresh location.
     */
    fun reset() {
        displayed = null
        from = null
        to = null
        startMs = 0L
        durationMs = 0L
        lastFixMs = 0L
        lastAcceptedTarget = null
        snapNextTarget = false
        lastHardSnap = false
    }

    private fun snapTo(
        target: MarkerGeoPoint,
        nowMs: Long,
        updateFixTime: Boolean,
    ): MarkerGeoPoint {
        displayed = target
        from = target
        to = target
        startMs = nowMs
        durationMs = 0L
        if (updateFixTime) {
            lastFixMs = nowMs
        }
        return target
    }

    companion object {
        /** Below this displacement (stationary GPS wobble), snap without starting a frame loop. */
        internal const val MIN_GLIDE_DISTANCE_M = 0.8

        /** Above this single-step jump (tunnel exit / GPS teleport), snap directly. */
        internal const val MAX_GLIDE_DISTANCE_M = 200.0

        /** Above this inter-fix gap (lock-screen return / GPS outage), snap directly. */
        internal const val MAX_GLIDE_GAP_MS = 5_000L

        internal const val MIN_GLIDE_DURATION_MS = 350L
        internal const val DEFAULT_GLIDE_DURATION_MS = 950L
        internal const val MAX_GLIDE_DURATION_MS = 1_500L

        internal fun resolveGlideDurationMs(gapMs: Long): Long {
            if (gapMs <= 0L || gapMs > MAX_GLIDE_GAP_MS) return DEFAULT_GLIDE_DURATION_MS
            return gapMs.coerceIn(MIN_GLIDE_DURATION_MS, MAX_GLIDE_DURATION_MS)
        }
    }
}
