package tests

import TestUtils
import content.boss.nex.NexIds
import content.boss.nex.ZaryteCrossbowSpecial
import content.interfaces.BoltEnchantingInterface
import content.item.DragonBolts
import content.skill.fletching.BoltCraftInfo
import content.skill.fletching.GemBoltsCraftInfo
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.component.Component
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.equipment.Ammunition
import core.game.node.entity.combat.equipment.BoltEffect
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.market.Classes

/**
 * OSRS's dragon bolts (content.item.DragonBolts), asked for in a report: the items (server/tools/cache
 * Edits.kt's DRAGON_BOLT_OBJS, `just cache-edit`), the zaryte crossbow firing them, their drops, fletching,
 * enchanting, effects and class to the bots.
 */
class DragonBoltsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theyAreOsrssStackableBoltsAnd530sDragonstoneOnesHaveOsrssNames() {
        val names = listOf("Dragon bolts (unf)", "Dragon bolts") +
            listOf("Opal", "Jade", "Pearl", "Topaz", "Sapphire", "Emerald", "Ruby", "Diamond", "Dragonstone", "Onyx").flatMap { listOf("$it dragon bolts") } +
            listOf("Opal", "Jade", "Pearl", "Topaz", "Sapphire", "Emerald", "Ruby", "Diamond", "Dragonstone", "Onyx").map { "$it dragon bolts (e)" }
        val ids = listOf(DragonBolts.UNF, DragonBolts.BOLTS) + DragonBolts.TIPPED + DragonBolts.ENCHANTED
        assertEquals(names, ids.map { ItemDefinition.forId(it).name })
        for (id in ids) assertTrue(ItemDefinition.forId(id).isStackable && ItemDefinition.forId(id).isTradeable, "$id")
        for (id in ids.drop(1)) {
            val def = ItemDefinition.forId(id)
            assertEquals(122, def.getConfiguration<IntArray>(ItemConfigParser.BONUS)!![14], "$id ranged strength")
            assertEquals(64, def.getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS)!![Skills.RANGE], "$id")
            assertEquals(EquipmentContainer.SLOT_ARROWS, def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1), "$id")
        }
        assertEquals(listOf("Dragonstone bolts", "Dragonstone bolts (e)", "Dragonstone bolt tips"),
            listOf(Items.DRAGON_BOLTS_9341, Items.DRAGON_BOLTS_E_9244, Items.DRAGON_BOLT_TIPS_9193).map { ItemDefinition.forId(it).name })
    }

    @Test fun theZaryteCrossbowFiresThemAndARuneCrossbowDoesNot() {
        val zaryte = RangeWeapon.get(NexIds.ZARYTE_CROSSBOW)!!.ammunition
        val rune = RangeWeapon.get(Items.RUNE_CROSSBOW_9185)!!.ammunition
        for (id in listOf(DragonBolts.BOLTS) + DragonBolts.TIPPED + DragonBolts.ENCHANTED) {
            assertTrue(id in zaryte && id !in rune, "$id")
            assertTrue(Ammunition.get(id) != null, "$id has a projectile")
        }
    }

    @Test fun anEnchantedDragonBoltHasItsGemsEffect() {
        val gems = listOf(BoltEffect.OPAL, BoltEffect.JADE, BoltEffect.PEARL, BoltEffect.TOPAZ, BoltEffect.SAPPHIRE, BoltEffect.EMERALD,
            BoltEffect.RUBY, BoltEffect.DIAMOND, BoltEffect.DRAGON, BoltEffect.ONYX)
        assertEquals(gems, DragonBolts.ENCHANTED.map { BoltEffect.forId(it) })
        assertEquals(gems, DragonBolts.ENCHANTED.map { Ammunition.get(it).effect })
        assertEquals(null, BoltEffect.forId(DragonBolts.TIPPED[9]))
    }

    @Test fun evokeMakesTheEffectOfABoltThatHitsCertainAndTheCrossbowMakesItATenthStronger() {
        TestUtils.getMockPlayer("dragonbolts-evoke").use { player ->
            TestUtils.getMockPlayer("dragonbolts-target").use { target ->
                player.equipment.replace(Item(NexIds.ZARYTE_CROSSBOW), EquipmentContainer.SLOT_WEAPON)
                player.equipment.replace(Item(DragonBolts.ENCHANTED[9], 10), EquipmentContainer.SLOT_ARROWS)
                val state = BattleState(player, target)
                state.ammunition = Ammunition.get(DragonBolts.ENCHANTED[9])
                assertEquals(1.1, BoltEffect.power(state))
                state.maximumHit = 40
                state.estimatedHit = 40
                player.skills.setStaticLevel(Skills.HITPOINTS, 99)
                player.skills.lifepoints = 10
                ZaryteCrossbowSpecial().impact(player, target, state) // onyx: 22% more (OSRS's 20%, a tenth stronger), with no roll
                assertEquals(48, state.estimatedHit)
                assertEquals(10 + 48 / 4, player.skills.lifepoints) // healed a quarter of the hit
                player.equipment.replace(Item(Items.RUNE_CROSSBOW_9185), EquipmentContainer.SLOT_WEAPON)
                assertEquals(1.0, BoltEffect.power(state))
            }
        }
    }

    @Test fun aRubyBoltCapsAt100OnEveryTargetAnd110FromTheZaryteCrossbow() { // wiki: Ruby bolts (e), "capped at 100"
        TestUtils.getMockPlayer("dragonbolts-ruby").use { player ->
            TestUtils.getMockPlayer("dragonbolts-ruby-target").use { target ->
                player.equipment.replace(Item(Items.RUNE_CROSSBOW_9185), EquipmentContainer.SLOT_WEAPON)
                player.equipment.replace(Item(Items.RUBY_BOLTS_E_9242, 10), EquipmentContainer.SLOT_ARROWS)
                target.skills.lifepoints = 1000
                val state = BattleState(player, target)
                state.ammunition = Ammunition.get(Items.RUBY_BOLTS_E_9242)
                BoltEffect.RUBY.impact(state)
                assertEquals(100, state.estimatedHit)
                player.equipment.replace(Item(NexIds.ZARYTE_CROSSBOW), EquipmentContainer.SLOT_WEAPON)
                BoltEffect.RUBY.impact(state)
                assertEquals(110, state.estimatedHit)
                target.skills.lifepoints = 300
                BoltEffect.RUBY.impact(state)
                assertEquals(66, state.estimatedHit) // a fifth of what it has left, a tenth stronger, under the cap
            }
        }
    }

    @Test fun theyAreFletchedAt84AndTheGemsTipsGoOnThem() {
        val feather = BoltCraftInfo.fromUnfinishedBoltId(DragonBolts.UNF)!!
        assertEquals(DragonBolts.BOLTS to 84, feather.finishedItemId to feather.level)
        assertEquals(12.0, feather.experience)
        val onyx = GemBoltsCraftInfo.forBolts(DragonBolts.BOLTS, Items.ONYX_BOLT_TIPS_9194)!!
        assertEquals(DragonBolts.TIPPED[9] to 84, onyx.tippedBoltItemId to onyx.level)
        assertEquals(9.4, onyx.experience)
        assertEquals(Items.ONYX_BOLTS_9342, GemBoltsCraftInfo.forBolts(Items.RUNE_BOLTS_9144, Items.ONYX_BOLT_TIPS_9194)!!.tippedBoltItemId)
        assertEquals(null, GemBoltsCraftInfo.forBolts(Items.ADAMANT_BOLTS_9143, Items.ONYX_BOLT_TIPS_9194))
        assertEquals(GemBoltsCraftInfo.ONYX, GemBoltsCraftInfo.forGemId(Items.ONYX_6573)) // the chisel still cuts the gem's own tips
        for ((i, tip) in listOf(45, 9187, 46, 9188, 9189, 9190, 9191, 9192, 9193, 9194).withIndex())
            assertEquals(DragonBolts.TIPPED[i], GemBoltsCraftInfo.forBolts(DragonBolts.BOLTS, tip)!!.tippedBoltItemId)
    }

    @Test fun theGemsEnchantmentTakesItsOwnBoltsFirstThenItsDragonBolts() {
        TestUtils.getMockPlayer("dragonbolts-enchant").use { player ->
            player.skills.setStaticLevel(Skills.MAGIC, 99)
            player.inventory.add(Item(DragonBolts.TIPPED[9], 25), Item(Items.ONYX_BOLTS_9342, 5),
                Item(Items.DEATH_RUNE_560, 10), Item(Items.COSMIC_RUNE_564, 10), Item(Items.FIRE_RUNE_554, 200))
            val onyx = BoltEnchantingInterface.Bolts.ONYX
            fun cast() {
                player.interfaceManager.open(Component(432))
                BoltEnchantingInterface().handle(player, Component(432), 0, onyx.button, 0, 0)
                TestUtils.advanceTicks(2, false)
            }
            cast()
            assertEquals(5, player.inventory.getAmount(Items.ONYX_BOLTS_E_9245))
            assertEquals(25, player.inventory.getAmount(DragonBolts.TIPPED[9]))
            cast()
            assertEquals(10, player.inventory.getAmount(DragonBolts.ENCHANTED[9]))
            assertEquals(15, player.inventory.getAmount(DragonBolts.TIPPED[9]))
        }
    }

    @Test fun theUnfinishedBoltsDropFromTheKingBlackDragonAndMithrilDragons() {
        TestUtils.getMockPlayer("dragonbolts-drops").use { player ->
            for ((npc, range) in listOf(50 to 20..40, 5363 to 15..20)) {
                val got = (0 until 4000).flatMap { NPCDefinition.forId(npc).dropTables.table.roll(player) }.filter { it.id == DragonBolts.UNF }
                assertTrue(got.isNotEmpty(), "$npc drops them")
                assertTrue(got.all { it.amount in range }, "$npc: ${got.map { it.amount }}")
            }
        }
    }

    @Test fun theBotsSellThemOnlyAsEarnedGear() {
        for (id in listOf(DragonBolts.UNF, DragonBolts.BOLTS) + DragonBolts.TIPPED + DragonBolts.ENCHANTED)
            assertEquals(Classes.Kind.EARNED, Classes.kind(id), "${ItemDefinition.forId(id).name}")
        assertEquals(Classes.Kind.COMMODITY, Classes.kind(Items.DRAGON_BOLTS_9341)) // dragonstone-tipped runite, made from shop goods
    }

    /**
     * The Stats tab's Fletching guide lists them under Bolts, after onyx at 73:
     * clientscript 980 returns a row's level, icon and name by sub-menu (2, the bolts) and index (Edits.kt's GUIDE_ROWS).
     */
    @Test fun theFletchingGuideListsThemAt84AfterTheOnyxBolts() {
        val rows = guideRows(980, 2)
        assertEquals(Triple(73, Items.ONYX_BOLTS_9342, "Onyx-tipped runite bolt"), rows[22])
        val gems = listOf("Opal", "Jade", "Pearl", "Red topaz", "Sapphire", "Emerald", "Ruby", "Diamond", "Dragonstone", "Onyx")
        assertEquals(listOf(Triple(84, DragonBolts.BOLTS, "Dragon bolt")) + gems.mapIndexed { i, gem -> Triple(84, DragonBolts.TIPPED[i], "$gem-tipped dragon bolt") }, rows.drop(23))
    }
}

/** A skill guide's sub-menu [submenu] of clientscript [script] (SkillGuideTest's [guide]). */
internal fun guideRows(script: Int, submenu: Int): List<Triple<Any, Any, Any>> = guide(script).getValue(submenu)
