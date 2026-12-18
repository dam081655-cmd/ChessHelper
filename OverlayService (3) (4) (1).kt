package com.chesshelper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.Image
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.view.animation.OvershootInterpolator
import android.content.res.ColorStateList
import android.widget.TextView
import android.widget.Toast

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private var proj: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private var capThread: HandlerThread? = null
    private var last: Image? = null
    private val lock = Any()
    private var sw = 0; private var sh = 0; private var dens = 1f
    private lateinit var arrows: ArrowView
    private lateinit var panel: LinearLayout
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private val sideChips = ArrayList<TextView>()
    private val stepChips = ArrayList<TextView>()
    private lateinit var guide: TextView
    private lateinit var autoBtn: TextView
    @Volatile private var autoMode = false
    private var watcher: Thread? = null
    private var lastBoard = ""
    private var lastArrows: List<Arrow> = emptyList()
    private lateinit var results: LinearLayout
    private var detail = ""
    private lateinit var bubble: android.widget.ImageView
    private lateinit var bubbleLp: WindowManager.LayoutParams
    private var open = false
    private lateinit var panelLp: WindowManager.LayoutParams
    private val main = Handler(Looper.getMainLooper())
    private val board = BoardReader()
    private val tracker = PositionTracker()
    @Volatile private var frames = 0L
    @Volatile private var busyAt = 0L
    /** "Sibuk" otomatis kedaluwarsa 15 detik, jadi tidak bisa macet selamanya. */
    private var busy: Boolean
        get() = busyAt != 0L && System.currentTimeMillis() - busyAt < 15000
        set(v) { busyAt = if (v) System.currentTimeMillis() else 0L }
    private var started = false
    /** Cuplikan papan BERSIH (tanpa panah/menu) saat terakhir dibaca; dipakai watcher sebagai pembanding supaya langkah lawan yang cepat tidak terlewat. */
    @Volatile private var sigAtRead: FloatArray? = null
    /** 1 = panah saran tampil di analisis terakhir, 0 = tidak (menunggu lawan / gagal baca). */
    @Volatile private var outcome = 0
    private var flipVotes = 0

    override fun onBind(i: Intent?): IBinder? = null

    private fun fgNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("cfg", "Chess Helper", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, "cfg").setContentTitle("Chess Helper aktif")
            .setSmallIcon(android.R.drawable.ic_menu_view).build()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i == null || started) return START_NOT_STICKY
        started = true
        prefs = Prefs(this)
        getSharedPreferences("cfg", MODE_PRIVATE).getString("tpl", "")?.takeIf { it.isNotEmpty() }?.let { board.load(it) }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, fgNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, fgNotification())

        val code = i.getIntExtra("code", 0)
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra("data", Intent::class.java) else i.getParcelableExtra("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        val dm = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
        sw = dm.widthPixels; sh = dm.heightPixels; dens = dm.density

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        proj = mpm.getMediaProjection(code, data)
        proj!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { main.post { stopSelf() } }
        }, main)
        capThread = HandlerThread("cap").also { it.start() }
        reader = ImageReader.newInstance(sw, sh, PixelFormat.RGBA_8888, 3)
        reader!!.setOnImageAvailableListener({ r ->
            synchronized(lock) {
                val img = r.acquireLatestImage()
                if (img != null) { last?.close(); last = img; frames++ }
            }
        }, Handler(capThread!!.looper))
        vd = proj!!.createVirtualDisplay("cap", sw, sh, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, null)

        buildOverlay()
        return START_NOT_STICKY
    }

    private fun ovType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun buildOverlay() {
        arrows = ArrowView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        wm.addView(arrows, lp)
        applyBoard()

        fun dp(v: Int) = (v * dens).toInt()
        fun box(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = r * dens }
        val dark = 0xFF2A3F36.toInt()
        val accent = 0xFF52E08A.toInt()
        val soft = 0xFF1B2B25.toInt()
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(0xF2101A16.toInt(), 20).apply { setStroke(dp(1), 0xFF2A3F36.toInt()) }
            setPadding(dp(14), dp(8), dp(14), dp(14))
        }
        fun text(t: String, size: Float, color: Int) = TextView(this).apply { text = t; textSize = size; setTextColor(color) }
        fun btn(t: String, bg: Int, fg: Int, click: () -> Unit) = text(t, 13f, fg).apply {
            gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; background = box(bg, 12)
            setPadding(0, dp(10), 0, dp(10)); setOnClickListener { click() }; pressable()
        }
        fun iconBtn(t: String, click: () -> Unit) = text(t, 16f, Color.WHITE).apply {
            gravity = Gravity.CENTER; setPadding(dp(12), dp(4), dp(8), dp(8)); setOnClickListener { click() }
        }

        // kotak bantuan (tombol ?)
        val helpBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = box(soft, 12); setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        helpBox.addView(text("Cara pakai", 13f, accent).apply { typeface = Typeface.DEFAULT_BOLD })
        helpBox.addView(text(
            "1. Buka aplikasi catur, tekan Papan lalu Cari otomatis, cek garisnya, Simpan.\n" +
            "2. Di posisi awal (belum ada langkah) tekan Belajar. Cukup sekali.\n" +
            "3. Giliranmu: tekan Saran. Panah 1 = langkah terbaik, angka = peluang menang.\n" +
            "4. Mode Main: panah muncul sendiri tiap lawan selesai jalan.\n" +
            "5. Promosi pion: pilih bidaknya dulu, baru tekan Saran.\n" +
            "6. Panah terbalik? Buka Pengaturan, pilih Putih atau Hitam manual.",
            12f, 0xFFD5E0DA.toInt()
        ).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.15f) })

        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(text("♞ Chess Helper", 14f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(6), 0, dp(8)) }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(iconBtn("?") {
            helpBox.visibility = if (helpBox.visibility == View.GONE) View.VISIBLE else View.GONE
            panel.post { placePanel() }
        })
        head.addView(iconBtn("—") { setOpen(false) })
        head.addView(iconBtn("✕") { stopSelf() })
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // petunjuk langkah berikutnya + 3 penanda kemajuan
        guide = text("", 12f, accent).apply {
            typeface = Typeface.DEFAULT_BOLD; background = box(soft, 10); setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val steps = LinearLayout(this)
        for (n in 0..2) {
            val c = text("", 11f, Color.WHITE).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6)); background = box(dark, 10)
            }
            stepChips.add(c)
            steps.addView(c, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        }

        val saran = btn("🎯  Saran langkah terbaik", accent, 0xFF0C1712.toInt()) { analyze() }.apply { textSize = 16f; setPadding(0, dp(14), 0, dp(14)) }
        autoBtn = btn("", dark, Color.WHITE) { setAuto(!autoMode) }
        val row = LinearLayout(this)
        fun add(v: View) = row.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        add(btn("📐 Papan", dark, Color.WHITE) { calibrate() })
        add(btn("🧠 Belajar", dark, Color.WHITE) { learn() })
        add(btn("🧹 Hapus", dark, Color.WHITE) { arrows.clearArrows(); results.removeAllViews(); lastArrows = emptyList(); lastBoard = "" })

        status = text("Ketuk ? kalau bingung cara pakainya", 12f, 0xFFB7C7BE.toInt()).apply { setPadding(0, dp(9), 0, 0) }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true; visibility = View.INVISIBLE
            indeterminateTintList = ColorStateList.valueOf(accent)
        }

        // pengaturan (dilipat supaya menu tidak penuh)
        val settings = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        settings.addView(text("Kamu main sebagai", 12f, 0xFF93A79D.toInt()).apply { setPadding(0, dp(8), 0, dp(4)) })
        val seg = LinearLayout(this)
        for (i in 0..2) {
            val chip = btn("", dark, Color.WHITE) {
                if (!busy) { prefs.mode = i; arrows.clearArrows(); applyBoard() }
            }
            chip.textSize = 12f; chip.setPadding(0, dp(8), 0, dp(8))
            sideChips.add(chip)
            seg.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        }
        settings.addView(seg)
        val cntBtn = btn("", dark, Color.WHITE) {}
        fun paintCnt() {
            cntBtn.text = when (prefs.count) { 1 -> "Panah: 1 (terbaik saja)"; 2 -> "Panah: 2 (terbaik + alternatif)"; else -> "Panah: 3 (semua alternatif)" }
        }
        paintCnt()
        cntBtn.setOnClickListener {
            if (!busy) {
                prefs.count = prefs.count % 3 + 1
                lastArrows = emptyList(); lastBoard = ""
                arrows.clearArrows(); paintCnt()
            }
        }
        cntBtn.textSize = 12f; cntBtn.setPadding(0, dp(8), 0, dp(8))
        settings.addView(cntBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val auto = btn("", dark, Color.WHITE) {}
        fun paintAuto() { auto.text = "Tutup menu otomatis setelah saran: " + (if (prefs.autoClose) "ON" else "OFF") }
        paintAuto()
        auto.setOnClickListener { prefs.autoClose = !prefs.autoClose; paintAuto() }
        auto.textSize = 12f; auto.setPadding(0, dp(8), 0, dp(8))
        settings.addView(auto, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val settingsToggle = text("⚙ Pengaturan  ▾", 12f, 0xFF93A79D.toInt()).apply { setPadding(0, dp(12), 0, dp(4)) }
        settingsToggle.setOnClickListener {
            val show = settings.visibility == View.GONE
            settings.visibility = if (show) View.VISIBLE else View.GONE
            settingsToggle.text = if (show) "⚙ Pengaturan  ▴" else "⚙ Pengaturan  ▾"
            panel.post { placePanel() }
        }

        showSide()
        paintAutoBtn()
        body.addView(helpBox, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        body.addView(guide)
        body.addView(steps, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(saran, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        body.addView(autoBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(bar, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(6) })
        body.addView(results)
        body.addView(status)
        body.addView(settingsToggle)
        body.addView(settings)
        panel.addView(head); panel.addView(body)
        refreshGuide()
        panelLp = WindowManager.LayoutParams(
            minOf(dp(310), sw - dp(16)), WindowManager.LayoutParams.WRAP_CONTENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT
        )
        panelLp.gravity = Gravity.TOP or Gravity.START
        panel.visibility = View.GONE
        wm.addView(panel, panelLp)

        // ikon logo aplikasi yang melayang; ketuk = buka/tutup menu, geser = pindah
        val bs = dp(54)
        bubble = android.widget.ImageView(this).apply {
            setImageDrawable(applicationInfo.loadIcon(packageManager))
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF14201C.toInt()); setStroke(dp(2), 0xFF52E08A.toInt()) }
            clipToOutline = true
            elevation = dp(6).toFloat()
        }
        bubbleLp = WindowManager.LayoutParams(
            bs, bs, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT
        )
        bubbleLp.gravity = Gravity.TOP or Gravity.START
        bubbleLp.x = if (prefs.bubX >= 0) prefs.bubX.coerceIn(0, maxOf(0, sw - bs)) else sw - bs - dp(8)
        bubbleLp.y = if (prefs.bubY >= 0) prefs.bubY.coerceIn(0, maxOf(0, sh - bs)) else dp(140)
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        bubble.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = bubbleLp.x; startY = bubbleLp.y; moved = false
                    v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - downX; val my = e.rawY - downY
                    if (!moved && Math.hypot(mx.toDouble(), my.toDouble()) > dp(8)) moved = true
                    if (moved) {
                        bubbleLp.x = (startX + mx).toInt().coerceIn(0, maxOf(0, sw - bs))
                        bubbleLp.y = (startY + my).toInt().coerceIn(0, maxOf(0, sh - bs))
                        wm.updateViewLayout(bubble, bubbleLp)
                        if (open) placePanel()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    if (moved) { prefs.bubX = bubbleLp.x; prefs.bubY = bubbleLp.y }
                    else if (e.actionMasked == MotionEvent.ACTION_UP) setOpen(!open)
                }
            }
            true
        }
        wm.addView(bubble, bubbleLp)
        bubble.alpha = 0f; bubble.scaleX = 0.5f; bubble.scaleY = 0.5f
        bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(OvershootInterpolator()).start()
    }

    /** Taruh menu di dekat ikon, di bawahnya kalau muat, kalau tidak di atasnya. */
    private fun placePanel() {
        val bs = bubbleLp.width
        val ph = if (panel.height > 0) panel.height else (200 * dens).toInt()
        panelLp.x = bubbleLp.x.coerceIn(0, maxOf(0, sw - panelLp.width))
        val below = bubbleLp.y + bs + (6 * dens).toInt()
        panelLp.y = if (below + ph <= sh) below else maxOf(0, bubbleLp.y - ph - (6 * dens).toInt())
        try { wm.updateViewLayout(panel, panelLp) } catch (_: Exception) {}
    }

    private fun setOpen(v: Boolean) {
        open = v
        if (v) {
            placePanel()
            panel.visibility = View.VISIBLE
            panel.alpha = 0f; panel.scaleX = 0.9f; panel.scaleY = 0.9f
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator()).start()
            panel.post { placePanel() } // ukuran asli baru diketahui setelah tampil
        } else panel.visibility = View.GONE
    }

    private fun showSide() {
        if (sideChips.isEmpty()) return
        val c = if (prefs.white) "♔" else "♚"
        val names = arrayOf("Auto $c", "♔ Putih", "♚ Hitam")
        sideChips.forEachIndexed { i, v ->
            val on = i == prefs.mode
            v.text = names[i]
            (v.background as GradientDrawable).setColor(if (on) 0xFF52E08A.toInt() else 0xFF2A3F36.toInt())
            v.setTextColor(if (on) 0xFF0C1712.toInt() else Color.WHITE)
        }
    }

    /** Terapkan hasil deteksi warna (hanya di mode otomatis). Dipanggil dari thread kerja. */
    private fun useDetected(w: Boolean?): Boolean {
        if (prefs.mode == 0 && w != null) prefs.white = w
        main.post { applyBoard() }
        return prefs.white
    }

    /**
     * Pilih sisi (putih/hitam di bawah) dari tebakan susunan bidak. Di mode otomatis, sisi yang sudah dikenal TIDAK gampang
     * berubah di tengah game: tebakan yang berbeda baru dipakai kalau sangat jelas (posisi awal) atau muncul 2x berturut-turut.
     * Ini mencegah panah tiba-tiba terbalik 180 derajat.
     */
    private fun pickSide(o: BoardReader.Orient?): Boolean {
        if (prefs.mode != 0 || o == null || o.white == prefs.white) { flipVotes = 0; return useDetected(null) }
        if (o.strength >= 4f) { flipVotes = 0; return useDetected(o.white) }
        flipVotes = if (o.strength >= 2.8f) flipVotes + 1 else 0
        return if (flipVotes >= 2) { flipVotes = 0; useDetected(o.white) } else useDetected(null)
    }

    private fun applyBoard() {
        showSide()
        arrows.setBoard(prefs.bx, prefs.by, prefs.bs, prefs.white, prefs.width * dens)
    }

    private fun dp(v: Int) = (v * dens).toInt()

    /** Pesan singkat. Bagian teknis ("Terbaca: FEN") disembunyikan, ketuk teks untuk melihatnya. */
    private fun say(t: CharSequence) {
        val s = t.toString()
        val i = s.indexOf("\nTerbaca:")
        val head = if (i >= 0) s.substring(0, i) else s
        detail = if (i >= 0) s.substring(i + 1) else ""
        main.post {
            results.removeAllViews()
            status.text = head; status.alpha = 0.2f; status.animate().alpha(1f).setDuration(300).start()
            status.setOnClickListener {
                if (detail.isNotEmpty()) status.text = if (status.text.toString() == head) head + "\n" + detail else head
            }
            if (!open && !autoMode) Toast.makeText(this, head.lineSequence().first().take(140), Toast.LENGTH_SHORT).show()
        }
    }

    private fun moveText(b: CharArray, m: Move): String {
        val pc = b[m.f]
        val g = when (pc) {
            'K' -> "♔"; 'Q' -> "♕"; 'R' -> "♖"; 'B' -> "♗"; 'N' -> "♘"; 'P' -> "♙"
            'k' -> "♚"; 'q' -> "♛"; 'r' -> "♜"; 'b' -> "♝"; 'n' -> "♞"; 'p' -> "♟"
            else -> ""
        }
        val castle = pc.lowercaseChar() == 'k' && Math.abs((m.t and 7) - (m.f and 7)) == 2
        val body = if (castle) (if ((m.t and 7) > 4) "O-O" else "O-O-O")
            else sq(m.f) + " → " + sq(m.t) + (if (m.pr != ' ') "=" + m.pr.uppercaseChar() else "")
        return "$g $body"
    }

    /** Hasil saran sebagai baris: titik warna panah, langkah, skor, dan bar peluang menang. */
    private fun showResults(res: List<Result>, b: CharArray, note: String, fen: String) {
        detail = "Terbaca: $fen"
        main.post {
            results.removeAllViews()
            status.text = note; status.alpha = 0.2f; status.animate().alpha(1f).setDuration(300).start()
            status.setOnClickListener { status.text = if (status.text.toString() == note) note + "\n" + detail else note }
            res.forEachIndexed { k, r ->
                val mate = Score.isMate(r.score)
                val pct = Score.winPct(r.score).coerceIn(2, 100)
                val col = prefs.color(k)
                val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                head.addView(View(this).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col) }
                }, LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginEnd = dp(8) })
                head.addView(TextView(this).apply {
                    text = moveText(b, r.m); textSize = if (k == 0) 17f else 14f
                    setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                }, LinearLayout.LayoutParams(0, -2, 1f))
                head.addView(TextView(this).apply {
                    text = if (mate) "Mat ${Score.mateIn(r.score)}" else "${Score.winPct(r.score)}%"
                    textSize = 14f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (mate) 0xFF52E08A.toInt() else 0xFFB7C7BE.toInt())
                })
                val track = LinearLayout(this).apply {
                    background = GradientDrawable().apply { setColor(0xFF2A3F36.toInt()); cornerRadius = dp(3).toFloat() }
                }
                track.addView(View(this).apply {
                    background = GradientDrawable().apply { setColor(col); cornerRadius = dp(3).toFloat() }
                }, LinearLayout.LayoutParams(0, dp(5), pct.toFloat()))
                track.addView(View(this), LinearLayout.LayoutParams(0, dp(5), (100 - pct).toFloat()))
                val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                item.addView(head)
                item.addView(track, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(4) })
                results.addView(item, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
            if (prefs.autoClose) main.postDelayed({ setOpen(false) }, 1500)
        }
    }

    private fun loading(on: Boolean) { main.post { bar.visibility = if (on) View.VISIBLE else View.INVISIBLE } }

    private var cropRoot: View? = null

    private fun calibrate() {
        if (cropRoot != null || busy) return
        arrows.clearArrows()
        val size = if (prefs.bs > 0f) prefs.bs else minOf(sw, sh) * 0.96f
        val crop = CropView(this, if (prefs.bs > 0f) prefs.bx else (sw - size) / 2, if (prefs.bs > 0f) prefs.by else (sh - size) / 2, size)
        val root = FrameLayout(this); root.addView(crop)
        fun close() { wm.removeView(root); cropRoot = null; bubble.visibility = View.VISIBLE; panel.visibility = View.VISIBLE; placePanel() }
        val tools = LinearLayout(this)
        val nudge = LinearLayout(this)
        fun tool(t: String, bg: Int, into: LinearLayout = tools, click: () -> Unit) = into.addView(TextView(this).apply {
            text = t; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(bg); cornerRadius = 12 * dens }
            setPadding(0, (13 * dens).toInt(), 0, (13 * dens).toInt()); setOnClickListener { click() }; pressable()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = (6 * dens).toInt() })
        val dark = 0xFF2A3F36.toInt()
        tool("−", dark) { crop.zoom(crop.ss - 2 * dens) }
        tool("＋", dark) { crop.zoom(crop.ss + 2 * dens) }
        tool("Batal", dark) { close() }
        tool("Simpan", 0xFF23875A.toInt()) {
            prefs.bx = crop.sx; prefs.by = crop.sy; prefs.bs = crop.ss
            tracker.reset(); applyBoard(); close(); refreshGuide(); say("Papan tersimpan. Sekarang tekan Belajar di posisi awal")
        }
        tool("←", dark, nudge) { crop.sx -= 1f * maxOf(1f, dens); crop.invalidate() }
        tool("↑", dark, nudge) { crop.sy -= 1f * maxOf(1f, dens); crop.invalidate() }
        tool("↓", dark, nudge) { crop.sy += 1f * maxOf(1f, dens); crop.invalidate() }
        tool("→", dark, nudge) { crop.sx += 1f * maxOf(1f, dens); crop.invalidate() }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val auto = LinearLayout(this)
        tool("Cari otomatis", 0xFF23875A.toInt(), auto) { findBoard(root, crop) }
        val gap = LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * dens).toInt() }
        controls.addView(auto, LinearLayout.LayoutParams(-1, -2))
        controls.addView(nudge, gap)
        controls.addView(tools, LinearLayout.LayoutParams(gap))
        root.addView(controls, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            val m = (12 * dens).toInt(); setMargins(m, m, m, (32 * dens).toInt())
        })
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        panel.visibility = View.GONE; bubble.visibility = View.GONE
        cropRoot = root
        wm.addView(root, lp)
    }

    private fun findBoard(root: View, crop: CropView) {
        if (busy) return
        busy = true
        root.alpha = 0f // jangan sampai overlay ikut ter-screenshot
        Thread {
            var found: BoardFinder.Box? = null
            var err: String? = null
            try {
                val bmp = grab()
                main.post { root.alpha = 1f }
                if (bmp == null) err = "Belum ada gambar layar, coba lagi"
                else {
                    found = BoardFinder.find(bmp.width, bmp.height) { x, y -> bmp.getPixel(x, y) }
                    if (found == null) err = "Papan tidak ketemu, atur manual ya"
                }
            } catch (e: Throwable) { err = "Gagal: ${e.message}" }
            main.post {
                root.alpha = 1f
                found?.let { crop.sx = it.x; crop.sy = it.y; crop.ss = it.s; crop.invalidate() }
                Toast.makeText(this, err ?: "Papan ketemu. Cek garisnya, lalu Simpan", Toast.LENGTH_SHORT).show()
                busy = false
            }
        }.start()
    }

    private fun hitsBoard(x: Int, y: Int, w: Int, h: Int): Boolean {
        if (prefs.bs <= 0f) return true
        return x < prefs.bx + prefs.bs && x + w > prefs.bx && y < prefs.by + prefs.bs && y + h > prefs.by
    }

    /** Sembunyikan panah, dan ikon/menu HANYA kalau menimpa papan (kalau tidak menimpa, tidak perlu kedip). */
    private fun hideUi() {
        val latch = java.util.concurrent.CountDownLatch(1)
        main.post {
            arrows.clearArrows()
            bubble.animate().cancel(); panel.animate().cancel()
            if (hitsBoard(bubbleLp.x, bubbleLp.y, bubbleLp.width, bubbleLp.height)) bubble.alpha = 0f
            if (open && hitsBoard(panelLp.x, panelLp.y, panelLp.width, maxOf(panel.height, dp(200)))) panel.alpha = 0f
            latch.countDown()
        }
        try { latch.await(1, java.util.concurrent.TimeUnit.SECONDS) } catch (_: InterruptedException) {}
    }

    /** Tampilkan lagi ikon/menu. Animasi yang masih jalan dibatalkan dulu supaya tidak menimpa dan membuatnya hilang. */
    private fun showUi() {
        main.post {
            bubble.animate().cancel(); panel.animate().cancel()
            bubble.alpha = 1f; bubble.scaleX = 1f; bubble.scaleY = 1f
            panel.alpha = 1f; panel.scaleX = 1f; panel.scaleY = 1f
        }
    }

    /**
     * Ambil frame layar paling baru tanpa panah/menu.
     * hold = true: ikon/menu TETAP disembunyikan setelah selesai (pemanggil wajib memanggil showUi()), jadi tidak kedip
     * berkali-kali saat membaca papan beberapa kali berturut-turut.
     * quick = true: layar sudah bersih dari grab sebelumnya, cukup ambil frame terakhir.
     */
    private fun grab(hold: Boolean = false, quick: Boolean = false): Bitmap? {
        var result: Bitmap? = null
        try {
            if (quick) Thread.sleep(150)
            else {
                hideUi()
                // frame baru dikirim hanya kalau layar berubah: tunggu sampai ada (maks 0,9 detik).
                // Tidak ada frame baru dalam 0,45 detik = layar statis = sudah bersih.
                val n0 = frames; val t0 = System.currentTimeMillis()
                while (true) {
                    val dt = System.currentTimeMillis() - t0
                    if (dt > 900 || frames >= n0 + 2) break
                    if (frames > n0 && dt > 300) break
                    if (frames == n0 && dt > 450) break
                    Thread.sleep(30)
                }
                Thread.sleep(120)
            }
            synchronized(lock) {
                val img = last
                if (img != null) {
                    val p = img.planes[0]
                    val full = Bitmap.createBitmap(p.rowStride / p.pixelStride, img.height, Bitmap.Config.ARGB_8888)
                    p.buffer.rewind()
                    full.copyPixelsFromBuffer(p.buffer)
                    result = if (full.width == img.width) full else Bitmap.createBitmap(full, 0, 0, img.width, img.height)
                }
            }
        } finally {
            if (!hold) showUi()
        }
        return result
    }

    private fun learn() {
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (busy) { say("Masih memproses, tunggu sebentar"); return }
        busy = true; loading(true); say("Belajar bidak…")
        Thread {
            try {
                val bmp = grab()
                if (bmp == null) say("Belum ada gambar layar, coba lagi")
                else {
                    val w = board.learn(bmp, prefs.bx, prefs.by, prefs.bs, if (prefs.mode == 0) null else prefs.white, prefs.white)
                    useDetected(w); tracker.reset(); main.post { refreshGuide() }
                    board.save()?.let { getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tpl", it).apply() }
                    say("Selesai belajar dan tersimpan. Sekarang bisa dipakai di game mana pun (termasuk di tengah game) selama tema bidaknya sama. Tekan Saran.")
                }
            } catch (e: IllegalStateException) { say(e.message ?: "Belajar gagal")
            } catch (e: Throwable) { say("Gagal (${e.javaClass.simpleName}): ${e.message}") } finally { busy = false; loading(false) }
        }.start()
    }

    private fun analyze(auto: Boolean = false) {
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (!board.ready) { say("Belum belajar bidak. Buka game baru atau papan analisis (posisi awal), tekan Belajar sekali. Setelah itu bisa dipakai di tengah game."); return }
        if (busy) { say("Masih memproses, tunggu sebentar"); return }
        busy = true; loading(true); say("Membaca papan…")
        Thread {
            try {
                outcome = 0; sigAtRead = null
                var cur: Bitmap? = null
                var b = CharArray(64) { '.' }
                var stable = false
                var white = prefs.white
                try {
                    val bmp = grab(hold = true)
                    if (bmp == null) { say("Belum ada gambar layar"); return@Thread }
                    cur = bmp
                    white = pickSide(board.detectOrient(bmp, prefs.bx, prefs.by, prefs.bs))
                    // Baca sampai DUA bacaan berturut-turut sama persis, supaya langkah yang masih beranimasi tidak terbaca setengah jalan.
                    // Ikon/menu disembunyikan SEKALI untuk seluruh pembacaan (tidak kedip tiap baca).
                    b = board.read(bmp, prefs.bx, prefs.by, prefs.bs, white)
                    for (t in 0 until 5) {
                        val bmp2 = grab(hold = true, quick = true) ?: break
                        val b2 = board.read(bmp2, prefs.bx, prefs.by, prefs.bs, white)
                        cur = bmp2
                        if (b2.contentEquals(b)) { stable = true; break }
                        b = b2
                    }
                    sigAtRead = signature() // frame bersih terakhir = pembanding watcher
                } finally { showUi() }
                val shot = cur ?: return@Thread
                val fen = fenOf(b)
                if (!stable) { say("Papan masih bergerak (animasi / langkah belum selesai). Tunggu sebentar, lalu tekan Saran lagi.\nTerbaca: $fen"); return@Thread }
                val bad = Engine.sanity(b)
                if (bad != null) {
                    say(if (auto) "Papan belum terbaca jelas (menu promosi pion?), menunggu…\nTerbaca: $fen"
                        else "Bacaan papan janggal ($bad). Kalau lagi promosi pion, pilih bidaknya dulu lalu tekan Saran lagi. Kalau bukan, cek kotak papan (tombol Papan) dan Belajar di posisi awal.\nTerbaca: $fen")
                    return@Thread
                }
                // giliran, hak rokade, en passant: dari sorotan langkah terakhir + riwayat bacaan sebelumnya
                // mode otomatis: papan sama dengan yang terakhir dianalisis -> cukup tampilkan panah lama
                if (auto && String(b) == lastBoard && lastArrows.isNotEmpty()) {
                    val keep = lastArrows
                    main.post { arrows.setBoard(prefs.bx, prefs.by, prefs.bs, white, prefs.width * dens); arrows.setArrows(keep, false) }
                    outcome = 1
                    return@Thread
                }
                val hint = board.whiteToMove(shot, prefs.bx, prefs.by, prefs.bs, white, b)
                val tr = tracker.observe(b, white, hint)
                if (tr == null) { say("Posisi mustahil (kedua raja sedang skak), kemungkinan ada bidak salah baca. Tekan Saran lagi.\nTerbaca: $fen"); return@Thread }
                val pos = tr.pos
                if (pos.white != white) {
                    say(if (auto) "Menunggu lawan jalan…" else "Sekarang giliran lawan. Tunggu dia jalan dulu, lalu tekan Saran.\nTerbaca: $fen")
                    return@Thread
                }
                val ms = Engine.legal(pos)
                if (ms.isEmpty()) { say("Tidak ada langkah legal (mat / pat).\nTerbaca: $fen"); return@Thread }
                say("Mikir…")
                val n = minOf(prefs.count, ms.size)
                val ms0 = prefs.seconds * 1000L
                say("Cari mat cepat…")
                val mate = Engine.findMate(pos, ms, 5, minOf(1200L, ms0 / 3))
                val ms1 = if (mate != null) ms0 / 2 else ms0
                val sf = Stockfish.search(applicationInfo.nativeLibraryDir + "/libstockfish.so", pos, ms, ms1, n)
                val base = sf ?: Engine.search(pos, ms, ms1, n)
                val res = if (mate == null) base
                    else listOf(mate) + base.filter { it.m.f != mate.m.f || it.m.t != mate.m.t }.take(n - 1)
                val engineName = if (sf != null) "Stockfish" else "Engine bawaan (${Stockfish.error})"
                val arr = res.mapIndexed { k, r -> Arrow(r.m.f, r.m.t, prefs.color(k), Score.label(r.score)) }
                lastArrows = arr; lastBoard = String(b)
                // gambar dengan sisi yang SAMA persis dengan yang dipakai membaca papan (jangan baca prefs lagi di sini)
                main.post { arrows.setBoard(prefs.bx, prefs.by, prefs.bs, white, prefs.width * dens); arrows.setArrows(arr) }
                outcome = 1
                var note = engineName + " · kedalaman " + (res.firstOrNull()?.depth ?: 0)
                if (res.isNotEmpty() && Score.isMate(res[0].score)) note = "MAT TERCEPAT: ikuti panah 1\n" + note
                note += "\nKamu: " + (if (white) "Putih ♔ (bawah)" else "Hitam ♚ (bawah)")
                if (tr.guessed) note += "\nGiliran ditebak (sorotan langkah terakhir tidak terlihat)"
                showResults(res, b, note, fen)
            } catch (e: Throwable) { say("Gagal (${e.javaClass.simpleName}): ${e.message}") } finally { busy = false; loading(false) }
        }.start()
    }

    private fun fenOf(b: CharArray): String {
        val sb = StringBuilder()
        for (r in 0 until 8) {
            var e = 0
            for (f in 0 until 8) {
                val c = b[r * 8 + f]
                if (c == '.') e++ else { if (e > 0) { sb.append(e); e = 0 }; sb.append(c) }
            }
            if (e > 0) sb.append(e)
            if (r < 7) sb.append('/')
        }
        return sb.toString()
    }

    private fun sq(i: Int) = "abcdefgh"[i and 7].toString() + (8 - (i shr 3))

    private fun paintAutoBtn() {
        if (!::autoBtn.isInitialized) return
        autoBtn.text = if (autoMode) "⏺  Mode Main: ON  (panah otomatis)" else "▶  Mode Main: OFF  (ketuk untuk nyalakan)"
        (autoBtn.background as GradientDrawable).setColor(if (autoMode) 0xFF23875A.toInt() else 0xFF2A3F36.toInt())
    }

    /** Petunjuk "langkah berikutnya" dan penanda kemajuan di menu. Panggil dari thread utama. */
    private fun refreshGuide() {
        if (!::guide.isInitialized) return
        val boardOk = prefs.bs > 0f; val learned = board.ready
        val names = arrayOf("Papan", "Belajar", "Main")
        val done = booleanArrayOf(boardOk, learned, autoMode)
        stepChips.forEachIndexed { i, c ->
            c.text = (if (done[i]) "✓ " else "${i + 1} ") + names[i]
            (c.background as GradientDrawable).setColor(if (done[i]) 0xFF23875A.toInt() else 0xFF2A3F36.toInt())
        }
        guide.text = when {
            !boardOk -> "Langkah 1: buka aplikasi catur, lalu tekan Papan untuk menandai papannya."
            !learned -> "Langkah 2: buka posisi awal (belum ada langkah), lalu tekan Belajar."
            autoMode -> "Mode Main aktif. Panah muncul sendiri saat giliranmu."
            else -> "Siap! Tekan Saran saat giliranmu, atau nyalakan Mode Main."
        }
    }

    /** Mode Main: layar dipantau, begitu papan berubah (lawan jalan) panah muncul sendiri di giliranmu. */
    private fun setAuto(on: Boolean) {
        if (on) {
            if (prefs.bs <= 0f) { say("Atur papan dulu (tombol Papan)"); return }
            if (!board.ready) { say("Belum belajar bidak. Tekan Belajar di posisi awal dulu."); return }
        }
        autoMode = on
        watcher?.interrupt(); watcher = null
        lastBoard = ""; lastArrows = emptyList()
        paintAutoBtn(); refreshGuide()
        if (on) {
            startWatcher()
            say("Mode Main aktif. Panah muncul sendiri tiap giliranmu. Tekan lagi untuk mematikan.")
            if (prefs.autoClose) main.postDelayed({ setOpen(false) }, 1200)
        } else say("Mode Main mati")
    }

    /** Tanda tangan papan: kecerahan 4x4 titik per kotak, dibaca langsung dari frame terakhir (murah, tanpa menyembunyikan panah). */
    private fun signature(): FloatArray? {
        if (prefs.bs <= 0f) return null
        synchronized(lock) {
            val img = last ?: return null
            val p = img.planes[0]
            val buf = p.buffer
            val out = FloatArray(64 * 16)
            val sq = prefs.bs / 8
            var k = 0
            for (i in 0 until 64) for (gy in 0..3) for (gx in 0..3) {
                val x = (prefs.bx + (i and 7) * sq + sq * (0.15f + 0.7f * (gx + 0.5f) / 4)).toInt().coerceIn(0, img.width - 1)
                val y = (prefs.by + (i shr 3) * sq + sq * (0.15f + 0.7f * (gy + 0.5f) / 4)).toInt().coerceIn(0, img.height - 1)
                val o = y * p.rowStride + x * p.pixelStride
                val r = buf.get(o).toInt() and 255; val g = buf.get(o + 1).toInt() and 255; val bl = buf.get(o + 2).toInt() and 255
                out[k++] = 0.299f * r + 0.587f * g + 0.114f * bl
            }
            return out
        }
    }

    /** Kotak papan yang tertimpa ikon/menu (perubahan di situ bukan langkah catur, jadi diabaikan watcher). */
    private fun uiMask(): BooleanArray {
        val m = BooleanArray(64)
        if (prefs.bs <= 0f) return m
        val sq = prefs.bs / 8
        fun mark(x: Int, y: Int, w: Int, h: Int) {
            for (i in 0 until 64) {
                val l = prefs.bx + (i and 7) * sq; val t = prefs.by + (i shr 3) * sq
                if (l < x + w && l + sq > x && t < y + h && t + sq > y) m[i] = true
            }
        }
        mark(bubbleLp.x, bubbleLp.y, bubbleLp.width, bubbleLp.height)
        if (open) mark(panelLp.x, panelLp.y, panelLp.width, maxOf(panel.height, dp(200)))
        return m
    }

    /** Jumlah kotak yang tampilannya berubah nyata (satu kotak berubah = sorotan/ketukan, bukan langkah). */
    private fun changedSquares(a: FloatArray, b: FloatArray, mask: BooleanArray): Int {
        var n = 0
        for (i in 0 until 64) {
            if (mask[i]) continue
            var d = 0
            for (j in 0 until 16) if (Math.abs(a[i * 16 + j] - b[i * 16 + j]) > 30f) d++
            if (d >= 3) n++
        }
        return n
    }

    private fun startWatcher() {
        val t = Thread {
            try {
                var base: FloatArray? = null
                while (autoMode) {
                    Thread.sleep(400)
                    if (busy || cropRoot != null) { base = null; continue }
                    val cur = signature() ?: continue
                    val b0 = base
                    if (b0 == null) { base = cur; continue }
                    val mask = uiMask()
                    if (changedSquares(b0, cur, mask) < 2) continue
                    // papan berubah: tunggu sampai gambar diam (animasi langkah selesai), baru analisis
                    var prev = cur; var still = 0; var tries = 0
                    while (still < 2 && tries < 20 && autoMode) {
                        Thread.sleep(300)
                        val n = signature() ?: break
                        if (changedSquares(prev, n, mask) == 0) still++ else still = 0
                        prev = n; tries++
                    }
                    if (!autoMode) break
                    analyze(true)
                    Thread.sleep(300)
                    while (busy && autoMode) Thread.sleep(150)
                    if (!autoMode) break
                    if (outcome == 1) {
                        // panah tampil: tunggu animasinya selesai (0,75 dtk), baru jadikan pembanding (panah ikut di dalamnya)
                        Thread.sleep(850)
                        base = signature()
                    } else {
                        // menunggu lawan / gagal baca: pembanding = frame bersih SAAT papan dibaca. Kalau lawan sudah jalan
                        // selagi kita membaca (bot cepat), perbedaannya langsung terdeteksi, tidak lagi terlewat.
                        base = sigAtRead
                    }
                }
            } catch (_: InterruptedException) {}
        }
        t.isDaemon = true
        watcher = t
        t.start()
    }

    override fun onDestroy() {
        autoMode = false; watcher?.interrupt()
        try { wm.removeView(arrows) } catch (_: Exception) {}
        try { cropRoot?.let { wm.removeView(it) } } catch (_: Exception) {}
        try { wm.removeView(panel) } catch (_: Exception) {}
        try { wm.removeView(bubble) } catch (_: Exception) {}
        Thread { Stockfish.close() }.start()
        synchronized(lock) { last?.close(); last = null }
        vd?.release(); reader?.close(); proj?.stop(); capThread?.quitSafely()
        super.onDestroy()
    }
}
