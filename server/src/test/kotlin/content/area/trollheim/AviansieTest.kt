package content.area.trollheim

import MockSession
import TestUtils
import core.api.EquipmentSlot
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Armadyl's aviansies fly too high for melee and are fought at range: thrown weapons, bows and crossbows, and magic. */
class AviansieTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val perch = Location(2841, 5285, 2) // an aviansie's spawn among Armadyl's followers

    private fun messages(p: core.game.node.entity.player.Player): String {
        PacketWriteQueue.flush()
        return (p.details.session as MockSession).getPacketsWithOpcode(70).joinToString("\n") { String(it, Charsets.ISO_8859_1).filter { c -> c in ' '..'~' } }
    }

    /** [weapon] worn (with [ammo] in the quiver), an aviansie attacked from four tiles: null once a shot was fired (a swing
     *  sets the next attack), else what the fight looked like. */
    private fun fires(name: String, weapon: Item, ammo: Item? = null): String? {
        Region.load(RegionManager.forId(perch.regionId))
        val bird = GodWarsNPC(6229, perch).also { it.isRespawn = false; it.init(); it.isWalks = false }
        val p = TestUtils.getMockPlayer(name)
        try {
            p.location = perch.transform(4, 0, 0)
            p.skills.setStaticLevel(Skills.RANGE, 99); p.skills.setLevel(Skills.RANGE, 99)
            p.equipment.replace(weapon, EquipmentSlot.WEAPON.ordinal)
            if (ammo != null) p.equipment.replace(ammo, EquipmentSlot.AMMO.ordinal)
            val start = core.game.world.GameWorld.ticks
            p.attack(bird)
            TestUtils.advanceTicks(6, false)
            val pulse = p.properties.combatPulse
            return if (pulse.getNextAttack() > start) null
            else "${weapon.name}${ammo?.let { " with ${it.name}" } ?: ""}: no shot in 6 ticks (style ${pulse.style}, attackable ${bird.isAttackable(p, pulse.style, false)}, " +
                "canSwing ${p.getSwingHandler(true).canSwing(p, bird)}, still attacking ${pulse.isAttacking}); messages: ${messages(p)}"
        } finally { p.close(); bird.clear() }
    }

    @Test fun dragonDartsHitAnAviansie() {
        assertEquals(null, fires("avi-ddart", Item(Items.DRAGON_DART_11230, 100)))
    }

    /** the owner's kit: the mith grapple that crossed to Armadyl's eyrie still in the quiver, which a thrown weapon never
     *  draws from (its missing bonuses threw in the hit's roll, and the fight stopped at every swing). */
    @Test fun thrownWeaponsHitWithTheGrappleStillInTheQuiver() {
        val misses = listOfNotNull(
            fires("avi-grapple", Item(Items.DRAGON_DARTP_PLUS_PLUS_11234, 100), Item(Items.MITH_GRAPPLE_9419)),
            fires("avi-grapknife", Item(Items.RUNE_KNIFE_868, 100), Item(Items.MITH_GRAPPLE_9419)),
        )
        assertTrue(misses.isEmpty(), misses.joinToString("\n"))
    }

    @Test fun otherRangedWeaponsHitAnAviansie() {
        val misses = listOfNotNull(
            fires("avi-rdart", Item(Items.RUNE_DART_811, 100)),
            fires("avi-knife", Item(Items.RUNE_KNIFE_868, 100)),
            fires("avi-msb", Item(Items.MAGIC_SHORTBOW_861), Item(Items.RUNE_ARROW_892, 100)),
            fires("avi-rcb", Item(Items.RUNE_CROSSBOW_9185), Item(Items.RUNE_BOLTS_9144, 100)),
        )
        assertTrue(misses.isEmpty(), misses.joinToString("\n"))
    }

    @Test fun meleeIsRefusedAndMagicIsNot() {
        val bird = GodWarsNPC(6229, perch).also { it.isRespawn = false; it.init() }
        val p = TestUtils.getMockPlayer("avi-melee")
        try {
            assertFalse(bird.isAttackable(p, CombatStyle.MELEE, true))
            assertTrue("flying too high for you to attack using melee" in messages(p))
            assertTrue(bird.isAttackable(p, CombatStyle.MAGIC, false))
            assertTrue(bird.isAttackable(p, CombatStyle.RANGE, false))
        } finally { p.close(); bird.clear() }
    }
}
