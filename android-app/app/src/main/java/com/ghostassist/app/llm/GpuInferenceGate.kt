package com.ghostassist.app.llm

import com.ghostassist.app.domain.InferencePriority
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hardware safety gate guaranteeing strictly serialized forward-passes across
 * on-device and cloud inference callers, preventing Vulkan/OpenCL driver crashes
 * and VRAM collisions.
 */
object GpuInferenceGate {

    private const val TAG = "GpuInferenceGate"
    private val inferenceMutex = Mutex()

    private val activeCount = AtomicInteger(0)
    private val queuedCount = AtomicInteger(0)

    val isBusy: Boolean
        get() = activeCount.get() > 0

    val waitingWorkersCount: Int
        get() = queuedCount.get()

    /**
     * Executes [block] with exclusive access to the inference gate.
     */
    suspend fun <T> withLock(
        callerTag: String = "Worker",
        priority: InferencePriority = InferencePriority.INTERACTIVE,
        block: suspend () -> T
    ): T {
        queuedCount.incrementAndGet()
        var dequeued = false
        val waitStartTime = System.currentTimeMillis()
        AppLogger.d(
            TAG,
            "[$callerTag] Waiting for inference gate (priority=${priority.name}, queued=${queuedCount.get()})"
        )

        return try {
            inferenceMutex.withLock {
                dequeued = true
                queuedCount.decrementAndGet()
                val waitDuration = System.currentTimeMillis() - waitStartTime
                activeCount.incrementAndGet()
                AppLogger.d(
                    TAG,
                    "[$callerTag] Inference lock acquired after ${waitDuration}ms (priority=${priority.name})"
                )

                val executionStartTime = System.currentTimeMillis()
                try {
                    block()
                } finally {
                    val executionDuration = System.currentTimeMillis() - executionStartTime
                    activeCount.decrementAndGet()
                    AppLogger.d(
                        TAG,
                        "[$callerTag] Released inference lock after ${executionDuration}ms"
                    )
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "[$callerTag] Error during guarded inference: ${t.message}", t)
            throw t
        } finally {
            if (!dequeued) {
                queuedCount.decrementAndGet()
            }
        }
    }
}
