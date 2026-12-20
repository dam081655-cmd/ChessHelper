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
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.Image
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
    private val sideChips = ArrayList<IconLabel>()
    private val stepChips = ArrayList<IconLabel>()
    private lateinit var guide: TextView
    private lateinit var autoBtn: IconLabel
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
    /** "Sibuk" otomatis kedaluwarsa 45 detik, jadi tidak bisa macet selamanya (dulu 15 detik: analisis panjang bisa tumpang tindih dan panah lama menimpa yang baru). */
    private var busy: Boolean
        get() = busyAt != 0L && System.currentTimeMillis() - busyAt < 45000
        set(v) { busyAt = if (v) System.currentTimeMillis() else 0L }
    private var started = false
    /** Cuplikan papan BERSIH (tanpa panah/menu) saat terakhir dibaca; dipakai watcher sebagai pembanding supaya langkah lawan yang cepat tidak terlewat. */
    @Volatile private var sigAtRead: FloatArray? = null
    /** 1 = panah saran tampil di analisis terakhir, 0 = tidak (menunggu lawan / gagal baca). */
    @Volatile private var outcome = 0
    private var flipVotes = 0
    /** Nomor "generasi" papan: naik tiap papan berubah atau analisis baru mulai. Hasil analisis lama tidak boleh menimpa panah baru. */
    @Volatile private var gen = 0
    @Volatile private var ponderGen = 0
    private val gameLog = GameLog()
    private val judgeExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var lastBoxes: List<MoveBox> = emptyList()
    private var reviewRoot: View? = null
    @Volatile private var reviewCancel = false

    private val cDark = 0xFF2A3F36.toInt()
    private val cAccent = 0xFF52E08A.toInt()
    private val cSoft = 0xFF1B2B25.toInt()
    private val cGreen = 0xFF23875A.toInt()
    private val cInk = 0xFF0C1712.toInt()
    private val cMuted = 0xFF93A79D.toInt()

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
        // panaskan Stockfish di latar, supaya saran pertama tidak menunggu engine menyala
        Thread {
            try {
                val st = Pos(PositionTracker.START.toCharArray(), true, "KQkq", -1)
                Stockfish.search(applicationInfo.nativeLibraryDir + "/libstockfish.so", st, Engine.legal(st), 30L, 1)
            } catch (_: Throwable) {}
        }.apply { isDaemon = true }.start()
        // papan sudah ditandai dan bidak sudah dipelajari: langsung nyalakan Mode Main supaya panah muncul sendiri
        if (prefs.autoPlay && prefs.bs > 0f && board.ready) setAuto(true)
        return START_NOT_STICKY
    }

    private fun ovType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun box(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = r * dens }
    private fun text(t: String, size: Float, color: Int): TextView = TextView(this).apply { text = t; textSize = size; setTextColor(color) }
    /** Tombol dengan ikon yang digambar kode (tanpa emoji). */
    private fun btn(kind: Ic, t: String, bg: Int, fg: Int, size: Float = 13f, click: () -> Unit) = IconLabel(this, kind, t, size, fg).apply {
        background = box(bg, 12)
        setPadding(dp(8), dp(10), dp(8), dp(10)); setOnClickListener { click() }; pressable()
    }
    private fun iconBtn(kind: Ic, click: () -> Unit) = IconView(this, kind, Color.WHITE).apply {
        setPadding(dp(8), dp(8), dp(8), dp(8)); setOnClickListener { click() }; pressable()
    }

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

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(0xF2101A16.toInt(), 20).apply { setStroke(dp(1), cDark) }
            setPadding(dp(14), dp(8), dp(14), dp(14))
        }

        // kotak bantuan (tombol ?)
        val helpBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = box(cSoft, 12); setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        helpBox.addView(text("Cara pakai", 13f, cAccent).apply { typeface = Typeface.DEFAULT_BOLD })
        helpBox.addView(text(
            "1. Buka aplikasi catur, tekan Papan lalu Cari otomatis, cek garisnya, Simpan.\n" +
            "2. Di posisi awal (belum ada langkah) tekan Belajar. Cukup sekali. Game sudah jalan dan belum pernah belajar? Tekan Belajar manual, ketuk bidak lalu pilih jenisnya.\n" +
            "3. Mode Main menyala sendiri: panah langsung muncul tiap giliranmu. Panah 1 = langkah terbaik, angka = peluang menang.\n" +
            "4. Mau manual? Matikan Mode Main lalu tekan Saran saat giliranmu.\n" +
            "5. Promosi pion: pilih bidaknya dulu, baru tekan Saran.\n" +
            "6. Panah terbalik? Buka Pengaturan, pilih Putih atau Hitam manual.",
            12f, 0xFFD5E0DA.toInt()
        ).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.15f) })

        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(6)) }
        head.addView(IconView(this, Ic.KNIGHT, cAccent), LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) })
        head.addView(text("Chess Helper", 14f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(iconBtn(Ic.HELP) {
            helpBox.visibility = if (helpBox.visibility == View.GONE) View.VISIBLE else View.GONE
            panel.post { placePanel() }
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        head.addView(iconBtn(Ic.MINUS) { setOpen(false) }, LinearLayout.LayoutParams(dp(36), dp(36)))
        head.addView(iconBtn(Ic.CLOSE) { stopSelf() }, LinearLayout.LayoutParams(dp(36), dp(36)))
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // petunjuk langkah berikutnya + 3 penanda kemajuan
        guide = text("", 12f, cAccent).apply {
            typeface = Typeface.DEFAULT_BOLD; background = box(cSoft, 10); setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val steps = LinearLayout(this)
        for (n in 0..2) {
            val c = IconLabel(this, Ic.NONE, "", 11f, Color.WHITE, 14).apply {
                background = box(cDark, 10); setPadding(dp(4), dp(6), dp(4), dp(6))
            }
            stepChips.add(c)
            steps.addView(c, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        }

        val saran = btn(Ic.TARGET, "Saran langkah terbaik", cAccent, cInk, 16f) { analyze() }.apply { setPadding(0, dp(14), 0, dp(14)) }
        autoBtn = btn(Ic.PLAY, "", cDark, Color.WHITE) { setAuto(!autoMode) }
        val row = LinearLayout(this)
        fun add(v: View) = row.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        add(btn(Ic.BOARD, "Papan", cDark, Color.WHITE) { calibrate() })
        add(btn(Ic.LEARN, "Belajar", cDark, Color.WHITE) { learn() })
        add(btn(Ic.ERASE, "Hapus", cDark, Color.WHITE) { arrows.clearAll(); results.removeAllViews(); lastArrows = emptyList(); lastBoxes = emptyList(); lastBoard = "" })
        val reviewBtn = btn(Ic.BOOK, "Review game", cDark, Color.WHITE) { showReview() }
        val manualBtn = btn(Ic.LEARN, "Belajar manual (di tengah game)", cDark, Color.WHITE) { learnManual() }

        status = text("Ketuk ikon tanda tanya kalau bingung cara pakainya", 12f, 0xFFB7C7BE.toInt()).apply { setPadding(0, dp(9), 0, 0) }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true; visibility = View.INVISIBLE
            indeterminateTintList = ColorStateList.valueOf(cAccent)
        }

        // pengaturan (dilipat supaya menu tidak penuh)
        val settings = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val settingsScroll = android.widget.ScrollView(this).apply { visibility = View.GONE; addView(settings) }
        settings.addView(text("Kamu main sebagai", 12f, cMuted).apply { setPadding(0, dp(8), 0, dp(4)) })
        val seg = LinearLayout(this)
        for (i in 0..2) {
            val chip = btn(Ic.NONE, "", cDark, Color.WHITE, 12f) {
                if (!busy) { prefs.mode = i; arrows.clearArrows(); applyBoard() }
            }
            chip.setPadding(dp(4), dp(8), dp(4), dp(8))
            sideChips.add(chip)
            seg.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        }
        settings.addView(seg)
        val cntBtn = btn(Ic.NONE, "", cDark, Color.WHITE, 12f) {}
        fun paintCnt() {
            cntBtn.set(Ic.NONE, when (prefs.count) { 1 -> "Panah: 1 (terbaik saja)"; 2 -> "Panah: 2 (terbaik + alternatif)"; else -> "Panah: 3 (semua alternatif)" }, Color.WHITE)
        }
        paintCnt()
        cntBtn.setOnClickListener {
            if (!busy) {
                prefs.count = prefs.count % 3 + 1
                lastArrows = emptyList(); lastBoard = ""
                arrows.clearArrows(); paintCnt()
            }
        }
        cntBtn.setPadding(0, dp(8), 0, dp(8))
        settings.addView(cntBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val auto = btn(Ic.NONE, "", cDark, Color.WHITE, 12f) {}
        fun paintAuto() { auto.set(Ic.NONE, "Tutup menu otomatis setelah saran: " + (if (prefs.autoClose) "ON" else "OFF"), Color.WHITE) }
        paintAuto()
        auto.setOnClickListener { prefs.autoClose = !prefs.autoClose; paintAuto() }
        auto.setPadding(0, dp(8), 0, dp(8))
        settings.addView(auto, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val playBtn = btn(Ic.NONE, "", cDark, Color.WHITE, 12f) {}
        fun paintPlay() { playBtn.set(Ic.NONE, "Mode Main otomatis saat mulai: " + (if (prefs.autoPlay) "ON" else "OFF"), Color.WHITE) }
        paintPlay()
        playBtn.setOnClickListener { prefs.autoPlay = !prefs.autoPlay; paintPlay() }
        playBtn.setPadding(0, dp(8), 0, dp(8))
        settings.addView(playBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        val mateBtn = btn(Ic.CROWN, "", cDark, Color.WHITE, 12f) {}
        fun paintMate() { mateBtn.set(Ic.CROWN, "Fast Checkmate: " + (if (prefs.fastMate) "ON" else "OFF"), Color.WHITE) }
        paintMate()
        mateBtn.setOnClickListener {
            prefs.fastMate = !prefs.fastMate
            lastArrows = emptyList(); lastBoard = ""          // saran lama dibuang supaya hasil berikutnya memakai pengaturan baru
            arrows.clearArrows(); paintMate()
            say(if (prefs.fastMate) "Fast Checkmate ON: mat paksa dicari lebih dulu, mat yang ketemu selalu menang atas langkah lain." else "Fast Checkmate OFF.")
        }
        mateBtn.setPadding(0, dp(8), 0, dp(8))
        settings.addView(mateBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        val drawBtn = btn(Ic.REPEAT, "", cDark, Color.WHITE, 12f) {}
        fun paintDraw() { drawBtn.set(Ic.REPEAT, "Avoid draws: " + (if (prefs.avoidDraws) "ON" else "OFF"), Color.WHITE) }
        paintDraw()
        drawBtn.setOnClickListener { prefs.avoidDraws = !prefs.avoidDraws; lastArrows = emptyList(); lastBoard = ""; arrows.clearArrows(); paintDraw() }
        drawBtn.setPadding(0, dp(8), 0, dp(8))
        settings.addView(drawBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val eloBtn = btn(Ic.GAUGE, "", cDark, Color.WHITE, 12f) {}
        val eloSteps = intArrayOf(0, 400, 800, 1200, 1600, 2000, 2400)
        fun paintElo() { eloBtn.set(Ic.GAUGE, "Type your elo: " + (if (prefs.elo == 0) "OFF (kekuatan penuh)" else prefs.elo.toString()), Color.WHITE) }
        paintElo()
        eloBtn.setOnClickListener {
            val i = eloSteps.indexOf(prefs.elo)
            prefs.elo = eloSteps[(i + 1) % eloSteps.size]
            lastArrows = emptyList(); lastBoard = ""; arrows.clearArrows(); paintElo()
        }
        eloBtn.setPadding(0, dp(8), 0, dp(8))
        settings.addView(eloBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val ecoBtn = btn(Ic.LEAF, "", cDark, Color.WHITE, 12f) {}
        fun paintEco() { ecoBtn.set(Ic.LEAF, "Eco mode (lebih dingin): " + (if (prefs.eco) "ON" else "OFF"), Color.WHITE) }
        paintEco()
        ecoBtn.setOnClickListener { prefs.eco = !prefs.eco; paintEco() }
        ecoBtn.setPadding(0, dp(8), 0, dp(8))
        settings.addView(ecoBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        fun toggle(kind: Ic, name: String, get: () -> Boolean, set: (Boolean) -> Unit, after: () -> Unit = {}) {
            val b = btn(kind, "", cDark, Color.WHITE, 12f) {}
            fun paintT() { b.set(kind, name + ": " + (if (get()) "ON" else "OFF"), Color.WHITE) }
            paintT()
            b.setOnClickListener { set(!get()); paintT(); after() }
            b.setPadding(0, dp(8), 0, dp(8))
            settings.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        toggle(Ic.STAR, "Ikon penilaian langkah", { prefs.icons }, { prefs.icons = it }) { if (!prefs.icons) arrows.setBadge(null) }
        toggle(Ic.BELL, "Peringatan lawan salah langkah", { prefs.oppAlert }, { prefs.oppAlert = it })
        toggle(Ic.REPEAT, "Prediksi lawan (siapkan jawaban)", { prefs.ponder }, { prefs.ponder = it }) { ponderGen++; PonderCache.clear() }
        toggle(Ic.GAUGE, "Eval dan garis terbaik", { prefs.showLine }, { prefs.showLine = it })
        toggle(Ic.TARGET, "Kotak Best / Mid / Worst", { prefs.boxes }, { prefs.boxes = it }) { arrows.setBoxes(emptyList()); lastBoxes = emptyList(); say("Berlaku mulai analisis berikutnya. Semua langkah dinilai, jadi sedikit lebih lama.") }
        toggle(Ic.SPARK, "Brilliant ideas (cari pengorbanan)", { prefs.brilliant }, { prefs.brilliant = it }) { say("Berlaku mulai analisis berikutnya. Semua langkah diperiksa, jadi sedikit lebih lama.") }

        val chev = IconView(this, Ic.CHEV_DOWN, cMuted)
        val settingsToggle = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(4)) }
        settingsToggle.addView(IconLabel(this, Ic.GEAR, "Pengaturan", 12f, cMuted, 16, false), LinearLayout.LayoutParams(-2, -2))
        settingsToggle.addView(chev, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(4) })
        settingsToggle.setOnClickListener {
            val show = settingsScroll.visibility == View.GONE
            settingsScroll.visibility = if (show) View.VISIBLE else View.GONE
            chev.set(if (show) Ic.CHEV_UP else Ic.CHEV_DOWN, cMuted)
            panel.post { placePanel() }
        }

        showSide()
        paintAutoBtn()
        val vsBtn = btn(Ic.NONE, "", cDark, Color.WHITE, 13f) {}
        fun paintVs() { vsBtn.set(Ic.NONE, if (prefs.vsMode == 0) "Lawan: Teman (saran penuh)" else "Lawan: Orang lain (tanpa saran langkah)", Color.WHITE) }
        paintVs()
        vsBtn.setOnClickListener {
            if (!busy) {
                prefs.vsMode = 1 - prefs.vsMode
                if (prefs.vsMode == 1 && autoMode) setAuto(false)
                arrows.clearAll(); results.removeAllViews(); lastArrows = emptyList(); lastBoxes = emptyList(); lastBoard = ""
                paintVs(); refreshGuide()
            }
        }
        body.addView(helpBox, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        body.addView(guide)
        body.addView(steps, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(vsBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        body.addView(saran, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(autoBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(manualBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(reviewBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(bar, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(6) })
        body.addView(results)
        body.addView(status)
        body.addView(settingsToggle)
        body.addView(settingsScroll, LinearLayout.LayoutParams(-1, minOf(dp(280), (sh * 0.4f).toInt())))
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
        val kinds = arrayOf(Ic.AUTO, Ic.DOT_W, Ic.DOT_B)
        val names = arrayOf(if (prefs.white) "Auto (P)" else "Auto (H)", "Putih", "Hitam")
        sideChips.forEachIndexed { i, v ->
            val on = i == prefs.mode
            val fg = if (on) cInk else Color.WHITE
            v.set(kinds[i], names[i], fg)
            (v.background as GradientDrawable).setColor(if (on) cAccent else cDark)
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

    /** Teks langkah: "e2 → e4", rokade "O-O", promosi "e7 → e8=Q". Jenis bidak ditampilkan lewat lencana. */
    private fun moveBody(b: CharArray, m: Move): String {
        val pc = b[m.f]
        val castle = pc.lowercaseChar() == 'k' && Math.abs((m.t and 7) - (m.f and 7)) == 2
        return if (castle) (if ((m.t and 7) > 4) "O-O" else "O-O-O")
            else sq(m.f) + " - " + sq(m.t) + (if (m.pr != ' ') "=" + m.pr.uppercaseChar() else "")
    }

    /** Lencana bulat berisi huruf bidak (K Q R B N P), putih untuk bidak putih dan hitam untuk bidak hitam. */
    private fun badge(pc: Char, ring: Int): TextView = TextView(this).apply {
        val whitePiece = pc.isUpperCase()
        text = if (pc == '.') "" else pc.uppercaseChar().toString()
        textSize = 11f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (whitePiece) 0xFF101010.toInt() else 0xFFF2F2F2.toInt())
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (whitePiece) 0xFFF2F2F2.toInt() else 0xFF101010.toInt())
            setStroke(dp(2), ring)
        }
    }

    /** Hasil saran sebagai baris: lencana bidak, langkah, skor, dan bar peluang menang. */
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
                head.addView(badge(b[r.m.f], col), LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) })
                head.addView(TextView(this).apply {
                    text = moveBody(b, r.m); textSize = if (k == 0) 17f else 14f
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
        fun tool(kind: Ic, t: String, bg: Int, into: LinearLayout = tools, click: () -> Unit) = into.addView(IconLabel(this, kind, t, 15f, Color.WHITE, 20).apply {
            background = GradientDrawable().apply { setColor(bg); cornerRadius = 12 * dens }
            setPadding(0, dp(13), 0, dp(13)); setOnClickListener { click() }; pressable()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        val zoomRow = LinearLayout(this)
        tool(Ic.MINUS, "", cDark, zoomRow) { crop.zoom(crop.ss - 2 * dens) }
        tool(Ic.PLUS, "", cDark, zoomRow) { crop.zoom(crop.ss + 2 * dens) }
        tool(Ic.CLOSE, "Batal", cDark) { close() }
        tool(Ic.CHECK, "Simpan", cGreen) {
            prefs.bx = crop.sx; prefs.by = crop.sy; prefs.bs = crop.ss
            tracker.reset(); gameLog.clear(); PonderCache.clear(); EvalCache.clear(); invalidateOverlays(); applyBoard(); close(); refreshGuide(); say("Papan tersimpan. Sekarang tekan Belajar di posisi awal")
        }
        tool(Ic.ARR_L, "", cDark, nudge) { crop.sx -= 1f * maxOf(1f, dens); crop.invalidate() }
        tool(Ic.ARR_U, "", cDark, nudge) { crop.sy -= 1f * maxOf(1f, dens); crop.invalidate() }
        tool(Ic.ARR_D, "", cDark, nudge) { crop.sy += 1f * maxOf(1f, dens); crop.invalidate() }
        tool(Ic.ARR_R, "", cDark, nudge) { crop.sx += 1f * maxOf(1f, dens); crop.invalidate() }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val auto = LinearLayout(this)
        tool(Ic.SEARCH, "Cari otomatis", cGreen, auto) { findBoard(root, crop) }
        fun gp() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        val fine = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        fine.addView(zoomRow, gp())
        fine.addView(nudge, gp())
        val fineBtn = IconLabel(this, Ic.NONE, "Atur halus", 15f, Color.WHITE, 20).apply {
            background = box(cDark, 12); setPadding(0, dp(13), 0, dp(13)); pressable()
        }
        fineBtn.setOnClickListener {
            val show = fine.visibility == View.GONE
            fine.visibility = if (show) View.VISIBLE else View.GONE
            fineBtn.set(Ic.NONE, if (show) "Tutup atur halus" else "Atur halus", Color.WHITE)
        }
        auto.addView(fineBtn, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(auto, LinearLayout.LayoutParams(-1, -2))
        controls.addView(fine, gp())
        controls.addView(tools, gp())
        val tip = text("Tekan Cari otomatis, cek kotak hijaunya pas di papan, lalu Simpan. Mau geser manual: seret kotaknya, tarik pojoknya, atau cubit.", 13f, Color.WHITE).apply {
            background = box(0xCC000000.toInt(), 10); setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        root.addView(tip, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(12), dp(40), dp(12), 0) })
        root.addView(controls, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            val m = dp(12); setMargins(m, m, m, dp(32))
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
        // belum pernah atur papan: langsung dicari otomatis, tinggal Simpan
        if (prefs.bs <= 0f) root.post { findBoard(root, crop) }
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
            arrows.suppressed = true   // ikon penilaian juga disembunyikan selama layar dibaca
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
            arrows.suppressed = false
            bubble.animate().cancel(); panel.animate().cancel()
            bubble.alpha = 1f; bubble.scaleX = 1f; bubble.scaleY = 1f
            panel.alpha = 1f; panel.scaleX = 1f; panel.scaleY = 1f
        }
    }

    /** Bagian ikon/menu yang menimpa papan (koordinat layar, sudah dipotong ke area papan). */
    private fun uiOverBoard(): List<Rect> {
        val out = ArrayList<Rect>()
        if (prefs.bs <= 0f) return out
        val boardR = Rect(prefs.bx.toInt(), prefs.by.toInt(), (prefs.bx + prefs.bs).toInt(), (prefs.by + prefs.bs).toInt())
        fun add(x: Int, y: Int, w: Int, h: Int) { val r = Rect(x, y, x + w, y + h); if (r.intersect(boardR)) out.add(r) }
        if (hitsBoard(bubbleLp.x, bubbleLp.y, bubbleLp.width, bubbleLp.height)) add(bubbleLp.x, bubbleLp.y, bubbleLp.width, bubbleLp.height)
        val ph = maxOf(panel.height, dp(200))
        if (open && hitsBoard(panelLp.x, panelLp.y, panelLp.width, ph)) add(panelLp.x, panelLp.y, panelLp.width, ph)
        return out
    }

    /** Kecerahan 6x6 titik di tiap area, dibaca dari frame terakhir. Dipakai untuk memastikan menu benar-benar sudah hilang dari tangkapan layar. */
    private fun lumGrid(rs: List<Rect>): FloatArray? {
        synchronized(lock) {
            val img = last ?: return null
            val p = img.planes[0]; val buf = p.buffer
            val out = FloatArray(rs.size * 36); var k = 0
            for (r in rs) for (gy in 0..5) for (gx in 0..5) {
                val x = (r.left + (r.width() - 1) * (gx + 0.5f) / 6f).toInt().coerceIn(0, img.width - 1)
                val y = (r.top + (r.height() - 1) * (gy + 0.5f) / 6f).toInt().coerceIn(0, img.height - 1)
                val o = y * p.rowStride + x * p.pixelStride
                out[k++] = 0.299f * (buf.get(o).toInt() and 255) + 0.587f * (buf.get(o + 1).toInt() and 255) + 0.114f * (buf.get(o + 2).toInt() and 255)
            }
            return out
        }
    }

    private fun gridChanged(a: FloatArray, b: FloatArray?): Boolean {
        if (b == null || a.size != b.size) return false
        var n = 0
        for (i in a.indices) if (Math.abs(a[i] - b[i]) > 20f) n++
        return n >= maxOf(4, a.size / 4)
    }

    /**
     * Ambil frame layar paling baru tanpa panah/menu.
     * hold = true: ikon/menu TETAP disembunyikan setelah selesai (pemanggil wajib memanggil showUi()), jadi tidak kedip
     * berkali-kali saat membaca papan beberapa kali berturut-turut.
     * quick = true: layar sudah bersih dari grab sebelumnya, cukup ambil frame terakhir.
     * hidden = true: menu sudah disembunyikan dari pengambilan sebelumnya (ulang baca), jadi tinggal tunggu frame baru.
     * patience: tambahan waktu tunggu (ms) untuk HP yang lambat mengirim frame.
     *
     * Perbaikan: kalau menu menimpa papan, kita TUNGGU sampai area itu di tangkapan layar benar-benar berubah (menu sudah hilang).
     * Dulu cukup "tidak ada frame baru 0,45 detik", sehingga di HP yang lambat menu ikut terbaca sebagai bidak dan muncul
     * pesan "bacaan papan janggal".
     */
    private fun grab(hold: Boolean = false, quick: Boolean = false, patience: Long = 0L, hidden: Boolean = false): Bitmap? {
        var result: Bitmap? = null
        try {
            if (quick) Thread.sleep(80)
            else {
                val watch = if (hidden) emptyList() else uiOverBoard()
                val before = if (watch.isNotEmpty()) lumGrid(watch) else null
                // kalau tidak ada panah/menu di atas papan, frame terakhir sudah bersih: tidak perlu menunggu apa pun
                val needWait = hidden || before != null || arrows.shown
                if (!hidden) hideUi()
                if (needWait) {
                    // frame baru dikirim hanya kalau layar berubah: tunggu sampai ada.
                    val n0 = frames; val t0 = System.currentTimeMillis()
                    val limit = if (before != null) 2200L + patience else 900L + patience
                    while (true) {
                        val dt = System.currentTimeMillis() - t0
                        if (dt > limit) break
                        val seen = before == null || gridChanged(before, lumGrid(watch))
                        if (seen) {
                            if (frames >= n0 + 2) break
                            if (frames > n0 && dt > 120) break
                            if (frames == n0 && dt > 350 && before == null) break
                        }
                        Thread.sleep(20)
                    }
                    Thread.sleep(40)
                }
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
                    useDetected(w); tracker.reset(); gameLog.clear(); PonderCache.clear(); EvalCache.clear(); main.post { refreshGuide() }
                    board.save()?.let { getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tpl", it).apply() }
                    if (board.lastMode == "tengah") say("Kalibrasi ulang selesai (di tengah game, tidak perlu mulai dari awal). Bentuk bidak yang tersimpan tetap dipakai.")
                    else say("Selesai belajar dan tersimpan. Bisa dipakai di game mana pun (termasuk di tengah game) selama tema bidaknya sama.")
                    // langsung nyalakan Mode Main supaya panah muncul sendiri
                    if (prefs.autoPlay && prefs.vsMode == 0) main.post { if (!autoMode) setAuto(true) }
                }
            } catch (e: IllegalStateException) { say(e.message ?: "Belajar gagal")
            } catch (e: Throwable) { say("Gagal (${e.javaClass.simpleName}): ${e.message}") } finally { busy = false; loading(false) }
        }.start()
    }

    /** Belajar manual: bisa di TENGAH game. Layar dibekukan, pengguna menandai bidak, lalu BoardReader belajar bentuknya. */
    private fun learnManual() {
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (busy || cropRoot != null) { say("Masih memproses, tunggu sebentar"); return }
        busy = true; loading(true); say("Mengambil gambar papan…")
        Thread {
            val bmp = try { grab() } catch (e: Throwable) { null }
            busy = false
            main.post {
                loading(false)
                if (bmp == null) say("Belum ada gambar layar, coba lagi") else showLabelUi(bmp)
            }
        }.start()
    }

    private fun showLabelUi(bmp: Bitmap) {
        val names = mapOf('p' to "Pion", 'n' to "Kuda", 'b' to "Gajah", 'r' to "Benteng", 'q' to "Menteri", 'k' to "Raja")
        val lv = LabelView(this, bmp, prefs.bx, prefs.by, prefs.bs)
        val root = FrameLayout(this); root.addView(lv)
        val info = text("", 13f, Color.WHITE).apply {
            background = box(0xDD000000.toInt(), 10); setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        root.addView(info, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(12), dp(40), dp(12), 0) })
        fun refreshInfo() {
            val have = lv.labels.values.map { it.lowercaseChar() }.toSet()
            val need = "pnbrqk".filter { it !in have }.map { names[it]!! }
            val hasW = lv.labels.values.any { it.isUpperCase() }; val hasB = lv.labels.values.any { it.isLowerCase() }
            var t = "Ketuk kotak berisi bidak, lalu pilih bidaknya di bawah. Tandai satu contoh tiap jenis (putih atau hitam), minimal satu putih dan satu hitam."
            t += "\nDitandai: ${lv.labels.size}"
            if (need.isNotEmpty()) t += ". Belum ada: " + need.joinToString(", ")
            if (!hasW) t += ". Belum ada bidak putih"
            if (!hasB) t += ". Belum ada bidak hitam"
            if (need.isEmpty() && hasW && hasB) t += ". Cukup, tekan Selesai."
            info.text = t
        }
        lv.onChange = { refreshInfo() }
        refreshInfo()
        fun gp() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        fun pal(chars: String, glyphs: String, bg: Int, fg: Int): LinearLayout {
            val row = LinearLayout(this)
            for (k in chars.indices) {
                val ch = chars[k]
                row.addView(text(glyphs[k].toString(), 24f, fg).apply {
                    gravity = Gravity.CENTER; background = box(bg, 10); setPadding(0, dp(8), 0, dp(8))
                    setOnClickListener { if (lv.sel >= 0) { lv.labels[lv.sel] = ch; lv.sel = -1; lv.invalidate(); refreshInfo() } }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
            }
            return row
        }
        fun close() { wm.removeView(root); cropRoot = null; bubble.visibility = View.VISIBLE; panel.visibility = View.VISIBLE; placePanel() }
        fun fail(m: String) { main.post { Toast.makeText(this, m, Toast.LENGTH_LONG).show() } }
        fun finish() {
            if (busy) return
            if (lv.labels.isEmpty()) { fail("Tandai bidaknya dulu"); return }
            busy = true; loading(true)
            val snap = HashMap(lv.labels)
            Thread {
                try {
                    val w = board.learnManual(bmp, prefs.bx, prefs.by, prefs.bs, snap)
                    useDetected(w); tracker.reset(); gameLog.clear(); PonderCache.clear(); EvalCache.clear(); main.post { refreshGuide() }
                    board.save()?.let { getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tpl", it).apply() }
                    main.post { close() }
                    say("Belajar manual selesai dan tersimpan. Bisa langsung dipakai di tengah game.")
                    if (prefs.autoPlay && prefs.vsMode == 0) main.post { if (!autoMode) setAuto(true) }
                } catch (e: IllegalStateException) { fail(e.message ?: "Belajar manual gagal")
                } catch (e: Throwable) { fail("Gagal (${e.javaClass.simpleName}): ${e.message}") } finally { busy = false; loading(false) }
            }.start()
        }
        val actions = LinearLayout(this)
        fun act(kind: Ic, t: String, bg: Int, click: () -> Unit) = actions.addView(btn(kind, t, bg, Color.WHITE, 14f, click),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        act(Ic.CLOSE, "Batal", cDark) { close() }
        act(Ic.ERASE, "Hapus tanda", cDark) { if (lv.sel >= 0) { lv.labels.remove(lv.sel); lv.sel = -1; lv.invalidate(); refreshInfo() } }
        act(Ic.CHECK, "Selesai", cGreen) { finish() }
        val ctl = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ctl.addView(pal("KQRBNP", "\u2654\u2655\u2656\u2657\u2658\u2659", 0xFFE8E8E8.toInt(), cInk), gp())
        ctl.addView(pal("kqrbnp", "\u265A\u265B\u265C\u265D\u265E\u265F", 0xFF222222.toInt(), Color.WHITE), gp())
        ctl.addView(actions, gp())
        root.addView(ctl, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { val m = dp(12); setMargins(m, m, m, dp(32)) })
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

    private fun analyze(auto: Boolean = false) {
        if (prefs.vsMode == 1) { if (!auto) say("Mode Lawan: Orang lain. Saran langkah dimatikan supaya adil. Ikon penilaian dan Review game tetap bisa dipakai."); return }
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (!board.ready) { say("Belum belajar bidak. Tekan Belajar di posisi awal, atau Belajar manual kalau game sudah jalan."); return }
        if (busy) { say("Masih memproses, tunggu sebentar"); return }
        busy = true; loading(true); if (!auto) say("Membaca papan…")
        Thread {
            val myGen = ++gen
            ponderGen++
            try {
                outcome = 0; sigAtRead = null
                var cur: Bitmap? = null
                var b = CharArray(64) { '.' }
                var sc: BoardReader.Scan? = null
                var corrected = false
                var stable = false
                var white = prefs.white
                var bad: String? = null
                var dimmedNow = false
                try {
                    // Sampai 3 percobaan: kalau bacaan belum stabil atau janggal (mis. menu ikut tertangkap), ulang dengan waktu tunggu lebih lama.
                    // Ikon/menu disembunyikan SEKALI untuk seluruh pembacaan (tidak kedip tiap baca).
                    var attempt = 0
                    while (attempt < 3) {
                        val bmp = grab(hold = true, patience = attempt * 700L, hidden = attempt > 0)
                        if (bmp == null) { say("Belum ada gambar layar"); return@Thread }
                        cur = bmp
                        // layar redup (dialog, animasi take-back): bidak terbaca salah, jadi jangan dipercaya
                        if (board.dimmed(bmp, prefs.bx, prefs.by, prefs.bs)) {
                            dimmedNow = true; attempt++
                            if (attempt < 3) { Thread.sleep(400); continue }
                            break
                        }
                        dimmedNow = false
                        white = pickSide(board.detectOrient(bmp, prefs.bx, prefs.by, prefs.bs))
                        // Baca sampai DUA bacaan berturut-turut sama persis, supaya langkah yang masih beranimasi tidak terbaca setengah jalan.
                        val s0 = board.scan(bmp, prefs.bx, prefs.by, prefs.bs, white)
                        sc = s0; b = s0.b
                        stable = false; corrected = false
                        if (auto && Engine.sanity(b) == null) {
                            // mode otomatis: pemantau sudah memastikan layar diam dan bacaan masuk akal, jadi cukup satu kali baca
                            stable = true
                        } else {
                            for (t in 0 until 5) {
                                val bmp2 = grab(hold = true, quick = true) ?: break
                                val s2 = board.scan(bmp2, prefs.bx, prefs.by, prefs.bs, white)
                                val b2 = s2.b
                                cur = bmp2
                                if (b2.contentEquals(b)) { stable = true; sc = s2; break }
                                b = b2; sc = s2
                            }
                        }
                        sigAtRead = signature() // frame bersih terakhir = pembanding watcher
                        // Cocokkan dengan posisi sebelumnya: bidak yang sedang disentuh/diangkat (transparan) atau kotak
                        // yang disorot kadang salah terbaca; kalau bacaan hanya beda 1-4 kotak ragu-ragu dari
                        // posisi/langkah legal yang masuk akal, pakai yang masuk akal itu.
                        if (stable && sc != null) {
                            val fx = tracker.reconcile(b, sc!!)
                            if (fx.second) { b = fx.first; corrected = true }
                        }
                        bad = if (stable) Engine.sanity(b) else null
                        if (stable && bad == null) bad = tracker.follow(b)   // bacaan harus mengikuti game (1-2 langkah legal), kalau tidak = curiga salah baca
                        if (stable && bad == null) break
                        attempt++
                        if (attempt < 3) {
                            if (!auto) say("Bacaan kurang yakin, mengulang ($attempt/2)…")
                            Thread.sleep(250)
                        }
                    }
                } finally { showUi() }
                if (dimmedNow) {
                    say(if (auto) "Layar redup (dialog atau animasi di atas papan), menunggu…"
                        else "Layar redup: ada dialog atau lapisan di atas papan. Tutup dulu, lalu tekan Saran lagi. (Kalau tema papan baru diganti, tekan Belajar.)")
                    return@Thread
                }
                val shot = cur ?: return@Thread
                val fen = fenOf(b)
                if (!stable) { say("Papan masih bergerak (animasi / langkah belum selesai). Tunggu sebentar, lalu tekan Saran lagi.\nTerbaca: $fen"); return@Thread }
                if (bad != null) {
                    say(if (auto) "Papan belum terbaca jelas (menu promosi pion?), menunggu…\nTerbaca: $fen"
                        else "Bacaan papan janggal ($bad) setelah 3x coba. Kalau lagi promosi pion, pilih bidaknya dulu lalu tekan Saran lagi. Kalau bukan, tekan Belajar (bisa di tengah game, TIDAK perlu mulai dari awal) lalu Saran lagi. Kalau masih janggal, cek garis papan lewat tombol Papan.\nTerbaca: $fen")
                    return@Thread
                }
                // giliran, hak rokade, en passant: dari sorotan langkah terakhir + riwayat bacaan sebelumnya
                // mode otomatis: papan sama dengan yang terakhir dianalisis -> cukup tampilkan panah lama
                if (auto && String(b) == lastBoard && lastArrows.isNotEmpty()) {
                    val keep = lastArrows
                    val keepBoxes = lastBoxes
                    main.post { arrows.setBoard(prefs.bx, prefs.by, prefs.bs, white, prefs.width * dens); arrows.setArrows(keep, false); arrows.setBoxes(keepBoxes) }
                    outcome = 1
                    return@Thread
                }
                val hint = board.whiteToMove(shot, prefs.bx, prefs.by, prefs.bs, white, b)
                val tr = tracker.observe(b, white, hint)
                if (tr == null) { say("Posisi mustahil (kedua raja sedang skak), kemungkinan ada bidak salah baca. Tekan Saran lagi; kalau terus begitu, tekan Belajar (bisa di tengah game).\nTerbaca: $fen"); return@Thread }
                val pos = tr.pos
                val added = gameLog.record(pos)
                if (added.isNotEmpty()) judgeNew(white)
                if (pos.white != white) {
                    say(if (auto) "Menunggu lawan jalan…" else "Sekarang giliran lawan. Tunggu dia jalan dulu, lalu tekan Saran.\nTerbaca: $fen")
                    startPonder(pos)
                    return@Thread
                }
                val ms = Engine.legal(pos)
                if (ms.isEmpty()) { say("Tidak ada langkah legal (mat / pat).\nTerbaca: $fen"); return@Thread }
                val n = minOf(prefs.count, ms.size)
                val total = prefs.seconds * 1000L
                val libPath = applicationInfo.nativeLibraryDir + "/libstockfish.so"
                // Satu putaran berpikir selama t ms. Pair(hasil, true kalau pakai Stockfish)
                Stockfish.eco = prefs.eco || Cooling.hot(applicationContext)
                var drawNote = false
                // jumlah kandidat: elo butuh semua langkah dinilai, Avoid draws butuh beberapa cadangan
                val kk = candCount(ms.size)
                // Prediksi lawan: kalau jawaban untuk posisi ini sudah dihitung selagi menunggu, pakai langsung
                var cachedHit: List<Result>? = null
                var cachedLines: List<Line>? = null
                if (prefs.ponder && prefs.elo == 0) {
                    val pl = PonderCache.get(pos)?.mapNotNull { l -> ms.firstOrNull { it.f == l.m.f && it.t == l.m.t && it.pr == l.m.pr }?.let { m -> Line(m, l.score, l.depth, l.pv) } }
                    if (pl != null && pl.isNotEmpty() && pl.size >= minOf(kk, ms.size)) {
                        cachedLines = pl
                        cachedHit = pl.map { Result(it.m, it.score, it.depth) }
                    }
                }
                var infoUse: Stockfish.Info? = null
                fun thinkRaw(t: Long): Pair<List<Result>, Boolean> {
                    // Fast Checkmate (ditiru dari helper): pemecah mat lengkap jalan dulu, mat yang ketemu selalu menang
                    val fm = if (prefs.fastMate && prefs.elo == 0) MateSolver.find(pos, 4, 6, if (t <= 500L) 250L else minOf(1200L, t / 2)) else null
                    val hit = cachedHit
                    val sf = if (hit != null) hit else Stockfish.search(libPath, pos, ms, if (fm != null) minOf(t, 300L) else t, kk)
                    infoUse = if (hit != null) cachedLines?.firstOrNull()?.let { Stockfish.Info(it.pv, it.depth, 0L, 0L) } else Stockfish.lastInfo
                    if (sf != null) {
                        if (fm == null) return Pair(sf, true)
                        val rest = sf.filter { it.m.f != fm.m.f || it.m.t != fm.m.t || it.m.pr != fm.m.pr }.take(kk - 1)
                        return Pair(listOf(fm) + rest, true)
                    }
                    infoUse = null
                    val mate = fm ?: Engine.findMate(pos, ms, 5, minOf(1200L, t / 3))
                    val base = Engine.search(pos, ms, if (mate != null) t / 2 else t, kk)
                    val all = if (mate == null) base
                        else listOf(mate) + base.filter { it.m.f != mate.m.f || it.m.t != mate.m.t }.take(kk - 1)
                    return Pair(all, false)
                }
                fun think(t: Long): Pair<List<Result>, Boolean> {
                    val raw = thinkRaw(t)
                    var list = raw.first
                    drawNote = false
                    if (list.isNotEmpty()) {
                        if (prefs.elo > 0) list = Humanize.pick(list.sortedByDescending { it.score }, prefs.elo, String(b).hashCode().toLong() * 31 + prefs.elo)
                        else if (prefs.avoidDraws && !Score.isMate(list[0].score)) {
                            val r = DrawGuard.apply(pos, list, tracker); list = r.first; drawNote = r.second
                        }
                    }
                    return Pair(list.take(n), raw.second)
                }
                fun fmtNodes(x: Long): String = if (x >= 1_000_000L) String.format(java.util.Locale.US, "%.1f jt", x / 1_000_000.0) else "${x / 1000} rb"
                fun publish(res: List<Result>, sf: Boolean, play: Boolean) {
                    val arr = res.mapIndexed { k, r -> Arrow(r.m.f, r.m.t, prefs.color(k), Score.label(r.score)) }
                    lastArrows = arr; lastBoard = String(b); lastBoxes = emptyList()
                    // gambar dengan sisi yang SAMA persis dengan yang dipakai membaca papan (jangan baca prefs lagi di sini)
                    main.post { arrows.setBoard(prefs.bx, prefs.by, prefs.bs, white, prefs.width * dens); arrows.setArrows(arr, play) }
                    outcome = 1
                    val engineName = if (sf) "Stockfish" else "Engine bawaan (${Stockfish.error})"
                    var note = engineName + " · kedalaman " + (res.firstOrNull()?.depth ?: 0)
                    if (res.isNotEmpty() && Score.isMate(res[0].score)) note = "MAT TERCEPAT: ikuti panah 1\n" + note
                    if (prefs.fastMate && res.isNotEmpty() && Score.isMate(res[0].score)) note = "Fast Checkmate: mat paksa dalam ${Score.mateIn(res[0].score)} langkah (terbukti)\n" + note
                    // eval dan garis terbaik (dari Stockfish; hanya kalau panah 1 memang langkah pertama garis itu)
                    if (prefs.showLine && res.isNotEmpty()) {
                        note += "\nEval " + Score.evalText(res[0].score, pos.white)
                        val inf = if (sf) infoUse else null
                        if (inf != null) {
                            if (inf.nodes > 0) note += " · " + fmtNodes(inf.nodes) + " node"
                            if (inf.nps > 0) note += " · " + String.format(java.util.Locale.US, "%.1f", inf.nps / 1_000_000.0) + " jt/dtk"
                            if (inf.pv.size >= 2 && Judge.same(inf.pv[0], res[0].m)) note += "\nGaris terbaik: " + San.line(pos, inf.pv, 6)
                        }
                    }
                    note += "\nKamu: " + (if (white) "Putih (bawah)" else "Hitam (bawah)")
                    if (prefs.elo > 0) note += "\nElo ${prefs.elo}: langkah dipilih seperti pemain level itu (bisa sengaja kurang tepat)"
                    if (drawNote) note += "\nAvoid draws: langkah terbaik mengulang posisi / seri mati, diganti langkah lain yang hampir sama bagus"
                    if (Stockfish.eco) note += "\nEco/Cooling: Stockfish pakai thread lebih sedikit supaya HP tidak panas"
                    if (tr.guessed) note += "\nGiliran ditebak (sorotan langkah terakhir tidak terlihat)"
                    if (corrected) note += "\nBidak yang salah terbaca (mis. sedang disentuh) dikoreksi otomatis"
                    if (cachedHit != null) note += "\nJawaban sudah disiapkan sebelum lawan jalan (prediksi cocok)"
                    showResults(res, b, note, fen)
                }
                // Papan berubah selama engine berpikir (lawan jalan, kamu menekan Urung)? Hasilnya sudah basi: jangan digambar.
                fun staleNow(): Boolean {
                    if (myGen != gen || !autoModeOrIdle(auto)) return true
                    val a = sigAtRead; val c2 = signature()
                    return a != null && c2 != null && changedSquares(a, c2, uiMask()) >= 2
                }
                // Tahap 1: saran cepat (sekitar 0,4 detik) supaya panah langsung muncul seperti petunjuk Chess.com
                val quick = if (total <= 700L) total else 400L
                val first = think(quick)
                if (staleNow()) {
                    if (!auto) say("Papan berubah saat engine berpikir. Tekan Saran lagi.")
                    return@Thread
                }
                publish(first.first, first.second, true)
                // Tahap 2: lanjut berpikir sampai waktu yang diatur, lalu perhalus panahnya (tanpa animasi ulang)
                if (cachedHit == null && total - quick >= 300L) {
                    Thread.sleep(150)
                    val sig1 = signature()
                    val deep = think(total - quick)
                    val sig2 = signature()
                    // kalau papan sudah berubah (kamu sudah jalan, lawan jalan, Urung) buang panah lama dan biarkan pemantau membaca ulang.
                    // Dulu panah tahap 1 dibiarkan menempel dan pemantau menganggap papan baru sebagai "sama".
                    val moved = sig1 != null && sig2 != null && changedSquares(sig1, sig2, uiMask()) >= 2
                    if (moved || myGen != gen) { dropOverlays(); return@Thread }
                    if (autoModeOrIdle(auto)) publish(deep.first, deep.second, false)
                }
                // Tahap 3 (opsional): semua langkah dinilai untuk kotak Best/Mid/Worst dan pencarian Brilliant
                if ((prefs.boxes || prefs.brilliant) && ms.size >= 2 && !Stockfish.eco && java.io.File(libPath).exists()) fullScanStage(libPath, pos, ms, myGen, auto)
            } catch (e: Throwable) { say("Gagal (${e.javaClass.simpleName}): ${e.message}") } finally { busy = false; loading(false) }
        }.start()
    }

    private fun candCount(size: Int): Int {
        val n = minOf(prefs.count, size)
        return if (prefs.elo > 0) minOf(size, 40) else minOf(size, maxOf(n, if (prefs.avoidDraws) 5 else n))
    }

    private fun appendNote(t: String) { main.post { status.text = status.text.toString() + "\n" + t } }

    /** Buang semua gambar di papan dan paksa pemantau menganalisis ulang. */
    private fun dropOverlays() {
        outcome = 0; lastArrows = emptyList(); lastBoxes = emptyList(); lastBoard = ""
        main.post { arrows.clearAll() }
    }

    /** Papan berubah: panah, kotak, dan ikon lama dibuang SEKARANG, dan analisis yang masih jalan dianggap basi. */
    private fun invalidateOverlays() { gen++; dropOverlays() }

    /** Semua langkah dinilai sekali (MultiPV penuh): kotak Best/Mid/Worst dan pencarian Brilliant. */
    private fun fullScanStage(libPath: String, pos: Pos, ms: List<Move>, myGen: Int, auto: Boolean) {
        val sigA = signature()
        val r = Stockfish.analyse(libPath, pos, ms, (prefs.seconds * 1000L).coerceIn(800L, 2500L), minOf(ms.size, 40)) ?: return
        val sigB = signature()
        val moved = sigA != null && sigB != null && changedSquares(sigA, sigB, uiMask()) >= 2
        if (moved || myGen != gen) { dropOverlays(); return }
        if (!autoModeOrIdle(auto)) return
        val lines = r.lines.sortedByDescending { it.score }
        if (lines.size < 2) return
        if (prefs.boxes) {
            val topWin = Score.win(lines[0].score)
            fun mk(l: Line, col: Int): MoveBox {
                val w = Score.win(l.score)
                val lab = if (Score.isMate(l.score)) "Mat ${Score.mateIn(l.score)}" else "${Math.round(w)}%"
                return MoveBox(l.m.f, l.m.t, col, lab, "acc " + Math.round(Judge.acc(topWin - w)))
            }
            val picks = ArrayList<MoveBox>()
            picks.add(mk(lines.first(), 0xFF22A7FF.toInt()))
            if (lines.size >= 3) picks.add(mk(lines[lines.size / 2], 0xFFF5C518.toInt()))
            picks.add(mk(lines.last(), 0xFFFF4D5E.toInt()))
            lastBoxes = picks
            main.post { arrows.setBoxes(picks) }
        }
        if (prefs.brilliant) {
            val br = Brilliant.find(pos, lines)
            if (br.isEmpty()) appendNote("Brilliant: tidak ada langkah Brilliant di sini (${lines.size} langkah diperiksa)")
            else {
                val cy = 0xFF1BACA6.toInt()
                val bArrows = br.take(2).map { Arrow(it.m.f, it.m.t, cy, "Brilliant") }
                val rest = lastArrows.filter { a -> bArrows.none { it.f == a.f && it.t == a.t } }
                val comb = (bArrows + rest).take(3)
                lastArrows = comb
                main.post { arrows.setArrows(comb, true) }
                appendNote("Brilliant: " + br.take(2).joinToString(", ") { San.of(pos, it.m) } + " (pengorbanan sehat, tetap dalam 25 cp dari terbaik)")
            }
        }
    }

    /**
     * Prediksi lawan: selagi menunggu, tebak balasan lawan dan hitung jawabanmu lebih dulu.
     * Berhenti sendiri kalau saran panah butuh mesin, di Eco mode, atau kalau HP panas.
     */
    private fun startPonder(opp: Pos) {
        if (!prefs.ponder || prefs.eco || prefs.elo > 0) return
        if (Cooling.hot(applicationContext)) return
        val libPath = applicationInfo.nativeLibraryDir + "/libstockfish.so"
        if (!java.io.File(libPath).exists()) return
        val pg = ponderGen
        Thread {
            try {
                val oms = Engine.legal(opp)
                if (oms.isEmpty()) return@Thread
                val r = Stockfish.analyse(libPath, opp, oms, 500L, minOf(2, oms.size)) ?: return@Thread
                if (pg != ponderGen) return@Thread
                val guess = r.lines
                appendNote("Prediksi: lawan kemungkinan main " + San.of(opp, guess[0].m))
                for ((i, g) in guess.withIndex()) {
                    if (i > 0 && g.score < guess[0].score - 40) break      // tebakan kedua hanya kalau hampir sama kuat
                    if (pg != ponderGen) return@Thread
                    val pp = Engine.make(opp, g.m)
                    val pms = Engine.legal(pp)
                    if (pms.isEmpty()) continue
                    val rr = Stockfish.analyse(libPath, pp, pms, prefs.seconds * 1000L, candCount(pms.size)) ?: return@Thread
                    if (pg != ponderGen) return@Thread
                    PonderCache.put(pp, rr.lines)
                }
            } catch (_: Throwable) {}
        }.apply { isDaemon = true }.start()
    }

    /**
     * Nilai langkah yang baru terekam (ikon di papan, peringatan kalau lawan salah langkah). Jalan di thread latar,
     * mengalah pada saran panah, dan dilewati kalau HP panas atau Eco mode (dengan waktu lebih singkat).
     */
    private fun judgeNew(userWhite: Boolean) {
        if (!prefs.icons && !prefs.oppAlert) return
        val libPath = applicationInfo.nativeLibraryDir + "/libstockfish.so"
        if (!java.io.File(libPath).exists()) return
        val ps = gameLog.positions(); val mv = gameLog.moves()
        if (mv.isEmpty()) return
        val total = mv.size
        val fast = prefs.eco || Cooling.hot(applicationContext)
        judgeExec.execute {
            try {
                // dua langkah terakhir paling banyak (kalau dua langkah baru terbaca sekaligus)
                for (i in maxOf(0, total - 2) until total) {
                    fun ev(pp: Pos): PosEval? {
                        var tries = 0
                        while (tries++ < 25) {
                            if (gameLog.plies() < total) return null              // game sudah mundur (Urung)
                            val e = Judge.evaluate(libPath, pp, if (fast) 150L else 350L, 2)
                            if (e != null) return e
                            Thread.sleep(200)
                        }
                        return null
                    }
                    val e0 = ev(ps[i]) ?: return@execute
                    val e1 = ev(ps[i + 1]) ?: return@execute
                    val r = Judge.rate(e0, e1, ps[i], mv[i]) ?: continue
                    val last = i == total - 1
                    val stillCurrent = gameLog.plies() == total
                    if (last && stillCurrent && prefs.icons) main.post { arrows.setBadge(MoveBadge(mv[i].t, r.rating)) }
                    if (prefs.oppAlert && prefs.vsMode == 0 && ps[i].white != userWhite && r.rating.bad && stillCurrent) {
                        val msg = "Lawan salah langkah: " + San.of(ps[i], mv[i]) + " (" + r.rating.label + "). Peluang menangmu naik sekitar " + Math.round(r.loss) + "%."
                        main.post { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); status.text = msg }
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun closeReview() {
        reviewCancel = true
        reviewRoot?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        reviewRoot = null
        bubble.visibility = View.VISIBLE
        panel.visibility = if (open) View.VISIBLE else View.GONE
        placePanel()
    }

    /** Jendela Review: seluruh game yang terekam dinilai, lalu ditelusuri kesalahannya di papan kecil. */
    private fun showReview() {
        if (reviewRoot != null || cropRoot != null) return
        val libPath = applicationInfo.nativeLibraryDir + "/libstockfish.so"
        if (!java.io.File(libPath).exists()) { say("Review butuh Stockfish: pakai ChessHelper.apk yang penuh (bukan versi lite)."); return }
        if (gameLog.plies() < 1) { say("Belum ada langkah yang terekam. Nyalakan Mode Main dan mainkan beberapa langkah dulu."); return }
        val ps = gameLog.positions(); val mv = gameLog.moves()
        val whiteBottom = prefs.white
        reviewCancel = false
        val root = FrameLayout(this).apply { setBackgroundColor(0xF2101A16.toInt()) }
        val scroll = android.widget.ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(40), dp(14), dp(24)) }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(text("Review game", 18f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(iconBtn(Ic.CLOSE) { closeReview() }, LinearLayout.LayoutParams(dp(40), dp(40)))
        col.addView(head)
        val prog = text("Menganalisis 0/${mv.size + 1}…", 13f, cMuted)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(prog, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        col.addView(content, LinearLayout.LayoutParams(-1, -2))
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        panel.visibility = View.GONE; bubble.visibility = View.GONE
        reviewRoot = root
        wm.addView(root, lp)
        Thread {
            val res = try {
                Review.run(libPath, ps, mv, 1000L, { d, t -> main.post { prog.text = "Menganalisis $d/$t…" } }, { reviewCancel })
            } catch (e: Throwable) { null }
            main.post {
                if (reviewRoot !== root) return@post
                if (res == null) { prog.text = "Review gagal: Stockfish tidak bisa dipakai atau terlalu sibuk. Tutup lalu coba lagi."; return@post }
                prog.visibility = View.GONE
                fillReview(content, res, whiteBottom)
            }
        }.apply { isDaemon = true }.start()
    }

    private fun fillReview(c: LinearLayout, r: ReviewResult, whiteBottom: Boolean) {
        fun acc(a: Double) = if (a < 0) "-" else String.format(java.util.Locale.US, "%.1f", a)
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = box(cSoft, 14); setPadding(dp(12), dp(12), dp(12), dp(12)) }
        val top = LinearLayout(this)
        fun side(name: String, a: Double) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(text(name, 12f, cMuted)); addView(text(acc(a), 26f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }); addView(text("Accuracy", 11f, cMuted))
        }
        top.addView(side("Putih", r.accWhite), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(side("Hitam", r.accBlack), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(top)
        for (rt in Rating.values()) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(5), 0, 0) }
            row.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(rt.color) } }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) })
            row.addView(text(rt.label, 13f, Color.WHITE), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(text(r.countsWhite[rt.ordinal].toString(), 13f, Color.WHITE).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(60), -2))
            row.addView(text(r.countsBlack[rt.ordinal].toString(), 13f, Color.WHITE).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(60), -2))
            card.addView(row)
        }
        c.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        val moments = r.moments
        if (moments.isEmpty()) {
            c.addView(text("Tidak ada kesalahan atau langkah Brilliant yang perlu ditelusuri.", 13f, cMuted).apply { setPadding(0, dp(14), 0, 0) })
            return
        }
        val mini = MiniBoardView(this)
        val info = text("", 14f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }
        val line = text("", 12f, cMuted)
        var idx = 0
        fun show() {
            val it = moments[idx]
            mini.set(it.before, whiteBottom, it.move, it.rated.best)
            val bad = it.rated.rating.bad || it.rated.rating == Rating.INACCURACY
            info.text = "Langkah ${it.ply} (" + (if (it.mover) "Putih" else "Hitam") + "): " + it.san + "  " + it.rated.rating.label + (if (bad) "  −" + Math.round(it.rated.loss) + "%" else "")
            info.setTextColor(it.rated.rating.color)
            val better = it.rated.best
            line.text = (if (bad && better != null) "Lebih baik: " + it.bestSan + "\nGaris: " + San.line(it.before, it.rated.bestPv, 5) + "\n" else "") +
                "Panah merah = yang dimainkan, biru = yang lebih baik.   (${idx + 1}/${moments.size})"
        }
        val size = minOf(sw - dp(28), dp(360))
        c.addView(mini, LinearLayout.LayoutParams(size, size).apply { topMargin = dp(14) })
        c.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        c.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        val nav = LinearLayout(this)
        nav.addView(btn(Ic.ARR_L, "Sebelumnya", cDark, Color.WHITE) { idx = (idx - 1 + moments.size) % moments.size; show() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        nav.addView(btn(Ic.ARR_R, "Berikutnya", cGreen, Color.WHITE) { idx = (idx + 1) % moments.size; show() }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        show()
    }

    /** Tahap 2 hanya boleh menimpa panah kalau mode otomatis masih jalan (atau ini saran manual). */
    private fun autoModeOrIdle(auto: Boolean) = !auto || autoMode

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
        autoBtn.set(if (autoMode) Ic.REC else Ic.PLAY,
            if (autoMode) "Mode Main: ON  (panah otomatis)" else "Mode Main: OFF  (ketuk untuk nyalakan)", Color.WHITE)
        (autoBtn.background as GradientDrawable).setColor(if (autoMode) cGreen else cDark)
    }

    /** Petunjuk "langkah berikutnya" dan penanda kemajuan di menu. Panggil dari thread utama. */
    private fun refreshGuide() {
        if (!::guide.isInitialized) return
        val boardOk = prefs.bs > 0f; val learned = board.ready
        val names = arrayOf("Papan", "Belajar", "Main")
        val done = booleanArrayOf(boardOk, learned, autoMode)
        stepChips.forEachIndexed { i, c ->
            c.set(if (done[i]) Ic.CHECK else Ic.NONE, (if (done[i]) "" else "${i + 1} ") + names[i], Color.WHITE)
            (c.background as GradientDrawable).setColor(if (done[i]) cGreen else cDark)
        }
        guide.text = when {
            !boardOk -> "Langkah 1: buka aplikasi catur, lalu tekan Papan untuk menandai papannya."
            !learned -> "Langkah 2: tekan Belajar di posisi awal, atau Belajar manual kalau game sudah jalan."
            prefs.vsMode == 1 -> "Lawan: Orang lain. Tidak ada saran langkah; ikon penilaian tetap jalan dan Review game ada setelah selesai."
            autoMode -> "Mode Main aktif. Panah muncul sendiri saat giliranmu."
            else -> "Siap! Tekan Saran saat giliranmu, atau nyalakan Mode Main."
        }
    }

    /** Mode Main: layar dipantau, begitu papan berubah (lawan jalan) panah muncul sendiri di giliranmu. */
    private fun setAuto(on: Boolean) {
        if (on && prefs.vsMode == 1) { say("Mode Lawan: Orang lain, panah saran dimatikan. Ganti ke Lawan: Teman kalau mau saran."); return }
        if (on) {
            if (prefs.bs <= 0f) { say("Atur papan dulu (tombol Papan)"); return }
            if (!board.ready) { say("Belum belajar bidak. Tekan Belajar (posisi awal) atau Belajar manual."); return }
        }
        autoMode = on
        watcher?.interrupt(); watcher = null
        lastBoard = ""; lastArrows = emptyList(); lastBoxes = emptyList(); ponderGen++
        if (!on) { gen++; main.post { arrows.clearAll() } }
        paintAutoBtn(); refreshGuide()
        if (on) {
            startWatcher()
            say("Mode Main aktif. Panah langsung muncul tiap giliranmu. Tekan lagi untuk mematikan.")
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
                // analisis sekali di awal, jadi panah langsung muncul kalau sekarang giliranmu (tidak perlu menunggu lawan jalan)
                fun runOnce(): FloatArray? {
                    analyze(true)
                    Thread.sleep(100)
                    while (busy && autoMode) Thread.sleep(80)
                    if (!autoMode) return null
                    return if (outcome == 1) {
                        // panah tampil: tunggu animasi singkatnya selesai, baru jadikan pembanding (panah ikut di dalamnya)
                        Thread.sleep(200)
                        signature()
                    } else {
                        // menunggu lawan / gagal baca: pembanding = frame bersih SAAT papan dibaca. Kalau lawan sudah jalan
                        // selagi kita membaca (bot cepat), perbedaannya langsung terdeteksi, tidak lagi terlewat.
                        sigAtRead
                    }
                }
                Thread.sleep(250)
                var base: FloatArray? = if (autoMode && cropRoot == null) runOnce() else null
                while (autoMode) {
                    Thread.sleep(150)
                    if (busy || cropRoot != null || reviewRoot != null) { base = null; continue }
                    val cur = signature() ?: continue
                    val b0 = base
                    if (b0 == null) { base = cur; continue }
                    val mask = uiMask()
                    if (changedSquares(b0, cur, mask) < 2) continue
                    // papan berubah: buang panah/ikon lama SEKARANG dan batalkan analisis lama, lalu tunggu gambar diam (animasi langkah selesai)
                    invalidateOverlays()
                    var prev = cur; var still = 0; var tries = 0
                    while (still < 2 && tries < 30 && autoMode) {
                        Thread.sleep(150)
                        val n = signature() ?: break
                        if (changedSquares(prev, n, mask) == 0) still++ else still = 0
                        prev = n; tries++
                    }
                    if (!autoMode) break
                    base = runOnce()
                }
            } catch (_: InterruptedException) {}
        }
        t.isDaemon = true
        watcher = t
        t.start()
    }

    override fun onDestroy() {
        autoMode = false; watcher?.interrupt()
        reviewCancel = true; ponderGen++
        try { reviewRoot?.let { wm.removeView(it) } } catch (_: Exception) {}
        judgeExec.shutdownNow()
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

/** Layar beku untuk Belajar manual: papan digambar dari tangkapan layar, ketuk kotak untuk memilih, bidak yang ditandai jadi lencana huruf. */
private class LabelView(c: android.content.Context, val bmp: Bitmap, val bx: Float, val by: Float, val bs: Float) : View(c) {
    val labels = HashMap<Int, Char>()
    var sel = -1
    var onChange: () -> Unit = {}
    private val d = resources.displayMetrics.density
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val fx = (e.rawX - bx) / bs; val fy = (e.rawY - by) / bs
            if (fx >= 0f && fx < 1f && fy >= 0f && fy < 1f) {
                sel = (fy * 8).toInt() * 8 + (fx * 8).toInt()
                invalidate(); onChange()
            }
        }
        return true
    }

    override fun onDraw(c: android.graphics.Canvas) {
        val loc = IntArray(2); getLocationOnScreen(loc)
        c.save(); c.translate(-loc[0].toFloat(), -loc[1].toFloat())
        p.style = android.graphics.Paint.Style.FILL; p.color = 0xFF000000.toInt()
        c.drawRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), p)
        c.drawBitmap(bmp, 0f, 0f, null)
        val sq = bs / 8
        p.style = android.graphics.Paint.Style.STROKE; p.color = 0x99FFFFFF.toInt(); p.strokeWidth = d
        for (i in 0..8) { val o = i * sq; c.drawLine(bx + o, by, bx + o, by + bs, p); c.drawLine(bx, by + o, bx + bs, by + o, p) }
        p.textAlign = android.graphics.Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = sq * 0.42f
        for ((i, ch) in labels) {
            val cx = bx + (i % 8 + 0.5f) * sq; val cy = by + (i / 8 + 0.5f) * sq
            val w = ch.isUpperCase()
            p.style = android.graphics.Paint.Style.FILL; p.color = if (w) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
            c.drawCircle(cx, cy, sq * 0.3f, p)
            p.style = android.graphics.Paint.Style.STROKE; p.color = 0xFF52E08A.toInt(); p.strokeWidth = 2 * d
            c.drawCircle(cx, cy, sq * 0.3f, p)
            p.style = android.graphics.Paint.Style.FILL; p.color = if (w) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            c.drawText(ch.uppercaseChar().toString(), cx, cy + p.textSize * 0.35f, p)
        }
        if (sel >= 0) {
            p.style = android.graphics.Paint.Style.STROKE; p.color = 0xFFFFEB3B.toInt(); p.strokeWidth = 3 * d
            c.drawRect(bx + (sel % 8) * sq, by + (sel / 8) * sq, bx + (sel % 8 + 1) * sq, by + (sel / 8 + 1) * sq, p)
        }
        c.restore()
    }
}
