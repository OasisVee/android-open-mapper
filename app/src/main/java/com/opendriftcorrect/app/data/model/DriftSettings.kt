package com.opendriftcorrect.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class DeadzoneShape {
    RADIAL,
    AXIAL
}

@Serializable
data class StickCalibration(
    val centerOffsetX: Float = 0.0f,
    val centerOffsetY: Float = 0.0f,
    val innerDeadzone: Float = 0.08f,
    val outerDeadzone: Float = 0.96f,
    val smoothing: Float = 0.12f,
    val responseLinearity: Float = 1.0f,
    val measuredPeakDrift: Float = 0.0f,
    val lastCalibratedAt: Long = 0L
)

@Serializable
data class DriftCorrectionSettings(
    val leftStick: StickCalibration = StickCalibration(),
    val rightStick: StickCalibration = StickCalibration(),
    val applyCenterRecentering: Boolean = true,
    val deadzoneShape: DeadzoneShape = DeadzoneShape.RADIAL,
    val exclusiveGrab: Boolean = true,
    val pollingRateHz: Int = 240
)
