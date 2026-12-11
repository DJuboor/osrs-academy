package tests

import TestUtils
import core.api.setVarp
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import content.skill.prayer.QuickPrayers
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Quick-prayers on the prayer orb (content.skill.prayer.QuickPrayers): choosing in setup, and the orb's toggle. */
class QuickPrayersTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private val player = TestUtils.getMockPlayer("quickprayers")

    @BeforeEach fun beforeEach() {
        player.prayer.reset()
        player.skills.setStaticLevel(Skills.PRAYER, 99)
        player.skills.setLevel(Skills.PRAYER, 99)
        player.skills.setStaticLevel(Skills.DEFENCE, 99)
        player.skills.prayerPoints = 99.0
        setVarp(player, QuickPrayers.VARP_SELECTED, 0, true)
        setVarp(player, QuickPrayers.VARP_STATE, QuickPrayers.HANDLED)
        QuickPrayers.openSetup(player)
    }

    private fun choose(vararg types: PrayerType) = types.forEach { Assertions.assertTrue(QuickPrayers.select(player, it)) }

    @Test fun theOrbsClicksReachItsListeners() {
        // the button packet drops clicks on an interface the manager doesn't return; the orbs are sent, not opened
        Assertions.assertNotNull(player.interfaceManager.getComponent(org.rs09.consts.Components.TOPSTAT_PRAYER_749))
    }

    @Test fun conflictsMatchThePrayerBook() {
        for (a in PrayerType.values()) for (b in PrayerType.values()) {
            if (a == b) continue
            player.prayer.reset()
            a.toggle(player, true)
            b.toggle(player, true)
            Assertions.assertEquals(QuickPrayers.conflicts(a, b), !player.prayer.get(a), "$b turning on with $a on")
        }
    }

    @Test fun choosingDropsConflictsAndClickingAgainDrops() {
        choose(PrayerType.THICK_SKIN, PrayerType.PROTECT_FROM_MELEE, PrayerType.ROCK_SKIN)
        Assertions.assertEquals(listOf(PrayerType.ROCK_SKIN, PrayerType.PROTECT_FROM_MELEE), QuickPrayers.selected(player))
        choose(PrayerType.ROCK_SKIN)
        Assertions.assertEquals(listOf(PrayerType.PROTECT_FROM_MELEE), QuickPrayers.selected(player))
        Assertions.assertTrue(player.saveVarp[QuickPrayers.VARP_SELECTED] == true, "the choice is saved with the player")
    }

    @Test fun rigorAndAuguryAreTheBooksButtons61And63OnceTheirScrollIsRead() {
        // the client draws them as 271's components 61 and 63 and reads the scroll from the state varp
        Assertions.assertEquals(PrayerType.RIGOR, PrayerType.get(61))
        Assertions.assertEquals(PrayerType.AUGURY, PrayerType.get(63))
        TestUtils.getMockPlayer("quickprayers-scroll").use { p ->
            p.skills.setStaticLevel(Skills.PRAYER, 99)
            p.skills.setStaticLevel(Skills.DEFENCE, 99)
            QuickPrayers.sendKnown(p)
            Assertions.assertEquals(QuickPrayers.HANDLED, core.api.getVarp(p, QuickPrayers.VARP_STATE))
            QuickPrayers.openSetup(p)
            Assertions.assertFalse(QuickPrayers.select(p, PrayerType.RIGOR), "chosen without its scroll")
            p.inventory.add(core.game.node.item.Item(content.skill.prayer.ScrollPrayers.DEXTEROUS_SCROLL))
            Assertions.assertTrue(content.skill.prayer.ScrollPrayers.read(p, core.game.node.item.Item(content.skill.prayer.ScrollPrayers.DEXTEROUS_SCROLL)))
            // reading it tells the client at once, and setup stays open
            Assertions.assertEquals(QuickPrayers.HANDLED or QuickPrayers.SETUP or QuickPrayers.KNOWN_RIGOR, core.api.getVarp(p, QuickPrayers.VARP_STATE))
            Assertions.assertTrue(QuickPrayers.select(p, PrayerType.RIGOR))
            Assertions.assertEquals(1 shl 28, core.api.getVarp(p, QuickPrayers.VARP_SELECTED))
            Assertions.assertEquals(1 shl 29, QuickPrayers.bit(PrayerType.AUGURY))
        }
    }

    @Test fun aPrayerAboveTheLevelCannotBeChosen() {
        player.skills.setStaticLevel(Skills.PRAYER, 30)
        Assertions.assertFalse(QuickPrayers.select(player, PrayerType.PROTECT_FROM_MELEE))
        Assertions.assertEquals(emptyList<PrayerType>(), QuickPrayers.selected(player))
    }

    @Test fun theOrbTurnsOnExactlyTheChosenSetAndOffEverything() {
        choose(PrayerType.PROTECT_FROM_MELEE, PrayerType.STEEL_SKIN)
        QuickPrayers.closeSetup(player)
        PrayerType.EAGLE_EYE.toggle(player, true) // on by hand; Steel Skin doesn't clash with it
        QuickPrayers.toggle(player)
        Assertions.assertEquals(setOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.STEEL_SKIN, PrayerType.EAGLE_EYE), player.prayer.active.toSet())
        Assertions.assertTrue(QuickPrayers.isOn(player))
        QuickPrayers.toggle(player)
        Assertions.assertTrue(player.prayer.active.isEmpty())
        Assertions.assertFalse(QuickPrayers.isOn(player))
    }

    @Test fun theOrbGoesDarkWhenTheLastPrayerGoesOff() {
        choose(PrayerType.PROTECT_FROM_MELEE)
        QuickPrayers.toggle(player)
        Assertions.assertTrue(QuickPrayers.isOn(player))
        PrayerType.PROTECT_FROM_MELEE.toggle(player, false)
        Assertions.assertFalse(QuickPrayers.isOn(player))
    }

    @Test fun nothingTurnsOnWithoutPrayerPointsOrAChoice() {
        QuickPrayers.toggle(player)
        Assertions.assertFalse(QuickPrayers.isOn(player))
        choose(PrayerType.PROTECT_FROM_MELEE)
        player.skills.prayerPoints = 0.0
        QuickPrayers.toggle(player)
        Assertions.assertTrue(player.prayer.active.isEmpty())
        Assertions.assertFalse(QuickPrayers.isOn(player))
    }
}
