package tests

import TestUtils
import core.game.node.entity.combat.CombatStyle
import core.game.world.GameWorld
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** With open-Wilderness PvP off, the PvP minigames (which flag their fighters as in the Wilderness) still fight. */
class MinigamePvpTest {
    companion object { init {
        TestUtils.preTestSetup()
        // the Wilderness itself, as the server's ZoneBuilder sets it up: its continueAttack holds the level rule
        core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.WildernessZone.getInstance())
    } }

    @Test fun minigameFightersHitButTheOpenWildernessStaysSafe() {
        GameWorld.settings!!.wild_pvp_enabled = false
        TestUtils.getMockPlayer("pvpa").use { a -> TestUtils.getMockPlayer("pvpb").use { b ->
            // a minigame arena outside the Wilderness (the Duel Arena's floor): the minigame sets the flag
            for (p in listOf(a, b)) { p.location = Location.create(3360, 3245, 0); p.skullManager.isWilderness = true; p.skullManager.level = 0 }
            assertTrue(b.isAttackable(a, CombatStyle.MELEE, false), "a minigame opponent could not be attacked")
            assertTrue(a.continueAttack(b, CombatStyle.MELEE, false), "a minigame attack did not continue")

            // the open Wilderness, level 10 (past the protection floor): still no PvP
            for (p in listOf(a, b)) { p.location = Location.create(3100, 3600, 0); p.skullManager.isWilderness = true; p.skullManager.level = 10 }
            assertFalse(b.isAttackable(a, CombatStyle.MELEE, false), "the open Wilderness allowed PvP")
            assertFalse(a.continueAttack(b, CombatStyle.MELEE, false), "the open Wilderness allowed PvP")
        } }
    }

    /** 2009's rule with open-Wilderness PvP on: two players fight when their combat levels are within the Wilderness level they stand at. */
    @Test fun theWildernessLevelSetsWhoCanFight() {
        GameWorld.settings!!.wild_pvp_enabled = true
        try {
            TestUtils.getMockPlayer("wilda").use { a -> TestUtils.getMockPlayer("wildb").use { b ->
                a.properties.combatLevel = 60
                b.properties.combatLevel = 70
                fun both(y: Int, level: Int) { for (p in listOf(a, b)) { p.location = Location.create(3100, y, 0); p.skullManager.isWilderness = true; p.skullManager.level = level } }
                both(3560, 6) // level 6: ten levels apart is too far
                assertFalse(b.isAttackable(a, CombatStyle.MELEE, false), "level 6 let combat 60 attack combat 70")
                both(3600, 11) // level 11: within range, well below upstream's level-49 floor
                assertTrue(b.isAttackable(a, CombatStyle.MELEE, false), "level 11 kept combat 60 off combat 70")
                assertTrue(a.continueAttack(b, CombatStyle.MELEE, false))
                assertFalse(a.skullManager.isSkulled, "nobody is skulled for where they stand")
            } }
        } finally { GameWorld.settings!!.wild_pvp_enabled = false }
    }
}
