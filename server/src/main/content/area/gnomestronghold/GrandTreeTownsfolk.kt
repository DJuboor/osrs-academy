package content.area.gnomestronghold

import content.minigame.gnomecooking.GCCompletionDialogue
import content.minigame.gnomecooking.GC_BASE_ATTRIBUTE
import content.minigame.gnomecooking.GC_JOB_COMPLETE
import content.minigame.gnomecooking.GC_JOB_ORDINAL
import content.minigame.gnomecooking.GnomeCookingJob
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item

/**
 * The Grand Tree's shopkeepers, the restaurant's waiter, Aluft Aloft's two delivery gnomes and the couple at dinner,
 * word for word from their OSRS wiki transcripts (archive/online/osrs/transcripts-npcs). Five of them are Gnome
 * Restaurant customers: a delivery owed to them is handed over first, as the generic talk listener does.
 */
class GrandTreeTownsfolk : InteractionListener {
    companion object {
        const val HUDO = 600
        const val ROMETTI = 601
        const val GULLUCK = 602
        const val HECKEL_FUNCH = 603
        const val GNOME_WAITER = 851
        const val TIMBLE = 4573
        const val SPANG = 4575
        const val PERRDUR = 4587
        const val DALILA = 4588
        const val GIANT_FROG_LEGS = 4517

        /** A gnome food delivery owed to this NPC: handed over instead of the talk. */
        fun delivery(player: Player, npc: NPC): Boolean {
            val ordinal = player.getAttribute("$GC_BASE_ATTRIBUTE:$GC_JOB_ORDINAL", -1)
            if (ordinal == -1) return false
            val job = GnomeCookingJob.values()[ordinal]
            if (npc.id != job.npc_id || player.getAttribute("$GC_BASE_ATTRIBUTE:$GC_JOB_COMPLETE", false)) return false
            player.dialogueInterpreter.open(GCCompletionDialogue(job))
            return true
        }
    }

    override fun defineListeners() {
        val talk = mapOf<Int, () -> DialogueLabeller>(
            HUDO to ::HudoDialogue, ROMETTI to ::RomettiDialogue, GULLUCK to ::GulluckDialogue,
            HECKEL_FUNCH to ::HeckelFunchDialogue, GNOME_WAITER to ::GnomeWaiterDialogue, TIMBLE to ::TimbleDialogue,
            SPANG to ::SpangDialogue, PERRDUR to ::DinnerCoupleDialogue, DALILA to ::DinnerCoupleDialogue
        )
        for ((id, make) in talk) {
            on(id, IntType.NPC, "talk-to") { player, node ->
                val npc = node as NPC
                if (!delivery(player, npc)) DialogueLabeller.open(player, make(), npc)
                true
            }
        }
    }
}

class HudoDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.FRIENDLY, "Hello there.")
        exec { player, _ -> if (inInventory(player, GrandTreeTownsfolk.GIANT_FROG_LEGS)) loadLabel(player, "legs") }
        npc(ChatAnim.OLD_HAPPY, "Hello there traveller. Would you like some groceries? I have a large selection.")
        goto("menu")
        label("menu")
            options(DialogueOption("no", "No thank you."), DialogueOption("look", "I'll have a look."))
        label("no")
            npc(ChatAnim.OLD_NORMAL, "No problem.")
        label("look")
            npc(ChatAnim.OLD_HAPPY, "Great stuff.")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("legs")
            npc(ChatAnim.OLD_NORMAL, "Hello there traveller. Would you like...")
            npc(ChatAnim.OLD_DISTRESSED, "Great Guthix! Where did you get those giant frogs' legs? They're enormous!")
            npc(ChatAnim.OLD_HAPPY, "Are you selling them? I'll give you 1000gp for all the frogs' legs you have!")
            options(DialogueOption("keep", "They're not for sale."), DialogueOption("sell", "Yes, that's reasonable."))
        label("keep")
            npc(ChatAnim.OLD_SAD, "Oh well.  Would you like to buy any groceries?")
            goto("menu")
        label("sell")
            exec { player, _ ->
                val n = amountInInventory(player, GrandTreeTownsfolk.GIANT_FROG_LEGS)
                if (n > 0 && removeItem(player, Item(GrandTreeTownsfolk.GIANT_FROG_LEGS, n))) platform.market.CoinFlow.pay(player, "npc_trades", 1000)
            }
            npc(ChatAnim.OLD_HAPPY, "A pleasure doing business with you.  Now do you need any groceries?")
            goto("menu")
    }
}

class RomettiDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.FRIENDLY, "Hello.")
        npc(ChatAnim.OLD_HAPPY, "Hello traveller. Have a look at my latest range of gnome fashion. Rometti is the ultimate label in gnome high society.")
        player(ChatAnim.HALF_ROLLING_EYES, "Really.")
        npc(ChatAnim.OLD_HAPPY, "Pastels are all the rage this season.")
        options(DialogueOption("no", "I've no time for fashion."), DialogueOption("look", "OK then, let's have a look."))
        label("no")
            npc(ChatAnim.OLD_NOT_INTERESTED, "Hmm... I did wonder.")
        label("look")
            exec { player, npc -> openNpcShop(player, npc.id) }
    }
}

class GulluckDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.FRIENDLY, "Hello.")
        npc(ChatAnim.OLD_HAPPY, "Good day brave adventurer! Could I interest you in my fine selection of weapons?")
        options(DialogueOption("look", "I'll take a look."), DialogueOption("no", "No thanks."))
        label("look")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("no")
            npc(ChatAnim.OLD_ANGRY1, "Grrrr!")
    }
}

class HeckelFunchDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.FRIENDLY, "Hello there.")
        npc(ChatAnim.OLD_HAPPY, "Good day to you my friend, a beautiful one at that. Would you like some groceries? I have all sorts. Alcohol also, if you're partial to a drink.")
        options(DialogueOption("no", "No thank you."), DialogueOption("look", "I'll have a look."))
        label("no")
            npc(ChatAnim.OLD_NORMAL, "Ahh well, all the best to you.")
        label("look")
            npc(ChatAnim.OLD_HAPPY, "There's a good human.")
            exec { player, npc -> openNpcShop(player, npc.id) }
    }
}

class GnomeWaiterDialogue : DialogueLabeller() {
    companion object {
        /** Hand-made and premade gnome cuisine both count: the waiter only points the seller to the chefs. */
        private val DISHES = listOf("batta", "crunchies", "chocolate bomb", "tangled toad", "worm hole", "veg ball",
            "fruit blast", "pineapple punch", "wizard blizzard", "short green guy", "drunk dragon", "choc saturday", "blurberry special")
        fun holdsGnomeFood(player: Player) = player.inventory.toArray().any { item ->
            item != null && DISHES.any { item.name.lowercase().contains(it) }
        }
    }

    override fun addConversation() {
        val p = player ?: return
        val title = if (p.appearance.isMale) "sir" else "madam"
        player(ChatAnim.FRIENDLY, "Hello.")
        npc(ChatAnim.OLD_HAPPY, "Hello $title, can I tempt you with any of the dishes on our new menu?")
        options(
            DialogueOption("look", "I'll take a look."),
            DialogueOption("no", "Not really."),
            DialogueOption("sell", "Actually I'd like to sell some dishes.", optionIf = { player, _ -> holdsGnomeFood(player) })
        )
        label("look")
            npc(ChatAnim.OLD_NORMAL, "I hope you like what you see. Although all these premade dishes are good to eat - they were made by the last human assistant chef. He wasn't up to Chef's exacting standards - and you may find that they will",
                "not be accepted by some people as the 'real' thing.")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("no")
            npc(ChatAnim.OLD_NORMAL, "That's your choice $title, enjoy your stay.")
        label("sell")
            npc(ChatAnim.OLD_NORMAL, "Mr Gianne is the one to talk to if you want to sell any dishes you've made yourself. He is the owner and head chef of this establishment. If on the other hand you are more interested in making food to deliver, which can",
                "be quite lucrative, you should talk to Mr Giannes son Aluft Gianne jnr. Just don't call him Lufty, he doesn't like it.")
            player(ChatAnim.FRIENDLY, "Thank you.")
    }
}

class TimbleDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_HAPPY, "Good Day, how can I help you?")
        player(ChatAnim.HALF_ASKING, "I was just wondering what you were up to.")
        npc(ChatAnim.OLD_HAPPY, "I work for Aluft Aloft Gnome Food Delivery Service. It's a growing business you know. We get more customers every day!")
        player(ChatAnim.ASKING, "So do you have any spare jobs then?")
        npc(ChatAnim.OLD_NORMAL, "Aluft Gianne jnr. is in charge - he'll be able to help you.")
        player(ChatAnim.FRIENDLY, "Thanks.")
        npc(ChatAnim.OLD_HAPPY, "Have a nice day.")
    }
}

class SpangDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_SAD, "I hate this job. All the other staff are so happy all the time. It depresses me.")
        player(ChatAnim.ASKING, "Why don't you get a new job?")
        npc(ChatAnim.OLD_SAD, "I can't find any other work. I wanted to be a Gnomeball player but I wasn't big enough.")
        player(ChatAnim.HALF_GUILTY, "That's a shame. I'd better let you get on with your work.")
        npc(ChatAnim.OLD_NOT_INTERESTED, "OK, whatever.")
        player(ChatAnim.HALF_ASKING, "Aren't you going to wish me a nice day?")
        npc(ChatAnim.OLD_NOT_INTERESTED, "Have a day. It can be nice if you can be bothered. I know I can't.")
        player(ChatAnim.HALF_ROLLING_EYES, " ... nice.")
    }
}

/** Perrdur and Dalila at their anniversary dinner: the same conversation whichever of them is spoken to. */
class DinnerCoupleDialogue : DialogueLabeller() {
    override fun addConversation() {
        val him = GrandTreeTownsfolk.PERRDUR
        val her = GrandTreeTownsfolk.DALILA
        npc(ChatAnim.OLD_HAPPY, her, "Ooh, lovely view, dear.")
        npc(ChatAnim.OLD_NORMAL, him, "Yes dear.")
        npc(ChatAnim.OLD_NORMAL, her, "I hope the food's better here than it was last time.")
        npc(ChatAnim.OLD_NORMAL, him, "I'm sure it will be, dear.")
        player(ChatAnim.HALF_ASKING, "Sorry to disturb you, but what are you two doing here?")
        npc(ChatAnim.OLD_HAPPY, her, "Perrdur and I are having a nice romantic dinner, aren't we dear?")
        npc(ChatAnim.OLD_HAPPY, her, "We are celebrating the anniversary of our marriage, aren't we dear?")
        npc(ChatAnim.OLD_NORMAL, him, "Yes dear.")
        npc(ChatAnim.OLD_HAPPY, her, "And we are having a very enjoyable time, aren't we dear?")
        npc(ChatAnim.OLD_NORMAL, him, "Yes dear.")
        player(ChatAnim.HALF_ROLLING_EYES, "Clearly. I'll let you two lovebirds carry on, then.")
    }
}
