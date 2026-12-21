package tests

import TestUtils
import content.data.EnchantedJewellery
import content.data.Quests
import content.interfaces.FairyRing
import content.skill.slayer.SlayerEquipmentFlags
import core.api.getVarp
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.container.impl.EquipmentContainer
import core.game.event.FairyRingDialEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import core.game.world.map.Location
import com.moandjiezana.toml.Toml
import core.game.system.config.ServerConfigParser
import platform.scaling.Preset
import content.item.ItemOps
import content.skill.slayer.SlayerHelmetRing
import content.travel.FairyRingLastDestination
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.io.File

/**
 * The slayer helmet with a ring of slaying in it, and the fairy rings' Last-destination. The cache must hold
 * server/tools/cache Edits.kt (`just cache-edit`).
 */
class MagicTravelTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            SlayerHelmetRing.Listener().defineListeners()
            FairyRingLastDestination.Listener().defineListeners()
            content.area.zanaris.FairyRingPlugin().defineListeners()
            for (quest in listOf(content.quest.lostcity.LostCity(), content.quest.naturespirit.NatureSpiritQuest())) {
                core.game.node.entity.player.link.quest.QuestRepository.register(quest.newInstance(null) as core.game.node.entity.player.link.quest.Quest)
            }
        }
    }

    @Test fun eternalRingGoesIntoTheHelmetAndCannotBeToppedUpOrDuplicated() {
        TestUtils.getMockPlayer("eternalhelm").use { p ->
            val eternal = content.skill.slayer.SuperiorItems.ETERNAL_RING
            p.inventory.add(Item(eternal), Item(Items.SLAYER_HELMET_13263), Item(Items.RING_OF_SLAYING8_13281))
            Assertions.assertTrue(InteractionListeners.run(p.inventory[0], p.inventory[1], IntType.ITEM, p))
            val helm = p.inventory[1]
            Assertions.assertEquals(SlayerHelmetRing.ETERNAL, helm.charge)
            Assertions.assertTrue(InteractionListeners.run(p.inventory[2], helm, IntType.ITEM, p))
            Assertions.assertEquals(Items.RING_OF_SLAYING8_13281, p.inventory[2].id)
            Assertions.assertEquals(listOf(eternal), SlayerHelmetRing.rings(helm.charge))
            SlayerHelmetRing.disassemble(p, helm)
            Assertions.assertEquals(1, p.inventory.getAmount(eternal))
            Assertions.assertEquals(1, p.inventory.getAmount(Items.SLAYER_HELMET_13263))
        }
    }

    @Test fun ringOnHelmetCarriesItsChargesAndComesBackOut() {
        val player = TestUtils.getMockPlayer("helm-combine")
        player.inventory.add(Item(Items.RING_OF_SLAYING5_13284), Item(Items.SLAYER_HELMET_13263))
        Assertions.assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
        val helm = player.inventory[1]
        Assertions.assertEquals(SlayerHelmetRing.HELM, helm.id)
        Assertions.assertEquals(5, helm.charge)
        Assertions.assertNull(player.inventory[0], "the ring went into the helmet")

        InteractionListeners.run(SlayerHelmetRing.HELM, IntType.ITEM, "disassemble", player, helm)
        Assertions.assertEquals(Items.SLAYER_HELMET_13263, player.inventory[1].id)
        Assertions.assertEquals(Items.RING_OF_SLAYING5_13284, player.inventory[0].id, "the ring back with its charges")
    }

    @Test fun helmetIsASlayerHelmetWithTheRingsOptions() {
        val def = ItemDefinition.forId(SlayerHelmetRing.HELM)
        Assertions.assertEquals("Slayer helmet (ring)", def.name)
        Assertions.assertEquals(EquipmentContainer.SLOT_HAT, def.getConfiguration("equipment_slot", -1))
        // every option the client lists has its handler
        for (name in (ItemOps.options(def.id, ItemOps.WORN) + ItemOps.options(def.id, ItemOps.BACKPACK)).map(ItemOps::name) + def.options.filterNotNull() - "Wear" - "Drop" - "drop") {
            Assertions.assertNotNull(InteractionListeners.get(def.id, IntType.ITEM.ordinal, name), name)
        }
        val teleports = listOf("Teleport>Task master") + SlayerHelmetRing.PLACES.drop(1).map { "Teleport>$it" }
        val wornTeleports = teleports.map(ItemOps::name)
        Assertions.assertEquals(listOf("Check", "Get new task") + wornTeleports, ItemOps.options(def.id, ItemOps.WORN), "worn, each place its own option, Sumona's slot Task master")
        Assertions.assertEquals(teleports + "Get new task" + "Remove gem", ItemOps.options(def.id, ItemOps.BACKPACK))
        Assertions.assertEquals(listOf("Check", "Get new task") + SlayerHelmetRing.PLACES, ItemOps.options(Items.RING_OF_SLAYING3_13286, ItemOps.WORN), "the ring keeps Sumona")

        val player = TestUtils.getMockPlayer("helm-flags")
        player.setAttribute("slayer-manager", content.skill.slayer.SlayerManager(player))
        player.equipment.replace(Item(SlayerHelmetRing.HELM, 1, 3), EquipmentContainer.SLOT_HAT)
        SlayerEquipmentFlags.updateFlags(player)
        Assertions.assertTrue(SlayerEquipmentFlags.hasNosePeg(player) && SlayerEquipmentFlags.hasSpinyHelmet(player), "a slayer helmet's protections")
    }

    @Test fun wornTeleportUsesAChargeAndTheLastLeavesTheGem() {
        val player = TestUtils.getMockPlayer("helm-teleport")
        player.location = Location.create(3222, 3218, 0)
        player.equipment.replace(Item(SlayerHelmetRing.HELM, 1, 2), EquipmentContainer.SLOT_HAT)
        val opcodes = intArrayOf(155, 196, 124, 199, 234, 168, 166, 64)
        val tower = opcodes[(0 until 8).first { ItemOps.option(SlayerHelmetRing.HELM, ItemOps.WORN, it) == "Slayer Tower" }]

        ItemOps.click(player, player.equipment, ItemOps.WORN, tower, EquipmentContainer.SLOT_HAT)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(EnchantedJewellery.RING_OF_SLAYING.locations[1], player.location)
        Assertions.assertEquals(1, player.equipment[EquipmentContainer.SLOT_HAT].charge)

        player.location = Location.create(3222, 3218, 0)
        ItemOps.click(player, player.equipment, ItemOps.WORN, tower, EquipmentContainer.SLOT_HAT)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(EnchantedJewellery.RING_OF_SLAYING.locations[1], player.location)
        Assertions.assertEquals(Items.SLAYER_HELMET_13263, player.equipment[EquipmentContainer.SLOT_HAT].id, "the last charge leaves it plain")
        Assertions.assertTrue(player.inventory.contains(Items.ENCHANTED_GEM_4155, 1))
    }

    @Test fun ringsTopTheHelmetUpToAHundred() {
        val player = TestUtils.getMockPlayer("helm-topup")
        player.inventory.add(Item(SlayerHelmetRing.HELM, 1, 90), Item(Items.RING_OF_SLAYING2_13287), Item(Items.RING_OF_SLAYING8_13281))
        val helm = player.inventory[0]
        Assertions.assertTrue(InteractionListeners.run(player.inventory[1], helm, IntType.ITEM, player))
        Assertions.assertEquals(92, helm.charge)
        Assertions.assertNull(player.inventory[1], "a ring whose charges all fit is used up")

        InteractionListeners.run(player.inventory[2], helm, IntType.ITEM, player)
        Assertions.assertEquals(100, helm.charge)
        Assertions.assertNull(player.inventory[2], "all eight fit: 92 + 8")
        player.inventory.add(Item(Items.RING_OF_SLAYING8_13281))
        InteractionListeners.run(player.inventory[1], helm, IntType.ITEM, player)
        Assertions.assertEquals(100, helm.charge, "full: no more")
        Assertions.assertEquals(Items.RING_OF_SLAYING8_13281, player.inventory[1].id, "the ring kept whole")

        helm.charge = 97
        InteractionListeners.run(player.inventory[1], helm, IntType.ITEM, player)
        Assertions.assertEquals(100, helm.charge)
        Assertions.assertEquals(Items.RING_OF_SLAYING5_13284, player.inventory[1].id, "the ring keeps what didn't fit")
    }

    @Test fun helmetTellsItsChargesAndGivesThemBackAsRings() {
        val player = TestUtils.getMockPlayer("helm-charges")
        player.inventory.add(Item(SlayerHelmetRing.HELM, 1, 20))
        Assertions.assertEquals("A slayer helmet with a ring of slaying set in it. It has 20 teleport charges.", SlayerHelmetRing.examine(player, SlayerHelmetRing.HELM))
        Assertions.assertNull(SlayerHelmetRing.examine(player, Items.SLAYER_HELMET_13263))

        InteractionListeners.run(SlayerHelmetRing.HELM, IntType.ITEM, "disassemble", player, player.inventory[0])
        Assertions.assertEquals(Items.SLAYER_HELMET_13263, player.inventory[0].id)
        Assertions.assertTrue(SlayerHelmetRing.examine(player, Items.SLAYER_HELMET_13263)!!.contains("without a ring"))
        Assertions.assertEquals(listOf(Items.RING_OF_SLAYING8_13281, Items.RING_OF_SLAYING8_13281, Items.RING_OF_SLAYING4_13285), (1..3).map { player.inventory[it].id })
    }

    @Test fun lastDestinationIsTheLastCodeDialled() {
        val player = TestUtils.getMockPlayer("fairy-last")
        player.location = Location.create(3222, 3218, 0)
        FairyRingLastDestination.Login().login(player)
        Assertions.assertEquals(0, FairyRingLastDestination.varpValue(FairyRingLastDestination.last(player)))

        player.savedData.globalData.setTravelLog(FairyRing.DKR.ordinal)
        player.dispatch(FairyRingDialEvent(FairyRing.DKR))
        Assertions.assertEquals(FairyRing.DKR, FairyRingLastDestination.last(player))
        // D = 3, K = 2, R = 2
        Assertions.assertEquals(1 + 3 + 4 * 2 + 16 * 2, getVarp(player, FairyRingLastDestination.VARP))

        player.dispatch(FairyRingDialEvent(FairyRing.CKR))
        Assertions.assertEquals(FairyRing.DKR, FairyRingLastDestination.last(player), "a code that took the player nowhere isn't kept")

        Assertions.assertNotNull(InteractionListeners.get(12095, IntType.SCENERY.ordinal, "last-destination"))
        FairyRingLastDestination.travel(player)
        TestUtils.advanceTicks(5, false)
        Assertions.assertEquals(Location.create(3222, 3218, 0), player.location, "no fairy magic without the staff and the quest")

        // the rings open with the Godfather's permission in Fairytale II (FairytaleII.ringsUnlocked)
        player.questRepository.setStageNonmonotonic(player.questRepository.getQuest(Quests.FAIRYTALE_II_CURE_A_QUEEN), content.quest.fairytale.FairytaleII.PERMISSION)
        player.equipment.replace(Item(Items.DRAMEN_STAFF_772), EquipmentContainer.SLOT_WEAPON)
        FairyRingLastDestination.travel(player)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(FairyRing.DKR.tile, player.location)
    }

    @Test fun everyFairyRingHasTheOption() {
        // Edits.kt's FAIRY_RINGS and the listener's agree, and the cache holds the option
        val edits = File("tools/cache/src/Edits.kt").readText().substringAfter("val FAIRY_RINGS = listOf(").substringBefore(")")
        Assertions.assertEquals(FairyRingLastDestination.RINGS.toSet(), Regex("\\d+").findAll(edits).map { it.value.toInt() }.toSet())
        for (id in FairyRingLastDestination.RINGS) {
            // Zanaris' main ring's Use is its dials; every other ring has OSRS's Configure for them
            val options = if (id == 12128) listOf("Use", "Last-destination", null) else listOf("Use", "Last-destination", "Configure")
            Assertions.assertEquals(options, SceneryDefinition.forId(id).options.take(3), "loc $id")
            if (id != 12128) Assertions.assertNotNull(InteractionListeners.get(id, IntType.SCENERY.ordinal, "configure"), "loc $id")
        }
    }

    /** fairy_rings_no_staff is Express's alone: there the Godfather's permission is all a ring asks. */
    @Test fun aRingNeedsNoStaffOnExpressOnly() {
        fun <T> with(preset: String, block: () -> T): T =
            try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }
        val needed = listOf("authentic", "classic", "express", "research").associateWith { p -> with(p) { content.area.zanaris.FairyMagic.staffNeeded() } }
        Assertions.assertEquals(mapOf("authentic" to true, "classic" to true, "express" to false, "research" to true), needed)

        val player = TestUtils.getMockPlayer("fairy-nostaff")
        Assertions.assertFalse(with("express") { content.area.zanaris.FairyMagic.check(player) }, "the rings are inert before the Godfather's permission")
        player.questRepository.setStageNonmonotonic(player.questRepository.getQuest(Quests.FAIRYTALE_II_CURE_A_QUEEN), content.quest.fairytale.FairytaleII.PERMISSION)
        Assertions.assertFalse(with("authentic") { content.area.zanaris.FairyMagic.check(player) })
        Assertions.assertTrue(with("express") { content.area.zanaris.FairyMagic.check(player) })
        player.equipment.replace(Item(Items.DRAMEN_STAFF_772), EquipmentContainer.SLOT_WEAPON)
        Assertions.assertTrue(with("authentic") { content.area.zanaris.FairyMagic.check(player) })
    }
}
