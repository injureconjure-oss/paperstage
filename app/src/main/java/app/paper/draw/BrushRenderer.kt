package app.paper.draw

import android.graphics.*
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Brush engine. Textured tools (pencil, charcoal, pen, ballpoint, brush) are rendered as dense
 * stamps with seeded random grain; felt-tip and highlighter are single translucent paths.
 */
object BrushRenderer {
    fun draw(c: Canvas, s: Stroke) {
        if (s.pts.isEmpty()) return
        when (s.tool) {
            Tool.MARKER, Tool.HIGHLIGHTER -> flat(c, s)
            Tool.ERASER -> erase(c, s.pts, s.size)
            else -> stamped(c, s)
        }
    }

    private fun smooth(pts: List<Pt>): List<Pt> {
        if (pts.size < 3) return pts
        return pts.mapIndexed { i, p ->
            if (i == 0 || i == pts.lastIndex) p
            else Pt((pts[i - 1].x + 2 * p.x + pts[i + 1].x) / 4f, (pts[i - 1].y + 2 * p.y + pts[i + 1].y) / 4f, p.p, p.t)
        }
    }

    private fun pressures(pts: List<Pt>): FloatArray {
        val out = FloatArray(pts.size); var prev = 0.6f
        for (i in pts.indices) {
            val raw = pts[i].p
            val target = if (raw >= 0f) raw else if (i == 0) 0.6f else {
                val a = pts[i - 1]; val b = pts[i]
                val v = hypot(b.x - a.x, b.y - a.y) / max(1L, b.t - a.t)
                (1.05f - v / 2.2f).coerceIn(0.3f, 1f)
            }
            prev = prev * 0.8f + target * 0.2f; out[i] = prev
        }
        return out
    }

    private fun stamped(c: Canvas, s: Stroke) {
        val pts = smooth(s.pts); val pr = pressures(pts); val rnd = Random(s.seed)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        if (pts.size == 1) { stamp(c, paint, s, pts[0].x, pts[0].y, pr[0], 0.5f, rnd); return }
        val last = max(1, pts.lastIndex)
        var carry = 0f
        for (i in 0 until pts.lastIndex) {
            val a = pts[i]; val b = pts[i + 1]
            val seg = hypot(b.x - a.x, b.y - a.y)
            if (seg < 0.01f) continue
            var d = carry
            while (d <= seg) {
                val t = d / seg
                val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t
                val p = pr[i] + (pr[i + 1] - pr[i]) * t
                d += stamp(c, paint, s, x, y, p, (i + t) / last, rnd)
            }
            carry = d - seg
        }
    }

    /** Draws one dab and returns the distance to the next dab. */
    private fun stamp(c: Canvas, paint: Paint, s: Stroke, x: Float, y: Float, p: Float, prog: Float, rnd: Random): Float {
        val edge = min(prog, 1f - prog)
        return when (s.tool) {
            Tool.PENCIL -> {
                val r = s.size * (0.26f + 0.2f * p)
                repeat(3) {
                    val ox = (rnd.nextFloat() - .5f) * r * 1.4f; val oy = (rnd.nextFloat() - .5f) * r * 1.4f
                    val rr = r * (0.35f + 0.5f * rnd.nextFloat())
                    paint.color = s.color
                    paint.alpha = (255 * (0.08f + 0.2f * p) * (0.4f + 0.6f * rnd.nextFloat())).toInt().coerceIn(1, 255)
                    c.drawCircle(x + ox, y + oy, rr, paint)
                }
                max(0.6f, r * 0.35f)
            }
            Tool.CHARCOAL -> {
                val r = s.size * 0.5f * (0.6f + 0.4f * p)
                repeat(5) {
                    val ox = (rnd.nextFloat() - .5f) * r * 1.8f; val oy = (rnd.nextFloat() - .5f) * r * 1.8f
                    val rr = r * (0.12f + 0.3f * rnd.nextFloat())
                    paint.color = s.color
                    paint.alpha = (255 * (0.10f + 0.2f * p) * (0.3f + 0.7f * rnd.nextFloat())).toInt().coerceIn(1, 255)
                    c.drawCircle(x + ox, y + oy, rr, paint)
                }
                max(0.8f, r * 0.5f)
            }
            Tool.PEN -> {
                val taper = min(1f, 0.3f + edge * 10f)
                val r = max(0.5f, s.size * (0.35f + 0.9f * p) * taper / 2f)
                paint.color = s.color; paint.alpha = 255
                c.drawCircle(x, y, r, paint)
                max(0.5f, r * 0.3f)
            }
            Tool.BALLPOINT -> {
                val r = max(0.6f, s.size * 0.28f * (0.8f + 0.4f * p))
                if (rnd.nextFloat() > 0.02f) {
                    paint.color = s.color; paint.alpha = (205 + rnd.nextFloat() * 50f).toInt()
                    c.drawCircle(x, y, r, paint)
                }
                max(0.5f, r * 0.5f)
            }
            Tool.BRUSH -> {
                val taper = min(1f, 0.08f + edge * 7f)
                val r = max(0.4f, s.size * (0.15f + 0.9f * p * p) * taper * 0.6f)
                paint.color = s.color; paint.alpha = 255
                c.drawCircle(x, y, r, paint)
                max(0.5f, r * 0.25f)
            }
            else -> 1f
        }
    }

    private fun path(pts: List<Pt>): Path {
        val path = Path(); path.moveTo(pts[0].x, pts[0].y)
        if (pts.size == 1) { path.lineTo(pts[0].x + 0.1f, pts[0].y); return path }
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            path.quadTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
        }
        path.lineTo(pts.last().x, pts.last().y)
        return path
    }

    private fun flat(c: Canvas, s: Stroke) {
        val hl = s.tool == Tool.HIGHLIGHTER
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = s.color
            if (hl) { strokeWidth = s.size * 3.2f; strokeCap = Paint.Cap.SQUARE; alpha = 95; xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) }
            else { strokeWidth = s.size * 1.5f; strokeCap = Paint.Cap.ROUND; alpha = 205 }
        }
        c.drawPath(path(smooth(s.pts)), paint)
    }

    fun erase(c: Canvas, pts: List<Pt>, size: Float) {
        if (pts.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            strokeWidth = size * 2.2f; xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        c.drawPath(path(pts), paint)
    }
}
