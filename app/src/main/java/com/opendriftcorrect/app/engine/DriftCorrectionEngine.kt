package com.opendriftcorrect.app.engine

import android.content.Context
import android.hardware.input.InputManager
import com.opendriftcorrect.app.data.model.DriftCorrectionSettings
import com.opendriftcorrect.app.data.model.GamepadDetector
import com.opendriftcorrect.app.injector.ShizukuGamepadInjector
import com.opendriftcorrect.app.util.AppLog
import com.opendriftcorrect.app.util.InputDeviceCallbacks
import kotlinx.coroutines.*
import kotlin.math.abs

/**
 * Real-time drift correction engine.
 * Reads physical controller axes and buttons via [LinuxInputReader] (optionally grabbed
 * exclusively via [ExclusiveInputReader]), applies [DriftCorrector] using the saved
 * [DriftCorrectionSettings], and injects clean gamepad events into Android via
 * [ShizukuGamepadInjector].
 */
class DriftCorrectionEngine(
    private val context: Context,
    private val injector: ShizukuGamepadInjector,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "DriftEngine"
        private const val AXIS_EPSILON = 0.002f
    }

    @Volatile
    var isEngineRunning: Boolean = false
        private set

    @Volatile
    private var settings: DriftCorrectionSettings = DriftCorrectionSettings()

    @Volatile var rawLx: Float = 0f
    @Volatile var rawLy: Float = 0f
    @Volatile var rawRx: Float = 0f
    @Volatile var rawRy: Float = 0f

    @Volatile var correctedLx: Float = 0f
    @Volatile var correctedLy: Float = 0f
    @Volatile var correctedRx: Float = 0f
    @Volatile var correctedRy: Float = 0f

    @Volatile var lTrigger: Float = 0f
    @Volatile var rTrigger: Float = 0f
    @Volatile var hatX: Float = 0f
    @Volatile var hatY: Float = 0f

    private val linuxReader = LinuxInputReader(this, scope)
    private var engineJob: Job? = null
    private var hotplugListener: InputManager.InputDeviceListener? = null

    private val lsOut = FloatArray(2)
    private val rsOut = FloatArray(2)

    private var lastInjectedLx = Float.NaN
    private var lastInjectedLy = Float.NaN
    private var lastInjectedRx = Float.NaN
    private var lastInjectedRy = Float.NaN
    private var lastInjectedLt = Float.NaN
    private var lastInjectedRt = Float.NaN
    private var lastInjectedHatX = Float.NaN
    private var lastInjectedHatY = Float.NaN

    fun start(initialSettings: DriftCorrectionSettings) {
        if (isEngineRunning) return
        settings = initialSettings
        isEngineRunning = true
        injector.connect()

        linuxReader.exclusiveApkPath = if (initialSettings.exclusiveGrab) {
            context.applicationInfo?.sourceDir
        } else {
            null
        }
        linuxReader.start()
        registerHotplugListener()

        engineJob = scope.launch(Dispatchers.Default) {
            AppLog.i(TAG, "engine started (${initialSettings.pollingRateHz}Hz, exclusive=${initialSettings.exclusiveGrab})")
            while (isActive && isEngineRunning) {
                val cfg = settings
                val intervalMs = if (cfg.pollingRateHz >= 240) 4L else 8L

                DriftCorrector.correctStick(
                    rawX = rawLx,
                    rawY = rawLy,
                    calibration = cfg.leftStick,
                    applyCenterRecentering = cfg.applyCenterRecentering,
                    deadzoneShape = cfg.deadzoneShape,
                    prevOutX = correctedLx,
                    prevOutY = correctedLy,
                    outXY = lsOut
                )
                DriftCorrector.correctStick(
                    rawX = rawRx,
                    rawY = rawRy,
                    calibration = cfg.rightStick,
                    applyCenterRecentering = cfg.applyCenterRecentering,
                    deadzoneShape = cfg.deadzoneShape,
                    prevOutX = correctedRx,
                    prevOutY = correctedRy,
                    outXY = rsOut
                )

                val cxL = lsOut[0]
                val cyL = lsOut[1]
                val cxR = rsOut[0]
                val cyR = rsOut[1]
                correctedLx = cxL
                correctedLy = cyL
                correctedRx = cxR
                correctedRy = cyR

                val lt = lTrigger
                val rt = rTrigger
                val hx = hatX
                val hy = hatY

                val changed = lastInjectedLx.isNaN() ||
                    abs(cxL - lastInjectedLx) > AXIS_EPSILON ||
                    abs(cyL - lastInjectedLy) > AXIS_EPSILON ||
                    abs(cxR - lastInjectedRx) > AXIS_EPSILON ||
                    abs(cyR - lastInjectedRy) > AXIS_EPSILON ||
                    abs(lt - lastInjectedLt) > AXIS_EPSILON ||
                    abs(rt - lastInjectedRt) > AXIS_EPSILON ||
                    abs(hx - lastInjectedHatX) > AXIS_EPSILON ||
                    abs(hy - lastInjectedHatY) > AXIS_EPSILON

                if (changed && injector.isConnected()) {
                    injector.injectJoystickAxes(
                        lx = cxL,
                        ly = cyL,
                        rx = cxR,
                        ry = cyR,
                        lTrigger = lt,
                        rTrigger = rt,
                        hatX = hx,
                        hatY = hy
                    )
                    lastInjectedLx = cxL
                    lastInjectedLy = cyL
                    lastInjectedRx = cxR
                    lastInjectedRy = cyR
                    lastInjectedLt = lt
                    lastInjectedRt = rt
                    lastInjectedHatX = hx
                    lastInjectedHatY = hy
                }

                delay(intervalMs)
            }
        }
    }

    fun updateSettings(newSettings: DriftCorrectionSettings) {
        val prevExclusive = settings.exclusiveGrab
        settings = newSettings
        if (isEngineRunning && prevExclusive != newSettings.exclusiveGrab) {
            linuxReader.exclusiveApkPath = if (newSettings.exclusiveGrab) {
                context.applicationInfo?.sourceDir
            } else {
                null
            }
            scope.launch(Dispatchers.IO) {
                linuxReader.restart()
            }
        }
    }

    fun onShizukuReconnected() {
        if (!isEngineRunning) return
        injector.connect()
        linuxReader.restart()
    }

    fun stop() {
        if (!isEngineRunning) return
        isEngineRunning = false
        unregisterHotplugListener()
        engineJob?.cancel()
        engineJob = null
        linuxReader.stop()
        if (injector.isConnected()) {
            injector.injectJoystickAxes(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        }
        injector.disconnect()
        resetAllInputs()
        AppLog.i(TAG, "engine stopped")
    }

    fun onRawButtonDown(buttonName: String) {
        if (!isEngineRunning) return
        if (settings.exclusiveGrab) {
            injector.injectButtonEvent(buttonName, isDown = true)
        }
    }

    fun onRawButtonUp(buttonName: String) {
        if (!isEngineRunning) return
        if (settings.exclusiveGrab) {
            injector.injectButtonEvent(buttonName, isDown = false)
        }
    }

    fun resetAllInputs() {
        rawLx = 0f
        rawLy = 0f
        rawRx = 0f
        rawRy = 0f
        correctedLx = 0f
        correctedLy = 0f
        correctedRx = 0f
        correctedRy = 0f
        lTrigger = 0f
        rTrigger = 0f
        hatX = 0f
        hatY = 0f
        lastInjectedLx = Float.NaN
    }

    fun checkConnectedGamepads(): Boolean {
        return GamepadDetector.getConnectedGamepads(context).isNotEmpty()
    }

    private fun registerHotplugListener() {
        val im = context.getSystemService(Context.INPUT_SERVICE) as? InputManager ?: return
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) {
                if (isEngineRunning) {
                    AppLog.i(TAG, "input device added ($deviceId), restarting reader")
                    scope.launch(Dispatchers.IO) {
                        delay(350)
                        if (isEngineRunning) linuxReader.restart()
                    }
                }
            }

            override fun onInputDeviceRemoved(deviceId: Int) {
                if (isEngineRunning && !checkConnectedGamepads()) {
                    resetAllInputs()
                }
            }

            override fun onInputDeviceChanged(deviceId: Int) {}
        }
        hotplugListener = listener
        im.registerInputDeviceListener(listener, InputDeviceCallbacks.handler)
    }

    private fun unregisterHotplugListener() {
        val listener = hotplugListener ?: return
        val im = context.getSystemService(Context.INPUT_SERVICE) as? InputManager ?: return
        try {
            im.unregisterInputDeviceListener(listener)
        } catch (_: Exception) {}
        hotplugListener = null
    }
}
