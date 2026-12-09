package com.powereq.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.powereq.app.data.EqSettings
import com.powereq.app.data.Limits
import com.powereq.app.dsp.Curve
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

private const val GRAPH_DB = 15.0 // the original graph spans +-15 dB

private fun xOf(f: Double, w: Float) = ((ln(f / Curve.F_MIN) / ln(Curve.F_MAX / Curve.F_MIN)) * w).toFloat()
private fun fOf(x: Float, w: Float) = Curve.F_MIN * exp(ln(Curve.F_MAX / Curve.F_MIN) * (x / w).coerceIn(0f, 1f))

@Composable
fun ResponseGraph(
    s: EqSettings,
    spectrum: FloatArray,
    selected: Int,
    onSelect: (Int) -> Unit,
    onMoveBand: (index: Int, freq: Int, gainDb: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val second = MaterialTheme.colorScheme.secondary
    val text = MaterialTheme.colorScheme.onBackground
    val freqs = remember { Curve.logFreqs(220) }
    val total = remember(s) { Curve.displayDb(s, freqs) }
    val perBand = remember(s) {
        if (!s.current.parametric || !s.eqEnabled) emptyList()
        else s.current.bands.map { b -> val e = Curve.eval(b); DoubleArray(freqs.size) { e.db(freqs[it]) } }
    }
    val st by rememberUpdatedState(s)
    val sel by rememberUpdatedState(selected)

    Canvas(
        modifier
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val cur = st
                    if (!cur.current.parametric) return@detectTapGestures
                    val idx = nearest(cur, p, size.width.toFloat(), size.height.toFloat())
                    onSelect(idx)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { p ->
                    val cur = st
                    if (cur.current.parametric) onSelect(nearest(cur, p, size.width.toFloat(), size.height.toFloat()))
                }) { ch, _ ->
                    val cur = st
                    val i = sel
                    if (!cur.current.parametric || i !in cur.current.bands.indices) return@detectDragGestures
                    ch.consume()
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    val f = fOf(ch.position.x, w).roundToInt().coerceIn(Limits.FREQ_MIN, Limits.FREQ_MAX)
                    val g = (((h / 2 - ch.position.y) / (h / 2)) * GRAPH_DB).toFloat().coerceIn(-Limits.GAIN_DB, Limits.GAIN_DB)
                    onMoveBand(i, f, (g * 10).roundToInt() / 10f)
                }
            },
    ) {
        val w = size.width; val h = size.height
        val mid = h / 2
        fun y(db: Double) = (mid - (db / GRAPH_DB) * mid).toFloat().coerceIn(0f, h)

        // spectrum
        if (spectrum.isNotEmpty() && s.visualizer) {
            val bw = w / spectrum.size
            spectrum.forEachIndexed { i, v ->
                if (v > 0f) drawRect(accent.copy(alpha = .16f), Offset(i * bw + 1, h - v * h), androidx.compose.ui.geometry.Size(bw - 2, v * h))
            }
        }
        // grid
        val grid = text.copy(alpha = .12f)
        for (db in -15..15 step 5) drawLine(if (db == 0) text.copy(alpha = .3f) else grid, Offset(0f, y(db.toDouble())), Offset(w, y(db.toDouble())), 1f)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.argb(140, 230, 235, 240); textSize = 9.dp.toPx(); isAntiAlias = true }
        for (f in listOf(30.0, 60.0, 100.0, 250.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0)) {
            val x = xOf(f, w)
            drawLine(grid, Offset(x, 0f), Offset(x, h), 1f)
            drawContext.canvas.nativeCanvas.drawText(fmtHz(f.toFloat()), x + 2, h - 3, paint)
        }
        for (db in listOf(-10, 0, 10)) drawContext.canvas.nativeCanvas.drawText("${if (db > 0) "+" else ""}$db", 2f, y(db.toDouble()) - 2, paint)

        // individual parametric bands
        perBand.forEachIndexed { bi, arr ->
            val p = Path()
            arr.forEachIndexed { i, v -> val px = xOf(freqs[i], w); val py = y(v); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }
            drawPath(p, (if (bi == selected) second else text).copy(alpha = if (bi == selected) .8f else .25f), style = Stroke(1.5.dp.toPx()))
        }
        // total curve
        val path = Path(); val fill = Path()
        total.forEachIndexed { i, v ->
            val px = xOf(freqs[i], w); val py = y(if (s.enabled) v else 0.0)
            if (i == 0) { path.moveTo(px, py); fill.moveTo(px, mid); fill.lineTo(px, py) } else { path.lineTo(px, py); fill.lineTo(px, py) }
        }
        fill.lineTo(w, mid); fill.close()
        drawPath(fill, accent.copy(alpha = .12f))
        drawPath(path, if (s.enabled) accent else Color.Gray, style = Stroke(2.5.dp.toPx()))

        // band handles
        if (s.current.parametric) {
            s.current.bands.forEachIndexed { i, b ->
                val px = xOf(b.freq.toDouble(), w)
                val py = y(b.gainDb.toDouble())
                val c = if (i == selected) second else accent
                drawCircle(c, if (i == selected) 9.dp.toPx() else 6.dp.toPx(), Offset(px, py))
                drawContext.canvas.nativeCanvas.drawText("${i + 1}", px - 3.dp.toPx(), py - 11.dp.toPx(), paint)
            }
        } else if (s.eqEnabled) {
            s.graphicFreqs().forEach { f ->
                val i = freqs.indexOfFirst { it >= f }.coerceAtLeast(0)
                drawCircle(accent, 3.dp.toPx(), Offset(xOf(f.toDouble(), w), y(total[i])))
            }
        }
    }
}

private fun nearest(s: EqSettings, p: Offset, w: Float, h: Float): Int {
    var best = -1; var bd = Float.MAX_VALUE
    s.current.bands.forEachIndexed { i, b ->
        val dx = xOf(b.freq.toDouble(), w) - p.x
        val dy = (h / 2 - (b.gainDb / GRAPH_DB.toFloat()) * h / 2) - p.y
        val d = dx * dx + dy * dy
        if (d < bd) { bd = d; best = i }
    }
    return best
}
