package app.hapi.companion.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 四套配色家族、曜夜明暗双版与旧极光偏好的迁移。 */
class HapiThemePaletteTest {

    @Test
    fun `four palettes remain and legacy aurora migrates to graphite`() {
        assertEquals(
            listOf(
                HapiPalette.GRAPHITE,
                HapiPalette.STUDY,
                HapiPalette.SKY,
                HapiPalette.OBSIDIAN,
            ),
            HapiPalette.entries,
        )
        assertEquals("graphite", HapiPalette.GRAPHITE.storageKey)
        assertEquals(HapiPalette.GRAPHITE, HapiPalette.fromStorageKey("aurora"))
        assertEquals(HapiPalette.GRAPHITE, HapiPalette.fromStorageKey("nonsense"))
        assertEquals(HapiPalette.OBSIDIAN, HapiPalette.fromStorageKey("obsidian"))
    }

    @Test
    fun `obsidian light scheme is an ivory counterpart of the black one`() {
        val expected = LightColorScheme.copy(
            primary = Color(0xFF8A6B2E),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0x248A6B2E),
            onPrimaryContainer = Color(0xFF33270C),
            background = Color(0xFFF2F0EA),
            onBackground = Color(0xFF1A1813),
            surface = Color(0xFFF2F0EA),
            onSurface = Color(0xFF1A1813),
            surfaceVariant = Color(0xFFEAE6DB),
            onSurfaceVariant = Color(0xFF5F5A4E),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFBF9F4),
            surfaceContainer = Color(0xFFF6F3EB),
            surfaceContainerHigh = Color(0xFFEFEBE1),
            surfaceContainerHighest = Color(0xFFE7E2D5),
            surfaceBright = Color(0xFFFFFFFF),
            surfaceDim = Color(0xFFDDD6C7),
            outline = Color(0xFFC9C1AF),
            outlineVariant = Color(0xFFE2DCCE),
            secondary = Color(0xFF6B6355),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE9E2D2),
            onSecondaryContainer = Color(0xFF24211A),
            inverseSurface = Color(0xFF2A2720),
            inverseOnSurface = Color(0xFFF6F2E8),
        )
        val tokens = hapiThemeTokens(HapiPalette.OBSIDIAN, dark = false)
        assertFalse(tokens.dark)
        assertSchemeEquals(expected, tokens.scheme)
    }

    @Test
    fun `obsidian dark scheme stays black with candle gold`() {
        val expected = DarkColorScheme.copy(
            primary = Color(0xFFD4B26A),
            onPrimary = Color(0xFF241A05),
            primaryContainer = Color(0x29D4B26A),
            onPrimaryContainer = Color(0xFFF3E2C4),
            background = Color(0xFF060608),
            onBackground = Color(0xFFECE6D9),
            surface = Color(0xFF060608),
            onSurface = Color(0xFFECE6D9),
            surfaceVariant = Color(0xFF19191E),
            onSurfaceVariant = Color(0xFFA29C8E),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF121216),
            surfaceContainer = Color(0xFF16161A),
            surfaceContainerHigh = Color(0xFF1B1B20),
            surfaceContainerHighest = Color(0xFF222228),
            surfaceBright = Color(0xFF222228),
            surfaceDim = Color(0xFF000000),
            outline = Color(0xFF3A362D),
            outlineVariant = Color(0xFF232320),
            secondary = Color(0xFFB5AF9F),
            onSecondary = Color(0xFF121212),
            secondaryContainer = Color(0xFF1B1B1E),
            onSecondaryContainer = Color(0xFFECE6D9),
            inverseSurface = Color(0xFFECE6D9),
            inverseOnSurface = Color(0xFF1A1A1A),
        )
        val tokens = hapiThemeTokens(HapiPalette.OBSIDIAN, dark = true)
        assertTrue(tokens.dark)
        assertSchemeEquals(expected, tokens.scheme)
    }

    @Test
    fun `obsidian keeps mode specific signature and bubble roles`() {
        val light = hapiThemeTokens(HapiPalette.OBSIDIAN, dark = false)
        val dark = hapiThemeTokens(HapiPalette.OBSIDIAN, dark = true)

        assertEquals(LightSemantic, light.semantic)
        assertEquals(DarkSemantic, dark.semantic)
        assertEquals(Color(0xFF8C6F32), light.extended.signature)
        assertEquals(Color(0xFFC9A96E), dark.extended.signature)
        assertEquals(Color(0xADE9DFC7), light.extended.userBubble)
        assertEquals(Color(0xFF332B18), light.extended.onUserBubble)
        assertEquals(Color(0xFFFFFFFF), light.extended.agentBubble)
        assertEquals(Color(0xFF1A1813), light.extended.onAgentBubble)
        assertEquals(Color(0x992C2415), dark.extended.userBubble)
        assertEquals(Color(0xFFF3E5C4), dark.extended.onUserBubble)
        assertEquals(Color(0xFF08080A), dark.extended.agentBubble)
        assertEquals(Color(0xFFECE6D9), dark.extended.onAgentBubble)
    }

    @Test
    fun `obsidian light backdrop is static ivory with a gold floor light`() {
        val light = hapiThemeTokens(HapiPalette.OBSIDIAN, dark = false).backdrop
        assertEquals(Color(0xFFF2F0EA), light.top)
        assertEquals(Color(0xFFEAE4D7), light.bottom)
        assertEquals(0.03f, light.grainAlpha)
        assertEquals(3, light.lights.size)
        assertEquals(Color(0x1AFFFFFF), light.lights[0].color)
        assertEquals(Color(0x16C9A96E), light.lights[1].color)
        assertTrue(light.lights.all { it.motion is HapiLightMotion.Still })
    }

    @Test
    fun `selector previews follow light and dark backgrounds`() {
        assertEquals(Color(0xFFF4F2EC), HapiPalette.OBSIDIAN.previewBackground(dark = false))
        assertEquals(Color(0xFF050505), HapiPalette.OBSIDIAN.previewBackground(dark = true))
        assertEquals(Color(0xFF8C6F32), HapiPalette.OBSIDIAN.signatureColor(dark = false))
        assertEquals(Color(0xFFC9A96E), HapiPalette.OBSIDIAN.signatureColor(dark = true))
        assertEquals(Color(0xFFF8F7F4), HapiPalette.GRAPHITE.previewBackground(dark = false))
        assertEquals(Color(0xFF0A1211), HapiPalette.GRAPHITE.previewBackground(dark = true))
    }

    @Test
    fun `existing palette anchors remain unchanged`() {
        assertEquals(Color(0xFFF5F4F0), hapiThemeTokens(HapiPalette.GRAPHITE, false).scheme.background)
        assertEquals(Color(0xFF0A1211), hapiThemeTokens(HapiPalette.GRAPHITE, true).scheme.background)
        assertEquals(Color(0xFFF4E8D4), hapiThemeTokens(HapiPalette.STUDY, false).scheme.background)
        assertEquals(Color(0xFF1A130C), hapiThemeTokens(HapiPalette.STUDY, true).scheme.background)
        assertEquals(Color(0xFFDCEBF7), hapiThemeTokens(HapiPalette.SKY, false).scheme.background)
        assertEquals(Color(0xFF0D1926), hapiThemeTokens(HapiPalette.SKY, true).scheme.background)

        assertEquals(Color(0xADDFEAE4), hapiThemeTokens(HapiPalette.GRAPHITE, false).extended.userBubble)
        assertEquals(Color(0x991E3A30), hapiThemeTokens(HapiPalette.GRAPHITE, true).extended.userBubble)
        assertEquals(Color(0xADEAD7B4), hapiThemeTokens(HapiPalette.STUDY, false).extended.userBubble)
        assertEquals(Color(0x9945351F), hapiThemeTokens(HapiPalette.STUDY, true).extended.userBubble)
        assertEquals(Color(0xADC7E0F4), hapiThemeTokens(HapiPalette.SKY, false).extended.userBubble)
        assertEquals(Color(0x991F3A50), hapiThemeTokens(HapiPalette.SKY, true).extended.userBubble)
    }

    @Test
    fun `graphite light is true white with a hair of warmth`() {
        val tokens = hapiThemeTokens(HapiPalette.GRAPHITE, dark = false)
        val backdrop = tokens.backdrop
        assertEquals(Color(0xFFF5F4F0), backdrop.top)
        assertEquals(Color(0xFFEEEBE2), backdrop.bottom)
        assertEquals(0.030f, backdrop.grainAlpha)
        assertEquals(3, backdrop.lights.size)
        assertEquals(Color(0x5CFFF0D8), backdrop.lights[0].color)
        assertEquals(Color(0x40CFE7DC), backdrop.lights[1].color)
        assertEquals(Color(0x3AF7E4C4), backdrop.lights[2].color)
        // 浅色季天真认钟点：窗光混八成天色，斜带四成半，不补亮度。
        assertTrue(backdrop.daySky)
        assertEquals(0.8f, backdrop.daySkyMix, 0.001f)
        assertEquals(0.45f, backdrop.daySkyBandMix, 0.001f)
        assertEquals(0f, backdrop.daySkyAlphaLift, 0.001f)
        // 2026-12-13 曹大人「太素」：三盏窗光都改成慢速往返漂移，不再锁在中点。
        assertTrue(backdrop.lights.all { it.motion is HapiLightMotion.Line })
        assertEquals(Color(0xFF1E6B53), tokens.scheme.primary)
        assertEquals(Color(0xADDFEAE4), tokens.extended.userBubble)
        // 正白不是纯白：画布要压住暖调，卡面才是纯白（V-04 两级明度差）。
        assertEquals(Color(0xFFFFFFFF), tokens.scheme.surfaceContainerLow)
    }

    @Test
    fun `graphite dark is a deep jade room with three flowing lights`() {
        val tokens = hapiThemeTokens(HapiPalette.GRAPHITE, dark = true)
        val backdrop = tokens.backdrop
        assertEquals(Color(0xFF0A1211), backdrop.top)
        assertEquals(Color(0xFF080F0E), backdrop.bottom)
        assertEquals(0.008f, backdrop.grainAlpha)
        assertEquals(3, backdrop.lights.size)
        assertEquals(Color(0x32E4F2EE), backdrop.lights[0].color)
        assertEquals(Color(0x08C9A46A), backdrop.lights[1].color)
        // 第三盏是斜穿整页的玉色光带：给静止的列表一点缓慢视效。
        assertEquals(Color(0x0BE9F2EC), backdrop.lights[2].color)
        // 深色季走冷色天光表（2026-12-14）：混比例 0.28、斜带 0.25，不再按彩度提亮。
        assertTrue(backdrop.daySky)
        assertEquals(0.28f, backdrop.daySkyMix, 0.001f)
        assertEquals(0.25f, backdrop.daySkyBandMix, 0.001f)
        assertEquals(0f, backdrop.daySkyAlphaLift, 0.001f)
        // 星光、星云与北斗七星（2026-12-15）：只有深色季画，且只在真实夜里显形。
        assertEquals(0.78f, backdrop.starAlpha, 0.001f)
        assertEquals(0.14f, backdrop.nebulaAlpha, 0.001f)
        assertTrue(backdrop.lights.all { it.motion is HapiLightMotion.Line })
        assertEquals(Color(0xFF82D6AE), tokens.scheme.primary)
        assertEquals(Color(0x991E3A30), tokens.extended.userBubble)
        // 卡片是实色 #14201E，比底亮：层次靠明度，不再靠 5% 白半透。
        assertEquals(Color(0xFF14201E), tokens.scheme.surfaceContainerLow)
    }

    @Test
    fun `day sky belongs to graphite in both modes only`() {
        // 其余家族的光是签名的一部分：烛火、书斋、晴空不跟钟点变色。
        assertTrue(hapiThemeTokens(HapiPalette.GRAPHITE, false).backdrop.daySky)
        assertTrue(hapiThemeTokens(HapiPalette.GRAPHITE, true).backdrop.daySky)
        assertFalse(hapiThemeTokens(HapiPalette.OBSIDIAN, true).backdrop.daySky)
        assertFalse(hapiThemeTokens(HapiPalette.STUDY, false).backdrop.daySky)
        assertFalse(hapiThemeTokens(HapiPalette.SKY, true).backdrop.daySky)
        // 星光是深色季琉璃专属；浅色纸和其他家族都不画。
        assertEquals(0f, hapiThemeTokens(HapiPalette.GRAPHITE, false).backdrop.starAlpha, 0.001f)
        assertEquals(0f, hapiThemeTokens(HapiPalette.OBSIDIAN, true).backdrop.starAlpha, 0.001f)
        assertEquals(0f, hapiThemeTokens(HapiPalette.STUDY, true).backdrop.starAlpha, 0.001f)
        assertEquals(0f, hapiThemeTokens(HapiPalette.SKY, true).backdrop.starAlpha, 0.001f)
    }

    @Test
    fun `graphite selector swatches carry the jade signature`() {
        assertEquals(Color(0xFF1E6B53), HapiPalette.GRAPHITE.signatureColor(dark = false))
        assertEquals(Color(0xFF82D6AE), HapiPalette.GRAPHITE.signatureColor(dark = true))
        assertEquals(Color(0xFFF8F7F4), HapiPalette.GRAPHITE.previewBackground(dark = false))
        assertEquals(Color(0xFF0A1211), HapiPalette.GRAPHITE.previewBackground(dark = true))
    }

    private fun assertSchemeEquals(expected: ColorScheme, actual: ColorScheme) {
        // Material3 的 ColorScheme 没有重写 equals；toString 覆盖全部颜色角色，
        // 用它做完整数值快照，避免把两个相同方案误判成不同对象。
        assertEquals(expected.toString(), actual.toString())
    }
}
