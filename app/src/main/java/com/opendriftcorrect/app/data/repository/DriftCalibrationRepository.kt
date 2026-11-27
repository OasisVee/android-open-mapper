package com.opendriftcorrect.app.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.opendriftcorrect.app.data.model.DeadzoneShape
import com.opendriftcorrect.app.data.model.DriftCorrectionSettings
import com.opendriftcorrect.app.data.model.StickCalibration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DriftCalibrationRepository private constructor(context: Context) {

    companion object {
        private const val PREFS_NAME = "opendriftcorrect_prefs"
        private const val KEY_SETTINGS_JSON = "drift_settings_json"

        @Volatile
        private var instance: DriftCalibrationRepository? = null

        fun getInstance(context: Context): DriftCalibrationRepository {
            return instance ?: synchronized(this) {
                instance ?: DriftCalibrationRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val _settingsFlow = MutableStateFlow(loadSettings())
    val settingsFlow: StateFlow<DriftCorrectionSettings> = _settingsFlow.asStateFlow()

    val currentSettings: DriftCorrectionSettings
        get() = _settingsFlow.value

    private fun loadSettings(): DriftCorrectionSettings {
        val raw = prefs.getString(KEY_SETTINGS_JSON, null) ?: return DriftCorrectionSettings()
        return try {
            sanitize(json.decodeFromString<DriftCorrectionSettings>(raw))
        } catch (_: Exception) {
            DriftCorrectionSettings()
        }
    }

    fun saveSettings(settings: DriftCorrectionSettings) {
        val clean = sanitize(settings)
        _settingsFlow.value = clean
        prefs.edit().putString(KEY_SETTINGS_JSON, json.encodeToString(clean)).apply()
    }

    fun applyDriftTestResult(
        offsetLx: Float,
        offsetLy: Float,
        deadzoneLs: Float,
        peakDriftLs: Float,
        offsetRx: Float,
        offsetRy: Float,
        deadzoneRs: Float,
        peakDriftRs: Float,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val current = _settingsFlow.value
        val updated = current.copy(
            leftStick = current.leftStick.copy(
                centerOffsetX = offsetLx.coerceIn(-0.40f, 0.40f),
                centerOffsetY = offsetLy.coerceIn(-0.40f, 0.40f),
                innerDeadzone = deadzoneLs.coerceIn(0.0f, 0.45f),
                measuredPeakDrift = peakDriftLs.coerceIn(0.0f, 1.0f),
                lastCalibratedAt = timestampMs
            ),
            rightStick = current.rightStick.copy(
                centerOffsetX = offsetRx.coerceIn(-0.40f, 0.40f),
                centerOffsetY = offsetRy.coerceIn(-0.40f, 0.40f),
                innerDeadzone = deadzoneRs.coerceIn(0.0f, 0.45f),
                measuredPeakDrift = peakDriftRs.coerceIn(0.0f, 1.0f),
                lastCalibratedAt = timestampMs
            )
        )
        saveSettings(updated)
    }

    fun applyOuterDeadzones(outerLs: Float, outerRs: Float) {
        val current = _settingsFlow.value
        saveSettings(
            current.copy(
                leftStick = current.leftStick.copy(outerDeadzone = outerLs.coerceIn(0.70f, 1.0f)),
                rightStick = current.rightStick.copy(outerDeadzone = outerRs.coerceIn(0.70f, 1.0f))
            )
        )
    }

    fun resetCalibration() {
        saveSettings(DriftCorrectionSettings())
    }

    fun exportToJson(settings: DriftCorrectionSettings = _settingsFlow.value): String {
        return json.encodeToString(settings)
    }

    private fun sanitize(settings: DriftCorrectionSettings): DriftCorrectionSettings {
        fun cleanStick(s: StickCalibration): StickCalibration {
            val inner = s.innerDeadzone.coerceIn(0.0f, 0.45f)
            val outer = s.outerDeadzone.coerceIn(maxOf(0.70f, inner + 0.15f), 1.0f)
            return s.copy(
                centerOffsetX = s.centerOffsetX.coerceIn(-0.40f, 0.40f),
                centerOffsetY = s.centerOffsetY.coerceIn(-0.40f, 0.40f),
                innerDeadzone = inner,
                outerDeadzone = outer,
                smoothing = s.smoothing.coerceIn(0.0f, 0.85f),
                responseLinearity = s.responseLinearity.coerceIn(1.0f, 2.5f),
                measuredPeakDrift = s.measuredPeakDrift.coerceIn(0.0f, 1.0f)
            )
        }
        return settings.copy(
            leftStick = cleanStick(settings.leftStick),
            rightStick = cleanStick(settings.rightStick),
            pollingRateHz = if (settings.pollingRateHz <= 120) 120 else 240
        )
    }
}
