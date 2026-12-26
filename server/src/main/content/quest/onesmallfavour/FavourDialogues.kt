package content.quest.onesmallfavour

import content.data.Quests
import content.quest.onesmallfavour.OneSmallFavour as F
import content.quest.onesmallfavour.FavourListeners as L
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import platform.scaling.Batching

/*
 * Every conversation of One Small Favour. There is no 2004 script for this quest and the OSRS wiki's transcript could
 * not be fetched from the build machine, so the lines are written from the walkthrough: each favour, name, price and
 * joke is the quest's and every option the quest helper names is kept letter for letter, but the wording between them
 * is not Jagex's.
 *
 * One class serves all of them: FavourListeners.topic picks the conversation for the person and the player's stage,
 * and `ordinary` is that person's everyday dialogue, offered as "Something else." wherever they have one.
 */
class FavourDialogue(private val topic: String, private val ordinary: ((Player, NPC) -> Unit)?) : DialogueLabeller() {

    /** The quest's own opening line as an option beside the person's everyday conversation. */
    private fun gate(text: String, silent: Boolean = false) {
        if (ordinary == null) {
            if (!silent) player(if (text.endsWith("?")) ChatAnim.ASKING else ChatAnim.NEUTRAL, text)
            return
        }
        options(DialogueOption("favour", text, expression = if (text.endsWith("?")) ChatAnim.ASKING else ChatAnim.NEUTRAL, skipPlayer = silent), DialogueOption("other", "Something else.", skipPlayer = true))
        label("other")
        exec { player, npc -> ordinary?.invoke(player, npc) }
        label("favour")
    }

    private fun advance(stage: Int) = exec { player, _ -> F.setStage(player, stage) }

    private fun give(stage: Int, vararg items: Int) = exec { player, _ ->
        for (item in items) addItemOrDrop(player, item, 1)
        F.setStage(player, stage)
    }

    /** Sells a lost quest item back: [price] coins for [item]. */
    private fun resell(item: Int, price: Int, offer: String, thanks: String) {
        npc(ChatAnim.HALF_ASKING, offer)
        options(DialogueOption("buy", "Okay, here's $price coins.", expression = ChatAnim.ROLLING_EYES), DialogueOption("nobuy", "I'll look for the one I had."))
        label("nobuy")
        npc("As you like.")
        label("buy")
        exec { player, _ -> loadLabel(player, if (removeItem(player, Item(995, price))) "bought" else "poor") }
        label("poor")
        npc(ChatAnim.ANNOYED, "You haven't got $price coins. Come back when you have.")
        label("bought")
        exec { player, _ -> addItemOrDrop(player, item, 1) }
        npc(ChatAnim.FRIENDLY, thanks)
    }

    override fun addConversation() {
        when (topic) {
            // ---- Yanni Salika
            "yanni_start" -> {
                npc(ChatAnim.ASKING, "Welcome to Yanni's antiques. Buying, selling, or just admiring?")
                options(
                    DialogueOption("ask", "Is there anything else interesting to do around here?", expression = ChatAnim.ASKING),
                    DialogueOption("bye", "Just admiring, thanks.")
                )
                label("bye")
                npc(ChatAnim.FRIENDLY, "Admire away. Mind the vases.")
                label("ask")
                exec { player, _ -> if (!L.meetsRequirements(player)) loadLabel(player, "not_ready") }
                npc(ChatAnim.THINKING, "Interesting? Well... there is one small favour you could do me. Hardly anything. It will take you no time at all.")
                npc(ChatAnim.ASKING, "A customer wants a chair restored in red mahogany and I haven't a splinter of it. The jungle foresters south of the village cut it. Would you fetch me one log?")
                options(
                    DialogueOption("yes", "Yes."),
                    DialogueOption("no", "No."),
                    title = "Start the One Small Favour quest?"
                )
                label("no")
                npc("Oh. Well, if you find yourself with a spare moment.")
                label("yes")
                npc(ChatAnim.HAPPY, "Splendid! One red mahogany log, from a jungle forester just south of the village. I'm sure there won't be any complications.")
                exec { player, _ -> startQuest(player, Quests.ONE_SMALL_FAVOUR) }
                label("not_ready")
                npc("There is a little something, but I need someone who knows the village's story, has run an errand for the wizards and the druids, and is handy: a fair climber, potter, herbalist and smith.")
                line("You need Shilo Village, Rune Mysteries and Druidic Ritual, and 36 Agility,", "25 Crafting, 18 Herblore and 30 Smithing.")
            }
            "yanni_waiting" -> {
                npc("Have you got my red mahogany log yet? It was only one small favour.")
                player(ChatAnim.HALF_GUILTY, "Not yet. There have been one or two complications.")
                npc(ChatAnim.ANNOYED, "Complications? For one log? Dear me.")
            }
            "yanni_finish" -> {
                player(ChatAnim.ANGRY, "Here is your red mahogany log. You would not believe what I went through to get it.")
                npc(ChatAnim.SAD, "Oh! The log. How kind. I'm afraid the customer got tired of waiting and bought a chair in Ardougne.")
                player(ChatAnim.SILENT, "...")
                npc("Still, a favour is a favour. Take these: two old lamps that have been cluttering the shelf, and a key ring a smith left as payment. Thank you ever so much.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.RED_MAHOGANY))) finishQuest(player, Quests.ONE_SMALL_FAVOUR)
                }
            }
            "yanni_ring" -> {
                npc(ChatAnim.FRIENDLY, "My favourite errand-runner! But where is your key ring? Lost? And every key on it, I suppose.")
                npc("I took another from the same smith. You can have it for 500 coins.")
                options(DialogueOption("buy", "Okay, here's 500 coins.", expression = ChatAnim.ROLLING_EYES), DialogueOption("nobuy", "No, thank you."))
                label("nobuy")
                npc("As you wish.")
                label("buy")
                exec { player, _ -> loadLabel(player, if (removeItem(player, Item(995, 500))) "bought" else "poor") }
                label("poor")
                npc(ChatAnim.ANNOYED, "That isn't 500 coins. I do antiques, not charity.")
                label("bought")
                exec { player, _ ->
                    content.quest.KeyRing.clear(player)
                    addItemOrDrop(player, L.KEY_RING, 1)
                }
                npc("One steel key ring. Do keep hold of it.")
            }
            "yanni_done" -> {
                npc(ChatAnim.ASKING, "My favourite errand-runner! I don't suppose you'd do me another small favour?")
                player(ChatAnim.ANNOYED, "No.")
            }

            // ---- Jungle forester
            "forester_start" -> {
                gate("I need to talk to you about red mahogany.")
                npc("Red mahogany? I've a stack of it. Lovely stuff, hard as iron, which is the trouble: it has ruined my axe.")
                npc(ChatAnim.ASKING, "Tell you what. Get my axe sharpened and a log is yours. Captain Shanks on the coast west of here knows people. One small favour, eh?")
                options(
                    DialogueOption("take", "Okay, I'll take your axe to get it sharpened.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("leave", "I'd rather not.")
                )
                label("leave")
                npc(ChatAnim.ANNOYED, "No axe, no log.")
                label("take")
                npc(ChatAnim.HAPPY, "Good on you. Look after it.")
                give(F.GOT_AXE, L.BLUNT_AXE)
            }
            "forester_axe_again" -> {
                gate("I've lost your axe.")
                npc("Lucky for you I found it lying in the jungle. Here. Do try to get it to someone who can sharpen it.")
                exec { player, _ -> addItemOrDrop(player, L.BLUNT_AXE, 1) }
            }
            "forester_waiting" -> {
                npc(ChatAnim.ASKING, "Is my axe sharp yet?")
                player(ChatAnim.HALF_GUILTY, "Not yet. It's become a little involved.")
                npc("It's only an axe, mate.")
            }
            "forester_return" -> {
                gate("I have your axe, sharpened.")
                npc(ChatAnim.HAPPY, "Look at the edge on that! You could shave a jaguar with it. Here's your red mahogany log, as promised.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.SHARP_AXE))) {
                        addItemOrDrop(player, L.RED_MAHOGANY, 1)
                        F.setStage(player, F.RETURN_YANNI)
                    }
                }
            }
            "forester_log_again" -> {
                gate("I've lost the red mahogany log.")
                resell(L.RED_MAHOGANY, 200, "Lost it? That was good timber. I can cut you another for 200 coins.", "There you go. Hold it with both hands this time.")
            }

            // ---- Captain Shanks
            "shanks" -> {
                gate("Can you get this axe sharpened?")
                npc("Me? I sail a ship, I don't grind axes. You want Brian, in the axe shop at Port Sarim. Finest edge in Asgarnia.")
                npc("I can sell you a ticket to Port Sarim, as it happens. Ask me again if you want one.")
                exec { player, _ -> if (F.stage(player) == F.GOT_AXE) F.setStage(player, F.SHANKS_TOLD) }
            }

            // ---- Brian
            "brian_start" -> {
                gate("Do you sharpen axes?")
                npc(ChatAnim.SAD, "Hm? Axes. Yes. No. I can't think about axes today, my mind's elsewhere.")
                options(
                    DialogueOption("cursed", "Look, can you sharpen this cursed axe or what?", expression = ChatAnim.ASKING),
                    DialogueOption("later", "I'll come back when you're feeling better.")
                )
                label("later")
                npc(ChatAnim.SAD, "Do. Sorry.")
                label("cursed")
                npc(ChatAnim.SAD, "Sorry. It's a friend of mine. He's up in court for something he didn't do and nobody will speak for his character.")
                npc("Aggie in Draynor knows him well. If she'd stand as a character witness I could put my mind to your axe. Would you ask her? Just a small favour.")
                options(
                    DialogueOption("ok", "Ok, ok, I'll do it! I'll go and see Aggie.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "I only wanted an axe sharpened.", expression = ChatAnim.ANNOYED)
                )
                label("no")
                npc("And I only want my friend out of the dock.")
                label("ok")
                npc(ChatAnim.HAPPY, "Bless you. Leave the axe with me, it'll be ready the moment I hear she's agreed.")
                exec { player, _ ->
                    removeItem(player, Item(L.BLUNT_AXE))
                    F.setStage(player, F.SEE_AGGIE)
                }
            }
            "brian_no_axe" -> {
                gate("Do you sharpen axes?")
                npc(ChatAnim.ANNOYED, "I do, when there's an axe in front of me. You haven't brought one.")
            }
            "brian_waiting" -> {
                gate("About that axe...")
                npc("Has Aggie agreed to be a character witness? I can't settle to anything until she has.")
                player(ChatAnim.HALF_GUILTY, "I'm working on it.")
            }
            "brian_return" -> {
                gate("Aggie says she'll be a character witness.")
                npc("She will? That's a weight off. Right, where's that axe... there. Sharp enough to split a hair lengthways.")
                give(F.RETURN_FORESTER, L.SHARP_AXE)
            }
            "brian_axe_again" -> {
                gate("I've lost the sharpened axe.")
                npc(ChatAnim.ANNOYED, "You're lucky I had a spare head on the bench. I've put an edge on it. Don't lose this one.")
                exec { player, _ -> addItemOrDrop(player, L.SHARP_AXE, 1) }
            }

            // ---- Aggie
            "aggie_start" -> {
                gate("Could I ask you about being a character witness?")
                npc(ChatAnim.SAD, "For Brian's friend? I'd gladly speak for him, dear, but I can't leave the cauldron. My apprentice has vanished and there's nobody to stir.")
                options(
                    DialogueOption("guess", "Let me guess, you're going to ask me to do you a favour?", expression = ChatAnim.ASKING),
                    DialogueOption("shame", "That's a shame. Goodbye.")
                )
                label("shame")
                npc("Goodbye, dear.")
                label("guess")
                npc(ChatAnim.SAD, "Only a small one! Jimmy the Chisel, his name is. He went off to spy on that H.A.M. lot under the trapdoor west of Lumbridge and never came back. Find him and I'll be your witness.")
                options(
                    DialogueOption("ok", "Oh, okay, I'll see if I can find Jimmy.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "I'm not going near that lot.")
                )
                label("no")
                npc(ChatAnim.ANNOYED, "Then the cauldron keeps me here.")
                label("ok")
                npc("Their leader in there is a man called Johanhus Ulsbrecht. Mind how you speak to him.")
                advance(F.FIND_JIMMY)
            }
            "aggie_waiting" -> {
                gate("About Jimmy...")
                npc("Have you found my Jimmy? The H.A.M. hideout, dear, under the trapdoor west of Lumbridge.")
            }
            "aggie_return" -> {
                gate("Jimmy is free.")
                npc(ChatAnim.HAPPY, "So he is, he walked in an hour ago smelling of chickens. Thank you, dear. Tell Brian I'll speak for his friend, and gladly.")
                advance(F.RETURN_BRIAN)
            }

            // ---- Johanhus Ulsbrecht
            "johanhus_start" -> {
                npc(ChatAnim.SUSPICIOUS, "You are not one of the faithful. State your business.")
                options(
                    DialogueOption("jimmy", "I'm looking for Jimmy the Chisel."),
                    DialogueOption("leave", "No business. I'm leaving.")
                )
                label("leave")
                npc(ChatAnim.ANGRY, "See that you do.")
                label("jimmy")
                npc(ChatAnim.SUSPICIOUS, "The spy. He is in our cells, and there he stays. Unless...")
                options(
                    DialogueOption("favour", "And I suppose you need me to do you a favour?", expression = ChatAnim.ASKING),
                    DialogueOption("leave2", "Keep him, then.")
                )
                label("leave2")
                npc(ChatAnim.SUSPICIOUS, "We intend to.")
                label("favour")
                npc(ChatAnim.SUSPICIOUS, "Our people must eat. The farmers hereabouts are slow to sell to us. Arrange a steady supply of chickens for this camp and the spy walks free. Try the farmer Fred, north of Lumbridge.")
                options(
                    DialogueOption("ok", "Ok, Jimmy has to be worth more than a few scrawny chickens!", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "I'm no poultry merchant.")
                )
                label("no")
                npc(ChatAnim.ANGRY, "Then we have nothing to discuss.")
                label("ok")
                npc(ChatAnim.SUSPICIOUS, "We shall see what he is worth when the chickens arrive.")
                advance(F.SEE_FRED)
            }
            "johanhus_waiting" -> {
                npc(ChatAnim.ANGRY, "I see no chickens. The spy stays where he is.")
            }
            "johanhus_return" -> {
                player("Seth Groats is sending you chickens. A regular supply.")
                npc(ChatAnim.SUSPICIOUS, "So the first crate tells me. A bargain is a bargain: the spy is released. Tell his witch to keep her apprentices out of our affairs.")
                advance(F.RETURN_AGGIE)
            }
            "johanhus_idle" -> {
                npc(ChatAnim.ANGRY, "The cause has no time for idle talk. Move along.")
            }

            // ---- Fred the Farmer
            "fred" -> {
                gate("I need to talk to you about Jimmy.")
                npc(ChatAnim.THINKING, "Jimmy? Don't know any Jimmy. Unless he's a sheep.")
                player("He's a man held by H.A.M. They'll let him go for a supply of chickens.")
                npc("Chickens! I've barely enough hens for my own eggs. You want Seth Groats, over the river on the Varrock road. Got more chickens than sense, has Seth.")
                advance(F.SEE_SETH)
            }
            "fred_again" -> {
                gate("I need to talk to you about Jimmy.")
                npc("I told you: Seth Groats, across the river. He's the chicken man.")
            }

            // ---- Seth Groats
            "seth_start" -> {
                gate("I need to talk to you about chickens.")
                npc("Chickens I've got. Hundreds of the blighters. Send them to them H.A.M. folk? Their money's good as any.")
                npc("Trouble is, I've nothing to send them in. Horvik in Varrock was making me chicken cages, only I never took him the steel. Take him three steel bars, bring me back five cages, and your chickens are on their way.")
                options(
                    DialogueOption("ok", "Oh, ok! I guess it's not that much further to Varrock!", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "This is getting out of hand.", expression = ChatAnim.ANNOYED)
                )
                label("no")
                npc(ChatAnim.ANNOYED, "Suit yourself. The chickens aren't going anywhere.")
                label("ok")
                npc("Three steel bars, mind. Horvik's the armourer, north-east of the square.")
                advance(F.SEE_HORVIK)
            }
            "seth_waiting" -> {
                gate("I need to talk to you about chickens.")
                npc("Five chicken cages from Horvik, then we'll talk chickens.")
            }
            "seth_return" -> {
                gate("I have your five chicken cages.")
                exec { player, _ -> if (amountInInventory(player, L.CHICKEN_CAGE) < 5) loadLabel(player, "short") }
                npc(ChatAnim.HAPPY, "Proper job! I'll have the first lot round to that hideout before you can say 'cluck'.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.CHICKEN_CAGE, 5))) F.setStage(player, F.RETURN_JOHANHUS)
                }
                label("short")
                npc(ChatAnim.ANNOYED, "That's not five. I need five chicken cages. Horvik will make more from pigeon cages if you've lost some.")
            }

            // ---- Horvik
            "horvik_start" -> {
                gate("Hi, I need to talk to you about chicken cages!")
                npc(ChatAnim.SAD, "*cough* Seth's cages. I've not... *cough* ...started them. No steel, and I can hardly lift a hammer.")
                npc("Bring me three steel bars, and five pigeon cages to work from. And if you'd ask the Apothecary for something for this chest, I might live to make them.")
                options(
                    DialogueOption("ok", "Ok, I guess one good turn deserves another.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "You should see a doctor, not me.")
                )
                label("no")
                npc(ChatAnim.SAD, "*cough* Probably.")
                label("ok")
                exec { player, _ -> loadLabel(player, if (Batching.take(player, Item(L.STEEL_BAR, 3))) "bars" else "nobars") }
                label("nobars")
                npc(ChatAnim.SAD, "I'll need those three steel bars first. *cough* Come back with them.")
                label("bars")
                npc(ChatAnim.SAD, "Three bars. Good. *cough* Now see the Apothecary, south-west of the square. Tell him it's for Horvik.")
                advance(F.SEE_APOTHECARY)
            }
            "horvik_waiting" -> {
                gate("Hi, I need to talk to you about chicken cages!")
                npc(ChatAnim.SAD, "*cough* Medicine first. The Apothecary knows what I need.")
            }
            "horvik_medicine" -> {
                gate("I have your medicine.")
                exec { player, _ -> if (!inInventory(player, L.TINCTURE) || !inInventory(player, L.SALTS)) loadLabel(player, "missing") }
                npc(ChatAnim.HAPPY, "*sniff* ...Oh, that's better. That's much better. I can breathe!")
                npc("Right. Chicken cages. I've the steel; bring me five pigeon cages and I'll have them altered in no time. There are always some behind a house in the middle of East Ardougne.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.TINCTURE)) && removeItem(player, Item(L.SALTS))) F.setStage(player, F.PIGEON_CAGES)
                }
                label("missing")
                npc(ChatAnim.SAD, "*cough* I need both: the herbal tincture and the breathing salts. The Apothecary has them.")
            }
            "horvik_cages" -> {
                gate("I have the five pigeon cages you asked for!")
                exec { player, _ -> if (amountInInventory(player, L.PIGEON_CAGE) < 5) loadLabel(player, "short") }
                npc("Let's have them. A bar here, a wider door there... done. Five chicken cages for Seth.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.PIGEON_CAGE, 5))) {
                        addItemOrDrop(player, L.CHICKEN_CAGE, 5)
                        F.setStage(player, F.RETURN_SETH)
                    }
                }
                label("short")
                npc("I need five pigeon cages to work from. Behind a house in the middle of East Ardougne, last I heard.")
            }
            "horvik_cages_again" -> {
                gate("I've lost some of the chicken cages.")
                exec { player, _ -> if (!inInventory(player, L.PIGEON_CAGE) || !inInventory(player, 995, 100)) loadLabel(player, "need") }
                npc("Give me that pigeon cage and 100 coins for the steel.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.PIGEON_CAGE)) && removeItem(player, Item(995, 100))) addItemOrDrop(player, L.CHICKEN_CAGE, 1)
                }
                npc("One chicken cage. Come back for each one you're short.")
                label("need")
                npc(ChatAnim.SAD, "Bring me a pigeon cage and 100 coins for each one you're missing and I'll make another.")
            }

            // ---- Apothecary
            "apothecary_start" -> {
                gate("Talk about One Small Favour.", silent = true)
                player("Horvik the armourer is ill. He asked for something for his chest.")
                npc("Horvik? Forge lung, no doubt. A herbal tincture to drink, here, and breathing salts to clear the head. The salts are in my airtight pot, just up... here...")
                exec { player, _ -> playAudio(player, L.SOUND_SHATTER) }
                line("The pot slips from his fingers. There is a crash, and it lies in pieces across the floor.")
                npc(ChatAnim.ANNOYED, "Bother. That was my only airtight pot, and salts go off in an hour without one. Tassie Slipcast in the Barbarian Village makes them. Fetch me a new one and I'll mix a fresh batch.")
                options(
                    DialogueOption("ok", "Oh, ok, I guess it's not that far to the Barbarian Village.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "Can't you use a jar?", expression = ChatAnim.ASKING)
                )
                label("no")
                npc(ChatAnim.ANNOYED, "A jar! Would you keep a dragon in a hen-coop?")
                label("ok")
                npc("Take the tincture now. An airtight pot, remember: a pot with a fitted lid.")
                give(F.SEE_TASSIE, L.TINCTURE)
            }
            "apothecary_waiting" -> {
                gate("Talk about One Small Favour.", silent = true)
                npc("I can't make breathing salts without an airtight pot to keep them in. Tassie Slipcast, Barbarian Village.")
                options(
                    DialogueOption("go", "I guess I can go to the Barbarian Village."),
                    DialogueOption("tincture", "I've lost the herbal tincture.", optionIf = { player, _ -> !inInventory(player, L.TINCTURE) })
                )
                label("go")
                npc("Do. Horvik isn't getting any better.")
                label("tincture")
                npc(ChatAnim.ANNOYED, "Careless. Here is another bottle.")
                exec { player, _ -> addItemOrDrop(player, L.TINCTURE, 1) }
            }
            "apothecary_pot" -> {
                gate("Talk about One Small Favour.", silent = true)
                exec { player, _ -> if (!inInventory(player, L.AIRTIGHT_POT)) loadLabel(player, "nopot") }
                player("I have an airtight pot for you.")
                npc("A good fit, too. One moment... sal ammoniac, a pinch of this... there. Breathing salts for Horvik. Keep the lid on.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.AIRTIGHT_POT))) {
                        addItemOrDrop(player, L.SALTS, 1)
                        if (!inInventory(player, L.TINCTURE)) addItemOrDrop(player, L.TINCTURE, 1)
                        F.setStage(player, F.RETURN_HORVIK)
                    }
                }
                label("nopot")
                npc("I still need that airtight pot: a pot lid, fired, fitted to an ordinary pot.")
            }
            "apothecary_salts_again" -> {
                gate("Talk about One Small Favour.", silent = true)
                exec { player, _ -> if (!inInventory(player, L.AIRTIGHT_POT) || !inInventory(player, 995, 200)) loadLabel(player, "need") }
                npc(ChatAnim.ANNOYED, "Lost them? Another pot, then, and 200 coins for the ingredients.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.AIRTIGHT_POT)) && removeItem(player, Item(995, 200))) {
                        addItemOrDrop(player, L.SALTS, 1)
                        if (!inInventory(player, L.TINCTURE)) addItemOrDrop(player, L.TINCTURE, 1)
                    }
                }
                npc("There. Take them straight to Horvik.")
                label("need")
                npc("Horvik needs the tincture and the salts. If you've lost the salts, bring me another airtight pot and 200 coins.")
                exec { player, _ -> if (!inInventory(player, L.TINCTURE)) addItemOrDrop(player, L.TINCTURE, 1) }
            }

            // ---- Tassie Slipcast
            "tassie_start" -> {
                player("I need an airtight pot for the Apothecary in Varrock.")
                npc(ChatAnim.SAD, "I'd throw you one this minute if my hands would stop shaking. There's a dwarf, Hammerspike Stoutbeard, and his gang. 'Protection', they call it. They'll smash the kiln if I don't pay.")
                npc("He holds court in the west of the Dwarven Mine. If someone made him leave me be, I'd show you how to make all the lids you like.")
                options(
                    DialogueOption("ok", "Ok, I'll deal with Hammerspike!", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "I don't argue with gangsters.")
                )
                label("no")
                npc("No. Nor do I. That's the trouble.")
                label("ok")
                npc(ChatAnim.HAPPY, "Oh, thank you! Be careful, he's never alone.")
                advance(F.SEE_HAMMERSPIKE)
            }
            "tassie_waiting" -> {
                npc(ChatAnim.SAD, "Has Hammerspike called off his gang? I jump every time the door opens.")
            }
            "tassie_return" -> {
                player("Hammerspike won't trouble you again.")
                npc(ChatAnim.HAPPY, "Truly? Oh, I could kiss you. I won't, there's slip on my hands. Now: pot lids.")
                npc("Soft clay on the wheel, same as a pot, but flat with a lip. Fire it in the oven, then press it onto any ordinary pot and it's airtight. Use my wheel and oven, go on.")
                advance(F.MAKE_POT)
            }
            "tassie_idle" -> {
                npc(ChatAnim.FRIENDLY, "Mind the wet pots, love.")
            }

            // ---- Hammerspike Stoutbeard
            "hammerspike_start" -> {
                npc(ChatAnim.OLD_ANGRY1, "You're standing in Hammerspike Stoutbeard's cavern. Make it quick.")
                player(ChatAnim.ANGRY, "Leave Tassie Slipcast alone.")
                npc(ChatAnim.OLD_NORMAL, "The potter? She's business. Nothing personal.")
                options(
                    DialogueOption("gangster", "Have you always been a gangster?", expression = ChatAnim.ASKING),
                    DialogueOption("leave", "I'll be going.")
                )
                label("leave")
                npc(ChatAnim.OLD_NORMAL, "Wise.")
                label("gangster")
                npc(ChatAnim.OLD_SAD, "...No. Since you ask. When I was a beardling I wanted to be a druid. Trees. Herbs. Standing in circles. But who ever heard of a dwarf druid? So: this.")
                npc(ChatAnim.OLD_NORMAL, "Get me taken on as a druid's initiate and I'd give all this up tomorrow. The potter too.")
                options(
                    DialogueOption("ok", "Ok, another favour...I think I can manage that.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "A dwarf druid? No chance.")
                )
                label("no")
                npc(ChatAnim.OLD_ANGRY1, "That's what they all say. Get out.")
                label("ok")
                npc(ChatAnim.OLD_NORMAL, "You'd do that? Sanfew in Taverley is the one who takes initiates. Don't tell the lads.")
                advance(F.SEE_SANFEW)
            }
            "hammerspike_waiting" -> {
                npc(ChatAnim.OLD_NORMAL, "Well? Will the druids have me?")
                player(ChatAnim.HALF_GUILTY, "I'm still arranging it.")
            }
            "hammerspike_return" -> {
                player("Sanfew will take you on as an initiate.")
                npc(ChatAnim.OLD_SNEAKY, "He will? ...All that chanting. And sandals. And no ale, I shouldn't wonder.")
                npc(ChatAnim.OLD_ANGRY1, "No. I've thought again. I like it here. I like the money. And I don't like people who know I wanted to be a druid. Get 'im, lads!")
                exec { player, npc -> L.startGang(player, npc) }
            }
            "hammerspike_fight" -> {
                npc(ChatAnim.OLD_ANGRY1, "What are you lot waiting for? Get 'im!")
                exec { player, npc -> L.gangAttack(player, npc) }
            }
            "hammerspike_beaten" -> {
                npc(ChatAnim.OLD_DISTRESSED, "Stop! Stop. That's three of my best lads. All right, you've made your point.")
                player(ChatAnim.ANGRY, "Tassie Slipcast. You leave her alone.")
                npc(ChatAnim.OLD_ANGRY1, "The potter's off the books. My word on it. Now go away before the others get ideas.")
                advance(F.RETURN_TASSIE)
            }
            "hammerspike_idle" -> {
                npc(ChatAnim.OLD_ANGRY1, "Nothing to see here. Move along.")
            }
            "gang" -> {
                npc(ChatAnim.OLD_ANGRY1, "You talking to me? Talk to the boss.")
            }

            // ---- Sanfew
            "sanfew_start" -> {
                gate("Are you taking any new initiates?")
                npc(ChatAnim.ASKING, "We always welcome those who feel the balance, young 'un. Who did you have in mind?")
                options(
                    DialogueOption("dwarf", "A dwarf I know wants to become an initiate."),
                    DialogueOption("dwarf", "Do you accept dwarves?", expression = ChatAnim.ASKING)
                )
                label("dwarf")
                npc(ChatAnim.THINKING, "A dwarf? Hm. Guthix made the dwarves too. I could take him, but I'm stretched thin. Two small things would free my time.")
                npc("Captain Bleemadge, the glider pilot on White Wolf Mountain, is owed a cup of my Guthix rest tea. And I need him to fly me to the Feldip Hills for a herb that grows nowhere else. Take him the tea and arrange the flight.")
                options(
                    DialogueOption("deal", "Yep, it's a deal.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "That's two favours.", expression = ChatAnim.ANNOYED)
                )
                label("no")
                npc(ChatAnim.ANNOYED, "So it is. Counting is the first step to balance.")
                label("deal")
                npc("Guthix rest: pour a bowl of hot water into an empty cup, then steep two guam leaves, a marrentill and a harralander in it. Only those, mind, or you'll ruin it.")
                advance(F.MAKE_TEA)
            }
            "sanfew_waiting" -> {
                gate("Are you taking any new initiates?")
                npc("When Captain Bleemadge has his tea and has agreed to fly me to the Feldip Hills, young 'un. Hot water in a cup, two guams, a marrentill and a harralander.")
            }
            "sanfew_return" -> {
                gate("Captain Bleemadge will fly you to the Feldip Hills.")
                npc("Then I shall pack my sickle. And your dwarf is welcome: send him to the circle and we'll see what Guthix makes of him.")
                advance(F.RETURN_HAMMERSPIKE)
            }

            // ---- Captain Bleemadge
            "bleemadge_tea" -> {
                gate("I have a special tea here for you from Sanfew!")
                npc(ChatAnim.OLD_NORMAL, "Guthix rest! I've been waiting weeks. Hand it over, hand it over.")
                exec { player, _ ->
                    val tea = L.GUTHIX_REST.firstOrNull { inInventory(player, it) }
                    if (tea != null && removeItem(player, Item(tea))) {
                        addItemOrDrop(player, L.EMPTY_CUP, 1)
                        F.setStage(player, F.ASK_TEA)
                    }
                }
                line("The captain drains the cup in one long gulp.")
            }
            "bleemadge_no_tea" -> {
                gate("I have a special tea here for you from Sanfew!")
                npc(ChatAnim.OLD_SAD, "Then where is it? I see no tea. Guthix rest, in a cup, and not ruined.")
            }
            "bleemadge_ask" -> {
                gate("How was that tea?")
                npc(ChatAnim.OLD_HAPPY, "Lovely. I feel I could fly to the moon. What was it you wanted?")
                player("Sanfew needs flying to the Feldip Hills.")
                npc(ChatAnim.OLD_NORMAL, "Feldip? Long haul, rough landing. I'd need T.R.A.S.H. for that: Tightly Rolled And Securely Held rope, to lash the cargo. Arhein in Catherby is the only one who ships it.")
                options(
                    DialogueOption("ok", "Ok, I'll go and get you some T.R.A.S.H.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "You want me to fetch rubbish?", expression = ChatAnim.ASKING)
                )
                label("no")
                npc(ChatAnim.OLD_SAD, "T.R.A.S.H., not trash. No T.R.A.S.H., no flight.")
                label("ok")
                npc(ChatAnim.OLD_HAPPY, "Good lad. Arhein, on the dock at Catherby.")
                advance(F.SEE_ARHEIN)
            }
            "bleemadge_waiting" -> {
                gate("About that flight for Sanfew...")
                npc(ChatAnim.OLD_SAD, "No T.R.A.S.H., no flight. Arhein in Catherby.")
            }
            "bleemadge_return" -> {
                gate("Arhein is sending your T.R.A.S.H.")
                npc(ChatAnim.OLD_HAPPY, "It came up on the last cart! Finest rope I ever rolled. Tell the old druid I'll fly him to the Feldip Hills whenever he likes.")
                advance(F.RETURN_SANFEW)
            }

            // ---- Arhein
            "arhein_start" -> {
                gate("I need to talk T.R.A.S.H. to you.")
                npc("T.R.A.S.H.? For Bleemadge, I'll bet. I've a coil in the hold. But I'm not sending a cart up White Wolf Mountain without knowing the weather. Lost two carts to hail last year.")
                npc("There's a seer in Seers' Village, Phantuwti Fanstuwi Farsight, who does forecasts. Get me a weather report and the rope goes up the same day.")
                options(
                    DialogueOption("ok", "Yes, Ok, I'll do it!", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "It's only a bit of rope!", expression = ChatAnim.ANNOYED)
                )
                label("no")
                npc("And it's only a bit of hail, until it's your cart.")
                label("ok")
                npc("South-west house in Seers' Village. You can't miss him, he never goes out.")
                advance(F.SEE_PHANTUWTI)
            }
            "arhein_waiting" -> {
                gate("I need to talk T.R.A.S.H. to you.")
                npc(ChatAnim.ANNOYED, "Weather report first. Phantuwti, in Seers' Village.")
            }
            "arhein_return" -> {
                gate("I have your weather report.")
                npc("'Fine and dry, light winds from the west.' That'll do. The T.R.A.S.H. goes up the mountain this afternoon.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.WEATHER_REPORT))) F.setStage(player, F.RETURN_BLEEMADGE)
                }
            }

            // ---- Phantuwti Fanstuwi Farsight
            "phantuwti_start" -> {
                gate("Hi, can you give me a weather forecast?")
                npc(ChatAnim.SAD, "Weather? I can't see the weather. I can't see anything but her. A girl, in stone. Cold. Dark. Goblins.")
                npc(ChatAnim.SAD, "Petra Fiyed, a young seer of this village, has been missing for days, and every time I open my inner eye there she is, and nothing else.")
                options(
                    DialogueOption("help", "What can I do to help?", expression = ChatAnim.ASKING),
                    DialogueOption("no", "I'll try another seer.")
                )
                label("no")
                npc("They all see the same.")
                label("help")
                npc(ChatAnim.ASKING, "Find her. I see a cave of goblins, south-east of the Fishing Guild, and a wall in its far north-east corner. She is in the wall. Will you look?")
                options(
                    DialogueOption("ok", "Yes, Ok, I'll do it.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no2", "In the wall? No thanks.")
                )
                label("no2")
                npc("Then there will be no forecast.")
                label("ok")
                npc("Thank you. Search the rock carefully.")
                advance(F.SEARCH_SCULPTURE)
            }
            "phantuwti_waiting" -> {
                gate("Hi, can you give me a weather forecast?")
                npc(ChatAnim.ANNOYED, "Not while Petra is in the rock. The goblin cave south-east of the Fishing Guild, the north-east corner.")
            }
            "phantuwti_freed" -> {
                gate("Petra is free.")
                npc(ChatAnim.HAPPY, "I felt it! The stone lifted from my mind like a hat. Now, your forecast... oh.")
                npc("I read the winds from the weathervane on the roof, and it hasn't turned in a month. It must be mended. The ladder in here, then the ladder at the east end of the upper floor, takes you to the roof.")
                advance(F.SEARCH_VANE)
            }
            "phantuwti_vane" -> {
                gate("About the weathervane...")
                exec { player, _ -> if (F.stage(player) == F.MEND_VANE && L.missingVaneParts(player).isNotEmpty()) loadLabel(player, "lost") }
                npc("It's on the roof. Up the ladder, along the upper floor, up again. Take a hammer.")
                label("lost")
                npc("You've lost a part of it? I keep spares, but brass isn't free: 335 coins a piece.")
                exec { player, _ ->
                    for (part in L.missingVaneParts(player)) {
                        if (!removeItem(player, Item(995, 335))) { sendMessage(player, "You need 335 coins for each missing part."); break }
                        addItemOrDrop(player, part, 1)
                    }
                }
            }
            "phantuwti_fixed" -> {
                gate("I've fixed the weather vane!")
                npc("So you have, I can hear it creaking round. Let me see... west, veering south-west... there. A weather report, signed and sealed.")
                give(F.RETURN_ARHEIN, L.WEATHER_REPORT)
            }
            "phantuwti_report_again" -> {
                gate("I've lost the weather report.")
                npc("The weather hasn't changed. Here's another copy.")
                exec { player, _ -> addItemOrDrop(player, L.WEATHER_REPORT, 1) }
            }

            // ---- Wizard Cromperty
            "cromperty_start" -> {
                gate("I need to talk to you about a girl stuck in some rock!")
                npc(ChatAnim.THINKING, "Stuck in rock? With my name beside her? Ah. That will be the delivery to Seers' Village. I did wonder where the petrification sample went.")
                npc("An Animate Rock scroll will loosen her. I can write one, but the ink wants iron oxide and I've none. Tindel Marchant at Port Khazard deals in it.")
                options(
                    DialogueOption("ok", "Oh! Ok, one more 'small favour' isn't going to kill me...I hope!", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "You did this. You fetch it.", expression = ChatAnim.ANNOYED)
                )
                label("no")
                npc(ChatAnim.THINKING, "I would, but I'm in the middle of an experiment. It's been in the middle for six years.")
                label("ok")
                npc(ChatAnim.FRIENDLY, "That's the spirit. Iron oxide, from Tindel Marchant, on the dock at Port Khazard.")
                advance(F.SEE_TINDEL)
            }
            "cromperty_waiting" -> {
                gate("I need to talk to you about a girl stuck in some rock!")
                npc("Iron oxide, from Tindel Marchant at Port Khazard. No oxide, no ink, no scroll.")
            }
            "cromperty_return" -> {
                gate("I have the iron oxide.")
                npc(ChatAnim.HAPPY, "Splendid, a lovely rusty red. One moment... there. An Animate Rock scroll. Stand close to the girl and read it. The rock may object: rock usually does.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.IRON_OXIDE))) {
                        addItemOrDrop(player, L.SCROLL, 1)
                        F.setStage(player, F.FREE_PETRA)
                    }
                }
            }
            "cromperty_scroll_again" -> {
                gate("I've lost the animate rock scroll.")
                resell(L.SCROLL, 100, "I had enough ink for a second. 100 coins for the parchment.", "Read it close to the rock, and stand ready.")
            }

            // ---- Tindel Marchant
            "tindel_start" -> {
                npc(ChatAnim.ASKING, "Tindel Marchant, weapons and armour gilded. Rusty swords identified. What can I do for you?")
                options(
                    DialogueOption("oxide", "Wizard Cromperty sent me to get some iron oxide."),
                    DialogueOption("bye", "Nothing, thanks.")
                )
                label("bye")
                npc(ChatAnim.FRIENDLY, "Mind the edge of the dock.")
                label("oxide")
                npc("Rust? I scrape it off swords all day, I've a barrel of it. You can have a pot, for a favour. I sleep on this dock on the stodgiest mattress in Kandarin.")
                npc("The ogre Rantz in the Feldip Hills hunts chompy birds. Softest feathers there are. Get my mattress stuffed with them and the iron oxide is yours.")
                options(
                    DialogueOption("ok", "Okay, I'll do it!", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "I'm not carrying a mattress to an ogre.")
                )
                label("no")
                npc(ChatAnim.ANNOYED, "Then I'm not parting with my rust.")
                label("ok")
                npc("Here it is. Mind your back, it weighs like wet sand.")
                give(F.SEE_RANTZ, L.STODGY_MATTRESS)
            }
            "tindel_waiting" -> {
                npc(ChatAnim.ASKING, "Is my mattress stuffed yet?")
                options(
                    DialogueOption("notyet", "Ask about iron oxide.", skipPlayer = true),
                    DialogueOption("lost", "I've lost your mattress.", optionIf = { player, _ -> !inInventory(player, L.STODGY_MATTRESS) && !inInventory(player, L.COMFY_MATTRESS) })
                )
                label("notyet")
                npc("A comfy mattress first, then the iron oxide. Rantz, in the Feldip Hills.")
                label("lost")
                resell(L.STODGY_MATTRESS, 100, "Lost it! I've one other, just as stodgy. 100 coins.", "Don't lose this one.")
            }
            "tindel_return" -> {
                npc("Is that my mattress? It looks... plump.")
                options(
                    DialogueOption("give", "Ask about iron oxide.", skipPlayer = true),
                    DialogueOption("bye", "Not yet.")
                )
                label("bye")
                npc(ChatAnim.ANNOYED, "Don't tease a tired man.")
                label("give")
                exec { player, _ -> if (!inInventory(player, L.COMFY_MATTRESS)) loadLabel(player, "none") }
                npc("Oh, feel that. Like sleeping on a cloud that's had a good dinner. A pot of iron oxide, as agreed.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.COMFY_MATTRESS))) {
                        addItemOrDrop(player, L.IRON_OXIDE, 1)
                        F.setStage(player, F.RETURN_CROMPERTY)
                    }
                }
                label("none")
                npc("You haven't got it with you. A comfy mattress, then the oxide.")
            }
            "tindel_oxide_again" -> {
                player(ChatAnim.HALF_GUILTY, "I've lost the iron oxide.")
                resell(L.IRON_OXIDE, 200, "There's more rust where that came from, but the pot costs me. 200 coins.", "Straight to your wizard with it.")
            }
            "tindel_idle" -> {
                npc("Tindel Marchant, weapons and armour gilded, antiques restored. Got a rusty sword or scimitar? For 100 coins I'll clean it up and we'll see what's underneath. Might be bronze. Might be rune. Might be nothing but rust.")
                npc("Just give me the sword when you're ready. I mend battered old armour too, the same as any smith.")
            }

            // ---- Rantz
            "rantz_start" -> {
                gate("I need to talk to you about a mattress.")
                npc(ChatAnim.OLD_SAD, "Matt-ress? Dis fing? Rantz stuff it wiv chompy fevvers, easy. But Rantz got no fevvers!")
                npc(ChatAnim.OLD_SAD, "Der is small flappy man wiv big noisy bird-fing, over der where sun goes down. Bang bang crash all day. Scare all da chompies away. No chompy, no fevvers.")
                options(
                    DialogueOption("ok", "Ok, I'll see what I can do.", expression = ChatAnim.ROLLING_EYES),
                    DialogueOption("no", "Not my problem.", expression = ChatAnim.ANNOYED)
                )
                label("no")
                npc(ChatAnim.OLD_SAD, "Den matt-ress stay lumpy.")
                label("ok")
                npc(ChatAnim.OLD_HAPPY, "You make small man quiet, Rantz get chompy, you get fevvers. Is good!")
                advance(F.SEE_GNORMADIUM)
            }
            "rantz_waiting" -> {
                gate("I need to talk to you about a mattress.")
                npc(ChatAnim.OLD_SAD, "Small flappy man still go bang bang. No chompy, no fevvers. He over der, where sun goes down.")
            }
            "rantz_return" -> {
                gate("The gnome will be quiet now.")
                exec { player, _ -> if (!inInventory(player, L.STODGY_MATTRESS)) loadLabel(player, "none") }
                npc(ChatAnim.OLD_HAPPY, "Is quiet! Chompies come back! Rantz shoot lots already. Gimme matt-ress... stuff, stuff, stuff... der. Is fat like baby ogre.")
                exec { player, _ ->
                    if (removeItem(player, Item(L.STODGY_MATTRESS))) {
                        addItemOrDrop(player, L.COMFY_MATTRESS, 1)
                        F.setStage(player, F.RETURN_TINDEL)
                    }
                }
                label("none")
                npc(ChatAnim.OLD_SAD, "Where matt-ress? Rantz can't stuff no matt-ress. Dock man got more.")
            }
            "rantz_again" -> {
                gate("I've lost the comfy mattress.")
                exec { player, _ -> if (!inInventory(player, L.STODGY_MATTRESS)) loadLabel(player, "none") }
                npc(ChatAnim.OLD_SAD, "You silly creature. Gimme... stuff, stuff... der.")
                exec { player, _ -> if (removeItem(player, Item(L.STODGY_MATTRESS))) addItemOrDrop(player, L.COMFY_MATTRESS, 1) }
                label("none")
                npc(ChatAnim.OLD_NORMAL, "Bring Rantz nudda lumpy matt-ress from dock man, Rantz stuff it.")
            }

            // ---- Gnormadium Avlafrim
            "gnormadium_start" -> {
                npc(ChatAnim.OLD_NORMAL, "Mind the runway! Gnormadium Avlafrim, Gnome Air, Feldip Hills landing strip. Opening soon. Soonish.")
                options(
                    DialogueOption("help", "Rantz said I should help you finish this project."),
                    DialogueOption("bye", "I'll stay off the runway.")
                )
                label("bye")
                npc(ChatAnim.OLD_NORMAL, "Much obliged.")
                label("help")
                npc(ChatAnim.OLD_NORMAL, "The ogre? Is the noise bothering him? It's the testing: I can't open until the landing lights work, and not one of them does.")
                npc(ChatAnim.OLD_NORMAL, "Each light has a gem in it and they were fitted uncut, would you believe. They want taking out, cutting and putting back. Eight of them. My fingers are too short for the housings.")
                options(
                    DialogueOption("ok", "Yes, I'll take a look at them."),
                    DialogueOption("no", "That sounds like a favour.", expression = ChatAnim.ANNOYED)
                )
                label("no")
                npc(ChatAnim.OLD_NORMAL, "It does rather, doesn't it?")
                label("ok")
                npc(ChatAnim.OLD_HAPPY, "Marvellous! Search a light for its gem, cut it, put it back. If you crush one I can sell you a spare for 500 coins.")
                advance(F.FIX_LIGHTS)
            }
            "gnormadium_lights" -> {
                npc(ChatAnim.OLD_NORMAL, "How are my landing lights?")
                options(
                    DialogueOption("working", "I'm working on them."),
                    DialogueOption("jade", "I need a spare uncut jade. (500 coins)"),
                    DialogueOption("topaz", "I need a spare uncut red topaz. (500 coins)"),
                    DialogueOption("opal", "I need a spare uncut opal. (500 coins)"),
                    DialogueOption("sapphire", "I need a spare uncut sapphire. (500 coins)")
                )
                label("working")
                npc(ChatAnim.OLD_NORMAL, "Jade at the east end, then red topaz, opal and sapphire, both rows.")
                label("jade")
                exec { player, _ -> L.buySpare(player, L.UNCUT_JADE) }
                label("topaz")
                exec { player, _ -> L.buySpare(player, L.UNCUT_TOPAZ) }
                label("opal")
                exec { player, _ -> L.buySpare(player, L.UNCUT_OPAL) }
                label("sapphire")
                exec { player, _ -> L.buySpare(player, L.UNCUT_SAPPHIRE) }
            }
            "gnormadium_fixed" -> {
                player(ChatAnim.HAPPY, "I've fixed all the lights!")
                npc(ChatAnim.OLD_HAPPY, "Look at them twinkle! That's the testing done. No more banging, tell the ogre. Gnome Air thanks you.")
                player(ChatAnim.SUSPICIOUS, "And now I suppose you want a favour.")
                npc(ChatAnim.OLD_LAUGH1, "A favour? No, no. I've everything I need.")
                player(ChatAnim.SUSPICIOUS, "...Really? Nothing at all?")
                npc(ChatAnim.OLD_LAUGH1, "Not a thing. Are you quite well?")
                advance(F.RETURN_RANTZ)
            }
            "gnormadium_glider" -> {
                npc(ChatAnim.OLD_HAPPY, "Welcome to Gnome Air, Feldip Hills. Would you like a flight?")
                options(
                    DialogueOption("fly", "Yes, please."),
                    DialogueOption("bye", "No, thank you.")
                )
                label("bye")
                npc(ChatAnim.OLD_NORMAL, "Mind the runway on your way out.")
                label("fly")
                exec { player, npc -> L.openGlider(player, npc) }
            }
            "gnormadium_idle" -> {
                npc(ChatAnim.OLD_SAD, "Mind the runway! We're not open yet.")
            }

            // ---- Petra Fiyed
            "petra" -> {
                npc(ChatAnim.HAPPY, "I can move! Oh, my neck. How long was I in there?")
                player("Days. Phantuwti has seen nothing but you in a wall.")
                npc("I opened a parcel meant for someone else. There was a flash, and then I was the wall. Thank you. I'm going straight home to Seers' Village and I am never opening anyone's post again.")
                exec { player, npc ->
                    removeItem(player, Item(L.SCROLL))
                    F.setStage(player, F.PETRA_FREED)
                    L.dismiss(npc)
                }
            }
            "petra_idle" -> {
                npc("I'm going home. Thank you again.")
            }
        }
    }
}
