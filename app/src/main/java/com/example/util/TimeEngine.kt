package com.example.util

import android.content.Context
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimeEngine {
    @Volatile
    var serverTimeOffsetMs: Long = 0L

    fun initializeNtp(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        serverTimeOffsetMs = try {
            prefs.getLong("firebase_server_time_offset", 0L)
        } catch (e: ClassCastException) {
            try {
                val offsetInt = prefs.getInt("firebase_server_time_offset", 0)
                prefs.edit().putLong("firebase_server_time_offset", offsetInt.toLong()).apply()
                offsetInt.toLong()
            } catch (ex: Exception) {
                0L
            }
        }
        com.example.util.StableTime.init(serverTimeOffsetMs)
        android.util.Log.d("TimeEngine", "NTP initialized from cache: $serverTimeOffsetMs")
        
        try {
            val url = com.example.api.FirebaseConfig.getDatabaseUrl(context.applicationContext)
            if (url.isNotEmpty()) {
                val database = FirebaseDatabase.getInstance(url)
                val offsetRef = database.getReference(".info/serverTimeOffset")
                offsetRef.addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val offset = snapshot.getValue(Long::class.java) ?: 0L
                        serverTimeOffsetMs = offset
                        prefs.edit().putLong("firebase_server_time_offset", offset).apply()
                        com.example.util.StableTime.init(offset)
                        android.util.Log.d("TimeEngine", "NTP serverTimeOffsetMs updated: $serverTimeOffsetMs")
                    }

                    override fun onCancelled(error: DatabaseError) {
                        android.util.Log.e("TimeEngine", "NTP offset listener cancelled", error.toException())
                    }
                })
            }
        } catch (e: Exception) {
            android.util.Log.e("TimeEngine", "Failed to initialize NTP", e)
        }
    }

    fun getUniversalTimeMs(): Long {
        return com.example.util.StableTime.currentTimeMillis()
    }

    /**
     * 1. DURATION FORMATTER: Converts raw integer milliseconds into HH:MM:SS
     * Used for: UI Countdown Timer, Base Focus Time, Break Duration
     * Example: 5415000 ms -> "01:30:15"
     */
    fun formatDuration(ms: Long): String {
        if (ms <= 0) return "00:00:00"
        
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    /**
     * 2. TIMESTAMP FORMATTER: Converts a Unix Epoch timestamp into HH:MM:SS:MS
     * Used for: Event Logs, Start/End Timestamps, Lamport Audit Trail
     * Example: Date.now() -> "19:02:39:450"
     */
    fun formatTimestamp(timestampMs: Long): String {
        if (timestampMs <= 0) return "00:00:00:000"
        
        val date = Date(timestampMs)
        val sdf = SimpleDateFormat("HH:mm:ss:SSS", Locale.US)
        return sdf.format(date)
    }

    /**
     * LIVE DELTA CALCULATOR: Runs every 100ms in your UI loop
     * Computes exact elapsed time without modifying the saved database base.
     */
    fun calculateLiveElapsedMs(baseFocusMs: Long, lastEventTsMs: Long, status: String): Long {
        if (status != "FOCUSING" || lastEventTsMs <= 0) {
            return baseFocusMs // Clock is frozen (Paused or Idle)
        }
        val runningDelta = getUniversalTimeMs() - lastEventTsMs
        return baseFocusMs + runningDelta
    }

    data class Event(val type: String, val timestampMs: Long)

    fun calculateElapsedTime(timelineJson: String?, currentUniversalTimeMs: Long = getUniversalTimeMs()): Long {
        if (timelineJson.isNullOrBlank()) return 0L
        try {
            val events = mutableListOf<Event>()
            val jsonArray = org.json.JSONArray(timelineJson)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val type = obj.optString("event", "")
                val ts = obj.optLong("tsMs", 0L)
                if (type.isNotEmpty() && ts > 0L) {
                    events.add(Event(type, ts))
                }
            }
            
            // Sort events chronologically
            events.sortBy { it.timestampMs }
            
            var totalElapsedMs = 0L
            var activeStartTs: Long? = null
            
            for (event in events) {
                when (event.type.lowercase(Locale.US)) {
                    "start", "resume" -> {
                        if (activeStartTs == null) {
                            activeStartTs = event.timestampMs
                        }
                    }
                    "pause" -> {
                        if (activeStartTs != null) {
                            totalElapsedMs += (event.timestampMs - activeStartTs)
                            activeStartTs = null
                        }
                    }
                }
            }
            
            // If the last interval was never closed, add the live delta
            if (activeStartTs != null && currentUniversalTimeMs > activeStartTs) {
                totalElapsedMs += (currentUniversalTimeMs - activeStartTs)
            }
            
            return totalElapsedMs
        } catch (e: Exception) {
            android.util.Log.e("TimeEngine", "Error calculating elapsed time from timelineJson", e)
            return 0L
        }
    }

    /**
     * Get the epoch millisecond of midnight today.
     */
    fun getStartOfDayMs(): Long {
        val calendar = java.util.Calendar.getInstance()
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
        calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    /**
     * Standardize time conversion by rounding seconds to the nearest minute.
     * Example: 24 min 30s -> 25 min; 24 min 29s -> 24 min
     */
    fun roundSecondsToMinutes(seconds: Int): Int {
        return if (seconds > 0) maxOf(1, (seconds + 30) / 60) else 0
    }
}
