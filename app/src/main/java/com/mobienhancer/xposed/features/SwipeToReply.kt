package com.mobienhancer.xposed.features

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mobienhancer.Const
import com.mobienhancer.xposed.XPrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Swipe a message row to the right to reply to it (WhatsApp-style). MangaToon already has a native
 * "reply to" action (long-press -> "reply to / Copy / Delete / Report"), so instead of reimplementing
 * the signed reply-send we drive that: a deliberate right-swipe long-presses the row and auto-taps
 * "reply to".
 *
 * We attach an OnItemTouchListener to the app's own RecyclerView. The interface is derived from the
 * app's addOnItemTouchListener method (NOT resolved by hard-coded name -- that failed with
 * ClassNotFoundException because the nested interface wasn't resolvable in the passed classloader).
 * The gesture is distance-based (not a fling), so a slow, deliberate swipe works too, and the row
 * visually follows the finger.
 */
object SwipeToReply {
    private const val CHAT_ACTIVITY = "mobi.mangatoon.im.ui.detail.IMConversationDetailActivity"
    private const val TAG_ATTACHED = 0x7E000010
    private val main = Handler(Looper.getMainLooper())

    fun install(lp: XC_LoadPackage.LoadPackageParam) {
        if (!XPrefs.bool(Const.KEY_SWIPE_REPLY, false)) return
        try {
            XposedHelpers.findAndHookMethod(CHAT_ACTIVITY, lp.classLoader, "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val act = param.thisObject as? Activity ?: return
                        main.postDelayed({ attach(act) }, 600)
                    }
                })
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] swipe install: ${t.message}")
        }
    }

    private fun attach(act: Activity) {
        try {
            val root = act.window?.decorView as? ViewGroup ?: return
            val rv = findRecyclerView(root) ?: return
            if (rv.getTag(TAG_ATTACHED) == true) return

            // Derive the OnItemTouchListener interface from the app's own method signature, so the
            // Proxy is built against the exact class the app loaded (correct classloader).
            val addMethod = findMethod(rv.javaClass, "addOnItemTouchListener") ?: run {
                XposedBridge.log("[${Const.LOG_TAG}] swipe: no addOnItemTouchListener"); return
            }
            val iface = addMethod.parameterTypes[0]
            val density = act.resources.displayMetrics.density
            val slop = 20 * density           // start tracking after this horizontal travel
            val replyAt = 72 * density         // trigger reply past this
            val maxPull = 96 * density

            val gesture = SwipeGesture(rv, slop, replyAt, maxPull) { sx, sy ->
                main.post { triggerReply(act, sx, sy) }
            }
            val listener = Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { _, method, args ->
                val ev = args?.getOrNull(1) as? MotionEvent
                when (method.name) {
                    "onInterceptTouchEvent" -> gesture.onIntercept(ev)
                    "onTouchEvent" -> { gesture.onTouch(ev); java.lang.Boolean.TRUE }
                    else -> if (method.returnType == java.lang.Boolean.TYPE) false else null
                }
            }
            addMethod.invoke(rv, listener)
            rv.setTag(TAG_ATTACHED, true)
            XposedBridge.log("[${Const.LOG_TAG}] swipe-to-reply attached (iface=${iface.name})")
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] swipe attach: ${t.message}")
        }
    }

    /** Distance-based horizontal swipe tracker that translates the row and triggers reply on release. */
    private class SwipeGesture(
        val rv: View,
        val slop: Float, val replyAt: Float, val maxPull: Float,
        val onReply: (Int, Int) -> Unit
    ) {
        private var downX = 0f
        private var downY = 0f
        private var child: View? = null
        private var tracking = false

        /** @return true to steal the gesture from the RecyclerView (stops vertical scroll). */
        fun onIntercept(ev: MotionEvent?): Boolean {
            ev ?: return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x; downY = ev.y
                    child = childUnder(ev.x, ev.y)
                    tracking = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - downX; val dy = ev.y - downY
                    if (!tracking && dx > slop && dx > Math.abs(dy) * 1.4f) {
                        tracking = true
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> tracking = false
            }
            return tracking
        }

        fun onTouch(ev: MotionEvent?) {
            ev ?: return
            val c = child ?: return
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.x - downX).coerceIn(0f, maxPull)
                    c.translationX = dx
                }
                MotionEvent.ACTION_UP -> {
                    val dx = ev.x - downX
                    if (dx > replyAt) {
                        val loc = IntArray(2); rv.getLocationOnScreen(loc)
                        onReply((loc[0] + downX).toInt(), (loc[1] + downY).toInt())
                    }
                    springBack(c); tracking = false
                }
                MotionEvent.ACTION_CANCEL -> { springBack(c); tracking = false }
            }
        }

        private fun springBack(c: View) {
            c.animate().translationX(0f).setDuration(160).start()
        }

        private fun childUnder(x: Float, y: Float): View? {
            val vg = rv as? ViewGroup ?: return null
            for (i in vg.childCount - 1 downTo 0) {
                val c = vg.getChildAt(i)
                if (x >= c.left && x <= c.right && y >= c.top && y <= c.bottom) return c
            }
            return null
        }
    }

    /**
     * MangaToon detects long-press via its own touch timing (not an OnLongClickListener), so
     * performLongClick() does nothing. We synthesize a genuine long-press at (sx,sy): dispatch a real
     * ACTION_DOWN through the window, hold past the long-press timeout, then ACTION_UP -- the app's own
     * detector fires and shows its "reply to / Copy / Delete / Report" menu, which we then auto-tap.
     */
    private fun triggerReply(act: Activity, sx: Int, sy: Int) {
        try {
            val root = act.window?.decorView ?: return
            val t0 = SystemClock.uptimeMillis()
            dispatch(root, MotionEvent.ACTION_DOWN, sx, sy, t0, t0)
            main.postDelayed({
                dispatch(root, MotionEvent.ACTION_UP, sx, sy, t0, SystemClock.uptimeMillis())
            }, 620)
            // After the menu appears, tap "reply to" (it lives in a popup window).
            main.postDelayed({ clickReplyTo() }, 780)
            main.postDelayed({ clickReplyTo() }, 1000)
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] triggerReply: ${t.message}")
        }
    }

    private fun dispatch(root: View, action: Int, x: Int, y: Int, downTime: Long, now: Long) {
        try {
            val ev = MotionEvent.obtain(downTime, now, action, x.toFloat(), y.toFloat(), 0)
            root.dispatchTouchEvent(ev); ev.recycle()
        } catch (_: Throwable) {}
    }

    private var lastClicked = 0L
    private fun clickReplyTo(): Boolean {
        if (System.currentTimeMillis() - lastClicked < 250) return false
        for (rootView in allWindowRootViews()) {
            val tv = findTextView(rootView) {
                val s = it.trim(); s.equals("reply to", true) || s.equals("reply", true)
            } ?: continue
            lastClicked = System.currentTimeMillis()
            tv.performClick()
            return true
        }
        return false
    }

    /** All attached window decor views (includes popup menus), via WindowManagerGlobal. */
    private fun allWindowRootViews(): List<View> = try {
        val wmg = Class.forName("android.view.WindowManagerGlobal")
        val inst = wmg.getMethod("getInstance").invoke(null)
        val f = wmg.getDeclaredField("mViews").apply { isAccessible = true }
        when (val v = f.get(inst)) {
            is List<*> -> v.filterIsInstance<View>()
            is Array<*> -> v.filterIsInstance<View>()
            else -> emptyList()
        }.reversed() // newest window (the popup) first
    } catch (t: Throwable) {
        emptyList()
    }

    // --- view-tree helpers ---

    private fun findRecyclerView(v: View): View? {
        if (isRecyclerView(v.javaClass)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findRecyclerView(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun isRecyclerView(c: Class<*>): Boolean {
        var k: Class<*>? = c
        while (k != null) {
            if (k.name == "androidx.recyclerview.widget.RecyclerView") return true
            k = k.superclass
        }
        return false
    }

    private fun findMethod(c: Class<*>, name: String): Method? {
        var k: Class<*>? = c
        while (k != null) {
            k.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.size == 1 }
                ?.let { it.isAccessible = true; return it }
            k = k.superclass
        }
        return null
    }

    private fun deepestLongClickable(v: View, x: Float, y: Float): View? {
        if (v is ViewGroup) {
            for (i in v.childCount - 1 downTo 0) {
                val c = v.getChildAt(i)
                val cx = x - v.left; val cy = y - v.top
                if (cx >= c.left && cx <= c.right && cy >= c.top && cy <= c.bottom) {
                    deepestLongClickable(c, cx, cy)?.let { return it }
                }
            }
        }
        return if (v.isLongClickable) v else null
    }

    private fun findTextView(v: View, match: (String) -> Boolean): TextView? {
        if (v is TextView && v.text != null && match(v.text.toString())) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findTextView(v.getChildAt(i), match)?.let { return it }
        return null
    }
}
