package family.ghost.vpn.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wireguard.android.backend.GoBackend

@Composable
fun GhostVpnApp(viewModel: GhostViewModel, toggleRequest: Int = 0) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.connect()
    }

    fun connect() {
        val prepare = GoBackend.VpnService.prepare(context)
        if (prepare != null) vpnLauncher.launch(prepare) else viewModel.connect()
    }

    fun toggle() {
        when {
            state.enrolling || state.phase == Phase.Connecting || state.phase == Phase.Disconnecting -> Unit
            !state.hasProfile -> viewModel.retrySetup { connect() }
            state.connected -> viewModel.disconnect()
            else -> connect()
        }
    }

    LaunchedEffect(Unit) { viewModel.autoSetup { connect() } }
    LaunchedEffect(toggleRequest) {
        if (toggleRequest == 0) return@LaunchedEffect
        // Let auto-setup start first, then act on the latest state.
        kotlinx.coroutines.delay(700)
        val now = viewModel.state.value
        when {
            now.connected -> viewModel.disconnect()
            now.phase == Phase.Idle || now.phase == Phase.Error -> if (now.hasProfile) connect() else viewModel.retrySetup { connect() }
        }
    }
    LaunchedEffect(tab) { if (tab == Tab.Admin) viewModel.refreshPeers() }

    fun share() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
            Intent.EXTRA_TEXT,
            "Join my GhostVPN. Install the app from $DOWNLOAD_LINK and open it. It connects by itself.",
        )
        context.startActivity(Intent.createChooser(send, "Invite a friend"))
    }

    val actions = GhostActions(
        toggle = ::toggle,
        leakCheck = viewModel::runLeakCheck,
        speedTest = viewModel::runSpeedTest,
        copyLink = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("GhostVPN", DOWNLOAD_LINK))
            Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
        },
        shareLink = ::share,
        setAutoConnect = viewModel::setAutoConnect,
        setPublicWifi = viewModel::setPublicWifi,
        setKillSwitch = viewModel::setKillSwitch,
        setGhostMode = viewModel::setGhostMode,
        setAdBlock = viewModel::setAdBlock,
        setStartOnBoot = viewModel::setStartOnBoot,
        setDataAlerts = viewModel::setDataAlerts,
        setGamingMode = viewModel::setGamingMode,
        unlockAdmin = viewModel::unlockAdmin,
        lockAdmin = viewModel::lockAdmin,
        refreshPeers = viewModel::refreshPeers,
        kick = viewModel::kick,
    )

    GhostScaffold(state, tab, { tab = it }, actions)

    val prompt = when {
        state.askKillSwitch -> "Android calls the kill switch Always-on VPN. Turn it on for GhostVPN, then turn on Block connections without VPN."
        state.askBoot -> "Start on boot sticks when GhostVPN is the always-on VPN. Turn that on in system settings."
        state.message != null -> state.message
        else -> null
    }
    if (prompt != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPrompts,
            containerColor = Ghost.Night,
            titleContentColor = Ghost.Cream,
            textContentColor = Ghost.Mute,
            title = { T("A quick step", 20.sp, Ghost.Cream) },
            text = { T(prompt!!, 15.sp, Ghost.Mute) },
            confirmButton = {
                if (state.askKillSwitch || state.askBoot) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                        viewModel.dismissPrompts()
                    }) { T("Open VPN settings", 15.sp, Ghost.Mint) }
                } else {
                    TextButton(onClick = viewModel::dismissPrompts) { T("OK", 15.sp, Ghost.Mint) }
                }
            },
            dismissButton = {
                if (state.askKillSwitch || state.askBoot) {
                    TextButton(onClick = viewModel::dismissPrompts) { T("Not now", 15.sp, Ghost.Mute) }
                }
            },
        )
    }
}
