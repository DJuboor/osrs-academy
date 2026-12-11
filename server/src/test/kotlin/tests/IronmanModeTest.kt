package tests

import MockPlayer
import TestUtils
import content.area.lumbridge.HansDialoguePlugin
import content.area.tutisland.TutorialMagicTutorDialogueFile
import core.api.getAttribute
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.combat.graves.GraveController
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.IronmanMode
import core.game.node.entity.player.link.IronmanMode.HARDCORE
import core.game.node.entity.player.link.IronmanMode.NONE
import core.game.node.entity.player.link.IronmanMode.STANDARD
import core.game.node.entity.player.link.IronmanMode.ULTIMATE
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Iron Man modes as OSRS has them: chosen as Tutorial Island ends, only stepped down at Hans, and given up for good. */
class IronmanModeTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun player(name: String, mode: IronmanMode) = TestUtils.getMockPlayer(name, mode).also {
        if (mode == HARDCORE) setAttribute(it, "/save:permadeath", true)
    }

    /** Hans's dialogue for [p], at [stage], answered with [buttons] in turn. */
    private fun hans(p: MockPlayer, stage: Int, vararg buttons: Int) {
        val d = HansDialoguePlugin(p)
        d.open(NPC(NPCs.HANS_0, p.location))
        d.stage = stage
        for (b in buttons) d.handle(0, b)
    }

    /** Hans's "About Iron Man mode..." menu: an ironman's options (stage 100), steps down to Standard or to none. */
    private fun toStandard(p: MockPlayer) = hans(p, 100, 2, 1)
    private fun toNone(p: MockPlayer) = hans(p, 100, 1, 0, 1)

    /** The magic tutor's "Set ironman mode" pick of [mode] as Tutorial Island ends. */
    private fun tutorialPick(p: MockPlayer, mode: IronmanMode) {
        p.flagTutComplete(false)
        setAttribute(p, "tutorial:stage", 71)
        val d = TutorialMagicTutorDialogueFile()
        DialogueLabeller.open(p, d, NPC(NPCs.MAGIC_INSTRUCTOR_946, p.location))
        d.jumpTo = d.labelStageMap[mode.name]
        d.handle(0, 0)
    }

    @Test fun hansMakesNoOneAnIronman() {
        player("iron-regular", NONE).use { p ->
            hans(p, 110, 1)                   // "I would like to be an Iron Man."
            for (b in 1..4) hans(p, 150, b)   // and the old mode menu's every pick
            assertEquals(NONE, p.ironmanManager.mode)
        }
    }

    @Test fun eachStepDownWorks() {
        for ((from, to) in listOf(ULTIMATE to STANDARD, HARDCORE to STANDARD, STANDARD to NONE, HARDCORE to NONE, ULTIMATE to NONE)) {
            player("iron-down-$from-$to", from).use { p ->
                if (to == NONE) toNone(p) else toStandard(p)
                assertEquals(to, p.ironmanManager.mode, "$from to $to")
                assertFalse(p.attributes.containsKey("permadeath"), "$from to $to leaves no permadeath")
            }
        }
    }

    @Test fun everyStepUpIsRefused() {
        for (from in listOf(STANDARD, HARDCORE)) {
            for (b in 1..4) player("iron-up-$from-$b", from).use { p ->
                hans(p, 100, 2, b)            // "I'd like to change my Iron Man mode", then each pick
                assertTrue(p.ironmanManager.mode.ordinal <= from.ordinal, "$from rose to ${p.ironmanManager.mode} by pick $b")
            }
        }
    }

    @Test fun aRemovedModeNeverComesBack() {
        player("iron-removed", STANDARD).use { p ->
            toNone(p)
            assertTrue(getAttribute(p, "ironman:removed", false))
            hans(p, 110, 1)
            tutorialPick(p, STANDARD)
            assertEquals(NONE, p.ironmanManager.mode)
        }
    }

    @Test fun theTutorialSetsAModeOnAFreshCharacter() {
        player("iron-fresh", NONE).use { p ->
            tutorialPick(p, ULTIMATE)
            assertEquals(ULTIMATE, p.ironmanManager.mode)
        }
    }

    @Test fun theTutorialOffersHardcore() {
        player("iron-hc-tut", NONE).use { p ->
            tutorialPick(p, HARDCORE)
            assertEquals(HARDCORE, p.ironmanManager.mode)
            assertFalse(p.attributes.containsKey("permadeath"), "no save wipe set up")
        }
    }

    /** A Hardcore with three whips and a dagger, coins in the bank and some Attack, dead in Lumbridge to a creature. */
    private fun hardcoreDies(name: String, block: (MockPlayer, Double) -> Unit) {
        TestUtils.getMockPlayer(name, HARDCORE, Rights.REGULAR_PLAYER).use { p ->
            setAttribute(p, "/save:permadeath", true) // a Hardcore made by the old Hans: its save is not wiped either
            p.location = Location.create(3222, 3218, 0)
            repeat(3) { p.inventory.add(Item(Items.ABYSSAL_WHIP_4151)) }
            p.inventory.add(Item(Items.BRONZE_DAGGER_1205))
            p.bank.add(Item(Items.COINS_995, 1000))
            p.skills.addExperience(Skills.ATTACK, 20_000.0)
            val attackXp = p.skills.getExperience(Skills.ATTACK)
            p.finalizeDeath(NPC(1, Location.create(0, 0, 0)))
            block(p, attackXp)
        }
    }

    @Test fun aHardcoreDeathLeavesAStandardWithANormalDeath() = hardcoreDies("iron-hc-death") { p, _ ->
        assertEquals(STANDARD, p.ironmanManager.mode)
        assertTrue(p.savedData.activityData.hardcoreDeath, "recorded as a fallen Hardcore")
        assertEquals(3, p.inventory.getAmount(Items.ABYSSAL_WHIP_4151), "the three most valuable kept")
        assertEquals(0, p.inventory.getAmount(Items.BRONZE_DAGGER_1205), "the rest lost")
        val grave = GraveController.activeGraves[p.details.uid]
        assertNotNull(grave, "the lost items go to a grave, as any death's")
        assertTrue(grave!!.getItems().any { it.id == Items.BRONZE_DAGGER_1205 })
        toNone(p)
        assertEquals(NONE, p.ironmanManager.mode, "a fallen Hardcore may still leave the mode")
    }

    @Test fun aHardcoreDeathWipesNothing() = hardcoreDies("iron-hc-keep") { p, attackXp ->
        assertTrue(p.isPlaying, "still logged in")
        assertEquals(1000, p.bank.getAmount(Items.COINS_995), "the bank is kept")
        assertEquals(attackXp, p.skills.getExperience(Skills.ATTACK), "the skills are kept")
        assertFalse(p.attributes.containsKey("permadeath"))
    }
}
