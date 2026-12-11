package content.quest.fairytale

import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

/*
 * Talk-to dialogues of Fairytale I. There is no 2004 script for this quest and the OSRS wiki's transcript could not be
 * fetched from the build machine, so these lines are written from the transcript's outline and the walkthrough: every
 * branch, fact, name and joke is the quest's, the wording is not Jagex's word for word.
 */

const val GODFATHER = 3304
const val SLIM_LOUIE = 3305
const val FAT_ROCCO = 3306
const val FAIRY_NUFF = 4434
const val GATEKEEPER = 3321

/** Hands the conversation to the NPC's ordinary dialogue once this one has closed. */
fun ordinaryDialogue(player: Player, npc: NPC) {
    runTask(player, 1) { player.dialogueInterpreter.open(npc.id, npc) }
}

/** Martin the Master Gardener: the skillcape (his old dialogue), and both Fairytale quests. */
class MartinDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("cape", "Ask about the Skillcape of Farming.", skipPlayer = true),
            DialogueOption("quest", "Ask about the quest.", skipPlayer = true)
        )

        label("cape")
            exec { player, npc -> ordinaryDialogue(player, npc) }

        label("quest")
            exec { player, _ ->
                val one = FairytaleI.stage(player)
                val two = FairytaleII.stage(player)
                loadLabel(player, when {
                    one == 0 -> if (isQuestComplete(player, Quests.LOST_CITY) && isQuestComplete(player, Quests.NATURE_SPIRIT)) "begin" else "not_ready"
                    one == FairytaleI.STARTED -> when {
                        FairytaleI.asked(player).size >= 5 -> "all_five"
                        FairytaleI.asked(player).size > getAttribute(player, FairytaleI.ATTR_REPORTED, 0) -> "theory"
                        else -> "not_yet"
                    }
                    one < FairytaleI.COMPLETE -> "go_on"
                    two >= FairytaleII.COMPLETE -> "after_two"
                    two > 0 -> "two_started"
                    getAttribute(player, FairytaleI.ATTR_MARTIN_PLANTED, 0L) == 0L -> "two_plant"
                    !FairytaleListeners.martinReady(player) -> "two_wait"
                    !FairytaleII.meetsRequirements(player) -> "two_levels"
                    else -> "two_begin"
                })
            }

        label("not_ready")
            player("Hello.")
            npc("I can't chat now, I have too many things to worry about. Come back when you know your way around Zanaris and the swamps of Mort Myre.")

        label("begin")
            player("Hello.")
            npc("I can't chat now, I have too many things to worry about.")
            options(
                DialogueOption("help", "Anything I can help with?"),
                DialogueOption("sort", "Oh dear. I hope you can sort them out by yourself.")
            )
        label("sort")
            npc("I'm not sure that I can, but I have to try.")
        label("help")
            npc("Well, I could do with some help, as it happens.")
            player("Why don't you tell me about your problems?")
            npc("It all started about a month ago. I grow roses, you see, and a finer bloom you never did see...")
            player("You're getting sidetracked.")
            npc("Sorry. Well, a month ago the yield from my prize rose bushes dropped a little. I feared Crown Gall, which can be the death of a Mister Lincoln.")
            player("Who is Mister Lincoln?")
            npc("It's the variety of rose I specialise in. But there were no other signs of disease, and then the yield of nearly everything I grow went down as well.")
            npc("The other gardeners I know say the same. Vegetable patches give less, bushes bear fewer berries, and everything catches disease more easily.")
            exec { player, _ -> loadLabel(player, if (getStatLevel(player, Skills.FARMING) > 1) "farmer" else "no_farmer") }
        label("no_farmer")
            npc("If you took more of an interest in farming you would have noticed it yourself.")
            goto("offer")
        label("farmer")
            npc("Have you not noticed your own crops giving less than they did?")
            goto("offer")
        label("offer")
            line("You will need to defeat a level 111 Tanglefoot to finish this quest.")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start the Fairytale I - Growing Pains quest?"
            )
        label("no")
            player("I don't think that's something I can help with. Good luck.")
        label("yes")
            player("What do you want me to do?")
            npc("Find out what is causing it, and put it right.")
            player("Where should I start?")
            npc("Talk to the other members of the Group of Advanced Gardeners: the farmers who watch over the crop patches. Ask a few of them what they think.")
            exec { player, _ -> startQuest(player, Quests.FAIRYTALE_I_GROWING_PAINS) }

        label("not_yet")
            npc("Have you spoken to the other members of the Gardening Group?")
            player("Not enough of them yet.")
            npc("Then please hurry. Soon I won't be able to feed my thirteen children.")

        label("theory")
            exec { player, _ ->
                val heard = getAttribute(player, FairytaleI.ATTR_REPORTED, 0)
                setAttribute(player, FairytaleI.ATTR_REPORTED, FairytaleI.asked(player).size)
                loadLabel(player, "theory_$heard")
            }
        label("theory_0")
            player("One of your gardeners says there hasn't been enough rain: the rivers are low.")
            npc("That can't be it. It never rains on the farming patches at all. Why do you think we water the crops?")
            player("I hadn't thought of that.")
            npc("Speak to some of the other members.")
        label("theory_1")
            player("We need to stop the insects. They are eating all the crops.")
            npc("A good thought, but I spray insecticide every week. That is not the problem. Ask the others.")
        label("theory_2")
            player("One gardener blames adventurers for digging up the patches. But the plots are common land: we have as much right to")
            player("grow plants here!")
            npc("You're quite right, and I never said adventurers were the problem. Some of the Group's income is from watching crops for them. No, it is something else.")
        label("theory_3")
            player("The seasons are confused: late summers, early winters. I can't do much about that.")
            npc("I have noticed it too, but that alone would not hurt the crops this badly. Look elsewhere.")
            player("Ha!")
            npc("What is funny? These are serious problems.")
            player("Of course. I'll find out what is wrong.")

        label("all_five")
            npc("How are you getting on?")
            player("I'm a little worried about the sort of people you let into your group.")
            npc("Why?")
            player("So far their theories run from the weather changing to fairies.")
            npc("Fairies... now that makes sense. They look after everything that grows. You should go and talk to a fairy.")
            player("And which flower should I look under to find one?")
            npc("I don't know. But I hear adventurers in the swamp near Lumbridge have a way in to where they live. Don't mention my name: they like to keep it secret.")
            player("I've already met those adventurers.")
            exec { player, _ -> FairytaleI.setStage(player, FairytaleI.SEE_FAIRIES) }

        label("go_on")
            npc("Have you found out what the fairies are doing to my crops?")
            player("I'm working on it.")
            npc("Please hurry. Thirteen children, remember.")

        label("two_plant")
            player("The Fairy Queen's magic has been returned. A Tanglefoot had taken her secateurs: I killed it and gave them to the Fairy Godfather.")
            npc("Fairies. Well, we shall see. I'll plant some seeds, and when something has grown I'll give you the reward I promised.")
            player("I'll come back when your crops have grown, then.")
            npc("Goodbye.")
            exec { player, _ -> setAttribute(player, FairytaleI.ATTR_MARTIN_PLANTED, platform.clock.GameClock.millis()) } // academy: game clock
        label("two_wait")
            player("Have your vegetables grown yet?")
            npc("Don't be so impatient! Things take time to grow. Come back later, or go and grow something yourself.")
        label("two_levels")
            player("Have your vegetables grown yet?")
            npc("They are dying faster than ever. But this is beyond you for now: come back with Thieving 40, Farming 49 and Herblore 57.")
        label("two_begin")
            player("You must be the slowest gardener in the land. Have your crops grown yet?")
            npc("Grown? More of my plants are dying than before! Your so-called solution did nothing.")
            player("But the secateurs went back to the Godfather. Everything should be growing again.")
            npc("I never believed that story about fairies. When people go hungry, it is you they will blame.")
            options(
                DialogueOption("two_yes", "Yes.", skipPlayer = true),
                DialogueOption("two_no", "No.", skipPlayer = true),
                title = "Start the Fairytale II - Cure a Queen quest?"
            )
        label("two_no")
            player("I've done enough. You can sort it out yourself.")
        label("two_yes")
            player("I suppose I'd better go and see what the problem is then.")
            exec { player, _ -> startQuest(player, Quests.FAIRYTALE_II_CURE_A_QUEEN) }
        label("two_started")
            npc("The crops are still failing and the food stores are running low. I need this fixed, and fast.")
            player("I'm working on it.")
            npc("Then hurry. Things are getting dire.")
        label("after_two")
            player("The Fairy Queen is awake again.")
            npc("So you say. Come back once my crops are grown and we'll talk about that reward.")
    }
}

/** A farmer who watches patches, asked whether he or she is in the Group of Advanced Gardeners. */
class GardenerDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("gag", "Are you a member of the Group of Advanced Gardeners?"),
            DialogueOption("other", "I'd like to talk about something else.", skipPlayer = true)
        )
        label("other")
            exec { player, npc -> ordinaryDialogue(player, npc) }
        label("gag")
            npc("I am. Why do you ask?")
            player("Martin the Master Gardener has asked me to find out why the crops are failing.")
            exec { player, npc ->
                val asked = FairytaleI.asked(player)
                when {
                    npc.id in asked -> loadLabel(player, "again")
                    asked.size >= 5 -> loadLabel(player, "done")
                    else -> {
                        setAttribute(player, FairytaleI.ATTR_ASKED, (asked + npc.id).joinToString(","))
                        loadLabel(player, "theory_${asked.size}")
                    }
                }
            }
        label("again")
            npc("I've already told you everything I suspect.")
        label("done")
            npc("I don't think the crops ARE failing. Now leave me alone.")
        label("theory_0")
            npc("Martin sent you, did he? It's simple: there hasn't been enough rain. Look how low the rivers are.")
            npc("Can you make it rain?")
            player("No.")
            npc("Then you'll have a hard time solving this until you can.")
        label("theory_1")
            npc("Insects. Stop the insects eating the crops and we'd have the best yield there has ever been.")
        label("theory_2")
            npc("Isn't it obvious? You adventurers keep digging up our crops and planting your own on our patches.")
            npc("You should have a word with your adventurer friends about their manners.")
            player("They're not my friends. I've never met most of them.")
            npc("You all know each other. You probably meet in some secret guild to think up ways to annoy gardeners.")
            player("There is a Heroes' Guild, but it isn't like that...")
            npc("So you admit it! You should be ashamed.")
            player("I give up.")
        label("theory_3")
            npc("The seasons are out of whack. Summer comes earlier every year and is gone before you know it.")
            npc("Find out what is upsetting the seasons and you'll have the cause of the bad harvests.")
            player("What could mix up the seasons?")
            npc("I don't know. But find that out and you'll be at the root of it.")
        label("theory_4")
            npc("I can see from your face you've already asked the others. What did they tell you?")
            player("You're a bunch of loonies. One says rain, one says insects, one says the seasons are confused...")
            npc("And what if they are all right?")
            player("How can they all be right?")
            npc("Fairies. The fairies look after everything natural, from the weather to the seasons.")
            player("Another crackpot theory.")
            npc("I'm serious. Think it through.")
            player("Right, well thanks for your input. I'll think it over.")
    }
}

/** The Fairy Godfather on the Queen's throne, for both quests. */
class GodfatherDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val one = FairytaleI.stage(player)
            val two = FairytaleII.stage(player)
            loadLabel(player, when {
                one == FairytaleI.SEE_FAIRIES -> "first"
                one == FairytaleI.GOT_SECATEURS && inInventory(player, Items.QUEENS_SECATEURS_7410) -> "finish"
                one < FairytaleI.COMPLETE -> "busy"
                two in FairytaleII.STARTED until FairytaleII.PERMISSION -> "two"
                two >= FairytaleII.PERMISSION && two < FairytaleII.COMPLETE -> "two_search"
                else -> "busy"
            })
        }

        label("busy")
            npc(FAT_ROCCO, "Da Boss is busy. He ain't got no time for humans. Scram!")

        label("first")
            player("Who are you? Where's the Fairy Queen? What's going on? And where has her throne gone?")
            npc("Hey, hey, slow down. Whicha one you wanna me to answer first?")
            goto("menu")
        label("menu")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("queen", "Where's the Fairy Queen?"),
                DialogueOption("going_on", "What's going on here?"),
                DialogueOption("throne", "Where's the Fairy Queen's throne gone?"),
                DialogueOption("bye", "That's all, thanks.")
            )
        label("who")
            npc("I'ma da Fairy Godfather.")
            player("...?")
            npc("You no hear of me? No matter. Is there anything else?")
            goto("menu")
        label("going_on")
            npc("What'sa going on is I'm trying to run da fairy kingdom, and an irritating adventurer is asking me questions.")
            player("That's not what I meant.")
            npc("Thatsa the question I answer. Anything else?")
            goto("menu")
        label("throne")
            npc("I am here, da Queen is not. My chair is here, her throne is not. Anything else? I'ma busy fairy.")
            goto("menu")
        label("bye")
            npc("If there's anything else I can do for you while you visit Zanaris... please don't bother me.")
        label("queen")
            npc("Ah, itsa tragedy. Da Queen Bee, she'sa seek.")
            player("Sick? What happened?")
            npc("A tragedy, in one so young. Tell me, how much you know about us fairy folk?")
            player("Not much.")
            npc("Zanaris, shesa nexus of many worlds, and da Queen Bee is guardian of alla da folk here.")
            npc("When a Tanglefoot comes, da Queen goes to da grove by da Cosmic Temple to kill it. Something goes wrong. She'sa hurt, and now she's in a magic sleep. Fairy Nuff, she looks after her.")
            player("Then I'll go and see her. Goodbye.")
            npc("Goodbye. And a word of advice: while you in Zanaris, be careful not to make trouble for da folk.")
            player("What do you mean by that?")
            exec { player, _ -> FairytaleI.setStage(player, FairytaleI.SEE_NUFF) }

        label("finish")
            npc("Ah, itsa you. I'ma glad to see you: I worry da Tanglefoot kills you too.")
            player("I managed to kill it.")
            npc("Bravo! Da folk owe you plenty. And da Queen's magic, you get it back?")
            player("I found her enchanted secateurs. Her missing magic must be in them.")
            npc("Grazie. I give them to da healing fairy, and soon da Queen Bee is strong again.")
            exec { player, _ ->
                if (removeItem(player, Item(Items.QUEENS_SECATEURS_7410))) finishQuest(player, Quests.FAIRYTALE_I_GROWING_PAINS)
            }

        label("two")
            options(
                DialogueOption("two_queen", "Where is the Fairy Queen?"),
                DialogueOption("two_fairies", "Where have all the fairies gone?"),
                DialogueOption("two_cert", "Do you know what these strange marks mean?", optionIf = { player, _ -> inInventory(player, Items.NUFFS_CERTIFICATE_9025) })
            )
        label("two_fairies")
            npc("Mosta da fairies, they out keeping things running. Itsa hard without da Queen Bee.")
        label("two_cert")
            npc("Itsa nice to see you learning to draw. Now I'ma busy.")
        label("two_queen")
            player("Fairy Nuff's grotto has been ransacked, and she and the Queen are missing!")
            npc("No! Itsa terrible! I organise a search party, I...")
            player("Calm down and think.")
            options(
                DialogueOption("two_whodunnit", "Do you have any idea who could have done this?"),
                DialogueOption("two_where", "Where could she have been taken to?")
            )
        label("two_whodunnit")
            npc("I gotta no idea. Everybody likes da Queen Bee.")
            player("That isn't very helpful.")
        label("two_where")
            npc("Whoever takes her musta gone through da fairy rings. They long gone by now.")
            player("Then I must go after them.")
            npc("Mosta da folk are away from Zanaris, so I letta you use da fairy rings. Talk to da co-ordinator, and promise you come back to me when you find da Queen. Yes?")
            options(
                DialogueOption("two_yes", "Yes, okay."),
                DialogueOption("two_refuse", "No, I'll rescue her myself.")
            )
        label("two_refuse")
            npc("Then you no use da fairy rings. Without me, you go nowhere.")
        label("two_yes")
            npc("Good. You gotta my permission. Go talk to da co-ordinator, she tells you how da rings work.")
            exec { player, _ ->
                FairytaleII.setStage(player, FairytaleII.PERMISSION)
                sendMessage(player, "You can now use the fairy rings, wielding a Dramen or Lunar staff.")
            }
        label("two_search")
            npc("You find da Queen yet?")
            player("Not yet.")
            npc("Then go look!")
    }
}

/** Fairy Nuff in her grotto, with the sleeping Queen. */
class NuffGrottoDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = FairytaleI.stage(player)
            loadLabel(player, when {
                stage == FairytaleI.SEE_NUFF -> "first"
                stage == FairytaleI.GOT_SECATEURS -> "won"
                stage in FairytaleI.SEE_ZANDAR until FairytaleI.COMPLETE ->
                    if (stage == FairytaleI.SEE_ZANDAR && !inInventory(player, Items.SYMPTOMS_LIST_7411)) "lost" else "wait"
                else -> "idle"
            })
        }
        label("idle")
            npc("I'm very busy. If you want to know something, talk to the Godfather.")
        label("wait")
            npc("Have you found out what ails the Queen? Please hurry.")
        label("lost")
            npc("Have you found out what ails the Queen?")
            player("I've lost the list of symptoms.")
            npc("Don't worry, I have a copy. Here.")
            exec { player, _ -> addItemOrDrop(player, Items.SYMPTOMS_LIST_7411) }
        label("won")
            player("I did it! I have the Fairy Queen's enchanted secateurs.")
            npc("Wonderful! Take them to the Godfather first, or he'll be cross. Come back and see me once the Queen is well: she will want to thank you.")
        label("first")
            npc("I'm very busy. If you want to know something, talk to the Godfather.")
            player("The Godfather sent me. I want to help find a cure for the Queen.")
            npc("Oh, I'm sorry, I didn't realise. Thank you! I have no idea what ails her. Are you a mighty healer?")
            player("No.")
            npc("A druid, then?")
            player("No.")
            npc("A shaman? A surgeon? A doctor, a medic, a nurse?")
            player("No, none of those.")
            npc("Then what are you?")
            player("I'm a mighty adventurer.")
            npc("A what?!")
            player("A mighty adventurer.")
            npc("I heard you. It's just not what I was expecting. Still... you may be just the person I need.")
            player("How?")
            npc("Did the Godfather tell you the Queen is in an enchanted sleep?")
            player("I only understood part of what he said.")
            npc("Shh! It doesn't pay to talk about the Godfather behind his back.")
            npc("The Queen was brought back from her battle with the Tanglefoot badly weakened, hardly able to fly. She grows weaker by the hour: the magic that is her life essence is slowly unravelling.")
            npc("Find a mage named Zandar Horfyre. He has studied magical illness. Take him this list of her symptoms and ask what ails her.")
            player("Where will I find him?")
            npc("He lives in the Dark Wizards' Tower near Falador these days. Please hurry!")
            exec { player, _ ->
                addItemOrDrop(player, Items.SYMPTOMS_LIST_7411)
                FairytaleI.setStage(player, FairytaleI.SEE_ZANDAR)
            }
    }
}

/** Zandar Horfyre at the top of the Dark Wizards' Tower, while he is needed. */
class ZandarDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("I need your help.")
        npc("Fool! You adventurers attack my brethren and then ask for help? I will not give it.")
        player("Fairy Nuff sent me.")
        npc("Nuff sent you?")
        player("The Fairy Queen is very ill. She fought a Tanglefoot and has not woken since.")
        npc("This is grave news. A Tanglefoot kills its victim outright, as a rule. I wonder...")
        exec { player, _ -> loadLabel(player, if (inInventory(player, Items.SYMPTOMS_LIST_7411)) "list" else "no_list") }
        label("no_list")
            player("I have a list of her symptoms, but not with me.")
            npc("I cannot diagnose without the symptoms. Find the list, or get another copy from Nuff.")
        label("list")
            player("I have a list of her symptoms.")
            npc("Let me see... yes. I think I know this. It is a slow discorporation of the ethereal body.")
            player("A what?")
            npc("A fairy's lifeforce is pure magic, as yours is your soul. Fairies are magic embodied.")
            player("And the Queen?")
            npc("She has lost most of her life essence. Either the Tanglefoot drained it, or she gave it up willingly, though I cannot think why she would.")
            player("So I must kill the Tanglefoot and get her essence back?")
            npc("Yes. But first find a necromancer named Malignius Mortifer. He fought a Tanglefoot once and can tell you how it is done.")
            player("Where is he?")
            npc("He was seen near Port Sarim, south of Falador, working on some spell to do with fungus.")
            player("Thank you.")
            npc("It is nothing. Give Nuff my regards.")
            exec { player, _ ->
                removeItem(player, Item(Items.SYMPTOMS_LIST_7411))
                FairytaleI.setStage(player, FairytaleI.SEE_MORTIFER)
            }
    }
}

/** Malignius Mortifer, among his elemental wizards south of Falador. */
class MortiferDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (getAttribute(player, "fairy1:asked-mortifer", false) || FairytaleI.stage(player) >= FairytaleI.ENCHANT) "menu_again" else "menu") }
        label("menu")
            options(
                DialogueOption("other", "Who are you and what are you doing here?", skipPlayer = true),
                DialogueOption("ask", "I need help with fighting a Tanglefoot."),
                DialogueOption("other", "Where can I get clothes like those?", skipPlayer = true)
            )
        label("menu_again")
            options(
                DialogueOption("other", "Who are you and what are you doing here?", skipPlayer = true),
                DialogueOption("again", "I was asking you about fighting a Tanglefoot..."),
                DialogueOption("other", "Where can I get clothes like those?", skipPlayer = true)
            )
        label("other")
            exec { player, npc -> ordinaryDialogue(player, npc) }

        label("ask")
            npc("Then you have come to the right man. I am a great practitioner of the magic arts.")
            player("Zandar Horfyre told me you once fought one.")
            npc("I did. An epic battle.")
            player("Did you win? How do I defeat one?")
            npc("Of course I won. I am a master of the magic arts. Why do you want to know?")
            player("There is a Tanglefoot in Zanaris, and I have been asked to kill it.")
            npc("I could help you. But first, a small favour.")
            player("What favour?")
            npc("Bring me a skull from the grave at the haunted manor to the north-east.")
            exec { player, _ ->
                setAttribute(player, "fairy1:asked-mortifer", true)
                loadLabel(player, if (inInventory(player, Items.DRAYNOR_SKULL_7408)) "have_skull" else "fetch")
            }
        label("fetch")
            player("I'll go and fetch one.")
            npc("I shall see you soon, then.")

        label("again")
            exec { player, _ ->
                loadLabel(player, when {
                    FairytaleI.stage(player) >= FairytaleI.ENCHANT -> "told"
                    inInventory(player, Items.DRAYNOR_SKULL_7408) -> "have_skull"
                    else -> "no_skull"
                })
            }
        label("no_skull")
            npc("Have you brought me the skull?")
            player("Not yet.")
            npc("Then come back when you have it. The grave is behind the manor; you will need a spade.")
        label("have_skull")
            player("I have the skull.")
            npc("Give it here.")
            exec { player, _ ->
                if (removeItem(player, Item(Items.DRAYNOR_SKULL_7408))) {
                    FairytaleI.rollItems(player)
                    FairytaleI.setStage(player, FairytaleI.ENCHANT)
                    loadLabel(player, "method")
                }
            }
        label("method")
            npc("A Tanglefoot cannot be harmed by might or by magic. Only a pair of enchanted secateurs will cut it.")
            player("Where do I get those?")
            npc("You make them. Listen.")
            goto("items")
        label("items")
            npc("You need a pair of secateurs, and ${FairytaleI.itemNames(player!!)}.")
            npc("Take them to the Nature Spirit and ask him to perform the ceremony of Phasma Phasmatis Natura.")
            player("Phasma Phasmatis Natura. Is that all?")
            npc("That is all. The secateurs will kill the monster.")
            player("Thank you.")

        label("told")
            npc("I have already told you everything. What more do you want?")
            options(
                DialogueOption("how", "Could you tell me how to kill a Tanglefoot again, please?"),
                DialogueOption("items", "What did I need to take to the Nature Spirit again?")
            )
        label("how")
            npc("Very well. You should have taken notes. Listen carefully: enchant a pair of secateurs. Only those can harm a Tanglefoot.")
            player("Thank you.")
    }
}

/** The Nature Spirit in his grotto, asked to enchant secateurs (first, or again when the pair is lost). */
class NatureSpiritFairyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (FairytaleI.stage(player) >= FairytaleI.KILL_TANGLEFOOT) "lost" else "first") }
        label("first")
            npc("Welcome back, my friend. I sensed you were in need of help.")
            player("I need a pair of secateurs enchanted.")
            npc("A strange request. Why?")
            player("A Tanglefoot has got into Zanaris, and only enchanted secateurs can fight it.")
            npc("That is so. Only secateurs blessed by a Nature Spirit can harm such a creature.")
            npc("I will help you. Do you have what the ceremony needs?")
            goto("check")
        label("lost")
            npc("Why have you returned so soon?")
            player("I'm glad you're here. I've lost the enchanted secateurs.")
            npc("No matter. Bring me the same components and I will enchant another pair. Do you have them now?")
            goto("check")
        label("check")
            exec { player, _ -> loadLabel(player, if (FairytaleListeners.canEnchant(player)) "ready" else "not_ready") }
        label("not_ready")
            player("I still need to collect some things.")
            npc("Return with secateurs, and ${FairytaleI.itemNames(player!!)}. I will wait.")
        label("ready")
            player("I have everything.")
            npc("Then let us begin.")
            exec { player, _ -> FairytaleListeners.enchant(player) }
            item(Item(Items.MAGIC_SECATEURS_7409), "The Nature Spirit enchants the secateurs.")
            npc("It is done. Farewell, and good fortune in your battle.")
    }
}
