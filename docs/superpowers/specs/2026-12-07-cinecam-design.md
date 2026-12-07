# CineCam: design

Date: 2026-12-07. Status: draft for approval.

## Intent

The user owns a Samsung Galaxy A55 (SM-A556E, Android 17 / SDK 37, Exynos 1480). Blackmagic Camera for Android does not support it. They want their own app with most of its manual controls. They shoot everything (landscapes, people, general use) and grade in **DaVinci Resolve**, so the key feature is a **flat "Log" recording mode** that leaves room for grading, plus a LUT to bring it back to normal in Resolve.

The app is original. No Blackmagic name, logo or assets. "Parecido com a Blackmagic" means: dark, pro-camera layout, with settings along the top and controls along the bottom.

## What the device can really do (measured, not assumed)

Camera2 reports every camera as `LIMITED`, with no MANUAL_SENSOR, MANUAL_POST_PROCESSING, RAW or 10-bit capability, and the request keys do not list manual controls. A throwaway probe (`spike/camera-probe`, camera id 0, preview stream) found that the HAL **does honor** several of them anyway:

| Control | Result on camera 0 |
|---|---|
| `CONTROL_AE_MODE_OFF` + `SENSOR_EXPOSURE_TIME` | works (1 ms → luma 39, 30 ms → luma 144) |
| `SENSOR_SENSITIVITY` | echoed in the result, but ISO 100 vs 1600 at 10 ms gave luma 122 vs 127. **Unverified.** |
| `CONTROL_AF_MODE_OFF` + `LENS_FOCUS_DISTANCE` (diopters) | works |
| `CONTROL_AWB_MODE_OFF` + `COLOR_CORRECTION_GAINS` | works |
| `TONEMAP_MODE_CONTRAST_CURVE` (max 128 points) | **works**: a flat curve dropped luma SD from 66 to 13.5. With a linear curve the image is dark, so the curve's input is scene-linear. |
| AE compensation (range -30..20 in 1/10 EV), AE/AWB lock, AWB presets | work |
| Vendor `samsung.android.control.colorTemperature`, `sensor.exposureTimeInternal/sensitivityInternal`, `control.meteringMode` | ignored |
| `EDGE_MODE`, `NOISE_REDUCTION_MODE` | echoed, no measurable effect on the preview |

A second probe **recorded real clips**: 4K30 HEVC at 80 Mbps through `MediaRecorder` with a persistent input surface, plus a 1080p preview in the same session. The clips were analyzed with ffmpeg on the PC:

| Clip | Result in the file |
|---|---|
| 4K30 HEVC 80 Mbps + 1080p preview | **works** (3840×2160, 30/1, 79.8 Mb/s) |
| Log curve via `TONEMAP_CURVE` | **reaches the file**: Y 10–90% spread drops from 42–194 to 38–142, saturation drops from 2.9 to 1.0. The test curve came out darker than auto (YAVG 69 vs 102), so the constants need tuning. |
| ISO 100 vs 1600 at 10 ms | **identical** (YAVG 80.93 both, same noise). **ISO is ignored**, even though the result reports it. With AE off the HAL applies a fixed hidden gain. |
| `EDGE_MODE_OFF` + `NOISE_REDUCTION_MODE_OFF` | no measurable change in sharpness or noise. **Ignored.** |
| Audio `CAMCORDER`, AAC 48 kHz | works, but mono by default |

Other facts: 4K 3840×2160 PRIVATE output exists; AE fps ranges top out at 30, and a fixed [24,24] exists; high-speed 720p 120/240 exists. The hardware HEVC encoder supports Main10, but camera output is 8-bit. Lenses: id 0 is the main back camera (OIS), id 2 the ultra-wide, id 1 and id 3 front cameras. Only id 0 was probed.

## Goals (v1)

- **Recording:** 3840×2160 or 1920×1080; 24, 25 or 30 fps; HEVC or H.264; user-picked bitrate (80 Mbps at 4K30 is proven; find the stable ceiling); stereo AAC 48 kHz from the phone mic, with a level meter. *(Builder call: HEVC 10-bit is dropped from v1. Camera output is 8-bit, so Main10 adds file size for no real gain.)*
- **Exposure:** two modes.
  - **Auto:** AE on, with compensation and lock. This is the default and the mode for changing light.
  - **Manual shutter:** shown as speed (1/50) or angle (180°). ISO is not controllable on this device (measured), so in manual mode brightness is set by the shutter alone, at the HAL's fixed gain. The UI says "ISO fixo" instead of offering an ISO control.
- **Focus:** manual slider in diopters, tap-to-focus (AF region), focus peaking.
- **Color:** white balance in Kelvin (2300–10000) plus tint; AWB presets; AWB lock.
- **Picture profiles:** "Vídeo", which is the device's normal tone mapping, and "Log", our own curve applied in the ISP via `TONEMAP_CURVE`. The app writes a matching `.cube` LUT (Log → Rec.709) for DaVinci. An optional on-screen monitoring LUT shows the normal look while recording Log, on the preview only.
- **Monitoring aids:** histogram, zebra (threshold configurable), rule-of-thirds grid, frame guides (2.39:1, 1.85:1, 9:16, 4:5), horizon level.
- **Lenses:** main, ultra-wide and front; zoom ratio.
- **Files:** saved to `Movies/CineCam/` via MediaStore, named `CINE_YYYYMMDD_HHMMSS.mp4`. LUT at `Movies/CineCam/LUT/CineCam_Log_to_Rec709.cube`.
- Settings persist between launches.

## Next version: manual ISO (essential to the user)

The user approved v1 without ISO, but **manual ISO is a must for the next version**. v1 must not close that door: keep exposure settings in one model where ISO can be added later as a real control.

Investigation routes, in order:
1. **See how Samsung's own camera app does it.** Its Pro mode sets ISO on this phone. Pull the Samsung Camera APK and its framework libraries from the A55 with adb and statically analyze them with the REA tools (`pull_adb_package`, `inspect_android_package`, `search_android_classes`, `trace_android_references`). Look for the request keys or vendor tags it sets for ISO (e.g. other `samsung.android.*` keys, a different capture intent, `unihalEnableMode`, a session parameter). Then try those keys from our app with the probe pattern. This is interoperability research on the user's own device; no Samsung code gets copied into the app.
2. **Samsung's public camera SDK / Camera Extensions**, if anything there exposes manual sensitivity to third-party apps.
3. **Last resort, only with the user's OK:** a digital gain stage on the GPU. It is not real ISO (no noise benefit) and would require moving recording onto a GL path.

## Non-goals (v1)

High-speed 120/240 fps, cloud or sync, RAW or ProRes (the device can't), external monitor output, remote control, photo mode, in-app gallery or editing, timecode, proxies, multiple languages (UI is Portuguese only).

## Anti-goals

- **A control that pretends.** The UI must never show a requested value as if it were real. Displayed shutter, ISO, focus and WB come from `CaptureResult`, and a control the HAL ignores on a given lens is disabled for that lens.
- **Baking monitoring aids into the file.** Zebra, peaking, guides and the monitoring LUT never reach the recorded video.
- **A "Log" that is just a filter on the 8-bit output.** The curve must be applied in the ISP.

## Constraints

- **Device:** A55 only. Locked landscape. minSdk 31, compileSdk/targetSdk 36 (SDK platform 36 is installed; 37 is not).
- **Build environment (this PC/network):**
  - Gradle 8.14 is cached locally; there is no wrapper download. AGP 8.13.2 is used, since 8.10.x is no longer on Google Maven.
  - Java TLS needs `systemProp.javax.net.ssl.trustStoreType=Windows-ROOT` in `gradle.properties`.
  - The network returns 403 for jars that contain native binaries. `jna`/`jna-platform` 5.6.0 are served from a project-local maven folder (copied from the SDK's cmdline-tools), and aapt2 comes from `android.aapt2FromMavenOverride` pointing at build-tools 35.0.0.
  - Any new dependency with native code may hit the same block, so keep dependencies minimal.
  - The spike (`spike/camera-probe`) shows a working setup.
- **Connection:** adb is at `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`, not on PATH. The phone connects over wireless debugging (`adb pair` / mdns). USB was unreliable.

## Approaches

1. **Native Kotlin + Camera2 + MediaRecorder; GL used only for the preview.** *Chosen.* The spike proved Camera2 keys work on this HAL. The recording surface gets ISP output directly, so the Log curve is in the file at full ISP precision. Overlays and the monitoring LUT run in a GL pass on the preview stream only. Cost: more lifecycle code.
2. **Flutter UI + native Camera2 over a platform channel.** Rejected: all the hard parts stay native, and it adds a second language and a texture bridge on the preview.
3. **CameraX + Camera2Interop.** Rejected: VideoCapture limits control over bitrate, profile and level, and session configuration, which are core here.

The user handed the "how" to the builder side; approach 1 was picked as the recommendation.

## Design

### Architecture

Single-module Android app, Kotlin, Jetpack Compose UI.

- **CameraController:** owns `CameraDevice` and the session. Two outputs: the preview `SurfaceTexture` (consumed by GL) and the `MediaRecorder` input surface. LIMITED guarantees PRIV preview + PRIV record. Builds one repeating `TEMPLATE_RECORD` request from the current `CameraSettings` and publishes the latest `CaptureResult` values as state. Callbacks run on a dedicated handler thread, never one blocked waiting on them (the spike deadlocked on exactly this).
- **Recorder:** `MediaRecorder` with `VideoSource.SURFACE`. Encoder HEVC or H.264, bitrate, fps, size; 10-bit via `setVideoEncodingProfileLevel(HEVCProfileMain10, …)`. Audio via `AudioSource.CAMCORDER`, AAC 48 kHz. Output to a MediaStore `ParcelFileDescriptor`. The session is recreated when size or codec changes, not when a manual control changes.
- **PreviewRenderer:** a GLSurfaceView/TextureView drawing the camera OES texture with one fragment shader that optionally applies the monitoring LUT (a 3D texture from the same `.cube` data), zebra, peaking (Sobel on luma) and false-color-free outlines. It renders at low resolution for histogram readback (e.g. 256×144, every few frames).
- **ColorMath** (pure Kotlin, unit-tested): the Log curve, its inverse, `.cube` generation, Kelvin+tint → RGGB gains, shutter angle ↔ exposure time.
- **Settings:** persisted in SharedPreferences.

### The Log curve

- Defined on scene-linear input x ∈ [0,1], which is what the HAL's tonemap curve receives. A log segment maps 18% grey to ~0.40 output, with headroom to the curve's 1.0 input (the ISP's white). A linear toe near black avoids log(0).
- Sampled to 128 points (the device max), the same curve for R, G and B.
- The exact constants are left to the builder, with these targets: mid-grey ≈ 0.40, black ≈ 0.09, input 1.0 → ≈ 0.90 (stay below clipping so the encoder doesn't crush the top).
- The `.cube` (33³) is the exact inverse back to linear, followed by the Rec.709 OETF. It is generated by `ColorMath`, so the curve and the LUT can never drift apart.

### White balance in Kelvin

Vendor Kelvin is ignored, so the app computes `COLOR_CORRECTION_GAINS` itself:

- Build a calibration table by putting the camera in each AWB preset (incandescent ≈2850K, fluorescent ≈4000K, daylight ≈5500K, cloudy ≈6500K, shade ≈7500K) and reading the gains from `CaptureResult`. The spike saw daylight R 1.89 / B 1.61 and incandescent R 1.17 / B 2.86.
- Interpolate R and B gains in mired between those points, and extrapolate to 2300 and 10000K. Tint scales G.
- Do this once per lens on first use and store it.
- With `AWB_MODE_OFF`, also send the `COLOR_CORRECTION_TRANSFORM` last reported under auto WB, **not identity**. The spike's identity matrix gave wrong colors.

### Exposure

- **Manual mode:** AE OFF, exposure time from the shutter setting (default 180° at the chosen fps), frame duration fixed at 1/fps. `SENSOR_SENSITIVITY` is ignored by the HAL. Don't show the result's ISO, which is false; show "ISO fixo".
- **Auto mode:** AE ON with the fps range locked to [fps, fps], compensation available, and lock available.
- Displayed values always come from the result.

## Already settled by the recording probe

ISO is ignored, so it's out (see Exposure). The tone curve reaches the file. 4K record + 1080p preview works. Edge/NR modes are ignored, so they're out of v1.

## Still to verify (first build tasks, before UI)

1. **Ultra-wide (id 2) and front (id 1) lenses.** Re-run the preview probe and one Log recording on each. Results go into a **static per-lens capability table** in code. The app runs no capability probe at runtime; this app targets one device. Any control that is ignored on a lens is hidden for that lens, Log included.
2. **Maximum stable bitrate** at 4K30 HEVC (try 120 and 150 Mbps for 60 s and check for dropped frames). This sets the bitrate menu's upper bound.
3. **Log curve tuning:** adjust the constants until a grey card or mid-tones lands near 0.40 in the file, measured with ffmpeg as in the probe.

## Builder calls (made while writing this, to check while reading)

- Histogram and zebra read the **recorded signal** (Log when in Log), not the monitoring-LUT view. That's where clipping matters. Zebra default is 95%.
- Audio meter: a lightweight `AudioRecord` while idle, then `MediaRecorder.getMaxAmplitude()` while recording, so the mic is never opened twice. Stereo via `setAudioChannels(2)`.
- Frame guides, grid, zebra and peaking are preview-only and work on every lens.
- Horizon level: the roll angle from the rotation-vector sensor (landscape is locked).
- On-device testing: the phone is available over wireless adb, and installs and test recordings on it are expected.

## Left to the builder

Log curve constants (within the targets above), bitrate menu values, Compose layout details, shader implementation, package name, and test structure (unit tests for `ColorMath`; on-device checks via adb and the probe pattern).

## Lens results (Task 1, measured 2026-12-07)

| Lens (id) | Manual shutter | Manual focus | Manual WB | Log curve | 4K record | 25 fps |
|---|---|---|---|---|---|---|
| Main 1x (0) | yes | yes | yes | yes (spread 152→104) | yes | yes: AE range [25,25] and 40 ms frame duration both give 25.00 fps |
| Ultra-wide .5x (2) | yes (1 ms luma 10 vs 30 ms 118) | no, fixed focus | yes | yes (spread 117→54) | yes | not measured |
| Front (1) | no: AE off gives luma 1–4 at any exposure | no, fixed focus | yes | yes in preview (sd 22→4); recording 112→96 on a flat scene | no: 4K session fails, 1080p works | not measured |

ISO (SENSOR_SENSITIVITY) is ignored on every lens, as on the main camera.

Bitrate ceiling (main, 4K30 HEVC, 60 s): 120 Mbps → 1797 frames, 119.9 Mbps; 150 Mbps → 1797 frames, 149.9 Mbps. `MAX_BITRATE_4K` = 150 Mbps; higher was not tried.

## Acceptance results (Task 10, measured 2026-12-07)

Measured on the phone with MediaExtractor (probe `statfile` extra); centre luma from the frame at 2 s.

| Clip | Size / codec | fps | Video Mb/s (target) | Audio | Centre Y |
|---|---|---|---|---|---|
| MAIN 4K30 HEVC VIDEO, auto | 3840×2160 HEVC | 29.77 | 81.8 (80) | AAC 2 ch 48 kHz | 170.6 |
| MAIN 4K24 HEVC LOG, 180°, 5600K | 3840×2160 HEVC | 24.00 | 81.9 (80) | AAC 2 ch | 115.3 |
| MAIN 4K24 HEVC VIDEO, 180°, 5600K | 3840×2160 HEVC | 24.00 | 81.4 (80) | AAC 2 ch | 114.0 |
| MAIN 1080p30 H.264 LOG | 1920×1080 AVC | 29.77 | 31.5 (35) | AAC 2 ch | 141.5 |
| ULTRA_WIDE 4K30 HEVC LOG | 3840×2160 HEVC | 30.00 | 67.9 (80) | AAC 2 ch | 141.5 |
| FRONT 1080p30 HEVC LOG | 1920×1080 HEVC | 29.48 | 35.1 (35) | AAC 2 ch | 100.4 |
| MAIN 4K30 HEVC LOG, 150 Mb/s, 90 s | 3840×2160 HEVC | 29.77 | 113.2 (150) | AAC 2 ch | 141.5 |

Deviations:
- LUT round-trip holds at equal exposure: LOG 115.3 → LUT 121.3 vs VIDEO 114.0 (+7). Under AUTO the phone's AE lands on a fixed output level per profile (LOG ≈141.5, VIDEO ≈171), so AUTO LOG+LUT reads darker than AUTO VIDEO (157 vs 171). Compare looks at locked or manual exposure.
- Bitrate is a ceiling, not a constant: on a flat wall the encoder undershoots (H.264 −10%, ultra-wide −15%, 150 Mb/s → 113). The 60 s real-scene test in Task 1 hit 119.9/149.9.
- Indoors at 1/30 the sensor delivers ≈29.8 fps (2683 frames in 90 s), not 30.00.
- Long take ran 90 s, not 5 min: the phone had 2.2 GB free. An earlier attempt stopped at 1.87 GB when storage filled; the partial clip was kept and readable, the app stayed responsive. Battery 36.1 → 36.2 °C over 90 s on the charger.
- DaVinci check of the .cube on a LOG clip: pending, done by the user.
