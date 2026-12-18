package com.chesshelper

import android.Manifest
import android.animation.ObjectAnimator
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
    private lateinit var ckPerm: TextView
    private lateinit var ckBoard: TextView
    private lateinit var ckLearn: TextView
    private lateinit var board: ArrowView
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
        val knight = text("♞", 46f, ACCENT)
        hero.addView(knight)
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        titles.addView(text("Chess Helper", 26f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        titles.addView(text("Tiga langkah terbaik, langsung di papan", 13f, TXT))
        hero.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        hero.addView(text("📖", 26f, TXT).apply { setPadding(dp(10), dp(6), dp(4), dp(6)); setOnClickListener { showTutorial() } })
        root.addView(hero)
        ObjectAnimator.ofFloat(knight, "translationY", -dp(4).toFloat(), dp(4).toFloat()).apply {
            duration = 1400; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE; start()
        }

        // ---- persiapan: 3 langkah dengan tanda centang ----
        val prep = card(root, "Persiapan")
        ckPerm = text("", 14f, TXT); ckBoard = text("", 14f, TXT); ckLearn = text("", 14f, TXT)
        add(prep, ckPerm)
        permBtn = button("Izinkan tampil di atas aplikasi", SURFACE2, TXT) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        add(prep, permBtn)
        add(prep, ckBoard)
        add(prep, ckLearn)
        add(prep, text("Langkah 2 dan 3 dilakukan dari menu ikon ♞ setelah overlay jalan.", 12f, MUTED))

        // ---- tombol mulai (besar) ----
        val go = button("▶  Mulai overlay", ACCENT, BG) { startOverlay() }.apply {
            textSize = 18f; setPadding(dp(8), dp(18), dp(8), dp(18))
        }
        root.addView(go, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        root.addView(button("📖  Buka tutorial", SURFACE, ACCENT) { showTutorial() }.apply {
            background = box(SURFACE).apply { setStroke(dp(1), SURFACE2) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // ---- sisi ----
        val side = card(root, "Kamu main sebagai")
        add(side, text("Otomatis menebak dari susunan bidak. Kalau panah sering terbalik, pilih Putih atau Hitam sendiri.", 12f, MUTED))
        val row = LinearLayout(this)
        val opts = ArrayList<TextView>()
        fun paintSide() = opts.forEachIndexed { i, v ->
            val on = i == prefs.mode
            v.background = box(if (on) ACCENT else SURFACE2); v.setTextColor(if (on) BG else TXT)
        }
        listOf("Otomatis", "♔ Putih", "♚ Hitam").forEachIndexed { i, t ->
            val v = button(t, SURFACE2, TXT) { prefs.mode = i; paintSide() }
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
        demo.addView(text("Ketuk papan untuk memutar animasi. Angka di ujung panah = peluang menang.", 12f, MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        showDemo(true)

        // ---- warna ----
        val colors = card(root, "Warna panah")
        listOf("1. Langkah terbaik", "2. Alternatif 1", "3. Alternatif 2").forEachIndexed { k, name ->
            add(colors, text(name, 14f, TXT))
            val line = LinearLayout(this)
            val chips = ArrayList<TextView>()
            fun refresh() = chips.forEachIndexed { j, ch -> ch.text = if (Prefs.PRESET[j] == prefs.color(k)) "✓" else "" }
            Prefs.PRESET.forEach { col ->
                val chip = text("", 16f, Color.BLACK).apply {
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col) }
                    setOnClickListener {
                        prefs.setColor(k, col); refresh(); showDemo(true)
                        scaleX = 0.6f; scaleY = 0.6f
                        animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(4f)).setDuration(300).start()
                    }
                }
                val cell = FrameLayout(this)
                cell.addView(chip, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
                line.addView(cell, LinearLayout.LayoutParams(0, dp(36), 1f))
                chips.add(chip)
            }
            refresh(); add(colors, line)
        }

        // ---- pengaturan ----
        val set = card(root, "Pengaturan")
        seek(set, "Jumlah panah", 1, 3, prefs.count, "") { prefs.count = it; showDemo(false) }
        seek(set, "Ketebalan panah", 3, 20, prefs.width, "dp") { prefs.width = it; showDemo(false) }
        seek(set, "Waktu mikir engine", 1, 10, prefs.seconds, "detik") { prefs.seconds = it }
        add(set, text("Makin lama waktu mikir, makin akurat sarannya.", 12f, MUTED))

        // ---- masalah umum ----
        val faq = card(root, "Kalau ada masalah")
        listOf(
            "Panah terbalik atau ngawur" to "Pilih sisi manual di kartu \"Kamu main sebagai\", lalu coba lagi.",
            "Belajar gagal" to "Belajar harus di posisi awal, belum ada langkah. Buka game baru atau papan analisis.",
            "Saat promosi pion error" to "Pilih dulu bidak promosinya sampai menu hilang, baru tekan Saran.",
            "Lawan sudah jalan tapi masih menunggu" to "Tunggu sekitar 1 detik, atau tekan Saran sekali.",
            "Papan tidak ketemu atau kurang pas" to "Di menu, tekan Papan lalu geser garisnya sampai pas, lalu Simpan."
        ).forEach { (q, a) ->
            add(faq, text(q, 14f, ACCENT).apply { typeface = Typeface.DEFAULT_BOLD })
            faq.addView(text(a, 13f, TXT), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        }
        add(faq, text("Setelah overlay jalan hanya ikon ♞ yang tampil. Ketuk untuk buka menu, geser untuk memindahkan. Tombol ? di menu menampilkan cara pakai singkat.", 12f, MUTED))

        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(root) })
        for (n in 0 until root.childCount) root.getChildAt(n).apply {
            alpha = 0f; translationY = dp(40).toFloat()
            animate().alpha(1f).translationY(0f).setStartDelay(n * 80L).setDuration(420).setInterpolator(DecelerateInterpolator()).start()
        }
        refreshChecklist()
        if (!prefs.tutorSeen) root.post { showTutorial() }
    }

    override fun onResume() {
        super.onResume()
        if (!::permBtn.isInitialized) return
        refreshChecklist()
    }

    private fun refreshChecklist() {
        val perm = Settings.canDrawOverlays(this)
        fun mark(v: TextView, ok: Boolean, t: String) { v.text = (if (ok) "✓  " else "○  ") + t; v.setTextColor(if (ok) ACCENT else TXT) }
        mark(ckPerm, perm, if (perm) "Izin overlay aktif" else "Izin overlay belum aktif")
        permBtn.visibility = if (perm) View.GONE else View.VISIBLE
        mark(ckBoard, prefs.boardSet, if (prefs.boardSet) "Papan sudah ditandai" else "Tandai papan (menu ikon → Papan)")
        mark(ckLearn, prefs.learned, if (prefs.learned) "Bidak sudah dipelajari" else "Pelajari bidak (menu ikon → Belajar)")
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

    /** Tutorial layar penuh, satu langkah per halaman. Muncul otomatis saat pertama kali buka app. */
    private fun showTutorial() {
        val steps = listOf(
            Triple("👋", "Selamat datang", "Chess Helper membaca papan catur di layarmu, lalu menggambar panah langkah terbaik di atasnya. Tutorial ini cuma 1 menit."),
            Triple("🔑", "1. Izinkan overlay", "Tekan \"Izinkan tampil di atas aplikasi\" lalu aktifkan Chess Helper. Ini supaya panah bisa muncul di atas aplikasi caturmu."),
            Triple("▶", "2. Mulai overlay", "Tekan Mulai overlay, lalu izinkan rekam layar. Aplikasi hanya membaca papan, tidak menyimpan video. Setelah itu muncul ikon ♞ melayang."),
            Triple("♟", "3. Buka posisi awal", "Buka aplikasi caturmu: game baru atau papan analisis yang belum ada langkahnya. Supaya belajar bidak akurat, papan harus masih posisi awal."),
            Triple("📐", "4. Tandai papan", "Ketuk ikon ♞, tekan Papan, lalu Cari otomatis. Cek garis kotaknya pas dengan papan (bisa digeser), lalu Simpan."),
            Triple("🧠", "5. Belajar bidak", "Masih di posisi awal, ketuk Belajar. Cukup sekali selama tema bidak aplikasi caturmu tidak berubah. Hasilnya tersimpan."),
            Triple("🎯", "6. Mulai main", "Saat giliranmu, tekan Saran. Panah 1 = langkah terbaik, angka = peluang menang. Atau nyalakan Mode Main supaya panah muncul sendiri setiap lawan selesai jalan."),
            Triple("💡", "Tips", "Panah terbalik? Pilih sisi Putih/Hitam manual. Lagi promosi pion? Pilih bidaknya dulu baru tekan Saran. Bingung? Tombol ? di menu ikon menampilkan cara pakai singkat.")
        )
        val dlg = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
        var i = 0
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); setPadding(dp(24), dp(36), dp(24), dp(24)) }
        val skip = text("Lewati", 14f, MUTED).apply { gravity = Gravity.END; setPadding(dp(8), dp(8), dp(8), dp(8)); setOnClickListener { dlg.dismiss() } }
        val icon = text("", 64f, ACCENT).apply { gravity = Gravity.CENTER }
        val title = text("", 24f, TXT).apply { gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD }
        val body = text("", 16f, TXT).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f) }
        val dots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val back = button("Kembali", SURFACE2, TXT) {}
        val next = button("Lanjut", ACCENT, BG) {}
        fun render() {
            val st = steps[i]
            icon.text = st.first; title.text = st.second; body.text = st.third
            dots.removeAllViews()
            for (j in steps.indices) {
                dots.addView(View(this).apply {
                    background = GradientDrawable().apply { setColor(if (j == i) ACCENT else SURFACE2); cornerRadius = dp(4).toFloat() }
                }, LinearLayout.LayoutParams(dp(if (j == i) 22 else 8), dp(8)).apply { marginStart = dp(3); marginEnd = dp(3) })
            }
            back.visibility = if (i == 0) View.INVISIBLE else View.VISIBLE
            next.text = if (i == steps.size - 1) "Selesai" else "Lanjut"
        }
        back.setOnClickListener { if (i > 0) { i--; render() } }
        next.setOnClickListener { if (i < steps.size - 1) { i++; render() } else dlg.dismiss() }
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(24), 0, dp(12)) }
        mid.addView(icon)
        mid.addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        mid.addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        wrap.addView(skip, LinearLayout.LayoutParams(-1, -2))
        wrap.addView(ScrollView(this).apply { addView(mid) }, LinearLayout.LayoutParams(-1, 0, 1f))
        wrap.addView(dots, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        val btns = LinearLayout(this)
        btns.addView(back, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        btns.addView(next, LinearLayout.LayoutParams(0, -2, 1.4f))
        wrap.addView(btns, LinearLayout.LayoutParams(-1, -2))
        render()
        dlg.setContentView(wrap)
        dlg.setOnDismissListener { prefs.tutorSeen = true }
        dlg.show()
        dlg.window?.setLayout(-1, -1)
    }

    private fun showDemo(play: Boolean) {
        board.setBoard(0f, 0f, board.layoutParams?.width?.toFloat() ?: minOf(resources.displayMetrics.widthPixels - dp(72), dp(280)).toFloat(), true, prefs.width * resources.displayMetrics.density)
        val moves = listOf(52 to 36, 62 to 45, 51 to 35)
        board.setArrows(moves.take(prefs.count).mapIndexed { k, m -> Arrow(m.first, m.second, prefs.color(k), listOf("62%", "55%", "48%")[k]) }, play)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun box(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
    private fun text(t: String, size: Float, color: Int) = TextView(this).apply { text = t; textSize = size; setTextColor(color) }
    private fun button(t: String, bg: Int, fg: Int, click: () -> Unit) = text(t, 15f, fg).apply {
        gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; background = box(bg)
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 7 && res == RESULT_OK && data != null) {
            startForegroundService(Intent(this, OverlayService::class.java).putExtra("code", res).putExtra("data", data))
            Toast.makeText(this, "Overlay aktif. Ketuk ikon melayang untuk buka menu.", Toast.LENGTH_LONG).show()
            moveTaskToBack(true)
        }
    }
}
