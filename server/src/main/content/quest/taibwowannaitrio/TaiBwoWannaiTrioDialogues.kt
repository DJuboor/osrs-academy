package content.quest.taibwowannaitrio

import content.data.Quests
import content.quest.taibwowannaitrio.TaiBwoWannaiTrio.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction

/*
 * Dialogues of Tai Bwo Wannai Trio: Timfraku, his sons in the jungle and in the village, and Lubufu. Lines are the
 * 2004 script's, word for word. A dialogue opened by using an item on someone starts at the label that item names.
 */

private fun Player.has(id: Int) = inInventory(this, id)

/** Timfraku, Chief of Tai Bwo Wannai: the start, and the end. */
class TimfrakuDialogue : DialogueLabeller() {
    private fun spoke(player: Player) {
        when (Q.stage(player)) {
            0 -> Q.setStage(player, Q.SPOKEN_TIMFRAKU)
            Q.SPOKEN_TIMFRAKU -> if (isQuestComplete(player, Quests.JUNGLE_POTION)) Q.setStage(player, Q.ASKED_FOR_HELP)
        }
    }
    private fun title(full: Boolean = false) = player?.let { if (full) Q.fullTitle(it) else Q.title(it) } ?: "adventurer"

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Q.stage(player)) {
                0 -> "first"
                Q.SPOKEN_TIMFRAKU -> "trufitus"
                Q.ASKED_FOR_HELP -> "ready"
                Q.STARTED -> "welcome"
                Q.ALL_BROTHERS -> "returned"
                Q.GOLD_REWARD -> "finish"
                else -> if (Q.tinsay(player) != Q.TINSAY_REWARDED || Q.tiadeche(player) != Q.TIADECHE_REWARDED ||
                    Q.tamayu(player) != Q.TAMAYU_REWARDED) "see_sons" else "after"
            })
        }

        label("first")
            npc(ChatAnim.ANGRY, "I am the Chief of Tai Bwo Wannai Village! Who dares set foot in my hut?")
            options(
                DialogueOption("rove", "I am a roving adventurer."),
                DialogueOption("travel", "I am a travelling explorer."),
                DialogueOption("wander", "I am a wandering wayfarer."),
                DialogueOption("nobody", "Who me? Oh I'm just a nobody.")
            )
        label("rove")
            exec { player, _ -> setAttribute(player, Q.ATTR_TITLE, 0) }
            npc("Well then adventurer, you would do better to rove elsewhere.")
            goto("unstarted")
        label("travel")
            exec { player, _ -> setAttribute(player, Q.ATTR_TITLE, 1) }
            npc("Well then explorer, you would do better to travel elsewhere.")
            goto("unstarted")
        label("wander")
            exec { player, _ -> setAttribute(player, Q.ATTR_TITLE, 2) }
            npc("Well then wayfarer, you would do better to wander elsewhere.")
            goto("unstarted")
        label("nobody")
            exec { player, _ -> setAttribute(player, Q.ATTR_TITLE, 3) }
            npc("Well then NoBody, you would do better to go elsewhere.")
            goto("unstarted")

        label("unstarted")
            options(
                DialogueOption("why", "Why should I leave?", expression = ChatAnim.HAPPY),
                DialogueOption("going", "Right, I'm going then."),
                DialogueOption("trufitus", "Trufitus sent me.", skipPlayer = true) { player, _ -> isQuestComplete(player, Quests.JUNGLE_POTION) },
                DialogueOption("village", "Ask about Village.", skipPlayer = true) { player, _ -> isQuestComplete(player, Quests.JUNGLE_POTION) }
            )
        label("why")
            exec { player, _ -> spoke(player) }
            npc("This place has been cursed. Our people have angered the gods and have fled the village.")
            options(
                DialogueOption("begone_questions", "Where is this place?", expression = ChatAnim.ASKING),
                DialogueOption("begone_questions", "Who are the gods?", expression = ChatAnim.ASKING),
                DialogueOption("begone_questions", "Where have your people fled to?", expression = ChatAnim.ASKING)
            )
        label("begone_questions")
            npc(ChatAnim.ANGRY, "You ask too many questions. Now begone!")
        label("going")
            exec { player, _ -> spoke(player) }

        label("trufitus")
            exec { player, _ -> if (!isQuestComplete(player, Quests.JUNGLE_POTION)) loadLabel(player, "again") else spoke(player) }
            player(ChatAnim.HAPPY, "Trufitus sent me.")
            npc("Trufitus Shakaya? What news does he send?")
            player(ChatAnim.HAPPY, "Trufitus has communed with the gods. Your village was never cursed and your people are free to return.")
            npc("Bwana, do you speak the truth?")
            player(ChatAnim.HAPPY, "Yes, I helped Trufitus gather ingredients for a commune potion.")
            npc("Then it must be true.")
            line("Timfraku appears to concentrate very deeply.")
            npc(ChatAnim.HAPPY, "I cannot thank you enough for what you have done so far.")
            options(
                DialogueOption("gratitude", "Your gratitude is all I deserve.", expression = ChatAnim.HAPPY),
                DialogueOption("gold", "Well, some gold would be nice.", expression = ChatAnim.SUSPICIOUS),
                DialogueOption("last_thing", "So far??"),
                DialogueOption("village", "Ask about Village.", skipPlayer = true)
            )
        label("again")
            npc(ChatAnim.ANGRY, "You again! Only a fool would ignore my instructions.")
            options(
                DialogueOption("begone", "Well there's a simple explanation for that..."),
                DialogueOption("begone", "Not so much ignore as disregard..."),
                DialogueOption("begone", "What instructions??")
            )
        label("begone")
            npc(ChatAnim.ANGRY, "I said: begone!")
        label("gratitude", "gold")
            npc("No, Bwana, you deserve much more.")
            goto("last_thing")
        label("last_thing")
            npc("I now ask you to do one last thing for our village.")
            player("And what is that?")
            goto("instructions")
        label("ready")
            npc(ChatAnim.ASKING, "Are you ready to help me?")
            player("What do I have to do?")
            goto("instructions")
        label("instructions")
            npc("I ask you to deliver the good news to my three sons Tamayu, Tinsay & Tiadeche, and then return them to the village.")
            options(
                DialogueOption("start", "Yes", skipPlayer = true),
                DialogueOption("decline", "No", skipPlayer = true),
                title = "Start Tai Bwo Wannai Trio?"
            )
        label("start")
            exec { player, _ -> if (!startQuest(player, Quests.TAI_BWO_WANNAI_TRIO)) { spoke(player); loadLabel(player, "end") } }
            player(ChatAnim.HAPPY, "Ok, I'll do it.")
            npc("Thank you very much. I shall reward you greatly if you succeed.")
            player(ChatAnim.HAPPY, "If I succeed? How hard can it be?")
            npc("We shall see, Bwana.")
        label("decline")
            exec { player, _ -> spoke(player) }
            player("No, I've had quite enough of the jungle already.")
            npc("Very well. Return when you are ready.")

        label("village")
            exec { player, _ -> spoke(player) }
            options(
                DialogueOption("what_do", "What do you do here?"),
                DialogueOption("end", "Ok, thanks.")
            )
        label("what_do")
            npc("It should be clear to anyone that I am the chief of Tai Bwo Wannai. I ensure that things run smoothly in this village.")

        label("welcome")
            npc(ChatAnim.ANGRY, "Welcome back, ${title()}.")
            goto("started")
        label("started")
            options(
                DialogueOption("sons", "Can you tell me more about your sons?"),
                DialogueOption("where", "Where can I find your sons?", expression = ChatAnim.ASKING),
                DialogueOption("need", "Is there something I need?", "Is there anything I need?", ChatAnim.ASKING),
                DialogueOption("end", "I'll be back later."),
                DialogueOption("village", "Ask about Village.", skipPlayer = true)
            )
        label("sons")
            npc("My first son is Tamayu. After him was born Tinsay. And after him was born Tiadeche.")
            goto("son_menu")
        label("son_menu")
            options(
                DialogueOption("tamayu", "Can you tell me more about Tamayu?", expression = ChatAnim.ASKING),
                DialogueOption("tinsay", "Can you tell me more about Tinsay?", expression = ChatAnim.ASKING),
                DialogueOption("tiadeche", "Can you tell me more about Tiadeche?", expression = ChatAnim.ASKING),
                DialogueOption("started", "Return to previous menu", skipPlayer = true)
            )
        label("where")
            npc("On our island of Karamja. They will not have fled far.")
            goto("started")
        label("need")
            npc("Patience, Bwana, patience.")
            npc("And good conversation skills.")
            goto("started")
        label("tamayu")
            npc(ChatAnim.ANGRY, "Tamayu was a natural born hunter. He killed his first monkey at the age of three!")
            goto("son_menu")
        label("tinsay")
            npc(ChatAnim.SUSPICIOUS, "Tinsay was brought up to be a priest. Be careful with him - he has acted strange since the accident.")
            player(ChatAnim.ASKING, "What accident?")
            npc(ChatAnim.SUSPICIOUS, "It involved Jogres. We don't talk about it.")
            goto("son_menu")
        label("tiadeche")
            npc(ChatAnim.SAD, "Tiadeche always wanted to hunt fish. However, he has not had much success.")
            player(ChatAnim.ASKING, "How come?")
            npc("He needs to improve his technique - but he does not heed my advice.")
            goto("son_menu")

        label("returned")
            npc("My sons have returned to the village!")
            npc("${title(true)}, please accept my eternal gratitude!")
            options(
                DialogueOption("nothing", "Oh it was nothing really."),
                DialogueOption("rather_gold", "I'd rather have some gold please."),
                DialogueOption("issues", "You know your sons have serious issues..."),
                DialogueOption("accepted", "Eternal gratitude accepted."),
                DialogueOption("village", "Ask about Village.", skipPlayer = true)
            )
        label("nothing")
            npc("It was? Very well. I still would that you accept my reward.")
            player("Of course.")
            goto("coins")
        label("rather_gold")
            npc("Of course. That is in your nature.")
            goto("coins")
        label("issues")
            npc("Of course. I sometimes wonder if they know they have issues. Anyway, please accept also my reward.")
            goto("coins")
        label("accepted")
            npc("Very good. The spirits of my family will watch over you. And now, I would that you also accept a small token of my appreciation.")
            goto("coins")
        label("coins")
            exec { player, _ ->
                if (Q.stage(player) == Q.ALL_BROTHERS) {
                    Q.setStage(player, Q.GOLD_REWARD)
                    addItemOrDrop(player, Q.COINS, 2000)
                }
            }
            item(Item(Q.COINS, 1000), "Timfraku hands you a big stack of gold coins.")
            goto("finish")
        label("finish")
            exec { player, _ -> if (Q.stage(player) == Q.GOLD_REWARD) finishQuest(player, Quests.TAI_BWO_WANNAI_TRIO) }

        label("see_sons")
            npc("You should go and see my sons in the village. I think they have something for you.")
            options(
                DialogueOption("what_do", "What do you do here?"),
                DialogueOption("end", "Ok, thanks.")
            )
        label("after")
            npc("Ah, ${title()}, welcome back to Tai Bwo Wannai.")
            options(
                DialogueOption("what_do", "What do you do here?"),
                DialogueOption("end", "I'm just passing through.")
            )
        label("end")
    }
}

/** Tamayu in the jungle north of Shilo Village. [entry] names the label an item used on him opens; [used] is that item. */
class TamayuDialogue(private val entry: String? = null, private val used: Int = -1) : DialogueLabeller() {
    private fun <T> st(default: T, f: (Player) -> T): T = player?.let(f) ?: default

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, entry ?: when {
                Q.stage(player) < Q.STARTED -> "busy"
                Q.tamayu(player) == 0 -> "meet"
                Q.tamayu(player) == Q.TAMAYU_INTRO -> "news"
                Q.tamayu(player) < Q.TAMAYU_COMPLETE -> "shaikahan"
                else -> "slain"
            })
        }

        label("busy")
            npc(ChatAnim.ANGRY, arrayOf("Die! Die!!", "Move, lest I slay not the beast but you!", "Get out of my way! Argh! I'm hunting!")[RandomFunction.random(3)])
        label("meet")
            exec { player, _ -> Q.raise(player, Q.ATTR_TAMAYU, Q.TAMAYU_INTRO) }
            player(ChatAnim.ANGRY, "Tamayu, first son of Timfraku!")
            npc("I am.")
            goto("news")
        label("news")
            player("Tamayu, I bring good news. Trufitus has communed with the gods -  your village is once again safe.")
            player("Your father requests that you return to the village.")
            npc(ChatAnim.ANGRY, "Then know this, stranger.")
            exec { player, _ -> Q.raise(player, Q.ATTR_TAMAYU, Q.TAMAYU_SLAY) }
            npc(ChatAnim.ANGRY, "I vow upon the blood of my fallen kin that I shall not set foot in that godforsaken village till I have slain the Shaikahan.")
            player("You could slay it after we return to the village.")
            npc(ChatAnim.ANGRY, "No! Your pitiful whining tires me. Now let me prepare.")

        label("shaikahan")
            options(
                DialogueOption("more", "Tell me more of the Shaikahan."),
                DialogueOption("how_long", "How long have you been hunting the Shaikahan?"),
                DialogueOption("when", "When will you succeed?", expression = ChatAnim.ASKING) { player, _ -> Q.tamayu(player) < Q.TAMAYU_WATCHED },
                DialogueOption("next_hunt", "Take me on your next hunt for the Shaikahan", "Take me on your next hunt for the Shaikahan.") { player, _ -> Q.tamayu(player) >= Q.TAMAYU_WATCHED },
                DialogueOption("for_you", "I could slay the Shaikahan for you.")
            )
        label("more")
            npc(ChatAnim.ANGRY, if (RandomFunction.random(2) == 0)
                "A source of indescribable evil. A beast more foul than your dreams could imagine. It hunts the jungle for anything foolish enough to cross its path."
            else "It stands a full man's length in height. Its fore claws are sharp enough to rip through metal. In its eyes glow the embers of death.")
        label("how_long")
            npc(ChatAnim.ANGRY, "Since before I was born, stranger. It is my destiny.")
        label("for_you")
            npc(ChatAnim.ANGRY, "You offer to kill the beast for me? Stop this nonsense, lest I kill you first. It is I who must avenge the death of my kin.")
        label("when")
            npc(ChatAnim.ANGRY, "When the gods bless me with success. You may join me on my next hunt, but you may not take part.")
            options(
                DialogueOption("lead", "Yes", "Lead the way."),
                DialogueOption("end", "No", "Perhaps later, Tamayu, first son of Timfraku."),
                title = "Follow Tamayu on the next hunt?"
            )
        label("next_hunt")
            npc("Very well, but you must not interfere.")
            goto("lead")

        // The hunt. The 2004 script plays it as a camera cutscene in a copy of the clearing; here it is told.
        label("lead")
            exec { player, _ ->
                Q.raise(player, Q.ATTR_TAMAYU, Q.TAMAYU_WATCHED)
                if (Q.killingHunt(player)) loadLabel(player, "kill")
            }
            line("You follow Tamayu through the jungle and watch from the trees", "as he closes with the Shaikahan. Spear and claw trade blows", "until the beast breaks away and Tamayu leads you back.")
            npc(st("") { when {
                Q.agility(it) < 1 -> "I simply cannot match the Shaikahan's agility!"
                Q.agility(it) < 4 -> "I am beginning to match Shaikahan's agility!"
                else -> "I have matched the Shaikahan in agility! He can no longer avoid my strikes!"
            } })
            npc(ChatAnim.ANGRY, st("") { if (Q.flag(it, Q.ATTR_SPEAR_GOOD)) "I can do enough damage..." else "I cannot do enough damage with this spear..." })
            npc(ChatAnim.ANGRY, st("") {
                val good = Q.flag(it, Q.ATTR_SPEAR_GOOD)
                when {
                    Q.flag(it, Q.ATTR_SPEAR_KP) -> if (good) "... and it does seem extremely sick!" else "... but it does seem extremely sick!"
                    Q.flag(it, Q.ATTR_SPEAR_POISON) -> (if (good) "... and" else "... but") + "  it does seem quite sick! Perhaps another poison would be more effective?"
                    else -> (if (good) "... but" else "... and") + "  it seems to be healing too quickly!"
                }
            })
        label("kill")
            line("You follow Tamayu through the jungle and watch from the trees", "as he closes with the Shaikahan. This time the beast cannot", "slip his spear, and the poison is doing its work.")
            npc(ChatAnim.ANGRY, "The end approaches, Shaikahan!")
            npc(ChatAnim.ANGRY, "Gods! Witness this triumph!")
            exec { player, _ -> Q.raise(player, Q.ATTR_TAMAYU, Q.TAMAYU_COMPLETE) }
            line("Tamayu drives his spear home. The Shaikahan is dead.")
            goto("slain")
        label("slain")
            npc("I did it! I, Tamayu, first son of Timfraku, did slay the Shaikahan!")
            npc("The deaths of my kin have been avenged. You are my witness.")
            player(ChatAnim.ASKING, "Worry not - I am your witness. Shall we return to the village now?")
            npc("Yes. Go on ahead without me. I have further matters to attend to here.")
            npc("I will meet you in the village once you have helped my brothers and spoken to my father.")
            exec { player, _ -> Q.checkBrothers(player) }

        // Items used on him
        label("no_skin")
            npc(ChatAnim.ANGRY, "I'm not going to skin that! In the jungle, we help only those who help us.")
        label("skin")
            npc(ChatAnim.ANGRY, "Let me guess - you want me to skin that monkey. Very well: I shall, since you have assisted me.")
            exec { player, _ -> if (!removeItem(player, used)) loadLabel(player, "end") }
            item(Item(used), if (used == Q.MONKEY_CORPSE) "You hand over the monkey corpse to Tamayu." else "You hand over the stuffed monkey corpse to Tamayu.")
            exec { player, _ ->
                addItemOrDrop(player, Q.MONKEY_SKIN)
                if (used == Q.MONKEY_CORPSE) addItemOrDrop(player, Q.MONKEY_BONES)
                else { addItemOrDrop(player, Q.SEAWEED); addItemOrDrop(player, Q.BONES) }
            }
            item(Item(Q.MONKEY_SKIN), if (used == Q.MONKEY_CORPSE) "Tamayu hands you some monkey skin and bones." else "Tamayu hands you some monkey skin, seaweed and bones.")
        label("no_potion")
            npc("I have no interest in your potions right now. Only slaying the Shaikahan.")
        label("agile_enough")
            npc("Bwana, I feel more than agile enough to slay the Shaikahan.")
        label("potion")
            player(st("") { if (Q.agility(it) < 1) "I've noticed you commenting on the Shaikahan's agility. Try drinking this potion." else "Tamayu, I have brought you more agility potion." })
            exec { player, _ ->
                val doses = TaiBwoWannaiTrioListeners.AGILITY_POTIONS.indexOf(used) + 1
                if (doses < 1 || !removeItem(player, used)) loadLabel(player, "end")
                else setAttribute(player, Q.ATTR_AGILITY, minOf(4, Q.agility(player) + doses))
            }
            item(Item(used), "You hand over the agility potion to Tamayu.")
            npc("Thank you Bwana. Now I must prepare for my next hunt.")
            npc(st("") { if (Q.agility(it) < 4) "I feel much more agile, but I am not sure whether I can match the Shaikahan..." else "I feel agile enough to finally match the Shaikahan!" })
        label("no_weapon")
            npc("I have no interest in your weapons right now. Only slaying the Shaikahan.")
        label("spear")
            exec { player, _ ->
                val name = getItemName(used).lowercase()
                if (!removeItem(player, used)) loadLabel(player, "end")
                else {
                    // A bronze spear is never good enough, whatever is on it
                    val bronze = name.startsWith("bronze")
                    setAttribute(player, Q.ATTR_SPEAR_GOOD, !bronze)
                    setAttribute(player, Q.ATTR_SPEAR_KP, name.contains("(kp)"))
                    setAttribute(player, Q.ATTR_SPEAR_POISON, name.contains("(p") || (!bronze && name.contains("(kp)")))
                }
            }
            player("Tamayu, try using this weapon.")
            item(Item(used), "You hand the spear to Tamayu.")
            npc("Thank you Bwana. Now I must prepare for my next hunt.")
        label("no_need")
            npc("I have no need for that now.")
        label("end")
    }
}

/** Tamayu at his spear stall in the village: his reward, then his shop. */
class TamayuVillageDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                Q.tamayu(player) >= Q.TAMAYU_REWARDED -> "shop"
                Q.stage(player) >= Q.COMPLETE -> "reward"
                else -> "busy"
            })
        }
        label("busy")
            npc(ChatAnim.ANGRY, "Move, lest I slay not the beast but you!")
        label("reward")
            npc("Welcome back to Tai Bwo Wannai, stranger.")
            player("I no longer feel a stranger here.")
            npc("And neither do we, thanks to you. My father has requested I give you something of value.")
            npc("I have not much of worth to give, apart from my fighting technique.")
            line("Tamayu trains you in fighting technique.")
            player("Thanks.")
            npc("This is the one thing I can give. My family have honoured me with this spear. But the honour is truly yours.")
            exec { player, _ ->
                if (Q.tamayu(player) < Q.TAMAYU_REWARDED) {
                    setAttribute(player, Q.ATTR_TAMAYU, Q.TAMAYU_REWARDED)
                    rewardXP(player, Skills.ATTACK, 2500.0)
                    rewardXP(player, Skills.STRENGTH, 2500.0)
                    addItemOrDrop(player, Q.RUNE_SPEAR_KP)
                }
            }
            item(Item(Q.RUNE_SPEAR_KP), "Tamayu hands you some kind of spear.")
            npc("Take care, Bwana.")
        label("shop")
            player("Hello, Tamayu, first son of Timfraku.")
            npc(ChatAnim.ASKING, "Stranger, why you have returned?")
            player("I'm just passing through.")
            npc(ChatAnim.ASKING, "Using your new found poison I have been creating spears. Would you like to buy some?")
            options(DialogueOption("open", "Yes."), DialogueOption("no", "No."))
        label("open")
            exec { player, _ -> openNpcShop(player, Q.TAMAYU_VILLAGE) }
        label("no")
            npc("As you wish, stranger.")
    }
}

/** Tiadeche on the east coast, fishing for karambwan with a net. */
class TiadecheDialogue(private val entry: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val tiadeche = Q.tiadeche(player)
            loadLabel(player, entry ?: when {
                Q.stage(player) < Q.STARTED -> "busy"
                tiadeche == 0 -> "meet"
                tiadeche == Q.TIADECHE_INTRO -> "news"
                tiadeche == Q.TIADECHE_WANTS_KARAMBWAN -> "ops"
                tiadeche == Q.TIADECHE_CAUGHT -> "can_we_return"
                tiadeche < Q.TIADECHE_COMPLETE -> "manual"
                else -> "complete"
            })
        }

        label("busy")
            npc(arrayOf("Just leave a depressed fish hunter alone...", "I'll never be able to catch a Karambwan...", "Go away! Can't you see I'm concentrating?")[RandomFunction.random(3)])
        label("meet")
            exec { player, _ -> Q.raise(player, Q.ATTR_TIADECHE, Q.TIADECHE_INTRO) }
            player(ChatAnim.ASKING, "Are you Tiadeche?")
            npc("I am.")
            goto("news")
        label("news")
            player("Tiadeche, I bring good news. Trufitus has communed with the gods -  your village is once again safe.")
            player("Your father requests that you return to the village.")
            exec { player, _ -> Q.raise(player, Q.ATTR_TIADECHE, Q.TIADECHE_WANTS_KARAMBWAN) }
            npc("I will return only when I have caught a Karambwan.")
            goto("ops")
        label("ops")
            options(
                DialogueOption("what_is", "What is a Karambwan?", expression = ChatAnim.ASKING),
                DialogueOption("when", "When will you be finished?", expression = ChatAnim.ASKING),
                DialogueOption("help", "Is there anything I can do to help?", expression = ChatAnim.ASKING),
                DialogueOption("how", "How are you fishing for the Karambwan?", expression = ChatAnim.ASKING)
            )
        label("what_is")
            npc("You don't know? The Karambwan is a species of octopus native to these waters.")
            npc("They have a monopoly on its sale in the pirate town of Brimhaven.")
        label("when")
            npc("At this rate, it could take forever.")
            player("We don't have forever.")
            npc("Sometimes, oblivion is all I crave...")
        label("help")
            npc("I just don't know. You can try.")
            player(ChatAnim.ASKING, "What would you have me do?")
            npc("Something ... helpful?")
        label("how")
            npc("I'm trying to catch them with a net as they swim by.")
            player(ChatAnim.ASKING, "And ... ?")
            npc("They keep fighting loose of the twining.")

        // Items used on him while he is still trying to catch one
        label("refuse_karambwan")
            npc(ChatAnim.ANGRY, "I refuse to take your offerings. I must catch this Karambwan myself.")
        label("karambwanji")
            player("I've been told that the Karambwan feed only on the Karambwanji. This will make good bait.")
            exec { player, _ -> if (!removeItem(player, Q.RAW_KARAMBWANJI)) loadLabel(player, "end") }
            item(Item(Q.RAW_KARAMBWANJI), "You hand over a raw Karambwanji to Tiadeche.")
            npc(ChatAnim.ASKING, "The Holy Friend? Bwana, it is sacrilege to feed these fish to Karambwan!")
            player("Just try it.")
            line("Tiadeche hesitates, then loads the Karambwanji in his net.")
            npc(ChatAnim.ANGRY, "This attracts many more Karambwan, but they still break free of the net.")
        label("empty_vessel")
            player("Tiadeche, instead of using your net, try using this vessel.")
            item(Item(Q.VESSEL), "You hand over the Karambwan vessel to Tiadeche.")
            npc(ChatAnim.ASKING, "What is it?")
            player("It has been specially constructed to catch Karambwan. Once they enter it, they cannot return..")
            npc("As you say, Bwana.")
            line("Tiadeche attempts to use the Karambwan vessel.")
            npc(ChatAnim.ANGRY, "This vessel is useless! The Karambwan are not even interested in entering it!")
        label("loaded_vessel")
            player("Tiadeche, instead of using your net, try using this vessel.")
            exec { player, _ ->
                if (Q.tiadeche(player) != Q.TIADECHE_WANTS_KARAMBWAN || !removeItem(player, Q.LOADED_VESSEL)) loadLabel(player, "end")
                else Q.raise(player, Q.ATTR_TIADECHE, Q.TIADECHE_CAUGHT)
            }
            item(Item(Q.LOADED_VESSEL), "You hand over the Karambwan vessel to Tiadeche.")
            npc(ChatAnim.ASKING, "What is it?")
            player("It has been specially constructed to catch Karambwan. Once they enter it, they cannot return..")
            player("Also, it has been loaded with Karambwanji. The Karambwan will not be able to resist this bait.")
            npc("As you say, Bwana.")
            line("Tiadeche attempts to use the Karambwan vessel.")
            npc(ChatAnim.HAPPY, "Bwana! I cannot believe my eyes!")
            npc(ChatAnim.HAPPY, "I, Tiadeche, who would never amount to anything, have managed to trap a Karambwan!")
            npc(ChatAnim.HAPPY, "Let me offer to you my first catch as a sign of gratitude.")
            options(
                DialogueOption("accept", "Yes", skipPlayer = true),
                DialogueOption("refuse", "No", "I have no need for it, Tiadeche."),
                title = "Accept Tiadeche's offer?"
            )
        label("accept")
            exec { player, _ ->
                if (!Q.flag(player, Q.ATTR_FIRST_CATCH)) { setAttribute(player, Q.ATTR_FIRST_CATCH, true); addItemOrDrop(player, Q.RAW_KARAMBWAN) }
            }
            item(Item(Q.RAW_KARAMBWAN), "Tiadeche hands you his first catch!")
            player("Your father would be proud.")
            npc("Hmph ... my father would not care.")
            player("Speaking of your father, can we make way to the village? He awaits your return.")
            goto("favour")
        label("refuse")
            player("We must return to the village now.")
            goto("favour")
        label("can_we_return")
            player(ChatAnim.ASKING, "Can we return to the village now?")
            goto("favour")
        label("favour")
            npc(ChatAnim.ANGRY, "I cannot return just yet. We witness the change of a turning tide. The secrets of the Karambwan are to be unlocked!")
            player("...")
            npc("Before I return, I must ask you to do one thing.")
            player(ChatAnim.ASKING, "And that is?")
            exec { player, _ -> Q.raise(player, Q.ATTR_TIADECHE, Q.TIADECHE_WANTS_MANUAL) }
            npc("Take a Karambwan vessel to my brother Tinsay. He is the academic amongst us. Tell him I have asked him to study it so that we may craft more of its type.")
            player(ChatAnim.ASKING, "Can I have the vessel back then?")
            npc(ChatAnim.SUSPICIOUS, "I need this to practice with. Why don't you craft another one?")
            player("I ... never mind.")

        label("manual")
            exec { player, _ -> if (Q.flag(player, Q.ATTR_FIRST_CATCH) || player.has(Q.RAW_KARAMBWAN)) loadLabel(player, "manual_ask") }
            npc(ChatAnim.HAPPY, "I have caught another Karambwan! I think I ought to give it to you.")
            exec { player, _ ->
                if (!Q.flag(player, Q.ATTR_FIRST_CATCH)) { setAttribute(player, Q.ATTR_FIRST_CATCH, true); addItemOrDrop(player, Q.RAW_KARAMBWAN) }
                loadLabel(player, "manual_ask")
            }
        label("manual_ask")
            npc(ChatAnim.ASKING, "Have you taken the Karambwan vessel to Tinsay?")
            exec { player, _ -> if (Q.tiadeche(player) != Q.TIADECHE_MANUAL_IN_HAND) loadLabel(player, "not_yet") }
            player("Yes, I have.")
            npc("Did you ask for crafting instructions as I said?")
            exec { player, _ -> if (!player.has(Q.CRAFTING_MANUAL)) loadLabel(player, "lost") }
            player("Yes. He gave me this.")
            goto("give_manual")
        label("not_yet")
            player("No, not yet.")
            npc("Please hurry! Time is of the essence!")
        label("lost")
            player("I did, but I think I've lost them...")
            npc(ChatAnim.ANGRY, "Well go back and ask him to make another copy!")
        label("give_manual")
            exec { player, _ ->
                if (Q.tiadeche(player) != Q.TIADECHE_MANUAL_IN_HAND || !removeItem(player, Q.CRAFTING_MANUAL)) loadLabel(player, "end")
                else Q.raise(player, Q.ATTR_TIADECHE, Q.TIADECHE_COMPLETE)
            }
            item(Item(Q.CRAFTING_MANUAL), "You hand over the crafting manual to Tiadeche.")
            npc(ChatAnim.HAPPY, "Thank you so much. You cannot understand what all of this means to me and our people.")
            goto("complete")
        label("complete")
            player(ChatAnim.ASKING, "Will you return to the village now?")
            npc("Yes. I will do as I promised.")
            player("I am glad to hear this. Let us go.")
            npc("Not yet. I will stay here a while to catch more Karambwan.")
            npc("I will meet you in the village once you have helped my brothers and spoken to my father.")
            exec { player, _ -> Q.checkBrothers(player) }
        label("end")
    }
}

/** Tiadeche at his karambwan stall in the village: his reward, then his shop. */
class TiadecheVillageDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                Q.tiadeche(player) >= Q.TIADECHE_REWARDED -> "shop"
                Q.stage(player) >= Q.COMPLETE -> "reward"
                Q.trades(player, Q.TIADECHE_VILLAGE) -> "shop"
                else -> "busy"
            })
        }
        label("busy")
            npc("Just leave a depressed fish hunter alone...")
        label("reward")
            npc("Hello, Bwana! We three have finally returned to the village!")
            player("So I see.")
            npc("I wish to reward you in return for helping me.")
            npc("I have been attempting to cook the Karambwan. As we all know, they are poisonous if not cooked properly.")
            player("Yes. It's how I, or rather Tamayu, killed the Shaikahan.")
            npc("Indeed. I have determined precisely how long to cook them for so that they are edible.")
            exec { player, _ ->
                if (Q.tiadeche(player) < Q.TIADECHE_REWARDED) {
                    setAttribute(player, Q.ATTR_TIADECHE, Q.TIADECHE_REWARDED)
                    rewardXP(player, Skills.FISHING, 5000.0)
                }
            }
            item(Item(Q.RAW_KARAMBWAN), "Tiadeche trains you in fishing technique.")
            line("You gain knowledge of how to properly cook Karambwan.")
            npc("Thanks to you, Lubufu's Karambwan monopoly is over. If you ever need some, then come to me and not the store in Brimhaven.")
            player("Thanks.")
        label("shop")
            player("Hello, Tiadeche.")
            npc("Hello, Bwana! Would you like to buy some Karambwan?")
            options(DialogueOption("open", "Yes."), DialogueOption("no", "No."))
        label("open")
            exec { player, _ -> openNpcShop(player, Q.TIADECHE_VILLAGE) }
        label("no")
            npc("Very well. Let me know if you change your mind.")
    }
}

/** Tinsay on Cairn Isle, collecting "materials to repair the statue with". */
class TinsayDialogue(private val entry: String? = null, private val used: Int = -1) : DialogueLabeller() {
    /** What he says to bones that are not burnt jogre bones marinated in karambwanji: the hand-over line, whether he eats them, his replies. */
    class Wrong(val hand: String, val eaten: Boolean, vararg val replies: String)

    companion object {
        private const val AWFUL_BURNT = "That was awful! The Jogre bones were not nearly burnt enough."
        private const val AGAIN_BURN = "You'll have to make it again. Remember to burn the Jogre bones!"
        val WRONG_BONES = linkedMapOf(
            Q.JOGRE_BONES to Wrong("You hand Tinsay the Jogre Bones", false, "I think this needs a bit of Karambwanji. They also don't seem quite burnt enough."),
            Q.BONES_COOKED_PASTE to Wrong("You hand Tinsay the Jogre Bones in cooked Karambwanji paste.", true, AWFUL_BURNT, "And the Jogre bones were hardly even marinated!", AGAIN_BURN),
            Q.BONES_RAW_PASTE to Wrong("You hand Tinsay the Jogre Bones in raw Karambwanji paste.", true, AWFUL_BURNT, "And the Jogre bones were hardly even marinated!", AGAIN_BURN),
            Q.BONES_MARINATED to Wrong("You hand Tinsay the Jogre Bones marinated in Karambwanji.", true, AWFUL_BURNT, AGAIN_BURN),
            Q.BURNT_JOGRE_BONES to Wrong("You hand Tinsay the burnt Jogre Bones", false, "I think this needs a bit of Karambwanji."),
            Q.BURNT_BONES_RAW_PASTE to Wrong("You hand Tinsay the burnt Jogre Bones in raw Karambwanji paste.", true, "That was awful! The Jogre bones were hardly even marinated!", "You'll have to make it again. Remember to marinate the Jogre bones!"),
            Q.BURNT_BONES_COOKED_PASTE to Wrong("You hand Tinsay the Jogre Bones marinated in Karambwanji.", true, AWFUL_BURNT, AGAIN_BURN)
        )
        private val MAD = arrayOf("barmy", "kooky", "mad", "loopy", "demented", "nuts", "daft", "harebrained", "crackers", "bonkers", "loony")
        private val LOST = arrayOf("Uh ... I think I left it in my other trousers.", "Erm ... I think I lost it in the wash.", "Actually, my pet monkey ate it.")
    }

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, entry ?: when (Q.tinsay(player)) {
                0 -> if (Q.stage(player) < Q.STARTED) "busy" else "meet"
                Q.TINSAY_INTRO -> if (Q.stage(player) < Q.STARTED) "busy" else "news"
                Q.TINSAY_WANTS_RUM, Q.TINSAY_WANTS_SANDWICH, Q.TINSAY_WANTS_BONES -> "found"
                Q.TINSAY_GIVEN_RUM -> "after_rum"
                Q.TINSAY_GIVEN_SANDWICH -> "after_sandwich"
                else -> "complete"
            })
        }

        label("busy")
            npc(arrayOf("Braaar! Jogres!", "mmm ... Jogre bones ...", "Leave me alone! Can't you see I'm a mad priest?")[RandomFunction.random(3)])
        label("meet")
            exec { player, _ -> Q.raise(player, Q.ATTR_TINSAY, Q.TINSAY_INTRO) }
            npc(ChatAnim.LAUGH, "Braaar! Tinsay's the name!")
            goto("news")
        label("news")
            player("Tinsay, I bring good news. Trufitus has communed with the gods -  your village is once again safe.")
            player("Your father requests that you return to the village.")
            npc("I will return only once I have repaired the tribal statue. Bones!!")
            player(ChatAnim.ASKING, "Where is the tribal statue?")
            npc("Just near my father's hut.")
            player(ChatAnim.ANGRY, "But that's <col=800000>in</col> the village!")
            npc(ChatAnim.SUSPICIOUS, "I know.")
            player(ChatAnim.ASKING, "So what are you doing here?")
            npc(ChatAnim.SUSPICIOUS, "I'm ... er ... collecting materials to repair the statue with.")
            player("And I suppose you want me to fetch them for you?")
            npc(ChatAnim.HAPPY, "Good idea! Yes!")
            player(ChatAnim.SUSPICIOUS, "You mean you were just sitting here waiting for people to bring you things you need?")
            npc("Yes...")
            player(ChatAnim.ASKING, "And you don't see anything wrong with that?")
            npc("No...")
            player("Right ... what do you need?")
            line("Tinsay pauses and then mutters to himself.")
            exec { player, _ -> Q.raise(player, Q.ATTR_TINSAY, Q.TINSAY_WANTS_RUM) }
            npc("Hmm ... I think I need banana in Karamjan rum.")
            player(ChatAnim.ASKING, "I see. And you're going to use this to repair the statue?")
            npc("But of course! Bwahaha!")
            player("... I'll be back later.")

        label("found")
            npc(ChatAnim.ASKING, player?.let { when (Q.tinsay(it)) {
                Q.TINSAY_WANTS_RUM -> "Have you found my banana in Karamjan rum yet?"
                Q.TINSAY_WANTS_SANDWICH -> "Have you found my seaweed in monkey skin sandwich yet?"
                else -> "Have you found my burnt Jogre bones marinated in Karambwanji yet?"
            } } ?: "")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("noops", "No.", "No, I'm still looking.")
            )
        label("yes")
            exec { player, _ ->
                val wrong = WRONG_BONES.keys.firstOrNull { player.has(it) }
                loadLabel(player, when (Q.tinsay(player)) {
                    Q.TINSAY_WANTS_RUM -> when {
                        player.has(Q.RUM_SLICED_BANANA) -> "yes_rum"
                        player.has(Q.RUM_WHOLE_BANANA) -> "well_rum"
                        else -> "lost_it"
                    }
                    Q.TINSAY_WANTS_SANDWICH -> when {
                        player.has(Q.SEAWEED_SANDWICH) -> "yes_sandwich"
                        player.has(Q.STUFFED_MONKEY) -> "well_monkey"
                        else -> "lost_it"
                    }
                    else -> when {
                        player.has(Q.BURNT_BONES_MARINATED) -> "yes_bones"
                        wrong != null -> "well_$wrong"
                        else -> "lost_it"
                    }
                })
            }
        label("lost_it")
            player(LOST[RandomFunction.random(3)])
            goto("noops")
        label("yes_rum")
            player("Yes, I have it right here.")
            goto("give_rum")
        label("yes_sandwich")
            player("Yes, I have it right here.")
            goto("give_sandwich")
        label("yes_bones")
            player("Yes, I have it right here.")
            goto("give_bones")
        label("well_rum")
            player("Well, I have this.")
            goto("whole_banana")
        label("well_monkey")
            player("Well, I have this.")
            goto("stuffed_monkey")

        label("noops")
            options(
                DialogueOption("how_do_i", "How do I ...", skipPlayer = true),
                DialogueOption("insane", "Just how insane are you?", expression = ChatAnim.ASKING),
                DialogueOption("accident", "I've heard something about an accident.", expression = ChatAnim.ASKING),
                DialogueOption("end", "I'll be back later.")
            )
        label("how_do_i")
            exec { player, _ ->
                loadLabel(player, when (Q.tinsay(player)) {
                    Q.TINSAY_WANTS_RUM -> "how_rum"
                    Q.TINSAY_WANTS_SANDWICH -> "how_sandwich"
                    Q.TINSAY_WANTS_BONES -> "how_bones"
                    else -> "end"
                })
            }
        label("how_rum")
            options(
                DialogueOption("how_1", "... find Karamjan rum?", "How do I find Karamjan rum?", ChatAnim.ASKING),
                DialogueOption("how_2", "... find bananas?", "How do I find bananas?", ChatAnim.ASKING),
                DialogueOption("how_3", "... convince you to return to the village?", "How do I convince you to return to the village?", ChatAnim.ASKING)
            )
        label("how_sandwich")
            options(
                DialogueOption("how_4", "... find seaweed?", "How do I find seaweed?", ChatAnim.ASKING),
                DialogueOption("how_5", "... skin a monkey?", "How do I skin a monkey?", ChatAnim.ASKING),
                DialogueOption("how_6", "... stuff a monkey with seaweed?", "How do I stuff a monkey with seaweed?", ChatAnim.ASKING)
            )
        label("how_bones")
            options(
                DialogueOption("how_7", "... burn Jogre bones?", "How do I burn Jogre bones?", ChatAnim.ASKING),
                DialogueOption("how_8", "... marinate something?", "How do I marinate something?", ChatAnim.ASKING),
                DialogueOption("how_9", "... find Karambwanji?", "How do I find Karambwanji?", ChatAnim.ASKING),
                DialogueOption("how_10", "... end this silly quest?", "How do I end this silly quest?", ChatAnim.ASKING)
            )
        val answers = arrayOf(
            "It's available in any respectable drinking establishment.", "They grow everywhere!", "Oblige me by fetching my drink.",
            "Try weeding the sea!", "", "You ask a monkey.",
            "You must either be very skilled or find a way to make them super hot.", "You cook it in a sauce, obviously.",
            "They're fish. Do I look like a fisherman?", "Patience, Bwana, patience."
        )
        for (i in answers.indices) {
            label("how_${i + 1}")
            if (i == 4) {
                npc("Look for the zip.")
                player(ChatAnim.ANGRY, "I'm serious!")
                npc("Well find somebody who knows how. I certainly don't.")
            } else npc(answers[i])
            goto("noops")
        }
        label("insane")
            npc("On a scale of 1 to ${MAD[RandomFunction.random(MAD.size)]} , I'm about ${1 + RandomFunction.random(9)}.")
            goto("noops")
        label("accident")
            npc("Maurhah!! Jooooogre bones!")
            npc("Ahem. Sorry. We don't usually talk about it.")
            goto("noops")

        label("whole_banana")
            item(Item(Q.RUM_WHOLE_BANANA), "You hand Tinsay the banana stuffed into Karamjan rum.")
            npc(ChatAnim.ANGRY, "I can't use this - there is a banana blocking the bottle!")
            npc("Find some way of actually getting the banana inside the bottle.")
            line("Tinsay hands you back the Karamjan rum.")
        label("stuffed_monkey")
            item(Item(Q.STUFFED_MONKEY), "You hand Tinsay the stuffed monkey.")
            npc(ChatAnim.ANGRY, "I can't use this - there is far too much monkey flesh in it.")
            npc("Try to find some way of removing the monkey flesh.")
            line("Tinsay hands you back the stuffed monkey.")

        label("give_rum")
            exec { player, _ ->
                if (Q.tinsay(player) != Q.TINSAY_WANTS_RUM || !removeItem(player, Q.RUM_SLICED_BANANA)) loadLabel(player, "end")
                else Q.raise(player, Q.ATTR_TINSAY, Q.TINSAY_GIVEN_RUM)
            }
            item(Item(Q.RUM_SLICED_BANANA), "You hand Tinsay the sliced bananas in Karamjan rum.")
            npc(ChatAnim.HAPPY, "Yes ... that's it! Hits just the spot!")
            player(ChatAnim.ANGRY, "What? I thought you needed that for tribal statue repair!")
            npc(ChatAnim.SUSPICIOUS, "I did!")
            goto("after_rum")
        label("after_rum")
            player(ChatAnim.ASKING, "Can we return to the village now?")
            npc("Not yet. I need one more thing...")
            player(ChatAnim.ASKING, "What is it?")
            npc("I'm thinking...")
            npc("Seaweed ... Yes - a seaweed sandwich will do the trick.")
            exec { player, _ -> Q.raise(player, Q.ATTR_TINSAY, Q.TINSAY_WANTS_SANDWICH) }
            npc(ChatAnim.HAPPY, "Aha! A seaweed in monkey skin sandwich!")
            player(ChatAnim.ASKING, "Is this really necessary?")
            npc("Yes. Essential.")
            player("I'll be back later.")

        label("give_sandwich")
            exec { player, _ ->
                if (Q.tinsay(player) != Q.TINSAY_WANTS_SANDWICH || !removeItem(player, Q.SEAWEED_SANDWICH)) loadLabel(player, "end")
                else Q.raise(player, Q.ATTR_TINSAY, Q.TINSAY_GIVEN_SANDWICH)
            }
            item(Item(Q.SEAWEED_SANDWICH), "You hand Tinsay the seaweed in monkey skin sandwich.")
            npc(ChatAnim.HAPPY, "Yes ... perfect! You really do not understand how necessary that was.")
            goto("after_sandwich")
        label("after_sandwich")
            player("Can we go now?")
            npc(ChatAnim.SUSPICIOUS, "Erm...")
            player("...")
            npc("...")
            player("...")
            npc("...")
            player("Say something!")
            npc("No!")
            player("Does that mean you're not coming or not saying anything?")
            npc("I'm not coming.")
            player(ChatAnim.ASKING, "Why?")
            npc("I need one more thing... I need ... Jogre bones ...")
            player(ChatAnim.ASKING, "Jogre bones? Why do you keep-")
            npc("Yes ... burnt Jogre bones.")
            player("... burnt Jogre bones?? How am I-")
            npc("Indeed. Burnt Jogre bones marinated in... Marinated in...")
            player("Marinated???")
            exec { player, _ -> Q.raise(player, Q.ATTR_TINSAY, Q.TINSAY_WANTS_BONES) }
            npc("Marinated in Karambwanji!")
            player("...")
            npc("Mmm ... Yes ... That will be good ...")
            player(ChatAnim.ASKING, "You're just going to eat it, aren't you?")
            npc("No! Burnt Jogre bones marinated in Karambwanji are in fact essential in the trade of tribal statue repair!")
            player("I'll be back ... eventually.")

        for ((id, wrong) in WRONG_BONES) {
            label("well_$id")
                player("Well, I have this.")
                goto("wrong_$id")
            label("wrong_$id")
                exec { player, _ -> if (!player.has(id) || (wrong.eaten && !removeItem(player, id))) loadLabel(player, "end") }
                item(Item(id), wrong.hand)
                for (reply in wrong.replies) npc(if (wrong.eaten && reply !== wrong.replies.last()) ChatAnim.ANGRY else ChatAnim.NEUTRAL, reply)
                if (!wrong.eaten) line(if (id == Q.JOGRE_BONES) "Tinsay hands you back the Jogre bones." else "Tinsay hands you back the burnt Jogre bones.")
        }

        label("give_bones")
            exec { player, _ ->
                if (Q.tinsay(player) != Q.TINSAY_WANTS_BONES || !removeItem(player, Q.BURNT_BONES_MARINATED)) loadLabel(player, "end")
                else Q.raise(player, Q.ATTR_TINSAY, Q.TINSAY_COMPLETE)
            }
            item(Item(Q.BURNT_BONES_MARINATED), "You hand Tinsay the burnt Jogre bones marinated in Karambwanji.")
            npc(ChatAnim.HAPPY, "Finally! A near lifetime of craving satisfied!")
            player("I assume you're now able to repair the statue...")
            npc(ChatAnim.HAPPY, "Perfectly able, my friend, thanks to your ministrations!")
            npc("Probably best you don't go cooking any more Karambwanji from now on, they can be a bit volatile!")
            goto("complete")
        label("complete")
            player(ChatAnim.ASKING, "Will you return to the village now?")
            npc(ChatAnim.SUSPICIOUS, "Must I ... ?")
            player("I insist - and so does your father.")
            npc(ChatAnim.SUSPICIOUS, "He will not be pleased with me...")
            player(ChatAnim.ASKING, "Why?")
            npc("It's complicated - we don't really talk about it.")
            npc("Very well. I will meet you in the village once you have helped my brothers and spoken to my father.")
            exec { player, _ -> Q.checkBrothers(player) }

        // A karambwan vessel, for Tiadeche's crafting instructions
        label("vessel")
            exec { player, _ ->
                loadLabel(player, when {
                    Q.tinsay(player) != Q.TINSAY_COMPLETE -> "help_me_first"
                    Q.tiadeche(player) == Q.TIADECHE_WANTS_MANUAL -> "study"
                    Q.tiadeche(player) == Q.TIADECHE_MANUAL_IN_HAND -> "study_again"
                    else -> "nothing"
                })
            }
        label("help_me_first")
            npc("You first help me, then I'll help you.")
        label("nothing")
            exec { player, _ -> sendMessage(player, "Nothing interesting happens.") }
        label("study")
            player(ChatAnim.ASKING, "Your brother Tiadeche has sent me. He asks you to study this vessel and produce crafting instructions.")
            goto("hand_over")
        label("study_again")
            player("I ... uh ... lost the crafting instructions. Could you write me another copy?")
            goto("hand_over")
        label("hand_over")
            npc("Very well - hand it over.")
            exec { player, _ -> if (!removeItem(player, used)) loadLabel(player, "end") }
            item(Item(used), "You hand over the Karambwan vessel to Tinsay.")
            line("Tinsay studies it for a moment then quickly sketches some", "crafting instructions.")
            exec { player, _ ->
                setAttribute(player, "tbwt:reclaim", Q.tiadeche(player) == Q.TIADECHE_MANUAL_IN_HAND)
                addItemOrDrop(player, Q.CRAFTING_MANUAL)
                Q.raise(player, Q.ATTR_TIADECHE, Q.TIADECHE_MANUAL_IN_HAND)
            }
            item(Item(Q.CRAFTING_MANUAL), "Tinsay hands you a Karambwan vessel crafting manual.")
            npc(if (player?.let { getAttribute(it, "tbwt:reclaim", false) } == true) "Try not to lose it this time..." else "I hope that's what he wanted.")
        label("end")
    }
}

/** Tinsay back in the village: his reward. */
class TinsayVillageDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                Q.tinsay(player) >= Q.TINSAY_REWARDED -> "after"
                Q.stage(player) >= Q.COMPLETE -> "reward"
                else -> "busy"
            })
        }
        label("busy")
            npc("mmm ... Jogre bones ...")
        label("reward")
            npc(ChatAnim.HAPPY, "Braaar! Your meals are truly excellent, Bwana...")
            player("I'm glad to hear it.")
            npc(ChatAnim.SUSPICIOUS, "... but there are some areas which could use some ... improvement.")
            player("Such as?")
            npc("Let me show you.")
            exec { player, _ ->
                if (Q.tinsay(player) < Q.TINSAY_REWARDED) {
                    setAttribute(player, Q.ATTR_TINSAY, Q.TINSAY_REWARDED)
                    rewardXP(player, Skills.COOKING, 5000.0)
                }
            }
            item(Item(Q.BURNT_BONES_MARINATED), "Tinsay trains you in cooking technique.")
            player("Thanks.")
            npc(ChatAnim.SUSPICIOUS, "Oh, and before you go: I finally got around to repairing that statue. You might want to take a look. ... Jogre bones!")
            player("Ok...")
        label("after")
            player("Hello, Tinsay.")
            npc("Why hello there! What are you doing back here?")
            player("Just passing through.")
    }
}

/** Lubufu, south of Brimhaven: the only fisherman who knows the secret of the Karambwan. */
class LubufuDialogue(private val entry: String? = null) : DialogueLabeller() {
    private fun introduce(player: Player) {
        if (Q.stage(player) == Q.STARTED) Q.raise(player, Q.ATTR_LUBUFU, Q.LUBUFU_INTRO)
        setAttribute(player, "tbwt:lubufu-go-away", core.game.world.GameWorld.ticks + 10)
    }
    private fun known(player: Player) { if (Q.lubufu(player) == Q.LUBUFU_INTRO) Q.raise(player, Q.ATTR_LUBUFU, Q.LUBUFU_OPS) }

    /** One more question asked since the bait was delivered; true when that makes three, and he offers the apprenticeship. */
    private fun asked(player: Player): Boolean {
        val lubufu = Q.lubufu(player)
        if (lubufu !in Q.LUBUFU_GIVEN until Q.LUBUFU_ASKED_QUESTIONS) return false
        setAttribute(player, Q.ATTR_LUBUFU, lubufu + 1)
        return lubufu + 1 == Q.LUBUFU_ASKED_QUESTIONS
    }
    private fun given(player: Player) = Q.lubufu(player) >= Q.LUBUFU_GIVEN
    private fun hasVessel(player: Player) = player.has(Q.VESSEL) || player.has(Q.LOADED_VESSEL)

    override fun addConversation() {
        exec { player, _ ->
            val lubufu = Q.lubufu(player)
            loadLabel(player, entry ?: when {
                lubufu < Q.LUBUFU_INTRO -> if (getAttribute(player, "tbwt:lubufu-go-away", 0) > core.game.world.GameWorld.ticks) "go_away" else "whippersnapper"
                lubufu == Q.LUBUFU_INTRO -> "you_again"
                lubufu == Q.LUBUFU_OFFERED_HELP -> "bait"
                lubufu in Q.LUBUFU_FETCH until Q.LUBUFU_GIVEN -> "retrieved"
                lubufu in Q.LUBUFU_GIVEN until Q.LUBUFU_ASKED_QUESTIONS -> "given_ops"
                lubufu == Q.LUBUFU_ASKED_QUESTIONS -> "offer"
                lubufu == Q.LUBUFU_OFFERED_APPRENTICE -> "offer_again"
                lubufu == Q.LUBUFU_APPRENTICE -> "learn"
                lubufu == Q.LUBUFU_COMPLETE -> if (Q.stage(player) >= Q.COMPLETE) "deceived" else "apprentice"
                else -> "ops"
            })
        }

        label("go_away")
            npc(ChatAnim.ANGRY, "I said go away!")
            player("Ok, I'm going...")
        label("whippersnapper")
            npc(ChatAnim.ANGRY, "Watch where you're going, young whippersnapper!")
            options(
                DialogueOption("anywhere", "I wasn't going anywhere..."),
                DialogueOption("whip", "What's a whippersnapper?", expression = ChatAnim.ASKING),
                DialogueOption("who", "Who are you?", expression = ChatAnim.ASKING)
            )
        label("anywhere")
            npc(ChatAnim.ANGRY, "Well then go away from here!")
            exec { player, _ -> introduce(player) }
        label("whip")
            npc(ChatAnim.ANGRY, "It's a whip. Which snaps. Like me. Now leave!")
            exec { player, _ -> introduce(player) }
        label("who")
            npc("I am Lubufu - the only fisherman who knows the secret of the Karambwan!")
            player(ChatAnim.ASKING, "What's a Karambwan?")
            npc(ChatAnim.ANGRY, "What a foolish question! Now leave!")
            exec { player, _ -> introduce(player) }
        label("you_again")
            npc(ChatAnim.ANGRY, "You again! I thought I told you to go away!")
            player("You did. I came back.")
            npc(ChatAnim.ANGRY, "So I see. What would a fool like you want with me?")
            goto("ops")

        label("ops")
            options(
                DialogueOption("about_him", "Talk about him...", skipPlayer = true),
                DialogueOption("about_karambwan", "Talk about Karambwan...", skipPlayer = true),
                DialogueOption("about_else", "Talk about something else...", skipPlayer = true),
                DialogueOption("leave", "Leave...", "I'll be back later.")
            )
        label("leave")
            exec { player, _ -> known(player) }
            npc(ChatAnim.ANGRY, "Don't hurry back!")
        label("about_him")
            exec { player, _ -> known(player) }
            options(
                DialogueOption("who_are_you", "Who are you?", expression = ChatAnim.ASKING),
                DialogueOption("where_from", "Where are you from?", expression = ChatAnim.ASKING),
                DialogueOption("what_do", "What do you do?", expression = ChatAnim.ASKING),
                DialogueOption("how_old", "How old are you?", expression = ChatAnim.ASKING)
            )
        label("who_are_you")
            npc("I am Lubufu, son of Kedoaba, brother of Kedenda and second cousin twice removed of Ibeli!")
            options(
                DialogueOption("kedoaba", "Who is Kedoaba?", expression = ChatAnim.ASKING),
                DialogueOption("kedenda", "Who is Kedenda?", expression = ChatAnim.ASKING),
                DialogueOption("ibeli", "Who is Ibeli?", expression = ChatAnim.ASKING),
                DialogueOption("children", "Do you have any children?", expression = ChatAnim.ASKING)
            )
        label("kedoaba")
            npc("Kedoaba is my father, the father of Kedenda and second uncle twice removed of Ibeli!")
            goto("ops")
        label("kedenda")
            npc("Kedenda is the son of my father, my brother and second cousin twice removed of Ibeli!")
            goto("ops")
        label("ibeli")
            npc("Ibeli is the second nephew twice removed of my father, and the second cousin twice removed of myself and my brother!")
            goto("ops")
        label("children")
            npc(ChatAnim.SAD, "Alas, no. Focussed and determined in my trade as I was, I never found a suitable wife.")
            npc(ChatAnim.SAD, "It is a great shame that the secret of the Karambwan has to die with me.")
            player("You could tell me the secret...")
            npc(ChatAnim.ANGRY, "Hah! What a stupid thought! The secret is mine and mine alone!")
            goto("ops")
        label("where_from")
            npc("Our island of Karamja. Long ago, before you were even a thought in the back of a mind, I used to play on these beaches with the pebbles and stones.")
            player(ChatAnim.ASKING, "So you didn't have many friends then?")
            npc(ChatAnim.ANGRY, "Silence!")
            npc("As I grew older the ways of the world became apparent to me, and my attention turned from the rocks of the land to the fish in the sea.")
            player(ChatAnim.ASKING, "And ... ?")
            npc("Despite what you might hear, there are plenty of fish in the sea! Especially when they can only be caught by me!")
            goto("ops")
        label("what_do")
            npc("Nowadays I mostly fish for Karambwan and collect their bait. Collecting the bait has become increasingly tiresome, what with my age and health.")
            // The offer to help appears the second time this is asked
            exec { player, _ ->
                setAttribute(player, "tbwt:lubufu-asked-twice", Q.lubufu(player) == Q.LUBUFU_ASKED_WHAT_DO)
                Q.raise(player, Q.ATTR_LUBUFU, Q.LUBUFU_ASKED_WHAT_DO)
            }
            options(
                DialogueOption("what_do_with", "What do you do with your Karambwan?", skipPlayer = true),
                DialogueOption("how_old", "How old are you?", expression = ChatAnim.ASKING),
                DialogueOption("what_bait", "What do you use for bait?", expression = ChatAnim.ASKING),
                DialogueOption("could_help", "I could help collect the bait.", expression = ChatAnim.ASKING) { player, _ -> getAttribute(player, "tbwt:lubufu-asked-twice", false) }
            )
        label("how_old")
            npc("An order of magnitude older than you! What an impudent question! Collecting bait has become hard enough at this age as it is without having to endure the chiding of you young people!")
            options(
                DialogueOption("young_people", "Which other young people come by here?", skipPlayer = true),
                DialogueOption("what_bait", "What do you use for bait?", expression = ChatAnim.ASKING),
                DialogueOption("could_help", "I could help collect the bait.", expression = ChatAnim.ASKING)
            )
        label("young_people")
            npc("Hmm ... nobody I can recall right now.")
            goto("ops")
        label("could_help")
            npc(ChatAnim.ANGRY, "And why would you help me?")
            options(
                DialogueOption("do_with_help", "You sound like you could do with the help."),
                DialogueOption("need_help", "You sound like you need help."),
                DialogueOption("meaningless", "I enjoy collecting meaningless items for people."),
                DialogueOption("dont_want", "You're right. I don't want to help", "You're right. I don't want to help.")
            )
        label("need_help")
            npc(ChatAnim.ANGRY, "How dare you say such a thing! Be off with you!")
        label("meaningless")
            npc(ChatAnim.ANGRY, "Meaningless? You know nothing of the Karambwan! Now leave!")
        label("dont_want")
            npc("I didn't for one moment think you did.")
            goto("ops")
        label("do_with_help")
            exec { player, _ -> if (Q.stage(player) == Q.STARTED) Q.raise(player, Q.ATTR_LUBUFU, Q.LUBUFU_OFFERED_HELP) }
            npc("Well perhaps you're right. It's nigh time I could do with some help after all.")
            goto("bait")
        label("bait")
            npc("I have a fair amount of bait left over since last time I collected some, but I will be needing more shortly.")
            player("Ok. Where can I find the bait? I don't even know what it is!")
            npc("Patience. I have kept the nature of the Karambwan a closely guarded secret. There is nobody alive who knows more about them than I do. Furthermore, there is nobody alive who even knows how they feed.")
            npc("You must therefore understand that what I am about to tell you is given in complete trust, and that you are to tell nobody else.")
            player("I understand.")
            npc("Very well. The Karambwan are a form of octopus native to our island of Karamja. They feed solely on Karambwanji, a brightly coloured fish which also inhabits the coastal waters surrounding the island.")
            npc("Karambwanji congregate in coastal shoals near the Holy Lake. You will find it easiest to fish for them there.")
            player(ChatAnim.ASKING, "Where is the Holy Lake?")
            npc("Just to the south of Tai Bwo Wannai Village. I'm sure you've met the locals already.")
            player(ChatAnim.ASKING, "And what do I use to fish for the bait?")
            exec { player, _ -> if (Q.lubufu(player) == Q.LUBUFU_OFFERED_HELP) Q.raise(player, Q.ATTR_LUBUFU, Q.LUBUFU_FETCH) }
            npc("Any small net will do. Return here as soon as you have caught 20 Karambwanji.")

        label("about_karambwan")
            exec { player, _ -> known(player) }
            options(
                DialogueOption("what_is", "What is a Karambwan?", expression = ChatAnim.ASKING),
                DialogueOption("what_do_with", "What do you do with your Karambwan?", skipPlayer = true),
                DialogueOption("what_bait", "What do you use for bait?", expression = ChatAnim.ASKING),
                DialogueOption("taste", "What does Karambwan taste like?", expression = ChatAnim.ASKING)
            )
        label("given_ops")
            options(
                DialogueOption("what_is", "What is a Karambwan?", expression = ChatAnim.ASKING),
                DialogueOption("what_do_with", "What do you do with your Karambwan?", skipPlayer = true),
                DialogueOption("what_catch", "What do you use to catch Karambwan?", expression = ChatAnim.ASKING),
                DialogueOption("taste", "What does Karambwan taste like?", expression = ChatAnim.ASKING)
            )
        label("what_is")
            npc("A species of octopus native to the island which I and I alone know how to catch.")
            exec { player, _ -> if (!given(player)) loadLabel(player, "ops") }
            npc(ChatAnim.SUSPICIOUS, "You should really ought to know that by now.")
            exec { player, _ -> if (asked(player)) loadLabel(player, "offer") }
        label("what_do_with")
            player(ChatAnim.ASKING, "What do you do with your Karambwan?")
            npc("I eat what I need and sell the rest to the Shrimp and Parrot restaurant.")
            exec { player, _ -> if (!given(player)) loadLabel(player, "shrimp_and_parrot") }
            npc("Before you ask, the Shrimp and Parrot is just north of here, in Brimhaven.")
            exec { player, _ -> if (asked(player)) loadLabel(player, "offer") }
        label("shrimp_and_parrot")
            player(ChatAnim.ASKING, "Where is the Shrimp and Parrot?")
            npc(ChatAnim.ANGRY, "You don't know anything do you? Just north of here, in Brimhaven!")
            goto("ops")
        label("what_bait")
            npc(ChatAnim.ANGRY, "That is part of the secret! Why would I tell you?")
            goto("ops")
        label("taste")
            npc("That depends entirely on how it is cooked...")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("Novicely cooked Karambwan is often poisonous to large mammals such as humans. If you buy some and cook it, be careful.")
            exec { player, _ -> loadLabel(player, if (!given(player)) "ops" else if (asked(player)) "offer" else "end") }
        label("what_catch")
            npc("Well ... since you ask, a specially constructed octopus pot. But don't tell anybody - that's part of the secret!")
            exec { player, _ -> if (asked(player)) loadLabel(player, "offer") }

        label("about_else")
            exec { player, _ -> known(player) }
            options(
                DialogueOption("soul", "I have come for your soul.", expression = ChatAnim.ANGRY),
                DialogueOption("monopoly", "I'm with the Fishing Guild Anti-Monopoly Department.", "I'm from the Fishing Guild Anti-Monopoly Department."),
                DialogueOption("monkey_skin", "Do you have any spare monkey skin lying around?", expression = ChatAnim.ASKING),
                DialogueOption("accident", "I've heard something about an accident.")
            )
        label("soul")
            npc("Well you've wasted your time. My soul is long gone, along with my compassion.")
            goto("ops")
        label("monopoly")
            npc("And I'm from the Island Karamja. What do you want?")
            player("We demand that you hand over the secret of the Karambwan.")
            npc("Erm ... no.")
            player("Oh, ok then. It was worth a try.")
            goto("ops")
        label("monkey_skin")
            npc("Funny you should say that...")
            player(ChatAnim.ASKING, "Why's that? Do you have any?")
            npc("Well, people have been asking me for monkey skins all day!")
            npc("But no, I'm out of monkey skin.")
            goto("ops")
        label("accident")
            npc("You will want to ask one of the tribesmen. I don't usually talk about it.")
            goto("ops")

        label("retrieved")
            npc(ChatAnim.ASKING, "Have you retrieved the Karambwanji yet?")
            exec { player, _ -> if (!player.has(Q.RAW_KARAMBWANJI)) loadLabel(player, "still_fishing") }
            player("Yes, I have some here.")
            goto("give")
        label("still_fishing")
            player("No, I'm still fishing for them.")
            npc("Well hurry! My reserves are beginning to run low.")  // ends here: nothing to give yet
        label("give")
            exec { player, _ ->
                val lubufu = Q.lubufu(player)
                val amount = if (lubufu in Q.LUBUFU_FETCH until Q.LUBUFU_GIVEN) minOf(amountInInventory(player, Q.RAW_KARAMBWANJI), Q.LUBUFU_GIVEN - lubufu) else 0
                if (amount < 1 || !removeItem(player, Item(Q.RAW_KARAMBWANJI, amount))) loadLabel(player, "end")
                else {
                    setAttribute(player, Q.ATTR_LUBUFU, lubufu + amount)
                    setAttribute(player, "tbwt:lubufu-handed", amount)
                }
            }
            item(Item(Q.RAW_KARAMBWANJI), "You hand Lubufu ${player?.let { getAttribute(it, "tbwt:lubufu-handed", 0) } ?: 0} raw Karambwanji.")
            npc(player?.let { if (given(it)) "Thank you! This should tide me over for the next month." else "Hurry along now. I still need ${Q.LUBUFU_GIVEN - Q.lubufu(it)} more." } ?: "")

        label("offer")
            npc("My, you're keen aren't you?")
            line("Lubufu appears to think for a moment.")
            exec { player, _ -> Q.raise(player, Q.ATTR_LUBUFU, Q.LUBUFU_OFFERED_APPRENTICE) }
            npc(ChatAnim.ASKING, "How would you feel about becoming my apprentice?")
            player(ChatAnim.ASKING, "That's a slight change in attitude...")
            npc("As much as I need to protect the secret, I should not carry it to the grave.")
            npc("You seem a trustworthy type of person. Do you want to train as my apprentice?")
            goto("apprentice_ops")
        label("offer_again")
            npc("Ah ... you again. Have you changed your mind yet? Do you want to train as my apprentice?")
            goto("apprentice_ops")
        label("apprentice_ops")
            options(DialogueOption("yes", "Yes!"), DialogueOption("no", "No."))
        label("no")
            npc("Well the offer remains open. You're the most trustworthy person I have met in a long time.")
            npc("Let me know if you change your mind.")
        label("yes")
            exec { player, _ -> Q.raise(player, Q.ATTR_LUBUFU, Q.LUBUFU_APPRENTICE) }
            npc("I'm glad to hear it. I'm sure the secrets of the Karambwan will be safe with you.")
            goto("learn")
        label("learn")
            item(Item(Q.RAW_KARAMBWANJI), "Lubufu teaches you a new fishing technique.")
            npc("In our language, Karambwan literally means 'Friend of Karamja.' As a friend of mine I will now show you how to fish for them.")
            npc("There are two aspects to fishing for Karambwan. Firstly, you must have the correct bait. Secondly, you must have the correct equipment.")
            npc("You already know of the Karambwanji, which shoal in the Holy Lake to the south. As I have explained, the Karambwan feed only on the Karambwanji, which are therefore the perfect bait.")
            player(ChatAnim.ASKING, "But what kind of equipment do you use?")
            npc("It is futile to attempt to catch Karambwan with something as basic as a net. They are too strong and vicious to be caught in such a fashion.")
            npc("I have spent many years designing a specially shaped vessel, into which Karambwan may pass but from which they may not return.")
            npc("If this vessel is loaded with Karambwanji, and then repeatedly lowered into a Karambwan shoal, then you should shortly find a Karambwan octopus trapped inside.")
            npc("I will now give you a Karambwan fishing vessel with which you can practise. Make sure you do not lose it. Under no circumstance may you give or show this to anybody. Do you understand?")
            player("Yes, I understand.")
            exec { player, _ ->
                if (Q.lubufu(player) == Q.LUBUFU_APPRENTICE) {
                    setAttribute(player, Q.ATTR_LUBUFU, Q.LUBUFU_COMPLETE)
                    addItemOrDrop(player, Q.VESSEL)
                    rewardXP(player, Skills.FISHING, 1500.0)
                    Q.checkBrothers(player)
                }
            }
            item(Item(Q.VESSEL), "Lubufu hands you a Karambwan vessel.")
            npc("Feel free to practise on my fishing spot.")

        label("deceived")
            npc(ChatAnim.ANGRY, "You deceived me you confoundering dolt! Because of you, my entire business is ruined! Get out of my sight!")
        label("apprentice")
            npc(ChatAnim.ASKING, "How fares my apprentice?")
            options(
                DialogueOption("fine", "I'm fine thanks."),
                DialogueOption("catching", "I've been catching a whole load of Karambwan!"),
                DialogueOption("lost_vessel", "Actually, I've lost my Karambwan vessel.") { player, _ -> !hasVessel(player) },
                DialogueOption("awful", "Awful!")
            )
        label("fine")
            npc(ChatAnim.HAPPY, "And I'm glad to hear it!")
        label("catching")
            npc(ChatAnim.HAPPY, "Look at you - outgrowing your boots already!")
        label("awful")
            npc(ChatAnim.ASKING, "Why?")
            player("Everybody keeps asking me to run around and do their errands!")
            npc("Living the hard life of a fisherman now, eh.")
        label("lost_vessel")
            npc(ChatAnim.ANGRY, "You did what!? I hope nobody else has seen it...")
            player("Don't worry - nobody will find it...")
            options(
                DialogueOption("shark", "... a shark ate it!"),
                DialogueOption("stole", "... a Karambwan stole it!"),
                DialogueOption("floated", "... it floated away!")
            )
        label("shark")
            npc(ChatAnim.ANGRY, "Well you'd better hope for your sake that this shark is never caught!")
            goto("another")
        label("stole")
            npc(ChatAnim.ANGRY, "Well you'd better hope for your sake that this Karambwan is never caught!")
            goto("another")
        label("floated")
            npc(ChatAnim.ANGRY, "Well you'd better hope for your sake that it never floats back!")
            goto("another")
        label("another")
            npc("In the meantime, you can practise with this.")
            exec { player, _ -> if (!hasVessel(player)) addItemOrDrop(player, Q.VESSEL) }
            item(Item(Q.VESSEL), "Lubufu hands you a Karambwan vessel.")
            player("Thank you so much.")
            npc(ChatAnim.ANGRY, "Don't mention it. I mean that.")
        label("end")
    }
}
