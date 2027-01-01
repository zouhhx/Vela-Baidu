package com.zouhu.speedlimit.ui.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.baidu.mapapi.map.BaiduMap
import com.baidu.mapapi.map.BitmapDescriptorFactory
import com.baidu.mapapi.map.LogoPosition
import com.baidu.mapapi.map.MapStatus
import com.baidu.mapapi.map.MapStatusUpdateFactory
import com.baidu.mapapi.model.LatLngBounds
import com.baidu.mapapi.map.Marker
import com.baidu.mapapi.map.MarkerOptions
import com.baidu.mapapi.map.Polyline
import com.baidu.mapapi.map.PolylineOptions
import com.baidu.mapapi.map.TextureMapView
import com.baidu.mapapi.map.UiSettings
import com.baidu.mapapi.model.LatLng
import com.baidu.platform.comapi.map.MapStatus as NativeMapStatus
import com.zouhu.speedlimit.data.map.baidu.BaiduMapSdk
import com.zouhu.speedlimit.data.map.baidu.BaiduMapStyle
import com.zouhu.speedlimit.data.map.baidu.BaiduMapStyleFiles
import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.map.baidu.MapImageCache
import com.zouhu.speedlimit.data.nav.MapSceneController
import com.zouhu.speedlimit.data.nav.NavCameraConfig
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.TrafficLightInfo
import com.zouhu.speedlimit.ui.component.MapBackdrop
import com.zouhu.speedlimit.ui.component.MiniLimitSign
import com.zouhu.speedlimit.ui.component.SettingsButton
import com.zouhu.speedlimit.ui.component.TrafficLightCapsule
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.LocalSlmDarkTheme
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmFloatingCard
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

// Unified zoom for both the home corner mini-map and the expanded full-screen browse map:
// TextureMapView stays at 1:1 full size and transitions via pure GPU translation + curtain
// reveal, so expanding/collapsing triggers zero LOD tile switches and zero label re-layout.
internal const val MAP_DEFAULT_ZOOM = 16.8f
/** Restore duration when collapsing back to home after the user panned/zoomed/rotated the map. */
private const val MAP_CAMERA_RESTORE_MS = 480
private const val MAP_RECENTER_ANIM_MS = 450
/** Symmetric 2D <-> 3D inverse-trajectory glide duration for navigation overview. */
private const val NAV_OVERVIEW_ANIM_MS = 480
private val NavOverviewEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
/** Preview before the route arrives: roughly "city block" level, not Baidu's default. */
private const val PREVIEW_IDLE_ZOOM = 13f
/** Drag beyond this many pixels before we decide the engine is ignoring pans. */
private const val PAN_SLOP_PX = 12f
/** How long the guidance map stays where the user dragged it before gliding back. */
private const val NAV_DRAG_RECENTER_MS = 6_000L
/** Safety cap on a single-event pan step in degrees (prevents 3D horizon blow-up). */
private const val MAX_PAN_STEP_DEG = 0.25

/**
 * Decides whether collapsing from expanded browse map back to home requires a camera restore.
 * Returns false when the user did not pan/zoom/tilt/rotate away so normal expand/collapse runs
 * with zero Baidu camera calls and zero GL redraws.
 */
internal fun shouldRestoreHomeCamera(
    currentZoom: Float,
    currentOverlook: Float,
    currentRotate: Float,
    distanceFromCarM: Double?,
    targetZoom: Float = MAP_DEFAULT_ZOOM,
): Boolean {
    if (abs(currentZoom - targetZoom) > 0.08f) return true
    if (abs(currentOverlook) > 0.5f) return true
    val normRotate = (((currentRotate % 360f) + 540f) % 360f) - 180f
    if (abs(normRotate) > 1.0f) return true
    if (distanceFromCarM != null && distanceFromCarM > 25.0) return true
    return false
}

/**
 * Locks live-traffic layer toggling across both expand and collapse transitions so neither
 * Frame 0 triggers a mid-animation Baidu GL redraw:
 * - preview map always disables traffic;
 * - expanded settled map applies the user's [trafficEnabled] preference;
 * - home settled map disables traffic;
 * - mid-transition keeps [lastApplied] unchanged until settled.
 */
internal fun resolveDesiredTraffic(
    trafficEnabled: Boolean,
    mapSettled: Boolean,
    homeSettled: Boolean,
    preview: Boolean,
    lastApplied: Boolean?,
): Boolean = when {
    preview -> false
    mapSettled -> trafficEnabled
    homeSettled -> false
    else -> lastApplied ?: false
}

@Composable
fun MapLayer(
    ak: String,
    latitude: Double,
    longitude: Double,
    hasPosition: Boolean,
    showStatic: Boolean,
    loadStatic: Boolean,
    homeSettled: Boolean = false,
    /**
     * Continuous camera follow. False for a coarse (network) fix: a Wi-Fi position can
     * jump by hundreds of metres between updates, and chasing it looks like a broken map.
     */
    follow: Boolean = false,
    /** Horizontal accuracy, used to size the stationary poor-GPS deadband. */
    accuracyM: Float = 0f,
    /** True when live GNSS speed confirms the vehicle is moving. */
    moving: Boolean = false,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    preview: Boolean = false,
    resetKey: Int = 0,
    navActive: Boolean = false,
    /** True while the navi HUD is showing the whole-route overview (VA-F08). */
    navFullView: Boolean = false,
    /** Persisted navigation camera height mode ("auto" | "high" | "standard" | "close"). */
    navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    /** Live dual close-up target zoom provider used when [navCameraHeight] is [NavCameraConfig.MODE_AUTO]. */
    activeNavAutoZoom: () -> Float = { NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE },
    /** Invoked once the 3D glide-in animation finishes when exiting overview. */
    onFinishExitFullView: () -> Unit = {},
    /** Invoked immediately when the user touches/pans/pinches the map during guidance. */
    onNavUserGesture: () -> Unit = {},
    /** Whether the Baidu base map should render in dark theme (theme 21) vs day (theme 1). */
    darkMap: Boolean = LocalSlmDarkTheme.current,
    /** Base map visual style: "vela" (offline minimalist .sty) | "standard" (Baidu default). */
    mapStyle: String = BaiduMapStyle.STYLE_CUSTOM,
    /** Live traffic overlay for the expanded browse map; always off on the home corner map. */
    trafficEnabled: Boolean = false,
    recenterKey: Int = 0,
    recenterZoomReset: Boolean = true,
    /** Incremented by the nav HUD's conditional recenter button to return smoothly to car-follow. */
    navRecenterKey: Int = 0,
    /** Emits true while the user has panned/pinched away from nav car-follow (outside overview). */
    onNavBrowseChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val liveMap = BaiduMapSdk.available
    // The static-image fallback only exists for builds without the Android map AK/SDK.
    val canLoadStatic = !liveMap && ak.isNotBlank() && hasPosition
    val centerLat = remember(loadStatic, canLoadStatic) { latitude }
    val centerLng = remember(loadStatic, canLoadStatic) { longitude }
    val cacheKey = remember(ak, centerLat, centerLng) {
        "$ak:${(centerLat * 200).roundToInt()}:${(centerLng * 200).roundToInt()}"
    }
    var image by remember(cacheKey) { mutableStateOf(MapImageCache.get(cacheKey)) }

    LaunchedEffect(cacheKey, canLoadStatic, loadStatic) {
        if (!canLoadStatic || !loadStatic || image != null) return@LaunchedEffect
        // Legacy fallback only: prefetch while expanding, display after it settles.
        val loaded = withContext(Dispatchers.IO) {
            try {
                val (bdLat, bdLng) = CoordUtil.wgs84ToBd09(centerLat, centerLng)
                val url = "https://api.map.baidu.com/staticimage/v2?ak=$ak" +
                    "&center=$bdLng,$bdLat&zoom=16&width=1024&height=1024" +
                    "&markers=$bdLng,$bdLat&markerStyles=l,A"
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                try {
                    val code = connection.responseCode
                    if (code != HttpURLConnection.HTTP_OK) {
                        Log.w("MapScreen", "Static map HTTP failure code=$code")
                        NavTrace.log("MAP_STATIC", "http_error code=$code")
                        null
                    } else {
                        val contentType = connection.contentType.orEmpty()
                        val decoded = connection.inputStream.use { BitmapFactory.decodeStream(it) }
                        if (decoded == null) {
                            // Baidu returns HTTP 200 JSON/text when AK is invalid or quota is exceeded.
                            Log.w("MapScreen", "Static map decode failed (possible AK/quota error) contentType=$contentType")
                            NavTrace.log("MAP_STATIC", "ak_or_decode_error contentType=$contentType")
                        }
                        decoded
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: UnknownHostException) {
                Log.w("MapScreen", "Static map unreachable (no network): ${e.message}")
                NavTrace.log("MAP_STATIC", "no_network")
                null
            } catch (e: SocketTimeoutException) {
                Log.w("MapScreen", "Static map timed out: ${e.message}")
                NavTrace.log("MAP_STATIC", "timeout")
                null
            } catch (e: IOException) {
                Log.w("MapScreen", "Static map network I/O error: ${e.javaClass.simpleName}: ${e.message}")
                NavTrace.log("MAP_STATIC", "io_error=${e.javaClass.simpleName}")
                null
            } catch (e: Exception) {
                Log.w("MapScreen", "Static map unexpected error: ${e.javaClass.simpleName}: ${e.message}")
                NavTrace.log("MAP_STATIC", "error=${e.javaClass.simpleName}")
                null
            }
        }
        if (loaded != null) {
            MapImageCache.put(cacheKey, loaded)
            image = loaded
        }
    }

    val fallbackImage = if (!liveMap && showStatic) image else null
    var mapVisible by remember { mutableStateOf(false) }
    val revealAlpha by animateFloatAsState(
        targetValue = if (mapVisible) 1f else 0f,
        animationSpec = tween(280),
        label = "mapRevealAlpha",
    )

    Box(modifier.fillMaxSize().background(colors.mapBg)) {
        if (liveMap) {
            LiveBaiduMap(
                latitude = latitude,
                longitude = longitude,
                hasPosition = hasPosition,
                follow = follow,
                accuracyM = accuracyM,
                moving = moving,
                interactive = showStatic,
                detail = loadStatic,
                homeSettled = homeSettled,
                mapAlpha = if (mapVisible) revealAlpha else 0.001f,
                onRevealed = { mapVisible = true },
                route = route,
                fitRoute = fitRoute,
                preview = preview,
                resetKey = resetKey,
                navActive = navActive,
                navFullView = navFullView,
                navCameraHeight = navCameraHeight,
                activeNavAutoZoom = activeNavAutoZoom,
                onFinishExitFullView = onFinishExitFullView,
                onNavUserGesture = onNavUserGesture,
                darkMap = darkMap,
                mapStyle = mapStyle,
                trafficEnabled = trafficEnabled,
                recenterKey = recenterKey,
                recenterZoomReset = recenterZoomReset,
                navRecenterKey = navRecenterKey,
                onNavBrowseChanged = onNavBrowseChanged,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Crossfade(
                targetState = fallbackImage,
                animationSpec = tween(280),
                label = "mapImage",
            ) { bitmap ->
                MapVisual(bitmap, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun MapVisual(bitmap: Bitmap?, modifier: Modifier = Modifier) {
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = "当前地点地图",
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        MapBackdrop(modifier)
    }
}

@Composable
private fun LiveBaiduMap(
    latitude: Double,
    longitude: Double,
    hasPosition: Boolean,
    follow: Boolean,
    accuracyM: Float,
    moving: Boolean = false,
    interactive: Boolean,
    detail: Boolean,
    homeSettled: Boolean,
    mapAlpha: Float,
    onRevealed: () -> Unit,
    route: List<NavPoint> = emptyList(),
    fitRoute: Boolean = false,
    preview: Boolean = false,
    resetKey: Int = 0,
    navActive: Boolean = false,
    navFullView: Boolean = false,
    navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    activeNavAutoZoom: () -> Float = { NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE },
    onFinishExitFullView: () -> Unit = {},
    onNavUserGesture: () -> Unit = {},
    darkMap: Boolean = false,
    mapStyle: String = BaiduMapStyle.STYLE_CUSTOM,
    trafficEnabled: Boolean = false,
    recenterKey: Int = 0,
    recenterZoomReset: Boolean = true,
    navRecenterKey: Int = 0,
    onNavBrowseChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalSlmColors.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reducedMotion = rememberReducedMotion()
    val reducedMotionNow by rememberUpdatedState(reducedMotion)
    val currentOnRevealed by rememberUpdatedState(onRevealed)
    val currentOnFinishExitFullView by rememberUpdatedState(onFinishExitFullView)
    val currentOnNavUserGesture by rememberUpdatedState(onNavUserGesture)
    val currentOnNavBrowseChanged by rememberUpdatedState(onNavBrowseChanged)
    val fullViewNow by rememberUpdatedState(navFullView)
    val navCameraHeightNow by rememberUpdatedState(navCameraHeight)
    val activeNavAutoZoomNow by rememberUpdatedState(activeNavAutoZoom)
    val navActiveNow by rememberUpdatedState(navActive)
    val followNow by rememberUpdatedState(follow)
    val movingNow by rememberUpdatedState(moving)
    val accuracyMNow by rememberUpdatedState(accuracyM)
    val fitRouteNow by rememberUpdatedState(fitRoute)
    val detailNow by rememberUpdatedState(detail)
    val previewNow by rememberUpdatedState(preview)
    val darkMapNow by rememberUpdatedState(darkMap)
    val mapStyleNow by rememberUpdatedState(mapStyle)
    val trafficEnabledNow by rememberUpdatedState(trafficEnabled)
    val routeNow by rememberUpdatedState(route)
    val latNow by rememberUpdatedState(latitude)
    val lngNow by rememberUpdatedState(longitude)
    val markerIcon = remember(colors.mint) {
        BitmapDescriptorFactory.fromBitmap(locationDot(context, colors.mint.toArgb()))
    }
    val endMarkerIcon = remember(colors.red) {
        BitmapDescriptorFactory.fromBitmap(destinationDot(context, colors.red.toArgb()))
    }
    val mapHolder = remember { arrayOfNulls<TextureMapView>(1) }
    val markerHolder = remember { arrayOfNulls<Marker>(1) }
    val endMarkerHolder = remember { arrayOfNulls<Marker>(1) }
    val routeHolder = remember { arrayOfNulls<Polyline>(1) }
    val routeWidth = remember { (5f * context.resources.displayMetrics.density).coerceAtLeast(4f) }
    val firstFrameSeen = remember { AtomicBoolean(false) }
    val cameraMoving = remember { AtomicBoolean(false) }
    val gesturesOn = remember { booleanArrayOf(true) }
    // Navigation-only manual pan & overview state (see dispatchTouchEvent).
    val navNow = remember { booleanArrayOf(false) }
    val fullViewFlag = remember { booleanArrayOf(false) }
    val dragGen = remember { intArrayOf(0) }
    val dragX = remember { floatArrayOf(0f) }
    val dragY = remember { floatArrayOf(0f) }
    val activePointerId = remember { intArrayOf(MotionEvent.INVALID_POINTER_ID) }
    val multiTouchActive = remember { booleanArrayOf(false) }
    val selfPan = remember { booleanArrayOf(false) }
    val navBrowseUnlocked = remember { booleanArrayOf(false) }
    val lastReportedDetached = remember { booleanArrayOf(false) }
    val downTarget = remember { arrayOfNulls<LatLng>(1) }
    val savedDrivingStatus = remember { arrayOfNulls<MapStatus>(1) }
    val savedNativeDrivingStatus = remember { arrayOfNulls<NativeMapStatus>(1) }
    val gpsAtOverviewEnter = remember { arrayOfNulls<LatLng>(1) }
    val gpsAtBrowseUnlock = remember { arrayOfNulls<LatLng>(1) }
    val prevNavFullView = remember { booleanArrayOf(false) }
    val overviewGliding = remember { booleanArrayOf(false) }
    val lastInteractiveApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastTrafficApplied = remember { arrayOfNulls<Boolean>(1) }
    val lastAppliedDarkMap = remember { arrayOfNulls<Boolean>(1) }
    val lastAppliedStyleSig = remember { arrayOfNulls<String>(1) }
    val lastMarkerTarget = remember { arrayOfNulls<LatLng>(1) }
    val lastCameraTarget = remember { arrayOfNulls<LatLng>(1) }
    val markerSmoother = remember { BrowseCarMarkerSmoother() }
    val cameraFollower = remember { BrowseMapCameraFollower() }
    var followWakeTick by remember { mutableIntStateOf(0) }
    val lastRouteRendered = remember { arrayOfNulls<List<NavPoint>>(1) }
    fun setNavBrowseUnlocked(unlocked: Boolean) {
        navBrowseUnlocked[0] = unlocked
        val detached = unlocked && navNow[0] && !fullViewFlag[0]
        if (lastReportedDetached[0] != detached) {
            lastReportedDetached[0] = detached
            currentOnNavBrowseChanged(detached)
        }
    }
    fun captureDrivingCamera(view: TextureMapView?) {
        val mapView = view ?: return
        if (!navActiveNow) return
        if (!NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = fullViewFlag[0],
                wasDetached = navBrowseUnlocked[0],
                isGliding = overviewGliding[0],
                hasExistingSnapshot = savedNativeDrivingStatus[0] != null,
            )
        ) {
            return
        }
        mapView.map.mapStatus?.let { cur ->
            if (cur.overlook < -10f && cur.zoom >= 15f) {
                savedDrivingStatus[0] = cur
            }
        }
        mapView.map.mapTextureView?.controller?.mapStatus?.let { ns ->
            if (ns.overlooking < -10.0 && ns.level >= 15f) {
                savedNativeDrivingStatus[0] = NativeMapStatus(ns)
            }
        }
    }
    var autoNavRecenterTick by remember { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val active = remember { booleanArrayOf(true) }
    var firstFrame by remember { mutableStateOf(false) }
    var mapViewReady by remember { mutableStateOf(false) }
    var hostStarted by remember {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var revealStarted by remember { mutableStateOf(false) }
    var initialCameraSet by remember { mutableStateOf(false) }
    var zoomTransitionInitialized by remember { mutableStateOf(false) }
    var mapSize by remember { mutableStateOf(IntSize.Zero) }
    // The map view is created once and kept for the whole composition. AndroidView's
    // onRelease and the composition's onDispose can both run on teardown; this flag
    // makes the native pause/destroy idempotent instead of tearing down the shared
    // Baidu engine twice.
    val createdView = remember { arrayOfNulls<TextureMapView>(1) }
    val mapDestroyed = remember { AtomicBoolean(false) }
    fun clearBrowseMarker() {
        markerHolder[0]?.remove()
        markerHolder[0] = null
        lastMarkerTarget[0] = null
        markerSmoother.reset()
    }

    fun applyBrowseMarkerPosition(view: TextureMapView, pos: MarkerGeoPoint) {
        val ll = LatLng(pos.lat, pos.lng)
        val existing = markerHolder[0]
        if (existing == null) {
            markerHolder[0] = view.map.addOverlay(
                MarkerOptions()
                    .position(ll)
                    .icon(markerIcon)
                    .anchor(0.5f, 0.5f)
                    .zIndex(10)
                    .flat(true),
            ) as? Marker
            lastMarkerTarget[0] = ll
        } else if (lastMarkerTarget[0] != ll) {
            existing.position = ll
            lastMarkerTarget[0] = ll
        }
    }

    fun applyBrowseCameraCenter(view: TextureMapView, pos: MarkerGeoPoint) {
        val ll = LatLng(pos.lat, pos.lng)
        if (lastCameraTarget[0] == ll) return
        val ctrl = view.map.mapTextureView?.controller
        val nativeStatus = ctrl?.mapStatus
        if (ctrl != null && nativeStatus != null) {
            val mc = runCatching { com.baidu.mapapi.model.CoordUtil.ll2mc(ll) }.getOrNull()
            if (mc != null) {
                val next = NativeMapStatus(nativeStatus).apply {
                    centerPtX = mc.longitudeE6
                    centerPtY = mc.latitudeE6
                    hasAnimation = 0
                    animationTime = 0
                }
                if (runCatching { ctrl.setMapStatus(next, false) }.isSuccess) {
                    lastCameraTarget[0] = ll
                    return
                }
            }
        }
        if (runCatching { view.map.setMapStatus(MapStatusUpdateFactory.newLatLng(ll)) }.isSuccess) {
            lastCameraTarget[0] = ll
        }
    }

    fun syncBrowseCamera(
        view: TextureMapView,
        markerPos: MarkerGeoPoint,
        nowMs: Long,
        markerHardSnapped: Boolean,
    ) {
        if (!initialCameraSet || fitRouteNow || previewNow || navActiveNow) return
        val camPos = cameraFollower.step(
            markerPos = markerPos,
            nowMs = nowMs,
            follow = followNow,
            moving = movingNow,
            accuracyM = accuracyMNow,
            reducedMotion = reducedMotionNow,
            markerHardSnapped = markerHardSnapped,
            actualMapCenter = {
                view.map.mapStatus?.target?.let { MarkerGeoPoint(it.latitude, it.longitude) }
            },
        )
        if (camPos != null) {
            applyBrowseCameraCenter(view, camPos)
        }
    }

    fun destroyMapOnce(view: TextureMapView) {
        if (mapDestroyed.compareAndSet(false, true)) {
            // VA-M02 evidence: one create/destroy pair per view id, no double teardown.
            NavTrace.log("MAPVIEW", "destroy id=${System.identityHashCode(view)}")
            runCatching {
                clearBrowseMarker()
                cameraFollower.reset()
                lastCameraTarget[0] = null
                endMarkerHolder[0]?.remove()
                endMarkerHolder[0] = null
                view.onPause()
                view.onDestroy()
            }
            runCatching { markerIcon.recycle() }
            runCatching { endMarkerIcon.recycle() }
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // Pause/resume TextureMapView on ON_STOP/ON_START rather than ON_PAUSE/ON_RESUME:
                // Baidu's GLTextureView.onPause() blocks the main thread on GLThreadShareLock.LOCK.wait()
                // until the GL thread finishes its frame, which used to stall startActivity(SettingsActivity)
                // before the new Activity could even launch.
                Lifecycle.Event.ON_START -> {
                    hostStarted = true
                    mapHolder[0]?.onResume()
                }
                Lifecycle.Event.ON_STOP -> {
                    hostStarted = false
                    markerSmoother.onPaused()
                    cameraFollower.onPaused()
                    lastCameraTarget[0] = null
                    mapHolder[0]?.onPause()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            hostStarted = false
            active[0] = false
            dragGen[0]++
            mainHandler.removeCallbacksAndMessages(null)
            mapHolder[0]?.let { destroyMapOnce(it) }
            mapHolder[0] = null
            createdView[0] = null
        }
    }

    // Display-only smoothing for the cruise/browse blue-dot marker AND co-locked browse camera
    // follow (shared by the home corner mini-map and expanded browse map). Interpolated points
    // stay strictly inside LiveBaiduMap and never feed back into location/speed-limit/camera/
    // lane/route logic or active navigation.
    val browseMarkerTarget = remember(hasPosition, navActive, latitude, longitude) {
        if (navActive || !hasPosition) null else mapTarget(latitude, longitude)
    }
    val browseMarkerActive = shouldShowBrowseCarMarker(
        navActive = navActive,
        hasPosition = hasPosition,
        hasTarget = browseMarkerTarget != null,
    )
    LaunchedEffect(
        mapViewReady,
        browseMarkerActive,
        hostStarted,
        reducedMotion,
        browseMarkerTarget,
        follow,
        initialCameraSet,
        followWakeTick,
    ) {
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = browseMarkerTarget
        if (!browseMarkerActive || target == null) {
            clearBrowseMarker()
            if (navActive) {
                cameraFollower.reset()
                lastCameraTarget[0] = null
            }
            return@LaunchedEffect
        }
        if (!hostStarted) {
            markerSmoother.onPaused()
            cameraFollower.onPaused()
            lastCameraTarget[0] = null
            return@LaunchedEffect
        }
        val nowMs = SystemClock.elapsedRealtime()
        val initialPos = markerSmoother.onNewTarget(
            target = MarkerGeoPoint(target.latitude, target.longitude),
            nowMs = nowMs,
            reducedMotion = reducedMotion,
        )
        applyBrowseMarkerPosition(view, initialPos)
        syncBrowseCamera(
            view = view,
            markerPos = initialPos,
            nowMs = nowMs,
            markerHardSnapped = markerSmoother.lastTargetHardSnapped,
        )
        while (markerSmoother.isAnimating || cameraFollower.isAnimating) {
            withFrameNanos {
                val frameMs = SystemClock.elapsedRealtime()
                val nextPos = markerSmoother.sampleAt(frameMs) ?: markerSmoother.currentPosition
                if (nextPos != null) {
                    applyBrowseMarkerPosition(view, nextPos)
                    syncBrowseCamera(
                        view = view,
                        markerPos = nextPos,
                        nowMs = frameMs,
                        markerHardSnapped = false,
                    )
                }
            }
        }
    }

    // Neutral loading surface until the map has both a first frame and a GPS fix,
    // then crossfade cleanly into view without waiting on a GL snapshot readback.
    LaunchedEffect(firstFrame, hasPosition) {
        if (firstFrame && hasPosition && !revealStarted) {
            revealStarted = true
            currentOnRevealed()
        }
    }

    // Do not keep the map hidden forever if the SDK never reports a first frame.
    LaunchedEffect(Unit) {
        delay(3_000)
        firstFrame = true
    }

    // First fix: park the camera at the unified browse zoom while the map is still hidden.
    LaunchedEffect(mapViewReady, hasPosition, navActive) {
        if (!hasPosition || initialCameraSet || fitRoute || preview || navActive) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = mapTarget(latitude, longitude) ?: return@LaunchedEffect
        view.map.setMapStatus(
            MapStatusUpdateFactory.newLatLngZoom(target, MAP_DEFAULT_ZOOM),
        )
        lastCameraTarget[0] = target
        cameraFollower.onExternalCameraReset(MarkerGeoPoint(target.latitude, target.longitude))
        initialCameraSet = true
    }

    // Unified zoom expand/collapse:
    // - Expanding performs ZERO camera calls so TextureMapView never switches LOD or reloads labels.
    // - Collapsing skips camera animation entirely when the user did not pan/zoom/tilt/rotate away,
    //   and restores cleanly in a single animation only when the browse camera is dirty.
    LaunchedEffect(detail) {
        if (!zoomTransitionInitialized) {
            zoomTransitionInitialized = true
            return@LaunchedEffect
        }
        if (detail || fitRoute || preview || navActive || !initialCameraSet) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val status = view.map.mapStatus
        val target = markerSmoother.currentPosition?.let { LatLng(it.lat, it.lng) }
            ?: mapTarget(latitude, longitude)
        val distM = if (target != null && status?.target != null) {
            BaiduMappers.haversine(
                status.target.latitude,
                status.target.longitude,
                target.latitude,
                target.longitude,
            )
        } else {
            null
        }
        val needsRestore = status == null || shouldRestoreHomeCamera(
            currentZoom = status.zoom,
            currentOverlook = status.overlook,
            currentRotate = status.rotate,
            distanceFromCarM = distM,
        )
        val nowMs = SystemClock.elapsedRealtime()
        if (!needsRestore) {
            if (cameraFollower.onCollapseToHome(nowMs, animatedRestore = false, durationMs = 0)) {
                lastCameraTarget[0] = null
                followWakeTick += 1
            }
            return@LaunchedEffect
        }
        cameraFollower.onCollapseToHome(nowMs, animatedRestore = true, durationMs = MAP_CAMERA_RESTORE_MS)
        lastCameraTarget[0] = null
        val builder = MapStatus.Builder()
            .zoom(MAP_DEFAULT_ZOOM)
            .overlook(0f)
            .rotate(0f)
        if (target != null) builder.target(target)
        view.map.animateMapStatus(
            MapStatusUpdateFactory.newMapStatus(builder.build()),
            MAP_CAMERA_RESTORE_MS,
        )
        delay(MAP_CAMERA_RESTORE_MS.toLong())
        if (cameraFollower.onProgrammaticAnimCompleted()) {
            lastCameraTarget[0] = null
            followWakeTick += 1
        }
    }

    // Route preview fit.
    //
    // This used to run inside AndroidView.update, which executes *before* the frame's
    // layout: it read the previous (taller) viewport, and the same frame then added the
    // route cards and shrank the map. The resulting zoom was too high, so the first
    // route was cropped top and bottom; switching routes re-fit against a settled
    // viewport and looked correct. Fit here instead, keyed on the *measured* size, with
    // a short debounce so a size change restarts the effect rather than fitting twice.
    LaunchedEffect(route, fitRoute, preview, mapSize, firstFrame) {
        if (!firstFrame || mapSize.width == 0 || mapSize.height == 0) return@LaunchedEffect
        val pts = route.map { LatLng(it.lat, it.lng) }.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
        }
        if (!fitRoute || pts.size < 2) {
            // Preview opens before the route exists: park on the car. Without this the
            // map shows Baidu's default centre (Beijing) until the first fit.
            if (preview) {
                val idleView = mapHolder[0]
                val target = mapTarget(latitude, longitude)
                if (idleView != null && target != null) {
                    runCatching {
                        idleView.map.setMapStatus(
                            MapStatusUpdateFactory.newLatLngZoom(target, PREVIEW_IDLE_ZOOM),
                        )
                    }
                }
            }
            if (fitRoute) NavTrace.log("FIT", "skip invalid points=${pts.size}/${route.size}")
            return@LaunchedEffect
        }
        // Debounce: layout settles a frame or two after the cards appear.
        delay(60)
        val view = mapHolder[0] ?: return@LaunchedEffect
        runCatching {
            val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
            // `newLatLngBounds(bounds, w, h)` fits the bounds into a w x h *pixel rect*
            // (there is no padding overload in 9.0.2). Pass the measured size minus a
            // visual margin.
            val margin = (28 * context.resources.displayMetrics.density).toInt()
            val fitW = (mapSize.width - margin * 2).coerceAtLeast(1)
            val fitH = (mapSize.height - margin * 2).coerceAtLeast(1)
            val applied = view.map.setMapStatus(
                MapStatusUpdateFactory.newLatLngBounds(bounds, fitW, fitH),
            )
            NavTrace.log(
                "FIT",
                "points=${pts.size}/${route.size} view=${mapSize.width}x${mapSize.height} " +
                    "fit=${fitW}x${fitH} applied=$applied zoom=${view.map.mapStatus?.zoom}",
            )
        }.onFailure {
            NavTrace.log("FIT", "failed ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    // P5 completeness: stop any in-flight cruise animation before the navi engine takes over,
    // without touching the camera when idle. Calling public BaiduMap.setMapStatus unconditionally
    // after manager.onCreate() fights the SDK's initial 3D setup and zeroes Baidu's native yOffset.
    LaunchedEffect(navActive) {
        if (!navActive) {
            dragGen[0]++
            navNow[0] = false
            setNavBrowseUnlocked(false)
            gpsAtBrowseUnlock[0] = null
            selfPan[0] = false
            multiTouchActive[0] = false
            activePointerId[0] = MotionEvent.INVALID_POINTER_ID
            return@LaunchedEffect
        }
        if (!cameraMoving.get()) {
            NavTrace.log("CAM", "handover to sdk, idle (no app camera write)")
            return@LaunchedEffect
        }
        val view = mapHolder[0] ?: return@LaunchedEffect
        runCatching {
            val ctrl = view.map.mapTextureView?.controller
            val nativeStatus = ctrl?.mapStatus
            if (ctrl != null && nativeStatus != null) {
                ctrl.setMapStatus(nativeStatus, false)
                NavTrace.log("CAM", "handover to sdk, stopped in-flight anim via native controller")
            }
        }
    }

    // Read-only diagnostic check after guidance settles. Do NOT call newLatLngZoom(17.5f)
    // here: writing a flat LatLngZoom overwrites Baidu's lane-level driving zoom (~19-20)
    // AND zeroes out the native bottom-center car yOffset, pulling the car to screen center.
    LaunchedEffect(navActive) {
        if (!navActive) return@LaunchedEffect
        delay(600)
        if (!fullViewNow) captureDrivingCamera(mapHolder[0])
        delay(900)
        if (!fullViewNow) captureDrivingCamera(mapHolder[0])
        val s1 = mapHolder[0]?.map?.mapStatus
        NavTrace.log(
            "CAM",
            "nav camera +1.5s fullView=$fullViewNow zoom=${s1?.zoom} overlook=${s1?.overlook} target=${s1?.target}",
        )
        delay(2_000)
        if (!fullViewNow) captureDrivingCamera(mapHolder[0])
        val s2 = mapHolder[0]?.map?.mapStatus
        NavTrace.log(
            "CAM",
            "nav camera +3.5s fullView=$fullViewNow zoom=${s2?.zoom} overlook=${s2?.overlook} target=${s2?.target}",
        )
    }

    // Symmetric navigation overview ("总览" <-> "跟随") camera orchestration (Plan A).
    // Both entering and exiting overview share the exact same 480 ms Mercator exponential-
    // coupling trajectory via native MapController.setMapStatus:
    //  - Entering overview skips Baidu's RGStateFullview (no city-wide traffic grid wipe/reload),
    //    lifting smoothly from the current live native MapStatus (even on mid-flight reversal)
    //    to the 2D north-up route bounds while preserving main-route congestion colors.
    //  - Exiting overview glides symmetrically back to the saved 3D driving pose + bottom-center
    //    yOffset/yScreenOffset before handing off to Baidu's RGStateCar3D.
    LaunchedEffect(navActive, navFullView) {
        if (!navActive) {
            savedDrivingStatus[0] = null
            savedNativeDrivingStatus[0] = null
            gpsAtOverviewEnter[0] = null
            prevNavFullView[0] = false
            overviewGliding[0] = false
            return@LaunchedEffect
        }
        dragGen[0]++
        selfPan[0] = false
        if (navFullView) {
            val wasFullView = prevNavFullView[0]
            val wasDetached = navBrowseUnlocked[0]
            prevNavFullView[0] = true
            fullViewFlag[0] = true
            setNavBrowseUnlocked(true)
            val view = mapHolder[0] ?: return@LaunchedEffect
            // Snapshot the pristine 3D driving pose before lifting off. Never overwrite an
            // existing driving snapshot if the user was already detached (e.g. pinched zoom),
            // reversing mid-flight, or no longer in 3D follow.
            if (NavCameraConfig.shouldCaptureDrivingPose(
                    wasFullView = wasFullView,
                    wasDetached = wasDetached,
                    isGliding = overviewGliding[0],
                    hasExistingSnapshot = savedNativeDrivingStatus[0] != null,
                )
            ) {
                if (gpsAtOverviewEnter[0] == null || savedNativeDrivingStatus[0] == null) {
                    gpsAtOverviewEnter[0] = mapTarget(latNow, lngNow)
                }
                view.map.mapStatus?.let { cur ->
                    if (cur.overlook < -10f && cur.zoom >= 15f) {
                        savedDrivingStatus[0] = cur
                        gpsAtOverviewEnter[0] = mapTarget(latNow, lngNow)
                    }
                }
                view.map.mapTextureView?.controller?.mapStatus?.let { ns ->
                    if (ns.overlooking < -10.0 && ns.level >= 15f) {
                        savedNativeDrivingStatus[0] = NativeMapStatus(ns)
                        gpsAtOverviewEnter[0] = mapTarget(latNow, lngNow)
                    }
                }
            }
            val target = computeOverviewCameraTarget(
                view = view,
                route = routeNow,
                mapSize = mapSize,
                density = context.resources.displayMetrics.density,
            )
            if (target == null) {
                NavTrace.log("CAM", "enter overview skipped: insufficient route points (${routeNow.size})")
                return@LaunchedEffect
            }
            val ctrl = view.map.mapTextureView?.controller
            val startNative = ctrl?.mapStatus?.let { NativeMapStatus(it) }
            if (ctrl != null && startNative != null) {
                NavTrace.log(
                    "CAM",
                    "enter overview native glide z=${startNative.level}->${target.zoom} " +
                        "yOff=${startNative.yOffset}->0",
                )
                glideNativeCamera(
                    ctrl = ctrl,
                    start = startNative,
                    endX = target.centerPtX,
                    endY = target.centerPtY,
                    endZoom = target.zoom,
                    endOverlook = 0.0,
                    endRotate = 0f,
                    endXOffset = 0f,
                    endYOffset = 0f,
                    endXScreenOffset = 0f,
                    endYScreenOffset = 0f,
                    entering3D = false,
                    reducedMotion = reducedMotionNow,
                    glidingFlag = overviewGliding,
                    shouldContinue = { navActiveNow && fullViewNow },
                )
            } else {
                // Public-API fallback when native MapController is unavailable.
                val density = context.resources.displayMetrics.density
                val marginX = minOf((36 * density).toInt(), mapSize.width / 4)
                val marginY = minOf((150 * density).toInt(), mapSize.height / 4)
                val fitW = (mapSize.width - marginX * 2).coerceAtLeast(1)
                val fitH = (mapSize.height - marginY * 2).coerceAtLeast(1)
                runCatching {
                    val pts = routeNow.map { LatLng(it.lat, it.lng) }.filter {
                        it.latitude.isFinite() && it.longitude.isFinite() &&
                            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
                    }
                    if (pts.size >= 2) {
                        val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
                        view.map.setMapStatus(MapStatusUpdateFactory.newLatLngBounds(bounds, fitW, fitH))
                    }
                }
            }
        } else {
            val wasFullView = prevNavFullView[0]
            prevNavFullView[0] = false
            if (wasFullView) {
                val view = mapHolder[0]
                if (view != null) {
                    val curGps = mapTarget(latNow, lngNow)
                    val enterGps = gpsAtOverviewEnter[0]
                    val ctrl = view.map.mapTextureView?.controller
                    val startNative = ctrl?.mapStatus?.let { NativeMapStatus(it) }
                    val savedNative = savedNativeDrivingStatus[0]
                    if (ctrl != null && startNative != null && savedNative != null) {
                        var endX = savedNative.centerPtX
                        var endY = savedNative.centerPtY
                        if (curGps != null && enterGps != null) {
                            runCatching {
                                val mcCur = com.baidu.mapapi.model.CoordUtil.ll2mc(curGps)
                                val mcEnter = com.baidu.mapapi.model.CoordUtil.ll2mc(enterGps)
                                endX += (mcCur.longitudeE6 - mcEnter.longitudeE6)
                                endY += (mcCur.latitudeE6 - mcEnter.latitudeE6)
                            }
                        }
                        val targetZoom = NavCameraConfig.resolveReturnZoom(
                            mode = navCameraHeightNow,
                            savedZoom = savedNative.level,
                            activeAutoZoom = activeNavAutoZoomNow(),
                        )
                        NavTrace.log(
                            "CAM",
                            "exit overview native glide z=${startNative.level}->$targetZoom " +
                                "(saved=${savedNative.level} mode=$navCameraHeightNow) " +
                                "yOff=${startNative.yOffset}->${savedNative.yOffset}",
                        )
                        glideNativeCamera(
                            ctrl = ctrl,
                            start = startNative,
                            endX = endX,
                            endY = endY,
                            endZoom = targetZoom,
                            endOverlook = savedNative.overlooking,
                            endRotate = savedNative.rotation,
                            endXOffset = savedNative.xOffset,
                            endYOffset = savedNative.yOffset,
                            endXScreenOffset = savedNative.xScreenOffset,
                            endYScreenOffset = savedNative.yScreenOffset,
                            entering3D = true,
                            reducedMotion = reducedMotionNow,
                            glidingFlag = overviewGliding,
                            shouldContinue = { navActiveNow && !fullViewNow },
                        )
                        if (!navActiveNow || fullViewNow) return@LaunchedEffect
                    } else if (!reducedMotionNow) {
                        // Public-API fallback when native MapController snapshot is unavailable.
                        val start = view.map.mapStatus
                        val startTarget = start?.target
                        val saved = savedDrivingStatus[0]
                        val endTarget = if (saved?.target != null) {
                            if (curGps != null && enterGps != null) {
                                LatLng(
                                    (saved.target.latitude + (curGps.latitude - enterGps.latitude))
                                        .coerceIn(-85.0, 85.0),
                                    (saved.target.longitude + (curGps.longitude - enterGps.longitude))
                                        .coerceIn(-180.0, 180.0),
                                )
                            } else {
                                saved.target
                            }
                        } else {
                            curGps ?: startTarget
                        }
                        if (start != null && startTarget != null && endTarget != null) {
                            val z0 = start.zoom
                            val z1 = NavCameraConfig.resolveReturnZoom(
                                mode = navCameraHeightNow,
                                savedZoom = saved?.zoom,
                                fallbackZoom = NavCameraConfig.AUTO_ZOOM_NEAR_CLOSE,
                                activeAutoZoom = activeNavAutoZoomNow(),
                            )
                            val overlook0 = start.overlook
                            val overlook1 = saved?.overlook ?: -45f
                            val r0 = start.rotate
                            val r1 = saved?.rotate ?: 0f
                            val deltaRot = (((r1 - r0 + 540f) % 360f) + 360f) % 360f - 180f
                            val useExpCoupling = abs(z1 - z0) >= 0.05f
                            val scale0 = 2.0.pow(-z0.toDouble())
                            val scale1 = 2.0.pow(-z1.toDouble())
                            val scaleDenom = scale0 - scale1
                            val anim = Animatable(0f)
                            overviewGliding[0] = true
                            try {
                                anim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = NAV_OVERVIEW_ANIM_MS,
                                        easing = NavOverviewEasing,
                                    ),
                                ) {
                                    if (!navActiveNow || fullViewNow) return@animateTo
                                    val t = value.coerceIn(0f, 1f)
                                    val z = z0 + (z1 - z0) * t
                                    val centerWeight = if (useExpCoupling && abs(scaleDenom) > 1e-12) {
                                        ((2.0.pow(-z.toDouble()) - scale1) / scaleDenom).coerceIn(0.0, 1.0)
                                    } else {
                                        (1.0 - t.toDouble()).coerceIn(0.0, 1.0)
                                    }
                                    val lat = endTarget.latitude + centerWeight * (startTarget.latitude - endTarget.latitude)
                                    val lng = endTarget.longitude + centerWeight * (startTarget.longitude - endTarget.longitude)
                                    val pitchT = ((t - 0.15f) / 0.85f).coerceIn(0f, 1f)
                                    val pitchEase = pitchT * pitchT * (3f - 2f * pitchT)
                                    val builder = MapStatus.Builder()
                                        .target(LatLng(lat, lng))
                                        .zoom(z)
                                        .overlook(overlook0 + (overlook1 - overlook0) * pitchEase)
                                        .rotate(r0 + deltaRot * t)
                                    runCatching {
                                        view.map.setMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()))
                                    }
                                }
                            } finally {
                                overviewGliding[0] = false
                            }
                            if (!navActiveNow || fullViewNow) return@LaunchedEffect
                        }
                    }
                }
                fullViewFlag[0] = false
                setNavBrowseUnlocked(false)
                currentOnFinishExitFullView()
            } else if (navBrowseUnlocked[0]) {
                fullViewFlag[0] = false
                setNavBrowseUnlocked(false)
                MapSceneController.setNavBrowseStatus(false)
            }
        }
    }

    // User-initiated or 6 s idle recenter during navigation after panning/pinching away from
    // car-follow. Glides smoothly back to the configured/pristine 3D driving pose (restoring
    // zoom so stationary pinches never linger and pollute future overview exits) before handing
    // car-lock cleanly back to Baidu's SDK.
    LaunchedEffect(navRecenterKey, autoNavRecenterTick) {
        if ((navRecenterKey == 0 && autoNavRecenterTick == 0) || !navActiveNow || fullViewNow) {
            return@LaunchedEffect
        }
        val gen = ++dragGen[0]
        selfPan[0] = false
        setNavBrowseUnlocked(false)
        val liveAutoZoom = activeNavAutoZoomNow()
        val desiredZoom = NavCameraConfig.fixedZoomFor(navCameraHeightNow) ?: liveAutoZoom
        val view = mapHolder[0]
        var targetZoom = desiredZoom
        if (view != null) {
            val ctrl = view.map.mapTextureView?.controller
            val startNative = ctrl?.mapStatus?.let { NativeMapStatus(it) }
            val savedNative = savedNativeDrivingStatus[0]
            if (ctrl != null && startNative != null && savedNative != null) {
                var endX = savedNative.centerPtX
                var endY = savedNative.centerPtY
                val curGps = mapTarget(latNow, lngNow)
                val unlockGps = gpsAtBrowseUnlock[0]
                if (curGps != null && unlockGps != null) {
                    runCatching {
                        val mcCur = com.baidu.mapapi.model.CoordUtil.ll2mc(curGps)
                        val mcUnlock = com.baidu.mapapi.model.CoordUtil.ll2mc(unlockGps)
                        endX += (mcCur.longitudeE6 - mcUnlock.longitudeE6)
                        endY += (mcCur.latitudeE6 - mcUnlock.latitudeE6)
                    }
                }
                val endZoom = NavCameraConfig.resolveReturnZoom(
                    mode = navCameraHeightNow,
                    savedZoom = savedNative.level,
                    activeAutoZoom = liveAutoZoom,
                )
                targetZoom = endZoom
                glideNativeCamera(
                    ctrl = ctrl,
                    start = startNative,
                    endX = endX,
                    endY = endY,
                    endZoom = endZoom,
                    endOverlook = savedNative.overlooking,
                    endRotate = savedNative.rotation,
                    endXOffset = savedNative.xOffset,
                    endYOffset = savedNative.yOffset,
                    endXScreenOffset = savedNative.xScreenOffset,
                    endYScreenOffset = savedNative.yScreenOffset,
                    entering3D = true,
                    reducedMotion = reducedMotionNow,
                    glidingFlag = overviewGliding,
                    durationMs = 340,
                    shouldContinue = { gen == dragGen[0] && navActiveNow && !fullViewNow },
                )
                if (gen != dragGen[0] || !navActiveNow || fullViewNow) return@LaunchedEffect
            }
        }
        MapSceneController.setNavBrowseStatus(false)
        MapSceneController.applyNaviCameraHeight(targetZoom)
        NavTrace.log(
            "CAM",
            "nav recenter key=$navRecenterKey auto=$autoNavRecenterTick targetZoom=$targetZoom " +
                "mode=$navCameraHeightNow (browseStatus=false)",
        )
    }

    // Live traffic layer for the expanded browse map only; locked across both expand and collapse
    // transitions via resolveDesiredTraffic so neither Frame 0 triggers a mid-animation GL redraw.
    LaunchedEffect(trafficEnabled, interactive, homeSettled, navActive, preview, firstFrame) {
        if (navActive) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val showTraffic = resolveDesiredTraffic(
            trafficEnabled = trafficEnabled,
            mapSettled = interactive,
            homeSettled = homeSettled,
            preview = preview,
            lastApplied = lastTrafficApplied[0],
        )
        if (lastTrafficApplied[0] == showTraffic) return@LaunchedEffect
        if (runCatching { view.map.setTrafficEnabled(showTraffic) }.isSuccess) {
            lastTrafficApplied[0] = showTraffic
        }
    }

    // User-initiated re-center: resets to the unified default browse zoom, upright 2D, and car center.
    LaunchedEffect(recenterKey) {
        if (recenterKey == 0) return@LaunchedEffect
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = markerSmoother.currentPosition?.let { LatLng(it.lat, it.lng) }
            ?: mapTarget(latitude, longitude)
            ?: return@LaunchedEffect
        cameraFollower.onProgrammaticRecenterStart(SystemClock.elapsedRealtime(), MAP_RECENTER_ANIM_MS)
        lastCameraTarget[0] = null
        val update = if (recenterZoomReset) {
            MapStatusUpdateFactory.newMapStatus(
                MapStatus.Builder()
                    .target(target)
                    .zoom(MAP_DEFAULT_ZOOM)
                    .overlook(0f)
                    .rotate(0f)
                    .build(),
            )
        } else {
            MapStatusUpdateFactory.newLatLng(target)
        }
        view.map.animateMapStatus(update, MAP_RECENTER_ANIM_MS)
        NavTrace.log("CAM", "recenter key=$recenterKey zoomReset=$recenterZoomReset")
        delay(MAP_RECENTER_ANIM_MS.toLong())
        if (cameraFollower.onProgrammaticAnimCompleted()) {
            lastCameraTarget[0] = null
            followWakeTick += 1
        }
    }

    // Pre-extract both light and dark offline `.sty` files off the main thread so switching
    // between themes or styles never pays disk extraction latency.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            BaiduMapStyleFiles.prewarm(context)
        }
    }

    fun applyEffectiveMapStyle(
        view: TextureMapView,
        styleId: String,
        dark: Boolean,
        inNav: Boolean,
        forceBaseTheme: Boolean = false,
    ) {
        val resolved = BaiduMapStyle.resolve(
            mapStyle = styleId,
            darkMap = dark,
            navActive = inNav,
        )
        if (!forceBaseTheme && lastAppliedStyleSig[0] == resolved.signature) {
            return
        }
        val baseThemeChanged = lastAppliedDarkMap[0] != dark
        val wasCustomActive = lastAppliedStyleSig[0]?.startsWith("custom:") == true
        if (resolved.customEnabled) {
            val path = resolved.assetName?.let { BaiduMapStyleFiles.resolvePath(context, it) }
            if (path != null) {
                if (forceBaseTheme || baseThemeChanged) {
                    // Disable custom style before resetting the underlying SDK base theme
                    // (`mode_1` <-> `mode_21`) so fallback tables/textures never remain stuck
                    // in dark mode after a Light -> Dark -> Light round trip.
                    if (wasCustomActive) {
                        MapSceneController.applyCustomMapStyle(view, enabled = false)
                    }
                    if (MapSceneController.applyMapTheme(view, dark, forceBrowseTheme = true)) {
                        lastAppliedDarkMap[0] = dark
                    }
                }
                if (MapSceneController.applyCustomMapStyle(view, enabled = true, stylePath = path)) {
                    lastAppliedStyleSig[0] = resolved.signature
                }
                return
            }
            MapSceneController.applyCustomMapStyle(view, enabled = false)
            if (MapSceneController.applyMapTheme(view, dark, forceBrowseTheme = true)) {
                lastAppliedDarkMap[0] = dark
            }
            lastAppliedStyleSig[0] = null
            return
        }
        MapSceneController.applyCustomMapStyle(view, enabled = false)
        // Avoid injecting a redundant daytime write when entering daytime navigation while
        // darkMap is already false (preserves NAV-13 zero-stutter guide entry).
        val shouldApplyBase = forceBaseTheme || baseThemeChanged || !inNav || dark
        if (shouldApplyBase && MapSceneController.applyMapTheme(
                view = view,
                dark = dark,
                forceBrowseTheme = !inNav && (forceBaseTheme || baseThemeChanged),
            )
        ) {
            lastAppliedDarkMap[0] = dark
        }
        lastAppliedStyleSig[0] = resolved.signature
    }

    // Keep the TextureMapView's own base-map palette and custom `.sty` style synced with
    // global dark mode, user style selection, and navigation night anti-glare.
    LaunchedEffect(darkMap, mapStyle, firstFrame, navActive) {
        val view = mapHolder[0] ?: return@LaunchedEffect
        applyEffectiveMapStyle(
            view = view,
            styleId = mapStyle,
            dark = darkMap,
            inNav = navActive,
            forceBaseTheme = false,
        )
    }

    // Navigation hands the shared native map engine back in the navi scene (3D/tilted,
    // navi palette, route highlighted). Re-assert the cruise map's own look after every
    // navigation session so the home and expanded map return to the flat 2D style —
    // even when ending navigation in a garage/tunnel without a live GPS fix.
    LaunchedEffect(resetKey) {
        if (resetKey == 0) return@LaunchedEffect
        // A new guide can start before this reset effect runs. Never let the old
        // session's reset pull the map back to the home camera over the new guide.
        if (navActiveNow) {
            NavTrace.log("MAP", "reset skipped: nav active")
            return@LaunchedEffect
        }
        val view = mapHolder[0] ?: return@LaunchedEffect
        val target = mapTarget(latitude, longitude) ?: view.map.mapStatus?.target
        lastCameraTarget[0] = null
        runCatching {
            view.onResume()
            MapSceneController.restoreTextureMapController(view, dark = darkMapNow)
            view.map.setMapType(BaiduMap.MAP_TYPE_NORMAL)
            view.map.setBuildingsEnabled(false)
            // Keep base POI layer enabled so custom `.sty` per-category POI rules take effect
            // (and standard Baidu style shows full POIs cleanly).
            view.map.showMapPoi(true)
            // setMapType(MAP_TYPE_NORMAL) internally resets MapController theme to 1 (day);
            // chain applyMapTheme -> custom `.sty` immediately after it to avoid standard flash.
            applyEffectiveMapStyle(
                view = view,
                styleId = mapStyleNow,
                dark = darkMapNow,
                inNav = false,
                forceBaseTheme = true,
            )
            val showTraffic = trafficEnabledNow && detailNow && !previewNow
            view.map.setTrafficEnabled(showTraffic)
            lastTrafficApplied[0] = showTraffic
            val zoom = MAP_DEFAULT_ZOOM
            val builder = MapStatus.Builder()
                .zoom(zoom)
                .overlook(0f)
                .rotate(0f)
            if (target != null) builder.target(target)
            val applied = view.map.setMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()))
            NavTrace.log("MAP", "reset after nav applied=$applied zoom=$zoom target=$target")
            if (target != null) {
                lastCameraTarget[0] = target
                cameraFollower.onExternalCameraReset(MarkerGeoPoint(target.latitude, target.longitude))
                initialCameraSet = true
            } else {
                cameraFollower.onExternalCameraReset(null)
            }
        }.onFailure {
            NavTrace.log("MAP", "reset failed ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    AndroidView(
        modifier = modifier
            .graphicsLayer { alpha = mapAlpha }
            .onSizeChanged { mapSize = it },
        // The AndroidView node is the guard FrameLayout, so destroy the map view we
        // actually created (a leaked TextureMapView keeps the native map context alive).
        onRelease = {
            createdView[0]?.let { mapView -> destroyMapOnce(mapView) }
            createdView[0] = null
            mapHolder[0] = null
        },
        factory = { ctx ->
            // TextureMapView is final, so wrap it: a parent's dispatchTouchEvent runs
            // before the map's own gesture detector, which is the only place early enough
            // to re-enable a flag the navi engine turned off.
            val gestureLogAt = longArrayOf(0L)
            // After a user drag or pinch during guidance, hand camera lock cleanly back to
            // the navi engine so it restores its 3D lane-level zoom and bottom-center car
            // offset. Do NOT write animateMapStatus(newLatLngZoom) here — that wipes Baidu's
            // car yOffset and fights the native recenter.
            fun scheduleNaviRecenter() {
                if (fullViewFlag[0]) return
                val gen = ++dragGen[0]
                mainHandler.postDelayed({
                    if (gen != dragGen[0] || !navNow[0] || fullViewFlag[0]) return@postDelayed
                    autoNavRecenterTick += 1
                }, NAV_DRAG_RECENTER_MS)
            }
            // Unlock C++ car-lock for user pan/pinch while verifying real native browse status
            // so a background SDK re-lock can never leave `navBrowseUnlocked` out of sync.
            fun ensureNavBrowseUnlocked(mapView: TextureMapView) {
                currentOnNavUserGesture()
                val nativeBrowse = MapSceneController.isNavBrowseStatus()
                if (!navBrowseUnlocked[0]) {
                    captureDrivingCamera(mapView)
                    gpsAtBrowseUnlock[0] = mapTarget(latNow, lngNow)
                    setNavBrowseUnlocked(true)
                }
                if (nativeBrowse != true) {
                    MapSceneController.setNavBrowseStatus(true)
                }
            }
            val guard = object : FrameLayout(ctx) {
                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    val mapView = mapHolder[0]
                    if (mapView != null) {
                        when (ev.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                dragGen[0]++
                                if (navNow[0] && !fullViewFlag[0]) {
                                    currentOnNavUserGesture()
                                } else if (!navNow[0] && gesturesOn[0]) {
                                    cameraFollower.onBrowseTouchDown()
                                    lastCameraTarget[0] = null
                                }
                                activePointerId[0] = ev.getPointerId(0)
                                multiTouchActive[0] = false
                                dragX[0] = ev.x
                                dragY[0] = ev.y
                                selfPan[0] = false
                                downTarget[0] = mapView.map.mapStatus?.target
                                val settings = mapView.map.uiSettings
                                val wasEnabled = settings.isScrollGesturesEnabled
                                if (!wasEnabled && gesturesOn[0]) {
                                    settings.isScrollGesturesEnabled = true
                                    settings.isZoomGesturesEnabled = true
                                    settings.isRotateGesturesEnabled = true
                                }
                                val now = System.currentTimeMillis()
                                if (now - gestureLogAt[0] > 2_000) {
                                    gestureLogAt[0] = now
                                    val ctrlNavi = runCatching {
                                        mapView.map.mapTextureView?.controller?.isNaviMode
                                    }.getOrNull()
                                    NavTrace.log(
                                        "GESTURE",
                                        "down scrollWas=$wasEnabled forced=${gesturesOn[0]} " +
                                            "now=${settings.isScrollGesturesEnabled} " +
                                            "nav=${navNow[0]} fullView=${fullViewFlag[0]} ctrlNavi=$ctrlNavi",
                                    )
                                }
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                // Multi-touch (pinch-zoom / rotate): stop manual pan and unlock
                                // C++ car-lock immediately so the guidance engine does not fight
                                // the user's zoom or change scale mid-gesture.
                                dragGen[0]++
                                multiTouchActive[0] = true
                                selfPan[0] = false
                                if (navNow[0]) {
                                    ensureNavBrowseUnlocked(mapView)
                                }
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                val liftedIndex = ev.actionIndex
                                val liftedId = ev.getPointerId(liftedIndex)
                                if (liftedId == activePointerId[0]) {
                                    val nextIndex = if (liftedIndex == 0) 1 else 0
                                    if (nextIndex < ev.pointerCount) {
                                        activePointerId[0] = ev.getPointerId(nextIndex)
                                        dragX[0] = ev.getX(nextIndex)
                                        dragY[0] = ev.getY(nextIndex)
                                    }
                                }
                                selfPan[0] = false
                            }
                            MotionEvent.ACTION_MOVE -> if (ev.pointerCount == 1 && !multiTouchActive[0] && !navNow[0] && gesturesOn[0]) {
                                val ptrIdx = ev.findPointerIndex(activePointerId[0])
                                if (ptrIdx >= 0 && !cameraFollower.isUserDetached) {
                                    val dx = ev.getX(ptrIdx) - dragX[0]
                                    val dy = ev.getY(ptrIdx) - dragY[0]
                                    if (kotlin.math.hypot(dx, dy) > PAN_SLOP_PX) {
                                        cameraFollower.onUserPan()
                                        lastCameraTarget[0] = null
                                    }
                                }
                            } else if (ev.pointerCount == 1 && !multiTouchActive[0] && navNow[0]) {
                                val ptrIdx = ev.findPointerIndex(activePointerId[0])
                                if (ptrIdx >= 0) {
                                    val curX = ev.getX(ptrIdx)
                                    val curY = ev.getY(ptrIdx)
                                    val dx = curX - dragX[0]
                                    val dy = curY - dragY[0]
                                    if (!selfPan[0] && kotlin.math.hypot(dx, dy) > PAN_SLOP_PX) {
                                        ensureNavBrowseUnlocked(mapView)
                                        // Let TextureMapView process this move first, then check
                                        // whether the native engine actually moved the camera.
                                        val before = mapView.map.mapStatus?.target
                                        val handled = super.dispatchTouchEvent(ev)
                                        val after = mapView.map.mapStatus?.target
                                        val engineMoved = before != null && after != null &&
                                            (kotlin.math.abs(after.latitude - before.latitude) > 1e-6 ||
                                                kotlin.math.abs(after.longitude - before.longitude) > 1e-6)
                                        if (!engineMoved) {
                                            selfPan[0] = true
                                            // Reset anchor at handoff so PAN_SLOP_PX does not cause a jump.
                                            dragX[0] = curX
                                            dragY[0] = curY
                                            NavTrace.log("GESTURE", "engine ignored pan after browse unlock, taking over")
                                        }
                                        return handled
                                    } else if (selfPan[0] && (dx != 0f || dy != 0f)) {
                                        runCatching {
                                            val projection = mapView.map.projection
                                            val w = mapView.width
                                            val h = mapView.height
                                            if (projection != null && w > 0 && h > 0) {
                                                // Project the finger delta in the lower-middle ground band
                                                // (y >= 55% of height) instead of screen center: on a 3D
                                                // tilted map, center/upper-screen projection is foreshortened
                                                // and moves far faster than the finger.
                                                val refX = curX.coerceIn(w * 0.15f, w * 0.85f)
                                                val refY = curY.coerceIn(h * 0.55f, h * 0.85f)
                                                val pPrev = projection.fromScreenLocation(
                                                    Point((refX - dx).roundToInt(), (refY - dy).roundToInt()),
                                                )
                                                val pCur = projection.fromScreenLocation(
                                                    Point(refX.roundToInt(), refY.roundToInt()),
                                                )
                                                if (pPrev != null && pCur != null) {
                                                    val dLat = pPrev.latitude - pCur.latitude
                                                    val dLng = pPrev.longitude - pCur.longitude
                                                    if (dLat.isFinite() && dLng.isFinite() &&
                                                        kotlin.math.abs(dLat) < MAX_PAN_STEP_DEG &&
                                                        kotlin.math.abs(dLng) < MAX_PAN_STEP_DEG
                                                    ) {
                                                        // Update the native MapController MapStatus directly so
                                                        // Baidu's driving yOffset / yScreenOffset (bottom-center
                                                        // car position) is preserved. Public BaiduMap.setMapStatus(
                                                        // newLatLng) drops yOffset to 0 and teleports the car to
                                                        // screen center on the very first drag frame.
                                                        val ctrl = mapView.map.mapTextureView?.controller
                                                        val nativeStatus = ctrl?.mapStatus
                                                        if (ctrl != null && nativeStatus != null) {
                                                            val mcPrev = com.baidu.mapapi.model.CoordUtil.ll2mc(pPrev)
                                                            val mcCur = com.baidu.mapapi.model.CoordUtil.ll2mc(pCur)
                                                            nativeStatus.centerPtX += (mcPrev.longitudeE6 - mcCur.longitudeE6)
                                                            nativeStatus.centerPtY += (mcPrev.latitudeE6 - mcCur.latitudeE6)
                                                            ctrl.setMapStatus(nativeStatus, false)
                                                        } else {
                                                            val curTarget = mapView.map.mapStatus?.target
                                                            if (curTarget != null) {
                                                                mapView.map.setMapStatus(
                                                                    MapStatusUpdateFactory.newLatLng(
                                                                        LatLng(
                                                                            curTarget.latitude + dLat,
                                                                            curTarget.longitude + dLng,
                                                                        ),
                                                                    ),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            dragX[0] = curX
                                            dragY[0] = curY
                                        }
                                        // Consume while selfPan owns the drag so native scroll never double-pans.
                                        return true
                                    }
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                if ((selfPan[0] || navBrowseUnlocked[0] || multiTouchActive[0]) &&
                                    navNow[0] && !fullViewFlag[0]
                                ) {
                                    scheduleNaviRecenter()
                                } else if (!navNow[0] && gesturesOn[0]) {
                                    if (cameraFollower.onBrowseTouchUp()) {
                                        followWakeTick += 1
                                    }
                                }
                                selfPan[0] = false
                                multiTouchActive[0] = false
                                activePointerId[0] = MotionEvent.INVALID_POINTER_ID
                            }
                        }
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }
            val view = TextureMapView(ctx)
            NavTrace.log("MAPVIEW", "create id=${System.identityHashCode(view)}")
            createdView[0] = view
            guard.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            view.apply {
                val mapView = this
                onCreate(ctx, null)
                map.setOnMapLoadedCallback {
                    NavTrace.log("MAPVIEW", "loaded id=${System.identityHashCode(view)}")
                }
                // A re-created map starts at the SDK default centre (Beijing); park it on
                // the car immediately instead of waiting for the reveal effects.
                mapTarget(latitude, longitude)?.let { target ->
                    runCatching {
                        map.setMapStatus(
                            MapStatusUpdateFactory.newLatLngZoom(target, MAP_DEFAULT_ZOOM),
                        )
                    }
                }
                showZoomControls(false)
                showScaleControl(false)
                setLogoPosition(LogoPosition.logoPostionCenterBottom)
                map.apply {
                    setMapType(BaiduMap.MAP_TYPE_NORMAL)
                    setBuildingsEnabled(false)
                    showMapPoi(true)
                    applyEffectiveMapStyle(
                        view = mapView,
                        styleId = mapStyleNow,
                        dark = darkMapNow,
                        inNav = navActiveNow,
                        forceBaseTheme = true,
                    )
                    val initialTraffic = resolveDesiredTraffic(
                        trafficEnabled = trafficEnabledNow,
                        mapSettled = interactive,
                        homeSettled = homeSettled,
                        preview = previewNow,
                        lastApplied = null,
                    )
                    setTrafficEnabled(initialTraffic)
                    lastTrafficApplied[0] = initialTraffic
                    uiSettings.isCompassEnabled = false
                    uiSettings.isOverlookingGesturesEnabled = false
                    setInteractive(uiSettings, interactive)
                    // Second line of defence: also re-assert on the map's own gesture
                    // callback (runs later, but covers the case where the flag is flipped
                    // between dispatch and detection).
                    setOnMapTouchListener { event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN && gesturesOn[0]) {
                            uiSettings.isScrollGesturesEnabled = true
                            uiSettings.isZoomGesturesEnabled = true
                            uiSettings.isRotateGesturesEnabled = true
                        }
                    }
                    setOnFirstFrameDrawListener {
                        if (firstFrameSeen.compareAndSet(false, true)) {
                            post {
                                firstFrame = true
                                applyEffectiveMapStyle(
                                    view = mapView,
                                    styleId = mapStyleNow,
                                    dark = darkMapNow,
                                    inNav = navActiveNow,
                                    forceBaseTheme = true,
                                )
                            }
                        }
                    }
                    setOnMapStatusChangeListener(object : BaiduMap.OnMapStatusChangeListener {
                        override fun onMapStatusChangeStart(status: MapStatus) {
                            cameraMoving.set(true)
                        }

                        override fun onMapStatusChangeStart(status: MapStatus, reason: Int) {
                            cameraMoving.set(true)
                            if (!navNow[0] && gesturesOn[0] &&
                                reason == BaiduMap.OnMapStatusChangeListener.REASON_GESTURE
                            ) {
                                cameraFollower.onGestureStatusStart()
                                lastCameraTarget[0] = null
                            }
                        }

                        override fun onMapStatusChange(status: MapStatus) {
                            captureDrivingCamera(mapView)
                        }
                        override fun onMapStatusChangeFinish(status: MapStatus) {
                            cameraMoving.set(false)
                            captureDrivingCamera(mapView)
                            if (!navNow[0]) {
                                if (cameraFollower.onMapStatusChangeFinish(SystemClock.elapsedRealtime())) {
                                    lastCameraTarget[0] = null
                                    followWakeTick += 1
                                }
                            }
                        }
                    })
                }
                mapHolder[0] = this
                mapViewReady = true
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) onResume()
            }
            guard
        },
        update = { _ ->
            val view = mapHolder[0] ?: return@AndroidView
            gesturesOn[0] = interactive
            navNow[0] = navActive
            fullViewFlag[0] = navFullView
            if (lastInteractiveApplied[0] != interactive) {
                lastInteractiveApplied[0] = interactive
                setInteractive(view.map.uiSettings, interactive)
            }

            // During active guidance the native engine draws the live traffic-colored route;
            // skip mapping/filtering hundreds-to-thousands of route points on every HUD toggle.
            val poly = routeHolder[0]
            val endMarker = endMarkerHolder[0]
            if (navActive) {
                if (poly != null) {
                    poly.remove()
                    routeHolder[0] = null
                }
                if (endMarker != null) {
                    endMarker.remove()
                    endMarkerHolder[0] = null
                }
                lastRouteRendered[0] = null
            } else if (lastRouteRendered[0] !== route || ((poly == null || endMarker == null) && route.size >= 2)) {
                lastRouteRendered[0] = route
                // Route plan points are already bd09; do NOT re-convert via mapTarget.
                val routePts = route.map { LatLng(it.lat, it.lng) }.filter {
                    it.latitude.isFinite() && it.longitude.isFinite() &&
                        it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
                }
                if (routePts.size >= 2) {
                    if (poly == null) {
                        routeHolder[0] = view.map.addOverlay(
                            PolylineOptions()
                                .points(routePts)
                                .width(routeWidth)
                                .color(colors.mint.toArgb()),
                        ) as? Polyline
                    } else {
                        poly.points = routePts
                    }
                    val endPt = routePts.last()
                    if (endMarker == null) {
                        endMarkerHolder[0] = view.map.addOverlay(
                            MarkerOptions()
                                .position(endPt)
                                .icon(endMarkerIcon)
                                .anchor(0.5f, 0.5f)
                                .zIndex(11)
                                .flat(true),
                        ) as? Marker
                    } else {
                        endMarker.position = endPt
                    }
                } else {
                    if (poly != null) {
                        poly.remove()
                        routeHolder[0] = null
                    }
                    if (endMarker != null) {
                        endMarker.remove()
                        endMarkerHolder[0] = null
                    }
                }
            }

            val target = mapTarget(latitude, longitude)
            if (!shouldShowBrowseCarMarker(navActive, hasPosition, target != null) || target == null) {
                // Remove our flat 2D blue dot synchronously on the first nav/invalid frame
                // (Baidu's native 60fps 3D triangle car logo renders the vehicle during guidance;
                // keeping the 2D dot underneath leaks a lagging circle shadow on curves).
                // Active browse marker placement & display-only smoothing live in LaunchedEffect.
                clearBrowseMarker()
            }
        },
    )
}

internal fun shouldShowBrowseCarMarker(
    navActive: Boolean,
    hasPosition: Boolean,
    hasTarget: Boolean,
): Boolean = !navActive && hasPosition && hasTarget

private data class OverviewCameraTarget(
    val centerPtX: Double,
    val centerPtY: Double,
    val zoom: Float,
)

private fun computeOverviewCameraTarget(
    view: TextureMapView,
    route: List<NavPoint>,
    mapSize: IntSize,
    density: Float,
): OverviewCameraTarget? {
    if (mapSize.width <= 0 || mapSize.height <= 0 || route.size < 2) return null
    val pts = route.map { LatLng(it.lat, it.lng) }.filter {
        it.latitude.isFinite() && it.longitude.isFinite() &&
            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
    }
    if (pts.size < 2) return null
    return runCatching {
        val bounds = LatLngBounds.Builder().apply { pts.forEach { include(it) } }.build()
        val sw = com.baidu.mapapi.model.CoordUtil.ll2mc(bounds.southwest) ?: return null
        val ne = com.baidu.mapapi.model.CoordUtil.ll2mc(bounds.northeast) ?: return null
        if (abs(ne.longitudeE6 - sw.longitudeE6) < 1.0 && abs(ne.latitudeE6 - sw.latitudeE6) < 1.0) {
            return null
        }
        val marginX = minOf((36 * density).toInt(), mapSize.width / 4)
        val marginY = minOf((150 * density).toInt(), mapSize.height / 4)
        val fitW = (mapSize.width - marginX * 2).coerceAtLeast(1)
        val fitH = (mapSize.height - marginY * 2).coerceAtLeast(1)
        val rawZoom = view.map.getZoomToBound(
            sw.longitudeE6.toInt(),
            ne.latitudeE6.toInt(),
            ne.longitudeE6.toInt(),
            sw.latitudeE6.toInt(),
            fitW,
            fitH,
        )
        if (!rawZoom.isFinite() || rawZoom < 3f || rawZoom > 21f) return null
        OverviewCameraTarget(
            centerPtX = (sw.longitudeE6 + ne.longitudeE6) / 2.0,
            centerPtY = (sw.latitudeE6 + ne.latitudeE6) / 2.0,
            zoom = rawZoom.coerceIn(3f, 20.5f),
        )
    }.getOrNull()
}

private suspend fun glideNativeCamera(
    ctrl: com.baidu.platform.comapi.map.MapController,
    start: NativeMapStatus,
    endX: Double,
    endY: Double,
    endZoom: Float,
    endOverlook: Double,
    endRotate: Float,
    endXOffset: Float,
    endYOffset: Float,
    endXScreenOffset: Float,
    endYScreenOffset: Float,
    entering3D: Boolean,
    reducedMotion: Boolean,
    glidingFlag: BooleanArray,
    durationMs: Int = NAV_OVERVIEW_ANIM_MS,
    shouldContinue: () -> Boolean,
) {
    if (reducedMotion) {
        val finalFrame = NativeMapStatus(start).apply {
            centerPtX = endX
            centerPtY = endY
            level = endZoom
            overlooking = endOverlook
            rotation = endRotate
            xOffset = endXOffset
            yOffset = endYOffset
            xScreenOffset = endXScreenOffset
            yScreenOffset = endYScreenOffset
            hasAnimation = 0
            animationTime = 0
        }
        runCatching { ctrl.setMapStatus(finalFrame, false) }
        return
    }
    val startX = start.centerPtX
    val startY = start.centerPtY
    val z0 = start.level
    val z1 = endZoom
    val overlook0 = start.overlooking
    val r0 = start.rotation
    val deltaRot = (((endRotate - r0 + 540f) % 360f) + 360f) % 360f - 180f
    val xOff0 = start.xOffset
    val yOff0 = start.yOffset
    val xScr0 = start.xScreenOffset
    val yScr0 = start.yScreenOffset
    val useExpCoupling = abs(z1 - z0) >= 0.05f
    val scale0 = 2.0.pow(-z0.toDouble())
    val scale1 = 2.0.pow(-z1.toDouble())
    val scaleDenom = scale0 - scale1
    val anim = Animatable(0f)
    glidingFlag[0] = true
    try {
        anim.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = durationMs,
                easing = NavOverviewEasing,
            ),
        ) {
            if (!shouldContinue()) return@animateTo
            val t = value.coerceIn(0f, 1f)
            val z = z0 + (z1 - z0) * t
            val centerWeight = if (useExpCoupling && abs(scaleDenom) > 1e-12) {
                ((2.0.pow(-z.toDouble()) - scale1) / scaleDenom).coerceIn(0.0, 1.0)
            } else {
                (1.0 - t.toDouble()).coerceIn(0.0, 1.0)
            }
            // Mirror symmetry: flatten early when lifting out of 3D, pitch late when diving into 3D.
            val pitchT = if (entering3D) {
                ((t - 0.15f) / 0.85f).coerceIn(0f, 1f)
            } else {
                (t / 0.85f).coerceIn(0f, 1f)
            }
            val pitchEase = pitchT * pitchT * (3f - 2f * pitchT)
            val frame = NativeMapStatus(start).apply {
                centerPtX = endX + centerWeight * (startX - endX)
                centerPtY = endY + centerWeight * (startY - endY)
                level = z
                overlooking = overlook0 + (endOverlook - overlook0) * pitchEase
                rotation = r0 + deltaRot * t
                xOffset = xOff0 + (endXOffset - xOff0) * pitchEase
                yOffset = yOff0 + (endYOffset - yOff0) * pitchEase
                xScreenOffset = xScr0 + (endXScreenOffset - xScr0) * pitchEase
                yScreenOffset = yScr0 + (endYScreenOffset - yScr0) * pitchEase
                hasAnimation = 0
                animationTime = 0
            }
            runCatching { ctrl.setMapStatus(frame, false) }
        }
    } finally {
        glidingFlag[0] = false
    }
}

private fun setInteractive(settings: UiSettings, interactive: Boolean) {
    settings.isScrollGesturesEnabled = interactive
    settings.isZoomGesturesEnabled = interactive
    settings.isRotateGesturesEnabled = interactive
    settings.setDoubleClickZoomEnabled(interactive)
    settings.setTwoTouchClickZoomEnabled(interactive)
    settings.isOverlookingGesturesEnabled = false
}

private fun mapTarget(latitude: Double, longitude: Double): LatLng? {
    if (latitude == 0.0 && longitude == 0.0) return null
    val (bdLat, bdLng) = CoordUtil.wgs84ToBd09(latitude, longitude)
    if (!bdLat.isFinite() || !bdLng.isFinite()) return null
    return LatLng(bdLat, bdLng)
}

private fun locationDot(context: Context, color: Int): Bitmap {
    val size = (36 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
    val bitmap = createBitmap(size, size)
    val canvas = AndroidCanvas(bitmap)
    val center = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = ColorUtils.setAlphaComponent(color, 48)
    canvas.drawCircle(center, center, center, paint)
    paint.color = color
    canvas.drawCircle(center, center, center * 0.54f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = center * 0.18f
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center * 0.54f, paint)
    return bitmap
}

/**
 * Destination cap marker paired visually with [locationDot]: matching 36 dp footprint, soft halo,
 * crisp white outer ring, solid accent core, and a clean white center dot so route previews
 * terminate symmetrically with the start dot.
 */
private fun destinationDot(context: Context, color: Int): Bitmap {
    val size = (36 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
    val bitmap = createBitmap(size, size)
    val canvas = AndroidCanvas(bitmap)
    val center = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = ColorUtils.setAlphaComponent(color, 48)
    canvas.drawCircle(center, center, center, paint)
    paint.color = color
    canvas.drawCircle(center, center, center * 0.54f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = center * 0.18f
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center * 0.54f, paint)
    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center * 0.20f, paint)
    return bitmap
}

@Composable
fun MapChrome(
    speedKmh: Int,
    over: Boolean,
    limit: Int?,
    trafficLight: TrafficLightInfo?,
    showSpeed: Boolean,
    trafficEnabled: Boolean,
    onToggleTraffic: () -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onRecenter: () -> Unit,
    chromeActive: Boolean = true,
    mapStyle: String = BaiduMapStyle.STYLE_CUSTOM,
    onSelectMapStyle: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val hasValidLimit = limit != null && limit > 0
    val normalizedStyle = BaiduMapStyle.normalize(mapStyle)
    var styleMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(chromeActive) {
        if (!chromeActive) {
            styleMenuExpanded = false
        }
    }
    BackHandler(enabled = styleMenuExpanded) {
        styleMenuExpanded = false
    }

    Box(modifier.fillMaxSize()) {
        // Top toolbar and traffic light share one vertical Column so they can never collide
        // horizontally on narrow 360dp screens or multi-direction junctions.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(start = SlmSpace.screenH, end = SlmSpace.screenH, top = SlmSpace.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SlmSpace.sm),
            ) {
                CollapseButton {
                    styleMenuExpanded = false
                    onClose()
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .height(SlmSpace.touchMin)
                        .slmFloatingCard(shape = SlmShapes.pill, strongBorder = true)
                        .slmPressable(
                            onClickLabel = "搜索目的地",
                            onClick = {
                                styleMenuExpanded = false
                                onOpenSearch()
                            },
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    SearchGlyph(color = colors.muted)
                    Text(
                        text = "搜索目的地",
                        color = colors.text,
                        style = SlmTypography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                SettingsButton(
                    onClick = {
                        styleMenuExpanded = false
                        onOpenSettings()
                    },
                    size = SlmSpace.touchMin,
                )
            }

            TrafficLightCapsule(
                info = trafficLight,
                compact = true,
                fromTop = true,
            )
        }

        // Bottom-left readout. It doubles as "close the map", so it must never render an
        // empty shell: with no live speed and no known limit the whole card is omitted
        // and the top-left collapse button remains the way back.
        if (showSpeed || hasValidLimit) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = SlmSpace.screenH, bottom = 18.dp)
                    .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
                    .animateContentSize(SlmMotion.motionOrSnap(reducedMotion, SlmMotion.snappySpring()))
                    .slmPressable(
                        onClickLabel = "返回巡航仪表盘",
                        onClick = {
                            styleMenuExpanded = false
                            onClose()
                        },
                    )
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showSpeed) {
                    Column {
                        Text(
                            text = speedKmh.toString(),
                            color = if (over) colors.red else colors.text,
                            style = SlmTypeTokens.heroNumber(36.sp, FontWeight.Light),
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = "KM/H",
                            color = colors.muted,
                            style = SlmTypography.labelSmall.copy(letterSpacing = 1.5.sp),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(top = 3.dp, start = 0.75.dp),
                        )
                    }
                    if (hasValidLimit) {
                        Spacer(Modifier.width(14.dp))
                    }
                }
                MiniLimitSign(limit, size = 46.dp)
            }
        }

        // Transparent tap-outside scrim while the map-style popover is open.
        if (styleMenuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        styleMenuExpanded = false
                    },
            )
        }

        // The legend describes the decorative fallback map; the live SDK map has no
        // route/camera/sign overlays, so keeping it would be misleading.
        if (!BaiduMapSdk.available) {
            MapLegend(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH, bottom = 18.dp),
            )
        } else {
            MapStylePopover(
                visible = styleMenuExpanded,
                selectedStyle = normalizedStyle,
                reducedMotion = reducedMotion,
                onSelect = { styleId ->
                    styleMenuExpanded = false
                    if (styleId != normalizedStyle) {
                        onSelectMapStyle(styleId)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH + 58.dp, bottom = 84.dp),
            )

            // Bottom-right utility stack: map style popover trigger, traffic toggle, and recenter.
            // Lives opposite the speed card and never appears on the home corner map.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = SlmSpace.screenH, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MapStyleButton(
                    expanded = styleMenuExpanded,
                    onClick = { styleMenuExpanded = !styleMenuExpanded },
                )
                TrafficToggleButton(
                    enabled = trafficEnabled,
                    onClick = {
                        styleMenuExpanded = false
                        onToggleTraffic()
                    },
                )
                LocateButton(
                    onClick = {
                        styleMenuExpanded = false
                        onRecenter()
                    },
                )
            }
        }
    }
}

@Composable
private fun MapStyleButton(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val borderColor by animateColorAsState(
        targetValue = if (expanded) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "mapStyleBtnBorder",
    )
    val iconTint by animateColorAsState(
        targetValue = if (expanded) colors.accent else colors.text,
        animationSpec = colorSpec,
        label = "mapStyleBtnIcon",
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .background(if (expanded) colors.accentDim else Color.Transparent, CircleShape)
            .border(if (expanded) 1.dp else 0.5.dp, borderColor, CircleShape)
            .semantics {
                contentDescription = "底图风格"
                stateDescription = if (expanded) "已展开" else "已收起"
            }
            .slmPressable(
                role = Role.Button,
                onClickLabel = "切换底图风格",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val stroke = Stroke(
                        width = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val topDiamond = Path().apply {
                        moveTo(size.width * 0.50f, size.height * 0.14f)
                        lineTo(size.width * 0.90f, size.height * 0.38f)
                        lineTo(size.width * 0.50f, size.height * 0.62f)
                        lineTo(size.width * 0.10f, size.height * 0.38f)
                        close()
                    }
                    val bottomChevron = Path().apply {
                        moveTo(size.width * 0.12f, size.height * 0.60f)
                        lineTo(size.width * 0.50f, size.height * 0.80f)
                        lineTo(size.width * 0.88f, size.height * 0.60f)
                    }
                    onDrawBehind {
                        drawPath(path = topDiamond, color = iconTint, style = stroke)
                        drawPath(path = bottomChevron, color = iconTint, style = stroke)
                    }
                },
        )
    }
}

@Composable
private fun MapStylePopover(
    visible: Boolean,
    selectedStyle: String,
    reducedMotion: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
    val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val enterScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.SnappySpring)
    val exitScale = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
    val origin = TransformOrigin(1f, 0.85f)
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(enterFade) + scaleIn(enterScale, initialScale = 0.92f, transformOrigin = origin),
        exit = fadeOut(exitFade) + scaleOut(exitScale, targetScale = 0.94f, transformOrigin = origin),
    ) {
        Column(
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = 148.dp)
                .slmFloatingCard(shape = SlmShapes.lg, strongBorder = true)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BaiduMapStyle.OPTIONS.forEach { option ->
                val selected = option.id == selectedStyle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(SlmShapes.md)
                        .background(if (selected) colors.accentDim else Color.Transparent)
                        .slmPressable(
                            role = Role.RadioButton,
                            onClickLabel = option.menuLabel,
                            onClick = { onSelect(option.id) },
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = option.menuLabel,
                        color = if (selected) colors.accent else colors.text,
                        style = SlmTypography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (selected) {
                        Spacer(Modifier.width(12.dp))
                        StyleCheckGlyph(color = colors.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleCheckGlyph(color: Color) {
    Spacer(
        modifier = Modifier
            .size(14.dp)
            .drawWithCache {
                val path = Path().apply {
                    moveTo(size.width * 0.16f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.78f)
                    lineTo(size.width * 0.86f, size.height * 0.24f)
                }
                val stroke = Stroke(
                    width = 1.9.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                onDrawBehind {
                    drawPath(path = path, color = color, style = stroke)
                }
            },
    )
}

@Composable
private fun TrafficToggleButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val borderColor by animateColorAsState(
        targetValue = if (enabled) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "trafficBtnBorder",
    )
    val housingTint by animateColorAsState(
        targetValue = if (enabled) colors.accent else colors.muted,
        animationSpec = colorSpec,
        label = "trafficBtnHousing",
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .background(if (enabled) colors.accentDim else Color.Transparent, CircleShape)
            .border(if (enabled) 1.dp else 0.5.dp, borderColor, CircleShape)
            .semantics {
                contentDescription = "实时路况"
                stateDescription = if (enabled) "开" else "关"
            }
            .slmPressable(
                role = Role.Switch,
                onClickLabel = if (enabled) "关闭实时路况" else "开启实时路况",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val redDot = if (enabled) colors.red else colors.muted.copy(alpha = 0.72f)
        val amberDot = if (enabled) colors.amber else colors.muted.copy(alpha = 0.72f)
        val greenDot = if (enabled) colors.green else colors.muted.copy(alpha = 0.72f)
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val strokeW = 1.8.dp.toPx()
                    val stroke = Stroke(width = strokeW)
                    val boxW = size.width * 0.52f
                    val boxH = size.height * 0.90f
                    val left = (size.width - boxW) / 2f
                    val top = (size.height - boxH) / 2f
                    val corner = CornerRadius(boxW * 0.42f, boxW * 0.42f)
                    val cx = size.width / 2f
                    val dotR = size.width * 0.105f
                    onDrawBehind {
                        drawRoundRect(
                            color = housingTint,
                            topLeft = Offset(left, top),
                            size = Size(boxW, boxH),
                            cornerRadius = corner,
                            style = stroke,
                        )
                        drawCircle(color = redDot, radius = dotR, center = Offset(cx, top + boxH * 0.25f))
                        drawCircle(color = amberDot, radius = dotR, center = Offset(cx, top + boxH * 0.50f))
                        drawCircle(color = greenDot, radius = dotR, center = Offset(cx, top + boxH * 0.75f))
                    }
                },
        )
    }
}

@Composable
private fun SearchGlyph(color: Color) {
    Spacer(
        modifier = Modifier
            .size(15.dp)
            .drawWithCache {
                val r = size.minDimension * 0.34f
                val cx = size.width * 0.44f
                val cy = size.height * 0.44f
                val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                val handleStart = Offset(cx + r * 0.72f, cy + r * 0.72f)
                val handleEnd = Offset(size.width * 0.88f, size.height * 0.88f)
                onDrawBehind {
                    drawCircle(color = color, radius = r, center = Offset(cx, cy), style = stroke)
                    drawLine(
                        color = color,
                        start = handleStart,
                        end = handleEnd,
                        strokeWidth = stroke.width,
                        cap = StrokeCap.Round,
                    )
                }
            },
    )
}

@Composable
private fun LocateButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalSlmColors.current
    val tint = colors.accent
    Box(
        modifier = modifier
            .size(48.dp)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .semantics { contentDescription = "回到当前位置" }
            .slmPressable(
                onClickLabel = "回到当前位置",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(22.dp)
                .drawWithCache {
                    val r = size.minDimension / 2f
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val strokeW = 2.dp.toPx()
                    val stroke = Stroke(strokeW)
                    val ticks = listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f).map { (dx, dy) ->
                        Offset(c.x + dx * r * 0.62f, c.y + dy * r * 0.62f) to
                            Offset(c.x + dx * r * 0.98f, c.y + dy * r * 0.98f)
                    }
                    onDrawBehind {
                        drawCircle(color = tint, radius = r * 0.42f, center = c, style = stroke)
                        drawCircle(color = tint, radius = r * 0.11f, center = c)
                        ticks.forEach { (start, end) ->
                            drawLine(
                                color = tint,
                                start = start,
                                end = end,
                                strokeWidth = strokeW,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                },
        )
    }
}

@Composable
private fun CollapseButton(onClose: () -> Unit) {
    val colors = LocalSlmColors.current
    val iconColor = colors.text
    Box(
        modifier = Modifier
            .size(SlmSpace.touchMin)
            .slmFloatingCard(shape = CircleShape, strongBorder = true)
            .semantics { contentDescription = "收起地图" }
            .slmPressable(
                onClickLabel = "收起地图",
                onClick = onClose,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Spacer(
            modifier = Modifier
                .size(20.dp)
                .drawWithCache {
                    val path = Path().apply {
                        moveTo(size.width * 0.62f, size.height * 0.20f)
                        lineTo(size.width * 0.34f, size.height * 0.50f)
                        lineTo(size.width * 0.62f, size.height * 0.80f)
                    }
                    val stroke = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    onDrawBehind {
                        drawPath(path, iconColor, style = stroke)
                    }
                },
        )
    }
}

@Composable
private fun MapLegend(modifier: Modifier = Modifier) {
    val colors = LocalSlmColors.current
    Row(
        modifier = modifier
            .slmFloatingCard(shape = SlmShapes.md, strongBorder = false)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(width = 14.dp, height = 4.dp)
                .clip(CircleShape)
                .background(colors.accent),
        )
        Text(
            text = "当前路线",
            color = colors.muted,
            style = SlmTypography.labelSmall,
            maxLines = 1,
            softWrap = false,
        )
    }
}