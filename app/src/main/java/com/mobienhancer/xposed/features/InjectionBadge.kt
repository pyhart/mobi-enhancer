package com.mobienhancer.xposed.features

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.mobienhancer.Const
import com.mobienhancer.xposed.XPrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Proof-of-injection: a small "ME" badge pinned to every MangaToon screen. If it shows, the module
 * is loaded and can draw into the host's view tree. Tapping it confirms which screen we're on.
 * This is the first thing to build on: once the badge appears, real features (swipe-to-reply, voice
 * notes) are just more views/gestures added the same way, scoped to the right screens.
 */
object InjectionBadge {
    // Stable id so we add the badge at most once per decor view.
    private const val BADGE_ID = 0x7E000001

    fun install(lp: de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam) {
        try {
            // super.onResume() is mandatory for every Activity, so hooking the base method fires
            // for all screens without knowing any of MangaToon's (obfuscated) class names.
            XposedHelpers.findAndHookMethod(
                Activity::class.java, "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        if (!XPrefs.bool(Const.KEY_BADGE, true)) return
                        addBadge(activity)
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] badge install failed: ${t.message}")
        }
    }

    private fun addBadge(activity: Activity) {
        try {
            val root = activity.window?.decorView as? ViewGroup ?: return
            if (root.findViewById<View?>(BADGE_ID) != null) return
            val density = activity.resources.displayMetrics.density
            fun dp(v: Int) = (v * density).toInt()

            val badge = TextView(activity).apply {
                id = BADGE_ID
                text = "ME"
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setBackgroundColor(Color.parseColor(Const.BRAND_RED))
                elevation = dp(16).toFloat()
                translationZ = dp(16).toFloat()
                setOnClickListener {
                    Toast.makeText(
                        activity,
                        "mobi-enhancer active - ${activity.javaClass.name}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            val params = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                bottomMargin = dp(96)
                rightMargin = dp(14)
            }
            root.addView(badge, params)
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] addBadge failed: ${t.message}")
        }
    }
}
