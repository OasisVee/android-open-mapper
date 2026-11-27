package com.opendriftcorrect.app.engine

import android.os.Build
import com.opendriftcorrect.app.util.AppLog
import kotlinx.coroutines.*
import rikka.shizuku.Shizuku
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reads physical controller events directly from the Linux Kernel (`/dev/input/event*`)
 * via Shizuku elevated shell privileges (UID 2000).
 */
class LinuxInputReader(
    private val engine: DriftCorrectionEngine,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "Input"

        private const val ABS_Z = 0x02
        private const val ABS_RX = 0x03
        private const val ABS_RY = 0x04
        private const val ABS_RZ = 0x05
        private const val ABS_GAS = 0x09
        private const val ABS_BRAKE = 0x0a

        private val ABS_CODE_REGEX = Regex("""\b([0-9a-fA-F]{4})\s*:\s*value""")
        private val ABS_AXIS_LINE = Regex("""^([0-9a-fA-F]{4})\s*:\s*(value\b.*)$""")

        private val absNames = mapOf(
            0x00 to "ABS_X", 0x01 to "ABS_Y", 0x02 to "ABS_Z",
            0x03 to "ABS_RX", 0x04 to "ABS_RY", 0x05 to "ABS_RZ",
            0x06 to "ABS_THROTTLE", 0x07 to "ABS_RUDDER", 0x08 to "ABS_WHEEL",
            0x09 to "ABS_GAS", 0x0a to "ABS_BRAKE", 0x10 to "ABS_HAT0X", 0x11 to "ABS_HAT0Y"
        )

        internal fun parseAbsCodes(block: String): Set<Int> {
            val absSection = block.substringAfter("ABS (0003):", missingDelimiterValue = "")
            if (absSection.isEmpty()) return emptySet()
            return ABS_CODE_REGEX.findAll(absSection)
                .mapNotNull { it.groupValues[1].toIntOrNull(16) }
                .toSet()
        }

        internal fun parseAbsAxisLines(block: String): List<String> {
            val absSection = block.substringAfter("ABS (0003):", missingDelimiterValue = "")
            if (absSection.isEmpty()) return emptyList()
            return absSection.lineSequence()
                .map { it.trim() }
                .mapNotNull { line ->
                    val m = ABS_AXIS_LINE.find(line) ?: return@mapNotNull null
                    val code = m.groupValues[1].toIntOrNull(16) ?: return@mapNotNull null
                    val name = absNames[code] ?: "ABS_${m.groupValues[1].lowercase()}"
                    "$name (${m.groupValues[1]}): ${m.groupValues[2]}"
                }
                .toList()
        }

        internal fun axisTarget(layoutType: ControllerLayoutType, code: Int): AxisTarget =
            when (layoutType) {
                ControllerLayoutType.PLAYSTATION -> when (code) {
                    0x0000 -> AxisTarget.LEFT_X
                    0x0001 -> AxisTarget.LEFT_Y
                    0x0002 -> AxisTarget.RIGHT_X
                    0x0005 -> AxisTarget.RIGHT_Y
                    0x0003, 0x000a -> AxisTarget.TRIGGER_L2
                    0x0004, 0x0009 -> AxisTarget.TRIGGER_R2
                    0x0010 -> AxisTarget.HAT_X
                    0x0011 -> AxisTarget.HAT_Y
                    else -> AxisTarget.NONE
                }
                ControllerLayoutType.PLAYSTATION_HID_DRIVER -> when (code) {
                    0x0000 -> AxisTarget.LEFT_X
                    0x0001 -> AxisTarget.LEFT_Y
                    0x0003 -> AxisTarget.RIGHT_X
                    0x0004 -> AxisTarget.RIGHT_Y
                    0x0002 -> AxisTarget.TRIGGER_L2
                    0x0005 -> AxisTarget.TRIGGER_R2
                    0x0010 -> AxisTarget.HAT_X
                    0x0011 -> AxisTarget.HAT_Y
                    else -> AxisTarget.NONE
                }
                ControllerLayoutType.XBOX_BLUETOOTH -> when (code) {
                    0x0000 -> AxisTarget.LEFT_X
                    0x0001 -> AxisTarget.LEFT_Y
                    0x0002 -> AxisTarget.RIGHT_X
                    0x0005 -> AxisTarget.RIGHT_Y
                    0x000a, 0x0006 -> AxisTarget.TRIGGER_L2
                    0x0009, 0x0007 -> AxisTarget.TRIGGER_R2
                    0x0010 -> AxisTarget.HAT_X
                    0x0011 -> AxisTarget.HAT_Y
                    else -> AxisTarget.NONE
                }
                ControllerLayoutType.XBOX_WIRED_USB -> when (code) {
                    0x0000 -> AxisTarget.LEFT_X
                    0x0001 -> AxisTarget.LEFT_Y
                    0x0003 -> AxisTarget.RIGHT_X
                    0x0004 -> AxisTarget.RIGHT_Y
                    0x0002, 0x000a -> AxisTarget.TRIGGER_L2
                    0x0005, 0x0009 -> AxisTarget.TRIGGER_R2
                    0x0010 -> AxisTarget.HAT_X
                    0x0011 -> AxisTarget.HAT_Y
                    else -> AxisTarget.NONE
                }
                ControllerLayoutType.NINTENDO_SWITCH -> when (code) {
                    0x0000 -> AxisTarget.LEFT_X
                    0x0001 -> AxisTarget.LEFT_Y
                    0x0002, 0x0003 -> AxisTarget.RIGHT_X
                    0x0005, 0x0004 -> AxisTarget.RIGHT_Y
                    0x000a -> AxisTarget.TRIGGER_L2
                    0x0009 -> AxisTarget.TRIGGER_R2
                    0x0010 -> AxisTarget.HAT_X
                    0x0011 -> AxisTarget.HAT_Y
                    else -> AxisTarget.NONE
                }
                ControllerLayoutType.GENERIC_BLUETOOTH -> when (code) {
                    0x0000 -> AxisTarget.LEFT_X
                    0x0001 -> AxisTarget.LEFT_Y
                    0x0002 -> AxisTarget.RIGHT_X
                    0x0005 -> AxisTarget.RIGHT_Y
                    0x000a, 0x0003 -> AxisTarget.TRIGGER_L2
                    0x0009, 0x0004 -> AxisTarget.TRIGGER_R2
                    0x0010 -> AxisTarget.HAT_X
                    0x0011 -> AxisTarget.HAT_Y
                    else -> AxisTarget.NONE
                }
                ControllerLayoutType.GENERIC_USB -> when (code) {
                    0x0000 -> AxisTarget.LEFT_X
                    0x0001 -> AxisTarget.LEFT_Y
                    0x0003 -> AxisTarget.RIGHT_X
                    0x0004 -> AxisTarget.RIGHT_Y
                    0x0002, 0x000a -> AxisTarget.TRIGGER_L2
                    0x0005, 0x0009 -> AxisTarget.TRIGGER_R2
                    0x0010 -> AxisTarget.HAT_X
                    0x0011 -> AxisTarget.HAT_Y
                    else -> AxisTarget.NONE
                }
            }

        private val shizukuNewProcessMethod by lazy {
            try {
                val m = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                m.isAccessible = true
                m
            } catch (_: Exception) {
                null
            }
        }

        internal const val EXCLUSIVE_READER_CLASS = "com.opendriftcorrect.app.engine.ExclusiveInputReader"

        internal fun nodeReadCommand(nodePath: String, exclusiveApkPath: String?): Array<String> =
            if (exclusiveApkPath == null || '\'' in exclusiveApkPath || '\'' in nodePath) arrayOf("cat", nodePath)
            else arrayOf("sh", "-c", "CLASSPATH='$exclusiveApkPath' exec /system/bin/app_process /system/bin $EXCLUSIVE_READER_CLASS '$nodePath'")

        internal fun shouldFallBackToCat(exclusive: Boolean, stillCurrent: Boolean): Boolean =
            exclusive && stillCurrent

        private fun spawnShizukuProcess(cmd: Array<String>): Process? {
            return try {
                shizukuNewProcessMethod?.invoke(null, cmd, null, null) as? Process
            } catch (e: Exception) {
                AppLog.e(TAG, "spawnShizukuProcess failed", e)
                null
            }
        }

        private fun closeProcessQuietly(proc: Process?, inStream: InputStream? = null) {
            try { inStream?.close() } catch (_: Exception) {}
            try { proc?.inputStream?.close() } catch (_: Exception) {}
            try { proc?.outputStream?.close() } catch (_: Exception) {}
            try { proc?.errorStream?.close() } catch (_: Exception) {}
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    proc?.destroyForcibly()
                    proc?.waitFor(200, java.util.concurrent.TimeUnit.MILLISECONDS)
                } else {
                    proc?.destroy()
                }
            } catch (_: Exception) {}
        }

        private const val PROCESS_READ_TIMEOUT_MS = 2000L

        private fun readProcessWithTimeout(proc: Process, timeoutMs: Long = PROCESS_READ_TIMEOUT_MS): String? {
            val out = StringBuilder()
            val reader = Thread({
                try {
                    proc.inputStream.bufferedReader().use { out.append(it.readText()) }
                } catch (_: Exception) {
                }
            }, "InputNodeRead")
            reader.isDaemon = true
            reader.start()
            reader.join(timeoutMs)
            if (reader.isAlive) {
                closeProcessQuietly(proc)
                return null
            }
            return out.toString()
        }

        internal fun inspectNodes(): List<GamepadNodeInfo> = findGamepadEventNodes()

        private fun findGamepadEventNodes(): List<GamepadNodeInfo> {
            val nodes = mutableListOf<GamepadNodeInfo>()
            val seenPaths = mutableSetOf<String>()
            try {
                var content: String? = null

                try {
                    val proc = spawnShizukuProcess(arrayOf("getevent", "-p"))
                    if (proc != null) {
                        try {
                            content = readProcessWithTimeout(proc)
                        } finally {
                            closeProcessQuietly(proc)
                        }
                    }
                } catch (_: Exception) {}

                if (content.isNullOrBlank()) {
                    try {
                        val proc = spawnShizukuProcess(arrayOf("cat", "/proc/bus/input/devices"))
                        if (proc != null) {
                            try {
                                content = readProcessWithTimeout(proc)
                            } finally {
                                closeProcessQuietly(proc)
                            }
                        }
                    } catch (_: Exception) {}
                }

                if (content.isNullOrBlank()) {
                    val f = File("/proc/bus/input/devices")
                    if (f.exists() && f.canRead()) {
                        content = f.readText()
                    }
                }

                if (!content.isNullOrBlank()) {
                    val blocks = if (content.contains("add device ")) {
                        content.split(Regex("""(?=add device \d+:)"""))
                    } else {
                        content.split("\n\n")
                    }

                    for (block in blocks) {
                        val info = parseGamepadNodeInfo(block)
                        if (info != null && seenPaths.add(info.nodePath)) {
                            nodes.add(info)
                        }
                    }
                }
            } catch (_: Exception) {
            }
            return nodes
        }

        internal fun parseGamepadNodeInfo(block: String): GamepadNodeInfo? {
            val isVirtualOrInternal = block.contains("uinput", ignoreCase = true) ||
                block.contains("xiaomi", ignoreCase = true) ||
                block.contains("touchscreen", ignoreCase = true) ||
                block.contains("touch_dev", ignoreCase = true) ||
                block.contains("sensor", ignoreCase = true) ||
                block.contains("goodix", ignoreCase = true) ||
                block.contains("fts_ts", ignoreCase = true) ||
                block.contains("gpio-keys", ignoreCase = true) ||
                block.contains("gpio-keypad", ignoreCase = true) ||
                block.contains("keypad", ignoreCase = true) ||
                block.contains("kpd", ignoreCase = true) ||
                block.contains("pmic", ignoreCase = true) ||
                block.contains("snd-card", ignoreCase = true) ||
                block.contains("jack", ignoreCase = true) ||
                block.contains("headset", ignoreCase = true) ||
                block.contains("touchpad", ignoreCase = true) ||
                block.contains("INPUT_PROP_BUTTONPAD")

            if (isVirtualOrInternal) return null

            val isGamepad = block.contains("gamepad", ignoreCase = true) ||
                block.contains("controller", ignoreCase = true) ||
                block.contains("joystick", ignoreCase = true) ||
                block.contains("joypad", ignoreCase = true) ||
                block.contains("dualsense", ignoreCase = true) ||
                block.contains("dualshock", ignoreCase = true) ||
                block.contains("xbox", ignoreCase = true) ||
                block.contains("x-box", ignoreCase = true) ||
                block.contains("pro controller", ignoreCase = true) ||
                block.contains("switch", ignoreCase = true) ||
                block.contains("8bitdo", ignoreCase = true) ||
                block.contains("gamesir", ignoreCase = true) ||
                block.contains("ipega", ignoreCase = true) ||
                block.contains("scrcpy", ignoreCase = true) ||
                Regex("""\bpad\b""", RegexOption.IGNORE_CASE).containsMatchIn(block) ||
                block.contains("0130") || block.contains("BTN_GAMEPAD") || block.contains("BTN_SOUTH") ||
                block.contains("EV=1b") || block.contains("EV=13")

            if (!isGamepad) return null

            val eventNode = Regex("""add device \d+:\s*(/dev/input/event\d+)""").find(block)?.groupValues?.get(1)
                ?: Regex("""Handlers=.*?(event\d+)""").find(block)?.let { "/dev/input/${it.groupValues[1]}" }
                ?: Regex("""(/dev/input/event\d+)""").find(block)?.groupValues?.get(1)
                ?: return null

            val nameMatch = Regex("""name:\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(block)
                ?: Regex("""N:\s*Name="([^"]+)"""", RegexOption.IGNORE_CASE).find(block)
            val devName = nameMatch?.groupValues?.get(1)?.trim() ?: "Gamepad"

            val absCodes = parseAbsCodes(block)
            val hasAbsGasOrBrake = ABS_GAS in absCodes || ABS_BRAKE in absCodes ||
                block.contains("ABS_GAS", ignoreCase = true) ||
                block.contains("ABS_BRAKE", ignoreCase = true)
            val hasRightStickOnZRz = hasAbsGasOrBrake &&
                ABS_Z in absCodes && ABS_RZ in absCodes &&
                ABS_RX !in absCodes && ABS_RY !in absCodes

            val isBluetooth = block.contains("Bus=0005", ignoreCase = true) ||
                devName.contains("wireless", ignoreCase = true) ||
                devName.contains("bluetooth", ignoreCase = true) ||
                devName.contains("bt", ignoreCase = true)

            val vendorMatch = Regex("""Vendor=([0-9a-fA-F]+)""").find(block)
            val vendorHex = vendorMatch?.groupValues?.get(1)?.lowercase() ?: ""

            val isPlayStation = vendorHex == "054c" ||
                devName.contains("sony", ignoreCase = true) ||
                devName.contains("dualsense", ignoreCase = true) ||
                devName.contains("dualshock", ignoreCase = true) ||
                devName.contains("playstation", ignoreCase = true) ||
                (devName.contains("wireless controller", ignoreCase = true) && !devName.contains("xbox", ignoreCase = true))

            val isSwitch = vendorHex == "057e" ||
                devName.contains("nintendo", ignoreCase = true) ||
                devName.contains("joy-con", ignoreCase = true) ||
                devName.contains("switch", ignoreCase = true)

            val isXbox = vendorHex == "045e" ||
                devName.contains("xbox", ignoreCase = true) ||
                devName.contains("microsoft", ignoreCase = true) ||
                devName.contains("x-box", ignoreCase = true)

            val abs0Match = Regex("""(?:0000|ABS_X)\s*:\s*.*?\bmin\s*(-?\d+)\s*,\s*max\s*(-?\d+)""", RegexOption.IGNORE_CASE).find(block)
            val hardwareStickRange: StickRangeMode? = if (abs0Match != null) {
                val minVal = abs0Match.groupValues[1].toLongOrNull() ?: 0L
                val maxVal = abs0Match.groupValues[2].toLongOrNull() ?: 65535L
                when {
                    minVal < 0L -> StickRangeMode.SIGNED_16BIT
                    maxVal <= 255L -> StickRangeMode.UNSIGNED_8BIT
                    else -> StickRangeMode.UNSIGNED_16BIT
                }
            } else null

            val hasRightStickOnRxRy = ABS_RX in absCodes && ABS_RY in absCodes

            val layoutType: ControllerLayoutType = when {
                isPlayStation && hasRightStickOnRxRy -> ControllerLayoutType.PLAYSTATION_HID_DRIVER
                isPlayStation -> ControllerLayoutType.PLAYSTATION
                isSwitch -> ControllerLayoutType.NINTENDO_SWITCH
                isXbox && isBluetooth -> ControllerLayoutType.XBOX_BLUETOOTH
                isXbox && !isBluetooth -> ControllerLayoutType.XBOX_WIRED_USB
                isBluetooth -> ControllerLayoutType.GENERIC_BLUETOOTH
                hasRightStickOnZRz -> ControllerLayoutType.GENERIC_BLUETOOTH
                hasAbsGasOrBrake -> ControllerLayoutType.GENERIC_USB
                else -> ControllerLayoutType.XBOX_WIRED_USB
            }

            val stickRange: StickRangeMode = hardwareStickRange ?: when (layoutType) {
                ControllerLayoutType.PLAYSTATION -> if (isBluetooth) StickRangeMode.UNSIGNED_8BIT else StickRangeMode.UNSIGNED_16BIT
                ControllerLayoutType.PLAYSTATION_HID_DRIVER -> StickRangeMode.UNSIGNED_8BIT
                ControllerLayoutType.NINTENDO_SWITCH -> StickRangeMode.SIGNED_16BIT
                ControllerLayoutType.XBOX_BLUETOOTH -> StickRangeMode.UNSIGNED_16BIT
                ControllerLayoutType.XBOX_WIRED_USB -> StickRangeMode.UNSIGNED_16BIT
                ControllerLayoutType.GENERIC_BLUETOOTH -> StickRangeMode.UNSIGNED_16BIT
                ControllerLayoutType.GENERIC_USB -> StickRangeMode.AUTO
            }

            return GamepadNodeInfo(
                nodePath = eventNode,
                name = devName,
                layoutType = layoutType,
                stickRange = stickRange,
                isBluetooth = isBluetooth,
                absAxes = parseAbsAxisLines(block)
            )
        }
    }

    private val activeProcesses = mutableListOf<Process>()
    private val activeStreams = mutableListOf<InputStream>()
    private val childJobs = mutableListOf<Job>()
    private val processLock = Any()
    private val isStartingOrRunning = AtomicBoolean(false)
    @Volatile
    private var isRunning = false
    private var readerJob: Job? = null

    private val ltActive = AtomicBoolean(false)
    private val rtActive = AtomicBoolean(false)
    private val hatUp = AtomicBoolean(false)
    private val hatDown = AtomicBoolean(false)
    private val hatLeft = AtomicBoolean(false)
    private val hatRight = AtomicBoolean(false)

    @Volatile var exclusiveApkPath: String? = null
    @Volatile private var generation = 0
    private val lifecycleLock = Any()

    private fun logReaderMessages(proc: Process, node: String) {
        Thread({
            runCatching {
                proc.errorStream.bufferedReader().forEachLine { AppLog.i(TAG, "exclusive $node: $it") }
            }
        }, "ExclusiveReaderLog").apply { isDaemon = true }.start()
    }

    fun start() {
        synchronized(lifecycleLock) { startLocked() }
    }

    internal fun isReaderRunning(): Boolean = isRunning

    private fun startLocked() {
        if (!engine.isEngineRunning) return
        if (!isStartingOrRunning.compareAndSet(false, true)) return
        val gen = generation
        isRunning = true

        readerJob = scope.launch(Dispatchers.IO) {
            val currentJob = coroutineContext[Job]
            try {
                if (!isRunning) {
                    if (readerJob === currentJob) isStartingOrRunning.set(false)
                    return@launch
                }
                val gamepadNodes = findGamepadEventNodes()
                if (!isRunning) {
                    if (readerJob === currentJob) isStartingOrRunning.set(false)
                    return@launch
                }
                val is64Bit = isKernel64Bit()
                if (!isRunning) {
                    if (readerJob === currentJob) isStartingOrRunning.set(false)
                    return@launch
                }

                if (gamepadNodes.isNotEmpty()) {
                    var launchedCount = 0
                    for (nodeInfo in gamepadNodes) {
                        if (!isRunning) break
                        val child = launch(Dispatchers.IO) {
                            val myJob = coroutineContext[Job]
                            var apk = exclusiveApkPath
                            try {
                                while (true) {
                                    val proc = spawnShizukuProcess(nodeReadCommand(nodeInfo.nodePath, apk)) ?: return@launch
                                    val inStream = proc.inputStream
                                    synchronized(processLock) {
                                        if (!isRunning || gen != generation) {
                                            closeProcessQuietly(proc, inStream)
                                            return@launch
                                        }
                                        activeProcesses.add(proc)
                                        activeStreams.add(inStream)
                                    }
                                    if (apk != null) logReaderMessages(proc, nodeInfo.nodePath)
                                    try {
                                        runBinaryStream(inStream, is64Bit, nodeInfo)
                                    } finally {
                                        synchronized(processLock) {
                                            activeProcesses.remove(proc)
                                            activeStreams.remove(inStream)
                                        }
                                        closeProcessQuietly(proc, inStream)
                                    }
                                    if (shouldFallBackToCat(apk != null, isRunning && gen == generation)) {
                                        AppLog.w(TAG, "exclusive reader for ${nodeInfo.nodePath} ended, reading it normally")
                                        apk = null
                                        continue
                                    }
                                    break
                                }
                            } finally {
                                synchronized(processLock) { childJobs.remove(myJob) }
                            }
                        }
                        synchronized(processLock) {
                            if (isRunning) {
                                childJobs.add(child)
                                launchedCount++
                            } else {
                                child.cancel()
                            }
                        }
                    }
                    if (launchedCount == 0 && isRunning) {
                        if (readerJob === currentJob) {
                            isRunning = false
                            isStartingOrRunning.set(false)
                        }
                    } else {
                        val jobsToWait = synchronized(processLock) { childJobs.toList() }
                        jobsToWait.joinAll()
                    }
                } else {
                    val proc = spawnShizukuProcess(arrayOf("getevent", "-q"))
                    if (proc == null) {
                        if (readerJob === currentJob) {
                            isRunning = false
                            isStartingOrRunning.set(false)
                        }
                        return@launch
                    }
                    val inStream = proc.inputStream
                    val fallbackNode = GamepadNodeInfo(
                        nodePath = "getevent_fallback",
                        name = "Generic Fallback",
                        layoutType = ControllerLayoutType.GENERIC_BLUETOOTH,
                        stickRange = StickRangeMode.AUTO,
                        isBluetooth = true
                    )
                    synchronized(processLock) {
                        if (!isRunning) {
                            closeProcessQuietly(proc, inStream)
                            if (readerJob === currentJob) isStartingOrRunning.set(false)
                            return@launch
                        }
                        activeProcesses.add(proc)
                        activeStreams.add(inStream)
                    }
                    try {
                        runAsciiHexStream(inStream, fallbackNode)
                    } finally {
                        synchronized(processLock) {
                            activeProcesses.remove(proc)
                            activeStreams.remove(inStream)
                        }
                        closeProcessQuietly(proc, inStream)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (readerJob === currentJob) {
                    isStartingOrRunning.set(false)
                    isRunning = false
                }
                AppLog.e(TAG, "reader loop failure", e)
            } finally {
                if (readerJob === currentJob) {
                    isStartingOrRunning.set(false)
                    isRunning = false
                    engine.resetAllInputs()
                }
            }
        }
    }

    fun stop() {
        synchronized(lifecycleLock) { stopLocked() }
    }

    private fun stopLocked() {
        generation++
        isRunning = false
        readerJob?.cancel()
        synchronized(processLock) {
            for (job in childJobs) {
                job.cancel()
            }
            childJobs.clear()

            for (stream in activeStreams) {
                try {
                    stream.close()
                } catch (_: Exception) {}
            }
            activeStreams.clear()

            for (proc in activeProcesses) {
                closeProcessQuietly(proc)
            }
            activeProcesses.clear()
        }
        ltActive.set(false)
        rtActive.set(false)
        hatUp.set(false)
        hatDown.set(false)
        hatLeft.set(false)
        hatRight.set(false)
        isStartingOrRunning.set(false)
        engine.resetAllInputs()
    }

    fun restart() {
        synchronized(lifecycleLock) {
            stopLocked()
            startLocked()
        }
    }

    private fun runBinaryStream(inStream: InputStream, is64Bit: Boolean, nodeInfo: GamepadNodeInfo) {
        val structSize = if (is64Bit) BinaryInputParser.STRUCT_SIZE_64 else BinaryInputParser.STRUCT_SIZE_32
        val buf = ByteArray(structSize)
        val rawEvent = BinaryInputParser.RawInputEvent()

        try {
            while (isRunning) {
                var bytesRead = 0
                while (bytesRead < structSize && isRunning) {
                    val count = inStream.read(buf, bytesRead, structSize - bytesRead)
                    if (count == -1) return
                    bytesRead += count
                }
                if (bytesRead == structSize && isRunning) {
                    val ok = if (is64Bit) {
                        BinaryInputParser.parseBinaryEvent64(buf, 0, rawEvent)
                    } else {
                        BinaryInputParser.parseBinaryEvent32(buf, 0, rawEvent)
                    }
                    if (ok) {
                        dispatchRawEvent(rawEvent, nodeInfo)
                    }
                }
            }
        } catch (_: java.io.IOException) {
        } catch (e: Exception) {
            AppLog.e(TAG, "runBinaryStream error", e)
        } finally {
            try { inStream.close() } catch (_: Exception) {}
        }
    }

    private fun runAsciiHexStream(inStream: InputStream, nodeInfo: GamepadNodeInfo) {
        val readBuffer = ByteArray(4096)
        val lineBuffer = ByteArray(256)
        var linePos = 0
        val rawEvent = BinaryInputParser.RawInputEvent()

        try {
            while (isRunning) {
                val count = inStream.read(readBuffer)
                if (count == -1) break

                for (i in 0 until count) {
                    val b = readBuffer[i]
                    if (b == '\n'.code.toByte()) {
                        if (linePos > 0) {
                            if (BinaryInputParser.parseAsciiHexLine(lineBuffer, 0, linePos, rawEvent)) {
                                dispatchRawEvent(rawEvent, nodeInfo)
                            }
                            linePos = 0
                        }
                    } else {
                        if (linePos < lineBuffer.size) {
                            lineBuffer[linePos++] = b
                        } else {
                            linePos = 0
                        }
                    }
                }
            }
        } catch (_: java.io.IOException) {
        } catch (e: Exception) {
            AppLog.e(TAG, "runAsciiHexStream error", e)
        } finally {
            try { inStream.close() } catch (_: Exception) {}
        }
    }

    private fun dispatchRawEvent(event: BinaryInputParser.RawInputEvent, nodeInfo: GamepadNodeInfo) {
        when (event.type) {
            BinaryInputParser.EV_KEY -> {
                val btnName = BinaryInputParser.evKeyToButtonName(event.code, nodeInfo.layoutType) ?: return
                if (event.value == 1L) {
                    engine.onRawButtonDown(btnName)
                } else if (event.value == 0L) {
                    engine.onRawButtonUp(btnName)
                }
            }
            BinaryInputParser.EV_ABS -> {
                handleAbsoluteAxis(nodeInfo, event.code, event.value)
            }
        }
    }

    private fun normalizeTrigger(rawValue: Long, layoutType: ControllerLayoutType): Float {
        return when (layoutType) {
            ControllerLayoutType.XBOX_BLUETOOTH -> (rawValue.toFloat() / 1023f).coerceIn(0f, 1f)
            ControllerLayoutType.PLAYSTATION, ControllerLayoutType.PLAYSTATION_HID_DRIVER ->
                (rawValue.toFloat() / 255f).coerceIn(0f, 1f)
            ControllerLayoutType.XBOX_WIRED_USB -> when {
                rawValue < 0L -> ((rawValue + 32768L).toFloat() / 65535f).coerceIn(0f, 1f)
                rawValue > 32767L -> (rawValue.toFloat() / 65535f).coerceIn(0f, 1f)
                rawValue > 255L -> (rawValue.toFloat() / 32767f).coerceIn(0f, 1f)
                else -> (rawValue.toFloat() / 255f).coerceIn(0f, 1f)
            }
            ControllerLayoutType.NINTENDO_SWITCH -> when {
                rawValue < 0L -> ((rawValue + 32768L).toFloat() / 65535f).coerceIn(0f, 1f)
                rawValue > 255L -> (rawValue.toFloat() / 32767f).coerceIn(0f, 1f)
                else -> (rawValue.toFloat() / 255f).coerceIn(0f, 1f)
            }
            ControllerLayoutType.GENERIC_BLUETOOTH, ControllerLayoutType.GENERIC_USB -> when {
                rawValue < 0L -> ((rawValue + 32768L).toFloat() / 65535f).coerceIn(0f, 1f)
                rawValue > 32767L -> (rawValue.toFloat() / 65535f).coerceIn(0f, 1f)
                rawValue > 1023L -> (rawValue.toFloat() / 32767f).coerceIn(0f, 1f)
                rawValue > 255L -> (rawValue.toFloat() / 1023f).coerceIn(0f, 1f)
                else -> (rawValue.toFloat() / 255f).coerceIn(0f, 1f)
            }
        }
    }

    private fun handleAbsoluteAxis(nodeInfo: GamepadNodeInfo, code: Int, rawValue: Long) {
        if (nodeInfo.stickRange == StickRangeMode.AUTO) {
            if (rawValue > 32767L) {
                nodeInfo.stickRange = StickRangeMode.UNSIGNED_16BIT
            } else if (rawValue < 0L) {
                nodeInfo.stickRange = StickRangeMode.SIGNED_16BIT
            }
        }

        when (axisTarget(nodeInfo.layoutType, code)) {
            AxisTarget.LEFT_X -> engine.rawLx = BinaryInputParser.normalizeStick(rawValue, nodeInfo.stickRange)
            AxisTarget.LEFT_Y -> engine.rawLy = BinaryInputParser.normalizeStick(rawValue, nodeInfo.stickRange)
            AxisTarget.RIGHT_X -> engine.rawRx = BinaryInputParser.normalizeStick(rawValue, nodeInfo.stickRange)
            AxisTarget.RIGHT_Y -> engine.rawRy = BinaryInputParser.normalizeStick(rawValue, nodeInfo.stickRange)
            AxisTarget.TRIGGER_L2 -> handleTriggerL2(normalizeTrigger(rawValue, nodeInfo.layoutType))
            AxisTarget.TRIGGER_R2 -> handleTriggerR2(normalizeTrigger(rawValue, nodeInfo.layoutType))
            AxisTarget.HAT_X -> handleHatX(rawValue)
            AxisTarget.HAT_Y -> handleHatY(rawValue)
            AxisTarget.NONE -> {}
        }
    }

    private fun handleTriggerL2(norm: Float) {
        engine.lTrigger = norm
        val isDown = norm > 0.25f
        val prev = ltActive.getAndSet(isDown)
        if (isDown != prev) {
            if (isDown) engine.onRawButtonDown("BUTTON_L2")
            else engine.onRawButtonUp("BUTTON_L2")
        }
    }

    private fun handleTriggerR2(norm: Float) {
        engine.rTrigger = norm
        val isDown = norm > 0.25f
        val prev = rtActive.getAndSet(isDown)
        if (isDown != prev) {
            if (isDown) engine.onRawButtonDown("BUTTON_R2")
            else engine.onRawButtonUp("BUTTON_R2")
        }
    }

    private fun handleHatX(rawValue: Long) {
        engine.hatX = when {
            rawValue < 0L -> -1f
            rawValue > 0L -> 1f
            else -> 0f
        }
        val leftNow = rawValue < 0
        val rightNow = rawValue > 0

        val prevLeft = hatLeft.getAndSet(leftNow)
        if (leftNow != prevLeft) {
            if (leftNow) engine.onRawButtonDown("DPAD_LEFT")
            else engine.onRawButtonUp("DPAD_LEFT")
        }
        val prevRight = hatRight.getAndSet(rightNow)
        if (rightNow != prevRight) {
            if (rightNow) engine.onRawButtonDown("DPAD_RIGHT")
            else engine.onRawButtonUp("DPAD_RIGHT")
        }
    }

    private fun handleHatY(rawValue: Long) {
        engine.hatY = when {
            rawValue < 0L -> -1f
            rawValue > 0L -> 1f
            else -> 0f
        }
        val upNow = rawValue < 0
        val downNow = rawValue > 0

        val prevUp = hatUp.getAndSet(upNow)
        if (upNow != prevUp) {
            if (upNow) engine.onRawButtonDown("DPAD_UP")
            else engine.onRawButtonUp("DPAD_UP")
        }
        val prevDown = hatDown.getAndSet(downNow)
        if (downNow != prevDown) {
            if (downNow) engine.onRawButtonDown("DPAD_DOWN")
            else engine.onRawButtonUp("DPAD_DOWN")
        }
    }

    private fun isKernel64Bit(): Boolean {
        return try {
            val arch = System.getProperty("os.arch") ?: ""
            arch.contains("64") || android.os.Process.is64Bit()
        } catch (_: Exception) {
            true
        }
    }
}

internal enum class AxisTarget {
    LEFT_X, LEFT_Y, RIGHT_X, RIGHT_Y, TRIGGER_L2, TRIGGER_R2, HAT_X, HAT_Y, NONE
}

data class GamepadNodeInfo(
    val nodePath: String,
    val name: String,
    val layoutType: ControllerLayoutType,
    var stickRange: StickRangeMode,
    val isBluetooth: Boolean,
    val absAxes: List<String> = emptyList()
)
