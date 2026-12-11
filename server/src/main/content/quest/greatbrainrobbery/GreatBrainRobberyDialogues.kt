package content.quest.greatbrainrobbery

import content.data.Quests
import content.quest.greatbrainrobbery.GreatBrainRobbery.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/*
 * Talk-to dialogues of The Great Brain Robbery, word for word from the OSRS wiki's quest transcript
 * (archive/online/osrs/transcripts-quests/Transcript_The Great Brain Robbery.wikitext) and the NPC transcripts of
 * Brother Tranquility and Smith (archive/online/osrs/transcripts-npcs). Lines the transcript does not give (talking to
 * Brother Tranquility between the doctor's list and the operation) reuse his own transport offer.
 */

const val ZOMBIE_MONK_HEAD = 5623
const val MONK_HEAD = 5608
const val FENK_HEAD = 1670
const val RUFUS_HEAD = 1038
const val MIGOR = 5613

fun onHarmony(player: Player) = player.location.x >= 3760 && player.location.y < 3000 || player.location.x >= 3770 && player.location.y in 9200..9300

fun manOrWoman(player: Player) = if (player.isMale) "man" else "woman"

/** Brother Tranquility, on Mos Le'Harmless (5667) and on Harmony (5668): zombie (5616) until the operation, then himself (5617). */
class TranquilityDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Q.stage(player)
            val harmony = onHarmony(player)
            loadLabel(player, when {
                stage == 0 && !Q.meetsRequirements(player) -> "too_green"
                stage == 0 && Q.vb(player, Q.VB_INTRO) == 0 -> "intro"
                stage == 0 -> "again"
                stage == Q.STARTED && harmony -> "found_anything"
                stage == Q.SPIED && harmony -> "report"
                stage == Q.GET_BOOK -> "book"
                stage == Q.GASSED && harmony -> "gas"
                stage == Q.WARDED && harmony -> "warded"
                stage == Q.FETCH_FENK -> "doctor_said"
                stage == Q.FENK_ARRIVED && !harmony -> "delivered"
                stage == Q.FENK_ARRIVED -> "downstairs"
                stage == Q.OPERATED -> "ow"
                stage == Q.BARRELCHEST_DEAD -> "victory"
                stage >= Q.COMPLETE -> "after"
                harmony -> "back_to_mos"
                else -> "to_harmony"
            })
        }

        label("too_green")
            npc("Excuse me...")
            player("Yes? Can I help you?")
            npc("Sorry to have bothered you; I'm looking for a more experienced adventurer.")

        label("intro")
            npc("Excuse me...")
            player("Yes? Can I help you?")
            npc("I'm looking for a bold and true adventurer to help me with a...a...a little problem?")
            player("Well you've found one... Say, you don't look much like a pirate.")
            player("In fact, you look a little ill.")
            player("A little more than ill, in fact...")
            npc("Shhh!")
            npc("That's all part of the problem...and we can't talk here.")
            player("This is starting to sound a little bit dodgy, and I do appreciate I'm in a hive of scum and villainy as I say this.")
            player("Is there any part of your problem you can tell me?")
            exec { player, _ -> Q.setVb(player, Q.VB_INTRO, 1) }
            npc("Well, all I can say is that I am from a small, cloistered order of monks from a tiny island nearby, and that we have a problem with undead pirates...")
            goto("offer")

        label("again")
            npc("Excuse me...oh, it's you.")
            npc("Have you thought any more about helping our order?")
            player("Er, I might have done. What was the problem again?")
            npc("Our island has been overrun by undead pirates.")
            goto("offer")

        label("offer")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start The Great Brain Robbery quest?"
            )
        label("no")
            player("Well good luck with that.")
        label("yes")
            player("Undead pirates? Let me at em!")
            npc("Oh, you'll help? Wonderful!")
            npc("Now, I'll just transport us to the island...")
            exec { player, _ -> emote(player, Emotes.SCARED) }
            player(ChatAnim.SCARED, "No hitting! No hitting!")
            npc("Are you all right, my child?")
            player("Sorry, sorry.")
            player("I just get this thumping pain in the back of my head whenever I think about travelling to an island full of undead pirates.")
            player("I have no idea why.")
            npc("Hmm, that is odd. Have you considered seeing a doctor?")
            player("No, but I might well do soon if it keeps up.")
            exec { player, _ ->
                Q.setVb(player, Q.VB_INTRO, 2)
                startQuest(player, Quests.THE_GREAT_BRAIN_ROBBERY)
            }
            npc("Anyway, I'll just use the teleport spell I created. Let's go!")
            exec { player, _ -> BrainTravel.toHarmony(player) }
            player(ChatAnim.ANGRY, "Zombies! Back away from those monks now!")
            npc(ChatAnim.WORRIED, ZOMBIE_MONK_HEAD, "Wait! Wait! We ARE monks!")
            player(ChatAnim.ASKING, "What? Seriously? Zombie monks?")
            npc(ChatAnim.NEUTRAL, MONK_HEAD, "Honestly, they are with us, and they aren't zombies.")
            npc(ChatAnim.NEUTRAL, MONK_HEAD, "Sort of, at any rate.")
            npc("It's true. We need your help...will you at least listen to us?")
            player("Okay, but the first one of you that lunges for my brain will be strung up and beaten until they are dead...or very, very sorry.")
            npc("Oh, but of course. I understand that this is very confusing.")
            npc("We are a cloistered order of Saradominist monks. We use this island's relative isolation to translate and illuminate books. We even have a treaty with the pirates; they leave us alone and we provide the occasional")
            npc("blessing they might need.")
            npc("This morning, however, we were awakened by the sound of a ship running aground and, as we readied ourselves to venture out to look for survivors, zombie pirates poured into the monastery.")
            player("Were they particularly drunken-looking?")
            npc("Not that we could tell. They seemed to be being given orders by a twisted little zombie called Mi-Gor and his cadre of sorebones.")
            npc("Some of us, like myself, were dragged away.")
            npc("I remember a terrible pain, and then woke up in this body with Mi-Gor nearby, gloating about having 'enhanced' a zombie with a non-rotting brain.")
            npc("I laid low, pretending to still be unconscious and, after a while, made my move, freeing the others that had been 'enhanced'.")
            npc("We fought our way to the granary and have barred the doors. We stored our now brainless bodies downstairs in case we can be put back to normal.")
            player("And what have they done as a result?")
            npc("It looked like they were going to storm the doors, but then Mi-Gor called them off.")
            player("Called them off? Any idea why?")
            npc("No, none whatsoever.")
            npc("Now that you know our plight, will you help us?")
            player("Of course!")
            npc("Saradomin be praised!")
            npc("There is a secret tunnel into the monastery under the statue in the garden. If you get inside, you can find out what they are planning and we can counter it.")

        label("found_anything")
            npc("So, have you found anything out about the pirates' plans?")
            options(
                DialogueOption("port", "Could you take me back to port?", skipPlayer = true),
                DialogueOption("nothing", "Nothing...", "Nothing yet... What would you recommend doing again?")
            )
        label("port")
            exec { player, _ -> BrainTravel.toMos(player) }
        label("nothing")
            npc("Well, the secret passage into the monastery is located in the gardens.")
            npc("If you pull the statue there out of the way you'll be able to get into the tunnels, and from there into the monastery.")
            player("Thanks!")

        label("report")
            npc("So, have you found anything out about the pirates' plans?")
            player("The pirates are planning on using some sort of sleeping gas to knock you all out!")
            player("When everyone is unconscious, they are going to come in and take you away for brain-swaps!")
            npc("Fiendish!")
            npc("We have to prepare our defence against this threat. I recall something that might well help...")
            player("Is it some sort of potion to counteract the poison?")
            npc("No, no. You see, the gas will work on us faster than a normal poison, and a potion would take too long to diffuse through the stomach.")
            npc("No, what I'm thinking of is a prayer written centuries ago by one of the abbots at the Edgeville Monastery.")
            npc("protected.")
            player("Hmm, how come I've never heard of this prayer?")
            npc("Well, the abbot was slain by a group of raiders. Apparently his faith was little protection against their repeated sword blows.")
            player("Ouch!")
            exec { player, _ -> Q.setStage(player, Q.GET_BOOK) }
            npc("Anyway, the book of prayers he wrote was stored in the Edgeville Monastery, so you will need to go there and retrieve it. And quickly!")
            npc("Here, I'll take you straight back to Mos Le'Harmless.")
            exec { player, _ -> BrainTravel.toMos(player) }

        label("book")
            npc("Do you have the book?")
            exec { player, _ ->
                loadLabel(player, when {
                    inInventory(player, BrainItems.PRAYER_BOOK) -> "book_here"
                    inBank(player, BrainItems.PRAYER_BOOK) -> "book_bank"
                    else -> "book_none"
                })
            }
        label("book_none")
            player("No, I don't.")
            npc("Oh, well hurry to the Edgeville Monastery and get it. We haven't got a moment to lose!")
        label("book_bank")
            player("Yes, in my bank.")
            npc("What use is it there? Go get it and hurry back. We haven't got a moment to lose!")
        label("book_here")
            player("Yes, I have your book here.")
            exec { player, _ -> if (Q.vb(player, Q.VB_WORDS) == 1) loadLabel(player, "read_yet") }
            npc("When you took the book from the shelf, did you say the words?")
            player("Words? What words?")
            npc("The words! The words of power that would prevent...")
            npc("Wait a moment, I forgot to tell you them, didn't I?")
            player("Yes! There were no words! What were they supposed to prevent?")
            npc("Oh dear...in all the excitement I completely forgot about them...")
            npc("I do hope that we can fix things before the locusts arrive...")
            npc("Silly me, all this excitement - and likely that crude brain-operation - made me totally forget. I'm sure that it'll all work out somehow.")
            player(ChatAnim.EXTREMELY_SHOCKED, "LOCUSTS?")
            npc("Oh, don't worry, it'll only be a little swarm.")
            exec { player, _ -> Q.setVb(player, Q.VB_WORDS, 1) }
            npc("Now, back to business.")
            goto("read_yet")
        label("read_yet")
            npc("So have you read the book?")
            exec { player, _ -> loadLabel(player, if (Q.vb(player, Q.VB_READ) == 1) "read" else "not_read") }
        label("not_read")
            player("No, not yet.")
            npc("Well, you should give it a try now, just in case there is anything else you need.")
            npc("No point in going all the way to Harmony and then back because you need something else.")
        label("read")
            player("Yes, I have read the prayer and I know how to perform it.")
            npc("Great! Do you have everything you'll need?")
            exec { player, _ -> loadLabel(player, if (inEquipmentOrInventory(player, BrainItems.HOLY_SYMBOL)) "symbol" else "no_symbol") }
        label("no_symbol")
            player("No, I need to go and get a holy symbol.")
            npc("Well hurry! Who knows what depredations are going on back on Harmony!")
        label("symbol")
            player("Yes, I have the book and the holy symbol I need.")
            exec { player, _ -> Q.setStage(player, Q.GASSED) }
            npc("Excellent! Back to Harmony!")
            exec { player, _ -> BrainTravel.toHarmony(player) }
            npc("Quickly, the pirates have released the gas! Use the prayer. The other brothers will help make it powerful enough to cover the whole of the granary.")

        label("gas")
            npc("Quickly, the pirates have released the gas! Use the prayer, the other brothers will help make it powerful enough to cover the whole of the granary.")

        label("warded")
            npc("Well done! The power of Saradomin will keep the poison from affecting anyone within these walls.")
            player("So what now? Want me to go and kill the zombies?")
            npc("Well, fun as that would be, I was wondering if you could help us get our brains back into the right bodies.")
            player("You know, that was what I was going to suggest next.")
            player("So what do you want me to do, scrub up and grab a pair of pliers or something?")
            npc("No. Just...no.")
            npc("While I trust your skills in all other areas, I can state without fear of contradiction when I say that you are not a brain surgeon.")
            player("Fair enough.")
            npc("No, what we want you to do is bring Doctor Fenkenstrain to us to do the operation.")
            player("That evil, demented, eye-rollingly insane butcher? What could you want with him and his twisted...")
            player("...brain transplanting...")
            player("...cutting edge medical practices?")
            npc("In addition to wanting him to come here and help us, we also would like to let the poor soul atone for his sins and for his attempts to meddle in domains into which man was never meant to pry.")
            npc("Basically, I think when you tell him we have a werewolf- free place for him here on the island, I'm sure he'll agree to come.")
            player("Well, I cant say I agree with this...but I do appreciate that he's likely the only person that knows his way around the inside of someone's skull.")
            npc("You have my word that he will not be able to continue his depraved experiments here on this island and will instead be moulded into a useful and faithful follower of Saradomin.")
            exec { player, _ -> Q.setStage(player, Q.FETCH_FENK) }
            npc("Tell him that he is welcome here in exchange for his help.")
            npc("Want me to take you back to Mos Le'harmless?")
            goto("to_mos_choice")

        label("doctor_said")
            npc("What did the doctor say?")
            player("I haven't been to see him yet.")
            npc("Well, when you do, try your best to persuade him to help.")
            exec { player, _ -> if (!onHarmony(player)) loadLabel(player, "to_harmony") }
            npc("Want me to take you back to Mos Le'Harmless?")
            goto("to_mos_choice")

        label("delivered")
            npc("The doctor was delivered safely, although it seems like a bunch of pirates have stolen your cats.")
            npc("Would you like me to take you to Harmony?")
            goto("to_harmony_choice")

        label("downstairs")
            npc("Well, the doctor is downstairs, waiting for you. I think he said he needed some things before he could begin.")
            npc("Want me to take you back to Mos Le'Harmless?")
            goto("to_mos_choice")

        label("ow")
            npc("Owwwww...")
            player("How's the...brain?")
            npc("Hurts...")
            player("I guessed. Look, I'm going to head out and kill this Mi- Gor joker before he can get his crew together and sail away.")
            player("You going to be okay?")
            npc("Yeah...wow...spinny room...")
            npc("W-wait...I have a bad feeling about this...")
            npc("The pirates m-must have moved something large into the s-secret room to b-block it, and Mi-Gor mentioned he had a bodyguard.")
            npc("You should be prepared for a f-fierce battle.")
            exec { player, _ -> Q.setStage(player, Q.CONFRONT) }
            npc("Have a word with the others. They will bless you before you leave.")
            exec { player, _ -> if (!onHarmony(player)) loadLabel(player, "to_harmony") }
            npc("D-do you want me to take you back to the island?")
            goto("to_mos_choice")

        label("victory")
            player("Well, you'll not have to worry about Mi-Gor any more. I defeated his creation and he seems to have slipped away.")
            npc("Yes, one of the brothers observed him and a few of his sorebones slipping into the water shortly after there was a loud bang from inside the building.")
            npc("It is a pity he escaped, but Saradomin's justice will find him in the end.")
            player("One thing does strike me as odd. He mentioned the name Rabid Jack, which I have heard in connection to zombie pirates before.")
            player("Can you tell me who that is?")
            npc("I cannot, but I do recall hearing it before.")
            npc("One of the pirates on the island said it while in the grip of a terrible fever. The others quietened him down and refused to answer any questions about it.")
            npc("I have no doubt that they know who it is, but I get the feeling that they will not tell you.")
            player("Hmm...I'm sure I might be able to get them to say if I persuade them.")
            player("Still, that's a job for another time. After all that work, I think I might take a bit of a rest.")
            npc("Certainly! Saradomin blesses you for your valiant effort!")
            npc("Here is a lamp blessed by Saradomin. If you pray over it, it will grant you wisdom.")
            player("Did you hear that?")
            npc("Hear what?")
            npc("Oh, that? Sounds a little like locusts.")
            exec { player, _ -> if (!isQuestComplete(player, Quests.THE_GREAT_BRAIN_ROBBERY)) finishQuest(player, Quests.THE_GREAT_BRAIN_ROBBERY) }
            player("Er, time for me to be off, I think.")

        label("after")
            player("How's your head feeling?")
            npc("A lot better, thanks. Can I help you with anything?")
            exec { player, _ ->
                loadLabel(player, when {
                    !BrainItems.ownsAnchor(player) -> "anchor_again"
                    BrainItems.lampLost(player) -> "lamp_again"
                    else -> "popping_by"
                })
            }
        label("anchor_again")
            npc("This washed up on the beach earlier. I thought you could get it fixed by Smithing Smith in Mos Le'Harmless. It could be valuable.")
            exec { player, _ -> addItemOrDrop(player, BrainItems.BROKEN_ANCHOR) }
            player("Thanks.")
            goto("transport")
        label("lamp_again")
            npc("Here is a lamp blessed by Saradomin. If you pray over it, it will grant you wisdom.")
            exec { player, _ -> addItemOrDrop(player, BrainItems.BLESSED_LAMP) }
            player("Thanks.")
            goto("transport")
        label("popping_by")
            player("Not really. I was just popping by to see how you were all getting on and possibly help cull some of the zombies.")
            npc("Your concern is most gratifying. Saradomin be with you.")
            goto("transport")
        label("transport")
            exec { player, _ -> loadLabel(player, if (onHarmony(player)) "back_to_mos" else "to_harmony") }

        label("back_to_mos")
            npc("Do you want me to take you back to Mos Le'Harmless?")
            goto("to_mos_choice")
        label("to_mos_choice")
            options(
                DialogueOption("go_mos", "Yes, please."),
                DialogueOption("stay", "Not right now, thanks.", "Not at the moment, thanks.")
            )
        label("go_mos")
            exec { player, _ -> BrainTravel.toMos(player) }
        label("stay")
            exec { _, _ -> }

        label("to_harmony")
            npc("Would you like me to take you to Harmony?")
            goto("to_harmony_choice")
        label("to_harmony_choice")
            options(
                DialogueOption("go_harmony", "Yes, please."),
                DialogueOption("stay", "Not at the moment, thanks.")
            )
        label("go_harmony")
            exec { player, _ -> BrainTravel.toHarmony(player) }
    }
}

/** The zombie monks upstairs in the granary (5669-5672, showing 5623-5626), the monks who kept their brains (5608-5611). */
class GranaryMonkDialogue(private val zombie: Boolean, private val topFloor: Boolean) : DialogueLabeller() {
    private val pick = RandomFunction.random(7)
    override fun addConversation() {
        exec { player, _ ->
            val cured = Q.vb(player, Q.VB_MONKS) == 1
            loadLabel(player, when {
                cured && player.skills.prayerPoints < player.skills.getStaticLevel(Skills.PRAYER) -> "bless"
                cured -> "woozy${pick % 4}"
                zombie && topFloor -> "top${pick % 2}"
                zombie -> "zombie$pick"
                else -> "monk$pick"
            })
        }
        label("zombie0"); npc("What if I start craving brains?"); player("Just eat a cauliflower or something!"); npc("I don't even know what one of those is!")
        label("zombie1"); npc("This is so awful..."); player("Hang in there, brother, ${player?.username ?: ""} is on the case.")
        label("zombie2"); npc("Something fell off! Something fell off!"); player("I don't wanna know!")
        label("zombie3"); npc("I wish I was back in my own body."); player("I'm working on it, okay? Give me a minute.")
        label("zombie4"); npc("I can feel my brain thumping about in here when I shake my head."); player("Then try to stay still!")
        label("zombie5"); npc("I don't want to be stuck this way!"); player("You won't be, trust me!")
        label("zombie6"); npc("This body feels itchy..."); player("Likely that's all in the mind..."); player("Sorry! Sorry!")
        label("top0"); npc("I don't want to be stuck this way!"); player("You won't be, trust me!")
        label("top1"); npc("Something fell off! Something fell off!"); player("I don't wanna know!")
        label("monk0"); npc("I suppose I should view this as a test of faith..."); player("That's the spirit!"); npc("Except the holy texts are light on plagues of zombie pirates.")
        label("monk1"); npc("Zombies! What ever will we do?"); player("Keep calm. I'm a professional. I'll take care of it.")
        label("monk2"); npc("I knew I should have been a bricklayer...")
        label("monk3"); npc("I don't want to lose my brain!"); player("You won't, trust me!")
        label("monk4"); npc("I was almost all the way through translating that book too...")
        label("monk5"); npc("What if they get in while I'm asleep? Oh no!")
        label("monk6"); npc("So, have you dealt with this sort of problem before?"); player("Sure, although the zombies were drunker, the hostages were less holy and the island was known for exporting swill, not piety."); npc("Oh, well that's okay then.")
        label("bless")
            npc("Would you like to receive a blessing?")
            player("Yes, please!")
            exec { player, npc -> BrainTravel.bless(player, npc) }
            line("You feel the power of Saradomin restore your body.")
        label("woozy0"); npc("Well...ow...at least...oof...I'm back in the right body..."); goto("later")
        label("woozy1"); npc("So...woozy..."); goto("later")
        label("woozy2"); npc("Ow, ow...those staples sting a little..."); goto("later")
        label("woozy3"); npc("This is the worst hangover ever...and I didn't even get drunk!"); goto("later")
        label("later"); player("I think I'll come back when you feel a little better.")
    }
}

/** The monks' brainless bodies in the windmill basement (5673-5677, showing 5619-5622 and Brother Tranquility 5618). */
class BrainlessMonkDialogue : DialogueLabeller() {
    private val pick = RandomFunction.random(4)
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, "say$pick") }
        label("say0"); npc("Glabburbleglubble..."); goto("end")
        label("say1"); npc("Blubblelubblebubblelubble..."); goto("end")
        label("say2"); npc("Plib!"); goto("end")
        label("say3"); npc("Blublublubluh..."); goto("end")
        label("end"); player("Wow, without a brain, these monks seem a lot less holy all of a sudden...")
    }
}

/** Dr Fenkenstrain in his castle while the monks need him (1670 behind 1669); otherwise his own dialogue runs. */
class FenkCastleDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val fenk = Q.vb(player, Q.VB_FENK)
            val crate = Q.vb(player, Q.VB_CRATE)
            loadLabel(player, when {
                fenk < 2 -> "offer"
                crate == 2 -> "nice_crate"
                crate == 3 -> "tight_fit"
                crate == 4 -> "rounding_up"
                else -> "progress"
            })
        }
        label("offer")
            npc(ChatAnim.SCARED, "Are they here yet? I can hear them...howling!")
            player("For all the things you've done, I'd like to pour barbecue sauce on your head and pitch you out that window.")
            player("Instead, I've come to offer you a way out of this castle.")
            npc("Anything, anything. I will do anything to escape the wolves!")
            player("Would you perform multiple brain surgeries on a number of zombie monks?")
            npc(ChatAnim.ASKING, "What?")
            player("I think you heard me. A number of monks on an island off the coast of Mos Le'Harmless have had their brains placed in zombie pirate bodies, and vice versa, and they want you to switch them back.")
            exec { player, _ -> Q.setVb(player, Q.VB_FENK, 1) }
            npc(ChatAnim.SUSPICIOUS, "I see...and how long have you been hearing these 'monks' talking to you?")
            player("Hands up, everyone who is being hunted by packs of ravenous killer werewolves!")
            player("Oh, why, that would be you, doctor.")
            npc("Alright, alright! Whatever you say!")
            npc("I mean, you have to admit that this is a little...unlikely a scenario.")
            player("Oh yes, I'm sure that a man that stitches corpses together for a living would be a good judge of rationality.")
            npc(ChatAnim.ANNOYED, "Did you come here to ask me something or just to insult me?")
            npc("And my medical practice was my living. The corpses thing was just a hobby.")
            player("Yes, I came here to tell you that a group of monks need your services, and that they are willing to shelter you from the werewolves if you will use your medical skills to help them.")
            npc(ChatAnim.THINKING, "Hmm, sounds like an offer I'd have to be really mad to refuse...")
            npc("I accept, but you'll have to get me past those werewolves.")
            player("Well, you've lived here long enough. Is there some way I can smuggle you past?")
            npc("Hmm, their sense of smell is quite acute, so no disguise would work. And I have a slight...reaction...to teleporting.")
            npc("Wait... Rufus might be able to help.")
            player("How do you mean?")
            exec { player, _ -> Q.setVb(player, Q.VB_FENK, 2) }
            npc("Well, he occasionally delivers meat to clients if they are too far away to come and get it themselves. If I were inside a crate of meat then he'd be unable to smell me and you'd be able to get me past.")
            player("Okay, that seems sensible. I'll be right back.")

        label("progress")
            npc("So how is the plan progressing?")
            exec { player, _ -> if (Q.vb(player, Q.VB_FENK) < 3) loadLabel(player, "no_rufus") }
            player("I have got Rufus to agree to let me ship some meat, but I have to build the crate and fill it with fake cats first.")
            npc(ChatAnim.ASKING, "Cats? He thought you were shipping cats?")
            npc("Well, I don't know...if you were a werewolf, I can see you would strike him as THAT sort of person.")
            player(ChatAnim.ASKING, "What? Wait? What sort of person?")
            npc("Oh, it's nothing to worry about.")
            npc(ChatAnim.LAUGH, "Hahahahahahahahahaha! Cats...it all makes sense...")
            player(ChatAnim.ANNOYED, "I get the feeling I'm being maligned...")
        label("no_rufus")
            player("I still need to talk to Rufus.")

        label("nice_crate")
            npc("Well, that's a nice crate, but unless you want me to sit under a layer of (heh heh) cats, I think it'll need a false bottom.")
            player(ChatAnim.ANNOYED, "Fine. And if you keep up these cat remarks I'm going to make sure the crate is shipped upside down, and not give you any padding.")
            npc("Fine. *cough* Catlover *cough*.")
            player(ChatAnim.ANGRY, "Don't make me hurt you!")

        label("tight_fit")
            npc("Well, it'll be a tight fit, but I'm sure I'll be able to squeeze in.")
            npc("Now all you have to do is go and get all your little kitty friends!")
            player(ChatAnim.ANGRY, "Be quiet or I'm going to post this thing direct to Canifis!")
            player("What is with this whole cat thing anyway?")
            npc("Nothing you need to worry about.")
            npc(ChatAnim.LAUGH, "Hahaha - nothing - hehehehe - at all.")
            npc(ChatAnim.LOUDLY_LAUGHING, "Mwuhahahahahahaha! Oh, it's so apt, I can't stop laughing!")
            player(ChatAnim.ANNOYED, "That does it, I'm leaving some nails in the bottom of the crate for him to sit on...")

        label("rounding_up")
            npc("Well, you certainly seem to know what you are doing when it comes to rounding up cats. You must get a lot of practice!")
            player(ChatAnim.FURIOUS, "Urge to kill...rising!")
            npc("Well, regardless, everything seems to be ready for you to call Rufus.")
            npc("Blow your whistle and I'll get in the crate while we wait.")
    }
}

/** Dr Fenkenstrain in the windmill basement on Harmony (5606, showing 1670 from config 70). */
class FenkHarmonyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Q.stage(player)
            loadLabel(player, when {
                stage == Q.FENK_ARRIVED -> "twice"
                stage in Q.GET_TOOLS until Q.OPERATED -> "tools"
                stage >= Q.COMPLETE -> "regret"
                else -> "going"
            })
        }
        label("twice")
            npc(ChatAnim.ANGRY, "You teleported me! Twice!")
            player("I was entirely unaware of at least one of those teleports.")
            npc(ChatAnim.ANGRY, "I told you I reacted badly to teleportation!")
            npc("Well, on the plus side, there was plenty of water to clean my clothing with afterwards...")
            player(ChatAnim.DISGUSTED, "Too...much...information! Mind...reeling!")
            npc("Aside from that, I seem to have arrived in one piece. I apologise for not believing you earlier. Brother Tranquility has told me the full story and I am prepared to help.")
            npc("However, I am going to need a few things.")
            player("Okay, what do you need?")
            npc("I will need a cranial clamp, a pair of brain tongs, three bell jars and at least thirty skull staples.")
            npc("Oh, and a hammer.")
            player(ChatAnim.ASKING, "Brain tongs? Skull staples?")
            player("Where do you suggest I get these things, 'Unusual Implements R Us'?")
            npc("Well, the zombies holed up in the main monastery must have at least one set of those items; otherwise, how did they perform the operation in the first place?")
            player("A fair point. I'll pop back through that secret passage and ambush them.")
            exec { player, _ ->
                Q.setStage(player, Q.GET_TOOLS)
                Q.setVb(player, Q.VB_BARREL, 1)
                Q.setVb(player, Q.VB_HARMLESS_CRATE, 0)
            }
            npc("That won't work. Apparently they have sealed off that passage. The monks heard some explosions and saw the zombies moving something off the ship.")
            npc("It seems they found the passage as they did a little interior rearranging.")
            player("Well then, it looks like I'll go in through the front door.")
            npc(ChatAnim.LAUGH, "Hah, only if you can walk through wood! They sealed it with planks.")
            player(ChatAnim.ANGRY, "Okay, that does it. I'll...I'll...")
            player(ChatAnim.THINKING, "Wait a moment... That ship has cannons, right?")
            npc("I believe so.")
            player("Then I'll storm on board, grab some gunpowder and blow those doors off their hinges!")
            npc(ChatAnim.WORRIED, "That sounds pretty dangerous.")
            player("Oh, this is nothing. All in a day's work for me.")
            player("See you later, doctor. Whatever party they are planning in there, I have to go pick up my invitation.")

        label("tools")
            exec { player, _ -> if (!BrainItems.hasAnyTool(player)) loadLabel(player, "check") }
            exec { player, _ -> if (!BrainItems.giveHammer(player)) loadLabel(player, "staples") }
            player("I have a hammer for you, doctor.")
            npc("Very nice. Although, a sterilised one would be better.")
            goto("staples")
        label("staples")
            exec { player, _ -> if (!BrainItems.giveStaples(player)) loadLabel(player, "clamp") }
            player("I have some skull staples for you, doctor.")
            npc("Hmmm, size 3 staples. Interesting...")
            goto("clamp")
        label("clamp")
            exec { player, _ -> if (!BrainItems.giveOne(player, BrainItems.CRANIAL_CLAMP, Q.VB_CLAMP)) loadLabel(player, "tongs") }
            player("I have a cranial clamp for you, doctor.")
            npc("Excellent, this will come in handy.")
            goto("tongs")
        label("tongs")
            exec { player, _ -> if (!BrainItems.giveOne(player, BrainItems.BRAIN_TONGS, Q.VB_TONGS)) loadLabel(player, "jars") }
            player("I have a cranial clamp for you, doctor.")
            npc("Wonderful...and they even have easy-grip handles, too.")
            goto("jars")
        label("jars")
            exec { player, _ ->
                val given = BrainItems.giveJars(player)
                loadLabel(player, when { given == 0 -> "check"; given == 1 -> "jar_one"; else -> "jar_some" })
            }
        label("jar_one")
            player("I have a bell jar for you, doctor.")
            npc("It's exactly this style of jar that I need, thank you.")
            goto("check")
        label("jar_some")
            player("I have some bell jars for you, doctor.")
            npc("It's exactly this style of jar that I need, thank you.")
            goto("check")
        label("check")
            exec { player, _ -> loadLabel(player, if (BrainItems.allGiven(player)) "operate" else "not_yet") }
        label("not_yet")
            npc("When you have all the equipment I asked for, come and see me so we can begin the procedure.")
        label("operate")
            npc("Well, that's all of the items I'll need to get this situation fixed up.")
            player("So we can begin immediately?")
            npc("That's right.")
            npc("Could you please keep notes of what I do, for posterity?")
            player("Certainly. That and I'll be keeping an eye on you to make sure nothing 'untoward' happens to those brains.")
            npc("Well, that is your prerogative.")
            npc("Let us get this operation started. I'll begin by using the...")
            exec { player, _ -> OperationCutscene(player).start() }

        label("going")
            player("How are things going, doctor?")
            npc("I have been talking with some of the monks. They do seem to be rather intelligent for members of the clergy.")
            npc("The ones with brains, that is.")
            player("I'm sure that glowing review will endear you to them.")

        label("regret")
            player("How are things going, doctor?")
            npc("After talking with these monks and seeing your efforts to save them...I'm starting to regret my past actions.")
            player("Well, we all make mistakes.")
            player("Admittedly, most of us don't accidentally trip and sew a bunch of dead bodies together.")
            npc("I know...I think that my time here will be well spent trying to atone for what I did.")
            npc("Thank you for helping me see the error of my ways, ${player?.username ?: ""}.")
    }
}

/** Rufus in Canifis while Fenkenstrain needs smuggling: the meat shipment, or his own dialogue for meat in general. */
class RufusShipmentDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("shipment", "Talk about the meat shipment", skipPlayer = true),
            DialogueOption("general", "Talk about meat in general", skipPlayer = true)
        )
        label("general")
            exec { player, npc -> runTask(player, 1) { player.dialogueInterpreter.open(npc.id, npc) } }
        label("shipment")
            exec { player, _ ->
                loadLabel(player, when {
                    !BrainItems.wearingCharos(player) -> "no_ring"
                    Q.vb(player, Q.VB_FENK) < 3 && !getAttribute(player, BrainItems.ATTR_PARTS, false) -> "ask"
                    Q.vb(player, Q.VB_FENK) < 3 -> "whistle_owed"
                    BrainItems.whistleLost(player) -> "lost_whistle"
                    BrainItems.partsLost(player) -> "lost_parts"
                    else -> "nothing_lost"
                })
            }
        label("no_ring")
            line("Since you are not wearing the Ring of Charos, you will be unable to convince Rufus you are a werewolf, and so he is unlikely to deliver meat for you.")
        label("ask")
            player("Hey, Rufus, I heard that you do deliveries of meat. Could you send me a crate of supplies to Mos Le'Harmless?")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Well, it's a bit of a way to go, but for you, I'd wrrrite up a shipping orderrr.")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "What do you want to send?")
            player("Er, some meat?")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Well, I didn't think you wanted to send shoes, frrriend; this is a meat shop. What I mean is, what KIND of meat do you want to send?")
            player("Oh, don't worry about it, I'll be providing the meat myself. It's a treat for some werewolves down there, you see.")
            npc(ChatAnim.WEREWOLF_THINKING, "Hmm, I hadn't hearrrd about any packs running with the pirrrates...still, I trust you.")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Look, I apprrreciate you'rrre wanting to catch the meat yourrrself, I mean that's the sort of wolf I am too, but therrre is one thing.")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "I'll gladly give you a crate for the meat, but I'll have to inspect it beforrre you send it over. I don't want my name associated with anything less than 100% frrresh, you understand.")
            player("Oh sure, that's entirely reasonable.")
            exec { player, _ -> if (freeSlots(player) < 1 && !inInventory(player, BrainItems.CRATE_PART)) loadLabel(player, "no_space_parts") }
            exec { player, _ ->
                addItem(player, BrainItems.CRATE_PART, 6)
                setAttribute(player, BrainItems.ATTR_PARTS, true)
            }
            npc(ChatAnim.WEREWOLF_HAPPY, "Grrreat! Here's the parrrts of the crrrate. Sorrrry, but I seem to be out of nails.")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "So, can I get a hint as to what you arrre sending?")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Rrrabbits? Ducks? Sheep?")
            player("Oh, I'm sure that I'll be able to find some good meat from somewhere.")
            npc(ChatAnim.WEREWOLF_SUSPICIOUS, "Wait, you are sending it live, rrright?")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "I mean it is going to take a while to get therrre, so I'm not going to ship it unless it's at least a little alive.")
            player(ChatAnim.EXTREMELY_SHOCKED, "What?")
            player("Err, I mean, what do you mean only a little alive? Of course a good werewolf like me will be sending the food live.")
            npc(ChatAnim.WEREWOLF_HAPPY, "Ha, ha, ha! Of courrrse, of course!")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "So, what can I expect to see when I inspect this shipment of yourrrs?")
            player("Errr, you know, something...special...")
            npc(ChatAnim.WEREWOLF_SUSPICIOUS, "It's cats isn't it?")
            player(ChatAnim.ASKING, "Cats?")
            npc(ChatAnim.WEREWOLF_HAPPY, "Oh, don't worrrry, you sly dog, I'll not tell anyone.")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Tell you what, I'll get the shipping order for a crrrate of cats wrrritten up rrright now. You just provide the meat.")
            player("But...")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "No buts, frrriend, you get going. I know how trrricky those things are to grab!")
            goto("whistle")
        label("no_space_parts")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Grrreat! I have the parrrts for the crrrate forrr you when you have the space to carrrry them.")
        label("whistle_owed")
            goto("whistle")
        label("whistle")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "no_space_whistle") }
            exec { player, _ ->
                addItem(player, BrainItems.WOLF_WHISTLE)
                Q.setVb(player, Q.VB_FENK, 3)
                if (Q.vb(player, Q.VB_CRATE) == 0) Q.setVb(player, Q.VB_CRATE, 1)
            }
            npc(ChatAnim.WEREWOLF_HAPPY, "Here, when you need me to inspect the meat, give this a blow and we'll get those tasty kitties of yours shipped off lickety split!")
            exec { player, _ -> CatsCutscene(player).start() }
        label("no_space_whistle")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "You're carrying too much for me to give this to you now, but I have a whistle you can blow to call me when you have the crrrate filled.")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Come talk to me when you have some frrree space forrr it.")
        label("lost_whistle")
            player("Rufus, can I have a wolf whistle?")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "full_whistle") }
            exec { player, _ -> addItem(player, BrainItems.WOLF_WHISTLE) }
            npc(ChatAnim.WEREWOLF_HAPPY, "Surrre! Here you go.")
        label("full_whistle")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Well, I have plenty, but you seem to have no space for it. Come back when you do.")
        label("lost_parts")
            player("Rufus, can I have some crate parts?")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "full_parts") }
            exec { player, _ -> addItem(player, BrainItems.CRATE_PART, 6 - amountInInventory(player, BrainItems.CRATE_PART)) }
            npc(ChatAnim.WEREWOLF_HAPPY, "Yes, herrre are some new ones.")
        label("full_parts")
            npc(ChatAnim.WEREWOLF_NEUTRAL, "Well surrre, as soon as you have some frrree space for them.")
        label("nothing_lost")
            exec { player, npc -> runTask(player, 1) { player.dialogueInterpreter.open(npc.id, npc) } }
    }
}

/** Mi-Gor in the monastery when the player confronts him; the Barrelchest rises at the end. */
class MiGorDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, "*Wheeze!* You! I will peel you like a grape for your interference!")
        player("That's pretty big talk for someone who can't even breathe properly!")
        npc(ChatAnim.FURIOUS, "*Wheeze!* Filthy little insect! Wretched little vermin! Let us see how witty you feel after my barrel-chested bodyguard has beaten you to paste!")
        player("Hah, I don't care how muscular your bodyguard is. I'll still defeat them!")
        exec { player, _ -> BarrelchestFight.rise(player) }
        player(ChatAnim.EXTREMELY_SHOCKED, "What...what is that?")
        npc(ChatAnim.EVIL_LAUGH, "*Wheeze!* Hekhekhekhek... 'That' is my bodyguard, the Barrelchest!")
        npc("*Wheeze!* I was going to test his capabilities by letting him wipe out the monks, but I believe a little warm up is in order first.")
        exec { player, _ -> Q.setVb(player, Q.VB_WALLBREAKER, 1) }
        npc(ChatAnim.ANGRY, "*Wheeze!* Barrelchest - Order: Annihilate that ${player?.let { manOrWoman(it) } ?: "man"}!")
        exec { player, _ -> BarrelchestFight.unleash(player) }
    }
}

/** Smith on Mos Le'Harmless, when the broken anchor is used on him or his own dialogue offers the repair. */
class SmithAnchorDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("I have this anchor, can you fix it?")
        npc("Well, this is a very unusual job. This thing looks more suited to bashin' peoples heads in than securing a ship.")
        npc("Where did ye get it?")
        player("You wouldn't believe me if I told you.")
        npc("Stole it eh? Well I can sort it out for 230000 coins, if you like.")
        exec { player, _ -> if (!inInventory(player, Items.COINS_995, BrainItems.REPAIR_COST)) loadLabel(player, "poor") }
        options(
            DialogueOption("fix", "Yes please."),
            DialogueOption("no", "No")
        )
        label("poor")
            player("That's too much for me at the moment.")
        label("no")
            npc("Well I'll still be here if ye change yer mind.")
        label("fix")
            npc("Right, let's get to work.")
            exec { player, _ ->
                if (removeItem(player, Item(Items.COINS_995, BrainItems.REPAIR_COST)) && removeItem(player, Item(BrainItems.BROKEN_ANCHOR))) {
                    addItemOrDrop(player, BrainItems.ANCHOR)
                } else loadLabel(player, "poor")
            }
            npc("There ye go, good as new!")
            player("Thanks Smith!")
    }
}
