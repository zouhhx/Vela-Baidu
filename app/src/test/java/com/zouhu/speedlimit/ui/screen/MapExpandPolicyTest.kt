package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.map.baidu.BaiduMapStyle
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.NavEta
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.ui.CruiseUiState
import com.zouhu.speedlimit.ui.component.shouldRunSearchingBreath
import com.zouhu.speedlimit.ui.component.shouldRunSeverePulse
import com.zouhu.speedlimit.ui.component.shouldRunTrafficLightFlash
import com.zouhu.speedlimit.ui.component.shouldRunTrafficLightTicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch B: first-expand smoothness gates (deferred Navi SDK init, MapChrome pre-warm, shell isolation). */
class MapExpandPolicyTest {

    @Test
    fun `navi init stays deferred during first expand spring until settled`() {
        // Home idle
        assertFalse(
            shouldTriggerNaviInit(
                mapExpanded = false,
                mapSettled = false,
                showSearch = false,
                navActive = false,
            ),
        )
        // Mid-flight first expand spring: must NOT run BaiduNaviManager.init() on Frame 0
        assertFalse(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = false,
                showSearch = false,
                navActive = false,
            ),
        )
        // Expand spring settled: safe to initialize Navi SDK quietly
        assertTrue(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = true,
                showSearch = false,
                navActive = false,
            ),
        )
    }

    @Test
    fun `early search tap or active nav triggers navi init even before map settles`() {
        assertTrue(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = false,
                showSearch = true,
                navActive = false,
            ),
        )
        assertTrue(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = false,
                showSearch = false,
                navActive = true,
            ),
        )
    }

    @Test
    fun `MapChrome mounts lazily after prewarm or immediately on instant tap`() {
        // Cold start Frame 0: not mounted (zero cold-start cost)
        val coldVisible = isMapChromeVisible(mapExpanded = false, chromeAlpha = 0f)
        assertFalse(coldVisible)
        assertFalse(shouldMountMapChrome(chromeVisible = coldVisible, prewarmed = false))

        // Instant tap right after cold start (before prewarm timer fires): mounted & visible immediately
        val instantTapVisible = isMapChromeVisible(mapExpanded = true, chromeAlpha = 0f)
        assertTrue(instantTapVisible)
        assertTrue(shouldMountMapChrome(chromeVisible = instantTapVisible, prewarmed = false))

        // Idle home after prewarm delay: mounted off-layout, not visible
        assertTrue(shouldMountMapChrome(chromeVisible = false, prewarmed = true))

        // Collapsing fade-out tail stays visible until alpha reaches 0
        assertTrue(isMapChromeVisible(mapExpanded = false, chromeAlpha = 0.25f))
        assertFalse(isMapChromeVisible(mapExpanded = false, chromeAlpha = 0.0005f))
    }

    @Test
    fun `CruiseShellSettings ignores 1Hz telemetry updates and reacts only to shell config`() {
        val base = CruiseUiState(
            speedKmh = 0,
            limit = 60,
            latitude = 31.2300,
            longitude = 121.4700,
            showSpeed = false,
            cameraAhead = false,
            overSpeed = OverSpeedState.NORMAL,
        )
        val driving = base.copy(
            speedKmh = 82,
            limit = 80,
            latitude = 31.2355,
            longitude = 121.4788,
            showSpeed = true,
            cameraAhead = true,
            cameraType = CameraType.SPEED,
            overSpeed = OverSpeedState.OVER,
        )
        assertEquals(CruiseShellSettings.from(base), CruiseShellSettings.from(driving))

        val trafficToggled = driving.copy(mapTrafficEnabled = true)
        assertNotEquals(CruiseShellSettings.from(driving), CruiseShellSettings.from(trafficToggled))

        val styleToggled = driving.copy(mapStyle = BaiduMapStyle.STYLE_STANDARD)
        assertNotEquals(CruiseShellSettings.from(driving), CruiseShellSettings.from(styleToggled))
    }

    @Test
    fun `shouldRestoreHomeCamera skips untouched camera and triggers on dirty pose`() {
        // Pristine unified pose (including wrapped near-north 359.6 deg) -> 0 camera calls on collapse
        assertFalse(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM,
                currentOverlook = 0f,
                currentRotate = 0f,
                distanceFromCarM = 5.0,
            ),
        )
        assertFalse(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM + 0.05f,
                currentOverlook = -0.3f,
                currentRotate = 359.5f,
                distanceFromCarM = 25.0,
            ),
        )
        // Zoomed away
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = 14.5f,
                currentOverlook = 0f,
                currentRotate = 0f,
                distanceFromCarM = 0.0,
            ),
        )
        // Tilted
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM,
                currentOverlook = -15f,
                currentRotate = 0f,
                distanceFromCarM = 0.0,
            ),
        )
        // Rotated (both positive and wrapped negative)
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM,
                currentOverlook = 0f,
                currentRotate = 12f,
                distanceFromCarM = 0.0,
            ),
        )
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM,
                currentOverlook = 0f,
                currentRotate = 357.5f,
                distanceFromCarM = 0.0,
            ),
        )
        // Panned away > 25 m
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM,
                currentOverlook = 0f,
                currentRotate = 0f,
                distanceFromCarM = 26.0,
            ),
        )
    }

    @Test
    fun `resolveDesiredTraffic locks across expand and collapse transitions`() {
        // Home idle -> always off
        assertFalse(
            resolveDesiredTraffic(
                trafficEnabled = true,
                mapSettled = false,
                homeSettled = true,
                preview = false,
                lastApplied = false,
            ),
        )
        // Expanding mid-flight -> locked at lastApplied (false), no Frame-0 GL redraw
        assertFalse(
            resolveDesiredTraffic(
                trafficEnabled = true,
                mapSettled = false,
                homeSettled = false,
                preview = false,
                lastApplied = false,
            ),
        )
        // Expanded settled -> applies user preference
        assertTrue(
            resolveDesiredTraffic(
                trafficEnabled = true,
                mapSettled = true,
                homeSettled = false,
                preview = false,
                lastApplied = false,
            ),
        )
        // Collapsing mid-flight -> locked at lastApplied (true), no Frame-0 collapse redraw
        assertTrue(
            resolveDesiredTraffic(
                trafficEnabled = true,
                mapSettled = false,
                homeSettled = false,
                preview = false,
                lastApplied = true,
            ),
        )
        // Back at home settled -> quietly turns off
        assertFalse(
            resolveDesiredTraffic(
                trafficEnabled = true,
                mapSettled = false,
                homeSettled = true,
                preview = false,
                lastApplied = true,
            ),
        )
        // Route preview -> always off even if settled and enabled
        assertFalse(
            resolveDesiredTraffic(
                trafficEnabled = true,
                mapSettled = true,
                homeSettled = false,
                preview = true,
                lastApplied = true,
            ),
        )
    }

    @Test
    fun `CruiseLayer stays visible while home or fading out and hides when expanded`() {
        assertTrue(isCruiseLayerVisible(mapExpanded = false, cruiseAlpha = 1f))
        assertTrue(isCruiseLayerVisible(mapExpanded = false, cruiseAlpha = 0f))
        assertTrue(isCruiseLayerVisible(mapExpanded = true, cruiseAlpha = 0.3f))
        assertFalse(isCruiseLayerVisible(mapExpanded = true, cruiseAlpha = 0.0005f))
    }

    @Test
    fun `CruiseShellNavState ignores 1Hz guidance ticks and reacts only to route or fullView`() {
        val route = listOf(NavPoint(31.23, 121.47), NavPoint(31.24, 121.48))
        val tick1 = NavUiState(
            navState = NavState.TURN,
            speedKmh = 42,
            speedLimit = 60,
            turn = NavTurn(distanceM = 320, roadName = "中山路", maneuver = NavManeuver.LEFT),
            eta = NavEta(remainingSec = 600, distanceM = 5000, arrivalEpoch = 1_700_000_000_000L),
            route = route,
            fullView = false,
        )
        val tick2 = tick1.copy(
            speedKmh = 46,
            turn = NavTurn(distanceM = 305, roadName = "中山路", maneuver = NavManeuver.LEFT),
            eta = NavEta(remainingSec = 599, distanceM = 4985, arrivalEpoch = 1_700_000_000_000L),
        )
        assertEquals(CruiseShellNavState.from(tick1), CruiseShellNavState.from(tick2))

        val toggledFullView = tick2.copy(fullView = true)
        assertNotEquals(CruiseShellNavState.from(tick2), CruiseShellNavState.from(toggledFullView))

        val rerouted = tick2.copy(route = listOf(NavPoint(31.25, 121.49)))
        assertNotEquals(CruiseShellNavState.from(tick2), CruiseShellNavState.from(rerouted))
    }

    @Test
    fun `hidden CruiseLayer disables infinite gauge animations and traffic light ticker`() {
        // Visible on home screen: active when conditions match
        assertTrue(shouldRunSearchingBreath(hasSpeed = false, animateInfinite = true))
        assertFalse(shouldRunSearchingBreath(hasSpeed = true, animateInfinite = true))
        assertTrue(shouldRunSeverePulse(hasSpeed = true, overSpeed = OverSpeedState.SEVERE, animateInfinite = true))
        assertFalse(shouldRunSeverePulse(hasSpeed = true, overSpeed = OverSpeedState.OVER, animateInfinite = true))
        assertTrue(shouldRunTrafficLightTicker(active = true, inRange = true))
        assertTrue(shouldRunTrafficLightFlash(active = true, visible = true, hasFlashingYellow = true))

        // Off-layout while expanded or navigating: all infinite animations and tickers stop
        assertFalse(shouldRunSearchingBreath(hasSpeed = false, animateInfinite = false))
        assertFalse(shouldRunSeverePulse(hasSpeed = true, overSpeed = OverSpeedState.SEVERE, animateInfinite = false))
        assertFalse(shouldRunTrafficLightTicker(active = false, inRange = true))
        assertFalse(shouldRunTrafficLightFlash(active = false, visible = true, hasFlashingYellow = true))
    }

    @Test
    fun `shouldShowBrowseCarMarker hides flat 2D dot during active nav and restores on exit`() {
        // Browse / free-cruise with valid fix -> show blue dot
        assertTrue(shouldShowBrowseCarMarker(navActive = false, hasPosition = true, hasTarget = true))
        // Active guidance -> hide blue dot so native 3D triangle renders cleanly without lagging circle
        assertFalse(shouldShowBrowseCarMarker(navActive = true, hasPosition = true, hasTarget = true))
        // Missing fix or invalid target -> hide
        assertFalse(shouldShowBrowseCarMarker(navActive = false, hasPosition = false, hasTarget = true))
        assertFalse(shouldShowBrowseCarMarker(navActive = false, hasPosition = true, hasTarget = false))
    }
}
