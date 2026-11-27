package com.opendriftcorrect.app.injector

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.opendriftcorrect.app.util.AppLog

/**
 * Injects drift-corrected gamepad axes (`SOURCE_JOYSTICK`) and buttons (`SOURCE_GAMEPAD`)
 * into Android's `InputManager` through Shizuku.
 */
class ShizukuGamepadInjector {

    companion object {
        private const val TAG = "GamepadInjector"
        private const val INJECT_ASYNC = 0

        fun buttonNameToKeyCode(buttonName: String): Int? = when (buttonName) {
            "BUTTON_A" -> KeyEvent.KEYCODE_BUTTON_A
            "BUTTON_B" -> KeyEvent.KEYCODE_BUTTON_B
            "BUTTON_X" -> KeyEvent.KEYCODE_BUTTON_X
            "BUTTON_Y" -> KeyEvent.KEYCODE_BUTTON_Y
            "BUTTON_L1" -> KeyEvent.KEYCODE_BUTTON_L1
            "BUTTON_R1" -> KeyEvent.KEYCODE_BUTTON_R1
            "BUTTON_L2" -> KeyEvent.KEYCODE_BUTTON_L2
            "BUTTON_R2" -> KeyEvent.KEYCODE_BUTTON_R2
            "BUTTON_THUMBL" -> KeyEvent.KEYCODE_BUTTON_THUMBL
            "BUTTON_THUMBR" -> KeyEvent.KEYCODE_BUTTON_THUMBR
            "BUTTON_START" -> KeyEvent.KEYCODE_BUTTON_START
            "BUTTON_SELECT" -> KeyEvent.KEYCODE_BUTTON_SELECT
            "BUTTON_MODE" -> KeyEvent.KEYCODE_BUTTON_MODE
            "DPAD_UP" -> KeyEvent.KEYCODE_DPAD_UP
            "DPAD_DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
            "DPAD_LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT
            "DPAD_RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "BUTTON_PADDLE1" -> KeyEvent.KEYCODE_BUTTON_1
            "BUTTON_PADDLE2" -> KeyEvent.KEYCODE_BUTTON_2
            "BUTTON_PADDLE3" -> KeyEvent.KEYCODE_BUTTON_3
            "BUTTON_PADDLE4" -> KeyEvent.KEYCODE_BUTTON_4
            else -> null
        }
    }

    @Volatile
    private var helper: IInputManagerHelper? = null

    private val lock = Any()
    private val pointerProps = arrayOf(
        MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_UNKNOWN
        }
    )
    private val pointerCoords = arrayOf(MotionEvent.PointerCoords())
    private var downTimes = HashMap<Int, Long>(32)
    private var joystickDownTime: Long = 0L

    fun connect(): Boolean {
        val binder = ShizukuManager.getInputBinder()
        if (binder != null) {
            helper = IInputManagerHelper(binder)
            AppLog.i(TAG, "connected to input binder")
            return true
        }
        helper = null
        return false
    }

    fun isConnected(): Boolean = helper != null

    fun disconnect() {
        helper = null
        synchronized(lock) {
            downTimes.clear()
            joystickDownTime = 0L
        }
    }

    fun injectJoystickAxes(
        lx: Float,
        ly: Float,
        rx: Float,
        ry: Float,
        lTrigger: Float = 0f,
        rTrigger: Float = 0f,
        hatX: Float = 0f,
        hatY: Float = 0f
    ): Boolean {
        val h = helper ?: return false
        synchronized(lock) {
            val now = SystemClock.uptimeMillis()
            if (joystickDownTime == 0L) {
                joystickDownTime = now
            }

            val coords = pointerCoords[0]
            coords.clear()
            coords.setAxisValue(MotionEvent.AXIS_X, lx.coerceIn(-1f, 1f))
            coords.setAxisValue(MotionEvent.AXIS_Y, ly.coerceIn(-1f, 1f))
            coords.setAxisValue(MotionEvent.AXIS_Z, rx.coerceIn(-1f, 1f))
            coords.setAxisValue(MotionEvent.AXIS_RZ, ry.coerceIn(-1f, 1f))
            coords.setAxisValue(MotionEvent.AXIS_LTRIGGER, lTrigger.coerceIn(0f, 1f))
            coords.setAxisValue(MotionEvent.AXIS_RTRIGGER, rTrigger.coerceIn(0f, 1f))
            coords.setAxisValue(MotionEvent.AXIS_HAT_X, hatX.coerceIn(-1f, 1f))
            coords.setAxisValue(MotionEvent.AXIS_HAT_Y, hatY.coerceIn(-1f, 1f))

            val event = MotionEvent.obtain(
                joystickDownTime,
                now,
                MotionEvent.ACTION_MOVE,
                1,
                pointerProps,
                pointerCoords,
                0,
                0,
                1.0f,
                1.0f,
                0,
                0,
                InputDevice.SOURCE_JOYSTICK,
                0
            ) ?: return false

            return try {
                h.injectInputEvent(event, INJECT_ASYNC)
            } finally {
                event.recycle()
            }
        }
    }

    fun injectButtonEvent(buttonName: String, isDown: Boolean): Boolean {
        val h = helper ?: return false
        val keyCode = buttonNameToKeyCode(buttonName) ?: return false
        val source = if (buttonName.startsWith("DPAD_")) {
            InputDevice.SOURCE_DPAD or InputDevice.SOURCE_GAMEPAD
        } else {
            InputDevice.SOURCE_GAMEPAD
        }

        synchronized(lock) {
            val now = SystemClock.uptimeMillis()
            val downTime = if (isDown) {
                downTimes[keyCode] = now
                now
            } else {
                downTimes.remove(keyCode) ?: now
            }
            val action = if (isDown) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
            val keyEvent = KeyEvent(downTime, now, action, keyCode, 0, 0, -1, 0, 0, source)
            return h.injectInputEvent(keyEvent, INJECT_ASYNC)
        }
    }
}
