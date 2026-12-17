package com.chesshelper

class Move(val f: Int, val t: Int, val pr: Char = ' ', val fl: Char = ' ')
class Pos(val b: CharArray, val white: Boolean, val cs: String, val ep: Int)
class Result(val m: Move, val score: Int, val depth: Int)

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
                    } else if (b[t] == '.' && t == p.ep) out.add(Move(i, t, ' ', 'e'))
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

    private fun ev(p: Pos): Int {
        var s = 0
        for (i in 0 until 64) {
            val c = p.b[i]
            if (c == '.') continue
            val t = c.lowercaseChar(); val w = c < 'a'; val r = i shr 3; val f = i and 7
            val cen = 7f - Math.abs(f - 3.5f) - Math.abs(r - 3.5f)
            var x = v(c).toFloat()
            when (t) {
                'n' -> x += cen * 7
                'b' -> x += cen * 3
                'p' -> x += cen * 2 + (if (w) 6 - r else r - 1) * 5
                'q' -> x += cen
                'k' -> x -= cen * 5
            }
            s += if (w) x.toInt() else -x.toInt()
        }
        return if (p.white) s else -s
    }

    private fun isCap(p: Pos, m: Move) = p.b[m.t] != '.' || m.pr != ' ' || m.fl == 'e'
    private fun osc(p: Pos, m: Move): Int {
        var s = 0
        val t = p.b[m.t]
        if (t != '.') s = 1000 + 10 * v(t) - v(p.b[m.f]) / 10
        if (m.pr != ' ') s += 900
        return s
    }

    private fun qs(p: Pos, a0: Int, bt: Int, q: Int): Int {
        val st = ev(p)
        if (st >= bt) return st
        var a = a0
        if (st > a) a = st
        if (q > 6) return st
        val ms = gen(p).filter { isCap(p, it) }.sortedByDescending { osc(p, it) }
        for (m in ms) {
            val np = make(p, m)
            if (kAtt(np.b, p.white)) continue
            val s = -qs(np, -bt, -a, q + 1)
            if (abort) return 0
            if (s >= bt) return s
            if (s > a) a = s
        }
        return a
    }

    private fun nm(p: Pos, d: Int, a0: Int, bt: Int, ply: Int): Int {
        nodes++
        if ((nodes and 2047) == 0 && System.currentTimeMillis() > deadline) abort = true
        if (abort) return 0
        if (d <= 0) return qs(p, a0, bt, 0)
        val ms = ArrayList<Pair<Move, Pos>>()
        for (m in gen(p)) {
            val np = make(p, m)
            if (!kAtt(np.b, p.white)) ms.add(Pair(m, np))
        }
        if (ms.isEmpty()) return if (kAtt(p.b, p.white)) -30000 + ply else 0
        ms.sortByDescending { osc(p, it.first) }
        var a = a0
        for ((_, np) in ms) {
            val s = -nm(np, d - 1, -bt, -a, ply + 1)
            if (abort) return 0
            if (s >= bt) return s
            if (s > a) a = s
        }
        return a
    }

    /** Top k langkah, semuanya dinilai di kedalaman yang sama. */
    fun search(p: Pos, ms: List<Move>, timeMs: Long, k: Int): List<Result> {
        nodes = 0; abort = false
        val end = System.currentTimeMillis() + timeMs
        var best: List<Result> = emptyList()
        var list = ms.map { Pair(it, make(p, it)) }.sortedByDescending { osc(p, it.first) }
        for (d in 1..12) {
            deadline = if (d == 1) Long.MAX_VALUE else end
            val top = ArrayList<Result>()
            val res = ArrayList<Triple<Move, Pos, Int>>()
            for ((m, np) in list) {
                val a = if (top.size < k) -31000 else top.last().score
                val s = -nm(np, d - 1, -31000, -a, 1)
                if (abort) break
                if (s > a) {
                    top.add(Result(m, s, d)); top.sortByDescending { it.score }
                    if (top.size > k) top.removeAt(top.lastIndex)
                }
                res.add(Triple(m, np, s))
            }
            if (abort) break
            best = top
            list = res.sortedByDescending { it.third }.map { Pair(it.first, it.second) }
            if (System.currentTimeMillis() > end) break
        }
        return best
    }
}
