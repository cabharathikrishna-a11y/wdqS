package com.example.util

import android.os.SystemClock

object StableTime {
    @Volatile
    private var baseSystemTime: Long = com.example.util.TimeEngine.getUniversalTimeMs()
    @Volatile
    private var baseElapsedRealtime: Long = SystemClock.elapsedRealtime()

    fun init() {
        baseSystemTime = com.example.util.TimeEngine.getUniversalTimeMs()
        baseElapsedRealtime = SystemClock.elapsedRealtime()
    }

    fun currentTimeMillis(): Long {
        return baseSystemTime + (SystemClock.elapsedRealtime() - baseElapsedRealtime)
    }
}
