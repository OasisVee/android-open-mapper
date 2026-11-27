package com.opendriftcorrect.app.ui.screens

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendriftcorrect.app.R
import com.opendriftcorrect.app.data.model.DeadzoneShape
import com.opendriftcorrect.app.data.model.DriftCorrectionSettings
import com.opendriftcorrect.app.data.model.StickCalibration
import com.opendriftcorrect.app.engine.DriftAnalysisResult
import com.opendriftcorrect.app.engine.DriftCorrector
import com.opendriftcorrect.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

enum class DriftTestTab {
    LIVE,
    DRIFT_CALIBRATION,
    CIRCULARITY,
    POLLING_RATE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriftTestScreen(
    initialTab: DriftTestTab = DriftTestTab.LIVE,
    rawLx: Float,
    rawLy: Float,
    rawRx: Float,
    rawRy: Float,
    corrLx: Float,
    corrLy: Float,
    corrRx: Float,
    corrRy: Float,
    pressedButtons: Set<String>,
    pollingHz: Float = 0f,
    peakHz: Float = 0f,
    latencyMs: Float = 0f,
    jitterMs: Float = 0f,
    sampleCount: Int = 0,
    settings: DriftCorrectionSettings,
    onSaveDriftCalibration: (lsResult: DriftAnalysisResult, rsResult: DriftAnalysisResult) -> Unit,
    onSaveOuterDeadzones: (outerLs: Float, outerRs: Float) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    var lastPressedButton by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pressedButtons) {
        if (pressedButtons.isNotEmpty()) {
            lastPressedButton = pressedButtons.first()
        }
    }

    // Latest raw stick coordinates preserved in State for sampling coroutine
    val latestRawLx by rememberUpdatedState(rawLx)
    val latestRawLy by rememberUpdatedState(rawLy)
    val latestRawRx by rememberUpdatedState(rawRx)
    val latestRawRy by rememberUpdatedState(rawRy)

    // 3-Second Drift Test State
    var isDriftTesting by remember { mutableStateOf(false) }
    var driftTestProgress by remember { mutableFloatStateOf(0f) }
    var lsAnalysis by remember { mutableStateOf<DriftAnalysisResult?>(null) }
    var rsAnalysis by remember { mutableStateOf<DriftAnalysisResult?>(null) }

    // 360° Reach State
    var isCircularityTesting by remember { mutableStateOf(false) }
    val pointsLS = remember { mutableStateListOf<Offset>() }
    val pointsRS = remember { mutableStateListOf<Offset>() }
    var circularityErrorLS by remember { mutableFloatStateOf(0f) }
    var circularityErrorRS by remember { mutableFloatStateOf(0f) }
    var maxReachLS by remember { mutableFloatStateOf(0f) }
    var maxReachRS by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isDriftTesting) {
        if (isDriftTesting) {
            driftTestProgress = 0f
            lsAnalysis = null
            rsAnalysis = null

            val samplesLx = ArrayList<Float>(64)
            val samplesLy = ArrayList<Float>(64)
            val samplesRx = ArrayList<Float>(64)
            val samplesRy = ArrayList<Float>(64)

            val totalSteps = 60
            for (i in 1..totalSteps) {
                delay(50)
                driftTestProgress = i / totalSteps.toFloat()
                samplesLx.add(latestRawLx)
                samplesLy.add(latestRawLy)
                samplesRx.add(latestRawRx)
                samplesRy.add(latestRawRy)
            }

            lsAnalysis = DriftCorrector.analyzeDriftSamples(samplesLx, samplesLy)
            rsAnalysis = DriftCorrector.analyzeDriftSamples(samplesRx, samplesRy)
            isDriftTesting = false
        }
    }

    LaunchedEffect(isCircularityTesting, rawLx, rawLy, rawRx, rawRy) {
        if (isCircularityTesting) {
            val magLS = hypot(rawLx.toDouble(), rawLy.toDouble()).toFloat()
            val magRS = hypot(rawRx.toDouble(), rawRy.toDouble()).toFloat()

            maxReachLS = max(maxReachLS, magLS)
            maxReachRS = max(maxReachRS, magRS)

            if (magLS > 0.05f && pointsLS.size < 300) {
                pointsLS.add(Offset(rawLx, rawLy))
            }
            if (magRS > 0.05f && pointsRS.size < 300) {
                pointsRS.add(Offset(rawRx, rawRy))
            }

            if (pointsLS.size > 20) {
                val sumDiff = pointsLS.sumOf { abs(hypot(it.x.toDouble(), it.y.toDouble()) - 1.0) }
                circularityErrorLS = (sumDiff / pointsLS.size * 100).toFloat()
            }
            if (pointsRS.size > 20) {
                val sumDiff = pointsRS.sumOf { abs(hypot(it.x.toDouble(), it.y.toDouble()) - 1.0) }
                circularityErrorRS = (sumDiff / pointsRS.size * 100).toFloat()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = NeonCyan)
                        Text(
                            stringResource(R.string.diagnostic_title),
                            fontFamily = DisplayFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkBackground,
                    titleContentColor = TextPrimary
                )
            )
        },
        containerColor = DarkBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val tabs = listOf(
                DriftTestTab.LIVE to stringResource(R.string.tab_live_preview),
                DriftTestTab.DRIFT_CALIBRATION to stringResource(R.string.tab_drift),
                DriftTestTab.CIRCULARITY to stringResource(R.string.tab_circularity),
                DriftTestTab.POLLING_RATE to stringResource(R.string.tab_polling_rate)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEach { (tab, title) ->
                    val active = selectedTab == tab
                    Button(
                        onClick = { selectedTab = tab },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (active) NeonCyan else DarkCardBorder
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("drift_tab_${tab.name.lowercase()}"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = title,
                            color = if (active) DarkBackground else TextPrimary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            when (selectedTab) {
                DriftTestTab.LIVE -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DarkCard),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, DarkCardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                DualStickVisualizer(
                                    title = stringResource(R.string.stick_left),
                                    rawX = rawLx,
                                    rawY = rawLy,
                                    corrX = corrLx,
                                    corrY = corrLy,
                                    calibration = settings.leftStick,
                                    deadzoneShape = settings.deadzoneShape,
                                    color = NeonCyan
                                )
                                DualStickVisualizer(
                                    title = stringResource(R.string.stick_right),
                                    rawX = rawRx,
                                    rawY = rawRy,
                                    corrX = corrRx,
                                    corrY = corrRy,
                                    calibration = settings.rightStick,
                                    deadzoneShape = settings.deadzoneShape,
                                    color = NeonGreen
                                )
                            }
                            Text(
                                text = stringResource(R.string.stick_raw_dot_legend),
                                color = TextSecondary,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    RealisticGamepadVisualizer(
                        pressedButtons = pressedButtons,
                        lastPressedButton = lastPressedButton
                    )
                }

                DriftTestTab.DRIFT_CALIBRATION -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DarkCard),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, DarkCardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.drift_test_title),
                                fontWeight = FontWeight.Bold,
                                color = NeonCyan,
                                fontSize = 15.sp
                            )
                            Text(
                                text = stringResource(R.string.drift_test_desc),
                                color = TextSecondary,
                                fontSize = 13.sp
                            )

                            if (isDriftTesting) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        stringResource(R.string.drift_analyzing, (driftTestProgress * 100).toInt()),
                                        color = NeonCyan,
                                        fontWeight = FontWeight.Bold
                                    )
                                    LinearProgressIndicator(
                                        progress = { driftTestProgress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = NeonCyan,
                                        trackColor = DarkCardBorder
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { isDriftTesting = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("run_drift_test_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = DarkBackground)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.drift_start_btn),
                                        color = DarkBackground,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            val resLs = lsAnalysis
                            val resRs = rsAnalysis
                            if (resLs != null && resRs != null) {
                                HorizontalDivider(color = DarkCardBorder, thickness = 1.dp)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    DriftResultCard(
                                        title = stringResource(R.string.stick_left),
                                        result = resLs,
                                        modifier = Modifier.weight(1f)
                                    )
                                    DriftResultCard(
                                        title = stringResource(R.string.stick_right),
                                        result = resRs,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Button(
                                    onClick = {
                                        onSaveDriftCalibration(resLs, resRs)
                                        Toast.makeText(context, context.getString(R.string.drift_saved_toast), Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("save_drift_correction_button")
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = DarkBackground)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.drift_save_btn),
                                        color = DarkBackground,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                DriftTestTab.CIRCULARITY -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DarkCard),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, DarkCardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.circ_test_title),
                                fontWeight = FontWeight.Bold,
                                color = NeonGreen,
                                fontSize = 15.sp
                            )
                            Text(
                                text = stringResource(R.string.circ_test_desc),
                                color = TextSecondary,
                                fontSize = 13.sp
                            )

                            Button(
                                onClick = {
                                    if (!isCircularityTesting) {
                                        pointsLS.clear()
                                        pointsRS.clear()
                                        maxReachLS = 0f
                                        maxReachRS = 0f
                                        circularityErrorLS = 0f
                                        circularityErrorRS = 0f
                                    }
                                    isCircularityTesting = !isCircularityTesting
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isCircularityTesting) NeonPink else NeonGreen
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("circularity_toggle_button")
                            ) {
                                Text(
                                    if (isCircularityTesting) stringResource(R.string.circ_stop_btn) else stringResource(R.string.circ_start_btn),
                                    color = if (isCircularityTesting) Color.White else DarkBackground,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                CircularityRadar(
                                    title = stringResource(R.string.stick_left),
                                    points = pointsLS,
                                    currentPos = Offset(rawLx, rawLy),
                                    errorPct = circularityErrorLS,
                                    maxReachPct = maxReachLS * 100f,
                                    color = NeonCyan
                                )
                                CircularityRadar(
                                    title = stringResource(R.string.stick_right),
                                    points = pointsRS,
                                    currentPos = Offset(rawRx, rawRy),
                                    errorPct = circularityErrorRS,
                                    maxReachPct = maxReachRS * 100f,
                                    color = NeonGreen
                                )
                            }

                            if (pointsLS.size > 20 || pointsRS.size > 20 || maxReachRS > 0.6f || maxReachLS > 0.6f) {
                                HorizontalDivider(color = DarkCardBorder, thickness = 1.dp)

                                val recommendedOuterLS = (if (maxReachLS > 0.6f) maxReachLS * 0.98f else settings.leftStick.outerDeadzone).coerceIn(0.70f, 1.0f)
                                val recommendedOuterRS = (if (maxReachRS > 0.6f) maxReachRS * 0.98f else settings.rightStick.outerDeadzone).coerceIn(0.70f, 1.0f)

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(stringResource(R.string.circ_outer_title), fontWeight = FontWeight.Bold, color = NeonCyan, fontSize = 13.sp)
                                    Text(
                                        stringResource(R.string.circ_outer_desc),
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(stringResource(R.string.circ_outer_ls, recommendedOuterLS * 100f), color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(stringResource(R.string.circ_outer_rs, recommendedOuterRS * 100f), color = NeonGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }

                                Button(
                                    onClick = {
                                        onSaveOuterDeadzones(recommendedOuterLS, recommendedOuterRS)
                                        Toast.makeText(context, context.getString(R.string.circ_saved_toast), Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("save_outer_reach_button")
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = null, tint = DarkBackground)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.circ_save_btn), color = DarkBackground, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                DriftTestTab.POLLING_RATE -> {
                    PollingRateDiagnosticView(
                        pollingHz = pollingHz,
                        peakHz = peakHz,
                        latencyMs = latencyMs,
                        jitterMs = jitterMs,
                        sampleCount = sampleCount
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun DualStickVisualizer(
    title: String,
    rawX: Float,
    rawY: Float,
    corrX: Float,
    corrY: Float,
    calibration: StickCalibration,
    deadzoneShape: DeadzoneShape,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Box(
            modifier = Modifier
                .size(136.dp)
                .clip(CircleShape)
                .background(DarkSurface)
                .border(2.dp, DarkCardBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = size.width / 2f - 14.dp.toPx()

                // Crosshair
                drawLine(DarkCardBorder, Offset(center.x, 0f), Offset(center.x, size.height), 2f)
                drawLine(DarkCardBorder, Offset(0f, center.y), Offset(size.width, center.y), 2f)

                // Outer reach ring
                drawCircle(
                    color = Color(0x3300F0FF),
                    radius = maxRadius * calibration.outerDeadzone,
                    center = center,
                    style = Stroke(2f)
                )

                // Inner deadzone shape (Radial circle or Axial cross box)
                if (deadzoneShape == DeadzoneShape.RADIAL) {
                    val dzR = maxRadius * calibration.innerDeadzone
                    drawCircle(Color(0x44FF0055), radius = dzR, center = center)
                    drawCircle(NeonPink, radius = dzR, center = center, style = Stroke(2f))
                } else {
                    val dz = maxRadius * calibration.innerDeadzone
                    drawRect(
                        color = Color(0x33FF0055),
                        topLeft = Offset(center.x - dz, 0f),
                        size = Size(dz * 2f, size.height)
                    )
                    drawRect(
                        color = Color(0x33FF0055),
                        topLeft = Offset(0f, center.y - dz),
                        size = Size(size.width, dz * 2f)
                    )
                }

                // Calibrated center marker (offset)
                val calCenter = Offset(
                    center.x + calibration.centerOffsetX.coerceIn(-0.4f, 0.4f) * maxRadius,
                    center.y + calibration.centerOffsetY.coerceIn(-0.4f, 0.4f) * maxRadius
                )
                drawCircle(NeonYellow.copy(alpha = 0.7f), radius = 3.dp.toPx(), center = calCenter)

                // Raw hardware dot (muted gray)
                val rawDotX = center.x + (rawX.coerceIn(-1f, 1f) * maxRadius)
                val rawDotY = center.y + (rawY.coerceIn(-1f, 1f) * maxRadius)
                drawCircle(TextSecondary.copy(alpha = 0.8f), radius = 6.dp.toPx(), center = Offset(rawDotX, rawDotY))

                // Corrected output dot
                val corrDotX = center.x + (corrX.coerceIn(-1f, 1f) * maxRadius)
                val corrDotY = center.y + (corrY.coerceIn(-1f, 1f) * maxRadius)
                val corrMag = hypot(corrX.toDouble(), corrY.toDouble()).toFloat()
                val outColor = if (corrMag < 0.001f) color.copy(alpha = 0.65f) else color
                drawCircle(outColor, radius = 9.dp.toPx(), center = Offset(corrDotX, corrDotY))
            }
        }
        val corrMag = hypot(corrX.toDouble(), corrY.toDouble()).toFloat()
        Text(
            text = stringResource(R.string.stick_magnitude_label, (corrMag * 100).toInt(), "%.2f".format(corrX), "%.2f".format(corrY)),
            fontFamily = MonoFontFamily,
            color = color,
            fontSize = 11.sp
        )
        Text(
            text = stringResource(R.string.live_raw_label, rawX, rawY),
            fontFamily = MonoFontFamily,
            color = TextSecondary,
            fontSize = 10.sp
        )
    }
}

@Composable
fun DriftResultCard(
    title: String,
    result: DriftAnalysisResult,
    modifier: Modifier = Modifier
) {
    val driftPct = result.peakRawDrift * 100f
    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkCardBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)

            val statusColor = when {
                driftPct < 4f -> NeonGreen
                driftPct < 9f -> NeonCyan
                driftPct < 15f -> NeonOrange
                else -> NeonPink
            }
            val statusLabel = when {
                driftPct < 4f -> stringResource(R.string.drift_grade_new)
                driftPct < 9f -> stringResource(R.string.drift_grade_good)
                driftPct < 15f -> stringResource(R.string.drift_grade_medium)
                else -> stringResource(R.string.drift_grade_bad)
            }

            Text(stringResource(R.string.drift_measured, driftPct), color = statusColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(statusLabel, color = TextSecondary, fontSize = 11.sp)
            HorizontalDivider(color = DarkCardBorder, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 2.dp))
            Text(
                stringResource(R.string.drift_center_offset, result.meanOffsetX * 100f, result.meanOffsetY * 100f),
                fontFamily = MonoFontFamily,
                color = TextPrimary,
                fontSize = 10.5.sp
            )
            Text(
                stringResource(R.string.drift_residual_jitter, result.residualJitter * 100f),
                fontFamily = MonoFontFamily,
                color = TextSecondary,
                fontSize = 10.5.sp
            )
            Text(
                stringResource(R.string.deadzone_ideal, result.recommendedDeadzone * 100f),
                color = NeonCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun CircularityRadar(
    title: String,
    points: List<Offset>,
    currentPos: Offset,
    errorPct: Float,
    maxReachPct: Float,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Box(
            modifier = Modifier
                .size(130.dp)
                .clip(CircleShape)
                .background(DarkSurface)
                .border(2.dp, DarkCardBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2, size.height / 2)
                val maxRadius = size.width / 2 - 12.dp.toPx()

                drawCircle(Color(0x3300F0FF), radius = maxRadius, center = center, style = Stroke(2f))
                drawCircle(Color(0x33FF0055), radius = maxRadius * 0.10f, center = center, style = Stroke(2f))

                for (p in points) {
                    val px = center.x + (p.x * maxRadius)
                    val py = center.y + (p.y * maxRadius)
                    drawCircle(color, radius = 3f, center = Offset(px, py))
                }

                val liveX = center.x + (currentPos.x * maxRadius)
                val liveY = center.y + (currentPos.y * maxRadius)
                drawCircle(Color.White, radius = 8f, center = Offset(liveX, liveY))
            }
        }
        val errColor = if (errorPct < 8f) NeonGreen else if (errorPct < 14f) NeonOrange else NeonPink
        Text(
            text = if (points.isEmpty()) stringResource(R.string.waiting_status) else stringResource(R.string.error_and_reach, errorPct, maxReachPct),
            color = errColor,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}

@Composable
fun RealisticGamepadVisualizer(
    pressedButtons: Set<String>,
    lastPressedButton: String?,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkCard),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, DarkCardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.buttons_and_triggers),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    fontSize = 15.sp
                )

                Surface(
                    color = if (pressedButtons.isNotEmpty()) NeonCyan.copy(alpha = 0.15f) else DarkSurface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (pressedButtons.isNotEmpty()) NeonCyan else DarkCardBorder
                    )
                ) {
                    val statusText = if (pressedButtons.isNotEmpty()) {
                        pressedButtons.joinToString(" + ") { it.replace("BUTTON_", "").replace("TRIGGER_", "") }
                    } else if (lastPressedButton != null) {
                        stringResource(R.string.gamepad_last_input, lastPressedButton.replace("BUTTON_", "").replace("TRIGGER_", ""))
                    } else {
                        stringResource(R.string.gamepad_none_pressed)
                    }

                    Text(
                        text = statusText,
                        color = if (pressedButtons.isNotEmpty()) NeonCyan else TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (pressedButtons.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TriggerBar(label = "LT / L2", isPressed = pressedButtons.contains("BUTTON_L2"), isLeft = true)
                    BumperBar(label = "LB / L1", isPressed = pressedButtons.contains("BUTTON_L1"), isLeft = true)
                }

                Box(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(DarkSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.SportsEsports,
                        contentDescription = null,
                        tint = if (pressedButtons.isNotEmpty()) NeonCyan else DarkCardBorder,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TriggerBar(label = "RT / R2", isPressed = pressedButtons.contains("BUTTON_R2"), isLeft = false)
                    BumperBar(label = "RB / R1", isPressed = pressedButtons.contains("BUTTON_R1"), isLeft = false)
                }
            }

            HorizontalDivider(color = DarkCardBorder.copy(alpha = 0.5f), thickness = 1.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DpadCluster(pressedButtons = pressedButtons)
                    StickClickBadge(
                        label = "L3 (LS)",
                        isPressed = pressedButtons.contains("BUTTON_THUMBL"),
                        accentColor = NeonCyan
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CenterPillButton(label = "BACK", subLabel = "⧉", isPressed = pressedButtons.contains("BUTTON_SELECT"))
                        CenterPillButton(label = "START", subLabel = "☰", isPressed = pressedButtons.contains("BUTTON_START"))
                    }

                    Surface(
                        modifier = Modifier.size(24.dp),
                        shape = CircleShape,
                        color = if (pressedButtons.isNotEmpty()) NeonCyan.copy(alpha = 0.2f) else DarkSurface,
                        border = BorderStroke(1.dp, if (pressedButtons.isNotEmpty()) NeonCyan else DarkCardBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (pressedButtons.isNotEmpty()) NeonCyan else TextSecondary.copy(alpha = 0.5f))
                            )
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AbxyDiamondCluster(pressedButtons = pressedButtons)
                    StickClickBadge(
                        label = "R3 (RS)",
                        isPressed = pressedButtons.contains("BUTTON_THUMBR"),
                        accentColor = NeonGreen
                    )
                }
            }

            HorizontalDivider(color = DarkCardBorder, thickness = 1.dp)

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.paddles_rear_title),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaddleBadge(label = "P3 (UL)", isPressed = pressedButtons.contains("BUTTON_PADDLE3"))
                        PaddleBadge(label = "P4 (LL)", isPressed = pressedButtons.contains("BUTTON_PADDLE4"))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaddleBadge(label = "P1 (UR)", isPressed = pressedButtons.contains("BUTTON_PADDLE1"))
                        PaddleBadge(label = "P2 (LR)", isPressed = pressedButtons.contains("BUTTON_PADDLE2"))
                    }
                }
            }
        }
    }
}

@Composable
fun PaddleBadge(label: String, isPressed: Boolean) {
    val bgColor by animateColorAsState(if (isPressed) NeonCyan else DarkSurface, tween(120), label = "paddleBg")
    val textColor by animateColorAsState(if (isPressed) DarkBackground else TextSecondary, tween(120), label = "paddleText")

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (isPressed) NeonCyan else DarkCardBorder),
        modifier = Modifier
            .width(68.dp)
            .height(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = label, color = textColor, fontSize = 11.sp, fontWeight = if (isPressed) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
fun TriggerBar(label: String, isPressed: Boolean, isLeft: Boolean) {
    val bgColor by animateColorAsState(if (isPressed) NeonPink else DarkSurface, tween(120), label = "triggerBg")
    val textColor by animateColorAsState(if (isPressed) Color.White else TextSecondary, tween(120), label = "triggerText")

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(
            topStart = if (isLeft) 14.dp else 4.dp,
            topEnd = if (!isLeft) 14.dp else 4.dp,
            bottomStart = 4.dp,
            bottomEnd = 4.dp
        ),
        border = BorderStroke(1.dp, if (isPressed) NeonPink else DarkCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = label, color = textColor, fontSize = 11.sp, fontWeight = if (isPressed) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
fun BumperBar(label: String, isPressed: Boolean, isLeft: Boolean) {
    val bgColor by animateColorAsState(if (isPressed) NeonCyan else DarkSurface, tween(120), label = "bumperBg")
    val textColor by animateColorAsState(if (isPressed) DarkBackground else TextSecondary, tween(120), label = "bumperText")

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(
            topStart = 4.dp,
            topEnd = 4.dp,
            bottomStart = if (isLeft) 12.dp else 4.dp,
            bottomEnd = if (!isLeft) 12.dp else 4.dp
        ),
        border = BorderStroke(1.dp, if (isPressed) NeonCyan else DarkCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = label, color = textColor, fontSize = 11.sp, fontWeight = if (isPressed) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
fun DpadCluster(pressedButtons: Set<String>) {
    Box(
        modifier = Modifier
            .size(116.dp)
            .clip(CircleShape)
            .background(DarkSurface.copy(alpha = 0.5f))
            .border(1.dp, DarkCardBorder.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        DpadDirectionButton("▲", pressedButtons.contains("DPAD_UP"), Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
        DpadDirectionButton("▼", pressedButtons.contains("DPAD_DOWN"), Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
        DpadDirectionButton("◄", pressedButtons.contains("DPAD_LEFT"), Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
        DpadDirectionButton("►", pressedButtons.contains("DPAD_RIGHT"), Modifier.align(Alignment.CenterEnd).padding(end = 4.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(DarkBackground)
                .border(1.dp, DarkCardBorder, CircleShape)
        )
    }
}

@Composable
fun DpadDirectionButton(arrow: String, isPressed: Boolean, modifier: Modifier = Modifier) {
    val bgColor by animateColorAsState(if (isPressed) NeonCyan else DarkSurface, tween(100), label = "dpadBg")
    val textColor by animateColorAsState(if (isPressed) DarkBackground else TextSecondary, tween(100), label = "dpadText")

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (isPressed) NeonCyan else DarkCardBorder),
        modifier = modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = arrow, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun AbxyDiamondCluster(pressedButtons: Set<String>) {
    Box(
        modifier = Modifier
            .size(116.dp)
            .clip(CircleShape)
            .background(DarkSurface.copy(alpha = 0.5f))
            .border(1.dp, DarkCardBorder.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        AbxyButton("Y", Color(0xFFFFCC00), pressedButtons.contains("BUTTON_Y"), Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
        AbxyButton("B", NeonPink, pressedButtons.contains("BUTTON_B"), Modifier.align(Alignment.CenterEnd).padding(end = 4.dp))
        AbxyButton("A", NeonGreen, pressedButtons.contains("BUTTON_A"), Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
        AbxyButton("X", NeonCyan, pressedButtons.contains("BUTTON_X"), Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
    }
}

@Composable
fun AbxyButton(
    letter: String,
    activeColor: Color,
    isPressed: Boolean,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(if (isPressed) activeColor else DarkSurface, tween(100), label = "abxyBg")
    val textColor by animateColorAsState(if (isPressed) Color.Black else activeColor, tween(100), label = "abxyText")

    Surface(
        color = bgColor,
        shape = CircleShape,
        border = BorderStroke(1.5.dp, if (isPressed) activeColor else DarkCardBorder),
        modifier = modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = letter, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun CenterPillButton(label: String, subLabel: String, isPressed: Boolean) {
    val bgColor by animateColorAsState(if (isPressed) NeonCyan else DarkSurface, tween(100), label = "centerPillBg")
    val textColor by animateColorAsState(if (isPressed) DarkBackground else TextSecondary, tween(100), label = "centerPillText")

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isPressed) NeonCyan else DarkCardBorder),
        modifier = Modifier
            .width(52.dp)
            .height(26.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = subLabel, color = textColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(3.dp))
            Text(text = label, color = textColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun StickClickBadge(label: String, isPressed: Boolean, accentColor: Color) {
    val bgColor by animateColorAsState(if (isPressed) accentColor else DarkSurface, tween(100), label = "stickClickBg")
    val textColor by animateColorAsState(if (isPressed) DarkBackground else TextSecondary, tween(100), label = "stickClickText")

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (isPressed) accentColor else DarkCardBorder),
        modifier = Modifier
            .width(88.dp)
            .height(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = label, color = textColor, fontSize = 11.sp, fontWeight = if (isPressed) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
fun PollingRateDiagnosticView(
    pollingHz: Float,
    peakHz: Float,
    latencyMs: Float,
    jitterMs: Float,
    sampleCount: Int
) {
    val hzHistory = remember { mutableStateListOf<Float>() }

    LaunchedEffect(pollingHz) {
        if (pollingHz > 10f) {
            hzHistory.add(pollingHz)
            if (hzHistory.size > 80) hzHistory.removeAt(0)
        }
    }

    val connQualityText = when {
        pollingHz >= 400f || peakHz >= 450f -> stringResource(R.string.conn_quality_usb)
        pollingHz >= 200f || peakHz >= 220f -> stringResource(R.string.conn_quality_bt_fast)
        pollingHz >= 90f || peakHz >= 100f -> stringResource(R.string.conn_quality_bt_std)
        pollingHz > 0f -> stringResource(R.string.conn_quality_slow)
        else -> stringResource(R.string.gamepad_move_hint)
    }

    val connQualityColor = when {
        pollingHz >= 400f || peakHz >= 450f -> NeonCyan
        pollingHz >= 200f || peakHz >= 220f -> NeonGreen
        pollingHz >= 90f || peakHz >= 100f -> NeonOrange
        pollingHz > 0f -> NeonPink
        else -> TextSecondary
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkCard),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DarkCardBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, tint = NeonCyan)
                    Text(stringResource(R.string.polling_test_title), fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)
                }
                Text(stringResource(R.string.polling_test_desc), color = TextSecondary, fontSize = 12.sp)

                Surface(
                    color = connQualityColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, connQualityColor.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(connQualityColor))
                        Text(connQualityText, color = connQualityColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = DarkCard),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.polling_live_rate), color = TextSecondary, fontSize = 11.sp)
                    Text("${pollingHz.toInt()} Hz", color = NeonCyan, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text(
                        stringResource(R.string.polling_of_1000hz, (pollingHz / 1000f * 100f).coerceIn(0f, 100f).toInt()),
                        color = TextSecondary.copy(alpha = 0.7f),
                        fontSize = 10.sp
                    )
                }
            }

            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = DarkCard),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, NeonPink.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.polling_peak_rate), color = TextSecondary, fontSize = 11.sp)
                    Text("${peakHz.toInt()} Hz", color = NeonPink, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text(stringResource(R.string.polling_max_recorded), color = TextSecondary.copy(alpha = 0.7f), fontSize = 10.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = DarkCard),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DarkCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.polling_latency), color = TextSecondary, fontSize = 11.sp)
                    val latText = if (latencyMs > 0f) "%.1f ms".format(latencyMs) else "-- ms"
                    Text(latText, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.polling_avg_interval), color = TextSecondary.copy(alpha = 0.7f), fontSize = 10.sp)
                }
            }

            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = DarkCard),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DarkCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.polling_jitter), color = TextSecondary, fontSize = 11.sp)
                    val jitText = if (jitterMs > 0f) "±%.2f ms".format(jitterMs) else "±0.00 ms"
                    Text(jitText, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.polling_std_dev), color = TextSecondary.copy(alpha = 0.7f), fontSize = 10.sp)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkCard),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DarkCardBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.polling_live_flow_title), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(stringResource(R.string.polling_packets_label, sampleCount), color = TextSecondary, fontSize = 11.sp)
                }

                Surface(
                    color = DarkBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DarkCardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        val maxDisplayHz = 600f

                        for (lvl in listOf(125f, 250f, 500f)) {
                            val y = h - (lvl / maxDisplayHz * h)
                            drawLine(Color(0x22FFFFFF), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                        }

                        if (hzHistory.size >= 2) {
                            val path = Path()
                            val fillPath = Path()
                            fillPath.moveTo(0f, h)

                            val stepX = w / (hzHistory.size - 1).toFloat()
                            for (i in hzHistory.indices) {
                                val currentHz = hzHistory[i].coerceIn(0f, maxDisplayHz)
                                val x = i * stepX
                                val y = h - (currentHz / maxDisplayHz * h)
                                if (i == 0) {
                                    path.moveTo(x, y)
                                    fillPath.lineTo(x, y)
                                } else {
                                    path.lineTo(x, y)
                                    fillPath.lineTo(x, y)
                                }
                            }
                            fillPath.lineTo(w, h)
                            fillPath.close()

                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(NeonCyan.copy(alpha = 0.35f), NeonCyan.copy(alpha = 0.02f))
                                )
                            )
                            drawPath(
                                path = path,
                                color = NeonCyan,
                                style = Stroke(width = 2.5f, cap = StrokeCap.Round)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("0 Hz", fontSize = 10.sp, color = TextSecondary)
                    Text(stringResource(R.string.polling_axis_bt_std), fontSize = 10.sp, color = TextSecondary)
                    Text(stringResource(R.string.polling_axis_bt_pro), fontSize = 10.sp, color = TextSecondary)
                    Text(stringResource(R.string.polling_axis_usb), fontSize = 10.sp, color = TextSecondary)
                }
            }
        }
    }
}
