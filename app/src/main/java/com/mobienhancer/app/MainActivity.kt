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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.mobienhancer.Const
import com.mobienhancer.ModuleStatus
import com.mobienhancer.Prefs

private val Green = Color(0xFF1FA463)
private val Ink = Color(0xFF14181F)
private val InkSub = Color(0xFF6B7280)
private val Bg = Color(0xFFF4F6F8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { EnhancerScreen() } }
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
        Text("mobi enhancer", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Green)
        Text("Features injected into the MangaToon app", color = InkSub, fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))

        StatusCard(active = active, targetInstalled = targetInstalled)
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
    val color = if (active) Green else Color(0xFFD9534F)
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
