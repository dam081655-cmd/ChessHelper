package com.chesshelper

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64

/**
 * Mengenali bidak dengan "belajar" dari posisi awal, jadi tidak tergantung tema aplikasi catur.
 * Latar tiap warna kotak dipelajari dari baris kosong (rank 3-6), lalu bidak = bagian yang beda dari latar.
 * Bentuk bidak diisi penuh (siluet) supaya bidak putih di kotak terang dan gelap tetap terlihat sama,
 * dan paku/tekstur/label koordinat milik papan tidak dianggap bidak.
 */
class BoardReader {
    companion object {
        const val G = 14      // resolusi siluet G x G
        const val K = 3       // tiap sel siluet dicuplik K x K titik
        const val F = G * K
        const val MIN_COV = 0.15f
        const val SYM = "PNBRQKpnbrqk."
    }
    class Feat(val sil: BooleanArray, val lum: Float, val cov: Float)

    private val tpl = HashMap<Char, Feat>()
    private var ref: Array<FloatArray>? = null
    private var thr = 90f
    val ready: Boolean get() = tpl.size >= 4 && tpl.containsKey('K') && tpl.containsKey('k') && ref != null

    private val use = BooleanArray(F * F)   // titik yang dipakai (pojok label koordinat dibuang)
    private val ringIdx: IntArray

    init {
        val ri = ArrayList<Int>()
        for (y in 0 until F) for (x in 0 until F) {
            val tl = y < K * 3 && x < K * 2
            val br = y >= F - K * 2 && x >= F - K * 2
            use[y * F + x] = !(tl || br)
            val edge = y < K * 2 || y >= F - K * 2 || x < K * 2 || x >= F - K * 2
            if (edge && !tl && !br) ri.add(y * F + x)
        }
        ringIdx = ri.toIntArray()
    }

    private fun par(i: Int) = ((i and 7) + (i shr 3)) and 1

    private fun px(b: Bitmap, x: Float, y: Float) =
        b.getPixel(x.toInt().coerceIn(0, b.width - 1), y.toInt().coerceIn(0, b.height - 1))

    /** F x F cuplikan warna (RGB) dari satu kotak. */
    private fun sample(bmp: Bitmap, x0: Float, y0: Float, s: Float): FloatArray {
        val o = FloatArray(F * F * 3)
        for (gy in 0 until F) for (gx in 0 until F) {
            val c = px(bmp, x0 + (0.08f + 0.84f * (gx + 0.5f) / F) * s, y0 + (0.08f + 0.84f * (gy + 0.5f) / F) * s)
            val j = (gy * F + gx) * 3
            o[j] = Color.red(c).toFloat(); o[j + 1] = Color.green(c).toFloat(); o[j + 2] = Color.blue(c).toFloat()
        }
        return o
    }

    /** Selisih warna terhadap latar. Pergeseran warna seragam (kotak yang di-highlight) dibuang lewat median tepi kotak. */
    private fun diff(p: FloatArray, r: FloatArray): FloatArray {
        val n = ringIdx.size
        val tmp = FloatArray(n)
        val sh = FloatArray(3)
        for (c in 0..2) {
            for (k in 0 until n) { val j = ringIdx[k] * 3 + c; tmp[k] = p[j] - r[j] }
            tmp.sort(); sh[c] = tmp[n / 2]
        }
        val d = FloatArray(F * F)
        for (j in 0 until F * F) {
            if (!use[j]) continue
            val q = j * 3
            d[j] = Math.abs(p[q] - r[q] - sh[0]) + Math.abs(p[q + 1] - r[q + 1] - sh[1]) + Math.abs(p[q + 2] - r[q + 2] - sh[2])
        }
        return d
    }

    private fun cells(d: FloatArray): BooleanArray {
        val m = BooleanArray(G * G)
        for (gy in 0 until G) for (gx in 0 until G) {
            var on = false
            for (ky in 0 until K) for (kx in 0 until K) if (d[(gy * K + ky) * F + gx * K + kx] > thr) on = true
            m[gy * G + gx] = on
        }
        return m
    }

    /** Isi bagian dalam bidak: tiap baris diisi dari sel pertama sampai terakhir. */
    private fun fill(m: BooleanArray): BooleanArray {
        val o = m.copyOf()
        for (gy in 0 until G) {
            var a = -1; var b = -1
            for (gx in 0 until G) if (m[gy * G + gx]) { if (a < 0) a = gx; b = gx }
            if (a >= 0 && b > a) for (gx in a..b) o[gy * G + gx] = true
        }
        return o
    }

    private fun feat(p: FloatArray, par: Int): Feat {
        val raw = cells(diff(p, ref!![par]))
        var n = 0
        for (v in raw) if (v) n++
        val sil = fill(raw)
        var sum = 0f; var cnt = 0
        for (gy in 0 until F) for (gx in 0 until F) if (sil[(gy / K) * G + gx / K]) {
            val q = (gy * F + gx) * 3
            sum += 0.299f * p[q] + 0.587f * p[q + 1] + 0.114f * p[q + 2]; cnt++
        }
        return Feat(sil, if (cnt > 0) sum / cnt / 255f else 0f, n / (G * G).toFloat())
    }

    /** "awal" = belajar penuh dari posisi awal, "tengah" = kalibrasi ulang di tengah game (templat bidak lama dipakai terus). */
    var lastMode: String = ""; private set

    /**
     * Panggil saat papan di layar masih posisi awal. Mengembalikan warna yang dipakai (true = putih di bawah).
     * forced != null: pakai itu. null: tebak dari terang bidak (bagian bawah lebih terang = putih di bawah),
     * kalau tidak yakin pakai fallback.
     * Kalau papan BUKAN posisi awal tapi bidak sudah pernah dipelajari: otomatis kalibrasi ulang di tengah game
     * (lihat refreshBackground), tidak perlu mulai dari awal.
     */
    fun learn(bmp: Bitmap, x: Float, y: Float, s: Float, forced: Boolean?, fallback: Boolean): Boolean {
        // kalau gagal (mis. bukan posisi awal), hasil belajar yang lama JANGAN rusak
        val oldRef = ref; val oldThr = thr; val oldTpl = HashMap(tpl)
        lastMode = "awal"
        try {
            return learnInner(bmp, x, y, s, forced, fallback)
        } catch (e: Throwable) {
            ref = oldRef; thr = oldThr; tpl.clear(); tpl.putAll(oldTpl)
            // Sudah pernah belajar, tapi papan sekarang bukan posisi awal: tidak perlu mulai dari awal.
            // Cukup segarkan warna latar kotak dari papan sekarang, bentuk bidak yang tersimpan tetap dipakai.
            if (e is IllegalStateException && oldTpl.size >= 4 && oldRef != null) {
                if (refreshBackground(bmp, x, y, s)) {
                    val w = forced ?: detectWhite(bmp, x, y, s) ?: fallback
                    if (Engine.sanity(read(bmp, x, y, s, w)) == null) { lastMode = "tengah"; return w }
                    ref = oldRef; thr = oldThr
                    throw IllegalStateException("Kalibrasi ulang di tengah game belum berhasil (bacaan papan masih janggal). Cek dulu garis papan lewat tombol Papan. Kalau tema/ukuran bidak aplikasi catur berubah, buka game baru atau papan analisis (posisi awal) lalu tekan Belajar.")
                }
            }
            throw e
        }
    }

    /**
     * Belajar di TENGAH game: latar tiap warna kotak dihitung ulang dari papan sekarang (median tiap titik di antara
     * 32 kotak sewarna; bidak hanya menutup sebagian kecil kotak, jadi median = warna papan kosong).
     * Bentuk bidak (templat) tidak diubah.
     */
    fun refreshBackground(bmp: Bitmap, x: Float, y: Float, s: Float): Boolean {
        if (tpl.size < 4) return false
        val sq = s / 8
        val smp = Array(64) { i -> sample(bmp, x + (i and 7) * sq, y + (i shr 3) * sq, sq) }
        val r = Array(2) { FloatArray(F * F * 3) }
        val tmp = FloatArray(32)
        for (p in 0..1) {
            val idx = (0 until 64).filter { par(it) == p }
            val n = idx.size
            for (k in 0 until F * F * 3) {
                for (j in 0 until n) tmp[j] = smp[idx[j]][k]
                java.util.Arrays.sort(tmp, 0, n)
                r[p][k] = tmp[n / 2]
            }
        }
        ref = r
        return true
    }

    /** Simpan hasil belajar sebagai teks (untuk disimpan permanen). */
    fun save(): String? {
        val r = ref ?: return null
        if (tpl.size < 4) return null
        val sb = StringBuilder()
        sb.append(thr).append('|')
        for (p in 0..1) {
            val bytes = ByteArray(r[p].size) { r[p][it].toInt().coerceIn(0, 255).toByte() }
            sb.append(Base64.encodeToString(bytes, Base64.NO_WRAP)).append('|')
        }
        for ((c, t) in tpl) {
            sb.append(c).append(':').append(t.lum).append(':')
            for (v in t.sil) sb.append(if (v) '1' else '0')
            sb.append(';')
        }
        return sb.toString()
    }

    /** Muat hasil belajar yang tersimpan. true kalau berhasil. */
    fun load(s: String): Boolean {
        try {
            val parts = s.split('|')
            if (parts.size < 4) return false
            val t = parts[0].toFloat()
            val r = Array(2) { p ->
                val b = Base64.decode(parts[1 + p], Base64.NO_WRAP)
                FloatArray(b.size) { (b[it].toInt() and 255).toFloat() }
            }
            if (r[0].size != F * F * 3 || r[1].size != F * F * 3) return false
            val m = HashMap<Char, Feat>()
            for (e in parts[3].split(';')) {
                if (e.isEmpty()) continue
                val q = e.split(':')
                val bits = q[2]
                if (bits.length != G * G) return false
                m[q[0][0]] = Feat(BooleanArray(G * G) { bits[it] == '1' }, q[1].toFloat(), 1f)
            }
            if (m.size < 4) return false
            thr = t; ref = r; tpl.clear(); tpl.putAll(m)
            return true
        } catch (e: Throwable) { return false }
    }

    private fun learnInner(bmp: Bitmap, x: Float, y: Float, s: Float, forced: Boolean?, fallback: Boolean): Boolean {
        val sq = s / 8
        val smp = Array(64) { i -> sample(bmp, x + (i and 7) * sq, y + (i shr 3) * sq, sq) }
        // latar = rata-rata kotak kosong (baris 3-6 di posisi awal), terpisah untuk kotak terang dan gelap
        val sum = Array(2) { FloatArray(F * F * 3) }
        val num = IntArray(2)
        for (i in 16 until 48) {
            val p = par(i); val a = smp[i]; val t = sum[p]
            for (k in a.indices) t[k] += a[k]
            num[p]++
        }
        val r = Array(2) { p -> FloatArray(F * F * 3) { sum[p][it] / num[p] } }
        ref = r
        // ambang dari noise kotak kosong
        val noise = FloatArray(32 * F * F); var nn = 0
        for (i in 16 until 48) {
            val d = diff(smp[i], r[par(i)])
            for (j in d.indices) if (use[j]) noise[nn++] = d[j]
        }
        java.util.Arrays.sort(noise, 0, nn)
        thr = (1.3f * noise[((nn - 1) * 0.995f).toInt()]).coerceIn(80f, 160f)

        val fs = HashMap<Int, Feat>()
        for (i in 0 until 64) if (i < 16 || i >= 48) fs[i] = feat(smp[i], par(i))
        fun avg(rows: IntRange): Float {
            var t = 0f
            for (row in rows) for (c in 0 until 8) t += fs[row * 8 + c]!!.lum
            return t / (8 * (rows.last - rows.first + 1))
        }
        val dl = avg(6..7) - avg(0..1)
        val white = forced ?: (if (Math.abs(dl) > 0.12f) dl > 0 else fallback)

        val lay = "rnbqkbnrpppppppp" + ".".repeat(32) + "PPPPPPPPRNBQKBNR"
        val arr = if (white) lay else lay.reversed()
        var weak = 0
        val votes = HashMap<Char, IntArray>(); val cnt = HashMap<Char, Int>(); val lums = HashMap<Char, Float>()
        for (i in 0 until 64) {
            val c = arr[i]
            if (c == '.') continue
            val f = fs[i]!!
            if (f.cov < MIN_COV) weak++
            val v = votes.getOrPut(c) { IntArray(G * G) }
            for (k in 0 until G * G) if (f.sil[k]) v[k]++
            cnt[c] = (cnt[c] ?: 0) + 1
            lums[c] = (lums[c] ?: 0f) + f.lum
        }
        tpl.clear()
        if (weak > 3) throw IllegalStateException("Belajar harus di POSISI AWAL (belum ada langkah), tapi papan sekarang bukan posisi awal ($weak bidak tidak ada). Buka game baru atau papan analisis, tekan Belajar sekali; hasilnya tersimpan dan bisa dipakai di tengah game.")
        for ((c, v) in votes) {
            val n = cnt[c]!!
            tpl[c] = Feat(BooleanArray(G * G) { v[it] * 2 >= n }, lums[c]!! / n, 1f)
        }
        return white
    }

    /** Huruf bidak yang belum punya templat (dipakai untuk memberi tahu pengguna setelah Belajar manual). */
    fun missing(): String = "PNBRQKpnbrqk".filter { !tpl.containsKey(it) }

    /**
     * Belajar MANUAL, bisa di tengah game. labels = 64 huruf urutan layar (0 = kiri atas), '.' = tidak ditandai.
     * Latar kotak = median 32 kotak sewarna (bidak hanya menutup sebagian kecil). Bentuk bidak = suara terbanyak
     * dari kotak yang ditandai. Warna lawan yang belum ditandai dibuat dari bentuk yang sama dengan kecerahan disesuaikan.
     * Templat lama yang tidak ditandai ulang tetap dipakai. Gagal = hasil lama tidak berubah.
     */
    fun learnManual(bmp: Bitmap, x: Float, y: Float, s: Float, labels: CharArray) {
        var nw = 0; var nb = 0
        for (c in labels) { if (c == '.') continue; if (c.isUpperCase()) nw++ else nb++ }
        if (nw == 0 || nb == 0) throw IllegalStateException("Tandai minimal satu bidak putih dan satu bidak hitam.")
        val oldRef = ref; val oldThr = thr; val oldTpl = HashMap(tpl)
        try {
            val sq = s / 8
            val smp = Array(64) { i -> sample(bmp, x + (i and 7) * sq, y + (i shr 3) * sq, sq) }
            val r = Array(2) { FloatArray(F * F * 3) }
            val tmp = FloatArray(32)
            for (p in 0..1) {
                val idx = (0 until 64).filter { par(it) == p }
                for (k in 0 until F * F * 3) {
                    for (j in idx.indices) tmp[j] = smp[idx[j]][k]
                    java.util.Arrays.sort(tmp, 0, idx.size)
                    r[p][k] = tmp[idx.size / 2]
                }
            }
            ref = r
            // ambang: median dari noise tiap kotak yang tidak ditandai (kebanyakan kosong)
            val per = ArrayList<Float>()
            for (i in 0 until 64) {
                if (labels[i] != '.') continue
                val d = diff(smp[i], r[par(i)])
                val v = ArrayList<Float>()
                for (j in d.indices) if (use[j]) v.add(d[j])
                v.sort(); per.add(v[((v.size - 1) * 0.995f).toInt()])
            }
            if (per.isNotEmpty()) { per.sort(); thr = (1.3f * per[per.size / 2]).coerceIn(80f, 160f) }
            val votes = HashMap<Char, IntArray>(); val cnt = HashMap<Char, Int>(); val lums = HashMap<Char, Float>()
            for (i in 0 until 64) {
                val c = labels[i]
                if (c == '.') continue
                if (SYM.indexOf(c) < 0) continue
                val f = feat(smp[i], par(i))
                if (f.cov < MIN_COV) {
                    val name = "" + ('a' + (i and 7)) + (8 - (i shr 3))
                    throw IllegalStateException("Kotak yang kamu tandai ($name) kelihatannya kosong atau terlalu mirip latar. Hapus tandanya atau pastikan papan di layar sama dengan saat ditandai.")
                }
                val v = votes.getOrPut(c) { IntArray(G * G) }
                for (k in 0 until G * G) if (f.sil[k]) v[k]++
                cnt[c] = (cnt[c] ?: 0) + 1
                lums[c] = (lums[c] ?: 0f) + f.lum
            }
            tpl.clear(); tpl.putAll(oldTpl)
            val fresh = HashMap<Char, Feat>()
            for ((c, v) in votes) {
                val n = cnt[c]!!
                val ft = Feat(BooleanArray(G * G) { v[it] * 2 >= n }, lums[c]!! / n, 1f)
                fresh[c] = ft; tpl[c] = ft
            }
            // selisih kecerahan rata-rata putih vs hitam dari contoh yang ditandai (kalau ada keduanya)
            fun avgL(up: Boolean): Float? {
                var t = 0f; var n = 0
                for ((c, f) in fresh) if (c.isUpperCase() == up) { t += f.lum; n++ }
                return if (n > 0) t / n else null
            }
            val lw = avgL(true); val lb = avgL(false)
            if (lw != null && lb != null) {
                for ((c, f) in fresh) {
                    val o = if (c.isUpperCase()) c.lowercaseChar() else c.uppercaseChar()
                    if (fresh.containsKey(o)) continue
                    val delta = if (c.isUpperCase()) lb - lw else lw - lb
                    tpl[o] = Feat(f.sil, (f.lum + delta).coerceIn(0f, 1f), 1f)
                }
            }
            if (!ready) throw IllegalStateException("Raja putih dan raja hitam belum ada contohnya. Tandai minimal satu raja tiap warna, atau satu bidak putih dan satu hitam yang jenisnya sama dengan raja.")
        } catch (e: Throwable) {
            ref = oldRef; thr = oldThr; tpl.clear(); tpl.putAll(oldTpl)
            throw e
        }
    }

    class Orient(val white: Boolean, val strength: Float)

    /** Tebak warna pemain dari susunan bidak di layar. true = putih di bawah, null = tidak yakin (mis. endgame). */
    fun detectWhite(bmp: Bitmap, x: Float, y: Float, s: Float): Boolean? = detectOrient(bmp, x, y, s)?.white

    /** Sama seperti detectWhite, tapi bawa juga kekuatan tebakan (selisih rata-rata baris putih vs hitam; posisi awal sekitar 6). */
    fun detectOrient(bmp: Bitmap, x: Float, y: Float, s: Float): Orient? =
        orientationOf(read(bmp, x, y, s, true))

    private fun orientationOf(screen: CharArray): Orient? {
        var w = 0; var b = 0; var wr = 0; var br = 0
        for (i in 0 until 64) {
            val c = screen[i]
            if (c == '.') continue
            if (c.isUpperCase()) { w++; wr += i shr 3 } else { b++; br += i shr 3 }
        }
        if (w + b < 20 || w == 0 || b == 0) return null
        val d = wr.toFloat() / w - br.toFloat() / b
        return if (Math.abs(d) < 1.5f) null else Orient(d > 0, Math.abs(d))
    }

    /** Kecerahan rata-rata latar kotak (parity 0 = terang, 1 = gelap) yang dipelajari. */
    private fun refLum(p: Int): Float {
        val r = ref!![p]
        var s = 0f; var n = 0; var k = 0
        while (k + 2 < r.size) { s += 0.299f * r[k] + 0.587f * r[k + 1] + 0.114f * r[k + 2]; n++; k += 3 }
        return if (n > 0) s / n else 1f
    }

    /**
     * true kalau papan di layar jauh lebih gelap/terang dari warna latar yang dipelajari: ada lapisan redup (dialog, animasi
     * take-back, menu) di atas papan, atau tema papan berubah. Bidak yang terbaca saat itu tidak boleh dipercaya, jadi
     * pemanggil menunggu. Median per warna kotak dipakai supaya sorotan 2 kotak dan beberapa bidak tidak berpengaruh.
     */
    fun dimmed(bmp: Bitmap, x: Float, y: Float, s: Float): Boolean {
        if (ref == null) return false
        val sq = s / 8
        val lum = Array(2) { FloatArray(32) }; val n = IntArray(2)
        for (i in 0 until 64) {
            var sum = 0f
            for (t in 0..3) {
                val fx = if (t and 1 == 0) 0.12f else 0.88f
                val fy = if (t < 2) 0.12f else 0.88f
                val c = px(bmp, x + (i and 7) * sq + fx * sq, y + (i shr 3) * sq + fy * sq)
                sum += 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            }
            val p = par(i)
            lum[p][n[p]++] = sum / 4f
        }
        for (p in 0..1) {
            java.util.Arrays.sort(lum[p], 0, n[p])
            val med = lum[p][n[p] / 2]
            val ratio = med / maxOf(1f, refLum(p))
            if (ratio < 0.85f || ratio > 1.18f) return true
        }
        return false
    }

    /** Seberapa kuat kotak ini di-highlight (jumlah pergeseran warna tepi kotak terhadap latar polos). */
    private fun shiftMag(p: FloatArray, r: FloatArray): Float {
        val n = ringIdx.size
        val tmp = FloatArray(n)
        var tot = 0f
        for (c in 0..2) {
            for (k in 0 until n) { val j = ringIdx[k] * 3 + c; tmp[k] = p[j] - r[j] }
            tmp.sort(); tot += Math.abs(tmp[n / 2])
        }
        return tot
    }

    /**
     * Tebak giliran dari highlight langkah terakhir (2 kotak berwarna): bidak yang ada di kotak tujuan
     * milik pihak yang baru jalan, jadi giliran sekarang pihak lawannya.
     * true = giliran putih, false = giliran hitam, null = tidak yakin (highlight tidak ada/ambigu).
     * b = hasil read() (urutan standar).
     */
    fun whiteToMove(bmp: Bitmap, x: Float, y: Float, s: Float, white: Boolean, b: CharArray): Boolean? {
        val r = ref ?: return null
        val sq = s / 8
        val hl = ArrayList<Int>()
        for (i in 0 until 64) {
            val sh = shiftMag(sample(bmp, x + (i and 7) * sq, y + (i shr 3) * sq, sq), r[par(i)])
            if (sh > 70f) hl.add(if (white) i else 63 - i)
        }
        if (hl.size != 2) return null
        val a = b[hl[0]]; val c = b[hl[1]]
        val moved = if (a != '.' && c == '.') a else if (c != '.' && a == '.') c else return null
        return !moved.isUpperCase()
    }

    /** Biaya menganggap kotak berisi c (kecil = cocok). '.' = kosong. */
    private fun costOf(f: Feat, c: Char): Float {
        if (c == '.') return if (f.cov < MIN_COV) 0f else 0.5f
        val t = tpl[c] ?: return 1f
        var dc = 0
        for (k in 0 until G * G) if (f.sil[k] != t.sil[k]) dc++
        val sc = dc / (G * G).toFloat() + Math.abs(f.lum - t.lum) * 0.8f
        return if (f.cov < MIN_COV) maxOf(sc, 0.6f) else sc
    }

    /** Cocokkan satu kotak dengan templat. ban = huruf bidak yang tidak boleh dipilih. Hasil (huruf, skor; skor kecil = yakin). */
    private fun match(f: Feat, ban: String = ""): Pair<Char, Float> {
        if (f.cov < MIN_COV) return Pair('.', 0f)
        var ch = '.'; var best = 0.5f
        for ((c, t) in tpl) {
            if (ban.indexOf(c) >= 0) continue
            var dc = 0
            for (k in 0 until G * G) if (f.sil[k] != t.sil[k]) dc++
            val sc = dc / (G * G).toFloat() + Math.abs(f.lum - t.lum) * 0.8f
            if (sc < best) { best = sc; ch = c }
        }
        return Pair(ch, if (ch == '.') 0f else best)
    }

    /**
     * Satu kali baca papan: huruf (urutan standar, 0 = a8) plus seberapa yakin tiap kotak.
     * Dipakai untuk mencocokkan bacaan dengan posisi sebelumnya, jadi salah baca satu bidak
     * (mis. bidak yang sedang diangkat/transparan, atau kotak yang disorot) bisa dikoreksi otomatis.
     */
    inner class Scan(val b: CharArray, private val feats: Array<Feat>) {
        private val tab = FloatArray(64 * 13)
        private val low = FloatArray(64)
        private var built = false
        private fun build() {
            for (i in 0 until 64) {
                var m = Float.MAX_VALUE
                for (k in 0 until 13) {
                    val v = costOf(feats[i], SYM[k]); tab[i * 13 + k] = v
                    if (v < m) m = v
                }
                low[i] = m
            }
            built = true
        }
        /** Seberapa JELEK kalau kotak i dianggap berisi c, dibanding tebakan terbaik kotak itu. 0 = sama bagusnya. */
        fun penalty(i: Int, c: Char): Float {
            if (!built) build()
            val k = SYM.indexOf(c)
            return if (k < 0) 1f else tab[i * 13 + k] - low[i]
        }
    }

    fun scan(bmp: Bitmap, x: Float, y: Float, s: Float, white: Boolean): Scan {
        val sq = s / 8
        val feats = Array(64) { i -> feat(sample(bmp, x + (i and 7) * sq, y + (i shr 3) * sq, sq), par(i)) }
        val out = readFeats(feats, white)
        val std = Array(64) { j -> feats[if (white) j else 63 - j] }
        return Scan(out, std)
    }

    /** Hasil dalam urutan standar: indeks 0 = a8, 63 = h1. */
    fun read(bmp: Bitmap, x: Float, y: Float, s: Float, white: Boolean): CharArray {
        val sq = s / 8
        val feats = Array(64) { i -> feat(sample(bmp, x + (i and 7) * sq, y + (i shr 3) * sq, sq), par(i)) }
        return readFeats(feats, white)
    }

    private fun readFeats(feats: Array<Feat>, white: Boolean): CharArray {
        val ch = CharArray(64) { '.' }
        val sc = FloatArray(64)
        for (i in 0 until 64) { val m = match(feats[i]); ch[i] = m.first; sc[i] = m.second }
        // Perbaikan bacaan yang mustahil menurut aturan catur (salah baca satu bidak tidak boleh merusak seluruh papan):
        // 1) pion tidak mungkin di baris pertama/terakhir -> pilih bidak lain yang paling mirip
        for (i in 0 until 64) if ((i < 8 || i >= 56) && ch[i].lowercaseChar() == 'p') {
            val m = match(feats[i], "Pp"); ch[i] = m.first; sc[i] = m.second
        }
        // 2) batas jumlah: raja 1, pion 8 per warna. Yang kelebihan = yang paling tidak yakin, dicocokkan ulang tanpa huruf itu
        fun limit(c: Char, max: Int) {
            val idx = (0 until 64).filter { ch[it] == c }.sortedBy { sc[it] }
            for (j in max until idx.size) {
                val i = idx[j]
                val m = match(feats[i], c.toString()); ch[i] = m.first; sc[i] = m.second
            }
        }
        limit('K', 1); limit('k', 1); limit('P', 8); limit('p', 8)
        // 3) jumlah bidak per warna tidak boleh melebihi 16 (pion + bidak ekstra <= 8). Kelebihan = yang paling tidak yakin, cocokkan ulang
        for (up in booleanArrayOf(true, false)) {
            fun n(t: Char): Int { val u = if (up) t.uppercaseChar() else t; var k = 0; for (x in ch) if (x == u) k++; return k }
            var guard = 0
            while (guard++ < 24) {
                val extra = maxOf(0, n('q') - 1) + maxOf(0, n('r') - 2) + maxOf(0, n('b') - 2) + maxOf(0, n('n') - 2)
                if (n('p') + extra <= 8) break
                var worst = -1
                for (i in 0 until 64) {
                    val c = ch[i]
                    if (c == '.' || c.isUpperCase() != up) continue
                    val over = when (c.lowercaseChar()) {
                        'q' -> n('q') > 1; 'r' -> n('r') > 2; 'b' -> n('b') > 2; 'n' -> n('n') > 2
                        else -> false
                    }
                    if (over && (worst < 0 || sc[i] > sc[worst])) worst = i
                }
                if (worst < 0) break
                val m = match(feats[worst], ch[worst].toString()); ch[worst] = m.first; sc[worst] = m.second
            }
        }
        limit('K', 1); limit('k', 1); limit('P', 8); limit('p', 8)
        val out = CharArray(64) { '.' }
        for (i in 0 until 64) out[if (white) i else 63 - i] = ch[i]
        return out
    }
}

/** Mencari papan catur (pola kotak selang-seling 8x8) di screenshot. */
object BoardFinder {
    class Box(val x: Float, val y: Float, val s: Float)

    private fun dist(a: Int, b: Int) =
        Math.abs((a shr 16 and 255) - (b shr 16 and 255)) + Math.abs((a shr 8 and 255) - (b shr 8 and 255)) + Math.abs((a and 255) - (b and 255))

    /** Versi cepat: seluruh pencarian dikerjakan di Rust. Kalau native tidak ada atau gagal, jatuh ke versi Kotlin. */
    fun findBitmap(bmp: android.graphics.Bitmap): Box? {
        if (Native.ok) {
            try {
                val w = bmp.width; val h = bmp.height
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                val r = Native.nFindBoard(px, w, h)
                if (r != null) return if (r.size >= 3) Box(r[0], r[1], r[2]) else null
            } catch (_: Throwable) { }
        }
        return find(bmp.width, bmp.height) { x, y -> bmp.getPixel(x, y) }
    }

    /** Dua tahap: teliti dulu, kalau gagal tahap longgar (papan lebih kecil, kontras rendah, atau bertekstur). */
    fun find(w: Int, h: Int, get: (Int, Int) -> Int): Box? =
        pass(w, h, get, 45, 30, 45, 60, 70, 185) ?: pass(w, h, get, 30, 16, 26, 85, 100, 150)

    private fun pass(w: Int, h: Int, get: (Int, Int) -> Int, minPct: Int, pairTh: Int, colTh: Int, tolPct: Int, tolCap: Int, minOk: Int): Box? {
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
        for (s in minSide downTo minSide * minPct / 100) {
            val c = s / 8f
            val off = IntArray(16) { (c * (it / 2 + (if (it % 2 == 0) 0.13f else 0.87f))).toInt() }
            for (y in 0..dh - s) for (x in 0..dw - s) {
                // saringan cepat: dua kotak bersebelahan harus beda warna
                if (dist(img[(y + off[0]) * dw + x + off[0]], img[(y + off[0]) * dw + x + off[2]]) < pairTh &&
                    dist(img[(y + off[6]) * dw + x + off[6]], img[(y + off[6]) * dw + x + off[8]]) < pairTh) continue
                n[0] = 0; n[1] = 0
                for (r in 2..5) for (q in 0 until 8) {
                    val k = (r + q) and 1
                    cls[k][n[k]++] = img[(y + off[r * 2]) * dw + x + off[q * 2]]
                    cls[k][n[k]++] = img[(y + off[r * 2 + 1]) * dw + x + off[q * 2 + 1]]
                }
                val a = median(cls[0], n[0]); val b = median(cls[1], n[1])
                if (dist(a, b) < colTh) continue
                val tol = minOf(tolCap, dist(a, b) * tolPct / 100)
                var ok = 0
                for (r in 0 until 8) for (q in 0 until 8) {
                    val ref = if ((r + q) and 1 == 0) a else b
                    for (j in 0..1) for (i in 0..1)
                        if (dist(img[(y + off[r * 2 + j]) * dw + x + off[q * 2 + i]], ref) < tol) ok++
                }
                if (ok > best) { best = ok; bx = x; by = y; bs = s }
            }
        }
        if (best < minOk) return null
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
