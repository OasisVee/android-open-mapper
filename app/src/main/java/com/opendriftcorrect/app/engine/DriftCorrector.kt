package com.opendriftcorrect.app.engine

import com.opendriftcorrect.app.data.model.DeadzoneShape
import com.opendriftcorrect.app.data.model.StickCalibration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign

data class DriftAnalysisResult(
    val meanOffsetX: Float,
    val meanOffsetY: Float,
    val peakRawDrift: Float,
    val residualJitter: Float,
    val recommendedDeadzone: Float
)

/**
 * Pure, zero-allocation analog stick drift correction and resting-drift analyzer.
 */
object DriftCorrector {

    /**
     * Applies saved center recentering, inner/outer deadzone scaling, response linearity, and
     * anti-jitter EMA smoothing to a single stick coordinate pair.
     *
     * Writes `[outX, outY]` into [outXY] (length >= 2) with no heap allocations.
     */
    fun correctStick(
        rawX: Float,
        rawY: Float,
        calibration: StickCalibration,
        applyCenterRecentering: Boolean,
        deadzoneShape: DeadzoneShape,
        prevOutX: Float,
        prevOutY: Float,
        outXY: FloatArray
    ) {
        var cx = rawX.coerceIn(-1.0f, 1.0f)
        var cy = rawY.coerceIn(-1.0f, 1.0f)

        // 1. Center Recentering: subtract resting drift bias and rescale remaining travel to [-1..1]
        if (applyCenterRecentering) {
            cx = recenterAxis(cx, calibration.centerOffsetX)
            cy = recenterAxis(cy, calibration.centerOffsetY)
        }

        val inner = calibration.innerDeadzone.coerceIn(0.0f, 0.45f)
        val outer = calibration.outerDeadzone.coerceIn(max(0.70f, inner + 0.15f), 1.0f)
        val span = (outer - inner).coerceAtLeast(0.05f)
        val linearity = calibration.responseLinearity.coerceIn(1.0f, 2.5f)

        var targetX = 0.0f
        var targetY = 0.0f

        when (deadzoneShape) {
            DeadzoneShape.RADIAL -> {
                val mag = hypot(cx.toDouble(), cy.toDouble()).toFloat()
                if (mag > inner && mag > 1e-6f) {
                    val normalizedMag = ((mag - inner) / span).coerceIn(0.0f, 1.0f)
                    val curvedMag = if (linearity > 1.001f) {
                        normalizedMag.toDouble().pow(linearity.toDouble()).toFloat()
                    } else {
                        normalizedMag
                    }
                    val scale = curvedMag / mag
                    targetX = (cx * scale).coerceIn(-1.0f, 1.0f)
                    targetY = (cy * scale).coerceIn(-1.0f, 1.0f)
                }
            }

            DeadzoneShape.AXIAL -> {
                targetX = applyAxialDeadzone(cx, inner, span, linearity)
                targetY = applyAxialDeadzone(cy, inner, span, linearity)
            }
        }

        // 2. Anti-jitter EMA smoothing (snap cleanly to 0 when inside deadzone)
        val smooth = calibration.smoothing.coerceIn(0.0f, 0.85f)
        if (targetX == 0.0f && targetY == 0.0f) {
            outXY[0] = 0.0f
            outXY[1] = 0.0f
        } else if (smooth > 0.001f) {
            val alpha = 1.0f - smooth
            outXY[0] = (prevOutX + alpha * (targetX - prevOutX)).coerceIn(-1.0f, 1.0f)
            outXY[1] = (prevOutY + alpha * (targetY - prevOutY)).coerceIn(-1.0f, 1.0f)
        } else {
            outXY[0] = targetX
            outXY[1] = targetY
        }
    }

    internal fun recenterAxis(value: Float, offset: Float): Float {
        val clampedOffset = offset.coerceIn(-0.40f, 0.40f)
        if (abs(clampedOffset) < 1e-5f) return value.coerceIn(-1.0f, 1.0f)
        val shifted = value - clampedOffset
        val availableRange = if (shifted >= 0f) (1.0f - clampedOffset) else (1.0f + clampedOffset)
        return if (availableRange > 0.05f) {
            (shifted / availableRange).coerceIn(-1.0f, 1.0f)
        } else {
            shifted.coerceIn(-1.0f, 1.0f)
        }
    }

    private fun applyAxialDeadzone(value: Float, inner: Float, span: Float, linearity: Float): Float {
        val absVal = abs(value)
        if (absVal <= inner) return 0.0f
        val norm = ((absVal - inner) / span).coerceIn(0.0f, 1.0f)
        val curved = if (linearity > 1.001f) {
            norm.toDouble().pow(linearity.toDouble()).toFloat()
        } else {
            norm
        }
        return (sign(value) * curved).coerceIn(-1.0f, 1.0f)
    }

    /**
     * Analyzes resting stick samples collected during the 3-second Drift Test.
     * Computes mean resting bias `(meanOffsetX, meanOffsetY)`, raw peak drift,
     * residual jitter around the recentered mean, and recommended inner deadzone.
     */
    fun analyzeDriftSamples(samplesX: List<Float>, samplesY: List<Float>): DriftAnalysisResult {
        val count = minOf(samplesX.size, samplesY.size)
        if (count == 0) {
            return DriftAnalysisResult(0f, 0f, 0f, 0f, 0.04f)
        }

        var sumX = 0.0
        var sumY = 0.0
        var peakRaw = 0f

        for (i in 0 until count) {
            val x = samplesX[i]
            val y = samplesY[i]
            sumX += x
            sumY += y
            val mag = hypot(x.toDouble(), y.toDouble()).toFloat()
            if (mag > peakRaw) peakRaw = mag
        }

        val meanX = (sumX / count).toFloat().coerceIn(-0.40f, 0.40f)
        val meanY = (sumY / count).toFloat().coerceIn(-0.40f, 0.40f)

        var maxResidualJitter = 0f
        for (i in 0 until count) {
            val rx = recenterAxis(samplesX[i], meanX)
            val ry = recenterAxis(samplesY[i], meanY)
            val jitter = hypot(rx.toDouble(), ry.toDouble()).toFloat()
            if (jitter > maxResidualJitter) maxResidualJitter = jitter
        }

        // With center recentering active, deadzone only needs to cover residual jitter + small 2% margin
        val recommendedDz = (maxResidualJitter + 0.02f).coerceIn(0.03f, 0.35f)
        return DriftAnalysisResult(
            meanOffsetX = meanX,
            meanOffsetY = meanY,
            peakRawDrift = peakRaw,
            residualJitter = maxResidualJitter,
            recommendedDeadzone = recommendedDz
        )
    }
}
