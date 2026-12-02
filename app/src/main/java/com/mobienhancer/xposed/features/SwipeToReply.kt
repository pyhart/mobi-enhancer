package com.mobienhancer.xposed.features

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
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
import java.lang.reflect.Proxy

/**
 * Swipe a message row to the right to reply to it. MangaToon already has a native "reply to" action
 * (confirmed on device: long-press -> "reply to / Copy / Delete / Report"), so we don't reimplement
 * the reply send — a right-swipe triggers that row's long-press menu and auto-taps "reply to".
 *
 * All reflection + android-framework classes: we add an app-classloader OnItemTouchListener (via a
 * dynamic Proxy) to the app's own RecyclerView, so there's no androidx-across-classloaders problem.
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
                        main.postDelayed({ attach(act, lp.classLoader) }, 600)
                    }
                })
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] swipe install: ${t.message}")
        }
    }

    private fun attach(act: Activity, cl: ClassLoader) {
        try {
            val root = act.window?.decorView as? ViewGroup ?: return
            val rv = findRecyclerView(root) ?: return
            if (rv.getTag(TAG_ATTACHED) == true) return
            rv.setTag(TAG_ATTACHED, true)

            val iface = XposedHelpers.findClass(
                "androidx.recyclerview.widget.RecyclerView\$OnItemTouchListener", cl
            )
            val gesture = GestureDetector(act, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true
                override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                    if (e1 == null) return false
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    // Right-swipe, mostly horizontal.
                    if (dx > 140 && Math.abs(dx) > Math.abs(dy) * 1.8f) {
                        val child = rv.findChildViewUnderCompat(e1.x, e1.y)
                        if (child != null) triggerReply(act, child)
                        return true
                    }
                    return false
                }
            })

            val listener = Proxy.newProxyInstance(cl, arrayOf(iface)) { _, method, args ->
                when (method.name) {
                    "onInterceptTouchEvent" -> {
                        (args?.getOrNull(1) as? MotionEvent)?.let { gesture.onTouchEvent(it) }
                        false // never consume -> normal scrolling still works
                    }
                    else -> if (method.returnType == java.lang.Boolean.TYPE) false else null
                }
            }
            XposedHelpers.callMethod(rv, "addOnItemTouchListener", listener)
            XposedBridge.log("[${Const.LOG_TAG}] swipe-to-reply attached")
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] swipe attach: ${t.message}")
        }
    }

    private fun triggerReply(act: Activity, row: View) {
        try {
            row.performLongClick()
            // The native menu pops up; auto-tap "reply to" if we can reach it.
            main.postDelayed({ clickReplyTo(act) }, 180)
            main.postDelayed({ clickReplyTo(act) }, 360)
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] triggerReply: ${t.message}")
        }
    }

    private fun clickReplyTo(act: Activity): Boolean {
        val root = act.window?.decorView as? ViewGroup ?: return false
        val tv = findTextView(root) { it.contains("reply", true) } ?: return false
        return tv.performClick()
    }

    // --- view-tree helpers (reflection-free, pure android) ---

    private fun findRecyclerView(v: View): View? {
        if (v.javaClass.let { isRecyclerView(it) }) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                findRecyclerView(v.getChildAt(i))?.let { return it }
            }
        }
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

    private fun findTextView(v: View, match: (String) -> Boolean): TextView? {
        if (v is TextView && v.text != null && match(v.text.toString())) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                findTextView(v.getChildAt(i), match)?.let { return it }
            }
        }
        return null
    }

    private fun View.findChildViewUnderCompat(x: Float, y: Float): View? {
        val vg = this as? ViewGroup ?: return null
        for (i in vg.childCount - 1 downTo 0) {
            val c = vg.getChildAt(i)
            if (x >= c.left && x <= c.right && y >= c.top && y <= c.bottom) return c
        }
        return null
    }
}
