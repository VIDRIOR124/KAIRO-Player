package com.hifi.dacplayer

import com.hifi.dacplayer.ui.theme.MiniPlayerSectionConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Candado estático del sistema de diseño ("policía de diseño") para KAIRO Player Android:
 * - Cero tolerancia en archivos nuevos/migrados (KairoTokens, CustomizableSection, MiniPlayerCustomizer).
 * - Techo (ratchet) estricto en archivos heredados para impedir regresiones.
 * - Validación JSON de MiniPlayerSectionConfig y números tabulares (tnum) en NowPlayingScreen.
 */
class DesignSystemGuardTest {

    private val colorHexRegex = Regex("""Color\(0x[0-9A-Fa-f]+\)""")
    private val tweenRegex = Regex("""\btween\(""")
    private val nullDescRegex = Regex("""contentDescription\s*=\s*null""")

    private fun resolveUiDir(): File {
        val candidates = listOf(
            File("src/main/java/com/hifi/dacplayer/ui"),
            File("app/src/main/java/com/hifi/dacplayer/ui"),
            File("android/app/src/main/java/com/hifi/dacplayer/ui")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate ui/ directory from cwd=${File(".").absolutePath}")
    }

    @Test
    fun strictDesignSystemFilesHaveZeroViolations() {
        val uiDir = resolveUiDir()
        val strictNoTween = listOf(
            File(uiDir, "components/CustomizableSection.kt"),
            File(uiDir, "components/MiniPlayerCustomizer.kt")
        )
        val tokensFile = File(uiDir, "theme/KairoTokens.kt")

        assertTrue("Missing KairoTokens.kt", tokensFile.exists())
        val tokensText = tokensFile.readText()
        assertEquals(
            "KairoTokens.kt must not contain hardcoded Color(0x...)",
            0,
            colorHexRegex.findAll(tokensText).count()
        )
        assertEquals(
            "KairoTokens.kt must not contain contentDescription = null",
            0,
            nullDescRegex.findAll(tokensText).count()
        )

        strictNoTween.forEach { file ->
            assertTrue("Missing strict file: ${file.path}", file.exists())
            val text = file.readText()
            assertEquals(
                "${file.name} must not contain hardcoded Color(0x...)",
                0,
                colorHexRegex.findAll(text).count()
            )
            assertEquals(
                "${file.name} must use KairoMotionTokens instead of tween(...)",
                0,
                tweenRegex.findAll(text).count()
            )
            assertEquals(
                "${file.name} must not use contentDescription = null",
                0,
                nullDescRegex.findAll(text).count()
            )
        }
    }

    @Test
    fun legacyUiFilesDoNotRegressPastRatchetCeiling() {
        val uiDir = resolveUiDir()
        val excluded = setOf("HiFiTheme.kt", "KairoTokens.kt")
        val ktFiles = uiDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name !in excluded }
            .toList()

        var colorCount = 0
        var tweenCount = 0
        var nullDescCount = 0
        ktFiles.forEach { f ->
            val text = f.readText()
            colorCount += colorHexRegex.findAll(text).count()
            tweenCount += tweenRegex.findAll(text).count()
            nullDescCount += nullDescRegex.findAll(text).count()
        }

        // Ratchet ceilings measured after v0.7.1-alpha patch — these numbers may only go DOWN.
        assertTrue(
            "Hardcoded Color(0x...) regressed: $colorCount > 266",
            colorCount <= 266
        )
        assertTrue(
            "Hardcoded tween(...) regressed: $tweenCount > 89",
            tweenCount <= 89
        )
        assertTrue(
            "contentDescription = null regressed: $nullDescCount > 24",
            nullDescCount <= 24
        )
    }

    @Test
    fun miniPlayerSectionConfigJsonRoundTripAndReset() {
        val custom = MiniPlayerSectionConfig(
            layoutStyle = "telemetry",
            showPrevNext = false,
            showSeekbar = false,
            showQueue = true,
            showChipFormat = true,
            showChipBitDepth = false,
            showChipSampleRate = true,
            showChipDac = true
        )
        val restored = MiniPlayerSectionConfig.fromJson(JSONObject(custom.toJson().toString()))
        assertEquals(custom, restored)

        val fallback = MiniPlayerSectionConfig.fromJson(null, fallbackPrevNext = false, fallbackSeekbar = true, fallbackQueue = false)
        assertFalse(fallback.showPrevNext)
        assertTrue(fallback.showSeekbar)
        assertFalse(fallback.showQueue)
        assertEquals("studio", fallback.layoutStyle)

        val sanitized = MiniPlayerSectionConfig.fromJson(JSONObject().put("layoutStyle", "invalid_mode"))
        assertEquals("studio", sanitized.layoutStyle)

        val reset = MiniPlayerSectionConfig()
        assertEquals("studio", reset.layoutStyle)
        assertTrue(reset.showPrevNext && reset.showSeekbar && reset.showQueue)
    }

    @Test
    fun nowPlayingTimeCountersUseTabularNumbers() {
        val npFile = File(resolveUiDir(), "NowPlayingScreen.kt")
        assertTrue("Missing NowPlayingScreen.kt", npFile.exists())
        val lines = npFile.readLines()
        val counterIndices = lines.indices.filter { lines[it].contains("formatDurationSeconds(displayPos)") || lines[it].contains("formatDurationSeconds((duration - displayPos)") }
        assertTrue("Expected at least 2 NowPlaying time counters", counterIndices.size >= 2)
        counterIndices.forEach { idx ->
            val block = lines.subList(idx, (idx + 8).coerceAtMost(lines.size)).joinToString("\n")
            assertTrue(
                "Time counter near line ${idx + 1} must set fontFeatureSettings = \"tnum\"",
                block.contains("""fontFeatureSettings = "tnum"""")
            )
        }
    }
}
