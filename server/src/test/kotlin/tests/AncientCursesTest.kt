package tests

import TestUtils
import content.skill.prayer.AncientCurses
import content.skill.prayer.QuickPrayers
import core.api.getVarp
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.player.link.prayer.PrayerType.*
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The Ancient Curses (content.skill.prayer.AncientCurses): the book, its rules, and its effects in a fight. */
class AncientCursesTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private val player = TestUtils.getMockPlayer("curses")
    private val foe = TestUtils.getMockPlayer("curses-foe")

    private fun ready(p: Player) {
        p.prayer.reset()
        for (s in listOf(Skills.PRAYER, Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.HITPOINTS)) {
            p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99)
        }
        p.skills.lifepoints = 50
        p.skills.prayerPoints = 99.0
        AncientCurses.setBook(p, false)
    }

    @BeforeEach fun beforeEach() {
        ready(player); ready(foe)
        AncientCurses.setBook(player, true)
    }

    private fun on(vararg types: PrayerType) = types.forEach { Assertions.assertTrue(player.prayer.toggle(it), "$it turns on") }

    @Test fun theCursesAreTheLabClientsButtons99To137() {
        Assertions.assertEquals(CURSE_PROTECT_ITEM, PrayerType.get(99))
        Assertions.assertEquals(TURMOIL, PrayerType.get(137))
        Assertions.assertEquals(0, CURSE_PROTECT_ITEM.curseIndex())
        Assertions.assertEquals(19, TURMOIL.curseIndex())
        Assertions.assertEquals("Leech Special Attack", LEECH_SPECIAL_ATTACK.displayName())
    }

    @Test fun onlyTheOpenBooksPrayersTurnOn() {
        Assertions.assertFalse(player.prayer.toggle(PROTECT_FROM_MELEE))
        on(TURMOIL)
        AncientCurses.setBook(player, false)
        Assertions.assertTrue(player.prayer.active.isEmpty(), "switching books turns every prayer off")
        Assertions.assertFalse(player.prayer.toggle(TURMOIL))
        Assertions.assertTrue(player.prayer.toggle(PROTECT_FROM_MELEE))
    }

    /** The RL seats choose prayers from the standard book: on the curses each is its counterpart, which turns on. */
    @Test fun aStandardPrayerChoiceIsTheOpenBooksCounterpart() {
        Assertions.assertEquals(DEFLECT_MELEE, AncientCurses.inOpenBook(player, PROTECT_FROM_MELEE))
        Assertions.assertEquals(DEFLECT_MAGIC, AncientCurses.inOpenBook(player, PROTECT_FROM_MAGIC))
        Assertions.assertEquals(TURMOIL, AncientCurses.inOpenBook(player, PIETY))
        Assertions.assertEquals(LEECH_RANGED, AncientCurses.inOpenBook(player, EAGLE_EYE))
        Assertions.assertTrue(player.prayer.toggle(AncientCurses.inOpenBook(player, PROTECT_FROM_MISSILES)))
        Assertions.assertTrue(player.prayer.get(PROTECT_FROM_MISSILES), "the deflect protects as the prayer does")
        player.skills.setStaticLevel(Skills.PRAYER, 90)
        Assertions.assertEquals(LEECH_STRENGTH, AncientCurses.inOpenBook(player, PIETY), "below Turmoil's level")
        AncientCurses.setBook(player, false)
        Assertions.assertEquals(PIETY, AncientCurses.inOpenBook(player, PIETY), "the standard book keeps its own")
    }

    @Test fun aCurseAboveTheLevelStaysOff() {
        player.skills.setStaticLevel(Skills.PRAYER, 94)
        Assertions.assertFalse(player.prayer.toggle(TURMOIL))
        Assertions.assertTrue(player.prayer.toggle(SOUL_SPLIT))
    }

    @Test fun whichCursesGoTogether() {
        on(SAP_WARRIOR, SAP_MAGE)
        Assertions.assertTrue(player.prayer.get(SAP_WARRIOR) && player.prayer.get(SAP_MAGE), "saps go together")
        on(LEECH_ATTACK)
        Assertions.assertFalse(player.prayer.get(SAP_WARRIOR) || player.prayer.get(SAP_MAGE), "a leech puts the saps off")
        on(LEECH_DEFENCE, TURMOIL)
        Assertions.assertFalse(player.prayer.get(LEECH_ATTACK) || player.prayer.get(LEECH_DEFENCE), "Turmoil puts the leeches off")
        on(DEFLECT_SUMMONING, DEFLECT_MELEE)
        Assertions.assertTrue(player.prayer.get(DEFLECT_SUMMONING) && player.prayer.get(DEFLECT_MELEE) && player.prayer.get(TURMOIL))
        on(SOUL_SPLIT)
        Assertions.assertFalse(player.prayer.get(DEFLECT_MELEE) || player.prayer.get(DEFLECT_SUMMONING), "Soul Split is an overhead of its own")
        on(CURSE_PROTECT_ITEM, BERSERKER)
        Assertions.assertTrue(player.prayer.get(SOUL_SPLIT) && player.prayer.get(TURMOIL) && player.prayer.get(CURSE_PROTECT_ITEM) && player.prayer.get(BERSERKER))
        Assertions.assertEquals((1 shl 0) or (1 shl 5) or (1 shl 18) or (1 shl 19), getVarp(player, AncientCurses.VARP_ACTIVE), "the client's lights")
    }

    @Test fun deflectsProtectAsTheProtectionPrayersAndShowTheirOverhead() {
        on(DEFLECT_MELEE)
        Assertions.assertTrue(player.prayer.get(PROTECT_FROM_MELEE))
        Assertions.assertTrue(player.hasProtectionPrayer(core.game.node.entity.combat.CombatStyle.MELEE))
        Assertions.assertEquals(12, player.appearance.headIcon)
        on(DEFLECT_SUMMONING)
        Assertions.assertEquals(16, player.appearance.headIcon)
        on(CURSE_PROTECT_ITEM)
        Assertions.assertTrue(player.prayer.get(PROTECT_ITEMS), "the curses' Protect Item keeps the extra item")
    }

    @Test fun turmoilTakesFromTheOpponentUpToOnesOwnLevel() {
        on(TURMOIL)
        player.setAttribute("curses:attacker", foe)
        Assertions.assertEquals(0.30, player.prayer.getSkillBonus(Skills.ATTACK), 1e-9)
        Assertions.assertEquals(0.33, player.prayer.getSkillBonus(Skills.STRENGTH), 1e-9)
        foe.skills.setStaticLevel(Skills.ATTACK, 50)
        Assertions.assertEquals(0.15 + 0.15 * 50 / 99, player.prayer.getSkillBonus(Skills.ATTACK), 1e-9)
    }

    @Test fun turmoilShowsItsBoostsInTheStatBar() {
        on(TURMOIL)
        Assertions.assertEquals(15, AncientCurses.adjustment(player, Skills.ATTACK))
        Assertions.assertEquals(23, AncientCurses.adjustment(player, Skills.STRENGTH))
        Assertions.assertEquals(15, AncientCurses.adjustment(player, Skills.DEFENCE))
        Assertions.assertEquals(128 + 15, getVarp(player, AncientCurses.VARP_ADJUST[0]) and 0xff, "+15% in the bar's first byte")
        player.prayer.toggle(TURMOIL)
        Assertions.assertEquals(0, AncientCurses.adjustment(player, Skills.ATTACK))
    }

    @Test fun soulSplitHealsAFifthAndTakesAFifthOfAPlayersPrayer() {
        on(SOUL_SPLIT)
        AncientCurses.onHit(player, foe, 25)
        Assertions.assertEquals(55, player.skills.lifepoints)
        Assertions.assertEquals(94.0, foe.skills.prayerPoints, 1e-9)
    }

    @Test fun aLeechClimbsToItsCapsAndTheBarShowsBoth() {
        on(LEECH_ATTACK)
        repeat(400) { AncientCurses.onHit(player, foe, 0) }
        Assertions.assertEquals(10, AncientCurses.adjustment(player, Skills.ATTACK))
        Assertions.assertEquals(-25, AncientCurses.adjustment(foe, Skills.ATTACK))
        Assertions.assertEquals(0.10, player.prayer.getSkillBonus(Skills.ATTACK), 1e-9)
        Assertions.assertEquals(-0.25, foe.prayer.getSkillBonus(Skills.ATTACK), 1e-9)
        Assertions.assertEquals(138, getVarp(player, AncientCurses.VARP_ADJUST[0]) and 0xff, "+10% in the bar's first byte")
        Assertions.assertEquals(103, getVarp(foe, AncientCurses.VARP_ADJUST[0]) and 0xff, "-25%")
        player.prayer.toggle(LEECH_ATTACK)
        Assertions.assertEquals(0, AncientCurses.adjustment(player, Skills.ATTACK), "the boost goes with the leech")
    }

    @Test fun theThreeSapsDefenceDrainsAddUp() {
        on(SAP_WARRIOR, SAP_RANGER, SAP_MAGE)
        repeat(600) { AncientCurses.onHit(player, foe, 0) }
        Assertions.assertEquals(-60, AncientCurses.adjustment(foe, Skills.DEFENCE))
        Assertions.assertEquals(-20, AncientCurses.adjustment(foe, Skills.STRENGTH))
    }

    /** The dragon scimitar's Sever puts the victim's protection prayers off: on the curses, its Deflects. */
    @Test fun severPutsADeflectOff() {
        on(DEFLECT_MELEE, TURMOIL)
        foe.equipment.replace(core.game.node.item.Item(org.rs09.consts.Items.DRAGON_SCIMITAR_4587), core.game.container.impl.EquipmentContainer.SLOT_WEAPON)
        val sever = content.item.SeverSpecialHandler()
        for (n in 0 until 200) {
            if (!player.prayer.get(DEFLECT_MELEE)) break
            foe.settings.specialEnergy = 100; foe.settings.setSpecialToggled(true)
            sever.swing(foe, player, core.game.node.entity.combat.BattleState(foe, player))
        }
        Assertions.assertFalse(player.prayer.get(DEFLECT_MELEE), "a hit that lands puts the Deflect off")
        Assertions.assertTrue(player.prayer.get(TURMOIL), "and nothing else")
    }

    @Test fun berserkerSlowsABoostsFall() {
        player.skills.setLevel(Skills.STRENGTH, 118)
        Assertions.assertEquals(100, AncientCurses.restoreTicks(player, Skills.STRENGTH, 100))
        on(BERSERKER)
        Assertions.assertEquals(115, AncientCurses.restoreTicks(player, Skills.STRENGTH, 100))
        Assertions.assertEquals(100, AncientCurses.restoreTicks(player, Skills.PRAYER, 100))
    }

    @Test fun quickCursesAreChosenApartFromQuickPrayers() {
        core.api.setVarp(player, QuickPrayers.VARP_STATE, QuickPrayers.HANDLED)
        QuickPrayers.openSetup(player)
        Assertions.assertTrue(QuickPrayers.select(player, TURMOIL))
        Assertions.assertTrue(QuickPrayers.select(player, LEECH_ATTACK))
        Assertions.assertEquals(listOf(LEECH_ATTACK), QuickPrayers.selected(player), "a leech drops Turmoil from the choice")
        Assertions.assertEquals(1 shl 10, getVarp(player, QuickPrayers.VARP_SELECTED_CURSES))
        QuickPrayers.closeSetup(player)
        QuickPrayers.toggle(player)
        Assertions.assertTrue(player.prayer.get(LEECH_ATTACK))
    }
}
