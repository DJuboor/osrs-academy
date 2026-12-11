package content

import TestUtils
import content.quest.deathplateau.DeathPlateauInteractionListener
import content.quest.deathplateau.HaroldDialogueFile
import core.api.setAttribute
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Death Plateau: the quest helper's moves for the stone mechanism. */
class DeathPlateauTest {
    companion object { init { TestUtils.preTestSetup(); core.game.node.entity.player.link.quest.QuestRepository.register(content.quest.deathplateau.DeathPlateau()); content.quest.deathplateau.DiceGameInterfaceListener().defineInterfaceListeners() } }

    // the window's close button left the game unsettled: the stake gone, no payout
    @Test
    fun closing_the_dice_window_any_way_settles_the_game_once() {
        TestUtils.getMockPlayer("dp-dice").use { p ->
            var settled = 0
            setAttribute(p, content.quest.deathplateau.DiceGameInterfaceListener.CLOSE_CALLBACK, { settled++; Unit })
            core.api.openInterface(p, org.rs09.consts.Components.DEATH_DICE_99)
            p.interfaceManager.close() // the close button
            p.interfaceManager.close()
            assertEquals(1, settled)
        }
    }

    @Test
    fun the_helper_puts_a_carried_ball_on_its_plate_and_takes_the_rest_from_the_wall() {
        TestUtils.getMockPlayer("dp-balls").use { p ->
            p.inventory.add(Item(Items.STONE_BALL_3109))
            val clicks = DeathPlateauInteractionListener.ballClicks(p)!!
            assertEquals(mapOf("object" to "Stone mechanism", "x" to 2894, "y" to 3563, "z" to 0, "use" to "Stone ball (3109)"), clicks[0])
            assertEquals(mapOf("object" to "Stone ball", "x" to 2893, "y" to 3564, "z" to 0, "option" to "Take"), clicks[1]) // the blue ball, from the wall
            assertEquals(9, clicks.size)
        }
    }

    @Test
    fun the_bet_is_one_more_than_harolds_purse_within_the_limit_and_the_pack() {
        TestUtils.getMockPlayer("dp-bet").use { p ->
            p.inventory.add(Item(Items.COINS_995, 5000))
            setAttribute(p, HaroldDialogueFile.ATTRIBUTE_HAROLD_MONEY, 200)
            assertEquals(201, HaroldDialogueFile.bet(p))
            setAttribute(p, HaroldDialogueFile.ATTRIBUTE_HAROLD_MONEY, 1607) // three stakes lost: only the limit, to win him down
            assertEquals(1000, HaroldDialogueFile.bet(p))
            p.inventory.clear(); p.inventory.add(Item(Items.COINS_995, 300))
            assertEquals(300, HaroldDialogueFile.bet(p))
        }
    }

    @Test
    fun tenzing_takes_the_supplies_and_gives_the_map_and_the_next_stage() {
        TestUtils.getMockPlayer("dp-tenzing").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.DEATH_PLATEAU), 24)
            p.inventory.add(Item(Items.SPIKED_BOOTS_3107), Item(Items.BREAD_2309, 10), Item(Items.TROUT_333, 10))
            core.api.openDialogue(p, content.quest.deathplateau.TenzingDialogueFile(), core.game.node.entity.npc.NPC(1071, p.location))
            repeat(20) { if (p.dialogueInterpreter.dialogue != null) { p.dialogueInterpreter.handle(0, 0); TestUtils.advanceTicks(2, false) } }
            assertEquals(25, core.api.getQuestStage(p, content.data.Quests.DEATH_PLATEAU))
            org.junit.jupiter.api.Assertions.assertTrue(p.inventory.contains(Items.SECRET_WAY_MAP_3104, 1))
            org.junit.jupiter.api.Assertions.assertFalse(p.inventory.contains(Items.CLIMBING_BOOTS_3105, 1))
        }
    }
}
