package com.zouhu.speedlimit.data.map.baidu

import com.zouhu.speedlimit.domain.engine.CruiseLaneSegment
import com.zouhu.speedlimit.domain.engine.CruiseLaneTracker
import com.zouhu.speedlimit.domain.engine.PassedCameraTracker
import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.Lane
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.RoadData
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object BaiduMappers {
    internal data class MappedCruiseRoad(
        val roadData: RoadData,
        val laneSegments: List<CruiseLaneSegment>,
        val chosenRouteIndex: Int = 0,
    )

    fun toRoadData(
        resp: BaiduResponse,
        gps: GpsSample,
        now: Long,
        navRouteGcj02: List<Pair<Double, Double>> = emptyList(),
        navSpeedLimitKmh: Int? = null,
        fallbackHeadingDeg: Double? = null,
    ): RoadData = toRoadDataWithLanes(
        resp = resp,
        gps = gps,
        now = now,
        navRouteGcj02 = navRouteGcj02,
        navSpeedLimitKmh = navSpeedLimitKmh,
        fallbackHeadingDeg = fallbackHeadingDeg,
    ).roadData

    internal fun toRoadDataWithLanes(
        resp: BaiduResponse,
        gps: GpsSample,
        now: Long,
        navRouteGcj02: List<Pair<Double, Double>> = emptyList(),
        navSpeedLimitKmh: Int? = null,
        fallbackHeadingDeg: Double? = null,
    ): MappedCruiseRoad {
        if (resp.status != 0) {
            return MappedCruiseRoad(RoadData(timestampMs = now, isValid = false), emptyList())
        }
        val routes = resp.result?.routes.orEmpty()
        val route = selectRoute(
            routes = routes,
            navRouteGcj02 = navRouteGcj02,
            gps = gps,
            navSpeedLimitKmh = navSpeedLimitKmh,
            fallbackHeadingDeg = fallbackHeadingDeg,
        ) ?: return MappedCruiseRoad(RoadData(timestampMs = now, isValid = false), emptyList())
        val chosenIndex = routes.indexOf(route).coerceAtLeast(0)
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val parsedCameras = route.camera_list.mapNotNull { c ->
            val (lng, lat) = parsePosOrNull(c.position) ?: return@mapNotNull null
            CameraInfo(
                type = CameraType.fromBaiduCode(c.type),
                speedLimit = c.speed_limit,
                priority = c.priority,
                latitude = lat,
                longitude = lng,
                linkId = c.linkid.toString(),
                offsetM = c.offset.toDouble(),
                distanceM = haversine(gLat, gLng, lat, lng),
                rawType = c.type,
            )
        }
        val cameras = if (navRouteGcj02.size >= 2) {
            parsedCameras.filter { cam ->
                val corridor = if (cam.rawType == INTERVAL_START_TYPE || cam.rawType == INTERVAL_END_TYPE) {
                    NAV_INTERVAL_CORRIDOR_M
                } else {
                    NAV_CAMERA_CORRIDOR_M
                }
                distanceToPolylineM(cam.latitude, cam.longitude, navRouteGcj02) <= corridor
            }
        } else {
            parsedCameras
        }
        val speedCams = cameras.filter { cam ->
            cam.type.isSpeedEnforcement &&
                !PassedCameraTracker.isBehindMovingVehicle(
                    cam = cam,
                    carLatGcj02 = gLat,
                    carLngGcj02 = gLng,
                    speedMps = gps.speedMps,
                    hasSpeed = gps.hasSpeed,
                    bearingDeg = gps.bearingDeg,
                    hasBearing = gps.hasBearing,
                )
        }
        // One selected camera supplies type, distance and its own limit. Do not pick a
        // second, farther camera just because it happens to carry a speed_limit.
        val nearest = speedCams.minByOrNull { it.distanceM }
        // An interval section has its own enforcement limit. Derive it only from the
        // interval start/end cameras, never from the road or an unrelated speed camera.
        val intervalLimit = cameras
            .filter { (it.rawType == INTERVAL_START_TYPE || it.rawType == INTERVAL_END_TYPE) &&
                (it.speedLimit ?: 0) > 0 }
            .minByOrNull { it.distanceM }
            ?.speedLimit
            ?.takeIf { it > 0 }
        val laneSegments = extractCruiseLaneSegments(route)
        val lanes = CruiseLaneTracker.selectActiveLanes(laneSegments, gLat, gLng, gps)
        val road = RoadData(
            roadId = route.route_id,
            dataVersion = route.data_version,
            // This response has no current-link speed limit field. A camera's
            // speed_limit must not be promoted to the road limit.
            speedLimit = null,
            cameraSpeedLimit = nearest?.speedLimit?.takeIf { it > 0 },
            intervalSpeedLimit = intervalLimit,
            cameras = cameras,
            lanes = lanes,
            cameraAhead = nearest != null,
            cameraType = nearest?.type ?: CameraType.OTHER,
            distanceToCameraM = nearest?.distanceM ?: 0.0,
            timestampMs = now,
            isValid = true,
        )
        return MappedCruiseRoad(road, laneSegments, chosenIndex)
    }

    internal fun selectRoute(
        routes: List<BaiduRoute>,
        navRouteGcj02: List<Pair<Double, Double>>,
        gps: GpsSample? = null,
        navSpeedLimitKmh: Int? = null,
        fallbackHeadingDeg: Double? = null,
    ): BaiduRoute? {
        if (routes.isEmpty()) return null
        if (routes.size == 1) return routes.first()
        if (navRouteGcj02.size < 2) {
            return selectCruiseRouteByHeading(routes, gps, fallbackHeadingDeg)
        }

        var bestRoute: BaiduRoute? = null
        var bestRatio = -1.0
        var bestMeanDist = Double.POSITIVE_INFINITY
        var bestConflict = true

        for (candidate in routes) {
            val samples = sampleCandidatePoints(candidate)
            if (samples.isEmpty()) continue
            var inCorridor = 0
            var distSum = 0.0
            for ((lat, lng) in samples) {
                val d = distanceToPolylineM(lat, lng, navRouteGcj02)
                if (d <= NAV_ROUTE_CORRIDOR_M) inCorridor++
                distSum += d
            }
            val ratio = inCorridor.toDouble() / samples.size
            val meanDist = distSum / samples.size
            val conflict = hasElevatedLimitConflict(candidate, navSpeedLimitKmh)
            val isBetter = when {
                bestRoute == null -> true
                ratio > bestRatio + ROUTE_RATIO_EPSILON -> true
                kotlin.math.abs(ratio - bestRatio) <= ROUTE_RATIO_EPSILON -> {
                    // When two candidates overlap tightly in 2D (vertically stacked elevated vs
                    // ground road), prefer the one whose speed cameras do not contradict the
                    // navigation engine's known road speed limit before breaking ties by meanDist.
                    val bothTightlyStacked =
                        meanDist <= NAV_STACKED_MAX_MEAN_DIST_M &&
                        bestMeanDist <= NAV_STACKED_MAX_MEAN_DIST_M
                    when {
                        bothTightlyStacked && !conflict && bestConflict -> true
                        bothTightlyStacked && conflict && !bestConflict -> false
                        else -> meanDist < bestMeanDist
                    }
                }
                else -> false
            }
            if (isBetter) {
                bestRatio = ratio
                bestMeanDist = meanDist
                bestConflict = conflict
                bestRoute = candidate
            }
        }
        return bestRoute ?: routes.first()
    }

    /**
     * Conservative elevated-vs-ground conflict signal: returns true only when the navigation
     * engine reports a known road limit (e.g. 50/60 km/h on a ground road) while every posted
     * speed camera on this candidate route exceeds it by >= 20 km/h (e.g. 80/100 km/h elevated).
     * Never penalizes lower-limit cameras (ramps, curves, school zones).
     */
    private fun hasElevatedLimitConflict(route: BaiduRoute, navSpeedLimitKmh: Int?): Boolean {
        val navLimit = navSpeedLimitKmh?.takeIf { it > 0 } ?: return false
        val camLimits = route.camera_list.mapNotNull { cam ->
            if (!CameraType.fromBaiduCode(cam.type).isSpeedEnforcement) return@mapNotNull null
            cam.speed_limit?.takeIf { it > 0 }
        }
        if (camLimits.isEmpty()) return false
        val hasCompatible = camLimits.any { it <= navLimit + ELEVATED_LIMIT_COMPATIBLE_MARGIN_KMH }
        if (hasCompatible) return false
        return camLimits.any { it >= navLimit + ELEVATED_LIMIT_CONFLICT_DELTA_KMH }
    }

    private fun sampleCandidatePoints(route: BaiduRoute): List<Pair<Double, Double>> {
        val rawPath = ArrayList<Pair<Double, Double>>()
        for (step in route.steps) {
            if (step.path.isNotBlank()) {
                parsePathPointsInto(step.path, rawPath)
            }
        }
        val source = if (rawPath.isNotEmpty()) {
            rawPath
        } else {
            route.camera_list.mapNotNull { c ->
                val (lng, lat) = parsePosOrNull(c.position) ?: return@mapNotNull null
                lat to lng
            }
        }
        if (source.size <= ROUTE_SAMPLE_LIMIT) return source
        val sampled = ArrayList<Pair<Double, Double>>(ROUTE_SAMPLE_LIMIT)
        val lastIdx = source.size - 1
        for (i in 0 until ROUTE_SAMPLE_LIMIT) {
            val idx = (i.toLong() * lastIdx / (ROUTE_SAMPLE_LIMIT - 1)).toInt()
            sampled.add(source[idx])
        }
        return sampled
    }

    private fun parsePathPointsInto(path: String, out: MutableList<Pair<Double, Double>>) {
        var start = 0
        val len = path.length
        while (start < len) {
            var end = path.indexOf(';', start)
            if (end < 0) end = len
            if (end > start) {
                val comma = path.indexOf(',', start)
                if (comma in (start + 1) until end) {
                    val lng = path.substring(start, comma).trim().toDoubleOrNull()
                    val lat = path.substring(comma + 1, end).trim().toDoubleOrNull()
                    if (lng != null && lat != null && !(lat == 0.0 && lng == 0.0)) {
                        out.add(lat to lng)
                    }
                }
            }
            start = end + 1
        }
    }

    /** Minimum flat-earth perpendicular distance in meters from `(lat, lng)` to a GCJ-02 polyline. */
    internal fun distanceToPolylineM(
        lat: Double,
        lng: Double,
        polyline: List<Pair<Double, Double>>,
    ): Double {
        if (polyline.isEmpty()) return Double.POSITIVE_INFINITY
        if (polyline.size == 1) {
            val (pLat, pLng) = polyline[0]
            return haversine(lat, lng, pLat, pLng)
        }
        val mPerDegLat = 111_320.0
        val mPerDegLng = 111_320.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.01)
        var minDistSq = Double.POSITIVE_INFINITY
        var bestMarginDeg = Double.POSITIVE_INFINITY

        for (i in 0 until polyline.size - 1) {
            val (latA, lngA) = polyline[i]
            val (latB, lngB) = polyline[i + 1]
            if (bestMarginDeg.isFinite()) {
                val minLat = min(latA, latB) - bestMarginDeg
                val maxLat = max(latA, latB) + bestMarginDeg
                if (lat < minLat || lat > maxLat) continue
                val minLng = min(lngA, lngB) - bestMarginDeg * 2.0
                val maxLng = max(lngA, lngB) + bestMarginDeg * 2.0
                if (lng < minLng || lng > maxLng) continue
            }
            val ax = (lngA - lng) * mPerDegLng
            val ay = (latA - lat) * mPerDegLat
            val bx = (lngB - lng) * mPerDegLng
            val by = (latB - lat) * mPerDegLat
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq > 1e-9) (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0) else 0.0
            val px = ax + t * dx
            val py = ay + t * dy
            val distSq = px * px + py * py
            if (distSq < minDistSq) {
                minDistSq = distSq
                bestMarginDeg = sqrt(distSq) / mPerDegLat + 1e-4
                if (distSq <= 1.0) return sqrt(distSq)
            }
        }
        return if (minDistSq.isFinite()) sqrt(minDistSq) else Double.POSITIVE_INFINITY
    }

    private fun selectCruiseRouteByHeading(
        routes: List<BaiduRoute>,
        gps: GpsSample?,
        fallbackHeadingDeg: Double? = null,
    ): BaiduRoute {
        if (gps == null || !gps.hasPosition) return routes.first()
        val effectiveBearingDeg = when {
            gps.hasSpeed && gps.speedMps >= CRUISE_ROUTE_MIN_SPEED_MPS && gps.hasBearing -> gps.bearingDeg
            fallbackHeadingDeg != null && fallbackHeadingDeg.isFinite() -> fallbackHeadingDeg
            else -> return routes.first()
        }
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val primary = routes.first()
        val primaryDiff = initialRouteHeadingDiffDeg(primary, gLat, gLng, effectiveBearingDeg)
            ?: return primary

        // Case 1: Baidu's primary route diverges strongly from the car's actual heading
        // (e.g. predicted a turn while the car continues straight). Prefer a clearly
        // heading-aligned candidate route.
        if (primaryDiff > CRUISE_ROUTE_MISALIGNED_DEG) {
            var bestAligned: BaiduRoute? = null
            var bestDiff = Double.POSITIVE_INFINITY
            for (i in 1 until routes.size) {
                val cand = routes[i]
                val diff = initialRouteHeadingDiffDeg(cand, gLat, gLng, effectiveBearingDeg) ?: continue
                if (diff <= CRUISE_ROUTE_STRONG_ALIGN_DEG &&
                    diff + CRUISE_ROUTE_SWITCH_MARGIN_DEG <= primaryDiff &&
                    diff < bestDiff
                ) {
                    bestDiff = diff
                    bestAligned = cand
                }
            }
            if (bestAligned != null) return bestAligned
        }

        // Case 2: primary route is heading-aligned but carries no upcoming heading-aligned lane
        // info (short prediction). Only prefer another candidate that is ALSO heading-aligned
        // along the same forward corridor and provides aligned upcoming lanes.
        if (primaryDiff <= CRUISE_ROUTE_ALIGNED_DEG) {
            val primaryHasLanes = CruiseLaneTracker.selectActiveLanes(
                extractCruiseLaneSegments(primary),
                gLat,
                gLng,
                gps,
            ).isNotEmpty()
            if (!primaryHasLanes) {
                var bestWithLanes: BaiduRoute? = null
                var bestDiff = Double.POSITIVE_INFINITY
                for (i in 1 until routes.size) {
                    val cand = routes[i]
                    val diff = initialRouteHeadingDiffDeg(cand, gLat, gLng, effectiveBearingDeg) ?: continue
                    if (diff > CRUISE_ROUTE_ALIGNED_DEG) continue
                    val hasLanes = CruiseLaneTracker.selectActiveLanes(
                        extractCruiseLaneSegments(cand),
                        gLat,
                        gLng,
                        gps,
                    ).isNotEmpty()
                    if (hasLanes && diff < bestDiff) {
                        bestDiff = diff
                        bestWithLanes = cand
                    }
                }
                if (bestWithLanes != null) return bestWithLanes
            }
        }
        return primary
    }

    /**
     * Compute the angle difference (0..180 deg) between the vehicle heading and the candidate
     * route's forward polyline direction over the next ~80..200 m from the car's nearest point.
     */
    private fun initialRouteHeadingDiffDeg(
        route: BaiduRoute,
        carLatGcj02: Double,
        carLngGcj02: Double,
        carBearingDeg: Double,
    ): Double? {
        val points = ArrayList<Pair<Double, Double>>()
        for (step in route.steps) {
            if (step.path.isNotBlank()) {
                parsePathPointsInto(step.path, points)
            }
        }
        if (points.size < 2) return null

        var startIdx = 0
        var minStartDist = Double.POSITIVE_INFINITY
        for (i in points.indices) {
            val (pLat, pLng) = points[i]
            val d = haversine(carLatGcj02, carLngGcj02, pLat, pLng)
            if (d < minStartDist) {
                minStartDist = d
                startIdx = i
            }
        }
        if (minStartDist > CRUISE_ROUTE_START_MAX_OFFSET_M) return null

        val (originLat, originLng) = points[startIdx]
        var probeLat: Double? = null
        var probeLng: Double? = null
        var traveled = 0.0
        for (i in (startIdx + 1) until points.size) {
            val (prevLat, prevLng) = points[i - 1]
            val (curLat, curLng) = points[i]
            traveled += haversine(prevLat, prevLng, curLat, curLng)
            if (traveled >= CRUISE_ROUTE_PROBE_MIN_M) {
                probeLat = curLat
                probeLng = curLng
                if (traveled >= CRUISE_ROUTE_PROBE_TARGET_M) break
            }
        }
        if (probeLat == null || probeLng == null) return null
        val routeBearing = PassedCameraTracker.bearingDeg(originLat, originLng, probeLat, probeLng)
        return PassedCameraTracker.angleDiffDeg(carBearingDeg, routeBearing)
    }

    internal fun extractCruiseLaneSegments(route: BaiduRoute): List<CruiseLaneSegment> {
        val segments = ArrayList<CruiseLaneSegment>()
        fun addSegment(info: BaiduLaneInfo, extraPos: String?, fallbackDistM: Double) {
            if (info.lanes.isEmpty()) return
            val mappedLanes = mapBaiduLanes(info.lanes)
            if (mappedLanes.isEmpty()) return
            val showPos = parsePosOrNull(info.position)
            val hidePos = parsePosOrNull(info.hide_position)
            val guidePos = extraPos?.let { parsePosOrNull(it) }
            val endPos = hidePos ?: guidePos
            val approachBearing = if (showPos != null && endPos != null) {
                val span = haversine(showPos.second, showPos.first, endPos.second, endPos.first)
                if (span >= LANE_APPROACH_MIN_SPAN_M) {
                    PassedCameraTracker.bearingDeg(
                        showPos.second,
                        showPos.first,
                        endPos.second,
                        endPos.first,
                    )
                } else {
                    null
                }
            } else {
                null
            }
            segments.add(
                CruiseLaneSegment(
                    lanes = mappedLanes,
                    showLatGcj02 = showPos?.second,
                    showLngGcj02 = showPos?.first,
                    hideLatGcj02 = hidePos?.second,
                    hideLngGcj02 = hidePos?.first,
                    guideLatGcj02 = guidePos?.second,
                    guideLngGcj02 = guidePos?.first,
                    fallbackDistanceM = fallbackDistM,
                    approachBearingDeg = approachBearing,
                ),
            )
        }
        route.lane_info.forEach { info -> addSegment(info, null, 0.0) }
        route.steps.forEach { step ->
            step.guidance?.visual_instructions.orEmpty().forEach { vi ->
                val fallback = if (vi.distance_to_origin > 0) {
                    vi.distance_to_origin.toDouble()
                } else {
                    Double.POSITIVE_INFINITY
                }
                vi.lane_info.forEach { info -> addSegment(info, vi.position, fallback) }
            }
        }
        return segments
    }

    private fun mapBaiduLanes(rawLanes: List<BaiduLane>): List<Lane> {
        // 百度车道按右→左下发，反转成左→右显示。
        return rawLanes.reversed().mapNotNull { lane ->
            val fromHighlight = lane.direction_highlight
                .map { LaneDirection.fromBaiduCode(it.direction) }
                .filter { it != LaneDirection.EMPTY }
            val mapped = (if (fromHighlight.isNotEmpty()) {
                fromHighlight
            } else {
                lane.direction
                    .map { LaneDirection.fromBaiduCode(it) }
                    .filter { it != LaneDirection.EMPTY }
            })
                .distinct()
                .sortedBy { laneOrder(it) }
            if (mapped.isEmpty()) null else Lane(directions = mapped.toCollection(LinkedHashSet()))
        }
    }

    private fun laneOrder(d: LaneDirection): Int = when (d) {
        LaneDirection.UTURN -> 0
        LaneDirection.LEFT -> 1
        LaneDirection.SLIGHT_LEFT -> 2
        LaneDirection.STRAIGHT -> 3
        LaneDirection.SLIGHT_RIGHT -> 4
        LaneDirection.RIGHT -> 5
        else -> 6
    }

    private fun parsePosOrNull(s: String): Pair<Double, Double>? {
        if (s.isBlank()) return null
        val p = s.split(",")
        if (p.size != 2) return null
        val lng = p[0].trim().toDoubleOrNull() ?: return null
        val lat = p[1].trim().toDoubleOrNull() ?: return null
        if (lat == 0.0 && lng == 0.0) return null
        return lng to lat
    }

    fun haversine(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

private const val INTERVAL_START_TYPE = 5
private const val INTERVAL_END_TYPE = 9
private const val LANE_APPROACH_MIN_SPAN_M = 15.0
private const val NAV_ROUTE_CORRIDOR_M = 45.0
private const val NAV_CAMERA_CORRIDOR_M = 45.0
private const val NAV_INTERVAL_CORRIDOR_M = 60.0
private const val ROUTE_SAMPLE_LIMIT = 24
private const val ROUTE_RATIO_EPSILON = 1e-3
private const val NAV_STACKED_MAX_MEAN_DIST_M = 25.0
private const val ELEVATED_LIMIT_CONFLICT_DELTA_KMH = 20
private const val ELEVATED_LIMIT_COMPATIBLE_MARGIN_KMH = 10
private const val CRUISE_ROUTE_MIN_SPEED_MPS = 1.5
private const val CRUISE_ROUTE_MISALIGNED_DEG = 45.0
private const val CRUISE_ROUTE_STRONG_ALIGN_DEG = 30.0
private const val CRUISE_ROUTE_ALIGNED_DEG = 35.0
private const val CRUISE_ROUTE_SWITCH_MARGIN_DEG = 25.0
private const val CRUISE_ROUTE_START_MAX_OFFSET_M = 120.0
private const val CRUISE_ROUTE_PROBE_MIN_M = 25.0
private const val CRUISE_ROUTE_PROBE_TARGET_M = 120.0