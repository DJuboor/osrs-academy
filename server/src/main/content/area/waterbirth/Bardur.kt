package content.area.waterbirth

import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Bardur, in the dead end south of the Waterbirth dungeon's way to the Kings (1850,4392 on the dungeon's second level):
 * a Fremennik warrior who fights the Dagannoth fledgelings there without end and eats sharks when hurt. To a player who
 * passed the Fremennik Trials he gives a cooked shark for a Fremennik blade, shield or helm; to an outerlander, nothing.
 * Dialogue: the OSRS transcript (`Transcript:Bardur`, before The Fremennik Exiles), which is 2009's.
 */
class Bardur : InteractionListener {
    override fun defineListeners() {
        on(NPCs.BARDUR_2879, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, BardurDialogue(), node as NPC)
            return@on true
        }
        // the three pieces he takes, and anything else he turns down (one listener: no other registers on Bardur)
        onUseAnyWith(IntType.NPC, NPCs.BARDUR_2879) { player, used, with ->
            val label = when {
                !isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS) -> "outerlander_gift"
                used.id in WANTED -> "trade"
                else -> "other_item"
            }
            if (used.id in WANTED) setAttribute(player, OFFERED, used.id)
            openDialogue(player, BardurDialogue(label), with as NPC)
            return@onUseAnyWith true
        }
    }

    companion object {
        val WANTED = intArrayOf(Items.FREMENNIK_BLADE_3757, Items.FREMENNIK_SHIELD_3758, Items.FREMENNIK_HELM_3748)
        const val OFFERED = "bardur:offered"

        /** The piece given for a cooked shark: true if the trade happened. */
        fun trade(player: Player, item: Int): Boolean {
            if (item !in WANTED || !isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)) return false
            if (!removeItem(player, item)) return false
            addItemOrDrop(player, Items.SHARK_385)
            return true
        }
    }
}

class BardurDialogue(private val start: String = "talk") : DialogueLabeller() {
    private fun name(player: Player) = content.quest.thefremenniktrials.FremennikName.of(player)

    override fun addConversation() {
        exec { player, _ ->
            when {
                start != "talk" -> loadLabel(player, start)
                isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS) -> loadLabel(player, "fremennik")
                else -> loadLabel(player, "outerlander")
            }
        }

        label("outerlander")
        npc(ChatAnim.ANGRY, "Ah! Outerlander! Do not interrupt me in my business! I must cull these fiends!")
        player(ChatAnim.ASKING, "What are you doing down here?")
        npc(ChatAnim.ANGRY, "Only an outerlander would ask such a question! Is it not obvious what I am doing?")
        npc(ChatAnim.ANGRY, "I kill the daggermouths for glory and for sport! When I have had my fill, I move on to the daggermouths' lair!")
        player(ChatAnim.HALF_GUILTY, "Erm... okay then. I'll leave you to it.")
        goto("end")

        label("outerlander_gift")
        npc(ChatAnim.ANGRY, "I do not trust you outerlander, I will not accept your gifts, no matter what your intention...")
        goto("end")

        label("fremennik")
        player(ChatAnim.FRIENDLY, "Hello there Bardur. How's it going?")
        npc(ChatAnim.HAPPY, "I have been here all the long day, slaughtering the daggermouth spawns so that none may pass!")
        npc(ChatAnim.HAPPY, "My sword arm grows weary, and the blood of my foes hangs heavy upon my clothing!")
        player(ChatAnim.ASKING, "Can you tell me anything about the caves down here?")
        npc(ChatAnim.HAPPY, "Aye, that I can ${name(player!!)}! Yonder lies the lair of the daggermouth kings, the three beasts of legend!")
        npc(ChatAnim.HAPPY, "I train my skills upon its foul brood, to prepare myself for the fight ahead!")
        player(ChatAnim.ASKING, "Okay, thanks Bardur. Do you have any food with you?")
        npc(ChatAnim.ASKING, "Ah, you did not come prepared ${name(player!!)}?")
        npc(ChatAnim.NEUTRAL, "I have nothing to spare, but my equipment grows weaker under the onslaught of the dagger-mouth spawns!")
        npc(ChatAnim.NEUTRAL, "I will trade you a finely cooked shark if you have a replacement for my helm, my shield or my blade...")
        npc(ChatAnim.NEUTRAL, "Give me any equipment you wish to trade, and I will pay you a shark for it.")
        goto("end")

        label("trade")
        npc(ChatAnim.HAPPY, "Ah, just what I was looking for! You wish to trade me that for a cooked shark?")
        options(
            DialogueOption("traded", "YES", skipPlayer = true),
            DialogueOption("kept", "NO", skipPlayer = true),
            title = "Trade with Bardur?"
        )

        label("traded")
        exec { player, _ ->
            val item = getAttribute(player, Bardur.OFFERED, -1)
            removeAttribute(player, Bardur.OFFERED)
            if (!Bardur.trade(player, item)) loadLabel(player, "end")
        }
        npc(ChatAnim.HAPPY, "Ah, this will serve me well as a backup! My thanks to you ${name(player!!)}, I trust we will one day sing songs together of glorious battles in the Rellekka longhall!")
        goto("end")

        label("kept")
        exec { player, _ -> removeAttribute(player, Bardur.OFFERED) }
        npc(ChatAnim.NEUTRAL, "As you wish, ${name(player!!)} My weapons have lasted me this long, I will keep my trust in them yet.")
        goto("end")

        label("other_item")
        npc(ChatAnim.NEUTRAL, "No ${name(player!!)}, I will trade you my finely cooked shark for a trusty Fremennik blade, a sturdy Fremennik helm, or a mighty Fremennik shield...")
        npc(ChatAnim.ANNOYED, "I have no interest in that... thing... you are trying to offload on me.")

        label("end")
    }
}

/** Bardur's endless fight: when no player keeps him busy he takes on the nearest fledgeling, and he eats a shark when hurt. */
class BardurBehavior : NPCBehavior(NPCs.BARDUR_2879) {
    override fun tick(self: NPC): Boolean {
        if (self.isActive && !DeathTask.isDead(self)) {
            if (self.skills.lifepoints < self.skills.maximumLifepoints / 2 && getWorldTicks() >= getAttribute(self, ATE, 0)) {
                setAttribute(self, ATE, getWorldTicks() + EAT_DELAY)
                self.animate(EAT)
                self.skills.heal(SHARK_HEAL)
            }
            if (!self.inCombat() && getWorldTicks() % 5 == 0) {
                findLocalNPCs(self, intArrayOf(NPCs.DAGANNOTH_FLEDGELING_2880), 8)
                    .filter { it.isActive && !DeathTask.isDead(it) }
                    .minByOrNull { it.location.getDistance(self.location) }
                    ?.let { self.attack(it) }
            }
        }
        return true
    }

    override fun shouldIgnoreMultiRestrictions(self: NPC, victim: Entity): Boolean = victim is NPC

    companion object {
        const val ATE = "bardur:ate"
        const val EAT_DELAY = 5
        const val SHARK_HEAL = 20
        val EAT = Animation(829)
    }
}

/** The fledgelings fight Bardur back and never pick on a player (2009: "they're too busy with Bardur"). */
class DagannothFledgelingBehavior : NPCBehavior(NPCs.DAGANNOTH_FLEDGELING_2880) {
    override fun tick(self: NPC): Boolean {
        if (self.isActive && !self.inCombat() && getWorldTicks() % 5 == 2) {
            findLocalNPC(self, NPCs.BARDUR_2879)?.takeIf { it.isActive && it.location.getDistance(self.location) <= 8 }?.let { self.attack(it) }
        }
        return true
    }

    override fun shouldIgnoreMultiRestrictions(self: NPC, victim: Entity): Boolean = victim is NPC
}
