package content.quest.betweenarock

import content.data.Quests
import content.quest.betweenarock.BetweenARock.Companion.AFTER_SHOT
import content.quest.betweenarock.BetweenARock.Companion.BASE_SCHEMATICS
import content.quest.betweenarock.BetweenARock.Companion.BOOK
import content.quest.betweenarock.BetweenARock.Companion.COMPLETE
import content.quest.betweenarock.BetweenARock.Companion.DEFEATED
import content.quest.betweenarock.BetweenARock.Companion.DWARVEN_LORE
import content.quest.betweenarock.BetweenARock.Companion.DWARVEN_STOUT
import content.quest.betweenarock.BetweenARock.Companion.GOLD
import content.quest.betweenarock.BetweenARock.Companion.GOLD_CANNONBALL
import content.quest.betweenarock.BetweenARock.Companion.GOLD_HELMET
import content.quest.betweenarock.BetweenARock.Companion.GOLD_ORE
import content.quest.betweenarock.BetweenARock.Companion.INSIDE
import content.quest.betweenarock.BetweenARock.Companion.PAGES
import content.quest.betweenarock.BetweenARock.Companion.PAGES_THREE
import content.quest.betweenarock.BetweenARock.Companion.RETURN
import content.quest.betweenarock.BetweenARock.Companion.ROLAD
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATICS
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATICS_ENGINEER
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATICS_KHORVAK
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATIC_ASSEMBLED
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATIC_DONDAKAN
import content.quest.betweenarock.BetweenARock.Companion.START
import content.quest.betweenarock.BetweenARock.Companion.VB_BOATMAN_MET
import content.quest.betweenarock.BetweenARock.Companion.VB_BROTHERS_MET
import content.quest.betweenarock.BetweenARock.Companion.VB_BROTHERS_TOLD
import content.quest.betweenarock.BetweenARock.Companion.VB_GOLD_IDEA
import content.quest.betweenarock.BetweenARock.Companion.VB_MET_ENGINEER
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item

/*
 * Talk-to dialogues of Between a Rock... There is no transcript to hand: the lines are written from the 2009
 * walkthrough, the people's wiki pages and the book's own text, and every option label the OSRS quest helper keys on is
 * kept exactly.
 */

/** A dwarf speaking, with a dwarf's chat head animation. */
abstract class RockDialogue : DialogueLabeller() {
    fun d(vararg messages: String) = npc(ChatAnim.OLD_NORMAL, *messages)
    fun happy(vararg messages: String) = npc(ChatAnim.OLD_HAPPY, *messages)
    fun angry(vararg messages: String) = npc(ChatAnim.OLD_ANGRY1, *messages)
    fun rock(player: Player) = BetweenARock.stage(player)
    fun owns(player: Player, item: Int) = hasAnItem(player, item).exists()
}

class DondakanDialogue(private val entry: String? = null) : RockDialogue() {
    override fun addConversation() {
        val name = player?.username ?: "human"
        exec { player, _ ->
            val stage = rock(player)
            val helmet = owns(player, GOLD_HELMET)
            val parts = BetweenARock.SCHEMATIC_PARTS.all { inInventory(player, it) }
            loadLabel(player, entry ?: when {
                stage == 0 -> "intro"
                stage in START..ROLAD -> "accepted"
                stage in PAGES..BOOK -> "book-news"
                stage == RETURN -> "returning"
                stage == GOLD -> if (inInventory(player, GOLD_CANNONBALL)) "ball" else "closer"
                stage == AFTER_SHOT -> "shoot-you"
                stage == SCHEMATICS || (stage == INSIDE && getVarbit(player, BetweenARock.VB_INSIDE_VISITED) == 0) -> when {
                    stage == INSIDE || (BetweenARock.solved(player) && helmet) -> if (inEquipment(player, GOLD_HELMET)) "ready" else "wear"
                    BetweenARock.solved(player) -> "need-helmet"
                    helmet && !owns(player, SCHEMATIC_DONDAKAN) -> "helmet-lost"
                    helmet && parts -> "helmet-jumbled"
                    helmet -> "helmet-find"
                    parts -> "jumbled"
                    else -> "find"
                }
                stage == INSIDE -> "seen-inside"
                stage == DEFEATED -> "victory"
                else -> "post"
            })
        }

        label("intro")
            player("Hello!")
            d("What?")
            player("I said hello!")
            d("Hello!")
            goto("menu")

        label("menu")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("why", "Why are you firing a cannon at a wall?"),
                DialogueOption("noisy", "Bit noisy here, isn't it?"),
                DialogueOption("end", "Goodbye!")
            )

        label("who")
            d("Why, I'm Dondakan, of course!")
            goto("menu")

        label("noisy")
            d("Cozy? No, not really, it's damp and cold!")
            player("No! I said it's noisy!")
            d("Then stop shouting!")
            goto("menu")

        label("why")
            d("It's not a wall! It's a rock!")
            player("What's the difference?")
            d("It's a very special rock!")
            player("I still don't quite follow...")
            d("Oh, for Guthix' sake, it's perfectly simple! See, that rock over there, it's impenetrable!")
            player("Have you tried taking a pickaxe to it?")
            d("Of course I have, I'm holding this rune pickaxe, aren't I? We've been trying to mine through it for years!")
            player("We? I don't see anyone else.")
            d("Well, I'm the only one left... all the others gave up. Said it wasn't worth their while anymore. Wouldn't have a good return profit on their time investment.")
            d("At first we thought there might be a huge treasure behind the rock, you see.")
            player("Isn't there?")
            d("Until we had a look further down the stream, around the rock... no, there's no treasure there, just a dead end.")
            player("Okay... so why were you trying to get through the rock again?")
            d("Because obviously there are vast deposits of minerals inside the rock! And if not, I want to harness the extreme hardness of the rock itself!")
            d("The only problem is that I have run out of ideas on how to do it.")
            d("Perhaps a young adventurer like you is willing to help out an old dwarf like me? Want to find out what's inside the rock?")
            exec { player, _ -> if (!player.questRepository.getQuest(Quests.BETWEEN_A_ROCK).hasRequirements(player)) loadLabel(player, "unready") }
            options(
                DialogueOption("start", "Yes.", "Sure, sounds interesting!"),
                DialogueOption("decline", "No.", "No thanks, I do enough mining on my own."),
                title = "Start the Between a Rock... quest?"
            )

        label("start")
            exec { player, _ -> startQuest(player, Quests.BETWEEN_A_ROCK) }
            d("Welcome aboard then!")

        label("decline")
            d("Suit yourself, I don't need any help from a human anyway!")

        label("unready")
            line("You need 30 Defence, 40 Mining and 50 Smithing, and to have completed", "Dwarf Cannon and Fishing Contest, to start Between a Rock...")

        label("end")

        label("accepted")
            options(
                DialogueOption("idea", "Any idea on what's inside?", "Any idea on what's inside the rock?"),
                DialogueOption("what-do", "What did you need me to do?"),
                DialogueOption("end", "I'll be back later.")
            )

        label("idea")
            d("No, but that's where you come in!")
            player("How so?")
            goto("info")

        label("what-do")
            goto("info")

        label("info")
            d("I want you to find out some more information on the rock.")
            player("Now where would I do that?")
            d("I don't know! Wish I knew!")
            d("But we have to get some better understanding of what this thing actually is. Maybe then we can find a way to break it open.")
            player("And what are you going to do while I go running across half of Gielinor, I'll wager?")
            d("I'll guard my cannon and fire more cannonballs at it, of course! Wish I had your job, mine's a tough one!")
            player("Want to trade places?")
            d("My legs are too old and worn to do much running around anymore, I'm afraid.")
            d("Well, off you go now! Start running, start talking!")
            player("But I still don't know where!")
            d("Oh, why so difficult?")
            d("Look, try the city, further down the stream here. There's bound to be someone there who knows something. If you still can't find anyone, go to the librarian, he knows a lot.")

        label("book-news")
            player("Rolad has a book that might help us!")
            d("A book? How's a book going to help? What's in it?")
            player("Well, that's the problem... the most important pages are missing.")
            d("Then run along and find them!")

        label("returning")
            player("Rolad gave me a book that was quite interesting to read! I think I know what's inside it!")
            d("What? What? Tell me!")
            player("Ehm, well... a demonic spirit for one...")
            d("A what?")
            player("A demonic spirit! And apparently the inside of the rock is lined with gold!")
            d("Gold? Did you say gold?")
            player("Yes... and a de-")
            happy("Gold! I knew it! I struck gold! I'm set for life!")
            d("What's left of it anyway...")
            d("Now tell me, how do I break open the rock?")
            player("Sorry, the book doesn't say... it doesn't seem to be particularly concerned with actually breaking open the rock. You see, the demonic spirit is being kept inside it.")
            d("Yes yes, I heard you the first time.")
            exec { player, _ -> BetweenARock.setStage(player, GOLD) }
            goto("closer")

        label("closer")
            d("Well, we're not very much closer to a solution then, are we?")
            goto("closer-menu")

        label("closer-menu")
            options(
                DialogueOption("tried", "What have you tried so far?"),
                DialogueOption("another", "Maybe we need to set up another cannon?", "Maybe we should set up another cannon?"),
                DialogueOption("end", "I'll be back later.")
            )

        label("another")
            d("Another cannon? How will that help?")
            d("No, no, what we need is a different material of cannonballs. The hardest, toughest you can find.")
            player("How do you mean, that I can find? What are you doing then?")
            d("I'm guarding the cannon. Won't do us much good if it were stolen, would it?")
            goto("closer-menu")

        label("tried")
            d("Well, let's see...")
            d("At one time, we had a hundred dwarves in here, all picking away at the rock. Didn't do a thing.")
            d("Then there was the time when we set fire to this whole section of the cave. What a smell that made!")
            player("Any effect?")
            d("Apart from coating the rock with soot? Not really, no.")
            d("I was able to borrow a cannon from the Black Guard, my son was able to pull some strings you know.")
            d("Of course, steel cannonballs didn't make a dent. But then ol' Donnie had a clever idea.")
            player("Oh really?")
            d("I made this adamantite cannonball, you see! Cost me quite a pile of coins too!")
            player("Wow! That must have made quite an impact!")
            d("Well, yes, it did... when it bounced back onto the ground it did.")
            goto("tried-menu")

        label("tried-menu")
            options(
                DialogueOption("else", "What else did you try?"),
                DialogueOption("tired", "I'm tired of these stories.")
            )

        label("tired")
            d("Go on then... leave an old dwarf to his work.")

        label("else")
            d("Well, then I had an even more clever idea!")
            d("I put an even bigger pile of coins together to get some rune cannonballs! Good idea, right?")
            player("Yeah, great!")
            d("No, it wasn't. Didn't do anything! Nothing at all!")
            d("Latest thing I've tried are these boots.")
            player("Nice boots... but what about them?")
            d("They're made out of granite! I don't have enough money left to make granite cannonballs though. But see!")
            line("Dondakan walks up the passage, kicks it, and walks back.")
            d("Did you see? Did you?")
            player("I er... didn't see anything.")
            d("That's because there wasn't anything to see! Even granite doesn't do anything to it!")
            player("And now I have to come up with a material that will affect it somehow?")
            d("You got it!")
            player("Some kind of new material that no one has ever found before but which I am supposed to accidentally stumble upon, perhaps?")
            d("Don't be silly, I'm sure there must be some known material that will affect it.")
            goto("tried-menu")

        label("gold-idea")
            d("Haha, you want me to make a golden cannonball?")
            d("You know that apart from being heavy it's also very soft, don't you? It'd be a pointless waste!")
            player("Well... the book does say that there's gold inside the rock, so I thought perhaps gold can damage it as well.")
            d("Hmm, I suppose you have a point there.")
            exec { player, _ -> setVarbit(player, VB_GOLD_IDEA, 1, true) }
            d("Tell you what, if you make a golden cannonball and give it to me, I'll fire it at the rock.")

        label("gold-again")
            d("Yes, you already showed me that. But I'm not going to waste my own gold on it, make a cannonball and bring it to me.")

        label("ball")
            player("I have that golden cannonball you asked me to make.")
            d("That... that... that's an amazing looking cannonball!")
            d("Are you sure you want me to fire it at the rock? It's going to make a nasty dent in it. In the cannonball that is.")
            options(
                DialogueOption("shoot", "Yes, I'm sure this will crack open the rock."),
                DialogueOption("sell", "No, I'd rather sell it for a huge profit.", "No, on second thought, I'd rather sell it for a huge profit.")
            )

        label("sell")
            d("Nice idea, $name, but no one will buy a golden cannonball!")
            d("It looks nice, but it's not much use as a projectile.")

        label("shoot")
            d("It breaks my heart to ruin such a fine piece of crafting, but it's your gold... Alright, let's load it up then.")
            exec { player, _ -> BetweenARockListeners.fireGoldBall(player) }

        label("seen")
            d("Did... did... did you see that?")
            player("The cannonball went right through it!")
            d("I don't believe it! All this time, I've been spending all my gold on opening the rock... I could've just thrown it at it!")
            player("But... the rock didn't actually break, did it?")
            d("No, it seemed more like it... gave way for a second... That's interesting...")
            player("So how does this help us?")
            goto("shoot-you")

        label("shoot-you")
            d("Why, I'll just shoot you through it so you can have a look, won't I?")
            player("Shoot me... through it? Errr... what exactly do you mean?")
            d("Very simple. I'll have to make a few modifications to my cannon so that it can fire a human, and you'll need a golden helmet of course.")
            d("Then I'll fire you at the rock so you can do a little reconnaissance. Don't worry, you should land safely on the other side of the rock.")
            d("Might want to pick up that cannonball again while you're at it!")
            player("But... what if I bump into that demon, the one from the book?")
            d("Don't be silly now. It's just a rock... just a rock with lots of gold in it!")
            options(
                DialogueOption("fire-me", "So you want to... fire me into the rock?"),
                DialogueOption("end", "My head's spinning, I have to go for a bit.")
            )

        label("fire-me")
            d("Yes, just to see what's inside... to see if all that gold is really embedded inside it.")
            player("Are you sure that it's safe?")
            d("No, but then we'll never know until we've tried it, right?")
            options(
                DialogueOption("bizarre", "Find someone else for your bizarre experiment!", "Find someone else for your bizarre experiment, I'm not going to crawl into that cannon of yours! Or have you shoot me at a solid rock!"),
                DialogueOption("agree", "I can't argue with that, shoot me in!")
            )

        label("bizarre")
            d("But we're so close to all that gold!")
            player("Forget it.")

        label("agree")
            d("Well, it's not so simple... like I said, I need to make some modifications to my cannon. They're not really designed to fire humans, you know.")
            player("Okay, I'll just wait right here until you've made them.")
            d("I don't really know how, actually. Never been much of an engineer.")
            d("If I had the right schematics for it, I could probably work with that. But I don't.")
            player("Okay, so you want me to look for the schematics for you, is that it?")
            d("That's it, yes! Here, I have one part of the schematics, sent to me by some prankster dwarf, I don't even remember his name. You'll have to find the rest on your own.")
            d("Oh, and you'll also need a golden helmet of course. Would hurt quite a bit otherwise.")
            player("Won't a gold plated helmet do?")
            d("No, it has to be a helmet made out of solid gold. Gold plated helmets contain so little actual gold, it'd be a bit dangerous.")
            d("Unless you want to die when I shoot you at the rock?")
            player("No no, I'll get you a helmet made out of solid gold.")
            player("Although that will be a horrendously heavy thing to actually wear.")
            d("Yes yes, well, get going now, why don't you? I'll guard the cannon while you're away.")
            player("That's what I thought you'd say.")
            exec { player, _ ->
                BetweenARock.setStage(player, SCHEMATICS)
                BetweenARockListeners.give(player, SCHEMATIC_DONDAKAN, "You have no space in your inventory and drop the schematic on the ground.")
            }

        label("find")
            player("What did you want me to find again?")
            d("Schematics to modify my cannon, and a golden helmet for you to wear.")
            exec { player, _ -> if (!owns(player, SCHEMATIC_DONDAKAN)) loadLabel(player, "lost") }
            goto("where")

        label("where")
            player("Sounds simple enough. Any idea on where I can find those schematics?")
            d("Not a clue! I don't even know how many parts there are. It's probably best to ask any dwarven engineers that you might know.")
            d("And it could be that someone in the mines or the city here knows where this part came from. Didn't you talk to someone in Keldagrim already? Just ask around!")
            player("Again...")
            d("No complaining now, run along!")

        label("lost")
            player("I lost that schematic you gave me, actually.")
            d("Oh, be more careful! Here, have a copy, but don't lose it again!")
            exec { player, _ -> BetweenARockListeners.give(player, SCHEMATIC_DONDAKAN, "You have no space in your inventory and drop the schematic on the ground.") }

        label("jumbled")
            player("I think I have all the different parts of the schematics...")
            d("Let me have a look at that!")
            d("This doesn't make any sense, it's all jumbled up! Sort it out, will you, don't torment an old dwarf with nonsensical drawings!")

        label("helmet-jumbled")
            player("I have that golden helmet you said I'd need, what else did you need again?")
            d("I still need those schematics to modify my cannon. It doesn't normally fire humans, you know.")
            goto("jumbled")

        label("helmet-find")
            player("I have that golden helmet you said I'd need, what else did you need again?")
            d("I still need those schematics to modify my cannon. It doesn't normally fire humans, you know.")
            goto("where")

        label("helmet-lost")
            player("I have that golden helmet you said I'd need, what else did you need again?")
            d("I still need those schematics to modify my cannon. It doesn't normally fire humans, you know.")
            goto("lost")

        label("need-helmet")
            player("I've got your schematics... what else was I supposed to do?")
            d("You'll need a golden helmet as well, if you want to survive the blast.")
            player("I would prefer that, yes.")

        label("wear")
            player("I've got your schematics all assembled, and I have that golden helmet as well!")
            d("Well, go ahead and wear your helmet! Won't protect your head if it's not on your head!")

        label("ready")
            player("I've got your schematics all assembled, and I have that golden helmet as well!")
            happy("Wonderful! These schematics look simple enough... are you ready for your quick trip through the rock then?")
            options(
                DialogueOption("fire-when", "You may fire when ready!"),
                DialogueOption("as-ever", "Ready as I'll ever be.", "Ready as I'll ever be..."),
                DialogueOption("end", "Err... maybe another time.", "Err, maybe another time, I have some important business to attend to.")
            )

        label("fire-when")
            d("Ah, such enthusiasm! Okay, here we go, let me have a look at those schematics and we'll get started.")
            goto("refit")

        label("as-ever")
            d("Okay, here we go, let me have a look at those schematics and we'll get started.")
            goto("refit")

        label("refit")
            exec { player, _ ->
                closeDialogue(player)
                removeItem(player, SCHEMATIC_ASSEMBLED)
                BetweenARock.setStage(player, INSIDE)
                BetweenARockListeners.fireIntoRock(player)
            }

        label("seen-inside")
            d("So, tell me! What did you see inside! Is there any gold in there?")
            player("Yes... gold, yes...")
            happy("Haha, wonderful!")
            player("I ehm, also ran into this spirit thing. You remember, from the book?")
            d("Ran into him? How do you mean?")
            player("The rock... seems to be a lot larger than it appears on the outside. I was actually able to walk around in there. But it was like... walking around in a dream.")
            d("And this spirit you speak of? Was it guarding the gold?")
            player("I'm not quite sure, it all seems so distant now.")
            d("Well, if it is, that must mean you must kill it! Simple!")
            player("Right. Kill it. Simple. Okay.")
            d("So are you ready to have another go in the rock?")
            options(
                DialogueOption("another-go", "Ready as I'll ever be.", "Ready as I'll ever be..."),
                DialogueOption("end", "Err... maybe another time.", "Err, maybe another time, I have some important business to attend to.")
            )

        label("another-go")
            exec { player, _ -> if (!inEquipment(player, GOLD_HELMET)) loadLabel(player, "not-without") }
            d("Okay, here we go, hold on to your helmet!")
            exec { player, _ -> closeDialogue(player); BetweenARockListeners.fireIntoRock(player) }

        label("not-without")
            d("Not without wearing your golden helmet you're not!")

        label("victory")
            d("The whole cave was shaking! What happened in there?")
            player("I em... let me just collect my thoughts. It all seems like a sort of distant dream now.")
            player("I think I killed the Arzinian demon thing.")
            d("What, you actually killed him?")
            player("Well, I killed its avatar. I'm not sure what happened to the demon itself.")
            d("Probably banished it to some hellish realm or other.")
            d("He'll be back, but not for a few thousand years, I'm sure.")
            happy("But in the mean time, there's plenty of gold for me!")
            player("For us.")
            d("Of course, of course! Whenever you want to go back in there, let me know... just don't forget to bring your helmet!")
            d("And here, have this rune pickaxe as well, I can just use a normal one now anyway.")
            player("Great, thanks a lot!")
            d("No no, thank you! After all these years, the riddle of the rock has finally been cracked!")
            exec { player, _ ->
                closeDialogue(player)
                if (freeSlots(player) == 0) sendMessage(player, "Dondakan tried to hand you a rune pickaxe, but you dropped it on the ground.")
                finishQuest(player, Quests.BETWEEN_A_ROCK)
            }

        label("post")
            player("How are you doing, Dondakan?")
            happy("Oh, just fine, just fine! This gold is certainly creating a steady flow of income for me! After the company takes some of the cut, of course.")
            goto("post-menu")

        label("post-menu")
            options(
                DialogueOption("again", "Can you shoot me into the rock again?"),
                DialogueOption("boots", "Are you selling those boots of yours?", skipPlayer = true),
                DialogueOption("go-now", "That's great, but I have to go.", "That's great, but I have to go now.")
            )

        label("go-now")
            d("Come back any time!")

        label("again")
            exec { player, _ -> if (!inEquipment(player, GOLD_HELMET)) loadLabel(player, "skull") }
            d("Of course, just a second, let me adjust my cannon again.")
            exec { player, _ -> closeDialogue(player); BetweenARockListeners.fireIntoRock(player) }

        label("skull")
            d("You need to wear that golden helmet... unless you want to crack open your skull on the rock.")

        label("boots")
            player("Say, are you selling those boots of yours?")
            d("What, you mean these granite boots?")
            player("Yes, I'd be happy to pay quite some money for them!")
            happy("Haha, I bet you would, I bet you would!")
            d("But I no longer need the money, this rock is generating plenty!")
            d("Besides, I'm rather fond of them now... best boots I ever had!")
            options(
                DialogueOption("please", "Oh please..."),
                DialogueOption("never-mind", "Never mind, I don't want them anymore.")
            )

        label("never-mind")
            d("Great, because I don't want to sell them.")
            player("Okay.")
            d("Right.")
            goto("post-menu")

        label("please")
            d("No, I won't sell them.")
            player("Pretty please?")
            d("No!")
            player("Oh come on!!!")
            d("Well...")
            player("Yes?")
            d("How much gold would you be willing to pay for it? Not that I'm selling my boots, mind, I'm just curious.")
            input(true, "Enter amount:")
            exec { player, _ ->
                val offer = (optInput as? Number)?.toInt() ?: optInput?.toString()?.toIntOrNull() ?: 0
                val has = amountInInventory(player, 995) >= offer
                setAttribute(player, "rock:boot-offer", offer)
                loadLabel(player, when {
                    offer < 1000 -> if (has) "scam" else "poor"
                    offer < 75000 -> if (has) "mere" else "sum"
                    else -> if (has) "nice-try" else "bit"
                })
            }

        label("scam")
            manual { player, npc -> sendNPCDialogue(player, npc.id, "What, are you trying to scam old Dondakan? You want me to sell these boots for a measly ${getAttribute(player, "rock:boot-offer", 0)} coins?", ChatAnim.OLD_ANGRY1); null }
            d("I'm not selling them anyway.")

        label("poor")
            d("You're so poor, you don't even have that much gold on you...")

        label("mere")
            manual { player, npc -> sendNPCDialogue(player, npc.id, "If I were selling my granite boots, which I'm clearly not, I would certainly not accept a mere ${getAttribute(player, "rock:boot-offer", 0)} coins for them.", ChatAnim.OLD_NORMAL); null }

        label("sum")
            d("That's quite a sum of money, which I notice you don't even have on you.")

        label("nice-try")
            happy("Haha, nice try $name!")
            d("Pity I'm not selling my boots, not for any price or any item.")
            d("I just wanted to see how high you would go!")
            player("Bah, thanks a lot.")

        label("bit")
            d("Hey, that's quite a bit of money. Which you don't have on you. Oh well, I wasn't selling my boots anyway.")
    }
}

class EngineerDialogue : RockDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = rock(player)
            loadLabel(player, when {
                stage == START -> "rock"
                stage == SCHEMATICS && !BetweenARock.solved(player) -> if (owns(player, SCHEMATICS_ENGINEER)) "gave" else if (freeSlots(player) == 0) "full" else "schematics"
                stage in ROLAD..AFTER_SHOT -> "rolad"
                else -> "idle"
            })
        }

        label("idle")
            d("I'm busy, human.")

        label("rock")
            exec { player, _ -> setVarbit(player, VB_MET_ENGINEER, 1, true) }
            player("Do you know anything about this rock in the mines?")
            d("Now what rock would that be, exactly?")
            player("The big rock in the mines to the south, with an old dwarf standing beside it..?")
            d("Ah, Don's rock, right?")
            player("Er, yes, I think so. Do you know what it's made of?")
            goto("rolad")

        label("rolad")
            d("No, no one knows. No one here, anyway. The only one I can think of is Rolad, a renowned scholar. He was part of Dondakan's team once, many years ago.")
            player("So where can I find this Rolad?")
            d("He left to explore the world. Learning by experience, or so he said. Me, I prefer a cold stout at home, but it takes all sorts.")
            d("I think he's currently with the Black Guard at Ice Mountain.")
            exec { player, _ -> BetweenARock.setStage(player, ROLAD) }
            player("Great, thanks a lot!")

        label("full")
            player("Do you have any schematics related to the dwarven multicannon?")
            d("You wouldn't be able to carry them anyway, so why ask for them?")

        label("gave")
            player("Do you have any schematics related to the dwarven multicannon?")
            d("Yes, and I already gave a part to you, remember?")
            player("Oh yes.")

        label("schematics")
            player("Do you have any schematics related to the dwarven multicannon?")
            d("Why, what do you need them for?")
            player("Ah, so you do!")
            player("Dondakan needs schematics to modify his multicannon, to fire a human you see.")
            d("And you'd be the test subject? I mean, the cannonball?")
            player("Ehm, yes, I suppose so...")
            npc(ChatAnim.OLD_LAUGH1, "Haha, that I would like to see!")
            d("Here, take this. Khorvak sent it to me from White Wolf Mountain, kind of as a joke. It's incomplete, of course, doesn't mean anything without other parts.")
            exec { player, _ -> addItemOrDrop(player, SCHEMATICS_ENGINEER) }
            npc(ChatAnim.OLD_LAUGH1, "Haha, he's always a laugh, that Khorvak. Shooting humans out of cannons!")
            player("Thanks... I suppose.")
    }
}

class RoladQuestDialogue : RockDialogue() {
    override fun addConversation() {
        val name = player?.username ?: "human"
        val their = if (player?.appearance?.isMale != false) "his" else "her"
        exec { player, _ ->
            val stage = rock(player)
            val book = owns(player, DWARVEN_LORE)
            loadLabel(player, when {
                stage == ROLAD -> "ask"
                stage == PAGES -> "pages"
                stage == BOOK -> if (book) "unread" else "lost-unread"
                stage in RETURN..AFTER_SHOT -> if (book) "read" else "lost"
                stage == SCHEMATICS && !BetweenARock.solved(player) -> when {
                    owns(player, BASE_SCHEMATICS) -> "found-base"
                    !book -> "lost"
                    getVarbit(player, BetweenARock.VB_ROLAD_ASKED) == 1 -> "cant-find"
                    else -> "base"
                }
                else -> "read"
            })
        }

        label("ask")
            player("Excuse me... would you happen to be Rolad the scholar?")
            d("Why, yes, I think so... who's asking?")
            player("$name, and I've come to ask you about a rock.")
            d("You're awfully tall for a dwarf, you know, $name. And a rock you say? I suppose I know a fair bit about rocks, yes.")
            player("It's this rock that Dondakan is trying to break open. You know Dondakan, right?")
            d("Oh, old Dondakan, sure I know him. And I know his rock too. It's that unbreakable one, isn't it?")
            player("Yes, that's the one. What can you tell me about it?")
            d("Well, as a matter of fact, I picked up an interesting book on one of my travels, from a quite out of the way dwarven outpost.")
            d("I'm not entirely sure, but it seems to describe this very rock, and how it came to be placed in that cavern. I tore out the most interesting pages for more detailed perusal. Let me get them for you.")
            npc(ChatAnim.OLD_DISTRESSED, "Oh dear...")
            player("What's wrong?")
            d("I seem to have misplaced the pages... a pity, I had wanted to study them some more. Oh well...")
            player("What? No! I need that book!")
            d("Oh, well, if it's that important to you, perhaps you can go and look for the pages? There should be three of them.")
            player("Where should I start looking?")
            d("I probably lost them in the mines below. I don't have them up here in any case.")
            player("What, in the mining guild?")
            d("No no, I never go there, I'm not a member you know. But I sometimes go down to the regular mines to study the conditions of the working dwarf.")
            exec { player, _ -> BetweenARock.setStage(player, PAGES) }
            player("Okay, thanks, I'll go and look for the pages then.")

        label("pages")
            d("How are you getting on with finding those missing pages?")
            exec { player, _ ->
                val found = Integer.bitCount(getAttribute(player, BetweenARock.ATTR_PAGES, 0))
                loadLabel(player, if (inInventory(player, PAGES_THREE)) "all" else when (found) { 0 -> "none"; 1 -> "one"; else -> "two" })
            }

        label("none")
            player("I haven't found a single one yet, I have no idea where I should be looking.")
            d("Down in the mines below, that'd be my best bet. I don't know where though, they could be anywhere down there.")

        label("one")
            player("Well, I found the first page, but I still have two to go.")
            happy("That's splendid, keep going and you'll find them all, I'm sure!")

        label("two")
            player("I found two of the pages! But I haven't found the last one yet.")
            happy("Marvelous! I'm sure it's only a matter of time before you find the final page!")

        label("all")
            player("Look, I found all of your missing pages!")
            d("Missing pages..?")
            player("Yes, the missing pages of that book we were talking about earlier?")
            d("Oh yes, quite right... let me see them, please, and I'll put the book back together for you.")
            exec { player, _ ->
                BetweenARockListeners.clearPages(player)
                addItemOrDrop(player, DWARVEN_LORE)
                BetweenARock.setStage(player, BOOK)
            }
            d("There you go... You will give it back when you've finished with it, won't you? I'd really like to study it in more detail some time.")
            options(
                DialogueOption("splendid", "Of course.", "Of course, I'd be happy to!"),
                DialogueOption("splendid", "Of course. (lie)", "Of course... when I've finished with it I'll give it back to you, sure...")
            )

        label("splendid")
            happy("Splendid, now, there's a good dwarf!")

        label("unread")
            player("Thanks again for that book, I really appreciate it.")
            d("Oh yes, have you read it yet?")
            player("No, not yet, but I will.")

        label("lost-unread")
            player("Ahem... errr... I lost that book you gave me.")
            d("That's terrible! Have you even read it yet?")
            player("No, I hadn't had the chance yet.")
            exec { player, _ -> addItemOrDrop(player, DWARVEN_LORE) }
            d("Well, here, I happened to have a copy of it. Try not to lose it this time!")
            player("Wait, if you had a copy of it, why did I have to look for your missing pages?")
            d("I suppose I just forgot that I had one.")

        label("read")
            player("That was quite an interesting book you gave me.")
            d("Oh yes, have you read it yet?")
            player("Yes, but I'd like to hang on to it a little longer, if I may.")
            d("Why, naturally, that's no problem for someone with such a keen interest in expanding $their knowledge!")

        label("lost")
            player("Say, you wouldn't happen to have another copy of that book, would you?")
            d("Don't tell me you lost that book!")
            player("Er, yes, I lost your book...")
            exec { player, _ -> addItemOrDrop(player, DWARVEN_LORE) }
            d("Lucky that I have another copy, isn't it? Please don't lose it again.")
            player("Great, thanks a lot!")

        label("base")
            player("You've been so helpful with that book, I was wondering, can you help me with something else as well?")
            d("Of course, anything to help a fellow dwarf, especially such a big, strong one such as yourself!")
            player("Dondakan wants to modify his multicannon, you see, to fire a human.")
            d("A human, you say? Are we using humans as cannon fodder now?")
            d("Well, good for him, never did like humans anyway.")
            player("But can you help me with the schematics? Dondakan needs to know what he needs to modify.")
            d("Oh, I see, I see. No, I have no schematics to... what did you say? Modify the cannon to shoot humans? Such a preposterous idea.")
            d("No, all I have are the base schematics of the cannon. I was on the multicannon project once, you know?")
            d("You see, back when-")
            player("Oh, those will be a tremendous help already, can I borrow those off of you as well?")
            d("Well, of course, I have the schematics written down on a piece of paper somewhere. Let me just look for it.")
            exec { player, _ -> setVarbit(player, BetweenARock.VB_ROLAD_ASKED, 1, true) }
            npc(ChatAnim.OLD_DISTRESSED, "Oh dear, I seem to have lost the schematics.")
            options(
                DialogueOption("forgetful", "You are rather a forgetful person, aren't you?"),
                DialogueOption("look", "I'd better look for them as well then?")
            )

        label("forgetful")
            d("I hardly ever lose anything, I'll have you know!")
            goto("look")

        label("look")
            d("Now, you wouldn't be able to go and look for the schematics, would you?")
            player("Oh, alright, I'll go and have a look.")

        label("cant-find")
            player("I can't seem to find your schematics... Did you lose them down in the mines again?")
            d("Oh, let's see... well... maybe. I'm not altogether sure where I left them.")
            player("No idea at all?")
            d("Sorry, no... I do not even remember what I drew them on.")

        label("found-base")
            player("I found your schematics! You wrote them down on one of the pages of that book you gave me!")
            d("Oh, of course, why didn't I think of that!")
    }
}

class KhorvakDialogue(private val stout: Boolean = false) : RockDialogue() {
    private fun k(vararg messages: String) = npc(ChatAnim.OLD_DRUNK_LEFT, *messages)

    override fun addConversation() {
        val name = player?.username ?: "human"
        exec { player, _ ->
            val wants = rock(player) == SCHEMATICS && !BetweenARock.solved(player) && !owns(player, SCHEMATICS_KHORVAK)
            loadLabel(player, when {
                wants && stout -> "stout"
                wants -> "ask"
                rock(player) >= SCHEMATICS -> "thanks"
                else -> "idle"
            })
        }

        label("idle")
            k("*hic*")

        label("thanks")
            player("Thanks for that schematic.")
            k("Sho have you been shot out of a cannon yet?")
            player("No, fortunately not.")

        label("ask")
            player("I'm looking for schematics to modify the dwarven multicannon to fire a human. Can you help?")
            k("Haha, yesh, I have jusht the shing!")
            k("I've been working on thish deshign for quite a while now!")
            k("Never got to test it, love to shee it shoot a real human!")
            player("Well, can you give them to me? I'd be willing to try the experiment.")
            k("Oooh, shure, shure... I've only got one part left, though, I gave all the other parts away.")
            player("Who did you give them to?")
            k("How should I know? I'm only a shimple dwarf.")
            player("Okay, okay, can I have that one schematic then?")
            k("Of courshe!")
            k("Just give me a drink and I'll gladly help you.")
            options(
                DialogueOption("refuse", "No, I've had enough of buying drinks for people!"),
                DialogueOption("drink", "Oh, alright, what do you want to drink?")
            )

        label("refuse")
            player("It's always like this... Sure, I'll help you $name, just as soon as you get me a drink!")
            player("And more often than not they actually want a very special kind of drink that can only be gotten in the next town, or beyond.")
            player("And what is wrong with all you people anyway? Sometimes it seems as if half the population of Gielinor are alcoholics!")
            player("So, no, I won't do it anymore, you can get your own drink for once, and I'm just going to stay right here until you've done so!")
            k("Pffft, I only wanted a dwarven shtout from that table over there.")
            k("Here, have the shtupid schematic, I've gone right off my drink now.")
            exec { player, _ -> BetweenARockListeners.give(player, SCHEMATICS_KHORVAK, "You can't carry the schematic and drop it on the ground.") }

        label("drink")
            k("Oooh, jusht a glash of dwarven shtout over there...")

        label("stout")
            player("Here, I've got your dwarven stout.")
            k("That'sh wonderful! You're a good human, you are. Here, have thish schematic and have fun with it!")
            exec { player, _ ->
                if (removeItem(player, DWARVEN_STOUT)) BetweenARockListeners.give(player, SCHEMATICS_KHORVAK, "You can't carry the schematic and drop it on the ground.")
            }
    }
}

/**
 * The boatman by the Arzinian rock (NPC 1845 shown as 1846 once the quest is done): takes gold ore to the bank for a
 * fifth of it, rounded up, or a tenth when charmed with the ring of charos (a). Both his options open this.
 */
class OreBoatmanDialogue(@Suppress("UNUSED_PARAMETER") deliver: Boolean) : RockDialogue() {
    override fun addConversation() {
        val ore = player?.let { amountInInventory(it, GOLD_ORE) } ?: 0
        val fee = BetweenARockListeners.oreFee(ore, false)
        val charmed = BetweenARockListeners.oreFee(ore, true)
        exec { player, _ ->
            setVarbit(player, VB_BOATMAN_MET, 1, true)
            if (rock(player) < COMPLETE) loadLabel(player, "closed")
        }
        d("Do you have any gold ore that you want me to take to the bank in the city?")
        exec { player, _ -> if (ore == 0) loadLabel(player, "none") else if (ore == 1) loadLabel(player, "one") }
        options(
            DialogueOption("take", "Yes, please take my gold to the city.", "Yes, please take my gold to the city. I've got $ore pieces of ore right here."),
            DialogueOption("keep", "No, I'll hang on to these myself.", "No, I'll hang on to these myself, thanks."),
            DialogueOption("charm", "[Charm] It all seems a bit expensive, really.", "It all seems a bit expensive, really.") { player, _ -> BetweenARock.charos(player) }
        )

        label("closed")
            d("I haul ore down the Kelda for the mining companies, human. Passengers go with the other boatman, by the cave mouth.")

        label("none")
            player("I don't have any, I'm afraid.")

        label("one")
            player("Well, I have this one piece of ore...")
            d("That wouldn't do you much good, I'm afraid. My minimum fee is one piece of gold ore, there wouldn't be anything left for you.")

        label("keep")

        label("take")
            exec { player, _ -> if (!player.bank.hasSpaceFor(Item(GOLD_ORE, ore - fee))) loadLabel(player, "no-space") }
            d("Let's see, if I take that to the bank for you, I'd keep $fee for myself and bring ${ore - fee} to the bank for you. Does that sound fair?")
            options(
                DialogueOption("fair", "Yes.", "Yes, it does."),
                DialogueOption("keep", "No.", "No, that's far too expensive for me.")
            )

        label("no-space")
            d("Are you sure you have enough space in your bank account for that?")
            player("No, you're right actually, I don't.")

        label("fair")
            exec { player, _ -> BetweenARockListeners.deliverGold(player, false) }
            d("Excellent, it's been good doing business with you! I'll take these to the city with my next shipment.")

        label("charm")
            d("I don't know... it's just what Dondakan told me, if someone wanted me to ship their gold.")
            player("There's plenty of gold coming from that rock now, surely you can lower the price somewhat?")
            exec { player, _ -> if (!player.bank.hasSpaceFor(Item(GOLD_ORE, ore - charmed))) loadLabel(player, "no-space") }
            d("Alright. Tell you what, I'll only keep $charmed for myself and bring ${ore - charmed} ores to the bank for you. Deal?")
            options(
                DialogueOption("deal", "Yes.", "Yes, much appreciated."),
                DialogueOption("keep", "No.", "No, I'll hang on to these myself, thanks.")
            )

        label("deal")
            exec { player, _ -> BetweenARockListeners.deliverGold(player, true) }
            d("Excellent, it's been good doing business with you!")
    }
}

/** Miodvetnir, Dernu and Derni: the boatman's brothers, round the fire by his ship. */
class BrothersDialogue : RockDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                rock(player) >= COMPLETE && getVarbit(player, VB_BROTHERS_TOLD) == 0 -> "tell"
                rock(player) >= COMPLETE -> "after"
                getVarbit(player, VB_BROTHERS_MET) == 0 -> "meet"
                else -> "again"
            })
        }

        label("meet")
            exec { player, _ -> setVarbit(player, VB_BROTHERS_MET, 1, true) }
            d("A human, down here? You'll be another one come to stare at mad old Dondakan.")
            player(ChatAnim.ASKING, "Who are you?")
            d("Miodvetnir, Dernu and Derni. Our brother has a ship and no cargo, so we sit by the fire and wait for the gold Dondakan keeps promising.")
            d("Eighteen years we've heard that cannon. If he ever cracks that rock, we'll eat our helmets.")

        label("again")
            d("Still at it, is he? Boom, clang. Boom, clang. You get used to it.")

        label("tell")
            exec { player, _ -> setVarbit(player, VB_BROTHERS_TOLD, 1, true) }
            player(ChatAnim.HAPPY, "Dondakan was right. The rock is full of gold. I've been inside it.")
            npc(ChatAnim.OLD_LAUGH1, "Inside it! Hear that, lads? The human's been inside the rock!")
            player("He fired me in with the cannon.")
            d("...He's not joking. Well. Our brother will want to hear this, he has a ship that needs filling.")
            d("And nobody mention the helmets.")

        label("after")
            d("Gold in the rock, and it took a human to find it. Our brother's taking ore to the bank now, if you've any.")
    }
}

/** The second wall of flame inside the rock: the Arzinian Being speaks through it, and its avatar answers. */
class FlameDialogue : DialogueLabeller() {
    private fun being(vararg messages: String) = npc(ChatAnim.NEUTRAL, BetweenARockListeners.BEING, *messages)

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                BetweenARock.stage(player) != INSIDE -> "quiet"
                BetweenARockListeners.avatarOf(player) != null -> "quiet"
                else -> "speak"
            })
        }

        label("quiet")
            line("The flames do not answer.")

        label("speak")
            being("You did not heed my messages to stay away! You have brought doom down on to yourself!")
            being("There are many aspects to my being and there are many skills I possess.")
            exec { player, _ -> loadLabel(player, when (BetweenARockListeners.avatarStyle(player)) { 0 -> "vs-ranger"; 1 -> "vs-mage"; else -> "vs-warrior" }) }

        label("vs-warrior")
            being("You, I can see, are a skilled warrior. Yet your might is no match for my magic!")
            goto("behold")
        label("vs-ranger")
            being("You are an able ranger, yet that is useless against my might!")
            goto("behold")
        label("vs-mage")
            being("Your magical abilities are impressive, but my powers of archery will foil them!")
            goto("behold")

        label("behold")
            being("Behold, as my avatar descends to your level to extinguish the flame of your puny existence!")
            exec { player, _ ->
                val ore = amountInInventory(player, GOLD_ORE)
                loadLabel(player, if (ore >= BetweenARock.ORE_FOR_WEAK) "great" else if (ore >= BetweenARock.ORE_TO_FIGHT) "no-match" else "invincible")
            }

        label("invincible")
            being("I am invincible! You stand no chance against me!")
            goto("summon")
        label("no-match")
            being("You are no match for me!")
            goto("summon")
        label("great")
            being("And while your power is great, mortal, I will still resist you!")
            goto("summon")

        label("summon")
            exec { player, _ ->
                closeDialogue(player)
                BetweenARockListeners.summonAvatar(player)
            }
    }
}
