package com.ghostassist.app.ui.common

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import com.ghostassist.app.domain.AppLanguage
import java.util.Locale

private val ARABIC_RANGE = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")

/** True when the first strong directional character in [text] is right-to-left. */
fun isRtl(text: String): Boolean {
    for (ch in text) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            else -> continue
        }
    }
    return false
}

/** True when Arabic letters make up at least half of the letter characters in [text]. */
fun mostlyArabic(text: String): Boolean {
    var arabicCount = 0
    var otherLetters = 0
    for (ch in text) {
        if (!ch.isLetter()) continue
        if (ARABIC_RANGE.matches(ch.toString())) {
            arabicCount++
        } else {
            otherLetters++
        }
    }
    return arabicCount > 0 && arabicCount >= otherLetters
}

/** Returns the resolved BCP-47 language tag for [language] (system language when [AppLanguage.SYSTEM]). */
fun effectiveLocaleTag(language: AppLanguage): String {
    if (language != AppLanguage.SYSTEM && language.tag.isNotBlank()) {
        return language.tag
    }
    val sysLang = Locale.getDefault().language.lowercase(Locale.ROOT)
    return when (sysLang) {
        "fr" -> "fr"
        "ar" -> "ar"
        else -> "en"
    }
}

/** Applies [language] to [context]'s configuration and returns the updated configuration context. */
fun applyLocale(context: Context, language: AppLanguage): Context {
    val locale = if (language == AppLanguage.SYSTEM) {
        val systemLocales = context.resources.configuration.locales
        if (!systemLocales.isEmpty) systemLocales[0] else Locale.getDefault()
    } else {
        Locale.forLanguageTag(effectiveLocaleTag(language))
    }
    Locale.setDefault(locale)
    val config = Configuration(context.resources.configuration)
    config.setLocales(LocaleList(locale))
    config.setLayoutDirection(locale)
    return context.createConfigurationContext(config)
}
