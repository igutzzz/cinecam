package app.cinecam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cinecam.camera.CameraSettings
import app.cinecam.camera.Codec
import app.cinecam.camera.ExposureSettings
import app.cinecam.camera.LensCaps
import app.cinecam.camera.LiveValues
import app.cinecam.camera.Profile
import app.cinecam.camera.WbSettings
import app.cinecam.color.WhiteBalance
import app.cinecam.exposure.Shutter
import kotlin.math.roundToInt

enum class Sheet { NONE, FORMAT, SHUTTER, WB, AIDS }

/** Preview-only aids, persisted in SettingsStore. */
data class Aids(val zebra: Boolean, val zebraPercent: Int, val grid: Boolean, val guide: String?, val level: Boolean, val peaking: Boolean, val monitorLut: Boolean)

private val ANGLES = listOf(45.0, 90.0, 172.8, 180.0, 270.0, 360.0)
private val GUIDES = listOf(null, "2.39", "1.85", "9:16", "4:5")
private val WB_PRESETS = listOf("Incandescente" to 2850, "Fluorescente" to 4000, "Luz do dia" to 5500, "Nublado" to 6500)

private fun mbps(b: Int) = "${b / 1_000_000} Mb/s"
private fun ev(tenths: Int) = (if (tenths >= 0) "+" else "−") + "%.1f".format(kotlin.math.abs(tenths) / 10f)

@Composable
fun TopBar(
    s: CameraSettings, live: LiveValues, caps: LensCaps, recording: Boolean, sheet: Sheet, aids: Aids,
    onSheet: (Sheet) -> Unit, apply: (CameraSettings) -> Unit, setAids: (Aids) -> Unit,
) {
    fun toggle(x: Sheet) = onSheet(if (sheet == x) Sheet.NONE else x)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().background(Panel).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("${if (s.width >= 3840) "4K" else "1080p"} ${s.fps}", !recording, sheet == Sheet.FORMAT) { toggle(Sheet.FORMAT) }
            Chip("${s.codec.name} ${mbps(s.bitrate)}", !recording, sheet == Sheet.FORMAT) { toggle(Sheet.FORMAT) }
            if (caps.logCurve) Chip(if (s.profile == Profile.LOG) "LOG" else "VÍDEO", !recording, s.profile == Profile.LOG) {
                apply(s.copy(profile = if (s.profile == Profile.LOG) Profile.VIDEO else Profile.LOG))
            }
            val shutter = when (val e = s.exposure) {
                is ExposureSettings.Auto -> "AUTO ${live.exposureNs?.let(Shutter::label) ?: ""} ${ev(e.compensationTenths)}${if (e.locked) " 🔒" else ""}"
                is ExposureSettings.ManualShutter -> "${e.angleDeg}° ${live.exposureNs?.let(Shutter::label) ?: ""}"
            }
            Chip(shutter, selected = sheet == Sheet.SHUTTER) { toggle(Sheet.SHUTTER) }
            if (s.exposure is ExposureSettings.ManualShutter) Text("ISO fixo", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
            val wb = when (val w = s.wb) {
                is WbSettings.Auto -> "AWB ${live.kelvinEstimate?.let { "${it}K" } ?: ""}${if (w.locked) " 🔒" else ""}"
                is WbSettings.Kelvin -> "${w.k}K${if (w.tint != 0) " ${if (w.tint > 0) "+" else ""}${w.tint}" else ""}"
            }
            Chip(wb, selected = sheet == Sheet.WB) { toggle(Sheet.WB) }
            Chip("Ajustes", selected = sheet == Sheet.AIDS) { toggle(Sheet.AIDS) }
        }
        when (sheet) {
            Sheet.NONE -> {}
            Sheet.FORMAT -> SheetBox {
                Row {
                    if (caps.max4k) Chip("4K", !recording, s.width >= 3840) { apply(withResolution(s, 3840, 2160)) }
                    Chip("1080p", !recording, s.width < 3840) { apply(withResolution(s, 1920, 1080)) }
                    Spacer()
                    for (f in listOfNotNull(24, if (caps.fps25) 25 else null, 30)) Chip("$f fps", !recording, s.fps == f) { apply(s.copy(fps = f)) }
                }
                Row {
                    for (c in Codec.entries) Chip(if (c == Codec.HEVC) "HEVC" else "H.264", !recording, s.codec == c) { apply(s.copy(codec = c)) }
                    Spacer()
                    for (b in bitrateOptions(s.width)) Chip(mbps(b), !recording, s.bitrate == b) { apply(s.copy(bitrate = b)) }
                }
            }
            Sheet.SHUTTER -> SheetBox {
                Row {
                    Chip("Auto", selected = s.exposure is ExposureSettings.Auto) { apply(s.copy(exposure = ExposureSettings.Auto())) }
                    if (caps.manualShutter) for (a in ANGLES) Chip("${a}° ${Shutter.label(Shutter.angleToNanos(a, s.fps))}",
                        selected = (s.exposure as? ExposureSettings.ManualShutter)?.angleDeg == a) { apply(s.copy(exposure = ExposureSettings.ManualShutter(a))) }
                }
                (s.exposure as? ExposureSettings.Auto)?.let { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Compensação ${ev(e.compensationTenths)} EV", color = Color.White, modifier = Modifier.width(170.dp))
                        Slider(e.compensationTenths.toFloat(), { apply(s.copy(exposure = e.copy(compensationTenths = it.roundToInt()))) },
                            valueRange = -20f..20f, steps = 39, modifier = Modifier.width(320.dp))
                        Chip("Travar", selected = e.locked) { apply(s.copy(exposure = e.copy(locked = !e.locked))) }
                    }
                }
            }
            Sheet.WB -> SheetBox {
                Row {
                    val auto = s.wb as? WbSettings.Auto
                    Chip("AWB", selected = auto != null) { apply(s.copy(wb = WbSettings.Auto())) }
                    if (auto != null) Chip("Travar", selected = auto.locked) { apply(s.copy(wb = auto.copy(locked = !auto.locked))) }
                    if (caps.manualWb) for ((name, k) in WB_PRESETS) Chip(name, selected = (s.wb as? WbSettings.Kelvin)?.k == k) { apply(s.copy(wb = WbSettings.Kelvin(k))) }
                }
                if (caps.manualWb) {
                    val k = s.wb as? WbSettings.Kelvin ?: WbSettings.Kelvin(live.kelvinEstimate ?: 5500)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${k.k}K", color = Color.White, modifier = Modifier.width(70.dp))
                        Slider(k.k.toFloat(), { apply(s.copy(wb = k.copy(k = (it / 100).roundToInt() * 100))) },
                            valueRange = WhiteBalance.MIN_K.toFloat()..WhiteBalance.MAX_K.toFloat(), modifier = Modifier.width(300.dp))
                        Text("Tint ${k.tint}", color = Color.White, modifier = Modifier.width(80.dp))
                        Slider(k.tint.toFloat(), { apply(s.copy(wb = k.copy(tint = it.roundToInt()))) }, valueRange = -50f..50f, modifier = Modifier.width(200.dp))
                    }
                }
            }
            Sheet.AIDS -> SheetBox {
                Row {
                    Chip("Zebra ${aids.zebraPercent}%", selected = aids.zebra) { setAids(aids.copy(zebra = !aids.zebra)) }
                    Chip("−") { setAids(aids.copy(zebraPercent = (aids.zebraPercent - 5).coerceAtLeast(50))) }
                    Chip("+") { setAids(aids.copy(zebraPercent = (aids.zebraPercent + 5).coerceAtMost(100))) }
                    Spacer()
                    Chip("Peaking", selected = aids.peaking) { setAids(aids.copy(peaking = !aids.peaking)) }
                    Chip("LUT de monitor", selected = aids.monitorLut) { setAids(aids.copy(monitorLut = !aids.monitorLut)) }
                }
                Row {
                    Chip("Grade", selected = aids.grid) { setAids(aids.copy(grid = !aids.grid)) }
                    Chip("Nível", selected = aids.level) { setAids(aids.copy(level = !aids.level)) }
                    Spacer()
                    for (g in GUIDES) Chip(g ?: "Sem guia", selected = aids.guide == g) { setAids(aids.copy(guide = g)) }
                }
            }
        }
    }
}

@Composable
private fun SheetBox(content: @Composable () -> Unit) =
    Column(Modifier.background(Panel).padding(8.dp)) { content() }

@Composable
private fun Spacer() = androidx.compose.foundation.layout.Spacer(Modifier.width(16.dp))
