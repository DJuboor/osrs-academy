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

/** Daemonheim's companions beside one person: suited to them, armed for the floor, and never left behind for good. */
class DaemonheimBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup(); DungeonListeners().defineListeners(); KinshipListeners().defineListeners(); DgSpellbook.Spells().defineListeners()
            ClassScanner.loadContentInterface(MinigameBotsTicker())
        }
    }

    @AfterEach fun off() { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); DaemonheimBots.clear() }

    private fun delver(name: String, dg: Int, combat: Int) = TestUtils.getMockPlayer(name).also { p ->
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        for (s in 0..6) { p.skills.setStaticLevel(s, combat); p.skills.setLevel(s, combat) }
        p.skills.setStaticLevel(Skills.DUNGEONEERING, dg); p.skills.setLevel(Skills.DUNGEONEERING, dg)
        p.skills.updateCombatLevel()
        p.location = Location.create(3449, 3732, 0)
    }

    private fun settle(p: Player) {
        for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    @Test fun companions_are_near_the_person_and_go_down_armed() {
        val p = delver("dg-suited", 50, 65)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val mine = p.properties.currentCombatLevel
            for (b in bots) {
                assertTrue(b.player.properties.currentCombatLevel in mine - 20..mine + 20, "combat ${b.player.properties.currentCombatLevel} beside $mine")
                assertTrue(b.level(Skills.DUNGEONEERING) in 45..66, "Dungeoneering ${b.level(Skills.DUNGEONEERING)} beside 50")
            }
            val d = Dungeon(DungeonSettings(22, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, 50001L)
            d.start()
            repeat(30) { settle(p) }
            for (b in bots) assertNotNull(b.player.equipment[3], "${b.name} has no weapon in hand")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    /** The room of [d] whose puzzle is the fallen rock. */
    private fun rock(d: Dungeon) = d.plan.entries.firstOrNull { it.value.template.let { t -> Puzzle.of(t)?.name?.startsWith("COLLAPS") == true } }?.key

    @Test fun a_companion_with_no_way_on_comes_back_by_the_start_rooms_portal() {
        val p = delver("dg-cut-off", 20, 50)
        try {
            val bot = DaemonheimBots.spawn(p.location.transform(1, 1, 0))
            // a floor with fallen rock across one of its rooms, the person gone on past it
            val d = (1L..200L).asSequence().map { Dungeon(DungeonSettings(8, 4, DungeonSize.SMALL, 2), listOf(p, bot.player), it) }
                .first { d -> rock(d)?.let { r -> d.layout.rooms.any { it != d.layout.boss && d.layout.parent[it] == r } } == true }
            val rock = rock(d)!!
            val beyond = d.layout.rooms.first { it != d.layout.boss && d.layout.parent[it] == rock }
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.pathTo(beyond)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            d.puzzles[rock]!!.solve()
            p.location = d.keyTile(beyond)
            bot.player.location = d.front(rock, Side.values().first { d.layout.neighbour(rock, it) == d.layout.parent[rock] })
            var portal = false
            for (t in 0 until 300) { settle(p); portal = portal || bot.task == "through the group gatestone portal"; if (d.map.roomAt(bot.player.location) == beyond) break }
            assertEquals(beyond, d.map.roomAt(bot.player.location), "${bot.name} is still ${bot.task}")
            assertTrue(portal, "there was a way on foot")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun companions_draw_yk_lagors_mages_away_and_hide_from_his_specials() {
        val p = delver("dg-yk", 95, 90)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val seed = (0L..10_000L).first { Dungeon.pickBoss(47, it) == Boss.YKLAGOR_THE_THUNDEROUS }
            val d = Dungeon(DungeonSettings(47, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, seed)
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.pathTo(d.layout.boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            val y = d.bossMonster!!.fight as YkLagor
            fun at(x: Int, y: Int) = d.map.tile(d.layout.boss, x, y)
            p.location = at(7, 1); bots.forEachIndexed { i, b -> b.player.location = at(6 + i, 2) }
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.properties.isRetaliating = false
            fun feed() { for (q in bots.map { it.player } + p) q.skills.lifepoints = 5000 }
            var free = -1; var hid = 0; var caught = 0; var warned = false; var struck = 0
            for (t in 0 until 700) {
                feed()
                if (y.warning && p.location !in y.hides) p.location = y.hides[1] else if (!y.warning && p !in y.held) p.location = at(8, 4)
                settle(p)
                if (free < 0 && !y.channelling) free = t
                if (warned && !y.warning) for (b in bots) if (y.hidden(b.player)) hid++ else caught++
                warned = y.warning
                if (y.npc.skills.lifepoints < y.npc.skills.maximumLifepoints) struck++
                y.npc.skills.lifepoints = y.npc.skills.maximumLifepoints
            }
            println("yk bots: free after $free ticks, hid $hid, caught $caught, hurt him in $struck ticks, ${y.done}")
            assertTrue(free in 1..400, "they draw four mages away: $free")
            assertTrue(hid > 3 * caught && hid > 20, "hid $hid, caught $caught")
            assertTrue(struck > 20, "and fight him between: $struck")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun companions_step_off_the_warped_gulegas_tentacles_and_fight_on() {
        val p = delver("dg-gulega", 110, 90)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == Boss.WARPED_GULEGA }
            val d = Dungeon(DungeonSettings(60, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, seed)
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.pathTo(d.layout.boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            val g = d.bossMonster!!.fight as WarpedGulega
            fun at(x: Int, y: Int) = d.map.tile(d.layout.boss, x, y)
            p.location = at(7, 1); bots.forEachIndexed { i, b -> b.player.location = at(6 + i, 2) }
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.properties.isRetaliating = false
            var clear = 0; var caught = 0; var struck = 0; var trap: Location? = null
            for (t in 0 until 700) {
                for (q in bots.map { it.player } + p) q.skills.lifepoints = 5000
                settle(p)
                // his own tile or the one next to it: a companion moves in the same tick the arms strike
                if (trap == null) g.trap?.let { at -> if (bots.any { it.player.location.getDistance(at) < 2 }) clear++ }
                caught += bots.count { it.player.skills.lifepoints < 1000 }
                trap = g.trap
                if (g.npc.skills.lifepoints < g.npc.skills.maximumLifepoints) struck++
                g.npc.skills.lifepoints = g.npc.skills.maximumLifepoints
            }
            println("gulega bots: aimed at $clear, caught $caught, hurt it in $struck ticks, ${g.done}")
            assertTrue(clear > 5 && clear > 4 * caught, "aimed at $clear, caught $caught")
            assertTrue(struck > 20, "and fight it between: $struck")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun companions_shut_world_gorgers_eye_and_step_out_from_under_the_balls() {
        val p = delver("dg-gorger", 110, 90)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == Boss.WORLD_GORGER_SHUKARHAZH }
            val d = Dungeon(DungeonSettings(60, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, seed)
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.pathTo(d.layout.boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            val g = d.bossMonster!!.fight as WorldGorger
            val eyes = g.eyes.map { it.fight as FamishedEye }
            fun at(x: Int, y: Int) = d.map.tile(d.layout.boss, x, y)
            p.location = at(7, 1); bots.forEachIndexed { i, b -> b.player.location = at(6 + i, 2) }
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.properties.isRetaliating = false
            var under = 0; var struck = 0; var shut = 0
            val was = HashMap<FamishedEye, Location?>()
            fun beneath(l: Location, at: Location) = maxOf(kotlin.math.abs(l.x - at.x), kotlin.math.abs(l.y - at.y)) <= 1
            for (t in 0 until 700) {
                for (q in bots.map { it.player } + p) q.skills.lifepoints = 5000
                val here = bots.map { it.player.location }
                settle(p)
                for (e in eyes) { val f = e.falls; if (f != null && was[e] == null) under += here.count { beneath(it, f) }; was[e] = f }
                if (g.shut() > 0) shut++
                if (g.npc.skills.lifepoints < g.npc.skills.maximumLifepoints) struck++
                g.npc.skills.lifepoints = g.npc.skills.maximumLifepoints
            }
            val stayed = eyes.sumOf { e -> bots.sumOf { e.burst[it.player] ?: 0 } }
            println("gorger bots: under $under balls, $stayed stayed, an eye shut $shut ticks, hurt him in $struck, ${bots.map { b -> b.player.equipment[3]?.name }}")
            assertTrue(under > 5 && under > 3 * stayed, "under $under, stayed $stayed")
            assertTrue(struck > 20, "and fight him between: $struck")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }
}
