package com.mobienhancer.app

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.lightColorScheme
import com.mobienhancer.Const
import com.mobienhancer.ModuleStatus
import com.mobienhancer.Prefs

private val MtRed = Color(0xFFEC3B5A)
private val Ink = Color(0xFF14181F)
private val InkSub = Color(0xFF6B7280)
private val Bg = Color(0xFFF4F6F8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // MangaToon red as the single accent (switches, text fields, buttons) — no new colors.
            MaterialTheme(colorScheme = lightColorScheme(primary = MtRed)) { EnhancerScreen() }
        }
    }
}

@Composable
private fun EnhancerScreen() {
    val ctx = LocalContext.current
    val active = ModuleStatus.isModuleActive()
    val targetInstalled = remember {
        try {
            ctx.packageManager.getPackageInfo(Const.TARGET_PACKAGE, 0); true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("mobi enhancer", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MtRed)
        Text("Features injected into the MangaToon app", color = InkSub, fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))

        StatusCard(active = active, targetInstalled = targetInstalled)
        Spacer(Modifier.height(16.dp))

        SectionLabel("Network")
        FeatureCard { ProxySection() }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Ads")
        FeatureCard {
            ToggleRow(
                title = "Disable ads",
                subtitle = "Block banner, interstitial and app-open ads (rewarded ads kept)",
                key = Const.KEY_NO_ADS,
                default = false,
                comingSoon = false
            )
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Chat")
        FeatureCard {
            ToggleRow(
                title = "Swipe to reply",
                subtitle = "Swipe a message right to quote-reply, WhatsApp style",
                key = Const.KEY_SWIPE_REPLY,
                default = false,
                comingSoon = true
            )
            Divider()
            ToggleRow(
                title = "Voice notes",
                subtitle = "Hold to record, slide to cancel, slide up to lock",
                key = Const.KEY_VOICE_NOTES,
                default = false,
                comingSoon = true
            )
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Test")
        FeatureCard {
            ToggleRow(
                title = "Injection badge",
                subtitle = "Show an \"ME\" badge inside MangaToon to confirm the hook is live",
                key = Const.KEY_BADGE,
                default = true,
                comingSoon = false
            )
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "Target: ${Const.TARGET_PACKAGE}\nModule v0.1.0 - requires LSPosed",
            color = InkSub,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun StatusCard(active: Boolean, targetInstalled: Boolean) {
    val color = if (active) MtRed else Color(0xFFD9534F)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (active) "Module active" else "Module not active", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = color)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (active) "LSPosed has loaded mobi enhancer."
                else "Enable this module in LSPosed and force-stop MangaToon, then reopen this app.",
                color = InkSub, fontSize = 13.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (targetInstalled) "MangaToon is installed." else "MangaToon is not installed on this device.",
                color = if (targetInstalled) Ink else Color(0xFFD9534F), fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = InkSub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
}

@Composable
private fun FeatureCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(vertical = 4.dp)) { content() }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, key: String, default: Boolean, comingSoon: Boolean) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Prefs.getBool(ctx, key, default)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink)
                if (comingSoon) {
                    Spacer(Modifier.weight(1f, fill = false))
                    Text("  soon", fontSize = 11.sp, color = InkSub)
                }
            }
            Text(subtitle, fontSize = 13.sp, color = InkSub)
        }
        Switch(
            checked = on,
            onCheckedChange = { on = it; Prefs.setBool(ctx, key, it) }
        )
    }
}

@Composable
private fun Divider() {
    Spacer(
        Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Color(0xFFECEEF1))
    )
}

/**
 * Route MangaToon through a user-supplied proxy so its servers see the proxy's IP (dodges the
 * per-IP ALB throttle). With a rotating/residential proxy the IP effectively changes per request.
 */
@Composable
private fun ProxySection() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Prefs.getBool(ctx, Const.KEY_PROXY_ON, false)) }
    var type by remember { mutableStateOf(Prefs.getString(ctx, Const.KEY_PROXY_TYPE, "HTTP")) }
    var host by remember { mutableStateOf(Prefs.getString(ctx, Const.KEY_PROXY_HOST, "")) }
    var port by remember { mutableStateOf(Prefs.getString(ctx, Const.KEY_PROXY_PORT, "")) }
    var user by remember { mutableStateOf(Prefs.getString(ctx, Const.KEY_PROXY_USER, "")) }
    var pass by remember { mutableStateOf(Prefs.getString(ctx, Const.KEY_PROXY_PASS, "")) }

    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text("Route through proxy", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink)
                Text(
                    "MangaToon's traffic exits via your proxy's IP. Use a rotating/residential proxy " +
                        "for a changing IP. Takes effect after you force-stop & reopen MangaToon.",
                    fontSize = 13.sp, color = InkSub
                )
            }
            Switch(
                checked = on,
                onCheckedChange = { on = it; Prefs.setBool(ctx, Const.KEY_PROXY_ON, it) }
            )
        }

        if (on) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Type", fontSize = 13.sp, color = InkSub, modifier = Modifier.width(56.dp))
                    TypeChip("HTTP", type == "HTTP") { type = "HTTP"; Prefs.setString(ctx, Const.KEY_PROXY_TYPE, "HTTP") }
                    Spacer(Modifier.width(8.dp))
                    TypeChip("SOCKS5", type == "SOCKS") { type = "SOCKS"; Prefs.setString(ctx, Const.KEY_PROXY_TYPE, "SOCKS") }
                }
                Text(
                    "SOCKS5 is recommended when the proxy needs a username/password.",
                    fontSize = 12.sp, color = InkSub, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                Row {
                    Field("Host", host, Modifier.weight(2f)) { host = it; Prefs.setString(ctx, Const.KEY_PROXY_HOST, it) }
                    Spacer(Modifier.width(8.dp))
                    Field("Port", port, Modifier.weight(1f), numeric = true) { port = it.filter(Char::isDigit); Prefs.setString(ctx, Const.KEY_PROXY_PORT, port) }
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    Field("Username (optional)", user, Modifier.weight(1f)) { user = it; Prefs.setString(ctx, Const.KEY_PROXY_USER, it) }
                    Spacer(Modifier.width(8.dp))
                    Field("Password (optional)", pass, Modifier.weight(1f), password = true) { pass = it; Prefs.setString(ctx, Const.KEY_PROXY_PASS, it) }
                }
            }
        }
    }
}

@Composable
private fun TypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) MtRed else Color(0xFFE6E9ED),
            contentColor = if (selected) Color.White else Ink
        )
    ) { Text(label, fontSize = 13.sp) }
}

@Composable
private fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    password: Boolean = false,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else if (password) KeyboardType.Password else KeyboardType.Text
        ),
        modifier = modifier
    )
}
