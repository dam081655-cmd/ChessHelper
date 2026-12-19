package com.chesshelper

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator

/** Campur dua warna ARGB. f = 0 -> a, f = 1 -> b. */
fun mixColor(a: Int, b: Int, f: Float): Int {
    val g = f.coerceIn(0f, 1f)
    fun ch(x: Int, y: Int) = (x + (y - x) * g).toInt().coerceIn(0, 255)
    return Color.argb(
        ch(Color.alpha(a), Color.alpha(b)), ch(Color.red(a), Color.red(b)),
        ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b))
    )
}

/**
 * Latar menu overlay: papan catur tipis, koordinat (angka rank di kiri, huruf file di bawah),
 * penanda koordinat yang berjalan, dan garis tepi dengan cahaya yang berputar.
 * Animasi hanya jalan selama menu terlihat (hemat baterai) dan dibatasi sekitar 30 fps.
 */
class PanelBackground(c: Context) : View(c) {
    private val d = c.resources.displayMetrics.density
    /** Lebar lajur koordinat di kiri. Isi menu harus diberi padding kiri sebesar ini. */
    val gutter = 24f * d
    private val footer = 14f * d
    private val corner = 20f * d
    private val accent = 0xFF52E08A.toInt()
    private val muted = 0xFF6F877B.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; textSize = 10.5f * d
    }
    private val rect = RectF()
    private val clip = Path()
    private val spin = Matrix()
    private var sweep: SweepGradient? = null
    private var base: LinearGradient? = null
    private var t = 0f
    private var anim: ValueAnimator? = null
    private var lastTick = 0L
    private val files = "abcdefgh"

    /** Dipanggil tiap frame animasi (0..1), dipakai tombol Saran untuk ikut berdenyut. */
    var onTick: ((Float) -> Unit)? = null

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        base = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xF4132019.toInt(), 0xF40A130F.toInt(), Shader.TileMode.CLAMP)
        val clear = 0x0052E08A
        sweep = SweepGradient(
            w / 2f, h / 2f,
            intArrayOf(clear, clear, 0xCC52E08A.toInt(), 0xFFC8FFDD.toInt(), clear),
            floatArrayOf(0f, 0.5f, 0.82f, 0.92f, 1f)
        )
    }

    private fun start() {
        if (anim != null) return
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 5200; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                if (now - lastTick < 33) return@addUpdateListener
                lastTick = now
                t = it.animatedValue as Float
                onTick?.invoke(t)
                invalidate()
            }
            start()
        }
    }

    private fun stop() { anim?.cancel(); anim = null }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (isShown) start() }
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown) start() else stop()
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val stroke = 2f * d
        rect.set(stroke / 2, stroke / 2, w - stroke / 2, h - stroke / 2)
        val r = corner - stroke / 2

        // dasar gelap
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.FILL
        paint.shader = base
        cv.drawRoundRect(rect, r, r, paint)
        paint.shader = null

        val boardH = h - footer
        val rowH = boardH / 8f
        val colW = (w - gutter) / 8f
        val save = cv.save()
        clip.reset(); clip.addRoundRect(rect, r, r, Path.Direction.CW); cv.clipPath(clip)

        // kotak-kotak papan tipis
        paint.style = Paint.Style.FILL; paint.color = 0x0AFFFFFF
        for (row in 0 until 8) for (col in 0 until 8) if ((row + col) % 2 == 0)
            cv.drawRect(gutter + col * colW, row * rowH, gutter + (col + 1) * colW, (row + 1) * rowH, paint)

        // lajur koordinat kiri dan bawah
        paint.color = 0x55000000
        cv.drawRect(0f, 0f, gutter, h, paint)
        cv.drawRect(gutter, boardH, w, h, paint)
        paint.color = 0x2252E08A; paint.strokeWidth = d; paint.style = Paint.Style.STROKE
        cv.drawLine(gutter, 0f, gutter, h, paint)
        cv.drawLine(gutter, boardH, w, boardH, paint)
        paint.style = Paint.Style.FILL

        // penanda berjalan: rank turun dari 8 ke 1, huruf file bergeser dari a ke h
        val scanY = t * boardH
        val scanX = gutter + ((t * 1.0f + 0.35f) % 1f) * (w - gutter)
        val fm = txt.fontMetrics
        val off = -(fm.ascent + fm.descent) / 2f
        for (row in 0 until 8) {
            val cy = rowH * (row + 0.5f)
            val a = (1f - Math.abs(cy - scanY) / (rowH * 1.4f)).coerceIn(0f, 1f)
            if (a > 0f) {
                paint.color = Color.argb((46 * a).toInt(), 82, 224, 138)
                cv.drawRect(0f, row * rowH, gutter, (row + 1) * rowH, paint)
            }
            txt.color = mixColor(muted, accent, a)
            cv.drawText((8 - row).toString(), gutter / 2f, cy + off, txt)
        }
        for (col in 0 until 8) {
            val cx = gutter + colW * (col + 0.5f)
            val a = (1f - Math.abs(cx - scanX) / (colW * 1.6f)).coerceIn(0f, 1f)
            txt.color = mixColor(muted, accent, a)
            cv.drawText(files[col].toString(), cx, boardH + footer / 2f + off, txt)
        }
        cv.restoreToCount(save)

        // garis tepi: dasar tipis + cahaya yang berputar
        paint.style = Paint.Style.STROKE; paint.strokeWidth = stroke
        paint.color = 0x6652E08A
        cv.drawRoundRect(rect, r, r, paint)
        sweep?.let {
            spin.setRotate(t * 360f, w / 2f, h / 2f)
            it.setLocalMatrix(spin)
            paint.shader = it
            cv.drawRoundRect(rect, r, r, paint)
            paint.shader = null
        }
    }
}

/** Saklar bentuk pil dengan animasi geser, digambar kode. */
class PillSwitch(c: Context) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var f = 0f
    private var anim: ValueAnimator? = null
    var on = false
        private set

    fun set(v: Boolean, animate: Boolean = true) {
        on = v
        anim?.cancel()
        if (!animate) { f = if (v) 1f else 0f; invalidate(); return }
        anim = ValueAnimator.ofFloat(f, if (v) 1f else 0f).apply {
            duration = 180
            addUpdateListener { f = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension((38 * d).toInt(), (22 * d).toInt())
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL
        p.color = mixColor(0xFF2A3F36.toInt(), 0xFF52E08A.toInt(), f)
        rect.set(0f, 0f, w, h)
        cv.drawRoundRect(rect, h / 2, h / 2, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d
        p.color = mixColor(0xFF3C574A.toInt(), 0xFFB6FFD2.toInt(), f)
        rect.set(d / 2, d / 2, w - d / 2, h - d / 2)
        cv.drawRoundRect(rect, h / 2, h / 2, p)
        val rad = h / 2 - 3.5f * d
        val cx = h / 2 + (w - h) * f
        p.style = Paint.Style.FILL
        p.color = mixColor(0xFF93A79D.toInt(), 0xFF0C1712.toInt(), f)
        cv.drawCircle(cx, h / 2, rad, p)
    }
}
