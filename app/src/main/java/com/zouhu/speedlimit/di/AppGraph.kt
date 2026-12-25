package com.zouhu.speedlimit.di

import android.content.Context
import com.zouhu.speedlimit.data.location.LocationRepository
import com.zouhu.speedlimit.data.log.CameraTrace
import com.zouhu.speedlimit.data.map.baidu.BaiduCruiseApi
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.service.ServiceStatusStore
import com.zouhu.speedlimit.data.settings.SettingsRepository
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.provider.NoOpProvider
import com.zouhu.speedlimit.provider.SpeedLimitProvider
import com.zouhu.speedlimit.provider.baidu.BaiduCruiseProvider
import com.zouhu.speedlimit.provider.baidu.BaiduHorizonProvider
import com.zouhu.speedlimit.provider.baidu.MergedBaiduProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lightweight process-wide navigation runtime snapshot for diagnostics (holds no Activity/View). */
data class NavRuntimeSnapshot(
    val naviInited: Boolean = false,
    val planning: Boolean = false,
    val guideActive: Boolean = false,
    val status: String = "导航未初始化",
)

object AppGraph {
    val providerFlow = MutableStateFlow<SpeedLimitProvider>(NoOpProvider())
    val provider: SpeedLimitProvider get() = providerFlow.value
    private val _navRuntime = MutableStateFlow(NavRuntimeSnapshot())
    val navRuntime: StateFlow<NavRuntimeSnapshot> = _navRuntime.asStateFlow()

    fun updateNavRuntime(transform: (NavRuntimeSnapshot) -> NavRuntimeSnapshot) {
        _navRuntime.update(transform)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile
    private var locationRepo: LocationRepository? = null
    @Volatile
    private var settingsRepo: SettingsRepository? = null
    private var initialized = false
    private var uiOwners = 0
    @Volatile
    private var serviceActive = false
    @Volatile
    private var currentNavRoute: List<NavPoint> = emptyList()
    @Volatile
    private var currentNavSpeedLimit: Int? = null
    val isServiceActive: Boolean get() = serviceActive
    private val active: Boolean get() = uiOwners > 0 || serviceActive

    fun updateNavRoute(route: List<NavPoint>) {
        currentNavRoute = route
        provider.updateNavRoute(route)
    }

    fun updateNavSpeedLimit(limitKmh: Int?) {
        currentNavSpeedLimit = limitKmh
        provider.updateNavSpeedLimit(limitKmh)
    }

    fun locationRepository(context: Context): LocationRepository =
        locationRepo ?: synchronized(this) {
            locationRepo ?: LocationRepository(context.applicationContext).also { locationRepo = it }
        }

    fun settingsRepository(context: Context): SettingsRepository =
        settingsRepo ?: synchronized(this) {
            settingsRepo ?: SettingsRepository(context.applicationContext).also { settingsRepo = it }
        }

    private fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        // Size-bounded trace (2 MB x 2) enabled across builds for troubleshooting.
        // Kept here so the trace file exists before the first cruise request and survives provider switches.
        CameraTrace.init(context.applicationContext)
        scope.launch {
            // Migrate the old plaintext no-backup AK before the settings flow starts.
            settingsRepository(context).migrateLegacySecrets()
            // Direct-only by product decision: no gateway/remote provider path.
            settingsRepository(context).settings
                .map { it.directAk }
                .distinctUntilChanged()
                .collect { ak -> useDirect(ak) }
        }
    }

    private fun startProvider(feedCachedFix: Boolean) {
        provider.connect()
        provider.startCruise()
        val navRoute = currentNavRoute
        if (navRoute.isNotEmpty()) provider.updateNavRoute(navRoute)
        currentNavSpeedLimit?.let { provider.updateNavSpeedLimit(it) }
        if (feedCachedFix) locationRepo?.latest?.value?.let { provider.updateLocation(it) }
    }

    private fun stopIfUnused() {
        if (!active) {
            provider.stopCruise()
            provider.disconnect()
        }
    }

    fun attachUi(context: Context) {
        val wasActive = active
        uiOwners++
        initialize(context.applicationContext)
        if (!wasActive) startProvider(feedCachedFix = serviceActive)
    }

    fun detachUi() {
        uiOwners = (uiOwners - 1).coerceAtLeast(0)
        stopIfUnused()
    }

    fun attachService(context: Context) {
        val wasActive = active
        val wasServiceActive = serviceActive
        serviceActive = true
        initialize(context.applicationContext)
        if (!wasActive) {
            startProvider(feedCachedFix = true)
        } else if (!wasServiceActive) {
            locationRepo?.latest?.value?.let { provider.updateLocation(it) }
        }
    }

    fun detachService() {
        serviceActive = false
        // Invalidate live road data when GPS stops, even if an activity still owns the provider.
        provider.updateLocation(com.zouhu.speedlimit.domain.model.GpsSample())
        stopIfUnused()
    }

    private fun switchProvider(next: SpeedLimitProvider) {
        val old = provider
        if (old === next) return
        old.stopCruise()
        old.disconnect()
        // `disconnect` stays reconnectable; `close` terminates the merged collectors so
        // an AK switch does not leak the previous provider pair (VA-P04).
        old.close()
        providerFlow.value = next
        // Reset after the old provider's stop callbacks, otherwise a stale
        // "IDLE" can overwrite the new "CONNECTING"/"UNCONFIGURED" state.
        ServiceStatusStore.reset(configured = next !is NoOpProvider)
        if (active) startProvider(feedCachedFix = serviceActive)
    }

    fun useDirect(ak: String) {
        if (ak.isBlank()) {
            android.util.Log.w("VeloraProvider", "cruise AK is empty; limits/lanes/lights disabled")
            NavTrace.log("PROVIDER", "mode=noop reason=serverAkEmpty")
            switchProvider(NoOpProvider())
            return
        }
        android.util.Log.i("VeloraProvider", "direct cruise AK configured")
        NavTrace.log("PROVIDER", "mode=direct akLen=${ak.trim().length}")
        val http = BaiduCruiseProvider(BaiduCruiseApi(ak, trace = CameraTrace), trace = CameraTrace)
        val horizon = BaiduHorizonProvider(ak)
        switchProvider(MergedBaiduProvider(http, horizon))
    }

}
