package com.opendriftcorrect.app.data.diagnostics

data class GamepadAxis(
    val name: String,
    val min: Float,
    val max: Float
)

data class GamepadInfo(
    val name: String,
    val connection: String,
    val batteryPercent: Int?,
    val axes: List<GamepadAxis> = emptyList()
)

data class InputNodeInfo(
    val path: String,
    val name: String,
    val layout: String,
    val stickRange: String,
    val axes: List<String>
)

data class DiagnosticsReport(
    val generatedAt: String,
    val userNote: String,
    val appVersion: String,
    val appVersionCode: Int,
    val androidRelease: String,
    val sdkInt: Int,
    val manufacturer: String,
    val model: String,
    val device: String,
    val abis: List<String>,
    val display: String,
    val shizukuStatus: String,
    val shizukuAuthorized: Boolean,
    val gamepads: List<GamepadInfo>,
    val driftCalibrationSummary: String?,
    val logLines: List<String>,
    val logWindow: String?,
    val inputNodes: List<InputNodeInfo> = emptyList(),
    val inputNodesUnavailableReason: String? = null
) {

    fun format(): String = buildString {
        appendLine("# OpenDriftCorrect bug report")
        appendLine()
        appendLine("_Generated: ${generatedAt}_")
        appendLine()

        appendLine("## What went wrong")
        appendLine()
        appendLine(userNote.ifBlank { "(not provided)" })
        appendLine()

        appendLine("## Environment")
        appendLine("- App: $appVersion ($appVersionCode)")
        appendLine("- Android: $androidRelease (SDK $sdkInt)")
        appendLine("- Device: $manufacturer $model ($device)")
        appendLine("- ABIs: ${abis.joinToString(", ")}")
        appendLine("- Display: $display")
        appendLine()

        appendLine("## Shizuku")
        appendLine("- Status: $shizukuStatus")
        appendLine("- Authorized: ${if (shizukuAuthorized) "yes" else "no"}")
        appendLine()

        appendLine("## Controllers")
        if (gamepads.isEmpty()) {
            appendLine("- (none connected)")
        } else {
            gamepads.forEach { gamepad ->
                val battery = gamepad.batteryPercent?.let { "battery $it%" } ?: "battery unknown"
                appendLine("- ${sanitize(gamepad.name)} - ${gamepad.connection} - $battery")
                appendLine("  axes: " + renderAxes(gamepad.axes))
            }
        }
        appendLine()

        appendLine("## Input nodes (/dev/input)")
        when {
            inputNodesUnavailableReason != null -> appendLine("- (unavailable: $inputNodesUnavailableReason)")
            inputNodes.isEmpty() -> appendLine("- (none detected)")
            else -> inputNodes.forEach { node ->
                appendLine("- ${node.path} \"${sanitize(node.name)}\" [${node.layout}, ${node.stickRange}]")
                if (node.axes.isEmpty()) {
                    appendLine("  - (no ABS axes reported)")
                } else {
                    node.axes.forEach { appendLine("  - ${sanitize(it)}") }
                }
            }
        }
        appendLine()

        appendLine("## Drift correction settings")
        appendLine(driftCalibrationSummary ?: "- (none)")
        appendLine()

        val logsHeader = logWindow?.let { "## Logs ($it)" } ?: "## Logs"
        appendLine(logsHeader)
        if (logLines.isEmpty()) {
            appendLine("- (no logs captured)")
        } else {
            logLines.forEach { appendLine(it) }
        }
    }
}

private fun renderAxes(axes: List<GamepadAxis>): String =
    if (axes.isEmpty()) "(none)"
    else axes.joinToString(" ") { "${it.name}[${formatAxisValue(it.min)}..${formatAxisValue(it.max)}]" }

private fun formatAxisValue(value: Float): String {
    val rounded = kotlin.math.round(value * 100f) / 100f
    return if (rounded == rounded.toLong().toFloat()) rounded.toLong().toString() else rounded.toString()
}

private fun sanitize(value: String): String = value.replace('\n', ' ').replace('\r', ' ').trim()

internal fun combineLogWindow(crashCount: Int, sessionWindow: String?): String? = when {
    crashCount <= 0 -> sessionWindow
    else -> {
        val word = if (crashCount == 1) "crash entry" else "crash entries"
        if (sessionWindow == null) "$crashCount $word" else "$crashCount $word + $sessionWindow"
    }
}
