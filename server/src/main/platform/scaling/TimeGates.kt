package platform.scaling

import core.ServerStore

/**
 * Real-time limits on game time: daily and weekly resets (NPC stocks, the shooting-star ring, penguin
 * hunting) and Tears of Guthix's week pass [speed] times as fast as the clock: the preset's time_gates and nothing else
 * (the tick was counted in as well, 15x on Express for a dial of 10). At 1 (Authentic) the game's own midnight and
 * Monday resets stand.
 */
object TimeGates {
    private const val DAY = 86_400_000L
    val speed get() = Preset.double("time_gates")
    val fast get() = speed > 1.0

    /** The game day number: midnight UTC days at a time_gates of 1, [speed] of them to a real day above it. */
    @JvmStatic fun day(now: Long = platform.clock.GameClock.wallMillis()): Long = (now * speed / DAY).toLong()

    /** Real milliseconds [ms] as the game time they count for. */
    @JvmStatic fun elapsed(ms: Long): Long = (ms * speed).toLong()

    private var lastDay = platform.clock.GameClock.wallMillis()
    private var days = 0

    /** Called every tick: on a fast world, a day's resets each DAY / speed, and every seventh the week's. */
    @JvmStatic fun tick(now: Long = platform.clock.GameClock.wallMillis()) {
        if (!fast || now - lastDay < DAY / speed) return
        lastDay = now
        ServerStore.clearDailyEntries()
        if (++days % 7 == 0) ServerStore.clearWeeklyEntries()
    }
}
