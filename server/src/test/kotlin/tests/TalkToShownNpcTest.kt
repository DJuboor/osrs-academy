package tests

import TestUtils
import content.npc.NPCTalkListener
import content.quest.slugmenace.JebSlugDialogue
import content.quest.slugmenace.SlugMenace
import content.quest.slugmenace.SlugMenaceTalk
import core.api.setVarbit
import core.api.setVarp
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Talk-to on an NPC whose base definition is nameless and whose form for this player is a varbit child (Witchaven's
 * Jeb the boatman, shown as 4896): the dialogue registered on the shown form answers, not the nameless base's silence.
 */
class TalkToShownNpcTest {
    companion object { init {
        TestUtils.preTestSetup()
        QuestRepository.register(SlugMenace())
        SlugMenaceTalk().init()
        NPCTalkListener().defineListeners()
    } }

    @Test
    fun the_boatman_jeb_answers_in_his_shown_form() {
        // round 4: "They don't seem interested in talking": the base id has no dialogue and its name is null
        val base = (0 until 10000).first { NPCDefinition.forId(it).childNPCIds?.contains(SlugMenace.JEB) == true }
        val def = NPCDefinition.forId(base)
        val index = def.childNPCIds.indexOf(SlugMenace.JEB)
        TestUtils.getMockPlayer("talk-shown-jeb").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.THE_SLUG_MENACE), SlugMenace.TRANSLATED)
            if (def.configFileId != -1) setVarbit(p, def.configFileId, index) else setVarp(p, def.configId, index)
            val jeb = NPC(base, Location(2719, 3306, 0)).also { it.init() }
            try {
                assertTrue(jeb.getShownNPC(p).id == SlugMenace.JEB, "shown ${jeb.getShownNPC(p).id}")
                InteractionListeners.get("talk-to", IntType.NPC.ordinal)!!.invoke(p, jeb)
                val file = p.dialogueInterpreter.dialogue?.file
                assertTrue(file is JebSlugDialogue, "$file")
            } finally { jeb.clear() }
        }
    }
}
