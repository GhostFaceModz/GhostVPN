package family.ghost.vpn.ui

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.wireguard.android.backend.GoBackend
import family.ghost.vpn.R
import family.ghost.vpn.util.formatBytes

private val Ink = Color(0xFF08090D)
private val Cream = Color(0xFFF6F3EC)
private val Mute = Color(0xFF9B97A6)
private val Faint = Color(0xFF6E6A78)
private val Mint = Color(0xFF9AF7D9)
private val Card = Color(0xFF171A22)
private val Line = Color(0x14F6F3EC)

private enum class Screen { Home, Add, Settings }
private enum class AddMode { Invite, Qr, File }

@Composable
fun GhostVpnApp(viewModel: GhostViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val unfolded = LocalConfiguration.current.screenWidthDp >= 600
    var screen by remember { mutableStateOf(Screen.Home) }
    val outfit = FontFamily(Font(R.font.outfit))

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.connect()
    }
    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::importText)
    }
    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importQr(uri)
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.openInputStream(uri)?.use { stream ->
            viewModel.importText(stream.reader().readText())
        }
    }

    fun connect() {
        val prepare = GoBackend.VpnService.prepare(context)
        if (prepare != null) vpnLauncher.launch(prepare) else viewModel.connect()
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.autoSetup { connect() } }

    fun toggle() {
        when {
            state.enrolling -> Unit
            !state.hasProfile && state.serverReady -> viewModel.retrySetup { connect() }
            !state.hasProfile -> screen = Screen.Add
            state.phase == Phase.Connected -> viewModel.disconnect()
            else -> connect()
        }
    }

    Surface(color = Ink, modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Mint.copy(alpha = 0.16f), Color.Transparent),
                            center = Offset(size.width * 0.5f, 0f),
                            radius = size.width * 0.7f,
                        ),
                    )
                },
        ) {
            if (unfolded) {
                Row(Modifier.fillMaxSize()) {
                    HomePane(
                        state = state,
                        outfit = outfit,
                        onToggle = ::toggle,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    SidePane(
                        state = state,
                        screen = screen,
                        outfit = outfit,
                        onScreen = { screen = it },
                        onKill = viewModel::setKillSwitch,
                        onBoot = viewModel::setStartOnBoot,
                        onInvite = viewModel::importText,
                        onScan = {
                            qrLauncher.launch(
                                ScanOptions()
                                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt("Point at the GhostVPN code")
                                    .setBeepEnabled(false),
                            )
                        },
                        onImage = { imageLauncher.launch(arrayOf("image/*")) },
                        onFile = { fileLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        when (screen) {
                            Screen.Home -> HomePane(
                                state = state,
                                outfit = outfit,
                                onToggle = ::toggle,
                                showChips = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Screen.Add -> AddPane(
                                outfit = outfit,
                                onInvite = viewModel::importText,
                                onScan = {
                                    qrLauncher.launch(
                                        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false),
                                    )
                                },
                                onImage = { imageLauncher.launch(arrayOf("image/*")) },
                                onFile = { fileLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.fillMaxSize(),
                            )
                            Screen.Settings -> SettingsPane(
                                state = state,
                                outfit = outfit,
                                onKill = viewModel::setKillSwitch,
                                onBoot = viewModel::setStartOnBoot,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    BottomNav(screen, outfit) { screen = it }
                }
            }
        }
    }

    val prompt = when {
        state.askKillSwitch -> "Android calls the kill switch Always-on VPN. Turn it on for GhostVPN, then turn on Block connections without VPN."
        state.askBoot -> "Start on boot sticks when GhostVPN is the always-on VPN. Turn that on in system settings."
        state.message != null -> state.message
        else -> null
    }
    if (prompt != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPrompts,
            containerColor = Card,
            titleContentColor = Cream,
            textContentColor = Mute,
            title = { Text("A quick step", fontFamily = outfit, fontWeight = FontWeight.Medium) },
            text = { Text(prompt, fontFamily = outfit) },
            confirmButton = {
                if (state.askKillSwitch || state.askBoot) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                        viewModel.dismissPrompts()
                    }) { Text("Open VPN settings", color = Mint, fontFamily = outfit) }
                } else {
                    TextButton(onClick = viewModel::dismissPrompts) { Text("OK", color = Mint, fontFamily = outfit) }
                }
            },
            dismissButton = {
                if (state.askKillSwitch || state.askBoot) {
                    TextButton(onClick = viewModel::dismissPrompts) { Text("Not now", color = Mute, fontFamily = outfit) }
                }
            },
        )
    }
}

@Composable
private fun HomePane(
    state: UiState,
    outfit: FontFamily,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    showChips: Boolean = false,
) {
    val connected = state.phase == Phase.Connected
    val connecting = state.phase == Phase.Connecting
    Column(
        modifier = modifier.padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("LONDON".takeIf { state.name == "GhostVPN" } ?: state.name.uppercase(), color = Mint, fontFamily = outfit, fontSize = 12.sp, letterSpacing = 2.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                connected -> "You're in"
                state.enrolling -> "Setting up your tunnel"
                state.setupError != null -> "Couldn't set up your tunnel"
                state.hasProfile -> "Ready when you are"
                state.serverReady -> "Almost there"
                else -> "No tunnel yet"
            },
            color = Cream,
            fontFamily = outfit,
            fontWeight = FontWeight.Medium,
            fontSize = 34.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                connected -> "Ads and trackers stay on the doorstep."
                state.enrolling -> "Linking this phone to GhostVPN London. One moment."
                state.setupError != null -> state.setupError.orEmpty()
                state.hasProfile -> "A quiet tunnel for you and a few friends."
                state.serverReady -> "Tap below to link this phone to GhostVPN London."
                else -> "Add one with the invite you were sent."
            },
            color = Mute,
            fontFamily = outfit,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        ConnectOrb(connected = connected, connecting = connecting || state.enrolling, onClick = onToggle)
        Text(
            when {
                state.enrolling -> "Setting up"
                connecting -> "Connecting"
                connected -> "Disconnect"
                state.setupError != null -> "Try again"
                state.hasProfile -> "Connect"
                else -> "Add a tunnel"
            },
            color = Cream,
            fontFamily = outfit,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (showChips) {
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (connected) "Connected" else if (connecting) "Connecting" else "Offline", outfit, connected)
                Chip(if (connected && state.pingMs != null) "${state.pingMs} ms" else "—", outfit, false)
                Chip(if (connected) formatBytes(state.rx + state.tx) else "No traffic yet", outfit, false)
            }
        }
    }
}

@Composable
private fun ConnectOrb(connected: Boolean, connecting: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "press")
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900)),
        label = "ring",
    )
    val glow by rememberInfiniteTransition(label = "glow").animateFloat(
        initialValue = 0.28f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "glow-alpha",
    )
    Box(
        modifier = Modifier
            .size(188.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = if (connecting) spin else 0f
            }
            .clip(CircleShape)
            .border(1.dp, if (connected) Mint.copy(alpha = glow) else Mint.copy(alpha = 0.35f), CircleShape)
            .background(
                if (connected) {
                    Brush.radialGradient(listOf(Color(0xFFF7F4EE), Mint, Color(0xFF1C3F36)))
                } else {
                    Brush.radialGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.02f)))
                },
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (connecting) {
            Box(
                Modifier
                    .size(120.dp)
                    .graphicsLayer { alpha = glow }
                    .background(
                        Brush.radialGradient(listOf(Mint.copy(alpha = 0.85f), Color(0xFF7C6CF0).copy(alpha = 0.25f), Color.Transparent)),
                        CircleShape,
                    ),
            )
        }
        Crossfade(targetState = connected, label = "emblem") { lit ->
            Image(
                painter = painterResource(if (lit) R.drawable.ghost_connected else R.drawable.ghost_disconnected),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(168.dp),
            )
        }
    }
}

@Composable
private fun Chip(text: String, outfit: FontFamily, live: Boolean) {
    Text(
        text,
        color = if (live) Mint else Cream,
        fontFamily = outfit,
        fontSize = 13.sp,
        modifier = Modifier
            .border(1.dp, if (live) Mint.copy(alpha = 0.4f) else Line, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun BottomNav(screen: Screen, outfit: FontFamily, onScreen: (Screen) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Ink)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        NavItem("Tunnel", screen == Screen.Home, outfit) { onScreen(Screen.Home) }
        NavItem("Add", screen == Screen.Add, outfit) { onScreen(Screen.Add) }
        NavItem("Settings", screen == Screen.Settings, outfit) { onScreen(Screen.Settings) }
    }
}

@Composable
private fun NavItem(label: String, active: Boolean, outfit: FontFamily, onClick: () -> Unit) {
    Text(
        label,
        color = if (active) Mint else Mute,
        fontFamily = outfit,
        fontSize = 13.sp,
        modifier = Modifier.clickable(onClick = onClick).padding(8.dp),
    )
}

@Composable
private fun SettingsPane(
    state: UiState,
    outfit: FontFamily,
    onKill: (Boolean) -> Unit,
    onBoot: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text("Settings", color = Cream, fontFamily = outfit, fontWeight = FontWeight.Medium, fontSize = 28.sp)
        Text("Ghost Mode, auto-connect, and the quiet switches.", color = Mute, fontFamily = outfit, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
        SettingRow("Start when I sign in", "Opens the tunnel after you unlock the phone, once Always-on VPN is set.", state.startOnBoot, outfit, onBoot)
        Spacer(Modifier.height(10.dp))
        SettingRow("Kill switch", "If the tunnel drops, block connections that aren't using it.", state.killSwitch, outfit, onKill)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).padding(16.dp)) {
            Image(
                painter = painterResource(R.drawable.ghost_master),
                contentDescription = "GhostVPN",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(96.dp).padding(bottom = 8.dp),
            )
            Text("GhostVPN 1.3", color = Cream, fontFamily = outfit, fontWeight = FontWeight.Medium)
            Text(
                "Under the hood this is the WireGuard protocol. GhostVPN does not invent its own cryptography.",
                color = Mute,
                fontFamily = outfit,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun SettingRow(title: String, body: String, checked: Boolean, outfit: FontFamily, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Cream, fontFamily = outfit, fontWeight = FontWeight.Medium)
            Text(body, color = Mute, fontFamily = outfit, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Mint,
                checkedThumbColor = Color(0xFF10241E),
                uncheckedTrackColor = Color(0xFF2A2E3A),
                uncheckedThumbColor = Cream,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun AddPane(
    outfit: FontFamily,
    onInvite: (String) -> Unit,
    onScan: () -> Unit,
    onImage: () -> Unit,
    onFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by remember { mutableStateOf(AddMode.Invite) }
    var text by remember { mutableStateOf("") }
    Column(modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text("Add a tunnel", color = Cream, fontFamily = outfit, fontWeight = FontWeight.Medium, fontSize = 28.sp)
        Text("Paste the invite you were sent, or bring a config you already have.", color = Mute, fontFamily = outfit, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip("Invite", mode == AddMode.Invite, outfit) { mode = AddMode.Invite }
            ModeChip("QR", mode == AddMode.Qr, outfit) { mode = AddMode.Qr }
            ModeChip("File", mode == AddMode.File, outfit) { mode = AddMode.File }
        }
        Spacer(Modifier.height(14.dp))
        when (mode) {
            AddMode.Invite -> {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("ghostvpn://import?host=…", color = Faint, fontFamily = outfit) },
                    colors = fieldColors(),
                    shape = RoundedCornerShape(16.dp),
                )
                Spacer(Modifier.height(12.dp))
                MintButton("Add this tunnel", outfit, enabled = text.isNotBlank()) { onInvite(text) }
            }
            AddMode.Qr -> {
                MintButton("Scan a QR code", outfit) { onScan() }
                Spacer(Modifier.height(8.dp))
                MintButton("Choose a QR image", outfit) { onImage() }
            }
            AddMode.File -> MintButton("Choose a .conf file", outfit) { onFile() }
        }
        Text(
            "The invite carries a certificate pin, so the app can tell it's your server and not a lookalike.",
            color = Faint,
            fontFamily = outfit,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}

@Composable
private fun SidePane(
    state: UiState,
    screen: Screen,
    outfit: FontFamily,
    onScreen: (Screen) -> Unit,
    onKill: (Boolean) -> Unit,
    onBoot: (Boolean) -> Unit,
    onInvite: (String) -> Unit,
    onScan: () -> Unit,
    onImage: () -> Unit,
    onFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            ModeChip("Tunnel", screen == Screen.Home, outfit) { onScreen(Screen.Home) }
            ModeChip("Add", screen == Screen.Add, outfit) { onScreen(Screen.Add) }
            ModeChip("Settings", screen == Screen.Settings, outfit) { onScreen(Screen.Settings) }
        }
        when (screen) {
            Screen.Home -> Column(Modifier.padding(horizontal = 16.dp)) {
                Text("SESSION", color = Mint, fontFamily = outfit, fontSize = 12.sp, letterSpacing = 2.sp)
                Text(if (state.phase == Phase.Connected) "Tunnel's up" else "Not connected", color = Cream, fontFamily = outfit, fontWeight = FontWeight.Medium, fontSize = 24.sp, modifier = Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Ping", if (state.pingMs != null) "${state.pingMs} ms" else "—", outfit, Modifier.weight(1f))
                    Stat("Down", formatBytes(state.rx), outfit, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Up", formatBytes(state.tx), outfit, Modifier.weight(1f))
                    Stat("DNS", if (state.phase == Phase.Connected) "AdGuard" else "Waiting", outfit, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).padding(14.dp)) {
                    Text(state.name, color = Cream, fontFamily = outfit, fontWeight = FontWeight.Medium)
                    Text(state.endpoint.ifBlank { "No server yet" }, color = Mute, fontFamily = outfit, fontSize = 13.sp)
                }
            }
            Screen.Add -> AddPane(outfit, onInvite, onScan, onImage, onFile, Modifier.fillMaxWidth())
            Screen.Settings -> SettingsPane(state, outfit, onKill, onBoot, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Stat(label: String, value: String, outfit: FontFamily, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Card).padding(14.dp)) {
        Text(label.uppercase(), color = Mute, fontFamily = outfit, fontSize = 11.sp, letterSpacing = 1.sp)
        Text(value, color = Cream, fontFamily = outfit, fontWeight = FontWeight.Medium, fontSize = 20.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ModeChip(label: String, active: Boolean, outfit: FontFamily, onClick: () -> Unit) {
    Text(
        label,
        color = if (active) Cream else Mute,
        fontFamily = outfit,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Color(0xFF1E2230) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun MintButton(label: String, outfit: FontFamily, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF10241E), disabledContainerColor = Mint.copy(alpha = 0.4f)),
    ) {
        Text(label, fontFamily = outfit, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Mint,
    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
    focusedTextColor = Cream,
    unfocusedTextColor = Cream,
    cursorColor = Mint,
    focusedContainerColor = Color(0xFF101218),
    unfocusedContainerColor = Color(0xFF101218),
)
