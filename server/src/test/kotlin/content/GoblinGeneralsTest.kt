package content

import TestUtils
import content.data.Quests
import content.quest.goblindiplomacy.GDiplomacyCutscene
import content.quest.recipefordisaster.RfdGoblinListeners
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** The Goblin Village generals are talked to by four quests; each gets its own conversation at its own stage. */
class GoblinGeneralsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            GDiplomacyCutscene.GoblinGeneralDialogue().init()
            RfdGoblinListeners().defineListeners()
        }
    }

    private fun stage(p: Player, q: Quests, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), stage)
    private fun talk(p: Player, npc: NPC): Boolean {
        p.dialogueInterpreter.close()
        p.location = npc.location.transform(0, -1, 0) // beside him: the option runs once the player has walked up
        InteractionListeners.run(npc.id, IntType.NPC, "talk-to", p, npc)
        TestUtils.advanceTicks(3, false)
        return p.dialogueInterpreter.dialogue is GDiplomacyCutscene.GoblinGeneralDialogue
    }

    @Test fun goblin_diplomacy_and_the_lost_tribe_speak_before_recipe_for_disaster() {
        TestUtils.getMockPlayer("generals").use { p ->
            val wartface = NPC.create(NPCs.GENERAL_WARTFACE_4494, Location.create(2957, 3512, 0)).also { it.isWalks = false; it.init() }
            NPC.create(NPCs.GENERAL_BENTNOZE_4493, Location.create(2958, 3512, 0)).init()
            assertEquals(true, talk(p, wartface), "Goblin Diplomacy not started")
            stage(p, Quests.GOBLIN_DIPLOMACY, 10)
            assertEquals(true, talk(p, wartface), "Goblin Diplomacy in progress")
            stage(p, Quests.GOBLIN_DIPLOMACY, 100)
            assertEquals(false, talk(p, wartface), "Goblin Diplomacy done: Recipe for Disaster's village talk")
            stage(p, Quests.THE_LOST_TRIBE, 43)
            assertEquals(true, talk(p, wartface), "The Lost Tribe asks about the Dorgeshuun")
        }
    }
}
