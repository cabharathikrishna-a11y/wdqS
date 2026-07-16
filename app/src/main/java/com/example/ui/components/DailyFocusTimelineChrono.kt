package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.FocusRecord
import com.example.ui.theme.WaterBlue

@Composable
fun DailyFocusTimelineChrono(
    focusRecords: List<FocusRecord>,
    selectedDateStr: String,
    modifier: Modifier = Modifier
) {
    val systemTodayStr = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date()) }
    val todayRecords = remember(focusRecords, selectedDateStr) {
        focusRecords.filter { it.dateString == selectedDateStr || (it.dateString.isEmpty() && selectedDateStr == systemTodayStr) }
    }

    // Parse each record's start and end times into double hours (0.0 to 24.0)
    // Filters out sessions/sub-sessions less than 5 mins (User constraint: 5 mins min focus time).
    // Handles break splitting by splitting the block if record.totalBreakMs > 0.
    val parsedSessions: List<Triple<Double, Double, FocusRecord>> = remember(todayRecords) {
        todayRecords.flatMap { record ->
            val sFrac = parseTimeToHourFraction(record.startTime)
            val eFrac = parseTimeToHourFraction(record.endTime)
            if (sFrac != null && eFrac != null) {
                val start = kotlin.math.min(sFrac, eFrac)
                val end = kotlin.math.max(sFrac, eFrac)
                val totalDurationHours = end - start
                val totalBreakHours = (record.totalBreakMs / 1000.0) / 3600.0
                val focusDurationHours = totalDurationHours - totalBreakHours
                
                if (record.totalBreakMs > 0 && totalBreakHours > 0.01 && focusDurationHours > 0.05) {
                    val part1Dur = focusDurationHours / 2.0
                    val part1Start = start
                    val part1End = start + part1Dur
                    
                    val part2Start = part1End + totalBreakHours
                    val part2End = end
                    val part2Dur = part2End - part2Start
                    
                    val list = mutableListOf<Triple<Double, Double, FocusRecord>>()
                    
                    val formatTimeStr = { hr: Double ->
                        val h = hr.toInt()
                        val m = ((hr - h) * 60.0).toInt()
                        val ampm = if (h >= 12) "PM" else "AM"
                        val displayH = if (h == 0) 12 else if (h > 12) h - 12 else h
                        String.format(java.util.Locale.US, "%02d:%02d %s", displayH, m, ampm)
                    }
                    
                    if (part1Dur * 60.0 >= 5.0) {
                        val subRecord = record.copy(
                            startTime = formatTimeStr(part1Start),
                            endTime = formatTimeStr(part1End),
                            durationMinutes = (part1Dur * 60.0).toInt(),
                            durationSeconds = (part1Dur * 3600.0).toInt()
                        )
                        list.add(Triple(part1Start, part1End, subRecord))
                    }
                    if (part2Dur * 60.0 >= 5.0) {
                        val subRecord = record.copy(
                            startTime = formatTimeStr(part2Start),
                            endTime = formatTimeStr(part2End),
                            durationMinutes = (part2Dur * 60.0).toInt(),
                            durationSeconds = (part2Dur * 3600.0).toInt()
                        )
                        list.add(Triple(part2Start, part2End, subRecord))
                    }
                    list
                } else {
                    val durationMins = totalDurationHours * 60.0
                    if (durationMins >= 5.0) {
                        listOf(Triple(start, end, record))
                    } else {
                        emptyList()
                    }
                }
            } else {
                emptyList()
            }
        }
    }

    // 30-minute blocks (48 blocks total)
    // Each 30-minute block consists of 10 micro-blocks (3 minutes each)
    val blockMicroData = remember(parsedSessions) {
        Array(48) { blockIdx ->
            BooleanArray(10) { subIdx ->
                val intervalStart = (blockIdx * 30.0 + subIdx * 3.0) / 60.0
                val intervalEnd = intervalStart + (3.0 / 60.0)
                parsedSessions.any { triple ->
                    val start = triple.first
                    val end = triple.second
                    val overlapStart = kotlin.math.max(intervalStart, start)
                    val overlapEnd = kotlin.math.min(intervalEnd, end)
                    (overlapEnd - overlapStart) >= 0.0001
                }
            }
        }
    }

    val blockActiveMins = remember(blockMicroData) {
        IntArray(48) { blockIdx ->
            blockMicroData[blockIdx].count { it } * 3
        }
    }

    var selectedBlock by remember { mutableStateOf<Int?>(null) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101010)),
        border = BorderStroke(1.dp, Color(0xFF222222)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = "Chrono Timeline",
                        tint = WaterBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Daily Focus Timeline",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "30m blocks (3m sub-blocks)",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    fontSize = 11.sp
                )
            }
            
            Spacer(modifier = Modifier.height(10.dp))

            // Notice block about 5 minutes min focus limit
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF191207))
                    .border(BorderStroke(1.dp, Color(0x33FFA726)), RoundedCornerShape(6.dp))
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Min Focus Time Info",
                    tint = Color(0xFFFFA726),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Note: Min display focus time is 5 mins. Sessions shorter than 5m are hidden.",
                    color = Color(0xFFFFB74D),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // AM Header
            Text(
                text = "AM Hours (00:00 - 11:30)",
                color = Color.Gray,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))

            // AM Grid: 24 blocks (0 to 23)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(Color(0xFF070707), RoundedCornerShape(4.dp))
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (block in 0..23) {
                    val isSelected = selectedBlock == block
                    val activeMins = blockActiveMins[block]
                    val microList = blockMicroData[block]

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    selectedBlock = if (selectedBlock == block) null else block
                                }
                            )
                            .background(
                                color = if (isSelected) Color(0xFF1E1E1E) else Color.Black,
                                shape = RoundedCornerShape(2.dp)
                            )
                            .border(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = if (isSelected) WaterBlue else Color.Transparent,
                                shape = RoundedCornerShape(2.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        // Render 10 micro-blocks representing 3-minute sub-blocks
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(1.dp),
                            horizontalArrangement = Arrangement.spacedBy(0.5.dp)
                        ) {
                            for (sub in 0..9) {
                                val isActive = microList[sub]
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(
                                            color = if (isActive) WaterBlue else Color.Transparent,
                                            shape = RoundedCornerShape(0.5.dp)
                                        )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // AM Hour Labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (hour in 0..11) {
                    Box(
                        modifier = Modifier.weight(2f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format("%02d", hour),
                            color = Color.DarkGray,
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // PM Header
            Text(
                text = "PM Hours (12:00 - 23:30)",
                color = Color.Gray,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))

            // PM Grid: 24 blocks (24 to 47)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(Color(0xFF070707), RoundedCornerShape(4.dp))
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (block in 24..47) {
                    val isSelected = selectedBlock == block
                    val activeMins = blockActiveMins[block]
                    val microList = blockMicroData[block]

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    selectedBlock = if (selectedBlock == block) null else block
                                }
                            )
                            .background(
                                color = if (isSelected) Color(0xFF1E1E1E) else Color.Black,
                                shape = RoundedCornerShape(2.dp)
                            )
                            .border(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = if (isSelected) WaterBlue else Color.Transparent,
                                shape = RoundedCornerShape(2.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        // Render 10 micro-blocks representing 3-minute sub-blocks
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(1.dp),
                            horizontalArrangement = Arrangement.spacedBy(0.5.dp)
                        ) {
                            for (sub in 0..9) {
                                val isActive = microList[sub]
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(
                                            color = if (isActive) WaterBlue else Color.Transparent,
                                            shape = RoundedCornerShape(0.5.dp)
                                        )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // PM Hour Labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (hour in 12..23) {
                    Box(
                        modifier = Modifier.weight(2f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format("%02d", hour),
                            color = Color.DarkGray,
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Detail Panel explaining what occurred during selection
            val activeBlock = selectedBlock
            if (activeBlock != null) {
                val mins = blockActiveMins[activeBlock]
                val startHour = activeBlock / 2
                val startMin = (activeBlock % 2) * 30
                val endHour = startHour
                val endMin = startMin + 29
                val ampm = if (startHour >= 12) "PM" else "AM"
                val displayHour = if (startHour == 0) 12 else if (startHour > 12) startHour - 12 else startHour
                val hourRangeStr = String.format("%02d:%02d - %02d:%02d %s", displayHour, startMin, displayHour, endMin, ampm)

                val activeSubCount = blockMicroData[activeBlock].count { it }

                // Find matching focus session record (if any)
                val matchingRecord = parsedSessions.firstOrNull { triple ->
                    val start = triple.first
                    val end = triple.second
                    val intervalStart = (activeBlock * 30.0) / 60.0
                    val intervalEnd = intervalStart + 0.5
                    val overlapStart = kotlin.math.max(intervalStart, start)
                    val overlapEnd = kotlin.math.min(intervalEnd, end)
                    overlapEnd > overlapStart
                }?.third

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF151515))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (mins > 0) WaterBlue else Color.DarkGray)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Time slot: $hourRangeStr",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (mins > 0) {
                                "Focused $mins mins ($activeSubCount/10 sub-blocks active)" + (matchingRecord?.let { " on: ${it.taskTitle}" } ?: "")
                            } else {
                                "No active focus session recorded in this 30m block"
                            },
                            color = Color.Gray,
                            fontSize = 10.sp
                        )
                    }
                }
            } else {
                Text(
                    text = "💡 Tip: Tap any 30m block to audit precise focus details and 3m sub-blocks.",
                    color = Color.Gray,
                    fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

fun parseTimeToHourFraction(timeStr: String): Double? {
    return try {
        val cleanStr = timeStr.trim().uppercase()
        val hasPm = cleanStr.contains("PM")
        val hasAm = cleanStr.contains("AM")
        
        // Remove AM/PM from the string to parse numbers
        val digitsPart = cleanStr.replace("PM", "").replace("AM", "").trim()
        val hms = digitsPart.split(":")
        if (hms.isEmpty()) return null
        
        var hour = hms[0].toIntOrNull() ?: 0
        val min = if (hms.size > 1) hms[1].toIntOrNull() ?: 0 else 0
        
        if (hasPm && hour < 12) {
            hour += 12
        } else if (hasAm && hour == 12) {
            hour = 0
        }
        
        hour + min / 60.0
    } catch (e: Exception) {
        null
    }
}
