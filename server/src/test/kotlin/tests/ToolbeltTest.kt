package tests

import PitfallListeners
import TestUtils
import content.data.skill.SkillingTool
import content.interfaces.JewelleryInterface
import content.skill.crafting.JewelleryCrafting
import content.skill.firemaking.FiremakingListener
import content.skill.fishing.FishingListener
import content.skill.crafting.GlassCraftingListener
import content.skill.crafting.LightSourceLighter
import content.skill.herblore.GrindItemPlugin
import core.game.component.Component
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import content.skill.MakeX
import core.game.node.entity.npc.NPC
import content.skill.slayer.SlayerManager
import core.api.getVarp
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import content.skill.farming.FarmingPatch
import content.skill.farming.Plantable
import content.skill.farming.UseWithPatchHandler
import content.minigame.barrows.BarrowsCrypt
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import content.skill.slayer.Capability
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.SlayerRewards
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationRewards
import content.item.Toolbelt
import content.item.ToolbeltInterface
import content.item.ToolbeltListeners
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.io.File

/** The toolbelt and Slayer belt (content.item): tools on the account count as carried, by tier. */
class ToolbeltTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ToolbeltListeners().defineListeners()
        }
    }

    private val player = TestUtils.getMockPlayer("toolbelt")
    private val rewards get() = SlayerRewards.of(player)

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.removeAttribute("academy:slayer-rewards")
        player.setAttribute("slayer-manager", SlayerManager(player))
    }

    @Test fun aToolOnTheBeltCountsAsCarriedAndIsntUsedUp() {
        player.inventory.add(Item(Items.HAMMER_2347), Item(Items.THREAD_1734))
        Assertions.assertEquals("Your belt can't hold that yet.", Toolbelt.deposit(player, Item(Items.HAMMER_2347)))
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.HAMMER_2347)))
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.THREAD_1734)))
        Assertions.assertTrue(player.inventory.isEmpty)
        Assertions.assertTrue(player.inventory.contains(Items.HAMMER_2347, 1), "the skills' checks find it")
        Assertions.assertTrue(core.api.inInventory(player, Items.HAMMER_2347))
        Assertions.assertTrue(player.inventory.remove(Item(Items.THREAD_1734)), "thread used from the belt")
        Assertions.assertTrue(player.inventory.containsItem(Item(Items.THREAD_1734)), "and still there")
        Assertions.assertFalse(player.inventory.contains(Items.SPADE_952, 1))
        Assertions.assertNull(Toolbelt.withdraw(player, Items.HAMMER_2347))
        Assertions.assertEquals(1, player.inventory.itemCount())
        Assertions.assertFalse(Items.HAMMER_2347 in rewards.tools)
    }

    /** The teasing stick is a belt tool: a pitfall's beast is teased with nothing carried. */
    @Test fun aTeasingStickOnTheBeltTeasesAPitfallBeast() {
        PitfallListeners().defineListeners()
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        player.skills.setStaticLevel(Skills.HUNTER, 99)
        player.skills.setLevel(Skills.HUNTER, 99)
        val larupia = NPC.create(NPCs.SPINED_LARUPIA_5104, player.location.transform(1, 0, 0)).also { it.init() }
        InteractionListeners.run(larupia.id, IntType.NPC, "tease", player, larupia)
        TestUtils.advanceTicks(3, false) // the walk to the beast, then the tease
        Assertions.assertNull(player.getAttribute<Any?>("pitfall_npc", null), "no stick, no teasing")
        player.inventory.add(Item(Items.TEASING_STICK_10029))
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.TEASING_STICK_10029)))
        Assertions.assertTrue(player.inventory.isEmpty)
        InteractionListeners.run(larupia.id, IntType.NPC, "tease", player, larupia)
        TestUtils.advanceTicks(3, false) // the walk to the beast, then the tease
        Assertions.assertEquals(larupia, player.getAttribute<Any?>("pitfall_npc", null))
        larupia.clear()
    }

    @Test fun theBestPickaxeTheLevelAllowsIsUsed() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.addAll(listOf(Items.BRONZE_PICKAXE_1265, Items.RUNE_PICKAXE_1275))
        player.skills.setStaticLevel(Skills.MINING, 99)
        player.skills.setLevel(Skills.MINING, 99)
        Assertions.assertEquals(SkillingTool.RUNE_PICKAXE, SkillingTool.getPickaxe(player))
        player.skills.setStaticLevel(Skills.MINING, 10)
        player.skills.setLevel(Skills.MINING, 10)
        Assertions.assertEquals(SkillingTool.BRONZE_PICKAXE, SkillingTool.getPickaxe(player))
    }

    @Test fun aBetterPickaxeSwapsOutTheBeltedOne() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.RUNE_PICKAXE_1275)
        player.inventory.add(Item(content.item.DragonPickaxe.ID))
        Assertions.assertNull(Toolbelt.deposit(player, Item(content.item.DragonPickaxe.ID)))
        Assertions.assertEquals(listOf(content.item.DragonPickaxe.ID), rewards.tools.toList())
        Assertions.assertEquals(1, player.inventory.getAmount(Items.RUNE_PICKAXE_1275), "the rune back in the inventory")
        Assertions.assertEquals("Your toolbelt already holds a better pickaxe.", Toolbelt.deposit(player, Item(Items.RUNE_PICKAXE_1275)))
        Assertions.assertEquals(listOf(content.item.DragonPickaxe.ID), rewards.tools.toList())
        Assertions.assertEquals(1, player.inventory.getAmount(Items.RUNE_PICKAXE_1275), "the rune stays in the inventory")
        player.inventory.add(Item(content.item.DragonPickaxe.ID))
        Assertions.assertEquals("Your toolbelt already holds the same pickaxe.", Toolbelt.deposit(player, Item(content.item.DragonPickaxe.ID)))
    }

    @Test fun aSwapWithAFullInventoryKeepsTheOldToolOutOfTheBank() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        player.bank.clear()
        rewards.tools.add(Items.RUNE_AXE_1359)
        player.inventory.add(Item(Items.DRAGON_AXE_6739), Item(Items.LOGS_1511, 27))
        Assertions.assertEquals(0, player.inventory.freeSlots())
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.DRAGON_AXE_6739)))
        Assertions.assertEquals(1, player.inventory.getAmount(Items.RUNE_AXE_1359), "the dragon's slot takes the rune")
        Assertions.assertEquals(0, player.bank.getAmount(Items.RUNE_AXE_1359))
    }

    @Test fun depositToolsBeltsOnlyTheBestGrade() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.MITHRIL_PICKAXE_1273)
        player.inventory.add(Item(Items.BRONZE_PICKAXE_1265), Item(Items.RUNE_PICKAXE_1275), Item(Items.ADAMANT_PICKAXE_1271), Item(Items.HAMMER_2347))
        Assertions.assertEquals(2, Toolbelt.depositAll(player))
        Assertions.assertEquals(setOf(Items.RUNE_PICKAXE_1275, Items.HAMMER_2347), rewards.tools.toSet())
        for (id in listOf(Items.BRONZE_PICKAXE_1265, Items.ADAMANT_PICKAXE_1271, Items.MITHRIL_PICKAXE_1273)) Assertions.assertEquals(1, player.inventory.getAmount(id))
    }

    @Test fun aStackedSaveKeepsTheBestToolAndBanksTheRestAtLogin() {
        GearTiers.setTier(player, Gear.TOOLBELT, 2)
        player.bank.clear()
        rewards.tools.addAll(listOf(Items.RUNE_PICKAXE_1275, content.item.DragonPickaxe.ID, Items.BRONZE_PICKAXE_1265, Items.SECATEURS_5329,
            Items.MAGIC_SECATEURS_7409, Items.HAMMER_2347))
        val save = org.json.simple.JSONObject()
        content.skill.slayer.SlayerRewardsSave().savePlayer(player, save)
        player.removeAttribute("academy:slayer-rewards")
        content.skill.slayer.SlayerRewardsSave().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as org.json.simple.JSONObject)
        Toolbelt.tidy(player)
        Assertions.assertEquals(setOf(content.item.DragonPickaxe.ID, Items.MAGIC_SECATEURS_7409, Items.HAMMER_2347), rewards.tools.toSet())
        for (id in listOf(Items.RUNE_PICKAXE_1275, Items.BRONZE_PICKAXE_1265, Items.SECATEURS_5329)) Assertions.assertEquals(1, player.bank.getAmount(id))
        player.skills.setStaticLevel(Skills.MINING, 99)
        player.skills.setLevel(Skills.MINING, 99)
        Assertions.assertEquals(SkillingTool.DRAGON_PICKAXE, SkillingTool.getPickaxe(player), "the belt's one pickaxe mines")
    }

    @Test fun farmingToolsWaitForTheSecondTier() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.RAKE_5341)
        Assertions.assertFalse(Toolbelt.holds(player, Items.RAKE_5341))
        GearTiers.setTier(player, Gear.TOOLBELT, 2)
        Assertions.assertTrue(Toolbelt.holds(player, Items.RAKE_5341))
        Assertions.assertFalse(Toolbelt.holds(player, Items.WATERING_CAN8_5340), "no watering can on it")
        GearTiers.setTier(player, Gear.TOOLBELT, 3)
        Assertions.assertTrue(Toolbelt.holds(player, Items.WATERING_CAN8_5340), "the master gardener's never runs dry")
    }

    /** The bonecrusher goes on the Slayer belt and crushes from there with its tiers; the belt's counts as owned. */
    @Test fun theBonecrusherCrushesFromTheSlayerBelt() {
        val crusher = content.system.CollectorItems.BONECRUSHER
        val cow = NPC(NPCs.COW_81, player.location)
        fun crushed() = content.system.Collectors.collect(player, cow, Item(Items.BONES_526))
        GearTiers.setTier(player, Gear.BONECRUSHER, 3)
        player.inventory.add(Item(crusher))
        Assertions.assertEquals("Your belt can't hold that yet.", Toolbelt.deposit(player, Item(crusher)))
        GearTiers.setTier(player, Gear.SLAYER_BELT, 1)
        Assertions.assertNull(Toolbelt.deposit(player, Item(crusher)))
        Assertions.assertTrue(player.inventory.isEmpty)
        Assertions.assertTrue(GearTiers.owns(player, Gear.BONECRUSHER), "nothing to reclaim while it is on the belt")
        Assertions.assertTrue(ToolbeltInterface.text(player).substringAfter("Slayer belt;").substringBefore("|").contains("$crusher:1:"))
        player.skills.setStaticLevel(Skills.PRAYER, 50)
        player.skills.prayerPoints = 10.0
        val xp = player.skills.getExperience(Skills.PRAYER)
        Assertions.assertTrue(crushed())
        Assertions.assertTrue(player.skills.getExperience(Skills.PRAYER) > xp)
        Assertions.assertTrue(player.skills.prayerPoints > 10.0, "the necklace tier restores Prayer from the belt too")
        Assertions.assertNull(Toolbelt.withdraw(player, crusher))
        Assertions.assertEquals(1, player.inventory.getAmount(crusher))
        player.inventory.clear()
        Assertions.assertFalse(crushed(), "off the belt and not carried")
    }

    @Test fun theStockedSlayerBeltFeedsTheFinishingBlows() {
        player.inventory.add(Item(Items.BAG_OF_SALT_4161, 5))
        GearTiers.setTier(player, Gear.SLAYER_BELT, 2)
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.BAG_OF_SALT_4161)))
        Assertions.assertEquals(5, rewards.belt.amount(Items.BAG_OF_SALT_4161))
        Assertions.assertFalse(Capability.finish(player, Capability.SLUG_SALTER, Items.BAG_OF_SALT_4161, true, "x"), "not unlocked")
        rewards.unlocks.add(Capability.SLUG_SALTER.name)
        Assertions.assertTrue(Capability.finish(player, Capability.SLUG_SALTER, Items.BAG_OF_SALT_4161, true, "x"))
        Assertions.assertEquals(4, rewards.belt.amount(Items.BAG_OF_SALT_4161), "one bag used")
        rewards.unlocks.add(Capability.GARGOYLE_SMASHER.name)
        Assertions.assertFalse(Capability.finish(player, Capability.GARGOYLE_SMASHER, Items.ROCK_HAMMER_4162, false, "x"), "no rock hammer")
        rewards.tools.add(Items.ROCK_HAMMER_4162)
        Assertions.assertTrue(Capability.finish(player, Capability.GARGOYLE_SMASHER, Items.ROCK_HAMMER_4162, false, "x"))
    }

    @Test fun theReptileFreezerTakesAnIceCoolerOffTheStockedBelt() {
        player.inventory.add(Item(Items.ICE_COOLER_6696, 3))
        GearTiers.setTier(player, Gear.SLAYER_BELT, 2)
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.ICE_COOLER_6696)))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.ICE_COOLER_6696), "none in the backpack")
        rewards.unlocks.add(Capability.REPTILE_FREEZER.name)
        Assertions.assertTrue(Capability.finish(player, Capability.REPTILE_FREEZER, Items.ICE_COOLER_6696, true, "x"))
        Assertions.assertEquals(2, rewards.belt.amount(Items.ICE_COOLER_6696), "one cooler used")
    }

    @Test fun eachFinishingBlowThroughItsMonstersHitFinishesItFromTheBelt() {
        player.inventory.add(Item(Items.BAG_OF_SALT_4161, 1), Item(Items.ICE_COOLER_6696, 1))
        GearTiers.setTier(player, Gear.SLAYER_BELT, 2)
        Toolbelt.deposit(player, Item(Items.BAG_OF_SALT_4161)); Toolbelt.deposit(player, Item(Items.ICE_COOLER_6696))
        rewards.tools.add(Items.ROCK_HAMMER_4162)
        Assertions.assertTrue(player.inventory.isEmpty, "only the belt holds the items")
        rewards.unlocks.addAll(listOf(Capability.GARGOYLE_SMASHER, Capability.SLUG_SALTER, Capability.REPTILE_FREEZER).map { it.name })
        val at = Location(3222, 3218, 0)
        // a blow of the monster's whole life: uncapped (it dies) once the unlock finishes it
        fun blow(npc: NPC) = core.game.node.entity.combat.BattleState(player, npc).also { npc.skills.lifepoints = 10; it.estimatedHit = 10 }
        val gargoyle = content.skill.slayer.GargoyleNPC(NPCs.GARGOYLE_1610, at)
        blow(gargoyle).let { gargoyle.checkImpact(it); Assertions.assertEquals(10, it.estimatedHit, "the gargoyle is smashed") }
        val slug = NPC(1631, at) // a rockslug
        blow(slug).let { content.skill.slayer.RockSlug().beforeDamageReceived(slug, player, it); Assertions.assertEquals(10, it.estimatedHit, "the slug is salted") }
        val lizard = content.skill.slayer.DesertLizardPlugin().DezertLizardNPC(2804, at)
        blow(lizard).let { lizard.checkImpact(it); Assertions.assertEquals(10, it.estimatedHit, "the lizard is frozen") }
        Assertions.assertEquals(0, rewards.belt.amount(Items.BAG_OF_SALT_4161), "the salt used")
        Assertions.assertEquals(0, rewards.belt.amount(Items.ICE_COOLER_6696), "the cooler used")
        // with the belt empty the next lizard is left on its last hit point, as 2009's
        blow(lizard).let { lizard.checkImpact(it); Assertions.assertTrue(it.estimatedHit < 10, "no cooler, no freeze") }
    }

    @Test fun theShroomSprayerFinishesAZygomiteWithACarriedSprayOrTheBelts() {
        val zygomite = NPC(NPCs.ZYGOMITE_3346, Location(3222, 3218, 0))
        fun blow() = core.game.node.entity.combat.BattleState(player, zygomite).also { zygomite.skills.lifepoints = 10; it.estimatedHit = 10 }
        fun hit() = blow().also { content.skill.slayer.Zygomites().beforeDamageReceived(zygomite, player, it) }.estimatedHit
        player.inventory.add(Item(Items.FUNGICIDE_SPRAY_10_7421))
        Assertions.assertEquals(9, hit(), "not unlocked: left on its last hit point")
        rewards.unlocks.add(Capability.SHROOM_SPRAYER.name)
        Assertions.assertEquals(10, hit(), "sprayed")
        Assertions.assertTrue(player.inventory.contains(Items.FUNGICIDE_SPRAY_9_7422, 1), "one charge used")
        player.inventory.clear()
        player.inventory.add(Item(Items.FUNGICIDE_SPRAY_0_7431))
        Assertions.assertEquals(9, hit(), "an empty spray does nothing")
        GearTiers.setTier(player, Gear.SLAYER_BELT, 1)
        rewards.tools.add(Items.FUNGICIDE_SPRAY_10_7421)
        Assertions.assertEquals(10, hit(), "the belt's spray")
        // used on it from the belt, the spray stays there and no other comes of it
        content.skill.slayer.Zygomites().defineListeners()
        player.inventory.clear()
        zygomite.skills.lifepoints = 5
        InteractionListeners.run(Item(Items.FUNGICIDE_SPRAY_10_7421), zygomite, IntType.NPC, player)
        Assertions.assertEquals(0, player.inventory.itemCount())
    }

    @Test fun thePanelAndTheClientsBitsFollowTheBelt() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.addAll(listOf(Items.NEEDLE_1733, Items.RING_MOULD_1592, Items.HARPOON_311))
        Toolbelt.refresh(player)
        Assertions.assertEquals(1, getVarp(player, Toolbelt.VARP), "a needle: leather's Craft")
        val sections = ToolbeltInterface.text(player).split("|")
        Assertions.assertEquals(listOf("Tools", "Crafting tools", "Fishing tools", "Farming tools", "Slayer belt", "Sacred clay tools"), sections.map { it.substringBefore(';') })
        Assertions.assertTrue("${Items.NEEDLE_1733}:1:${1 or ToolbeltInterface.USABLE}" in sections[0], "held, and Use")
        Assertions.assertTrue("${Items.RING_MOULD_1592}:1:${1 or ToolbeltInterface.USABLE}" in sections[1], "the first tier holds the moulds")
        Assertions.assertTrue("${Items.HARPOON_311}:1:${1 or ToolbeltInterface.USABLE}" in sections[2], "and the fishing tools")
        Assertions.assertTrue("${Items.LOBSTER_POT_301}:0:0" in sections[2], "one not held is shown faint")
        Assertions.assertTrue(sections[3].substringAfter(';').split(",").all { it.endsWith(":2") }, "farming is locked")
        Assertions.assertTrue(ToolbeltInterface.sections(player).sumOf { it.second.size } <= ToolbeltInterface.SLOTS)
    }

    @Test fun aBeltedHarpoonFishesTunaAndSwordfishWithNoneCarried() {
        FishingListener().defineListeners()
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.HARPOON_311)
        player.skills.setStaticLevel(Skills.FISHING, 99)
        player.skills.setLevel(Skills.FISHING, 99)
        val spot = NPC(NPCs.FISHING_SPOT_312, core.ServerConstants.HOME_LOCATION!!.transform(2, 10, 0)).also { it.isNeverWalks = true; it.init() }
        player.location = spot.location.transform(0, -1, 0)
        TestUtils.simulateInteraction(player, spot, spot.definition.options.indexOfFirst { it.equals("harpoon", true) })
        // a catch is a roll: it fishes until one lands, for up to ten times as long as one usually takes (60 ticks went
        // without a catch in one gate in many, and a seed did not hold: other threads draw from the same generator)
        val caught = { player.inventory.getAmount(Items.RAW_TUNA_359) + player.inventory.getAmount(Items.RAW_SWORDFISH_371) > 0 }
        var waited = 0
        while (!caught() && waited < 600) { TestUtils.advanceTicks(60, false); waited += 60 }
        Assertions.assertTrue(caught(), "caught")
        Assertions.assertTrue(Items.HARPOON_311 in rewards.tools, "the harpoon stays on the belt")
        player.pulseManager.clear()
        spot.clear()
    }

    @Test fun aRewardToolGoesOnBesideTheBeltsOwnTool() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        player.removeAttribute(StealingCreationRewards.chargeKey(StealingCreation.PROTO_TOOL))
        rewards.tools.add(Items.RUNE_PICKAXE_1275)
        player.inventory.add(Item(Items.SACRED_CLAY_PICKAXE_14107), Item(Items.VOLATILE_CLAY_PICKAXE_14099))
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.SACRED_CLAY_PICKAXE_14107)))
        Assertions.assertEquals(setOf(Items.RUNE_PICKAXE_1275, Items.SACRED_CLAY_PICKAXE_14107), rewards.tools.toSet(), "the rune pickaxe stays")
        val sections = ToolbeltInterface.text(player).split("|")
        Assertions.assertTrue("${Items.RUNE_PICKAXE_1275}:1:" in sections[0], "the pickaxe slot still shows the rune")
        Assertions.assertTrue(sections.last().startsWith("Sacred clay tools;${Items.SACRED_CLAY_PICKAXE_14107}:1:"), "the clay one beside it")
        // Then a volatile pickaxe swaps out only the sacred clay one
        Assertions.assertNull(Toolbelt.deposit(player, Item(Items.VOLATILE_CLAY_PICKAXE_14099)))
        Assertions.assertEquals(setOf(Items.RUNE_PICKAXE_1275, Items.VOLATILE_CLAY_PICKAXE_14099), rewards.tools.toSet())
        Assertions.assertEquals(1, player.inventory.getAmount(Items.SACRED_CLAY_PICKAXE_14107))
    }

    @Test fun aBeltedClayHarpoonFishesWithItsAnimationAndDoubleXpAndSpendsCharge() {
        FishingListener().defineListeners()
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        val key = StealingCreationRewards.chargeKey(StealingCreation.PROTO_TOOL)
        player.removeAttribute(key)
        player.skills.setStaticLevel(Skills.FISHING, 99)
        player.skills.setLevel(Skills.FISHING, 99)
        val rate = player.skills.getExperience(Skills.FISHING).let { core.api.rewardXP(player, Skills.FISHING, 100.0); (player.skills.getExperience(Skills.FISHING) - it) / 100.0 }
        rewards.tools.addAll(listOf(Items.HARPOON_311, Items.SACRED_CLAY_HARPOON_14109))
        val xp = player.skills.getExperience(Skills.FISHING)
        val spot = NPC(NPCs.FISHING_SPOT_312, core.ServerConstants.HOME_LOCATION!!.transform(2, 12, 0)).also { it.isNeverWalks = true; it.init() }
        player.location = spot.location.transform(0, -1, 0)
        TestUtils.simulateInteraction(player, spot, spot.definition.options.indexOfFirst { it.equals("harpoon", true) })
        val played = mutableSetOf<Int>()
        // fish until something bites (a catch is a roll each few ticks), at most 200 ticks
        fun caught() = player.inventory.getAmount(Items.RAW_TUNA_359) + player.inventory.getAmount(Items.RAW_SWORDFISH_371) + player.inventory.getAmount(Items.BIG_SWORDFISH_7991)
        var t = 0
        while (t++ < 200 && (t < 60 || caught() == 0)) { TestUtils.advanceTicks(1, false); played.add(player.animator.animation.id) }
        val tuna = player.inventory.getAmount(Items.RAW_TUNA_359)
        // a swordfish comes up as a big one 1 time in 10 under the tests' dev mode, for the same XP
        val sword = player.inventory.getAmount(Items.RAW_SWORDFISH_371) + player.inventory.getAmount(Items.BIG_SWORDFISH_7991)
        Assertions.assertTrue(tuna + sword > 0, "caught")
        Assertions.assertTrue(StealingCreationRewards.HARPOON_ANIMATION in played, "the clay harpoon's animation: $played")
        val plain = (tuna * 80.0 + sword * 100.0) * rate
        Assertions.assertEquals(2 * plain, player.skills.getExperience(Skills.FISHING) - xp, 1.0, "double XP")
        Assertions.assertTrue(StealingCreationRewards.charge(player, StealingCreation.PROTO_TOOL) < StealingCreationRewards.FULL, "charge spent")
        Assertions.assertEquals(setOf(Items.HARPOON_311, Items.SACRED_CLAY_HARPOON_14109), rewards.tools.toSet())
        player.pulseManager.clear()
        spot.clear()
        // and a belted clay pickaxe is the pickaxe used over the belt's rune and a carried dragon
        rewards.tools.addAll(listOf(Items.RUNE_PICKAXE_1275, Items.VOLATILE_CLAY_PICKAXE_14099))
        player.inventory.add(Item(content.item.DragonPickaxe.ID))
        player.skills.setStaticLevel(Skills.MINING, 99)
        player.skills.setLevel(Skills.MINING, 99)
        Assertions.assertEquals(SkillingTool.VOLATILE_CLAY_PICKAXE, SkillingTool.getPickaxe(player))
    }

    @Test fun aSpentRewardToolLeavesTheBeltAsItsBaseAndCanBeRecharged() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        player.bank.clear()
        val key = StealingCreationRewards.chargeKey(StealingCreation.VOLATILE_TOOL)
        rewards.tools.addAll(listOf(Items.RUNE_AXE_1359, Items.VOLATILE_CLAY_HATCHET_14100))
        player.inventory.add(Item(Items.LOGS_1511, 28))
        // Given 40 ten-thousandths left of a 20,000-XP hatchet: 80 base XP, 96 at the volatile 120%
        player.setAttribute(key, 40)
        val rate = player.skills.getExperience(Skills.WOODCUTTING).let { rewards.tools.remove(Items.VOLATILE_CLAY_HATCHET_14100); core.api.rewardXP(player, Skills.WOODCUTTING, 100.0); (player.skills.getExperience(Skills.WOODCUTTING) - it) / 100.0 }
        rewards.tools.add(Items.VOLATILE_CLAY_HATCHET_14100)
        val before = player.skills.getExperience(Skills.WOODCUTTING)
        core.api.rewardXP(player, Skills.WOODCUTTING, 1000.0)
        val plain = 1000.0 * rate
        Assertions.assertEquals(plain + 96.0, player.skills.getExperience(Skills.WOODCUTTING) - before, 0.01)
        Assertions.assertEquals(setOf(Items.RUNE_AXE_1359), rewards.tools.toSet(), "off the belt; the rune axe stays")
        Assertions.assertEquals(1, player.bank.getAmount(StealingCreation.VOLATILE_TOOL), "the full inventory sends it to the bank")
        Assertions.assertEquals(0, StealingCreationRewards.charge(player, StealingCreation.VOLATILE_TOOL))
        Assertions.assertEquals("Your volatile clay hatchet has no charge left. The Rewards mystic can recharge it.",
            Toolbelt.deposit(player, Item(Items.VOLATILE_CLAY_HATCHET_14100)))
        // Then the Rewards mystic recharges it once it's carried
        player.inventory.clear()
        player.inventory.add(Item(StealingCreation.VOLATILE_TOOL))
        player.setAttribute(StealingCreation.REWARD_POINTS, 20)
        Assertions.assertEquals(1, StealingCreationRewards.recharge(player))
        Assertions.assertEquals(StealingCreationRewards.FULL, StealingCreationRewards.charge(player, StealingCreation.VOLATILE_TOOL))
    }

    @Test fun aRewardToolIsTakenOffTheBeltFromItsSlot() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.addAll(listOf(Items.KNIFE_946, Items.SACRED_CLAY_FLETCHING_KNIFE_14111))
        val slot = ToolbeltInterface.sections(player).flatMap { it.second }.indexOfFirst { it.id == Items.SACRED_CLAY_FLETCHING_KNIFE_14111 }
        ToolbeltInterface.click(player, ToolbeltInterface.TAKE, ToolbeltInterface.SLOT + slot)
        Assertions.assertEquals(setOf(Items.KNIFE_946), rewards.tools.toSet())
        Assertions.assertEquals(1, player.inventory.getAmount(Items.SACRED_CLAY_FLETCHING_KNIFE_14111))
    }

    @Test fun theBeltSitsOutTheStealingCreationArena() {
        val players = listOf("b1", "b2", "r1", "r2").map { TestUtils.getMockPlayer("belt-sc-$it") }
        try {
            val p = players[0]
            GearTiers.setTier(p, Gear.TOOLBELT, 1)
            SlayerRewards.of(p).tools.add(Items.SACRED_CLAY_PICKAXE_14107)
            Assertions.assertEquals(Items.SACRED_CLAY_PICKAXE_14107, Toolbelt.rewardTool(p, StealingCreationRewards.PICKAXE))
            content.minigame.stealingcreation.StealingCreationLobby.blue.addAll(players.take(2))
            content.minigame.stealingcreation.StealingCreationLobby.red.addAll(players.drop(2))
            val game = content.minigame.stealingcreation.StealingCreationLobby.start()
            TestUtils.advanceTicks(2, false)
            Assertions.assertEquals(-1, Toolbelt.rewardTool(p, StealingCreationRewards.PICKAXE), "the belt sits out the arena")
            Assertions.assertFalse(p.inventory.contains(Items.SACRED_CLAY_PICKAXE_14107, 1))
            game.end()
            TestUtils.advanceTicks(6, false)
        } finally {
            players.forEach { it.close() }
        }
    }

    @Test fun aBeltedRingMouldMakesAGoldRingAtTheFurnace() {
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.RING_MOULD_1592)
        player.inventory.add(Item(Items.GOLD_BAR_2357))
        player.skills.setStaticLevel(Skills.CRAFTING, 5)
        player.skills.setLevel(Skills.CRAFTING, 5)
        JewelleryCrafting.open(player) // a gold bar on a furnace (JewelleryCraftPlugin)
        JewelleryInterface().handle(player, Component(446), 155, 20, -1, -1) // Make 1 gold ring
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(1, player.inventory.getAmount(Items.GOLD_RING_1635))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.GOLD_BAR_2357))
        Assertions.assertTrue(Items.RING_MOULD_1592 in rewards.tools, "the mould stays on the belt")
    }

    @Test fun everyLogFiremakingLightsHasLightFirst() {
        for (id in FiremakingListener.logs.toList() - Items.JOGRE_BONES_3125)
            Assertions.assertEquals("Light", ItemDefinition.forId(id).options[0]?.replaceFirstChar(Char::uppercase), "$id ${ItemDefinition.forId(id).name}")
        Assertions.assertNotEquals("Light", ItemDefinition.forId(Items.JOGRE_BONES_3125).options[0], "jogre bones are buried")
    }

    @Test fun aRakeOnTheBeltWeedsAPatchFromItsRakeOption() {
        GearTiers.setTier(player, Gear.TOOLBELT, 2)
        rewards.tools.add(Items.RAKE_5341)
        // Falador's patches and Catherby's (a player's report: Falador's failed)
        for ((patch, around) in listOf(FarmingPatch.S_FALADOR_ALLOTMENT_NW, FarmingPatch.S_FALADOR_FLOWER_C, FarmingPatch.S_FALADOR_HERB_NE).map { it to Location(3055, 3307) } +
            listOf(FarmingPatch.CATHERBY_ALLOTMENT_N, FarmingPatch.CATHERBY_FLOWER_C, FarmingPatch.CATHERBY_HERB_CE).map { it to Location(2810, 3463) }) {
            val scenery = PatchFinder.find(patch, around)
            patch.getPatchFor(player).setCurrentState(0)
            player.location = scenery.location.transform(-1, -1, 0)
            TestUtils.simulateInteraction(player, scenery, 0) // Rake
            TestUtils.advanceTicks(40, false)
            Assertions.assertEquals(3, patch.getPatchFor(player).getCurrentState(), "$patch raked")
            player.inventory.clear() // the weeds
        }
    }

    private fun spadeSlot() = ToolbeltInterface.SLOT + ToolbeltInterface.sections(player).flatMap { it.second }.indexOfFirst { it.id == Items.SPADE_952 }

    @Test fun aBeltedSpadesDigBreaksIntoABarrowsCrypt() {
        BarrowsCrypt.init()
        GearTiers.setTier(player, Gear.TOOLBELT, 2)
        rewards.tools.add(Items.SPADE_952)
        Assertions.assertTrue("${Items.SPADE_952}:1:${1 or ToolbeltInterface.USABLE or ToolbeltInterface.DIGS}" in ToolbeltInterface.text(player), "the slot offers Dig")
        player.removeExtension(BarrowsCrypt::class.java)
        player.location = Location.create(3565, 3289, 0) // Ahrim's mound
        ToolbeltInterface.click(player, ToolbeltInterface.DIG, spadeSlot())
        TestUtils.advanceTicks(2, false)
        Assertions.assertNotNull(player.getExtension<BarrowsCrypt>(BarrowsCrypt::class.java), "into the crypt")
        Assertions.assertTrue(Items.SPADE_952 in rewards.tools, "Dig leaves it on the belt")
    }

    @Test fun aBeltedSpadeUsedOnADeadPatchClearsIt() {
        UseWithPatchHandler().defineListeners()
        GearTiers.setTier(player, Gear.TOOLBELT, 2)
        rewards.tools.add(Items.SPADE_952)
        val patch = FarmingPatch.CATHERBY_ALLOTMENT_N
        val scenery = PatchFinder.find(patch, Location(2810, 3463))
        val p = patch.getPatchFor(player)
        p.plantable = Plantable.POTATO_SEED
        p.isDead = true
        player.location = scenery.location.transform(-1, -1, 0)
        // the panel's Use, then the patch: the client names the panel's slot, and no spade is in the inventory
        PacketProcessor.enqueue(Packet.UseWithScenery(player, Items.SPADE_952, 0, scenery.id, scenery.location.x, scenery.location.y))
        TestUtils.advanceTicks(40, false)
        Assertions.assertFalse(p.isDead, "cleared")
        Assertions.assertNull(p.plantable)
    }

    @Test fun cacheEditsMirrorTheMaterials() {
        val edits = File("tools/cache/src/Edits.kt").readText().lines()
        for (op in ToolbeltListeners.OPS) {
            Assertions.assertTrue(op.bit in 0 until 32, "${op.option}: its tool has a bit of the varp")
            val line = edits.first { "toolOp(\"${op.option}\", ${op.bit}," in it }
            Assertions.assertEquals(op.ids.toList(), line.substringAfter(", ").substringAfter(", ").substringBefore(")").split(",").map { it.trim().toInt() }, op.option)
        }
        val ids = ToolbeltListeners.OPS.flatMap { it.ids.toList() }
        Assertions.assertEquals(ids.size, ids.toSet().size, "one tool's option per material (param 9459 names one bit)")
    }

    /** The material's option, as the client sends it (content.item.ItemOps); the use-with it runs takes a tick. */
    private fun materialOp(id: Int, option: String) {
        Assertions.assertTrue(InteractionListeners.run(id, IntType.ITEM, option, player, player.inventory[player.inventory.getSlot(Item(id))]))
        TestUtils.advanceTicks(2, false)
    }

    @Test fun aBeltedPestleGrindsUnicornHornFromItsGrindOption() {
        GrindItemPlugin().newInstance(null)
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.PESTLE_AND_MORTAR_233)
        player.inventory.add(Item(Items.UNICORN_HORN_237, 3))
        materialOp(Items.UNICORN_HORN_237, "grind")
        Assertions.assertNotNull(MakeX.menu(player), "Make-X, as using the pestle on the horn")
        MakeX.make(player, 0, 2)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(2, player.inventory.getAmount(Items.UNICORN_HORN_DUST_235))
        Assertions.assertEquals(1, player.inventory.getAmount(Items.UNICORN_HORN_237))
        Assertions.assertTrue(Items.PESTLE_AND_MORTAR_233 in rewards.tools, "the pestle stays on the belt")
    }

    @Test fun aBeltedPipeBlowsMoltenGlassFromItsBlowOption() {
        GlassCraftingListener().defineListeners()
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.GLASSBLOWING_PIPE_1785)
        player.inventory.add(Item(Items.MOLTEN_GLASS_1775))
        materialOp(Items.MOLTEN_GLASS_1775, "blow")
        Assertions.assertEquals(Items.BEER_GLASS_1919, MakeX.menu(player)?.items?.first()?.id, "the glassblowing menu")
    }

    @Test fun aBeltedTinderboxLightsACandleFromItsLightOption() {
        LightSourceLighter().newInstance(null)
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.TINDERBOX_590)
        player.inventory.add(Item(Items.CANDLE_36))
        materialOp(Items.CANDLE_36, "light")
        Assertions.assertEquals(1, player.inventory.getAmount(Items.LIT_CANDLE_33))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.CANDLE_36))
    }

    @Test fun blamishOilNeedsACarriedRodNotTheBelts() {
        content.item.OilFishingRodListener().defineListeners()
        GearTiers.setTier(player, Gear.TOOLBELT, 1)
        rewards.tools.add(Items.FISHING_ROD_307)
        player.inventory.add(Item(Items.BLAMISH_OIL_1582))
        Assertions.assertFalse(player.inventory.remove(Item(Items.FISHING_ROD_307)), "a removal takes nothing off the belt")
        fun oil() {
            Assertions.assertTrue(InteractionListeners.run(Item(Items.BLAMISH_OIL_1582), Item(Items.FISHING_ROD_307), IntType.ITEM, player))
            TestUtils.advanceTicks(3, false)
        }
        oil()
        Assertions.assertEquals(0, player.inventory.getAmount(Items.OILY_FISHING_ROD_1585), "no oily rod from the belt's")
        Assertions.assertEquals(1, player.inventory.getAmount(Items.BLAMISH_OIL_1582), "and the oil kept")
        player.inventory.add(Item(Items.FISHING_ROD_307))
        oil()
        Assertions.assertEquals(1, player.inventory.getAmount(Items.OILY_FISHING_ROD_1585))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.FISHING_ROD_307))
        Assertions.assertEquals(0, player.inventory.getAmount(Items.BLAMISH_OIL_1582))
        Assertions.assertTrue(Items.FISHING_ROD_307 in rewards.tools, "the belt's rod stays")
    }
}
