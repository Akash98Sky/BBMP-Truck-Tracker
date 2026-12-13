package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.BatteryOptimizationGuideDialog
import com.example.ui.components.PermissionRationaleDialog
import com.example.ui.components.RationaleDialogType
import com.example.ui.components.RecordCustomJingleDialog
import com.example.ui.components.WindowTimePickerDialog
import com.example.ui.screens.JinglesScreen
import com.example.ui.screens.RadarHomeScreen
import com.example.ui.screens.ScheduleAndAlertsScreen
import com.example.ui.screens.WasteLogScreen
import com.example.ui.viewmodel.TruckTrackerViewModel

enum class AppDestination(
    val routeId: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    RADAR("radar_home", "Radar", Icons.Rounded.Sensors, Icons.Outlined.Sensors),
    SCHEDULE("schedule_alerts", "Schedule", Icons.Rounded.Schedule, Icons.Outlined.Schedule),
    JINGLES("jingles_library", "Jingles", Icons.Rounded.MusicNote, Icons.Outlined.MusicNote),
    LOG("waste_log", "Log", Icons.Rounded.History, Icons.Outlined.History)
}

private enum class PendingMicAction {
    LISTEN,
    CALIBRATE,
    RECORD_JINGLE
}

private enum class TimePickerTarget {
    FROM,
    TO
}

@Composable
fun NammaBbmpApp(
    viewModel: TruckTrackerViewModel,
    autoStartRequestVersion: Int = 0
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val countdown by viewModel.countdown.collectAsStateWithLifecycle()
    val todayGuidance by viewModel.todayGuidance.collectAsStateWithLifecycle()
    val todayHandover by viewModel.todayHandover.collectAsStateWithLifecycle()
    val pickupHistory by viewModel.pickupHistory.collectAsStateWithLifecycle()
    val jingles by viewModel.jingleProfiles.collectAsStateWithLifecycle()
    val playingJingleKey by viewModel.playingJingleKey.collectAsStateWithLifecycle()
    val recordingProgress by viewModel.recordingProgress.collectAsStateWithLifecycle()
    val systemStatus by viewModel.systemStatus.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppDestination.RADAR) }
    var activeRationale by remember { mutableStateOf<RationaleDialogType?>(null) }
    var pendingMicAction by remember { mutableStateOf<PendingMicAction?>(null) }
    var showBatteryDialog by remember { mutableStateOf(false) }
    var showRecordDialog by remember { mutableStateOf(false) }
    var timePickerTarget by remember { mutableStateOf<TimePickerTarget?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    // Refresh permissions & foreground state so active schedule windows auto-start when visible
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setAppInForeground(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setAppInForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemReadiness()
        if (granted) {
            when (pendingMicAction) {
                PendingMicAction.LISTEN -> viewModel.startListening()
                PendingMicAction.CALIBRATE -> viewModel.calibrateRoomNoise()
                PendingMicAction.RECORD_JINGLE -> showRecordDialog = true
                null -> Unit
            }
        } else {
            viewModel.showMessage("Microphone permission denied. You can still test with Simulate Truck.")
        }
        pendingMicAction = null
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemReadiness()
        if (!granted) {
            viewModel.showMessage("Enable notifications in settings to receive truck arrival alerts.")
        }
    }

    val audioImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importAudioJingle(uri)
        }
    }

    fun requestMicWithRationale(action: PendingMicAction) {
        if (systemStatus.hasMicPermission) {
            when (action) {
                PendingMicAction.LISTEN -> viewModel.startListening()
                PendingMicAction.CALIBRATE -> viewModel.calibrateRoomNoise()
                PendingMicAction.RECORD_JINGLE -> showRecordDialog = true
            }
        } else {
            pendingMicAction = action
            activeRationale = RationaleDialogType.MICROPHONE
        }
    }

    // Handle tap from fallback morning-window notification
    LaunchedEffect(autoStartRequestVersion) {
        if (autoStartRequestVersion > 0 && !audioState.isListening) {
            requestMicWithRationale(PendingMicAction.LISTEN)
        }
    }

    // Back button from secondary tabs returns to primary Radar screen
    BackHandler(enabled = currentTab != AppDestination.RADAR) {
        currentTab = AppDestination.RADAR
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_tab_${dest.routeId}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_rail_${dest.routeId}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)

                    when (currentTab) {
                        AppDestination.RADAR -> RadarHomeScreen(
                            settings = settings,
                            audioState = audioState,
                            countdown = countdown,
                            todayGuidance = todayGuidance,
                            todayHandover = todayHandover,
                            systemStatus = systemStatus,
                            onToggleListening = {
                                if (audioState.isListening && !audioState.isSimulating) {
                                    viewModel.stopListening()
                                } else {
                                    if (!systemStatus.hasNotificationPermission &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                    ) {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    requestMicWithRationale(PendingMicAction.LISTEN)
                                }
                            },
                            onToggleSimulation = {
                                if (audioState.isSimulating) {
                                    viewModel.stopSimulation()
                                } else {
                                    if (!systemStatus.hasNotificationPermission &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                    ) {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    viewModel.startSimulation()
                                }
                            },
                            onCalibrateNoise = {
                                requestMicWithRationale(PendingMicAction.CALIBRATE)
                            },
                            onSelectMode = viewModel::setDetectionMode,
                            onSensitivityChange = viewModel::setSensitivityThreshold,
                            onMarkCollected = { viewModel.markCollected() },
                            onSwapWasteDay = viewModel::toggleSwapAlternateWasteDay,
                            onDismissAlert = viewModel::dismissAlert,
                            onOpenScheduleTab = { currentTab = AppDestination.SCHEDULE },
                            onOpenBatteryGuide = { showBatteryDialog = true },
                            modifier = contentModifier
                        )

                        AppDestination.SCHEDULE -> ScheduleAndAlertsScreen(
                            settings = settings,
                            countdown = countdown,
                            isCalibrating = audioState.isCalibrating,
                            systemStatus = systemStatus,
                            onToggleAutoSchedule = viewModel::setAutoScheduleEnabled,
                            onPickFromTime = { timePickerTarget = TimePickerTarget.FROM },
                            onPickToTime = { timePickerTarget = TimePickerTarget.TO },
                            onApplyPreset = viewModel::applyPreset,
                            onSensitivityChange = viewModel::setSensitivityThreshold,
                            onSustainedSecondsChange = viewModel::setSustainedSecondsRequired,
                            onCalibrateNoise = { requestMicWithRationale(PendingMicAction.CALIBRATE) },
                            onToggleWakeAlarmMode = viewModel::setWakeAlarmMode,
                            onToggleSimulatorAudio = viewModel::setSimulatorPlayAudio,
                            onRequestMicPermission = {
                                pendingMicAction = null
                                activeRationale = RationaleDialogType.MICROPHONE
                            },
                            onRequestNotifPermission = {
                                activeRationale = RationaleDialogType.NOTIFICATIONS
                            },
                            onRequestExactAlarm = {
                                activeRationale = RationaleDialogType.EXACT_ALARM
                            },
                            onOpenBatteryGuide = { showBatteryDialog = true },
                            modifier = contentModifier
                        )

                        AppDestination.JINGLES -> JinglesScreen(
                            settings = settings,
                            jingles = jingles,
                            playingJingleKey = playingJingleKey,
                            onSelectDetectionMode = viewModel::setDetectionMode,
                            onSelectActiveJingle = viewModel::selectActiveJingle,
                            onOpenRecordDialog = {
                                requestMicWithRationale(PendingMicAction.RECORD_JINGLE)
                            },
                            onImportAudioClip = {
                                audioImportLauncher.launch(arrayOf("audio/*"))
                            },
                            onTogglePlayCustomJingle = viewModel::togglePlayCustomJingle,
                            onTogglePlayCommonJingle = viewModel::togglePlayCommonJingle,
                            onDeleteJingle = viewModel::deleteJingle,
                            modifier = contentModifier
                        )

                        AppDestination.LOG -> WasteLogScreen(
                            todayGuidance = todayGuidance,
                            todayHandover = todayHandover,
                            history = pickupHistory,
                            onMarkCollected = { id -> viewModel.markCollected(id) },
                            onSwapWasteDay = viewModel::toggleSwapAlternateWasteDay,
                            onDeleteEvent = viewModel::deleteHistoryEvent,
                            onClearHistory = viewModel::clearHistory,
                            modifier = contentModifier
                        )
                    }
                }
            }
        }
    }

    // Rationale Dialogs
    activeRationale?.let { type ->
        PermissionRationaleDialog(
            type = type,
            onConfirm = {
                activeRationale = null
                when (type) {
                    RationaleDialogType.MICROPHONE -> {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                    RationaleDialogType.NOTIFICATIONS -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    RationaleDialogType.EXACT_ALARM -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }
                        }
                    }
                }
            },
            onDismiss = {
                activeRationale = null
                pendingMicAction = null
            }
        )
    }

    if (showBatteryDialog) {
        BatteryOptimizationGuideDialog(
            isUnrestricted = systemStatus.isIgnoringBatteryOptimizations,
            onOpenSettings = {
                showBatteryDialog = false
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }.onFailure {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        )
                    }
                }
            },
            onDismiss = { showBatteryDialog = false }
        )
    }

    timePickerTarget?.let { target ->
        WindowTimePickerDialog(
            title = if (target == TimePickerTarget.FROM) "Window Start (From)" else "Window End (To)",
            initialMinutesOfDay = if (target == TimePickerTarget.FROM) settings.windowStartMinutes else settings.windowEndMinutes,
            onConfirm = { chosenMinutes ->
                if (target == TimePickerTarget.FROM) {
                    viewModel.updateWindow(chosenMinutes, settings.windowEndMinutes)
                } else {
                    viewModel.updateWindow(settings.windowStartMinutes, chosenMinutes)
                }
                timePickerTarget = null
            },
            onDismiss = { timePickerTarget = null }
        )
    }

    if (showRecordDialog) {
        RecordCustomJingleDialog(
            recordingProgress = recordingProgress,
            onStartRecording = { name, sec ->
                viewModel.startRecordingCustomJingle(name, sec) {
                    showRecordDialog = false
                }
            },
            onStopEarly = { viewModel.stopRecordingEarly() },
            onDismiss = {
                viewModel.cancelRecording()
                showRecordDialog = false
            }
        )
    }
}
