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
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private var proj: MediaProjection? = null
    private var reader: ImageReader? = null
    private var vd: VirtualDisplay? = null
    private var capThread: HandlerThread? = null
    @Volatile private var frame: Bitmap? = null
    @Volatile private var frameTs = 0L
    private var sw = 0; private var sh = 0; private var dens = 1f
    private lateinit var arrows: ArrowView
    private lateinit var panel: LinearLayout
    private lateinit var status: TextView
    private lateinit var panelLp: WindowManager.LayoutParams
    private val main = Handler(Looper.getMainLooper())
    private val board = BoardReader()
    @Volatile private var busy = false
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
        reader = ImageReader.newInstance(sw, sh, PixelFormat.RGBA_8888, 2)
        reader!!.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage()
            if (img != null) {
                try {
                    val now = SystemClock.uptimeMillis()
                    if (now - frameTs > 150) {
                        val p = img.planes[0]
                        val full = Bitmap.createBitmap(p.rowStride / p.pixelStride, img.height, Bitmap.Config.ARGB_8888)
                        full.copyPixelsFromBuffer(p.buffer)
                        frame = if (full.width == img.width) full else Bitmap.createBitmap(full, 0, 0, img.width, img.height)
                        frameTs = now
                    }
                } finally { img.close() }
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

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xCC202020.toInt()); setPadding(8, 8, 8, 8)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(t: String, click: () -> Unit) = Button(this).apply {
            text = t; textSize = 12f; minWidth = 0; minimumWidth = 0; setPadding(16, 0, 16, 0)
            setOnClickListener { click() }
        }
        row.addView(btn("Papan") { calibrate() })
        row.addView(btn("Belajar") { learn() })
        row.addView(btn("Saran") { analyze() })
        row.addView(btn("↕") { toggleSide() })
        row.addView(btn("✕") { stopSelf() })
        status = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f; text = "Atur papan dulu (tombol Papan)" }
        panel.addView(row); panel.addView(status)
        panelLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        )
        panelLp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        panelLp.y = (24 * dens).toInt()
        wm.addView(panel, panelLp)
    }

    private fun applyBoard() {
        arrows.setBoard(prefs.bx, prefs.by, prefs.bs, prefs.white, prefs.width * dens)
    }

    private fun say(t: String) { main.post { status.text = t } }

    private fun toggleSide() {
        val top = (panelLp.gravity and Gravity.TOP) != 0
        panelLp.gravity = (if (top) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
        wm.updateViewLayout(panel, panelLp)
    }

    private fun calibrate() {
        val layer = View(this).apply { setBackgroundColor(0x33000000) }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ovType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        var n = 0; var x1 = 0f; var y1 = 0f
        layer.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) {
                if (n == 0) { x1 = e.rawX; y1 = e.rawY; n = 1; say("Ketuk pojok KANAN-BAWAH papan") }
                else {
                    val s = ((e.rawX - x1) + (e.rawY - y1)) / 2f
                    wm.removeView(layer)
                    if (s < 100f) say("Ukuran papan tidak valid, ulangi")
                    else { prefs.bx = x1; prefs.by = y1; prefs.bs = s; applyBoard(); say("Papan tersimpan. Lanjut tekan Belajar") }
                }
            }
            true
        }
        wm.addView(layer, lp)
        say("Ketuk pojok KIRI-ATAS papan")
    }

    /** Sembunyikan panah, tunggu frame baru tanpa panah, lalu ambil. */
    private fun grab(): Bitmap? {
        main.post { arrows.clearArrows() }
        val t = SystemClock.uptimeMillis()
        var w = 0
        while (frameTs <= t && w < 1200) { Thread.sleep(50); w += 50 }
        return frame
    }

    private fun learn() {
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (busy) return
        busy = true; say("Belajar bidak…")
        Thread {
            try {
                val bmp = grab()
                if (bmp == null) say("Belum ada gambar layar, coba lagi")
                else { board.learn(bmp, prefs.bx, prefs.by, prefs.bs, prefs.white); say("Selesai belajar. Siap dipakai (tombol Saran)") }
            } catch (e: Exception) { say("Gagal: ${e.message}") } finally { busy = false }
        }.start()
    }

    private fun analyze() {
        if (prefs.bs <= 0f) { say("Atur papan dulu"); return }
        if (!board.ready) { say("Tekan Belajar dulu di posisi awal"); return }
        if (busy) return
        busy = true; say("Membaca papan…")
        Thread {
            try {
                val bmp = grab()
                if (bmp == null) { say("Belum ada gambar layar"); return@Thread }
                val white = prefs.white
                val b = board.read(bmp, prefs.bx, prefs.by, prefs.bs, white)
                val fen = fenOf(b)
                if (b.indexOf('K') < 0 || b.indexOf('k') < 0) { say("Posisi tidak terbaca (raja tidak ketemu).\nTerbaca: $fen"); return@Thread }
                var cs = ""
                if (b[60] == 'K' && b[63] == 'R') cs += "K"
                if (b[60] == 'K' && b[56] == 'R') cs += "Q"
                if (b[4] == 'k' && b[7] == 'r') cs += "k"
                if (b[4] == 'k' && b[0] == 'r') cs += "q"
                val pos = Pos(b, white, cs, -1)
                var ms = Engine.legal(pos)
                if (ms.isEmpty()) { say("Tidak ada langkah legal.\nTerbaca: $fen"); return@Thread }
                val n = minOf(prefs.count, ms.size)
                val per = prefs.seconds * 1000L / n
                val out = ArrayList<Arrow>(); var info = ""
                for (k in 0 until n) {
                    val r = Engine.search(pos, ms, per) ?: break
                    out.add(Arrow(r.m.f, r.m.t, prefs.color(k)))
                    if (k == 0) {
                        val sc = if (Math.abs(r.score) > 29000) "mat" else String.format("%+.2f", (if (white) r.score else r.score) / 100f)
                        info = "${sq(r.m.f)}→${sq(r.m.t)} ($sc, depth ${r.depth})"
                    }
                    ms = ms.filter { it !== r.m }
                }
                main.post { arrows.setArrows(out) }
                say("Terbaik: $info\nTerbaca: $fen")
            } catch (e: Exception) { say("Gagal: ${e.message}") } finally { busy = false }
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

    override fun onDestroy() {
        try { wm.removeView(arrows) } catch (_: Exception) {}
        try { wm.removeView(panel) } catch (_: Exception) {}
        vd?.release(); reader?.close(); proj?.stop(); capThread?.quitSafely()
        super.onDestroy()
    }
}
