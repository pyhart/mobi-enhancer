package com.mobienhancer.xposed.features

import com.mobienhancer.Const
import com.mobienhancer.xposed.XPrefs
import de.robv.android.xposed.XposedBridge
import java.io.IOException
import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

/**
 * Routes MangaToon's own network traffic through a user-supplied proxy, so the MangaToon servers
 * see the proxy's IP instead of the device's. With a rotating/residential proxy this is effectively
 * a per-request "random IP" for MangaToon only — the rest of the phone is untouched — which sidesteps
 * the per-IP Alibaba ALB QPS throttle that breaks Mine/Profile/Login.
 *
 * Obfuscation-proof: it doesn't touch MangaToon's (shaded) OkHttp classes. It configures the process's
 * JVM proxy at the java.net layer:
 *   - system properties (read per-request by the default ProxySelector + HttpURLConnection),
 *   - a default ProxySelector (for clients that consult ProxySelector.getDefault()),
 *   - a default Authenticator for proxy credentials.
 *
 * Known limit: an HTTP proxy that REQUIRES auth may not get a Proxy-Authorization header from OkHttp
 * (OkHttp uses its own proxy authenticator, not java.net's). SOCKS5 auth is handled at the socket
 * layer and works — so SOCKS5 is the recommended type for authenticated proxies.
 */
object ProxyRouter {

    fun install() {
        try {
            if (!XPrefs.bool(Const.KEY_PROXY_ON, false)) return

            val host = XPrefs.string(Const.KEY_PROXY_HOST, "").trim()
            val port = XPrefs.string(Const.KEY_PROXY_PORT, "").trim().toIntOrNull()
            if (host.isEmpty() || port == null || port !in 1..65535) {
                XposedBridge.log("[${Const.LOG_TAG}] proxy ON but host/port invalid ('$host:$port'); skipping")
                return
            }

            val typeStr = XPrefs.string(Const.KEY_PROXY_TYPE, "HTTP").uppercase()
            val type = if (typeStr == "SOCKS") Proxy.Type.SOCKS else Proxy.Type.HTTP
            val user = XPrefs.string(Const.KEY_PROXY_USER, "")
            val pass = XPrefs.string(Const.KEY_PROXY_PASS, "")

            // 1) JVM system properties. The platform default ProxySelector reads these per-request, so
            //    even OkHttp clients that were already built pick them up (as long as they use the
            //    default selector).
            if (type == Proxy.Type.SOCKS) {
                System.setProperty("socksProxyHost", host)
                System.setProperty("socksProxyPort", port.toString())
            } else {
                for (scheme in listOf("http", "https")) {
                    System.setProperty("$scheme.proxyHost", host)
                    System.setProperty("$scheme.proxyPort", port.toString())
                }
                // Allow Basic auth on HTTPS CONNECT tunnels (disabled by default on some stacks).
                System.setProperty("jdk.http.auth.tunneling.disabledSchemes", "")
            }

            // 2) Replace the default ProxySelector too, covering clients that consult getDefault().
            val proxyList = listOf(Proxy(type, InetSocketAddress.createUnresolved(host, port)))
            ProxySelector.setDefault(object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> = proxyList
                override fun connectFailed(uri: URI?, sa: SocketAddress?, e: IOException?) {
                    XposedBridge.log("[${Const.LOG_TAG}] proxy connectFailed for $uri: ${e?.message}")
                }
            })

            // 3) Proxy credentials. Covers HTTP Basic (java.net path) and SOCKS5 auth (socket layer).
            if (user.isNotEmpty()) {
                Authenticator.setDefault(object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication? =
                        if (requestorType == RequestorType.PROXY)
                            PasswordAuthentication(user, pass.toCharArray())
                        else null
                })
                System.setProperty("java.net.socks.username", user)
                System.setProperty("java.net.socks.password", pass)
            }

            XposedBridge.log("[${Const.LOG_TAG}] proxy routing ON -> $typeStr $host:$port (auth=${user.isNotEmpty()})")
        } catch (t: Throwable) {
            XposedBridge.log("[${Const.LOG_TAG}] proxy install failed: ${t.message}")
        }
    }
}
