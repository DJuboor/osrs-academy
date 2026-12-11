package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation

/**
 * Crystal puzzle: four lodestones, blue, red, green and yellow, each sending a light along its row of crystals toward
 * the large crystal in the middle; an inactive one needs a Magic level to power; standing on a colour's pressure pad
 * stops its light, and a light stopped on the large crystal stays; all four on it solve the room (wiki,
 * Dungeoneering/puzzles). The lodestones and the lights are not in the template; ours (a fan server's): the lodestones
 * stand by the south-east corner, each a third likely to start powered (never all four); a light moves a crystal a tick
 * and, reaching the middle unstopped, starts its row again.
 */
class CrystalPuzzle(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a click. All the doors in the room are now unlocked."
    val active = BooleanArray(4)
    /** Each light's tile, as a template tile. */
    val light = Array(4) { PLATE[it].first + STEP[it].first to PLATE[it].second + STEP[it].second }
    /** Lights stopped on the large crystal for good. */
    val held = BooleanArray(4)

    override fun start() {
        var powered = 0
        for (c in 0 until 4) {
            val on = rnd.nextInt(3) == 0 && powered < 3
            if (on) powered++
            SceneryBuilder.add(Scenery(loc(if (on) LODESTONE_ON[c] else LODESTONE_OFF[c]), lodestone(c), 10, 0))
            if (on) power(c)
        }
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (solved || dungeon.players.isEmpty()) return true
                tick()
                return solved
            }
        })
    }

    private fun lodestone(c: Int) = tile(10 + c, 1 + c)

    private fun power(c: Int) {
        active[c] = true
        light[c] = PLATE[c].first + STEP[c].first to PLATE[c].second + STEP[c].second
        lay(light[c], LIT[c])
    }

    /** A crystal tile of the row as [id], unless it is the large crystal's. */
    private fun lay(at: Pair<Int, Int>, id: Int) {
        if (at == CENTRE) return
        val l = tile(at.first, at.second)
        val now = RegionManager.getObject(l.x, l.y, l.z, type = 22)
        val s = Scenery(loc(id), l, 22, now?.rotation ?: 0)
        if (now != null) SceneryBuilder.replace(now, s) else SceneryBuilder.add(s)
    }

    /** A colour's pad has someone on it. */
    private fun pressed(c: Int) = dungeon.players.any { it.location == tile(PLATE[c].first, PLATE[c].second) }

    /** One tick: each light not stopped moves on a crystal, or from the middle back to its row's start. */
    fun tick() {
        for (c in 0 until 4) {
            if (!active[c] || held[c]) continue
            if (pressed(c)) {
                if (light[c] == CENTRE) held[c] = true
                continue
            }
            lay(light[c], CRYSTAL)
            if (light[c] == CENTRE) light[c] = PLATE[c].first + STEP[c].first to PLATE[c].second + STEP[c].second
            else light[c] = light[c].first + STEP[c].first to light[c].second + STEP[c].second
            lay(light[c], LIT[c])
        }
        val at = tile(CENTRE.first, CENTRE.second)
        val big = listOf(LARGE_OFF, LARGE_FLASH, LARGE_ON).firstNotNullOfOrNull { RegionManager.getObject(at.x, at.y, at.z, loc(it)) } ?: return
        val state = when {
            held.all { it } -> LARGE_ON
            (0 until 4).any { active[it] && light[it] == CENTRE } -> LARGE_FLASH
            else -> LARGE_OFF
        }
        if (Dg.loc601(big.id) != state) SceneryBuilder.replace(big, Scenery(loc(state), big.location, big.type, big.rotation))
        if (state == LARGE_ON) solve()
    }

    override fun use(p: Player, s: Scenery, option: String) {
        val c = LODESTONE_OFF.indexOf(Dg.loc601(s.id))
        if (c < 0 || active[c]) return
        if (getStatLevel(p, Skills.MAGIC) < level(Skills.MAGIC)) {
            sendMessage(p, "You need a Magic level of ${level(Skills.MAGIC)} to power this lodestone.")
            return
        }
        xp(p, Skills.MAGIC)
        p.animate(Animation(Dg.seq(CHARGE)))
        lock(p, 1)
        SceneryBuilder.replace(s, Scenery(loc(LODESTONE_ON[c]), s.location, s.type, s.rotation))
        power(c)
        sendMessage(p, "You reach out and find the lodestone's power source. You spark it into life.")
    }

    companion object {
        /** Blue, red, green and yellow, by their pads west, north, east and south of the middle. */
        val PLATE = listOf(2 to 8, 7 to 13, 12 to 8, 7 to 3)
        val STEP = listOf(1 to 0, 0 to -1, -1 to 0, 0 to 1)
        val CENTRE = 7 to 8
        const val CRYSTAL = 49465
        val LIT = listOf(49468, 49477, 49486, 49495)
        val LODESTONE_OFF = listOf(49471, 49480, 49489, 49498)
        val LODESTONE_ON = listOf(49474, 49483, 49492, 49501)
        const val LARGE_OFF = 49507
        const val LARGE_FLASH = 49510
        const val LARGE_ON = 49513
        private const val CHARGE = 833
    }
}
