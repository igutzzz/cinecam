package app.cinecam.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs

/** Where the 16:9 picture sits in a view of [w]×[h] (the renderer letterboxes the same way). */
fun imageRect(w: Float, h: Float): Rect {
    val iw = minOf(w, h * 16f / 9f)
    val ih = iw * 9f / 16f
    return Rect(Offset((w - iw) / 2, (h - ih) / 2), Size(iw, ih))
}

/** Grid, guide mask and horizon line, drawn over the preview only. */
@Composable
fun Overlays(aids: Aids, rollDeg: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val r = imageRect(size.width, size.height)
        if (aids.grid) for (i in 1..2) {
            val x = r.left + r.width * i / 3; val y = r.top + r.height * i / 3
            drawLine(Color(0x88FFFFFF), Offset(x, r.top), Offset(x, r.bottom), 1.5f)
            drawLine(Color(0x88FFFFFF), Offset(r.left, y), Offset(r.right, y), 1.5f)
        }
        aids.guide?.let { g ->
            val ratio = when (g) { "2.39" -> 2.39f; "1.85" -> 1.85f; "9:16" -> 9f / 16f; else -> 4f / 5f }
            val gw = minOf(r.width, r.height * ratio); val gh = gw / ratio
            val gx = r.left + (r.width - gw) / 2; val gy = r.top + (r.height - gh) / 2
            val mask = Color(0xAA000000)
            drawRect(mask, Offset(r.left, r.top), Size(r.width, gy - r.top))
            drawRect(mask, Offset(r.left, gy + gh), Size(r.width, r.bottom - gy - gh))
            drawRect(mask, Offset(r.left, gy), Size(gx - r.left, gh))
            drawRect(mask, Offset(gx + gw, gy), Size(r.right - gx - gw, gh))
        }
        if (aids.level) rotate(-rollDeg, r.center) {
            val c = if (abs(rollDeg) < 1f) Color.Green else Color.White
            drawLine(c, Offset(r.center.x - r.width / 6, r.center.y), Offset(r.center.x + r.width / 6, r.center.y), 3f)
        }
    }
}
