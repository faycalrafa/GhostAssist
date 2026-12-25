package com.ghostassist.app.voice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.ghostassist.app.R
import com.ghostassist.app.domain.VoiceActionMatch
import com.ghostassist.app.domain.VoiceActionRule
import com.ghostassist.app.domain.VoiceActionType
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.PermissionUtils

sealed interface VoiceExecutionResult {
    data class Launched(val message: String) : VoiceExecutionResult
    data class DelegateToGhost(val prompt: String) : VoiceExecutionResult
    data class Failed(val errorMessage: String) : VoiceExecutionResult
}

/**
 * Executes a matched [VoiceActionRule] using Android intents or delegates back to Ghost.
 * Kept free of `companion/` and `ui/` dependencies.
 */
object VoiceActionExecutor {
    private const val TAG = "VoiceActionExecutor"
    private const val CHROME_PACKAGE = "com.android.chrome"

    fun execute(context: Context, match: VoiceActionMatch): VoiceExecutionResult {
        val rule = match.rule
        return when (rule.actionType) {
            VoiceActionType.CALL_CONTACT -> callContact(context, rule)
            VoiceActionType.SEND_EMAIL -> sendEmail(context, rule, match.spokenTail)
            VoiceActionType.OPEN_APP -> openApp(context, rule)
            VoiceActionType.SEARCH_CHROME -> searchChrome(context, rule, match.spokenTail)
            VoiceActionType.OPEN_URL -> openUrl(context, rule)
            VoiceActionType.ASK_GHOST -> delegateToGhost(rule, match.spokenTail)
        }
    }

    private fun callContact(context: Context, rule: VoiceActionRule): VoiceExecutionResult {
        val number = rule.targetValue.trim()
        if (number.isEmpty()) {
            return failed(context, "Missing phone number for '${rule.keyword}'")
        }
        val action = if (PermissionUtils.hasCallPhonePermission(context)) {
            Intent.ACTION_CALL
        } else {
            Intent.ACTION_DIAL
        }
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(number)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            context = context,
            intent = intent,
            successLabel = rule.displayTarget.ifBlank { rule.label.ifBlank { number } }
        )
    }

    private fun sendEmail(
        context: Context,
        rule: VoiceActionRule,
        spokenTail: String
    ): VoiceExecutionResult {
        val recipient = rule.targetValue.trim()
        if (recipient.isEmpty()) {
            return failed(context, "Missing recipient email for '${rule.keyword}'")
        }
        val body = spokenTail.ifBlank { rule.extraBody }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            if (rule.extraSubject.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, rule.extraSubject)
            }
            if (body.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, body)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            context = context,
            intent = intent,
            successLabel = rule.displayTarget.ifBlank { recipient }
        )
    }

    private fun openApp(context: Context, rule: VoiceActionRule): VoiceExecutionResult {
        val packageName = rule.targetValue.trim()
        if (packageName.isEmpty()) {
            return failed(context, "Missing app package for '${rule.keyword}'")
        }
        val intent = try {
            context.packageManager.getLaunchIntentForPackage(packageName)
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed resolving launch intent for $packageName: ${t.message}", t)
            null
        }
        if (intent == null) {
            return failed(context, "App not found: $packageName")
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(
            context = context,
            intent = intent,
            successLabel = rule.displayTarget.ifBlank { rule.label.ifBlank { packageName } }
        )
    }

    private fun searchChrome(
        context: Context,
        rule: VoiceActionRule,
        spokenTail: String
    ): VoiceExecutionResult {
        val query = spokenTail.ifBlank { rule.targetValue }.trim().ifBlank { "search" }
        val url = "https://www.google.com/search?q=${Uri.encode(query)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (isPackageInstalled(context, CHROME_PACKAGE)) {
                setPackage(CHROME_PACKAGE)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(context = context, intent = intent, successLabel = query)
    }

    private fun openUrl(context: Context, rule: VoiceActionRule): VoiceExecutionResult {
        val raw = rule.targetValue.trim()
        if (raw.isEmpty()) {
            return failed(context, "Missing URL for '${rule.keyword}'")
        }
        val normalized = if (raw.contains("://")) raw else "https://$raw"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(
            context = context,
            intent = intent,
            successLabel = rule.displayTarget.ifBlank { normalized }
        )
    }

    private fun delegateToGhost(rule: VoiceActionRule, spokenTail: String): VoiceExecutionResult {
        val prompt = listOf(rule.targetValue, spokenTail)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        return VoiceExecutionResult.DelegateToGhost(prompt = prompt)
    }

    private fun launchIntent(
        context: Context,
        intent: Intent,
        successLabel: String
    ): VoiceExecutionResult = try {
        context.startActivity(intent)
        AppLogger.i(TAG, "Executed voice action: $successLabel")
        VoiceExecutionResult.Launched(
            message = context.getString(R.string.voice_executed_fmt, successLabel)
        )
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Failed launching voice action '$successLabel': ${t.message}", t)
        failed(context, t.message ?: context.getString(R.string.voice_error_generic))
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    } catch (t: PackageManager.NameNotFoundException) {
        AppLogger.d(TAG, "Package not installed: $packageName")
        false
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Error checking package $packageName: ${t.message}", t)
        false
    }

    private fun failed(context: Context, detail: String): VoiceExecutionResult.Failed {
        val message = detail.ifBlank { context.getString(R.string.voice_error_generic) }
        AppLogger.w(TAG, "Voice action failed: $message")
        return VoiceExecutionResult.Failed(message)
    }
}
