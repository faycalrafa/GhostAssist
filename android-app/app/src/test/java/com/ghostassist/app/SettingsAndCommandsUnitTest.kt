package com.ghostassist.app

import com.ghostassist.app.data.AtomicJsonStore
import com.ghostassist.app.data.CommandRepository
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.data.UpdateRepository
import com.ghostassist.app.domain.ApiPreset
import com.ghostassist.app.domain.AppLanguage
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.domain.QuickCommand
import com.ghostassist.app.domain.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsAndCommandsUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun settingsAtomicRoundTripPersistsAcrossRepositoryInstances() = runBlocking {
        val dir = tempFolder.newFolder("settings_roundtrip")
        val repo = SettingsRepository(dir)
        repo.load()

        repo.setThemeMode(ThemeMode.LIGHT)
        repo.setLanguage(AppLanguage.AR)
        repo.setSelectedEngine(EngineType.LLAMA_CPP)
        repo.setLocalModel("/files/models/gemma.gguf", "/files/models/mmproj.gguf")
        repo.setPreferredAccelerator("CPU")
        repo.setContextWindowTokens(16384)
        repo.setLocalServer(enabled = true, port = 9090)
        repo.setWakeWordEnabled(true)
        repo.setScreenAssistVisionEnabled(false)
        repo.setOnboardingCompleted(true)
        repo.setTtsEnginePackage("com.novelarrow.phonon")
        repo.setTtsSpeechRate(1.35f)
        repo.updateGhostPet {
            it.copy(
                overlayEnabled = true,
                quietMode = true,
                reducedMotion = true,
                sizeScale = 1.25f,
                typingPosXFraction = 0.72f,
                typingPosYFraction = 0.28f,
                soundEffectsEnabled = false
            )
        }

        val reloaded = SettingsRepository(dir).load()
        assertEquals(ThemeMode.LIGHT, reloaded.themeMode)
        assertEquals(AppLanguage.AR, reloaded.language)
        assertEquals(EngineType.LLAMA_CPP, reloaded.selectedEngine)
        assertEquals("/files/models/gemma.gguf", reloaded.activeLocalModelPath)
        assertEquals("/files/models/mmproj.gguf", reloaded.activeMmprojPath)
        assertEquals("CPU", reloaded.preferredAccelerator)
        assertEquals(16384, reloaded.contextWindowTokens)
        assertTrue(reloaded.localServerEnabled)
        assertEquals(9090, reloaded.localServerPort)
        assertTrue(reloaded.wakeWordEnabled)
        assertFalse(reloaded.screenAssistVisionEnabled)
        assertTrue(reloaded.hasCompletedOnboarding)
        assertEquals("com.novelarrow.phonon", reloaded.ttsEnginePackage)
        assertEquals(1.35f, reloaded.ttsSpeechRate, 0.001f)
        assertTrue(reloaded.ghostPet.overlayEnabled)
        assertTrue(reloaded.ghostPet.quietMode)
        assertTrue(reloaded.ghostPet.reducedMotion)
        assertEquals(1.25f, reloaded.ghostPet.sizeScale, 0.001f)
        assertEquals(0.72f, reloaded.ghostPet.typingPosXFraction!!, 0.001f)
        assertEquals(0.28f, reloaded.ghostPet.typingPosYFraction!!, 0.001f)
        assertFalse(reloaded.ghostPet.soundEffectsEnabled)

        // Verify blank TTS package normalizes to null and bounds are clamped.
        repo.setTtsEnginePackage("   ")
        repo.setTtsSpeechRate(5.0f)
        repo.updateGhostPet {
            it.copy(typingPosXFraction = 1.5f, typingPosYFraction = -0.2f)
        }
        val clamped = SettingsRepository(dir).load()
        assertNull(clamped.ttsEnginePackage)
        assertEquals(2.0f, clamped.ttsSpeechRate, 0.001f)
        assertEquals(0.95f, clamped.ghostPet.typingPosXFraction!!, 0.001f)
        assertEquals(0.08f, clamped.ghostPet.typingPosYFraction!!, 0.001f)

        val tmpFile = File(dir, "${SettingsRepository.SETTINGS_FILE_NAME}.tmp")
        assertFalse("Temp file should be cleaned after atomic rename", tmpFile.exists())
    }

    @Test
    fun apiPresetEditsAndSwitchingPreserveOtherPresetKeys() = runBlocking {
        val dir = tempFolder.newFolder("settings_presets")
        val repo = SettingsRepository(dir)
        repo.load()

        repo.updatePreset("openai-default") { it.copy(apiKey = "sk-openai-secret") }
        repo.updatePreset("ollama-local") { it.copy(apiKey = "lan-token-123") }

        val customPreset = ApiPreset(
            id = "groq-custom",
            name = "Groq",
            baseUrl = "https://api.groq.com/openai/v1",
            apiKey = "gsk-groq-secret",
            modelId = "llama-3.3-70b-versatile",
            supportsVision = false
        )
        repo.upsertPreset(customPreset)
        repo.selectPreset("groq-custom")
        repo.updatePreset("groq-custom") { it.copy(modelId = "llama-3.1-8b-instant") }

        repo.selectPreset("ollama-local")
        repo.deletePreset("groq-custom")

        val reloaded = SettingsRepository(dir).load()
        assertEquals("ollama-local", reloaded.activePresetId)
        assertEquals(2, reloaded.apiPresets.size)
        val openAi = reloaded.apiPresets.first { it.id == "openai-default" }
        val ollama = reloaded.apiPresets.first { it.id == "ollama-local" }
        assertEquals("sk-openai-secret", openAi.apiKey)
        assertEquals("lan-token-123", ollama.apiKey)

        // Cannot delete the final remaining preset.
        repo.deletePreset("openai-default")
        val afterSecondDelete = repo.deletePreset("ollama-local")
        assertEquals(1, afterSecondDelete.apiPresets.size)
    }

    @Test
    fun commandRepositorySeedsBuiltInsAndSupportsCrudAndReset() = runBlocking {
        val dir = tempFolder.newFolder("commands_crud")
        val repo = CommandRepository(dir)
        val seeded = repo.load()

        val triggers = seeded.map { it.normalizedTrigger }.toSet()
        assertEquals(
            setOf(":fix", ":fr", ":en", ":ar", ":short", ":formal", ":reply"),
            triggers
        )

        val fixCmd = repo.findByTrigger("FIX")
        assertNotNull(fixCmd)
        assertTrue(fixCmd!!.nonExecutingSourceGuard)
        assertTrue(fixCmd.instruction.contains("<source_text>"))
        assertTrue(fixCmd.instruction.contains("NEVER answer questions", ignoreCase = true))

        val added = repo.add(
            QuickCommand(
                id = "custom-bullets",
                trigger = "bullets",
                label = "Bullet Points",
                instruction = "Convert <source_text> into concise bullet points."
            )
        )
        assertEquals(":bullets", added.normalizedTrigger)
        assertNotNull(repo.findByTrigger(":bullets"))

        var duplicateRejected = false
        try {
            repo.add(
                QuickCommand(
                    id = "dup-bullets",
                    trigger = ":BULLETS",
                    label = "Dup",
                    instruction = "Duplicate trigger"
                )
            )
        } catch (_: IllegalArgumentException) {
            duplicateRejected = true
        }
        assertTrue("Duplicate trigger must be rejected", duplicateRejected)

        val updated = repo.update(added.copy(label = "Clean Bullets"))
        assertEquals("Clean Bullets", updated.label)

        val reloaded = CommandRepository(dir)
        reloaded.load()
        assertEquals("Clean Bullets", reloaded.findByTrigger(":bullets")?.label)

        assertTrue(reloaded.delete("custom-bullets"))
        assertNull(reloaded.findByTrigger(":bullets"))
        assertFalse(reloaded.delete("missing-id"))

        // Remove a built-in command then reset defaults.
        assertTrue(reloaded.delete("builtin-fr"))
        assertNull(reloaded.findByTrigger(":fr"))
        val reset = reloaded.resetDefaults()
        assertEquals(7, reset.size)
        assertNotNull(CommandRepository(dir).apply { load() }.findByTrigger(":fr"))
    }

    @Test
    fun corruptedJsonFallsBackGracefullyWithoutCrashing() = runBlocking {
        val dir = tempFolder.newFolder("corrupted_json")
        File(dir, SettingsRepository.SETTINGS_FILE_NAME).writeText("{broken-json", Charsets.UTF_8)
        File(dir, CommandRepository.COMMANDS_FILE_NAME).writeText("[{not valid", Charsets.UTF_8)

        val settings = SettingsRepository(dir).load()
        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertEquals(EngineType.LITERT_LM, settings.selectedEngine)
        assertTrue(settings.apiPresets.isNotEmpty())

        val commands = CommandRepository(dir).load()
        assertEquals(7, commands.size)
        assertTrue(commands.any { it.normalizedTrigger == ":fix" })

        val store = AtomicJsonStore(File(dir, "direct.json"))
        assertTrue(store.writeText("{\"ok\":true}"))
        assertEquals("{\"ok\":true}", store.readTextOrNull())
        assertTrue(store.delete())
        assertNull(store.readTextOrNull())
    }

    @Test
    fun updateVersionComparisonHandlesSemverAndPrefixes() {
        assertTrue(UpdateRepository.isVersionNewer("v1.0.1", "1.0.0"))
        assertTrue(UpdateRepository.isVersionNewer("1.10.0", "1.2.0"))
        assertTrue(UpdateRepository.isVersionNewer("2.0", "1.9.9"))
        assertFalse(UpdateRepository.isVersionNewer("v1.0.0", "1.0.0"))
        assertFalse(UpdateRepository.isVersionNewer("1.0.0-rc1", "1.0.0"))
        assertFalse(UpdateRepository.isVersionNewer("0.9.9", "1.0.0"))
    }
}
