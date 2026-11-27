package com.opendriftcorrect.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendriftcorrect.app.R
import com.opendriftcorrect.app.data.language.LanguageManager
import com.opendriftcorrect.app.data.model.DeadzoneShape
import com.opendriftcorrect.app.data.model.DriftCorrectionSettings
import com.opendriftcorrect.app.data.model.GamepadDetector
import com.opendriftcorrect.app.data.model.GamepadDevice
import com.opendriftcorrect.app.data.updater.AppReleaseInfo
import com.opendriftcorrect.app.data.updater.AppUpdateManager
import com.opendriftcorrect.app.injector.ShizukuManager
import com.opendriftcorrect.app.injector.ShizukuStatus
import com.opendriftcorrect.app.ui.theme.*
import kotlinx.coroutines.launch
import kotlin.math.hypot

@Composable
fun HomeScreen(
    settings: DriftCorrectionSettings,
    isServiceRunning: Boolean,
    rawLx: Float,
    rawLy: Float,
    rawRx: Float,
    rawRy: Float,
    corrLx: Float,
    corrLy: Float,
    corrRx: Float,
    corrRy: Float,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onNavigateToDriftTest: (openDriftTab: Boolean) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToBugReport: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val shizukuStatus by ShizukuManager.status.collectAsState()
    val currentLang by LanguageManager.currentLanguageFlow.collectAsState()

    val connectedGamepads by remember(context) {
        GamepadDetector.observeConnectedGamepads(context)
    }.collectAsState(initial = remember { GamepadDetector.getConnectedGamepads(context) })

    val currentVersion = remember {
        try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }
    var updateInfo by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val release = AppUpdateManager.checkForUpdate(context, currentVersion)
        if (release != null && release.isNewer) {
            updateInfo = release
            showUpdateDialog = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter)
                .heightIn(min = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Header + Language Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontFamily = DisplayFontFamily,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.subtitle_drift_correct, currentVersion),
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    key(currentLang) {
                        var showLanguageMenu by remember { mutableStateOf(false) }
                        val currentTag = LanguageManager.getCurrentDisplayTag(context)
                        val currentFlag = LanguageManager.getCurrentFlag(context)
                        val currentLangCode = LanguageManager.getCurrentLanguage(context)

                        Box {
                            Surface(
                                onClick = { showLanguageMenu = true },
                                shape = RoundedCornerShape(12.dp),
                                color = DarkCard,
                                border = BorderStroke(1.dp, DarkCardBorder),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("language_selector_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(currentFlag, fontSize = 14.sp)
                                    Text(
                                        text = currentTag,
                                        color = NeonCyan,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showLanguageMenu,
                                onDismissRequest = { showLanguageMenu = false },
                                modifier = Modifier.background(DarkCard)
                            ) {
                                LanguageManager.AVAILABLE_LANGUAGES.forEach { lang ->
                                    val isSelected = lang.code == currentLangCode
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(lang.flag, fontSize = 16.sp)
                                                Text(
                                                    text = lang.displayName,
                                                    color = if (isSelected) NeonCyan else TextPrimary,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        },
                                        trailingIcon = {
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = NeonCyan,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            showLanguageMenu = false
                                            LanguageManager.setLanguage(context, lang.code)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Update Notification Banner
                AnimatedVisibility(visible = updateInfo?.isNewer == true && !showUpdateDialog) {
                    updateInfo?.let { release ->
                        Surface(
                            color = NeonCyan.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, NeonCyan),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showUpdateDialog = true }
                                .testTag("update_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.NewReleases, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(24.dp))
                                    Column {
                                        Text(stringResource(R.string.update_available_title, release.tagName), fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                                        Text(stringResource(R.string.update_available_desc), color = TextSecondary, fontSize = 11.sp)
                                    }
                                }
                                Icon(Icons.Default.OpenInNew, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                // Connected Gamepad Card
                ConnectedGamepadWidget(
                    gamepads = connectedGamepads,
                    onTestClick = { onNavigateToDriftTest(false) },
                    onOpenBluetooth = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        } catch (_: Exception) {
                            Toast.makeText(context, context.getString(R.string.bluetooth_open_error), Toast.LENGTH_SHORT).show()
                        }
                    }
                )

                // Shizuku Status Card
                StatusCard(
                    title = stringResource(R.string.shizuku_title),
                    subtitle = when (shizukuStatus) {
                        ShizukuStatus.RUNNING_AUTHORIZED -> stringResource(R.string.shizuku_authorized)
                        ShizukuStatus.RUNNING_UNAUTHORIZED -> stringResource(R.string.shizuku_unauthorized)
                        ShizukuStatus.DEAD -> stringResource(R.string.shizuku_dead)
                    },
                    statusColor = when (shizukuStatus) {
                        ShizukuStatus.RUNNING_AUTHORIZED -> NeonGreen
                        ShizukuStatus.RUNNING_UNAUTHORIZED -> NeonOrange
                        ShizukuStatus.DEAD -> NeonPink
                    },
                    icon = Icons.Default.Security,
                    actionButtonText = when (shizukuStatus) {
                        ShizukuStatus.RUNNING_UNAUTHORIZED -> stringResource(R.string.btn_authorize)
                        ShizukuStatus.DEAD -> stringResource(R.string.btn_shizuku_help)
                        ShizukuStatus.RUNNING_AUTHORIZED -> null
                    },
                    actionTestTag = "shizuku_action_button",
                    onActionClick = {
                        if (shizukuStatus == ShizukuStatus.RUNNING_UNAUTHORIZED) {
                            ShizukuManager.requestPermission()
                        } else if (shizukuStatus == ShizukuStatus.DEAD) {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/guide/setup/"))
                            context.startActivity(intent)
                        }
                    }
                )

                // Saved Drift Calibration Summary Card
                val isCalibrated = settings.leftStick.lastCalibratedAt > 0L || settings.rightStick.lastCalibratedAt > 0L
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DarkCard),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (isServiceRunning) NeonGreen.copy(alpha = 0.6f) else DarkCardBorder)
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                                Text(
                                    text = stringResource(R.string.active_calibration_title),
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    fontSize = 15.sp
                                )
                            }

                            Surface(
                                color = if (isCalibrated) NeonGreen.copy(alpha = 0.15f) else NeonOrange.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (isCalibrated) NeonGreen.copy(alpha = 0.5f) else NeonOrange.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = if (isCalibrated) stringResource(R.string.drift_status_calibrated) else stringResource(R.string.drift_status_default),
                                    color = if (isCalibrated) NeonGreen else NeonOrange,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Surface(
                            color = DarkSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DarkCardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.home_ls_summary,
                                        settings.leftStick.centerOffsetX * 100f,
                                        settings.leftStick.centerOffsetY * 100f,
                                        settings.leftStick.innerDeadzone * 100f
                                    ),
                                    fontFamily = MonoFontFamily,
                                    color = NeonCyan,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = stringResource(
                                        R.string.home_rs_summary,
                                        settings.rightStick.centerOffsetX * 100f,
                                        settings.rightStick.centerOffsetY * 100f,
                                        settings.rightStick.innerDeadzone * 100f
                                    ),
                                    fontFamily = MonoFontFamily,
                                    color = NeonGreen,
                                    fontSize = 12.sp
                                )
                                val shapeStr = if (settings.deadzoneShape == DeadzoneShape.RADIAL) {
                                    stringResource(R.string.mode_radial)
                                } else {
                                    stringResource(R.string.mode_axial)
                                }
                                val recenterStr = if (settings.applyCenterRecentering) {
                                    stringResource(R.string.status_on)
                                } else {
                                    stringResource(R.string.status_off)
                                }
                                Text(
                                    text = stringResource(R.string.home_shape_mode, shapeStr, recenterStr, settings.pollingRateHz),
                                    color = TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        // Live Raw vs Corrected Mini Readout
                        val anyStickActive = hypot(rawLx.toDouble(), rawLy.toDouble()) > 0.005 ||
                            hypot(rawRx.toDouble(), rawRy.toDouble()) > 0.005 ||
                            isServiceRunning
                        if (anyStickActive) {
                            Surface(
                                color = DarkSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, DarkCardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.live_preview_title),
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "LS " + stringResource(R.string.live_raw_label, rawLx, rawLy),
                                            fontFamily = MonoFontFamily,
                                            color = TextSecondary,
                                            fontSize = 10.5.sp
                                        )
                                        Text(
                                            text = stringResource(R.string.live_corrected_label, corrLx, corrLy),
                                            fontFamily = MonoFontFamily,
                                            color = NeonCyan,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "RS " + stringResource(R.string.live_raw_label, rawRx, rawRy),
                                            fontFamily = MonoFontFamily,
                                            color = TextSecondary,
                                            fontSize = 10.5.sp
                                        )
                                        Text(
                                            text = stringResource(R.string.live_corrected_label, corrRx, corrRy),
                                            fontFamily = MonoFontFamily,
                                            color = NeonGreen,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onNavigateToDriftTest(true) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NeonCyan),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("home_run_drift_test_button")
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_open_drift_test), color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onNavigateToSettings,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, DarkCardBorder),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("home_settings_button")
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.edit_settings_action), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Primary Enable / Disable Action + Footer Actions
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isServiceRunning) {
                    Surface(
                        color = NeonGreen.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.service_active_hint), color = NeonGreen, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                } else if (shizukuStatus != ShizukuStatus.RUNNING_AUTHORIZED) {
                    Text(
                        text = stringResource(R.string.shizuku_needed_hint),
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                }

                val canStart = shizukuStatus == ShizukuStatus.RUNNING_AUTHORIZED

                Button(
                    onClick = {
                        if (isServiceRunning) {
                            onStopService()
                            Toast.makeText(context, context.getString(R.string.service_stopped_toast), Toast.LENGTH_SHORT).show()
                        } else {
                            onStartService()
                            Toast.makeText(context, context.getString(R.string.service_started_toast), Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = isServiceRunning || canStart,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isServiceRunning) NeonPink else NeonCyan,
                        disabledContainerColor = DarkCardBorder
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .testTag("toggle_correction_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            if (isServiceRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = if (isServiceRunning) Color.White else DarkBackground
                        )
                        Text(
                            text = if (isServiceRunning) stringResource(R.string.btn_disable_correction) else stringResource(R.string.btn_enable_correction),
                            color = if (isServiceRunning) Color.White else DarkBackground,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            coroutineScope.launch {
                                isCheckingUpdate = true
                                val release = AppUpdateManager.checkForUpdate(context, currentVersion)
                                isCheckingUpdate = false
                                if (release != null) {
                                    updateInfo = release
                                    if (release.isNewer) {
                                        showUpdateDialog = true
                                    } else {
                                        Toast.makeText(context, context.getString(R.string.update_latest_version, currentVersion), Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, context.getString(R.string.update_check_failed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("check_updates_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(color = NeonCyan, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Default.CloudSync, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.home_check_update), color = NeonCyan, fontSize = 12.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onNavigateToBugReport,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("report_bug_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(Icons.Default.BugReport, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.home_report_bug), color = NeonCyan, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }

    if (showUpdateDialog && updateInfo != null) {
        val release = updateInfo!!
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = NeonCyan)
                    Text(stringResource(R.string.update_dialog_title, release.tagName), fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = DarkSurface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(10.dp)
                                .heightIn(min = 60.dp, max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(release.title, fontWeight = FontWeight.Bold, color = NeonCyan, fontSize = 13.sp)
                            if (release.changelog.isNotBlank()) {
                                Text(
                                    text = release.changelog.trim(),
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                    Text("v$currentVersion -> ${release.tagName}", color = TextMuted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppUpdateManager.openUpdateLink(context, release.releaseHtmlUrl)
                        showUpdateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = DarkBackground, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.update_dialog_view_github), color = DarkBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateDialog = false }) {
                    Text(stringResource(R.string.update_dialog_later), color = TextSecondary)
                }
            },
            containerColor = DarkCard
        )
    }
}

@Composable
fun ConnectedGamepadWidget(
    gamepads: List<GamepadDevice>,
    onTestClick: () -> Unit,
    onOpenBluetooth: () -> Unit
) {
    val isConnected = gamepads.isNotEmpty()
    val gamepad = gamepads.firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkCard),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (isConnected) NeonGreen.copy(alpha = 0.7f) else DarkCardBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isConnected) NeonGreen.copy(alpha = 0.15f) else DarkCardBorder.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.SportsEsports,
                    contentDescription = null,
                    tint = if (isConnected) NeonGreen else TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isConnected) NeonGreen else NeonOrange)
                    )
                    Text(
                        if (isConnected) (gamepad?.name?.take(22) ?: stringResource(R.string.gamepad_connected)) else stringResource(R.string.gamepad_disconnected),
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                }

                if (isConnected && gamepad != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text(
                            if (gamepad.isBluetooth) "Bluetooth" else "USB OTG",
                            color = NeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (gamepad.batteryPercent != null) {
                            Text(
                                "${gamepad.batteryPercent}%",
                                color = NeonGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.gamepad_widget_none_desc),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            if (isConnected) {
                OutlinedButton(
                    onClick = onTestClick,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NeonCyan),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("gamepad_test_button")
                ) {
                    Text(stringResource(R.string.gamepad_btn_test), color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onOpenBluetooth,
                    colors = ButtonDefaults.buttonColors(containerColor = DarkCardBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("gamepad_bluetooth_button")
                ) {
                    Text(stringResource(R.string.gamepad_btn_bluetooth), color = TextPrimary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun StatusCard(
    title: String,
    subtitle: String,
    statusColor: Color,
    icon: ImageVector,
    actionButtonText: String? = null,
    actionTestTag: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkCard),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, DarkCardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(statusColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = statusColor, modifier = Modifier.size(24.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 14.sp)
                Text(subtitle, color = TextSecondary, fontSize = 11.sp)
            }

            if (actionButtonText != null && onActionClick != null) {
                Button(
                    onClick = onActionClick,
                    colors = ButtonDefaults.buttonColors(containerColor = statusColor),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .let { if (actionTestTag != null) it.testTag(actionTestTag) else it }
                ) {
                    Text(actionButtonText, color = DarkBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}
