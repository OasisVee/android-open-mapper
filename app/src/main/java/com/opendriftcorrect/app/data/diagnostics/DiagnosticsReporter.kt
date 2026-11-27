package com.opendriftcorrect.app.data.diagnostics

import android.content.Context
import android.os.Build
import android.view.InputDevice
import android.view.MotionEvent
import com.opendriftcorrect.app.BuildConfig
import com.opendriftcorrect.app.data.model.DriftCorrectionSettings
import com.opendriftcorrect.app.data.model.GamepadDetector
import com.opendriftcorrect.app.data.repository.DriftCalibrationRepository
import com.opendriftcorrect.app.engine.LinuxInputReader
import com.opendriftcorrect.app.injector.ShizukuManager
import com.opendriftcorrect.app.util.AppLog
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object DiagnosticsReporter {

    private val fileTimestamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    private val humanTimestamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun collect(context: Context, settings: DriftCorrectionSettings?, userNote: String): DiagnosticsReport {
        val crashLines = readCrashLines(context)
        val summary = settings?.let {
            runCatching { DriftCalibrationRepository.getInstance(context).exportToJson(it) }.getOrNull()
        }
        val (inputNodes, inputNodesReason) = readInputNodes()

        return DiagnosticsReport(
            generatedAt = LocalDateTime.now().format(humanTimestamp),
            userNote = userNote,
            appVersion = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidRelease = Build.VERSION.RELEASE ?: "?",
            sdkInt = Build.VERSION.SDK_INT,
            manufacturer = Build.MANUFACTURER ?: "?",
            model = Build.MODEL ?: "?",
            device = Build.DEVICE ?: "?",
            abis = Build.SUPPORTED_ABIS?.toList() ?: emptyList(),
            display = Build.DISPLAY ?: "?",
            shizukuStatus = ShizukuManager.status.value.name,
            shizukuAuthorized = ShizukuManager.isAuthorized(),
            gamepads = GamepadDetector.getConnectedGamepads(context).map { device ->
                GamepadInfo(
                    name = device.name,
                    connection = if (device.isBluetooth) "Bluetooth" else "USB-C OTG",
                    batteryPercent = device.batteryPercent,
                    axes = readAndroidAxes(device.id)
                )
            },
            driftCalibrationSummary = summary,
            logLines = crashLines + AppLog.snapshot(),
            logWindow = combineLogWindow(crashLines.size, AppLog.windowLabel()),
            inputNodes = inputNodes,
            inputNodesUnavailableReason = inputNodesReason
        )
    }

    private fun readAndroidAxes(deviceId: Int): List<GamepadAxis> = try {
        InputDevice.getDevice(deviceId)?.motionRanges
            ?.map { GamepadAxis(MotionEvent.axisToString(it.axis), it.min, it.max) }
            ?.sortedBy { it.name }
            ?: emptyList()
    } catch (_: Throwable) {
        emptyList()
    }

    private fun readInputNodes(): Pair<List<InputNodeInfo>, String?> {
        if (!ShizukuManager.isAuthorized()) {
            return emptyList<InputNodeInfo>() to "Shizuku ${ShizukuManager.status.value.name}"
        }
        return try {
            val nodes = LinuxInputReader.inspectNodes().map { node ->
                InputNodeInfo(
                    path = node.nodePath,
                    name = node.name,
                    layout = node.layoutType.name,
                    stickRange = node.stickRange.name,
                    axes = node.absAxes
                )
            }
            nodes to null
        } catch (e: Throwable) {
            emptyList<InputNodeInfo>() to (e.message ?: "inspection failed")
        }
    }

    private fun readCrashLines(context: Context): List<String> {
        val file = File(context.cacheDir, AppLog.CRASH_LOG_NAME)
        if (!file.exists()) return emptyList()
        return runCatching { file.readLines().filter { it.isNotBlank() } }.getOrElse { emptyList() }
    }

    fun writeToCache(context: Context, report: DiagnosticsReport): File {
        val dir = File(context.cacheDir, "reports")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "OpenDriftCorrect-report-${LocalDateTime.now().format(fileTimestamp)}.txt")
        file.writeText(report.format())
        return file
    }
}
