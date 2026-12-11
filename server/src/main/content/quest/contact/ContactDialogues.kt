package content.quest.contact

import content.quest.contact.Contact.Companion.COINS
import content.quest.contact.Contact.Companion.COMPLETE
import content.quest.contact.Contact.Companion.FETCH_OSMAN
import content.quest.contact.Contact.Companion.FIND_OSMAN
import content.quest.contact.Contact.Companion.HEARD
import content.quest.contact.Contact.Companion.INVESTIGATE
import content.quest.contact.Contact.Companion.OSMAN_COMING
import content.quest.contact.Contact.Companion.OSMAN_SNEAKING
import content.quest.contact.Contact.Companion.REPORT
import content.quest.contact.Contact.Companion.SCARAB_DEAD
import content.quest.contact.Contact.Companion.SEE_JEX
import content.quest.contact.Contact.Companion.STARTED
import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player

/*
 * Talk-to dialogues of Contact!. Lines and option labels are the OSRS wiki transcript's (archive/online/osrs/
 * transcripts-quests/Transcript_Contact!.wikitext), word for word. What the transcript does not hold is marked
 * "not in the transcript" where it stands: the lamp and Keris replacements, and the people the city gains.
 */

private fun flag(player: Player, attr: String) = getAttribute(player, attr, false)

class ContactHighPriestDialogue(private val from: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Contact.stage(player)
            loadLabel(player, when {
                from != null -> from
                stage == 0 -> "start"
                stage == STARTED -> "bridge"
                stage == HEARD -> "ideas"
                stage == SEE_JEX -> "jex"
                stage < REPORT -> "working"
                stage == REPORT -> "finish"
                else -> "after"
            })
        }

        label("start")
            npc("Good day.")
            player("Hello there. How goes things?")
            npc("Better now that we've sorted out that business with Klenter. Still, we're no closer to dealing with these plagues.")
            npc("However, we do have one bit of good news in that area, thanks to you.")
            player(ChatAnim.HALF_ASKING, "Thanks to me?")
            npc("Yes. You've shown us that the pox we're all infected with can't be contagious. If it was, you'd be covered in spots by now.")
            player(ChatAnim.HALF_ASKING, "That's a very good point. Does this mean you can reopen the city?")
            npc("It does indeed. The decision to lock things down was made very quickly, so we were forced to trap many of our citizens outside the walls. We'll be able to let them all back in now.")
            player(ChatAnim.FRIENDLY, "That's wonderful news!")
            npc(ChatAnim.SAD, "It is, but there is a problem.")
            player(ChatAnim.HALF_ASKING, "What is it?")
            npc("When the plague first started, Menaphos, our neighbouring city, closed their gates as well. Many of our citizens became trapped there when they did.")
            player(ChatAnim.HALF_ASKING, "But if there's no risk of them becoming infected, can't they open up again as well?")
            npc(ChatAnim.SAD, "You'd think so, but they believe that there is still a danger. It seems they're even willing to kill if it helps keep their city isolated.")
            player(ChatAnim.THINKING, "Hmm... Perhaps I could help?")
            exec { player, _ -> if (!isQuestComplete(player, Quests.PRINCE_ALI_RESCUE) || !isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER)) loadLabel(player, "unmet") }
            npc(ChatAnim.HALF_ASKING, "You'd really be willing to help us again?")
            options(
                DialogueOption("yes", "Yes.", "Of course!"),
                DialogueOption("no", "No.", "Actually, I have other things to do."),
            )

        label("unmet")
            npc("The offer is appreciated, but I don't think there's anything you can do.")
            line("You do not meet all of the requirements to start the Contact! quest.")

        label("no")
            npc("I see. Fair enough.")

        label("yes")
            exec { player, _ -> startQuest(player, Quests.CONTACT) }
            npc("I'm very grateful. To be honest though, I'm not really sure where to start with this.")
            player(ChatAnim.HALF_ASKING, "Well first up, why don't you tell me what happened with Menaphos? You said something about them being willing to kill?")
            npc("Indeed. Earlier today, I led a delegation across the bridge between the two cities in the hope of convincing them to end the quarantine. It didn't go well...")
            exec { player, _ -> BridgeCutscene(player).start() }

        label("bridge")
            npc("Indeed. Earlier today, I led a delegation across the bridge between the two cities in the hope of convincing them to end the quarantine. It didn't go well...")
            exec { player, _ -> BridgeCutscene(player).start() }

        // opened by the bridge scene as it ends
        label("after_bridge")
            player(ChatAnim.ANGRY, "So they just started firing arrows at you? They sound like cold-blooded thugs.")
            npc("It is often the way under Pharoah Kemesis. He leads the Menaphites in a more secular manner than we would like. Respect for the old ways is diminishing.")
            player(ChatAnim.HALF_ASKING, "By old ways, do you mean Icthlarin?")
            npc("The whole Menaphite Pantheon really. Religion is starting to mean less and less in Menaphos.")
            npc("There was once a time when we would care for all of Menaphos' dead here. Now, many opt for less traditional burials.")
            npc("Anyway, I've let myself become distracted. My focus is often on the dead, but right now our main worry is the living.")
            npc("It's clear that the Pharaoh has no desire to open his city, so we need to find another way of getting our citizens home.")
            player(ChatAnim.HALF_ASKING, "Any ideas on how we do that?")
            npc("Well... I don't know. I'm open to any ideas you have.")
            goto("choose")

        label("ideas")
            npc("Hello again. Have you had any thoughts on how we can get our citizens out of Menaphos?")
            options(
                DialogueOption("disguise", "What if I disguised myself as a citizen or a guard?"),
                DialogueOption("river", "Is there any way across the river?"),
                DialogueOption("fight", "Perhaps I could fight my way in?"),
                DialogueOption("below", "Is there any way into Menaphos from below?"),
                DialogueOption("end", "I'll have a think about it."),
            )

        label("choose")
            options(
                DialogueOption("disguise", "What if I disguised myself as a citizen or a guard?"),
                DialogueOption("river", "Is there any way across the river?"),
                DialogueOption("fight", "Perhaps I could fight my way in?"),
                DialogueOption("below", "Is there any way into Menaphos from below?"),
                DialogueOption("end", "I'll have to think some more."),
            )

        label("disguise")
            npc("It would not work. Their quarantine is very strict, just as ours was. Even their own people are not allowed in or out of the city.")
            player(ChatAnim.HALF_ASKING, "So how do they get food and other supplies in?")
            npc("The port south of the main city is still open. Traders take their goods to the city gates and exchange them with the guards there. Everything is thoroughly checked.")
            player("I see. Doesn't sound like we can make anything work there then.")
            goto("choose")

        label("river")
            npc("You'd want to swim across? If the current doesn't kill you, the crocodiles surely will.")
            player("Ah... Maybe not then.")
            goto("choose")

        label("fight")
            npc(ChatAnim.ANGRY, "Absolutely not! We here in Sophanem are still Menaphites and those guards are our brethren. Besides, I doubt you'd succeed against so many of them.")
            player("Fair enough.")
            goto("choose")

        label("below")
            npc("I don't know. I don't think so.")
            player(ChatAnim.HALF_ASKING, "Oh. So there aren't any tunnels under this city?")
            npc("Beyond the homes of our dead? I can't imagine so. We are not ones for digging tunnels unnecessarily. We leave that nonsense to the Sect of Scabaras, and they're long gone.")
            player(ChatAnim.HALF_ASKING, "The Sect of Scabaras?")
            npc("They were a group dedicated to Scabaras, one of the lesser deities.")
            player(ChatAnim.HALF_ASKING, "What's a lesser deity?")
            npc("You already know of Icthlarin and the Devourer. They are the son and daughter of Tumeken and Elidinis. Together, they are the four main deities of the Menaphite Pantheon.")
            npc("However, the pantheon also has four lesser deities, or avatars as some call them. The Book of Light and Day says that Tumeken once fell into a deep sleep and dreamt for four days and four nights.")
            npc("With each night, his dreams took form. Those four forms became the lesser deities of the pantheon, with Scabaras being the last of them.")
            player(ChatAnim.HALF_ASKING, "And his followers liked to dig tunnels?")
            npc("That's right. Scabaras is the god of isolation. In keeping with his teachings, his followers mostly lived underground. As such, they were said to be great architects of the subterranean.")
            player(ChatAnim.HALF_ASKING, "So what happened to them?")
            npc("The Devourer was not the only member of the pantheon to wish ill upon our people. It is said that many years ago, Scabaras and his sect tried to claim these lands as their own.")
            npc("They built great tunnels beneath the Elid and used them to attack our settlements. However, Elidinis stood against them. The sect was destroyed, and Scabaras was fittingly driven into isolation.")
            player(ChatAnim.HALF_ASKING, "And you don't think there's a chance they might have built some tunnels under Sophanem and Menaphos?")
            npc(ChatAnim.THINKING, "Er... I suppose I've never considered it before. I guess it's not impossible.")
            exec { player, _ -> Contact.setStage(player, SEE_JEX) }
            npc("Maybe you should visit Jex at the Temple of the Lesser Gods in the north east corner of the city. He knows more about the Sect of Scabaras than I do.")
            npc("In fact, now that I think about it, I recall a rumour that the temple was actually once home to the sect.")
            player("Interesting. I'll pay him a visit.")

        label("jex")
            npc("Hello again. Did you visit Jex at the Temple of the Lesser Gods?")
            player("Not yet.")
            npc("You'll find the temple in the north east corner of the city.")

        label("working")
            npc("Hello again. Any luck with getting our people out of Menaphos?")
            player("I'm still working on it.")
            npc("Well just let me know if I can help in any way.")

        label("finish")
            npc(ChatAnim.FRIENDLY, "Hello again. I have some wonderful news.")
            player(ChatAnim.HALF_ASKING, "What is it?")
            npc(ChatAnim.FRIENDLY, "Menaphos just sent over some of their dead. Imagine our suprise when we found some of our own citizens disguised among them! Apparently we have both you and someone called Maisa to thank.")
            player(ChatAnim.FRIENDLY, "Disguised among the dead? That's quite ingenious. I'm glad to hear they're home safe.")
            npc("It seems that we are once again in your debt. Please, take this as a thank you.")
            exec { player, _ -> if (Contact.stage(player) == REPORT) finishQuest(player, Quests.CONTACT) }

        // not in the transcript: the 2009 game replaced a destroyed lamp here
        label("after")
            exec { player, _ ->
                if (getAttribute(player, Contact.ATTR_WISHES, 0) > 0 && !inInventory(player, Contact.COMBAT_LAMP) && !inBank(player, Contact.COMBAT_LAMP)) loadLabel(player, "lamp")
            }
            npc("Good day.")
            player("Hello there. How goes things?")
            npc("Our citizens are home, thanks to you. Icthlarin watch over you.")

        label("lamp")
            npc("Good day. You have lost the lamp I gave you? Here: I kept another.")
            exec { player, _ -> addItemOrDrop(player, Contact.COMBAT_LAMP) }
            item(core.game.node.item.Item(Contact.COMBAT_LAMP), "The High Priest hands you a combat lamp.")

        label("end")
    }
}

class JexDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Contact.stage(player)
            loadLabel(player, when {
                stage < SEE_JEX -> "stranger"
                stage == SEE_JEX -> "first"
                stage in FIND_OSMAN until COMPLETE -> "clubbed"
                !flag(player, Contact.ATTR_BEEN_BELOW) -> "before"
                else -> "progress"
            })
        }

        // not in the transcript: Jex before the High Priest has sent anyone
        label("stranger")
            player("Hello. Are you Jex?")
            npc("That's right. What can I do for you?")
            goto("gods_or_go")

        label("first")
            player(ChatAnim.HALF_ASKING, "Hello. Are you Jex?")
            npc("That's right. What can I do for you?")
            player("I'm hoping to learn a bit more about the Sect of Scabaras. The High Priest said you'd be a good person to ask.")
            npc("Ah yes. To be honest, not much is known about them. The sect was destroyed long ago. However, it is said that this temple was once their home.")
            player(ChatAnim.HALF_ASKING, "Speaking of the temple, what happened here? The place isn't looking great.")
            npc(ChatAnim.AFRAID, "It was just before the plagues started! They burst up from under the cellar and trashed the place! It was late at night, so I couldn't see who they were, or if they were even human!")
            player(ChatAnim.AMAZED, "What? Why wasn't the High Priest aware of this?")
            npc("The first of the plagues started that next morning. It didn't seem wise to bother him.")
            player(ChatAnim.HALF_ASKING, "I'm sure he'd have still liked to have been made aware. You say they came from beneath the cellar?")
            npc("That's right. Turns out there's quite the network of tunnels down there.")
            player("Well then I think this is just what I'm after. I'd like to investigate these tunnels.")
            npc(ChatAnim.WORRIED, "I wouldn't if I were you. It's incredibly dangerous down there. We had a quick look, but there are some fearsome traps and vicious monsters lurking in the darkness.")
            player("I'm afraid it's essential that I go down there.")
            exec { player, _ -> Contact.setStage(player, INVESTIGATE) }
            npc("Well then you're either very brave or very foolish. We covered the tunnel they made with a trapdoor. Just head down into the cellar and then down that trapdoor.")
            npc("Oh, it's also very dark down there. You should take some sort of light source and a tinderbox with you.")
            player(ChatAnim.FRIENDLY, "Thanks. You've been a great help.")
            options(
                DialogueOption("gods", "Could you tell me more about the lesser gods?"),
                DialogueOption("end", "I'd better get down there."),
            )

        label("before")
            player("Hello Jex.")
            npc(ChatAnim.HALF_ASKING, "How's your investigation going?")
            player("I haven't made it down to the tunnels yet.")
            npc("Well don't forget to take a light source and a tinderbox with you.")
            player("I will. Thanks for the warning.")
            goto("gods_or_go")

        label("progress")
            player("Hello Jex.")
            npc(ChatAnim.HALF_ASKING, "How's your investigation going?")
            player("Not bad. Hopefully I'll make some real progress soon.")
            npc("Well good luck, and be careful in those tunnels.")
            goto("gods_or_go")

        label("clubbed")
            player("Hello Jex.")
            npc(ChatAnim.SAD, "Oh... hello again.")
            player(ChatAnim.HALF_ASKING, "Are you okay?")
            npc(ChatAnim.ANGRY, "Some degenerate clubbed me and gave me a lump the size of an egg on the back of my head.")
            player(ChatAnim.WORRIED, "Oh no! I'll keep my eyes peeled for suspicious looking characters.")
            npc("I have a fairly good idea who did it.")
            player(ChatAnim.HALF_ASKING, "What? Who?")
            npc(ChatAnim.ANGRY, "That linen merchant, Siamun. He's never liked me.")
            player(ChatAnim.ROLLING_EYES, "Right...")
            goto("gods_or_go")

        label("gods_or_go")
            options(
                DialogueOption("gods", "Could you tell me more about the lesser gods?"),
                DialogueOption("end", "I'd better get going."),
            )

        // the transcript marks this branch as outside the quest and does not give it: Jex's answer is the High
        // Priest's own account of the four, from the same transcript
        label("gods")
            npc("The Book of Light and Day says that Tumeken once fell into a deep sleep and dreamt for four days and four nights. With each night, his dreams took form.")
            npc("Those four forms became the lesser deities of the pantheon: Het, Apmeken, Crondis, and Scabaras, the last of them, the god of isolation.")

        label("end")
    }
}

class MaisaDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Contact.stage(player)
            setAttribute(player, "contact:maisa-right", 0)
            loadLabel(player, when {
                stage >= FETCH_OSMAN -> "waiting"
                flag(player, Contact.ATTR_MAISA_FAILED) -> "again"
                else -> "first"
            })
        }

        label("first")
            npc(ChatAnim.AMAZED, "What the... You're not Kaleef!")
            exec { player, _ -> setAttribute(player, Contact.ATTR_MAISA_FAILED, true) }
            manual { player, _ -> sendPlayerDialogue(player, "No, I'm not, I'm ${player.username}. As for Kaleef, I'm afraid I have some bad news about him."); null }
            npc(ChatAnim.HALF_ASKING, "What are you on about?")
            player(ChatAnim.SAD, "I'm sorry, but Kaleef is dead.")
            npc(ChatAnim.ANGRY, "Dead? He can't be dead! You're lying!")
            player("It's true. It looks like some creature killed him as he was entering this cavern.")
            npc(ChatAnim.SAD, "Kaleef... Curse you, Osman!")
            player(ChatAnim.HALF_ASKING, "Were the two of you close?")
            npc(ChatAnim.SAD, "What... I...")
            npc("No. I barely knew him. He was meant to relieve me of my posting up in Menaphos, but now I'm stuck.")
            npc("Not that it matters I suppose. Even if he had made it, he wouldn't have been able to get across this chasm. We'd hoped there would be a route between the two cities down here, but clearly not.")
            player("To be honest, that's kind of what I was hoping as well. I came down here to try and find a way into Menaphos.")
            npc("Well good luck with that. If there was a way into the city, I'd have found it by now. This was my last hope.")
            player(ChatAnim.HALF_ASKING, "So you have no way to leave?")
            npc("Oh I could leave. While I may not know of any way into the city, I do know of a way out. Problem is, I was ordered not to leave until I found a way for Kaleef to get in.")
            player(ChatAnim.THINKING, "Hmm... That gives me an idea.")
            npc(ChatAnim.HALF_ASKING, "An idea? What are you talking about?")
            player("The reason I'm looking for a way into Menaphos is so that I can help the citizens of Sophanem trapped there return home. However, maybe I don't actually need to enter the city to help them.")
            npc(ChatAnim.HALF_ASKING, "What?")
            player("You said you knew of a way out of the city. You could help the citizens escape.")
            npc(ChatAnim.HALF_ASKING, "And why would I do that?")
            player("Because if you help me, I might be able to help you. You mentioned Osman, right? I'm guessing you work for him, which makes you a spy from Al Kharid.")
            npc(ChatAnim.SUSPICIOUS, "That's right... I'm Maisa. You know Osman?")
            player("Yes. I'm the one who helped him free Prince Ali. I'm sure I could convince him to reconsider your posting.")
            npc(ChatAnim.SUSPICIOUS, "Hmm... If you are who you say you are, tell me where the Prince was being kept.")
            goto("where")

        label("again")
            npc(ChatAnim.SUSPICIOUS, "You again. If you are who you say you are, tell me where Prince Ali was being kept.")
            goto("where")

        label("where")
            options(
                DialogueOption("who", "Pollnivneach."),
                DialogueOption("where_right", "Draynor Village."),
                DialogueOption("who", "Port Sarim."),
                DialogueOption("who", "Goblin Village."),
                DialogueOption("nothing", "I don't know."),
            )

        label("where_right")
            exec { player, _ -> setAttribute(player, "contact:maisa-right", 1) }
            goto("who")

        label("who")
            npc(ChatAnim.HALF_ASKING, "Interesting. And who helped you free the Prince?")
            options(
                DialogueOption("judge", "Hassan."),
                DialogueOption("judge", "Louie Legs."),
                DialogueOption("who_right", "Leela."),
                DialogueOption("judge", "Ranael."),
                DialogueOption("nothing", "I don't know."),
            )

        label("who_right")
            exec { player, _ -> setAttribute(player, "contact:maisa-right", getAttribute(player, "contact:maisa-right", 0) + 2) }
            goto("judge")

        label("judge")
            exec { player, _ ->
                loadLabel(player, when (getAttribute(player, "contact:maisa-right", 0)) { 3 -> "both"; 0 -> "none"; else -> "one" })
            }

        label("none")
            npc(ChatAnim.ANGRY, "You're obviously an imposter. You answered both questions incorrectly!")

        label("one")
            npc(ChatAnim.SUSPICIOUS, "You'll have to do better than that to convince me.")

        label("nothing")
            npc("Then we have nothing to discuss.")

        label("both")
            exec { player, _ -> Contact.setStage(player, FETCH_OSMAN) }
            npc("Fair enough. I'm sorry I doubted you. I will help the citizens of Sophanem for you, but first you must convince Osman to come here and meet with me.")
            player(ChatAnim.HALF_ASKING, "You want him to come here?")
            npc("Yes. No more secret messages or intermediaries. I want to speak to him, face to face.")
            player("Alright. I'll go to Al Kharid and see what I can do.")

        label("waiting")
            npc(ChatAnim.HALF_ASKING, "Have you brought Osman?")
            player("I'm still working on it.")
            npc(ChatAnim.WORRIED, "Don't take too long. It's not safe for me to stay down here.")
    }
}

/** Osman by the palace in Al Kharid, from the moment Maisa asks for him. Sq'irks go back to his own dialogue. */
class OsmanAlKharidDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Hello again.")
        exec { player, _ ->
            val stage = Contact.stage(player)
            loadLabel(player, when {
                stage in OSMAN_SNEAKING..SCARAB_DEAD -> "double"
                stage > SCARAB_DEAD -> "keris"
                else -> "menu"
            })
        }

        label("menu")
            options(
                DialogueOption("sqirks", "I'd like to talk about sq'irks.", skipPlayer = true),
                DialogueOption("sophanem", "I want to talk to you about Sophanem."),
            )

        label("sqirks")
            exec { player, _ -> setAttribute(player, ContactListeners.ATTR_OSMAN_PASS, true) }
            manual { player, npc -> player.dialogueInterpreter.close(); player.dialogueInterpreter.open(ContactListeners.OSMAN, npc); null }

        label("sophanem")
            exec { player, _ ->
                val stage = Contact.stage(player)
                if (stage >= OSMAN_COMING) loadLabel(player, "coming")
                else if (flag(player, Contact.ATTR_OSMAN_REFUSED)) loadLabel(player, "refused")
            }
            npc(ChatAnim.HALF_ASKING, "Sophanem?")
            player("Yes. Your help is needed urgently there.")
            npc("My help is needed all over the place. What makes you suggest that I'm more urgently needed in Sophanem?")
            player("Maisa wants to speak with you.")
            npc("Maisa? You are mistaken. She's in Menaphos, and that city is locked tight to everyone, thanks in no small part to me.")
            player(ChatAnim.AMAZED, "What? What have you been up to there?")
            npc("Nothing you need to concern yourself with.")
            player(ChatAnim.HALF_ASKING, "You don't need to be so secretive with me. Did I not prove myself by freeing Prince Ali?")
            npc(ChatAnim.THINKING, "Hmm... Very well. What do you know of the political landscape here in the Kharidian Desert?")
            player("Not a lot.")
            npc("Well unlike many other regions, the Kharidian Desert is not united under a single banner. Instead, there are multiple independent city states, along with various lawless collectives.")
            npc("While all of the city states are currently at peace with each other, between some you'll find certain... rivalries.")
            player(ChatAnim.HALF_ASKING, "Oh I see. So one of those rivalries is between Menaphos and Al Kharid?")
            npc("Some would say so.")
            player(ChatAnim.HALF_ASKING, "Including you?")
            npc("We were at war with the Menaphites for a long time. As Spymaster for Al Kharid, I know that no war is ever truly over.")
            player(ChatAnim.HALF_ASKING, "Does the Emir agree with you on that?")
            npc("The Emir trusts me to protect the best interests of Al Kharid. So in answer to your original question, that's what I've been doing in Menaphos and Sophanem.")
            player("Look, this is all very interesting, but one of your people, Kaleef, is dead. He was meant to relieve Maisa of her post in Menaphos, but now he can't.")
            npc(ChatAnim.HALF_ASKING, "Then I will send someone else down instead. Is that all?")
            player("No. Maisa is insisting that you meet with her personally.")
            npc("That's not possible and she knows it. It would be tantamount to sticking one's head in a crocodile's mouth. If the Menaphites caught me, I'd be lynched on sight.")
            npc("Now, return to her and tell her that I will send a replacement for Kaleef shortly.")
            player("That's not going to work. There's a chasm blocking the way from Sophanem to Menaphos. Any agent you send won't be able to enter the city. That's why Maisa wants to speak with you.")
            npc("If there's no way for someone to relieve Maisa, then she will have to remain there herself. This is the job she signed up for.")
            player("But I need Maisa to help me with something. She'll only do that if you go and speak to her.")
            npc("That is your problem, not mine.")
            player(ChatAnim.ANNOYED, "And Prince Ali was your problem, but I still helped you.")
            npc(ChatAnim.HALF_ASKING, "And you were paid for your services. What do you need from Maisa anyway?")
            player("When Menaphos was locked down, many citizens from Sophanem were trapped there. I need to try and get them out of the city, but I have no way of entering Menaphos myself.")
            npc(ChatAnim.HALF_ASKING, "So, you've convinced Maisa to help them on your behalf? What makes you think I want any part in this? The citizens of Sophanem are still Menaphites.")
            player(ChatAnim.THINKING, "Hmm... Let's see...")
            goto("why")

        label("refused")
            npc("As I've already told you, I have little interest in this business of yours. Why should I help you?")
            goto("why")

        label("why")
            options(
                DialogueOption("boring", "It must be boring here."),
                DialogueOption("treasure", "There might be treasures underneath Sophanem."),
                DialogueOption("wedge", "It could drive a wedge between the Menaphite cities."),
                DialogueOption("spy", "It would give you the chance to spy first hand."),
                DialogueOption("dunno", "I don't know.") { player, _ -> !flag(player, "contact:osman-wrong") },
                DialogueOption("giveup", "Fine. I give up.") { player, _ -> flag(player, "contact:osman-wrong") },
            )

        label("boring")
            exec { player, _ -> setAttribute(player, "contact:osman-wrong", true); setAttribute(player, Contact.ATTR_OSMAN_REFUSED, true) }
            npc("You wish to charm me with the idea of getting my hands dirty? Well I'm perfectly happy here in Al Kharid. I did all the adventuring I ever wanted to do in my youth.")
            goto("why")

        label("treasure")
            exec { player, _ -> setAttribute(player, "contact:osman-wrong", true); setAttribute(player, Contact.ATTR_OSMAN_REFUSED, true) }
            npc("That there might be, but if so, those treasures belong to the dead. We have treasures aplenty here in Al Kharid.")
            goto("why")

        label("spy")
            exec { player, _ -> setAttribute(player, "contact:osman-wrong", true); setAttribute(player, Contact.ATTR_OSMAN_REFUSED, true) }
            npc("I have Maisa and others in place to do that already.")
            goto("why")

        label("wedge")
            npc(ChatAnim.HALF_ASKING, "How so?")
            player("Menaphos wouldn't be happy if the citizens of Sophanem bypassed the quarantine. I imagine you'd be able to take advantage of that.")
            exec { player, _ -> Contact.setStage(player, OSMAN_COMING); removeAttribute(player, "contact:osman-wrong") }
            npc(ChatAnim.THINKING, "Hmm... Alright, you have my curiosity. Let's see where this trail takes us. Meet me outside the gates to Sophanem. I have one or two things to sort out here before I depart.")

        label("dunno")
            exec { player, _ -> setAttribute(player, Contact.ATTR_OSMAN_REFUSED, true) }
            npc("Perhaps because there is no suitable answer. Now, I must get on with my work.")

        label("giveup")
            exec { player, _ -> removeAttribute(player, "contact:osman-wrong") }
            npc("So you've seen sense? Good. Now, I must get on with my work.")

        label("coming")
            npc("Yes, yes. I have one or two things to sort here before I depart. I'll meet you outside the gates to Sophanem.")

        // the man who is not Osman, while Osman is under Sophanem
        label("double")
            options(
                DialogueOption("sqirks", "I'd like to talk about sq'irks", skipPlayer = true),
                DialogueOption("double_sophanem", "I want to talk to you about Sophanem."),
                DialogueOption("double_who", "Who are you? Osman can't possibly be here!"),
                DialogueOption("double_go", "I need to go."),
            )

        label("double_sophanem")
            npc("I've no idea what's going on there. It's all on a need-to-know basis, and I don't need to know.")
            goto("double")

        label("double_who")
            npc("You can call me Osman, even though I am the man who is not Osman.")
            player(ChatAnim.HALF_ASKING, "So... you're one of his agents then? But you look just like him?")
            npc("Of course I look like him. I'm in disguise. What sort of spy would look like a spy?")
            player("Well the last time I worked with Osman there was some business with really bad wigs.")
            npc("Right... Let's change the subject to something Osman might talk about. I don't want to blow my cover.")
            goto("double")

        label("double_go")
            npc("Until next time.")

        // not in the transcript: the 2009 game's replacement Keris (free if Kaleef's was never taken, then 20,000 coins)
        label("keris")
            options(
                DialogueOption("sqirks", "I'd like to talk about sq'irks.", skipPlayer = true),
                DialogueOption("keris_ask", "I've lost the Keris.") { player, _ -> !Contact.ownsKeris(player) },
                DialogueOption("end", "I need to go."),
            )

        label("keris_ask")
            exec { player, _ -> if (flag(player, Contact.ATTR_KERIS_FREE)) loadLabel(player, "keris_pay") }
            npc("Kaleef's dagger? You left it lying in that cavern. One of my people brought it back. Take better care of it.")
            exec { player, _ -> setAttribute(player, Contact.ATTR_KERIS_FREE, true); addItemOrDrop(player, Contact.KERIS) }
            item(core.game.node.item.Item(Contact.KERIS), "Osman hands you the Keris.")

        label("keris_pay")
            npc("Again? Such blades are not easily come by. I can find you another for 20,000 coins.")
            options(
                DialogueOption("keris_buy", "Here's 20,000 coins."),
                DialogueOption("end", "That's too much."),
            )

        label("keris_buy")
            exec { player, _ -> if (!inInventory(player, COINS, 20000)) loadLabel(player, "keris_poor") }
            exec { player, _ -> if (removeItem(player, core.game.node.item.Item(COINS, 20000))) addItemOrDrop(player, Contact.KERIS) }
            item(core.game.node.item.Item(Contact.KERIS), "Osman hands you a Keris in exchange for 20,000 coins.")

        label("keris_poor")
            npc("Come back when you have the coins.")

        label("end")
    }
}

/** Osman waiting north of Sophanem's gates. */
class OsmanSophanemDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("There you are.")
        npc(ChatAnim.HALF_ASKING, "Ah, you're here. Do you know of a good way into the city? I'm getting too old for scaling walls.")
        player(ChatAnim.HALF_ASKING, "What's wrong with using the gates?")
        npc(ChatAnim.ANNOYED, "Are you mad or stupid?")
        player(ChatAnim.HALF_ASKING, "Neither. Why?")
        npc("What if I'm recognised? Do you not think they'd question the presence of Al Kharid's Spymaster?")
        player(ChatAnim.GUILTY, "Okay, so maybe it wasn't one of my better suggestions.")
        npc(ChatAnim.HALF_ASKING, "Have any other bright ideas?")
        player("I know of a secret entrance to the north.")
        npc(ChatAnim.FRIENDLY, "Perfect! Where is it?")
        player("There's a tunnel in some rocks near a camp.")
        npc("Good. Now, wait for me here. There's no point in both of us risking our necks getting seen together.")
        player(ChatAnim.HALF_ASKING, "What if you injure yourself down in the tunnels?")
        npc("Don't worry about me. I may be getting older, but I didn't become Spymaster without getting into a fight or two.")
        player("But there's...")
        exec { player, _ -> Contact.setStage(player, OSMAN_SNEAKING) }
        npc("Give me two hours. If I'm not back by then, come and look for me.")
        player("Fair enough.")
        exec { player, _ -> SneakCutscene(player).start() }
    }
}

/** Osman in the cavern once the scarab is dead. */
class OsmanCavernDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANNOYED, "I seem to recall telling you to wait for me. What are you doing down here?")
        player(ChatAnim.ANGRY, "Rescuing your ungrateful hide!")
        npc("I had everything under control.")
        player(ChatAnim.HALF_ASKING, "Well your two hours ran out a long time ago. Anyway, where did you disappear off to during the fight?")
        npc("I didn't go anywhere. I decided to blend into the shadows. It's one of the many tricks I've picked up over the years. Not every problem needs a blade to solve it.")
        player(ChatAnim.ROLLING_EYES, "Right... So are you going to say 'thank you' or anything?")
        npc("That's not required. Once again, I had it all under control.")
        npc("Anyway, you'll be pleased to know that before we were interrupted, I was able to convince Maisa to remain in Menaphos. As agreed, she will help the citizens of Sophanem return home.")
        exec { player, _ -> Contact.setStage(player, REPORT) }
        player("That's good to hear. I guess I should let the High Priest know.")
        exec { player, _ -> if (Contact.ownsKeris(player)) loadLabel(player, "one_more") }
        npc("Before you leave, it seems that Kaleef was able to at least get one hit on that beast. I suggest you take his dagger. It's quite powerful, and he has no need for it now.")
        goto("one_more")

        label("one_more")
            npc("Oh, and one more thing...")
            player(ChatAnim.HALF_ASKING, "What?")
            npc("Well done. You did an alright job here.")
            player("Thanks... I suppose.")
            exec { player, _ -> ContactChasm.osmanLeaves(player) }
            line("Osman leaves the cavern.")
    }
}

/** The guards of the ruined bank (and of the repaired one): a tinderbox for 50 coins, an unlit torch for 200. */
class SophanemGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> removeAttribute(player, "contact:guard-asked") }
        npc(ChatAnim.HALF_ASKING, "Hello. How can I help you?")
        goto("menu")

        label("menu")
            options(
                DialogueOption("doing", "What are you doing down here?"),
                DialogueOption("tinderbox", "Do you have a tinderbox?"),
                DialogueOption("torch", "Do you have a torch?"),
                DialogueOption("spotty", "How come you're not spotty?"),
                DialogueOption("end", "You can't. I'd better go.") { player, _ -> !flag(player, "contact:guard-asked") },
                DialogueOption("end", "I'd better go.") { player, _ -> flag(player, "contact:guard-asked") },
            )

        label("doing")
            exec { player, _ -> setAttribute(player, "contact:guard-asked", true) }
            npc("We're here to guard this place. Until recently, this was a bank, but then something came from the tunnels below and trashed the place.")
            npc("Now we're guarding the trapdoor down to the tunnels instead.")
            goto("menu")

        label("tinderbox")
            exec { player, _ -> setAttribute(player, "contact:guard-asked", true); if (!inInventory(player, Contact.TINDERBOX)) loadLabel(player, "tinderbox_sell") }
            npc("I do, but I'd like to hold on to it for now.")
            player("That's okay, I have one with me anyway.")
            goto("menu")

        label("tinderbox_sell")
            npc("I have one I could sell you for 50 coins.")
            options(
                DialogueOption("tinderbox_buy", "I'll take it."),
                DialogueOption("too_much", "Sorry, that's too expensive."),
            )

        label("tinderbox_buy")
            exec { player, _ -> if (!inInventory(player, COINS, 50)) loadLabel(player, "poor") }
            exec { player, _ -> if (removeItem(player, core.game.node.item.Item(COINS, 50))) addItemOrDrop(player, Contact.TINDERBOX) }
            item(core.game.node.item.Item(Contact.TINDERBOX), "The guard hands you a tinderbox in exchange for 50 coins.")
            goto("menu")

        label("torch")
            exec { player, _ ->
                setAttribute(player, "contact:guard-asked", true)
                if (!inInventory(player, Contact.UNLIT_TORCH) && !inInventory(player, Contact.LIT_TORCH)) loadLabel(player, "torch_sell")
            }
            npc("I do, but I'd like to hold on to it for now.")
            player("That's okay, I have one with me anyway.")
            goto("menu")

        label("torch_sell")
            npc("I'll sell you an unlit one for 200 coins.")
            options(
                DialogueOption("torch_buy", "I'll take it."),
                DialogueOption("too_much", "Sorry, that's too expensive."),
            )

        label("torch_buy")
            exec { player, _ -> if (!inInventory(player, COINS, 200)) loadLabel(player, "poor") }
            exec { player, _ -> if (removeItem(player, core.game.node.item.Item(COINS, 200))) addItemOrDrop(player, Contact.UNLIT_TORCH) }
            item(core.game.node.item.Item(Contact.UNLIT_TORCH), "The guard hands you an unlit torch in exchange for 200 coins.")
            goto("menu")

        // not in the transcript: too few coins
        label("poor")
            npc("You don't have the coins. Come back if you change your mind.")
            goto("menu")

        label("too_much")
            npc("No problem. Come back if you change your mind.")
            goto("menu")

        label("spotty")
            exec { player, _ -> setAttribute(player, "contact:guard-asked", true) }
            npc("Ah, the pox. We weren't here when the outbreak took place. We were out of town trying to catch an antiques thief called Simon Templeton. We've only just got back.")
            player(ChatAnim.HALF_ASKING, "Aren't you afraid you'll fall ill as well?")
            npc("The only reason we've been let back into the city is because the High Priest believes the pox isn't contagious.")
            npc("Besides, Sophanem is my home. It will take a lot more than the threat of a few spots to keep me away.")
            goto("menu")

        label("end")
    }
}

/** The guard's warnings on the way down the trapdoor, the first time. */
class BankGuardWarningDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.WORRIED, "Be careful down there!")
        player("I will, I will.")
        npc(ChatAnim.WORRIED, "It really is incredibly dangerous down there!")
        player(ChatAnim.ROLLING_EYES, "So people keep telling me.")
        npc("You should take some food down with you in case you get hurt!")
        player("Thanks for the advice.")
        npc("I wouldn't take many valuables down there, just in case something bad happens.")
        player("Have some faith in me.")
        npc(ChatAnim.WORRIED, "Watch out for the traps!")
        player("I will, I will.")
        npc(ChatAnim.WORRIED, "If you see a scarab on any of the walls, stay well away from it!")
        player(ChatAnim.HALF_ASKING, "Um, why?")
        npc(ChatAnim.AFRAID, "I saw one of the other guards disappear down a trapdoor when he approached it. We never saw him again!")
        player("I'll look out for them then.")
        exec { player, _ -> setAttribute(player, Contact.ATTR_BEEN_BELOW, true) }
        npc("Good luck!")
        exec { player, _ -> ContactListeners.intoTunnels(player) }
    }
}

/** Not in the transcript: the stonemason and the stall keepers the city gains once the quarantine lifts. */
class SophanemCitizenDialogue(private val trade: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        player("Hello there.")
        npc(ChatAnim.FRIENDLY, "Good day. It is good to see the city open again.")
        exec { player, npc -> if (trade) openNpcShop(player, npc.id) }
    }
}
