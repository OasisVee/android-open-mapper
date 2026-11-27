package com.opendriftcorrect.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendriftcorrect.app.R
import com.opendriftcorrect.app.data.model.DeadzoneShape
import com.opendriftcorrect.app.data.model.DriftCorrectionSettings
import com.opendriftcorrect.app.data.model.StickCalibration
import com.opendriftcorrect.app.ui.theme.*
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriftSettingsScreen(
    settings: DriftCorrectionSettings,
    onUpdateSettings: (DriftCorrectionSettings) -> Unit,
    onResetCalibration: () -> Unit
) {
    val context = LocalContext.current
    var showResetDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = NeonCyan)
                        Text(
                            stringResource(R.string.settings_title),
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
            // Engine Settings Card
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
                        stringResource(R.string.settings_global_card),
                        fontWeight = FontWeight.Bold,
                        color = NeonCyan,
                        fontSize = 15.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(R.string.setting_center_recenter), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(stringResource(R.string.setting_center_recenter_desc), color = TextSecondary, fontSize = 11.5.sp)
                        }
                        Switch(
                            checked = settings.applyCenterRecentering,
                            onCheckedChange = { onUpdateSettings(settings.copy(applyCenterRecentering = it)) },
                            modifier = Modifier.testTag("toggle_center_recenter"),
                            colors = SwitchDefaults.colors(checkedThumbColor = DarkBackground, checkedTrackColor = NeonCyan)
                        )
                    }

                    HorizontalDivider(color = DarkCardBorder)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.setting_deadzone_shape), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = settings.deadzoneShape == DeadzoneShape.RADIAL,
                                onClick = { onUpdateSettings(settings.copy(deadzoneShape = DeadzoneShape.RADIAL)) },
                                label = { Text(stringResource(R.string.setting_shape_radial), fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("shape_radial_chip"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonCyan,
                                    selectedLabelColor = DarkBackground,
                                    containerColor = DarkSurface,
                                    labelColor = TextSecondary
                                )
                            )
                            FilterChip(
                                selected = settings.deadzoneShape == DeadzoneShape.AXIAL,
                                onClick = { onUpdateSettings(settings.copy(deadzoneShape = DeadzoneShape.AXIAL)) },
                                label = { Text(stringResource(R.string.setting_shape_axial), fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("shape_axial_chip"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonCyan,
                                    selectedLabelColor = DarkBackground,
                                    containerColor = DarkSurface,
                                    labelColor = TextSecondary
                                )
                            )
                        }
                        Text(
                            text = if (settings.deadzoneShape == DeadzoneShape.RADIAL) {
                                stringResource(R.string.setting_shape_radial_desc)
                            } else {
                                stringResource(R.string.setting_shape_axial_desc)
                            },
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }

                    HorizontalDivider(color = DarkCardBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(R.string.setting_exclusive_grab), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(stringResource(R.string.setting_exclusive_grab_desc), color = TextSecondary, fontSize = 11.5.sp)
                        }
                        Switch(
                            checked = settings.exclusiveGrab,
                            onCheckedChange = { onUpdateSettings(settings.copy(exclusiveGrab = it)) },
                            modifier = Modifier.testTag("toggle_exclusive_grab"),
                            colors = SwitchDefaults.colors(checkedThumbColor = DarkBackground, checkedTrackColor = NeonGreen)
                        )
                    }

                    HorizontalDivider(color = DarkCardBorder)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.setting_polling_rate), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = settings.pollingRateHz <= 120,
                                onClick = { onUpdateSettings(settings.copy(pollingRateHz = 120)) },
                                label = { Text("120 Hz", fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("rate_120_chip"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonCyan,
                                    selectedLabelColor = DarkBackground,
                                    containerColor = DarkSurface,
                                    labelColor = TextSecondary
                                )
                            )
                            FilterChip(
                                selected = settings.pollingRateHz >= 240,
                                onClick = { onUpdateSettings(settings.copy(pollingRateHz = 240)) },
                                label = { Text("240 Hz", fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("rate_240_chip"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonCyan,
                                    selectedLabelColor = DarkBackground,
                                    containerColor = DarkSurface,
                                    labelColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            }

            // Left Stick Calibration
            StickSettingsCard(
                title = stringResource(R.string.setting_left_stick_title),
                accentColor = NeonCyan,
                calibration = settings.leftStick,
                tagPrefix = "ls",
                onUpdate = { updatedLs -> onUpdateSettings(settings.copy(leftStick = updatedLs)) }
            )

            // Right Stick Calibration
            StickSettingsCard(
                title = stringResource(R.string.setting_right_stick_title),
                accentColor = NeonGreen,
                calibration = settings.rightStick,
                tagPrefix = "rs",
                onUpdate = { updatedRs -> onUpdateSettings(settings.copy(rightStick = updatedRs)) }
            )

            // Reset All Calibration Button
            OutlinedButton(
                onClick = { showResetDialog = true },
                border = BorderStroke(1.dp, NeonPink.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("reset_calibration_button")
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = null, tint = NeonPink)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.btn_reset_calibration), color = NeonPink, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = DarkCard,
            title = { Text(stringResource(R.string.reset_confirm_title), color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.reset_confirm_msg), color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onResetCalibration()
                        showResetDialog = false
                        Toast.makeText(context, context.getString(R.string.reset_done_toast), Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPink)
                ) {
                    Text(stringResource(R.string.btn_reset), color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.btn_cancel), color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun StickSettingsCard(
    title: String,
    accentColor: Color,
    calibration: StickCalibration,
    tagPrefix: String,
    onUpdate: (StickCalibration) -> Unit
) {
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
            Text(title, fontWeight = FontWeight.Bold, color = accentColor, fontSize = 15.sp)

            // Inner Deadzone
            SliderSetting(
                label = stringResource(R.string.setting_inner_deadzone, calibration.innerDeadzone * 100f),
                value = calibration.innerDeadzone,
                range = 0f..0.45f,
                accentColor = accentColor,
                testTag = "${tagPrefix}_inner_deadzone_slider",
                onValueChange = { v ->
                    val rounded = (v * 100f).roundToInt() / 100f
                    onUpdate(calibration.copy(innerDeadzone = rounded))
                }
            )

            // Outer Reach
            SliderSetting(
                label = stringResource(R.string.setting_outer_deadzone, calibration.outerDeadzone * 100f),
                value = calibration.outerDeadzone,
                range = 0.70f..1.0f,
                accentColor = accentColor,
                testTag = "${tagPrefix}_outer_deadzone_slider",
                onValueChange = { v ->
                    val rounded = (v * 100f).roundToInt() / 100f
                    onUpdate(calibration.copy(outerDeadzone = rounded))
                }
            )

            // Center Offset X
            SliderSetting(
                label = stringResource(R.string.setting_offset_x, calibration.centerOffsetX * 100f),
                value = calibration.centerOffsetX,
                range = -0.40f..0.40f,
                accentColor = accentColor,
                testTag = "${tagPrefix}_offset_x_slider",
                onValueChange = { v ->
                    val rounded = (v * 200f).roundToInt() / 200f
                    onUpdate(calibration.copy(centerOffsetX = rounded))
                }
            )

            // Center Offset Y
            SliderSetting(
                label = stringResource(R.string.setting_offset_y, calibration.centerOffsetY * 100f),
                value = calibration.centerOffsetY,
                range = -0.40f..0.40f,
                accentColor = accentColor,
                testTag = "${tagPrefix}_offset_y_slider",
                onValueChange = { v ->
                    val rounded = (v * 200f).roundToInt() / 200f
                    onUpdate(calibration.copy(centerOffsetY = rounded))
                }
            )

            // Smoothing
            SliderSetting(
                label = stringResource(R.string.setting_smoothing, calibration.smoothing * 100f),
                value = calibration.smoothing,
                range = 0f..0.85f,
                accentColor = accentColor,
                testTag = "${tagPrefix}_smoothing_slider",
                onValueChange = { v ->
                    val rounded = (v * 100f).roundToInt() / 100f
                    onUpdate(calibration.copy(smoothing = rounded))
                }
            )

            // Response Curve Linearity
            SliderSetting(
                label = stringResource(R.string.setting_linearity, calibration.responseLinearity),
                value = calibration.responseLinearity,
                range = 1.0f..2.5f,
                accentColor = accentColor,
                testTag = "${tagPrefix}_linearity_slider",
                onValueChange = { v ->
                    val rounded = (v * 20f).roundToInt() / 20f
                    onUpdate(calibration.copy(responseLinearity = rounded))
                }
            )

            OutlinedButton(
                onClick = {
                    onUpdate(calibration.copy(centerOffsetX = 0f, centerOffsetY = 0f))
                },
                border = BorderStroke(1.dp, DarkCardBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("${tagPrefix}_zero_offsets_button")
            ) {
                Text(stringResource(R.string.btn_zero_offsets), color = TextSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SliderSetting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontFamily = MonoFontFamily,
            color = TextPrimary,
            fontSize = 12.sp
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = DarkCardBorder
            )
        )
    }
}
