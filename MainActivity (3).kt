package com.chesshelper

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var permBtn: TextView
    private lateinit var ckPerm: IconLabel
    private lateinit var ckBoard: IconLabel
    private lateinit var ckLearn: IconLabel
    private lateinit var board: ArrowView
    private lateinit var updStatus: TextView
    private lateinit var updBtn: TextView
    private var updInfo: Updater.Info? = null
    private var updBusy = false
    private val BG = 0xFF0F1A16.toInt()
    private val SURFACE = 0xFF182721.toInt()
    private val SURFACE2 = 0xFF2A3F36.toInt()
    private val ACCENT = 0xFF52E08A.toInt()
    private val TXT = 0xFFEEF3EF.toInt()
    private val MUTED = 0xFF93A79D.toInt()

    override fun onCreate(s: Bundle?) {
        setTheme(android.R.style.Theme_Material_NoActionBar)
        super.onCreate(s)
        // catat crash (termasuk dari overlay), tampilkan saat app dibuka lagi
        val log = getSharedPreferences("crash", MODE_PRIVATE)
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            val info = "Android ${Build.VERSION.RELEASE}, ${Build.MODEL}\n${android.util.Log.getStackTraceString(e)}"
            log.edit().putString("e", info.take(4000)).commit()
            old?.uncaughtException(t, e)
        }
        val err = log.getString("e", null)
        if (err != null) {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 80, 32, 32) }
            box.addView(Button(this).apply {
                text = "Salin error"
                setOnClickListener {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("crash", err))
                }
            })
            box.addView(Button(this).apply {
                text = "Hapus dan buka app"
                setOnClickListener { log.edit().clear().commit(); recreate() }
            })
            box.addView(TextView(this).apply { text = err; textSize = 12f; setTextIsSelectable(true) })
            setContentView(ScrollView(this).apply { addView(box) })
            return
        }
        prefs = Prefs(this)
        window.statusBarColor = BG; window.navigationBarColor = BG
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(28)) }

        // ---- header ----
        val hero = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2F6B52.toInt(), SURFACE)).apply { cornerRadius = dp(22).toFloat() }
        }
        val knight = IconView(this, Ic.KNIGHT, ACCENT)
        hero.addView(knight, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        titles.addView(text("Chess Helper", 26f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        titles.addView(text("Tiga langkah terbaik, langsung di papan", 13f, TXT))
        hero.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        hero.addView(IconView(this, Ic.BELL, TXT).apply { setPadding(dp(6), dp(6), dp(6), dp(6)); setOnClickListener { showWhatsNew() }; pressable() }, LinearLayout.LayoutParams(dp(38), dp(38)))
        hero.addView(IconView(this, Ic.BOOK, TXT).apply { setPadding(dp(6), dp(6), dp(6), dp(6)); setOnClickListener { showTutorial() }; pressable() }, LinearLayout.LayoutParams(dp(38), dp(38)))
        root.addView(hero)
        ObjectAnimator.ofFloat(knight, "translationY", -dp(4).toFloat(), dp(4).toFloat()).apply {
            duration = 1400; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE; start()
        }

        // ---- versi aplikasi & update ----
        val upd = card(root, "Versi aplikasi")
        updStatus = text("Memeriksa versi terbaru...", 13f, MUTED)
        add(upd, updStatus)
        updBtn = button("Cek update", SURFACE2, TXT) {
            val i = updInfo
            if (i != null) Updater.download(this, i) else checkUpdate(true)
        }
        add(upd, updBtn)

        // ---- persiapan: 3 langkah dengan tanda centang ----
        val prep = card(root, "Persiapan")
        ckPerm = IconLabel(this, Ic.RING, "", 14f, TXT, 18, false)
        ckBoard = IconLabel(this, Ic.RING, "", 14f, TXT, 18, false)
        ckLearn = IconLabel(this, Ic.RING, "", 14f, TXT, 18, false)
        add(prep, ckPerm)
        permBtn = button("Izinkan tampil di atas aplikasi", SURFACE2, TXT) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        add(prep, permBtn)
        add(prep, ckBoard)
        add(prep, ckLearn)
        add(prep, text("Langkah 2 dan 3 dilakukan dari menu ikon melayang setelah overlay jalan.", 12f, MUTED))

        // ---- tombol mulai (besar) ----
        val go = iconButton(Ic.PLAY, "Munculkan", ACCENT, BG) { startOverlay() }.apply {
            tv.textSize = 18f; setPadding(dp(8), dp(18), dp(8), dp(18))
        }
        root.addView(go, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        root.addView(iconButton(Ic.BOOK, "Buka tutorial", SURFACE, ACCENT) { showTutorial() }.apply {
            background = box(SURFACE).apply { setStroke(dp(1), SURFACE2) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        root.addView(iconButton(Ic.BELL, "Apa yang baru", SURFACE, ACCENT) { showWhatsNew() }.apply {
            background = box(SURFACE).apply { setStroke(dp(1), SURFACE2) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // ---- sisi ----
        val side = card(root, "Kamu main sebagai")
        add(side, text("Otomatis menebak dari susunan bidak. Kalau panah sering terbalik, pilih Putih atau Hitam sendiri.", 12f, MUTED))
        val row = LinearLayout(this)
        val opts = ArrayList<IconLabel>()
        val sideKinds = listOf(Ic.AUTO, Ic.DOT_W, Ic.DOT_B)
        fun paintSide() = opts.forEachIndexed { i, v ->
            val on = i == prefs.mode
            val fg = if (on) BG else TXT
            v.set(sideKinds[i], listOf("Otomatis", "Putih", "Hitam")[i], fg)
            v.background = box(if (on) ACCENT else SURFACE2)
        }
        listOf("Otomatis", "Putih", "Hitam").forEachIndexed { i, t ->
            val v = iconButton(sideKinds[i], t, SURFACE2, TXT) { prefs.mode = i; paintSide() }
            v.setPadding(dp(4), dp(14), dp(4), dp(14))
            opts.add(v)
            row.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        }
        paintSide(); add(side, row)

        // ---- pratinjau ----
        val demo = card(root, "Pratinjau panah")
        val size = minOf(resources.displayMetrics.widthPixels - dp(72), dp(280))
        board = ArrowView(this).apply { preview = true; setBoard(0f, 0f, size.toFloat(), true, prefs.width * resources.displayMetrics.density) }
        demo.addView(board, LinearLayout.LayoutParams(size, size).apply { topMargin = dp(10); gravity = Gravity.CENTER_HORIZONTAL })
        board.setOnClickListener { showDemo(true) }
        demo.addView(text("Ketuk papan untuk memutar ulang. Angka di ujung panah = peluang menang.", 12f, MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        showDemo(true)

        // ---- warna ----
        val colors = card(root, "Warna panah")
        listOf("1. Langkah terbaik", "2. Alternatif 1", "3. Alternatif 2").forEachIndexed { k, name ->
            add(colors, text(name, 14f, TXT))
            val line = LinearLayout(this)
            val ticks = ArrayList<IconView>()
            fun refresh() = ticks.forEachIndexed { j, ck -> ck.visibility = if (Prefs.PRESET[j] == prefs.color(k)) View.VISIBLE else View.INVISIBLE }
            Prefs.PRESET.forEach { col ->
                val dot = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col) } }
                val ck = IconView(this, Ic.CHECK, 0xFF0C1712.toInt())
                val cell = FrameLayout(this)
                cell.addView(dot, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
                cell.addView(ck, FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
                cell.setOnClickListener {
                    prefs.setColor(k, col); refresh(); showDemo(true)
                    dot.scaleX = 0.6f; dot.scaleY = 0.6f
                    dot.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(4f)).setDuration(300).start()
                }
                line.addView(cell, LinearLayout.LayoutParams(0, dp(36), 1f))
                ticks.add(ck)
            }
            refresh(); add(colors, line)
        }

        // ---- pengaturan ----
        val set = card(root, "Pengaturan")
        seek(set, "Jumlah panah", 1, 3, prefs.count, "") { prefs.count = it; showDemo(false) }
        seek(set, "Ketebalan panah", 3, 20, prefs.width, "dp") { prefs.width = it; showDemo(false) }
        seek(set, "Waktu mikir engine", 1, 10, prefs.seconds, "detik") { prefs.seconds = it }
        add(set, text("Makin lama waktu mikir, makin akurat sarannya.", 12f, MUTED))
        add(set, Switch(this).apply {
            text = "Mode Main otomatis (panah langsung muncul)"; textSize = 14f; setTextColor(TXT)
            isChecked = prefs.autoPlay
            thumbTintList = ColorStateList.valueOf(ACCENT)
            trackTintList = ColorStateList.valueOf(SURFACE2)
            setOnCheckedChangeListener { _, v -> prefs.autoPlay = v }
        })
        add(set, text("Kalau aktif, Mode Main menyala sendiri saat overlay mulai dan setelah Belajar selesai.", 12f, MUTED))

        // ---- masalah umum ----
        val faq = card(root, "Kalau ada masalah")
        listOf(
            "Panah terbalik atau ngawur" to "Pilih sisi manual di kartu \"Kamu main sebagai\", lalu coba lagi.",
            "Belajar gagal" to "Belajar pertama kali harus di posisi awal (belum ada langkah): buka game baru atau papan analisis. Setelah pernah belajar, Belajar bisa ditekan di tengah game untuk kalibrasi ulang tanpa mulai dari awal.",
            "Panah menunjuk langkah mustahil" to "Biasanya karena bidak yang sedang kamu sentuh/angkat (transparan) salah terbaca. Sekarang bacaan dicocokkan otomatis dengan posisi sebelumnya, jadi panah lama kembali. Kalau masih terjadi, tekan Belajar sekali (boleh di tengah game).",
            "Pesan bacaan papan janggal" to "Overlay mengulang baca sampai 3 kali sendiri. Kalau tetap muncul, cek kotak papan lewat tombol Papan, atau pilih dulu bidak promosinya.",
            "Saat promosi pion error" to "Pilih dulu bidak promosinya sampai menu hilang, baru tekan Saran.",
            "Lawan sudah jalan tapi masih menunggu" to "Tunggu sekitar 1 detik, atau tekan Saran sekali.",
            "Papan tidak ketemu atau kurang pas" to "Di menu, tekan Papan lalu geser garisnya sampai pas, lalu Simpan."
        ).forEach { (q, a) ->
            add(faq, text(q, 14f, ACCENT).apply { typeface = Typeface.DEFAULT_BOLD })
            faq.addView(text(a, 13f, TXT), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        }
        add(faq, text("Setelah overlay jalan hanya ikon bulat melayang yang tampil. Ketuk untuk buka menu, geser untuk memindahkan. Ikon tanda tanya di menu menampilkan cara pakai singkat.", 12f, MUTED))

        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(root) })
        for (n in 0 until root.childCount) root.getChildAt(n).apply {
            alpha = 0f; translationY = dp(40).toFloat()
            animate().alpha(1f).translationY(0f).setStartDelay(n * 80L).setDuration(420).setInterpolator(DecelerateInterpolator()).start()
        }
        refreshChecklist()
        if (!prefs.tutorSeen) {
            // pengguna baru: tutorial dulu, dan tidak perlu lagi lihat "Apa yang baru"
            prefs.newsSeen = Changelog.LEVEL
            root.post { showTutorial() }
        } else if (prefs.newsSeen < Changelog.LEVEL) {
            root.post { showWhatsNew() }
        }
        root.postDelayed({ try { checkUpdate(false) } catch (e: Exception) { } }, 800)
    }

    override fun onResume() {
        super.onResume()
        if (!::permBtn.isInitialized) return
        refreshChecklist()
    }

    private fun refreshChecklist() {
        val perm = Settings.canDrawOverlays(this)
        fun mark(v: IconLabel, ok: Boolean, t: String) { v.set(if (ok) Ic.CHECK else Ic.RING, t, if (ok) ACCENT else TXT); v.tv.typeface = Typeface.DEFAULT }
        mark(ckPerm, perm, if (perm) "Izin overlay aktif" else "Izin overlay belum aktif")
        permBtn.visibility = if (perm) View.GONE else View.VISIBLE
        mark(ckBoard, prefs.boardSet, if (prefs.boardSet) "Papan sudah ditandai" else "Tandai papan (menu ikon, tombol Papan)")
        mark(ckLearn, prefs.learned, if (prefs.learned) "Bidak sudah dipelajari" else "Pelajari bidak (menu ikon, tombol Belajar)")
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan overlay dulu", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), 7)
    }

    /** Layar "Apa yang baru": muncul sekali tiap ada pembaruan, bisa dibuka lagi lewat ikon lonceng. */
    private fun showWhatsNew() {
        val dlg = android.app.Dialog(this)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(SURFACE).apply { setStroke(dp(1), SURFACE2); cornerRadius = dp(22).toFloat() }
            setPadding(dp(20), dp(20), dp(20), dp(16))
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(IconView(this, Ic.BELL, ACCENT), LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(10) })
        top.addView(text("Apa yang baru", 22f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        card.addView(top)
        card.addView(text("Ini yang ditambahkan dan diperbaiki di versi terbaru.", 13f, MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(8) })
        Changelog.items.forEach { it ->
            val line = LinearLayout(this).apply { setPadding(0, dp(10), 0, dp(6)) }
            val disc = FrameLayout(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(SURFACE2) } }
            disc.addView(IconView(this, it.icon, ACCENT), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            line.addView(disc, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(it.title, 15f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
            col.addView(text(it.text, 13f, MUTED).apply { setLineSpacing(0f, 1.1f) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
            line.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(line, LinearLayout.LayoutParams(-1, -2))
        }
        card.addView(iconButton(Ic.CHECK, "Mengerti", ACCENT, BG) { dlg.dismiss() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        dlg.setContentView(ScrollView(this).apply { addView(card) })
        dlg.setOnDismissListener { prefs.newsSeen = Changelog.LEVEL }
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.show()
        dlg.window?.setLayout(resources.displayMetrics.widthPixels - dp(32), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
    }

    /** Tutorial layar penuh, satu langkah per halaman, dengan animasi geser, ikon berdenyut, dan penanda halaman yang bergerak. */
    private fun showTutorial() {
        val steps = listOf(
            Triple(Ic.KNIGHT, "Selamat datang", "Chess Helper membaca papan catur di layarmu, lalu menggambar panah langkah terbaik di atasnya. Tutorial ini cuma 1 menit."),
            Triple(Ic.KEY, "1. Izinkan overlay", "Tekan \"Izinkan tampil di atas aplikasi\" lalu aktifkan Chess Helper. Ini supaya panah bisa muncul di atas aplikasi caturmu."),
            Triple(Ic.PLAY, "2. Munculkan", "Tekan Munculkan, lalu izinkan rekam layar. Aplikasi hanya membaca papan, tidak menyimpan video. Setelah itu ikon bulat melayang muncul dan aplikasi caturmu (Chess.com, Lichess, dll) langsung dibuka otomatis."),
            Triple(Ic.PAWN, "3. Buka posisi awal", "Buka aplikasi caturmu: game baru atau papan analisis yang belum ada langkahnya. Supaya belajar bidak akurat, papan harus masih posisi awal."),
            Triple(Ic.BOARD, "4. Tandai papan", "Ketuk ikon melayang, tekan Papan, lalu Cari otomatis. Cek garis kotaknya pas dengan papan (bisa digeser), lalu Simpan."),
            Triple(Ic.LEARN, "5. Belajar bidak", "Masih di posisi awal, ketuk Belajar. Cukup sekali selama tema bidak aplikasi caturmu tidak berubah. Hasilnya tersimpan."),
            Triple(Ic.TARGET, "6. Mulai main", "Setelah belajar, Mode Main menyala sendiri: panah langsung muncul di giliranmu, seperti petunjuk di Chess.com. Panah 1 = langkah terbaik, angka = peluang menang. Mau manual? Matikan Mode Main lalu tekan Saran."),
            Triple(Ic.SPARK, "Tips", "Panah terbalik? Pilih sisi Putih/Hitam manual. Lagi promosi pion? Pilih bidaknya dulu baru tekan Saran. Bingung? Ikon tanda tanya di menu melayang menampilkan cara pakai singkat.")
        )
        val dlg = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
        var i = 0
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); setPadding(dp(24), dp(36), dp(24), dp(24)) }
        val skip = text("Lewati", 14f, MUTED).apply { gravity = Gravity.END; setPadding(dp(8), dp(8), dp(8), dp(8)); setOnClickListener { dlg.dismiss() }; pressable() }

        // panggung ikon: dua cincin berdenyut bergantian di belakang ikon yang melayang pelan
        val stage = FrameLayout(this).apply { clipChildren = false }
        fun ringView() = View(this).apply {
            alpha = 0f
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(dp(2), ACCENT) }
        }
        val ring1 = ringView(); val ring2 = ringView()
        val icon = IconView(this, Ic.KNIGHT, ACCENT)
        stage.addView(ring1, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.CENTER))
        stage.addView(ring2, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.CENTER))
        stage.addView(icon, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.CENTER))
        val pulses = listOf(ring1 to 0L, ring2 to 800L).map { (v, d0) ->
            ObjectAnimator.ofPropertyValuesHolder(
                v,
                PropertyValuesHolder.ofFloat("scaleX", 0.9f, 1.7f),
                PropertyValuesHolder.ofFloat("scaleY", 0.9f, 1.7f),
                PropertyValuesHolder.ofFloat("alpha", 0.55f, 0f)
            ).apply { duration = 1600; startDelay = d0; repeatCount = ObjectAnimator.INFINITE; interpolator = DecelerateInterpolator(); start() }
        }
        val floatAnim = ObjectAnimator.ofFloat(stage, "translationY", -dp(5).toFloat(), dp(5).toFloat()).apply {
            duration = 1500; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE; start()
        }

        val title = text("", 24f, TXT).apply { gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD }
        val body = text("", 16f, TXT).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f) }
        val dotViews = steps.indices.map {
            View(this).apply { background = GradientDrawable().apply { setColor(SURFACE2); cornerRadius = dp(4).toFloat() } }
        }
        val dots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        dotViews.forEach { dots.addView(it, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginStart = dp(3); marginEnd = dp(3) }) }
        val back = button("Kembali", SURFACE2, TXT) {}
        val next = button("Lanjut", ACCENT, BG) {}

        // penanda halaman: titik aktif memanjang dengan efek membal
        fun paintDots() {
            dotViews.forEachIndexed { j, v ->
                val lp = v.layoutParams
                (v.background as GradientDrawable).setColor(if (j == i) ACCENT else SURFACE2)
                ValueAnimator.ofInt(lp.width, dp(if (j == i) 22 else 8)).apply {
                    duration = 260; interpolator = OvershootInterpolator(1.6f)
                    addUpdateListener { lp.width = it.animatedValue as Int; v.layoutParams = lp }
                    start()
                }
            }
        }
        // isi baru masuk dari arah geser: ikon memantul, judul dan isi menyusul bergantian
        fun enter(dir: Int) {
            val dx = dir * dp(56).toFloat()
            icon.scaleX = 0.4f; icon.scaleY = 0.4f; icon.alpha = 0f; icon.rotation = -12f * dir
            icon.animate().scaleX(1f).scaleY(1f).alpha(1f).rotation(0f).setStartDelay(0).setDuration(420).setInterpolator(OvershootInterpolator(2.4f)).start()
            title.translationX = dx; title.alpha = 0f
            title.animate().translationX(0f).alpha(1f).setStartDelay(60).setDuration(300).setInterpolator(DecelerateInterpolator()).start()
            body.translationX = dx; body.alpha = 0f
            body.animate().translationX(0f).alpha(1f).setStartDelay(120).setDuration(300).setInterpolator(DecelerateInterpolator()).start()
            if (i == steps.size - 1) {
                next.scaleX = 0.88f; next.scaleY = 0.88f
                next.animate().scaleX(1f).scaleY(1f).setStartDelay(200).setDuration(400).setInterpolator(OvershootInterpolator(3f)).start()
            }
        }
        fun fill() {
            val st = steps[i]
            icon.set(st.first, ACCENT); title.text = st.second; body.text = st.third
            back.visibility = if (i == 0) View.INVISIBLE else View.VISIBLE
            next.text = if (i == steps.size - 1) "Selesai" else "Lanjut"
            paintDots()
        }
        // ganti halaman: isi lama keluar ke sisi berlawanan, baru isi baru masuk
        fun go(to: Int) {
            val dir = if (to > i) 1 else -1
            listOf<View>(icon, title, body).forEach { it.animate().cancel() }
            val outDx = -dir * dp(40).toFloat()
            title.animate().translationX(outDx).alpha(0f).setStartDelay(0).setDuration(130).start()
            body.animate().translationX(outDx).alpha(0f).setStartDelay(0).setDuration(130).start()
            icon.animate().scaleX(0.5f).scaleY(0.5f).alpha(0f).setStartDelay(0).setDuration(130).withEndAction {
                i = to; fill(); enter(dir)
            }.start()
        }
        back.setOnClickListener { if (i > 0) go(i - 1) }
        next.setOnClickListener { if (i < steps.size - 1) go(i + 1) else dlg.dismiss() }

        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(12), 0, dp(12)) }
        mid.addView(stage, LinearLayout.LayoutParams(dp(130), dp(130)))
        mid.addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        mid.addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        wrap.addView(skip, LinearLayout.LayoutParams(-1, -2))
        wrap.addView(ScrollView(this).apply { addView(mid) }, LinearLayout.LayoutParams(-1, 0, 1f))
        wrap.addView(dots, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        val btns = LinearLayout(this)
        btns.addView(back, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        btns.addView(next, LinearLayout.LayoutParams(0, -2, 1.4f))
        wrap.addView(btns, LinearLayout.LayoutParams(-1, -2))
        fill()
        dlg.setContentView(wrap)
        dlg.setOnDismissListener { prefs.tutorSeen = true; pulses.forEach { it.cancel() }; floatAnim.cancel() }
        dlg.show()
        dlg.window?.setLayout(-1, -1)
        // layar tutorial muncul pelan dari bawah, lalu halaman pertama masuk
        wrap.alpha = 0f; wrap.translationY = dp(32).toFloat()
        wrap.animate().alpha(1f).translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator()).start()
        enter(1)
    }

    private fun showDemo(play: Boolean) {
        board.setBoard(0f, 0f, board.layoutParams?.width?.toFloat() ?: minOf(resources.displayMetrics.widthPixels - dp(72), dp(280)).toFloat(), true, prefs.width * resources.displayMetrics.density)
        val moves = listOf(52 to 36, 62 to 45, 51 to 35)
        board.setArrows(moves.take(prefs.count).mapIndexed { k, m -> Arrow(m.first, m.second, prefs.color(k), listOf("62%", "55%", "48%")[k]) }, play)
    }

    private fun setUpdBtn(available: Boolean) {
        updBtn.text = if (available) "Update sekarang" else "Cek update"
        updBtn.background = box(if (available) ACCENT else SURFACE2)
        updBtn.setTextColor(if (available) BG else TXT)
    }

    /** manual=true: dari tombol Cek update (selalu tampilkan hasil). false: otomatis saat aplikasi dibuka. */
    private fun checkUpdate(manual: Boolean) {
        if (updBusy) return
        updBusy = true
        updStatus.text = "Memeriksa versi terbaru..."
        Updater.check(this) { st ->
            updBusy = false
            val v = "v1.0.${st.local}"
            val info = st.info
            updInfo = info
            when {
                !st.ok -> {
                    updStatus.text = if (manual) "Gagal cek update. Periksa koneksi internet.\nKamu memakai $v" else "Kamu memakai $v"
                    setUpdBtn(false)
                }
                info == null -> {
                    updStatus.text = "Kamu sudah di versi terbaru ($v)"
                    setUpdBtn(false)
                    Toast.makeText(this, "Kamu sudah di versi terbaru ($v)", Toast.LENGTH_SHORT).show()
                }
                else -> {
                    updStatus.text = "Update tersedia: ${info.tag}\nKamu masih memakai $v"
                    setUpdBtn(true)
                    if (manual || !st.skipped) Updater.prompt(this, info, st.local)
                }
            }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun box(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
    private fun text(t: String, size: Float, color: Int): TextView = TextView(this).apply { text = t; textSize = size; setTextColor(color) }
    private fun button(t: String, bg: Int, fg: Int, click: () -> Unit) = text(t, 15f, fg).apply {
        gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; background = box(bg)
        setPadding(dp(8), dp(14), dp(8), dp(14)); setOnClickListener { click() }; pressable()
    }
    /** Tombol dengan ikon yang digambar kode (tanpa emoji). */
    private fun iconButton(kind: Ic, t: String, bg: Int, fg: Int, click: () -> Unit) = IconLabel(this, kind, t, 15f, fg, 20).apply {
        background = box(bg)
        setPadding(dp(8), dp(14), dp(8), dp(14)); setOnClickListener { click() }; pressable()
    }
    private fun add(p: LinearLayout, v: View) = p.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    private fun card(p: LinearLayout, title: String): LinearLayout {
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = box(SURFACE).apply { setStroke(dp(1), SURFACE2) }; setPadding(dp(14), dp(14), dp(14), dp(14)) }
        c.addView(text(title, 17f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        p.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        return c
    }
    private fun seek(p: LinearLayout, title: String, min: Int, max: Int, cur: Int, unit: String, onChange: (Int) -> Unit) {
        val tv = text("$title: $cur $unit", 14f, TXT)
        add(p, tv)
        add(p, SeekBar(this).apply {
            this.max = max - min; progress = cur - min
            thumbTintList = ColorStateList.valueOf(ACCENT); progressTintList = ColorStateList.valueOf(ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, v: Int, u: Boolean) { onChange(v + min); tv.text = "$title: ${v + min} $unit" }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
    }

    /** Cari aplikasi catur yang terpasang (Chess.com dulu, lalu Lichess, lalu apa pun yang namanya mengandung chess/catur) dan buka. */
    private fun openChessApp(): Boolean {
        val pm = packageManager
        val known = listOf("com.chess", "org.lichess.mobileapp", "com.chesscom.mobile", "com.chess.lite")
        var intent: Intent? = null
        for (pkg in known) { intent = pm.getLaunchIntentForPackage(pkg); if (intent != null) break }
        if (intent == null) {
            val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val found = pm.queryIntentActivities(q, 0).firstOrNull { ri ->
                val label = ri.loadLabel(pm).toString().lowercase()
                val pkg = ri.activityInfo.packageName.lowercase()
                pkg != packageName && (label.contains("chess") || label.contains("catur") || pkg.contains("chess") || pkg.contains("lichess"))
            }
            if (found != null) intent = pm.getLaunchIntentForPackage(found.activityInfo.packageName)
        }
        val i = intent ?: return false
        return try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); true } catch (e: Exception) { false }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 7 && res == RESULT_OK && data != null) {
            startForegroundService(Intent(this, OverlayService::class.java).putExtra("code", res).putExtra("data", data))
            if (openChessApp()) Toast.makeText(this, "Overlay aktif. Membuka aplikasi catur…", Toast.LENGTH_LONG).show()
            else {
                Toast.makeText(this, "Overlay aktif, tapi aplikasi catur tidak ditemukan. Buka sendiri aplikasinya.", Toast.LENGTH_LONG).show()
                moveTaskToBack(true)
            }
        }
    }
}
