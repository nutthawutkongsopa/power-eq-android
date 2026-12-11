package com.powereq.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** Rotary knob: drag up to raise, down to lower; double-tap to reset. */
@Composable
fun Knob(
    label: String, value: Float, min: Float, max: Float, valueText: String,
    onChange: (Float) -> Unit, modifier: Modifier = Modifier, size: Dp = 88.dp, default: Float = min,
    enabled: Boolean = true,
) {
    val accent = if (enabled) MaterialTheme.colorScheme.primary else Color.Gray
    val track = MaterialTheme.colorScheme.surfaceVariant
    val cur by rememberUpdatedState(value)
    var acc by remember { mutableFloatStateOf(0f) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier.size(size)
                .pointerInput(min, max) {
                    detectVerticalDragGestures(onDragStart = { acc = cur }) { change, dy ->
                        change.consume()
                        // full range = 250dp of drag; raw px made it ~3x too touchy on high-density phones
                        acc = (acc - dy / 250.dp.toPx() * (max - min)).coerceIn(min, max)
                        onChange(acc)
                    }
                }
                .pointerInput(default) { detectTapGestures(onDoubleTap = { onChange(default) }) },
        ) {
            val sw = 8.dp.toPx()
            val r = this.size.minDimension / 2 - sw
            val tl = Offset(center.x - r, center.y - r)
            drawArc(track, 135f, 270f, false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
            val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
            drawArc(accent, 135f, 270f * frac, false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
            drawCircle(Color(0xFF1C2228), r - sw * 1.2f)
            val ang = Math.toRadians((135 + 270 * frac).toDouble())
            val p = Offset(center.x + ((r - sw * 2.5f) * cos(ang)).toFloat(), center.y + ((r - sw * 2.5f) * sin(ang)).toFloat())
            drawLine(accent, center + (p - center) * 0.45f, p, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
        Text(valueText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f), maxLines = 1)
    }
}

/** Vertical band slider (graphic equalizer). Double-tap resets to 0. */
@Composable
fun BandSlider(
    value: Float, range: Float, label: String, valueText: String?, onChange: (Float) -> Unit,
    modifier: Modifier = Modifier, height: Dp = 220.dp, width: Dp = 34.dp, enabled: Boolean = true,
) {
    val accent = if (enabled) MaterialTheme.colorScheme.primary else Color.Gray
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valueText ?: "", fontSize = 9.sp, maxLines = 1, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .8f))
        Canvas(
            Modifier.height(height).width(width)
                .pointerInput(range) {
                    fun set(y: Float) {
                        val f = 1f - (y / size.height).coerceIn(0f, 1f)
                        onChange((f * 2f - 1f) * range)
                    }
                    detectDragGestures(onDragStart = { set(it.y) }) { ch, _ -> ch.consume(); set(ch.position.y) }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onChange(0f) }) },
        ) {
            val x = size.width / 2
            val tw = 4.dp.toPx()
            drawLine(track, Offset(x, 0f), Offset(x, size.height), tw, StrokeCap.Round)
            val mid = size.height / 2
            val y = mid - (value / range).coerceIn(-1f, 1f) * mid
            drawLine(accent, Offset(x, mid), Offset(x, y), tw, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = .25f), Offset(x - 8.dp.toPx(), mid), Offset(x + 8.dp.toPx(), mid), 1.dp.toPx())
            drawRoundRect(accent, Offset(x - 11.dp.toPx(), y - 5.dp.toPx()), Size(22.dp.toPx(), 10.dp.toPx()),
                androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
        }
        Text(label, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Clip, textAlign = TextAlign.Center)
    }
}

/** Small toggle button used in the buttons row. */
@Composable
fun ToggleButton(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Text(
        text, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center,
        color = if (on) Color.Black else MaterialTheme.colorScheme.onBackground,
        modifier = modifier
            .background(if (on) accent else Color.Transparent, RoundedCornerShape(8.dp))
            .border(1.dp, if (on) accent else MaterialTheme.colorScheme.onBackground.copy(alpha = .3f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    )
}

/** Label + value + horizontal slider row. */
@Composable
fun SliderRow(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String,
    onChange: (Float) -> Unit, steps: Int = 0, enabled: Boolean = true,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 13.sp)
            Text(valueText, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range, steps = steps, enabled = enabled)
    }
}

@Composable
fun SectionTitle(text: String) {
    Spacer(Modifier.height(10.dp))
    Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp))
}

/** Rounded card grouping related controls; optional on/off switch in the header. */
@Composable
fun Section(title: String, checked: Boolean? = null, onCheck: (Boolean) -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .3f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            if (checked != null) Switch(checked = checked, onCheckedChange = onCheck)
        }
        content()
    }
}

/** Small caption splitting a long Section into sub-groups. */
@Composable
fun SubTitle(text: String) {
    Text(text.uppercase(), fontSize = 11.sp, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .5f),
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

fun fmtHz(f: Float): String = if (f >= 1000f) {
    val k = f / 1000f
    if (k >= 10f || k == k.toInt().toFloat()) "${k.toInt()}K" else "%.1fK".format(k)
} else if (f == f.toInt().toFloat()) "${f.toInt()}" else "%.1f".format(f)

fun fmtDb(v: Float, labels: Int, range: Float = 15f): String? = when (labels) {
    0 -> null
    2 -> "${(v / range * 100).toInt()}%"
    else -> (if (v > 0.05f) "+" else "") + "%.1f".format(v)
}
