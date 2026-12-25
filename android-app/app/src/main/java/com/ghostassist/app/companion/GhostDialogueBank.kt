package com.ghostassist.app.companion

import android.content.Context
import androidx.annotation.ArrayRes
import com.ghostassist.app.R
import com.ghostassist.app.util.AppLogger
import kotlin.random.Random

/** Loads localized EN/FR/AR dialogue lines from `res/values/ghost_strings.xml` (all locales). */
class GhostDialogueBank(private val context: Context) {

    companion object {
        private const val TAG = "GhostDialogueBank"
    }

    fun accessibilityLabel(): String = safeString(
        R.string.ghost_accessibility_label,
        "GhostAssist companion"
    )

    fun nudgeYes(): String = safeString(R.string.ghost_nudge_yes, "Open")

    fun nudgeNo(): String = safeString(R.string.ghost_nudge_no, "Not now")

    fun greet(): String = pick(R.array.ghost_greet, "Hello!")

    fun back(): String = pick(R.array.ghost_back, "Welcome back!")

    fun hover(): String = pick(R.array.ghost_hover, "Hi!")

    fun boo(): String = pick(R.array.ghost_boo, "BOO!")

    fun umbrella(): String = pick(R.array.ghost_umbrella, "Much better.")

    fun poof(): String = pick(R.array.ghost_poof, "Over here!")

    fun sleepy(): String = pick(R.array.ghost_sleepy, "Still there?")

    fun nudge(): String = pick(R.array.ghost_nudge, "Need a quick :fix?")

    fun forEventKey(key: String): String = when (key) {
        "greet" -> greet()
        "back" -> back()
        "hover" -> hover()
        "boo" -> boo()
        "umbrella" -> umbrella()
        "poof" -> poof()
        "sleepy" -> sleepy()
        "nudge" -> nudge()
        else -> forSection(key) ?: hover()
    }

    fun forSection(section: String): String? = when (section.lowercase()) {
        "factories" -> pickOrNull(R.array.ghost_say_factories)
        "studio" -> pickOrNull(R.array.ghost_say_studio)
        "runs" -> pickOrNull(R.array.ghost_say_runs)
        "models" -> pickOrNull(R.array.ghost_say_models)
        "settings" -> pickOrNull(R.array.ghost_say_settings)
        "keyboard" -> pickOrNull(R.array.ghost_say_keyboard)
        "circle" -> pickOrNull(R.array.ghost_say_circle)
        "arabic" -> pickOrNull(R.array.ghost_say_arabic)
        "read" -> pickOrNull(R.array.ghost_say_read)
        "working" -> pickOrNull(R.array.ghost_say_working)
        "listening" -> pickOrNull(R.array.ghost_say_listening)
        "about" -> pickOrNull(R.array.ghost_say_about)
        else -> null
    }

    private fun pick(@ArrayRes resId: Int, fallback: String): String =
        pickOrNull(resId) ?: fallback

    private fun pickOrNull(@ArrayRes resId: Int): String? {
        return try {
            val items = context.resources.getStringArray(resId).filter { it.isNotBlank() }
            if (items.isEmpty()) null else items[Random.nextInt(items.size)]
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed loading string array $resId: ${t.message}", t)
            null
        }
    }

    private fun safeString(resId: Int, fallback: String): String {
        return try {
            context.getString(resId)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed loading string $resId: ${t.message}", t)
            fallback
        }
    }
}
