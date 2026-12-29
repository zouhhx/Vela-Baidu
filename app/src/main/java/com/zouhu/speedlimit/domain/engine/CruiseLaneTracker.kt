package com.zouhu.speedlimit.domain.engine

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.Lane

/**
 * One intersection lane-guidance segment parsed from a Baidu HTTP `/api_cruise` response,
 * retaining its GCJ-02 show/hide anchor points so [CruiseLaneTracker] can advance across
 * consecutive intersections and dismiss passed stop-lines locally at 1 Hz between HTTP refreshes.
 */
internal data class CruiseLaneSegment(
    val lanes: List<Lane>,
    val showLatGcj02: Double?,
    val showLngGcj02: Double?,
    val hideLatGcj02: Double?,
    val hideLngGcj02: Double?,
    val guideLatGcj02: Double? = null,
    val guideLngGcj02: Double? = null,
    val fallbackDistanceM: Double = Double.POSITIVE_INFINITY,
    val approachBearingDeg: Double? = null,
)

/**
 * Stateful 1 Hz local lane-guidance tracker for HTTP cruise mode.
 *
 * Solves three real-road instability modes under the HTTP refresh cadence:
 *  1. Retains every upcoming intersection segment from an `/api_cruise` response and keeps
 *     the nearest valid upcoming lane group visible continuously (no 500 m distance gate),
 *     advancing locally at 1 Hz as the car passes each stop-line (`hide_position`).
 *  2. Immediately dismisses a segment once its stop-line falls behind a moving vehicle,
 *     the vehicle turns onto a cross-street, or cached segments expire without a refresh.
 *  3. Bridges transient empty `lane_info` HTTP responses on the same straight road while an
 *     already-cached upcoming stop-line still lies ahead, avoiding mid-road flicker.
 */
internal class CruiseLaneTracker {
    private var segments: List<CruiseLaneSegment> = emptyList()
    private var cachedHeadingDeg: Double? = null
    private var cachedAtMs: Long = 0L

    val hasSegments: Boolean get() = segments.isNotEmpty()

    fun reset() {
        segments = emptyList()
        cachedHeadingDeg = null
        cachedAtMs = 0L
    }

    fun onRefresh(
        newSegments: List<CruiseLaneSegment>,
        carLatGcj02: Double,
        carLngGcj02: Double,
        gps: GpsSample,
        nowMs: Long,
    ): List<Lane> {
        if (newSegments.isNotEmpty()) {
            segments = newSegments
            cachedHeadingDeg = gps.bearingDeg.takeIf { isMovingWithBearing(gps) }
            cachedAtMs = nowMs
            return selectActiveLanes(
                segments = segments,
                carLatGcj02 = carLatGcj02,
                carLngGcj02 = carLngGcj02,
                gps = gps,
                fallbackHeadingDeg = cachedHeadingDeg,
            )
        }

        if (canHoldPreviousOnEmptyRefresh(gps, nowMs)) {
            val held = selectActiveLanes(
                segments = segments,
                carLatGcj02 = carLatGcj02,
                carLngGcj02 = carLngGcj02,
                gps = gps,
                fallbackHeadingDeg = cachedHeadingDeg,
            )
            if (held.isNotEmpty()) return held
        }

        reset()
        return emptyList()
    }

    fun recompute(
        carLatGcj02: Double,
        carLngGcj02: Double,
        gps: GpsSample,
        nowMs: Long = gps.timestampMs,
    ): List<Lane> {
        if (segments.isEmpty()) return emptyList()
        if (isExpired(nowMs)) {
            reset()
            return emptyList()
        }
        return selectActiveLanes(
            segments = segments,
            carLatGcj02 = carLatGcj02,
            carLngGcj02 = carLngGcj02,
            gps = gps,
            fallbackHeadingDeg = cachedHeadingDeg,
        )
    }

    private fun isExpired(nowMs: Long): Boolean =
        cachedAtMs > 0L && nowMs > 0L && (nowMs - cachedAtMs) > SEGMENT_MAX_AGE_MS

    private fun canHoldPreviousOnEmptyRefresh(gps: GpsSample, nowMs: Long): Boolean {
        if (segments.isEmpty()) return false
        val ageMs = nowMs - cachedAtMs
        if (ageMs !in 0L..EMPTY_HOLD_MAX_MS) return false
        val prevHeading = cachedHeadingDeg
        if (prevHeading != null && isMovingWithBearing(gps)) {
            val turnDiff = PassedCameraTracker.angleDiffDeg(gps.bearingDeg, prevHeading)
            if (turnDiff >= SAME_ROAD_HOLD_MAX_TURN_DEG) return false
        }
        return true
    }

    companion object {
        const val SEGMENT_MAX_AGE_MS = 150_000L
        private const val MIN_MOVING_SPEED_MPS = 1.5
        private const val PASS_HIDE_GRACE_M = 20.0
        private const val BEHIND_HIDE_ANGLE_DEG = 110.0
        private const val TURN_OFF_ROAD_ANGLE_DEG = 65.0
        private const val EMPTY_HOLD_MAX_MS = 45_000L
        private const val SAME_ROAD_HOLD_MAX_TURN_DEG = 40.0

        private fun isMovingWithBearing(gps: GpsSample): Boolean =
            gps.hasSpeed && gps.speedMps >= MIN_MOVING_SPEED_MPS && gps.hasBearing

        /**
         * Select the nearest eligible upcoming intersection lane group for the car's current
         * GCJ-02 position and heading. No artificial distance cutoff is applied by default so
         * valid upstream upcoming lane data remains visible continuously until passed, cleared,
         * turned off-road, or expired.
         */
        fun selectActiveLanes(
            segments: List<CruiseLaneSegment>,
            carLatGcj02: Double,
            carLngGcj02: Double,
            gps: GpsSample,
            maxRangeM: Double = Double.POSITIVE_INFINITY,
            fallbackHeadingDeg: Double? = null,
        ): List<Lane> {
            if (segments.isEmpty()) return emptyList()
            val checkHeading = isMovingWithBearing(gps)
            var bestScore = Double.POSITIVE_INFINITY
            var bestLanes: List<Lane> = emptyList()

            for (seg in segments) {
                if (seg.lanes.isEmpty()) continue
                val dShow = if (seg.showLatGcj02 != null && seg.showLngGcj02 != null) {
                    BaiduMappers.haversine(carLatGcj02, carLngGcj02, seg.showLatGcj02, seg.showLngGcj02)
                } else {
                    null
                }
                val dHide = if (seg.hideLatGcj02 != null && seg.hideLngGcj02 != null) {
                    BaiduMappers.haversine(carLatGcj02, carLngGcj02, seg.hideLatGcj02, seg.hideLngGcj02)
                } else {
                    null
                }
                val dGuide = if (seg.guideLatGcj02 != null && seg.guideLngGcj02 != null) {
                    BaiduMappers.haversine(carLatGcj02, carLngGcj02, seg.guideLatGcj02, seg.guideLngGcj02)
                } else {
                    null
                }

                val endLat = seg.hideLatGcj02 ?: seg.guideLatGcj02 ?: seg.showLatGcj02
                val endLng = seg.hideLngGcj02 ?: seg.guideLngGcj02 ?: seg.showLngGcj02
                val dEnd = dHide ?: dGuide ?: dShow

                if (checkHeading) {
                    if (endLat != null && endLng != null && dEnd != null) {
                        val bearingToEnd = PassedCameraTracker.bearingDeg(
                            carLatGcj02,
                            carLngGcj02,
                            endLat,
                            endLng,
                        )
                        val angleToEnd = PassedCameraTracker.angleDiffDeg(gps.bearingDeg, bearingToEnd)
                        if (dEnd > PASS_HIDE_GRACE_M && angleToEnd >= BEHIND_HIDE_ANGLE_DEG) {
                            continue
                        }
                        val refHeading = seg.approachBearingDeg ?: fallbackHeadingDeg
                        if (refHeading != null && dEnd > PASS_HIDE_GRACE_M) {
                            val roadDiff = PassedCameraTracker.angleDiffDeg(gps.bearingDeg, refHeading)
                            if (roadDiff >= TURN_OFF_ROAD_ANGLE_DEG) {
                                continue
                            }
                        }
                    } else if (fallbackHeadingDeg != null) {
                        val roadDiff = PassedCameraTracker.angleDiffDeg(gps.bearingDeg, fallbackHeadingDeg)
                        if (roadDiff >= TURN_OFF_ROAD_ANGLE_DEG) {
                            continue
                        }
                    }
                }

                val minDist = listOfNotNull(dShow, dHide, dGuide).minOrNull() ?: seg.fallbackDistanceM
                if (minDist > maxRangeM) continue

                val rankDist = dEnd ?: minDist
                if (rankDist < bestScore) {
                    bestScore = rankDist
                    bestLanes = seg.lanes
                }
            }
            return bestLanes
        }
    }
}
