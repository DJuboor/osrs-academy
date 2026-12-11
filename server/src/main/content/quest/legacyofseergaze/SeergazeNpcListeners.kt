package content.quest.legacyofseergaze

import content.quest.legacyofseergaze.LegacyOfSeergaze.Companion as Q
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/** Talk-to and show-item on the people only this quest has (ids 7664 to 7681, added in its 2008 update). */
class SeergazeNpcListeners : InteractionListener {
    override fun defineListeners() {
        on(MERCENARY, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MercenaryDialogue(seergazeName(player)), node as NPC)
            return@on true
        }
        on(IVAN, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, IvanSeergazeDialogue(seergazeName(player)), node as NPC)
            return@on true
        }
        on(FLAYGIAN, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, FlaygianDialogue(seergazeName(player)), node as NPC)
            return@on true
        }
        on(intArrayOf(MEKRITUS, ANDIESS, KAEL), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, FighterDialogue(node.id), node as NPC)
            return@on true
        }
        on(intArrayOf(SAFALAAN_EXP, ANDIESS_EXP, KAEL_EXP), IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (!SeergazeScenes.owned(npc, player)) {
                sendMessage(player, "They seem busy.") // written here
                return@on true
            }
            DialogueLabeller.open(player, ExpeditionDialogue(seergazeName(player), npc.id), npc)
            return@on true
        }
        on(intArrayOf(ANDIESS_BODY, KAEL_BODY, SAFALAAN_BODY), IntType.NPC, "hidden") { player, node ->
            val npc = node as NPC
            if (!SeergazeScenes.owned(npc, player)) return@on true
            openDialogue(player, ScareDialogue(seergazeName(player), npc.id, if (player.isMale) "him" else "her"), npc)
            return@on true
        }
        // the hideout's other bunk beds
        on(intArrayOf(17668, 17669), IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "Your search reveals little more than a few personal items.")
            return@on true
        }
        onUseWith(IntType.NPC, Q.SICKLE_B, FLAYGIAN) { player, _, with ->
            openDialogue(player, FlaygianShowDialogue(seergazeName(player), true), with as NPC)
            return@onUseWith true
        }
        onUseAnyWith(IntType.NPC, FLAYGIAN) { player, used, with ->
            if (used.id == Q.SICKLE_B) return@onUseAnyWith false
            if (Q.stage(player) != Q.MAKE_CHAIN) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseAnyWith true
            }
            openDialogue(player, FlaygianShowDialogue(seergazeName(player), false), with as NPC)
            return@onUseAnyWith true
        }
    }
}

/**
 * Talk-to on Ivan's In Aid forms (3535, 3536), which no earlier quest registers. The other people this quest shares
 * (Veliaf 1569 and 3539, Ivan 1574, the hideout's Safalaan 4713, Vertida 4709) are registered by their earlier quest,
 * whose listener calls [SeergazeHooks.talk] first.
 */
class SeergazeSharedListeners : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(3535, 3536), IntType.NPC, "talk-to") { player, node ->
            if (!SeergazeHooks.talk(player, node as NPC)) sendMessage(player, "They seem busy.")
            return@on true
        }
    }
}

/** What another quest's listener on a shared person calls first; true when Legacy of Seergaze took the conversation. */
object SeergazeHooks {
    @JvmStatic fun talk(player: Player, npc: NPC): Boolean {
        val at = Q.stage(player)
        val name = seergazeName(player)
        when (npc.id) {
            VELIAF, VELIAF_BDR -> {
                if (at < Q.ARRIVED) return false
                DialogueLabeller.open(player, VeliafSeergazeDialogue(name, if (player.isMale) "boy" else "girl"), npc)
            }
            1574, 3535, 3536 -> {
                if (at !in Q.ARRIVED until Q.FIELD_TEST && at < Q.COMPLETE) return false
                DialogueLabeller.open(player, IvanSeergazeDialogue(name), npc)
            }
            SAFALAAN -> {
                if (!SafalaanBaseDialogue.wants(player)) return false
                DialogueLabeller.open(player, SafalaanBaseDialogue(name), npc)
            }
            VERTIDA -> {
                // "Visiting Old Friends": Vertida on the promotion the player earned in The Darkness of Hallowvale
                if (at !in Q.GOT_CRATE until Q.COMPLETE) return false
                sendNPCDialogue(player, VERTIDA, "Congratulations on your promotion! You should be very proud!")
                addDialogueAction(player) { p, _ -> sendPlayerDialogue(p, "Oh I am, believe me!") }
            }
            else -> return false
        }
        return true
    }
}
