package com.ghostassist.app.icm.runtime

import com.ghostassist.app.data.AtomicJsonStore
import com.ghostassist.app.icm.logIcmError
import com.ghostassist.app.icm.logIcmInfo
import com.ghostassist.app.icm.logIcmWarn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File

/**
 * Atomic file-backed lease claimed by a single subagent execution to prevent
 * concurrent slice races and orphaned lock deadlocks.
 */
@Serializable
data class SubagentLease(
    val runId: String,
    val stageId: String,
    val sliceId: String,
    val subagentId: String,
    val acquiredAtMs: Long,
    val expiresAtMs: Long
)

/**
 * Manages a single atomic lease file with TTL expiration (default 45 seconds)
 * and startup sweeping of orphaned expired leases.
 */
class SubagentLeaseStore(
    val leaseFile: File,
    private val defaultTtlMs: Long = DEFAULT_LEASE_TTL_MS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val mutex = Mutex()
    private val store = AtomicJsonStore(leaseFile)

    suspend fun currentLease(): SubagentLease? = mutex.withLock {
        readLeaseLocked()
    }

    /**
     * Removes the persisted lease if it has expired so interrupted runs never deadlock.
     * Returns true if an expired lease was swept.
     */
    suspend fun sweepExpiredLeases(): Boolean = mutex.withLock {
        val existing = readLeaseLocked() ?: return@withLock false
        val now = clock()
        if (existing.expiresAtMs <= now) {
            logIcmWarn(
                TAG,
                "Sweeping expired lease subagent=${existing.subagentId} run=${existing.runId} " +
                    "stage=${existing.stageId} slice=${existing.sliceId}"
            )
            store.delete()
        } else {
            false
        }
    }

    suspend fun acquire(
        runId: String,
        stageId: String,
        sliceId: String,
        subagentId: String,
        ttlMs: Long = defaultTtlMs
    ): Result<SubagentLease> = mutex.withLock {
        val now = clock()
        val existing = readLeaseLocked()
        if (existing != null) {
            if (existing.expiresAtMs <= now) {
                logIcmWarn(
                    TAG,
                    "Reclaiming expired lease previously held by ${existing.subagentId} (run=${existing.runId})"
                )
            } else if (existing.subagentId != subagentId) {
                return@withLock Result.failure(
                    IllegalStateException(
                        "Subagent lease is active for '${existing.subagentId}' " +
                            "(run=${existing.runId}, stage=${existing.stageId}, slice=${existing.sliceId}) " +
                            "until ${existing.expiresAtMs}"
                    )
                )
            }
        }

        val effectiveTtl = ttlMs.coerceAtLeast(1_000L)
        val lease = SubagentLease(
            runId = runId,
            stageId = stageId,
            sliceId = sliceId,
            subagentId = subagentId,
            acquiredAtMs = now,
            expiresAtMs = now + effectiveTtl
        )
        val written = store.write(SubagentLease.serializer(), lease)
        if (!written) {
            return@withLock Result.failure(
                IllegalStateException("Failed persisting subagent lease to ${leaseFile.absolutePath}")
            )
        }
        logIcmInfo(
            TAG,
            "Acquired lease subagent=$subagentId run=$runId stage=$stageId slice=$sliceId expiresAt=${lease.expiresAtMs}"
        )
        Result.success(lease)
    }

    suspend fun release(subagentId: String): Boolean = mutex.withLock {
        val existing = readLeaseLocked() ?: return@withLock true
        if (existing.subagentId != subagentId) {
            logIcmWarn(
                TAG,
                "Ignoring release from '$subagentId'; lease is owned by '${existing.subagentId}'"
            )
            return@withLock false
        }
        val deleted = store.delete()
        if (deleted) {
            logIcmInfo(TAG, "Released lease subagent=$subagentId")
        }
        deleted
    }

    private suspend fun readLeaseLocked(): SubagentLease? {
        if (!leaseFile.exists()) return null
        return try {
            val raw = store.readTextOrNull() ?: return null
            store.json.decodeFromString(SubagentLease.serializer(), raw)
        } catch (t: Throwable) {
            logIcmError(TAG, "Corrupted lease file ${leaseFile.name}; treating as absent: ${t.message}", t)
            null
        }
    }

    companion object {
        private const val TAG = "SubagentLeaseStore"
        const val DEFAULT_LEASE_TTL_MS = 45_000L
        const val LEASE_FILE_NAME = "subagent-lease.json"
    }
}
