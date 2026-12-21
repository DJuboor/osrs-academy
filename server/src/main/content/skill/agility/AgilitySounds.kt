package content.skill.agility

import core.api.playAudioNearby
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import org.rs09.consts.Sounds

/**
 * academy: the sounds of the Agility courses' obstacles. Most obstacles' animations carry no sound in the cache (only the
 * pipe squeeze-in and the Pyramid's top climb do), so a log, a net or a rope was crossed in silence. Each obstacle now
 * plays Jagex's own sound for it: the Agility set (2450-2496: log_balance, tightrope, swing_across, monkeybars_*,
 * handholds_*, squeeze_*, ...), the Brimhaven arena's traps (1375-1394), the Werewolf course's (1932-1942) and
 * tree_climbing, the same ids and names OSRS has. The player hears it, and players nearby hear it quieter with distance,
 * as skilling sounds are.
 */
object AgilitySounds {
    /** A game tick, in ms. */
    private const val TICK_MS = 600

    /** An area sound carries at most 7 loops. */
    private const val MAX_LOOPS = 7

    /** How long each sound repeated along a crossing lasts, in ms (its synth's length in the 530 cache). */
    private val LENGTH_MS = mapOf(
        Sounds.LOG_BALANCE_2470 to 850,
        Sounds.TIGHTROPE_2495 to 900,
        Sounds.BALANCING_LEDGE_2451 to 650,
        Sounds.PLANKWALK_2480 to 800,
        Sounds.SIDESTEP_2485 to 300,
        Sounds.MONKEYBARS_LOOP_2466 to 300,
        Sounds.CLIMBING_LOOP_2454 to 325
    )

    /** For tests: told of every sound played, with the tick it is due in. */
    @JvmStatic var heard: ((Player, Int, Int) -> Unit)? = null

    /** [id] for [player] and those nearby, [ticks] game ticks from now, [loops] times over. */
    @JvmStatic @JvmOverloads
    fun play(player: Player, id: Int, ticks: Int = 0, loops: Int = 1) {
        heard?.invoke(player, id, ticks)
        if (ticks <= 0) {
            playAudioNearby(player, id, 0, loops)
            return
        }
        GameWorld.Pulser.submit(object : Pulse(ticks, player) {
            override fun pulse(): Boolean {
                if (player.isActive) playAudioNearby(player, id, 0, loops)
                return true
            }
        })
    }

    /**
     * When each part of [id] played along [tiles] tiles walked at a tile a tick starts (its tick from now, [ticks] first)
     * and how many loops it has: one part of up to 7 loops after another, until the walk is covered.
     */
    @JvmStatic
    fun parts(id: Int, tiles: Int, ticks: Int = 0): List<Pair<Int, Int>> {
        val ms = LENGTH_MS[id] ?: 600
        var loops = maxOf(1, (tiles * TICK_MS + ms - 1) / ms)
        val out = ArrayList<Pair<Int, Int>>()
        var at = ticks
        while (loops > 0) {
            val n = minOf(loops, MAX_LOOPS)
            out += at to n
            at += (n * ms + TICK_MS - 1) / TICK_MS
            loops -= n
        }
        return out
    }

    /** [id] repeated along a crossing of [tiles] tiles walked at a tile a tick, [ticks] game ticks from now. */
    @JvmStatic @JvmOverloads
    fun across(player: Player, id: Int, tiles: Int, ticks: Int = 0) {
        for ((at, loops) in parts(id, tiles, ticks)) play(player, id, at, loops)
    }
}
