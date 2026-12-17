package com.chesshelper

import android.graphics.Bitmap
import android.graphics.Color

/** Mengenali bidak dengan "belajar" dari posisi awal, jadi tidak tergantung tema aplikasi catur. */
class BoardReader {
    companion object { const val G = 14 }
    class Feat(val mask: BooleanArray, val lum: Float, val cov: Float)

    private val tpl = HashMap<Char, Feat>()
    val ready: Boolean get() = tpl.size == 12

    private fun px(b: Bitmap, x: Float, y: Float) =
        b.getPixel(x.toInt().coerceIn(0, b.width - 1), y.toInt().coerceIn(0, b.height - 1))

    private fun feat(bmp: Bitmap, x0: Float, y0: Float, s: Float): Feat {
        val cs = intArrayOf(
            px(bmp, x0 + .05f * s, y0 + .05f * s), px(bmp, x0 + .95f * s, y0 + .05f * s),
            px(bmp, x0 + .05f * s, y0 + .95f * s), px(bmp, x0 + .95f * s, y0 + .95f * s)
        )
        fun med(sel: (Int) -> Int): Int { val v = cs.map(sel).sorted(); return (v[1] + v[2]) / 2 }
        val br = med { Color.red(it) }; val bg = med { Color.green(it) }; val bb = med { Color.blue(it) }
        val mask = BooleanArray(G * G)
        var n = 0; var lum = 0f
        for (gy in 0 until G) for (gx in 0 until G) {
            val c = px(bmp, x0 + (0.08f + 0.84f * (gx + 0.5f) / G) * s, y0 + (0.08f + 0.84f * (gy + 0.5f) / G) * s)
            val d = Math.abs(Color.red(c) - br) + Math.abs(Color.green(c) - bg) + Math.abs(Color.blue(c) - bb)
            if (d > 70) {
                mask[gy * G + gx] = true; n++
                lum += (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
            }
        }
        return Feat(mask, if (n > 0) lum / n else 0f, n / (G * G).toFloat())
    }

    /** Panggil saat papan di layar masih posisi awal. white = kamu main putih (putih di bawah). */
    fun learn(bmp: Bitmap, x: Float, y: Float, s: Float, white: Boolean) {
        val lay = "rnbqkbnrpppppppp" + ".".repeat(32) + "PPPPPPPPRNBQKBNR"
        val arr = if (white) lay else lay.reversed()
        val votes = HashMap<Char, IntArray>(); val cnt = HashMap<Char, Int>(); val lums = HashMap<Char, Float>()
        for (i in 0 until 64) {
            val c = arr[i]
            if (c == '.') continue
            val f = feat(bmp, x + (i and 7) * s / 8, y + (i shr 3) * s / 8, s / 8)
            val v = votes.getOrPut(c) { IntArray(G * G) }
            for (k in 0 until G * G) if (f.mask[k]) v[k]++
            cnt[c] = (cnt[c] ?: 0) + 1
            lums[c] = (lums[c] ?: 0f) + f.lum
        }
        tpl.clear()
        for ((c, v) in votes) {
            val n = cnt[c]!!
            tpl[c] = Feat(BooleanArray(G * G) { v[it] * 2 >= n }, lums[c]!! / n, 1f)
        }
    }

    /**
     * Tebak warna pemain dari susunan bidak di layar. true = putih di bawah, false = hitam di bawah,
     * null = tidak cukup yakin (mis. endgame), pakai hasil sebelumnya.
     */
    fun detectWhite(bmp: Bitmap, x: Float, y: Float, s: Float): Boolean? =
        orientationOf(read(bmp, x, y, s, true))

    /** Dipakai saat Belajar (belum ada template): bandingkan terang bidak 2 baris bawah vs 2 baris atas. */
    fun detectWhiteAtStart(bmp: Bitmap, x: Float, y: Float, s: Float): Boolean? {
        fun lum(rows: IntRange): Float {
            var t = 0f
            for (r in rows) for (c in 0 until 8) t += feat(bmp, x + c * s / 8, y + r * s / 8, s / 8).lum
            return t / 16
        }
        val d = lum(6..7) - lum(0..1)
        return if (Math.abs(d) < 0.08f) null else d > 0
    }

    private fun orientationOf(screen: CharArray): Boolean? {
        var w = 0; var b = 0; var wr = 0; var br = 0
        for (i in 0 until 64) {
            val c = screen[i]
            if (c == '.') continue
            if (c.isUpperCase()) { w++; wr += i shr 3 } else { b++; br += i shr 3 }
        }
        if (w + b < 20 || w == 0 || b == 0) return null
        val d = wr.toFloat() / w - br.toFloat() / b
        return if (Math.abs(d) < 1.5f) null else d > 0
    }

    /** Hasil dalam urutan standar: indeks 0 = a8, 63 = h1. */
    fun read(bmp: Bitmap, x: Float, y: Float, s: Float, white: Boolean): CharArray {
        val out = CharArray(64) { '.' }
        for (i in 0 until 64) {
            val f = feat(bmp, x + (i and 7) * s / 8, y + (i shr 3) * s / 8, s / 8)
            var ch = '.'
            if (f.cov >= 0.06f) {
                var best = 9f
                for ((c, t) in tpl) {
                    var diff = 0
                    for (k in 0 until G * G) if (f.mask[k] != t.mask[k]) diff++
                    val sc = diff / (G * G).toFloat() + Math.abs(f.lum - t.lum) * 0.8f
                    if (sc < best) { best = sc; ch = c }
                }
            }
            out[if (white) i else 63 - i] = ch
        }
        return out
    }
}

/** Mencari papan catur (pola kotak selang-seling 8x8) di screenshot. */
object BoardFinder {
    class Box(val x: Float, val y: Float, val s: Float)

    private fun dist(a: Int, b: Int) =
        Math.abs((a shr 16 and 255) - (b shr 16 and 255)) + Math.abs((a shr 8 and 255) - (b shr 8 and 255)) + Math.abs((a and 255) - (b and 255))

    fun find(w: Int, h: Int, get: (Int, Int) -> Int): Box? {
        val f = minOf(w, h) / 270f
        val dw = (w / f).toInt(); val dh = (h / f).toInt()
        val img = IntArray(dw * dh) { get(((it % dw) * f).toInt().coerceAtMost(w - 1), ((it / dw) * f).toInt().coerceAtMost(h - 1)) }
        val cls = Array(2) { IntArray(128) }
        val n = IntArray(2)
        fun median(a: IntArray, len: Int): Int {
            var out = 0
            for (sh in intArrayOf(16, 8, 0)) {
                val v = IntArray(len) { a[it] shr sh and 255 }; v.sort()
                out = out or (v[len / 2] shl sh)
            }
            return out
        }
        var best = 0; var bx = 0; var by = 0; var bs = 0
        val minSide = minOf(dw, dh)
        for (s in minSide downTo minSide * 55 / 100) {
            val c = s / 8f
            val off = IntArray(16) { (c * (it / 2 + (if (it % 2 == 0) 0.13f else 0.87f))).toInt() }
            for (y in 0..dh - s) for (x in 0..dw - s) {
                // saringan cepat: dua kotak bersebelahan harus beda warna
                if (dist(img[(y + off[0]) * dw + x + off[0]], img[(y + off[0]) * dw + x + off[2]]) < 30 &&
                    dist(img[(y + off[6]) * dw + x + off[6]], img[(y + off[6]) * dw + x + off[8]]) < 30) continue
                n[0] = 0; n[1] = 0
                for (r in 2..5) for (q in 0 until 8) {
                    val k = (r + q) and 1
                    cls[k][n[k]++] = img[(y + off[r * 2]) * dw + x + off[q * 2]]
                    cls[k][n[k]++] = img[(y + off[r * 2 + 1]) * dw + x + off[q * 2 + 1]]
                }
                val a = median(cls[0], n[0]); val b = median(cls[1], n[1])
                if (dist(a, b) < 45) continue
                val tol = minOf(70, dist(a, b) * 6 / 10)
                var ok = 0
                for (r in 0 until 8) for (q in 0 until 8) {
                    val ref = if ((r + q) and 1 == 0) a else b
                    for (j in 0..1) for (i in 0..1)
                        if (dist(img[(y + off[r * 2 + j]) * dw + x + off[q * 2 + i]], ref) < tol) ok++
                }
                if (ok > best) { best = ok; bx = x; by = y; bs = s }
            }
        }
        if (best < 185) return null
        // perhalus di resolusi asli: cari posisi garis-garis kotak yang paling tajam
        val x0 = bx * f; val y0 = by * f; val s0 = bs * f
        val m = (f * 3).toInt() + 2
        fun edge(vertical: Boolean, p: Int): Int {
            var t = 0
            for (k in 0 until 32) {
                val o = ((if (vertical) y0 else x0) + s0 * (k + 0.5f) / 32).toInt()
                t += if (vertical) {
                    val yy = o.coerceIn(0, h - 1); dist(get((p - 1).coerceIn(0, w - 1), yy), get(p.coerceIn(0, w - 1), yy))
                } else {
                    val xx = o.coerceIn(0, w - 1); dist(get(xx, (p - 1).coerceIn(0, h - 1)), get(xx, p.coerceIn(0, h - 1)))
                }
            }
            return t
        }
        var rs = s0; var rx = x0; var ry = y0; var top = -1L
        var s = s0 - m
        while (s <= s0 + m) {
            fun axis(vertical: Boolean, start: Float): Pair<Float, Long> {
                var bp = start; var bv = -1L
                for (d in -m..m) {
                    val p = Math.round(start) + d
                    var t = 0L
                    for (i in 1..7) t += edge(vertical, Math.round(p + i * s / 8))
                    if (t > bv) { bv = t; bp = p.toFloat() }
                }
                return Pair(bp, bv)
            }
            val ax = axis(true, x0); val ay = axis(false, y0)
            if (ax.second + ay.second > top) { top = ax.second + ay.second; rs = s; rx = ax.first; ry = ay.first }
            s += 1f
        }
        return Box(rx, ry, rs)
    }
}
