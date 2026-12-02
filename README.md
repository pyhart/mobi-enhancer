# mobi enhancer

An LSPosed/Xposed module that injects extra features into the MangaToon app
(`mobi.mangatoon.comics.aphone`) instead of shipping a separate client — the same
approach WhatsApp-enhancer modules take. It runs *inside* the real app, so it is not
affected by REST staleness, per-IP rate limits, or the single-active-session limit.

## What's here

A single options screen plus the hook that proves injection works end to end:

| Feature | State | Notes |
|---|---|---|
| **Injection badge** | working | Draws a floating **ME** badge on every MangaToon screen. Tap it to see the current activity class. This is the proof-of-hook. |
| **Swipe to reply** | planned | Swipe a message to quote-reply, WhatsApp style. |
| **Voice notes** | planned | Hold-to-record with slide-to-cancel / slide-up-to-lock. |

Toggles are stored in the module's shared prefs (`xposedsharedprefs=true`) and read
from the hooked process via `XSharedPreferences`.

## Project layout

```
app/src/main/java/com/mobienhancer/
  Const.kt            package names, prefs keys, log tag
  ModuleStatus.kt     isModuleActive() — returns false; the self-hook flips it to true
  Prefs.kt            app-side settings writer (MODE_WORLD_READABLE)
  app/MainActivity.kt one-page Compose options UI
  xposed/
    MainHook.kt       IXposedHookLoadPackage entry (named in assets/xposed_init)
    XPrefs.kt         hook-side settings reader (XSharedPreferences)
    features/
      InjectionBadge.kt  hooks Activity.onResume, adds the ME badge
```

## Build

CI (`.github/workflows/android.yml`) builds the debug APK on every push to `main`
and on manual dispatch. Locally, with Android SDK + JDK 17:

```
gradle assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Install / run

1. Install the APK.
2. In **LSPosed**, enable **mobi enhancer** and tick **MangaToon** (and this app) in its scope.
3. Force-stop MangaToon, then reopen it. The **ME** badge should appear bottom-right —
   that confirms the hook is live. The options screen in this app shows **Module active**
   once LSPosed has loaded it.

Requires a rooted device with LSPosed (Zygisk or Riru).
