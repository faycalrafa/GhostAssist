package com.ghostassist.app

import com.ghostassist.app.domain.AppLanguage
import com.ghostassist.app.domain.AppSettings
import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.SliceSpec
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.domain.ThemeMode
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.util.TokenEstimator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelsUnitTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun sanitizeSlug_normalizesUnsafeCharactersAndFallbacks() {
        assertEquals("software-feature", sanitizeSlug("Software Feature!!"))
        assertEquals("deep-research-2026", sanitizeSlug("  deep_research / 2026  "))
        assertEquals("factory", sanitizeSlug("   ///   "))
        assertEquals("custom", sanitizeSlug("$$$", fallback = "custom"))
        assertTrue(sanitizeSlug("a".repeat(120)).length <= 64)
    }

    @Test
    fun icmFactory_derivesSafeSlugAndTrigger() {
        val stage = IcmStage(
            id = "03 implement",
            order = 3,
            title = "Implement",
            instructions = "Execute one slice",
            executionMode = StageExecutionMode.SLICE_FANOUT,
            gatePolicy = GatePolicy.AUTO_PROCEED,
            checkMode = CheckMode.SCHEMA_REGEX
        )
        val factory = IcmFactory(
            slug = "My Cool Factory!",
            name = "My Cool Factory",
            stages = listOf(stage)
        )
        assertEquals("my-cool-factory", factory.safeSlug)
        assertEquals(":icm:my-cool-factory", factory.effectiveTrigger)
        assertEquals("03-03-implement", stage.folderName)
    }

    @Test
    fun sliceSpec_defaultsAndRoundTrip() {
        val slice = SliceSpec(index = 1, title = "Bootstrap")
        assertFalse(slice.completed)
        assertTrue(slice.files.isEmpty())
        assertEquals("", slice.verification)

        val decoded = json.decodeFromString<SliceSpec>(json.encodeToString(slice))
        assertEquals(slice, decoded)
    }

    @Test
    fun appSettings_defaultsAndSerializationRoundTrip() {
        val defaults = AppSettings()
        assertEquals(ThemeMode.DARK, defaults.themeMode)
        assertEquals(AppLanguage.SYSTEM, defaults.language)
        assertEquals(EngineType.LITERT_LM, defaults.selectedEngine)
        assertEquals(8080, defaults.localServerPort)
        assertTrue(defaults.apiPresets.isNotEmpty())
        assertFalse(defaults.hasCompletedOnboarding)
        assertNull(defaults.ttsEnginePackage)
        assertEquals(1.0f, defaults.ttsSpeechRate, 0.001f)
        assertTrue(defaults.ghostPet.overlayEnabled)
        assertTrue(defaults.ghostPet.soundEffectsEnabled)
        assertNull(defaults.ghostPet.typingPosXFraction)
        assertNull(defaults.ghostPet.typingPosYFraction)

        val encoded = json.encodeToString(defaults)
        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(defaults, decoded)
    }

    @Test
    fun tokenEstimator_boundsAndImageTokens() {
        assertEquals(0, TokenEstimator.estimateTextTokens(null))
        assertEquals(0, TokenEstimator.estimateTextTokens(""))
        val sampleTokens = TokenEstimator.estimateTextTokens("Hello, GhostAssist! How are you?")
        assertTrue("Expected positive token count, got $sampleTokens", sampleTokens in 5..15)
        assertEquals(0, TokenEstimator.estimateImageTokens(-2))
        assertEquals(512, TokenEstimator.estimateImageTokens(2))
        val total = TokenEstimator.estimateTotalTokens("abc def", "ghi", imageCount = 1)
        assertTrue("Expected total > 256, got $total", total > 256)
    }
}
