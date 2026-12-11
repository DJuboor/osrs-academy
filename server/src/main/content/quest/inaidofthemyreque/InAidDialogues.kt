package content.quest.inaidofthemyreque

import content.data.Quests
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.ASKED_HIDEOUT
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BANKER
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BANK_WALL_FIXED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BLESSED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BOARDS
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BOOTH_FIXED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.CELLAR_CLEAR
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.COMPLETE
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.DELIVERED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.ENCHANTED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.ESCORT
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FED_CHEST
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FIX_BANK
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FIX_FURNACE
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FIX_STORE
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.GADDERANKS_DEAD
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.KEY
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.MOULD
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.ROD
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.STARTED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.STOCKING
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.TELL_OTHERS
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.TITHE
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.TRAPDOOR_CLEAR
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.VELIAF_LEFT
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.WALL_FIXED
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item

/*
 * In Aid of the Myreque's people. Every line is the OSRS transcript's, word for word
 * (archive/online/osrs/transcripts-quests/Transcript_In Aid of the Myreque.wikitext), including its spellings.
 */

object InAidDialogues {
    const val FLORIN = 3550
    const val AUREL = 3541
    const val RAZVAN = 3564
    const val GABRIELA = 3557
    const val ELISABETA = 3540
    const val TEODOR = 3555
    const val CORNELIUS = 3568          // child of 3566, shown until he takes the bank
    const val CORNELIUS_BANKER = 3569   // child of 3567, behind the booth
    const val VELIAF = 1569
    const val RADIGAD = 1572
    const val POLMAFI = 1573
    const val IVAN = 1574
    const val DREZEL = 7707
    val SURVIVORS = intArrayOf(FLORIN, 3543, 3544, 3542, 3547, 3545, 3548, 3546, 3549)   // Florin, Luscion, Sergiu, Sorin, Ileana, Radu, Valeria, Grigore, Emilia
    val RAT_CATCHERS = intArrayOf(3563, RAZVAN, 3565)                                    // Vasile, Razvan, Luminata
    val BY_THE_FIRE = intArrayOf(3562, 3559, 3561, 3560)                                 // Simona, Calin, Nicoleta, Mihail
    val CHILDREN = intArrayOf(3551, 3552, 3553, 3554)                                    // Catalina, Ivan, Victor, Helena
    val CITIZENS = SURVIVORS + RAT_CATCHERS + BY_THE_FIRE + intArrayOf(ELISABETA, TEODOR, GABRIELA, 3566, 3567, CORNELIUS, CORNELIUS_BANKER)

    const val ATTR_FLORIN_CHEST = "/save:inaid:florin-chest"
    const val ATTR_AUREL_MET = "/save:inaid:aurel-met"          // bit 1 first greeting, bit 2 the "good job" greeting
    const val ATTR_DREZEL_ASKED = "/save:inaid:drezel-asked"    // bits for the three questions before "more information"

    /** DrezelMonumentDialogue asks here first: true when this quest has taken the conversation. */
    @JvmStatic fun drezel(player: Player, npc: NPC): Boolean {
        val stage = InAidOfTheMyreque.stage(player)
        if (stage < DELIVERED || stage >= COMPLETE) return false
        DialogueLabeller.open(player, DrezelIvandisDialogue(), npc)
        return true
    }

    /** The Myreque in the Hollows and in the cellar. False when this quest has nothing to say: In Search of the Myreque's talk follows. */
    @JvmStatic fun hideout(player: Player, npc: NPC): Boolean {
        val stage = InAidOfTheMyreque.stage(player)
        if (stage == 0 && !isQuestComplete(player, Quests.IN_SEARCH_OF_THE_MYREQUE) && !hasRequirement(player, Quests.IN_SEARCH_OF_THE_MYREQUE, false)) return false
        DialogueLabeller.open(player, when (npc.id) {
            VELIAF -> VeliafDialogue()
            RADIGAD, POLMAFI -> RadigadPolmafiDialogue()
            else -> IvanDialogue()
        }, npc)
        return true
    }
}

/** Talk-to for the town's people and the blood tithe. All of these ids are this quest's own. */
class InAidNpcListeners : InteractionListener {
    override fun defineListeners() {
        on(InAidDialogues.CITIZENS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CitizenDialogue(), node as NPC)
            return@on true
        }
        on(InAidDialogues.CHILDREN, IntType.NPC, "talk-to") { player, node ->
            sendNPCDialogue(player, node.id, "Sorry. I shouldn't talk to strangers.")
            return@on true
        }
        on(InAidDialogues.AUREL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, AurelDialogue(), node as NPC)
            return@on true
        }
        on(InAidDialogues.AUREL, IntType.NPC, "trade") { player, node ->
            if (InAidOfTheMyreque.shopOpen(player)) openNpcShop(player, node.id)
            else sendNPCDialogue(player, node.id, "I'm sorry my friend, but I cannot open a store which has no stock.")
            return@on true
        }
        // The tithe: Gadderanks (3516 draws 3517), the juvinates (3512, 3513 draw 3514, 3515), Wiskit and later Veliaf (3510 draws 3511, 3539)
        on(intArrayOf(3516, 3517), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, TitheDialogue(1), NPC(3517, node.location))
            return@on true
        }
        on(intArrayOf(3512, 3513, 3514, 3515), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, TitheDialogue(2), NPC(3514, node.location))
            return@on true
        }
        on(intArrayOf(3510, 3511, 3539), IntType.NPC, "talk-to") { player, node ->
            if (content.quest.legacyofseergaze.SeergazeHooks.talk(player, node as NPC)) return@on true // Legacy of Seergaze's Veliaf (3539)
            if (getVarbit(player, InAidOfTheMyreque.VB_TITHE) >= 2 || node.id == 3539) {
                if (InAidFights.fight(player) != null) sendNPCDialogue(player, 3539, "Fear not my friend! I will come to your aid!")
                else DialogueLabeller.open(player, VeliafStoreDialogue(), NPC(3539, node.location))
            } else DialogueLabeller.open(player, TitheDialogue(4), NPC(3511, node.location))
            return@on true
        }
        on(InAidFights.GADDERANKS_FIGHTING, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, InAidFights.GADDERANKS_FIGHTING, "Ha! We'll see about that!")
            return@on true
        }
        on(InAidFights.GADDERANKS_WOUNDED, IntType.NPC, "talk-to") { player, node ->
            val fight = InAidFights.fight(player)
            if (fight == null || fight.wounded != node) sendMessage(player, "He is in no state to talk to you.")
            else if (fight.foes.isNotEmpty()) sendMessage(player, "You should deal with the vampyres first.")
            else DialogueLabeller.open(player, GadderanksDyingDialogue(), node as NPC)
            return@on true
        }
    }
}

/**
 * The Myreque themselves. Veliaf, Radigad, Polmafi and Ivan are shared with In Search of the Myreque and the later
 * Myreque quests; this class holds nothing but their routing so it can be folded into whichever listener owns these
 * ids (call [InAidDialogues.hideout] first, and keep the use-with lines).
 */
class MyrequeHideoutTalk : InteractionListener {
    override fun defineListeners() {
        // talk-to on Veliaf, Radigad, Polmafi and Ivan belongs to In Search of the Myreque (MyrequeListeners), which asks hideout() first
        onUseWith(IntType.NPC, intArrayOf(InAidListeners.SILVTHRILL_ROD, InAidListeners.ENCHANTED_ROD) + InAidListeners.RODS_OF_IVANDIS, InAidDialogues.VELIAF) { player, used, with ->
            setAttribute(player, "inaid:rod-used", used.id)
            DialogueLabeller.open(player, VeliafDialogue(), with as NPC)
            return@onUseWith true
        }
        onUseAnyWith(IntType.NPC, InAidDialogues.IVAN) { player, used, with ->
            IvanDialogue.give(player, used.asItem(), with as NPC)
            return@onUseAnyWith true
        }
    }
}

/** Opening the locked gate: Florin, from behind it. */
class FlorinGateDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("The gate has been locked. Clearly the townspeople don't want visitors.")
        npc("Get out of it! You ain't comming in here to get our blood or our food!")
        player("What on earth makes you think I want your food or your blood?")
        npc("Hey! Don't try to sweet talk me. I know you want something! But we got nothing! Nothing!")
        npc("What blood we've got, we're keeping for ourselves! You can tell that stinking Vanstrom to go suck a cow's udder!")
        npc("And as for food, why we've barely got enough to feed ourselves. So you ain't having none!")
        goto("menu")
        label("menu")
            options(DialogueOption("place", "What is this place?"), DialogueOption("blood", "Why would I want your blood?"),
                DialogueOption("food", "Why would I want your food?"), DialogueOption("bye", "Ok, goodbye.", "Okay, goodbye."))
        label("place")
            npc("This is our town! We live here. It's called Burgh de Rott, and you ain't coming in!")
            player("Where did you all come from?")
            npc("We escaped from the vampyres. They had us trapped in Meiyerditch to drink our blood! Yuck!")
            player("What's Meiyerditch?")
            npc("As if you don't know! It's that dark city to the east where humans are kept like animals to feed those greedy evil vampyres!")
            player("Sounds like an awful place! Let me in and I'll help you!")
            npc("Yeah, okay then eh! No way! You can't trick me like that!")
            goto("menu")
        label("blood")
            npc("Your probably one of them stinking vampyres in disguise! You ain't coming in!")
            player("I don't want your blood!")
            npc("We don't care. You probably want our food then, so you ain't coming in!")
            goto("menu")
        label("food")
            npc("You probably want to eat it all and we ain't gonna let you!")
            player("But I don't want to eat your food. I'm plenty healthy enough!")
            npc("Well, that's as maybe, but yous probably wants to drink ours blood! And you aint having it and you aint coming in!")
            goto("menu")
        label("bye")
            exec { _, _ -> }
    }
}

/** Every adult of Burgh de Rott but Aurel: what they say follows how far the town has been mended. */
class CitizenDialogue : DialogueLabeller() {
    private fun name(npc: NPC) = npc.definition.name
    private fun isCornelius(npc: NPC) = npc.id in intArrayOf(3566, 3567, InAidDialogues.CORNELIUS, InAidDialogues.CORNELIUS_BANKER)
    private fun band(player: Player): String {
        val s = InAidOfTheMyreque.stage(player)
        return when {
            s < TRAPDOOR_CLEAR -> "arrive"
            s < CELLAR_CLEAR -> "clearing"
            s < FIX_STORE -> "cleared"
            s < FIX_BANK -> "store"
            s < BANKER -> "bank"
            s < TITHE -> "furnace"
            s < GADDERANKS_DEAD -> "tithe"
            else -> "furnace"
        }
    }

    override fun addConversation() {
        exec { player, npc ->
            val band = band(player)
            if (band == "arrive" && npc.id == InAidDialogues.FLORIN && getAttribute(player, InAidDialogues.ATTR_FLORIN_CHEST, false)) {
                removeAttribute(player, InAidDialogues.ATTR_FLORIN_CHEST)
                loadLabel(player, "florin_chest")
            } else loadLabel(player, "greet_$band")
        }

        label("florin_chest")
            npc("Hey, what did you put in that chest? Is it something tasty, like a nice cooked snail? Or perhaps a well matured piece of cheese with some fresh bread? Ohhh, I bet it's dead tasty...")
            goto("greet_arrive")

        // Before the cellar is found
        label("greet_arrive")
            npc("Hey there. How's it going?")
            player("Not so bad.")
            goto("menu_arrive")
        label("menu_arrive")
            options(DialogueOption("nofood", "How come you have no food?"), DialogueOption("place", "What is this place?"), DialogueOption("do", "What do you do here?"),
                DialogueOption("outofway", "Are there any 'out of the way' places here?"), DialogueOption("thanks", "Okay, thanks."))
        label("nofood")
            exec { player, _ -> loadLabel(player, "nofood${(1..3).random()}") }
        label("nofood1")
            npc("Well obviously we just don't seem to get out to the shops like we used to!")
            goto("menu_arrive")
        label("nofood2")
            npc("We can only stay in the village and there's precious little food in here, just rats to live on! Not very appetising.")
            npc("There's also nowhere to store any food around here, the town is incredibly run down.")
            goto("menu_arrive")
        label("nofood3")
            npc("We dare not leave the town for fear that the vampyres might spot us and force us to pay a blood tithe.")
            npc("We're all very weak and would most likely die if they took more blood from us.")
            goto("menu_arrive")
        label("place")
            npc("This is our town! We's live here. It's called Burgh de Rott. It aint much to look at, but it's our home.")
            goto("menu_arrive")
        label("outofway")
            npc("How do you mean, 'out of the way'?")
            player("Somewhere where myself and a couple of friends could hold up for a while without attracting any vampyre attention?")
            npc("Ah, right, I know what you mean. Hmm, let's think now...")
            npc("Well, there's the inn. You could look there I suppose. The cellar would have been useful, but the trapdoor down to it is covered with rubble from a broken wall.")
            npc("The cellar itself is probably filled with rubble as well. But you may be able to do something with it.")
            player("That could work. Thanks.")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) in FED_CHEST until ASKED_HIDEOUT) InAidOfTheMyreque.setStage(player, ASKED_HIDEOUT) }
            npc("Listen, if you do decide to join us here, we'll expect you to contribute. You know, help to fix things up a bit.")
            goto("menu_arrive")

        // What do you do here?
        label("do")
            exec { player, npc ->
                loadLabel(player, when {
                    isCornelius(npc) -> if (getVarbit(player, InAidOfTheMyreque.VB_CORNELIUS) == 1) "do_banker" else "do_cornelius"
                    npc.id in InAidDialogues.SURVIVORS -> "do_survivor${(1..3).random()}"
                    npc.id in InAidDialogues.RAT_CATCHERS -> "do_rat${(1..3).random()}"
                    npc.id in InAidDialogues.BY_THE_FIRE -> "do_fire"
                    npc.id == InAidDialogues.ELISABETA -> "do_elisabeta"
                    npc.id == InAidDialogues.TEODOR -> "do_teodor"
                    else -> "do_gabriela"
                })
            }
        label("do_survivor1")
            npc("My name's ${name(npc!!)}. I do a bit of this, a bit of that. Just try to survive really, there's nothing much else we can do.")
            goto("menu")
        label("do_survivor2")
            npc("Oh, my name's ${name(npc!!)}. I just help out around here, you know, gathering food and so on.")
            goto("menu")
        label("do_survivor3")
            npc("Not that it makes much difference but my name's ${name(npc!!)}. Like all the other survivors here, I just try to make do and get through each day at a time.")
            goto("menu")
        label("do_rat1")
            npc("Oh hi. I'm ${name(npc!!)}. I hunt rats mostly. Speaking of which, this rat tastes awful, but it's the only food we have!")
            goto("menu")
        label("do_rat2")
            npc("Huh? I'm ${name(npc!!)}. Ravaging after food is what I mostly do. Ocasionally I'll happen across a rat, and that's a good day, just like today!")
            goto("menu")
        label("do_rat3")
            npc("Oh, hello. ${name(npc!!)} is the name and I help to keep the village clear of rat infestations. Clearly I love my work, as I bring it home with me... On a stick!")
            goto("menu")
        label("do_fire")
            npc("I'm ${name(npc!!)}. I'm just trying to stay warm.")
            goto("menu")
        label("do_elisabeta")
            npc("I'm Elisabeta, the village leader.")
            goto("menu")
        label("do_teodor")
            npc("I'm Teodor. I'm a farmer. Not that there's much to grow here.")
            goto("menu")
        label("do_cornelius")
            npc("I'm Cornelius. I don't really do anything here.")
            goto("menu")
        label("do_banker")
            npc("I'm Cornelius. I run the bank now.")
            goto("menu")
        label("do_gabriela")
            npc("I'm Gabriela. I'm looking after my husband who isn't feeling too well!")
            goto("menu")
        label("menu")
            exec { player, _ -> loadLabel(player, "menu_${band(player)}") }

        // While the cellar is being cleared
        label("greet_clearing")
            npc("Hey there. So you're looking to clear out the cellar at the inn? How's it going?")
            player("Not so bad, but it's a lot of hard work to be honest.")
            npc("Oh well, I'm sure you can manage.")
            goto("menu_clearing")
        label("menu_clearing")
            options(DialogueOption("do", "What do you do here?"), DialogueOption("thanks", "Okay, thanks."))

        // The cellar is clear
        label("greet_cleared")
            player("Hey there, I'm finished with my project at the inn.")
            npc("Oh, that's good to know.")
            goto("menu_cleared")
        label("menu_cleared")
            options(DialogueOption("do", "What do you do here?"), DialogueOption("town_early", "What do you think of your town?"),
                DialogueOption("help_aurel", "I'd like to help fix up the town."), DialogueOption("off", "I'd best be off."))
        label("town_early")
            npc("It's barely a town. I mean, not exactly a breeding ground for high society is it?")
            npc("At least we can hide from the vampyres here though. Hopefully we can start to get things up and running soon. You know, some of the trappings of normal life.")
            goto("menu")
        label("help_aurel")
            npc("Oh, that's very kind of you!")
            npc("Perhaps you'd consider fixing up the general store. Go and have a chat with Aurel if you want more details.")
            player("Hmm, sounds interesting.")
            goto("menu")

        // While the general store is mended and stocked
        label("greet_store")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= WALL_FIXED) loadLabel(player, "greet_store_done") }
            player("Hello, I wonder if I could ask a few questions?")
            npc("Sure, go ahead.")
            goto("menu_store")
        label("greet_store_done")
            npc("Hi there. You've done a good job that general store.")
            player("Yeah, but I've only fixed the roof and the walls.")
            goto("menu_store")
        label("menu_store")
            options(DialogueOption("do", "What do you do here?"), DialogueOption("town_store", "What do you think of your town?"),
                DialogueOption("help_store", "I'd like to help fix up the town."), DialogueOption("now_store", "What should I do now?"), DialogueOption("thanks", "Okay, thanks."))
        label("town_store")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) < WALL_FIXED) loadLabel(player, "town_early") }
            npc("It's coming together now. The store is looking nicer now that it's been fixed up a bit. It would be better with some stock in it though.")
            goto("menu")
        label("help_store")
            npc("Oh, that's nice, but weren't you helping out Aurel?")
            player("Maybe I was?")
            npc("I'd go and have a chat with him again if I were you.")
            goto("menu")
        label("now_store")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= STOCKING) loadLabel(player, "now_stock") }
            npc("I thought you were helping Aurel with something? Perhaps fixing up his store?")
            player("Oh, was I?")
            npc("I'd go and have a chat with him if I were you.")
            goto("menu")
        label("now_stock")
            npc("I thought you were helping Aurel stock his store?")
            goto("menu")

        // While the bank is mended
        label("greet_bank")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= BANK_WALL_FIXED) loadLabel(player, "greet_bank_done") }
            player("Hello.")
            goto("menu_bank")
        label("greet_bank_done")
            npc("Hey it's you! You're doing a great job with the town! It's really getting a lot better!")
            player("I'm happy to help!")
            goto("menu_bank")
        label("menu_bank")
            options(DialogueOption("do", "What do you do here?"), DialogueOption("town_bank", "What do you think of your town?"),
                DialogueOption("how", "How did everyone come to be here?"), DialogueOption("now_bank", "What should I do now?"), DialogueOption("thanks", "Okay, thanks."))
        label("town_bank")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= BANK_WALL_FIXED) loadLabel(player, "town_bank_done") }
            npc("It's a lot better now that we have a general store, you're doing a great job! What a hero!")
            goto("menu")
        label("town_bank_done")
            npc("Oh, I think it's going great. We're all so pleased with the work you're doing, but there's still lots left to do.")
            goto("menu")
        label("how")
            npc("We managed to escape from Meiyerditch where we were being farmed as food for the vampyres.")
            player("Meiyerditch?")
            npc("That's right. It's part of the Sanguinesti region to the east of here.")
            goto("menu")
        label("now_bank")
            exec { player, npc ->
                val s = InAidOfTheMyreque.stage(player)
                loadLabel(player, if (s < BOOTH_FIXED) "now_booth" else if (s < BANK_WALL_FIXED) "now_wall" else if (isCornelius(npc)) "recruit" else "now_recruit")
            }
        label("now_booth")
            npc("It would be good if you could fix the bank up. I'd suggest starting with the bank booth first.")
            goto("menu")
        label("now_wall")
            npc("You need to fix up the bank. If the booth is done then you should move onto the wall.")
            goto("menu")
        label("now_recruit")
            npc("Well, the bank is all fixed now, but it isn't going to serve people all on its own. You'll have to recruit someone!")
            goto("menu")
        label("recruit")
            npc("Well, the bank is all fixed now, but it isn't going to serve people all on its own. You'll have to recruit someone!")
            player("Do you fancy the job?")
            npc("Me? Why, I guess I could... Yes, in fact, I'm sure I could!")
            npc("I'd best go and get changed now...")
            exec { player, _ ->
                setVarbit(player, InAidOfTheMyreque.VB_CORNELIUS, 1, true)
                InAidOfTheMyreque.setStage(player, BANKER)
            }
            line("Cornelius gets changed into some more suitable attire and stands behind the bank booth.")

        // The furnace, and afterwards
        label("greet_furnace")
            npc("Hello there. Thank you so much for all of your work so far. We all really appreciate it.")
            player("Thanks.")
            goto("menu_furnace")
        label("menu_furnace")
            options(DialogueOption("do", "What do you do here?"), DialogueOption("town_furnace", "What do you think of your town?"),
                DialogueOption("stay", "Why does everyone stay in this town?"), DialogueOption("now_furnace", "What should I do now?"), DialogueOption("thanks", "Okay, thanks."))
        label("town_furnace")
            npc("Oh it's brilliant, but we could really do with somewhere to melt down the local ores. Maybe you could fix up the furnace?")
            goto("menu")
        label("stay")
            npc("It's safer here than anywhere else in Morytania. I guess we could try and escape across the Salve but those horrible ghasts in Mort Myre would probably just eat us alive!")
            goto("menu")
        label("now_furnace")
            npc("You've already done quite a lot and we're all super grateful. That said, I overheard someone saying how great it would be if the old furnace were up and working again.")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) == BANKER) InAidOfTheMyreque.setStage(player, FIX_FURNACE) }
            goto("menu")

        // Gadderanks is in town
        label("greet_tithe")
            npc("Well done big shot! The smoke from the furnace attracted Gadderanks and his juvinates. They've set up a blood tithing station in the general store!")
            goto("menu_tithe")
        label("menu_tithe")
            options(DialogueOption("who", "Who's Gadderanks?"), DialogueOption("juvinate", "What's a juvinate?"), DialogueOption("now_tithe", "What should I do now?"),
                DialogueOption("sorry", "Oh, sorry."), DialogueOption("thanks", "Okay, thanks."))
        label("who")
            npc("He's some human lackie for the vampyres. His job is to collect blood tithes from all the villages around here. He goes around with his juvinate bodyguards because he's too weak to defend himself.")
            goto("menu_tithe")
        label("juvinate")
            npc("A form of vampyre. They're stronger than juveniles but not as bad as a full-blown vyre. Still, no one that I've seen has ever gotten the better of one.")
            goto("menu_tithe")
        label("now_tithe")
            npc("If I were you, I'd get out of town. Now that Gadderanks is here, I doubt many people will stay around!")
            player("Maybe I can stop him.")
            npc("Ha! In your dreams. He's set up in the general store if you want to give it a go. It's your funeral though!")
            goto("menu_tithe")

        label("sorry")
            exec { _, _ -> }
        label("thanks")
            exec { _, _ -> }
        label("off")
            exec { _, _ -> }
    }
}

/** Aurel, the general store's owner: the roof, the wall, the crate of stock, and the Gadderhammer if it was left with him. */
class AurelDialogue : DialogueLabeller() {
    private fun stockOrder(player: Player) {
        if (getAttribute(player, InAidListeners.ATTR_FOOD, 0) == 0) setAttribute(player, InAidListeners.ATTR_FOOD, (1..2).random())
    }

    override fun addConversation() {
        exec { player, _ ->
            val s = InAidOfTheMyreque.stage(player)
            val met = getAttribute(player, InAidDialogues.ATTR_AUREL_MET, 0)
            loadLabel(player, when {
                s >= GADDERANKS_DEAD && !hasAnItem(player, InAidListeners.GADDERHAMMER).exists() -> "hammer"
                s in TITHE until GADDERANKS_DEAD -> "tithe"
                s == STOCKING && inInventory(player, InAidListeners.CRATE) && getAttribute(player, InAidListeners.ATTR_CRATE_AXES, 0) >= 10 &&
                    getAttribute(player, InAidListeners.ATTR_CRATE_FOOD, 0) >= 10 && getAttribute(player, InAidListeners.ATTR_CRATE_BOXES, 0) >= 3 -> "handin"
                s >= FIX_BANK -> "greet_open"
                s >= WALL_FIXED -> if (met and 2 == 0) "greet_fixed_first" else "greet_fixed"
                s >= CELLAR_CLEAR && met and 1 == 0 -> "greet_first"
                else -> "greet"
            })
        }
        label("greet_first")
            exec { player, _ -> setAttribute(player, InAidDialogues.ATTR_AUREL_MET, getAttribute(player, InAidDialogues.ATTR_AUREL_MET, 0) or 1) }
            player("Hey there, I'm finished with my project at the inn.")
            npc("Oh, that's good to know.")
            goto("menu")
        label("greet")
            player("Hello!")
            npc("Yeah, what can I do ya for?")
            goto("menu")
        label("greet_fixed_first")
            exec { player, _ -> setAttribute(player, InAidDialogues.ATTR_AUREL_MET, getAttribute(player, InAidDialogues.ATTR_AUREL_MET, 0) or 2) }
            npc("Hi there. You've done a good job on my store! It's starting to look great!")
            player("Yeah, but I've only fixed the roof and the walls.")
            goto("menu")
        label("greet_fixed")
            player("Hello, I wonder if I could ask a few questions?")
            npc("Sure, go ahead.")
            goto("menu")
        label("greet_open")
            player("What do you do here?")
            npc("I'm Aurel, the village store owner.")
            player("Can you open the shop for me please?")
            exec { player, npc -> runTask(player, 1) { openNpcShop(player, npc.id) } }  // ends here: the shop opens

        label("menu")
            options(
                DialogueOption("do", "What do you do here?"),
                DialogueOption("town", "What do you think of your town?"),
                DialogueOption("how", "How did everyone come to be here?", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) >= FIX_BANK }),
                DialogueOption("help", "I'd like to help fix up the town.", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) in CELLAR_CLEAR until WALL_FIXED }),
                DialogueOption("now", "What should I do now?", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) in FIX_STORE until FIX_BANK }),
                DialogueOption("off", "I'd best be off."))
        label("do")
            npc("I'm Aurel the village store owner.")
            player("Can you open the shop for me please?")
            exec { player, npc -> if (InAidOfTheMyreque.shopOpen(player)) { runTask(player, 1) { openNpcShop(player, npc.id) }; loadLabel(player, "off") } }
            npc("I'm sorry my friend, but I cannot open a store which has no stock.")
            goto("menu")
        label("town")
            exec { player, _ ->
                val s = InAidOfTheMyreque.stage(player)
                if (s >= WALL_FIXED) loadLabel(player, "town_fixed") else if (s >= FIX_STORE) loadLabel(player, "town_offered")
            }
            npc("It's barely a town. I mean, not exactly a breeding ground for high society is it?")
            npc("At least we can hide from the vampyres here though. Hopefully we can start to get things up and running soon. You know, some of the trappings of normal life.")
            goto("menu")
        label("town_offered")
            npc("Well, it would look a lot nicer if someone managed to fix up the general store I think.")
            goto("menu")
        label("town_fixed")
            npc("It's looking better since you fixed my store, that's for sure. It would be good to get some stock in as well though.")
            npc("Just some basic commodities, nothing too fancy like.")
            goto("menu")
        label("how")
            npc("We managed to escape from Meiyerditch where we were being farmed as food for the vampyres.")
            player("Meiyerditch?")
            npc("That's right. It's part of the Sanguinesti region to the east of here.")
            goto("menu")
        label("help")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= FIX_STORE) loadLabel(player, "help_again") }
            npc("Oh, that's very kind of you!")
            npc("Perhaps you would consider helping to fix up my general store. It certainly could do with sorting out.")
            player("What needs fixing?")
            exec { player, _ -> InAidOfTheMyreque.setStage(player, FIX_STORE) }
            npc("Please can you fix the roof, then the walls. Once that's done, come and have a chat with me regarding the stores stock.")
            player("I'll take a look.")
            goto("menu")
        label("help_again")
            npc("Yes I know. You said you'd help fix up my general store!")
            player("Oh! Right, did I? Where was I?")
            npc("Well, I'm not sure. Could you take a look at the roof and then look at the walls. Once you've done that come and have a chat with me.")
            goto("menu")
        label("now")
            exec { player, _ ->
                val s = InAidOfTheMyreque.stage(player)
                if (s == WALL_FIXED) loadLabel(player, "now_stock") else if (s == STOCKING) loadLabel(player, "now_stock_again")
            }
            npc("I thought you were fixing up my general store? First fix the roof, then the walls. After that, come and have a chat with me.")
            goto("menu")
        label("now_stock")
            npc("Well you could stock the store for us. We'd really start looking like a town then.")
            player("What stock do you need?")
            exec { player, _ -> stockOrder(player) }
            npc("I need 3 tinderboxes, 10 ${InAidListeners.foodName(player!!)} and 10 bronze axes.")
            exec { player, _ ->
                InAidOfTheMyreque.setStage(player, STOCKING)
                addItemOrDrop(player, InAidListeners.CRATE)
            }
            item(Item(InAidListeners.CRATE), "Aurel gives you a crate.")
            npc("There you go. You can put them in that.")
            goto("menu")
        label("now_stock_again")
            exec { player, _ -> if (!hasAnItem(player, InAidListeners.CRATE).exists()) addItemOrDrop(player, InAidListeners.CRATE) }
            npc("You need to collect 10 bronze axes, 10 ${InAidListeners.foodName(player!!)} and 3 tinderboxes.")
            goto("menu")

        label("handin")
            exec { player, _ ->
                removeItem(player, Item(InAidListeners.CRATE))
                for (attr in arrayOf(InAidListeners.ATTR_CRATE_AXES, InAidListeners.ATTR_CRATE_FOOD, InAidListeners.ATTR_CRATE_BOXES)) removeAttribute(player, attr)
                setVarbit(player, InAidOfTheMyreque.VB_FIRES, 1, true)
                InAidOfTheMyreque.setStage(player, FIX_BANK)
            }
            item(Item(InAidListeners.CRATE), "You show the full crate to Aurel who takes it off your hands.")
            npc("Wow, that's fantastic. Well done! You're doing a great job.")
            line("Aurel quickly puts the stock out around the shop.")
            npc("Hey, you've done such a great job for me. Would you consider helping us fix up the bank as well?")
            player("I can probably look into it.")

        label("tithe")
            npc("Well done big shot! The smoke from the furnace attracted Gadderanks and his juvinates!")
            options(DialogueOption("who", "Who's Gadderanks?"), DialogueOption("juvinate", "What's a juvinate?"), DialogueOption("now_tithe", "What should I do now?"),
                DialogueOption("off", "Oh, sorry."), DialogueOption("off", "Okay, thanks."))
        label("who")
            npc("He's some human lackie for the vampyres. His job is to collect blood tithes from all the villages around here. He goes around with his juvinate bodyguards because he's too weak to defend himself.")
        label("juvinate")
            npc("A form of vampyre. They're stronger than juveniles but not as bad as a full-blown vyre. Still, no one that I've seen has ever gotten the better of one.")
        label("now_tithe")
            npc("If I were you, I'd get out of town. Now that Gadderanks is here, I doubt many people will stay around!")
            player("Maybe I can stop him.")
            npc("Ha! In your dreams. He's right here if you want to give it a go. It's your funeral though!")

        label("hammer")
            npc("Hey there! Gadderanks dropped this warhammer, I guess it belongs to you now!")
            exec { player, _ -> addItemOrDrop(player, InAidListeners.GADDERHAMMER) }
            item(Item(InAidListeners.GADDERHAMMER), "Aurel gives you Gadderanks' Warhammer.")

        label("off")
            exec { _, _ -> }
    }
}

/** "What's going on here?", asked of Gadderanks (1), a juvinate (2) and Wiskit (4). The third answer starts the fight. */
class TitheDialogue(private val who: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (InAidOfTheMyreque.stage(player) >= GADDERANKS_DEAD || InAidFights.fight(player) != null) loadLabel(player, "nothing")
        }
        player("What's going on here?")
        exec { player, _ ->
            val talks = getAttribute(player, InAidFights.ATTR_TITHE_TALKS, 0)
            setAttribute(player, InAidFights.ATTR_TITHE_TALKS, talks or who)
            loadLabel(player, when (who) { 1 -> if (talks and 1 == 0) "gadderanks" else "gadderanks_again"; 2 -> if (talks and 2 == 0) "juvinate" else "juvinate_again"; else -> "wiskit" })
        }
        label("gadderanks")
            npc("Oh happy days! It's so good we found all these specimens here! If it hadn't been for some good soul lighting that furnace, we'd have never come down here!")
            npc("Now I should be able to make my blood tithe quota... especially after you pay your tithe. You look like an incredibly fit specimen!")
            npc("I bet you could pay twice as much as the others before passing out!")
            player("I don't have any intentions of paying a blood tithe!")
            npc("Ha! We'll see about that!")
            goto("check")
        label("gadderanks_again")
            npc("Do I need to explain it all again? Stand in line ready to pay your blood tithe!")
            goto("check")
        label("juvinate")
            npc("We're getting some delicious blood tithes from these sacks of food. Yum!")
            goto("check")
        label("juvinate_again")
            npc("You deaf? We're getting some delicious blood tithes from these sacks of food.")
            goto("check")
        label("wiskit")
            npc("They're draining my blood, that's what they're doing!")
            goto("check")
        label("check")
            exec { player, _ -> if (getAttribute(player, InAidFights.ATTR_TITHE_TALKS, 0) != 7) loadLabel(player, "nothing") }
            npc(core.game.dialogue.FacialExpression.ANGRY, 3517, "I've had enough of you poking your nose in here! If you think you can stop us, go ahead!")
            exec { player, _ -> runTask(player, 1) { InAidFights.start(player) } }
        label("nothing")
            exec { _, _ -> }
    }
}

/** Gadderanks, beaten, on the store's floor. */
class GadderanksDyingDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("*cough*")
        npc(core.game.dialogue.FacialExpression.NEUTRAL, InAidFights.VELIAF_FIGHTING, "Huh, it looks like Gadderanks is still alive. Perhaps he's ready to give us some information before he meets his maker.")
        player("You don't look too well, Gadderanks. Against my better judgement, I feel sorry for you.")
        npc("You... You do?")
        player("Yes, I do. I understand that you wanted to feel strong, but you took the wrong side.")
        npc("But... you don't understand. I just didn't want my family... I wanted to keep them safe.")
        player("You need to take a second and think of them then. Think of why you did this in the first place. All of that will count for nothing if you don't help us!")
        npc("Then... will you do me a favour? Please, try to save them. Please! I beg you!")
        player("You have my word. If we find them, we'll take care of them.")
        npc("Thank you. I have some information which may help you...")
        npc("They fear some things. Silver dust and garlic to name a couple. Also outlawed are *cough* -ralander and *cough* -ders eggs. The potion which you make with them is also forbidden.")
        player("Take it easy Gadderanks. Let's see if we can sort you out.")
        npc("It's too late for me *cough*. Though with what I've told you *cough*, perhaps you can find a way to *cough* bring light to Morytania.")
        exec { player, _ -> InAidFights.gadderanksDied(player) }
        line("Gadderanks passes away.")
        npc(core.game.dialogue.FacialExpression.NEUTRAL, InAidDialogues.AUREL, "Hey there! Gadderanks dropped this warhammer, I guess it belongs to you now!")
        exec { player, _ -> if (freeSlots(player) > 0) addItem(player, InAidListeners.GADDERHAMMER) else sendMessage(player, "You have no room for the warhammer. Aurel will keep it for you.") }
        item(Item(InAidListeners.GADDERHAMMER), "Aurel gives you Gadderanks' Warhammer.")
    }
}

/** Veliaf in the general store, after the fight. */
class VeliafStoreDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (InAidOfTheMyreque.stage(player) != GADDERANKS_DEAD) loadLabel(player, "gone") }
        player("Phew! Thanks for your help Veliaf. It sure was good of you to turn up.")
        npc("Don't mention it. Have you had any luck with finding us a new hideout?")
        player("I have. The cellar of the inn here should work perfectly.")
        npc("Excellent! Now, I must return to the Hollows. Please, meet me there so we can arrange getting everyone down here safely.")
        player("Sure.")
        exec { player, _ ->
            setVarbit(player, InAidOfTheMyreque.VB_TITHE, 3, true)
            InAidOfTheMyreque.setStage(player, VELIAF_LEFT)
        }
        line("Veliaf heads back to the Hollows.")
        label("gone")
            exec { _, _ -> }
    }
}

/** Veliaf Hurtz: in the Hollows until Ivan is at the temple, in the cellar of Burgh de Rott's inn afterwards. */
class VeliafDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = InAidOfTheMyreque.stage(player)
            val rodUsed = getAttribute(player, "inaid:rod-used", 0)
            removeAttribute(player, "inaid:rod-used")
            loadLabel(player, when {
                s == 0 -> "start"
                s < VELIAF_LEFT -> "again"
                s == VELIAF_LEFT -> "hideout"
                s < DELIVERED -> "hideout_again"
                s < BOARDS -> "before_tomb"
                s == BOARDS -> "after_tomb"
                s == MOULD -> "after_mould"
                s < BLESSED && !InAidListeners.RODS_OF_IVANDIS.any { inInventory(player, it) || inEquipment(player, it) } -> if (rodUsed != 0) "rod_used" else "rod"
                s < COMPLETE -> "finish"
                else -> "complete"
            })
        }

        label("start")
            npc("You're back. Any luck in Canifis?")
            player("I went back to the place where I first met Vanstrom. He was gone though.")
            npc("I feared as much. Worry not though. The day will come when we get our revenge on him and the rest of his kind.")
            npc("Anyway, now that you're back, there was something I was hoping you'd help us with.")
            exec { player, _ ->
                if (player.questRepository.getQuest(Quests.IN_AID_OF_THE_MYREQUE)?.hasRequirements(player) != true) {
                    sendMessage(player, "You need level 25 Crafting, 15 Mining and 7 Magic to help the Myreque with this.")
                    loadLabel(player, "end")
                }
            }
            options(DialogueOption("yes", "Yes.", "What do you need?"), DialogueOption("no", "No.", "Sorry. I'm not interested."), title = "Start the In Aid of the Myreque quest?")
        label("yes")
            npc("Now that our base of operations is no longer safe, we're going to need to relocate before the vyrewatch descend on us.")
            player("Seems like a wise move. What part do I play?")
            npc("To the south of Mort'ton there's an old town known as Burgh de Rott. The place was abandoned but I hear some escapees from Meiyerditch have made their home there.")
            player("And you want me to scout the place out?")
            exec { player, _ -> if (!startQuest(player, Quests.IN_AID_OF_THE_MYREQUE)) loadLabel(player, "end") }
            npc("Exactly. Head down to Burgh de Rott and see if you can find a suitable place for our new hideout. While you're there, do what you can to forge a good relationship with the townspeople.")
            player("I'll get it done.")
            npc("Be sure to take a weapon of silver with you. You'll find it of great use if vampyres attack. Good luck to you.")
        label("no")
            npc("Very well. You know where we are if you change your mind.")
        label("again")
            npc("Well met, ${player!!.username}.")
            player("What do I need to do again?")
            npc("Head to Burgh de Rott and see if the town has a suitable location for our new hideout. While you're there, do what you can to forge a good relationship with the townspeople.")
            npc("You'll find the town just south of Mort'ton. Good luck.")

        label("hideout")
            npc("Well met, friend. Glad you made it back in one piece.")
            player("Likewise. So, what happens now?")
            npc("Do you know of Drezel?")
            player("The priest at Paterdomus? Yes, I've helped him out before.")
            npc("Ah, excellent. Well Drezel is an old friend and he's agreed to do us a favour. Ivan is too young and inexperienced to be out here with us. He also aspires to be a priest himself.")
            npc("Drezel has agreed to take him in and train him. Once he is older and wiser, he can rejoin our fight as a spiritual advisor.")
            npc("Myself, Polmafi and Radigad will soon be heading down to Burgh de Rott. While we do so, I'd appreciate it if you could escort Ivan to Paterdomus.")
            player("I'm sure I can manage that.")
            npc("Thank you. There's something else I could use your help with as well.")
            npc("I'm sure you've noticed by now that our weapons have limited use against the vampyres. Even weapons made of silver only go so far. If we're to have any hope of beating their kind, we'll need to address this problem.")
            npc("If you've met Drezel, then I've no doubt that he's told you the tale of the Seven Priestly Warriors who blessed the Salve and saved Misthalin.")
            player("He has indeed.")
            npc("Well I have heard rumour that one of these warriors, a man called Ivandis Seergaze, used a weapon of great power against the vampyres. I have also heard that he isn't actually buried at Paterdomus with the others.")
            player("I see. And you'd like me to look into this?")
            npc("If you could, my friend, you would have my gratitude. Drezel will likely know more, though I find he isn't always forthcoming where rumours are involved.")
            player("I'll see what I can dig up.")
            exec { player, _ -> InAidOfTheMyreque.setStage(player, TELL_OTHERS) }
            npc("Before you go, do you mind telling Polmafi and Radigad that it's time for us to depart.")
            player("Sure.")
            goto("hideout_menu")
        label("hideout_again")
            player("Hello again.")
            npc("Well met. Do you need something?")
            goto("hideout_menu")
        label("hideout_menu")
            options(DialogueOption("todo", "What do I need to do now?"), DialogueOption("gadderanks", "What do you make of what Gadderanks said?"),
                DialogueOption("why_ivan", "Why does Ivan need to go to Paterdomus?"), DialogueOption("ivandis", "Tell me more about Ivandis."), DialogueOption("end", "Okay, thanks."))
        label("todo")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= ESCORT) loadLabel(player, "todo_escort") }
            npc("First, let Polmafi and Radigad know that it's time for us to depart. After you've done that, please could you escort Ivan to Paterdomus.")
            npc("Once you're there, Drezel might be able to help you with this Ivandis business.")
            goto("hideout_menu")
        label("todo_escort")
            npc("Please could you escort Ivan to Paterdomus. Once you're there, Drezel might be able to help you with this Ivandis business.")
            goto("hideout_menu")
        label("gadderanks")
            npc("It could be a load of rubbish, but it may be worth looking into. I recognise at least two of the items he mentioned as ingredients for a potion.")
            npc("The mention of garlic and silver is interesting though. We know vampyres are weak to both. The way he talked though suggests they could be used in a potion as well.")
            player("How would I test that?")
            npc("A good question my friend, but I have no answer for you. Perhaps you could experiment?")
            goto("hideout_menu")
        label("why_ivan")
            npc("He'll be safer there under the eye of Drezel. Drezel can help him further his spiritual skills so that when he is older and wiser, he can rejoin the fight.")
            goto("hideout_menu")
        label("ivandis")
            npc("Long ago, the Seven Priestly Warriors drove the vampyre forces out of Misthalin and blessed the Salve so that they'd never be able to return.")
            npc("Now, the priests of Saradomin would have you believe that all seven are buried beneath Paterdomus. However, I have heard rumour that one of the warriors, Ivandis Seergaze, is actually buried elsewhere.")
            player("So where is he buried instead?")
            npc("He supposedly led countless charges into Morytania and ultimately perished somewhere within these lands. If that is the case, his followers would likely have buried him near the place he died.")
            npc("The reason this is important is because it is said that Ivandis wielded a weapon of great power against the vampyres. If he died in Morytania, this weapon may have been buried with him.")
            goto("hideout_menu")

        // The new hideout
        label("before_tomb")
            npc("Thanks for getting Ivan to Paterdomus safely. Let me know if you have any luck finding information on Ivandis.")
            goto("tomb_menu")
        label("tomb_menu")
            options(DialogueOption("library", "I've found a library under Paterdomus.", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) < BOARDS }),
                DialogueOption("where", "Do you know where Ivandis' tomb could be?", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) < BOARDS }),
                DialogueOption("found", "I think I've found Ivandis' tomb.", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) == BOARDS }),
                DialogueOption("metal", "Do you know which metal I should use to make the rod?", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) == MOULD }),
                DialogueOption("does", "Do you know what the rod does?", optionIf = { player, _ -> InAidOfTheMyreque.stage(player) == MOULD }),
                DialogueOption("know", "What do you know about Ivandis?"), DialogueOption("end", "Okay, thanks."))
        label("library")
            npc("Well that can only be good news. I imagine it will contain all sorts of useful information. Do let me know if you find anything in there of note.")
            goto("tomb_menu")
        label("where")
            npc("Well if I knew where it was, I'd be there now.")
            player("Well yeah, but maybe you have a rough idea.")
            npc("I suspect he is buried somewhere in Morytania. He supposedly led countless charges into these lands and ultimately perished while doing so.")
            npc("As for where in Morytania, I can't imagine he'd have made it too far from Paterdomus.")
            goto("tomb_menu")
        label("know")
            npc("Ivandis Seergaze was one of the Seven Priestly Warriors. Along with the other six, he managed to hold back the vampyres when they attempted to invade Misthalin.")
            npc("The seven of them were also responsible for blessing the Salve, preventing the vampyres from ever crossing.")
            npc("It is said that Ivandis wielded a great weapon against the vampyres. One that could render them immobile for a short time.")
            npc("There are also stories that credit him with the restoring of something called 'Guthix balance'.")
            player("Guthix? Interesting.")
            npc("Indeed. As the god of balance, it is said that Guthix will always try to ensure that both Saradomin and Zamorak do not gain an upper hand against the other.")
            npc("Now, why a Saradominist warrior-priest is connected to him, I couldn't say.")
            goto("tomb_menu")
        label("after_tomb")
            npc("Well met. How's it going?")
            goto("tomb_menu")
        label("found")
            npc("That's great news! Hopefully you can find something of use in there.")
            player("There's just a coffin from what I can tell. There's some sort of rod fused to the top of it though.")
            npc("A rod you say? This sounds like it could be the weapon we seek.")
            player("I suspect it is. I don't think there's any way to remove it though.")
            npc("I hope you are wrong about that. If we cannot break the mould of our historical defeats, we will never be able to stop Drakan.")
            goto("tomb_menu")
        label("after_mould")
            npc("Well met. How's it going?")
            player("I think I've found Ivandis' tomb.")
            npc("That's great news! Hopefully you can find something of use in there.")
            player("Well, there's a coffin with some sort of rod fused to the top of it.")
            player("I don't think the rod can be removed. However, I made a clay mould of it so I might be able to make a new one.")
            npc("Excellent work. Let me know how it goes.")
            goto("tomb_menu")
        label("metal")
            npc("I do not, I'm afraid. You mentioned that the original rod is still in Ivandis' tomb though. I'm sure studying it will give you a clue as to how it was made.")
            npc("If that doesn't work, you might be able to learn something at Paterdomus.")
            goto("tomb_menu")
        label("does")
            npc("I believe this rod is the weapon that Ivandis used against the vampyres. The stories say that he used to render them immobile for a short time. You might be able to learn more at Paterdomus.")
            goto("tomb_menu")
        label("rod")
            npc("Well met. How's it going?")
            player("I have brought you the Rod of Ivandis!")
            goto("rod_verdict")
        label("rod_used")
            player("Here you go. I've managed to recreate the Rod of Ivandis.")
            goto("rod_verdict")
        label("rod_verdict")
            exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= ENCHANTED) loadLabel(player, "rod_enchanted") }
            npc("Hmm, well it certainly looks very authentic. But there doesn't seem to be any enchantment on it, either mortal or devine. Perhaps there is a step of the process you have not completed yet?")
            goto("rod_where")
        label("rod_enchanted")
            npc("Hmm, well it certainly looks very authentic, and I can see it's been enchanted. But there doesn't seem to be any divine blessing on the item. Perhaps there is a step of the process you have not completed yet?")
            goto("rod_where")
        label("rod_where")
            player("Where would I find out about the process for completing the rod?")
            npc("If the truth is anywhere, I bet it's at Paterdomus.")

        label("finish")
            npc("Well met. How's it going?")
            player("I have brought you the Rod of Ivandis!")
            npc("Very impressive. Good work.")
            exec { player, npc ->
                if (npc.location.y > 9700) loadLabel(player, "finish_wrong_place")
                else if (!InAidListeners.RODS_OF_IVANDIS.any { inInventory(player, it) }) loadLabel(player, "finish_wielded")
            }
            exec { player, _ -> InAidListeners.RODS_OF_IVANDIS.firstOrNull { inInventory(player, it) }?.let { removeItem(player, Item(it)) } }
            item(Item(InAidListeners.ROD_OF_IVANDIS), "You give the Rod of Ivandis to Veliaf.")
            npc("I... I don't believe it! You've really done it!")
            npc("Well ${player!!.username}, you have certainly excelled yourself in this task. I believe you may soon be true Myreque material.")
            exec { player, _ -> runTask(player, 1) { finishQuest(player, Quests.IN_AID_OF_THE_MYREQUE) } }
        label("finish_wielded")
            npc("Hmmm, I can't take it off your hands while you're still using it. If you want to offer it to me, you'll need to unequip it.")
        label("finish_wrong_place")
            line("Veliaf is packing to leave the Hollows. He will take the rod in the new hideout, in the cellar of Burgh de Rott's inn.")
        label("complete")
            player("So what now?")
            npc("Well I'd say our mission to establish a new hideout has been a great success. All thanks to you, of course.")
            npc("With the hideout sorted, we can now start focusing on the vampyres again. We're looking to re-establish contact with the Sanguinesti region.")
            npc("I also want to look into a diplomatic mission into Misthalin. The support of the king would be very helpful in our fight against Drakan.")
        label("end")
            exec { _, _ -> }
    }
}

/** Radigad Ponfit and Polmafi Ferdygris say the same things with each other's names. */
class RadigadPolmafiDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val s = InAidOfTheMyreque.stage(player)
            val radigad = npc.id == InAidDialogues.RADIGAD
            loadLabel(player, when {
                s < TELL_OTHERS -> if (radigad) "radigad_early" else "polmafi_early"
                s == TELL_OTHERS -> "tell"
                s < DELIVERED -> "packing"
                else -> if (radigad) "radigad_new" else "polmafi_new"
            })
        }
        label("radigad_early")
            player("Hello again.")
            npc("Hello. I hear you're doing some important work for Veliaf. You'd best get to it.")
        label("polmafi_early")
            player("Hey, how's it going?")
            npc("Not so good. It's great to see you're helping us out though.")
        label("tell")
            player("Hey. Veliaf says it's time to head down to the new hideout in Burgh de Rott. Could you let ${if (npc!!.id == InAidDialogues.RADIGAD) "Polmafi" else "Radigad"} know as well? I'm taking Ivan to Paterdomus.")
            exec { player, _ -> InAidOfTheMyreque.setStage(player, ESCORT) }
            npc("Okay. Thanks for letting me know. I'll tell ${if (npc!!.id == InAidDialogues.RADIGAD) "Polmafi" else "Radigad"}.")
        label("packing")
            npc("Don't worry, I'm just getting my stuff together before leaving. Good luck with your trip to the temple.")
        label("radigad_new")
            npc("Thanks for doing such good work on the new hideout. Of course, we've tidied up a bit as you can see.")
        label("polmafi_new")
            npc("Hey there. It's great of you to do all this work for Veliaf. I've heard him say some good things about you. Keep up the good work and I'm sure you'll be invited to become a full member of the Myreque!")
    }
}

/** Ivan Strom in the Hollows: what he will carry, and the walk to Paterdomus. */
class IvanDialogue : DialogueLabeller() {
    companion object {
        private val FOOD = intArrayOf(3369, 3371, 3373, 329, 3381, 2003)   // cooked snails, salmon, cooked slimy eel, stew
        private const val HELM = 1141
        private const val CHAINBODY = 1105
        private const val PLATELEGS = 1069
        private const val SICKLE = 2961

        /** An item used on Ivan. */
        fun give(player: Player, item: Item, ivan: NPC) {
            val id = item.id
            if (InAidOfTheMyreque.stage(player) != ESCORT) { sendNPCDialogue(player, ivan.id, "Excuse me."); return }
            if (InAidTrek.trek(player) != null) {
                sendNPCDialogue(player, ivan.id, if (id in FOOD) "Food is the very last thing on my mind right now... let's get out of here!" else "Let's get of this place... I'm scared!")
                return
            }
            val armour = when (id) {
                HELM -> Triple(InAidTrek.ATTR_HELM, "helmet", "a helmet" to "one")
                CHAINBODY -> Triple(InAidTrek.ATTR_BODY, "chainbody", "a chainbody" to "one")
                PLATELEGS -> Triple(InAidTrek.ATTR_LEGS, "steel legs", "some platelegs" to "some")
                else -> null
            }
            when {
                armour != null -> {
                    if (getAttribute(player, armour.first, false)) sendNPCDialogue(player, ivan.id, "Thanks for the offer of ${armour.third.first}, but you've already given me ${armour.third.second}!")
                    else if (removeItem(player, Item(id))) {
                        setAttribute(player, armour.first, true)
                        sendNPCDialogue(player, ivan.id, "Thanks for the ${armour.second}! That's great! It's going to help a lot! I'm going to wear it under my normal clothes.")
                    }
                }
                id == SICKLE -> {
                    if (getAttribute(player, InAidTrek.ATTR_SICKLE, false)) sendNPCDialogue(player, ivan.id, "Thanks for the offer of a sickle, but you've already given me one!")
                    else if (removeItem(player, Item(id))) {
                        setAttribute(player, InAidTrek.ATTR_SICKLE, true)
                        openDialogue(player, IvanSickleDialogue(), ivan)
                    }
                }
                id in FOOD -> {
                    if (getAttribute(player, InAidTrek.ATTR_FOOD, 0) >= InAidTrek.MAX_FOOD) sendNPCDialogue(player, ivan.id, "Ohh delicious, some food! I'll keep that for the trip. I'm totally stocked up with food now, thanks!")
                    else openDialogue(player, IvanFoodDialogue(id), ivan)
                }
                item.definition.inventoryOptions?.any { it.equals("eat", true) } == true ->
                    sendNPCDialogue(player, ivan.id, "Thanks for the kind offer of food, but my favourites are either cooked snails, salmon, slimy eel or stew!")
                item.definition.inventoryOptions?.any { it.equals("wear", true) || it.equals("wield", true) } == true ->
                    sendNPCDialogue(player, ivan.id, "Thanks for the kind offer of some armour, but I can only wear a steel medium helm, steel chainbody and steel platelegs.")
                else -> sendMessage(player, "Nothing interesting happens.")
            }
        }
    }

    override fun addConversation() {
        exec { player, _ ->
            val s = InAidOfTheMyreque.stage(player)
            loadLabel(player, when {
                s < VELIAF_LEFT -> "early"
                s < ESCORT -> "not_yet"
                s == ESCORT -> if (player.familiarManager.hasFamiliar()) "follower" else "ready"
                else -> "after"
            })
        }
        label("early")
            npc("Is something new and exciting happening?")
            player("Maybe. Veliaf has asked me to do some work for him. Hopefully it will benefit you all.")
        label("not_yet")
            npc("Hey there. I hear you're going to be taking me to the temple.")
            player("That's right. I just need to speak with Polmafi and Radigad and then we'll head off.")
        label("follower")
            npc("Hmmm, it seems that you have a follower. I think it may get lost on this journey if it's left to wander on its own. Let's leave when your follower is safe.")
        label("ready")
            npc("Hey there. I hear you're going to be taking me to the temple.")
            player("That's right. We should get going soon.")
            npc("Very well. I'm ready, lead the way.")
            options(DialogueOption("short", "Route 1: the short route through Canifis.", skipPlayer = true), DialogueOption("long", "Route 2: the long route through the swamp.", skipPlayer = true),
                DialogueOption("stay", "Not yet.", skipPlayer = true), title = "Which path will you take to Paterdomus?")
        label("short")
            exec { player, _ -> runTask(player, 1) { InAidTrek.begin(player, true) } }
        label("long")
            exec { player, _ -> runTask(player, 1) { InAidTrek.begin(player, false) } }
        label("stay")
            exec { _, _ -> }
        label("after")
            npc("Excuse me.")
    }
}

class IvanSickleDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Item(2961), "You offer the sickle to Ivan.")
        player("You might find this sickle helpful on our travels.")
        npc("Many thanks friend, I shall endeavour to wield it as bravely as Veliaf and yourself!")
    }
}

class IvanFoodDialogue(private val food: Int) : DialogueLabeller() {
    private fun hand(player: Player, all: Boolean) {
        val have = getAttribute(player, InAidTrek.ATTR_FOOD, 0)
        var given = 0
        val want = if (all) InAidTrek.MAX_FOOD - have else 1
        while (given < want && removeItem(player, Item(food))) given++
        setAttribute(player, InAidTrek.ATTR_FOOD, have + given)
    }
    override fun addConversation() {
        item(Item(food), "Would you like to offer Ivan all of this food type in your inventory?")
        options(DialogueOption("all", "Yes, I'll offer all of this food item in my inventory to Ivan.", skipPlayer = true), DialogueOption("one", "Nope, I'll just given him one.", skipPlayer = true))
        label("all")
            exec { player, _ -> hand(player, true) }
            goto("given")
        label("one")
            exec { player, _ -> hand(player, false) }
            goto("given")
        label("given")
            item(Item(food), "You hand over some food to Ivan. His eyes light up when he sees it!")
            exec { player, _ -> if (getAttribute(player, InAidTrek.ATTR_FOOD, 0) >= InAidTrek.MAX_FOOD) loadLabel(player, "full") }
            npc("Ohh delicious, some food! I'll keep that for the trip. I could carry another ${InAidTrek.MAX_FOOD - getAttribute(player!!, InAidTrek.ATTR_FOOD, 0)} bits of food.")
        label("full")
            npc("Ohh delicious, some food! I'll keep that for the trip. I'm totally stocked up with food now, thanks!")
    }
}

/** Drezel under Paterdomus, asked about Ivandis: the library key takes some asking. */
class DrezelIvandisDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (InAidOfTheMyreque.stage(player) >= KEY) loadLabel(player, if (hasAnItem(player, InAidListeners.LIBRARY_KEY).exists() || getVarbit(player, InAidOfTheMyreque.VB_LIBRARY) == 1) "after" else "key_again") }
        npc("Greetings again adventurer. How go your travels in Morytania? Is it as evil as I have heard?")
        npc("Well done for bringing Ivan to the temple, ${player!!.username}. He will be much safer here.")
        player("Yes, it seems to be more dangerous in Morytania doesn't it?")
        npc("Indeed it does my friend. But thanks to you and the Myreque, we have at least the hope of finding salvation in this dark and oppressive land.")
        options(DialogueOption("veliaf", "Veliaf told me about Ivandis."), DialogueOption("thanks", "Okay, thanks."))
        label("veliaf")
            npc("Hmmm, how can I say this diplomatically. Veliaf is a good leader, but perhaps he shouldn't be voicing ideas about religious history.")
            player("But you don't even know what he said about Ivandis.")
            npc("I assume he's made suggestions that Ivandis isn't actually buried in this temple? If he has made such a claim, it's not something I'm prepared to talk about.")
            goto("questions")
        label("questions")
            options(DialogueOption("sure", "So, you're sure that Ivandis is buried here then?"), DialogueOption("proof", "What proof do you have that Ivandis is buried here?"),
                DialogueOption("history", "What do you know about the history of this temple?"), DialogueOption("more", "Is there somewhere that I might get more information on Ivandis?"),
                DialogueOption("thanks", "Okay, thanks."))
        label("sure")
            npc("If you don't mind me saying, that is a bit of a redundant question. All of the Seven Priestly Warriors are buried here, including Ivandis.")
            player("So where did this rumour that he's buried elsewhere come from then?")
            npc("Rumours come from all kinds of places. They are rarely true. I am sorry to be so blunt, but I'm offended that you challenge me on this.")
            goto("questions")
        label("proof")
            npc("Servants of Saradomin are not concerned with triffling matters such as proof. We have our faith, and our faith guides us.")
            player("So you don't actually know for sure that he is buried here?")
            npc("Please, do not challenge me on matters of faith.")
            goto("questions")
        label("history")
            npc("I know that it is built on the site where the Seven Priestly Warriors defended Misthalin against the evil vampyres. I also know that their sanctified and holy remains rest peacefully beneath us.")
            player("Have you checked that then? Have you seen their remains with your own eyes?")
            npc("Why would I need to? You'd have me dig up their blessed remains? For what?")
            goto("questions")
        label("more")
            npc("What little information there is, is probably already known to you.")
            player("So you have no further information on him that could possibly help me? Anything you know might be of use in freeing the poor people of Morytania.")
            npc("I have told you all I know. That is as much as I, or anyone, can do.")
            goto("press")
        label("press")
            options(DialogueOption("tomb", "Will you let me check Ivandis' tomb?"), DialogueOption("resistant", "Why are you so resistant to talking about history?"),
                DialogueOption("lives", "The lives of those pitiful few left in Morytania could rest on this!"), DialogueOption("ignorance", "Very well then. Morytania is lost to ignorance."),
                DialogueOption("thanks", "Okay, thanks."))
        label("tomb")
            npc("Absolutely not! What a disgrace that you should even ask! He rests pure and undisturbed beneath this hallowed earth!")
            player("We need to consider every possible thing which could help us!")
            npc("I don't see how that can help you! And if you continue in this vein, it will certainly hinder you for you shall not have my support!")
            goto("press")
        label("resistant")
            npc("I am not resistant at all, my friend. I would happily talk history with you for as long as you desire. You do not wish to speak of history though, just rumours.")
            player("I think you're holding something back! We really need all the help we can get!")
            npc("I understand that my friend, but digging up the remains of saintly heroes will not aid us in any way!")
            goto("press")
        label("lives")
            npc("And you know I would do anything to help those people.")
            player("I know. So please, help me as much as you can.")
            npc("Very well, but there is only so much I can do. Remember that I am still a priest of Saradomin.")
            npc("I know not if it will help, but please take this key. It will allow you access to a secret library here in the mausoleum. In there you may find what you're looking for, but I pray you never reveal this to me.")
            exec { player, _ ->
                addItemOrDrop(player, InAidListeners.LIBRARY_KEY)
                InAidOfTheMyreque.setStage(player, KEY)
            }
            item(Item(InAidListeners.LIBRARY_KEY), "Drezel gives you a key.")
            player("Thank you, Drezel.")
        label("ignorance")
            npc("Not ignorance my friend. There are ways to save Morytania from the vampyres. This is not one of them.")
            goto("press")
        label("key_again")
            exec { player, _ -> addItemOrDrop(player, InAidListeners.LIBRARY_KEY) }
            item(Item(InAidListeners.LIBRARY_KEY), "Drezel gives you a key.")
            player("Thank you, Drezel.")
        label("after")
            player("Thanks very much for your help. I really appreciate it.")
            npc("I just hope that all our sacrifices are worth it.")
        label("thanks")
            exec { _, _ -> }
    }
}
