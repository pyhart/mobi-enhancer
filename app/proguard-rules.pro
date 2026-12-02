# Xposed entry points are loaded reflectively by LSPosed via assets/xposed_init,
# so they must survive shrinking/obfuscation even if minify is enabled later.
-keep class com.mobienhancer.xposed.MainHook { *; }
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }

# ModuleStatus is hooked by name (findAndHookMethod) from the self-process hook.
-keep class com.mobienhancer.ModuleStatus { *; }

# The Xposed API is provided by the framework at runtime (compileOnly).
-dontwarn de.robv.android.xposed.**
