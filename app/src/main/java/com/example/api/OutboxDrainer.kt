package com.example.api

import android.content.Context
import android.util.Log
import com.example.data.*
import com.example.ui.FocusRecord
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONObject
import java.util.Locale

object OutboxDrainer {
    private val scope = CoroutineScope(Dispatchers.IO)
    private var drainerJob: Job? = null
    private val processMutex = Mutex()

    fun getDeviceId(context: Context): String {
        return com.example.util.DeviceIdProvider.getDeviceId(context)
    }

    fun triggerWorkManagerDrain(context: Context) {
        try {
            val constraints = androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .build()

            val outboxWorkRequest = androidx.work.OneTimeWorkRequestBuilder<com.example.api.OutboxDrainerWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(
                    androidx.work.BackoffPolicy.EXPONENTIAL,
                    androidx.work.WorkRequest.MIN_BACKOFF_MILLIS,
                    java.util.concurrent.TimeUnit.MILLISECONDS
                )
                .build()

            androidx.work.WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    "OutboxDrainerUniqueWork",
                    androidx.work.ExistingWorkPolicy.REPLACE,
                    outboxWorkRequest
                )
            Log.d("OutboxDrainer", "OutboxDrainerWorker unique work successfully enqueued.")
        } catch (e: Exception) {
            Log.e("OutboxDrainer", "Failed to enqueue OutboxDrainerWorker", e)
        }
    }

    fun start(context: Context) {
        synchronized(this) {
            if (drainerJob != null) return
            val appContext = context.applicationContext
            triggerWorkManagerDrain(appContext)
            drainerJob = scope.launch {
                // Initialize presence and traps simulation
                initializePresenceAndTraps(appContext)

                // Trigger recovery of QUARANTINED records back to PENDING (at most once every 24 hours upon initialization)
                try {
                    val prefs = appContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    val lastRecoveryTime = prefs.getLong("last_quarantine_recovery_ts", 0L)
                    val now = System.currentTimeMillis()
                    if (now - lastRecoveryTime >= 24 * 60 * 60 * 1000L) {
                        Log.d("OutboxDrainer", "Periodic 24-hour quarantine recovery triggered...")
                        val db = AppDatabase.getInstance(appContext)
                        db.outboxQueueDao().recoverQuarantinedRecords()
                        prefs.edit().putLong("last_quarantine_recovery_ts", now).apply()
                    }
                } catch (e: Exception) {
                    Log.e("OutboxDrainer", "Failed to run quarantined recovery upon initialization", e)
                }

                val db = AppDatabase.getInstance(appContext)
                var wasPending = false
                db.outboxQueueDao().getPendingQueueFlow().collect { pendingList ->
                    if (pendingList.isNotEmpty()) {
                        wasPending = true
                        processQueue(appContext, pendingList)
                    } else {
                        if (wasPending) {
                            wasPending = false
                            Log.i("OutboxDrainer", "Outbox Drain Completion detected! Triggering focus reconciliation.")
                            val prefs = appContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                            val username = prefs.getString("current_username", null)
                            if (!username.isNullOrBlank()) {
                                scope.launch {
                                    try {
                                        com.example.util.FocusReconciliationEngine.runReconciliation(appContext, username)
                                    } catch (e: Exception) {
                                        Log.e("OutboxDrainer", "FocusReconciliationEngine failed on outbox drain completion: ${e.message}", e)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Log.d("OutboxDrainer", "OutboxDrainer active sync daemon started.")
        }
    }

    suspend fun initializePresenceAndTraps(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val username = prefs.getString("current_username", null)
        val isLoggedIn = prefs.getBoolean("is_logged_in", false)
        if (username.isNullOrBlank() || !isLoggedIn) return

        val deviceId = getDeviceId(context)
        Log.d("OutboxDrainer", "Presence initialized and traps armed for device: $deviceId")
        
        try {
            val api = FirebaseClient.api
            val response = api.getUser(username)
            if (response.isSuccessful) {
                val user = response.body()
                if (user != null) {
                    val updatedUser = user.copy(
                        status = "online",
                        lastUpdatedTimestamp = System.currentTimeMillis()
                    )
                    api.putUser(username, updatedUser)
                    Log.d("OutboxDrainer", "Remote presence status marked ONLINE successfully.")
                }
            }
        } catch (e: Exception) {
            Log.e("OutboxDrainer", "Failed to mark remote presence status online", e)
        }
    }

    suspend fun executeSafeBootSequence(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val username = prefs.getString("current_username", null)
        val isLoggedIn = prefs.getBoolean("is_logged_in", false)
        if (username.isNullOrBlank() || !isLoggedIn) {
            Log.d("OutboxDrainer", "Boot sequence skipped: No user currently logged in.")
            return
        }

        // Run local storage quota prune janitor on every boot
        try {
            executeQuotaPruneProtocol(context)
        } catch (e: Exception) {
            Log.e("OutboxDrainer", "Failed to run quota prune protocol on boot", e)
        }

        Log.d("OutboxDrainer", "Executing Read-Before-Write Boot Sequence...")
        try {
            val api = FirebaseClient.api
            val response = api.getUser(username)
            if (response.isSuccessful) {
                val serverUser = response.body()
                val db = AppDatabase.getInstance(context)
                val deviceId = getDeviceId(context)
                
                if (serverUser != null && serverUser.sessionId != null && serverUser.status == "FOCUSING") {
                    // --- STEP 5.1: THE 6-HOUR CLIENT JANITOR FOR ABANDONED TIMERS ---
                    val lastEventTimestampMs = serverUser.lastModifiedTs ?: 0L
                    val elapsedMs = com.example.util.TimeEngine.getUniversalTimeMs() - lastEventTimestampMs
                    val SIX_HOURS_MS = 6 * 60 * 60 * 1000L

                    if (elapsedMs > SIX_HOURS_MS) {
                        Log.w("OutboxDrainer", "Janitor detected abandoned session running > 6 hours! Initiating rescue protocol...")
                        
                        // 1. Cap the focus duration strictly at the 6-hour maximum
                        val cappedFocusMs = SIX_HOURS_MS
                        
                        // 2. Build local archive record and save to local history vault
                        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                        val dateStr = sdf.format(java.util.Date(lastEventTimestampMs))
                        val recordId = serverUser.sessionId ?: "sess_${lastEventTimestampMs}"
                        
                        val sessionMode = serverUser.mode ?: serverUser.focusTimer?.mode ?: "POMODORO"
                        val archiveRecord = LocalHistoryVault(
                            record_id = recordId,
                            date_string = dateStr,
                            subject = serverUser.currentTag ?: "Study",
                            task_title = "${serverUser.currentTask ?: "General Focus"} [Auto-Capped by Janitor]",
                            start_time_ms = lastEventTimestampMs,
                            end_time_ms = lastEventTimestampMs + cappedFocusMs,
                            total_focus_ms = cappedFocusMs,
                            total_break_ms = 0L,
                            pause_count = 0,
                            duration_formatted = com.example.util.TimeEngine.formatDuration(cappedFocusMs),
                            start_time_formatted = com.example.util.TimeEngine.formatTimestamp(lastEventTimestampMs),
                            end_time_formatted = com.example.util.TimeEngine.formatTimestamp(lastEventTimestampMs + cappedFocusMs),
                            is_synced_to_firestore = 1,
                            mode = sessionMode
                        )
                        
                        db.localHistoryVaultDao().insertRecord(archiveRecord)
 
                        // 2.5 Archive directly to Firestore to guarantee persistent sync of rescued session
                        try {
                            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                            val dbId = prefs.getString("custom_firestore_database_id", "(default)") ?: "(default)"
                            val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
                                com.google.firebase.FirebaseApp.getInstance(), 
                                "main"
                            )
 
                            val sessionMap = hashMapOf(
                                "recordId" to recordId,
                                "username" to username,
                                "dateString" to dateStr,
                                "sourceDeviceId" to getDeviceId(context),
                                "subject" to (serverUser.currentTag ?: "Study"),
                                "taskTitle" to "${serverUser.currentTask ?: "General Focus"} [Auto-Capped by Janitor]",
                                "startTimeMs" to lastEventTimestampMs,
                                "endTimeMs" to (lastEventTimestampMs + cappedFocusMs),
                                "totalFocusMs" to cappedFocusMs,
                                "totalBreakMs" to 0L,
                                "pauseCount" to 0,
                                "durationFormatted" to com.example.util.TimeEngine.formatDuration(cappedFocusMs),
                                "startTimeFormatted" to com.example.util.TimeEngine.formatTimestamp(lastEventTimestampMs),
                                "endTimeFormatted" to com.example.util.TimeEngine.formatTimestamp(lastEventTimestampMs + cappedFocusMs),
                                "mode" to sessionMode,
                                "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                            )

                            // Add lastModifiedMs as server timestamp
                            sessionMap["lastModifiedMs"] = com.google.firebase.firestore.FieldValue.serverTimestamp()

                            firestore.collection("users").document(username)
                                .collection("daily_records").document(dateStr)
                                .collection("sessions").document(recordId)
                                .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())

                            firestore.collection("users").document(username)
                                .collection("focus_history").document(recordId)
                                .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())

                            Log.d("OutboxDrainer", "Janitor: Successfully archived capped session directly to Firestore.")

                            val dailyStatsRef = firestore.collection("users").document(username)
                                .collection("daily_records").document(dateStr)

                            val dailyStatsUpdates = hashMapOf(
                                "total_focus_ms" to com.google.firebase.firestore.FieldValue.increment(cappedFocusMs),
                                "total_break_ms" to com.google.firebase.firestore.FieldValue.increment(0L),
                                "session_count" to com.google.firebase.firestore.FieldValue.increment(1L),
                                "last_updated" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                            )
                            dailyStatsRef.set(dailyStatsUpdates, com.google.firebase.firestore.SetOptions.merge())
                        } catch (firestoreEx: Exception) {
                            Log.e("OutboxDrainer", "Janitor: Firestore archive direct write failed", firestoreEx)
                        }
                        
                        // 3. Sync to remote storage (capping session and wiping active session scratchpad in RTDB)
                        val updatedUser = serverUser.copy(
                            isFocusing = false,
                            accumulatedTimeMs = serverUser.accumulatedTimeMs + cappedFocusMs,
                            lastResumeTimeMs = null,
                            focusStatus = "idle",
                            lastUpdatedTimestamp = com.example.util.TimeEngine.getUniversalTimeMs(),
                            sessionId = null,
                            status = "IDLE",
                            lastModifiedTs = com.example.util.TimeEngine.getUniversalTimeMs(),
                            todaysFocusRecords = null
                        )
                        
                        try {
                            api.putUser(username, updatedUser)
                            Log.d("OutboxDrainer", "Janitor rescue successfully completed and saved on remote cloud.")
                            FirebaseSyncManager.triggerProfileUpdated(context, username)
                        } catch (e: java.lang.Exception) {
                            Log.e("OutboxDrainer", "Failed to upload Janitor rescued state to cloud.", e)
                        }
 
                        db.localActiveSessionDao().clearActiveSession()
                        Log.d("OutboxDrainer", "Janitor rescue complete: Session capped at exactly 06:00:00, archived, and wiped.")
                        return
                    }
 
                    Log.d("OutboxDrainer", "Active server session detected! Adopting cloud reality...")
                    val timelineJsonStr = serverUser.timelineJson ?: "[]"
                    val baseFocusTimeMs = com.example.util.TimeEngine.calculateElapsedTime(timelineJsonStr)
                    val lastEventTsMs = try {
                        val events = mutableListOf<com.example.util.TimeEngine.Event>()
                        val jsonArray = org.json.JSONArray(timelineJsonStr)
                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.getJSONObject(i)
                            val type = obj.optString("event", "")
                            val ts = obj.optLong("tsMs", 0L)
                            if (type.isNotEmpty() && ts > 0L) {
                                events.add(com.example.util.TimeEngine.Event(type, ts))
                            }
                        }
                        events.sortBy { it.timestampMs }
                        events.lastOrNull { it.type == "start" || it.type == "resume" }?.timestampMs ?: serverUser.lastModifiedTs
                    } catch (e: Exception) {
                        serverUser.lastModifiedTs
                    }

                    val sessionMode = serverUser.mode ?: serverUser.focusTimer?.mode ?: "POMODORO"
                    val activeSession = LocalActiveSession(
                        session_id = serverUser.sessionId ?: "sess_unknown",
                        status = serverUser.status,
                        mode = sessionMode,
                        tag = serverUser.currentTag ?: "Study",
                        task_title = serverUser.currentTask ?: "General Focus",
                        base_focus_time_ms = baseFocusTimeMs,
                        base_break_time_ms = 0L,
                        last_event_ts_ms = lastEventTsMs,
                        base_focus_formatted = com.example.util.TimeEngine.formatDuration(baseFocusTimeMs),
                        last_event_formatted = com.example.util.TimeEngine.formatTimestamp(lastEventTsMs),
                        timeline_json = timelineJsonStr,
                        is_current_leader = if (serverUser.currentLeaderDevice == deviceId) 1 else 0
                    )
                    db.localActiveSessionDao().clearActiveSession()
                    db.localActiveSessionDao().insertOrUpdateSession(activeSession)
                } else {
                    Log.d("OutboxDrainer", "No active server session. Confirming local SQL scratchpad is IDLE...")
                    db.localActiveSessionDao().clearActiveSession()
                }
            } else {
                Log.w("OutboxDrainer", "Boot sequence: Authoritative read failed with status code ${response.code()}")
            }
        } catch (e: Exception) {
            Log.e("OutboxDrainer", "Error executing safe boot sequence", e)
        }
    }

    /**
     * AUTOMATED STORAGE QUOTA JANITOR
     * Deletes local history vault sessions older than 180 days to stay under the storage benchmark.
     */
    suspend fun executeQuotaPruneProtocol(context: Context) {
        try {
            val db = AppDatabase.getInstance(context)
            val cutoffTimeMs = System.currentTimeMillis() - (180L * 24 * 60 * 60 * 1000L) // 180 Days TTL
            db.openHelper.writableDatabase.execSQL("DELETE FROM local_history_vault WHERE start_time_ms < $cutoffTimeMs")
            Log.d("OutboxDrainer", "Quota Janitor successfully pruned old historical sessions older than 180 days.")
        } catch (e: Exception) {
            Log.e("OutboxDrainer", "Quota Janitor failed to prune older sessions: ", e)
        }
    }

    suspend fun processQueue(context: Context, items: List<OutboxQueue>) {
        processMutex.withLock {
            val db = AppDatabase.getInstance(context)
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            val username = prefs.getString("current_username", null)
            val isLoggedIn = prefs.getBoolean("is_logged_in", false)
            
            if (username.isNullOrBlank() || !isLoggedIn) {
                Log.d("OutboxDrainer", "Drainer paused: No user currently logged in.")
                return
            }

            var currentDelayMs = 2000L
            val maxDelayMs = 60000L // Cap at 1 minute

            val timerDao = db.outboxQueueDao()
            var anySuccess = false
            for (item in items) {
                if (item.status != "PENDING") continue
                
                if (!kotlin.coroutines.coroutineContext.isActive) {
                    break
                }

                if (!com.example.util.NetworkChecker.isOnline(context)) {
                    Log.d("OutboxDrainer", "[Outbox] Device offline. Suspending drainer until network returns.")
                    break // STOP the loop completely to save battery!
                }

                timerDao.updateStatus(item.queue_id, "PROCESSING")
                
                var success = false
                try {
                    success = uploadItem(context, username, item)
                } catch (e: Exception) {
                    Log.e("OutboxDrainer", "Error uploading queue item ${item.queue_id}", e)
                }
                
                if (success) {
                    timerDao.deleteQueueItemById(item.queue_id)
                    Log.d("OutboxDrainer", "Successfully processed and deleted queue item ${item.queue_id}")
                    currentDelayMs = 2000L // Reset delay on success
                    anySuccess = true
                } else {
                    timerDao.incrementRetryCount(item.queue_id)
                    val newRetryCount = item.retry_count + 1
                    if (newRetryCount > 5) {
                        timerDao.updateStatus(item.queue_id, "QUARANTINED")
                        Log.e("OutboxDrainer", "Queue item ${item.queue_id} failed more than 5 times. Quarantined as QUARANTINED.")
                    } else {
                        timerDao.updateStatus(item.queue_id, "PENDING")
                        Log.d("OutboxDrainer", "Queue item ${item.queue_id} failed. Status reset to PENDING.")
                    }
                    
                    Log.d("OutboxDrainer", "[Outbox] Upload failed. Backing off for ${currentDelayMs}ms")
                    delay(currentDelayMs)
                    currentDelayMs = minOf(currentDelayMs * 2, maxDelayMs) // Double the wait time
                }
            }
            if (anySuccess) {
                Log.d("OutboxDrainer", "Drained outbox successfully. Pinging profile update.")
                FirebaseSyncManager.triggerProfileUpdated(context, username)
            }
        }
    }

    private suspend fun uploadItem(context: Context, username: String, item: OutboxQueue): Boolean {
        if (item.routing_target == "FIRESTORE_DIRECT_VAULT") {
            val payload = JSONObject(item.payload_json)
            val recordId = payload.optString("recordId")
            
            try {
                val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                val dbId = prefs.getString("custom_firestore_database_id", "(default)") ?: "(default)"
                val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
                    com.google.firebase.FirebaseApp.getInstance(), 
                    "main"
                )

                if (item.action_type == "DELETE_SESSION") {
                    val dateString = payload.optString("dateString")
                    val deletionMap = hashMapOf<String, Any>(
                        "recordId" to recordId,
                        "isDeleted" to true,
                        "sourceDeviceId" to getDeviceId(context),
                        "lastModifiedMs" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                        "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )

                    firestore.collection("users").document(username)
                        .collection("daily_records").document(dateString)
                        .collection("sessions").document(recordId)
                        .set(deletionMap, com.google.firebase.firestore.SetOptions.merge())
                        .awaitTask()

                    firestore.collection("users").document(username)
                        .collection("focus_history").document(recordId)
                        .set(deletionMap, com.google.firebase.firestore.SetOptions.merge())
                        .awaitTask()

                    Log.d("OutboxDrainer", "Successfully saved DELETE_SESSION tombstone for $recordId to Firestore.")
                    return true
                }

                if (item.action_type == "UPDATE_SESSION") {
                    val dateString = payload.optString("dateString")
                    val subject = payload.optString("subject")
                    val taskTitle = payload.optString("taskTitle")
                    val startTimeFormatted = payload.optString("startTimeFormatted")
                    val endTimeFormatted = payload.optString("endTimeFormatted")
                    val durationMinutes = payload.optInt("durationMinutes")
                    val durationSeconds = payload.optLong("durationSeconds")
                    val notes = payload.optString("notes")
                    val lastModifiedMs = payload.optLong("lastModifiedMs", System.currentTimeMillis())

                    val sessionMap = hashMapOf(
                        "recordId" to recordId,
                        "username" to username,
                        "dateString" to dateString,
                        "sourceDeviceId" to getDeviceId(context),
                        "subject" to subject,
                        "taskTitle" to taskTitle,
                        "startTimeMs" to (durationSeconds * 1000L),
                        "endTimeMs" to (durationSeconds * 1000L),
                        "totalFocusMs" to (durationSeconds * 1000L),
                        "totalBreakMs" to 0L,
                        "pauseCount" to 0,
                        "durationFormatted" to com.example.util.TimeEngine.formatDuration(durationSeconds * 1000L),
                        "startTimeFormatted" to startTimeFormatted,
                        "endTimeFormatted" to endTimeFormatted,
                        "mode" to payload.optString("mode", "POMODORO"),
                        "notes" to notes,
                        "lastModifiedMs" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                        "isDeleted" to false,
                        "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )

                    firestore.collection("users").document(username)
                        .collection("daily_records").document(dateString)
                        .collection("sessions").document(recordId)
                        .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())
                        .awaitTask()

                    firestore.collection("users").document(username)
                        .collection("focus_history").document(recordId)
                        .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())
                        .awaitTask()

                    Log.d("OutboxDrainer", "Successfully saved UPDATE_SESSION $recordId to Firestore.")
                    return true
                }

                val dateString = payload.optString("dateString")
                val subject = payload.optString("subject")
                val taskTitle = payload.optString("taskTitle")
                
                var totalFocusMs = payload.optLong("totalFocusMs", 0L)
                var startTimeFormatted = payload.optString("startTimeFormatted", "")
                var endTimeFormatted = payload.optString("endTimeFormatted", "")
                var durationFormatted = payload.optString("durationFormatted", "")
                var startTimeMs = payload.optLong("startTimeMs", 0L)
                var endTimeMs = payload.optLong("endTimeMs", 0L)
                var totalBreakMs = payload.optLong("totalBreakMs", 0L)
                var pauseCount = payload.optInt("pauseCount", 0)

                if (payload.has("metrics")) {
                    val metrics = payload.optJSONObject("metrics")
                    if (metrics != null) {
                        if (totalFocusMs == 0L) totalFocusMs = metrics.optLong("totalFocusMs", 0L)
                        if (startTimeFormatted.isEmpty()) startTimeFormatted = metrics.optString("startTimeFormatted", "")
                        if (endTimeFormatted.isEmpty()) endTimeFormatted = metrics.optString("endTimeFormatted", "")
                        if (durationFormatted.isEmpty()) durationFormatted = metrics.optString("durationFormatted", "")
                        if (startTimeMs == 0L) startTimeMs = metrics.optLong("startTimeMs", 0L)
                        if (endTimeMs == 0L) endTimeMs = metrics.optLong("endTimeMs", 0L)
                        if (totalBreakMs == 0L) totalBreakMs = metrics.optLong("totalBreakMs", 0L)
                        if (pauseCount == 0) pauseCount = metrics.optInt("pauseCount", 0)
                    }
                }

                val sessionMap = hashMapOf(
                    "recordId" to recordId,
                    "username" to username,
                    "dateString" to dateString,
                    "sourceDeviceId" to getDeviceId(context),
                    "subject" to (subject ?: "Study"),
                    "taskTitle" to (taskTitle ?: "General Focus"),
                    "startTimeMs" to startTimeMs,
                    "endTimeMs" to endTimeMs,
                    "totalFocusMs" to totalFocusMs,
                    "totalBreakMs" to totalBreakMs,
                    "pauseCount" to pauseCount,
                    "durationFormatted" to durationFormatted,
                    "startTimeFormatted" to startTimeFormatted,
                    "endTimeFormatted" to endTimeFormatted,
                    "mode" to payload.optString("mode", "POMODORO"),
                    "lastModifiedMs" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    "isDeleted" to false,
                    "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )

                // Write directly to Cloud Firestore users/$uid/daily_records/$date/sessions/$id
                firestore.collection("users").document(username)
                    .collection("daily_records").document(dateString)
                    .collection("sessions").document(recordId)
                    .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())
                    .awaitTask()
                Log.d("OutboxDrainer", "Saved session to users/$username/daily_records/$dateString/sessions/$recordId successfully in Firestore database: $dbId")

                // Also save to focus_history for simple and efficient historical pulling
                firestore.collection("users").document(username)
                    .collection("focus_history").document(recordId)
                    .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())
                    .awaitTask()

                // Execute atomic FieldValue.increment() on daily stats: users/$uid/daily_records/$date
                val dailyStatsRef = firestore.collection("users").document(username)
                    .collection("daily_records").document(dateString)

                val dailyStatsUpdates = hashMapOf(
                    "total_focus_ms" to com.google.firebase.firestore.FieldValue.increment(totalFocusMs),
                    "total_break_ms" to com.google.firebase.firestore.FieldValue.increment(totalBreakMs),
                    "session_count" to com.google.firebase.firestore.FieldValue.increment(1L),
                    "last_updated" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )

                dailyStatsRef.set(dailyStatsUpdates, com.google.firebase.firestore.SetOptions.merge()).awaitTask()
                Log.d("OutboxDrainer", "Atomic FieldValue.increment() on daily stats document completed successfully.")

                // Update Local History Vault's sync status
                try {
                    val db = AppDatabase.getInstance(context)
                    val vaultRecord = db.localHistoryVaultDao().getRecordById(recordId)
                    if (vaultRecord != null) {
                        db.localHistoryVaultDao().insertRecord(vaultRecord.copy(is_synced_to_firestore = 1))
                        Log.d("OutboxDrainer", "Local SQL history vault sync flag set to 1 (synced) for record: $recordId.")
                    }
                } catch (dbEx: Exception) {
                    Log.e("OutboxDrainer", "Failed to update sync status in local history vault", dbEx)
                }

                return true
            } catch (firestoreEx: Exception) {
                Log.e("OutboxDrainer", "Firestore DIRECT VAULT sync exception for session $recordId", firestoreEx)
                return false
            }
        }

        val api = FirebaseClient.api
        val payload = JSONObject(item.payload_json)
        val db = AppDatabase.getInstance(context)
        val myDeviceId = getDeviceId(context)

        when (item.action_type) {
            "START", "PAUSE", "RESUME" -> {
                val response = api.getUser(username)
                if (!response.isSuccessful) return false
                val baseUser = response.body() ?: UserRemote(password = "")
                
                val status = payload.optString("status", "IDLE")
                val isFocusing = (status == "FOCUSING")
                
                val localEventTimestampMs = payload.optLong("lastEventTimestampMs", System.currentTimeMillis())
                val cloudEventTimestampMs = baseUser.lastModifiedTs ?: 0L

                // --- THE LAMPORT TIMESTAMP GUARD ---
                // If our queued action is older than or equal to the cloud's last event, ABORT!
                if (localEventTimestampMs <= cloudEventTimestampMs) {
                    Log.w("OutboxDrainer", "Lamport Guard rejected write: Cloud timestamp is newer ($cloudEventTimestampMs vs $localEventTimestampMs). Triggering Self-Healing Rollback...")
                    
                    // --- SELF-HEALING ROLLBACK ---
                    // Fetch winning cloud state and overwrite local SQL memory instantly
                    if (baseUser.sessionId != null) {
                        val timelineJsonStr = baseUser.timelineJson ?: "[]"
                        val baseFocusTimeMs = com.example.util.TimeEngine.calculateElapsedTime(timelineJsonStr)
                        val lastEventTsMs = try {
                            val events = mutableListOf<com.example.util.TimeEngine.Event>()
                            val jsonArray = org.json.JSONArray(timelineJsonStr)
                            for (i in 0 until jsonArray.length()) {
                                val obj = jsonArray.getJSONObject(i)
                                val type = obj.optString("event", "")
                                val ts = obj.optLong("tsMs", 0L)
                                if (type.isNotEmpty() && ts > 0L) {
                                    events.add(com.example.util.TimeEngine.Event(type, ts))
                                }
                            }
                            events.sortBy { it.timestampMs }
                            events.lastOrNull { it.type == "start" || it.type == "resume" }?.timestampMs ?: baseUser.lastModifiedTs ?: 0L
                        } catch (e: Exception) {
                            baseUser.lastModifiedTs ?: 0L
                        }

                        val sessionMode = baseUser.mode ?: baseUser.focusTimer?.mode ?: "POMODORO"
                        val activeSession = LocalActiveSession(
                            session_id = baseUser.sessionId ?: "sess_unknown",
                            status = baseUser.status ?: "IDLE",
                            mode = sessionMode,
                            tag = baseUser.currentTag ?: "Study",
                            task_title = baseUser.currentTask ?: "General Focus",
                            base_focus_time_ms = baseFocusTimeMs,
                            base_break_time_ms = 0L,
                            last_event_ts_ms = lastEventTsMs,
                            base_focus_formatted = com.example.util.TimeEngine.formatDuration(baseFocusTimeMs),
                            last_event_formatted = com.example.util.TimeEngine.formatTimestamp(lastEventTsMs),
                            timeline_json = timelineJsonStr,
                            is_current_leader = if (baseUser.currentLeaderDevice == myDeviceId) 1 else 0
                        )
                        db.localActiveSessionDao().clearActiveSession()
                        db.localActiveSessionDao().insertOrUpdateSession(activeSession)
                    } else {
                        db.localActiveSessionDao().clearActiveSession()
                    }
                    Log.d("OutboxDrainer", "Self-heal complete: Local SQL database snapped to winning cloud state.")
                    return true // return true to discard obsolete mutation
                }

                // Otherwise, our timestamp is newer! Claim leadership and update cloud state
                val syncSettingsObj = payload.optJSONObject("syncSettings")
                val syncSettingsData = if (syncSettingsObj != null) {
                    SyncSettingsData(
                        syncEnabled = syncSettingsObj.optBoolean("syncEnabled", true),
                        autoStartBreak = syncSettingsObj.optBoolean("autoStartBreak", true),
                        autoStartPomo = syncSettingsObj.optBoolean("autoStartPomo", true),
                        focusDurationMins = syncSettingsObj.optInt("focusDurationMins", 25),
                        breakDurationMins = syncSettingsObj.optInt("breakDurationMins", 5),
                        longBreakDurationMins = syncSettingsObj.optInt("longBreakDurationMins", 15)
                    )
                } else null

                val updatedUser = if (status == "RELAXING") {
                    baseUser.copy(
                        isFocusing = false,
                        accumulatedTimeMs = 0L,
                        lastResumeTimeMs = null,
                        currentTaskTitle = null,
                        focusStatus = "relaxing",
                        currentTag = null,
                        lastUpdatedTimestamp = System.currentTimeMillis(),
                        
                        currentLeaderDevice = myDeviceId,
                        lastModifiedTs = localEventTimestampMs,
                        status = "RELAXING",
                        mode = null,
                        currentTask = null,
                        sessionId = null,
                        timelineJson = null,
                        syncSettings = null,
                        focusTimer = com.example.api.FocusTimerRemoteData(
                            status = "RELAXING",
                            mode = null,
                            currentTask = null,
                            currentTag = null,
                            sessionId = null,
                            timelineJson = null,
                            syncSettings = null,
                            commandDevice = myDeviceId
                        ),
                        commandDevice = myDeviceId
                    )
                } else {
                    val compiledTimelineJson = getTimelineJsonArrayString(payload)
                    val focusTimerData = com.example.api.FocusTimerRemoteData(
                        status = status,
                        mode = payload.optString("mode", "POMODORO"),
                        currentTask = payload.optString("taskTitle", "General Focus"),
                        currentTag = payload.optString("tag", "Study"),
                        sessionId = payload.optString("sessionId"),
                        timelineJson = compiledTimelineJson,
                        syncSettings = syncSettingsObj?.let {
                            com.example.api.SyncSettingsDataNested(
                                pomoDurationMinutes = it.optInt("focusDurationMins"),
                                breakDurationMinutes = it.optInt("breakDurationMins")
                            )
                        },
                        commandDevice = myDeviceId
                    )
                    baseUser.copy(
                        isFocusing = isFocusing,
                        accumulatedTimeMs = payload.optLong("baseFocusTimeMs", 0L),
                        lastResumeTimeMs = if (isFocusing) localEventTimestampMs else null,
                        currentTaskTitle = payload.optString("taskTitle", "General Focus"),
                        focusStatus = status.lowercase(Locale.US),
                        currentTag = payload.optString("tag", "Study"),
                        lastUpdatedTimestamp = System.currentTimeMillis(),
                        
                        currentLeaderDevice = myDeviceId,
                        lastModifiedTs = localEventTimestampMs,
                        status = status,
                        mode = payload.optString("mode", "POMODORO"),
                        currentTask = payload.optString("taskTitle", "General Focus"),
                        sessionId = payload.optString("sessionId"),
                        timelineJson = compiledTimelineJson,
                        syncSettings = syncSettingsData,
                        focusTimer = focusTimerData,
                        commandDevice = myDeviceId
                    )
                }
                
                try {
                    api.putUser(username, updatedUser)
                    Log.d("OutboxDrainer", "Lamport consensus won! This device ($myDeviceId) is now the active leader.")
                    FirebaseSyncManager.publishPublicPresenceCard(
                        context,
                        status = status,
                        subject = payload.optString("tag", "Study"),
                        todaySavedMs = FirebaseSyncManager.getTodaySavedFocusMs(context),
                        startTsMs = if (isFocusing) localEventTimestampMs else 0L
                    )
                    return true
                } catch (e: Exception) {
                    Log.e("OutboxDrainer", "Failed to upload RTDB hot node sync for user: $username", e)
                    return false
                }
            }
            "ARCHIVE_SESSION" -> {
                val response = api.getUser(username)
                if (!response.isSuccessful) return false
                val baseUser = response.body() ?: UserRemote(password = "")
                
                val recordId = payload.optString("recordId")
                val dateString = payload.optString("dateString")
                val subject = payload.optString("subject")
                val taskTitle = payload.optString("taskTitle")
                
                var totalFocusMs = payload.optLong("totalFocusMs", 0L)
                var startTimeFormatted = payload.optString("startTimeFormatted", "")
                var endTimeFormatted = payload.optString("endTimeFormatted", "")
                var durationFormatted = payload.optString("durationFormatted", "")
                var startTimeMs = payload.optLong("startTimeMs", 0L)
                var endTimeMs = payload.optLong("endTimeMs", 0L)
                var totalBreakMs = payload.optLong("totalBreakMs", 0L)
                var pauseCount = payload.optInt("pauseCount", 0)

                if (payload.has("metrics")) {
                    val metrics = payload.optJSONObject("metrics")
                    if (metrics != null) {
                        if (totalFocusMs == 0L) totalFocusMs = metrics.optLong("totalFocusMs", 0L)
                        if (startTimeFormatted.isEmpty()) startTimeFormatted = metrics.optString("startTimeFormatted", "")
                        if (endTimeFormatted.isEmpty()) endTimeFormatted = metrics.optString("endTimeFormatted", "")
                        if (durationFormatted.isEmpty()) durationFormatted = metrics.optString("durationFormatted", "")
                        if (startTimeMs == 0L) startTimeMs = metrics.optLong("startTimeMs", 0L)
                        if (endTimeMs == 0L) endTimeMs = metrics.optLong("endTimeMs", 0L)
                        if (totalBreakMs == 0L) totalBreakMs = metrics.optLong("totalBreakMs", 0L)
                        if (pauseCount == 0) pauseCount = metrics.optInt("pauseCount", 0)
                    }
                }
                
                val newRecord = FocusRecord(
                    startTime = startTimeFormatted,
                    endTime = endTimeFormatted,
                    taskTitle = taskTitle ?: "Focus Session",
                    durationMinutes = (totalFocusMs / 1000 / 60).toInt(),
                    dateString = dateString,
                    notes = "",
                    durationSeconds = (totalFocusMs / 1000).toInt(),
                    tag = subject ?: "Study",
                    id = recordId
                )
                
                val recordsList = (baseUser.todaysFocusRecords ?: emptyList()).toMutableList()
                if (recordsList.none { it.id == recordId }) {
                    recordsList.add(newRecord)
                }
                
                // --- STEP 4.1: THE LEETCODE 56 INTERVAL MERGER FOR CLOUD SYNC ---
                val mergeRes = com.example.util.IntervalMerger.mergeOverlappingFocusRecords(recordsList)
                
                val modeVal = if (payload.has("mode")) {
                    payload.optString("mode")
                } else if (payload.has("metrics") && payload.optJSONObject("metrics")?.has("mode") == true) {
                    payload.optJSONObject("metrics")?.optString("mode") ?: "POMODORO"
                } else {
                    "POMODORO"
                }

                val sessionMap = hashMapOf(
                    "recordId" to recordId,
                    "username" to username,
                    "dateString" to dateString,
                    "sourceDeviceId" to getDeviceId(context),
                    "subject" to (subject ?: "Study"),
                    "taskTitle" to (taskTitle ?: "General Focus"),
                    "startTimeMs" to startTimeMs,
                    "endTimeMs" to endTimeMs,
                    "totalFocusMs" to totalFocusMs,
                    "totalBreakMs" to totalBreakMs,
                    "pauseCount" to pauseCount,
                    "durationFormatted" to durationFormatted,
                    "startTimeFormatted" to startTimeFormatted,
                    "endTimeFormatted" to endTimeFormatted,
                    "mode" to modeVal,
                    "lastModifiedMs" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )

                // 1. FIRST WRITE NEW JSON WITH SESSION ID TO CLOUD FIRESTORE AND CONFIRM IT!
                try {
                    val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
                        com.google.firebase.FirebaseApp.getInstance(), 
                        "main"
                    )
                    
                    // A. Save focus history record in Firestore
                    firestore.collection("users").document(username)
                        .collection("focus_history").document(recordId)
                        .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())
                        .awaitTask()
                        
                    Log.d("OutboxDrainer", "Confirmed Focus Record write under users/$username/focus_history/$recordId")

                    // B. Also save daily record
                    firestore.collection("users").document(username)
                        .collection("daily_records").document(dateString)
                        .collection("sessions").document(recordId)
                        .set(sessionMap, com.google.firebase.firestore.SetOptions.merge())
                        .awaitTask()

                    // C. Increment daily statistics
                    val dailyStatsRef = firestore.collection("users").document(username)
                        .collection("daily_records").document(dateString)

                    val dailyStatsUpdates = hashMapOf(
                        "total_focus_ms" to com.google.firebase.firestore.FieldValue.increment(totalFocusMs),
                        "total_break_ms" to com.google.firebase.firestore.FieldValue.increment(totalBreakMs),
                        "session_count" to com.google.firebase.firestore.FieldValue.increment(1L),
                        "last_updated" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )
                    dailyStatsRef.set(dailyStatsUpdates, com.google.firebase.firestore.SetOptions.merge()).awaitTask()
                    
                } catch (firestoreEx: Exception) {
                    Log.e("OutboxDrainer", "Firestore write was NOT confirmed for session $recordId, aborting RTDB wipe!", firestoreEx)
                    return false // Return false to retry this action later
                }

                // 2. NOW SET THE FOCUSTIMER TO IDLE STATUS WITH INDEMPOTENT MUTATION ID
                try {
                    val lastMutationId = payload.optString("lastMutationId", null)
                    
                    val updatedUser = baseUser.copy(
                        todaysFocusRecords = mergeRes.merged,
                        accumulatedTimeMs = baseUser.accumulatedTimeMs + totalFocusMs,
                        lastUpdatedTimestamp = System.currentTimeMillis(),
                        sessionId = null,
                        status = "IDLE",
                        lastModifiedTs = System.currentTimeMillis(),
                        lastMutationId = lastMutationId,
                        focusTimer = FocusTimerRemoteData(
                            status = "IDLE",
                            lastMutationId = lastMutationId,
                            commandDevice = myDeviceId
                        ),
                        commandDevice = myDeviceId
                    )
                    api.putUser(username, updatedUser)
                    Log.d("OutboxDrainer", "Successfully updated user profile stats with IDLE focusTimer state in RTDB!")
 
                    FirebaseSyncManager.publishPublicPresenceCard(
                        context,
                        status = "IDLE",
                        subject = "General Study",
                        todaySavedMs = FirebaseSyncManager.getTodaySavedFocusMs(context),
                        startTsMs = 0L
                    )
 
                    // Update Local History Vault's sync status
                    try {
                        val vaultRecord = db.localHistoryVaultDao().getRecordById(recordId)
                        if (vaultRecord != null) {
                            db.localHistoryVaultDao().insertRecord(vaultRecord.copy(is_synced_to_firestore = 1))
                            Log.d("OutboxDrainer", "Local SQL history vault sync flag set to 1 (synced).")
                        }
                    } catch (dbEx: java.lang.Exception) {
                        Log.e("OutboxDrainer", "Failed to update sync status in local history vault", dbEx)
                    }
                    
                    return true
                } catch (e: Exception) {
                    Log.e("OutboxDrainer", "Failed to set RTDB focusTimer to IDLE: $username", e)
                    return false
                }
            }
            "WIPE" -> {
                try {
                    val lastMutationId = payload.optString("lastMutationId", null)
                    
                    val response = api.getUser(username)
                    if (response.isSuccessful) {
                        val baseUser = response.body() ?: UserRemote(password = "")
                        val updatedUser = baseUser.copy(
                            isFocusing = false,
                            accumulatedTimeMs = 0L,
                            lastResumeTimeMs = null,
                            focusStatus = "idle",
                            lastUpdatedTimestamp = System.currentTimeMillis(),
                            sessionId = null,
                            status = "IDLE",
                            lastModifiedTs = System.currentTimeMillis(),
                            lastMutationId = lastMutationId,
                            focusTimer = FocusTimerRemoteData(
                                status = "IDLE",
                                lastMutationId = lastMutationId,
                                commandDevice = myDeviceId
                            ),
                            commandDevice = myDeviceId
                        )
                        api.putUser(username, updatedUser)
                    } else {
                        Log.e("OutboxDrainer", "Failed to get user for WIPE action: server error ${response.code()}")
                        return false
                    }
                    FirebaseSyncManager.publishPublicPresenceCard(
                        context,
                        status = "OFFLINE",
                        subject = "General Study",
                        todaySavedMs = FirebaseSyncManager.getTodaySavedFocusMs(context),
                        startTsMs = 0L
                    )
                    return true
                } catch (e: Exception) {
                    Log.e("OutboxDrainer", "Failed to wipe active session for user: $username", e)
                    return false
                }
            }
            else -> return true // Unknown event, discard to unblock queue
        }
    }

    private fun sortJsonArrayByTsMs(array: org.json.JSONArray): org.json.JSONArray {
        val events = mutableListOf<JSONObject>()
        for (i in 0 until array.length()) {
            val event = array.optJSONObject(i)
            if (event != null) {
                events.add(event)
            }
        }
        events.sortBy { it.optLong("tsMs", 0L) }
        val sortedArray = org.json.JSONArray()
        for (event in events) {
            sortedArray.put(event)
        }
        return sortedArray
    }

    private fun getTimelineJsonArrayString(payload: JSONObject): String {
        val timelineObj = payload.optJSONObject("timeline")
        if (timelineObj != null) {
            val array = org.json.JSONArray()
            val keys = timelineObj.keys()
            val events = mutableListOf<JSONObject>()
            while (keys.hasNext()) {
                val key = keys.next()
                val event = timelineObj.optJSONObject(key)
                if (event != null) {
                    events.add(event)
                }
            }
            events.sortBy { it.optLong("tsMs", 0L) }
            for (event in events) {
                array.put(event)
            }
            return array.toString()
        }
        val timelineArr = payload.optJSONArray("timeline")
        if (timelineArr != null) {
            return sortJsonArrayByTsMs(timelineArr).toString()
        }
        val timelineStr = payload.optString("timeline", "[]")
        if (timelineStr.trim().startsWith("[")) {
            return try {
                val array = org.json.JSONArray(timelineStr)
                sortJsonArrayByTsMs(array).toString()
            } catch (e: Exception) {
                timelineStr
            }
        }
        try {
            val obj = JSONObject(timelineStr)
            val array = org.json.JSONArray()
            val keys = obj.keys()
            val events = mutableListOf<JSONObject>()
            while (keys.hasNext()) {
                val key = keys.next()
                val event = obj.optJSONObject(key)
                if (event != null) {
                    events.add(event)
                }
            }
            events.sortBy { it.optLong("tsMs", 0L) }
            for (event in events) {
                array.put(event)
            }
            return array.toString()
        } catch (e: Exception) {
            // No-op
        }
        return "[]"
    }

    private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnCompleteListener { task ->
            if (task.isSuccessful) {
                cont.resume(task.result)
            } else {
                cont.resumeWithException(task.exception ?: Exception("Task failed"))
            }
        }
    }
}
