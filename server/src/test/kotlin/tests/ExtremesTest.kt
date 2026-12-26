package tests

import TestUtils
import content.data.Quests
import content.data.consumables.Consumables
import content.quest.DruidicRitual
import content.skill.herblore.Extremes
import content.skill.herblore.FinishedPotion
import content.skill.herblore.GenericPotion
import content.skill.herblore.HerblorePulse
import content.skill.herblore.PotionMixingListener
import core.api.getTimer
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** 2009's extremes and super prayer (content.skill.herblore.Extremes). The cache must hold server/tools/cache Extremes575.kt. */
class ExtremesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DruidicRitual().newInstance(null) as Quest)
            PotionMixingListener().defineListeners()
        }
    }

    private fun at99(name: String): Player = TestUtils.getMockPlayer(name).also { p ->
        for (skill in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER)) {
            p.skills.setStaticLevel(skill, 99)
            p.skills.setLevel(skill, 99)
        }
    }

    private fun drink(p: Player, id: Int) {
        p.inventory.add(Item(id))
        Consumables.getConsumableById(id)!!.consumable.consume(p.inventory.get(p.inventory.getSlot(Item(id))), p)
    }

    @Test fun aGrenwallCaughtForItsSpikesGives1100HunterXp() {
        val node = content.skill.hunter.Traps.BOX_TRAP.nodes.first { 7010 in it.npcIds }
        assertEquals(77 to 1100.0, node.level to node.experience)
    }

    @Test fun extremeRangingTakesFiveSpikesAt92() {
        for (level in listOf(91, 92)) TestUtils.getMockPlayer("extreme-mix-$level").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DRUIDIC_RITUAL), 100)
            p.skills.setStaticLevel(Skills.HERBLORE, level)
            p.skills.setLevel(Skills.HERBLORE, level)
            p.inventory.add(Item(Items.RANGING_POTION3_169), Item(Items.GRENWALL_SPIKES_12539, 7))
            p.pulseManager.run(HerblorePulse(p, Item(Items.RANGING_POTION3_169), 1, GenericPotion.transform(FinishedPotion.EXTREME_RANGING)))
            TestUtils.advanceTicks(8, false)
            assertEquals(if (level == 92) 1 else 0, p.inventory.getAmount(16517))
            assertEquals(if (level == 92) 2 else 7, p.inventory.getAmount(Items.GRENWALL_SPIKES_12539))
        }
    }

    @Test fun eachIsMixedByUsingItsSecondaryOnThePotionFromItsLevel() {
        // potion, secondary (and how many), level, the extreme(3)
        val recipes = listOf(
            listOf(Items.SUPER_ATTACK3_145, Items.CLEAN_AVANTOE_261, 1, 88, 16501),
            listOf(Items.SUPER_STRENGTH3_157, Items.CLEAN_DWARF_WEED_267, 1, 89, 16505),
            listOf(Items.SUPER_DEFENCE3_163, Items.CLEAN_LANTADYME_2481, 1, 90, 16509),
            listOf(Items.MAGIC_POTION3_3042, Items.GROUND_MUD_RUNES_9594, 1, 91, 16513),
            listOf(Items.RANGING_POTION3_169, Items.GRENWALL_SPIKES_12539, 5, 92, 16517),
            listOf(Items.PRAYER_POTION3_139, Items.BONEMEAL_4267, 1, 94, 16521))
        for ((potion, secondary, count, level, made) in recipes) for (at in listOf(level - 1, level)) TestUtils.getMockPlayer("extreme-use-$made-$at").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DRUIDIC_RITUAL), 100)
            p.skills.setStaticLevel(Skills.HERBLORE, at)
            p.skills.setLevel(Skills.HERBLORE, at)
            p.inventory.add(Item(potion), Item(secondary, count))
            InteractionListeners.run(p.inventory.getItem(Item(secondary)), p.inventory.getItem(Item(potion)), IntType.ITEM, p)
            TestUtils.advanceTicks(8, false)
            assertEquals(if (at == level) 1 else 0, p.inventory.getAmount(made), "$made at $at")
            assertEquals(if (at == level) 0 else count, p.inventory.getAmount(secondary), "$secondary at $at")
        }
    }

    @Test fun boostsAsTwoThousandTenHadThem() = at99("extreme-drink").let { p ->
        drink(p, 16500); drink(p, 16512); drink(p, 16516)
        assertEquals(99 + 5 + 21, p.skills.getLevel(Skills.ATTACK))
        assertEquals(99 + 7, p.skills.getLevel(Skills.MAGIC))
        assertEquals(99 + 4 + 19, p.skills.getLevel(Skills.RANGE))
        assertEquals(1, p.inventory.getAmount(16501))
        p.skills.prayerPoints = 0.0
        drink(p, 16520)
        assertEquals(7.0 + 34, p.skills.prayerPoints)
    }

    @Test fun noneInTheWildernessAndASupersBoostThere() = at99("extreme-wild").let { p ->
        drink(p, 16504)
        assertEquals(99 + 5 + 21, p.skills.getLevel(Skills.STRENGTH))
        p.skullManager.isWilderness = true
        val cap = getTimer(p, Extremes.CAP)!!
        assertEquals(1, cap.runInterval) // registered by the drink, run every tick
        assertFalse(cap.run(p)) // what the watch does on its next tick
        assertEquals(99 + 5 + 14, p.skills.getLevel(Skills.STRENGTH))
        drink(p, 16508)
        assertEquals(99, p.skills.getLevel(Skills.DEFENCE))
        assertEquals(1, p.inventory.getAmount(16508))
    }
}
