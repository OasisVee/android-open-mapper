package com.opendriftcorrect.app.injector

import android.hardware.input.IInputManager
import android.os.IBinder
import android.view.InputEvent
import java.lang.reflect.Method

class IInputManagerHelper(private val binder: IBinder) {
    private enum class InjectionMode {
        UNSET,
        DIRECT_AIDL_2_PARAMS,
        REFLECTION_2_PARAMS,
        REFLECTION_3_PARAMS
    }

    private var iInputManager: IInputManager? = null
    private var injectMethod: Method? = null
    private var targetObject: Any? = null
    private var injectionMode: InjectionMode = InjectionMode.UNSET

    init {
        try {
            iInputManager = IInputManager.Stub.asInterface(binder)
            targetObject = iInputManager
        } catch (_: Throwable) {
            try {
                val stubClass = Class.forName("android.hardware.input.IInputManager\$Stub")
                val asInterfaceMethod = stubClass.getMethod("asInterface", IBinder::class.java)
                targetObject = asInterfaceMethod.invoke(null, binder)
            } catch (_: Exception) {
            }
        }

        targetObject?.let { obj ->
            val methods = obj.javaClass.methods
            for (m in methods) {
                if (m.name == "injectInputEvent") {
                    val ptypes = m.parameterTypes
                    if (ptypes.isNotEmpty() && InputEvent::class.java.isAssignableFrom(ptypes[0])) {
                        m.isAccessible = true
                        injectMethod = m
                        break
                    }
                }
            }
        }

        val method = injectMethod
        if (method != null && method.parameterTypes.size == 3) {
            injectionMode = InjectionMode.REFLECTION_3_PARAMS
        } else if (iInputManager != null) {
            injectionMode = InjectionMode.DIRECT_AIDL_2_PARAMS
        } else if (method != null && method.parameterTypes.size == 2) {
            injectionMode = InjectionMode.REFLECTION_2_PARAMS
        }
    }

    companion object {
        private val ZERO_INTEGER = java.lang.Integer.valueOf(0)
    }

    private val cachedArgs3 = arrayOfNulls<Any>(3).apply {
        this[1] = ZERO_INTEGER
        this[2] = ZERO_INTEGER
    }
    private val cachedArgs2 = arrayOfNulls<Any>(2).apply {
        this[1] = ZERO_INTEGER
    }

    /**
     * Injects an input event into the system.
     * mode: 0 = INJECT_INPUT_EVENT_MODE_ASYNC
     */
    fun injectInputEvent(event: InputEvent, mode: Int = 0): Boolean {
        return when (injectionMode) {
            InjectionMode.DIRECT_AIDL_2_PARAMS -> {
                try {
                    iInputManager?.injectInputEvent(event, mode) ?: false
                } catch (_: Throwable) {
                    injectionMode = InjectionMode.UNSET
                    iInputManager = null
                    injectInputEventFallback(event, mode)
                }
            }
            InjectionMode.REFLECTION_3_PARAMS -> {
                val target = targetObject
                val method = injectMethod
                if (target != null && method != null) {
                    try {
                        cachedArgs3[0] = event
                        cachedArgs3[1] = if (mode == 0) ZERO_INTEGER else mode
                        val res = method.invoke(target, cachedArgs3) as? Boolean ?: true
                        cachedArgs3[0] = null
                        res
                    } catch (_: Throwable) {
                        cachedArgs3[0] = null
                        injectionMode = InjectionMode.UNSET
                        injectInputEventFallback(event, mode)
                    }
                } else {
                    false
                }
            }
            InjectionMode.REFLECTION_2_PARAMS -> {
                val target = targetObject
                val method = injectMethod
                if (target != null && method != null) {
                    try {
                        cachedArgs2[0] = event
                        cachedArgs2[1] = if (mode == 0) ZERO_INTEGER else mode
                        val res = method.invoke(target, cachedArgs2) as? Boolean ?: true
                        cachedArgs2[0] = null
                        res
                    } catch (_: Throwable) {
                        cachedArgs2[0] = null
                        injectionMode = InjectionMode.UNSET
                        injectInputEventFallback(event, mode)
                    }
                } else {
                    false
                }
            }
            InjectionMode.UNSET -> injectInputEventFallback(event, mode)
        }
    }

    private fun injectInputEventFallback(event: InputEvent, mode: Int): Boolean {
        if (iInputManager != null) {
            try {
                val res = iInputManager!!.injectInputEvent(event, mode)
                injectionMode = InjectionMode.DIRECT_AIDL_2_PARAMS
                return res
            } catch (_: Throwable) {
                iInputManager = null
            }
        }

        val method = injectMethod
        val target = targetObject
        if (method != null && target != null) {
            val paramCount = method.parameterTypes.size
            if (paramCount == 3) {
                try {
                    cachedArgs3[0] = event
                    cachedArgs3[1] = if (mode == 0) ZERO_INTEGER else mode
                    val res = method.invoke(target, cachedArgs3) as? Boolean ?: true
                    cachedArgs3[0] = null
                    injectionMode = InjectionMode.REFLECTION_3_PARAMS
                    return res
                } catch (_: Throwable) {
                    cachedArgs3[0] = null
                }
            } else if (paramCount == 2) {
                try {
                    cachedArgs2[0] = event
                    cachedArgs2[1] = if (mode == 0) ZERO_INTEGER else mode
                    val res = method.invoke(target, cachedArgs2) as? Boolean ?: true
                    cachedArgs2[0] = null
                    injectionMode = InjectionMode.REFLECTION_2_PARAMS
                    return res
                } catch (_: Throwable) {
                    cachedArgs2[0] = null
                }
            }
        }

        return false
    }
}
