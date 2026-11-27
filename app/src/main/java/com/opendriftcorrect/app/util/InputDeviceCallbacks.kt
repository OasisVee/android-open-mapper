package com.opendriftcorrect.app.util

import android.os.Handler
import android.os.HandlerThread

object InputDeviceCallbacks {
    private val thread = HandlerThread("InputDeviceCallbacks").apply { start() }
    val handler: Handler = Handler(thread.looper)
}
