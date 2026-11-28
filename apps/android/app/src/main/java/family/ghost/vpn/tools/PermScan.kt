package family.ghost.vpn.tools

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build

data class RiskyApp(
    val packageName: String,
    val label: String,
    val flags: List<String>,
    val system: Boolean,
)

object PermScan {
    private val interesting = listOf(
        "android.permission.READ_SMS" to "Read SMS",
        "android.permission.RECEIVE_SMS" to "Receive SMS",
        "android.permission.SEND_SMS" to "Send SMS",
        "android.permission.READ_CALL_LOG" to "Call log",
        "android.permission.WRITE_CALL_LOG" to "Write call log",
        "android.permission.PROCESS_OUTGOING_CALLS" to "Outgoing calls",
        "android.permission.CALL_PHONE" to "Phone calls",
        "android.permission.RECORD_AUDIO" to "Microphone",
        "android.permission.CAMERA" to "Camera",
        "android.permission.ACCESS_FINE_LOCATION" to "Precise location",
        "android.permission.ACCESS_BACKGROUND_LOCATION" to "Background location",
        "android.permission.READ_CONTACTS" to "Contacts",
        "android.permission.READ_PHONE_STATE" to "Phone identity",
        "android.permission.SYSTEM_ALERT_WINDOW" to "Draw over apps",
        "android.permission.PACKAGE_USAGE_STATS" to "Usage access",
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Accessibility",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "Install apps",
        "android.permission.WRITE_SETTINGS" to "Write settings",
        "android.permission.READ_MEDIA_IMAGES" to "Photos",
        "android.permission.READ_EXTERNAL_STORAGE" to "Storage",
    )

    fun scan(context: Context, includeSystem: Boolean = false): List<RiskyApp> {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS.toLong().let {
            if (Build.VERSION.SDK_INT >= 29) it or PackageManager.GET_PERMISSIONS.toLong() else it
        }
        val packages = try {
            if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            else @Suppress("DEPRECATION") pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        } catch (_: Exception) { emptyList() }
        val mine = context.packageName
        return packages.mapNotNull { info ->
            if (info.packageName == mine) return@mapNotNull null
            val app = info.applicationInfo ?: return@mapNotNull null
            val system = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (system && !includeSystem) return@mapNotNull null
            val granted = info.requestedPermissions?.mapIndexedNotNull { i, name ->
                val g = info.requestedPermissionsFlags?.getOrNull(i) ?: 0
                if (g and PackageManager.PERMISSION_GRANTED != 0) name else null
            }.orEmpty()
            val hits = interesting.mapNotNull { (perm, label) -> if (perm in granted) label else null }
            if (hits.isEmpty()) return@mapNotNull null
            val label = try { app.loadLabel(pm).toString() } catch (_: Exception) { info.packageName }
            RiskyApp(info.packageName, label, hits, system)
        }.sortedWith(compareByDescending<RiskyApp> { it.flags.size }.thenBy { it.label.lowercase() })
    }
}
