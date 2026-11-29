package family.ghost.vpn.shots

import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import family.ghost.vpn.data.AppEntry
import family.ghost.vpn.data.ServerEntry
import family.ghost.vpn.ui.Ghost
import family.ghost.vpn.ui.GhostActions
import family.ghost.vpn.ui.GhostTheme
import family.ghost.vpn.ui.ServerView
import family.ghost.vpn.ui.Sheet
import family.ghost.vpn.ui.GhostScaffold
import family.ghost.vpn.ui.Peer
import family.ghost.vpn.ui.Phase
import family.ghost.vpn.tools.EmailVerdict
import family.ghost.vpn.tools.GameApp
import family.ghost.vpn.tools.LinkVerdict
import family.ghost.vpn.tools.PasswordVerdict
import family.ghost.vpn.tools.Risk
import family.ghost.vpn.tools.RiskyApp
import family.ghost.vpn.tools.WifiNetwork
import family.ghost.vpn.ui.Tab
import family.ghost.vpn.ui.UiState
import family.ghost.vpn.widget.GhostWidget
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Normal phone width (412 x 915 dp). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class ScreenshotTest : ShotsBase("phone")

/** Galaxy Z Fold5 unfolded (about 830 x 690 dp). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w830dp-h690dp-xhdpi")
class FoldScreenshotTest : ShotsBase("fold")

/**
 * Renders the real Compose screens to PNG.
 * Run: GHOSTVPN_SHOTS=/path/to/dir ./gradlew testDebugUnitTest --tests '*ScreenshotTest*'
 * Numbers come from the sample state below, not a live tunnel.
 */
abstract class ShotsBase(private val width: String) {
    @get:Rule val compose = createComposeRule()

    private val out = System.getProperty("ghostvpn.shots").orEmpty()

    private val connected = UiState(
        phase = Phase.Connected,
        name = "GhostVPN London",
        hasProfile = true,
        serverReady = true,
        pingMs = 18,
        rx = 1_240_000_000,
        tx = 186_000_000,
        downBps = 10_525_000,
        upBps = 2_700_000,
        history = listOf(12f, 18f, 15f, 30f, 26f, 41f, 38f, 52f, 47f, 60f, 55f, 72f, 64f, 70f, 66f, 81f, 77f, 84f, 79f, 88f, 84f),
        connectedAt = System.currentTimeMillis() - (2 * 3600 + 14 * 60 + 36) * 1000L,
        monthBytes = 1_420_000_000,
        killSwitch = true,
        ghostMode = true,
        startOnBoot = true,
        online = 3,
        blocked = 1284,
        queries = 9_412,
        ipHidden = true,
        dnsHidden = true,
        speedDown = 84.2,
        speedUp = 21.6,
        speedPing = 18,
        adminUnlocked = true,
        deviceAdmin = true,
        myName = "Zane",
        myAvatar = "reaper",
        tourDone = true,
        version = "1.7.1",
        homeLat = 53.48, homeLon = -2.24, homeCity = "Manchester",
        achievements = setOf("first", "gb1", "ads1k", "speed", "night", "style", "boost"),
        speedBoost = true, mtu = 1440, scheduleOn = true, scheduleStart = 22 * 60, scheduleEnd = 7 * 60, overlay = true,
        familyFilter = true, safeSearch = true,
        trafficAccess = true,
        appTraffic = listOf(
            family.ghost.vpn.data.AppTraffic("com.google.android.youtube", "YouTube", 612_000_000),
            family.ghost.vpn.data.AppTraffic("com.netflix.mediaclient", "Netflix", 401_000_000),
            family.ghost.vpn.data.AppTraffic("com.android.chrome", "Chrome", 128_000_000),
            family.ghost.vpn.data.AppTraffic("com.discord", "Discord", 64_000_000),
            family.ghost.vpn.data.AppTraffic("com.spotify.music", "Spotify", 38_000_000),
            family.ghost.vpn.data.AppTraffic("com.whatsapp", "WhatsApp", 12_000_000),
        ),
        linkInput = "http://185.22.4.10/login",
        linkVerdict = LinkVerdict("http://185.22.4.10/login", "185.22.4.10", Risk.Danger, "Don't open this", listOf("The host is a raw IP address, which phishing kits often use.", "A sign-in page served over plain HTTP."), listOf("Heuristics", "OpenPhish")),
        wifiAccess = true,
        wifiCurrent = WifiNetwork("Coffee Shop WiFi", "Open", "Open network — anyone nearby can read your traffic if you're not on the VPN.", true, -47, 2437),
        wifiNearby = listOf(
            WifiNetwork("Coffee Shop WiFi", "Open", "Open network — anyone nearby can read your traffic if you're not on the VPN.", true, -47, 2437),
            WifiNetwork("Coffee-Guest", "WPA2", "Fine for everyday use. Keep GhostVPN on in public places.", false, -60, 5180),
            WifiNetwork("FREE-Airport", "Open", "Open network — anyone nearby can read your traffic if you're not on the VPN.", false, -72, 2412),
        ),
        riskyApps = listOf(
            RiskyApp("com.chatty", "Chatty", listOf("Microphone", "Camera", "Contacts"), false),
            RiskyApp("com.maps", "Maps", listOf("Precise location", "Background location"), false),
            RiskyApp("com.bank", "Bank", listOf("Camera", "Phone identity"), false),
        ),
        passwordVerdict = PasswordVerdict(240_211),
        emailVerdict = EmailVerdict("alex@example.com", listOf("Adobe", "LinkedIn", "Dropbox")),
        games = listOf(GameApp("com.game.one", "Night Circuit"), GameApp("com.game.two", "Orb Runner")),
        dndAccess = true,
        servers = listOf(ServerView(ServerEntry("london", "London", "United Kingdom", "server", 51820, "GB"), pingMs = 18)),
        blockedSeries = listOf(12, 8, 5, 3, 2, 2, 4, 9, 22, 41, 38, 35, 44, 52, 47, 39, 42, 58, 66, 71, 63, 49, 31, 20),
        usageDaily = (1..14).map { String.format("2026-11-%02d", it + 14) to listOf(0L, 220, 410, 180, 960, 1300, 640, 300, 0, 880, 1500, 1100, 720, 1340)[it - 1] * 1_000_000L },
        usageMonthly = listOf("2026-06", "2026-07", "2026-08", "2026-09", "2026-10", "2026-11").zip(listOf(0L, 0L, 0L, 2_100_000_000L, 9_800_000_000L, 11_400_000_000L)),
        adsDaily = (1..14).map { String.format("2026-11-%02d", it + 14) to listOf(0L, 120, 310, 280, 460, 390, 520, 300, 0, 410, 610, 480, 390, 540)[it - 1] },
        excludedApps = setOf("com.netflix.mediaclient"),
        apps = listOf(
            AppEntry("com.android.chrome", "Chrome"), AppEntry("com.netflix.mediaclient", "Netflix"), AppEntry("com.spotify.music", "Spotify"),
            AppEntry("com.whatsapp", "WhatsApp"), AppEntry("com.google.android.youtube", "YouTube"), AppEntry("uk.co.bbc.iplayer", "BBC iPlayer"),
            AppEntry("com.instagram.android", "Instagram"), AppEntry("com.discord", "Discord"),
        ),
        peers = listOf(
            Peer("2", "SM-F946B", 1_420_000_000, online = true, blocked = false, displayName = "Zane", avatar = "reaper", admin = true, monthBytes = 1_420_000_000, you = true),
            Peer("4", "Pixel 8", 312_000_000, online = true, blocked = false, displayName = "Maya", avatar = "cat", capGb = 25.0, monthBytes = 9_100_000_000, address = "10.8.0.3"),
            Peer("5", "DESKTOP-MG0PI17", 128_000_000, online = false, blocked = false, displayName = "Zane PC", avatar = "bolt", admin = true, monthBytes = 3_300_000_000),
            Peer("7", "Galaxy A54", 64_000_000, online = true, blocked = false, displayName = "Luis", avatar = "fox", capGb = 10.0, monthBytes = 10_200_000_000, capped = true, address = "10.8.0.6"),
            Peer("8", "iPad", 9_000_000, online = false, blocked = false, displayName = "Sam", avatar = "moon", monthBytes = 120_000_000, paused = true, address = "10.8.0.7"),
            Peer("9", "Unknown laptop", 0, online = false, blocked = false, displayName = "", avatar = "skull", monthBytes = 0, banned = true, address = "10.8.0.8"),
        ),
    )

    private fun shot(name: String, state: UiState, tab: Tab, sheet: Sheet? = null, theme: GhostTheme = GhostTheme.Violet, scrollTo: String? = null, extraPx: Float = 0f) {
        assumeTrue(out.isNotBlank())
        Ghost.theme = theme
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(family.ghost.vpn.ui.LocalGlobePhase provides 0.55f) {
                GhostScaffold(state.copy(theme = theme.id), tab, {}, GhostActions(), reducedMotion = true, initialSheet = sheet)
            }
        }
        compose.waitForIdle()
        if (scrollTo != null) {
            compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
                .performScrollToNode(androidx.compose.ui.test.hasText(scrollTo, substring = true).or(androidx.compose.ui.test.hasContentDescription(scrollTo, substring = true)))
            compose.waitForIdle()
            if (extraPx > 0f) {
                // Lift the target clear of the floating glass nav.
                compose.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, extraPx) }
                compose.waitForIdle()
            }
        }
        compose.onRoot().captureRoboImage(File(out, "$width-$name.png").path)
        Ghost.theme = GhostTheme.Violet
    }

    @Test fun homeMap() = shot("android-home-map", connected, Tab.Home, scrollTo = "Open GhostGames", extraPx = 20_000f)

    @Test fun dns() = shot("android-dns-filters", connected, Tab.Settings, Sheet.Dns)

    @Test fun schedule() = shot("android-schedule", connected, Tab.Settings, Sheet.Schedule)

    @Test fun backup() = shot("android-backup", connected, Tab.Settings, Sheet.Backup)

    @Test fun achievements() = shot("android-achievements", connected, Tab.Settings, Sheet.Achievements)

    @Test fun statsApps() = shot("android-stats-apps", connected, Tab.Stats, scrollTo = "By app", extraPx = 900f)

    @Test fun settingsMore() = shot("android-settings-more", connected, Tab.Settings, scrollTo = "Backup & restore", extraPx = 20_000f)

    @Test fun adminDevices() = shot("android-admin-devices", connected, Tab.Admin, scrollTo = "Tap a device", extraPx = 20_000f)

    @Test fun peerControls() = shot("android-peer-controls", connected, Tab.Admin, Sheet.EditPeer("8"))

    @Test fun tools() = shot("android-tools", connected, Tab.Tools)

    @Test fun toolsLink() = shot("android-tools-link", connected, Tab.Tools, Sheet.LinkCheck)

    @Test fun toolsWifi() = shot("android-tools-wifi", connected, Tab.Tools, Sheet.Wifi)

    @Test fun toolsPerms() = shot("android-tools-perms", connected, Tab.Tools, Sheet.Perms)

    @Test fun toolsBreach() = shot("android-tools-breach", connected, Tab.Tools, Sheet.Breach)

    @Test fun toolsGames() = shot("android-tools-games", connected, Tab.Tools, Sheet.Games)

    /** The live map: route arc and travelling packet, at 30 fps. */
    @Test
    fun globeFrames() {
        assumeTrue(out.isNotBlank())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            androidx.compose.foundation.layout.Box(Modifier.background(Color(0xFF07080D)).padding(16.dp)) {
                androidx.compose.runtime.CompositionLocalProvider(family.ghost.vpn.ui.LocalLayout provides family.ghost.vpn.ui.Layout(412.dp, 16.dp, false)) {
                    family.ghost.vpn.ui.MapCard(connected, reducedMotion = false)
                }
            }
        }
        val dir = File(out, "$width-frames-globe").apply { mkdirs() }
        repeat(66) { i ->
            compose.mainClock.advanceTimeBy(33)
            compose.onRoot().captureRoboImage(File(dir, String.format("%03d.png", i)).path)
        }
    }

    @Test fun servers() = shot("android-servers", connected, Tab.Home, Sheet.Servers)

    @Test fun splitTunnel() = shot("android-split-tunnel", connected, Tab.Settings, Sheet.Apps)

    @Test fun profile() = shot("android-profile", connected, Tab.Settings, Sheet.Profile)

    @Test fun peerEdit() = shot("android-peer-edit", connected, Tab.Admin, Sheet.EditPeer("4"))

    @Test fun ember() = shot("android-home-ember", connected, Tab.Home, theme = GhostTheme.Ember)

    @Test fun ice() = shot("android-home-ice", connected, Tab.Home, theme = GhostTheme.Ice)

    @Test fun welcome() = shot("android-home-welcome", connected.copy(tourDone = false), Tab.Home)

    @Test fun reconnecting() = shot("android-home-reconnecting", connected.copy(phase = Phase.Idle, reconnecting = true, ipHidden = null), Tab.Home)

    /** The glass dock sliding between tabs, at 30 fps. */
    @Test
    fun navFrames() {
        assumeTrue(out.isNotBlank())
        var tab by mutableStateOf(Tab.Home)
        compose.mainClock.autoAdvance = false
        compose.setContent { GhostScaffold(connected, tab, {}, GhostActions(), reducedMotion = false) }
        val dir = File(out, "$width-frames-nav").apply { mkdirs() }
        var frame = 0
        fun capture(count: Int) {
            repeat(count) {
                compose.mainClock.advanceTimeBy(33)
                compose.onRoot().captureRoboImage(File(dir, String.format("%03d.png", frame++)).path)
            }
        }
        capture(6)
        for (next in listOf(Tab.Stats, Tab.Invite, Tab.Tools, Tab.Admin, Tab.Settings, Tab.Home)) {
            tab = next
            capture(18)
        }
    }

    @Test fun homeConnected() = shot("android-home-connected", connected, Tab.Home)

    @Test fun homeStandby() = shot(
        "android-home-standby",
        connected.copy(phase = Phase.Idle, pingMs = null, downBps = 0, upBps = 0, connectedAt = 0, rx = 0, tx = 0, ipHidden = null, dnsHidden = null, history = emptyList()),
        Tab.Home,
    )

    @Test fun stats() = shot("android-stats", connected, Tab.Stats)

    @Test fun invite() = shot(
        "android-invite",
        connected.copy(
            newInvite = family.ghost.vpn.ui.NewInvite("Sam", "https://ghost.example/i/K7QX-2M9D-HT4P", "ghostvpn://import", "Join my London VPN", System.currentTimeMillis() / 1000.0 + 7 * 86400),
            invites = listOf(
                family.ghost.vpn.ui.PendingInvite("N4PW", "Maya-tablet", System.currentTimeMillis() / 1000.0 + 5 * 86400, 0, 1, false),
                family.ghost.vpn.ui.PendingInvite("R8CD", "Luis", System.currentTimeMillis() / 1000.0 + 2 * 86400, 0, 1, false),
            ),
        ),
        Tab.Invite,
    )

    @Test fun invitePending() = shot(
        "android-invite-pending",
        connected.copy(invites = listOf(
            family.ghost.vpn.ui.PendingInvite("N4PW", "Maya-tablet", System.currentTimeMillis() / 1000.0 + 5 * 86400, 0, 1, false),
            family.ghost.vpn.ui.PendingInvite("R8CD", "Luis", System.currentTimeMillis() / 1000.0 + 2 * 86400, 0, 1, false),
        )),
        Tab.Invite, scrollTo = "Maya-tablet", extraPx = 200f,
    )

    @Test fun inviteCreate() = shot("android-invite-create", connected, Tab.Invite)

    @Test fun inviteFriend() = shot("android-invite-friend", connected.copy(deviceAdmin = false, adminUnlocked = false), Tab.Invite)

    @Test fun join() = shot("android-join", connected.copy(phase = Phase.Idle, hasProfile = false, pingMs = null, downBps = 0, upBps = 0, connectedAt = 0, ipHidden = null, dnsHidden = null, history = emptyList(), setupError = "This version of GhostVPN can't join the server any more. Download the latest GhostVPN from the Releases page, then open it."), Tab.Home)

    @Test fun settings() = shot("android-settings", connected, Tab.Settings)

    @Test fun admin() = shot("android-admin", connected, Tab.Admin)

    @Test
    fun widget() {
        assumeTrue(out.isNotBlank())
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        compose.setContent {
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0D1020), Color(0xFF1B3A3A), Color(0xFF2A1F4A)))),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    modifier = Modifier.size(width = 280.dp, height = 330.dp),
                    factory = { ctx ->
                        val parent = FrameLayout(ctx)
                        val view = GhostWidget.views(context, true, "GhostVPN London", 18, 1_420_000_000, true).apply(ctx, parent)
                        parent.addView(view)
                        parent
                    },
                )
            }
        }
        compose.onRoot().captureRoboImage(File(out, "$width-android-widget.png").path)
    }

    /** Frame sequences for the connect and disconnect animations, at 30 fps. */
    @Test
    fun animationFrames() {
        assumeTrue(out.isNotBlank())
        val idle = connected.copy(phase = Phase.Idle, pingMs = null, downBps = 0, connectedAt = 0, rx = 0, tx = 0, history = emptyList(), ipHidden = null, dnsHidden = null)
        var state by mutableStateOf(idle)
        compose.mainClock.autoAdvance = false
        compose.setContent { GhostScaffold(state, Tab.Home, {}, GhostActions(), reducedMotion = false) }
        val connectDir = File(out, "$width-frames-connect").apply { mkdirs() }
        val disconnectDir = File(out, "$width-frames-disconnect").apply { mkdirs() }
        var frame = 0
        fun capture(dir: File, count: Int) {
            repeat(count) {
                compose.mainClock.advanceTimeBy(33)
                compose.onRoot().captureRoboImage(File(dir, String.format("%03d.png", frame++)).path)
            }
        }
        capture(connectDir, 8)
        state = idle.copy(phase = Phase.Connecting)
        capture(connectDir, 30)
        state = connected
        capture(connectDir, 54)
        frame = 0
        capture(disconnectDir, 8)
        state = connected.copy(phase = Phase.Disconnecting)
        capture(disconnectDir, 10)
        state = idle
        capture(disconnectDir, 36)
    }
}
