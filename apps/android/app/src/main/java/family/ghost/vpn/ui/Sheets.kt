package family.ghost.vpn.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.util.formatBytes
import family.ghost.vpn.data.Achievements as AchievementList

@Composable
fun SheetHost(sheet: Sheet?, state: UiState, actions: GhostActions, reducedMotion: Boolean, onClose: () -> Unit) {
    var last by remember { mutableStateOf(sheet) }
    if (sheet != null) last = sheet
    BackHandler(enabled = sheet != null, onBack = onClose)
    AnimatedVisibility(sheet != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        Box(
            Modifier.fillMaxSize().background(Color(0xB3000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val maxH = maxHeight * 0.88f
        AnimatedVisibility(
            sheet != null,
            enter = if (reducedMotion) fadeIn(tween(120)) else slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it } + fadeIn(tween(150)),
            exit = if (reducedMotion) fadeOut(tween(120)) else slideOutVertically(tween(220)) { it } + fadeOut(tween(200)),
        ) {
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(max = maxH)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xF21A1E30), Color(0xFA0B0D16))))
                    .border(1.dp, Brush.verticalGradient(listOf(Ghost.Mint.copy(alpha = 0.3f), Color.Transparent)), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = maxOf(bottom, ime) + 16.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x40FFFFFF)))
                Spacer(Modifier.height(14.dp))
                when (val s = last) {
                    Sheet.Servers -> ServersSheet(state, actions, onClose)
                    Sheet.Apps -> AppsSheet(state, actions, onClose)
                    Sheet.Profile -> ProfileSheet(state, actions, onClose)
                    is Sheet.EditPeer -> PeerSheet(state, s.id, actions, onClose)
                    Sheet.Dns -> DnsSheet(state, actions, onClose)
                    Sheet.Schedule -> ScheduleSheet(state, actions, onClose)
                    Sheet.Backup -> BackupSheet(actions, onClose)
                    Sheet.Achievements -> AchievementsSheet(state)
                    Sheet.LinkCheck -> LinkCheckSheet(state, actions, scanned = false, onClose = onClose)
                    Sheet.QrResult -> LinkCheckSheet(state, actions, scanned = true, onClose = onClose)
                    Sheet.Wifi -> WifiSheet(state, actions)
                    Sheet.Perms -> PermsSheet(state, actions)
                    Sheet.Breach -> BreachSheet(state, actions)
                    Sheet.Games -> GamesSheet(state, actions)
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(title: String, body: String? = null) {
    T(title, 22.sp, Ghost.Cream, FontWeight.SemiBold)
    if (body != null) T(body, 14.sp, Ghost.Mute)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ServersSheet(state: UiState, actions: GhostActions, onClose: () -> Unit) {
    LaunchedEffect(Unit) { actions.pingServers() }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("Locations", "Live ping from this device.")
        state.servers.forEach { server ->
            val selected = server.entry.id == state.serverId
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(16.dp, strong = selected)
                    .then(if (selected) Modifier.border(1.dp, Ghost.Mint.copy(alpha = 0.6f), RoundedCornerShape(16.dp)) else Modifier)
                    .clickable(role = Role.RadioButton) { actions.selectServer(server.entry.id); onClose() }
                    .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UkFlag(30.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T(server.entry.name, 16.sp, Ghost.Cream, FontWeight.Medium)
                    T(server.entry.location, 13.sp, Ghost.Mute)
                }
                val ping = server.pingMs
                QualityBars(when { ping == null -> 0; ping < 60 -> 4; ping < 120 -> 3; ping < 220 -> 2; else -> 1 })
                Spacer(Modifier.width(10.dp))
                T(if (server.checking) "…" else ping?.let { "$it ms" } ?: "—", 15.sp, Ghost.Mint, FontWeight.Medium)
                if (selected) { Spacer(Modifier.width(8.dp)); Icon(Icons.Filled.Check, "Selected", tint = Ghost.Mint) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.fillMaxWidth().glass(16.dp).padding(16.dp)) {
            T("More locations coming", 16.sp, Ghost.Cream, FontWeight.Medium)
            T("GhostVPN runs on its own private servers. New cities appear here automatically when they're added.", 13.sp, Ghost.Mute)
        }
        Spacer(Modifier.height(10.dp))
        SmallButton("Ping again", Modifier.fillMaxWidth()) { actions.pingServers() }
    }
}

@Composable
private fun ColumnScope.AppsSheet(state: UiState, actions: GhostActions, onClose: () -> Unit) {
    val initial = remember { state.excludedApps }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { actions.loadApps() }
    val close = {
        if (state.excludedApps != initial) actions.applySplitTunnel()
        onClose()
    }
    BackHandler(onBack = close)
    SheetTitle("Split tunnelling", "Ticked apps skip the VPN and use your normal connection. Everything else stays protected.")
    SearchField(query, "Search apps") { query = it }
    Spacer(Modifier.height(8.dp))
    val filtered = state.apps.filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
        .sortedWith(compareByDescending<family.ghost.vpn.data.AppEntry> { it.packageName in initial }.thenBy { it.label.lowercase() })
    if (state.appsLoading) T("Loading apps…", 14.sp, Ghost.Mute, modifier = Modifier.padding(12.dp))
    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 520.dp)) {
        items(filtered, key = { it.packageName }) { app ->
            val on = app.packageName in state.excludedApps
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Checkbox) { actions.setExcluded(app.packageName, !on) }
                    .semantics { stateDescription = if (on) "Skips VPN" else "Protected" }
                    .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T(app.label, 15.sp, Ghost.Cream, FontWeight.Medium, maxLines = 1)
                    T(app.packageName, 12.sp, Ghost.Faint, maxLines = 1)
                }
                Box(
                    Modifier.size(24.dp).clip(RoundedCornerShape(7.dp))
                        .background(if (on) Ghost.Mint else Color.Transparent)
                        .border(1.5.dp, if (on) Ghost.Mint else Color(0x55FFFFFF), RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center,
                ) { if (on) Icon(Icons.Filled.Check, null, tint = Ghost.Ink, modifier = Modifier.size(16.dp)) }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    SmallButton(if (state.connected && state.excludedApps != initial) "Apply and reconnect" else "Done", Modifier.fillMaxWidth(), primary = true) { close() }
}

@Composable
internal fun SearchField(value: String, hint: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { T(hint, 14.sp, Ghost.Faint) },
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ghost.Cream, unfocusedTextColor = Ghost.Cream, focusedBorderColor = Ghost.Mint, unfocusedBorderColor = Color(0x33FFFFFF), cursorColor = Ghost.Mint),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AvatarPicker(selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AVATARS.forEach { (id, _) ->
            Box(
                Modifier.clip(CircleShape).clickable(role = Role.RadioButton) { onPick(id) }
                    .semantics { contentDescription = id + if (id == selected) ", selected" else "" },
            ) { Avatar(id, 48.dp, ring = id == selected) }
        }
    }
}

@Composable
private fun ProfileSheet(state: UiState, actions: GhostActions, onClose: () -> Unit) {
    var name by remember { mutableStateOf(state.myName) }
    var avatar by remember { mutableStateOf(state.myAvatar) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("Your profile", "How this device shows up to the admin.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(avatar, 64.dp, ring = true)
            Spacer(Modifier.width(14.dp))
            Box(Modifier.weight(1f)) { SearchField(name, "Your name") { name = it.take(32) } }
        }
        Spacer(Modifier.height(14.dp))
        AvatarPicker(avatar) { avatar = it }
        Spacer(Modifier.height(16.dp))
        SmallButton("Save", Modifier.fillMaxWidth(), primary = true, enabled = name.isNotBlank()) { actions.saveProfile(name.trim(), avatar); onClose() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerSheet(state: UiState, id: String, actions: GhostActions, onClose: () -> Unit) {
    val peer = state.peers.firstOrNull { it.clientId == id }
    if (peer == null) {
        T("That device has gone.", 15.sp, Ghost.Mute)
        return
    }
    var name by remember(id) { mutableStateOf(peer.displayName.ifBlank { peer.name }) }
    var avatar by remember(id) { mutableStateOf(peer.avatar) }
    var cap by remember(id) { mutableStateOf(peer.capGb) }
    var admin by remember(id) { mutableStateOf(peer.admin) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle(peer.title, "Device “${peer.name}” · ${formatBytes(peer.monthBytes)} this month")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(avatar, 56.dp, ring = true)
            Spacer(Modifier.width(14.dp))
            Box(Modifier.weight(1f)) { SearchField(name, "Name") { name = it.take(32) } }
        }
        Spacer(Modifier.height(12.dp))
        AvatarPicker(avatar) { avatar = it }
        SectionLabel("Monthly data cap")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.0, 5.0, 10.0, 25.0, 50.0, 100.0).forEach { gb ->
                Box(Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.RadioButton) { cap = gb }) {
                    Chip(if (gb == 0.0) "No cap" else "${gb.toInt()} GB", cap == gb)
                }
            }
        }
        T("When a friend hits the cap the server pauses their tunnel until next month (or until you raise it).", 12.sp, Ghost.Faint, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        if (!peer.you) Toggle("Admin", "Can manage friends from this app, no token needed.", admin) { admin = it }
        Spacer(Modifier.height(12.dp))
        SmallButton("Save", Modifier.fillMaxWidth(), primary = true) {
            actions.editPeer(
                id,
                name.trim().takeIf { it != peer.displayName && it.isNotBlank() },
                avatar.takeIf { it != peer.avatar },
                cap.takeIf { it != peer.capGb },
                admin.takeIf { it != peer.admin },
            )
            onClose()
        }
        if (!peer.you) {
            SectionLabel("Controls")
            val where = if (peer.address.isNotBlank()) "Tunnel ${peer.address} · " else ""
            T(where + when { peer.banned -> "Banned"; peer.paused -> "Disconnected by you"; peer.online -> "Online now"; else -> "Offline" }, 13.sp, Ghost.Mute)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallButton(if (peer.paused) "Resume" else "Disconnect", Modifier.weight(1f)) {
                    actions.peerAction(id, if (peer.paused) "resume" else "disconnect"); onClose()
                }
                SmallButton(if (peer.banned) "Unban" else "Ban", Modifier.weight(1f)) {
                    actions.peerAction(id, if (peer.banned) "unban" else "ban"); onClose()
                }
            }
            Spacer(Modifier.height(8.dp))
            SmallButton("Remove device", Modifier.fillMaxWidth()) { actions.kick(id, false); onClose() }
            T("Disconnect and ban keep the device so you can undo them. Remove deletes it; it can join again with the app.", 12.sp, Ghost.Faint, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ---------------------------------------------------------------- 1.6 sheets

@Composable
private fun ChoiceRow(title: String, body: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(14.dp, strong = selected)
            .then(if (selected) Modifier.border(1.dp, Ghost.Mint.copy(alpha = 0.55f), RoundedCornerShape(14.dp)) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T(title, 15.sp, Ghost.Cream, FontWeight.Medium)
            T(body, 12.sp, Ghost.Mute)
        }
        if (selected) Icon(Icons.Filled.Check, null, tint = Ghost.Mint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DnsSheet(state: UiState, actions: GhostActions, onClose: () -> Unit) {
    var custom by remember { mutableStateOf(state.customDns) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("DNS & family filters", "Who answers your lookups inside the tunnel.")
        listOf(
            Triple("ghost", "GhostDNS", "Your London server: blocks ads and trackers, runs the filters below"),
            Triple("cloudflare", "Cloudflare", "1.1.1.1 · fast, no filtering"),
            Triple("quad9", "Quad9", "9.9.9.9 · blocks known malware"),
            Triple("google", "Google", "8.8.8.8 · no filtering"),
            Triple("custom", "Custom", "Your own resolvers (IPv4)"),
        ).forEach { (id, title, body) ->
            ChoiceRow(title, body, state.dnsMode == id) { actions.setDns(id, custom) }
        }
        if (state.dnsMode == "custom") {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SearchField(custom, "e.g. 9.9.9.9, 1.1.1.1") { custom = it.take(60) } }
                Spacer(Modifier.width(8.dp))
                val valid = custom.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }.let { list -> list.isNotEmpty() && list.all { ProfileStore.isIp(it) } }
                SmallButton("Use", primary = true, enabled = valid) { actions.setDns("custom", custom) }
            }
        }
        SectionLabel("Family filters (GhostDNS)")
        Toggle("Family filter", "Blocks adult sites and forces SafeSearch on Google, Bing, DuckDuckGo and YouTube.", state.familyFilter) {
            actions.setFilters(it, state.safeSearch, state.malwareFilter)
        }
        Toggle("SafeSearch only", "Safe results without blocking sites.", state.safeSearch || state.familyFilter) {
            actions.setFilters(state.familyFilter, it, state.malwareFilter)
        }
        Toggle("Malware & phishing", "Stops known dangerous sites.", state.malwareFilter) {
            actions.setFilters(state.familyFilter, state.safeSearch, it)
        }
        T(
            if (state.filtersBusy) "Saving to the server…" else "Filters apply to this device only, on your server's AdGuard at 10.8.0.1. Turning one on switches DNS to GhostDNS.",
            12.sp, Ghost.Faint, modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(12.dp))
        SmallButton("Done", Modifier.fillMaxWidth(), primary = true) { onClose() }
    }
}

@Composable
private fun TimeStepper(label: String, minutes: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(14.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, 15.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
        SmallButton("−") { onChange((minutes - 30 + 1440) % 1440) }
        T(hhmm(minutes), 22.sp, Ghost.Mint, FontWeight.SemiBold, Modifier.padding(horizontal = 14.dp))
        SmallButton("+") { onChange((minutes + 30) % 1440) }
    }
}

@Composable
private fun ScheduleSheet(state: UiState, actions: GhostActions, onClose: () -> Unit) {
    var start by remember { mutableStateOf(state.scheduleStart) }
    var end by remember { mutableStateOf(state.scheduleEnd) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("Schedule", "GhostVPN connects and disconnects at these times every day.")
        TimeStepper("Connect at", start) { start = it }
        TimeStepper("Disconnect at", end) { end = it }
        T("Android runs this within a few minutes of the time to save battery. The first time, connect once from the app so Android trusts GhostVPN.", 12.sp, Ghost.Faint, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton(if (state.scheduleOn) "Turn off" else "Cancel", Modifier.weight(1f)) {
                if (state.scheduleOn) actions.setSchedule(false, start, end); onClose()
            }
            SmallButton("Save schedule", Modifier.weight(1f), primary = true, enabled = start != end) { actions.setSchedule(true, start, end); onClose() }
        }
    }
}

@Composable
private fun BackupSheet(actions: GhostActions, onClose: () -> Unit) {
    var includeKey by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("Backup & restore", "Save your settings to a file, or load them back on this or another phone.")
        Toggle("Include this device's key", "Lets a reinstall keep its place on the server (same name, admin, caps). Keep the file private.", includeKey) { includeKey = it }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("Restore…", Modifier.weight(1f)) { actions.importBackup(); onClose() }
            SmallButton("Save backup…", Modifier.weight(1f), primary = true) { actions.exportBackup(includeKey); onClose() }
        }
        T("Saved: theme, toggles, split tunnelling, DNS, schedule, history and achievements. Never the admin token.", 12.sp, Ghost.Faint, modifier = Modifier.padding(top = 8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AchievementsSheet(state: UiState) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("Achievements", "${state.achievements.size} of ${AchievementList.all.size} unlocked")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = if (maxWidth > 560.dp) 4 else 3
            val gap = 10.dp
            val w = (maxWidth - gap * (cols - 1)) / cols
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                AchievementList.all.forEach { a ->
                    val got = a.id in state.achievements
                    Column(
                        Modifier.width(w).glass(16.dp, strong = got)
                            .then(if (got) Modifier.border(1.dp, Ghost.Mint.copy(alpha = 0.55f), RoundedCornerShape(16.dp)) else Modifier)
                            .semantics { contentDescription = a.title + if (got) ", unlocked" else ", locked" }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        T(if (got) a.emoji else "🔒", 26.sp, Ghost.Cream)
                        T(a.title, 13.sp, if (got) Ghost.Cream else Ghost.Mute, FontWeight.SemiBold, maxLines = 1)
                        T(a.body, 11.sp, Ghost.Faint, maxLines = 2)
                    }
                }
            }
        }
    }
}
