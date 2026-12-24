package com.chesshelper

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView

class Arrow(val f: Int, val t: Int, val color: Int, val label: String = "")
/** Kotak berwarna di kotak asal dan tujuan sebuah langkah, dengan label dua baris (peluang menang, akurasi). */
class MoveBox(val f: Int, val t: Int, val color: Int, val label: String, val sub: String = "")
/** Ikon penilaian langkah di pojok kanan-atas kotak sq (indeks standar, 0 = a8). */
class MoveBadge(val sq: Int, val rating: Rating)

/** Efek tombol mengecil saat ditekan. */
fun View.pressable() = setOnTouchListener { v, e ->
    val down = e.action == MotionEvent.ACTION_DOWN
    if (down || e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL)
        v.animate().scaleX(if (down) 0.95f else 1f).scaleY(if (down) 0.95f else 1f)
            .setDuration(if (down) 100L else 320L).setInterpolator(if (down) Ease.std else android.view.animation.OvershootInterpolator(2.2f)).start()
    false
}

/** Daftar ikon yang digambar dengan kode (tanpa emoji, tanpa file gambar). */
enum class Ic {
    NONE, TARGET, BOARD, LEARN, ERASE, PLAY, REC, GEAR, HELP, MINUS, PLUS, CLOSE, CHECK, RING,
    CHEV_DOWN, CHEV_UP, PAWN, KNIGHT, BOOK, KEY, SPARK, BELL, DOT_W, DOT_B, AUTO, SEARCH,
    ARR_L, ARR_U, ARR_D, ARR_R, CROWN, REPEAT, GAUGE, LEAF, STAR, DOOR
}

object Icons {
    private val path = Path()
    private val rect = RectF()
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }

    private fun poly(cv: Canvas, p: Paint, close: Boolean, vararg v: Float) {
        path.reset(); path.moveTo(v[0], v[1])
        var i = 2
        while (i + 1 < v.size) { path.lineTo(v[i], v[i + 1]); i += 2 }
        if (close) path.close()
        cv.drawPath(path, p)
    }

    /** Gambar ikon di kotak size x size mulai (x, y). Sistem koordinat internal 24 x 24. */
    fun draw(cv: Canvas, kind: Ic, x: Float, y: Float, size: Float, color: Int, p: Paint) {
        if (kind == Ic.NONE || size <= 0f) return
        val save = cv.save()
        cv.translate(x, y); cv.scale(size / 24f, size / 24f)
        p.xfermode = null; p.color = color
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = 2.1f
        val st = Paint.Style.STROKE; val fl = Paint.Style.FILL
        when (kind) {
            Ic.TARGET -> {
                p.style = st; cv.drawCircle(12f, 12f, 9f, p); cv.drawCircle(12f, 12f, 5f, p)
                p.style = fl; cv.drawCircle(12f, 12f, 1.8f, p)
            }
            Ic.BOARD -> {
                p.style = fl; cv.drawRect(4f, 4f, 12f, 12f, p); cv.drawRect(12f, 12f, 20f, 20f, p)
                p.style = st; cv.drawRoundRect(4f, 4f, 20f, 20f, 2f, 2f, p)
            }
            Ic.LEARN -> {
                p.style = st; cv.drawCircle(12f, 9.5f, 5.5f, p)
                cv.drawLine(9.3f, 14f, 10f, 17.2f, p); cv.drawLine(14.7f, 14f, 14f, 17.2f, p)
                cv.drawLine(10f, 17.2f, 14f, 17.2f, p); cv.drawLine(10.5f, 20.4f, 13.5f, 20.4f, p)
            }
            Ic.ERASE -> {
                p.style = st
                cv.drawLine(5f, 7f, 19f, 7f, p)
                poly(cv, p, false, 9f, 7f, 9f, 4.6f, 15f, 4.6f, 15f, 7f)
                poly(cv, p, false, 7f, 7f, 8f, 20f, 16f, 20f, 17f, 7f)
            }
            Ic.PLAY -> { p.style = fl; poly(cv, p, true, 8f, 5f, 19f, 12f, 8f, 19f) }
            Ic.REC -> {
                p.style = st; cv.drawCircle(12f, 12f, 9f, p)
                p.style = fl; cv.drawCircle(12f, 12f, 5f, p)
            }
            Ic.GEAR -> {
                p.style = st; cv.drawCircle(12f, 12f, 6.2f, p); cv.drawCircle(12f, 12f, 2.2f, p)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    val cs = Math.cos(a).toFloat(); val sn = Math.sin(a).toFloat()
                    cv.drawLine(12f + cs * 6.2f, 12f + sn * 6.2f, 12f + cs * 9.4f, 12f + sn * 9.4f, p)
                }
            }
            Ic.HELP -> {
                p.style = st; cv.drawCircle(12f, 12f, 9f, p)
                txt.color = color; txt.textSize = 14f
                cv.drawText("?", 12f, 16.9f, txt)
            }
            Ic.DOOR -> {
                // pintu terbuka: bingkai, daun pintu yang terayun ke dalam (sedikit berisi), gagang, dan lantai
                p.style = st
                cv.drawLine(3f, 21f, 21f, 21f, p)
                poly(cv, p, false, 6f, 21f, 6f, 4f, 18f, 4f, 18f, 21f)
                path.reset(); path.moveTo(6f, 4f); path.lineTo(13.5f, 6.2f); path.lineTo(13.5f, 19f); path.lineTo(6f, 21f); path.close()
                val a0 = p.alpha
                p.style = fl; p.alpha = 70; cv.drawPath(path, p)
                p.alpha = a0; p.style = st; cv.drawPath(path, p)
                p.style = fl; cv.drawCircle(11.4f, 13f, 0.95f, p)
            }
            Ic.MINUS -> { p.style = st; cv.drawLine(6f, 12f, 18f, 12f, p) }
            Ic.PLUS -> { p.style = st; cv.drawLine(6f, 12f, 18f, 12f, p); cv.drawLine(12f, 6f, 12f, 18f, p) }
            Ic.CLOSE -> { p.style = st; cv.drawLine(6f, 6f, 18f, 18f, p); cv.drawLine(18f, 6f, 6f, 18f, p) }
            Ic.CHECK -> { p.style = st; poly(cv, p, false, 5f, 12.5f, 10f, 17.5f, 19f, 7f) }
            Ic.RING -> { p.style = st; cv.drawCircle(12f, 12f, 8f, p) }
            Ic.CHEV_DOWN -> { p.style = st; poly(cv, p, false, 6f, 9f, 12f, 15f, 18f, 9f) }
            Ic.CHEV_UP -> { p.style = st; poly(cv, p, false, 6f, 15f, 12f, 9f, 18f, 15f) }
            Ic.PAWN -> {
                p.style = fl
                cv.drawCircle(12f, 7.2f, 3.4f, p)
                path.reset(); path.moveTo(9.8f, 10.8f); path.lineTo(14.2f, 10.8f); path.lineTo(14.4f, 12.6f)
                path.cubicTo(16.6f, 13.8f, 17.2f, 16.4f, 17.4f, 18.4f); path.lineTo(6.6f, 18.4f)
                path.cubicTo(6.8f, 16.4f, 7.4f, 13.8f, 9.6f, 12.6f); path.close()
                cv.drawPath(path, p)
                rect.set(5.5f, 18.4f, 18.5f, 21.2f); cv.drawRoundRect(rect, 1.2f, 1.2f, p)
            }
            Ic.KNIGHT -> {
                p.style = fl
                val l = cv.saveLayer(0f, 0f, 24f, 24f, null)
                path.reset(); path.moveTo(7f, 23.4f); path.lineTo(7.6f, 19.6f); path.lineTo(9.4f, 16.6f); path.lineTo(11.6f, 14.2f); path.lineTo(12f, 12.6f); path.lineTo(10.6f, 13f); path.lineTo(8.4f, 14.6f); path.lineTo(6.2f, 15f); path.lineTo(4.7f, 13.6f); path.lineTo(4.8f, 11.9f); path.lineTo(6.8f, 9.4f); path.lineTo(9f, 7.2f); path.lineTo(10.2f, 6.2f); path.lineTo(10.6f, 3.5f); path.lineTo(12.4f, 5.6f); path.lineTo(14.6f, 4.4f); path.lineTo(14.4f, 6.4f); path.lineTo(18.2f, 6.6f); path.lineTo(16.6f, 8.6f); path.lineTo(19.5f, 11f); path.lineTo(17.4f, 11.8f); path.lineTo(19.4f, 15.4f); path.lineTo(17.4f, 15.4f); path.lineTo(18.6f, 19.6f); path.lineTo(16.8f, 19f); path.lineTo(17.2f, 23.4f); path.close()
                cv.drawPath(path, p)
                path.reset(); path.moveTo(8.4f, 9.5f); path.lineTo(11.2f, 8.7f); path.lineTo(10.2f, 10.5f); path.close()
                cv.drawPath(path, clear)
                cv.restoreToCount(l)
            }
            Ic.BOOK -> {
                p.style = st
                poly(cv, p, true, 4f, 5.5f, 11f, 7f, 11f, 19.5f, 4f, 18f)
                poly(cv, p, true, 20f, 5.5f, 13f, 7f, 13f, 19.5f, 20f, 18f)
            }
            Ic.KEY -> {
                p.style = st; cv.drawCircle(8f, 12f, 3.5f, p)
                cv.drawLine(11.5f, 12f, 20f, 12f, p); cv.drawLine(17f, 12f, 17f, 15f, p); cv.drawLine(20f, 12f, 20f, 14.5f, p)
            }
            Ic.SPARK -> {
                p.style = fl
                poly(cv, p, true, 12f, 3f, 14f, 10f, 21f, 12f, 14f, 14f, 12f, 21f, 10f, 14f, 3f, 12f, 10f, 10f)
            }
            Ic.BELL -> {
                p.style = st
                path.reset(); path.moveTo(12f, 3.5f)
                path.cubicTo(8.7f, 3.5f, 7f, 6f, 7f, 9f); path.lineTo(7f, 13f); path.lineTo(5f, 16f)
                path.lineTo(19f, 16f); path.lineTo(17f, 13f); path.lineTo(17f, 9f)
                path.cubicTo(17f, 6f, 15.3f, 3.5f, 12f, 3.5f); path.close()
                cv.drawPath(path, p)
                cv.drawLine(10f, 19.2f, 14f, 19.2f, p)
            }
            Ic.DOT_W -> {
                p.style = fl; p.color = 0xFFF2F2F2.toInt(); cv.drawCircle(12f, 12f, 8f, p)
                p.style = st; p.color = color; p.strokeWidth = 1.6f; cv.drawCircle(12f, 12f, 8f, p)
            }
            Ic.DOT_B -> {
                p.style = fl; p.color = 0xFF111111.toInt(); cv.drawCircle(12f, 12f, 8f, p)
                p.style = st; p.color = color; p.strokeWidth = 1.6f; cv.drawCircle(12f, 12f, 8f, p)
            }
            Ic.AUTO -> {
                p.style = st; cv.drawCircle(12f, 12f, 8f, p)
                p.style = fl; rect.set(4f, 4f, 20f, 20f); cv.drawArc(rect, 90f, 180f, true, p)
            }
            Ic.SEARCH -> {
                p.style = st; cv.drawCircle(10.5f, 10.5f, 5.5f, p); cv.drawLine(14.6f, 14.6f, 19.5f, 19.5f, p)
            }
            Ic.ARR_L -> { p.style = st; cv.drawLine(19f, 12f, 5f, 12f, p); poly(cv, p, false, 10f, 7f, 5f, 12f, 10f, 17f) }
            Ic.ARR_R -> { p.style = st; cv.drawLine(5f, 12f, 19f, 12f, p); poly(cv, p, false, 14f, 7f, 19f, 12f, 14f, 17f) }
            Ic.ARR_U -> { p.style = st; cv.drawLine(12f, 19f, 12f, 5f, p); poly(cv, p, false, 7f, 10f, 12f, 5f, 17f, 10f) }
            Ic.ARR_D -> { p.style = st; cv.drawLine(12f, 5f, 12f, 19f, p); poly(cv, p, false, 7f, 14f, 12f, 19f, 17f, 14f) }
            Ic.CROWN -> {
                // mahkota (skakmat): badan terisi + alas + tiga bola di ujung
                p.style = fl
                poly(cv, p, true, 4f, 17f, 3f, 8f, 8f, 12.5f, 12f, 5f, 16f, 12.5f, 21f, 8f, 20f, 17f)
                rect.set(4f, 18.6f, 20f, 21f); cv.drawRoundRect(rect, 1.2f, 1.2f, p)
                cv.drawCircle(3f, 7f, 1.5f, p); cv.drawCircle(12f, 4.2f, 1.5f, p); cv.drawCircle(21f, 7f, 1.5f, p)
            }
            Ic.REPEAT -> {
                p.style = st; rect.set(5f, 5f, 19f, 19f); cv.drawArc(rect, -50f, 280f, false, p)
                poly(cv, p, false, 15.5f, 2.8f, 19.4f, 6.6f, 14.2f, 8.2f)
            }
            Ic.GAUGE -> {
                p.style = st; rect.set(3f, 6f, 21f, 24f); cv.drawArc(rect, 180f, 180f, false, p)
                cv.drawLine(12f, 15f, 17f, 9f, p)
                p.style = fl; cv.drawCircle(12f, 15f, 1.8f, p)
            }
            Ic.LEAF -> {
                p.style = fl
                path.reset(); path.moveTo(5f, 19f)
                path.cubicTo(5f, 9f, 11f, 4f, 20f, 4f); path.cubicTo(20f, 13f, 15f, 19f, 5f, 19f); path.close()
                cv.drawPath(path, p)
            }
            Ic.STAR -> {
                p.style = fl; path.reset()
                for (i in 0 until 10) {
                    val a = -Math.PI / 2 + i * Math.PI / 5
                    val r = if (i % 2 == 0) 9.5f else 4.2f
                    val x = 12f + (r * Math.cos(a)).toFloat(); val y = 12.5f + (r * Math.sin(a)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close(); cv.drawPath(path, p)
            }
            Ic.NONE -> {}
        }
        cv.restoreToCount(save)
    }
}

/** View satu ikon (digambar kode), ikut padding. */
class IconView(c: Context, var kind: Ic, var tint: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun set(kind: Ic, tint: Int) { this.kind = kind; this.tint = tint; invalidate() }
    override fun onDraw(cv: Canvas) {
        val w = width - paddingLeft - paddingRight; val h = height - paddingTop - paddingBottom
        val s = minOf(w, h).toFloat()
        Icons.draw(cv, kind, paddingLeft + (w - s) / 2, paddingTop + (h - s) / 2, s, tint, p)
    }
}

/** Ikon + teks dalam satu baris. Dipakai untuk tombol dan chip. */
class IconLabel(c: Context, kind: Ic, label: String, textSp: Float, fg: Int, iconDp: Int = 18, center: Boolean = true) : LinearLayout(c) {
    val icon = IconView(c, kind, fg)
    val tv = TextView(c)
    private val d = c.resources.displayMetrics.density
    init {
        orientation = HORIZONTAL
        gravity = if (center) Gravity.CENTER else (Gravity.CENTER_VERTICAL or Gravity.START)
        tv.textSize = textSp; tv.setTextColor(fg); tv.typeface = Typeface.DEFAULT_BOLD; tv.gravity = Gravity.CENTER_VERTICAL
        addView(icon, LayoutParams((iconDp * d).toInt(), (iconDp * d).toInt()).apply { marginEnd = (8 * d).toInt() })
        addView(tv, LayoutParams(-2, -2))
        set(kind, label, fg)
    }
    fun set(kind: Ic, label: String, fg: Int) {
        icon.set(kind, fg)
        icon.visibility = if (kind == Ic.NONE) View.GONE else View.VISIBLE
        tv.text = label; tv.setTextColor(fg)
        tv.visibility = if (label.isEmpty()) View.GONE else View.VISIBLE
        (icon.layoutParams as? LayoutParams)?.marginEnd = if (label.isEmpty()) 0 else (8 * d).toInt()
        icon.requestLayout()
    }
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
    private var boxes: List<MoveBox> = emptyList()
    private var badge: MoveBadge? = null
    private var trail = IntArray(0)
    private var trailFrom: CharArray? = null
    /** Jejak langkah: tandai petak asal (tipis) dan petak tujuan (lebih jelas) dari perubahan papan terakhir. */
    fun track(b: CharArray) {
        val p = trailFrom; trailFrom = b.copyOf()
        if (p == null) return
        val d = (0 until 64).filter { p[it] != b[it] }
        if (d.isEmpty()) return
        trailOld = p; trailNow = b.copyOf()
        trail = if (d.size <= 4) d.toIntArray() else IntArray(0)   // beda jauh = game baru
        postInvalidate()
    }
    private var trailNow = CharArray(0)
    private var trailOld = CharArray(0)
    /** true = jangan gambar apa pun (dipakai saat layar dibaca, supaya panah/ikon tidak ikut terbaca sebagai bidak). */
    @Volatile var suppressed = false
        set(v) { field = v; postInvalidate() }
    private var progress = 1f
    private var anim: ValueAnimator? = null

    /** Panah langsung muncul (fade cepat 0,09 detik), seperti petunjuk di Chess.com. */
    fun setArrows(a: List<Arrow>, play: Boolean = true) {
        anim?.cancel(); list = a; progress = 1f
        if (play && a.isNotEmpty()) {
            progress = 0f
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 90; interpolator = DecelerateInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        invalidate()
    }
    fun clearArrows() { anim?.cancel(); list = emptyList(); boxes = emptyList(); invalidate() }
    fun setBoxes(b: List<MoveBox>) { boxes = b; invalidate() }
    fun setBadge(b: MoveBadge?) { badge = b; invalidate() }
    /** Hapus semuanya: panah, kotak, dan ikon penilaian. */
    fun clearAll() { anim?.cancel(); trail = IntArray(0); trailFrom = null; list = emptyList(); boxes = emptyList(); badge = null; invalidate() }
    /** true kalau ada panah yang sedang tampil (dipakai pembaca layar untuk tahu perlu menunggu frame bersih atau tidak). */
    val shown: Boolean get() = list.isNotEmpty() || trail.isNotEmpty()

    private fun cx(i: Int): Float { val col = if (white) i and 7 else 7 - (i and 7); return bx + (col + 0.5f) * bs / 8 }
    private fun cy(i: Int): Float { val row = if (white) i shr 3 else 7 - (i shr 3); return by + (row + 0.5f) * bs / 8 }

    override fun onDraw(c: Canvas) {
        if (bs <= 0f) return
        // koreksi kalau jendela overlay tidak mulai tepat di pojok layar (notch / status bar)
        val loc = IntArray(2); getLocationOnScreen(loc)
        if (!preview) c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        val sq = bs / 8
        if (!suppressed) for (i in trail) {
            paint.style = Paint.Style.FILL
            paint.color = if (trailNow[i] == '.') 0x55F6D84C else 0x88F6D84C.toInt()
            c.drawRect(cx(i) - sq / 2, cy(i) - sq / 2, cx(i) + sq / 2, cy(i) + sq / 2, paint)
        }
        // panah jejak: dari petak asal ke petak tujuan langkah yang sudah dijalankan (rokade = dua panah)
        if (!suppressed) for (to in trail) {
            val pc = trailNow[to]
            if (pc == '.') continue
            val from = trail.firstOrNull { trailOld[it] == pc && trailNow[it] != pc } ?: continue
            val x1 = cx(from); val y1 = cy(from); val x2 = cx(to); val y2 = cy(to)
            val ang = Math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
            paint.style = Paint.Style.STROKE; paint.strokeWidth = sq * 0.12f; paint.color = 0xAAE6B800.toInt()
            c.drawLine(x1, y1, x2, y2, paint)
            for (side in doubleArrayOf(-0.55, 0.55)) c.drawLine(x2, y2,
                x2 - (Math.cos(ang + side) * sq * 0.35).toFloat(), y2 - (Math.sin(ang + side) * sq * 0.35).toFloat(), paint)
        }
        if (preview) {
            paint.style = Paint.Style.FILL
            for (i in 0 until 64) {
                paint.color = if (((i and 7) + (i shr 3)) % 2 == 0) 0xFFE7EDD8.toInt() else 0xFF5E8A6E.toInt()
                val x = bx + (i and 7) * sq; val y = by + (i shr 3) * sq
                c.drawRect(x, y, x + sq, y + sq, paint)
            }
            // bidak contoh digambar dengan kode: siluet gelap + isi putih
            for ((i, k) in listOf(52 to Ic.PAWN, 51 to Ic.PAWN, 62 to Ic.KNIGHT)) {
                val big = sq * 0.84f; val small = sq * 0.74f
                Icons.draw(c, k, cx(i) - big / 2, cy(i) - big / 2, big, 0xFF202020.toInt(), paint)
                Icons.draw(c, k, cx(i) - small / 2, cy(i) - small / 2, small, Color.WHITE, paint)
            }
        }
        if (suppressed) return
        drawBoxes(c, sq)
        drawList(c, sq)
        drawBadge(c, sq)
    }

    private fun drawBoxes(c: Canvas, sq: Float) {
        if (boxes.isEmpty()) return
        for (b in boxes) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(3f, sq * 0.07f); paint.color = b.color
            val inset = paint.strokeWidth / 2
            for (i in intArrayOf(b.f, b.t)) {
                val l = cx(i) - sq / 2; val t = cy(i) - sq / 2
                c.drawRect(l + inset, t + inset, l + sq - inset, t + sq - inset, paint)
            }
            paint.style = Paint.Style.FILL; paint.color = b.color; paint.alpha = 60
            c.drawRect(cx(b.t) - sq / 2, cy(b.t) - sq / 2, cx(b.t) + sq / 2, cy(b.t) + sq / 2, paint)
            paint.alpha = 255
            // label dua baris di bawah kotak tujuan
            paint.typeface = Typeface.DEFAULT_BOLD; paint.textAlign = Paint.Align.CENTER
            val ts = sq * 0.24f
            val two = b.sub.isNotEmpty()
            val pw = maxOf(paint.apply { textSize = ts }.measureText(b.label), if (two) paint.apply { textSize = ts * 0.8f }.measureText(b.sub) else 0f) + sq * 0.2f
            val ph = if (two) ts * 2.3f else ts * 1.5f
            val px0 = cx(b.t); val py0 = cy(b.t) + sq * 0.5f + ph / 2 + 2f
            paint.color = 0xE6101A16.toInt()
            c.drawRoundRect(px0 - pw / 2, py0 - ph / 2, px0 + pw / 2, py0 + ph / 2, ph / 3, ph / 3, paint)
            paint.color = b.color; paint.textSize = ts
            c.drawText(b.label, px0, if (two) py0 - ts * 0.15f else py0 + ts * 0.35f, paint)
            if (two) { paint.color = Color.WHITE; paint.textSize = ts * 0.8f; c.drawText(b.sub, px0, py0 + ts * 0.85f, paint) }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawBadge(c: Canvas, sq: Float) {
        val b = badge ?: return
        val r = sq * 0.19f   // sengaja kecil (diameter < 0,4 kotak) supaya tidak mengganggu pemantau papan
        val x = cx(b.sq) + sq / 2 - r - 1f; val y = cy(b.sq) - sq / 2 + r + 1f
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE; c.drawCircle(x, y, r + 1.5f, paint)
        paint.color = b.rating.color; c.drawCircle(x, y, r, paint)
        when (b.rating) {
            Rating.BEST -> Icons.draw(c, Ic.STAR, x - r * 0.7f, y - r * 0.7f, r * 1.4f, Color.WHITE, paint)
            Rating.EXCELLENT, Rating.GOOD -> Icons.draw(c, Ic.CHECK, x - r * 0.7f, y - r * 0.7f, r * 1.4f, Color.WHITE, paint)
            Rating.MISS -> Icons.draw(c, Ic.CLOSE, x - r * 0.7f, y - r * 0.7f, r * 1.4f, Color.WHITE, paint)
            else -> {
                paint.style = Paint.Style.FILL; paint.color = Color.WHITE
                paint.typeface = Typeface.DEFAULT_BOLD; paint.textAlign = Paint.Align.CENTER
                paint.textSize = r * (if (b.rating.mark.length > 1) 1.15f else 1.4f)
                c.drawText(b.rating.mark, x, y + paint.textSize * 0.35f, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawList(c: Canvas, sq: Float) {
        if (list.isEmpty()) return
        val e = progress.coerceIn(0f, 1f)
        // sorotan kotak asal dan tujuan langkah terbaik
        list.firstOrNull()?.let { a ->
            paint.style = Paint.Style.FILL; paint.color = a.color; paint.alpha = (70 * e).toInt()
            for (i in intArrayOf(a.f, a.t)) {
                val l = cx(i) - sq / 2; val t = cy(i) - sq / 2
                c.drawRect(l, t, l + sq, t + sq, paint)
            }
            paint.alpha = 255
        }
        // alternatif digambar dulu, langkah terbaik paling atas
        for (k in list.indices.reversed())
            drawArrow(c, list[k], minOf(widthPx, sq * 0.22f) * floatArrayOf(1f, 0.75f, 0.6f)[k], e, k)
        if (e < 0.35f) return
        val pop = ((e - 0.35f) / 0.65f).coerceIn(0f, 1f)
        list.forEachIndexed { k, a ->
            if (a.label.isNotEmpty()) {
                // pil persen di atas kotak tujuan
                paint.typeface = Typeface.DEFAULT_BOLD; paint.textAlign = Paint.Align.CENTER
                paint.textSize = sq * 0.27f * pop
                val tw = paint.measureText(a.label)
                val ph = sq * 0.36f * pop; val pw = tw + sq * 0.26f * pop
                val px0 = cx(a.t); val py0 = cy(a.t) - sq * 0.62f
                paint.style = Paint.Style.FILL; paint.color = Color.WHITE
                c.drawRoundRect(px0 - pw / 2 - 3f, py0 - ph / 2 - 3f, px0 + pw / 2 + 3f, py0 + ph / 2 + 3f, ph / 2 + 3f, ph / 2 + 3f, paint)
                paint.color = a.color
                c.drawRoundRect(px0 - pw / 2, py0 - ph / 2, px0 + pw / 2, py0 + ph / 2, ph / 2, ph / 2, paint)
                val lumC = (0.299f * Color.red(a.color) + 0.587f * Color.green(a.color) + 0.114f * Color.blue(a.color)) / 255f
                paint.color = if (lumC > 0.6f) Color.BLACK else Color.WHITE
                c.drawText(a.label, px0, py0 + paint.textSize * 0.35f, paint)
                return@forEachIndexed
            }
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

    /** Panah gaya petunjuk Chess.com: penuh, agak transparan, tanpa garis tepi, ujung di tengah kotak tujuan. */
    private fun drawArrow(c: Canvas, a: Arrow, w: Float, t: Float, k: Int) {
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
        val h = w * 2.4f
        val d = pm.length
        val pos = FloatArray(2); val tan = FloatArray(2)
        pm.getPosTan(d, pos, tan)
        val line = Path(); pm.getSegment(0f, maxOf(0f, d - h * 0.85f), line, true)
        val px = pos[0]; val py = pos[1]; val ux = tan[0]; val uy = tan[1]
        val tip = Path().apply {
            moveTo(px, py)
            lineTo(px - ux * h - uy * h * 0.62f, py - uy * h + ux * h * 0.62f)
            lineTo(px - ux * h + uy * h * 0.62f, py - uy * h - ux * h * 0.62f)
            close()
        }
        val alpha = ((if (k == 0) 225 else if (k == 1) 195 else 170) * t).toInt()
        // satu layer transparan supaya sambungan garis dan kepala tidak belang
        val layer = c.saveLayerAlpha(null, alpha)
        paint.color = a.color
        paint.style = Paint.Style.STROKE; paint.strokeWidth = w; c.drawPath(line, paint)
        paint.style = Paint.Style.FILL_AND_STROKE; paint.strokeWidth = w * 0.25f; c.drawPath(tip, paint)
        c.restoreToCount(layer)
        paint.style = Paint.Style.FILL; paint.strokeWidth = 0f
    }
}

/** Kotak papan yang bisa digeser, ditarik pojoknya, atau dicubit seperti crop foto. */
class CropView(c: Context, var sx: Float, var sy: Float, var ss: Float) : View(c) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var onRelease: (() -> Unit)? = null
    /** Garis pemindai saat Cari otomatis bekerja (0..1 = posisi di layar, negatif = mati) dan kilau saat papan ketemu (0..1). */
    var scan = -1f
    var glow = 0f
    private var mode = -2 // -2 diam, -1 geser, 0..3 pojok
    private var px = 0f; private var py = 0f
    private val pinch = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(g: ScaleGestureDetector): Boolean { zoom(ss * g.scaleFactor); return true }
    })

    fun zoom(n: Float) {
        val v = n.coerceAtLeast(120 * d)
        sx += (ss - v) / 2; sy += (ss - v) / 2; ss = v; invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        pinch.onTouchEvent(e)
        val x = e.rawX; val y = e.rawY
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = (0..3).firstOrNull { Math.hypot((x - sx - (it % 2) * ss).toDouble(), (y - sy - (it / 2) * ss).toDouble()) < 36 * d } ?: -1
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> mode = -2
            MotionEvent.ACTION_MOVE -> if (mode == -1) { sx += x - px; sy += y - py }
            else if (mode >= 0) {
                val dx = if (mode % 2 == 0) -1 else 1; val dy = if (mode / 2 == 0) -1 else 1
                val ax = if (dx > 0) sx else sx + ss; val ay = if (dy > 0) sy else sy + ss
                ss = (((x - ax) * dx + (y - ay) * dy) / 2).coerceAtLeast(120 * d)
                sx = if (dx > 0) ax else ax - ss; sy = if (dy > 0) ay else ay - ss
            }
        }
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) onRelease?.invoke()
        px = x; py = y; invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val loc = IntArray(2); getLocationOnScreen(loc)
        val l = sx - loc[0]; val t = sy - loc[1]; val r = l + ss; val b = t + ss
        paint.style = Paint.Style.FILL; paint.color = 0x99000000.toInt()
        c.drawRect(0f, 0f, width.toFloat(), t, paint); c.drawRect(0f, b, width.toFloat(), height.toFloat(), paint)
        c.drawRect(0f, t, l, b, paint); c.drawRect(r, t, width.toFloat(), b, paint)
        paint.style = Paint.Style.STROKE; paint.color = 0xCCFFFFFF.toInt(); paint.strokeWidth = d
        for (i in 1..7) { val o = ss * i / 8; c.drawLine(l + o, t, l + o, b, paint); c.drawLine(l, t + o, r, t + o, paint) }
        paint.color = 0xFF52E08A.toInt(); paint.strokeWidth = 3 * d; c.drawRect(l, t, r, b, paint)
        if (glow > 0f) {
            paint.style = Paint.Style.FILL; paint.color = Color.argb((glow * 95).toInt(), 82, 224, 138)
            c.drawRect(l, t, r, b, paint)
        }
        if (scan >= 0f) {
            val y = height * scan
            paint.style = Paint.Style.FILL; paint.color = 0x3352E08A; c.drawRect(0f, maxOf(0f, y - 36 * d), width.toFloat(), y, paint)
            paint.color = 0xFF52E08A.toInt(); c.drawRect(0f, y - 1.5f * d, width.toFloat(), y + 1.5f * d, paint)
        }
        // pegangan pojok: bulat hijau besar dengan cincin putih, gampang dipegang jari
        for (i in 0..3) {
            val cx = l + (i % 2) * ss; val cy = t + (i / 2) * ss
            paint.style = Paint.Style.FILL; paint.color = 0xFF52E08A.toInt(); c.drawCircle(cx, cy, 14 * d, paint)
            paint.style = Paint.Style.STROKE; paint.color = Color.WHITE; paint.strokeWidth = 2.5f * d; c.drawCircle(cx, cy, 14 * d, paint)
        }
        // ukuran papan di tengah atas
        val label = "${ss.toInt()} px"
        paint.style = Paint.Style.FILL; paint.textSize = 12 * d; paint.textAlign = Paint.Align.CENTER
        val tw = paint.measureText(label) + 16 * d
        val ly = if (t > 40 * d) t - 12 * d else b + 22 * d
        paint.color = 0xCC101A14.toInt(); c.drawRoundRect(l + ss / 2 - tw / 2, ly - 16 * d, l + ss / 2 + tw / 2, ly + 6 * d, 8 * d, 8 * d, paint)
        paint.color = Color.WHITE; c.drawText(label, l + ss / 2, ly, paint)
        paint.textAlign = Paint.Align.LEFT
    }
}


/** Papan kecil untuk jendela Review: bidak sebagai lencana huruf, sorotan langkah, panah merah (dimainkan) dan biru (lebih baik). */
class MiniBoardView(c: Context) : View(c) {
    private var pos: Pos? = null
    private var white = true
    private var played: Move? = null
    private var better: Move? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    fun set(p: Pos, whiteBottom: Boolean, played: Move?, better: Move?) {
        pos = p; white = whiteBottom; this.played = played; this.better = better; invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = View.MeasureSpec.getSize(w)
        setMeasuredDimension(s, s)
    }

    private fun col(i: Int) = if (white) i and 7 else 7 - (i and 7)
    private fun row(i: Int) = if (white) i shr 3 else 7 - (i shr 3)

    override fun onDraw(c: Canvas) {
        val p = pos ?: return
        val sq = width / 8f
        paint.style = Paint.Style.FILL
        for (i in 0 until 64) {
            paint.color = if (((i and 7) + (i shr 3)) % 2 == 0) 0xFFE7EDD8.toInt() else 0xFF5E8A6E.toInt()
            val x = col(i) * sq; val y = row(i) * sq
            c.drawRect(x, y, x + sq, y + sq, paint)
        }
        played?.let { m ->
            paint.color = 0x66FFEB3B
            for (i in intArrayOf(m.f, m.t)) { val x = col(i) * sq; val y = row(i) * sq; c.drawRect(x, y, x + sq, y + sq, paint) }
        }
        paint.typeface = Typeface.DEFAULT_BOLD; paint.textAlign = Paint.Align.CENTER
        for (i in 0 until 64) {
            val pc = p.b[i]
            if (pc == '.') continue
            val cxp = (col(i) + 0.5f) * sq; val cyp = (row(i) + 0.5f) * sq
            val w = pc.isUpperCase()
            paint.style = Paint.Style.FILL; paint.color = if (w) 0xFFF2F2F2.toInt() else 0xFF111111.toInt()
            c.drawCircle(cxp, cyp, sq * 0.38f, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = sq * 0.05f; paint.color = if (w) 0xFF202020.toInt() else 0xFFE0E0E0.toInt()
            c.drawCircle(cxp, cyp, sq * 0.38f, paint)
            paint.style = Paint.Style.FILL; paint.color = if (w) 0xFF101010.toInt() else 0xFFF2F2F2.toInt()
            paint.textSize = sq * 0.46f
            c.drawText(pc.uppercaseChar().toString(), cxp, cyp + paint.textSize * 0.35f, paint)
        }
        val pl = played; val bt = better
        if (bt != null && (pl == null || pl.f != bt.f || pl.t != bt.t)) arrow(c, bt, 0xE62979FF.toInt(), sq)
        if (pl != null) arrow(c, pl, 0xE6E53935.toInt(), sq)
    }

    private fun arrow(c: Canvas, m: Move, color: Int, sq: Float) {
        val x1 = (col(m.f) + 0.5f) * sq; val y1 = (row(m.f) + 0.5f) * sq
        val x2 = (col(m.t) + 0.5f) * sq; val y2 = (row(m.t) + 0.5f) * sq
        val len = Math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()).toFloat()
        if (len < 1f) return
        val ux = (x2 - x1) / len; val uy = (y2 - y1) / len
        val w = sq * 0.16f; val h = w * 2.4f
        paint.color = color; paint.style = Paint.Style.STROKE; paint.strokeWidth = w
        c.drawLine(x1, y1, x2 - ux * h * 0.85f, y2 - uy * h * 0.85f, paint)
        val tip = Path().apply {
            moveTo(x2, y2)
            lineTo(x2 - ux * h - uy * h * 0.62f, y2 - uy * h + ux * h * 0.62f)
            lineTo(x2 - ux * h + uy * h * 0.62f, y2 - uy * h - ux * h * 0.62f)
            close()
        }
        paint.style = Paint.Style.FILL; c.drawPath(tip, paint)
    }
}
