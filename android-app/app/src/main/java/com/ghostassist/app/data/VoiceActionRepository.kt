package com.ghostassist.app.data

import android.content.Context
import com.ghostassist.app.domain.VoiceActionMatcher
import com.ghostassist.app.domain.VoiceActionRule
import com.ghostassist.app.domain.defaultVoiceActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.UUID

/**
 * Atomic JSON-backed repository for programmable [VoiceActionRule] entries.
 * All disk IO runs on [Dispatchers.IO] guarded by a [Mutex].
 */
class VoiceActionRepository(baseDir: File) {
    private val store = AtomicJsonStore(File(baseDir, VOICE_ACTIONS_FILE_NAME))
    private val listSerializer = ListSerializer(VoiceActionRule.serializer())
    private val mutex = Mutex()
    private var loadedFromDisk = false

    private val _rules = MutableStateFlow(defaultVoiceActions())
    val rules: StateFlow<List<VoiceActionRule>> = _rules.asStateFlow()

    val current: List<VoiceActionRule>
        get() = _rules.value

    suspend fun load(): List<VoiceActionRule> = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadLocked()
        }
    }

    suspend fun add(rule: VoiceActionRule): VoiceActionRule = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoadedLocked()
            val normalizedKeyword = VoiceActionMatcher.normalize(rule.keyword)
            require(normalizedKeyword.isNotEmpty()) {
                "Voice action keyword cannot be blank"
            }
            val duplicate = _rules.value.any {
                VoiceActionMatcher.normalize(it.keyword) == normalizedKeyword
            }
            if (duplicate) {
                throw IllegalArgumentException("Voice action keyword already exists: $normalizedKeyword")
            }
            val sanitized = rule.copy(
                id = rule.id.ifBlank { UUID.randomUUID().toString() },
                keyword = rule.keyword.trim(),
                label = rule.label.trim().ifBlank { rule.keyword.trim() }
            )
            val updated = _rules.value + sanitized
            persistLocked(updated)
            sanitized
        }
    }

    suspend fun update(rule: VoiceActionRule): VoiceActionRule = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoadedLocked()
            val normalizedKeyword = VoiceActionMatcher.normalize(rule.keyword)
            require(normalizedKeyword.isNotEmpty()) {
                "Voice action keyword cannot be blank"
            }
            val index = _rules.value.indexOfFirst { it.id == rule.id }
            require(index >= 0) {
                "Voice action not found: ${rule.id}"
            }
            val collides = _rules.value.any {
                it.id != rule.id && VoiceActionMatcher.normalize(it.keyword) == normalizedKeyword
            }
            if (collides) {
                throw IllegalArgumentException("Voice action keyword already exists: $normalizedKeyword")
            }
            val sanitized = rule.copy(
                keyword = rule.keyword.trim(),
                label = rule.label.trim().ifBlank { rule.keyword.trim() }
            )
            val updated = _rules.value.toMutableList().apply { set(index, sanitized) }
            persistLocked(updated)
            sanitized
        }
    }

    suspend fun delete(id: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureLoadedLocked()
            val remaining = _rules.value.filterNot { it.id == id }
            if (remaining.size == _rules.value.size) {
                return@withLock false
            }
            persistLocked(remaining)
            true
        }
    }

    suspend fun toggleEnabled(id: String, enabled: Boolean): VoiceActionRule? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureLoadedLocked()
                val index = _rules.value.indexOfFirst { it.id == id }
                if (index < 0) return@withLock null
                val toggled = _rules.value[index].copy(enabled = enabled)
                val updated = _rules.value.toMutableList().apply { set(index, toggled) }
                persistLocked(updated)
                toggled
            }
        }

    suspend fun resetDefaults(): List<VoiceActionRule> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val defaults = defaultVoiceActions()
            persistLocked(defaults)
            loadedFromDisk = true
            defaults
        }
    }

    private suspend fun ensureLoadedLocked() {
        if (!loadedFromDisk) {
            loadLocked()
        }
    }

    private suspend fun loadLocked(): List<VoiceActionRule> {
        val loaded = store.readOrDefault(listSerializer) { defaultVoiceActions() }
        _rules.value = loaded
        loadedFromDisk = true
        return loaded
    }

    private suspend fun persistLocked(updated: List<VoiceActionRule>) {
        _rules.value = updated
        val persisted = store.write(listSerializer, updated)
        if (!persisted) {
            logDataWarn(TAG, "Failed persisting voice actions to $VOICE_ACTIONS_FILE_NAME")
        }
    }

    companion object {
        private const val TAG = "VoiceActionRepository"
        const val VOICE_ACTIONS_FILE_NAME = "voice_actions.json"

        @Volatile
        private var instance: VoiceActionRepository? = null

        fun getInstance(context: Context): VoiceActionRepository =
            instance ?: synchronized(this) {
                instance ?: VoiceActionRepository(context.applicationContext.filesDir).also {
                    instance = it
                }
            }
    }
}
