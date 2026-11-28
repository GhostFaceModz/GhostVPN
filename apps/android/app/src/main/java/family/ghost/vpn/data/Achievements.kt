package family.ghost.vpn.data

data class Achievement(val id: String, val emoji: String, val title: String, val body: String)

data class Progress(
    val connects: Int,
    val totalBytes: Long,
    val adsBlocked: Long,
    val streakDays: Int,
    val speedTests: Int,
    val invites: Int,
    val nightOwl: Boolean,
    val overlay: Boolean,
    val scheduled: Boolean,
    val family: Boolean,
    val themed: Boolean,
    val boosted: Boolean,
)

/** Small goals that unlock as you use GhostVPN. Worked out on the device; nothing is uploaded. */
object Achievements {
    val all = listOf(
        Achievement("first", "👻", "First haunt", "Connect for the first time"),
        Achievement("regular", "🔁", "Regular", "Connect 25 times"),
        Achievement("gb1", "📦", "Gigabyte ghost", "Protect 1 GB of data"),
        Achievement("gb25", "🚚", "Heavy lifter", "Protect 25 GB of data"),
        Achievement("ads1k", "🛡️", "Ad slayer", "1,000 ads blocked on your server"),
        Achievement("streak7", "🔥", "Week streak", "Use GhostVPN 7 days in a row"),
        Achievement("speed", "⚡", "Speed demon", "Run a speed test"),
        Achievement("night", "🌙", "Night owl", "Be connected between midnight and 4am"),
        Achievement("gamer", "🎮", "Gamer", "Use the ping overlay"),
        Achievement("planner", "⏰", "Planner", "Set a VPN schedule"),
        Achievement("guardian", "🏠", "Guardian", "Turn on family filters"),
        Achievement("style", "🎨", "Stylish", "Pick a new reaper colour"),
        Achievement("boost", "🚀", "Boosted", "Turn on speed boost"),
        Achievement("friend", "🤝", "Bring a friend", "Share an invite"),
    )

    fun unlocked(p: Progress): Set<String> = buildSet {
        if (p.connects >= 1) add("first")
        if (p.connects >= 25) add("regular")
        if (p.totalBytes >= 1_000_000_000L) add("gb1")
        if (p.totalBytes >= 25_000_000_000L) add("gb25")
        if (p.adsBlocked >= 1000) add("ads1k")
        if (p.streakDays >= 7) add("streak7")
        if (p.speedTests >= 1) add("speed")
        if (p.nightOwl) add("night")
        if (p.overlay) add("gamer")
        if (p.scheduled) add("planner")
        if (p.family) add("guardian")
        if (p.themed) add("style")
        if (p.boosted) add("boost")
        if (p.invites >= 1) add("friend")
    }

    /** Consecutive days up to today (or yesterday) with any protected data. */
    fun streak(daily: List<Pair<String, Long>>): Int {
        val values = daily.map { it.second }.toMutableList()
        if (values.isNotEmpty() && values.last() == 0L) values.removeAt(values.lastIndex)
        var n = 0
        for (v in values.asReversed()) { if (v > 0) n++ else break }
        return n
    }
}
