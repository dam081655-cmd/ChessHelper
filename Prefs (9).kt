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
        /** Warna bawaan UI menu (sama dengan tampilan lama). */
        val UI_ACCENT = 0xFF52E08A.toInt()
        val UI_PANEL = 0xFF111C17.toInt()
        val UI_BUTTON = 0xFF2A3F36.toInt()
        /** Warna cepat di pemilih warna: aksen, latar menu, tombol. */
        val SW_ACCENT = intArrayOf(
            0xFF52E08A.toInt(), 0xFF4DA3FF.toInt(), 0xFFB388FF.toInt(), 0xFFFF6FB5.toInt(),
            0xFFFF5A5F.toInt(), 0xFFFFA94D.toInt(), 0xFFFFD84D.toInt(), 0xFF3DDBD9.toInt()
        )
        val SW_PANEL = intArrayOf(
            0xFF111C17.toInt(), 0xFF0F1724.toInt(), 0xFF1A1226.toInt(), 0xFF22141A.toInt(),
            0xFF141414.toInt(), 0xFF1B1B22.toInt(), 0xFFE9EEF2.toInt(), 0xFFF4EFE6.toInt()
        )
        val SW_BUTTON = intArrayOf(
            0xFF2A3F36.toInt(), 0xFF2A3A55.toInt(), 0xFF3B2F55.toInt(), 0xFF553040.toInt(),
            0xFF383838.toInt(), 0xFF45403A.toInt(), 0xFFC9D3DA.toInt(), 0xFFE3D9C6.toInt()
        )
    }
    fun color(i: Int) = sp.getInt("c$i", DEF[i])
    fun setColor(i: Int, v: Int) = sp.edit().putInt("c$i", v).apply()
    var width: Int
        get() = sp.getInt("w", 8)
        set(v) = sp.edit().putInt("w", v).apply()
    var count: Int
        get() = sp.getInt("lines", 3)
        set(v) = sp.edit().putInt("lines", v).apply()
    /** Waktu mikir engine dalam detik. 0 = Instant (default). */
    var seconds: Int
        get() = sp.getInt("t0", 0).coerceIn(0, 10)
        set(v) = sp.edit().putInt("t0", v).apply()
    /** Waktu mikir sebenarnya dalam milidetik; Instant = 150 ms. */
    val thinkMs: Long get() = if (seconds <= 0) 150L else seconds * 1000L
    /** Ukuran menu in-game: 0 = kecil, 1 = sedang, 2 = besar. */
    var uiSize: Int
        get() = sp.getInt("uisize", 1).coerceIn(0, 2)
        set(v) = sp.edit().putInt("uisize", v).apply()
    val uiScale: Float get() = floatArrayOf(0.9f, 1f, 1.15f)[uiSize]
    /** Keburaman menu in-game: 0 = 100%, 1 = 85%, 2 = 70%, 3 = 55%. */
    var uiOpacity: Int
        get() = sp.getInt("uiopacity", 0).coerceIn(0, 3)
        set(v) = sp.edit().putInt("uiopacity", v).apply()
    val uiAlpha: Float get() = intArrayOf(100, 85, 70, 55)[uiOpacity] / 100f
    /** Ukuran ikon melayang: 0 = kecil, 1 = sedang, 2 = besar. */
    var bubbleSize: Int
        get() = sp.getInt("bubsize", 1).coerceIn(0, 2)
        set(v) = sp.edit().putInt("bubsize", v).apply()
    val bubbleDp: Int get() = intArrayOf(44, 54, 66)[bubbleSize]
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
    /** Tema UI menu: 0 = Normal, 1 = Liquid Glass, 2 = Normal + Liquid Glass. */
    var theme: Int
        get() = sp.getInt("theme", 0).coerceIn(0, 2)
        set(v) = sp.edit().putInt("theme", v).apply()
    /** Warna aksen UI (tombol utama, sorotan, garis tepi bercahaya). */
    var uiAccent: Int
        get() = sp.getInt("ui_accent", UI_ACCENT)
        set(v) = sp.edit().putInt("ui_accent", v).apply()
    /** Warna latar menu. */
    var uiPanel: Int
        get() = sp.getInt("ui_panel", UI_PANEL)
        set(v) = sp.edit().putInt("ui_panel", v).apply()
    /** Warna tombol dan saklar. */
    var uiButton: Int
        get() = sp.getInt("ui_button", UI_BUTTON)
        set(v) = sp.edit().putInt("ui_button", v).apply()
    /** Blur di belakang menu pada tema kaca (hanya Android 12 ke atas). */
    var glassBlur: Boolean
        get() = sp.getBoolean("glassblur", true)
        set(v) = sp.edit().putBoolean("glassblur", v).apply()
    fun resetUiColors() { sp.edit().remove("ui_accent").remove("ui_panel").remove("ui_button").apply() }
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
    /** Posisi menu yang digeser pengguna (-1 = otomatis di dekat ikon melayang). */
    var panX: Int
        get() = sp.getInt("panx", -1)
        set(v) = sp.edit().putInt("panx", v).apply()
    var panY: Int
        get() = sp.getInt("pany", -1)
        set(v) = sp.edit().putInt("pany", v).apply()
    var bx: Float
        get() = sp.getFloat("bx", 0f)
        set(v) = sp.edit().putFloat("bx", v).apply()
    var by: Float
        get() = sp.getFloat("by", 0f)
        set(v) = sp.edit().putFloat("by", v).apply()
    var bs: Float
        get() = sp.getFloat("bs", 0f)
        set(v) = sp.edit().putFloat("bs", v).apply()
    /** Ikon penilaian langkah (Brilliant ... Blunder) di papan. */
    var icons: Boolean
        get() = sp.getBoolean("icons", true)
        set(v) = sp.edit().putBoolean("icons", v).apply()
    /** Koordinat langkah saran (mis. e2 → e4) menempel di kanan ikon kuda yang melayang. */
    var coords: Boolean
        get() = sp.getBoolean("coords", true)
        set(v) = sp.edit().putBoolean("coords", v).apply()
    /** Peringatan saat lawan salah langkah. */
    var oppAlert: Boolean
        get() = sp.getBoolean("oppalert", true)
        set(v) = sp.edit().putBoolean("oppalert", v).apply()
    /** Prediksi lawan: jawaban dihitung lebih dulu selagi menunggu. */
    var ponder: Boolean
        get() = sp.getBoolean("ponder", true)
        set(v) = sp.edit().putBoolean("ponder", v).apply()
    /** Tampilkan eval, kedalaman, dan garis terbaik di panel. */
    var showLine: Boolean
        get() = sp.getBoolean("showline", true)
        set(v) = sp.edit().putBoolean("showline", v).apply()
    /** Kotak Best / Mid / Worst (semua langkah dinilai). */
    var boxes: Boolean
        get() = sp.getBoolean("boxes", false)
        set(v) = sp.edit().putBoolean("boxes", v).apply()
    /** Brilliant ideas / Rain: cari pengorbanan Brilliant di setiap giliranmu. */
    var brilliant: Boolean
        get() = sp.getBoolean("brilliant", false)
        set(v) = sp.edit().putBoolean("brilliant", v).apply()
    var tutorSeen: Boolean
        get() = sp.getBoolean("tutorSeen", false)
        set(v) = sp.edit().putBoolean("tutorSeen", v).apply()
    /** Bahasa aplikasi (tag BCP-47). Default English (United States). */
    var lang: String
        get() = sp.getString("lang", I18n.DEFAULT) ?: I18n.DEFAULT
        set(v) = sp.edit().putString("lang", v).apply()
    val boardSet: Boolean get() = bs > 0f
    val learned: Boolean get() = !sp.getString("tpl", "").isNullOrEmpty()
}

/** Daftar "Apa yang baru". Naikkan LEVEL tiap rilis supaya pemberitahuan muncul lagi sekali. */
object Changelog {
    const val LEVEL = 93
    class Item(val icon: Ic, val title: String, val text: String)
    fun items(): List<Item> = if (I18n.cur == "id") itemsId else itemsEn
    private val itemsId = listOf(
        Item(Ic.SEARCH, "Cari papan otomatis lebih kuat", "Pencari papan sekarang dua tahap: tahap teliti, lalu tahap longgar kalau yang pertama gagal (papan lebih kecil, kontras rendah, atau bertekstur). Saat mencari ada garis pemindai, dan kotak hijau meluncur halus ke papan yang ketemu."),
        Item(Ic.GEAR, "Menu bisa digeser", "Seret bagian atas menu (garis kecil, ikon, atau judul) ke mana pun. Posisinya diingat. Ketuk dua kali bagian itu untuk mengembalikan menu ke dekat ikon melayang."),
        Item(Ic.SPARK, "Animasi lebih halus", "Layar atur papan, tandai manual, dan Review sekarang muncul dan menutup dengan fade. Menu kembali dengan animasi setelah layar-layar itu ditutup. Ikon melayang berdenyut selama engine berpikir. Semua tombol punya efek pantul saat dilepas."),
        Item(Ic.GEAR, "Mikir instan dan UI in-game bisa diatur", "Waktu mikir engine sekarang default Instan (sekitar 0,15 detik) dan bisa dinaikkan sampai 10 detik di layar utama. Di Pengaturan in-game ada bagian baru: ukuran menu (kecil, sedang, besar), keburaman menu (100% sampai 55%), dan ukuran ikon melayang."),
        Item(Ic.PLAY, "Tombol Luncurkan dan pilihan bahasa", "Tombol besar di layar utama sekarang bernama Luncurkan: sekali ketuk langsung menyalakan overlay dan membuka aplikasi caturmu. Kalau izin overlay belum aktif, layar izinnya langsung terbuka. Ada juga tombol bahasa di pojok kanan atas (default English, United States) dengan 13 bahasa."),
        Item(Ic.SPARK, "Tema UI dan warna bebas", "Di Pengaturan > Tampilan ada 3 tema: Normal (papan catur tipis dengan tepi bercahaya), Liquid Glass (menu bening seperti kaca, dengan kilau yang bergerak dan blur di Android 12 ke atas), dan Normal + Liquid Glass (latar Normal tapi tombol dan saklar bergaya kaca). Warna aksen, warna latar menu, dan warna tombol bisa diganti sesuka hati: pilih warna cepat atau geser batang Hue, Saturation, dan Value. Tombol Kembalikan warna awal ada di bawahnya."),
        Item(Ic.GEAR, "Menu baru: ringkas dan beranimasi", "Menu in-game tidak lagi memenuhi layar (tinggi dibatasi, isi bisa digulir). Latarnya papan catur tipis dengan koordinat di kiri (angka 8 sampai 1) dan di bawah (huruf a sampai h), penanda koordinat berjalan, garis tepi bercahaya yang berputar, dan isi menu muncul satu per satu. Pengaturan sekarang halaman sendiri: ketuk Pengaturan dan halaman bergeser ke kanan, ketuk panah kembali dan bergeser ke kiri. Semua opsi jadi saklar yang lebih gampang disentuh."),
        Item(Ic.BOOK, "Review game", "Tombol Review di menu: seluruh game yang terekam dinilai Stockfish. Tiap langkah dapat Brilliant, Great, Best, Excellent, Good, Inaccuracy, Mistake, Miss, atau Blunder, ada Accuracy putih dan hitam, dan Sebelumnya/Berikutnya menelusuri kesalahan di papan kecil (panah merah = yang dimainkan, biru = yang lebih baik). Butuh ChessHelper.apk yang penuh (ada Stockfish)."),
        Item(Ic.STAR, "Ikon langkah dan peringatan lawan", "Setelah tiap langkah muncul ikon penilaian di pojok kotak tujuan. Kalau lawan salah langkah (Mistake, Miss, Blunder) ada peringatan, karena peluang menangmu naik."),
        Item(Ic.TARGET, "Kotak Best / Mid / Worst", "Di Pengaturan: semua langkah legal dinilai, lalu kotak biru = terbaik, kuning = tengah, merah = terburuk, masing-masing dengan peluang menang dan akurasi."),
        Item(Ic.GAUGE, "Eval dan garis terbaik", "Panel menampilkan eval (+0.85 atau M3), kedalaman, node, kecepatan, dan garis terbaik dalam notasi SAN."),
        Item(Ic.SPARK, "Brilliant ideas", "Di Pengaturan: setiap giliranmu semua langkah diperiksa. Pengorbanan yang sehat (tetap dalam 25 cp dari langkah terbaik, posisi belum menang jelas) digambar sebagai panah cyan. Kalau tidak ada, panel bilang begitu."),
        Item(Ic.REPEAT, "Prediksi lawan", "Selagi menunggu lawan, engine menebak balasannya dan menyiapkan jawabanmu. Kalau tebakannya cocok, panah muncul hampir seketika. Berhenti sendiri di Eco mode atau HP panas."),
        Item(Ic.TARGET, "Panah basi diperbaiki", "Dulu kalau papan berubah saat engine masih berpikir (lawan jalan atau kamu menekan Urung), panah lama tetap menempel. Sekarang panah dibuang, papan dibaca ulang, dan layar yang redup karena dialog tidak lagi terbaca sebagai posisi."),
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

    private val itemsEn = listOf(
        Item(Ic.SEARCH, "Stronger automatic board search", "The board finder now runs in two passes: a careful one, then a relaxed one if the first fails (smaller boards, low contrast, or textured). A scan line shows while searching, and the green box glides to the board it found."),
        Item(Ic.GEAR, "Movable menu", "Drag the top of the menu (the small bar, the icon, or the title) anywhere. The position is remembered. Double-tap that area to put the menu back next to the floating icon."),
        Item(Ic.SPARK, "Smoother animations", "The board setup, manual learn, and Review screens now fade in and out. The menu returns with an animation after they close. The floating icon pulses while the engine thinks. Every button bounces when released."),
        Item(Ic.GEAR, "Instant thinking and adjustable in-game UI", "Engine thinking time now defaults to Instant (about 0.15 seconds) and can be raised up to 10 seconds on the main screen. In-game Settings has a new section: menu size (small, medium, large), menu opacity (100% down to 55%) and floating icon size."),
        Item(Ic.PLAY, "Launch button and language picker", "The big button on the main screen is now called Launch: one tap starts the overlay and opens your chess app. If the overlay permission is missing, its settings screen opens right away. There is also a language button at the top right (default English, United States) with 13 languages."),
        Item(Ic.SPARK, "UI themes and free colors", "Settings > Appearance has 3 themes: Normal (a faint chessboard with glowing edges), Liquid Glass (a see-through glass menu with a moving shine and blur on Android 12 and up), and Normal + Liquid Glass (Normal background with glass-style buttons and switches). Accent, menu background and button colors can be changed freely: pick a quick color or drag the Hue, Saturation and Value bars. A reset button sits below them."),
        Item(Ic.GEAR, "New menu: compact and animated", "The in-game menu no longer fills the screen (limited height, scrollable). The background is a faint chessboard with coordinates on the left (8 to 1) and bottom (a to h), a moving coordinate marker, a rotating glowing border, and menu items that appear one by one. Settings is now its own page that slides in and out. All options are easier-to-tap switches."),
        Item(Ic.BOOK, "Game review", "The Review button in the menu: Stockfish rates the whole recorded game. Every move gets Brilliant, Great, Best, Excellent, Good, Inaccuracy, Mistake, Miss or Blunder, there is White and Black Accuracy, and Previous/Next walks through mistakes on a small board (red arrow = played, blue = better). Needs the full ChessHelper.apk (with Stockfish)."),
        Item(Ic.STAR, "Move icons and opponent alerts", "After each move a rating icon appears on the destination square. If the opponent blunders (Mistake, Miss, Blunder) you get an alert because your win chance went up."),
        Item(Ic.TARGET, "Best / Mid / Worst boxes", "In Settings: every legal move is rated, then blue box = best, yellow = middle, red = worst, each with win chance and accuracy."),
        Item(Ic.GAUGE, "Eval and best line", "The panel shows eval (+0.85 or M3), depth, nodes, speed and the best line in SAN notation."),
        Item(Ic.SPARK, "Brilliant ideas", "In Settings: on every turn of yours all moves are checked. Healthy sacrifices (within 25 cp of the best move, position not clearly winning) are drawn as a cyan arrow. If there are none, the panel says so."),
        Item(Ic.REPEAT, "Opponent prediction", "While waiting for the opponent, the engine guesses the reply and prepares your answer. If the guess is right, the arrow appears almost instantly. It stops by itself in Eco mode or when the phone is hot."),
        Item(Ic.TARGET, "Stale arrows fixed", "Before, if the board changed while the engine was thinking (opponent moved or you pressed Undo), the old arrow stayed. Now the arrow is removed, the board is re-read, and a screen dimmed by a dialog is no longer read as a position."),
        Item(Ic.REPEAT, "Avoid draws", "If the best move would repeat a position, head to a dead draw (king plus at most one minor piece), or stalemate the opponent, the arrow picks another move that is at most 0.8 pawns worse. Not used when you are clearly losing (1.5 pawns or more), because a draw is good then."),
        Item(Ic.GAUGE, "Type your elo", "Pick a level in Settings (400 to 2400). All legal moves are rated and one is picked with noise like a player of that level, so arrow 1 may be deliberately imperfect. Mate in 1 is always played. This is an estimate, not a calibrated rating."),
        Item(Ic.LEAF, "Eco mode and Cooling", "Eco mode: Stockfish uses half the threads. Auto cooling: if the battery is 42 C or hotter, or 15 percent or lower and not charging, Stockfish also saves threads and the panel note says so. Stockfish itself is not weakened."),
        Item(Ic.CROWN, "Fast Checkmate", "A full forced-mate search: every attack and every defense is tried (quiet moves, sacrifices, promotions, en passant, castling; stalemate does not count as a win). If a forced mate exists, arrow 1 points to it labeled Mate N. Shown mates are always real. Toggle in Settings."),
        Item(Ic.TARGET, "Arrows no longer go wild", "A piece you are touching or lifting (semi-transparent) used to be misread, and the engine suggested impossible moves. Now readings are matched with the previous position and the legal moves after it, so one or two misread pieces are corrected automatically."),
        Item(Ic.LEARN, "Learn works mid-game", "If the board reading gets messy, press Learn any time. If the board is not the starting position, the board background colors are recalibrated and the saved piece shapes are kept, so you no longer have to start from the beginning."),
        Item(Ic.TARGET, "Much faster arrows", "The first suggestion appears about 1 second after the opponent moves, like Chess.com hints, then is quietly refined up to the thinking time you set. The engine is warmed up when the overlay starts and board reading no longer waits long."),
        Item(Ic.PLAY, "Auto Play mode", "Play mode turns on by itself when the overlay starts and after Learn finishes, so arrows come out on your turn. Can be turned off in Settings."),
        Item(Ic.BOARD, "Odd board reading fixed", "The message about an impossible number of white pieces is fixed: menus covering the board are hidden properly, reading is retried up to 3 times, and misread pieces are corrected automatically."),
        Item(Ic.SPARK, "Animated tutorial", "The tutorial pages now slide smoothly, the icon pulses and the page dots move along."),
        Item(Ic.BELL, "What’s new notice", "This screen appears once per update. You can reopen it with the bell icon at the top.")
    )
}

/** Bahasa aplikasi. Default English (United States). Teks yang belum ada terjemahannya otomatis jatuh ke English. */
object I18n {
    class Lang(val tag: String, val name: String, val code: String, val rtl: Boolean = false)
    val LANGS = listOf(
        Lang("en-US", "English (United States)", "EN"),
        Lang("id", "Bahasa Indonesia", "ID"),
        Lang("es", "Español", "ES"),
        Lang("fr", "Français", "FR"),
        Lang("de", "Deutsch", "DE"),
        Lang("pt-BR", "Português (Brasil)", "PT"),
        Lang("ru", "Русский", "RU"),
        Lang("ar", "العربية", "AR", true),
        Lang("hi", "हिन्दी", "HI"),
        Lang("zh-CN", "中文 (简体)", "ZH"),
        Lang("ja", "日本語", "JA"),
        Lang("ko", "한국어", "KO"),
        Lang("tr", "Türkçe", "TR")
    )
    const val DEFAULT = "en-US"
    var cur = DEFAULT
    private val cache = HashMap<String, Map<String, String>>()
    fun info() = LANGS.firstOrNull { it.tag == cur } ?: LANGS[0]
    fun rtl() = info().rtl
    fun t(k: String): String = table(cur)[k] ?: table(DEFAULT)[k] ?: k
    private fun table(tag: String): Map<String, String> = cache.getOrPut(tag) {
        when (tag) {
            "id" -> id()
            "es" -> es()
            "fr" -> fr()
            "de" -> de()
            "pt-BR" -> pt()
            "ru" -> ru()
            "ar" -> ar()
            "hi" -> hi()
            "zh-CN" -> zh()
            "ja" -> ja()
            "ko" -> ko()
            "tr" -> tr()
            else -> en()
        }
    }

    private fun en() = mapOf(
        "subtitle" to "Top 3 moves, right on the board",
        "prep" to "Setup",
        "perm_btn" to "Allow display over other apps",
        "perm_on" to "Overlay permission enabled",
        "perm_off" to "Overlay permission not enabled",
        "board_on" to "Board marked",
        "board_off" to "Mark the board (floating icon menu, Board button)",
        "learn_on" to "Pieces learned",
        "learn_off" to "Learn the pieces (floating icon menu, Learn button)",
        "prep_note" to "Steps 2 and 3 are done from the floating icon menu once the overlay is running.",
        "launch" to "Launch",
        "open_tutorial" to "Open tutorial",
        "whats_new" to "What’s new",
        "side_title" to "You play as",
        "side_note" to "Guessed automatically from the pieces. If arrows are often reversed, pick White or Black yourself.",
        "auto" to "Auto", "white" to "White", "black" to "Black",
        "preview" to "Arrow preview",
        "preview_note" to "Tap the board to replay. The number at the arrow tip = win chance.",
        "colors" to "Arrow colors",
        "c1" to "1. Best move", "c2" to "2. Alternative 1", "c3" to "3. Alternative 2",
        "settings" to "Settings",
        "s_count" to "Number of arrows", "s_width" to "Arrow thickness", "s_think" to "Engine thinking time", "sec" to "sec",
        "think_note" to "The longer it thinks, the more accurate the suggestions.",
        "autoplay" to "Auto Play mode (arrows appear right away)",
        "autoplay_note" to "When on, Play mode turns on by itself when the overlay starts and after Learn finishes.",
        "faq_title" to "If something goes wrong",
        "q1" to "Arrows reversed or wrong", "a1" to "Pick your side manually in the “You play as” card, then try again.",
        "q2" to "Learn failed", "a2" to "The first Learn must be done from the starting position (no moves yet): open a new game or an analysis board. After that, Learn can be pressed mid-game to recalibrate.",
        "q3" to "Arrow points to an impossible move", "a3" to "Usually a piece you are touching or lifting (semi-transparent) was misread. Readings are now matched with the previous position automatically. If it still happens, press Learn once (mid-game is fine).",
        "q4" to "Odd board reading message", "a4" to "The overlay retries up to 3 times by itself. If it persists, check the board box with the Board button, or choose the promotion piece first.",
        "q5" to "Error when promoting a pawn", "a5" to "Choose the promotion piece until the menu disappears, then press Suggest.",
        "q6" to "Opponent moved but it is still waiting", "a6" to "Wait about 1 second, or press Suggest once.",
        "q7" to "Board not found or slightly off", "a7" to "In the menu press Board, drag the lines until they fit, then Save.",
        "faq_note" to "Once the overlay is running only a round floating icon shows. Tap it to open the menu, drag to move it. The question mark icon in the menu shows quick instructions.",
        "toast_perm" to "Allow the overlay permission first",
        "toast_open" to "Overlay active. Opening chess app…",
        "toast_noapp" to "Overlay active, but no chess app was found. Open it yourself.",
        "wn_sub" to "Here is what was added and fixed in the latest version.",
        "wn_ok" to "Got it",
        "tut_skip" to "Skip", "tut_back" to "Back", "tut_next" to "Next", "tut_done" to "Done",
        "tt0" to "Welcome", "tb0" to "Chess Helper reads the chess board on your screen and draws the best-move arrows on top of it. This tutorial takes 1 minute.",
        "tt1" to "1. Allow overlay", "tb1" to "Tap “Allow display over other apps” and enable Chess Helper. This lets arrows appear over your chess app.",
        "tt2" to "2. Launch", "tb2" to "Tap Launch, then allow screen recording. The app only reads the board and saves no video. A floating round icon appears and your chess app (Chess.com, Lichess, etc.) opens automatically.",
        "tt3" to "3. Open the starting position", "tb3" to "In your chess app, open a new game or an analysis board with no moves yet. For accurate learning the board must still be in the starting position.",
        "tt4" to "4. Mark the board", "tb4" to "Tap the floating icon, press Board, then Auto find. Check that the grid lines fit the board (you can drag them), then Save.",
        "tt5" to "5. Learn the pieces", "tb5" to "Still at the starting position, tap Learn. Once is enough as long as your chess app’s piece theme does not change. It is saved.",
        "tt6" to "6. Start playing", "tb6" to "After learning, Play mode turns on by itself: arrows appear on your turn, like hints on Chess.com. Arrow 1 = best move, number = win chance. Want manual? Turn off Play mode and press Suggest.",
        "tt7" to "Tips", "tb7" to "Arrows reversed? Pick White/Black manually. Promoting a pawn? Choose the piece first, then press Suggest. Confused? The question mark icon in the floating menu shows quick instructions.",
        "lang_title" to "Language", "lang_note" to "Choose the app language.", "lang_close" to "Close",
        "instant" to "Instant", "sec_layout" to "Menu and icon", "menu_size" to "Menu size", "menu_opacity" to "Menu opacity", "icon_size" to "Floating icon size", "sz_s" to "Small", "sz_m" to "Medium", "sz_l" to "Large",
        "crash_copy" to "Copy error", "crash_clear" to "Clear and open app"
    )

    private fun id() = mapOf(
        "subtitle" to "Tiga langkah terbaik, langsung di papan",
        "prep" to "Persiapan",
        "perm_btn" to "Izinkan tampil di atas aplikasi",
        "perm_on" to "Izin overlay aktif",
        "perm_off" to "Izin overlay belum aktif",
        "board_on" to "Papan sudah ditandai",
        "board_off" to "Tandai papan (menu ikon, tombol Papan)",
        "learn_on" to "Bidak sudah dipelajari",
        "learn_off" to "Pelajari bidak (menu ikon, tombol Belajar)",
        "prep_note" to "Langkah 2 dan 3 dilakukan dari menu ikon melayang setelah overlay jalan.",
        "launch" to "Luncurkan",
        "open_tutorial" to "Buka tutorial",
        "whats_new" to "Apa yang baru",
        "side_title" to "Kamu main sebagai",
        "side_note" to "Otomatis menebak dari susunan bidak. Kalau panah sering terbalik, pilih Putih atau Hitam sendiri.",
        "auto" to "Otomatis", "white" to "Putih", "black" to "Hitam",
        "preview" to "Pratinjau panah",
        "preview_note" to "Ketuk papan untuk memutar ulang. Angka di ujung panah = peluang menang.",
        "colors" to "Warna panah",
        "c1" to "1. Langkah terbaik", "c2" to "2. Alternatif 1", "c3" to "3. Alternatif 2",
        "settings" to "Pengaturan",
        "s_count" to "Jumlah panah", "s_width" to "Ketebalan panah", "s_think" to "Waktu mikir engine", "sec" to "detik",
        "think_note" to "Makin lama waktu mikir, makin akurat sarannya.",
        "autoplay" to "Mode Main otomatis (panah langsung muncul)",
        "autoplay_note" to "Kalau aktif, Mode Main menyala sendiri saat overlay mulai dan setelah Belajar selesai.",
        "faq_title" to "Kalau ada masalah",
        "q1" to "Panah terbalik atau ngawur", "a1" to "Pilih sisi manual di kartu “Kamu main sebagai”, lalu coba lagi.",
        "q2" to "Belajar gagal", "a2" to "Belajar pertama kali harus di posisi awal (belum ada langkah): buka game baru atau papan analisis. Setelah pernah belajar, Belajar bisa ditekan di tengah game untuk kalibrasi ulang.",
        "q3" to "Panah menunjuk langkah mustahil", "a3" to "Biasanya karena bidak yang sedang kamu sentuh atau angkat (transparan) salah terbaca. Sekarang bacaan dicocokkan otomatis dengan posisi sebelumnya. Kalau masih terjadi, tekan Belajar sekali (boleh di tengah game).",
        "q4" to "Pesan bacaan papan janggal", "a4" to "Overlay mengulang baca sampai 3 kali sendiri. Kalau tetap muncul, cek kotak papan lewat tombol Papan, atau pilih dulu bidak promosinya.",
        "q5" to "Saat promosi pion error", "a5" to "Pilih dulu bidak promosinya sampai menu hilang, baru tekan Saran.",
        "q6" to "Lawan sudah jalan tapi masih menunggu", "a6" to "Tunggu sekitar 1 detik, atau tekan Saran sekali.",
        "q7" to "Papan tidak ketemu atau kurang pas", "a7" to "Di menu, tekan Papan lalu geser garisnya sampai pas, lalu Simpan.",
        "faq_note" to "Setelah overlay jalan hanya ikon bulat melayang yang tampil. Ketuk untuk buka menu, geser untuk memindahkan. Ikon tanda tanya di menu menampilkan cara pakai singkat.",
        "toast_perm" to "Izinkan overlay dulu",
        "toast_open" to "Overlay aktif. Membuka aplikasi catur…",
        "toast_noapp" to "Overlay aktif, tapi aplikasi catur tidak ditemukan. Buka sendiri aplikasinya.",
        "wn_sub" to "Ini yang ditambahkan dan diperbaiki di versi terbaru.",
        "wn_ok" to "Mengerti",
        "tut_skip" to "Lewati", "tut_back" to "Kembali", "tut_next" to "Lanjut", "tut_done" to "Selesai",
        "tt0" to "Selamat datang", "tb0" to "Chess Helper membaca papan catur di layarmu, lalu menggambar panah langkah terbaik di atasnya. Tutorial ini cuma 1 menit.",
        "tt1" to "1. Izinkan overlay", "tb1" to "Tekan “Izinkan tampil di atas aplikasi” lalu aktifkan Chess Helper. Ini supaya panah bisa muncul di atas aplikasi caturmu.",
        "tt2" to "2. Luncurkan", "tb2" to "Tekan Luncurkan, lalu izinkan rekam layar. Aplikasi hanya membaca papan, tidak menyimpan video. Setelah itu ikon bulat melayang muncul dan aplikasi caturmu (Chess.com, Lichess, dll) langsung dibuka otomatis.",
        "tt3" to "3. Buka posisi awal", "tb3" to "Buka aplikasi caturmu: game baru atau papan analisis yang belum ada langkahnya. Supaya belajar bidak akurat, papan harus masih posisi awal.",
        "tt4" to "4. Tandai papan", "tb4" to "Ketuk ikon melayang, tekan Papan, lalu Cari otomatis. Cek garis kotaknya pas dengan papan (bisa digeser), lalu Simpan.",
        "tt5" to "5. Belajar bidak", "tb5" to "Masih di posisi awal, ketuk Belajar. Cukup sekali selama tema bidak aplikasi caturmu tidak berubah. Hasilnya tersimpan.",
        "tt6" to "6. Mulai main", "tb6" to "Setelah belajar, Mode Main menyala sendiri: panah langsung muncul di giliranmu, seperti petunjuk di Chess.com. Panah 1 = langkah terbaik, angka = peluang menang. Mau manual? Matikan Mode Main lalu tekan Saran.",
        "tt7" to "Tips", "tb7" to "Panah terbalik? Pilih sisi Putih/Hitam manual. Lagi promosi pion? Pilih bidaknya dulu baru tekan Saran. Bingung? Ikon tanda tanya di menu melayang menampilkan cara pakai singkat.",
        "lang_title" to "Bahasa", "lang_note" to "Pilih bahasa aplikasi.", "lang_close" to "Tutup",
        "instant" to "Instan", "sec_layout" to "Menu dan ikon", "menu_size" to "Ukuran menu", "menu_opacity" to "Opasitas menu", "icon_size" to "Ukuran ikon melayang", "sz_s" to "Kecil", "sz_m" to "Sedang", "sz_l" to "Besar",
        "crash_copy" to "Salin error", "crash_clear" to "Hapus dan buka app"
    )

    private fun es() = mapOf(
        "subtitle" to "Las 3 mejores jugadas, directo en el tablero",
        "prep" to "Preparación",
        "perm_btn" to "Permitir mostrar sobre otras apps",
        "perm_on" to "Permiso de superposición activo",
        "perm_off" to "Permiso de superposición inactivo",
        "board_on" to "Tablero marcado",
        "board_off" to "Marca el tablero (menú del icono flotante, botón Tablero)",
        "learn_on" to "Piezas aprendidas",
        "learn_off" to "Aprende las piezas (menú del icono flotante, botón Aprender)",
        "prep_note" to "Los pasos 2 y 3 se hacen desde el menú del icono flotante cuando la superposición esté activa.",
        "launch" to "Iniciar",
        "open_tutorial" to "Abrir tutorial",
        "whats_new" to "Novedades",
        "side_title" to "Juegas con",
        "side_note" to "Se detecta automáticamente por las piezas. Si las flechas salen al revés, elige Blancas o Negras.",
        "auto" to "Auto", "white" to "Blancas", "black" to "Negras",
        "preview" to "Vista previa de flechas",
        "preview_note" to "Toca el tablero para repetir. El número en la punta = probabilidad de ganar.",
        "colors" to "Colores de las flechas",
        "c1" to "1. Mejor jugada", "c2" to "2. Alternativa 1", "c3" to "3. Alternativa 2",
        "settings" to "Ajustes",
        "s_count" to "Número de flechas", "s_width" to "Grosor de la flecha", "s_think" to "Tiempo de análisis del motor", "sec" to "s",
        "think_note" to "Cuanto más piensa, más precisas son las sugerencias.",
        "autoplay" to "Modo Jugar automático (las flechas aparecen solas)",
        "autoplay_note" to "Si está activo, el modo Jugar se enciende solo al iniciar la superposición y tras Aprender.",
        "faq_title" to "Si algo falla",
        "q1" to "Flechas al revés o erróneas", "a1" to "Elige tu bando manualmente en la tarjeta “Juegas con” e inténtalo de nuevo.",
        "q2" to "Falló Aprender", "a2" to "El primer Aprender debe hacerse en la posición inicial (sin jugadas): abre una partida nueva o un tablero de análisis. Después puedes pulsar Aprender a mitad de partida para recalibrar.",
        "q3" to "La flecha señala una jugada imposible", "a3" to "Suele ser una pieza que estás tocando o levantando (semitransparente) mal leída. Pulsa Aprender una vez (también vale a mitad de partida).",
        "q4" to "Mensaje raro de lectura del tablero", "a4" to "La superposición reintenta hasta 3 veces. Si persiste, revisa el recuadro con el botón Tablero o elige primero la pieza de promoción.",
        "q5" to "Error al coronar un peón", "a5" to "Elige la pieza de promoción hasta que el menú desaparezca y luego pulsa Sugerir.",
        "q6" to "El rival jugó pero sigue esperando", "a6" to "Espera aproximadamente 1 segundo o pulsa Sugerir una vez.",
        "q7" to "No se encuentra el tablero o no encaja", "a7" to "En el menú pulsa Tablero, arrastra las líneas hasta que encajen y guarda.",
        "faq_note" to "Con la superposición activa solo se ve un icono redondo flotante. Tócalo para abrir el menú y arrástralo para moverlo. El icono de interrogación muestra instrucciones rápidas.",
        "toast_perm" to "Primero permite la superposición",
        "toast_open" to "Superposición activa. Abriendo la app de ajedrez…",
        "toast_noapp" to "Superposición activa, pero no se encontró una app de ajedrez. Ábrela tú.",
        "wn_sub" to "Esto es lo que se añadió y corrigió en la última versión.",
        "wn_ok" to "Entendido",
        "tut_skip" to "Omitir", "tut_back" to "Atrás", "tut_next" to "Siguiente", "tut_done" to "Listo",
        "tt0" to "Bienvenido", "tb0" to "Chess Helper lee el tablero de tu pantalla y dibuja encima las flechas de las mejores jugadas. Este tutorial dura 1 minuto.",
        "tt1" to "1. Permite la superposición", "tb1" to "Pulsa “Permitir mostrar sobre otras apps” y activa Chess Helper para que las flechas aparezcan sobre tu app de ajedrez.",
        "tt2" to "2. Iniciar", "tb2" to "Pulsa Iniciar y permite la grabación de pantalla. La app solo lee el tablero, no guarda vídeo. Aparece un icono redondo flotante y tu app de ajedrez (Chess.com, Lichess, etc.) se abre sola.",
        "tt3" to "3. Abre la posición inicial", "tb3" to "En tu app de ajedrez abre una partida nueva o un tablero de análisis sin jugadas. Para aprender bien, el tablero debe estar en la posición inicial.",
        "tt4" to "4. Marca el tablero", "tb4" to "Toca el icono flotante, pulsa Tablero y luego Buscar automáticamente. Comprueba que las líneas encajen (puedes arrastrarlas) y guarda.",
        "tt5" to "5. Aprende las piezas", "tb5" to "Aún en la posición inicial, pulsa Aprender. Basta una vez mientras el tema de piezas no cambie. Se guarda.",
        "tt6" to "6. Empieza a jugar", "tb6" to "Tras aprender, el modo Jugar se activa solo: las flechas aparecen en tu turno. Flecha 1 = mejor jugada, número = probabilidad de ganar. ¿Prefieres manual? Desactiva el modo Jugar y pulsa Sugerir.",
        "tt7" to "Consejos", "tb7" to "¿Flechas al revés? Elige Blancas/Negras. ¿Coronando un peón? Elige la pieza y luego pulsa Sugerir. ¿Dudas? El icono de interrogación del menú flotante muestra instrucciones rápidas.",
        "lang_title" to "Idioma", "lang_note" to "Elige el idioma de la app.", "lang_close" to "Cerrar",
        "instant" to "Instantáneo", "sec_layout" to "Menú e icono", "menu_size" to "Tamaño del menú", "menu_opacity" to "Opacidad del menú", "icon_size" to "Tamaño del icono flotante", "sz_s" to "Pequeño", "sz_m" to "Mediano", "sz_l" to "Grande",
        "crash_copy" to "Copiar error", "crash_clear" to "Borrar y abrir la app"
    )

    private fun fr() = mapOf(
        "subtitle" to "Les 3 meilleurs coups, directement sur l’échiquier",
        "prep" to "Préparation",
        "perm_btn" to "Autoriser l’affichage par-dessus les autres applis",
        "perm_on" to "Autorisation de superposition activée",
        "perm_off" to "Autorisation de superposition désactivée",
        "board_on" to "Échiquier repéré",
        "board_off" to "Repérer l’échiquier (menu de l’icône flottante, bouton Plateau)",
        "learn_on" to "Pièces apprises",
        "learn_off" to "Apprendre les pièces (menu de l’icône flottante, bouton Apprendre)",
        "prep_note" to "Les étapes 2 et 3 se font depuis le menu de l’icône flottante une fois la superposition lancée.",
        "launch" to "Lancer",
        "open_tutorial" to "Ouvrir le tutoriel",
        "whats_new" to "Nouveautés",
        "side_title" to "Vous jouez les",
        "side_note" to "Deviné automatiquement d’après les pièces. Si les flèches sont souvent inversées, choisissez Blancs ou Noirs.",
        "auto" to "Auto", "white" to "Blancs", "black" to "Noirs",
        "preview" to "Aperçu des flèches",
        "preview_note" to "Touchez l’échiquier pour rejouer. Le nombre au bout de la flèche = chances de gagner.",
        "colors" to "Couleurs des flèches",
        "c1" to "1. Meilleur coup", "c2" to "2. Alternative 1", "c3" to "3. Alternative 2",
        "settings" to "Réglages",
        "s_count" to "Nombre de flèches", "s_width" to "Épaisseur des flèches", "s_think" to "Temps de réflexion du moteur", "sec" to "s",
        "think_note" to "Plus il réfléchit, plus les suggestions sont précises.",
        "autoplay" to "Mode Jeu automatique (flèches immédiates)",
        "autoplay_note" to "Si activé, le mode Jeu s’allume tout seul au lancement et après l’apprentissage.",
        "faq_title" to "En cas de problème",
        "q1" to "Flèches inversées ou fausses", "a1" to "Choisissez votre camp à la main dans la carte « Vous jouez les », puis réessayez.",
        "q2" to "L’apprentissage a échoué", "a2" to "Le premier apprentissage doit se faire depuis la position initiale (aucun coup) : ouvrez une nouvelle partie ou un plateau d’analyse. Ensuite, Apprendre peut être utilisé en cours de partie.",
        "q3" to "La flèche indique un coup impossible", "a3" to "Souvent une pièce que vous touchez ou soulevez (semi-transparente) est mal lue. Appuyez une fois sur Apprendre (même en cours de partie).",
        "q4" to "Message de lecture bizarre", "a4" to "La superposition réessaie jusqu’à 3 fois. Sinon, vérifiez le cadre avec le bouton Plateau ou choisissez d’abord la pièce de promotion.",
        "q5" to "Erreur à la promotion d’un pion", "a5" to "Choisissez la pièce jusqu’à ce que le menu disparaisse, puis appuyez sur Suggérer.",
        "q6" to "L’adversaire a joué mais ça attend encore", "a6" to "Attendez environ 1 seconde ou appuyez une fois sur Suggérer.",
        "q7" to "Échiquier introuvable ou mal ajusté", "a7" to "Dans le menu, appuyez sur Plateau, faites glisser les lignes jusqu’à l’ajustement, puis Enregistrer.",
        "faq_note" to "Une fois la superposition lancée, seule une icône ronde flottante s’affiche. Touchez-la pour ouvrir le menu, faites-la glisser pour la déplacer. L’icône point d’interrogation donne un mode d’emploi rapide.",
        "toast_perm" to "Autorisez d’abord la superposition",
        "toast_open" to "Superposition active. Ouverture de l’appli d’échecs…",
        "toast_noapp" to "Superposition active, mais aucune appli d’échecs trouvée. Ouvrez-la vous-même.",
        "wn_sub" to "Voici ce qui a été ajouté et corrigé dans la dernière version.",
        "wn_ok" to "Compris",
        "tut_skip" to "Passer", "tut_back" to "Retour", "tut_next" to "Suivant", "tut_done" to "Terminé",
        "tt0" to "Bienvenue", "tb0" to "Chess Helper lit l’échiquier à l’écran et dessine par-dessus les flèches des meilleurs coups. Ce tutoriel dure 1 minute.",
        "tt1" to "1. Autoriser la superposition", "tb1" to "Touchez « Autoriser l’affichage par-dessus les autres applis » et activez Chess Helper pour que les flèches apparaissent sur votre appli d’échecs.",
        "tt2" to "2. Lancer", "tb2" to "Touchez Lancer puis autorisez l’enregistrement d’écran. L’appli lit seulement l’échiquier, sans enregistrer de vidéo. Une icône ronde flottante apparaît et votre appli d’échecs (Chess.com, Lichess, etc.) s’ouvre automatiquement.",
        "tt3" to "3. Ouvrir la position initiale", "tb3" to "Dans votre appli d’échecs, ouvrez une nouvelle partie ou un plateau d’analyse sans coup. Pour un apprentissage précis, l’échiquier doit être en position initiale.",
        "tt4" to "4. Repérer l’échiquier", "tb4" to "Touchez l’icône flottante, Plateau, puis Recherche auto. Vérifiez que la grille correspond (vous pouvez la déplacer), puis Enregistrer.",
        "tt5" to "5. Apprendre les pièces", "tb5" to "Toujours en position initiale, touchez Apprendre. Une seule fois suffit tant que le thème des pièces ne change pas. C’est enregistré.",
        "tt6" to "6. Jouer", "tb6" to "Après l’apprentissage, le mode Jeu s’active seul : les flèches apparaissent à votre tour. Flèche 1 = meilleur coup, nombre = chances de gagner. En manuel ? Désactivez le mode Jeu et appuyez sur Suggérer.",
        "tt7" to "Astuces", "tb7" to "Flèches inversées ? Choisissez Blancs/Noirs. Promotion d’un pion ? Choisissez la pièce puis appuyez sur Suggérer. Un doute ? L’icône point d’interrogation du menu flottant donne un mode d’emploi rapide.",
        "lang_title" to "Langue", "lang_note" to "Choisissez la langue de l’appli.", "lang_close" to "Fermer",
        "instant" to "Instantané", "sec_layout" to "Menu et icône", "menu_size" to "Taille du menu", "menu_opacity" to "Opacité du menu", "icon_size" to "Taille de l’icône flottante", "sz_s" to "Petit", "sz_m" to "Moyen", "sz_l" to "Grand",
        "crash_copy" to "Copier l’erreur", "crash_clear" to "Effacer et ouvrir l’appli"
    )

    private fun de() = mapOf(
        "subtitle" to "Die 3 besten Züge, direkt auf dem Brett",
        "prep" to "Einrichtung",
        "perm_btn" to "Anzeige über anderen Apps erlauben",
        "perm_on" to "Overlay-Berechtigung aktiv",
        "perm_off" to "Overlay-Berechtigung nicht aktiv",
        "board_on" to "Brett markiert",
        "board_off" to "Brett markieren (Menü des schwebenden Symbols, Taste Brett)",
        "learn_on" to "Figuren gelernt",
        "learn_off" to "Figuren lernen (Menü des schwebenden Symbols, Taste Lernen)",
        "prep_note" to "Schritt 2 und 3 erledigst du im Menü des schwebenden Symbols, sobald das Overlay läuft.",
        "launch" to "Starten",
        "open_tutorial" to "Tutorial öffnen",
        "whats_new" to "Neuigkeiten",
        "side_title" to "Du spielst",
        "side_note" to "Wird automatisch anhand der Figuren erkannt. Sind die Pfeile oft vertauscht, wähle Weiß oder Schwarz selbst.",
        "auto" to "Auto", "white" to "Weiß", "black" to "Schwarz",
        "preview" to "Pfeilvorschau",
        "preview_note" to "Tippe auf das Brett zum Wiederholen. Die Zahl an der Pfeilspitze = Gewinnchance.",
        "colors" to "Pfeilfarben",
        "c1" to "1. Bester Zug", "c2" to "2. Alternative 1", "c3" to "3. Alternative 2",
        "settings" to "Einstellungen",
        "s_count" to "Anzahl der Pfeile", "s_width" to "Pfeildicke", "s_think" to "Bedenkzeit der Engine", "sec" to "Sek.",
        "think_note" to "Je länger sie nachdenkt, desto genauer sind die Vorschläge.",
        "autoplay" to "Auto-Spielmodus (Pfeile erscheinen sofort)",
        "autoplay_note" to "Wenn aktiv, schaltet sich der Spielmodus beim Start des Overlays und nach dem Lernen selbst ein.",
        "faq_title" to "Wenn etwas nicht klappt",
        "q1" to "Pfeile vertauscht oder falsch", "a1" to "Wähle deine Seite manuell in der Karte „Du spielst“ und versuche es erneut.",
        "q2" to "Lernen fehlgeschlagen", "a2" to "Das erste Lernen muss in der Grundstellung erfolgen (noch kein Zug): öffne ein neues Spiel oder ein Analysebrett. Danach kann Lernen auch mitten im Spiel zur Neukalibrierung gedrückt werden.",
        "q3" to "Pfeil zeigt einen unmöglichen Zug", "a3" to "Meist wurde eine Figur, die du berührst oder anhebst (halbtransparent), falsch gelesen. Drücke einmal Lernen (auch mitten im Spiel möglich).",
        "q4" to "Seltsame Meldung zur Brettlesung", "a4" to "Das Overlay versucht es bis zu 3 Mal selbst. Bleibt es, prüfe den Brettrahmen mit der Taste Brett oder wähle zuerst die Umwandlungsfigur.",
        "q5" to "Fehler bei der Bauernumwandlung", "a5" to "Wähle die Figur, bis das Menü verschwindet, und drücke dann Vorschlag.",
        "q6" to "Gegner hat gezogen, aber es wartet noch", "a6" to "Warte etwa 1 Sekunde oder drücke einmal Vorschlag.",
        "q7" to "Brett nicht gefunden oder ungenau", "a7" to "Drücke im Menü Brett, ziehe die Linien passend und speichere.",
        "faq_note" to "Sobald das Overlay läuft, ist nur ein rundes schwebendes Symbol sichtbar. Tippen öffnet das Menü, Ziehen verschiebt es. Das Fragezeichen im Menü zeigt eine Kurzanleitung.",
        "toast_perm" to "Erlaube zuerst das Overlay",
        "toast_open" to "Overlay aktiv. Schach-App wird geöffnet…",
        "toast_noapp" to "Overlay aktiv, aber keine Schach-App gefunden. Öffne sie selbst.",
        "wn_sub" to "Das wurde in der neuesten Version hinzugefügt und behoben.",
        "wn_ok" to "Verstanden",
        "tut_skip" to "Überspringen", "tut_back" to "Zurück", "tut_next" to "Weiter", "tut_done" to "Fertig",
        "tt0" to "Willkommen", "tb0" to "Chess Helper liest das Schachbrett auf deinem Bildschirm und zeichnet die Pfeile der besten Züge darüber. Dieses Tutorial dauert 1 Minute.",
        "tt1" to "1. Overlay erlauben", "tb1" to "Tippe auf „Anzeige über anderen Apps erlauben“ und aktiviere Chess Helper, damit Pfeile über deiner Schach-App erscheinen.",
        "tt2" to "2. Starten", "tb2" to "Tippe auf Starten und erlaube die Bildschirmaufnahme. Die App liest nur das Brett und speichert kein Video. Ein rundes schwebendes Symbol erscheint und deine Schach-App (Chess.com, Lichess usw.) öffnet sich automatisch.",
        "tt3" to "3. Grundstellung öffnen", "tb3" to "Öffne in deiner Schach-App ein neues Spiel oder ein Analysebrett ohne Züge. Für genaues Lernen muss das Brett noch in der Grundstellung sein.",
        "tt4" to "4. Brett markieren", "tb4" to "Tippe auf das schwebende Symbol, dann Brett und Automatisch suchen. Prüfe, ob das Raster passt (verschiebbar), und speichere.",
        "tt5" to "5. Figuren lernen", "tb5" to "Noch in der Grundstellung tippe auf Lernen. Einmal genügt, solange sich das Figurendesign nicht ändert. Es wird gespeichert.",
        "tt6" to "6. Losspielen", "tb6" to "Nach dem Lernen schaltet sich der Spielmodus selbst ein: Pfeile erscheinen, wenn du dran bist. Pfeil 1 = bester Zug, Zahl = Gewinnchance. Lieber manuell? Spielmodus ausschalten und Vorschlag drücken.",
        "tt7" to "Tipps", "tb7" to "Pfeile vertauscht? Wähle Weiß/Schwarz manuell. Bauernumwandlung? Erst Figur wählen, dann Vorschlag. Unsicher? Das Fragezeichen im schwebenden Menü zeigt eine Kurzanleitung.",
        "lang_title" to "Sprache", "lang_note" to "App-Sprache wählen.", "lang_close" to "Schließen",
        "instant" to "Sofort", "sec_layout" to "Menü und Symbol", "menu_size" to "Menügröße", "menu_opacity" to "Menü-Deckkraft", "icon_size" to "Größe des schwebenden Symbols", "sz_s" to "Klein", "sz_m" to "Mittel", "sz_l" to "Groß",
        "crash_copy" to "Fehler kopieren", "crash_clear" to "Löschen und App öffnen"
    )

    private fun pt() = mapOf(
        "subtitle" to "Os 3 melhores lances, direto no tabuleiro",
        "prep" to "Preparação",
        "perm_btn" to "Permitir exibir sobre outros apps",
        "perm_on" to "Permissão de sobreposição ativa",
        "perm_off" to "Permissão de sobreposição inativa",
        "board_on" to "Tabuleiro marcado",
        "board_off" to "Marcar o tabuleiro (menu do ícone flutuante, botão Tabuleiro)",
        "learn_on" to "Peças aprendidas",
        "learn_off" to "Aprender as peças (menu do ícone flutuante, botão Aprender)",
        "prep_note" to "Os passos 2 e 3 são feitos no menu do ícone flutuante depois que a sobreposição estiver rodando.",
        "launch" to "Iniciar",
        "open_tutorial" to "Abrir tutorial",
        "whats_new" to "Novidades",
        "side_title" to "Você joga de",
        "side_note" to "Detectado automaticamente pelas peças. Se as setas ficarem invertidas, escolha Brancas ou Pretas.",
        "auto" to "Auto", "white" to "Brancas", "black" to "Pretas",
        "preview" to "Prévia das setas",
        "preview_note" to "Toque no tabuleiro para repetir. O número na ponta da seta = chance de vitória.",
        "colors" to "Cores das setas",
        "c1" to "1. Melhor lance", "c2" to "2. Alternativa 1", "c3" to "3. Alternativa 2",
        "settings" to "Configurações",
        "s_count" to "Número de setas", "s_width" to "Espessura da seta", "s_think" to "Tempo de análise do motor", "sec" to "s",
        "think_note" to "Quanto mais ele pensa, mais precisas são as sugestões.",
        "autoplay" to "Modo Jogar automático (setas aparecem na hora)",
        "autoplay_note" to "Se ativo, o modo Jogar liga sozinho ao iniciar a sobreposição e depois de Aprender.",
        "faq_title" to "Se algo der errado",
        "q1" to "Setas invertidas ou erradas", "a1" to "Escolha seu lado manualmente no cartão “Você joga de” e tente de novo.",
        "q2" to "Aprender falhou", "a2" to "O primeiro Aprender deve ser feito na posição inicial (sem lances): abra uma partida nova ou um tabuleiro de análise. Depois, Aprender pode ser usado no meio da partida.",
        "q3" to "Seta aponta para um lance impossível", "a3" to "Geralmente uma peça que você está tocando ou levantando (semitransparente) foi lida errado. Toque em Aprender uma vez (pode ser no meio da partida).",
        "q4" to "Mensagem estranha de leitura do tabuleiro", "a4" to "A sobreposição tenta até 3 vezes sozinha. Se persistir, confira a caixa com o botão Tabuleiro ou escolha antes a peça de promoção.",
        "q5" to "Erro ao promover um peão", "a5" to "Escolha a peça até o menu sumir e então toque em Sugerir.",
        "q6" to "O adversário jogou mas ainda espera", "a6" to "Espere cerca de 1 segundo ou toque em Sugerir uma vez.",
        "q7" to "Tabuleiro não encontrado ou desalinhado", "a7" to "No menu, toque em Tabuleiro, arraste as linhas até alinhar e salve.",
        "faq_note" to "Com a sobreposição ativa só aparece um ícone redondo flutuante. Toque para abrir o menu e arraste para mover. O ícone de interrogação mostra instruções rápidas.",
        "toast_perm" to "Permita a sobreposição primeiro",
        "toast_open" to "Sobreposição ativa. Abrindo o app de xadrez…",
        "toast_noapp" to "Sobreposição ativa, mas nenhum app de xadrez foi encontrado. Abra você mesmo.",
        "wn_sub" to "Veja o que foi adicionado e corrigido na versão mais recente.",
        "wn_ok" to "Entendi",
        "tut_skip" to "Pular", "tut_back" to "Voltar", "tut_next" to "Avançar", "tut_done" to "Concluir",
        "tt0" to "Bem-vindo", "tb0" to "O Chess Helper lê o tabuleiro na sua tela e desenha por cima as setas dos melhores lances. Este tutorial leva 1 minuto.",
        "tt1" to "1. Permitir sobreposição", "tb1" to "Toque em “Permitir exibir sobre outros apps” e ative o Chess Helper para as setas aparecerem sobre seu app de xadrez.",
        "tt2" to "2. Iniciar", "tb2" to "Toque em Iniciar e permita a gravação de tela. O app só lê o tabuleiro e não salva vídeo. Um ícone redondo flutuante aparece e seu app de xadrez (Chess.com, Lichess etc.) abre sozinho.",
        "tt3" to "3. Abra a posição inicial", "tb3" to "No app de xadrez, abra uma partida nova ou tabuleiro de análise sem lances. Para aprender com precisão, o tabuleiro deve estar na posição inicial.",
        "tt4" to "4. Marque o tabuleiro", "tb4" to "Toque no ícone flutuante, em Tabuleiro e depois em Buscar automático. Confira se a grade encaixa (dá para arrastar) e salve.",
        "tt5" to "5. Aprenda as peças", "tb5" to "Ainda na posição inicial, toque em Aprender. Uma vez basta enquanto o tema das peças não mudar. Fica salvo.",
        "tt6" to "6. Comece a jogar", "tb6" to "Depois de aprender, o modo Jogar liga sozinho: as setas aparecem na sua vez. Seta 1 = melhor lance, número = chance de vitória. Prefere manual? Desligue o modo Jogar e toque em Sugerir.",
        "tt7" to "Dicas", "tb7" to "Setas invertidas? Escolha Brancas/Pretas. Promovendo um peão? Escolha a peça e depois toque em Sugerir. Em dúvida? O ícone de interrogação do menu flutuante mostra instruções rápidas.",
        "lang_title" to "Idioma", "lang_note" to "Escolha o idioma do app.", "lang_close" to "Fechar",
        "instant" to "Instantâneo", "sec_layout" to "Menu e ícone", "menu_size" to "Tamanho do menu", "menu_opacity" to "Opacidade do menu", "icon_size" to "Tamanho do ícone flutuante", "sz_s" to "Pequeno", "sz_m" to "Médio", "sz_l" to "Grande",
        "crash_copy" to "Copiar erro", "crash_clear" to "Limpar e abrir o app"
    )

    private fun ru() = mapOf(
        "subtitle" to "3 лучших хода прямо на доске",
        "prep" to "Подготовка",
        "perm_btn" to "Разрешить показ поверх других приложений",
        "perm_on" to "Разрешение на наложение включено",
        "perm_off" to "Разрешение на наложение не включено",
        "board_on" to "Доска отмечена",
        "board_off" to "Отметьте доску (меню плавающего значка, кнопка «Доска»)",
        "learn_on" to "Фигуры изучены",
        "learn_off" to "Изучите фигуры (меню плавающего значка, кнопка «Учить»)",
        "prep_note" to "Шаги 2 и 3 выполняются из меню плавающего значка после запуска наложения.",
        "launch" to "Запустить",
        "open_tutorial" to "Открыть обучение",
        "whats_new" to "Что нового",
        "side_title" to "Вы играете за",
        "side_note" to "Определяется автоматически по фигурам. Если стрелки часто перевёрнуты, выберите белых или чёрных вручную.",
        "auto" to "Авто", "white" to "Белые", "black" to "Чёрные",
        "preview" to "Предпросмотр стрелок",
        "preview_note" to "Нажмите на доску, чтобы повторить. Число у конца стрелки = шанс на победу.",
        "colors" to "Цвета стрелок",
        "c1" to "1. Лучший ход", "c2" to "2. Альтернатива 1", "c3" to "3. Альтернатива 2",
        "settings" to "Настройки",
        "s_count" to "Количество стрелок", "s_width" to "Толщина стрелок", "s_think" to "Время раздумья движка", "sec" to "с",
        "think_note" to "Чем дольше движок думает, тем точнее подсказки.",
        "autoplay" to "Автоигра (стрелки появляются сразу)",
        "autoplay_note" to "Если включено, режим игры включается сам при запуске наложения и после обучения.",
        "faq_title" to "Если что-то не так",
        "q1" to "Стрелки перевёрнуты или неверны", "a1" to "Выберите сторону вручную в карточке «Вы играете за» и повторите.",
        "q2" to "Обучение не удалось", "a2" to "Первое обучение нужно проводить в начальной позиции (без ходов): откройте новую партию или доску анализа. Потом «Учить» можно нажимать и посреди партии.",
        "q3" to "Стрелка указывает на невозможный ход", "a3" to "Обычно неверно прочитана фигура, которую вы касаетесь или поднимаете (полупрозрачная). Нажмите «Учить» один раз (можно посреди партии).",
        "q4" to "Странное сообщение о чтении доски", "a4" to "Наложение само повторяет чтение до 3 раз. Если не помогает, проверьте рамку кнопкой «Доска» или сначала выберите фигуру превращения.",
        "q5" to "Ошибка при превращении пешки", "a5" to "Выберите фигуру, пока меню не исчезнет, затем нажмите «Подсказка».",
        "q6" to "Соперник сходил, а приложение ждёт", "a6" to "Подождите около секунды или нажмите «Подсказка» один раз.",
        "q7" to "Доска не найдена или смещена", "a7" to "В меню нажмите «Доска», подвиньте линии по доске и сохраните.",
        "faq_note" to "После запуска наложения виден только круглый плавающий значок. Нажмите, чтобы открыть меню, перетащите, чтобы переместить. Значок вопроса показывает краткую инструкцию.",
        "toast_perm" to "Сначала разрешите наложение",
        "toast_open" to "Наложение активно. Открываю шахматное приложение…",
        "toast_noapp" to "Наложение активно, но шахматное приложение не найдено. Откройте его сами.",
        "wn_sub" to "Что добавлено и исправлено в последней версии.",
        "wn_ok" to "Понятно",
        "tut_skip" to "Пропустить", "tut_back" to "Назад", "tut_next" to "Далее", "tut_done" to "Готово",
        "tt0" to "Добро пожаловать", "tb0" to "Chess Helper считывает шахматную доску на экране и рисует поверх неё стрелки лучших ходов. Обучение займёт 1 минуту.",
        "tt1" to "1. Разрешите наложение", "tb1" to "Нажмите «Разрешить показ поверх других приложений» и включите Chess Helper, чтобы стрелки появлялись над шахматным приложением.",
        "tt2" to "2. Запуск", "tb2" to "Нажмите «Запустить» и разрешите запись экрана. Приложение только читает доску и не сохраняет видео. Появится круглый плавающий значок, а шахматное приложение (Chess.com, Lichess и др.) откроется само.",
        "tt3" to "3. Откройте начальную позицию", "tb3" to "В шахматном приложении откройте новую партию или доску анализа без ходов. Для точного обучения доска должна быть в начальной позиции.",
        "tt4" to "4. Отметьте доску", "tb4" to "Нажмите плавающий значок, «Доска», затем «Автопоиск». Проверьте, что сетка совпадает с доской (её можно двигать), и сохраните.",
        "tt5" to "5. Изучите фигуры", "tb5" to "Всё ещё в начальной позиции нажмите «Учить». Одного раза хватит, пока тема фигур не меняется. Результат сохраняется.",
        "tt6" to "6. Играйте", "tb6" to "После обучения режим игры включается сам: стрелки появляются в ваш ход. Стрелка 1 = лучший ход, число = шанс на победу. Хотите вручную? Выключите режим игры и нажмите «Подсказка».",
        "tt7" to "Советы", "tb7" to "Стрелки перевёрнуты? Выберите белых/чёрных вручную. Превращение пешки? Сначала выберите фигуру, затем «Подсказка». Не разобрались? Значок вопроса в плавающем меню даёт краткую инструкцию.",
        "lang_title" to "Язык", "lang_note" to "Выберите язык приложения.", "lang_close" to "Закрыть",
        "instant" to "Мгновенно", "sec_layout" to "Меню и значок", "menu_size" to "Размер меню", "menu_opacity" to "Непрозрачность меню", "icon_size" to "Размер плавающего значка", "sz_s" to "Малый", "sz_m" to "Средний", "sz_l" to "Большой",
        "crash_copy" to "Скопировать ошибку", "crash_clear" to "Очистить и открыть приложение"
    )

    private fun ar() = mapOf(
        "subtitle" to "أفضل 3 نقلات مباشرة على الرقعة",
        "prep" to "الإعداد",
        "perm_btn" to "السماح بالعرض فوق التطبيقات الأخرى",
        "perm_on" to "إذن العرض فوق التطبيقات مفعّل",
        "perm_off" to "إذن العرض فوق التطبيقات غير مفعّل",
        "board_on" to "تم تحديد الرقعة",
        "board_off" to "حدّد الرقعة (قائمة الأيقونة العائمة، زر الرقعة)",
        "learn_on" to "تم تعلّم القطع",
        "learn_off" to "تعلّم القطع (قائمة الأيقونة العائمة، زر تعلّم)",
        "prep_note" to "الخطوتان 2 و3 تتمّان من قائمة الأيقونة العائمة بعد تشغيل الطبقة.",
        "launch" to "تشغيل",
        "open_tutorial" to "فتح الشرح",
        "whats_new" to "الجديد",
        "side_title" to "أنت تلعب بـ",
        "side_note" to "يُحدَّد تلقائياً من ترتيب القطع. إذا كانت الأسهم معكوسة غالباً، اختر الأبيض أو الأسود بنفسك.",
        "auto" to "تلقائي", "white" to "الأبيض", "black" to "الأسود",
        "preview" to "معاينة الأسهم",
        "preview_note" to "اضغط على الرقعة للإعادة. الرقم عند رأس السهم = فرصة الفوز.",
        "colors" to "ألوان الأسهم",
        "c1" to "1. أفضل نقلة", "c2" to "2. بديل 1", "c3" to "3. بديل 2",
        "settings" to "الإعدادات",
        "s_count" to "عدد الأسهم", "s_width" to "سُمك السهم", "s_think" to "وقت تفكير المحرّك", "sec" to "ث",
        "think_note" to "كلما طال التفكير زادت دقة الاقتراحات.",
        "autoplay" to "وضع اللعب التلقائي (تظهر الأسهم فوراً)",
        "autoplay_note" to "عند التفعيل يعمل وضع اللعب تلقائياً عند بدء الطبقة وبعد انتهاء التعلّم.",
        "faq_title" to "عند حدوث مشكلة",
        "q1" to "الأسهم معكوسة أو خاطئة", "a1" to "اختر جانبك يدوياً من بطاقة «أنت تلعب بـ» ثم أعد المحاولة.",
        "q2" to "فشل التعلّم", "a2" to "يجب إجراء التعلّم الأول من وضع البداية (بدون نقلات): افتح لعبة جديدة أو رقعة تحليل. بعدها يمكن الضغط على تعلّم أثناء اللعب.",
        "q3" to "السهم يشير إلى نقلة مستحيلة", "a3" to "غالباً قُرئت قطعة تلمسها أو ترفعها (شبه شفافة) بشكل خاطئ. اضغط تعلّم مرة واحدة (حتى أثناء اللعب).",
        "q4" to "رسالة غريبة عن قراءة الرقعة", "a4" to "تعيد الطبقة المحاولة حتى 3 مرات تلقائياً. إن استمرت، افحص إطار الرقعة بزر الرقعة أو اختر قطعة الترقية أولاً.",
        "q5" to "خطأ عند ترقية البيدق", "a5" to "اختر قطعة الترقية حتى تختفي القائمة ثم اضغط اقتراح.",
        "q6" to "الخصم لعب لكن ما زال ينتظر", "a6" to "انتظر نحو ثانية أو اضغط اقتراح مرة واحدة.",
        "q7" to "الرقعة غير موجودة أو غير مضبوطة", "a7" to "من القائمة اضغط الرقعة، حرّك الخطوط حتى تنطبق ثم احفظ.",
        "faq_note" to "بعد تشغيل الطبقة تظهر أيقونة دائرية عائمة فقط. اضغط عليها لفتح القائمة واسحبها لتحريكها. أيقونة علامة الاستفهام تعرض تعليمات سريعة.",
        "toast_perm" to "اسمح بإذن العرض فوق التطبيقات أولاً",
        "toast_open" to "الطبقة تعمل. جارٍ فتح تطبيق الشطرنج…",
        "toast_noapp" to "الطبقة تعمل لكن لم يُعثر على تطبيق شطرنج. افتحه بنفسك.",
        "wn_sub" to "هذا ما أُضيف وأُصلح في أحدث إصدار.",
        "wn_ok" to "فهمت",
        "tut_skip" to "تخطّي", "tut_back" to "رجوع", "tut_next" to "التالي", "tut_done" to "تم",
        "tt0" to "مرحباً", "tb0" to "يقرأ Chess Helper رقعة الشطرنج على شاشتك ويرسم فوقها أسهم أفضل النقلات. هذا الشرح يستغرق دقيقة.",
        "tt1" to "1. اسمح بالعرض فوق التطبيقات", "tb1" to "اضغط «السماح بالعرض فوق التطبيقات الأخرى» وفعّل Chess Helper لتظهر الأسهم فوق تطبيق الشطرنج.",
        "tt2" to "2. تشغيل", "tb2" to "اضغط تشغيل ثم اسمح بتسجيل الشاشة. التطبيق يقرأ الرقعة فقط ولا يحفظ أي فيديو. ستظهر أيقونة دائرية عائمة ويُفتح تطبيق الشطرنج (Chess.com وLichess وغيرهما) تلقائياً.",
        "tt3" to "3. افتح وضع البداية", "tb3" to "في تطبيق الشطرنج افتح لعبة جديدة أو رقعة تحليل بدون نقلات. لتعلّم دقيق يجب أن تكون الرقعة في وضع البداية.",
        "tt4" to "4. حدّد الرقعة", "tb4" to "اضغط الأيقونة العائمة ثم الرقعة ثم بحث تلقائي. تأكد أن الخطوط تطابق الرقعة (يمكن سحبها) ثم احفظ.",
        "tt5" to "5. تعلّم القطع", "tb5" to "ما زلت في وضع البداية، اضغط تعلّم. مرة واحدة تكفي ما دام شكل القطع لم يتغير. يتم الحفظ.",
        "tt6" to "6. ابدأ اللعب", "tb6" to "بعد التعلّم يعمل وضع اللعب تلقائياً: تظهر الأسهم في دورك. السهم 1 = أفضل نقلة والرقم = فرصة الفوز. تريد يدوياً؟ أوقف وضع اللعب واضغط اقتراح.",
        "tt7" to "نصائح", "tb7" to "الأسهم معكوسة؟ اختر الأبيض/الأسود يدوياً. ترقية بيدق؟ اختر القطعة ثم اضغط اقتراح. محتار؟ أيقونة علامة الاستفهام في القائمة العائمة تعرض تعليمات سريعة.",
        "lang_title" to "اللغة", "lang_note" to "اختر لغة التطبيق.", "lang_close" to "إغلاق",
        "instant" to "فوري", "sec_layout" to "القائمة والأيقونة", "menu_size" to "حجم القائمة", "menu_opacity" to "عتامة القائمة", "icon_size" to "حجم الأيقونة العائمة", "sz_s" to "صغير", "sz_m" to "متوسط", "sz_l" to "كبير",
        "crash_copy" to "نسخ الخطأ", "crash_clear" to "مسح وفتح التطبيق"
    )

    private fun hi() = mapOf(
        "subtitle" to "सबसे अच्छी 3 चालें, सीधे बोर्ड पर",
        "prep" to "तैयारी",
        "perm_btn" to "अन्य ऐप्स के ऊपर दिखाने की अनुमति दें",
        "perm_on" to "ओवरले अनुमति चालू है",
        "perm_off" to "ओवरले अनुमति चालू नहीं है",
        "board_on" to "बोर्ड चिह्नित हो गया",
        "board_off" to "बोर्ड चिह्नित करें (तैरते आइकन का मेनू, बोर्ड बटन)",
        "learn_on" to "मोहरे सीख लिए गए",
        "learn_off" to "मोहरे सीखें (तैरते आइकन का मेनू, सीखें बटन)",
        "prep_note" to "ओवरले चालू होने के बाद चरण 2 और 3 तैरते आइकन के मेनू से करें।",
        "launch" to "शुरू करें",
        "open_tutorial" to "ट्यूटोरियल खोलें",
        "whats_new" to "नया क्या है",
        "side_title" to "आप किस रंग से खेलते हैं",
        "side_note" to "मोहरों से अपने आप पता लगाया जाता है। तीर अक्सर उलटे हों तो सफेद या काला खुद चुनें।",
        "auto" to "ऑटो", "white" to "सफेद", "black" to "काला",
        "preview" to "तीर का पूर्वावलोकन",
        "preview_note" to "दोबारा देखने के लिए बोर्ड पर टैप करें। तीर की नोक पर संख्या = जीतने की संभावना।",
        "colors" to "तीर के रंग",
        "c1" to "1. सबसे अच्छी चाल", "c2" to "2. विकल्प 1", "c3" to "3. विकल्प 2",
        "settings" to "सेटिंग्स",
        "s_count" to "तीरों की संख्या", "s_width" to "तीर की मोटाई", "s_think" to "इंजन के सोचने का समय", "sec" to "सेकंड",
        "think_note" to "जितना ज़्यादा सोचेगा, सुझाव उतने सटीक होंगे।",
        "autoplay" to "ऑटो प्ले मोड (तीर तुरंत दिखें)",
        "autoplay_note" to "चालू होने पर ओवरले शुरू होते ही और सीखने के बाद प्ले मोड अपने आप चालू हो जाता है।",
        "faq_title" to "कोई समस्या हो तो",
        "q1" to "तीर उलटे या गलत", "a1" to "“आप किस रंग से खेलते हैं” कार्ड में अपना पक्ष खुद चुनें और फिर कोशिश करें।",
        "q2" to "सीखना विफल रहा", "a2" to "पहली बार सीखना शुरुआती स्थिति (बिना चाल) में करना होगा: नया गेम या विश्लेषण बोर्ड खोलें। उसके बाद खेल के बीच में भी सीखें दबा सकते हैं।",
        "q3" to "तीर असंभव चाल दिखा रहा है", "a3" to "आमतौर पर जिस मोहरे को आप छू रहे या उठा रहे हैं (पारदर्शी) वह गलत पढ़ा जाता है। सीखें एक बार दबाएँ (खेल के बीच में भी चलेगा)।",
        "q4" to "बोर्ड पढ़ने का अजीब संदेश", "a4" to "ओवरले खुद 3 बार तक दोबारा पढ़ता है। फिर भी हो तो बोर्ड बटन से फ्रेम जाँचें या पहले प्रोमोशन का मोहरा चुनें।",
        "q5" to "प्यादा प्रमोट करते समय त्रुटि", "a5" to "मेनू गायब होने तक प्रोमोशन का मोहरा चुनें, फिर सुझाव दबाएँ।",
        "q6" to "विरोधी चल चुका पर अब भी इंतज़ार", "a6" to "लगभग 1 सेकंड रुकें या सुझाव एक बार दबाएँ।",
        "q7" to "बोर्ड नहीं मिला या ठीक नहीं बैठा", "a7" to "मेनू में बोर्ड दबाएँ, रेखाएँ खिसकाकर ठीक बैठाएँ, फिर सहेजें।",
        "faq_note" to "ओवरले चालू होने पर सिर्फ़ एक गोल तैरता आइकन दिखता है। मेनू खोलने के लिए टैप करें, हटाने के लिए खिसकाएँ। मेनू में प्रश्नचिह्न आइकन छोटा निर्देश दिखाता है।",
        "toast_perm" to "पहले ओवरले की अनुमति दें",
        "toast_open" to "ओवरले चालू है। शतरंज ऐप खुल रहा है…",
        "toast_noapp" to "ओवरले चालू है, पर शतरंज ऐप नहीं मिला। उसे खुद खोलें।",
        "wn_sub" to "नवीनतम संस्करण में जो जोड़ा और ठीक किया गया।",
        "wn_ok" to "समझ गया",
        "tut_skip" to "छोड़ें", "tut_back" to "वापस", "tut_next" to "आगे", "tut_done" to "पूरा",
        "tt0" to "स्वागत है", "tb0" to "Chess Helper आपकी स्क्रीन पर शतरंज का बोर्ड पढ़ता है और उसके ऊपर सबसे अच्छी चालों के तीर बनाता है। यह ट्यूटोरियल 1 मिनट का है।",
        "tt1" to "1. ओवरले की अनुमति दें", "tb1" to "“अन्य ऐप्स के ऊपर दिखाने की अनुमति दें” दबाएँ और Chess Helper चालू करें ताकि तीर आपके शतरंज ऐप के ऊपर दिखें।",
        "tt2" to "2. शुरू करें", "tb2" to "शुरू करें दबाएँ और स्क्रीन रिकॉर्डिंग की अनुमति दें। ऐप सिर्फ़ बोर्ड पढ़ता है, वीडियो सहेजता नहीं। एक गोल तैरता आइकन दिखेगा और आपका शतरंज ऐप (Chess.com, Lichess आदि) अपने आप खुलेगा।",
        "tt3" to "3. शुरुआती स्थिति खोलें", "tb3" to "शतरंज ऐप में नया गेम या बिना चाल वाला विश्लेषण बोर्ड खोलें। सही सीखने के लिए बोर्ड शुरुआती स्थिति में होना चाहिए।",
        "tt4" to "4. बोर्ड चिह्नित करें", "tb4" to "तैरते आइकन पर टैप करें, बोर्ड दबाएँ, फिर ऑटो खोज। जाँचें कि रेखाएँ बोर्ड से मेल खाती हैं (खिसका सकते हैं), फिर सहेजें।",
        "tt5" to "5. मोहरे सीखें", "tb5" to "अब भी शुरुआती स्थिति में सीखें दबाएँ। जब तक मोहरों की थीम न बदले, एक बार काफ़ी है। यह सहेजा जाता है।",
        "tt6" to "6. खेलना शुरू करें", "tb6" to "सीखने के बाद प्ले मोड अपने आप चालू होता है: आपकी बारी पर तीर दिखते हैं। तीर 1 = सबसे अच्छी चाल, संख्या = जीतने की संभावना। मैन्युअल चाहिए? प्ले मोड बंद करें और सुझाव दबाएँ।",
        "tt7" to "सुझाव", "tb7" to "तीर उलटे हैं? सफेद/काला खुद चुनें। प्यादा प्रमोट कर रहे हैं? पहले मोहरा चुनें, फिर सुझाव दबाएँ। उलझन में हैं? तैरते मेनू का प्रश्नचिह्न आइकन छोटा निर्देश दिखाता है।",
        "lang_title" to "भाषा", "lang_note" to "ऐप की भाषा चुनें।", "lang_close" to "बंद करें",
        "instant" to "तुरंत", "sec_layout" to "मेनू और आइकन", "menu_size" to "मेनू का आकार", "menu_opacity" to "मेनू की अपारदर्शिता", "icon_size" to "तैरते आइकन का आकार", "sz_s" to "छोटा", "sz_m" to "मध्यम", "sz_l" to "बड़ा",
        "crash_copy" to "त्रुटि कॉपी करें", "crash_clear" to "मिटाएँ और ऐप खोलें"
    )

    private fun zh() = mapOf(
        "subtitle" to "最佳三步棋，直接显示在棋盘上",
        "prep" to "准备",
        "perm_btn" to "允许显示在其他应用上层",
        "perm_on" to "悬浮窗权限已开启",
        "perm_off" to "悬浮窗权限未开启",
        "board_on" to "棋盘已标记",
        "board_off" to "标记棋盘（悬浮图标菜单，“棋盘”按钮）",
        "learn_on" to "棋子已学习",
        "learn_off" to "学习棋子（悬浮图标菜单，“学习”按钮）",
        "prep_note" to "悬浮窗运行后，第 2 步和第 3 步在悬浮图标菜单中完成。",
        "launch" to "启动",
        "open_tutorial" to "打开教程",
        "whats_new" to "更新内容",
        "side_title" to "你执",
        "side_note" to "根据棋子摆放自动判断。如果箭头经常反了，请手动选择白方或黑方。",
        "auto" to "自动", "white" to "白方", "black" to "黑方",
        "preview" to "箭头预览",
        "preview_note" to "点击棋盘可重播。箭头末端的数字 = 获胜概率。",
        "colors" to "箭头颜色",
        "c1" to "1. 最佳着法", "c2" to "2. 备选 1", "c3" to "3. 备选 2",
        "settings" to "设置",
        "s_count" to "箭头数量", "s_width" to "箭头粗细", "s_think" to "引擎思考时间", "sec" to "秒",
        "think_note" to "思考时间越长，建议越准确。",
        "autoplay" to "自动对局模式（箭头立即出现）",
        "autoplay_note" to "开启后，悬浮窗启动时以及学习完成后会自动开启对局模式。",
        "faq_title" to "遇到问题时",
        "q1" to "箭头反了或不对", "a1" to "在“你执”卡片中手动选择你的一方，然后重试。",
        "q2" to "学习失败", "a2" to "首次学习必须在初始局面（还没走子）进行：打开新对局或分析棋盘。之后可以在对局中途按“学习”重新校准。",
        "q3" to "箭头指向不可能的着法", "a3" to "通常是你正在触碰或拿起的棋子（半透明）被误读。按一次“学习”（对局中途也可以）。",
        "q4" to "棋盘读取提示异常", "a4" to "悬浮窗会自动重试最多 3 次。若仍有问题，用“棋盘”按钮检查边框，或先选好升变的棋子。",
        "q5" to "兵升变时出错", "a5" to "先选好升变棋子直到菜单消失，再按“建议”。",
        "q6" to "对手已走但仍在等待", "a6" to "等待约 1 秒，或按一次“建议”。",
        "q7" to "找不到棋盘或位置不准", "a7" to "在菜单中按“棋盘”，拖动线条对齐后保存。",
        "faq_note" to "悬浮窗运行后只会显示一个圆形悬浮图标。点击打开菜单，拖动可移动。菜单中的问号图标会显示简要说明。",
        "toast_perm" to "请先允许悬浮窗权限",
        "toast_open" to "悬浮窗已启动，正在打开国际象棋应用…",
        "toast_noapp" to "悬浮窗已启动，但未找到国际象棋应用，请自行打开。",
        "wn_sub" to "这是最新版本新增和修复的内容。",
        "wn_ok" to "知道了",
        "tut_skip" to "跳过", "tut_back" to "上一步", "tut_next" to "下一步", "tut_done" to "完成",
        "tt0" to "欢迎", "tb0" to "Chess Helper 会读取屏幕上的棋盘，并在上面绘制最佳着法箭头。本教程只需 1 分钟。",
        "tt1" to "1. 允许悬浮窗", "tb1" to "点击“允许显示在其他应用上层”并启用 Chess Helper，这样箭头才能显示在你的象棋应用上方。",
        "tt2" to "2. 启动", "tb2" to "点击“启动”，然后允许录屏。应用只读取棋盘，不保存视频。圆形悬浮图标会出现，你的象棋应用（Chess.com、Lichess 等）会自动打开。",
        "tt3" to "3. 打开初始局面", "tb3" to "在象棋应用中打开新对局或还没有走子的分析棋盘。为了准确学习，棋盘必须处于初始局面。",
        "tt4" to "4. 标记棋盘", "tb4" to "点击悬浮图标，按“棋盘”，再按“自动查找”。检查网格线是否对齐棋盘（可拖动），然后保存。",
        "tt5" to "5. 学习棋子", "tb5" to "仍在初始局面时，点击“学习”。只要棋子主题不变，一次就够，结果会保存。",
        "tt6" to "6. 开始对局", "tb6" to "学习后对局模式会自动开启：轮到你时箭头直接出现。箭头 1 = 最佳着法，数字 = 获胜概率。想手动？关闭对局模式并按“建议”。",
        "tt7" to "小提示", "tb7" to "箭头反了？手动选择白方/黑方。正在升变兵？先选棋子再按“建议”。不确定？悬浮菜单里的问号图标会显示简要说明。",
        "lang_title" to "语言", "lang_note" to "选择应用语言。", "lang_close" to "关闭",
        "instant" to "即时", "sec_layout" to "菜单和图标", "menu_size" to "菜单大小", "menu_opacity" to "菜单不透明度", "icon_size" to "悬浮图标大小", "sz_s" to "小", "sz_m" to "中", "sz_l" to "大",
        "crash_copy" to "复制错误", "crash_clear" to "清除并打开应用"
    )

    private fun ja() = mapOf(
        "subtitle" to "最善の3手を盤面にそのまま表示",
        "prep" to "準備",
        "perm_btn" to "他のアプリの上に重ねて表示を許可",
        "perm_on" to "オーバーレイ権限は有効です",
        "perm_off" to "オーバーレイ権限が無効です",
        "board_on" to "盤面を設定済み",
        "board_off" to "盤面を設定（フロートアイコンのメニュー、盤面ボタン）",
        "learn_on" to "駒を学習済み",
        "learn_off" to "駒を学習（フロートアイコンのメニュー、学習ボタン）",
        "prep_note" to "手順2と3は、オーバーレイ起動後にフロートアイコンのメニューから行います。",
        "launch" to "起動",
        "open_tutorial" to "チュートリアルを開く",
        "whats_new" to "新機能",
        "side_title" to "あなたの手番",
        "side_note" to "駒の配置から自動で判定します。矢印が逆になる場合は白か黒を手動で選んでください。",
        "auto" to "自動", "white" to "白", "black" to "黒",
        "preview" to "矢印プレビュー",
        "preview_note" to "盤面をタップすると再生します。矢印の先の数字＝勝率。",
        "colors" to "矢印の色",
        "c1" to "1. 最善手", "c2" to "2. 候補1", "c3" to "3. 候補2",
        "settings" to "設定",
        "s_count" to "矢印の数", "s_width" to "矢印の太さ", "s_think" to "エンジンの思考時間", "sec" to "秒",
        "think_note" to "長く考えるほど提案が正確になります。",
        "autoplay" to "自動プレイモード（矢印がすぐ出ます）",
        "autoplay_note" to "オンにすると、オーバーレイ開始時と学習完了後にプレイモードが自動で入ります。",
        "faq_title" to "困ったときは",
        "q1" to "矢印が逆、または違う", "a1" to "「あなたの手番」カードで自分の側を手動で選んで、もう一度試してください。",
        "q2" to "学習に失敗した", "a2" to "最初の学習は初期配置（まだ指していない状態）で行う必要があります。新しい対局か分析盤を開いてください。その後は対局の途中でも学習で再調整できます。",
        "q3" to "矢印が不可能な手を指す", "a3" to "触れている、または持ち上げている駒（半透明）の誤認識が多いです。学習を1回押してください（対局中でも可）。",
        "q4" to "盤面読み取りのメッセージがおかしい", "a4" to "オーバーレイが自動で最大3回やり直します。直らない場合は盤面ボタンで枠を確認するか、先にプロモーションの駒を選んでください。",
        "q5" to "ポーンのプロモーションでエラー", "a5" to "メニューが消えるまでプロモーションの駒を選び、その後「提案」を押してください。",
        "q6" to "相手が指したのにまだ待っている", "a6" to "約1秒待つか、「提案」を1回押してください。",
        "q7" to "盤面が見つからない、またはずれている", "a7" to "メニューで盤面を押し、線をドラッグして合わせてから保存してください。",
        "faq_note" to "オーバーレイ起動後は丸いフロートアイコンだけが表示されます。タップでメニュー、ドラッグで移動。メニューの「？」アイコンで簡単な使い方が見られます。",
        "toast_perm" to "先にオーバーレイを許可してください",
        "toast_open" to "オーバーレイ有効。チェスアプリを開いています…",
        "toast_noapp" to "オーバーレイは有効ですが、チェスアプリが見つかりません。自分で開いてください。",
        "wn_sub" to "最新バージョンで追加・修正された内容です。",
        "wn_ok" to "わかりました",
        "tut_skip" to "スキップ", "tut_back" to "戻る", "tut_next" to "次へ", "tut_done" to "完了",
        "tt0" to "ようこそ", "tb0" to "Chess Helper は画面上のチェス盤を読み取り、最善手の矢印を重ねて表示します。このチュートリアルは1分です。",
        "tt1" to "1. オーバーレイを許可", "tb1" to "「他のアプリの上に重ねて表示を許可」をタップして Chess Helper を有効にします。これでチェスアプリの上に矢印が表示されます。",
        "tt2" to "2. 起動", "tb2" to "「起動」をタップし、画面録画を許可します。アプリは盤面を読むだけで動画は保存しません。丸いフロートアイコンが現れ、チェスアプリ（Chess.com、Lichess など）が自動で開きます。",
        "tt3" to "3. 初期配置を開く", "tb3" to "チェスアプリで新しい対局か、まだ手のない分析盤を開きます。正確に学習するため、盤面は初期配置のままにします。",
        "tt4" to "4. 盤面を設定", "tb4" to "フロートアイコンをタップし、盤面、自動検出の順に押します。グリッド線が盤面に合っているか確認し（ドラッグ可）、保存します。",
        "tt5" to "5. 駒を学習", "tb5" to "初期配置のまま「学習」をタップします。駒のテーマが変わらない限り1回で十分です。結果は保存されます。",
        "tt6" to "6. プレイ開始", "tb6" to "学習後はプレイモードが自動で入り、あなたの手番で矢印が出ます。矢印1＝最善手、数字＝勝率。手動にしたい場合はプレイモードをオフにして「提案」を押してください。",
        "tt7" to "ヒント", "tb7" to "矢印が逆？白／黒を手動で選択。プロモーション中？先に駒を選んでから「提案」。迷ったら、フロートメニューの「？」アイコンで簡単な使い方を確認できます。",
        "lang_title" to "言語", "lang_note" to "アプリの言語を選択してください。", "lang_close" to "閉じる",
        "instant" to "即時", "sec_layout" to "メニューとアイコン", "menu_size" to "メニューの大きさ", "menu_opacity" to "メニューの不透明度", "icon_size" to "フロートアイコンの大きさ", "sz_s" to "小", "sz_m" to "中", "sz_l" to "大",
        "crash_copy" to "エラーをコピー", "crash_clear" to "消去してアプリを開く"
    )

    private fun ko() = mapOf(
        "subtitle" to "최선의 수 3개를 보드 위에 바로 표시",
        "prep" to "준비",
        "perm_btn" to "다른 앱 위에 표시 허용",
        "perm_on" to "오버레이 권한 켜짐",
        "perm_off" to "오버레이 권한 꺼짐",
        "board_on" to "보드 지정 완료",
        "board_off" to "보드 지정 (플로팅 아이콘 메뉴, 보드 버튼)",
        "learn_on" to "기물 학습 완료",
        "learn_off" to "기물 학습 (플로팅 아이콘 메뉴, 학습 버튼)",
        "prep_note" to "2단계와 3단계는 오버레이 실행 후 플로팅 아이콘 메뉴에서 진행합니다.",
        "launch" to "실행",
        "open_tutorial" to "튜토리얼 열기",
        "whats_new" to "새로운 기능",
        "side_title" to "내 색상",
        "side_note" to "기물 배치로 자동 판단합니다. 화살표가 자주 뒤집히면 백 또는 흑을 직접 선택하세요.",
        "auto" to "자동", "white" to "백", "black" to "흑",
        "preview" to "화살표 미리보기",
        "preview_note" to "보드를 탭하면 다시 재생합니다. 화살표 끝의 숫자 = 승률.",
        "colors" to "화살표 색상",
        "c1" to "1. 최선의 수", "c2" to "2. 대안 1", "c3" to "3. 대안 2",
        "settings" to "설정",
        "s_count" to "화살표 개수", "s_width" to "화살표 두께", "s_think" to "엔진 생각 시간", "sec" to "초",
        "think_note" to "오래 생각할수록 추천이 더 정확합니다.",
        "autoplay" to "자동 플레이 모드 (화살표가 바로 표시)",
        "autoplay_note" to "켜면 오버레이 시작 시와 학습 완료 후 플레이 모드가 자동으로 켜집니다.",
        "faq_title" to "문제가 생기면",
        "q1" to "화살표가 뒤집히거나 틀림", "a1" to "“내 색상” 카드에서 직접 진영을 선택하고 다시 시도하세요.",
        "q2" to "학습 실패", "a2" to "처음 학습은 시작 위치(아직 수가 없는 상태)에서 해야 합니다. 새 게임이나 분석 보드를 여세요. 이후에는 게임 중에도 학습으로 재보정할 수 있습니다.",
        "q3" to "화살표가 불가능한 수를 가리킴", "a3" to "만지고 있거나 들어 올린(반투명) 기물을 잘못 읽은 경우가 많습니다. 학습을 한 번 누르세요 (게임 중에도 가능).",
        "q4" to "이상한 보드 인식 메시지", "a4" to "오버레이가 자동으로 최대 3번 다시 시도합니다. 계속되면 보드 버튼으로 영역을 확인하거나 먼저 승급 기물을 선택하세요.",
        "q5" to "폰 승급 시 오류", "a5" to "메뉴가 사라질 때까지 승급 기물을 선택한 후 추천을 누르세요.",
        "q6" to "상대가 두었는데 계속 대기 중", "a6" to "약 1초 기다리거나 추천을 한 번 누르세요.",
        "q7" to "보드를 못 찾거나 위치가 어긋남", "a7" to "메뉴에서 보드를 누르고 선을 맞춘 뒤 저장하세요.",
        "faq_note" to "오버레이 실행 후에는 둥근 플로팅 아이콘만 보입니다. 탭하면 메뉴가 열리고, 드래그하면 이동합니다. 메뉴의 물음표 아이콘에서 간단한 사용법을 볼 수 있습니다.",
        "toast_perm" to "먼저 오버레이 권한을 허용하세요",
        "toast_open" to "오버레이 활성화. 체스 앱을 여는 중…",
        "toast_noapp" to "오버레이는 활성화되었지만 체스 앱을 찾지 못했습니다. 직접 여세요.",
        "wn_sub" to "최신 버전에서 추가되고 수정된 내용입니다.",
        "wn_ok" to "확인",
        "tut_skip" to "건너뛰기", "tut_back" to "이전", "tut_next" to "다음", "tut_done" to "완료",
        "tt0" to "환영합니다", "tb0" to "Chess Helper는 화면의 체스 보드를 읽고 그 위에 최선의 수 화살표를 그립니다. 이 튜토리얼은 1분이면 됩니다.",
        "tt1" to "1. 오버레이 허용", "tb1" to "“다른 앱 위에 표시 허용”을 누르고 Chess Helper를 켜세요. 그래야 체스 앱 위에 화살표가 나타납니다.",
        "tt2" to "2. 실행", "tb2" to "실행을 누르고 화면 녹화를 허용하세요. 앱은 보드만 읽으며 영상을 저장하지 않습니다. 둥근 플로팅 아이콘이 나타나고 체스 앱(Chess.com, Lichess 등)이 자동으로 열립니다.",
        "tt3" to "3. 시작 위치 열기", "tb3" to "체스 앱에서 새 게임 또는 수가 없는 분석 보드를 여세요. 정확한 학습을 위해 보드는 시작 위치여야 합니다.",
        "tt4" to "4. 보드 지정", "tb4" to "플로팅 아이콘을 탭하고 보드, 자동 찾기를 누르세요. 격자선이 보드와 맞는지 확인(드래그 가능)한 뒤 저장하세요.",
        "tt5" to "5. 기물 학습", "tb5" to "여전히 시작 위치에서 학습을 탭하세요. 기물 테마가 바뀌지 않는 한 한 번이면 충분하며 결과가 저장됩니다.",
        "tt6" to "6. 플레이 시작", "tb6" to "학습 후 플레이 모드가 자동으로 켜집니다. 내 차례에 화살표가 나타납니다. 화살표 1 = 최선의 수, 숫자 = 승률. 수동으로 쓰려면 플레이 모드를 끄고 추천을 누르세요.",
        "tt7" to "팁", "tb7" to "화살표가 뒤집혔나요? 백/흑을 직접 선택하세요. 폰 승급 중인가요? 먼저 기물을 고른 뒤 추천을 누르세요. 헷갈리면 플로팅 메뉴의 물음표 아이콘에서 간단한 사용법을 확인하세요.",
        "lang_title" to "언어", "lang_note" to "앱 언어를 선택하세요.", "lang_close" to "닫기",
        "instant" to "즉시", "sec_layout" to "메뉴와 아이콘", "menu_size" to "메뉴 크기", "menu_opacity" to "메뉴 불투명도", "icon_size" to "플로팅 아이콘 크기", "sz_s" to "작게", "sz_m" to "보통", "sz_l" to "크게",
        "crash_copy" to "오류 복사", "crash_clear" to "지우고 앱 열기"
    )

    private fun tr() = mapOf(
        "subtitle" to "En iyi 3 hamle, doğrudan tahtanın üzerinde",
        "prep" to "Hazırlık",
        "perm_btn" to "Diğer uygulamaların üzerinde göstermeye izin ver",
        "perm_on" to "Yer paylaşımı izni açık",
        "perm_off" to "Yer paylaşımı izni kapalı",
        "board_on" to "Tahta işaretlendi",
        "board_off" to "Tahtayı işaretle (yüzen simge menüsü, Tahta düğmesi)",
        "learn_on" to "Taşlar öğrenildi",
        "learn_off" to "Taşları öğren (yüzen simge menüsü, Öğren düğmesi)",
        "prep_note" to "2. ve 3. adımlar, yer paylaşımı çalıştıktan sonra yüzen simge menüsünden yapılır.",
        "launch" to "Başlat",
        "open_tutorial" to "Öğreticiyi aç",
        "whats_new" to "Yenilikler",
        "side_title" to "Oynadığın taraf",
        "side_note" to "Taşların dizilişinden otomatik tahmin edilir. Oklar sık ters çıkıyorsa Beyaz veya Siyah’ı kendin seç.",
        "auto" to "Otomatik", "white" to "Beyaz", "black" to "Siyah",
        "preview" to "Ok önizlemesi",
        "preview_note" to "Tekrar oynatmak için tahtaya dokun. Okun ucundaki sayı = kazanma şansı.",
        "colors" to "Ok renkleri",
        "c1" to "1. En iyi hamle", "c2" to "2. Alternatif 1", "c3" to "3. Alternatif 2",
        "settings" to "Ayarlar",
        "s_count" to "Ok sayısı", "s_width" to "Ok kalınlığı", "s_think" to "Motorun düşünme süresi", "sec" to "sn",
        "think_note" to "Ne kadar uzun düşünürse öneriler o kadar doğru olur.",
        "autoplay" to "Otomatik Oyun modu (oklar hemen görünür)",
        "autoplay_note" to "Açıksa, yer paylaşımı başlarken ve Öğren bittikten sonra Oyun modu kendiliğinden açılır.",
        "faq_title" to "Bir sorun olursa",
        "q1" to "Oklar ters veya yanlış", "a1" to "“Oynadığın taraf” kartından tarafını elle seç ve tekrar dene.",
        "q2" to "Öğrenme başarısız", "a2" to "İlk öğrenme başlangıç konumunda (hamle yokken) yapılmalı: yeni bir oyun veya analiz tahtası aç. Sonrasında Öğren, oyun ortasında da yeniden kalibre için kullanılabilir.",
        "q3" to "Ok imkânsız bir hamleyi gösteriyor", "a3" to "Genelde dokunduğun veya kaldırdığın (yarı saydam) taş yanlış okunur. Öğren’e bir kez bas (oyun ortasında da olur).",
        "q4" to "Tuhaf tahta okuma mesajı", "a4" to "Yer paylaşımı kendiliğinden 3 kereye kadar yeniden dener. Sürerse Tahta düğmesiyle çerçeveyi kontrol et veya önce terfi taşını seç.",
        "q5" to "Piyon terfisinde hata", "a5" to "Menü kaybolana kadar terfi taşını seç, sonra Öner’e bas.",
        "q6" to "Rakip oynadı ama hâlâ bekliyor", "a6" to "Yaklaşık 1 saniye bekle veya Öner’e bir kez bas.",
        "q7" to "Tahta bulunamadı veya tam oturmadı", "a7" to "Menüde Tahta’ya bas, çizgileri oturana kadar sürükle ve Kaydet.",
        "faq_note" to "Yer paylaşımı çalışırken yalnızca yuvarlak bir yüzen simge görünür. Menüyü açmak için dokun, taşımak için sürükle. Menüdeki soru işareti kısa kullanım bilgisi gösterir.",
        "toast_perm" to "Önce yer paylaşımı iznini ver",
        "toast_open" to "Yer paylaşımı açık. Satranç uygulaması açılıyor…",
        "toast_noapp" to "Yer paylaşımı açık ama satranç uygulaması bulunamadı. Kendin aç.",
        "wn_sub" to "Son sürümde eklenenler ve düzeltilenler burada.",
        "wn_ok" to "Anladım",
        "tut_skip" to "Atla", "tut_back" to "Geri", "tut_next" to "İleri", "tut_done" to "Bitti",
        "tt0" to "Hoş geldin", "tb0" to "Chess Helper ekranındaki satranç tahtasını okur ve üzerine en iyi hamle oklarını çizer. Bu öğretici 1 dakika sürer.",
        "tt1" to "1. Yer paylaşımına izin ver", "tb1" to "“Diğer uygulamaların üzerinde göstermeye izin ver”e dokun ve Chess Helper’ı etkinleştir. Böylece oklar satranç uygulamanın üstünde görünür.",
        "tt2" to "2. Başlat", "tb2" to "Başlat’a dokun, sonra ekran kaydına izin ver. Uygulama yalnızca tahtayı okur, video kaydetmez. Yuvarlak yüzen bir simge belirir ve satranç uygulaman (Chess.com, Lichess vb.) otomatik açılır.",
        "tt3" to "3. Başlangıç konumunu aç", "tb3" to "Satranç uygulamanda yeni bir oyun veya hamlesiz bir analiz tahtası aç. Doğru öğrenme için tahta başlangıç konumunda olmalı.",
        "tt4" to "4. Tahtayı işaretle", "tb4" to "Yüzen simgeye dokun, Tahta’ya, ardından Otomatik bul’a bas. Izgara çizgilerinin tahtaya oturduğunu kontrol et (sürüklenebilir) ve Kaydet.",
        "tt5" to "5. Taşları öğren", "tb5" to "Hâlâ başlangıç konumundayken Öğren’e dokun. Taş teması değişmedikçe bir kez yeterli. Sonuç kaydedilir.",
        "tt6" to "6. Oynamaya başla", "tb6" to "Öğrendikten sonra Oyun modu kendiliğinden açılır: sıra sendeyken oklar belirir. Ok 1 = en iyi hamle, sayı = kazanma şansı. Elle mi istersin? Oyun modunu kapat ve Öner’e bas.",
        "tt7" to "İpuçları", "tb7" to "Oklar ters mi? Beyaz/Siyah’ı elle seç. Piyon mu terfi ediyor? Önce taşı seç, sonra Öner’e bas. Kafan mı karıştı? Yüzen menüdeki soru işareti kısa bilgi gösterir.",
        "lang_title" to "Dil", "lang_note" to "Uygulama dilini seç.", "lang_close" to "Kapat",
        "instant" to "Anında", "sec_layout" to "Menü ve simge", "menu_size" to "Menü boyutu", "menu_opacity" to "Menü opaklığı", "icon_size" to "Yüzen simge boyutu", "sz_s" to "Küçük", "sz_m" to "Orta", "sz_l" to "Büyük",
        "crash_copy" to "Hatayı kopyala", "crash_clear" to "Temizle ve uygulamayı aç"
    )
}
