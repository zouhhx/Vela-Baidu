package com.zouhu.speedlimit.diag

import android.Manifest
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.log.CameraTrace
import com.zouhu.speedlimit.data.map.baidu.BaiduMapSdk
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.service.ServiceStatusStore
import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.data.settings.SecretStore
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.ui.component.SlmDialog
import com.zouhu.speedlimit.ui.component.SlmSegmented
import com.zouhu.speedlimit.ui.component.SlmSwitch
import com.zouhu.speedlimit.ui.component.SlmToastHost
import com.zouhu.speedlimit.ui.component.SlmTopBar
import com.zouhu.speedlimit.ui.component.rememberSlmToastState
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.SpeedLimitMeterTheme
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_LOG_DISPLAY_LINES = 600
private const val MAX_LIVE_BUFFER_LINES = 400
private const val MAX_EXPORT_TRACE_CHARS = 200_000
private const val MAX_EXPORT_CRASH_CHARS = 100_000
private const val MAX_EXPORT_CAMERA_CHARS = 150_000
private val TAB_LABELS = listOf("日志", "实时")

class DiagFileProvider : FileProvider()

/**
 * Unified Diagnostics & Logs screen available in both debug and release builds
 * (reached via Settings -> About -> tap version 7 times -> 诊断与日志).
 *
 * Passively observes existing process flows (never opens a duplicate WebSocket or
 * GPS listener and never consumes extra Baidu quota), renders persisted trace logs
 * alongside a live event stream, and exports a single redacted troubleshooting bundle.
 */
class DiagActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighRefreshRate()

        val settingsRepo = AppGraph.settingsRepository(this)
        lifecycleScope.launch {
            settingsRepo.settings.collect { s ->
                if (s.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        setContent {
            val appearanceFlow = remember(settingsRepo) {
                settingsRepo.settings.map { it.appearanceMode }.distinctUntilChanged()
            }
            val appearanceMode by appearanceFlow.collectAsStateWithLifecycle(
                initialValue = settingsRepo.latest.appearanceMode,
            )
            val appDark = ThemePolicy.isAppDark(appearanceMode, isSystemInDarkTheme())
            LaunchedEffect(appDark) {
                window.setBackgroundDrawable(
                    ColorDrawable(if (appDark) 0xFF000000.toInt() else 0xFFF2F2F7.toInt()),
                )
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !appDark
                    isAppearanceLightNavigationBars = !appDark
                }
            }

            SpeedLimitMeterTheme(darkTheme = appDark) {
                DiagScreen(
                    onBack = { finish() },
                    onShareFile = ::shareReportFile,
                )
            }
        }
    }

    private fun shareReportFile(file: File): Boolean =
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.diag.fileprovider", file)
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Velora 诊断日志 (${BuildConfig.VERSION_NAME})")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "分享诊断日志",
                ),
            )
            true
        }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun requestHighRefreshRate() {
        window.decorView.post {
            val maxHz = windowManager.defaultDisplay.supportedModes.maxOfOrNull { it.refreshRate }
                ?: return@post
            if (maxHz > 60f) {
                window.attributes = window.attributes.apply { preferredRefreshRate = maxHz }
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
private fun DiagScreen(
    onBack: () -> Unit,
    onShareFile: (File) -> Boolean,
) {
    val context = LocalContext.current
    val colors = LocalSlmColors.current
    val scope = rememberCoroutineScope()
    val toast = rememberSlmToastState()

    val settingsRepo = remember(context) { AppGraph.settingsRepository(context) }
    val locationRepo = remember(context) { AppGraph.locationRepository(context) }
    val roadFlow = remember { AppGraph.providerFlow.flatMapLatest { it.observeRoadData() } }

    val settings by settingsRepo.settings.collectAsStateWithLifecycle(initialValue = settingsRepo.latest)
    val serviceStatus by ServiceStatusStore.state.collectAsStateWithLifecycle()
    val navRuntime by AppGraph.navRuntime.collectAsStateWithLifecycle()
    val locationStatus by locationRepo.status.collectAsStateWithLifecycle()
    val latestGps by locationRepo.latest.collectAsStateWithLifecycle()
    val latestRoad by roadFlow.collectAsStateWithLifecycle(initialValue = AppGraph.provider.observeRoadData().value)

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var includeExactLocation by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }

    val persistedLines = remember { mutableStateListOf<String>() }
    val liveLines = remember { mutableStateListOf<String>() }

    fun appendLine(target: MutableList<String>, line: String, cap: Int) {
        target.add(line)
        while (target.size > cap) {
            target.removeAt(0)
        }
    }

    fun nowClock(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    // Load persisted trace log on entry and append incoming trace events smoothly.
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            NavTrace.readTraceTail(context, maxChars = 60_000)
                .lines()
                .filter { it.isNotBlank() }
                .takeLast(MAX_LOG_DISPLAY_LINES)
        }
        persistedLines.clear()
        persistedLines.addAll(loaded)

        // Seed the Live tab with an immediate passive snapshot.
        val t0 = nowClock()
        appendLine(liveLines, "$t0 [ENGINE] passive observer attached", MAX_LIVE_BUFFER_LINES)
        appendLine(
            liveLines,
            "$t0 [INIT] version=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) " +
                "build=${BuildConfig.BUILD_TYPE} sdk=${Build.VERSION.SDK_INT}",
            MAX_LIVE_BUFFER_LINES,
        )
        appendLine(
            liveLines,
            DiagReportBuilder.formatLiveServiceLine(
                t0,
                BaiduMapSdk.available,
                AppGraph.isServiceActive,
                ServiceStatusStore.state.value,
            ),
            MAX_LIVE_BUFFER_LINES,
        )
        appendLine(
            liveLines,
            DiagReportBuilder.formatLiveKeyLine(t0, collectKeyPresence(context)),
            MAX_LIVE_BUFFER_LINES,
        )
        appendLine(
            liveLines,
            DiagReportBuilder.formatLiveSettingsLine(t0, settingsRepo.latest),
            MAX_LIVE_BUFFER_LINES,
        )
        appendLine(
            liveLines,
            DiagReportBuilder.formatLiveNavLine(t0, AppGraph.navRuntime.value),
            MAX_LIVE_BUFFER_LINES,
        )
        appendLine(
            liveLines,
            DiagReportBuilder.formatLiveLocationLine(t0, locationRepo.status.value, locationRepo.latest.value),
            MAX_LIVE_BUFFER_LINES,
        )
        appendLine(
            liveLines,
            DiagReportBuilder.formatLiveRoadLine(t0, AppGraph.provider.observeRoadData().value),
            MAX_LIVE_BUFFER_LINES,
        )

        NavTrace.liveEvents.collect { line ->
            appendLine(persistedLines, line, MAX_LOG_DISPLAY_LINES)
            appendLine(liveLines, line, MAX_LIVE_BUFFER_LINES)
        }
    }

    // Passive live observers for service, nav, location, and road state changes.
    LaunchedEffect(serviceStatus) {
        val line = DiagReportBuilder.formatLiveServiceLine(
            nowClock(),
            BaiduMapSdk.available,
            AppGraph.isServiceActive,
            serviceStatus,
        )
        if (liveLines.isNotEmpty() && liveLines.lastOrNull()?.substringAfter(" ") != line.substringAfter(" ")) {
            appendLine(liveLines, line, MAX_LIVE_BUFFER_LINES)
        }
    }

    LaunchedEffect(navRuntime) {
        val line = DiagReportBuilder.formatLiveNavLine(nowClock(), navRuntime)
        if (liveLines.isNotEmpty() && liveLines.lastOrNull()?.substringAfter(" ") != line.substringAfter(" ")) {
            appendLine(liveLines, line, MAX_LIVE_BUFFER_LINES)
        }
    }

    var lastLocPrintedAt by remember { mutableStateOf(0L) }
    var lastLocBody by remember { mutableStateOf("") }
    LaunchedEffect(locationStatus, latestGps) {
        val body = DiagReportBuilder.formatLiveLocationLine("", locationStatus, latestGps).trim()
        val now = System.currentTimeMillis()
        val statusChanged = body.substringBefore(" lat=") != lastLocBody.substringBefore(" lat=")
        if (liveLines.isNotEmpty() && body != lastLocBody && (statusChanged || now - lastLocPrintedAt >= 2_500L)) {
            lastLocBody = body
            lastLocPrintedAt = now
            appendLine(liveLines, "${nowClock()} $body", MAX_LIVE_BUFFER_LINES)
        }
    }

    var lastRoadBody by remember { mutableStateOf("") }
    LaunchedEffect(latestRoad) {
        val body = DiagReportBuilder.formatLiveRoadLine("", latestRoad).trim()
        if (liveLines.isNotEmpty() && body != lastRoadBody) {
            lastRoadBody = body
            appendLine(liveLines, "${nowClock()} $body", MAX_LIVE_BUFFER_LINES)
        }
    }

    val metrics = remember(BaiduMapSdk.available, serviceStatus, AppGraph.isServiceActive, navRuntime, locationStatus) {
        DiagReportBuilder.resolveSummaryMetrics(
            mapSdkReady = BaiduMapSdk.available,
            serviceStatus = serviceStatus,
            cruiseServiceActive = AppGraph.isServiceActive,
            navRuntime = navRuntime,
            locationStatus = locationStatus,
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            SlmTopBar(title = "诊断与日志", onBack = onBack)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = SlmSpace.screenH),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SummaryMetricsCard(metrics = metrics)

                SlmSegmented(
                    options = TAB_LABELS,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )

                val lines = if (selectedTab == 0) persistedLines else liveLines
                key(selectedTab) {
                    LogConsoleCard(
                        lines = lines,
                        emptyText = if (selectedTab == 0) "暂无持久化日志记录" else "等待实时状态事件…",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SlmSpace.screenH, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .widthIn(min = 84.dp)
                        .clip(SlmShapes.pill)
                        .background(colors.surface)
                        .border(0.5.dp, colors.hairline, SlmShapes.pill)
                        .slmPressable(
                            pressedScale = 0.96f,
                            role = Role.Button,
                            onClickLabel = "清空诊断日志",
                            onClick = { showClearDialog = true },
                        )
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "清空",
                        color = colors.text,
                        style = SlmTypography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(SlmShapes.pill)
                        .background(if (sharing) colors.accent.copy(alpha = 0.65f) else colors.accent)
                        .slmPressable(
                            enabled = !sharing,
                            pressedScale = 0.98f,
                            role = Role.Button,
                            onClickLabel = "分享完整诊断日志",
                            onClick = {
                                if (sharing) return@slmPressable
                                includeExactLocation = false
                                showShareDialog = true
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (sharing) "正在打包日志…" else "分享日志",
                        color = Color.White,
                        style = SlmTypography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (showShareDialog) {
            SlmDialog(
                title = "分享诊断日志",
                onDismiss = { showShareDialog = false },
                confirmLabel = "分享",
                onConfirm = {
                    val exportExact = includeExactLocation
                    showShareDialog = false
                    if (sharing) return@SlmDialog
                    sharing = true
                    val liveSnapshot = liveLines.toList()
                    scope.launch {
                        val reportFile = withContext(Dispatchers.IO) {
                            generateExportFile(
                                context = context,
                                settings = settings,
                                serviceStatus = serviceStatus,
                                navRuntime = navRuntime,
                                locationStatus = locationStatus,
                                latestGps = latestGps,
                                latestRoad = latestRoad,
                                liveSnapshot = liveSnapshot,
                                includeExactLocation = exportExact,
                            )
                        }
                        sharing = false
                        if (reportFile == null) {
                            toast.show("日志生成失败")
                        } else if (!onShareFile(reportFile)) {
                            toast.show("未找到可分享的应用")
                        }
                    }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "已自动擦除全部密钥；默认隐藏精确坐标与行车轨迹。",
                        color = colors.muted,
                        style = SlmTypography.bodyMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "包含精确轨迹（路测用）",
                            color = colors.text,
                            style = SlmTypography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                        )
                        SlmSwitch(
                            checked = includeExactLocation,
                            onCheckedChange = { includeExactLocation = it },
                        )
                    }
                }
            }
        }

        if (showClearDialog) {
            SlmDialog(
                title = "清空诊断日志？",
                onDismiss = { showClearDialog = false },
                confirmLabel = "清空",
                confirmDestructive = true,
                onConfirm = {
                    showClearDialog = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            NavTrace.clearPersistedLogs(context)
                            CameraTrace.clear()
                        }
                        persistedLines.clear()
                        liveLines.clear()
                        lastLocBody = ""
                        lastRoadBody = ""
                        toast.show("日志已清空")
                    }
                },
            ) {
                Text(
                    text = "将清除已保存的运行日志、崩溃记录与巡航采集记录，不影响设置与零百历史。",
                    color = colors.muted,
                    style = SlmTypography.bodyMedium,
                )
            }
        }

        SlmToastHost(toast, Modifier.statusBarsPadding())
    }
}

@Composable
private fun SummaryMetricsCard(metrics: List<DiagStatusMetric>) {
    val colors = LocalSlmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .slmFloatingCard(shape = SlmShapes.card, elevation = 6.dp)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        metrics.forEach { metric ->
            val valueColor = when (metric.tone) {
                DiagTone.ACCENT -> colors.accent
                DiagTone.NEUTRAL -> colors.text
                DiagTone.AMBER -> colors.amber
                DiagTone.RED -> colors.red
                DiagTone.MUTED -> colors.muted
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = metric.label,
                    color = colors.muted,
                    style = SlmTypography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metric.value,
                    color = valueColor,
                    style = SlmTypography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LogConsoleCard(
    lines: List<String>,
    emptyText: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val listState = rememberLazyListState()

    // Scroll to the newest line on first load or when the user is already near the bottom.
    LaunchedEffect(lines.size) {
        if (lines.isEmpty()) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        val nearBottom = lines.size <= 1 || lastVisible >= lines.size - 4
        if (nearBottom) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .clip(SlmShapes.card)
            .background(colors.surface)
            .border(0.5.dp, colors.hairline, SlmShapes.card),
    ) {
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = emptyText,
                    color = colors.muted,
                    style = SlmTypography.bodyMedium,
                )
            }
        } else {
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(lines) { line ->
                        Text(
                            text = line,
                            color = colors.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            lineHeight = 16.5.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun collectKeyPresence(context: android.content.Context): DiagKeyPresence {
    val stored = runCatching { SecretStore.get(context).current() }.getOrNull()
    val mapAk = stored?.mapAk?.ifBlank { BuildConfig.BAIDU_MAP_AK } ?: BuildConfig.BAIDU_MAP_AK
    val serverAk = stored?.serverAk?.ifBlank { BuildConfig.HORIZON_AK } ?: BuildConfig.HORIZON_AK
    val serverSk = stored?.serverSk?.ifBlank { BuildConfig.HORIZON_SK } ?: BuildConfig.HORIZON_SK
    val mimoKey = stored?.mimoKey?.ifBlank { BuildConfig.MIMO_API_KEY } ?: BuildConfig.MIMO_API_KEY
    return DiagKeyPresence(
        mapAkConfigured = mapAk.isNotBlank(),
        mapAkLength = mapAk.trim().length,
        serverAkConfigured = serverAk.isNotBlank(),
        serverAkLength = serverAk.trim().length,
        serverSkConfigured = serverSk.isNotBlank(),
        mimoKeyConfigured = mimoKey.isNotBlank(),
        mimoKeyLength = mimoKey.trim().length,
    )
}

private fun collectKnownSecrets(context: android.content.Context): List<String> {
    val stored = runCatching { SecretStore.get(context).current() }.getOrNull()
    return listOfNotNull(
        stored?.mapAk,
        stored?.serverAk,
        stored?.serverSk,
        stored?.mimoKey,
        BuildConfig.BAIDU_MAP_AK,
        BuildConfig.HORIZON_AK,
        BuildConfig.HORIZON_SK,
        BuildConfig.MIMO_API_KEY,
    ).map { it.trim() }.filter { it.length >= 6 }.distinct()
}

private fun generateExportFile(
    context: android.content.Context,
    settings: com.zouhu.speedlimit.data.settings.AppSettings,
    serviceStatus: com.zouhu.speedlimit.data.service.ServiceStatus,
    navRuntime: com.zouhu.speedlimit.di.NavRuntimeSnapshot,
    locationStatus: com.zouhu.speedlimit.data.location.LocationStatus,
    latestGps: com.zouhu.speedlimit.domain.model.GpsSample,
    latestRoad: com.zouhu.speedlimit.domain.model.RoadData,
    liveSnapshot: List<String>,
    includeExactLocation: Boolean = false,
): File? = runCatching {
    val dir = NavTrace.diagDir(context)
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val outFile = File(dir, "velora-diag-$stamp.txt")

    val fineGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    val coarseGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    val cameraFile = CameraTrace.currentFile() ?: File(dir, "camera-trace.jsonl")
    val cameraTail = NavTrace.readRotatedTail(cameraFile, MAX_EXPORT_CAMERA_CHARS)

    val report = DiagReportBuilder.buildReport(
        DiagReportInput(
            generatedAtText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date()),
            packageName = context.packageName,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            buildType = BuildConfig.BUILD_TYPE,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            fineLocationGranted = fineGranted,
            coarseLocationGranted = coarseGranted,
            crashHandlerArmed = NavTrace.armedReason,
            mapSdkReady = BaiduMapSdk.available,
            cruiseServiceActive = AppGraph.isServiceActive,
            serviceStatus = serviceStatus,
            navRuntime = navRuntime,
            keyPresence = collectKeyPresence(context),
            settings = settings,
            locationStatus = locationStatus,
            latestGps = latestGps,
            latestRoad = latestRoad,
            processExitsText = readHistoricalExits(context),
            crashLogText = NavTrace.readCrashTail(context, MAX_EXPORT_CRASH_CHARS),
            traceLogText = NavTrace.readTraceTail(context, MAX_EXPORT_TRACE_CHARS),
            cameraTraceTailText = cameraTail,
            liveLines = liveSnapshot,
            knownSecrets = collectKnownSecrets(context),
            includeExactLocation = includeExactLocation,
        ),
    )
    outFile.writeText(report)
    outFile
}.getOrNull()

private fun readHistoricalExits(context: android.content.Context): String {
    if (Build.VERSION.SDK_INT < 30) return "(requires Android 11+)"
    return runCatching {
        val am = context.getSystemService(ActivityManager::class.java)
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 20)
        if (exits.isEmpty()) return "(none)"
        buildString {
            val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
            exits.forEach { info ->
                appendLine(
                    "time=${fmt.format(Date(info.timestamp))} reason=${exitReasonName(info.reason)} " +
                        "status=${info.status} importance=${info.importance} " +
                        "desc=${SecretRedaction.redact(info.description)}",
                )
                runCatching {
                    info.traceInputStream?.use { input ->
                        val trace = input.readBytes().toString(Charsets.UTF_8)
                        if (trace.isNotBlank()) {
                            appendLine("--- trace ---")
                            appendLine(SecretRedaction.redact(trace.take(30_000)))
                        }
                    }
                }.onFailure { appendLine("trace unavailable: ${it.javaClass.simpleName}") }
                appendLine()
            }
        }.trimEnd()
    }.getOrElse { "(exit info unavailable: ${it.javaClass.simpleName})" }
}

private fun exitReasonName(reason: Int): String = when (reason) {
    ApplicationExitInfo.REASON_CRASH -> "CRASH"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
    ApplicationExitInfo.REASON_ANR -> "ANR"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
    ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
    ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE"
    else -> "OTHER($reason)"
}
