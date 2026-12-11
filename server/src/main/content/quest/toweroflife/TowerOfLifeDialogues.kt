package content.quest.toweroflife

import content.data.Quests
import content.quest.toweroflife.TowerOfLife.Companion.BUILDER
import content.quest.toweroflife.TowerOfLife.Companion.COMPLETE
import content.quest.toweroflife.TowerOfLife.Companion.CREATED
import content.quest.toweroflife.TowerOfLife.Companion.ENTERED
import content.quest.toweroflife.TowerOfLife.Companion.FIXED
import content.quest.toweroflife.TowerOfLife.Companion.MIND_FIXED
import content.quest.toweroflife.TowerOfLife.Companion.SCARED
import content.quest.toweroflife.TowerOfLife.Companion.SENT
import content.quest.toweroflife.TowerOfLife.Companion.SPOKEN_BONAFIDO
import content.quest.toweroflife.TowerOfLife.Companion.STARTED
import content.quest.toweroflife.TowerOfLife.Companion.TALKING
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items

/*
 * Talk-to dialogues of Tower of Life: Effigy, 'Transmute' and 'Currency' the alchemists, Bonafido, the four builders
 * and the Homunculus. Every line is the OSRS wiki's quest transcript, word for word; where the transcript has no line
 * for a stage (Effigy before you are a builder, the alchemists at the top of the tower), the character repeats a line
 * of their own from it. The Homunculus's Creature Creation lines are its NPC transcript.
 */

/** The quest's NPC ids. The *_MULTI ids are the spawned ones; the cache draws them from varbit 3337 or 3359. */
object TolNpc {
    const val EFFIGY = 5578
    const val EFFIGY_STILL = 5579
    const val EFFIGY_MULTI = 5598
    const val BONAFIDO = 5580
    const val HOMUNCULUS = 5581          // free: the dungeon, and beside Effigy when it scares the alchemists
    const val HOMUNCULUS_CAGED = 5582    // the cutscene's creation
    const val HOMUNCULUS_TOP = 5583      // in the broken cage at the top of the tower
    const val HOMUNCULUS_TOP_MULTI = 5599
    const val HOMUNCULUS_OUT_MULTI = 5600
    const val TRANSMUTE = 5585
    const val TRANSMUTE_STILL = 5586
    const val TRANSMUTE_MULTI = 5601
    const val CURRENCY = 5587
    const val CURRENCY_STILL = 5588
    const val CURRENCY_MULTI = 5602
    const val BLACK_EYE = 5589
    const val NO_FINGERS = 5590
    const val GUMMY = 5591
    const val THE_GUNS = 5592
}

class EffigyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TowerOfLife.stage(player)) {
                0 -> "start"
                STARTED, SPOKEN_BONAFIDO -> "go_bonafido"
                BUILDER -> "builder"
                ENTERED -> if (TowerOfLife.towerFixed(player)) "fixed" else "entered"
                FIXED -> "to_top"
                CREATED -> "confront"
                SENT, TALKING -> "again"
                MIND_FIXED -> "scare"
                else -> "gone"
            })
        }

        label("start")
            player(ChatAnim.HAPPY, "Hi. Interesting building you have here.")
            player(ChatAnim.ASKING, "What's it for?")
            npc(ChatAnim.HAPPY, "You like it? It's simply fabulous, isn't it? A real marvel of modern design made just for my fellow alchemists and I!")
            player("I see some builders over there. So I assume it's not yet finished.")
            npc(ChatAnim.HAPPY, "What a keen eye this chap has! But imagine this: a gargantuan cylinder of expert design, incorporating an inventive inner spiral walkway to multiple planes of wondrous inhabitance!")
            player(ChatAnim.THINKING, "So, it's a tower.")
            npc("Oh, no, no, no, no.")
            npc(ChatAnim.HAPPY, "It's going to have a use that will change this world!")
            npc(ChatAnim.SAD, "Or at least it would if we could ever get it finished.")
            npc("See those builders?")
            player("They don't seem to be building much.")
            npc("Exactly.")
            npc(ChatAnim.ANGRY, "They've gone on strike for some petty reason about the tower being too weird. I really can't understand those men.")
            player(ChatAnim.SAD, "Shame.")
            npc(ChatAnim.HAPPY, "Hey! Maybe you could talk to them?")
            npc("You look like a sturdy chap.")
            npc(ChatAnim.ASKING, "Maybe you could finish the work?")
            player(ChatAnim.AMAZED, "Me?")
            npc(ChatAnim.HAPPY, "Come on! This is the chance of a lifetime!")
            options(
                DialogueOption("yes", "Yes.", "Sure, why not.", ChatAnim.HAPPY),
                DialogueOption("no", "No.", "Sorry, feeling a bit ill today.", ChatAnim.SAD),
                title = "Start the Tower of Life quest?"
            )

        label("yes")
            exec { player, _ -> if (!startQuest(player, Quests.TOWER_OF_LIFE)) loadLabel(player, "no_req") }
            npc(ChatAnim.HAPPY, "That's fantastic! Oh, I'm so pleased.")
            player("Calm down. I'm not making any promises.")
            npc(ChatAnim.HAPPY, "Oh, I have a good feeling about this.")
            npc("Right.")
            npc("Go have a word with Bonafido the head builder. See if you can't get him off his backside to do some work. Oh, and I'm Effigy by the way.")
            player(ChatAnim.HAPPY, "Nice to meet you Effigy, I'm ${player?.username ?: "here"}. Hold on and I'll see what I can do!")
            exec { player, _ -> if (!isQuestComplete(player, Quests.MAKING_HISTORY)) loadLabel(player, "end") }
            npc(ChatAnim.THINKING, "Wait a minute.")
            npc(ChatAnim.ASKING, "Don't I recognise you from somewhere?")
            player(ChatAnim.WORRIED, "Erm, do you?")
            npc(ChatAnim.ASKING, "Do you know the outpost north of Ardougne?")
            player("Ah, yes, it's now a small museum. Jorral's looking after it. He's really making history with that place.")
            npc(ChatAnim.ANGRY, "Well, the King was going to make that into an alchemy lab for us, but some fool ruined our plans!")
            player(ChatAnim.WORRIED, "Ah, yes. Shame. Got to go. Bye.")
            npc(ChatAnim.ANGRY, "Hey, wait up!")
            player("Best I go sort out this tower. Bye.")

        label("no_req")
            exec { player, _ -> sendMessage(player, "You need level 10 Construction to start this quest.") }

        label("no")
            npc(ChatAnim.ASKING, "A bit ill?")
            npc(ChatAnim.ANGRY, "That's a weak excuse for a very feeble personality.")

        label("go_bonafido")
            npc("Go have a word with Bonafido the head builder. See if you can't get him off his backside to do some work. Oh, and I'm Effigy by the way.")

        label("builder")
            player(ChatAnim.HAPPY, "Guess what!")
            npc(ChatAnim.ASKING, "What?")
            player(ChatAnim.HAPPY, "I'm a fully-fledged builder!")
            npc(ChatAnim.HAPPY, "Marvellous! So you can bring this tower to life!")
            player("I'm not sure about that, but I'll take a look and see what I can do.")
            npc(ChatAnim.HAPPY, "Oh, what a wondrous person you are!")

        label("entered")
            player("Hello again, Effigy. I've had a nose around the tower. There's a lot of work to do!")
            npc(ChatAnim.HAPPY, "I know, I know. But think of how fantastical it will be when it is finished!")
            player(ChatAnim.ASKING, "Why fantastical? What are all those pipes and machines in there? What are you trying to do?")
            npc(ChatAnim.HAPPY, "Fantastic weather we're having today!")
            player(ChatAnim.ASKING, "But what are the-")
            npc(ChatAnim.HAPPY, "The sun is shining... The birds are singing...")
            player(ChatAnim.ANGRY, "Hey! Answer my question!")
            npc(ChatAnim.HAPPY, "Hehe. Just fix the tower. You'll soon see.")
            player(ChatAnim.ANGRY, "You'd best pay me well for this.")

        label("fixed")
            player(ChatAnim.HAPPY, "I've fixed all the machinery.")
            npc(ChatAnim.HAPPY, "Hurrah! Splendiferous!")
            player(ChatAnim.ASKING, "Now listen, what does it all do? Why are you-")
            npc(ChatAnim.HAPPY, "Years of devoted work; it's complete!")
            npc(ChatAnim.HAPPY, "Hey, guys! It's finished!")
            npc(ChatAnim.HAPPY, TolNpc.TRANSMUTE, "At last! Our work is complete!")
            npc(ChatAnim.HAPPY, TolNpc.CURRENCY, "I can almost taste the riches!")
            npc(ChatAnim.HAPPY, "To the top of the tower, fellow alchemists!")
            exec { player, _ -> TowerOfLife.setStage(player, FIXED) }
            player(ChatAnim.ASKING, "Wait! What about-")
            player(ChatAnim.ANGRY, "Why does nobody listen? Best if I follow them, I suppose.")

        label("to_top")
            npc(ChatAnim.HAPPY, "To the top of the tower, fellow alchemists!")

        label("confront")
            player(ChatAnim.ANGRY, "Effigy!")
            npc(ChatAnim.SAD, "I know, I know. This is a truly dangerous creation, of all proportions.")
            player("I hope you learn from this.")
            npc("I will, I will. Next time we'll use a stronger cage.")
            player(ChatAnim.AMAZED, "What?")
            npc(ChatAnim.HAPPY, "A bad joke.")
            player("I'll just ignore that. So, what about that Homunculus up there? You can't just leave it.")
            npc(ChatAnim.ASKING, "Maybe you could go have a talk with it?")
            player(ChatAnim.ANGRY, "Why me? You created it!")
            npc(ChatAnim.SAD, "Pleeeaaase.")
            player("No.")
            npc(ChatAnim.SAD, "Pretty please with a cherry on top?")
            player(ChatAnim.ANGRY, "No way!")
            npc("I'll make sure you're compensated. You won't be forgotten for this!")
            player(ChatAnim.SAD, "Why do I get the feeling I'm doomed to go face that creature on my own?")
            npc(ChatAnim.HAPPY, "Good on you! I knew you would help us!")
            exec { player, _ -> TowerOfLife.setStage(player, SENT) }
            player(ChatAnim.SAD, "Oh well. They do say that experience teaches fools.")

        label("again")
            player("Hi, Effigy.")
            npc(ChatAnim.HAPPY, "Have you spoken to our wondrously fabulous creation yet?")
            player(ChatAnim.ANGRY, "I haven't spoken to it at all. Give me a chance. And please stop your overuse of adjectives.")
            npc(ChatAnim.ANGRY, "What a hideously, unforgiveable and insensitive combination of dialogue to supply to a friend!")
            player(ChatAnim.ANGRY, "I swear you'll get a knuckle sandwich sometime soon if you don't shut up.")
            npc("Charming.")

        label("scare")
            player("Effigy, I need a word with you.")
            npc(ChatAnim.ASKING, "You've killed it?")
            player("Not quite...")
            exec { player, _ -> setVarbit(player, TowerOfLife.VB_HOMONC_PRES, 1) }
            npc(ChatAnim.NEUTRAL, TolNpc.HOMUNCULUS, "Boo.")
            npc(ChatAnim.SCARED, TolNpc.TRANSMUTE, "Oh no, look!")
            npc(ChatAnim.SCARED, TolNpc.CURRENCY, "Arrghhh! Have mercy!")
            npc(ChatAnim.SCARED, "You set it free. Oh, please don't hurt me!")
            npc(ChatAnim.HAPPY, TolNpc.HOMUNCULUS, "Hahaha.")
            npc(ChatAnim.NEUTRAL, TolNpc.HOMUNCULUS, "Me not hurt. Now tell. What you plans? What you do with me?")
            npc(ChatAnim.SCARED, "Please, we just wanted to experiment. We wanted to create life. There's a dungeon under the tower. Long ago we found a strange source of energy that we believe was left behind by the great Guthix. He used to")
            npc(ChatAnim.SCARED, "create life with such ease. We realised we should be able to use this powerful substance, but we needed to bring together our magic along with the logical construction of the builders. It seemed through our experiments that")
            npc(ChatAnim.SCARED, "even magic needs a certain level of rules and laws to work.")
            npc(ChatAnim.ANGRY, TolNpc.HOMUNCULUS, "Bad play with. Naughty men. Go! Go, never return!")
            npc(ChatAnim.SCARED, "Right away, right away!")
            exec { player, _ -> TowerOfLife.setStage(player, SCARED) }
            npc(ChatAnim.NEUTRAL, TolNpc.HOMUNCULUS, "Me look dungeon, ${player?.username ?: "friend"}. Please meet there.")
            exec { player, _ -> setVarbit(player, TowerOfLife.VB_HOMONC_PRES, 0) }

        label("gone")
            npc(ChatAnim.SCARED, "Right away, right away!")
    }
}

class TransmuteDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TowerOfLife.stage(player)) {
                in 0 until BUILDER -> "before"
                BUILDER -> "builder"
                ENTERED -> "entered"
                FIXED -> "complete"
                CREATED -> "confront"
                SENT, TALKING -> "again"
                MIND_FIXED -> "scare"
                else -> "gone"
            })
        }
        label("before")
            player(ChatAnim.ASKING, "Hi there. What is this place?")
            npc(ChatAnim.HAPPY, "Ah, this be the Tower of Life! Beautiful, isn't it?")
            player("I prefer ordinary houses.")
            npc(ChatAnim.ANGRY, "Pah, you have no taste.")
        label("builder")
            player(ChatAnim.HAPPY, "I'm a builder!")
            npc(ChatAnim.THINKING, "I question why you are so pleased about this.")
            player(ChatAnim.HAPPY, "Well, I think it's a positive step in my career as a courageous adventurer.")
        label("entered")
            player("I must say, the inside of the tower is really something to behold.")
            npc(ChatAnim.HAPPY, "Why, thanks. You'll find various pieces of machinery to fix in there. You can no doubt find the materials in there, too.")
        label("complete")
            npc(ChatAnim.HAPPY, "At last! Our work is complete!")
        label("confront")
            player(ChatAnim.ANGRY, "I can't believe what you guys have done.")
            npc(ChatAnim.HAPPY, "Marvellous.")
            player(ChatAnim.SCARED, "No. Scary!")
            npc("That too.")
        label("again")
            player("I'm off to talk to the Homunculus.")
            npc("Rather you than me. Can't say you look like you'll make it out alive.")
            player(ChatAnim.ANGRY, "Thanks for the support. How about saying something encouraging.")
            npc(ChatAnim.ASKING, "Like?")
            player("I don't know. How about 'You can do it!' or 'That Homunculus is in for a surprise'.")
            npc(ChatAnim.ASKING, "So, you want me to lie?")
            player(ChatAnim.ANGRY, "Forget it.")
        label("scare")
            player("Well, I've sat down and had a good chat with the Homunculus.")
            npc(ChatAnim.ASKING, "And?")
            player(ChatAnim.HAPPY, "You'll soon find out!")
            npc(ChatAnim.ASKING, "Huh?")
        label("gone")
            npc(ChatAnim.SCARED, "Oh no, look!")
    }
}

class CurrencyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TowerOfLife.stage(player)) {
                in 0 until BUILDER -> "before"
                BUILDER -> "builder"
                ENTERED -> "entered"
                FIXED -> "complete"
                CREATED -> "confront"
                SENT, TALKING -> "again"
                MIND_FIXED -> "scare"
                else -> "gone"
            })
        }
        label("before")
            player("This is quite the tower.")
            npc("Yeah, it cost a fair bit.")
            player(ChatAnim.ASKING, "How much?")
            npc("Well, I had to 'alch' a fair few belongings of my fellow alchemists to afford it.")
            player("I bet they love you for that.")
            npc(ChatAnim.HAPPY, "Everyone loves someone that can create money.")
            player("I don't.")
        label("builder")
            player(ChatAnim.ASKING, "Hi. Sorry, but why do they call you 'Currency'?")
            npc("That's down to my interest in all things of monetary value.")
            player("You must be pretty rich then.")
            npc(ChatAnim.SAD, "I wish. And I was, up until recently.")
            player(ChatAnim.ASKING, "What happened?")
            npc(ChatAnim.SAD, "This tower. Set me back a fair few million.")
            player(ChatAnim.HAPPY, "I'll bet! It pleases you, then, to know that I have just become a builder and have been granted permission to go mess around inside.")
            npc(ChatAnim.SAD, "This is not a good day for me.")
        label("entered")
            player(ChatAnim.ASKING, "Hi, Currency. Got any spare cash?")
            npc(ChatAnim.ASKING, "Nope; you?")
            player(ChatAnim.ASKING, "No, do you?")
            npc(ChatAnim.ASKING, "Afraid not. You?")
            player(ChatAnim.ANGRY, "I'm going to stop before this gets violent.")
        label("complete")
            npc(ChatAnim.HAPPY, "I can almost taste the riches!")
        label("confront")
            player(ChatAnim.SAD, "That is one very sad creature.")
            npc("It'll be alright; it just needs a pat on the back.")
            player(ChatAnim.ANGRY, "Why am I suddenly glad that you're not responsible for sorting out this mess?")
        label("again")
            player("Okay, I'm going to go chat with the Homunculus.")
            npc("Very good.")
            npc(ChatAnim.ASKING, "Could you do us a favour?")
            player("I probably have enough on my plate, but go ahead; what?")
            npc(ChatAnim.ASKING, "Could you ask it a question?")
            player(ChatAnim.ASKING, "Which is?")
            npc(ChatAnim.ASKING, "Does it have any spare cash?")
            player(ChatAnim.THINKING, "Let me think how I can phrase this...")
            player("No.")
            npc(ChatAnim.SAD, "Oh.")
        label("scare")
            player("The Homunculus is a bit better off now.")
            npc(ChatAnim.HAPPY, "Excellent. So we can go back in.")
            player("Not just yet.")
        label("gone")
            npc(ChatAnim.SCARED, "Arrghhh! Have mercy!")
    }
}

class BonafidoDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TowerOfLife.stage(player)) {
                0 -> "stranger"
                STARTED -> "strike"
                SPOKEN_BONAFIDO -> "outfit"
                BUILDER -> "builder"
                ENTERED -> "entered"
                FIXED -> "annoyed"
                CREATED, SENT, TALKING -> "believe"
                else -> "finished"
            })
        }
        label("stranger")
            player(ChatAnim.ASKING, "Are you Bonafido by any chance?")
            npc("That I am, mate.")
            npc(ChatAnim.ASKING, "How can I be of assistance?")

        label("strike")
            player(ChatAnim.ASKING, "Are you Bonafido by any chance?")
            npc("That I am, mate.")
            npc(ChatAnim.ASKING, "How can I be of assistance?")
            player("Well, I've just spoken to Effigy about this tower. He tells me he hired you to work but you're on strike. Something about an extended tea break?")
            npc(ChatAnim.ANGRY, "Extended cup o' char? E's got it all wrong, mate. We know those alchemi-whatsits are up ta somefin' weird in building this tower, wot wiv all the machinery, and until we get some answers we're not movin a muscle.")
            player("Well, he wanted me to do something about it.")
            player(ChatAnim.ASKING, "Is there no way I can convince you to continue?")
            npc("Sorry, mate.")
            player(ChatAnim.ASKING, "Well, can I at least have a look inside the tower?")
            npc("Only builders are allowed in there, like. You don't look like much ov a builder to me.")
            player(ChatAnim.ANGRY, "I take offence at that! Give me a chance; you may be surprised.")
            npc("Okay. Come to me kitted out like a builder - hard hat, some boots, scruffy trousers and shirt - and I'll let ya try out ta be one ov us.")
            exec { player, _ -> TowerOfLife.setStage(player, SPOKEN_BONAFIDO) }
            player(ChatAnim.HAPPY, "Count me in!")

        label("outfit")
            player("Hey, Bonafido.")
            npc(ChatAnim.HAPPY, "Well, if it ain't the wannabe builder!")
            exec { player, _ -> if (TowerOfLife.dressed(player)) loadLabel(player, "quiz") }
            player(ChatAnim.ASKING, "What clothes do I need?")
            npc(ChatAnim.SAD, "Ya don't seem to be able ta remember anyfin'... Dearie me.")
            npc("Come back to me wearin' a hard hat, some scruffy trousers, a good top and some hard boots. Yow shud fand some around 'ere.")

        label("quiz")
            player("So...")
            npc(ChatAnim.HAPPY, "Like a builder frew and frew! Good job - now it's time to test your skills.")
            player(ChatAnim.ASKING, "Okay, what do you want me to build?")
            npc(ChatAnim.AMAZED, "Build?")
            npc(ChatAnim.HAPPY, "Build? Hahaha, don't be a plonka!")
            npc("It's not building skills that makes a true builder, you have to have the right mental attitude, yeah?")
            npc(ChatAnim.THINKING, "Let me see...")
            npc(ChatAnim.ASKING, "You've plenty of work to do, but you need a drink fast - what do you go for?")
            options(
                DialogueOption("juice", "Orange juice", "Orange juice."),
                DialogueOption("tea", "Tea", "Tea."),
                DialogueOption("wine", "Bottle of wine", "Bottle of wine.")
            )
        label("juice")
            npc(ChatAnim.ANGRY, "What are you? A healthy builder? Of course, not juice!")
        label("wine")
            npc(ChatAnim.ANGRY, "Ooh, get Mr Fancy Pants here and his posh wine! You're no builder.")
        label("tea")
            npc(ChatAnim.HAPPY, "Bingo! Ain't nufin' betta.")
            npc("Now, let's hear you whistle!")
            options(
                DialogueOption("dance", "Do a little dance and whistle as loud as you can", skipPlayer = true),
                DialogueOption("tune", "Whistle a pretty tune", skipPlayer = true),
                DialogueOption("attention", "Whistle for attention", skipPlayer = true)
            )
        label("dance")
            exec { player, _ -> emote(player, Emotes.DANCE) }
            line("You do a little dance and whistle as loud as you can.")
            npc(ChatAnim.ANGRY, "What on Gielinor are you doing? Get out of my sight.")
        label("tune")
            line("You whistle a tune.")
            exec { player, _ -> emote(player, Emotes.CHEER) }
            npc("You know, you have quite a talent there.")
            player(ChatAnim.HAPPY, "Why thank you. Do you think I have what it takes to become a famous whistler?")
            npc("No.")
            player(ChatAnim.SAD, "Oh.")
        label("attention")
            exec { player, _ ->
                player.animate(Animation(TolAnim.WHISTLE_BECKON))
                sendMessage(player, "You whistle for attention.")
            }
            npc(ChatAnim.HAPPY, "Wahey! Nice one. Next question.")
            npc(ChatAnim.ASKING, "What's a good sign that you need to replace your trousers?")
            options(
                DialogueOption("cold", "Your legs are getting a bit cold", "Your legs are getting a bit cold?"),
                DialogueOption("ripped", "They're ripped and full of holes", "They're ripped and full of holes."),
                DialogueOption("fade", "The colour is starting to fade", "The colour is starting to fade?")
            )
        label("ripped")
            npc(ChatAnim.ANGRY, "No, no, no. That's the only way they should be!")
        label("fade")
            npc(ChatAnim.SAD, "Oh no, you're really not getting the hang of this are you?")
        label("cold")
            npc(ChatAnim.HAPPY, "Exactamondo! Glad to see you are thinking like a builder.")
            player(ChatAnim.ASKING, "I am?")
            npc("Yes, obviously if your legs are cold, you lost your trousers altogether!")
            player("That's just what I was thinking.")
            npc(ChatAnim.ASKING, "Now the last question - what do you do if you cut your finger?")
            options(
                DialogueOption("cry", "Cry", "Cry."),
                DialogueOption("carry", "Carry on, it'll fix itself", "Carry on, it'll fix itself."),
                DialogueOption("plaster", "Fetch a plaster and ointment", "Fetch a plaster and ointment.")
            )
        label("cry")
            npc(ChatAnim.ANGRY, "When was the last time you saw a builder cry?")
        label("plaster")
            npc("Look, ${player?.username ?: "mate"}, let me give you a bit of advice. If you want to look weak, that's the best way to go.")
        label("carry")
            npc(ChatAnim.HAPPY, "Yep, that's the one!")
            player("Suppose it could get infected then, but that'll just impress the lads all the more.")
            npc(ChatAnim.HAPPY, "Exactly, you're gettin the hang of this quickly!")
            exec { player, _ -> TowerOfLife.setStage(player, BUILDER) }
            npc(ChatAnim.HAPPY, "Cosmic! I canna see no reason why ya can't go in t'tower now. But be careful, there be some precarious situations in there.")
            player(ChatAnim.ASKING, "So, what's left to build?")
            npc("Well, there's a pipe system, a pressure machine and a strange cage up at the top that needs finishing off. The alchemists couldn't explain what they were for.")
            player(ChatAnim.HAPPY, "Thanks!")

        label("builder")
            player("Hi again Bonafido.")
            npc(ChatAnim.HAPPY, "Hi, '${player?.username ?: "mate"} the Builder'! Been into the tower yet?")
            player("Not yet, I'll go when I'm ready. I'm taking my time, may have a quick cup of tea first.")
            npc(ChatAnim.HAPPY, "Hahaha.")

        label("entered")
            player("Heya, Bona. I had a look at the building. There's some complex machinery in there! Going to cost someone.")
            npc("Yep, told ya so. Any idea what those alchemists are up ta?")
            player(ChatAnim.THINKING, "Well, I agree now they're up to something. The question is what...? I don't think we're going to find out much from the alchmists, though.")
            npc(ChatAnim.ASKING, "So what are you going to do?")
            player("I shall see if I can't fix it up and see for myself what is going on. Should be able to get a good reward from them. But don't worry, I'll make sure your efforts don't go unpaid.")
            npc(ChatAnim.HAPPY, "You're a star among builders, that ya are!")

        label("annoyed")
            player(ChatAnim.ANGRY, "I'm really getting annoyed with those alchemists.")
            npc(ChatAnim.ASKING, "Why?")
            player(ChatAnim.ANGRY, "Well, I completed the tower and I still have no idea what it does, and then as soon as I tell Effigy of my hard work, he doesn't say one word of thanks and legs it off into the tower!")
            npc(ChatAnim.ANGRY, "Well, I'll be a rabbit in da eyes of a fox! Best ya chase after 'im then and get us our dosh! Don't you do a runner, now!")
            player("Don't worry, I'm not about to let Effigy get away with treating us builders like this!")

        label("believe")
            player(ChatAnim.AMAZED, "You won't BELIEVE what I just saw!")
            npc(ChatAnim.ASKING, "What? What?")
            player(ChatAnim.AMAZED, "That tower is... a tower of life! I just witnessed with my very own eyes the creation of an homunculus!")
            npc(ChatAnim.ASKING, "A homanque-what?")
            player("Homunculus! They have found a way of creating life itself, but the creature they have made is not a happy being.")
            npc(ChatAnim.ASKING, "And our money?")
            player(ChatAnim.ANGRY, "Are you listening at all? This creature is very dangerous, it needs to be stopped! And fast!")
            npc(ChatAnim.HAPPY, "I'm glad you've got the money sorted.")

        label("finished")
            player("Hi, Bonafido.")
            npc(ChatAnim.ASKING, "Hi. How's the tower?")
            player("Finished, really.")
            npc(ChatAnim.SAD, "Looks like we're out of a job then.")
            player("Oh, I wouldn't worry about it. There are frequently new buildings required around Gielinor. I'm sure your services will be called upon again.")
    }
}

/** 'Black-eye' gives the hard hat for three right answers about Construction. */
class BlackEyeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (hasAnItem(player, TowerOfLife.HARD_HAT).exists()) loadLabel(player, "again") }
            player("Say, that's a nice helmet.")
            npc(ChatAnim.HAPPY, "Why, thanks.")
            player(ChatAnim.ASKING, "I was just wondering if you might be able to help me out with one?")
            npc(ChatAnim.HAPPY, "Always glad to help a budding builder.")
            npc("But first, prove your Construction knowledge by answering some questions.")
            npc(ChatAnim.ASKING, "How many nails does it take to make a rocking chair?")
            options(
                DialogueOption("one", "One", "One?"),
                DialogueOption("five", "Five", "Five?"),
                DialogueOption("three", "Three", "Three?")
            )
        label("one")
            npc(ChatAnim.ASKING, "One? How do you suppose to use a single nail?")
        label("five")
            npc("Nope. Keep guessing!")
        label("three")
            npc(ChatAnim.HAPPY, "Bingo! Okay, now what takes 3 planks, 3 cloths and 3 nails to make, and helps remove light from a room?")
            options(
                DialogueOption("torn", "Torn curtains", "Torn curtains?"),
                DialogueOption("rug", "A brown rug", "A brown rug?"),
                DialogueOption("opulent", "Opulent curtains", "Opulent curtains?")
            )
        label("rug")
            npc("Of course, because that's what everyone needs - a rug up at their window.")
        label("opulent")
            npc("Those curtains are not going to be in any way opulent, matey.")
        label("torn")
            npc(ChatAnim.HAPPY, "Nice one. Last question: I like fish and I want to put some in my garden, but I need a special water feature. What materials would I require?")
            options(
                DialogueOption("close", "8 clay pieces and 3 limestone bricks", "8 clay pieces and 3 limestone bricks?"),
                DialogueOption("clay", "10 clay pieces", "10 clay pieces?"),
                DialogueOption("lime", "10 limestone bricks", "10 limestone bricks?")
            )
        label("close")
            npc(ChatAnim.SAD, "Oh, and you were so close!")
        label("lime")
            npc("Guess again, mate.")
        label("clay")
            npc(ChatAnim.HAPPY, "That's it! You seem to know your stuff. I got a spare helmet from a builder that died on... I mean, err, had to leave the job for greener pastures.")
            player(ChatAnim.ASKING, "Greener pastures?")
            exec { player, _ ->
                addItemOrDrop(player, TowerOfLife.HARD_HAT)
                sendMessage(player, "Try the beckon emote while wearing an item of builders' clothing!")
            }
            player(ChatAnim.WORRIED, "Wait a minute! Is there blood on this helmet?")
            npc(ChatAnim.WORRIED, "Erm, no, that's just, erm, paint. Yes, paint! That's what it is!")
            player("Oh, okay. Thanks. Bye.")
            npc(ChatAnim.HAPPY, "Ha, gullible fool.")
            player(ChatAnim.ASKING, "What?")
            npc("Nothing.")
        label("again")
            player("Say, that's a nice helmet.")
            npc(ChatAnim.HAPPY, "Why, thanks. Some would say as nice as the one you're wearing!")
    }
}

/** 'The Guns' trades his shirt for a beer. */
class TheGunsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (hasAnItem(player, TowerOfLife.SHIRT).exists()) loadLabel(player, "again") }
            player("Hi, I'm looking to get some kit to look like one of you guys.")
            player(ChatAnim.ASKING, "Anything you might be able to help me out with?")
            npc("Well... Urmph! Ye can 'ave me shirt...")
            player(ChatAnim.THINKING, "Hmmm. Has it been cleaned? I don't want some sweaty hand-me-down.")
            npc(ChatAnim.ANGRY, "What? Huhmf! It ain't ever been...uurrgg...worn.")
            player(ChatAnim.ASKING, "Well, that sounds good. Can I have it then?")
            npc("Can't...hurrr...see why not. This is firsty work doh. Could do wiv a beer.")
            exec { player, _ -> if (inInventory(player, Items.BEER_1917)) loadLabel(player, "beer") }
            player(ChatAnim.ASKING, "Sure. What's your 'usual'?")
            npc("I'm a simple...umph...man. I like the bar in Yanille and their cheap beer...")
            player("Simple, cheap beer. No problem.")
        label("beer")
            player(ChatAnim.HAPPY, "Well, today's your lucky day!")
            npc(ChatAnim.HAPPY, "Ahhh! Smashin...urrghh...deal!")
            exec { player, _ -> TowerOfLifeListeners.beerForShirt(player) }
        label("again")
            player("Hi.")
            player(ChatAnim.ASKING, "What do you do when you're not lifting logs above your head?")
            npc(ChatAnim.ASKING, "In my free time?")
            player("Yes.")
            npc(ChatAnim.HAPPY, "All sorts. I like...hummff...a good kebab and a cold beer down...urrghh...the pub. And for those quiet evenings...hurrr...")
            npc(ChatAnim.HAPPY, "A bit of needlepoint is always welcome.")
            player("I can honestly say you're a very original guy.")
    }
}

/** What 'The Guns' says to a drink used on him: [kind] is "again", "ale", "keg" or "noted". */
class TheGunsDrinkDialogue(private val kind: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, kind) }
        label("again")
            player(ChatAnim.HAPPY, "Fancy another?")
            npc("Nah, thanks. You've got your shirt and I've got my energy back.")
        label("ale")
            player(ChatAnim.HAPPY, "Hi! How's this for some booze?")
            npc(ChatAnim.ANGRY, "That's no good. I need some simple beer.")
        label("keg")
            player(ChatAnim.HAPPY, "Fancy another?")
            npc("Nah, thanks, I'm not drinking that.")
        label("noted")
            player(ChatAnim.ASKING, "Beer?")
            npc(ChatAnim.ANGRY, "How do you expect me to drink that?")
            player(ChatAnim.SAD, "Oh, sorry.")
    }
}

/** 'Gummy' lost his trousers to a storm; they are in one of the plants around the tower. */
class GummyDialogue : DialogueLabeller() {
    override fun addConversation() {
            player(ChatAnim.HAPPY, "Why, hello there!")
            npc(ChatAnim.ANGRY, "What do you want?")
            player("Clothing.")
            npc(ChatAnim.ANGRY, "Nope. Need mine.")
            player(ChatAnim.HAPPY, "Ah, come on. You know you want to give me free stuff.")
            npc(ChatAnim.ANGRY, "Stop bothering me, can't you see I'm busy!")
            player("Yes, VERY busy I'm sure.")
            npc("Okay, okay.")
            npc("The other day I was drying my clothes on a line down by the shore. A storm hit and some of my clothing went missing.")
            player(ChatAnim.THINKING, "Likely story. Sure you weren't skinny dipping?")
            exec { player, _ -> TowerOfLifeListeners.trousersPlant(player) }
            npc(ChatAnim.ANGRY, "Just go look and leave me be! Search around the tower and you may find them.")
    }
}

/** 'No fingers' won't give his boots away; once he has said so, he can be pickpocketed for them. */
class NoFingersDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (getVarbit(player, TowerOfLife.VB_NOFINGERS_ASKED) == 1) loadLabel(player, "again") }
            player("Hello. I was just wondering... I don't suppose you have any spare clothing you could lend me?")
            npc("I do have many boots.")
            player(ChatAnim.HAPPY, "Ah, thanks.")
            npc(ChatAnim.ANGRY, "But there's no way I'm giving any to you.")
            player(ChatAnim.ASKING, "Oh, but why? I could pay you!")
            exec { player, _ -> setVarbit(player, TowerOfLife.VB_NOFINGERS_ASKED, 1, true) }
            npc("Nope. Only real builders can wear builders' boots, and you're not even close.")
        label("again")
            player("Hi.")
            npc(ChatAnim.ASKING, "Don't suppose you've seen any boots around here? Size nine, steel toed, brown leather...")
            player(ChatAnim.WORRIED, "Nope, not at all. I'd best be going. Have a nice day. Bye!")
    }
}

/** The Homunculus in the broken cage at the top of the tower, and the fourteen questions that settle its mind. */
class HomunculusTopDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TowerOfLife.stage(player)) {
                SENT -> "first"
                TALKING -> "returning"
                else -> "better"
            })
        }
        label("first")
            player(ChatAnim.ASKING, "Hello?")
            npc(ChatAnim.ANGRY, "Leeet mwwe free. Argyyghh.")
            exec { player, _ -> TowerOfLife.setStage(player, TALKING) }
            player("It's okay, I'm here to help you.")
            npc(ChatAnim.ANGRY, "Lieees. Grahhh")
            player("No, honest. I helped the alchemists, but I had no idea what their plans involved.")
            npc(ChatAnim.SAD, "Arggh, so alchemist create me now I trapped for experiements. But still I confused.")
            player(ChatAnim.ASKING, "About what?")
            npc(ChatAnim.THINKING, "Me see logic, feeeel magic. A mix of the two.")
            player(ChatAnim.THINKING, "Hmmm. A creature created of logic and magic.")
            player(ChatAnim.HAPPY, "Don't fear. I shall fix your mind!")
            npc(ChatAnim.SAD, "No so sure it is easy to do. No one canna 'elp. Arghhh.")
            player("Watch me.")
            goto("mind")

        label("returning")
            player("It's me again, Homunculus.")
            player(ChatAnim.ASKING, "Do you remember?")
            npc(ChatAnim.SCARED, "Stranger... nooo, help meee.")
            player("Stay calm, let's do this.")
            goto("mind")

        label("mind")
            line("You must now make sense of the Homunculus's mind. Force him to either follow the line of logic or the line of magic.")
            player("You tell me that you're confused, so ask me some questions!")
            exec { player, _ -> HomunculusMind.begin(player) }
            npc("Ah, please...")
            goto("q0")

        for ((i, q) in HomunculusMind.QUESTIONS.withIndex()) {
            label("q$i")
                options(*q.answers.mapIndexed { j, a -> DialogueOption("q${i}a$j", a.first, skipPlayer = true) }.toTypedArray(), title = q.text)
            for (j in q.answers.indices) {
                label("q${i}a$j")
                    exec { player, _ ->
                        val settled = HomunculusMind.answer(player, q.answers[j].second)
                        loadLabel(player, if (settled != null) "settled_$settled" else "q${(i + 1) % HomunculusMind.QUESTIONS.size}")
                    }
            }
        }

        label("settled_magic")
            npc(ChatAnim.HAPPY, "That it! Make sense now, thank you!")
            player("I decided to root for magic.")
            goto("settled")
        label("settled_logic")
            npc(ChatAnim.HAPPY, "That it! Make sense now, thank you!")
            player("I decided to root for logic.")
            goto("settled")
        label("settled")
            npc("No does matter which you chose. Me needed organise my thoughts. I see there is truth in both.")
            player("Okay.")
            npc(ChatAnim.ANGRY, "Now we go scare alchemies - they have been wrong to do this! Although I have life, they mustn't go about this again.")
            player(ChatAnim.ASKING, "Sounds like a good plan. Can you get out of that cage?")
            npc(ChatAnim.HAPPY, "Easy. You run down and I watching from here. I surprise right moment.")
            player("Okay.")

        label("better")
            player(ChatAnim.ASKING, "How are you?")
            npc(ChatAnim.HAPPY, "Better. You been mine angel. I now have the understanding I need.")
            player(ChatAnim.HAPPY, "My pleasure.")
            npc("Please, alchemists you speak, me appear to surprise.")
            player(ChatAnim.THINKING, "I'm not sure I understand, but okay, I will go have a word with them.")
            npc(ChatAnim.HAPPY, "Thank you.")

    }
}

/** The Homunculus in the dungeon: the quest's end, then Creature Creation. */
class HomunculusDungeonDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                isQuestComplete(player, Quests.TOWER_OF_LIFE) -> "creatures"
                TowerOfLife.stage(player) == SCARED -> "finish"
                else -> "not_yet"
            })
        }
        label("finish")
            player(ChatAnim.AMAZED, "This place is bizarre!")
            npc(ChatAnim.HAPPY, "Me do know. Pleased you rescue.")
            player(ChatAnim.ASKING, "My pleasure. So what is this place?")
            npc("They use essence of Guthix power. Create tower pump this from ground. Make me with godly power. Dangerous.")
            player("Oh dear, but you're okay now. You have this place to reside in.")
            npc(ChatAnim.HAPPY, "Thrank you. For reward you speak me, I makes monsters.")
            exec { player, _ -> finishQuest(player, Quests.TOWER_OF_LIFE) }

        label("creatures")
            player(ChatAnim.ASKING, "Hi there, you mentioned something about creating monsters...?")
            npc(ChatAnim.HAPPY, "Good! I gain know from alchemists and builders. Me make beings.")
            player(ChatAnim.THINKING, "Interesting. Tell me if I'm right. By the alchemists and builders creating you, you have inherited their combined knowledge in much the same way that a child might inherit the looks of their parents.")
            npc(ChatAnim.HAPPY, "Yes, you right!")
            player(ChatAnim.ASKING, "So what do you need me to do?")
            npc("Inspect symbol of life altars around dungeon. You see item give. Use item on altar. Activate altar to create, you fight.")
            player("Okay. Sounds like a challenge.")

        label("not_yet")
            npc(ChatAnim.SAD, "Stranger... nooo, help meee.")
    }
}

/**
 * The Homunculus's mind (varbit 3358, shown by overlay 508): each magic answer moves it one step towards magic (0), each
 * logic answer one step towards logic (14); seven of a kind settle it. The fourteen questions and which answer is which
 * are the OSRS wiki's quest page; the questions repeat until it is settled.
 */
object HomunculusMind {
    const val OVERLAY = 508
    const val MIDDLE = 7
    const val MAGIC = -1
    const val LOGIC = 1
    const val NEITHER = 0

    class Question(val text: String, val answers: List<Pair<String, Int>>)

    val QUESTIONS = listOf(
        Question("How can I make fire appear at my fingertips?", listOf("Get some logs and a tinderbox." to LOGIC, "With the aid of 5 fire runes." to MAGIC, "That's impossible! No one can do that!" to NEITHER)),
        Question("How do dragons breathe fire?", listOf("Not too sure, I've never seen it happen." to NEITHER, "With the help of the magical dragonstones!" to MAGIC, "By ignition of gas in their belly as they exhale." to LOGIC)),
        Question("What do people do, day-in, day-out?", listOf("Runecraft, enchant jewellery, perform alchemy." to MAGIC, "Eat, sleep, nothing that exciting." to NEITHER, "Fletching, Crafting, Smithing." to LOGIC)),
        Question("What could I do with unwanted bones?", listOf("Bury them." to LOGIC, "I'd like to think you wouldn't be carrying bones around." to NEITHER, "Turn them into bananas or peaches!" to MAGIC)),
        Question("What's the best way to travel?", listOf("I'm not really much of a traveller, sorry." to NEITHER, "Run, run as fast as you can." to LOGIC, "Depends where you are headed, but teleport spells are a safe bet." to MAGIC)),
        Question("I hear people whisper of potions...", listOf("Yes, you can make magic potions to boost your skills." to MAGIC, "People mix together ingredients in vials. The nutrients will help you." to LOGIC, "Yes, liquid-filled vials. Big deal." to NEITHER)),
        Question("How are runes created?", listOf("By harnessing the power of the gods!" to MAGIC, "Never seen one personally." to NEITHER, "Take some essence to an altar and use a talisman." to LOGIC)),
        Question("Can people move things with the power of the mind?", listOf("Perhaps. I've never seen it myself, though." to NEITHER, "Yep, you can use the Telekinetic Grab spell." to MAGIC, "Sure. Use your brain to tell someone to move it!" to LOGIC)),
        Question("How can I possibly exist?", listOf("Through the power of alchemy." to MAGIC, "It's beyond me!" to NEITHER, "It's a simple case of combining materials." to LOGIC)),
        Question("Explain those flashing sparks that scared the alchemists.", listOf("You have special powers - no surprise seeing how you were created." to MAGIC, "Coincidence - there is a lot of loose metal around." to LOGIC, "Yeah, they were cool! Nice one." to NEITHER)),
        Question("I want to learn more - what should I study?", listOf("Try some Mining followed by Smithing." to LOGIC, "How about Magic and Runecrafting?" to MAGIC, "That's up to you; depends on what you find interesting." to NEITHER)),
        Question("If I can reach out far enough I can grab the sun.", listOf("Don't be silly! You'd get burnt!" to NEITHER, "Can't see why not, anything is possible." to MAGIC, "Well the sun is not actually there, it's where it used to be!" to LOGIC)),
        Question("Am I a creature of magic or a creature of logic?", listOf("Everything has a reason, even if you don't know what it is." to LOGIC, "Probably a bit of both." to NEITHER, "Your very existense speaks of mystical forces." to MAGIC)),
        Question("Which do you believe in?", listOf("Magic." to MAGIC, "I'm too laid back to really care, mate." to NEITHER, "Logic." to LOGIC)),
    )

    fun begin(player: Player) {
        setVarbit(player, TowerOfLife.VB_HOMON_ALIGN, MIDDLE)
        openOverlay(player, OVERLAY)
        // walking away mid-way muddles it again: the overlay goes with the conversation
        player.hook(core.api.Event.DialogueClosed, object : core.game.event.EventHook<core.game.event.DialogueCloseEvent> {
            override fun process(entity: core.game.node.entity.Entity, event: core.game.event.DialogueCloseEvent) {
                entity.unhook(this)
                end(entity as Player)
            }
        })
    }

    /** Moves the mind by one answer; "magic" or "logic" once it is settled (the quest moves on), else null. */
    fun answer(player: Player, kind: Int): String? {
        val now = (getVarbit(player, TowerOfLife.VB_HOMON_ALIGN) + kind).coerceIn(0, 2 * MIDDLE)
        setVarbit(player, TowerOfLife.VB_HOMON_ALIGN, now)
        val settled = when (now) { 0 -> "magic"; 2 * MIDDLE -> "logic"; else -> return null }
        TowerOfLife.setStage(player, MIND_FIXED)
        closeOverlay(player)
        return settled
    }

    fun end(player: Player) {
        if (TowerOfLife.stage(player) < MIND_FIXED) setVarbit(player, TowerOfLife.VB_HOMON_ALIGN, MIDDLE)
        closeOverlay(player)
    }

}

/** The quest's animations and spot animations (OSRS names; the ids are this cache's, as the Frogeel's 5841 shows). */
object TolAnim {
    const val RUMMAGE = 5819           // searching a crate
    const val WHISTLE_BECKON = 5845    // the builder's beckon
    const val FIX_MACHINE = 5846
    const val MAGE_READY = 5823
    const val MAGIC_TABLE = 5824
    const val CAGE_SURROUND = 5830
    const val HOMUNCULUS_SUMMON = 5833
    const val HOMUNCULUS_MAGIC = 5834
    const val HOMUNCULUS_ANGRY = 5837
    const val LIFESYMBOL_GLOW = 5844
    const val INTERFACE_LEAK = 5813
    const val WATER_FLOW = 5828
    const val PICKPOCKET = 881
    const val GFX_RUMMAGE = 1025
    const val GFX_MAGIC = 1026
}
