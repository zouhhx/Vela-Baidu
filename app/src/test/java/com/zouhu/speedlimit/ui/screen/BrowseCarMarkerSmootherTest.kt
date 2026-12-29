package com.zouhu.speedlimit.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseCarMarkerSmootherTest {

    // ~11.1 m per 0.0001 deg of latitude at 31°N.
    private val baseLat = 31.380000
    private val baseLng = 120.980000

    private fun northByMeters(meters: Double): MarkerGeoPoint =
        MarkerGeoPoint(baseLat + meters / 111_195.0, baseLng)

    @Test
    fun `first fix snaps immediately without starting an animation`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)

        val out = smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)

        assertEquals(p0, out)
        assertFalse(smoother.isAnimating)
        assertEquals(p0, smoother.currentPosition)
    }

    @Test
    fun `consecutive 1Hz fixes glide linearly and land on exact target`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)
        val p1 = northByMeters(16.0)
        val p2 = northByMeters(32.0)

        smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)

        // First glide after snap uses observed 1000 ms gap.
        val start = smoother.onNewTarget(p1, nowMs = 2_000L, reducedMotion = false)
        assertEquals(p0, start)
        assertTrue(smoother.isAnimating)

        val half = smoother.sampleAt(2_500L)!!
        assertEquals((p0.lat + p1.lat) / 2.0, half.lat, 1e-9)
        assertTrue(smoother.isAnimating)

        val end = smoother.sampleAt(3_000L)!!
        assertEquals(p1, end)
        assertFalse(smoother.isAnimating)

        // Second consecutive 1 Hz fix stitches smoothly from p1 -> p2.
        smoother.onNewTarget(p2, nowMs = 3_000L, reducedMotion = false)
        assertTrue(smoother.isAnimating)
        val q1 = smoother.sampleAt(3_250L)!!
        assertEquals(p1.lat + (p2.lat - p1.lat) * 0.25, q1.lat, 1e-9)
        assertEquals(p2, smoother.sampleAt(4_000L))
        assertFalse(smoother.isAnimating)
    }

    @Test
    fun `early retarget mid-glide starts from exact displayed point with no snap-back`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)
        val p1 = northByMeters(20.0)
        val p2 = northByMeters(34.0)

        smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        smoother.onNewTarget(p1, nowMs = 2_000L, reducedMotion = false)

        // Sample at 2_500ms (midpoint = +10m), then p2 arrives early at 2_700ms (70% = +14m).
        smoother.sampleAt(2_500L)
        val handoff = smoother.onNewTarget(p2, nowMs = 2_700L, reducedMotion = false)
        val expectedHandoffLat = p0.lat + (p1.lat - p0.lat) * 0.7
        assertEquals(expectedHandoffLat, handoff.lat, 1e-9)
        assertTrue(smoother.isAnimating)

        // Duration adapts to 700 ms gap; halfway (350 ms later) is midpoint between handoff and p2.
        val mid = smoother.sampleAt(3_050L)!!
        assertEquals((expectedHandoffLat + p2.lat) / 2.0, mid.lat, 1e-9)
        assertEquals(p2, smoother.sampleAt(3_400L))
        assertFalse(smoother.isAnimating)
    }

    @Test
    fun `stationary sub-meter jitter snaps without spinning frame loop`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)
        val wobble = northByMeters(0.4)

        smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        val out = smoother.onNewTarget(wobble, nowMs = 2_000L, reducedMotion = false)

        assertEquals(wobble, out)
        assertFalse(smoother.isAnimating)
    }

    @Test
    fun `tunnel exit teleport above 200m snaps directly and resumes gliding afterward`() {
        val smoother = BrowseCarMarkerSmoother()
        val beforeTunnel = northByMeters(0.0)
        val afterTunnel = northByMeters(350.0)
        val nextFix = northByMeters(370.0)

        smoother.onNewTarget(beforeTunnel, nowMs = 1_000L, reducedMotion = false)
        val jumped = smoother.onNewTarget(afterTunnel, nowMs = 2_000L, reducedMotion = false)

        assertEquals(afterTunnel, jumped)
        assertFalse(smoother.isAnimating)

        // Next regular 1 Hz fix resumes smooth gliding from afterTunnel.
        smoother.onNewTarget(nextFix, nowMs = 3_000L, reducedMotion = false)
        assertTrue(smoother.isAnimating)
        val mid = smoother.sampleAt(3_500L)!!
        assertEquals((afterTunnel.lat + nextFix.lat) / 2.0, mid.lat, 1e-9)
    }

    @Test
    fun `stale gap over 5s snaps even when distance is under 200m`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)
        val p1 = northByMeters(60.0)

        smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        val out = smoother.onNewTarget(p1, nowMs = 7_500L, reducedMotion = false)

        assertEquals(p1, out)
        assertFalse(smoother.isAnimating)
    }

    @Test
    fun `entering and exiting navigation resets smoother and snaps on post-nav return`() {
        val smoother = BrowseCarMarkerSmoother()
        val preNav0 = northByMeters(0.0)
        val preNav1 = northByMeters(15.0)
        val postNav = northByMeters(80.0)
        val postNavNext = northByMeters(95.0)

        smoother.onNewTarget(preNav0, nowMs = 1_000L, reducedMotion = false)
        smoother.onNewTarget(preNav1, nowMs = 2_000L, reducedMotion = false)
        assertTrue(smoother.isAnimating)

        // Enter nav: clear browse marker state completely.
        smoother.reset()
        assertFalse(smoother.isAnimating)
        assertNull(smoother.currentPosition)

        // Exit nav: first post-nav fix snaps immediately instead of gliding from pre-nav spot.
        val out = smoother.onNewTarget(postNav, nowMs = 3_000L, reducedMotion = false)
        assertEquals(postNav, out)
        assertFalse(smoother.isAnimating)

        // Next 1 Hz fix glides smoothly again.
        smoother.onNewTarget(postNavNext, nowMs = 4_000L, reducedMotion = false)
        assertTrue(smoother.isAnimating)
    }

    @Test
    fun `lock screen pause stops animation and snaps first fresh fix after resume`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)
        val p1 = northByMeters(18.0)
        val afterUnlock = northByMeters(55.0)
        val afterUnlockNext = northByMeters(72.0)

        smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        smoother.onNewTarget(p1, nowMs = 2_000L, reducedMotion = false)
        smoother.sampleAt(2_400L)
        assertTrue(smoother.isAnimating)

        // Screen locks (ON_STOP).
        smoother.onPaused()
        assertFalse(smoother.isAnimating)
        assertEquals(p1, smoother.currentPosition)

        // Screen unlocks (ON_START) while same target p1 is still in state: must stay snapped
        // and keep snapNextTarget armed for the first new post-unlock fix.
        val sameOnResume = smoother.onNewTarget(p1, nowMs = 3_500L, reducedMotion = false)
        assertEquals(p1, sameOnResume)
        assertFalse(smoother.isAnimating)

        // First fresh fix after unlock (even only 37m / 2s later) snaps directly.
        val resumed = smoother.onNewTarget(afterUnlock, nowMs = 4_000L, reducedMotion = false)
        assertEquals(afterUnlock, resumed)
        assertFalse(smoother.isAnimating)

        // Subsequent fix glides smoothly again.
        smoother.onNewTarget(afterUnlockNext, nowMs = 5_000L, reducedMotion = false)
        assertTrue(smoother.isAnimating)
    }

    @Test
    fun `reduced motion always snaps and immediately settles an in-flight glide`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)
        val p1 = northByMeters(18.0)
        val p2 = northByMeters(36.0)

        smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = true)
        assertEquals(p1, smoother.onNewTarget(p1, nowMs = 2_000L, reducedMotion = true))
        assertFalse(smoother.isAnimating)

        // Start a normal glide, then enable reduced motion with the same target.
        smoother.onNewTarget(p2, nowMs = 3_000L, reducedMotion = false)
        assertTrue(smoother.isAnimating)
        smoother.sampleAt(3_300L)

        val settled = smoother.onNewTarget(p2, nowMs = 3_350L, reducedMotion = true)
        assertEquals(p2, settled)
        assertFalse(smoother.isAnimating)
    }

    @Test
    fun `duplicate target during active glide does not restart or jump animation`() {
        val smoother = BrowseCarMarkerSmoother()
        val p0 = northByMeters(0.0)
        val p1 = northByMeters(20.0)

        smoother.onNewTarget(p0, nowMs = 1_000L, reducedMotion = false)
        smoother.onNewTarget(p1, nowMs = 2_000L, reducedMotion = false)

        val mid = smoother.onNewTarget(p1, nowMs = 2_500L, reducedMotion = false)
        assertEquals((p0.lat + p1.lat) / 2.0, mid.lat, 1e-9)
        assertTrue(smoother.isAnimating)
        assertEquals(p1, smoother.sampleAt(3_000L))
        assertFalse(smoother.isAnimating)
    }

    @Test
    fun `glide duration clamps to safe bounds for fast bursts and slow fused intervals`() {
        assertEquals(BrowseCarMarkerSmoother.MIN_GLIDE_DURATION_MS, BrowseCarMarkerSmoother.resolveGlideDurationMs(120L))
        assertEquals(1_000L, BrowseCarMarkerSmoother.resolveGlideDurationMs(1_000L))
        assertEquals(1_400L, BrowseCarMarkerSmoother.resolveGlideDurationMs(1_400L))
        assertEquals(BrowseCarMarkerSmoother.MAX_GLIDE_DURATION_MS, BrowseCarMarkerSmoother.resolveGlideDurationMs(2_400L))
        assertEquals(BrowseCarMarkerSmoother.DEFAULT_GLIDE_DURATION_MS, BrowseCarMarkerSmoother.resolveGlideDurationMs(0L))
        assertEquals(BrowseCarMarkerSmoother.DEFAULT_GLIDE_DURATION_MS, BrowseCarMarkerSmoother.resolveGlideDurationMs(9_000L))
    }
}
