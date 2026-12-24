package com.chesshelper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Outline
import android.view.ViewOutlineProvider
import android.content.res.ColorStateList
import android.widget.TextView
import android.widget.Toast
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.ScrollView
import android.animation.ObjectAnimator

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
    private lateinit var panel: FrameLayout
    private lateinit var panelBg: PanelBackground
    private lateinit var pages: FrameLayout
    private lateinit var pageMain: View
    private lateinit var pageSet: View
    private lateinit var mainBody: LinearLayout
    private lateinit var setBody: LinearLayout
    private lateinit var settingsHint: TextView
    private lateinit var setScroll: android.widget.ScrollView
    private var onSettings = false
    private var onSearch = false
    private lateinit var pageSearch: View
    private lateinit var searchBox: EditText
    private lateinit var searchList: LinearLayout
    private lateinit var mainScroll: ScrollView
    private lateinit var gearBtn: IconView
    private lateinit var searchBtn: IconView
    private lateinit var searchTopV: View
    private lateinit var gripBar: View
    private lateinit var confirmLayer: FrameLayout
    private lateinit var confirmCard: LinearLayout
    private var pagesAnim: ValueAnimator? = null
    private var pageAnimating = false
    private var glideAnim: ValueAnimator? = null
    private var gliding = false
    private var cascadeAnim: ValueAnimator? = null
    private val tintAnims = HashMap<View, ValueAnimator>()
    /** Satu fitur yang bisa dicari: nama, kata kunci, dan view tujuan (di halaman utama atau Pengaturan). */
    private class Feat(val name: String, val hay: String, val icon: Ic, val where: String, val target: View, val onMain: Boolean)
    private val feats = ArrayList<Feat>()
    private var curSec = "Pengaturan"
    /** Buku pembukaan Gambit Alien: nyala = saat kamu Putih, langkah awal mengikuti buku selama posisinya masih di dalam buku. */
    private var alienOn: Boolean
        get() = getSharedPreferences("cfg", MODE_PRIVATE).getBoolean("alien", false)
        set(v) { getSharedPreferences("cfg", MODE_PRIVATE).edit().putBoolean("alien", v).apply() }
    /** Mode lawan: false = Bot atau teman (saran penuh), true = Orang lain online (panah saran dimatikan, penilaian langkah dan Review tetap jalan). */
    private var humanOpp: Boolean
        get() = getSharedPreferences("cfg", MODE_PRIVATE).getBoolean("opp_human", false)
        set(v) { getSharedPreferences("cfg", MODE_PRIVATE).edit().putBoolean("opp_human", v).apply() }
    private var humanNoted = false
    private lateinit var island: IslandNotif
    private var bubbleHeld = false
    private var bubblePulse: ValueAnimator? = null
    private var bubbleGone = false   // true selama menu terbuka: ikon melayang disembunyikan dan tidak bisa disentuh
    private var staggerAnim: ValueAnimator? = null
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private val sideChips = ArrayList<IconLabel>()
    private lateinit var guide: TextView
    private lateinit var autoBtn: IconLabel
    private lateinit var autoPill: PillSwitch
    @Volatile private var autoMode = false
    private var watcher: Thread? = null
    private var lastBoard = ""
    private var lastArrows: List<Arrow> = emptyList()
    private lateinit var results: LinearLayout
    private var detail = ""
    private lateinit var bubble: android.widget.ImageView
    private lateinit var bubbleLp: WindowManager.LayoutParams
    /** Koordinat langkah saran (mis. "e2 → e4") yang menempel di kanan ikon kuda. Bisa dimatikan di Pengaturan. */
    private var coordPill: TextView? = null
    private var bubbleRing: RingDrawable? = null
    private var coordFoot: TextView? = null
    private var footAnim: ValueAnimator? = null
    private var footFull = 0
    private lateinit var coordLp: WindowManager.LayoutParams
    private var coordText = ""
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

    // Warna UI: dihitung ulang dari Prefs (tema dan warna pilihan pengguna) tiap menu digambar, lihat applyPalette()
    private var cDark = 0xFF2A3F36.toInt()      // tombol dan saklar
    private var cAccent = 0xFF52E08A.toInt()
    private var cSoft = 0xFF1B2B25.toInt()      // kartu dan baris
    private var cGreen = 0xFF23875A.toInt()     // langkah yang sudah selesai
    private var cInk = 0xFF0C1712.toInt()       // teks di atas warna aksen
    private var cMuted = 0xFF93A79D.toInt()
    private var cPanel = 0xFF111C17.toInt()     // latar menu
    private var cText = Color.WHITE             // teks utama di atas latar menu
    private var cSub = 0xFFD5E0DA.toInt()       // teks sekunder
    private var cBtnText = Color.WHITE          // teks di atas tombol
    private var cBtnMuted = 0xFF93A79D.toInt()
    private var cOnGreen = Color.WHITE
    private var cAccentTxt = 0xFF52E08A.toInt() // aksen sebagai warna teks (otomatis dibuat terbaca)
    private var cEdge = 0x3352E08A
    private var cEdge2 = 0x2252E08A
    private var ctlGlass = false                // tombol/kartu bergaya kaca (tema 1 dan 2)
    private var pickTarget = -1                 // baris warna yang sedang dibuka pemilihnya (-1 = tidak ada)

    override fun onBind(i: Intent?): IBinder? = null

    private fun fgNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("cfg", "Chess Helper", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, "cfg").setContentTitle("Chess Helper aktif")
            .setSmallIcon(android.R.drawable.ic_menu_view).build()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "notice") {   // pesan dari layar utama (mis. "Membuka aplikasi catur"), tampil sebagai notif pulau
            val m = i.getStringExtra("msg")
            if (m != null && ::island.isInitialized) island.show(m, i.getBooleanExtra("warn", false))
            return START_NOT_STICKY
        }
        if (i == null || started) return START_NOT_STICKY
        started = true
        prefs = Prefs(this)
        I18n.cur = prefs.lang
        getSharedPreferences("cfg", MODE_PRIVATE).getString("tpl", "")?.takeIf { it.isNotEmpty() }?.let { board.load(it) }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        island = IslandNotif(this, wm, ovType())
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
        bubble.alpha = 1f; bubble.scaleX = 1f; bubble.scaleY = 1f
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

    private fun box(color: Int, r: Int) = SkinDrawable(ctlGlass, color, r * dens)
    private fun text(t: String, size: Float, color: Int): TextView = TextView(this).apply { text = t; textSize = size; setTextColor(color) }
    /** Tombol dengan ikon yang digambar kode (tanpa emoji). */
    private fun btn(kind: Ic, t: String, bg: Int, fg: Int, size: Float = 13f, click: () -> Unit) = IconLabel(this, kind, t, size, fg).apply {
        background = box(bg, 12).apply { setStroke(dp(1), cEdge) }
        setPadding(dp(8), dp(10), dp(8), dp(10)); setOnClickListener { click() }; pressable()
    }
    private fun iconBtn(kind: Ic, tint: Int = cText, click: () -> Unit) = IconView(this, kind, tint).apply {
        setPadding(dp(8), dp(8), dp(8), dp(8)); setOnClickListener { click() }; pressable()
    }

    /** Hitung semua warna UI dari pilihan pengguna (tema + 3 warna). Teks otomatis terang/gelap mengikuti latarnya. */
    private fun applyPalette() {
        cAccent = prefs.uiAccent; cPanel = prefs.uiPanel; cDark = prefs.uiButton
        cText = onColor(cPanel); cBtnText = onColor(cDark)
        cSoft = mixColor(cPanel, cText, 0.07f)
        cGreen = mixColor(cAccent, Color.BLACK, 0.42f)
        cInk = onColor(cAccent); cOnGreen = onColor(cGreen)
        cMuted = mixColor(cText, cPanel, 0.45f); cSub = mixColor(cText, cPanel, 0.2f)
        cBtnMuted = mixColor(cBtnText, cDark, 0.4f)
        cAccentTxt = if (Math.abs(lum(cAccent) - lum(cSoft)) < 0.3f) cText else cAccent
        cEdge = withAlpha(cAccent, 0x33); cEdge2 = withAlpha(cAccent, 0x22)
        ctlGlass = prefs.theme != 0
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

        buildPanel()

        // ikon logo aplikasi yang melayang; ketuk = buka/tutup menu, geser = pindah
        bubble = KudaView(this, wm, ovType()) { x, y, w, h -> hitsBoard(x, y, w, h) }.apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF14201C.toInt()) }
            // cincin aksen di atas logo, dua separuh: separuh yang menghadap pil koordinat disembunyikan, jadi ikon dan pil satu bentuk
            foreground = RingDrawable(cAccent, dp(2).toFloat()).also { bubbleRing = it }
            clipToOutline = true
            elevation = dp(6).toFloat()
        }
        bubbleLp = WindowManager.LayoutParams(
            bubSz(), bubSz(), ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT
        )
        bubbleLp.gravity = Gravity.TOP or Gravity.START
        bubbleLp.x = if (prefs.bubX >= 0) prefs.bubX.coerceIn(0, maxOf(0, sw - bubSz())) else dp(8)
        bubbleLp.y = if (prefs.bubY >= 0) prefs.bubY.coerceIn(0, maxOf(0, sh - bubSz())) else dp(140)
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        var lastT = 0L; var lastX = 0f; var lastY = 0f
        bubble.setOnTouchListener { v, e ->
            if (bubbleGone) return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = bubbleLp.x; startY = bubbleLp.y; moved = false; bubbleHeld = true
                    lastT = e.eventTime; lastX = e.rawX; lastY = e.rawY; dragSpeed = 0f
                    v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(120).setInterpolator(Ease.std).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - downX; val my = e.rawY - downY
                    if (!moved && Math.hypot(mx.toDouble(), my.toDouble()) > dp(8)) moved = true
                    if (moved) {
                        val dt = e.eventTime - lastT
                        if (dt > 0) {   // kecepatan dorong ikon (dp per detik), dihaluskan; menentukan seberapa cepat pil pindah sisi
                            val v = Math.hypot((e.rawX - lastX).toDouble(), (e.rawY - lastY).toDouble()).toFloat() / dt * 1000f / dens
                            dragSpeed = dragSpeed * 0.6f + v * 0.4f
                        }
                        lastT = e.eventTime; lastX = e.rawX; lastY = e.rawY
                        bubbleLp.x = (startX + mx).toInt().coerceIn(0, maxOf(0, sw - bubSz()))
                        bubbleLp.y = (startY + my).toInt().coerceIn(0, maxOf(0, sh - bubSz()))
                        wm.updateViewLayout(bubble, bubbleLp)
                        placeCoord()
                        if (open) placePanel()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    bubbleHeld = false
                    v.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(Ease.dec).start()
                    if (moved) { prefs.bubX = bubbleLp.x; prefs.bubY = bubbleLp.y }
                    else if (e.actionMasked == MotionEvent.ACTION_UP) { ClickSound.play(); setOpen(!open) }
                }
            }
            true
        }
        // pil koordinat: ditambahkan SEBELUM ikon, jadi ujungnya tertutup ikon dan keduanya terlihat menyatu
        coordPill = TextView(this).apply {
            gravity = Gravity.CENTER_VERTICAL; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1
            visibility = View.GONE
        }
        coordLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, bubSz(), ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT
        )
        coordLp.gravity = Gravity.TOP or Gravity.START
        styleCoord()
        wm.addView(coordPill, coordLp)
        wm.addView(bubble, bubbleLp)
        // ikon disembunyikan dulu: kuda dari layar muat terbang ke sini, baru ikonnya muncul (lihat showSplashOverlay)
        bubble.alpha = 0f; bubble.scaleX = 0.6f; bubble.scaleY = 0.6f
    }

    private val kwMap = listOf(
        "Gambit Alien" to "alien gambit pembukaan opening buku caro kann sacrifice korban",
        "Hentikan" to "stop berhenti matikan keluar tutup aplikasi service",
        "Mode Main" to "auto otomatis mulai play",
        "Tutup menu" to "close sembunyi otomatis saran",
        "Fast Checkmate" to "mat skakmat cepat mate",
        "Avoid draws" to "remis seri draw hindari",
        "Koordinat" to "kuda pil langkah saran",
        "penilaian" to "badge rating brilliant best",
        "Peringatan" to "lawan salah blunder alert",
        "Prediksi" to "ponder lawan jawaban",
        "Eval" to "evaluasi garis line skor",
        "Best / Mid" to "kotak box warna langkah",
        "Brilliant" to "korban sacrifice",
        "Eco" to "hemat baterai dingin panas performa",
        "Blur" to "kaca glass buram"
    )
    private fun kwFor(name: String) = kwMap.filter { name.contains(it.first, true) }.joinToString(" ") { it.second }

    private fun reg(name: String, kw: String, icon: Ic, where: String, v: View, onMain: Boolean) {
        feats.add(Feat(name, (name + " " + kw + " " + where).lowercase(), icon, where, v, onMain))
    }

    /** Posisi atas [v] relatif ke [anc] (untuk gulir ke baris yang dicari). */
    private fun topIn(v: View, anc: View): Int {
        var y = 0; var c: View? = v
        while (c != null && c !== anc) { y += c.top; c = c.parent as? View }
        return y
    }

    private fun paintGear() { if (::gearBtn.isInitialized) tintTo(gearBtn, Ic.GEAR, if (onSettings) cAccentTxt else cText) }
    private fun paintSearch() { if (::searchBtn.isInitialized) tintTo(searchBtn, Ic.SEARCH, if (onSearch) cAccentTxt else cText) }

    /** Warna ikon berpindah halus (bukan loncat), dipakai tombol Cari dan Pengaturan: hijau saat aktif. */
    private fun tintTo(v: IconView, kind: Ic, to: Int) {
        tintAnims.remove(v)?.cancel()
        val from = v.tint
        if (from == to) return
        tintAnims[v] = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L; interpolator = Ease.std
            addUpdateListener { v.set(kind, mixColor(from, to, it.animatedValue as Float)) }
            start()
        }
    }

    /** Kedipkan view supaya mata langsung menemukannya setelah lompat dari hasil cari. */
    private fun flash(v: View) {
        ObjectAnimator.ofFloat(v, "alpha", 1f, 0.2f, 1f, 0.2f, 1f).setDuration(1000).start()
    }

    private fun imm() = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager

    /** Jendela menu hanya boleh menerima ketikan selama kolom cari terbuka; selain itu tidak mengganggu aplikasi catur. */
    private fun setPanelFocusable(on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val m = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        panelLp.flags = if (on) (panelLp.flags and f.inv()) or m else (panelLp.flags or f) and m.inv()
        try { wm.updateViewLayout(panel, panelLp) } catch (_: Exception) {}
    }

    private fun showSearch(on: Boolean) {
        if (onSearch == on || !::pageSearch.isInitialized) return
        onSearch = on
        paintSearch()
        val cur = if (onSettings) pageSet else pageMain
        cur.animate().cancel(); pageSearch.animate().cancel(); searchTopV.animate().cancel()
        if (on) {
            // halaman yang terbuka turun sedikit sambil memudar
            cur.animate().alpha(0f).translationY(dp(10).toFloat()).setStartDelay(0).setDuration(150).setInterpolator(Ease.std)
                .withEndAction { cur.translationY = 0f; if (onSearch) cur.visibility = View.INVISIBLE }.start()
            searchBox.setText("")
            fillSearch("")
            pageSearch.alpha = 1f; pageSearch.translationY = 0f; pageSearch.visibility = View.VISIBLE
            dropIn(searchTopV)       // kolom cari turun dari atas
            cascadeDown(searchList)  // baris di bawahnya ikut turun satu per satu
            setPanelFocusable(true); placePanel(true)
            searchBox.requestFocus()
            searchBox.postDelayed({ try { imm().showSoftInput(searchBox, InputMethodManager.SHOW_IMPLICIT) } catch (_: Exception) {} }, 120)
        } else {
            try { imm().hideSoftInputFromWindow(searchBox.windowToken, 0) } catch (_: Exception) {}
            pageSearch.animate().alpha(0f).translationY(-dp(14).toFloat()).setStartDelay(0).setDuration(170).setInterpolator(Ease.acc)
                .withEndAction { if (!onSearch) { pageSearch.visibility = View.GONE; pageSearch.alpha = 1f; pageSearch.translationY = 0f } }.start()
            cur.visibility = View.VISIBLE
            cur.alpha = 0f; cur.translationY = dp(8).toFloat()
            cur.animate().alpha(1f).translationY(0f).setStartDelay(60).setDuration(300).setInterpolator(Ease.dec)
                .withEndAction { cur.animate().setStartDelay(0) }.start()
            setPanelFocusable(false); placePanel(true)
        }
    }

    /** Muncul dari atas: mulai agak di atas posisinya sambil transparan, lalu meluncur turun. */
    private fun dropIn(v: View) {
        v.animate().cancel()
        v.alpha = 0f; v.translationY = -dp(26).toFloat()
        v.animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(360).setInterpolator(Ease.dec).start()
    }

    /** Isi daftar turun satu per satu (dari atas ke bawah). Hanya 8 baris pertama yang dianimasikan supaya tetap cepat. */
    private fun cascadeDown(c: LinearLayout) {
        cascadeAnim?.cancel()
        val n = minOf(c.childCount, 8)
        if (n == 0) return
        val delay = 90f; val step = 42f; val dur = 380f
        val total = delay + (n - 1) * step + dur
        val drop = dp(16).toFloat()
        for (i in 0 until n) { c.getChildAt(i).alpha = 0f; c.getChildAt(i).translationY = -drop }
        cascadeAnim = ValueAnimator.ofFloat(0f, total).apply {
            duration = total.toLong(); interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                for (i in 0 until minOf(c.childCount, n)) {
                    val p = ((t - delay - i * step) / dur).coerceIn(0f, 1f)
                    val e = Ease.dec.getInterpolation(p)
                    val ch = c.getChildAt(i)
                    ch.alpha = e; ch.translationY = -drop * (1f - e)
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    for (i in 0 until minOf(c.childCount, n)) { c.getChildAt(i).alpha = 1f; c.getChildAt(i).translationY = 0f }
                }
            })
            start()
        }
    }

    private fun fillSearch(q: String) {
        cascadeAnim?.cancel()
        searchList.removeAllViews()
        val toks = q.lowercase().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val hit = feats.filter { f -> toks.all { f.hay.contains(it) } }
        if (hit.isEmpty()) {
            searchList.addView(text("Tidak ada fitur yang cocok. Coba kata lain, mis. elo, warna, panah, mat.", 11.5f, cMuted).apply { setPadding(dp(4), dp(10), dp(4), dp(4)) })
            return
        }
        hit.forEach { f ->
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = box(cSoft, 12).apply { setStroke(dp(1), cEdge2) }
                setPadding(dp(10), dp(8), dp(10), dp(8)); pressable()
                setOnClickListener { jumpTo(f) }
            }
            row.addView(IconView(this, f.icon, cAccentTxt), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(f.name, 12.5f, cText).apply { typeface = Typeface.DEFAULT_BOLD; maxLines = 1 })
            col.addView(text(f.where, 10f, cMuted).apply { maxLines = 1 })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(IconView(this, Ic.ARR_R, cMuted), LinearLayout.LayoutParams(dp(16), dp(16)))
            searchList.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        }
    }

    /** Buka halaman yang memuat fitur itu, gulir ke barisnya, lalu kedipkan. */
    private fun jumpTo(f: Feat) {
        showSearch(false)
        if (f.onMain) {
            if (onSettings) showPage(false)
            main.postDelayed({
                try { mainScroll.smoothScrollTo(0, maxOf(0, topIn(f.target, mainBody) - dp(8))) } catch (_: Exception) {}
                flash(f.target)
            }, 160)
        } else {
            if (!onSettings) showPage(true)
            main.postDelayed({
                try { setScroll.smoothScrollTo(0, maxOf(0, topIn(f.target, setBody) - dp(8))) } catch (_: Exception) {}
                flash(f.target)
            }, 360)
        }
    }

    /** Susun menu (panel) sesuai tema dan warna di Prefs, lalu pasang ke layar (tersembunyi dulu). */
    private fun buildPanel() {
        applyPalette()
        sideChips.clear(); feats.clear(); curSec = "Pengaturan"
        // ===== Menu ringkas (tidak menuhin layar), 2 halaman (Utama <-> Pengaturan) yang bergeser kanan/kiri =====
        val panelW = minOf((dp(296) * prefs.uiScale).toInt(), sw - dp(16))
        val pageH = maxOf(dp(180), minOf((dp(400) * prefs.uiScale).toInt(), (sh * 0.50f).toInt()))
        panelBg = PanelBackground(this)
        val blurOn = Build.VERSION.SDK_INT >= 31 && prefs.theme == 1 && prefs.glassBlur
        panelBg.style(prefs.theme == 1, cAccent, cPanel, blurOn)

        // kotak bantuan (tombol ?)
        val helpBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = box(cSoft, 12).apply { setStroke(dp(1), cEdge2) }; setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        helpBox.addView(text("Cara pakai", 13f, cAccentTxt).apply { typeface = Typeface.DEFAULT_BOLD })
        helpBox.addView(text(
            "1. Buka aplikasi catur, tekan Papan lalu Cari otomatis, cek garisnya, Simpan.\n" +
            "2. Di posisi awal (belum ada langkah) tekan Belajar. Cukup sekali. Kalau nanti bacaan sering kacau, tekan Belajar lagi di mana saja (tengah game juga boleh).\n" +
            "3. Mode Main menyala sendiri: panah langsung muncul tiap giliranmu. Panah 1 = langkah terbaik, angka = peluang menang.\n" +
            "4. Mau manual? Matikan Mode Main lalu tekan Saran saat giliranmu.\n" +
            "5. Promosi pion: pilih bidaknya dulu, baru tekan Saran.\n" +
            "6. Panah terbalik? Buka Pengaturan, pilih Putih atau Hitam manual.\n" +
            "7. Menu bisa digeser: seret garis kecil, ikon, atau judul di bagian atas. Ketuk dua kali di situ untuk mengembalikan.",
            12f, cSub
        ).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.15f) })

        // header tetap di atas kedua halaman
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(2), 0, dp(6)) }
        head.addView(IconView(this, Ic.KNIGHT, cAccentTxt), LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) })
        head.addView(text("Chess Helper", 14f, cText).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
        fun hbtn(kind: Ic, click: () -> Unit) = iconBtn(kind) { click() }.apply { setPadding(dp(6), dp(6), dp(6), dp(6)) }
        searchBtn = hbtn(Ic.SEARCH) { showSearch(!onSearch) }
        head.addView(searchBtn, LinearLayout.LayoutParams(dp(30), dp(30)))
        gearBtn = hbtn(Ic.GEAR) { if (onSearch) showSearch(false); showPage(!onSettings) }
        head.addView(gearBtn, LinearLayout.LayoutParams(dp(30), dp(30)))
        head.addView(hbtn(Ic.HELP) {
            if (onSearch) showSearch(false)
            if (onSettings) showPage(false)
            helpBox.visibility = if (helpBox.visibility == View.GONE) View.VISIBLE else View.GONE
        }, LinearLayout.LayoutParams(dp(30), dp(30)))
        head.addView(hbtn(Ic.DOOR) { setOpen(false) }, LinearLayout.LayoutParams(dp(30), dp(30)))
        // menu bisa digeser: seret garis kecil, ikon, atau judul. Ketuk dua kali = kembali ke dekat ikon melayang.
        var dX = 0f; var dY = 0f; var sX = 0; var sY = 0; var dragging = false; var lastTap = 0L
        val dragL = View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dX = e.rawX; dY = e.rawY; sX = panelLp.x; sY = panelLp.y; dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dX; val my = e.rawY - dY
                    if (!dragging && Math.hypot(mx.toDouble(), my.toDouble()) > dp(6)) { dragging = true; panelDragStart() }
                    if (dragging) {
                        panelLp.x = (sX + mx).toInt().coerceIn(0, maxOf(0, sw - panelLp.width))
                        panelLp.y = (sY + my).toInt().coerceIn(0, maxOf(0, sh - maxOf(panel.height, dp(120))))
                        try { wm.updateViewLayout(panel, panelLp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) { prefs.panX = panelLp.x; prefs.panY = panelLp.y; panelDragEnd() }
                    else if (e.actionMasked == MotionEvent.ACTION_UP) {
                        val t = System.currentTimeMillis()
                        if (t - lastTap < 350) { lastTap = 0L; resetPanelPos() } else lastTap = t
                    }
                }
            }
            true
        }
        head.setOnTouchListener(dragL)
        val gripWrap = FrameLayout(this)
        gripBar = View(this).apply { background = box(cEdge2, 3) }
        gripWrap.addView(gripBar, FrameLayout.LayoutParams(dp(36), dp(4), Gravity.CENTER))
        gripWrap.setOnTouchListener(dragL)

        // ---------- halaman utama ----------
        guide = text("", 12f, cAccentTxt).apply {
            typeface = Typeface.DEFAULT_BOLD; background = box(cSoft, 12).apply { setStroke(dp(1), cEdge2) }
            setPadding(dp(12), dp(9), dp(12), dp(9)); setLineSpacing(0f, 1.1f)
        }

        // tombol utama
        val saran = btn(Ic.TARGET, "Saran langkah terbaik", cAccent, cInk, 15f) { analyze() }.apply { setPadding(0, dp(11), 0, dp(11)) }
        val saranBg = saran.background as SkinDrawable
        saranBg.setStroke(dp(2), mixColor(cAccent, Color.WHITE, 0.55f))
        panelBg.onTick = { t ->   // garis tepi tombol Saran berdenyut pelan, ikut irama latar
            val a = (0.5 + 0.5 * Math.sin(t * 6.2832)).toFloat()
            saranBg.setStroke(dp(2), withAlpha(mixColor(cAccent, Color.WHITE, 0.55f), (70 + 150 * a).toInt()))
        }

        // Mode Main: satu baris dengan saklar (lebih ringkas daripada tombol besar)
        autoBtn = IconLabel(this, Ic.PLAY, "Mode Main", 13f, cText, 18, false)
        autoPill = PillSwitch(this).apply { style(cAccent, cDark, ctlGlass) }
        val autoRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = box(cSoft, 12).apply { setStroke(dp(1), cEdge2) }
            setPadding(dp(12), dp(10), dp(12), dp(10)); pressable()
            setOnClickListener { setAuto(!autoMode) }
        }
        autoRow.addView(autoBtn, LinearLayout.LayoutParams(0, -2, 1f))
        autoRow.addView(autoPill, LinearLayout.LayoutParams(-2, -2))

        // empat alat dalam satu baris: ikon di atas, nama di bawah
        fun tile(kind: Ic, t: String, click: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = box(cDark, 12).apply { setStroke(dp(1), cEdge) }
            setPadding(dp(2), dp(9), dp(2), dp(8)); pressable()
            setOnClickListener { click() }
            addView(IconView(this@OverlayService, kind, cBtnText), LinearLayout.LayoutParams(dp(20), dp(20)))
            addView(text(t, 10.5f, cBtnText).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; maxLines = 1 },
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        }
        val tools = LinearLayout(this)
        fun cell(v: View, last: Boolean) = tools.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (!last) marginEnd = dp(6) })
        cell(tile(Ic.BOARD, "Papan") { calibrate() }.also { reg("Papan (atur papan)", "board kalibrasi crop garis cari otomatis kotak simpan", Ic.BOARD, "Menu utama", it, true) }, false)
        cell(tile(Ic.LEARN, "Belajar") { learn() }.also { reg("Belajar (kenali bidak)", "learn templat bidak tema posisi awal", Ic.LEARN, "Menu utama", it, true) }, false)
        cell(tile(Ic.ERASE, "Hapus") { arrows.clearAll(); setCoord(null); results.removeAllViews(); lastArrows = emptyList(); lastBoxes = emptyList(); lastBoard = "" }.also { reg("Hapus panah", "clear bersih saran kotak", Ic.ERASE, "Menu utama", it, true) }, false)
        cell(tile(Ic.BOOK, "Review") { showReview() }.also { reg("Review partai", "analisis game akurasi langkah salah blunder", Ic.BOOK, "Menu utama", it, true) }, true)

        // teks status tidak lagi menampilkan tips bawaan: kosong dan tersembunyi, muncul hanya saat ada pesan, lalu hilang sendiri (menu tetap pendek)
        val statusHide = Runnable { status.text = "" }
        status = text("", 11.5f, cSub).apply {
            setPadding(dp(2), dp(8), 0, 0); visibility = View.GONE
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(e: Editable?) {
                    removeCallbacks(statusHide)
                    if (e.isNullOrEmpty()) visibility = View.GONE
                    else { visibility = View.VISIBLE; postDelayed(statusHide, 8000) }
                }
                override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            })
        }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true; visibility = View.INVISIBLE
            indeterminateTintList = ColorStateList.valueOf(cAccent)
        }

        mainBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, dp(2), dp(4)) }
        mainBody.addView(helpBox, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        mainBody.addView(guide)
        mainBody.addView(saran, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        mainBody.addView(autoRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        mainBody.addView(tools, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        mainBody.addView(bar, LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(8) })
        mainBody.addView(results)
        mainBody.addView(status)
        reg("Saran langkah terbaik", "best move analisis panah hint", Ic.TARGET, "Menu utama", saran, true)
        reg("Mode Main", "auto otomatis play panah giliran", Ic.PLAY, "Menu utama", autoRow, true)
        // halaman utama setinggi isinya, tapi dibatasi pageH supaya menu tidak memanjang
        mainScroll = ThumbScroll(this, pageH, cMuted, cAccent, 10, 0f).apply {
            isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(mainBody)
        }
        pageMain = mainScroll

        // ---------- halaman pengaturan ----------
        setBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, dp(2), dp(6)) }
        val secViews = HashMap<String, View>()
        fun section(t: String) {
            curSec = "Pengaturan · $t"
            val tv = text(t.uppercase(), 10.5f, cMuted).apply {
                typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.08f; setPadding(dp(2), dp(12), 0, dp(5))
            }
            secViews[t] = tv
            setBody.addView(tv)
        }
        fun rowBox() = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = box(cSoft, 12).apply { setStroke(dp(1), cEdge2) }
            setPadding(dp(10), dp(9), dp(10), dp(9)); pressable()
        }

        fun swRow(kind: Ic, name: String, getter: () -> Boolean, setter: (Boolean) -> Unit, after: () -> Unit = {}) {
            val pill = PillSwitch(this)
            pill.style(cAccent, cDark, ctlGlass)
            pill.set(getter(), false)
            val r = rowBox()
            r.setOnClickListener { val n = !getter(); setter(n); pill.set(n); after() }
            r.addView(IconLabel(this, kind, name, 12f, cText, 18, false), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            r.addView(pill, LinearLayout.LayoutParams(-2, -2))
            setBody.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
            reg(name, kwFor(name), kind, curSec, r, false)
        }

        // ===== Tampilan: tema dan warna =====
        section("Tampilan")
        val themeNames = arrayOf("Normal", "Liquid Glass", "Normal + Liquid Glass")
        val themeInfo = arrayOf(
            "Normal: latar polos dengan tepi bercahaya tipis yang berputar pelan.",
            "Liquid Glass: menu bening seperti kaca dengan kilau yang bergerak pelan. Blur latar di Android 12 ke atas.",
            "Normal + Liquid Glass: latar polos, tombol dan saklarnya bergaya kaca."
        )
        for (i in 0..2) {
            val on = prefs.theme == i
            val r = rowBox()
            (r.background as SkinDrawable).setColor(if (on) cAccent else cSoft)
            r.addView(IconLabel(this, if (on) Ic.CHECK else Ic.RING, themeNames[i], 12f, if (on) cInk else cText, 18, false), LinearLayout.LayoutParams(0, -2, 1f))
            r.setOnClickListener { if (prefs.theme != i) { prefs.theme = i; rebuildPanel(themeInfo[i]) } else tip(themeInfo[i]) }
            setBody.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
            if (i == 0) reg("Tema tampilan", "theme normal liquid glass kaca tampilan gaya", Ic.SPARK, curSec, r, false)
        }
        if (Build.VERSION.SDK_INT >= 31 && prefs.theme == 1)
            swRow(Ic.SPARK, "Blur latar kaca", { prefs.glassBlur }, { prefs.glassBlur = it }) { rebuildPanel() }

        section(I18n.t("sec_layout"))
        fun seg(title: String, names: Array<String>, cur: () -> Int, pick: (Int) -> Unit) {
            val titleV = text(title, 11.5f, cSub).apply { setPadding(dp(2), dp(6), 0, dp(4)) }
            setBody.addView(titleV)
            reg(title, "ukuran size besar kecil sedang opasitas transparan opacity ikon icon menu", Ic.GEAR, curSec, titleV, false)
            val chips = ArrayList<IconLabel>()
            fun paint() = chips.forEachIndexed { i, v ->
                val on = cur() == i
                v.set(Ic.NONE, names[i], if (on) cInk else cBtnText)
                (v.background as SkinDrawable).setColor(if (on) cAccent else cDark)
            }
            val row = LinearLayout(this)
            for (i in names.indices) {
                val chip = btn(Ic.NONE, "", cDark, cBtnText, 12f) { pick(i); paint() }
                chip.setPadding(dp(4), dp(8), dp(4), dp(8))
                chips.add(chip)
                row.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i < names.size - 1) marginEnd = dp(5) })
            }
            paint(); setBody.addView(row)
        }
        val szNames = arrayOf(I18n.t("sz_s"), I18n.t("sz_m"), I18n.t("sz_l"))
        seg(I18n.t("menu_size"), szNames, { prefs.uiSize }) { prefs.uiSize = it; rebuildPanel() }
        seg(I18n.t("menu_opacity"), arrayOf("100%", "85%", "70%", "55%"), { prefs.uiOpacity }) {
            prefs.uiOpacity = it; panel.animate().cancel(); panel.alpha = panelA()
        }
        seg(I18n.t("icon_size"), szNames, { prefs.bubbleSize }) { prefs.bubbleSize = it; applyBubbleSize() }

        section("Warna UI")
        val colorNames = arrayOf("Warna aksen", "Warna latar menu", "Warna tombol")
        val colorIcons = arrayOf(Ic.SPARK, Ic.BOARD, Ic.TARGET)
        val presets = arrayOf(Prefs.SW_ACCENT, Prefs.SW_PANEL, Prefs.SW_BUTTON)
        fun colorOf(i: Int) = when (i) { 0 -> prefs.uiAccent; 1 -> prefs.uiPanel; else -> prefs.uiButton }
        fun saveColor(i: Int, v: Int) { when (i) { 0 -> prefs.uiAccent = v; 1 -> prefs.uiPanel = v; else -> prefs.uiButton = v } }
        val dots = ArrayList<Swatch>()
        val colorRows = ArrayList<LinearLayout>()
        val picker = HsvPicker(this, cMuted)
        picker.visibility = if (pickTarget >= 0) View.VISIBLE else View.GONE
        fun markRows() {
            colorRows.forEachIndexed { k, rw ->
                (rw.background as SkinDrawable).setStroke(if (k == pickTarget) dp(2) else dp(1), if (k == pickTarget) cAccent else cEdge2)
            }
        }
        for (i in 0..2) {
            val r = rowBox()
            val dot = Swatch(this, colorOf(i)); dots.add(dot)
            r.addView(IconLabel(this, colorIcons[i], colorNames[i], 12f, cText, 18, false), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            r.addView(dot, LinearLayout.LayoutParams(dp(26), dp(26)))
            r.setOnClickListener {
                pickTarget = if (pickTarget == i) -1 else i
                if (pickTarget >= 0) { picker.load(colorOf(pickTarget), presets[pickTarget]); picker.visibility = View.VISIBLE }
                else picker.visibility = View.GONE
                markRows()
            }
            colorRows.add(r)
            setBody.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
            reg(colorNames[i], "warna color tema aksen latar tombol hsv", colorIcons[i], curSec, r, false)
        }
        picker.onLive = { col -> if (pickTarget >= 0) dots[pickTarget].setColor(col) }                  // pratinjau langsung di bulatan
        picker.onDone = { col -> if (pickTarget >= 0) { saveColor(pickTarget, col); rebuildPanel() } }  // simpan, lalu gambar ulang menu
        if (pickTarget >= 0) picker.load(colorOf(pickTarget), presets[pickTarget])
        markRows()
        setBody.addView(picker, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val resetBtn = btn(Ic.REPEAT, "Kembalikan warna awal", cDark, cBtnText, 12f) { prefs.resetUiColors(); pickTarget = -1; rebuildPanel("Warna dikembalikan ke bawaan.") }
        setBody.addView(resetBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        reg("Kembalikan warna awal", "reset default bawaan warna", Ic.REPEAT, curSec, resetBtn, false)

        section("Kamu main sebagai")
        reg("Kamu main sebagai", "sisi putih hitam auto warna bidak side terbalik", Ic.DOT_W, curSec, secViews["Kamu main sebagai"]!!, false)
        val seg = LinearLayout(this)
        for (i in 0..2) {
            val chip = btn(Ic.NONE, "", cDark, cBtnText, 12f) {
                if (!busy) { prefs.mode = i; clearSuggestion(); applyBoard() }
            }
            chip.setPadding(dp(4), dp(8), dp(4), dp(8))
            sideChips.add(chip)
            seg.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i < 2) marginEnd = dp(5) })
        }
        setBody.addView(seg)

        section("Jumlah panah")
        reg("Jumlah panah", "arrow 1 2 3 alternatif saran", Ic.ARR_R, curSec, secViews["Jumlah panah"]!!, false)
        val cntChips = ArrayList<IconLabel>()
        val cntNames = arrayOf("1 saja", "2 panah", "3 panah")
        fun paintCnt() {
            cntChips.forEachIndexed { i, v ->
                val on = prefs.count == i + 1
                v.set(Ic.NONE, cntNames[i], if (on) cInk else cBtnText)
                (v.background as SkinDrawable).setColor(if (on) cAccent else cDark)
            }
        }
        val cntSeg = LinearLayout(this)
        for (i in 0..2) {
            val chip = btn(Ic.NONE, "", cDark, cBtnText, 12f) {
                if (!busy) {
                    prefs.count = i + 1
                    lastArrows = emptyList(); lastBoard = ""
                    clearSuggestion(); paintCnt()
                }
            }
            chip.setPadding(dp(4), dp(8), dp(4), dp(8))
            cntChips.add(chip)
            cntSeg.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i < 2) marginEnd = dp(5) })
        }
        paintCnt()
        setBody.addView(cntSeg)
        setBody.addView(text("1 = terbaik saja, 2 = plus alternatif, 3 = semua alternatif", 10.5f, cMuted).apply { setPadding(dp(2), dp(4), 0, 0) })


        section("Permainan")
        swRow(Ic.PLAY, "Mode Main otomatis saat mulai", { prefs.autoPlay }, { prefs.autoPlay = it })
        swRow(Ic.MINUS, "Tutup menu otomatis setelah saran", { prefs.autoClose }, { prefs.autoClose = it })
        swRow(Ic.CROWN, "Fast Checkmate", { prefs.fastMate }, { prefs.fastMate = it }) {
            lastArrows = emptyList(); lastBoard = ""          // saran lama dibuang supaya hasil berikutnya memakai pengaturan baru
            clearSuggestion()
            tip(if (prefs.fastMate) "Fast Checkmate ON: mat paksa dicari lebih dulu, mat yang ketemu selalu menang atas langkah lain." else "Fast Checkmate OFF.")
        }
        swRow(Ic.REPEAT, "Avoid draws", { prefs.avoidDraws }, { prefs.avoidDraws = it }) {
            lastArrows = emptyList(); lastBoard = ""; clearSuggestion()
        }
        // elo: ketuk untuk ganti level
        val eloSteps = intArrayOf(0, 400, 800, 1200, 1600, 2000, 2400)
        val eloVal = TextView(this).apply {
            textSize = 12f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        fun paintElo() {
            val on = prefs.elo > 0
            eloVal.text = if (on) prefs.elo.toString() else "OFF"
            eloVal.setTextColor(if (on) cInk else cBtnMuted)
            eloVal.background = box(if (on) cAccent else cDark, 10)
        }
        paintElo()
        val eloRow = rowBox()
        eloRow.setOnClickListener {
            val i = eloSteps.indexOf(prefs.elo)
            prefs.elo = eloSteps[(i + 1) % eloSteps.size]
            lastArrows = emptyList(); lastBoard = ""; clearSuggestion(); paintElo()
            tip(if (prefs.elo == 0) "Elo OFF: engine pakai kekuatan penuh." else "Elo ${prefs.elo}: langkah dipilih seperti pemain level itu, bisa sengaja kurang tepat.")
        }
        eloRow.addView(IconLabel(this, Ic.GAUGE, "Type your elo", 12f, cText, 18, false), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        eloRow.addView(eloVal, LinearLayout.LayoutParams(-2, -2))
        setBody.addView(eloRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        reg("Type your elo", "elo level kekuatan rating lemah manusia batas", Ic.GAUGE, curSec, eloRow, false)

        section("Mode lawan")
        seg("Lawan kamu", arrayOf("Bot atau teman", "Orang lain (online)"), { if (humanOpp) 1 else 0 }) {
            humanOpp = it == 1; humanNoted = false
            lastArrows = emptyList(); lastBoard = ""; clearSuggestion(); arrows.clearArrows(); arrows.setBoxes(emptyList())
            say(if (humanOpp) "Orang lain (online): panah saran dimatikan. Penilaian langkah dan Review tetap jalan." else "Bot atau teman: saran langkah penuh.")
        }

        section("Belajar bidak")
        val manBtn = btn(Ic.LEARN, "Belajar manual (bisa di tengah game)", cDark, cBtnText, 13f) { setOpen(false); main.postDelayed({ manualLearn() }, 250) }
        setBody.addView(manBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        reg("Belajar manual", "learn tandai bidak templat tengah game manual tema", Ic.LEARN, curSec, manBtn, false)

        section("Pembukaan")
        swRow(Ic.BOOK, "Gambit Alien (Caro-Kann)", { alienOn }, { alienOn = it }) {
            lastArrows = emptyList(); lastBoard = ""; clearSuggestion()
            tip(if (alienOn) "Gambit Alien ON: saat kamu Putih dan lawan membalas 1.e4 c6, panah 1 mengikuti buku Alien (e4, d4, Nc3, Nxe4, Ng5, lalu Nxf7). Di luar buku, engine biasa." else "Gambit Alien OFF.")
        }

        section("Analisis dan tampilan")
        swRow(Ic.KNIGHT, "Koordinat di ikon kuda", { prefs.coords }, { prefs.coords = it }) {
            syncCoord()
            tip(if (prefs.coords) "Koordinat langkah saran tampil menempel di kanan ikon kuda." else "Koordinat di ikon kuda dimatikan.")
        }
        swRow(Ic.STAR, "Ikon penilaian langkah", { prefs.icons }, { prefs.icons = it }) { if (!prefs.icons) arrows.setBadge(null) }
        swRow(Ic.BELL, "Peringatan lawan salah langkah", { prefs.oppAlert }, { prefs.oppAlert = it })
        swRow(Ic.REPEAT, "Prediksi lawan (siapkan jawaban)", { prefs.ponder }, { prefs.ponder = it }) { ponderGen++; PonderCache.clear() }
        swRow(Ic.GAUGE, "Eval dan garis terbaik", { prefs.showLine }, { prefs.showLine = it })
        swRow(Ic.TARGET, "Kotak Best / Mid / Worst", { prefs.boxes }, { prefs.boxes = it }) {
            arrows.setBoxes(emptyList()); lastBoxes = emptyList()
            tip("Berlaku mulai analisis berikutnya. Semua langkah dinilai, jadi sedikit lebih lama.")
        }
        swRow(Ic.SPARK, "Brilliant ideas (cari pengorbanan)", { prefs.brilliant }, { prefs.brilliant = it }) {
            tip("Berlaku mulai analisis berikutnya. Semua langkah diperiksa, jadi sedikit lebih lama.")
        }

        section("Performa")
        swRow(Ic.LEAF, "Eco mode (lebih dingin)", { prefs.eco }, { prefs.eco = it })

        section("Rekam")
        swRow(Ic.REC, "Rekam layar (tanpa suara)", { rec != null }, { toggleRec(it) })

        section("Aplikasi")
        val stopBtn = btn(Ic.CLOSE, "Hentikan Chess Helper", 0xFFB3363B.toInt(), Color.WHITE, 13f) { showConfirm(true) }
        setBody.addView(stopBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        reg("Hentikan Chess Helper", kwFor("Hentikan"), Ic.CLOSE, curSec, stopBtn, false)

        setScroll = ThumbScroll(this, 0, cMuted, cAccent, 10, 0f).apply {
            isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(setBody)
        }
        val backBtn = iconBtn(Ic.ARR_L, cBtnText) { showPage(false) }.apply { background = box(cDark, 16).apply { setStroke(dp(1), cEdge) } }
        val subHead = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(2)) }
        subHead.addView(backBtn, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(10) })
        subHead.addView(text("Pengaturan", 15f, cText).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
        settingsHint = text("", 11f, cAccentTxt).apply { setPadding(dp(2), dp(6), 0, 0); maxLines = 3; visibility = View.GONE }
        val setPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        setPage.addView(subHead)
        setPage.addView(setScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setPage.addView(settingsHint, LinearLayout.LayoutParams(-1, -2))
        pageSet = setPage
        pageSet.visibility = View.GONE

        // ---------- halaman cari fitur ----------
        searchBox = EditText(this).apply {
            hint = "Cari fitur (elo, warna, panah, mat...)"
            textSize = 13f; setTextColor(cText); setHintTextColor(cMuted)
            isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            background = box(cSoft, 12).apply { setStroke(dp(1), cEdge) }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(e: Editable?) { fillSearch(e?.toString() ?: "") }
                override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            })
            setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEARCH) { try { imm().hideSoftInputFromWindow(windowToken, 0) } catch (_: Exception) {}; true } else false }
        }
        searchList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val searchTop = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        searchTop.addView(searchBox, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        searchTop.addView(iconBtn(Ic.CLOSE, cBtnText) { showSearch(false) }.apply {
            background = box(cDark, 16).apply { setStroke(dp(1), cEdge) }; setPadding(dp(7), dp(7), dp(7), dp(7))
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        searchTopV = searchTop
        val searchPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; minimumHeight = dp(230); clipChildren = false }
        searchPage.addView(searchTop)
        searchPage.addView(ThumbScroll(this, dp(260), cMuted, cAccent, 10, 0f).apply {
            isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(searchList)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        pageSearch = searchPage
        pageSearch.visibility = View.GONE

        pages = FrameLayout(this).apply { clipChildren = false }   // pegangan scroll boleh keluar tepi kanan halaman
        pages.addView(pageMain, FrameLayout.LayoutParams(-1, -2))
        pages.addView(pageSet, FrameLayout.LayoutParams(-1, pageH))
        pages.addView(pageSearch, FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(2), dp(12), dp(14))
            clipChildren = false; clipToPadding = false
        }
        content.addView(gripWrap, LinearLayout.LayoutParams(-1, dp(14)))
        content.addView(head)
        content.addView(pages, LinearLayout.LayoutParams(-1, -2))
        // teks langkah di bawah menu: muncul saat menu terbuka, menu memanjang mengikuti tinggi teksnya
        coordFoot = TextView(this).apply {
            gravity = Gravity.CENTER; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; maxLines = 3
            setPadding(dp(12), dp(9), dp(12), dp(9)); visibility = View.GONE
        }
        footFull = 0
        styleFoot()
        content.addView(coordFoot, LinearLayout.LayoutParams(-1, 0))

        panel = object : FrameLayout(this) {
            private var tx = 0f; private var ty = 0f
            override fun dispatchTouchEvent(e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { tx = e.rawX; ty = e.rawY }
                // hanya ketukan (bukan geser/scroll) yang berbunyi
                if (e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - e.downTime < 400 &&
                    Math.hypot((e.rawX - tx).toDouble(), (e.rawY - ty).toDouble()) < dp(10)) ClickSound.play()
                return super.dispatchTouchEvent(e)
            }
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (onSearch && e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) showSearch(false); return true }
                return super.dispatchKeyEvent(e)
            }
        }
        panel.alpha = panelA()
        panel.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob ->
            // tinggi menu berubah (hasil saran muncul/hilang): taruh ulang supaya tidak keluar layar
            if (open && !pageAnimating && ob - ot != b - t && ob - ot > 0) panel.post { placePanel() }
        }
        panel.addView(panelBg, FrameLayout.LayoutParams(-1, -1))
        panel.addView(content, FrameLayout.LayoutParams(-1, -2))
        buildConfirm()
        panel.addView(confirmLayer, FrameLayout.LayoutParams(-1, -1))
        panel.clipToOutline = true
        panel.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, 20 * dens) }
        }

        showSide()
        paintAutoBtn()
        paintSearch()
        refreshGuide()
        panelLp = WindowManager.LayoutParams(
            panelW, WindowManager.LayoutParams.WRAP_CONTENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT
        )
        panelLp.gravity = Gravity.TOP or Gravity.START
        if (blurOn) {   // Android 12+: kaburkan isi layar di belakang menu kaca
            panelLp.flags = panelLp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            panelLp.blurBehindRadius = dp(22)
        }
        panel.visibility = View.GONE
        wm.addView(panel, panelLp)
    }

    private fun bubSz() = dp(prefs.bubbleDp)
    private fun panelA() = prefs.uiAlpha

    /** Ukuran ikon melayang diganti langsung tanpa membangun ulang. */
    private fun applyBubbleSize() {
        if (!::bubble.isInitialized) return
        val sz = bubSz()
        bubbleLp.width = sz; bubbleLp.height = sz
        coordLp.height = sz; styleCoord()   // pil selalu setinggi ikon
        bubbleLp.x = bubbleLp.x.coerceIn(0, maxOf(0, sw - sz)); bubbleLp.y = bubbleLp.y.coerceIn(0, maxOf(0, sh - sz))
        try { wm.updateViewLayout(bubble, bubbleLp) } catch (_: Exception) {}
        prefs.bubX = bubbleLp.x; prefs.bubY = bubbleLp.y
        placeCoord()
        if (open) placePanel()
    }

    /** Gambar ulang menu dengan tema/warna baru. Keadaan menu (terbuka, halaman Pengaturan, posisi gulir) dipertahankan. */
    private fun rebuildPanel(hint: String? = null) {
        main.post {
            val wasOpen = open; val wasSet = onSettings
            val sy = if (::setScroll.isInitialized) setScroll.scrollY else 0
            panel.animate().cancel(); staggerAnim?.cancel()
            if (onSearch) { onSearch = false; try { imm().hideSoftInputFromWindow(searchBox.windowToken, 0) } catch (_: Exception) {} }
            try { wm.removeView(panel) } catch (_: Exception) {}
            onSettings = false
            buildPanel()
            if (::bubble.isInitialized) { bubbleRing?.let { it.color = cAccent; it.invalidateSelf() }; styleCoord() }
            if (wasOpen) {
                panel.visibility = View.VISIBLE
                if (wasSet) {
                    onSettings = true
                    pageMain.visibility = View.GONE; pageSet.visibility = View.VISIBLE; paintGear()
                    setScroll.post { setScroll.scrollTo(0, sy) }
                }
                placePanel(); panel.post { placePanel() }
            }
            if (hint != null) tip(hint)
        }
    }


    /** Warna pil koordinat mengikuti warna aksen. */
    private var coordTextColor = Color.WHITE
    private fun styleCoord() {
        val p = coordPill ?: return
        p.background = PillDrawable(0xFF14201C.toInt(), cAccent, dp(2).toFloat())   // ujung dalam rata dan tanpa garis: menyatu dengan ikon
        coordTextColor = if (lum(cAccent) > 0.35f) cAccent else Color.WHITE
        p.setTextColor(coordTextColor)
        styleFoot()
        placeCoord()
    }

    private fun styleFoot() {
        val f = coordFoot ?: return
        f.background = GradientDrawable().apply { setColor(0xFF14201C.toInt()); setStroke(dp(2), cAccent); cornerRadius = dp(14).toFloat() }
        f.setTextColor(coordTextColor)
    }

    /** Teks langkah di bawah menu saat menu terbuka. Tinggi barisnya dianimasikan, jadi menu memanjang pelan mengikuti teks dan menyusut lagi saat teks hilang. */
    private fun syncFoot() {
        val f = coordFoot ?: return
        if (!::panelLp.isInitialized) return
        val want = open && prefs.coords && coordText.isNotEmpty()
        val lp = f.layoutParams as? LinearLayout.LayoutParams ?: return
        var target = 0
        if (want) {
            f.text = coordText
            f.measure(View.MeasureSpec.makeMeasureSpec(panelLp.width - dp(26), View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            target = f.measuredHeight; footFull = target
        }
        val from = lp.height.coerceAtLeast(0)
        if (from == target) { if (target == 0) f.visibility = View.GONE; return }
        footAnim?.cancel()
        if (target > 0) f.visibility = View.VISIBLE
        footAnim = ValueAnimator.ofInt(from, target).apply {
            duration = 300; interpolator = Ease.dec
            addUpdateListener { a ->
                val h = a.animatedValue as Int
                val k = if (footFull > 0) (h / footFull.toFloat()).coerceIn(0f, 1f) else 0f
                lp.height = h; lp.topMargin = (dp(8) * k).toInt(); f.alpha = k
                f.layoutParams = lp
                if (open) placePanel()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(an: android.animation.Animator) { if (target == 0) f.visibility = View.GONE }
            })
            start()
        }
    }

    /** Pil tampil hanya kalau fitur menyala, ada saran, dan ikon kuda sedang terlihat. */
    private fun syncCoord() {
        val p = coordPill ?: return
        val show = prefs.coords && coordText.isNotEmpty() && ::bubble.isInitialized && bubble.visibility == View.VISIBLE
        p.visibility = if (show) View.VISIBLE else View.GONE
        if (::bubble.isInitialized) bubble.elevation = if (show) 0f else dp(6).toFloat()
        if (show) placeCoord() else bubbleRing?.let { it.leftA = 1f; it.rightA = 1f; it.invalidateSelf() }
        syncFoot()
    }

    /** Isi koordinat (null = kosong/sembunyi). Panggil dari thread utama. */
    private fun setCoord(t: String?) {
        coordText = t ?: ""
        coordPill?.text = coordText
        syncCoord()
    }

    private var coordRight = true            // sisi pil sekarang (true = kanan ikon)
    private var coordAnim: ValueAnimator? = null
    private var coordP = 0f                  // kemajuan geser sisi 0..1
    private var coordTo = true               // sisi tujuan saat menggeser
    private var dragSpeed = 0f               // kecepatan geser ikon, dp per detik (dihaluskan)

    /** Lama geser pil ke sisi lain: makin cepat ikon didorong ke tepi layar, makin cepat pilnya pindah (260 ms sampai 1,1 detik). */
    private fun coordSlideMs(): Long {
        if (dragSpeed <= 1f) return 650L
        val k = ((dragSpeed - 100f) / 1900f).coerceIn(0f, 1f)
        return (1100f + (260f - 1100f) * k).toLong()
    }

    /**
     * Pil di kanan ikon. Begitu ujungnya mentok tepi layar (tidak muat lagi), pil bergeser pelan menembus ikon ke sisi kiri
     * (teks memudar di tengah jalan), lalu sebaliknya. Ujung dalamnya bersembunyi di bawah ikon, tingginya sama dengan ikon,
     * jadi garis tepi keduanya menyambung.
     */
    private fun placeCoord() {
        val p = coordPill ?: return
        if (!::bubbleLp.isInitialized || p.visibility != View.VISIBLE) return
        val bs = bubbleLp.width; val inner = bs / 2 + dp(4); val outer = dp(14)
        val spec = View.MeasureSpec.UNSPECIFIED
        p.setPadding(inner, 0, outer, 0); p.measure(spec, spec)
        val w = p.measuredWidth
        val fitsR = bubbleLp.x + bs / 2 + w <= sw
        val fitsL = bubbleLp.x + bs / 2 - w >= 0
        if (coordAnim == null) {
            val keep = if (coordRight) (fitsR || !fitsL) else !(fitsL || !fitsR)
            if (!keep) {   // sisi sekarang tidak muat lagi: geser ke sisi lain
                coordTo = !coordRight
                coordP = 0f
                coordAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = coordSlideMs(); interpolator = android.view.animation.LinearInterpolator()
                    addUpdateListener { a -> coordP = a.animatedValue as Float; layoutCoord(w) }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(an: android.animation.Animator) {
                            coordRight = coordTo; coordP = 0f; coordAnim = null
                            p.setTextColor(coordTextColor); layoutCoord(w)
                        }
                    })
                    start()
                }
            }
        }
        layoutCoord(w)
    }

    /** Pasang pil menurut sisi dan kemajuan geser saat ini. */
    private fun layoutCoord(w: Int) {
        val p = coordPill ?: return
        val bs = bubbleLp.width; val inner = bs / 2 + dp(4); val outer = dp(14)
        val xr = bubbleLp.x + bs / 2
        val xl = maxOf(0, bubbleLp.x + bs / 2 - w)
        val moving = coordAnim != null
        val e = coordP * coordP * (3f - 2f * coordP)
        val from = if (coordRight) xr else xl; val to = if (coordRight) xl else xr
        coordLp.x = if (moving) (from + (to - from) * e).toInt() else from
        // padding: sisi dalam (di bawah ikon) mengikuti sisi pil; saat bergeser, ganti di tengah jalan sementara teks memudar
        val rightNow = if (moving && coordP >= 0.5f) coordTo else coordRight
        p.setPadding(if (rightNow) inner else outer, 0, if (rightNow) outer else inner, 0)
        if (moving) {
            val a = Math.abs(2f * coordP - 1f)
            p.setTextColor(Color.argb((255 * a).toInt(), Color.red(coordTextColor), Color.green(coordTextColor), Color.blue(coordTextColor)))
        }
        (p.background as? PillDrawable)?.let { it.innerLeft = rightNow; it.invalidateSelf() }
        // cincin ikon: separuh yang tertutup pil disembunyikan (saat bergeser, memudar bergantian)
        val rPres = if (moving) (if (coordRight) 1f - e else e) else (if (coordRight) 1f else 0f)
        bubbleRing?.let { it.rightA = 1f - rPres; it.leftA = rPres; it.invalidateSelf() }
        coordLp.width = w
        coordLp.height = bs
        coordLp.y = bubbleLp.y
        try { wm.updateViewLayout(p, coordLp) } catch (_: Exception) {}
    }

    /** Kotak layar yang ditutup pil (null kalau pil tidak terlihat). */
    private fun coordBox(): Rect? {
        val p = coordPill ?: return null
        if (p.visibility != View.VISIBLE) return null
        return Rect(coordLp.x, coordLp.y, coordLp.x + coordLp.width, coordLp.y + coordLp.height)
    }

    /** Koordinat langkah untuk pil: "e2 → e4", rokade "O-O", promosi "e7 → e8=Q". */
    private fun coordOf(b: CharArray, m: Move): String {
        val castle = b[m.f].lowercaseChar() == 'k' && Math.abs((m.t and 7) - (m.f and 7)) == 2
        return if (castle) (if ((m.t and 7) > 4) "O-O" else "O-O-O")
            else sq(m.f) + " \u2192 " + sq(m.t) + (if (m.pr != ' ') "=" + m.pr.uppercaseChar() else "")
    }

    /** Isi baru masuk: memudar sambil naik sedikit (halus, seperti notifikasi sistem). */
    private fun softIn(v: View, delay: Long = 0L) {
        v.animate().cancel()
        v.alpha = 0f; v.translationY = dp(5).toFloat()
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(280).setInterpolator(Ease.dec)
            .withEndAction { v.animate().setStartDelay(0) }.start()
    }

    /** Titik tumpu animasi menu = ikon melayang, jadi menu terasa "tumbuh" dari ikon dan mengecil kembali ke ikon. */
    private fun panelPivot() {
        val w = if (panel.width > 0) panel.width else panelLp.width
        if (prefs.panX >= 0 && prefs.panY >= 0) { panel.pivotX = w / 2f; panel.pivotY = panel.height / 2f; return }
        val cx = bubbleLp.x + bubbleLp.width / 2f - panelLp.x
        panel.pivotX = cx.coerceIn(0f, w.toFloat())
        panel.pivotY = if (panelLp.y >= bubbleLp.y) 0f else panel.height.toFloat()
    }

    /** Menu diangkat saat digeser: tanpa skala (skala membuat garis tepi terpotong tepi jendela), cukup garis tepi bercahaya dan opak penuh. */
    private fun panelDragStart() {
        panel.animate().cancel(); glideAnim?.cancel()
        panel.scaleX = 1f; panel.scaleY = 1f
        try { panel.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) } catch (_: Exception) {}
        panelBg.liftTo(true)
        if (::gripBar.isInitialized) gripBar.background = box(cAccent, 3)
        panel.animate().alpha(1f).setStartDelay(0).setDuration(160).setInterpolator(Ease.std).start()
    }

    private fun panelDragEnd() {
        panel.animate().cancel()
        panelBg.liftTo(false)
        if (::gripBar.isInitialized) gripBar.background = box(cEdge2, 3)
        panel.animate().alpha(panelA()).setStartDelay(0).setDuration(300).setInterpolator(Ease.dec).start()
    }

    /** Kembalikan menu ke dekat ikon melayang dengan gerakan meluncur. */
    private fun resetPanelPos() {
        prefs.panX = -1; prefs.panY = -1
        val x0 = panelLp.x; val y0 = panelLp.y
        placePanel()
        val x1 = panelLp.x; val y1 = panelLp.y
        if (x0 == x1 && y0 == y1) return
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380; interpolator = Ease.dec
            addUpdateListener { a ->
                val p = a.animatedValue as Float
                panelLp.x = (x0 + (x1 - x0) * p).toInt(); panelLp.y = (y0 + (y1 - y0) * p).toInt()
                try { wm.updateViewLayout(panel, panelLp) } catch (_: Exception) {}
            }
            start()
        }
    }

    /** Taruh menu di dekat ikon, di bawahnya kalau muat, kalau tidak di atasnya. */
    private fun placePanel(glide: Boolean = false) {
        if (gliding && !glide) return
        val bs = bubbleLp.width
        val ph = if (panel.height > 0) panel.height else (200 * dens).toInt()
        val custom = prefs.panX >= 0 && prefs.panY >= 0
        val tx = (if (custom) prefs.panX else bubbleLp.x).coerceIn(0, maxOf(0, sw - panelLp.width))
        val below = bubbleLp.y + bs + (6 * dens).toInt()
        val ty = if (onSearch) dp(48) else if (custom) prefs.panY.coerceIn(0, maxOf(0, sh - ph)) else if (below + ph <= sh) below else maxOf(0, bubbleLp.y - ph - (6 * dens).toInt())
        glideAnim?.cancel()
        if (glide && panel.visibility == View.VISIBLE && (tx != panelLp.x || ty != panelLp.y)) {
            val x0 = panelLp.x; val y0 = panelLp.y
            gliding = true
            glideAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 340L; interpolator = Ease.dec
                addUpdateListener { a ->
                    val f = a.animatedValue as Float
                    panelLp.x = (x0 + (tx - x0) * f).toInt(); panelLp.y = (y0 + (ty - y0) * f).toInt()
                    try { wm.updateViewLayout(panel, panelLp) } catch (_: Exception) {}
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) { cancelled = true }
                    override fun onAnimationEnd(animation: Animator) {
                        gliding = false
                        if (!cancelled && open) placePanel()   // rapikan sekali lagi kalau ukuran menu berubah selama meluncur
                    }
                })
                start()
            }
        } else {
            gliding = false
            panelLp.x = tx; panelLp.y = ty
            try { wm.updateViewLayout(panel, panelLp) } catch (_: Exception) {}
        }
    }

    private fun setOpen(v: Boolean) {
        if (!v && onSearch) showSearch(false)
        open = v
        if (::confirmLayer.isInitialized && confirmLayer.visibility == View.VISIBLE) { confirmLayer.animate().cancel(); confirmLayer.visibility = View.GONE }
        panel.animate().cancel()
        if (v) {
            if (onSettings) snapToMain()          // selalu mulai dari halaman utama
            // ikon melayang menyusut dan memudar saat menu terbuka
            bubbleGone = true
            (bubble as? KudaView)?.hush()
            bubble.animate().cancel()
            bubble.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).setStartDelay(0).setDuration(200).setInterpolator(Ease.acc).start()
            coordPill?.animate()?.cancel(); coordPill?.animate()?.alpha(0f)?.setDuration(200)?.start()
            placePanel(); panelPivot()
            panel.alpha = 0f; panel.scaleX = 0.82f; panel.scaleY = 0.82f
            panel.visibility = View.VISIBLE
            panel.animate().alpha(panelA()).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(1.15f)).start()
            panel.post { placePanel(); panelPivot() } // ukuran asli baru diketahui setelah tampil
            stagger(mainBody)
            syncFoot()
        } else {
            syncFoot()
            // ikon melayang muncul lagi saat menu menutup
            bubbleGone = false
            bubble.animate().cancel()
            bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(90).setDuration(320).setInterpolator(Ease.dec)
                .withEndAction { bubble.animate().setStartDelay(0) }.start()
            coordPill?.animate()?.cancel(); coordPill?.animate()?.alpha(1f)?.setDuration(260)?.start()
            panelPivot()
            panel.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setStartDelay(0).setDuration(190).setInterpolator(Ease.acc).withEndAction {
                if (!open) { panel.visibility = View.GONE; panel.alpha = panelA(); panel.scaleX = 1f; panel.scaleY = 1f }
            }.start()
        }
    }

    /** Isi halaman muncul satu per satu (naik sambil memudar masuk). Satu animator untuk semua, jadi tidak mengganggu efek tekan tombol. */
    private fun stagger(c: LinearLayout) {
        staggerAnim?.cancel()
        val n = c.childCount
        if (n == 0) return
        val delay = 70f; val step = 35f; val dur = 380f
        val total = delay + (n - 1) * step + dur
        val rise = dp(8).toFloat()
        for (i in 0 until n) { c.getChildAt(i).alpha = 0f; c.getChildAt(i).translationY = rise }
        staggerAnim = ValueAnimator.ofFloat(0f, total).apply {
            duration = total.toLong(); interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                for (i in 0 until c.childCount) {
                    val p = ((t - delay - i * step) / dur).coerceIn(0f, 1f)
                    val e = Ease.dec.getInterpolation(p)
                    val ch = c.getChildAt(i)
                    ch.alpha = e; ch.translationY = rise * (1f - e); ch.translationX = -rise * 2f * (1f - e)
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    for (i in 0 until c.childCount) { c.getChildAt(i).alpha = 1f; c.getChildAt(i).translationY = 0f; c.getChildAt(i).translationX = 0f }
                }
            })
            start()
        }
    }

    /** Pindah halaman: ke Pengaturan = geser ke kanan, kembali = geser ke kiri. Latar menu ikut memanjang (ke Pengaturan) atau memendek (kembali). */
    private fun showPage(toSettings: Boolean) {
        if (onSettings == toSettings) return
        if (::confirmLayer.isInitialized && confirmLayer.visibility == View.VISIBLE) showConfirm(false)
        onSettings = toSettings
        paintGear()
        val w = (if (pages.width > 0) pages.width else panelLp.width).toFloat()
        val inV = if (toSettings) pageSet else pageMain
        val outV = if (toSettings) pageMain else pageSet

        // tinggi tujuan dihitung sebelum halaman diganti
        val h0 = pages.height
        var h1 = 0
        if (pages.width > 0 && h0 > 0 && panel.visibility == View.VISIBLE) {
            h1 = if (toSettings) pageSet.layoutParams.height else {
                pageMain.measure(
                    View.MeasureSpec.makeMeasureSpec(pages.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                pageMain.measuredHeight
            }
        }

        inV.animate().cancel(); outV.animate().cancel()
        if (toSettings) setScroll.scrollTo(0, 0)
        inV.visibility = View.VISIBLE
        inV.translationX = if (toSettings) w * 0.6f else -w * 0.25f
        inV.alpha = 0f; inV.scaleX = 0.94f; inV.scaleY = 0.94f
        inV.animate().translationX(0f).alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(380).setInterpolator(Ease.dec).start()
        outV.animate().translationX(if (toSettings) -w * 0.25f else w * 0.6f).alpha(0f).setStartDelay(0).setDuration(240).setInterpolator(Ease.std)
            .withEndAction { if (onSettings == toSettings) outV.visibility = View.GONE }.start()

        pagesAnim?.cancel()
        val lp = pages.layoutParams
        if (h1 > 0 && h1 != h0) {
            pageAnimating = true
            lp.height = h0; pages.layoutParams = lp
            pagesAnim = ValueAnimator.ofInt(h0, h1).apply {
                duration = 420L; interpolator = Ease.dec
                addUpdateListener { a ->
                    lp.height = a.animatedValue as Int; pages.layoutParams = lp
                    panel.invalidateOutline()
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) { cancelled = true }
                    override fun onAnimationEnd(animation: Animator) {
                        if (cancelled) return
                        lp.height = -2; pages.layoutParams = lp   // kembali setinggi isi
                        pageAnimating = false
                        panel.invalidateOutline()
                        if (open) placePanel(true)
                    }
                })
                start()
            }
        } else {
            lp.height = -2; pages.layoutParams = lp
            pageAnimating = false
        }
    }

    /** Kartu konfirmasi berhenti: "Yakin berhenti?" dengan tombol Batal dan Yakin berhenti. */
    private fun buildConfirm() {
        confirmCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = box(withAlpha(mixColor(cPanel, cText, 0.10f), 0xFF), 18).apply { setStroke(dp(1), cEdge2) }
            setPadding(dp(16), dp(16), dp(16), dp(14)); isClickable = true
        }
        confirmCard.addView(WarnIcon(this, 0xFFE9B949.toInt()), LinearLayout.LayoutParams(dp(30), dp(30)))
        confirmCard.addView(text("Yakin berhenti?", 16f, cText).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
        confirmCard.addView(text("Menu, panah, dan perekaman layar akan dihentikan. Buka lagi dari aplikasi Chess Helper.", 11.5f, cSub)
            .apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.1f) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        val row = LinearLayout(this)
        row.addView(btn(Ic.ARR_L, "Batal", cDark, cBtnText, 12.5f) { showConfirm(false) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        row.addView(btn(Ic.CLOSE, "Yakin berhenti", 0xFFB3363B.toInt(), Color.WHITE, 12.5f) {
            // menu disembunyikan, notif pulau pamit sebentar, baru layanan berhenti (pulau ikut hilang bersama layanan)
            panel.visibility = View.GONE; bubble.visibility = View.GONE
            island.show("Chess Helper dihentikan", false, 500)
            main.postDelayed({ stopSelf() }, island.lastTotalMs.toLong())
        }, LinearLayout.LayoutParams(0, -2, 1.25f))
        confirmCard.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        confirmLayer = FrameLayout(this).apply {
            visibility = View.GONE; isClickable = true
            setBackgroundColor(0xA6000000.toInt())
            setOnClickListener { showConfirm(false) }   // ketuk di luar kartu = Batal
        }
        confirmLayer.addView(confirmCard, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { setMargins(dp(18), 0, dp(18), 0) })
    }

    /** Tampilkan/sembunyikan kartu konfirmasi dengan animasi: latar gelap memudar, kartu naik sambil membesar. */
    private fun showConfirm(on: Boolean) {
        if (!::confirmLayer.isInitialized) return
        confirmLayer.animate().cancel(); confirmCard.animate().cancel()
        if (on) {
            confirmLayer.alpha = 0f; confirmLayer.visibility = View.VISIBLE
            confirmCard.alpha = 0f; confirmCard.scaleX = 0.9f; confirmCard.scaleY = 0.9f; confirmCard.translationY = dp(18).toFloat()
            confirmLayer.animate().alpha(1f).setStartDelay(0).setDuration(200).setInterpolator(Ease.std).start()
            confirmCard.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setStartDelay(40).setDuration(420).setInterpolator(android.view.animation.OvershootInterpolator(1.4f))
                .withEndAction { confirmCard.animate().setStartDelay(0) }.start()
        } else {
            confirmCard.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).translationY(dp(10).toFloat()).setStartDelay(0).setDuration(170).setInterpolator(Ease.acc).start()
            confirmLayer.animate().alpha(0f).setStartDelay(0).setDuration(200).setInterpolator(Ease.std)
                .withEndAction { confirmLayer.visibility = View.GONE }.start()
        }
    }

    /** Kembali ke halaman utama tanpa animasi (dipakai saat menu dibuka lagi). */
    private fun snapToMain() {
        onSettings = false
        paintGear()
        pageMain.animate().cancel(); pageSet.animate().cancel()
        pageMain.visibility = View.VISIBLE; pageMain.translationX = 0f; pageMain.alpha = 1f; pageMain.scaleX = 1f; pageMain.scaleY = 1f
        pageSet.visibility = View.GONE; pageSet.translationX = 0f; pageSet.alpha = 1f; pageSet.scaleX = 1f; pageSet.scaleY = 1f
    }

    /** Catatan kecil di bawah halaman Pengaturan: dimatikan supaya menu tetap pendek (fungsi dibiarkan agar pemanggilnya tidak berubah). */
    @Suppress("UNUSED_PARAMETER")
    private fun tip(t: String) {}

    private fun showSide() {
        if (sideChips.isEmpty()) return
        val kinds = arrayOf(Ic.AUTO, Ic.DOT_W, Ic.DOT_B)
        val names = arrayOf(if (prefs.white) "Auto (P)" else "Auto (H)", "Putih", "Hitam")
        sideChips.forEachIndexed { i, v ->
            val on = i == prefs.mode
            val fg = if (on) cInk else cBtnText
            v.set(kinds[i], names[i], fg)
            (v.background as SkinDrawable).setColor(if (on) cAccent else cDark)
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
            if (status.text.toString() != head) { status.text = head; softIn(status) }   // pesan sama tidak kedip lagi
            status.setOnClickListener {
                if (detail.isNotEmpty()) status.text = if (status.text.toString() == head) head + "\n" + detail else head
            }
            if (!open && !autoMode) {
                val line = head.lineSequence().first().take(140)
                val bad = line.contains("Belum") || line.contains("Gagal") || line.contains("janggal") || line.contains("Atur ") || line.contains("mustahil") || line.contains("gagal")
                island.show(line, bad)
            }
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
            status.text = note; softIn(status)
            status.setOnClickListener { status.text = if (status.text.toString() == note) note + "\n" + detail else note }
            setCoord(res.firstOrNull()?.let { coordOf(b, it.m) })
            res.forEachIndexed { k, r ->
                val mate = Score.isMate(r.score)
                val pct = Score.winPct(r.score).coerceIn(2, 100)
                val col = prefs.color(k)
                val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                head.addView(badge(b[r.m.f], col), LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) })
                head.addView(TextView(this).apply {
                    text = moveBody(b, r.m); textSize = if (k == 0) 17f else 14f
                    setTextColor(cText); typeface = Typeface.DEFAULT_BOLD
                }, LinearLayout.LayoutParams(0, -2, 1f))
                head.addView(TextView(this).apply {
                    text = if (mate) "Mat ${Score.mateIn(r.score)}" else "${Score.winPct(r.score)}%"
                    textSize = 14f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (mate) cAccentTxt else cSub)
                })
                val track = LinearLayout(this).apply {
                    background = GradientDrawable().apply { setColor(cDark); cornerRadius = dp(3).toFloat() }
                }
                track.addView(View(this).apply {
                    background = GradientDrawable().apply { setColor(col); cornerRadius = dp(3).toFloat() }
                }, LinearLayout.LayoutParams(0, dp(5), pct.toFloat()))
                track.addView(View(this), LinearLayout.LayoutParams(0, dp(5), (100 - pct).toFloat()))
                val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                item.addView(head)
                item.addView(track, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(4) })
                results.addView(item, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                softIn(item, (results.childCount - 1) * 50L)
            }
            if (prefs.autoClose) main.postDelayed({ setOpen(false) }, 1500)
        }
    }

    private fun loading(on: Boolean) {
        main.post {
            pulseBubble(on)
            bar.animate().cancel()
            if (on) { bar.alpha = 0f; bar.visibility = View.VISIBLE; bar.animate().alpha(1f).setDuration(200).start() }
            else bar.animate().alpha(0f).setDuration(200).withEndAction { bar.visibility = View.INVISIBLE }.start()
        }
    }

    /** Ikon melayang berdenyut pelan selama engine bekerja, jadi kelihatan sedang berpikir walau menu tertutup. */
    private fun pulseBubble(on: Boolean) {
        if (!::bubble.isInitialized) return
        bubblePulse?.cancel(); bubblePulse = null
        if (on) {
            bubblePulse = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 700; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; interpolator = Ease.std
                addUpdateListener { a ->
                    if (!bubbleGone && !bubbleHeld) { val k = 1f + 0.12f * (a.animatedValue as Float); bubble.scaleX = k; bubble.scaleY = k }
                }
                start()
            }
        } else if (!bubbleGone && !bubbleHeld) {
            bubble.animate().cancel()
            bubble.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(Ease.dec).start()
        }
    }

    /** Layar penuh (atur papan, tandai manual, review) muncul dengan fade; bagian pinggir naik dari tepi layar satu per satu. */
    private fun enterWindow(root: View, vararg rise: View) {
        root.alpha = 0f
        root.animate().alpha(1f).setDuration(240).setInterpolator(Ease.dec).start()
        rise.forEachIndexed { i, v ->
            val g = (v.layoutParams as? FrameLayout.LayoutParams)?.gravity ?: Gravity.NO_GRAVITY
            val dir = if ((g and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP) -1f else 1f
            v.translationY = dir * dp(26)
            v.animate().cancel()
            v.animate().translationY(0f).setStartDelay(60L + i * 50L).setDuration(380).setInterpolator(Ease.dec)
                .withEndAction { v.animate().setStartDelay(0) }.start()
        }
    }

    /** Menutup layar penuh dengan fade, lalu menu dan ikon melayang kembali dengan animasi. */
    private fun leaveWindow(root: View, showPanel: Boolean = true, after: () -> Unit = {}) {
        root.animate().cancel()
        root.animate().alpha(0f).setDuration(170).setInterpolator(Ease.acc).withEndAction {
            try { wm.removeView(root) } catch (_: Exception) {}
            after()
            restoreMenu(showPanel)
        }.start()
    }

    private fun restoreMenu(showPanel: Boolean) {
        bubble.visibility = View.VISIBLE; syncCoord()
        if (!showPanel) { panel.visibility = View.GONE; placePanel(); return }
        panel.visibility = View.VISIBLE; placePanel(); panelPivot()
        panel.animate().cancel()
        panel.alpha = 0f; panel.scaleX = 0.94f; panel.scaleY = 0.94f
        panel.animate().alpha(panelA()).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(300).setInterpolator(Ease.dec).start()
    }

    private var cropRoot: View? = null

    private fun calibrate() {
        if (cropRoot != null || busy) return
        clearSuggestion()
        val size = if (prefs.bs > 0f) prefs.bs else minOf(sw, sh) * 0.96f
        val crop = CropView(this, if (prefs.bs > 0f) prefs.bx else (sw - size) / 2, if (prefs.bs > 0f) prefs.by else (sh - size) / 2, size)
        val root = FrameLayout(this); root.addView(crop)
        var closing = false
        fun close() { if (closing) return; closing = true; leaveWindow(root) { cropRoot = null } }
        fun mk(kind: Ic, t: String, bg: Int, textSp: Float = 15f) = IconLabel(this, kind, t, textSp, onColor(bg), 20).apply {
            background = GradientDrawable().apply { setColor(bg); cornerRadius = 12 * dens }
            setPadding(0, dp(13), 0, dp(13))
        }
        /** Tombol geser halus: ketuk = 1 langkah, tahan = terus bergerak makin cepat. */
        fun hold(kind: Ic, bg: Int, step: () -> Unit): IconLabel {
            val v = mk(kind, "", bg)
            var n = 0
            val tick = object : Runnable { override fun run() { step(); crop.invalidate(); n++; v.postDelayed(this, if (n < 8) 90L else 35L) } }
            v.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { v.alpha = 0.6f; n = 0; step(); crop.invalidate(); v.postDelayed(tick, 380L) }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.alpha = 1f; v.removeCallbacks(tick); crop.onRelease?.invoke() }
                }
                true
            }
            return v
        }
        val st = maxOf(1f, dens)
        val fine = LinearLayout(this)
        fun addF(v: View, last: Boolean = false) = fine.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (!last) marginEnd = dp(5) })
        addF(hold(Ic.ARR_L, cDark) { crop.sx -= st })
        addF(hold(Ic.ARR_U, cDark) { crop.sy -= st })
        addF(hold(Ic.ARR_D, cDark) { crop.sy += st })
        addF(hold(Ic.ARR_R, cDark) { crop.sx += st })
        addF(hold(Ic.MINUS, cDark) { crop.zoom(crop.ss - 2 * st) })
        addF(hold(Ic.PLUS, cDark) { crop.zoom(crop.ss + 2 * st) }, true)
        val auto = mk(Ic.SEARCH, "Cari papan otomatis", cGreen).apply { setOnClickListener { findBoard(root, crop) }; pressable() }
        val acts = LinearLayout(this)
        acts.addView(mk(Ic.CLOSE, "Batal", cDark).apply { setOnClickListener { close() }; pressable() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        acts.addView(mk(Ic.CHECK, "Simpan", cGreen).apply {
            setOnClickListener {
                prefs.bx = crop.sx; prefs.by = crop.sy; prefs.bs = crop.ss
                tracker.reset(); gameLog.clear(); PonderCache.clear(); EvalCache.clear(); invalidateOverlays(); applyBoard(); close(); refreshGuide()
                say(if (board.ready) "Papan tersimpan." else "Papan tersimpan. Sekarang tekan Belajar di posisi awal, atau Belajar manual kalau game sudah jalan.")
            }
            pressable()
        }, LinearLayout.LayoutParams(0, -2, 1.3f))
        val hint = text("Geser papan dengan jari, tarik pojok, atau cubit. Garis hijau harus pas di tepi papan. Mau cepat? Tekan Cari papan otomatis.", 12f, Color.WHITE).apply {
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = GradientDrawable().apply { setColor(0xD9101A14.toInt()); cornerRadius = 12 * dens }
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply { setColor(0xE6101A14.toInt()); cornerRadius = 16 * dens }
        }
        controls.addView(auto, LinearLayout.LayoutParams(-1, -2))
        controls.addView(text("Geser halus (tahan untuk cepat)", 11f, 0xFFB8C7BD.toInt()), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8); bottomMargin = dp(4) })
        controls.addView(fine, LinearLayout.LayoutParams(-1, -2))
        controls.addView(acts, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val cLp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { val m = dp(12); setMargins(m, 0, m, dp(28)) }
        val hLp = FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { val m = dp(12); setMargins(m, dp(36), m, 0) }
        // menu pindah ke sisi layar yang jauh dari papan supaya papan tidak tertutup
        fun side() {
            val low = crop.sy + crop.ss / 2 > sh / 2f
            cLp.gravity = if (low) Gravity.TOP else Gravity.BOTTOM
            cLp.setMargins(dp(12), if (low) dp(36) else 0, dp(12), if (low) 0 else dp(28))
            hLp.gravity = if (low) Gravity.BOTTOM else Gravity.TOP
            hLp.setMargins(dp(12), if (low) 0 else dp(36), dp(12), if (low) dp(28) else 0)
            controls.requestLayout(); hint.requestLayout()
        }
        crop.onRelease = { side() }
        root.addView(hint, hLp)
        root.addView(controls, cLp)
        side()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        panel.visibility = View.GONE; bubble.visibility = View.GONE; syncCoord()
        cropRoot = root
        wm.addView(root, lp)
        enterWindow(root, hint, controls)
    }

    private fun findBoard(root: View, crop: CropView) {
        if (busy) return
        busy = true
        root.animate().cancel(); root.alpha = 0f // jangan sampai overlay ikut ter-screenshot
        Thread {
            var found: BoardFinder.Box? = null
            var err: String? = null
            var sweep: ValueAnimator? = null
            val t0 = System.currentTimeMillis()
            try {
                val bmp = grab()
                main.post {
                    root.alpha = 1f
                    sweep = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
                        addUpdateListener { a -> crop.scan = a.animatedValue as Float; crop.invalidate() }
                        start()
                    }
                }
                if (bmp == null) err = "Belum ada gambar layar, coba lagi"
                else {
                    found = BoardFinder.findBitmap(bmp)
                    if (found == null) err = "Papan tidak ketemu. Atur manual: geser kotak hijau ke papan, tarik pojoknya, atau cubit."
                }
            } catch (e: Throwable) { err = "Gagal: ${e.message}" }
            // garis pemindai tampil minimal sebentar supaya kelihatan sedang mencari
            main.postDelayed({
                sweep?.cancel(); crop.scan = -1f; root.alpha = 1f
                val f = found
                if (f != null) {
                    val x0 = crop.sx; val y0 = crop.sy; val s0 = crop.ss
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 460; interpolator = Ease.dec
                        addUpdateListener { a ->
                            val p = a.animatedValue as Float
                            crop.sx = x0 + (f.x - x0) * p; crop.sy = y0 + (f.y - y0) * p; crop.ss = s0 + (f.s - s0) * p
                            crop.glow = 1f - Math.abs(2f * p - 1f)
                            crop.invalidate()
                        }
                        addListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationEnd(an: android.animation.Animator) { crop.glow = 0f; crop.invalidate(); crop.onRelease?.invoke() }
                        })
                        start()
                    }
                } else crop.invalidate()
                island.show(err ?: "Papan ketemu. Cek garisnya, lalu Simpan", err != null)
                busy = false
            }, maxOf(0L, 500L - (System.currentTimeMillis() - t0)))
        }.start()
    }

    private fun hitsBoard(x: Int, y: Int, w: Int, h: Int): Boolean {
        if (prefs.bs <= 0f) return true
        return x < prefs.bx + prefs.bs && x + w > prefs.bx && y < prefs.by + prefs.bs && y + h > prefs.by
    }

    /** Sembunyikan panah, dan ikon/menu HANYA kalau menimpa papan (kalau tidak menimpa, tidak perlu kedip). */
    private var splashV: SplashView? = null

    private var rec: ScreenRec? = null

    private fun toggleRec(on: Boolean) {
        if (!on) { stopRec(); return }
        val h = capThread?.let { Handler(it.looper) } ?: return
        try {
            rec = ScreenRec(this, sw, sh, h) { draw -> synchronized(lock) { last?.let(draw) } }.also { it.start() }
            say("Merekam layar…")
        } catch (e: Exception) { rec = null; say("Gagal merekam: ${e.message}") }
    }

    private fun stopRec() {
        val r = rec ?: return
        rec = null
        say(if (r.stop()) "Rekaman disimpan: ${r.where}" else "Rekaman gagal disimpan")
    }

    /** Layar muat saat Chess Helper dinyalakan (aplikasi catur terbuka di belakangnya). Tidak bisa disentuh, hilang sendiri. */
    private fun showSplashOverlay() {
        if (splashV != null) return
        val v = SplashView(this, 0xFF0F1A16.toInt(), 0xFF52E08A.toInt(), { main.post { try { splashV?.let { wm.removeView(it) } } catch (_: Exception) {}; splashV = null } }) {
            // kuda sudah mendarat di tempat ikon: ikon melayang muncul memantul (klik untuk buka menu)
            bubble.animate().cancel()
            bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
        }
        v.target = { android.graphics.RectF(bubbleLp.x.toFloat(), bubbleLp.y.toFloat(), (bubbleLp.x + bubbleLp.width).toFloat(), (bubbleLp.y + bubbleLp.height).toFloat()) }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try { wm.addView(v, lp); splashV = v; v.start() } catch (_: Exception) {
            bubble.animate().cancel(); bubble.alpha = 1f; bubble.scaleX = 1f; bubble.scaleY = 1f   // layar muat gagal: ikon langsung tampil
        }
    }

    private fun hideUi() {
        val latch = java.util.concurrent.CountDownLatch(1)
        main.post {
            arrows.clearArrows()
            arrows.suppressed = true   // ikon penilaian juga disembunyikan selama layar dibaca
            bubble.animate().cancel(); panel.animate().cancel()
            if (hitsBoard(bubbleLp.x, bubbleLp.y, bubbleLp.width, bubbleLp.height)) bubble.alpha = 0f
            (bubble as? KudaView)?.hush()
            island.setHidden(true)   // kartu notif tidak boleh ikut tertangkap saat papan dibaca
            coordBox()?.let { c -> if (hitsBoard(c.left, c.top, c.width(), c.height())) coordPill?.alpha = 0f }
            if ((open || panel.visibility == View.VISIBLE) && hitsBoard(panelLp.x, panelLp.y, panelLp.width, maxOf(panel.height, dp(200)))) panel.alpha = 0f
            latch.countDown()
        }
        try { latch.await(1, java.util.concurrent.TimeUnit.SECONDS) } catch (_: InterruptedException) {}
    }

    /** Tampilkan lagi ikon/menu. Animasi yang masih jalan dibatalkan dulu supaya tidak menimpa dan membuatnya hilang. */
    private fun showUi() {
        main.post {
            arrows.suppressed = false
            island.setHidden(false)
            bubble.animate().cancel(); panel.animate().cancel()
            val shown = if (open) 0f else 1f
            bubble.alpha = shown; bubble.scaleX = if (open) 0.7f else 1f; bubble.scaleY = if (open) 0.7f else 1f; coordPill?.alpha = shown
            panel.alpha = 1f; panel.scaleX = 1f; panel.scaleY = 1f
            if (!open) panel.visibility = View.GONE   // animasi tutup yang dibatalkan tidak boleh meninggalkan menu menempel
        }
    }

    /** Bagian ikon/menu yang menimpa papan (koordinat layar, sudah dipotong ke area papan). */
    private fun uiOverBoard(): List<Rect> {
        val out = ArrayList<Rect>()
        if (prefs.bs <= 0f) return out
        val boardR = Rect(prefs.bx.toInt(), prefs.by.toInt(), (prefs.bx + prefs.bs).toInt(), (prefs.by + prefs.bs).toInt())
        fun add(x: Int, y: Int, w: Int, h: Int) { val r = Rect(x, y, x + w, y + h); if (r.intersect(boardR)) out.add(r) }
        if (hitsBoard(bubbleLp.x, bubbleLp.y, bubbleLp.width, bubbleLp.height)) add(bubbleLp.x, bubbleLp.y, bubbleLp.width, bubbleLp.height)
        coordBox()?.let { c -> if (hitsBoard(c.left, c.top, c.width(), c.height())) add(c.left, c.top, c.width(), c.height()) }
        val ph = maxOf(panel.height, dp(200))
        if ((open || panel.visibility == View.VISIBLE) && hitsBoard(panelLp.x, panelLp.y, panelLp.width, ph)) add(panelLp.x, panelLp.y, panelLp.width, ph)
        island.rect()?.let { r -> if (hitsBoard(r.left, r.top, r.width(), r.height())) add(r.left, r.top, r.width(), r.height()) }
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
                    if (prefs.autoPlay) main.post { if (!autoMode) setAuto(true) }
                }
            } catch (e: IllegalStateException) {
                if (!board.ready && (e.message ?: "").startsWith("Belajar harus di POSISI AWAL")) {
                    say("Papan bukan posisi awal, jadi pakai Belajar manual: tandai satu contoh tiap jenis bidak.")
                    busy = false; loading(false)
                    main.postDelayed({ manualLearn() }, 400)
                    return@Thread
                }
                say(e.message ?: "Belajar gagal")
            } catch (e: Throwable) { say("Gagal (${e.javaClass.simpleName}): ${e.message}") } finally { busy = false; loading(false) }
        }.start()
    }

    private var manualRoot: View? = null

    /** Belajar manual: layar dibekukan, ketuk kotak berisi bidak, pilih bidaknya. Tidak perlu posisi awal. */
    private fun manualLearn() {
        if (manualRoot != null || cropRoot != null) return
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (busy) { say("Masih memproses, tunggu sebentar"); return }
        busy = true; loading(true); say("Mengambil gambar papan…")
        Thread {
            val bmp = try { grab() } catch (e: Throwable) { null }
            busy = false; loading(false)
            if (bmp == null) { say("Belum ada gambar layar, coba lagi"); return@Thread }
            main.post { showManual(bmp) }
        }.start()
    }

    private fun showManual(bmp: Bitmap) {
        val bx = prefs.bx; val by = prefs.by; val bs = prefs.bs
        val view = ManualLearnView(this, bmp, bx, by, bs)
        val root = FrameLayout(this); root.addView(view)
        var closing = false
        fun close() { if (closing) return; closing = true; leaveWindow(root) { manualRoot = null } }
        val help = text("Pilih bidak di bawah, lalu ketuk atau geser di kotak yang berisi bidak itu. Cukup beberapa contoh tiap jenis. Minimal raja putih dan raja hitam. Kotak kosong tidak perlu ditandai.", 12f, Color.WHITE).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(0xD9101A14.toInt()); cornerRadius = 12 * dens }
        }
        val topLp = FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(dp(12), dp(36), dp(12), 0) }
        val count = text("", 11.5f, Color.WHITE)
        val keys = ArrayList<Pair<Char, TextView>>()
        val glyph = mapOf('K' to "♔", 'Q' to "♕", 'R' to "♖", 'B' to "♗", 'N' to "♘", 'P' to "♙", 'k' to "♚", 'q' to "♛", 'r' to "♜", 'b' to "♝", 'n' to "♞", 'p' to "♟")
        fun refresh() {
            for ((c, v) in keys) {
                val on = view.sel == c
                v.background = GradientDrawable().apply { setColor(if (on) cGreen else 0xFF2A3A30.toInt()); cornerRadius = 10 * dens }
                v.setTextColor(if (on) cInk else Color.WHITE)
            }
            count.text = "Ditandai: ${view.labeled()} bidak"
        }
        view.onChange = { refresh() }
        fun row(chars: String): LinearLayout {
            val r = LinearLayout(this)
            for (ch in chars) {
                val v = TextView(this).apply {
                    text = glyph[ch]; textSize = 24f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                    setPadding(0, dp(6), 0, dp(6)); setOnClickListener { view.sel = ch; refresh() }
                }
                keys.add(Pair(ch, v))
                r.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
            }
            return r
        }
        fun act(kind: Ic, t: String, bg: Int, click: () -> Unit) = IconLabel(this, kind, t, 14f, onColor(bg), 20).apply {
            background = GradientDrawable().apply { setColor(bg); cornerRadius = 12 * dens }
            setPadding(0, dp(12), 0, dp(12)); setOnClickListener { click() }; pressable()
        }
        val acts = LinearLayout(this)
        acts.addView(act(Ic.ERASE, "Hapus", cDark) { view.sel = '.'; refresh() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        acts.addView(act(Ic.CLOSE, "Batal", cDark) { close() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        acts.addView(act(Ic.CHECK, "Selesai", cGreen) {
            val labels = view.labels.copyOf()
            close()
            busy = true; loading(true); say("Belajar dari tandamu…")
            Thread {
                try {
                    board.learnManual(bmp, bx, by, bs, labels)
                    val w = board.detectWhite(bmp, bx, by, bs)
                    useDetected(w); tracker.reset(); gameLog.clear(); PonderCache.clear(); EvalCache.clear(); main.post { refreshGuide() }
                    board.save()?.let { getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("tpl", it).apply() }
                    val miss = board.missing()
                    say(if (miss.isEmpty()) "Selesai belajar manual dan tersimpan. Tekan Saran untuk mencoba."
                        else "Tersimpan. Belum ada contoh untuk: $miss. Kalau bidak itu muncul dan salah baca, tekan Belajar manual lagi dan tandai satu contohnya.")
                } catch (e: IllegalStateException) { say(e.message ?: "Belajar manual gagal")
                } catch (e: Throwable) { say("Gagal (${e.javaClass.simpleName}): ${e.message}") } finally { busy = false; loading(false) }
            }.start()
        }, LinearLayout.LayoutParams(0, -2, 1.3f))
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(10))
            background = GradientDrawable().apply { setColor(0xE6101A14.toInt()); cornerRadius = 16 * dens }
        }
        bottom.addView(count, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(4) })
        bottom.addView(row("QKRBNP"), LinearLayout.LayoutParams(-1, -2))
        bottom.addView(row("qkrbnp"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        bottom.addView(acts, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        root.addView(help, topLp)
        // menu bawah pindah ke atas kalau papan ada di bagian bawah layar, supaya tidak menutupi papan
        val low = by + bs / 2 > sh / 2f
        if (low) topLp.gravity = Gravity.TOP
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, if (low) Gravity.TOP else Gravity.BOTTOM).apply {
            val m = dp(12); setMargins(m, if (low) dp(36) + dp(84) else 0, m, if (low) 0 else dp(28))
        })
        if (!low) { /* teks bantuan tetap di atas */ } else { (help.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.BOTTOM; (help.layoutParams as FrameLayout.LayoutParams).setMargins(dp(12), 0, dp(12), dp(28)) }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        panel.visibility = View.GONE; bubble.visibility = View.GONE; syncCoord()
        view.sel = 'P'; refresh()
        manualRoot = root
        wm.addView(root, lp)
        enterWindow(root, help)
    }

    private fun analyze(auto: Boolean = false) {
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (!board.ready) { say("Belum belajar bidak. Buka game baru atau papan analisis (posisi awal), tekan Belajar sekali. Setelah itu bisa dipakai di tengah game."); return }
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
                val trailB = b.copyOf()
                main.post { arrows.setBoard(prefs.bx, prefs.by, prefs.bs, white, prefs.width * dens); arrows.track(trailB) }
                val tr = tracker.observe(b, white, hint)
                if (tr == null) { say("Posisi mustahil (kedua raja sedang skak), kemungkinan ada bidak salah baca. Tekan Saran lagi; kalau terus begitu, tekan Belajar (bisa di tengah game).\nTerbaca: $fen"); return@Thread }
                val pos = tr.pos
                val added = gameLog.record(pos)
                if (added.isNotEmpty()) judgeNew(white)
                if (pos.white != white) {
                    say(if (auto) "Menunggu lawan jalan…" else "Sekarang giliran lawan. Tunggu dia jalan dulu, lalu tekan Saran.\nTerbaca: $fen")
                    if (!humanOpp) startPonder(pos)
                    return@Thread
                }
                if (humanOpp) {
                    main.post { arrows.clearArrows(); arrows.setBoxes(emptyList()) }
                    lastArrows = emptyList(); lastBoxes = emptyList()
                    if (!auto || !humanNoted) say("Mode lawan: Orang lain (online). Saran langkah dimatikan supaya adil. Ikon penilaian langkah dan Review tetap jalan. Ganti ke Bot atau teman di Pengaturan > Mode lawan.")
                    humanNoted = true
                    return@Thread
                }
                val ms = Engine.legal(pos)
                if (ms.isEmpty()) { say("Tidak ada langkah legal (mat / pat).\nTerbaca: $fen"); return@Thread }
                // Gambit Alien: selama posisinya masih di dalam buku, langkah buku menggantikan engine
                if (alienOn && white) {
                    val bm = AlienBook.pick(pos, ms)
                    if (bm != null) { publishBook(bm, b, white, fen); return@Thread }
                }
                val n = minOf(prefs.count, ms.size)
                val total = prefs.thinkMs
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
                    val fm = if (prefs.fastMate && prefs.elo == 0) MateSolver.find(pos, 4, 6, if (t <= 200L) 120L else if (t <= 500L) 250L else minOf(1200L, t / 2)) else null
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
                    if (alienOn && white && b.count { it != '.' } >= 26) note += "\nGambit Alien: lawan keluar dari buku, saran sekarang dari engine"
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

    /** Saran dari buku Gambit Alien: satu panah berlabel "Alien", tanpa engine. */
    private fun publishBook(m: Move, b: CharArray, white: Boolean, fen: String) {
        val arr = listOf(Arrow(m.f, m.t, prefs.color(0), "Alien"))
        lastArrows = arr; lastBoard = String(b); lastBoxes = emptyList()
        outcome = 1
        detail = "Terbaca: $fen"
        main.post {
            arrows.setBoard(prefs.bx, prefs.by, prefs.bs, white, prefs.width * dens)
            arrows.setArrows(arr, true); arrows.setBoxes(emptyList())
            results.removeAllViews()
            val note = "Buku pembukaan: Gambit Alien (Caro-Kann). Kalau lawan keluar dari buku, saran balik dari engine."
            status.text = note; status.alpha = 0.2f; status.animate().alpha(1f).setDuration(300).start()
            status.setOnClickListener { status.text = if (status.text.toString() == note) note + "\n" + detail else note }
            setCoord(coordOf(b, m))
            val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(badge(b[m.f], prefs.color(0)), LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) })
            head.addView(TextView(this).apply {
                text = moveBody(b, m); textSize = 17f; setTextColor(cText); typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(TextView(this).apply {
                text = "Alien"; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cAccentTxt)
            })
            results.addView(head, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            if (prefs.autoClose) main.postDelayed({ setOpen(false) }, 1500)
        }
    }

    private fun candCount(size: Int): Int {
        val n = minOf(prefs.count, size)
        return if (prefs.elo > 0) minOf(size, 40) else minOf(size, maxOf(n, if (prefs.avoidDraws) 5 else n))
    }

    private fun appendNote(t: String) { main.post { status.text = status.text.toString() + "\n" + t } }

    /** Buang semua gambar di papan dan paksa pemantau menganalisis ulang. */
    private fun dropOverlays() {
        outcome = 0; lastArrows = emptyList(); lastBoxes = emptyList(); lastBoard = ""
        main.post { arrows.clearAll(); setCoord(null) }
    }

    /** Papan berubah: panah, kotak, dan ikon lama dibuang SEKARANG, dan analisis yang masih jalan dianggap basi. */
    private fun invalidateOverlays() { gen++; dropOverlays() }

    /** Buang panah saran sekaligus koordinat di samping ikon kuda. Panggil dari thread utama. */
    private fun clearSuggestion() { arrows.clearArrows(); setCoord(null) }

    /** Semua langkah dinilai sekali (MultiPV penuh): kotak Best/Mid/Worst dan pencarian Brilliant. */
    private fun fullScanStage(libPath: String, pos: Pos, ms: List<Move>, myGen: Int, auto: Boolean) {
        val sigA = signature()
        val r = Stockfish.analyse(libPath, pos, ms, prefs.thinkMs.coerceIn(800L, 2500L), minOf(ms.size, 40)) ?: return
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
                    val rr = Stockfish.analyse(libPath, pp, pms, prefs.thinkMs.coerceAtLeast(500L), candCount(pms.size)) ?: return@Thread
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
                    if (prefs.oppAlert && ps[i].white != userWhite && r.rating.bad && stillCurrent) {
                        val msg = "Lawan salah langkah: " + San.of(ps[i], mv[i]) + " (" + r.rating.label + "). Peluang menangmu naik sekitar " + Math.round(r.loss) + "%."
                        main.post { status.text = msg; island.show(msg, true) }
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun closeReview() {
        reviewCancel = true
        val r = reviewRoot
        reviewRoot = null
        if (r == null) { restoreMenu(open); return }
        leaveWindow(r, open)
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
        val root = FrameLayout(this).apply { setBackgroundColor(withAlpha(cPanel, 0xF2)) }
        val scroll = ThumbScroll(this, 0, cMuted, cAccent, 0)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(40), dp(14), dp(24)) }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(text("Review game", 18f, cText).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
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
        panel.visibility = View.GONE; bubble.visibility = View.GONE; syncCoord()
        reviewRoot = root
        wm.addView(root, lp)
        enterWindow(root, scroll)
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
            addView(text(name, 12f, cMuted)); addView(text(acc(a), 26f, cText).apply { typeface = Typeface.DEFAULT_BOLD }); addView(text("Accuracy", 11f, cMuted))
        }
        top.addView(side("Putih", r.accWhite), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(side("Hitam", r.accBlack), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(top)
        for (rt in Rating.values()) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(5), 0, 0) }
            row.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(rt.color) } }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) })
            row.addView(text(rt.label, 13f, cText), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(text(r.countsWhite[rt.ordinal].toString(), 13f, cText).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(60), -2))
            row.addView(text(r.countsBlack[rt.ordinal].toString(), 13f, cText).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(60), -2))
            card.addView(row)
        }
        c.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        val moments = r.moments
        if (moments.isEmpty()) {
            c.addView(text("Tidak ada kesalahan atau langkah Brilliant yang perlu ditelusuri.", 13f, cMuted).apply { setPadding(0, dp(14), 0, 0) })
            return
        }
        val mini = MiniBoardView(this)
        val info = text("", 14f, cText).apply { typeface = Typeface.DEFAULT_BOLD }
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
        nav.addView(btn(Ic.ARR_L, "Sebelumnya", cDark, cBtnText) { idx = (idx - 1 + moments.size) % moments.size; show() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        nav.addView(btn(Ic.ARR_R, "Berikutnya", cGreen, cOnGreen) { idx = (idx + 1) % moments.size; show() }, LinearLayout.LayoutParams(0, -2, 1f))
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
        autoBtn.set(if (autoMode) Ic.REC else Ic.PLAY, if (autoMode) "Mode Main aktif" else "Mode Main", if (autoMode) cAccentTxt else cText)
        autoPill.set(autoMode)
    }

    /** Petunjuk "langkah berikutnya" dan penanda kemajuan di menu. Panggil dari thread utama. */
    private fun refreshGuide() {
        if (!::guide.isInitialized) return
        val boardOk = prefs.bs > 0f; val learned = board.ready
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
        lastBoard = ""; lastArrows = emptyList(); lastBoxes = emptyList(); ponderGen++
        if (!on) { gen++; main.post { arrows.clearAll(); setCoord(null) } }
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
        coordBox()?.let { c -> mark(c.left, c.top, c.width(), c.height()) }
        if (open || panel.visibility == View.VISIBLE) mark(panelLp.x, panelLp.y, panelLp.width, maxOf(panel.height, dp(200)))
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
        staggerAnim?.cancel()
        reviewCancel = true; ponderGen++
        try { reviewRoot?.let { wm.removeView(it) } } catch (_: Exception) {}
        judgeExec.shutdownNow()
        try { wm.removeView(arrows) } catch (_: Exception) {}
        try { cropRoot?.let { wm.removeView(it) } } catch (_: Exception) {}
        try { wm.removeView(panel) } catch (_: Exception) {}
        coordAnim?.cancel()
        try { coordPill?.let { wm.removeView(it) } } catch (_: Exception) {}
        try { wm.removeView(bubble) } catch (_: Exception) {}
        island.remove()
        try { splashV?.let { wm.removeView(it) } } catch (_: Exception) {}
        stopRec()
        Thread { Stockfish.close() }.start()
        synchronized(lock) { last?.close(); last = null }
        vd?.release(); reader?.close(); proj?.stop(); capThread?.quitSafely()
        super.onDestroy()
    }
}

/** ScrollView setinggi isinya, tapi tidak lebih dari [maxH]. */
class CappedScroll(c: android.content.Context, private val maxH: Int) : ScrollView(c) {
    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, if (View.MeasureSpec.getMode(h) == View.MeasureSpec.EXACTLY) h
            else View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
    }
}

/** Buku pembukaan Gambit Alien (Caro-Kann: 1.e4 c6 2.d4 d5 3.Nc3 dxe4 4.Nxe4 Nf6 5.Ng5). Dicocokkan lewat POSISI, jadi urutan langkah tidak penting. */
object AlienBook {
    private const val START = "rnbqkbnrpppppppp................................PPPPPPPPRNBQKBNR"
    private const val CORE = "e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 g8f6 e4g5"
    private val lines = listOf(
        "$CORE h7h6 g5f7 e8f7 g1f3 c8g4 f3e5 f7g8 f1c4",
        "$CORE h7h6 g5f7 e8f7 g1f3 c8f5 f3e5 f7g8 f1c4 e7e6 g2g4 f5e4 c4e6",
        "$CORE h7h6 g5f7 e8f7 g1f3 e7e6 f3e5 f7g8 f1d3 f8d6 f2f4",
        "$CORE h7h6 g5f7 e8f7 g1f3 e7e6 f3e5 f7e8 f1d3 f8d6 d3g6 e8e7 e5f7",
        "$CORE h7h6 g5f7 e8f7 g1f3 e7e6 f3e5 f7e7 e5g6",
        "$CORE h7h6 g5f7 e8f7 g1f3 b8d7 f1c4 f7e8 e1g1",
        "$CORE c8f5 f1c4 e7e6 d1e2"
    )
    private var map: HashMap<String, Move>? = null
    private fun key(p: Pos) = String(p.b) + (if (p.white) 'w' else 'b')
    private fun sq(s: String) = (8 - (s[1] - '0')) * 8 + (s[0] - 'a')
    private fun build(): HashMap<String, Move> {
        val out = HashMap<String, Move>()
        for (ln in lines) {
            var p = Pos(START.toCharArray(), true, "KQkq", -1)
            for (tok in ln.split(' ')) {
                val f = sq(tok.substring(0, 2)); val t = sq(tok.substring(2, 4))
                val mv = Engine.legal(p).firstOrNull { it.f == f && it.t == t } ?: break
                if (p.white) out.putIfAbsent(key(p), mv)
                p = Engine.make(p, mv)
            }
        }
        return out
    }
    /** Langkah buku untuk posisi ini (hanya giliran Putih), atau null kalau posisinya sudah di luar buku. */
    fun pick(p: Pos, legal: List<Move>): Move? {
        if (!p.white) return null
        val m = (map ?: build().also { map = it })[key(p)] ?: return null
        return legal.firstOrNull { it.f == m.f && it.t == m.t && it.pr == m.pr }
    }
}


/** Papan beku untuk Belajar manual: ketuk atau geser di kotak untuk menandai bidak yang dipilih. */
class ManualLearnView(c: android.content.Context, private val bmp: Bitmap, private val bx: Float, private val by: Float, private val bs: Float) : View(c) {
    val labels = CharArray(64) { '.' }
    var sel = 'P'
    var onChange: (() -> Unit)? = null
    private val d = resources.displayMetrics.density
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var lastSq = -1

    fun labeled(): Int = labels.count { it != '.' }

    private fun stamp(x: Float, y: Float) {
        val sq = bs / 8f
        val cx = Math.floor(((x - bx) / sq).toDouble()).toInt(); val cy = Math.floor(((y - by) / sq).toDouble()).toInt()
        if (cx !in 0..7 || cy !in 0..7) return
        val i = cy * 8 + cx
        if (i == lastSq) return
        lastSq = i
        labels[i] = if (sel == '.') '.' else sel
        onChange?.invoke(); invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastSq = -1; stamp(e.rawX, e.rawY) }
            MotionEvent.ACTION_MOVE -> stamp(e.rawX, e.rawY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> lastSq = -1
        }
        return true
    }

    override fun onDraw(c: android.graphics.Canvas) {
        val loc = IntArray(2); getLocationOnScreen(loc)
        c.drawBitmap(bmp, -loc[0].toFloat(), -loc[1].toFloat(), null)
        val l = bx - loc[0]; val t = by - loc[1]; val sq = bs / 8f
        paint.style = android.graphics.Paint.Style.STROKE; paint.color = 0x88FFFFFF.toInt(); paint.strokeWidth = d
        for (i in 0..8) { val o = sq * i; c.drawLine(l + o, t, l + o, t + bs, paint); c.drawLine(l, t + o, l + bs, t + o, paint) }
        paint.typeface = Typeface.DEFAULT_BOLD; paint.textAlign = android.graphics.Paint.Align.CENTER
        for (i in 0 until 64) {
            val ch = labels[i]
            if (ch == '.') continue
            val cx = l + (i and 7) * sq + sq / 2; val cy = t + (i shr 3) * sq + sq / 2
            val w = ch.isUpperCase()
            paint.style = android.graphics.Paint.Style.FILL; paint.color = if (w) 0xE6F2F2F2.toInt() else 0xE6111111.toInt()
            c.drawCircle(cx, cy, sq * 0.3f, paint)
            paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = 0xFF52E08A.toInt()
            c.drawCircle(cx, cy, sq * 0.3f, paint)
            paint.style = android.graphics.Paint.Style.FILL; paint.color = if (w) 0xFF101010.toInt() else 0xFFF2F2F2.toInt()
            paint.textSize = sq * 0.36f
            c.drawText(ch.uppercaseChar().toString(), cx, cy + paint.textSize * 0.35f, paint)
        }
    }
}

/** Cincin aksen ikon melayang, dua separuh (kiri dan kanan) yang disembunyikan sendiri-sendiri. Separuh yang menghadap pil koordinat tidak digambar, jadi ikon dan pil satu bentuk. */
private class RingDrawable(var color: Int, private val stroke: Float) : android.graphics.drawable.Drawable() {
    var leftA = 1f
    var rightA = 1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    override fun draw(c: Canvas) {
        val b = bounds; val h = stroke / 2f
        val r = RectF(b.left + h, b.top + h, b.right - h, b.bottom - h)
        p.strokeWidth = stroke
        if (leftA > 0.01f) { p.color = color; p.alpha = (Color.alpha(color) * leftA).toInt(); c.drawArc(r, 90f, 180f, false, p) }
        if (rightA > 0.01f) { p.color = color; p.alpha = (Color.alpha(color) * rightA).toInt(); c.drawArc(r, 270f, 180f, false, p) }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Latar pil koordinat: ujung dalam (yang bersembunyi di bawah ikon) rata dan tanpa garis, hanya garis atas, ujung luar bulat, dan garis bawah. innerLeft = false membalik ke kiri. */
private class PillDrawable(var fill: Int, var color: Int, private val stroke: Float) : android.graphics.drawable.Drawable() {
    var innerLeft = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val b = bounds; val h = stroke / 2f; val r = b.height() / 2f
        val l = b.left.toFloat(); val t = b.top.toFloat(); val rt = b.right.toFloat(); val bt = b.bottom.toFloat()
        c.save()
        if (!innerLeft) c.scale(-1f, 1f, b.exactCenterX(), b.exactCenterY())
        val f = Path().apply { moveTo(l, t); lineTo(rt - r, t); arcTo(RectF(rt - 2 * r, t, rt, bt), -90f, 180f); lineTo(l, bt); close() }
        p.style = Paint.Style.FILL; p.color = fill; c.drawPath(f, p)
        val s = Path().apply { moveTo(l, t + h); lineTo(rt - r, t + h); arcTo(RectF(rt - 2 * r + h, t + h, rt - h, bt - h), -90f, 180f); lineTo(l, bt - h) }
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke; p.color = color; c.drawPath(s, p)
        c.restore()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Ikon kuda terbang: sayap mengepak, melayang, kedip, dan sesekali mengirim teks. */
class KudaView(c: android.content.Context, private val wm: WindowManager, private val type: Int,
               private val blocked: (Int, Int, Int, Int) -> Boolean) : android.widget.ImageView(c) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private val body = android.graphics.Path().apply { this.moveTo(7f, 23.4f); this.lineTo(7.6f, 19.6f); this.lineTo(9.4f, 16.6f); this.lineTo(11.6f, 14.2f); this.lineTo(12f, 12.6f); this.lineTo(10.6f, 13f); this.lineTo(8.4f, 14.6f); this.lineTo(6.2f, 15f); this.lineTo(4.7f, 13.6f); this.lineTo(4.8f, 11.9f); this.lineTo(6.8f, 9.4f); this.lineTo(9f, 7.2f); this.lineTo(10.2f, 6.2f); this.lineTo(10.6f, 3.5f); this.lineTo(12.4f, 5.6f); this.lineTo(14.6f, 4.4f); this.lineTo(14.4f, 6.4f); this.lineTo(18.2f, 6.6f); this.lineTo(16.6f, 8.6f); this.lineTo(19.5f, 11f); this.lineTo(17.4f, 11.8f); this.lineTo(19.4f, 15.4f); this.lineTo(17.4f, 15.4f); this.lineTo(18.6f, 19.6f); this.lineTo(16.8f, 19f); this.lineTo(17.2f, 23.4f); this.close() }
    private val mane = android.graphics.Path().apply { this.moveTo(12.4f, 5.6f); this.lineTo(14.6f, 4.4f); this.lineTo(14.4f, 6.4f); this.lineTo(18.2f, 6.6f); this.lineTo(16.6f, 8.6f); this.lineTo(19.5f, 11f); this.lineTo(17.4f, 11.8f); this.lineTo(19.4f, 15.4f); this.lineTo(17.4f, 15.4f); this.lineTo(18.6f, 19.6f); this.lineTo(16.8f, 19f); this.lineTo(17.2f, 23.4f); this.lineTo(15.4f, 23.4f); this.lineTo(16f, 17f); this.lineTo(15f, 11.4f); this.lineTo(13.2f, 7.6f); this.close() }
    private val eye = android.graphics.Path().apply { this.moveTo(8.4f, 9.5f); this.lineTo(11.2f, 8.7f); this.lineTo(10.2f, 10.5f); this.close() }
    private val wing = android.graphics.Path().apply {
        moveTo(0f, 0f); cubicTo(2f, -6f, 6f, -8f, 9f, -7f); lineTo(6.5f, -4.5f); lineTo(8f, -3.5f)
        lineTo(5f, -1.5f); lineTo(6f, -0.5f); cubicTo(4f, 1.5f, 2f, 1.5f, 0f, 0f); close()
    }
    private val lines = arrayOf("Halo! Aku siap", "Semangat mainnya!", "Tarik napas dulu", "Jaga rajamu ya", "Ketuk aku buat menu")
    private var next = 0
    private var balloon: android.widget.TextView? = null
    private val hide = Runnable {
        val v = balloon
        v?.animate()?.alpha(0f)?.scaleX(0.7f)?.scaleY(0.7f)?.setDuration(200)?.setInterpolator(Ease.acc)
            ?.withEndAction { if (balloon === v) hush() }?.start()
    }
    private val chatter = object : Runnable {
        override fun run() { say(lines[next++ % lines.size]); postDelayed(this, 30000) }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); postDelayed(chatter, 2500) }
    override fun onDetachedFromWindow() { removeCallbacks(chatter); hush(); super.onDetachedFromWindow() }

    fun hush() {
        removeCallbacks(hide)
        balloon?.let { try { wm.removeViewImmediate(it) } catch (_: Exception) {} }
        balloon = null
    }

    private fun say(t: String) {
        val me = layoutParams as? WindowManager.LayoutParams ?: return
        if (!isShown || alpha < 0.9f) return
        hush()
        val w = (190 * d).toInt(); val h = (64 * d).toInt()
        val sw = resources.displayMetrics.widthPixels
        val x = (if (me.x < sw / 2) me.x else me.x + me.width - w).coerceIn(0, maxOf(0, sw - w))
        val above = me.y > h
        val y = if (above) me.y - h else me.y + me.height
        if (blocked(x, y, w, h)) return          // jangan pernah menutupi papan
        val tail = (me.x + me.width / 2f - x).coerceIn(22 * d, w - 22 * d)
        val full = android.text.SpannableString("Kuda\n$t")
        full.setSpan(android.text.style.ForegroundColorSpan(0xFF52E08A.toInt()), 0, 4, 0)
        full.setSpan(android.text.style.RelativeSizeSpan(0.8f), 0, 4, 0)
        val tv = android.widget.TextView(context).apply {
            textSize = 14f; maxLines = 3; gravity = Gravity.CENTER_VERTICAL; setTextColor(0xFFF4FBF6.toInt())
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = BalloonDrawable(d, tail, above)
            val side = (14 * d).toInt(); val tip = (8 * d).toInt()
            setPadding(side, if (above) 0 else tip, side, if (above) tip else 0)
        }
        // huruf yang belum "diketik" dibuat transparan, jadi ukuran dan posisi teks tidak goyang
        val veil = android.text.style.ForegroundColorSpan(0)
        fun type(n: Int) { full.setSpan(veil, n, full.length, 0); tv.text = full }
        type(5)
        val lp = WindowManager.LayoutParams(w, h, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, android.graphics.PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START; lp.x = x; lp.y = y
        try { wm.addView(tv, lp) } catch (_: Exception) { return }
        balloon = tv
        tv.pivotX = tail; tv.pivotY = if (above) h.toFloat() else 0f
        tv.alpha = 0f; tv.scaleX = 0.4f; tv.scaleY = 0.4f
        tv.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(360)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.8f)).start()
        var n = 5
        val typing = object : Runnable {
            override fun run() { if (balloon === tv && n < full.length) { type(++n); tv.postDelayed(this, 34) } }
        }
        tv.postDelayed(typing, 200)
        postDelayed(hide, 3400)
    }

    override fun onDraw(cv: android.graphics.Canvas) {
        val now = android.os.SystemClock.uptimeMillis()
        val a = (now % 1400) / 1400.0 * 2 * Math.PI
        val flap = Math.sin(a * 2).toFloat()
        val s = height / 28f
        cv.save()
        cv.translate(width / 2f, height / 2f + Math.sin(a).toFloat() * s); cv.scale(s, s)
        cv.rotate(Math.cos(a).toFloat() * 4f); cv.translate(-12f, -13f)
        p.color = 0xFFCFF9E0.toInt()
        cv.save(); cv.translate(14f, 14f); cv.rotate(flap * 22f); cv.drawPath(wing, p); cv.restore()
        p.color = 0xFF52E08A.toInt(); cv.drawPath(body, p)
        p.color = 0xFFB8FFD4.toInt(); cv.drawPath(mane, p)
        p.color = 0xFF0E1914.toInt(); cv.drawCircle(5.9f, 12.4f, 0.4f, p)
        if (now % 3200 < 140) cv.drawRect(8.4f, 9.4f, 11.2f, 9.8f, p) else cv.drawPath(eye, p)
        cv.restore()
        postInvalidateDelayed(33)
    }
}

/** Balon bicara kuda: kartu membulat dengan ekor yang menunjuk ke ikon. */
class BalloonDrawable(private val d: Float, private val tail: Float, private val down: Boolean) : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(cv: Canvas) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat(); val t = 8 * d
        val top = if (down) d else t; val bot = if (down) h - t else h - d
        val shape = Path().apply { addRoundRect(RectF(d, top, w - d, bot), 16 * d, 16 * d, Path.Direction.CW) }
        val base = if (down) bot - d else top + d; val tip = if (down) h - d else d
        shape.op(Path().apply { moveTo(tail - 8 * d, base); lineTo(tail, tip); lineTo(tail + 8 * d, base); close() }, Path.Op.UNION)
        p.style = Paint.Style.FILL; p.color = 0xF7122019.toInt(); cv.drawPath(shape, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0xCC52E08A.toInt(); cv.drawPath(shape, p)
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Bunyi klik pendek buatan kode (tanpa file suara). Volumenya ikut volume sistem. */
object ClickSound {
    private val track: android.media.AudioTrack? by lazy {
        try {
            val rate = 44100
            val pcm = ShortArray(rate * 35 / 1000) { i ->
                val t = i.toDouble() / rate
                (Math.sin(2 * Math.PI * 1500 * t) * Math.exp(-t * 160) * Math.min(1.0, i / 44.0) * 9000).toInt().toShort()
            }
            android.media.AudioTrack.Builder()
                .setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(rate)
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(android.media.AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2).build()
                .apply { write(pcm, 0, pcm.size) }
        } catch (_: Exception) { null }
    }
    fun play() {
        val t = track ?: return
        try { t.stop(); t.reloadStaticData(); t.play() } catch (_: Exception) {}
    }
}

/** Perekam layar: menyalin frame tangkapan yang sudah ada ke MediaRecorder (izin proyeksi tidak diminta dua kali). */
class ScreenRec(
    private val c: android.content.Context, private val sw: Int, private val sh: Int,
    private val h: Handler, private val withFrame: ((Image) -> Unit) -> Unit
) {
    var where = ""; private set
    private val w = 720
    private val hgt = (sh * 720 / sw) / 16 * 16
    private var mr: android.media.MediaRecorder? = null
    private var pfd: android.os.ParcelFileDescriptor? = null
    private var uri: android.net.Uri? = null
    private var bmp: android.graphics.Bitmap? = null
    private var lastTs = -1L
    @Volatile private var on = false

    private val tick = object : Runnable {
        override fun run() {
            synchronized(this@ScreenRec) {
                if (!on) return
                try { drawFrame() } catch (_: Exception) {}
            }
            h.postDelayed(this, 40L)
        }
    }

    private fun drawFrame() {
        withFrame { img ->
            if (img.timestamp != lastTs) {
                val pl = img.planes[0]
                val bw = pl.rowStride / pl.pixelStride
                val b = bmp ?: android.graphics.Bitmap.createBitmap(bw, img.height, android.graphics.Bitmap.Config.ARGB_8888).also { bmp = it }
                pl.buffer.rewind(); b.copyPixelsFromBuffer(pl.buffer); pl.buffer.rewind()
                lastTs = img.timestamp
            }
        }
        val b = bmp ?: return
        val s = mr?.surface ?: return
        val cv = s.lockHardwareCanvas()
        try { cv.drawBitmap(b, android.graphics.Rect(0, 0, sw, sh), android.graphics.Rect(0, 0, w, hgt), null) }
        finally { s.unlockCanvasAndPost(cv) }
    }

    fun start() {
        val name = "chess_${System.currentTimeMillis()}.mp4"
        @Suppress("DEPRECATION")
        val m = if (Build.VERSION.SDK_INT >= 31) android.media.MediaRecorder(c) else android.media.MediaRecorder()
        try {
            m.setVideoSource(android.media.MediaRecorder.VideoSource.SURFACE)
            m.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
            m.setVideoEncoder(android.media.MediaRecorder.VideoEncoder.H264)
            m.setVideoSize(w, hgt); m.setVideoFrameRate(25); m.setVideoEncodingBitRate(6_000_000)
            if (Build.VERSION.SDK_INT >= 29) {
                val cvals = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/ChessHelper")
                }
                uri = c.contentResolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cvals)
                pfd = c.contentResolver.openFileDescriptor(uri!!, "w")
                m.setOutputFile(pfd!!.fileDescriptor)
                where = "Movies/ChessHelper/$name"
            } else {
                val f = java.io.File(c.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES), name)
                m.setOutputFile(f.absolutePath); where = f.absolutePath
            }
            m.prepare(); m.start()
        } catch (e: Exception) { m.release(); discard(); throw e }
        mr = m; on = true
        h.post(tick)
    }

    fun stop(): Boolean = synchronized(this) {
        on = false; h.removeCallbacks(tick)
        var ok = true
        try { mr?.stop() } catch (_: Exception) { ok = false }
        mr?.release(); mr = null
        if (ok) { try { pfd?.close() } catch (_: Exception) {} } else discard()
        bmp = null
        ok
    }

    private fun discard() {
        try { pfd?.close() } catch (_: Exception) {}
        uri?.let { try { c.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
    }
}
