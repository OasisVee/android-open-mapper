package com.opendriftcorrect.app.engine

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LinuxInputReaderTest {

    @Test
    fun testParseAbsCodes_HidGamepadWithRightStickOnZRz() {
        val block = """
            add device 1: /dev/input/event17
              name:     "D3"
              events:
                KEY (0001): 0130  0131  0132  0133  0134  0135  0136  0137
                            0138  0139  013a  013b  013c  013d  013e  013f
                ABS (0003): 0000  : value 128, min 0, max 255, fuzz 0, flat 15, resolution 0
                            0001  : value 128, min 0, max 255, fuzz 0, flat 15, resolution 0
                            0002  : value 128, min 0, max 255, fuzz 0, flat 15, resolution 0
                            0005  : value 128, min 0, max 255, fuzz 0, flat 15, resolution 0
                            0009  : value 0, min 0, max 255, fuzz 0, flat 15, resolution 0
                            000a  : value 0, min 0, max 255, fuzz 0, flat 15, resolution 0
                            0010  : value 0, min -1, max 1, fuzz 0, flat 0, resolution 0
                            0011  : value 0, min -1, max 1, fuzz 0, flat 0, resolution 0
                MSC (0004): 0004
              input props:
                <none>
        """.trimIndent()

        assertEquals(setOf(0x00, 0x01, 0x02, 0x05, 0x09, 0x0a, 0x10, 0x11), LinuxInputReader.parseAbsCodes(block))
    }

    @Test
    fun testParseGamepadNodeInfo_DualShock4OnHidSonyDriver() {
        val block = """
            add device 3: /dev/input/event16
              name:     "Wireless Controller"
              events:
                KEY (0001): 0130  0131  0133  0134  0136  0137  0138  0139
                            013a  013b  013c  013d  013e
                ABS (0003): 0000  : value 128, min 0, max 255, fuzz 0, flat 0, resolution 0
                            0001  : value 128, min 0, max 255, fuzz 0, flat 0, resolution 0
                            0002  : value 0, min 0, max 255, fuzz 0, flat 0, resolution 0
                            0003  : value 128, min 0, max 255, fuzz 0, flat 0, resolution 0
                            0004  : value 128, min 0, max 255, fuzz 0, flat 0, resolution 0
                            0005  : value 0, min 0, max 255, fuzz 0, flat 0, resolution 0
                            0010  : value 0, min -1, max 1, fuzz 0, flat 0, resolution 0
                            0011  : value 0, min -1, max 1, fuzz 0, flat 0, resolution 0
        """.trimIndent()

        val info = LinuxInputReader.parseGamepadNodeInfo(block)
        assertNotNull(info)
        assertEquals("/dev/input/event16", info!!.nodePath)
        assertEquals(ControllerLayoutType.PLAYSTATION_HID_DRIVER, info.layoutType)
        assertEquals(StickRangeMode.UNSIGNED_8BIT, info.stickRange)
    }

    @Test
    fun testParseGamepadNodeInfo_IgnoresTouchpadAndMotionSensors() {
        val touchpad = """
            add device 1: /dev/input/event18
              name:     "Wireless Controller Touchpad"
              events:
                ABS (0003): 0000  : value 0, min 0, max 1919
              input props:
                INPUT_PROP_BUTTONPAD
        """.trimIndent()
        val motionSensors = """
            add device 2: /dev/input/event17
              name:     "Wireless Controller Motion Sensors"
              events:
                ABS (0003): 0000  : value 0, min -32768, max 32768
        """.trimIndent()

        assertNull(LinuxInputReader.parseGamepadNodeInfo(touchpad))
        assertNull(LinuxInputReader.parseGamepadNodeInfo(motionSensors))
    }

    @Test
    fun testParseBinaryEvent64And32() {
        val buf64 = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putLong(1000L).putLong(500L)
            .putShort(0x0003.toShort()).putShort(0x0000.toShort()).putInt(32768)
        val outEvent = BinaryInputParser.RawInputEvent()
        assertTrue(BinaryInputParser.parseBinaryEvent64(buf64.array(), 0, outEvent))
        assertEquals(BinaryInputParser.EV_ABS, outEvent.type)
        assertEquals(32768L, outEvent.value)

        val buf32 = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(100).putInt(200)
            .putShort(0x0001.toShort()).putShort(0x0130.toShort()).putInt(1)
        assertTrue(BinaryInputParser.parseBinaryEvent32(buf32.array(), 0, outEvent))
        assertEquals(BinaryInputParser.EV_KEY, outEvent.type)
        assertEquals("BUTTON_A", BinaryInputParser.evKeyToButtonName(outEvent.code))
    }

    @Test
    fun testParseAsciiHexLineAndNormalizeStick() {
        val line = "/dev/input/event10: 0003 0000 00008000\n".toByteArray(Charsets.US_ASCII)
        val outEvent = BinaryInputParser.RawInputEvent()
        assertTrue(BinaryInputParser.parseAsciiHexLine(line, 0, line.size, outEvent))
        assertEquals(0.0f, BinaryInputParser.normalizeStick(outEvent.value, StickRangeMode.UNSIGNED_16BIT), 0.0001f)
        assertEquals(1.0f, BinaryInputParser.normalizeStick(65535L, StickRangeMode.UNSIGNED_16BIT), 0.0001f)
        assertEquals(-1.0f, BinaryInputParser.normalizeStick(0L, StickRangeMode.UNSIGNED_16BIT), 0.0001f)
    }

    @Test
    fun testNodeReadCommandUsesNewExclusiveReaderClass() {
        val cmd = LinuxInputReader.nodeReadCommand("/dev/input/event4", "/data/app/base.apk")
        assertEquals("sh", cmd[0])
        assertTrue(cmd[2].contains("com.opendriftcorrect.app.engine.ExclusiveInputReader"))
        assertArrayEquals(arrayOf("cat", "/dev/input/event4"), LinuxInputReader.nodeReadCommand("/dev/input/event4", null))
        assertTrue(LinuxInputReader.shouldFallBackToCat(exclusive = true, stillCurrent = true))
        assertFalse(LinuxInputReader.shouldFallBackToCat(exclusive = true, stillCurrent = false))
    }
}
