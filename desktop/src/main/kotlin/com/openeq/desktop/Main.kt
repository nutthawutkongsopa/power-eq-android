package com.openeq.desktop

import com.openeq.app.data.BuiltInPresets
import com.openeq.app.data.EqBand
import com.openeq.app.data.EqSettings
import com.openeq.app.data.GraphicLayout
import com.openeq.app.data.Limits
import com.openeq.app.data.Preset
import com.openeq.app.data.PresetKind
import com.openeq.app.dsp.Curve
import com.openeq.app.dsp.FilterType
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.geom.Arc2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JFrame
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

private val BG = Color(0x07090B)
private val SURFACE = Color(0x101418)
private val TRACK = Color(0x1A2026)
private val ACCENT = Color(0x22C3E6)
private val SECOND = Color(0xFF8A3D)
private val TEXT = Color(0xE8ECEF)
private val DIM = Color(0x8A949C)

/** Desktop preview of Open EQ: same curves, presets and controls as the Android app's main screen. */
class EqPanel : JPanel() {
    var s = EqSettings()
    private val presets: List<Preset> = BuiltInPresets.all()
    private var presetScroll = 0
    private var selectedBand = 0
    private val hits = ArrayList<Pair<Rectangle, (MouseEvent) -> Unit>>()
    private var drag: ((MouseEvent) -> Unit)? = null

    private val sideW = 250
    private val graphTop = 70
    private val graphH = 250

    init {
        preferredSize = Dimension(1120, 760)
        background = BG
        val m = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                drag = null
                for ((r, f) in hits.reversed()) if (r.contains(e.point)) { f(e); break }
                if (drag == null) graphPress(e)
                repaint()
            }
            override fun mouseDragged(e: MouseEvent) { drag?.invoke(e); repaint() }
            override fun mouseReleased(e: MouseEvent) { drag = null }
            override fun mouseWheelMoved(e: MouseWheelEvent) {
                if (e.x < sideW) { presetScroll = (presetScroll + e.wheelRotation).coerceIn(0, (presets.size - 10).coerceAtLeast(0)); repaint() }
            }
        }
        addMouseListener(m); addMouseMotionListener(m); addMouseWheelListener(m)
    }

    private fun edit(t: (Preset) -> Preset) { s = s.copy(current = t(s.current), modified = true) }

    private fun setGraphicGain(i: Int, g: Float) = edit { p ->
        val layout = s.graphicFreqs()
        val gains = GraphicLayout.gainsOn(p, layout).toMutableList()
        gains[i] = ((g * 10).roundToInt() / 10f).coerceIn(-Limits.GAIN_DB, Limits.GAIN_DB)
        p.copy(parametric = false, graphicFreqs = layout, graphicGains = gains)
    }

    private fun toggleMode() {
        val layout = s.graphicFreqs()
        if (s.current.parametric) {
            val c = Curve.curveDb(s.copy(toneEnabled = false), layout.map { it.toDouble() }.toDoubleArray(), 0)
            edit { it.copy(parametric = false, graphicFreqs = layout, graphicGains = c.map { v -> v.toFloat().coerceIn(-15f, 15f) }, bands = emptyList()) }
        } else {
            val q = GraphicLayout.qFor(layout); val g = GraphicLayout.gainsOn(s.current, layout)
            edit { p -> p.copy(parametric = true, bands = layout.mapIndexed { i, f -> EqBand(FilterType.PEAKING, f.roundToInt(), q, g[i]) }) }
        }
    }

    // ---------- geometry of the graph ----------
    private fun gx(f: Double, x0: Int, w: Int) = x0 + (ln(f / Curve.F_MIN) / ln(Curve.F_MAX / Curve.F_MIN) * w).toFloat()
    private fun gy(db: Double, y0: Int, h: Int) = (y0 + h / 2f - (db / 15.0 * h / 2).toFloat()).coerceIn(y0.toFloat(), (y0 + h).toFloat())
    private fun graphRect() = Rectangle(sideW + 16, graphTop, width - sideW - 32, graphH)

    private fun graphPress(e: MouseEvent) {
        val r = graphRect()
        if (!r.contains(e.point) || !s.current.parametric || s.current.bands.isEmpty()) return
        selectedBand = s.current.bands.indices.minByOrNull { i ->
            val b = s.current.bands[i]
            val dx = gx(b.freq.toDouble(), r.x, r.width) - e.x; val dy = gy(b.gainDb.toDouble(), r.y, r.height) - e.y
            dx * dx + dy * dy
        } ?: 0
        drag = { ev ->
            val f = (Curve.F_MIN * exp(ln(Curve.F_MAX / Curve.F_MIN) * ((ev.x - r.x).toDouble() / r.width).coerceIn(0.0, 1.0))).roundToInt()
            val g = (((r.y + r.height / 2.0 - ev.y) / (r.height / 2.0)) * 15).toFloat().coerceIn(-15f, 15f)
            val i = selectedBand
            edit { p -> p.copy(bands = p.bands.mapIndexed { j, b -> if (j == i) b.copy(freq = f, gainDb = (g * 10).roundToInt() / 10f) else b }) }
        }
    }

    override fun paintComponent(g0: Graphics) {
        super.paintComponent(g0)
        val g = g0 as Graphics2D
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        hits.clear()
        drawSidebar(g)
        drawTopBar(g)
        drawGraph(g)
        val y = graphTop + graphH + 20
        drawKnobs(g, y)
        drawToggles(g, y + 130)
        if (s.current.parametric) drawParametric(g, y + 180) else drawSliders(g, y + 180)
    }

    private fun text(g: Graphics2D, t: String, x: Float, y: Float, size: Float, c: Color = TEXT, bold: Boolean = false) {
        g.font = Font(Font.SANS_SERIF, if (bold) Font.BOLD else Font.PLAIN, 1).deriveFont(size)
        g.color = c; g.drawString(t, x, y)
    }

    private fun centered(g: Graphics2D, t: String, cx: Float, y: Float, size: Float, c: Color = TEXT) {
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 1).deriveFont(size)
        g.color = c; g.drawString(t, cx - g.fontMetrics.stringWidth(t) / 2f, y)
    }

    private fun drawSidebar(g: Graphics2D) {
        g.color = SURFACE; g.fillRect(0, 0, sideW, height)
        text(g, "Presets", 16f, 34f, 18f, bold = true)
        var y = 56
        val rowH = 44
        val visible = presets.drop(presetScroll)
        for (p in visible) {
            if (y + rowH > height) break
            val active = p.id == s.presetId
            val r = Rectangle(0, y, sideW, rowH)
            if (active) { g.color = TRACK; g.fill(r) }
            text(g, p.name, 16f, y + 20f, 14f, if (active) ACCENT else TEXT, active)
            text(g, (if (p.kind == PresetKind.BUILT_IN) "Built-in" else "User") + " · " + if (p.parametric) "Parametric" else "Graphic", 16f, y + 37f, 11f, DIM)
            hits += r to { _ -> s = s.copy(presetId = p.id, current = p, modified = false); selectedBand = 0 }
            y += rowH
        }
    }

    private fun drawTopBar(g: Graphics2D) {
        val x = sideW + 16
        val power = Rectangle(x, 14, 40, 40)
        g.color = if (s.enabled) ACCENT else DIM
        g.stroke = BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Arc2D.Float(x + 6f, 20f, 28f, 28f, 120f, 300f, Arc2D.OPEN))
        g.drawLine(x + 20, 16, x + 20, 32)
        hits += power to { _ -> s = s.copy(enabled = !s.enabled) }
        text(g, s.current.name + if (s.modified) " *" else "", x + 56f, 34f, 22f, bold = true)
        val mode = if (s.current.parametric) "Parametric · ${s.current.bands.size} bands" else "Graphic · ${s.graphicFreqs().size} bands"
        text(g, "$mode · Desktop preview of the Android app", x + 56f, 54f, 12f, DIM)
    }

    private fun drawGraph(g: Graphics2D) {
        val r = graphRect()
        g.color = BG; g.fill(r)
        g.stroke = BasicStroke(1f)
        for (db in -15..15 step 5) {
            g.color = if (db == 0) Color(255, 255, 255, 80) else Color(255, 255, 255, 28)
            val y = gy(db.toDouble(), r.y, r.height).toInt()
            g.drawLine(r.x, y, r.x + r.width, y)
            if (db % 10 == 0) text(g, (if (db > 0) "+" else "") + db, r.x + 3f, y - 3f, 10f, DIM)
        }
        for (f in listOf(30.0, 60.0, 100.0, 250.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0)) {
            val x = gx(f, r.x, r.width).toInt()
            g.color = Color(255, 255, 255, 28); g.drawLine(x, r.y, x, r.y + r.height)
            text(g, hz(f.toFloat()), x + 3f, r.y + r.height - 4f, 10f, DIM)
        }
        val freqs = Curve.logFreqs(300)
        if (s.current.parametric && s.eqEnabled) {
            s.current.bands.forEachIndexed { bi, b ->
                val e = Curve.eval(b)
                val p = Path2D.Float()
                freqs.forEachIndexed { i, f -> val px = gx(f, r.x, r.width); val py = gy(e.db(f), r.y, r.height); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }
                g.color = if (bi == selectedBand) Color(255, 138, 61, 200) else Color(232, 236, 239, 60)
                g.stroke = BasicStroke(1.5f); g.draw(p)
            }
        }
        val total = Curve.displayDb(s, freqs)
        val path = Path2D.Float(); val fill = Path2D.Float()
        val mid = r.y + r.height / 2f
        freqs.forEachIndexed { i, f ->
            val px = gx(f, r.x, r.width); val py = gy(if (s.enabled) total[i] else 0.0, r.y, r.height)
            if (i == 0) { path.moveTo(px, py); fill.moveTo(px, mid); fill.lineTo(px, py) } else { path.lineTo(px, py); fill.lineTo(px, py) }
        }
        fill.lineTo((r.x + r.width).toFloat(), mid); fill.closePath()
        g.color = Color(34, 195, 230, 34); g.fill(fill)
        g.color = if (s.enabled) ACCENT else DIM
        g.stroke = BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.draw(path)
        if (s.current.parametric) {
            s.current.bands.forEachIndexed { i, b ->
                val px = gx(b.freq.toDouble(), r.x, r.width); val py = gy(b.gainDb.toDouble(), r.y, r.height)
                val rad = if (i == selectedBand) 9f else 6f
                g.color = if (i == selectedBand) SECOND else ACCENT
                g.fillOval((px - rad).toInt(), (py - rad).toInt(), (rad * 2).toInt(), (rad * 2).toInt())
                text(g, "${i + 1}", px - 4, py - 12, 11f)
            }
        } else if (s.eqEnabled) {
            g.color = ACCENT
            s.graphicFreqs().forEach { f ->
                val i = freqs.indexOfFirst { it >= f }.coerceAtLeast(0)
                val px = gx(f.toDouble(), r.x, r.width); val py = gy(total[i], r.y, r.height)
                g.fillOval((px - 3.5f).toInt(), (py - 3.5f).toInt(), 7, 7)
            }
        }
    }

    private fun knob(g: Graphics2D, cx: Int, cy: Int, label: String, value: Float, min: Float, max: Float, vt: String, enabled: Boolean, onChange: (Float) -> Unit) {
        val rad = 38
        g.stroke = BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.color = TRACK; g.draw(Arc2D.Float((cx - rad).toFloat(), (cy - rad).toFloat(), rad * 2f, rad * 2f, 225f, -270f, Arc2D.OPEN))
        val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
        g.color = if (enabled) ACCENT else DIM
        g.draw(Arc2D.Float((cx - rad).toFloat(), (cy - rad).toFloat(), rad * 2f, rad * 2f, 225f, -270f * frac, Arc2D.OPEN))
        g.color = Color(0x1C2228); g.fillOval(cx - rad + 10, cy - rad + 10, (rad - 10) * 2, (rad - 10) * 2)
        val ang = Math.toRadians((135 + 270 * frac).toDouble())
        g.color = if (enabled) ACCENT else DIM; g.stroke = BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawLine((cx + 8 * cos(ang)).toInt(), (cy + 8 * sin(ang)).toInt(), (cx + 22 * cos(ang)).toInt(), (cy + 22 * sin(ang)).toInt())
        centered(g, vt, cx.toFloat(), cy + rad + 20f, 13f)
        centered(g, label, cx.toFloat(), cy + rad + 36f, 11f, DIM)
        val area = Rectangle(cx - rad, cy - rad, rad * 2, rad * 2)
        hits += area to { e ->
            val startY = e.y; val startV = value
            drag = { ev -> onChange((startV + (startY - ev.y) / 200f * (max - min)).coerceIn(min, max)) }
        }
    }

    private fun drawKnobs(g: Graphics2D, y: Int) {
        val x0 = sideW + 16; val w = width - sideW - 32
        val cy = y + 44
        knob(g, x0 + w / 6, cy, "Bass", s.current.bassDb, 0f, Limits.BASS_MAX_DB, "%.1f dB".format(s.current.bassDb), s.toneEnabled) { v -> edit { it.copy(bassDb = v) } }
        knob(g, x0 + w / 2, cy, "Treble", s.current.trebleDb, 0f, Limits.TREBLE_MAX_DB, "%.1f dB".format(s.current.trebleDb), s.toneEnabled) { v -> edit { it.copy(trebleDb = v) } }
        knob(g, x0 + w * 5 / 6, cy, "Preamp", s.current.preampDb, -15f, 15f, "%+.1f dB".format(s.current.preampDb), true) { v -> edit { it.copy(preampDb = v) } }
    }

    private fun toggle(g: Graphics2D, x: Int, y: Int, label: String, on: Boolean, onClick: () -> Unit): Int {
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 13)
        val w = g.fontMetrics.stringWidth(label) + 24
        val r = Rectangle(x, y, w, 30)
        if (on) { g.color = ACCENT; g.fillRoundRect(r.x, r.y, r.width, r.height, 12, 12) }
        g.color = if (on) ACCENT else Color(255, 255, 255, 80); g.stroke = BasicStroke(1f)
        g.drawRoundRect(r.x, r.y, r.width, r.height, 12, 12)
        text(g, label, x + 12f, y + 20f, 13f, if (on) Color.BLACK else TEXT)
        hits += r to { _ -> onClick() }
        return x + w + 8
    }

    private fun drawToggles(g: Graphics2D, y: Int) {
        var x = sideW + 16
        x = toggle(g, x, y, "Equ", s.eqEnabled) { s = s.copy(eqEnabled = !s.eqEnabled) }
        x = toggle(g, x, y, "Tone", s.toneEnabled) { s = s.copy(toneEnabled = !s.toneEnabled) }
        x = toggle(g, x, y, "Limit", s.limiterEnabled) { s = s.copy(limiterEnabled = !s.limiterEnabled) }
        x = toggle(g, x, y, "Compr", s.compressorEnabled) { s = s.copy(compressorEnabled = !s.compressorEnabled) }
        x = toggle(g, x, y, if (s.current.parametric) "Parametric" else "Graphic", s.current.parametric) { toggleMode() }
        x += 16
        for ((i, n) in Limits.GRAPHIC_BAND_COUNTS.withIndex()) {
            if (n !in listOf(5, 10, 15, 31)) continue
            x = toggle(g, x, y, Limits.GRAPHIC_BAND_LABELS[i], !s.current.parametric && s.graphicBandCount == n) { s = s.copy(graphicBandCount = n) }
        }
    }

    private fun drawSliders(g: Graphics2D, y: Int) {
        val layout = s.graphicFreqs()
        val gains = GraphicLayout.gainsOn(s.current, layout)
        val x0 = sideW + 16; val w = width - sideW - 32
        val h = (height - y - 50).coerceAtLeast(120)
        val step = w.toFloat() / layout.size
        layout.forEachIndexed { i, f ->
            val cx = (x0 + step * (i + 0.5f)).toInt()
            val top = y + 18; val mid = top + h / 2
            g.stroke = BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.color = TRACK; g.drawLine(cx, top, cx, top + h)
            val ky = (mid - gains[i] / 15f * h / 2).toInt()
            g.color = if (s.eqEnabled) ACCENT else DIM
            g.drawLine(cx, mid, cx, ky)
            g.fillRoundRect(cx - 11, ky - 5, 22, 10, 6, 6)
            centered(g, (if (gains[i] > 0.05f) "+" else "") + "%.1f".format(gains[i]), cx.toFloat(), y + 10f, 10f)
            centered(g, hz(f), cx.toFloat(), top + h + 18f, 11f, DIM)
            val r = Rectangle((cx - step / 2).toInt(), top - 6, step.toInt(), h + 12)
            hits += r to { e ->
                val set: (MouseEvent) -> Unit = { ev -> setGraphicGain(i, ((mid - ev.y).toFloat() / (h / 2f)) * 15f) }
                set(e); drag = set
            }
        }
    }

    private fun drawParametric(g: Graphics2D, y: Int) {
        var x = sideW + 16
        s.current.bands.forEachIndexed { i, b -> x = toggle(g, x, y, "${i + 1}: ${hz(b.freq.toFloat())}", i == selectedBand) { selectedBand = i } }
        if (s.current.bands.size < Limits.MAX_PARAM_BANDS) toggle(g, x, y, "+ Add band", false) {
            edit { it.copy(bands = it.bands + EqBand(freq = 1000)) }; selectedBand = s.current.bands.size - 1
        }
        val b = s.current.bands.getOrNull(selectedBand) ?: return
        val names = listOf("Low Pass", "High Pass", "Band Pass", "Peaking Band", "Low Shelf", "High Shelf", "Band Pass (APO)")
        val bx = sideW + 16; var by = y + 50
        g.color = SURFACE; g.fillRoundRect(bx, by, width - sideW - 32, 150, 16, 16)
        text(g, "Band ${selectedBand + 1}", bx + 14f, by + 26f, 15f, bold = true)
        var tx = bx + 110
        tx = toggle(g, tx, by + 8, "Type: ${names[b.type]}", false) { edit { p -> p.copy(bands = p.bands.mapIndexed { j, x2 -> if (j == selectedBand) x2.copy(type = (x2.type + 1) % FilterType.COUNT) else x2 }) } }
        toggle(g, tx, by + 8, "Delete", false) {
            edit { p -> p.copy(bands = p.bands.filterIndexed { j, _ -> j != selectedBand }) }; selectedBand = (selectedBand - 1).coerceAtLeast(0)
        }
        by += 64
        text(g, "Frequency ${b.freq} Hz    Gain %+.1f dB    Q %.2f    Channels ${listOf("L+R", "L", "R")[b.channels]}".format(b.gainDb, b.q), bx + 14f, by.toFloat(), 14f)
        text(g, "Drag the band's point on the graph to change its frequency and gain.", bx + 14f, by + 26f, 12f, DIM)
    }
}

private fun hz(f: Float): String = if (f >= 1000f) {
    val k = f / 1000f
    if (k >= 10f || abs(k - k.roundToInt()) < 0.01f) "${k.roundToInt()}K" else "%.1fK".format(k)
} else "${f.roundToInt()}"

fun main(args: Array<String>) {
    val shotIdx = args.indexOf("--screenshot")
    val shot = if (shotIdx >= 0) args.getOrNull(shotIdx + 1) else null
    SwingUtilities.invokeLater {
        val panel = EqPanel()
        val frame = JFrame("Open EQ — desktop preview")
        frame.defaultCloseOperation = JFrame.EXIT_ON_CLOSE
        frame.contentPane.add(panel)
        if (shot != null) {
            // Don't steal focus from whatever the person is doing.
            frame.isAutoRequestFocus = false
            frame.focusableWindowState = false
        }
        frame.pack()
        frame.setLocationRelativeTo(null)
        frame.isVisible = true
        if (shot != null) {
            var frames = 0
            val timer = Timer(16, null)
            timer.addActionListener {
                panel.repaint()
                frames++
                if (frames >= 120) {
                    timer.stop()
                    val img = BufferedImage(panel.width.coerceAtLeast(1), panel.height.coerceAtLeast(1), BufferedImage.TYPE_INT_RGB)
                    val g = img.createGraphics()
                    panel.paint(g)
                    g.dispose()
                    val out = File(shot)
                    out.absoluteFile.parentFile?.mkdirs()
                    ImageIO.write(img, "png", out)
                    frame.dispose()
                    System.exit(0)
                }
            }
            timer.start()
        }
    }
}
