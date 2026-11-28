package family.ghost.vpn.tools

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import family.ghost.vpn.data.ProfileStore
import family.ghost.vpn.overlay.PingOverlayService

data class GameApp(val packageName: String, val label: String)

object GameBoost {
    fun games(context: Context): List<GameApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launch = try { pm.queryIntentActivities(intent, 0) } catch (_: Exception) { emptyList() }
        return launch.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val app = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { return@mapNotNull null }
            val isGame = if (Build.VERSION.SDK_INT >= 26) app.category == ApplicationInfo.CATEGORY_GAME || (app.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            else (app.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            if (!isGame && !looksLikeGame(pkg, ri.loadLabel(pm).toString())) return@mapNotNull null
            GameApp(pkg, ri.loadLabel(pm).toString())
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    fun start(context: Context, packageName: String, wantOverlay: Boolean): String? {
        val store = ProfileStore(context)
        store.gamingMode = true
        if (wantOverlay && Settings.canDrawOverlays(context)) {
            try { PingOverlayService.start(context) } catch (_: Exception) {}
            store.overlay = true
            store.overlayUsed = true
        }
        requestDnd(context, true)
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return "Couldn't open that app."
        context.startActivity(launch)
        return null
    }

    fun stop(context: Context, restoreOverlay: Boolean, restoreGaming: Boolean) {
        requestDnd(context, false)
        if (!restoreOverlay) try { PingOverlayService.stop(context) } catch (_: Exception) {}
        val store = ProfileStore(context)
        if (!restoreGaming) store.gamingMode = false
        if (!restoreOverlay) store.overlay = false
    }

    fun dndAccess(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < 23 || nm.isNotificationPolicyAccessGranted
    }

    fun dndSettings(): Intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)

    private fun requestDnd(context: Context, on: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 23 && !nm.isNotificationPolicyAccessGranted) return
        try {
            if (on) {
                if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                }
            } else if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        } catch (_: Exception) {}
    }

    private fun looksLikeGame(pkg: String, label: String): Boolean {
        val n = "$pkg $label".lowercase()
        return listOf("game", "play", "unity", "roblox", "fortnite", "minecraft", "steam", "epic", "pubg", "genshin", "amongus", "callofduty").any { it in n }
    }
}
