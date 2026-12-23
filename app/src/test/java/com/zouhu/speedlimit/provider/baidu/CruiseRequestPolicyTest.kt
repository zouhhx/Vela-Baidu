package com.zouhu.speedlimit.provider.baidu

import com.zouhu.speedlimit.domain.model.GpsSample
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Q-24-ish quota guard for the HTTP cruise API; no Android, no network. */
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
    fun `first request is allowed and uses detection`() {
        val policy = CruiseRequestPolicy()
        val d = policy.shouldRequest(t0, gps(), hasValidRoadData = false)
        assertTrue(d.request)
        assertTrue(d.detection)
    }

    @Test
    fun `stationary with valid data waits for movement`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(), false).request)

        val tenSeconds = policy.shouldRequest(t0 + 10_000, gps(), true)
        assertFalse(tenSeconds.request)

        // 20 m is below the 25 m threshold.
        val twentyMetres = policy.shouldRequest(t0 + 20_000, gps(lat = 32.00018), true)
        assertFalse(twentyMetres.request)

        // ~33 m is enough even while stationary.
        val moved = policy.shouldRequest(t0 + 30_000, gps(lat = 32.00030), true)
        assertTrue(moved.request)
    }

    @Test
    fun `moving is rate limited to thirty seconds`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(speedKmh = 30.0), false).request)
        assertFalse(policy.shouldRequest(t0 + 10_000, gps(speedKmh = 30.0), true).request)
        assertTrue(policy.shouldRequest(t0 + 31_000, gps(speedKmh = 30.0), true).request)
    }

    @Test
    fun `no valid data retries after thirty seconds while stationary`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(), false).request)
        assertFalse(policy.shouldRequest(t0 + 10_000, gps(), false).request)
        assertTrue(policy.shouldRequest(t0 + 31_000, gps(), false).request)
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
    fun `status 0 counts as success and detection resumes after a minute`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(), false).request)
        assertFalse(policy.onResponse(t0, 0))

        val afterThirty = policy.shouldRequest(t0 + 31_000, gps(), false)
        assertTrue(afterThirty.request)
        assertFalse(afterThirty.detection)

        val afterSixty = policy.shouldRequest(t0 + 62_000, gps(lat = 32.1), false)
        assertTrue(afterSixty.request)
        assertTrue(afterSixty.detection)
    }

    @Test
    fun `movement without doppler speed is still rate limited to thirty seconds`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(speedKmh = 0.0, lat = 32.0), false).request)
        // Moved > 25 m in 5 s without Doppler speed (e.g. FUSED fix with speed = 0).
        assertFalse(policy.shouldRequest(t0 + 5_000, gps(speedKmh = 0.0, lat = 32.001), true).request)
        assertTrue(policy.shouldRequest(t0 + 30_000, gps(speedKmh = 0.0, lat = 32.001), true).request)
    }

    @Test
    fun `high-speed driving triggers early refresh once 15s and 350m elapsed`() {
        val policy = CruiseRequestPolicy()
        assertTrue(policy.shouldRequest(t0, gps(speedKmh = 80.0, lat = 32.0000), false).request)

        // ~400 m north (~0.0036 deg lat) after only 10 s -> still blocked by 15 s floor.
        assertFalse(policy.shouldRequest(t0 + 10_000, gps(speedKmh = 80.0, lat = 32.0036), true).request)

        // Only ~200 m north (~0.0018 deg lat) after 20 s -> still waits for 30 s or 350 m.
        assertFalse(policy.shouldRequest(t0 + 20_000, gps(speedKmh = 80.0, lat = 32.0018), true).request)

        // ~400 m north after 16 s -> early refresh allowed!
        assertTrue(policy.shouldRequest(t0 + 16_000, gps(speedKmh = 80.0, lat = 32.0036), true).request)
    }

    @Test
    fun `turning onto a new road triggers early refresh once 8s, 40m and 45 deg met`() {
        val policy = CruiseRequestPolicy()
        assertTrue(
            policy.shouldRequest(
                t0,
                gps(speedKmh = 25.0, lat = 32.0000, bearingDeg = 90.0, hasBearing = true),
                hasValidRoadData = false,
            ).request,
        )

        // Too soon (5 s) even with 90-deg turn and 60 m travel -> blocked.
        assertFalse(
            policy.shouldRequest(
                t0 + 5_000,
                gps(speedKmh = 25.0, lat = 32.00055, bearingDeg = 5.0, hasBearing = true),
                hasValidRoadData = true,
            ).request,
        )

        // Gentle curve (25 deg) after 10 s and 60 m -> stays on normal 30 s cadence.
        assertFalse(
            policy.shouldRequest(
                t0 + 10_000,
                gps(speedKmh = 25.0, lat = 32.00055, bearingDeg = 65.0, hasBearing = true),
                hasValidRoadData = true,
            ).request,
        )

        // Clear turn (85 deg) after 10 s but only ~20 m travel -> blocked.
        assertFalse(
            policy.shouldRequest(
                t0 + 10_000,
                gps(speedKmh = 25.0, lat = 32.00018, bearingDeg = 5.0, hasBearing = true),
                hasValidRoadData = true,
            ).request,
        )

        // Clear turn (85 deg) after 10 s and ~60 m travel -> early turn refresh allowed.
        val decision = policy.shouldRequest(
            t0 + 10_000,
            gps(speedKmh = 25.0, lat = 32.00055, bearingDeg = 5.0, hasBearing = true),
            hasValidRoadData = true,
        )
        assertTrue(decision.request)
    }
}
