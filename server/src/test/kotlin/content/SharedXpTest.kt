package content

import TestUtils
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.SharedXp
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Shared experience: 55% to the doer, 45% to teammates sharing who have the level; off stops only what one receives. */
class SharedXpTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private fun duo(tag: String, body: (Player, Player) -> Unit) {
        val ps = (1..2).map { TestUtils.getMockPlayer("dgx-$tag-$it").also { p -> p.inventory.clear(); p.equipment.clear() } }
        try {
            Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 2), ps).start()
            TestUtils.advanceTicks(2, false)
            body(ps[0], ps[1])
        } finally {
            ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() }
        }
    }

    private fun xp(p: Player) = p.skills.getExperience(Skills.MINING)

    @Test fun a_sharing_teammate_with_the_level_gets_45_percent() = duo("on") { a, b ->
        val a0 = xp(a); val b0 = xp(b)
        SharedXp.reward(a, Skills.MINING, 100.0)
        assertEquals(55.0 / 45.0, (xp(a) - a0) / (xp(b) - b0), 0.01)
    }

    @Test fun no_share_to_one_who_turned_it_off_or_lacks_the_level() = duo("off") { a, b ->
        SharedXp.toggle(b)
        val a0 = xp(a); val b0 = xp(b)
        SharedXp.reward(a, Skills.MINING, 100.0)
        assertEquals(b0, xp(b), "b turned it off")
        val whole = xp(a) - a0
        SharedXp.reward(b, Skills.MINING, 100.0)
        assertTrue(xp(a) - a0 > whole, "off stops only what b receives: a still gets a share of b's")
        SharedXp.toggle(b)
        b.skills.setStaticLevel(Skills.MINING, 1)
        val b1 = xp(b)
        SharedXp.reward(a, Skills.MINING, 100.0, level = 50)
        assertEquals(b1, xp(b), "b lacks the level")
    }
}
