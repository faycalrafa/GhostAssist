package com.ghostassist.app

import com.ghostassist.app.voice.EngineRelease
import com.ghostassist.app.voice.GhostTtsTextUtils
import com.ghostassist.app.voice.PhononEngineManager
import com.ghostassist.app.voice.PhononEngineStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhononAndTtsUnitTest {

    @Test
    fun phononParseRelease_andResolveStates() {
        val validJson = """
            {
              "versionName": "1.2.0",
              "versionCode": 12,
              "size": 15728640,
              "sha256": "abc123def456",
              "apk": "phonon-engine-1.2.0.apk",
              "ignoredExtraField": true
            }
        """.trimIndent()
        val parsed = PhononEngineManager.parseRelease(validJson)
        assertNotNull(parsed)
        assertEquals("1.2.0", parsed!!.versionName)
        assertEquals(12L, parsed.versionCode)
        assertEquals(15728640L, parsed.size)
        assertEquals("abc123def456", parsed.sha256)
        assertTrue(parsed.downloadUrl.endsWith("/phonon-engine-1.2.0.apk"))

        // Malformed and path-traversal payloads must be rejected.
        assertNull(PhononEngineManager.parseRelease("{bad json"))
        assertNull(
            PhononEngineManager.parseRelease(
                """{"versionName":"1.0","versionCode":0,"size":100,"sha256":"x","apk":"a.apk"}"""
            )
        )
        assertNull(
            PhononEngineManager.parseRelease(
                """{"versionName":"1.0","versionCode":1,"size":100,"sha256":"x","apk":"../evil.apk"}"""
            )
        )
        assertNull(
            PhononEngineManager.parseRelease(
                """{"versionName":"1.0","versionCode":1,"size":100,"sha256":"x","apk":"dir/a.apk"}"""
            )
        )

        val release = EngineRelease("1.2.0", 12L, 15728640L, "abc", "https://example.com/a.apk")
        assertTrue(PhononEngineManager.resolve(null, null, release) is PhononEngineStatus.NotInstalled)
        assertTrue(PhononEngineManager.resolve(10L, "1.0.0", release) is PhononEngineStatus.UpdateAvailable)
        val installed = PhononEngineManager.resolve(12L, "1.2.0", release)
        assertTrue(installed is PhononEngineStatus.Installed)
        assertEquals("1.2.0", (installed as PhononEngineStatus.Installed).versionName)
        assertTrue(PhononEngineManager.resolve(15L, "1.5.0", release) is PhononEngineStatus.Installed)
    }

    @Test
    fun ttsDetectLocaleTag_handlesEnFrAr() {
        assertEquals("ar", GhostTtsTextUtils.detectLocaleTag("مرحبا بك في المساعد الشبح"))
        assertEquals("fr", GhostTtsTextUtils.detectLocaleTag("Bonjour, c'est une réponse rapide."))
        assertEquals("fr", GhostTtsTextUtils.detectLocaleTag("Voici le plan pour la journée avec vous."))
        assertEquals("en", GhostTtsTextUtils.detectLocaleTag("Hello, your battery is at eighty percent."))
    }

    @Test
    fun ttsChunkForSpeech_splitsAtSentenceBounds() {
        assertTrue(GhostTtsTextUtils.chunkForSpeech("   ").isEmpty())

        val input = "First sentence is here. Second sentence follows quickly! Third sentence ends now? Fourth final line."
        val chunks = GhostTtsTextUtils.chunkForSpeech(input, maxChunkChars = 55)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.isNotBlank() && it.length <= 55 })
        val reconstructed = chunks.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        assertEquals(input, reconstructed)

        val arabic = "هذه جملة أولى قصيرة؟ وهذه جملة ثانية أطول قليلا للاختبار؟ ثم جملة ثالثة أخيرة."
        val arChunks = GhostTtsTextUtils.chunkForSpeech(arabic, maxChunkChars = 40)
        assertTrue(arChunks.size >= 2)
        assertTrue(arChunks.all { it.isNotBlank() && it.length <= 40 })
        assertEquals(arabic, arChunks.joinToString(" ").replace(Regex("\\s+"), " ").trim())

        val longWord = "a".repeat(120)
        val wordChunks = GhostTtsTextUtils.chunkForSpeech(longWord, maxChunkChars = 50)
        assertEquals(listOf("a".repeat(50), "a".repeat(50), "a".repeat(20)), wordChunks)
    }
}
