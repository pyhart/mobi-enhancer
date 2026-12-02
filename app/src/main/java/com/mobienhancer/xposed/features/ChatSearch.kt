package com.mobienhancer.xposed.features

import android.app.Activity
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.mobienhancer.Const
import com.mobienhancer.xposed.XPrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Telegram-style in-chat keyword search. Adds a round red search button; tapping it opens a search
 * bar that scans the loaded messages in the chat RecyclerView, scrolls to matches and highlights them
 * (prev/next to step through). Works over the messages currently loaded in the list.
 */
object ChatSearch {
    private const val CHAT_ACTIVITY = "mobi.mangatoon.im.ui.detail.IMConversationDetailActivity"
    private const val TAG_DONE = 0x7E000020
    private val main = Handler(Looper.getMainLooper())
    private val red = Color.parseColor(Const.BRAND_RED)

    fun install(lp: XC_LoadPackage.LoadPackageParam) {
        if (!XPrefs.bool(Const.KEY_CHAT_SEARCH, false)) return
        try {
            XposedHelpers.findAndHookMethod(CHAT_ACTIVITY, lp.classLoader, "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        main.postDelayed({ addButton(act) }, 650)
                    }
                })
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] search install: ${t.message}")
        }
    }

    private fun addButton(act: Activity) {
        try {
            val root = act.window?.decorView as? ViewGroup ?: return
            if (root.findViewById<View?>(TAG_DONE) != null) return
            val d = act.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()

            val btn = TextView(act).apply {
                id = TAG_DONE
                text = "🔍"
                textSize = 16f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setBackgroundColor(red)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                elevation = dp(10).toFloat()
                setOnClickListener { toggleBar(act) }
            }
            val lp = FrameLayout.LayoutParams(dp(42), dp(42)).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = dp(70); rightMargin = dp(12)
            }
            root.addView(btn, lp)
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] search addButton: ${t.message}")
        }
    }

    private const val BAR_ID = 0x7E000021
    private var matches: MutableList<View> = mutableListOf()
    private var idx = 0

    private fun toggleBar(act: Activity) {
        val root = act.window?.decorView as? ViewGroup ?: return
        val existing = root.findViewById<View?>(BAR_ID)
        if (existing != null) { root.removeView(existing); clearHighlights(); return }

        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val bar = LinearLayout(act).apply {
            id = BAR_ID
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#1A1A1A"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            gravity = Gravity.CENTER_VERTICAL
        }
        val input = EditText(act).apply {
            hint = "Search in chat"
            setHintTextColor(Color.parseColor("#888888"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val count = TextView(act).apply { setTextColor(red); text = ""; setPadding(dp(8), 0, dp(8), 0) }
        val prev = navBtn(act, "↑") { step(-1, count) }
        val next = navBtn(act, "↓") { step(1, count) }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { runSearch(act, s?.toString() ?: "", count) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        bar.addView(input)
        bar.addView(count)
        bar.addView(prev)
        bar.addView(next)
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
            gravity = Gravity.TOP; topMargin = dp(58)
        }
        root.addView(bar, lp)
        input.requestFocus()
    }

    private fun navBtn(act: Activity, label: String, onClick: () -> Unit): TextView {
        val d = act.resources.displayMetrics.density
        return TextView(act).apply {
            text = label; setTextColor(Color.WHITE); textSize = 18f
            setPadding((12 * d).toInt(), 0, (12 * d).toInt(), 0)
            setOnClickListener { onClick() }
        }
    }

    private fun runSearch(act: Activity, q: String, count: TextView) {
        clearHighlights()
        matches = mutableListOf(); idx = 0
        if (q.isBlank()) { count.text = ""; return }
        val root = act.window?.decorView as? ViewGroup ?: return
        val rv = findRecyclerView(root) ?: return
        collectMatches(rv, q)
        count.text = if (matches.isEmpty()) "0" else "1/${matches.size}"
        if (matches.isNotEmpty()) focus(matches[0])
    }

    private fun step(dir: Int, count: TextView) {
        if (matches.isEmpty()) return
        idx = (idx + dir + matches.size) % matches.size
        count.text = "${idx + 1}/${matches.size}"
        focus(matches[idx])
    }

    private val highlighted = mutableListOf<View>()
    private fun focus(v: View) {
        v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), true)
        v.setBackgroundColor(Color.parseColor("#33EC3B5A"))
        highlighted.add(v)
    }

    private fun clearHighlights() {
        for (v in highlighted) try { v.setBackgroundColor(Color.TRANSPARENT) } catch (_: Throwable) {}
        highlighted.clear()
    }

    private fun collectMatches(v: View, q: String) {
        if (v is TextView && v.text != null && v.text.toString().contains(q, true)) matches.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) collectMatches(v.getChildAt(i), q)
    }

    private fun findRecyclerView(v: View): View? {
        var k: Class<*>? = v.javaClass
        while (k != null) { if (k.name == "androidx.recyclerview.widget.RecyclerView") return v; k = k.superclass }
        if (v is ViewGroup) for (i in 0 until v.childCount) findRecyclerView(v.getChildAt(i))?.let { return it }
        return null
    }
}
