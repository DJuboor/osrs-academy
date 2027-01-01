package content

import TestUtils
import content.data.Quests
import content.quest.grimtales.GrimTales
import content.quest.grimtales.GrimTalesListeners
import content.quest.pathofglouphrie.PathOfGlouphrie
import content.quest.pathofglouphrie.PathOfGlouphrieListeners
import content.quest.pathofglouphrie.WarpedCreatures
import content.quest.thefeud.FeudListeners
import content.quest.thefeud.TheFeud
import core.cache.Cache
import core.cache.def.impl.AnimationDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Quest actions move the player as a person: an animation made for another skeleton throws the body about. */
class QuestPlayerMovesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TheFeud())
            QuestRepository.register(PathOfGlouphrie())
            QuestRepository.register(GrimTales())
            FeudListeners().defineListeners()
            PathOfGlouphrieListeners().defineListeners()
        }
    }

    /** [p]'s animation is [id], and its frames move a person's skeleton (0). */
    private fun moves(p: Player, id: Int, what: String) {
        assertEquals(id, p.animator.animation?.id, what)
        val skeletons = AnimationDefinition.forId(id).anIntArray2139.map { frame ->
            val data = Cache.getIndexes()[0].getFileData(frame ushr 16, frame and 0xffff)
            ((data[0].toInt() and 0xff) shl 8) or (data[1].toInt() and 0xff)
        }.toSet()
        assertEquals(setOf(0), skeletons, "$what: a person's skeleton")
    }

    @Test
    fun a_piano_key() {
        TestUtils.getMockPlayer("moves-piano").use { p ->
            GrimTalesListeners.pressKey(p, 24)
            moves(p, 3675, "pressing a key")
        }
    }

    @Test
    fun the_singing_bowl() {
        for (option in listOf("sing-glass", "revert-crystal")) TestUtils.getMockPlayer("moves-$option").use { p ->
            p.inventory.add(Item(if (option == "sing-glass") PathOfGlouphrie.SEED else PathOfGlouphrie.CHIME))
            val bowl = Scenery(PathOfGlouphrieListeners.BOWL, Location(2025, 5536, 0))
            InteractionListeners.get(bowl.id, IntType.SCENERY.ordinal, option)!!.invoke(p, bowl)
            moves(p, 832, option)
        }
    }

    @Test
    fun the_crystal_chime() {
        TestUtils.getMockPlayer("moves-chime").use { p ->
            p.location = Location(3200, 3200, 0)
            InteractionListeners.get(PathOfGlouphrie.CHIME, IntType.ITEM.ordinal, "ring")!!.invoke(p, Item(PathOfGlouphrie.CHIME))
            moves(p, 3674, "ringing it")
        }
        TestUtils.getMockPlayer("moves-cleanse").use { p ->
            WarpedCreatures.cleanse(p, NPC(6322))
            moves(p, 3674, "ringing it at a warped creature")
        }
    }

    @Test
    fun charming_the_desert_snake() {
        TestUtils.getMockPlayer("moves-snake").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FEUD), TheFeud.TRAITOR_FOUND)
            // with no basket along it always dances (with one, a snake may not have it: PollnivneachTest)
            p.inventory.add(Item(TheFeud.SNAKE_CHARM))
            p.location = Location(3340, 2960, 0)
            InteractionListeners.get(TheFeud.SNAKE_CHARM, 1874, IntType.NPC.ordinal)!!.invoke(p, Item(TheFeud.SNAKE_CHARM), NPC(1874, Location(3341, 2960, 0)))
            moves(p, 1878, "charming the snake")
        }
    }
}
