package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.data.location.LocationStatus
import com.zouhu.speedlimit.data.location.LocationTier
import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.service.ServiceStatus
import com.zouhu.speedlimit.data.settings.AppSettings
import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.di.NavRuntimeSnapshot
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.RoadData
import java.util.Locale
import kotlin.math.roundToInt

enum class DiagTone {
    ACCENT,
    NEUTRAL,
    AMBER,
    RED,
    MUTED,
}

data class DiagStatusMetric(
    val label: String,
    val value: String,
    val tone: DiagTone,
)

data class DiagKeyPresence(
    val mapAkConfigured: Boolean,
    val mapAkLength: Int,
    val serverAkConfigured: Boolean,
    val serverAkLength: Int,
    val serverSkConfigured: Boolean,
    val mimoKeyConfigured: Boolean,
    val mimoKeyLength: Int,
)

data class DiagReportInput(
    val generatedAtText: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val buildType: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val fineLocationGranted: Boolean,
    val coarseLocationGranted: Boolean,
    val crashHandlerArmed: String,
    val mapSdkReady: Boolean,
    val cruiseServiceActive: Boolean,
    val serviceStatus: ServiceStatus,
    val navRuntime: NavRuntimeSnapshot,
    val keyPresence: DiagKeyPresence,
    val settings: AppSettings,
    val locationStatus: LocationStatus,
    val latestGps: GpsSample,
    val latestRoad: RoadData,
    val processExitsText: String,
    val crashLogText: String,
    val traceLogText: String,
    val cameraTraceTailText: String,
    val liveLines: List<String>,
    val knownSecrets: Collection<String> = emptyList(),
)

/**
 * Pure formatting and redaction helpers for the unified Diagnostics & Logs screen
 * and its exported troubleshooting report.
 */
object DiagReportBuilder {

    fun resolveSummaryMetrics(
        mapSdkReady: Boolean,
        serviceStatus: ServiceStatus,
        cruiseServiceActive: Boolean,
        navRuntime: NavRuntimeSnapshot,
        locationStatus: LocationStatus,
    ): List<DiagStatusMetric> {
        val mapMetric = if (mapSdkReady) {
            DiagStatusMetric("百度", "就绪", DiagTone.ACCENT)
        } else {
            DiagStatusMetric("百度", "未就绪", DiagTone.RED)
        }

        val cruiseMetric = when {
            serviceStatus.horizon == ServiceHealth.ACTIVE -> DiagStatusMetric("巡航", "超视距", DiagTone.ACCENT)
            serviceStatus.cruise == ServiceHealth.ACTIVE -> DiagStatusMetric("巡航", "HTTP", DiagTone.ACCENT)
            serviceStatus.horizon == ServiceHealth.EXPIRED || serviceStatus.cruise == ServiceHealth.EXPIRED ->
                DiagStatusMetric("巡航", "已过期", DiagTone.AMBER)
            serviceStatus.horizon == ServiceHealth.QUOTA || serviceStatus.cruise == ServiceHealth.QUOTA ->
                DiagStatusMetric("巡航", "配额满", DiagTone.AMBER)
            serviceStatus.horizon == ServiceHealth.CONNECTING || serviceStatus.cruise == ServiceHealth.CONNECTING ->
                DiagStatusMetric("巡航", "连接中", DiagTone.ACCENT)
            serviceStatus.horizon == ServiceHealth.UNAVAILABLE || serviceStatus.cruise == ServiceHealth.UNAVAILABLE ->
                DiagStatusMetric("巡航", "异常", DiagTone.RED)
            cruiseServiceActive -> DiagStatusMetric("巡航", "运行", DiagTone.ACCENT)
            serviceStatus.horizon == ServiceHealth.UNCONFIGURED &&
                serviceStatus.cruise == ServiceHealth.UNCONFIGURED ->
                DiagStatusMetric("巡航", "未配置", DiagTone.MUTED)
            else -> DiagStatusMetric("巡航", "空闲", DiagTone.NEUTRAL)
        }

        val navMetric = when {
            navRuntime.guideActive -> DiagStatusMetric("导航", "引导中", DiagTone.ACCENT)
            navRuntime.planning -> DiagStatusMetric("导航", "算路中", DiagTone.ACCENT)
            else -> DiagStatusMetric("导航", "空闲", DiagTone.NEUTRAL)
        }

        val locMetric = when {
            locationStatus.hasPosition && locationStatus.accuracyM != null -> {
                val accText = "${locationStatus.accuracyM.roundToInt()}m"
                val tone = if (locationStatus.tier == LocationTier.GOOD) DiagTone.ACCENT else DiagTone.AMBER
                DiagStatusMetric("定位", accText, tone)
            }
            locationStatus.hasPosition -> DiagStatusMetric("定位", "粗略", DiagTone.AMBER)
            else -> DiagStatusMetric("定位", "无", DiagTone.MUTED)
        }

        return listOf(mapMetric, cruiseMetric, navMetric, locMetric)
    }

    fun formatLiveServiceLine(
        clockText: String,
        mapSdkReady: Boolean,
        cruiseServiceActive: Boolean,
        serviceStatus: ServiceStatus,
    ): String =
        "$clockText [SVC] mapSdk=$mapSdkReady fgs=$cruiseServiceActive " +
            "horizon=${serviceStatus.horizon} lamp=${serviceStatus.lamp} cruise=${serviceStatus.cruise}"

    fun formatLiveKeyLine(clockText: String, keys: DiagKeyPresence): String =
        "$clockText [KEYS] mapAk=${presenceLabel(keys.mapAkConfigured, keys.mapAkLength)} " +
            "serverAk=${presenceLabel(keys.serverAkConfigured, keys.serverAkLength)} " +
            "serverSk=${if (keys.serverSkConfigured) "set" else "empty"} " +
            "mimo=${presenceLabel(keys.mimoKeyConfigured, keys.mimoKeyLength)}"

    fun formatLiveSettingsLine(clockText: String, settings: AppSettings): String =
        "$clockText [CFG] appearance=${settings.appearanceMode} threshold=+${settings.thresholdPct}% " +
            "camHeight=${settings.navCameraHeight} tts=${settings.ttsEnabled}" +
            "(${settings.navVoiceSource}/${settings.baiduVoiceMode}/${settings.mimoVoice}) " +
            "keepOn=${settings.keepScreenOn} traffic=${settings.mapTrafficEnabled}"

    fun formatLiveNavLine(clockText: String, nav: NavRuntimeSnapshot): String =
        "$clockText [NAV] inited=${nav.naviInited} planning=${nav.planning} " +
            "active=${nav.guideActive} status=${nav.status}"

    fun formatLiveLocationLine(
        clockText: String,
        status: LocationStatus,
        sample: GpsSample,
    ): String {
        val lat = String.format(Locale.US, "%.5f", sample.latitude)
        val lng = String.format(Locale.US, "%.5f", sample.longitude)
        val spd = String.format(Locale.US, "%.1f", sample.speedKmh)
        val acc = status.accuracyM?.roundToInt()?.let { "${it}m" } ?: "none"
        val sats = if (sample.hasSatelliteCount) sample.satelliteCount.toString() else "na"
        return "$clockText [LOC] tier=${status.tier} pos=${status.hasPosition} " +
            "cruise=${status.cruiseData} speed=${status.speed} src=${status.source} " +
            "sats=$sats acc=$acc spd=${spd}kmh lat=$lat lng=$lng"
    }

    fun formatLiveRoadLine(clockText: String, road: RoadData): String {
        val dist = road.distanceToCameraM.roundToInt()
        val tl = road.trafficLight?.let { light ->
            val dirCount = light.directions.size.coerceAtLeast(if (light.phases.isNotEmpty()) 1 else 0)
            "${dirCount}dir@${light.distanceM.roundToInt()}m"
        } ?: "none"
        val interval = road.interval.phase.name
        val conf = String.format(Locale.US, "%.2f", road.confidence)
        return "$clockText [ROAD] valid=${road.isValid} roadLimit=${road.speedLimit} " +
            "camAhead=${road.cameraAhead} type=${road.cameraType} camLimit=${road.cameraSpeedLimit} " +
            "dist=${dist}m cams=${road.cameras.size} interval=$interval " +
            "intervalLimit=${road.intervalSpeedLimit} lights=$tl conf=$conf"
    }

    fun buildReport(input: DiagReportInput): String {
        val raw = buildString {
            appendLine("===== Velora Diagnostic Report =====")
            appendLine("time=${input.generatedAtText}")
            appendLine("package=${input.packageName} version=${input.versionName}(${input.versionCode}) build=${input.buildType}")
            appendLine("device=${input.device} android=${input.androidRelease} sdk=${input.sdkInt}")
            appendLine("perm fineLocation=${input.fineLocationGranted} coarseLocation=${input.coarseLocationGranted}")
            appendLine("crashHandler armed=${input.crashHandlerArmed}")
            appendLine()

            appendLine("===== Runtime Snapshot =====")
            appendLine(
                formatLiveServiceLine(
                    clockText = "NOW",
                    mapSdkReady = input.mapSdkReady,
                    cruiseServiceActive = input.cruiseServiceActive,
                    serviceStatus = input.serviceStatus,
                ),
            )
            appendLine(formatLiveKeyLine("NOW", input.keyPresence))
            appendLine(formatLiveSettingsLine("NOW", input.settings))
            appendLine(formatLiveNavLine("NOW", input.navRuntime))
            appendLine(formatLiveLocationLine("NOW", input.locationStatus, input.latestGps))
            appendLine(formatLiveRoadLine("NOW", input.latestRoad))
            appendLine()

            appendLine("===== Historical Process Exits =====")
            appendLine(input.processExitsText.ifBlank { "(none)" })
            appendLine()

            appendLine("===== Crash Log (crash.log) =====")
            appendLine(input.crashLogText.ifBlank { "(empty)" })
            appendLine()

            appendLine("===== Trace Log (nav-trace.log, tail) =====")
            appendLine(input.traceLogText.ifBlank { "(empty)" })
            appendLine()

            appendLine("===== Camera Trace (camera-trace.jsonl, tail) =====")
            appendLine(input.cameraTraceTailText.ifBlank { "(empty)" })
            appendLine()

            if (input.liveLines.isNotEmpty()) {
                appendLine("===== Live Diagnostic Buffer =====")
                input.liveLines.forEach { appendLine(it) }
            }
        }
        return SecretRedaction.redactWithKnownSecrets(raw, input.knownSecrets)
    }

    private fun presenceLabel(configured: Boolean, length: Int): String =
        if (configured) "set(len=$length)" else "empty"
}
