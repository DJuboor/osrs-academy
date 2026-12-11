package tests

import TestUtils
import content.data.Quests
import content.data.consumables.Consumables
import content.quest.DruidicRitual
import core.api.getTimer
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.secondsToTicks
import core.tools.tick
import content.skill.herblore.Overload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's overload (content.skill.herblore.Overload). The cache must hold server/tools/cache Edits.kt (`just cache-edit`). */
class OverloadTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DruidicRitual().newInstance(null) as Quest)
        }
    }

    private val fours = listOf(Items.TORSTOL_POTIONUNF_111, Items.SUPER_ATTACK4_2436, Items.SUPER_STRENGTH4_2440, Items.SUPER_DEFENCE4_2442,
        Items.RANGING_POTION4_2444, Items.MAGIC_POTION4_3040)

    private fun drinker(name: String): Player = TestUtils.getMockPlayer(name).also { p ->
        for (skill in listOf(Skills.HITPOINTS) + Overload.SKILLS.toList()) p.skills.setStaticLevel(skill, 99)
        for (skill in Overload.SKILLS) p.skills.setLevel(skill, 99)
        p.skills.lifepoints = 99
        p.inventory.add(Item(Overload.id(4)))
    }

    private fun drink(p: Player) = Consumables.getConsumableById(Overload.id(4))!!.consumable.consume(p.inventory[0], p)

    @Test fun mixesOverloadFourAt96AndNotAt95() {
        for (level in listOf(95, 96)) TestUtils.getMockPlayer("overload-mix-$level").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DRUIDIC_RITUAL), 100)
            p.skills.setStaticLevel(Skills.HERBLORE, level)
            p.skills.setLevel(Skills.HERBLORE, level)
            fours.forEach { p.inventory.add(Item(it)) }
            assertEquals(level == 96, Overload.mix(p, 4))
            assertEquals(if (level == 96) 1 else 0, p.inventory.getAmount(Overload.id(4)))
            assertEquals(if (level == 96) 0 else 1, p.inventory.getAmount(Items.TORSTOL_POTIONUNF_111))
        }
    }

    @Test fun drinkingHitsBoostsReappliesAndWearsOff() = drinker("overload-drink").let { p ->
        drink(p)
        assertEquals(Overload.id(3), p.inventory[0].id)
        assertEquals(99 + 5 + 14, p.skills.getLevel(Skills.ATTACK))
        assertEquals(99 + 5 + 14, p.skills.getLevel(Skills.MAGIC))
        TestUtils.advanceTicks(5 * maxOf(1, 1200 / tick) + 2, false)
        assertEquals(49, p.skills.lifepoints)
        p.skills.setLevel(Skills.STRENGTH, 99)
        TestUtils.advanceTicks(secondsToTicks(15), false)
        assertEquals(99 + 5 + 14, p.skills.getLevel(Skills.STRENGTH))
        assertNotNull(getTimer(p, Overload.TIMER))
        p.skills.lifepoints = 40 // it gives back the 50 it took
        TestUtils.advanceTicks(secondsToTicks(300), false)
        assertNull(getTimer(p, Overload.TIMER))
        assertTrue(p.skills.lifepoints in 90..99, "${p.skills.lifepoints}") // 50 back, and any natural regeneration
    }

    @Test fun refusedInTheWilderness() = drinker("overload-wild").let { p ->
        p.skullManager.isWilderness = true
        drink(p)
        assertEquals(Overload.id(4), p.inventory[0].id)
        assertEquals(99, p.skills.lifepoints)
        assertEquals(99, p.skills.getLevel(Skills.ATTACK))
        assertFalse(getTimer(p, Overload.TIMER) != null)
        assertTrue(Overload.refusal(p)!!.contains("where players fight"))
    }

    @Test fun aCarriedMaxCapeKeepsOneOfTheFivePotions() = TestUtils.getMockPlayer("overload-cape-save").use { p ->
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DRUIDIC_RITUAL), 100)
        p.skills.setStaticLevel(Skills.HERBLORE, 96)
        p.skills.setLevel(Skills.HERBLORE, 96)
        p.inventory.add(Item(content.skill.skillcapes.MaxCape.CAPE))
        fours.forEach { p.inventory.add(Item(it)) }
        content.skill.skillcapes.SkillcapeFunctions.saveRoll = { 0 }
        try {
            assertTrue(Overload.mix(p, 4))
        } finally {
            content.skill.skillcapes.SkillcapeFunctions.saveRoll = { core.tools.RandomFunction.random(100) }
        }
        assertEquals(0, p.inventory.getAmount(Items.TORSTOL_POTIONUNF_111))
        assertEquals(1, fours.drop(1).sumOf { p.inventory.getAmount(it) }, "one of the five potions back")
    }
}
