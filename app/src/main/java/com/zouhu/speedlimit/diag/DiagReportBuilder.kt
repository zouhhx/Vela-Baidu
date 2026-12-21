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
    /** False by default so shared reports omit exact GPS coordinates and driving trajectories. */
    val includeExactLocation: Boolean = false,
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
            "keepOn=${settings.keepScreenOn} traffic=${settings.mapTrafficEnabled} style=${settings.mapStyle}"

    fun formatLiveNavLine(clockText: String, nav: NavRuntimeSnapshot): String =
        "$clockText [NAV] inited=${nav.naviInited} planning=${nav.planning} " +
            "active=${nav.guideActive} status=${nav.status}"

    fun formatLiveLocationLine(
        clockText: String,
        status: LocationStatus,
        sample: GpsSample,
        redactLocation: Boolean = false,
    ): String {
        val lat = if (redactLocation) "***" else String.format(Locale.US, "%.5f", sample.latitude)
        val lng = if (redactLocation) "***" else String.format(Locale.US, "%.5f", sample.longitude)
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

    private val latLngKvPattern = Regex("\\b(lat|lng|latitude|longitude)=-?\\d+(?:\\.\\d+)?")
    private val targetLatLngObjectPattern = Regex(
        "target=latitude:\\s*-?\\d+(?:\\.\\d+)?,\\s*longitude:\\s*-?\\d+(?:\\.\\d+)?",
        RegexOption.IGNORE_CASE,
    )
    private val targetPairPattern = Regex("target=-?\\d+(?:\\.\\d+)?,-?\\d+(?:\\.\\d+)?")
    private val jsonCoordNumberPattern = Regex(
        "(\"(?:lat|lng|latitude|longitude)\"\\s*:\\s*)-?\\d+(?:\\.\\d+)?",
        RegexOption.IGNORE_CASE,
    )
    private val jsonCoordStringPattern = Regex(
        "(\"(?:origin|point_list|position)\"\\s*:\\s*\")[^\"]*(\")",
        RegexOption.IGNORE_CASE,
    )
    private val cameraTraceKindPattern = Regex("\"kind\"\\s*:\\s*\"([^\"]+)\"")
    private val cameraTraceStatusPattern = Regex("\"status\"\\s*:\\s*(-?\\d+)")
    private val cameraTraceCountPattern = Regex("\"camera_count\"\\s*:\\s*(\\d+)")

    /** Scrubs exact coordinate tokens from trace and live buffer text when exporting privately. */
    fun redactLocationText(text: String): String {
        if (text.isBlank()) return text
        var safe = targetLatLngObjectPattern.replace(text, "target=***")
        safe = targetPairPattern.replace(safe, "target=***")
        safe = latLngKvPattern.replace(safe, "$1=***")
        safe = jsonCoordNumberPattern.replace(safe, "$1\"***\"")
        safe = jsonCoordStringPattern.replace(safe, "$1***$2")
        return safe
    }

    /**
     * Produces a coordinate-free summary of `camera-trace.jsonl` so normal shared reports keep
     * HTTP/camera diagnostics without leaking full driving trajectories or raw `point_list`.
     */
    fun summarizeCameraTrace(cameraTraceTailText: String): String {
        if (cameraTraceTailText.isBlank()) return "(empty)"
        var totalLines = 0
        var metaCount = 0
        var gpsCount = 0
        var httpCount = 0
        var otherCount = 0
        var totalCameras = 0
        val statusCounts = linkedMapOf<Int, Int>()
        cameraTraceTailText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            totalLines++
            when (cameraTraceKindPattern.find(line)?.groupValues?.getOrNull(1)) {
                "meta" -> metaCount++
                "gps" -> gpsCount++
                "camera_list" -> {
                    httpCount++
                    cameraTraceStatusPattern.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { st ->
                        statusCounts[st] = (statusCounts[st] ?: 0) + 1
                    }
                    cameraTraceCountPattern.findAll(line).forEach { m ->
                        totalCameras += m.groupValues[1].toIntOrNull() ?: 0
                    }
                }
                else -> otherCount++
            }
        }
        val statusText = if (statusCounts.isEmpty()) {
            "none"
        } else {
            statusCounts.entries.joinToString(",") { "${it.key}:${it.value}" }
        }
        return buildString {
            appendLine("(trajectory redacted by default; enable \"包含精确轨迹\" to export raw camera-trace.jsonl)")
            append(
                "summary lines=$totalLines meta=$metaCount gps=$gpsCount http=$httpCount other=$otherCount " +
                    "httpStatuses=$statusText cameras=$totalCameras",
            )
        }
    }

    fun buildReport(input: DiagReportInput): String {
        val redactLoc = !input.includeExactLocation
        val traceSection = input.traceLogText.ifBlank { "(empty)" }.let {
            if (redactLoc) redactLocationText(it) else it
        }
        val cameraSection = if (redactLoc) {
            summarizeCameraTrace(input.cameraTraceTailText)
        } else {
            input.cameraTraceTailText.ifBlank { "(empty)" }
        }
        val raw = buildString {
            appendLine("===== Velora Diagnostic Report =====")
            appendLine("time=${input.generatedAtText}")
            appendLine("package=${input.packageName} version=${input.versionName}(${input.versionCode}) build=${input.buildType}")
            appendLine("device=${input.device} android=${input.androidRelease} sdk=${input.sdkInt}")
            appendLine("perm fineLocation=${input.fineLocationGranted} coarseLocation=${input.coarseLocationGranted}")
            appendLine("crashHandler armed=${input.crashHandlerArmed}")
            appendLine("locationPrivacy=${if (redactLoc) "redacted" else "exact"}")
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
            appendLine(formatLiveLocationLine("NOW", input.locationStatus, input.latestGps, redactLocation = redactLoc))
            appendLine(formatLiveRoadLine("NOW", input.latestRoad))
            appendLine()

            appendLine("===== Historical Process Exits =====")
            appendLine(input.processExitsText.ifBlank { "(none)" })
            appendLine()

            appendLine("===== Crash Log (crash.log) =====")
            appendLine(input.crashLogText.ifBlank { "(empty)" })
            appendLine()

            appendLine("===== Trace Log (nav-trace.log, tail) =====")
            appendLine(traceSection)
            appendLine()

            appendLine("===== Camera Trace (camera-trace.jsonl, tail) =====")
            appendLine(cameraSection)
            appendLine()

            if (input.liveLines.isNotEmpty()) {
                appendLine("===== Live Diagnostic Buffer =====")
                input.liveLines.forEach { line ->
                    appendLine(if (redactLoc) redactLocationText(line) else line)
                }
            }
        }
        return SecretRedaction.redactWithKnownSecrets(raw, input.knownSecrets)
    }

    private fun presenceLabel(configured: Boolean, length: Int): String =
        if (configured) "set(len=$length)" else "empty"
}
