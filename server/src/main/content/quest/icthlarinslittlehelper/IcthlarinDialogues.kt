package content.quest.icthlarinslittlehelper

import content.data.Quests
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.BAG_OF_SALT
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.BUCKET_OF_SAP
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.COINS
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.COMPLETE
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FREED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.HAVE_SYMBOL
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.HOLY_SYMBOL
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.JAR_RETURNED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.LEAVE_CHAMBER
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.LINEN
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.PILE_OF_SALT
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.POSSESSED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.PREPARE
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.PRIEST_DEAD
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.RETURN_JAR
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.SEE_PRIEST
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.SEE_SPHINX
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.SPHINX_TOKEN
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.STARTED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.TINDERBOX
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.WATERSKIN_4
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.WILLOW_LOGS
import content.quest.therestlessghost.RestlessGhost
import content.skill.summoning.Pet
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item

/*
 * Talk-to dialogues of Icthlarin's Little Helper. The quest has no 2004 script and the live game's transcript cannot
 * be reached from here, so the lines are written from the 2009 wiki's walkthrough and the OSRS quest helper: every
 * option label the helper names is kept exactly; the rest is faithful in content, not word for word.
 */

private fun has(player: Player, attr: String) = getAttribute(player, attr, false)

private fun hasAmulet(player: Player) = intArrayOf(IcthlarinsLittleHelper.CATSPEAK_AMULET, 6544).any {
    inInventory(player, it) || inEquipment(player, it) || inBank(player, it)
}

/** A wrong answer: the Sphinx keeps the cat that is following you (as its pet item, growth and all) until a right one. */
fun keepCat(player: Player) {
    val pet = player.familiarManager.familiar as? Pet ?: return
    setAttribute(player, IcthlarinsLittleHelper.ATTR_SPHINX_CAT, pet.itemId)
    player.familiarManager.dismiss()
}

fun returnCat(player: Player) {
    val item = getAttribute(player, IcthlarinsLittleHelper.ATTR_SPHINX_CAT, 0)
    if (item == 0) return
    removeAttribute(player, IcthlarinsLittleHelper.ATTR_SPHINX_CAT)
    addItemOrDrop(player, item)
    sendMessage(player, "The Sphinx returns your cat.")
}

class WandererDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            loadLabel(player, when {
                stage == 0 && !isQuestComplete(player, Quests.GERTRUDES_CAT) -> "stranger"
                stage == 0 && !IcthlarinsLittleHelper.hasCat(player) -> "no_cat"
                stage == 0 -> "start"
                stage == STARTED -> "supplies"
                else -> "after"
            })
        }

        label("stranger")
            player("Good day, wanderer.")
            npc("Hello to you too, adventurer. The desert is no place to stand and talk. Leave me to my journey.")

        label("no_cat")
            player("Good day, wanderer.")
            npc("Hello to you too, adventurer. I am travelling south, to the cities of the Menaphites, though they have barred their gates to everyone.")
            npc("I have nothing to offer a traveller who walks alone.")
            line("She seems to be looking for something at your heels. Perhaps she would", "say more if you had a cat with you.")

        label("start")
            player("Good day, wanderer.")
            npc(ChatAnim.AFRAID, "Hello to you too, adven... Aargh! What is that thing doing here? Get it away from me!")
            player(ChatAnim.ASKING, "What, my cat?")
            npc(ChatAnim.DISGUSTED, "Yes, that vile creature! Keep it back and I may have something to tell you. Do you want to hear about Sophanem, the city of the dead?")
            options(
                DialogueOption("yes", "Yes."),
                DialogueOption("no", "No.")
            )

        label("no")
            npc(ChatAnim.ANNOYED, "Then take your animal and go.")

        label("yes")
            npc(ChatAnim.SUSPICIOUS, "The Menaphites have shut their gates, but I know a way in. First, though: that cat. Pick it up and keep it away from me.")
            options(
                DialogueOption("why", "Why? What's your problem with it?"),
                DialogueOption("no", "I'd rather not. Goodbye.", "I'd rather not. Goodbye.")
            )

        label("why")
            npc(ChatAnim.WORRIED, "I... have an allergy. A terrible one. Cats and I do not share the same ground. Now, will you hear what I need?")
            line("You scoop your cat up out of the Wanderer's sight.")
            npc(ChatAnim.FRIENDLY, "Better. I have walked a long way and my supplies are gone. Bring me a tinderbox and a full waterskin and I will show you the secret way into Sophanem.")
            options(
                DialogueOption("accept", "Ok I'll get your supplies."),
                DialogueOption("no", "Find them yourself.")
            )

        label("accept")
            exec { player, _ -> if (!startQuest(player, Quests.ICTHLARINS_LITTLE_HELPER)) loadLabel(player, "end") }
            npc(ChatAnim.ANNOYED, "Good. A tinderbox and a full waterskin. Do not keep me waiting, and keep that cat away.")

        label("supplies")
            npc(ChatAnim.ASKING, "Do you have my supplies? A tinderbox and a full waterskin.")
            exec { player, _ ->
                if (!inInventory(player, TINDERBOX) || !inInventory(player, WATERSKIN_4)) loadLabel(player, "not_yet")
            }
            options(
                DialogueOption("give", "Yes. I have them all here."),
                DialogueOption("not_yet", "Not yet.", skipPlayer = true)
            )

        label("not_yet")
            player("Not yet.")
            npc("A tinderbox and a full waterskin, with all four drinks in it. Come back when you have both.")

        label("give")
            exec { player, _ ->
                if (!removeItemsIfPlayerHasEnough(player, Item(TINDERBOX), Item(WATERSKIN_4))) loadLabel(player, "not_yet")
            }
            line("You hand the Wanderer the tinderbox and the waterskin.")
            exec { player, _ -> IcthlarinListeners.hypnotise(player) }

        label("after")
            exec { player, _ -> if (IcthlarinsLittleHelper.stage(player) > POSSESSED) loadLabel(player, "gone") }
            player(ChatAnim.ANGRY, "What did you do to me?")
            npc(ChatAnim.SUSPICIOUS, "Do? I showed you the way into Sophanem, as I promised. If you cannot remember the journey, that is hardly my fault.")

        label("gone")
            line("There is nobody here.")

        label("end")
            line("You are not ready for this journey yet.")
    }
}

class SphinxDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            val kept = getAttribute(player, IcthlarinsLittleHelper.ATTR_SPHINX_CAT, 0) != 0
            loadLabel(player, when {
                kept -> "kept"
                !IcthlarinsLittleHelper.hasCat(player) -> "no_cat"
                stage >= COMPLETE && !hasAmulet(player) -> "amulet"
                stage < SEE_SPHINX -> "early"
                stage == SEE_SPHINX -> "help"
                stage == SEE_PRIEST && !has(player, IcthlarinsLittleHelper.ATTR_TOKEN_GIVEN) && !inInventory(player, SPHINX_TOKEN) -> "another"
                else -> "later"
            })
        }

        label("no_cat")
            npc(ChatAnim.ANNOYED, "I do not speak with those who walk without a cat. Come back in better company.")

        label("early")
            npc("Greetings, little one, and greetings to your companion. I have nothing to say to you yet.")

        label("later")
            npc("Your companion looks well. Treat it kindly.")

        label("kept")
            npc("Your cat is content here with me, little one. Answer my riddle and it walks home with you.")
            exec { player, _ -> loadLabel(player, "riddle") }

        label("amulet")
            npc("Your companion tells me you have lost the amulet that lets you hear it. Careless, but it asks me to forgive you. Take another.")
            exec { player, _ -> addItemOrDrop(player, IcthlarinsLittleHelper.CATSPEAK_AMULET) }
            item(Item(IcthlarinsLittleHelper.CATSPEAK_AMULET), "The Sphinx gives you a catspeak amulet.")

        label("another")
            npc(ChatAnim.ANNOYED, "You have lost my token? Careless. Your cat vouches for you, so take another.")
            exec { player, _ -> addItemOrDrop(player, SPHINX_TOKEN) }
            item(Item(SPHINX_TOKEN), "The Sphinx gives you another token.")

        label("help")
            npc(ChatAnim.FRIENDLY, "Greetings, little one, and greetings to your companion. What brings you before me?")
            options(
                DialogueOption("need", "I need help."),
                DialogueOption("bye", "Nothing. Goodbye.")
            )

        label("bye")
            npc("Then walk on.")

        label("need")
            player(ChatAnim.WORRIED, "I woke up outside the pyramid with a canopic jar. I think I stole it, but I can't remember doing it, and I can't put it down.")
            npc("The High Priest must hear of this, but he will not listen to a stranger. I could give you a token to show him. First you will answer a riddle. Answer well and the token is yours. Answer badly and your cat stays with me.")
            options(
                DialogueOption("riddle", "Okay, that sounds fair."),
                DialogueOption("bye", "No, I'm not risking my cat.")
            )

        label("riddle")
            npc(ChatAnim.ASKING, "A husband and a wife have six sons. Each son has a sister. How many people are in the family?")
            options(
                DialogueOption("wrong", "8."),
                DialogueOption("nine", "9."),
                DialogueOption("wrong", "14."),
                DialogueOption("wrong", "15.")
            )

        label("nine")
            npc(ChatAnim.ASKING, "Are you sure of your answer?")
            options(
                DialogueOption("right", "Totally positive."),
                DialogueOption("riddle", "Let me think again.")
            )

        label("wrong")
            exec { player, _ -> keepCat(player) }
            npc(ChatAnim.ANGRY, "That is not the answer, and a bargain is a bargain. Your cat stays with me. It will be well looked after; come back when you can count.")
            line("Your cat pads over to the Sphinx and curls up between her paws.")

        label("right")
            npc(ChatAnim.HAPPY, "Nine it is: the husband, the wife, six sons and the one sister they share. I keep my bargains: what is yours is yours, and if the High Priest has not yet heard you, my token will make him listen.")
            exec { player, _ ->
                returnCat(player)
                if (IcthlarinsLittleHelper.stage(player) != SEE_SPHINX) loadLabel(player, "cat_back")
            }
            exec { player, _ ->
                addItemOrDrop(player, SPHINX_TOKEN)
                IcthlarinsLittleHelper.setStage(player, SEE_PRIEST)
            }
            item(Item(SPHINX_TOKEN), "The Sphinx gives you a token.")

        label("cat_back")
            line("Your cat stretches, yawns and strolls back to you.")
    }
}

class HighPriestDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            loadLabel(player, when {
                stage < SEE_PRIEST -> "stranger"
                stage == SEE_PRIEST -> if (has(player, IcthlarinsLittleHelper.ATTR_TOKEN_GIVEN) || inInventory(player, SPHINX_TOKEN)) "token" else "no_token"
                stage < JAR_RETURNED -> "return_jar"
                stage == JAR_RETURNED -> "returned"
                stage == PREPARE -> "prepare"
                stage == HAVE_SYMBOL -> "symbol"
                stage < FREED -> "ceremony"
                stage == FREED -> "finish"
                else -> "complete"
            })
        }

        label("stranger")
            npc(ChatAnim.ANNOYED, "I have no time for strangers. The city is closed and Icthlarin's work will not wait.")

        label("no_token")
            npc(ChatAnim.ANNOYED, "I have no time for strangers. If the Sphinx vouched for you I might listen.")

        label("token")
            exec { player, _ ->
                removeItem(player, SPHINX_TOKEN)
                setAttribute(player, IcthlarinsLittleHelper.ATTR_TOKEN_GIVEN, true)
            }
            npc(ChatAnim.ASKING, "The Sphinx's token. Then I will hear you. What do you want of the High Priest of Icthlarin?")
            player(ChatAnim.WORRIED, "I woke outside the pyramid with this canopic jar. I think I took it from inside, but I can't remember how.")
            npc(ChatAnim.EXTREMELY_SHOCKED, "By Icthlarin! Those are the remains of Klenter, who was High Priest before me. Without them he cannot make his journey to the afterlife, and his ghost will wander the city.")
            npc(ChatAnim.WORRIED, "You must put the jar back in the burial chamber where you found it. The dead of the pyramid do not rest easily: take your cat. The cat is sacred here, and its company will see you through.")
            exec { player, _ -> IcthlarinsLittleHelper.setStage(player, RETURN_JAR) }

        label("return_jar")
            npc("Take Klenter's remains back to the burial chamber in the pyramid, and take your cat with you.")

        label("returned")
            player(ChatAnim.HAPPY, "I've put the canopic jar back in the burial chamber.")
            npc(ChatAnim.HAPPY, "Icthlarin be praised. But Klenter's burial was interrupted, and it must be done again before he can rest. Will you help us prepare the ceremony?")
            options(
                DialogueOption("sure", "Sure, no problem."),
                DialogueOption("refuse", "I've done enough.")
            )

        label("refuse")
            npc(ChatAnim.ANNOYED, "You carried the jar out. I think you owe Klenter a little more than that.")

        label("sure")
            exec { player, _ -> IcthlarinsLittleHelper.setStage(player, PREPARE) }
            npc("The Embalmer, south of this temple, needs supplies to preserve the body. The Carpenter, in the east of the city, must make a holy symbol for the sarcophagus. See what each of them needs.")

        label("prepare")
            npc("Help the Embalmer, south of here, and the Carpenter in the east of the city. When both are ready the Carpenter will give you the holy symbol.")

        label("symbol")
            npc("You have the holy symbol? Then bring it to the east chamber of the pyramid. We will begin the ceremony there.")

        label("ceremony")
            npc("We will speak in the pyramid.")

        label("finish")
            player(ChatAnim.HAPPY, "It's over. Icthlarin himself broke the Wanderer's hold on me.")
            npc(ChatAnim.HAPPY, "Then the Devourer has lost, and Klenter has made his journey. Sophanem owes you a great deal, and so do its cats.")
            npc(ChatAnim.FRIENDLY, "Take this amulet. Wear it and you will understand what your cat has been trying to tell you all this time. The city is open to you.")
            exec { player, _ -> finishQuest(player, Quests.ICTHLARINS_LITTLE_HELPER) }

        label("complete")
            npc("Icthlarin watch over you, friend of Sophanem.")
            exec { player, _ -> loadLabel(player, "done") }

        label("done")
            line("The High Priest returns to his prayers.")
    }
}

/** The High Priest at the ceremony table in the east chamber, once the Possessed Priest is dead. */
class HighPriestCeremonyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            loadLabel(player, when {
                stage < PRIEST_DEAD -> "fight"
                stage == PRIEST_DEAD -> "thanks"
                else -> "go"
            })
        }

        label("fight")
            npc(ChatAnim.PANICKED, "The Devourer has him! Strike the priest down before she takes us all!")

        label("thanks")
            npc(ChatAnim.HAPPY, "She is gone, and our brother is himself again. You fought the Devourer's puppet for us after all you did under her spell.")
            player(ChatAnim.GUILTY, "I put an unholy symbol in this room. I remember it now.")
            npc("And you brought the holy one to undo it. Go now: the ceremony must be finished by priests alone. Come to me in the temple afterwards.")
            exec { player, _ -> IcthlarinsLittleHelper.setStage(player, LEAVE_CHAMBER) }

        label("go")
            npc("Leave us to finish the ceremony. Come to me in the temple.")
    }
}

class EmbalmerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            loadLabel(player, when {
                stage < PREPARE -> "busy"
                stage == PREPARE && !IcthlarinsLittleHelper.embalmerDone(player) -> "needs"
                stage >= COMPLETE -> "trade_hint"
                else -> "ready"
            })
        }

        label("busy")
            npc("Mind the jars. Unless you have a body for me, I'm busy.")

        label("needs")
            exec { player, _ -> setAttribute(player, IcthlarinsLittleHelper.ATTR_MET_EMBALMER, true) }
            npc(ChatAnim.FRIENDLY, "The High Priest sent you? Good. I can't preserve Klenter without linen to wrap him, salt to dry him and a bucket of sap to seal him.")
            exec { player, _ ->
                var given = false
                if (!has(player, IcthlarinsLittleHelper.ATTR_LINEN) && removeItem(player, LINEN)) {
                    setAttribute(player, IcthlarinsLittleHelper.ATTR_LINEN, true); given = true
                }
                if (!has(player, IcthlarinsLittleHelper.ATTR_SALT) && (removeItem(player, PILE_OF_SALT) || removeItem(player, BAG_OF_SALT))) {
                    setAttribute(player, IcthlarinsLittleHelper.ATTR_SALT, true); given = true
                }
                if (!has(player, IcthlarinsLittleHelper.ATTR_SAP) && removeItem(player, BUCKET_OF_SAP)) {
                    setAttribute(player, IcthlarinsLittleHelper.ATTR_SAP, true); given = true
                }
                loadLabel(player, when {
                    IcthlarinsLittleHelper.embalmerDone(player) -> "all"
                    given -> "some"
                    else -> "where"
                })
            }

        label("where")
            npc("Raetul sells linen in the east of the city. Salt you can buy by the bag from a Slayer master, or dry out a bucket of water from the lake north of the city in the sun trap in the south-east corner. Sap comes from an evergreen: a knife and a bucket will get it.")

        label("some")
            line("You hand over what you have.")
            npc("Thank you. Bring me the rest when you have it: the job takes linen, salt and a bucket of sap, and I can't start without all three.")

        label("all")
            line("You hand over what you have.")
            npc(ChatAnim.HAPPY, "Linen, salt and sap. That's everything. Klenter will be ready for the ceremony. See the Carpenter about the holy symbol if you haven't.")

        label("ready")
            npc("I have everything I need, thank you. The Carpenter in the east of the city makes the holy symbol.")

        label("trade_hint")
            npc("There's always another body. If you come by buckets of sap, I'll pay 30 coins a bucket.")
    }
}

class CarpenterDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            loadLabel(player, when {
                stage < PREPARE -> "busy"
                stage >= COMPLETE -> "trade_hint"
                stage > HAVE_SYMBOL -> "made"
                stage == HAVE_SYMBOL -> if (inInventory(player, HOLY_SYMBOL)) "made" else "another"
                !IcthlarinsLittleHelper.embalmerDone(player) -> "embalmer_first"
                has(player, IcthlarinsLittleHelper.ATTR_LOGS) -> "give_symbol"
                has(player, IcthlarinsLittleHelper.ATTR_MET_CARPENTER) -> "logs"
                else -> "ask"
            })
        }

        label("busy")
            npc("Watch the shavings. I've a city's worth of coffins to make.")

        label("embalmer_first")
            npc("A holy symbol for Klenter? See the Embalmer first, south of the temple. No sense carving for a body that isn't ready.")

        label("ask")
            player(ChatAnim.ASKING, "The High Priest needs a holy symbol for Klenter's sarcophagus.")
            npc(ChatAnim.THINKING, "He would. Trouble is, a holy symbol wants willow, and willow doesn't grow in the desert. Bring me some willow logs and I'll carve it.")
            options(
                DialogueOption("wood", "Alright, I'll get the wood for you."),
                DialogueOption("later", "Maybe later.")
            )

        label("later")
            npc("Klenter isn't going anywhere.")

        label("wood")
            exec { player, _ ->
                setAttribute(player, IcthlarinsLittleHelper.ATTR_MET_CARPENTER, true)
                if (inInventory(player, WILLOW_LOGS)) loadLabel(player, "logs")
            }
            npc("Willow, mind. Nothing else will do.")

        label("logs")
            exec { player, _ ->
                if (!removeItem(player, WILLOW_LOGS)) loadLabel(player, "no_logs")
                else setAttribute(player, IcthlarinsLittleHelper.ATTR_LOGS, true)
            }
            line("You give the Carpenter the willow logs.")
            npc(ChatAnim.HAPPY, "That's good willow. Give me a moment with it and ask me again.")

        label("no_logs")
            npc("I still need those willow logs.")

        label("give_symbol")
            npc(ChatAnim.HAPPY, "There. One holy symbol, as fine as any in the pyramid. Take it to the High Priest's ceremony in the east chamber.")
            exec { player, _ ->
                addItemOrDrop(player, HOLY_SYMBOL)
                IcthlarinsLittleHelper.setStage(player, HAVE_SYMBOL)
            }
            item(Item(HOLY_SYMBOL), "The Carpenter gives you a holy symbol.")

        label("another")
            npc(ChatAnim.ANNOYED, "Lost it? Lucky for you I kept the offcuts. Here.")
            exec { player, _ -> addItemOrDrop(player, HOLY_SYMBOL) }
            item(Item(HOLY_SYMBOL), "The Carpenter gives you another holy symbol.")

        label("made")
            npc("The symbol's made. The rest is priests' work.")

        label("trade_hint")
            npc("Good to see you. If you've willow logs to spare, I'll pay 40 coins a log.")
    }
}

/** Raetul sells one sheet of linen for 30 coins. */
class RaetulDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "Finest linen in Sophanem! Thirty coins a sheet. Would you like one?")
        options(
            DialogueOption("buy", "Yes, please."),
            DialogueOption("no", "No, thank you.")
        )

        label("buy")
            exec { player, _ ->
                if (!inInventory(player, COINS, 30)) loadLabel(player, "poor")
                else if (freeSlots(player) < 1 && amountInInventory(player, COINS) > 30) loadLabel(player, "full")
                else if (removeItem(player, Item(COINS, 30))) addItemOrDrop(player, LINEN)
            }
            npc(ChatAnim.HAPPY, "Thank you, come again!")

        label("poor")
            npc("Thirty coins, friend. Linen doesn't weave itself.")

        label("full")
            npc("You've no room to carry it.")

        label("no")
            npc("Suit yourself.")
    }
}

/** Selling to the Embalmer (sap, 30 each) and the Carpenter (willow logs, 40 each) once the quest is done. */
class SophanemBuyerDialogue(private val item: Int, private val price: Int, private val noun: String) : DialogueLabeller() {
    private fun sell(player: Player, amount: Int) {
        val n = minOf(amount, amountInInventory(player, item))
        if (n > 0 && removeItem(player, Item(item, n))) {
            addItemOrDrop(player, COINS, n * price)
            sendMessage(player, "You sell $n $noun for ${n * price} coins.")
        }
    }

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                !isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER) -> "closed"
                !inInventory(player, item) -> "none"
                else -> "sell"
            })
        }

        label("closed")
            npc("I've nothing to trade with a stranger.")

        label("none")
            npc("I pay $price coins each for $noun. Bring me some.")

        label("sell")
            npc("I pay $price coins each for $noun. How many will you sell?")
            options(
                DialogueOption("s1", "1", skipPlayer = true),
                DialogueOption("s5", "5", skipPlayer = true),
                DialogueOption("s10", "10", skipPlayer = true),
                DialogueOption("s20", "20", skipPlayer = true)
            )

        label("s1")
            exec { player, _ -> sell(player, 1) }
            npc("A pleasure.")
        label("s5")
            exec { player, _ -> sell(player, 5) }
            npc("A pleasure.")
        label("s10")
            exec { player, _ -> sell(player, 10) }
            npc("A pleasure.")
        label("s20")
            exec { player, _ -> sell(player, 20) }
            npc("A pleasure.")
    }
}

class KlenterDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (!RestlessGhost.wearsGhostspeak(player)) loadLabel(player, "woo") }
        npc(ChatAnim.FURIOUS, "You! Thief! Grave robber! That's me you've got in that jar, you know. Some of me, anyway.")
        player(ChatAnim.WORRIED, "I don't remember taking it. I just woke up here.")
        npc(ChatAnim.ANGRY, "A likely story. I was High Priest of this city, and now I can't even get into my own afterlife. Put me back where you found me!")

        label("woo")
            npc(ChatAnim.FURIOUS, "Wooo wooo wooooo!")
            line("The ghost seems furious with you. A ghostspeak amulet would tell you why.")
    }
}

class SophanemPriestDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Icthlarin guide you. If you have business here, the High Priest is the one to see.")
    }
}

class SiamunDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.WORRIED, "The plagues, the closed gates, and now strangers in the city. Mind where you tread.")
    }
}
