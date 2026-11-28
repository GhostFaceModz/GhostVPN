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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import family.ghost.vpn.ui.GhostActions
import family.ghost.vpn.ui.GhostScaffold
import family.ghost.vpn.ui.Peer
import family.ghost.vpn.ui.Phase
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

/**
 * Renders the real Compose screens to PNG on a normal phone (412 x 915 dp).
 * Run: GHOSTVPN_SHOTS=/path/to/dir ./gradlew testDebugUnitTest --tests '*ScreenshotTest*'
 * Numbers come from the sample state below, not a live tunnel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class ScreenshotTest {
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
        peers = listOf(
            Peer("2", "Zane", 1_420_000_000, online = true, blocked = false),
            Peer("4", "Maya's phone", 312_000_000, online = true, blocked = false),
            Peer("5", "Luis laptop", 128_000_000, online = true, blocked = false),
        ),
    )

    private fun shot(name: String, state: UiState, tab: Tab) {
        assumeTrue(out.isNotBlank())
        compose.setContent { GhostScaffold(state, tab, {}, GhostActions(), reducedMotion = true) }
        compose.onRoot().captureRoboImage(File(out, "$name.png").path)
    }

    @Test fun homeConnected() = shot("android-home-connected", connected, Tab.Home)

    @Test fun homeStandby() = shot(
        "android-home-standby",
        connected.copy(phase = Phase.Idle, pingMs = null, downBps = 0, upBps = 0, connectedAt = 0, rx = 0, tx = 0, ipHidden = null, dnsHidden = null, history = emptyList()),
        Tab.Home,
    )

    @Test fun stats() = shot("android-stats", connected, Tab.Stats)

    @Test fun invite() = shot("android-invite", connected, Tab.Invite)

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
        compose.onRoot().captureRoboImage(File(out, "android-widget.png").path)
    }

    /** Frame sequences for the connect and disconnect animations, at 30 fps. */
    @Test
    fun animationFrames() {
        assumeTrue(out.isNotBlank())
        val idle = connected.copy(phase = Phase.Idle, pingMs = null, downBps = 0, connectedAt = 0, rx = 0, tx = 0, history = emptyList(), ipHidden = null, dnsHidden = null)
        var state by mutableStateOf(idle)
        compose.mainClock.autoAdvance = false
        compose.setContent { GhostScaffold(state, Tab.Home, {}, GhostActions(), reducedMotion = false) }
        val connectDir = File(out, "frames-connect").apply { mkdirs() }
        val disconnectDir = File(out, "frames-disconnect").apply { mkdirs() }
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
