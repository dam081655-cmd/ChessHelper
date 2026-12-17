package com.chesshelper

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private lateinit var prefs: Prefs

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        prefs = Prefs(this)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(28), dp(16), dp(28)) }
        fun label(t: String) = TextView(this).apply { text = t; textSize = 15f; setPadding(0, dp(14), 0, dp(4)) }

        root.addView(TextView(this).apply { text = "♞ Chess Helper"; textSize = 22f })
        root.addView(Button(this).apply {
            text = "1. Izinkan tampil di atas aplikasi lain"
            setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        })

        val names = arrayOf("Warna panah langkah terbaik", "Warna panah alternatif ke-2", "Warna panah alternatif ke-3")
        for (k in 0..2) {
            root.addView(label(names[k]))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val chips = ArrayList<TextView>()
            fun refresh() { for ((j, ch) in chips.withIndex()) ch.text = if (Prefs.PRESET[j] == prefs.color(k)) "✓" else "" }
            for ((j, col) in Prefs.PRESET.withIndex()) {
                val chip = TextView(this).apply {
                    gravity = Gravity.CENTER; textSize = 16f; setTextColor(Color.BLACK)
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col); setStroke(dp(1), 0xFF888888.toInt()) }
                    setOnClickListener { prefs.setColor(k, col); refresh() }
                }
                row.addView(chip, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(6) })
                chips.add(chip)
            }
            refresh()
            root.addView(row)
        }

        fun seek(title: String, min: Int, max: Int, cur: Int, unit: String, onChange: (Int) -> Unit) {
            val tv = label("$title: $cur $unit")
            root.addView(tv)
            root.addView(SeekBar(this).apply {
                this.max = max - min; progress = cur - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { onChange(p + min); tv.text = "$title: ${p + min} $unit" }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            })
        }
        seek("Ketebalan panah", 3, 20, prefs.width, "dp") { prefs.width = it }
        seek("Jumlah panah", 1, 3, prefs.count, "") { prefs.count = it }
        seek("Waktu mikir engine", 1, 10, prefs.seconds, "detik") { prefs.seconds = it }

        root.addView(label("Kamu main sebagai (posisi bawah papan)"))
        val rg = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val rw = RadioButton(this).apply { text = "Putih"; id = 1 }
        val rb = RadioButton(this).apply { text = "Hitam"; id = 2 }
        rg.addView(rw); rg.addView(rb)
        rg.check(if (prefs.white) 1 else 2)
        rg.setOnCheckedChangeListener { _, id -> prefs.white = id == 1 }
        root.addView(rg)

        root.addView(Button(this).apply {
            text = "2. Mulai overlay"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Izinkan overlay dulu (tombol 1)", Toast.LENGTH_LONG).show(); return@setOnClickListener
                }
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(mpm.createScreenCaptureIntent(), 7)
            }
        })
        root.addView(TextView(this).apply {
            textSize = 13f; setPadding(0, dp(16), 0, 0)
            text = "Cara pakai:\n1) Buka aplikasi catur, mulai game baru (posisi awal).\n2) Di panel melayang tekan \"Papan\", lalu ketuk pojok kiri-atas dan pojok kanan-bawah papan.\n3) Tekan \"Belajar\" saat papan masih posisi awal.\n4) Saat gilamu, tekan \"Saran\" dan panah muncul di papan.\nTombol ↕ memindah panel atas/bawah (jangan sampai menutupi papan)."
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 7 && res == RESULT_OK && data != null) {
            startForegroundService(Intent(this, OverlayService::class.java).putExtra("code", res).putExtra("data", data))
            Toast.makeText(this, "Overlay aktif. Buka aplikasi catur.", Toast.LENGTH_LONG).show()
            moveTaskToBack(true)
        }
    }
}
