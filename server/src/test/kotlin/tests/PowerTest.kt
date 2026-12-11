package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.skill.slayer.Master
import content.skill.slayer.SlayerManager
import content.skill.slayer.Tasks
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.drop.NPCDropTables
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import content.system.CollectorItems
import content.system.Collectors
import content.skill.herblore.Overload
import content.item.Defenders
import content.item.Warlords
import platform.scaling.Power
import platform.scaling.Preset
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.SkillcapeFunctions
import content.skill.slayer.Capability
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.SlayerRewards
import content.skill.slayer.Superiors
import content.item.Toolbelt
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** The qol_power dial (platform.scaling.Power; rule Q2): on in every preset; an operator's off switch, and off, each power feature does nothing. */
class PowerTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val HERE: Location = Location.create(3222, 3218, 0)
    }

    private val player = TestUtils.getMockPlayer("power")

    /** The test world with the dial off, then as it was. */
    private fun <T> off(block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"express\"\nqol_power = false")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    private fun drop(item: Item) = NPCDropTables(NPC(NPCs.LESSER_DEMON_82, HERE).definition).createDrop(item, player, NPC(NPCs.LESSER_DEMON_82, HERE), HERE)

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.equipment.clear()
        player.removeAttribute("academy:collectors")
        player.removeAttribute("academy:slayer-rewards")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.location = HERE
    }

    @Test fun theDialIsOnInEveryPresetAndAnOperatorCanTurnItOff() {
        val on = listOf("authentic", "classic", "express", "research").associateWith { preset ->
            try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); Power.on } finally { Preset.apply(ServerConfigParser.tomlData!!) }
        }
        assertEquals(mapOf("authentic" to true, "classic" to true, "express" to true, "research" to true), on)
        off { assertFalse(Power.on) }
    }

    @Test fun overloadsCantBeMixedOrDrunk() {
        player.skills.setStaticLevel(Skills.HITPOINTS, 99)
        player.skills.lifepoints = 99
        assertNull(Overload.refusal(player))
        off {
            assertEquals("The overload has no power in this world.", Overload.refusal(player))
            assertFalse(Overload.mix(player, 4))
        }
    }

    @Test fun noSuperiorComes() {
        SlayerRewards.of(player).unlocks.add(Capability.BIGGER_AND_BADDER.name)
        val slayer = SlayerManager.getInstance(player)
        slayer.master = Master.DURADEL
        slayer.task = Tasks.ABYSSAL_DEMONS
        slayer.amount = 10
        val demon = NPC.create(1615, Location(3100, 3500, 0)).also { it.isRespawn = false; it.init() }
        off { assertNull(Superiors.roll(player, demon, oneIn = 1)) }
        assertNotNull(Superiors.roll(player, demon, oneIn = 1)?.also { it.clear() })
    }

    @Test fun slayerMonstersAreFinishedByHand() {
        SlayerRewards.of(player).unlocks.add(Capability.GARGOYLE_SMASHER.name)
        player.inventory.add(Item(Items.ROCK_HAMMER_4162))
        assertTrue(Capability.finish(player, Capability.GARGOYLE_SMASHER, Items.ROCK_HAMMER_4162, false, "smashed"))
        off { assertFalse(Capability.finish(player, Capability.GARGOYLE_SMASHER, Items.ROCK_HAMMER_4162, false, "smashed")) }
    }

    @Test fun aKillsCoinsFall() {
        SlayerRewards.of(player).unlocks.add(Capability.GOLD_ACCUMULATOR.name)
        off { drop(Item(Items.COINS_995, 40)) }
        assertEquals(0, player.inventory.getAmount(Items.COINS_995))
    }

    @Test fun containersStoreButCollectAndConvertNothing() {
        player.inventory.add(Item(CollectorItems.BONECRUSHER), Item(CollectorItems.MINING_BAG))
        GearTiers.setTier(player, Gear.BONECRUSHER, 1)
        GearTiers.setTier(player, Gear.MINING_BAG, 3)
        val prayer = player.skills.getExperience(Skills.PRAYER)
        off {
            drop(Item(Items.BONES_526))
            drop(Item(Items.COAL_453))
            assertEquals(prayer, player.skills.getExperience(Skills.PRAYER), "the bones drop")
            assertEquals(0, Collectors.of(player).coal.amount(Items.COAL_453), "the coal drops")
            assertEquals(1, Collectors.of(player).coal.add(Items.COAL_453, 1), "the bag still holds coal put in it")
            assertTrue(Collectors.examine(player, CollectorItems.BONECRUSHER)!!.endsWith(Power.INERT))
        }
    }

    @Test fun theMaxCapeIsATrimmedSkillcapeWithNoEffects() {
        val trimmed = ItemDefinition.forId(Items.ATTACK_CAPET_9748).getConfiguration<IntArray>(ItemConfigParser.BONUS)
        player.equipment.replace(Item(MaxCape.CAPE), EquipmentContainer.SLOT_CAPE)
        assertTrue(SkillcapeFunctions.wears(player, Skills.ATTACK))
        off {
            assertArrayEquals(trimmed, MaxCape.capeBonus())
            assertArrayEquals(IntArray(15), MaxCape.hoodBonus())
            assertFalse(SkillcapeFunctions.wears(player, Skills.ATTACK))
        }
    }

    @Test fun runeIsTheTopDefender() {
        val rune = Defenders.CHAIN.indexOf(Items.RUNE_DEFENDER_8850)
        assertEquals(Defenders.DRAGON, Defenders.next(rune))
        player.inventory.add(Item(Defenders.DRAGON))
        off {
            assertEquals(Items.RUNE_DEFENDER_8850, Defenders.next(rune))
            assertEquals(Items.RUNE_DEFENDER_8850, Defenders.next(Defenders.DRAGON_INDEX))
            assertFalse((1..2_000).any { Warlords.rollAvernic(player) }, "no avernic")
        }
    }

    @Test fun theDefenceCapeSavesNoOne() {
        player.equipment.replace(Item(Items.DEFENCE_CAPE_9753), EquipmentContainer.SLOT_CAPE)
        player.skills.setStaticLevel(Skills.HITPOINTS, 99)
        player.skills.lifepoints = 5
        off { assertFalse(SkillcapeFunctions.defenceCapeSaves(player)) }
    }

    @Test fun theMasterGardenersWaterRunsDry() {
        GearTiers.setTier(player, Gear.TOOLBELT, 3)
        assertTrue(Toolbelt.holds(player, Items.WATERING_CAN8_5340))
        off { assertFalse(Toolbelt.holds(player, Items.WATERING_CAN8_5340)) }
    }
}
