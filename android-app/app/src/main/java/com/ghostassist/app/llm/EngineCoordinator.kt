package com.ghostassist.app.llm

import android.content.Context
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.ApiPreset
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.domain.LocalModelInfo
import com.ghostassist.app.domain.ModelLoadingState
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates atomic engine selection, model loading/unloading, and exposes a single
 * [LlmSessionFactory] enforcing fresh zero-history sessions across the entire app.
 */
class EngineCoordinator private constructor(private val appContext: Context) {

    private val TAG = "EngineCoordinator"
    private val coordinatorMutex = Mutex()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var activeLoadJob: Job? = null

    private val settingsRepository = SettingsRepository.getInstance(appContext)
    val cloudEngine = OpenAiCloudEngine()

    private val _loadingState = MutableStateFlow<ModelLoadingState>(ModelLoadingState.Idle)
    val loadingState: StateFlow<ModelLoadingState> = _loadingState.asStateFlow()

    val sessionFactory: LlmSessionFactory = LlmSessionFactory { resolveActiveEngine() }

    fun resolveActiveEngine(): LlmEngine {
        val settings = settingsRepository.current
        return when (settings.selectedEngine) {
            EngineType.LITERT_LM -> LiteRtLmEngineManager.getInstance(appContext)
            EngineType.LLAMA_CPP -> LlamaCppEngineManager.getInstance(appContext)
            EngineType.CLOUD_OPENAI -> {
                val preset = settingsRepository.getActivePreset(settings)
                if (preset != null) {
                    cloudEngine.updateConfig(preset.baseUrl, preset.apiKey, preset.modelId)
                }
                cloudEngine
            }
        }
    }

    suspend fun activateCloudPreset(preset: ApiPreset): Result<Unit> = withContext(Dispatchers.IO) {
        coordinatorMutex.withLock {
            try {
                activeLoadJob?.cancel()
                activeLoadJob = null
                unloadLocalEnginesLocked()

                if (preset.baseUrl.isBlank() || preset.modelId.isBlank()) {
                    val msg = "Preset base URL and model ID must not be blank."
                    _loadingState.value = ModelLoadingState.Error(msg)
                    return@withContext Result.failure(IllegalArgumentException(msg))
                }

                _loadingState.value = ModelLoadingState.Loading(preset.modelId, "Cloud API")
                cloudEngine.updateConfig(preset.baseUrl, preset.apiKey, preset.modelId)
                val ready = cloudEngine.initialize()
                if (!ready) {
                    val msg = "Missing API key for remote endpoint ${preset.baseUrl}."
                    _loadingState.value = ModelLoadingState.Error(msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                settingsRepository.upsertPreset(preset)
                settingsRepository.selectPreset(preset.id)
                settingsRepository.setSelectedEngine(EngineType.CLOUD_OPENAI)
                _loadingState.value = ModelLoadingState.Ready(
                    modelName = preset.modelId,
                    engineType = EngineType.CLOUD_OPENAI,
                    backend = "Cloud (${preset.name})"
                )
                AppLogger.i(TAG, "Activated cloud preset '${preset.name}' (${preset.modelId}).")
                Result.success(Unit)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed activating cloud preset: ${t.message}", t)
                _loadingState.value = ModelLoadingState.Error(t.message ?: "Cloud activation failed")
                Result.failure(t)
            }
        }
    }

    suspend fun activateLocalModel(model: LocalModelInfo): Result<Unit> = withContext(Dispatchers.IO) {
        coordinatorMutex.withLock {
            try {
                activeLoadJob?.cancel()
                activeLoadJob = null
                unloadLocalEnginesLocked()

                val file = File(model.filePath)
                if (!file.exists() || file.length() <= 0L) {
                    val msg = "Model file missing or empty: ${model.name}"
                    _loadingState.value = ModelLoadingState.Error(msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                settingsRepository.setSelectedEngine(model.engineType)
                settingsRepository.setLocalModel(model.filePath, model.mmprojPath)
                val accelerator = settingsRepository.current.preferredAccelerator
                _loadingState.value = ModelLoadingState.Loading(model.name, accelerator)

                activeLoadJob = scope.launch {
                    try {
                        if (model.engineType == EngineType.LLAMA_CPP) {
                            val llama = LlamaCppEngineManager.getInstance(appContext)
                            val ok = llama.initialize(
                                modelPath = model.filePath,
                                modelName = model.name,
                                mmprojPath = model.mmprojPath,
                                preferredAccelerator = accelerator
                            )
                            _loadingState.value = if (ok) {
                                ModelLoadingState.Ready(model.name, EngineType.LLAMA_CPP, llama.getActiveBackend())
                            } else {
                                ModelLoadingState.Error("Failed to load ${model.name} on llama.cpp.")
                            }
                        } else {
                            val liteRt = LiteRtLmEngineManager.getInstance(appContext)
                            val ok = liteRt.initialize(
                                modelPath = model.filePath,
                                modelName = model.name,
                                preferredAccelerator = accelerator
                            )
                            _loadingState.value = if (ok) {
                                ModelLoadingState.Ready(model.name, EngineType.LITERT_LM, liteRt.getActiveBackend())
                            } else {
                                ModelLoadingState.Error("Failed to load ${model.name} on LiteRT-LM.")
                            }
                        }
                    } catch (t: Throwable) {
                        AppLogger.e(TAG, "Background model load failed: ${t.message}", t)
                        _loadingState.value = ModelLoadingState.Error(t.message ?: "Model load failed")
                    }
                }
                Result.success(Unit)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Error activating local model: ${t.message}", t)
                _loadingState.value = ModelLoadingState.Error(t.message ?: "Model activation failed")
                Result.failure(t)
            }
        }
    }

    suspend fun offloadAll(): Result<Unit> = withContext(Dispatchers.IO) {
        coordinatorMutex.withLock {
            try {
                activeLoadJob?.cancel()
                activeLoadJob = null
                unloadLocalEnginesLocked()
                _loadingState.value = ModelLoadingState.Idle
                AppLogger.i(TAG, "All local engines offloaded.")
                Result.success(Unit)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Error offloading engines: ${t.message}", t)
                Result.failure(t)
            }
        }
    }

    private suspend fun unloadLocalEnginesLocked() {
        try {
            LiteRtLmEngineManager.getInstance(appContext).unload()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Warning unloading LiteRT-LM: ${t.message}", t)
        }
        try {
            LlamaCppEngineManager.getInstance(appContext).unload()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Warning unloading llama.cpp: ${t.message}", t)
        }
    }

    companion object {
        @Volatile
        private var instance: EngineCoordinator? = null

        fun getInstance(context: Context): EngineCoordinator =
            instance ?: synchronized(this) {
                instance ?: EngineCoordinator(context.applicationContext).also { instance = it }
            }
    }
}
