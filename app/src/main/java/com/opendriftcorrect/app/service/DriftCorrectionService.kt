package com.opendriftcorrect.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.opendriftcorrect.app.MainActivity
import com.opendriftcorrect.app.R
import com.opendriftcorrect.app.data.repository.DriftCalibrationRepository
import com.opendriftcorrect.app.engine.DriftCorrectionEngine
import com.opendriftcorrect.app.injector.ShizukuGamepadInjector
import com.opendriftcorrect.app.injector.ShizukuManager
import com.opendriftcorrect.app.injector.ShizukuStatus
import com.opendriftcorrect.app.util.AppLog
import com.opendriftcorrect.app.util.InputDeviceCallbacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DriftCorrectionService : LifecycleService() {

    companion object {
        const val CHANNEL_ID = "opendriftcorrect_service_channel"
        const val NOTIFICATION_ID = 2026
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunningFlow: StateFlow<Boolean> = _isServiceRunning.asStateFlow()
        val isServiceRunning: Boolean get() = _isServiceRunning.value

        @Volatile
        var activeEngine: DriftCorrectionEngine? = null
            private set
    }

    private lateinit var repository: DriftCalibrationRepository
    private lateinit var injector: ShizukuGamepadInjector
    private lateinit var engine: DriftCorrectionEngine

    private val mainHandler = Handler(Looper.getMainLooper())

    private val bluetoothDisconnectReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val devClass = device?.bluetoothClass
                    val isGamepadOrPeripheral = devClass?.let {
                        it.majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL ||
                            it.deviceClass == 0x0504 ||
                            it.deviceClass == 0x0508
                    } ?: false

                    InputDeviceCallbacks.handler.post {
                        if (isGamepadOrPeripheral || !engine.checkConnectedGamepads()) {
                            engine.resetAllInputs()
                        }
                    }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                        InputDeviceCallbacks.handler.post {
                            engine.resetAllInputs()
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = DriftCalibrationRepository.getInstance(this)
        injector = ShizukuGamepadInjector()
        engine = DriftCorrectionEngine(this, injector, lifecycleScope)
        activeEngine = engine

        createNotificationChannel()

        lifecycleScope.launch {
            repository.settingsFlow.collect { updated ->
                engine.updateSettings(updated)
                if (_isServiceRunning.value) {
                    updateNotification()
                }
            }
        }

        lifecycleScope.launch {
            ShizukuManager.status.collect { status ->
                if (status == ShizukuStatus.RUNNING_AUTHORIZED) {
                    withContext(Dispatchers.IO) {
                        engine.onShizukuReconnected()
                    }
                } else if (_isServiceRunning.value && status == ShizukuStatus.DEAD) {
                    mainHandler.post {
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.service_shizuku_lost),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        val btFilter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(
                this,
                bluetoothDisconnectReceiver,
                btFilter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopDriftService()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                startDriftService()
            }
        }
        return START_STICKY
    }

    private fun startDriftService() {
        if (!_isServiceRunning.value) {
            _isServiceRunning.value = true
            val notif = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
            engine.start(repository.currentSettings)
            AppLog.i("Service", "DriftCorrectionService started")
        } else {
            engine.updateSettings(repository.currentSettings)
            updateNotification()
        }
    }

    private fun stopDriftService() {
        _isServiceRunning.value = false
        engine.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        AppLog.i("Service", "DriftCorrectionService stopped")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val cfg = repository.currentSettings
        val lsDz = (cfg.leftStick.innerDeadzone * 100).toInt()
        val rsDz = (cfg.rightStick.innerDeadzone * 100).toInt()

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, DriftCorrectionService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.service_notif_title))
            .setContentText(getString(R.string.service_notif_text, lsDz, rsDz))
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.btn_disable_correction_short), stopPending)
            .build()
    }

    override fun onBind(intent: Intent): IBinder? {
        return super.onBind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        _isServiceRunning.value = false
        activeEngine = null
        engine.stop()
        try {
            unregisterReceiver(bluetoothDisconnectReceiver)
        } catch (_: Exception) {}
    }
}
