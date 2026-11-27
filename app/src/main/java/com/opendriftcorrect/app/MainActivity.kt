package com.opendriftcorrect.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.opendriftcorrect.app.data.language.LanguageManager
import com.opendriftcorrect.app.data.model.DriftCorrectionSettings
import com.opendriftcorrect.app.data.repository.DriftCalibrationRepository
import com.opendriftcorrect.app.engine.DriftCorrector
import com.opendriftcorrect.app.injector.ShizukuManager
import com.opendriftcorrect.app.service.DriftCorrectionService
import com.opendriftcorrect.app.ui.screens.BugReportScreen
import com.opendriftcorrect.app.ui.screens.DriftSettingsScreen
import com.opendriftcorrect.app.ui.screens.DriftTestScreen
import com.opendriftcorrect.app.ui.screens.DriftTestTab
import com.opendriftcorrect.app.ui.screens.HomeScreen
import com.opendriftcorrect.app.ui.theme.DarkBackground
import com.opendriftcorrect.app.ui.theme.DarkSurface
import com.opendriftcorrect.app.ui.theme.NeonCyan
import com.opendriftcorrect.app.ui.theme.OpenDriftCorrectTheme
import com.opendriftcorrect.app.ui.theme.TextPrimary
import com.opendriftcorrect.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

enum class Screen {
    HOME,
    DRIFT_TEST,
    SETTINGS,
    BUG_REPORT
}

class MainActivity : AppCompatActivity() {

    companion object {
        private const val INTERVAL_BUFFER_CAPACITY = 50
    }

    private lateinit var repository: DriftCalibrationRepository

    private val rawLx = mutableFloatStateOf(0f)
    private val rawLy = mutableFloatStateOf(0f)
    private val rawRx = mutableFloatStateOf(0f)
    private val rawRy = mutableFloatStateOf(0f)

    private val corrLx = mutableFloatStateOf(0f)
    private val corrLy = mutableFloatStateOf(0f)
    private val corrRx = mutableFloatStateOf(0f)
    private val corrRy = mutableFloatStateOf(0f)

    private val pressedButtons = mutableStateListOf<String>()

    private val livePollingHz = mutableFloatStateOf(0f)
    private val livePeakHz = mutableFloatStateOf(0f)
    private val liveLatencyMs = mutableFloatStateOf(0f)
    private val liveJitterMs = mutableFloatStateOf(0f)
    private val liveSampleCount = mutableIntStateOf(0)
    private var lastEventNano: Long = 0L

    private val recentIntervalsNs = LongArray(INTERVAL_BUFFER_CAPACITY)
    private var intervalBufferHead = 0
    private var intervalBufferCount = 0

    private var lastUiUpdateTimeMs: Long = 0L
    private var pendingRawLx = 0f
    private var pendingRawLy = 0f
    private var pendingRawRx = 0f
    private var pendingRawRy = 0f
    private val lsOut = FloatArray(2)
    private val rsOut = FloatArray(2)
    private val uiHandler = Handler(Looper.getMainLooper())
    private val flushPendingUiRunnable = Runnable { flushUiStates() }

    private fun recordEventTiming() {
        val now = System.nanoTime()
        if (lastEventNano > 0L) {
            val deltaNs = now - lastEventNano
            if (deltaNs in 500_000L..300_000_000L) {
                recentIntervalsNs[intervalBufferHead] = deltaNs
                intervalBufferHead = (intervalBufferHead + 1) % INTERVAL_BUFFER_CAPACITY
                if (intervalBufferCount < INTERVAL_BUFFER_CAPACITY) {
                    intervalBufferCount++
                }
            }
        }
        lastEventNano = now
    }

    private fun recomputeCorrectedPreview(settings: DriftCorrectionSettings) {
        DriftCorrector.correctStick(
            rawX = pendingRawLx,
            rawY = pendingRawLy,
            calibration = settings.leftStick,
            applyCenterRecentering = settings.applyCenterRecentering,
            deadzoneShape = settings.deadzoneShape,
            prevOutX = corrLx.floatValue,
            prevOutY = corrLy.floatValue,
            outXY = lsOut
        )
        DriftCorrector.correctStick(
            rawX = pendingRawRx,
            rawY = pendingRawRy,
            calibration = settings.rightStick,
            applyCenterRecentering = settings.applyCenterRecentering,
            deadzoneShape = settings.deadzoneShape,
            prevOutX = corrRx.floatValue,
            prevOutY = corrRy.floatValue,
            outXY = rsOut
        )
        corrLx.floatValue = lsOut[0]
        corrLy.floatValue = lsOut[1]
        corrRx.floatValue = rsOut[0]
        corrRy.floatValue = rsOut[1]
    }

    private fun flushUiStates() {
        rawLx.floatValue = pendingRawLx
        rawLy.floatValue = pendingRawLy
        rawRx.floatValue = pendingRawRx
        rawRy.floatValue = pendingRawRy
        recomputeCorrectedPreview(repository.currentSettings)

        val count = intervalBufferCount
        if (count > 0) {
            liveSampleCount.intValue += 1
            var sumNs = 0.0
            for (i in 0 until count) {
                sumNs += recentIntervalsNs[i]
            }
            val avgDeltaNs = sumNs / count
            if (avgDeltaNs > 0) {
                val hz = (1_000_000_000.0 / avgDeltaNs).toFloat()
                livePollingHz.floatValue = hz
                if (hz > livePeakHz.floatValue) {
                    livePeakHz.floatValue = hz
                }
                liveLatencyMs.floatValue = (avgDeltaNs / 1_000_000.0).toFloat()

                var varianceSum = 0.0
                for (i in 0 until count) {
                    val diff = (recentIntervalsNs[i] - avgDeltaNs) / 1_000_000.0
                    varianceSum += diff * diff
                }
                liveJitterMs.floatValue = kotlin.math.sqrt(varianceSum / count).toFloat()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        LanguageManager.init(this)
        repository = DriftCalibrationRepository.getInstance(this)
        ShizukuManager.init()

        setContent {
            OpenDriftCorrectTheme {
                var currentScreen by remember { mutableStateOf(Screen.HOME) }
                var driftTestInitialTab by remember { mutableStateOf(DriftTestTab.LIVE) }
                val settings by repository.settingsFlow.collectAsState()
                val isServiceRunning by DriftCorrectionService.isServiceRunningFlow.collectAsState()

                // Recompute corrected preview immediately when settings change
                LaunchedEffect(settings) {
                    recomputeCorrectedPreview(settings)
                }

                // Mirror true raw + corrected telemetry from activeEngine when background correction is running
                LaunchedEffect(isServiceRunning) {
                    if (isServiceRunning) {
                        while (isActive && DriftCorrectionService.isServiceRunning) {
                            val eng = DriftCorrectionService.activeEngine
                            if (eng != null) {
                                rawLx.floatValue = eng.rawLx
                                rawLy.floatValue = eng.rawLy
                                rawRx.floatValue = eng.rawRx
                                rawRy.floatValue = eng.rawRy
                                corrLx.floatValue = eng.correctedLx
                                corrLy.floatValue = eng.correctedLy
                                corrRx.floatValue = eng.correctedRx
                                corrRy.floatValue = eng.correctedRy
                            }
                            delay(33L)
                        }
                    }
                }

                BackHandler(enabled = currentScreen != Screen.HOME) {
                    currentScreen = Screen.HOME
                }

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (currentScreen != Screen.BUG_REPORT) {
                            NavigationBar(
                                containerColor = DarkSurface,
                                contentColor = TextPrimary,
                                tonalElevation = 8.dp
                            ) {
                                NavigationBarItem(
                                    selected = currentScreen == Screen.HOME,
                                    onClick = { currentScreen = Screen.HOME },
                                    modifier = Modifier.testTag("nav_home_item"),
                                    icon = { Icon(Icons.Default.Home, contentDescription = stringResource(R.string.nav_home)) },
                                    label = {
                                        Text(
                                            stringResource(R.string.nav_home),
                                            fontSize = 11.sp,
                                            fontWeight = if (currentScreen == Screen.HOME) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = DarkBackground,
                                        selectedTextColor = NeonCyan,
                                        indicatorColor = NeonCyan,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    )
                                )

                                NavigationBarItem(
                                    selected = currentScreen == Screen.DRIFT_TEST,
                                    onClick = { currentScreen = Screen.DRIFT_TEST },
                                    modifier = Modifier.testTag("nav_drift_test_item"),
                                    icon = { Icon(Icons.Default.AutoFixHigh, contentDescription = stringResource(R.string.nav_drift_test)) },
                                    label = {
                                        Text(
                                            stringResource(R.string.nav_drift_test),
                                            fontSize = 11.sp,
                                            fontWeight = if (currentScreen == Screen.DRIFT_TEST) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = DarkBackground,
                                        selectedTextColor = NeonCyan,
                                        indicatorColor = NeonCyan,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    )
                                )

                                NavigationBarItem(
                                    selected = currentScreen == Screen.SETTINGS,
                                    onClick = { currentScreen = Screen.SETTINGS },
                                    modifier = Modifier.testTag("nav_settings_item"),
                                    icon = { Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.nav_settings)) },
                                    label = {
                                        Text(
                                            stringResource(R.string.nav_settings),
                                            fontSize = 11.sp,
                                            fontWeight = if (currentScreen == Screen.SETTINGS) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = DarkBackground,
                                        selectedTextColor = NeonCyan,
                                        indicatorColor = NeonCyan,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    )
                                )
                            }
                        }
                    },
                    containerColor = DarkBackground
                ) { paddingValues ->
                    Box(modifier = Modifier.padding(if (currentScreen == Screen.BUG_REPORT) PaddingValues(0.dp) else paddingValues)) {
                        when (currentScreen) {
                            Screen.HOME -> HomeScreen(
                                settings = settings,
                                isServiceRunning = isServiceRunning,
                                rawLx = rawLx.floatValue,
                                rawLy = rawLy.floatValue,
                                rawRx = rawRx.floatValue,
                                rawRy = rawRy.floatValue,
                                corrLx = corrLx.floatValue,
                                corrLy = corrLy.floatValue,
                                corrRx = corrRx.floatValue,
                                corrRy = corrRy.floatValue,
                                onStartService = { startDriftService() },
                                onStopService = { stopDriftService() },
                                onNavigateToDriftTest = { openDriftTab ->
                                    driftTestInitialTab = if (openDriftTab) DriftTestTab.DRIFT_CALIBRATION else DriftTestTab.LIVE
                                    currentScreen = Screen.DRIFT_TEST
                                },
                                onNavigateToSettings = { currentScreen = Screen.SETTINGS },
                                onNavigateToBugReport = { currentScreen = Screen.BUG_REPORT }
                            )

                            Screen.DRIFT_TEST -> DriftTestScreen(
                                initialTab = driftTestInitialTab,
                                rawLx = rawLx.floatValue,
                                rawLy = rawLy.floatValue,
                                rawRx = rawRx.floatValue,
                                rawRy = rawRy.floatValue,
                                corrLx = corrLx.floatValue,
                                corrLy = corrLy.floatValue,
                                corrRx = corrRx.floatValue,
                                corrRy = corrRy.floatValue,
                                pressedButtons = pressedButtons.toSet(),
                                pollingHz = livePollingHz.floatValue,
                                peakHz = livePeakHz.floatValue,
                                latencyMs = liveLatencyMs.floatValue,
                                jitterMs = liveJitterMs.floatValue,
                                sampleCount = liveSampleCount.intValue,
                                settings = settings,
                                onSaveDriftCalibration = { resLs, resRs ->
                                    repository.applyDriftTestResult(
                                        offsetLx = resLs.meanOffsetX,
                                        offsetLy = resLs.meanOffsetY,
                                        deadzoneLs = resLs.recommendedDeadzone,
                                        peakDriftLs = resLs.peakRawDrift,
                                        offsetRx = resRs.meanOffsetX,
                                        offsetRy = resRs.meanOffsetY,
                                        deadzoneRs = resRs.recommendedDeadzone,
                                        peakDriftRs = resRs.peakRawDrift
                                    )
                                },
                                onSaveOuterDeadzones = { outerLs, outerRs ->
                                    repository.applyOuterDeadzones(outerLs, outerRs)
                                }
                            )

                            Screen.SETTINGS -> DriftSettingsScreen(
                                settings = settings,
                                onUpdateSettings = { updated -> repository.saveSettings(updated) },
                                onResetCalibration = { repository.resetCalibration() }
                            )

                            Screen.BUG_REPORT -> BugReportScreen(
                                settings = settings,
                                onBack = { currentScreen = Screen.HOME }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuManager.checkStatus()
    }

    private fun startDriftService() {
        val intent = Intent(this, DriftCorrectionService::class.java).apply {
            action = DriftCorrectionService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopDriftService() {
        val intent = Intent(this, DriftCorrectionService::class.java).apply {
            action = DriftCorrectionService.ACTION_STOP
        }
        stopService(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val btnName = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> "BUTTON_A"
            KeyEvent.KEYCODE_BUTTON_B -> "BUTTON_B"
            KeyEvent.KEYCODE_BUTTON_X -> "BUTTON_X"
            KeyEvent.KEYCODE_BUTTON_Y -> "BUTTON_Y"
            KeyEvent.KEYCODE_BUTTON_L1 -> "BUTTON_L1"
            KeyEvent.KEYCODE_BUTTON_R1 -> "BUTTON_R1"
            KeyEvent.KEYCODE_BUTTON_L2 -> "BUTTON_L2"
            KeyEvent.KEYCODE_BUTTON_R2 -> "BUTTON_R2"
            KeyEvent.KEYCODE_BUTTON_THUMBL -> "BUTTON_THUMBL"
            KeyEvent.KEYCODE_BUTTON_THUMBR -> "BUTTON_THUMBR"
            KeyEvent.KEYCODE_BUTTON_START -> "BUTTON_START"
            KeyEvent.KEYCODE_BUTTON_SELECT -> "BUTTON_SELECT"
            KeyEvent.KEYCODE_DPAD_UP -> "DPAD_UP"
            KeyEvent.KEYCODE_DPAD_DOWN -> "DPAD_DOWN"
            KeyEvent.KEYCODE_DPAD_LEFT -> "DPAD_LEFT"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "DPAD_RIGHT"
            KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_BUTTON_5, KeyEvent.KEYCODE_BUTTON_C -> "BUTTON_PADDLE1"
            KeyEvent.KEYCODE_BUTTON_2, KeyEvent.KEYCODE_BUTTON_6, KeyEvent.KEYCODE_BUTTON_Z -> "BUTTON_PADDLE2"
            KeyEvent.KEYCODE_BUTTON_3, KeyEvent.KEYCODE_BUTTON_7 -> "BUTTON_PADDLE3"
            KeyEvent.KEYCODE_BUTTON_4, KeyEvent.KEYCODE_BUTTON_8 -> "BUTTON_PADDLE4"
            else -> null
        }

        if (btnName != null) {
            recordEventTiming()
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (!pressedButtons.contains(btnName)) pressedButtons.add(btnName)
            } else if (event.action == KeyEvent.ACTION_UP) {
                pressedButtons.remove(btnName)
            }
            return true
        }

        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != 0 ||
            (event.source and InputDevice.SOURCE_GAMEPAD) != 0
        ) {
            recordEventTiming()

            // When exclusive grab is active inside DriftCorrectionService, the service already reads true raw
            // hardware values and mirrors them cleanly; avoid overwriting raw with re-injected corrected events.
            val engineExclusiveActive = DriftCorrectionService.isServiceRunning && repository.currentSettings.exclusiveGrab
            if (!engineExclusiveActive) {
                pendingRawLx = event.getAxisValue(MotionEvent.AXIS_X)
                pendingRawLy = event.getAxisValue(MotionEvent.AXIS_Y)

                var rx = event.getAxisValue(MotionEvent.AXIS_Z)
                var ry = event.getAxisValue(MotionEvent.AXIS_RZ)
                if (rx == 0.0f && ry == 0.0f) {
                    rx = event.getAxisValue(MotionEvent.AXIS_RX)
                    ry = event.getAxisValue(MotionEvent.AXIS_RY)
                }
                pendingRawRx = rx
                pendingRawRy = ry

                val now = SystemClock.uptimeMillis()
                if (now - lastUiUpdateTimeMs >= 33L) {
                    lastUiUpdateTimeMs = now
                    uiHandler.removeCallbacks(flushPendingUiRunnable)
                    flushUiStates()
                } else {
                    uiHandler.removeCallbacks(flushPendingUiRunnable)
                    uiHandler.postDelayed(flushPendingUiRunnable, 35L)
                }
            }

            val ltVal = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rtVal = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))

            if (ltVal > 0.40f) {
                if (!pressedButtons.contains("BUTTON_L2")) pressedButtons.add("BUTTON_L2")
            } else {
                pressedButtons.remove("BUTTON_L2")
            }

            if (rtVal > 0.40f) {
                if (!pressedButtons.contains("BUTTON_R2")) pressedButtons.add("BUTTON_R2")
            } else {
                pressedButtons.remove("BUTTON_R2")
            }

            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)

            if (hatY <= -0.4f) {
                if (!pressedButtons.contains("DPAD_UP")) pressedButtons.add("DPAD_UP")
            } else {
                pressedButtons.remove("DPAD_UP")
            }

            if (hatY >= 0.4f) {
                if (!pressedButtons.contains("DPAD_DOWN")) pressedButtons.add("DPAD_DOWN")
            } else {
                pressedButtons.remove("DPAD_DOWN")
            }

            if (hatX <= -0.4f) {
                if (!pressedButtons.contains("DPAD_LEFT")) pressedButtons.add("DPAD_LEFT")
            } else {
                pressedButtons.remove("DPAD_LEFT")
            }

            if (hatX >= 0.4f) {
                if (!pressedButtons.contains("DPAD_RIGHT")) pressedButtons.add("DPAD_RIGHT")
            } else {
                pressedButtons.remove("DPAD_RIGHT")
            }

            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(flushPendingUiRunnable)
    }
}
