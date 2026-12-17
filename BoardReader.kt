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
