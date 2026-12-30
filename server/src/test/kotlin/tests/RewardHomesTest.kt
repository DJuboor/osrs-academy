package tests

import TestUtils
import content.item.Toolbelt
import content.item.ToolbeltInterface
import content.minigame.dungeoneering.RewardItems as Daemonheim
import content.skill.Satchel
import content.skill.SkillingItems
import content.skill.SkillingRewards
import content.skill.SkillingTasks
import content.skill.SkillingUnlock
import content.skill.crafting.JewelleryCrafting
import content.skill.crafting.JewelleryCrafting.JewelleryItem
import content.skill.farming.CompostType
import content.skill.farming.CropHarvester
import content.skill.farming.FarmingPatch
import content.skill.farming.Plantable
import content.skill.slayer.Capability
import content.skill.slayer.Gear
import content.skill.slayer.GearPickup
import content.skill.slayer.GearTiers
import content.skill.slayer.HandBack
import content.skill.slayer.HerbSack
import content.skill.slayer.Points
import content.skill.slayer.RewardHomes
import content.skill.slayer.RewardItems
import content.skill.slayer.SlayerManager
import content.skill.slayer.SlayerRewards
import content.skill.slayer.SlayerRewardsInterface
import content.skill.slayer.SlayerRewardsSave
import content.system.CollectorItems
import content.system.Collectors
import content.system.LootingBag
import content.system.LootingBagInterface
import core.ServerConstants
import core.api.EquipmentSlot
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.drop.NPCDropTables
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.json.simple.JSONObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** One home for every reward (world.one_home_rewards) and looting by hand (world.no_auto_loot): content.skill.slayer.RewardHomes. */
class RewardHomesTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val LUMBRIDGE: Location = Location.create(3222, 3218, 0)
        val WILDERNESS: Location = Location.create(3100, 3600, 0)
    }

    private val player = TestUtils.getMockPlayer("rewardhomes")
    private val r get() = SlayerRewards.of(player)
    private val slayer get() = SlayerManager.getInstance(player)
    private val skilling get() = SkillingTasks.of(player)

    @BeforeEach fun beforeEach() {
        ServerConstants.ONE_HOME_REWARDS = true
        ServerConstants.NO_AUTO_LOOT = true
        listOf(player.inventory, player.bank, player.equipment).forEach { it.clear() }
        listOf("academy:slayer-rewards", "academy:collectors").forEach { player.removeAttribute(it) }
        player.setAttribute("slayer-manager", SlayerManager(player))
        skilling.points = 0; skilling.completed = 0; skilling.unlocks.clear()
        player.location = LUMBRIDGE
        for (s in Skills.SKILL_NAME.indices) player.skills.setStaticLevel(s, 99)
    }

    @AfterEach fun afterEach() {
        ServerConstants.ONE_HOME_REWARDS = false
        ServerConstants.NO_AUTO_LOOT = false
    }

    private fun kill(id: Int, n: Int = 1) {
        val demon = NPC(NPCs.LESSER_DEMON_82, player.location)
        NPCDropTables(demon.definition).createDrop(Item(id, n), player, demon, player.location)
    }

    private fun setPrayer(points: Double) { player.skills.prayerPoints = points }

    @Test fun everyRewardIsSoldInOneHomeAndNoneIsGone() {
        val slayers = SlayerRewardsInterface.entries(skilling = false)
        val skillings = SlayerRewardsInterface.entries(skilling = true)
        assertEquals(Gear.values().toSet(), (slayers + skillings).mapNotNull { it.gear }.toSet(), "every container and belt is still sold")
        assertEquals(Gear.values().size, (slayers + skillings).count { it.gear != null }, "each in one place")
        assertEquals(setOf(Gear.SEED_BOX, Gear.MINING_BAG, Gear.TOOLBELT), skillings.mapNotNull { it.gear }.toSet())
        assertEquals(Capability.values().toSet(), slayers.mapNotNull { it.capability }.toSet(), "the Slayer masters' unlocks")
        assertEquals(SkillingUnlock.values().toSet() - SkillingUnlock.GOLD_ACCUMULATOR, skillings.mapNotNull { it.capability }.toSet(), "the Gold accumulator is the Slayer masters'")
        // off, both sell everything, as before
        ServerConstants.ONE_HOME_REWARDS = false
        assertEquals(Gear.values().toSet(), SlayerRewardsInterface.entries(true).mapNotNull { it.gear }.toSet())
        assertEquals(Gear.values().toSet(), SlayerRewardsInterface.entries(false).mapNotNull { it.gear }.toSet())
    }

    @Test fun pricesAreThePlansAndTheOldOnesWithTheSettingsOff() {
        fun costs(g: Gear) = g.tiers.map { it.cost }
        assertEquals(listOf(750, 500, 300), costs(Gear.RUNE_POUCH))
        assertEquals(listOf(750, 500, 400, 300), costs(Gear.HERB_SACK))
        assertEquals(listOf(600, 300, 400, 300), costs(Gear.SEED_BOX))
        assertEquals(listOf(600, 300, 300), costs(Gear.MINING_BAG))
        assertEquals(listOf(600, 300, 400), costs(Gear.BONECRUSHER))
        assertEquals(listOf(400, 200, 300, 400), costs(Gear.CHARM_COLLECTOR))
        assertEquals(listOf(10, 200, 300), costs(Gear.LOOTING_BAG))
        assertEquals(listOf(400, 300, 500), costs(Gear.TOOLBELT))
        assertEquals(listOf(300, 300), costs(Gear.SLAYER_BELT))
        assertEquals(listOf(150, 150), listOf(Capability.RING_BLING.cost, SkillingUnlock.RING_BLING.cost))
        val homed = Gear.values().flatMap { g -> g.tiers.map { it.text } }
        assertTrue(homed.none { "without being picked up" in it && "harms" !in it }, "nothing but the charm collector takes drops")
        ServerConstants.ONE_HOME_REWARDS = false
        ServerConstants.NO_AUTO_LOOT = false
        assertEquals(10_700, Gear.values().sumOf { costs(it).sum() })
        assertEquals(300, Capability.RING_BLING.cost)
    }

    @Test fun aTierIsBoughtOnlyWithItsHomesPoints() {
        skilling.points = 5_000
        slayer.slayerPoints = 5_000
        assertEquals("The rune pouch is bought with Slayer points.", GearTiers.unlock(player, Gear.RUNE_POUCH, Points.SKILLING))
        assertEquals("The mining bag is bought with skilling points.", GearTiers.unlock(player, Gear.MINING_BAG, Points.SLAYER))
        assertEquals(listOf(5_000, 5_000), listOf(skilling.points, slayer.slayerPoints))
        assertEquals("You unlock the rune pouch.", GearTiers.unlock(player, Gear.RUNE_POUCH, Points.SLAYER))
        assertEquals("You unlock the coal bag.", GearTiers.unlock(player, Gear.MINING_BAG, Points.SKILLING))
        assertEquals(listOf(4_400, 4_250), listOf(skilling.points, slayer.slayerPoints))
    }

    @Test fun someTiersNeedALevel() {
        slayer.slayerPoints = 5_000
        player.skills.setStaticLevel(Skills.HERBLORE, 57)
        assertTrue("58" in GearTiers.unlock(player, Gear.HERB_SACK), "OSRS's herb sack")
        player.skills.setStaticLevel(Skills.HERBLORE, 58)
        assertEquals("You unlock the herb sack.", GearTiers.unlock(player, Gear.HERB_SACK))
        GearTiers.unlock(player, Gear.RUNE_POUCH)
        player.skills.setStaticLevel(Skills.CRAFTING, 74)
        assertTrue("75" in GearTiers.unlock(player, Gear.RUNE_POUCH), "OSRS's divine rune pouch")
        assertEquals(1, GearTiers.tier(player, Gear.RUNE_POUCH))
        // one who has the divine pouch already keeps it and goes on
        GearTiers.setTier(player, Gear.RUNE_POUCH, 2)
        player.inventory.add(Item(RewardItems.ENHANCED_RUNE_POUCH))
        assertTrue("rune collector" in GearTiers.unlock(player, Gear.RUNE_POUCH))
    }

    @Test fun theBonecrusherNecklaceIsMadeFromADemonHornNecklace() {
        slayer.slayerPoints = 400
        GearTiers.setTier(player, Gear.BONECRUSHER, 2)
        player.inventory.add(Item(CollectorItems.BONECRUSHER))
        player.inventory.add(Item(Daemonheim.DEMON_HORN_NECKLACE))
        player.skills.setStaticLevel(Skills.PRAYER, 89)
        assertTrue("90" in GearTiers.unlock(player, Gear.BONECRUSHER))
        player.skills.setStaticLevel(Skills.PRAYER, 90)
        player.inventory.remove(Item(Daemonheim.DEMON_HORN_NECKLACE))
        assertTrue("demon horn necklace" in GearTiers.unlock(player, Gear.BONECRUSHER))
        assertEquals(400, slayer.slayerPoints, "a refusal costs nothing")
        player.inventory.add(Item(Daemonheim.DEMON_HORN_NECKLACE))
        slayer.slayerPoints = 399
        GearTiers.unlock(player, Gear.BONECRUSHER)
        assertEquals(1, player.inventory.getAmount(Daemonheim.DEMON_HORN_NECKLACE), "kept where the points are short")
        slayer.slayerPoints = 400
        assertEquals("Your bonecrusher is now a bonecrusher necklace.", GearTiers.unlock(player, Gear.BONECRUSHER))
        assertEquals(listOf(0, 0), listOf(slayer.slayerPoints, player.inventory.getAmount(Daemonheim.DEMON_HORN_NECKLACE)))
    }

    @Test fun aDungeoneeringNecklaceWorksWithTheBonecrusher() {
        GearTiers.setTier(player, Gear.BONECRUSHER, 1)
        player.inventory.add(Item(CollectorItems.BONECRUSHER))
        player.equipment.replace(Item(Daemonheim.DEMON_HORN_NECKLACE), EquipmentSlot.NECK.ordinal)
        setPrayer(10.0)
        kill(Items.DRAGON_BONES_536)
        assertEquals(13.0, player.skills.prayerPoints, 0.01)
        // the bonecrusher's own necklace takes its place, never both
        GearTiers.setTier(player, Gear.BONECRUSHER, 3)
        setPrayer(10.0)
        kill(Items.DRAGON_BONES_536)
        assertEquals(14.0, player.skills.prayerPoints, 0.01)
        ServerConstants.ONE_HOME_REWARDS = false
        GearTiers.setTier(player, Gear.BONECRUSHER, 1)
        setPrayer(10.0)
        kill(Items.DRAGON_BONES_536)
        assertEquals(10.0, player.skills.prayerPoints, 0.01, "off, as before")
    }

    @Test fun eachMasterTeachesTheirOwnRing() {
        slayer.slayerPoints = 150
        assertTrue(JewelleryCrafting.untaught(player, JewelleryItem.SLAYER_RING))
        assertEquals("You have unlocked Ring bling.", Capability.RING_BLING.buy(player))
        assertFalse(JewelleryCrafting.untaught(player, JewelleryItem.SLAYER_RING))
        assertTrue(JewelleryCrafting.untaught(player, JewelleryItem.GATHERERS_RING), "the Skilling master's to teach")
        assertFalse(SkillingUnlock.RING_BLING.has(player))
        skilling.points = 150
        assertEquals("You have unlocked Ring bling.", SkillingUnlock.RING_BLING.buy(player))
        assertFalse(JewelleryCrafting.untaught(player, JewelleryItem.GATHERERS_RING))
        assertEquals(listOf(0, 0), listOf(slayer.slayerPoints, skilling.points))
    }

    @Test fun whoLearnedBothRingsBeforeKeepsBoth() {
        slayer.flags.unlockRing()
        assertTrue(Capability.RING_BLING.has(player) && SkillingUnlock.RING_BLING.has(player))
        assertFalse(JewelleryCrafting.untaught(player, JewelleryItem.GATHERERS_RING))
    }

    @Test fun theSatchelTakes750PointsAndThirtyTasks() {
        val satchel = SkillingRewards.BUY_LIST.single { it.obj == Satchel.ID }
        assertEquals(750, satchel.cost)
        skilling.points = 750
        skilling.completed = 29
        assertTrue("30" in satchel.buy(player)!!)
        assertEquals(750, skilling.points)
        skilling.completed = 30
        assertNull(satchel.buy(player))
        assertEquals(listOf(0, 1), listOf(skilling.points, player.inventory.getAmount(Satchel.ID)))
        ServerConstants.ONE_HOME_REWARDS = false
        assertEquals(300, SkillingRewards.BUY_LIST.single { it.obj == Satchel.ID }.cost)
        assertEquals(SkillingItems.CAPE, SkillingRewards.BUY_LIST.first().obj)
    }

    @Test fun theToolbeltsSupercompostIsThePlayersAndABucketTreatsTwoPatches() {
        GearTiers.setTier(player, Gear.TOOLBELT, 3)
        val patch = FarmingPatch.values().first { it.name.contains("HERB") }.getPatchFor(player)
        fun plant(): CompostType { patch.compost = CompostType.NONE; patch.plantable = Plantable.GUAM_SEED; Toolbelt.tend(player, patch); return patch.compost }
        assertEquals(CompostType.NONE, plant(), "none stored")
        player.inventory.add(Item(Items.SUPERCOMPOST_6034, 2))
        assertEquals(1, Toolbelt.depositAll(player))
        assertEquals(listOf(0, 2), listOf(player.inventory.getAmount(Items.SUPERCOMPOST_6034), Toolbelt.buckets(player)))
        assertEquals(List(4) { CompostType.SUPERCOMPOST } + CompostType.NONE, List(5) { plant() }, "two buckets, four patches")
        // noted ones too, up to a thousand
        player.inventory.add(Item(Items.SUPERCOMPOST_6035, 1_500))
        assertNull(Toolbelt.deposit(player, Item(Items.SUPERCOMPOST_6035)))
        assertEquals(listOf(500, 1_000), listOf(player.inventory.getAmount(Items.SUPERCOMPOST_6035), Toolbelt.buckets(player)))
        assertEquals("Your toolbelt can't hold any more supercompost.", Toolbelt.deposit(player, Item(Items.SUPERCOMPOST_6035)))
        // a half-used bucket stays when the rest come off
        r.compost = 5
        player.inventory.clear()
        assertNull(Toolbelt.withdraw(player, Items.SUPERCOMPOST_6034))
        assertEquals(listOf(2, 1), listOf(player.inventory.getAmount(Items.SUPERCOMPOST_6034), r.compost))
        val slot = ToolbeltInterface.sections(player).flatMap { it.second }.last { it.id == Items.SUPERCOMPOST_6034 }
        assertEquals(listOf(1, false), listOf(slot.count, slot.endless))
        // off, endless as before
        ServerConstants.ONE_HOME_REWARDS = false
        r.compost = 0
        assertEquals(CompostType.SUPERCOMPOST, plant())
    }

    private fun ownEveryTopTier() {
        for (g in Gear.values()) GearTiers.setTier(player, g, g.max)
        listOf(RewardItems.ENHANCED_RUNE_POUCH, RewardItems.HERB_SACK, RewardItems.SEED_BOX, CollectorItems.MINING_BAG).forEach { player.inventory.add(Item(it)) }
        r.unlocks.add(Capability.GOLD_ACCUMULATOR.name)
    }

    @Test fun nothingButBonesAndCharmsLeavesTheFloorByItself() {
        ownEveryTopTier()
        r.pouch.add(Items.LAW_RUNE_563, 5)
        val loot = listOf(Items.LAW_RUNE_563, Items.GRIMY_RANARR_207, Items.RANARR_SEED_5295, Items.COAL_453, Items.UNCUT_DIAMOND_1617)
        for (id in loot) assertFalse(GearPickup.collect(player, Item(id)), Item(id).name)
        kill(Items.COINS_995, 40)
        assertEquals(0, player.inventory.getAmount(Items.COINS_995), "no ring of wealth")
        player.equipment.replace(Item(Items.RING_OF_WEALTH_2572), EquipmentSlot.RING.ordinal)
        kill(Items.COINS_995, 40)
        assertTrue(player.inventory.getAmount(Items.COINS_995) > 0, "a worn ring of wealth picks coins up")
        // off, they go in as before
        ServerConstants.NO_AUTO_LOOT = false
        for (id in loot) assertTrue(GearPickup.collect(player, Item(id)), Item(id).name)
    }

    @Test fun whatIsPickedUpGoesIn() {
        ownEveryTopTier()
        r.pouch.add(Items.LAW_RUNE_563, 5)
        assertTrue(HerbSack.takes(player, Item(Items.LAW_RUNE_563, 5)), "runes")
        for (id in listOf(Items.COAL_453, Items.UNCUT_DIAMOND_1617)) assertTrue(Collectors.takes(player, Item(id)) && Collectors.store(player, Item(id)))
        assertEquals(listOf(1, 1), Collectors.of(player).let { listOf(it.coal.amount(Items.COAL_453), it.gems.amount(Items.UNCUT_DIAMOND_1617)) })
        GearTiers.setTier(player, Gear.MINING_BAG, 2)
        assertFalse(Collectors.takes(player, Item(Items.COAL_453)), "the prospector's alone")
        assertTrue(GearPickup.seed(player, Item(Items.RANARR_SEED_5295)), "a pickpocket's seeds still go in the box")
    }

    @Test fun harvestedHerbsGoIntoTheGatherersSack() {
        ownEveryTopTier()
        assertEquals(0, HerbSack.harvested(player, Items.GRIMY_RANARR_207, 3))
        assertEquals(3, r.herbs.amount(Items.GRIMY_RANARR_207))
        assertEquals(1, HerbSack.harvested(player, Items.POTATO_1942, 1), "only herbs")
        r.herbs.add(Items.GRIMY_RANARR_207, 96)
        assertEquals(1, HerbSack.harvested(player, Items.GRIMY_RANARR_207, 2), "a full sack leaves the rest")
        GearTiers.setTier(player, Gear.HERB_SACK, 3)
        assertEquals(1, HerbSack.harvested(player, Items.GRIMY_GUAM_199, 1), "the gatherer's alone")
        GearTiers.setTier(player, Gear.HERB_SACK, 4)
        ServerConstants.NO_AUTO_LOOT = false
        assertEquals(1, HerbSack.harvested(player, Items.GRIMY_GUAM_199, 1))
    }

    @Test fun aPatchIsHarvestedIntoTheSackWithAFullBackpack() {
        GearTiers.setTier(player, Gear.HERB_SACK, 4)
        val farm = FarmingPatch.values().first { it.name.contains("HERB") }
        val patch = farm.getPatchFor(player)
        patch.plantable = Plantable.GUAM_SEED
        patch.cropLives = 3
        player.inventory.add(Item(RewardItems.HERB_SACK))
        player.inventory.add(Item(Items.SPADE_952))
        player.inventory.add(Item(Items.BUCKET_1925, 26))
        val scenery = farm.let { core.game.node.scenery.Scenery(core.cache.def.impl.SceneryDefinition.getDefinitions().values.first { d -> d.varbitID == it.varbit }.id, LUMBRIDGE) }
        CropHarvester.harvestPulse(player, scenery, Items.GRIMY_GUAM_199)!!.pulse()
        assertEquals(1, r.herbs.amount(Items.GRIMY_GUAM_199))
    }

    @Test fun theScavengersBagHolds84() {
        GearTiers.setTier(player, Gear.LOOTING_BAG, 3)
        player.location = WILDERNESS
        val c = Collectors.of(player)
        assertEquals(84, c.lootSlots())
        assertEquals(84, LootingBagInterface.cells(player).size)
        player.inventory.add(Item(CollectorItems.LOOTING_BAG_OPEN))
        repeat(84) { assertTrue(LootingBag.takes(player, Item(Items.RUNITE_BAR_2363)), "slot $it"); c.loot.add(Item(Items.RUNITE_BAR_2363)) }
        assertFalse(LootingBag.takes(player, Item(Items.RUNITE_BAR_2363)))
        assertEquals(84, LootingBag.takeAll(player).size, "all of it drops with its owner")
        GearTiers.setTier(player, Gear.LOOTING_BAG, 2)
        assertEquals(56, c.lootSlots())
        ServerConstants.NO_AUTO_LOOT = false
        GearTiers.setTier(player, Gear.LOOTING_BAG, 3)
        assertEquals(56, c.lootSlots())
    }

    @Test fun whatLootedForItsOwnerIsHandedBackOnceForAllItCost() {
        ownEveryTopTier()
        assertTrue(HandBack.note(player))
        assertFalse(HandBack.note(player), "told once")
        assertEquals(HandBack.values().toList(), HandBack.open(player))
        for (id in listOf(Items.AIR_RUNE_556, Items.LAW_RUNE_563, Items.FIRE_RUNE_554, Items.WATER_RUNE_555, Items.EARTH_RUNE_557)) r.pouch.add(id, 7)
        HandBack.take(player, HandBack.RUNE_COLLECTOR, Points.SLAYER)
        HandBack.take(player, HandBack.GOLD_ACCUMULATOR, Points.SKILLING)
        assertEquals(listOf(300, 150), listOf(slayer.slayerPoints, skilling.points))
        assertEquals(2, GearTiers.tier(player, Gear.RUNE_POUCH))
        assertEquals(listOf(4, 7), listOf(r.pouch.contents.size, player.bank.getAmount(Items.EARTH_RUNE_557)), "the fifth rune goes to the bank")
        assertFalse(Capability.GOLD_ACCUMULATOR.has(player))
        // bought again, it can't come back a second time
        assertEquals("Your rune pouch is now a rune collector.", GearTiers.unlock(player, Gear.RUNE_POUCH))
        assertEquals(0, slayer.slayerPoints)
        assertEquals("You have none of those to hand back.", HandBack.take(player, HandBack.RUNE_COLLECTOR, Points.SLAYER))
        assertEquals(0, slayer.slayerPoints)
    }

    @Test fun whatIsBoughtSinceCannotBeHandedBackAndTheSaveRemembers() {
        assertFalse(HandBack.note(player), "nothing owned")
        GearTiers.setTier(player, Gear.LOOTING_BAG, 3)
        r.compost = 9
        val save = JSONObject()
        SlayerRewardsSave().savePlayer(player, save)
        player.removeAttribute("academy:slayer-rewards")
        SlayerRewardsSave().parsePlayer(player, save)
        assertEquals(9, r.compost)
        assertFalse(HandBack.note(player))
        assertEquals(emptyList<HandBack>(), HandBack.open(player))
    }

    @Test fun aLootingBagTooFullForTheLargeOneIsEmptiedFirst() {
        GearTiers.setTier(player, Gear.LOOTING_BAG, 3)
        HandBack.note(player)
        repeat(57) { Collectors.of(player).loot.add(Item(Items.RUNITE_BAR_2363)) }
        assertTrue("Bank some" in HandBack.take(player, HandBack.SCAVENGERS_BAG, Points.SLAYER))
        assertEquals(listOf(3, 0), listOf(GearTiers.tier(player, Gear.LOOTING_BAG), slayer.slayerPoints))
    }

    @Test fun thePanelsTextsFitTheirTwoLines() {
        val longest = 65 // the longest the panel had before (the toolbelt's)
        for (g in Gear.values()) for (t in g.tiers) assertTrue(t.cell.length <= longest, "${t.name}: ${t.cell.length}")
        assertTrue(RewardHomes.on)
    }
}
