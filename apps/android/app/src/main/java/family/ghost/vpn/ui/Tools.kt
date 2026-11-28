package family.ghost.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import family.ghost.vpn.tools.EmailVerdict
import family.ghost.vpn.tools.GameApp
import family.ghost.vpn.tools.LinkVerdict
import family.ghost.vpn.tools.PasswordVerdict
import family.ghost.vpn.tools.Risk
import family.ghost.vpn.tools.RiskyApp
import family.ghost.vpn.tools.WifiNetwork

@Composable
fun ToolsScreen(state: UiState, actions: GhostActions, open: (Sheet) -> Unit) {
    AppHeader()
    Title("Tools", "Checks and boosts that stay on this device")
    Adaptive2(
        {
            ToolCard("QR scanner", "Scan a code, then we check the link before it opens.", "▢") { actions.scanQr() }
            ToolCard("Link checker", "Paste a link. We run local checks and the public OpenPhish list.", "🔗") { open(Sheet.LinkCheck) }
            ToolCard("Wi-Fi scanner", "This network's security, plus nearby networks.", "⌁") { open(Sheet.Wifi); actions.scanWifi() }
        },
        {
            ToolCard("Permission scanner", "Installed apps that can use the camera, mic, SMS and more.", "◎") { open(Sheet.Perms); actions.loadPerms(state.permsIncludeSystem) }
            ToolCard("Breach alerts", "See if a password or email showed up in a known leak.", "✉") { open(Sheet.Breach) }
            ToolCard("Game booster", "Open a game with gaming mode, Do Not Disturb and the ping overlay.", "▶") { open(Sheet.Games); actions.loadGames() }
        },
    )
    Spacer(Modifier.height(8.dp))
    T("No paid services. Link and breach checks use public, keyless sources. Your password never leaves this device in full — only a short hash prefix is sent to Have I Been Pwned.", 12.sp, Ghost.Faint)
}

@Composable
private fun ToolCard(title: String, body: String, mark: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(18.dp).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Ghost.Mint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            T(mark, 18.sp, Ghost.Mint, FontWeight.SemiBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(title, 16.sp, Ghost.Cream, FontWeight.SemiBold)
            T(body, 13.sp, Ghost.Mute)
        }
        T("›", 20.sp, Ghost.Faint)
    }
}

@Composable
fun LinkCheckSheet(state: UiState, actions: GhostActions, scanned: Boolean, onClose: () -> Unit) {
    var text by remember { mutableStateOf(state.linkInput.ifBlank { "" }) }
    Column {
        SheetTitle(if (scanned) "Scanned link" else "Link checker", "Local heuristics plus the public OpenPhish phishing feed. No API key.")
        SearchField(text, "https://…") { text = it.take(500) }
        Spacer(Modifier.height(10.dp))
        SmallButton("Check", Modifier.fillMaxWidth(), primary = true, enabled = text.isNotBlank() && !state.linkBusy) {
            actions.checkLink(text)
        }
        if (state.linkBusy) {
            Spacer(Modifier.height(10.dp)); T("Checking…", 14.sp, Ghost.Mute)
        }
        state.linkVerdict?.let { verdict ->
            Spacer(Modifier.height(12.dp))
            VerdictCard(verdict)
            if (verdict.risk != Risk.Danger && verdict.url.startsWith("http")) {
                Spacer(Modifier.height(10.dp))
                SmallButton("Open", Modifier.fillMaxWidth()) { actions.openCheckedUrl(verdict.url); onClose() }
            } else if (verdict.risk == Risk.Danger) {
                Spacer(Modifier.height(10.dp))
                T("Opening is blocked because this looks unsafe. If you still trust it, copy it from the address above and think twice.", 12.sp, Ghost.Warn)
            }
        }
    }
}

@Composable
fun VerdictCard(verdict: LinkVerdict) {
    val color = when (verdict.risk) {
        Risk.Danger -> Ghost.Warn
        Risk.Caution -> Color(0xFFFFC46B)
        Risk.Safe -> Ghost.Mint
        Risk.Unknown -> Ghost.Mute
    }
    Column(Modifier.fillMaxWidth().glass(16.dp, strong = true).border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(16.dp)).padding(14.dp)) {
        T(verdict.title, 17.sp, color, FontWeight.SemiBold)
        T(verdict.host.ifBlank { verdict.url }, 13.sp, Ghost.Mute, maxLines = 2)
        Spacer(Modifier.height(8.dp))
        verdict.reasons.forEach { T("• $it", 13.sp, Ghost.Cream) }
        Spacer(Modifier.height(6.dp))
        T(verdict.sources.joinToString(" · "), 11.sp, Ghost.Faint)
    }
}

@Composable
fun WifiSheet(state: UiState, actions: GhostActions) {
    Column {
        SheetTitle("Wi-Fi scanner", "Security of the network you're on, and nearby names. Android needs location (and nearby Wi-Fi on newer versions) to see SSIDs.")
        if (!state.wifiAccess) {
            T("Allow location access so Android will tell GhostVPN the network name and nearby results.", 14.sp, Ghost.Mute)
            Spacer(Modifier.height(8.dp))
            SmallButton("Allow location", primary = true) { actions.askWifiPermission() }
        }
        state.wifiCurrent?.let { net ->
            WifiRow(net, highlight = true)
            Spacer(Modifier.height(8.dp))
        } ?: T(if (state.wifiBusy) "Reading this network…" else "No current network to show yet.", 14.sp, Ghost.Mute)
        if (state.wifiNearby.isNotEmpty()) {
            SectionLabel("Nearby")
            state.wifiNearby.filter { !it.current }.forEach { WifiRow(it, highlight = false) }
        }
        Spacer(Modifier.height(10.dp))
        SmallButton("Scan again", Modifier.fillMaxWidth(), enabled = !state.wifiBusy) { actions.scanWifi() }
    }
}

@Composable
private fun WifiRow(net: WifiNetwork, highlight: Boolean) {
    val color = when {
        net.security == "Open" || net.security == "WEP" || net.security == "WPA" -> Ghost.Warn
        net.security.startsWith("WPA3") -> Ghost.Mint
        else -> Ghost.Cream
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass(14.dp, strong = highlight).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(net.ssid, 15.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f), maxLines = 1)
            T(net.security, 13.sp, color, FontWeight.SemiBold)
        }
        T(net.risk, 12.sp, Ghost.Mute)
        if (net.rssi != 0) T("${net.rssi} dBm" + if (net.frequencyMhz > 0) " · ${net.frequencyMhz} MHz" else "", 11.sp, Ghost.Faint)
    }
}

@Composable
fun PermsSheet(state: UiState, actions: GhostActions) {
    Column {
        SheetTitle("Permission scanner", "Apps that currently have sensitive permissions granted. System apps are hidden unless you include them.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("${state.riskyApps.size} apps", 14.sp, Ghost.Mute, modifier = Modifier.weight(1f))
            SmallButton(if (state.permsIncludeSystem) "Hide system" else "Include system") { actions.loadPerms(!state.permsIncludeSystem) }
        }
        Spacer(Modifier.height(8.dp))
        if (state.permsBusy) T("Reading packages…", 14.sp, Ghost.Mute)
        else if (state.riskyApps.isEmpty()) T("None of the everyday apps have those permissions granted right now.", 14.sp, Ghost.Mute)
        state.riskyApps.take(40).forEach { app ->
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass(14.dp).padding(12.dp)) {
                T(app.label, 15.sp, Ghost.Cream, FontWeight.Medium, maxLines = 1)
                T(app.flags.joinToString(" · ") + if (app.system) " · System" else "", 12.sp, Ghost.Mute)
            }
        }
    }
}

@Composable
fun BreachSheet(state: UiState, actions: GhostActions) {
    var password by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(state.breachEmail) }
    Column {
        SheetTitle("Breach alerts", "Password checks use Have I Been Pwned's k-anonymity range API (only a 5-character hash prefix is sent). Email checks use XposedOrNot's free API — the address is sent to them when you tap Check.")
        SectionLabel("Password")
        OutlinedTextField(
            value = password, onValueChange = { password = it.take(200) }, singleLine = true,
            placeholder = { T("Password to check", 14.sp, Ghost.Faint) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ghost.Cream, unfocusedTextColor = Ghost.Cream, focusedBorderColor = Ghost.Mint, unfocusedBorderColor = Color(0x33FFFFFF), cursorColor = Ghost.Mint),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Password to check" },
        )
        Spacer(Modifier.height(8.dp))
        SmallButton("Check password", Modifier.fillMaxWidth(), primary = true, enabled = password.isNotBlank() && !state.breachBusy) {
            actions.checkPassword(password)
        }
        state.passwordVerdict?.let { r ->
            Spacer(Modifier.height(8.dp))
            val (title, color) = if (r.count == 0) "Not seen in the Pwned Passwords list." to Ghost.Mint
            else "Seen ${formatCount(r.count)} times in known leaks. Don't use this password." to Ghost.Warn
            T(title, 14.sp, color, FontWeight.Medium)
            T(r.source, 11.sp, Ghost.Faint)
        }
        SectionLabel("Email")
        SearchField(email, "you@example.com") { email = it.take(120) }
        Spacer(Modifier.height(8.dp))
        SmallButton("Check email", Modifier.fillMaxWidth(), primary = true, enabled = email.contains('@') && !state.breachBusy) {
            actions.checkEmail(email)
        }
        state.emailVerdict?.let { r ->
            Spacer(Modifier.height(8.dp))
            if (r.breaches.isEmpty()) T("No breaches listed for this address on XposedOrNot.", 14.sp, Ghost.Mint, FontWeight.Medium)
            else {
                T("Listed in ${r.breaches.size} known breach${if (r.breaches.size == 1) "" else "es"}.", 14.sp, Ghost.Warn, FontWeight.Medium)
                T(r.breaches.take(20).joinToString(" · "), 13.sp, Ghost.Cream)
            }
            T(r.source, 11.sp, Ghost.Faint)
        }
        state.breachError?.let { T(it, 13.sp, Ghost.Warn, modifier = Modifier.padding(top = 8.dp)) }
        T("We don't store the password. Email checks are sent to XposedOrNot only when you ask.", 12.sp, Ghost.Faint, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
fun GamesSheet(state: UiState, actions: GhostActions) {
    Column {
        SheetTitle("Game booster", "Turns on gaming mode (smaller packets), the ping overlay, and Do Not Disturb if you've allowed it, then opens the game. Everything is reversible.")
        if (state.boostOn) {
            Column(Modifier.fillMaxWidth().glass(16.dp, strong = true).padding(14.dp)) {
                T("Boost is on", 16.sp, Ghost.Mint, FontWeight.SemiBold)
                T(state.boostGame?.let { "Running ${it.label}." } ?: "Gaming tweaks are active.", 13.sp, Ghost.Mute)
                Spacer(Modifier.height(8.dp))
                SmallButton("Turn boost off", Modifier.fillMaxWidth(), primary = true) { actions.stopBoost() }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (!state.dndAccess) {
            T("Optional: allow Do Not Disturb access so GhostVPN can quiet notifications while you play.", 13.sp, Ghost.Mute)
            Spacer(Modifier.height(6.dp))
            SmallButton("Allow Do Not Disturb") { actions.askDndPermission() }
            Spacer(Modifier.height(10.dp))
        }
        if (state.games.isEmpty() && !state.gamesBusy) {
            T("No games showed up in your app list. You can still turn on gaming mode from Settings.", 14.sp, Ghost.Mute)
        }
        state.games.forEach { game ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).glass(14.dp).clickable { actions.boostGame(game.packageName) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) { T(game.label, 15.sp, Ghost.Cream, FontWeight.Medium, maxLines = 1); T(game.packageName, 11.sp, Ghost.Faint, maxLines = 1) }
                T("Boost", 13.sp, Ghost.Mint, FontWeight.SemiBold)
            }
        }
    }
}

private fun formatCount(n: Int): String = when {
    n >= 1_000_000 -> "%.1f million".format(n / 1_000_000.0)
    n >= 1_000 -> "%,d".format(n)
    else -> n.toString()
}

// SheetTitle is private in Sheets.kt; a local stand-in for previews isn't needed because Tools sheets are hosted there.
@Composable
private fun ColumnScope.SheetTitle(title: String, body: String? = null) {
    T(title, 22.sp, Ghost.Cream, FontWeight.SemiBold)
    if (body != null) T(body, 14.sp, Ghost.Mute)
    Spacer(Modifier.height(12.dp))
}
