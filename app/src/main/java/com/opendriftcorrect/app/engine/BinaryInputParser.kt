package com.opendriftcorrect.app.engine

/**
 * High-performance, zero-allocation binary parser for Linux Input Events (`struct input_event`).
 */
object BinaryInputParser {
    const val STRUCT_SIZE_64 = 24
    const val STRUCT_SIZE_32 = 16

    const val EV_SYN = 0x0000
    const val EV_KEY = 0x0001
    const val EV_REL = 0x0002
    const val EV_ABS = 0x0003

    class RawInputEvent {
        var type: Int = 0
        var code: Int = 0
        var value: Long = 0L

        fun set(t: Int, c: Int, v: Long) {
            type = t
            code = c
            value = v
        }

        fun reset() {
            type = 0
            code = 0
            value = 0L
        }
    }

    fun parseBinaryEvent64(bytes: ByteArray, offset: Int, outEvent: RawInputEvent): Boolean {
        if (bytes.size < offset + STRUCT_SIZE_64) return false

        val type = (bytes[offset + 16].toInt() and 0xFF) or
            ((bytes[offset + 17].toInt() and 0xFF) shl 8)

        val code = (bytes[offset + 18].toInt() and 0xFF) or
            ((bytes[offset + 19].toInt() and 0xFF) shl 8)

        val b0 = bytes[offset + 20].toLong() and 0xFFL
        val b1 = bytes[offset + 21].toLong() and 0xFFL
        val b2 = bytes[offset + 22].toLong() and 0xFFL
        val b3 = bytes[offset + 23].toLong() and 0xFFL
        val rawValue = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)

        val value = if ((b3 and 0x80L) != 0L) {
            rawValue or -0x100000000L
        } else {
            rawValue
        }

        outEvent.set(type, code, value)
        return true
    }

    fun parseBinaryEvent32(bytes: ByteArray, offset: Int, outEvent: RawInputEvent): Boolean {
        if (bytes.size < offset + STRUCT_SIZE_32) return false

        val type = (bytes[offset + 8].toInt() and 0xFF) or
            ((bytes[offset + 9].toInt() and 0xFF) shl 8)

        val code = (bytes[offset + 10].toInt() and 0xFF) or
            ((bytes[offset + 11].toInt() and 0xFF) shl 8)

        val b0 = bytes[offset + 12].toLong() and 0xFFL
        val b1 = bytes[offset + 13].toLong() and 0xFFL
        val b2 = bytes[offset + 14].toLong() and 0xFFL
        val b3 = bytes[offset + 15].toLong() and 0xFFL
        val rawValue = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)

        val value = if ((b3 and 0x80L) != 0L) {
            rawValue or -0x100000000L
        } else {
            rawValue
        }

        outEvent.set(type, code, value)
        return true
    }

    fun parseAsciiHexLine(bytes: ByteArray, start: Int, length: Int, outEvent: RawInputEvent): Boolean {
        if (length < 16) return false

        var idx = start + length - 1

        while (idx >= start && (bytes[idx] == ' '.code.toByte() || bytes[idx] == '\r'.code.toByte() || bytes[idx] == '\n'.code.toByte() || bytes[idx] == '\t'.code.toByte())) {
            idx--
        }
        if (idx < start) return false

        val valueEnd = idx
        while (idx >= start && bytes[idx] != ' '.code.toByte() && bytes[idx] != '\t'.code.toByte()) {
            idx--
        }
        val valueStart = idx + 1
        if (valueStart > valueEnd) return false

        while (idx >= start && (bytes[idx] == ' '.code.toByte() || bytes[idx] == '\t'.code.toByte())) {
            idx--
        }

        val codeEnd = idx
        while (idx >= start && bytes[idx] != ' '.code.toByte() && bytes[idx] != '\t'.code.toByte()) {
            idx--
        }
        val codeStart = idx + 1
        if (codeStart > codeEnd) return false

        while (idx >= start && (bytes[idx] == ' '.code.toByte() || bytes[idx] == '\t'.code.toByte())) {
            idx--
        }

        val typeEnd = idx
        while (idx >= start && bytes[idx] != ' '.code.toByte() && bytes[idx] != '\t'.code.toByte() && bytes[idx] != ':'.code.toByte()) {
            idx--
        }
        val typeStart = idx + 1
        if (typeStart > typeEnd) return false

        val type = parseHexInt(bytes, typeStart, typeEnd - typeStart + 1)
        if (type < 0) return false

        val code = parseHexInt(bytes, codeStart, codeEnd - codeStart + 1)
        if (code < 0) return false

        val valueLen = valueEnd - valueStart + 1
        if (valueLen <= 0 || valueLen > 16) return false
        var valueLong = 0L
        for (i in 0 until valueLen) {
            val d = hexCharToInt(bytes[valueStart + i])
            if (d < 0) return false
            valueLong = (valueLong shl 4) or d.toLong()
        }

        val signedValue = if ((valueLong and 0x80000000L) != 0L && valueLong <= 0xFFFFFFFFL) {
            valueLong or -0x100000000L
        } else {
            valueLong
        }

        outEvent.set(type, code, signedValue)
        return true
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun hexCharToInt(b: Byte): Int {
        val c = b.toInt()
        return when (c) {
            in 0x30..0x39 -> c - 0x30
            in 0x61..0x66 -> c - 0x61 + 10
            in 0x41..0x46 -> c - 0x41 + 10
            else -> -1
        }
    }

    private fun parseHexInt(bytes: ByteArray, start: Int, len: Int): Int {
        if (len <= 0 || len > 8) return -1
        var result = 0
        for (i in 0 until len) {
            val d = hexCharToInt(bytes[start + i])
            if (d < 0) return -1
            result = (result shl 4) or d
        }
        return result
    }

    fun normalizeStick(raw: Long, rangeMode: StickRangeMode = StickRangeMode.UNSIGNED_16BIT): Float {
        return when (rangeMode) {
            StickRangeMode.UNSIGNED_8BIT -> {
                val delta = (raw - 128L).toFloat()
                if (delta > 0f) (delta / 127f).coerceIn(-1.0f, 1.0f)
                else (delta / 128f).coerceIn(-1.0f, 1.0f)
            }
            StickRangeMode.SIGNED_16BIT -> {
                (raw.toFloat() / 32768f).coerceIn(-1.0f, 1.0f)
            }
            StickRangeMode.UNSIGNED_16BIT -> {
                if (raw < 0L) {
                    (raw.toFloat() / 32768f).coerceIn(-1.0f, 1.0f)
                } else {
                    val delta = (raw - 32768L).toFloat()
                    if (delta > 0f) (delta / 32767f).coerceIn(-1.0f, 1.0f)
                    else (delta / 32768f).coerceIn(-1.0f, 1.0f)
                }
            }
            StickRangeMode.AUTO -> {
                if (raw < 0L || (raw in 1L..255L && raw != 128L)) {
                    (raw.toFloat() / 32768f).coerceIn(-1.0f, 1.0f)
                } else {
                    val delta = (raw - 32768L).toFloat()
                    if (delta > 0f) (delta / 32767f).coerceIn(-1.0f, 1.0f)
                    else (delta / 32768f).coerceIn(-1.0f, 1.0f)
                }
            }
        }
    }

    fun evKeyToButtonName(code: Int, layoutType: ControllerLayoutType = ControllerLayoutType.XBOX_BLUETOOTH): String? {
        when (layoutType) {
            ControllerLayoutType.PLAYSTATION -> {
                when (code) {
                    0x0130 -> return "BUTTON_A"
                    0x0131 -> return "BUTTON_B"
                    0x0132 -> return "BUTTON_X"
                    0x0133 -> return "BUTTON_Y"
                    0x0134 -> return "BUTTON_L1"
                    0x0135 -> return "BUTTON_R1"
                    0x0136 -> return "BUTTON_L2"
                    0x0137 -> return "BUTTON_R2"
                    0x0138 -> return "BUTTON_SELECT"
                    0x0139 -> return "BUTTON_START"
                    0x013a -> return "BUTTON_MODE"
                    0x013b -> return "BUTTON_THUMBL"
                    0x013c -> return "BUTTON_THUMBR"
                }
            }
            ControllerLayoutType.PLAYSTATION_HID_DRIVER -> {
                when (code) {
                    0x0130 -> return "BUTTON_A"
                    0x0131 -> return "BUTTON_B"
                    0x0133 -> return "BUTTON_Y"
                    0x0134 -> return "BUTTON_X"
                    0x0136 -> return "BUTTON_L1"
                    0x0137 -> return "BUTTON_R1"
                    0x0138 -> return "BUTTON_L2"
                    0x0139 -> return "BUTTON_R2"
                    0x013a -> return "BUTTON_SELECT"
                    0x013b -> return "BUTTON_START"
                    0x013c -> return "BUTTON_MODE"
                    0x013d -> return "BUTTON_THUMBL"
                    0x013e -> return "BUTTON_THUMBR"
                }
            }
            ControllerLayoutType.NINTENDO_SWITCH -> {
                when (code) {
                    0x0130 -> return "BUTTON_B"
                    0x0131 -> return "BUTTON_A"
                    0x0132 -> return "BUTTON_Y"
                    0x0133 -> return "BUTTON_X"
                    0x0134 -> return "BUTTON_L1"
                    0x0135 -> return "BUTTON_R1"
                    0x0136 -> return "BUTTON_L2"
                    0x0137 -> return "BUTTON_R2"
                    0x0138 -> return "BUTTON_SELECT"
                    0x0139 -> return "BUTTON_START"
                    0x013a -> return "BUTTON_MODE"
                    0x013b, 0x013d -> return "BUTTON_THUMBL"
                    0x013c, 0x013e -> return "BUTTON_THUMBR"
                }
            }
            else -> {
                when (code) {
                    0x0130 -> return "BUTTON_A"
                    0x0131 -> return "BUTTON_B"
                    0x0132 -> return "BUTTON_X"
                    0x0133 -> return "BUTTON_X"
                    0x0134 -> return "BUTTON_Y"
                    0x0135 -> return "BUTTON_R1"
                    0x0136 -> return "BUTTON_L1"
                    0x0137 -> return "BUTTON_R1"
                    0x0138 -> return "BUTTON_L2"
                    0x0139 -> return "BUTTON_R2"
                    0x013a -> return "BUTTON_SELECT"
                    0x013b -> return "BUTTON_START"
                    0x013c -> return "BUTTON_MODE"
                    0x013d -> return "BUTTON_THUMBL"
                    0x013e -> return "BUTTON_THUMBR"
                }
            }
        }

        return when (code) {
            0x0220, 0x0103 -> "DPAD_UP"
            0x0221, 0x0104 -> "DPAD_DOWN"
            0x0222, 0x0105 -> "DPAD_LEFT"
            0x0223, 0x0106 -> "DPAD_RIGHT"
            0x013f, 0x02c0 -> "BUTTON_PADDLE1"
            0x0140, 0x02c1 -> "BUTTON_PADDLE2"
            0x02c2 -> "BUTTON_PADDLE3"
            0x02c3 -> "BUTTON_PADDLE4"
            0x02c4 -> "BUTTON_PADDLE1"
            0x02c5 -> "BUTTON_PADDLE2"
            0x0100 -> "BUTTON_A"
            0x0101 -> "BUTTON_B"
            0x0102 -> "BUTTON_X"
            else -> null
        }
    }
}

enum class ControllerLayoutType {
    XBOX_WIRED_USB,
    XBOX_BLUETOOTH,
    PLAYSTATION,
    PLAYSTATION_HID_DRIVER,
    NINTENDO_SWITCH,
    GENERIC_BLUETOOTH,
    GENERIC_USB
}

enum class StickRangeMode {
    UNSIGNED_16BIT,
    UNSIGNED_8BIT,
    SIGNED_16BIT,
    AUTO
}
