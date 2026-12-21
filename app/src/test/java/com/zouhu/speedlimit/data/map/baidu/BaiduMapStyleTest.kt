package com.zouhu.speedlimit.data.map.baidu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BaiduMapStyleTest {

    @Test
    fun `normalize defaults unknown and legacy aliases to custom style`() {
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize(null))
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize(""))
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize("  "))
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize("vela"))
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize("VELA"))
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize("velora"))
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize("custom"))
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.normalize("satellite"))
        assertEquals(BaiduMapStyle.STYLE_STANDARD, BaiduMapStyle.normalize("standard"))
        assertEquals(BaiduMapStyle.STYLE_STANDARD, BaiduMapStyle.normalize(" STANDARD "))
    }

    @Test
    fun `options expose two popover entries with custom default first`() {
        assertEquals(2, BaiduMapStyle.OPTIONS.size)
        assertEquals(BaiduMapStyle.STYLE_CUSTOM, BaiduMapStyle.OPTIONS[0].id)
        assertEquals("极简自定义", BaiduMapStyle.OPTIONS[0].menuLabel)
        assertEquals(BaiduMapStyle.STYLE_STANDARD, BaiduMapStyle.OPTIONS[1].id)
        assertEquals("百度标准", BaiduMapStyle.OPTIONS[1].menuLabel)
    }

    @Test
    fun `resolve selects light and dark offline sty assets when custom style is active`() {
        val light = BaiduMapStyle.resolve(
            mapStyle = BaiduMapStyle.STYLE_CUSTOM,
            darkMap = false,
            navActive = false,
        )
        assertTrue(light.customEnabled)
        assertEquals(BaiduMapStyle.ASSET_LIGHT, light.assetName)
        assertEquals("custom:light:${BaiduMapStyle.ASSET_LIGHT}", light.signature)

        val dark = BaiduMapStyle.resolve(
            mapStyle = BaiduMapStyle.STYLE_CUSTOM,
            darkMap = true,
            navActive = false,
        )
        assertTrue(dark.customEnabled)
        assertEquals(BaiduMapStyle.ASSET_DARK, dark.assetName)
        assertEquals("custom:dark:${BaiduMapStyle.ASSET_DARK}", dark.signature)
    }

    @Test
    fun `resolve disables custom style for standard option and during active navigation`() {
        val stdLight = BaiduMapStyle.resolve(
            mapStyle = BaiduMapStyle.STYLE_STANDARD,
            darkMap = false,
            navActive = false,
        )
        assertFalse(stdLight.customEnabled)
        assertNull(stdLight.assetName)
        assertEquals("standard:light", stdLight.signature)

        val stdDark = BaiduMapStyle.resolve(
            mapStyle = BaiduMapStyle.STYLE_STANDARD,
            darkMap = true,
            navActive = false,
        )
        assertFalse(stdDark.customEnabled)
        assertNull(stdDark.assetName)
        assertEquals("standard:dark", stdDark.signature)

        // Navigation always hands rendering back to Baidu's standard day/night nav palette.
        val navCustomDay = BaiduMapStyle.resolve(
            mapStyle = BaiduMapStyle.STYLE_CUSTOM,
            darkMap = false,
            navActive = true,
        )
        assertFalse(navCustomDay.customEnabled)
        assertNull(navCustomDay.assetName)
        assertEquals("nav:light", navCustomDay.signature)

        val navCustomNight = BaiduMapStyle.resolve(
            mapStyle = BaiduMapStyle.STYLE_CUSTOM,
            darkMap = true,
            navActive = true,
        )
        assertFalse(navCustomNight.customEnabled)
        assertNull(navCustomNight.assetName)
        assertEquals("nav:dark", navCustomNight.signature)
    }

    @Test
    fun `bundled light and dark offline sty assets exist and are non-empty`() {
        val assetsDir = resolveAssetsDir()
        val lightFile = File(assetsDir, BaiduMapStyle.ASSET_LIGHT)
        val darkFile = File(assetsDir, BaiduMapStyle.ASSET_DARK)
        assertTrue("Missing ${lightFile.path}", lightFile.isFile && lightFile.length() > 0L)
        assertTrue("Missing ${darkFile.path}", darkFile.isFile && darkFile.length() > 0L)
    }

    @Test
    fun `bundled sty assets strip legacy water1-3 textures that turn high-zoom rivers black on SDK 9`() {
        val assetsDir = resolveAssetsDir()
        for (asset in listOf(BaiduMapStyle.ASSET_LIGHT, BaiduMapStyle.ASSET_DARK)) {
            val bytes = File(assetsDir, asset).readBytes()
            val latin1 = String(bytes, Charsets.ISO_8859_1)
            assertFalse("$asset still contains MapRes/water1", latin1.contains("MapRes/water1"))
            assertFalse("$asset still contains MapRes/water2", latin1.contains("MapRes/water2"))
            assertFalse("$asset still contains MapRes/water3", latin1.contains("MapRes/water3"))
        }
    }

    @Test
    fun `bundled sty assets keep road label font sizes compact and tone down dark bridge polygons`() {
        val assetsDir = resolveAssetsDir()
        val lightBytes = File(assetsDir, BaiduMapStyle.ASSET_LIGHT).readBytes()
        val darkBytes = File(assetsDir, BaiduMapStyle.ASSET_DARK).readBytes()

        val lightMaxRoadFont = maxRoadTextFontSize(lightBytes, expectedColorAbgr = 0xFF66584EL)
        val darkMaxRoadFont = maxRoadTextFontSize(darkBytes, expectedColorAbgr = 0xFFC5B4AAL)
        assertTrue("Light road labels should be compact (<=21), got $lightMaxRoadFont", lightMaxRoadFont in 1..21)
        assertTrue("Dark road labels should be compact (<=21), got $darkMaxRoadFont", darkMaxRoadFont in 1..21)

        // Ensure daytime #D3DDF0 (ABGR 0xFFF0DDD3) bridge polygons are toned down in dark style.
        assertFalse(
            "Dark style still contains bright #D3DDF0 bridge polygon fill",
            hasPolygonFillColor(darkBytes, targetAbgr = 0xFFF0DDD3L),
        )
    }

    private fun resolveAssetsDir(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets"),
        )
        val dir = candidates.firstOrNull { it.isDirectory }
        assertTrue("Expected assets directory in $candidates", dir != null)
        return dir!!
    }

    private fun maxRoadTextFontSize(styBytes: ByteArray, expectedColorAbgr: Long): Int {
        // Core urban road feature IDs (arterial / local / highway / expressway labels).
        val coreRoadFids = setOf(510L, 514L, 60020L, 60739L, 60741L, 60744L, 60764L, 60799L, 60800L, 60814L)
        val top = parseProtoFields(styBytes)
        val roadSids = mutableSetOf<Long>()
        for ((fn, wt, value) in top) {
            if (fn == 2 && wt == 2) {
                for ((lfn, lwt, lval) in parseProtoFields(value as ByteArray)) {
                    if (lfn == 1 && lwt == 2) {
                        val ef = parseProtoFields(lval as ByteArray).filter { it.second == 0 }
                            .associate { it.first to (it.third as Long) }
                        if (ef[1] in coreRoadFids) {
                            ef[2]?.let { roadSids += it }
                        }
                    }
                }
            }
        }
        val poolBytes = top.first { it.first == 3 && it.second == 2 }.third as ByteArray
        var maxSize = 0
        for ((pfn, pwt, pval) in parseProtoFields(poolBytes)) {
            if (pfn == 2 && pwt == 2) {
                val tf = parseProtoFields(pval as ByteArray).filter { it.second == 0 }
                    .associate { it.first to (it.third as Long) }
                if (tf[1] in roadSids && tf[2] == expectedColorAbgr) {
                    val size = (tf[5] ?: 0L).toInt()
                    if (size > maxSize) maxSize = size
                }
            }
        }
        return maxSize
    }

    private fun hasPolygonFillColor(styBytes: ByteArray, targetAbgr: Long): Boolean {
        val top = parseProtoFields(styBytes)
        val poolBytes = top.first { it.first == 3 && it.second == 2 }.third as ByteArray
        for ((pfn, pwt, pval) in parseProtoFields(poolBytes)) {
            if (pfn == 5 && pwt == 2) {
                val pf = parseProtoFields(pval as ByteArray).filter { it.second == 0 }
                    .associate { it.first to (it.third as Long) }
                if (pf[2] == targetAbgr) return true
            }
        }
        return false
    }

    private fun parseProtoFields(buf: ByteArray): List<Triple<Int, Int, Any>> {
        val out = ArrayList<Triple<Int, Int, Any>>()
        var i = 0
        while (i < buf.size) {
            val (tag, next1) = readVarint(buf, i)
            i = next1
            val fn = (tag ushr 3).toInt()
            val wt = (tag and 7L).toInt()
            when (wt) {
                0 -> {
                    val (v, next2) = readVarint(buf, i)
                    i = next2
                    out += Triple(fn, wt, v)
                }
                1 -> {
                    out += Triple(fn, wt, buf.copyOfRange(i, i + 8))
                    i += 8
                }
                2 -> {
                    val (len, next2) = readVarint(buf, i)
                    val end = next2 + len.toInt()
                    out += Triple(fn, wt, buf.copyOfRange(next2, end))
                    i = end
                }
                5 -> {
                    out += Triple(fn, wt, buf.copyOfRange(i, i + 4))
                    i += 4
                }
                else -> error("Unexpected protobuf wire type $wt")
            }
        }
        return out
    }

    private fun readVarint(buf: ByteArray, start: Int): Pair<Long, Int> {
        var i = start
        var shift = 0
        var result = 0L
        while (i < buf.size) {
            val b = buf[i++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result to i
            shift += 7
        }
        error("Truncated protobuf varint")
    }
}
