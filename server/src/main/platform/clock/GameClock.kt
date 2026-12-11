package platform.clock

import core.ServerConstants
import platform.rl.Lockstep
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Calendar
import java.util.Date

/**
 * The game's clock: what gameplay reads instead of the wall clock. It advances 600 ms a tick on every
 * world, whatever the world's real tick (400 ms on Express, 100 ms on the dev world, none at all in lockstep), so a 10-second
 * in-combat window is 17 ticks everywhere and a lockstep world's cooldowns expire at any stepping speed (the live
 * worlds too).
 *
 * Two readings:
 *  - [millis]: durations (cooldowns, growth, timeouts, rate limits). Ticks x 600 from an epoch. In real time the
 *    epoch is the wall clock at boot, or the last value this world saved if that is later, so the clock never runs
 *    backwards across a restart (it runs ahead of the wall clock on a world whose tick is under 600 ms, and timestamps
 *    saved in player files stay in order).
 *  - [wallMillis]: the calendar (holidays, daily and weekly resets, bans, last login). The wall clock in real time;
 *    in lockstep the same virtual clock, so an episode never depends on the day it ran.
 */
object GameClock {
    /** What one tick stands for: 2009's tick. */
    const val TICK_MS = 600L
    /** Where a lockstep world's clock starts unless an episode says otherwise: noon UTC on 2009-02-01, the wiki snapshot's day (noon: an episode does not begin on a midnight reset). */
    const val LOCKSTEP_EPOCH = 1_233_489_600_000L
    private const val SAVE_EVERY = 100L

    @Volatile private var epoch = -1L
    @Volatile private var ticks = 0L

    @JvmStatic fun millis(): Long {
        if (epoch < 0) start()
        return epoch + ticks * TICK_MS
    }

    @JvmStatic fun wallMillis(): Long = if (Lockstep.on) millis() else System.currentTimeMillis()
    @JvmStatic fun date(): Date = Date(wallMillis())
    @JvmStatic fun calendar(): Calendar = Calendar.getInstance().also { it.timeInMillis = wallMillis() }
    @JvmStatic @JvmOverloads fun localDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(wallMillis()).atZone(zone).toLocalDate()
    @JvmStatic fun localTime(): LocalTime = Instant.ofEpochMilli(wallMillis()).atZone(ZoneId.systemDefault()).toLocalTime()
    @JvmStatic fun localDateTime(): LocalDateTime = Instant.ofEpochMilli(wallMillis()).atZone(ZoneId.systemDefault()).toLocalDateTime()

    /** The world's tick (GameWorld.pulse): the clock moves on by one tick's worth. */
    @JvmStatic fun tick() {
        if (epoch < 0) start()
        ticks++
        if (ticks % SAVE_EVERY == 0L && core.Server.running && !Lockstep.on) save()
    }

    /** A lockstep episode's start: the clock reads [epochMs] until the next tick. */
    @JvmStatic fun reset(epochMs: Long = LOCKSTEP_EPOCH) { epoch = epochMs; ticks = 0 }

    private fun file() = ServerConstants.DATA_PATH?.let { File(it, "academy/clock.txt") }

    @Synchronized private fun start() {
        if (epoch >= 0) return
        epoch = if (Lockstep.on) LOCKSTEP_EPOCH else maxOf(System.currentTimeMillis(), saved())
    }

    private fun saved(): Long = try { file()?.takeIf { it.isFile }?.readText()?.trim()?.toLong() ?: 0L } catch (e: Exception) { 0L }

    private fun save() {
        try { file()?.let { it.parentFile.mkdirs(); it.writeText(millis().toString()) } } catch (e: Exception) { /* the next save tries again */ }
    }
}
