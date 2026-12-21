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
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets"),
        )
        val assetsDir = candidates.firstOrNull { it.isDirectory }
        assertTrue("Expected assets directory in $candidates", assetsDir != null)
        val lightFile = File(assetsDir!!, BaiduMapStyle.ASSET_LIGHT)
        val darkFile = File(assetsDir, BaiduMapStyle.ASSET_DARK)
        assertTrue("Missing ${lightFile.path}", lightFile.isFile && lightFile.length() > 0L)
        assertTrue("Missing ${darkFile.path}", darkFile.isFile && darkFile.length() > 0L)
    }
}
