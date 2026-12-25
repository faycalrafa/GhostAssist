package com.ghostassist.app.companion.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.ghostassist.app.MainActivity
import com.ghostassist.app.R
import com.ghostassist.app.companion.Box
import com.ghostassist.app.companion.GhostCompanionBrain
import com.ghostassist.app.companion.ReadableLine
import com.ghostassist.app.companion.ReadableTextBox
import com.ghostassist.app.companion.input.AccessibleTextNode
import com.ghostassist.app.companion.input.InputIntentResolver
import com.ghostassist.app.companion.input.InputUndoBuffer
import com.ghostassist.app.data.CommandRepository
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.data.VoiceActionRepository
import com.ghostassist.app.domain.CircleSearchAction
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.domain.InputIntent
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.ClipboardHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * System-wide GhostAssist Accessibility Service hosting the living Ghost overlay
 * (`FLAG_NOT_FOCUSABLE`), Keyboard `:cmd` engine, throttled obstacle scanning (~400ms),
 * clean API 30+ screenshots, Circle or Search, and Summarize Screen flows.
 */
class GhostAccessibilityService : AccessibilityService(), GhostOverlayWindowManager.Callbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val undoBuffer = InputUndoBuffer()

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var commandRepo: CommandRepository
    private lateinit var voiceActionRepo: VoiceActionRepository
    private lateinit var coordinator: ScreenSummarizeCoordinator
    private lateinit var brain: GhostCompanionBrain
    private lateinit var overlayManager: GhostOverlayWindowManager
    private lateinit var voiceController: GhostOverlayVoiceController
    private var callMonitor: GhostCallMonitor? = null

    @Volatile
    private var isInternalUpdating = false
    private var lastScanMs = 0L
    private var lastFocusedText = ""
    private var activeIntent: InputIntent = InputIntent.DirectPromptReply("")

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        try {
            settingsRepo = SettingsRepository.getInstance(this)
            commandRepo = CommandRepository.getInstance(this)
            voiceActionRepo = VoiceActionRepository.getInstance(this)
            coordinator = ScreenSummarizeCoordinator(this)
            val dm = resources.displayMetrics
            val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            brain = GhostCompanionBrain(dm.widthPixels.toFloat(), dm.heightPixels.toFloat(), isRtl, settingsRepo.current.ghostPet.reducedMotion)
            overlayManager = GhostOverlayWindowManager(this, brain, this)
            voiceController = GhostOverlayVoiceController(this, settingsRepo, coordinator, overlayManager, scope, ::extractScreenText)
            callMonitor = GhostCallMonitor(this).also { m -> m.start { if (::brain.isInitialized) brain.setInCall(it) } }
            scope.launch {
                try { settingsRepo.load(); commandRepo.load(); voiceActionRepo.load() }
                catch (t: Throwable) { AppLogger.e(TAG, "Failed loading repos on service connect: ${t.message}", t) }
            }
            scope.launch {
                settingsRepo.settings.collectLatest { s ->
                    overlayManager.applySettings(s.ghostPet, s.themeMode)
                    if (s.ghostPet.overlayEnabled && s.ghostPet.tucked) GhostTuckNotificationHelper.show(this@GhostAccessibilityService)
                    else GhostTuckNotificationHelper.cancel(this@GhostAccessibilityService)
                }
            }
            AppLogger.i(TAG, "GhostAccessibilityService connected")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Error initializing GhostAccessibilityService: ${t.message}", t)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !::overlayManager.isInitialized) return
        try {
            when (event.eventType) {
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> if (!isInternalUpdating && !event.isPassword) {
                    val text = event.text.joinToString("")
                    if (text.isNotEmpty() && event.packageName?.toString() != packageName) {
                        brain.notifyUserTyped()
                        lastFocusedText = text
                        refreshActiveIntent(text)
                    }
                }
                AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                    event.source?.let { src ->
                        if (src.isEditable && !src.isPassword) {
                            lastFocusedText = src.text?.toString().orEmpty()
                            refreshActiveIntent(lastFocusedText)
                        }
                    }
                }
                AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                    val now = System.currentTimeMillis()
                    if (now - lastScanMs >= SCAN_THROTTLE_MS) {
                        lastScanMs = now
                        scanWindowsAndObstacles()
                    }
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Error handling accessibility event ${event.eventType}: ${t.message}", t)
        }
    }

    override fun onInterrupt() { AppLogger.w(TAG, "GhostAccessibilityService interrupted") }

    override fun onDestroy() {
        callMonitor?.stop(); callMonitor = null
        if (::voiceController.isInitialized) voiceController.destroy()
        try { if (::overlayManager.isInitialized) overlayManager.detach() }
        catch (t: Throwable) { AppLogger.e(TAG, "Error detaching overlay on destroy: ${t.message}", t) }
        GhostTuckNotificationHelper.cancel(this)
        scope.cancel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun untuckNow() = mainHandler.post {
        try {
            if (::overlayManager.isInitialized && ::settingsRepo.isInitialized) {
                overlayManager.applySettings(settingsRepo.current.ghostPet.copy(tucked = false), settingsRepo.current.themeMode)
            }
            GhostTuckNotificationHelper.cancel(this)
        } catch (t: Throwable) { AppLogger.e(TAG, "Failed untucking Ghost overlay: ${t.message}", t) }
    }

    private fun refreshActiveIntent(text: String) {
        activeIntent = InputIntentResolver.resolve(text, commandRepo.current)
        val (kbdVisible, kbdTop) = detectKeyboardWindow()
        overlayManager.updateKeyboardState(kbdVisible, kbdTop, InputIntentResolver.displayBadge(activeIntent), undoBuffer.canUndo)
    }

    private fun detectKeyboardWindow(): Pair<Boolean, Float> = try {
        val ime = windows?.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ?: return false to 0f
        val rect = Rect().also(ime::getBoundsInScreen)
        (rect.height() > 120) to rect.top.toFloat()
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed inspecting IME window: ${t.message}", t); false to 0f
    }

    private fun scanWindowsAndObstacles() {
        try {
            val (kbdVisible, kbdTop) = detectKeyboardWindow()
            val solid = mutableListOf<Box>()
            val busy = mutableListOf<Box>()
            val readable = mutableListOf<ReadableTextBox>()
            rootInActiveWindow?.let { root ->
                walkTree(root, 0, 14) { node ->
                    val rect = Rect().also(node::getBoundsInScreen)
                    if (rect.width() <= 0 || rect.height() <= 0) return@walkTree
                    val box = Box(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())
                    val text = node.text?.toString().orEmpty()
                    if (node.isClickable && node.isVisibleToUser && rect.height() < 320 && busy.size < 40) busy.add(box)
                    if (node.isEditable && node.isFocused) {
                        solid.add(box)
                        if (!node.isPassword && text.isNotEmpty()) {
                            lastFocusedText = text
                            activeIntent = InputIntentResolver.resolve(text, commandRepo.current)
                        }
                    } else if (text.length >= 24 && node.isVisibleToUser && readable.size < 12) {
                        readable.add(
                            ReadableTextBox("${rect.left}_${rect.top}_${text.hashCode()}", box,
                                listOf(ReadableLine(0f, 0f, box.width.coerceAtLeast(80f))), "read")
                        )
                    }
                }
                overlayManager.updateObstacles(solid, busy, readable.take(8))
            }
            overlayManager.updateKeyboardState(
                kbdVisible, kbdTop, InputIntentResolver.displayBadge(activeIntent), undoBuffer.canUndo
            )
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Throttled scan failed: ${t.message}", t)
        }
    }

    private fun walkTree(node: AccessibilityNodeInfo, depth: Int, maxDepth: Int, visit: (AccessibilityNodeInfo) -> Unit) {
        if (depth > maxDepth) return
        visit(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walkTree(child, depth + 1, maxDepth, visit)
        }
    }

    override fun isSpeakingOrListening(): Boolean = ::voiceController.isInitialized && voiceController.isActiveSpeechOrListening
    override fun onStopSpeakingOrListening() { if (::voiceController.isInitialized) voiceController.stopSpeakingOrListening() }
    override fun onGhostLongPressVoice() { if (::voiceController.isInitialized) voiceController.startVoiceListening() }

    override fun onSummarizeScreen() {
        val screenText = extractScreenText()
        val title = getString(R.string.overlay_summarize_screen)
        if (!voiceController.isPhononActive()) overlayManager.showAskCard(title, showInput = false, loading = true)
        overlayManager.setBusy(true, GhostMood.THINKING)
        captureCleanScreenshot { bitmap ->
            val jpeg = if (settingsRepo.current.screenAssistVisionEnabled) bitmapToJpeg(bitmap) else null
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            scope.launch {
                val res = coordinator.summarizeScreen(screenText, jpeg, settingsRepo.current.language.tag)
                voiceController.deliverReply(title, res)
            }
        }
    }

    override fun onCircleSearch() {
        val nodes = collectTextNodes()
        captureCleanScreenshot { bitmap -> overlayManager.showCircleSearch(bitmap, nodes) }
    }

    override fun onAskGhostSubmit(question: String) {
        val screenText = extractScreenText()
        val title = getString(R.string.app_name)
        if (!voiceController.isPhononActive()) overlayManager.updateAskCard(loading = true, showInput = false)
        overlayManager.setBusy(true, GhostMood.THINKING)
        scope.launch {
            val res = coordinator.askGhost(question, screenContext = screenText)
            voiceController.deliverReply(title, res)
        }
    }

    override fun onRunIcmFactory() {
        try {
            startActivity(Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed opening MainActivity for ICM Factory: ${t.message}", t)
        }
    }

    override fun onKeyboardExecute() {
        val currentText = findFocusedEditableNode()?.text?.toString().orEmpty().ifBlank { lastFocusedText }
        if (currentText.isBlank()) return
        val intent = InputIntentResolver.resolve(currentText, commandRepo.current)
        if (InputIntentResolver.isActionable(intent)) executeKeyboardIntent(currentText, intent)
    }

    override fun onKeyboardQuickCommand(trigger: String) {
        val currentText = findFocusedEditableNode()?.text?.toString().orEmpty().ifBlank { lastFocusedText }
        if (currentText.isBlank()) return
        executeKeyboardIntent(currentText, InputIntentResolver.resolve("$trigger $currentText", commandRepo.current))
    }

    override fun onKeyboardUndo() {
        val node = findFocusedEditableNode() ?: return
        val original = undoBuffer.undoLast(node.text?.toString().orEmpty()) ?: return
        replaceEditableNodeText(node, original)
        lastFocusedText = original
        refreshActiveIntent(original)
    }

    private fun executeKeyboardIntent(originalText: String, intent: InputIntent) {
        if (intent is InputIntent.RunIcmFactory) { onRunIcmFactory(); return }
        overlayManager.setBusy(true, GhostMood.WORKING)
        scope.launch {
            val res = coordinator.executeIntent(intent)
            overlayManager.setBusy(false)
            if (res.success && res.outputText.isNotBlank()) {
                val node = findFocusedEditableNode()
                if (node != null && replaceEditableNodeText(node, res.outputText)) {
                    undoBuffer.record(originalText, res.outputText)
                    lastFocusedText = res.outputText
                    refreshActiveIntent(res.outputText)
                } else {
                    ClipboardHelper.copyText(this@GhostAccessibilityService, res.outputText, showToast = true)
                }
            } else {
                AppLogger.w(TAG, "Keyboard intent failed: ${res.errorMessage}")
            }
        }
    }

    override fun onCopyText(text: String) { ClipboardHelper.copyText(this, text, showToast = true, toastMessage = getString(R.string.logs_copied)) }
    override fun onTuckChanged(tucked: Boolean) { scope.launch { settingsRepo.updateGhostPet { it.copy(tucked = tucked) } } }

    override fun onTypingPositionChanged(xFraction: Float, yFraction: Float) {
        scope.launch {
            try { settingsRepo.updateGhostPet { it.copy(typingPosXFraction = xFraction, typingPosYFraction = yFraction) } }
            catch (t: Throwable) { AppLogger.e(TAG, "Failed saving typing position: ${t.message}", t) }
        }
    }

    override fun onCircleSearchAction(action: CircleSearchAction, selection: CircleSearchSelection) {
        when (action) {
            CircleSearchAction.CANCEL -> overlayManager.dismissCircleSearch()
            CircleSearchAction.COPY -> {
                ClipboardHelper.copyText(this, selection.extractedText, showToast = true)
                overlayManager.dismissCircleSearch()
            }
            CircleSearchAction.WEB_SEARCH -> {
                val cropBytes = selection.croppedJpegBytes?.copyOf()
                val fallbackText = selection.extractedText
                overlayManager.dismissCircleSearch()
                CircleSearchLensLauncher.launch(this, cropBytes, fallbackText)
            }
            CircleSearchAction.ASK_GHOST -> {
                val ctx = PendingCircleContext(selection.extractedText, selection.croppedJpegBytes?.copyOf())
                overlayManager.dismissCircleSearch()
                if (::voiceController.isInitialized) voiceController.startVoiceListening(ctx)
            }
            CircleSearchAction.TRANSLATE -> {
                overlayManager.updateCircleSearchResult(busy = true)
                scope.launch {
                    val res = coordinator.translateText(selection.extractedText)
                    overlayManager.updateCircleSearchResult(
                        false, res.outputText.takeIf { res.success }, res.errorMessage.takeIf { !res.success }
                    )
                }
            }
        }
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? = try {
        val root = rootInActiveWindow ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && !focused.isPassword) return focused
        var hit: AccessibilityNodeInfo? = null
        walkTree(root, 0, 14) { n ->
            if (hit == null && n.isEditable && n.isFocused && !n.isPassword) hit = n
        }
        hit
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed finding focused editable node: ${t.message}", t)
        null
    }

    private fun replaceEditableNodeText(node: AccessibilityNodeInfo, newText: String): Boolean {
        isInternalUpdating = true
        return try {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            var ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (!ok) {
                ClipboardHelper.copyText(this, newText, showToast = false)
                ok = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            }
            ok
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed replacing editable text: ${t.message}", t)
            false
        } finally {
            mainHandler.postDelayed({ isInternalUpdating = false }, 220L)
        }
    }

    fun extractScreenText(): String = try {
        val sb = StringBuilder()
        rootInActiveWindow?.let { root ->
            walkTree(root, 0, 18) { node ->
                if (sb.length <= 6000 && node.isVisibleToUser && !node.isPassword) {
                    val txt = node.text?.toString()?.trim().orEmpty()
                    if (txt.isNotEmpty()) sb.append(txt).append('\n')
                }
            }
        }
        sb.toString().trim()
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed extracting screen text: ${t.message}", t)
        ""
    }

    private fun collectTextNodes(): List<AccessibleTextNode> = try {
        val result = mutableListOf<AccessibleTextNode>()
        rootInActiveWindow?.let { root ->
            walkTree(root, 0, 18) { node ->
                if (result.size < 300 && node.isVisibleToUser && !node.isPassword) {
                    val txt = node.text?.toString()?.trim().orEmpty()
                    if (txt.isNotEmpty()) {
                        val r = Rect().also(node::getBoundsInScreen)
                        if (r.width() > 0 && r.height() > 0) {
                            result.add(AccessibleTextNode(txt, Box(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat())))
                        }
                    }
                }
            }
        }
        result
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed collecting accessible text nodes: ${t.message}", t)
        emptyList()
    }

    private fun captureCleanScreenshot(onCaptured: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) { onCaptured(null); return }
        overlayManager.hideForScreenshot()
        mainHandler.postDelayed({
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val bmp = try {
                            val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                            val copy = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle(); screenshot.hardwareBuffer.close()
                            copy
                        } catch (t: Throwable) {
                            AppLogger.e(TAG, "Failed decoding screenshot buffer: ${t.message}", t)
                            null
                        }
                        overlayManager.restoreAfterScreenshot()
                        onCaptured(bmp)
                    }

                    override fun onFailure(errorCode: Int) {
                        AppLogger.w(TAG, "takeScreenshot failed with errorCode=$errorCode")
                        overlayManager.restoreAfterScreenshot()
                        onCaptured(null)
                    }
                })
            } catch (t: Throwable) {
                AppLogger.e(TAG, "takeScreenshot threw: ${t.message}", t)
                overlayManager.restoreAfterScreenshot()
                onCaptured(null)
            }
        }, SCREENSHOT_HIDE_DELAY_MS)
    }

    private fun bitmapToJpeg(bitmap: Bitmap?): ByteArray? = try {
        if (bitmap == null || bitmap.isRecycled) null
        else ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 75, it) }.toByteArray()
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed encoding screenshot JPEG: ${t.message}", t)
        null
    }

    companion object {
        private const val TAG = "GhostAccessibility"
        private const val SCAN_THROTTLE_MS = 400L
        private const val SCREENSHOT_HIDE_DELAY_MS = 120L

        @Volatile
        var instance: GhostAccessibilityService? = null
            private set
    }
}
