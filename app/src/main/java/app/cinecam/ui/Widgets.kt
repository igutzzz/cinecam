package app.cinecam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Panel = Color(0x99000000)          // near-black at 60%
val Accent = Color(0xFFFFB000)
val Dim = Color(0xFF777777)

/** A tappable label; greyed and inert when disabled (e.g. format controls during REC). */
@Composable
fun Chip(text: String, enabled: Boolean = true, selected: Boolean = false, onClick: () -> Unit = {}) {
    Text(
        text,
        color = when { !enabled -> Dim; selected -> Color.Black; else -> Color.White },
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .padding(horizontal = 3.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected && enabled) Accent else Color(0x33FFFFFF))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
