package com.chesshelper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

class Arrow(val f: Int, val t: Int, val color: Int)

class ArrowView(c: Context) : View(c) {
    private var list: List<Arrow> = emptyList()
    private var bx = 0f; private var by = 0f; private var bs = 0f
    private var white = true
    private var widthPx = 20f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun setBoard(x: Float, y: Float, s: Float, w: Boolean, widthPx: Float) {
        bx = x; by = y; bs = s; white = w; this.widthPx = widthPx; invalidate()
    }
    fun setArrows(a: List<Arrow>) { list = a; invalidate() }
    fun clearArrows() { list = emptyList(); invalidate() }

    private fun cx(i: Int): Float { val col = if (white) i and 7 else 7 - (i and 7); return bx + (col + 0.5f) * bs / 8 }
    private fun cy(i: Int): Float { val row = if (white) i shr 3 else 7 - (i shr 3); return by + (row + 0.5f) * bs / 8 }

    override fun onDraw(c: Canvas) {
        if (bs <= 0f) return
        for (a in list) {
            val x1 = cx(a.f); val y1 = cy(a.f); val x2 = cx(a.t); val y2 = cy(a.t)
            val dx = x2 - x1; val dy = y2 - y1
            val len = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (len < 1f) continue
            val ux = dx / len; val uy = dy / len
            val head = widthPx * 2.4f
            paint.color = a.color; paint.alpha = 210
            paint.style = Paint.Style.STROKE; paint.strokeWidth = widthPx
            c.drawLine(x1, y1, x2 - ux * head * 0.8f, y2 - uy * head * 0.8f, paint)
            paint.style = Paint.Style.FILL
            val p = Path()
            p.moveTo(x2, y2)
            p.lineTo(x2 - ux * head + -uy * head * 0.6f, y2 - uy * head + ux * head * 0.6f)
            p.lineTo(x2 - ux * head - -uy * head * 0.6f, y2 - uy * head - ux * head * 0.6f)
            p.close()
            c.drawPath(p, paint)
        }
    }
}
