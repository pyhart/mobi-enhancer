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
 * WhatsApp-style voice note merged into MangaToon's input bar. Our round red mic takes the send
 * button's slot while the text box is empty. We still let MangaToon's own mic do the actual record +
 * signed send (reliable), but we HIDE its native "Hold to Talk" panel at runtime (found by its text)
 * and drive it with forwarded touches, showing our own UI instead: a timer, slide-LEFT to cancel, and
 * slide-UP to lock (hands-free) with Send / cancel buttons.
 */
object VoiceNote {
    private const val CHAT_ACTIVITY = "mobi.mangatoon.im.ui.detail.IMConversationDetailActivity"
    private const val BTN_ID = 0x7E000030
    private const val OVERLAY_ID = 0x7E000031
    private val main = Handler(Looper.getMainLooper())
    private val red = Color.parseColor(Const.BRAND_RED)
    // Strings unique to MangaToon's native recording panel (must NOT match our own overlay text).
    private val NATIVE_HINTS = listOf("hold to talk", "headset for better", "release to send", "press to talk")

    // recording state
    private var recording = false
    private var locked = false
    private var startX = 0f
    private var startY = 0f
    private var recordStart = 0L
    private var gestureDownTime = 0L
    private var nativeMic: View? = null
    private var hiddenPanels = mutableListOf<View>()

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
            nativeMic = findNativeMic(bar, edit)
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

            mic.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = ev.rawX; startY = ev.rawY
                        mic.animate().scaleX(1.25f).scaleY(1.25f).setDuration(120).start()
                        beginRecording(act)
                    }
                    MotionEvent.ACTION_MOVE -> if (recording && !locked) {
                        val slideLeft = startX - ev.rawX
                        val slideUp = startY - ev.rawY
                        if (slideUp > dp(90)) lockRecording(act)
                        else if (slideLeft > dp(110)) cancelRecording(act)
                        else updateOverlay(act, slideLeft, slideUp)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        mic.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                        if (recording && !locked) finishAndSend(act)
                    }
                }
                true
            }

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

    // --- recording lifecycle ---

    private fun beginRecording(act: Activity) {
        recording = true; locked = false
        recordStart = System.currentTimeMillis()
        gestureDownTime = android.os.SystemClock.uptimeMillis()
        forward(nativeMic, MotionEvent.ACTION_DOWN)   // native starts recording
        // Native panel pops up slightly after; hide it a few times.
        for (delay in longArrayOf(0, 60, 140, 260)) main.postDelayed({ hideNativePanels(act) }, delay)
        showOverlay(act)
        main.post(ticker)
    }

    private fun cancelRecording(act: Activity) {
        if (!recording) return
        recording = false; locked = false
        forward(nativeMic, MotionEvent.ACTION_CANCEL) // native aborts (no send)
        cleanup(act)
    }

    private fun finishAndSend(act: Activity) {
        if (!recording) return
        recording = false; locked = false
        forward(nativeMic, MotionEvent.ACTION_UP)     // native stops + sends
        cleanup(act)
    }

    private fun lockRecording(act: Activity) {
        locked = true
        // Keep the native touch "held" (we simply never send UP until the user taps Send).
        switchToLocked(act)
    }

    private fun cleanup(act: Activity) {
        main.removeCallbacks(ticker)
        removeOverlay(act)
        restoreNativePanels()
    }

    // --- hide MangaToon's native recording panel ---

    private fun hideNativePanels(act: Activity) {
        val sh = act.resources.displayMetrics.heightPixels
        val sw = act.resources.displayMetrics.widthPixels
        for (rootView in allWindowRootViews(act)) {
            val tv = findTextViewContaining(rootView, NATIVE_HINTS) ?: continue
            // Climb to the SMALLEST panel-sized ancestor (not the whole screen).
            var v: View? = tv
            var panel: View = tv
            while (v != null && v !== rootView) {
                if (v.height > sh * 0.15 && v.width > sw * 0.5 && v.height < sh * 0.9) { panel = v; break }
                v = v.parent as? View
            }
            if (panel.visibility != View.INVISIBLE) {
                panel.visibility = View.INVISIBLE
                if (!hiddenPanels.contains(panel)) hiddenPanels.add(panel)
            }
        }
    }

    private fun restoreNativePanels() {
        for (p in hiddenPanels) try { p.visibility = View.VISIBLE } catch (_: Throwable) {}
        hiddenPanels.clear()
    }

    // --- our overlay UI (unlocked: timer + slide hints; locked: timer + trash + send) ---

    private fun showOverlay(act: Activity) {
        val root = act.window?.decorView as? ViewGroup ?: return
        if (root.findViewById<View?>(OVERLAY_ID) != null) return
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(act).apply {
            id = OVERLAY_ID
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141414"))
            elevation = dp(16).toFloat()
            setPadding(dp(16), dp(10), dp(16), dp(10))
            gravity = Gravity.CENTER_VERTICAL
        }
        // row 1: red dot + timer + hint
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(View(act).apply {
            tag = "dot"; background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(red) }
        }, LinearLayout.LayoutParams(dp(10), dp(10)))
        row.addView(TextView(act).apply {
            tag = "timer"; text = "0:00"; setTextColor(Color.WHITE); textSize = 15f; setPadding(dp(10), 0, dp(10), 0)
        })
        row.addView(TextView(act).apply {
            tag = "hint"; text = "‹ slide to cancel   ↑ lock"; setTextColor(Color.parseColor("#BBBBBB")); textSize = 13f
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Bottom-anchored so it covers the input bar when unlocked and grows UP (over the messages)
        // when locked, never under the nav bar.
        val bar = findEditText(root)?.parent as? View
        box.minimumHeight = bar?.height ?: dp(56)
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM
            if (bar != null) {
                val bl = IntArray(2); bar.getLocationOnScreen(bl)
                val rl = IntArray(2); root.getLocationOnScreen(rl)
                bottomMargin = root.height - ((bl[1] - rl[1]) + bar.height)
            }
        }
        root.addView(box, lp)
    }

    private fun switchToLocked(act: Activity) {
        val root = act.window?.decorView as? ViewGroup ?: return
        val box = root.findViewById<LinearLayout?>(OVERLAY_ID) ?: return
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        box.findViewWithTag<TextView?>("hint")?.text = "🔒 locked"
        // add a row of actions: trash (cancel) + Send
        if (box.findViewWithTag<View?>("actions") == null) {
            val actions = LinearLayout(act).apply {
                tag = "actions"; orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END
                setPadding(0, dp(8), 0, 0)
            }
            actions.addView(TextView(act).apply {
                text = "Cancel"; setTextColor(Color.parseColor("#BBBBBB")); textSize = 15f
                setPadding(dp(16), dp(6), dp(16), dp(6)); setOnClickListener { cancelRecording(act) }
            })
            actions.addView(TextView(act).apply {
                text = "Send"; setTextColor(Color.WHITE); textSize = 15f
                background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(red) }
                setPadding(dp(22), dp(8), dp(22), dp(8)); setOnClickListener { finishAndSend(act) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(12) })
            box.addView(actions)
        }
    }

    private fun updateOverlay(act: Activity, slideLeft: Float, slideUp: Float) {
        val root = act.window?.decorView as? ViewGroup ?: return
        val box = root.findViewById<View?>(OVERLAY_ID) ?: return
        val d = act.resources.displayMetrics.density
        box.alpha = (1f - slideLeft / (d * 150)).coerceIn(0.4f, 1f)
    }

    private fun removeOverlay(act: Activity) {
        val root = act.window?.decorView as? ViewGroup ?: return
        root.findViewById<View?>(OVERLAY_ID)?.let { root.removeView(it) }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!recording) return
            val root = topDecor ?: return
            val box = root.findViewById<View?>(OVERLAY_ID) ?: return
            val t = (System.currentTimeMillis() - recordStart) / 1000
            box.findViewWithTag<TextView>("timer")?.text = "%d:%02d".format(t / 60, t % 60)
            val dot = box.findViewWithTag<View>("dot")
            dot?.alpha = if ((dot?.alpha ?: 1f) > 0.5f) 0.25f else 1f
            main.postDelayed(this, 500)
        }
    }
    private var topDecor: ViewGroup? = null

    // --- touch forwarding to the native mic ---

    private fun forward(target: View?, action: Int) {
        target ?: return
        try {
            val loc = IntArray(2); target.getLocationOnScreen(loc)
            val m = MotionEvent.obtain(gestureDownTime, android.os.SystemClock.uptimeMillis(), action,
                (loc[0] + target.width / 2).toFloat(), (loc[1] + target.height / 2).toFloat(), 0)
            target.dispatchTouchEvent(m); m.recycle()
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] voice forward: ${t.message}")
        }
    }

    // --- view helpers ---

    private fun findEditText(v: View): EditText? {
        if (v is EditText) { topDecor = v.rootView as? ViewGroup; return v }
        if (v is ViewGroup) for (i in 0 until v.childCount) findEditText(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun findNativeMic(bar: ViewGroup, edit: EditText): View? {
        val editL = locX(edit)
        var best: View? = null; var bestR = -1
        forEachClickable(bar) { v ->
            val r = locX(v) + v.width
            if (r <= editL + 8 && r > bestR && v !== edit) { best = v; bestR = r }
        }
        return best
    }

    private fun findSendButton(bar: ViewGroup, edit: EditText): View? {
        val editR = locX(edit) + edit.width
        var rightMost: View? = null; var bestRx = -1
        forEachClickable(bar) { v ->
            if (locX(v) >= editR - 8 && locX(v) > bestRx && v !== edit) { rightMost = v; bestRx = locX(v) }
        }
        return rightMost
    }

    private fun locX(v: View): Int { val a = IntArray(2); v.getLocationOnScreen(a); return a[0] }

    private fun forEachClickable(v: View, action: (View) -> Unit) {
        if (v.isClickable) action(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) forEachClickable(v.getChildAt(i), action)
    }

    private fun findTextViewContaining(v: View, needles: List<String>): TextView? {
        if (v is TextView) {
            val s = v.text?.toString()?.lowercase() ?: ""
            if (s.isNotBlank() && needles.any { s.contains(it) }) return v
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) findTextViewContaining(v.getChildAt(i), needles)?.let { return it }
        return null
    }

    private fun allWindowRootViews(act: Activity): List<View> {
        val list = mutableListOf<View>()
        (act.window?.decorView)?.let { list.add(it) }
        try {
            val wmg = Class.forName("android.view.WindowManagerGlobal")
            val inst = wmg.getMethod("getInstance").invoke(null)
            val f = wmg.getDeclaredField("mViews").apply { isAccessible = true }
            when (val v = f.get(inst)) {
                is List<*> -> v.filterIsInstance<View>().forEach { if (!list.contains(it)) list.add(it) }
                is Array<*> -> v.filterIsInstance<View>().forEach { if (!list.contains(it)) list.add(it) }
            }
        } catch (_: Throwable) {}
        return list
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
            canvas.drawRoundRect(left, h * 0.14f, right, h * 0.56f, capsuleW / 2, capsuleW / 2, fill)
            val r = w * 0.26f; val cx = w / 2; val cy = h * 0.5f
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, 20f, 140f, false, stroke)
            canvas.drawLine(cx, cy + r, cx, h * 0.84f, stroke)
            canvas.drawLine(w * 0.34f, h * 0.84f, w * 0.66f, h * 0.84f, stroke)
        }
    }
}
