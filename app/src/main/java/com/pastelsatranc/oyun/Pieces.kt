package com.pastelsatranc.oyun

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Satranç taşlarını sade, yuvarlak hatlı şekiller olarak çizer (100x100 birimlik tasarım). */
class Pieces {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val r = RectF()

    private var ox = 0f
    private var oy = 0f
    private var k = 1f
    private fun X(v: Float) = ox + v * k
    private fun Y(v: Float) = oy + v * k

    private fun poly(vararg pts: Float) {
        path.reset()
        path.moveTo(X(pts[0]), Y(pts[1]))
        var i = 2
        while (i < pts.size) {
            path.lineTo(X(pts[i]), Y(pts[i + 1]))
            i += 2
        }
        path.close()
    }

    private fun drawShape(c: Canvas) {
        c.drawPath(path, fill)
        c.drawPath(path, line)
    }

    private fun circle(c: Canvas, cx: Float, cy: Float, rad: Float) {
        c.drawCircle(X(cx), Y(cy), rad * k, fill)
        c.drawCircle(X(cx), Y(cy), rad * k, line)
    }

    private fun rrect(c: Canvas, l: Float, t: Float, rr: Float, b: Float, rad: Float) {
        r.set(X(l), Y(t), X(rr), Y(b))
        c.drawRoundRect(r, rad * k, rad * k, fill)
        c.drawRoundRect(r, rad * k, rad * k, line)
    }

    /**
     * Taşı (x, y) sol üst köşeli, size boyutlu kareye çizer.
     * type: 1..6, white: renk. alpha: saydamlık (0..1).
     */
    fun draw(c: Canvas, type: Int, white: Boolean, x: Float, y: Float, size: Float, alpha: Float = 1f) {
        ox = x
        oy = y
        k = size / 100f
        val a = (alpha * 255f).toInt().coerceIn(0, 255)
        fill.color = if (white) Palette.whitePiece else Palette.blackPiece
        fill.alpha = a
        line.color = if (white) Palette.whiteLine else Palette.blackLine
        line.alpha = a
        line.strokeWidth = 3.6f * k

        when (type) {
            P.PAWN -> {
                poly(36f, 52f, 64f, 52f, 70f, 80f, 30f, 80f)
                drawShape(c)
                rrect(c, 33f, 46f, 67f, 55f, 4f)
                circle(c, 50f, 33f, 13f)
            }
            P.ROOK -> {
                poly(31f, 42f, 69f, 42f, 71f, 80f, 29f, 80f)
                drawShape(c)
                poly(
                    25f, 20f, 35f, 20f, 35f, 28f, 45f, 28f, 45f, 20f, 55f, 20f, 55f, 28f,
                    65f, 28f, 65f, 20f, 75f, 20f, 75f, 42f, 25f, 42f
                )
                drawShape(c)
            }
            P.KNIGHT -> {
                poly(
                    30f, 80f, 72f, 80f, 71f, 60f, 68f, 42f, 62f, 28f, 55f, 20f, 52f, 11f,
                    46f, 19f, 38f, 21f, 27f, 33f, 19f, 47f, 23f, 54f, 30f, 55f, 40f, 48f,
                    45f, 49f, 36f, 64f
                )
                drawShape(c)
                fill.color = line.color
                fill.alpha = a
                c.drawCircle(X(44f), Y(31f), 3.2f * k, fill)
                fill.color = if (white) Palette.whitePiece else Palette.blackPiece
                fill.alpha = a
            }
            P.BISHOP -> {
                poly(37f, 58f, 63f, 58f, 68f, 80f, 32f, 80f)
                drawShape(c)
                path.reset()
                r.set(X(35f), Y(22f), X(65f), Y(62f))
                path.addOval(r, Path.Direction.CW)
                drawShape(c)
                circle(c, 50f, 16f, 5.5f)
                c.drawLine(X(50f), Y(33f), X(59f), Y(44f), line)
            }
            P.QUEEN -> {
                poly(
                    33f, 80f, 67f, 80f, 67f, 64f, 79f, 31f, 70f, 51f, 64f, 23f, 57f, 46f,
                    50f, 18f, 43f, 46f, 36f, 23f, 30f, 51f, 21f, 31f, 33f, 64f
                )
                drawShape(c)
                circle(c, 21f, 29f, 4.5f)
                circle(c, 36f, 21f, 4.5f)
                circle(c, 50f, 15f, 4.5f)
                circle(c, 64f, 21f, 4.5f)
                circle(c, 79f, 29f, 4.5f)
            }
            P.KING -> {
                poly(32f, 80f, 68f, 80f, 67f, 62f, 76f, 40f, 61f, 47f, 50f, 33f, 39f, 47f, 24f, 40f, 33f, 62f)
                drawShape(c)
                rrect(c, 46.5f, 8f, 53.5f, 34f, 2f)
                rrect(c, 39f, 15f, 61f, 22f, 2f)
            }
        }
        // Taban
        rrect(c, 24f, 78f, 76f, 89f, 4f)
    }
}
