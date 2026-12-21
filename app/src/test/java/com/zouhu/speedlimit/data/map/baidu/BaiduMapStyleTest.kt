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

    @Test
    fun `bundled sty assets backfill mid-zoom passage fids in sorted order to prevent theme-switch leaks`() {
        val assetsDir = resolveAssetsDir()
        val requiredMidZoomFids = listOf(60529L, 61728L, 61730L, 61731L, 61732L, 61733L, 61734L, 71553L)
        for (asset in listOf(BaiduMapStyle.ASSET_LIGHT, BaiduMapStyle.ASSET_DARK)) {
            val bytes = File(assetsDir, asset).readBytes()
            val levels = extractLevels(bytes)
            assertEquals("$asset should have 25 zoom levels", 25, levels.size)

            // Every level's fid table must stay strictly sorted with no duplicate fids.
            for ((idx, entries) in levels.withIndex()) {
                val fids = entries.map { it.first }
                assertEquals("$asset lvl[$idx] fids must be sorted ascending", fids.sorted(), fids)
                assertEquals("$asset lvl[$idx] must not contain duplicate fids", fids.size, fids.toSet().size)
            }

            // lvl_idx 14 (z16) and 15 (z17) cover MAP_DEFAULT_ZOOM = 16.8f.
            for (lvlIdx in listOf(14, 15)) {
                val map = levels[lvlIdx].toMap()
                for (fid in requiredMidZoomFids) {
                    assertTrue("$asset lvl[$lvlIdx] missing backfilled fid=$fid", map.containsKey(fid))
                }
            }
            // High-zoom 3D median fid 501723 must also be covered at lvl_idx 17 (z19) and 18 (z20).
            assertTrue("$asset lvl[17] missing fid=501723", levels[17].toMap().containsKey(501723L))
            assertTrue("$asset lvl[18] missing fid=501723", levels[18].toMap().containsKey(501723L))
        }
    }

    @Test
    fun `bundled sty assets harmonize high-zoom road medians and triangular islands for light and dark`() {
        val assetsDir = resolveAssetsDir()
        val lightBytes = File(assetsDir, BaiduMapStyle.ASSET_LIGHT).readBytes()
        val darkBytes = File(assetsDir, BaiduMapStyle.ASSET_DARK).readBytes()

        val expectedLightGreen = 0xFFDDE6DCL // #DCE6DD
        val expectedLightCurb = 0xFFE8E1DCL  // #DCE1E8
        val expectedDarkGreen = 0xFF242A1FL  // #1F2A24
        val expectedDarkCurb = 0xFF3E322CL   // #2C323E

        assertHighZoomRoadGreen(
            styBytes = lightBytes,
            label = "light",
            expectedGreenAbgr = expectedLightGreen,
            expectedCurbAbgr = expectedLightCurb,
        )
        assertHighZoomRoadGreen(
            styBytes = darkBytes,
            label = "dark",
            expectedGreenAbgr = expectedDarkGreen,
            expectedCurbAbgr = expectedDarkCurb,
        )
    }

    private fun assertHighZoomRoadGreen(
        styBytes: ByteArray,
        label: String,
        expectedGreenAbgr: Long,
        expectedCurbAbgr: Long,
    ) {
        val levels = extractLevels(styBytes)
        val pool = extractStylePool(styBytes)

        // 3D extruded road median fid 501723 at lvl_idx 17..18 (z19..z20)
        val medianSid = levels[18].toMap()[501723L]
        assertTrue("$label missing 501723 sid at lvl[18]", medianSid != null)
        val (mType, mFields) = pool[medianSid]!!
        assertEquals("$label 501723 should be type 6", 6, mType)
        assertEquals("$label 501723 top fill should be harmonized", expectedGreenAbgr, mFields[7])
        assertEquals("$label 501723 side curb f6 should be harmonized", expectedCurbAbgr, mFields[6])
        assertEquals("$label 501723 side curb f8 should be harmonized", expectedCurbAbgr, mFields[8])

        // Flat high-zoom triangular island & median polygons (501778, 501785, 61848..61949)
        for (fid in listOf(501778L, 501785L, 61848L, 61943L, 502438L, 503675L, 503676L)) {
            val sid = levels[18].toMap()[fid]
            assertTrue("$label missing fid=$fid at lvl[18]", sid != null)
            val (pType, pFields) = pool[sid]!!
            assertEquals("$label fid=$fid should be polygon type 5", 5, pType)
            assertEquals("$label fid=$fid fill should be harmonized", expectedGreenAbgr, pFields[2])
            assertEquals("$label fid=$fid stroke should be harmonized", expectedGreenAbgr, pFields[3])
        }
    }

    private fun extractLevels(styBytes: ByteArray): List<List<Pair<Long, Long>>> {
        val top = parseProtoFields(styBytes)
        return top.filter { it.first == 2 && it.second == 2 }.map { (_, _, value) ->
            parseProtoFields(value as ByteArray)
                .filter { it.first == 1 && it.second == 2 }
                .mapNotNull { (_, _, entryBytes) ->
                    val ef = parseProtoFields(entryBytes as ByteArray)
                        .filter { it.second == 0 }
                        .associate { it.first to (it.third as Long) }
                    val fid = ef[1]
                    val sid = ef[2]
                    if (fid != null && sid != null) fid to sid else null
                }
        }
    }

    private fun extractStylePool(styBytes: ByteArray): Map<Long, Pair<Int, Map<Int, Long>>> {
        val top = parseProtoFields(styBytes)
        val poolBytes = top.first { it.first == 3 && it.second == 2 }.third as ByteArray
        val result = HashMap<Long, Pair<Int, Map<Int, Long>>>()
        for ((pfn, pwt, pval) in parseProtoFields(poolBytes)) {
            if (pwt != 2) continue
            val fields = parseProtoFields(pval as ByteArray)
                .filter { it.second == 0 }
                .associate { it.first to (it.third as Long) }
            val sid = fields[1] ?: continue
            result[sid] = pfn to fields
        }
        return result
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
