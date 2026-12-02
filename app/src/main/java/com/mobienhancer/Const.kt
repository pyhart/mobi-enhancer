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

    const val LOG_TAG = "MobiEnhancer"
}
