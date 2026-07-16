package com.example.api

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.DELETE
import retrofit2.http.Path
import retrofit2.http.Body
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.squareup.moshi.JsonClass
import com.squareup.moshi.FromJson
import com.squareup.moshi.ToJson

import com.example.ui.FocusRecord

@JsonClass(generateAdapter = true)
data class DeviceStats(
    val deviceName: String? = null,
    val todayFocusMs: Long = 0L,
    val uploadStatus: String? = "COMPLETED",
    val lastUpdateDate: String? = null,
    val past7DaysFocusMs: Long = 0L,
    val past30DaysFocusMs: Long = 0L,
    val allTimeFocusMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncSettingsData(
    val syncEnabled: Boolean? = true,
    val autoStartBreak: Boolean? = null,
    val autoStartPomo: Boolean? = null,
    val focusDurationMins: Int? = null,
    val breakDurationMins: Int? = null,
    val longBreakDurationMins: Int? = null
)

@JsonClass(generateAdapter = true)
data class ActiveSessionRemote(
    val sessionId: String? = null,
    val status: String? = null,
    val mode: String? = null,
    val tag: String? = null,
    val taskTitle: String? = null,
    val baseBreakTimeMs: Long? = null,
    val baseFocusFormatted: String? = null,
    val lastEventFormatted: String? = null,
    val timelineJson: String? = null,
    val isCurrentLeader: Int? = null,
    val currentLeaderDevice: String? = null
)

@JsonClass(generateAdapter = false)
data class UserRemote(
    val password: String = "",
    val name: String? = null,
    val nickname: String? = null,
    val emoji: String? = null,
    val isFocusing: Boolean? = null,
    val accumulatedTimeMs: Long = 0L,
    val lastResumeTimeMs: Long? = null,
    val currentTaskTitle: String? = null,
    val todaysFocusRecords: List<FocusRecord>? = null,
    val isStopwatchMode: Boolean? = null,
    val lastUpdatedTimestamp: Long? = null,
    val lastButtonClicked: String? = null,
    val lastButtonClickedTimestamp: Long? = null,
    val focusStatus: String? = null,
    val currentTag: String? = null,
    val isGoogleUser: Boolean? = null,
    val email: String? = null,
    val status: String = "IDLE",
    val appVersion: String? = null,
    val forceApkUrl: String? = null,
    val currentLeaderDevice: String? = null,
    val lastModifiedTs: Long = 0L,
    val settingsLastUpdatedTs: Long? = null,
    val mode: String? = null,
    val currentTask: String? = null,
    val sessionId: String? = null,
    val timelineJson: String? = null,
    val timeline: Map<String, Any>? = null,
    val syncSettings: SyncSettingsData? = null,
    val devices: Map<String, DeviceStats>? = null,
    val profileLastUpdatedTs: Long? = null,
    val focusTimer: FocusTimerRemoteData? = null,
    val lastMutationId: String? = null,
    val commandDevice: String? = null
)

@JsonClass(generateAdapter = true)
data class SyncSettingsDataNested(
    val pomoDurationMinutes: Int? = null,
    val breakDurationMinutes: Int? = null,
    val starterDeviceId: String? = null
)

@JsonClass(generateAdapter = true)
data class FocusTimerRemoteData(
    val status: String = "IDLE",
    val mode: String? = null,
    val currentTask: String? = null,
    val currentTag: String? = null,
    val sessionId: String? = null,
    val timelineJson: String? = null,
    val timeline: Map<String, Any>? = null,
    val syncSettings: SyncSettingsDataNested? = null,
    val lastMutationId: String? = null,
    val commandDevice: String? = null
)

@JsonClass(generateAdapter = true)
data class UserRemoteJson(
    val password: String? = null,
    val name: String? = null,
    val nickname: String? = null,
    val emoji: String? = null,
    val isGoogleUser: Boolean? = null,
    val email: String? = null,
    val profileLastUpdatedTs: Long? = null,
    val lastModifiedTs: Long? = null,
    val timeline: Map<String, Any>? = null,
    val focusTimer: FocusTimerRemoteData? = null,
    val devices: Map<String, DeviceStats>? = null,
    val lastMutationId: String? = null,
    val commandDevice: String? = null
)

class UserRemoteAdapter {
    @ToJson
    fun toJson(user: UserRemote): UserRemoteJson {
        val statusLower = user.status.lowercase(java.util.Locale.US)
        val focusStatusLower = user.focusStatus?.lowercase(java.util.Locale.US) ?: ""
        
        val hasActiveSession = !user.sessionId.isNullOrBlank() || 
                (statusLower != "idle" && statusLower != "") || 
                (focusStatusLower != "idle" && focusStatusLower != "")
        
        val context = com.example.api.FirebaseClient.appContext
        val deviceId = context?.let { com.example.util.DeviceIdProvider.getDeviceId(it) }
        
        val todayStr = try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
            sdf.format(java.util.Date())
        } catch (e: Exception) {
            "2026-07-15"
        }

        val todayFocusMs = try {
            val completedTodaySeconds = com.example.util.FocusTimerManager.focusRecords.value.sumOf {
                com.example.util.FocusTimerManager.getOverlapSecondsForDate(it, todayStr)
            }
            
            val pendingReviewSeconds = com.example.util.FocusTimerManager.pendingFocusReview.value?.let {
                com.example.util.FocusTimerManager.getOverlapSecondsForDate(it, todayStr)
            } ?: 0
            
            val isTimerActive = com.example.util.FocusTimerManager.isTimerRunning.value
            val isSwActive = com.example.util.FocusTimerManager.isStopwatchActive.value
            val isFocusPhase = com.example.util.FocusTimerManager.isFocusPhase.value
            val cumSecs = (com.example.util.FocusTimerManager.accumulatedSessionTimeMs.value / 1000L).toInt()
            val swSecs = com.example.util.FocusTimerManager.stopwatchSeconds.value
            
            val activeSessionSeconds = if (isFocusPhase && com.example.util.FocusTimerManager.pendingFocusReview.value == null) {
                if (cumSecs > 0) cumSecs else if (swSecs > 0) swSecs else 0
            } else {
                0
            }
            
            (completedTodaySeconds + pendingReviewSeconds + activeSessionSeconds) * 1000L
        } catch (e: Exception) {
            0L
        }

        val past7DaysMs = try {
            com.example.util.FocusTimerManager.getFocusSecondsForDaysRange(7) * 1000L
        } catch (e: Exception) {
            0L
        }
        val past30DaysMs = try {
            com.example.util.FocusTimerManager.getFocusSecondsForDaysRange(30) * 1000L
        } catch (e: Exception) {
            0L
        }
        val allTimeMs = try {
            com.example.util.FocusTimerManager.getFocusSecondsForDaysRange(null) * 1000L
        } catch (e: Exception) {
            0L
        }

        val myDeviceName = android.os.Build.MODEL ?: "Android Device"
        val prefs = context?.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        val savedStatus = prefs?.getString("local_device_upload_status", "COMPLETED") ?: "COMPLETED"
        val lastSavedSessionTimestamp = prefs?.getLong("last_saved_session_timestamp", 0L) ?: 0L
        val isCooldownActive = (System.currentTimeMillis() - lastSavedSessionTimestamp) < 10000L
        val uploadStatus = if (isCooldownActive) "PENDING" else savedStatus
        
        val existingDevices = user.devices ?: emptyMap()
        var resolvedDeviceId = deviceId
        if (context != null && deviceId != null && !existingDevices.containsKey(deviceId)) {
            val matchingDeviceEntry = existingDevices.entries.find { it.value.deviceName == myDeviceName }
            if (matchingDeviceEntry != null) {
                val existingDeviceId = matchingDeviceEntry.key
                android.util.Log.i("FirebaseApi", "Device model matches existing device in Firebase (toJson). Reusing existing ID: $existingDeviceId (was $deviceId)")
                com.example.util.DeviceIdProvider.forceSetDeviceId(context, existingDeviceId)
                resolvedDeviceId = existingDeviceId
            }
        }

        val myDeviceStats = DeviceStats(
            deviceName = myDeviceName,
            todayFocusMs = todayFocusMs,
            uploadStatus = uploadStatus,
            lastUpdateDate = todayStr,
            past7DaysFocusMs = past7DaysMs,
            past30DaysFocusMs = past30DaysMs,
            allTimeFocusMs = allTimeMs
        )
        
        val mergedDevices = existingDevices.toMutableMap()
        if (resolvedDeviceId != null) {
            mergedDevices[resolvedDeviceId] = myDeviceStats
        }
        
        val profileTs = user.profileLastUpdatedTs ?: if (!user.name.isNullOrEmpty() || !user.nickname.isNullOrEmpty() || !user.emoji.isNullOrEmpty()) {
            System.currentTimeMillis()
        } else {
            null
        }

        val parsedTimelineMap = convertTimelineJsonToMap(user.timelineJson)

        val timerData = if (hasActiveSession) {
            val resolvedStatus = when {
                statusLower == "paused" || focusStatusLower == "paused" -> "PAUSED"
                statusLower == "breaking" || statusLower == "break" || focusStatusLower == "break" -> "BREAKING"
                statusLower == "relaxing" || focusStatusLower == "relaxing" -> "RELAXING"
                else -> "FOCUSING"
            }
            FocusTimerRemoteData(
                status = resolvedStatus,
                mode = user.mode ?: "POMODORO",
                currentTask = user.currentTask ?: user.currentTaskTitle ?: "General Focus",
                currentTag = user.currentTag ?: "Study",
                sessionId = if (!user.sessionId.isNullOrBlank()) user.sessionId else "sess_${System.currentTimeMillis()}",
                timelineJson = user.timelineJson ?: "[]",
                timeline = parsedTimelineMap,
                syncSettings = SyncSettingsDataNested(
                    pomoDurationMinutes = user.syncSettings?.focusDurationMins ?: 25,
                    breakDurationMinutes = user.syncSettings?.breakDurationMins ?: 5,
                    starterDeviceId = deviceId ?: "APK_ROOM_unknown"
                ),
                lastMutationId = user.lastMutationId,
                commandDevice = user.commandDevice ?: user.focusTimer?.commandDevice
            )
        } else if (user.lastMutationId != null) {
            FocusTimerRemoteData(
                status = "IDLE",
                timelineJson = user.timelineJson ?: "[]",
                timeline = parsedTimelineMap,
                lastMutationId = user.lastMutationId,
                commandDevice = user.commandDevice ?: user.focusTimer?.commandDevice
            )
        } else {
            null
        }

        return UserRemoteJson(
            password = null,
            name = null,
            nickname = null,
            emoji = null,
            isGoogleUser = null,
            email = null,
            profileLastUpdatedTs = profileTs,
            lastModifiedTs = null,
            timeline = parsedTimelineMap,
            focusTimer = timerData,
            devices = if (mergedDevices.isNotEmpty()) mergedDevices else null,
            lastMutationId = null,
            commandDevice = user.commandDevice ?: user.focusTimer?.commandDevice
        )
    }

    private fun convertTimelineJsonToMap(timelineJson: String?): Map<String, Any>? {
        if (timelineJson.isNullOrBlank()) return null
        return try {
            val array = org.json.JSONArray(timelineJson)
            val map = mutableMapOf<String, Any>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.optString("id", "event_$i")
                val eventMap = mutableMapOf<String, Any>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = obj.get(key)
                    if (value is org.json.JSONObject) {
                        val nestedMap = mutableMapOf<String, Any>()
                        val nestedKeys = value.keys()
                        while (nestedKeys.hasNext()) {
                            val nKey = nestedKeys.next()
                            nestedMap[nKey] = value.get(nKey)
                        }
                        eventMap[key] = nestedMap
                    } else {
                        eventMap[key] = value
                    }
                }
                map[id] = eventMap
            }
            if (map.isEmpty()) null else map
        } catch (e: Exception) {
            null
        }
    }

    private fun convertTimelineMapToJsonString(timeline: Map<String, Any>?): String? {
        if (timeline == null) return null
        return try {
            val array = org.json.JSONArray()
            val eventsList = mutableListOf<org.json.JSONObject>()
            for (entry in timeline.entries) {
                val value = entry.value
                if (value is Map<*, *>) {
                    val eventObj = org.json.JSONObject()
                    for (prop in value.entries) {
                        eventObj.put(prop.key.toString(), prop.value)
                    }
                    if (eventObj.has("id")) {
                        eventsList.add(eventObj)
                    }
                }
            }
            eventsList.sortBy { it.optLong("tsMs", 0L) }
            for (event in eventsList) {
                array.put(event)
            }
            array.toString()
        } catch (e: Exception) {
            null
        }
    }

    @FromJson
    fun fromJson(json: UserRemoteJson): UserRemote {
        val timer = json.focusTimer
        val isFocus = timer?.status == "FOCUSING"
        val resolvedTimelineJson = timer?.timelineJson 
            ?: convertTimelineMapToJsonString(timer?.timeline ?: json.timeline)
            ?: "[]"
        
        return UserRemote(
            password = json.password ?: "",
            name = json.name,
            nickname = json.nickname,
            emoji = json.emoji,
            isGoogleUser = json.isGoogleUser,
            email = json.email,
            profileLastUpdatedTs = json.profileLastUpdatedTs,
            lastModifiedTs = json.lastModifiedTs ?: 0L,
            focusTimer = timer?.copy(timelineJson = resolvedTimelineJson),
            devices = json.devices,
            
            isFocusing = isFocus,
            status = timer?.status ?: "IDLE",
            mode = timer?.mode,
            currentTask = timer?.currentTask,
            currentTaskTitle = timer?.currentTask,
            currentTag = timer?.currentTag,
            sessionId = timer?.sessionId,
            timelineJson = resolvedTimelineJson,
            syncSettings = timer?.syncSettings?.let {
                SyncSettingsData(
                    syncEnabled = true,
                    autoStartBreak = null,
                    autoStartPomo = null,
                    focusDurationMins = it.pomoDurationMinutes,
                    breakDurationMins = it.breakDurationMinutes,
                    longBreakDurationMins = null
                )
            },
            focusStatus = timer?.status?.lowercase(java.util.Locale.US) ?: "idle",
            lastMutationId = json.lastMutationId ?: timer?.lastMutationId,
            commandDevice = json.commandDevice ?: timer?.commandDevice
        )
    }
}

@JsonClass(generateAdapter = true)
data class BellSignal(
    val senderUsername: String = "",
    val senderDisplayName: String = "",
    val timestamp: Long = 0L,
    val isProcessed: Boolean = false
)

@JsonClass(generateAdapter = true)
data class PublicPresence(
    val status: String? = "OFFLINE",
    val subject: String? = "General Study",
    val todaySavedFocusMs: Long? = 0L,
    val todaySavedFormatted: String? = "00:00:00",
    val lastStartTimestampMs: Long? = 0L,
    val lastUpdatedFormatted: String? = "",
    val online: Boolean? = false
)

interface FirebaseApi {
    @GET("users.json")
    suspend fun getUsers(): retrofit2.Response<Map<String, UserRemote>?>

    @GET("public_presence.json")
    suspend fun getPublicPresenceList(): retrofit2.Response<Map<String, PublicPresence>?>

    @GET("public_presence/{username}.json")
    suspend fun getPublicPresence(
        @Path("username") username: String
    ): retrofit2.Response<PublicPresence?>

    @GET("users/{username}/active_session.json")
    suspend fun getActiveSession(@Path("username") username: String): Response<ActiveSessionRemote>

    @PUT("users/{username}/active_session.json")
    suspend fun putActiveSession(@Path("username") username: String, @Body session: ActiveSessionRemote): Response<ActiveSessionRemote>

    @PUT("public_presence/{username}.json")
    suspend fun putPublicPresence(@Path("username") username: String, @Body presence: PublicPresence): Response<PublicPresence>

    @GET("users/{username}.json")
    suspend fun getUser(
        @Path("username") username: String
    ): retrofit2.Response<UserRemote?>

    @PUT("users/{username}.json")
    suspend fun putUser(
        @Path("username") username: String,
        @Body user: UserRemote
    ): UserRemote

    @DELETE("users/{username}.json")
    suspend fun deleteUser(
        @Path("username") username: String
    ): retrofit2.Response<Unit>

    @GET("bells/{username}.json")
    suspend fun getBellSignal(
        @Path("username") username: String
    ): retrofit2.Response<BellSignal?>

    @PUT("bells/{username}.json")
    suspend fun putBellSignal(@Path("username") username: String, @Body signal: BellSignal?): Response<Unit>

    @GET("requests/{username}.json")
    suspend fun getPeerRequests(
        @Path("username") username: String
    ): retrofit2.Response<Map<String, Boolean>?>

    @PUT("requests/{username}/{requester}.json")
    suspend fun putPeerRequest(
        @Path("username") username: String,
        @Path("requester") requester: String,
        @Body request: Boolean
    ): Boolean

    @DELETE("requests/{username}/{requester}.json")
    suspend fun deletePeerRequest(
        @Path("username") username: String,
        @Path("requester") requester: String
    ): retrofit2.Response<Unit>

    @GET("transfer/{requester}/{provider}.json")
    suspend fun getTransferredData(
        @Path("requester") requester: String,
        @Path("provider") provider: String
    ): retrofit2.Response<List<FocusRecord>?>

    @PUT("transfer/{requester}/{provider}.json")
    suspend fun putTransferredData(
        @Path("requester") requester: String,
        @Path("provider") provider: String,
        @Body records: List<FocusRecord>?
    ): List<FocusRecord>?

    @DELETE("transfer/{requester}/{provider}.json")
    suspend fun deleteTransferredData(
        @Path("requester") requester: String,
        @Path("provider") provider: String
    ): retrofit2.Response<Unit>

    @DELETE("users/{username}/focusTimer.json")
    suspend fun deleteFocusTimer(
        @Path("username") username: String
    ): retrofit2.Response<Unit>
}

object FirebaseClient {
    private val moshi = Moshi.Builder()
        .add(UserRemoteAdapter())
        .add(KotlinJsonAdapterFactory())
        .build()

    private var cachedApi: FirebaseApi? = null
    private var cachedUrl: String? = null

    @Volatile
    private var appContextRef: java.lang.ref.WeakReference<android.content.Context>? = null

    var appContext: android.content.Context?
        get() = appContextRef?.get()
        set(value) {
            appContextRef = value?.let { java.lang.ref.WeakReference(it.applicationContext) }
            value?.let { setupServerTimeOffsetListener(it) }
        }

    fun ensureFirebaseInitialized(context: android.content.Context) {
        try {
            com.google.firebase.FirebaseApp.getInstance()
        } catch (e: IllegalStateException) {
            try {
                val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
                val options = com.google.firebase.FirebaseOptions.Builder()
                    .setApplicationId("1:432934819080:android:919f6a7b8f1a2a56bcc8bd")
                    .setApiKey("AIzaSyAzHCPmTOmkFV3i7-TJ7E4GMBiA9NIIn3I")
                    .setDatabaseUrl(url)
                    .setProjectId("lifeosca")
                    .build()
                com.google.firebase.FirebaseApp.initializeApp(context.applicationContext, options)
                android.util.Log.i("FirebaseClient", "Successfully initialized custom FirebaseApp programmatically")
            } catch (initEx: Exception) {
                android.util.Log.e("FirebaseClient", "Failed to initialize FirebaseApp programmatically", initEx)
            }
        }
    }

    @Volatile
    private var isOffsetListenerAttached = false

    private fun setupServerTimeOffsetListener(context: android.content.Context) {
        if (isOffsetListenerAttached) return
        ensureFirebaseInitialized(context)
        isOffsetListenerAttached = true
        try {
            val url = com.example.api.FirebaseConfig.getDatabaseUrl(context.applicationContext)
            if (url.isNotEmpty()) {
                val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
                val offsetRef = database.getReference(".info/serverTimeOffset")
                offsetRef.addValueEventListener(object : com.google.firebase.database.ValueEventListener {
                    override fun onDataChange(snapshot: com.google.firebase.database.DataSnapshot) {
                        val offset = snapshot.getValue(Long::class.java) ?: 0L
                        com.example.util.TimeEngine.serverTimeOffsetMs = offset
                        
                        val prefs = context.applicationContext.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
                        prefs.edit().putLong("firebase_server_time_offset", offset).apply()
                        android.util.Log.d("FirebaseClient", "Firebase serverTimeOffset updated: $offset")
                    }

                    override fun onCancelled(error: com.google.firebase.database.DatabaseError) {
                        android.util.Log.e("FirebaseClient", "Firebase offset listener cancelled", error.toException())
                    }
                })
            }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseClient", "Failed to attach serverTimeOffset listener", e)
        }
    }

    fun triggerSettingsUpdated(context: android.content.Context, username: String) {
        if (username.isBlank()) return
        try {
            val url = com.example.api.FirebaseConfig.getDatabaseUrl(context)
            val database = com.google.firebase.database.FirebaseDatabase.getInstance(url)
            database.getReference("users")
                .child(username)
                .child("settingsLastUpdatedTs")
                .setValue(com.google.firebase.database.ServerValue.TIMESTAMP)
                .addOnSuccessListener {
                    android.util.Log.d("FirebaseClient", "Atomic ping: settingsLastUpdatedTs updated in RTDB.")
                }
        } catch (e: Exception) {
            android.util.Log.e("FirebaseClient", "Failed to update settingsLastUpdatedTs in RTDB", e)
        }
    }

    val api: FirebaseApi
        get() {
            val ctx = appContext
            var baseUrl = if (ctx != null) FirebaseConfig.getDatabaseUrl(ctx) else activeUrl
            baseUrl = baseUrl.trim()
            if (!baseUrl.endsWith("/")) {
                baseUrl += "/"
            }
            synchronized(this) {
                if (cachedApi != null && cachedUrl == baseUrl) {
                    return cachedApi!!
                }
                try {
                    val retrofit = Retrofit.Builder()
                        .baseUrl(baseUrl)
                        .addConverterFactory(MoshiConverterFactory.create(moshi))
                        .build()
                    val realApi = retrofit.create(FirebaseApi::class.java)
                    val interceptingApi = InterceptingFirebaseApi(realApi) { appContext }
                    cachedApi = interceptingApi
                    cachedUrl = baseUrl
                    return interceptingApi
                } catch (e: Exception) {
                    android.util.Log.e("FirebaseClient", "Failed to build Retrofit API for $baseUrl, falling back to Stub", e)
                    return StubFirebaseApi()
                }
            }
        }

    @Volatile
    var activeUrl: String = if (FirebaseConfig.DATABASE_URL.endsWith("/")) FirebaseConfig.DATABASE_URL else "${FirebaseConfig.DATABASE_URL}/"
        set(value) {
            val trimmed = value.trim()
            val sanitized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            field = sanitized
        }
}

class StubFirebaseApi : FirebaseApi {
    override suspend fun getActiveSession(username: String): Response<ActiveSessionRemote> = Response.success(ActiveSessionRemote())
    override suspend fun putActiveSession(username: String, session: ActiveSessionRemote): Response<ActiveSessionRemote> = Response.success(session)
    override suspend fun getPublicPresenceList(): retrofit2.Response<Map<String, PublicPresence>?> = retrofit2.Response.success(emptyMap())
    override suspend fun getPublicPresence(username: String): retrofit2.Response<PublicPresence?> = retrofit2.Response.success(null)
    override suspend fun putPublicPresence(username: String, presence: PublicPresence): Response<PublicPresence> = Response.success(presence)

    override suspend fun getUsers(): retrofit2.Response<Map<String, UserRemote>?> = retrofit2.Response.success(emptyMap())
    override suspend fun getUser(username: String): retrofit2.Response<UserRemote?> = retrofit2.Response.success(null)
    override suspend fun putUser(username: String, user: UserRemote): UserRemote = user
    override suspend fun deleteUser(username: String): retrofit2.Response<Unit> = retrofit2.Response.success(Unit)
    override suspend fun getBellSignal(username: String): retrofit2.Response<BellSignal?> = retrofit2.Response.success(null)
    override suspend fun putBellSignal(username: String, signal: BellSignal?): Response<Unit> = Response.success(Unit)
    override suspend fun getPeerRequests(username: String): retrofit2.Response<Map<String, Boolean>?> = retrofit2.Response.success(null)
    override suspend fun putPeerRequest(username: String, requester: String, request: Boolean): Boolean = true
    override suspend fun deletePeerRequest(username: String, requester: String): retrofit2.Response<Unit> = retrofit2.Response.success(Unit)
    override suspend fun getTransferredData(requester: String, provider: String): retrofit2.Response<List<FocusRecord>?> = retrofit2.Response.success(null)
    override suspend fun putTransferredData(requester: String, provider: String, records: List<FocusRecord>?): List<FocusRecord>? = records
    override suspend fun deleteTransferredData(requester: String, provider: String): retrofit2.Response<Unit> = retrofit2.Response.success(Unit)
    override suspend fun deleteFocusTimer(username: String): retrofit2.Response<Unit> = retrofit2.Response.success(Unit)
}

class InterceptingFirebaseApi(
    private val delegate: FirebaseApi,
    private val contextProvider: () -> android.content.Context?
) : FirebaseApi {

    override suspend fun getActiveSession(username: String): Response<ActiveSessionRemote> {
        if (isTester() || username == "tester_mode_user") {
            return Response.success(ActiveSessionRemote())
        }
        return delegate.getActiveSession(username)
    }

    override suspend fun putActiveSession(username: String, session: ActiveSessionRemote): Response<ActiveSessionRemote> {
        if (isTester() || username == "tester_mode_user") {
            return Response.success(session)
        }
        return delegate.putActiveSession(username, session)
    }

    override suspend fun getPublicPresenceList(): retrofit2.Response<Map<String, PublicPresence>?> {
        return delegate.getPublicPresenceList()
    }

    override suspend fun getPublicPresence(username: String): retrofit2.Response<PublicPresence?> {
        return delegate.getPublicPresence(username)
    }

    override suspend fun putPublicPresence(username: String, presence: PublicPresence): Response<PublicPresence> {
        if (isTester() || username == "tester_mode_user") {
            return Response.success(presence)
        }
        return delegate.putPublicPresence(username, presence)
    }

    private fun isTester(): Boolean {
        val ctx = contextProvider() ?: return false
        val prefs = ctx.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        return prefs.getBoolean("is_tester_mode", false)
    }

    override suspend fun getUsers(): retrofit2.Response<Map<String, UserRemote>?> {
        return delegate.getUsers()
    }

    override suspend fun getUser(username: String): retrofit2.Response<UserRemote?> {
        if (isTester() || username == "tester_mode_user") {
            return retrofit2.Response.success(UserRemote(password = "tester"))
        }
        val response = delegate.getUser(username)
        val user = response.body()
        if (user != null) {
            val ctx = contextProvider()
            val myDeviceName = android.os.Build.MODEL ?: "Android Device"
            val deviceId = ctx?.let { com.example.util.DeviceIdProvider.getDeviceId(it) }
            val existingDevices = user.devices ?: emptyMap()
            if (ctx != null && deviceId != null && !existingDevices.containsKey(deviceId)) {
                // Check if any existing device has the same model name
                val matchingDeviceEntry = existingDevices.entries.find { it.value.deviceName == myDeviceName }
                if (matchingDeviceEntry != null) {
                    val existingDeviceId = matchingDeviceEntry.key
                    android.util.Log.i("FirebaseApi", "Device model matches existing device in Firebase (getUser). Reusing existing ID: $existingDeviceId (was $deviceId)")
                    com.example.util.DeviceIdProvider.forceSetDeviceId(ctx, existingDeviceId)
                }
            }
        }
        return response
    }

    private fun getAppVersionString(): String {
        val ctx = contextProvider() ?: return "Unknown"
        return try {
            val packageInfo = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            packageInfo.versionName ?: "Unknown"
        } catch (e: Exception) {
            "Unknown"
        }
    }

    override suspend fun putUser(username: String, user: UserRemote): UserRemote {
        if (isTester() || username == "tester_mode_user") {
            // Intercept and bypass
            android.util.Log.d("InterceptingFirebase", "Bypassing putUser for username: $username in Tester Mode")
            return user
        }
        
        val rootStatus = user.status
        val rootMode = user.mode
        val rootTask = user.currentTask ?: user.currentTaskTitle
        val rootTag = user.currentTag
        val rootSessionId = user.sessionId
        val rootTimelineJson = user.timelineJson
        val rootLastMutationId = user.lastMutationId

        // Dynamically align the nested focusTimer field to prevent state drifts/stale overwrites
        val alignedFocusTimer = if (rootStatus == "IDLE" && rootSessionId == null) {
            FocusTimerRemoteData(
                status = "IDLE",
                lastMutationId = rootLastMutationId
            )
        } else {
            val nestedSettings = user.syncSettings?.let {
                SyncSettingsDataNested(
                    pomoDurationMinutes = it.focusDurationMins,
                    breakDurationMinutes = it.breakDurationMins
                )
            } ?: user.focusTimer?.syncSettings

            FocusTimerRemoteData(
                status = rootStatus,
                mode = rootMode,
                currentTask = rootTask,
                currentTag = rootTag,
                sessionId = rootSessionId,
                timelineJson = rootTimelineJson,
                syncSettings = nestedSettings,
                lastMutationId = rootLastMutationId
            )
        }

        val alignedUser = user.copy(
            appVersion = getAppVersionString(),
            focusTimer = alignedFocusTimer
        )
        return delegate.putUser(username, alignedUser)
    }

    override suspend fun deleteUser(username: String): retrofit2.Response<Unit> {
        if (isTester() || username == "tester_mode_user") {
            android.util.Log.d("InterceptingFirebase", "Bypassing deleteUser for username: $username in Tester Mode")
            return retrofit2.Response.success(Unit)
        }
        return delegate.deleteUser(username)
    }

    override suspend fun getBellSignal(username: String): retrofit2.Response<BellSignal?> {
        if (isTester() || username == "tester_mode_user") {
            return retrofit2.Response.success(null)
        }
        return delegate.getBellSignal(username)
    }

    override suspend fun putBellSignal(username: String, signal: BellSignal?): Response<Unit> {
        if (isTester() || username == "tester_mode_user") {
            android.util.Log.d("InterceptingFirebase", "Bypassing putBellSignal for username: $username in Tester Mode")
            return Response.success(Unit)
        }
        return delegate.putBellSignal(username, signal)
    }

    override suspend fun getPeerRequests(username: String): retrofit2.Response<Map<String, Boolean>?> {
        if (isTester() || username == "tester_mode_user") {
            return retrofit2.Response.success(null)
        }
        return delegate.getPeerRequests(username)
    }

    override suspend fun putPeerRequest(username: String, requester: String, request: Boolean): Boolean {
        if (isTester() || username == "tester_mode_user" || requester == "tester_mode_user") {
            android.util.Log.d("InterceptingFirebase", "Bypassing putPeerRequest in Tester Mode")
            return true
        }
        return delegate.putPeerRequest(username, requester, request)
    }

    override suspend fun deletePeerRequest(username: String, requester: String): retrofit2.Response<Unit> {
        if (isTester() || username == "tester_mode_user" || requester == "tester_mode_user") {
            android.util.Log.d("InterceptingFirebase", "Bypassing deletePeerRequest in Tester Mode")
            return retrofit2.Response.success(Unit)
        }
        return delegate.deletePeerRequest(username, requester)
    }

    override suspend fun getTransferredData(requester: String, provider: String): retrofit2.Response<List<FocusRecord>?> {
        return delegate.getTransferredData(requester, provider)
    }

    override suspend fun putTransferredData(requester: String, provider: String, records: List<FocusRecord>?): List<FocusRecord>? {
        if (isTester() || requester == "tester_mode_user" || provider == "tester_mode_user") {
            android.util.Log.d("InterceptingFirebase", "Bypassing putTransferredData in Tester Mode")
            return records
        }
        return delegate.putTransferredData(requester, provider, records)
    }

    override suspend fun deleteTransferredData(requester: String, provider: String): retrofit2.Response<Unit> {
        if (isTester() || requester == "tester_mode_user" || provider == "tester_mode_user") {
            android.util.Log.d("InterceptingFirebase", "Bypassing deleteTransferredData in Tester Mode")
            return retrofit2.Response.success(Unit)
        }
        return delegate.deleteTransferredData(requester, provider)
    }

    override suspend fun deleteFocusTimer(username: String): retrofit2.Response<Unit> {
        if (isTester() || username == "tester_mode_user") {
            android.util.Log.d("InterceptingFirebase", "Bypassing deleteFocusTimer in Tester Mode")
            return retrofit2.Response.success(Unit)
        }
        return delegate.deleteFocusTimer(username)
    }
}
