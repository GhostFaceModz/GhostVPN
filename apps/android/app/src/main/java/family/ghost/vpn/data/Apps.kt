package family.ghost.vpn.data

import android.content.Context
import android.content.Intent

data class AppEntry(val packageName: String, val label: String)

/** Launchable apps for the split-tunnel list (needs the <queries> launcher entry in the manifest). */
fun launchableApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}
