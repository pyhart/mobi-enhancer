package com.mobienhancer

import android.content.Context
import android.content.SharedPreferences

/**
 * Settings store, written by the module app and read by the hooks.
 *
 * App side ([Prefs]) writes with MODE_WORLD_READABLE so LSPosed (xposedsharedprefs=true) can expose
 * the file to the hooked MangaToon process. On a device without the module active that mode throws,
 * so we fall back to private mode — the app still works, the hooks just can't read it yet.
 */
object Prefs {
    @Suppress("DEPRECATION")
    private fun prefs(ctx: Context): SharedPreferences = try {
        ctx.getSharedPreferences(Const.PREFS, Context.MODE_WORLD_READABLE)
    } catch (e: SecurityException) {
        ctx.getSharedPreferences(Const.PREFS, Context.MODE_PRIVATE)
    }

    fun getBool(ctx: Context, key: String, def: Boolean): Boolean = prefs(ctx).getBoolean(key, def)

    fun setBool(ctx: Context, key: String, value: Boolean) {
        prefs(ctx).edit().putBoolean(key, value).apply()
    }

    fun getString(ctx: Context, key: String, def: String): String =
        prefs(ctx).getString(key, def) ?: def

    fun setString(ctx: Context, key: String, value: String) {
        prefs(ctx).edit().putString(key, value).apply()
    }
}
