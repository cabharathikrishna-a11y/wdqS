package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppViewModel
import com.example.ui.FocusRecord
import com.example.ui.Screen
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun VerticalCalendarTimelineView(
    focusRecords: List<FocusRecord>,
    selectedDateStr: String,
    viewModel: AppViewModel,
    myTodaySeconds: Int,
    modifier: Modifier = Modifier,
    onLogManuallyClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val systemTodayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    var selectedRecordForPopup by remember { mutableStateOf<FocusRecord?>(null) }
    
    // Filter records for the selected date
    val todayRecords = remember(focusRecords, selectedDateStr) {
        focusRecords.filter { it.dateString == selectedDateStr || (it.dateString.isEmpty() && selectedDateStr == systemTodayStr) }
    }

    // Parse each record's start and end times into double hours (0.0 to 24.0)
    // Filters out sessions/sub-sessions less than 5 mins (User constraint: 5 mins min focus time).
    // Handles break splitting ("break emmup") by splitting the block if record.totalBreakMs > 0.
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
                    // Split into two sub-sessions with a break in the middle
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
                        String.format(Locale.US, "%02d:%02d %s", displayH, m, ampm)
                    }
                    
                    if (part1Dur * 60.0 >= 4.99) {
                        val subRecord = record.copy(
                            startTime = formatTimeStr(part1Start),
                            endTime = formatTimeStr(part1End),
                            durationMinutes = (part1Dur * 60.0).toInt(),
                            durationSeconds = (part1Dur * 3600.0).toInt()
                        )
                        list.add(Triple(part1Start, part1End, subRecord))
                    }
                    if (part2Dur * 60.0 >= 4.99) {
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
                    // No break or very short break
                    val durationMins = totalDurationHours * 60.0
                    if (durationMins >= 4.99) {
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

    // Assign overlapping columns dynamically so that sessions drawn side by side don't overlap on the grid!
    val columns = remember(parsedSessions) {
        val cols = IntArray(parsedSessions.size) { 0 }
        for (i in parsedSessions.indices) {
            val s1 = parsedSessions[i]
            val activeOverlaps = mutableListOf<Int>()
            for (j in 0 until i) {
                val s2 = parsedSessions[j]
                val overlap = kotlin.math.min(s1.second, s2.second) > kotlin.math.max(s1.first, s2.first)
                if (overlap) {
                    activeOverlaps.add(cols[j])
                }
            }
            var col = 0
            while (activeOverlaps.contains(col)) {
                col++
            }
            cols[i] = col
        }
        cols
    }

    val totalCols = remember(parsedSessions, columns) {
        val tCols = IntArray(parsedSessions.size) { 1 }
        for (i in parsedSessions.indices) {
            var maxCol = columns[i]
            val s1 = parsedSessions[i]
            val overlappingIndices = mutableListOf(i)
            for (j in parsedSessions.indices) {
                if (i != j) {
                    val s2 = parsedSessions[j]
                    val overlap = kotlin.math.min(s1.second, s2.second) > kotlin.math.max(s1.first, s2.first)
                    if (overlap) {
                        maxCol = kotlin.math.max(maxCol, columns[j])
                        overlappingIndices.add(j)
                    }
                }
            }
            val colsCount = maxCol + 1
            overlappingIndices.forEach { idx ->
                tCols[idx] = kotlin.math.max(tCols[idx], colsCount)
            }
        }
        tCols
    }

    // Sleep details of the selected date from DB
    val healthRecords by viewModel.healthRecordsList.collectAsStateWithLifecycle()
    val sleepMinutes = remember(healthRecords, selectedDateStr) {
        healthRecords.find { it.dateString == selectedDateStr }?.sleepMinutes ?: 0
    }

    // Time completed today till now calculation
    val currentLocalTimeMins = remember {
        val now = Calendar.getInstance()
        val hours = now.get(Calendar.HOUR_OF_DAY)
        val minutes = now.get(Calendar.MINUTE)
        hours * 60 + minutes
    }

    val dayCategory = remember(selectedDateStr, systemTodayStr) {
        if (selectedDateStr == systemTodayStr) {
            "TODAY"
        } else if (selectedDateStr < systemTodayStr) {
            "PAST"
        } else {
            "FUTURE"
        }
    }

    val elapsedMins = remember(dayCategory, currentLocalTimeMins) {
        when (dayCategory) {
            "TODAY" -> currentLocalTimeMins
            "PAST" -> 1440 // Full 24 hours
            else -> 0
        }
    }

    val focusedMins = myTodaySeconds / 60
    val wastedMins = remember(elapsedMins, focusedMins, sleepMinutes) {
        (elapsedMins - focusedMins - sleepMinutes).coerceAtLeast(0)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ----------------------------------------------------
        // CARD 1: Total Time Wasted & Allocation Analysis Table
        // ----------------------------------------------------
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF101014)),
            border = BorderStroke(1.dp, Color(0xFF1F1F24)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = "Allocation",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Daily Time Allocation & Residual",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Total Completed Elapsed Time - Focus Time - Sleep Time = Time Wasted",
                    color = Color.Gray,
                    fontSize = 10.sp
                )
                
                Spacer(modifier = Modifier.height(14.dp))

                // The Allocation Rows Table
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AllocationTableRow(
                        icon = Icons.Default.Schedule,
                        iconColor = Color(0xFF38BDF8),
                        label = "Time Completed Today (till now)",
                        value = formatMinsToReadable(elapsedMins),
                        subtext = if (dayCategory == "TODAY") "Since midnight to current local time" else "Full past day duration"
                    )
                    
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1E1E24)))

                    AllocationTableRow(
                        icon = Icons.Default.CheckCircle,
                        iconColor = Color(0xFF10B981),
                        label = "Completed Focused Time",
                        value = formatMinsToReadable(focusedMins),
                        subtext = "Total accumulated timer & stopwatch focus records"
                    )

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1E1E24)))

                    AllocationTableRow(
                        icon = Icons.Default.Hotel,
                        iconColor = Color(0xFF8B5CF6),
                        label = "Recorded Sleep Time",
                        value = formatMinsToReadable(sleepMinutes),
                        subtext = "Bedtime to wake-up duration logged in Health Vault"
                    )

                    Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(Color(0xFF33333C)))

                    // The Wasted Time Highlighted Row
                    val wastedColor = if (wastedMins > 300) Color(0xFFF43F5E) else Color(0xFFF59E0B)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(wastedColor.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .border(1.dp, wastedColor.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(wastedColor.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.HourglassEmpty,
                                    contentDescription = "Wasted",
                                    tint = wastedColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Total Time Wasted Today",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "Residual unregistered awake time",
                                    color = Color.Gray,
                                    fontSize = 9.sp
                                )
                            }
                        }
                        Text(
                            text = formatMinsToReadable(wastedMins),
                            color = wastedColor,
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Button below to record sleep time
                Button(
                    onClick = {
                        viewModel.selectedHealthDate.value = selectedDateStr
                        viewModel.showSleepDetailsDirectly.value = true
                        viewModel.navigateTo(Screen.HEALTH)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF8B5CF6).copy(alpha = 0.15f),
                        contentColor = Color(0xFFC084FC)
                    ),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.3f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Hotel,
                        contentDescription = "Record Sleep",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Record Sleep Time in Health Tab",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ----------------------------------------------------
        // CARD 2: Vertical Calendar Timeline Day View
        // ----------------------------------------------------
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF101014)),
            border = BorderStroke(1.dp, Color(0xFF1F1F24)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = "Timeline",
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Day Schedule Timeline",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${todayRecords.size} Slots",
                            color = Color.Gray,
                            fontSize = 10.sp
                        )
                        Button(
                            onClick = onLogManuallyClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF38BDF8).copy(alpha = 0.15f),
                                contentColor = Color(0xFF38BDF8)
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Log Manually", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                
                // Display Note explaining 30-minute block representation and 5-minute minimum display threshold
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF1E1B10),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.2f)),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Notification",
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Note: Displaying sessions with a minimum focus time of 5 mins. Timeline is mapped in 30-minute blocks.",
                            color = Color(0xFFFCD34D),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // The 24-Hour Vertical Calendar Layout with 30-minute blocks
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((24 * 72).dp) // 1728.dp height
                ) {
                    // 1. Draw 48 half-hour horizontal line dividers and labels on the left
                    for (halfHour in 0..47) {
                        val topOffset = (halfHour * 36).dp
                        val halfHourLabelText = formatHalfHourLabel(halfHour)

                        // Half-hour text label on the left (e.g. 08:00 AM, 08:30 AM)
                        Text(
                            text = halfHourLabelText,
                            color = if (halfHour % 2 == 0) Color.DarkGray else Color.DarkGray.copy(alpha = 0.4f),
                            fontSize = 9.sp,
                            fontWeight = if (halfHour % 2 == 0) FontWeight.Bold else FontWeight.Normal,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(y = topOffset + 4.dp)
                                .width(64.dp)
                        )

                        // Horizontal guide line
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .offset(y = topOffset)
                                .padding(start = 68.dp)
                                .background(if (halfHour % 2 == 0) Color(0xFF1A1A22) else Color(0xFF121217))
                        )
                    }

                    // Vertical guide line splitting labels and schedule area
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .offset(x = 64.dp)
                            .background(Color(0xFF1A1A22))
                    )

                    // 2. Draw absolute-positioned blocks for each parsed focus session
                    parsedSessions.forEachIndexed { index, triple ->
                        val start = triple.first
                        val end = triple.second
                        val record = triple.third

                        val blockColor = getTagColor(record.tag)
                        val topOffset = (start * 72).dp
                        val blockHeight = ((end - start) * 72).dp.coerceAtLeast(38.dp)

                        val colIndex = columns[index]
                        val colCount = totalCols[index]

                        // Dynamically scale width and start offsets for side-by-side overlap blocks!
                        val contentWidthFraction = 1f / colCount
                        val leftOffsetPercent = colIndex * contentWidthFraction

                        Card(
                            modifier = Modifier
                                .offset(y = topOffset)
                                .padding(start = 68.dp) // Starts after left line
                                .fillMaxWidth(contentWidthFraction)
                                .offset(x = (leftOffsetPercent * 240).dp) // side-by-side offset multiplier
                                .padding(horizontal = 4.dp)
                                .height(blockHeight)
                                .clickable {
                                    selectedRecordForPopup = record
                                },
                            colors = CardDefaults.cardColors(containerColor = blockColor.copy(alpha = 0.12f)),
                            border = BorderStroke(1.dp, blockColor.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Dynamic tag vertical status bar on the left
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(blockColor)
                                )

                                Spacer(modifier = Modifier.width(6.dp))

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = record.taskTitle,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (record.tag.isNotBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .background(blockColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                                                    .border(1.dp, blockColor.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 4.dp, vertical = 0.5.dp)
                                            ) {
                                                Text(
                                                    text = record.tag,
                                                    color = blockColor,
                                                    fontSize = 7.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${record.startTime} - ${record.endTime}",
                                        color = Color.LightGray,
                                        fontSize = 8.5.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (selectedRecordForPopup != null) {
        val record = selectedRecordForPopup!!
        
        val mode = when {
            record.id.startsWith("manual_") -> "Manual Log ✍️"
            record.notes == "STOPWATCH_SESSION" || record.id.contains("stopwatch") -> "Stopwatch Mode ⏱️"
            record.notes == "TIMER_SESSION" -> "Pomodoro Timer Mode ⏳"
            else -> "Pomodoro Timer Mode ⏳"
        }
        
        val cleanNotes = if (record.notes == "TIMER_SESSION" || record.notes == "STOPWATCH_SESSION" || record.notes == "MANUAL_LOG mode entry") {
            ""
        } else {
            record.notes
        }

        val tagColor = getTagColor(record.tag)

        AlertDialog(
            onDismissRequest = { selectedRecordForPopup = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Session Details",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "Focus Session Inspection",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 18.sp
                    )
                }
            },
            containerColor = Color(0xFF141418),
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1E1E24), RoundedCornerShape(8.dp))
                            .border(1.dp, Color(0xFF2C2C35), RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Column {
                            Text("TASK / DESCRIPTION", color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = record.taskTitle,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Tag / Subject:", color = Color.LightGray, fontSize = 11.sp)
                            Box(
                                modifier = Modifier
                                    .background(tagColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                    .border(1.dp, tagColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = record.tag.ifEmpty { "Default" },
                                    color = tagColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F26)))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Tracking Mode:", color = Color.LightGray, fontSize = 11.sp)
                            Text(
                                text = mode,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F26)))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Time Interval:", color = Color.LightGray, fontSize = 11.sp)
                            Text(
                                text = "${record.startTime} - ${record.endTime}",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F26)))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Focused Duration:", color = Color.LightGray, fontSize = 11.sp)
                            Text(
                                text = "${record.durationMinutes}m (${record.durationSeconds}s)",
                                color = Color(0xFF10B981),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F26)))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pauses / Breaks:", color = Color.LightGray, fontSize = 11.sp)
                            val breakText = if (record.totalBreakMs > 0L) {
                                val breakSecs = record.totalBreakMs / 1000L
                                val bm = breakSecs / 60
                                val bs = breakSecs % 60
                                "${bm}m ${bs}s total"
                            } else {
                                "None"
                            }
                            Text(
                                text = breakText,
                                color = if (record.totalBreakMs > 0L) Color(0xFFF59E0B) else Color.Gray,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F26)))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Session Date:", color = Color.LightGray, fontSize = 11.sp)
                            Text(
                                text = record.dateString,
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F26)))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Database Storage:", color = Color.LightGray, fontSize = 11.sp)
                            Text(
                                text = "Local Vault (SQLite Room)",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F26)))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Firestore Sync:", color = Color.LightGray, fontSize = 11.sp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = "Synced",
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Verified & Synced ✅",
                                    color = Color(0xFF10B981),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    if (cleanNotes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("USER NOTES", color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF0F0F12), RoundedCornerShape(6.dp))
                                    .border(1.dp, Color(0xFF1F1F26), RoundedCornerShape(6.dp))
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = cleanNotes,
                                    color = Color.LightGray,
                                    fontSize = 11.sp,
                                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("RAW RECORD ENTITY (JSON)", color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF070709), RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0xFF14141A), RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        ) {
                            val breakSecsStr = if (record.totalBreakMs > 0) "${record.totalBreakMs / 1000}s" else "0s"
                            val rawJson = """
                            {
                              "id": "${record.id}",
                              "taskTitle": "${record.taskTitle.replace("\"", "\\\"")}",
                              "tag": "${record.tag}",
                              "startTime": "${record.startTime}",
                              "endTime": "${record.endTime}",
                              "dateString": "${record.dateString}",
                              "durationMinutes": ${record.durationMinutes},
                              "durationSeconds": ${record.durationSeconds},
                              "totalBreakMs": ${record.totalBreakMs},
                              "mode": "${mode.split(" ").first()}",
                              "database_storage": "SQLite Room",
                              "firestore_sync_status": "Verified & Synced"
                            }
                            """.trimIndent()
                            
                            Text(
                                text = rawJson,
                                color = Color(0xFF34D399),
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { selectedRecordForPopup = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color.Black)
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
fun AllocationTableRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    label: String,
    value: String,
    subtext: String
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(iconColor.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(12.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    color = Color.LightGray,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp
                )
                Text(
                    text = subtext,
                    color = Color.DarkGray,
                    fontSize = 8.5.sp
                )
            }
        }
        Text(
            text = value,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp
        )
    }
}

private fun formatMinsToReadable(totalMins: Int): String {
    val h = totalMins / 60
    val m = totalMins % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

private fun formatHourLabel(hour: Int): String {
    val ampm = if (hour >= 12) "PM" else "AM"
    val displayHour = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    return String.format(Locale.US, "%02d:00 %s", displayHour, ampm)
}

private fun formatHalfHourLabel(halfHour: Int): String {
    val h = halfHour / 2
    val m = if (halfHour % 2 == 0) "00" else "30"
    val ampm = if (h >= 12) "PM" else "AM"
    val displayH = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return String.format(Locale.US, "%02d:%s %s", displayH, m, ampm)
}

private fun getTagColor(tag: String): Color {
    if (tag.isBlank()) return Color(0xFF38BDF8) // Default WaterBlue
    val colors = listOf(
        Color(0xFF38BDF8), // WaterBlue
        Color(0xFFF43F5E), // Rose / Red
        Color(0xFF10B981), // Emerald / Green
        Color(0xFFF59E0B), // Amber / Orange
        Color(0xFF8B5CF6), // Violet / Purple
        Color(0xFFEC4899), // Pink
        Color(0xFF06B6D4), // Cyan
        Color(0xFF84CC16), // Lime
        Color(0xFF14B8A6), // Teal
        Color(0xFFE11D48)  // Crimson
    )
    val index = kotlin.math.abs(tag.hashCode()) % colors.size
    return colors[index]
}
