package com.ghostassist.app.ui.voice

import android.Manifest
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.VoiceActionRule
import com.ghostassist.app.domain.VoiceActionType
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.PermissionUtils

private const val TAG = "VoiceActionEditor"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceActionEditorDialog(
    existing: VoiceActionRule?,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (
        keyword: String,
        label: String,
        actionType: VoiceActionType,
        targetValue: String,
        displayTarget: String,
        extraSubject: String,
        extraBody: String
    ) -> Unit
) {
    val context = LocalContext.current
    var keyword by remember(existing) { mutableStateOf(existing?.keyword.orEmpty()) }
    var label by remember(existing) { mutableStateOf(existing?.label.orEmpty()) }
    var actionType by remember(existing) {
        mutableStateOf(existing?.actionType ?: VoiceActionType.CALL_CONTACT)
    }
    var targetValue by remember(existing) { mutableStateOf(existing?.targetValue.orEmpty()) }
    var displayTarget by remember(existing) { mutableStateOf(existing?.displayTarget.orEmpty()) }
    var extraSubject by remember(existing) { mutableStateOf(existing?.extraSubject.orEmpty()) }
    var extraBody by remember(existing) { mutableStateOf(existing?.extraBody.orEmpty()) }
    var showAppPicker by remember { mutableStateOf(false) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri: Uri? ->
        if (uri != null) {
            val picked = readPickedContactPhone(context, uri)
            if (picked != null) {
                targetValue = picked.second
                displayTarget = picked.first
                if (label.isBlank()) label = picked.first
            }
        }
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactPickerLauncher.launch(null)
        }
    }

    val canSave = keyword.trim().isNotEmpty() && when (actionType) {
        VoiceActionType.SEARCH_CHROME, VoiceActionType.ASK_GHOST -> true
        else -> targetValue.trim().isNotEmpty()
    }

    ObsidianDialog(
        title = stringResource(
            if (existing == null) R.string.voice_actions_add else R.string.action_edit
        ),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss
            )
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_save),
                enabled = canSave,
                onClick = {
                    onSave(
                        keyword,
                        label,
                        actionType,
                        targetValue,
                        displayTarget,
                        extraSubject,
                        extraBody
                    )
                }
            )
        }
    ) {
        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            label = { Text(stringResource(R.string.voice_action_keyword)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text(stringResource(R.string.voice_action_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.voice_action_type),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            VoiceActionType.entries.forEach { type ->
                FilterChip(
                    selected = actionType == type,
                    onClick = {
                        if (actionType != type) {
                            actionType = type
                            targetValue = ""
                            displayTarget = ""
                        }
                    },
                    label = { Text(stringResource(voiceActionTypeLabelRes(type))) }
                )
            }
        }

        when (actionType) {
            VoiceActionType.CALL_CONTACT -> {
                OutlinedTextField(
                    value = targetValue,
                    onValueChange = {
                        targetValue = it
                        if (displayTarget.isBlank()) displayTarget = it
                    },
                    label = { Text(stringResource(R.string.voice_action_target)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ObsidianSecondaryButton(
                    text = stringResource(R.string.voice_action_pick_contact),
                    onClick = {
                        if (PermissionUtils.hasReadContactsPermission(context)) {
                            contactPickerLauncher.launch(null)
                        } else {
                            contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    },
                    leadingIcon = { Icon(Icons.Outlined.Contacts, contentDescription = null) }
                )
            }

            VoiceActionType.SEND_EMAIL -> {
                OutlinedTextField(
                    value = targetValue,
                    onValueChange = {
                        targetValue = it
                        displayTarget = it
                    },
                    label = { Text(stringResource(R.string.voice_action_target)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = extraSubject,
                    onValueChange = { extraSubject = it },
                    label = { Text(stringResource(R.string.voice_action_email_subject)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = extraBody,
                    onValueChange = { extraBody = it },
                    label = { Text(stringResource(R.string.voice_action_email_body)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            VoiceActionType.OPEN_APP -> {
                if (targetValue.isNotBlank()) {
                    Text(
                        text = "${displayTarget.ifBlank { targetValue }} ($targetValue)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ObsidianSecondaryButton(
                    text = stringResource(R.string.voice_action_pick_app),
                    onClick = { showAppPicker = true },
                    leadingIcon = { Icon(Icons.Outlined.Apps, contentDescription = null) }
                )
            }

            VoiceActionType.SEARCH_CHROME,
            VoiceActionType.OPEN_URL,
            VoiceActionType.ASK_GHOST -> {
                OutlinedTextField(
                    value = targetValue,
                    onValueChange = {
                        targetValue = it
                        displayTarget = it
                    },
                    label = { Text(stringResource(R.string.voice_action_target)) },
                    minLines = if (actionType == VoiceActionType.ASK_GHOST) 2 else 1,
                    singleLine = actionType != VoiceActionType.ASK_GHOST,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }

    if (showAppPicker) {
        InstalledAppPickerDialog(
            onSelect = { entry ->
                targetValue = entry.packageName
                displayTarget = entry.label
                if (label.isBlank()) label = entry.label
                showAppPicker = false
            },
            onDismiss = { showAppPicker = false }
        )
    }
}

private fun readPickedContactPhone(context: Context, contactUri: Uri): Pair<String, String>? = try {
    val resolver = context.contentResolver
    val projection = arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME)
    resolver.query(contactUri, projection, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return null
        val id = cursor.getString(0) ?: return null
        val name = cursor.getString(1).orEmpty()
        val phoneProjection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            phoneProjection,
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(id),
            null
        )?.use { phoneCursor ->
            if (!phoneCursor.moveToFirst()) return null
            val number = phoneCursor.getString(0)?.trim().orEmpty()
            if (number.isEmpty()) return null
            name.ifBlank { number } to number
        }
    }
} catch (t: Throwable) {
    AppLogger.e(TAG, "Failed reading picked contact: ${t.message}", t)
    null
}
