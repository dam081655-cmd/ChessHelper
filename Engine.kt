package com.chesshelper

class Move(val f: Int, val t: Int, val pr: Char = ' ', val fl: Char = ' ')
class Pos(val b: CharArray, val white: Boolean, val cs: String, val ep: Int)
class Result(val m: Move, val score: Int, val depth: Int)

/** Skor mat disimpan sebagai 30000 - ply. Mat dalam N langkah = 2N-1 ply. */
object Score {
    fun isMate(s: Int) = s > 29000
    fun mateIn(s: Int): Int = (30000 - s + 1) / 2
    /** Peluang menang (0..100) dari skor centipawn, rumus yang sama dengan Lichess. */
    fun winPct(s: Int): Int = when {
        s > 29000 -> 100
        s < -29000 -> 0
        else -> Math.round(50.0 + 50.0 * (2.0 / (1.0 + Math.exp(-0.00368208 * s)) - 1.0)).toInt()
    }
    fun label(s: Int): String = if (isMate(s)) "Mat ${mateIn(s)}" else "${winPct(s)}%"
}

object Engine {
    private val N8 = arrayOf(intArrayOf(-2, -1), intArrayOf(-2, 1), intArrayOf(-1, -2), intArrayOf(-1, 2), intArrayOf(1, -2), intArrayOf(1, 2), intArrayOf(2, -1), intArrayOf(2, 1))
    private val K8 = arrayOf(intArrayOf(-1, -1), intArrayOf(-1, 0), intArrayOf(-1, 1), intArrayOf(0, -1), intArrayOf(0, 1), intArrayOf(1, -1), intArrayOf(1, 0), intArrayOf(1, 1))
    private val BD = arrayOf(intArrayOf(-1, -1), intArrayOf(-1, 1), intArrayOf(1, -1), intArrayOf(1, 1))
    private val RD = arrayOf(intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, -1), intArrayOf(0, 1))
    private val QD = BD + RD
    private var nodes = 0
    private var deadline = 0L
    private var abort = false

    private fun isW(c: Char) = c != '.' && c < 'a'
    private fun v(c: Char) = when (c.lowercaseChar()) { 'p' -> 100; 'n' -> 320; 'b' -> 330; 'r' -> 500; 'q' -> 900; else -> 0 }

    fun att(b: CharArray, sq: Int, byW: Boolean): Boolean {
        if (sq < 0) return false
        val r = sq shr 3
        val f = sq and 7
        val pr = if (byW) r + 1 else r - 1
        if (pr in 0..7) for (d in intArrayOf(-1, 1)) {
            val nf = f + d
            if (nf in 0..7 && b[pr * 8 + nf] == (if (byW) 'P' else 'p')) return true
        }
        for (d in N8) {
            val nr = r + d[0]; val nf = f + d[1]
            if (nr in 0..7 && nf in 0..7 && b[nr * 8 + nf] == (if (byW) 'N' else 'n')) return true
        }
        for (d in K8) {
            val nr = r + d[0]; val nf = f + d[1]
            if (nr in 0..7 && nf in 0..7 && b[nr * 8 + nf] == (if (byW) 'K' else 'k')) return true
        }
        for (k in 0..1) {
            val ds = if (k == 0) BD else RD
            val set = if (k == 0) (if (byW) "BQ" else "bq") else (if (byW) "RQ" else "rq")
            for (d in ds) {
                var nr = r + d[0]; var nf = f + d[1]
                while (nr in 0..7 && nf in 0..7) {
                    val c = b[nr * 8 + nf]
                    if (c != '.') {
                        if (set.indexOf(c) >= 0) return true
                        break
                    }
                    nr += d[0]; nf += d[1]
                }
            }
        }
        return false
    }

    fun kAtt(b: CharArray, w: Boolean) = att(b, b.indexOf(if (w) 'K' else 'k'), !w)

    /** null = papan masuk akal. Selain itu alasan kenapa bacaan pasti salah (jangan dikirim ke engine). */
    fun sanity(b: CharArray): String? {
        val cnt = HashMap<Char, Int>()
        for (c in b) if (c != '.') cnt[c] = (cnt[c] ?: 0) + 1
        fun n(c: Char) = cnt[c] ?: 0
        if (n('K') != 1 || n('k') != 1) return "raja ${n('K')}/${n('k')}"
        for (up in booleanArrayOf(true, false)) {
            fun x(c: Char) = n(if (up) c.uppercaseChar() else c)
            val extra = maxOf(0, x('q') - 1) + maxOf(0, x('r') - 2) + maxOf(0, x('b') - 2) + maxOf(0, x('n') - 2)
            if (x('p') > 8 || x('p') + extra > 8) return "jumlah bidak ${if (up) "putih" else "hitam"} mustahil"
        }
        for (i in 0 until 64) if ((i < 8 || i >= 56) && b[i].lowercaseChar() == 'p') return "pion di baris pertama/terakhir"
        val wk = b.indexOf('K'); val bk = b.indexOf('k')
        if (Math.abs((wk shr 3) - (bk shr 3)) <= 1 && Math.abs((wk and 7) - (bk and 7)) <= 1) return "dua raja bersebelahan"
        return null
    }

    fun gen(p: Pos): ArrayList<Move> {
        val b = p.b; val w = p.white; val out = ArrayList<Move>(48)
        for (i in 0 until 64) {
            val c = b[i]
            if (c == '.' || isW(c) != w) continue
            val ty = c.lowercaseChar(); val r = i shr 3; val f = i and 7
            if (ty == 'p') {
                val d = if (w) -1 else 1; val r2 = r + d
                if (r2 < 0 || r2 > 7) continue
                val pro = r2 == (if (w) 0 else 7); val t1 = r2 * 8 + f
                if (b[t1] == '.') {
                    if (pro) { for (q in "qrbn") out.add(Move(i, t1, q)) }
                    else {
                        out.add(Move(i, t1))
                        if (r == (if (w) 6 else 1) && b[(r + 2 * d) * 8 + f] == '.') out.add(Move(i, (r + 2 * d) * 8 + f))
                    }
                }
                for (df in intArrayOf(-1, 1)) {
                    val nf = f + df
                    if (nf < 0 || nf > 7) continue
                    val t = r2 * 8 + nf
                    if (b[t] != '.' && isW(b[t]) != w) {
                        if (pro) { for (q in "qrbn") out.add(Move(i, t, q)) } else out.add(Move(i, t))
                    } else if (b[t] == '.' && t == p.ep && r == (if (w) 3 else 4) && b[r * 8 + nf] == (if (w) 'p' else 'P')) out.add(Move(i, t, ' ', 'e'))
                }
            } else if (ty == 'n' || ty == 'k') {
                for (d in if (ty == 'n') N8 else K8) {
                    val nr = r + d[0]; val nf = f + d[1]
                    if (nr < 0 || nr > 7 || nf < 0 || nf > 7) continue
                    val t = nr * 8 + nf
                    if (b[t] == '.' || isW(b[t]) != w) out.add(Move(i, t))
                }
                if (ty == 'k') {
                    fun a(s: Int) = att(b, s, !w)
                    if (w && i == 60) {
                        if (p.cs.contains('K') && b[61] == '.' && b[62] == '.' && b[63] == 'R' && !a(60) && !a(61) && !a(62)) out.add(Move(60, 62, ' ', 'c'))
                        if (p.cs.contains('Q') && b[59] == '.' && b[58] == '.' && b[57] == '.' && b[56] == 'R' && !a(60) && !a(59) && !a(58)) out.add(Move(60, 58, ' ', 'c'))
                    }
                    if (!w && i == 4) {
                        if (p.cs.contains('k') && b[5] == '.' && b[6] == '.' && b[7] == 'r' && !a(4) && !a(5) && !a(6)) out.add(Move(4, 6, ' ', 'c'))
                        if (p.cs.contains('q') && b[3] == '.' && b[2] == '.' && b[1] == '.' && b[0] == 'r' && !a(4) && !a(3) && !a(2)) out.add(Move(4, 2, ' ', 'c'))
                    }
                }
            } else {
                val ds = when (ty) { 'b' -> BD; 'r' -> RD; else -> QD }
                for (d in ds) {
                    var nr = r + d[0]; var nf = f + d[1]
                    while (nr in 0..7 && nf in 0..7) {
                        val t = nr * 8 + nf
                        if (b[t] == '.') out.add(Move(i, t))
                        else {
                            if (isW(b[t]) != w) out.add(Move(i, t))
                            break
                        }
                        nr += d[0]; nf += d[1]
                    }
                }
            }
        }
        return out
    }

    fun make(p: Pos, m: Move): Pos {
        val b = p.b.copyOf(); val c = b[m.f]; val w = p.white
        b[m.t] = c; b[m.f] = '.'
        if (m.fl == 'e') b[(m.f shr 3) * 8 + (m.t and 7)] = '.'
        if (m.pr != ' ') b[m.t] = if (w) m.pr.uppercaseChar() else m.pr
        if (m.fl == 'c') {
            when (m.t) {
                62 -> { b[61] = 'R'; b[63] = '.' }
                58 -> { b[59] = 'R'; b[56] = '.' }
                6 -> { b[5] = 'r'; b[7] = '.' }
                else -> { b[3] = 'r'; b[0] = '.' }
            }
        }
        var cs = p.cs
        if (c == 'K') cs = cs.replace("K", "").replace("Q", "")
        if (c == 'k') cs = cs.replace("k", "").replace("q", "")
        for (s in intArrayOf(m.f, m.t)) {
            when (s) {
                0 -> cs = cs.replace("q", "")
                7 -> cs = cs.replace("k", "")
                56 -> cs = cs.replace("Q", "")
                63 -> cs = cs.replace("K", "")
            }
        }
        val pw = c.lowercaseChar() == 'p'
        val ep = if (pw && Math.abs(m.t - m.f) == 16) (m.f + m.t) / 2 else -1
        return Pos(b, !w, cs, ep)
    }

    fun legal(p: Pos): List<Move> = gen(p).filter { !kAtt(make(p, it).b, p.white) }

    private const val MASK = (1 shl 18) - 1
    private val keys = LongArray(MASK + 1); private val tDep = IntArray(MASK + 1)
    private val tVal = IntArray(MASK + 1); private val tFlag = IntArray(MASK + 1); private val tMv = IntArray(MASK + 1)
    private val rnd = kotlin.random.Random(7)
    private val Z = LongArray(128 * 64) { rnd.nextLong() }
    private val SIDE = rnd.nextLong()
    private val killer = IntArray(128); private val hist = IntArray(4096)
    private val path = HashSet<Long>()
    private var mateMode = false

    private fun hash(p: Pos): Long {
        var h = if (p.white) SIDE else 0L
        for (i in 0 until 64) if (p.b[i] != '.') h = h xor Z[p.b[i].code * 64 + i]
        return h xor (p.cs.hashCode() * -7046029254386353131L) xor ((p.ep + 2) * -4658895280553007687L)
    }

    private fun mob(b: CharArray, i: Int, w: Boolean, ds: Array<IntArray>, slide: Boolean): Int {
        var n = 0
        for (d in ds) {
            var r = (i shr 3) + d[0]; var f = (i and 7) + d[1]
            while (r in 0..7 && f in 0..7) {
                val c = b[r * 8 + f]
                if (c == '.' || isW(c) != w) n++
                if (c != '.' || !slide) break
                r += d[0]; f += d[1]
            }
        }
        return n
    }

    /** Evaluasi: materi, posisi, gerak bidak, struktur pion, keamanan raja. */
    private fun ev(p: Pos): Int {
        val b = p.b; var mg = 0; var eg = 0; var phase = 0; var wb = 0; var bb = 0
        for (i in 0 until 64) {
            val c = b[i]
            if (c == '.') continue
            val w = isW(c); val r = i shr 3; val f = i and 7
            val rr = if (w) 7 - r else r
            val cen = (7f - Math.abs(f - 3.5f) - Math.abs(r - 3.5f)).toInt()
            val pawn = if (w) 'P' else 'p'
            var m = 0; var e = 0
            when (c.lowercaseChar()) {
                'p' -> {
                    m = 82 + rr * 3 + (if (f in 3..4 && rr in 2..4) 20 else 0); e = 100 + rr * rr * 2
                    var passed = true; var friend = false; var doubled = false
                    for (j in 8 until 56) {
                        val df = (j and 7) - f
                        if (df < -1 || df > 1) continue
                        val ahead = if (w) (j shr 3) < r else (j shr 3) > r
                        if (b[j] == pawn) { if (df != 0) friend = true else if (ahead) doubled = true }
                        else if (b[j].lowercaseChar() == 'p' && ahead) passed = false
                    }
                    if (passed) { m += rr * 5; e += rr * rr * 4 }
                    if (!friend) { m -= 12; e -= 12 }
                    if (doubled) { m -= 10; e -= 18 }
                }
                'n' -> { val x = cen * 9 + mob(b, i, w, N8, false) * 4 - 30; m = 325 + x; e = 300 + x; phase++ }
                'b' -> { val x = cen * 4 + mob(b, i, w, BD, true) * 4 - 20; m = 335 + x; e = 320 + x; phase++; if (w) wb++ else bb++ }
                'r' -> {
                    var x = mob(b, i, w, RD, true) * 3 + (if (rr == 6) 20 else 0)
                    if ((0 until 8).none { b[it * 8 + f] == pawn }) x += 22
                    m = 480 + x; e = 520 + x; phase += 2
                }
                'q' -> { val x = mob(b, i, w, QD, true); m = 960 + x; e = 940 + x * 2; phase += 4 }
                'k' -> {
                    m = if (rr == 0) (if (f <= 2 || f >= 6) 35 else 0) else -rr * 22
                    val front = if (w) r - 1 else r + 1
                    if (front in 0..7) for (g in f - 1..f + 1) if (g in 0..7 && b[front * 8 + g] == pawn) m += 12
                    e = cen * 12
                }
            }
            if (w) { mg += m; eg += e } else { mg -= m; eg -= e }
        }
        if (wb > 1) { mg += 30; eg += 45 }
        if (bb > 1) { mg -= 30; eg -= 45 }
        val ph = minOf(phase, 24)
        val sc = (mg * ph + eg * (24 - ph)) / 24
        return (if (p.white) sc else -sc) + 10
    }

    private fun isCap(p: Pos, m: Move) = p.b[m.t] != '.' || m.pr != ' ' || m.fl == 'e'
    private fun osc(p: Pos, m: Move): Int {
        var s = 0
        val t = p.b[m.t]
        if (t != '.') s = 1000 + 10 * v(t) - v(p.b[m.f]) / 10
        if (m.pr == 'q') s += 9000
        return s
    }
    private fun code(m: Move) = m.f * 64 + m.t

    private fun tick() {
        if ((++nodes and 1023) == 0 && System.currentTimeMillis() > deadline) abort = true
    }

    private fun qs(p: Pos, a0: Int, bt: Int): Int {
        tick()
        val st = ev(p)
        if (st >= bt || abort) return st
        var a = maxOf(a0, st)
        for (m in gen(p).filter { isCap(p, it) }.sortedByDescending { osc(p, it) }) {
            if (m.pr == ' ' && st + v(p.b[m.t]) + 200 < a) continue
            val np = make(p, m)
            if (kAtt(np.b, p.white)) continue
            val s = -qs(np, -bt, -a)
            if (abort) return 0
            if (s >= bt) return s
            if (s > a) a = s
        }
        return a
    }

    private fun nm(p: Pos, depth: Int, a0: Int, bt: Int, ply: Int, nullOk: Boolean = true): Int {
        tick()
        if (abort) return 0
        val chk = kAtt(p.b, p.white)
        val d = if (chk && ply < 40) depth + 1 else depth
        if (d <= 0 || ply > 60) return qs(p, a0, bt)
        val key = hash(p)
        if (key in path) return 0
        val x = key.toInt() and MASK
        var ttm = -1
        if (keys[x] == key) {
            ttm = tMv[x]
            var s = tVal[x]
            if (s > 29000) s -= ply else if (s < -29000) s += ply
            if (tDep[x] >= d && (tFlag[x] == 0 || (tFlag[x] == 1 && s >= bt) || (tFlag[x] == 2 && s <= a0))) return s
        }
        if (nullOk && !mateMode && !chk && d >= 3 && bt < 29000 && p.b.any { it != '.' && isW(it) == p.white && it.lowercaseChar() in "nbrq" } && ev(p) >= bt) {
            val s = -nm(Pos(p.b, !p.white, p.cs, -1), d - 3, -bt, -bt + 1, ply + 1, false)
            if (!abort && s >= bt) return bt
        }
        val ms = gen(p).map {
            val c = code(it)
            Pair(it, when {
                c == ttm -> 10000000
                isCap(p, it) -> 1000000 + osc(p, it)
                c == killer[ply] -> 900000
                else -> minOf(hist[c], 800000)
            })
        }.sortedByDescending { it.second }
        var a = a0; var best = -31000; var bm = -1; var n = 0
        path.add(key)
        for ((m, _) in ms) {
            val np = make(p, m)
            if (kAtt(np.b, p.white)) continue
            n++
            val quiet = !isCap(p, m)
            var s: Int
            if (n == 1) s = -nm(np, d - 1, -bt, -a, ply + 1)
            else {
                val red = if (!mateMode && d >= 3 && n > 4 && quiet && !chk && !kAtt(np.b, np.white)) (if (n > 12) 2 else 1) else 0
                s = -nm(np, d - 1 - red, -a - 1, -a, ply + 1)
                if (s > a && (red > 0 || s < bt)) s = -nm(np, d - 1, -bt, -a, ply + 1)
            }
            if (abort) break
            if (s > best) { best = s; bm = code(m) }
            if (s > a) a = s
            if (a >= bt) {
                if (quiet) { killer[ply] = code(m); hist[code(m)] += d * d }
                break
            }
        }
        path.remove(key)
        if (abort) return 0
        if (n == 0) return if (chk) -30000 + ply else 0
        keys[x] = key; tDep[x] = d; tMv[x] = bm
        tVal[x] = if (best > 29000) best + ply else if (best < -29000) best - ply else best
        tFlag[x] = if (best >= bt) 1 else if (best <= a0) 2 else 0
        return best
    }

    /**
     * Cari mat paksa dalam maksimal maxN langkah (tanpa pemangkasan yang bisa melewatkan mat).
     * Hasilnya pasti benar kalau ketemu; null kalau tidak ada mat dalam batas itu atau waktu habis.
     */
    fun findMate(p: Pos, ms: List<Move>, maxN: Int, timeMs: Long): Result? {
        nodes = 0; abort = false; mateMode = true
        killer.fill(0); hist.fill(0); path.clear(); path.add(hash(p))
        deadline = System.currentTimeMillis() + timeMs
        try {
            val order = ms.sortedByDescending { m -> (if (kAtt(make(p, m).b, !p.white)) 100000 else 0) + osc(p, m) }
            for (n in 1..maxN) {
                keys.fill(0L)
                val t = 30000 - 2 * n // skor mat dalam n langkah = t + 1
                for (m in order) {
                    val s = -nm(make(p, m), 2 * n - 2, -t - 1, -t, 1)
                    if (abort) return null
                    if (s > t) return Result(m, s, 2 * n - 1)
                }
            }
            return null
        } finally { mateMode = false }
    }

    /** Top k langkah, semuanya dinilai di kedalaman yang sama. */
    fun search(p: Pos, ms: List<Move>, timeMs: Long, k: Int): List<Result> {
        nodes = 0; abort = false
        keys.fill(0L); killer.fill(0); hist.fill(0); path.clear(); path.add(hash(p))
        val start = System.currentTimeMillis()
        var best: List<Result> = emptyList()
        var list = ms.sortedByDescending { osc(p, it) }
        for (d in 1..30) {
            deadline = if (d == 1) Long.MAX_VALUE else start + timeMs
            val top = ArrayList<Result>()
            val res = ArrayList<Pair<Move, Int>>()
            for (m in list) {
                val np = make(p, m)
                val a = if (top.size < k) -31000 else top.last().score
                var s = if (top.size < k) a + 1 else -nm(np, d - 1, -a - 1, -a, 1)
                if (s > a) s = -nm(np, d - 1, -31000, -a, 1)
                if (abort) break
                if (s > a) {
                    top.add(Result(m, s, d)); top.sortByDescending { it.score }
                    if (top.size > k) top.removeAt(top.lastIndex)
                }
                res.add(Pair(m, s))
            }
            if (abort) break
            best = top
            list = res.sortedByDescending { it.second }.map { it.first }
            // iterasi berikutnya hampir pasti tidak selesai, jadi berhenti lebih awal
            if (System.currentTimeMillis() - start > timeMs * 6 / 10) break
        }
        return best
    }
}

/** Stockfish (UCI), dibundel sebagai libstockfish.so oleh GitHub Actions. */
object Stockfish {
    private var proc: Process? = null
    private var out: java.io.Writer? = null
    private val lines = java.util.concurrent.LinkedBlockingQueue<String>()
    var error: String? = null; private set
    @Volatile var eco = false
    private fun threads() = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4).let { if (eco) maxOf(1, it / 2) else it }

    private fun send(s: String) { out!!.write(s + "\n"); out!!.flush() }

    private fun waitFor(prefix: String, timeoutMs: Long, each: (String) -> Unit = {}): String {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val l = lines.poll(maxOf(1L, end - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS)
                ?: throw java.io.IOException("Stockfish tidak merespons")
            if (l == "\u0000") throw java.io.IOException("Stockfish berhenti")
            if (l.startsWith(prefix)) return l
            each(l)
        }
    }

    private fun start(path: String) {
        if (proc != null) return
        lines.clear()
        val p = ProcessBuilder(path).redirectErrorStream(true).start()
        proc = p; out = p.outputStream.writer()
        Thread {
            try { p.inputStream.bufferedReader().forEachLine { if (proc === p) lines.put(it) } } catch (_: Exception) {}
            if (proc === p) lines.put("\u0000")
        }.apply { isDaemon = true }.start()
        send("uci"); waitFor("uciok", 10000)
        send("setoption name Threads value ${threads()}")
        send("setoption name Hash value 64")
        send("isready"); waitFor("readyok", 10000)
    }

    @Synchronized fun close() {
        val p = proc; proc = null; out = null
        p?.destroy()
    }

    fun fen(p: Pos): String {
        val sb = StringBuilder()
        for (r in 0 until 8) {
            var e = 0
            for (f in 0 until 8) {
                val c = p.b[r * 8 + f]
                if (c == '.') e++ else { if (e > 0) { sb.append(e); e = 0 }; sb.append(c) }
            }
            if (e > 0) sb.append(e)
            if (r < 7) sb.append('/')
        }
        val ep = if (p.ep in 0..63) "${"abcdefgh"[p.ep and 7]}${8 - (p.ep shr 3)}" else "-"
        return "$sb ${if (p.white) "w" else "b"} ${p.cs.ifEmpty { "-" }} $ep 0 1"
    }

    private fun sq(s: String, i: Int) = (8 - (s[i + 1] - '0')) * 8 + (s[i] - 'a')

    /** null = Stockfish tidak bisa dipakai; pemanggil memakai engine bawaan. */
    @Synchronized fun search(path: String, p: Pos, legal: List<Move>, timeMs: Long, k: Int): List<Result>? {
        if (!java.io.File(path).exists()) { error = "file Stockfish tidak ada di APK"; return null }
        return try {
            start(path)
            lines.clear()
            send("isready"); waitFor("readyok", 5000)
            send("setoption name Threads value ${threads()}")
            send("setoption name MultiPV value $k")
            send("position fen ${fen(p)}")
            send("go movetime $timeMs")
            val found = HashMap<Int, Result>()
            var stopped = false
            waitFor("bestmove", timeMs + 8000) { l ->
                val t = l.split(' ')
                val pv = t.indexOf("pv"); val sc = t.indexOf("score")
                if (t[0] == "info" && pv >= 0 && sc >= 0 && pv + 1 < t.size && "lowerbound" !in t && "upperbound" !in t) {
                    val u = t[pv + 1]
                    val m = legal.firstOrNull { it.f == sq(u, 0) && it.t == sq(u, 2) && (u.length < 5 || it.pr == u[4]) }
                    val n = t[sc + 2].toInt()
                    val score = if (t[sc + 1] == "mate") (if (n > 0) 30000 - (2 * n - 1) else -30000 + 2 * (-n)) else n
                    val mi = t.indexOf("multipv"); val di = t.indexOf("depth")
                    val dep = if (di >= 0) t[di + 1].toInt() else 0
                    if (m != null) found[if (mi >= 0) t[mi + 1].toInt() else 1] = Result(m, score, dep)
                    // mat cepat: begitu mat terbaik terbukti dan cukup dalam, tidak perlu menunggu waktu habis
                    if (!stopped && m != null && (mi < 0 || t[mi + 1] == "1") && t[sc + 1] == "mate" && n > 0 && dep >= 2 * n + 4) {
                        stopped = true; send("stop")
                    }
                }
            }
            error = null
            found.keys.sorted().take(k).map { found[it]!! }.ifEmpty { null }
        } catch (e: Exception) {
            error = e.message; close(); null
        }
    }
}

class Tracked(val pos: Pos, val guessed: Boolean)

/**
 * Mengikuti game dari bacaan layar ke bacaan berikutnya: giliran siapa, hak rokade, en passant.
 * Layar hanya menunjukkan bidak, jadi sisanya dihitung dari apa yang pernah terlihat.
 * Hak rokade yang sudah hilang tidak pernah kembali (raja/benteng pernah terlihat pergi dari petak awal).
 */
class PositionTracker {
    companion object {
        val START: String = "rnbqkbnrpppppppp" + ".".repeat(32) + "PPPPPPPPRNBQKBNR"
        private val KING_SQ = intArrayOf(60, 60, 4, 4)
        private val ROOK_SQ = intArrayOf(63, 56, 7, 0)
        private const val KEYS = "KQkq"
    }

    private var prev: CharArray? = null
    private var turn: Boolean? = null
    private val lost = BooleanArray(4) // K Q k q

    // Posisi yang diikuti (seperti BoardFollow di helper referensi): sumber kebenaran, bukan bacaan layar mentah.
    private var trk: Pos? = null
    private var trkGuessed = false
    private var pendingOther: String? = null
    private var pendingAt = 0L
    private val history = HashSet<String>()      // posisi (papan + giliran) yang pernah muncul di game ini
    private fun hkey(b: CharArray, white: Boolean) = String(b) + (if (white) 'w' else 'b')

    /** true kalau langkah m dari posisi p menghasilkan posisi yang sudah pernah muncul (pengulangan). */
    fun repeats(p: Pos, m: Move): Boolean { val c = Engine.make(p, m); return history.contains(hkey(c.b, c.white)) }
    private var clsKey: String? = null
    private var kind = 5                 // 0 sama, 1 satu langkah, 2 dua langkah, 3 posisi awal, 4 lain (mencurigakan), 5 belum ada
    private var mv1: Move? = null
    private var mv2: Move? = null
    private var movedWhite = true        // pihak yang melangkah pertama

    fun reset() { history.clear(); prev = null; turn = null; lost.fill(false); trk = null; trkGuessed = false; pendingOther = null; clsKey = null; kind = 5 }

    /** Hubungan bacaan layar dengan game yang diikuti: sama / 1 langkah legal / 2 langkah legal / posisi awal / lain. */
    private fun classify(b: CharArray) {
        val key = String(b)
        if (clsKey == key) return
        clsKey = key; mv1 = null; mv2 = null
        val t = trk
        if (t == null) { kind = 5; return }
        if (key == START) { kind = 3; return }
        if (b.contentEquals(t.b)) { kind = 0; return }
        val sides = if (trkGuessed) booleanArrayOf(t.white, !t.white) else booleanArrayOf(t.white)
        for (side in sides) {
            val p = Pos(t.b, side, "KQkq", if (side == t.white) t.ep else -1)
            val l1 = Engine.legal(p)
            for (m in l1) if (Engine.make(p, m).b.contentEquals(b)) { kind = 1; mv1 = m; movedWhite = side; return }
        }
        for (side in sides) {
            val p = Pos(t.b, side, "KQkq", if (side == t.white) t.ep else -1)
            for (m in Engine.legal(p)) {
                val p1 = Engine.make(p, m)
                for (m2 in Engine.legal(p1)) if (Engine.make(p1, m2).b.contentEquals(b)) { kind = 2; mv1 = m; mv2 = m2; movedWhite = side; return }
            }
        }
        kind = 4
    }

    /**
     * Pengaman utama: bacaan layar harus MENGIKUTI game (sama, 1-2 langkah legal, atau posisi awal).
     * Bacaan yang melompat jauh tidak boleh diam-diam mengganti game yang berjalan: kemungkinan besar ada bidak salah baca.
     * Hanya kalau bacaan jauh yang SAMA muncul dua kali berturut-turut, dipakai (game baru / buka riwayat / take-back).
     * Hasil: pesan peringatan (jangan gambar panah), atau null kalau bacaan boleh dipakai.
     */
    fun follow(b: CharArray): String? {
        classify(b)
        if (kind != 4) { pendingOther = null; return null }
        val k = String(b)
        val now = System.currentTimeMillis()
        if (pendingOther == k && now - pendingAt >= 1500L) { pendingOther = null; trk = null; clsKey = null; return null }
        if (pendingOther != k) { pendingOther = k; pendingAt = now }
        return "Bacaan papan beda jauh dari game yang diikuti (bukan 1-2 langkah legal dari posisi tadi), kemungkinan ada bidak salah baca. Membaca ulang…"
    }

    private fun epOf(m: Move, b: CharArray): Int {
        val c = b[m.t]
        return if ((c == 'P' || c == 'p') && Math.abs(m.t - m.f) == 16) (m.f + m.t) / 2 else -1
    }

    /** Warna bidak yang TIBA di petak yang berubah = pihak yang baru jalan. null = tidak jelas. */
    private fun mover(a: CharArray, b: CharArray): Boolean? {
        var w = false; var k = false
        for (i in 0 until 64) if (b[i] != '.' && b[i] != a[i]) { if (b[i].isUpperCase()) w = true else k = true }
        return if (w == k) null else w
    }

    /** Papan-papan hasil satu langkah legal oleh pihak w (hak rokade dibuat longgar, cuma untuk pencocokan). */
    private fun succ(b: CharArray, w: Boolean): List<CharArray> {
        val ps = Pos(b, w, "KQkq", -1)
        val out = ArrayList<CharArray>()
        for (m in Engine.legal(ps)) out.add(Engine.make(ps, m).b)
        return out
    }

    private fun totalPenalty(c: CharArray, sc: BoardReader.Scan): Float {
        var t = 0f
        for (i in 0 until 64) t += sc.penalty(i, c[i])
        return t
    }

    /**
     * Koreksi salah baca memakai posisi sebelumnya. Contoh: bidak yang sedang disentuh/diangkat jadi transparan lalu
     * terbaca sebagai bidak lain, sehingga engine menyarankan langkah yang mustahil.
     * Satu langkah catur selalu mengubah minimal 2 kotak, jadi bacaan yang cuma beda 1-4 kotak dari "posisi sebelumnya"
     * atau "satu/dua langkah legal setelahnya", dan kotak yang beda itu memang ragu-ragu, dianggap salah baca.
     * Hasil: (papan yang dipakai, true kalau dikoreksi). Bacaan yang persis cocok dengan kemungkinan mana pun
     * dipakai apa adanya, dan posisi yang melompat jauh (game baru, buka riwayat) juga dipakai apa adanya.
     */
    fun reconcile(raw: CharArray, sc: BoardReader.Scan): Pair<CharArray, Boolean> {
        val p = prev ?: return Pair(raw, false)
        fun diffs(c: CharArray): Int { var d = 0; for (i in 0 until 64) if (c[i] != raw[i]) d++; return d }
        val cands = ArrayList<CharArray>()
        cands.add(p)
        val l1 = ArrayList<Pair<CharArray, Boolean>>()
        for (w in booleanArrayOf(true, false)) for (c in succ(p, w)) { cands.add(c); l1.add(Pair(c, w)) }
        for (c in cands) if (diffs(c) == 0) return Pair(raw, false)
        // dua langkah (mis. langkahmu lalu balasan lawan sebelum layar sempat dibaca)
        val l2 = ArrayList<CharArray>()
        for ((c, w) in l1) for (c2 in succ(c, !w)) l2.add(c2)
        for (c in l2) if (diffs(c) == 0) return Pair(raw, false)
        cands.addAll(l2)

        val base = totalPenalty(raw, sc)
        var best: CharArray? = null
        var bestExtra = Float.MAX_VALUE
        for (c in cands) {
            val d = diffs(c)
            if (d > 4) continue
            val extra = totalPenalty(c, sc) - base
            val lim = when (d) { 1 -> 0.9f; 2 -> 0.6f; 3 -> 0.5f; else -> 0.4f }
            if (extra <= lim && extra < bestExtra) { bestExtra = extra; best = c }
        }
        val fixed = best
        return if (fixed != null) Pair(fixed, true) else Pair(raw, false)
    }

    /**
     * b = papan urutan standar (0 = a8). hint = giliran putih dari sorotan langkah terakhir (null = tidak ada).
     * Hasil null = posisi mustahil (dua raja sama-sama skak), hampir pasti salah baca.
     */
    fun observe(b: CharArray, userWhite: Boolean, hint: Boolean?): Tracked? {
        val p = prev
        var changed = 0
        if (String(b) == START) {
            reset(); turn = true
        } else if (p != null && !p.contentEquals(b)) {
            var before = 0; var after = 0
            for (i in 0 until 64) { if (p[i] != b[i]) changed++; if (p[i] != '.') before++; if (b[i] != '.') after++ }
            // lompat di daftar langkah / take-back / game lain: lupakan ingatan rokade
            if (changed > 4 || after > before) lost.fill(false)
            turn = mover(p, b)?.let { !it }
        }
        // Giliran PASTI kalau bacaan = 1/2 langkah legal dari posisi yang diikuti (tidak tergantung sorotan layar,
        // yang bisa tercampur sorotan panah kita sendiri atau bidak yang sedang dipilih).
        classify(b)
        var certainTurn: Boolean? = null
        var epMove = -2
        val tk = trk
        when (kind) {
            0 -> if (tk != null && !trkGuessed) certainTurn = tk.white
            1 -> { certainTurn = !movedWhite; epMove = epOf(mv1!!, b) }
            2 -> { certainTurn = movedWhite; epMove = epOf(mv2!!, b) }
        }
        var guessed = false
        var t: Boolean = certainTurn ?: hint ?: turn ?: run { guessed = true; userWhite }
        // pihak yang TIDAK jalan tidak boleh sedang skak: kalau begitu, tebakan giliran salah
        if (certainTurn == null && Engine.kAtt(b, !t)) {
            if (Engine.kAtt(b, t)) return null
            t = !t; guessed = true
        }
        turn = t

        val cs = StringBuilder()
        for (j in 0..3) {
            val kc = if (j < 2) 'K' else 'k'; val rc = if (j < 2) 'R' else 'r'
            if (b[KING_SQ[j]] != kc || b[ROOK_SQ[j]] != rc) lost[j] = true
            if (!lost[j]) cs.append(KEYS[j])
        }

        // en passant: langkah terakhir pion maju dua petak dan ada pion lawan di sebelahnya
        var ep = -1
        if (epMove != -2) ep = epMove
        else if (p != null && changed == 2) {
            for (i in 32..39) if (b[i] == 'P' && p[i + 16] == 'P' && p[i] == '.' && b[i + 16] == '.' && !t) {
                val f = i and 7
                if ((f > 0 && b[i - 1] == 'p') || (f < 7 && b[i + 1] == 'p')) ep = i + 8
            }
            for (i in 24..31) if (b[i] == 'p' && p[i - 16] == 'p' && p[i] == '.' && b[i - 16] == '.' && t) {
                val f = i and 7
                if ((f > 0 && b[i - 1] == 'P') || (f < 7 && b[i + 1] == 'P')) ep = i - 8
            }
        }
        prev = b.copyOf()
        val res = Pos(b, t, cs.toString(), ep)
        trk = Pos(b.copyOf(), t, cs.toString(), ep)
        history.add(hkey(b, t))
        trkGuessed = guessed || certainTurn == null
        clsKey = null
        return Tracked(res, guessed)
    }
}

/**
 * Fast Checkmate: pencarian mat paksa LENGKAP (ditiru dari helper referensi, core/Engine.java findMate).
 * Tahap 1: pencarian cepat, penyerang hanya boleh skak setelah langkah pertama (sampai maxForcing langkah).
 * Tahap 2: pemecah lengkap mencoba SEMUA langkah penyerang dan SEMUA pembelaan (langkah diam, pengorbanan,
 * promosi, en passant, rokade). Stalemate tidak pernah dihitung sebagai menang, jadi mat yang ditampilkan selalu asli.
 * Mat diam yang sangat dalam bisa terlewat kalau waktu habis.
 */
object MateSolver {
    private class Stopped : RuntimeException()

    private var end = Long.MAX_VALUE
    private var nodes = 0
    private val tt = HashMap<Long, Boolean>()
    private val killer = IntArray(16) { -1 }

    private fun key(m: Move) = (m.f shl 12) or (m.t shl 4) or (if (m.pr == ' ') 0 else "qrbn".indexOf(m.pr.lowercaseChar()) + 1)
    private fun inCheck(p: Pos) = Engine.kAtt(p.b, p.white)
    private fun tick(mask: Int) { if ((++nodes and mask) == 0 && System.nanoTime() > end) throw Stopped() }

    private fun hashPos(p: Pos, n: Int): Long {
        var h = 1469598103934665603L
        for (c in p.b) { h = h xor c.code.toLong(); h *= 1099511628211L }
        h = h xor (if (p.white) 1L else 2L); h *= 1099511628211L
        for (c in p.cs) { h = h xor c.code.toLong(); h *= 1099511628211L }
        h = h xor ((p.ep + 2).toLong() * -7046029254386353131L); h *= 1099511628211L
        h = h xor (n.toLong() * -4417276706812531889L)
        return h
    }

    /** Langkah pertama yang memaksa mat dalam n langkah (setelah langkah pertama penyerang hanya skak). */
    private fun mateMove(pos: Pos, n: Int, root: Boolean): Move? {
        tick(127)
        val legal = Engine.legal(pos)
        for (pass in 0..1) {                                   // langkah skak dulu, lalu (hanya di akar) langkah diam
            for (m in legal) {
                val c = Engine.make(pos, m)
                val check = inCheck(c)
                if (check != (pass == 0)) continue
                if (!check && !(root && n > 1)) continue
                val replies = Engine.legal(c)
                if (replies.isEmpty()) {
                    if (check) return m                        // skakmat
                    continue                                   // stalemate: bukan menang
                }
                if (n == 1) continue
                var all = true
                for (r in replies) {
                    if (mateMove(Engine.make(c, r), n - 1, false) == null) { all = false; break }
                }
                if (all) return m
            }
        }
        return null
    }

    private fun wins(pos: Pos, n: Int): Boolean {
        val k = hashPos(pos, n)
        tt[k]?.let { return it }
        val r = full(pos, n, null)
        if (tt.size > 400000) tt.clear()
        tt[k] = r
        return r
    }

    /** true kalau pihak yang jalan (penyerang) bisa memaksa mat dalam n langkah. winners != null: kumpulkan semua langkah menang. */
    private fun full(pos: Pos, n: Int, winners: ArrayList<Move>?): Boolean {
        tick(63)
        val legal = Engine.legal(pos)
        val cnt = legal.size
        val child = Array(cnt) { Engine.make(pos, legal[it]) }
        val chk = BooleanArray(cnt) { inCheck(child[it]) }
        var found = false
        for (pass in 0..2) {                                   // skak, lalu makan, lalu langkah diam
            for (i in 0 until cnt) {
                val m = legal[i]; val c = child[i]; val check = chk[i]
                val cap = pos.b[m.t] != '.' || m.pr != ' '
                if (n == 1) {                                  // langkah terakhir harus skakmat
                    if (pass != 0 || !check) continue
                    if (Engine.legal(c).isEmpty()) {
                        if (winners == null) return true
                        winners.add(m); found = true
                    }
                    continue
                }
                if (pass == 0 && !check) continue
                if (pass == 1 && (check || !cap)) continue
                if (pass == 2 && (check || cap)) continue
                val replies = Engine.legal(c)
                if (replies.isEmpty()) {
                    if (check) {
                        if (winners == null) return true
                        winners.add(m); found = true
                    }
                    continue                                   // stalemate bukan menang
                }
                var all = true
                val kk = killer[n]
                var pass2 = 0
                while (pass2 < 3 && all) {                     // balasan "killer" dulu, lalu makan, lalu sisanya
                    for (r in replies) {
                        val isK = key(r) == kk
                        val isCap = c.b[r.t] != '.'
                        if (pass2 == 0 && !isK) continue
                        if (pass2 == 1 && (isK || !isCap)) continue
                        if (pass2 == 2 && (isK || isCap)) continue
                        if (!wins(Engine.make(c, r), n - 1)) { killer[n] = key(r); all = false; break }
                    }
                    pass2++
                }
                if (all) {
                    if (winners == null) return true
                    winners.add(m); found = true
                }
            }
        }
        return found
    }

    private fun res(m: Move, n: Int) = Result(m, 30000 - (2 * n - 1), 2 * n - 1)

    /**
     * Mat paksa tercepat untuk pihak yang jalan, atau null kalau tidak ketemu dalam waktu timeMs.
     * Mat yang dikembalikan selalu mat paksa yang nyata.
     */
    fun find(pos: Pos, maxFull: Int, maxForcing: Int, timeMs: Long): Result? {
        val start = System.nanoTime()
        val total = start + timeMs * 1_000_000L
        tt.clear(); killer.fill(-1); nodes = 0
        var fc: Pair<Move, Int>? = null
        try {
            end = start + timeMs * 250_000L                    // 25% waktu untuk pencarian cepat
            for (n in 1..maxForcing) {
                val m = mateMove(pos, n, true)
                if (m != null) { fc = Pair(m, n); break }
            }
        } catch (e: Stopped) { fc = null }
        val found = fc
        val limit = if (found == null) maxFull else minOf(maxFull, found.second - 1)
        end = total
        for (n in 1..limit) {
            try {
                val w = ArrayList<Move>()
                full(pos, n, w)
                if (w.isNotEmpty()) return res(w[0], n)
            } catch (e: Stopped) { break }
        }
        return if (found == null) null else res(found.first, found.second)
    }
}

/** Avoid draws (ditiru dari helper): jangan tampilkan langkah yang mengulang posisi / seri mati / stalemate kalau ada yang hampir sama bagus. */
object DrawGuard {
    private fun dead(b: CharArray): Boolean {
        var minors = 0
        for (c in b) when (c.lowercaseChar()) { 'p', 'r', 'q' -> return false; 'n', 'b' -> minors++ }
        return minors <= 1
    }
    private fun drawish(p: Pos, m: Move, tracker: PositionTracker): Boolean {
        val c = Engine.make(p, m)
        if (tracker.repeats(p, m)) return true
        if (dead(c.b)) return true
        return Engine.legal(c).isEmpty() && !Engine.kAtt(c.b, c.white)
    }
    /** Hasil: (urutan baru, true kalau langkah terbaik diganti). */
    fun apply(p: Pos, list: List<Result>, tracker: PositionTracker): Pair<List<Result>, Boolean> {
        if (list.size < 2 || dead(p.b)) return Pair(list, false)
        val best = list[0]
        if (best.score <= -150) return Pair(list, false)                    // jelas kalah: seri itu bagus
        if (!drawish(p, best.m, tracker)) return Pair(list, false)
        val alt = list.drop(1).firstOrNull { it.score >= best.score - 80 && !drawish(p, it.m, tracker) } ?: return Pair(list, false)
        return Pair(listOf(alt) + list.filter { it !== alt }, true)
    }
}

/** Type your elo (ditiru dari helper): semua langkah dinilai, satu dipilih dengan derau seperti pemain level itu. */
object Humanize {
    private fun noise(elo: Int): Double { val e = elo.coerceIn(400, 2400); return 390.0 - 370.0 * (e - 400) / 2000.0 }
    /** seed = isi papan: posisi yang sama selalu memberi pilihan yang sama, jadi panah tidak loncat antara saran cepat dan saran akhir. */
    fun pick(list: List<Result>, elo: Int, seed: Long): List<Result> {
        if (list.size < 2) return list
        val rng = java.util.Random(seed)
        val one = list.firstOrNull { it.score >= 29999 }                    // mat dalam 1 langkah selalu dimainkan
        val chosen: Result = if (one != null) one else {
            val pr = if (elo < 1200) 0.30 * (1200 - elo) / 800.0 else 0.0   // di level rendah kadang langkah acak
            if (rng.nextDouble() < pr) list[rng.nextInt(list.size)]
            else list.maxByOrNull { it.score.coerceIn(-1000, 1000) + rng.nextGaussian() * noise(elo) } ?: list[0]
        }
        return listOf(chosen) + list.filter { it !== chosen }
    }
}

/** Cooling otomatis: baterai panas (42 C+) atau hampir habis dan tidak diisi. */
object Cooling {
    fun hot(c: android.content.Context): Boolean {
        val i = c.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)) ?: return false
        val temp = i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0)
        val lvl = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 100)
        val st = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        val charging = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || st == android.os.BatteryManager.BATTERY_STATUS_FULL
        return temp >= 420 || (lvl <= 15 && !charging)
    }
}
