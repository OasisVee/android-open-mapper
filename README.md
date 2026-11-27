<h1 align="center">OpenDriftCorrect</h1>

<p align="center">
  <b>Precision Android Gamepad Analog Stick Drift Test, Calibration &amp; Real-Time Correction.</b><br>
  Eliminate stick drift, recenter off-axis resting offsets, tune inner/outer deadzones, and restore full outer reach without root.
</p>

---

## Features

- **3-Second Drift Analyzer**: Measures resting bias (`centerOffsetX` / `centerOffsetY`) and peak resting jitter for both Left and Right analog sticks, then calculates safe recommended center offsets and inner deadzones.
- **360° Outer Reach Calibration**: Tracks maximum stick reach per quadrant (`outerScale`) and circularity error so worn sticks reliably hit `1.0` full deflection.
- **Live Stick & Gamepad Visualizer**: Side-by-side raw vs. corrected stick telemetry, radial/axial deadzone overlays, and polling rate / jitter monitor.
- **Per-Stick Calibration Settings**: Configure inner deadzone, outer threshold, radial vs. axial deadzone shape, center recentering offsets, outer reach scaling, polling frequency (120 Hz / 240 Hz), and exclusive physical controller grab.
- **Background Drift Correction Service**: Runs via `DriftCorrectionService` + Shizuku (`EVIOCGRAB` + `IInputManager.injectInputEvent`) to intercept drifting controller hardware input and emit clean, drift-corrected gamepad events system-wide.
- **Multi-Language & Diagnostics**: Supports English, French, Spanish, Portuguese, and Hebrew, plus sanitized device/Shizuku diagnostics export.

---

## Shizuku Setup (Required for System-Wide Correction)

OpenDriftCorrect uses **Shizuku** to read raw `/dev/input/event*` controller hardware streams and inject drift-corrected `KeyEvent` / `MotionEvent` frames without root:

1. Install **Shizuku** from [GitHub Releases](https://github.com/RikkaApps/Shizuku/releases) or Google Play.
2. Start Shizuku via **Wireless Debugging** (Android 11+) or USB (`adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh`).
3. Open **OpenDriftCorrect**, authorize Shizuku, run the **Drift Test** and **360° Reach** calibrations, save your profile, and toggle **Drift Correction** on from Home.

---

## Building from Source

```bash
# Run unit tests
gradle :app:testDebugUnitTest

# Compile debug APK
gradle assembleDebug
```

---

## License

Licensed under the [**PolyForm Noncommercial License 1.0.0**](LICENSE).
