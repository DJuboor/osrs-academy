package tests

import TestUtils
import content.skill.slayer.SlayerManager
import content.skill.smithing.Bar
import content.skill.smithing.SmeltingPulse
import content.data.Quests
import core.api.setQuestStage
import core.api.EquipmentSlot
import core.cache.def.impl.ItemDefinition
import core.game.global.action.EquipHandler
import core.game.global.action.PickupHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.GroundItemManager
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.drop.NPCDropTables
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import content.system.CollectorItems
import content.system.CollectorListeners
import content.system.Collectors
import content.system.CollectorsSave
import content.system.LootingBag
import content.system.LootingBagInterface
import content.system.MiningBag
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.io.File

/**
 * Wolf Whistle for the quest registry, worth no quest points: the real one's point would raise every later test's
 * available quest points (MagicTravelTest's Fairytale I requirement counts them).
 */
private class WolfWhistleStub : Quest(Quests.WOLF_WHISTLE, 146, 145, 0, 1, 0, 1, 2) {
    override fun newInstance(`object`: Any?): Quest = this
}

/** The mining bag, bonecrusher, charm collector and looting bag (content.system), and their Slayer point prices. */
class CollectorsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            CollectorListeners().defineListeners()
            QuestRepository.register(WolfWhistleStub())
        }
        val WILDERNESS: Location = Location.create(3100, 3600, 0)
        val LUMBRIDGE: Location = Location.create(3222, 3218, 0)
    }

    private val player = TestUtils.getMockPlayer("collectors")
    private val c get() = Collectors.of(player)

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.bank.clear()
        player.equipment.clear()
        player.removeAttribute("academy:collectors")
        player.removeAttribute("academy:slayer-rewards")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.location = LUMBRIDGE
    }

    /** [item] dropped at the player's feet and picked up again, as PickupHandler takes it. */
    private fun pickUp(item: Item) = PickupHandler.take(player, GroundItemManager.create(item, player.location, player))

    private fun option(id: Int, option: String) =
        InteractionListeners.run(id, IntType.ITEM, option, player, player.inventory.toArray().first { it?.id == id }!!)

    /** A drop from [npc]'s table for the player, as NPCDropTables.drop makes one. */
    private fun drop(npc: Int, item: Item) = NPCDropTables(NPC(npc, LUMBRIDGE).definition).createDrop(item, player, NPC(npc, LUMBRIDGE), LUMBRIDGE)

    @Test fun miningBagHoldsOsrsCoalThenGemsOnceUpgraded() {
        Assertions.assertEquals(27, c.coal.add(Items.COAL_453, 40))
        player.equipment.add(Item(Items.SMITHING_CAPE_9795))
        Assertions.assertEquals(9, c.coal.add(Items.COAL_453, 40), "36 with a Smithing cape worn")
        Assertions.assertEquals(0, c.gems.add(Items.UNCUT_RUBY_1619, 5), "no gems before the upgrade")
        c.gemBag = true
        Assertions.assertEquals(60, c.gems.add(Items.UNCUT_RUBY_1619, 100))
        Assertions.assertEquals(60, c.gems.add(Items.UNCUT_DRAGONSTONE_1631, 100))
        for (gem in intArrayOf(Items.UNCUT_OPAL_1625, Items.UNCUT_JADE_1627, Items.UNCUT_RED_TOPAZ_1629, Items.UNCUT_ONYX_6571)) {
            Assertions.assertEquals(1, c.gems.add(gem, 1), "every uncut gem: ${Item(gem).name}")
        }
        Assertions.assertEquals(0, c.gems.add(Items.OPAL_1609, 1), "cut gems stay out")
    }

    @Test fun minedCoalAndGemsGoInACarriedBag() {
        Assertions.assertEquals(1, MiningBag.collect(player, Items.COAL_453, 1), "no bag carried")
        player.inventory.add(Item(CollectorItems.MINING_BAG))
        GearTiers.setTier(player, Gear.MINING_BAG, 1)
        Assertions.assertEquals(0, MiningBag.collect(player, Items.COAL_453, 1), "mined coal goes in from the first tier")
        Assertions.assertEquals(1, MiningBag.collect(player, Items.UNCUT_SAPPHIRE_1623, 1), "gems need the gem bag")
        GearTiers.setTier(player, Gear.MINING_BAG, 2)
        Assertions.assertEquals(0, MiningBag.collect(player, Items.UNCUT_SAPPHIRE_1623, 1))
        Assertions.assertEquals(1, c.coal.amount(Items.COAL_453))
        Assertions.assertEquals(1, c.gems.amount(Items.UNCUT_SAPPHIRE_1623))
    }

    @Test fun smeltingDrawsCoalFromACarriedBag() {
        player.skills.setStaticLevel(Skills.SMITHING, 99)
        player.skills.setLevel(Skills.SMITHING, 99)
        player.inventory.add(Item(Items.IRON_ORE_440, 1), Item(Items.COAL_453, 1), Item(CollectorItems.MINING_BAG))
        c.coal.add(Items.COAL_453, 5)
        val pulse = SmeltingPulse(player, null, Bar.STEEL, 1)
        Assertions.assertTrue(pulse.checkRequirements(), "one coal in the inventory and five in the bag make a steel bar")
        repeat(5) { pulse.reward() }
        Assertions.assertTrue(player.inventory.containsItem(Item(Items.STEEL_BAR_2353)))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.COAL_453), "the inventory's coal goes first")
        Assertions.assertEquals(4, c.coal.amount(Items.COAL_453))
        player.inventory.remove(Item(CollectorItems.MINING_BAG))
        player.inventory.add(Item(Items.IRON_ORE_440, 1))
        Assertions.assertFalse(SmeltingPulse(player, null, Bar.STEEL, 1).checkRequirements(), "the bag's coal only counts while carried")
    }

    @Test fun tiersAreBoughtInOrderOnceEach() {
        val slayer = SlayerManager.getInstance(player)
        slayer.slayerPoints = 60_000
        GearTiers.unlock(player, Gear.MINING_BAG)
        Assertions.assertTrue(player.inventory.containsItem(Item(CollectorItems.MINING_BAG)))
        Assertions.assertFalse(c.gemBag)
        GearTiers.unlock(player, Gear.MINING_BAG)
        Assertions.assertTrue(c.gemBag, "the second tier is the gem bag")
        GearTiers.unlock(player, Gear.MINING_BAG)
        Assertions.assertEquals("Your mining bag is fully upgraded.", GearTiers.unlock(player, Gear.MINING_BAG))
        Assertions.assertEquals(60_000 - 600 - 300 - 300, slayer.slayerPoints)
        Assertions.assertEquals(1, player.inventory.getAmount(CollectorItems.MINING_BAG), "one bag, upgraded in place")
    }

    @Test fun bonecrusherNecklaceRestoresPrayer() {
        player.inventory.add(Item(CollectorItems.BONECRUSHER))
        GearTiers.setTier(player, Gear.BONECRUSHER, 3)
        player.skills.setStaticLevel(Skills.PRAYER, 50)
        player.skills.prayerPoints = 10.0
        drop(NPCs.LESSER_DEMON_82, Item(Items.BIG_BONES_532))
        Assertions.assertEquals(12.0, player.skills.prayerPoints, "big bones restore 2")
    }

    @Test fun bonecrusherNecklaceIsWornInTheAmuletSlotAndCrushesFromThere() {
        val crusher = Item(CollectorItems.BONECRUSHER)
        Assertions.assertEquals(2, crusher.definition.getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1), "the amulet slot")
        GearTiers.setTier(player, Gear.BONECRUSHER, 2)
        Assertions.assertFalse(InteractionListeners.run(crusher.id, player, crusher, true), "not before the necklace tier")
        GearTiers.setTier(player, Gear.BONECRUSHER, 3)
        Assertions.assertTrue(InteractionListeners.run(crusher.id, player, crusher, true))
        player.equipment.replace(crusher, 2)
        player.skills.setStaticLevel(Skills.PRAYER, 50)
        player.skills.prayerPoints = 10.0
        drop(NPCs.LESSER_DEMON_82, Item(Items.BIG_BONES_532))
        Assertions.assertEquals(12.0, player.skills.prayerPoints, "worn, it still crushes and restores")
        player.equipment.clear()
    }

    @Test fun aKillsDropsTakenByContainersAreToldToTheClientAsItsLoot() {
        player.inventory.add(Item(CollectorItems.BONECRUSHER))
        content.system.ContainerLoot.start(player)
        drop(NPCs.LESSER_DEMON_82, Item(Items.BIG_BONES_532))
        drop(NPCs.LESSER_DEMON_82, Item(Items.COINS_995, 30))
        Assertions.assertEquals("academy-loot:${LUMBRIDGE.x},${LUMBRIDGE.y},${LUMBRIDGE.z}|${Items.BIG_BONES_532}:1",
            content.system.ContainerLoot.end(player, LUMBRIDGE), "the crushed bones, not the coins on the ground")
        content.system.ContainerLoot.start(player)
        drop(NPCs.LESSER_DEMON_82, Item(Items.COINS_995, 30))
        Assertions.assertNull(content.system.ContainerLoot.end(player, LUMBRIDGE), "nothing taken, nothing sent")
        drop(NPCs.LESSER_DEMON_82, Item(Items.BIG_BONES_532))
        Assertions.assertNull(content.system.ContainerLoot.end(player, LUMBRIDGE), "outside a kill's drops")
        val man = NPC(NPCs.MAN_1, LUMBRIDGE)
        Assertions.assertEquals("academy-pickpocket:Man|${man.definition.combatLevel}|${Items.COINS_995}:3",
            content.system.ContainerLoot.pickpocket(player, man, listOf(Item(Items.COINS_995, 3))), "a pickpocket's takings, under the NPC")
    }

    @Test fun thievingReportsEmptyPocketsAndStunsSeparatelyFromLoot() {
        val man = NPC(NPCs.MAN_1, LUMBRIDGE)
        with(content.system.ContainerLoot) {
            Assertions.assertEquals("academy-thieving:pick|0|Man", pickpocket(player, man, emptyList()))
            Assertions.assertEquals("academy-thieving:pick|4|Man", caught(player, man, 4))
            Assertions.assertEquals("academy-thieving:stall|0|Silk stall", stall(player, "Silk stall"))
            Assertions.assertEquals("academy-thieving:chest|0|Chest", chest(player, "Chest"))
            Assertions.assertTrue(internal(caught(player, man, 5)))
        }
    }

    @Test fun bonecrusherNecklaceIsWornWithPrayerBonuses() {
        val item = Item(CollectorItems.BONECRUSHER)
        player.inventory.add(item)
        GearTiers.setTier(player, Gear.BONECRUSHER, 3)
        EquipHandler().handleEquip(player, player.inventory.toArray().first { it?.id == item.id }!!)
        Assertions.assertEquals(CollectorItems.BONECRUSHER, player.equipment.get(EquipmentSlot.NECK.ordinal)?.id, "worn in the amulet slot")
        Assertions.assertEquals(listOf(0, 0, 0, 0, 0, 2, 2, 2, 2, 2, 2, 0, 8), player.properties.bonuses.take(13), "+2 each defence, +8 Prayer, no attack")
    }

    @Test fun bonecrusherBuriesBonesAndTheUpgradeScattersDemonsAshes() {
        val prayer = { player.skills.getExperience(Skills.PRAYER) }
        drop(NPCs.LESSER_DEMON_82, Item(Items.BONES_526))
        Assertions.assertEquals(0.0, prayer(), "no bonecrusher carried")
        player.inventory.add(Item(CollectorItems.BONECRUSHER))
        drop(NPCs.LESSER_DEMON_82, Item(Items.BONES_526))
        val bones = prayer()
        Assertions.assertTrue(bones > 0, "crushed for the bones' XP")
        drop(NPCs.LESSER_DEMON_82, Item(Items.ASHES_592))
        Assertions.assertEquals(bones, prayer(), "ashes need the upgrade")
        c.ashes = true
        drop(NPCs.LESSER_DEMON_82, Item(Items.ASHES_592))
        val ashes = prayer() - bones
        Assertions.assertEquals(25 / 4.5, ashes / bones, 0.01, "a lesser demon's ashes are OSRS's vile ashes: 25 XP to the bones' 4.5")
        drop(NPCs.MAN_1, Item(Items.ASHES_592))
        Assertions.assertEquals(bones + ashes, prayer(), "only demons' ashes")
        c.crushing = false
        drop(NPCs.LESSER_DEMON_82, Item(Items.BONES_526))
        Assertions.assertEquals(bones + ashes, prayer(), "Activity off")
    }

    @Test fun bonecrusherSaysWhatItDoesAtItsUpgrade() {
        player.inventory.add(Item(CollectorItems.BONECRUSHER))
        Assertions.assertEquals("Crushes the bones of the monsters you kill.", Collectors.examine(player, CollectorItems.BONECRUSHER))
        option(CollectorItems.BONECRUSHER, "activity")
        Assertions.assertEquals("Your bonecrusher will no longer crush bones.", c.activityMessage())
        c.ashes = true
        Assertions.assertEquals("Your bonecrusher will no longer crush bones or scatter demons' ashes.", c.activityMessage())
        option(CollectorItems.BONECRUSHER, "activity")
        Assertions.assertEquals("Your bonecrusher will now crush bones and scatter demons' ashes.", c.activityMessage())
        Assertions.assertTrue("ashes" in Collectors.examine(player, CollectorItems.BONECRUSHER)!!)
    }

    @Test fun charmsPickedUpGoInTheCollectorAsDropsDo() {
        setQuestStage(player, Quests.WOLF_WHISTLE, 100)
        player.inventory.add(Item(CollectorItems.CHARM_COLLECTOR))
        GearTiers.setTier(player, Gear.CHARM_COLLECTOR, 1) // picked-up charms go in from the first tier; drops wait for the magnet
        pickUp(Item(Items.GOLD_CHARM_12158, 3))
        Assertions.assertEquals(3, c.charms.amount(Items.GOLD_CHARM_12158))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.GOLD_CHARM_12158))
        c.charmXp = true
        c.convertCharms = true
        pickUp(Item(Items.BLUE_CHARM_12163))
        Assertions.assertTrue(player.skills.getExperience(Skills.SUMMONING) > 0, "converted as a drop is")
        pickUp(Item(Items.COINS_995, 5))
        Assertions.assertEquals(5, player.inventory.getAmount(Items.COINS_995), "not a charm")
    }

    @Test fun charmXpAndBuyingTheCollectorNeedWolfWhistle() {
        SlayerManager.getInstance(player).slayerPoints = 10_000
        Assertions.assertTrue("Wolf Whistle" in GearTiers.unlock(player, Gear.CHARM_COLLECTOR))
        Assertions.assertFalse(player.inventory.containsItem(Item(CollectorItems.CHARM_COLLECTOR)))
        player.inventory.add(Item(CollectorItems.CHARM_COLLECTOR))
        c.charmXp = true
        c.convertCharms = true
        drop(NPCs.LESSER_DEMON_82, Item(Items.BLUE_CHARM_12163))
        Assertions.assertEquals(0.0, player.skills.getExperience(Skills.SUMMONING), "no Summoning yet")
        Assertions.assertEquals(1, c.charms.amount(Items.BLUE_CHARM_12163), "stored instead")
        setQuestStage(player, Quests.WOLF_WHISTLE, 100)
        drop(NPCs.LESSER_DEMON_82, Item(Items.BLUE_CHARM_12163))
        Assertions.assertTrue(player.skills.getExperience(Skills.SUMMONING) > 0)
    }

    @Test fun charmCollectorCheckSetsWhatItDoesWithCharms() {
        player.inventory.add(Item(CollectorItems.CHARM_COLLECTOR))
        c.charmXp = true
        setQuestStage(player, Quests.WOLF_WHISTLE, 100)
        option(CollectorItems.CHARM_COLLECTOR, "check")
        player.dialogueInterpreter.actions.removeLast().handle(player, 3)
        Assertions.assertTrue(c.convertCharms, "the second choice turns charms into XP")
        option(CollectorItems.CHARM_COLLECTOR, "check")
        player.dialogueInterpreter.actions.removeLast().handle(player, 2)
        Assertions.assertFalse(c.convertCharms, "the first stores them")
    }

    @Test fun collectorsEmptyIntoTheOpenBank() {
        c.coal.add(Items.COAL_453, 20)
        c.gemBag = true
        c.gems.add(Items.UNCUT_JADE_1627, 4)
        c.charms.add(Items.GREEN_CHARM_12159, 9)
        player.inventory.add(Item(CollectorItems.MINING_BAG), Item(CollectorItems.CHARM_COLLECTOR))
        player.bank.open()
        option(CollectorItems.MINING_BAG, "empty")
        option(CollectorItems.CHARM_COLLECTOR, "empty")
        player.bank.close()
        Assertions.assertEquals(20, player.bank.getAmount(Items.COAL_453))
        Assertions.assertEquals(4, player.bank.getAmount(Items.UNCUT_JADE_1627))
        Assertions.assertEquals(9, player.bank.getAmount(Items.GREEN_CHARM_12159))
        Assertions.assertEquals(2, player.inventory.itemCount(), "not into the inventory")
        Assertions.assertTrue(c.coal.contents.isEmpty() && c.gems.contents.isEmpty() && c.charms.contents.isEmpty())
    }

    @Test fun charmCollectorStoresCharmsThenTurnsThemIntoXp() {
        setQuestStage(player, Quests.WOLF_WHISTLE, 100)
        drop(NPCs.LESSER_DEMON_82, Item(Items.GOLD_CHARM_12158))
        Assertions.assertEquals(0, c.charms.amount(Items.GOLD_CHARM_12158), "no collector carried")
        player.inventory.add(Item(CollectorItems.CHARM_COLLECTOR))
        GearTiers.setTier(player, Gear.CHARM_COLLECTOR, 1)
        drop(NPCs.LESSER_DEMON_82, Item(Items.GOLD_CHARM_12158))
        Assertions.assertEquals(0, c.charms.amount(Items.GOLD_CHARM_12158), "drops wait for the charm magnet")
        GearTiers.setTier(player, Gear.CHARM_COLLECTOR, 2)
        drop(NPCs.LESSER_DEMON_82, Item(Items.GOLD_CHARM_12158, 2))
        drop(NPCs.LESSER_DEMON_82, Item(Items.BLUE_CHARM_12163))
        Assertions.assertEquals(2, c.charms.amount(Items.GOLD_CHARM_12158))
        Assertions.assertEquals(1, c.charms.amount(Items.BLUE_CHARM_12163))
        Assertions.assertEquals(1, player.inventory.itemCount(), "no inventory slots used")
        c.convertCharms = true
        drop(NPCs.LESSER_DEMON_82, Item(Items.GOLD_CHARM_12158))
        Assertions.assertEquals(3, c.charms.amount(Items.GOLD_CHARM_12158), "converting needs the upgrade")
        c.charmXp = true
        val before = player.skills.getExperience(Skills.SUMMONING)
        drop(NPCs.LESSER_DEMON_82, Item(Items.BLUE_CHARM_12163))
        drop(NPCs.LESSER_DEMON_82, Item(Items.GOLD_CHARM_12158))
        val blueAndGold = player.skills.getExperience(Skills.SUMMONING) - before
        Assertions.assertTrue(blueAndGold > 0)
        Assertions.assertEquals(1, c.charms.amount(Items.BLUE_CHARM_12163))
        Assertions.assertEquals(3, c.charms.amount(Items.GOLD_CHARM_12158))
    }

    @Test fun lootingBagTakesOneUsedItemOnlyInTheWildernessAndEmptiesIntoTheBank() {
        player.inventory.add(Item(CollectorItems.LOOTING_BAG), Item(Items.RUNE_SCIMITAR_1333, 2), Item(Items.COINS_995, 500))
        Assertions.assertNotNull(LootingBag.refusal(player, Item(Items.COINS_995)), "outside the Wilderness")
        player.location = WILDERNESS
        Assertions.assertNull(LootingBag.refusal(player, Item(Items.COINS_995)))
        Assertions.assertNotNull(LootingBag.refusal(player, Item(CollectorItems.LOOTING_BAG)))
        Assertions.assertNotNull(LootingBag.refusal(player, Item(CollectorItems.LOOTING_BAG_OPEN)))
        Assertions.assertTrue(InteractionListeners.run(player.inventory[1], player.inventory[0], IntType.ITEM, player))
        Assertions.assertEquals(1, c.loot.getAmount(Items.RUNE_SCIMITAR_1333), "one item, as OSRS's use on the bag")
        Assertions.assertEquals(1, player.inventory.getAmount(Items.RUNE_SCIMITAR_1333))
        Assertions.assertEquals(500, LootingBag.deposit(player, Items.COINS_995), "a stack goes in whole")
        player.inventory.add(Item(Items.LOBSTER_379, 26)) // the backpack's free slots (Container.add is all or nothing)
        repeat(26) { LootingBag.deposit(player, Items.LOBSTER_379) }
        Assertions.assertEquals(26, c.loot.getAmount(Items.LOBSTER_379))
        Assertions.assertEquals(0, LootingBag.deposit(player, Items.RUNE_SCIMITAR_1333), "28 slots")
        player.location = LUMBRIDGE
        option(CollectorItems.LOOTING_BAG, "deposit")
        Assertions.assertEquals(28, c.loot.itemCount(), "only at a bank")
        player.bank.open()
        Assertions.assertTrue(LootingBag.bankClicked(player, player.inventory[0]), "a bag holding loot banks its contents")
        Assertions.assertTrue(c.loot.isEmpty)
        Assertions.assertEquals(500, player.bank.getAmount(Items.COINS_995))
        Assertions.assertEquals(26, player.bank.getAmount(Items.LOBSTER_379))
        Assertions.assertFalse(LootingBag.bankClicked(player, player.inventory[0]), "an empty bag banks as any item")
        player.bank.close()
    }

    @Test fun lootingBagDepositPicksItemsFromTheBackpackOnlyInTheWilderness() {
        player.inventory.add(Item(CollectorItems.LOOTING_BAG), Item(Items.RUNE_SCIMITAR_1333, 3), Item(Items.COINS_995, 500))
        option(CollectorItems.LOOTING_BAG, "deposit")
        Assertions.assertFalse(LootingBag.depositClicked(player, 1, 199), "outside the Wilderness the screen doesn't open")
        player.location = WILDERNESS
        option(CollectorItems.LOOTING_BAG, "deposit")
        Assertions.assertTrue(LootingBag.depositClicked(player, 1, 196), "Deposit-5")
        Assertions.assertEquals(3, c.loot.getAmount(Items.RUNE_SCIMITAR_1333))
        Assertions.assertTrue(LootingBag.depositClicked(player, player.inventory.getSlot(Item(Items.COINS_995)), 155), "Deposit-1 of a stack")
        Assertions.assertEquals(500, c.loot.getAmount(Items.COINS_995), "a stack goes in whole")
        Assertions.assertEquals(listOf(CollectorItems.LOOTING_BAG), player.inventory.toArray().filterNotNull().map { it.id })
        player.interfaceManager.close()
        Assertions.assertFalse(LootingBag.depositClicked(player, 0, 199), "closed: the deposit box is the bank's again")
    }

    @Test fun theOpenAndClosedLootingBagShareABankPlaceholder() {
        player.setAttribute("/save:academy:bank-placeholders", true)
        player.bank.add(Item(CollectorItems.LOOTING_BAG_OPEN))
        player.bank.takeItem(0, 1)
        Assertions.assertEquals(0, player.bank.get(0)?.amount, "the open bag's placeholder")
        LootingBag.toggle(player, player.inventory[0])
        player.bank.addItem(0, 1)
        Assertions.assertEquals(1, player.bank.itemCount(), "the closed bag fills the open one's placeholder")
        Assertions.assertEquals(Item(CollectorItems.LOOTING_BAG).id, player.bank.get(0)?.id)
        Assertions.assertEquals(1, player.bank.get(0)?.amount)
        player.removeAttribute("/save:academy:bank-placeholders")
    }

    @Test fun anOpenLootingBagTakesWildernessPickups() {
        player.inventory.add(Item(CollectorItems.LOOTING_BAG))
        player.location = WILDERNESS
        pickUp(Item(Items.RUNE_SCIMITAR_1333))
        Assertions.assertEquals(1, player.inventory.getAmount(Items.RUNE_SCIMITAR_1333), "closed: into the inventory")
        option(CollectorItems.LOOTING_BAG, "open")
        Assertions.assertEquals(CollectorItems.LOOTING_BAG_OPEN, player.inventory[0].id, "Open swaps in the open bag")
        pickUp(Item(Items.RUNE_SCIMITAR_1333))
        pickUp(Item(Items.COINS_995, 70))
        Assertions.assertEquals(1, c.loot.getAmount(Items.RUNE_SCIMITAR_1333))
        Assertions.assertEquals(70, c.loot.getAmount(Items.COINS_995))
        Assertions.assertEquals(1, player.inventory.getAmount(Items.RUNE_SCIMITAR_1333))
        player.location = LUMBRIDGE
        pickUp(Item(Items.COINS_995, 5))
        Assertions.assertEquals(5, player.inventory.getAmount(Items.COINS_995), "outside the Wilderness")
        option(CollectorItems.LOOTING_BAG_OPEN, "close")
        Assertions.assertEquals(CollectorItems.LOOTING_BAG, player.inventory[0].id)
    }

    @Test fun anOpenBagsPickupsStopAtItsTiersSlots() {
        player.inventory.add(Item(CollectorItems.LOOTING_BAG_OPEN))
        player.location = WILDERNESS
        repeat(30) { pickUp(Item(Items.LOBSTER_379)) }
        Assertions.assertEquals(28, c.loot.itemCount(), "28 slots at the first tier")
        Assertions.assertEquals(2, player.inventory.getAmount(Items.LOBSTER_379), "the rest into the inventory")
    }

    @Test fun lootingBagCheckSendsEveryCellAtTheTopTier() {
        Assertions.assertEquals(28, LootingBagInterface.cells(player).size)
        GearTiers.setTier(player, Gear.LOOTING_BAG, 3)
        c.loot.add(*Array(56) { Item(Items.LOBSTER_379) })
        val cells = LootingBagInterface.cells(player)
        Assertions.assertEquals(56, cells.size)
        Assertions.assertEquals(56, cells.count { it?.id == Items.LOBSTER_379 })
    }

    @Test fun lootingBagCheckShowsItsContentsAndValue() {
        c.loot.add(Item(Items.COINS_995, 1_234))
        player.inventory.add(Item(CollectorItems.LOOTING_BAG))
        option(CollectorItems.LOOTING_BAG, "check")
        Assertions.assertTrue(LootingBagInterface.isOpen(player))
        Assertions.assertEquals("Value: 1,234 coins", LootingBagInterface.valueText(player))
    }

    @Test fun autoTiersTakeDropsWithoutPickingUp() {
        player.inventory.add(Item(CollectorItems.MINING_BAG), Item(content.skill.slayer.RewardItems.HERB_SACK))
        GearTiers.setTier(player, Gear.MINING_BAG, 2)
        GearTiers.setTier(player, Gear.HERB_SACK, 3)
        drop(NPCs.LESSER_DEMON_82, Item(Items.COAL_453))
        drop(NPCs.LESSER_DEMON_82, Item(Items.GRIMY_RANARR_207))
        Assertions.assertEquals(0, c.coal.amount(Items.COAL_453), "a kill's coal waits for the prospector's bag")
        GearTiers.setTier(player, Gear.MINING_BAG, 3)
        GearTiers.setTier(player, Gear.HERB_SACK, 4)
        drop(NPCs.LESSER_DEMON_82, Item(Items.COAL_453))
        drop(NPCs.LESSER_DEMON_82, Item(Items.GRIMY_RANARR_207))
        Assertions.assertEquals(1, c.coal.amount(Items.COAL_453))
        Assertions.assertEquals(1, content.skill.slayer.SlayerRewards.of(player).herbs.amount(Items.GRIMY_RANARR_207))
    }

    @Test fun largerAndScavengingLootingBags() {
        player.location = WILDERNESS
        player.inventory.add(Item(CollectorItems.LOOTING_BAG), Item(Items.LOBSTER_379, 27))
        GearTiers.setTier(player, Gear.LOOTING_BAG, 2)
        c.loot.add(Item(Items.COINS_995, 1), *Array(27) { Item(Items.LOBSTER_379) }) // 28 slots used
        Assertions.assertEquals(27, (1..27).sumOf { LootingBag.deposit(player, Items.LOBSTER_379) }, "56 slots from the second tier")
        Assertions.assertFalse(LootingBag.scavenges(player, Item(Items.RUNE_SCIMITAR_1333)), "not the scavenger's bag")
        GearTiers.setTier(player, Gear.LOOTING_BAG, 3)
        drop(NPCs.GREEN_DRAGON_941, Item(Items.RUNE_SCIMITAR_1333))
        drop(NPCs.GREEN_DRAGON_941, Item(Items.VIAL_229))
        Assertions.assertEquals(1, c.loot.getAmount(Items.RUNE_SCIMITAR_1333), "worth picking up")
        Assertions.assertEquals(0, c.loot.getAmount(Items.VIAL_229), "junk stays on the floor")
    }

    @Test fun lootingBagDropsFromWildernessMonstersToPlayersWithoutOne() {
        Assertions.assertEquals(10, LootingBag.chance(3), "1/15 at level 10 and under")
        Assertions.assertEquals(50, LootingBag.chance(300), "1/3 from level 50")
        fun rolls(at: Location) = (1..200).count {
            val drops = ArrayList<Item>()
            LootingBag.roll(NPC(NPCs.GREEN_DRAGON_941, at), player, drops)
            drops.isNotEmpty()
        }
        Assertions.assertEquals(0, rolls(LUMBRIDGE))
        Assertions.assertTrue(rolls(WILDERNESS) > 0)
        player.bank.add(Item(CollectorItems.LOOTING_BAG))
        Assertions.assertEquals(0, rolls(WILDERNESS), "one bag a player")
    }

    @Test fun savesAndLoads() {
        c.gemBag = true
        c.charmXp = true
        c.crushing = false
        c.coal.add(Items.COAL_453, 20)
        c.gems.add(Items.UNCUT_DIAMOND_1617, 3)
        c.charms.add(Items.CRIMSON_CHARM_12160, 7)
        c.loot.add(Item(Items.COINS_995, 1_000), Item(Items.RUNE_SCIMITAR_1333))
        val save = JSONObject()
        CollectorsSave().savePlayer(player, save)
        player.removeAttribute("academy:collectors")
        CollectorsSave().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as JSONObject)
        Assertions.assertTrue(c.gemBag && c.charmXp && !c.crushing && !c.ashes)
        Assertions.assertEquals(20, c.coal.amount(Items.COAL_453))
        Assertions.assertEquals(3, c.gems.amount(Items.UNCUT_DIAMOND_1617))
        Assertions.assertEquals(7, c.charms.amount(Items.CRIMSON_CHARM_12160))
        Assertions.assertEquals(1_000, c.loot.getAmount(Items.COINS_995))
        Assertions.assertEquals(1, c.loot.getAmount(Items.RUNE_SCIMITAR_1333))
    }

    @Test fun cacheHasTheNewItems() {
        Assertions.assertEquals("Mining bag", ItemDefinition.forId(CollectorItems.MINING_BAG).name)
        Assertions.assertEquals("Bonecrusher", ItemDefinition.forId(CollectorItems.BONECRUSHER).name)
        Assertions.assertEquals(listOf("Check", "Activity", "Wear", null, "Drop"), ItemDefinition.forId(CollectorItems.BONECRUSHER).options.toList(), "Wear, for the necklace")
        Assertions.assertEquals("Charm collector", ItemDefinition.forId(CollectorItems.CHARM_COLLECTOR).name)
        Assertions.assertEquals(listOf("Check", "Empty", null, null, "Drop"), ItemDefinition.forId(CollectorItems.CHARM_COLLECTOR).options.toList(), "Empty, as the other containers")
        Assertions.assertEquals(listOf("Open", "Check", "Deposit", null, "Destroy"), ItemDefinition.forId(CollectorItems.LOOTING_BAG).options.toList())
        Assertions.assertEquals("Looting bag", ItemDefinition.forId(CollectorItems.LOOTING_BAG_OPEN).name)
        Assertions.assertEquals(listOf("Close", "Check", "Deposit", null, "Destroy"), ItemDefinition.forId(CollectorItems.LOOTING_BAG_OPEN).options.toList())
        val edits = File("tools/cache/src/Edits.kt").readText()
        for (id in intArrayOf(CollectorItems.MINING_BAG, CollectorItems.BONECRUSHER, CollectorItems.CHARM_COLLECTOR, CollectorItems.LOOTING_BAG, CollectorItems.LOOTING_BAG_OPEN)) {
            Assertions.assertTrue("NewObj($id," in edits, "Edits.kt adds $id")
        }
    }

    @Test fun aLongLootListGoesAsSeveralLinesEachWithinAGameMessage() {
        val items = (1..60).map { Item(10000 + it, 1000 + it) }
        val lines = content.system.ContainerLoot.messages(LUMBRIDGE, items)
        Assertions.assertTrue(lines.size > 1, "600 characters of drops do not fit one message")
        val head = "academy-loot:${LUMBRIDGE.x},${LUMBRIDGE.y},${LUMBRIDGE.z}|"
        for (line in lines) Assertions.assertTrue(line.length <= 250 && line.startsWith(head), line)
        Assertions.assertEquals(items.map { "${it.id}:${it.amount}" }, lines.flatMap { it.removePrefix(head).split(",") }, "every drop once, none cut")
    }

    @Test fun aLootingBagInEitherBankAccountIsOwned() {
        Assertions.assertFalse(LootingBag.owns(player))
        player.bankSecondary.add(Item(CollectorItems.LOOTING_BAG))
        Assertions.assertTrue(LootingBag.owns(player), "the second bank account counts while the first is the open one")
        player.bankSecondary.clear()
    }
}
