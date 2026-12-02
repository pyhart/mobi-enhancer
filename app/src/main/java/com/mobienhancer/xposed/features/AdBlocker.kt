package com.mobienhancer.xposed.features

import com.mobienhancer.Const
import com.mobienhancer.xposed.XPrefs
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Blocks ads by neutralising the AppLovin MAX public API — MangaToon's mediation layer, through which
 * AdMob, Meta, Pangle, Vungle, InMobi and ByteDance ads all flow. MAX's classes are NOT obfuscated in
 * the MangaToon APK, so we can hook them by name (no DexKit needed).
 *
 * Rewarded ads are deliberately left working: they're user-initiated and grant coins. Only the
 * intrusive formats are suppressed — banners, interstitials, and app-open/splash ads.
 *
 * For interstitials/app-open we also force isReady()=false so the app's usual "if (ad.isReady())
 * show() else continue()" path just continues, instead of waiting on an ad that never appears.
 */
object AdBlocker {

    fun install(lp: XC_LoadPackage.LoadPackageParam) {
        if (!XPrefs.bool(Const.KEY_NO_ADS, false)) return
        val cl = lp.classLoader
        var n = 0

        // Banners.
        n += voidAll(cl, "com.applovin.mediation.ads.MaxAdView", "loadAd")
        n += voidAll(cl, "com.applovin.mediation.ads.MaxAdView", "startAutoRefresh")

        // Interstitials.
        n += voidAll(cl, "com.applovin.mediation.ads.MaxInterstitialAd", "loadAd")
        n += voidAll(cl, "com.applovin.mediation.ads.MaxInterstitialAd", "showAd")
        n += falseAll(cl, "com.applovin.mediation.ads.MaxInterstitialAd", "isReady")

        // App-open / splash.
        n += voidAll(cl, "com.applovin.mediation.ads.MaxAppOpenAd", "loadAd")
        n += voidAll(cl, "com.applovin.mediation.ads.MaxAppOpenAd", "showAd")
        n += falseAll(cl, "com.applovin.mediation.ads.MaxAppOpenAd", "isReady")

        XposedBridge.log("[${Const.LOG_TAG}] adblock installed ($n hooks)")
    }

    /** Replace every overload of [method] on [cls] with a no-op returning null (void). */
    private fun voidAll(cl: ClassLoader, cls: String, method: String): Int = try {
        val c = XposedHelpers.findClassIfExists(cls, cl) ?: return 0
        XposedBridge.hookAllMethods(c, method, XC_MethodReplacement.returnConstant(null)).size
    } catch (t: Throwable) {
        XposedBridge.log("[${Const.LOG_TAG}] adblock $cls.$method: ${t.message}"); 0
    }

    /** Replace every overload of [method] on [cls] with one returning false. */
    private fun falseAll(cl: ClassLoader, cls: String, method: String): Int = try {
        val c = XposedHelpers.findClassIfExists(cls, cl) ?: return 0
        XposedBridge.hookAllMethods(c, method, XC_MethodReplacement.returnConstant(false)).size
    } catch (t: Throwable) {
        XposedBridge.log("[${Const.LOG_TAG}] adblock $cls.$method: ${t.message}"); 0
    }
}
