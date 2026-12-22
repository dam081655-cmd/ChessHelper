//! Inti native Chess Helper (Rust). Port 1:1 dari versi Kotlin (evaluasi, urutan langkah, pemecah mat, pencari papan)
//! supaya hasilnya sama tapi jauh lebih cepat: tanpa alokasi objek per node, tanpa GC, tanpa getPixel per piksel.
//!
//! Semua pintu masuk JNI dibungkus catch_unwind. Kalau ada yang gagal, Kotlin otomatis memakai versi Kotlin-nya sendiri.
//! Papan: 64 byte ASCII, indeks 0 = a8, 63 = h1 (sama persis dengan CharArray di Kotlin).

use jni::objects::{JClass, JIntArray};
use jni::sys::{jfloatArray, jint, jintArray, jlong};
use jni::JNIEnv;
use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr::null_mut;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

// ───────────────────────── tipe dasar ─────────────────────────

#[derive(Clone, Copy, PartialEq, Eq)]
struct Mv {
    f: u8,
    t: u8,
    pr: u8, // ' ' atau huruf kecil q r b n
    fl: u8, // ' ', 'e' (en passant), 'c' (rokade)
}

impl Mv {
    fn new(f: usize, t: usize, pr: u8, fl: u8) -> Mv {
        Mv { f: f as u8, t: t as u8, pr, fl }
    }
}

#[derive(Clone, Copy)]
struct Pos {
    b: [u8; 64],
    white: bool,
    cs: u8, // bit: K=1 Q=2 k=4 q=8
    ep: i32,
}

struct MoveList {
    a: [Mv; 256],
    n: usize,
}

impl MoveList {
    fn new() -> MoveList {
        MoveList { a: [Mv { f: 0, t: 0, pr: b' ', fl: b' ' }; 256], n: 0 }
    }
    fn push(&mut self, m: Mv) {
        if self.n < 256 {
            self.a[self.n] = m;
            self.n += 1;
        }
    }
    fn as_slice(&self) -> &[Mv] {
        &self.a[..self.n]
    }
}

const N8: [(i32, i32); 8] = [(-2, -1), (-2, 1), (-1, -2), (-1, 2), (1, -2), (1, 2), (2, -1), (2, 1)];
const K8: [(i32, i32); 8] = [(-1, -1), (-1, 0), (-1, 1), (0, -1), (0, 1), (1, -1), (1, 0), (1, 1)];
const BD: [(i32, i32); 4] = [(-1, -1), (-1, 1), (1, -1), (1, 1)];
const RD: [(i32, i32); 4] = [(-1, 0), (1, 0), (0, -1), (0, 1)];
const QD: [(i32, i32); 8] = [(-1, -1), (-1, 1), (1, -1), (1, 1), (-1, 0), (1, 0), (0, -1), (0, 1)];
const PROMO: [u8; 4] = [b'q', b'r', b'b', b'n'];

fn is_w(c: u8) -> bool {
    c != b'.' && c < b'a'
}

fn val(c: u8) -> i32 {
    match c.to_ascii_lowercase() {
        b'p' => 100,
        b'n' => 320,
        b'b' => 330,
        b'r' => 500,
        b'q' => 900,
        _ => 0,
    }
}

// ───────────────────────── serangan, langkah, make ─────────────────────────

fn att(b: &[u8; 64], sq: i32, by_w: bool) -> bool {
    if sq < 0 {
        return false;
    }
    let r = sq >> 3;
    let f = sq & 7;
    let pr = if by_w { r + 1 } else { r - 1 };
    let pawn = if by_w { b'P' } else { b'p' };
    if (0..=7).contains(&pr) {
        for d in [-1i32, 1] {
            let nf = f + d;
            if (0..=7).contains(&nf) && b[(pr * 8 + nf) as usize] == pawn {
                return true;
            }
        }
    }
    let kn = if by_w { b'N' } else { b'n' };
    for (dr, df) in N8 {
        let nr = r + dr;
        let nf = f + df;
        if (0..=7).contains(&nr) && (0..=7).contains(&nf) && b[(nr * 8 + nf) as usize] == kn {
            return true;
        }
    }
    let kg = if by_w { b'K' } else { b'k' };
    for (dr, df) in K8 {
        let nr = r + dr;
        let nf = f + df;
        if (0..=7).contains(&nr) && (0..=7).contains(&nf) && b[(nr * 8 + nf) as usize] == kg {
            return true;
        }
    }
    for k in 0..2 {
        let ds: &[(i32, i32)] = if k == 0 { &BD } else { &RD };
        let (a1, a2) = if k == 0 {
            if by_w { (b'B', b'Q') } else { (b'b', b'q') }
        } else if by_w {
            (b'R', b'Q')
        } else {
            (b'r', b'q')
        };
        for &(dr, df) in ds {
            let mut nr = r + dr;
            let mut nf = f + df;
            while (0..=7).contains(&nr) && (0..=7).contains(&nf) {
                let c = b[(nr * 8 + nf) as usize];
                if c != b'.' {
                    if c == a1 || c == a2 {
                        return true;
                    }
                    break;
                }
                nr += dr;
                nf += df;
            }
        }
    }
    false
}

fn k_att(b: &[u8; 64], w: bool) -> bool {
    let king = if w { b'K' } else { b'k' };
    match b.iter().position(|&c| c == king) {
        Some(i) => att(b, i as i32, !w),
        None => false,
    }
}

fn gen(p: &Pos, out: &mut MoveList) {
    let b = &p.b;
    let w = p.white;
    for i in 0..64usize {
        let c = b[i];
        if c == b'.' || is_w(c) != w {
            continue;
        }
        let ty = c.to_ascii_lowercase();
        let r = (i >> 3) as i32;
        let f = (i & 7) as i32;
        if ty == b'p' {
            let d: i32 = if w { -1 } else { 1 };
            let r2 = r + d;
            if !(0..=7).contains(&r2) {
                continue;
            }
            let pro = r2 == (if w { 0 } else { 7 });
            let t1 = (r2 * 8 + f) as usize;
            if b[t1] == b'.' {
                if pro {
                    for q in PROMO {
                        out.push(Mv::new(i, t1, q, b' '));
                    }
                } else {
                    out.push(Mv::new(i, t1, b' ', b' '));
                    let start = if w { 6 } else { 1 };
                    let t2 = ((r + 2 * d) * 8 + f) as usize;
                    if r == start && b[t2] == b'.' {
                        out.push(Mv::new(i, t2, b' ', b' '));
                    }
                }
            }
            for df in [-1i32, 1] {
                let nf = f + df;
                if !(0..=7).contains(&nf) {
                    continue;
                }
                let t = (r2 * 8 + nf) as usize;
                if b[t] != b'.' && is_w(b[t]) != w {
                    if pro {
                        for q in PROMO {
                            out.push(Mv::new(i, t, q, b' '));
                        }
                    } else {
                        out.push(Mv::new(i, t, b' ', b' '));
                    }
                } else if b[t] == b'.'
                    && t as i32 == p.ep
                    && r == (if w { 3 } else { 4 })
                    && b[(r * 8 + nf) as usize] == (if w { b'p' } else { b'P' })
                {
                    out.push(Mv::new(i, t, b' ', b'e'));
                }
            }
        } else if ty == b'n' || ty == b'k' {
            let ds: &[(i32, i32)] = if ty == b'n' { &N8 } else { &K8 };
            for &(dr, df) in ds {
                let nr = r + dr;
                let nf = f + df;
                if !(0..=7).contains(&nr) || !(0..=7).contains(&nf) {
                    continue;
                }
                let t = (nr * 8 + nf) as usize;
                if b[t] == b'.' || is_w(b[t]) != w {
                    out.push(Mv::new(i, t, b' ', b' '));
                }
            }
            if ty == b'k' {
                let a = |s: i32| att(b, s, !w);
                if w && i == 60 {
                    if p.cs & 1 != 0 && b[61] == b'.' && b[62] == b'.' && b[63] == b'R' && !a(60) && !a(61) && !a(62) {
                        out.push(Mv::new(60, 62, b' ', b'c'));
                    }
                    if p.cs & 2 != 0 && b[59] == b'.' && b[58] == b'.' && b[57] == b'.' && b[56] == b'R' && !a(60) && !a(59) && !a(58) {
                        out.push(Mv::new(60, 58, b' ', b'c'));
                    }
                }
                if !w && i == 4 {
                    if p.cs & 4 != 0 && b[5] == b'.' && b[6] == b'.' && b[7] == b'r' && !a(4) && !a(5) && !a(6) {
                        out.push(Mv::new(4, 6, b' ', b'c'));
                    }
                    if p.cs & 8 != 0 && b[3] == b'.' && b[2] == b'.' && b[1] == b'.' && b[0] == b'r' && !a(4) && !a(3) && !a(2) {
                        out.push(Mv::new(4, 2, b' ', b'c'));
                    }
                }
            }
        } else {
            let ds: &[(i32, i32)] = match ty {
                b'b' => &BD,
                b'r' => &RD,
                _ => &QD,
            };
            for &(dr, df) in ds {
                let mut nr = r + dr;
                let mut nf = f + df;
                while (0..=7).contains(&nr) && (0..=7).contains(&nf) {
                    let t = (nr * 8 + nf) as usize;
                    if b[t] == b'.' {
                        out.push(Mv::new(i, t, b' ', b' '));
                    } else {
                        if is_w(b[t]) != w {
                            out.push(Mv::new(i, t, b' ', b' '));
                        }
                        break;
                    }
                    nr += dr;
                    nf += df;
                }
            }
        }
    }
}

fn make(p: &Pos, m: Mv) -> Pos {
    let mut b = p.b;
    let f = m.f as usize;
    let t = m.t as usize;
    let c = b[f];
    let w = p.white;
    b[t] = c;
    b[f] = b'.';
    if m.fl == b'e' {
        b[(f >> 3) * 8 + (t & 7)] = b'.';
    }
    if m.pr != b' ' {
        b[t] = if w { m.pr.to_ascii_uppercase() } else { m.pr };
    }
    if m.fl == b'c' {
        match t {
            62 => {
                b[61] = b'R';
                b[63] = b'.';
            }
            58 => {
                b[59] = b'R';
                b[56] = b'.';
            }
            6 => {
                b[5] = b'r';
                b[7] = b'.';
            }
            _ => {
                b[3] = b'r';
                b[0] = b'.';
            }
        }
    }
    let mut cs = p.cs;
    if c == b'K' {
        cs &= !3;
    }
    if c == b'k' {
        cs &= !12;
    }
    for s in [f, t] {
        match s {
            0 => cs &= !8,
            7 => cs &= !4,
            56 => cs &= !2,
            63 => cs &= !1,
            _ => {}
        }
    }
    let pw = c.to_ascii_lowercase() == b'p';
    let ep = if pw && (t as i32 - f as i32).abs() == 16 { ((f + t) / 2) as i32 } else { -1 };
    Pos { b, white: !w, cs, ep }
}

fn legal(p: &Pos) -> MoveList {
    let mut all = MoveList::new();
    gen(p, &mut all);
    let mut out = MoveList::new();
    for &m in all.as_slice() {
        if !k_att(&make(p, m).b, p.white) {
            out.push(m);
        }
    }
    out
}

fn in_check(p: &Pos) -> bool {
    k_att(&p.b, p.white)
}

// ───────────────────────── evaluasi ─────────────────────────

fn mob(b: &[u8; 64], i: usize, w: bool, ds: &[(i32, i32)], slide: bool) -> i32 {
    let mut n = 0;
    for &(dr, df) in ds {
        let mut r = (i >> 3) as i32 + dr;
        let mut f = (i & 7) as i32 + df;
        while (0..=7).contains(&r) && (0..=7).contains(&f) {
            let c = b[(r * 8 + f) as usize];
            if c == b'.' || is_w(c) != w {
                n += 1;
            }
            if c != b'.' || !slide {
                break;
            }
            r += dr;
            f += df;
        }
    }
    n
}

fn ev(p: &Pos) -> i32 {
    let b = &p.b;
    let (mut mg, mut eg, mut phase, mut wb, mut bb) = (0i32, 0i32, 0i32, 0i32, 0i32);
    for i in 0..64usize {
        let c = b[i];
        if c == b'.' {
            continue;
        }
        let w = is_w(c);
        let r = (i >> 3) as i32;
        let f = (i & 7) as i32;
        let rr = if w { 7 - r } else { r };
        let cen = (7.0f32 - (f as f32 - 3.5).abs() - (r as f32 - 3.5).abs()) as i32;
        let pawn = if w { b'P' } else { b'p' };
        let (mut m, mut e) = (0i32, 0i32);
        match c.to_ascii_lowercase() {
            b'p' => {
                m = 82 + rr * 3 + if (3..=4).contains(&f) && (2..=4).contains(&rr) { 20 } else { 0 };
                e = 100 + rr * rr * 2;
                let (mut passed, mut friend, mut doubled) = (true, false, false);
                for j in 8..56usize {
                    let df = (j & 7) as i32 - f;
                    if !(-1..=1).contains(&df) {
                        continue;
                    }
                    let jr = (j >> 3) as i32;
                    let ahead = if w { jr < r } else { jr > r };
                    if b[j] == pawn {
                        if df != 0 {
                            friend = true;
                        } else if ahead {
                            doubled = true;
                        }
                    } else if b[j].to_ascii_lowercase() == b'p' && ahead {
                        passed = false;
                    }
                }
                if passed {
                    m += rr * 5;
                    e += rr * rr * 4;
                }
                if !friend {
                    m -= 12;
                    e -= 12;
                }
                if doubled {
                    m -= 10;
                    e -= 18;
                }
            }
            b'n' => {
                let x = cen * 9 + mob(b, i, w, &N8, false) * 4 - 30;
                m = 325 + x;
                e = 300 + x;
                phase += 1;
            }
            b'b' => {
                let x = cen * 4 + mob(b, i, w, &BD, true) * 4 - 20;
                m = 335 + x;
                e = 320 + x;
                phase += 1;
                if w {
                    wb += 1;
                } else {
                    bb += 1;
                }
            }
            b'r' => {
                let mut x = mob(b, i, w, &RD, true) * 3 + if rr == 6 { 20 } else { 0 };
                if !(0..8usize).any(|k| b[k * 8 + f as usize] == pawn) {
                    x += 22;
                }
                m = 480 + x;
                e = 520 + x;
                phase += 2;
            }
            b'q' => {
                let x = mob(b, i, w, &QD, true);
                m = 960 + x;
                e = 940 + x * 2;
                phase += 4;
            }
            b'k' => {
                m = if rr == 0 { if f <= 2 || f >= 6 { 35 } else { 0 } } else { -rr * 22 };
                let front = if w { r - 1 } else { r + 1 };
                if (0..=7).contains(&front) {
                    for g in (f - 1)..=(f + 1) {
                        if (0..=7).contains(&g) && b[(front * 8 + g) as usize] == pawn {
                            m += 12;
                        }
                    }
                }
                e = cen * 12;
            }
            _ => {}
        }
        if w {
            mg += m;
            eg += e;
        } else {
            mg -= m;
            eg -= e;
        }
    }
    if wb > 1 {
        mg += 30;
        eg += 45;
    }
    if bb > 1 {
        mg -= 30;
        eg -= 45;
    }
    let ph = phase.min(24);
    let sc = (mg * ph + eg * (24 - ph)) / 24;
    (if p.white { sc } else { -sc }) + 10
}

fn is_cap(p: &Pos, m: Mv) -> bool {
    p.b[m.t as usize] != b'.' || m.pr != b' ' || m.fl == b'e'
}

fn osc(p: &Pos, m: Mv) -> i32 {
    let mut s = 0;
    let t = p.b[m.t as usize];
    if t != b'.' {
        s = 1000 + 10 * val(t) - val(p.b[m.f as usize]) / 10;
    }
    if m.pr == b'q' {
        s += 9000;
    }
    s
}

fn code(m: Mv) -> i32 {
    m.f as i32 * 64 + m.t as i32
}

// ───────────────────────── pencarian (alpha-beta) ─────────────────────────

const MASK: usize = (1 << 18) - 1;

struct Search {
    keys: Vec<u64>,
    t_dep: Vec<i32>,
    t_val: Vec<i32>,
    t_flag: Vec<u8>,
    t_mv: Vec<i32>,
    z: Vec<u64>,
    side: u64,
    killer: [i32; 128],
    hist: Vec<i32>,
    path: Vec<u64>,
    nodes: u64,
    deadline: Option<Instant>,
    abort: bool,
    mate_mode: bool,
}

fn xorshift(s: &mut u64) -> u64 {
    let mut x = *s;
    x ^= x << 13;
    x ^= x >> 7;
    x ^= x << 17;
    *s = x;
    x
}

impl Search {
    fn new() -> Search {
        let mut seed = 0x9E37_79B9_7F4A_7C15u64;
        let z: Vec<u64> = (0..128 * 64).map(|_| xorshift(&mut seed)).collect();
        let side = xorshift(&mut seed);
        Search {
            keys: vec![0; MASK + 1],
            t_dep: vec![0; MASK + 1],
            t_val: vec![0; MASK + 1],
            t_flag: vec![0; MASK + 1],
            t_mv: vec![0; MASK + 1],
            z,
            side,
            killer: [0; 128],
            hist: vec![0; 4096],
            path: Vec::with_capacity(128),
            nodes: 0,
            deadline: None,
            abort: false,
            mate_mode: false,
        }
    }

    fn hash(&self, p: &Pos) -> u64 {
        let mut h = if p.white { self.side } else { 0 };
        for i in 0..64usize {
            if p.b[i] != b'.' {
                h ^= self.z[(p.b[i] as usize & 127) * 64 + i];
            }
        }
        h ^ (p.cs as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15) ^ ((p.ep + 2) as u64).wrapping_mul(0xBF58_476D_1CE4_E5B9)
    }

    fn tick(&mut self) {
        self.nodes += 1;
        if self.nodes & 1023 == 0 {
            if let Some(d) = self.deadline {
                if Instant::now() > d {
                    self.abort = true;
                }
            }
        }
    }

    fn qs(&mut self, p: &Pos, a0: i32, bt: i32) -> i32 {
        self.tick();
        let st = ev(p);
        if st >= bt || self.abort {
            return st;
        }
        let mut a = a0.max(st);
        let mut ml = MoveList::new();
        gen(p, &mut ml);
        let mut caps: Vec<(Mv, i32)> = ml.as_slice().iter().filter(|m| is_cap(p, **m)).map(|&m| (m, osc(p, m))).collect();
        caps.sort_by(|x, y| y.1.cmp(&x.1));
        for (m, _) in caps {
            if m.pr == b' ' && st + val(p.b[m.t as usize]) + 200 < a {
                continue;
            }
            let np = make(p, m);
            if k_att(&np.b, p.white) {
                continue;
            }
            let s = -self.qs(&np, -bt, -a);
            if self.abort {
                return 0;
            }
            if s >= bt {
                return s;
            }
            if s > a {
                a = s;
            }
        }
        a
    }

    fn nm(&mut self, p: &Pos, depth: i32, a0: i32, bt: i32, ply: i32, null_ok: bool) -> i32 {
        self.tick();
        if self.abort {
            return 0;
        }
        let chk = k_att(&p.b, p.white);
        let d = if chk && ply < 40 { depth + 1 } else { depth };
        if d <= 0 || ply > 60 {
            return self.qs(p, a0, bt);
        }
        let key = self.hash(p);
        if self.path.contains(&key) {
            return 0;
        }
        let x = (key as usize) & MASK;
        let mut ttm = -1i32;
        if self.keys[x] == key {
            ttm = self.t_mv[x];
            let mut s = self.t_val[x];
            if s > 29000 {
                s -= ply;
            } else if s < -29000 {
                s += ply;
            }
            let fl = self.t_flag[x];
            if self.t_dep[x] >= d && (fl == 0 || (fl == 1 && s >= bt) || (fl == 2 && s <= a0)) {
                return s;
            }
        }
        if null_ok && !self.mate_mode && !chk && d >= 3 && bt < 29000 {
            let has_piece = p.b.iter().any(|&c| c != b'.' && is_w(c) == p.white && matches!(c.to_ascii_lowercase(), b'n' | b'b' | b'r' | b'q'));
            if has_piece && ev(p) >= bt {
                let np = Pos { b: p.b, white: !p.white, cs: p.cs, ep: -1 };
                let s = -self.nm(&np, d - 3, -bt, -bt + 1, ply + 1, false);
                if !self.abort && s >= bt {
                    return bt;
                }
            }
        }
        let mut ml = MoveList::new();
        gen(p, &mut ml);
        let mut ms: Vec<(Mv, i32)> = Vec::with_capacity(ml.n);
        for &m in ml.as_slice() {
            let c = code(m);
            let sc = if c == ttm {
                10_000_000
            } else if is_cap(p, m) {
                1_000_000 + osc(p, m)
            } else if c == self.killer[ply as usize] {
                900_000
            } else {
                self.hist[c as usize].min(800_000)
            };
            ms.push((m, sc));
        }
        ms.sort_by(|x, y| y.1.cmp(&x.1));
        let mut a = a0;
        let mut best = -31000i32;
        let mut bm = -1i32;
        let mut n = 0;
        self.path.push(key);
        for &(m, _) in ms.iter() {
            let np = make(p, m);
            if k_att(&np.b, p.white) {
                continue;
            }
            n += 1;
            let quiet = !is_cap(p, m);
            let mut s;
            if n == 1 {
                s = -self.nm(&np, d - 1, -bt, -a, ply + 1, true);
            } else {
                let red = if !self.mate_mode && d >= 3 && n > 4 && quiet && !chk && !k_att(&np.b, np.white) {
                    if n > 12 { 2 } else { 1 }
                } else {
                    0
                };
                s = -self.nm(&np, d - 1 - red, -a - 1, -a, ply + 1, true);
                if s > a && (red > 0 || s < bt) {
                    s = -self.nm(&np, d - 1, -bt, -a, ply + 1, true);
                }
            }
            if self.abort {
                break;
            }
            if s > best {
                best = s;
                bm = code(m);
            }
            if s > a {
                a = s;
            }
            if a >= bt {
                if quiet {
                    self.killer[ply as usize] = code(m);
                    self.hist[code(m) as usize] += d * d;
                }
                break;
            }
        }
        self.path.pop();
        if self.abort {
            return 0;
        }
        if n == 0 {
            return if chk { -30000 + ply } else { 0 };
        }
        self.keys[x] = key;
        self.t_dep[x] = d;
        self.t_mv[x] = bm;
        self.t_val[x] = if best > 29000 {
            best + ply
        } else if best < -29000 {
            best - ply
        } else {
            best
        };
        self.t_flag[x] = if best >= bt {
            1
        } else if best <= a0 {
            2
        } else {
            0
        };
        best
    }

    fn reset(&mut self, p: &Pos) {
        self.nodes = 0;
        self.abort = false;
        self.killer = [0; 128];
        for h in self.hist.iter_mut() {
            *h = 0;
        }
        self.path.clear();
        let k = self.hash(p);
        self.path.push(k);
    }

    /// Mat paksa dalam maksimal max_n langkah. Hasil: (indeks langkah di ms, skor, kedalaman).
    fn find_mate(&mut self, p: &Pos, ms: &[Mv], max_n: i32, time_ms: i64) -> Option<(usize, i32, i32)> {
        self.mate_mode = true;
        self.reset(p);
        self.deadline = Some(Instant::now() + Duration::from_millis(time_ms.max(0) as u64));
        let out = self.find_mate_inner(p, ms, max_n);
        self.mate_mode = false;
        self.deadline = None;
        out
    }

    fn find_mate_inner(&mut self, p: &Pos, ms: &[Mv], max_n: i32) -> Option<(usize, i32, i32)> {
        let mut order: Vec<(usize, i32)> = ms
            .iter()
            .enumerate()
            .map(|(i, &m)| (i, (if k_att(&make(p, m).b, !p.white) { 100_000 } else { 0 }) + osc(p, m)))
            .collect();
        order.sort_by(|x, y| y.1.cmp(&x.1));
        for n in 1..=max_n {
            for k in self.keys.iter_mut() {
                *k = 0;
            }
            let t = 30000 - 2 * n;
            for &(i, _) in order.iter() {
                let s = -self.nm(&make(p, ms[i]), 2 * n - 2, -t - 1, -t, 1, true);
                if self.abort {
                    return None;
                }
                if s > t {
                    return Some((i, s, 2 * n - 1));
                }
            }
        }
        None
    }

    /// k langkah terbaik, semuanya dinilai di kedalaman yang sama. Hasil: (indeks, skor, kedalaman).
    fn search(&mut self, p: &Pos, ms: &[Mv], time_ms: i64, k: usize) -> Vec<(usize, i32, i32)> {
        self.mate_mode = false;
        self.reset(p);
        for kk in self.keys.iter_mut() {
            *kk = 0;
        }
        let start = Instant::now();
        let limit = Duration::from_millis(time_ms.max(0) as u64);
        let mut best: Vec<(usize, i32, i32)> = Vec::new();
        let mut list: Vec<usize> = (0..ms.len()).collect();
        list.sort_by(|&x, &y| osc(p, ms[y]).cmp(&osc(p, ms[x])));
        for d in 1..=30i32 {
            self.deadline = if d == 1 { None } else { Some(start + limit) };
            let mut top: Vec<(usize, i32, i32)> = Vec::new();
            let mut res: Vec<(usize, i32)> = Vec::new();
            for &i in list.iter() {
                let np = make(p, ms[i]);
                let a = if top.len() < k { -31000 } else { top[top.len() - 1].1 };
                let mut s = if top.len() < k { a + 1 } else { -self.nm(&np, d - 1, -a - 1, -a, 1, true) };
                if s > a {
                    s = -self.nm(&np, d - 1, -31000, -a, 1, true);
                }
                if self.abort {
                    break;
                }
                if s > a {
                    top.push((i, s, d));
                    top.sort_by(|x, y| y.1.cmp(&x.1));
                    if top.len() > k {
                        top.pop();
                    }
                }
                res.push((i, s));
            }
            if self.abort {
                break;
            }
            best = top;
            res.sort_by(|x, y| y.1.cmp(&x.1));
            list = res.iter().map(|x| x.0).collect();
            if start.elapsed() > limit * 6 / 10 {
                break;
            }
        }
        self.deadline = None;
        best
    }
}

static SEARCH: OnceLock<Mutex<Search>> = OnceLock::new();

fn search_lock() -> std::sync::MutexGuard<'static, Search> {
    SEARCH.get_or_init(|| Mutex::new(Search::new())).lock().unwrap_or_else(|e| e.into_inner())
}

// ───────────────────────── pemecah mat paksa (Fast Checkmate) ─────────────────────────

struct Stop;

struct Mate {
    end: Instant,
    nodes: u64,
    tt: HashMap<u64, bool>,
    killer: [i32; 16],
}

fn key_of(m: Mv) -> i32 {
    let pi = match m.pr {
        b'q' => 1,
        b'r' => 2,
        b'b' => 3,
        b'n' => 4,
        _ => 0,
    };
    ((m.f as i32) << 12) | ((m.t as i32) << 4) | pi
}

fn hash_pos(p: &Pos, n: i32) -> u64 {
    let mut h: u64 = 1469598103934665603;
    for &c in p.b.iter() {
        h ^= c as u64;
        h = h.wrapping_mul(1099511628211);
    }
    h ^= if p.white { 1 } else { 2 };
    h = h.wrapping_mul(1099511628211);
    h ^= p.cs as u64 + 77;
    h = h.wrapping_mul(1099511628211);
    h ^= ((p.ep + 2) as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15);
    h = h.wrapping_mul(1099511628211);
    h ^= (n as u64).wrapping_mul(0xC2B2_AE3D_27D4_EB4F);
    h
}

fn legal_vec(p: &Pos) -> Vec<Mv> {
    legal(p).as_slice().to_vec()
}

impl Mate {
    fn tick(&mut self, mask: u64) -> Result<(), Stop> {
        self.nodes += 1;
        if self.nodes & mask == 0 && Instant::now() > self.end {
            return Err(Stop);
        }
        Ok(())
    }

    /// Langkah pertama yang memaksa mat dalam n langkah (setelah langkah pertama penyerang hanya skak).
    fn mate_move(&mut self, pos: &Pos, n: i32, root: bool) -> Result<Option<Mv>, Stop> {
        self.tick(127)?;
        let lg = legal_vec(pos);
        for pass in 0..2 {
            for &m in lg.iter() {
                let c = make(pos, m);
                let check = in_check(&c);
                if check != (pass == 0) {
                    continue;
                }
                if !check && !(root && n > 1) {
                    continue;
                }
                let replies = legal_vec(&c);
                if replies.is_empty() {
                    if check {
                        return Ok(Some(m));
                    }
                    continue;
                }
                if n == 1 {
                    continue;
                }
                let mut all = true;
                for &r in replies.iter() {
                    if self.mate_move(&make(&c, r), n - 1, false)?.is_none() {
                        all = false;
                        break;
                    }
                }
                if all {
                    return Ok(Some(m));
                }
            }
        }
        Ok(None)
    }

    fn wins(&mut self, pos: &Pos, n: i32) -> Result<bool, Stop> {
        let k = hash_pos(pos, n);
        if let Some(&v) = self.tt.get(&k) {
            return Ok(v);
        }
        let r = self.full(pos, n, None)?;
        if self.tt.len() > 400_000 {
            self.tt.clear();
        }
        self.tt.insert(k, r);
        Ok(r)
    }

    /// true kalau penyerang bisa memaksa mat dalam n langkah. winners != None: kumpulkan semua langkah menang.
    fn full(&mut self, pos: &Pos, n: i32, mut winners: Option<&mut Vec<Mv>>) -> Result<bool, Stop> {
        self.tick(63)?;
        let lg = legal_vec(pos);
        let cnt = lg.len();
        let child: Vec<Pos> = lg.iter().map(|&m| make(pos, m)).collect();
        let chk: Vec<bool> = child.iter().map(in_check).collect();
        let mut found = false;
        let kn = (n as usize).min(15);
        for pass in 0..3 {
            for i in 0..cnt {
                let m = lg[i];
                let c = &child[i];
                let check = chk[i];
                let cap = pos.b[m.t as usize] != b'.' || m.pr != b' ';
                if n == 1 {
                    if pass != 0 || !check {
                        continue;
                    }
                    if legal_vec(c).is_empty() {
                        match winners.as_mut() {
                            None => return Ok(true),
                            Some(w) => w.push(m),
                        }
                        found = true;
                    }
                    continue;
                }
                if pass == 0 && !check {
                    continue;
                }
                if pass == 1 && (check || !cap) {
                    continue;
                }
                if pass == 2 && (check || cap) {
                    continue;
                }
                let replies = legal_vec(c);
                if replies.is_empty() {
                    if check {
                        match winners.as_mut() {
                            None => return Ok(true),
                            Some(w) => w.push(m),
                        }
                        found = true;
                    }
                    continue;
                }
                let mut all = true;
                let kk = self.killer[kn];
                let mut pass2 = 0;
                while pass2 < 3 && all {
                    for &r in replies.iter() {
                        let is_k = key_of(r) == kk;
                        let is_c = c.b[r.t as usize] != b'.';
                        if pass2 == 0 && !is_k {
                            continue;
                        }
                        if pass2 == 1 && (is_k || !is_c) {
                            continue;
                        }
                        if pass2 == 2 && (is_k || is_c) {
                            continue;
                        }
                        if !self.wins(&make(c, r), n - 1)? {
                            self.killer[kn] = key_of(r);
                            all = false;
                            break;
                        }
                    }
                    pass2 += 1;
                }
                if all {
                    match winners.as_mut() {
                        None => return Ok(true),
                        Some(w) => w.push(m),
                    }
                    found = true;
                }
            }
        }
        Ok(found)
    }

    /// Mat paksa tercepat atau None. Hasil: (langkah, skor, kedalaman).
    fn find(&mut self, pos: &Pos, max_full: i32, max_forcing: i32, time_ms: i64) -> Option<(Mv, i32, i32)> {
        let ms = time_ms.max(0) as u64;
        let start = Instant::now();
        let total = start + Duration::from_millis(ms);
        self.tt.clear();
        self.killer = [-1; 16];
        self.nodes = 0;
        let mut fc: Option<(Mv, i32)> = None;
        self.end = start + Duration::from_nanos(ms * 250_000);
        for n in 1..=max_forcing {
            match self.mate_move(pos, n, true) {
                Ok(Some(m)) => {
                    fc = Some((m, n));
                    break;
                }
                Ok(None) => {}
                Err(_) => {
                    fc = None;
                    break;
                }
            }
        }
        let limit = match fc {
            None => max_full,
            Some((_, n)) => max_full.min(n - 1),
        };
        self.end = total;
        for n in 1..=limit {
            let mut w: Vec<Mv> = Vec::new();
            if self.full(pos, n, Some(&mut w)).is_err() {
                break;
            }
            if !w.is_empty() {
                return Some((w[0], 30000 - (2 * n - 1), 2 * n - 1));
            }
        }
        fc.map(|(m, n)| (m, 30000 - (2 * n - 1), 2 * n - 1))
    }
}

// ───────────────────────── pencari papan di screenshot ─────────────────────────

fn dist(a: i32, b: i32) -> i32 {
    ((a >> 16) & 255).abs_diff((b >> 16) & 255) as i32 + ((a >> 8) & 255).abs_diff((b >> 8) & 255) as i32 + (a & 255).abs_diff(b & 255) as i32
}

fn median(a: &[i32], len: usize) -> i32 {
    let mut out = 0i32;
    for sh in [16, 8, 0] {
        let mut v: Vec<i32> = a[..len].iter().map(|&x| (x >> sh) & 255).collect();
        v.sort_unstable();
        out |= v[len / 2] << sh;
    }
    out
}

struct Img<'a> {
    px: &'a [i32],
    w: i32,
    h: i32,
}

impl<'a> Img<'a> {
    fn get(&self, x: i32, y: i32) -> i32 {
        self.px[(y * self.w + x) as usize]
    }
}

fn round_f(x: f32) -> i32 {
    (x + 0.5).floor() as i32
}

#[allow(clippy::too_many_arguments)]
fn board_pass(im: &Img, min_pct: i32, pair_th: i32, col_th: i32, tol_pct: i32, tol_cap: i32, min_ok: i32) -> Option<(f32, f32, f32)> {
    let (w, h) = (im.w, im.h);
    let f = w.min(h) as f32 / 270.0;
    let dw = (w as f32 / f) as i32;
    let dh = (h as f32 / f) as i32;
    if dw <= 0 || dh <= 0 {
        return None;
    }
    let mut img = vec![0i32; (dw * dh) as usize];
    for i in 0..(dw * dh) {
        let x = (((i % dw) as f32 * f) as i32).min(w - 1);
        let y = (((i / dw) as f32 * f) as i32).min(h - 1);
        img[i as usize] = im.get(x, y);
    }
    let mut cls: [[i32; 128]; 2] = [[0; 128]; 2];
    let mut n = [0usize; 2];
    let (mut best, mut bx, mut by, mut bs) = (0i32, 0i32, 0i32, 0i32);
    let min_side = dw.min(dh);
    let low = min_side * min_pct / 100;
    let mut s = min_side;
    while s >= low {
        let c = s as f32 / 8.0;
        let mut off = [0i32; 16];
        for (i, o) in off.iter_mut().enumerate() {
            *o = (c * ((i / 2) as f32 + if i % 2 == 0 { 0.13 } else { 0.87 })) as i32;
        }
        for y in 0..=(dh - s) {
            for x in 0..=(dw - s) {
                let at = |yy: i32, xx: i32| img[((y + yy) * dw + x + xx) as usize];
                // saringan cepat: dua kotak bersebelahan harus beda warna
                if dist(at(off[0], off[0]), at(off[0], off[2])) < pair_th && dist(at(off[6], off[6]), at(off[6], off[8])) < pair_th {
                    continue;
                }
                n[0] = 0;
                n[1] = 0;
                for r in 2..6usize {
                    for q in 0..8usize {
                        let k = (r + q) & 1;
                        cls[k][n[k]] = at(off[r * 2], off[q * 2]);
                        n[k] += 1;
                        cls[k][n[k]] = at(off[r * 2 + 1], off[q * 2 + 1]);
                        n[k] += 1;
                    }
                }
                let a = median(&cls[0], n[0]);
                let b = median(&cls[1], n[1]);
                if dist(a, b) < col_th {
                    continue;
                }
                let tol = tol_cap.min(dist(a, b) * tol_pct / 100);
                let mut ok = 0;
                for r in 0..8usize {
                    for q in 0..8usize {
                        let rf = if (r + q) & 1 == 0 { a } else { b };
                        for j in 0..2usize {
                            for i in 0..2usize {
                                if dist(at(off[r * 2 + j], off[q * 2 + i]), rf) < tol {
                                    ok += 1;
                                }
                            }
                        }
                    }
                }
                if ok > best {
                    best = ok;
                    bx = x;
                    by = y;
                    bs = s;
                }
            }
        }
        s -= 1;
    }
    if best < min_ok {
        return None;
    }
    // perhalus di resolusi asli: cari posisi garis-garis kotak yang paling tajam
    let x0 = bx as f32 * f;
    let y0 = by as f32 * f;
    let s0 = bs as f32 * f;
    let m = (f * 3.0) as i32 + 2;
    let get_c = |x: i32, y: i32| im.get(x.clamp(0, w - 1), y.clamp(0, h - 1));
    let edge = |vertical: bool, p: i32| -> i32 {
        let mut t = 0i32;
        for k in 0..32 {
            let o = ((if vertical { y0 } else { x0 }) + s0 * (k as f32 + 0.5) / 32.0) as i32;
            t += if vertical {
                let yy = o.clamp(0, h - 1);
                dist(get_c(p - 1, yy), get_c(p, yy))
            } else {
                let xx = o.clamp(0, w - 1);
                dist(get_c(xx, p - 1), get_c(xx, p))
            };
        }
        t
    };
    let (mut rs, mut rx, mut ry, mut top) = (s0, x0, y0, -1i64);
    let mut sc = s0 - m as f32;
    while sc <= s0 + m as f32 {
        let axis = |vertical: bool, start: f32| -> (f32, i64) {
            let mut bp = start;
            let mut bv = -1i64;
            for d in -m..=m {
                let p = round_f(start) + d;
                let mut t = 0i64;
                for i in 1..=7 {
                    t += edge(vertical, round_f(p as f32 + (i as f32 * sc) / 8.0)) as i64;
                }
                if t > bv {
                    bv = t;
                    bp = p as f32;
                }
            }
            (bp, bv)
        };
        let ax = axis(true, x0);
        let ay = axis(false, y0);
        if ax.1 + ay.1 > top {
            top = ax.1 + ay.1;
            rs = sc;
            rx = ax.0;
            ry = ay.0;
        }
        sc += 1.0;
    }
    Some((rx, ry, rs))
}

fn find_board(px: &[i32], w: i32, h: i32) -> Option<(f32, f32, f32)> {
    if w < 16 || h < 16 || px.len() < (w as usize) * (h as usize) {
        return None;
    }
    let im = Img { px, w, h };
    board_pass(&im, 45, 30, 45, 60, 70, 185).or_else(|| board_pass(&im, 30, 16, 26, 85, 100, 150))
}

// ───────────────────────── uji mandiri (perft) ─────────────────────────

fn parse_fen(fen: &str) -> Pos {
    let mut it = fen.split(' ');
    let board = it.next().unwrap_or("");
    let mut b = [b'.'; 64];
    let mut i = 0usize;
    for ch in board.chars() {
        match ch {
            '/' => {}
            '1'..='8' => i += ch as usize - '0' as usize,
            _ => {
                if i < 64 {
                    b[i] = ch as u8;
                }
                i += 1;
            }
        }
    }
    let white = it.next().unwrap_or("w") == "w";
    let mut cs = 0u8;
    for c in it.next().unwrap_or("-").chars() {
        match c {
            'K' => cs |= 1,
            'Q' => cs |= 2,
            'k' => cs |= 4,
            'q' => cs |= 8,
            _ => {}
        }
    }
    let ep_s = it.next().unwrap_or("-");
    let ep = if ep_s == "-" || ep_s.len() < 2 {
        -1
    } else {
        let bs = ep_s.as_bytes();
        (8 - (bs[1] - b'0') as i32) * 8 + (bs[0] - b'a') as i32
    };
    Pos { b, white, cs, ep }
}

fn perft(p: &Pos, d: u32) -> u64 {
    if d == 0 {
        return 1;
    }
    let l = legal(p);
    if d == 1 {
        return l.n as u64;
    }
    let mut total = 0;
    for &m in l.as_slice() {
        total += perft(&make(p, m), d - 1);
    }
    total
}

fn self_test() -> bool {
    let cases: [(&str, u32, u64); 4] = [
        ("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -", 4, 197_281),
        ("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq -", 3, 97_862),
        ("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - -", 4, 43_238),
        ("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq -", 3, 9_467),
    ];
    cases.iter().all(|&(fen, d, want)| perft(&parse_fen(fen), d) == want)
}

// ───────────────────────── JNI ─────────────────────────

fn dec_pos(v: &[i32]) -> Option<Pos> {
    if v.len() < 67 {
        return None;
    }
    let mut b = [b'.'; 64];
    for i in 0..64 {
        b[i] = v[i] as u8;
    }
    Some(Pos { b, white: v[64] != 0, cs: v[65] as u8, ep: v[66] })
}

fn enc_mv(m: Mv) -> i32 {
    let pi = match m.pr {
        b'q' => 1,
        b'r' => 2,
        b'b' => 3,
        b'n' => 4,
        _ => 0,
    };
    let fi = match m.fl {
        b'e' => 1,
        b'c' => 2,
        _ => 0,
    };
    m.f as i32 | ((m.t as i32) << 6) | (pi << 12) | (fi << 15)
}

fn dec_mv(x: i32) -> Mv {
    let pr = match (x >> 12) & 7 {
        1 => b'q',
        2 => b'r',
        3 => b'b',
        4 => b'n',
        _ => b' ',
    };
    let fl = match (x >> 15) & 3 {
        1 => b'e',
        2 => b'c',
        _ => b' ',
    };
    Mv { f: (x & 63) as u8, t: ((x >> 6) & 63) as u8, pr, fl }
}

fn read_ints(env: &mut JNIEnv, a: &JIntArray) -> Option<Vec<i32>> {
    let len = env.get_array_length(a).ok()? as usize;
    let mut v = vec![0i32; len];
    env.get_int_array_region(a, 0, &mut v).ok()?;
    Some(v)
}

fn write_ints(env: &mut JNIEnv, v: &[i32]) -> jintArray {
    match env.new_int_array(v.len() as i32) {
        Ok(a) => {
            if env.set_int_array_region(&a, 0, v).is_ok() {
                a.as_raw()
            } else {
                null_mut()
            }
        }
        Err(_) => null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nSelfTest<'a>(_env: JNIEnv<'a>, _c: JClass<'a>) -> jint {
    match catch_unwind(AssertUnwindSafe(self_test)) {
        Ok(true) => 1,
        _ => 0,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nLegal<'a>(mut env: JNIEnv<'a>, _c: JClass<'a>, pos: JIntArray<'a>) -> jintArray {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let v = read_ints(&mut env, &pos)?;
        let p = dec_pos(&v)?;
        let l = legal(&p);
        let out: Vec<i32> = l.as_slice().iter().map(|&m| enc_mv(m)).collect();
        Some(write_ints(&mut env, &out))
    }));
    match r {
        Ok(Some(a)) => a,
        _ => null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nSearch<'a>(
    mut env: JNIEnv<'a>,
    _c: JClass<'a>,
    pos: JIntArray<'a>,
    moves: JIntArray<'a>,
    time_ms: jlong,
    k: jint,
) -> jintArray {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let p = dec_pos(&read_ints(&mut env, &pos)?)?;
        let ms: Vec<Mv> = read_ints(&mut env, &moves)?.iter().map(|&x| dec_mv(x)).collect();
        let res = search_lock().search(&p, &ms, time_ms, k.max(1) as usize);
        let mut out: Vec<i32> = Vec::with_capacity(res.len() * 3);
        for (i, s, d) in res {
            out.push(i as i32);
            out.push(s);
            out.push(d);
        }
        Some(write_ints(&mut env, &out))
    }));
    match r {
        Ok(Some(a)) => a,
        _ => null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nFindMate<'a>(
    mut env: JNIEnv<'a>,
    _c: JClass<'a>,
    pos: JIntArray<'a>,
    moves: JIntArray<'a>,
    max_n: jint,
    time_ms: jlong,
) -> jintArray {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let p = dec_pos(&read_ints(&mut env, &pos)?)?;
        let ms: Vec<Mv> = read_ints(&mut env, &moves)?.iter().map(|&x| dec_mv(x)).collect();
        let res = search_lock().find_mate(&p, &ms, max_n, time_ms);
        let out: Vec<i32> = match res {
            Some((i, s, d)) => vec![i as i32, s, d],
            None => vec![],
        };
        Some(write_ints(&mut env, &out))
    }));
    match r {
        Ok(Some(a)) => a,
        _ => null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nMateSolve<'a>(
    mut env: JNIEnv<'a>,
    _c: JClass<'a>,
    pos: JIntArray<'a>,
    max_full: jint,
    max_forcing: jint,
    time_ms: jlong,
) -> jintArray {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let p = dec_pos(&read_ints(&mut env, &pos)?)?;
        let mut mt = Mate { end: Instant::now(), nodes: 0, tt: HashMap::new(), killer: [-1; 16] };
        let out: Vec<i32> = match mt.find(&p, max_full, max_forcing, time_ms) {
            Some((m, s, d)) => vec![enc_mv(m), s, d],
            None => vec![],
        };
        Some(write_ints(&mut env, &out))
    }));
    match r {
        Ok(Some(a)) => a,
        _ => null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nFindBoard<'a>(
    mut env: JNIEnv<'a>,
    _c: JClass<'a>,
    px: JIntArray<'a>,
    w: jint,
    h: jint,
) -> jfloatArray {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let v = read_ints(&mut env, &px)?;
        let out: Vec<f32> = match find_board(&v, w, h) {
            Some((x, y, s)) => vec![x, y, s],
            None => vec![],
        };
        let a = env.new_float_array(out.len() as i32).ok()?;
        env.set_float_array_region(&a, 0, &out).ok()?;
        Some(a.as_raw())
    }));
    match r {
        Ok(Some(a)) => a,
        _ => null_mut(),
    }
}
// ═════════════════ UI: splash dan notif pulau (digambar dan dihitung Rust) ═════════════════
// Bagian ini murni hitungan (tanpa JNI) supaya bisa diuji sendiri. Pintu masuk JNI ada di bawah.
// Kotlin hanya menaruh hasilnya di layar. Kalau native tidak ada, Kotlin memakai versi sederhananya sendiri.
pub mod ui {
    pub const SPLASH_W: usize = 720;
    pub const SPLASH_H: usize = 400;
    /// Lama animasi strip (logo, bar, nama). Waktu internal 1.25x lebih cepat dari versi lama supaya layar muat tidak terasa lama.
    pub const SPLASH_MS: i32 = 2960;
    /// Setelah strip selesai, kuda terbang ke pojok kiri tempat ikon kuda di menu utama.
    pub const FLY_MS: i32 = 560;
    const SPEED: f32 = 1.25;
    const NAME: &str = "CHESS HELPER";
    const CAP: f32 = 38.0;
    const BIG: f32 = 150.0;
    const SMALL: f32 = 84.0;
    const GAP: f32 = 26.0;
    const LOGO_CY: f32 = 150.0;

    #[inline]
    fn clamp01(x: f32) -> f32 {
        x.max(0.0).min(1.0)
    }
    #[inline]
    fn lerp(a: f32, b: f32, t: f32) -> f32 {
        a + (b - a) * t
    }
    /// kemajuan t di rentang [a, b], dijepit 0..1
    #[inline]
    fn span(t: f32, a: f32, b: f32) -> f32 {
        clamp01((t - a) / (b - a))
    }
    fn ease_out(t: f32) -> f32 {
        let u = 1.0 - t;
        1.0 - u * u * u
    }
    fn ease_in_out(t: f32) -> f32 {
        if t < 0.5 {
            4.0 * t * t * t
        } else {
            let u = -2.0 * t + 2.0;
            1.0 - u * u * u / 2.0
        }
    }
    fn ease_out_back(t: f32) -> f32 {
        let c1 = 1.70158f32;
        let c3 = c1 + 1.0;
        let u = t - 1.0;
        1.0 + c3 * u * u * u + c1 * u * u
    }

    type P = (f32, f32);

    /// Kanvas premultiplied RGBA (float). Diubah ke ARGB biasa di akhir.
    struct Canvas {
        w: usize,
        h: usize,
        px: Vec<[f32; 4]>,
    }

    impl Canvas {
        fn new(w: usize, h: usize) -> Canvas {
            Canvas { w, h, px: vec![[0.0; 4]; w * h] }
        }

        #[inline]
        fn put(&mut self, x: usize, y: usize, rgb: u32, a: f32) {
            if a <= 0.0 {
                return;
            }
            let r = ((rgb >> 16) & 255) as f32 / 255.0;
            let g = ((rgb >> 8) & 255) as f32 / 255.0;
            let b = (rgb & 255) as f32 / 255.0;
            let p = &mut self.px[y * self.w + x];
            let inv = 1.0 - a;
            p[0] = r * a + p[0] * inv;
            p[1] = g * a + p[1] * inv;
            p[2] = b * a + p[2] * inv;
            p[3] = a + p[3] * inv;
        }

        fn bounds(&self, x0: f32, y0: f32, x1: f32, y1: f32) -> Option<(usize, usize, usize, usize)> {
            let ax = x0.floor().max(0.0) as i64;
            let ay = y0.floor().max(0.0) as i64;
            let bx = (x1.ceil() as i64).min(self.w as i64 - 1);
            let by = (y1.ceil() as i64).min(self.h as i64 - 1);
            if bx < ax || by < ay {
                None
            } else {
                Some((ax as usize, ay as usize, bx as usize, by as usize))
            }
        }

        /// Segitiga dengan tepi halus (jarak bertanda ke tiap sisi). Bentuk lain disusun dari segitiga.
        fn tri(&mut self, p: [P; 3], rgb: u32, alpha: f32) {
            self.tri_g(p, rgb, alpha, 0.0);
        }

        /// Sama seperti tri, tapi sedikit digemukkan (grow piksel) supaya sambungan antar segitiga tidak berlubang.
        fn tri_g(&mut self, p: [P; 3], rgb: u32, alpha: f32, grow: f32) {
            let area = (p[1].0 - p[0].0) * (p[2].1 - p[0].1) - (p[1].1 - p[0].1) * (p[2].0 - p[0].0);
            if area.abs() < 1e-4 {
                return;
            }
            let s = if area > 0.0 { 1.0 } else { -1.0 };
            let minx = p[0].0.min(p[1].0).min(p[2].0) - 1.0;
            let maxx = p[0].0.max(p[1].0).max(p[2].0) + 1.0;
            let miny = p[0].1.min(p[1].1).min(p[2].1) - 1.0;
            let maxy = p[0].1.max(p[1].1).max(p[2].1) + 1.0;
            let (ax, ay, bx, by) = match self.bounds(minx, miny, maxx, maxy) {
                Some(b) => b,
                None => return,
            };
            let mut inv_len = [0f32; 3];
            for i in 0..3 {
                let a = p[i];
                let b = p[(i + 1) % 3];
                inv_len[i] = 1.0 / ((b.0 - a.0).powi(2) + (b.1 - a.1).powi(2)).sqrt().max(1e-6);
            }
            for y in ay..=by {
                for x in ax..=bx {
                    let q = (x as f32 + 0.5, y as f32 + 0.5);
                    let mut dmin = f32::MAX;
                    for i in 0..3 {
                        let a = p[i];
                        let b = p[(i + 1) % 3];
                        let d = s * ((b.0 - a.0) * (q.1 - a.1) - (b.1 - a.1) * (q.0 - a.0)) * inv_len[i];
                        if d < dmin {
                            dmin = d;
                        }
                    }
                    let cov = clamp01(0.5 + dmin + grow);
                    self.put(x, y, rgb, cov * alpha);
                }
            }
        }

        /// Garis dengan ujung bulat.
        fn line(&mut self, a: P, b: P, half: f32, rgb: u32, alpha: f32) {
            let (ax, ay, bx, by) = match self.bounds(
                a.0.min(b.0) - half - 1.0,
                a.1.min(b.1) - half - 1.0,
                a.0.max(b.0) + half + 1.0,
                a.1.max(b.1) + half + 1.0,
            ) {
                Some(v) => v,
                None => return,
            };
            let vx = b.0 - a.0;
            let vy = b.1 - a.1;
            let l2 = (vx * vx + vy * vy).max(1e-6);
            for y in ay..=by {
                for x in ax..=bx {
                    let qx = x as f32 + 0.5 - a.0;
                    let qy = y as f32 + 0.5 - a.1;
                    let t = clamp01((qx * vx + qy * vy) / l2);
                    let dx = qx - vx * t;
                    let dy = qy - vy * t;
                    let d = (dx * dx + dy * dy).sqrt();
                    self.put(x, y, rgb, clamp01(half - d + 0.5) * alpha);
                }
            }
        }

        /// Persegi bulat (jalur dan isi bar).
        fn round_rect(&mut self, x: f32, y: f32, w: f32, h: f32, r: f32, rgb: u32, alpha: f32) {
            if w <= 0.0 || h <= 0.0 {
                return;
            }
            let (ax, ay, bx, by) = match self.bounds(x - 1.0, y - 1.0, x + w + 1.0, y + h + 1.0) {
                Some(v) => v,
                None => return,
            };
            let r = r.min(w / 2.0).min(h / 2.0);
            let cx = x + w / 2.0;
            let cy = y + h / 2.0;
            let hx = w / 2.0 - r;
            let hy = h / 2.0 - r;
            for yy in ay..=by {
                for xx in ax..=bx {
                    let qx = (xx as f32 + 0.5 - cx).abs() - hx;
                    let qy = (yy as f32 + 0.5 - cy).abs() - hy;
                    let out = (qx.max(0.0).powi(2) + qy.max(0.0).powi(2)).sqrt();
                    let sd = out + qx.max(qy).min(0.0) - r;
                    self.put(xx, yy, rgb, clamp01(0.5 - sd) * alpha);
                }
            }
        }

        /// ARGB biasa (tidak premultiplied), siap untuk Bitmap.setPixels.
        fn pack(&self) -> Vec<i32> {
            self.px
                .iter()
                .map(|p| {
                    let a = p[3];
                    if a <= 0.001 {
                        return 0;
                    }
                    let c = |v: f32| ((v / a).min(1.0) * 255.0 + 0.5) as u32;
                    (((a * 255.0 + 0.5) as u32) << 24 | c(p[0]) << 16 | c(p[1]) << 8 | c(p[2])) as i32
                })
                .collect()
        }
    }

    // ── logo: kuda (siluet yang sama dengan ikon aplikasi), dipecah jadi segitiga bernuansa low-poly ──
    const C_LIGHT: u32 = 0x8DF5B8;
    const C_MID: u32 = 0x52E08A;
    const C_DARK: u32 = 0x2C9A63;
    const C_DEEP: u32 = 0x1B6B47;
    const C_EYE: u32 = 0x0E1914;
    const C_TEXT: u32 = 0xE6F2EA;
    const C_TRACK: u32 = 0x24382E;

    fn bez(p0: P, p1: P, p2: P, p3: P, n: usize, out: &mut Vec<P>) {
        for i in 1..=n {
            let t = i as f32 / n as f32;
            let u = 1.0 - t;
            out.push((
                u * u * u * p0.0 + 3.0 * u * u * t * p1.0 + 3.0 * u * t * t * p2.0 + t * t * t * p3.0,
                u * u * u * p0.1 + 3.0 * u * u * t * p1.1 + 3.0 * u * t * t * p2.1 + t * t * t * p3.1,
            ));
        }
    }

    /// Siluet kuda dari path ikon aplikasi (ic_launcher_foreground), kurva diratakan.
    fn horse_outline() -> Vec<P> {
        let mut v: Vec<P> = vec![(7.0, 21.0), (18.0, 21.0), (18.0, 19.0)];
        bez((18.0, 19.0), (18.0, 14.0), (16.5, 10.5), (14.0, 8.0), 5, &mut v);
        v.extend_from_slice(&[(14.5, 3.5), (11.5, 5.5), (10.0, 5.0), (8.5, 7.5), (4.5, 12.0), (5.2, 14.0), (8.5, 13.0), (10.8, 11.8)]);
        bez((10.8, 11.8), (9.0, 14.0), (7.8, 16.5), (7.0, 19.0), 4, &mut v);
        v
    }

    fn cross(o: P, a: P, b: P) -> f32 {
        (a.0 - o.0) * (b.1 - o.1) - (a.1 - o.1) * (b.0 - o.0)
    }

    /// Pecah poligon (boleh cekung) jadi segitiga dengan metode ear clipping.
    fn triangulate(poly: &[P]) -> Vec<[P; 3]> {
        let mut idx: Vec<usize> = (0..poly.len()).collect();
        let mut area = 0.0;
        for i in 0..poly.len() {
            let a = poly[i];
            let b = poly[(i + 1) % poly.len()];
            area += a.0 * b.1 - b.0 * a.1;
        }
        if area < 0.0 {
            idx.reverse();
        }
        let mut out = Vec::new();
        let mut guard = 0;
        while idx.len() > 3 && guard < 1000 {
            guard += 1;
            let n = idx.len();
            let mut cut = None;
            for i in 0..n {
                let (ia, ib, ic) = (idx[(i + n - 1) % n], idx[i], idx[(i + 1) % n]);
                let (a, b, c) = (poly[ia], poly[ib], poly[ic]);
                if cross(a, b, c) <= 1e-6 {
                    continue; // sudut cekung
                }
                let inside = idx.iter().any(|&j| {
                    if j == ia || j == ib || j == ic {
                        return false;
                    }
                    let p = poly[j];
                    cross(a, b, p) >= 0.0 && cross(b, c, p) >= 0.0 && cross(c, a, p) >= 0.0
                });
                if !inside {
                    cut = Some(i);
                    break;
                }
            }
            match cut {
                Some(i) => {
                    let (ia, ib, ic) = (idx[(i + n - 1) % n], idx[i], idx[(i + 1) % n]);
                    out.push([poly[ia], poly[ib], poly[ic]]);
                    idx.remove(i);
                }
                None => break,
            }
        }
        if idx.len() == 3 {
            out.push([poly[idx[0]], poly[idx[1]], poly[idx[2]]]);
        }
        out
    }

    fn logo(cv: &mut Canvas, cx: f32, cy: f32, size: f32, alpha: f32) {
        // siluet ikon: x 4.5..19.5, y 3.5..23.4 -> kotak 100 (tinggi penuh, lebar menyesuaikan)
        let k = size / 100.0;
        let sc = 100.0 / 19.9;
        let o = (cx - 50.0 * k, cy - 50.0 * k);
        let map = |p: P| (o.0 + ((p.0 - 4.5) * sc + 12.5) * k, o.1 + (p.1 - 3.5) * sc * k);
        let shades = [C_DEEP, C_DARK, C_MID, C_LIGHT];
        for t in triangulate(&horse_outline()) {
            // cahaya dari kiri atas: segitiga makin ke kiri-atas makin terang, dipotong bertingkat
            let gx = (t[0].0 + t[1].0 + t[2].0) / 3.0;
            let gy = (t[0].1 + t[1].1 + t[2].1) / 3.0;
            let l = 1.0 - clamp01(((gx - 4.5) / 15.0) * 0.55 + ((gy - 3.5) / 19.9) * 0.45);
            let q = ((l * 4.0) as usize).min(3);
            cv.tri_g([map(t[0]), map(t[1]), map(t[2])], shades[q], alpha, 0.45);
        }
        // alas
        let b0 = map((5.5, 21.6));
        let b1 = map((19.5, 21.6));
        let b2 = map((19.5, 23.4));
        let b3 = map((5.5, 23.4));
        cv.tri([b0, b1, b2], C_DARK, alpha);
        cv.tri([b0, b2, b3], C_DEEP, alpha);
        // mata
        let e = map((10.6, 8.6));
        cv.line(e, e, 1.1 * sc * k, C_EYE, alpha);
    }

    // ── huruf garis bersudut (tinggi 1, lebar 0.7) ──
    fn glyph(c: char) -> &'static [&'static [P]] {
        match c {
            'C' => &[&[(0.7, 0.14), (0.55, 0.0), (0.15, 0.0), (0.0, 0.15), (0.0, 0.85), (0.15, 1.0), (0.55, 1.0), (0.7, 0.86)]],
            'H' => &[&[(0.0, 0.0), (0.0, 1.0)], &[(0.7, 0.0), (0.7, 1.0)], &[(0.0, 0.5), (0.7, 0.5)]],
            'E' => &[&[(0.7, 0.0), (0.0, 0.0), (0.0, 1.0), (0.7, 1.0)], &[(0.0, 0.5), (0.55, 0.5)]],
            'S' => &[&[
                (0.68, 0.14), (0.52, 0.0), (0.18, 0.0), (0.02, 0.14), (0.02, 0.36), (0.18, 0.5), (0.52, 0.5),
                (0.68, 0.64), (0.68, 0.86), (0.52, 1.0), (0.18, 1.0), (0.02, 0.86),
            ]],
            'P' => &[&[(0.0, 1.0), (0.0, 0.0), (0.5, 0.0), (0.7, 0.1), (0.7, 0.4), (0.5, 0.5), (0.0, 0.5)]],
            'L' => &[&[(0.0, 0.0), (0.0, 1.0), (0.66, 1.0)]],
            'R' => &[&[(0.0, 1.0), (0.0, 0.0), (0.5, 0.0), (0.7, 0.1), (0.7, 0.4), (0.5, 0.5), (0.0, 0.5)], &[(0.36, 0.5), (0.7, 1.0)]],
            _ => &[],
        }
    }

    fn adv(c: char, cap: f32) -> f32 {
        if c == ' ' { cap * 0.55 } else { cap * 0.98 }
    }

    pub fn text_width(s: &str, cap: f32) -> f32 {
        s.chars().map(|c| adv(c, cap)).sum::<f32>() - cap * 0.28
    }

    /// Gambar teks; fa(i) = (alpha, geser x) tiap huruf supaya bisa muncul satu per satu.
    fn text(cv: &mut Canvas, s: &str, x: f32, top: f32, cap: f32, fa: &dyn Fn(usize) -> (f32, f32)) {
        let mut pen = x;
        let half = cap * 0.065;
        for (i, c) in s.chars().enumerate() {
            let (al, dx) = fa(i);
            if al > 0.0 {
                for st in glyph(c) {
                    for w in st.windows(2) {
                        let a = (pen + dx + w[0].0 * cap, top + w[0].1 * cap);
                        let b = (pen + dx + w[1].0 * cap, top + w[1].1 * cap);
                        cv.line(a, b, half, C_TEXT, al);
                    }
                }
            }
            pen += adv(c, cap);
        }
    }

    /// Satu frame splash. t = ms sejak mulai. Hasil: SPLASH_W * SPLASH_H piksel ARGB (latar transparan).
    /// Alur: logo muncul, bar mengisi, bar hilang, logo bergeser ke kiri dan nama muncul huruf demi huruf.
    pub fn splash(t_ms: i32) -> Vec<i32> {
        let t = t_ms.max(0) as f32 * SPEED;
        let mut cv = Canvas::new(SPLASH_W, SPLASH_H);
        let name = NAME;
        let cap = CAP;
        let tw = text_width(name, cap);
        let big = BIG;
        let small = SMALL;
        let gap = GAP;
        let total = small + gap + tw;
        let x0 = (SPLASH_W as f32 - total) / 2.0;
        let end_cx = x0 + small / 2.0;
        let text_x = x0 + small + gap;
        let cy = LOGO_CY;
        // setelah strip selesai, teks memudar selagi kuda terbang (kuda saja yang tiba di menu)
        let text_keep = 1.0 - span(t_ms.max(0) as f32, SPLASH_MS as f32, SPLASH_MS as f32 + 220.0);

        let m = ease_in_out(span(t, 2350.0, 3000.0));
        let appear = span(t, 0.0, 500.0);
        let pop = lerp(0.55, 1.0, ease_out_back(appear));
        let size = lerp(big, small, m) * pop;
        // naik turun seperti kuda di menu utama (+-4 dp tiap 1,4 detik), terus berjalan sampai kuda mendarat
        let float = (t_ms.max(0) as f32 * std::f32::consts::TAU / 2800.0).sin() * 6.0;
        let cx = lerp(SPLASH_W as f32 / 2.0, end_cx, m);
        logo(&mut cv, cx, cy + float, size, clamp01(appear * 1.6));

        // bar: dua tahap supaya terasa memuat sungguhan (cepat, tahan sebentar, lalu selesai)
        let bar_a = span(t, 250.0, 560.0) * (1.0 - span(t, 2300.0, 2600.0));
        if bar_a > 0.0 {
            let bw = 260.0;
            let bx = (SPLASH_W as f32 - bw) / 2.0;
            let by = 292.0;
            let raw = span(t, 450.0, 2300.0);
            let p = if raw < 0.55 { ease_out(raw / 0.55) * 0.62 } else { 0.62 + ease_in_out((raw - 0.55) / 0.45) * 0.38 };
            cv.round_rect(bx, by, bw, 8.0, 4.0, C_TRACK, bar_a);
            let fw = bw * p;
            cv.round_rect(bx, by, fw, 8.0, 4.0, C_MID, bar_a);
            if fw > 10.0 {
                cv.round_rect(bx + fw - 26.0f32.min(fw), by, 26.0f32.min(fw), 8.0, 4.0, C_LIGHT, bar_a * 0.55);
            }
        }

        // nama: tiap huruf masuk dari kiri sambil memudar masuk
        let top = cy - cap / 2.0;
        text(&mut cv, name, text_x, top, cap, &|i| {
            let a = span(t, 2750.0 + i as f32 * 34.0, 2750.0 + i as f32 * 34.0 + 280.0);
            (ease_out(a) * text_keep, (1.0 - ease_out(a)) * -10.0)
        });
        cv.pack()
    }

    pub fn splash_done(t_ms: i32) -> bool {
        t_ms >= SPLASH_MS
    }

    /// Posisi kuda di strip setelah bergeser ke kiri: [pusat x, pusat y, tinggi] (satuan piksel strip).
    /// Kotlin memakainya sebagai titik awal terbang ke ikon kuda di menu.
    pub fn splash_anchor() -> [f32; 3] {
        let tw = text_width(NAME, CAP);
        let total = SMALL + GAP + tw;
        let x0 = (SPLASH_W as f32 - total) / 2.0;
        [x0 + SMALL / 2.0, LOGO_CY, SMALL]
    }

    /// Terbang kuda ke pojok kiri. Keluaran: [kemajuan 0..1 (halus), lengkung 0..1..0 (naik lalu turun), pembesaran sesaat, selesai 0 atau 1].
    /// Kotlin memetakan kemajuan ke koordinat layar: geser dari posisi strip ke ikon kuda di menu, mengecil ke ukuran ikon.
    pub fn fly(t_ms: i32) -> [f32; 4] {
        let u = span(t_ms as f32, SPLASH_MS as f32, (SPLASH_MS + FLY_MS) as f32);
        let p = ease_in_out(u);
        let arc = (u * std::f32::consts::PI).sin();
        [p, arc, 1.0 + 0.10 * arc, if u >= 1.0 { 1.0 } else { 0.0 }]
    }

    pub fn total_ms() -> i32 {
        SPLASH_MS + FLY_MS
    }

    /// Notif pulau. Bulat kecil jatuh dari atas, lalu membesar (pegas) jadi kartu w x h, tahan, lalu mengecil dan naik lagi.
    /// Keluaran: [alpha, lebar, tinggi, y atas, radius sudut, alpha isi, selesai (0 atau 1)].
    pub fn island(t_ms: i32, hold_ms: i32, w: f32, h: f32, d: f32, top: f32) -> [f32; 7] {
        let t = t_ms.max(0) as f32;
        let hold = hold_ms.max(0) as f32;
        let drop_end = 300.0;
        let open_end = 760.0;
        let tc = open_end + hold; // mulai menutup

        // jatuh
        let y_drop = lerp(-d - 10.0, top, ease_out_back(span(t, 0.0, drop_end)));
        // membesar dengan pegas (sedikit melampaui lalu mengendap)
        let u = span(t, drop_end, open_end);
        let sp = if u <= 0.0 { 0.0 } else { if u >= 1.0 { 1.0 } else { 1.0 - (-5.0 * u).exp() * (5.5 * u).cos() } };
        // mengecil
        let cl = ease_in_out(span(t, tc + 90.0, tc + 430.0));
        let grow = sp * (1.0 - cl);
        let wd = lerp(d, w, grow).max(d * 0.9);
        let ht = lerp(d, h, grow).max(d * 0.9);
        // naik keluar layar
        let up = ease_in_out(span(t, tc + 430.0, tc + 650.0));
        let y = lerp(y_drop, -ht - 12.0, up);
        let content = span(t, drop_end + 220.0, drop_end + 420.0) * (1.0 - span(t, tc, tc + 140.0));
        let done = if t >= tc + 650.0 { 1.0 } else { 0.0 };
        [1.0, wd, ht, y, wd.min(ht) / 2.0, content, done]
    }

    pub fn island_total_ms(hold_ms: i32) -> i32 {
        760 + hold_ms.max(0) + 650
    }
}

// ── pintu masuk JNI untuk UI ──
fn write_floats(env: &mut JNIEnv, a: &jni::objects::JFloatArray, v: &[f32]) -> bool {
    env.set_float_array_region(a, 0, v).is_ok()
}

/// Gambar satu frame splash ke buf (ARGB, SPLASH_W x SPLASH_H = 720 x 400). Hasil 1 kalau animasi sudah selesai,
/// 0 kalau belum, -1 kalau gagal (buf terlalu kecil atau Rust error). Kotlin lalu memakai versi sederhananya.
#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nSplash<'a>(mut env: JNIEnv<'a>, _c: JClass<'a>, buf: JIntArray<'a>, t_ms: jint) -> jint {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let len = env.get_array_length(&buf).ok()? as usize;
        if len < ui::SPLASH_W * ui::SPLASH_H {
            return None;
        }
        let px = ui::splash(t_ms);
        env.set_int_array_region(&buf, 0, &px).ok()?;
        Some(if ui::splash_done(t_ms) { 1 } else { 0 })
    }));
    match r {
        Ok(Some(v)) => v,
        _ => -1,
    }
}

/// Lamanya splash (ms), supaya Kotlin tidak perlu menebak.
#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nSplashMs<'a>(_env: JNIEnv<'a>, _c: JClass<'a>) -> jint {
    ui::SPLASH_MS
}

/// Titik awal terbang: [pusat x, pusat y, tinggi] kuda di strip splash. Hasil 1 kalau berhasil.
#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nSplashAnchor<'a>(mut env: JNIEnv<'a>, _c: JClass<'a>, out: jni::objects::JFloatArray<'a>) -> jint {
    let r = catch_unwind(AssertUnwindSafe(|| if write_floats(&mut env, &out, &ui::splash_anchor()) { Some(1) } else { None }));
    match r {
        Ok(Some(v)) => v,
        _ => -1,
    }
}

/// Geometri terbang kuda pada waktu t_ms (waktu splash, mulai dari 0). out (4 angka): kemajuan, lengkung, pembesaran, selesai.
/// Hasil 1 kalau selesai, 0 kalau belum, -1 kalau gagal.
#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nFly<'a>(mut env: JNIEnv<'a>, _c: JClass<'a>, t_ms: jint, out: jni::objects::JFloatArray<'a>) -> jint {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let v = ui::fly(t_ms);
        if !write_floats(&mut env, &out, &v) {
            return None;
        }
        Some(if v[3] > 0.5 { 1 } else { 0 })
    }));
    match r {
        Ok(Some(v)) => v,
        _ => -1,
    }
}

/// Lama terbang kuda (ms).
#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nFlyMs<'a>(_env: JNIEnv<'a>, _c: JClass<'a>) -> jint {
    ui::FLY_MS
}

/// Geometri notif pulau pada waktu t_ms. out (7 angka): alpha, lebar, tinggi, y atas, radius, alpha isi, selesai.
/// Hasil 1 kalau selesai, 0 kalau belum, -1 kalau gagal.
#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nIsland<'a>(
    mut env: JNIEnv<'a>, _c: JClass<'a>, t_ms: jint, hold_ms: jint, w: f32, h: f32, d: f32, top: f32, out: jni::objects::JFloatArray<'a>,
) -> jint {
    let r = catch_unwind(AssertUnwindSafe(|| {
        let v = ui::island(t_ms, hold_ms, w, h, d, top);
        if !write_floats(&mut env, &out, &v) {
            return None;
        }
        Some(if v[6] > 0.5 { 1 } else { 0 })
    }));
    match r {
        Ok(Some(v)) => v,
        _ => -1,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_chesshelper_Native_nIslandMs<'a>(_env: JNIEnv<'a>, _c: JClass<'a>, hold_ms: jint) -> jint {
    ui::island_total_ms(hold_ms)
}

#[cfg(test)]
mod ui_tests {
    use super::ui;

    #[test]
    fn splash_frame_size_and_content() {
        let a = ui::splash(0);
        assert_eq!(a.len(), ui::SPLASH_W * ui::SPLASH_H);
        let b = ui::splash(1500);
        assert!(b.iter().any(|&p| (p >> 24) & 255 != 0), "logo harus terlihat");
        assert!(ui::splash_done(ui::SPLASH_MS) && !ui::splash_done(100));
    }

    #[test]
    fn fly_goes_from_zero_to_one_and_text_fades() {
        let start = ui::fly(ui::SPLASH_MS);
        let mid = ui::fly(ui::SPLASH_MS + ui::FLY_MS / 2);
        let end = ui::fly(ui::total_ms());
        assert!(start[0] < 0.001 && start[3] < 0.5, "belum terbang");
        assert!(mid[0] > 0.3 && mid[0] < 0.7 && mid[1] > 0.95 && mid[2] > 1.05, "tengah jalan: lengkung dan pembesaran puncak");
        assert!((end[0] - 1.0).abs() < 1e-5 && end[3] > 0.5 && end[1] < 0.01, "mendarat");
        assert_eq!(ui::total_ms(), ui::SPLASH_MS + ui::FLY_MS);
        // kemajuan tidak pernah mundur
        let mut prev = -1.0f32;
        for t in (ui::SPLASH_MS - 100..=ui::total_ms() + 100).step_by(8) {
            let p = ui::fly(t)[0];
            assert!(p + 1e-6 >= prev);
            prev = p;
        }
        // teks (piksel di sisi kanan strip) hilang di akhir, kuda (sisi kiri) tetap ada
        let a = ui::splash(ui::SPLASH_MS);
        let z = ui::splash(ui::total_ms());
        let anchor = ui::splash_anchor();
        let w = ui::SPLASH_W;
        let side = |px: &Vec<i32>, x0: usize, x1: usize| px.chunks(w).map(|r| r[x0..x1].iter().filter(|&&p| (p >> 24) & 255 > 40).count()).sum::<usize>();
        let right = (anchor[0] + anchor[2]) as usize + 20;
        assert!(side(&a, right, w) > 100, "teks terlihat di akhir strip");
        assert_eq!(side(&z, right, w), 0, "teks hilang waktu mendarat");
        assert!(side(&z, 0, right) > 500, "kuda tetap terlihat");
    }

    #[test]
    fn splash_anchor_is_inside_strip() {
        let a = ui::splash_anchor();
        assert!(a[0] > 0.0 && a[0] < ui::SPLASH_W as f32 / 2.0 && a[1] > 0.0 && a[2] > 20.0);
        // kuda yang digambar memang ada di sekitar titik itu
        let px = ui::splash(ui::SPLASH_MS);
        let (cx, cy) = (a[0] as usize, a[1] as usize);
        let mut hit = 0;
        for y in cy.saturating_sub(30)..cy + 30 { for x in cx.saturating_sub(20)..cx + 20 { if (px[y * ui::SPLASH_W + x] >> 24) & 255 > 40 { hit += 1; } } }
        assert!(hit > 200, "kuda ada di titik jangkar");
    }

    #[test]
    fn island_lifecycle() {
        let hold = 1500;
        let total = ui::island_total_ms(hold);
        let first = ui::island(0, hold, 300.0, 48.0, 14.0, 20.0);
        assert!(first[3] < 0.0, "mulai di atas layar");
        let mid = ui::island(900, hold, 300.0, 48.0, 14.0, 20.0);
        assert!((mid[1] - 300.0).abs() < 1.0 && (mid[2] - 48.0).abs() < 1.0 && mid[5] > 0.99);
        let end = ui::island(total, hold, 300.0, 48.0, 14.0, 20.0);
        assert!(end[6] > 0.5 && end[3] < 0.0);
        for t in 0..total {
            let v = ui::island(t, hold, 300.0, 48.0, 14.0, 20.0);
            assert!(v[1] >= 12.0 && v[2] >= 12.0 && v[1] < 400.0);
        }
    }
}
