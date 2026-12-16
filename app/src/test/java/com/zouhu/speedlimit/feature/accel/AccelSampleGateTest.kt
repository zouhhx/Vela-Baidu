package com.zouhu.speedlimit.feature.accel

import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.LocationSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zero-to-100 GNSS/FUSED sample acceptance gate aligned with LocationQuality.canShowSpeed. */
class AccelSampleGateTest {

    private fun baseSample(
        source: LocationSource = LocationSource.GPS,
        hasFix: Boolean = true,
        hasSpeed: Boolean = true,
        elapsedRealtimeNanos: Long = 10_000_000_000L,
        timestampMs: Long = 1_700_000_000_000L,
        isMock: Boolean = false,
        hasAccuracy: Boolean = true,
        accuracyM: Float = 8f,
        hasSpeedAccuracy: Boolean = false,
        speedAccuracyMps: Float = 0f,
        hasSatelliteCount: Boolean = false,
        satelliteCount: Int = 0,
        speedFromGnss: Boolean = false,
    ) = GpsSample(
        latitude = 31.23,
        longitude = 121.47,
        speedMps = 12.5,
        accuracyM = accuracyM,
        timestampMs = timestampMs,
        hasFix = hasFix,
        hasSpeed = hasSpeed,
        hasAccuracy = hasAccuracy,
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        source = source,
        isMock = isMock,
        hasSpeedAccuracy = hasSpeedAccuracy,
        speedAccuracyMps = speedAccuracyMps,
        hasSatelliteCount = hasSatelliteCount,
        satelliteCount = satelliteCount,
        speedFromGnss = speedFromGnss,
    )

    @Test
    fun `accepts GPS fix with absent or sufficient satellite count`() {
        assertTrue(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = false)))
        assertTrue(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 4)))
        assertTrue(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 12)))
    }

    @Test
    fun `rejects GPS fix with fewer than four satellites`() {
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 3)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 0)))
    }

    @Test
    fun `accepts FUSED fix backed by platform GNSS satellite count without speedFromGnss`() {
        val fusedOutdoor = baseSample(
            source = LocationSource.FUSED,
            speedFromGnss = false,
            hasSatelliteCount = true,
            satelliteCount = 8,
        )
        assertTrue(isUsableAccelSample(fusedOutdoor))
    }

    @Test
    fun `accepts FUSED fix carrying borrowed GNSS speed and rejects weak satellite count`() {
        assertTrue(
            isUsableAccelSample(
                baseSample(
                    source = LocationSource.FUSED,
                    speedFromGnss = true,
                    hasSatelliteCount = false,
                ),
            ),
        )
        assertTrue(
            isUsableAccelSample(
                baseSample(
                    source = LocationSource.FUSED,
                    speedFromGnss = true,
                    hasSatelliteCount = true,
                    satelliteCount = 6,
                ),
            ),
        )
        assertFalse(
            isUsableAccelSample(
                baseSample(
                    source = LocationSource.FUSED,
                    speedFromGnss = true,
                    hasSatelliteCount = true,
                    satelliteCount = 2,
                ),
            ),
        )
    }

    @Test
    fun `rejects indoor unbacked FUSED, NETWORK, mock, and incomplete samples`() {
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.FUSED, speedFromGnss = false, hasSatelliteCount = false)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.FUSED, speedFromGnss = false, hasSatelliteCount = true, satelliteCount = 3)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.NETWORK, speedFromGnss = true, hasSatelliteCount = true, satelliteCount = 10)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.UNKNOWN, hasSatelliteCount = true, satelliteCount = 10)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, isMock = true)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasFix = false)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSpeed = false)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, elapsedRealtimeNanos = 0L)))
    }

    @Test
    fun `enforces horizontal accuracy, speed accuracy, and freshness identically to LocationQuality`() {
        // Missing / non-positive accuracy must be rejected (Q-28).
        assertFalse(isUsableAccelSample(baseSample(hasAccuracy = false, accuracyM = 0f)))
        assertFalse(isUsableAccelSample(baseSample(hasAccuracy = true, accuracyM = 0f)))

        // Without speed accuracy, horizontal fallback cutoff is 50 m.
        assertTrue(isUsableAccelSample(baseSample(accuracyM = 50f, hasSpeedAccuracy = false)))
        assertFalse(isUsableAccelSample(baseSample(accuracyM = 51f, hasSpeedAccuracy = false)))

        // With speed accuracy, GOOD horizontal accuracy (<= 100 m) + <= 2.5 m/s passes; > 2.5 m/s fails.
        assertTrue(
            isUsableAccelSample(
                baseSample(accuracyM = 80f, hasSpeedAccuracy = true, speedAccuracyMps = 2.5f),
            ),
        )
        assertFalse(
            isUsableAccelSample(
                baseSample(accuracyM = 12f, hasSpeedAccuracy = true, speedAccuracyMps = 2.6f),
            ),
        )
        assertFalse(
            isUsableAccelSample(
                baseSample(accuracyM = 101f, hasSpeedAccuracy = true, speedAccuracyMps = 1.0f),
            ),
        )

        // Freshness window matches LocationQuality.SPEED_MAX_AGE_MS (3 s).
        val freshSample = baseSample(elapsedRealtimeNanos = 10_000_000_000L)
        assertTrue(
            isUsableAccelSample(
                sample = freshSample,
                nowElapsedNanos = 13_000_000_000L,
                nowWallMs = freshSample.timestampMs + 3_000L,
            ),
        )
        assertFalse(
            isUsableAccelSample(
                sample = freshSample,
                nowElapsedNanos = 13_001_000_000L,
                nowWallMs = freshSample.timestampMs + 3_001L,
            ),
        )
    }

    @Test
    fun `accelerometer launch assist defaults to off to match PRD and Web`() {
        assertFalse(AccelAssistPolicy.DEFAULT_ASSIST_ENABLED)
        assertFalse(AccelUiState().assistEnabled)
    }
}
