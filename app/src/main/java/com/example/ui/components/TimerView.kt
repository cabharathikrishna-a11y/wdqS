package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FreeBreakfast
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Task
import com.example.ui.AppViewModel
import com.example.ui.FocusRecord
import com.example.ui.Screen
import com.example.ui.theme.PremiumEffects.bouncyClick
import com.example.ui.theme.PremiumEffects.glassmorphicCard
import com.example.ui.theme.WaterBlue
import com.example.util.FocusTimerManager
import kotlinx.coroutines.delay



@Composable
fun Modifier.oledPixelShift(isActive: Boolean): Modifier {
    if (!isActive) return this
    
    val infiniteTransition = rememberInfiniteTransition(label = "OledPixelShift")
    val timeFactor by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 300000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "OledPixelShiftTime"
    )

    val shiftX = Math.round(Math.sin(timeFactor.toDouble()) * 3.0).toInt()
    val shiftY = Math.round(Math.cos(timeFactor.toDouble()) * 3.0).toInt()

    return this.offset { androidx.compose.ui.unit.IntOffset(shiftX, shiftY) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerView(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val isCloudStateVerified by viewModel.isCloudStateVerified.collectAsStateWithLifecycle()
    val isCommandDevice by viewModel.isCommandDevice.collectAsStateWithLifecycle()
    if (!isCloudStateVerified) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF06070D)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp)
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF2196F3),
                    modifier = Modifier.testTag("boot_gate_progress")
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Verifying cloud session consensus...",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    val context = LocalContext.current
    var hasOverlayPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else true
        )
    }
    var isOverlayPermissionDismissed by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Settings.canDrawOverlays(context)
                } else true

                // On Compose resume, re-derive true time: elapsed = baseFocusTimeMs + (getUniversalTimeMs() - lastEventTsMs).
                val isRunning = com.example.util.FocusTimerManager.isTimerRunning.value || com.example.util.FocusTimerManager.isStopwatchActive.value
                if (isRunning) {
                    val lastEventTsMs = com.example.util.FocusTimerManager.lastResumeTimeMs.value
                    if (lastEventTsMs != null && lastEventTsMs > 0) {
                        val baseFocusTimeMs = com.example.util.FocusTimerManager.accumulatedSessionTimeMs.value
                        val getUniversalTimeMs = com.example.util.TimeEngine.getUniversalTimeMs()
                        val elapsed = baseFocusTimeMs + (getUniversalTimeMs - lastEventTsMs)
                        com.example.util.FocusTimerManager.setLastResumeTimeMs(getUniversalTimeMs)
                        com.example.util.FocusTimerManager.setAccumulatedSessionTimeMs(elapsed)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Navigation & Modal States
    val showHistoryScreen by viewModel.showHistoryScreen.collectAsStateWithLifecycle()
    var showFriendsFocusDetails by remember { mutableStateOf(false) }
    var selectedDateStr by remember { 
        mutableStateOf(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())) 
    }
    var showCalendarDialog by remember { mutableStateOf(false) }
    val showTaskSelectionDialog by viewModel.showTaskSelectionDialog.collectAsStateWithLifecycle()

    // Configuration and Dynamic States
    val focusTimerDurationMins by viewModel.focusTimerDurationMins.collectAsStateWithLifecycle()
    val isImmersive by viewModel.isTimerImmersive.collectAsStateWithLifecycle()
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val isTimerActive by viewModel.isTimerRunning.collectAsStateWithLifecycle()
    val isFocusPhase by viewModel.isFocusPhase.collectAsStateWithLifecycle()
    val selectedTask by viewModel.attachedTask.collectAsStateWithLifecycle()
    val sessionStartTimestamp by viewModel.sessionStartTimestamp.collectAsStateWithLifecycle()
    val focusRecords by viewModel.focusRecords.collectAsStateWithLifecycle()
    val stopwatchSeconds by viewModel.stopwatchSeconds.collectAsStateWithLifecycle()
    val isStopwatchActive by viewModel.isStopwatchActive.collectAsStateWithLifecycle()
    val pendingFocusReview by viewModel.pendingFocusReview.collectAsStateWithLifecycle()
    val cumulativeSessionFocusSeconds by viewModel.cumulativeSessionFocusSeconds.collectAsStateWithLifecycle()
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()

    // Milestone & Dialog States
    val focusRankPopup by viewModel.focusRankPopup.collectAsStateWithLifecycle()

    // Dynamically calculate focus metrics
    val completedTodaySecs = remember(focusRecords) {
        val systemTodayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        focusRecords.sumOf { com.example.util.FocusTimerManager.getOverlapSecondsForDate(it, systemTodayStr) }
    }

    val pendingSecs = remember(pendingFocusReview) {
        val systemTodayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        pendingFocusReview?.let { com.example.util.FocusTimerManager.getOverlapSecondsForDate(it, systemTodayStr) } ?: 0
    }

    val globalTodaySeconds = remember(completedTodaySecs, pendingSecs, isFocusPhase, cumulativeSessionFocusSeconds, stopwatchSeconds, pendingFocusReview, sessionStartTimestamp, isTimerActive, isStopwatchActive) {
        val systemTodayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        val activeSecs = if (isFocusPhase && pendingFocusReview == null) {
            val startTs = sessionStartTimestamp
            if ((isTimerActive || isStopwatchActive) && startTs != null) {
                com.example.util.FocusTimerManager.getActiveSessionOverlapSeconds(startTs, systemTodayStr)
            } else {
                cumulativeSessionFocusSeconds + stopwatchSeconds
            }
        } else {
            0
        }
        completedTodaySecs + pendingSecs + activeSecs
    }

    // Display Custom Date Picker Mini Calendar Dialog
    if (showCalendarDialog) {
        MiniCalendarDialog(
            currentSelectedDateStr = selectedDateStr,
            onDateSelected = { date -> selectedDateStr = date },
            onDismissRequest = { showCalendarDialog = false }
        )
    }

    // Display Achievement rank achievements modal dialog
    focusRankPopup?.let { popupData ->
        FocusRankMilestoneDialog(
            viewModel = viewModel,
            popupData = popupData,
            onDismiss = { viewModel.dismissFocusRankPopup() }
        )
    }

    // Display Task Selection Dialog
    if (showTaskSelectionDialog) {
        TaskSelectionDialog(
            viewModel = viewModel,
            tasks = tasks,
            isTabFocusTimerSelected = viewModel.isTabFocusTimerSelected.value,
            sessionStartTimestamp = sessionStartTimestamp,
            onDismiss = { viewModel.setShowTaskSelectionDialog(false) }
        )
    }

    val showTagSelectionDialog by viewModel.showTagSelectionDialog.collectAsStateWithLifecycle()
    if (showTagSelectionDialog) {
        TagSelectionDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.setShowTagSelectionDialog(false) }
        )
    }

    // Display Friends Focus details list modal
    if (showFriendsFocusDetails) {
        FriendsFocusDetailsDialog(
            viewModel = viewModel,
            onDismiss = { showFriendsFocusDetails = false }
        )
    }

    // Centralized session timer confirm & auto-save controller
    TimerConfirmDialogController(
        viewModel = viewModel,
        focusTimerDurationMins = focusTimerDurationMins,
        selectedTask = selectedTask,
        sessionStartTimestamp = sessionStartTimestamp,
        onSessionStartTimestampChange = { viewModel.setSessionStartTimestamp(it) }
    )

    // Sync timer display seconds remaining with duration modification from Settings
    LaunchedEffect(focusTimerDurationMins) {
        if (!isTimerActive && isFocusPhase) {
            viewModel.setTimerDuration(focusTimerDurationMins)
        }
    }

    val isTimerActiveNow = isTimerActive || isStopwatchActive

    var prevIsRunningMain by remember { mutableStateOf(false) }
    var prevIsPausedMain by remember { mutableStateOf(false) }
    var prevIsFocusPhaseMain by remember { mutableStateOf(true) }

    LaunchedEffect(isTimerActiveNow, isPaused, isFocusPhase) {
        val focusStartedOrResumed = isTimerActiveNow && isFocusPhase && !isPaused && (
            !prevIsRunningMain || prevIsPausedMain || !prevIsFocusPhaseMain
        )
        if (focusStartedOrResumed) {
            viewModel.setTimerImmersive(true)
        }
        prevIsRunningMain = isTimerActiveNow
        prevIsPausedMain = isPaused
        prevIsFocusPhaseMain = isFocusPhase
    }

    if (isImmersive) {
        TimerImmersiveContent(
            viewModel = viewModel,
            focusTimerDurationMins = focusTimerDurationMins,
            onShowFriendsDetails = { showFriendsFocusDetails = true },
            modifier = Modifier.oledPixelShift(isTimerActiveNow)
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .oledPixelShift(isTimerActiveNow)
                .background(Color.Black)
                .padding(if (isTablet) 16.dp else 4.dp)
        ) {
            // Header Top Bar Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (showHistoryScreen) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { viewModel.setShowHistoryScreen(false) }
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back to Timer",
                            tint = WaterBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Back to Timer",
                            color = WaterBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = { showCalendarDialog = true },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF151515))
                            .size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = "Select focus date",
                            tint = WaterBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FriendsFocusPill(
                            viewModel = viewModel,
                            onClick = { showFriendsFocusDetails = true }
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isBellSilent by viewModel.isBellSilentModeEnabled.collectAsStateWithLifecycle()
                        IconButton(
                            onClick = { viewModel.setBellSilentModeEnabled(!isBellSilent) },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isBellSilent) Color(0xFFE53935) else Color(0xFF151515))
                                .size(32.dp)
                                .testTag("bell_silent_button")
                        ) {
                            Icon(
                                imageVector = if (isBellSilent) Icons.Default.NotificationsOff else Icons.Default.Notifications,
                                contentDescription = "Bell Silent Mode Toggle",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.setTimerImmersive(true) },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFF151515))
                                .size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Enter Fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.setShowHistoryScreen(true) },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFF151515))
                                .size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "Focus History Overview",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Draw system alert window drawing permission banner
            if (!hasOverlayPermission && !isOverlayPermissionDismissed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .testTag("overlay_permission_banner"),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1C1E)),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF333333))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Permission Info",
                            tint = WaterBlue,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Overlay Widget Enabled",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Allow drawing over other apps to see a floating timer on the screen when minimized.",
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                try {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        android.net.Uri.parse("package:${context.packageName}")
                                    )
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                                    context.startActivity(intent)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Enable", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = { isOverlayPermissionDismissed = true },
                            modifier = Modifier.size(28.dp).testTag("dismiss_overlay_permission")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "No I won't",
                                tint = Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            AnimatedContent(
                targetState = showHistoryScreen,
                transitionSpec = {
                    slideInHorizontally { width -> if (targetState) width else -width } + fadeIn() togetherWith
                    slideOutHorizontally { width -> if (targetState) -width else width } + fadeOut()
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "history_transition"
            ) { targetHistory ->
                if (targetHistory) {
                    TimerHistoryView(
                        viewModel = viewModel,
                        selectedDateStr = selectedDateStr
                    )
                } else {
                    TimerLiveControlContent(
                        viewModel = viewModel,
                        isTablet = isTablet,
                        isImmersive = false,
                        isAntiBurnCenteredByTap = true,
                        globalTodaySeconds = globalTodaySeconds,
                        focusTimerDurationMins = focusTimerDurationMins
                    )
                }
            }
        }
    }
}


@Composable
fun MiniCalendarDialog(
    currentSelectedDateStr: String,
    onDateSelected: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val sdfInput = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()) }
    val calendar = remember {
        val cal = java.util.Calendar.getInstance()
        try {
            val d = sdfInput.parse(currentSelectedDateStr)
            if (d != null) cal.time = d
        } catch (_: Exception) {}
        cal
    }

    var currentYear by remember { mutableStateOf(calendar.get(java.util.Calendar.YEAR)) }
    var currentMonth by remember { mutableStateOf(calendar.get(java.util.Calendar.MONTH)) } // 0-11

    // Calculate days grid
    val daysInMonth = remember(currentYear, currentMonth) {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.YEAR, currentYear)
        cal.set(java.util.Calendar.MONTH, currentMonth)
        cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
        val firstDayOfWeek = cal.get(java.util.Calendar.DAY_OF_WEEK) // 1 = Sunday, 2 = Monday...
        val maxDays = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
        Pair(firstDayOfWeek, maxDays)
    }

    val (firstDayOfWeek, maxDays) = daysInMonth
    val monthName = remember(currentMonth) {
        val monthNames = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        monthNames[currentMonth]
    }

    val WaterBlue = Color(0xFF38BDF8)

    Dialog(onDismissRequest = onDismissRequest) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF151515)),
            border = BorderStroke(1.dp, Color(0xFF333333))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                // Header of Calendar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (currentMonth == 0) {
                                currentMonth = 11
                                currentYear -= 1
                            } else {
                                currentMonth -= 1
                            }
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF222222))
                            .size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Previous Month",
                            tint = WaterBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Text(
                        text = "$monthName $currentYear",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Monospace
                    )

                    IconButton(
                        onClick = {
                            if (currentMonth == 11) {
                                currentMonth = 0
                                currentYear += 1
                            } else {
                                currentMonth += 1
                            }
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF222222))
                            .size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowForward,
                            contentDescription = "Next Month",
                            tint = WaterBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Days of week header labels
                val weekdays = listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    weekdays.forEach { day ->
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = day,
                                color = Color.Gray,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Days grid
                val totalSlots = 42
                val cols = 7
                val rows = totalSlots / cols

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (r in 0 until rows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            for (c in 0 until cols) {
                                val slotIndex = r * cols + c
                                val dayNumber = slotIndex - (firstDayOfWeek - 2)
                                val isValidDay = dayNumber in 1..maxDays

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isValidDay) {
                                        val dayStr = String.format("%04d-%02d-%02d", currentYear, currentMonth + 1, dayNumber)
                                        val isSelected = dayStr == currentSelectedDateStr

                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize(0.85f)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isSelected) WaterBlue else Color.Transparent
                                                )
                                                .clickable {
                                                    onDateSelected(dayStr)
                                                    onDismissRequest()
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = dayNumber.toString(),
                                                color = if (isSelected) Color.Black else Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Action Options
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            val todayStrLocal = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
                            onDateSelected(todayStrLocal)
                            onDismissRequest()
                        }
                    ) {
                        Text("Reset to Today", color = WaterBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = onDismissRequest,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222222)),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("Close", color = Color.White, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}


@Composable
fun TimerConfirmDialogController(
    viewModel: AppViewModel,
    focusTimerDurationMins: Int,
    selectedTask: Task?,
    sessionStartTimestamp: Long?,
    onSessionStartTimestampChange: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val showElapsedTimeDialog by viewModel.showElapsedTimeDialog.collectAsStateWithLifecycle()
    val editHoursInput by viewModel.editHoursInput.collectAsStateWithLifecycle()
    val editMinutesInput by viewModel.editMinutesInput.collectAsStateWithLifecycle()
    val editSecondsInput by viewModel.editSecondsInput.collectAsStateWithLifecycle()
    val stopSessionType by viewModel.stopSessionType.collectAsStateWithLifecycle()
    val stoppedElapsedSeconds by viewModel.stoppedElapsedSeconds.collectAsStateWithLifecycle()
    val focusNotesInput by viewModel.focusNotesInput.collectAsStateWithLifecycle()
    val pendingFocusReview by viewModel.pendingFocusReview.collectAsStateWithLifecycle()

    var originalAutoSavedSeconds by remember { mutableStateOf(0) }
    var originalAutoSavedMinutes by remember { mutableStateOf(0) }
    var originalAutoSavedTask by remember { mutableStateOf<Task?>(null) }
    var isAutoSavedSessionActive by remember { mutableStateOf(false) }
    var autoSavedRecordId by remember { mutableStateOf<String?>(null) }

    // Centralized pending focus review effect
    LaunchedEffect(pendingFocusReview) {
        val review = pendingFocusReview
        if (review != null && !showElapsedTimeDialog) {
            val rSeconds = review.durationSeconds
            viewModel.setEditHoursInput(rSeconds / 3600)
            viewModel.setEditMinutesInput((rSeconds % 3600) / 60)
            viewModel.setEditSecondsInput(rSeconds % 60)
            viewModel.setStopSessionType("timer") 
            viewModel.setStoppedElapsedSeconds(rSeconds)
            
            onSessionStartTimestampChange(com.example.util.StableTime.currentTimeMillis() - (rSeconds * 1000L))
            
            isAutoSavedSessionActive = true
            autoSavedRecordId = review.id
            originalAutoSavedSeconds = rSeconds
            originalAutoSavedMinutes = maxOf(1, (rSeconds + 30) / 60)
            originalAutoSavedTask = selectedTask

            viewModel.setShowElapsedTimeDialog(true)
            viewModel.setTimerImmersive(false)
            viewModel.clearPendingFocusReview()
        }
    }

    // Centralized auto-save effect
    LaunchedEffect(showElapsedTimeDialog, stoppedElapsedSeconds) {
        if (showElapsedTimeDialog) {
            val totalSeconds = stoppedElapsedSeconds
            if (totalSeconds > 0 && !isAutoSavedSessionActive) {
                // --- DYNAMIC CAUSALITY GUARD ---
                val sessionStart = sessionStartTimestamp ?: (com.example.util.StableTime.currentTimeMillis() - totalSeconds * 1000L)
                val maxAllowed = com.example.util.StableTime.currentTimeMillis() - sessionStart
                val newSessionDuration = totalSeconds * 1000L
                if (newSessionDuration > maxAllowed + 5000L) {
                    return@LaunchedEffect
                }

                val finalMinutes = com.example.util.TimeEngine.roundSecondsToMinutes(totalSeconds)
                viewModel.addFocusMinutes(finalMinutes)
                
                if (stopSessionType == "timer" && finalMinutes >= focusTimerDurationMins) {
                    viewModel.incrementTodayPomos()
                }

                val formatter = java.text.SimpleDateFormat("hh:mm:ss a", java.util.Locale.getDefault())
                val startStr = sessionStartTimestamp?.let { formatter.format(java.util.Date(it)) }
                    ?: formatter.format(java.util.Date(com.example.util.StableTime.currentTimeMillis() - totalSeconds * 1000L))
                val endStr = formatter.format(java.util.Date())
                val taskName = selectedTask?.title ?: "Focus Session"

                val record = viewModel.addFocusRecord(
                    startStr,
                    endStr,
                    taskName,
                    finalMinutes,
                    focusNotesInput.trim(),
                    totalSeconds,
                    tag = viewModel.attachedTag.value,
                    mode = if (stopSessionType == "stopwatch") "STOPWATCH" else "POMODORO"
                )
                if (record != null) {
                    autoSavedRecordId = record.id

                    if (selectedTask != null) {
                        val updated = selectedTask.copy(actualMinutes = selectedTask.actualMinutes + finalMinutes)
                        viewModel.updateTask(updated)
                        viewModel.attachTaskToTimer(updated)
                        originalAutoSavedTask = selectedTask
                    } else {
                        originalAutoSavedTask = null
                    }

                    originalAutoSavedSeconds = totalSeconds
                    originalAutoSavedMinutes = finalMinutes
                    isAutoSavedSessionActive = true
                }
            }
        }
    }

    if (showElapsedTimeDialog) {
        fun discardElapsedTimeSession() {
            if (isAutoSavedSessionActive) {
                val recordId = autoSavedRecordId
                if (recordId != null) {
                    val records = viewModel.focusRecords.value
                    val originalRecord = records.find { it.id == recordId }
                    if (originalRecord != null) {
                        val durationMinutes = originalRecord.durationMinutes
                        
                        // 1. Subtract the focus minutes
                        viewModel.addFocusMinutes(-durationMinutes)
                        
                        // 2. Subtract task minutes if any task was attached
                        val task = originalAutoSavedTask
                        if (task != null) {
                            val updated = task.copy(actualMinutes = maxOf(0, task.actualMinutes - durationMinutes))
                            viewModel.updateTask(updated)
                            viewModel.attachTaskToTimer(updated)
                        }
                        
                        // 3. Revert Pomodoro count if applicable
                        if (stopSessionType == "timer" && durationMinutes >= focusTimerDurationMins) {
                            viewModel.decrementTodayPomos()
                        }
                        
                        // 4. Delete the record by ID
                        viewModel.deleteFocusRecordById(recordId)
                    }
                }
            }

            com.example.util.FocusTimerManager.recordSessionCompleteOrReset(isSaving = false)

            if (stopSessionType == "timer") {
                viewModel.resetTimer(saveSession = false)
            } else {
                viewModel.resetStopwatch(saveSession = false)
            }
            viewModel.clearPendingFocusReview()
            onSessionStartTimestampChange(null)
            viewModel.setShowElapsedTimeDialog(false)
            viewModel.setFocusNotesInput("")
            viewModel.setTimerImmersive(false)

            isAutoSavedSessionActive = false
            autoSavedRecordId = null
            originalAutoSavedSeconds = 0
            originalAutoSavedMinutes = 0
            originalAutoSavedTask = null
        }

        fun saveAndCloseElapsedTimeSession() {
            val totalSeconds = editHoursInput * 3600 + editMinutesInput * 60 + editSecondsInput
            if (totalSeconds <= 0) {
                android.widget.Toast.makeText(context, "Duration must be greater than 0 seconds to save!", android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            val finalMinutes = com.example.util.TimeEngine.roundSecondsToMinutes(totalSeconds)

            if (isAutoSavedSessionActive) {
                val recordId = autoSavedRecordId
                if (recordId != null) {
                    val records = viewModel.focusRecords.value
                    val originalRecord = records.find { it.id == recordId }
                    if (originalRecord != null) {
                        val updatedRecord = originalRecord.copy(
                            durationMinutes = finalMinutes,
                            durationSeconds = totalSeconds,
                            notes = focusNotesInput.trim()
                        )
                        viewModel.updateFocusRecordById(recordId, updatedRecord)
                        
                        val diffMinutes = finalMinutes - originalAutoSavedMinutes
                        if (diffMinutes != 0) {
                            viewModel.addFocusMinutes(diffMinutes)
                        }
                        
                        val task = originalAutoSavedTask
                        if (task != null) {
                            val updated = task.copy(actualMinutes = task.actualMinutes + diffMinutes)
                            viewModel.updateTask(updated)
                            viewModel.attachTaskToTimer(updated)
                        }
                        
                        if (stopSessionType == "timer") {
                            val wasPomo = originalAutoSavedMinutes >= focusTimerDurationMins
                            val isPomo = finalMinutes >= focusTimerDurationMins
                            if (!wasPomo && isPomo) {
                                viewModel.incrementTodayPomos()
                            }
                        }
                    }
                }
            } else {
                if (totalSeconds > 0) {
                    // --- DYNAMIC CAUSALITY GUARD ---
                    val sessionStart = sessionStartTimestamp ?: (com.example.util.StableTime.currentTimeMillis() - totalSeconds * 1000L)
                    val maxAllowed = com.example.util.StableTime.currentTimeMillis() - sessionStart
                    val newSessionDuration = totalSeconds * 1000L
                    if (newSessionDuration <= maxAllowed + 5000L) {
                        viewModel.addFocusMinutes(finalMinutes)
                        if (stopSessionType == "timer" && finalMinutes >= focusTimerDurationMins) {
                            viewModel.incrementTodayPomos()
                        }
                        val formatter = java.text.SimpleDateFormat("hh:mm:ss a", java.util.Locale.getDefault())
                        val startStr = sessionStartTimestamp?.let { formatter.format(java.util.Date(it)) }
                            ?: formatter.format(java.util.Date(com.example.util.StableTime.currentTimeMillis() - totalSeconds * 1000L))
                        val endStr = formatter.format(java.util.Date())
                        val taskName = selectedTask?.title ?: "Focus Session"

                        viewModel.addFocusRecord(
                            startStr,
                            endStr,
                            taskName,
                            finalMinutes,
                            focusNotesInput.trim(),
                            totalSeconds,
                            tag = viewModel.attachedTag.value,
                            mode = if (stopSessionType == "stopwatch") "STOPWATCH" else "POMODORO"
                        )

                        if (selectedTask != null) {
                            val updated = selectedTask.copy(actualMinutes = selectedTask.actualMinutes + finalMinutes)
                            viewModel.updateTask(updated)
                            viewModel.attachTaskToTimer(updated)
                        }
                    }
                }
            }

            // Preserve start time and pause ranges before wiping out current session tracking
            com.example.util.FocusTimerManager.recordSessionCompleteOrReset(isSaving = true)

            if (stopSessionType == "timer") {
                viewModel.resetTimer(saveSession = false)
            } else {
                viewModel.resetStopwatch(saveSession = false)
            }
            viewModel.clearPendingFocusReview()
            onSessionStartTimestampChange(null)
            viewModel.setShowElapsedTimeDialog(false)
            viewModel.setFocusNotesInput("")
            viewModel.setTimerImmersive(false)

            isAutoSavedSessionActive = false
            autoSavedRecordId = null
            originalAutoSavedSeconds = 0
            originalAutoSavedMinutes = 0
            originalAutoSavedTask = null

            com.example.util.FocusTimerManager.setGlobalVerificationFocusedTimeSeconds(totalSeconds)
            com.example.util.FocusTimerManager.setGlobalVerificationRevisedTotalMinutes(com.example.util.FocusTimerManager.getTodayFocusMinutes())
            com.example.util.FocusTimerManager.setGlobalVerificationRevisedTotalSeconds(com.example.util.FocusTimerManager.getTodayFocusSeconds())
            if (com.example.util.FocusTimerManager.verifiedSessionStartMs.value == null) {
                com.example.util.FocusTimerManager.setVerifiedSessionStartMs(com.example.util.StableTime.currentTimeMillis() - totalSeconds * 1000L)
            }
            com.example.util.FocusTimerManager.setShowGlobalVerificationDialog(true)
        }

        Dialog(onDismissRequest = { saveAndCloseElapsedTimeSession() }) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF151515)),
                border = BorderStroke(1.dp, Color(0xFF333333))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Confirmation Needed",
                        tint = WaterBlue,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Confirm Focused Time",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val formattedDurationString = if (stoppedElapsedSeconds >= 3600) {
                        "${stoppedElapsedSeconds / 3600}h ${(stoppedElapsedSeconds % 3600) / 60}m ${stoppedElapsedSeconds % 60}s"
                    } else if (stoppedElapsedSeconds >= 60) {
                        "${stoppedElapsedSeconds / 60}m ${stoppedElapsedSeconds % 60}s"
                    } else {
                        "${stoppedElapsedSeconds}s"
                    }
                    Text(
                        text = "Total Session Focus: $formattedDurationString",
                        color = WaterBlue,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Do you confirm you focused for this much time?",
                        color = Color.Gray,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.Top
                    ) {
                        // Hours Column
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Hours", color = Color.Gray, fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            IconButton(
                                onClick = { viewModel.setEditHoursInput(editHoursInput + 1) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Increase", tint = Color.White)
                            }
                            Text(
                                text = "$editHoursInput",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            IconButton(
                                onClick = { if (editHoursInput > 0) viewModel.setEditHoursInput(editHoursInput - 1) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Decrease", tint = Color.White)
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Colon 1
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(modifier = Modifier.height(50.dp))
                            Text(":", color = Color.Gray, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Minutes Column
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Minutes", color = Color.Gray, fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            IconButton(
                                onClick = { if (editMinutesInput < 59) viewModel.setEditMinutesInput(editMinutesInput + 1) else viewModel.setEditMinutesInput(0) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Increase", tint = Color.White)
                            }
                            Text(
                                text = String.format("%02d", editMinutesInput),
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            IconButton(
                                onClick = { if (editMinutesInput > 0) viewModel.setEditMinutesInput(editMinutesInput - 1) else viewModel.setEditMinutesInput(59) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Decrease", tint = Color.White)
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Colon 2
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(modifier = Modifier.height(50.dp))
                            Text(":", color = Color.Gray, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Seconds Column
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Seconds", color = Color.Gray, fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            IconButton(
                                onClick = { if (editSecondsInput < 59) viewModel.setEditSecondsInput(editSecondsInput + 1) else viewModel.setEditSecondsInput(0) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Increase", tint = Color.White)
                            }
                            Text(
                                text = String.format("%02d", editSecondsInput),
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            IconButton(
                                onClick = { if (editSecondsInput > 0) viewModel.setEditSecondsInput(editSecondsInput - 1) else viewModel.setEditSecondsInput(59) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Decrease", tint = Color.White)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    OutlinedTextField(
                        value = focusNotesInput,
                        onValueChange = { viewModel.setFocusNotesInput(it) },
                        label = { Text("What did you focus on?", fontSize = 10.sp) },
                        placeholder = { Text("List tasks, thoughts, or reflections here...", fontSize = 12.sp, color = Color.Gray) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                            focusedBorderColor = WaterBlue
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp),
                        maxLines = 4,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp)
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { discardElapsedTimeSession() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.15f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Discard", color = Color.White, fontSize = 12.sp)
                        }

                        Button(
                            onClick = { saveAndCloseElapsedTimeSession() },
                            colors = ButtonDefaults.buttonColors(containerColor = WaterBlue),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Text("Yes, Record", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun TagSelectionDialog(
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    val focusTags by viewModel.focusTags.collectAsState()

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(400.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF151515)),
            border = BorderStroke(1.dp, Color(0xFF333333))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Select Focus Tag",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Choose a tag category to classify your focused block",
                    color = Color.Gray,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (focusTags.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Info, contentDescription = "Info", tint = Color.DarkGray, modifier = Modifier.size(32.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No custom tags created yet. You can add them in settings!",
                                color = Color.Gray,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(focusTags) { tag ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1E1E1E))
                                        .clickable {
                                            viewModel.attachTagToTimer(tag)
                                            onDismiss()
                                        }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Tag, contentDescription = "Tag", tint = WaterBlue, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = tag,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222222), contentColor = Color.LightGray),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Text("Cancel", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun TaskSelectionDialog(
    viewModel: AppViewModel,
    tasks: List<Task>,
    isTabFocusTimerSelected: Boolean,
    sessionStartTimestamp: Long?,
    onDismiss: () -> Unit
) {
    var taskSearchQuery by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF151515)),
            border = BorderStroke(1.dp, Color(0xFF333333))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Choose Focus Target",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Select an existing task to link focus times dynamically",
                    color = Color.Gray,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = taskSearchQuery,
                    onValueChange = { taskSearchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    placeholder = { Text("Search task lists...", color = Color.Gray, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = Color.LightGray) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = WaterBlue,
                        unfocusedBorderColor = Color(0xFF444444),
                        focusedContainerColor = Color(0xFF0F0F0F),
                        unfocusedContainerColor = Color(0xFF0F0F0F)
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                val filteredTasks = remember(tasks, taskSearchQuery) {
                    tasks.filter {
                        !it.isCompleted &&
                        (it.title.contains(taskSearchQuery, ignoreCase = true) ||
                         it.description.contains(taskSearchQuery, ignoreCase = true))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (filteredTasks.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Info, contentDescription = "Info", tint = Color.DarkGray, modifier = Modifier.size(32.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (taskSearchQuery.isEmpty()) "No active tasks in system" else "No matching tasks found",
                                color = Color.Gray,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredTasks) { task ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1E1E1E))
                                        .clickable {
                                            viewModel.attachTaskToTimer(task)
                                            viewModel.setShowTaskSelectionDialog(false)
                                            if (sessionStartTimestamp == null) {
                                                viewModel.setSessionStartTimestamp(com.example.util.StableTime.currentTimeMillis())
                                                if (isTabFocusTimerSelected) {
                                                    viewModel.startTimer()
                                                } else {
                                                    viewModel.startStopwatch()
                                                }
                                            }
                                            viewModel.setTimerImmersive(true)
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = task.title,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${task.listCategory} • Prior: ${task.priority}",
                                                color = Color.Gray,
                                                fontSize = 10.sp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color(0xFF102535))
                                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "Linked: ${task.actualMinutes}m",
                                                    color = WaterBlue,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Select", tint = Color.LightGray)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            viewModel.attachTaskToTimer(null)
                            viewModel.setShowTaskSelectionDialog(false)
                            if (sessionStartTimestamp == null) {
                                viewModel.setSessionStartTimestamp(com.example.util.StableTime.currentTimeMillis())
                                if (isTabFocusTimerSelected) {
                                    viewModel.startTimer()
                                } else {
                                    viewModel.startStopwatch()
                                }
                            }
                            viewModel.setTimerImmersive(true)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.15f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("General Focus", fontSize = 12.sp, color = Color.White)
                    }

                    Button(
                        onClick = { viewModel.setShowTaskSelectionDialog(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = WaterBlue),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Close", fontSize = 12.sp, color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun FocusRankMilestoneDialog(
    viewModel: AppViewModel,
    popupData: com.example.ui.FocusRankPopupData,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("rank_motivation_popup"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF151515)),
            border = BorderStroke(1.2.dp, WaterBlue.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(WaterBlue.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = "Rank Achievements",
                        tint = WaterBlue,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Daily Focus Milestone",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Calculated comparing your effort yesterday",
                    color = Color.Gray,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0F0F0F), RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Yesterday Rank",
                            color = Color.Gray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "#${popupData.yesterdayRank}",
                            color = WaterBlue,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "out of ${popupData.totalPeersCount} peers",
                            color = Color.Gray,
                            fontSize = 10.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(40.dp)
                            .background(Color(0xFF222222))
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Yesterday Focus",
                            color = Color.Gray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = popupData.yesterdayFocusedTimeStr,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = popupData.motivationalMessage,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WaterBlue.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                        .border(BorderStroke(0.5.dp, WaterBlue.copy(alpha = 0.15f)), RoundedCornerShape(12.dp))
                        .padding(16.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dismiss_rank_popup_btn")
                ) {
                    Text(
                        text = "Let's Do It!",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}


@Composable
fun androidx.compose.foundation.layout.ColumnScope.FriendHistoryDetailsContent(
    viewModel: AppViewModel,
    peer: PeerFocusInfo,
    allUsers: Map<String, com.example.api.UserRemote>,
    selectedFilter: String,
    targetDates: List<String>,
    todayStr: String,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val WaterBlue = Color(0xFF38BDF8)
    val yesterdayHistoryText by viewModel.friendYesterdayHistory.collectAsStateWithLifecycle()

    val targetUser = allUsers[peer.username]
    val lastUpdated = targetUser?.lastUpdatedTimestamp ?: 0L
    val lastUpdatedDateStr = if (lastUpdated > 0) {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date(lastUpdated))
    } else {
        ""
    }
    val isPeerStale = !peer.isMe && lastUpdatedDateStr.isNotEmpty() && lastUpdatedDateStr != todayStr

    val rawFriendRecords = if (isPeerStale) emptyList() else (targetUser?.todaysFocusRecords ?: emptyList())

    // Retrieve/generate records for all dates in target range
    val friendRecords = remember(peer.username, selectedFilter, rawFriendRecords, isPeerStale) {
        val recordsList = mutableListOf<FocusRecord>()
        val sdfTime = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())

        val allPeerRecords = if (peer.isMe) {
            emptyList()
        } else {
            FocusTimerManager.loadPeerFocusRecords(context, peer.username)
        }

        val detailDates = targetDates

        detailDates.forEach { dateStr ->
            val isTodayDate = dateStr == todayStr

            if (isTodayDate) {
                if (peer.isMe) {
                    recordsList.addAll(FocusTimerManager.focusRecords.value.filter { it.dateString == todayStr })
                    // Also add live active session if running
                    val isRunning = FocusTimerManager.isTimerRunning.value || FocusTimerManager.isStopwatchActive.value || FocusTimerManager.accumulatedSessionTimeMs.value > 0L
                    if (isRunning) {
                        val activeSecs = if (FocusTimerManager.isTimerRunning.value) {
                            FocusTimerManager.cumulativeSessionFocusSeconds.value
                        } else {
                            FocusTimerManager.stopwatchSeconds.value
                        }
                        if (activeSecs > 0) {
                            val formatter = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())
                            val durationMins = activeSecs / 60
                            val startTimeStr = formatter.format(java.util.Date(System.currentTimeMillis() - activeSecs * 1000L))
                            val endTimeStr = "Now"
                            recordsList.add(
                                FocusRecord(
                                    startTime = startTimeStr,
                                    endTime = endTimeStr,
                                    taskTitle = FocusTimerManager.attachedTask.value?.title ?: "Active Session",
                                    durationMinutes = durationMins,
                                    dateString = todayStr,
                                    notes = "In Progress...",
                                    durationSeconds = activeSecs
                                )
                            )
                        }
                    }
                } else if (rawFriendRecords.isNotEmpty()) {
                    recordsList.addAll(rawFriendRecords)
                    // Also add live active session if they are focusing
                    if (targetUser != null && (targetUser.isFocusing == true || targetUser.focusStatus == "paused")) {
                        val lastResume = targetUser.lastResumeTimeMs
                        val startMs = if (lastResume != null) {
                            lastResume - (targetUser.accumulatedTimeMs ?: 0L)
                        } else {
                            System.currentTimeMillis() - (targetUser.accumulatedTimeMs ?: 0L)
                        }
                        val currentChunkMs = if (lastResume != null) {
                            System.currentTimeMillis() - lastResume
                        } else {
                            0L
                        }
                        val totalMs = (targetUser.accumulatedTimeMs ?: 0L) + maxOf(0L, currentChunkMs)
                        val activeSecs = (totalMs / 1000).toInt()
                        if (activeSecs > 0) {
                            val formatter = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())
                            val durationMins = activeSecs / 60
                            val startTimeStr = formatter.format(java.util.Date(startMs))
                            val endTimeStr = "Now"
                            recordsList.add(
                                FocusRecord(
                                    startTime = startTimeStr,
                                    endTime = endTimeStr,
                                    taskTitle = targetUser.currentTaskTitle ?: "Active Session",
                                    durationMinutes = durationMins,
                                    dateString = todayStr,
                                    notes = "In Progress...",
                                    durationSeconds = activeSecs,
                                    tag = targetUser.currentTag ?: ""
                                )
                            )
                        }
                    }
                }
            } else {
                if (peer.isMe) {
                    recordsList.addAll(FocusTimerManager.focusRecords.value.filter { it.dateString == dateStr })
                } else {
                    val peerRecs = allPeerRecords.filter { it.dateString == dateStr }
                    if (peerRecs.isNotEmpty()) {
                        recordsList.addAll(peerRecs)
                    }
                }
            }
        }
        recordsList.sortByDescending { it.startTime }
        recordsList
    }

    // Header with back arrows and close
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                contentDescription = "Back to friends list",
                tint = WaterBlue,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        UserAvatar(emojiOrBase64 = peer.emoji, size = 24.dp, fontSize = 20.sp)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = peer.displayName,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "(@${peer.username})",
                    color = Color.Gray,
                    fontSize = 11.sp
                )
            }
            val friendStatusText = when (peer.focusStatus) {
                "focusing" -> "Live Focusing Now"
                "paused" -> "Paused"
                "break" -> "On a Break"
                else -> "Currently Idle"
            }
            val friendStatusColor = when (peer.focusStatus) {
                "focusing" -> Color(0xFF2E7D32)
                "paused" -> Color(0xFFFFA726)
                "break" -> Color(0xFF4CAF50)
                else -> Color.Gray
            }
            Text(
                text = friendStatusText,
                color = friendStatusColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close details",
                tint = Color.LightGray,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        yesterdayHistoryText?.let { text ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                border = BorderStroke(1.dp, Color(0xFF333333)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "📜 Yesterday's Compiled History File",
                        fontWeight = FontWeight.Bold,
                        color = WaterBlue,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = text,
                        color = Color.LightGray,
                        fontSize = 11.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF0F0F0F))
                            .padding(8.dp)
                    )
                }
            }
        }

        // Chronological graph view (for today's timeline slice)
        DailyFocusTimelineChrono(focusRecords = friendRecords, selectedDateStr = todayStr)

        // Focus activities summary breakdown card
        FocusSummaryCard(
            focusRecords = friendRecords,
            todayStr = todayStr,
            totalFocusMinutes = friendRecords.sumOf { it.durationMinutes },
            liveAddedMinutes = 0,
            liveAddedSeconds = 0
        )

        // Synced logs list format matching user's page
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141414)),
            border = BorderStroke(1.dp, Color(0xFF222222)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$selectedFilter Session Logs", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
                    Text("${friendRecords.size} sessions", color = Color.Gray, fontSize = 10.sp)
                }
                Spacer(modifier = Modifier.height(12.dp))

                if (friendRecords.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No focus records synced for this period",
                            color = Color.Gray,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        friendRecords.forEach { record ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E1E1E))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(WaterBlue)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(record.taskTitle, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                    Text("${record.startTime} - ${record.endTime}", color = Color.Gray, fontSize = 9.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF1E1E1E))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    LiveRecordDurationText(
                                        record = record,
                                        isFocusing = peer.isFocusing,
                                        isMe = peer.isMe,
                                        peerRemote = targetUser
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222222)),
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Back", color = Color.White)
        }
        Button(
            onClick = onDismiss,
            colors = ButtonDefaults.buttonColors(containerColor = WaterBlue),
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Done", color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun LiveRecordDurationText(
    record: FocusRecord,
    isFocusing: Boolean,
    isMe: Boolean,
    peerRemote: com.example.api.UserRemote?
) {
    if (record.endTime != "Now") {
        Text(
            text = formatRecordDuration(record.durationSeconds, record.durationMinutes),
            color = Color.LightGray,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium
        )
        return
    }

    var durationSeconds by remember(record) {
        mutableStateOf(record.durationSeconds)
    }

    LaunchedEffect(record, isFocusing, isMe, peerRemote) {
        while (true) {
            val delayToNextBoundary = 100L - (com.example.util.TimeEngine.getUniversalTimeMs() % 100)
            kotlinx.coroutines.delay(delayToNextBoundary)
            if (isMe) {
                val currentChunkMs = FocusTimerManager.getCurrentChunkMs()
                val totalMs = FocusTimerManager.accumulatedSessionTimeMs.value + currentChunkMs
                durationSeconds = (totalMs / 1000).toInt()
            } else if (peerRemote != null) {
                val currentChunkMs = if (peerRemote.lastResumeTimeMs != null) {
                    com.example.util.TimeEngine.getUniversalTimeMs() - peerRemote.lastResumeTimeMs
                } else {
                    0L
                }
                val totalMs = (peerRemote.accumulatedTimeMs ?: 0L) + maxOf(0L, currentChunkMs)
                durationSeconds = (totalMs / 1000).toInt()
            }
        }
    }

    Text(
        text = formatRecordDuration(durationSeconds, durationSeconds / 60) + " (In Progress)",
        color = Color(0xFF38BDF8),
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold
    )
}


data class PeerFocusInfo(
    val username: String,
    val displayName: String,
    val emoji: String,
    val isFocusing: Boolean,
    val liveFocusedSeconds: Int,
    val currentTask: String?,
    val currentTag: String? = null,
    val isMe: Boolean = false,
    val focusStatus: String = "idle"
)

@Composable
fun FriendsFocusPill(
    viewModel: AppViewModel,
    onClick: () -> Unit
) {
    val publicPresences by viewModel.publicPresences.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val myUsername = viewModel.currentUsername.collectAsStateWithLifecycle().value ?: ""
    val currentUserRemote by viewModel.currentUserRemote.collectAsStateWithLifecycle()

    val isTimerActive by FocusTimerManager.isTimerRunning.collectAsStateWithLifecycle()
    val isSwActive by FocusTimerManager.isStopwatchActive.collectAsStateWithLifecycle()
    val isFocusPhase by FocusTimerManager.isFocusPhase.collectAsStateWithLifecycle()
    val isMeFocusing = (isTimerActive || isSwActive) && isFocusPhase && FocusTimerManager.pendingFocusReview.value == null

    // Filter active peer users who are focusing using the lightweight presence cards
    val focusingPeers = publicPresences.filter {
        it.key != "admin" &&
        it.key != myUsername &&
        it.value.status == "FOCUSING"
    }

    val focusingAvatars = remember(focusingPeers, isMeFocusing, currentUserRemote, allUsers) {
        val list = mutableListOf<String>()
        if (isMeFocusing) {
            val myAvatar = currentUserRemote?.emoji ?: "👨‍💻"
            list.add(myAvatar)
        }
        focusingPeers.forEach { (username, presence) ->
            val userObj = allUsers[username]
            val av = userObj?.emoji ?: "🎯"
            list.add(av)
        }
        list
    }

    val todayStr = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
    }

    val totalPeersFocusSecs = remember(focusingPeers, allUsers, todayStr) {
        focusingPeers.map { entry ->
            val username = entry.key
            val presenceObj = entry.value
            val peerRemote = allUsers[username]
            
            var maxDeviceTodaySecs = 0
            if (peerRemote != null && peerRemote.devices != null) {
                peerRemote.devices.values.forEach { deviceStat ->
                    if (deviceStat.lastUpdateDate == todayStr) {
                        val devSecs = (deviceStat.todayFocusMs / 1000L).toInt()
                        if (devSecs > maxDeviceTodaySecs) {
                            maxDeviceTodaySecs = devSecs
                        }
                    }
                }
            }
            val completedTodaySecs = maxOf(((presenceObj.todaySavedFocusMs ?: 0L) / 1000L).toInt(), maxDeviceTodaySecs)
            val startMs = presenceObj.lastStartTimestampMs ?: 0L
            val activeChunkSecs = if (startMs > 0) {
                maxOf(0L, (System.currentTimeMillis() - startMs) / 1000L).toInt()
            } else {
                0
            }
            completedTodaySecs + activeChunkSecs
        }.sum()
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(width = 0.8.dp, color = Color.White.copy(alpha = 0.12f), shape = RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("friends_focus_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (focusingAvatars.isEmpty()) {
                Icon(
                    imageVector = Icons.Default.Face,
                    contentDescription = "No one focusing",
                    tint = Color.LightGray.copy(alpha = 0.6f),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "No one focusing",
                    color = Color.LightGray.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    focusingAvatars.forEach { avatar ->
                        UserAvatar(
                            emojiOrBase64 = avatar,
                            fontSize = 14.sp,
                            size = 20.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FriendsFocusDetailsDialog(
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val publicPresences by viewModel.publicPresences.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val showElapsedTimeDialog by viewModel.showElapsedTimeDialog.collectAsState()

    val GoldRank = Color(0xFFFFD700)
    val SilverRank = Color(0xFFC0C0C0)
    val BronzeRank = Color(0xFFCD7F32)
    val WaterBlue = Color(0xFF38BDF8)

    var selectedFilter by remember { mutableStateOf("Today") }
    var filterExpanded by remember { mutableStateOf(false) }
    val filterOptions = listOf("Today", "Past 7 Days", "Past 30 Days", "All Time")

    val todayStr = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
    }

    val days = when (selectedFilter) {
        "Today" -> 1
        "Past 7 Days" -> 7
        "Past 30 Days" -> 30
        "All Time" -> 365
        else -> 1
    }

    val targetDates = remember(selectedFilter, todayStr) {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        val dates = mutableListOf<String>()
        val cal = java.util.Calendar.getInstance()
        for (i in 0 until days) {
            dates.add(sdf.format(cal.time))
            cal.add(java.util.Calendar.DATE, -1)
        }
        dates
    }

    fun getFilterSecondsForUser(
        username: String,
        filter: String,
        isMe: Boolean,
        presence: com.example.api.PublicPresence?,
        currentUnixTime: Long
    ): Int {
        val todayStr = try {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        } catch (e: Exception) {
            "2026-07-15"
        }

        var baseSecs = 0L
        if (isMe) {
            baseSecs = when (filter) {
                "Today" -> {
                    val completedTodaySecs = FocusTimerManager.focusRecords.value.sumOf { FocusTimerManager.getOverlapSecondsForDate(it, todayStr) }
                    val pendingSecs = FocusTimerManager.pendingFocusReview.value?.let { FocusTimerManager.getOverlapSecondsForDate(it, todayStr) } ?: 0
                    (completedTodaySecs + pendingSecs).toLong()
                }
                "Past 7 Days" -> {
                    val limitTimeMs = java.util.Calendar.getInstance().apply {
                        add(java.util.Calendar.DAY_OF_YEAR, -6)
                        set(java.util.Calendar.HOUR_OF_DAY, 0)
                        set(java.util.Calendar.MINUTE, 0)
                        set(java.util.Calendar.SECOND, 0)
                        set(java.util.Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                    val completedSecs = FocusTimerManager.focusRecords.value.sumOf { rec ->
                        val rDateStr = if (rec.dateString.isNotEmpty()) rec.dateString else todayStr
                        val rDate = try { sdf.parse(rDateStr) } catch (e: Exception) { null }
                        if (rDate != null && rDate.time >= limitTimeMs) rec.durationSeconds.toLong() else 0L
                    }
                    val pendingSecs = FocusTimerManager.pendingFocusReview.value?.let { FocusTimerManager.getOverlapSecondsForDate(it, todayStr) } ?: 0
                    completedSecs + pendingSecs
                }
                "Past 30 Days" -> {
                    val limitTimeMs = java.util.Calendar.getInstance().apply {
                        add(java.util.Calendar.DAY_OF_YEAR, -29)
                        set(java.util.Calendar.HOUR_OF_DAY, 0)
                        set(java.util.Calendar.MINUTE, 0)
                        set(java.util.Calendar.SECOND, 0)
                        set(java.util.Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                    val completedSecs = FocusTimerManager.focusRecords.value.sumOf { rec ->
                        val rDateStr = if (rec.dateString.isNotEmpty()) rec.dateString else todayStr
                        val rDate = try { sdf.parse(rDateStr) } catch (e: Exception) { null }
                        if (rDate != null && rDate.time >= limitTimeMs) rec.durationSeconds.toLong() else 0L
                    }
                    val pendingSecs = FocusTimerManager.pendingFocusReview.value?.let { FocusTimerManager.getOverlapSecondsForDate(it, todayStr) } ?: 0
                    completedSecs + pendingSecs
                }
                else -> { // All Time
                    val completedSecs = FocusTimerManager.focusRecords.value.sumOf { it.durationSeconds.toLong() }
                    val pendingSecs = FocusTimerManager.pendingFocusReview.value?.let { FocusTimerManager.getOverlapSecondsForDate(it, todayStr) } ?: 0
                    completedSecs + pendingSecs
                }
            }
        } else {
            val peerRemote = viewModel.allUsers.value[username]
            var maxDeviceSecs = 0L
            if (peerRemote != null && peerRemote.devices != null) {
                peerRemote.devices.values.forEach { deviceStat ->
                    val devSecs = when (filter) {
                        "Today" -> if (deviceStat.lastUpdateDate == todayStr) (deviceStat.todayFocusMs / 1000L) else 0L
                        "Past 7 Days" -> (deviceStat.past7DaysFocusMs / 1000L)
                        "Past 30 Days" -> (deviceStat.past30DaysFocusMs / 1000L)
                        else -> (deviceStat.allTimeFocusMs / 1000L)
                    }
                    if (devSecs > maxDeviceSecs) {
                        maxDeviceSecs = devSecs
                    }
                }
            }
            if (maxDeviceSecs == 0L && filter == "Today" && presence != null) {
                maxDeviceSecs = (presence.todaySavedFocusMs ?: 0L) / 1000L
            }
            baseSecs = maxDeviceSecs
        }

        var liveActiveSecs = 0
        if (isMe) {
            val isLocalFocusing = (FocusTimerManager.isTimerRunning.value || FocusTimerManager.isStopwatchActive.value) && FocusTimerManager.isFocusPhase.value && FocusTimerManager.pendingFocusReview.value == null
            if (isLocalFocusing) {
                val startMs = viewModel.sessionStartTimestamp.value
                liveActiveSecs = if (startMs != null) {
                    FocusTimerManager.getActiveSessionOverlapSeconds(startMs, todayStr)
                } else {
                    val currentChunkMs = FocusTimerManager.getCurrentChunkMs()
                    val totalMs = FocusTimerManager.accumulatedSessionTimeMs.value + currentChunkMs
                    (totalMs / 1000).toInt()
                }
            }
        } else {
            if (presence != null) {
                val isFocusing = presence.status == "FOCUSING"
                val startMs = presence.lastStartTimestampMs ?: 0L
                if (isFocusing && startMs > 0) {
                    liveActiveSecs = maxOf(0L, (currentUnixTime * 1000L - startMs) / 1000L).toInt()
                }
            }
        }

        return (baseSecs + liveActiveSecs).toInt()
    }

    fun formatFocusedSecondsForFilter(seconds: Int, filter: String): String {
        if (filter == "Today") {
            return formatLiveSeconds(seconds)
        } else {
            val hours = seconds / 3600
            val minutes = (seconds % 3600) / 60
            return if (hours > 0) {
                "${hours}h ${minutes}m"
            } else {
                "${minutes}m"
            }
        }
    }

    val currentMeUsername = viewModel.currentUsername.collectAsState().value ?: "me_user"
    val myName = viewModel.currentUserRemote.collectAsState().value?.nickname
        ?: viewModel.currentUserRemote.collectAsState().value?.name
        ?: "Bharathikrishna M"
    val myEmoji = viewModel.currentUserRemote.collectAsState().value?.emoji ?: "👨‍💻"

    val participantInfos = remember(publicPresences, allUsers, selectedFilter, targetDates, currentMeUsername, myName, myEmoji, showElapsedTimeDialog) {
        val keys = mutableSetOf<String>()
        keys.add(currentMeUsername)
        publicPresences.forEach { (username, presence) ->
            if (username != "admin" && 
                username != currentMeUsername
            ) {
                keys.add(username)
            }
        }

        keys.map { username ->
            val isMe = username == currentMeUsername
            val presenceObj = publicPresences[username]
            val peerRemote = allUsers[username]

            val totalFilterSeconds = getFilterSecondsForUser(
                username = username,
                filter = selectedFilter,
                isMe = isMe,
                presence = presenceObj,
                currentUnixTime = System.currentTimeMillis() / 1000
            )

            val displayName = if (isMe) {
                myName
            } else if (peerRemote != null) {
                peerRemote.nickname ?: peerRemote.name ?: username
            } else {
                username
            }

            val emoji = if (isMe) {
                myEmoji
            } else if (peerRemote != null) {
                peerRemote.emoji ?: "🎯"
            } else {
                "🎯"
            }

            val isFocusing = if (isMe) {
                (FocusTimerManager.isTimerRunning.value || FocusTimerManager.isStopwatchActive.value) && FocusTimerManager.isFocusPhase.value && FocusTimerManager.pendingFocusReview.value == null
            } else {
                presenceObj?.status == "FOCUSING" || peerRemote?.focusStatus == "focusing"
            }

            val focusStatus = if (isMe) {
                if (!FocusTimerManager.isFocusPhase.value) {
                    "break"
                } else if (FocusTimerManager.isTimerRunning.value || FocusTimerManager.isStopwatchActive.value) {
                    "focusing"
                } else if (FocusTimerManager.isPaused.value || FocusTimerManager.accumulatedSessionTimeMs.value > 0 || (FocusTimerManager.timerSecondsLeft.value > 0 && FocusTimerManager.timerSecondsLeft.value < FocusTimerManager.timerDurationMinutes.value * 60)) {
                    "paused"
                } else {
                    "idle"
                }
            } else {
                peerRemote?.focusStatus ?: if (presenceObj?.status == "FOCUSING") "focusing" else "idle"
            }

            val currentTask = if (isMe) {
                FocusTimerManager.attachedTask.value?.title
            } else {
                presenceObj?.subject
            }

            val currentTag = if (isMe) {
                FocusTimerManager.attachedTag.value.takeIf { it.isNotEmpty() }
            } else {
                presenceObj?.subject
            }

            PeerFocusInfo(
                username = username,
                displayName = displayName,
                emoji = emoji,
                isFocusing = isFocusing,
                liveFocusedSeconds = totalFilterSeconds,
                currentTask = currentTask,
                currentTag = currentTag,
                isMe = isMe,
                focusStatus = focusStatus
            )
        }.sortedByDescending { it.liveFocusedSeconds }
    }

    var selectedFriendForHistory by remember { mutableStateOf<PeerFocusInfo?>(null) }

    Dialog(onDismissRequest = {
        viewModel.clearFriendYesterdayHistory()
        onDismiss()
    }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f).fillMaxHeight(0.95f)
                .padding(16.dp)
                .testTag("friends_focus_details_dialog"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF101010)),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                if (selectedFriendForHistory == null) {
                    // Title and Icon
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Face,
                            contentDescription = "Friends Focus Details",
                            tint = WaterBlue,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Friends Focus Details",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close details",
                                tint = Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Period Selection Dropdown
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Period Range:",
                            color = Color.Gray,
                            fontSize = 12.sp
                        )

                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                                    .clickable { filterExpanded = true }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedFilter,
                                    color = WaterBlue,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "Select range",
                                    tint = WaterBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = filterExpanded,
                                onDismissRequest = { filterExpanded = false },
                                modifier = Modifier
                                    .background(Color(0xFF141414))
                                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                            ) {
                                filterOptions.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option,
                                                color = if (selectedFilter == option) WaterBlue else Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = if (selectedFilter == option) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            selectedFilter = option
                                            filterExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (participantInfos.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No other users registered",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 350.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(participantInfos) { index, peer ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (peer.isFocusing) WaterBlue.copy(alpha = 0.08f)
                                            else Color.White.copy(alpha = 0.03f)
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (peer.isFocusing) WaterBlue.copy(alpha = 0.25f) else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Rank Number Badge
                                    Text(
                                        text = "#${index + 1}",
                                        color = when (index) {
                                            0 -> GoldRank
                                            1 -> SilverRank
                                            2 -> BronzeRank
                                            else -> Color.Gray
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(28.dp)
                                    )

                                    // Clickable Participant Row
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                selectedFriendForHistory = peer
                                                viewModel.loadFriendYesterdayHistory(peer.username)
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Emoji / Photo
                                        UserAvatar(
                                            emojiOrBase64 = peer.emoji,
                                            size = 36.dp,
                                            fontSize = 18.sp
                                        )

                                        Spacer(modifier = Modifier.width(12.dp))

                                        // Name and task details
                                        Column(
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = if (peer.isMe) "${peer.displayName} (You)" else peer.displayName,
                                                    color = if (peer.isMe) WaterBlue else Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (!peer.isMe) {
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "@${peer.username}",
                                                        color = Color.Gray,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                }
                                                val dotColor = when (peer.focusStatus) {
                                                    "focusing" -> Color(0xFF2E7D32)
                                                    "paused" -> Color(0xFFFFA726)
                                                    "break" -> Color(0xFF4CAF50)
                                                    else -> Color.Gray.copy(alpha = 0.5f)
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(dotColor)
                                                )
                                            }

                                            val subtitleText = when (peer.focusStatus) {
                                                "focusing" -> peer.currentTask?.let { "Focusing on: $it" } ?: "Focusing"
                                                "paused" -> peer.currentTask?.let { "Paused: $it" } ?: "Paused"
                                                "break" -> "On a Break"
                                                else -> "Idle"
                                            }

                                            val subtitleColor = when (peer.focusStatus) {
                                                "focusing" -> WaterBlue.copy(alpha = 0.8f)
                                                "paused" -> Color(0xFFFFA726).copy(alpha = 0.8f)
                                                "break" -> Color(0xFF66BB6A).copy(alpha = 0.8f)
                                                else -> Color.Gray
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = subtitleText,
                                                    color = subtitleColor,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                                if (!peer.currentTag.isNullOrBlank()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .background(WaterBlue.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                                                            .border(0.5.dp, WaterBlue.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                                    ) {
                                                        Text(
                                                            text = peer.currentTag,
                                                            color = WaterBlue,
                                                            fontSize = 8.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Focus Time Summed Over Range
                                    val focusTimeColor = when (peer.focusStatus) {
                                        "focusing" -> WaterBlue
                                        "paused" -> Color(0xFFFFA726)
                                        "break" -> Color(0xFF66BB6A)
                                        else -> Color.LightGray
                                    }
                                    LiveDurationText(
                                        viewModel = viewModel,
                                        baseSeconds = peer.liveFocusedSeconds,
                                        isFocusing = peer.isFocusing,
                                        isMe = peer.isMe,
                                        peerRemote = allUsers[peer.username],
                                        filter = selectedFilter
                                    )

                                    if (!peer.isMe && !peer.isFocusing) {
                                        Spacer(modifier = Modifier.width(8.dp))

                                        val remainingCooldown = viewModel.getBellCooldownRemaining(peer.username)
                                        val isOnCooldown = remainingCooldown > 0

                                        IconButton(
                                            onClick = {
                                                viewModel.ringFriendBell(
                                                    targetUsername = peer.username,
                                                    onSuccess = {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            "Rang focus bell for ${peer.displayName}! 🔔",
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    },
                                                    onError = { error ->
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            error,
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                )
                                            },
                                            modifier = Modifier.size(24.dp),
                                            enabled = !isOnCooldown
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Notifications,
                                                contentDescription = "Remind friend to focus",
                                                tint = if (isOnCooldown) Color.Gray.copy(alpha = 0.5f) else WaterBlue,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = WaterBlue),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Done", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                } else {
                    FriendHistoryDetailsContent(
                        viewModel = viewModel,
                        peer = selectedFriendForHistory!!,
                        allUsers = allUsers,
                        selectedFilter = selectedFilter,
                        targetDates = targetDates,
                        todayStr = todayStr,
                        onBack = {
                            selectedFriendForHistory = null
                            viewModel.clearFriendYesterdayHistory()
                        },
                        onDismiss = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
fun LiveDurationText(
    viewModel: AppViewModel,
    baseSeconds: Int,
    isFocusing: Boolean,
    isMe: Boolean,
    peerRemote: com.example.api.UserRemote?,
    filter: String
) {
    val systemTodayStr = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date()) }

    var liveSeconds by remember(baseSeconds, isFocusing, isMe, peerRemote) {
        val initialSecs = if (isFocusing && !isMe && peerRemote != null) {
            val currentUnixTime = System.currentTimeMillis() / 1000
            val completedTodaySecs = peerRemote.todaysFocusRecords?.sumOf { FocusTimerManager.getOverlapSecondsForDate(it, systemTodayStr) } ?: 0
            
            if (peerRemote.lastResumeTimeMs != null) {
                val currentChunkMs = (currentUnixTime * 1000) - peerRemote.lastResumeTimeMs!!
                val totalMs = (peerRemote.accumulatedTimeMs ?: 0L) + maxOf(0L, currentChunkMs)
                completedTodaySecs + (totalMs / 1000).toInt()
            } else {
                completedTodaySecs + ((peerRemote.accumulatedTimeMs ?: 0L) / 1000).toInt()
            }
        } else {
            baseSeconds
        }
        mutableStateOf(initialSecs)
    }

    LaunchedEffect(isFocusing, isMe, peerRemote) {
        if (isFocusing) {
            while (true) {
                val delayToNextBoundary = 100L - (com.example.util.TimeEngine.getUniversalTimeMs() % 100)
                kotlinx.coroutines.delay(delayToNextBoundary)
                val currentUnixTime = com.example.util.TimeEngine.getUniversalTimeMs() / 1000
                if (isMe) {
                    val isLocalFocusing = (FocusTimerManager.isTimerRunning.value || FocusTimerManager.isStopwatchActive.value) && FocusTimerManager.isFocusPhase.value && FocusTimerManager.pendingFocusReview.value == null
                    val completedTodaySecs = FocusTimerManager.focusRecords.value.sumOf { FocusTimerManager.getOverlapSecondsForDate(it, systemTodayStr) }
                    val pendingSecs = FocusTimerManager.pendingFocusReview.value?.let { FocusTimerManager.getOverlapSecondsForDate(it, systemTodayStr) } ?: 0
                    val activeSessionOverlap = if (isLocalFocusing) {
                        val startMs = viewModel.sessionStartTimestamp.value
                        if (startMs != null) {
                            FocusTimerManager.getActiveSessionOverlapSeconds(startMs, systemTodayStr)
                        } else {
                            val currentChunkMs = FocusTimerManager.getCurrentChunkMs()
                            val totalMs = FocusTimerManager.accumulatedSessionTimeMs.value + currentChunkMs
                            (totalMs / 1000).toInt()
                        }
                    } else 0
                    liveSeconds = completedTodaySecs + pendingSecs + activeSessionOverlap
                } else if (peerRemote != null) {
                    val completedTodaySecs = peerRemote.todaysFocusRecords?.sumOf { FocusTimerManager.getOverlapSecondsForDate(it, systemTodayStr) } ?: 0
                    if (peerRemote.lastResumeTimeMs != null) {
                        val currentChunkMs = (currentUnixTime * 1000) - peerRemote.lastResumeTimeMs!!
                        val totalMs = (peerRemote.accumulatedTimeMs ?: 0L) + maxOf(0L, currentChunkMs)
                        liveSeconds = completedTodaySecs + (totalMs / 1000).toInt()
                    } else {
                        liveSeconds = completedTodaySecs + ((peerRemote.accumulatedTimeMs ?: 0L) / 1000).toInt()
                    }
                }
            }
        }
    }

    Text(
        text = if (filter == "Today") formatLiveSeconds(liveSeconds) else {
            val hours = liveSeconds / 3600
            val minutes = (liveSeconds % 3600) / 60
            if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
        },
        color = if (isFocusing) Color(0xFF38BDF8) else Color.LightGray,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
    )
}

fun formatLiveSeconds(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) {
        String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d", h, m, s)
    } else {
        String.format(java.util.Locale.getDefault(), "%02d:%02d", m, s)
    }
}

fun formatRecordDuration(durationSeconds: Int, durationMinutes: Int): String {
    val secs = if (durationSeconds > 0) durationSeconds else durationMinutes * 60
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val s = secs % 60
    return if (h > 0) {
        String.format(java.util.Locale.getDefault(), "%dh %dm %ds", h, m, s)
    } else if (m > 0) {
        String.format(java.util.Locale.getDefault(), "%dm %ds", m, s)
    } else {
        String.format(java.util.Locale.getDefault(), "%ds", s)
    }
}


@Composable
fun TimerHistoryView(
    viewModel: AppViewModel,
    selectedDateStr: String,
    modifier: Modifier = Modifier
) {
    // State for editing focus session logs
    var editingLogId by remember { mutableStateOf<String?>(null) }
    var showEditLogDialog by remember { mutableStateOf(false) }

    var editTaskTitle by remember { mutableStateOf("") }
    var editStartTime by remember { mutableStateOf("") }
    var editEndTime by remember { mutableStateOf("") }
    var editDurationMins by remember { mutableStateOf("") }
    var editDateString by remember { mutableStateOf("") }
    var editNotes by remember { mutableStateOf("") }
    var editTag by remember { mutableStateOf("") }

    // State for logging focus session manually
    var showManualLogDialog by remember { mutableStateOf(false) }
    var manualTaskTitle by remember { mutableStateOf("") }
    var manualSubjectTag by remember { mutableStateOf("Study") }
    var manualDurationMins by remember { mutableStateOf("") }
    var manualErrorMessage by remember { mutableStateOf<String?>(null) }

    // SEPARATE OVERVIEW AND FOCUS HISTORY PAGE
    var historySubTab by remember { mutableStateOf(0) } // 0 = Timeline & Logs, 1 = Cloud Sync & Devices, 2 = Diagnostics Logs
    var fetchSessionIdInput by remember { mutableStateOf("") }
    var isDirectFetchingSession by remember { mutableStateOf(false) }
    val auditLogs by FocusTimerManager.systemLogs.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current

    val focusRecords by viewModel.focusRecords.collectAsStateWithLifecycle()
    val isFocusPhase by viewModel.isFocusPhase.collectAsStateWithLifecycle()
    val cumulativeSessionFocusSeconds by viewModel.cumulativeSessionFocusSeconds.collectAsStateWithLifecycle()
    val stopwatchSeconds by viewModel.stopwatchSeconds.collectAsStateWithLifecycle()
    val pendingFocusReview by viewModel.pendingFocusReview.collectAsStateWithLifecycle()
    val totalFocusMinutes by viewModel.totalFocusMinutes.collectAsStateWithLifecycle()
    val sessionStartTimestamp by viewModel.sessionStartTimestamp.collectAsStateWithLifecycle()
    val isTimerActive by viewModel.isTimerRunning.collectAsStateWithLifecycle()
    val isStopwatchActive by viewModel.isStopwatchActive.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterTag by remember { mutableStateOf("All") }
    var showFriendsList by remember { mutableStateOf(false) }

    val WaterBlue = Color(0xFF38BDF8)

    val completedSecs = remember(focusRecords, selectedDateStr) {
        focusRecords.sumOf { FocusTimerManager.getOverlapSecondsForDate(it, selectedDateStr) }
    }

    val pendingSecs = remember(pendingFocusReview, selectedDateStr) {
        pendingFocusReview?.let { FocusTimerManager.getOverlapSecondsForDate(it, selectedDateStr) } ?: 0
    }

    val todayStr = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
    val optimisticTodaySecs = viewModel.optimisticTodayFocusSeconds.collectAsState().value
    val myTodaySeconds = remember(completedSecs, pendingSecs, selectedDateStr, isFocusPhase, sessionStartTimestamp, pendingFocusReview, isTimerActive, isStopwatchActive, optimisticTodaySecs, todayStr) {
        val activeSecs = if (isFocusPhase && pendingFocusReview == null && selectedDateStr == todayStr) {
            if ((isTimerActive || isStopwatchActive) && sessionStartTimestamp != null) {
                FocusTimerManager.getActiveSessionOverlapSeconds(sessionStartTimestamp!!, selectedDateStr)
            } else {
                cumulativeSessionFocusSeconds + stopwatchSeconds
            }
        } else {
            0
        }
        val base = completedSecs + pendingSecs + activeSecs
        if (optimisticTodaySecs != null && selectedDateStr == todayStr) {
            maxOf(base, optimisticTodaySecs.toInt())
        } else {
            base
        }
    }

    val availableTags = remember(focusRecords) {
        val tags = focusRecords.map { it.tag.trim() }.filter { it.isNotEmpty() }.distinct()
        listOf("All") + tags
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Modern Pill-Shaped Tab Selector
        TabRow(
            selectedTabIndex = historySubTab,
            containerColor = Color(0xFF0F0F12),
            contentColor = WaterBlue,
            divider = { Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F24))) }
        ) {
            Tab(
                selected = historySubTab == 0,
                onClick = { historySubTab = 0 },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text("Timeline & Logs", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                },
                selectedContentColor = Color.White,
                unselectedContentColor = Color.Gray
            )
            Tab(
                selected = historySubTab == 1,
                onClick = { historySubTab = 1 },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text("Cloud Vault", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                },
                selectedContentColor = Color.White,
                unselectedContentColor = Color.Gray
            )
            Tab(
                selected = historySubTab == 2,
                onClick = { historySubTab = 2 },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text("Audit Logs", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                },
                selectedContentColor = Color.White,
                unselectedContentColor = Color.Gray
            )
        }

        fun getLocalTagColor(tag: String): Color {
            return when (tag.lowercase().trim()) {
                "study" -> Color(0xFF38BDF8) // WaterBlue
                "work" -> Color(0xFF10B981) // Green
                "coding" -> Color(0xFFF59E0B) // Amber / Orange
                "personal" -> Color(0xFFEC4899) // Pink
                "sleep" -> Color(0xFF8B5CF6) // Violet / Deep Purple
                "wasted" -> Color(0xFFEF4444) // Red
                else -> Color(0xFF38BDF8) // Fallback WaterBlue
            }
        }

        when (historySubTab) {
            0 -> {
                // TAB 0: Timeline, Allocation Residual & Local Searchable Logs
                
                // 1. Beautiful Vertical Calendar Day Schedule Timeline & Analytics Allocation Table
                VerticalCalendarTimelineView(
                    focusRecords = focusRecords,
                    selectedDateStr = selectedDateStr,
                    viewModel = viewModel,
                    myTodaySeconds = myTodaySeconds,
                    onLogManuallyClick = {
                        manualTaskTitle = ""
                        manualSubjectTag = "Study"
                        manualDurationMins = ""
                        manualErrorMessage = null
                        showManualLogDialog = true
                    }
                )

                // 2. Expandable Friends Activity Leaderboard Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF101014)),
                    border = BorderStroke(1.dp, Color(0xFF1F1F24)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showFriendsList = !showFriendsList },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.People,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Friends Social Focus Board",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Icon(
                                imageVector = if (showFriendsList) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = Color.Gray,
                                modifier = Modifier.size(18.dp)
                              )
                        }
                        if (showFriendsList) {
                            Spacer(modifier = Modifier.height(14.dp))
                            FriendsFocusLeaderboardTable(
                                viewModel = viewModel,
                                selectedDateStr = selectedDateStr,
                                myTodaySeconds = myTodaySeconds
                            )
                        }
                    }
                }
            }

            1 -> {
                // TAB 1: Cloud Sync, Misalignment Recalibration & Direct Fetch
                val isRefreshing by viewModel.isRefreshingHistory.collectAsStateWithLifecycle()
                
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("sync_vault_header_card"),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131317)),
                    border = BorderStroke(1.dp, Color(0xFF1F1F24)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Cloud Session Vault Sync",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Ingest remote history updates and prune deleted sessions securely.",
                                    color = Color.Gray,
                                    fontSize = 9.5.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    viewModel.triggerHistoryPullAndSync(context)
                                },
                                enabled = !isRefreshing,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF1E1E24),
                                    contentColor = WaterBlue
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(32.dp).testTag("sync_vault_button")
                            ) {
                                if (isRefreshing) {
                                    androidx.compose.material3.CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        color = WaterBlue,
                                        strokeWidth = 1.5.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Sync",
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Sync", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F24)))
                        Spacer(modifier = Modifier.height(14.dp))

                        // Connected Devices Panel
                        Text(
                            text = "Connected Devices & Multi-Device Sync Tracker",
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Real-time audit tracking across connected devices and automatic calculation misalignment resolution.",
                            color = Color.Gray,
                            fontSize = 9.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
                        val currentUsername by viewModel.currentUsername.collectAsStateWithLifecycle()
                        val myUserRemote = currentUsername?.let { allUsers[it] }
                        val devicesMap = myUserRemote?.devices ?: emptyMap()
                        val prefs = context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
                        val localUploadStatus = prefs.getString("local_device_upload_status", "COMPLETED") ?: "COMPLETED"

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0F0F12), RoundedCornerShape(8.dp))
                                .border(1.dp, Color(0xFF1F1F24), RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("DEVICE NAME", color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                Text("TODAY FOCUS", color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                Text("UPLOAD STATUS", color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            }

                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F24)))

                            // Local Device Row
                            val localFocusSecs = com.example.util.FocusTimerManager.getTodayFocusSeconds()
                            val localFocusMins = localFocusSecs / 60
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${android.os.Build.MODEL ?: "This Android Device"} (Local)",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${localFocusMins}m",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = localUploadStatus,
                                    color = if (localUploadStatus == "PENDING") Color(0xFFFFB300) else Color(0xFF4CAF50),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .background(
                                            (if (localUploadStatus == "PENDING") Color(0xFFFFB300) else Color(0xFF4CAF50)).copy(alpha = 0.1f),
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }

                            // Remote Devices Rows
                            var hasRemoteDevice = false
                            var mismatchDetected = false
                            var otherDeviceUploading = false

                            devicesMap.forEach { (deviceId, stats) ->
                                val myDeviceId = com.example.util.DeviceIdProvider.getDeviceId(context)
                                if (deviceId != myDeviceId) {
                                    hasRemoteDevice = true
                                    val remoteFocusMins = stats.todayFocusMs / 1000 / 60
                                    if (remoteFocusMins != localFocusMins.toLong()) {
                                        mismatchDetected = true
                                    }
                                    if (stats.uploadStatus == "PENDING") {
                                        otherDeviceUploading = true
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stats.deviceName ?: "Connected Device",
                                            color = Color.LightGray,
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            text = "${remoteFocusMins}m",
                                            color = Color.LightGray,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val upStatus = stats.uploadStatus ?: "COMPLETED"
                                        Text(
                                            text = upStatus,
                                            color = if (upStatus == "PENDING") Color(0xFFFFB300) else Color(0xFF4CAF50),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier
                                                .background(
                                                    (if (upStatus == "PENDING") Color(0xFFFFB300) else Color(0xFF4CAF50)).copy(alpha = 0.1f),
                                                    RoundedCornerShape(4.dp)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            if (!hasRemoteDevice) {
                                Text(
                                    text = "No other devices connected to this account today.",
                                    color = Color.DarkGray,
                                    fontSize = 9.sp,
                                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp)
                                )
                            }

                            if (mismatchDetected) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF221111), RoundedCornerShape(6.dp))
                                        .border(1.dp, Color(0xFFFF5555).copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFFFF5555), modifier = Modifier.size(14.dp))
                                    Text(
                                        text = if (otherDeviceUploading) {
                                            "Focus mismatch detected! Waiting for other devices to finish uploading before recalibrating..."
                                        } else {
                                            "Focus total mismatch detected! Click the deep alignment audit below to heal."
                                        },
                                        color = Color(0xFFFF8888),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        var recalibrationMessage by remember { mutableStateOf<String?>(null) }
                        var isRecalibrating by remember { mutableStateOf(false) }

                        Button(
                            onClick = {
                                isRecalibrating = true
                                viewModel.triggerManualRecalibration { result ->
                                    isRecalibrating = false
                                    recalibrationMessage = result
                                }
                            },
                            enabled = !isRecalibrating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1E1E24),
                                contentColor = Color(0xFF4CAF50)
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                        ) {
                            if (isRecalibrating) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    color = Color(0xFF4CAF50),
                                    strokeWidth = 1.5.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Auditing & Recalibrating...", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Deep Audit & Align Focus", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        recalibrationMessage?.let { msg ->
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = msg,
                                color = if (msg.startsWith("Failed") || msg.contains("deferred") || msg.contains("paused") || msg.contains("aborted")) Color(0xFFFF5555) else Color(0xFF4CAF50),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF131317), RoundedCornerShape(6.dp))
                                    .border(1.dp, Color(0xFF1F1F24), RoundedCornerShape(6.dp))
                                    .padding(8.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1F1F24)))
                        Spacer(modifier = Modifier.height(14.dp))

                        // Fetch record block
                        Text(
                            text = "Check & Fetch Specific Focus Record",
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Enter a specific Session ID to directly pull, verify and locally import that focus record from Firestore.",
                            color = Color.Gray,
                            fontSize = 9.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.OutlinedTextField(
                                value = fetchSessionIdInput,
                                onValueChange = { fetchSessionIdInput = it },
                                placeholder = { Text("e.g. sess_1718293000", color = Color.DarkGray, fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = WaterBlue,
                                    unfocusedBorderColor = Color(0xFF1F1F24),
                                    focusedContainerColor = Color(0xFF0F0F12),
                                    unfocusedContainerColor = Color(0xFF0F0F12)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("direct_fetch_session_id_input"),
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp)
                            )

                            Button(
                                onClick = {
                                    if (fetchSessionIdInput.isBlank()) {
                                        android.widget.Toast.makeText(context, "Please enter a valid Session ID", android.widget.Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    isDirectFetchingSession = true
                                    viewModel.fetchFocusRecordBySessionId(context, fetchSessionIdInput) { record ->
                                        isDirectFetchingSession = false
                                        if (record != null) {
                                            android.widget.Toast.makeText(context, "Successfully fetched and saved session: ${record.record_id}", android.widget.Toast.LENGTH_LONG).show()
                                            fetchSessionIdInput = ""
                                        } else {
                                            android.widget.Toast.makeText(context, "Session ID not found in Firestore!", android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                enabled = !isDirectFetchingSession && fetchSessionIdInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WaterBlue,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .height(46.dp)
                                    .testTag("direct_fetch_submit_btn")
                            ) {
                                if (isDirectFetchingSession) {
                                    androidx.compose.material3.CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color.Black,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Default.Download, contentDescription = "Fetch", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Fetch", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                // TAB 2: System Diagnostic Security & Audit Engine terminal
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0D0D10)),
                    border = BorderStroke(1.dp, Color(0xFF1A1A22)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "System Security & Audit Engine",
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Verifying timer calculations, events, and cloud state saves",
                                    color = Color.Gray,
                                    fontSize = 9.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = {
                                        viewModel.triggerManualAlignmentCheck()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E1E24), contentColor = Color(0xFF4CAF50)),
                                    shape = RoundedCornerShape(6.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text("Align Cloud", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = {
                                        viewModel.clearAuditLogs()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF221111), contentColor = Color(0xFFFF5555)),
                                    shape = RoundedCornerShape(6.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text("Clear", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1A1A22)))

                        if (auditLogs.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("No audit logs recorded yet.", color = Color.DarkGray, fontSize = 11.sp)
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                auditLogs.forEach { log ->
                                    val catColor = when (log.category) {
                                        "BUTTON_PRESS" -> Color(0xFF00ACC1) // Cyan
                                        "FIREBASE_SYNC" -> Color(0xFFFB8C00) // Orange
                                        "STATE_RESTORE" -> Color(0xFF8E24AA) // Purple
                                        "ALARM" -> Color(0xFFE53935) // Red
                                        "SYSTEM" -> Color(0xFF43A047) // Green
                                        else -> Color.Gray
                                    }
                                    val timeStr = java.text.SimpleDateFormat("hh:mm:ss.SSS a", java.util.Locale.getDefault()).format(java.util.Date(log.timestamp))

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFF131317), RoundedCornerShape(6.dp))
                                            .border(1.dp, Color(0xFF1F1F24), RoundedCornerShape(6.dp))
                                            .padding(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = log.event.uppercase(),
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = log.category,
                                                color = catColor,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier
                                                    .background(catColor.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                                                    .border(1.dp, catColor.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = log.details,
                                            color = Color.LightGray,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "TIMESTAMP: $timeStr",
                                            color = Color.DarkGray,
                                            fontSize = 8.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialog to Edit Focus Session Details
    if (showEditLogDialog && editingLogId != null) {
        AlertDialog(
            onDismissRequest = { showEditLogDialog = false },
            title = {
                Text(
                    "Edit Focus Session",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 16.sp
                )
            },
            containerColor = Color(0xFF161616),
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Modify the details for this focus history session:", color = Color.Gray, fontSize = 11.sp)

                    Text("Task / Tag Title", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = editTaskTitle,
                        onValueChange = { editTaskTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = WaterBlue,
                            unfocusedBorderColor = Color(0xFF444444),
                            focusedContainerColor = Color(0xFF0F0F0F),
                            unfocusedContainerColor = Color(0xFF0F0F0F)
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Start Time", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = editStartTime,
                                onValueChange = { editStartTime = it },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = WaterBlue,
                                    unfocusedBorderColor = Color(0xFF444444),
                                    focusedContainerColor = Color(0xFF0F0F0F),
                                    unfocusedContainerColor = Color(0xFF0F0F0F)
                                ),
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("End Time", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = editEndTime,
                                onValueChange = { editEndTime = it },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = WaterBlue,
                                    unfocusedBorderColor = Color(0xFF444444),
                                    focusedContainerColor = Color(0xFF0F0F0F),
                                    unfocusedContainerColor = Color(0xFF0F0F0F)
                                ),
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Duration (Mins)", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = editDurationMins,
                                onValueChange = { editDurationMins = it },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = WaterBlue,
                                    unfocusedBorderColor = Color(0xFF444444),
                                    focusedContainerColor = Color(0xFF0F0F0F),
                                    unfocusedContainerColor = Color(0xFF0F0F0F)
                                ),
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Date (yyyy-MM-dd)", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = editDateString,
                                onValueChange = { editDateString = it },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = WaterBlue,
                                    unfocusedBorderColor = Color(0xFF444444),
                                    focusedContainerColor = Color(0xFF0F0F0F),
                                    unfocusedContainerColor = Color(0xFF0F0F0F)
                                ),
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }

                    Text("Tag / Category", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = editTag,
                        onValueChange = { editTag = it },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = WaterBlue,
                            unfocusedBorderColor = Color(0xFF444444),
                            focusedContainerColor = Color(0xFF0F0F0F),
                            unfocusedContainerColor = Color(0xFF0F0F0F)
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp)
                    )

                    Text("Notes", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = editNotes,
                        onValueChange = { editNotes = it },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = WaterBlue,
                            unfocusedBorderColor = Color(0xFF444444),
                            focusedContainerColor = Color(0xFF0F0F0F),
                            unfocusedContainerColor = Color(0xFF0F0F0F)
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val minsParsed = editDurationMins.trim().toIntOrNull() ?: 0
                        val updated = FocusRecord(
                            startTime = editStartTime.trim(),
                            endTime = editEndTime.trim(),
                            taskTitle = editTaskTitle.trim(),
                            durationMinutes = minsParsed,
                            dateString = editDateString.trim(),
                            notes = editNotes.trim(),
                            durationSeconds = minsParsed * 60,
                            tag = editTag.trim(),
                            id = editingLogId!!
                        )
                        viewModel.updateFocusRecordById(editingLogId!!, updated)
                        showEditLogDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            viewModel.deleteFocusRecordById(editingLogId!!)
                            showEditLogDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White)
                    ) {
                        Text("Delete", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { showEditLogDialog = false },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222222), contentColor = Color.LightGray)
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // Dialog to Log Focus Session Manually
    if (showManualLogDialog) {
        AlertDialog(
            onDismissRequest = { showManualLogDialog = false },
            title = {
                Text(
                    "Log Focus Session",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 16.sp
                )
            },
            containerColor = Color(0xFF161616),
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Enter details to manually record study time (subject to 6-hour daily cap):", color = Color.Gray, fontSize = 11.sp)

                    Text("Task Title", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = manualTaskTitle,
                        onValueChange = { manualTaskTitle = it },
                        placeholder = { Text("e.g. Reading Chapter 4", color = Color.DarkGray, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = WaterBlue,
                            unfocusedBorderColor = Color(0xFF444444),
                            focusedContainerColor = Color(0xFF0F0F0F),
                            unfocusedContainerColor = Color(0xFF0F0F0F)
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp)
                    )

                    Text("Subject / Tag", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = manualSubjectTag,
                        onValueChange = { manualSubjectTag = it },
                        placeholder = { Text("e.g. Study, Work, Coding", color = Color.DarkGray, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = WaterBlue,
                            unfocusedBorderColor = Color(0xFF444444),
                            focusedContainerColor = Color(0xFF0F0F0F),
                            unfocusedContainerColor = Color(0xFF0F0F0F)
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp)
                    )

                    Text("Duration (Mins)", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = manualDurationMins,
                        onValueChange = { manualDurationMins = it },
                        placeholder = { Text("e.g. 45", color = Color.DarkGray, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = WaterBlue,
                            unfocusedBorderColor = Color(0xFF444444),
                            focusedContainerColor = Color(0xFF0F0F0F),
                            unfocusedContainerColor = Color(0xFF0F0F0F)
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp)
                    )

                    if (manualErrorMessage != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = manualErrorMessage!!,
                            color = Color(0xFFF87171),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val mins = manualDurationMins.trim().toIntOrNull()
                        if (mins == null || mins <= 0) {
                            manualErrorMessage = "Please enter a valid positive duration."
                            return@Button
                        }
                        val title = manualTaskTitle.trim().ifEmpty { "Manual Study Session" }
                        val tag = manualSubjectTag.trim().ifEmpty { "Study" }

                        viewModel.logManualStudySession(title, tag, mins) { success, message ->
                            if (success) {
                                showManualLogDialog = false
                                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                            } else {
                                manualErrorMessage = message
                                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black)
                ) {
                    Text("Log", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Button(
                    onClick = { showManualLogDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222222), contentColor = Color.LightGray)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}


@Composable
fun TimerImmersiveContent(
    viewModel: AppViewModel,
    focusTimerDurationMins: Int,
    onShowFriendsDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isVerticalPhone = configuration.screenWidthDp < 600

    val isFocusPhase by viewModel.isFocusPhase.collectAsStateWithLifecycle()
    val isTimerActive by viewModel.isTimerRunning.collectAsStateWithLifecycle()
    val timerSecondsRemaining by viewModel.timerSecondsLeft.collectAsStateWithLifecycle()
    val stopwatchSeconds by viewModel.stopwatchSeconds.collectAsStateWithLifecycle()
    val isStopwatchActive by viewModel.isStopwatchActive.collectAsStateWithLifecycle()
    val isTabFocusTimerSelected by viewModel.isTabFocusTimerSelected.collectAsStateWithLifecycle()
    val wasStartedFromStopwatch by viewModel.wasStartedFromStopwatch.collectAsStateWithLifecycle()
    val cumulativeSessionFocusSeconds by viewModel.cumulativeSessionFocusSeconds.collectAsStateWithLifecycle()
    val selectedTask by viewModel.attachedTask.collectAsStateWithLifecycle()
    val timerDisplayMode by viewModel.timerDisplayMode.collectAsStateWithLifecycle()
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()

    val motivationalQuoteEnabled by viewModel.focusMotivationalQuoteEnabled.collectAsStateWithLifecycle()
    val quoteIntervalMins by viewModel.focusMotivationalQuoteIntervalMins.collectAsStateWithLifecycle()
    val currentQuote by viewModel.currentQuote.collectAsStateWithLifecycle()

    var areControlsVisible by remember { mutableStateOf(true) }
    var isAntiBurnCenteredByTap by remember { mutableStateOf(false) }
    var interactionCounter by remember { mutableStateOf(0) }

    val minutesElapsedTotal = (System.currentTimeMillis() / 60000).toInt()
    val periodIndex = (minutesElapsedTotal / 5) % 4

    LaunchedEffect(viewModel, motivationalQuoteEnabled, quoteIntervalMins) {
        if (motivationalQuoteEnabled) {
            if (viewModel.currentQuote.value.isEmpty()) {
                viewModel.triggerNextMotivationalQuote()
            }
            while (true) {
                delay(quoteIntervalMins * 60 * 1000L)
                viewModel.triggerNextMotivationalQuote()
            }
        }
    }

    LaunchedEffect(periodIndex) {
        isAntiBurnCenteredByTap = false
    }

    var prevIsRunning by remember { mutableStateOf(false) }
    var prevIsPaused by remember { mutableStateOf(false) }
    var prevIsFocusPhase by remember { mutableStateOf(true) }

    val isRunning = isTimerActive || isStopwatchActive

    LaunchedEffect(isRunning, isPaused, isFocusPhase) {
        val focusStartedOrResumed = isRunning && isFocusPhase && !isPaused && (
            !prevIsRunning || prevIsPaused || !prevIsFocusPhase
        )
        if (focusStartedOrResumed) {
            viewModel.setTimerImmersive(true)
            areControlsVisible = false
        } else if (isPaused) {
            areControlsVisible = true
        } else if (!isFocusPhase && prevIsFocusPhase) {
            areControlsVisible = false
        }
        
        prevIsRunning = isRunning
        prevIsPaused = isPaused
        prevIsFocusPhase = isFocusPhase
    }

    LaunchedEffect(areControlsVisible, interactionCounter, isPaused) {
        if (areControlsVisible && !isPaused) {
            delay(10000) // 10 seconds auto-hide
            areControlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    var isDrag = false
                    var dragDirection: String? = null
                    val touchSlop = viewConfiguration.touchSlop
                    var totalDragX = 0f
                    var totalDragY = 0f
                    
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            break
                        }
                        
                        totalDragX = change.position.x - down.position.x
                        totalDragY = change.position.y - down.position.y
                        
                        if (!isDrag) {
                            if (kotlin.math.abs(totalDragX) > touchSlop || kotlin.math.abs(totalDragY) > touchSlop) {
                                isDrag = true
                                dragDirection = if (kotlin.math.abs(totalDragX) > kotlin.math.abs(totalDragY)) {
                                    "horizontal"
                                } else {
                                    "vertical"
                                }
                            }
                        }
                        
                        if (isDrag) {
                            change.consume()
                        }
                    }
                    
                    if (isDrag) {
                        if (dragDirection == "horizontal") {
                            if (kotlin.math.abs(totalDragX) > 80f) {
                                val currentMode = viewModel.timerDisplayMode.value
                                val nextMode = if (currentMode == "digital") "flip" else "digital"
                                viewModel.setTimerDisplayMode(nextMode)
                            }
                        } else if (dragDirection == "vertical") {
                            if (kotlin.math.abs(totalDragY) > 80f) {
                                viewModel.setTimerImmersive(false)
                            }
                        }
                    } else {
                        areControlsVisible = !areControlsVisible
                        isAntiBurnCenteredByTap = true
                        interactionCounter++
                    }
                }
            }
            .padding(24.dp)
    ) {
        // Upper block: Show the focusing people emoji bubble and potential quote below it
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.85f)
                .padding(top = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FriendsFocusPill(
                viewModel = viewModel,
                onClick = onShowFriendsDetails
            )

            if (motivationalQuoteEnabled && currentQuote.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Crossfade(
                    targetState = currentQuote,
                    animationSpec = androidx.compose.animation.core.tween(1500),
                    label = "quote_crossfade"
                ) { targetQuote ->
                    Text(
                        text = "\"$targetQuote\"",
                        color = Color(0xFFFFEB3B).copy(alpha = 0.85f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }

        // Close button fixed at top right corner only
        if (areControlsVisible) {
            IconButton(
                onClick = { viewModel.setTimerImmersive(false) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("exit_immersive_btn")
                    .padding(8.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Exit Immersive", tint = Color.White)
            }
        }

        // Exactly Centered Timer Display
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Task Name (visible only when controls are visible)
            if (areControlsVisible) {
                val displayName = selectedTask?.title ?: "GENERAL FOCUS SPHERE"
                Text(
                    text = displayName.uppercase(),
                    color = Color.LightGray,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            val currentSeconds = if (!isFocusPhase) {
                timerSecondsRemaining
            } else if (isTabFocusTimerSelected) {
                timerSecondsRemaining
            } else {
                stopwatchSeconds
            }

            val isBlinking = !isFocusPhase || isPaused || (isTabFocusTimerSelected && !isFocusPhase)

            if (timerDisplayMode == "flip") {
                RenderFlipDigits(
                    viewModel = viewModel,
                    seconds = currentSeconds,
                    isImmersive = true,
                    isAntiBurnCenteredByTap = isAntiBurnCenteredByTap,
                    isBlinking = isBlinking,
                    isVerticalPhone = isVerticalPhone
                )
                if (!isFocusPhase) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("now u r in a break", color = Color(0xFF81C784), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                }
            } else {
                if (!isFocusPhase) {
                    RenderDigitalDigits(
                        viewModel = viewModel,
                        seconds = timerSecondsRemaining,
                        isImmersive = true,
                        isAntiBurnCenteredByTap = isAntiBurnCenteredByTap,
                        isBlinking = true,
                        isVerticalPhone = isVerticalPhone
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("now u r in a break", color = Color(0xFF81C784), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                } else if (isTabFocusTimerSelected) {
                    RenderDigitalDigits(
                        viewModel = viewModel,
                        seconds = timerSecondsRemaining,
                        isImmersive = true,
                        isAntiBurnCenteredByTap = isAntiBurnCenteredByTap,
                        isBlinking = !isFocusPhase || isPaused,
                        isVerticalPhone = isVerticalPhone
                    )
                } else {
                    RenderDigitalDigits(
                        viewModel = viewModel,
                        seconds = stopwatchSeconds,
                        isImmersive = true,
                        isAntiBurnCenteredByTap = isAntiBurnCenteredByTap,
                        isBlinking = isPaused,
                        isVerticalPhone = isVerticalPhone
                    )
                }
            }

            // Swipe instruction indicator
            if (areControlsVisible) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.alpha(0.6f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(
                                color = if (timerDisplayMode == "digital") Color.White else Color.Gray,
                                shape = CircleShape
                            )
                    )
                    Text(
                        text = "SWIPE TO SWITCH MODE",
                        color = Color.Gray,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(
                                color = if (timerDisplayMode == "flip") Color.White else Color.Gray,
                                shape = CircleShape
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Control buttons row (visible only when controls are visible)
            if (areControlsVisible) {
                val selectedTag by viewModel.attachedTag.collectAsStateWithLifecycle()
                
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    if (isFocusPhase) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TagInterlinkSearchVBar(
                                selectedTag = selectedTag,
                                onClear = { viewModel.attachTagToTimer("") },
                                onClick = { viewModel.setShowTagSelectionDialog(true) },
                                modifier = Modifier.weight(1f)
                            )
                            TaskInterlinkSearchVBar(
                                selectedTask = selectedTask,
                                onClear = { viewModel.attachTaskToTimer(null) },
                                onClick = { viewModel.setShowTaskSelectionDialog(true) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    LiveSessionActionBar(
                        viewModel = viewModel,
                        focusTimerDurationMins = focusTimerDurationMins,
                        isImmersive = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun RenderFlipDigits(
    viewModel: AppViewModel,
    seconds: Int,
    isImmersive: Boolean,
    isAntiBurnCenteredByTap: Boolean,
    isBlinking: Boolean = false,
    isVerticalPhone: Boolean = false
) {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60

    val antiBurnScreenEnabled by viewModel.antiBurnScreenEnabled.collectAsStateWithLifecycle()
    val minutesElapsedTotal = (System.currentTimeMillis() / 60000).toInt()
    val periodIndex = (minutesElapsedTotal / 5) % 4

    val antiBurnOffset = if (antiBurnScreenEnabled && isImmersive && !isAntiBurnCenteredByTap) {
        when (periodIndex) {
            0 -> Modifier.offset(x = (-40).dp, y = (-30).dp)
            1 -> Modifier.offset(x = (40).dp, y = (30).dp)
            2 -> Modifier.offset(x = (30).dp, y = (-40).dp)
            else -> Modifier.offset(x = (-30).dp, y = (40).dp)
        }
    } else {
        Modifier
    }

    val blinkAlpha = if (isBlinking) {
        val infiniteTransition = rememberInfiniteTransition(label = "flip_blink")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 0.2f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "flip_blinkAlpha"
        )
        alpha
    } else {
        1.0f
    }

    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT

    val cardSize = if (isPortrait) {
        if (h > 0) 130.dp else 180.dp
    } else {
        if (h > 0) 95.dp else 125.dp
    }

    val fontSize = if (isPortrait) {
        if (h > 0) 75.sp else 115.sp
    } else {
        if (h > 0) 50.sp else 75.sp
    }

    Box(
        modifier = antiBurnOffset
            .alpha(blinkAlpha)
            .testTag("timer_flip_display")
            .fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        if (isPortrait) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (h > 0) {
                    FlipCard(valueString = String.format(java.util.Locale.US, "%02d", h), cardSize = cardSize, fontSize = fontSize)
                }
                FlipCard(valueString = String.format(java.util.Locale.US, "%02d", m), cardSize = cardSize, fontSize = fontSize)
                FlipCard(valueString = String.format(java.util.Locale.US, "%02d", s), cardSize = cardSize, fontSize = fontSize)
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (h > 0) {
                    FlipCard(valueString = String.format(java.util.Locale.US, "%02d", h), cardSize = cardSize, fontSize = fontSize)
                }
                FlipCard(valueString = String.format(java.util.Locale.US, "%02d", m), cardSize = cardSize, fontSize = fontSize)
                FlipCard(valueString = String.format(java.util.Locale.US, "%02d", s), cardSize = cardSize, fontSize = fontSize)
            }
        }
    }
}

@Composable
fun FlipCard(
    valueString: String,
    cardSize: androidx.compose.ui.unit.Dp,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    androidx.compose.animation.AnimatedContent(
        targetState = valueString,
        transitionSpec = {
            (androidx.compose.animation.slideInVertically { height -> -height } + androidx.compose.animation.fadeIn(animationSpec = tween(150)))
                .togetherWith(androidx.compose.animation.slideOutVertically { height -> height } + androidx.compose.animation.fadeOut(animationSpec = tween(150)))
        },
        label = "flip_card_anim"
    ) { animatedValue ->
        Box(
            modifier = modifier
                .size(cardSize)
                .background(Color.Black, shape = RoundedCornerShape(20.dp))
                .border(BorderStroke(1.dp, Color(0xFF2E2E31)), shape = RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(
                            color = Color(0xFF202022),
                            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.5.dp)
                        .background(Color(0xFF0C0C0D))
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(
                            color = Color(0xFF151517),
                            shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
                        )
                )
            }
            
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = (-4).dp)
                        .size(width = 8.dp, height = 12.dp)
                        .background(Color.Black, shape = RoundedCornerShape(4.dp))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = 4.dp)
                        .size(width = 8.dp, height = 12.dp)
                        .background(Color.Black, shape = RoundedCornerShape(4.dp))
                )
            }

            Text(
                text = animatedValue,
                color = Color(0xFFECECEC),
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = (-2).sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}




@Composable
fun TimerLiveControlContent(
    viewModel: AppViewModel,
    isTablet: Boolean,
    isImmersive: Boolean,
    isAntiBurnCenteredByTap: Boolean,
    globalTodaySeconds: Int,
    focusTimerDurationMins: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val WaterBlue = Color(0xFF38BDF8)

    val isTimerActive by viewModel.isTimerRunning.collectAsStateWithLifecycle()
    val timerSecondsRemaining by viewModel.timerSecondsLeft.collectAsStateWithLifecycle()
    val isFocusPhase by viewModel.isFocusPhase.collectAsStateWithLifecycle()
    val cumulativeSessionFocusSeconds by viewModel.cumulativeSessionFocusSeconds.collectAsStateWithLifecycle()
    val isInBreakMode = !isFocusPhase

    val stopwatchSeconds by viewModel.stopwatchSeconds.collectAsStateWithLifecycle()
    val isStopwatchActive by viewModel.isStopwatchActive.collectAsStateWithLifecycle()
    val isTabFocusTimerSelected by viewModel.isTabFocusTimerSelected.collectAsStateWithLifecycle()
    val wasStartedFromStopwatch by viewModel.wasStartedFromStopwatch.collectAsStateWithLifecycle()
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()

    val isStopwatchOnOrActive = isStopwatchActive || stopwatchSeconds > 0
    val isTimerOnOrActive = isTimerActive || (timerSecondsRemaining < focusTimerDurationMins * 60)

    val waterReminderEnabled by viewModel.waterReminderEnabled.collectAsStateWithLifecycle()
    var soundPlayingNotification by remember { mutableStateOf<String?>(null) }
    val selectedTask by viewModel.attachedTask.collectAsStateWithLifecycle()
    val sessionStartTimestamp by viewModel.sessionStartTimestamp.collectAsStateWithLifecycle()

    Card(
        modifier = modifier.fillMaxSize(),
        colors = CardDefaults.cardColors(containerColor = if (isTablet) Color(0xFF101010) else Color.Black),
        border = if (isTablet) BorderStroke(1.dp, Color(0xFF222222)) else null,
        shape = if (isTablet) RoundedCornerShape(16.dp) else RoundedCornerShape(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isTablet) 18.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Mode Toggles Focus vs Stopwatch
            val shouldShowToggles = if (isTabFocusTimerSelected) {
                !isTimerOnOrActive
            } else {
                !isStopwatchOnOrActive
            }
            if (shouldShowToggles) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .clip(RoundedCornerShape(32.dp))
                        .background(Color(0xFF151515))
                        .border(1.dp, Color(0xFF2A2A2A), RoundedCornerShape(32.dp))
                        .padding(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(28.dp))
                            .background(if (isTabFocusTimerSelected) Color.White.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable { viewModel.setTabFocusTimerSelected(true) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Promodora", color = if (isTabFocusTimerSelected) Color.White else Color.Gray, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(28.dp))
                            .background(if (!isTabFocusTimerSelected) Color.White.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable { viewModel.setTabFocusTimerSelected(false) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Stopwatch", color = if (!isTabFocusTimerSelected) Color.White else Color.Gray, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Numeric display unified for both Timer and Stopwatch
            Box(
                modifier = Modifier.padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (isTabFocusTimerSelected || isInBreakMode) {
                        RenderDigitalDigits(
                            viewModel = viewModel,
                            seconds = timerSecondsRemaining,
                            isImmersive = isImmersive,
                            isAntiBurnCenteredByTap = isAntiBurnCenteredByTap,
                            isBlinking = isInBreakMode || isPaused
                        )
                        Text(
                            text = if (isTimerActive) {
                                if (isInBreakMode) "now u r in a break" else "KEEP FOCUSING"
                            } else {
                                if (isInBreakMode) "now u r in a break" else "STOPPED"
                            },
                            color = if (isTimerActive) {
                                if (isInBreakMode) Color(0xFF81C784) else WaterBlue
                            } else {
                                if (isInBreakMode) Color(0xFF81C784) else Color.Gray
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    } else {
                        RenderDigitalDigits(
                            viewModel = viewModel,
                            seconds = stopwatchSeconds,
                            isImmersive = isImmersive,
                            isAntiBurnCenteredByTap = isAntiBurnCenteredByTap,
                            isBlinking = isPaused
                        )
                        Text(
                            text = if (isStopwatchActive) "KEEP FOCUSING" else "STOPPED",
                            color = if (isStopwatchActive) WaterBlue else Color.Gray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Sound playing visuals
            if (soundPlayingNotification != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, WaterBlue),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = "Active Alarm", tint = WaterBlue, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(soundPlayingNotification ?: "", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Control Actions Bar delegated to unified LiveSessionActionBar
            val isPausedState = isPaused || (!isTimerActive && !isStopwatchActive && isFocusPhase && (
                (wasStartedFromStopwatch && stopwatchSeconds > 0) || 
                (!wasStartedFromStopwatch && timerSecondsRemaining < focusTimerDurationMins * 60)
            ))

            val isIdle = isFocusPhase && !isTimerActive && !isStopwatchActive && !isPausedState

            if (isIdle) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "Focused Today", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(text = formatLiveSeconds(globalTodaySeconds), color = WaterBlue, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                }
                Spacer(modifier = Modifier.height(12.dp))
            } else if (isFocusPhase) {
                val selectedTag by viewModel.attachedTag.collectAsStateWithLifecycle()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TagInterlinkSearchVBar(
                        selectedTag = selectedTag,
                        onClear = { viewModel.attachTagToTimer("") },
                        onClick = { viewModel.setShowTagSelectionDialog(true) },
                        modifier = Modifier.weight(1f)
                    )
                    TaskInterlinkSearchVBar(
                        selectedTask = selectedTask,
                        onClear = { viewModel.attachTaskToTimer(null) },
                        onClick = { viewModel.setShowTaskSelectionDialog(true) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            LiveSessionActionBar(
                viewModel = viewModel,
                focusTimerDurationMins = focusTimerDurationMins,
                isImmersive = false,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}


@Composable
fun RenderDigitalDigits(
    viewModel: AppViewModel,
    seconds: Int,
    isImmersive: Boolean,
    isAntiBurnCenteredByTap: Boolean,
    isBlinking: Boolean = false,
    isVerticalPhone: Boolean = false
) {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60

    val textString = if (isImmersive) {
        if (h > 0) {
            String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, s)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", m, s)
        }
    } else {
        if (seconds >= 3600) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", m, s)
        }
    }

    val antiBurnScreenEnabled by viewModel.antiBurnScreenEnabled.collectAsState()
    val minutesElapsedTotal = (System.currentTimeMillis() / 60000).toInt()
    val periodIndex = (minutesElapsedTotal / 5) % 4

    val antiBurnOffset = if (antiBurnScreenEnabled && isImmersive && !isAntiBurnCenteredByTap) {
        when (periodIndex) {
            0 -> Modifier.offset(x = (-40).dp, y = (-30).dp)
            1 -> Modifier.offset(x = (40).dp, y = (30).dp)
            2 -> Modifier.offset(x = (30).dp, y = (-40).dp)
            else -> Modifier.offset(x = (-30).dp, y = (40).dp)
        }
    } else {
        Modifier
    }

    val blinkAlpha = if (isBlinking) {
        val infiniteTransition = rememberInfiniteTransition(label = "blink")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 0.2f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "blinkAlpha"
        )
        alpha
    } else {
        1.0f
    }

    if (isVerticalPhone) {
        Column(
            modifier = antiBurnOffset.alpha(blinkAlpha).testTag("timer_digital_display"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy((-16).dp)
        ) {
            if (h > 0) {
                Text(
                    text = String.format("%02d", h),
                    color = Color.White,
                    fontSize = 130.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = (-4).sp
                )
            }
            Text(
                text = String.format("%02d", m),
                color = Color.White,
                fontSize = 130.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = (-4).sp
            )
            Text(
                text = String.format("%02d", s),
                color = Color.White,
                fontSize = 130.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = (-4).sp
            )
        }
    } else {
        Text(
            text = textString,
            color = Color.White,
            fontSize = if (isImmersive) 110.sp else 86.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            letterSpacing = (-4).sp,
            modifier = antiBurnOffset
                .alpha(blinkAlpha)
                .testTag("timer_digital_display")
        )
    }
}

@Composable
fun TaskInterlinkSearchVBar(
    selectedTask: Task?,
    onClear: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val WaterBlue = Color(0xFF38BDF8)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111113)),
        border = BorderStroke(1.dp, if (selectedTask != null) WaterBlue.copy(alpha = 0.6f) else Color(0xFF232326))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(
                            color = if (selectedTask != null) WaterBlue.copy(alpha = 0.12f) else Color(0xFF1E1E22),
                            shape = RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selectedTask != null) Icons.Default.Link else Icons.Default.Search,
                        contentDescription = "Link Task",
                        tint = if (selectedTask != null) WaterBlue else Color.Gray,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (selectedTask != null) "LINKED TASK" else "TASK LINK",
                        color = Color.Gray,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = selectedTask?.title ?: "Select...",
                        color = if (selectedTask != null) Color.White else Color.Gray,
                        fontSize = 12.sp,
                        fontWeight = if (selectedTask != null) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            if (selectedTask != null) {
                IconButton(
                    onClick = {
                        onClear()
                    },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear selected task",
                        tint = Color.LightGray.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TagInterlinkSearchVBar(
    selectedTag: String,
    onClear: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val WaterBlue = Color(0xFF38BDF8)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111113)),
        border = BorderStroke(1.dp, if (selectedTag.isNotEmpty()) WaterBlue.copy(alpha = 0.6f) else Color(0xFF232326))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(
                            color = if (selectedTag.isNotEmpty()) WaterBlue.copy(alpha = 0.12f) else Color(0xFF1E1E22),
                            shape = RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Tag,
                        contentDescription = "Select Tag",
                        tint = if (selectedTag.isNotEmpty()) WaterBlue else Color.Gray,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "FOCUS CATEGORY",
                        color = Color.Gray,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = if (selectedTag.isNotEmpty()) selectedTag else "Select...",
                        color = if (selectedTag.isNotEmpty()) Color.White else Color.Gray,
                        fontSize = 12.sp,
                        fontWeight = if (selectedTag.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            if (selectedTag.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onClear()
                    },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear selected tag",
                        tint = Color.LightGray.copy(alpha = 0.6f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun LiveControlTimerBar(
    viewModel: AppViewModel,
    selectedTask: Task?,
    isTimerActive: Boolean,
    sessionStartTimestamp: Long?,
    timerSecondsRemaining: Int,
    focusTimerDurationMins: Int,
    cumulativeSessionFocusSeconds: Int,
    globalTodaySeconds: Int,
    WaterBlue: Color
) {
    val selectedTag by viewModel.attachedTag.collectAsState()

    if (isTimerActive) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TagInterlinkSearchVBar(
                selectedTag = selectedTag,
                onClear = { viewModel.attachTagToTimer("") },
                onClick = { viewModel.setShowTagSelectionDialog(true) },
                modifier = Modifier.weight(1f)
            )
            TaskInterlinkSearchVBar(
                selectedTask = selectedTask,
                onClear = { viewModel.attachTaskToTimer(null) },
                onClick = { viewModel.setShowTaskSelectionDialog(true) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = {
                    viewModel.takeBreakFromPomodoro()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FreeBreakfast, contentDescription = "Break", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Break", color = Color.White, fontSize = 13.sp)
                }
            }

            Button(
                onClick = { viewModel.pauseTimer() },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.15f)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Pause, contentDescription = "Pause", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Pause", color = Color.White, fontSize = 13.sp)
                }
            }

            Button(
                onClick = {
                    viewModel.pauseTimer()
                    viewModel.prepareAndShowEndSessionDialog("timer", cumulativeSessionFocusSeconds)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Stop, contentDescription = "End", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("End", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    } else {
        if (sessionStartTimestamp == null && timerSecondsRemaining == focusTimerDurationMins * 60) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = "Focused Today", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = formatLiveSeconds(globalTodaySeconds), color = WaterBlue, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TagInterlinkSearchVBar(
                    selectedTag = selectedTag,
                    onClear = { viewModel.attachTagToTimer("") },
                    onClick = { viewModel.setShowTagSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
                TaskInterlinkSearchVBar(
                    selectedTask = selectedTask,
                    onClear = { viewModel.attachTaskToTimer(null) },
                    onClick = { viewModel.setShowTaskSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.setTabFocusTimerSelected(true)
                        viewModel.setSessionStartTimestamp(com.example.util.StableTime.currentTimeMillis())
                        viewModel.startTimer()
                        viewModel.setTimerImmersive(true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("start_timer_btn")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Start Focus", modifier = Modifier.size(20.dp), tint = Color.Black)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Start Focus", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.Black)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TagInterlinkSearchVBar(
                    selectedTag = selectedTag,
                    onClear = { viewModel.attachTagToTimer("") },
                    onClick = { viewModel.setShowTagSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
                TaskInterlinkSearchVBar(
                    selectedTask = selectedTask,
                    onClear = { viewModel.attachTaskToTimer(null) },
                    onClick = { viewModel.setShowTaskSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.startTimer(isResuming = true)
                        viewModel.setTimerImmersive(true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Resume", tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Resume", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = {
                        viewModel.pauseTimer()
                        viewModel.prepareAndShowEndSessionDialog("timer", cumulativeSessionFocusSeconds)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Stop, contentDescription = "End", tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("End", color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}


@Composable
fun LiveControlBreakBar(
    viewModel: AppViewModel,
    context: Context,
    wasStartedFromStopwatch: Boolean,
    isTimerActive: Boolean,
    stopwatchSeconds: Int,
    focusTimerDurationMins: Int,
    WaterBlue: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (wasStartedFromStopwatch) {
            Button(
                onClick = {
                    viewModel.startStopwatch(resumeFromBreak = true)
                    viewModel.setTimerImmersive(true)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Resume Stopwatch", tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Resume Stopwatch", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            // Start fresh pomo focus
            Button(
                onClick = {
                    viewModel.startFreshPomodoro(focusTimerDurationMins)
                    viewModel.setTimerImmersive(true)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Start Pomo", tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Start Pomo", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Button(
            onClick = {
                viewModel.skipOrEndBreak(isUserManualEnd = true)
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.weight(1f).height(48.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Stop, contentDescription = "End", tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "End", color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun LiveControlStopwatchBar(
    viewModel: AppViewModel,
    selectedTask: Task?,
    isStopwatchActive: Boolean,
    sessionStartTimestamp: Long?,
    stopwatchSeconds: Int,
    globalTodaySeconds: Int,
    WaterBlue: Color
) {
    val selectedTag by viewModel.attachedTag.collectAsState()

    if (isStopwatchActive) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TagInterlinkSearchVBar(
                selectedTag = selectedTag,
                onClear = { viewModel.attachTagToTimer("") },
                onClick = { viewModel.setShowTagSelectionDialog(true) },
                modifier = Modifier.weight(1f)
            )
            TaskInterlinkSearchVBar(
                selectedTask = selectedTask,
                onClear = { viewModel.attachTaskToTimer(null) },
                onClick = { viewModel.setShowTaskSelectionDialog(true) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = {
                    viewModel.takeBreakFromStopwatch()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FreeBreakfast, contentDescription = "Break", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Break", color = Color.White, fontSize = 13.sp)
                }
            }

            Button(
                onClick = { viewModel.pauseStopwatch() },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.15f)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Pause, contentDescription = "Pause", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Pause", color = Color.White, fontSize = 13.sp)
                }
            }

            Button(
                onClick = {
                    viewModel.pauseStopwatch()
                    viewModel.prepareAndShowEndSessionDialog("stopwatch", stopwatchSeconds)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Stop, contentDescription = "End", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("End", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    } else {
        if (sessionStartTimestamp == null && stopwatchSeconds == 0) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = "Focused Today", color = Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = formatLiveSeconds(globalTodaySeconds), color = WaterBlue, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TagInterlinkSearchVBar(
                    selectedTag = selectedTag,
                    onClear = { viewModel.attachTagToTimer("") },
                    onClick = { viewModel.setShowTagSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
                TaskInterlinkSearchVBar(
                    selectedTask = selectedTask,
                    onClear = { viewModel.attachTaskToTimer(null) },
                    onClick = { viewModel.setShowTaskSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.setTabFocusTimerSelected(false)
                        viewModel.setSessionStartTimestamp(com.example.util.StableTime.currentTimeMillis())
                        viewModel.startStopwatch()
                        viewModel.setTimerImmersive(true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("start_stopwatch_btn")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Start Stopwatch", modifier = Modifier.size(20.dp), tint = Color.Black)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Start Stopwatch", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.Black)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TagInterlinkSearchVBar(
                    selectedTag = selectedTag,
                    onClear = { viewModel.attachTagToTimer("") },
                    onClick = { viewModel.setShowTagSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
                TaskInterlinkSearchVBar(
                    selectedTask = selectedTask,
                    onClear = { viewModel.attachTaskToTimer(null) },
                    onClick = { viewModel.setShowTaskSelectionDialog(true) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.startStopwatch(isResuming = true)
                        viewModel.setTimerImmersive(true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WaterBlue, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Resume", tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Resume", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = {
                        viewModel.pauseStopwatch()
                        viewModel.prepareAndShowEndSessionDialog("stopwatch", stopwatchSeconds)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Stop, contentDescription = "End", tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("End", color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun LiveSessionActionBar(
    viewModel: AppViewModel,
    focusTimerDurationMins: Int,
    isImmersive: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isTimerActive by viewModel.isTimerRunning.collectAsStateWithLifecycle()
    val isStopwatchActive by viewModel.isStopwatchActive.collectAsStateWithLifecycle()
    val isRunning = isTimerActive || isStopwatchActive
    
    val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()
    val isFocusPhase by viewModel.isFocusPhase.collectAsStateWithLifecycle()
    val wasStartedFromStopwatch by viewModel.wasStartedFromStopwatch.collectAsStateWithLifecycle()
    val timerSecondsRemaining by viewModel.timerSecondsLeft.collectAsStateWithLifecycle()
    val stopwatchSeconds by viewModel.stopwatchSeconds.collectAsStateWithLifecycle()
    val cumulativeSessionFocusSeconds by viewModel.cumulativeSessionFocusSeconds.collectAsStateWithLifecycle()
    val isTabFocusTimerSelected by viewModel.isTabFocusTimerSelected.collectAsStateWithLifecycle()
    val isCommandDevice by viewModel.isCommandDevice.collectAsStateWithLifecycle()

    val isPausedState = isPaused || (!isRunning && isFocusPhase && (
        (wasStartedFromStopwatch && stopwatchSeconds > 0) || 
        (!wasStartedFromStopwatch && timerSecondsRemaining < focusTimerDurationMins * 60)
    ))

    @Composable
    fun ActionButton(
        text: String,
        icon: androidx.compose.ui.graphics.vector.ImageVector?,
        containerColor: Color,
        contentColor: Color,
        borderColor: Color,
        onClick: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        if (isImmersive) {
            Box(
                modifier = modifier
                    .height(48.dp)
                    .bouncyClick { onClick() }
                    .glassmorphicCard(
                        shape = RoundedCornerShape(12.dp),
                        borderWidth = 0.5.dp,
                        borderColor = borderColor.copy(alpha = 0.4f),
                        backgroundColor = containerColor.copy(alpha = 0.3f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(icon, contentDescription = text, tint = contentColor.copy(alpha = 0.9f), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(text, color = contentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
                shape = RoundedCornerShape(8.dp),
                modifier = modifier.height(48.dp),
                border = BorderStroke(0.5.dp, borderColor)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(icon, contentDescription = text, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isPausedState) {
            // State: PAUSED -> 2 Buttons: Resume & End
            ActionButton(
                text = "Resume",
                icon = Icons.Default.PlayArrow,
                containerColor = if (isImmersive) Color(0xFF2196F3) else Color(0xFF2196F3),
                contentColor = if (isImmersive) Color(0xFF90CAF9) else Color.White,
                borderColor = Color(0xFF2196F3),
                onClick = {
                    if (wasStartedFromStopwatch) {
                        viewModel.startStopwatch(isResuming = true)
                    } else {
                        viewModel.startTimer(isResuming = true)
                    }
                },
                modifier = Modifier.weight(1f)
            )

            ActionButton(
                text = "End",
                icon = Icons.Default.Stop,
                containerColor = Color(0xFFC62828),
                contentColor = Color.White,
                borderColor = Color(0xFFEF5350),
                onClick = {
                    if (wasStartedFromStopwatch) {
                        viewModel.pauseStopwatch()
                        viewModel.prepareAndShowEndSessionDialog("stopwatch", stopwatchSeconds)
                    } else {
                        viewModel.pauseTimer()
                        viewModel.prepareAndShowEndSessionDialog("timer", cumulativeSessionFocusSeconds)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        } else if (!isFocusPhase) {
            // State: BREAK -> 2 Buttons: Resume/Start Focus & End Break
            val resumeText = if (wasStartedFromStopwatch) "Resume Stopwatch" else "Start Pomo"
            ActionButton(
                text = resumeText,
                icon = Icons.Default.PlayArrow,
                containerColor = if (isImmersive) Color(0xFF4CAF50) else Color(0xFF4CAF50),
                contentColor = if (isImmersive) Color(0xFFA5D6A7) else Color.White,
                borderColor = Color(0xFF4CAF50),
                onClick = {
                    if (wasStartedFromStopwatch) {
                        viewModel.startStopwatch(resumeFromBreak = true)
                    } else {
                        viewModel.startFreshPomodoro(focusTimerDurationMins)
                    }
                },
                modifier = Modifier.weight(1.5f)
            )

            ActionButton(
                text = "End Break",
                icon = Icons.Default.ArrowForward,
                containerColor = Color(0xFFC62828),
                contentColor = Color.White,
                borderColor = Color(0xFFEF5350),
                onClick = {
                    viewModel.skipOrEndBreak(isUserManualEnd = true)
                },
                modifier = Modifier.weight(1f)
            )
        } else if (isRunning) {
            // State: FOCUS RUNNING -> 3 Buttons: Break, Pause, End
            ActionButton(
                text = "Break",
                icon = Icons.Default.FreeBreakfast,
                containerColor = Color(0xFF2E7D32),
                contentColor = Color.White,
                borderColor = Color(0xFF81C784),
                onClick = {
                    if (wasStartedFromStopwatch) {
                        viewModel.takeBreakFromStopwatch()
                    } else {
                        viewModel.takeBreakFromPomodoro()
                    }
                },
                modifier = Modifier.weight(1f)
            )

            ActionButton(
                text = "Pause",
                icon = Icons.Default.Pause,
                containerColor = Color.White.copy(alpha = 0.15f),
                contentColor = Color.White,
                borderColor = Color.White.copy(alpha = 0.3f),
                onClick = {
                    if (wasStartedFromStopwatch) {
                        viewModel.pauseStopwatch()
                    } else {
                        viewModel.pauseTimer()
                    }
                },
                modifier = Modifier.weight(1f)
            )

            ActionButton(
                text = "End",
                icon = Icons.Default.Stop,
                containerColor = Color(0xFFC62828),
                contentColor = Color.White,
                borderColor = Color(0xFFEF5350),
                onClick = {
                    if (wasStartedFromStopwatch) {
                        viewModel.pauseStopwatch()
                        viewModel.prepareAndShowEndSessionDialog("stopwatch", stopwatchSeconds)
                    } else {
                        viewModel.pauseTimer()
                        viewModel.prepareAndShowEndSessionDialog("timer", cumulativeSessionFocusSeconds)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        } else {
            // State: IDLE -> 1 Button: Start Focus / Start Stopwatch
            val startText = if (isTabFocusTimerSelected) "Start Focus" else "Start Stopwatch"
            ActionButton(
                text = startText,
                icon = Icons.Default.PlayArrow,
                containerColor = Color(0xFF00ADB5),
                contentColor = Color.Black,
                borderColor = Color(0xFF00ADB5),
                onClick = {
                    if (isTabFocusTimerSelected) {
                        viewModel.startTimer()
                    } else {
                        viewModel.startStopwatch()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}