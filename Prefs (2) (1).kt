package com.chesshelper

import android.content.Context

class Prefs(c: Context) {
    private val sp = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    companion object {
        val PRESET = intArrayOf(
            0xFF2E9E5B.toInt(), 0xFF2979FF.toInt(), 0xFFFF9800.toInt(), 0xFFE53935.toInt(),
            0xFFFFEB3B.toInt(), 0xFF9C27B0.toInt(), 0xFF00BCD4.toInt(), 0xFFFFFFFF.toInt()
        )
        val DEF = intArrayOf(PRESET[0], PRESET[1], PRESET[2])
    }
    fun color(i: Int) = sp.getInt("c$i", DEF[i])
    fun setColor(i: Int, v: Int) = sp.edit().putInt("c$i", v).apply()
    var width: Int
        get() = sp.getInt("w", 8)
        set(v) = sp.edit().putInt("w", v).apply()
    var count: Int
        get() = sp.getInt("lines", 3)
        set(v) = sp.edit().putInt("lines", v).apply()
    var seconds: Int
        get() = sp.getInt("t", 3)
        set(v) = sp.edit().putInt("t", v).apply()
    var white: Boolean
        get() = sp.getBoolean("white", true)
        set(v) = sp.edit().putBoolean("white", v).apply()
    /** 0 = otomatis, 1 = selalu putih, 2 = selalu hitam. `white` = warna yang sedang dipakai. */
    var mode: Int
        get() = sp.getInt("mode", 0)
        set(v) {
            sp.edit().putInt("mode", v).apply()
            if (v != 0) white = v == 1
        }
    /** Tutup menu otomatis setelah saran muncul, supaya papan tidak tertutup. */
    var autoClose: Boolean
        get() = sp.getBoolean("autoclose", true)
        set(v) = sp.edit().putBoolean("autoclose", v).apply()
    var bubX: Int
        get() = sp.getInt("bubx", -1)
        set(v) = sp.edit().putInt("bubx", v).apply()
    var bubY: Int
        get() = sp.getInt("buby", -1)
        set(v) = sp.edit().putInt("buby", v).apply()
    var bx: Float
        get() = sp.getFloat("bx", 0f)
        set(v) = sp.edit().putFloat("bx", v).apply()
    var by: Float
        get() = sp.getFloat("by", 0f)
        set(v) = sp.edit().putFloat("by", v).apply()
    var bs: Float
        get() = sp.getFloat("bs", 0f)
        set(v) = sp.edit().putFloat("bs", v).apply()
    var tutorSeen: Boolean
        get() = sp.getBoolean("tutorSeen", false)
        set(v) = sp.edit().putBoolean("tutorSeen", v).apply()
    val boardSet: Boolean get() = bs > 0f
    val learned: Boolean get() = !sp.getString("tpl", "").isNullOrEmpty()
}
