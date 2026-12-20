package com.chesshelper

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Kurva gerak bersama, dipakai di semua animasi supaya terasa seragam seperti animasi sistem Android/iOS:
 *  - dec: masuk cepat lalu mendarat sangat pelan (muncul, geser halaman)
 *  - std: gerak umum (memudar, umpan balik tekan)
 *  - acc: keluar, mulai pelan lalu cepat (menutup)
 */
object Ease {
    val dec = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    val std = PathInterpolator(0.2f, 0f, 0f, 1f)
    val acc = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
}

/** Campur dua warna ARGB. f = 0 -> a, f = 1 -> b. */
fun mixColor(a: Int, b: Int, f: Float): Int {
    val g = f.coerceIn(0f, 1f)
    fun ch(x: Int, y: Int) = (x + (y - x) * g).toInt().coerceIn(0, 255)
    return Color.argb(
        ch(Color.alpha(a), Color.alpha(b)), ch(Color.red(a), Color.red(b)),
        ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b))
    )
}

/** Ganti alpha sebuah warna (0..255), RGB tetap. */
fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

/** Kecerahan 0..1 (0 = hitam, 1 = putih). */
fun lum(c: Int): Float = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

/** Warna teks/ikon yang terbaca di atas warna [bg]: putih di latar gelap, hampir hitam di latar terang. */
fun onColor(bg: Int): Int = if (lum(bg) > 0.58f) 0xFF0C1712.toInt() else Color.WHITE

/**
 * Latar kotak/tombol. Dua gaya:
 *  - datar (glass = false): isian rata + garis tepi tipis, seperti tampilan Normal.
 *  - kaca (glass = true): isian tembus pandang, sorot cahaya di bagian atas, bayangan lembut di bawah,
 *    dan garis tepi terang miring (cahaya jatuh dari kiri atas), seperti Liquid Glass.
 * API-nya sengaja sama dengan GradientDrawable (setColor, setStroke) supaya mudah menggantikannya.
 */
class SkinDrawable(private val glass: Boolean, private var color: Int, private val radius: Float) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var strokeW = 0f
    private var strokeC = 0
    private var lens: LinearGradient? = null
    private var depth: LinearGradient? = null
    private var rim: LinearGradient? = null

    fun setColor(c: Int) { color = c; invalidateSelf() }
    fun setStroke(w: Int, c: Int) { strokeW = w.toFloat(); strokeC = c; invalidateSelf() }

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val t = b.top.toFloat()
        lens = LinearGradient(0f, t, 0f, t + h * 0.55f, 0x70FFFFFF, 0x06FFFFFF, Shader.TileMode.CLAMP)
        depth = LinearGradient(0f, t + h * 0.45f, 0f, t + h, 0x00000000, 0x30000000, Shader.TileMode.CLAMP)
        rim = LinearGradient(
            b.left.toFloat(), t, b.right.toFloat(), t + h,
            intArrayOf(0xC8FFFFFF.toInt(), 0x1CFFFFFF, 0x66FFFFFF), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun draw(cv: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val rad = minOf(radius, b.height() / 2f)
        r.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        if (!glass) {
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL; p.color = color
            cv.drawRoundRect(r, rad, rad, p)
            if (strokeW > 0f && Color.alpha(strokeC) > 0) {
                r.inset(strokeW / 2f, strokeW / 2f)
                p.style = Paint.Style.STROKE; p.strokeWidth = strokeW; p.color = strokeC
                cv.drawRoundRect(r, rad - strokeW / 2f, rad - strokeW / 2f, p)
            }
            return
        }
        // kaca: isian tembus pandang
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.color = withAlpha(color, (Color.alpha(color) * 0.66f).toInt())
        cv.drawRoundRect(r, rad, rad, p)
        p.shader = depth; p.color = Color.WHITE
        cv.drawRoundRect(r, rad, rad, p)
        r.inset(1f, 1f)
        p.shader = lens; p.color = Color.WHITE
        cv.drawRoundRect(r, rad - 1f, rad - 1f, p)
        p.shader = null
        // garis tepi cahaya
        val hair = maxOf(1f, strokeW.coerceAtMost(1.5f))
        r.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()); r.inset(hair / 2f, hair / 2f)
        p.style = Paint.Style.STROKE; p.strokeWidth = hair; p.shader = rim; p.color = Color.WHITE
        cv.drawRoundRect(r, rad - hair / 2f, rad - hair / 2f, p)
        p.shader = null
        if (strokeW > 0f && Color.alpha(strokeC) > 0) {
            r.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()); r.inset(strokeW / 2f, strokeW / 2f)
            p.strokeWidth = strokeW; p.color = strokeC
            cv.drawRoundRect(r, rad - strokeW / 2f, rad - strokeW / 2f, p)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Latar menu overlay, polos tanpa motif. Dua kemungkinan gaya (diatur lewat [style]):
 *  - polos: isian gradasi tipis + garis tepi bercahaya yang berputar pelan (Normal),
 *  - kaca bening: latar tembus pandang, sorot atas, kilau miring yang bergerak pelan, tepi terang (Liquid Glass).
 * Animasi hanya jalan selama menu terlihat (hemat baterai) dan dibatasi sekitar 30 fps.
 */
class PanelBackground(c: Context) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val corner = 20f * d
    private var glass = false
    private var blurred = false
    private var accent = 0xFF52E08A.toInt()
    private var panelC = 0xFF111C17.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clip = Path()
    private val spin = Matrix()
    private val shineM = Matrix()
    private var sweep: SweepGradient? = null
    private var base: LinearGradient? = null
    private var lens: LinearGradient? = null
    private var shine: LinearGradient? = null
    private var rim: LinearGradient? = null
    private var t = 0f
    private var anim: ValueAnimator? = null
    private var lastTick = 0L

    /** Dipanggil tiap frame animasi (0..1), dipakai tombol Saran untuk ikut berdenyut. */
    var onTick: ((Float) -> Unit)? = null

    /** 0..1: menu sedang diangkat (digeser). Garis tepi menebal dan bercahaya tanpa mengubah ukuran, jadi tidak pernah terpotong. */
    var lift = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private var liftAnim: ValueAnimator? = null

    fun liftTo(on: Boolean) {
        liftAnim?.cancel()
        liftAnim = ValueAnimator.ofFloat(lift, if (on) 1f else 0f).apply {
            duration = if (on) 180L else 280L; interpolator = Ease.std
            addUpdateListener { lift = it.animatedValue as Float }
            start()
        }
    }

    /** Atur gaya dan warna. Panggil sebelum view ditambahkan ke layar (boleh juga sesudahnya). */
    fun style(glass: Boolean, accent: Int, panel: Int, blurred: Boolean) {
        this.glass = glass; this.accent = accent; this.panelC = panel; this.blurred = blurred
        rebuild(); invalidate()
    }

    /** Latar tidak boleh menentukan tinggi menu sendiri (kalau tidak, ia melebar sampai setinggi layar). Tinggi ikut isi menu. */
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val hm = MeasureSpec.getMode(hSpec)
        setMeasuredDimension(
            getDefaultSize(0, wSpec),
            if (hm == MeasureSpec.EXACTLY) MeasureSpec.getSize(hSpec) else 0
        )
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        rebuild()
    }

    private fun rebuild() {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (glass) {
            val a = if (blurred) 0x8C else 0xB8
            base = LinearGradient(
                0f, 0f, 0f, h,
                withAlpha(mixColor(panelC, Color.WHITE, 0.22f), a + 0x14),
                withAlpha(mixColor(panelC, Color.BLACK, 0.10f), a - 0x14), Shader.TileMode.CLAMP
            )
            lens = LinearGradient(0f, 0f, 0f, h * 0.42f, 0x4AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            shine = LinearGradient(0f, 0f, w * 0.45f, 0f, intArrayOf(0x00FFFFFF, 0x30FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            rim = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(0xCCFFFFFF.toInt(), 0x18FFFFFF, 0x66FFFFFF), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
        } else {
            base = LinearGradient(
                0f, 0f, 0f, h,
                withAlpha(mixColor(panelC, Color.WHITE, 0.04f), 0xF4),
                withAlpha(mixColor(panelC, Color.BLACK, 0.35f), 0xF4), Shader.TileMode.CLAMP
            )
            lens = null; shine = null; rim = null
        }
        val clear = withAlpha(accent, 0)
        sweep = SweepGradient(
            w / 2f, h / 2f,
            intArrayOf(clear, clear, withAlpha(accent, 0xCC), mixColor(accent, Color.WHITE, if (glass) 0.85f else 0.65f), clear),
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
        if (base == null) rebuild()
        val stroke = (2f + lift) * d
        rect.set(stroke / 2, stroke / 2, w - stroke / 2, h - stroke / 2)
        val r = corner - stroke / 2

        // dasar
        paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.FILL
        paint.shader = base
        cv.drawRoundRect(rect, r, r, paint)
        paint.shader = null

        val save = cv.save()
        clip.reset(); clip.addRoundRect(rect, r, r, Path.Direction.CW); cv.clipPath(clip)

        if (glass) {
            // sorot lensa di bagian atas
            paint.style = Paint.Style.FILL; paint.shader = lens; paint.color = Color.WHITE
            cv.drawRect(0f, 0f, w, h * 0.42f, paint)
            // kilau miring yang bergerak pelan dari kiri ke kanan
            shine?.let {
                shineM.reset(); shineM.postRotate(18f); shineM.postTranslate(-w * 0.5f + t * w * 2.0f, 0f)
                it.setLocalMatrix(shineM)
                paint.shader = it
                cv.drawRect(0f, 0f, w, h, paint)
            }
            paint.shader = null
        }
        if (lift > 0.01f) {   // cahaya lembut di sisi dalam tepi saat menu digeser (terpotong rapi oleh clip)
            paint.reset(); paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 16f * d
            paint.color = withAlpha(accent, (0x34 * lift).toInt())
            cv.drawRoundRect(rect, r, r, paint)
        }
        cv.restoreToCount(save)

        // garis tepi: dasar tipis + cahaya yang berputar
        paint.style = Paint.Style.STROKE; paint.strokeWidth = stroke
        if (glass) { paint.shader = rim; paint.color = Color.WHITE } else paint.color = withAlpha(mixColor(accent, Color.WHITE, 0.4f * lift), 0x66 + (0x99 * lift).toInt())
        cv.drawRoundRect(rect, r, r, paint)
        paint.shader = null
        sweep?.let {
            spin.setRotate(t * 360f, w / 2f, h / 2f)
            it.setLocalMatrix(spin)
            paint.shader = it
            cv.drawRoundRect(rect, r, r, paint)
            paint.shader = null
        }
    }
}

/** Saklar bentuk pil dengan animasi geser, digambar kode. Warna dan gaya bisa diganti lewat [style]. */
class PillSwitch(c: Context) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var f = 0f
    private var anim: ValueAnimator? = null
    private var accent = 0xFF52E08A.toInt()
    private var track = 0xFF2A3F36.toInt()
    private var glass = false
    var on = false
        private set

    fun style(accent: Int, track: Int, glass: Boolean) {
        this.accent = accent; this.track = track; this.glass = glass; invalidate()
    }

    fun set(v: Boolean, animate: Boolean = true) {
        on = v
        anim?.cancel()
        if (!animate) { f = if (v) 1f else 0f; invalidate(); return }
        anim = ValueAnimator.ofFloat(f, if (v) 1f else 0f).apply {
            duration = 280; interpolator = Ease.dec
            addUpdateListener { f = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension((38 * d).toInt(), (22 * d).toInt())
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL
        p.color = mixColor(track, accent, f)
        rect.set(0f, 0f, w, h)
        cv.drawRoundRect(rect, h / 2, h / 2, p)
        if (glass) {
            p.shader = LinearGradient(0f, 0f, 0f, h, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            rect.set(d, d, w - d, h * 0.62f)
            cv.drawRoundRect(rect, h / 2, h / 2, p)
            p.shader = null
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = d
        p.color = mixColor(mixColor(track, onColor(track), 0.2f), mixColor(accent, Color.WHITE, 0.5f), f)
        rect.set(d / 2, d / 2, w - d / 2, h - d / 2)
        cv.drawRoundRect(rect, h / 2, h / 2, p)
        val rad = h / 2 - 3.5f * d
        val cx = h / 2 + (w - h) * f
        p.style = Paint.Style.FILL
        p.color = if (glass) 0xF2FFFFFF.toInt() else mixColor(mixColor(onColor(track), track, 0.35f), onColor(accent), f)
        cv.drawCircle(cx, h / 2, rad, p)
        if (glass) {
            p.style = Paint.Style.STROKE; p.strokeWidth = d * 0.8f; p.color = 0x33000000
            cv.drawCircle(cx, h / 2, rad, p)
        }
    }
}

/** Bulatan warna kecil (pratinjau warna dan pilihan cepat). */
class Swatch(c: Context, private var col: Int) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun setColor(v: Int) { col = v; invalidate() }
    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val rad = minOf(width, height) / 2f - 1.5f * d
        p.style = Paint.Style.FILL; p.color = col
        cv.drawCircle(cx, cy, rad, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d
        p.color = if (lum(col) > 0.5f) 0x55000000 else 0x66FFFFFF
        cv.drawCircle(cx, cy, rad, p)
    }
}

/** Satu batang geser untuk memilih Hue, Saturation, atau Value (kind 0, 1, 2). Nilainya disimpan di [hsv] bersama. */
class ChannelBar(c: Context, private val kind: Int, private val hsv: FloatArray) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val hueCols = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }
    var onLive: (() -> Unit)? = null
    var onDone: (() -> Unit)? = null

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension(getDefaultSize(0, wSpec), (30 * d).toInt())
    }

    private fun frac(): Float = when (kind) { 0 -> hsv[0] / 360f; 1 -> hsv[1]; else -> hsv[2] }

    override fun onDraw(cv: Canvas) {
        val pad = 11f * d
        val w = width.toFloat(); val h = height.toFloat()
        val l = pad; val r = w - pad
        if (r <= l) return
        val cols = when (kind) {
            0 -> hueCols
            1 -> intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])), Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2])))
            else -> intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f)))
        }
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(l, 0f, r, 0f, cols, null, Shader.TileMode.CLAMP)
        rect.set(l, h / 2f - 6f * d, r, h / 2f + 6f * d)
        cv.drawRoundRect(rect, 6f * d, 6f * d, p)
        p.shader = null
        val cx = l + frac() * (r - l)
        p.color = Color.HSVToColor(hsv)
        cv.drawCircle(cx, h / 2f, 10f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = Color.WHITE
        cv.drawCircle(cx, h / 2f, 10f * d, p)
        p.strokeWidth = d; p.color = 0x55000000
        cv.drawCircle(cx, h / 2f, 11.5f * d, p)
    }

    private fun setFrom(x: Float) {
        val pad = 11f * d
        val l = pad; val r = width - pad
        if (r <= l) return
        val f = ((x - l) / (r - l)).coerceIn(0f, 1f)
        when (kind) { 0 -> hsv[0] = f * 359.9f; 1 -> hsv[1] = f; else -> hsv[2] = f }
        invalidate()
        onLive?.invoke()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); setFrom(e.x) }
            MotionEvent.ACTION_MOVE -> setFrom(e.x)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onDone?.invoke()
        }
        return true
    }
}

/**
 * Pemilih warna bebas: deretan warna cepat, lalu tiga batang Hue / Saturation / Value.
 * [onLive] dipanggil terus selama jari menggeser (untuk pratinjau murah), [onDone] sekali saat jari dilepas
 * atau warna cepat diketuk (di situ warna disimpan dan menu digambar ulang).
 */
class HsvPicker(c: Context, private val fg: Int) : LinearLayout(c) {
    private val d = c.resources.displayMetrics.density
    private val hsv = floatArrayOf(0f, 1f, 1f)
    private val presetRow = LinearLayout(c)
    private val hex = TextView(c)
    private val bars = Array(3) { ChannelBar(c, it, hsv) }
    var onLive: ((Int) -> Unit)? = null
    var onDone: ((Int) -> Unit)? = null

    init {
        orientation = VERTICAL
        addView(presetRow, LayoutParams(-1, (28 * d).toInt()))
        for (b in bars) {
            b.onLive = { val col = cur(); updateHex(); onLive?.invoke(col); for (o in bars) o.invalidate() }
            b.onDone = { onDone?.invoke(cur()) }
            addView(b, LayoutParams(-1, -2))
        }
        hex.textSize = 11f; hex.setTextColor(fg); hex.typeface = Typeface.DEFAULT_BOLD
        hex.setPadding((2 * d).toInt(), 0, 0, (2 * d).toInt())
        addView(hex, LayoutParams(-2, -2))
    }

    private fun cur(): Int = Color.HSVToColor(hsv)
    private fun updateHex() { hex.text = "#%06X".format(cur() and 0xFFFFFF) }

    /** Isi pemilih dengan warna sekarang dan daftar warna cepat. */
    fun load(color: Int, presets: IntArray) {
        Color.colorToHSV(color, hsv)
        presetRow.removeAllViews()
        for (pc in presets) {
            val s = Swatch(context, pc)
            s.setOnClickListener {
                Color.colorToHSV(pc, hsv)
                updateHex(); for (o in bars) o.invalidate()
                onDone?.invoke(pc)
            }
            presetRow.addView(s, LayoutParams(0, -1, 1f))
        }
        updateHex()
        for (o in bars) o.invalidate()
    }
}


/** Ikon segitiga peringatan sederhana, digambar kode (diam, tanpa animasi). */
class WarnIcon(c: Context, private var col: Int) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f; val cy = h / 2f
        val r = minOf(w, h) * 0.42f
        path.reset()
        path.moveTo(cx, cy - r)
        path.lineTo(cx + r * 1.05f, cy + r * 0.8f)
        path.lineTo(cx - r * 1.05f, cy + r * 0.8f)
        path.close()
        p.reset(); p.isAntiAlias = true
        p.style = Paint.Style.FILL; p.color = col
        cv.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f * d; p.strokeJoin = Paint.Join.ROUND
        cv.drawPath(path, p)
        p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 2.2f * d; p.color = 0xFF2A1A00.toInt()
        cv.drawLine(cx, cy - r * 0.32f, cx, cy + r * 0.22f, p)
        p.style = Paint.Style.FILL
        cv.drawCircle(cx, cy + r * 0.52f, 1.5f * d, p)
    }
}

/**
 * ScrollView dengan pegangan gulir di tepi kanan yang bisa diseret naik-turun.
 *  - normal: garis tipis dan samar, lebih jelas sebentar saat digulir.
 *  - ditekan/diseret: mengembang jadi lebih lebar, berubah ke warna aksen, dan muncul jalur tipis di belakangnya.
 *  - dilepas: kembali normal dengan halus.
 * [maxH] > 0 membatasi tinggi (seperti CappedScroll). [gutterDp] menyisihkan ruang di kanan supaya garis tidak menimpa isi.
 */
class ThumbScroll(
    c: Context, private val maxH: Int = 0,
    private var idleC: Int = 0xFF93A79D.toInt(), private var activeC: Int = 0xFF52E08A.toInt(), gutterDp: Int = 0
) : ScrollView(c) {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val margin = 4f * d
    private var press = 0f
    private var show = 0f
    private var pressAnim: ValueAnimator? = null
    private var showAnim: ValueAnimator? = null
    private var dragging = false
    private var grabDy = 0f
    private val hideRun = Runnable { if (!dragging) animShow(0f) }

    init {
        isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER
        if (gutterDp > 0) { setPadding(0, 0, (gutterDp * d).toInt(), 0); clipToPadding = false }
    }

    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, if (maxH > 0 && MeasureSpec.getMode(h) != MeasureSpec.EXACTLY) MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST) else h)
    }

    private fun range() = computeVerticalScrollRange()
    private fun extent() = computeVerticalScrollExtent()
    private fun scrollable() = range() > extent() + 1 && height > 0

    private fun thumbH(): Float {
        val room = height - 2f * margin
        return (room * extent() / range().toFloat()).coerceIn(minOf(36f * d, room), room)
    }

    private fun thumbTop(th: Float): Float {
        val travel = height - 2f * margin - th
        val maxScroll = (range() - extent()).coerceAtLeast(1)
        return margin + travel * (scrollY.toFloat() / maxScroll).coerceIn(0f, 1f)
    }

    private fun animPress(to: Float) {
        pressAnim?.cancel()
        pressAnim = ValueAnimator.ofFloat(press, to).apply {
            duration = if (to > 0f) 200L else 280L; interpolator = Ease.dec
            addUpdateListener { press = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun animShow(to: Float) {
        showAnim?.cancel()
        showAnim = ValueAnimator.ofFloat(show, to).apply {
            duration = 180L; interpolator = Ease.std
            addUpdateListener { show = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) {
        super.onScrollChanged(l, t, ol, ot)
        if (!dragging && scrollable()) { animShow(1f); removeCallbacks(hideRun); postDelayed(hideRun, 1100) }
        invalidate()
    }

    override fun dispatchDraw(cv: Canvas) {
        super.dispatchDraw(cv)
        if (!scrollable()) return
        val th = thumbH(); val top = thumbTop(th)
        val w = (3f + 6f * press) * d
        val right = width - 3f * d
        val vis = (0.35f + 0.65f * maxOf(show, press)).coerceAtMost(1f)
        val col = mixColor(idleC, activeC, press)
        val save = cv.save()
        cv.translate(scrollX.toFloat(), scrollY.toFloat())
        if (press > 0.01f) {   // jalur tipis di belakang pegangan saat ditekan
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
            p.color = withAlpha(col, (0x30 * press).toInt())
            r.set(right - w, margin, right, height - margin)
            cv.drawRoundRect(r, w / 2f, w / 2f, p)
        }
        p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
        p.color = withAlpha(col, (255 * vis).toInt())
        r.set(right - w, top, right, top + th)
        cv.drawRoundRect(r, w / 2f, w / 2f, p)
        cv.restoreToCount(save)
    }

    private fun hit(x: Float, y: Float): Boolean {
        if (!scrollable()) return false
        val th = thumbH(); val top = thumbTop(th)
        return x >= width - 14f * d && y >= top - 10f * d && y <= top + th + 10f * d
    }

    private fun startDrag(y: Float) {
        dragging = true
        parent?.requestDisallowInterceptTouchEvent(true)
        val th = thumbH()
        grabDy = (y - thumbTop(th)).coerceIn(0f, th)
        removeCallbacks(hideRun)
        animPress(1f); animShow(1f)
        try { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) } catch (_: Exception) {}
    }

    private fun dragTo(y: Float) {
        val th = thumbH()
        val travel = height - 2f * margin - th
        if (travel <= 0f) return
        val f = ((y - grabDy - margin) / travel).coerceIn(0f, 1f)
        scrollTo(0, (f * (range() - extent())).toInt())
    }

    private fun endDrag() {
        dragging = false
        animPress(0f)
        postDelayed(hideRun, 900)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (dragging) return true
        if (e.actionMasked == MotionEvent.ACTION_DOWN && hit(e.x, e.y)) { startDrag(e.y); return true }
        return super.onInterceptTouchEvent(e)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> dragTo(e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> endDrag()
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hideRun); pressAnim?.cancel(); showAnim?.cancel()
        super.onDetachedFromWindow()
    }
}
