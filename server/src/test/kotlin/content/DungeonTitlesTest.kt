package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The end screen's titles: the most damage of a style, killing blows, deaths and who never left the start room. */
class DungeonTitlesTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    @Test fun a_partys_titles_follow_what_each_did() {
        val ps = (0 until 3).map { i -> TestUtils.getMockPlayer("dg-titles-$i").also { it.inventory.clear(); it.equipment.clear(); it.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP))) } }
        val (a, b, c) = ps
        var floor: Dungeon? = null
        try {
            val d = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 3), ps, 7L).also { it.start() }
            floor = d
            d.layout.rooms.forEach { d.open(it) }
            val room = d.layout.rooms.first { it != d.layout.start && d.guards[it].orEmpty().isNotEmpty() }
            val m = d.guards.getValue(room).first() as DungeonMonster
            fun hit(p: core.game.node.entity.player.Player, style: CombatStyle, n: Int) =
                Titles.hit(m, BattleState(p, m).also { it.style = style; it.estimatedHit = n })
            hit(a, CombatStyle.MELEE, 30); hit(a, CombatStyle.MAGIC, 5); hit(b, CombatStyle.MAGIC, 20); hit(b, CombatStyle.MELEE, 10)
            Titles.killed(m, a); Titles.killed(m, a); Titles.killed(m, b)
            Titles.entered(d, a, room); Titles.entered(d, b, room)
            d.deaths[b.name] = 2
            val t = Titles.of(d).mapValues { (_, v) -> v.map { it.label } }
            assertEquals(listOf("Berserker", "Kill Stealer", "Survivor"), t[a.name])
            assertEquals(listOf("Battle-mage", "Most Deaths"), t[b.name])
            assertEquals(listOf("Survivor", "Leecher"), t[c.name], "never out of the start room")
        } finally { ps.forEach { floor?.leave(it, false); it.close() } }
    }
}
