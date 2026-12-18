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

        val hero = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2F6B52.toInt(), SURFACE)).apply { cornerRadius = dp(22).toFloat() }
        }
        val knight = text("♞", 46f, ACCENT)
        hero.addView(knight)
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        titles.addView(text("Chess Helper", 26f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        titles.addView(text("Tiga langkah terbaik di papan", 13f, TXT))
        hero.addView(titles); root.addView(hero)
        ObjectAnimator.ofFloat(knight, "translationY", -dp(4).toFloat(), dp(4).toFloat()).apply {
            duration = 1400; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE; start()
        }

        val demo = card(root, "Pratinjau panah")
        val size = minOf(resources.displayMetrics.widthPixels - dp(72), dp(280))
        board = ArrowView(this).apply { preview = true; setBoard(0f, 0f, size.toFloat(), true, prefs.width * resources.displayMetrics.density) }
        demo.addView(board, LinearLayout.LayoutParams(size, size).apply { topMargin = dp(10); gravity = Gravity.CENTER_HORIZONTAL })
        board.setOnClickListener { showDemo(true) }
        showDemo(true)

        val start = card(root, "Mulai")
        permBtn = button("", SURFACE2, TXT) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        add(start, permBtn)
        add(start, button("Mulai overlay", ACCENT, BG) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Izinkan overlay dulu", Toast.LENGTH_LONG).show()
            } else {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(mpm.createScreenCaptureIntent(), 7)
            }
        })

        val side = card(root, "Kamu main sebagai")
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

        val set = card(root, "Pengaturan")
        seek(set, "Jumlah panah", 1, 3, prefs.count, "") { prefs.count = it; showDemo(false) }
        seek(set, "Ketebalan panah", 3, 20, prefs.width, "dp") { prefs.width = it; showDemo(false) }
        seek(set, "Waktu mikir engine", 1, 10, prefs.seconds, "detik") { prefs.seconds = it }

        val help = card(root, "Cara pakai")
        listOf(
            "Buka aplikasi catur di posisi awal.",
            "Tekan Papan, lalu Cari otomatis. Kalau kurang pas, geser pakai tombol panah, lalu Simpan.",
            "Tekan Belajar selagi posisi masih awal.",
            "Saat giliranmu, tekan Saran. Panah dan persentase muncul di papan."
        ).forEachIndexed { i, step ->
            val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(text("${i + 1}", 13f, BG).apply {
                gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT) }
            }, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(12) })
            line.addView(text(step, 14f, TXT), LinearLayout.LayoutParams(0, -2, 1f))
            add(help, line)
        }
        add(help, text("Setelah overlay jalan, yang muncul hanya ikon logo melayang. Ketuk ikon untuk buka menu, geser untuk memindahkannya. Ikon dan menu otomatis hilang saat layar dibaca.", 13f, MUTED))

        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(root) })
        for (n in 0 until root.childCount) root.getChildAt(n).apply {
            alpha = 0f; translationY = dp(40).toFloat()
            animate().alpha(1f).translationY(0f).setStartDelay(n * 80L).setDuration(420).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::permBtn.isInitialized) return
        permBtn.text = if (Settings.canDrawOverlays(this)) "✓ Izin overlay aktif" else "Izinkan tampil di atas aplikasi"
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
