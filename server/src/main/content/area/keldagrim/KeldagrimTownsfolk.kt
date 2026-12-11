package content.area.keldagrim

import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.tools.RandomFunction

/**
 * The Keldagrim folk The Giant Dwarf and Forgettable Tale have no part for, word for word from their OSRS wiki
 * transcripts (archive/online/osrs/transcripts-npcs). Vigr, Randivor, Hervi and Gulldamar hand out the Giant Dwarf's
 * minitasks first; their own talk is reached through [answer] from that listener.
 */
class KeldagrimTownsfolk : InteractionListener {
    companion object {
        const val GNOME_TRAVELLER_MALE = 2138
        const val GNOME_TRAVELLER_FEMALE = 2139
        const val VIGR = 2151
        const val WEMUND = 2155
        const val RANDIVOR = 2156
        const val HERVI = 2157
        const val GULLDAMAR = 2159
        const val HEGIR = 2188
        const val HAERA = 2189
        const val MYNDILL = 2197
        const val TOMBAR = 2199
        const val AUDMANN = 2201

        /** The minitask givers' own talk (Talk-to after the minitask offer): true when one was opened. */
        fun answer(player: Player, npc: NPC): Boolean {
            val dialogue: DialogueLabeller = when (npc.id) {
                VIGR -> VigrDialogue()
                RANDIVOR -> RandivorDialogue()
                HERVI -> HerviDialogue()
                GULLDAMAR -> GulldamarDialogue()
                else -> return false
            }
            DialogueLabeller.open(player, dialogue, npc)
            return true
        }
    }

    override fun defineListeners() {
        on(intArrayOf(GNOME_TRAVELLER_MALE, GNOME_TRAVELLER_FEMALE), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GnomeTravellerDialogue(node.id == GNOME_TRAVELLER_FEMALE), node as NPC); true
        }
        on(WEMUND, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, WemundDialogue(), node as NPC); true }
        on(HEGIR, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, HegirDialogue(), node as NPC); true }
        on(HAERA, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, HaeraDialogue(), node as NPC); true }
        on(MYNDILL, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MyndillDialogue(), node as NPC); true }
        on(TOMBAR, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, TombarDialogue(), node as NPC); true }
        on(AUDMANN, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, AudmannDialogue(), node as NPC); true }
    }
}

/** The two gnomes in the Consortium's square; the other one chips in. */
class GnomeTravellerDialogue(private val female: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (female) "female" else "male") }
        label("male")
            player(ChatAnim.FRIENDLY, "Hello there! What're you doing in the city?")
            npc(ChatAnim.OLD_NORMAL, KeldagrimTownsfolk.GNOME_TRAVELLER_MALE, "Why do you want to know?")
            player(ChatAnim.HALF_ASKING, "I was just wondering, I thought this was a dwarven city, not a gnome city.")
            npc(ChatAnim.OLD_NORMAL, KeldagrimTownsfolk.GNOME_TRAVELLER_MALE, "It's not a human city either, but you're here all the same.")
            player(ChatAnim.NEUTRAL, "Fair point.")
            npc(ChatAnim.OLD_NORMAL, KeldagrimTownsfolk.GNOME_TRAVELLER_MALE, "Anyway, we're here to do some business with one of the companies of the Consortium. Getting supplies for our people back at, er, the Grand Tree.")
            player(ChatAnim.ASKING, "What kind of special supplies do the dwarves have that you need then?")
            npc(ChatAnim.OLD_SNEAKY, KeldagrimTownsfolk.GNOME_TRAVELLER_MALE, "Oh, nothing special, nothing special I assure you... it's just that the dwarves have everything in large supplies.")
        label("female")
            player(ChatAnim.FRIENDLY, "Hello there mister gnome!")
            npc(ChatAnim.OLD_ANGRY1, KeldagrimTownsfolk.GNOME_TRAVELLER_FEMALE, "Miss gnome to you, thank you.")
            player(ChatAnim.HALF_GUILTY, "Oh, sorry about that... So what are you doing in fair Keldagrim?")
            npc(ChatAnim.OLD_NOT_INTERESTED, KeldagrimTownsfolk.GNOME_TRAVELLER_FEMALE, "Fair? Hardly...")
            npc(ChatAnim.OLD_NORMAL, KeldagrimTownsfolk.GNOME_TRAVELLER_FEMALE, "We are the companions of the leader of our expedition. We have come here to bargain for much needed supplies for our people.")
            player(ChatAnim.ASKING, "Oh yes, where are you from?")
            npc(ChatAnim.OLD_DISTRESSED, KeldagrimTownsfolk.GNOME_TRAVELLER_FEMALE, "Ehm... from Tree Gnome Village.")
            npc(ChatAnim.OLD_ANGRY1, KeldagrimTownsfolk.GNOME_TRAVELLER_MALE, "The Grand Tree!")
            npc(ChatAnim.OLD_NORMAL, KeldagrimTownsfolk.GNOME_TRAVELLER_FEMALE, "Oh yes, sorry, that's what I meant to say.")
    }
}

class VigrDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_ANGRY1, "What do you want, human?")
        player(ChatAnim.HALF_ASKING, "Ehm, anything on offer?")
        npc(ChatAnim.OLD_ANGRY1, "Can you wield a warhammer? If not, then go away.")
        options(DialogueOption("shop", "Of course I can."), DialogueOption("wont", "I can, but I won't."))
        label("shop")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("wont")
            npc(ChatAnim.OLD_NOT_INTERESTED, "Yeah, right.")
    }
}

class WemundDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_HAPPY, "What can I interest you in? Need any pipes? I make very sturdy pipes.")
        player(ChatAnim.HALF_ASKING, "No, not really... what kind of shop is this anyway?")
        npc(ChatAnim.OLD_NORMAL, "Why, it's Wemund's Wrench Warehouse. Wemund, that's me.")
        npc(ChatAnim.OLD_NORMAL, "I don't really sell just wrenches, you know, I sell anything related to the maintenance of dwarven steam machines.")
        npc(ChatAnim.OLD_NORMAL, "Sometimes I do repair work as well. Or I send my assistant.")
        player(ChatAnim.ASKING, "Who's he then?")
        npc(ChatAnim.OLD_CALM_TALK1, "Oh, he's right over there... used to work in the mines to the south, poor lad. Made a bit of a mess of things I believe.")
        npc(ChatAnim.OLD_HAPPY, "So what'll it be then? Got any ship engines to repair?")
        player(ChatAnim.NEUTRAL, "Thanks, but I don't think your services are required.")
    }
}

class RandivorDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_HAPPY, "Welcome to my stall! Come and buy some tasty bread, freshly baked just 2 months ago!")
        options(DialogueOption("shop", "Sounds delicious!"), DialogueOption("pass", "I think I'll pass."))
        label("shop")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("pass")
    }
}

class HerviDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_NORMAL, "Greetings, human... can I interest you in some fine gems?")
        options(DialogueOption("shop", "Show me the wares!"), DialogueOption("no", "No thanks."))
        label("shop")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("no")
    }
}

class GulldamarDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_HAPPY, "Finest silver in all of Keldagrim, come and see!")
        options(DialogueOption("shop", "Right, what do you have?"), DialogueOption("no", "Not interested, thanks.", "No thanks."))
        label("shop")
            npc(ChatAnim.OLD_NORMAL, "Silver, what else!")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("no")
    }
}

/** Hegir at his door, Haera inside: whichever the player speaks to, both of them answer. */
class HegirDialogue : DialogueLabeller() {
    override fun addConversation() {
        val h = KeldagrimTownsfolk.HEGIR
        val w = KeldagrimTownsfolk.HAERA
        val name = player?.username ?: ""
        player(ChatAnim.ASKING, "Hello, can I ask you a question?")
        npc(ChatAnim.OLD_NORMAL, h, "Oh yes, young fellow? Yes, what do you want?")
        npc(ChatAnim.OLD_ANGRY1, w, "Who's that you're talking to Hegir?")
        npc(ChatAnim.OLD_NORMAL, h, "Let me see, he appears to be a human of some sort.")
        npc(ChatAnim.OLD_NORMAL, h, "What was your name again, human?")
        player(ChatAnim.NEUTRAL, "$name.")
        npc(ChatAnim.OLD_NORMAL, h, "It's $name!")
        npc(ChatAnim.OLD_ANGRY1, w, "Well ask him what he wants then!")
        npc(ChatAnim.OLD_NORMAL, h, "What do you want, human?")
        player(ChatAnim.HALF_ASKING, "Errr... I don't know... A quest, maybe?")
        npc(ChatAnim.OLD_NORMAL, h, "He says he's looking for his quest!")
        npc(ChatAnim.OLD_ANGRY1, w, "What makes him think he lost his quest in here?")
        npc(ChatAnim.OLD_NORMAL, h, "What makes you think you lost your quest in here?")
        player(ChatAnim.HALF_ROLLING_EYES, "No no, I mean, do you have a task of some sort for me?")
        npc(ChatAnim.OLD_NORMAL, h, "Now he says he wants a task!")
        npc(ChatAnim.OLD_ANGRY3, w, "Stop talking to that human and get back in here before I have a task for you!")
        npc(ChatAnim.OLD_DISTRESSED, h, "No need to talk to me like that, Haera.")
        npc(ChatAnim.OLD_ANGRY3, w, "I'll talk to you in whatever way I like!")
        player(ChatAnim.HALF_GUILTY, "I think I hear someone calling my name in the distance...")
    }
}

class HaeraDialogue : DialogueLabeller() {
    override fun addConversation() {
        val h = KeldagrimTownsfolk.HEGIR
        val w = KeldagrimTownsfolk.HAERA
        npc(ChatAnim.OLD_ANGRY1, w, "What are you doing in our home?")
        player(ChatAnim.NEUTRAL, "I just came to ask you a question.")
        npc(ChatAnim.OLD_ANGRY1, w, "Hegir, why did you let this human into our home?")
        npc(ChatAnim.OLD_DISTRESSED, h, "I didn't let him in, he let himself in!")
        npc(ChatAnim.OLD_ANGRY3, w, "Now what do you want, human? Speak up, speak up!")
        player(ChatAnim.HALF_GUILTY, "I ehm, just wanted some information.")
        npc(ChatAnim.OLD_ANGRY1, w, "Well go ask someone else instead of barging into people's homes!")
        npc(ChatAnim.OLD_NORMAL, h, "There's no need to be rude to the human, Haera dear.")
        npc(ChatAnim.OLD_ANGRY3, w, "Now don't you dear me. I'll do whatever I please.")
        player(ChatAnim.HALF_GUILTY, "I think this is my cue to leave...")
    }
}

class MyndillDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_NORMAL, "Hello there, human.")
        goto("menu")
        label("menu")
            options(
                DialogueOption("news", "Do you have any news?"),
                DialogueOption("quests", "Do you have any quests?"),
                DialogueOption("bye", "See you later!")
            )
        label("news")
            exec { player, _ -> if (isQuestComplete(player, Quests.THE_GIANT_DWARF)) loadLabel(player, "news-after") }
            npc(ChatAnim.OLD_NORMAL, "Well, I heard some human knocked over the statue of King Alvis recently. You know anything about that?")
            player(ChatAnim.HALF_GUILTY, "Hey, it wasn't my fault! I was just travelling on the boat!")
            goto("menu")
        label("news-after")
            npc(ChatAnim.OLD_DISTRESSED, "The Red Axe has departed the city recently. Ill omens.")
            player(ChatAnim.ASKING, "How is that? Do you know anything about this?")
            npc(ChatAnim.OLD_NORMAL, "No, it's just that no company has ever willingly left the Consortium before.")
            player(ChatAnim.ASKING, "Companies have been forced out of the Consortium then?")
            npc(ChatAnim.OLD_NORMAL, "Oh yes. It hasn't happened for a long while now, but sometimes a company goes bankrupt. Or the value of the company becomes so low that it's relegated to being a minor company.")
            player(ChatAnim.NEUTRAL, "I see, thank you.")
            goto("menu")
        label("quests")
            exec { player, _ ->
                if (!isQuestStarted(player, Quests.THE_GIANT_DWARF) || isQuestComplete(player, Quests.THE_GIANT_DWARF)) loadLabel(player, "quests-none")
            }
            npc(ChatAnim.OLD_NORMAL, "Weren't you on a quest yourself right now? Something to do with... knocking over a statue?")
            player(ChatAnim.HALF_GUILTY, "Oh yes, you're right...")
            goto("menu")
        label("quests-none")
            npc(ChatAnim.OLD_CALM_TALK1, "Let me think for a moment...")
            npc(ChatAnim.OLD_NORMAL, "No, I have nothing that I could possible want doing. Try the shops or the market instead.")
            goto("menu")
        label("bye")
            npc(ChatAnim.OLD_HAPPY, "Perhaps!")
    }
}

class TombarDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HALF_ASKING, "Say, aren't you a bit tall for a dwarf?")
        npc(ChatAnim.OLD_NOT_INTERESTED, "Was there anything in particular you wanted?")
        options(
            DialogueOption("quest", "I'd like a quest please."),
            DialogueOption("talk", "No, I just like talking to strangers.")
        )
        label("quest")
            npc(ChatAnim.OLD_NORMAL, "I have nothing to do for you, I'm afraid. Ask around town, though, there are always people who need some work done around here.")
        label("talk")
            npc(ChatAnim.OLD_ANGRY1, "Well I don't.")
    }
}

class AudmannDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_NOT_INTERESTED, "Oh, don't bother me human.")
        player(ChatAnim.ASKING, "Why not? What's wrong?")
        npc(ChatAnim.OLD_ANGRY1, "You are wrong, human. Your attire is outrageous. Your presence is obnoxious.")
        player(ChatAnim.HALF_ASKING, "What? What are you saying?")
        npc(ChatAnim.OLD_ANGRY1, "I'm saying you're in my way.")
    }
}

/** Hegir and Haera bicker in their house now and then: her line first, his answer a moment later. */
class HegirHaeraBehavior : NPCBehavior(KeldagrimTownsfolk.HAERA) {
    companion object {
        private val HAERA_LINES = arrayOf("That's the last straw!", "Do your chores!", "Useless... completely useless.",
            "Don't talk to me like that!", "You're no good!", "I'm warning you, Hegir!")
        private val HEGIR_LINES = arrayOf("No need to shout!", "Calm down dear.", "I don't see why.",
            "Yes you did!", "I did not!", "What did you do that for?")
        private const val NEXT = "keldagrim:bicker-next"
    }

    override fun tick(self: NPC): Boolean {
        val now = getWorldTicks()
        val next = getAttribute(self, NEXT, 0)
        if (next == 0) { setAttribute(self, NEXT, now + RandomFunction.random(20, 60)); return true }
        if (now < next) return true
        setAttribute(self, NEXT, now + RandomFunction.random(30, 90))
        sendChat(self, HAERA_LINES.random())
        findLocalNPC(self, KeldagrimTownsfolk.HEGIR)?.let { sendChat(it, HEGIR_LINES.random(), 3) }
        return true
    }
}
