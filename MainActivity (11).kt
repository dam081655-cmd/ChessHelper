package com.chesshelper

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*

/** Layar muat hanya sekali per proses. */
private var splashShown = false

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var permBtn: TextView
    private lateinit var ckPerm: IconLabel
    private lateinit var ckBoard: IconLabel
    private lateinit var ckLearn: IconLabel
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
                text = I18n.t("crash_copy")
                setOnClickListener {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("crash", err))
                }
            })
            box.addView(Button(this).apply {
                text = I18n.t("crash_clear")
                setOnClickListener { log.edit().clear().commit(); recreate() }
            })
            box.addView(TextView(this).apply { text = err; textSize = 12f; setTextIsSelectable(true) })
            setContentView(ScrollView(this).apply { addView(box) })
            return
        }
        prefs = Prefs(this)
        I18n.cur = prefs.lang
        window.statusBarColor = BG; window.navigationBarColor = BG
        // Layar muat tampil sejak frame pertama: latar sama dengan tema, dan Rust dimuat paralel selagi UI disusun.
        val host: FrameLayout? = if (s == null && !splashShown) {
            splashShown = true
            Thread { try { Native.ok } catch (_: Throwable) {} }.start()
            FrameLayout(this).apply { setBackgroundColor(BG) }.also { setContentView(it) }
        } else null
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(28)) }

        // ---- header ----
        val hero = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2F6B52.toInt(), SURFACE)).apply { cornerRadius = dp(22).toFloat() }
        }
        val knight = LogoKnight(this)   // kuda yang sama dengan di layar muat
        hero.addView(knight, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        titles.addView(text("Chess Helper", 26f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        titles.addView(text(I18n.t("subtitle") + (if (Native.ok) "  •  Rust" else ""), 13f, TXT))
        hero.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        hero.addView(text(I18n.info().code, 12f, TXT).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(0x33FFFFFF); cornerRadius = dp(10).toFloat(); setStroke(dp(1), 0x66FFFFFF) }
            setPadding(dp(10), dp(6), dp(10), dp(6)); setOnClickListener { showLanguage() }; pressable()
        }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        hero.addView(IconView(this, Ic.BELL, TXT).apply { setPadding(dp(6), dp(6), dp(6), dp(6)); setOnClickListener { showWhatsNew() }; pressable() }, LinearLayout.LayoutParams(dp(38), dp(38)))
        hero.addView(IconView(this, Ic.BOOK, TXT).apply { setPadding(dp(6), dp(6), dp(6), dp(6)); setOnClickListener { showTutorial() }; pressable() }, LinearLayout.LayoutParams(dp(38), dp(38)))
        root.addView(hero)
        // kuda goyang naik turun (+-4 dp), mulai dari posisi diam supaya sambung mulus dengan kuda splash yang mendarat
        val bob = ValueAnimator.ofFloat(0f, 6.2831855f).apply {
            duration = 2800; repeatCount = ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { knight.translationY = (Math.sin((it.animatedValue as Float).toDouble()) * dp(4)).toFloat() }
        }

        // ---- persiapan: 3 langkah dengan tanda centang ----
        val prep = card(root, I18n.t("prep"))
        ckPerm = IconLabel(this, Ic.RING, "", 14f, TXT, 18, false)
        ckBoard = IconLabel(this, Ic.RING, "", 14f, TXT, 18, false)
        ckLearn = IconLabel(this, Ic.RING, "", 14f, TXT, 18, false)
        add(prep, ckPerm)
        permBtn = button(I18n.t("perm_btn"), SURFACE2, TXT) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        add(prep, permBtn)
        add(prep, ckBoard)
        add(prep, ckLearn)
        add(prep, text(I18n.t("prep_note"), 12f, MUTED))

        // ---- tombol mulai (besar) ----
        val go = iconButton(Ic.PLAY, I18n.t("launch"), ACCENT, BG) { startOverlay() }.apply {
            tv.textSize = 18f; setPadding(dp(8), dp(18), dp(8), dp(18))
        }
        root.addView(go, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        root.addView(iconButton(Ic.BOOK, I18n.t("open_tutorial"), SURFACE, ACCENT) { showTutorial() }.apply {
            background = box(SURFACE).apply { setStroke(dp(1), SURFACE2) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        root.addView(iconButton(Ic.BELL, I18n.t("whats_new"), SURFACE, ACCENT) { showWhatsNew() }.apply {
            background = box(SURFACE).apply { setStroke(dp(1), SURFACE2) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // ---- sisi ----
        val side = card(root, I18n.t("side_title"))
        add(side, text(I18n.t("side_note"), 12f, MUTED))
        val row = LinearLayout(this)
        val opts = ArrayList<IconLabel>()
        val sideKinds = listOf(Ic.AUTO, Ic.DOT_W, Ic.DOT_B)
        fun paintSide() = opts.forEachIndexed { i, v ->
            val on = i == prefs.mode
            val fg = if (on) BG else TXT
            v.set(sideKinds[i], listOf(I18n.t("auto"), I18n.t("white"), I18n.t("black"))[i], fg)
            v.background = box(if (on) ACCENT else SURFACE2)
        }
        listOf(I18n.t("auto"), I18n.t("white"), I18n.t("black")).forEachIndexed { i, t ->
            val v = iconButton(sideKinds[i], t, SURFACE2, TXT) { prefs.mode = i; paintSide() }
            v.setPadding(dp(4), dp(14), dp(4), dp(14))
            opts.add(v)
            row.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        }
        paintSide(); add(side, row)

        // ---- pratinjau ----
        val demo = card(root, I18n.t("preview"))
        val size = minOf(resources.displayMetrics.widthPixels - dp(72), dp(280))
        board = ArrowView(this).apply { preview = true; setBoard(0f, 0f, size.toFloat(), true, prefs.width * resources.displayMetrics.density) }
        demo.addView(board, LinearLayout.LayoutParams(size, size).apply { topMargin = dp(10); gravity = Gravity.CENTER_HORIZONTAL })
        board.setOnClickListener { showDemo(true) }
        demo.addView(text(I18n.t("preview_note"), 12f, MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        showDemo(true)

        // ---- warna ----
        val colors = card(root, I18n.t("colors"))
        listOf(I18n.t("c1"), I18n.t("c2"), I18n.t("c3")).forEachIndexed { k, name ->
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
        val set = card(root, I18n.t("settings"))
        seek(set, I18n.t("s_count"), 1, 3, prefs.count, "") { prefs.count = it; showDemo(false) }
        seek(set, I18n.t("s_width"), 3, 20, prefs.width, "dp") { prefs.width = it; showDemo(false) }
        seek(set, I18n.t("s_think"), 0, 10, prefs.seconds, I18n.t("sec"), { v -> if (v == 0) I18n.t("instant") else "$v ${I18n.t("sec")}" }) { prefs.seconds = it }
        add(set, text(I18n.t("think_note"), 12f, MUTED))
        add(set, Switch(this).apply {
            text = I18n.t("autoplay"); textSize = 14f; setTextColor(TXT)
            isChecked = prefs.autoPlay
            thumbTintList = ColorStateList.valueOf(ACCENT)
            trackTintList = ColorStateList.valueOf(SURFACE2)
            setOnCheckedChangeListener { _, v -> prefs.autoPlay = v }
        })
        add(set, text(I18n.t("autoplay_note"), 12f, MUTED))

        // ---- masalah umum ----
        val faq = card(root, I18n.t("faq_title"))
        (1..7).forEach { n ->
            add(faq, text(I18n.t("q$n"), 14f, ACCENT).apply { typeface = Typeface.DEFAULT_BOLD })
            faq.addView(text(I18n.t("a$n"), 13f, TXT), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        }
        add(faq, text(I18n.t("faq_note"), 12f, MUTED))

        val page = ThumbScroll(this, 0, MUTED, ACCENT, 0).apply { setBackgroundColor(BG); addView(root); rtl(this) }
        if (host != null) host.addView(page, FrameLayout.LayoutParams(-1, -1)) else setContentView(page)
        refreshChecklist()
        // Kartu muncul bergantian setelah layar muat selesai. Splash hanya saat aplikasi dibuka dari awal (bukan setiap putar layar).
        val reveal: (Boolean) -> Unit = { fromSplash ->
            bob.start()
            for (n in 0 until root.childCount) root.getChildAt(n).apply {
                alpha = 0f
                if (n == 0 && fromSplash) {   // kuda splash sudah mendarat di tempat ikon kuda: kartu atas cukup memudar masuk, tanpa naik
                    animate().alpha(1f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
                } else {
                    translationY = dp(40).toFloat()
                    animate().alpha(1f).translationY(0f).setStartDelay(n * 80L).setDuration(420).setInterpolator(DecelerateInterpolator()).start()
                }
            }
            if (!prefs.tutorSeen) {
                // pengguna baru: tutorial dulu, dan tidak perlu lagi lihat "Apa yang baru"
                prefs.newsSeen = Changelog.LEVEL
                root.post { showTutorial() }
            } else if (prefs.newsSeen < Changelog.LEVEL) {
                root.post { showWhatsNew() }
            }
        }
        if (host != null) {
            for (n in 0 until root.childCount) root.getChildAt(n).alpha = 0f
            val sp = SplashView(this, BG, ACCENT) { reveal(true) }
            sp.target = {   // tempat ikon kuda di menu (posisi diam, tanpa goyangan)
                val l = IntArray(2); knight.getLocationOnScreen(l)
                val top = l[1] - knight.translationY
                RectF(l[0].toFloat(), top, (l[0] + knight.width).toFloat(), top + knight.height)
            }
            host.addView(sp, FrameLayout.LayoutParams(-1, -1))
            sp.start()
        } else reveal(false)
    }

    override fun onResume() {
        super.onResume()
        if (!::permBtn.isInitialized) return
        refreshChecklist()
    }

    private fun refreshChecklist() {
        val perm = Settings.canDrawOverlays(this)
        fun mark(v: IconLabel, ok: Boolean, t: String) { v.set(if (ok) Ic.CHECK else Ic.RING, t, if (ok) ACCENT else TXT); v.tv.typeface = Typeface.DEFAULT }
        mark(ckPerm, perm, if (perm) I18n.t("perm_on") else I18n.t("perm_off"))
        permBtn.visibility = if (perm) View.GONE else View.VISIBLE
        mark(ckBoard, prefs.boardSet, if (prefs.boardSet) I18n.t("board_on") else I18n.t("board_off"))
        mark(ckLearn, prefs.learned, if (prefs.learned) I18n.t("learn_on") else I18n.t("learn_off"))
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, I18n.t("toast_perm"), Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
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
        top.addView(text(I18n.t("whats_new"), 22f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        card.addView(top)
        card.addView(text(I18n.t("wn_sub"), 13f, MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(8) })
        Changelog.items().forEach { it ->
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
        card.addView(iconButton(Ic.CHECK, I18n.t("wn_ok"), ACCENT, BG) { dlg.dismiss() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        dlg.setContentView(ThumbScroll(this, 0, MUTED, ACCENT, 0).apply { addView(card); rtl(this) })
        dlg.setOnDismissListener { prefs.newsSeen = Changelog.LEVEL }
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.show()
        dlg.window?.setLayout(resources.displayMetrics.widthPixels - dp(32), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
    }

    /** Tutorial layar penuh, satu langkah per halaman, dengan animasi geser, ikon berdenyut, dan penanda halaman yang bergerak. */
    private fun showTutorial() {
        val icons = listOf(Ic.KNIGHT, Ic.KEY, Ic.PLAY, Ic.PAWN, Ic.BOARD, Ic.LEARN, Ic.TARGET, Ic.SPARK)
        val steps = icons.mapIndexed { n, ic -> Triple(ic, I18n.t("tt$n"), I18n.t("tb$n")) }
        val dlg = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
        var i = 0
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); setPadding(dp(24), dp(36), dp(24), dp(24)) }
        val skip = text(I18n.t("tut_skip"), 14f, MUTED).apply { gravity = Gravity.END; setPadding(dp(8), dp(8), dp(8), dp(8)); setOnClickListener { dlg.dismiss() }; pressable() }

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
        val back = button(I18n.t("tut_back"), SURFACE2, TXT) {}
        val next = button(I18n.t("tut_next"), ACCENT, BG) {}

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
            next.text = if (i == steps.size - 1) I18n.t("tut_done") else I18n.t("tut_next")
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
        wrap.addView(ThumbScroll(this, 0, MUTED, ACCENT, 0).apply { addView(mid) }, LinearLayout.LayoutParams(-1, 0, 1f))
        wrap.addView(dots, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        val btns = LinearLayout(this)
        btns.addView(back, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        btns.addView(next, LinearLayout.LayoutParams(0, -2, 1.4f))
        wrap.addView(btns, LinearLayout.LayoutParams(-1, -2))
        fill()
        dlg.setContentView(wrap)
        rtl(wrap)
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

    private fun rtl(v: View) { v.layoutDirection = if (I18n.rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }

    /** Pilih bahasa aplikasi. Setelah dipilih, layar dibangun ulang dengan bahasa baru. */
    private fun showLanguage() {
        val dlg = android.app.Dialog(this)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(SURFACE).apply { setStroke(dp(1), SURFACE2); cornerRadius = dp(22).toFloat() }
            setPadding(dp(18), dp(18), dp(18), dp(14))
        }
        card.addView(text(I18n.t("lang_title"), 22f, TXT).apply { typeface = Typeface.DEFAULT_BOLD })
        card.addView(text(I18n.t("lang_note"), 13f, MUTED), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(6) })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        I18n.LANGS.forEach { lg ->
            val on = lg.tag == I18n.cur
            val row = IconLabel(this, if (on) Ic.CHECK else Ic.NONE, lg.name, 15f, if (on) BG else TXT, 18, false).apply {
                background = box(if (on) ACCENT else SURFACE2)
                setPadding(dp(14), dp(13), dp(14), dp(13)); pressable()
                setOnClickListener {
                    dlg.dismiss()
                    if (lg.tag != I18n.cur) { prefs.lang = lg.tag; I18n.cur = lg.tag; recreate() }
                }
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        card.addView(ThumbScroll(this, 0, MUTED, ACCENT, 0).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        card.addView(iconButton(Ic.CLOSE, I18n.t("lang_close"), SURFACE2, TXT) { dlg.dismiss() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        rtl(card)
        dlg.setContentView(card)
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.show()
        dlg.window?.setLayout(resources.displayMetrics.widthPixels - dp(32), (resources.displayMetrics.heightPixels * 0.8f).toInt())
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
    private fun seek(p: LinearLayout, title: String, min: Int, max: Int, cur: Int, unit: String, fmt: ((Int) -> String)? = null, onChange: (Int) -> Unit) {
        fun lab(v: Int) = fmt?.invoke(v) ?: "$v $unit"
        val tv = text("$title: ${lab(cur)}", 14f, TXT)
        add(p, tv)
        add(p, SeekBar(this).apply {
            this.max = max - min; progress = cur - min
            thumbTintList = ColorStateList.valueOf(ACCENT); progressTintList = ColorStateList.valueOf(ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, v: Int, u: Boolean) { onChange(v + min); tv.text = "$title: ${lab(v + min)}" }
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
            val opened = openChessApp()
            // notif baru (pulau yang jatuh dari atas lalu membesar) tampil dari layanan overlay, di atas aplikasi catur
            startService(Intent(this, OverlayService::class.java).setAction("notice")
                .putExtra("msg", I18n.t(if (opened) "toast_open" else "toast_noapp")).putExtra("warn", !opened))
            if (!opened) moveTaskToBack(true)
        }
    }
}
