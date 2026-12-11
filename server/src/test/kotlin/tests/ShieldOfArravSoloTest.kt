package tests

import TestUtils
import content.data.Quests
import content.quest.shieldofarrav.KatrineDialogue
import content.quest.shieldofarrav.ShieldofArrav
import content.quest.shieldofarrav.StravenDialogue
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Shield of Arrav alone: the player's gang leader trades one of their half-certificates for the other gang's. */
class ShieldOfArravSoloTest {
    companion object { init {
        TestUtils.preTestSetup()
        core.game.node.entity.player.link.quest.QuestRepository.register(ShieldofArrav().newInstance(null) as core.game.node.entity.player.link.quest.Quest)
    } }

    private fun count(p: core.game.node.entity.player.Player, id: Int) = p.inventory.getAmount(id)

    @Test fun stravenTradesThePhoenixHalf() {
        TestUtils.getMockPlayer("arravphoenix").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SHIELD_OF_ARRAV), 70)
            ShieldofArrav.setPhoenix(p)
            p.inventory.add(ShieldofArrav.KEY, ShieldofArrav.PHOENIX_CERTIFICATE) // the curator's two halves
            val d = StravenDialogue(p)
            d.open(NPC(644))           // "Greetings fellow gang member."
            d.handle(0, 0)             // the member's menu, with the trade as option 4
            d.handle(0, 4)             // "Can you get me the Black Arm Gang's half...?"
            d.handle(0, 0)             // Straven agrees
            d.handle(0, 0)             // the trade
            assertEquals(1, count(p, 11173)); assertEquals(1, count(p, 11174))
            // the two halves join into the certificate King Roald pays out on (CertificatePlugin's use-with)
            p.inventory.remove(Item(11173, 1), Item(11174, 1)); p.inventory.add(Item(769))
            assertEquals(1, count(p, 769))
        }
    }

    @Test fun katrineTradesTheBlackArmHalf() {
        TestUtils.getMockPlayer("arravblackarm").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SHIELD_OF_ARRAV), 70)
            ShieldofArrav.setBlackArm(p)
            p.inventory.add(ShieldofArrav.BLACKARM_CERTIFICATE)
            val d = KatrineDialogue(p)
            d.open(NPC(642))           // the player says "Hey."
            d.handle(0, 0)             // "Hey."
            d.handle(0, 0)             // the trade offered
            d.handle(0, 1)             // "Can you get me the Phoenix Gang's half...?"
            d.handle(0, 0)             // Katrine agrees
            d.handle(0, 0)             // the trade
            assertEquals(1, count(p, 11173)); assertEquals(1, count(p, 11174))
        }
    }
}
