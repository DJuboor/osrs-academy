package content

import TestUtils
import content.minigame.dungeoneering.*
import core.api.EquipmentSlot
import core.game.global.action.EquipHandler
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.daemonheim.DaemonheimBots

/**
 * Three companions against each of the thirty bosses, on its first floor and beside a person who only stands at the door: they do what the
 * boss asks of a party and fell it by themselves.
 */
class DungeonBossBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (l in listOf(DungeonListeners(), KinshipListeners(), ProvisionListeners(), AbandonedBossListeners(), FurnishedBossListeners(), OccultBossListeners(),
                WarpedBossListeners(), EquipHandler())) l.defineListeners()
            DgSpellbook.Spells().defineListeners()
            ClassScanner.loadContentInterface(MinigameBotsTicker())
        }

        /** Every fight tried took under 1,400 ticks, half of them under 200. */
        private const val LONGEST = 3000

        /** Ticks for all to climb after the person: one who died in the fight comes from the start room, round any gap by the portal. */
        private const val CLIMB = 150
    }

    private fun settle(p: Player) {
        for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    @TestFactory fun companions_defeat_every_boss(): List<DynamicTest> = Boss.values().map { b -> DynamicTest.dynamicTest(b.name.lowercase()) { fell(b) } }

    private fun fell(boss: Boss) {
        val floor = boss.firstFloor; val dg = minOf(120, 2 * floor + 4); val combat = 40 + dg / 2
        val p = TestUtils.getMockPlayer("dg-boss-${boss.ordinal}")
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        for (s in 0..6) { p.skills.setStaticLevel(s, combat); p.skills.setLevel(s, combat) }
        p.skills.setStaticLevel(Skills.DUNGEONEERING, dg); p.skills.setLevel(Skills.DUNGEONEERING, dg)
        p.skills.updateCombatLevel()
        p.location = Location.create(3449, 3732, 0)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val seed = (0L..100_000L).first { Dungeon.pickBoss(floor, it) == boss }
            val d = Dungeon(DungeonSettings(floor, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, seed)
            d.start(); repeat(40) { settle(p) }
            for (r in d.layout.pathTo(d.layout.boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            val room = d.layout.boss; val m = d.bossMonster!!
            val door = d.front(room, Side.values().first { d.layout.neighbour(room, it) == d.layout.parent[room] })
            p.location = door; bots.forEach { it.player.location = door }
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.properties.isRetaliating = false
            var deaths = 0; val down = HashSet<Player>(); var ticks = 0
            while (!d.cleared && ticks < LONGEST) {
                p.skills.lifepoints = 5000
                if (d.map.roomAt(p.location) == room) p.location = (m.fight as? YkLagor)?.takeIf { it.warning }?.hides?.first() ?: door
                settle(p); ticks++
                for (b in bots) if (b.player.skills.lifepoints > 0) down -= b.player else if (down.add(b.player)) deaths++
            }
            println("$boss: $ticks ticks, $deaths deaths")
            assertTrue(d.cleared, "$boss stands at ${m.skills.lifepoints} of ${m.skills.maximumLifepoints} after $ticks ticks and $deaths deaths, the companions ${bots.map { it.task }}")
            // whatever it had in hand for the boss's sake, its own weapon again
            repeat(30) { settle(p) }
            for (b in bots) {
                val held = b.player.equipment[EquipmentSlot.WEAPON.ordinal]?.name.orEmpty()
                assertFalse(held.contains("pickaxe"), "${b.name} still has the $held out")
            }
            // and up its ladder after the person, from wherever the fight left them
            val ladder = (0 until 256).map { d.map.roomBase(room).transform(it / 16, it % 16, 0) }.first { RegionManager.getObject(it.x, it.y, it.z, Dg.loc(Dungeon.LADDER, d.theme)) != null }
            d.ladder(p, ladder)
            var climb = 0
            while (!FloorEnd.ended(d) && climb++ < CLIMB) { p.skills.lifepoints = 5000; settle(p) }
            println("$boss: climbed in $climb")
            assertTrue(climb < CLIMB, "$boss: not up the ladder $ladder: ${bots.filterNot { FloorEnd.ready(d, it.player.name) }.map { "${it.task} at ${it.player.location}" }}")
        } finally {
            Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close()
            MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); DaemonheimBots.clear()
        }
    }
}
