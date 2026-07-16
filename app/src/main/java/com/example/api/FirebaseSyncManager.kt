package com.example.api

import android.content.Context
import com.example.ui.FocusRecord
import com.example.util.FocusTimerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

object FirebaseSyncManager {
    
    private val _friendsLiveStatus = MutableStateFlow<Map<String, UserRemote>>(emptyMap())
    val friendsLiveStatus = _friendsLiveStatus.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var listenJob: Job? = null
    private var heartbeatJob: Job? = null

    fun getTodaySavedFocusMs(context: Context): Long {
        return try {
            val records = FocusTimerManager.loadFocusRecords(context)
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val seconds = records.sumOf {
                FocusTimerManager.getOverlapSecondsForDate(it, todayStr)
            }
            seconds * 1000L
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Failed to compute today's saved focus ms", e)
            0L
        }
    }

    fun publishPublicPresenceCard(context: Context, status: String, subject: String, todaySavedMs: Long, startTsMs: Long) {
        // Disabled: No public presence updates needed
    }

    fun listenToFriends(context: Context, friendUsernames: List<String>) {
        listenJob?.cancel()
        listenJob = scope.launch {
            while (isActive) {
                try {
                    val response = FirebaseClient.api.getPublicPresenceList()
                    if (response.isSuccessful) {
                        val rawPresences = response.body() ?: emptyMap()
                        val mappedFriends = mutableMapOf<String, UserRemote>()
                        
                        friendUsernames.forEach { friend ->
                            val presence = rawPresences[friend] ?: PublicPresence(
                                status = "OFFLINE",
                                subject = "General Study",
                                todaySavedFocusMs = 0L,
                                lastStartTimestampMs = 0L,
                                online = false
                            )
                            
                            val isFocusing = (presence.status == "FOCUSING")
                            val userRemote = UserRemote(
                                password = "stub",
                                name = friend.replaceFirstChar { it.uppercase() },
                                nickname = friend.replaceFirstChar { it.uppercase() },
                                emoji = "👨‍💻",
                                isFocusing = isFocusing,
                                accumulatedTimeMs = presence.todaySavedFocusMs ?: 0L,
                                lastResumeTimeMs = if (isFocusing) (presence.lastStartTimestampMs ?: 0L) else null,
                                currentTaskTitle = presence.subject ?: "General Study",
                                todaysFocusRecords = emptyList(), // Avoid double counting
                                lastUpdatedTimestamp = System.currentTimeMillis(),
                                focusStatus = presence.status ?: "idle",
                                currentTag = presence.subject ?: "Study",
                                isGoogleUser = true,
                                status = presence.status ?: "idle"
                            )
                            mappedFriends[friend] = userRemote
                        }
                        _friendsLiveStatus.value = mappedFriends
                    }
                } catch (e: Exception) {
                    android.util.Log.e("FirebaseSyncManager", "Failed to fetch public presence map", e)
                }
                delay(5000) // Poll every 5 seconds
            }
        }
    }

    fun pushMyStatus(context: Context, myUsername: String, isFocusing: Boolean, currentTask: String) {
        val status = if (isFocusing) "FOCUSING" else "IDLE"
        val todaySavedMs = getTodaySavedFocusMs(context)
        val nowMs = com.example.util.TimeEngine.getUniversalTimeMs()
        publishPublicPresenceCard(context, status, currentTask, todaySavedMs, nowMs)
    }

    fun startPublicHeartbeatLoop(context: Context) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(60000) // fires every 60 seconds
                
                // GUARD 1: Is the timer actively running? If paused/idle, do NOT send a pulse!
                if (com.example.util.FocusTimerManager.currentStatus != "FOCUSING") {
                    android.util.Log.d("FirebaseSyncManager", "Heartbeat skipped: Timer is not actively focusing.")
                    continue
                }
                
                // GUARD 2: Is Wi-Fi/4G connected? If offline, do NOT wake the cellular radio!
                if (!com.example.util.NetworkChecker.isOnline(context)) {
                    android.util.Log.d("FirebaseSyncManager", "Heartbeat skipped: Device is offline.")
                    continue
                }

                try {
                    val db = com.example.data.AppDatabase.getInstance(context)
                    val activeSessionDao = db.localActiveSessionDao()
                    val activeSession = activeSessionDao.getActiveSession()
                    
                    if (activeSession != null && activeSession.status == "FOCUSING") {
                        val nowMs = com.example.util.TimeEngine.getUniversalTimeMs()
                        val elapsedDelta = nowMs - activeSession.last_event_ts_ms
                        
                        if (elapsedDelta >= 60000L) {
                            android.util.Log.d("FirebaseSyncManager", "Heartbeat pulse: Absorbing 60s unsaved delta into public base time...")
                            
                            val newSavedTotal = activeSession.base_focus_time_ms + elapsedDelta
                            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                            val username = prefs.getString("current_username", null)
                            val isLoggedIn = prefs.getBoolean("is_logged_in", false)
                            
                            if (!username.isNullOrBlank() && isLoggedIn) {
                                val todaySavedMs = getTodaySavedFocusMs(context) + elapsedDelta
                                
                                val updatedSession = activeSession.copy(
                                    base_focus_time_ms = newSavedTotal,
                                    last_event_ts_ms = nowMs
                                )
                                activeSessionDao.insertOrUpdateSession(updatedSession)
                                android.util.Log.d("FirebaseSyncManager", "Heartbeat pulse: SQL successfully synchronized (Cloud public presence bypassed).")
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("FirebaseSyncManager", "Error in public heartbeat pulse", e)
                }
            }
        }
    }

    fun stopPublicHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    fun stopListening(context: Context) {
        listenJob?.cancel()
        listenJob = null
    }

    suspend fun verifyCloudState(context: Context, username: String): Boolean {
        try {
            android.util.Log.d("FirebaseSyncManager", "Authoritative Boot Gate: Querying cloud active session for user: $username")
            val response = FirebaseClient.api.getUser(username)
            if (response.isSuccessful) {
                val serverUser = response.body()
                if (serverUser != null) {
                    val db = com.example.data.AppDatabase.getInstance(context)
                    
                    // Safety check to prevent loss of meaningful offline data
                    com.example.util.StateReconciliationHelper.saveMeaningfulActiveSessionBeforeOverwrite(context, db)

                    val timelineJsonStr = serverUser.timelineJson ?: "[]"
                    
                    // Parse timeline to resolve status on boot (fail-proof remote command adoption)
                    var resolvedStatus = serverUser.status ?: "IDLE"
                    try {
                        val jsonArray = org.json.JSONArray(timelineJsonStr)
                        val eventsList = mutableListOf<Pair<String, Long>>()
                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.getJSONObject(i)
                            val type = obj.optString("event", "").lowercase(java.util.Locale.US)
                            val ts = obj.optLong("tsMs", 0L)
                            if (type.isNotEmpty() && ts > 0L) {
                                eventsList.add(type to ts)
                            }
                        }
                        eventsList.sortBy { it.second }
                        val lastEvent = eventsList.lastOrNull()
                        if (lastEvent != null) {
                            resolvedStatus = when (lastEvent.first) {
                                "start", "resume" -> "FOCUSING"
                                "pause" -> "PAUSED"
                                "take_break", "take_break_pomo", "take_break_stopwatch", "break" -> "BREAKING"
                                "end", "reset", "wipe" -> "IDLE"
                                else -> serverUser.status ?: "IDLE"
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("FirebaseSyncManager", "Failed to resolve status from timeline on boot", e)
                    }

                    if (serverUser.sessionId != null && resolvedStatus != "IDLE") {
                        val deviceId = com.example.api.OutboxDrainer.getDeviceId(context)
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
                            events.lastOrNull { it.type == "start" || it.type == "resume" }?.timestampMs ?: serverUser.lastModifiedTs ?: 0L
                        } catch (e: Exception) {
                            serverUser.lastModifiedTs ?: 0L
                        }

                        val sessionMode = serverUser.mode ?: serverUser.focusTimer?.mode ?: "POMODORO"
                        val activeSession = com.example.data.LocalActiveSession(
                            session_id = serverUser.sessionId,
                            status = resolvedStatus,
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
                        android.util.Log.d("FirebaseSyncManager", "Authoritative Boot Gate: Successfully adopted cloud active session: ${serverUser.sessionId} with status $resolvedStatus")
                    } else {
                        db.localActiveSessionDao().clearActiveSession()
                        android.util.Log.d("FirebaseSyncManager", "Authoritative Boot Gate: Cloud session is IDLE/empty. Overwrote local SQL scratchpad.")
                    }
                }
            } else {
                android.util.Log.w("FirebaseSyncManager", "Authoritative Boot Gate: API call failed with status code ${response.code()}")
            }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Authoritative Boot Gate: Error reading cloud active session status", e)
        }
        return true
    }

    private var bellsRef: com.google.firebase.database.DatabaseReference? = null
    private var bellsListener: com.google.firebase.database.ValueEventListener? = null

    private var profileRef: com.google.firebase.database.DatabaseReference? = null
    private var profileListener: com.google.firebase.database.ValueEventListener? = null

    private var settingsRef: com.google.firebase.database.DatabaseReference? = null
    private var settingsListener: com.google.firebase.database.ValueEventListener? = null

    fun listenToBells(context: Context, username: String) {
        val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
        val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
        val ref = database.getReference("bells").child(username).child("timestamp")
        bellsRef = ref

        val listener = object : com.google.firebase.database.ValueEventListener {
            override fun onDataChange(snapshot: com.google.firebase.database.DataSnapshot) {
                val timestamp = snapshot.getValue(Long::class.java) ?: 0L
                if (timestamp > 0L) {
                    val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    val lastTimestamp = prefs.getLong("last_processed_bell_timestamp", 0L)
                    
                    if (timestamp > lastTimestamp) {
                        android.util.Log.d("FirebaseSyncManager", "Bell timestamp change detected ($timestamp > $lastTimestamp). Fetching full bells row once.")
                        
                        val fullBellsRef = database.getReference("bells").child(username)
                        fullBellsRef.get().addOnSuccessListener { fullSnapshot ->
                            scope.launch {
                                try {
                                    if (fullSnapshot.exists()) {
                                        val senderUsername = fullSnapshot.child("senderUsername").getValue(String::class.java) ?: ""
                                        val senderDisplayName = fullSnapshot.child("senderDisplayName").getValue(String::class.java) ?: ""
                                        val isProcessed = fullSnapshot.child("isProcessed").getValue(Boolean::class.java) ?: false

                                        val signal = BellSignal(
                                            senderUsername = senderUsername,
                                            senderDisplayName = senderDisplayName,
                                            timestamp = timestamp,
                                            isProcessed = isProcessed
                                        )

                                        if (!signal.isProcessed && signal.senderUsername != username) {
                                            prefs.edit().putLong("last_processed_bell_timestamp", timestamp).apply()

                                            // Trigger hardware chime
                                            FocusTimerManager.playFriendReminderBellSound(context)

                                            // Trigger visual notification
                                            showBellNotification(context, signal)

                                            // Immediately flush the cloud inbox to 0 bytes
                                            try {
                                                FirebaseClient.api.putBellSignal(username, null)
                                                android.util.Log.d("FirebaseSyncManager", "Flushed cloud bell inbox to 0 bytes for $username.")
                                            } catch (writeErr: Exception) {
                                                android.util.Log.e("FirebaseSyncManager", "Failed to flush cloud bell signal: ${writeErr.message}")
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    android.util.Log.e("FirebaseSyncManager", "Failed to process full bells row", e)
                                }
                            }
                        }.addOnFailureListener { e ->
                            android.util.Log.e("FirebaseSyncManager", "Failed to get full bells row", e)
                        }
                    }
                }
            }

            override fun onCancelled(error: com.google.firebase.database.DatabaseError) {
                android.util.Log.w("FirebaseSyncManager", "Real-time bell timestamp listener cancelled: ${error.message}")
            }
        }
        ref.addValueEventListener(listener)
        bellsListener = listener
    }

    fun stopListeningToBells() {
        bellsListener?.let {
            bellsRef?.removeEventListener(it)
        }
        bellsListener = null
        bellsRef = null
        stopListeningToMyFocusTimer()
        stopListeningToFriendsFocusTimers()
        stopListeningToProfileUpdates()
    }

    fun listenToProfileUpdates(context: Context, username: String) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val lastCheckTs = prefs.getLong("last_profile_ts_read_time", 0L)
        val currentTs = System.currentTimeMillis()

        // Read once a day (24 hours = 86,400,000 ms)
        if (currentTs - lastCheckTs >= 24 * 60 * 60 * 1000L) {
            val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
            val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
            val ref = database.getReference("users").child(username).child("profileLastUpdatedTs")
            profileRef = ref

            ref.get().addOnSuccessListener { snapshot ->
                prefs.edit().putLong("last_profile_ts_read_time", currentTs).apply()
                val serverTs = snapshot.getValue(Long::class.java) ?: 0L
                android.util.Log.d("FirebaseSyncManager", "profileLastUpdatedTs fetched once a day. Server TS: $serverTs")
                if (serverTs > 0L) {
                    val localTs = prefs.getLong("last_processed_profile_ts", 0L)
                    if (serverTs > localTs) {
                        prefs.edit().putLong("last_processed_profile_ts", serverTs).apply()
                        scope.launch {
                            try {
                                fetchAndApplyRemoteConfig(context, username, serverTs)
                            } catch (e: Exception) {
                                android.util.Log.e("FirebaseSyncManager", "Failed to fetch and apply remote config: ${e.message}", e)
                            }
                            try {
                                com.example.api.FirestoreHistoryPuller.pullHistory(context, username)
                            } catch (e: Exception) {
                                android.util.Log.e("FirebaseSyncManager", "Failed to pull firestore history on profile update: ${e.message}", e)
                            }
                        }
                    }
                }
            }.addOnFailureListener { e ->
                android.util.Log.e("FirebaseSyncManager", "Failed to fetch profileLastUpdatedTs once a day", e)
            }
        } else {
            android.util.Log.d("FirebaseSyncManager", "Skipping profileLastUpdatedTs read: already checked within 24 hours.")
        }
    }

    fun stopListeningToProfileUpdates() {
        profileRef = null
        profileListener = null
        stopListeningToSettingsUpdates()
    }

    fun listenToSettingsUpdates(context: Context, username: String) {
        val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
        val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
        val ref = database.getReference("users").child(username).child("settingsLastUpdatedTs")
        settingsRef = ref

        val listener = object : com.google.firebase.database.ValueEventListener {
            override fun onDataChange(snapshot: com.google.firebase.database.DataSnapshot) {
                val serverTs = snapshot.getValue(Long::class.java) ?: 0L
                android.util.Log.d("FirebaseSyncManager", "settingsLastUpdatedTs triggered. Server TS: $serverTs")
                if (serverTs > 0L) {
                    val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    val localTs = prefs.getLong("last_processed_settings_ts", 0L)
                    if (serverTs > localTs) {
                        prefs.edit().putLong("last_processed_settings_ts", serverTs).apply()
                        scope.launch {
                            try {
                                fetchAndApplyFirestoreSettings(context, username)
                            } catch (e: Exception) {
                                android.util.Log.e("FirebaseSyncManager", "Failed to fetch and apply Firestore settings: ${e.message}", e)
                            }
                        }
                    }
                }
            }

            override fun onCancelled(error: com.google.firebase.database.DatabaseError) {
                android.util.Log.w("FirebaseSyncManager", "settingsLastUpdatedTs listener cancelled: ${error.message}")
            }
        }
        ref.addValueEventListener(listener)
        settingsListener = listener
    }

    fun stopListeningToSettingsUpdates() {
        settingsListener?.let {
            settingsRef?.removeEventListener(it)
        }
        settingsListener = null
        settingsRef = null
    }

    private suspend fun fetchAndApplyFirestoreSettings(context: Context, username: String) {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
            com.google.firebase.FirebaseApp.getInstance(), 
            "main"
        )

        android.util.Log.d("FirebaseSyncManager", "Fetching Firestore settings/config for $username...")
        try {
            val docSnapshot = firestore.collection("users").document(username)
                .collection("settings").document("config")
                .get()
                .awaitTask()

            if (docSnapshot.exists()) {
                val data = docSnapshot.data ?: emptyMap<String, Any>()
                
                // Cache locally in PrefsDataStore
                if (data.containsKey("timer_duration")) {
                    val duration = (data["timer_duration"] as? Number)?.toInt() ?: 25
                    com.example.util.PrefsDataStore.putInt(context, "timer_duration", duration)
                }
                if (data.containsKey("break_duration")) {
                    val breakDur = (data["break_duration"] as? Number)?.toInt() ?: 5
                    com.example.util.PrefsDataStore.putInt(context, "break_duration", breakDur)
                }
                if (data.containsKey("long_break_duration")) {
                    val longBreakDur = (data["long_break_duration"] as? Number)?.toInt() ?: 15
                    com.example.util.PrefsDataStore.putInt(context, "long_break_duration", longBreakDur)
                }
                if (data.containsKey("pomo_target")) {
                    val pomoTarget = (data["pomo_target"] as? Number)?.toInt() ?: 4
                    com.example.util.PrefsDataStore.putInt(context, "pomo_target", pomoTarget)
                }
                if (data.containsKey("timer_sound_enabled")) {
                    val soundEnabled = data["timer_sound_enabled"] as? Boolean ?: true
                    com.example.util.PrefsDataStore.putBoolean(context, "timer_sound_enabled", soundEnabled)
                }
                if (data.containsKey("bell_silent_mode_enabled")) {
                    val bellSilent = data["bell_silent_mode_enabled"] as? Boolean ?: false
                    com.example.util.PrefsDataStore.putBoolean(context, "bell_silent_mode_enabled", bellSilent)
                }
                if (data.containsKey("timer_autostart_break")) {
                    val autoBreak = data["timer_autostart_break"] as? Boolean ?: true
                    com.example.util.PrefsDataStore.putBoolean(context, "timer_autostart_break", autoBreak)
                }
                if (data.containsKey("timer_autostart_pomo")) {
                    val autoPomo = data["timer_autostart_pomo"] as? Boolean ?: true
                    com.example.util.PrefsDataStore.putBoolean(context, "timer_autostart_pomo", autoPomo)
                }
                if (data.containsKey("vibration_enabled")) {
                    val vib = data["vibration_enabled"] as? Boolean ?: true
                    com.example.util.PrefsDataStore.putBoolean(context, "vibration_enabled", vib)
                }
                if (data.containsKey("anti_burn_screen_enabled")) {
                    val antiBurn = data["anti_burn_screen_enabled"] as? Boolean ?: false
                    com.example.util.PrefsDataStore.putBoolean(context, "anti_burn_screen_enabled", antiBurn)
                }

                android.util.Log.d("FirebaseSyncManager", "Firestore settings successfully cached in PrefsDataStore.")

                // Sync with local SharedPreferences so the app's UI is instantly updated!
                val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                val editor = prefs.edit()
                if (data.containsKey("timer_duration")) {
                    editor.putInt("timer_duration", (data["timer_duration"] as? Number)?.toInt() ?: 25)
                }
                if (data.containsKey("break_duration")) {
                    editor.putInt("break_duration", (data["break_duration"] as? Number)?.toInt() ?: 5)
                }
                if (data.containsKey("long_break_duration")) {
                    editor.putInt("long_break_duration", (data["long_break_duration"] as? Number)?.toInt() ?: 15)
                }
                if (data.containsKey("pomo_target")) {
                    editor.putInt("pomo_target", (data["pomo_target"] as? Number)?.toInt() ?: 4)
                }
                if (data.containsKey("timer_sound_enabled")) {
                    editor.putBoolean("timer_sound_enabled", data["timer_sound_enabled"] as? Boolean ?: true)
                }
                if (data.containsKey("bell_silent_mode_enabled")) {
                    editor.putBoolean("bell_silent_mode_enabled", data["bell_silent_mode_enabled"] as? Boolean ?: false)
                }
                if (data.containsKey("timer_autostart_break")) {
                    editor.putBoolean("timer_autostart_break", data["timer_autostart_break"] as? Boolean ?: true)
                }
                if (data.containsKey("timer_autostart_pomo")) {
                    editor.putBoolean("timer_autostart_pomo", data["timer_autostart_pomo"] as? Boolean ?: true)
                }
                if (data.containsKey("vibration_enabled")) {
                    editor.putBoolean("vibration_enabled", data["vibration_enabled"] as? Boolean ?: true)
                }
                if (data.containsKey("anti_burn_screen_enabled")) {
                    editor.putBoolean("anti_burn_screen_enabled", data["anti_burn_screen_enabled"] as? Boolean ?: false)
                }
                editor.apply()

                // Reload FocusTimerManager settings
                withContext(Dispatchers.Main) {
                    com.example.util.FocusTimerManager.reloadTimerSettingsFromPrefs(context)
                }
            } else {
                android.util.Log.d("FirebaseSyncManager", "No config document found at users/$username/settings/config.")
            }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Error fetching config document from Firestore settings/config", e)
        }
    }

    private suspend fun fetchAndApplyRemoteConfig(context: Context, username: String, serverTs: Long) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val dbId = prefs.getString("custom_firestore_database_id", "(default)") ?: "(default)"
        // LOCKED TO YOUR 2ND FIRESTORE DATABASE ("main"):
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
            com.google.firebase.FirebaseApp.getInstance(), 
            "main"
        )

        android.util.Log.d("FirebaseSyncManager", "Fetching remote configuration config for $username...")
        try {
            val docSnapshot = firestore.collection("users").document(username)
                .collection("timer").document("config")
                .get()
                .awaitTask()

            if (docSnapshot.exists()) {
                val data = docSnapshot.data ?: emptyMap<String, Any>()
                val editor = prefs.edit()
                
                // Parse and update standard timer config values in SharedPreferences
                if (data.containsKey("timer_duration")) {
                    val duration = (data["timer_duration"] as? Number)?.toInt() ?: 25
                    editor.putInt("timer_duration", duration)
                }
                if (data.containsKey("break_duration")) {
                    val breakDur = (data["break_duration"] as? Number)?.toInt() ?: 5
                    editor.putInt("break_duration", breakDur)
                }
                if (data.containsKey("long_break_duration")) {
                    val longBreakDur = (data["long_break_duration"] as? Number)?.toInt() ?: 15
                    editor.putInt("long_break_duration", longBreakDur)
                }
                if (data.containsKey("pomo_target")) {
                    val pomoTarget = (data["pomo_target"] as? Number)?.toInt() ?: 4
                    editor.putInt("pomo_target", pomoTarget)
                }
                if (data.containsKey("timer_sound_enabled")) {
                    val soundEnabled = data["timer_sound_enabled"] as? Boolean ?: true
                    editor.putBoolean("timer_sound_enabled", soundEnabled)
                }
                if (data.containsKey("bell_silent_mode_enabled")) {
                    val bellSilent = data["bell_silent_mode_enabled"] as? Boolean ?: false
                    editor.putBoolean("bell_silent_mode_enabled", bellSilent)
                }
                if (data.containsKey("timer_autostart_break")) {
                    val autoBreak = data["timer_autostart_break"] as? Boolean ?: true
                    editor.putBoolean("timer_autostart_break", autoBreak)
                }
                if (data.containsKey("timer_autostart_pomo")) {
                    val autoPomo = data["timer_autostart_pomo"] as? Boolean ?: true
                    editor.putBoolean("timer_autostart_pomo", autoPomo)
                }
                
                editor.putLong("last_processed_profile_ts", serverTs)
                editor.apply()
                android.util.Log.d("FirebaseSyncManager", "Remote configuration config fetched and applied successfully. Updated local timestamp anchor to $serverTs.")

                // Update FocusTimerManager settings
                try {
                    withContext(Dispatchers.Main) {
                        com.example.util.FocusTimerManager.reloadTimerSettingsFromPrefs(context)
                    }
                } catch (e: Exception) {
                    android.util.Log.e("FirebaseSyncManager", "Failed to reload FocusTimerManager settings", e)
                }
            } else {
                android.util.Log.d("FirebaseSyncManager", "No config document found at users/$username/timer/config.")
            }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Error fetching config document from Firestore", e)
        }
    }

    private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T = suspendCoroutine { cont ->
        addOnCompleteListener { task ->
            if (task.isSuccessful) {
                cont.resume(task.result)
            } else {
                cont.resumeWithException(task.exception ?: Exception("Task failed"))
            }
        }
    }

    private fun showBellNotification(context: Context, signal: BellSignal) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val bellChannelId = "friends_bell_channel"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val bellChannel = android.app.NotificationChannel(
                bellChannelId,
                "Friend Bell Reminders",
                android.app.NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Plays alert when friends ring your focus bell"
                enableLights(true)
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(bellChannel)
        }

        val bellPendingIntent = android.app.PendingIntent.getActivity(
            context,
            9995,
            android.content.Intent(context, com.example.MainActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("SHOW_TIMER_PAGE", true)
            },
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
            }
        )

        val senderName = if (!signal.senderDisplayName.isNullOrEmpty()) signal.senderDisplayName else signal.senderUsername
        val bellNotificationId = 10003
        val bellBuilder = androidx.core.app.NotificationCompat.Builder(context, bellChannelId)
            .setContentTitle("Session Reminder!")
            .setContentText("$senderName rang the bell to remind you to start your timer!")
            .setSmallIcon(com.example.R.drawable.ic_launcher_foreground)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(bellPendingIntent)
            .setAutoCancel(true)

        if (!com.example.util.SleepTimeHelper.isInSleepTime(context)) {
            notificationManager.notify(bellNotificationId, bellBuilder.build())
        }
    }

    fun triggerProfileUpdated(username: String) {
        if (username.isBlank()) return
        try {
            val rtdb = com.google.firebase.database.FirebaseDatabase.getInstance()
            rtdb.getReference("users")
                .child(username)
                .child("profileLastUpdatedTs")
                .setValue(com.google.firebase.database.ServerValue.TIMESTAMP)
                .addOnSuccessListener {
                    android.util.Log.d("FirebaseSyncManager", "Atomic ping: profileLastUpdatedTs updated.")
                }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Failed to update profileLastUpdatedTs", e)
        }
    }

    fun triggerProfileUpdated(context: Context, username: String) {
        if (username.isBlank()) return
        try {
            val timestamp = System.currentTimeMillis()
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            prefs.edit().putLong("last_processed_profile_ts", timestamp).apply()

            val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
            val rtdb = com.google.firebase.database.FirebaseDatabase.getInstance(url)
            rtdb.getReference("users")
                .child(username)
                .child("profileLastUpdatedTs")
                .setValue(timestamp)
                .addOnSuccessListener {
                    android.util.Log.d("FirebaseSyncManager", "Atomic ping: profileLastUpdatedTs updated to $timestamp.")
                }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Failed to update profileLastUpdatedTs", e)
        }
    }

    fun publishTimerConfigAndSignal(context: Context, username: String) {
        if (username.isBlank()) return
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val dbId = prefs.getString("custom_firestore_database_id", "(default)") ?: "(default)"
        
        // LOCKED TO YOUR 2ND FIRESTORE DATABASE ("main"):
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
            com.google.firebase.FirebaseApp.getInstance(), 
            "main"
        )
        
        val timerDuration = prefs.getInt("timer_duration", 25)
        val breakDuration = prefs.getInt("break_duration", 5)
        val longBreakDuration = prefs.getInt("long_break_duration", 15)
        val pomoTarget = prefs.getInt("pomo_target", 4)
        
        // Validation check to make sure values are correct before writing
        if (timerDuration !in 1..360 || breakDuration !in 1..120 || longBreakDuration !in 1..120 || pomoTarget !in 1..24) {
            android.util.Log.e("FirebaseSyncManager", "Invalid or corrupt timer settings detected (timer_duration=$timerDuration, break_duration=$breakDuration, long_break_duration=$longBreakDuration, pomo_target=$pomoTarget). Aborting publish.")
            return
        }
        
        val timerSoundEnabled = prefs.getBoolean("timer_sound_enabled", true)
        val bellSilentModeEnabled = prefs.getBoolean("bell_silent_mode_enabled", false)
        val timerAutostartBreak = prefs.getBoolean("timer_autostart_break", true)
        val timerAutostartPomo = prefs.getBoolean("timer_autostart_pomo", true)
        val vibrationEnabled = prefs.getBoolean("vibration_enabled", true)
        val antiBurnScreenEnabled = prefs.getBoolean("anti_burn_screen_enabled", false)
        
        val configMap = hashMapOf(
            "timer_duration" to timerDuration,
            "break_duration" to breakDuration,
            "long_break_duration" to longBreakDuration,
            "pomo_target" to pomoTarget,
            "timer_sound_enabled" to timerSoundEnabled,
            "bell_silent_mode_enabled" to bellSilentModeEnabled,
            "timer_autostart_break" to timerAutostartBreak,
            "timer_autostart_pomo" to timerAutostartPomo,
            "vibration_enabled" to vibrationEnabled,
            "anti_burn_screen_enabled" to antiBurnScreenEnabled,
            "lastModifiedMs" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        scope.launch {
            try {
                firestore.collection("users").document(username)
                    .collection("settings").document("config")
                    .set(configMap, com.google.firebase.firestore.SetOptions.merge())
                    .addOnSuccessListener {
                        android.util.Log.d("FirebaseSyncManager", "Settings config written to Firestore under settings/config.")
                        triggerProfileUpdated(context, username)
                        com.example.api.FirebaseClient.triggerSettingsUpdated(context, username)
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("FirebaseSyncManager", "Failed to write settings config to Firestore", e)
                    }
            } catch (e: Exception) {
                android.util.Log.e("FirebaseSyncManager", "Error in publishTimerConfigAndSignal", e)
            }
        }
    }

    fun checkAndRunYesterdaySessionMerge(context: Context, username: String) {
        if (username.isBlank()) return
        scope.launch(Dispatchers.IO) {
            try {
                val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
                    com.google.firebase.FirebaseApp.getInstance(), 
                    "main"
                )
                val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
                val yesterdayDate = java.util.Calendar.getInstance().apply {
                    add(java.util.Calendar.DAY_OF_YEAR, -1)
                }.time
                val yesterdayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(yesterdayDate)

                val docRef = firestore.collection("users").document(username)
                    .collection("merging_status").document("status")
                
                val docSnapshot = docRef.get().awaitTask()
                val status = docSnapshot.getString("status") ?: ""
                val date = docSnapshot.getString("date") ?: ""

                if (status == "RUNNING" && date == todayStr) {
                    android.util.Log.d("FirebaseSyncManager", "Merging is already running/completed in Firestore for today ($todayStr). Ignoring.")
                    return@launch
                }

                if (date != todayStr) {
                    android.util.Log.d("FirebaseSyncManager", "Merging row was empty or has date $date in Firestore. Setting to RUNNING.")
                    val mergeData = mapOf(
                        "status" to "RUNNING",
                        "date" to todayStr
                    )
                    docRef.set(mergeData, com.google.firebase.firestore.SetOptions.merge()).awaitTask()
                    
                    try {
                        compileYesterdaySessions(context, username, yesterdayStr)
                        val completedData = mapOf(
                            "status" to "COMPLETED",
                            "date" to todayStr
                        )
                        docRef.set(completedData, com.google.firebase.firestore.SetOptions.merge()).awaitTask()
                    } catch (e: Exception) {
                        android.util.Log.e("FirebaseSyncManager", "Error during yesterday session compilation in Firestore", e)
                        try {
                            docRef.delete().awaitTask() // clear so we can retry
                        } catch (ex: Exception) {
                            android.util.Log.e("FirebaseSyncManager", "Failed to delete failed merge status in Firestore", ex)
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("FirebaseSyncManager", "Error in Firestore-based yesterday session merge", e)
            }
        }
    }

    private suspend fun compileYesterdaySessions(context: Context, username: String, yesterdayStr: String) {
        android.util.Log.d("FirebaseSyncManager", "Compiling yesterday's ($yesterdayStr) focus records via Firestore...")
        val db = com.example.data.AppDatabase.getInstance(context)
        val records = db.focusRecordDao().getRecordsForDate(yesterdayStr)

        val compiledText = buildString {
            append("--- Yesterday's Session Records Compiled File ($yesterdayStr) ---\n")
            append("User: $username\n")
            append("Uptime / Date: $yesterdayStr\n")
            append("===================================================\n\n")
            if (records.isEmpty()) {
                append("No focus sessions logged yesterday.\n")
            } else {
                records.forEachIndexed { index, rec ->
                    append("[Session ${index + 1}]\n")
                    append("• Task Name: ${rec.taskTitle}\n")
                    append("• Focus Area: ${rec.tag}\n")
                    append("• Time Frame: ${rec.startTime} - ${rec.endTime}\n")
                    append("• Logged Duration: ${rec.durationMinutes} mins (${rec.durationSeconds} secs)\n")
                    if (rec.notes.isNotEmpty()) {
                        append("• Session Notes: ${rec.notes}\n")
                    }
                    append("\n")
                }
            }
            append("===================================================\n")
            append("Generated automatically by Sync Live Core.\n")
        }

        // Write to local file with date as file name
        val fileName = "history_$yesterdayStr.txt"
        val file = java.io.File(context.filesDir, fileName)
        file.writeText(compiledText)
        android.util.Log.d("FirebaseSyncManager", "Wrote history compiled text to local file: ${file.absolutePath}")

        // Upload to Firestore instead of Realtime Database
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
            com.google.firebase.FirebaseApp.getInstance(), 
            "main"
        )
        val docData = hashMapOf(
            "compiledText" to compiledText,
            "date" to yesterdayStr,
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        firestore.collection("users").document(username)
            .collection("history_summaries").document(yesterdayStr)
            .set(docData, com.google.firebase.firestore.SetOptions.merge())
            .awaitTask()
            
        android.util.Log.d("FirebaseSyncManager", "Uploaded history text file for $yesterdayStr to Firestore successfully!")
    }

    private var commandDeviceRef: com.google.firebase.database.DatabaseReference? = null
    private var commandDeviceListener: com.google.firebase.database.ValueEventListener? = null
    private var statusRef: com.google.firebase.database.DatabaseReference? = null
    private var statusListener: com.google.firebase.database.ValueEventListener? = null
    private var lastObservedStatus: String? = null
 
    @Volatile
    var didThisDeviceInitiateEnd: Boolean = false
 
    fun takeCommand(context: Context, username: String) {
        val myDeviceId = com.example.util.DeviceIdProvider.getDeviceId(context)
        val prefs = context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("is_command_device", true).apply()
        
        scope.launch {
            try {
                val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
                val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
                val ref = database.getReference("users").child(username).child("focusTimer")
                ref.child("commandDevice").setValue(myDeviceId)
                android.util.Log.d("FirebaseSyncManager", "Successfully claimed command device status for $myDeviceId in RTDB.")
                
                // Immediately force local state to write to firebase
                com.example.util.FocusTimerManager.syncStateToFirebase(context)
            } catch (e: Exception) {
                android.util.Log.e("FirebaseSyncManager", "Failed to claim command device status in RTDB", e)
            }
        }
    }
 
    private val friendFocusTimerRefs = mutableMapOf<String, com.google.firebase.database.DatabaseReference>()
    private val friendFocusTimerListeners = mutableMapOf<String, com.google.firebase.database.ValueEventListener>()
 
    fun listenToMyFocusTimer(context: Context, username: String) {
        if (username.isBlank()) return
        stopListeningToMyFocusTimer()
 
        // Trigger checking and running the yesterday session merge when we come online
        scope.launch {
            try {
                checkAndRunYesterdaySessionMerge(context, username)
            } catch (e: Exception) {
                android.util.Log.e("FirebaseSyncManager", "Error in checkAndRunYesterdaySessionMerge", e)
            }
        }
 
        val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
        val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
        
        val cmdRef = database.getReference("users").child(username).child("focusTimer").child("commandDevice")
        commandDeviceRef = cmdRef
 
        val myDeviceId = com.example.util.DeviceIdProvider.getDeviceId(context)
 
        val cmdListener = object : com.google.firebase.database.ValueEventListener {
            override fun onDataChange(snapshot: com.google.firebase.database.DataSnapshot) {
                val remoteCommandDevice = snapshot.getValue(String::class.java)
                android.util.Log.d("FirebaseSyncManager", "commandDevice updated in RTDB: $remoteCommandDevice")
                
                val prefs = context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
                
                if (remoteCommandDevice != null) {
                    if (remoteCommandDevice == myDeviceId) {
                        prefs.edit().putBoolean("is_command_device", true).apply()
                        android.util.Log.d("FirebaseSyncManager", "We are the command device ($myDeviceId). Detaching status listener to save bandwidth.")
                        stopListeningToStatus()
                        lastObservedStatus = null
                    } else {
                        prefs.edit().putBoolean("is_command_device", false).apply()
                        android.util.Log.d("FirebaseSyncManager", "Another device ($remoteCommandDevice) has taken command. Fetching both focusTimer and devices branches under user $username.")
                        
                        val fullRef = database.getReference("users").child(username).child("focusTimer")
                        val devicesRef = database.getReference("users").child(username).child("devices")
                        
                        fullRef.get().addOnSuccessListener { fullSnapshot ->
                            devicesRef.get().addOnSuccessListener { devicesSnapshot ->
                                scope.launch {
                                    android.util.Log.d("FirebaseSyncManager", "Adopted timer status on command device change for $username. Synced with ${devicesSnapshot.childrenCount} registered devices.")
                                    processFullFocusTimerSnapshot(context, username, fullSnapshot)
                                }
                            }.addOnFailureListener {
                                scope.launch {
                                    processFullFocusTimerSnapshot(context, username, fullSnapshot)
                                }
                            }
                        }.addOnFailureListener { e ->
                            android.util.Log.e("FirebaseSyncManager", "Failed to fetch focusTimer snapshot on commandDevice change", e)
                        }
                        
                        startListeningToStatus(context, username)
                    }
                } else {
                    prefs.edit().putBoolean("is_command_device", true).apply()
                    stopListeningToStatus()
                    lastObservedStatus = null
                }
            }
 
            override fun onCancelled(error: com.google.firebase.database.DatabaseError) {
                android.util.Log.e("FirebaseSyncManager", "commandDevice listener cancelled", error.toException())
            }
        }
        commandDeviceListener = cmdListener
        cmdRef.addValueEventListener(cmdListener)
    }
 
    fun startListeningToStatus(context: Context, username: String) {
        if (statusRef != null) return // Already listening
        
        val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
        val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
        val ref = database.getReference("users").child(username).child("focusTimer").child("status")
        statusRef = ref
        val listener = object : com.google.firebase.database.ValueEventListener {
            override fun onDataChange(snapshot: com.google.firebase.database.DataSnapshot) {
                val statusVal = snapshot.getValue(String::class.java)
                android.util.Log.d("FirebaseSyncManager", "focusTimer/status updated in RTDB: $statusVal")
                
                if (statusVal != null) {
                    val statusUpper = statusVal.uppercase(java.util.Locale.US)
                    if (statusUpper != "IDLE" && statusUpper.isNotBlank()) {
                        android.util.Log.d("FirebaseSyncManager", "Focus session started/active ($statusVal). Registering settings updates listener for $username.")
                        listenToSettingsUpdates(context, username)
                    } else {
                        android.util.Log.d("FirebaseSyncManager", "Focus session is idle. Stopping settings updates listener for $username.")
                        stopListeningToSettingsUpdates()
                    }

                    val lastStatus = lastObservedStatus
                    if (lastStatus == null || lastStatus != statusVal) {
                        lastObservedStatus = statusVal
                        android.util.Log.d("FirebaseSyncManager", "Status changed from $lastStatus to $statusVal. Fetching focusTimer and devices branch for $username.")
                        
                        val fullRef = database.getReference("users").child(username).child("focusTimer")
                        val devicesRef = database.getReference("users").child(username).child("devices")
                        
                        fullRef.get().addOnSuccessListener { fullSnapshot ->
                            devicesRef.get().addOnSuccessListener { devicesSnapshot ->
                                scope.launch {
                                    android.util.Log.d("FirebaseSyncManager", "Successfully fetched focusTimer and devices snapshots on status change. Calibrating timer status.")
                                    processFullFocusTimerSnapshot(context, username, fullSnapshot)
                                }
                            }.addOnFailureListener {
                                scope.launch {
                                    processFullFocusTimerSnapshot(context, username, fullSnapshot)
                                }
                            }
                        }.addOnFailureListener { e ->
                            android.util.Log.e("FirebaseSyncManager", "Failed to fetch focusTimer snapshot on status change", e)
                        }
                    }
                    
                    if (statusUpper == "IDLE") {
                        android.util.Log.d("FirebaseSyncManager", "No timer running (status is IDLE). Going back to listening to commandDevice only.")
                        stopListeningToStatus()
                        lastObservedStatus = null
                    }
                }
            }
 
            override fun onCancelled(error: com.google.firebase.database.DatabaseError) {
                android.util.Log.e("FirebaseSyncManager", "status listener cancelled", error.toException())
            }
        }
        ref.addValueEventListener(listener)
        statusListener = listener
    }

    fun stopListeningToStatus() {
        statusRef?.let { ref ->
            statusListener?.let { listener ->
                ref.removeEventListener(listener)
            }
        }
        statusRef = null
        statusListener = null
        stopListeningToSettingsUpdates()
    }

    private suspend fun processFullFocusTimerSnapshot(context: Context, username: String, snapshot: com.google.firebase.database.DataSnapshot) {
        try {
            val status = snapshot.child("status").getValue(String::class.java)
            val sessionId = snapshot.child("sessionId").getValue(String::class.java)
            var timelineJson = snapshot.child("timelineJson").getValue(String::class.java) ?: "[]"
            if (timelineJson == "[]" || timelineJson.isBlank()) {
                val timelineSnapshot = snapshot.child("timeline")
                if (timelineSnapshot.exists()) {
                    try {
                        val array = org.json.JSONArray()
                        val eventsList = mutableListOf<org.json.JSONObject>()
                        for (child in timelineSnapshot.children) {
                            val eventObj = org.json.JSONObject()
                            for (prop in child.children) {
                                val key = prop.key
                                val value = prop.value
                                if (key != null && value != null) {
                                    eventObj.put(key, value)
                                }
                            }
                            if (eventObj.has("id")) {
                                eventsList.add(eventObj)
                            }
                        }
                        eventsList.sortBy { it.optLong("tsMs", 0L) }
                        for (event in eventsList) {
                            array.put(event)
                        }
                        if (array.length() > 0) {
                            timelineJson = array.toString()
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("FirebaseSyncManager", "Failed to compile timelineJson from timeline snapshot", e)
                    }
                }
            }
            
            // Parse sibling nested RTDB activeCommand if exists
            val activeCommandNode = snapshot.child("activeCommand")
            if (activeCommandNode.exists()) {
                val cmd = activeCommandNode.child("command").getValue(String::class.java)
                val ts = activeCommandNode.child("timestamp").getValue(Long::class.java) ?: 0L
                val focusMins = activeCommandNode.child("focus_duration_mins").getValue(Int::class.java)
                val breakMins = activeCommandNode.child("break_duration_mins").getValue(Int::class.java)
                if (cmd != null && ts > 0L) {
                    handleRemoteCommand(context, cmd, ts, focusMins, breakMins)
                }
            }
            
            // Parse timeline to resolve the absolute authoritative status (fail-proof remote commands)
            var resolvedStatus = status ?: "IDLE"
            var remoteMaxTs = 0L
            try {
                val jsonArray = org.json.JSONArray(timelineJson)
                val eventsList = mutableListOf<Pair<String, Long>>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val type = obj.optString("event", "").lowercase(java.util.Locale.US)
                    val ts = obj.optLong("tsMs", 0L)
                    if (ts > remoteMaxTs) {
                        remoteMaxTs = ts
                    }
                    if (type.isNotEmpty() && ts > 0L) {
                        eventsList.add(type to ts)
                    }
                }
                eventsList.sortBy { it.second }
                val lastEvent = eventsList.lastOrNull()
                if (lastEvent != null) {
                    resolvedStatus = when (lastEvent.first) {
                        "start", "resume" -> "FOCUSING"
                        "pause" -> "PAUSED"
                        "take_break", "take_break_pomo", "take_break_stopwatch", "break" -> "BREAKING"
                        "end", "reset", "wipe" -> "IDLE"
                        else -> status ?: "IDLE"
                    }
                    android.util.Log.d("FirebaseSyncManager", "Resolved status from JSON timeline: $resolvedStatus (original: $status)")
                }
            } catch (e: Exception) {
                android.util.Log.e("FirebaseSyncManager", "Failed to resolve status from JSON timeline", e)
            }

            android.util.Log.d("FirebaseSyncManager", "My focusTimer RTDB listener: status = $status, resolvedStatus = $resolvedStatus, sessionId = $sessionId, remoteMaxTs = $remoteMaxTs")

            val db = com.example.data.AppDatabase.getInstance(context)

            val localSession = db.localActiveSessionDao().getActiveSession()
            if (localSession != null && remoteMaxTs > 0L && localSession.last_event_ts_ms > remoteMaxTs) {
                android.util.Log.d("FirebaseSyncManager", "Local active session is newer than remote session (local ts: ${localSession.last_event_ts_ms} > remote ts: $remoteMaxTs). Ignoring stale remote update to prevent stutter.")
                return
            }

            // Prevent race conditions and endless loop of focusing <-> pausing
            // by ignoring incoming remote syncs if there are pending live sync mutations in our local outbox
            val pendingOutbox = db.outboxQueueDao().getPendingQueueDirect()
            val hasPendingLiveSync = pendingOutbox.any { it.routing_target == "RTDB_LIVE_SYNC" }
            if (hasPendingLiveSync) {
                android.util.Log.d("FirebaseSyncManager", "Local pending RTDB live sync mutations detected in outbox. Ignoring remote RTDB update to avoid cloud-echo race conditions.")
                return
            }

            if (resolvedStatus == "IDLE" && localSession != null) {
                val lastMutationId = snapshot.child("lastMutationId").getValue(String::class.java)
                val prefs = context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
                val localMutationId = prefs.getString("last_local_end_mutation_id", null)
                
                val isMatch = (lastMutationId != null && lastMutationId == localMutationId)
                if (isMatch || didThisDeviceInitiateEnd) {
                    didThisDeviceInitiateEnd = false
                    android.util.Log.d("FirebaseSyncManager", "Local end command confirmed (Mutation match: $isMatch, volatile flag: $didThisDeviceInitiateEnd). Skipping secondary sync.")
                } else {
                    val localSessionId = localSession.session_id
                    android.util.Log.i("FirebaseSyncManager", "Secondary device detected remote end for session: $localSessionId")
                    
                    try {
                        com.example.api.FirestoreHistoryPuller.fetchAndStoreFocusRecordBySessionId(context, username, localSessionId)
                    } catch (e: Exception) {
                        android.util.Log.e("FirebaseSyncManager", "Failed to fetch focus record from cloud", e)
                    }

                    db.localActiveSessionDao().clearActiveSession()
                    
                    withContext(Dispatchers.Main) {
                        com.example.util.FocusTimerManager.alignStateWithRemoteEnd(context)
                        android.widget.Toast.makeText(context, "Session sync: Ended on other device", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            } else if (resolvedStatus != "IDLE" && snapshot.exists()) {
                val mode = snapshot.child("mode").getValue(String::class.java) ?: "POMODORO"
                val currentTask = snapshot.child("currentTask").getValue(String::class.java) ?: "General Focus"
                val currentTag = snapshot.child("currentTag").getValue(String::class.java) ?: "Study"
                
                val baseFocusTimeMs = com.example.util.TimeEngine.calculateElapsedTime(timelineJson)
                
                val lastEventTsMs = try {
                    val jsonArray = org.json.JSONArray(timelineJson)
                    var maxTs = 0L
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.getJSONObject(i)
                        val type = obj.optString("event", "")
                        if (type == "start" || type == "resume") {
                            val ts = obj.optLong("tsMs", 0L)
                            if (ts > maxTs) {
                                maxTs = ts
                            }
                        }
                    }
                    if (maxTs > 0L) maxTs else System.currentTimeMillis()
                } catch (e: Exception) {
                    System.currentTimeMillis()
                }

                val isSameSessionId = localSession != null && localSession.session_id == sessionId
                val isSameStatus = localSession != null && localSession.status == resolvedStatus

                if (isSameSessionId && isSameStatus) {
                    if (localSession!!.timeline_json != timelineJson) {
                        val silentUpdate = localSession.copy(
                            timeline_json = timelineJson,
                            last_event_ts_ms = lastEventTsMs,
                            base_focus_time_ms = baseFocusTimeMs,
                            base_focus_formatted = com.example.util.TimeEngine.formatDuration(baseFocusTimeMs),
                            last_event_formatted = com.example.util.TimeEngine.formatTimestamp(lastEventTsMs)
                        )
                        db.localActiveSessionDao().insertOrUpdateSession(silentUpdate)
                        android.util.Log.d("FirebaseSyncManager", "Silently absorbed cloud echo for [$resolvedStatus]. Bypassed UI refresh.")
                    }
                } else {
                    val newLocalSession = com.example.data.LocalActiveSession(
                        session_id = sessionId ?: "sess_${System.currentTimeMillis()}",
                        status = resolvedStatus,
                        mode = mode,
                        tag = currentTag,
                        task_title = currentTask,
                        base_focus_time_ms = baseFocusTimeMs,
                        base_break_time_ms = 0L,
                        last_event_ts_ms = lastEventTsMs,
                        base_focus_formatted = com.example.util.TimeEngine.formatDuration(baseFocusTimeMs),
                        last_event_formatted = com.example.util.TimeEngine.formatTimestamp(lastEventTsMs),
                        timeline_json = timelineJson,
                        is_current_leader = 0
                    )
                    db.localActiveSessionDao().clearActiveSession()
                    db.localActiveSessionDao().insertOrUpdateSession(newLocalSession)

                    withContext(Dispatchers.Main) {
                        com.example.util.FocusTimerManager.recoverAndResumeActiveSession(context)
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Error in processFullFocusTimerSnapshot", e)
        }
    }

    fun stopListeningToMyFocusTimer() {
        commandDeviceRef?.let { ref ->
            commandDeviceListener?.let { listener ->
                ref.removeEventListener(listener)
            }
        }
        commandDeviceRef = null
        commandDeviceListener = null
        
        stopListeningToStatus()
    }

    private fun handleRemoteCommand(context: Context, command: String?, timestamp: Long, focusMins: Int?, breakMins: Int?) {
        if (command == null || timestamp <= 0L) return
        val lastExecutedTs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getLong("last_executed_command_ts", 0L)
        if (timestamp > lastExecutedTs) {
            context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit().putLong("last_executed_command_ts", timestamp).apply()
            
            android.util.Log.d("FirebaseSyncManager", "New consolidated command detected: $command at timestamp $timestamp")
            com.example.util.FocusTimerManager.addSystemLog(
                context,
                "Remote Command Received",
                "FIREBASE_SYNC",
                "Detected consolidated command: $command. Executing..."
            )
            
            scope.launch(Dispatchers.Main) {
                try {
                    when (command) {
                        "START_TIMER" -> {
                            if (focusMins != null) {
                                com.example.util.FocusTimerManager.setTimerDuration(context, focusMins)
                            }
                            if (breakMins != null) {
                                context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit().putInt("break_duration", breakMins).apply()
                            }
                            
                            com.example.util.FocusTimerManager.startTimer(context)
                            com.example.util.FocusTimerManager.addSystemLog(context, "Remote Command: Start Timer", "BUTTON_PRESS", "Timer started with focus duration ${focusMins ?: 25}m")
                        }
                        "PAUSE_TIMER" -> {
                            com.example.util.FocusTimerManager.pauseTimer(context)
                            com.example.util.FocusTimerManager.addSystemLog(context, "Remote Command: Pause Timer", "BUTTON_PRESS", "Timer paused successfully")
                        }
                        "RESET_TIMER" -> {
                            com.example.util.FocusTimerManager.resetTimer(context, saveSession = true)
                            com.example.util.FocusTimerManager.addSystemLog(context, "Remote Command: Reset Timer", "BUTTON_PRESS", "Timer reset successfully")
                        }
                        "START_STOPWATCH" -> {
                            com.example.util.FocusTimerManager.startStopwatch(context)
                            com.example.util.FocusTimerManager.addSystemLog(context, "Remote Command: Start Stopwatch", "BUTTON_PRESS", "Stopwatch started successfully")
                        }
                        "PAUSE_STOPWATCH" -> {
                            com.example.util.FocusTimerManager.pauseStopwatch(context)
                            com.example.util.FocusTimerManager.addSystemLog(context, "Remote Command: Pause Stopwatch", "BUTTON_PRESS", "Stopwatch paused successfully")
                        }
                        "RESET_STOPWATCH" -> {
                            com.example.util.FocusTimerManager.resetStopwatch(context, saveSession = true)
                            com.example.util.FocusTimerManager.addSystemLog(context, "Remote Command: Reset Stopwatch", "BUTTON_PRESS", "Stopwatch reset successfully")
                        }
                    }
                } catch (ex: Exception) {
                    android.util.Log.e("FirebaseSyncManager", "Failed to execute RTDB command: $command", ex)
                }
            }
        }
    }

    private var myCommandsListenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null
    private var myCommandsDatabaseRef: com.google.firebase.database.DatabaseReference? = null
    private var myCommandsListener: com.google.firebase.database.ValueEventListener? = null

    fun listenToFirestoreCommands(context: Context, username: String) {
        // Disabled: active_command tracking and synchronization is bypassed
    }

    fun stopListeningToFirestoreCommands() {
        // Disabled: active_command tracking and synchronization is bypassed
    }


    private val lastObservedFriendStatuses = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun listenToFriendsFocusTimers(context: Context, friendUsernames: List<String>) {
        stopListeningToFriendsFocusTimers()

        val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
        val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)

        friendUsernames.forEach { friend ->
            val ref = database.getReference("users").child(friend).child("focusTimer").child("status")
            friendFocusTimerRefs[friend] = ref

            val listener = object : com.google.firebase.database.ValueEventListener {
                override fun onDataChange(snapshot: com.google.firebase.database.DataSnapshot) {
                    val statusVal = snapshot.getValue(String::class.java) ?: "IDLE"
                    val lastStatus = lastObservedFriendStatuses[friend]
                    if (lastStatus == null || lastStatus != statusVal) {
                        lastObservedFriendStatuses[friend] = statusVal
                        android.util.Log.d("FirebaseSyncManager", "Friend $friend focus status updated: $statusVal. Fetching full row once.")
                        
                        val fullRef = database.getReference("users").child(friend).child("focusTimer")
                        fullRef.get().addOnSuccessListener { fullSnapshot ->
                            scope.launch {
                                processFriendFocusTimerSnapshot(context, friend, fullSnapshot)
                            }
                        }.addOnFailureListener { e ->
                            android.util.Log.e("FirebaseSyncManager", "Failed to fetch full focusTimer for friend $friend", e)
                        }
                    }
                }

                override fun onCancelled(error: com.google.firebase.database.DatabaseError) {
                    android.util.Log.w("FirebaseSyncManager", "Friend $friend status listener cancelled: ${error.message}")
                }
            }
            ref.addValueEventListener(listener)
            friendFocusTimerRefs[friend] = ref
            friendFocusTimerListeners[friend] = listener
        }
    }

    private suspend fun processFriendFocusTimerSnapshot(context: Context, friend: String, snapshot: com.google.firebase.database.DataSnapshot) {
        try {
            if (snapshot.exists()) {
                val status = snapshot.child("status").getValue(String::class.java) ?: "IDLE"
                val mode = snapshot.child("mode").getValue(String::class.java) ?: "POMODORO"
                val currentTask = snapshot.child("currentTask").getValue(String::class.java) ?: "General Focus"
                val currentTag = snapshot.child("currentTag").getValue(String::class.java) ?: "Study"
                val sessionId = snapshot.child("sessionId").getValue(String::class.java)
                val timelineJson = snapshot.child("timelineJson").getValue(String::class.java) ?: "[]"

                val isFocusing = (status == "FOCUSING")
                val baseFocusTimeMs = com.example.util.TimeEngine.calculateElapsedTime(timelineJson)
                
                val lastEventTsMs = try {
                    val jsonArray = org.json.JSONArray(timelineJson)
                    var maxTs = 0L
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.getJSONObject(i)
                        val type = obj.optString("event", "")
                        if (type == "start" || type == "resume") {
                            val ts = obj.optLong("tsMs", 0L)
                            if (ts > maxTs) {
                                maxTs = ts
                            }
                        }
                    }
                    if (maxTs > 0L) maxTs else System.currentTimeMillis()
                } catch (e: Exception) {
                    System.currentTimeMillis()
                }

                val updatedFriend = UserRemote(
                    password = "stub",
                    name = friend.replaceFirstChar { it.uppercase() },
                    nickname = friend.replaceFirstChar { it.uppercase() },
                    emoji = "👨‍💻",
                    isFocusing = isFocusing,
                    accumulatedTimeMs = baseFocusTimeMs,
                    lastResumeTimeMs = if (isFocusing) lastEventTsMs else null,
                    currentTaskTitle = currentTask,
                    todaysFocusRecords = emptyList(),
                    lastUpdatedTimestamp = System.currentTimeMillis(),
                    focusStatus = status.lowercase(java.util.Locale.US),
                    currentTag = currentTag,
                    isGoogleUser = true,
                    status = status,
                    focusTimer = FocusTimerRemoteData(
                        status = status,
                        mode = mode,
                        currentTask = currentTask,
                        currentTag = currentTag,
                        sessionId = sessionId,
                        timelineJson = timelineJson
                    )
                )

                withContext(Dispatchers.Main) {
                    val currentMap = _friendsLiveStatus.value.toMutableMap()
                    currentMap[friend] = updatedFriend
                    _friendsLiveStatus.value = currentMap
                    
                    val cleanLiveFriends = currentMap.filterKeys {
                        it != "madhavan" && it != "shalini" && it != "subash" && it != "maddy"
                    }
                    com.example.api.FirebaseRepository.updateUsers(cleanLiveFriends)
                }
            } else {
                val offlineFriend = UserRemote(
                    password = "stub",
                    name = friend.replaceFirstChar { it.uppercase() },
                    nickname = friend.replaceFirstChar { it.uppercase() },
                    emoji = "👨‍💻",
                    isFocusing = false,
                    accumulatedTimeMs = 0L,
                    lastResumeTimeMs = null,
                    currentTaskTitle = "General Study",
                    todaysFocusRecords = emptyList(),
                    lastUpdatedTimestamp = System.currentTimeMillis(),
                    focusStatus = "idle",
                    currentTag = "Study",
                    isGoogleUser = true,
                    status = "IDLE",
                    focusTimer = null
                )
                withContext(Dispatchers.Main) {
                    val currentMap = _friendsLiveStatus.value.toMutableMap()
                    currentMap[friend] = offlineFriend
                    _friendsLiveStatus.value = currentMap
                    
                    val cleanLiveFriends = currentMap.filterKeys {
                        it != "madhavan" && it != "shalini" && it != "subash" && it != "maddy"
                    }
                    com.example.api.FirebaseRepository.updateUsers(cleanLiveFriends)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseSyncManager", "Error parsing friend focusTimer snapshot", e)
        }
    }

    fun stopListeningToFriendsFocusTimers() {
        friendFocusTimerListeners.forEach { (friend, listener) ->
            friendFocusTimerRefs[friend]?.removeEventListener(listener)
        }
        friendFocusTimerListeners.clear()
        friendFocusTimerRefs.clear()
        lastObservedFriendStatuses.clear()
    }
}
