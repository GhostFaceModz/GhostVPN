package family.ghost.vpn.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import family.ghost.vpn.R
import family.ghost.vpn.util.formatBytes
import java.util.Locale

enum class Tab(val label: String) { Home("Home"), Stats("Stats"), Invite("Invite"), Tools("Tools"), Settings("Settings"), Admin("Admin") }

/** Everything the screens can ask for. Kept separate so screenshots can render without a ViewModel. */
class GhostActions(
    val toggle: () -> Unit = {},
    val leakCheck: () -> Unit = {},
    val speedTest: () -> Unit = {},
    val copyLink: () -> Unit = {},
    val shareLink: () -> Unit = {},
    val setAutoConnect: (Boolean) -> Unit = {},
    val setPublicWifi: (Boolean) -> Unit = {},
    val setKillSwitch: (Boolean) -> Unit = {},
    val setGhostMode: (Boolean) -> Unit = {},
    val setAdBlock: (Boolean) -> Unit = {},
    val setStartOnBoot: (Boolean) -> Unit = {},
    val setDataAlerts: (Boolean) -> Unit = {},
    val setDataAlertGb: (Int) -> Unit = {},
    val setGamingMode: (Boolean) -> Unit = {},
    val setDropAlerts: (Boolean) -> Unit = {},
    val setAppLock: (Boolean) -> Unit = {},
    val setTheme: (String) -> Unit = {},
    val unlockAdmin: (String) -> Unit = {},
    val lockAdmin: () -> Unit = {},
    val refreshPeers: () -> Unit = {},
    val kick: (String, Boolean) -> Unit = { _, _ -> },
    val editPeer: (String, String?, String?, Double?, Boolean?) -> Unit = { _, _, _, _, _ -> },
    val saveProfile: (String, String) -> Unit = { _, _ -> },
    val pingServers: () -> Unit = {},
    val selectServer: (String) -> Unit = {},
    val loadApps: () -> Unit = {},
    val setExcluded: (String, Boolean) -> Unit = { _, _ -> },
    val applySplitTunnel: () -> Unit = {},
    val checkUpdate: () -> Unit = {},
    val downloadUpdate: () -> Unit = {},
    val finishTour: () -> Unit = {},
    // 1.6
    val peerAction: (String, String) -> Unit = { _, _ -> },
    val setDns: (String, String) -> Unit = { _, _ -> },
    val setFilters: (Boolean, Boolean, Boolean) -> Unit = { _, _, _ -> },
    val setSpeedBoost: (Boolean) -> Unit = {},
    val setSchedule: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    val setOverlay: (Boolean) -> Unit = {},
    val loadTraffic: (Int) -> Unit = {},
    val openUsageAccess: () -> Unit = {},
    val openUrl: (String) -> Unit = {},
    val exportBackup: (Boolean) -> Unit = {},
    val importBackup: () -> Unit = {},
    // 1.7 Tools
    val scanQr: () -> Unit = {},
    val checkLink: (String) -> Unit = {},
    val openCheckedUrl: (String) -> Unit = {},
    val scanWifi: () -> Unit = {},
    val askWifiPermission: () -> Unit = {},
    val loadPerms: (Boolean) -> Unit = {},
    val checkPassword: (String) -> Unit = {},
    val checkEmail: (String) -> Unit = {},
    val loadGames: () -> Unit = {},
    val createInvite: (String) -> Unit = {},
    val loadInvites: () -> Unit = {},
    val revokeInvite: (String) -> Unit = {},
    val clearNewInvite: () -> Unit = {},
    val shareText: (String) -> Unit = {},
    val copyText: (String, String) -> Unit = { _, _ -> },
    val joinInvite: (String) -> Unit = {},
    val clipboardText: () -> String = { "" },
    val boostGame: (String) -> Unit = {},
    val stopBoost: () -> Unit = {},
    val askDndPermission: () -> Unit = {},
)

/** Freezes the live map at one frame (screenshots); null = animate. */
val LocalGlobePhase = compositionLocalOf<Float?> { null }

const val GHOSTFLIX_URL = "https://ghostflix.uk"
const val GHOSTGAMES_URL = "https://ghostgames.app/ghostgames/"
// Confirmed live: linked from the GhostApps hub footer, each with its own icon on ghostapps.org.
const val GHOSTCHAT_URL = "https://ghostchat.pro"
const val GHOSTAPPS_URL = "https://ghostapps.org"
val GHOST_APP_URLS = setOf(GHOSTFLIX_URL, GHOSTGAMES_URL, GHOSTCHAT_URL, GHOSTAPPS_URL)

sealed class Sheet {
    data object Servers : Sheet()
    data object Apps : Sheet()
    data object Profile : Sheet()
    data class EditPeer(val id: String) : Sheet()
    data object Dns : Sheet()
    data object Schedule : Sheet()
    data object Backup : Sheet()
    data object Achievements : Sheet()
    data object LinkCheck : Sheet()
    data object QrResult : Sheet()
    data object Wifi : Sheet()
    data object Perms : Sheet()
    data object Breach : Sheet()
    data object Games : Sheet()
}

/** Width class for the current window, so screens can lay out for phones, unfolded foldables and tablets. */
data class Layout(val width: Dp, val pad: Dp, val wide: Boolean)

val LocalLayout = compositionLocalOf { Layout(412.dp, 16.dp, false) }

@Composable
fun GhostScaffold(
    state: UiState,
    tab: Tab,
    onTab: (Tab) -> Unit,
    actions: GhostActions,
    reducedMotion: Boolean = rememberReducedMotion(),
    initialSheet: Sheet? = null,
    requestSheet: Sheet? = null,
) {
    var sheet by remember { mutableStateOf(initialSheet) }
    androidx.compose.runtime.LaunchedEffect(requestSheet) { if (requestSheet != null) sheet = requestSheet }
    val mint = Ghost.Mint
    val violet = Ghost.Violet
    val tabs = buildList {
        add(Tab.Home); add(Tab.Stats); add(Tab.Invite); add(Tab.Tools)
        if (state.adminUnlocked) add(Tab.Admin)
        add(Tab.Settings)
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Ghost.Ink)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Ghost.Night, Ghost.Ink, Color(0xFF090A12))))
                drawCircle(Brush.radialGradient(listOf(mint.copy(alpha = 0.16f), Color.Transparent), center = Offset(0f, size.height * 0.62f), radius = size.width * 0.9f), radius = size.width * 0.9f, center = Offset(0f, size.height * 0.62f))
                drawCircle(Brush.radialGradient(listOf(violet.copy(alpha = 0.18f), Color.Transparent), center = Offset(size.width, size.height * 0.7f), radius = size.width * 0.9f), radius = size.width * 0.9f, center = Offset(size.width, size.height * 0.7f))
                drawCircle(Brush.radialGradient(listOf(mint.copy(alpha = 0.10f), Color.Transparent), center = Offset(size.width * 0.8f, 0f), radius = size.width * 0.7f), radius = size.width * 0.7f, center = Offset(size.width * 0.8f, 0f))
            },
    ) {
        // Fill the screen: padding grows with width, and only real tablets get a max width.
        val pad = when {
            maxWidth < 600.dp -> 16.dp
            maxWidth < 840.dp -> 28.dp
            else -> 36.dp
        }
        val layout = Layout(maxWidth, pad, maxWidth >= 600.dp)
        val contentMax = if (maxWidth > 900.dp) 860.dp else Dp.Unspecified
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        CompositionLocalProvider(LocalLayout provides layout) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                    } else {
                        val forward = tabs.indexOf(targetState) >= tabs.indexOf(initialState)
                        (slideInHorizontally(tween(320)) { w -> if (forward) w / 6 else -w / 6 } + fadeIn(tween(260, delayMillis = 40)) + scaleIn(tween(320), initialScale = 0.98f)) togetherWith
                            (slideOutHorizontally(tween(260)) { w -> if (forward) -w / 8 else w / 8 } + fadeOut(tween(180)))
                    }
                },
                label = "tabs",
            ) { current ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(start = pad, end = pad, top = top + 10.dp, bottom = bottom + 64.dp + 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(Modifier.widthIn(max = contentMax).fillMaxWidth()) {
                        when (current) {
                            Tab.Home -> HomeScreen(state, actions, reducedMotion) { sheet = Sheet.Servers }
                            Tab.Stats -> StatsScreen(state, actions)
                            Tab.Invite -> InviteScreen(state, actions) { onTab(Tab.Admin) }
                            Tab.Tools -> ToolsScreen(state, actions) { sheet = it }
                            Tab.Settings -> SettingsScreen(state, actions, onAdmin = { onTab(Tab.Admin) }, open = { sheet = it })
                            Tab.Admin -> AdminScreen(state, actions) { sheet = it }
                        }
                    }
                }
            }
            GlassNav(
                tab, tabs, onTab,
                Modifier.align(Alignment.BottomCenter).padding(start = pad, end = pad, bottom = bottom + 14.dp),
                reducedMotion,
            )
            SheetHost(sheet, state, actions, reducedMotion) { sheet = null }
        }
    }
}

@Composable
fun AppHeader(pill: String? = null, state: UiState? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ghost_master), contentDescription = null, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(10.dp))
        T("GhostVPN", 19.sp, Ghost.Cream, FontWeight.SemiBold, Modifier.weight(1f))
        if (state != null && state.myName.isNotBlank()) {
            Avatar(state.myAvatar, 30.dp)
            Spacer(Modifier.width(8.dp))
        }
        if (pill != null) {
            Box(Modifier.clip(RoundedCornerShape(50)).background(Ghost.Mint).padding(horizontal = 12.dp, vertical = 5.dp)) {
                T(pill, 12.sp, Ghost.Ink, FontWeight.Bold)
            }
        }
    }
}

/** Two columns on unfolded foldables and tablets, stacked on phones. */
@Composable
fun Adaptive2(first: @Composable ColumnScope.() -> Unit, second: @Composable ColumnScope.() -> Unit) {
    val layout = LocalLayout.current
    if (layout.width >= 720.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(layout.pad * 0.6f), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), content = first)
            Column(Modifier.weight(1f), content = second)
        }
    } else {
        Column(Modifier.fillMaxWidth(), content = first)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth(), content = second)
    }
}

// ---------------------------------------------------------------- Home

@Composable
fun HomeScreen(state: UiState, actions: GhostActions, reducedMotion: Boolean, openServers: () -> Unit) {
    val layout = LocalLayout.current
    AppHeader("LONDON", state)
    if (layout.width >= 720.dp) {
        // Unfolded foldables and tablets: reaper on the left, live cards on the right.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(layout.pad), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) { HomeHero(state, actions, reducedMotion) }
            Column(Modifier.weight(1.15f).padding(top = 8.dp)) { HomeCards(state, actions, openServers, reducedMotion) }
        }
    } else {
        HomeHero(state, actions, reducedMotion)
        Spacer(Modifier.height(14.dp))
        HomeCards(state, actions, openServers, reducedMotion)
    }
}

@Composable
private fun HomeHero(state: UiState, actions: GhostActions, reducedMotion: Boolean) {
    val layout = LocalLayout.current
    val connected = state.connected
    val busy = state.phase == Phase.Connecting || state.phase == Phase.Disconnecting || state.enrolling || state.reconnecting
    val haptic = LocalHapticFeedback.current
    val title = when {
        state.reconnecting -> "Reconnecting"
        connected -> "You're in"
        state.enrolling -> "Setting up"
        state.phase == Phase.Connecting -> "Connecting"
        state.phase == Phase.Disconnecting -> "Going quiet"
        state.phase == Phase.Error || state.setupError != null -> "Not connected"
        else -> "Standing by"
    }
    val subtitle = when {
        state.reconnecting -> "The connection dropped. Bringing it back…"
        connected -> if (state.autoConnect) "Connected automatically" else "Connected"
        state.enrolling -> "Joining the London server"
        state.phase == Phase.Connecting -> "Opening the tunnel"
        state.setupError != null -> state.setupError
        state.message != null && state.phase == Phase.Error -> state.message
        else -> "Tap to connect!"
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(title, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "title") {
            T(it, 36.sp, Ghost.Cream, FontWeight.SemiBold, align = TextAlign.Center)
        }
        T(subtitle, 15.sp, Ghost.Mute, align = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        val orb = if (layout.wide) 280.dp else 236.dp
        ReaperOrb(on = connected, busy = busy, onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); actions.toggle() }, size = orb, reducedMotion = reducedMotion)
        Spacer(Modifier.height(12.dp))
        val label = when {
            connected -> "Disconnect"
            busy -> "Please wait"
            !state.hasProfile -> "Set up and connect"
            else -> "Connect"
        }
        val fill by animateFloatAsState(if (connected) 0f else 1f, if (reducedMotion) tween(0) else tween(520, easing = FastOutSlowInEasing), label = "connect-fill")
        val labelColor by animateColorAsState(if (connected) Ghost.Cream else Ghost.Ink, tween(360), label = "connect-label-colour")
        Box(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().height(52.dp)
                .pressable(radius = 16.dp, enabled = !busy, role = Role.Button, haptic = HapticFeedbackConstants.LONG_PRESS, glow = if (connected) Ghost.Mint else Color.White) { actions.toggle() }
                .glass(16.dp)
                .drawBehind { drawRect(Ghost.mintViolet, alpha = fill) },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                label,
                transitionSpec = { (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(240))) togetherWith (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(140))) },
                label = "connect-label",
            ) { text -> T(text, 17.sp, labelColor, FontWeight.SemiBold) }
        }
        if (!state.hasProfile && !state.enrolling && state.setupError != null) {
            Spacer(Modifier.height(14.dp))
            JoinCard(state, actions)
        }
    }
}

/** For a new device with no tunnel: join with an invite link a friend sent. Tapping the link does this by itself. */
@Composable
fun JoinCard(state: UiState, actions: GhostActions) {
    var text by rememberSaveable { mutableStateOf("") }
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().glass(18.dp).padding(16.dp)) {
        T("Have an invite link?", 16.sp, Ghost.Cream, FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        T("Tap the link your friend sent and GhostVPN joins by itself. Or paste it here.", 13.sp, Ghost.Mute)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it }, singleLine = true,
            placeholder = { T("Paste your invite link", 14.sp, Ghost.Faint) },
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ghost.Cream, unfocusedTextColor = Ghost.Cream, focusedBorderColor = Ghost.Mint, unfocusedBorderColor = Color(0x33FFFFFF), cursorColor = Ghost.Mint),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("Paste", Modifier.weight(1f)) { text = actions.clipboardText().trim() }
            SmallButton("Join", Modifier.weight(1f), primary = true, enabled = text.trim().length >= 12) { actions.joinInvite(text) }
        }
    }
}

@Composable
private fun HomeCards(state: UiState, actions: GhostActions, openServers: () -> Unit, reducedMotion: Boolean = true) {
    val layout = LocalLayout.current
    val connected = state.connected
    if (state.myPaused || state.myBanned) {
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(18.dp, strong = true).padding(16.dp)) {
            T(if (state.myBanned) "This device is banned" else "Paused by your admin", 17.sp, Ghost.Warn, FontWeight.SemiBold)
            T(
                if (state.myBanned) "The network owner has blocked this device. Ask them to unban it."
                else "Your admin disconnected this device for now. It reconnects when they resume it.",
                14.sp, Ghost.Mute,
            )
        }
    }
    if (connected && !state.tourDone) {
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(18.dp, strong = true).padding(16.dp)) {
            T("Welcome to GhostVPN", 17.sp, Ghost.Cream, FontWeight.SemiBold)
            T("You're hidden behind London. Add the widget or the quick-settings tile for one-tap control, pick a reaper colour in Settings, and invite friends from Invite.", 14.sp, Ghost.Mute)
            Spacer(Modifier.height(8.dp))
            SmallButton("Got it", primary = true) { actions.finishTour() }
        }
    }
    // Location, with live ping and a connection-quality indicator. Tap for the server picker.
    Row(
        Modifier.fillMaxWidth().pressGlass(18.dp, role = Role.Button, onClick = openServers).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UkFlag(30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(state.location, 16.sp, Ghost.Cream, FontWeight.Medium)
            T(if (connected) state.quality.label + " connection" else "Tap to see locations", 13.sp, Ghost.Mute)
        }
        if (connected) QualityBars(state.quality.bars)
        Spacer(Modifier.width(10.dp))
        T(if (connected && state.pingMs != null) "${state.pingMs} ms" else "—", 16.sp, Ghost.Mint, FontWeight.Medium)
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val ipLabel = when {
            !connected -> "IP Visible"
            state.ipHidden == false -> "IP Visible"
            state.ipHidden == null -> "Checking IP…"
            else -> "IP Hidden"
        }
        Chip(ipLabel, connected && state.ipHidden != false)
        Chip(if (state.ghostMode) "Ghost Mode On" else "Ghost Mode Off", state.ghostMode)
        Chip(if (state.killSwitch) "Kill switch On" else "Kill switch Off", state.killSwitch)
    }
    Spacer(Modifier.height(10.dp))
    Row(
        Modifier.fillMaxWidth().pressGlass(16.dp, enabled = connected, role = Role.Button) { actions.leakCheck() }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(if (state.leakChecking) "Checking…" else "Leak check", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
        Tick(if (connected) state.ipHidden else null, "IP hidden")
        Spacer(Modifier.width(12.dp))
        Tick(if (connected) state.dnsHidden else null, "DNS hidden")
    }
    Spacer(Modifier.height(10.dp))
    Column(Modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Live speed", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            T(if (connected) "${mbps(state.downBps)} Mbps" else "", 14.sp, Ghost.Mint, FontWeight.Medium)
        }
        Sparkline(if (connected) state.history else emptyList(), Modifier.fillMaxWidth().height(if (layout.wide) 90.dp else 70.dp).padding(vertical = 8.dp), fill = true)
        Row(Modifier.fillMaxWidth()) {
            val (amount, unit) = bytesPair(state.sessionBytes)
            MiniStat("SESSION", if (connected) session(state.connectedAt) else "00:00:00", "", Modifier.weight(1.2f))
            MiniStat("DATA", if (connected) amount else "0", if (connected) unit else "B", Modifier.weight(1f))
            MiniStat("DOWN", if (connected) mbps(state.downBps) else "—", if (connected) "Mbps" else "", Modifier.weight(1f))
            MiniStat("PING", if (connected) state.pingMs?.toString() ?: "—" else "—", if (connected && state.pingMs != null) "ms" else "", Modifier.weight(0.8f))
        }
    }
    Spacer(Modifier.height(10.dp))
    MapCard(state, reducedMotion, phase = LocalGlobePhase.current)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        T(count(state.blocked), 14.sp, Ghost.Cream, FontWeight.SemiBold)
        T(" ads & trackers blocked   ", 14.sp, Ghost.Mute)
        T(count(state.queries), 14.sp, Ghost.Cream, FontWeight.SemiBold)
        T(" lookups", 14.sp, Ghost.Mute)
    }
    Spacer(Modifier.height(4.dp))
    GhostApps(actions)
}

/** Shortcuts to the other Ghost apps, with their real logos. They open in the browser, through the tunnel. */
@Composable
fun GhostApps(actions: GhostActions) {
    SectionLabel("More from Ghost")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GhostAppTile("GhostFlix", R.drawable.app_ghostflix, Modifier.weight(1f)) { actions.openUrl(GHOSTFLIX_URL) }
        GhostAppTile("GhostGames", R.drawable.app_ghostgames, Modifier.weight(1f)) { actions.openUrl(GHOSTGAMES_URL) }
        GhostAppTile("GhostChat", R.drawable.app_ghostchat, Modifier.weight(1f)) { actions.openUrl(GHOSTCHAT_URL) }
        GhostAppTile("GhostApps", R.drawable.app_ghostapps, Modifier.weight(1f)) { actions.openUrl(GHOSTAPPS_URL) }
    }
}

@Composable
private fun GhostAppTile(title: String, logo: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.pressGlass(16.dp, role = Role.Button, onClick = onClick).semantics { contentDescription = "Open $title" }.padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painterResource(logo), contentDescription = null,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(13.dp)),
        )
        Spacer(Modifier.height(6.dp))
        T(title, 11.sp, Ghost.Cream, FontWeight.Medium, maxLines = 1, align = TextAlign.Center)
    }
}

// ---------------------------------------------------------------- Stats

@Composable
fun StatsScreen(state: UiState, actions: GhostActions) {
    val layout = LocalLayout.current
    AppHeader()
    Title("Usage", "This session and your history")
    val alertBytes = state.dataAlertGb * 1_000_000_000L
    Column(Modifier.fillMaxWidth().glass(16.dp).padding(14.dp)) {
        Row {
            T(if (state.dataAlerts) "Data alert" else "Data alerts off", 14.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            T("${formatBytes(state.monthBytes)} of ${state.dataAlertGb} GB", 13.sp, Ghost.Mute)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x1FFFFFFF))) {
            Box(Modifier.fillMaxWidth((state.monthBytes.toFloat() / alertBytes.coerceAtLeast(1)).coerceIn(0f, 1f)).height(6.dp).background(Ghost.mintViolet))
        }
    }
    Spacer(Modifier.height(10.dp))
    Column(Modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            val (amount, unit) = bytesPair(state.sessionBytes)
            T(amount, 34.sp, Ghost.Cream, FontWeight.SemiBold)
            T(" $unit used", 14.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 6.dp).weight(1f))
            T(session(state.connectedAt), 20.sp, Ghost.Cream, FontWeight.Medium)
        }
        Sparkline(if (state.connected) state.history else emptyList(), Modifier.fillMaxWidth().height(110.dp).padding(top = 10.dp), fill = true)
    }
    Spacer(Modifier.height(10.dp))
    val tiles = listOf(
        "DOWN" to formatBytes(state.rx), "UP" to formatBytes(state.tx),
        "PING" to (state.pingMs?.let { "$it ms" } ?: "—"), "BLOCKED" to count(state.blocked),
    )
    if (layout.wide) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { tiles.forEach { Tile(it.first, it.second, Modifier.weight(1f)) } }
    } else {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { Tile(it.first, it.second, Modifier.weight(1f)) } }
        }
    }
    SectionLabel("History")
    var monthly by rememberSaveable { mutableIntStateOf(0) }
    Adaptive2(
        {
            Column(Modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Data on this phone", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
                    Segmented(listOf("Daily", "Monthly"), monthly) { monthly = it }
                }
                Spacer(Modifier.height(10.dp))
                val series = if (monthly == 1) state.usageMonthly else state.usageDaily
                val total = series.sumOf { it.second }
                T("${formatBytes(total)} ${if (monthly == 1) "in 6 months" else "in 14 days"}", 13.sp, Ghost.Mute)
                BarChart(
                    series.map { it.second },
                    series.map { if (monthly == 1) monthName(it.first) else it.first.takeLast(2) },
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    labelEvery = if (monthly == 1) 1 else 2,
                )
            }
        },
        {
            Column(Modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Ads & trackers blocked", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
                    T("whole server", 12.sp, Ghost.Faint)
                }
                T("Last 24 hours: ${count(state.blockedSeries.sum().toLong())}", 13.sp, Ghost.Mute)
                Sparkline(state.blockedSeries.map { it.toFloat() }, Modifier.fillMaxWidth().height(60.dp).padding(vertical = 8.dp), fill = true)
                BarChart(state.adsDaily.map { it.second }, state.adsDaily.map { it.first.takeLast(2) }, Modifier.fillMaxWidth(), labelEvery = 2)
            }
        },
    )
    Spacer(Modifier.height(10.dp))
    AppTrafficCard(state, actions)
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().glass(16.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        T(count(state.queries), 20.sp, Ghost.Cream, FontWeight.SemiBold)
        T("  DNS lookups checked", 14.sp, Ghost.Mute, modifier = Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    Column(Modifier.fillMaxWidth().pressGlass(18.dp, enabled = state.connected && !state.speedRunning, role = Role.Button) { actions.speedTest() }.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(if (state.speedRunning) "Testing…" else "Speed test", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            T(if (state.connected) "Tap to run" else "Connect first", 13.sp, Ghost.Mute)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            T(state.speedDown?.let { String.format(Locale.UK, "%.1f", it) } ?: "—", 26.sp, Ghost.Cream, FontWeight.SemiBold)
            T(" Mbps down   ", 13.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 4.dp))
            T(state.speedUp?.let { String.format(Locale.UK, "%.1f", it) } ?: "—", 26.sp, Ghost.Cream, FontWeight.SemiBold)
            T(" Mbps up   ", 13.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 4.dp))
            T(state.speedPing?.toString() ?: "—", 26.sp, Ghost.Cream, FontWeight.SemiBold)
            T(" ms", 13.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}

/** Data per app, from Android's own data-usage numbers (needs Usage access). */
@Composable
private fun AppTrafficCard(state: UiState, actions: GhostActions) {
    Column(Modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("By app", 16.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
            Segmented(listOf("Today", "Yesterday", "7 days"), state.trafficRange) { actions.loadTraffic(it) }
        }
        Spacer(Modifier.height(8.dp))
        if (!state.trafficAccess) {
            T("Android keeps per-app data numbers. Allow Usage access once and they show here. Nothing leaves this phone.", 13.sp, Ghost.Mute)
            Spacer(Modifier.height(8.dp))
            SmallButton("Allow usage access", primary = true) { actions.openUsageAccess() }
            return
        }
        if (state.appTraffic.isEmpty()) {
            T(if (state.trafficLoading) "Counting…" else "No data yet for this period.", 13.sp, Ghost.Mute)
            return
        }
        val top = state.appTraffic.maxOf { it.bytes }.coerceAtLeast(1)
        T("${formatBytes(state.appTraffic.sumOf { it.bytes })} across ${state.appTraffic.size} apps (Wi-Fi + mobile)", 13.sp, Ghost.Mute)
        state.appTraffic.forEach { row ->
            Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(row.label, 14.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f), maxLines = 1)
                    T(formatBytes(row.bytes), 13.sp, Ghost.Mute)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x1FFFFFFF))) {
                    Box(Modifier.fillMaxWidth((row.bytes.toFloat() / top).coerceIn(0.02f, 1f)).height(5.dp).background(Ghost.mintViolet))
                }
            }
        }
    }
}

fun hhmm(minutes: Int): String = String.format(Locale.UK, "%02d:%02d", (minutes / 60) % 24, minutes % 60)

fun dnsLabel(state: UiState): String = when (state.dnsMode) {
    "cloudflare" -> "Cloudflare"
    "quad9" -> "Quad9"
    "google" -> "Google"
    "custom" -> state.customDns.ifBlank { "Custom" }
    else -> if (state.familyFilter) "GhostDNS · Family" else "GhostDNS"
}

private fun monthName(key: String): String {
    val month = key.takeLast(2).toIntOrNull() ?: return key
    return listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec").getOrElse(month - 1) { key }
}

// ---------------------------------------------------------------- Invite

private fun expiresIn(expiresAt: Double?): String {
    if (expiresAt == null) return "No expiry"
    val left = expiresAt - System.currentTimeMillis() / 1000.0
    if (left <= 0) return "Expired"
    val days = (left / 86400).toInt()
    return if (days >= 1) "Expires in $days day${if (days == 1) "" else "s"}" else "Expires in ${((left / 3600).toInt()).coerceAtLeast(1)} h"
}

@Composable
fun InviteScreen(state: UiState, actions: GhostActions, onAdmin: () -> Unit) {
    val layout = LocalLayout.current
    val isAdmin = state.deviceAdmin || state.adminUnlocked
    AppHeader()
    Title("Invite friends", if (isAdmin) "One tap and they're in." else "A private tunnel for you and a few friends.")
    if (isAdmin) {
        var label by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxWidth().glass(22.dp, strong = true).padding(18.dp)) {
            T("New one-time invite", 17.sp, Ghost.Cream, FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            T("Works once, then stops. Expires in 7 days. When they open the link, GhostVPN installs, joins and connects.", 13.sp, Ghost.Mute)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = label, onValueChange = { label = it.take(20) }, singleLine = true,
                placeholder = { T("Who is it for? (for example Sam)", 14.sp, Ghost.Faint) },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ghost.Cream, unfocusedTextColor = Ghost.Cream, focusedBorderColor = Ghost.Mint, unfocusedBorderColor = Color(0x33FFFFFF), cursorColor = Ghost.Mint),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            SmallButton(if (state.inviteBusy) "Making invite…" else "Create invite link", Modifier.fillMaxWidth(), primary = true, enabled = !state.inviteBusy) { actions.createInvite(label.trim()) }
            state.inviteError?.let {
                Spacer(Modifier.height(8.dp))
                T(it, 13.sp, Ghost.Warn)
            }
        }
        AnimatedVisibility(
            visible = state.newInvite != null,
            enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 6 } + scaleIn(tween(320), initialScale = 0.96f),
            exit = fadeOut(tween(160)),
        ) {
            val invite = state.newInvite
            if (invite != null) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp).glass(22.dp).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val qr = remember(invite.url) { qrBitmap(invite.url, 600).asImageBitmap() }
                    T("Invite for ${invite.label}", 16.sp, Ghost.Cream, FontWeight.SemiBold)
                    T("Single use · ${expiresIn(invite.expiresAt).lowercase()}", 13.sp, Ghost.Mint)
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.size(if (layout.wide) 240.dp else 200.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(10.dp)) {
                        Image(qr, contentDescription = "QR code for this invite", modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().glass(12.dp).padding(12.dp)) { T(invite.url.removePrefix("https://"), 13.sp, Ghost.Mute, maxLines = 1) }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SmallButton("Copy", Modifier.weight(1f)) { actions.copyText("GhostVPN invite", invite.message) }
                        SmallButton("Share", Modifier.weight(1f), primary = true) { actions.shareText(invite.message) }
                    }
                    Spacer(Modifier.height(8.dp))
                    SmallButton("Done", Modifier.fillMaxWidth()) { actions.clearNewInvite() }
                }
            }
        }
        if (state.invites.isNotEmpty()) {
            SectionLabel("Waiting to be used")
            state.invites.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(16.dp).padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        T(item.label, 15.sp, Ghost.Cream, FontWeight.Medium, maxLines = 1)
                        T("${expiresIn(item.expiresAt)} · ${item.prefix}…", 12.sp, Ghost.Mute, maxLines = 1)
                    }
                    SmallButton("Revoke") { actions.revokeInvite(item.prefix) }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        NavRow("Share the app download link", "", onClick = { actions.shareLink() })
    } else {
        val qr = remember { qrBitmap(DOWNLOAD_LINK, 600).asImageBitmap() }
        Column(Modifier.fillMaxWidth().glass(22.dp).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(if (layout.wide) 260.dp else 220.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(10.dp)) {
                Image(qr, contentDescription = "QR code for the GhostVPN download page", modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().glass(12.dp).padding(12.dp)) { T(DOWNLOAD_LINK.removePrefix("https://"), 13.sp, Ghost.Mute, maxLines = 1) }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallButton("Copy link", Modifier.weight(1f)) { actions.copyLink() }
                SmallButton("Share", Modifier.weight(1f), primary = true) { actions.shareLink() }
            }
        }
        Spacer(Modifier.height(8.dp))
        T("This shares the download page. To bring in a friend, ask an admin for a one-time invite link.", 13.sp, Ghost.Faint, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Ghost.Mint))
        Spacer(Modifier.width(8.dp))
        val n = state.online
        T(if (n == null) "Friends online: —" else if (n == 1) "1 device online" else "$n devices online", 15.sp, Ghost.Mute)
    }
    Spacer(Modifier.height(14.dp))
    NavRow("Manage friends", if (state.adminUnlocked) "Admin" else "Locked", onClick = onAdmin)
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(state: UiState, actions: GhostActions, onAdmin: () -> Unit, open: (Sheet) -> Unit) {
    AppHeader()
    Title("Settings", "Protection that starts itself")
    Adaptive2(
        {
            NavRow("Your profile", state.myName.ifBlank { "Set a name" }, leading = { Avatar(state.myAvatar, 32.dp) }) { open(Sheet.Profile) }
            NavRow("Location", "London · ${state.servers.firstOrNull()?.pingMs?.let { "$it ms" } ?: "—"}", leading = { UkFlag(28.dp) }) { open(Sheet.Servers) }
            SectionLabel("Reaper colour")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostTheme.entries.forEach { theme ->
                    val on = state.theme == theme.id
                    Column(
                        Modifier.weight(1f).glass(16.dp, strong = on)
                            .then(if (on) Modifier.border(1.5.dp, theme.accent, RoundedCornerShape(16.dp)) else Modifier)
                            .pressable(role = Role.RadioButton) { actions.setTheme(theme.id) }
                            .semantics { contentDescription = "${theme.label} theme" + if (on) ", selected" else "" }
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Brush.linearGradient(listOf(theme.accent, theme.second))))
                        Spacer(Modifier.height(6.dp))
                        T(theme.label, 14.sp, if (on) theme.accent else Ghost.Mute, FontWeight.Medium)
                    }
                }
            }
            SectionLabel("Connection")
            Toggle("Auto-connect", "Connect as soon as you open the app.", state.autoConnect, actions.setAutoConnect)
            Toggle("Public Wi-Fi", "Auto-connect when you join a Wi-Fi network.", state.publicWifi, actions.setPublicWifi)
            Toggle("Reconnect alerts", "Tell me when the tunnel drops and when it's back.", state.dropAlerts, actions.setDropAlerts)
            Toggle("Gaming mode", "Smaller packets for steadier game ping.", state.gamingMode, actions.setGamingMode)
            Toggle("Speed boost", "Tunes packet size for your network (now ${state.mtu}). Endpoint is a direct IP.", state.speedBoost, actions.setSpeedBoost)
            Toggle("Gaming ping overlay", "A small floating ping meter over your games. Long-press it to close.", state.overlay, actions.setOverlay)
            NavRow("Schedule", if (state.scheduleOn) "On ${hhmm(state.scheduleStart)} – off ${hhmm(state.scheduleEnd)}" else "Off") { open(Sheet.Schedule) }
            NavRow("Split tunnelling", if (state.excludedApps.isEmpty()) "All apps protected" else "${state.excludedApps.size} skip the VPN") { open(Sheet.Apps) }
        },
        {
            SectionLabel("Protection")
            Toggle("Kill switch", "Block all traffic if the connection drops.", state.killSwitch, actions.setKillSwitch)
            Toggle("Ghost Mode", "Ad blocking, leak check and kill switch together.", state.ghostMode, actions.setGhostMode)
            Toggle("Block ads and trackers", "Keep ads and trackers on the doorstep.", state.adBlock, actions.setAdBlock)
            NavRow("DNS & family filters", dnsLabel(state)) { open(Sheet.Dns) }
            Toggle("Start on boot", "Open GhostVPN when this device starts.", state.startOnBoot, actions.setStartOnBoot)
            Toggle("App lock", "Fingerprint, face or PIN before Settings and Admin.", state.appLock, actions.setAppLock)
            SectionLabel("Data")
            Toggle("Data alerts", "Notify me at ${state.dataAlertGb} GB a month.", state.dataAlerts, actions.setDataAlerts)
            if (state.dataAlerts) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 25, 50, 100).forEach { gb ->
                        Box(Modifier.clip(RoundedCornerShape(50)).pressable { actions.setDataAlertGb(gb) }) { Chip("$gb GB", state.dataAlertGb == gb) }
                    }
                }
            }
            SectionLabel("App")
            NavRow("Achievements", "${state.achievements.size} of ${family.ghost.vpn.data.Achievements.all.size}") { open(Sheet.Achievements) }
            NavRow("Backup & restore", "Save or load settings") { open(Sheet.Backup) }
            UpdateCard(state, actions)
            NavRow("Admin", if (state.deviceAdmin) "This device is an admin" else if (state.adminUnlocked) "Unlocked" else "Locked", leading = { Crown(Ghost.Mint, state.adminUnlocked) }, onClick = onAdmin)
        },
    )
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().glass(16.dp).padding(16.dp)) {
        T(if (state.connected && state.ipHidden != false) "IP Hidden" else "IP Visible", 15.sp, Ghost.Cream, FontWeight.Medium, Modifier.weight(1f))
        T("GhostVPN ${state.version}", 14.sp, Ghost.Mute)
    }
}

@Composable
private fun UpdateCard(state: UiState, actions: GhostActions) {
    val u = state.update
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(16.dp).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Updates", 16.sp, Ghost.Cream, FontWeight.Medium)
                T(
                    when {
                        u.checking -> "Checking GitHub…"
                        u.progress != null && u.progress < 1f -> "Downloading ${(u.progress * 100).toInt()}%"
                        u.progress == 1f -> "Opening the installer…"
                        u.latest != null -> "Version ${u.latest.version} is ready"
                        u.upToDate -> "You're on the latest (${state.version})"
                        u.error != null -> u.error
                        else -> "Version ${state.version}"
                    },
                    13.sp, if (u.error != null) Ghost.Warn else Ghost.Mute,
                )
            }
            if (u.latest != null && u.progress == null) {
                SmallButton("Update", primary = true) { actions.downloadUpdate() }
            } else {
                SmallButton("Check", enabled = !u.checking && u.progress == null) { actions.checkUpdate() }
            }
        }
        if (u.progress != null) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x1FFFFFFF))) {
                Box(Modifier.fillMaxWidth(u.progress).height(6.dp).background(Ghost.mintViolet))
            }
        }
    }
}

// ---------------------------------------------------------------- Admin

@Composable
fun AdminScreen(state: UiState, actions: GhostActions, open: (Sheet) -> Unit) {
    val layout = LocalLayout.current
    var token by rememberSaveable { mutableStateOf("") }
    AppHeader()
    Title("Admin", "Your private network")
    if (!state.adminUnlocked) {
        Column(Modifier.fillMaxWidth().glass(18.dp).padding(16.dp)) {
            T("Your own devices unlock this automatically once you're promoted. Otherwise, paste the admin token from the server's credentials file.", 14.sp, Ghost.Mute)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = token, onValueChange = { token = it }, singleLine = true,
                placeholder = { T("Admin token", 14.sp, Ghost.Faint) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ghost.Cream, unfocusedTextColor = Ghost.Cream, focusedBorderColor = Ghost.Mint, unfocusedBorderColor = Color(0x33FFFFFF), cursorColor = Ghost.Mint),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            SmallButton("Unlock", primary = true, enabled = token.trim().length >= 8) { actions.unlockAdmin(token) }
        }
        return
    }
    val online = state.peers.count { it.online }
    val total = state.peers.sumOf { it.bytes }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val (amount, unit) = bytesPair(total)
        Pill("$online", "online", Modifier.weight(1f))
        Pill("$amount $unit", "total", Modifier.weight(1.2f))
        Pill("London", "", Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    if (state.deviceAdmin) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(14.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, null, tint = Ghost.Mint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            T("Unlocked by this device's key. No token needed.", 13.sp, Ghost.Mute)
        }
    }
    val live = state.peers.filter { it.online }
    if (live.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(18.dp).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Ghost.Mint))
                Spacer(Modifier.width(8.dp))
                T("Online now", 15.sp, Ghost.Cream, FontWeight.Medium)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                live.forEach { peer ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Ghost.Mint.copy(alpha = 0.1f)).border(1.dp, Ghost.Mint.copy(alpha = 0.3f), RoundedCornerShape(50))
                            .pressable { open(Sheet.EditPeer(peer.clientId)) }.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(peer.avatar, 28.dp)
                        Spacer(Modifier.width(6.dp))
                        T(peer.title, 13.sp, Ghost.Cream, FontWeight.Medium, maxLines = 1)
                        if (peer.address.isNotBlank()) T("  ${peer.address}", 11.sp, Ghost.Faint, maxLines = 1)
                    }
                }
            }
        }
    }
    SectionLabel("All devices")
    Column(Modifier.fillMaxWidth().glass(18.dp).padding(vertical = 4.dp)) {
        if (state.peers.isEmpty()) T(state.adminError ?: if (state.adminBusy) "Loading…" else "No devices yet.", 14.sp, Ghost.Mute, modifier = Modifier.padding(16.dp))
        state.peers.forEachIndexed { index, peer ->
            if (index > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Color(0x12FFFFFF)))
            Column(Modifier.fillMaxWidth().pressable(role = Role.Button) { open(Sheet.EditPeer(peer.clientId)) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(peer.avatar, 38.dp, ring = peer.online)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(peer.title, 16.sp, Ghost.Cream, FontWeight.Medium, maxLines = 1)
                            if (peer.admin) { Spacer(Modifier.width(6.dp)); Crown(Ghost.Mint, true) }
                        }
                        val role = when { peer.you -> "You"; peer.admin -> "Admin"; else -> "Friend" }
                        val status = when { peer.banned -> "Banned"; peer.paused -> "Paused"; peer.capped -> "Capped"; peer.blocked -> "Blocked"; peer.online -> "Connected"; else -> "Offline" }
                        val tint = when { peer.banned || peer.paused || peer.capped -> Ghost.Warn; peer.online -> Ghost.Mint; else -> Ghost.Mute }
                        T("$role · ${formatBytes(peer.monthBytes)} this month · $status", 13.sp, tint, maxLines = 1)
                    }
                    if (!peer.you && layout.wide) {
                        SmallButton(if (peer.paused) "Resume" else "Disconnect") { actions.peerAction(peer.clientId, if (peer.paused) "resume" else "disconnect") }
                        Spacer(Modifier.width(6.dp))
                        SmallButton(if (peer.banned) "Unban" else "Ban") { actions.peerAction(peer.clientId, if (peer.banned) "unban" else "ban") }
                    }
                }
                if (peer.capGb > 0) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x1FFFFFFF))) {
                        Box(Modifier.fillMaxWidth((peer.monthBytes / (peer.capGb * 1e9)).toFloat().coerceIn(0f, 1f)).height(4.dp).background(if (peer.capped) Brush.horizontalGradient(listOf(Ghost.Warn, Ghost.Warn)) else Ghost.mintViolet))
                    }
                    T("Cap ${peer.capGb.toInt()} GB a month", 11.sp, Ghost.Faint)
                }
            }
        }
    }
    if (state.adminError != null && state.peers.isNotEmpty()) T(state.adminError, 13.sp, Ghost.Warn, modifier = Modifier.padding(8.dp))
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SmallButton("Invite friends", Modifier.weight(1f), primary = true) { actions.shareLink() }
        SmallButton("Refresh", Modifier.weight(1f)) { actions.refreshPeers() }
    }
    Spacer(Modifier.height(10.dp))
    T("Tap a device to rename it, set a monthly data cap, disconnect or ban it, or make it an admin. Disconnect and ban are reversible.", 13.sp, Ghost.Faint)
    if (!state.deviceAdmin) {
        Spacer(Modifier.height(12.dp))
        T("Lock admin", 14.sp, Ghost.Mute, modifier = Modifier.pressable { actions.lockAdmin() }.padding(4.dp))
    }
}

@Composable
private fun Pill(value: String, label: String, modifier: Modifier) {
    Row(modifier.glass(16.dp).padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
        T(value, 18.sp, Ghost.Cream, FontWeight.SemiBold, maxLines = 1)
        if (label.isNotBlank()) T(" $label", 13.sp, Ghost.Mute, modifier = Modifier.padding(bottom = 2.dp), maxLines = 1)
    }
}
