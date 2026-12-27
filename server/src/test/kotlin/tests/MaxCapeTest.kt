package tests

import MockSession
import TestUtils
import content.data.EnchantedJewellery
import content.skill.slayer.SlayerEquipmentFlags
import content.skill.slayer.SlayerManager
import core.api.getVarp
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import core.game.world.map.Location
import content.item.ItemOps
import content.skill.skillcapes.MaxCape
import content.item.tier90.Tier90
import content.skill.skillcapes.MaxHood
import content.skill.slayer.SlayerHelmetRing
import content.skill.slayer.SuperiorItems
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Max cape's and hood's best-in-slot bonuses, the hood as a slayer helmet (content.skill.skillcapes.MaxHood) and the Rainbow colour. */
class MaxCapeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            MaxCape.configure() // MaxCape.Listener is ItemOptionsTest's, in the same JVM
            MaxHood.Listener().defineListeners()
        }
    }

    @Test fun eternalRingInAHoodCanBeTakenBackOut() {
        TestUtils.getMockPlayer("eternalhood").use { p ->
            p.inventory.add(Item(SuperiorItems.ETERNAL_RING), Item(Items.ATTACK_HOOD_9749, 1, MaxHood.HELMET))
            Assertions.assertTrue(InteractionListeners.run(p.inventory[0], p.inventory[1], IntType.ITEM, p))
            val hood = p.inventory[1]
            Assertions.assertEquals(SlayerHelmetRing.ETERNAL, MaxHood.helmet(hood))
            Assertions.assertEquals(0, p.inventory.getAmount(SuperiorItems.ETERNAL_RING))
            MaxHood.remove(p, hood)
            Assertions.assertEquals(SlayerHelmetRing.HELM, p.inventory[0].id)
            SlayerHelmetRing.disassemble(p, p.inventory[0])
            Assertions.assertEquals(1, p.inventory.getAmount(SuperiorItems.ETERNAL_RING))
            Assertions.assertEquals(1, p.inventory.getAmount(Items.SLAYER_HELMET_13263))
            Assertions.assertEquals(null, MaxHood.helmet(hood))
        }
    }

    private fun bonuses(id: Int): IntArray? = ItemDefinition.forId(id).getConfiguration<IntArray>("bonuses")

    @Test fun capeAndHoodAreBestInSlotInEveryBonus() {
        for ((slot, ours) in listOf(EquipmentContainer.SLOT_CAPE to MaxCape.CAPES, EquipmentContainer.SLOT_HAT to MaxCape.HOODS)) {
            // the Malevolent helm may beat the hood; Daemonheim's gear stays in its dungeons, where no max cape goes
            val others = ItemDefinition.getDefinitions().filter { (id, def) -> id !in ours && id != Tier90.HELM && id !in content.minigame.dungeoneering.Dg.DUNGEON_OBJS && def.getConfiguration("equipment_slot", -1) == slot }.mapNotNull { (id, _) -> bonuses(id)?.let { id to it } }
            Assertions.assertTrue(others.size > 50, "slot $slot")
            for (id in ours) {
                val max = bonuses(id)!!
                for ((other, b) in others) for (i in b.indices) Assertions.assertTrue(max[i] >= b[i], "$id bonus $i ${max[i]} < $other's ${b[i]}")
            }
        }
        Assertions.assertTrue(MaxCape.CAPE_BONUS[3] >= 15 && MaxCape.CAPE_BONUS[8] >= 15, "an imbued god cape's magic attack and defence")
    }

    @Test fun rainbowIsItsOwnCapeAndHood() {
        val rainbow = MaxCape.COLOURS.getValue("Rainbow")
        Assertions.assertEquals("Max cape", ItemDefinition.forId(rainbow).name)
        Assertions.assertEquals("Max hood", ItemDefinition.forId(rainbow + 1).name)
        Assertions.assertTrue("Recolour>Rainbow" in ItemOps.options(MaxCape.CAPE, ItemOps.WORN))
    }

    /** Headgear that hides the head brings its own for dialogue: without it a player who talks there has no face. */
    @Test fun headgearThatHidesTheHeadHasOneForDialogue() {
        val faceless = ItemDefinition.getDefinitions().filter { (id, d) -> id >= 14650 && id != Tier90.HELM /* 2013's own head model is not ported */ && d.getConfiguration("equipment_slot", -1) == EquipmentContainer.SLOT_HAT &&
            d.getConfiguration("remove_head", false) && "Wear" in d.options.orEmpty() && (d.maleWornModelId3 in -1..0 || d.femaleWornModelId3 in -1..0) }
        Assertions.assertEquals(emptyList<String>(), faceless.map { (id, d) -> "$id ${d.name}" })
    }

    @Test fun aHelmetFittedInTheHoodMakesItASlayerHelmetAndComesBackOut() {
        val player = TestUtils.getMockPlayer("maxhood-helmet")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.inventory.add(Item(SlayerHelmetRing.HELM, 1, 5), Item(MaxCape.HOOD))
        Assertions.assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
        val hood = player.inventory.toArray().filterNotNull().single()
        Assertions.assertEquals(5, MaxHood.helmet(hood))
        // worn, it is a slayer helmet: every protection, the black mask's damage and accuracy on task
        player.equipment.replace(hood, EquipmentContainer.SLOT_HAT)
        player.inventory.remove(hood)
        SlayerEquipmentFlags.updateFlags(player)
        Assertions.assertTrue(SlayerEquipmentFlags.hasBlackMask(player) && SlayerEquipmentFlags.hasNosePeg(player) && SlayerEquipmentFlags.hasEarmuffs(player))
        // the ring's teleport from the worn hood uses a charge
        player.location = Location.create(3222, 3218, 0)
        InteractionListeners.run(MaxCape.HOOD, IntType.ITEM, "Slayer Tower", player, player.equipment[EquipmentContainer.SLOT_HAT])
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(EnchantedJewellery.RING_OF_SLAYING.locations[1], player.location)
        Assertions.assertEquals(4, MaxHood.helmet(player.equipment[EquipmentContainer.SLOT_HAT]))
        // Remove helmet in the backpack gives the helmet back with its charges
        val worn = player.equipment[EquipmentContainer.SLOT_HAT]!!
        player.equipment.remove(worn)
        player.inventory.add(Item(worn.id, 1, worn.charge))
        InteractionListeners.run(MaxCape.HOOD, IntType.ITEM, "remove helmet", player, player.inventory[0])
        Assertions.assertNull(MaxHood.helmet(player.inventory[0]))
        Assertions.assertEquals(SlayerHelmetRing.HELM, player.inventory[1]?.id)
        Assertions.assertEquals(4, player.inventory[1]?.charge)
    }

    @Test fun anEternalGemSetInTheHoodsHelmetTeleportsToTheMasterAndComesBackOut() {
        val player = TestUtils.getMockPlayer("maxhood-gem")
        val slayer = SlayerManager(player).also { player.setAttribute("slayer-manager", it) }
        slayer.master = content.skill.slayer.Master.VANNAKA
        slayer.task = content.skill.slayer.Tasks.COWS
        slayer.amount = 10
        player.inventory.add(Item(SuperiorItems.ETERNAL_GEM), Item(MaxCape.HOOD))
        SuperiorItems.setGem(player, player.inventory[0], player.inventory[1])
        Assertions.assertNotNull(player.inventory[0], "an empty hood takes no gem")
        player.inventory.replace(Item(MaxCape.HOOD, 1, MaxHood.HELMET), 1)
        SuperiorItems.setGem(player, player.inventory[0], player.inventory[1])
        Assertions.assertNull(player.inventory[0], "set in the hood's helmet")
        Assertions.assertTrue(player.getAttribute(SuperiorItems.GEM_SET, false))
        Assertions.assertEquals(SuperiorItems.GEM_BIT, core.api.getVarp(player, SuperiorItems.VARP) and SuperiorItems.GEM_BIT, "the client lists Remove gem")
        // the hood's Teleport > Task master: the gem's teleport
        player.location = Location.create(3222, 3218, 0)
        InteractionListeners.run(MaxCape.HOOD, IntType.ITEM, "Task master", player, player.inventory[1])
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(Location(3147, 9914, 0), player.location, "at Vannaka")
        // Remove gem gives it back
        InteractionListeners.run(MaxCape.HOOD, IntType.ITEM, "remove gem", player, player.inventory[1])
        Assertions.assertEquals(SuperiorItems.ETERNAL_GEM, player.inventory[0]?.id)
        Assertions.assertFalse(player.getAttribute(SuperiorItems.GEM_SET, false))
        Assertions.assertEquals(0, core.api.getVarp(player, SuperiorItems.VARP) and SuperiorItems.GEM_BIT, "and hides it again")
    }

    @Test fun aPlainHelmetFitsAndAHoodWithoutOneIsNoHelmet() {
        val player = TestUtils.getMockPlayer("maxhood-plain")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.equipment.replace(Item(MaxCape.HOOD), EquipmentContainer.SLOT_HAT)
        SlayerEquipmentFlags.updateFlags(player)
        Assertions.assertFalse(SlayerEquipmentFlags.hasBlackMask(player), "an empty hood is no helmet")
        player.inventory.add(Item(Items.SLAYER_HELMET_13263), Item(MaxCape.FIRE_HOOD))
        Assertions.assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
        Assertions.assertEquals(0, MaxHood.helmet(player.inventory[1]))
        Assertions.assertNull(player.inventory[0])
    }

    @Test fun aSkillcapeHoodTakesAHelmetCountsAsOneAndGivesItBack() {
        val player = TestUtils.getMockPlayer("attackhood-helmet")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.inventory.add(Item(Items.SLAYER_HELMET_13263), Item(Items.ATTACK_HOOD_9749))
        // the client lists a hood's slayer helmet options only while one holds a helmet (rt4.AcademyItemOps)
        Assertions.assertEquals(0, getVarp(player, SuperiorItems.VARP) and SuperiorItems.HOOD_BIT)
        Assertions.assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
        Assertions.assertEquals(SuperiorItems.HOOD_BIT, getVarp(player, SuperiorItems.VARP) and SuperiorItems.HOOD_BIT)
        val hood = player.inventory.toArray().filterNotNull().single()
        Assertions.assertEquals(Items.ATTACK_HOOD_9749, hood.id, "the same hood, its look kept")
        Assertions.assertEquals(0, MaxHood.helmet(hood))
        player.equipment.replace(hood, EquipmentContainer.SLOT_HAT)
        player.inventory.remove(hood)
        SlayerEquipmentFlags.updateFlags(player)
        Assertions.assertTrue(SlayerEquipmentFlags.hasBlackMask(player) && SlayerEquipmentFlags.hasNosePeg(player) && SlayerEquipmentFlags.hasEarmuffs(player))
        val worn = player.equipment[EquipmentContainer.SLOT_HAT]!!
        player.equipment.remove(worn)
        player.inventory.add(Item(worn.id, 1, worn.charge))
        InteractionListeners.run(Items.ATTACK_HOOD_9749, IntType.ITEM, "remove helmet", player, player.inventory[0])
        Assertions.assertNull(MaxHood.helmet(player.inventory[0]))
        Assertions.assertEquals(Items.SLAYER_HELMET_13263, player.inventory[1]?.id)
        Assertions.assertEquals(0, getVarp(player, SuperiorItems.VARP) and SuperiorItems.HOOD_BIT)
    }

    @Test fun theMaxHoodAndASkillcapeHoodGiveTheHelmetBackWorn() {
        for (hood in listOf(MaxCape.HOOD, Items.ATTACK_HOOD_9749)) {
            val player = TestUtils.getMockPlayer("hood-worn-helmet-$hood")
            player.setAttribute("slayer-manager", SlayerManager(player))
            player.equipment.replace(Item(hood, 1, MaxHood.HELMET + 3), EquipmentContainer.SLOT_HAT)
            Assertions.assertTrue("Remove helmet" in ItemOps.options(hood, ItemOps.WORN), "$hood lists it worn")
            InteractionListeners.run(hood, IntType.ITEM, "remove helmet", player, player.equipment[EquipmentContainer.SLOT_HAT])
            Assertions.assertEquals(hood, player.equipment[EquipmentContainer.SLOT_HAT]?.id, "$hood stays worn")
            Assertions.assertNull(MaxHood.helmet(player.equipment[EquipmentContainer.SLOT_HAT]), "$hood")
            Assertions.assertEquals(SlayerHelmetRing.HELM, player.inventory[0]?.id, "$hood")
            Assertions.assertEquals(3, player.inventory[0]?.charge, "$hood: the ring's charges with it")
        }
    }

    /** Whether the world sent [player] a packet holding [text] (a game message's string): queued packets go out at the tick's end, so flushed first. */
    private fun sent(player: core.game.node.entity.player.Player, text: String): Boolean {
        core.net.packet.PacketWriteQueue.flush()
        return (player.details.session as MockSession).receivedPackets.any { String(it.payload, Charsets.ISO_8859_1).contains(text) }
    }

    @Test fun checkOnTheGemHelmetsAndHoodsShowsTheTaskAndItsMaster() {
        val line = " for Vannaka; only 10 more to go."
        val checks = listOf<Pair<String, (core.game.node.entity.player.Player) -> Unit>>(
            "gem and helmets" to { p -> content.skill.slayer.SlayerItems.check(p) },
            "helmet (ring)" to { p -> SlayerHelmetRing.check(p, Item(SlayerHelmetRing.HELM, 1, 6)) },
            "Attack hood" to { p -> MaxHood.check(p, Item(Items.ATTACK_HOOD_9749, 1, MaxHood.HELMET + 6)) },
        )
        for ((name, check) in checks) {
            val player = TestUtils.getMockPlayer("check-$name")
            val slayer = SlayerManager(player).also { player.setAttribute("slayer-manager", it) }
            slayer.master = content.skill.slayer.Master.VANNAKA
            slayer.task = content.skill.slayer.Tasks.COWS
            slayer.amount = 10
            check(player)
            Assertions.assertTrue(sent(player, line), name)
            if (name != "gem and helmets") Assertions.assertTrue(sent(player, "has 6 teleport charges left."), "$name: and its charges")
        }
    }

    @Test fun taskMasterNeedsARingOrTheGemAndTheGemTakesItsCooldownAway() {
        val player = TestUtils.getMockPlayer("hood-task-master")
        val slayer = SlayerManager(player).also { player.setAttribute("slayer-manager", it) }
        slayer.master = content.skill.slayer.Master.VANNAKA
        slayer.task = content.skill.slayer.Tasks.COWS
        slayer.amount = 10
        player.inventory.add(Item(Items.ATTACK_HOOD_9749, 1, MaxHood.HELMET))
        val lumbridge = Location.create(3222, 3218, 0)
        val vannaka = Location(3147, 9914, 0)
        fun teleport() {
            player.location = lumbridge
            InteractionListeners.run(Items.ATTACK_HOOD_9749, IntType.ITEM, "Task master", player, player.inventory[0])
            TestUtils.advanceTicks(10, false)
        }
        teleport()
        Assertions.assertEquals(lumbridge, player.location, "a plain helmet goes nowhere")
        player.location = lumbridge
        InteractionListeners.run(Items.SLAYER_HELMET_13263, IntType.ITEM, "Task master", player, Item(Items.SLAYER_HELMET_13263))
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(lumbridge, player.location, "nor out of a hood")
        player.inventory.replace(Item(Items.ATTACK_HOOD_9749, 1, MaxHood.HELMET + 3), 0)
        teleport()
        Assertions.assertEquals(vannaka, player.location, "with a ring in it")
        Assertions.assertEquals(3, MaxHood.helmet(player.inventory[0]), "no charge used")
        teleport()
        Assertions.assertEquals(lumbridge, player.location, "then a cooldown")
        player.setAttribute(SuperiorItems.GEM_SET, true)
        player.inventory.replace(Item(Items.ATTACK_HOOD_9749, 1, MaxHood.HELMET), 0)
        teleport()
        Assertions.assertEquals(vannaka, player.location, "the gem alone, and no cooldown")
        Assertions.assertTrue(InteractionListeners.get(Items.ATTACK_HOOD_9749, IntType.ITEM.ordinal, "Sumona") == null, "Sumona's slot is Task master")

        val fresh = TestUtils.getMockPlayer("hood-task-master-none")
        fresh.setAttribute("slayer-manager", SlayerManager(fresh))
        fresh.location = lumbridge
        fresh.inventory.add(Item(Items.ATTACK_HOOD_9749, 1, MaxHood.HELMET + 3))
        InteractionListeners.run(Items.ATTACK_HOOD_9749, IntType.ITEM, "Task master", fresh, fresh.inventory[0])
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(Location(3358, 2993, 0), fresh.location, "no master yet: Sumona")
    }

    @Test fun recolourCarriesTheHelmetInTheHoodWornOrCarried() {
        val player = TestUtils.getMockPlayer("maxhood-recolour")
        player.inventory.add(Item(MaxCape.CAPE), Item(MaxCape.HOOD, 1, MaxHood.HELMET + 7))
        MaxCape.recolour(player, player.inventory[0], "Rainbow")
        val rainbow = MaxCape.COLOURS.getValue("Rainbow")
        Assertions.assertEquals(rainbow, player.inventory[0]?.id)
        Assertions.assertEquals(rainbow + 1, player.inventory[1]?.id)
        Assertions.assertEquals(7, MaxHood.helmet(player.inventory[1]))
        player.equipment.replace(Item(rainbow + 1, 1, MaxHood.HELMET), EquipmentContainer.SLOT_HAT)
        player.inventory.remove(player.inventory[1])
        MaxCape.recolour(player, player.inventory[0], "Blue")
        Assertions.assertEquals(MaxCape.COLOURS.getValue("Blue") + 1, player.equipment[EquipmentContainer.SLOT_HAT]?.id)
        Assertions.assertEquals(0, MaxHood.helmet(player.equipment[EquipmentContainer.SLOT_HAT]))
    }

    @Test fun everyHelmetVariantFitsAndComesBackAndTheRingedOneExaminesWithCharges() {
        val player = TestUtils.getMockPlayer("maxhood-variants")
        player.setAttribute("slayer-manager", SlayerManager(player))
        for (id in intArrayOf(Items.SLAYER_HELMET_E_14636, Items.SLAYER_HELMET_CHARGED_14637)) {
            player.inventory.clear()
            player.inventory.add(Item(id), Item(MaxCape.HOOD))
            Assertions.assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
            Assertions.assertEquals(0, MaxHood.helmet(player.inventory[1]))
            MaxHood.remove(player, player.inventory[1])
            Assertions.assertEquals(id, player.inventory[0]?.id, "the same helmet comes back")
        }
        player.inventory.clear()
        player.inventory.add(Item(SlayerHelmetRing.HELM, 1, 12), Item(MaxCape.HOOD))
        Assertions.assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
        Assertions.assertTrue(MaxHood.examine(player, MaxCape.HOOD)!!.endsWith("12 teleport charges."))
    }
}
