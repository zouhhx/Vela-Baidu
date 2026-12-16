package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.data.location.LocationStatus
import com.zouhu.speedlimit.data.location.LocationTier
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.service.ServiceStatus
import com.zouhu.speedlimit.data.settings.AppSettings
import com.zouhu.speedlimit.di.NavRuntimeSnapshot
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.LocationSource
import com.zouhu.speedlimit.domain.model.RoadData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiagReportBuilderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `summary metrics map baidu sdk, cruise fallback, nav, and location tiers accurately`() {
        val horizonReady = DiagReportBuilder.resolveSummaryMetrics(
            mapSdkReady = true,
            serviceStatus = ServiceStatus(
                horizon = ServiceHealth.ACTIVE,
                lamp = ServiceHealth.ACTIVE,
                cruise = ServiceHealth.ACTIVE,
            ),
            cruiseServiceActive = true,
            navRuntime = NavRuntimeSnapshot(naviInited = true, guideActive = true, status = "引导中"),
            locationStatus = LocationStatus(
                tier = LocationTier.GOOD,
                hasPosition = true,
                cruiseData = true,
                speed = true,
                accuracyM = 15f,
                source = LocationSource.GPS,
            ),
        )
        assertEquals(listOf("百度", "巡航", "导航", "定位"), horizonReady.map { it.label })
        assertEquals(listOf("就绪", "超视距", "引导中", "15m"), horizonReady.map { it.value })
        assertTrue(horizonReady.all { it.tone == DiagTone.ACCENT })

        val httpFallback = DiagReportBuilder.resolveSummaryMetrics(
            mapSdkReady = true,
            serviceStatus = ServiceStatus(
                horizon = ServiceHealth.EXPIRED,
                lamp = ServiceHealth.EXPIRED,
                cruise = ServiceHealth.ACTIVE,
            ),
            cruiseServiceActive = true,
            navRuntime = NavRuntimeSnapshot(naviInited = true, planning = true),
            locationStatus = LocationStatus(
                tier = LocationTier.APPROXIMATE,
                hasPosition = true,
                accuracyM = 30f,
                source = LocationSource.NETWORK,
            ),
        )
        assertEquals("HTTP", httpFallback[1].value)
        assertEquals("算路中", httpFallback[2].value)
        assertEquals("30m", httpFallback[3].value)
        assertEquals(DiagTone.AMBER, httpFallback[3].tone)

        val unready = DiagReportBuilder.resolveSummaryMetrics(
            mapSdkReady = false,
            serviceStatus = ServiceStatus(
                horizon = ServiceHealth.EXPIRED,
                lamp = ServiceHealth.EXPIRED,
                cruise = ServiceHealth.EXPIRED,
            ),
            cruiseServiceActive = false,
            navRuntime = NavRuntimeSnapshot(),
            locationStatus = LocationStatus(),
        )
        assertEquals("未就绪", unready[0].value)
        assertEquals(DiagTone.RED, unready[0].tone)
        assertEquals("已过期", unready[1].value)
        assertEquals(DiagTone.AMBER, unready[1].tone)
        assertEquals("空闲", unready[2].value)
        assertEquals("无", unready[3].value)
    }

    @Test
    fun `diagnostic report contains all troubleshooting sections and never leaks secrets`() {
        val rawMapAk = "CUSTOM_TEST_MAP_AK_987654321"
        val rawServerAk = "CUSTOM_TEST_SRV_AK_123456789"
        val rawMimoKey = "sk-mimoSuperSecretKey999999"
        val rawPassword = "MyTopSecretPassword42"

        val report = DiagReportBuilder.buildReport(
            DiagReportInput(
                generatedAtText = "2026-12-13 20:10:00 +0800",
                packageName = "com.zouhu.speedlimit",
                versionName = "3.1.1",
                versionCode = 40,
                buildType = "release",
                device = "samsung SM-S9210",
                androidRelease = "16",
                sdkInt = 36,
                fineLocationGranted = true,
                coarseLocationGranted = true,
                crashHandlerArmed = "init",
                mapSdkReady = true,
                cruiseServiceActive = true,
                serviceStatus = ServiceStatus(
                    horizon = ServiceHealth.EXPIRED,
                    lamp = ServiceHealth.EXPIRED,
                    cruise = ServiceHealth.ACTIVE,
                ),
                navRuntime = NavRuntimeSnapshot(naviInited = true, guideActive = false, status = "空闲"),
                keyPresence = DiagKeyPresence(
                    mapAkConfigured = true,
                    mapAkLength = rawMapAk.length,
                    serverAkConfigured = true,
                    serverAkLength = rawServerAk.length,
                    serverSkConfigured = false,
                    mimoKeyConfigured = true,
                    mimoKeyLength = rawMimoKey.length,
                ),
                settings = AppSettings(
                    directAk = rawServerAk,
                    mapAk = rawMapAk,
                    mimoKey = rawMimoKey,
                    thresholdPct = 10,
                ),
                locationStatus = LocationStatus(
                    tier = LocationTier.GOOD,
                    hasPosition = true,
                    cruiseData = true,
                    speed = true,
                    accuracyM = 10f,
                    source = LocationSource.GPS,
                ),
                latestGps = GpsSample(
                    latitude = 32.12858,
                    longitude = 118.9274,
                    speedMps = 16.5,
                    accuracyM = 10f,
                    hasFix = true,
                    hasSpeed = true,
                    hasAccuracy = true,
                    satelliteCount = 11,
                    hasSatelliteCount = true,
                    source = LocationSource.GPS,
                ),
                latestRoad = RoadData(
                    speedLimit = 80,
                    cameraAhead = true,
                    cameraType = CameraType.SPEED,
                    cameraSpeedLimit = 60,
                    distanceToCameraM = 350.0,
                    confidence = 0.92,
                    isValid = true,
                ),
                processExitsText = "time=12-13 20:00:00 reason=EXIT_SELF status=10",
                crashLogText = "echoed secret $rawServerAk and password=$rawPassword",
                traceLogText = "12-13 20:05:00.000 [HTTP] url=https://x?ak=$rawMapAk Bearer $rawMimoKey\n" +
                    "12-13 20:05:01.000 [MAP] reset after nav applied=true zoom=17.0 target=latitude: 32.12858, longitude: 118.92740",
                cameraTraceTailText = "{\"v\":1,\"kind\":\"meta\",\"ts\":1000}\n" +
                    "{\"v\":1,\"kind\":\"gps\",\"lat\":32.12858,\"lng\":118.9274}\n" +
                    "{\"v\":1,\"kind\":\"camera_list\",\"req\":{\"origin\":\"118.9274,32.12858\",\"point_list\":\"118.9274,32.12858;118.9280,32.1290\"},\"resp\":{\"status\":0,\"routes\":[{\"camera_count\":2}]}}",
                liveLines = listOf(
                    "20:05:36.204 [ENGINE] passive observer attached",
                    "20:05:37.000 [LOC] tier=GOOD pos=true cruise=true speed=true src=GPS sats=11 acc=10m spd=59.4kmh lat=32.12858 lng=118.92740",
                ),
                knownSecrets = listOf(rawMapAk, rawServerAk, rawMimoKey),
            ),
        )

        assertTrue(report.contains("===== Velora Diagnostic Report ====="))
        assertTrue(report.contains("locationPrivacy=redacted"))
        assertTrue(report.contains("===== Runtime Snapshot ====="))
        assertTrue(report.contains("===== Historical Process Exits ====="))
        assertTrue(report.contains("===== Crash Log (crash.log) ====="))
        assertTrue(report.contains("===== Trace Log (nav-trace.log, tail) ====="))
        assertTrue(report.contains("===== Camera Trace (camera-trace.jsonl, tail) ====="))
        assertTrue(report.contains("===== Live Diagnostic Buffer ====="))
        assertTrue(report.contains("roadLimit=80"))
        assertTrue(report.contains("camLimit=60"))
        assertTrue(report.contains("horizon=EXPIRED"))
        assertTrue(report.contains("cruise=ACTIVE"))
        assertTrue(report.contains("summary lines=3 meta=1 gps=1 http=1 other=0 httpStatuses=0:1 cameras=2"))

        assertFalse("map AK leaked", report.contains(rawMapAk))
        assertFalse("server AK leaked", report.contains(rawServerAk))
        assertFalse("MiMo key leaked", report.contains(rawMimoKey))
        assertFalse("password leaked", report.contains(rawPassword))
        assertFalse("exact latitude leaked by default", report.contains("32.12858"))
        assertFalse("exact longitude leaked by default", report.contains("118.9274"))
        assertFalse("raw point_list leaked by default", report.contains("point_list"))
    }

    @Test
    fun `diagnostic report preserves trajectory when opt-in enabled while still scrubbing secrets`() {
        val rawServerAk = "CUSTOM_OPTIN_SRV_AK_55555"
        val report = DiagReportBuilder.buildReport(
            DiagReportInput(
                generatedAtText = "2026-12-16 12:00:00 +0800",
                packageName = "com.zouhu.speedlimit",
                versionName = "3.1.2",
                versionCode = 41,
                buildType = "release",
                device = "samsung SM-S9210",
                androidRelease = "16",
                sdkInt = 36,
                fineLocationGranted = true,
                coarseLocationGranted = true,
                crashHandlerArmed = "init",
                mapSdkReady = true,
                cruiseServiceActive = true,
                serviceStatus = ServiceStatus(),
                navRuntime = NavRuntimeSnapshot(),
                keyPresence = DiagKeyPresence(true, 10, true, 10, false, true, 10),
                settings = AppSettings(),
                locationStatus = LocationStatus(tier = LocationTier.GOOD, hasPosition = true),
                latestGps = GpsSample(latitude = 32.12858, longitude = 118.9274, hasFix = true),
                latestRoad = RoadData(),
                processExitsText = "",
                crashLogText = "secret=$rawServerAk",
                traceLogText = "12-16 12:00:00.000 [MAP] reset target=latitude: 32.12858, longitude: 118.92740",
                cameraTraceTailText = "{\"v\":1,\"kind\":\"gps\",\"lat\":32.12858,\"lng\":118.9274}",
                liveLines = emptyList(),
                knownSecrets = listOf(rawServerAk),
                includeExactLocation = true,
            ),
        )

        assertTrue(report.contains("locationPrivacy=exact"))
        assertTrue(report.contains("lat=32.12858 lng=118.92740"))
        assertTrue(report.contains("\"kind\":\"gps\""))
        assertFalse("server AK leaked in opt-in report", report.contains(rawServerAk))
    }

    @Test
    fun `nav trace rotation caps file size and stitches rotated tail cleanly`() {
        val dir = tempFolder.newFolder("diag")
        val logFile = File(dir, "nav-trace.log")
        val rotatedFile = File(dir, "nav-trace.log.1")

        NavTrace.appendWithRotation(logFile, "line-1\n", maxBytes = 20L)
        NavTrace.appendWithRotation(logFile, "line-2-padding-long\n", maxBytes = 20L)
        assertFalse(rotatedFile.exists())

        // Next write exceeds 20 bytes and triggers rotation.
        NavTrace.appendWithRotation(logFile, "line-3-after-rotate\n", maxBytes = 20L)
        assertTrue(rotatedFile.exists())
        assertTrue(rotatedFile.readText().contains("line-1"))
        assertEquals("line-3-after-rotate\n", logFile.readText())

        val stitched = NavTrace.readRotatedTail(logFile, maxChars = 100)
        assertTrue(stitched.contains("line-1"))
        assertTrue(stitched.contains("line-3-after-rotate"))
    }
}
