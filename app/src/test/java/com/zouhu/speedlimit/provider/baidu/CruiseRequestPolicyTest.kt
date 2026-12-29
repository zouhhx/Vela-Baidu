package com.zouhu.speedlimit.provider.baidu

import com.zouhu.speedlimit.domain.model.GpsSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quota guard and telemetry formatting for the HTTP cruise API; no Android, no network. */
class CruiseRequestPolicyTest {

    private val t0 = 1_000_000L

    private fun gps(
        speedKmh: Double = 0.0,
        lat: Double = 32.0,
        lng: Double = 118.0,
        bearingDeg: Double = 0.0,
        hasBearing: Boolean = false,
    ) = GpsSample(
        latitude = lat,
        longitude = lng,
        speedMps = speedKmh / 3.6,
        bearingDeg = bearingDeg,
        hasFix = true,
        hasSpeed = true,
        hasBearing = hasBearing,
    )

    @Test
    fun `first request is allowed, uses detection, and logs reason first`() {
        val policy = CruiseRequestPolicy()
        val d = policy.shouldRequest(t0, gps(), hasValidRoadData = false)
        assertTrue(d.request)
        assertTrue(d.detection)
        assertEquals("first", d.reason)
    }

    @Test
    fun `stationary with valid data waits for movement and 60s cadence`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(), false).request)

        val tenSeconds = policy.shouldRequest(t0 + 10_000, gps(), true)
        assertFalse(tenSeconds.request)

        // 20 m is below the 25 m threshold even after 60 s.
        val twentyMetres = policy.shouldRequest(t0 + 65_000, gps(lat = 32.00018), true)
        assertFalse(twentyMetres.request)

        // ~33 m after 30 s is still blocked by the 60 s moving interval.
        val movedEarly = policy.shouldRequest(t0 + 30_000, gps(lat = 32.00030), true)
        assertFalse(movedEarly.request)

        // ~33 m after 60 s is allowed with reason "moved".
        val moved = policy.shouldRequest(t0 + 60_000, gps(lat = 32.00030), true)
        assertTrue(moved.request)
        assertEquals("moved", moved.reason)
    }

    @Test
    fun `moving is rate limited to sixty seconds on normal city roads`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(speedKmh = 30.0), false).request)
        assertFalse(policy.shouldRequest(t0 + 30_000, gps(speedKmh = 30.0), true).request)
        assertFalse(policy.shouldRequest(t0 + 59_000, gps(speedKmh = 30.0), true).request)
        val afterSixty = policy.shouldRequest(t0 + 60_000, gps(speedKmh = 30.0), true)
        assertTrue(afterSixty.request)
        assertEquals("interval", afterSixty.reason)
    }

    @Test
    fun `no valid data retries after ninety seconds while stationary`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(), false).request)
        assertFalse(policy.shouldRequest(t0 + 30_000, gps(), false).request)
        assertFalse(policy.shouldRequest(t0 + 89_000, gps(), false).request)
        val retry = policy.shouldRequest(t0 + 90_000, gps(), false)
        assertTrue(retry.request)
        assertEquals("retry", retry.reason)
    }

    @Test
    fun `status 302 blocks for fifteen minutes`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(), false).request)
        assertTrue(policy.onResponse(t0, 302))

        assertFalse(policy.shouldRequest(t0 + 60_000, gps(lat = 32.1), false).request)
        assertFalse(policy.shouldRequest(t0 + 14 * 60_000, gps(lat = 32.1), false).request)
        assertTrue(policy.shouldRequest(t0 + 15 * 60_000 + 1, gps(lat = 32.1), false).request)
    }

    @Test
    fun `status 0 counts as success and detection resumes after two minutes`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(speedKmh = 40.0), false).request)
        assertFalse(policy.onResponse(t0, 0))

        // Normal 60s refresh stays on refresh endpoint (detection = false).
        val afterSixty = policy.shouldRequest(t0 + 61_000, gps(speedKmh = 40.0), true)
        assertTrue(afterSixty.request)
        assertFalse(afterSixty.detection)

        // Without another status=0 success, > 120s resumes detection.
        val afterTwoMin = policy.shouldRequest(t0 + 122_000, gps(speedKmh = 40.0), true)
        assertTrue(afterTwoMin.request)
        assertTrue(afterTwoMin.detection)
    }

    @Test
    fun `movement without doppler speed is still rate limited to sixty seconds`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(speedKmh = 0.0, lat = 32.0), false).request)
        // Moved > 25 m in 30 s without Doppler speed (e.g. FUSED fix with speed = 0).
        assertFalse(policy.shouldRequest(t0 + 30_000, gps(speedKmh = 0.0, lat = 32.001), true).request)
        assertTrue(policy.shouldRequest(t0 + 60_000, gps(speedKmh = 0.0, lat = 32.001), true).request)
    }

    @Test
    fun `high-speed driving triggers early refresh once 30s and 800m elapsed`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(speedKmh = 100.0, lat = 32.0000), false).request)

        // ~900 m north (~0.0081 deg lat) after only 20 s -> still blocked by 30 s floor.
        assertFalse(policy.shouldRequest(t0 + 20_000, gps(speedKmh = 100.0, lat = 32.0081), true).request)

        // Only ~500 m north (~0.0045 deg lat) after 35 s -> still waits for 60 s or 800 m.
        assertFalse(policy.shouldRequest(t0 + 35_000, gps(speedKmh = 100.0, lat = 32.0045), true).request)

        // ~900 m north after 31 s -> early distance refresh allowed!
        val early = policy.shouldRequest(t0 + 31_000, gps(speedKmh = 100.0, lat = 32.0081), true)
        assertTrue(early.request)
        assertEquals("distance", early.reason)
    }

    @Test
    fun `turning onto a new road in cruise triggers early refresh once 15s, 80m and 50 deg met`() {
        val policy = CruiseRequestPolicy()
        assertTrue(
            policy.shouldRequest(
                t0,
                gps(speedKmh = 30.0, lat = 32.0000, bearingDeg = 90.0, hasBearing = true),
                hasValidRoadData = false,
            ).request,
        )

        // Too soon (10 s) even with 85-deg turn and ~100 m travel -> blocked.
        assertFalse(
            policy.shouldRequest(
                t0 + 10_000,
                gps(speedKmh = 30.0, lat = 32.0009, bearingDeg = 5.0, hasBearing = true),
                hasValidRoadData = true,
            ).request,
        )

        // Gentle curve (45 deg < 50 deg) after 16 s and ~100 m -> stays on normal 60 s cadence.
        assertFalse(
            policy.shouldRequest(
                t0 + 16_000,
                gps(speedKmh = 30.0, lat = 32.0009, bearingDeg = 45.0, hasBearing = true),
                hasValidRoadData = true,
            ).request,
        )

        // Clear turn (85 deg) after 16 s but only ~55 m travel (< 80 m) -> blocked.
        assertFalse(
            policy.shouldRequest(
                t0 + 16_000,
                gps(speedKmh = 30.0, lat = 32.0005, bearingDeg = 5.0, hasBearing = true),
                hasValidRoadData = true,
            ).request,
        )

        // Clear turn (85 deg) after 16 s and ~100 m travel -> early turn refresh allowed.
        val decision = policy.shouldRequest(
            t0 + 16_000,
            gps(speedKmh = 30.0, lat = 32.0009, bearingDeg = 5.0, hasBearing = true),
            hasValidRoadData = true,
        )
        assertTrue(decision.request)
        assertEquals("turn", decision.reason)
    }

    @Test
    fun `active navigation disables turn-triggered early refresh while keeping distance and interval`() {
        val policy = CruiseRequestPolicy()
        assertTrue(
            policy.shouldRequest(
                t0,
                gps(speedKmh = 35.0, lat = 32.0000, bearingDeg = 90.0, hasBearing = true),
                hasValidRoadData = false,
                navActive = true,
            ).request,
        )

        // 85-deg turn after 20 s and ~110 m during active navigation -> suppressed!
        assertFalse(
            policy.shouldRequest(
                t0 + 20_000,
                gps(speedKmh = 35.0, lat = 32.0010, bearingDeg = 5.0, hasBearing = true),
                hasValidRoadData = true,
                navActive = true,
            ).request,
        )

        // 850 m after 32 s during active navigation -> distance refresh still works.
        val dist = policy.shouldRequest(
            t0 + 32_000,
            gps(speedKmh = 95.0, lat = 32.0080, bearingDeg = 5.0, hasBearing = true),
            hasValidRoadData = true,
            navActive = true,
        )
        assertTrue(dist.request)
        assertEquals("distance", dist.reason)
    }

    @Test
    fun `forty minute mixed city drive stays well below 60 requests`() {
        val policy = CruiseRequestPolicy()
        var lat = 31.3000
        var requests = 0
        // Simulate 40 minutes at 2s polling: alternating 45 km/h straight cruising with periodic turns.
        for (sec in 0..2400 step 2) {
            val now = t0 + sec * 1_000L
            // 45 km/h = 12.5 m/s -> 25 m every 2 s (~0.000225 deg lat)
            lat += 0.000225
            val bearing = if ((sec / 120) % 2 == 0) 0.0 else 90.0
            val d = policy.shouldRequest(
                nowMs = now,
                sample = gps(speedKmh = 45.0, lat = lat, bearingDeg = bearing, hasBearing = true),
                hasValidRoadData = requests > 0,
                navActive = false,
            )
            if (d.request) {
                requests++
                policy.onResponse(now, 0)
            }
        }
        assertTrue("expected 35..55 requests in 40min city drive, got $requests", requests in 35..55)
    }

    @Test
    fun `formatCruiseRequestTrace formats redacted telemetry without coordinates`() {
        val firstLine = formatCruiseRequestTrace(
            detection = true,
            reason = "first",
            navActive = false,
            elapsedMs = 0L,
            distanceM = 0.0,
            speedKmh = 0.0,
            sessionCount = 1,
            sessionElapsedMs = 0L,
            status = "0",
        )
        assertEquals(
            "req ep=det reason=first nav=false gapS=0.0 distM=0 spd=0kmh count=1 rate=- status=0",
            firstLine,
        )

        val laterLine = formatCruiseRequestTrace(
            detection = false,
            reason = "distance",
            navActive = true,
            elapsedMs = 36_200L,
            distanceM = 842.7,
            speedKmh = 84.3,
            sessionCount = 15,
            sessionElapsedMs = 10 * 60_000L,
            status = "0",
        )
        assertEquals(
            "req ep=ref reason=distance nav=true gapS=36.2 distM=842 spd=84kmh count=15 rate=1.50/m status=0",
            laterLine,
        )
    }
}
