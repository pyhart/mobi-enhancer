# mobi enhancer

An LSPosed/Xposed module that injects extra features into the MangaToon app
(`mobi.mangatoon.comics.aphone`) instead of shipping a separate client, the same
approach WhatsApp-enhancer modules take. It runs *inside* the real app, so it is not
affected by REST staleness, per-IP rate limits, or the single-active-session limit.

## What's here

A single options screen plus the hook that proves injection works end to end:

| Feature | State | Notes |
|---|---|---|
| **Injection badge** | working | Draws a floating **ME** badge on every MangaToon screen. Tap it to see the current activity class. This is the proof-of-hook. |
| **Route through proxy** | working | Sends MangaToon's traffic through a user-supplied proxy so its servers see the proxy's IP, not the device's. With a rotating/residential proxy the IP effectively changes per request, which dodges the per-IP Alibaba ALB QPS throttle that breaks Mine/Profile/Login. |
| **Swipe to reply** | planned | Swipe a message to quote-reply, WhatsApp style. |
| **Voice notes** | planned | Hold-to-record with slide-to-cancel / slide-up-to-lock. |

### Proxy routing

MangaToon's API host (`sg.mangatoon.mobi`) rate-limits **per source IP** via an Alibaba ALB
(`ALB-QPS-Limited` header → 502/503). When tripped, browsing still works but **Mine, Profile and
Login break**. This module can route *only* MangaToon through a proxy you supply (host/port, optional
user/pass), leaving the rest of the phone on the normal connection. It works at the `java.net` layer
(system proxy properties + default `ProxySelector` + `Authenticator`), so it doesn't depend on
MangaToon's shaded OkHttp classes and doesn't break TLS/cert pinning.

- **SOCKS5 is recommended for authenticated proxies.** Its auth is handled at the socket layer. An
  HTTP proxy that *requires* auth may not receive a `Proxy-Authorization` header from OkHttp.
- Takes effect after you force-stop and reopen MangaToon.
- You provide the proxy endpoint (a cheap rotating/residential proxy or a small VPS). Free public
  proxies are mostly dead or already throttled.

Toggles are stored in the module's shared prefs (`xposedsharedprefs=true`) and read
from the hooked process via `XSharedPreferences`.

## Project layout

```
app/src/main/java/com/mobienhancer/
  Const.kt            package names, prefs keys, log tag
  ModuleStatus.kt     isModuleActive(), returns false; the self-hook flips it to true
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
3. Force-stop MangaToon, then reopen it. The **ME** badge should appear bottom-right,
   which confirms the hook is live. The options screen in this app shows **Module active**
   once LSPosed has loaded it.

Requires a rooted device with LSPosed (Zygisk or Riru).
