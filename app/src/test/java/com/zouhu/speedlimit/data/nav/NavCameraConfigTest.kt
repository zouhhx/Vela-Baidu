package com.zouhu.speedlimit.data.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavCameraConfigTest {

    @Test
    fun normalize_defaultsUnknownAndBlankToAuto() {
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize(null))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize(""))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize("   "))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize("unknown"))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize("AUTO"))
        assertEquals(NavCameraConfig.MODE_HIGH, NavCameraConfig.normalize(" high "))
        assertEquals(NavCameraConfig.MODE_STANDARD, NavCameraConfig.normalize("STANDARD"))
        assertEquals(NavCameraConfig.MODE_CLOSE, NavCameraConfig.normalize("Close"))
    }

    @Test
    fun fixedZoomFor_matchesPresetsWithinBaiduGuideBounds() {
        assertNull(NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_AUTO))
        assertNull(NavCameraConfig.fixedZoomFor(null))

        val high = NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_HIGH)!!
        val standard = NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_STANDARD)!!
        val close = NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_CLOSE)!!

        assertEquals(NavCameraConfig.ZOOM_HIGH, high, 0.001f)
        assertEquals(NavCameraConfig.ZOOM_STANDARD, standard, 0.001f)
        assertEquals(NavCameraConfig.ZOOM_CLOSE, close, 0.001f)
        assertTrue(high in 15f..21f)
        assertTrue(standard in 15f..21f)
        assertTrue(close in 15f..21f)
        assertTrue(high < standard && standard < close)
    }

    @Test
    fun resolveReturnZoom_anchorsFixedModesAndPreservesSavedAutoZoom() {
        assertEquals(
            NavCameraConfig.ZOOM_CLOSE,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_CLOSE, savedZoom = 16.0f),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.ZOOM_HIGH,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_HIGH, savedZoom = 20.5f),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.ZOOM_STANDARD,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_STANDARD, savedZoom = null),
            0.001f,
        )
        assertEquals(
            20.5f,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_AUTO, savedZoom = 20.5f),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.AUTO_ZOOM_WIDE_CLOSE,
            NavCameraConfig.resolveReturnZoom(
                mode = NavCameraConfig.MODE_AUTO,
                savedZoom = 17.0f,
                activeAutoZoom = NavCameraConfig.AUTO_ZOOM_WIDE_CLOSE,
            ),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE,
            NavCameraConfig.resolveReturnZoom(
                mode = NavCameraConfig.MODE_AUTO,
                savedZoom = 17.5f,
                activeAutoZoom = NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE,
            ),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.DEFAULT_FALLBACK_ZOOM,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_AUTO, savedZoom = null),
            0.001f,
        )
    }

    @Test
    fun autoDualCloseUpBounds_alwaysStayInsideDetailedLaneRenderingRange() {
        assertTrue(NavCameraConfig.AUTO_ZOOM_WIDE_CLOSE >= 20.0f)
        assertTrue(NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE <= 21.0f)
        assertTrue(NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE > NavCameraConfig.AUTO_ZOOM_WIDE_CLOSE)
        assertEquals(
            NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE,
            NavCameraConfig.effectiveTargetZoom(NavCameraConfig.MODE_AUTO, NavCameraConfig.AutoCameraTier.NEAR_CLOSE),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.AUTO_ZOOM_WIDE_CLOSE,
            NavCameraConfig.effectiveTargetZoom(NavCameraConfig.MODE_AUTO, NavCameraConfig.AutoCameraTier.WIDE_CLOSE),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.ZOOM_HIGH,
            NavCameraConfig.effectiveTargetZoom(NavCameraConfig.MODE_HIGH, NavCameraConfig.AutoCameraTier.NEAR_CLOSE),
            0.001f,
        )
    }

    @Test
    fun interpolateAutoZoom_isSmoothMonotonicAndClampedToDetailedRange() {
        val start = NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE
        val end = NavCameraConfig.AUTO_ZOOM_WIDE_CLOSE
        var prev = NavCameraConfig.interpolateAutoZoom(start, end, 0f)
        assertEquals(start, prev, 0.001f)
        for (i in 1..10) {
            val cur = NavCameraConfig.interpolateAutoZoom(start, end, i / 10f)
            assertTrue(cur <= prev + 0.0001f)
            assertTrue(cur in end..start)
            prev = cur
        }
        assertEquals(end, prev, 0.001f)
    }

    @Test
    fun autoController_urbanToExpresswaySwitchesOnlyAfterDebounceAndHysteresis() {
        val ctrl = AutoNavCameraController()
        assertEquals(NavCameraConfig.AutoCameraTier.NEAR_CLOSE, ctrl.currentTier)

        // Urban speed & mid-speed deadband (46..64 km/h) never leave NEAR_CLOSE.
        val d0 = ctrl.evaluate(speedKmh = 35, turnDistanceM = 800, hasActiveLanes = false, nowMs = 0L)
        assertFalse(d0.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.NEAR_CLOSE, d0.tier)

        val d1 = ctrl.evaluate(speedKmh = 60, turnDistanceM = 800, hasActiveLanes = false, nowMs = 5_000L)
        assertFalse(d1.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.NEAR_CLOSE, d1.tier)

        // Highway speed near a junction (< 450m) stays in NEAR_CLOSE.
        val dNear = ctrl.evaluate(speedKmh = 80, turnDistanceM = 350, hasActiveLanes = false, nowMs = 8_000L)
        assertFalse(dNear.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.NEAR_CLOSE, dNear.tier)

        // Highway speed far from junction starts 2.5s debounce.
        val dStart = ctrl.evaluate(speedKmh = 75, turnDistanceM = 900, hasActiveLanes = false, nowMs = 10_000L)
        assertFalse(dStart.changed)
        assertEquals(NavCameraConfig.WIDE_ENTER_DEBOUNCE_MS, dStart.nextCheckDelayMs)

        // Not yet 2.5s elapsed -> stays NEAR_CLOSE.
        val dMid = ctrl.evaluate(speedKmh = 78, turnDistanceM = 860, hasActiveLanes = false, nowMs = 12_000L)
        assertFalse(dMid.changed)
        assertEquals(500L, dMid.nextCheckDelayMs)

        // Reaches 2.5s -> switches to WIDE_CLOSE (20.0).
        val dWide = ctrl.evaluate(speedKmh = 80, turnDistanceM = 820, hasActiveLanes = false, nowMs = 12_500L)
        assertTrue(dWide.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.WIDE_CLOSE, dWide.tier)

        // Dropping into 55 km/h deadband stays WIDE_CLOSE (hysteresis prevents flapping).
        val dDeadband = ctrl.evaluate(speedKmh = 55, turnDistanceM = 700, hasActiveLanes = false, nowMs = 18_000L)
        assertFalse(dDeadband.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.WIDE_CLOSE, dDeadband.tier)
    }

    @Test
    fun autoController_approachingJunctionPullsInQuicklyAndRespectsUrgentCooldownBypass() {
        val ctrl = AutoNavCameraController()
        ctrl.evaluate(speedKmh = 80, turnDistanceM = 1_200, hasActiveLanes = false, nowMs = 0L)
        val toWide = ctrl.evaluate(speedKmh = 80, turnDistanceM = 1_000, hasActiveLanes = false, nowMs = 2_500L)
        assertTrue(toWide.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.WIDE_CLOSE, toWide.tier)

        // Only 1s after switching to WIDE_CLOSE (still inside 4s cooldown), an urgent junction
        // (<= 200m) bypasses cooldown and pulls in after the 0.6s junction debounce.
        val dWarn = ctrl.evaluate(speedKmh = 70, turnDistanceM = 180, hasActiveLanes = true, nowMs = 3_500L)
        assertFalse(dWarn.changed)
        assertEquals(NavCameraConfig.JUNCTION_ENTER_DEBOUNCE_MS, dWarn.nextCheckDelayMs)

        val dPull = ctrl.evaluate(speedKmh = 68, turnDistanceM = 165, hasActiveLanes = true, nowMs = 4_100L)
        assertTrue(dPull.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.NEAR_CLOSE, dPull.tier)
    }

    @Test
    fun autoController_briefBrakeDoesNotFlapAndResetRestoresNearClose() {
        val ctrl = AutoNavCameraController()
        ctrl.evaluate(speedKmh = 85, turnDistanceM = 2_000, hasActiveLanes = false, nowMs = 0L)
        assertTrue(ctrl.evaluate(speedKmh = 85, turnDistanceM = 1_900, hasActiveLanes = false, nowMs = 2_500L).changed)

        // Brief slowdown to 40 km/h for 1s, then back to 58 km/h -> stays WIDE_CLOSE without flapping.
        assertFalse(ctrl.evaluate(speedKmh = 40, turnDistanceM = 1_500, hasActiveLanes = false, nowMs = 10_000L).changed)
        assertFalse(ctrl.evaluate(speedKmh = 42, turnDistanceM = 1_480, hasActiveLanes = false, nowMs = 11_000L).changed)
        val resumed = ctrl.evaluate(speedKmh = 58, turnDistanceM = 1_450, hasActiveLanes = false, nowMs = 11_500L)
        assertFalse(resumed.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.WIDE_CLOSE, resumed.tier)

        // Sustained low speed (<= 45 km/h for 2.0s) pulls back to NEAR_CLOSE.
        assertFalse(ctrl.evaluate(speedKmh = 40, turnDistanceM = 1_400, hasActiveLanes = false, nowMs = 12_000L).changed)
        val lowSpeedNear = ctrl.evaluate(speedKmh = 38, turnDistanceM = 1_360, hasActiveLanes = false, nowMs = 14_000L)
        assertTrue(lowSpeedNear.changed)
        assertEquals(NavCameraConfig.AutoCameraTier.NEAR_CLOSE, lowSpeedNear.tier)

        // Reset restores NEAR_CLOSE cleanly.
        ctrl.evaluate(speedKmh = 90, turnDistanceM = 2_000, hasActiveLanes = false, nowMs = 20_000L)
        ctrl.evaluate(speedKmh = 90, turnDistanceM = 1_900, hasActiveLanes = false, nowMs = 22_500L)
        assertEquals(NavCameraConfig.AutoCameraTier.WIDE_CLOSE, ctrl.currentTier)
        ctrl.reset()
        assertEquals(NavCameraConfig.AutoCameraTier.NEAR_CLOSE, ctrl.currentTier)
    }

    @Test
    fun needsAutoZoomReconcile_detectsMidTransitionDriftAndIgnoresSettledState() {
        // Interrupted midway from 20.8 -> 20.0 (stuck at 20.45) must trigger reconciliation.
        assertTrue(
            NavCameraConfig.needsAutoZoomReconcile(
                appliedZoom = 20.45f,
                targetTier = NavCameraConfig.AutoCameraTier.WIDE_CLOSE,
            ),
        )
        // Interrupted midway from 20.0 -> 20.8 (stuck at 20.3) must trigger reconciliation.
        assertTrue(
            NavCameraConfig.needsAutoZoomReconcile(
                appliedZoom = 20.3f,
                targetTier = NavCameraConfig.AutoCameraTier.NEAR_CLOSE,
            ),
        )
        // Settled values within floating-point tolerance do not re-trigger animation.
        assertFalse(
            NavCameraConfig.needsAutoZoomReconcile(
                appliedZoom = NavCameraConfig.AUTO_ZOOM_WIDE_CLOSE,
                targetTier = NavCameraConfig.AutoCameraTier.WIDE_CLOSE,
            ),
        )
        assertFalse(
            NavCameraConfig.needsAutoZoomReconcile(
                appliedZoom = NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE - 0.01f,
                targetTier = NavCameraConfig.AutoCameraTier.NEAR_CLOSE,
            ),
        )
    }

    @Test
    fun shouldCaptureDrivingPose_blocksPollutionFromDetachedOrGlidingCamera() {
        // Genuine follow mode always updates baseline driving pose.
        assertTrue(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = false,
                isGliding = false,
                hasExistingSnapshot = true,
            ),
        )
        // Detached (user pinched/panned) MUST NOT overwrite an existing clean driving pose.
        assertFalse(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = true,
                isGliding = false,
                hasExistingSnapshot = true,
            ),
        )
        // First-ever capture allowed even if detached so exit-overview always has a fallback.
        assertTrue(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = true,
                isGliding = false,
                hasExistingSnapshot = false,
            ),
        )
        // Never overwrite while already in overview or mid-glide.
        assertFalse(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = true,
                wasDetached = false,
                isGliding = false,
                hasExistingSnapshot = false,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = false,
                isGliding = true,
                hasExistingSnapshot = false,
            ),
        )
    }

    @Test
    fun shouldApplyPostExitPin_skipsWhenUserUnlockedBrowseOrStateChanged() {
        assertTrue(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = false,
            ),
        )
        // Critical regression guard: user began panning within the 250ms post-exit window.
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = true,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = null,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = false,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = false,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = false,
                inFullView = false,
                nativeBrowseStatus = false,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = true,
                nativeBrowseStatus = false,
            ),
        )
    }

    @Test
    fun options_coverAllValidModesWithUniqueLabels() {
        assertEquals(4, NavCameraConfig.OPTIONS.size)
        assertEquals(NavCameraConfig.VALID_MODES, NavCameraConfig.OPTIONS.map { it.id }.toSet())
        assertEquals(4, NavCameraConfig.OPTIONS.map { it.label }.toSet().size)
    }
}
