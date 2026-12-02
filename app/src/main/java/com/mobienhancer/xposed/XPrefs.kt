package com.mobienhancer.xposed

import com.mobienhancer.Const
import de.robv.android.xposed.XSharedPreferences

/**
 * Hook-side view of the module's settings, read from the MangaToon process. Backed by
 * XSharedPreferences, which LSPosed exposes because the module declares xposedsharedprefs=true.
 */
object XPrefs {
    private val prefs: XSharedPreferences by lazy {
        XSharedPreferences(Const.SELF_PACKAGE, Const.PREFS).apply { makeWorldReadable() }
    }

    fun bool(key: String, def: Boolean): Boolean = try {
        prefs.reload()
        prefs.getBoolean(key, def)
    } catch (t: Throwable) {
        def
    }

    fun string(key: String, def: String): String = try {
        prefs.reload()
        prefs.getString(key, def) ?: def
    } catch (t: Throwable) {
        def
    }
}
