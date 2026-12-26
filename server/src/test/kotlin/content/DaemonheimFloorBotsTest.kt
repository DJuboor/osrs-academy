package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.daemonheim.DaemonheimBots
import platform.bots.minigames.daemonheim.DungeonExplorer

/**
 * Whole floors by Daemonheim's companions, at the levels they come with: a person who does nothing but go about the opened
 * rooms, and three companions who fight, fetch keys, open doors and work the puzzles. What stays shut must be what none of
 * them has the level for, or waits on the person. `-Dfloors=N` plays N floors, `-Dfloors.from=` the first of them.
 */
class DaemonheimFloorBotsTest {
    companion object {
        init { Sweep.boot(); KinshipListeners().defineListeners(); DgSpellbook.Spells().defineListeners(); ClassScanner.loadContentInterface(MinigameBotsTicker()) }
        private val DEPTHS = listOf(1, 12, 18, 36, 48)
        private val PEOPLES = setOf(Puzzle.LEVERS, Puzzle.FOLLOW_THE_LEADER, Puzzle.MONOLITH, Puzzle.PORTAL_MAZE)
        /** Ticks the person stands in a room that has work left (time to come to them across the floor), and ones without anything done before the floor is over. */
        private val STAY = mapOf(DungeonSize.SMALL to 150, DungeonSize.MEDIUM to 250, DungeonSize.LARGE to 400)
        private const val STAYS = 16
    }

    @AfterEach fun off() { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); DaemonheimBots.clear() }

    private fun settle(p: Player) {
        for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
        TestUtils.advanceTicks(1, false)
        p.skills.lifepoints = p.skills.maximumLifepoints
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    @Test fun companions_clear_a_floor_but_for_what_is_beyond_them() {
        val broken = ArrayList<String>()
        val from = Integer.getInteger("floors.from", 6)
        for (i in from until from + Integer.getInteger("floors", 1)) play(i, broken)
        assertTrue(broken.isEmpty()) { broken.joinToString("\n") }
    }

    private fun play(i: Int, broken: MutableList<String>) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        val p = TestUtils.getMockPlayer("dgfl-$i")
        p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        val dg = listOf(40, 60, 80, 99)[i / 5 % 4]
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, dg); p.skills.setLevel(s, dg) }; p.skills.updateCombatLevel()
        p.location = Location.create(3449, 3732, 0)
        val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
        val team = listOf(p) + bots.map { it.player }
        val d = Dungeon(DungeonSettings(DEPTHS[i % 5], 6, if (i % 2 == 0) DungeonSize.SMALL else if (i < 30) DungeonSize.MEDIUM else DungeonSize.LARGE, 4), team, 7700L + i)
        val name = "floor $i ${d.theme} ${d.settings.size} dg $dg"
        try {
            d.start(); repeat(3) { settle(p) }
            val rooms = d.layout.rooms.filter { it != d.layout.boss }
            fun solved() = d.puzzles.values.count { it.solved }
            val stay = STAY.getValue(d.settings.size)
            var t = 0; var last = 0; var stood = 0; var state = ""
            while (t++ < 40_000 && t - last < STAYS * stay) {
                settle(p)
                // food is the person's to hand out: a companion hurt with none left is seen to between fights
                for (b in bots) b.player.let { if (!it.inCombat() && it.skills.lifepoints * 10 < it.skills.maximumLifepoints * 7) it.skills.lifepoints = it.skills.maximumLifepoints }
                val now = "${d.map.opened.size} ${solved()} ${d.keys} ${d.entered.size}"
                if (now != state) { state = now; last = t }
                // the person's own part in a puzzle that asks for one is taken as done
                d.puzzleAt(p.location)?.let { z -> if (!z.solved && Puzzle.of(d.plan.getValue(z.room).template) in PEOPLES) z.solve() }
                if (stood++ > (if (d.map.roomAt(p.location).let { r -> r != null && (d.guardians(r) > 0 || d.puzzles[r].let { it is FightRoom && !it.solved }) }) 4 * stay else stay) && p.properties.teleportLocation == null) {
                    stood = 0
                    val work = d.map.opened.filter { r -> r != d.layout.boss && (r !in d.entered || d.guardians(r) > 0 || d.puzzles[r]?.solved == false || d.layout.rooms.any { d.layout.parent[it] == r && it !in d.map.opened && it != d.layout.boss }) }
                    (work.ifEmpty { d.map.opened.filter { it != d.layout.boss } }).randomOrNull()?.let { r -> p.location = if (r == d.layout.start) d.home else d.front(r, Side.values().first { s -> d.layout.neighbour(r, s) == d.layout.parent[r] }) }
                }
                if (rooms.all { it in d.map.opened } && d.puzzles.values.all { it.solved }) break
            }
            val left = rooms.filter { it !in d.map.opened }
            val their = bots.map { it.player }
            val beyond = ArrayList<String>(); val stuck = ArrayList<String>()
            for (z in d.puzzles.values) if (!z.solved) (if (their.none { DungeonExplorer.able(it, z, their) }) beyond else stuck) += z.javaClass.simpleName
            for (c in left) {
                val from = d.layout.parent[c]
                if (from !in d.map.opened || d.puzzles[from]?.solved == false) continue
                when (val door = d.layout.doors.getValue(c)) {
                    is Door.Skill -> (if (bots.none { it.level(door.skill) >= door.level }) beyond else stuck) += "${Skills.SKILL_NAME[door.skill]} door ${door.level}"
                    is Door.Key -> if (door.keyRoom in d.map.opened) stuck += "key door $from to $c"
                    else -> stuck += "door $from to $c, ${d.guardians(from)} guards"
                }
            }
            println("DGFL $name: ${rooms.size - left.size} of ${rooms.size} rooms, ${solved()} of ${d.puzzles.size} puzzles, $t ticks; beyond them $beyond, stuck at $stuck")
            if (stuck.isNotEmpty() || left.isNotEmpty() && beyond.isEmpty()) broken += "$name: $stuck, shut $left, ${bots.map { "${it.task} in ${d.map.roomAt(it.player.location)}" }}"
        } catch (e: Throwable) { broken += "$name: $e at ${e.stackTrace.take(6)}" }
        finally {
            bots.forEach { b -> if (b.player in d.players) d.leave(b.player, false); DaemonheimBots.despawn(b) }
            if (p in d.players) d.leave(p, false); Parties.leave(p); p.close()
        }
    }
}
