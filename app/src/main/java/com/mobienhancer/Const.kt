package com.mobienhancer

/** Shared constants for both the module app (our process) and the hooks (MangaToon's process). */
object Const {
    const val SELF_PACKAGE = "com.mobienhancer"
    const val TARGET_PACKAGE = "mobi.mangatoon.comics.aphone"

    /** SharedPreferences file name. Read from the hooked process via XSharedPreferences. */
    const val PREFS = "mobi_enhancer"

    // Feature toggle keys (stored in PREFS).
    const val KEY_BADGE = "feature_badge"        // floating injection-test badge
    const val KEY_SWIPE_REPLY = "feature_swipe_reply"
    const val KEY_VOICE_NOTES = "feature_voice_notes"
    const val KEY_NO_ADS = "feature_no_ads"      // block banner/interstitial/app-open ads
    const val KEY_CHAT_SEARCH = "feature_chat_search"  // in-chat keyword search

    /** MangaToon's brand red. Used for any UI we inject so we match the app, not add new colors. */
    const val BRAND_RED = "#EC3B5A"

    // Proxy / IP routing: route MangaToon's own traffic through a user-supplied proxy so the
    // MangaToon servers see the proxy's IP instead of the device's (dodges the per-IP ALB throttle).
    const val KEY_PROXY_ON = "proxy_enabled"
    const val KEY_PROXY_TYPE = "proxy_type"      // "HTTP" or "SOCKS"
    const val KEY_PROXY_HOST = "proxy_host"
    const val KEY_PROXY_PORT = "proxy_port"
    const val KEY_PROXY_USER = "proxy_user"
    const val KEY_PROXY_PASS = "proxy_pass"

    const val LOG_TAG = "MobiEnhancer"
}
