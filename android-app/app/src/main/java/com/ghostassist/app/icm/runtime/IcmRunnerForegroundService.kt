package com.ghostassist.app.icm.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ghostassist.app.MainActivity
import com.ghostassist.app.R
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.SubagentAuditRecord
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.IcmWorkspaceStore
import com.ghostassist.app.icm.RunArchiver
import com.ghostassist.app.llm.EngineCoordinator
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.io.File

/**
 * Live progress state exposed by [IcmRunnerForegroundService] for the Run Inspector
 * and the Ghost Companion's `WORKING` progress ring.
 */
data class IcmRunnerUiState(
    val isRunning: Boolean = false,
    val factorySlug: String? = null,
    val runId: String? = null,
    val runSlug: String? = null,
    val status: RunStatus = RunStatus.PENDING,
    val stageIndex: Int = 0,
    val totalStages: Int = 0,
    val stageTitle: String = "",
    val sliceIndex: Int? = null,
    val totalSlices: Int = 0,
    val statusMessage: String = "",
    val progress: Float = 0f,
    val auditRecords: List<SubagentAuditRecord> = emptyList(),
    val lastError: String? = null
)

/**
 * Foreground service hosting the on-device ICM Factory [ThinOrchestrator] and exposing
 * live [IcmRunnerUiState] updates.
 */
class IcmRunnerForegroundService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val binder = LocalBinder()

    lateinit var workspaceStore: IcmWorkspaceStore
        private set
    lateinit var factoryRepository: FactoryRepository
        private set
    lateinit var runArchiver: RunArchiver
        private set
    lateinit var orchestrator: ThinOrchestrator
        private set

    inner class LocalBinder : Binder() {
        fun getService(): IcmRunnerForegroundService = this@IcmRunnerForegroundService
        fun getOrchestrator(): ThinOrchestrator = orchestrator
        fun getFactoryRepository(): FactoryRepository = factoryRepository
    }

    override fun onCreate() {
        super.onCreate()
        AppLogger.i(TAG, "IcmRunnerForegroundService onCreate")
        try {
            val rootDir = File(applicationContext.filesDir, WORKSPACES_DIR_NAME)
            workspaceStore = IcmWorkspaceStore(rootDir)
            factoryRepository = FactoryRepository(workspaceStore)
            runArchiver = RunArchiver(workspaceStore)

            val sessionFactory = EngineCoordinator.getInstance(applicationContext).sessionFactory
            val leaseStore = SubagentLeaseStore(File(rootDir, SubagentLeaseStore.LEASE_FILE_NAME))
            val checkEvaluator = StageCheckEvaluator(workspaceStore, sessionFactory)
            val runtime = SubagentIsolationRuntime(
                workspaceStore = workspaceStore,
                sessionFactory = sessionFactory,
                leaseStore = leaseStore,
                checkEvaluator = checkEvaluator
            )
            orchestrator = ThinOrchestrator(
                workspaceStore = workspaceStore,
                runArchiver = runArchiver,
                runtime = runtime,
                leaseStore = leaseStore,
                checkEvaluator = checkEvaluator
            )

            createNotificationChannel()
            safeStartForeground("GhostAssist ICM Runner ready")

            orchestrator.state.onEach { orchState ->
                val ui = orchState.toUiState()
                _uiState.value = ui
                updateNotification(ui.statusMessage.ifBlank { "ICM status: ${ui.status.name}" })
            }.launchIn(serviceScope)

            serviceScope.launch {
                try {
                    leaseStore.sweepExpiredLeases()
                    factoryRepository.initializeIfEmpty()
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Failed initializing ICM runner workspace: ${t.message}", t)
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed creating IcmRunnerForegroundService: ${t.message}", t)
            _uiState.value = _uiState.value.copy(lastError = t.message)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLogger.i(TAG, "onStartCommand action=${intent?.action}")
        try {
            when (intent?.action) {
                ACTION_START_RUN -> {
                    val factorySlug = intent.getStringExtra(EXTRA_FACTORY_SLUG).orEmpty()
                    val requestText = intent.getStringExtra(EXTRA_REQUEST_TEXT).orEmpty()
                    val gateName = intent.getStringExtra(EXTRA_GATE_POLICY)
                    val gatePolicy = runCatching {
                        if (gateName.isNullOrBlank()) GatePolicy.HUMAN_APPROVAL else GatePolicy.valueOf(gateName)
                    }.getOrDefault(GatePolicy.HUMAN_APPROVAL)
                    if (factorySlug.isNotBlank() && requestText.isNotBlank()) {
                        startFactoryRun(factorySlug, requestText, gatePolicy)
                    } else {
                        AppLogger.w(TAG, "ACTION_START_RUN missing factorySlug or requestText")
                    }
                }
                ACTION_APPROVE_GATE -> {
                    val factorySlug = intent.getStringExtra(EXTRA_FACTORY_SLUG).orEmpty()
                    if (factorySlug.isNotBlank()) approveGate(factorySlug)
                }
                ACTION_REJECT_GATE -> {
                    val factorySlug = intent.getStringExtra(EXTRA_FACTORY_SLUG).orEmpty()
                    val reason = intent.getStringExtra(EXTRA_REASON).orEmpty()
                    if (factorySlug.isNotBlank()) rejectGate(factorySlug, reason)
                }
                ACTION_CANCEL_RUN -> {
                    val factorySlug = intent.getStringExtra(EXTRA_FACTORY_SLUG).orEmpty()
                    if (factorySlug.isNotBlank()) cancelRun(factorySlug)
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Error handling command '${intent?.action}': ${t.message}", t)
            _uiState.value = _uiState.value.copy(lastError = t.message)
        }
        return START_STICKY
    }

    fun startFactoryRun(
        factorySlug: String,
        requestText: String,
        gatePolicy: GatePolicy = GatePolicy.HUMAN_APPROVAL
    ) {
        serviceScope.launch {
            try {
                val factory = factoryRepository.getFactory(factorySlug)
                if (factory == null) {
                    val msg = "Factory not found: $factorySlug"
                    AppLogger.e(TAG, msg)
                    _uiState.value = _uiState.value.copy(lastError = msg, status = RunStatus.FAILED)
                    return@launch
                }
                orchestrator.startAndRun(factory, requestText, gatePolicy).onFailure { error ->
                    AppLogger.e(TAG, "startAndRun failed for $factorySlug: ${error.message}", error)
                    _uiState.value = _uiState.value.copy(lastError = error.message)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error running factory '$factorySlug': ${t.message}", t)
                _uiState.value = _uiState.value.copy(lastError = t.message, status = RunStatus.FAILED)
            }
        }
    }

    fun approveGate(factorySlug: String) {
        serviceScope.launch {
            try {
                val factory = factoryRepository.getFactory(factorySlug) ?: return@launch
                orchestrator.approveGate(factory).onFailure { error ->
                    AppLogger.e(TAG, "approveGate failed for $factorySlug: ${error.message}", error)
                    _uiState.value = _uiState.value.copy(lastError = error.message)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error approving gate for '$factorySlug': ${t.message}", t)
                _uiState.value = _uiState.value.copy(lastError = t.message)
            }
        }
    }

    fun rejectGate(factorySlug: String, reason: String) {
        serviceScope.launch {
            try {
                val factory = factoryRepository.getFactory(factorySlug) ?: return@launch
                orchestrator.rejectGate(factory, reason).onFailure { error ->
                    AppLogger.e(TAG, "rejectGate failed for $factorySlug: ${error.message}", error)
                    _uiState.value = _uiState.value.copy(lastError = error.message)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error rejecting gate for '$factorySlug': ${t.message}", t)
                _uiState.value = _uiState.value.copy(lastError = t.message)
            }
        }
    }

    fun cancelRun(factorySlug: String) {
        serviceScope.launch {
            try {
                val factory = factoryRepository.getFactory(factorySlug) ?: return@launch
                orchestrator.cancelRun(factory).onFailure { error ->
                    AppLogger.e(TAG, "cancelRun failed for $factorySlug: ${error.message}", error)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error cancelling run for '$factorySlug': ${t.message}", t)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        AppLogger.w(TAG, "IcmRunnerForegroundService timeout (type=$fgsType, startId=$startId). Stopping.")
        stopSelf(startId)
    }

    override fun onDestroy() {
        super.onDestroy()
        AppLogger.i(TAG, "IcmRunnerForegroundService onDestroy")
        serviceScope.cancel()
    }

    private fun OrchestratorState.toUiState(): IcmRunnerUiState {
        val run = activeRun ?: return IcmRunnerUiState(lastError = lastError)
        val stageProgress = if (totalStages > 0) {
            val base = run.currentStageIndex.toFloat() / totalStages.toFloat()
            val slicePart = if (run.totalSlices > 0 && run.currentSliceIndex != null) {
                ((run.currentSliceIndex - 1).coerceAtLeast(0).toFloat() / run.totalSlices.toFloat()) / totalStages.toFloat()
            } else {
                0f
            }
            when (run.status) {
                RunStatus.PASSED, RunStatus.ARCHIVED -> 1f
                else -> (base + slicePart).coerceIn(0f, 1f)
            }
        } else {
            0f
        }
        return IcmRunnerUiState(
            isRunning = run.status == RunStatus.RUNNING || run.status == RunStatus.PENDING,
            factorySlug = run.factorySlug,
            runId = run.runId,
            runSlug = run.runSlug,
            status = run.status,
            stageIndex = run.currentStageIndex,
            totalStages = totalStages,
            stageTitle = currentStageTitle,
            sliceIndex = run.currentSliceIndex,
            totalSlices = run.totalSlices,
            statusMessage = run.statusMessage,
            progress = stageProgress,
            auditRecords = auditRecords,
            lastError = lastError
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GhostAssist ICM Factory Runner",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Tracks active isolated single-task ICM subagent runs."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("GhostAssist ICM")
            .setContentText(statusText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun safeStartForeground(statusText: String) {
        try {
            val notification = buildNotification(statusText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed starting ICM foreground service: ${t.message}", t)
        }
    }

    private fun updateNotification(statusText: String) {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(statusText))
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed updating ICM notification: ${t.message}", t)
        }
    }

    companion object {
        private const val TAG = "IcmRunnerFgs"
        const val WORKSPACES_DIR_NAME = "icm_workspaces"
        const val CHANNEL_ID = "ghostassist_icm_channel"
        const val NOTIFICATION_ID = 2002

        const val ACTION_START_RUN = "com.ghostassist.app.icm.START_RUN"
        const val ACTION_APPROVE_GATE = "com.ghostassist.app.icm.APPROVE_GATE"
        const val ACTION_REJECT_GATE = "com.ghostassist.app.icm.REJECT_GATE"
        const val ACTION_CANCEL_RUN = "com.ghostassist.app.icm.CANCEL_RUN"

        const val EXTRA_FACTORY_SLUG = "factory_slug"
        const val EXTRA_REQUEST_TEXT = "request_text"
        const val EXTRA_GATE_POLICY = "gate_policy"
        const val EXTRA_REASON = "reason"

        private val _uiState = MutableStateFlow(IcmRunnerUiState())
        val uiState: StateFlow<IcmRunnerUiState> = _uiState.asStateFlow()

        fun startRun(
            context: Context,
            factorySlug: String,
            requestText: String,
            gatePolicy: GatePolicy = GatePolicy.HUMAN_APPROVAL
        ) {
            val intent = Intent(context, IcmRunnerForegroundService::class.java).apply {
                action = ACTION_START_RUN
                putExtra(EXTRA_FACTORY_SLUG, factorySlug)
                putExtra(EXTRA_REQUEST_TEXT, requestText)
                putExtra(EXTRA_GATE_POLICY, gatePolicy.name)
            }
            dispatchServiceIntent(context, intent)
        }

        fun approveGate(context: Context, factorySlug: String) {
            val intent = Intent(context, IcmRunnerForegroundService::class.java).apply {
                action = ACTION_APPROVE_GATE
                putExtra(EXTRA_FACTORY_SLUG, factorySlug)
            }
            dispatchServiceIntent(context, intent)
        }

        fun rejectGate(context: Context, factorySlug: String, reason: String) {
            val intent = Intent(context, IcmRunnerForegroundService::class.java).apply {
                action = ACTION_REJECT_GATE
                putExtra(EXTRA_FACTORY_SLUG, factorySlug)
                putExtra(EXTRA_REASON, reason)
            }
            dispatchServiceIntent(context, intent)
        }

        private fun dispatchServiceIntent(context: Context, intent: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed dispatching ICM service intent '${intent.action}': ${t.message}", t)
            }
        }
    }
}
