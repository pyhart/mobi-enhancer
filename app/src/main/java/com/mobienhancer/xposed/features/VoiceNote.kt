package com.mobienhancer.xposed.features

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.mobienhancer.Const
import com.mobienhancer.xposed.XPrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * WhatsApp-style voice note: a round red mic button on the RIGHT of the input bar (MangaToon's own
 * mic is on the left). Press-and-hold shows a "slide to cancel" overlay; releasing sends. Instead of
 * reimplementing the (signed) voice upload+send, we forward touch events to MangaToon's own mic
 * button so the app does the real recording and sending — we just provide the nicer right-side
 * trigger + animation, in MangaToon red.
 */
object VoiceNote {
    private const val CHAT_ACTIVITY = "mobi.mangatoon.im.ui.detail.IMConversationDetailActivity"
    private const val BTN_ID = 0x7E000030
    private const val OVERLAY_ID = 0x7E000031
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

    private fun addMic(act: Activity) {
        try {
            val root = act.window?.decorView as? ViewGroup ?: return
            if (root.findViewById<View?>(BTN_ID) != null) return
            val input = findInputBar(root) ?: return
            val nativeMic = findNativeMic(input)
            val d = act.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()

            val btn = ImageView(act).apply {
                id = BTN_ID
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(red)
                }
                setImageDrawable(act.getDrawable(android.R.drawable.ic_btn_speak_now))
                setColorFilter(Color.WHITE)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                elevation = dp(10).toFloat()
            }
            // Round button pinned bottom-right, above the send area.
            val lp = FrameLayout.LayoutParams(dp(52), dp(52)).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                bottomMargin = dp(8); rightMargin = dp(8)
            }

            var startX = 0f
            var cancelled = false
            btn.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = ev.rawX; cancelled = false
                        showOverlay(act)
                        btn.animate().scaleX(1.3f).scaleY(1.3f).setDuration(120).start()
                        forward(nativeMic, ev, MotionEvent.ACTION_DOWN)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val slide = startX - ev.rawX
                        updateOverlay(act, slide)
                        if (slide > dp(120) && !cancelled) {
                            cancelled = true
                            forward(nativeMic, ev, MotionEvent.ACTION_CANCEL)
                            endGesture(act, btn)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (!cancelled) forward(nativeMic, ev, ev.actionMasked)
                        endGesture(act, btn)
                    }
                }
                true
            }
            root.addView(btn, lp)
            XposedBridge.log("[${Const.LOG_TAG}] voice mic added (nativeMic=${nativeMic != null})")
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] voice addMic: ${t.message}")
        }
    }

    private fun endGesture(act: Activity, btn: View) {
        btn.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        removeOverlay(act)
    }

    /** Re-dispatch our touch to the app's own mic button so the app records/sends. */
    private fun forward(target: View?, ev: MotionEvent, action: Int) {
        target ?: return
        try {
            val loc = IntArray(2); target.getLocationOnScreen(loc)
            val down = MotionEvent.obtain(
                ev.downTime, ev.eventTime, action,
                (loc[0] + target.width / 2).toFloat(), (loc[1] + target.height / 2).toFloat(), 0
            )
            target.dispatchTouchEvent(down)
            down.recycle()
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] voice forward: ${t.message}")
        }
    }

    private fun showOverlay(act: Activity) {
        val root = act.window?.decorView as? ViewGroup ?: return
        if (root.findViewById<View?>(OVERLAY_ID) != null) return
        val d = act.resources.displayMetrics.density
        val tv = TextView(act).apply {
            id = OVERLAY_ID
            text = "●  Recording…   ‹ slide to cancel"
            setTextColor(Color.WHITE); setBackgroundColor(red)
            gravity = Gravity.CENTER
            setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
        }
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM; bottomMargin = (72 * d).toInt() }
        root.addView(tv, lp)
    }

    private fun updateOverlay(act: Activity, slide: Float) {
        val root = act.window?.decorView as? ViewGroup ?: return
        val tv = root.findViewById<TextView?>(OVERLAY_ID) ?: return
        tv.alpha = (1f - (slide / (act.resources.displayMetrics.density * 160))).coerceIn(0.3f, 1f)
    }

    private fun removeOverlay(act: Activity) {
        val root = act.window?.decorView as? ViewGroup ?: return
        root.findViewById<View?>(OVERLAY_ID)?.let { root.removeView(it) }
    }

    // --- input-bar discovery ---

    private fun findInputBar(root: View): ViewGroup? {
        val edit = findEditText(root) ?: return null
        return edit.parent as? ViewGroup
    }

    private fun findEditText(v: View): EditText? {
        if (v is EditText) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findEditText(v.getChildAt(i))?.let { return it }
        return null
    }

    /** The app's mic = an ImageView left of the EditText in the input bar (closest one before it). */
    private fun findNativeMic(bar: ViewGroup): View? {
        val edit = findEditText(bar) ?: return null
        var best: View? = null
        for (i in 0 until bar.childCount) {
            val c = bar.getChildAt(i)
            if (c is ImageView && c.right <= edit.left + 8) best = c // rightmost ImageView before the edit
        }
        return best
    }
}
