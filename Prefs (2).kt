package com.chesshelper

import android.content.Context

class Prefs(c: Context) {
    private val sp = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    companion object {
        val PRESET = intArrayOf(
            0xFF2E9E5B.toInt(), 0xFF2979FF.toInt(), 0xFFFF9800.toInt(), 0xFFE53935.toInt(),
            0xFFFFEB3B.toInt(), 0xFF9C27B0.toInt(), 0xFF00BCD4.toInt(), 0xFFFFFFFF.toInt()
        )
        val DEF = intArrayOf(PRESET[0], PRESET[1], PRESET[2])
    }
    fun color(i: Int) = sp.getInt("c$i", DEF[i])
    fun setColor(i: Int, v: Int) = sp.edit().putInt("c$i", v).apply()
    var width: Int
        get() = sp.getInt("w", 8)
        set(v) = sp.edit().putInt("w", v).apply()
    var count: Int
        get() = sp.getInt("lines", 3)
        set(v) = sp.edit().putInt("lines", v).apply()
    var seconds: Int
        get() = sp.getInt("t", 3)
        set(v) = sp.edit().putInt("t", v).apply()
    var white: Boolean
        get() = sp.getBoolean("white", true)
        set(v) = sp.edit().putBoolean("white", v).apply()
    /** 0 = otomatis, 1 = selalu putih, 2 = selalu hitam. `white` = warna yang sedang dipakai. */
    var mode: Int
        get() = sp.getInt("mode", 0)
        set(v) {
            sp.edit().putInt("mode", v).apply()
            if (v != 0) white = v == 1
        }
    /** Tutup menu otomatis setelah saran muncul, supaya papan tidak tertutup. */
    var autoClose: Boolean
        get() = sp.getBoolean("autoclose", true)
        set(v) = sp.edit().putBoolean("autoclose", v).apply()
    /** Fast Checkmate: pencarian mat paksa lengkap; mat yang ketemu selalu menang atas langkah lain. */
    var fastMate: Boolean
        get() = sp.getBoolean("fastmate", true)
        set(v) = sp.edit().putBoolean("fastmate", v).apply()
    /** Avoid draws: hindari langkah yang mengulang posisi, seri mati, atau stalemate (kalau tidak jauh lebih buruk). */
    var avoidDraws: Boolean
        get() = sp.getBoolean("avoiddraws", true)
        set(v) = sp.edit().putBoolean("avoiddraws", v).apply()
    /** Type your elo: 0 = mati, selain itu engine memilih langkah seperti pemain level itu. */
    var elo: Int
        get() = sp.getInt("elo", 0)
        set(v) = sp.edit().putInt("elo", v).apply()
    /** Eco mode: Stockfish pakai separuh thread supaya HP lebih dingin. */
    var eco: Boolean
        get() = sp.getBoolean("eco", false)
        set(v) = sp.edit().putBoolean("eco", v).apply()
    /** Nyalakan Mode Main otomatis begitu overlay jalan / selesai belajar, jadi panah langsung muncul. */
    var autoPlay: Boolean
        get() = sp.getBoolean("autoplay", true)
        set(v) = sp.edit().putBoolean("autoplay", v).apply()
    /** Nomor pembaruan terakhir yang sudah dilihat di layar "Apa yang baru". */
    var newsSeen: Int
        get() = sp.getInt("newsSeen", 0)
        set(v) = sp.edit().putInt("newsSeen", v).apply()
    var bubX: Int
        get() = sp.getInt("bubx", -1)
        set(v) = sp.edit().putInt("bubx", v).apply()
    var bubY: Int
        get() = sp.getInt("buby", -1)
        set(v) = sp.edit().putInt("buby", v).apply()
    var bx: Float
        get() = sp.getFloat("bx", 0f)
        set(v) = sp.edit().putFloat("bx", v).apply()
    var by: Float
        get() = sp.getFloat("by", 0f)
        set(v) = sp.edit().putFloat("by", v).apply()
    var bs: Float
        get() = sp.getFloat("bs", 0f)
        set(v) = sp.edit().putFloat("bs", v).apply()
    var tutorSeen: Boolean
        get() = sp.getBoolean("tutorSeen", false)
        set(v) = sp.edit().putBoolean("tutorSeen", v).apply()
    val boardSet: Boolean get() = bs > 0f
    val learned: Boolean get() = !sp.getString("tpl", "").isNullOrEmpty()
}

/** Daftar "Apa yang baru". Naikkan LEVEL tiap rilis supaya pemberitahuan muncul lagi sekali. */
object Changelog {
    const val LEVEL = 87
    class Item(val icon: Ic, val title: String, val text: String)
    val items = listOf(
        Item(Ic.REPEAT, "Avoid draws", "Kalau langkah terbaik akan mengulang posisi yang sudah pernah muncul, menuju seri mati (raja dan paling banyak satu bidak ringan), atau membuat lawan stalemate, panah memilih langkah lain yang selisihnya paling banyak 0,8 pion. Tidak dipakai kalau kamu sudah jelas kalah (1,5 pion atau lebih), karena seri justru bagus."),
        Item(Ic.GAUGE, "Type your elo", "Pilih level di Pengaturan (400 sampai 2400). Semua langkah legal dinilai lalu satu dipilih dengan derau seperti pemain level itu, jadi panah 1 bisa sengaja kurang tepat. Mat dalam 1 langkah selalu dimainkan. Ini perkiraan, bukan rating yang dikalibrasi."),
        Item(Ic.LEAF, "Eco mode dan Cooling", "Eco mode: Stockfish pakai separuh thread. Cooling otomatis: kalau baterai 42 C atau lebih, atau 15 persen ke bawah dan tidak diisi, Stockfish ikut hemat thread dan catatan panel bilang begitu. Stockfish sendiri tidak dilemahkan."),
        Item(Ic.CROWN, "Fast Checkmate", "Pencarian mat paksa lengkap: setiap serangan dan setiap pembelaan dicoba (langkah diam, pengorbanan, promosi, en passant, rokade, stalemate tidak dihitung menang). Kalau ada mat paksa, panah 1 langsung menunjuknya dan labelnya \"Mat N\". Mat yang ditampilkan selalu asli. Nyalakan atau matikan di Pengaturan."),
        Item(Ic.TARGET, "Panah tidak ngaco lagi", "Bidak yang sedang kamu sentuh atau angkat (jadi transparan) dulu bisa salah terbaca, lalu engine menyarankan langkah mustahil. Sekarang bacaan dicocokkan dengan posisi sebelumnya dan langkah legal sesudahnya, jadi salah baca satu-dua bidak dikoreksi otomatis."),
        Item(Ic.LEARN, "Belajar bisa di tengah game", "Kalau bacaan papan kacau, tekan Belajar kapan saja. Kalau papan bukan posisi awal, warna latar papan dikalibrasi ulang dan bentuk bidak yang tersimpan tetap dipakai, tidak lagi disuruh mulai dari awal."),
        Item(Ic.TARGET, "Panah jauh lebih cepat", "Saran pertama muncul sekitar 1 detik setelah lawan jalan, seperti petunjuk Chess.com, lalu disempurnakan diam-diam sampai waktu mikir yang kamu atur. Engine dipanaskan sejak overlay mulai, dan pembacaan papan tidak menunggu lama lagi."),
        Item(Ic.PLAY, "Mode Main otomatis", "Mode Main menyala sendiri saat overlay mulai dan setelah Belajar selesai, jadi panah langsung keluar di giliranmu. Bisa dimatikan di Pengaturan."),
        Item(Ic.BOARD, "Fix bacaan papan janggal", "Pesan \"jumlah bidak putih mustahil\" diperbaiki: menu yang menutupi papan disembunyikan dengan benar, bacaan diulang otomatis sampai 3 kali, dan salah baca bidak dikoreksi sendiri."),
        Item(Ic.SPARK, "Tutorial beranimasi", "Halaman tutorial sekarang bergeser mulus, ikonnya berdenyut, dan penanda halamannya ikut bergerak."),
        Item(Ic.BELL, "Pemberitahuan Apa yang baru", "Layar ini muncul sekali tiap ada pembaruan. Bisa dibuka lagi lewat ikon lonceng di atas.")
    )
}
