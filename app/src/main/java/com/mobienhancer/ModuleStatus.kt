package com.mobienhancer

/**
 * Active-status probe. The method returns false as compiled. When LSPosed has this module enabled
 * and its scope includes our own package, MainHook (loaded into our process too) replaces
 * [isModuleActive] to return true. So the settings screen can show whether the module is really
 * running, with no guesswork.
 */
object ModuleStatus {
    @JvmStatic
    fun isModuleActive(): Boolean = false
}
