package com.chesshelper

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

class Arrow(val f: Int, val t: Int, val color: Int)

/** Efek tombol mengecil saat ditekan. */
fun View.pressable() = setOnTouchListener { v, e ->
    val down = e.action == MotionEvent.ACTION_DOWN
    if (down || e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL)
        v.animate().scaleX(if (down) 0.94f else 1f).scaleY(if (down) 0.94f else 1f).setDuration(110).start()
    false
}

class ArrowView(c: Context) : View(c) {
    private var list: List<Arrow> = emptyList()
    private var bx = 0f; private var by = 0f; private var bs = 0f
    private var white = true
    private var widthPx = 20f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    fun setBoard(x: Float, y: Float, s: Float, w: Boolean, widthPx: Float) {
        bx = x; by = y; bs = s; white = w; this.widthPx = widthPx; invalidate()
    }
    var preview = false
    private var progress = 1f
    private var anim: ValueAnimator? = null
    fun setArrows(a: List<Arrow>, play: Boolean = true) {
        anim?.cancel(); list = a; progress = 1f
        if (play) anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 750
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
        invalidate()
    }
    fun clearArrows() { anim?.cancel(); list = emptyList(); invalidate() }
    private fun part(k: Int) = (progress * 1.6f - k * 0.3f).coerceIn(0f, 1f)

    private fun cx(i: Int): Float { val col = if (white) i and 7 else 7 - (i and 7); return bx + (col + 0.5f) * bs / 8 }
    private fun cy(i: Int): Float { val row = if (white) i shr 3 else 7 - (i shr 3); return by + (row + 0.5f) * bs / 8 }

    override fun onDraw(c: Canvas) {
        if (bs <= 0f) return
        // koreksi kalau jendela overlay tidak mulai tepat di pojok layar (notch / status bar)
        val loc = IntArray(2); getLocationOnScreen(loc)
        if (!preview) c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        val sq = bs / 8
        if (preview) {
            paint.style = Paint.Style.FILL
            for (i in 0 until 64) {
                paint.color = if (((i and 7) + (i shr 3)) % 2 == 0) 0xFFE7EDD8.toInt() else 0xFF5E8A6E.toInt()
                val x = bx + (i and 7) * sq; val y = by + (i shr 3) * sq
                c.drawRect(x, y, x + sq, y + sq, paint)
            }
            paint.color = Color.BLACK; paint.textSize = sq * 0.8f; paint.textAlign = Paint.Align.CENTER
            for ((i, g) in listOf(52 to "♙", 51 to "♙", 62 to "♘")) c.drawText(g, cx(i), cy(i) + sq * 0.28f, paint)
        }
        // alternatif digambar dulu, langkah terbaik paling atas
        for (k in list.indices.reversed()) drawArrow(c, list[k], minOf(widthPx, sq * 0.22f) * floatArrayOf(1f, 0.75f, 0.6f)[k], 1f - Math.pow(1.0 - part(k), 3.0).toFloat())
        list.forEachIndexed { k, a ->
            if (part(k) < 0.8f) return@forEachIndexed
            val q = (part(k) - 0.8f) * 5f
            val pop = q + 0.35f * Math.sin(q * Math.PI).toFloat()
            val x = cx(a.t) + sq * (if (k == 1) -0.3f else 0.3f)
            val y = cy(a.t) + sq * (if (k == 2) 0.3f else -0.3f)
            paint.style = Paint.Style.FILL; paint.color = Color.WHITE
            c.drawCircle(x, y, sq * 0.18f * pop, paint)
            paint.color = a.color
            c.drawCircle(x, y, sq * 0.15f * pop, paint)
            paint.color = Color.BLACK; paint.textSize = sq * 0.22f * pop
            paint.textAlign = Paint.Align.CENTER; paint.typeface = Typeface.DEFAULT_BOLD
            c.drawText("${k + 1}", x, y + sq * 0.08f, paint)
        }
    }

    private fun drawArrow(c: Canvas, a: Arrow, w: Float, t: Float) {
        if (t <= 0f) return
        val x1 = cx(a.f); val y1 = cy(a.f); val x2 = cx(a.t); val y2 = cy(a.t)
        val df = Math.abs((a.f and 7) - (a.t and 7)); val dr = Math.abs((a.f shr 3) - (a.t shr 3))
        // kuda digambar bentuk L, kaki panjang dulu
        val knight = df * dr == 2
        val vertical = Math.abs(y2 - y1) > Math.abs(x2 - x1)
        val mx = if (knight) (if (vertical) x1 else x2) else x1
        val my = if (knight) (if (vertical) y2 else y1) else y1
        val full = Path().apply { moveTo(x1, y1); if (knight) lineTo(mx, my); lineTo(x2, y2) }
        val pm = PathMeasure(full, false)
        if (pm.length < 1f) return
        val h = w * 2.2f
        val d = pm.length * t
        val pos = FloatArray(2); val tan = FloatArray(2)
        pm.getPosTan(d, pos, tan)
        val line = Path(); pm.getSegment(0f, maxOf(0f, d - h * 0.85f), line, true)
        val px = pos[0]; val py = pos[1]; val ux = tan[0]; val uy = tan[1]
        val tip = Path().apply {
            moveTo(px, py)
            lineTo(px - ux * h - uy * h * 0.65f, py - uy * h + ux * h * 0.65f)
            lineTo(px - ux * h + uy * h * 0.65f, py - uy * h - ux * h * 0.65f)
            close()
        }
        // satu layer transparan supaya sambungan garis dan kepala tidak belang
        val layer = c.saveLayerAlpha(null, 220)
        paint.color = Color.WHITE; paint.style = Paint.Style.STROKE
        paint.strokeWidth = w + 6f; c.drawPath(line, paint)
        paint.strokeWidth = 6f; c.drawPath(tip, paint)
        paint.color = a.color
        paint.strokeWidth = w; c.drawPath(line, paint)
        paint.style = Paint.Style.FILL; c.drawPath(tip, paint)
        c.restoreToCount(layer)
    }
}
