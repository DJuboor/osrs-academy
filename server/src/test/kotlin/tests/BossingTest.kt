package tests

import TestUtils
import content.area.lumbridge.TormentedDemonNPC
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import content.boss.DragonForge
import content.boss.SunderSpecialHandler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Dragon Forge, the tormented demons' styles and drops, and the Barrelchest anchor's Sunder. */
class BossingTest {
    companion object { init { TestUtils.preTestSetup(); TormentedDemonNPC().newInstance(null) } } // the demon's own class, as the server's plugin scan maps it

    private fun smith(name: String, level: Int) = TestUtils.getMockPlayer(name).also {
        it.skills.setStaticLevel(Skills.SMITHING, level)
        it.skills.setLevel(Skills.SMITHING, level)
        it.inventory.add(Item(DragonForge.LUMP), Item(DragonForge.SLICE), Item(DragonForge.SHARD), Item(DragonForge.HAMMER))
    }

    @Test fun theForgeMakesAPlatebodyFromThreePiecesAndUsesUpTheHammer() {
        val player = smith("forge-92", DragonForge.SMITHING)
        assertTrue(DragonForge.fuse(player))
        assertEquals(1, player.inventory.getAmount(DragonForge.PLATEBODY))
        for (id in DragonForge.PIECES + DragonForge.HAMMER) assertEquals(0, player.inventory.getAmount(id), "item $id is used up")
        assertTrue(player.skills.getExperience(Skills.SMITHING) > 0.0)
    }

    @Test fun theForgeNeeds92SmithingAndAllThreePieces() {
        val low = smith("forge-91", DragonForge.SMITHING - 1)
        assertFalse(DragonForge.fuse(low))
        assertEquals(1, low.inventory.getAmount(DragonForge.HAMMER))
        val short = smith("forge-short", 99)
        short.inventory.remove(Item(DragonForge.SHARD))
        assertFalse(DragonForge.fuse(short))
        assertEquals(0, short.inventory.getAmount(DragonForge.PLATEBODY))
    }

    @Test fun theForemanSellsTheHammerForAMillion() {
        val player = TestUtils.getMockPlayer("forge-buyer")
        assertFalse(DragonForge.buyHammer(player))
        player.inventory.add(Item(995, DragonForge.HAMMER_PRICE + 5))
        assertTrue(DragonForge.buyHammer(player))
        assertEquals(5, player.inventory.getAmount(995))
        assertEquals(1, player.inventory.getAmount(DragonForge.HAMMER))
    }

    @Test fun theForgeIsLitOnceAllThreeHeadsBurn() {
        val player = TestUtils.getMockPlayer("forge-heads")
        assertFalse(DragonForge.lit(player))
        player.setAttribute(DragonForge.HEADS_ATTR, 3)
        assertFalse(DragonForge.lit(player))
        player.setAttribute(DragonForge.HEADS_ATTR, 7)
        assertTrue(DragonForge.lit(player))
    }

    @Test fun aTormentedDemonStartsOnMagicAndDropsThe2009Table() {
        val demon = NPC.create(8349, Location(2589, 5735, 0)).also { it.isRespawn = false; it.init() } as TormentedDemonNPC
        try {
            assertEquals(CombatStyle.MAGIC, demon.attackStyle)
        } finally { demon.clear() }
        val table = NPCDefinition.forId(8349).dropTables.table
        val ids = table.map { it.id }.toSet()
        for (id in intArrayOf(14484, DragonForge.LUMP, DragonForge.SLICE, DragonForge.SHARD, 3101, 1247, 1319, 892)) assertTrue(id in ids, "tormented demons drop $id")
        assertEquals(1024.0, table.filter { !it.guaranteed }.sumOf { it.weight }, 0.001)
    }

    /** A boss whose formula overshoots its named max caps the hit near it, and the max itself can land (the cap rolled
     *  random(max - 5, max), whose top is max - 1; the demon's rolled 0 to max - 6). */
    @Test fun anOverMaxHitIsCappedIntoTheMaxsTopFiveMaxIncluded() {
        val demon = NPC.create(8349, Location(2589, 5735, 0)).also { it.isRespawn = false; it.init() } as TormentedDemonNPC
        val rex = content.area.waterbirth.DagannothKingNPC(2883, Location(2910, 4450, 0)).also { it.isRespawn = false; it.init() }
        try {
            fun capped(npc: NPC, style: CombatStyle) = (1..400).map {
                core.game.node.entity.combat.BattleState(npc, npc).also { s -> s.style = style; s.estimatedHit = 999; npc.sendImpact(s) }.estimatedHit
            }.toSortedSet()
            assertEquals((13..18).toSortedSet(), capped(demon, CombatStyle.MELEE), "the demon's melee: 18 at most")
            assertEquals((21..26).toSortedSet(), capped(rex, CombatStyle.MELEE), "Dagannoth Rex: 26 at most (2009 wiki)")
            val prime = content.area.waterbirth.DagannothKingNPC(2882, Location(2910, 4450, 0)).also { it.isRespawn = false; it.init() }
            try { assertEquals((51..56).toSortedSet(), capped(prime, CombatStyle.MAGIC), "Dagannoth Prime: 56 at most (2009 wiki)") } finally { prime.clear() }
        } finally { demon.clear(); rex.clear() }
    }

    @Test fun sunderLowersAStatByATenthOfTheHit() {
        val victim = TestUtils.getMockPlayer("sunder-victim")
        victim.skills.setStaticLevel(Skills.DEFENCE, 70)
        victim.skills.setLevel(Skills.DEFENCE, 70)
        assertEquals(0, SunderSpecialHandler.sunder(victim, 9, Skills.DEFENCE))
        assertEquals(4, SunderSpecialHandler.sunder(victim, 45, Skills.DEFENCE))
        assertEquals(66, victim.skills.getLevel(Skills.DEFENCE))
    }
}
