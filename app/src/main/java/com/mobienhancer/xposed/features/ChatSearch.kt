package com.mobienhancer.xposed.features

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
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
 * Telegram-style in-chat keyword search, merged INTO the app's own header (a glassy floating search
 * icon sits next to the "..." menu) rather than floating over the UI. Tapping it inserts a search bar
 * directly below the header (in the real layout, pushing the list down -- not an overlay). The bar
 * scans the loaded messages, scrolls to matches and highlights them in MangaToon red, with prev/next.
 */
object ChatSearch {
    private const val CHAT_ACTIVITY = "mobi.mangatoon.im.ui.detail.IMConversationDetailActivity"
    private const val BTN_ID = 0x7E000020
    private const val BAR_ID = 0x7E000021
    private val main = Handler(Looper.getMainLooper())
    private val red = Color.parseColor(Const.BRAND_RED)

    fun install(lp: XC_LoadPackage.LoadPackageParam) {
        if (!XPrefs.bool(Const.KEY_CHAT_SEARCH, false)) return
        try {
            XposedHelpers.findAndHookMethod(CHAT_ACTIVITY, lp.classLoader, "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        main.postDelayed({ addButton(act) }, 600)
                    }
                })
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] search install: ${t.message}")
        }
    }

    private fun addButton(act: Activity) {
        try {
            val root = act.window?.decorView as? ViewGroup ?: return
            if (root.findViewById<View?>(BTN_ID) != null) return
            val header = findHeader(root) ?: run {
                XposedBridge.log("[${Const.LOG_TAG}] search: header not found"); return
            }
            val d = act.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()

            // Glassy floating pill: translucent white fill + hairline border, white magnifier inside.
            val glass = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#33FFFFFF"))
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
            val size = dp(34)
            val btn = FrameLayout(act).apply {
                id = BTN_ID
                background = glass
                elevation = dp(6).toFloat()
                addView(MagnifierView(act, Color.WHITE).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
                })
                setOnClickListener { toggleBar(act) }
            }
            // Insert just before the right-most clickable child (the "..." menu) so it sits inside the bar.
            val moreIdx = (header.childCount - 1 downTo 0).firstOrNull { header.getChildAt(it).isClickable } ?: header.childCount
            val lp = LinearLayout.LayoutParams(size, size).apply {
                gravity = Gravity.CENTER_VERTICAL
                rightMargin = dp(4); leftMargin = dp(4)
            }
            header.addView(btn, moreIdx, lp)
            XposedBridge.log("[${Const.LOG_TAG}] search icon merged into header")
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] search addButton: ${t.message}")
        }
    }

    @SuppressLint("SetTextI18n")
    private fun toggleBar(act: Activity) {
        val root = act.window?.decorView as? ViewGroup ?: return
        val header = findHeader(root) ?: return
        val existing = root.findViewById<View?>(BAR_ID)
        if (existing != null) { root.removeView(existing); clearHighlights(); return }

        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val bar = LinearLayout(act).apply {
            id = BAR_ID
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#1A1A1A"))
            setPadding(dp(14), dp(8), dp(14), dp(8))
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(12).toFloat()
        }
        val input = EditText(act).apply {
            hint = "Search in chat"
            setHintTextColor(Color.parseColor("#888888"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val count = TextView(act).apply { setTextColor(red); text = ""; setPadding(dp(8), 0, dp(8), 0) }
        val prev = navBtn(act, "↑") { step(-1, count) }
        val next = navBtn(act, "↓") { step(1, count) }
        val close = navBtn(act, "✕") { toggleBar(act) }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { runSearch(act, s?.toString() ?: "", count) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        bar.addView(input); bar.addView(count); bar.addView(prev); bar.addView(next); bar.addView(close)

        // Sit exactly at the header's bottom edge, above everything (so it can't hide behind the bar).
        val hl = IntArray(2); header.getLocationInWindow(hl)
        val rl = IntArray(2); root.getLocationInWindow(rl)
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply {
            topMargin = (hl[1] - rl[1]) + header.height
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

    // --- search over loaded messages ---

    private var matches: MutableList<View> = mutableListOf()
    private var idx = 0
    private val highlighted = mutableListOf<View>()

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

    // --- view-tree helpers ---

    private fun findRecyclerView(v: View): View? {
        var k: Class<*>? = v.javaClass
        while (k != null) { if (k.name == "androidx.recyclerview.widget.RecyclerView") return v; k = k.superclass }
        if (v is ViewGroup) for (i in 0 until v.childCount) findRecyclerView(v.getChildAt(i))?.let { return it }
        return null
    }

    /** The app's top bar: a horizontal LinearLayout at the very top with at least one clickable child. */
    private fun findHeader(root: ViewGroup): ViewGroup? {
        val q = ArrayDeque<View>(); q.add(root)
        while (q.isNotEmpty()) {
            val v = q.removeFirst()
            if (v is LinearLayout && v.orientation == LinearLayout.HORIZONTAL) {
                val loc = IntArray(2); v.getLocationInWindow(loc)
                if (loc[1] in 0..250 && v.height in 110..340 && v.childCount >= 2 &&
                    (0 until v.childCount).any { v.getChildAt(it).isClickable }
                ) return v
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) q.add(v.getChildAt(i))
        }
        return null
    }

    /** A crisp magnifier drawn on canvas (vector, no asset needed). */
    private class MagnifierView(ctx: Context, color: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            val s = Math.min(width, height).toFloat()
            p.strokeWidth = s * 0.11f
            val r = s * 0.30f
            val cx = s * 0.42f; val cy = s * 0.42f
            canvas.drawCircle(cx, cy, r, p)
            val d = r * 0.70f
            canvas.drawLine(cx + d, cy + d, s * 0.86f, s * 0.86f, p)
        }
    }
}
