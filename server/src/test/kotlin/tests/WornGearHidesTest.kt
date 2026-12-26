package tests

import TestUtils
import core.cache.def.impl.ItemDefinition
import core.game.system.config.ItemConfigParser
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A body with sleeves of its own hides the wearer's arms (remove_sleeves), else skin and shirt poke through them; one
 * without shows them, else the hands float. Which is which is Jagex's own (an item's second slot is 6, the arms: build
 * 727, July 2012), but for the chainbodies, leather and dragonhide it gave sleeves after 530, which are bare here. A hat's
 * hair (8, remove_head) and beard (11, remove_beard) likewise, from build 727 or Old School, whichever's hat wears the model
 * ours does; a hat that hides the hair has a head or hair of its own.
 */
class WornGearHidesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun hair(id: Int) = ItemDefinition.forId(id).getConfiguration(ItemConfigParser.REMOVE_HEAD, false)
    private fun beard(id: Int) = ItemDefinition.forId(id).getConfiguration(ItemConfigParser.REMOVE_BEARD, false)
    private fun hides(id: Int) = ItemDefinition.forId(id).getConfiguration(ItemConfigParser.REMOVE_SLEEVES, false)

    @Test fun everyDungeoneeringBodyHidesTheArms() {
        val bodies = (17100..20400).filter {
            val d = ItemDefinition.forId(it)
            d.isUnnoted && d.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1) == 4
        }
        assertTrue(bodies.size >= 88, "only ${bodies.size} Dungeoneering bodies found")
        val bare = bodies.filterNot(::hides).map { "$it ${ItemDefinition.forId(it).name}" }
        assertTrue(bare.isEmpty(), "the wearer's arms poke through: $bare")
    }

    @Test fun ponchosAndTheBarristerTopHideTheArms() {
        val bare = listOf(20956, 20966, 20968, 20969, 20978, 20980, 20981, 20990, 20992, 20993, 21640).filterNot(::hides)
        assertTrue(bare.isEmpty(), "the wearer's arms poke through: $bare")
    }

    @Test fun sleevelessBodiesShowTheArms() {
        val armless = listOf(1101, 1103, 1105, 1107, 1109, 1111, 1113, 6615, 1129, 1131, 1133, 1135, 13358, 13360, 13362).filter(::hides)
        assertTrue(armless.isEmpty(), "the wearer's hands float: $armless")
    }

    @Test fun dungeoneeringHoodsAndCoifsHideHairAndBeard() {
        val hoods = (17292..17302) + (18135..18155 step 2)
        val coifs = (17446..17456) + (18441..18461 step 2)
        val hair = (hoods + coifs).filterNot(::hair)
        assertTrue(hair.isEmpty(), "hair hangs through: $hair")
        // the wildercress hood shows the beard, as do the first four coifs. Jagex's bound coifs all show it, though they wear
        // the same models: here they hide it as the unbound do
        val shown = setOf(17293, 18137)
        val beard = (hoods + (17450..17456) + (18449..18461 step 2)).filter { beard(it) == (it in shown) }
        assertTrue(beard.isEmpty(), "beards not as Jagex's: $beard")
    }

    @Test fun visorsHideHairAndBeard() {
        val bare = listOf(20952, 20958, 20960, 20961, 20970, 20972, 20973, 20982, 20984, 20985, 16009, 3057, 11282).filterNot { hair(it) && beard(it) }
        assertTrue(bare.isEmpty(), "hair or beard hangs through: $bare")
    }

    /** These have no head of their own: hiding the wearer's leaves the hat over nothing. */
    @Test fun hatsWithoutAHeadKeepTheWearers() {
        val headless = listOf(9069, 10549, 10550, 3327, 3337, 11280, 579, 4089).filter(::hair)
        assertTrue(headless.isEmpty(), "the head is gone: $headless")
    }
}
