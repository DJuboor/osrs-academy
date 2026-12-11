package content.quest.throneofmiscellania

import content.data.Quests
import content.quest.throneofmiscellania.ThroneOfMiscellania.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * The castle's people through Throne of Miscellania and the regency after it. Lines are the RuneScape wiki's transcript
 * where it records 2009's marriage version (Vargas's offer, the treaty, the ceremony), the OSRS transcript elsewhere
 * (archive/online/{rs,osrs}/transcripts-quests), and the OSRS NPC transcripts for Ghrim, Vargas and the workers
 * (archive/online/osrs/transcripts-npcs, fetched 2026-11-11). `%n` is the player's Fremennik name.
 */

private const val GHRIM = NPCs.ADVISOR_GHRIM_1375
private fun royalDone(player: Player) = isQuestComplete(player, Quests.ROYAL_TROUBLE)
private fun heirName(player: Player) = if (Courtship.partner(player) == Courtship.BRAND) "Prince Brand" else "Princess Astrid"

/** King Vargas: the offer, the treaty and its pen, the marriage and the people, the ceremony. */
class VargasDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        fun f(s: String) = Courtship.fill(p, s)
        val brand = Courtship.partner(p) == Courtship.BRAND
        val child = if (brand) "son" else "daughter"

        exec { player, _ ->
            val s = Q.stage(player)
            loadLabel(player, when {
                s == 0 -> "intro"
                s == Q.STARTED -> "sigrid-not-yet"
                s == Q.SIGRID -> "diplomacy"
                s < Q.TREATY -> "convinced-not-yet"
                s == Q.TREATY -> if (inInventory(player, Items.TREATY_3896)) "treaty" else "convinced-not-yet"
                s == Q.PEN -> if (inInventory(player, Items.GIANT_PEN_3898)) "pen" else "pen-not-yet"
                s < Q.COMPLETE -> "marry"
                royalDone(player) -> "after-royal"
                else -> "after"
            })
        }

        label("intro")
        npc("Who are you? Who seeks audience with the King of this fair land of Miscellania?")
        player(f("I am known in these lands as %n, Your Majesty. I come in search of a quest."))
        npc(ChatAnim.HAPPY, "Ah, it pleases me to see such enthusiasm!")
        npc("I was once an adventurer such as yourself; even while fulfilling my duties as King of Miscellania, I would roam the lands in search of adventure, and strike down mighty foes with a single blow!")
        npc("Unfortunately, I was a little too daring, and attempted to brave the icelands, where I finally met my match.")
        npc(ChatAnim.SAD, "I survived, barely, but I was cursed for the rest of my life to stay in this form. Which leaves me incapable of performing my duties as ruler.")
        npc("This is why I am looking for an exceptional soul to be regent of this fair kingdom of Miscellania.")
        exec { player, _ ->
            if (!isQuestComplete(player, Quests.HEROES_QUEST) || !isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)) {
                sendMessage(player, "You need to have completed Heroes' Quest and The Fremennik Trials to start this quest.")
                loadLabel(player, "end")
            }
        }
        options(DialogueOption("accept", "Yes.", skipPlayer = true), DialogueOption("decline", "No.", skipPlayer = true),
            title = "Start the Throne of Miscellania quest?")
        label("accept")
        player("If I may be so bold, Your Majesty, I think Miscellania would rest in capable hands with me.")
        exec { player, _ -> if (Q.stage(player) == 0) { startQuest(player, Quests.THRONE_OF_MISCELLANIA); Courtship.choose(player) } }
        npc(ChatAnim.LAUGH, f("Hahaha! You are bold, %n, but then I have yet to see a good ruler who was not."))
        npc("You will first have to demonstrate your worth. You are a good warrior, that I do not doubt; however ruling also requires a good grasp of diplomacy.")
        npc("We have been at war with neighbouring Etceteria for hundreds of years; however, I think both of us have rather lost our appetite for hostilities.")
        npc("Now may be an opportune time to make amends. If you manage to negotiate peace with them, then you will truly have shown your skill as a diplomat.")
        player("Then do not stray far, Your Majesty, for soon I shall return.")
        npc("Wait! There is one more matter to discuss... a mere formality, of course.")
        npc("By Miscellanious tradition, one may not become ruler of the kingdom if one is not part of the royal family.")
        npc("You will have to convince either my daughter, Princess Astrid, or my son, Prince Brand, to marry you.")
        player(ChatAnim.THINKING, "And you say this is a mere formality, Your Majesty?")
        npc("I am sure they won't be able to resist your heroic charms. You can ask Ghrim for advice; that's what he's here for, after all.")
        goto("end")
        label("decline")
        player("I'm afraid I must decline, Your Majesty. The call of adventure is too strong for me to accept a sedentary life.")
        npc("I can assure you that I managed to heed that same call, and ruling this land was no hindrance to me. However, I understand your decision. Fare thee well!")
        goto("end")

        label("sigrid-not-yet")
        player("Your Majesty.")
        npc(f("How are you getting on, %n? Have you talked to Queen Sigrid of Etceteria?"))
        player("Not yet, Your Majesty.")
        goto("end")

        label("diplomacy")
        player("Your Majesty.")
        npc(f("How are you getting on, %n? Have you talked to Queen Sigrid of Etceteria?"))
        player("I have, Your Majesty. She says she will agree to peace as long as Miscellania recognises Etceteria as a sovereign nation.")
        npc(ChatAnim.ANGRY, "Hmph! You can tell her I'll officially recognise her country as soon as she changes the Etceterian national anthem.")
        player(ChatAnim.ASKING, "Why is that, Your Majesty?")
        npc(ChatAnim.ANGRY, "It's insulting! The title alone, ''You're Stupid, We're the Best'', should be enough to give you an idea!")
        exec { player, _ -> Q.setStage(player, Q.VARGAS_ANTHEM) }
        player("I'm sure I can convince her there are better anthems.")
        goto("end")

        label("convinced-not-yet")
        player("Your Majesty.")
        npc(f("How are you getting on, %n? Have you convinced Sigrid yet?"))
        player("Not yet, Your Majesty.")
        goto("end")

        label("treaty")
        player("Your Majesty.")
        npc(f("How are you getting on, %n? Have you convinced Sigrid yet?"))
        player("I have here a treaty awaiting your signature.")
        exec { player, _ -> if (removeItem(player, Items.TREATY_3896)) Q.setStage(player, Q.PEN) }
        npc("I doubt I will be able to hold an ordinary pen well enough to sign the treaty. You will have to find a pen large enough for me to hold.")
        goto("end")

        label("pen-not-yet")
        player("Your Majesty.")
        npc(f("How are you getting on, %n? Have you found me a pen yet?"))
        player("Not yet, Your Majesty.")
        goto("end")

        label("pen")
        player("Your Majesty.")
        npc(f("How are you getting on, %n? Have you found me a pen yet?"))
        player("Here it is, Your Majesty.")
        exec { player, _ -> if (removeItem(player, Items.GIANT_PEN_3898)) Q.setStage(player, Q.SIGNED) }
        npc(ChatAnim.HAPPY, "Excellent! And now, with a flourish, I sign the end of the rivalry between our two proud kingdoms!")
        npc("Now, has my $child agreed to marry you?")
        goto("answer")

        label("marry")
        player("Your Majesty.")
        npc(f("How are you getting on, %n? Has my $child agreed to marry you?"))
        goto("answer") // a label does not run on into the next
        label("answer")
        exec { player, _ -> loadLabel(player, if (Courtship.engaged(player)) "agreed" else "not-agreed") }
        label("not-agreed")
        player("Not yet, Your Majesty.")
        npc("Well, keep at it then!")
        goto("end")
        label("agreed")
        player(if (brand) "He has, Your Majesty." else "She has, Your Majesty.")
        npc(ChatAnim.HAPPY, "Excellent, excellent.")
        exec { player, _ -> loadLabel(player, if (MiscKingdom.approval(player) >= Q.APPROVAL_NEEDED) "ceremony" else "unsupported") }
        label("unsupported")
        npc("Ghrim tells me that the population is not yet very supportive of the idea of having you as ruler. You should try to gain their support.")
        goto("end")
        label("ceremony")
        npc(ChatAnim.HAPPY, "Ghrim tells me that the population would be glad to have you as a ruler.")
        npc("I see no reason to delay your regency any further. Ghrim, please proceed with the ceremony.")
        npc(ChatAnim.NEUTRAL, GHRIM, "Yes, sir.")
        npc(ChatAnim.NEUTRAL, GHRIM, "We are gathered here today to witness the rise of a new hero to the regency of the Kingdom of Miscellania, to continue the work of our great King Vargas who is unfortunately now no longer able to rule.")
        npc(ChatAnim.NEUTRAL, GHRIM, f("By the powers invested in me by the Miscellaneous Constitution, I declare thee, %n, to be the new Regent of this fair kingdom."))
        npc(ChatAnim.HAPPY, GHRIM, "May you bring success and prosperity to Miscellania and to all of its people.")
        player(ChatAnim.THINKING, "...is that all?")
        npc("That is all. I wish you luck as Regent. Speak to Ghrim if you require assistance.")
        exec { player, _ -> if (!Q.complete(player)) finishQuest(player, Quests.THRONE_OF_MISCELLANIA) }
        goto("end")

        label("after")
        player("Your Majesty.")
        npc(ChatAnim.ANGRY, "That fool Sigrid! What does she think she's doing?")
        player(ChatAnim.ASKING, "Excuse me, your Majesty?")
        npc(f("Ah, %n. I apologise, but I'm rather busy at the moment."))
        player("What's going on, your Majesty?")
        npc(f("I'm busy, %n. You'd better talk to Ghrim."))
        goto("end")

        label("after-royal")
        npc(ChatAnim.HAPPY, f("Thank you for your work in bringing peace back to these islands, %n."))
        npc("I hear that the Etceterians have also pledged to give you some of their resources, as thanks for preventing war once again.")
        npc("How is the kingdom faring?")
        player("Everything is fine, your Majesty.")
        npc("Remember, speak to Ghrim if you require assistance.")
        label("end")
    }
}

/** Queen Sigrid: the peace, the anthems and the treaty. */
class SigridDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = Q.stage(player)
            loadLabel(player, when {
                s <= Q.STARTED || s == Q.SIGNED -> "ramble"
                s == Q.SIGRID -> "talked-not-yet"
                s == Q.VARGAS_ANTHEM -> "awful"
                s == Q.NEW_ANTHEM -> "found-not-yet"
                s < Q.TREATY -> when {
                    inInventory(player, Items.GOOD_ANTHEM_3895) -> "approval"
                    inInventory(player, Items.AWFUL_ANTHEM_3894) -> "disapproval"
                    else -> "found-not-yet"
                }
                s < Q.SIGNED -> "signed-yet"
                else -> "after"
            })
        }

        label("ramble")
        npc("Hello.")
        player("Er...Hello, Your Majesty.")
        npc("Have you come for a particular reason? I am a busy Queen, you know. I had to attend the opening of a new orphanage this morning.")
        player("Yes, I...")
        npc("And this afternoon I shall be receiving the Embassador of Karamja and accompanying him on his week-long tour of Etceteria.")
        player("Er, I...")
        npc(ChatAnim.HAPPY, "Then this evening we shall be putting on a grand ball! All of the kingdom's nobility will be present!")
        player("If I m...")
        npc(ChatAnim.SAD, "Oh, who am I kidding...nothing ever happens here. I always wanted to be a princess when I was a girl. If I'd been told it would be like this, I wouldn't have bothered.")
        player("Your Majesty!")
        npc(ChatAnim.ASKING, "Yes? Did you want something?")
        exec { player, _ -> loadLabel(player, if (Q.stage(player) == Q.STARTED) "offer" else "nothing") }
        label("nothing")
        player("...actually, no.")
        goto("end")
        label("offer")
        player("I have been sent by King Vargas to negotiate a treaty of peace between your two great nations.")
        npc(ChatAnim.LAUGH, "Great nations? Don't make me laugh. Still, peace sounds like a nice idea. He will, of course, have to recognise Etceteria officially as a sovereign nation.")
        player(ChatAnim.ASKING, "This isn't already the case?")
        npc("I'm afraid not. Last time we met I called him a pompous old fool for thinking he was still worth anything as an adventurer.")
        npc("He promptly declared war, claiming the land of Etceteria belonged to Miscellania.")
        npc(ChatAnim.LAUGH, "When he realised neither of us had an army, he was ever so angry!")
        player("What happened then?")
        npc("He set off for the icelands to prove me wrong and, well, I expect you saw what happened to him.")
        exec { player, _ -> Q.setStage(player, Q.SIGRID) }
        player("I shall go ask him to officially recognise Etceteria.")
        goto("end")

        label("talked-not-yet")
        npc("Hello. Have you talked to Vargas yet?")
        player("Not yet, Your Majesty.")
        goto("end")

        label("awful")
        npc("Hello. Have you talked to Vargas yet?")
        player("I have, Your Majesty. He says he will recognise the country when you change your anthem.")
        npc(ChatAnim.ANGRY, "What? But it's a great anthem, I composed it myself! Listen!")
        npc(ChatAnim.HAPPY, "''You're stupid, we're the best, Etceteria beats the rest! and Queen Sigrid is very pretty, King Vargas is a fool, hey, nonny-nonny!''")
        player("I'm afraid he insisted, Your Majesty.")
        npc(ChatAnim.SAD, "Well, it can't be helped I suppose...")
        npc("You'll have to find a bard to write a new one though. And there isn't a bard to be had for love nor money in Etceteria.")
        exec { player, _ -> Q.setStage(player, Q.NEW_ANTHEM) }
        player("I'll see what I can do, Your Majesty.")
        goto("end")

        label("found-not-yet")
        npc("Hello. Have you found a new anthem yet?")
        player("Not yet, Your Majesty.")
        goto("end")

        label("disapproval")
        npc("Hello. Have you found a new anthem yet?")
        player("Yes, Your Majesty, but I'm afraid it isn't very good.")
        npc("Let's see now...")
        npc("'Etceteria, Etceteria, Oh what a great country it is, Etceteria, Etceteria, So I wrote a song about it.'")
        npc("'It's somewhere in the sea, And it looks very nice, If it weren't for your ancestors, It wouldn't be there at all,'")
        npc("'And when things aren't going too well, We sing this lovely song, And then we'll all feel so much better, It won't take very long.'")
        npc(ChatAnim.ANNOYED, "Oh dear, no, this simply won't do. Find a better one.")
        goto("end")

        label("approval")
        npc("Hello. Have you found a new anthem yet?")
        player("Yes, Your Majesty.")
        npc("Let's see now...")
        npc("'Etceteria, Etceteria, Of our country we are proud! Etceteria, Etceteria, Let all sing its name out loud!'")
        npc("'Rising high above the water, The jewel of the North! Our mothers and our fathers, To build this land came forth!'")
        npc("'And in the times of darkness, Sing praises of our land! And in our hearts we can be sure, Our victory is at hand!'")
        npc(ChatAnim.HAPPY, "Why, this is quite good! I'm surprised!")
        exec { player, _ ->
            if (removeItem(player, Items.GOOD_ANTHEM_3895)) {
                addItemOrDrop(player, Items.TREATY_3896)
                Q.setStage(player, Q.TREATY)
            }
        }
        npc("Here is a treaty declaring what we've mutually agreed to. I've already signed, so all it needs is King Vargas' signature and it'll be official.")
        goto("end")

        label("signed-yet")
        npc("Hello. Has Vargas signed the treaty yet?")
        exec { player, _ ->
            loadLabel(player, if (Q.stage(player) >= Q.PEN || inInventory(player, Items.TREATY_3896)) "not-signed" else "lost-treaty")
        }
        label("not-signed")
        player("Not yet, Your Majesty.")
        goto("end")
        label("lost-treaty")
        player(ChatAnim.SAD, "I'm afraid I lost it, Your Majesty.")
        npc(ChatAnim.ANNOYED, "How silly of you. I'll make you another.")
        exec { player, _ -> addItemOrDrop(player, Items.TREATY_3896) }
        goto("end")

        label("after")
        player("Your Majesty...")
        npc(ChatAnim.ANGRY, "Vargas, you irritating fool. 'Warmongering harpy', indeed!")
        player(ChatAnim.ASKING, "Sorry?")
        npc("Oh, I apologise. I was merely thinking out loud.")
        player("How is your kingdom faring?")
        npc("It could be better. Now, if you don't mind, I'm rather busy.")
        player("Very well, your Majesty.")
        label("end")
    }
}

/**
 * Advisor Ghrim: advice through the quest, the anthem's correction, and the regent's kingdom (its state, the
 * collection, the interface, his book). [remote] is NPC Contact: the coffers stay out of reach.
 */
class GhrimDialogue(private val remote: Boolean = false) : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        fun f(s: String) = Courtship.fill(p, s)
        val stage = Q.stage(p)
        val brand = Courtship.partner(p) == Courtship.BRAND
        val him = if (brand) "him" else "her"
        val sir = "@g[Sir,Madam]"
        if (stage >= Q.COMPLETE) MiscKingdom.catchUp(p)
        val percent = MiscKingdom.percent(p)
        // one roll of what the subjects gathered, shown and delivered alike
        val gathered = if (stage >= Q.COMPLETE && MiscKingdom.points(p) > 0) MiscKingdom.resources(p) else emptyMap()
        val space = MiscKingdom.spaceNeeded(p, gathered)

        exec { player, _ ->
            val killed = getAttribute(player, MiscKingdom.ATTR_KILLED, false)
            if (killed) removeAttribute(player, MiscKingdom.ATTR_KILLED)
            loadLabel(player, when {
                stage == 0 -> "pre"
                stage < Q.COMPLETE -> if (killed) "killed" else "quest"
                else -> if (killed) "regent-killed" else "regent"
            })
        }

        label("pre")
        npc("Greetings, $sir.")
        npc("The King needs someone to take over the rule of the Kingdom. If I were you, I should consider the position.")
        options(DialogueOption("diary", "About my Achievement Diary...", skipPlayer = true), DialogueOption("end", "Nothing, thanks."))

        label("killed")
        npc("Greetings, $sir.")
        npc(ChatAnim.ANNOYED, "I should tell you right away that killing the people of this Kingdom will not make you popular with anyone.")
        goto("quest-route")
        label("quest")
        npc("Greetings, $sir.")
        goto("quest-route") // a label is a stage of its own: the lines above it do not run on into it
        label("quest-route")
        exec { player, _ ->
            val s = Q.stage(player)
            val awful = inInventory(player, Items.AWFUL_ANTHEM_3894)
            val good = inInventory(player, Items.GOOD_ANTHEM_3895)
            loadLabel(player, when {
                s == Q.AWFUL_ANTHEM && awful -> "correct"
                s == Q.GOOD_ANTHEM && !good -> "lost-good"
                else -> "menu"
            })
        }
        label("correct")
        player("I got Prince Brand to compose a new Etceterian anthem for me, but it's awful!")
        npc("Oh dear. Well, that is only to be expected. May I see it, please?")
        player("Here you go.")
        goto("fix") // the line above does not run on into the label
        label("fix")
        npc("Hmm, yes...allow me to make a few adjustments.")
        exec { player, _ ->
            if (removeItem(player, Items.AWFUL_ANTHEM_3894)) {
                addItemOrDrop(player, Items.GOOD_ANTHEM_3895)
                Q.setStage(player, Q.GOOD_ANTHEM)
            }
        }
        npc("There you go, $sir. Are there any other matters in which I may be of assistance?")
        goto("menu")
        label("lost-good")
        player(ChatAnim.SAD, "I lost the corrected anthem you gave me.")
        npc("Do you have another copy of the prince's anthem for me to correct?")
        exec { player, _ -> loadLabel(player, if (inInventory(player, Items.AWFUL_ANTHEM_3894)) "has-awful" else "no-awful") }
        label("has-awful")
        player("Yes, here it is.")
        goto("fix")
        label("no-awful")
        player("I'm afraid I don't have one.")
        npc("If you bring me another, I can correct it. Are there any other matters in which I may be of assistance?")
        goto("menu") // a label is a stage of its own: the line above does not run on into it

        label("menu")
        options(
            DialogueOption("doing", "What am I meant to be doing again?"),
            DialogueOption("peace", "How do I make peace with Etceteria?", optionIf = { pl, _ -> Q.stage(pl) < Q.SIGNED }),
            DialogueOption("woo", "How am I supposed to get the ${if (brand) "Prince" else "Princess"} to marry me?",
                optionIf = { pl, _ -> !Courtship.engaged(pl) }),
            DialogueOption("support", "How do I gain the support of the population?", skipPlayer = true),
            DialogueOption("more", "Is there anything else you can tell me?"),
            DialogueOption("diary", "About my Achievement Diary...", skipPlayer = true))

        label("doing")
        npc(when {
            stage < Q.SIGNED -> "Negotiating peace with Etceteria, $sir."
            !Courtship.engaged(p) -> "Wooing the fair ${heirName(p)}, $sir."
            else -> "Gaining the support of the population, $sir. Currently, $percent% of the population supports you."
        })
        exec { player, _ -> if (Q.stage(player) >= Q.SIGNED && Courtship.engaged(player)) loadLabel(player, "verdict") else loadLabel(player, "end") }

        label("peace")
        npc(when (stage) {
            Q.STARTED -> "You should go talk to Queen Sigrid of Etceteria."
            Q.SIGRID -> "You should talk to the King."
            Q.VARGAS_ANTHEM -> "You should go talk to Queen Sigrid of Etceteria."
            Q.NEW_ANTHEM -> "You should find someone to compose a new anthem for Etceteria."
            Q.AWFUL_ANTHEM -> "You should get another copy of that anthem."
            Q.GOOD_ANTHEM -> "You should show the anthem to Queen Sigrid."
            Q.TREATY -> "You should show the treaty to the King."
            else -> "You should find a way to make the nib and body for a very large pen."
        })
        goto("end")

        label("woo")
        val c = Courtship.court(p)
        when {
            c == 0 -> npc("I think you may find that talking to $him would be a good way to start.")
            brand && c == 1 -> npc("You could hardly go wrong with a gift of flowers, and of course talking to him is important. He is also very receptive of praise for his musical performance.")
            brand && c == 2 -> npc("You seem to have impressed him at least somewhat. He has quite the sweet tooth, and is very fond of cake, if you take my meaning...")
            !brand && c == 1 -> {
                npc("I have watched the admirers come and go, trying to win her heart, and I can tell you this is no easy task.")
                npc("You can hardly go wrong with a gift of flowers, and of course talking to her is important. I also hear she favours suitors who knows how to dance.")
            }
            !brand && c == 2 && Courtship.flag(p, Courtship.GIFT) -> npc("You seemed to have impressed her at least somewhat.")
            !brand && c == 2 -> {
                npc("You seem to have impressed her at least somewhat.")
                npc("She is quite the archer, and collects bows, if you take my meaning...")
            }
            Courtship.flag(p, Courtship.EMOTE) -> npc("When the time comes to actually ask for ${if (brand) "his" else "her"} hand in marriage, do not forget the engagement ring.")
            else -> {
                npc("${if (brand) "He" else "She"} has grown very fond of you; you would do well to show you are fond of $him too.")
                npc("When the time comes to actually ask for ${if (brand) "his" else "her"} hand in marriage, do not forget the engagement ring.")
            }
        }
        goto("end")

        label("support")
        player("How do I gain the support of the population?")
        npc("King Vargas would often go and help out his subjects in their daily tasks, when he was still able to do so, and they loved him dearly for it. Currently $percent% of the population supports you.")
        label("verdict")
        npc(if (MiscKingdom.approval(p) >= Q.APPROVAL_NEEDED) "This is enough for you to become Regent; I should talk to King Vargas if I were you."
            else "You will need 75 % of the population in your support in order to become Regent.")
        goto("end")

        label("more")
        npc("What would you like to know, $sir?")
        options(
            DialogueOption("king", "What can you tell me about the King?"),
            DialogueOption("prince", "What can you tell me about the Prince?"),
            DialogueOption("princess", "What can you tell me about the Princess?"),
            DialogueOption("queen", "What can you tell me about Queen Sigrid?"))
        label("king")
        npc("King Vargas was once a brave and noble adventurer, well-loved by his subjects. Unfortunately, he was cursed while seeking a quest in the icelands to the north, and is now unable to reign.")
        goto("end")
        label("prince")
        npc("Prince Brand has always dreamed of becoming a famous bard; unfortunately, his musical and literary skills are somewhat lacking.")
        npc("He has no interest in ruling the kingdom, and seems to spend his time daydreaming or composing quite awful poems, and sagas of totally mundane events.")
        npc("He is rather vain, if you'll pardon my saying so; he will greatly appreciate any compliments on his poetry. He also has quite a sweet tooth.")
        goto("end")
        label("princess")
        npc("Princess Astrid thinks she'd be perfectly capable of ruling the kingdom, but her father doesn't trust her enough by herself.")
        npc("Especially since she devotes herself to the - as the King sees it - cowardly skill of archery rather than the noble skill of melee combat...")
        npc("She is fond of jewellery, and of course she collects bows. She is also quite the conversationalist.")
        npc(if (!brand && Courtship.engaged(p)) "Many have tried to capture her attention, but you are the first to succeed."
            else "She has many admirers, but has yet to be impressed by any of them.")
        goto("end")
        label("queen")
        npc("Queen Sigrid is quite envious of King Vargas, since he has the larger kingdom.")
        npc("The King and she have never seen eye-to-eye, but I think if you approach her you may find her quite reasonable.")
        goto("end")

        label("diary")
        exec { player, npc -> if (!remote) runTask(player, 1) { player.dialogueInterpreter.open(GHRIM, npc) } }
        goto("end")

        // ---- the regency ----
        label("regent-killed")
        npc("Greetings, Your Royal Highness.")
        npc(ChatAnim.ANNOYED, "Your Royal Highness, I should tell you right away that killing the people of this Kingdom will not make you popular with anyone.")
        goto("regent-menu")
        label("regent")
        npc("Greetings, Your Royal Highness.")
        goto("regent-menu") // a label is a stage of its own: the lines above it do not run on into it
        label("regent-menu")
        options(
            DialogueOption("faring", "How is the Kingdom faring?"),
            DialogueOption("manage", "How do I manage the kingdom?"),
            DialogueOption("ruling", "What am I meant to be doing again?"),
            DialogueOption("diary", "About my Achievement Diary...", skipPlayer = true, optionIf = { _, _ -> !remote }))

        label("faring")
        npc(if (royalDone(p)) "Your subjects are content, your Highness." else "Your subjects are worried about the possibility of war, but they are still happy to work for you.")
        exec { player, _ -> loadLabel(player, if (gathered.isEmpty()) "nothing" else "offer") }
        label("nothing")
        npc("Your current approval rating is $percent%. I'm afraid your subjects have not yet collected anything.")
        goto("distribution")
        label("offer")
        npc("Your current approval rating is $percent%. Would you like to collect the resources gathered by your subjects?")
        options(DialogueOption("collect", "Yes", "Yes, please."), DialogueOption("keep", "No", "No, thank you."))
        label("collect")
        exec { player, _ -> loadLabel(player, if (space > 0) "space" else "list") }
        label("space")
        npc("Let me check if you have made enough space in your bank, Your Royal Highness.")
        npc("I'm afraid you will need $space more free space${if (space == 1) "" else "s"} in your bank to hold all the items your subjects have collected.")
        goto("end")
        label("list")
        npc(ChatAnim.HAPPY, "Here is a list of what your subjects have collected.")
        exec { player, _ ->
            if (MiscKingdom.points(player) > 0) {
                setAttribute(player, "misc:collected", gathered.map { Item(it.key, it.value) })
                setAttribute(player, MiscKingdom.ATTR_REMOTE + ":next", remote)
                MiscKingdom.deliver(player, gathered)
                runTask(player, 1) { openInterface(player, MiscKingdom.COLLECTED) }
            }
        }
        goto("end")
        label("keep")
        npc("Very well, Your Royal Highness.")
        label("distribution")
        npc("This is how your subjects are distributing their effort.")
        exec { player, _ -> runTask(player, 1) { MiscKingdom.open(player, remote) } }
        goto("end")

        label("manage")
        if (MiscKingdom.extended(p)) {
            npc("Your loyal subjects work hard to collect resources for you. Every day they bring what they have collected to the castle. The resources which they collect are coal from the rocks to the north, maple logs from the trees")
            npc("to the east, herbs from the garden just outside the castle, and tuna and swordfish fished at the port to the south. Etceteria has also pledged you teak and mahogany logs from their trees to the north, and seeds")
            npc("from their farm to the south. They are paid from the money in the coffers; each day, one-tenth of the money in the coffers is distributed to them. A maximum of 75k is paid to your subjects and the Etceterians, and the")
            npc("coffers can store up to 7.5 million gp. Another thing which affects the amounts of resources collected is your approval rating. The more your subjects love you, the more they will be motivated to work hard. King Vargas")
            npc("would often go and help out his subjects in their daily tasks, when he was still able to do so, and they loved him dearly for it. Finally, you can choose how much of their efforts your subjects devote to each resource; of")
            npc("course, the harder they work at collecting one, the less time they have to spend collecting the others.")
        } else {
            npc("Your loyal subjects work hard to collect resources for you. Every day they bring what they have collected to the castle. The resources which they collect are coal from the rocks to the north, maple logs from the trees")
            npc("to the east, herbs from the garden just outside the castle, and tuna and swordfish fished at the port to the south. They are paid from the money in the coffers; each day, one-tenth of the money in the coffers is")
            npc("distributed to them. A maximum of 50k is paid to your subjects and the coffers can store up to 5 million gp. Another thing which affects the amounts of resources collected is your approval rating. The more your")
            npc("subjects love you, the more they will be motivated to work hard. King Vargas would often go and help out his subjects in their daily tasks, when he was still able to do so, and they loved him dearly for it. Finally, you")
            npc("can choose how much of their efforts your subjects devote to each resource; of course, the harder they work at collecting one, the less time they have to spend collecting the others.")
        }
        exec { player, _ ->
            val has = inInventory(player, Items.GHRIMS_BOOK_3901) || inBank(player, Items.GHRIMS_BOOK_3901)
            loadLabel(player, if (has) "end" else "book")
        }
        label("book")
        npc("Have you got a copy of my book? It explains everything in more detail.")
        player("No, I don't...")
        npc("Here, you can have this one, I have plenty spare.")
        exec { player, _ -> addItemOrDrop(player, Items.GHRIMS_BOOK_3901) }
        player(ChatAnim.HAPPY, "Thanks!")
        goto("end")

        label("ruling")
        npc("Ruling the Kingdom, Your Royal Highness.")
        npc("And making sure that the king doesn't cause any more trouble.")
        label("end")
    }
}

/** After the list of what was collected closes: the delivery, then the kingdom's interface. */
class GhrimAfterCollection(private val remote: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        npc("I shall tell your subjects to deliver your resources to your storage right away, Your Royal Highness.")
        npc("This is how your subjects are distributing their effort.")
        exec { player, _ -> runTask(player, 1) { MiscKingdom.open(player, remote) } }
    }
}

/** The guards at the throne room's doors: only a member of the Heroes' Guild is let through. */
class ThroneGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ -> loadLabel(player, if (getAttribute(player, Q.ATTR_ENTERED, false) || Q.stage(player) > 0) "back" else "halt") }
        label("halt")
        npc(ChatAnim.ANGRY, "Halt! Who goes there?")
        player(Courtship.fill(p, "My name is %n, will you not let me through?"))
        npc("I'm afraid the King won't give an audience to anyone except a worthy hero.")
        exec { player, _ -> loadLabel(player, if (isQuestComplete(player, Quests.HEROES_QUEST)) "hero" else "no-hero") }
        label("no-hero")
        npc("If you become a member of the Heroes' Guild, he will definitely grant you an audience.")
        goto("end")
        label("hero")
        player("I am a member of the Heroes' Guild; does that not show my worth?")
        exec { player, _ -> setAttribute(player, Q.ATTR_ENTERED, true) }
        npc("Then you may pass.")
        goto("end")
        label("back")
        npc("Welcome back, @g[Sir,Madam].")
        label("end")
    }
}

/** Derrik while the King needs a pen: the giant nib from an iron bar. His anvil talk stays his own (DerrikDialogue). */
class DerrikNibDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.FRIENDLY, "Good day, @g[Sir,Madam]. Can I help you with anything?")
        options(DialogueOption("anvil", "Can I use your anvil?", skipPlayer = true),
            DialogueOption("nib", "I have a slightly strange request..."),
            DialogueOption("nothing", "Nothing, thanks."))
        label("anvil")
        exec { player, npc -> runTask(player, 1) { player.dialogueInterpreter.open(NPCs.DERRIK_1376, npc) } }
        goto("end")
        label("nib")
        player("The King needs to sign a treaty, but is unable to because he lacks a pen large enough for him to hold. Could you make me a nib of the right size?")
        npc(ChatAnim.THINKING, "Hm...I may be able to manage that. What sort of size?")
        player("About the size of a helm should do it.")
        npc("All right, but I'll need an iron bar to make it from.")
        exec { player, _ -> loadLabel(player, if (inInventory(player, Items.IRON_BAR_2351)) "bar" else "no-bar") }
        label("no-bar")
        player("I don't have one with me.")
        npc("Well, come back when you have one.")
        goto("end")
        label("bar")
        player("I have one here.")
        npc("Good. Just a minute...")
        exec { player, _ -> if (removeItem(player, Items.IRON_BAR_2351)) addItemOrDrop(player, Items.GIANT_NIB_3897) }
        npc(ChatAnim.HAPPY, "Here you go! One giant pen nib!")
        goto("end")
        label("nothing")
        label("end")
    }
}

/**
 * The four islanders the regent helps (Leif's maples, Magnus's coal, Frodi's fish, Gunnhild's herb garden): their
 * lines, the approval poll (2009: "you can check your approval rating by asking the villager you are helping"), the
 * full storerooms, and Gunnhild's rakes and sickles at 15 coins.
 */
class IslanderDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        val id = npc!!.id
        val done = Q.complete(p)
        val percent = MiscKingdom.percent(p)
        val royal = if (done) ", Your Royal Highness" else ""
        val doing = when (id) {
            NPCs.LUMBERJACK_LEIF_1395 -> "I'm cutting down maple trees for their wood. It's a living."
            NPCs.MINER_MAGNUS_1396 -> "I'm mining coal. It's pretty tough going."
            NPCs.GARDENER_GUNNHILD_1398 -> "I'm weeding this herb garden. It's hard work! I also sell a few gardening supplies."
            else -> if (done) "You know very well what I'm doing, Your Royal Highness." else "I'm painting my toenails... what's it look like I'm doing? Silly outsider..."
        }
        exec { player, _ ->
            loadLabel(player, when {
                MiscKingdom.storeroomsFull(player) -> "full"
                Q.stage(player) >= Q.STARTED -> "menu"
                else -> "greet"
            })
        }
        label("full")
        npc("The storerooms are full, your Highness. You should talk to Advisor Ghrim to collect what we've gathered for you.")
        goto("end")

        label("menu")
        npc(if (done) "Good day, Your Royal Highness." else "Hello.")
        options(DialogueOption("talk", npc!!.name + ".", skipPlayer = true), DialogueOption("poll", "Your approval rating.", skipPlayer = true))
        label("poll")
        player(ChatAnim.THINKING, "What do people think of me around here?")
        npc(when {
            done && percent >= 75 -> "You are universally adored, Your Royal Highness. At the last poll, $percent% of the population supported you."
            done && percent >= 50 -> "You are well regarded, Your Royal Highness. At the last poll, $percent% of the population supported you."
            done && percent >= 25 -> "Your people are growing dissatisfied with the regime, Your Royal Highness. At the last poll, $percent% of the population supported you."
            done -> "Your people grow restless, Your Royal Highness. At the last poll, $percent% of the population supported you."
            percent >= 75 -> "You seem remarkably popular for a newcomer to these lands. At the last poll, $percent% of the population liked you."
            percent >= 50 -> "You haven't been here for very long, but people are reasonably fond of you. At the last poll, $percent% of the population liked you."
            percent >= 25 -> "You haven't really won the heart of the locals, if you see what I mean. At the last poll, only $percent% of the population liked you."
            else -> "You've not been making many friends since you arrived here. At the last poll, only $percent% of the population liked you."
        })
        goto("end")

        label("greet")
        npc("Hello.")
        label("talk")
        player("Good day. What are you doing?")
        npc(doing)
        exec { player, npc -> loadLabel(player, if (npc.id == NPCs.GARDENER_GUNNHILD_1398) "shop" else if (npc.id == NPCs.FISHERMAN_FRODI_1397 && done) "tease" else "luck") }
        label("tease")
        player(ChatAnim.LAUGH, "Just teasing!")
        goto("end")
        label("luck")
        player(if (id == NPCs.FISHERMAN_FRODI_1397) "Erm, good luck with that." else "Good luck with that.")
        npc(if (done) "Thank you$royal." else "Thanks.")
        goto("end")

        label("shop")
        options(DialogueOption("luck", "Good luck with that.", skipPlayer = true), DialogueOption("sale", "What do you have for sale?"))
        label("sale")
        npc(if (done) "At the moment I'm selling garden rakes and iron sickles. If you'd like one, Your Royal Highness, they're 15gp each."
            else "At the moment I'm selling garden rakes and iron sickles. They're 15gp each, if you'd like one?")
        options(DialogueOption("rake", "I'd like a rake, please."), DialogueOption("sickle", "I'd like an iron sickle, please."),
            DialogueOption("end", "No, thank you."), DialogueOption("what", "What are iron sickles for?"))
        label("rake")
        exec { player, _ -> loadLabel(player, if (buy(player, Items.RAKE_5341)) "bought" else "poor") }
        label("sickle")
        exec { player, _ -> loadLabel(player, if (buy(player, Items.IRON_SICKLE_3899)) "bought" else "poor") }
        label("bought")
        npc(ChatAnim.HAPPY, "Thank you! Here you go.")
        goto("end")
        label("poor")
        player(ChatAnim.SAD, "I'm sorry, but I don't have 15gp.")
        goto("end")
        label("what")
        npc(if (done) "I can't think of anything just now. But you can buy one if you like, Your Highness!" else "I can't think of anything just now. But you can buy one if you like!")
        label("end")
    }

    private fun buy(player: Player, item: Int): Boolean {
        if (!removeItem(player, Item(Items.COINS_995, 15))) return false
        addItemOrDrop(player, item)
        return true
    }
}
