package com.ghostassist.app

import com.ghostassist.app.companion.Box
import com.ghostassist.app.companion.GhostBrainEvent
import com.ghostassist.app.companion.GhostCompanionBrain
import com.ghostassist.app.companion.ReadableLine
import com.ghostassist.app.companion.ReadableTextBox
import com.ghostassist.app.companion.Spot
import com.ghostassist.app.companion.around
import com.ghostassist.app.companion.computeBubblePlacement
import com.ghostassist.app.companion.firstFree
import com.ghostassist.app.companion.overlaps
import com.ghostassist.app.domain.GhostMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

class GhostCompanionBrainUnitTest {

    private fun advance(brain: GhostCompanionBrain, seconds: Float, stepDt: Float = 0.04f) {
        var elapsed = 0f
        while (elapsed + 1e-4f < seconds) {
            val dt = minOf(stepDt, seconds - elapsed)
            brain.step(dt)
            elapsed += dt
        }
    }

    @Test
    fun geometry_around_overlaps_firstFree() {
        val box = around(Spot(100f, 100f), 20f, 10f)
        assertEquals(80f, box.left, 0.01f)
        assertEquals(90f, box.top, 0.01f)
        assertEquals(120f, box.right, 0.01f)
        assertEquals(110f, box.bottom, 0.01f)

        assertTrue(overlaps(box, Box(110f, 100f, 150f, 130f)))
        assertFalse(overlaps(box, Box(120f, 100f, 160f, 130f))) // touching edge only

        val obstacles = listOf(Box(0f, 0f, 120f, 120f))
        val spots = listOf(Spot(50f, 50f), Spot(200f, 200f))
        assertEquals(Spot(200f, 200f), firstFree(spots, obstacles, 20f))
        assertNull(firstFree(listOf(Spot(50f, 50f)), obstacles, 20f))
    }

    @Test
    fun bubblePlacement_avoidsObstacle_andRespectsReadingMargin() {
        val obstacle = Box(300f, 650f, 400f, 750f)
        val placement = computeBubblePlacement(
            ghostX = 360f,
            ghostY = 760f,
            bubbleWidth = 180f,
            bubbleHeight = 50f,
            viewportWidth = 412f,
            viewportHeight = 915f,
            solid = listOf(obstacle),
            busy = listOf(obstacle),
            isCompact = true
        )
        val bubbleBox = Box(placement.x, placement.y, placement.x + 180f, placement.y + 50f)
        assertFalse("Bubble should not overlap obstacle", overlaps(bubbleBox, obstacle))
        assertTrue(placement.x >= 12f)
        assertTrue(placement.x + 180f <= 400f)

        val readingBox = Box(220f, 200f, 700f, 400f)
        val beside = computeBubblePlacement(
            ghostX = 120f,
            ghostY = 300f,
            bubbleWidth = 200f,
            bubbleHeight = 50f,
            viewportWidth = 1000f,
            viewportHeight = 800f,
            readingBox = readingBox,
            isCompact = false
        )
        assertTrue("Bubble should stay left of reading box", beside.x + beside.maxWidth <= readingBox.left - 18f + 1f)
    }

    @Test
    fun springPhysics_convergesWithoutExceedingMaxSpeed() {
        val brain = GhostCompanionBrain(viewportWidth = 412f, viewportHeight = 915f, random = { 0.5f })
        brain.updateSettings(freeRoaming = false)
        var maxObservedSpeed = 0f
        repeat(100) {
            val snap = brain.step(0.04f)
            val speed = hypot(snap.vx, snap.vy)
            if (speed > maxObservedSpeed) maxObservedSpeed = speed
        }
        assertTrue("Speed should never exceed MAX_SPEED", maxObservedSpeed <= GhostCompanionBrain.MAX_SPEED + 0.5f)
        val targetX = 0.92f * 412f
        val targetY = 0.86f * 915f
        assertTrue("Ghost should converge near resting X (was ${brain.x})", abs(brain.x - targetX) < 12f)
        assertTrue("Ghost should converge near resting Y (was ${brain.y})", abs(brain.y - targetY) < 12f)
    }

    @Test
    fun obstacleAvoidance_relocatesOrPeeksWhenFull() {
        val brain = GhostCompanionBrain(viewportWidth = 400f, viewportHeight = 800f, random = { 0.5f })
        // Block bottom-right resting spot; leave upper edge free.
        val blocker = Box(320f, 620f, 400f, 800f)
        brain.updateObstacles(solid = listOf(blocker), busy = listOf(blocker))
        advance(brain, 1.0f)
        assertFalse("Should relocate instead of peeking when free edge spots exist", brain.peek)

        // Now block the whole screen so no free edge spot exists.
        val fullBlock = Box(0f, 0f, 400f, 800f)
        brain.updateObstacles(solid = listOf(fullBlock), busy = listOf(fullBlock))
        advance(brain, 0.6f)
        assertTrue("Should enter peek mode when viewport is completely blocked", brain.peek)
        assertTrue("Should pass taps through when peeking", brain.passThroughTaps)
    }

    @Test
    fun readingLineSweep_ltrAndRtl() {
        val ltrBrain = GhostCompanionBrain(viewportWidth = 1000f, viewportHeight = 800f, isRtl = false, random = { 0.5f })
        val ltrBox = ReadableTextBox(
            id = "p1",
            box = Box(200f, 200f, 800f, 320f),
            lines = listOf(ReadableLine(0f, 0f, 600f)),
            section = "read",
            isRtl = false
        )
        ltrBrain.updateObstacles(emptyList(), emptyList(), listOf(ltrBox))
        advance(ltrBrain, 2.3f)
        assertEquals(GhostMood.READ, ltrBrain.mood)
        val ltrEvents = ltrBrain.drainEvents()
        assertTrue(ltrEvents.any { it is GhostBrainEvent.ReadingSection && it.section == "read" })

        advance(ltrBrain, 0.9f) // reach start of line sweep (2.0s line duration)
        val ltrStartGaze = ltrBrain.step(0.05f).gazeX
        advance(ltrBrain, 1.0f)
        val ltrEndGaze = ltrBrain.step(0.05f).gazeX
        assertTrue("LTR gaze should sweep rightward ($ltrStartGaze -> $ltrEndGaze)", ltrEndGaze > ltrStartGaze)

        val rtlBrain = GhostCompanionBrain(viewportWidth = 1000f, viewportHeight = 800f, isRtl = true, random = { 0.5f })
        val rtlBox = ltrBox.copy(id = "p1-rtl", isRtl = true)
        rtlBrain.updateObstacles(emptyList(), emptyList(), listOf(rtlBox))
        advance(rtlBrain, 2.3f)
        assertEquals(GhostMood.READ, rtlBrain.mood)
        advance(rtlBrain, 0.9f)
        val rtlStartGaze = rtlBrain.step(0.05f).gazeX
        advance(rtlBrain, 1.0f)
        val rtlEndGaze = rtlBrain.step(0.05f).gazeX
        assertTrue("RTL gaze should sweep leftward ($rtlStartGaze -> $rtlEndGaze)", rtlEndGaze < rtlStartGaze)
    }

    @Test
    fun sleepAfterIdle_andWakeOnInput() {
        val brain = GhostCompanionBrain(viewportWidth = 412f, viewportHeight = 915f, random = { 0.5f })
        advance(brain, 51f)
        assertTrue(brain.asleep)
        assertEquals(GhostMood.SLEEP, brain.mood)
        assertTrue(brain.drainEvents().any { it is GhostBrainEvent.Sleepy })

        brain.awake()
        assertFalse(brain.asleep)
        assertEquals(GhostMood.CALM, brain.mood)
    }

    @Test
    fun trickCycle_booUmbrellaPoof_andTeleport() {
        val brain = GhostCompanionBrain(viewportWidth = 412f, viewportHeight = 915f, random = { 0.5f })
        advance(brain, 2.0f)

        // Trick 1: BOO -> Thunder + 1.5s settle
        assertEquals(GhostMood.BOO, brain.triggerNextTrick())
        assertTrue(brain.held)
        assertEquals(16f, brain.headroom, 0.01f)
        assertTrue(brain.drainEvents().any { it is GhostBrainEvent.Thunder })
        advance(brain, 1.6f)
        assertEquals(GhostMood.CALM, brain.mood)
        assertFalse(brain.held)

        // Trick 2: UMBRELLA -> roaming enabled + 7s settle
        assertEquals(GhostMood.UMBRELLA, brain.triggerNextTrick())
        assertFalse(brain.held)
        assertEquals(22f, brain.headroom, 0.01f)
        advance(brain, 7.1f)
        assertEquals(GhostMood.CALM, brain.mood)

        // Trick 3: POOF -> 0.44s teleport to opposite side -> POP -> 1.26s settle
        val startX = brain.x
        assertEquals(GhostMood.POOF, brain.triggerNextTrick())
        assertTrue(brain.held)
        advance(brain, 0.50f)
        assertEquals(GhostMood.POP, brain.mood)
        val crossedHalf = (startX > 206f && brain.x < 206f) || (startX <= 206f && brain.x > 206f)
        assertTrue("POOF teleport should move to opposite edge ($startX -> ${brain.x})", crossedHalf)
        advance(brain, 1.35f)
        assertEquals(GhostMood.CALM, brain.mood)
        assertFalse(brain.held)
    }

    @Test
    fun dragLifecycle_setsHeldAndUpdatesAnchor() {
        val brain = GhostCompanionBrain(viewportWidth = 400f, viewportHeight = 800f, random = { 0.5f })
        brain.onDragStart(100f, 200f)
        assertTrue(brain.held)
        assertEquals(GhostMood.HELD, brain.mood)

        brain.onDragMove(180f, 320f)
        assertEquals(180f, brain.x, 0.01f)
        assertEquals(320f, brain.y, 0.01f)

        brain.onDragEnd(180f, 320f)
        assertFalse(brain.held)
        assertEquals(GhostMood.CALM, brain.mood)
        advance(brain, 2.0f)
        assertTrue("Ghost should stay near dropped anchor", abs(brain.x - 180f) < 10f && abs(brain.y - 320f) < 10f)
    }

    @Test
    fun keyboardDocking_ltrAndRtl() {
        val ltr = GhostCompanionBrain(viewportWidth = 400f, viewportHeight = 800f, isRtl = false)
        ltr.updateSettings(ghostHalfHeight = 26f, peekOffsetPx = 14f)
        ltr.setKeyboardState(visible = true, keyboardTopY = 500f)
        assertEquals(GhostMood.PEEK_KEYBOARD, ltr.mood)
        advance(ltr, 2.5f)
        val expectedY = minOf(800f * 0.36f, 500f - 26f - GhostCompanionBrain.DEFAULT_TYPING_ABOVE_KBD_PX)
        assertEquals(400f - 14f, ltr.x, 8f)
        assertEquals(expectedY, ltr.y, 8f)

        val rtl = GhostCompanionBrain(viewportWidth = 400f, viewportHeight = 800f, isRtl = true)
        rtl.updateSettings(ghostHalfHeight = 26f, peekOffsetPx = 14f)
        rtl.setKeyboardState(visible = true, keyboardTopY = 500f)
        advance(rtl, 2.5f)
        assertEquals(14f, rtl.x, 8f)
        assertEquals(expectedY, rtl.y, 8f)

        ltr.setKeyboardState(visible = false, keyboardTopY = 800f)
        assertEquals(GhostMood.CALM, ltr.mood)
    }

    @Test
    fun keyboardDocking_remembersDraggedPosition() {
        val brain = GhostCompanionBrain(viewportWidth = 400f, viewportHeight = 800f, isRtl = false, random = { 0.5f })
        brain.updateSettings(freeRoaming = false, ghostHalfHeight = 26f, peekOffsetPx = 14f)
        // Establish normal resting anchor at (120, 640)
        brain.onDragStart(120f, 640f)
        brain.onDragEnd(120f, 640f)
        brain.drainEvents()

        // Open keyboard and drag to (200, 260)
        brain.setKeyboardState(visible = true, keyboardTopY = 500f)
        brain.onDragStart(200f, 260f)
        brain.onDragMove(200f, 260f)
        brain.onDragEnd(200f, 260f)
        val saved = brain.drainEvents().filterIsInstance<GhostBrainEvent.TypingPositionSaved>()
        assertEquals(1, saved.size)
        assertEquals(200f / 400f, saved[0].xFraction, 0.001f)
        assertEquals(260f / 800f, saved[0].yFraction, 0.001f)

        // Closing keyboard must return to untouched normal resting anchor (120, 640)
        brain.setKeyboardState(visible = false, keyboardTopY = 800f)
        advance(brain, 2.5f)
        assertEquals(120f, brain.x, 10f)
        assertEquals(640f, brain.y, 10f)

        // Re-opening keyboard with a taller IME clamps remembered spot above keyboardTopY
        brain.setKeyboardState(visible = true, keyboardTopY = 240f)
        advance(brain, 2.5f)
        assertEquals(200f, brain.x, 10f)
        val clampedMaxY = 240f - 26f - GhostCompanionBrain.KEYBOARD_GAP_PX
        assertEquals(clampedMaxY, brain.y, 10f)
    }

    @Test
    fun typingActivity_transitionsAndDecaysToPeekKeyboard() {
        val brain = GhostCompanionBrain(viewportWidth = 400f, viewportHeight = 800f, isRtl = false, random = { 0.5f })
        brain.setKeyboardState(visible = true, keyboardTopY = 500f)
        assertEquals(GhostMood.PEEK_KEYBOARD, brain.mood)

        brain.notifyUserTyped()
        assertEquals(GhostMood.TYPING, brain.mood)

        // Still typing before decay window expires
        advance(brain, 0.8f)
        assertEquals(GhostMood.TYPING, brain.mood)

        // Decays back to PEEK_KEYBOARD after TYPING_DECAY_SEC
        advance(brain, 0.8f)
        assertEquals(GhostMood.PEEK_KEYBOARD, brain.mood)

        // Subsequent typing while keyboard hidden does not override CALM
        brain.setKeyboardState(visible = false, keyboardTopY = 800f)
        assertEquals(GhostMood.CALM, brain.mood)
        brain.notifyUserTyped()
        assertEquals(GhostMood.CALM, brain.mood)
    }

    @Test
    fun inCall_setsAndClearsOnCallMood() {
        val brain = GhostCompanionBrain(viewportWidth = 400f, viewportHeight = 800f, isRtl = false, random = { 0.5f })
        brain.setInCall(true)
        assertEquals(GhostMood.ON_CALL, brain.mood)

        // Should not fall asleep while on a call
        advance(brain, 55f)
        assertEquals(GhostMood.ON_CALL, brain.mood)
        assertFalse(brain.asleep)

        // Keyboard peek takes precedence while visible, then returns to ON_CALL when dismissed
        brain.setKeyboardState(visible = true, keyboardTopY = 500f)
        assertEquals(GhostMood.PEEK_KEYBOARD, brain.mood)
        brain.setKeyboardState(visible = false, keyboardTopY = 800f)
        assertEquals(GhostMood.ON_CALL, brain.mood)

        brain.setInCall(false)
        assertEquals(GhostMood.CALM, brain.mood)
    }

    @Test
    fun reducedMotion_pinsToCornerWithZeroMotion() {
        val brain = GhostCompanionBrain(viewportWidth = 412f, viewportHeight = 915f, isRtl = false, reducedMotion = true)
        val snap = brain.step(0.05f)
        assertEquals(412f - 44f, snap.x, 0.01f)
        assertEquals(915f - 60f, snap.y, 0.01f)
        assertEquals(0f, snap.bob, 0.001f)
        assertEquals(0f, snap.tiltDeg, 0.001f)
        assertEquals(0f, snap.waveAmp, 0.001f)
        assertFalse(snap.passThroughTaps)

        brain.updateObstacles(solid = emptyList(), busy = listOf(Box(340f, 820f, 412f, 915f)))
        val blocked = brain.step(0.05f)
        assertTrue(blocked.peek)
        assertTrue(blocked.passThroughTaps)
    }

    @Test
    fun pureKotlinFiles_haveNoAndroidImports() {
        val candidates = listOf(
            listOf(
                File("src/main/java/com/ghostassist/app/companion/ScreenGeometry.kt"),
                File("app/src/main/java/com/ghostassist/app/companion/ScreenGeometry.kt")
            ).first { it.exists() },
            listOf(
                File("src/main/java/com/ghostassist/app/companion/GhostBrainTypes.kt"),
                File("app/src/main/java/com/ghostassist/app/companion/GhostBrainTypes.kt")
            ).first { it.exists() },
            listOf(
                File("src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt"),
                File("app/src/main/java/com/ghostassist/app/companion/GhostCompanionBrain.kt")
            ).first { it.exists() }
        )
        for (file in candidates) {
            val source = file.readText()
            assertFalse("${file.name} must not import android.*", Regex("""^\s*import\s+android\.""", RegexOption.MULTILINE).containsMatchIn(source))
            assertNotNull(source)
        }
    }
}
