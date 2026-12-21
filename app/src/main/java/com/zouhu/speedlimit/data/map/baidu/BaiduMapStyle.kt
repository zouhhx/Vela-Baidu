package com.zouhu.speedlimit.data.map.baidu

import android.content.Context
import com.zouhu.speedlimit.data.nav.NavTrace
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Baidu map visual style policy & offline `.sty` file resolver.
 *
 * Keeps the pure style-selection state machine JVM-testable while isolating Android asset
 * extraction into [BaiduMapStyleFiles].
 *
 * Baidu Map-Navi 9.0.2 bytecode facts:
 * - `TextureMapView.setMapCustomStylePath(path)` requires an existing local file ending in `.sty`
 *   and does NOT auto-enable custom rendering; callers must pair it with
 *   `TextureMapView.setMapCustomStyleEnable(true)`.
 * - Static `TextureMapView.setCustomMapStylePath` / `setMapCustomEnable` are ignored/no-ops in 9.0.2.
 * - During active guidance (`navActive == true`), custom `.sty` is disabled so Baidu's shared
 *   native nav engine renders its standard day/night navigation palette cleanly.
 */
object BaiduMapStyle {
    const val STYLE_CUSTOM = "vela"
    const val STYLE_STANDARD = "standard"

    const val ASSET_LIGHT = "vela_map_light.sty"
    const val ASSET_DARK = "vela_map_dark.sty"

    /** Bump whenever bundled `.sty` assets change so cached files refresh automatically. */
    internal const val CACHE_VERSION = 1

    val VALID_STYLES: Set<String> = setOf(STYLE_CUSTOM, STYLE_STANDARD)

    data class Option(
        val id: String,
        val menuLabel: String,
    )

    val OPTIONS: List<Option> = listOf(
        Option(id = STYLE_CUSTOM, menuLabel = "极简自定义"),
        Option(id = STYLE_STANDARD, menuLabel = "百度标准"),
    )

    data class ResolvedStyle(
        val styleId: String,
        val darkMap: Boolean,
        val navActive: Boolean,
        val customEnabled: Boolean,
        val assetName: String?,
        val signature: String,
    )

    /** Normalize persisted/external values; unknown or legacy aliases fall back to [STYLE_CUSTOM]. */
    fun normalize(raw: String?): String = when (raw?.trim()?.lowercase()) {
        STYLE_STANDARD -> STYLE_STANDARD
        STYLE_CUSTOM, "velora", "custom", null, "" -> STYLE_CUSTOM
        else -> STYLE_CUSTOM
    }

    /**
     * Resolve the effective Baidu map rendering style for the current state.
     *
     * - Navigation active: always disables custom `.sty` and hands palette control to Baidu's
     *   native day/night guidance styling.
     * - Browse / home / preview with [STYLE_CUSTOM]: selects the matching light/dark offline `.sty`.
     * - Browse / home / preview with [STYLE_STANDARD]: uses Baidu's standard vector theme.
     */
    fun resolve(
        mapStyle: String?,
        darkMap: Boolean,
        navActive: Boolean,
    ): ResolvedStyle {
        val normalized = normalize(mapStyle)
        val tone = if (darkMap) "dark" else "light"
        if (navActive) {
            return ResolvedStyle(
                styleId = normalized,
                darkMap = darkMap,
                navActive = true,
                customEnabled = false,
                assetName = null,
                signature = "nav:$tone",
            )
        }
        if (normalized == STYLE_CUSTOM) {
            val asset = if (darkMap) ASSET_DARK else ASSET_LIGHT
            return ResolvedStyle(
                styleId = STYLE_CUSTOM,
                darkMap = darkMap,
                navActive = false,
                customEnabled = true,
                assetName = asset,
                signature = "custom:$tone:$asset",
            )
        }
        return ResolvedStyle(
            styleId = STYLE_STANDARD,
            darkMap = darkMap,
            navActive = false,
            customEnabled = false,
            assetName = null,
            signature = "standard:$tone",
        )
    }
}

/**
 * Extracts bundled `.sty` assets once per [BaiduMapStyle.CACHE_VERSION] into `filesDir/map_styles`
 * and keeps absolute paths cached in memory so theme/style switches pay zero repeated disk I/O.
 */
object BaiduMapStyleFiles {
    private val cachedPaths = ConcurrentHashMap<String, String>()
    private val extractLock = Any()

    fun resolvePath(context: Context, assetName: String): String? {
        cachedPaths[assetName]?.let { existing ->
            val file = File(existing)
            if (file.isFile && file.length() > 0L) return existing
        }
        val appContext = context.applicationContext ?: context
        return synchronized(extractLock) {
            cachedPaths[assetName]?.let { existing ->
                val file = File(existing)
                if (file.isFile && file.length() > 0L) return@synchronized existing
            }
            extractAsset(appContext, assetName)?.also { path ->
                cachedPaths[assetName] = path
            }
        }
    }

    /** Pre-extract both light and dark `.sty` files off the main thread for instant switching. */
    fun prewarm(context: Context) {
        resolvePath(context, BaiduMapStyle.ASSET_LIGHT)
        resolvePath(context, BaiduMapStyle.ASSET_DARK)
    }

    private fun extractAsset(context: Context, assetName: String): String? {
        val rootDir = File(context.filesDir, "map_styles")
        val versionDirName = "v${BaiduMapStyle.CACHE_VERSION}"
        val targetDir = File(rootDir, versionDirName)
        val targetFile = File(targetDir, assetName)
        if (targetFile.isFile && targetFile.length() > 0L) {
            return targetFile.absolutePath
        }
        return runCatching {
            if (!targetDir.exists()) targetDir.mkdirs()
            // Clean up older cache versions once a new version directory is created.
            rootDir.listFiles()?.forEach { child ->
                if (child.isDirectory && child.name != versionDirName) {
                    child.deleteRecursively()
                }
            }
            val tmpFile = File(targetDir, "$assetName.tmp")
            context.assets.open(assetName).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                    output.flush()
                }
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            if (targetFile.isFile && targetFile.length() > 0L) {
                NavTrace.log("STYLE", "extracted $assetName (${targetFile.length()}B)")
                targetFile.absolutePath
            } else {
                null
            }
        }.onFailure {
            NavTrace.log("STYLE", "extract $assetName failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrNull()
    }
}
