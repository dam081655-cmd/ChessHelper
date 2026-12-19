package com.chesshelper

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Cek rilis terbaru di GitHub dan bandingkan dengan versi yang sedang terpasang. */
object Updater {
    private const val REPO = "dam081655-cmd/ChessHelper"

    /** Info rilis yang lebih baru. url = link unduh APK yang cocok dengan jenis yang terpasang. */
    class Info(val tag: String, val remote: Int, val url: String)

    /** ok=false: gagal cek (offline dsb). info=null dan ok=true: sudah versi terbaru. skipped: pengguna pernah menekan Nanti untuk versi ini. */
    class Status(val ok: Boolean, val local: Int, val info: Info?, val skipped: Boolean)

    fun currentCode(ctx: Context): Int {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
    }

    fun check(act: Activity, cb: (Status) -> Unit) {
        val local = try { currentCode(act) } catch (e: Exception) { 0 }
        Thread {
            val st = try { fetch(act, local) } catch (e: Exception) { Status(false, local, null, false) }
            act.runOnUiThread { if (!act.isFinishing) cb(st) }
        }.start()
    }

    private fun fetch(act: Activity, local: Int): Status {
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (c.responseCode != 200) return Status(false, local, null, false)
        val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        val tag = j.optString("tag_name")
        val remote = tag.substringAfterLast('.').toIntOrNull() ?: return Status(false, local, null, false)
        if (remote <= local) return Status(true, local, null, false)
        // pilih APK yang jenisnya sama dengan yang terpasang (penuh = ada Stockfish, lite = tanpa)
        val want = if (hasStockfish(act)) "ChessHelper.apk" else "ChessHelper-lite.apk"
        var url = j.optString("html_url")
        val assets = j.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name") == want) { url = a.optString("browser_download_url"); break }
            }
        }
        val skipped = act.getSharedPreferences("updater", Context.MODE_PRIVATE).getInt("skip", 0) >= remote
        return Status(true, local, Info(tag, remote, url), skipped)
    }

    private fun hasStockfish(act: Activity): Boolean =
        File(act.applicationInfo.nativeLibraryDir).list()?.any { it.contains("stockfish") } == true

    /** Buka link unduh APK; setelah selesai, ketuk filenya untuk memasang menimpa versi lama. */
    fun download(act: Activity, info: Info) {
        try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.url))) } catch (e: Exception) { }
    }

    fun skip(act: Activity, info: Info) {
        act.getSharedPreferences("updater", Context.MODE_PRIVATE).edit().putInt("skip", info.remote).apply()
    }

    /** Dialog Update / Nanti. */
    fun prompt(act: Activity, info: Info, local: Int) {
        if (act.isFinishing) return
        AlertDialog.Builder(act, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Update tersedia")
            .setMessage("Versi ${info.tag} sudah tersedia. Kamu masih memakai v1.0.$local.\n\nUnduh lalu pasang, langsung menimpa versi lama dan data tetap aman.")
            .setPositiveButton("Update") { _, _ -> download(act, info) }
            .setNegativeButton("Nanti") { _, _ -> skip(act, info) }
            .show()
    }
}
