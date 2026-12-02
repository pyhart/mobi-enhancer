package com.mobienhancer.xposed

import com.mobienhancer.Const
import com.mobienhancer.ModuleStatus
import com.mobienhancer.xposed.features.AdBlocker
import com.mobienhancer.xposed.features.ChatSearch
import com.mobienhancer.xposed.features.ProxyRouter
import com.mobienhancer.xposed.features.SwipeToReply
import com.mobienhancer.xposed.features.VoiceNote
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Entry point named in assets/xposed_init. LSPosed calls handleLoadPackage once per loaded app in
 * our scope: our own package (to flip the active-status probe) and MangaToon (to install features).
 */
class MainHook : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            Const.SELF_PACKAGE -> hookSelf(lpparam)
            Const.TARGET_PACKAGE -> hookMangaToon(lpparam)
        }
    }

    private fun hookSelf(lp: XC_LoadPackage.LoadPackageParam) {
        try {
            XposedHelpers.findAndHookMethod(
                ModuleStatus::class.java.name, lp.classLoader, "isModuleActive",
                XC_MethodReplacement.returnConstant(true)
            )
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] self hook failed: ${t.message}")
        }
    }

    private fun hookMangaToon(lp: XC_LoadPackage.LoadPackageParam) {
        // Only the app's main process; skip push/other sub-processes.
        if (lp.processName != Const.TARGET_PACKAGE) return
        XposedBridge.log("[${Const.LOG_TAG}] loaded into MangaToon (${lp.processName})")
        // Set the proxy first, before any OkHttp client is built / any request fires.
        ProxyRouter.install()
        AdBlocker.install(lp)
        SwipeToReply.install(lp)
        VoiceNote.install(lp)
        ChatSearch.install(lp)
    }
}
