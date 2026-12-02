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
import android.view.MotionEvent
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
 * WhatsApp-style voice note, merged into MangaToon's own input bar (not a floating button at the
 * bottom of the screen). Our round red mic takes the send button's slot and shows while the text box
 * is empty (typing swaps back to the native send). Press-and-hold shows an in-row recording strip
 * (blinking dot + timer + "slide to cancel") that sits in the input bar itself. The actual record +
 * signed send is still done by MangaToon's own mic: we forward touch events to it.
 */
object VoiceNote {
    private const val CHAT_ACTIVITY = "mobi.mangatoon.im.ui.detail.IMConversationDetailActivity"
    private const val BTN_ID = 0x7E000030
    private const val STRIP_ID = 0x7E000031
    private val main = Handler(Looper.getMainLooper())
    private val red = Color.parseColor(Const.BRAND_RED)

    fun install(lp: XC_LoadPackage.LoadPackageParam) {
        if (!XPrefs.bool(Const.KEY_VOICE_NOTES, false)) return
        try {
            XposedHelpers.findAndHookMethod(CHAT_ACTIVITY, lp.classLoader, "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        main.postDelayed({ addMic(act) }, 650)
                    }
                })
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] voice install: ${t.message}")
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addMic(act: Activity) {
        try {
            val root = act.window?.decorView as? ViewGroup ?: return
            if (root.findViewById<View?>(BTN_ID) != null) return
            val edit = findEditText(root) ?: return
            val bar = edit.parent as? ViewGroup ?: return
            val nativeMic = findNativeMic(bar, edit)
            val sendBtn = findSendButton(bar, edit)
            val d = act.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()

            val size = dp(40)
            val mic = FrameLayout(act).apply {
                id = BTN_ID
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(red) }
                elevation = dp(4).toFloat()
                addView(MicView(act, Color.WHITE).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
                })
            }

            var startX = 0f
            var cancelled = false
            mic.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = ev.rawX; cancelled = false
                        mic.animate().scaleX(1.25f).scaleY(1.25f).setDuration(120).start()
                        showStrip(act, bar)
                        forward(nativeMic, ev, MotionEvent.ACTION_DOWN)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val slide = startX - ev.rawX
                        updateStrip(act, slide)
                        if (slide > dp(110) && !cancelled) {
                            cancelled = true
                            forward(nativeMic, ev, MotionEvent.ACTION_CANCEL)
                            endGesture(act, bar, mic)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (!cancelled) forward(nativeMic, ev, ev.actionMasked)
                        endGesture(act, bar, mic)
                    }
                }
                true
            }

            // Place our mic in the send button's slot; toggle mic<->send by whether text is empty.
            val sendIdx = if (sendBtn != null) bar.indexOfChild(sendBtn).coerceAtLeast(0) else bar.childCount
            bar.addView(mic, sendIdx, LinearLayout.LayoutParams(size, size).apply {
                gravity = Gravity.CENTER_VERTICAL; leftMargin = dp(4); rightMargin = dp(8)
            })

            fun sync() {
                val empty = edit.text?.isBlank() ?: true
                mic.visibility = if (empty) View.VISIBLE else View.GONE
                sendBtn?.visibility = if (empty) View.GONE else View.VISIBLE
            }
            edit.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = sync()
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
            sync()
            XposedBridge.log("[${Const.LOG_TAG}] voice mic merged (nativeMic=${nativeMic != null} send=${sendBtn != null})")
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] voice addMic: ${t.message}")
        }
    }

    private fun endGesture(act: Activity, bar: ViewGroup, mic: View) {
        mic.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        removeStrip(bar)
    }

    /** Re-dispatch our touch to MangaToon's own mic so it records / sends. */
    private fun forward(target: View?, ev: MotionEvent, action: Int) {
        target ?: return
        try {
            val loc = IntArray(2); target.getLocationOnScreen(loc)
            val m = MotionEvent.obtain(
                ev.downTime, ev.eventTime, action,
                (loc[0] + target.width / 2).toFloat(), (loc[1] + target.height / 2).toFloat(), 0
            )
            target.dispatchTouchEvent(m); m.recycle()
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] voice forward: ${t.message}")
        }
    }

    // --- in-row recording strip (blinking dot + timer + slide to cancel) ---

    private var recordStart = 0L
    private val ticker = object : Runnable {
        override fun run() {
            strip?.let { s ->
                val t = (System.currentTimeMillis() - recordStart) / 1000
                s.findViewWithTag<TextView>("timer")?.text = "%d:%02d".format(t / 60, t % 60)
                val dot = s.findViewWithTag<View>("dot")
                dot?.alpha = if ((dot?.alpha ?: 1f) > 0.5f) 0.2f else 1f
                main.postDelayed(this, 500)
            }
        }
    }
    private var strip: LinearLayout? = null
    private var stripHost: ViewGroup? = null

    private fun showStrip(act: Activity, bar: ViewGroup) {
        val root = act.window?.decorView as? ViewGroup ?: return
        if (root.findViewById<View?>(STRIP_ID) != null) return
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val s = LinearLayout(act).apply {
            id = STRIP_ID
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#141414"))
            elevation = dp(8).toFloat()
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        val dot = View(act).apply {
            tag = "dot"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(red) }
        }
        val timer = TextView(act).apply {
            tag = "timer"; text = "0:00"; setTextColor(Color.WHITE); textSize = 15f
            setPadding(dp(10), 0, dp(10), 0)
        }
        val hint = TextView(act).apply {
            text = "‹ slide to cancel"; setTextColor(Color.parseColor("#BBBBBB")); textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            gravity = Gravity.CENTER
        }
        s.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)))
        s.addView(timer); s.addView(hint)

        // Overlay exactly over the input bar's row (so it reads as replacing the input, not a banner).
        val barLoc = IntArray(2); bar.getLocationOnScreen(barLoc)
        val rootLoc = IntArray(2); root.getLocationOnScreen(rootLoc)
        val lp = FrameLayout.LayoutParams(bar.width, bar.height).apply {
            leftMargin = barLoc[0] - rootLoc[0]; topMargin = barLoc[1] - rootLoc[1]
        }
        root.addView(s, lp)
        strip = s; stripHost = root
        recordStart = System.currentTimeMillis()
        main.post(ticker)
    }

    private fun updateStrip(act: Activity, slide: Float) {
        val s = strip ?: return
        val d = act.resources.displayMetrics.density
        s.alpha = (1f - slide / (d * 150)).coerceIn(0.35f, 1f)
    }

    private fun removeStrip(bar: ViewGroup) {
        main.removeCallbacks(ticker)
        stripHost?.findViewById<View?>(STRIP_ID)?.let { stripHost?.removeView(it) }
        strip = null; stripHost = null
    }

    // --- input-bar discovery ---

    private fun findEditText(v: View): EditText? {
        if (v is EditText) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findEditText(v.getChildAt(i))?.let { return it }
        return null
    }

    /** MangaToon's mic = the clickable view just LEFT of the EditText (closest one before it). */
    private fun findNativeMic(bar: ViewGroup, edit: EditText): View? {
        val editL = locX(edit)
        var best: View? = null; var bestR = -1
        forEachClickable(bar) { v ->
            val r = locX(v) + v.width
            if (r <= editL + 8 && r > bestR && v !== edit) { best = v; bestR = r }
        }
        return best
    }

    /** MangaToon's send = the right-most clickable view after the EditText. */
    private fun findSendButton(bar: ViewGroup, edit: EditText): View? {
        val editR = locX(edit) + edit.width
        var best: View? = null; var bestL = Int.MAX_VALUE
        forEachClickable(bar) { v ->
            val l = locX(v)
            if (l >= editR - 8 && l < bestL && v !== edit) { best = v; bestL = l }
        }
        // prefer the right-most of those to the right of the edit
        var rightMost: View? = null; var bestRx = -1
        forEachClickable(bar) { v ->
            val l = locX(v)
            if (l >= editR - 8 && locX(v) > bestRx && v !== edit) { rightMost = v; bestRx = locX(v) }
        }
        return rightMost ?: best
    }

    private fun locX(v: View): Int { val a = IntArray(2); v.getLocationOnScreen(a); return a[0] }

    private fun forEachClickable(v: View, action: (View) -> Unit) {
        if (v.isClickable) action(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) forEachClickable(v.getChildAt(i), action)
    }

    /** A simple mic glyph drawn on canvas (vector, no asset). */
    private class MicView(ctx: Context, color: Int) : View(ctx) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            stroke.strokeWidth = w * 0.09f
            val capsuleW = w * 0.34f
            val left = (w - capsuleW) / 2; val right = left + capsuleW
            val top = h * 0.14f; val bot = h * 0.56f
            canvas.drawRoundRect(left, top, right, bot, capsuleW / 2, capsuleW / 2, fill)
            // arc cradle
            val r = w * 0.26f
            val cx = w / 2; val cy = h * 0.5f
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, 20f, 140f, false, stroke)
            // stand + base
            canvas.drawLine(cx, cy + r, cx, h * 0.84f, stroke)
            canvas.drawLine(w * 0.34f, h * 0.84f, w * 0.66f, h * 0.84f, stroke)
        }
    }
}
