package com.ghostassist.app

import com.ghostassist.app.data.VoiceActionRepository
import com.ghostassist.app.domain.VoiceActionMatcher
import com.ghostassist.app.domain.VoiceActionRule
import com.ghostassist.app.domain.VoiceActionType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceActionMatcherUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun matcher_longestKeywordWins() {
        val rules = listOf(
            VoiceActionRule(
                id = "short",
                keyword = "call",
                label = "Call",
                actionType = VoiceActionType.CALL_CONTACT
            ),
            VoiceActionRule(
                id = "long",
                keyword = "call mom",
                label = "Call Mom",
                actionType = VoiceActionType.CALL_CONTACT,
                targetValue = "+15550100"
            )
        )

        val match = VoiceActionMatcher.match("call mom right now", rules)
        assertNotNull(match)
        assertEquals("long", match!!.rule.id)
        assertEquals("right now", match.spokenTail)
    }

    @Test
    fun matcher_capturesSpokenTail() {
        val rules = listOf(
            VoiceActionRule(
                id = "search",
                keyword = "search",
                label = "Search Chrome",
                actionType = VoiceActionType.SEARCH_CHROME
            ),
            VoiceActionRule(
                id = "ask",
                keyword = "ask ghost",
                label = "Ask Ghost",
                actionType = VoiceActionType.ASK_GHOST
            )
        )

        val prefixMatch = VoiceActionMatcher.match("search best pizza near me", rules)
        assertEquals("search", prefixMatch?.rule?.id)
        assertEquals("best pizza near me", prefixMatch?.spokenTail)

        val middleMatch = VoiceActionMatcher.match("please ask ghost what time is it", rules)
        assertEquals("ask", middleMatch?.rule?.id)
        assertEquals("what time is it", middleMatch?.spokenTail)

        val exactMatch = VoiceActionMatcher.match("ask ghost", rules)
        assertEquals("ask", exactMatch?.rule?.id)
        assertEquals("", exactMatch?.spokenTail)

        val endMatch = VoiceActionMatcher.match("hey please search", rules)
        assertEquals("search", endMatch?.rule?.id)
        assertEquals("", endMatch?.spokenTail)

        assertNull(VoiceActionMatcher.match("research quantum computing", rules))
    }

    @Test
    fun matcher_ignoresDisabledAndPunctuation() {
        val rules = listOf(
            VoiceActionRule(
                id = "disabled",
                keyword = "open chrome",
                label = "Disabled Chrome",
                actionType = VoiceActionType.OPEN_APP,
                targetValue = "com.android.chrome",
                enabled = false
            ),
            VoiceActionRule(
                id = "blank",
                keyword = "   !!!  ",
                label = "Blank",
                actionType = VoiceActionType.OPEN_URL
            ),
            VoiceActionRule(
                id = "email-ar",
                keyword = "راسل أحمد",
                label = "Email Ahmed",
                actionType = VoiceActionType.SEND_EMAIL
            ),
            VoiceActionRule(
                id = "open-fr",
                keyword = "ouvrir café!",
                label = "Open Café",
                actionType = VoiceActionType.OPEN_APP
            )
        )

        assertNull(VoiceActionMatcher.match("Open Chrome, please!", rules))

        val arMatch = VoiceActionMatcher.match("راسل، أحمد؟ صباح الخير!", rules)
        assertEquals("email-ar", arMatch?.rule?.id)
        assertEquals("صباح الخير", arMatch?.spokenTail)

        val frMatch = VoiceActionMatcher.match("Ouvrir café... maintenant", rules)
        assertEquals("open-fr", frMatch?.rule?.id)
        assertEquals("maintenant", frMatch?.spokenTail)
    }

    @Test
    fun repository_crudAndResetDefaults() = runBlocking {
        val dir = tempFolder.newFolder("voice_actions_crud")
        val repo = VoiceActionRepository(dir)
        val seeded = repo.load()
        assertEquals(3, seeded.size)
        assertTrue(seeded.any { it.keyword == "search" && it.actionType == VoiceActionType.SEARCH_CHROME })
        assertTrue(seeded.any { it.keyword == "open chrome" && it.targetValue == "com.android.chrome" })
        assertTrue(seeded.any { it.keyword == "ask ghost" && it.actionType == VoiceActionType.ASK_GHOST })

        val added = repo.add(
            VoiceActionRule(
                id = "call-dad",
                keyword = "call dad",
                label = "Call Dad",
                actionType = VoiceActionType.CALL_CONTACT,
                targetValue = "+15550123",
                displayTarget = "Dad"
            )
        )
        assertEquals("call dad", added.keyword)

        var duplicateRejected = false
        try {
            repo.add(
                VoiceActionRule(
                    id = "dup",
                    keyword = "CALL, DAD!",
                    label = "Dup",
                    actionType = VoiceActionType.CALL_CONTACT
                )
            )
        } catch (e: IllegalArgumentException) {
            duplicateRejected = e.message?.contains("already exists") == true
        }
        assertTrue("Duplicate normalized keyword must be rejected", duplicateRejected)

        val updated = repo.update(added.copy(label = "Dial Dad"))
        assertEquals("Dial Dad", updated.label)

        var collidingUpdateRejected = false
        try {
            repo.update(added.copy(keyword = "search"))
        } catch (_: IllegalArgumentException) {
            collidingUpdateRejected = true
        }
        assertTrue("Colliding normalized keyword on update must be rejected", collidingUpdateRejected)

        val toggled = repo.toggleEnabled("call-dad", false)
        assertNotNull(toggled)
        assertFalse(toggled!!.enabled)

        val reloaded = VoiceActionRepository(dir).apply { load() }
        assertEquals(4, reloaded.current.size)
        assertEquals("Dial Dad", reloaded.current.first { it.id == "call-dad" }.label)
        assertFalse(reloaded.current.first { it.id == "call-dad" }.enabled)

        assertTrue(reloaded.delete("call-dad"))
        assertFalse(reloaded.delete("missing-id"))
        assertEquals(3, reloaded.current.size)

        assertTrue(reloaded.delete("default-search"))
        assertEquals(2, reloaded.current.size)

        val reset = reloaded.resetDefaults()
        assertEquals(3, reset.size)
        assertTrue(VoiceActionRepository(dir).load().any { it.id == "default-search" })
    }
}
