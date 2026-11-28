package family.ghost.vpn.data

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import java.util.Calendar

data class AppTraffic(val packageName: String, val label: String, val bytes: Long)

/**
 * Per-app data use from Android's own network statistics (the same numbers as
 * Settings > Network > Data usage). Needs "Usage access", which the user grants in Settings.
 */
object Traffic {
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** dayOffset 0 = today, 1 = yesterday; days = 7 for the last week. */
    fun range(dayOffset: Int, days: Int): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -dayOffset - (days - 1))
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, days) }
        return start.timeInMillis to minOf(end.timeInMillis, System.currentTimeMillis())
    }

    fun byApp(context: Context, start: Long, end: Long, limit: Int = 10): List<AppTraffic> {
        val manager = context.getSystemService(NetworkStatsManager::class.java) ?: return emptyList()
        val totals = HashMap<Int, Long>()
        for (type in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
            val stats = try { manager.querySummary(type, null, start, end) } catch (_: Exception) { null } ?: continue
            val bucket = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(bucket)
                totals[bucket.uid] = (totals[bucket.uid] ?: 0L) + bucket.rxBytes + bucket.txBytes
            }
            stats.close()
        }
        val pm = context.packageManager
        val me = Process.myUid()
        return totals.entries.filter { it.value > 0 && it.key != me }.map { (uid, bytes) ->
            val pkg = pm.getPackagesForUid(uid)?.firstOrNull()
            val label = when {
                uid == NetworkStats.Bucket.UID_REMOVED -> "Removed apps"
                uid == NetworkStats.Bucket.UID_TETHERING -> "Hotspot"
                uid == Process.SYSTEM_UID || pkg == null -> "Android system"
                else -> try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
            }
            AppTraffic(pkg ?: "uid:$uid", label, bytes)
        }.groupBy { it.label }.map { (label, rows) -> AppTraffic(rows.first().packageName, label, rows.sumOf { it.bytes }) }
            .sortedByDescending { it.bytes }.take(limit)
    }
}
