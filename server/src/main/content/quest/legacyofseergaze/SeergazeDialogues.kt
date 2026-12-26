package content.quest.legacyofseergaze

import content.data.Quests
import content.quest.legacyofseergaze.LegacyOfSeergaze.Companion as Q
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.requirement.QuestRequirements
import org.rs09.consts.Items

/*
 * Legacy of Seergaze's talk-to dialogues. Every line is the RuneScape wiki's transcript
 * (archive/online/rs/transcripts-quests/Transcript_Legacy of Seergaze.wikitext), word for word, with "Player" read as
 * the player's name. Each class takes the name in its constructor: a DialogueLabeller builds every line's text on
 * every pass, so nothing in a string may depend on state that changes mid-conversation.
 */

const val MERCENARY = 7664
const val IVAN = 7665
const val FLAYGIAN = 7672
const val MEKRITUS = 7673
const val ANDIESS = 7674
const val KAEL = 7675
const val ANDIESS_EXP = 7676
const val KAEL_EXP = 7677
const val SAFALAAN_EXP = 7678
const val ANDIESS_BODY = 7679
const val KAEL_BODY = 7680
const val SAFALAAN_BODY = 7681
const val SAFALAAN_RISEN = 7686
const val SAFALAAN = 4713          // the Meiyerditch hideout's Safalaan (The Darkness of Hallowvale's, 4711/4712 show him)
const val VELIAF = 1569
const val VELIAF_BDR = 3539
const val DREZEL = 7707
const val VERTIDA = 4709

fun seergazeName(p: Player): String = p.username.replaceFirstChar { it.uppercase() }

/** The Mercenary Adventurer at the Burgh de Rott Ramble's start, east of Paterdomus, and on the way down. */
class MercenaryDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val at = Q.stage(player)
            loadLabel(player, when {
                at == 0 -> "start"
                at < Q.EVIDENCE_GIVEN -> "again"
                at == Q.ESCORTING && SeergazeScenes.escorting(player) -> "trekking"
                at <= Q.ESCORTING -> "escort"
                else -> "gone"
            })
        }
        label("start")
            player("Hello?")
            npc(MERCENARY, "Yes, and greetings to you. I need to get down to Burgh de Rott, will you take me? Please?")
            exec { player, _ ->
                val reqs = QuestRequirements.SEERGAZE.requirements.all { it.evaluate(player).first }
                if (!reqs) loadLabel(player, "unready")
            }
            options(
                DialogueOption("not-now", "Not Right Now", skipPlayer = true),
                DialogueOption("accept", "Accept Quest", "Do you want to go right now?"),
                title = "Start Legacy of Seergaze?"
            )
        label("unready")
            line("You need to meet the requirements in the quest journal before you can help him.")
        label("not-now")
            line("You decide not to help the Mercenary Adventurer yet.")
        label("accept")
            exec { player, _ -> if (Q.stage(player) == 0) startQuest(player, Quests.LEGACY_OF_SEERGAZE) }
            npc(MERCENARY, "Well, before we set off, I have to say I saw something a bit strange at the entrance to Paterdomus. I just wondered if you think we should warn Drezel? I'm just a bit worried, that's all.")
            goto("opts")
        label("again")
            player("Hello?")
            goto("opts")
        label("opts")
            options(
                DialogueOption("strange", "What do you mean, strange stuff near Paterdomus?"),
                DialogueOption("yourself", "If it's so important, why not check yourself?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("strange")
            npc(MERCENARY, "Well, I saw some people going in there who I don't think would normally go in.")
            player("Yes? I need more than that if I'm going to traipse all the way around there to check it out.")
            npc(MERCENARY, "Well, at least six people went in the building, three of whom you'd expect: Zamorakian agents, no doubt! But the other three looked a bit different, and one in particular was trying hard to conceal his attire, which had a distinctly 'Saradominist' appearance.")
            player("Hmm, that does sound a bit strange. I can't imagine why a Saradominist would want to go in the temple with all those Zamorakian monks in there. Perhaps I will check it out.")
            npc(MERCENARY, "I would check with Drezel first, make sure he's okay and let him know what you're planning on doing.")
            player("Okay, that sounds like a good plan.")
        label("yourself")
            npc(MERCENARY, "Well, I have business to attend to in Burgh de Rott and some friends I want to catch up with. It's been a while since I attempted the route and the word is that you're the person to see about getting down there. So, when you're ready, we can get out into those swamps.")
            player("Sure, you'll be safe with me guiding you down to Burgh de Rott.")
        label("end")
        label("escort")
            npc(MERCENARY, "Hey again, did you check out Paterdomus like I suggested? Are you ready to take me to Burgh de Rott now?")
            goto("escort-opts")
        label("escort-opts")
            options(
                DialogueOption("checked", "Yes, I checked out Paterdomus."),
                DialogueOption("still", "You still want to go to Burgh de Rott?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("checked")
            npc(MERCENARY, "And what did you find?")
            player("It's strange, actually: it looked like Saradominist and Zamorakian agents were working together. I don't know how I should react. They were talking about Guthixian Edicts. Strange.")
            npc(MERCENARY, "Yes, it is a bit odd, isn't it...I wouldn't worry about it too much just now, especially since I really ought to be travelling down to Burgh de Rott.")
            goto("escort-opts")
        label("still")
            npc(MERCENARY, "Yes, and the sooner the better - are you ready to go?")
            options(
                DialogueOption("go", "I can take you to Burgh de Rott.", skipPlayer = true),
                DialogueOption("later", "No, I have other stuff to do first.", skipPlayer = true),
                title = "Escort this Mercenary Adventurer to Burgh de Rott?"
            )
        label("go")
            exec { player, npc -> SeergazeScenes.startEscort(player, npc) }
        label("later")
            line("You decide not to escort the Mercenary Adventurer down to Burgh de Rott.")
            player("Sorry, chum, no can do at the moment!")
        label("trekking")
            npc(MERCENARY, "Hello friend. How can I be of assistance?")
            options(
                DialogueOption("where", "Where are we?"),
                DialogueOption("how", "How are you doing?"),
                DialogueOption("worry", "Don't worry about it."),
                title = "What would you like to say?"
            )
        label("where")
            npc(MERCENARY, "This is the swamp. We'll probably find many places like this here; it's like a maze. the easiest route, North will be of moderately difficult and East will be the hardest.")
            player("I see. Anything else?")
            npc(MERCENARY, "Umm...can we go? I'm not familiar enough with the area to help more here.")
        label("how")
            npc(MERCENARY, "I've not got as many supplies as I'd like, I guess I'll just have to trust you.")
        label("worry")
            npc(MERCENARY, "Ok, I'll just follow you and hope for the best.")
        label("gone")
            npc(MERCENARY, "Yes, and greetings to you.")
    }
}

/** Drezel in the Paterdomus basement, routed here from DrezelMonumentDialogue while the quest has something to say. */
class DrezelSeergazeDialogue(private val name: String) : DialogueLabeller() {
    companion object {
        fun wants(player: Player): Boolean = Q.stage(player) >= Q.STARTED
    }

    override fun addConversation() {
        exec { player, _ ->
            val at = Q.stage(player)
            val evidence = inInventory(player, Q.GLOVE) && inInventory(player, Q.BOOK_PAGE)
            loadLabel(player, when {
                at == Q.STARTED -> "first"
                at < Q.FOUGHT -> "again"
                at == Q.FOUGHT -> "report"
                at == Q.SEARCH_TABLE && evidence -> "evidence"
                at == Q.SEARCH_TABLE && getAttribute(player, Q.ATTR_EVIDENCE, false) -> "no-evidence"
                at == Q.SEARCH_TABLE -> "report"
                at < Q.ARRIVED -> "after-evidence"
                at < Q.SEE_DREZEL -> "back"
                at == Q.SEE_DREZEL -> "corpse"
                at == Q.CREMATE -> "suggest-opts"
                at == Q.GOT_KEY -> "key"
                at == Q.GOT_TALISMAN -> "olde"
                at == Q.REPORT_FINAL -> "olde-opts"
                else -> "post"
            })
        }
        label("first")
            npc(DREZEL, "Greetings again adventurer. How go your travels in Morytania? Is it as evil as I have heard?")
            player("Hey, Drezel. I was just talking to an adventurer waiting for a guide down to Burgh de Rott; he said he saw some suspicious people near the entrance of Paterdomus. Do you know anything about it?")
            npc(DREZEL, "I'm very sorry, $name, I've been busy with some of the restoration work that has been going on in the underground section of the temple. I really wouldn't have noticed anything else going on because it's all so exciting!")
            player("Restoration work? How is that exciting?")
            npc(DREZEL, "There's no need for that tone, $name, please try to have some respect for my work here. I was shoring up some supports for the north-most wall in the well antechamber, when I realised that there was something strange about one section of wall.")
            player("Strange?")
            npc(DREZEL, "I did some investigation of the wall facade and found some stairs. I just had to go down and, in so doing, discovered the most amazing thing. It looks like some sort of secret columbarium is down there.")
            player("A columbarium, what's that?")
            npc(DREZEL, "It's a specialised form of burial chamber, where the remains of those that have passed away are stored in coffins which are placed in the walls. It's unique.")
            player("Wow, that sounds really weird. I should go and check it out.")
            exec { player, _ -> Q.setStage(player, Q.TALKED_DREZEL) }
            npc(DREZEL, "I think that's a good idea, $name, but now I'm a bit worried about those suspicious people the adventurer saw going into the main temple. Can you also check that out and report back to me what you discover? I'd really appreciate it.")
            goto("opts1")
        label("again")
            player("Hey, Drezel, what should I do again?")
            npc(DREZEL, "Well, I think you initially wanted to check out the columbarium. But I was also anxious for you to report back to me on the suspicious people that were seen entering the main temple.")
            goto("opts1")
        label("opts1")
            options(
                DialogueOption("columbarium", "Can you explain a bit about the columbarium?"),
                DialogueOption("suspicious", "Who do you think these suspicious people are?"),
                DialogueOption("things", "How are things here?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("columbarium")
            npc(DREZEL, "Sure! The columbarium is a specialised form of burial chamber. Usually, the remains of those that have passed away are stored in coffins which are placed in recepticles in the walls. It's unique. There is something strange, though: a few of the coffins have broken open, and the only things inside are some personal effects, not the bones or ashes you would expect to see.")
            player("Sounds a bit creepy.")
            npc(DREZEL, "It is a bit odd, to be sure. There is also some writing on the coffins which is written in the old tongue. My translation isn't spot on, but essentially goes, '...these worldy gains do I leave to whomever saves me from the dread service of Drakan, the fate worse than death'. What does that mean, 'the dread service of Drakan'? And what about 'the fate worse than death'?")
            player("Hmm, I think I have some ideas.")
            exec { player, _ -> loadLabel(player, menuFor(player)) }
        label("suspicious")
            npc(DREZEL, "I'm sorry, remind me what you said about them again?")
            player("Well, I only know what the mercenary adventurer told me. Apparently, there were some Zamorakian and Saradominist figures seen going into the temple. Based on what the adventurer told me, they were all making an effort to hide their appearance. I'm not sure what it's all about.")
            npc(DREZEL, "Well, it certainly sounds a bit strange - almost like they're working together, which is a bizarre notion. Perhaps it's a good idea for you to check it out. Be careful when going into the temple, but make sure you search all the floors and try to find out what's going on. It could just be an effort by the local authorities to take the temple back from the Zamorakians, though.")
            exec { player, _ -> loadLabel(player, menuFor(player)) }
        label("things")
            npc(DREZEL, "Well, I'm very excited about the research I'm doing on the columbarium. There are some strange slab-like structures, which I believe are funeral pyres. There is a sombre but dignified aura within the room. It's a little sad, but a sense of calm pervades the place.")
            player("And how is Ivan getting along?")
            npc(DREZEL, "Well, he's seemed quite distant recently and keeps himself to himself. I'm afraid that there is very little that I can teach him now. To be honest, I fear that he disagrees with some of the teachings of Saradomin, or at least the interpretation of his teachings. I haven't seen him for a while now, but no doubt he's around here somewhere.")
            goto("opts1")
        label("end")
        label("report")
            npc(DREZEL, "Greetings again adventurer. How go your travels in Morytania? Is it as evil as I have heard?")
            player("Hey, Drezel, what should I do again?")
            npc(DREZEL, "Well, I think you initially wanted to check out the columbarium. But I was also anxious for you to report back to me on the suspicious people that were seen entering the main temple.")
            goto("report-opts")
        label("report-opts")
            options(
                DialogueOption("spies", "I've defeated some Zamorakian spies in Paterdomus!"),
                DialogueOption("columbarium", "Can you explain a bit about the columbarium?"),
                DialogueOption("suspicious", "Who do you think these suspicious people are?"),
                DialogueOption("what-search", "What should I do now?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("spies")
            npc(DREZEL, "Spies you say! How do you know they were spies?")
            player("Well, they were talking about Guthixian Edicts and acting very suspicious.")
            npc(DREZEL, "Is there anyone else left in there to question or get some information out of?")
            player("All of the spies teleported away except two bodyguards who attacked me. I defeated them, but they teleported away before I could finish them off.")
            npc(DREZEL, "Hmm, I wonder why they left two bodyguards behind. Maybe they were afraid they left something behind that could identify them?")
            exec { player, _ -> Q.setStage(player, Q.SEARCH_TABLE) }
            goto("report-opts")
        label("what-search")
            npc(DREZEL, "I think you should go back to the room where you encountered the spies and give it a proper search. You may find something that could help us identify those suspicious people you saw.")
            exec { player, _ -> Q.setStage(player, Q.SEARCH_TABLE) }
            goto("report-opts")
        label("evidence")
            player("Well met, Drezel. I'm back from the temple and have something to report.")
            npc(DREZEL, "Go ahead, $name, I'm listening.")
            player("I investigated the temple and found that there were some Saradominist and Zamorakian conspirators in there, who seemed to be working together. Unfortunately, they spotted me and most of them teleported away, but I managed to defeat two of the Zamorakian bodyguards and I found some clues.")
            npc(DREZEL, "Oh? What did you find?")
            player("I found this Saradominist glove and this map, which seems to come from a Zamorakian map book. I know it's circumstantial, but I really think there may be some sympathisers in both camps who are working together. I remember that they were discussing Guthixian Edicts as well.")
            exec { player, _ ->
                if (removeItem(player, Q.GLOVE) && removeItem(player, Q.BOOK_PAGE)) Q.setStage(player, Q.EVIDENCE_GIVEN)
            }
            npc(DREZEL, "Well, it all sounds a bit strange. In the meantime, I'm going to take that evidence off your hands for safekeeping. We never know when it may come in useful to uncover the true identities of our enemies. Now, $name, I think you owe a certain adventurer a guided trip down to Burgh de Rott - he was certainly helpful in spotting this incident.")
            goto("opts2")
        label("no-evidence")
            player("Well met, Drazel. I'm back from the temple and have something to report.")
            npc(DREZEL, "Go ahead, $name, I'm listening.")
            player("I investigated the temple and found that there were some Saradominist and Zamorakian conspirators in there, who seems to be working together. Unfortunately, they spotted me and most of them teleported away, but I managed to defeat two of the Zamorakian bodyguards and I found some clues.")
            npc(DREZEL, "Oh? What did you find?")
            player("I found a Saradominist glove and a page from a Zamorakian map book, but unfortunately I don't have them with me.")
            npc(DREZEL, "Well, I think I'd really need to see them before I can take all this in. Some proof would go a long way, you know.")
            player("Okay, I think I'll go back to the temple to see if I can find them again. I'm sure they'll still be there.")
        label("after-evidence")
            player("Hi, Drezel, what was I doing?")
            npc(DREZEL, "Tut, tut; forgetful! Well, to begin with, I asked you to take that mercenary adventurer down to Burgh de Rott. He keeps asking when you're going to guide him down there! You should also visit Veliaf when you get there. You also told me about a secret meeting you spied upon, on the top floor of Paterdomus. You managed to find some clues and I have them in safekeeping.")
            player("Ah, yes, that's right. Those agents in the temple were talking about Guthixian Edicts and it seemed that they were Saradominist and Zamorakian sympathisers.")
            goto("opts2")
        label("opts2")
            options(
                DialogueOption("means", "What do you think this means?"),
                DialogueOption("edicts", "Do you think this has anything to do with the Guthixian Edicts?"),
                DialogueOption("what-escort", "What should I do now?"),
                DialogueOption("columbarium", "Can you explain a bit about the columbarium?"),
                DialogueOption("veliaf", "I've forgotten where Veliaf is!")
            )
        label("means")
            npc(DREZEL, "This is quite troubling, $name. Bless Saradomin's beard that you discovered this and survived your ordeal. This information may help us to figure out the larger struggle - if we're given sufficient time, of course.")
            goto("opts2")
        label("edicts")
            npc(DREZEL, "Hmm, what makes you ask that, $name? I know you well enough now, you usually have some ideas before asking your questions.")
            player("Well, it just seems a bit strange that although Saradominist and Zamorakian agents were working together, not one of the group seemed to represent Guthix. If the group were trying to find a way to live together, trying to ease old aggressions, surely some sort of Guthixian mediation would have been helpful.")
            npc(DREZEL, "A good point. Guthixian druids have usually been at the forefront of easing tensions between warring factions, especially between the Zamorakian and Saradominist camps.")
            player("So, perhaps the reason Guthixians weren't involved is because they might have interfered with their plans...or maybe the conspirators were planning some joint venture against the Guthixians?")
            npc(DREZEL, "Saradominists and Zamorakians working together against the followers of Guthix? Sounds a little strange, don't you think? But, then again...it certainly seems, in some strange way, to make some sense...")
            player("This is all getting a little bit scary!")
            goto("opts2")
        label("what-escort")
            npc(DREZEL, "Good question, $name, and I have the perfect answer! Take that mercenary adventurer down to Burgh de Rott! He's very keen to get down there, and he did you a favour by tipping you off about those people going into Paterdomus.")
            player("Well, I suppose he did give me some useful information, so guess I owe him that much.")
            npc(DREZEL, "Indeed, $name, he certainly was observant to have noticed such slight details. I'll bet that Veliaf and the Myreque movement in Burgh de Rott and Meiyerditch will be pleased to have your continued assistance, too.")
            player("Oh, yes, I'll stop in and see Veliaf as well. I'll bet the Myreque are still holed up in that dirty old inn basement. It was a filthy job having to clean that place up, I remember.")
            goto("opts2")
        label("veliaf")
            npc(DREZEL, "Oh, come now, $name, I'm sure you must remember. I certainly do because you told me all about it.")
            player("Well, stop being all smug and tell me!")
            npc(DREZEL, "Oh, very well, but your manners are deteriorating all the time. You explained that, when you got to Burgh de Rott, you cleaned up the basement of an inn for the Myreque to have a base.")
            player("Ah, yes. The inn basement. Thanks, Drezel.")
            options(
                DialogueOption("means", "What do you think this means?"),
                DialogueOption("edicts", "Do you think this has anything to do with the Guthixian Edicts?"),
                DialogueOption("what-escort", "What should I do now?"),
                DialogueOption("columbarium", "Can you explain a bit about the columbarium?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("back")
            player("What should I do now?")
            npc(DREZEL, "You were on a mission for Veliaf in the Sanguinesti region of Morytania, weren't you? I'm afraid I've been a bit too busy with my research on the columbarium to really keep abreast of your travels, my friend. It was remiss of me, but it's not every day you get the chance to research such a fascinating find.")
            goto("back-opts")
        label("back-opts")
            options(
                DialogueOption("columbarium", "Can you explain a bit about the columbarium?"),
                DialogueOption("morytania", "Can you explain a bit about what's going on in Morytania?"),
                DialogueOption("what-back", "What should I do now?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("morytania")
            npc(DREZEL, "Hmrr., that's a big subject, but since you came, the Myreque have managed to get a foothold in the small village of Burgh de Rott in the south of Morytania. Also, you started helping the local refugees in Burgh de Rott get out of Morytania. You also persuaded King Roald to enact a Mercenary Protocol so that soldiers of fortune can reap rewards by fighting the vampyres.")
            player("Wow, that actually sounds like a lot.")
            npc(DREZEL, "You also found an area of Morytania called the Sanguinesti region, which has a city called Meiyerditch. It's a huge ghetto city where people are farmed like cattle by the Vyrewatch who claim a blood tithe from them on a regular basis. So far, there has been limited success in finding ways of fighting back against the vampyres, and the people in the city consider death a pleasant release compared to their daily lives of near constant tithing.")
            player("Hmm, it sounds like there's still a lot to do.")
            npc(DREZEL, "It certainly does, $name, it certainly does.")
            goto("back-opts")
        label("what-back")
            npc(DREZEL, "I think you were on a mission for Veliaf, or perhaps you were working with the Meiyerditch Myreque. Either way, I think you made some notes in your Quest Journal regarding what you should do next. If you're really stuck, I would go and talk to Veliaf in Burgh de Rott. You could also make your way to the Sanguinesti region and talk to your contacts in Meiyerditch.")
            player("Okay, thanks, Drezel.")
            goto("back-opts")
        label("corpse")
            player("Well met, Drezel, I have much news for you. I've been on a mission in the Sanguinesti region and, with the help of some researchers in Meiyerditch, we've been able to create a magical flail that actually harms the Vyrewatch!")
            exec { player, _ -> if (!inInventory(player, Q.VYRE_CORPSE)) loadLabel(player, "no-corpse") }
            player("I managed to destroy one and I have brought you the remains to investigate.")
            npc(DREZEL, "Hmm, this is good news, $name. It's very odd how the corpse has adopted a strange quality to the touch, rather like heavy but well-weathered wood. Oh, my!")
            player("What is it, Drezel? What's wrong?")
            npc(DREZEL, "I sense a terrible turmoil within: a soul lost in oblivion, wracked with guilt and tortured by the lure of evil demonic pleasures. Oh, we must find some way to release this poor soul!")
            exec { player, _ -> Q.setStage(player, Q.CREMATE) }
            player("It's strange you should say that, it sounds very similar to something I've heard before somewhere. Where was it? I'm sure it was in Morytania somewhere, near a temple...in a small village.")
            npc(DREZEL, "I hope you remember soon, $name. Every second this poor being is tortured seems to age me by a month. I pray to Saradomin that you remember and set this poor soul to rest.")
            goto("suggest-opts")
        label("no-corpse")
            player("I managed to destroy a Vyrewatch and I was meant to bring the corpse for you to research it, to see if there was a way to learn more about the Vyrewatch.")
            npc(DREZEL, "Hmm, well, that sounds like good news. Let me see the corpse and I'll see what I can learn.")
            player("Unfortunately, I don't seem to have it on me.")
            npc(DREZEL, "Well, I can't very well research it if you don't have it on you. Bring it to me and I will certainly do my best.")
            player("Okay, will do.")
            goto("suggest-opts")
        label("suggest-opts")
            options(
                DialogueOption("research", "How is your research of the columbarium going?"),
                DialogueOption("veliaf-corpse", "Veliaf asked me to bring this Vyrewatch corpse to you."),
                DialogueOption("what-cremate", "What should I do now?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("research")
            npc(DREZEL, "It's going very well, thanks. I'm quite convinced that the funeral pyres are in some way connected with the columbarium recesses. There are trappings within that some sort of intense religious ceremony took place prior to the coffins being placed into the recesses. And this was followed by the writing that appears on the coffins.")
            player("Remind me again, what did the writing on the coffins say?")
            npc(DREZEL, "Well, the translation isn't perfect, you understand, but my general understanding of the translation is, '..these worldy gains do I leave to whomever saves me from the dread service of Drakan, the fate worse than death'.")
            goto("suggest-opts")
        label("veliaf-corpse")
            npc(DREZEL, "Well, I've already told you we should try to find someway to sanctify its remains and lay the poor creature's tortured soul to rest.")
            goto("suggest-opts")
        label("what-cremate")
            npc(DREZEL, "Well, if your mission for Veliaf is over, I would focus on finding a way to lay the remains of that Vyrewatch to rest. Go visit the columbarium, perhaps some peace in that sepulchral atmosphere will allow you to see a way to do that.")
            goto("suggest-opts")
        label("key")
            player("Hi, Drezel, good news: I've managed to cremate those Vyrewatch remains, I saw the spirit of the creature released, I think it's probably in a better place now.")
            npc(DREZEL, "That is really great news, $name. Saradomin praise you! I had a sense that something else happened down there as well?")
            player("Well, I found an interesting key down there. Look, here it is.")
            line("You show the key to Drezel.")
            npc(DREZEL, "Hmm, that looks really ornate, a little like some of the detailing on the recesses down in the columbarium. You should see if you can use it down there.")
            player("Good idea, I'll go and check it out.")
        label("olde")
            player("Well met, Drezel, I managed to lay that poor Vyrewatch corpse to rest.")
            npc(DREZEL, "I know, $name, it was a really great insight to work out what to do. The columbarium seems filled with a sense of peace, tranquillity and the blessings of a gratefully departed soul.")
            goto("olde-opts")
        label("olde-opts")
            options(
                DialogueOption("why-key", "Why did I get a columbarium key when I cremated the Vyrewatch?"),
                DialogueOption("what-final", "What should I do now?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("why-key")
            npc(DREZEL, "Yes, it seemed a little odd to me as well. My research has shed some light on this, and I think I know what happened. But, it's a long story...")
            player("Okay, go on.")
            npc(DREZEL, "Anyway, my research indicates that the land of Morytania was known as Hallowvale before Drakan and his vampyric kin took over. Apparently, not everyone who lived in Hallowvale was able to escape to Misthalin before Drakan's forces had taken over the realm.")
            player("I think I told you all that, didn't I?")
            npc(DREZEL, "It seems to me that those people who couldn't escape to Misthalin engaged in a special religious ceremony. Petrified of losing their eternal souls to Drakan, they knew they couldn't avoid being taken over by him, so they made a special sort of deal with Saradomin. If someone was to come and save them from Drakan, 'the fate worse than death', and their eternal soul is sent to Saradomin, the saviour will gain the key to their worldy possessions.")
            player("Oh, I see! That makes sense; it must have been a very special ceremony.")
            npc(DREZEL, "Indeed, $name, and thus you see the power and might that is Saradomin.")
            goto("olde-opts")
        label("what-final")
            npc(DREZEL, "I recommend reporting what you've discovered to Veliaf. He may be able to use the information somehow.")
            exec { player, _ -> Q.setStage(player, Q.REPORT_FINAL) }
            player("Oh, I hope not, I'm bushed!")
            goto("olde-opts")
        label("post")
            player("Hey, Drezel, how are things?")
            npc(DREZEL, "Everything seems to be going okay, $name, but I hear from the Burgh de Rott refugees that incidents of Vyrewatch activities are increasing on the Temple Trek and Burgh de Rott Ramble routes.")
            player("Yes, it's quite disturbing, but with the Ivandis Flail, we're soon going to teach them the error of their ways. At last, Drezel, the Myreque are fighting back!")
    }

    private fun menuFor(player: Player): String {
        val at = Q.stage(player)
        return when {
            at < Q.FOUGHT -> "opts1"
            at <= Q.SEARCH_TABLE -> "report-opts"
            at < Q.ARRIVED -> "opts2"
            at < Q.SEE_DREZEL -> "back-opts"
            at <= Q.GOT_KEY -> "suggest-opts"
            else -> "olde-opts"
        }
    }
}

/** Veliaf Hurtz in the Burgh de Rott inn's basement (and the Mort Myre hideout's copy of him). */
class VeliafSeergazeDialogue(private val name: String, private val boyGirl: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val at = Q.stage(player)
            loadLabel(player, when {
                at == Q.ARRIVED -> "ivan"
                at == Q.GOT_CRATE && !Q.owns(player, Q.CRATE) -> "crate-again"
                at == Q.GOT_CRATE -> "talk"
                at in Q.DELIVERED until Q.REPORT_VELIAF -> "talk-later"
                at == Q.REPORT_VELIAF -> "brief"
                at in Q.SEE_DREZEL until Q.REPORT_FINAL -> "brief-again"
                at == Q.REPORT_FINAL -> "complete"
                at >= Q.COMPLETE -> "post"
                else -> "hello"
            })
        }
        label("hello")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
        label("ivan")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
            exec { player, _ -> if (getAttribute(player, "/save:seergaze:told-veliaf", false)) loadLabel(player, "news-opts") }
            player("I'm sorry to say that Ivan tricked me into bringing him down to Burgh de Rott...")
            npc(VELIAF, "I'm really quite angry about that! I know it's not really your fault, but he just doesn't realise the dangers down here and I'd have expected you to check a bit more before setting off with someone so young.")
            player("There's no need to take it out on me! Anyway, he's not so young. It's dangerous for all of us, and he's a part of this group. He accepts the dangers like everyone else in the Myreque. Why are you so concerned, anyway?")
            npc(VELIAF, "It's complicated. Ivan is our special charge. I don't want to go into details, but we need to ensure his safety and this isn't really a safe place.")
            player("Well, ten out of ten for secrecy. You should talk to Drezel about keeping things under your hat. You'd get on like a house on fire. Anyway, let's not argue, there's plenty of other, more useful things for me to be doing, I'm sure.")
            exec { player, _ -> setAttribute(player, "/save:seergaze:told-veliaf", true) }
            npc(VELIAF, "You're right, $name, and I do have a job for you when you've finished being impertinent to your direct superior! But maybe you've got some news for me as well? Remember, you're our connection to the outside world. What have you got to tell me?")
            goto("news-opts")
        label("news-opts")
            options(
                DialogueOption("forces", "Saradominist and Zamorakian forces may be working together."),
                DialogueOption("job", "Do you have a job for me?"),
                DialogueOption("going-on", "What's been going on down here?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("forces")
            npc(VELIAF, "What?")
            player("It's not certain, but I really feel that something strange is going on.")
            npc(VELIAF, "Okay, start from the top...what happened?")
            player("Well, actually, it was Ivan who gave me the tip-off. He saw some suspicious sorts going into Paterdomus, so I checked it out. I went up to the top floor and there were six guys in there, plotting away. Two Zamorakian bodyguards had a go, and they were tough: switching prayers, changing attack styles...")
            npc(VELIAF, "They sound like experienced fighters...but you defeated them - good job. I've come to rely on you, it would have been a shame to lose you. Six guys, you say?")
            player("Yeah, I reckon three Zamorakians and three Saradominists.")
            npc(VELIAF, "Working together? No, it couldn't be...")
            player("I saw it with my own eyes.")
            npc(VELIAF, "Hmm, I never would have considered that. Very strange. The only thing I can think of is that they're part of some splinter group.")
            player("Well, I guess we won't properly know through speculation, best to keep our eyes peeled and our ears to the ground.")
            goto("news-opts")
        label("job")
            npc(VELIAF, "I do indeed. The letter you brought back from Safalaan mentioned that they needed some basic provisions. I've got them all stored in a crate, I just need you to deliver it for me.")
            player("Is that it? I'm a delivery $boyGirl?")
            npc(VELIAF, "Well, I have an inkling that Safalaan will have some task for you. Word has reached us that a researcher is working on a new weapon to try to defeat the Vyrewatch. My guess is that they could probably get a bit further if you're on hand. You certainly came up with the goods when discovering the Rod of Ivandis.")
            player("Okay, then...let's have the crate of provisions.")
            exec { player, _ ->
                if (!Q.owns(player, Q.CRATE)) addItemOrDrop(player, Q.CRATE)
                Q.setStage(player, Q.GOT_CRATE)
            }
            item(Item(Q.CRATE), "Veliaf gives you a crate stacked with provisions.")
            npc(VELIAF, "Of course, I'm assuming you remember the way!")
            player("Hey, I know that route like the back of my hand. Take the boat around to the Sanguinesti region, then follow the sickle signs to the base. How hard can it be? Anyway, if I get stuck, I can still talk to Old Man Ral, he'll set me straight.")
            goto("opts1")
        label("going-on")
            npc(VELIAF, "The influx of mercenaries is certainly helping, although we've not been able to make any impact on the Vyrewatch yet. We are managing to reduce the impact of the juvinates, though. Blood tithes in outlying settlements seem to have been reduced.")
            player("Sounds good.")
            npc(VELIAF, "It's a start, but there's so much more we need to do. I don't need to tell you how people are suffering in Meiyerditch. The stories I hear coming out of that place chill my blood. I wish we could just find some way to take those Vyrewatch down, then we'd have a real chance of bloodying Drakan's nose.")
            exec { player, _ -> if (Q.stage(player) >= Q.DELIVERED) loadLabel(player, "later-opts") else if (Q.stage(player) == Q.ARRIVED) loadLabel(player, "news-opts") }
            goto("opts1")
        label("talk")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
            goto("opts1")
        label("opts1")
            options(
                DialogueOption("what-crate", "What should I do now?"),
                DialogueOption("going-on2", "What's been going on down here?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("what-crate")
            npc(VELIAF, "I need you to take that provisions crate I gave you to the Sanguinesti Myreque base.")
            player("Is that it?")
            npc(VELIAF, "Well, I have an inkling that Safalaan will have some task for you. Word has reached us that he has a researcher there who's working on a new weapon to try to defeat the Vyrewatch. My guess is that they could probably get a bit further if you're on hand. You certainly came up with the goods when discovering the Rod of Ivandis.")
            player("Okay, then, I'd better get on with the job.")
        label("going-on2")
            npc(VELIAF, "The influx of mercenaries is certainly helping, although we've not been able to make any impact on the Vyrewatch yet. We are managing to reduce the impact of the juvinates, though. Blood tithes in outlying settlements seem to have been reduced.")
            player("Sounds good.")
            npc(VELIAF, "It's a start, but there's much more we need to do. I don't need to tell you how people are suffering in Meiyerditch - the stories I hear coming out of that place chill my blood. I wish we could just find some way to take them down, then we'd have a real chance of bloodying Drakan's nose.")
            goto("what-crate")
        label("crate-again")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
            exec { player, _ -> addItemOrDrop(player, Q.CRATE) }
            item(Item(Q.CRATE), "Veliaf gives you a crate stacked with provisions.")
            goto("opts1")
        label("talk-later")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
            goto("later-opts")
        label("later-opts")
            options(
                DialogueOption("going-on", "What's been going on down here?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("brief")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
            player("Hey, Veliaf, well met. Great news: we've created an artefact that actually harms the Vyrewatch!")
            npc(VELIAF, "May Saradomin be praised! Tell me all about it.")
            goto("brief-opts")
        label("brief-again")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
            goto("brief-opts")
        label("brief-opts")
            options(
                DialogueOption("kills", "The Flail of Ivandis kills Vyrewatch!", "The Flail of Ivandis kills Vyrewatch! The researcher at the Sanguinesti Myreque base had some ideas about improving the Rod of Ivandis. I did some research with the local fighters within the Myreque base, they were great."),
                DialogueOption("strange", "Something strange happened with Safalaan!"),
                DialogueOption("killed", "I killed a Vyrewatch!"),
                DialogueOption("what-drezel", "What should I do now?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("kills")
            npc(VELIAF, "Hmm, the struggle against the vampyres requires everyone's efforts, from the most experienced fighter to the most wizened old maid. But tell me of its construction, that's what I am most interested to hear about.")
            player("Yes, it's a fascinating subject. Essentially, the researcher discovered that the vampyres have a limited mind-reading ability allowing them to comprehend which combat move we're likely to make next, so they can defend against it and reduce damage. Well, we worked out that the flail is the least predictable weapon to fight with, so even if the vampyres did understand our intention, we may not have the experience to pull that attack off and land a rather unexpected hit which the vampyres couldn't defend against.")
            npc(VELIAF, "Bless Saradomin's beard!")
            player("The flail itself is constructed from a Rod of Ivandis with 10 charges, a length of silvthril chain and a blessed silver sickle, which has had an emerald placed into it which is then enchanted.")
            npc(VELIAF, "Great story, $name.")
            goto("brief-opts")
        label("strange")
            npc(VELIAF, "I'm not sure I want to hear this...")
            player("Safalaan, myself and two other Myreque fighters had gone into the tunnels under the Meiyerditch ghetto. We ran into a couple of Vyrewatch who killed one of the Myreque fighters immediately, the other simply ran away utterly petrified. Safalaan and myself tried to keep them at bay, looking for an opportunity to get away, but it seemed impossible. Safalaan was getting beaten up pretty badly. Suddenly, he got knocked unconscious...")
            npc(VELIAF, "Oh, no!")
            player("I thought we were done for, I really did. Then, slowly, but also very naturally, his unconscious body lifted up from ground...")
            npc(VELIAF, "No!")
            player("It happened...it levitated there, and a sense of power, a shimmering blue light, came from his battered and unconscious body until suddenly... Pow!")
            npc(VELIAF, "What? He exploded?")
            player("No! Of course not! A burst of supernatural power exploded from his body, knocking the stuffing out of the Vyrewatch - they flapped away weakly, barely able to stay aloft. When their wits returned they beat a hasty - and cowardly - retreat!")
            npc(VELIAF, "Bravo! What an excellent story! Of course, it must be utter fiction. But your imagination seems as lively as a playful kitten in a warehouse full of balls of wool.")
            player("It's true, I tell you! Not a word of a lie!")
            npc(VELIAF, "Of course, $name, of course...whatever you say.")
            goto("brief-opts")
        label("killed")
            npc(VELIAF, "With the Flail of Ivandis?")
            player("Yes! Safalaan says we should study its corpse to see if it reveals any details about better ways to kill them. The corpse has become hard like iron, but is as light as wood. Safalaan reckons that Drezel might have some ideas about what it means.")
            npc(VELIAF, "Well, as a priest, Drezel is quite well versed in the burial rites that have been observed for many years. His knowledge and intuition should serve you well in this matter.")
            player("So, you think I should show the corpse to Drezel?")
            npc(VELIAF, "That's what I'd do, friend. At the worst, he'll probably tell you who can help with the corpse.")
            goto("brief-opts")
        label("what-drezel")
            npc(VELIAF, "My best suggestion is to take a Vyrewatch corpse to Drezel and see what he makes of it. Report back to me when you get some answers.")
            exec { player, _ -> Q.setStage(player, Q.SEE_DREZEL) }
            player("Okay, that seems like a good plan.")
            goto("brief-opts")
        label("complete")
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
            player("I visited Drezel like you asked, Veliaf, and had great success. I was able to find a way to bring peace at last to the spirit inside the dead Vyrewatch.")
            npc(VELIAF, "Tell me all about it, $name.")
            player("Well, I was able to place the Vyrewatch on a pyre in the Paterdomus Columbarium with some pyre logs. I then set fire to it. The remains burned and the spirit was released, leaving a special key on a nearby pedestal.")
            npc(VELIAF, "A key, you say? What does it do?")
            player("The key opened a special receptacle in one of the walls of the columbarium and I found an unbelieveable treasure.")
            npc(VELIAF, "What was it? I have to know!")
            player("I found a blood talisman!")
            npc(VELIAF, "Saradomin's beard!")
            player("I know, I nearly fainted! I believe there is plenty more treasure locked up in that columbarium ready for anyone who can release the spirits of the terrible Vyrewatch that patrol Meiyerditch.")
            npc(VELIAF, "As if you'd need treasure to motivate you to kill those terrible beasts!")
            player("Well, I'm not primarily motivated by the treasure, though it certainly does help to fund my adventuring and, of course, lending a hand to worthy causes. But think about it, Veliaf: it should motivate the mercenaries like never before!")
            npc(VELIAF, "Oh, yes, I hadn't thought of that. Good thinking! Anyway, $name, I think you've completed a very worthwhile mission. Congratulations! I'd like to give you something as a token of appreciation! And, once again, congratulations on a job well done.")
            exec { player, _ -> if (Q.stage(player) == Q.REPORT_FINAL) finishQuest(player, Quests.LEGACY_OF_SEERGAZE) }
            line("Veliaf gives you a three-charge Tome of Experience, 2nd Edition.")
        label("post")
            exec { player, _ ->
                val tomes = intArrayOf(Q.TOME_3, Q.TOME_2, Q.TOME_1)
                if (!getAttribute(player, "/save:seergaze:tome-read", false) && tomes.none { Q.owns(player, it) }) loadLabel(player, "lost-tome")
            }
            player("Well met, Veliaf, it's good to see you again.")
            npc(VELIAF, "Likewise, $name, what news is there from your many travels?")
        label("lost-tome")
            player("I've lost my Tome of Experience, Volume II!")
            npc(VELIAF, "Hmm, okay, let's see if I have another one for you...Ah, here we go!")
            exec { player, _ -> addItemOrDrop(player, Q.TOME_3) }
        label("end")
    }
}

/** Ivan Strom in the inn's basement once he is home. */
class IvanSeergazeDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (Q.complete(player)) "post" else "home") }
        label("home")
            npc(IVAN, "Hey, thanks for helping get back down to Burgh de Rott. I'm pleased to be back with my brothers of the Myreque!")
            player("You're gonna get me into a lot of trouble one of these days! If not already!")
            npc(IVAN, "Ah, don't worry, Veliaf will mellow with age!")
            player("I'm not sure how much longer he's got...he's already ancient!")
        label("post")
            npc(IVAN, "$name! Good to see you again.")
            player("You too, Ivan. How are things going?")
            npc(IVAN, "Well, the vampyres are certainly increasing the pressure, but I'm confident that we will be victorious. I'm being allowed to help out more and more, now I'm getting older.")
            player("Glad to hear it!")
    }
}

/** Flaygian Screwte, the Meiyerditch Myreque's researcher. */
class FlaygianDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val at = Q.stage(player)
            loadLabel(player, when {
                at == Q.GOT_CRATE && inInventory(player, Q.CRATE) -> "crate"
                at < Q.DELIVERED -> "busy"
                at == Q.DELIVERED -> "after-crate"
                at == Q.RESEARCH && inInventory(player, Q.COMBAT_BOOK) && getAttribute(player, Q.ATTR_ASKED_FIGHTER, false) -> "book"
                at == Q.RESEARCH && getAttribute(player, Q.ATTR_ASKED_FIGHTER, false) -> "wild"
                at == Q.RESEARCH -> "what-to-do"
                at == Q.FIND_FURNACE && Q.furnace(player) >= 6 -> "functional"
                at == Q.FIND_FURNACE -> "dysfunctional"
                at == Q.FURNACE_LIT -> "functional"
                at == Q.MAKE_CHAIN && inInventory(player, Q.CHAIN) -> "chain"
                at == Q.MAKE_CHAIN -> "again"
                at == Q.GAVE_PARTS -> "go-safalaan"
                else -> "busy"
            })
        }
        label("busy")
            player("Hey there, Flaygian, well met!")
            npc(FLAYGIAN, "Well met, $name, thanks for the provisions!")
        label("crate")
            player("Hey there...I've brought you some provisions from the Burgh de Rott base.")
            exec { player, _ -> if (removeItem(player, Q.CRATE)) Q.setStage(player, Q.DELIVERED) }
            npc(FLAYGIAN, "Fantastic, these things'll help out a lot.")
            goto("opts1")
        label("after-crate")
            player("Hey there, Flaygian, well met!")
            npc(FLAYGIAN, "Well met, $name, thanks for the provisions!")
            player("What things were in the crate?")
            npc(FLAYGIAN, "Oh, just some handy items which we'll need for our research. Some food and potions for the local fighters and sick folk.")
            goto("opts1")
        label("opts1")
            options(
                DialogueOption("things", "What things were in the crate?"),
                DialogueOption("how", "How are things going here?"),
                DialogueOption("research", "How's the research going?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("things")
            npc(FLAYGIAN, "Oh, just some handy items which we'll need for our research. Some food and potions for the local fighters and sick folk.")
            goto("opts1")
        label("how")
            npc(FLAYGIAN, "It's still a terrible existence living every day living in fear, but there's a sense of hope since you turned up on the scene. Personally, I've been researching the book on haemalchemy. It's been a tricky task requiring a lot of pattern-matching and extensive research into old lore and languages.")
            player("Wow, that sounds pretty complicated, do you have a lot of knowledge in that area?")
            npc(FLAYGIAN, "I am rather experienced, but I don't like to blow my own trumpet. In fact, it's a terrible thing to admit, but the majority of my knowledge is purely theoretical, I'm afraid I'm all thumbs when it comes to doing something practical.")
            player("Well, I don't think you need to worry about that, that's something I seem to have a knack for!")
            npc(FLAYGIAN, "Well, it sounds like we might make a pretty good team, then.")
            goto("opts1")
        label("research")
            npc(FLAYGIAN, "Quite interesting, in fact. I'm trying to deduce what weapon we should use to fight the Vyrewatch.")
            player("How so? Did you find something out from the book on haemalchemy?")
            npc(FLAYGIAN, "As a matter of fact we did, young $name. Of course, we have to interpret quite a bit, but my research indicates something quite startling.")
            player("Oh? What sort of thing?")
            npc(FLAYGIAN, "It's always been difficult to damage vampyres, right? They seem to have an excellent defence against our weapons. It seems they have protection against normal metallic weapons.")
            player("Yes, we know this already.")
            npc(FLAYGIAN, "But they also seem to defend well against the silvthril weapons - the Vyrewatch aren't even damaged by it. From the haemalchemy book, I believe I've found some evidence to support the idea that vampyres, especially Vyrewatch, have a limited mind-reading ability, sort of like an 'imminent danger' sensory perception.")
            player("How does this affect us?")
            npc(FLAYGIAN, "Well, they can sort of 'predict' the next attack manoeuvre, so they can then defend against it or simply move out of its way in time to take no damage at all. It seems to come naturally to them.")
            player("Well, that's terrible! We'll never have a chance against them in hand-to-hand combat if this is true!")
            npc(FLAYGIAN, "Well, I wouldn't be so sure of that, there's more than one way to skin a cat. I've been thinking about it, and the world of hand-to-hand combat isn't always as predictable as you'd think. I hear from many warriors that the tide of a battle has switched over some small, seemingly random detail.")
            goto("opts2")
        label("opts2")
            options(
                DialogueOption("things2", "What things were in the crate?"),
                DialogueOption("how2", "How are things going here?"),
                DialogueOption("research2", "How's the research going"),
                DialogueOption("help", "Can I help in some way?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("things2")
            npc(FLAYGIAN, "Oh, just some handy items which we'll need for our research. Some food and potions for the local fighters and sick folk.")
            goto("opts2")
        label("how2")
            npc(FLAYGIAN, "It's still a terrible existence living every day living in fear, but there's a sense of hope since you turned up on the scene. Personally, I've been researching the book on haemalchemy. It's been a tricky task requiring a lot of pattern-matching and extensive research into old lore and languages.")
            goto("opts2")
        label("research2")
            npc(FLAYGIAN, "Quite interesting, in fact. I'm trying to deduce what weapon we should use to fight the Vyrewatch.")
            goto("opts2")
        label("help")
            npc(FLAYGIAN, "Certainly, that would be great. My research indicates that a weapon which is difficult to master would be a great design for taking down the Vyrewatch. Something raw recruits fear to use and experienced warriors tend to shy away from.")
            player("How could I find out about that weapon?")
            npc(FLAYGIAN, "Well, you could start with some of the local fighters in the Myreque, they possibly have some insight into such matters.")
            options(
                DialogueOption("things2", "What things were in the crate?"),
                DialogueOption("how2", "How are things going here?"),
                DialogueOption("research2", "How's the research going?"),
                DialogueOption("what-to-do", "What should I do now?", skipPlayer = true),
                DialogueOption("end", "Okay, thanks.")
            )
        label("what-to-do")
            player("What should I do now?")
            exec { player, _ -> Q.setStage(player, Q.RESEARCH) }
            npc(FLAYGIAN, "Talk to local fighters, work out which weapon is least predictable, the hardest to handle.")
            player("But surely an unpredictable weapon on its own isn't going to be sufficient to damage the Vyrewatch - we'd know about it already.")
            npc(FLAYGIAN, "Of course not. I believe it's a combination of unpredictability and the special properties of silvthril which will make this weapon succeed where others have failed.")
            player("Ah yes, silvthril, that makes sense. Okay, I'll see if I can find a suitably unpredictable weapon for you!")
            npc(FLAYGIAN, "Now, before you go, I don't want to have to do all the research myself, so look for a way to back up your argument. It's no use unless you can find some secondary source as part of your claim. Let's follow some proper scientific evidence-gathering methods here.")
            player("Scientific evidence? That sounds complicated...")
            npc(FLAYGIAN, "Well, it is somewhat tricky, but I feel certain that with years of practice, like me, you'll prove very useful in the theoretical application of your studies.")
        label("wild")
            npc(FLAYGIAN, "Got any other wild ideas about a weapon which is less predictable?")
            player("Can't you just make a flail and try it?")
            npc(FLAYGIAN, "Not really, no! We just don't ahve the resources! I need some authoritive text which asserts quite plainly that the flail has this level of unpredictability.")
        label("book")
            player("Hey there, I've found a book which backs up what a fighter said, both reckon that flails are the most unpredictable weapon. I think this is what you should try to make.")
            npc(FLAYGIAN, "Interesting, so far so good...but did you do your own research? Which page do I need to read from, I'm a busy man, remember, and I don't want to have to read the entire book!")
            player("Oh, okay, the page number is:-")
            input(true, "Enter amount:")
            exec { player, _ ->
                val page = optInput?.toString()?.trim()?.toIntOrNull()
                if (page != Q.PAGE_ANSWER) loadLabel(player, "wrong-page")
            }
            line("You hand the book over to the researcher. He quickly flicks through the pages and expertly summarises the information at hand.")
            exec { player, _ ->
                if (removeItem(player, Q.COMBAT_BOOK)) {
                    addItemOrDrop(player, Items.HAMMER_2347)
                    addItemOrDrop(player, Items.STEEL_NAILS_1539, 10)
                    Q.setStage(player, Q.FIND_FURNACE)
                }
            }
            npc(FLAYGIAN, "Excellent research, my budding young understudy. Your diligent and observant efforts may be rewarded with another opportunity to prove yourself!")
            player("Oh, so there's something else you'd like me to do?")
            line("Flaygian gives you a hammer and some nails.")
            npc(FLAYGIAN, "Indeed, young $name, and this will require a bit of 'field' work, which Safalaan tells me you're quite accomplished at.")
            player("He flatters me. I just hope I've proven useful to the Myreque cause.")
            npc(FLAYGIAN, "As we all do. Anyway, in order to develop this new weapon we'll need to use the Rod of Ivandis as a base and design a way to make it more powerful. Within the development stage we'll certainly need to use a furnace.")
            player("Okay, well there's one in Burgh de Rott, but it's a bit of a trek. Perhaps we should consider building one here in Meiyerditch?")
            npc(FLAYGIAN, "I'm hoping that won't be necessary. I've learnt through Meiyerditch folklore that there is a building in the north which used to house a furnace. The story goes that the locals complained about its smoke going into their shops and houses, so the owner was forced to move it upstairs to let the smoke blow over the roof tops.")
            player("Okay, interesting story. But if you heard this through folklore, surely the furnace won't be functional anymore even if I do manage to find it!")
            npc(FLAYGIAN, "I think it's worth checking out. I'd like you to head north through the ghetto of Meiyerditch, past the laboratory you found previously. I believe the furnace is near to the northern brick wall. You may need to use a nearby building to help you enter the house with the furnace. Take the nails I gave you: you may be able to make a crude ladder as some of us do when traversing the ghetto. If you find the furnace, see if it's serviceable, otherwise just report back. Good luck.")
        label("wrong-page")
            line("You hand the book over to the researcher. He quickly flicks through the pages and expertly summarises the information at hand.")
            npc(FLAYGIAN, "That's not the right page! I'm not sure you're really helping me here, just getting in my way!")
        label("dysfunctional")
            player("Hey, Flaygian, well met!")
            options(
                DialogueOption("discussed", "What did we discuss last time?"),
                DialogueOption("found", "I've found the furnace!"),
                DialogueOption("what-furnace", "What should I do now?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("discussed")
            npc(FLAYGIAN, "We discussed the making of a new weapon to defeat the Vyrewatch. In order to develop this new weapon we'll need to use the Rod of Ivandis as a base and design a way to make it more powerful. Within the development stage we'll certainly need to use a furnace.")
            player("Okay, well there's one in Burgh de Rott, but it's a bit of a trek. Perhaps we should consider building one here in Meiyerditch?")
            npc(FLAYGIAN, "I'm hoping that won't be necessary. I've learnt through Meiyerditch folklore that there is a building in the north which used to house a furnace. The story goes that the locals complained about its smoke going into their shops and houses, so the owner was forced to move it upstairs to let the smoke blow over the roof tops.")
        label("found")
            npc(FLAYGIAN, "Great, what sort of condition is it in?")
            player("Well, it's not working, if that's what you want to know.")
            npc(FLAYGIAN, "Do you think we can get it to work?")
            player("I'm not sure, but I'll see if I can give it a go.")
            npc(FLAYGIAN, "That would be most appreciated, $name.")
        label("what-furnace")
            npc(FLAYGIAN, "I'd like you to head north through the ghetto of Meiyerditch, past the laboratory you found earlier. From the stories, I believe the house with the furnace is near to the northern brick wall. You may need to use a nearby building to help you enter the house and the furnace should be on the top level. Take the nails I gave you, you may be able to make a crude ladder from a post.")
            player("Any other distinguishing features of the house?")
            npc(FLAYGIAN, "From the local rumours, the house is two buildings north of the laboratory building. It possibly also has a mass of debris in the ground floor. If you find the furnace, see if it's serviceable, otherwise just report back. Good luck and be careful!")
        label("functional")
            player("Well met, Flaygian, I've returned!")
            npc(FLAYGIAN, "Did you manage to find the furnace at all?")
            player("I did, but sad news, my friend: it was damaged and in very poor condition.")
            npc(FLAYGIAN, "Oh, as I feared...")
            player("But I fixed it! It's working!")
            npc(FLAYGIAN, "Oh, oh, wonderful, wonderful, $name! This really is great news!")
            player("Okay, Flaygian, do you have anything else for me to do? I think I'm on a roll here! What else do we need to do in order to get this Vyrewatch weapon into production?")
            exec { player, _ -> Q.setStage(player, Q.MAKE_CHAIN) }
            npc(FLAYGIAN, "Okay, in order to make a flail from the Rod of Ivandis, we'll need to get a length of silvthril chain. There's a mould for creating the silvthril chain in a crate near the ladders. I'll also need something we can use as the flail-head to attach to the chain, so have a think about that while you're on your journey.")
            player("Okay, so you need a length of silvthril chain? I guess I'll need some raw materials to make that.")
            exec { player, _ -> SeergazeScenes.panToBarrel(player) }
            player("And you also want me to have a think about a flail-head to go on the end of the chain to complete the flail. Okay, I think I may have some ideas.")
            exec { player, _ -> SeergazeScenes.resetCamera(player) }
            npc(FLAYGIAN, "If you need some resources, you may find some around here, help yourself, but within reason, okay.")
        label("again")
            player("Sorry, Flaygian, what did you need me to do again?")
            npc(FLAYGIAN, "In order to make a flail from the Rod of Ivandis, we'll need to get a length of silvthril chain. There's a mould for creating the silvthril chain in a crate near the ladders. I'll also need something which we can use as the flail-head, so have a think about that while you're on your journey.")
            player("Okay, so you need a length of silvthril chain? I guess I'll need some raw materials to make that.")
            exec { player, _ -> SeergazeScenes.panToBarrel(player) }
            player("And you also want me to have a think about a flail-head to go on the end of the chain to complete the flail. Okay, I think I may have some ideas.")
            exec { player, _ -> SeergazeScenes.resetCamera(player) }
            npc(FLAYGIAN, "If you need some resources, you may find some around here, help yourself, but within reason, okay. As for the flail-head, it might be best to restrict your search to items that we know can damage these filthy vampyres.")
        label("chain")
            player("Hey, good news: I've made some silvthril chain.")
            npc(FLAYGIAN, "That's really great! You seem to have a knack for this stuff! Oh...but...flaming demonikins! I've still got to have something to use as the flail-head! I just can't think of one! If you can find me something, please show it to me and be sure to have the silvthril chain to hand. I'll take both at the same time!")
            player("What about some of these things in my inventory?")
            npc(FLAYGIAN, "I don't have time to go through all the junk you happen to be carrying around! From my studies, I believe that Vyrewatch, much like vampyre juvinates and juveniles, can only be affected by mithril and silver. If you think you've got an item that would be useful, please show it to me. But make sure you have the silvthril chain on you as well!")
        label("go-safalaan")
            player("What should I do now?")
            npc(FLAYGIAN, "Go and chat with Safalaan! Let him know that development of the Ivandis Flail should be smooth sailing from now on. I'm sure he'll be pleased.")
        label("end")
    }
}

/** Showing Flaygian an item: the blessed silver sickle is the flail-head. */
class FlaygianShowDialogue(private val name: String, private val sickle: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (sickle) "sickle" else "junk") }
        label("junk")
            line("You show the item to the researcher.")
            player("What about this? Do you think this will work as a weight for the Ivandis Flail?")
            npc(FLAYGIAN, "Hmm, sorry, that just doesn't seem to be in any way suitable...have a re-think and pop back when you think you have the answer. Good effort, though, keep trying, I'm sure we'll get there soon. From my studies, I believe that Vyrewatch, much like vampyre juvinates and juveniles, can only be affected by mithril and silver.")
        label("sickle")
            line("You show the researcher your blessed silver sickle.")
            goto("show")
        label("show")
            options(
                DialogueOption("sharpen", "Do you think my blessed silver sickle needs sharpening?"),
                DialogueOption("head", "How about using this as the head for the flail?"),
                DialogueOption("sorry", "Sorry, didn't mean to do that.")
            )
        label("sharpen")
            npc(FLAYGIAN, "Sorry, friend, I have no time for such considerations.")
            line("You show the researcher your blessed silver sickle.")
            goto("show")
        label("head")
            npc(FLAYGIAN, "Hmm, I'm not sure... Hmmmmm.")
            player("Okay, consider it this way: it's the very symbol of Myreque resistance against these vampyres.")
            npc(FLAYGIAN, "You know what, you're right! It's the absolutely perfect thing. With its strange shape it'll be even more unpredictable in combat. Not only will the flail be difficult to wield and use, but the strange shape of the sickle will also add to its unpredictable behaviour.")
            exec { player, _ ->
                if (Q.stage(player) != Q.MAKE_CHAIN || !inInventory(player, Q.CHAIN)) { loadLabel(player, "no-chain"); return@exec }
                if (removeItem(player, Q.SICKLE_B) && removeItem(player, Q.CHAIN)) Q.setStage(player, Q.GAVE_PARTS)
            }
            line("You hand the blessed silver sickle and the silvthril chain to the researcher.")
            player("Yes, I'm sure you're right, most fighters should get used to using it with time!")
            npc(FLAYGIAN, "That's the great and most noble thing about us mortals: with effort and determination, we can adapt to our environment and take on the most difficult of challenges. Great idea, $name, I'm going to work on this right away! I reckon I can get 30 stun charges out of the 'Flail of Ivandis' if I add an emerald into the sickle. I just need to find a way to do this. Oh, well, a researcher's work is never done. Now, I think you should go and let Safalaan know the good news about this, I'm sure he'll be more than pleased.")
        label("no-chain")
            npc(FLAYGIAN, "If you think you've got an item that would be useful, please show it to me. But make sure you have the silvthril chain on you as well!")
        label("sorry")
    }
}

/** Andiess Juip, Kael Forshaw and Mekritus A'hara in the hideout. Only Andiess and Kael know about flails. */
class FighterDialogue(private val npcId: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val at = Q.stage(player)
            val asked = getAttribute(player, Q.ATTR_ASKED_FIGHTER, false)
            loadLabel(player, when {
                at == Q.RESEARCH && !asked && npcId != MEKRITUS -> "advice"
                asked && at >= Q.RESEARCH -> "thanks-opts"
                else -> "member"
            })
        }
        label("member")
            player("What do you do here?")
            npc(npcId, "I'm helpin' ta protect the base camp. How about you, what are you doing here?")
            player("Oh, I'm trying to help out around here.")
            npc(npcId, "Good, we can always use extra help – just make sure you don't go getting into any trouble or you'll have me to deal with!")
        label("advice")
            options(
                DialogueOption("member", "What do you do here?", skipPlayer = true),
                DialogueOption("questions", "Hi there, I was wondering if I could ask some questions?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("questions")
            npc(npcId, "It depends, what sort of questions?")
            player("Well, you look like a fighter type, perhaps you have some experience with weapons? I need to learn about them.")
            npc(npcId, "Well, I'll try. What do you want to know?")
            player("Flaygian is looking for a weapon we can use to fight against the Vyrewatch.")
            npc(npcId, "Oh yes, okay...")
            player("...the weapon has to be quite difficult to master, and a little bit unpredictable...")
            npc(npcId, "Flail!")
            exec { player, _ -> setAttribute(player, Q.ATTR_ASKED_FIGHTER, true); Q.sync(player) }
            player("Flail?")
            npc(npcId, "Aye, a flail. That'll do ya, although I doubt anyone I know would use such a weapon. It's the bane of any fighter: difficult to use, hard to predict - you can end up hitting yourself if you're not careful!")
            player("You're sure it's a flail? Has anyone used a flail against the Vyrewatch and damaged them?")
            npc(npcId, "Well, a mercenary came down with Verac's flail, and that didn't do anything. I expect that's because it's not made of silver or some such reason. Aye, if I'm not very much mistaken, a flail is what you need for an unpredictable fight. If you don't believe me, you can probably find a book around here which'll tell you exactly the same thing. I think some new recruit was using it for a bit of late-night reading.")
            player("Right, okay...that was simple enough.")
            goto("thanks-opts") // a label is a stage of its own: the line above does not run on into it
        label("thanks-opts")
            options(
                DialogueOption("member", "What do you do here?", skipPlayer = true),
                DialogueOption("thanks", "Thanks for the help earlier with the weapons info."),
                DialogueOption("end", "Okay, thanks.")
            )
        label("thanks")
            npc(npcId, "No problems, hope it helped out. I reckon that Flaygian would be lost without you. He's alright with the mental stuff, just not so good with practicalities!")
            player("Yeah, well, I guess we all have our strengths and weaknesses.")
            npc(npcId, "Yes, of course...I mean, we'd be lost without him, I don't know anyone else who could've deciphered what he did out of that haemalchemy book.")
            goto("thanks-opts")
        label("end")
    }
}

/** Safalaan in the Meiyerditch hideout from the crate onwards; earlier visits are The Darkness of Hallowvale's. */
class SafalaanBaseDialogue(private val name: String) : DialogueLabeller() {
    companion object {
        fun wants(player: Player): Boolean = Q.stage(player) >= Q.GOT_CRATE
    }

    override fun addConversation() {
        exec { player, _ ->
            val at = Q.stage(player)
            loadLabel(player, when {
                at < Q.GAVE_PARTS -> "busy"
                at == Q.GAVE_PARTS -> "proposition"
                at < Q.BACK_AT_BASE -> "meet-there"
                at == Q.BACK_AT_BASE -> "prototype"
                at == Q.MAKE_FLAIL && Q.hasFlail(player) -> "made"
                at == Q.MAKE_FLAIL -> "remind"
                at == Q.FIELD_TEST && inInventory(player, Q.VYRE_CORPSE) -> "success"
                at == Q.FIELD_TEST -> "field"
                at < Q.COMPLETE -> "orders"
                else -> "post"
            })
        }
        label("busy")
            player("Well met, Safalaan!")
            npc(SAFALAAN, "Well met, friend! I'm very sorry, but you've caught me at a bit of a busy time. Could you discuss any issues with Flaygian, our researcher, I'm sure he'll have plenty of things for you to do.")
            npc(ANDIESS, "Anyway, boss, we reckon that door in the laboratory...")
            player("Oh, sorry if I interrupted.")
        label("proposition")
            player("Flaygian says to report that the development of the Ivandis Flail is well underway. It should be smooth sailing!")
            npc(SAFALAAN, "It's nice to see you again, $name, and that's great news. Hopefully, Flaygian will come up with a solution to the Vyrewatch problem. But onto other matters. I have a proposition for you, $name, please allow me to introduce you to Andiess Juip.")
            npc(ANDIESS, "Well met, nice to meet you.")
            npc(SAFALAAN, "...and Kael Forshaw.")
            npc(KAEL, "Well met, friend.")
            player("Well met, both of you!")
            npc(SAFALAAN, "The three of us are thinking about exploring the laboratory.")
            npc(ANDIESS, "It would be great to have someone with your skill and experience, just in case we run into trouble.")
            player("What do you hope to do in the room?")
            npc(SAFALAAN, "Well, we really want to see if the room leads anywhere. There's a very solid door in the laboratory, but we can't seem to get it open.")
            npc(KAEL, "The cavern in that part of the room is quite weak. We reckon it will fall down if we try to force the doors, so we're going to see if there's another way through.")
            player("Okay, I'm going to think about it.")
            npc(SAFALAAN, "Fair enough, if you decide to come along, meet us there!")
            npc(KAEL, "Safalaan, do you think we should take anything with us? You know, to try to get through the door?")
            npc(ANDIESS, "I say we just get there, do a good recon, then come back for anything else we need.")
            npc(SAFALAAN, "Kael, what sort of things do you think we'll need?")
            npc(KAEL, "Hmm, good question, the door has a really solid construction.")
            npc(ANDIESS, "That's a good point: it's a very solid and well-made door, good quality construction.")
            exec { player, _ -> Q.setStage(player, Q.EXPEDITION) }
            npc(SAFALAAN, "Okay, well, I think we'll head off in a bit - see you there, $name.")
        label("meet-there")
            player("What should I do now?")
            npc(SAFALAAN, "I've already told you once! We're heading off to the laboratory soon to find out where the door leads. Meet us there, okay?")
            player("Will I need to bring anything?")
            npc(SAFALAAN, "Well, Kael and Andiess were just discussing that.")
            npc(ANDIESS, "Yeah, the door is very well constructed, I'm not sure how we'll get through it.")
            npc(KAEL, "That's a good point: it's a very solid and well-made door, good quality construction - especially considering the roof is almost entirely supported by the door.")
            npc(SAFALAAN, "Well, I think we're gonna make a decision and then just head off - we'll meet you there, okay?")
            player("Okay.")
        label("prototype")
            player("Hi, Safalaan, how are you?")
            npc(SAFALAAN, "Oh, I'm okay, you know me! Listen, about what happened back in the tunnels: I want you to keep that quiet, okay? At some point we'll talk about it, but not now - we have other things to do.")
            player("Err, okay, if that's what you want...But I am very curious.")
            npc(SAFALAAN, "I understand, but there's just no time for this. I don't really understand it myself. Anyway, it looks like my researcher Flaygian has had enough of trying to make this 'Flail of Ivandis'. He left a bunch of stuff on my desk. Do you think you could sort it all out for me?")
            player("Sure, I can look into it!")
            exec { player, _ -> if (freeSlots(player) < 4) loadLabel(player, "no-space") }
            npc(SAFALAAN, "Great, here...take this stuff off me.")
            exec { player, _ ->
                if (freeSlots(player) >= 4 && Q.stage(player) == Q.BACK_AT_BASE) {
                    addItem(player, Items.ROD_OF_IVANDIS10_7639)
                    addItem(player, Q.CHAIN)
                    addItem(player, Q.SICKLE_B)
                    addItem(player, Items.EMERALD_1605)
                    Q.setStage(player, Q.MAKE_FLAIL)
                }
            }
            line("Safalaan gives you some items.")
            player("Blimey!")
        label("no-space")
            npc(SAFALAAN, "He's left quite a bit of stuff here. You'll need four empty inventory slots for me to give you all this stuff. Come back when you have four empty slots.")
        label("remind")
            player("Hi, Safalaan, what should I do now?")
            npc(SAFALAAN, "Hi, $name. I gave you some items that my researcher, Flaygian, left on my desk. I asked if you could sort them out. I think Flaygian was trying to make something useful to us - the 'Flail of Ivandis' - when he left.")
            goto("remind-opts")
        label("remind-opts")
            options(
                DialogueOption("why", "Why can't Flaygian do this?"),
                DialogueOption("items", "Remind me what things you gave me?"),
                DialogueOption("what-flail", "What should I do now?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("why")
            npc(SAFALAAN, "I think he's already tried as hard as he can. I have the feeling he's very angry and frustrated at not being able to finish it himself, so he's probably popped outside for some fresh air. To be honest, I think he's more of a theoretical researcher, not as hands-on as you seem to be. Hopefully, he'll calm down and come back soon.")
            player("Well, he may be frustrated and angry, but he should still have persevered, like you and I do. Seems like a bit of an easy way out to me.")
            npc(SAFALAAN, "Well, I think some people have greater reserves of patience than others. Flaygian is certainly very clever and I doubt we would have discovered much from the book on haemalchemy if it wasn't for him. We all have our strengths and weaknesses, $name.")
            goto("remind-opts")
        label("items")
            npc(SAFALAAN, "Oh, let me think now...yes, I think it was a ten-charge 'Rod of Ivandis', a length of silvthril chain and a blessed silver sickle.")
            exec { player, _ ->
                // a lost part comes back from the desk, so the flail can always be finished
                if (!Q.hasFlail(player) && Q.RODS.none { Q.owns(player, it) }) addItemOrDrop(player, Items.ROD_OF_IVANDIS10_7639)
                val sickles = intArrayOf(Q.SICKLE_B, Q.SICKLE_EMERALD, Q.SICKLE_ENCHANTED)
                if (!Q.hasFlail(player) && sickles.none { Q.owns(player, it) }) addItemOrDrop(player, Q.SICKLE_B)
                if (!Q.hasFlail(player) && !Q.owns(player, Q.CHAIN)) addItemOrDrop(player, Q.CHAIN)
                if (!Q.hasFlail(player) && !Q.owns(player, Q.SICKLE_EMERALD) && !Q.owns(player, Q.SICKLE_ENCHANTED) && !Q.owns(player, Items.EMERALD_1605) && !getAttribute(player, Q.ATTR_EMERALD, false)) {
                    setAttribute(player, Q.ATTR_EMERALD, true) // one more; after it any emerald will do
                    addItemOrDrop(player, Items.EMERALD_1605)
                }
            }
            goto("remind-opts")
        label("what-flail")
            npc(SAFALAAN, "I'd really appreciate it if you could look into the work that Flaygian was doing with the Flail of Ivandis and complete that.")
            player("But I'm not sure how to do that!")
            npc(SAFALAAN, "Hmm, maybe he left some information lying around that would help him? Just check and see if there are any notes you can use.")
            player("Okay, I'll go and check.")
            goto("remind-opts")
        label("made")
            player("Hi, Safalaan, I've made the Ivandis Flail!")
            npc(SAFALAAN, "Incredible! There seems to be no end to your talents, $name!")
            player("Do you really think that this can damage Vyrewatch?")
            npc(SAFALAAN, "We really hope so, $name, the survival of the Myreque may actually rest on this weapon! In fact, I think this should be your next mission!")
            player("Mission? What do you mean?")
            exec { player, _ -> Q.setStage(player, Q.FIELD_TEST) }
            npc(SAFALAAN, "I know it sounds dangerous, but go and test that flail on a Vyrewatch in hand-to-hand combat. If you're able to destroy the thing, all well and good! But don't risk anything! If there are any remains, bring them here so we can research them!")
            player("Okay, then! Here I go! One dead Vyrewatch coming right up!")
        label("field")
            player("Hi, Safalaan, what should I do now?")
            npc(SAFALAAN, "Well, you were telling me about that Flail of Ivandis you made. I was hoping you could do some field work with it.")
            player("Field work?")
            npc(SAFALAAN, "Exactly. See if the Flail of Ivandis has the ability to harm the Vyrewatch. If you manage to kill one, bring any remains here so we can do some research on them.")
            player("Okay, then!")
        label("success")
            player("Good news, Safalaan: the Ivandis Flail is a Vyrewatch killer!")
            npc(SAFALAAN, "What great news, $name! Okay, well, as Flaygian still hasn't returned, it seems as if we can't really do any research on the remains.")
            player("Oh, that's a bit annoying! I came all the way back...")
            exec { player, _ -> Q.setStage(player, Q.REPORT_VELIAF) }
            npc(SAFALAAN, "$name! You're a private in the Myreque, we each have to bear some hardships! Now, report to Veliaf and brief him on what happened here.")
            player("Yes, sir!")
            npc(SAFALAAN, "Then take some Vyrewatch remains to Drezel to see what his thoughts are: see if he can get any useful information on more effective ways of killing these beasts. Report any findings to Veliaf!")
            player("Yes, sir!")
            npc(SAFALAAN, "Well, those are your orders, private: move out!")
        label("orders")
            player("Sorry, sir, what was it I should be doing again?")
            npc(SAFALAAN, "$name! You're a private in the Myreque, you should not be forgetting your orders!")
            player("No, sir! Sorry, sir!")
            npc(SAFALAAN, "Report to Veliaf and brief him on what has happened here regarding our expedition of the tunnels, the development of the Flail of Ivandis, and the killing of a Vyrewatch!")
            player("Yes, sir!")
            npc(SAFALAAN, "Then take some Vyrewatch remains to Drezel to see what his thoughts are: see if he can get any useful information on more effective ways of killing these beasts! Report any findings to Veliaf!")
            player("Yes, sir!")
            npc(SAFALAAN, "Well, those are your orders, private: move out!")
        label("post")
            options(
                DialogueOption("orders-done", "I've completed your orders, sir!"),
                DialogueOption("ordeal", "Sir, have you recovered from your earlier ordeal?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("orders-done")
            npc(SAFALAAN, "Good, at ease, private! Now, see if you can't help the Myreque by taking down some of those Vyrewatch. I've heard they're now plaguing the swamps!")
            player("Oh? What did you hear?")
            npc(SAFALAAN, "We've heard that some mercenaries from Paterdomus were attacked on the way down and that some Burgh de Rott refugees were attacked on the trip to Paterdomus. You need to take care when you do those treks from now on, friend!")
            player("You don't need to worry about that, sir! In fact, it may be time to start warning the Vyrewatch about us!")
            npc(SAFALAAN, "You might be right, $name, you just might be right!")
            goto("post")
        label("ordeal")
            npc(SAFALAAN, "Ah, $name, you mean with the Vyrewatch in that cavern? Remind me of it again would you? But quietly, we don't want everyone to hear.")
            player("Well, Sir, you started floating in the air and an effervescent blue glow appeared around you. It slowly increased in intensity and finally a surge of power coursed through your unconscious body and the attacking Vyrewatch were instantly weakened and fled. It was quite a display and probably saved both of our lives.")
            npc(SAFALAAN, "Oh dear, that certainly sounds quite odd, and I'm still not entirely sure what happened myself.")
            goto("ordeal-opts")
        label("ordeal-opts")
            options(
                DialogueOption("before", "Has it ever happened before?"),
                DialogueOption("why-happen", "Do you know why it happened?"),
                DialogueOption("power", "Do you think we can use this 'power' against the vampyres?"),
                DialogueOption("post-back", "Okay, thanks.")
            )
        label("before")
            npc(SAFALAAN, "I'm told it has, at least some of my men have told me about it, but I can't really be sure. It's very strange, you know. I have these blank spots in my memory, and I can only assume that something like this must have happened at those times.")
            player("You can still remember this time, though, right? Maybe you just bumped your head the other times.")
            npc(SAFALAAN, "Well, that is possible, but even now I can feel my memory of it fading. I am sure that vampyres were involved the other times, though. Of course, they rather enjoy bumping our heads into things – usually their spears.")
            goto("ordeal-opts")
        label("why-happen")
            npc(SAFALAAN, "Not at all, $name. It did feel very strange – as if I was drawing power from somewhere outside myself. Listen to me, I sound like an old fool in love with fantasy.")
            player("Cheer up, Safalaain! That doesn't sound so odd to me – then again, I've heard some very strange stuff in my time...")
            goto("ordeal-opts")
        label("power")
            npc(SAFALAAN, "Well, I suppose it's possible, $name. Unfortunately, I don't know how or why it happened. IF only I could remember the whole event...")
            player("I'm sure it'll come back to you in time.")
            npc(SAFALAAN, "Well, I hope so. It would definitely be useful if I could call upon it at will. If I could learn how to use it – imagine! We could take back Meiyerditch and keep the vampyres out forever...")
            player("That's a very interesting suggestion, it certainly would help the Myreque movement.")
            goto("ordeal-opts")
        label("post-back")
            goto("post")
        label("end")
    }
}

/** Safalaan, Andiess and Kael on the expedition: the laboratory, the tunnels and the cavern. */
class ExpeditionDialogue(private val name: String, private val npcId: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val at = Q.stage(player)
            loadLabel(player, when (npcId) {
                ANDIESS_EXP -> "andiess"
                KAEL_EXP -> "kael"
                else -> when {
                    at == Q.EXPEDITION -> "how-goes"
                    at == Q.DOOR_SAWN -> "sawn"
                    at in Q.IN_TUNNELS..Q.MET_UP -> "rocks"
                    at == Q.STONES_SEARCHED -> "fight"
                    else -> "how-goes"
                }
            })
        }
        label("andiess")
            player("How's it going?")
            npc(ANDIESS_EXP, "Sorry, sir, I'm a bit busy with orders from Safalaan at the moment.")
        label("kael")
            player("Hey there!")
            npc(KAEL_EXP, "Sir! Yes, sir! What orders would sir like me to carry out, sir?")
            player("Blimey! No need to shout!")
            npc(KAEL_EXP, "Oh, sorry, sir!")
            player("So you should be, soldier, so you should be. Carry on!")
        label("how-goes")
            npc(SAFALAAN_EXP, "How goes it, $name?")
            goto("opts")
        label("opts")
            options(
                DialogueOption("doing", "What are we doing down here?"),
                DialogueOption("anything", "Is there anything I can do?"),
                DialogueOption("end", "Okay, thanks.")
            )
        label("doing")
            npc(SAFALAAN_EXP, "Well, we came to check this door out, the one in the south corner. It's really very solid, and we're just not sure what to do.")
            player("What are our options?")
            npc(SAFALAAN_EXP, "Not many, I'm afraid. Both Andiess and Kael say that the door is very well constructed. It's very solid and apparently that's just as well, because the cavern roof above the door is quite weak. None of us have any experience with things like this. We just build makeshift shelters and clear out old ruined basements to make somewhere to live.")
            goto("opts")
        label("anything")
            npc(SAFALAAN_EXP, "We really hope that we can find a way to get through this big door. It's frustrating not being able to properly explore the tunnel on the other side of the door.")
            player("Okay, well, I can see that the door is very solidly built, and it also looks as if the ceiling above the door is quite weak, so we can't go trying to force it. What we need is a more sophisticated solution.")
            npc(SAFALAAN_EXP, "Oh, that sounds good...if you come up with something, please go ahead and try it.")
            goto("opts")
        label("sawn")
            player("I've sawn through the door and kicked out a hole, we should be able to get through now.")
            npc(SAFALAAN_EXP, "Okay, you get through the hole and we'll follow behind.")
        label("rocks")
            npc(SAFALAAN_EXP, "I'm not sure, but I sense a strange magical aura about it: can you sense it? You can search that selection of rocks in the north of the room; Andiess, Kael and myself are going to search the rest of the room.")
            player("Okay, fair enough.")
        label("fight")
            player("Hi, Safalaan, I've checked out those stones, they do seem magical, I'm sure I've experienced something similar to this before...but I can't quite place it.")
            npc(SAFALAAN_EXP, "Okay, $name, good work. We ought to get out of here pretty soon. I sense our expedition might be in some danger.")
            exec { player, npc -> SeergazeScenes.fightOrFlight(player) }
        label("end")
    }
}

/** The scare in the laboratory: the "bodies" spring up. */
class ScareDialogue(private val name: String, private val looked: Int, private val himHer: String) : DialogueLabeller() {
    override fun addConversation() {
        val who = when (looked) { ANDIESS_BODY -> "Andiess"; KAEL_BODY -> "Kael"; else -> "Safalaan" }
        player("$who! Are you okay?")
        exec { player, _ -> SeergazeScenes.springUp(player) }
        npc(ANDIESS_EXP, "Raaarrrghhhh!")
        npc(KAEL_EXP, "Raaarrrghhhh!")
        npc(SAFALAAN_EXP, "Arrrgh! Ha ha ha!")
        npc(KAEL_EXP, "He he he! Did you see $himHer jump?")
        npc(SAFALAAN_EXP, "He he he! We scared you, didn't we!")
        player("That wasn't funny!")
        npc(SAFALAAN_EXP, "Oh, come on, you jumped out of your skin!")
        player("Well, guess I did a bit!")
        npc(SAFALAAN_EXP, "I knew it! Have to keep the spirits up, you know! Nothing like a bit of a fright to make you feel human again!")
        open(player!!, ExpeditionDialogue(name, SAFALAAN_EXP), npc!!)
    }
}
