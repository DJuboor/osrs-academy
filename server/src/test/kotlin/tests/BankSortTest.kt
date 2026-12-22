package tests

import TestUtils
import content.interfaces.BankSort
import content.skill.herblore.Overload
import content.skill.runecrafting.Rune
import content.skill.slayer.RewardItems
import content.system.CollectorItems
import core.cache.def.impl.ItemDefinition
import core.game.component.Component
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * The bank's Sort button (content.interfaces.BankSort; a player's request) and its order, with the
 * examples of their reports: a hood and its cape lead the armour, essence stands with the runes, herbs with Herblore.
 */
class BankSortTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private val player = TestUtils.getMockPlayer("banksort")
    private val bank get() = player.bank

    @BeforeEach fun beforeEach() {
        bank.clear()
        for (i in bank.tabStartSlot.indices) bank.tabStartSlot[i] = 0
        player.inventory.clear()
        player.removeAttribute("/save:academy:bank-placeholders")
        player.interfaceManager.open(Component(BankSort.BANK))
    }

    private fun fill(vararg ids: Int) { for (id in ids) bank.add(Item(id, 1)) }
    private fun slots(from: Int, to: Int) = (from until to).map { bank.get(it)?.id }
    private fun sorted(vararg ids: Int): List<Int?> {
        bank.clear()
        fill(*ids)
        BankSort.sort(player, 0, ids.size)
        return slots(0, ids.size)
    }

    @Test fun aCombatTabLeadsWithItsSuppliesThenGearMeleeRangedMagicBySlotThenRunesAndMaterials() {
        Assertions.assertEquals(listOf(
            Items.COINS_995,
            // food, the most healing first, then potions in a fight's order, a potion's doses together
            Items.SHARK_385, Items.LOBSTER_379, Items.SUPER_RESTORE4_3024, Items.SUPER_RESTORE2_3028,
            // melee: helm, body, legs, then weapons
            Items.RUNE_FULL_HELM_1163, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079, Items.ABYSSAL_WHIP_4151, Items.DRAGON_DAGGER_1215,
            // ranged: body, weapon, ammunition
            Items.BLACK_DHIDE_BODY_2503, Items.MAGIC_SHORTBOW_861, Items.RUNE_ARROW_892,
            Items.MYSTIC_HAT_4089, // magic
            Items.AIR_RUNE_556, Items.SOUL_RUNE_566,
            Items.CLEAN_GUAM_249, Items.CLEAN_RANARR_257, // Herblore, from the lowest level: the attack potion's herb, the defence potion's
            // materials, the highest level first
            Items.RUNITE_BAR_2363, Items.MITHRIL_BAR_2359, Items.BRONZE_BAR_2349,
            Items.RUNITE_ORE_451, Items.COPPER_ORE_436,
            Items.MAGIC_LOGS_1513, Items.LOGS_1511,
        ), sorted(
            Items.BRONZE_BAR_2349, Items.MYSTIC_HAT_4089, Items.COPPER_ORE_436, Items.RUNITE_BAR_2363, Items.AIR_RUNE_556,
            Items.RUNE_PLATELEGS_1079, Items.ABYSSAL_WHIP_4151, Items.RUNITE_ORE_451, Items.DRAGON_DAGGER_1215, Items.COINS_995,
            Items.BLACK_DHIDE_BODY_2503, Items.RUNE_FULL_HELM_1163, Items.SOUL_RUNE_566, Items.MAGIC_LOGS_1513, Items.LOGS_1511,
            Items.SUPER_RESTORE2_3028, Items.SUPER_RESTORE4_3024, Items.RUNE_ARROW_892, Items.MAGIC_SHORTBOW_861, Items.LOBSTER_379,
            Items.SHARK_385, Items.RUNE_PLATEBODY_1127, Items.MITHRIL_BAR_2359, Items.CLEAN_RANARR_257, Items.CLEAN_GUAM_249))
    }

    /** -202900: "rune spear then bronze, then dragon? yew shortbow then shortbow, than magic shortbow?" */
    @Test fun aTypesTiersRiseBronzeToDragonAndShortbowToMagic() {
        Assertions.assertEquals(listOf(Items.BRONZE_SPEAR_1237, Items.RUNE_SPEAR_1247, 5730),
            sorted(Items.RUNE_SPEAR_1247, Items.BRONZE_SPEAR_1237, 5730)) // 5730: Dragon spear(p++)
        Assertions.assertEquals(listOf(Items.SHORTBOW_841, Items.YEW_SHORTBOW_857, Items.MAGIC_SHORTBOW_861),
            sorted(Items.YEW_SHORTBOW_857, Items.SHORTBOW_841, Items.MAGIC_SHORTBOW_861))
        Assertions.assertEquals(listOf(Items.BRONZE_ARROW_882, Items.ADAMANT_ARROW_890, Items.RUNE_ARROW_892),
            sorted(Items.RUNE_ARROW_892, Items.BRONZE_ARROW_882, Items.ADAMANT_ARROW_890), "arrows are ranged gear, though they ask for no level")
        Assertions.assertEquals("spear", BankSort.type("Dragon spear(p++)"))
        Assertions.assertEquals("shortbow", BankSort.type("Shortbow"))
        Assertions.assertEquals("d'hide body", BankSort.type("Black d'hide body"))
        // every type together within a slot: the spears, then the shortbows (ranged follows melee)
        Assertions.assertEquals(listOf(Items.BRONZE_SPEAR_1237, Items.RUNE_SPEAR_1247, Items.SHORTBOW_841, Items.YEW_SHORTBOW_857),
            sorted(Items.YEW_SHORTBOW_857, Items.RUNE_SPEAR_1247, Items.SHORTBOW_841, Items.BRONZE_SPEAR_1237))
    }

    /** The untabbed items of a player's screenshot: a brass key and a frog token stood between the charms, all by name alone. */
    @Test fun charmsStandTogetherAndNoKeyOrTokenBetweenThem() {
        Assertions.assertEquals(listOf(
            Items.COINS_995, Items.LOBSTER_379, Items.COPPER_ORE_436, Items.LOGS_1511,
            Items.GOLD_CHARM_12158, Items.GREEN_CHARM_12159, Items.CRIMSON_CHARM_12160, Items.BLUE_CHARM_12163,
            Items.BONES_526, Items.FROG_TOKEN_6183, Items.BRASS_KEY_983),
            sorted(Items.BLUE_CHARM_12163, Items.BRASS_KEY_983, Items.CRIMSON_CHARM_12160, Items.FROG_TOKEN_6183, Items.GOLD_CHARM_12158,
                Items.GREEN_CHARM_12159, Items.BONES_526, Items.LOGS_1511, Items.COPPER_ORE_436, Items.LOBSTER_379, Items.COINS_995))
    }

    /** What no skill's table names goes by group, each in its order; a thing of its own comes last. */
    @Test fun whatNoTableHoldsGoesGroupByGroup() {
        val order = listOf(
            Items.SPIRIT_SHARDS_12183, Items.SPIRIT_WOLF_POUCH_12047, Items.HOWL_SCROLL_12425, // a pouch, then its scroll, after what they are made of
            Items.DRAGON_BONES_536, Items.BIG_BONES_532, Items.BONES_526, // the most Prayer experience first
            Items.AIR_TALISMAN_1438, Items.LAW_TALISMAN_1458, // as the runes
            Items.BLACK_DRAGONHIDE_1747, Items.GREEN_DRAGONHIDE_1753, Items.FLAX_1779,
            Items.ARROW_SHAFT_52, Items.FEATHER_314, Items.RUNE_ARROWTIPS_44, Items.BRONZE_ARROWTIPS_39, Items.RUNE_DART_TIP_824,
            Items.MAHOGANY_PLANK_8782, Items.PLANK_960, Items.STEEL_NAILS_1539,
            Items.VIAL_229, Items.FALADOR_TELEPORT_8009, Items.CRYSTAL_KEY_989, Items.BRASS_KEY_983,
            Items.CANNON_BASE_6, Items.CANNONBALL_2, Items.CHRISTMAS_CRACKER_962)
        Assertions.assertEquals(order, sorted(*order.sortedBy { ItemDefinition.forId(it).name }.toIntArray()))
        Assertions.assertEquals(order, sorted(*order.reversed().toIntArray()))
    }

    /** -202900: "needle, small fish net, small puch, thread?"; -202634: tools at the top in an order that makes sense. */
    @Test fun toolsSitSkillBySkill() {
        Assertions.assertEquals(listOf(
            Items.BRONZE_AXE_1351, Items.TINDERBOX_590, Items.BRONZE_PICKAXE_1265, Items.HAMMER_2347, Items.SMALL_FISHING_NET_303,
            Items.CHISEL_1755, Items.NEEDLE_1733, Items.THREAD_1734, Items.SAW_8794, Items.SMALL_POUCH_5509,
            Items.PURE_ESSENCE_7936, Items.LOGS_1511),
            sorted(Items.NEEDLE_1733, Items.SMALL_FISHING_NET_303, Items.SMALL_POUCH_5509, Items.THREAD_1734, Items.PURE_ESSENCE_7936, Items.SAW_8794,
                Items.LOGS_1511, Items.HAMMER_2347, Items.CHISEL_1755, Items.TINDERBOX_590, Items.BRONZE_PICKAXE_1265, Items.BRONZE_AXE_1351))
        Assertions.assertEquals(listOf(Items.BRONZE_AXE_1351, Items.RUNE_AXE_1359, Items.DRAGON_AXE_6739),
            sorted(Items.DRAGON_AXE_6739, Items.BRONZE_AXE_1351, Items.RUNE_AXE_1359), "a tool's tiers rise too")
    }

    /** -202634: the reward containers and the rune pouch near the top, a skillcape's hood beside its cape. */
    @Test fun rewardContainersLeadAndACapeItsTrimmedCapeAndItsHoodAreOnePlace() {
        Assertions.assertEquals(listOf(
            Items.COINS_995, RewardItems.ENHANCED_RUNE_POUCH, CollectorItems.BONECRUSHER, CollectorItems.CHARM_COLLECTOR,
            Items.SHARK_385, Items.BRONZE_AXE_1351,
            9791, 9790, Items.RUNE_FULL_HELM_1163, Items.RUNE_PLATEBODY_1127), // 9791 Construct. hood, 9790 Construct. cape(t)
            sorted(9791, Items.RUNE_PLATEBODY_1127, CollectorItems.CHARM_COLLECTOR, Items.SHARK_385, Items.BRONZE_AXE_1351, Items.RUNE_FULL_HELM_1163,
                RewardItems.ENHANCED_RUNE_POUCH, 9790, Items.COINS_995, CollectorItems.BONECRUSHER))
        Assertions.assertTrue(ItemDefinition.forId(9791).name.endsWith("hood") && ItemDefinition.forId(9790).name.contains("cape"))
    }

    /** -202634: "runes should be in increasing order (elemental, combo, utility, combat) low to high level". */
    @Test fun runesRiseFamilyByFamily() {
        Assertions.assertEquals(listOf(
            Items.AIR_RUNE_556, Items.FIRE_RUNE_554, Items.MIST_RUNE_4695, Items.LAVA_RUNE_4699,
            Items.BODY_RUNE_559, Items.COSMIC_RUNE_564, Items.NATURE_RUNE_561, Items.LAW_RUNE_563,
            Items.MIND_RUNE_558, Items.CHAOS_RUNE_562, Items.DEATH_RUNE_560, Items.BLOOD_RUNE_565),
            sorted(Items.BLOOD_RUNE_565, Items.DEATH_RUNE_560, Items.LAW_RUNE_563, Items.NATURE_RUNE_561, Items.CHAOS_RUNE_562, Items.LAVA_RUNE_4699,
                Items.MIST_RUNE_4695, Items.MIND_RUNE_558, Items.AIR_RUNE_556, Items.BODY_RUNE_559, Items.COSMIC_RUNE_564, Items.FIRE_RUNE_554))
        for (rune in Rune.values()) Assertions.assertEquals(BankSort.Kind.RUNE, BankSort.key(rune.rune.id, player).kind, "$rune has a family")
    }

    /** -203350: "the best fish / overload (or set of super str/attack/def)/ prayer pot / super restore / antipoison" at a combat tab's top. */
    @Test fun aCombatTabsSuppliesAreInAFightsOrderAndAnotherTabsFollowItsRunes() {
        Assertions.assertEquals(listOf(
            Items.COINS_995, Items.SHARK_385, Items.LOBSTER_379,
            Overload.IDS[0], Items.SUPER_ATTACK4_2436, Items.SUPER_STRENGTH4_2440, Items.SUPER_DEFENCE4_2442,
            Items.PRAYER_POTION4_2434, Items.SUPER_RESTORE2_3028, Items.ANTIPOISON3_175, Items.RUNE_PLATEBODY_1127),
            sorted(Items.RUNE_PLATEBODY_1127, Items.PRAYER_POTION4_2434, Items.ANTIPOISON3_175, Items.LOBSTER_379, Items.SHARK_385, Items.SUPER_STRENGTH4_2440,
                Items.SUPER_RESTORE2_3028, Overload.IDS[0], Items.SUPER_ATTACK4_2436, Items.SUPER_DEFENCE4_2442, Items.COINS_995))
        Assertions.assertEquals(listOf(Items.AIR_RUNE_556, Items.PRAYER_POTION4_2434, Items.SHARK_385, Items.LOGS_1511),
            sorted(Items.LOGS_1511, Items.SHARK_385, Items.PRAYER_POTION4_2434, Items.AIR_RUNE_556), "no gear: no combat tab")
    }

    /** -202900: "I think the placeholders are performing badly with this": a placeholder's place is its item's. */
    @Test fun placeholdersSortExactlyAsTheirItems() {
        val ids = intArrayOf(Items.THREAD_1734, Items.RUNE_SPEAR_1247, Items.SHARK_385, Items.NEEDLE_1733, Items.YEW_SHORTBOW_857, Items.BRONZE_SPEAR_1237,
            Items.SHORTBOW_841, Items.LAW_RUNE_563, Items.AIR_RUNE_556, Items.COINS_995)
        val whole = sorted(*ids)
        bank.clear()
        fill(*ids)
        player.setAttribute("/save:academy:bank-placeholders", true)
        for (slot in ids.indices step 2) { bank.takeItem(slot, 1); player.inventory.clear() }
        Assertions.assertEquals(5, ids.indices.count { bank.get(it)?.amount == 0 }, "every other item is a placeholder")
        BankSort.sort(player, 0, ids.size)
        Assertions.assertEquals(whole, slots(0, ids.size))
    }

    /** "Should keep the sets like rune etc together.. so should be: cape hood, cape, glory, rune full helm/plate/leg/kite". */
    @Test fun capesAndJewelleryLeadThenArmourSetBySetThenWeapons() {
        Assertions.assertEquals(listOf(
            9791, 9790, Items.AMULET_OF_GLORY1_1706, // Construct. hood, Construct. cape(t)
            Items.IRON_FULL_HELM_1153, Items.IRON_PLATEBODY_1115,
            Items.RUNE_FULL_HELM_1163, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079, Items.RUNE_KITESHIELD_1201, Items.RUNE_BOOTS_4131,
            Items.BRONZE_SPEAR_1237, Items.RUNE_SPEAR_1247),
            sorted(Items.RUNE_FULL_HELM_1163, 9790, 9791, Items.AMULET_OF_GLORY1_1706, Items.RUNE_PLATEBODY_1127, Items.IRON_PLATEBODY_1115, Items.RUNE_PLATELEGS_1079,
                Items.RUNE_KITESHIELD_1201, Items.RUNE_SPEAR_1247, Items.RUNE_BOOTS_4131, Items.IRON_FULL_HELM_1153, Items.BRONZE_SPEAR_1237))
    }

    /** "Staves should come after runes"; "rune essence/pure essence should come before runes. (next to air runes)". */
    @Test fun essenceLeadsTheRunesAndStavesFollowThem() {
        Assertions.assertEquals(listOf(
            Items.MYSTIC_HAT_4089, Items.RUNE_ESSENCE_1436, Items.PURE_ESSENCE_7936, Items.AIR_RUNE_556, Items.FIRE_RUNE_554, Items.MIND_RUNE_558, Items.DEATH_RUNE_560,
            Items.FIRE_BATTLESTAFF_1393, Items.STAFF_OF_AIR_1381, Items.LOGS_1511),
            sorted(Items.STAFF_OF_AIR_1381, Items.LOGS_1511, Items.DEATH_RUNE_560, Items.PURE_ESSENCE_7936, Items.FIRE_BATTLESTAFF_1393, Items.AIR_RUNE_556,
                Items.MYSTIC_HAT_4089, Items.RUNE_ESSENCE_1436, Items.MIND_RUNE_558, Items.FIRE_RUNE_554))
    }

    /** "all cut gems in order then all uncute gems in order .. and gems should come after ores, not with logs inbetween". */
    @Test fun gemsFollowTheOresEveryCutOneThenEveryUncutOne() {
        Assertions.assertEquals(listOf(
            Items.RUNITE_BAR_2363, Items.RUNITE_ORE_451, Items.COPPER_ORE_436,
            Items.DIAMOND_1601, Items.EMERALD_1605, Items.SAPPHIRE_1607, Items.UNCUT_DIAMOND_1617, Items.UNCUT_EMERALD_1621, Items.UNCUT_SAPPHIRE_1623,
            Items.MAGIC_LOGS_1513, Items.LOGS_1511),
            sorted(Items.LOGS_1511, Items.UNCUT_SAPPHIRE_1623, Items.DIAMOND_1601, Items.COPPER_ORE_436, Items.UNCUT_DIAMOND_1617, Items.MAGIC_LOGS_1513,
                Items.SAPPHIRE_1607, Items.RUNITE_ORE_451, Items.EMERALD_1605, Items.UNCUT_EMERALD_1621, Items.RUNITE_BAR_2363))
    }

    /** A player's Herblore tab as Sort left it (potions in a fight's order, then unfinished potions and secondaries by name). */
    @Test fun herbloreGoesPotionByPotionEachWithItsUnfinishedPotionHerbAndSecondary() {
        Assertions.assertEquals(listOf(
            Items.ATTACK_POTION4_2428, Items.GUAM_POTIONUNF_91, Items.EYE_OF_NEWT_221, // 3
            Items.MARRENTILL_POTIONUNF_93, Items.UNICORN_HORN_DUST_235, // antipoison, 5: not held, its parts stand where it would
            Items.SUPER_ATTACK4_2436, Items.IRIT_POTIONUNF_101, // 45
            Items.SUPER_STRENGTH4_2440, Items.KWUARM_POTIONUNF_105, Items.LIMPWURT_ROOT_225, // 55: the root with the potion held, not the strength potion (12)
            Items.SUPER_DEFENCE4_2442, Items.CADANTINE_POTIONUNF_107, Items.WHITE_BERRIES_239, // 66
            Items.RANGING_POTION4_2444, Items.MAGIC_POTION4_3040, // 72, 76
            Items.TORSTOL_POTIONUNF_111, Items.CRUSHED_NEST_6693), // Zamorak brew, 78; Saradomin brew, 81
            sorted(Items.SUPER_ATTACK4_2436, Items.SUPER_STRENGTH4_2440, Items.SUPER_DEFENCE4_2442, Items.ATTACK_POTION4_2428, Items.RANGING_POTION4_2444,
                Items.MAGIC_POTION4_3040, Items.CADANTINE_POTIONUNF_107, Items.CRUSHED_NEST_6693, Items.EYE_OF_NEWT_221, Items.GUAM_POTIONUNF_91,
                Items.IRIT_POTIONUNF_101, Items.KWUARM_POTIONUNF_105, Items.LIMPWURT_ROOT_225, Items.MARRENTILL_POTIONUNF_93, Items.TORSTOL_POTIONUNF_111,
                Items.UNICORN_HORN_DUST_235, Items.WHITE_BERRIES_239))
        Assertions.assertEquals(listOf(
            Items.PRAYER_POTION4_2434, Items.PRAYER_POTION2_141, Items.RANARR_POTIONUNF_99, Items.CLEAN_RANARR_257, Items.GRIMY_RANARR_207, Items.SNAPE_GRASS_231),
            sorted(Items.SNAPE_GRASS_231, Items.GRIMY_RANARR_207, Items.PRAYER_POTION2_141, Items.CLEAN_RANARR_257, Items.RANARR_POTIONUNF_99, Items.PRAYER_POTION4_2434),
            "the potion's doses, its unfinished potion, its herb clean then grimy, its secondary")
        Assertions.assertEquals(listOf(Items.EYE_OF_NEWT_221, Items.LIMPWURT_ROOT_225, Items.WHITE_BERRIES_239),
            sorted(Items.WHITE_BERRIES_239, Items.LIMPWURT_ROOT_225, Items.EYE_OF_NEWT_221), "alone, a secondary stands with the lowest potion it makes: 3, 12, 30")
        Assertions.assertEquals(listOf(Items.SHARK_385, Items.SUPER_ATTACK4_2436, Items.ATTACK_POTION4_2428, Items.RUNE_PLATEBODY_1127, Items.GUAM_POTIONUNF_91, Items.EYE_OF_NEWT_221),
            sorted(Items.EYE_OF_NEWT_221, Items.ATTACK_POTION4_2428, Items.RUNE_PLATEBODY_1127, Items.GUAM_POTIONUNF_91, Items.SUPER_ATTACK4_2436, Items.SHARK_385),
            "a combat tab's potions stay its supplies, in a fight's order; the parts keep Herblore's place")
    }

    /** A player's tools tab with the spade he had just deposited at its end: "Shovel isn't sorted by tools". */
    @Test fun theSpadeSitsWithTheFarmingTools() {
        Assertions.assertEquals(listOf(
            Items.BRONZE_AXE_1351, Items.MITHRIL_AXE_1355, Items.TINDERBOX_590, Items.BRONZE_PICKAXE_1265, Items.HAMMER_2347, Items.SMALL_FISHING_NET_303,
            Items.CHISEL_1755, Items.NEEDLE_1733, Items.THREAD_1734, Items.SAW_8794, Items.SPADE_952, Items.ROPE_954, Items.SMALL_POUCH_5509,
            Items.RUNITE_BAR_2363, Items.RUNITE_ORE_451, Items.DIAMOND_1601, Items.UNCUT_DIAMOND_1617, Items.MAGIC_LOGS_1513, Items.LEATHER_1741),
            sorted(Items.BRONZE_AXE_1351, Items.MITHRIL_AXE_1355, Items.TINDERBOX_590, Items.BRONZE_PICKAXE_1265, Items.HAMMER_2347, Items.SMALL_FISHING_NET_303,
                Items.CHISEL_1755, Items.NEEDLE_1733, Items.THREAD_1734, Items.SAW_8794, Items.ROPE_954, Items.SMALL_POUCH_5509, Items.RUNITE_BAR_2363,
                Items.RUNITE_ORE_451, Items.DIAMOND_1601, Items.UNCUT_DIAMOND_1617, Items.MAGIC_LOGS_1513, Items.LEATHER_1741, Items.SPADE_952))
    }

    /** "arrows next to bows, crossbows next to bolts": each launcher's ammunition follows it, bows and arrows first. */
    @Test fun arrowsFollowTheBowsAndBoltsTheCrossbows() {
        Assertions.assertEquals(listOf(
            Items.BLACK_DHIDE_BODY_2503, Items.BLACK_DHIDE_CHAPS_2497,
            Items.MAGIC_SHORTBOW_861, Items.RUNE_ARROW_892,
            Items.ADAMANT_CROSSBOW_9183, Items.RUNE_CROSSBOW_9185, Items.RUNE_BOLTS_9144, Items.DRAGON_BOLTS_E_9244, Items.ONYX_BOLTS_E_9245),
            sorted(Items.ONYX_BOLTS_E_9245, Items.RUNE_ARROW_892, Items.ADAMANT_CROSSBOW_9183, Items.BLACK_DHIDE_CHAPS_2497, Items.DRAGON_BOLTS_E_9244, Items.MAGIC_SHORTBOW_861,
                Items.RUNE_BOLTS_9144, Items.BLACK_DHIDE_BODY_2503, Items.RUNE_CROSSBOW_9185))
    }

    @Test fun viewingATabSortsOnlyThatTabAndViewingAllSortsEachTabInPlace() {
        fill(Items.BRONZE_BAR_2349, Items.RUNITE_BAR_2363, Items.LOGS_1511, Items.MAGIC_LOGS_1513, Items.COPPER_ORE_436, Items.RUNITE_ORE_451)
        bank.get(0)!!.amount = 0 // a placeholder sorts with its item and stays one
        val starts = bank.tabStartSlot
        starts[0] = 0; starts[1] = 0; starts[2] = 2
        for (t in 3..10) starts[t] = 4 // tab 1: the bars, tab 2: the logs, after the tabs: the ores
        bank.tabIndex = 2
        BankSort.click(player)
        Assertions.assertEquals(listOf(Items.BRONZE_BAR_2349, Items.RUNITE_BAR_2363, Items.MAGIC_LOGS_1513, Items.LOGS_1511, Items.COPPER_ORE_436, Items.RUNITE_ORE_451), slots(0, 6))
        bank.tabIndex = 10
        BankSort.click(player)
        Assertions.assertEquals(listOf(Items.RUNITE_BAR_2363, Items.BRONZE_BAR_2349, Items.MAGIC_LOGS_1513, Items.LOGS_1511, Items.RUNITE_ORE_451, Items.COPPER_ORE_436), slots(0, 6))
        Assertions.assertEquals(0, bank.get(1)!!.amount, "the placeholder moved with its item")
        Assertions.assertEquals(listOf(2, 2), listOf(bank.getItemsInTab(1), bank.getItemsInTab(2)), "every item stays in its tab")
    }
}
