package content.quest.landofthegoblins

import content.data.Quests
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ATTR_ASKED_CRYPT
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ATTR_TEST
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.COMPLETE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.CRYPT
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.DREAM
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.GOBLIN_GUARD_1
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.GOBLIN_GUARD_2
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.GRUBFOOT
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.IN_CAVE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.IN_TEMPLE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.MACHINE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.MISTAG
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.OLDAK
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.PORTAL
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.PROMISED
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.RECIPE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.REFUSED
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.SEE_MAGE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.STARTED
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.STRONGBONES
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ZANIK
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ZANIK_FREE
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.tools.RandomFunction

/*
 * Talk-to dialogues of Land of the Goblins. Every line is the RuneScape transcript's (the 2007 quest), word for word;
 * where that transcript has a gap (Zanik in the workshop before the crypt, Oldak after the quest, Grubfoot in Goblin
 * Village) the OSRS port's transcript fills it. "[Player]" is the player's name.
 */

private fun DialogueLabeller.pn() = player!!.username

/** Grubfoot outside Dorgesh-Kaan (6480) and following the player (6479); from [talk] where he speaks first. */
class GrubfootLotgDialogue(private val talk: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (talk != null) return@exec loadLabel(player, talk)
            val s = LandOfTheGoblins.stage(player)
            loadLabel(player, when {
                s == 0 -> "start"
                s == STARTED && LotgCompanion.of(player, GRUBFOOT) == null -> "waiting"
                s == STARTED && player.location.withinDistance(LandOfTheGoblins.LAB, 8) -> "nervous"
                s == STARTED -> "following"
                else -> "nervous"
            })
        }

        label("start")
            npc(ChatAnim.SAD, "Please let me in Dorgesh-city!")
            npc(ChatAnim.NEUTRAL, MISTAG, "I'm sorry, but surface goblins are not allowed into the city.")
            npc(ChatAnim.HAPPY, "${pn()}! I so glad you here! You help me get into Dorgesh-city? I want talk to Chosen Commander.")
            goto("start_opts") // a label is a stage of its own: the lines above it do not run on into it
        label("start_opts")
            options(
                DialogueOption("zanik", "Chosen Commander? You mean Zanik?"),
                DialogueOption("why", "Mistag, why won't you let Grubfoot into the city?"),
                DialogueOption("sortout", "You two can sort this out yourselves.")
            )
        label("zanik")
            npc("Yea, that her. I have dream about her, remember, before you come to Goblin Village. She Chosen Commander who lead all goblins to new age.")
            npc("Generals still not sure, but Grubfoot sure. She Chosen Commander!")
            goto("start_opts")
        label("why")
            npc(ChatAnim.NEUTRAL, MISTAG, "Our laws don't allow surface goblins to enter.")
            npc(ChatAnim.NEUTRAL, MISTAG, "The council made an agreement to let humans from the surface into the city, but there was no such agreement about goblins.")
            npc(ChatAnim.NEUTRAL, MISTAG, "The council wants to extend a hand of friendship to surface goblins, but we have heard that they are a very warlike people. Most of the Dorgeshuun think that letting them into the city now would be going too far.")
            goto("why_opts") // a label is a stage of its own: the lines above it do not run on into it
        label("why_opts")
            options(
                DialogueOption("puny", "Grubfoot is a very puny goblin. He's no threat at all!"),
                DialogueOption("wait", "So you're just going to make Grubfoot wait out here?"),
                DialogueOption("vouch", "I'll take responsibility for Grubfoot.", "I'll take responsibility for Grubfoot. I know he won't cause any trouble."),
                DialogueOption("sortout", "You two can sort this out yourselves.")
            )
        label("puny")
            npc("Yes, that right.")
            npc(ChatAnim.ANGRY, "Wait...you just insult me?")
            npc(ChatAnim.NEUTRAL, MISTAG, "Rules are rules. I'm sorry, ${pn()}.")
            goto("why_opts")
        label("wait")
            npc(ChatAnim.NEUTRAL, MISTAG, "I'm afraid I will have to.")
            goto("why_opts")
        label("vouch")
            npc(ChatAnim.NEUTRAL, MISTAG, "Hmm... If you are prepared to vouch for him, then I suppose we can trust him.")
            exec { player, _ ->
                if (!player.questRepository.getQuest(Quests.LAND_OF_THE_GOBLINS).hasRequirements(player)) {
                    sendMessage(player, "You need the quest's requirements before you can vouch for Grubfoot.")
                    loadLabel(player, "nothing")
                }
            }
            options(
                DialogueOption("notnow", "Not right now", "I don't have time right now."),
                DialogueOption("accept", "Accept Quest", skipPlayer = true)
            )
        label("notnow")
        label("accept")
            exec { player, _ -> startQuest(player, Quests.LAND_OF_THE_GOBLINS) }
            npc(ChatAnim.NEUTRAL, MISTAG, "Very well, Grubfoot. You may enter Dorgesh-Kaan, but you must stay with ${pn()} until you leave.")
            npc(ChatAnim.HAPPY, "Thank you, ${pn()}! I promise I be no trouble.")
            goto("followme")
        label("sortout")
            exec { _, _ -> }
        label("nothing")
            exec { _, _ -> }

        label("waiting")
            npc("Hello, ${pn()}! Will you take me into Dorgesh-city now?")
            options(
                DialogueOption("followme", "Follow me."),
                DialogueOption("notime", "I don't have time right now.")
            )
        label("notime")
            exec { _, _ -> }

        label("following")
            npc("Will you take me into Dorgesh-city now?")
            options(
                DialogueOption("followme", "Follow me."),
                DialogueOption("dismiss", "I need to do something else.")
            )
        label("city")
            npc("So big...so many Dorgesh-goblins...")
            options(
                DialogueOption("followme", "Follow me."),
                DialogueOption("dismiss", "I need to do something else.")
            )
        label("followme")
            player("Follow me.")
            exec { player, _ ->
                if (player.familiarManager.hasFamiliar()) loadLabel(player, "pet")
                else LotgCompanion.summon(player, GRUBFOOT)
            }
        label("pet")
            npc("I follow you, but you should pick up pet thingy first.")

        label("nervous")
            npc("Chosen Commander...")
            npc("You talk to her for me, ${pn()}! I too nervous!")
            options(
                DialogueOption("ok", "Okay."),
                DialogueOption("dismiss", "I need to do something else.")
            )
        label("ok")
            exec { _, _ -> }
        label("dismiss")
            npc("Okay, I go back to wait in Dorgesh-mines.")
            exec { player, _ -> LotgCompanion.dismiss(player, GRUBFOOT) }
    }
}

/** Dorgesh-Kaan's people on the surface goblin at the player's side: a guard's or a citizen's three talks, or a council member's. */
class GrubfootInCityDialogue(private val talk: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, talk) }

        label("guard1")
            npc(ChatAnim.ASKING, "What are you doing in the city, surface goblin?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "I looking for Chosen Commander!")
            npc(ChatAnim.ASKING, "Commander of the guard?")
            player("He means Zanik.")
            npc("Zanik's not any kind of commander. She'd never fit into a command structure, she's too independent.")
            npc("Anyway, I think I saw her with Oldak earlier. You should check his workshop.")
        label("guard2")
            npc("I'm keeping an eye on you, surface goblin.")
            npc(ChatAnim.WORRIED, GRUBFOOT, "I not make any trouble!")
        label("guard3")
            npc(ChatAnim.ANGRY, "A surface goblin in the city? That's against the rules!")
            player("Mistag said that Grubfoot could come in as long as he stayed with me.")
            npc("Carry on, then. But I'm keeping an eye on you.")

        label("citizen1")
            npc(ChatAnim.AMAZED, "Eek! A goblin!")
            player("But...you're a goblin.")
            npc(ChatAnim.WORRIED, "Yes, but a goblin from the surface.")
            npc(ChatAnim.WORRIED, GRUBFOOT, "I not mean any harm. Just here to see Chosen Commander.")
            npc(ChatAnim.ASKING, "Chosen Commander?")
            player("He means Zanik.")
            npc("Zanik? I should hope that fool isn't in command of anything!")
        label("citizen2")
            npc("Hello?")
            npc(ChatAnim.ASKING, GRUBFOOT, "Where is Chosen Commander?")
            npc(ChatAnim.ASKING, "Who?")
            player("He means Zanik.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Yes. Zanik is Chosen Commander.")
            npc(ChatAnim.ASKING, "Oh? Chosen by whom?")
            npc(ChatAnim.HAPPY, GRUBFOOT, "Big High War God! He choose Zanik to lead all goblins into new age!")
            npc(ChatAnim.WORRIED, "The war god? Oh no!")
            player(ChatAnim.WORRIED, "It's okay! Zanik isn't in league with any war god.")
            player("Grubfoot, you probably shouldn't mention the Big High War God down here. He's not exactly popular with the Dorgeshuun.")
        label("citizen3")
            npc(ChatAnim.ASKING, "What happened to your eyes?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Nothing wrong with my eyes.")
            player("Grubfoot is a goblin from the surface. They all have eyes that size.")
            npc(ChatAnim.HAPPY, "Oh! Welcome to the city, surface goblin! What are you doing down here?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "I looking for Chosen Commander.")
            player("He means Zanik.")
            npc("Zanik? She's no commander.")
            npc("I think she's in Oldak's workshop at the moment.")

        label("council")
            npc(ChatAnim.ASKING, "A surface goblin? What are you doing in the city?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Miner person say I can come in.")
            player("Mistag said that Grubfoot could come into the city as long as he stayed with me.")
            npc("That is somewhat irregular, but I suppose it is reasonable. Welcome to the city, surface goblin! What brings you to Dorgesh-Kaan?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "I looking for Chosen Commander.")
            player("He means Zanik.")
            npc("Ah yes, of course. I think she has been helping Oldak with his experiments recently. You should check Oldak's workshop.")
    }
}

/** Zanik in Oldak's workshop (6394/6393): the dream, the promise, and the news from the crypt. */
class ZanikLabDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = LandOfTheGoblins.stage(player)
            val grubfoot = LotgCompanion.of(player, GRUBFOOT) != null
            loadLabel(player, when {
                s == STARTED && grubfoot -> "meet"
                s == STARTED -> "no_grubfoot"
                s == DREAM && grubfoot && getAttribute(player, "lotg:after-dream", false) -> { removeAttribute(player, "lotg:after-dream"); "after_dream" }
                s == DREAM && grubfoot -> "dream_again"
                s == DREAM -> "promise"
                s == PROMISED -> "ready_again"
                s in ZANIK_FREE until STRONGBONES -> "not_yet"
                s == STRONGBONES -> "found"
                else -> "not_yet"
            })
        }

        label("no_grubfoot")
            npc("What have you discovered about that fungus ring, Oldak?")
            npc(ChatAnim.NEUTRAL, OLDAK, "Oh yes, the fungus ring in the caves to the south. It's very interesting.")
            npc(ChatAnim.NEUTRAL, OLDAK, "I ground up the sample you collected for me, and I found a powder very similar to the active ingredient in law runes.")
            npc(ChatAnim.HAPPY, "Oh, hello, ${pn()}.")
            player("Hello, Zanik. There's a goblin from the surface here to see you.")
            npc(ChatAnim.ASKING, "Really?")
            npc("You should bring them in. I'm sure they'd like to see the city.")

        label("meet")
            npc(ChatAnim.HAPPY, "Hello, ${pn()}!")
            player(ChatAnim.HAPPY, "Hello, Zanik! There's someone here to see you.")
            npc(ChatAnim.ASKING, GRUBFOOT, "Chosen Commander?")
            npc(ChatAnim.AMAZED, OLDAK, "Remarkable! You must be a goblin from the surface, correct?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Yes. I am goblin.")
            npc("I recognise you. You were at Goblin Village, weren't you? You said you had that dream about me.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Yes. You Chosen Commander. Other goblins not believe, but I believe.")
            goto("meet_opts") // a label is a stage of its own: the lines above it do not run on into it
        label("meet_opts")
            options(
                DialogueOption("whydont", "Why don't other goblins believe?"),
                DialogueOption("chosen", "What is the Chosen Commander?"),
                DialogueOption("whycome", "So why have you come to talk to Zanik?")
            )
        label("whydont")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "They say Zanik not true goblin. She cannot be Chosen Commander because she not worship Big High War God. Because she not think war good.")
            npc(ChatAnim.ANGRY, "I certainly don't!")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "But does that mean she have no destiny? Perhaps her destiny to lead goblins into new age of peace.")
            options(DialogueOption("unusual", "That's an unusual sentiment for a goblin."))
        label("unusual")
            npc("Yes. I thought all surface goblins thought war was good.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Most do, but not me.")
            npc(ChatAnim.SAD, GRUBFOOT, "I see goblins kill goblins, humans kill goblins. I think, is this really best thing in life?")
            npc(ChatAnim.WORRIED, GRUBFOOT, "I not say that to other goblins. They kill me if they think I not like war.")
            goto("meet_opts")
        label("chosen")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Goblin legend. Hopespear, long ago goblin, he have dream. He say some day Chosen Commander come, lead all goblins to new age. Most goblins, they think Chosen Commander lead goblins to war and fight other races. But I think maybe not. I have dreams that Zanik is Chosen Commander. Before you visit Goblin Village I dream about Zanik. And now, last night I have new dream.")
            options(
                DialogueOption("whydont", "Why don't other goblins believe?"),
                DialogueOption("newdream", "What was this new dream?")
            )
        label("whycome")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "To tell Chosen Commander about new dream I have.")
            options(
                DialogueOption("whydont", "Why don't other goblins believe?"),
                DialogueOption("chosen", "What is the Chosen Commander?"),
                DialogueOption("newdream", "What was this new dream?")
            )
        label("newdream")
            npc(ChatAnim.ASKING, "Yes, what was it?")
            exec { player, npc -> setStage(player); closeDialogue(player); LotgYubiusk.dream(player, npc); loadLabel(player, "nothing") }
        label("nothing")
            exec { _, _ -> }

        label("dream_again")
            npc(ChatAnim.ASKING, "You said you had a dream, Grubfoot! You must tell me more about it.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "It see you leading goblins into new land. It Yu'biusk, Land of the Goblins.")
            goto("after_dream") // a label is a stage of its own: the line above does not run on into it
        label("after_dream")
            options(
                DialogueOption("yubiusk", "Yu'biusk?"),
                DialogueOption("true", "How do you know your dream was true?"),
                DialogueOption("chosen2", "What is the Chosen Commander?", "What is the Chosen Commander?"),
                DialogueOption("whydont2", "Why don't other goblins believe?")
            )
        label("chosen2")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Goblin legend. Hopespear, long ago goblin, he have dream. He say some day Chosen Commander come, lead all goblins to new age. Most goblins, they think Chosen Commander lead goblins to war and fight other races. But I think maybe not. I have dreams that Zanik is Chosen Commander. Before you visit Goblin Village I dream about Zanik. And now, last night I have new dream.")
            goto("after_dream")
        label("whydont2")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "They say Zanik not true goblin. She cannot be Chosen Commander because she not worship Big High War God. Because she not think war good.")
            npc(ChatAnim.ANGRY, "I certainly don't!")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "But does that mean she have no destiny? Perhaps her destiny to lead goblins into new age of peace.")
            goto("after_dream")
        label("yubiusk")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "That goblin legend. Land of Goblins. Legend say long ago, even before war of gods, goblins come from Yu'biusk.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Big High War God find them in Yu'biusk and take them to other lands.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Most goblins forget legend. Think only of war. But I think, if Zanik lead us back to Yu'biusk, maybe we have peace. Maybe we be safe from people who want to kill us.")
            options(
                DialogueOption("unusual2", "That's an unusual sentiment for a goblin."),
                DialogueOption("true", "How do you know your dream was true?")
            )
        label("unusual2")
            npc("Yes. I thought all surface goblins thought war was good.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Most do, but not me.")
            npc(ChatAnim.SAD, GRUBFOOT, "I see goblins kill goblins, humans kill goblins. I think, is this really best thing in life?")
            npc(ChatAnim.WORRIED, GRUBFOOT, "I not say that to other goblins. They kill me if they think I not like war.")
            goto("after_dream")
        label("true")
            npc(ChatAnim.ASKING, OLDAK, "Yes, how do you know?")
            npc(ChatAnim.NEUTRAL, OLDAK, "Dorgeshuun scientists and philosophers generally believe that dreams are a way for the mind to sort through memories. There is no known mechanism by which they can predict the future.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "This dream not like other dream. It so real.")
            npc(ChatAnim.ASKING, "What do you think, ${pn()}?")
            options(
                DialogueOption("justdream", "It's just a dream. It doesn't mean anything."),
                DialogueOption("mustmean", "I think it must mean something."),
                DialogueOption("dontknow", "I don't know.")
            )
        label("justdream")
            npc(ChatAnim.ANGRY, GRUBFOOT, "It's not just dream! It true! I know in heart!")
            npc(ChatAnim.NEUTRAL, OLDAK, "I'm sorry, Grubfoot, but wanting something badly doesn't make it true.")
            npc("Even so...if there's any chance there might be something in it, we have to investigate.")
            goto("where")
        label("mustmean")
            npc(ChatAnim.HAPPY, GRUBFOOT, "Thank you, ${pn()}. I know you believe me!")
            goto("where")
        label("dontknow")
            npc("It's probably nothing, but if there's even a small chance there's something in it, we have to investigate.")
            goto("where")
        label("where")
            npc(ChatAnim.ASKING, "So where is this promised land, Grubfoot?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "I not know. Not know any goblin who know.")
            npc(ChatAnim.WORRIED, GRUBFOOT, "But...")
            npc(ChatAnim.ASKING, "But what?")
            npc(ChatAnim.WORRIED, GRUBFOOT, "I should not tell! Not in front of non-goblin!")
            npc("${pn()} is a friend. You can tell ${LandOfTheGoblins.himHer(player!!)}.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "I suppose...but you must promise to keep goblin secret.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "There secret place. Secret temple to Big High War God. No one know of it but goblins. Priests in secret temple, I think they know way to Yu'biusk.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "But before I tell you where temple is, you must make promise. Promise not to tell any other non-goblins where temple is. If humans find out, maybe they attack, kill all goblins in temple.")
            npc("I promise, Grubfoot. I won't tell anyone where the temple is.")
            npc(ChatAnim.NEUTRAL, OLDAK, "If that is what is required to keep your temple safe, then I promise as well.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "${pn()}, you must promise as well. That very important.")
            goto("promise_opts") // a label is a stage of its own: the line above does not run on into it
        label("promise_opts")
            options(
                DialogueOption("promised", "I promise not to tell anyone where the temple is."),
                DialogueOption("wontpromise", "I won't promise that.")
            )
        label("wontpromise")
            npc(ChatAnim.SAD, "I want your help with this, ${pn()}. If you won't promise to keep the temple secret then I won't go there.")
        label("promise")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "${pn()}, you must promise as well. That very important.")
            goto("promise_opts")
        label("promised")
            exec { player, _ -> if (LotgCompanion.of(player, GRUBFOOT) == null) loadLabel(player, "promised_alone") }
            npc(ChatAnim.HAPPY, GRUBFOOT, "I trust you, ${pn()}. You save village from H.A.M. Now I tell you where temple is.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "It built long ago, on Plain of Mud. It sink into mud and now it underground in muddy caves.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "It far west of here, near place where many humans catch fish.")
            npc(ChatAnim.NEUTRAL, OLDAK, "Hmm...I believe that I know which cave system you mean. I can make teleport spheres to take you there.")
            npc(ChatAnim.SAD, GRUBFOOT, "I can't go. I must get back to Goblin Village before generals miss me.")
            npc(ChatAnim.NEUTRAL, OLDAK, "Oh, that's a pity. Just a minute...")
            npc(ChatAnim.NEUTRAL, OLDAK, "Here, break this sphere on the ground. It will take you back to Goblin Village.")
            goto("promised_alone") // a label is a stage of its own: the lines above it do not run on into it
        label("promised_alone")
            exec { player, _ -> LotgCompanion.sendHome(player); LandOfTheGoblins.setStage(player, PROMISED) }
            npc(ChatAnim.NEUTRAL, OLDAK, "${pn()}, Zanik, are you ready to leave?")
            npc(ChatAnim.HAPPY, "I'm ready.")
            goto("ready_opts") // a label is a stage of its own: the line above does not run on into it
        label("ready_opts")
            options(
                DialogueOption("go", "I'm ready."),
                DialogueOption("notready", "I'm not ready.")
            )
        label("go")
            npc(ChatAnim.HAPPY, "Then let's go!")
            exec { player, _ -> LotgListeners.teleportWithZanik(player) }
        label("notready")
            npc("I'll wait for you to be ready, then, ${pn()}. I don't want to go without you!")
        label("ready_again")
            npc(ChatAnim.ASKING, "Are you ready to go to the secret goblin temple now, ${pn()}?")
            goto("ready_opts")

        label("not_yet")
            npc(ChatAnim.ASKING, "How are you getting on in the temple? Have you found out where Yu'biusk is?")
            player("No, not yet.")
            npc(ChatAnim.HAPPY, "Don't give up! I know you'll work it out.")

        label("found")
            npc(ChatAnim.ASKING, "How are you getting on in the temple? Have you found out where Yu'biusk is?")
            player("I defeated all the undead high priests in the crypt, and the last one told me how to reach Yu'biusk.")
            player("He said Yu'biusk was another plane of existence, but if the barriers between the planes were ever breached, goblin blood would call out to Yu'biusk and create a portal to there.")
            npc(ChatAnim.AMAZED, OLDAK, "Another plane? You mean goblins aren't native to Gielinor?")
            npc(ChatAnim.THINKING, OLDAK, "That's remarkable. Think of the historical implications...")
            player(ChatAnim.ASKING, "But how could we breach the barriers between the planes?")
            npc(ChatAnim.HAPPY, "I know! The fungus ring in the southern caves! Didn't you say it had magical properties, Oldak?")
            npc(ChatAnim.NEUTRAL, OLDAK, "Yes... that sample you showed me had properties very similar to the active ingredient in 'law' runes. I believe that the fungus ring could create an effect similar to my Moving-Over-Distance Spheres.")
            player("That's a fairy ring. They're part of the fairies' teleportation network.")
            npc(ChatAnim.NEUTRAL, OLDAK, "If it can create a Moving-Over-Distance effect then, with enough power, we should be able to break the planar barriers.")
            npc(ChatAnim.NEUTRAL, OLDAK, "All we need to do is activate it without any destination set, with Zanik standing next to it, and it should open a portal to Yu'biusk!")
            npc(ChatAnim.HAPPY, "I can't believe this! If we can reach the goblin homeland, Grubfoot and the other goblins will be able to go there and be safe!")
            npc(ChatAnim.HAPPY, "${pn()}, this is my destiny! I'm sure of it.")
            npc(ChatAnim.NEUTRAL, OLDAK, "We should see if this works before we tell anyone else. I think I can create an apparatus to open the fungus ring.")
            npc(ChatAnim.NEUTRAL, OLDAK, "Come on, Zanik. ${pn()}, will you meet us by the fungus ring to the south of the city? You should be there to see what happens.")
            exec { player, _ -> LandOfTheGoblins.setStage(player, MACHINE) }
    }

    private fun setStage(player: Player) = LandOfTheGoblins.setStage(player, DREAM)
}

/** Oldak in his workshop (5787): help with the temple, spheres for sale, and after the quest, Zanik. */
class OldakLotgDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = LandOfTheGoblins.stage(player)
            loadLabel(player, when {
                s == 0 && LotgCompanion.of(player, GRUBFOOT) == null -> "plain"
                s in 0..STARTED && LotgCompanion.of(player, GRUBFOOT) != null -> "grubfoot"
                s in 0..PROMISED -> "plain"
                s == IN_CAVE || s == REFUSED -> "solution"
                s == SEE_MAGE -> "seen_mage"
                s == RECIPE -> "after_mage"
                s == IN_TEMPLE -> "imprisoned"
                s in ZANIK_FREE until STRONGBONES -> "rescued"
                s == STRONGBONES -> "rescued"
                s >= COMPLETE -> "post"
                else -> "plain"
            })
        }

        label("grubfoot")
            npc(ChatAnim.AMAZED, "You must be a goblin from the surface! What are you here for, surface goblin?")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "Want to talk to Chosen Commander.")
            npc("Ah yes, that's your name for Zanik, isn't it? Well, she's right here.")

        label("plain")
            npc("Hello, ${pn()}.")
            goto("menu")

        label("solution")
            npc("Hello, ${pn()}. What did you find in the secret goblin temple?")
            options(
                DialogueOption("wouldnt", "They wouldn't let me into the temple.", "They wouldn't let me into the temple. They let Zanik in, but not me."),
                DialogueOption("tele", "Can you teleport me to the temple again?"),
                DialogueOption("buy", "Can I buy a teleport sphere, please?")
            )
        label("wouldnt")
            npc(ChatAnim.THINKING, "Hmm... that is an interesting problem. But I think there is a way to get you in.")
            player(ChatAnim.ASKING, "How can I get into the temple without being a goblin?")
            npc("Perhaps you can't.")
            player(ChatAnim.ASKING, "What? But you said you had a way.")
            npc("Yes, I think you can get into the temple, but not without being a goblin.")
            npc("I have been in correspondence with some of the wizards who live on the surface. One of them might be able to help you. She... or he... calls him or herself the Makeover Mage.")
            npc("You should go and talk to him, or possibly her.")
            exec { player, _ -> LandOfTheGoblins.setStage(player, SEE_MAGE) }

        label("seen_mage")
            npc(ChatAnim.ASKING, "Hello, ${pn()}. Did you talk to the Makeover Mage?")
            options(
                DialogueOption("notyet", "Not yet."),
                DialogueOption("tele", "Can you teleport me to the temple again?"),
                DialogueOption("buy", "Can I buy a teleport sphere, please?")
            )
        label("notyet")
            npc("I think she would be able to help you. Or, possibly, he would.")

        label("after_mage")
            npc(ChatAnim.ASKING, "Hello, ${pn()}. Did you talk to the Makeover Mage?")
            options(
                DialogueOption("toldme", "Yes. She told me how to make a goblin transmogrification potion."),
                DialogueOption("toldme", "Yes. He told me how to make a goblin transmogrification potion."),
                DialogueOption("tele", "Can you teleport me to the temple again?"),
                DialogueOption("buy", "Can I buy a teleport sphere, please?")
            )
        label("toldme")
            npc(ChatAnim.HAPPY, "Excellent! You should use it to get into the secret goblin temple.")

        label("imprisoned")
            npc(ChatAnim.ASKING, "Hello, ${pn()}. Have you discovered anything in the Goblin Temple?")
            player(ChatAnim.WORRIED, "The goblins there have imprisoned Zanik!")
            npc(ChatAnim.WORRIED, "Oh no! You'd better find a way to get her out!")
            goto("menu")

        label("rescued")
            npc(ChatAnim.HAPPY, "Hello, ${pn()}. Thank you for rescuing Zanik! She's been telling me all about the temple.")
            goto("menu")

        label("menu")
            options(
                DialogueOption("tele", "Can you teleport me to the temple again?", optionIf = { p, _ -> LandOfTheGoblins.stage(p) in IN_CAVE until COMPLETE }),
                DialogueOption("buy", "Can I buy a teleport sphere, please?"),
                DialogueOption("bye", "I'll see you later.")
            )
        label("bye")
            exec { _, _ -> }

        label("tele")
            npc("I can, but I can't afford to keep doing it for free. If you give me two law runes and a piece of molten glass I'll make a sphere to take you there.")
            exec { player, _ -> if (!(inInventory(player, LandOfTheGoblins.LAW_RUNE, 2) && inInventory(player, LandOfTheGoblins.MOLTEN_GLASS))) loadLabel(player, "no_mats") }
            options(
                DialogueOption("tele_ok", "Okay."),
                DialogueOption("walk", "Never mind, I'll walk.")
            )
        label("tele_ok")
            exec { player, _ ->
                if (removeItem(player, core.game.node.item.Item(LandOfTheGoblins.LAW_RUNE, 2)) && removeItem(player, LandOfTheGoblins.MOLTEN_GLASS)) {
                    teleport(player, LandOfTheGoblins.GOBLIN_CAVE_ARRIVAL, core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL)
                }
            }
        label("walk")
            exec { _, _ -> }
        label("no_mats")
            player("I'll have to go get the law runes and molten glass, though.")

        label("buy")
            options(
                DialogueOption("buy_dk", "Dorgesh-Kaan.", skipPlayer = true),
                DialogueOption("buy_gv", "Goblin Village.", skipPlayer = true),
                DialogueOption("buy_pm", "Plain of Mud.", skipPlayer = true, optionIf = { p, _ -> isQuestComplete(p, Quests.LAND_OF_THE_GOBLINS) }),
                title = "Where do you want a sphere to?"
            )
        label("buy_dk")
            exec { player, _ -> LotgListeners.sellSphere(player, LandOfTheGoblins.DORGESH_KAAN_SPHERE) }
        label("buy_gv")
            exec { player, _ -> LotgListeners.sellSphere(player, LandOfTheGoblins.GOBLIN_VILLAGE_SPHERE) }
        label("buy_pm")
            exec { player, _ -> LotgListeners.sellSphere(player, LandOfTheGoblins.PLAIN_OF_MUD_SPHERE) }

        label("post")
            npc("Hello, ${pn()}.")
            options(
                DialogueOption("zanik", "What are we going to do about Zanik?", optionIf = { p, _ -> !p.savedData.globalData.hasTravelLog(content.interfaces.FairyRing.BLQ.ordinal) }),
                DialogueOption("back", "I managed to get back to Yu'biusk.", optionIf = { p, _ -> p.savedData.globalData.hasTravelLog(content.interfaces.FairyRing.BLQ.ordinal) }),
                DialogueOption("buy", "Can I buy a teleport sphere please?"),
                DialogueOption("bye", "I need to go.")
            )
        label("zanik")
            npc("We can only assume she's still in Yu'biusk somewhere. Problem is, I haven't been able to get the fungus ring machine working again.")
            player(ChatAnim.ASKING, "So there's no way back?")
            npc("Perhaps not. Still, now that we've broken the planar barriers between Gielinor and Yu'biusk, maybe we've enabled some alternate methods of transport there.")
            npc("Those fungus rings would be a good starting point. Maybe you could use one of them to find another way to Yu'biusk. In the meantime, I'll keep trying to get the machine working again.")
        label("back")
            npc(ChatAnim.ASKING, "You did? Did you find anything there? Was there any trace of Zanik?")
            player(ChatAnim.SAD, "No, there was nothing.")
            npc(ChatAnim.SAD, "Then it's just as I feared. It seems that whatever's happened to Zanik, wherever she is... she's on her own.")
            player("I will find her, Oldak.")
            npc("I know you will, ${pn()}.")
    }
}

/** Zanik following the player in the goblin cave. */
class ZanikCaveDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("The entrance to the secret temple must be around here somewhere, ${pn()}.")
        options(
            DialogueOption("follow", "Follow me."),
            DialogueOption("else", "I need to do something else.")
        )
        label("follow")
            exec { player, _ -> LotgCompanion.summon(player, ZANIK) }
        label("else")
            npc("Okay. I'll wait back in Oldak's workshop.")
            exec { player, _ -> LotgCompanion.dismiss(player, ZANIK) }
    }
}

/** The two goblin guards before the temple stairs (6496, 6497). */
class GoblinGuardsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = LandOfTheGoblins.stage(player)
            loadLabel(player, when {
                LandOfTheGoblins.isGoblin(player) && s >= RECIPE -> "goblin"
                s == IN_CAVE -> "zanik"
                else -> "human"
            })
        }

        label("zanik")
            npc(ChatAnim.ASKING, GOBLIN_GUARD_1, "Who you?")
            npc(ChatAnim.HAPPY, ZANIK, "I'm Zanik of the Dorgeshuun.")
            npc(ChatAnim.ASKING, GOBLIN_GUARD_2, "Dorgesh-tribe?")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_1, "Me hear Dorgesh tribe return from below ground.")
            npc(ChatAnim.ASKING, GOBLIN_GUARD_2, "You want get into temple, Dorgesh-goblin?")
            npc(ChatAnim.HAPPY, ZANIK, "Yes please!")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_1, "You goblin, you come in.")
            exec { player, _ -> LotgListeners.zanikEntersTemple(player) }
            line("Zanik enters the temple.")
            npc(ChatAnim.ANGRY, GOBLIN_GUARD_2, "Human! Where you think you going?")
            player(ChatAnim.ASKING, "But you said we could go in.")
            npc(ChatAnim.ANGRY, GOBLIN_GUARD_1, "No, we say Dorgesh-goblin go in. You human, you go away!")
            npc(ChatAnim.ANGRY, GOBLIN_GUARD_2, "Humans not allowed! Only goblins allowed!")

        label("human")
            npc(ChatAnim.ANGRY, GOBLIN_GUARD_1, "Go away, human!")
            player(ChatAnim.ASKING, "Is this the entrance to the secret goblin temple?")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_1, "No, Def'nitly not. There no secret goblin temple.")
            npc(ChatAnim.ASKING, GOBLIN_GUARD_2, "What? Then what we guarding then?")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_1, "Nothing. We not guarding anything. There no secret goblin temple.")
            npc(ChatAnim.THINKING, GOBLIN_GUARD_2, "But...me was just down there earlier.")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_1, "Yes, but me try to fool human. Get ${LandOfTheGoblins.himHer(player!!)} to go away.")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_2, "Oh me see. Human, you go away. We not let you in to secret temple that not down these stairs.")
            npc(ChatAnim.ANGRY, GOBLIN_GUARD_1, "Idiot.")

        label("goblin")
            npc(ChatAnim.ASKING, GOBLIN_GUARD_2, "What you want?")
            options(
                DialogueOption("want", "Me want get into temple."),
                DialogueOption("want", "I'd like to get into the temple please."),
                DialogueOption("nevermind", "Nothing. Never mind.")
            )
        label("nevermind")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_2, "You go away then.")
        label("want")
            npc(ChatAnim.ASKING, GOBLIN_GUARD_2, "What your name, goblin?")
            npc(ChatAnim.THINKING, GOBLIN_GUARD_1, "No wait, I guess.")
            goto("guess") // a label is a stage of its own: the line above does not run on into it
        label("guess")
            exec { player, _ -> LandOfTheGoblins.rollName(player) }
            npc(ChatAnim.ASKING, GOBLIN_GUARD_1, "Is it ${LandOfTheGoblins.goblinName(player!!)}?")
            options(
                DialogueOption("yes", "Yes, I'm ${LandOfTheGoblins.goblinName(player!!)}."),
                DialogueOption("guess", "Guess again."),
                DialogueOption("away", "Actually I don't want to go into the temple.")
            )
        label("yes")
            npc(ChatAnim.HAPPY, GOBLIN_GUARD_1, "Ha ha! Me knew me guess right!")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_2, "You go into temple now, ${LandOfTheGoblins.goblinName(player!!)}.")
            player(ChatAnim.HAPPY, "Thank you.")
            exec { player, _ -> LotgListeners.enterTemple(player) }
        label("away")
            npc(ChatAnim.NEUTRAL, GOBLIN_GUARD_1, "You go away then.")
    }
}

/** The Makeover Mage's goblin recipe; the makeover itself stays MakeOverMageDialogue's. */
class MakeoverGoblinDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (LandOfTheGoblins.stage(player) >= RECIPE) "again" else "first") }
        label("first")
            options(
                DialogueOption("sure", "Sure, do it."),
                DialogueOption("nothanks", "No, thanks."),
                DialogueOption("more", "[More...]", skipPlayer = true)
            )
        label("more")
            options(
                DialogueOption("goblin", "Can you turn me into a goblin?"),
                DialogueOption("colour", "Can you make me a different colour?"),
                DialogueOption("first", "[More...]", skipPlayer = true)
            )
        label("goblin")
            npc(ChatAnim.ASKING, "Into a goblin? What do you want to turn into a goblin for?")
            options(
                DialogueOption("slip", "I need to slip past some goblin guards."),
                DialogueOption("like", "I just like goblins."),
                DialogueOption("dont", "Actually, I don't want to be a goblin.")
            )
        label("slip")
            npc(ChatAnim.ASKING, "Really? What are they guarding?")
            options(
                DialogueOption("promised", "I promised not to tell anyone."),
                DialogueOption("like", "I just like goblins."),
                DialogueOption("ornot", "Can you turn me into a goblin or not?"),
                DialogueOption("dont", "Actually, I don't want to be a goblin.")
            )
        label("promised")
            npc(ChatAnim.HALF_GUILTY, "Okay, okay, sorry I asked.")
            options(
                DialogueOption("slip", "I need to slip past some goblin guards."),
                DialogueOption("ornot", "Can you turn me into a goblin or not?"),
                DialogueOption("dont", "Actually, I don't want to be a goblin.")
            )
        label("like")
            npc(ChatAnim.THINKING, "What a strange thing to want to turn into.")
            options(
                DialogueOption("slip", "I need to slip past some goblin guards."),
                DialogueOption("ornot", "Can you turn me into a goblin or not?"),
                DialogueOption("dont", "Actually, I don't want to be a goblin.")
            )
        label("ornot")
            npc("I think I know how, but I've never deliberately transmogrified someone into another species before. It's a very risky procedure and I don't want to be held responsible if it goes wrong.")
            npc("I'll tell you the recipe so you can make the potion yourself. You'll need some pharmakos berries; they are the special ingredient I use to transmogrify people. Make a potion with them and toadflax, like this...")
            exec { player, _ ->
                addItemOrDrop(player, LandOfTheGoblins.PHARMAKOS_BERRIES)
                LandOfTheGoblins.setStage(player, RECIPE)
            }
            line("The Makeover Mage gives you a bunch of strange red berries and explains how to mix a goblin transmogrification potion.")
            npc("Now, when you've made the potion, remember that the transmogrification is very delicate.")
            npc("It will reverse itself if you are in direct sunlight or if you perform a strenuous activity like fighting. It will also reverse itself if you try to wear anything that goblins don't normally wear.")
            npc("You should only drink it in the area you're going to need it, so you don't waste it.")
        label("dont")
            exec { _, _ -> }

        label("again")
            options(
                DialogueOption("sure", "Sure, do it."),
                DialogueOption("nothanks", "No, thanks."),
                DialogueOption("more2", "[More...]", skipPlayer = true)
            )
        label("more2")
            options(
                DialogueOption("berries", "Can you give me some more pharmakos berries?"),
                DialogueOption("colour", "Can you make me a different colour?"),
                DialogueOption("again", "[More...]", skipPlayer = true)
            )
        label("berries")
            exec { player, _ -> if (inInventory(player, LandOfTheGoblins.PHARMAKOS_BERRIES)) loadLabel(player, "have") }
            npc("Of course. You just need to combine them with toadflax in a vial and you'll have a potion to transform you into a goblin.")
            npc("But they are hard for me to get, so please don't waste the potion.")
            npc("Remember, it will reverse itself if you are in direct sunlight or if you perform a strenuous activity like fighting. Now, here are the berries.")
            exec { player, _ -> addItemOrDrop(player, LandOfTheGoblins.PHARMAKOS_BERRIES) }
            line("The Makeover Mage gives you bunch of strange red berries.")
        label("have")
            npc("I think you already have some, so you just need to get some toadflax and make the potion.")

        // The mage's own makeover, as MakeOverMageDialogue words it.
        label("sure", "colour")
            npc(ChatAnim.HAPPY, "You of course agree that if by some accident you are turned into a frog you have no rights for compensation or refund.")
            exec { player, _ ->
                if (!player.equipment.isEmpty) loadLabel(player, "undress")
                else { closeDialogue(player); player.interfaceManager.open(core.game.component.Component(205)) }
            }
        label("undress")
            line("You need to take off all your equipment before the mage can change your appearance.")
        label("nothanks")
            npc(ChatAnim.HALF_GUILTY, "Ehhh... suit yourself.")
    }
}

/** Aggie on black and white dye, and the whitefish that strips goblin mail. */
class AggieLotgDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (getVarbit(player, LandOfTheGoblins.VB_KNOW_FISH) == 1) "remove_q" else "blackwhite") }
        label("blackwhite")
            npc("Black dye can be made by grinding up black mushrooms. That's dead easy. The mushrooms grow in some old caves and ruins, and you can grind them up yourself with a pestle and mortar.")
            npc(ChatAnim.LAUGH, "But white dye? There's no such thing!")
            player(ChatAnim.ASKING, "Then how can you colour your clothes white?")
            npc("Usually you can't. But with poorly-made clothes, like goblin armour, it's possible to remove the dye.")
            npc("Even then, its' a very tricky process and involves a special ingredient found in the gut of the Hemenster whitefish. It requires specific bait to catch: slimy eels.")
            npc("If you bring me a Hemenster whitefish and some goblin mail, I can try to do it for you. I'll charge five coins for it.")
            exec { player, _ -> setVarbit(player, LandOfTheGoblins.VB_KNOW_FISH, 1, true) }
            options(
                DialogueOption("remove", "Okay remove the dye from this goblin mail please."),
                DialogueOption("notall", "I don't think I have all the ingredients yet."),
                DialogueOption("where", "Where can I get the whitefish?")
            )
        label("remove_q")
            player("What do you need to remove dye from goblin mail?")
            npc("I'll need a special ingredient found in the fut of the Hemenster whitefish. Just bring me the whitefish, five coins, and some goblin mail, and I'll see what I can do.")
            options(
                DialogueOption("remove", "Okay remove the dye from this goblin mail please."),
                DialogueOption("notall", "I don't think I have all the ingredients yet."),
                DialogueOption("price", "I can do without dye at that price."),
                DialogueOption("where", "Where can I get the whitefish?")
            )
        label("remove")
            exec { player, _ ->
                loadLabel(player, when {
                    !inInventory(player, LandOfTheGoblins.WHITEFISH) -> "nofish"
                    LotgListeners.anyGoblinMail(player) == null -> "nomail"
                    !inInventory(player, LandOfTheGoblins.COINS, 5) -> "nocoins"
                    else -> "done"
                })
            }
        label("nofish")
            npc("You'll need to go and get a Hemenster whitefish first.")
            player("Yeah, I was just about to do that.")
        label("nomail")
            npc(ChatAnim.ASKING, "What goblin mail?")
            player("Oh, right. I'll go and get some.")
        label("nocoins")
            npc("That'll be five coins please.")
            exec { player, _ -> sendMessage(player, "<col=ff0000>You can not afford that.</col>") }
            player(ChatAnim.SAD, "I don't have that much money on me.")
        label("done")
            exec { player, _ -> LotgListeners.bleachMail(player) }
            line("You hand the goblin mail, whitefish and payment to Aggie. Aggie produced a white goblin mail and hands it to you.")
        label("notall")
            npc("You know what you need to get, now come back when you have them. Goodbye for now.")
        label("price")
            npc("That's your choice, but I would think you have killed for less. I can see it in your eyes.")
        label("where")
            npc("From Hemenster, of course. It's only found in the Fishing spots where the Fishing Contest takes place.")
            npc("To catch it, you need to use another fish as bait: slimy eels. I think you can find them in Morytania and Lumbridge Swamp Dungeon.")
            npc("When you've done all that, bring the whitefish to me and I'll see what I can do.")
    }
}

/** Morris at the Hemenster gate, for a past winner after a whitefish. */
class MorrisWhitefishDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Competition pass please.")
        options(
            DialogueOption("none", "I don't have one of them."),
            DialogueOption("what", "What do I need that for?"),
            DialogueOption("fish", "I need to catch a Hemenster whitefish.")
        )
        label("fish")
            npc("The whitefish, eh? Okay, since you've won the competition before then I'll let you in.")
            exec { player, _ -> setAttribute(player, LotgListeners.ATTR_HEMENSTER, true) }
        label("none", "what")
            open(player!!, 227, npc!!)   // Morris's own answers (Fishing Contest)
    }
}

/** Goblins in the temple: seven things they say (random), and the question every one of them sends to the high priest. */
class TempleGoblinDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, "g" + (1 + RandomFunction.random(7))) }
        label("g1")
            npc("Me hear there ghost in temple crypt! No one see it, but sometimes they hear it. 'Wooo... woooo...' it say.")
            options(
                DialogueOption("call", "Who ya gonna call?"),
                DialogueOption("afraid", "I ain't afraid of no ghost!"),
                DialogueOption("yub", "Can you tell me about Yu'biusk?")
            )
        label("call")
            npc(ChatAnim.HAPPY, "Big High War God!")
        label("afraid")
            npc(ChatAnim.LAUGH, "Me not 'fraid of no ghost neither! Ha ha ha! Me strong warrior of Big High War God, not 'fraid of nothing!")
        label("yub")
            npc("Me not know about Yu'biusk. You should ask high priest. He know lots about stuff.")
        label("g2")
            npc(ChatAnim.HAPPY, "Me mighty warrior of Big High War God! Me find farmer working in field and me attack! He so scared he run off! Then me trample on crops! This deeds of great warrior of Big High War God!")
            options(DialogueOption("well", "Well done."), DialogueOption("yub", "Can you tell me about Yu'biusk?"))
        label("well")
            npc(ChatAnim.HAPPY, "Big High War God smile on me!")
        label("g3")
            npc("Me hear Dorgesh-tribe come back from under ground. Maybe now all tribes united, prophecy will come true! Chosen Commander come, lead all tribes to victory over world!")
            options(DialogueOption("prophecy", "Can you tell me about the prophecy?"), DialogueOption("yub", "Can you tell me about Yu'biusk?"))
        label("prophecy")
            npc("Me not know about prophecy. You should ask high priest. He know lots about things.")
        label("g4")
            npc(ChatAnim.ANGRY, "Shh! Not to talk in temple!")
            options(DialogueOption("sorry", "Sorry."), DialogueOption("yub", "Can you tell me about Yu'biusk?"))
        label("sorry")
            npc(ChatAnim.ANGRY, "Shhh!")
        label("g5")
            npc(ChatAnim.HAPPY, "Praise Big High War God!")
            options(DialogueOption("praise", "Praise Big High War God!"), DialogueOption("yub", "Can you tell me about Yu'biusk?"))
        label("praise")
            exec { _, _ -> }
        label("g6")
            npc("Me glad me finally get to secret goblin temple! Me walk long way to get here, always in danger of humans.")
            npc(ChatAnim.HAPPY, "But now me here, me safe! There no humans here!")
            options(DialogueOption("nohumans", "No, of course not.", "No, of course not. No humans at all."), DialogueOption("yub", "Can you tell me about Yu'biusk?"))
        label("nohumans")
            exec { _, _ -> }
        label("g7")
            npc(ChatAnim.ANGRY, "Me hate humans! When me leave temple, me go and kill many humans!")
            options(DialogueOption("hate", "Why do you hate humans?"), DialogueOption("yub", "Can you tell me about Yu'biusk?"))
        label("hate")
            npc(ChatAnim.ANGRY, "Humans kill my brother! We trying to attack humans, but they kill brother with swords!")
            player(ChatAnim.ASKING, "Why were you attacking them?")
            npc(ChatAnim.ANGRY, "Because they kill my uncle! Uncle go to raid human farm, but human kill him with spiky fork!")
            player(ChatAnim.ASKING, "Why was he raiding the farm?")
            npc(ChatAnim.THINKING, "Because humans kill his friend. Me think. Me can't remember. But it must have been good reason!")
    }
}

/** High Priest Bighead (6489): Zanik, the test, and what he knows once it is passed. */
class HighPriestDialogue : DialogueLabeller() {
    private val greetings = arrayOf(
        "May the Big High War God fill your eyes with hate for his enemies!",
        "May the Big High War God fill your soul with the glory of war!",
        "May the Big High War God fill your arms with strength to do his bidding!",
        "May the Big High War God fill your heart with courage to die for him!",
        "May the Big High War God clear your mind of all thoughts!")

    override fun addConversation() {
        exec { player, _ -> setAttribute(player, "lotg:greeting", RandomFunction.random(greetings.size)) }
        npc(greetings[getAttribute(player!!, "lotg:greeting", 0).coerceIn(0, greetings.size - 1)])
        goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
            options(
                DialogueOption("yub", "Can you tell me about Yu'biusk?", skipPlayer = false),
                DialogueOption("zanik", "Where is Zanik?", optionIf = { p, _ -> LandOfTheGoblins.stage(p) in IN_TEMPLE until COMPLETE }),
                DialogueOption("name", "What is the Big High War God's true name?", optionIf = { p, _ -> getAttribute(p, ATTR_TEST, false) }),
                DialogueOption("six", "Why are there only six tribes in the temple?", optionIf = { p, _ -> getAttribute(p, ATTR_TEST, false) }),
                DialogueOption("nvm", "Never mind.")
            )
        label("nvm")
            exec { _, _ -> }
        label("zanik")
            npc(ChatAnim.ASKING, "Zanik? Who is Zanik?")
            options(
                DialogueOption("dorg", "She's a Dorgeshuun goblin."),
                DialogueOption("cc", "She's the Chosen Commander.")
            )
        label("dorg")
            npc("Yes, there was goblin who say she Dorgesh-goblin. She have big eyes and she speak in strange accent. She ask about Yu'biusk, but she not pass test.")
            npc(ChatAnim.ANGRY, "She not just not know answers, lots of goblins not know. She start shouting crazy ideas, about how war is bad and we not need gods.")
            npc("Huzamogaarb guards, guards in black armour, they grab her, they put her in prison in Huzamogaarb enclave.")
        label("cc")
            npc(ChatAnim.LAUGH, "Chosen Commander? You have history mixed up. Chosen Commander come in future, not now. When Chosen Commander come, I know, and I not see any Chosen Commander today.")

        label("yub")
            exec { player, _ -> if (getAttribute(player, ATTR_TEST, false)) loadLabel(player, "yub_known") }
            npc("That knowledge not for ordinary goblin. Only those who understand ways of Big High War God may learn secret.")
            options(
                DialogueOption("understand", "I understand the ways of the Big High War God."),
                DialogueOption("notforme", "It's not for me, then.")
            )
        label("notforme")
            npc(ChatAnim.HAPPY, "That good. True goblin not want to understand. Fight and die for glory of Big High War God. Never ask question or have thought.")
        label("understand")
            npc(ChatAnim.ASKING, "Do you? You must prove it to me. Pass test.")
            options(
                DialogueOption("test", "I'm ready for the test."),
                DialogueOption("notready", "I'm not ready for the test.")
            )
        label("notready")
            exec { _, _ -> }

        label("test")
            npc("Then I begin test.")
            npc(ChatAnim.ASKING, "True or false: those who do not believe in Big High War God, whether they goblins or other races, must die.")
            options(DialogueOption("q1t", "True."), DialogueOption("q1f", "False."), DialogueOption("idk", "I don't know."))
        label("q1t")
            npc(ChatAnim.ASKING, "Oh? Why?")
            options(
                DialogueOption("q1ok", "The Big High War God commands it."),
                DialogueOption("q1astray", "Otherwise they would lead us astray."),
                DialogueOption("idk", "I don't know.")
            )
        label("q1astray")
            npc(ChatAnim.ANGRY, "That wrong! No true goblin be led astray by those who not believe. If goblin led astray, that goblin deserve to die!")
            npc(ChatAnim.ANGRY, "I think you weak in faith, if you think you be led astray. You go now, think on this, be stronger in faith.")
        label("idk")
            npc("That good. Goblins not meant to know ways of Big High War God. Now go, fight and die for his glory and never think again.")
        label("q1f")
            npc(ChatAnim.ASKING, "Oh? Why not?")
            options(
                DialogueOption("q1fcmd", "The Big High War God commands it."),
                DialogueOption("q1fgob", "Goblins should not fight against goblins.", "Goblins should not fight against goblin."),
                DialogueOption("q1fconv", "We should try to convert them instead."),
                DialogueOption("idk", "I don't know.")
            )
        label("q1fcmd")
            npc(ChatAnim.ASKING, "Big High War God command we NOT kill enemies?")
            npc(ChatAnim.ANGRY, "You not understand Big High War God at all! You like filthy, stinking cave goblin! Go away and think on how stupid you are!")
        label("q1fgob")
            npc("It true that prophet Hopespear tell us goblin should not fight against goblin. But Big High War God, He command that those who not believe must die.")
            npc("To little mind, weak mind, this seems to contradict. But only if you not have faith. In Big High War God there no contradiction.")
        label("q1fconv")
            npc(ChatAnim.ASKING, "Convert them?")
            npc(ChatAnim.ANGRY, "You stupid goblin! You not even know name of god. He Big High WAR God! We kill enemies, not convert!")
        label("q1ok")
            npc(ChatAnim.HAPPY, "That right! It in commandments.")
            npc("'Not to doubt Big High War God! Doubters must die!' This mean we slay goblins who not believe.")
            npc("'Always to slay enemies of Big High War God! Enemies must die!' This mean we slay other races who not believe.")
            npc(ChatAnim.ASKING, "Second question. True or false: Big High War God chose goblins to be his race because goblins mighty warriors.")
            options(DialogueOption("q2t", "True."), DialogueOption("q2f", "False."), DialogueOption("idk", "I don't know."))
        label("q2t")
            npc(ChatAnim.ASKING, "Really? Then how we come to be mighty warriors, before Big High War God find us?")
            options(
                DialogueOption("q2taught", "We taught ourselves to be mighty!"),
                DialogueOption("q2other", "Some other god made us mighty."),
                DialogueOption("q2nat", "We are naturally mighty warriors."),
                DialogueOption("idk", "I don't know.")
            )
        label("q2taught")
            npc(ChatAnim.ANGRY, "Fool! Heretic! You guilty of sin of pride! Goblins teach selves nothing. All good we have come from Big High War God!")
        label("q2other")
            npc("You confused. Yes, in time of great wars, some goblins serve other gods. But no one make us mighty but Big High War God.")
            npc("Look around at how mighty we are! How we proud of war, how we never flinch from battle or pain or death, how we never surrender of show mercy or pity!")
            npc(ChatAnim.ASKING, "How could any other god but Big High War God do this?")
        label("q2nat")
            npc(ChatAnim.LAUGH, "Naturally? Ha ha ha!")
            npc("Let me tell you what goblins are naturally! We tiny, we weak, we cowardly, we love peace and not war!")
            npc("All that is good, that is strong, that is powerful, we get from Big High War God! Go away and remember this.")
        label("q2f")
            npc(ChatAnim.ASKING, "Oh? Why you say that?")
            options(
                DialogueOption("q2fother", "He chose us for some other quality."),
                DialogueOption("q2ok", "Goblins were not mighty warriors before he chose us."),
                DialogueOption("q2fnot", "Goblins are not mighty warriors."),
                DialogueOption("idk", "I don't know.")
            )
        label("q2fother")
            npc(ChatAnim.ASKING, "What other quality important, except that we great warriors?")
            npc(ChatAnim.ANGRY, "Get away, silly goblin! Too much drink muddle brain, give you strange thoughts!")
        label("q2fnot")
            npc(ChatAnim.ANGRY, "How dare you? You insult goblin race in holy temple! We mighty warriors becasue we worship Big High War God!")
            npc(ChatAnim.ANGRY, "Goblins like you, who say we not strong, you are thing that make us weak! Never doubt, never question, never think! That way of Big High War God.")
        label("q2ok")
            npc(ChatAnim.HAPPY, "That good! Goblins mighty warriors now, but that only because Big High War God make us so! Without Big High War God we nothing! Remember that.")
            npc(ChatAnim.ASKING, "Third question. True or false: goblin leaders should be good at planning in order to win battles.")
            options(DialogueOption("q3t", "True."), DialogueOption("q3f", "False."), DialogueOption("idk", "I don't know."))
        label("q3t")
            npc(ChatAnim.ASKING, "Oh? Why you say that?")
            options(
                DialogueOption("q3vic", "Big High War God rewards victory."),
                DialogueOption("q3think", "Big High War God teaches us to think for ourselves."),
                DialogueOption("q3part", "Planning is part of war and all parts of war are good."),
                DialogueOption("idk", "I don't know.")
            )
        label("q3vic")
            npc(ChatAnim.ASKING, "Even victory that comes through clever dirty tricks? Even victory that comes through breaking Big High War God's commandments?")
            npc("No. Not all victory honour Big High War God.")
        label("q3think")
            npc(ChatAnim.ASKING, "What? Where you hear that?")
            npc("You think for yourself, you maybe think stupid, dangerous thoughts. You maybe think war not good, or Big High War God not best god.")
            npc("No. Do not think for self. Think only thoughts of Big High War God. His thoughts perfect, so if you think different thoughts, those thoughts bad.")
            npc("That why Big High War God command, 'Not to make own plans. Thinkers must die.'")
        label("q3part")
            npc("You confused. It true all parts of war are good, but not all parts of war are for goblins.")
            npc("Big High War God not make us commanders. He make us solders, and send commanders to lead us. They make plans for us. We not have commander now, but still we must not make own plans.")
        label("q3f")
            npc(ChatAnim.ASKING, "Why not?")
            options(
                DialogueOption("q3ok", "That's one of the commandments."),
                DialogueOption("q3ctrl", "The Big High War God controls the outcome of the battle."),
                DialogueOption("q3stupid", "Goblins are stupid and would make poor plans."),
                DialogueOption("idk", "I don't know.")
            )
        label("q3ctrl")
            npc("That true. But it true whether goblin leaders make plans or not. So it not answer question.")
        label("q3stupid")
            npc(ChatAnim.ANGRY, "You call me stupid? Big High War God make goblins perfect! Big High War God tell us not make plans, but if we make plans, they be best plans ever!")
        label("q3ok")
            npc(ChatAnim.HAPPY, "That right. 'Not to make own plans. Thinkers must die.'")
            npc(ChatAnim.ASKING, "Last question. Prophecy say some day Big High War God send Chosen Commander. What Chosen Commander do?")
            options(
                DialogueOption("q4yub", "Lead all goblins to the promised land of Yu'biusk."),
                DialogueOption("q4ok", "Lead goblins to victory over the whole world."),
                DialogueOption("q4destroy", "Destroy the world."),
                DialogueOption("q4fight", "Make goblins fight one another."),
                DialogueOption("idk", "I don't know.")
            )
        label("q4yub")
            npc(ChatAnim.ANGRY, "Yu'biusk? You have story wrong way round!")
            npc("Yu'biusk land all goblins come from. But there no prophecy we go back there.")
        label("q4destroy")
            npc(ChatAnim.ASKING, "Destroy world? Why Big High War God want to do that? Then there be no goblins to fight for him!")
        label("q4fight")
            npc(ChatAnim.LAUGH, "Ha ha ha! Big High War God not need send commander to do that! Only reason goblins not fight more is prophet Hopespear say not.")
        label("q4ok")
            npc(ChatAnim.HAPPY, "That right! And war will end in victory and victory last forever!")
            npc(ChatAnim.HAPPY, "You have passed test. Now I answer questions.")
            exec { player, _ -> setAttribute(player, ATTR_TEST, true); LandOfTheGoblins.quest(player).updateVarps(player) }
            goto("menu")

        label("yub_known")
            npc("Yu'biusk is goblin legend. Very old legend, from before this temple built, from before Hopespear the prophet. Even before great war.")
            npc("Legend say that goblins come from land of Yu'biusk. Big High War God find goblins in Yu'biusk and bring them to other lands to train them as warriors.")
            goto("yub_opts") // a label is a stage of its own: the line above does not run on into it
        label("yub_opts")
            options(
                DialogueOption("return", "Will goblins ever return to Yu'biusk?"),
                DialogueOption("where", "Where is Yu'biusk?"),
                DialogueOption("name", "What is the Big High War God's true name?"),
                DialogueOption("six", "Why are there only six tribes in the temple?"),
                DialogueOption("nvm", "Never mind.")
            )
        label("return")
            npc(ChatAnim.ASKING, "Why we want to return to Yu'biusk? In Yu'biusk we weak. Big High War God take us from Yu'biusk and make us strong.")
            goto("yub_opts")
        label("where")
            npc(ChatAnim.THINKING, "Me not know. Me think Snothead know though.")
            player(ChatAnim.ASKING, "Where can I find him?")
            npc("He is in temple crypt. He dead!")
            player(ChatAnim.SAD, "Oh well.")
            npc("Maybe me ask him next time me see him.")
            player(ChatAnim.ASKING, "What? But you said he was dead!")
            npc(ChatAnim.LAUGH, "Ha ha! You not know. Since you pass test, me tell you.")
            npc("When goblin high priest die, they buried in crypt in special magic way. This mean next high priest can ask them questions, even though they dead. I just say name of priest over grave, and he appear and answer questions.")
            exec { player, _ -> setAttribute(player, ATTR_ASKED_CRYPT, true) }
            options(
                DialogueOption("return", "Will goblins ever return to Yu'biusk?"),
                DialogueOption("old", "Can I talk to the old high priest?")
            )
        label("old")
            npc("No. Only high priest allowed into crypt.")
            npc("You not get into crypt. Door locked by six keys, kept by six tribal priests.")
            npc("Priests only give keys to me. They not give them to normal goblin like you.")
            goto("menu")
        label("name")
            npc("You ask many questions. Big High War God's true name not for normal goblin minds.")
            npc("But since you pass test, I tell you. His true name Bandos.")
            npc("That name that ogres call him, that orks call him. That name that goblin priests call him on holy days. But normal goblins, you must show respect. You only call him Big High War God.")
            options(
                DialogueOption("yub", "Can you tell me about Yu'biusk?"),
                DialogueOption("six", "Why are there only six tribes in the temple?"),
                DialogueOption("dead", "You do know Bandos is dead, right?"),
                DialogueOption("nvm", "Never mind.")
            )
        label("dead")
            npc(ChatAnim.ANGRY, "What you talking about? Bandos not dead. Nothing can kill Big High War God.")
            player("He fought Armadyl on Gielinor. Armadyl killed him, turning him into stone with a cannon powered by divine energy.")
            npc("I heard of Armadyl. Big Chicken God. Fought against Bandos in God Wars. He weak, he let Saradomin push him round. No way he kill Bandos. You wrong.")
            player("But you can go and see what's left of him! His head's there near the G... near our village!")
            npc(ChatAnim.ANGRY, "No! You lying, or you crazy, and when Bandos hear you talking like that he kill you either way. Now stop it.")
            goto("menu")
        label("six")
            npc("Goblin tribes are thing of past. Long ago, all goblins divided into twelve tribes. Dorgeshuun tribe rebel, Big High War God punish them, then there eleven tribes.")
            npc("No other tribes disappear like Dorgeshuun, but over ages, tribes all merge. Now most goblins, they not know what tribe they come from.")
            npc("Sometimes goblins remember. General Wartface and General Bentnoze, they know they come from different tribes. But most goblins in Goblin Village, they not know what tribes they come from.")
            npc("Sometimes, goblins who know what tribe they come from, they come here and make tribal room. They colour armour different colours to show what tribe they in. But not all tribes here.")
            options(
                DialogueOption("rooms", "How can I get into the tribal rooms?"),
                DialogueOption("yub", "Can you tell me about Yu'biusk?"),
                DialogueOption("name", "What is the Big High War God's true name?")
            )
        label("rooms")
            npc("No one really know what goblin from what tribe. So when goblin want to be part of tribe, they dye armour in special tribe colour.")
            options(
                DialogueOption("dye", "Where can I get dye?"),
                DialogueOption("yub", "Can you tell me about Yu'biusk?"),
                DialogueOption("name", "What is the Big High War God's true name?"),
                DialogueOption("nvm", "Never mind.")
            )
        label("dye")
            npc("Me not sure. Me not need dye, me go into any room me like because me high priest.")
            npc(ChatAnim.HAPPY, "Me hear other goblins say they go to witch-lady in Draynor to get dye. Me hope they beat up witch-lady and take dye! That way of Big High War God!")
    }
}

/** The six tribal priests' sermons, word for word. */
class TribePriestDialogue(private val tribe: LandOfTheGoblins.Companion.Tribe) : DialogueLabeller() {
    override fun addConversation() {
        val b = LandOfTheGoblins.brotherSister(player!!)
        when (tribe) {
            LandOfTheGoblins.Companion.Tribe.HOROGOTHGAR -> {
                npc(ChatAnim.HAPPY, "Let me tell you story about Hopespear, $b! He prophet of Big High War God! He very holy goblin!")
                npc("When Hopespear old, he walking near Goblin Village, and little goblin children came out of village and make fun of Big High War God. They say they not believe.")
                npc("Hopespear look at them, and curse them in name of Big High War God. Then lightning come out of sky and burn children up!")
            }
            LandOfTheGoblins.Companion.Tribe.SARAGORGAK -> {
                npc("May Big High War God give you faith.")
                npc("Before you enter battle, clear mind of thought. Do not think about what you will do or what may happen.")
                npc("When battle start, Big High War God guide your arm and fill your heart with courage.")
                npc("Have faith in Big High War God. He rule all war, so whatever happen in war, it his will.")
            }
            LandOfTheGoblins.Companion.Tribe.YURKOLGOKH -> {
                npc(ChatAnim.HAPPY, "Goblins great nation in time of great war, $b! Whole goblin tribes go to war, fight as one army. Goblins line up behind great commander in lines so long you not see both ends.")
                npc(ChatAnim.HAPPY, "Then goblins meet other armies on field of battle! Sword clash on shield, arrows fly through air! There more goblins than enemy can count, and every goblin a great warrior!")
            }
            LandOfTheGoblins.Companion.Tribe.HUZAMOGAARB -> {
                npc("Let me tell you story of Dorgesh-tribe, $b!")
                npc(ChatAnim.ANGRY, "Dorgesh-tribe weak and puny and stupid. They think their own lives more important than doing will of Big High War God. That why they run away. They not true goblins!")
                npc(ChatAnim.ANGRY, "Big High War God banish them because he strong and they weak. Now they come back, I think he will banish them again! Banish them to deepest pits of fire under earth where they suffer forever!")
            }
            LandOfTheGoblins.Companion.Tribe.EKELESHUUN -> {
                npc("Remember! Goblins are mighty army! Big High War God himself train us in time of war!")
                npc("Big High War God not choose us because we many, or because we strong. We nothing before he choose us! But he take us from Yu'biusk with mighty hand and make us strong!")
            }
            LandOfTheGoblins.Companion.Tribe.NAROGOSHUUN -> {
                npc(ChatAnim.HAPPY, "Soon, $b! Big High War God send Chosen Commander!")
                npc(ChatAnim.HAPPY, "Chosen Commander lead goblins into war as one army, and we conquer all armies of whole world! Then Big High War God himself return and sit on throne of bronze and rule over all!")
            }
        }
    }
}

/** Zanik in the Huzamogaarb prison (6396). */
class ZanikPrisonDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (getAttribute(player, "lotg:zanik-met", false)) loadLabel(player, "again") }
        npc(ChatAnim.ANGRY, "What do you want now?")
        player(ChatAnim.HAPPY, "Zanik! It's me, ${pn()}!")
        npc(ChatAnim.ASKING, "${pn()}?")
        player("I turned myself into a goblin so I could get in here!")
        npc(ChatAnim.HAPPY, "Oh! Thank you, ${pn()}! I knew you'd come to rescue me!")
        exec { player, _ -> setAttribute(player, "lotg:zanik-met", true); loadLabel(player, "menu") }
        label("again")
            npc(ChatAnim.WORRIED, "${pn()}! You've got to get me out of here!")
            goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
            options(
                DialogueOption("sphere", "I have a teleport sphere here.", optionIf = { p, _ -> inInventory(p, LandOfTheGoblins.DORGESH_KAAN_SPHERE) }),
                DialogueOption("why", "Why did you get put in prison?"),
                DialogueOption("learned", "Have you learned anything about Yu'biusk?"),
                DialogueOption("rescue", "How can I rescue you?"),
                DialogueOption("sit", "Sit tight. I'll be back soon.")
            )
        label("why")
            npc(ChatAnim.SAD, "I said the wrong things to the high priest.")
            npc("The high priest said he would answer my questions if I passed a test about goblin religion.")
            npc(ChatAnim.SAD, "But I didn't know how to answer! I don't know anything about goblin religion!")
            npc(ChatAnim.SAD, "They were already suspicious of me because I was a cave goblin rather than a surface goblin. So when I couldn't answer, they locked me up in here.")
            goto("menu")
        label("learned")
            npc("I'm sure the high priest knows something. He said he would tell me if I passed his test. But I failed, so I'm in here.")
            goto("menu")
        label("rescue")
            npc("I just need a Moving-Over-Distance Sphere. The goblins confiscated mine when they put me in here.")
            npc("They didn't know what it was, and they were frightened that it might explode if they broke it. So they put it away in one of the crates around here.")
            goto("menu")
        label("sit")
            exec { _, _ -> }
        label("sphere")
            npc(ChatAnim.HAPPY, "Oh, thank you, ${pn()}!")
            npc("I shouldn't try coming back in here, so it's all up to you now to find the way to Yu'biusk!")
            exec { player, npc -> LotgListeners.zanikTeleportsOut(player, npc) }
    }
}

/** The five dead high priests after their fight: what they know, and the name of the one before. */
class DeadPriestDialogue(private val index: Int) : DialogueLabeller() {
    private data class Lines(val greet: String, val where: List<String>, val pred: String, val why: String, val dead: String, val bye: String?)
    private val lines = listOf(
        Lines("You beat me. What you want?",
            listOf("It long way away. Me not know where. Priest who come before me, he say that when goblins die we go to Yu'biusk. Perhaps he know where it is."),
            "Snailfeet. That his name.", "You not goblin. Not high priest. So me attack.", "It dark. Very dark. And cold.", "..."),
        Lines("You beaten me. Ask your questions.",
            listOf("Far, far away. Me not know where. But priest who come before me, he say that when goblins die in battle our souls travel to Yu'biusk."),
            "Mosschin.", "You not goblin high priest! Me only answer questions for goblin high priest!", "Why me here? Me die in battle, fighting humans! Why me not in Yu'biusk?", "..."),
        Lines("You have defeated me, human, Ask your questions.",
            listOf("Far, far away, on the other side of the world. Long ago, the Big High War God brought goblins from Yu'biusk. The priest who came before me said that whenever goblins die in battle and their blood spills onto the ground, Yu'biusk is close and their souls can travel there."),
            "Redeyes.", "I only answer the questions of those who are worthy. I had to test you.", "All alone. I thought my soul would travel to Yu'biusk. But perhaps I was not worthy.", "Goodbye, human."),
        Lines("You have defeated me, human. Ask your questions.",
            listOf("Yu'biusk is far away. Beyond the icelands to the north, beyond the mountains to the west, beyond the oceans to the south and the deserts to the east.",
                "But it is also close. Wherever goblins fight in the name of the Big High War God and their blood spill on the ground, Yu'biusk is close.",
                "My predecessor told me that no living goblin has ever gone back to Yu'biusk. I think, if no living goblin can go there, then perhaps the dead can."),
            "Strongbones. He was a mighty priest and warrior of the Big High War God. It was he who learned the magic that allows us to be called up to speak with the living.",
            "You are not a goblin high priest, so I had to see if you were worthy.",
            "I had thought perhaps I would go to Yu'biusk, to fight in endless battles with the Big High War God but, instead, there is only endless sleep.", "Good luck in your quest, human."),
        Lines("You have proved yourself the stronger, human. Ask your questions.",
            listOf("Yu'biusk is not a place on Gielinor. It is another plane of existence. No goblin alive today has ever been there.",
                "It is many millennia since the Big High War God brought our ancestors from Yu'biusk, but the call to that plane is still strong in us.",
                "If the barriers between the planes were ever to be broken, goblin blood would call out to open a portal to Yu'biusk."),
            "His name is not important. He is not buried here. Before my time, priests were cremated, and their ashes scattered to the winds. You cannot talk to him.",
            "You are a human, not one of the children of the Big High War God. For this reason you had to prove yourself in combat before I could answer you.",
            "I cannot tell you. I no longer remember what it is like to be alive.",
            "Goodbye, human. I am sure that the Chosen Commander will find what she is looking for when you bring her to Yu'biusk."),
    )

    override fun addConversation() {
        val l = lines[index]
        npc(l.greet)
        goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
            options(
                DialogueOption("where", "Where is Yu'biusk?"),
                DialogueOption("pred", "What was your predecessor's name?"),
                DialogueOption("why", "Why did you attack me?"),
                DialogueOption("dead", "What's it like being dead?"),
                DialogueOption("bye", "Goodbye.", optionIf = { p, _ -> getAttribute(p, "lotg:asked", false) })
            )
        label("where")
            exec { player, _ -> asked(player); if (index == 4) LandOfTheGoblins.setStage(player, STRONGBONES) }
            for (w in l.where) npc(w)
            goto("menu")
        label("pred")
            exec { player, _ -> asked(player); if (index < 4) LandOfTheGoblins.setStage(player, CRYPT + 1 + index) }
            npc(l.pred)
            goto("menu")
        label("why")
            exec { player, _ -> asked(player) }
            npc(l.why)
            goto("menu")
        label("dead")
            exec { player, _ -> asked(player) }
            npc(l.dead)
            goto("menu")
        label("bye")
            npc(l.bye ?: "...")
            exec { player, npc -> removeAttribute(player, "lotg:asked"); LotgListeners.fadeAway(player, npc) }
    }
    private fun asked(player: Player) = setAttribute(player, "lotg:asked", true)
}

/** By the fungus ring: Zanik waiting, Oldak and the power relay. */
class ZanikMachineDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "This is incredible, ${pn()}! I can't believe we're really going to go to the Land of the Goblins that Grubfoot talked about!")
        npc("You should help Oldak with the machine. He wants me to stand here so that when the portal opens it'll have a goblin right next to it.")
    }
}

class OldakMachineDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Ah, ${pn()}. The machine is nearly ready.")
        npc("When I activate the machine, it will bombard the fungus ring with magical energy. But the power will have to be distributed correctly between the three circles of fungus.")
        npc(ChatAnim.ASKING, "I need to handle the activation. ${pn()}, could you please handle the distribution of power between the rings?")
        npc("The inner ring is two zurgs wide, the next one is four zurgs, and the outer one is six zurgs wide. You will need to distribute the power in proportion to the area inside each ring.")
        exec { player, _ -> setAttribute(player, "/save:lotg:machine-explained", true) }
    }
}

/** Oldak and Zanik while the portal holds (the cutscene in Yu'biusk). */
class OldakYubiuskDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (RandomFunction.random(2) == 0) "a" else "b") }
        label("a")
            npc("You should explore this plane. See if you can find any more information about it. I'll stay here and keep an eye on the portal.")
        label("b")
            npc("I'm not sure how long the portal will stay open, but it's holding for now. You should do your exploring quickly.")
    }
}

class ZanikYubiuskDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.SAD, "There must be something around here somewhere. It can't all be dead...can it?")
    }
}

/** Grubfoot in Goblin Village while the quest is under way and after it (the OSRS port's lines; RS has none). */
class GrubfootVillageDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (isQuestComplete(player, Quests.LAND_OF_THE_GOBLINS)) "after" else "before") }
        label("before")
            npc(ChatAnim.ASKING, "Did you go to Land of Goblins?")
            player("Not yet.")
            goto("shut")
        label("after")
            npc(ChatAnim.ASKING, "Did you go to Land of Goblins?")
            player(ChatAnim.SAD, "Yes, but it wasn't how you'd dreamed. It was a devastated wasteland.")
            npc(ChatAnim.SAD, "Yu'biusk... Land of Goblins... All gone?")
            player(ChatAnim.SAD, "I'm afraid so. And that's not all. Zanik vanished there.")
            npc(ChatAnim.WORRIED, "Chosen Commander? She vanish?")
            player("Yes. A bright white light picked her up and then she was gone.")
            npc("She not gone. I sure of it. Someday she return.")
            goto("shut")
        label("shut")
            exec { player, _ -> loadLabel(player, if (RandomFunction.random(2) == 0) "bent" else "wart") }
        label("bent")
            npc(ChatAnim.ANGRY, 4493, "Shut up Grubfoot!")
        label("wart")
            npc(ChatAnim.ANGRY, 4494, "Shut up Grubfoot!")
    }
}
