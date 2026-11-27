package com.opendriftcorrect.app.data.model

import android.content.Context
import android.hardware.input.InputManager
import android.hardware.usb.UsbManager
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.opendriftcorrect.app.util.AppLog
import com.opendriftcorrect.app.util.InputDeviceCallbacks
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.Executors

data class GamepadDevice(
    val id: Int,
    val name: String,
    val isBluetooth: Boolean,
    val batteryPercent: Int?
)

object GamepadDetector {

    fun observeConnectedGamepads(context: Context): Flow<List<GamepadDevice>> = callbackFlow {
        val appContext = context.applicationContext
        val inputManager = appContext.getSystemService(Context.INPUT_SERVICE) as? InputManager

        fun publish() {
            val gamepads = getConnectedGamepads(appContext)
            AppLog.i(
                "Gamepad",
                "connected: " + gamepads.joinToString { "${it.name} [${if (it.isBluetooth) "Bluetooth" else "USB-C"}]" }
            )
            trySend(gamepads)
            refreshBatteryAsync(gamepads.map { it.id }) {
                trySend(getConnectedGamepads(appContext))
            }
        }

        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) = publish()

            override fun onInputDeviceRemoved(deviceId: Int) {
                batteryState.onDeviceRemoved(deviceId)
                publish()
            }

            override fun onInputDeviceChanged(deviceId: Int) = publish()
        }

        inputManager?.registerInputDeviceListener(listener, InputDeviceCallbacks.handler)
        publish()

        awaitClose {
            inputManager?.unregisterInputDeviceListener(listener)
        }
    }

    private val batteryState = BatteryState()
    private val batteryRefreshQueue = BatteryRefreshQueue()
    private val batteryExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GamepadBatteryQuery").apply { isDaemon = true }
    }

    private fun refreshBatteryAsync(deviceIds: List<Int>, onUpdated: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || deviceIds.isEmpty()) return
        if (!batteryRefreshQueue.request(deviceIds, onUpdated)) return
        scheduleBatteryDrain()
    }

    private fun scheduleBatteryDrain() {
        try {
            batteryExecutor.execute { drainBatteryQueue() }
        } catch (_: Throwable) {
            batteryRefreshQueue.abandonWorker()
        }
    }

    private fun drainBatteryQueue() {
        try {
            while (true) {
                val batch = batteryRefreshQueue.nextBatch() ?: return
                var changed = false
                for (id in batch.deviceIds) {
                    val generation = batteryState.generationOf(id)
                    val percent = try {
                        val cap = InputDevice.getDevice(id)?.batteryState?.capacity
                        if (cap != null && cap in 0.0f..1.0f) (cap * 100).toInt() else null
                    } catch (_: Throwable) {
                        null
                    }
                    if (batteryState.onQueryResult(id, percent, generation)) changed = true
                }
                if (changed) batch.onUpdated.forEach { it() }
            }
        } finally {
            if (batteryRefreshQueue.onWorkerStopped()) scheduleBatteryDrain()
        }
    }

    private val IGNORED_DEVICE_KEYWORDS = listOf(
        "uinput", "xiaomi", "touchscreen", "touch_dev", "fts_ts", "goodix",
        "synaptics", "focaltech", "novatek", "sensor", "gpio", "qpnp",
        "power", "volume", "headset", "jack", "dummy", "loopback", "virtual", "hotplug"
    )

    private val STANDARD_GAMEPAD_KEYS = intArrayOf(
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
        KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
    )

    fun getConnectedGamepads(context: Context): List<GamepadDevice> {
        val list = mutableListOf<GamepadDevice>()
        try {
            val deviceIds = try { InputDevice.getDeviceIds() } catch (_: Throwable) { IntArray(0) }
            val usbManager = try { context.getSystemService(Context.USB_SERVICE) as? UsbManager } catch (_: Throwable) { null }

            for (id in deviceIds) {
                try {
                    val dev = InputDevice.getDevice(id) ?: continue
                    if (dev.isVirtual) continue
                    val devName = dev.name ?: continue
                    if (IGNORED_DEVICE_KEYWORDS.any { devName.contains(it, ignoreCase = true) }) continue

                    val sources = dev.sources
                    val isGamepadSource = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    val isJoystickSource = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                    if (!isGamepadSource && !isJoystickSource) continue

                    val isTouchscreen = (sources and InputDevice.SOURCE_TOUCHSCREEN) == InputDevice.SOURCE_TOUCHSCREEN
                    if (isTouchscreen && !isGamepadSource) continue

                    val hasKeysResult = try { dev.hasKeys(*STANDARD_GAMEPAD_KEYS) } catch (_: Throwable) { BooleanArray(STANDARD_GAMEPAD_KEYS.size) }
                    val hasAnyGamepadKey = hasKeysResult.any { it }

                    val hasStickAxes = (dev.getMotionRange(MotionEvent.AXIS_X) != null && dev.getMotionRange(MotionEvent.AXIS_Y) != null) &&
                        (dev.getMotionRange(MotionEvent.AXIS_Z) != null ||
                            dev.getMotionRange(MotionEvent.AXIS_RZ) != null ||
                            dev.getMotionRange(MotionEvent.AXIS_RX) != null ||
                            dev.getMotionRange(MotionEvent.AXIS_RY) != null ||
                            dev.getMotionRange(MotionEvent.AXIS_HAT_X) != null ||
                            dev.getMotionRange(MotionEvent.AXIS_HAT_Y) != null)

                    if (!hasAnyGamepadKey && !hasStickAxes) continue

                    val battery: Int? = batteryState.percentOf(id)
                    var isUsbByManager = false
                    try {
                        val usbList = usbManager?.deviceList
                        if (usbList != null) {
                            isUsbByManager = usbList.values.any { usbDev ->
                                (usbDev.vendorId == dev.vendorId && usbDev.productId == dev.productId && dev.vendorId != 0) ||
                                    usbDev.deviceName.equals(devName, ignoreCase = true)
                            }
                        }
                    } catch (_: Throwable) {}

                    val isUsbByName = devName.contains("usb", ignoreCase = true) ||
                        devName.contains("wired", ignoreCase = true) ||
                        devName.contains("cable", ignoreCase = true) ||
                        devName.contains("scrcpy", ignoreCase = true)

                    val isBt = !(isUsbByManager || isUsbByName)
                    list.add(GamepadDevice(id, devName.trim(), isBt, battery))
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
        return list
    }
}
