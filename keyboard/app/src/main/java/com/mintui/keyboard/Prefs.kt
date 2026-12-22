package com.mintui.keyboard

import android.content.Context
import android.content.SharedPreferences

/** All keyboard settings. Defaults here MUST match the defaults used in SettingsActivity. */
class Prefs(ctx: Context) {
    val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("mintui_keyboard", Context.MODE_PRIVATE)

    val bgOpacity get() = sp.getInt("bgOpacity", 72)
    val keyOpacity get() = sp.getInt("keyOpacity", 92)
    val blur get() = sp.getInt("blur", 60)
    val corner get() = sp.getInt("corner", 9)
    val heightScale get() = sp.getInt("height", 100)
    val theme get() = sp.getInt("theme", 0)
    val layout get() = sp.getInt("layout", 0)
    val longPressMs get() = sp.getInt("longPress", 350)
    val flickDp get() = sp.getInt("flickDp", 18)
    val scribbleDelay get() = sp.getInt("scribbleDelay", 800)

    val hints get() = sp.getBoolean("hints", true)
    val shortcutBar get() = sp.getBoolean("shortcutBar", true)
    val resizeApp get() = sp.getBoolean("resizeApp", true)
    val autoCap get() = sp.getBoolean("autoCap", true)
    val doubleSpace get() = sp.getBoolean("doubleSpace", true)
    val haptic get() = sp.getBoolean("haptic", true)
    val sound get() = sp.getBoolean("sound", false)
    val preview get() = sp.getBoolean("preview", true)
    val animations get() = sp.getBoolean("animations", true)
    val scribble get() = sp.getBoolean("scribble", true)
    val scribbleSpace get() = sp.getBoolean("scribbleSpace", true)
}
