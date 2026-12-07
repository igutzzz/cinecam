package app.cinecam.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cinecam.camera.CameraSettings
import app.cinecam.camera.FocusSettings
import app.cinecam.camera.LENS_CAPS
import app.cinecam.camera.LensCaps
import app.cinecam.camera.LiveValues

@Composable
fun BottomBar(
    s: CameraSettings, live: LiveValues, caps: LensCaps, recording: Boolean, elapsedMs: Long, secondsLeft: Long,
    histogram: IntArray, levelDb: Float, zoomRange: ClosedFloatingPointRange<Float>,
    apply: (CameraSettings) -> Unit, onRec: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().background(Panel).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Histogram(histogram)
        if (caps.manualFocus) {
            Chip("AF", selected = s.focus !is FocusSettings.Manual) { apply(s.copy(focus = FocusSettings.Continuous)) }
            val d = (s.focus as? FocusSettings.Manual)?.diopters ?: live.focusDiopters ?: 0f
            Column(Modifier.width(170.dp)) {
                Text("Foco ${if (d < 0.05f) "∞" else "%.2f m".format(1 / d)}", color = Color.White, fontSize = 12.sp)
                Slider(d, { apply(s.copy(focus = FocusSettings.Manual(it))) }, valueRange = 0f..10f)
            }
        }
        for (lens in LENS_CAPS.keys) Chip(lens.label, !recording, s.lens == lens) { apply(s.copy(lens = lens, zoom = 1f)) }
        Column(Modifier.width(150.dp)) {
            Text("Zoom ${"%.1f".format(s.zoom)}x", color = Color.White, fontSize = 12.sp)
            Slider(s.zoom.coerceIn(zoomRange), { apply(s.copy(zoom = it)) }, valueRange = zoomRange)
        }
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) // REC stays put when a lens hides the focus controls
        RecButton(recording, elapsedMs, secondsLeft, onRec)
        AudioMeter(levelDb)
    }
}

@Composable
private fun Histogram(bins: IntArray) {
    Canvas(Modifier.size(128.dp, 48.dp).background(Color(0x55000000))) {
        val max = (bins.maxOrNull() ?: 0).coerceAtLeast(1)
        val w = size.width / bins.size
        bins.forEachIndexed { i, v ->
            val h = size.height * v / max
            drawRect(if (i == bins.lastIndex && v > 0) Color.Red else Color(0xCCFFFFFF), Offset(i * w, size.height - h), Size(w, h))
        }
    }
}

@Composable
private fun RecButton(recording: Boolean, elapsedMs: Long, secondsLeft: Long, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 8.dp)) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).border(3.dp, Color.White, CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (recording) Box(Modifier.size(22.dp).clip(RoundedCornerShape(4.dp)).background(Color.Red))
            else Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Red))
        }
        val t = elapsedMs / 1000
        Text("%02d:%02d".format(t / 60, t % 60), color = if (recording) Color.Red else Color.White, fontSize = 13.sp)
        // Space left at the current bitrate; red under 2 minutes.
        Text("Livre ${if (secondsLeft >= 3600) "${secondsLeft / 3600}h${"%02d".format(secondsLeft % 3600 / 60)}" else "${secondsLeft / 60} min"}",
            color = if (secondsLeft < 120) Color.Red else Dim, fontSize = 11.sp)
    }
}

/** Peak level, −60…0 dBFS; red above −3. */
@Composable
private fun AudioMeter(db: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(12.dp, 48.dp).background(Color(0x55000000))) {
            val f = ((db + 60f) / 60f).coerceIn(0f, 1f)
            drawRect(if (db > -3f) Color.Red else Color.Green, Offset(0f, size.height * (1 - f)), Size(size.width, size.height * f))
        }
        Text("${db.toInt()}", color = Color.White, fontSize = 10.sp)
    }
}
