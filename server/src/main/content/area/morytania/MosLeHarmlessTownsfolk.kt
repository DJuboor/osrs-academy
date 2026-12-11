package content.area.morytania

import content.quest.cabinfever.CabinFeverListeners
import content.quest.greatbrainrobbery.BrainItems
import content.quest.greatbrainrobbery.SmithAnchorDialogue
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction

/**
 * Mos Le'Harmless's talkers, word for word from the OSRS wiki transcripts (Pirate, Smith, Mike, Cavey Davey) and the
 * RuneScape wiki's Mos Le'Harmless monkey (archive/online). Cabin Fever owns the crew ids 3187-3196 and Bill Teach,
 * and the traders' Trade option; the crew's talk off the ship comes here through [answer].
 */
class MosLeHarmlessTownsfolk : InteractionListener {
    companion object {
        val PIRATES = intArrayOf(182, 3167, 3168, 3170)
        const val SMITH = 3162
        const val MIKE = 3166
        const val MONKEY = 4344
        const val CAVEY_DAVEY = 4358
        const val MONKEYSPEAK_AMULET = 4021
        const val WITCHWOOD_ICON = 8923

        /** Cabin Fever's crew walking the island: the pirates' talk. */
        fun answer(player: Player, npc: NPC): Boolean {
            DialogueLabeller.open(player, PirateDialogue(), npc)
            return true
        }
    }

    override fun defineListeners() {
        on(PIRATES, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, PirateDialogue(), node as NPC); true }
        on(SMITH, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, SmithDialogue(), node as NPC); true }
        on(MIKE, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MikeDialogue(), node as NPC); true }
        on(MONKEY, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MosMonkeyDialogue(), node as NPC); true }
        on(CAVEY_DAVEY, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, CaveyDaveyDialogue(), node as NPC); true }
    }
}

/** One of thirty greetings, at random. */
class PirateDialogue : DialogueLabeller() {
    companion object {
        val LINES = listOf(
            listOf("Yo ho ho and bottle of alcopop!"),
            listOf("Oooh arrh!", "No wait. That's a farmer."),
            listOf("Good day to you my dear sir!"),
            listOf("Arrh be off with ye!"),
            listOf("3 days at port for resupply then out on the high sea!"),
            listOf("Arrh arrh!"),
            listOf("Arrh ye scurvy sea dog!"),
            listOf("A pox on ye!"),
            listOf("Arrh! I be in search of buried treasure!"),
            listOf("Ahoy there!"),
            listOf("Avast me hearties!"),
            listOf("Shiver me timbers!"),
            listOf("You'll be joining Davey Jones in his locker!"),
            listOf("Arrrh ye lily livered landlubber!"),
            listOf("Arrh!"),
            listOf("Avast behind!", "*I'm not that fat!"),
            listOf("Batton down the hatches there's a storm a brewin!"),
            listOf("All hands on deck!"),
            listOf("Yo ho ho me hearties!"),
            listOf("Avast behind!"),
            listOf("Man overboard!"),
            listOf("Keel haul them I say!"),
            listOf("I think ye'll be taking a long walk off a short plank!"),
            listOf("Splice the mainbrace!"),
            listOf("I'm the scourge of the seven seas!"),
            listOf("Yo ho ho and a bottle of rum!"),
            listOf("Pieces of eight! pieces of eight!", "Oh wait that's the parrot's line."),
            listOf("Great blackbeard's beard!"),
            listOf("I'm the scourge of the six seas!", "*Don't you mean seven seas?", "I'm the scourge of the seven seas!"),
            listOf("Arrh I'll keel haul ye!")
        )
    }

    override fun addConversation() {
        player(ChatAnim.FRIENDLY, "Hello!")
        exec { player, _ -> loadLabel(player, "p" + RandomFunction.random(LINES.size)) }
        for ((i, lines) in LINES.withIndex()) {
            label("p$i")
            for (line in lines) {
                if (line.startsWith("*")) player(ChatAnim.HALF_ASKING, line.substring(1)) else npc(ChatAnim.NEUTRAL, line)
            }
        }
    }
}

/** Without the Book o' Piracy every trader on the island takes you for a new recruit. */
private fun DialogueLabeller.recruitLines() {
    npc(ChatAnim.HALF_ASKING, "Arr? Be ye wantin' te go on account with our gang o' fillibusters?")
    npc(ChatAnim.NEUTRAL, "The powder monkey be takin' a caulk after gettin' rowdy on bumboo, so there be plenty of room for ye.")
    player(ChatAnim.HALF_ROLLING_EYES, "Riiiiight...")
    player(ChatAnim.NEUTRAL, "I'll just be over here if you need me.")
}

class SmithDialogue : DialogueLabeller() {
    private fun kid(player: Player) = if (player.appearance.isMale) "lad" else "lass"

    override fun addConversation() {
        val p = player ?: return
        val kid = kid(p)
        exec { player, _ -> if (CabinFeverListeners.needsBook(player)) loadLabel(player, "recruit") }
        npc(ChatAnim.NEUTRAL, "Yer standin' in me light stranger. Can I sell ye somethin' that'll make ye move?")
        options(
            DialogueOption("shop", "Probably, let's see what you have."),
            DialogueOption("doubt", "I doubt it."),
            DialogueOption("cutlass", "That depends on if you have any cutlasses."),
            DialogueOption("anchor", "I have this anchor, can you fix it?", skipPlayer = true,
                optionIf = { player, _ -> inInventory(player, BrainItems.BROKEN_ANCHOR) })
        )
        label("recruit")
            player(ChatAnim.FRIENDLY, "Hello!")
            recruitLines()
        label("shop")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("doubt")
            npc(ChatAnim.ANNOYED, "Then move on stranger.")
        label("anchor")
            exec { player, npc -> DialogueLabeller.open(player, SmithAnchorDialogue(), npc); loadLabel(player, "end") }
        label("end")
        label("cutlass")
            npc(ChatAnim.LAUGH, "Cutlasses! Think yer a pirate now $kid?")
            player(ChatAnim.NEUTRAL, "Well, yes.")
            npc(ChatAnim.NEUTRAL, "Well, I have some cutlasses.")
            npc(ChatAnim.NEUTRAL, "I have Brass Hand Harry's Cutlass. Well, a load of them to be honest.")
            npc(ChatAnim.NEUTRAL, "Then there's Unlucky Jenkins' Lucky Cutlass. Lovely blade that.")
            npc(ChatAnim.NEUTRAL, "I've also got Gentleman Mallard's Rapier. Not a cutlass I know, but the finest blade ever wielded by a privateer.")
            npc(ChatAnim.ASKING, "Now, which would ye like to hear about?")
            options(
                DialogueOption("harry", "Brass Hand Harry's Cutlass."),
                DialogueOption("jenkins", "Unlucky Jenkins' Lucky Cutlass."),
                DialogueOption("mallard", "Gentleman Mallard's Rapier.")
            )
        label("harry")
            npc(ChatAnim.HAPPY, "A good choice!")
            npc(ChatAnim.NEUTRAL, "Ye may end up meeting Brass Hand Harry if ye hang around long enough.")
            npc(ChatAnim.NEUTRAL, "He lost his left arm to a canister round, but that didn't stop him much.")
            npc(ChatAnim.NEUTRAL, "Then he lost his right hand at the wrist fightin' the excise men off the coast of Karamja.")
            npc(ChatAnim.NEUTRAL, "Not bein' the sort to lie about mopin', he asked me to make him a cutlass with a brass gauntlet fixed to the handle, and rig it up with a load of straps so he could keep fightin'.")
            npc(ChatAnim.NEUTRAL, "He's a great man is Harry, but he keeps snappin' the straps while he's at sea, so he sells the cutlasses back to me in exchange for a new one.")
            npc(ChatAnim.NEUTRAL, "It's quite a good blade, but the big, brass gauntlet is what makes it worthwhile. It's big enough to fit over even a real gauntlet, so ye get extra protection to yer sword hand.")
            npc(ChatAnim.NEUTRAL, "I can sell ye one fer 1040 coins.")
            npc(ChatAnim.ASKING, "Interested?")
            options(DialogueOption("buy-harry", "Yes."), DialogueOption("no", "No."))
        label("buy-harry")
            exec { player, _ -> if (!buy(player, HARRYS_CUTLASS, 1040)) loadLabel(player, "poor") }
            npc(ChatAnim.HAPPY, "Here ye go. I've got a load of these left over if ye need more.")
        label("jenkins")
            npc(ChatAnim.SAD, "Arr, tis a sad tale to this sword.")
            npc(ChatAnim.NEUTRAL, "Jenkins was the lookout on the Jonah, a cursed vessel if there ever was one.")
            npc(ChatAnim.NEUTRAL, "One day his ship were attacked by another group of pirates durin' a fierce storm. One of their bowmen took a shot at the Cap'n of the vessel, but it were deflected off his compass and hit Jenkins in the back.")
            player(ChatAnim.AMAZED, "How unlucky!")
            npc(ChatAnim.NEUTRAL, "That weren't the worst of it $kid. He survived the fight, and the ship's surgeon was trying to get the arrow out when...")
            npc(ChatAnim.ASKING, "Are ye familiar with the spell bones to bananas?")
            player(ChatAnim.HALF_ASKING, "Yes, why?")
            npc(ChatAnim.NEUTRAL, "Well, due to a blow to the head he took in the fight, the surgeon cast that spell, thinking it was some sort of new healing spell.")
            npc(ChatAnim.NEUTRAL, "And he did so while touching Jenkins' ribs.")
            player(ChatAnim.ASKING, "And that killed him?")
            npc(ChatAnim.NEUTRAL, "No $kid!")
            npc(ChatAnim.NEUTRAL, "See, he survived, his bones turned to bananas, as a huge storm blew up and the crew debated what to do with him.")
            npc(ChatAnim.NEUTRAL, "But you see, the storm was actually the tail end of a hurricane that had swept the nearby jungle islands, and when it approached the ship it petered out, droppin' all manner of strange things onto the deck and into the ocean.")
            npc(ChatAnim.NEUTRAL, "The worst part was when the ship was bombarded with ravenous, hunger-crazed monkeys, the majority of which landed on Jenkins as he lay recoverin'.")
            player(ChatAnim.ASKING, "And that killed him?")
            npc(ChatAnim.NEUTRAL, "No $kid!")
            npc(ChatAnim.NEUTRAL, "See, what happened next, after the monkeys had had their way with him was...")
            player(ChatAnim.ANNOYED, "Look, I don't want to hear any more. Why would I want to buy his cutlass?")
            npc(ChatAnim.SAD, "Well, after the poor man passed on...")
            npc(ChatAnim.SAD, "In a final, terrifying, mashed potato coated tragedy...")
            npc(ChatAnim.NEUTRAL, "His shipmates found his cutlass was completely untouched.")
            npc(ChatAnim.NEUTRAL, "See, having been exposed to all the bad luck that Jenkins went through, the thing is unlikely to ever see anything that bad again.")
            npc(ChatAnim.HAPPY, "Hence, it must be lucky.")
            npc(ChatAnim.NEUTRAL, "Ye can have it fer 2560 coins.")
            npc(ChatAnim.ASKING, "Interested?")
            options(DialogueOption("buy-jenkins", "Yes.", skipPlayer = true), DialogueOption("no", "No."))
        label("buy-jenkins")
            exec { player, _ -> if (!buy(player, LUCKY_CUTLASS, 2560)) loadLabel(player, "poor") }
            npc(ChatAnim.HAPPY, "Here ye go. I hope it brings you luck.")
        label("mallard")
            npc(ChatAnim.NEUTRAL, "Well, I'll tell ye the story, but it'll take a great deal of convincin' for me to sell you this rapier.")
            npc(ChatAnim.NEUTRAL, "See, gentleman Mallard is a legend in these parts. His family had been rich, shipping all sorts of goods up and down the coast.")
            npc(ChatAnim.NEUTRAL, "Then their rivals got together and had their ships sunk, one after the other, and his business partners were all either bought off or had...accidents.")
            npc(ChatAnim.NEUTRAL, "With no money and only one ship left, he took to the life of a pirate, but no brigand was he.")
            npc(ChatAnim.NEUTRAL, "He took only from those men that had brought about his downfall, was fair with his men, and generous with his loot.")
            npc(ChatAnim.NEUTRAL, "Why, this island would have been wiped out by the shakes if he hadn't turned over his stash to buy medicine.")
            npc(ChatAnim.NEUTRAL, "One day his ship was attacked by a huge sea creature that swept the decks of men with its tentacles.")
            npc(ChatAnim.NEUTRAL, "The crew took to the lifeboats, and the last they saw of him the gentleman was stabbin' at the thing as it hauled the ship under the water.")
            npc(ChatAnim.NEUTRAL, "A week later about ten foot of tentacle washed up on the beach, with his rapier embedded in it to the hilt.")
            npc(ChatAnim.NEUTRAL, "I took it, cleaned it up, and I've been lookin' after it ever since.")
            npc(ChatAnim.NEUTRAL, "I can't let it go for less than 25600 coins, and even then that's a bargain.")
            npc(ChatAnim.ASKING, "Ye think ye have what it takes to wield it?")
            options(DialogueOption("buy-mallard", "Yes.", skipPlayer = true), DialogueOption("no", "No."))
        label("buy-mallard")
            exec { player, _ -> if (!buy(player, RAPIER, 25600)) loadLabel(player, "poor") }
            npc(ChatAnim.NEUTRAL, "I hope yer worthy enough to wield this, stranger. I'd hate te think Gentleman Mallard would be disappointed in me fer sellin' it to ye.")
        label("poor")
            npc(ChatAnim.LAUGH, "Smart $kid! Come and see me when ye have the coins fer it.")
        label("no")
            npc(ChatAnim.NEUTRAL, "Well I'll still be here if ye change yer mind.")
    }

    private fun buy(player: Player, item: Int, price: Int): Boolean {
        if (!inInventory(player, COINS, price)) return false
        if (freeSlots(player) < 1 && amountInInventory(player, COINS) != price) {
            sendMessage(player, "You don't have enough inventory space.")
            return false
        }
        if (!removeItem(player, Item(COINS, price))) return false
        addItemOrDrop(player, item)
        return true
    }

    private companion object {
        const val COINS = 995
        const val LUCKY_CUTLASS = 7140
        const val HARRYS_CUTLASS = 7141
        const val RAPIER = 7142
    }
}

class MikeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (CabinFeverListeners.needsBook(player)) loadLabel(player, "recruit") }
        npc(ChatAnim.NEUTRAL, "Wanna buy some clothes? Good quality, none of yer rags.")
        goto("menu")
        label("menu")
            options(
                DialogueOption("shop", "I'll take a look."),
                DialogueOption("no", "No thanks."),
                DialogueOption("hole", "Why does that shirt have a hole in it?"),
                DialogueOption("pillar", "Where did that pillar come from?")
            )
        label("recruit")
            player(ChatAnim.FRIENDLY, "Hello!")
            recruitLines()
        label("shop")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("no")
            npc(ChatAnim.ANNOYED, "Then what are you doin' in my shop? Move along.")
        label("hole")
            npc(ChatAnim.NEUTRAL, "It's to put your head through.")
            player(ChatAnim.HALF_ASKING, "In the stomach? Isn't that an odd place for a neck hole?")
            npc(ChatAnim.HALF_GUILTY, "Oh! It seems as if I must have slipped while cleaning it and put a bit of a hole in the front.")
            npc(ChatAnim.HALF_GUILTY, "Silly me.")
            player(ChatAnim.SUSPICIOUS, "What were you cleaning it with, a blood-covered scimitar?")
            npc(ChatAnim.SILENT, "...")
            npc(ChatAnim.ASKING, "If I say yes will you buy it?")
            player(ChatAnim.NEUTRAL, "No.")
            npc(ChatAnim.NEUTRAL, "Then no, I was not cleaning it with a blood-covered scimitar.")
            player(ChatAnim.ASKING, "Where do you get these clothes?")
            npc(ChatAnim.NEUTRAL, "Found em.")
            player(ChatAnim.SUSPICIOUS, "You found a bunch of slashed up clothing, some of which has been shoddily cleaned and stitched together?")
            npc(ChatAnim.NEUTRAL, "Yes.")
            npc(ChatAnim.ANNOYED, "Look, do you want in on this or not?")
            options(DialogueOption("shop", "I'll take a look."), DialogueOption("no", "No thanks."))
        label("pillar")
            npc(ChatAnim.ASKING, "You wanna buy it?")
            player(ChatAnim.ASKING, "Is it for sale?")
            npc(ChatAnim.ASKING, "Would you buy it if it was?")
            player(ChatAnim.ASKING, "If it was could you sell it to me?")
            npc(ChatAnim.ASKING, "If I couldn't would you still give me the money?")
            player(ChatAnim.NEUTRAL, "No.")
            player(ChatAnim.ASKING, "Where did this pillar come from?")
            npc(ChatAnim.NEUTRAL, "Dunno. There are a load of islands out this way, and a lot of them have little bits and pieces like this scattered around.")
            npc(ChatAnim.NEUTRAL, "The way I see it, there must have been some people out here at one point, then they went away.")
            player(ChatAnim.ASKING, "Where?")
            npc(ChatAnim.NEUTRAL, "Search me.")
            player(ChatAnim.NEUTRAL, "I'd rather not.")
    }
}

/** Without a monkeyspeak amulet it is all eeks; with one, a pirate's monkey (one of five, at random). */
class MosMonkeyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, if (!inEquipment(player, MosLeHarmlessTownsfolk.MONKEYSPEAK_AMULET)) "eek" else "m" + RandomFunction.random(5))
        }
        label("eek")
            npc(ChatAnim.NEUTRAL, "Eeekeek ookeek!")
        label("m0")
            npc(ChatAnim.NEUTRAL, "Arr!")
            player(ChatAnim.NEUTRAL, "Arr!")
            npc(ChatAnim.NEUTRAL, "Arr!")
            player(ChatAnim.NEUTRAL, "Arr!")
            npc(ChatAnim.NEUTRAL, "Arr!")
            player(ChatAnim.NEUTRAL, "Arr!")
            npc(ChatAnim.NEUTRAL, "Arr!")
            player(ChatAnim.NEUTRAL, "Arr!")
            npc(ChatAnim.NEUTRAL, "Bored now...")
        label("m1")
            npc(ChatAnim.SCARED, "Let me go, can't ye hear them? Howlin' in the dark...")
            player(ChatAnim.HALF_ASKING, "What do you mean?")
            npc(ChatAnim.SCARED, "I'm not hangin' around te be killed!")
            npc(ChatAnim.PANICKED, "The Horrors, the Horrors!")
        label("m2")
            npc(ChatAnim.ANNOYED, "I'm not goin' back in that brewery, not fer all the Bitternuts I can carry!")
        label("m3")
            npc(ChatAnim.SUSPICIOUS, "Are ye here for...the stuff?")
            player(ChatAnim.HALF_ASKING, "What?")
            npc(ChatAnim.SUSPICIOUS, "You know...the 'special' bananas?")
            player(ChatAnim.HALF_ASKING, "No...why do you ask?")
            npc(ChatAnim.NEUTRAL, "No reason. Have a nice day.")
        label("m4")
            npc(ChatAnim.ANGRY, "Arr! Yer messin with me monkey plunder!")
            player(ChatAnim.HALF_ASKING, "What?")
    }
}

class CaveyDaveyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                inEquipment(player, MosLeHarmlessTownsfolk.WITCHWOOD_ICON) -> loadLabel(player, "worn")
                inInventory(player, MosLeHarmlessTownsfolk.WITCHWOOD_ICON) -> loadLabel(player, "carried")
            }
        }
        npc(ChatAnim.SCARED, "Be ye mad? There be Horrors in this cave!")
        player(ChatAnim.HALF_ASKING, "What do you mean?")
        npc(ChatAnim.NEUTRAL, "Have ye ever heard of the sort of evil, flesh-eatin' horrors that dwell in the darkest pits of the world?")
        npc(ChatAnim.NEUTRAL, "The sort of dark, sanity-breakin' THINGS that cause the livin' to drop to their knees and weep for the fate of all creation?")
        npc(ChatAnim.ASKING, "Well, have ye?")
        player(ChatAnim.NEUTRAL, "Yes, I think I've killed a few of them as well.")
        npc(ChatAnim.NEUTRAL, "Well, that's ok then.")
        npc(ChatAnim.NEUTRAL, "But, ye'll need a Witchwood Icon from a slayer master if ye want te go in these caves and live.")
        player(ChatAnim.ASKING, "Why?")
        npc(ChatAnim.NEUTRAL, "Well, ye see them Jungle Horrors? Well down in the caves there be Cave Horrors.")
        npc(ChatAnim.SCARED, "They are bigger, badder, meaner, and have a howl that freezes the blood in yer veins.")
        npc(ChatAnim.NEUTRAL, "Wearin' earmuffs or a helmet won't work, cos them masks they wear make the sound magical. Only thing that works is wearin' a Witchwood Icon.")
        npc(ChatAnim.NEUTRAL, "That is, o'course, if ye can see them, cos if ye don't have any light down there then yer likely te be picked te bones by the insects before the Horrors get ye.")
        player(ChatAnim.NEUTRAL, "I see, thanks for the warning.")
        npc(ChatAnim.NEUTRAL, "Yer welcome.")
        label("carried")
            npc(ChatAnim.ANNOYED, "Be ye some form of simpleton? Do ye not hear the howlin' of the Horrors?")
            player(ChatAnim.HALF_GUILTY, "Well, I can hear something now you mention it...")
            npc(ChatAnim.SCARED, "That be them, howlin', always howlin'!")
            npc(ChatAnim.NEUTRAL, "If ye value yer limbs ye'll put that Icon round yer neck, and hope they don't come out into the light!")
            player(ChatAnim.NEUTRAL, "Err, all right, I'll get right on that.")
        label("worn")
            npc(ChatAnim.ASKING, "Be ye here te deal with the Horrors?")
            player(ChatAnim.NEUTRAL, "I might well give it a shot.")
            npc(ChatAnim.NEUTRAL, "Aye, well, keep yer Icon with ye if ye wants te walk out alive again.")
            player(ChatAnim.NEUTRAL, "Don't worry, I will.")
    }
}
