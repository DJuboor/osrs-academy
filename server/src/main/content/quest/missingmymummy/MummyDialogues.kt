package content.quest.missingmymummy

import content.data.Quests
import content.quest.missingmymummy.MissingMyMummy.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items

/** Missing My Mummy's talk, from the 2009 transcript. Labels follow its sections and anchors. */
private fun seen(p: Player, flag: String) = getAttribute(p, "/save:mummy:$flag", false)
private fun see(p: Player, flag: String) = setAttribute(p, "/save:mummy:$flag", true)
private fun holds(p: Player, id: Int) = inInventory(p, id)
private fun bodyDone(p: Player) = Q.has(p, Q.BODY) && Q.has(p, Q.HAND) && Q.count(p, Q.JAR, 4) == 4
private fun doubleDone(p: Player) = Q.has(p, Q.FURNITURE) && Q.has(p, Q.WINE) && Q.has(p, Q.GRAIN) && Q.count(p, Q.USHABTI, 3) == 3

/** Where Leela, Ali Morrisane and Reldo take up the quest before their own talk. */
object MummyHooks {
    private const val PLAIN = "mummy:plain"

    /** Their own dialogue, once: the menu's other choice reopens it past this hook. */
    private fun plain(player: Player): Boolean {
        if (!getAttribute(player, PLAIN, false)) return false
        removeAttribute(player, PLAIN)
        return true
    }

    fun reopenPlain(player: Player, npc: NPC) {
        setAttribute(player, PLAIN, true)
        runTask(player, 1) { openDialogue(player, npc.id, npc) }
    }

    @JvmStatic fun leela(player: Player, npc: NPC): Boolean {
        val stage = Q.stage(player)
        if (stage >= Q.COMPLETE) return false
        if (stage == 0 && !(isQuestComplete(player, Quests.PRINCE_ALI_RESCUE) && Q.meetsReqs(player))) return false
        runTask(player, 1) { DialogueLabeller.open(player, LeelaMummyDialogue(), npc) }
        return true
    }

    @JvmStatic fun ali(player: Player, npc: NPC): Boolean {
        if (plain(player) || Q.stage(player) < Q.STARTED) return false
        runTask(player, 1) { DialogueLabeller.open(player, AliMummyDialogue(), npc) }
        return true
    }

    @JvmStatic fun reldo(player: Player, npc: NPC): Boolean {
        val stage = Q.stage(player)
        if (plain(player) || stage < Q.STARTED || stage >= Q.COMPLETE) return false
        runTask(player, 1) { DialogueLabeller.open(player, ReldoMummyDialogue(), npc) }
        return true
    }
}

class LeelaMummyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Q.stage(player)) {
                0 -> "start"
                Q.STARTED -> "back"
                Q.READ_SCROLL -> "again"
                else -> "report"
            })
        }

        label("start")
            npc("Thank you. Al Kharid will forever owe you a debt for your help. In fact, I have something else I am working on, and you seem to have the first-hand knowledge of desert religions and burial rites to help me.")
            npc("Would you be interested in this quest?")
            options(
                DialogueOption("not-now", "Not Right Now", "I'd rather not be involved in another quest just now."),
                DialogueOption("accept", "Accept Quest", "Yes, I am glad all my time wandering around pyramids was useful. Another quest seems just about right for me now."),
                title = "Start Missing My Mummy?"
            )
        label("not-now")
            npc("Maybe later then.")
        label("accept")
            exec { player, _ -> player.questRepository.getQuest(Quests.MISSING_MY_MUMMY).start(player) }
            goto("instructions")

        label("instructions")
            npc("Well, I guess you want instructions then. I want you to head off to an ancient pyramid and talk to the inhabitant.")
            player("Sounds simple enough, if a less than complete description. Where is this pyramid situated and what sort of information do you want from the inhabitant?")
            npc("The pyramid we are after is on the coast, close to Uzer; in fact, it pre-dates Uzer, so is very ancient indeed.")
            npc("In those days, the pyramids did not have tops so are more properly called mastaba. We will stick with pyramid though, it is easier that way.")
            player("And the inhabitant?")
            npc("That could be more of a problem, I admit. The inhabitant I wish for you to contact is the mummy who was buried there, or whatever part of her turns out to be capable of communication.")
            npc("She is an ancient, wise Pharaoh Queen and I guess that she will be well guarded in the usual fiendish ways.")
            player("How can you be sure that this mummy won't decide to dismember me?")
            npc("I do not think I ever mentioned that it would be totally safe, that is why I am offering a nice cash bounty for you if you can make satisfactory contact.")
            npc("You will find that I have enabled you to access some doors and passages that mere robbers would not be able to use, though, so it should be relatively easy where entry is concerned.")
            player("How can you be sure of that?")
            npc("Worry about it not - trust me when I say it has been sorted out. Enough chit-chat, though, you have a journey to make.")

        label("back")
            npc("Ah, you are back. Do you have any news of the pyramid and its inhabitant?")
            exec { player, _ ->
                val any = holds(player, MummyIds.MUMMY_HAND) || holds(player, MummyIds.CANOPIC_JARS[0]) || holds(player, MummyIds.PYRAMID_JOURNAL) || holds(player, MummyIds.SCROLL_OF_THE_DEAD)
                if (!any) loadLabel(player, "nothing") else if (!holds(player, MummyIds.MUMMY_HAND)) loadLabel(player, "jar?")
            }
            player("I found a mummified hand, that must be something to do with this inhabitant.")
            npc("This is very bad news indeed, if the mummy has been dismembered - or even destroyed - my plans will be set back months.")
            player("You really must try to find out what caused this dismemberment and whether the rest of the mummy is still present in the pyramid.")
            goto("jar?")
        label("nothing")
            player("Nothing yet, sorry.")
            goto("instructions")
        label("jar?")
            exec { player, _ -> if (!holds(player, MummyIds.CANOPIC_JARS[0])) loadLabel(player, "journal?") }
            player("I also found a plain canopic jar.")
            npc("Hmm, this is not a good sign, it suggests the pyramid has been at least partially looted.")
            npc("You had best get back there quickly before any more damage is done. Unless you have more evidence, that is.")
            goto("journal?")
        label("journal?")
            exec { player, _ -> if (!holds(player, MummyIds.PYRAMID_JOURNAL)) loadLabel(player, "scroll?") }
            player("I found a journal too, which explains a few things.")
            npc("That is quite vague. What exactly is in this journal?")
            player("It seems the tomb robbers became trapped and succumbed to a curse. I am rather worried that the curse will affect me.")
            npc("Trust me, you shall not be affected by the curse; you are not just there to loot so will be fine. It does lessen the chances that the place has been fully looted, though, so this is good news of sorts.")
            goto("scroll?")
        label("scroll?")
            exec { player, _ ->
                val all = holds(player, MummyIds.MUMMY_HAND) || Q.has(player, Q.HAND) || hasAnItem(player, MummyIds.SENLITENS_MUMMY).exists()
                if (!(all && holds(player, MummyIds.CANOPIC_JARS[0]) && holds(player, MummyIds.SCROLL_OF_THE_DEAD))) loadLabel(player, "end")
            }
            player("Finally, I found a translated text.")
            npc("Excellent, can I just look at that for a moment?")
            exec { player, _ -> Q.setStage(player, Q.READ_SCROLL) }
            npc("Oh my, this does shed a whole new light on matters. It seems that the burial rituals performed on the Pharaoh Queen within the tomb will have split her up into various parts.")
            npc("You must reconstruct her presence before contact can be made properly. I am guessing that you will not have to totally reconstruct her, though.")
            player("So what am I supposed to do next? How do I reconstruct a mummy?")
            goto("scroll")
        label("end")
            exec { _, _ -> }

        label("again")
            npc("Hello again. Now we know what we are doing, things should progress speedily.")
            goto("scroll")
        label("scroll")
            npc("The scroll mentions that body, body double, spirit, shadow, personality and name were each split up. You will have to look for ways to re-unite these with the Pharaoh Queen.")
            goto("reconstruct")
        label("reconstruct")
            options(
                DialogueOption("body", "Can you tell me about the body and body double?"),
                DialogueOption("spirit", "What do you know about the spirit of the Pharaoh Queen?"),
                DialogueOption("name", "Personality and name? How can I find these?"),
                DialogueOption("shadow", "How can I reunite a shadow?"),
                DialogueOption("myself", "I think I can deal with this myself."),
            )
        label("body")
            npc("You need to gather all of the mummy's physical parts in order to complete the body. I imagine this means collecting the mummy and any canopic jars and replacing them in their original position. The canopic jars contain organs from the mummification process.")
            player("Yes, I know about canopic jars from my dealings with Icthlarin. What about the body double?")
            npc("The document you have states that the deceased was supplied with grave goods, which would be used to replace them in the hard labour required in the afterlife.")
            player("I'll have a read of it again, it sounds like the document has some potentially useful information.")
            goto("else")
        label("spirit")
            npc("The text is quite vague here, referring to the desert deities as contributing to the spirit of the land. I can only suspect that you will need to ensure that any religious sites in the pyramid are suitable for communing with Tumeken and his cohorts.")
            player("Can't you be a bit more precise?")
            npc("The documents you supply were an academic study, not a manual for our work, I am afraid. Guesswork is the best you will be getting.")
            player("True, but I am ever hopeful that I'll be talking to someone with mystical knowledge beyond their apparent experience. Sometimes I've been lucky.")
            goto("else")
        label("name")
            npc("The name of the Pharaoh Queen will probably need to be her full, ceremonial name, which will doubles be written down somewhere. Similarly, there must be some record of how she spent her life, which would be a start as far as rebuilding some idea of her personality.")
            player("So, documents it is. No one would know already?")
            npc("The pyramid pre-dates even Uzer, and that is pretty ancient. My research showed up very little of any use, so I am led to believe that any documents were interred in the pyramid and have not yet been recovered or translated.")
            player("I'll see what I can find, then.")
            goto("else")
        label("shadow")
            npc("I have no idea.")
            player("So you are totally in the dark on this?")
            npc("If that was a pun, you are not very funny. On the subject of shadow rebuilding, I know nothing much; no need to act as if you are any more informed.")
            player("I'll see what I can find, then.")
            goto("else")
        label("else")
            npc("Indeed, was there anything else you wanted to discuss?")
            goto("reconstruct")
        label("myself")
            npc("Farewell and good luck then.")

        label("report")
            player("I have reconstructed the Pharaoh Queen; my task is done.")
            npc("That you have; she contacted me in a vision and seems most lucid. The information she will be able to impart will be of incalculable value. As promised, there is a reward for you.")
            exec { player, _ -> finishQuest(player, Quests.MISSING_MY_MUMMY) }
    }
}

class GolemsRemainsDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("You should not be here, yet it is beyond my powers to evict you.")
        player("I'm here to find the inhabitant of this pyramid, would that be you?")
        npc("That is not the case. The true inhabitant is the Pharaoh Queen on the lower level. You are denied access to her. The curse will protect where I have failed.")
        goto("menu")
        label("menu")
            options(
                DialogueOption("curse", "Curse? What curse?"),
                DialogueOption("happened", "What happened to you then?"),
                DialogueOption("uzer", "You aren't like the golems I met in Uzer."),
                DialogueOption("bye", "I have nothing more to say."),
            )
        label("curse")
            npc("Those who spend time here will be cursed to live and not die though their flesh withers away. Only those welcomed by the Pharaoh Queen are immune to the curse.")
            player("So I'll turn into a skeleton, or something? This is terrible, no one warned me about this at all!")
            npc("Only the Pharaoh Queen, her family and their direct employees are immune. Or those without flesh. You may hope you are classified in one of these categories. Go now, I have no more to say on the matter.")
            goto("menu")
        label("happened")
            npc("Robbers like you assailed me with blunt weapons. I am physically destroyed. The curse claimed them as it will claim all.")
            goto("menu")
        label("uzer")
            npc("Uzer is a small village of no importance. There are no golems stationed there.")
            player("Well, I certainly saw some there. They looked different and had keyholes in their heads.")
            npc("I think your doom is upon you, for what you say makes you appear insane.")
            player("No, no, no. These were definitely golems just like you. Well, not quite like you, obviously, they could be given new orders through the holes in their heads after I repaired them.")
            npc("Are you sure your mental faculties are not disturbed, mortal? Do you feel that your cerebral tissues are rotting within your skull? Perhaps you have the curse?")
            goto("menu")
        label("bye")
            npc("Your fate will be deservedly grisly.")
    }
}

class GolemGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Halt, you are not permitted to pass.")
        player("I must speak to the Pharaoh Queen.")
        npc("Halt, you are not permitted to pass.")
        player("Don't you understand? I am here on a legitimate mission.")
        npc("Halt, you are not permitted to pass.")
        player("Seems like mindless violence may be the only solution to this mindless lump of rock.")
    }
}

class AliMummyDialogue : DialogueLabeller() {
    companion object {
        /** Sq'irk juice and the Thieving it is worth to Ali, by season. */
        val JUICE = listOf(Items.WINTER_SQIRKJUICE_10851 to ("Winter" to 350.0), Items.AUTUMN_SQIRKJUICE_10850 to ("Autumn" to 1350.0),
            Items.SUMMER_SQIRKJUICE_10849 to ("Summer" to 2350.0), Items.SPRING_SQIRKJUICE_10848 to ("Spring" to 3000.0))
        fun juice(p: Player) = JUICE.firstOrNull { inInventory(p, it.first) }
        private fun holdsCopy(p: Player) = hasAnItem(p, MummyIds.COPIED_PAPYRUS).exists()
        private fun holdsName(p: Player) = hasAnItem(p, MummyIds.NAME_PAPYRUS).exists()
        fun lostCopy(p: Player) = seen(p, "ali-copy") && !Q.has(p, Q.NAME_COPY) && !holdsCopy(p)
        fun lostName(p: Player) = seen(p, "ali-name") && !Q.has(p, Q.NAME) && !holdsName(p)
    }

    override fun addConversation() {
        npc("Hello ${player!!.username}. How's the adventuring going?")
        options(
            DialogueOption("plain", "Hi, Ali. Not bad. How are you?", skipPlayer = true),
            DialogueOption("tomb", "I have some questions about a tomb."),
        )
        label("plain")
            exec { player, npc -> MummyHooks.reopenPlain(player, npc) }
        label("tomb")
            exec { player, _ ->
                if (Q.stage(player) >= Q.COMPLETE) loadLabel(player, "gloat")
                else if (seen(player, "ali-asked")) loadLabel(player, "what")
            }
            npc("Well, I'm not sure why you'd think I know anything about tombs, or tell you if I did.")
            player("I've come across a journal in the tomb in question – it's conclusive proof that you are organising the looting that's going on there.")
            exec { player, _ -> see(player, "ali-asked") }
            goto("what")
        label("what")
            npc("What exactly do you need to know, then?")
            exec { player, _ ->
                if (lostCopy(player)) loadLabel(player, "lost-copy") else if (lostName(player)) loadLabel(player, "lost-name") else loadLabel(player, "questions")
            }
        label("lost-copy")
            player("I lost the document copy you gave me.")
            npc("Well, you'll just have to buy it again, I'm not a charity. The official Osman has a great fascination with the juice of sq'riks, which I sense might lead to some profit for me. If you can hand over a glass of sq'irk juice, I'll pass over a copy.")
            exec { player, _ -> removeAttribute(player, "/save:mummy:ali-copy") }
            goto("questions")
        label("lost-name")
            player("I seem to have misplaced a document you passed to me.")
            npc("Indeed. You seem to have misplaced these documents and I have a strange urge to pass them to you for no charge.")
            exec { player, _ -> addItemOrDrop(player, MummyIds.NAME_PAPYRUS) }
            goto("questions")
        label("gloat")
            npc("What exactly do you need to know, then?")
            player("I've just come to say that I solved the problem of the mummy, so all has ended well.")
            npc(ChatAnim.ANGRY, "Bah, where's the profit for me in all of this! Get out of my sight, you gloater!") // ends here: he sends the player away

        label("questions")
            options(
                DialogueOption("reunite", "I'm after ways to reunite the mummy in the pyramid.", skipPlayer = true),
                DialogueOption("men", "What exactly are you men after in the pyramid?", "What exactly are your men after in the pyramid?"),
                DialogueOption("gear", "Did you know that your gear seems to break easily?"),
                DialogueOption("nothing", "I can't think of anything sensible to ask."),
            )
        label("reunite")
            exec { player, _ -> if (seen(player, "ali-copy")) loadLabel(player, "original") }
            player("I'm after ways to reunite the mummy in the pyramid. I need to know about the name or personality in particular.")
            npc("The documents I sold to Reldo might help you with the personality side of things, I don't know, but the name I can certainly aid you with. I have a copy of Senliten's full, official name which I made from the original.")
            player("I can see where this is leading. What's your price?")
            npc("The official Osman has a great fascination with the juice of sq'irks, which I sense might lead to some profit for me. If you can hand over a glass of sq'irk juice, I'll pass over a copy.")
            player("What's the price for the original, by the way?")
            npc("Oh, I don't think any human could persuade me to part with it. If you are willing to pay me for a copy, I consider keeping the original an investment.")
            exec { player, _ -> if (juice(player) == null) loadLabel(player, "where-juice") }
            player("I just happen to have a glass of ${juice(player!!)?.second?.first ?: "Winter"} sq'irk juice here, hand over the document!")
            exec { player, _ ->
                val (id, season) = juice(player) ?: return@exec
                if (!removeItem(player, id)) return@exec
                addItemOrDrop(player, MummyIds.COPIED_PAPYRUS)
                see(player, "ali-copy")
                setAttribute(player, "mummy:ali-xp", season.second)
            }
            npc("There you go, may it profit us both.")
            exec { player, _ ->
                val xp = getAttribute(player, "mummy:ali-xp", 0.0)
                removeAttribute(player, "mummy:ali-xp")
                if (xp > 0) {
                    rewardXP(player, Skills.THIEVING, xp)
                    sendMessage(player, "You gain ${xp.toInt()} Thieving experience for your efforts.")
                }
                loadLabel(player, "questions")
            }
        label("where-juice")
            player("Where should I obtain this juice?")
            npc("There is a sorceress who lives in a tower to the south of here, within Al Kharid. You should talk to her, or her assistant.")
            goto("questions")
        label("original")
            npc("The documents I sold to Reldo might help you with the personality side of things, I don't know, but the name I can certainly aid you with. Then name you have a copy of, but I guess I could part with the original - for a fee, of course. It's a very nice looking item, though, you'd have to be more than humanly persuasive for me to part with it.")
            exec { player, _ ->
                if (!inEquipment(player, Items.RING_OF_CHAROSA_6465) || seen(player, "ali-name")) loadLabel(player, "questions")
            }
            player("(Persuade)I am sure no one else will ever need it, it's just taking space you could use for more profitable items.")
            exec { player, _ -> addItemOrDrop(player, MummyIds.NAME_PAPYRUS); see(player, "ali-name") }
            npc("You are right. Take the old thing away.")
            goto("questions")
        label("men")
            npc("Loot. All they found was some old documents, so I sent them back for gold.")
            player("Can you tell me more about these documents?")
            npc("Some I kept – they were quite decorative – some I sold to Reldo for translation as they were gibberish to me, and some I had scraped clean and used as fliers for the businesses of Al Kharid. I get a commission on that last deal, of course.")
            player("Well, they seem to be dead now. I think they fell victim to the pyramid's curse.")
            npc("Perils of their job, I guess. I suppose it will save me wages, but the lack of loot is very distressing.")
            options(
                DialogueOption("business", "You certainly know how to run a business", "You certainly know how to run a business."),
                DialogueOption("callous", "How can you be so callous?"),
            )
        label("business")
            npc("Indeed – no time for squeamishness when you need to make cash. I won't have a comfortable home if I act all soft-hearted.")
            goto("questions")
        label("callous")
            npc("It's the case of me versus the world, you know? I'd rather they be dead than me starve, if it comes down to it.")
            goto("questions")
        label("gear")
            npc("What makes you say this?")
            player("The pyramid is littered with broken gear, all AMCE stuff that you supplied.")
            npc("The men I sent clearly ignored the instructions. I can't be held responsible.")
            goto("questions")
        label("nothing")
            exec { _, _ -> }
    }
}

class ReldoMummyDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Hello there.", "How can I help you today?")
        options(
            DialogueOption("pyramid", "I'd like to talk about a pyramid."),
            DialogueOption("plain", "Something else.", skipPlayer = true),
            title = "Choose an option:"
        )
        label("plain")
            exec { player, npc -> MummyHooks.reopenPlain(player, npc) }
        label("pyramid")
            exec { player, _ ->
                if (seen(player, "reldo-praise")) loadLabel(player, "how-goes")
                else if (seen(player, "reldo-asked")) loadLabel(player, "flyer")
            }
            npc("I'm afraid I'm a busy man. I can't just answer general questions, you know.")
            exec { player, _ -> if (seen(player, "ali-asked")) loadLabel(player, "ali-sold") }
            player("I need information about the personality or name of the mummy inhabiting this pyramid - so it is quite specific information.")
            npc("Oh, yes. I have been sold some documents recently by that rascal Ali Morrisane.")
            goto("documents")
        label("ali-sold")
            player("Ah, but I have reason to believe that you know about certain documents from this pyramid, the ones that Ali Morrisane sold to you.")
            npc("Oh, sorry, those documents and that pyramid, yes, yes.")
            goto("documents")
        label("documents")
            player("Great, I need this information pretty desperately, could I have them, please?")
            npc("It's not quite that easy - firstly explain what you need exactly.")
            player("Well, I need to know about the name or personality of the Pharaoh Queen who inhabits the pyramid, so I can reconstruct her from her separate parts.")
            npc("Well, that sounds fascinating and I'd love to help. The documents Ali Morrisane sold to me do indeed contain the information you seek.")
            player("What's the problem, then, you seem less than happy?")
            npc("The documents appear to be a partial life history, which would go a long way to explaining the personality of this entity. If I can copy the document you can certainly have the original, but I need to be sure I am copying it correctly. In order to ensure that certain symbols are as they should be in my copies, I would require some other documents of the same period, in the same hand.")
            player("Would it matter if the documents were damaged? Ali mentioned that he made some into fliers, but he had the papyrus scraped clean first.")
            exec { player, _ -> see(player, "reldo-asked") }
            goto("flyer")
        label("flyer")
            npc("If you have one of those Al Kharidian flyers I can see what I can do in order to help with my studies. Do you happen to have one in your bags?")
            exec { player, _ -> if (!inInventory(player, Items.AL_KHARID_FLYER_7922)) loadLabel(player, "no-flyer") }
            player("I certainly do, feel free to take a look.")
            npc("Excellent, yes, this is certainly an example of a palimpsest.")
            player("A what?")
            npc("A document where you can see several sets of writing on top of one another. Ali's cheap nature means the papyrus wasn't fully cleaned, so I can make out the writing below. This flier looks like it also contains a series of ritual praises for the Pharaoh Queen.")
            player("Is this good?")
            exec { player, _ ->
                if (removeItem(player, Items.AL_KHARID_FLYER_7922)) { addItemOrDrop(player, MummyIds.SCROLL_OF_PRAISE); see(player, "reldo-praise") }
            }
            npc("It is great, not only have I some additional script to work with, but my initial copies were accurate. You may take the original if it is of use to you, with my thanks.")
            player("Many thanks, Reldo.")
        label("no-flyer")
            player("Sorry, not at the moment, but it's not so far to get one.")
            npc("Quite so, I believe the flier lad plies his trade at the far northern part of Al Kharid, a mere stroll from here. I'll wait while you fetch one.")
        label("how-goes")
            npc("How goes the matter of the mummy's personality?")
            exec { player, _ ->
                if (Q.has(player, Q.PERSONALITY) || hasAnItem(player, MummyIds.SCROLL_OF_PRAISE).exists()) loadLabel(player, "no-progress")
            }
            player("I've lost the document you provided.")
            npc("Luckily for you, I have obtained it once more through channels you need not be concerned with. Try not to mislay it again.")
            exec { player, _ -> addItemOrDrop(player, MummyIds.SCROLL_OF_PRAISE) }
        label("no-progress")
            player("I've made no progress since we last met, in fact.")
            npc("I have important matters to deal with, try not to bother me with idle chit-chat.")
    }
}

class PharaohQueenDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Greetings, traveller.")
        exec { player, _ -> if (!(holds(player, MummyIds.COPIED_PAPYRUS) && !Q.has(player, Q.NAME_COPY))) loadLabel(player, "original?") }
        player("Greetings, your Majesty. Is this papyrus of any use to you?")
        exec { player, _ -> if (removeItem(player, MummyIds.COPIED_PAPYRUS)) Q.restore(player, Q.NAME_COPY, "name", verb = "partially restored", prefix = "You hand over the papyrus. ") }
        npc("Yes indeed, this reminds me of my name, although I can tell there is much wrong in this version.")
        goto("original?")
        label("original?")
            exec { player, _ -> if (!(holds(player, MummyIds.NAME_PAPYRUS) && !Q.has(player, Q.NAME))) loadLabel(player, "praise?") }
            player("I also have this papyrus, even better than the last.")
            exec { player, _ -> if (removeItem(player, MummyIds.NAME_PAPYRUS)) Q.restore(player, Q.NAME, "name", verb = "restored", prefix = "You hand over the papyrus. ") }
            npc("Yes indeed, this reminds me of my name, this version seems perfect.")
            goto("praise?")
        label("praise?")
            exec { player, _ -> if (!(holds(player, MummyIds.SCROLL_OF_PRAISE) && !Q.has(player, Q.PERSONALITY))) loadLabel(player, "initial") }
            player("Furthermore, is this scroll of any use to you?")
            exec { player, _ -> if (removeItem(player, MummyIds.SCROLL_OF_PRAISE)) Q.restore(player, Q.PERSONALITY, "personality", verb = "restored", prefix = "You hand over the papyrus. ") }
            npc("Yes indeed, this reminds me of my personality and deeds. I thank you for this gift.")
            goto("initial")

        label("initial")
            options(
                DialogueOption("reconstruction", "Can I talk to you about your reconstruction?", optionIf = { p, _ -> !Q.fullyRestored(p) }),
                DialogueOption("leela", "Can I talk to you about Leela?"),
                DialogueOption("robbers", "Can I talk to you about tomb robbers?", "Can I talk to you about the tomb robbers?"),
                DialogueOption("history", "Can I talk to you about history?"),
                DialogueOption("bye", "I have nothing more to say."),
            )
        label("bye")
            npc("Tread softly in the land of the living.")

        label("reconstruction")
            npc("I am anxious to converse with the one who sent you and see why she seeks my wisdom. What is it you wish to work upon?")
            goto("work")
        label("work")
            options(
                DialogueOption("q-body", "Can you tell me about the body and body double?"),
                DialogueOption("q-spirit", "What would you know about bolstering your spirit?"),
                DialogueOption("q-name", "Personality and name? How can I find these?"),
                DialogueOption("q-shadow", "How can I reunite your shadow?"),
                DialogueOption("bye", "I think I can deal with this myself."),
            )
        label("q-body")
            exec { player, _ -> if (bodyDone(player)) loadLabel(player, "body-done") }
            npc("You must restore all four canopic jars, my body and my hand to their places in this chamber. By this I will be physically complete.")
            goto("work")
        label("body-done")
            npc("My body is restored fully, there is no more you can do.")
            exec { player, _ -> if (doubleDone(player)) loadLabel(player, "double-done") }
            npc("By restoring all of my grave goods, my body double will be able to replace me in the afterlife so that I may concentrate upon the realm of the living. You must restore the statue of me, the ushabti, to its former glory. You must also replenish the spiced wine and the pot of wheat, and repair my furniture. When all of this is done, you will have served well.")
            goto("work")
        label("double-done")
            npc("My body double is restored fully, there is no more you can do.")
            goto("work")
        label("q-spirit")
            exec { player, _ -> if (Q.count(player, Q.STATUE, 5) == 5) loadLabel(player, "spirit-done") }
            npc("By restoring all of the altars in this place by the power of Prayer you will restore my links to the deities of this land.")
            npc("When all of this is done, you will have served well.")
            goto("work")
        label("spirit-done")
            npc("My spiritual place is restored fully, there is no more you can do.")
            goto("work")
        label("q-name")
            exec { player, _ ->
                loadLabel(player, when { Q.has(player, Q.NAME) && Q.has(player, Q.NAME_COPY) -> "name-done"; Q.has(player, Q.NAME_COPY) || Q.has(player, Q.NAME) -> "name-partial"; else -> "name-none" })
            }
        label("name-none")
            npc("My use-name, Senliten, is not the full name that identifies me in the great scheme. This name was written upon a papyrus on the upper level of this tomb. You must recover this and return it to me or its contents in order to give me a sense of my place in the cosmos.")
            goto("work")
        label("name-partial")
            npc("My use-name, Senliten, is not the full name that identifies me in the great scheme and the papyrus you have supplied is flawed. This name was written upon a papyrus on the upper level of this tomb. You must recover this and return it to me or its contents in order to give me a sense of my place in the cosmos.")
            goto("work")
        label("name-done")
            npc("My name is restored fully, there is no more you can do.")
            exec { player, _ -> if (Q.has(player, Q.PERSONALITY)) loadLabel(player, "personality-done") }
            npc("The deeds of my life are forgotten with the passing of years. These deeds were written upon a papyrus on the upper level of this tomb. You must recover this and return it to me or its contents in order to remind me what I once was.")
            goto("work")
        label("personality-done")
            npc("I am fully reminded of my past deeds, there is no more you can do.")
            goto("work")
        label("q-shadow")
            exec { player, _ -> if (Q.count(player, Q.SHADOW, 5) == 5) loadLabel(player, "shadow-done") }
            npc("Even a Pharaoh is but a shadow of Tumeken's glory. Go to the shrine of Tumeken, ignite the flames there and defeat the shadows. This will reinforce my shadows as you symbolically defeat the darkness.")
            goto("work")
        label("shadow-done")
            npc("I am fully reunited with my shadow, there is no more you can do.")
            goto("work")

        label("leela")
            exec { player, _ -> if (Q.fullyRestored(player)) loadLabel(player, "leela-full") }
            npc("I have no memory of such a name.")
            player("She is the one who sent me here to make contact with you.")
            npc("I am glad to be remembered. The solitude of the centuries weighs heavily upon the bearing of a Queen.")
            goto("initial")
        label("leela-full")
            npc("I have talked with Leela now, she should be treated with respect by those who wish to go far.")
            player("Why did she contact you and what is all this about respect?")
            npc("All will be revealed when the momentous times are come. Have patience and ancient wrongs will be righted.")
            goto("initial")

        label("robbers")
            exec { player, _ -> if (Q.fullyRestored(player)) loadLabel(player, "robbers-full") }
            npc("The ones who seek to steal are beset by my curses and become guardians. Irony is served as revenge.")
            player("Will I be cursed, too? I don't want to become a skeleton.")
            npc("You were protected before you set foot in here, young one. There are conclusions to be made which may or may not be reached.")
            player("Well that is a relief, at least.")
            goto("initial")
        label("robbers-full")
            npc("The ones who seek to steal are beset by my curses and become guardians. Irony is served as revenge. With the coming of my rebirth, the mortal, too, will protect me as befits my station.")
            player("Will I be cursed, too? I don't want to become a skeleton.")
            npc("You were protected before you set foot in here, young one. Once I would have said an excess, now my silence may tell you more than my words once did.")
            player("Well that is a relief, at least, while still remaining confusing.")
            goto("initial")

        label("history")
            exec { player, _ -> if (Q.fullyRestored(player)) loadLabel(player, "history-full") }
            npc("I will answer to the best of my ability, but note well that until reunited my faculties are dulled.")
            goto("queenhistory")
        label("history-full")
            npc("What history would you like to know?")
            goto("queenhistory")
        label("queenhistory")
            options(
                DialogueOption("lands", "Can you tell me about your lands and palaces?"),
                DialogueOption("religion", "Can you tell me of religion?"),
                DialogueOption("deeds", "Can you tell me of your life and deeds?"),
                DialogueOption("afterlife", "Can you tell me of life after death?"),
                DialogueOption("bye", "I have nothing more to say."),
            )
        label("lands")
            npc("I was, in life, ruler of these lands from the plains of Uzer to the forests of Ullek. From the new settlement of Sophanem to the untamed hunting grounds of the Bedabin.")
            player("You talk of forests and plains, what kind of lands were these?")
            npc("Lands rich in resources, granite, sandstone, timber and game. You seem surprised by this?")
            player("Well the lands are now mostly deserts and, although Sophanem is a town, the rest are ruins, I think.")
            npc("I fear our enemies must have fallen upon us after my demise. We were ever beset from the North.")
            player("Who would these enemies be, then?")
            exec { player, _ -> if (isQuestComplete(player, Quests.DESERT_TREASURE)) loadLabel(player, "zaros") }
            npc("Dark forces of which you are happily not fully aware. Ever plotting in the dark lands of Morytania. During my reign we defeat them temporarily with the aid of the Stern Judges. Icthlarin be praised for his strength and wisdom.")
            goto("zamorak")
        label("zaros")
            npc("That vile creature Zaros and his minions. Ever plotting in the dark lands of Morytania. During my reign, we defeated him temporarily with the aid of the Stern Judges. Icthlarin be praised for his strength and wisdom.")
            goto("zamorak")
        label("zamorak")
            player("I thought that Zamorak was always the root of evil?")
            exec { player, _ -> if (!Q.fullyRestored(player)) loadLabel(player, "dulled") }
            npc("I have never heard of this Zamorak you speak of, I assume he is a newcomer to this world.")
            player("Well, he's an immortal deity, I guess you'll find out about him soon enough. What was that about Stern Judges?")
            npc("The Stern Judges, the facelss ones, are Icthlarin's workers in the lands of the living. They see all, wield great power and are reborn through death. What more fitting servants could he have?")
            player("What was that about rebirth through death, and why are they called faceless ones?")
            npc("The Judges have a central mystery in that one of their numbers must die in order to give life to the others. You can see how this appealed to Icthlarin.")
            npc("They can also take any form they choose, any face that is of use. The power to rule is much enhanced when one's advisors can speak with traitors using the face of another.")
            player("I don't doubt. Were these Judges minor deities, spirits or something else? It all seems a bit strange that I haven't heard of them before.")
            npc("Like many of the servants of the gods, and indeed like the newcomer gods worshipped by most in the North, the stern Judges were not native to this world.")
            npc("Icthlarin, in his wisdom, foresaw that he would need servants to do his bidding among mortals. He thus transported the faceless ones to these lands.")
            player("So, where are they now?")
            npc("I am still recovering my knowledge in some areas and must admit that I do not know.")
            npc("Perhaps they were no longer needed and returned to their own plane. Perhaps they were freed by Icthlarin from their vows of obedience.")
            npc("It is a subject I will look into in due time.")
            goto("queenhistory")
        label("dulled")
            npc("If you wish to know more, you must further restore my faculties.")
            goto("queenhistory")
        label("religion")
            npc("As you will know, the chief deities of these lands are Tumeken, the sun that gives life and punishes, and Elidinis, the water that gives life and soothes.")
            player("Icthlarin seems very popular, too.")
            npc("Icthlarin is indeed powerful and exerts his force on the mortal world. While he is the force that brings life through death, Amascut is she who brings death through life. Together they maintain the balance.")
            player("Amascut and Icthlarin seem to be in opposition now. Amascut is known as 'The Devourer' and didn't seem very friendly to me at all.")
            npc("You may think this, yet mortals do not always see the purpose behind the ways of the immortal.")
            npc("For all that death is undesirable to the living, we must die or the lands would be overrun with our children and our children's children.")
            npc("Do not judge the deathbringer lest she judges you.")
            player("What do you know of Scabaras?")
            npc("Scabaras cleanses mind and body through solitude. His followers are always deep thinkers, coming to conclusions tempered by lack of distractions.")
            npc("If you wish for a life of study, you can do no better than to follow his ways.")
            npc("By the example of the dung beetle we learn that the unpalatable may be transformed into life through a proper attitude.")
            player("I think that, like Amascut, Scabaras has changed since you last were able to communicate with the world.")
            exec { player, _ -> if (!Q.fullyRestored(player)) loadLabel(player, "dulled") }
            npc("I sense things are not as they were, that there is dissent where there once was cooperation. The ways of the greater powers are mysterious, yet this is something that worries me greatly. Perhaps the situation is able to be altered by you mortals, we will see in time.")
            player("I am pretty sure I have annoyed Amascut and having a deity as an enemy isn't my idea of sensible. I would hope to be involved if ever you plan to return her to her old, friendly ways.")
            npc("Friendly is not the phrase I would use to describe Amascut. You will be contacted, however, if ever I have plans to investigate this situation.")
            goto("queenhistory")
        label("deeds")
            npc("I lived in defence of my realm, as all rulers do. I provided an heir in my son Osmumten, as a good ruler does, and guaranteed the continuation of both the realm and the bloodline.")
            player("Were there any notable occurrences in your reign?")
            npc("I pride myself that no notable occurrences occurred. This mastaba, however, my burial place and testament to my power; this was a thing not seen before.")
            player("So this is the first pyramid? Do you know that they are quite common now?")
            npc("That is gratifying, imitation is flattery indeed. It is dissapointing, however, that my creation of such a thing is blurred by these later copies.")
            player("Well, the others are somewhat differently shaped, so you are distinguished by that, at least. Is there any other legacy you are proud of?")
            npc("I mention my bloodline, the power that is transmitted to this day. Interruptions and diversions are inflicted upon the true flow of power but you are righting the course, albeit unwittingly.")
            player("I see, or rather I see the extent that you seem to wish me to.")
            goto("queenhistory")
        label("afterlife")
            npc("Ichtlarin takes those who die into new life. Whether this is new life after death or new life instead of death is something only he can decide.")
            player("Why were you split up when you died, though? It all seems rather odd to me.")
            npc("In order to enter the afterlife in a full existence and not be reborn as a mortal, the deceased must be both mentally prepared and physically treated in the correct fashion.")
            npc("As a member of the royal bloodline, I was prepared mentally and destined to be worthy.")
            player("What effect does reassembling you have?")
            npc("As you will have realised, I am merely being returned to my proper state of burial. It is sometimes the case, for wise rulers such as I, to make themselves available to their descendants.")
            npc("By reassembling my burial place you will make it possible for me to contact the world of the living, even to talk to those not directly related such as yourself.")
            player("Who performs these rituals?")
            npc("A priest of Icthlarin is trained from their earliest days to be adept in these operations, which they will only perform upon the devout and deserving. In most cases, of course, simple burial suffices. Most are not worthy enough to enter the afterlife.")
            player("What if mistakes are made by the priest?")
            npc("The process is more often twisted rather than mistakes being made - after all, Icthlarin is a deity and thus rather able to make good any minor mistakes by his devout followers.")
            player("Twisted? What sort of effect would this have?")
            npc("If certain parts of the separation process are performed out of order or upon a living victim, the victim will be caught in a state between living and death. They may also be bound to the will of a person who controls certain parts of the ritual or physical portions of the one so afflicted. Such things are not good to discuss without good reason however.")
            player("Quite so, it sounds horrible.")
            npc("Horrible, maybe; although the Stern Judges were masters of the art. Sometimes foul deeds must be done in the pursuit of further good.")
            goto("queenhistory")
    }
}
