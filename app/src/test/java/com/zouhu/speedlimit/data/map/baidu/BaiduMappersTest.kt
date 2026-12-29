package com.zouhu.speedlimit.data.map.baidu

import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.LocationSource
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaiduMappersTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `http camera speed limit never becomes the road limit`() {
        val now = 1_700_000_000_000L
        val response = BaiduResponse(
            status = 0,
            result = BaiduResult(
                routes = listOf(
                    BaiduRoute(
                        route_id = "route-1",
                        camera_list = listOf(
                            BaiduCamera(
                                type = 1,
                                position = "121.0044,30.9979",
                                linkid = 10L,
                                offset = 100,
                                speed_limit = 60,
                            ),
                            BaiduCamera(
                                type = 5,
                                position = "121.0005,31.0005",
                                linkid = 11L,
                                offset = 200,
                                speed_limit = 80,
                            ),
                        ),
                    ),
                ),
            ),
        )
        val gps = GpsSample(
            latitude = 31.0000,
            longitude = 121.0000,
            speedMps = 12.0,
            bearingDeg = 90.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(response, gps, now)

        assertEquals(null, road.speedLimit)
        assertEquals(60, road.cameraSpeedLimit)
        assertEquals(80, road.intervalSpeedLimit)
        assertEquals(CameraType.SPEED, road.cameraType)
    }

    @Test
    fun `parses nested api_cruise visual_instructions lane_info and reverses right-to-left`() {
        // Real Baidu api_cruise/v1/detection structure captured on device 2026-12-03.
        val raw = """
            {
              "status": 0,
              "message": "成功",
              "result": {
                "total": 1,
                "routes": [{
                  "route_id": "r-real",
                  "distance": 2415,
                  "steps": [{
                    "distance": 300,
                    "guidance": {
                      "visual_instructions": [{
                        "distance_to_origin": 180,
                        "linkid": 1699885295,
                        "position": "118.930230,32.126840",
                        "lane_info": [{
                          "distance_to_gdpt": 150,
                          "linkid": 1699885295,
                          "position": "118.930956,32.125646",
                          "hide_distance_to_gdpt": 0,
                          "hide_linkid": 1699885295,
                          "hide_position": "118.930230,32.126840",
                          "lanes": [
                            {"direction_highlight": [{"direction": 1, "highlight": true}, {"direction": 2, "highlight": false}]},
                            {"direction_highlight": [{"direction": 1, "highlight": true}]},
                            {"direction_highlight": [{"direction": 4, "highlight": false}]}
                          ]
                        }]
                      }]
                    }
                  }]
                }]
              }
            }
        """.trimIndent()
        val resp = json.decodeFromString(BaiduResponse.serializer(), raw)
        // WGS84 position corresponding to ~GCJ02 (32.1260, 118.9308), within 100m of lane_info.
        val gps = GpsSample(
            latitude = 32.1282,
            longitude = 118.9258,
            speedMps = 8.0,
            accuracyM = 5f,
            timestampMs = 1_700_000_000_000L,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(resp, gps, 1_700_000_000_000L)

        // Baidu right->left [{1,2}, {1}, {4}] becomes left->right [LEFT, STRAIGHT, STRAIGHT+RIGHT].
        assertEquals(3, road.lanes.size)
        assertEquals(listOf(LaneDirection.LEFT), road.lanes[0].directions.toList())
        assertEquals(listOf(LaneDirection.STRAIGHT), road.lanes[1].directions.toList())
        assertEquals(
            listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT),
            road.lanes[2].directions.toList(),
        )
    }

    @Test
    fun `keeps faraway lane_info beyond 500m on chosen route and never leaks alternative routes`() {
        val raw = """
            {
              "status": 0,
              "result": {
                "total": 2,
                "routes": [
                  {
                    "route_id": "r0-far",
                    "steps": [{
                      "guidance": {
                        "visual_instructions": [{
                          "distance_to_origin": 2164,
                          "lane_info": [{
                            "position": "118.960000,32.150000",
                            "hide_position": "118.961000,32.151000",
                            "lanes": [{"direction_highlight": [{"direction": 4, "highlight": false}]}]
                          }]
                        }]
                      }
                    }]
                  },
                  {
                    "route_id": "r1-alt-near",
                    "steps": [{
                      "guidance": {
                        "visual_instructions": [{
                          "distance_to_origin": 50,
                          "lane_info": [{
                            "position": "118.930956,32.125646",
                            "lanes": [{"direction_highlight": [{"direction": 1, "highlight": true}]}]
                          }]
                        }]
                      }
                    }]
                  }
                ]
              }
            }
        """.trimIndent()
        val resp = json.decodeFromString(BaiduResponse.serializer(), raw)
        val gps = GpsSample(
            latitude = 32.1282,
            longitude = 118.9258,
            speedMps = 8.0,
            accuracyM = 5f,
            timestampMs = 1_700_000_000_000L,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(resp, gps, 1_700_000_000_000L)

        // Far upcoming lane on chosen route r0-far is shown continuously; r1-alt-near (STRAIGHT) never leaks.
        assertEquals(1, road.lanes.size)
        assertEquals(setOf(LaneDirection.LEFT), road.lanes[0].directions)
    }

    @Test
    fun `drops cameras with blank or zero coordinates`() {
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(
                routes = listOf(
                    BaiduRoute(
                        route_id = "r-bad-cam",
                        camera_list = listOf(
                            BaiduCamera(type = 1, position = "", speed_limit = 60),
                            BaiduCamera(type = 1, position = "0,0", speed_limit = 80),
                        ),
                    ),
                ),
            ),
        )
        val gps = GpsSample(
            latitude = 32.1282,
            longitude = 118.9258,
            speedMps = 8.0,
            accuracyM = 5f,
            timestampMs = 1_700_000_000_000L,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(resp, gps, 1_700_000_000_000L)

        assertTrue(road.cameras.isEmpty())
        assertEquals(false, road.cameraAhead)
    }

    @Test
    fun `baidu camera code 53 maps to non-speed OTHER per carnavi 9_0_2 bytecode`() {
        val mapped = CameraType.fromBaiduCode(53)
        assertEquals(CameraType.OTHER, mapped)
        assertEquals(false, mapped.isSpeedEnforcement)
    }

    @Test
    fun `bd09ToGcj02 round-trips within one meter`() {
        val gLat = 31.384512
        val gLng = 120.953123
        val (bdLat, bdLng) = CoordUtil.gcj02ToBd09(gLat, gLng)
        val (backLat, backLng) = CoordUtil.bd09ToGcj02(bdLat, bdLng)
        val errM = BaiduMappers.haversine(gLat, gLng, backLat, backLng)
        assertTrue("round-trip error was ${errM}m", errM < 1.0)
    }

    @Test
    fun `navigation route selects matching candidate route and filters off-corridor cameras`() {
        val now = 1_700_000_000_000L
        val gps = GpsSample(
            latitude = 31.0000,
            longitude = 121.0000,
            speedMps = 20.0,
            bearingDeg = 90.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val dLng100m = 100.0 / (111_320.0 * kotlin.math.cos(Math.toRadians(gLat)))
        val dLat100m = 100.0 / 111_320.0

        // Active nav route goes due east along gLat for 1 km.
        val navRoute = listOf(
            gLat to gLng,
            gLat to (gLng + dLng100m * 10.0),
        )

        // Route 0 branches north (wrong branch, 60 km/h camera).
        val wrongBranch = BaiduRoute(
            route_id = "r-branch-north",
            steps = listOf(
                BaiduStep(path = "$gLng,$gLat;$gLng,${gLat + dLat100m * 2};$gLng,${gLat + dLat100m * 4}"),
            ),
            camera_list = listOf(
                BaiduCamera(
                    type = 1,
                    position = "$gLng,${gLat + dLat100m * 2}",
                    linkid = 1L,
                    offset = 200,
                    speed_limit = 60,
                ),
            ),
        )
        // Route 1 follows the eastbound nav route with an on-route 80 km/h camera AND an off-corridor 50 km/h camera 120 m south.
        val matchedRoute = BaiduRoute(
            route_id = "r-main-east",
            steps = listOf(
                BaiduStep(path = "$gLng,$gLat;${gLng + dLng100m * 2},$gLat;${gLng + dLng100m * 6},$gLat"),
            ),
            camera_list = listOf(
                BaiduCamera(
                    type = 1,
                    position = "${gLng + dLng100m * 1.5},${gLat - dLat100m * 1.2}",
                    linkid = 2L,
                    offset = 150,
                    speed_limit = 50,
                ),
                BaiduCamera(
                    type = 1,
                    position = "${gLng + dLng100m * 4.0},$gLat",
                    linkid = 3L,
                    offset = 400,
                    speed_limit = 80,
                ),
            ),
        )
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(total = 2, routes = listOf(wrongBranch, matchedRoute)),
        )

        val road = BaiduMappers.toRoadData(resp, gps, now, navRouteGcj02 = navRoute)

        assertEquals("r-main-east", road.roadId)
        assertEquals(1, road.cameras.size)
        assertEquals(80, road.cameraSpeedLimit)
        assertTrue(road.cameraAhead)
    }

    @Test
    fun `toRoadData ignores point camera clearly behind moving vehicle and picks ahead camera`() {
        val now = 1_700_000_000_000L
        val gps = GpsSample(
            latitude = 31.0000,
            longitude = 121.0000,
            speedMps = 22.0,
            bearingDeg = 90.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val dLng1m = 1.0 / (111_320.0 * kotlin.math.cos(Math.toRadians(gLat)))

        // Closer camera is 245 m WEST (behind), farther camera is 720 m EAST (ahead).
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(
                routes = listOf(
                    BaiduRoute(
                        route_id = "r-forward",
                        camera_list = listOf(
                            BaiduCamera(
                                type = 1,
                                position = "${gLng - dLng1m * 245.0},$gLat",
                                linkid = 10L,
                                offset = 100,
                                speed_limit = 60,
                            ),
                            BaiduCamera(
                                type = 1,
                                position = "${gLng + dLng1m * 720.0},$gLat",
                                linkid = 11L,
                                offset = 200,
                                speed_limit = 80,
                            ),
                        ),
                    ),
                ),
            ),
        )

        val road = BaiduMappers.toRoadData(resp, gps, now)

        assertTrue(road.cameraAhead)
        assertEquals(80, road.cameraSpeedLimit)
        assertTrue("expected ~720m ahead camera, got ${road.distanceToCameraM}", road.distanceToCameraM > 600.0)
        assertFalse(road.distanceToCameraM < 300.0)
    }

    @Test
    fun `cruise route selection prefers heading-aligned branch over turned primary route`() {
        val now = 1_700_000_000_000L
        val gps = GpsSample(
            latitude = 31.2685,
            longitude = 120.8600,
            speedMps = 8.0,
            bearingDeg = 90.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val dLng100m = 100.0 / (111_320.0 * kotlin.math.cos(Math.toRadians(gLat)))
        val dLat100m = 100.0 / 111_320.0

        // Primary route turns sharply north (off eastbound heading), secondary continues east with lanes.
        val turnedPrimary = BaiduRoute(
            route_id = "r0-north",
            steps = listOf(
                BaiduStep(path = "$gLng,$gLat;$gLng,${gLat + dLat100m * 1.5}"),
            ),
        )
        val straightSecondary = BaiduRoute(
            route_id = "r1-east",
            steps = listOf(
                BaiduStep(
                    path = "$gLng,$gLat;${gLng + dLng100m * 2.0},$gLat",
                    guidance = BaiduGuidance(
                        visual_instructions = listOf(
                            BaiduVisualInstruction(
                                distance_to_origin = 200,
                                position = "${gLng + dLng100m * 2.0},$gLat",
                                lane_info = listOf(
                                    BaiduLaneInfo(
                                        position = "${gLng + dLng100m * 0.5},$gLat",
                                        hide_position = "${gLng + dLng100m * 2.0},$gLat",
                                        lanes = listOf(
                                            BaiduLane(direction_highlight = listOf(BaiduLaneDirectionHighlight(1, true))),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(total = 2, routes = listOf(turnedPrimary, straightSecondary)),
        )

        val road = BaiduMappers.toRoadData(resp, gps, now)
        assertEquals("r1-east", road.roadId)
        assertEquals(1, road.lanes.size)
        assertEquals(listOf(LaneDirection.STRAIGHT), road.lanes[0].directions.toList())
    }

    @Test
    fun `cruise route selection never borrows cross-street lanes from turned alternative branch`() {
        val now = 1_700_000_000_000L
        val gps = GpsSample(
            latitude = 31.2685,
            longitude = 120.8600,
            speedMps = 6.0,
            bearingDeg = 85.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val dLng100m = 100.0 / (111_320.0 * kotlin.math.cos(Math.toRadians(gLat)))
        val dLat100m = 100.0 / 111_320.0

        // Matches real 14:53:31 log: primary goes straight east with 0 lanes, alt turns north with northbound lanes.
        val straightEmpty = BaiduRoute(
            route_id = "r0-straight-empty",
            steps = listOf(BaiduStep(path = "$gLng,$gLat;${gLng + dLng100m * 3.0},$gLat")),
        )
        val turnedNorthWithLanes = BaiduRoute(
            route_id = "r1-turn-north",
            steps = listOf(
                BaiduStep(path = "$gLng,$gLat;${gLng + dLng100m * 0.5},$gLat"),
                BaiduStep(
                    path = "${gLng + dLng100m * 0.5},$gLat;${gLng + dLng100m * 0.5},${gLat + dLat100m * 3.0}",
                    guidance = BaiduGuidance(
                        visual_instructions = listOf(
                            BaiduVisualInstruction(
                                distance_to_origin = 250,
                                position = "${gLng + dLng100m * 0.5},${gLat + dLat100m * 2.0}",
                                lane_info = listOf(
                                    BaiduLaneInfo(
                                        position = "${gLng + dLng100m * 0.5},${gLat + dLat100m * 0.5}",
                                        hide_position = "${gLng + dLng100m * 0.5},${gLat + dLat100m * 2.0}",
                                        lanes = listOf(
                                            BaiduLane(direction_highlight = listOf(BaiduLaneDirectionHighlight(4, false))),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(total = 2, routes = listOf(straightEmpty, turnedNorthWithLanes)),
        )

        val road = BaiduMappers.toRoadData(resp, gps, now)
        assertEquals("r0-straight-empty", road.roadId)
        assertTrue(road.lanes.isEmpty())
    }

    @Test
    fun `nav route selection prefers ground candidate over stacked elevated candidate when nav limit conflicts`() {
        val now = 1_700_000_000_000L
        val gps = GpsSample(
            latitude = 31.3000,
            longitude = 120.9500,
            speedMps = 12.0,
            bearingDeg = 90.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val dLng100m = 100.0 / (111_320.0 * kotlin.math.cos(Math.toRadians(gLat)))
        val dLat1m = 1.0 / 111_320.0

        val navRoute = listOf(gLat to gLng, gLat to (gLng + dLng100m * 5.0))
        // Stacked vertically: elevated candidate is 3 m off 2D polyline with 80 km/h camera;
        // ground candidate is 9 m off 2D polyline with 50 km/h camera.
        val elevatedCandidate = BaiduRoute(
            route_id = "r0-elevated",
            steps = listOf(
                BaiduStep(path = "$gLng,${gLat + dLat1m * 3.0};${gLng + dLng100m * 5.0},${gLat + dLat1m * 3.0}"),
            ),
            camera_list = listOf(
                BaiduCamera(
                    type = 1,
                    speed_limit = 80,
                    position = "${gLng + dLng100m * 2.0},${gLat + dLat1m * 3.0}",
                    linkid = 101L,
                    offset = 10,
                ),
            ),
        )
        val groundCandidate = BaiduRoute(
            route_id = "r1-ground",
            steps = listOf(
                BaiduStep(path = "$gLng,${gLat + dLat1m * 9.0};${gLng + dLng100m * 5.0},${gLat + dLat1m * 9.0}"),
            ),
            camera_list = listOf(
                BaiduCamera(
                    type = 1,
                    speed_limit = 50,
                    position = "${gLng + dLng100m * 2.0},${gLat + dLat1m * 9.0}",
                    linkid = 202L,
                    offset = 10,
                ),
            ),
        )
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(total = 2, routes = listOf(elevatedCandidate, groundCandidate)),
        )

        // Driving on ground road (nav road limit = 50) -> avoid elevated 80 km/h candidate.
        val groundRoad = BaiduMappers.toRoadData(resp, gps, now, navRoute, navSpeedLimitKmh = 50)
        assertEquals("r1-ground", groundRoad.roadId)
        assertEquals(50, groundRoad.cameraSpeedLimit)

        // Driving on elevated road (nav road limit = 80) -> keep closer elevated candidate.
        val elevatedRoad = BaiduMappers.toRoadData(resp, gps, now, navRoute, navSpeedLimitKmh = 80)
        assertEquals("r0-elevated", elevatedRoad.roadId)
        assertEquals(80, elevatedRoad.cameraSpeedLimit)
    }

    @Test
    fun `nav route corridor ratio still dominates over speed limit compatibility on diverging branch`() {
        val now = 1_700_000_000_000L
        val gps = GpsSample(
            latitude = 31.3000,
            longitude = 120.9500,
            speedMps = 12.0,
            bearingDeg = 90.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val dLng100m = 100.0 / (111_320.0 * kotlin.math.cos(Math.toRadians(gLat)))
        val dLat100m = 100.0 / 111_320.0

        val navRoute = listOf(gLat to gLng, gLat to (gLng + dLng100m * 5.0))
        val onCorridor = BaiduRoute(
            route_id = "r0-on-route",
            steps = listOf(BaiduStep(path = "$gLng,$gLat;${gLng + dLng100m * 5.0},$gLat")),
            camera_list = listOf(
                BaiduCamera(type = 1, speed_limit = 80, position = "${gLng + dLng100m * 2.0},$gLat", linkid = 1L),
            ),
        )
        val offCorridor = BaiduRoute(
            route_id = "r1-off-route",
            steps = listOf(BaiduStep(path = "$gLng,$gLat;$gLng,${gLat + dLat100m * 5.0}")),
            camera_list = listOf(
                BaiduCamera(type = 1, speed_limit = 50, position = "$gLng,${gLat + dLat100m * 2.0}", linkid = 2L),
            ),
        )
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(total = 2, routes = listOf(offCorridor, onCorridor)),
        )

        val road = BaiduMappers.toRoadData(resp, gps, now, navRoute, navSpeedLimitKmh = 50)
        assertEquals("r0-on-route", road.roadId)
    }

    @Test
    fun `stationary cruise uses retained fallback heading to pick aligned route with lanes`() {
        val now = 1_700_000_000_000L
        // Stopped at red light: speed=0, hasBearing=false.
        val stationaryGps = GpsSample(
            latitude = 31.2685,
            longitude = 120.8600,
            speedMps = 0.0,
            bearingDeg = 0.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = false,
            source = LocationSource.GPS,
        )
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(stationaryGps.latitude, stationaryGps.longitude)
        val dLng100m = 100.0 / (111_320.0 * kotlin.math.cos(Math.toRadians(gLat)))
        val dLat100m = 100.0 / 111_320.0

        val turnedNorthPrimary = BaiduRoute(
            route_id = "r0-north",
            steps = listOf(BaiduStep(path = "$gLng,$gLat;$gLng,${gLat + dLat100m * 2.0}")),
        )
        val alignedEastSecondary = BaiduRoute(
            route_id = "r1-east",
            steps = listOf(
                BaiduStep(
                    path = "$gLng,$gLat;${gLng + dLng100m * 2.0},$gLat",
                    guidance = BaiduGuidance(
                        visual_instructions = listOf(
                            BaiduVisualInstruction(
                                distance_to_origin = 150,
                                position = "${gLng + dLng100m * 1.5},$gLat",
                                lane_info = listOf(
                                    BaiduLaneInfo(
                                        position = "${gLng + dLng100m * 0.2},$gLat",
                                        hide_position = "${gLng + dLng100m * 1.5},$gLat",
                                        lanes = listOf(
                                            BaiduLane(direction_highlight = listOf(BaiduLaneDirectionHighlight(1, true))),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(total = 2, routes = listOf(turnedNorthPrimary, alignedEastSecondary)),
        )

        // Without fallback heading, stationary GPS falls back to routes[0].
        assertEquals("r0-north", BaiduMappers.toRoadData(resp, stationaryGps, now).roadId)

        // With retained pre-stop eastbound heading (90 deg), keeps aligned eastbound route and lanes.
        val road = BaiduMappers.toRoadData(resp, stationaryGps, now, fallbackHeadingDeg = 90.0)
        assertEquals("r1-east", road.roadId)
        assertEquals(1, road.lanes.size)
    }
}
