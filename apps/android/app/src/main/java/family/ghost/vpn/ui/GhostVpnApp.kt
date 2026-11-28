package family.ghost.vpn.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.Manifest
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import family.ghost.vpn.data.Updater
import family.ghost.vpn.tools.GameBoost
import family.ghost.vpn.tools.LinkCheck
import family.ghost.vpn.tools.Risk
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var pendingApk by rememberSaveable { mutableStateOf<String?>(null) }

    // App lock: fingerprint/face or the phone's PIN before Settings and Admin, once per app session.
    fun openTab(next: Tab) {
        val guarded = next == Tab.Settings || next == Tab.Admin
        if (!guarded || !state.appLock || unlocked) { tab = next; return }
        val activity = context as? FragmentActivity
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (activity == null || BiometricManager.from(context).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            Toast.makeText(context, "Set a screen lock on this phone to use App lock.", Toast.LENGTH_LONG).show()
            tab = next
            return
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(context), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked = true; tab = next }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle("Unlock GhostVPN").setSubtitle("Settings and Admin are locked")
                .setAllowedAuthenticators(authenticators).build(),
        )
    }

    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // One-tap updates: once the APK is downloaded, hand it to the system installer.
    fun install(path: String) {
        try { context.startActivity(Updater.installIntent(context, File(path))) } catch (_: Exception) {
            Toast.makeText(context, "Couldn't open the installer.", Toast.LENGTH_LONG).show()
        }
    }
    val unknownSources = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val path = pendingApk
        pendingApk = null
        if (path != null && context.packageManager.canRequestPackageInstalls()) install(path)
        else if (path != null) Toast.makeText(context, "Allow GhostVPN to install updates, then tap Update again.", Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(state.installFile) {
        val path = state.installFile ?: return@LaunchedEffect
        viewModel.installIntent()
        if (!context.packageManager.canRequestPackageInstalls()) {
            pendingApk = path
            unknownSources.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        } else {
            install(path)
        }
    }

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
    // A friend's invite just redeemed: connect straight away.
    LaunchedEffect(state.joinedTick) { if (state.joinedTick > 0) connect() }
    // First open after tapping an invite page: the page copied the invite, so pick it up.
    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    var clipboardTried by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(windowFocused, state.hasProfile) {
        if (!windowFocused || state.hasProfile || clipboardTried) return@LaunchedEffect
        kotlinx.coroutines.delay(400)
        clipboardTried = true
        val text = try {
            context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (family.ghost.vpn.util.looksLikeInvite(text)) viewModel.importClipboard(text)
    }
    LaunchedEffect(state.hasProfile, state.deviceAdmin, state.adminUnlocked) { if (state.deviceAdmin || state.adminUnlocked) viewModel.loadInvites() }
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
    LaunchedEffect(tab) {
        if (tab == Tab.Admin) viewModel.refreshPeers()
        if (tab == Tab.Stats) viewModel.loadTraffic()
    }
    LaunchedEffect(state.toast) {
        val text = state.toast ?: return@LaunchedEffect
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        viewModel.toastShown()
    }

    // Gaming ping overlay: Android asks the user once for "Display over other apps".
    val overlayLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) viewModel.setOverlay(true)
        else Toast.makeText(context, "Allow \"Display over other apps\" for the ping overlay.", Toast.LENGTH_LONG).show()
    }
    fun setOverlay(on: Boolean) {
        if (on && !Settings.canDrawOverlays(context)) {
            overlayLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
        } else {
            viewModel.setOverlay(on)
        }
    }
    val usageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.loadTraffic() }

    // Backup and restore through the system file picker.
    var backupWithKey by rememberSaveable { mutableStateOf(false) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(viewModel.exportBackup(backupWithKey).toByteArray()) }
                Toast.makeText(context, "Backup saved", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(context, "Couldn't save the backup.", Toast.LENGTH_LONG).show()
            }
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } } catch (_: Exception) { null }
            if (text != null && text.length < 2_000_000) viewModel.importBackup(text)
            else Toast.makeText(context, "Couldn't read that file.", Toast.LENGTH_LONG).show()
        }
    }

    fun openUrl(url: String) {
        if (url !in GHOST_APP_URLS) return
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {
            Toast.makeText(context, "No browser found.", Toast.LENGTH_SHORT).show()
        }
    }
    val wifiPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.scanWifi() }
    val dndLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.refreshDnd() }
    var pendingSheet by rememberSaveable { mutableStateOf<String?>(null) }
    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents
        if (text.isNullOrBlank()) return@rememberLauncherForActivityResult
        viewModel.checkLink(text)
        pendingSheet = "qr"
        Toast.makeText(context, "Checking the scanned link…", Toast.LENGTH_SHORT).show()
    }
    fun openChecked(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            Toast.makeText(context, "Only web links can be opened.", Toast.LENGTH_SHORT).show()
            return
        }
        val verdict = viewModel.state.value.linkVerdict
        if (verdict != null && verdict.url == url && verdict.risk == Risk.Danger) {
            Toast.makeText(context, "That link looks unsafe, so it wasn't opened.", Toast.LENGTH_LONG).show()
            return
        }
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {
            Toast.makeText(context, "No browser found.", Toast.LENGTH_SHORT).show()
        }
    }


    fun share() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
            Intent.EXTRA_TEXT,
            "Join my GhostVPN. Install the app from $DOWNLOAD_LINK and open it. It connects by itself.",
        )
        context.startActivity(Intent.createChooser(send, "Invite a friend"))
        viewModel.noteInvite()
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
        setDataAlertGb = viewModel::setDataAlertGb,
        setGamingMode = viewModel::setGamingMode,
        setDropAlerts = viewModel::setDropAlerts,
        setAppLock = { on -> if (on) unlocked = true; viewModel.setAppLock(on) },
        setTheme = viewModel::setTheme,
        unlockAdmin = viewModel::unlockAdmin,
        lockAdmin = viewModel::lockAdmin,
        refreshPeers = viewModel::refreshPeers,
        kick = viewModel::kick,
        editPeer = viewModel::editPeer,
        saveProfile = viewModel::saveProfile,
        pingServers = viewModel::pingServers,
        selectServer = viewModel::selectServer,
        loadApps = viewModel::loadApps,
        setExcluded = viewModel::setExcluded,
        applySplitTunnel = viewModel::applySplitTunnel,
        checkUpdate = viewModel::checkUpdate,
        downloadUpdate = viewModel::downloadUpdate,
        finishTour = viewModel::finishTour,
        peerAction = viewModel::peerAction,
        setDns = viewModel::setDns,
        setFilters = viewModel::setFilters,
        setSpeedBoost = viewModel::setSpeedBoost,
        setSchedule = viewModel::setSchedule,
        setOverlay = ::setOverlay,
        loadTraffic = viewModel::loadTraffic,
        openUsageAccess = {
            try { usageLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } catch (_: Exception) {
                Toast.makeText(context, "Open Settings > Apps > Special access > Usage access.", Toast.LENGTH_LONG).show()
            }
        },
        openUrl = ::openUrl,
        exportBackup = { withKey ->
            backupWithKey = withKey
            saveLauncher.launch("GhostVPN-backup-${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.UK).format(java.util.Date())}.json")
        },
        importBackup = { openLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        scanQr = {
            val opts = ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Point at a QR code").setBeepEnabled(false).setOrientationLocked(false)
            qrLauncher.launch(opts)
        },
        checkLink = viewModel::checkLink,
        openCheckedUrl = ::openChecked,
        scanWifi = viewModel::scanWifi,
        askWifiPermission = {
            wifiPermission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.NEARBY_WIFI_DEVICES))
        },
        loadPerms = viewModel::loadPerms,
        checkPassword = viewModel::checkPassword,
        checkEmail = viewModel::checkEmail,
        loadGames = viewModel::loadGames,
        createInvite = viewModel::createInvite,
        loadInvites = viewModel::loadInvites,
        revokeInvite = viewModel::revokeInvite,
        clearNewInvite = viewModel::clearNewInvite,
        shareText = { text ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(send, "Send invite"))
            viewModel.noteInvite()
        },
        copyText = { label, text ->
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
        },
        joinInvite = viewModel::importText,
        clipboardText = {
            try {
                context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            } catch (_: Exception) {
                ""
            }
        },
        boostGame = viewModel::boostGame,
        stopBoost = viewModel::stopBoost,
        askDndPermission = { try { dndLauncher.launch(GameBoost.dndSettings()) } catch (_: Exception) {} },
    )

    var requestSheet by remember { mutableStateOf<Sheet?>(null) }
    LaunchedEffect(pendingSheet, state.linkVerdict) {
        if (pendingSheet == "qr" && state.linkVerdict != null) {
            pendingSheet = null
            openTab(Tab.Tools)
            requestSheet = Sheet.QrResult
        }
    }
    GhostScaffold(state, tab, ::openTab, actions, requestSheet = requestSheet)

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
