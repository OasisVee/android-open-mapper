package com.opendriftcorrect.app.data.model

import android.view.KeyEvent
import com.opendriftcorrect.app.data.diagnostics.DiagnosticsReport
import com.opendriftcorrect.app.data.language.LanguageManager
import com.opendriftcorrect.app.injector.ShizukuGamepadInjector
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftSettingsTest {

    @Test
    fun settingsJsonRoundTripPreservesCalibration() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val original = DriftCorrectionSettings(
            leftStick = StickCalibration(
                centerOffsetX = -0.11f,
                centerOffsetY = 0.07f,
                innerDeadzone = 0.06f,
                outerDeadzone = 0.94f,
                smoothing = 0.15f,
                responseLinearity = 1.25f,
                measuredPeakDrift = 0.14f,
                lastCalibratedAt = 123456789L
            ),
            rightStick = StickCalibration(
                centerOffsetX = 0.08f,
                centerOffsetY = -0.04f,
                innerDeadzone = 0.05f,
                outerDeadzone = 0.97f
            ),
            applyCenterRecentering = true,
            deadzoneShape = DeadzoneShape.AXIAL,
            exclusiveGrab = true,
            pollingRateHz = 240
        )

        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<DriftCorrectionSettings>(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun buttonNameToKeyCodeMapsStandardGamepadButtons() {
        assertEquals(KeyEvent.KEYCODE_BUTTON_A, ShizukuGamepadInjector.buttonNameToKeyCode("BUTTON_A"))
        assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBL, ShizukuGamepadInjector.buttonNameToKeyCode("BUTTON_THUMBL"))
        assertEquals(KeyEvent.KEYCODE_DPAD_UP, ShizukuGamepadInjector.buttonNameToKeyCode("DPAD_UP"))
    }

    @Test
    fun languageStartupResolutionRespectsSupportedLocales() {
        assertEquals(LanguageManager.LANG_FR, LanguageManager.resolveStartupLanguage("en", "fr"))
        assertEquals(LanguageManager.LANG_HE, LanguageManager.resolveStartupLanguage("en", "iw"))
        assertEquals(LanguageManager.LANG_ES, LanguageManager.resolveStartupLanguage("es", "de"))
    }

    @Test
    fun diagnosticsReportFormatsCleanlyWithOpenDriftCorrectHeader() {
        val report = DiagnosticsReport(
            generatedAt = "2026-11-26 23:00:00",
            userNote = "Right stick drifts left",
            appVersion = "1.0.0",
            appVersionCode = 1,
            androidRelease = "15",
            sdkInt = 35,
            manufacturer = "Google",
            model = "Pixel",
            device = "husky",
            abis = listOf("arm64-v8a"),
            display = "test",
            shizukuStatus = "RUNNING_AUTHORIZED",
            shizukuAuthorized = true,
            gamepads = emptyList(),
            driftCalibrationSummary = "{}",
            logLines = listOf("ok"),
            logWindow = "1 line"
        )
        val formatted = report.format()
        assertTrue(formatted.contains("# OpenDriftCorrect bug report"))
        assertTrue(formatted.contains("Right stick drifts left"))
    }
}
