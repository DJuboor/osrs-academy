package content

import TestUtils
import content.minigame.dungeoneering.Dungeoneering
import content.minigame.dungeoneering.Herbicide
import content.minigame.dungeoneering.RewardEffects
import content.minigame.dungeoneering.RewardItems
import content.minigame.dungeoneering.RewardItems as R
import content.minigame.dungeoneering.RewardRunes
import content.minigame.dungeoneering.RewardScrolls
import content.skill.farming.PatchType
import content.skill.farming.Plantable
import content.skill.herblore.Herbs
import content.skill.prayer.ScrollPrayers
import content.skill.slayer.RunePouchSpells
import core.api.EquipmentSlot
import core.api.amountInInventory
import core.api.applyPoison
import core.api.inInventory
import core.api.isPoisoned
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Rewards trader's goods: charge and its repair, and what each does where it applies. */
class DungeonRewardItemsTest {
    companion object { init { TestUtils.preTestSetup(); content.skill.magic.AirSpell().newInstance(null) } }

    private val made = ArrayList<Player>()

    private fun player(name: String) = TestUtils.getMockPlayer("dgr-$name", rights = Rights.REGULAR_PLAYER).also {
        made.add(it); it.inventory.clear(); it.equipment.clear()
    }

    private fun Player.wear(id: Int, slot: EquipmentSlot, charge: Int = R.FULL) = equipment.replace(Item(id, 1, charge), slot.ordinal)

    @AfterEach fun after() = made.forEach { (it as AutoCloseable).close() }

    @Test fun a_chaotic_is_bought_at_a_fifth_drains_only_in_combat_and_breaks_at_nothing() {
        val p = player("drain")
        val rapier = R.bought(R.CHAOTIC_RAPIER)
        assertEquals(20, R.percent(rapier))
        assertEquals(R.FULL, R.bought(R.TOME_OF_FROST).charge)
        p.equipment.replace(rapier, EquipmentSlot.WEAPON.ordinal)
        repeat(R.TICKS_PER_CHARGE * 20) { R.combatTick(p) }
        assertEquals(200, p.equipment[EquipmentSlot.WEAPON.ordinal].charge, "out of combat nothing drains")
        p.setAttribute("combat-time", Long.MAX_VALUE)
        repeat(R.TICKS_PER_CHARGE * 10) { R.combatTick(p) }
        assertEquals(19, R.percent(p.equipment[EquipmentSlot.WEAPON.ordinal]))
        repeat(R.TICKS_PER_CHARGE * 190) { R.combatTick(p) }
        assertNull(p.equipment[EquipmentSlot.WEAPON.ordinal])
        assertTrue(inInventory(p, R.broken(R.CHAOTIC_RAPIER)))
    }

    @Test fun the_trader_mends_for_coins_or_coins_and_tokens() {
        val p = player("mend")
        p.inventory.add(Item(R.broken(R.CHAOTIC_RAPIER)))
        p.inventory.add(Item(Items.COINS_995, 200_000))
        Dungeoneering.addTokens(p, 19_999)
        val broken = p.inventory.toArray().first { it?.id == R.broken(R.CHAOTIC_RAPIER) }!!
        assertEquals(Pair(2_000_000, 0), R.cost(broken, false))
        assertFalse(R.repair(p, broken, true), "a token short")
        assertEquals(200_000, amountInInventory(p, Items.COINS_995))
        Dungeoneering.addTokens(p, 1)
        assertTrue(R.repair(p, broken, true))
        assertEquals(0, amountInInventory(p, Items.COINS_995)); assertEquals(0, Dungeoneering.tokens(p))
        assertEquals(R.FULL, p.inventory.toArray().first { it?.id == R.CHAOTIC_RAPIER }!!.charge)
        // Gravite is half: 50% missing is 500,000 coins
        p.inventory.add(Item(R.GRAVITE_STAFF, 1, 500)); p.inventory.add(Item(Items.COINS_995, 500_000))
        assertTrue(R.repair(p, p.inventory.toArray().first { it?.id == R.GRAVITE_STAFF }!!, false))
        assertEquals(0, amountInInventory(p, Items.COINS_995))
        assertEquals(Pair(50_000, 3_250), R.cost(Item(R.GRAVITE_STAFF, 1, 500), true), "1,000 coins and 65 tokens for each 1%")
        assertEquals(Pair(100_000, 6_500), R.cost(Item(R.broken(R.GRAVITE_STAFF)), true), "from nothing")
    }

    @Test fun the_reward_shields_soak_the_part_of_a_hit_over_200() {
        val p = player("soak")
        p.wear(R.FARSEER_KITESHIELD, EquipmentSlot.SHIELD)
        assertEquals(48, RewardEffects.soak(p, CombatStyle.MAGIC, 50)) // 7% of 30
        assertEquals(46, RewardEffects.soak(p, CombatStyle.MELEE, 50)) // 14% of 30
        assertEquals(50, RewardEffects.soak(p, CombatStyle.RANGE, 50))
        assertEquals(20, RewardEffects.soak(p, CombatStyle.MELEE, 20))
        p.wear(R.CHAOTIC_KITESHIELD, EquipmentSlot.SHIELD)
        assertEquals(46, RewardEffects.soak(p, CombatStyle.RANGE, 50))
    }

    @Test fun arcane_necklaces_and_the_staves_add_magic_damage() {
        val p = player("magic")
        assertEquals(1.0, RewardEffects.magicDamage(p))
        p.wear(R.ARCANE_STREAM_NECKLACE, EquipmentSlot.NECK); p.wear(R.CHAOTIC_STAFF, EquipmentSlot.WEAPON)
        assertEquals(1.35, RewardEffects.magicDamage(p), 1e-9)
    }

    @Test fun the_ring_of_vigour_makes_a_special_cost_ninety_percent() {
        val p = player("vigour")
        p.wear(R.RING_OF_VIGOUR, EquipmentSlot.RING)
        p.settings.setSpecialEnergy(100); p.settings.setSpecialToggled(true)
        assertTrue(p.settings.drainSpecial(50))
        assertEquals(55, p.settings.specialEnergy)
    }

    @Test fun the_spirit_cape_cuts_a_combat_familiars_scroll_cost_by_a_fifth() {
        val p = player("cape")
        assertEquals(6, RewardEffects.familiarCost(p, 6, true))
        p.wear(R.SPIRIT_CAPE, EquipmentSlot.CAPE)
        assertEquals(4, RewardEffects.familiarCost(p, 6, true))
        assertEquals(6, RewardEffects.familiarCost(p, 6, false))
    }

    @Test fun the_amulet_of_zealots_adds_five_percent_to_one_stat_prayers_only() {
        val p = player("zealots")
        p.wear(R.AMULET_OF_ZEALOTS, EquipmentSlot.NECK)
        assertEquals(0.05, RewardEffects.zealots(p, PrayerType.ULTIMATE_STRENGTH))
        assertEquals(0.0, RewardEffects.zealots(p, PrayerType.PIETY))
    }

    @Test fun the_anti_poison_totem_keeps_poison_off() {
        val p = player("totem")
        p.wear(R.ANTI_POISON_TOTEM, EquipmentSlot.SHIELD)
        applyPoison(p, p, 40)
        assertFalse(isPoisoned(p))
    }

    @Test fun bone_necklaces_give_prayer_for_the_bones_they_reach() {
        val p = player("bones")
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.setPrayerPoints(0.0)
        p.wear(R.TWISTED_BIRD_SKULL_NECKLACE, EquipmentSlot.NECK)
        RewardEffects.buried(p, Items.DRAGON_BONES_536)
        assertEquals(0.0, p.skills.prayerPoints)
        RewardEffects.buried(p, Items.BONES_526)
        assertEquals(1.0, p.skills.prayerPoints)
        p.wear(R.DEMON_HORN_NECKLACE, EquipmentSlot.NECK)
        RewardEffects.buried(p, Items.DRAGON_BONES_536)
        assertEquals(4.0, p.skills.prayerPoints)
    }

    @Test fun the_herbicide_burns_chosen_herbs_for_twice_the_cleaning_xp() {
        val p = player("herbicide")
        p.skills.setStaticLevel(Skills.HERBLORE, 50)
        p.inventory.add(Item(R.HERBICIDE))
        assertFalse(Herbicide.burn(p, Item(Herbs.RANARR.herb.id)), "not chosen")
        Herbicide.toggle(p, Herbs.RANARR)
        val xp = p.skills.getExperience(Skills.HERBLORE)
        assertTrue(Herbicide.burn(p, Item(Herbs.RANARR.herb.id)))
        assertTrue(p.skills.getExperience(Skills.HERBLORE) > xp)
        Herbicide.toggle(p, Herbs.TORSTOL)
        assertFalse(Herbicide.burn(p, Item(Herbs.TORSTOL.herb.id)), "75 Herblore to clean torstol")
    }

    @Test fun scrolls_are_read_once_and_rigour_unlocks_its_prayer() {
        val p = player("scrolls")
        p.inventory.add(Item(R.SCROLL_OF_EFFICIENCY))
        RewardScrolls.read(p, R.SCROLL_OF_EFFICIENCY)
        assertFalse(RewardScrolls.known(p, R.SCROLL_OF_EFFICIENCY), "55 Dungeoneering")
        p.skills.setStaticLevel(Skills.DUNGEONEERING, 55)
        RewardScrolls.read(p, R.SCROLL_OF_EFFICIENCY)
        assertTrue(RewardScrolls.known(p, R.SCROLL_OF_EFFICIENCY))
        assertFalse(inInventory(p, R.SCROLL_OF_EFFICIENCY))
        p.inventory.add(Item(R.SCROLL_OF_RIGOUR))
        ScrollPrayers.read(p, p.inventory.toArray().first { it?.id == R.SCROLL_OF_RIGOUR }!!)
        assertTrue(ScrollPrayers.unlocked(p, PrayerType.RIGOR))
    }

    private fun learn(p: Player, scroll: Int) {
        p.skills.setStaticLevel(Skills.DUNGEONEERING, 99); p.skills.setStaticLevel(Skills.FARMING, 99); p.skills.setStaticLevel(Skills.HERBLORE, 99)
        p.inventory.add(Item(scroll)); RewardScrolls.read(p, scroll)
    }

    @Test fun the_scroll_of_life_saves_seeds() {
        val p = player("life")
        RewardScrolls.harvested(p, PatchType.ALLOTMENT, Plantable.POTATO_SEED, 0.0)
        assertFalse(inInventory(p, Plantable.POTATO_SEED.itemID), "not read")
        learn(p, R.SCROLL_OF_LIFE)
        RewardScrolls.harvested(p, PatchType.ALLOTMENT, Plantable.POTATO_SEED, 0.09)
        assertTrue(inInventory(p, Plantable.POTATO_SEED.itemID))
        RewardScrolls.harvested(p, PatchType.FLOWER_PATCH, Plantable.MARIGOLD_SEED, 0.0)
        assertFalse(inInventory(p, Plantable.MARIGOLD_SEED.itemID))
        RewardScrolls.cleared(p, PatchType.TREE_PATCH, Plantable.OAK_SAPLING, 0.06)
        assertFalse(inInventory(p, Items.ACORN_5312), "a tree's is one in twenty")
        RewardScrolls.cleared(p, PatchType.TREE_PATCH, Plantable.OAK_SAPLING, 0.04)
        assertTrue(inInventory(p, Items.ACORN_5312))
        RewardScrolls.cleared(p, PatchType.HERB_PATCH, Plantable.GUAM_SEED, 0.0)
        assertTrue(Plantable.values().any { it.applicablePatch == PatchType.HERB_PATCH && inInventory(p, it.itemID) })
    }

    @Test fun the_scroll_of_cleansing_quickens_a_potion_and_keeps_a_secondary() {
        val p = player("cleansing")
        assertEquals(3, RewardScrolls.potionDelay(p, 0.0))
        learn(p, R.SCROLL_OF_CLEANSING)
        assertEquals(2, RewardScrolls.potionDelay(p, 0.12)); assertEquals(3, RewardScrolls.potionDelay(p, 0.13))
        RewardScrolls.keepSecondary(p, Items.EYE_OF_NEWT_221, 0.09)
        assertTrue(inInventory(p, Items.EYE_OF_NEWT_221))
    }

    @Test fun the_scroll_of_efficiency_saves_a_bar_on_big_pieces() {
        val p = player("efficiency")
        learn(p, R.SCROLL_OF_EFFICIENCY)
        assertEquals(4, RewardScrolls.barsUsed(p, Items.BRONZE_BAR_2349, 5, 0.49))
        assertEquals(5, RewardScrolls.barsUsed(p, Items.RUNITE_BAR_2363, 5, 0.06))
        assertEquals(2, RewardScrolls.barsUsed(p, Items.BRONZE_BAR_2349, 2, 0.0))
    }

    @Test fun a_charged_blastbox_gives_blast_runes_and_every_fifth_landed_cast_hits_again() {
        val p = player("blastbox")
        p.skills.setStaticLevel(Skills.MAGIC, 99)
        p.inventory.add(Item(Items.AIR_RUNE_556, 31)); p.inventory.add(Item(Items.DEATH_RUNE_560, 10))
        RewardRunes.charge(p, RewardRunes.Mode.BLAST)
        assertEquals(10, RewardRunes.charges(p, R.MAGICAL_BLASTBOX))
        assertEquals(1, amountInInventory(p, Items.AIR_RUNE_556))
        p.wear(R.MAGICAL_BLASTBOX, EquipmentSlot.SHIELD)
        val windBlast = SpellBookManager.SpellBook.MODERN.getSpell(24)
        p.inventory.remove(Item(Items.AIR_RUNE_556, 1))
        assertTrue(windBlast.meetsRequirements(p, false, true), "the box's charge is the spell's runes")
        assertEquals(9, RewardRunes.charges(p, R.MAGICAL_BLASTBOX))
        val hits = (1..5).map { RewardRunes.critical(p, windBlast, 40) }
        assertEquals(listOf(0, 0, 0, 0, 10), hits)
        assertEquals(0, RewardRunes.critical(p, windBlast, -1), "a splash doesn't count")
        RewardRunes.charge(p, RewardRunes.Mode.WAVE)
        assertEquals(0, RewardRunes.charges(p, R.CELESTIAL_SURGEBOX), "no blood runes")
    }

    @Test fun the_law_staff_holds_runes_and_spends_them_first() {
        val p = player("staff")
        p.inventory.add(Item(Items.LAW_RUNE_563, 100))
        RewardRunes.chargeStaff(p, R.LAW_STAFF)
        assertEquals(100, RewardRunes.staffHolds(p, R.LAW_STAFF)); assertEquals(0, amountInInventory(p, Items.LAW_RUNE_563))
        assertEquals(0, RunePouchSpells.available(p, Items.LAW_RUNE_563), "only while wielded")
        p.wear(R.LAW_STAFF, EquipmentSlot.WEAPON)
        assertEquals(100, RunePouchSpells.available(p, Items.LAW_RUNE_563))
        assertEquals(2, RewardRunes.take(p, Items.LAW_RUNE_563, 2, 0.5)); assertEquals(98, RewardRunes.staffHolds(p, R.LAW_STAFF))
        assertEquals(2, RewardRunes.take(p, Items.LAW_RUNE_563, 2, 0.05)); assertEquals(98, RewardRunes.staffHolds(p, R.LAW_STAFF), "one cast in ten is free")
    }

    @Test fun a_cast_without_the_staff_draws_nothing_from_the_world_generator() {
        val p = player("nostaff")
        val cost = listOf(Item(Items.DEATH_RUNE_560, 4), Item(Items.BLOOD_RUNE_565, 2), Item(Items.WATER_RUNE_555, 6))
        cost.forEach { p.inventory.add(Item(it.id, it.amount)) }
        core.tools.RandomFunction.RANDOM.setSeed(7L)
        assertTrue(RunePouchSpells.remove(p, cost))
        val after = core.tools.RandomFunction.RANDOM.nextLong()
        core.tools.RandomFunction.RANDOM.setSeed(7L)
        assertEquals(core.tools.RandomFunction.RANDOM.nextLong(), after, "an ice barrage's runes drew from the generator")
    }

    @Test fun the_tome_of_frost_is_endless_water_runes() {
        val p = player("tome")
        assertFalse(content.skill.magic.SpellUtils.usingStaff(p, Items.WATER_RUNE_555))
        p.wear(R.TOME_OF_FROST, EquipmentSlot.SHIELD)
        assertTrue(content.skill.magic.SpellUtils.usingStaff(p, Items.WATER_RUNE_555))
    }

    @Test fun the_longbow_sight_makes_a_sighted_bow() {
        val p = player("sight")
        p.inventory.add(Item(R.LONGBOW_SIGHT)); p.inventory.add(Item(Items.MAGIC_LONGBOW_859))
        RewardItems.sight(p, p.inventory.toArray().first { it?.id == R.LONGBOW_SIGHT }!!, p.inventory.toArray().first { it?.id == Items.MAGIC_LONGBOW_859 }!!)
        assertTrue(inInventory(p, R.MAGIC_LONGBOW_SIGHTED)); assertFalse(inInventory(p, R.LONGBOW_SIGHT))
    }
}
