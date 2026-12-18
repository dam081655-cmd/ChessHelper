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
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = box(0xF214201C.toInt(), 18)
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        fun text(t: String, size: Float, color: Int) = TextView(this).apply { text = t; textSize = size; setTextColor(color) }
        fun btn(t: String, bg: Int, fg: Int, click: () -> Unit) = text(t, 13f, fg).apply {
            gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; background = box(bg, 10)
            setPadding(0, dp(9), 0, dp(9)); setOnClickListener { click() }; pressable()
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val handle = text("Chess Helper", 13f, 0xFF93A79D.toInt()).apply { setPadding(0, dp(6), 0, dp(10)) }
        head.addView(handle, LinearLayout.LayoutParams(0, -2, 1f))
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val mini = text("—", 16f, Color.WHITE).apply { setPadding(dp(14), 0, dp(4), dp(6)) }
        mini.setOnClickListener { setOpen(false) }
        head.addView(mini)
        head.addView(text("✕", 16f, Color.WHITE).apply { setPadding(dp(14), 0, dp(4), dp(6)); setOnClickListener { stopSelf() } })
        val dark = 0xFF2A3F36.toInt()
        val accent = 0xFF52E08A.toInt()
        val saran = btn("Saran", accent, 0xFF0C1712.toInt()) { analyze() }.apply { textSize = 16f; setPadding(0, dp(13), 0, dp(13)) }
        val row = LinearLayout(this)
        fun add(v: View) = row.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        add(btn("Papan", dark, Color.WHITE) { calibrate() })
        add(btn("Belajar", dark, Color.WHITE) { learn() })
        add(btn("Hapus", dark, Color.WHITE) { arrows.clearArrows(); results.removeAllViews(); lastArrows = emptyList(); lastBoard = "" })
        val seg = LinearLayout(this)
        for (i in 0..2) {
            val chip = btn("", dark, Color.WHITE) {
                if (!busy) { prefs.mode = i; arrows.clearArrows(); applyBoard() }
            }
            chip.textSize = 12f; chip.setPadding(0, dp(7), 0, dp(7))
            sideChips.add(chip)
            seg.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5) })
        }
        status = text("Atur papan dulu (tombol Papan)", 12f, 0xFFB7C7BE.toInt()).apply { setPadding(0, dp(9), 0, 0) }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true; visibility = View.INVISIBLE
            indeterminateTintList = ColorStateList.valueOf(accent)
        }
        val auto = text("", 11f, 0xFF93A79D.toInt()).apply { setPadding(0, dp(10), 0, 0) }
        fun paintAuto() { auto.text = "Tutup menu otomatis setelah saran: " + (if (prefs.autoClose) "ON" else "OFF") + " (ketuk)" }
        paintAuto()
        auto.setOnClickListener { prefs.autoClose = !prefs.autoClose; paintAuto() }
        showSide()
        autoBtn = btn("", dark, Color.WHITE) { setAuto(!autoMode) }
        paintAutoBtn()
        body.addView(saran)
        body.addView(autoBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(seg, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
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
        cntBtn.textSize = 12f; cntBtn.setPadding(0, dp(7), 0, dp(7))
        body.addView(cntBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        body.addView(bar, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(6) })
        body.addView(results)
        body.addView(status)
        body.addView(auto)
        panel.addView(head); panel.addView(body)
        panelLp = WindowManager.LayoutParams(
            minOf(dp(300), sw - dp(16)), WindowManager.LayoutParams.WRAP_CONTENT, ovType(),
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
            tracker.reset(); applyBoard(); close(); say("Papan tersimpan. Tekan Belajar di posisi awal")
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

    /** Sembunyikan panah/menu, TUNGGU layar benar-benar digambar ulang tanpa mereka, lalu ambil frame paling baru. */
    private fun grab(): Bitmap? {
        val latch = java.util.concurrent.CountDownLatch(1)
        main.post { arrows.clearArrows(); bubble.alpha = 0f; panel.alpha = 0f; latch.countDown() }
        var result: Bitmap? = null
        try {
            latch.await(1, java.util.concurrent.TimeUnit.SECONDS)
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
            main.post { bubble.alpha = 1f; panel.alpha = 1f }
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
                    useDetected(w); tracker.reset()
                    board.save()?.let { getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tpl", it).apply() }
                    say("Selesai belajar dan tersimpan. Sekarang bisa dipakai di game mana pun (termasuk di tengah game) selama tema bidaknya sama. Tekan Saran.")
                }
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
                val bmp = grab()
                if (bmp == null) { say("Belum ada gambar layar"); return@Thread }
                val white = useDetected(board.detectWhite(bmp, prefs.bx, prefs.by, prefs.bs))
                // Baca sampai DUA bacaan berturut-turut sama persis, supaya langkah yang masih beranimasi tidak terbaca setengah jalan
                var cur: Bitmap = bmp
                var b = board.read(cur, prefs.bx, prefs.by, prefs.bs, white)
                var stable = false
                for (t in 0 until 5) {
                    val bmp2 = grab() ?: break
                    val b2 = board.read(bmp2, prefs.bx, prefs.by, prefs.bs, white)
                    cur = bmp2
                    if (b2.contentEquals(b)) { stable = true; break }
                    b = b2
                }
                val fen = fenOf(b)
                if (!stable) { say("Papan masih bergerak (animasi / langkah belum selesai). Tunggu sebentar, lalu tekan Saran lagi.\nTerbaca: $fen"); return@Thread }
                val bad = Engine.sanity(b)
                if (bad != null) {
                    say("Bacaan papan janggal ($bad). Pastikan kotak papan pas (tombol Papan) dan sudah Belajar di posisi awal.\nTerbaca: $fen"); return@Thread
                }
                // giliran, hak rokade, en passant: dari sorotan langkah terakhir + riwayat bacaan sebelumnya
                // mode otomatis: papan sama dengan yang terakhir dianalisis -> cukup tampilkan panah lama
                if (auto && String(b) == lastBoard && lastArrows.isNotEmpty()) {
                    val keep = lastArrows
                    main.post { arrows.setArrows(keep, false) }
                    return@Thread
                }
                val hint = board.whiteToMove(cur, prefs.bx, prefs.by, prefs.bs, white, b)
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
                main.post { arrows.setArrows(arr) }
                var note = engineName + " · kedalaman " + (res.firstOrNull()?.depth ?: 0)
                if (res.isNotEmpty() && Score.isMate(res[0].score)) note = "MAT TERCEPAT: ikuti panah 1\n" + note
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
        autoBtn.text = if (autoMode) "Mode Main: ON (panah otomatis)" else "Mode Main: OFF"
        (autoBtn.background as GradientDrawable).setColor(if (autoMode) 0xFF23875A.toInt() else 0xFF2A3F36.toInt())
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
        paintAutoBtn()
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

    /** Jumlah kotak yang tampilannya berubah nyata (satu kotak berubah = sorotan/ketukan, bukan langkah). */
    private fun changedSquares(a: FloatArray, b: FloatArray): Int {
        var n = 0
        for (i in 0 until 64) {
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
                    Thread.sleep(500)
                    if (busy || cropRoot != null) { base = null; continue }
                    val cur = signature() ?: continue
                    val b0 = base
                    if (b0 == null) { base = cur; continue }
                    if (changedSquares(b0, cur) < 2) continue
                    // papan berubah: tunggu sampai gambar diam (animasi langkah selesai), baru analisis
                    var prev = cur; var still = 0; var tries = 0
                    while (still < 2 && tries < 20 && autoMode) {
                        Thread.sleep(300)
                        val n = signature() ?: break
                        if (changedSquares(prev, n) == 0) still++ else still = 0
                        prev = n; tries++
                    }
                    if (!autoMode) break
                    analyze(true)
                    Thread.sleep(300)
                    while (busy && autoMode) Thread.sleep(150)
                    base = null          // baseline baru setelah panah selesai muncul
                    Thread.sleep(1300)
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
