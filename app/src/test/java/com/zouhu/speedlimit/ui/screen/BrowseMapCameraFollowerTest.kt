package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseMapCameraFollowerTest {

    // ~11.12 m per 0.0001 deg of latitude at 31°N.
    private val baseLat = 31.380000
    private val baseLng = 120.980000

    private fun offsetMeters(northM: Double, eastM: Double = 0.0): MarkerGeoPoint {
        val dLat = northM / 111_195.0
        val dLng = eastM / (111_195.0 * kotlin.math.cos(Math.toRadians(baseLat)))
        return MarkerGeoPoint(baseLat + dLat, baseLng + dLng)
    }

    private fun distM(a: MarkerGeoPoint, b: MarkerGeoPoint): Double =
        BaiduMappers.haversine(a.lat, a.lng, b.lat, b.lng)

    @Test
    fun `steady driving locks camera 1to1 to smoothed marker with zero drift or periodic snap`() {
        val marker = BrowseCarMarkerSmoother()
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)

        marker.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        camera.onExternalCameraReset(p0)

        // Simulate 4 seconds of city driving at 10 m/s (36 km/h — previously triggered a 20 m
        // freeze-then-lurch cycle every 2 seconds) sampled every 100 ms.
        for (sec in 1..4) {
            val fixMs = 1_000L + sec * 1_000L
            val fix = offsetMeters(sec * 10.0)
            val initPos = marker.onNewTarget(fix, nowMs = fixMs, reducedMotion = false)
            assertFalse(marker.lastTargetHardSnapped)
            val camInit = camera.step(
                markerPos = initPos,
                nowMs = fixMs,
                follow = true,
                moving = true,
                accuracyM = 8f,
                reducedMotion = false,
                markerHardSnapped = marker.lastTargetHardSnapped,
                actualMapCenter = { camera.currentCameraCenter },
            )
            if (camInit != null) {
                assertEquals(0.0, distM(camInit, initPos), 1e-6)
            }
            for (step in 1..10) {
                val t = fixMs + step * 100L
                val mPos = marker.sampleAt(t)!!
                val cPos = camera.step(
                    markerPos = mPos,
                    nowMs = t,
                    follow = true,
                    moving = true,
                    accuracyM = 8f,
                    reducedMotion = false,
                    markerHardSnapped = false,
                    actualMapCenter = { camera.currentCameraCenter },
                )
                assertNotNull("Expected continuous camera follow at t=$t", cPos)
                assertEquals(0.0, distM(cPos!!, mPos), 1e-6)
                assertFalse(camera.isAnimating)
            }
        }
        assertEquals(0.0, distM(camera.currentCameraCenter!!, offsetMeters(40.0)), 1e-6)
    }

    @Test
    fun `turning trajectory keeps camera locked smoothly along curved path`() {
        val marker = BrowseCarMarkerSmoother()
        val camera = BrowseMapCameraFollower()
        val path = listOf(
            offsetMeters(0.0, 0.0),
            offsetMeters(0.0, 12.0),
            offsetMeters(8.0, 20.0),
            offsetMeters(20.0, 20.0),
        )

        marker.onNewTarget(path[0], nowMs = 1_000L, reducedMotion = false)
        camera.onExternalCameraReset(path[0])

        for (i in 1 until path.size) {
            val fixMs = 1_000L + i * 1_000L
            marker.onNewTarget(path[i], nowMs = fixMs, reducedMotion = false)
            val midPos = marker.sampleAt(fixMs + 500L)!!
            val midCam = camera.step(
                markerPos = midPos,
                nowMs = fixMs + 500L,
                follow = true,
                moving = true,
                accuracyM = 6f,
                reducedMotion = false,
                markerHardSnapped = false,
                actualMapCenter = { camera.currentCameraCenter },
            )!!
            assertEquals(0.0, distM(midCam, midPos), 1e-6)

            val endPos = marker.sampleAt(fixMs + 1_000L)!!
            val endCam = camera.step(
                markerPos = endPos,
                nowMs = fixMs + 1_000L,
                follow = true,
                moving = true,
                accuracyM = 6f,
                reducedMotion = false,
                markerHardSnapped = false,
                actualMapCenter = { camera.currentCameraCenter },
            )!!
            assertEquals(0.0, distM(endCam, endPos), 1e-6)
        }
    }

    @Test
    fun `stationary good GPS skips sub-pixel jitter and has zero takeoff deadband`() {
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        camera.onExternalCameraReset(p0)

        // Sub-pixel 0.08 m GPS noise -> skipped (zero wasted JNI write).
        val tinyNoise = camera.step(
            markerPos = offsetMeters(0.08),
            nowMs = 2_000L,
            follow = true,
            moving = false,
            accuracyM = 6f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { p0 },
        )
        assertNull(tinyNoise)

        // Rolling forward 1.2 m from a red light even before speed reaches threshold -> immediate follow.
        val creep = offsetMeters(1.2)
        val camCreep = camera.step(
            markerPos = creep,
            nowMs = 3_000L,
            follow = true,
            moving = false,
            accuracyM = 6f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { p0 },
        )
        assertEquals(creep, camCreep)
    }

    @Test
    fun `stationary poor indoor GPS holds steady inside deadband then smoothly catches up on takeoff`() {
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        camera.onExternalCameraReset(p0)

        // Indoors: moving=false, accuracy=45m -> deadband = 36m. A 15m wobble does NOT drag the map.
        val indoorDrift = offsetMeters(15.0)
        val held = camera.step(
            markerPos = indoorDrift,
            nowMs = 2_000L,
            follow = true,
            moving = false,
            accuracyM = 45f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { p0 },
        )
        assertNull(held)
        assertEquals(p0, camera.currentCameraCenter)

        // Vehicle starts moving: deadband drops to 0 and camera smoothly blends the 15m offset
        // over CATCHUP_DURATION_MS instead of jumping instantaneously.
        val startBlend = camera.step(
            markerPos = indoorDrift,
            nowMs = 3_000L,
            follow = true,
            moving = true,
            accuracyM = 45f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { p0 },
        )
        assertNotNull(startBlend)
        assertEquals(0.0, distM(startBlend!!, p0), 1e-6)
        assertTrue(camera.isAnimating)

        // Mid-catchup while marker has moved further to 20m: camera converges smoothly toward moving marker.
        val movingMarker = offsetMeters(20.0)
        val midBlend = camera.step(
            markerPos = movingMarker,
            nowMs = 3_210L,
            follow = true,
            moving = true,
            accuracyM = 45f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        val remainDist = distM(midBlend, movingMarker)
        // At u = 0.5, (1 - 0.5)^3 = 0.125 of the 15m offset (~1.875 m).
        assertEquals(15.0 * 0.125, remainDist, 0.05)

        // Catch-up finishes cleanly on the live moving marker.
        val endMarker = offsetMeters(24.0)
        val endBlend = camera.step(
            markerPos = endMarker,
            nowMs = 3_420L,
            follow = true,
            moving = true,
            accuracyM = 45f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        assertEquals(0.0, distM(endBlend, endMarker), 1e-6)
        assertFalse(camera.isAnimating)
    }

    @Test
    fun `coarse network fix does not move camera and smoothly catches up when GPS locks`() {
        val camera = BrowseMapCameraFollower()
        val initial = offsetMeters(0.0)
        camera.onExternalCameraReset(initial)

        val coarseJump = offsetMeters(40.0)
        val ignored = camera.step(
            markerPos = coarseJump,
            nowMs = 2_000L,
            follow = false,
            moving = false,
            accuracyM = 120f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { initial },
        )
        assertNull(ignored)

        // GPS locks at +25m: reconciles from actual map center (initial) and smoothly glides in.
        val locked = offsetMeters(25.0)
        val blendStart = camera.step(
            markerPos = locked,
            nowMs = 3_000L,
            follow = true,
            moving = true,
            accuracyM = 10f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { initial },
        )
        assertNotNull(blendStart)
        assertTrue(camera.isAnimating)
        assertEquals(0.0, distM(blendStart!!, initial), 1e-6)

        val blendDone = camera.step(
            markerPos = locked,
            nowMs = 3_420L,
            follow = true,
            moving = true,
            accuracyM = 10f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        assertEquals(0.0, distM(blendDone, locked), 1e-6)
        assertFalse(camera.isAnimating)
    }

    @Test
    fun `tunnel exit teleport and stale gap snap camera immediately with marker`() {
        val marker = BrowseCarMarkerSmoother()
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        val tunnelExit = offsetMeters(320.0)
        val staleJump = offsetMeters(380.0)

        marker.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        camera.onExternalCameraReset(p0)

        // > 200 m jump snaps both marker and camera.
        val mExit = marker.onNewTarget(tunnelExit, nowMs = 2_000L, reducedMotion = false)
        assertTrue(marker.lastTargetHardSnapped)
        val cExit = camera.step(
            markerPos = mExit,
            nowMs = 2_000L,
            follow = true,
            moving = true,
            accuracyM = 10f,
            reducedMotion = false,
            markerHardSnapped = marker.lastTargetHardSnapped,
            actualMapCenter = { p0 },
        )
        assertEquals(tunnelExit, cExit)
        assertFalse(camera.isAnimating)

        // > 5 s stale gap snaps both marker and camera even for 60 m.
        val mStale = marker.onNewTarget(staleJump, nowMs = 9_000L, reducedMotion = false)
        assertTrue(marker.lastTargetHardSnapped)
        val cStale = camera.step(
            markerPos = mStale,
            nowMs = 9_000L,
            follow = true,
            moving = true,
            accuracyM = 10f,
            reducedMotion = false,
            markerHardSnapped = marker.lastTargetHardSnapped,
            actualMapCenter = { tunnelExit },
        )
        assertEquals(staleJump, cStale)
        assertFalse(camera.isAnimating)
    }

    @Test
    fun `lock screen pause snaps first fresh post-resume fix then resumes smooth lock`() {
        val marker = BrowseCarMarkerSmoother()
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        val p1 = offsetMeters(15.0)
        val afterUnlock = offsetMeters(70.0)
        val afterUnlockNext = offsetMeters(85.0)

        marker.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        camera.onExternalCameraReset(p0)
        marker.onNewTarget(p1, nowMs = 2_000L, reducedMotion = false)
        marker.sampleAt(2_400L)

        // ON_STOP
        marker.onPaused()
        camera.onPaused()

        // ON_START with stale target p1 still in state
        val same = marker.onNewTarget(p1, nowMs = 4_000L, reducedMotion = false)
        camera.step(
            markerPos = same,
            nowMs = 4_000L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = marker.lastTargetHardSnapped,
            actualMapCenter = { p0 },
        )

        // First fresh fix after unlock snaps cleanly (no glide across background gap).
        val mResumed = marker.onNewTarget(afterUnlock, nowMs = 5_000L, reducedMotion = false)
        assertTrue(marker.lastTargetHardSnapped)
        val cResumed = camera.step(
            markerPos = mResumed,
            nowMs = 5_000L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = marker.lastTargetHardSnapped,
            actualMapCenter = { p1 },
        )
        assertEquals(afterUnlock, cResumed)
        assertFalse(camera.isAnimating)

        // Next regular fix glides smoothly together again.
        marker.onNewTarget(afterUnlockNext, nowMs = 6_000L, reducedMotion = false)
        assertFalse(marker.lastTargetHardSnapped)
        val mMid = marker.sampleAt(6_500L)!!
        val cMid = camera.step(
            markerPos = mMid,
            nowMs = 6_500L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        assertEquals(0.0, distM(cMid, mMid), 1e-6)
    }

    @Test
    fun `user pan in expanded map detaches follow and recenter re-attaches smoothly`() {
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        val p1 = offsetMeters(15.0)
        val p2 = offsetMeters(23.0)
        camera.onExternalCameraReset(p0)

        // User drags expanded map away.
        camera.onBrowseTouchDown()
        camera.onUserPan()
        assertTrue(camera.isUserDetached)
        assertFalse(camera.onBrowseTouchUp())

        // While detached, driving updates do NOT snap camera back to car.
        assertNull(
            camera.step(
                markerPos = p1,
                nowMs = 2_000L,
                follow = true,
                moving = true,
                accuracyM = 8f,
                reducedMotion = false,
                markerHardSnapped = false,
                actualMapCenter = { offsetMeters(500.0) },
            ),
        )

        // User taps Recenter (450 ms animation targeting p1).
        camera.onProgrammaticRecenterStart(nowMs = 3_000L, durationMs = 450)
        assertFalse(camera.isUserDetached)
        assertTrue(camera.isSuppressed(nowMs = 3_100L))

        // Stale synchronous finish at +10 ms must NOT prematurely end suspension.
        assertFalse(camera.onMapStatusChangeFinish(nowMs = 3_010L))
        assertNull(
            camera.step(
                markerPos = p1,
                nowMs = 3_200L,
                follow = true,
                moving = true,
                accuracyM = 8f,
                reducedMotion = false,
                markerHardSnapped = false,
                actualMapCenter = { p1 },
            ),
        )

        // Real finish at +450 ms wakes follow; car moved 8m to p2 during recenter -> smooth catch-up.
        assertTrue(camera.onMapStatusChangeFinish(nowMs = 3_450L))
        val blend = camera.step(
            markerPos = p2,
            nowMs = 3_450L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { p1 },
        )
        assertNotNull(blend)
        assertTrue(camera.isAnimating)
        assertEquals(0.0, distM(blend!!, p1), 1e-6)

        val locked = camera.step(
            markerPos = p2,
            nowMs = 3_870L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        assertEquals(0.0, distM(locked, p2), 1e-6)
        assertFalse(camera.isAnimating)
    }

    @Test
    fun `pinch zoom pauses follow during gesture and resumes smoothly without detaching`() {
        val camera = BrowseMapCameraFollower()
        val carPos = offsetMeters(10.0)
        val pinchedCenter = offsetMeters(22.0)
        camera.onExternalCameraReset(carPos)

        // Two-finger pinch-zoom (no single-finger onUserPan): pauses while touching & gesturing.
        camera.onBrowseTouchDown()
        camera.onGestureStatusStart()
        assertNull(
            camera.step(
                markerPos = carPos,
                nowMs = 2_000L,
                follow = true,
                moving = true,
                accuracyM = 8f,
                reducedMotion = false,
                markerHardSnapped = false,
                actualMapCenter = { pinchedCenter },
            ),
        )

        // Fingers lift while zoom inertia is still running -> stays paused until finish callback.
        assertFalse(camera.onBrowseTouchUp())
        assertTrue(camera.isSuppressed(nowMs = 2_100L))

        // Gesture finishes -> wakes follow and smoothly closes the 12 m off-center pinch shift.
        assertTrue(camera.onMapStatusChangeFinish(nowMs = 2_250L))
        assertFalse(camera.isUserDetached)
        val start = camera.step(
            markerPos = carPos,
            nowMs = 2_250L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { pinchedCenter },
        )!!
        assertTrue(camera.isAnimating)
        assertEquals(0.0, distM(start, pinchedCenter), 1e-6)

        val done = camera.step(
            markerPos = carPos,
            nowMs = 2_670L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        assertEquals(0.0, distM(done, carPos), 1e-6)
        assertFalse(camera.isAnimating)
    }

    @Test
    fun `steady per-frame follow never triggers spurious wake on status finish callback`() {
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        camera.onExternalCameraReset(p0)

        assertFalse(camera.onMapStatusChangeFinish(nowMs = 2_000L))
    }

    @Test
    fun `collapse to home re-attaches detached follow and smoothly centers small pan offset`() {
        val camera = BrowseMapCameraFollower()
        val carPos = offsetMeters(0.0)
        val slightlyPanned = offsetMeters(14.0)
        camera.onExternalCameraReset(carPos)

        camera.onBrowseTouchDown()
        camera.onUserPan()
        camera.onBrowseTouchUp()
        assertTrue(camera.isUserDetached)

        // Collapse with <= 25 m pan (no home restore animation): immediately wakes and smoothly blends.
        assertTrue(camera.onCollapseToHome(nowMs = 3_000L, animatedRestore = false, durationMs = 0))
        assertFalse(camera.isUserDetached)

        val start = camera.step(
            markerPos = carPos,
            nowMs = 3_000L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { slightlyPanned },
        )!!
        assertTrue(camera.isAnimating)
        assertEquals(0.0, distM(start, slightlyPanned), 1e-6)

        val done = camera.step(
            markerPos = carPos,
            nowMs = 3_420L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        assertEquals(0.0, distM(done, carPos), 1e-6)
        assertFalse(camera.isAnimating)
    }

    @Test
    fun `navigation reset and reduced motion snap cleanly without animation loop`() {
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        val p1 = offsetMeters(20.0)

        camera.onExternalCameraReset(p0)
        camera.onUserPan()
        camera.reset()
        assertFalse(camera.isUserDetached)
        assertNull(camera.currentCameraCenter)

        // Post-nav reset anchors cleanly.
        camera.onExternalCameraReset(p0)
        val snapped = camera.step(
            markerPos = p1,
            nowMs = 2_000L,
            follow = true,
            moving = true,
            accuracyM = 8f,
            reducedMotion = true,
            markerHardSnapped = true,
            actualMapCenter = { p0 },
        )
        assertEquals(p1, snapped)
        assertFalse(camera.isAnimating)
    }

    @Test
    fun `highway frame drop stays locked 1to1 without triggering lagging catchup`() {
        val marker = BrowseCarMarkerSmoother()
        val camera = BrowseMapCameraFollower()
        val p0 = offsetMeters(0.0)
        val p1 = offsetMeters(33.0) // ~119 km/h

        marker.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        camera.onExternalCameraReset(p0)

        marker.onNewTarget(p1, nowMs = 2_000L, reducedMotion = false)
        // Simulate a 150 ms frame hitch (~5 m advance in one frame).
        val mAfterHitch = marker.sampleAt(2_150L)!!
        val cAfterHitch = camera.step(
            markerPos = mAfterHitch,
            nowMs = 2_150L,
            follow = true,
            moving = true,
            accuracyM = 6f,
            reducedMotion = false,
            markerHardSnapped = false,
            actualMapCenter = { camera.currentCameraCenter },
        )!!
        assertEquals(0.0, distM(cAfterHitch, mAfterHitch), 1e-6)
        assertFalse(camera.isAnimating)
    }
}
