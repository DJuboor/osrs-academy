package tests

import MockSession
import TestUtils
import content.skill.magic.SpellUtils
import content.skill.slayer.SlayerManager
import core.api.getVarp
import core.cache.def.impl.ItemDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import content.skill.slayer.RewardItemListener
import content.skill.slayer.RewardItems
import content.skill.slayer.RewardMoves
import content.skill.slayer.RunePouchInterface
import content.skill.slayer.RunePouchLogin
import content.skill.slayer.RunePouchSpells
import content.skill.slayer.RunePouchVarps
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.MastersSeedBox
import content.skill.slayer.Capability
import content.skill.slayer.SlayerRewards
import content.skill.slayer.SlayerRewardsSave
import content.skill.slayer.SeedBoxInterface
import content.skill.slayer.TaskStorageRefund
import content.skill.slayer.HerbSack
import content.skill.slayer.SlayerRewardsInterface as W
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.io.File

/** The IF button packets for a component's ops 1 to 4. */
private const val OP1 = 155
private const val OP2 = 196
private const val OP3 = 124
private const val OP4 = 199

/** The rune pouch, seed box and their Slayer point prices (content.skill.slayer). */
class SlayerRewardsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            RewardItemListener().defineListeners()
        }
    }

    private val player = TestUtils.getMockPlayer("slayerrewards")
    private val rewards get() = SlayerRewards.of(player)

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.bank.clear()
        player.removeAttribute("academy:slayer-rewards")
        player.setAttribute("slayer-manager", SlayerManager(player))
    }

    @Test fun pouchHoldsThreeTypesThenFourOnceEnhanced() {
        val pouch = rewards.pouch
        Assertions.assertEquals(16_000, pouch.add(Items.AIR_RUNE_556, 20_000))
        Assertions.assertEquals(5, pouch.add(Items.LAW_RUNE_563, 5))
        Assertions.assertEquals(5, pouch.add(Items.DUST_RUNE_4696, 5))
        Assertions.assertEquals(0, pouch.add(Items.NATURE_RUNE_561, 5), "a fourth type")
        Assertions.assertEquals(0, pouch.add(Items.COINS_995, 5), "not a rune")
        rewards.enhancedPouch = true
        Assertions.assertEquals(5, pouch.add(Items.NATURE_RUNE_561, 5))
        Assertions.assertEquals(0, pouch.add(Items.FIRE_RUNE_554, 5), "a fifth type")
        GearTiers.setTier(player, Gear.RUNE_POUCH, 3)
        Assertions.assertEquals(5, pouch.add(Items.FIRE_RUNE_554, 5), "the rune collector holds five")
        RunePouchVarps.send(player)
        Assertions.assertEquals(listOf(Items.AIR_RUNE_556, Items.LAW_RUNE_563, Items.DUST_RUNE_4696, Items.NATURE_RUNE_561, Items.FIRE_RUNE_554),
            (0 until RunePouchVarps.SLOTS).map { getVarp(player, RunePouchVarps.FIRST + it) and 0xFFFF }, "the client is sent all five")
        Assertions.assertEquals(5, pouch.take(Items.LAW_RUNE_563, 10))
        Assertions.assertFalse(Items.LAW_RUNE_563 in pouch.contents)
    }

    @Test fun upgradingThePouchLeavesItsBankPlaceholderAPlaceholder() {
        // a pouch withdrawn from a bank that keeps placeholders, then made divine: one pouch, the placeholder still empty
        player.setAttribute("/save:academy:bank-placeholders", true)
        GearTiers.setTier(player, Gear.RUNE_POUCH, 1)
        player.bank.add(Item(RewardItems.RUNE_POUCH))
        player.bank.takeItem(0, 1)
        Assertions.assertEquals(0, player.bank.get(0)?.amount, "the placeholder")
        SlayerManager.getInstance(player).slayerPoints = 300
        GearTiers.unlock(player, Gear.RUNE_POUCH)
        val pouches = RewardItems.POUCHES.sumOf { player.inventory.getAmount(it) + player.bank.getAmount(it) }
        Assertions.assertEquals(1, pouches, "one pouch after the upgrade")
        Assertions.assertEquals(1, player.inventory.getAmount(RewardItems.ENHANCED_RUNE_POUCH))
        Assertions.assertEquals(RewardItems.ENHANCED_RUNE_POUCH, player.bank.get(0)?.id, "the placeholder is the divine pouch's")
        Assertions.assertEquals(0, player.bank.get(0)?.amount)
        player.removeAttribute("/save:academy:bank-placeholders")
    }

    @Test fun seedBoxHoldsEverySeedUpToItsTier() {
        val seeds = rewards.seeds
        Assertions.assertEquals(0, seeds.add(Items.RANARR_SEED_5295, 1), "no box yet")
        rewards.seedBoxTier = 1
        Assertions.assertEquals(100, seeds.add(Items.POTATO_SEED_5318, 150), "cheap seeds")
        Assertions.assertEquals(5, seeds.add(Items.RANARR_SEED_5295, 1_500), "herb seeds")
        Assertions.assertEquals(1, seeds.add(Items.ACORN_5312, 10), "tree seeds")
        Assertions.assertEquals(0, seeds.add(Items.OAK_SAPLING_5370, 1), "saplings aren't seeds")
        rewards.seedBoxTier = 3
        Assertions.assertEquals(95, seeds.add(Items.RANARR_SEED_5295, 50_000))
        Assertions.assertEquals(4_900, seeds.add(Items.POTATO_SEED_5318, 50_000))
        Assertions.assertTrue(SlayerRewards.SEEDS.size >= 60, "${SlayerRewards.SEEDS.size} seed types")
    }

    @Test fun fillAndEmptyMoveBetweenInventoryAndBox() {
        rewards.seedBoxTier = 3
        player.inventory.add(Item(Items.GUAM_SEED_5291, 1_200), Item(Items.POTATO_SEED_5318, 3), Item(Items.COINS_995, 7))
        Assertions.assertEquals(103, RewardMoves.fill(player, rewards.seeds))
        Assertions.assertEquals(1_100, player.inventory.getAmount(Items.GUAM_SEED_5291))
        Assertions.assertEquals(7, player.inventory.getAmount(Items.COINS_995))
        Assertions.assertEquals(2, RewardMoves.withdraw(player, rewards.seeds, Items.POTATO_SEED_5318, 2))
        Assertions.assertEquals(101, RewardMoves.empty(player, rewards.seeds))
        Assertions.assertTrue(rewards.seeds.contents.isEmpty())
    }

    @Test fun tiersCostSlayerOrSkillingPointsAndUnlockForBoth() {
        Assertions.assertEquals(listOf(600, 300, 300), Gear.RUNE_POUCH.tiers.map { it.cost })
        val slayer = SlayerManager.getInstance(player)
        slayer.slayerPoints = 899
        Assertions.assertEquals("You unlock the rune pouch.", GearTiers.unlock(player, Gear.RUNE_POUCH))
        Assertions.assertTrue(player.inventory.containsItem(Item(RewardItems.RUNE_POUCH)))
        Assertions.assertEquals("", GearTiers.unlock(player, Gear.RUNE_POUCH), "a point short")
        Assertions.assertFalse(rewards.enhancedPouch)
        content.skill.SkillingTasks.of(player).points = 300
        GearTiers.unlock(player, Gear.RUNE_POUCH, content.skill.slayer.Points.SKILLING) // the Skilling master's route
        Assertions.assertTrue(rewards.enhancedPouch, "unlocked for both routes")
        Assertions.assertEquals(0, content.skill.SkillingTasks.of(player).points)
        Assertions.assertTrue(player.inventory.containsItem(Item(RewardItems.ENHANCED_RUNE_POUCH)), "the pouch is made divine")
        Assertions.assertFalse(player.inventory.containsItem(Item(RewardItems.RUNE_POUCH)))
        Assertions.assertEquals(299, slayer.slayerPoints)
        Assertions.assertEquals(2 or (0 shl 3), getVarp(player, GearTiers.VARP) and 0b111111, "the client's tier varp")
    }

    @Test fun charmCollectorWaitsForWolfWhistle() {
        SlayerManager.getInstance(player).slayerPoints = 1_000
        Assertions.assertTrue(GearTiers.unlock(player, Gear.CHARM_COLLECTOR).contains("Wolf Whistle"))
        Assertions.assertEquals(0, GearTiers.tier(player, Gear.CHARM_COLLECTOR))
    }

    @Test fun aLostContainerIsReclaimedWithWhatItHeldAndKeepsItsTier() {
        GearTiers.setTier(player, Gear.HERB_SACK, 2)
        rewards.herbs.add(Items.GRIMY_GUAM_199, 50)
        Assertions.assertTrue(GearTiers.lost(player, Gear.HERB_SACK))
        Assertions.assertEquals("Reclaim your herb sack before upgrading it.", GearTiers.refusal(player, Gear.HERB_SACK))
        Assertions.assertEquals("You reclaim your large herb sack.", GearTiers.reclaim(player, Gear.HERB_SACK))
        Assertions.assertTrue(player.inventory.containsItem(Item(RewardItems.HERB_SACK)))
        Assertions.assertEquals(50, rewards.herbs.amount(Items.GRIMY_GUAM_199), "what it held is the player's still")
        Assertions.assertEquals(2, GearTiers.tier(player, Gear.HERB_SACK))
        Assertions.assertFalse(GearTiers.lost(player, Gear.HERB_SACK))
        Assertions.assertEquals("You still have your herb sack.", GearTiers.reclaim(player, Gear.HERB_SACK))
    }

    @Test fun aDeathDropsWhatCarriedContainersHold() {
        GearTiers.setTier(player, Gear.RUNE_POUCH, 1)
        GearTiers.setTier(player, Gear.SEED_BOX, 1)
        player.inventory.add(Item(RewardItems.RUNE_POUCH))
        rewards.pouch.add(Items.LAW_RUNE_563, 40)
        rewards.seeds.add(Items.POTATO_SEED_5318, 30) // the box is in the bank: what it holds stays
        player.bank.add(Item(RewardItems.SEED_BOX))
        fun laws() = core.game.node.item.GroundItemManager.getItems().filter { it.location == player.location && it.id == Items.LAW_RUNE_563 }.sumOf { it.amount }
        val lay = laws() // another test's, on the same tile
        GearTiers.onDeath(player, player)
        Assertions.assertTrue(rewards.pouch.contents.isEmpty())
        Assertions.assertEquals(30, rewards.seeds.amount(Items.POTATO_SEED_5318))
        Assertions.assertEquals(lay + 40, laws())
    }

    @Test fun aContainerDroppedJustBeforeADeathStillDropsWhatItHolds() {
        GearTiers.setTier(player, Gear.RUNE_POUCH, 1)
        GearTiers.setTier(player, Gear.HERB_SACK, 1)
        rewards.pouch.add(Items.LAW_RUNE_563, 40)
        rewards.herbs.add(Items.GRIMY_GUAM_199, 3)
        fun onFloor(id: Int) = core.game.node.item.GroundItemManager.getItems().filter { it.location == player.location && it.id == id && !it.isRemoved }.sumOf { it.amount }
        val laws = onFloor(Items.LAW_RUNE_563)
        val guams = onFloor(Items.GRIMY_GUAM_199) + onFloor(200)

        // dropped outside PvP: the runes stay in it, until a death within the minute
        GearTiers.dropped(player, RewardItems.RUNE_POUCH)
        Assertions.assertEquals(40, rewards.pouch.amount(Items.LAW_RUNE_563))
        GearTiers.onDeath(player, player)
        Assertions.assertTrue(rewards.pouch.contents.isEmpty())
        Assertions.assertEquals(laws + 40, onFloor(Items.LAW_RUNE_563))
        Assertions.assertEquals(3, rewards.herbs.amount(Items.GRIMY_GUAM_199), "a sack neither carried nor dropped keeps its herbs")

        // dropped in a PvP zone: what it holds falls out with it
        player.skullManager.isWilderness = true
        GearTiers.dropped(player, RewardItems.HERB_SACK)
        player.skullManager.isWilderness = false
        Assertions.assertTrue(rewards.herbs.contents.isEmpty())
        Assertions.assertEquals(guams + 3, onFloor(Items.GRIMY_GUAM_199) + onFloor(200))
    }

    @Test fun mastersSeedBoxGrowsTreeSeedsIntoSaplings() {
        Assertions.assertEquals(Items.OAK_SAPLING_5370, MastersSeedBox.sapling(Items.ACORN_5312))
        Assertions.assertEquals(Items.APPLE_SAPLING_5496, MastersSeedBox.sapling(Items.APPLE_TREE_SEED_5283))
        rewards.seedBoxTier = 3
        rewards.seeds.add(Items.ACORN_5312, 5)
        Assertions.assertEquals(0, rewards.seeds.room(Items.OAK_SAPLING_5370), "saplings wait for the top tier")
        rewards.seedBoxTier = 4
        MastersSeedBox.grow(player)
        Assertions.assertEquals(0, rewards.seeds.amount(Items.ACORN_5312))
        Assertions.assertEquals(5, rewards.seeds.amount(Items.OAK_SAPLING_5370))
        Assertions.assertTrue(MastersSeedBox.store(player, Items.YEW_SEED_5315, 2))
        Assertions.assertEquals(2, rewards.seeds.amount(Items.YEW_SAPLING_5373), "a seed that goes in comes out a sapling")
    }

    @Test fun pickpocketedSeedsGoIntoTheMastersSeedBox() {
        player.inventory.add(Item(RewardItems.SEED_BOX))
        rewards.seedBoxTier = 3
        Assertions.assertFalse(content.skill.slayer.GearPickup.seed(player, Item(Items.POTATO_SEED_5318, 2)), "the top tier's")
        rewards.seedBoxTier = 4
        // a Master Farmer's pickpocket, as ThievingListeners hands out its loot
        player.skills.setStaticLevel(core.game.node.entity.skill.Skills.THIEVING, 99)
        player.skills.setLevel(core.game.node.entity.skill.Skills.THIEVING, 99)
        val loot = content.skill.thieving.ThievingListeners.pickpocketRoll(player, 255.0, 255.0,
            core.api.utils.WeightBasedTable.create(core.api.utils.WeightedItem(Items.POTATO_SEED_5318, 3, 3, 1.0)))!!
        loot.forEach { if (!content.skill.slayer.GearPickup.seed(player, it)) player.inventory.add(it) }
        Assertions.assertEquals(3, rewards.seeds.amount(Items.POTATO_SEED_5318))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.POTATO_SEED_5318))
        Assertions.assertTrue(Gear.SEED_BOX.tiers[3].text.startsWith("Seeds from kills and pickpocketing go straight into it"))
    }

    @Test fun oldSavesBecomeTiers() {
        player.inventory.add(Item(RewardItems.ENHANCED_RUNE_POUCH))
        player.bank.add(Item(content.system.CollectorItems.CHARM_COLLECTOR))
        rewards.legacySeedTier = 2
        GearTiers.migrate(player)
        Assertions.assertEquals(2, GearTiers.tier(player, Gear.RUNE_POUCH))
        Assertions.assertEquals(2, GearTiers.tier(player, Gear.CHARM_COLLECTOR), "it already collected drops")
        Assertions.assertEquals(2, GearTiers.tier(player, Gear.SEED_BOX))
        Assertions.assertEquals(0, GearTiers.tier(player, Gear.LOOTING_BAG))
    }

    @Test fun spellsDrawFromACarriedPouch() {
        rewards.pouch.add(Items.LAW_RUNE_563, 5)
        player.inventory.add(Item(Items.LAW_RUNE_563, 1), Item(Items.AIR_RUNE_556, 10))
        val cost = arrayOf(Item(Items.LAW_RUNE_563, 3), Item(Items.AIR_RUNE_556, 3))
        Assertions.assertNotNull(SpellUtils.hasRunes(player, cost), "the pouch isn't carried")
        player.inventory.add(Item(RewardItems.RUNE_POUCH))
        Assertions.assertNull(SpellUtils.hasRunes(player, cost))
        Assertions.assertTrue(RunePouchSpells.remove(player, player.getAttribute("spell:runes", ArrayList<Item>())))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.LAW_RUNE_563), "the inventory's go first")
        Assertions.assertEquals(3, rewards.pouch.amount(Items.LAW_RUNE_563))
        Assertions.assertEquals(7, player.inventory.getAmount(Items.AIR_RUNE_556))
    }

    @Test fun pouchContentsAreSentOnDepositCastEmptyAndLogin() {
        fun sent() = (0 until RunePouchVarps.SLOTS).map { getVarp(player, RunePouchVarps.FIRST + it) }
        player.inventory.add(Item(RewardItems.RUNE_POUCH), Item(Items.LAW_RUNE_563, 5), Item(Items.AIR_RUNE_556, 10))
        RunePouchInterface.moved(player, Items.LAW_RUNE_563, Int.MAX_VALUE, withdraw = false)
        RunePouchInterface.moved(player, Items.AIR_RUNE_556, Int.MAX_VALUE, withdraw = false)
        Assertions.assertEquals(listOf(563 or (5 shl 16), 556 or (10 shl 16), 0, 0, 0), sent())
        Assertions.assertTrue(RunePouchSpells.remove(player, listOf(Item(Items.LAW_RUNE_563, 2))))
        Assertions.assertEquals(563 or (3 shl 16), sent()[0], "a cast from the pouch")
        InteractionListeners.run(RewardItems.RUNE_POUCH, IntType.ITEM, "empty", player, player.inventory[0])
        Assertions.assertEquals(listOf(0, 0, 0, 0, 0), sent())
        RunePouchLogin().login(player)
        rewards.pouch.add(Items.DEATH_RUNE_560, 7) // the save's content hooks load the pouch after the login hooks (LoginParser)
        TestUtils.advanceTicks(2, false)
        Assertions.assertEquals(560 or (7 shl 16), sent()[0], "sent once the save has loaded")
    }

    /** The session key's varps were the pouch's 2nd and 3rd, so its resend after login wiped them. */
    @Test fun theSessionKeyAndThePouchKeepToTheirOwnVarps() {
        player.inventory.add(Item(RewardItems.RUNE_POUCH))
        rewards.enhancedPouch = true
        for (rune in listOf(Items.LAW_RUNE_563, Items.AIR_RUNE_556, Items.NATURE_RUNE_561, Items.FIRE_RUNE_554)) rewards.pouch.add(rune, 9)
        RunePouchVarps.send(player)
        platform.live.Access.issue(player)
        TestUtils.advanceTicks(5, false) // the key goes again once the client is in the game
        Assertions.assertEquals(listOf(563, 556, 561, 554), (0 until 4).map { getVarp(player, RunePouchVarps.FIRST + it) and 0xFFFF })
        Assertions.assertTrue(listOf(platform.live.Access.VARP_KEY_HI, platform.live.Access.VARP_KEY_LO).none { it in RunePouchVarps.FIRST until RunePouchVarps.FIRST + RunePouchVarps.SLOTS })
    }

    @Test fun savesAndLoads() {
        rewards.enhancedPouch = true
        rewards.seedBoxTier = 2
        rewards.pouch.add(Items.DEATH_RUNE_560, 123)
        rewards.seeds.add(Items.TORSTOL_SEED_5304, 20)
        rewards.herbs.add(Items.GRIMY_RANARR_207, 12)
        rewards.unlocks.add(Capability.SLUG_SALTER.name)
        rewards.tools.add(Items.HAMMER_2347)
        GearTiers.setTier(player, Gear.TOOLBELT, 3)
        val save = JSONObject()
        SlayerRewardsSave().savePlayer(player, save)
        player.removeAttribute("academy:slayer-rewards")
        SlayerRewardsSave().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as JSONObject)
        Assertions.assertTrue(rewards.enhancedPouch)
        Assertions.assertEquals(2, rewards.seedBoxTier)
        Assertions.assertEquals(123, rewards.pouch.amount(Items.DEATH_RUNE_560))
        Assertions.assertEquals(20, rewards.seeds.amount(Items.TORSTOL_SEED_5304))
        Assertions.assertEquals(12, rewards.herbs.amount(Items.GRIMY_RANARR_207))
        Assertions.assertEquals(3, GearTiers.tier(player, Gear.TOOLBELT))
        Assertions.assertTrue(Capability.SLUG_SALTER.has(player))
        Assertions.assertEquals(setOf(Items.HAMMER_2347), rewards.tools)
    }

    @Test fun cacheHasTheNewItems() {
        Assertions.assertEquals("Rune pouch", ItemDefinition.forId(RewardItems.RUNE_POUCH).name)
        Assertions.assertEquals("Enhanced rune pouch", ItemDefinition.forId(RewardItems.ENHANCED_RUNE_POUCH).name)
        Assertions.assertEquals("Seed box", ItemDefinition.forId(RewardItems.SEED_BOX).name)
        Assertions.assertEquals(listOf("Fill", "Empty", "Check", null, "Drop"), ItemDefinition.forId(RewardItems.SEED_BOX).options.toList())
        Assertions.assertEquals(listOf("Open", "Empty", "Configure", null, "Drop"), ItemDefinition.forId(RewardItems.RUNE_POUCH).options.toList(), "Open is the left click, as OSRS's; its window fills and checks")
        Assertions.assertEquals(listOf("Open", "Empty", "Configure", null, "Drop"), ItemDefinition.forId(RewardItems.ENHANCED_RUNE_POUCH).options.toList())
        val edits = File("tools/cache/src/Edits.kt").readText()
        Assertions.assertEquals("Herb sack", ItemDefinition.forId(RewardItems.HERB_SACK).name)
        Assertions.assertEquals(listOf("Fill", "Empty", "Check", null, "Drop"), ItemDefinition.forId(RewardItems.HERB_SACK).options.toList())
        for (id in intArrayOf(RewardItems.RUNE_POUCH, RewardItems.ENHANCED_RUNE_POUCH, RewardItems.SEED_BOX, RewardItems.HERB_SACK)) {
            Assertions.assertTrue("NewObj($id," in edits, "Edits.kt adds $id")
        }
    }

    @Test fun herbSackHoldsThirtyOfEachGrimyHerb() {
        val herbs = rewards.herbs
        Assertions.assertEquals(14, SlayerRewards.HERBS.size)
        Assertions.assertEquals(30, herbs.add(Items.GRIMY_GUAM_199, 40))
        Assertions.assertEquals(30, herbs.add(Items.GRIMY_TORSTOL_219, 30))
        Assertions.assertEquals(0, herbs.add(Items.CLEAN_GUAM_249, 1), "clean herbs stay out")
        Assertions.assertEquals(0, herbs.add(Items.GRIMY_SPIRIT_WEED_12174, 1), "OSRS's sack has no spirit weed")
        Assertions.assertEquals(0, herbs.add(Items.EYE_OF_NEWT_221, 1), "secondaries wait for the third tier")
        GearTiers.setTier(player, Gear.HERB_SACK, 3)
        Assertions.assertEquals(70, herbs.add(Items.GRIMY_GUAM_199, 100), "100 from the second")
        Assertions.assertEquals(100, herbs.add(Items.EYE_OF_NEWT_221, 150))
    }

    @Test fun herbSackFillsEmptiesAndTakesPickups() {
        player.inventory.add(Item(RewardItems.HERB_SACK), Item(Items.GRIMY_IRIT_209, 1), Item(Items.GRIMY_IRIT_209, 1), Item(Items.COINS_995, 5))
        InteractionListeners.run(RewardItems.HERB_SACK, IntType.ITEM, "fill", player, player.inventory[0])
        Assertions.assertEquals(2, rewards.herbs.amount(Items.GRIMY_IRIT_209))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.GRIMY_IRIT_209))
        Assertions.assertTrue(HerbSack.takes(player, Item(Items.GRIMY_IRIT_209)), "picked-up herbs go in from the first tier")
        Assertions.assertFalse(HerbSack.takes(player, Item(Items.CLEAN_IRIT_259)))
        rewards.herbs.add(Items.GRIMY_IRIT_209, 28)
        Assertions.assertFalse(HerbSack.takes(player, Item(Items.GRIMY_IRIT_209)), "full")
        InteractionListeners.run(RewardItems.HERB_SACK, IntType.ITEM, "empty", player, player.inventory[0])
        Assertions.assertEquals(26, player.inventory.getAmount(Items.GRIMY_IRIT_209), "as far as the inventory has room")
        Assertions.assertEquals(4, rewards.herbs.amount(Items.GRIMY_IRIT_209))
        player.inventory.remove(Item(RewardItems.HERB_SACK))
        Assertions.assertFalse(HerbSack.takes(player, Item(Items.GRIMY_GUAM_199)), "not carried")
    }

    @Test fun runeCollectorTakesPickedUpRunesOfATypeItHolds() {
        player.inventory.add(Item(RewardItems.ENHANCED_RUNE_POUCH))
        rewards.pouch.add(Items.LAW_RUNE_563, 10)
        GearTiers.setTier(player, Gear.RUNE_POUCH, 2)
        Assertions.assertFalse(HerbSack.takes(player, Item(Items.LAW_RUNE_563, 5)), "not below the top tier")
        GearTiers.setTier(player, Gear.RUNE_POUCH, 3)
        Assertions.assertTrue(HerbSack.takes(player, Item(Items.LAW_RUNE_563, 5)))
        Assertions.assertFalse(HerbSack.takes(player, Item(Items.NATURE_RUNE_561, 5)), "only a type already in it")
        Assertions.assertTrue(HerbSack.store(player, Item(Items.LAW_RUNE_563, 5)))
        Assertions.assertEquals(15, rewards.pouch.amount(Items.LAW_RUNE_563))
        Assertions.assertEquals(Items.LAW_RUNE_563 or (15 shl 16), getVarp(player, RunePouchVarps.FIRST), "the client is told")
        player.inventory.clear()
        Assertions.assertFalse(HerbSack.takes(player, Item(Items.LAW_RUNE_563, 5)), "not carried")
    }

    @Test fun configureTurnsTheCollectorsPickupsOffAndOnAndKeepsItInTheSave() {
        player.inventory.add(Item(RewardItems.RUNE_POUCH))
        rewards.pouch.add(Items.LAW_RUNE_563, 10)
        GearTiers.setTier(player, Gear.RUNE_POUCH, 3)
        Assertions.assertTrue(HerbSack.takes(player, Item(Items.LAW_RUNE_563, 5)), "on by default")
        Assertions.assertTrue(InteractionListeners.run(RewardItems.RUNE_POUCH, IntType.ITEM, "configure", player, player.inventory[0]))
        Assertions.assertFalse(HerbSack.takes(player, Item(Items.LAW_RUNE_563, 5)))
        Assertions.assertEquals(true, player.saveVarp[RunePouchInterface.VARP_AUTO])
        RunePouchInterface.configure(player)
        Assertions.assertTrue(HerbSack.takes(player, Item(Items.LAW_RUNE_563, 5)))
    }

    @Test fun pouchOffersOpenAndEmptyOnly() {
        player.inventory.add(Item(RewardItems.RUNE_POUCH), Item(Items.LAW_RUNE_563, 5))
        Assertions.assertFalse(InteractionListeners.run(RewardItems.RUNE_POUCH, IntType.ITEM, "fill", player, player.inventory[0]))
        Assertions.assertFalse(InteractionListeners.run(RewardItems.RUNE_POUCH, IntType.ITEM, "check", player, player.inventory[0]))
        Assertions.assertEquals(0, rewards.pouch.amount(Items.LAW_RUNE_563))
    }

    @Test fun pouchHerbSackAndSeedBoxEmptyIntoTheOpenBank() {
        rewards.pouch.add(Items.LAW_RUNE_563, 500)
        rewards.herbs.add(Items.GRIMY_RANARR_207, 12)
        rewards.seedBoxTier = 1
        rewards.seeds.add(Items.POTATO_SEED_5318, 40)
        player.inventory.add(Item(RewardItems.RUNE_POUCH), Item(RewardItems.HERB_SACK), Item(RewardItems.SEED_BOX))
        player.bank.open()
        InteractionListeners.run(RewardItems.RUNE_POUCH, IntType.ITEM, "empty", player, player.inventory[0])
        InteractionListeners.run(RewardItems.HERB_SACK, IntType.ITEM, "empty", player, player.inventory[1])
        InteractionListeners.run(RewardItems.SEED_BOX, IntType.ITEM, "empty", player, player.inventory[2])
        Assertions.assertEquals(500, player.bank.getAmount(Items.LAW_RUNE_563))
        Assertions.assertEquals(12, player.bank.getAmount(Items.GRIMY_RANARR_207))
        Assertions.assertEquals(40, player.bank.getAmount(Items.POTATO_SEED_5318))
        Assertions.assertTrue(rewards.pouch.contents.isEmpty() && rewards.herbs.contents.isEmpty() && rewards.seeds.contents.isEmpty())
        Assertions.assertEquals(3, player.inventory.itemCount(), "not into the inventory")
        player.bank.close()
    }

    @Test fun seedBoxFillsFromTheBank() {
        rewards.seedBoxTier = 1
        player.inventory.add(Item(RewardItems.SEED_BOX))
        player.bank.add(Item(Items.RANARR_SEED_5295, 1_500), Item(Items.POTATO_SEED_5318, 20), Item(Items.COINS_995, 100))
        player.bank.open()
        InteractionListeners.run(RewardItems.SEED_BOX, IntType.ITEM, "fill", player, player.inventory[0])
        player.bank.close()
        Assertions.assertEquals(5, rewards.seeds.amount(Items.RANARR_SEED_5295), "up to the box's capacity for a herb seed")
        Assertions.assertEquals(1_495, player.bank.getAmount(Items.RANARR_SEED_5295))
        Assertions.assertEquals(20, rewards.seeds.amount(Items.POTATO_SEED_5318))
        Assertions.assertEquals(0, player.bank.getAmount(Items.POTATO_SEED_5318))
        Assertions.assertEquals(100, player.bank.getAmount(Items.COINS_995))
    }

    @Test fun rewardsWindowTabsConfirmAndBuy() {
        val slayer = SlayerManager.getInstance(player)
        slayer.slayerPoints = 1_000
        W.open(player)
        Assertions.assertEquals(W.HANDLED or W.UNLOCK_TAB, getVarp(player, W.VARP))
        W.click(player, W.OP1, W.TAB + W.BUY_TAB)
        Assertions.assertEquals(W.HANDLED or W.BUY_TAB, getVarp(player, W.VARP))
        // Ring of slaying, Buy-5: five rings, 75 points each
        W.click(player, W.OP3, W.BUY + 1)
        Assertions.assertEquals(5, player.inventory.getAmount(Items.RING_OF_SLAYING8_13281))
        Assertions.assertEquals(1_000 - 5 * 75, slayer.slayerPoints)
        W.click(player, W.OP1, W.BUY + 1) // Value spends nothing
        Assertions.assertEquals(625, slayer.slayerPoints)

        // Unlock asks first: Ring bling (the first entry) for 300
        W.click(player, W.OP1, W.ENTRY)
        Assertions.assertEquals(W.HANDLED or W.BUY_TAB or W.CONFIRMING, getVarp(player, W.VARP))
        Assertions.assertFalse(slayer.flags.isRingUnlocked())
        W.click(player, W.OP1, W.BACK)
        Assertions.assertEquals(W.HANDLED or W.BUY_TAB, getVarp(player, W.VARP))
        W.click(player, W.OP1, W.ENTRY)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertTrue(slayer.flags.isRingUnlocked())
        Assertions.assertEquals(325, slayer.slayerPoints)
        W.click(player, W.OP1, W.CONFIRM) // nothing left to confirm
        Assertions.assertEquals(325, slayer.slayerPoints)
    }

    @Test fun aMonsterThatHidesAsAnotherCountsForItsTaskWhenItDies() {
        val slayer = SlayerManager.getInstance(player)
        player.hook(core.api.Event.NPCKilled, slayer) // as a login does
        for (b in listOf(content.skill.slayer.Zygomites(), content.area.lumbridge.WallBeastBehavior())) core.game.node.entity.npc.NPCBehavior.register(b.ids, b) // as ClassScanner does
        for ((hidden, fought, task) in listOf(Triple(3344, 3346, content.skill.slayer.Tasks.MUTATED_ZYGOMITES), Triple(2058, 7823, content.skill.slayer.Tasks.WALL_BEASTS))) {
            slayer.task = task
            slayer.amount = 40
            val npc = core.game.node.entity.npc.NPC.create(hidden, player.location).also { it.init() }
            try {
                npc.transform(fought)
                npc.finalizeDeath(player)
                Assertions.assertEquals(39, slayer.amount, "$task")
                npc.behavior.onRespawn(npc)
                Assertions.assertEquals(hidden, npc.id, "hidden again once it is back")
            } finally { npc.clear() }
        }
    }

    @Test fun rewardsWindowCancelsBlocksAndUnblocksTasks() {
        val slayer = SlayerManager.getInstance(player)
        slayer.slayerPoints = 200
        slayer.task = content.skill.slayer.Tasks.HILL_GIANTS
        slayer.amount = 40
        W.click(player, W.OP1, W.CANCEL)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertFalse(slayer.hasTask())
        Assertions.assertEquals(170, slayer.slayerPoints)

        slayer.amount = 40
        W.click(player, W.OP1, W.BLOCK)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertEquals(listOf(content.skill.slayer.Tasks.HILL_GIANTS), slayer.removed)
        Assertions.assertEquals(70, slayer.slayerPoints)
        W.click(player, W.OP1, W.BLOCKED)
        W.click(player, W.OP1, W.CONFIRM)
        Assertions.assertTrue(slayer.removed.isEmpty())
        Assertions.assertEquals(70, slayer.slayerPoints, "unblocking is free")
    }

    /** A save from before Task storage was removed: the unlock, a stored task. */
    private fun oldSave(points: Int) {
        SlayerManager.getInstance(player).slayerPoints = points
        val json = JSONObject()
        json["academySlayerRewards"] = org.json.simple.parser.JSONParser().parse(
            """{"tiers":[],"unlocks":["TASK_STORAGE","SLUG_SALTER"],"tools":[],"storedTask":"HILL_GIANTS","storedAmount":"9"}""")
        SlayerRewardsSave().parsePlayer(player, json)
    }

    private fun messages(during: () -> Unit): String {
        val session = player.details.session as MockSession
        session.receivedPackets.clear()
        during()
        core.net.packet.PacketWriteQueue.flush()
        return session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
    }

    @Test fun taskStorageIsRefundedOnceAtLoginAndItsStoredTaskTakenUp() {
        val slayer = SlayerManager.getInstance(player)
        oldSave(100)
        val text = messages { TaskStorageRefund.refund(player) }
        Assertions.assertTrue("Task storage was removed; 500 Slayer points refunded." in text, text)
        Assertions.assertTrue("Your stored task, ${content.skill.slayer.Tasks.HILL_GIANTS.getName()}, is now your task." in text, text)
        Assertions.assertEquals(600, slayer.slayerPoints)
        Assertions.assertEquals(content.skill.slayer.Tasks.HILL_GIANTS to 9, slayer.task to slayer.amount)
        Assertions.assertEquals(setOf(Capability.SLUG_SALTER.name), rewards.unlocks)
        val save = JSONObject()
        SlayerRewardsSave().savePlayer(player, save)
        val saved = save["academySlayerRewards"] as JSONObject
        Assertions.assertNull(saved["storedTask"], "the stored task is dropped from the save")
        Assertions.assertEquals(true, saved["storageRefunded"])

        player.removeAttribute("academy:slayer-rewards") // the next login: refunded already
        SlayerRewardsSave().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as JSONObject)
        rewards.unlocks.add("TASK_STORAGE")
        TaskStorageRefund.refund(player)
        Assertions.assertEquals(600, slayer.slayerPoints, "once")
    }

    @Test fun aStoredTaskIsDiscardedWhenThePlayerHasOne() {
        val slayer = SlayerManager.getInstance(player)
        slayer.task = content.skill.slayer.Tasks.GOBLINS
        slayer.amount = 15
        oldSave(0)
        val text = messages { TaskStorageRefund.refund(player) }
        Assertions.assertTrue("Task storage was removed; 500 Slayer points refunded." in text, text)
        Assertions.assertTrue("Your stored task, ${content.skill.slayer.Tasks.HILL_GIANTS.getName()}, was discarded: you already have one." in text, text)
        Assertions.assertEquals(content.skill.slayer.Tasks.GOBLINS to 15, slayer.task to slayer.amount)
        Assertions.assertEquals(500, slayer.slayerPoints)
    }

    @Test fun theUnlockListsNoLongerHaveTaskStorage() {
        Assertions.assertTrue(Capability.values().none { it.name == "TASK_STORAGE" || it.label == "Task storage" })
        Assertions.assertTrue(content.skill.SkillingUnlock.values().none { it.name == "TASK_STORAGE" || it.label == "Task storage" })
        for (skilling in listOf(false, true)) {
            Assertions.assertTrue(W.entries(skilling).none { it.capability?.label == "Task storage" })
        }
    }

    @Test fun unlockEntriesListGearThenCapabilitiesAndTheSkillingModeTheSameGear() {
        val entries = W.entries(skilling = false)
        Assertions.assertTrue(entries.size <= W.ENTRIES)
        Assertions.assertEquals(listOf(Capability.RING_BLING, Capability.MALEVOLENT_MASQUERADE), entries.take(2).map { it.capability })
        Assertions.assertEquals(Gear.values().toList(), entries.drop(2).take(Gear.values().size).map { it.gear })
        Assertions.assertEquals(Gear.values().toList(), W.entries(skilling = true).mapNotNull { it.gear })
        GearTiers.setTier(player, Gear.SEED_BOX, 2)
        player.inventory.add(Item(RewardItems.SEED_BOX))
        val data = W.entryData(player, content.skill.slayer.SlayerRewardsInterface.Entry(gear = Gear.SEED_BOX)).split("|")
        Assertions.assertEquals(listOf("G", "g${Gear.SEED_BOX.ordinal}:2", "Large seed box"), data.take(3))
        Assertions.assertTrue(data[3].startsWith("Next: Holds 5,000"), data[3])
        Assertions.assertTrue(data[8].contains("400 points"), "the price on its own line: ${data[8]}")
        Assertions.assertEquals(listOf("4", "2", ""), data.subList(4, 7))
        Assertions.assertEquals(4, data[7].split("~").size)
    }

    @Test fun toolLeprechaunsHaveNoRewardsOptionOrGearTalk() {
        for (id in content.skill.farming.TL_IDS) {
            Assertions.assertFalse(core.cache.def.impl.NPCDefinition.forId(id).options.any { it == "Rewards" }, "npc $id has a Rewards option")
        }
        val dialogue = File("src/main/content/skill/farming/ToolLeprechaunDialogue.kt").readText()
        Assertions.assertFalse(dialogue.contains("What gear do you sell?"), "the leprechauns still talk about gear")
    }

    @Test fun mastersRewardsOptionOpensTheWindowWithoutSmokingKills() {
        Assertions.assertFalse(core.api.hasRequirement(player, content.data.Quests.SMOKING_KILLS, false))
        content.skill.slayer.SlayerRewardPlugin().SlayerMasterPlugin().handle(player, core.game.node.entity.npc.NPC(8273), "rewards")
        Assertions.assertNotNull(player.interfaceManager.getComponent(W.IFACE), "the right-click opens the window, as the dialogue does")
    }

    @Test fun unlocksGateTheirTasks() {
        Assertions.assertFalse(Capability.allows(player, content.skill.slayer.Tasks.RED_DRAGONS))
        Assertions.assertTrue(Capability.allows(player, content.skill.slayer.Tasks.HILL_GIANTS))
        rewards.unlocks.add(Capability.SEEING_RED.name)
        Assertions.assertTrue(Capability.allows(player, content.skill.slayer.Tasks.RED_DRAGONS))
    }

    @Test fun eachTaskUnlockGatesItsOwnTasksAndIsInTheWindow() {
        val caps = W.entries(skilling = false).mapNotNull { it.capability }
        for (c in listOf(Capability.SEEING_RED, Capability.BASILOCKED, Capability.ACTUAL_VAMPYRE_SLAYER, Capability.WARPED_REALITY)) {
            Assertions.assertTrue(c in caps, "${c.label} in the window")
            Assertions.assertTrue(c.tasks.isNotEmpty() && c.tasks.none { Capability.allows(player, it) }, "${c.label}: not before")
            rewards.unlocks.add(c.name)
            Assertions.assertTrue(c.tasks.all { Capability.allows(player, it) }, "${c.label}: after")
        }
    }

    @Test fun dulyNotedNotesMithrilDragonBarsOnTaskOnly() {
        val dragon = core.game.node.entity.npc.NPC(content.skill.slayer.Tasks.MITHRIL_DRAGONS.ids[0])
        val bars = Item(Items.MITHRIL_BAR_2359, 3)
        Assertions.assertEquals(Items.MITHRIL_BAR_2359, Capability.drop(player, dragon, bars).id, "not unlocked")
        rewards.unlocks.add(Capability.DULY_NOTED.name)
        Assertions.assertEquals(Items.MITHRIL_BAR_2359, Capability.drop(player, dragon, bars).id, "not on task")
        SlayerManager.getInstance(player).task = content.skill.slayer.Tasks.MITHRIL_DRAGONS
        Assertions.assertEquals(Items.MITHRIL_BAR_2360 to 3, Capability.drop(player, dragon, bars).let { it.id to it.amount })
        Assertions.assertEquals(Items.RUNITE_BAR_2363, Capability.drop(player, dragon, Item(Items.RUNITE_BAR_2363)).id, "only the mithril bars")
    }

    @Test fun theGoldAccumulatorPutsAKillsCoinsInTheInventory() {
        val here = core.game.world.map.Location.create(3222, 3218, 0)
        val demon = core.game.node.entity.npc.NPC(org.rs09.consts.NPCs.LESSER_DEMON_82, here)
        fun drop(item: Item) = core.game.node.entity.npc.drop.NPCDropTables(demon.definition).createDrop(item, player, demon, here)
        val forty = platform.scaling.Drops.coins(Item(Items.COINS_995, 40)).amount // the world's coin dial
        // Given a player who has not bought it: the coins fall
        drop(Item(Items.COINS_995, 40))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.COINS_995), "not unlocked")
        // When it is unlocked, a kill's coins go to the inventory and nothing else does
        rewards.unlocks.add(Capability.GOLD_ACCUMULATOR.name)
        drop(Item(Items.COINS_995, 40))
        drop(Item(Items.RUNITE_BAR_2363))
        Assertions.assertEquals(forty, player.inventory.getAmount(Items.COINS_995))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.RUNITE_BAR_2363), "only the coins")
        // And with no room for coins, they fall as before
        player.inventory.clear()
        player.inventory.add(Item(Items.RUNITE_BAR_2363, 28))
        drop(Item(Items.COINS_995, 40))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.COINS_995), "a full inventory")
    }

    @Test fun eitherMasterSellsTheGoldAccumulatorAndItIsOneUnlock() {
        val skilling = content.skill.SkillingUnlock.GOLD_ACCUMULATOR
        Assertions.assertTrue(W.entries(false).any { it.capability == Capability.GOLD_ACCUMULATOR }, "the Slayer master's window")
        Assertions.assertTrue(W.entries(true).any { it.capability == skilling }, "the Skilling master's window")
        // When it is bought with skilling points
        content.skill.SkillingTasks.of(player).points = skilling.cost
        Assertions.assertEquals("You have unlocked Gold accumulator.", skilling.buy(player))
        // Then the points are spent and both windows show it unlocked
        Assertions.assertEquals(0, content.skill.SkillingTasks.of(player).points)
        Assertions.assertTrue(Capability.GOLD_ACCUMULATOR.has(player) && skilling.has(player))
        Assertions.assertEquals("You have already unlocked Gold accumulator.", Capability.GOLD_ACCUMULATOR.buy(player))
    }

    @Test fun blockSlotsScaleWithQuestPointsUpToEightAtTheMax() {
        Assertions.assertEquals(listOf(50, 100, 150, 200, 250, 300, 350, 400), (1..8).map { W.blockRequirement(it, 400) })
        Assertions.assertEquals(listOf(38, 75, 113, 150, 188, 225, 263, 300), (1..8).map { W.blockRequirement(it, 300) }, "under 400 the steps shrink")
        Assertions.assertEquals(0, W.blockSlots(49, 400))
        Assertions.assertEquals(4, W.blockSlots(200, 400))
        Assertions.assertEquals(7, W.blockSlots(399, 400))
        Assertions.assertEquals(8, W.blockSlots(146, 146), "every quest done")
        Assertions.assertEquals(7, W.blockSlots(145, 146))
    }

    @Test fun pouchWindowMovesRunesByTheChosenAmount() {
        val p = RunePouchInterface
        fun runes() = player.inventory.getAmount(Items.LAW_RUNE_563) + rewards.pouch.amount(Items.LAW_RUNE_563)
        player.inventory.add(Item(RewardItems.RUNE_POUCH), Item(Items.LAW_RUNE_563, 20), Item(Items.COINS_995, 5))
        p.open(player)
        p.click(player, OP1, p.INV + 1) // Deposit-1
        p.click(player, OP2, p.INV + 1) // Deposit-5
        Assertions.assertEquals(6, rewards.pouch.amount(Items.LAW_RUNE_563))
        p.click(player, OP4, p.INV + 2) // coins: Deposit-All
        Assertions.assertEquals(5, player.inventory.getAmount(Items.COINS_995), "only runes go in")
        p.click(player, OP2, p.SLOT) // Withdraw-5 from the first slot
        Assertions.assertEquals(1, rewards.pouch.amount(Items.LAW_RUNE_563))
        Assertions.assertEquals(563 or (1 shl 16), getVarp(player, RunePouchVarps.FIRST), "the client's slot follows")
        p.click(player, OP4, p.SLOT) // Withdraw-All
        Assertions.assertTrue(rewards.pouch.contents.isEmpty())
        Assertions.assertEquals(20, runes(), "nothing lost or made")
        p.click(player, OP4, p.SLOT) // an empty slot does nothing
        Assertions.assertEquals(20, runes())

        player.inventory.add(Item(Items.AIR_RUNE_556, 20_000))
        p.click(player, OP4, p.INV + player.inventory.getSlot(Item(Items.AIR_RUNE_556)))
        Assertions.assertEquals(16_000, rewards.pouch.amount(Items.AIR_RUNE_556), "16,000 of a type")
        Assertions.assertEquals(4_000, player.inventory.getAmount(Items.AIR_RUNE_556))
        player.inventory.add(Item(Items.FIRE_RUNE_554, 3), Item(Items.WATER_RUNE_555, 3))
        p.moved(player, Items.LAW_RUNE_563, 1, withdraw = false)
        p.moved(player, Items.FIRE_RUNE_554, 1, withdraw = false)
        Assertions.assertEquals(0, p.moved(player, Items.WATER_RUNE_555, 1, withdraw = false), "a fourth type")
        p.click(player, OP2, p.QTY + 3)
        Assertions.assertEquals(3, getVarp(player, p.VARP_QTY), "All picked for the left click")
    }

    @Test fun seedVaultListsByCategoryAndMovesSeeds() {
        val v = SeedBoxInterface
        rewards.seedBoxTier = 3
        rewards.seeds.add(Items.ACORN_5312, 3)
        rewards.seeds.add(Items.APPLE_TREE_SEED_5283, 2)
        rewards.seeds.add(Items.GUAM_SEED_5291, 4)
        rewards.seeds.add(Items.POTATO_SEED_5318, 10)
        rewards.seeds.add(Items.ONION_SEED_5319, 1)
        val items = v.items(rewards)
        Assertions.assertEquals(listOf(Items.POTATO_SEED_5318, Items.ONION_SEED_5319, Items.GUAM_SEED_5291, Items.ACORN_5312, Items.APPLE_TREE_SEED_5283), items.map { it.id })
        Assertions.assertEquals("Allotment:0,Herbs:2,Trees:3,Fruit Trees:4", v.categories(items))

        v.open(player)
        v.click(player, v.VAULT, OP2, v.CELL, -1) // potatoes: Withdraw-5
        v.click(player, v.VAULT, OP3, v.CELL + 2, -1) // guam: Withdraw-10 takes the 4 there are
        Assertions.assertEquals(5, player.inventory.getAmount(Items.POTATO_SEED_5318))
        Assertions.assertEquals(4, player.inventory.getAmount(Items.GUAM_SEED_5291))
        Assertions.assertEquals(listOf(Items.POTATO_SEED_5318, Items.ONION_SEED_5319, Items.ACORN_5312, Items.APPLE_TREE_SEED_5283), v.items(rewards).map { it.id }, "the guam's slot gone")
        val potatoes = player.inventory.getSlot(Item(Items.POTATO_SEED_5318))
        v.click(player, v.SIDE, OP1, 0, potatoes) // Deposit-1 on the side panel
        Assertions.assertEquals(6, rewards.seeds.amount(Items.POTATO_SEED_5318))
        player.inventory.add(Item(Items.RANARR_SEED_5295, 1_500), Item(Items.COINS_995, 9))
        v.click(player, v.VAULT, OP1, v.DEPOSIT, -1) // Deposit All from Inventory
        Assertions.assertEquals(100, rewards.seeds.amount(Items.RANARR_SEED_5295), "the tier's capacity for a herb seed")
        Assertions.assertEquals(1_400, player.inventory.getAmount(Items.RANARR_SEED_5295))
        Assertions.assertEquals(9, player.inventory.getAmount(Items.COINS_995))
        Assertions.assertEquals(10, rewards.seeds.amount(Items.POTATO_SEED_5318) + player.inventory.getAmount(Items.POTATO_SEED_5318), "nothing lost or made")
        Assertions.assertEquals(4, rewards.seeds.amount(Items.GUAM_SEED_5291) + player.inventory.getAmount(Items.GUAM_SEED_5291))
        v.click(player, v.VAULT, OP1, v.QTY + 2, -1)
        Assertions.assertEquals(2, getVarp(player, v.VARP_QTY), "10 picked for the left click")
    }
}
