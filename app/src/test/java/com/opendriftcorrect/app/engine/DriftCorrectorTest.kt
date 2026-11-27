package com.opendriftcorrect.app.engine

import com.opendriftcorrect.app.data.model.DeadzoneShape
import com.opendriftcorrect.app.data.model.StickCalibration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftCorrectorTest {

    @Test
    fun recenteringRemovesRestingOffsetAndSnapsInsideDeadzone() {
        val calibration = StickCalibration(
            centerOffsetX = 0.14f,
            centerOffsetY = -0.09f,
            innerDeadzone = 0.05f,
            outerDeadzone = 0.96f,
            smoothing = 0.0f,
            responseLinearity = 1.0f
        )
        val out = FloatArray(2)

        DriftCorrector.correctStick(
            rawX = 0.14f,
            rawY = -0.09f,
            calibration = calibration,
            applyCenterRecentering = true,
            deadzoneShape = DeadzoneShape.RADIAL,
            prevOutX = 0.3f,
            prevOutY = -0.2f,
            outXY = out
        )

        assertEquals(0.0f, out[0], 0.0001f)
        assertEquals(0.0f, out[1], 0.0001f)
    }

    @Test
    fun withoutRecenteringLargeDriftEscapesSmallDeadzone() {
        val calibration = StickCalibration(
            centerOffsetX = 0.14f,
            centerOffsetY = 0.0f,
            innerDeadzone = 0.05f,
            outerDeadzone = 0.96f,
            smoothing = 0.0f,
            responseLinearity = 1.0f
        )
        val out = FloatArray(2)

        DriftCorrector.correctStick(
            rawX = 0.14f,
            rawY = 0.0f,
            calibration = calibration,
            applyCenterRecentering = false,
            deadzoneShape = DeadzoneShape.RADIAL,
            prevOutX = 0f,
            prevOutY = 0f,
            outXY = out
        )

        assertTrue(out[0] > 0.08f)
    }

    @Test
    fun outerDeadzoneReachesFullDeflection() {
        val calibration = StickCalibration(
            centerOffsetX = 0.10f,
            centerOffsetY = 0.0f,
            innerDeadzone = 0.06f,
            outerDeadzone = 0.90f,
            smoothing = 0.0f,
            responseLinearity = 1.0f
        )
        val out = FloatArray(2)

        DriftCorrector.correctStick(
            rawX = 0.96f,
            rawY = 0.0f,
            calibration = calibration,
            applyCenterRecentering = true,
            deadzoneShape = DeadzoneShape.RADIAL,
            prevOutX = 0f,
            prevOutY = 0f,
            outXY = out
        )

        assertEquals(1.0f, out[0], 0.001f)
        assertEquals(0.0f, out[1], 0.001f)
    }

    @Test
    fun axialDeadzoneSuppressesDriftingAxisIndependently() {
        val calibration = StickCalibration(
            centerOffsetX = 0.0f,
            centerOffsetY = 0.0f,
            innerDeadzone = 0.10f,
            outerDeadzone = 0.95f,
            smoothing = 0.0f,
            responseLinearity = 1.0f
        )
        val out = FloatArray(2)

        DriftCorrector.correctStick(
            rawX = 0.08f,
            rawY = 0.50f,
            calibration = calibration,
            applyCenterRecentering = true,
            deadzoneShape = DeadzoneShape.AXIAL,
            prevOutX = 0f,
            prevOutY = 0f,
            outXY = out
        )

        assertEquals(0.0f, out[0], 0.0001f)
        assertTrue(out[1] > 0.45f)
    }

    @Test
    fun smoothingInterpolatesWhenOutsideDeadzone() {
        val calibration = StickCalibration(
            innerDeadzone = 0.05f,
            outerDeadzone = 0.95f,
            smoothing = 0.50f,
            responseLinearity = 1.0f
        )
        val out = FloatArray(2)

        DriftCorrector.correctStick(
            rawX = 0.95f,
            rawY = 0.0f,
            calibration = calibration,
            applyCenterRecentering = false,
            deadzoneShape = DeadzoneShape.RADIAL,
            prevOutX = 0.0f,
            prevOutY = 0.0f,
            outXY = out
        )

        assertEquals(0.50f, out[0], 0.001f)
    }

    @Test
    fun analyzeDriftSamplesComputesOffsetJitterAndRecommendedDeadzone() {
        val samplesX = listOf(0.11f, 0.12f, 0.13f, 0.12f)
        val samplesY = listOf(-0.05f, -0.04f, -0.06f, -0.05f)

        val result = DriftCorrector.analyzeDriftSamples(samplesX, samplesY)

        assertEquals(0.12f, result.meanOffsetX, 0.001f)
        assertEquals(-0.05f, result.meanOffsetY, 0.001f)
        assertTrue(result.peakRawDrift > 0.13f)
        assertTrue(result.residualJitter < 0.02f)
        assertTrue(result.recommendedDeadzone in 0.03f..0.06f)
    }
}
