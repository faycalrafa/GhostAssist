package com.ghostassist.app.companion

import com.ghostassist.app.domain.GhostMood
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Pure Kotlin living Ghost Companion brain ported from `brain.ts` + Android extensions. ZERO `android.*` imports. */
private data class ReadingState(val target: ReadableTextBox, val lines: List<ReadableLine>, var index: Int, var startedAtSec: Float)
private data class ReadingSpot(val x: Float, val dyFromTop: Float)

class GhostCompanionBrain(
    viewportWidth: Float = 412f,
    viewportHeight: Float = 915f,
    isRtl: Boolean = false,
    reducedMotion: Boolean = false,
    private val random: () -> Float = { Random.nextFloat() }
) {
    companion object {
        const val PULL = 15f; const val DAMPING = 6f; const val MAX_SPEED = 900f
        const val BOB_FREQ = 1.9f; const val BOB_AMP = 5f
        const val TILT_FACTOR = 0.04f; const val MAX_TILT_DEG = 16f
        const val WPS_PX = 300f; const val MAX_LINES = 6; const val SLEEP_AFTER_SEC = 50f
        const val LOOK_INTERVAL_SEC = 0.25f; const val REVISIT_COOLDOWN_SEC = 60f
        const val MAX_DT_SEC = 0.05f; const val WAVE_AMP_ACTIVE = 1.5f
        const val BOO_DURATION_SEC = 1.5f; const val UMBRELLA_DURATION_SEC = 7.0f
        const val POOF_DURATION_SEC = 0.44f; const val POP_DURATION_SEC = 1.26f
        const val DEFAULT_GHOST_HALF_PX = 28f; const val DEFAULT_PEEK_OFFSET_PX = 14f
        const val KEYBOARD_GAP_PX = 16f; const val DEFAULT_TYPING_ABOVE_KBD_PX = 120f
        const val TYPING_DECAY_SEC = 1.4f
        private val TRICKS = listOf(GhostMood.BOO, GhostMood.UMBRELLA, GhostMood.POOF)
        private val EDGE_FRACTIONS = listOf(0.86f, 0.70f, 0.54f, 0.38f, 0.24f)
    }

    var viewportWidth: Float = max(1f, viewportWidth); private set
    var viewportHeight: Float = max(1f, viewportHeight); private set
    var isRtl: Boolean = isRtl; private set
    var reducedMotion: Boolean = reducedMotion; private set
    var freeRoaming: Boolean = true; private set
    var keyboardPeekEnabled: Boolean = true; private set
    var tucked: Boolean = false; private set

    var x: Float = 0f; private set
    var y: Float = 0f; private set
    var vx: Float = 0f; private set
    var vy: Float = 0f; private set
    var held: Boolean = false; private set
    var headroom: Float = 0f; private set
    var peek: Boolean = false; private set
    var passThroughTaps: Boolean = false; private set
    var asleep: Boolean = false; private set
    var mood: GhostMood = GhostMood.CALM; private set

    private var t = 0f; private var moodChangedAt = 0f
    private var plan = GhostPlan.REST; private var planEnds = 2.2f
    private var restX = if (isRtl) 0.08f else 0.92f
    private var restY = if (viewportWidth < 768f) 0.86f else 0.70f
    private var reading: ReadingState? = null; private var readingSpot: ReadingSpot? = null
    private val seenAt = mutableMapOf<String, Float>()
    private var cursorX = 0f; private var cursorY = 0f; private var cursorAt = -99f
    private var lastInput = 0f; private var nextLookAt = 0f
    private var solid: List<Box> = emptyList(); private var busy: List<Box> = emptyList()
    private var readable: List<ReadableTextBox> = emptyList()
    private var seat = 0; private var trickIndex = 0
    private var activeTrick: GhostMood? = null; private var trickPhaseEndsAt = 0f
    private var pendingPopAfterPoof = false
    private var assistantMood: GhostMood? = null; private var workProgress = 0f
    private var keyboardVisible = false; private var keyboardTopY = viewportHeight * 0.6f
    private var typingPosXFraction: Float? = null; private var typingPosYFraction: Float? = null
    private var typingClearancePx: Float = DEFAULT_TYPING_ABOVE_KBD_PX
    private var ghostHalfHeight = DEFAULT_GHOST_HALF_PX; private var peekOffsetPx = DEFAULT_PEEK_OFFSET_PX
    private var typingActiveUntil = -1f; private var inCall = false
    private var thunderPulseId = 0L; private var thunderOriginX = 0f
    private val pendingEvents = mutableListOf<GhostBrainEvent>()

    init {
        if (reducedMotion) {
            x = if (isRtl) 44f else this.viewportWidth - 44f
            y = this.viewportHeight - 60f
        } else {
            y = if (this.viewportWidth < 768f) this.viewportHeight - 74f else 160f
            x = if (isRtl) -60f else this.viewportWidth + 60f
        }
    }

    fun updateViewport(width: Float, height: Float, isRtl: Boolean = this.isRtl) {
        viewportWidth = max(1f, width); viewportHeight = max(1f, height); this.isRtl = isRtl
        if (reducedMotion) { x = if (isRtl) 44f else viewportWidth - 44f; y = viewportHeight - 60f }
    }

    fun updateSettings(
        reducedMotion: Boolean = this.reducedMotion,
        freeRoaming: Boolean = this.freeRoaming,
        keyboardPeekEnabled: Boolean = this.keyboardPeekEnabled,
        tucked: Boolean = this.tucked,
        ghostHalfHeight: Float = this.ghostHalfHeight,
        peekOffsetPx: Float = this.peekOffsetPx,
        typingPosXFraction: Float? = this.typingPosXFraction,
        typingPosYFraction: Float? = this.typingPosYFraction,
        typingClearancePx: Float = this.typingClearancePx
    ) {
        this.reducedMotion = reducedMotion; this.freeRoaming = freeRoaming; this.keyboardPeekEnabled = keyboardPeekEnabled
        this.tucked = tucked; this.ghostHalfHeight = max(8f, ghostHalfHeight); this.peekOffsetPx = max(0f, peekOffsetPx)
        this.typingPosXFraction = typingPosXFraction; this.typingPosYFraction = typingPosYFraction
        this.typingClearancePx = max(0f, typingClearancePx)
        if (!keyboardPeekEnabled && (mood == GhostMood.PEEK_KEYBOARD || mood == GhostMood.TYPING)) setMoodInternal(resolvedIdleMood())
    }
    fun updateObstacles(solid: List<Box>, busy: List<Box>, readable: List<ReadableTextBox> = emptyList()) {
        this.solid = solid; this.busy = busy; this.readable = readable
    }
    fun notifyUserTyped() {
        typingActiveUntil = t + TYPING_DECAY_SEC; asleep = false; lastInput = t
        if (keyboardVisible && keyboardPeekEnabled && !held && activeTrick == null) setMoodInternal(GhostMood.TYPING)
    }
    fun setInCall(active: Boolean) {
        inCall = active
        if (active && !held && activeTrick == null) { dropReading(); asleep = false; setMoodInternal(GhostMood.ON_CALL) }
        else if (!active && mood == GhostMood.ON_CALL) setMoodInternal(resolvedIdleMood())
    }
    fun setKeyboardState(visible: Boolean, keyboardTopY: Float) {
        keyboardVisible = visible
        if (visible && keyboardTopY > 0f) this.keyboardTopY = keyboardTopY
        if (visible && keyboardPeekEnabled && !held && activeTrick == null) {
            dropReading(); asleep = false; lastInput = t
            setMoodInternal(if (t < typingActiveUntil) GhostMood.TYPING else GhostMood.PEEK_KEYBOARD)
        } else if (!visible && (mood == GhostMood.PEEK_KEYBOARD || mood == GhostMood.TYPING)) {
            setMoodInternal(resolvedIdleMood())
        }
    }

    fun setAssistantMood(overrideMood: GhostMood?, progress: Float = 0f) {
        assistantMood = overrideMood
        workProgress = progress.coerceIn(0f, 1f)
        if (held || activeTrick != null || (keyboardVisible && keyboardPeekEnabled)) return
        if (overrideMood != null) {
            dropReading(); asleep = false
            setMoodInternal(overrideMood)
        } else if (mood in setOf(GhostMood.WORKING, GhostMood.THINKING, GhostMood.LISTENING)) {
            setMoodInternal(GhostMood.CALM)
        }
    }

    fun onPointerMove(px: Float, py: Float) { cursorX = px; cursorY = py; cursorAt = t; awake() }
    fun awake() {
        lastInput = t; if (!asleep) return; asleep = false
        if (!held && activeTrick == null) setMoodInternal(resolvedIdleMood())
    }
    fun newPage() { dropReading(); seenAt.clear(); plan = GhostPlan.REST; planEnds = t + 1f; awake() }

    fun onDragStart(px: Float, py: Float) {
        awake(); dropReading()
        activeTrick = null; pendingPopAfterPoof = false; headroom = 0f
        held = true; vx = 0f; vy = 0f; x = px; y = py
        setMoodInternal(GhostMood.HELD)
    }

    fun onDragMove(px: Float, py: Float) {
        if (!held) return
        awake(); vx = 0f; vy = 0f
        x = px.coerceIn(0f, viewportWidth)
        y = py.coerceIn(0f, viewportHeight)
    }

    fun onDragEnd(px: Float, py: Float) {
        x = px.coerceIn(0f, viewportWidth)
        y = py.coerceIn(0f, viewportHeight)
        if (keyboardVisible && keyboardPeekEnabled) {
            typingPosXFraction = (x / viewportWidth).coerceIn(0.05f, 0.95f)
            typingPosYFraction = (y / viewportHeight).coerceIn(0.08f, 0.90f)
            pendingEvents += GhostBrainEvent.TypingPositionSaved(typingPosXFraction!!, typingPosYFraction!!)
        } else {
            restX = (x / viewportWidth).coerceIn(0f, 1f)
            restY = (y / viewportHeight).coerceIn(0f, 1f)
        }
        vx = 0f; vy = 0f; held = false
        plan = GhostPlan.REST; planEnds = t + 3f
        awake()
        if (activeTrick == null) setMoodInternal(resolvedIdleMood())
    }

    fun triggerNextTrick(): GhostMood = TRICKS[trickIndex++ % TRICKS.size].also(::startTrick)

    fun triggerMood(target: GhostMood) {
        awake()
        when (target) {
            GhostMood.BOO, GhostMood.UMBRELLA, GhostMood.POOF -> startTrick(target)
            GhostMood.POP -> {
                dropReading(); activeTrick = GhostMood.POP; pendingPopAfterPoof = false
                held = true; headroom = 0f; trickPhaseEndsAt = t + POP_DURATION_SEC
                setMoodInternal(GhostMood.POP)
            }
            GhostMood.SLEEP -> {
                dropReading(); activeTrick = null; pendingPopAfterPoof = false
                held = false; asleep = true; setMoodInternal(GhostMood.SLEEP)
                pendingEvents += GhostBrainEvent.Sleepy
                pendingEvents += GhostBrainEvent.SpeakKey("sleepy")
            }
            GhostMood.PEEK_KEYBOARD -> {
                keyboardVisible = true; keyboardTopY = viewportHeight * 0.6f
                activeTrick = null; pendingPopAfterPoof = false; held = false
                setMoodInternal(GhostMood.PEEK_KEYBOARD)
            }
            GhostMood.WORKING, GhostMood.THINKING, GhostMood.LISTENING -> setAssistantMood(target, workProgress)
            GhostMood.READ -> {
                activeTrick = null; pendingPopAfterPoof = false; held = false
                val targetBox = readable.firstOrNull() ?: ReadableTextBox(
                    "preview", Box(40f, viewportHeight * 0.35f, viewportWidth - 40f, viewportHeight * 0.45f),
                    listOf(ReadableLine(0f, 0f, max(120f, viewportWidth - 100f))), "read", isRtl
                )
                openReading(targetBox)
            }
            GhostMood.HAPPY -> {
                activeTrick = null; pendingPopAfterPoof = false; held = false
                setMoodInternal(GhostMood.HAPPY); pendingEvents += GhostBrainEvent.SpeakKey("hover")
            }
            GhostMood.HELD -> { held = true; setMoodInternal(GhostMood.HELD) }
            GhostMood.CALM -> { assistantMood = null; keyboardVisible = false; inCall = false; typingActiveUntil = -1f; settleFromTrick() }
            GhostMood.TYPING -> {
                keyboardVisible = true; keyboardTopY = viewportHeight * 0.6f; activeTrick = null; pendingPopAfterPoof = false
                held = false; typingActiveUntil = t + TYPING_DECAY_SEC; setMoodInternal(GhostMood.TYPING)
            }
            GhostMood.ON_CALL -> {
                dropReading(); activeTrick = null; pendingPopAfterPoof = false; held = false; inCall = true
                setMoodInternal(GhostMood.ON_CALL)
            }
        }
    }

    fun teleport() {
        dropReading()
        val goLeft = x > viewportWidth * 0.5f
        var nextX = viewportWidth * if (goLeft) 0.08f + random() * 0.15f else 0.78f + random() * 0.14f
        var nextY = viewportHeight * (0.25f + random() * 0.50f)
        if (busy.isNotEmpty()) {
            val edge = if (goLeft) 44f else viewportWidth - 44f
            firstFree(listOf(Spot(nextX, nextY), Spot(edge, viewportHeight * 0.35f), Spot(edge, viewportHeight * 0.65f)), busy, ghostHalfHeight)?.let {
                nextX = it.x; nextY = it.y
            }
        }
        x = nextX; y = nextY; vx = 0f; vy = 0f
        restX = (x / viewportWidth).coerceIn(0f, 1f)
        restY = (y / viewportHeight).coerceIn(0f, 1f)
        plan = GhostPlan.REST; planEnds = t + 4f
    }

    fun drainEvents(): List<GhostBrainEvent> =
        if (pendingEvents.isEmpty()) emptyList() else pendingEvents.toList().also { pendingEvents.clear() }

    fun computeBubble(bubbleWidth: Float, bubbleHeight: Float, lastSeat: Int = seat): BubblePlacement =
        computeBubblePlacement(
            x, y, bubbleWidth, bubbleHeight, viewportWidth, viewportHeight,
            solid, busy, reading?.target?.box, headroom, lastSeat
        ).also { seat = it.seatIndex }

    fun step(dtRaw: Float): GhostSnapshot {
        val dt = dtRaw.coerceIn(0f, MAX_DT_SEC)
        if (reducedMotion) {
            val corner = Spot(if (isRtl) 44f else viewportWidth - 44f, viewportHeight - 60f)
            val free = firstFree(listOf(corner), busy, 28f) != null
            x = if (free) corner.x else if (isRtl) 2f else viewportWidth - 2f
            y = corner.y; vx = 0f; vy = 0f; peek = !free; passThroughTaps = !free
            return buildSnapshot(0f, 0f, 0f)
        }
        t += dt
        advanceTrickTimer()
        if (mood == GhostMood.TYPING && t >= typingActiveUntil && !held && activeTrick == null) setMoodInternal(resolvedIdleMood())
        val kbdActive = keyboardVisible && keyboardPeekEnabled
        val canAuto = !asleep && !held && !inCall && activeTrick != GhostMood.BOO && activeTrick != GhostMood.POOF &&
            activeTrick != GhostMood.POP && !kbdActive && assistantMood == null
        if (!asleep && !held && !inCall && activeTrick == null && !kbdActive && assistantMood == null && t - lastInput > SLEEP_AFTER_SEC) {
            asleep = true; dropReading(); setMoodInternal(GhostMood.SLEEP)
            pendingEvents += GhostBrainEvent.Sleepy
            pendingEvents += GhostBrainEvent.SpeakKey("sleepy")
        }
        if (canAuto && freeRoaming) think()
        if (t >= nextLookAt) {
            nextLookAt = t + LOOK_INTERVAL_SEC
            if (!held && !kbdActive) settleSpot()
        }
        if (!held) {
            val target = goal()
            vx += ((target.x - x) * PULL - vx * DAMPING) * dt
            vy += ((target.y - y) * PULL - vy * DAMPING) * dt
            val speed = hypot(vx, vy)
            if (speed > MAX_SPEED) { vx *= MAX_SPEED / speed; vy *= MAX_SPEED / speed }
            x += vx * dt; y += vy * dt
        }
        val bob = if (asleep || held) 0f else sin(t * BOB_FREQ) * BOB_AMP
        val tilt = if (held) 0f else (vx * TILT_FACTOR).coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG)
        return buildSnapshot(bob, tilt, WAVE_AMP_ACTIVE)
    }

    private fun startTrick(next: GhostMood) {
        awake(); dropReading(); activeTrick = next; pendingPopAfterPoof = false
        when (next) {
            GhostMood.BOO -> {
                held = true; headroom = 16f; trickPhaseEndsAt = t + BOO_DURATION_SEC
                thunderPulseId++; thunderOriginX = x; setMoodInternal(GhostMood.BOO)
                pendingEvents += GhostBrainEvent.Thunder(x)
                pendingEvents += GhostBrainEvent.SpeakKey("boo")
            }
            GhostMood.UMBRELLA -> {
                held = false; headroom = 22f; trickPhaseEndsAt = t + UMBRELLA_DURATION_SEC
                setMoodInternal(GhostMood.UMBRELLA); pendingEvents += GhostBrainEvent.SpeakKey("umbrella")
            }
            GhostMood.POOF -> {
                held = true; headroom = 0f; trickPhaseEndsAt = t + POOF_DURATION_SEC
                pendingPopAfterPoof = true; setMoodInternal(GhostMood.POOF)
            }
            else -> settleFromTrick()
        }
    }

    private fun advanceTrickTimer() {
        val current = activeTrick ?: return
        if (t < trickPhaseEndsAt) return
        if (current == GhostMood.POOF && pendingPopAfterPoof) {
            pendingPopAfterPoof = false; teleport()
            activeTrick = GhostMood.POP; trickPhaseEndsAt = t + POP_DURATION_SEC
            setMoodInternal(GhostMood.POP); pendingEvents += GhostBrainEvent.SpeakKey("poof")
        } else settleFromTrick()
    }

    private fun settleFromTrick() {
        activeTrick = null; pendingPopAfterPoof = false; held = false; headroom = 0f
        setMoodInternal(resolvedIdleMood())
    }

    private fun resolvedIdleMood(): GhostMood = when {
        keyboardVisible && keyboardPeekEnabled -> if (t < typingActiveUntil) GhostMood.TYPING else GhostMood.PEEK_KEYBOARD
        inCall -> GhostMood.ON_CALL
        assistantMood != null -> assistantMood!!
        asleep -> GhostMood.SLEEP
        reading != null -> GhostMood.READ
        else -> GhostMood.CALM
    }

    private fun think() {
        reading?.let { r ->
            val b = r.target.box
            if (b.bottom < 90f || b.top > viewportHeight - 70f) finishReading(0.4f) else readOn(r)
            return
        }
        if (t < planEnds) return
        val nextText = readable.filter {
            it.lines.isNotEmpty() && it.box.width > 0f && it.box.top > 84f &&
                it.box.top < viewportHeight - 120f && (t - (seenAt[it.id] ?: -999f)) > REVISIT_COOLDOWN_SEC
        }.minByOrNull { it.box.top }
        val hasMouse = (t - cursorAt) < 4f && viewportWidth > 767f
        if (nextText != null && !(hasMouse && random() < 0.3f)) return openReading(nextText)
        plan = if (hasMouse) GhostPlan.FOLLOW else GhostPlan.REST
        planEnds = t + (if (hasMouse) 4f else 3f) + random() * 3f
        if (plan != GhostPlan.REST) return
        if (viewportWidth < 768f) {
            restX = if (random() < 0.5f) 0.08f else 0.92f; restY = 0.30f + random() * 0.55f
        } else {
            restX = if (random() < 0.5f) 0.05f else 0.95f; restY = 0.35f + random() * 0.40f
        }
    }

    private fun settleSpot() {
        val compact = viewportWidth < 768f
        passThroughTaps = compact && firstFree(listOf(Spot(x, y)), busy, 23f) == null
        if (plan != GhostPlan.REST && !compact) return
        peek = false
        if (firstFree(listOf(place()), busy, 28f) != null) return
        if (plan == GhostPlan.REST) {
            val m = if (compact) 30f else 48f
            val edges = if (isRtl) listOf(m, viewportWidth - m) else listOf(viewportWidth - m, m)
            val spots = EDGE_FRACTIONS.flatMap { f -> edges.map { ex -> Spot(ex, f * viewportHeight) } }
            firstFree(spots, busy, 28f)?.let { restX = it.x / viewportWidth; restY = it.y / viewportHeight; return }
        }
        peek = compact
        if (peek) passThroughTaps = true
    }

    private fun openReading(target: ReadableTextBox) {
        val lines = target.lines.filter { it.width > 2f }.take(MAX_LINES)
        if (lines.isEmpty()) return
        seenAt[target.id] = t; plan = GhostPlan.READ
        reading = ReadingState(target, lines, 0, t + 0.9f)
        if (viewportWidth < 768f) {
            val b = target.box
            val edge = if (isRtl) 30f else viewportWidth - 30f
            val other = if (isRtl) viewportWidth - 30f else 30f
            val spots = listOf(Spot(edge, b.bottom + 28f), Spot(edge, b.top - 30f), Spot(other, b.bottom + 28f), Spot(other, b.top - 30f))
            readingSpot = firstFree(spots, busy, 26f)?.let { ReadingSpot(it.x, it.y - b.top) }
        }
        setMoodInternal(GhostMood.READ)
        pendingEvents += GhostBrainEvent.ReadingSection(target.section)
    }

    private fun readOn(state: ReadingState) {
        if (t - state.startedAtSec < state.lines[state.index].width / WPS_PX) return
        state.index++; state.startedAtSec = t
        if (state.index >= state.lines.size) finishReading(1.2f + random() * 2f)
    }

    private fun finishReading(pauseSec: Float) {
        dropReading(); plan = GhostPlan.REST
        restX = (x / viewportWidth).coerceIn(0f, 1f); restY = (y / viewportHeight).coerceIn(0f, 1f)
        planEnds = t + pauseSec
        if (activeTrick == null) setMoodInternal(resolvedIdleMood())
    }

    private fun dropReading() { reading = null; readingSpot = null }

    private fun goal(): Spot {
        if (keyboardVisible && keyboardPeekEnabled) {
            val maxY = max(96f, keyboardTopY - ghostHalfHeight - KEYBOARD_GAP_PX)
            val savedX = typingPosXFraction
            val savedY = typingPosYFraction
            if (savedX != null && savedY != null) {
                return Spot(
                    (savedX * viewportWidth).coerceIn(ghostHalfHeight, max(ghostHalfHeight, viewportWidth - ghostHalfHeight)),
                    (savedY * viewportHeight).coerceIn(min(96f, maxY), maxY)
                )
            }
            val dockX = if (isRtl) peekOffsetPx else viewportWidth - peekOffsetPx
            val defaultY = min(viewportHeight * 0.36f, keyboardTopY - ghostHalfHeight - typingClearancePx)
                .coerceIn(min(96f, maxY), maxY)
            return Spot(dockX, defaultY)
        }
        val target = place()
        return if (!peek) target else Spot(if (target.x < viewportWidth * 0.5f) 2f else viewportWidth - 2f, target.y)
    }

    private fun place(): Spot {
        val w = viewportWidth; val h = viewportHeight; val r = reading
        if (w < 768f) {
            if (r != null && readingSpot != null) {
                return Spot(readingSpot!!.x, (r.target.box.top + readingSpot!!.dyFromTop).coerceIn(96f, max(96f, h - 40f)))
            }
            return Spot((restX * w).coerceIn(30f, max(30f, w - 30f)), (restY * h).coerceIn(96f, max(96f, h - 40f)))
        }
        if (r != null) {
            val b = r.target.box; val line = r.lines[r.index.coerceIn(0, r.lines.lastIndex)]
            val rtl = r.target.isRtl || isRtl
            val ty = (b.top + line.y + 14f).coerceIn(110f, max(110f, h - 60f))
            val before = if (rtl) b.right + 50f else b.left - 50f
            if (before > 34f && before < w - 34f) return Spot(before, ty)
            val widest = r.lines.maxOf { l -> if (rtl) b.width - l.x else l.x + l.width }
            val after = if (rtl) b.right - widest - 50f else b.left + widest + 50f
            return Spot(after.coerceIn(40f, max(40f, w - 40f)), ty)
        }
        if (plan == GhostPlan.FOLLOW) {
            val side = if (cursorX > w * 0.5f) -96f else 96f
            return Spot((cursorX + side).coerceIn(40f, max(40f, w - 40f)), (cursorY - 54f).coerceIn(110f, max(110f, h - 50f)))
        }
        return Spot((restX * w).coerceIn(40f, max(40f, w - 40f)), (restY * h).coerceIn(110f, max(110f, h - 50f)))
    }

    private fun computeGaze(): Pair<Float, Float> {
        reading?.let { r ->
            val b = r.target.box; val line = r.lines[r.index.coerceIn(0, r.lines.lastIndex)]
            val p = (((t - r.startedAtSec) * WPS_PX) / max(1f, line.width)).coerceIn(0f, 1f)
            val sweep = ((if (r.target.isRtl || isRtl) 1f - p else p) - 0.5f) * 1.1f
            return (sign(b.centerX - x) * 0.45f + sweep).coerceIn(-1f, 1f) to ((b.top + line.y - y) / 90f).coerceIn(-0.6f, 0.8f)
        }
        if (t - cursorAt > 12f) return (sin(t * 0.7f) * 0.6f) to 0f
        val dx = cursorX - x; val dy = cursorY - y; val d = max(1f, hypot(dx, dy)); val reach = min(1f, d / 60f)
        return ((dx / d) * reach) to ((dy / d) * reach)
    }

    private fun setMoodInternal(next: GhostMood) {
        if (mood == next) return
        mood = next; moodChangedAt = t; pendingEvents += GhostBrainEvent.MoodChanged(next)
    }

    private fun buildSnapshot(bob: Float, tiltDeg: Float, waveAmp: Float): GhostSnapshot {
        val (gx, gy) = computeGaze()
        return GhostSnapshot(
            x, y, vx, vy, bob, tiltDeg, t, waveAmp, gx, gy, mood, max(0f, t - moodChangedAt),
            plan, peek, passThroughTaps, held, asleep, headroom, keyboardVisible && keyboardPeekEnabled,
            tucked, reading?.takeIf { t > it.startedAtSec - 0.4f }?.target?.box,
            reading?.target?.isRtl ?: isRtl, thunderPulseId, thunderOriginX, seat, workProgress
        )
    }
}
