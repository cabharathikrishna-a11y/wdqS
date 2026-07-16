package com.example.util

import android.content.Context
import android.util.Log
import com.example.api.FirebaseClient
import com.example.api.FirebaseSyncManager
import com.example.api.FirestoreHistoryPuller
import com.example.api.OutboxDrainer
import com.example.data.AppDatabase
import com.example.data.LocalHistoryVault
import com.example.data.OutboxQueue
import com.example.ui.FocusRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date

object FocusReconciliationEngine {
    private const val TAG = "FocusReconciliationEngine"
    private val mutex = Mutex()

    suspend fun runReconciliation(context: Context, username: String) {
        if (username.isBlank()) return
        
        mutex.withLock {
            Log.i(TAG, "⚡ EVENT TRIGGERED: Commencing 3-Phase State Reconciliation for user: $username")
            
            val db = AppDatabase.getInstance(context)
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

            // ==========================================
            // PHASE 1: The Optimistic High-Water Mark (Instant UI Snap)
            // ==========================================
            try {
                Log.d(TAG, "[Phase 1] Fetching lightweight remote presence/metadata card...")
                val presenceResponse = FirebaseClient.api.getPublicPresence(username)
                if (presenceResponse.isSuccessful) {
                    val presence = presenceResponse.body()
                    if (presence != null) {
                        val remoteDailyTotalMs = presence.todaySavedFocusMs ?: 0L
                        val localDailyTotalMs = FirebaseSyncManager.getTodaySavedFocusMs(context)
                        
                        Log.d(TAG, "[Phase 1] Local Daily Total: ${localDailyTotalMs / 1000}s, Remote Daily Total: ${remoteDailyTotalMs / 1000}s")
                        
                        // The Logic: Display Total = max(Local Daily Total, Remote Daily Total)
                        if (remoteDailyTotalMs > localDailyTotalMs) {
                            val remoteSeconds = remoteDailyTotalMs / 1000L
                            FocusTimerManager.setOptimisticTodayFocusSeconds(remoteSeconds)
                            Log.i(TAG, "[Phase 1] Optimistic Snap Applied! Display total instantly snapped to $remoteSeconds seconds (HWM).")
                        } else {
                            // Local has more or equal, clear/keep HWM null
                            FocusTimerManager.setOptimisticTodayFocusSeconds(null)
                        }
                    }
                }
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error in Phase 1 (Optimistic Snap)", e)
            }

            // ==========================================
            // PHASE 2: The Background Cryptographic & Mathematical Audit
            // ==========================================
            try {
                Log.d(TAG, "[Phase 2] Starting Background Cryptographic & Mathematical Audit...")
                
                // 1. Full Startup Secure Check (Compares document names/IDs in Firestore and recalibrates)
                FirestoreHistoryPuller.checkAndAlignAllSessionsWithFirestore(context, username)
                
                // 2. Idempotency & Tombstone Scan (Pull latest Firestore history and apply)
                Log.d(TAG, "[Phase 2] Executing Idempotency & Tombstone Scan via pullHistory...")
                FirestoreHistoryPuller.pullHistory(context, username)
                
                // 2. LeetCode 56 Interval Merging
                Log.d(TAG, "[Phase 2] Running LeetCode 56 Interval Merging for date: $todayStr...")
                val todayVaultRecords = db.localHistoryVaultDao().getAllHistoryDirect()
                    .filter { it.date_string == todayStr }
                
                val sorted = todayVaultRecords.sortedBy { it.start_time_ms }
                val merged = mutableListOf<LocalHistoryVault>()
                val prunedRecordIds = mutableListOf<String>()
                
                if (sorted.isNotEmpty()) {
                    merged.add(sorted[0])
                    for (i in 1 until sorted.size) {
                        val current = sorted[i]
                        val lastMerged = merged.last()
                        
                        val overlapMs = minOf(lastMerged.end_time_ms, current.end_time_ms) - current.start_time_ms
                        
                        if (overlapMs > 5 * 60 * 1000L && overlapMs < 15 * 60 * 1000L) {
                            // Overlap detected and in range! Merge them.
                            val newStartTimeMs = minOf(lastMerged.start_time_ms, current.start_time_ms)
                            val newEndTimeMs = minOf(lastMerged.end_time_ms, current.end_time_ms)
                            val newTotalMs = newEndTimeMs - newStartTimeMs
                            
                            val updatedLastMerged = lastMerged.copy(
                                start_time_ms = newStartTimeMs,
                                end_time_ms = newEndTimeMs,
                                total_focus_ms = newTotalMs,
                                duration_formatted = TimeEngine.formatDuration(newTotalMs),
                                start_time_formatted = TimeEngine.formatTimestamp(newStartTimeMs),
                                end_time_formatted = TimeEngine.formatTimestamp(newEndTimeMs)
                            )
                            merged[merged.size - 1] = updatedLastMerged
                            
                            // Prune the overlapped record
                            prunedRecordIds.add(current.record_id)
                            Log.w(TAG, "[Phase 2] Overlap detected between ${lastMerged.record_id} and ${current.record_id}. Pruning current.")
                        } else {
                            merged.add(current)
                        }
                    }
                }

                // ==========================================
                // PHASE 3: The Self-Healing Prune & Consensus Lock
                // ==========================================
                Log.d(TAG, "[Phase 3] Initiating Self-Healing Prune & Consensus Lock...")
                
                // Drop pruned rows locally and generate deleted tombstones to Firestore
                for (recordId in prunedRecordIds) {
                    db.localHistoryVaultDao().deleteRecordById(recordId)
                    withContext(Dispatchers.Main) {
                        FocusTimerManager.deleteFocusRecordById(context, recordId)
                    }
                    
                    val deletePayload = JSONObject().apply {
                        put("recordId", recordId)
                        put("dateString", todayStr)
                        put("lastModifiedMs", System.currentTimeMillis())
                    }.toString()
                    
                    val outboxDelete = OutboxQueue(
                        mutation_id = "mut_del_prune_${recordId}_${System.currentTimeMillis()}_android",
                        created_at_ms = System.currentTimeMillis(),
                        routing_target = "FIRESTORE_DIRECT_VAULT",
                        action_type = "DELETE_SESSION",
                        payload_json = deletePayload,
                        status = "PENDING"
                    )
                    db.outboxQueueDao().insertQueueItem(outboxDelete)
                    Log.d(TAG, "[Phase 3] Pruned $recordId. Delete tombstone enqueued.")
                }

                // Upsert merged/updated records
                for (mergedRecord in merged) {
                    if (mergedRecord.is_synced_to_firestore == 0) {
                        db.localHistoryVaultDao().insertRecord(mergedRecord)
                        
                        withContext(Dispatchers.Main) {
                            val record = FocusRecord(
                                startTime = mergedRecord.start_time_formatted,
                                endTime = mergedRecord.end_time_formatted,
                                taskTitle = mergedRecord.task_title ?: "General Focus",
                                durationMinutes = (mergedRecord.total_focus_ms / 1000 / 60).toInt(),
                                dateString = mergedRecord.date_string,
                                notes = "",
                                durationSeconds = (mergedRecord.total_focus_ms / 1000).toInt(),
                                tag = mergedRecord.subject,
                                id = mergedRecord.record_id
                            )
                            FocusTimerManager.upsertFocusRecordById(context, mergedRecord.record_id, record)
                        }

                        // Enqueue upsert to Firestore
                        val archivePayload = JSONObject().apply {
                            put("recordId", mergedRecord.record_id)
                            put("dateString", mergedRecord.date_string)
                            put("subject", mergedRecord.subject)
                            put("taskTitle", mergedRecord.task_title ?: "General Focus")
                            put("startTimeMs", mergedRecord.start_time_ms)
                            put("endTimeMs", mergedRecord.end_time_ms)
                            put("totalFocusMs", mergedRecord.total_focus_ms)
                            put("totalBreakMs", mergedRecord.total_break_ms)
                            put("pauseCount", mergedRecord.pause_count)
                            put("durationFormatted", mergedRecord.duration_formatted)
                            put("startTimeFormatted", mergedRecord.start_time_formatted)
                            put("endTimeFormatted", mergedRecord.end_time_formatted)
                            put("mode", mergedRecord.mode)
                        }.toString()

                        val outboxArchive = OutboxQueue(
                            mutation_id = "mut_arch_merge_${mergedRecord.record_id}_${System.currentTimeMillis()}_android",
                            created_at_ms = System.currentTimeMillis(),
                            routing_target = "FIRESTORE_DIRECT_VAULT",
                            action_type = "ARCHIVE_SESSION",
                            payload_json = archivePayload,
                            status = "PENDING"
                        )
                        db.outboxQueueDao().insertQueueItem(outboxArchive)
                        Log.d(TAG, "[Phase 3] Upserted merged record ${mergedRecord.record_id} to DB and enqueued for cloud sync.")
                    } else {
                        Log.d(TAG, "[Phase 3] Merged record ${mergedRecord.record_id} is already synced. Skipping outbox enqueue.")
                    }
                }

                // Clear the High-Water Mark status and lock devices to authoritative total
                FocusTimerManager.setOptimisticTodayFocusSeconds(null)
                Log.i(TAG, "[Phase 3] High-Water Mark cleared. Authoritative total successfully locked.")
                
                // Trigger outbox drain immediately so changes propagate without delay
                OutboxDrainer.start(context)
                
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error during Phase 2 or Phase 3 of reconciliation", e)
                // Safeguard: always clear HWM in case of error to avoid stuck optimistic total
                FocusTimerManager.setOptimisticTodayFocusSeconds(null)
            }
        }
    }
}
