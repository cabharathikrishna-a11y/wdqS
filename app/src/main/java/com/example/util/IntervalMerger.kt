package com.example.util

import com.example.data.LocalHistoryVault
import com.example.ui.FocusRecord
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object IntervalMerger {

    data class MergeResult(
        val merged: List<LocalHistoryVault>,
        val trueTotalMs: Long
    )

    data class FocusRecordMergeResult(
        val merged: List<FocusRecord>,
        val trueTotalMs: Long
    )

    /**
     * Robust helper to parse date and time strings into Unix epoch milliseconds.
     */
    fun parseTimeToMillis(dateStr: String, timeStr: String): Long {
        if (timeStr.isBlank()) return 0L
        val cleanDate = if (dateStr.isBlank()) {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        } else {
            dateStr.trim()
        }
        val cleanTime = timeStr.trim().uppercase()

        val formats = listOf(
            "yyyy-MM-dd hh:mm:ss a",
            "yyyy-MM-dd h:mm:ss a",
            "yyyy-MM-dd hh:mm a",
            "yyyy-MM-dd h:mm a",
            "yyyy-MM-dd HH:mm:ss:SSS",
            "yyyy-MM-dd HH:mm:ss.SSS",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm"
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getDefault()
                val date = sdf.parse("$cleanDate $cleanTime")
                if (date != null) return date.time
            } catch (e: Exception) {
                // Ignore and try next
            }
            try {
                val sdf = SimpleDateFormat(pattern, Locale.getDefault())
                sdf.timeZone = TimeZone.getDefault()
                val date = sdf.parse("$cleanDate $cleanTime")
                if (date != null) return date.time
            } catch (e: Exception) {
                // Ignore and try next
            }
        }

        // Try raw millisecond timestamp
        timeStr.toLongOrNull()?.let {
            if (it > 1000000000000L) return it
        }

        return 0L
    }

    private fun formatToAmPm(timestampMs: Long): String {
        val sdf = SimpleDateFormat("hh:mm:ss a", Locale.US)
        return sdf.format(Date(timestampMs))
    }

    /**
     * LEETCODE 56: INTERVAL MERGER FOR STUDY SESSIONS (LocalHistoryVault)
     * Takes a list of raw session blocks and collapses overlapping timestamps.
     */
    fun mergeOverlappingStudyIntervals(blocks: List<LocalHistoryVault>): MergeResult {
        if (blocks.isEmpty()) return MergeResult(emptyList(), 0L)

        // 1. Sort blocks chronologically by start time
        val sorted = blocks.sortedBy { it.start_time_ms }
        val merged = mutableListOf<LocalHistoryVault>()
        merged.add(sorted[0].copy())

        // 2. Iterate and merge overlapping time spans
        for (i in 1 until sorted.size) {
            val current = sorted[i]
            val lastMerged = merged[merged.size - 1]

            // Calculate the overlap duration
            val overlapMs = minOf(lastMerged.end_time_ms, current.end_time_ms) - current.start_time_ms

            // Check if overlap exists (overlapMs >= 0)
            if (overlapMs >= 0L) {
                // Overlap detected! Merge them.
                val newStartTimeMs = minOf(lastMerged.start_time_ms, current.start_time_ms)
                val newEndTimeMs = maxOf(lastMerged.end_time_ms, current.end_time_ms)
                val newTotalFocusMs = newEndTimeMs - newStartTimeMs
                
                merged[merged.size - 1] = lastMerged.copy(
                    start_time_ms = newStartTimeMs,
                    end_time_ms = newEndTimeMs,
                    total_focus_ms = newTotalFocusMs,
                    duration_formatted = TimeEngine.formatDuration(newTotalFocusMs),
                    start_time_formatted = TimeEngine.formatTimestamp(newStartTimeMs),
                    end_time_formatted = TimeEngine.formatTimestamp(newEndTimeMs)
                )
                Log.d("IntervalMerger", "Merged overlapping local intervals: ${lastMerged.record_id} and ${current.record_id}")
            } else {
                // No overlap, push as a distinct study interval
                merged.add(current.copy())
            }
        }

        // 3. Calculate true physical milliseconds studied
        var trueTotalMs = 0L
        for (span in merged) {
            trueTotalMs += (span.end_time_ms - span.start_time_ms)
        }

        return MergeResult(merged, trueTotalMs)
    }

    /**
     * LEETCODE 56: INTERVAL MERGER FOR FOCUS RECORDS (FocusRecord Remote sync)
     * Helper to clean up duplicates / overlaps on the remote sync node.
     */
    fun mergeOverlappingFocusRecords(records: List<FocusRecord>): FocusRecordMergeResult {
        if (records.isEmpty()) return FocusRecordMergeResult(emptyList(), 0L)

        // Helper to extract timestamps
        class HelperInterval(val record: FocusRecord, var startMs: Long, var endMs: Long)

        val helperIntervals = records.map { rec ->
            var startMs = rec.id.substringAfter("sess_").toLongOrNull() ?: 0L
            if (startMs <= 0L) {
                startMs = parseTimeToMillis(rec.dateString, rec.startTime)
            }
            if (startMs <= 0L) {
                startMs = System.currentTimeMillis() - rec.durationSeconds * 1000L
            }

            var endMs = parseTimeToMillis(rec.dateString, rec.endTime)
            if (endMs <= startMs) {
                endMs = startMs + (rec.durationSeconds * 1000L)
            }
            HelperInterval(rec, startMs, endMs)
        }

        // Sort chronologically
        val sorted = helperIntervals.sortedBy { it.startMs }
        val mergedHelpers = mutableListOf<HelperInterval>()
        mergedHelpers.add(sorted[0])

        for (i in 1 until sorted.size) {
            val current = sorted[i]
            val lastMerged = mergedHelpers[mergedHelpers.size - 1]

            val overlapMs = minOf(lastMerged.endMs, current.endMs) - current.startMs

            if (overlapMs >= 0L) {
                // Overlap! Combine them using minOf for start and maxOf for end (standard union)
                lastMerged.startMs = minOf(lastMerged.startMs, current.startMs)
                lastMerged.endMs = maxOf(lastMerged.endMs, current.endMs)
            } else {
                mergedHelpers.add(current)
            }
        }

        // Convert back to FocusRecords
        val mergedRecords = mergedHelpers.map { helper ->
            val finalDurationSecs = ((helper.endMs - helper.startMs) / 1000L).toInt()
            val finalDurationMins = finalDurationSecs / 60
            helper.record.copy(
                durationSeconds = finalDurationSecs,
                durationMinutes = finalDurationMins,
                startTime = formatToAmPm(helper.startMs),
                endTime = formatToAmPm(helper.endMs)
            )
        }

        var trueTotalMs = 0L
        for (helper in mergedHelpers) {
            trueTotalMs += (helper.endMs - helper.startMs)
        }

        return FocusRecordMergeResult(mergedRecords, trueTotalMs)
    }
}
