package content.quest.rockingout

import content.data.Quests
import content.quest.rockingout.RockingOut.Companion.ATTR_ARREST
import content.quest.rockingout.RockingOut.Companion.ATTR_BILL
import content.quest.rockingout.RockingOut.Companion.ATTR_BRAIN
import content.quest.rockingout.RockingOut.Companion.ATTR_CAGE
import content.quest.rockingout.RockingOut.Companion.ATTR_DISGUISES
import content.quest.rockingout.RockingOut.Companion.ATTR_DONNIE
import content.quest.rockingout.RockingOut.Companion.ATTR_DRINKS
import content.quest.rockingout.RockingOut.Companion.ATTR_FRANK
import content.quest.rockingout.RockingOut.Companion.ATTR_HARRY
import content.quest.rockingout.RockingOut.Companion.ATTR_IZZY
import content.quest.rockingout.RockingOut.Companion.ATTR_MET_SERGEANT
import content.quest.rockingout.RockingOut.Companion.ATTR_PARROT
import content.quest.rockingout.RockingOut.Companion.ATTR_TITLE
import content.quest.rockingout.RockingOut.Companion.ATTR_TRANQ
import content.quest.rockingout.RockingOut.Companion.COMPLETE
import content.quest.rockingout.RockingOut.Companion.FOLDER_BACK
import content.quest.rockingout.RockingOut.Companion.GOT_FOLDER
import content.quest.rockingout.RockingOut.Companion.HANDED_FOLDER
import content.quest.rockingout.RockingOut.Companion.REARRESTED
import content.quest.rockingout.RockingOut.Companion.SPOKEN_RALPH
import content.quest.rockingout.RockingOut.Companion.STARTED
import content.quest.rockingout.RockingOut.Companion.attr
import content.quest.rockingout.RockingOut.Companion.lad
import content.quest.rockingout.RockingOut.Companion.setAttr
import content.quest.rockingout.RockingOut.Companion.stage
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Rocking Out's talk-to dialogues. Every line is Transcript:Rocking Out's (runescape.wiki, saved under
 * archive/online/rs), word for word; the option labels are the transcript's and the RS quick guide's. Lines the
 * transcript does not have are marked "not in the transcript" where they are written.
 */

private const val RALPH = NPCs.YOUNG_RALPH_7834
private const val HARRY = NPCs.HEAVY_HANDED_HARRY_7840
private const val OFFICER = NPCs.CUSTOMS_OFFICER_7839
private const val LOCKER = NPCs.LOCKER_OFFICER_7842
private const val SERGEANT = NPCs.CUSTOMS_SERGEANT_7830
private const val BARMAN = NPCs.BARTENDER_734
private const val PARROT = NPCs.PARROT_4535
/** Ralph reads lips: the player's side is mouthed, as the transcript's blue lines. */
private fun mouthed(s: String) = "<col=0000ff>($s)</col>"

/** Bill Teach in the Green Ghost or The Other Inn: Enough's Enough, the Idol of Many Heads, the magical cage. */
class BillTeachRockingDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        options(
            DialogueOption("about", "Speak about Rocking Out.", skipPlayer = true),
            DialogueOption("else", "Something else.", skipPlayer = true)
        )
        label("else")
        exec { player, npc -> RockingOut.fallThrough(player, npc) }

        label("about")
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "start"
                s < SPOKEN_RALPH -> "hint"
                s >= COMPLETE -> if (getAttribute(player, ATTR_CAGE, 0) == 0) "cage" else "after"
                inInventory(player, RockingOut.IDOL) && attr(player, ATTR_BILL) < 3 -> "idol"
                attr(player, ATTR_BILL) == 0 -> "errand"
                attr(player, ATTR_BILL) < 3 && attr(player, ATTR_HARRY) == 0 && !inInventory(player, RockingOut.INTRO_LETTER) -> "letter"
                attr(player, ATTR_BILL) < 3 -> "hunting"
                else -> "hint"
            })
        }

        label("start")
        player("Bill, I have to ask you something about Rabid Jack.")
        npc(ChatAnim.SCARED, "Quiet there, ${lad(p)}! Don't say that sea-devil's name.")
        player("I'll say it all I like, until I get an explanation as to who he is.")
        npc("Yer a hard one alright, ${p.username}, but you'll not get that story out of me.")
        player(ChatAnim.ANNOYED, "Oh, come on! So far, I've run into his lackeys twice, and I get the feeling he'll keep coming back until I find out who he is. Can't you tell me anything?")
        npc("Aye, that I can, but 'tis not my place to tell ye.")
        player(ChatAnim.ASKING, "Who can I ask, then?")
        npc("The man that killed him – Young Ralph.")
        player("Killed him? Can't you just tell me what I want to know?")
        npc(ChatAnim.SAD, "I want te ${lad(p)}, but we all- we all swore an oath not te tell anyone about This Albatross and her Cap'n.")
        player("Great. Well, will this Young Ralph be able to tell me what I need to know?")
        npc("Aye, he will. But ye'll have te get te him first.")
        player(ChatAnim.ASKING, "And is his location a secret too?")
        npc("No, no! He's had himself locked up protective-like in the Customs and Excise prison! 'Tis the big rock off the coast of Port Sarim.")
        player("Great! So, when are visiting hours?")
        npc("Quarter-past never, 'til half-past sometime. The only way to get into prison is fer piracy, and they think ye're a good egg.")
        options(
            DialogueOption("accept", "Accept", skipPlayer = true),
            DialogueOption("decline", "Decline", skipPlayer = true),
            title = "Start the Rocking Out quest?"
        )
        label("decline")
        player("I'll think about it.") // not in the transcript: the decline of the quest-start prompt
        label("accept")
        exec { player, _ -> if (!startQuest(player, Quests.ROCKING_OUT)) loadLabel(player, "decline") }
        player("That's what they think! I have to get to the bottom of this, and if getting locked up is the only way, then so be it.")
        npc("Aye ${lad(p)}, these be strange times, and I wish ye luck. Yer best bet is te go te the Office in Rimmington and tell 'em yer a pirate.")
        player("Thanks. I'm sure, with my acting skills, I'll be able to get arrested in no time.")
        npc(ChatAnim.LAUGH, "Yer performance as a pirate is pretty criminal, I'll allow that.")
        player(ChatAnim.HAPPY, "See! It'll be a doddle.")

        label("hint")
        player(ChatAnim.ASKING, "So, can you at least hint at what is going on?")
        npc("I wish I could, but an oath is an oath. All I can say is yer better off goin' to the Rimmington Customs Office and trying te see Young Ralph there.")

        label("errand")
        player("I've been to see Young Ralph, and now I need your mark.")
        npc("Okay ${lad(p)}, but before I can give it to ye, ye'll need t' do a little errand for me.")
        player(ChatAnim.ASKING, "What?")
        npc("'Tis purely symbolic. To give ye my mark, I'll need ye to do a little task. Nothing too serious, mind.")
        player("Okay, what do you want me to do?")
        npc("Simple: there is a pirate in port called 50 Ships Mufassah. He's almost as bad a pirate as you.")
        player(ChatAnim.ANNOYED, "Well, thanks.")
        npc("He's got an idol called the Idol of Many Heads, which is pretty much the only piece of treasure he hasn't lost, buried someplace obvious or sold fer 'rum'. If you bring it back to me, I'll give you my mark.")
        player(ChatAnim.ASKING, "Is that it?")
        npc("Aye, that's all. See, nothing t' get worked up over, just a little task to satisfy tradition.")
        player("I suppose so.")
        exec { player, _ -> setAttr(player, ATTR_BILL, 1) }
        goto("letter")

        label("letter")
        npc("While yer collectin' our marks, ye'll need this.")
        exec { player, _ -> addItemOrDrop(player, RockingOut.INTRO_LETTER) }
        player(ChatAnim.ASKING, "What is it?")
        npc("'Tis a letter of introduction to Brass Hand Harry. He's a little old-fashioned and won't talk to anyone that ain't been vouched fer yet.")

        label("hunting")
        npc("How's the treasure-huntin'?")
        player(ChatAnim.SAD, "Not too good. I have not spoken to Mufassah yet.")
        npc("Well he's not too hard te pin down. I hear he's moving slowly since he busted his leg.")
        player(ChatAnim.ANNOYED, "Well, how am I supposed to find a pirate with a gimpy leg? That's a terrifying needle-haystack scenario.")
        npc(ChatAnim.ANNOYED, "He just broke it, ye lummox. He's on crutches!")
        player("Well, that will make it easier to track him down.")
        npc("Fer most people, aye.")

        label("idol")
        player(ChatAnim.HAPPY, "I know where the Idol of Many Heads is!")
        npc(ChatAnim.ASKING, "Where?")
        player(ChatAnim.HAPPY, "Right here in my hands!")
        exec { player, _ ->
            if (removeItem(player, RockingOut.IDOL)) { addItemOrDrop(player, RockingOut.BILL_MARK); setAttr(player, ATTR_BILL, 3) }
        }
        npc(ChatAnim.HAPPY, "See, nice and simple! Here is my mark, ${p.username}, and I wish ye luck with this little endeavour.")
        player("Thanks, Bill. I appreciate that.")

        label("cage")
        exec { player, _ -> addItemOrDrop(player, RockingOut.MAGIC_CAGE); setAttribute(player, ATTR_CAGE, 1) }
        npc("Here, take this. I found it up by yon black rock on the hill. I think it be magical. There was also a dead mole in there, thrashin' around like it were alive. I shook it out and it burrowed away. I never seen anything like it in all my days. I'm sure it'll be worth some money.")
        player(ChatAnim.HAPPY, "Thanks Bill!")
        npc("Arr, fer all yer runnin' around I thought it'd be a little recompense.")

        label("after")
        exec { player, _ -> if (!RockingOut.hasItem(player, RockingOut.MAGIC_CAGE) && !RockingOut.hasItem(player, RockingOut.CAGED_PARROT) && !RockingOut.hasItem(player, RockingOut.CAGED_EX_EX)) loadLabel(player, "cage") }
        player(ChatAnim.ASKING, "Now that I know what this is all about, what should I do?")
        npc("I don't know. I suppose we wait te see what he does next.")
        player("I can't accept that. He could cause some real trouble next time.")
        npc("Well, I'm sure ye'll come up with somethin'.")
    }
}

/** 50 Ships Mufassah, upstairs in Harpoon Joe's: the crew, the idol's wreck, and later Achmed's parrot. */
class MufassahDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        val crew = if (p.isMale) "crewman" else "crewwoman"
        exec { player, _ ->
            val pet = player.familiarManager.hasFamiliar() && player.familiarManager.familiar?.id == NPCs.EX_EX_PARROT_7844
            loadLabel(player, when {
                stage(player) >= COMPLETE && pet -> "walkies"
                stage(player) >= COMPLETE && getAttribute(player, RockingOut.ATTR_PARROT, 0) == 1 -> "polly"
                stage(player) >= COMPLETE && getStatLevel(player, Skills.SUMMONING) >= 71 && player.familiarManager.hasFamiliar() -> "full"
                stage(player) >= COMPLETE && getStatLevel(player, Skills.SUMMONING) >= 71 -> "parrot"
                attr(player, ATTR_BILL) >= 3 || stage(player) >= COMPLETE -> "after"
                attr(player, ATTR_BILL) == 2 -> "again"
                attr(player, ATTR_BILL) == 1 -> "sign"
                else -> "busy"
            })
        }

        label("busy")
        player(ChatAnim.ASKING, "Are you 50 Ships Mufassah?")
        npc(ChatAnim.ANNOYED, "Look, I don't have time to get mocked by some wet-behind-the-ears-")

        label("sign")
        player(ChatAnim.ASKING, "Are you 50 Ships Mufassah?")
        npc(ChatAnim.ANNOYED, "Look, I don't have time to get mocked by some wet-behind-the-ears-")
        player("I'm not here to mock you. I merely wanted to meet the man who owns the Idol of Many Heads. It's a real honour!")
        npc(ChatAnim.ASKING, "Really?")
        player("Yeah! I mean, you are him, aren't you?")
        npc(ChatAnim.HAPPY, "Yes I am!")
        player(ChatAnim.HAPPY, "Wow! I'd love to see this idol of yours.")
        npc("That's not really possible, you see, as only a member of my crew would be allowed to see it, anyway. Will you swear to join my crew, stranger?")
        options(
            DialogueOption("join", "Yes! Where do I sign up?", expression = ChatAnim.HAPPY),
            DialogueOption("nojoin", "No, thanks.")
        )
        label("nojoin")
        label("join")
        exec { player, _ -> setAttr(player, ATTR_BILL, 2) }
        npc(ChatAnim.HAPPY, "Oh, I'll take that as an oath. Welcome aboard!")
        player(ChatAnim.HAPPY, "Huzzah! Now, about that idol.")
        npc("Well, I'm afraid you can't see it unless you can hold your breath for a very long time.")
        player(ChatAnim.ASKING, "What do you mean?")
        npc("There is a reason that nobody has ever stolen that last great treasure from me. It was on a ship I accidentally scuttled in a 'rum'-and-lobster-related accident of hilarious proportions.")
        player(ChatAnim.ASKING, "What?")
        npc("Well, anyway, it's still down there off the North-east coast of Dragontooth Island, still chained to a mooring post. Anyway, down to business. First, I need you to-")
        player("Sorry, Captain, I have to go ash my hair.")
        npc(ChatAnim.SAD, "Awww.")

        label("again")
        npc("OH, so you're back then. Well, now I need you to scrub the deck of my latest acquisition.")
        player("Sorry, but I can't scrub anything for you.")
        npc(ChatAnim.ANNOYED, "What? What kind of useless excuse do you have for this?")
        player(ChatAnim.SAD, "My entire family was wiped out by a bloodthirsty pack of scrubbing brush-themed bandits. I can't even look at a scrubbing brush without having terrible flashbacks. The bristles! The bristles!")
        npc("How ignorant of me! Very well, you can work on the bilges.")
        player("I can't.")
        npc(ChatAnim.ASKING, "Why not?")
        player(ChatAnim.SAD, "My entire ADOPTED family was sucked into a bilge pump and killed.")
        npc(ChatAnim.ASKING, "What?")
        player("It's true! It was a very big, very lethal bilge pump.")
        npc(ChatAnim.THINKING, "I think I'm being taken for a ride here.")
        player("Would I lie to you?")
        npc(ChatAnim.ANNOYED, "I get the feeling you would.")

        label("after")
        npc("Oh, good! You're just in time to help swab the-")
        player("Sorry, I have a swab allergy.")
        npc(ChatAnim.ANNOYED, "Or is it a work allergy?")
        player(ChatAnim.ANNOYED, "Hey! I work hard. It's not my fault you happen to keep assigning me tasks I can't complete on medical and/or emotional grounds.")
        npc("Load the cannons!")
        player("I have cannonio-loadio-phobia.")
        npc("Repair the sails!")
        player("I faint if I see needles.")
        npc("Trim the rigging!")
        player("With my bad back?")
        npc("Man the rudder!")
        player("My doctor says I can't, after the last time.")
        npc("Arrange the mess!")
        player(ChatAnim.ANGRY, "My kitten was killed by a giant rabid mess when I was a child, you monster!")
        npc("Stand still on deck and look attentive!")
        player("I have too many things to do.")
        npc(ChatAnim.ANNOYED, "It's a pity none of them have anything to do with being part of my crew.")
        player("Hey! You asked me to join and I joined. If you had a nice, easy, well-paying job I could do.")
        npc(ChatAnim.ANGRY, "If you keep this up, I'm going to find the worst, the filthiest, most foul job on the ship I can think of. You'll rue the day you slacked off on 50-Ships Mufassah's watch, ${p.username}.")
        player("I'm sure I will. I'd best tighten my laces now to prevent excess boot-trembling.")

        label("full")
        npc("Well, if it isn't my FAVOURITE little $crew. I have a special surprise for you, but you can't have it around all those animals of yours.")
        line("You cannot take any more pets at your current summoning level and must release one to accept this item.")

        label("parrot")
        npc(ChatAnim.HAPPY, "Well, if it isn't my FAVOURITE little $crew.")
        player(ChatAnim.ASKING, "What?")
        exec { player, _ -> addItemOrDrop(player, RockingOut.EX_PARROT); setAttribute(player, ATTR_PARROT, 1) }
        npc("Here, ${p.username}, if you're going to be on the crew, you can be the parrot keeper!")
        player(ChatAnim.ANNOYED, "This parrot is dead!")
        npc("Oh no it isn't.")
        player("Look, this parrot is dead. I'm not going to get dragged into some pantomime over its being asleep, or something.")
        npc("Oh, by that I meant it had better not be dead, for your sake.")
        player(ChatAnim.ASKING, "What do you mean by that?")
        npc("Oh, nothing.")
        player(ChatAnim.ANGRY, "Tell me!")
        npc("That parrot is Achmed the Brutally Violent's favourite pet. If it were to die in the hands of someone that had refused a duty on the ship through allergies or phobias, for example, then he would be very upset.")
        player(ChatAnim.ASKING, "How upset?")
        npc("Brutally, violently upset. He already knows you're looking after his beloved little pet, so there is no chance for you to discard it. Don't try to replace it! He raised that thing from birth, so he'll know if you do.")
        player(ChatAnim.SCARED, "I think I saw it move! Good polly. Pretty bird.")
        npc("There. I think you'll agree it looks a lot perkier already.")
        player(ChatAnim.ASKING, "So, where is Achmed now?")
        npc("Oh, he'll be out of town for a while. Plenty of time for you to get acquainted with your new pet.")

        label("polly")
        exec { player, _ -> if (!listOf(RockingOut.EX_PARROT, RockingOut.CAGED_PARROT, RockingOut.CAGED_EX_EX, RockingOut.EX_EX_PARROT).any { RockingOut.hasItem(player, it) }) addItemOrDrop(player, RockingOut.EX_PARROT) }
        npc("How are you and Polly getting along?")
        player("Just fine, thanks.")

        label("walkies")
        npc(ChatAnim.SCARED, "Aaaaargh!")
        player(ChatAnim.HAPPY, "Hiya! I'm just taking polly for a walk.")
        npc(ChatAnim.SCARED, "But it's dead!")
        player("No it isn't. If it was dead, then Achmed the Brutally Violent would get 'upset', and that would never do.")
        npc(ChatAnim.SCARED, "What witchery is this?")
        player("Nothing you need to concern yourself with.")
        player("Yet.")
        npc(ChatAnim.SCARED, "Double aaaaargh!")
    }
}

/** Brass Hand Harry, upstairs in Harpoon Joe's: the broken hands, the ink pad, his mark. */
class BrassHandHarryDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ ->
            val h = attr(player, ATTR_HARRY)
            loadLabel(player, when {
                stage(player) >= COMPLETE -> "after"
                h == 0 && inInventory(player, RockingOut.INTRO_LETTER) -> "letter"
                h == 0 -> "vouch"
                h == 1 && inInventory(player, RockingOut.BRASS_HAND) -> "hand"
                h == 1 && !RockingOut.BROKEN_HANDS.any { inInventory(player, it) } && !RockingOut.HAND_PIECES.any { inInventory(player, it) } -> "spares"
                h == 2 && inInventory(player, RockingOut.HARRY_MARK) -> "mark"
                h == 2 && !inInventory(player, RockingOut.INK_PAD) && !inInventory(player, RockingOut.HARRY_MARK) -> "pad"
                else -> "after"
            })
        }

        label("vouch")
        // not in the transcript (it is incomplete here): Harry's refusal is Bill's own warning, as a message
        exec { player, _ -> sendMessage(player, "Brass Hand Harry won't talk to anyone that ain't been vouched for.") }

        label("letter")
        player("Harry, I have a letter of introduction from Bill Teach.")
        npc("Hmmm, let me see that.")
        exec { player, _ -> removeItem(player, RockingOut.INTRO_LETTER) }
        line("Harry reads the letter and then slides it into his jacket.")
        npc("Mr. Teach says you are a good pirate, ${p.username}, and a friend of Mr. Teach is a friend of mine.")
        player("I need to get your mark.")
        npc(ChatAnim.THINKING, "My mark? Then I take it that the rumour I heard about 'rum' interruption was true?")
        player("I'm not sure what you heard, but I am confident that Rabid Jack is behind it.")
        npc(ChatAnim.ANGRY, "Listen, ${p.username}: a word of advice. If you say that name around me again, I'll have you stuffed down a cannon and fired at a brick wall!")
        player(ChatAnim.SCARED, "Okay, I'm sorry!")
        npc("Well, regardless, I can't really help you, as I can't sign anything with this hand. I would normally just print my palm on a piece of paper, but Smith is behind on spares and I don't want to ruin this one. How handy are you with a hammer?")
        player(ChatAnim.ASKING, "Well, I am pretty good at Smithing. Why do you ask?")
        goto("spares")

        label("spares")
        exec { player, _ ->
            setAttr(player, ATTR_HARRY, 1)
            for (id in RockingOut.BROKEN_HANDS) addItemOrDrop(player, id)
        }
        npc("Well, I have a handful of old hands that you can cobble together into a spare. Then you can use that to make my mark. There you go. They should come apart quite easily. You will need a hammer and 2 rolls of bronze wire to put it back together again.")

        label("hand")
        player("Here is the hand, Harry.")
        npc(ChatAnim.HAPPY, "That was quick. Here is the ink pad and paper I generally use.")
        goto("pad")

        label("pad")
        exec { player, _ ->
            setAttr(player, ATTR_HARRY, 2)
            if (!inInventory(player, RockingOut.INK_PAD)) addItemOrDrop(player, RockingOut.INK_PAD)
            if (!inInventory(player, RockingOut.HARRY_PAPER)) addItemOrDrop(player, RockingOut.HARRY_PAPER)
        }

        label("mark")
        player("Here is the mark I made, Harry.")
        npc(ChatAnim.THINKING, "Hmmm. Let me take a look at that.")
        line("Harry peers at the mark.")
        exec { player, _ -> setAttr(player, ATTR_HARRY, 3) }
        npc("That'll do, ${p.username}. Young Ralph will certainly take that as my mark. I wish you well on getting it to him.")
        player("Thank you.")

        label("after")
        player(ChatAnim.ASKING, "How are things, Harry?")
        npc("Passable, ${p.username}. Although I'm still worried about the recent events.")
        player("I'm sure, once I know what is going on, I'll be able to sort things out.")
        npc("I have been asking after you, and it seems you have a reputation for doing so. I wish you luck, ${p.username}.")
        player(ChatAnim.HAPPY, "Thanks!")
    }
}

/** Captain Braindeath: A Gesture of Trust, the disguises, Special Order. */
class BraindeathRockingDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        options(
            DialogueOption("about", "Talk about Rocking Out.", skipPlayer = true),
            DialogueOption("else", "Something else.", skipPlayer = true)
        )
        label("else")
        exec { player, npc -> RockingOut.fallThrough(player, npc) }

        label("about")
        exec { player, _ ->
            val b = attr(player, ATTR_BRAIN)
            loadLabel(player, when {
                b == 0 -> "trust"
                inInventory(player, RockingOut.ORDER) -> "order"
                b >= 5 -> "paid"
                b == 4 -> "goes"
                RockingOut.DISGUISES.none { RockingOut.hasItem(player, it) } && b < 3 -> "regive"
                else -> "waiting"
            })
        }

        label("trust")
        npc("Come back fer more 'rum', eh?")
        player("No, I'm here about Rabid Jack.")
        npc(ChatAnim.SCARED, "Don't say the name!")
        player("I've come for your mark to take to Young Ralph. Will you let me have it?")
        npc("Of course, ${lad(p)}.")
        player(ChatAnim.HAPPY, "Great!")
        npc("But ye'll have te do somethin' fer me first.")
        player(ChatAnim.ANNOYED, "Oh, for crying out loud!")
        npc(ChatAnim.ANGRY, "Hey! 'Tis the law of the sea that a Cap'n can't give his mark t'someone they don't trust 100%. If it were anything else ye wanted, I might make ye go all over the world and back fer me.")
        player(ChatAnim.SAD, "I'm sorry. It's just that this is a lot of effort when all I'm trying to do is help.")
        npc("I know ye are. Well, all ye've gotta do is get the barman in the Rusty Anchor te sell my 'rum' and ye'll have my mark.")
        player("That doesn't sound too hard.")
        npc("Aye. 'Cept he said he'd rather eat a sack o' gravel than stock my stuff. But yer a clever one. Ye'll find a way te make him think there is a demand fer the stuff.")
        player("Great.")
        npc("This'll need some sneakin' and I got a big bag of disguises ye can use. I'm sure they'll come in handy on a sneaky mission like this.")
        goto("regive")

        label("regive")
        exec { player, _ ->
            if (attr(player, ATTR_BRAIN) == 0) setAttr(player, ATTR_BRAIN, 1)
            for (id in RockingOut.DISGUISES) if (!RockingOut.hasItem(player, id)) addItemOrDrop(player, id)
        }
        player("Err, sure.")

        label("waiting")
        npc("Have ye been to see the barman again?")
        player("Not just yet.")
        npc("Well, take yer time. Ye'll need te think of a cunnin' plan te get that stubborn old mule te pay up.")

        label("order")
        player(ChatAnim.HAPPY, "I managed to convince him of the demand, and he made an order for some of your 'rum'.")
        npc(ChatAnim.HAPPY, "I knew ye'd be able t' do it! Let's see his order, then.")
        player("Here it is.")
        exec { player, _ ->
            if (removeItem(player, RockingOut.ORDER)) { addItemOrDrop(player, RockingOut.BRAIN_MARK); setAttr(player, ATTR_BRAIN, 4) }
        }
        npc("And here's my mark.")
        player("Thanks. I assure you I'll do everything in my power to solve this mystery, Captain.")
        npc("Aye. If anyone can do this, I think it'll be you, ${lad(p)}.")

        label("goes")
        npc("So, how goes it, ${p.username}?")
        player("It goes well. I'm just getting to the bottom of this mystery.")
        npc(ChatAnim.SAD, "Arr, 'tis a sad tale indeed.")
        player(ChatAnim.ASKING, "Really? Which parts are the saddest?")
        npc(ChatAnim.ANNOYED, "De I look that easy te trick, ${p.username}?")
        player("Not really.")

        label("paid")
        npc("So, how goes it, ${p.username}?")
        player("It goes well. I've even collected the tiny reward the barman promised for my services.")
        npc(ChatAnim.HAPPY, "'Tis good to see ye turnin' a profit fer all yer work.")
        player("Now, if only it had been more than 20 gold.")
    }
}

/** The Rusty Anchor's barman: How About No, the drinks, the five disguises, Change of Heart, Marketing Peak. */
class RustyAnchorRockingDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        val disguise = RockingOut.DISGUISES.firstOrNull { inEquipment(p, it) }
        options(
            DialogueOption("else", "Something else.", skipPlayer = true),
            DialogueOption("rum", "Ask about 'rum'.", skipPlayer = true),
            DialogueOption("drink", "I'll have a drink... and you have one too!", skipPlayer = true,
                optionIf = { player, _ -> attr(player, ATTR_BRAIN) in 1..2 })
        )
        label("else")
        exec { player, npc -> RockingOut.fallThrough(player, npc) }

        label("rum")
        exec { player, _ ->
            val b = attr(player, ATTR_BRAIN)
            val drunk = getAttribute(player, ATTR_DRINKS, 0) >= 5
            val used = getAttribute(player, ATTR_DISGUISES, 0)
            loadLabel(player, when {
                b >= 5 -> "peak"
                b == 4 -> "reward"
                b == 3 -> "taken"
                disguise != null && (!drunk || used and (1 shl RockingOut.DISGUISES.indexOf(disguise)) != 0) -> "joking"
                disguise != null -> "d${RockingOut.DISGUISES.indexOf(disguise)}"
                used == 31 -> "heart"
                else -> "no"
            })
        }

        label("no")
        player("Okay, I'll just flat-out ask for some 'rum'. That might make him think there's a demand for it.")
        npc(ChatAnim.HAPPY, "Hello there! What can I get you today?")
        player(ChatAnim.HAPPY, "I'll have a shot of Braindeath's finest 'rum' please!")
        line("The bar goes dead silent.")
        npc(ChatAnim.ANGRY, "I'm sorry, what did you say?")
        player(ChatAnim.SCARED, "Err. I'll have a shot of Braindeath's finest 'rum', please? Although, I'd settle for you not looking at me like you're going to kill me.")
        npc(ChatAnim.ANGRY, "Did that scraggly waste of skin put you up to this?")
        player("No! I just like the stuff. Honestly!")
        npc(ChatAnim.ASKING, "You LIKE that drain-cleaner?")
        player("Well, yeah.")
        exec { player, _ -> if (attr(player, ATTR_BRAIN) == 1) setAttr(player, ATTR_BRAIN, 2) }
        npc("It takes all sorts, I suppose. Anyway, we don't sell that stuff here.")
        player(ChatAnim.ANNOYED, "That's dashed inconvenient. Could you order some in for me?")
        npc(ChatAnim.ANGRY, "At the prices that bug-eyed vulture charges? Not just for you!")
        player(ChatAnim.SAD, "Oh, alright.")
        npc("If a few other people wanted it, I'd buy some in, but not just for one person.")
        player(ChatAnim.ASKING, "How many people would need to ask?")
        npc("Five would do it.")
        player(ChatAnim.THINKING, "Oh, really...")

        label("joking")
        player("Excuse me, sir. Do you have any Braindeath 'rum' today?")
        npc(ChatAnim.LAUGH, "Are you joking? I'd have to be totally drunk to fall for that pathetic disguise!")
        player(ChatAnim.ANNOYED, "Drat!")
        npc("Nice try, though.")
        player("I suppose I should take this off before I try to trick him again. Oh, well.")

        // the five disguises, in the order of RockingOut.DISGUISES: beard, moustache and nose, monocle, curly wig, straight wig
        label("d0")
        player("Excuse me, sir. Do you have any Braindeath 'rum' today?")
        npc(ChatAnim.DRUNK, "What? Braindeath 'rum'? No, we don't. Sorry, I didn't think there was much demand.")
        player("Well, now you know better. I'll return later to see if you've stocked up.")
        exec { player, _ -> fooled(player, 0) }
        label("d1")
        player("Excuse me, dear sir. Would you be having have any Braindeath 'rum' today?")
        npc(ChatAnim.DRUNK, "What? Braindeath 'rum'? No, we don't. Sorry, I didn't think there was much demand.")
        player("Well, now you are knowing. I will be coming back later, when you might have some in.")
        exec { player, _ -> fooled(player, 1) }
        label("d2")
        player("I say, old chap. I feel like a spot of Braindeath 'rum'. Do you have any?")
        npc(ChatAnim.DRUNK, "What? Braindeath 'rum'? No, we don't. Sorry, I didn't think there was much demand.")
        player("Good show! I'll finish my constitutional and come back to see if you have some later.")
        exec { player, _ -> fooled(player, 2) }
        label("d3")
        player("'Ello, guvn'r, you got ant Braindeath 'rum'?")
        npc(ChatAnim.DRUNK, "What? Braindeath 'rum'? No, we don't. Sorry, I didn't think there was much demand.")
        player("Cor blimey, that's all sixes and sevens, and no mistake. I'll come back later to see if you've got some in, then.")
        exec { player, _ -> fooled(player, 3) }
        label("d4")
        player("G'day mate. I'm looking fer the old Braindeath 'rum'.")
        npc(ChatAnim.DRUNK, "What? Braindeath 'rum'? No, we don't. Sorry, I didn't think there was much demand.")
        player("Stone the crows! I'll have to pop in later to see if you've got any then, mate.")
        exec { player, _ -> fooled(player, 4) }

        label("all_five")
        npc(ChatAnim.DRUNK, "Oooh my head. I never realised that there was such a call for that swill.")
        player(ChatAnim.ASKING, "Is there enough demand for you to get some in?")
        npc(ChatAnim.DRUNK, "Yeah, although I'll need to see the ${if (p.isMale) "man" else "woman"} who asked me first, as I owe them an apology. Oh, I need something to wake up...")
        player("I think that's my cue to leave and get changed.")

        label("heart")
        player("Hey, there. Have you got any-")
        npc("'rum'? No, not right now, but maybe you can solve that.")
        player(ChatAnim.ASKING, "How do you mean?")
        npc("I've got a note here for Captain Braindeath, if you can find him. I want to stock that dog-dribble he sells. Who'd have thought there were so many people around here without a sense of taste or danger.")
        player("Sure, I'll take a note to him.")
        exec { player, _ -> if (!inInventory(player, RockingOut.ORDER)) addItemOrDrop(player, RockingOut.ORDER); setAttr(player, ATTR_BRAIN, 3) }
        npc("There is 20 gold in it for you, if you hurry.")
        player(ChatAnim.HAPPY, "With such fabulous wealth on offer, you won't see me for dust.")

        label("taken")
        exec { player, _ -> if (!inInventory(player, RockingOut.ORDER) && !inInventory(player, RockingOut.BRAIN_MARK)) addItemOrDrop(player, RockingOut.ORDER) }
        npc(ChatAnim.ASKING, "Have you taken that order to Braindeath yet?")

        label("reward")
        npc(ChatAnim.ASKING, "Have you taken that order to Braindeath yet?")
        player("Yes.")
        exec { player, _ -> platform.market.CoinFlow.pay(player, "quests", 20); setAttr(player, ATTR_BRAIN, 5) }
        npc(ChatAnim.HAPPY, "That's great! Here's the gold I promised you.")
        player("Err, thanks.")
        npc("Well, I'm sure that swill will be arriving soon, if you want to kill yourself with it.")
        player("That's okay.")
        npc(ChatAnim.HAPPY, "Oh no, I insist.")
        player(ChatAnim.SCARED, "Gulp!")

        label("peak")
        player(ChatAnim.ASKING, "How's things?")
        npc(ChatAnim.SAD, "Not good!")
        npc(ChatAnim.SAD, "The demand for Braindeath's drain-scouring solution has dropped completely off.")
        player("Wow! It must have been one of those marketing peaks you hear about.")
        npc(ChatAnim.ANGRY, "Whatever it is, I'm now in a 10-year contract to stock that old jackal's noxious swill.")
        npc(ChatAnim.ASKING, "You wouldn't want some, would you?")
        options(
            DialogueOption("buy", "Oh, okay.", "Oh okay."),
            DialogueOption("nobuy", "Sorry. Not right now.", "Sorry, not right now.")
        )
        label("buy")
        exec { player, _ ->
            // not in the transcript: the price (5 coins, the barman's charge for a pint here, guessed)
            if (!removeItem(player, Item(Items.COINS_995, 5))) { sendMessage(player, "You don't have enough coins."); loadLabel(player, "end") }
            else addItemOrDrop(player, Items.BRAINDEATH_RUM_7157)
        }
        npc(ChatAnim.HAPPY, "Thanks! I know it's wrong to take advantage of your crippling addiction to this dangerous substance, but I have a bar to run.")
        player("How community-minded of you.")
        label("nobuy")
        npc(ChatAnim.ANNOYED, "Pah! I should never have listened to you.")
        label("end")

        label("drink")
        exec { player, _ ->
            val n = getAttribute(player, ATTR_DRINKS, 0)
            loadLabel(player, when {
                disguise != null -> "silly"
                n >= 5 -> "tired"
                !inInventory(player, Items.COINS_995, 4) -> "poor"
                freeSlots(player) < 1 -> "full"
                else -> "drink$n"
            })
        }
        label("silly")
        line("You are wearing one of Captain Braindeath's silly disguises. Take it off and then talk to the barman.")
        label("poor")
        exec { player, _ -> sendMessage(player, "You don't have enough coins.") } // not in the transcript: a round is 4 coins (the 20 he pays back)
        label("full")
        exec { player, _ -> sendMessage(player, "You don't have enough inventory space.") }
        label("drink0")
        player("I'll have a drink... and you have one too!")
        exec { player, _ -> round(player) }
        npc(ChatAnim.HAPPY, "That's very kind of you. Cheers!")
        line("The barman helps himself to a generous serving of beer.")
        label("drink1")
        player("I'll have a drink... and you have one too!")
        exec { player, _ -> round(player) }
        npc(ChatAnim.HAPPY, "Thass very kind of you. Cheers!")
        line("The barman helps himself to a generous serving of beer.")
        label("drink2")
        player("I'll have a drink... and you have one too!")
        exec { player, _ -> round(player) }
        npc(ChatAnim.DRUNK, "Thass very kind of you. Cheersh!")
        line("The barman helps himself to a generous serving of beer.")
        label("drink3")
        player("I'll have a drink... and you have one too!")
        exec { player, _ -> round(player) }
        npc(ChatAnim.DRUNK, "Thass very *hic* kind of you. Cheersh!")
        line("The barman helps himself to a generous serving of beer.")
        label("drink4")
        player("I'll have a drink... and you have one too!")
        exec { player, _ -> round(player) }
        npc(ChatAnim.DRUNK, "Thatss verrrry *hic* kind of you. Cheersh!")
        line("The barman helps himself to a generous serving of beer.")
        label("tired")
        player("I'll have a drink... and you have one too!")
        npc(ChatAnim.DRUNK, "I can' have another. I'm a lil'...tired. Why, I alms't din' recognise you there!")
        player("Oh, okay. Well, you stay right there until you feel better.")
        npc(ChatAnim.DRUNK, "Shure. I must have a cold or something, 'cos I feel very unsteady.")
    }

    private fun round(player: core.game.node.entity.player.Player) {
        if (removeItem(player, Item(Items.COINS_995, 4))) {
            addItemOrDrop(player, Items.BEER_1917)
            setAttribute(player, ATTR_DRINKS, getAttribute(player, ATTR_DRINKS, 0) + 1)
        }
    }

    private fun fooled(player: core.game.node.entity.player.Player, i: Int) {
        val used = getAttribute(player, ATTR_DISGUISES, 0) or (1 shl i)
        setAttribute(player, ATTR_DISGUISES, used)
        if (used == 31) loadLabel(player, "all_five")
    }
}

/** Redbeard Frank on Port Sarim's dock, for One-Eyed Hector: Source?, Dubious Credibility, Seeing is Believing. */
class RedbeardRockingDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        options(
            DialogueOption("else", "Something else.", skipPlayer = true),
            DialogueOption("about", "Speak about Rocking Out.", skipPlayer = true)
        )
        label("else")
        exec { player, npc -> RockingOut.fallThrough(player, npc) }

        label("about")
        exec { player, _ ->
            val f = attr(player, ATTR_FRANK)
            loadLabel(player, when {
                f >= 3 -> "after"
                f == 2 && inInventory(player, RockingOut.RUBBING) -> "rubbing"
                f == 1 && inInventory(player, RockingOut.TRANQ_LETTER) -> "letter"
                f == 0 -> "source"
                else -> "coming"
            })
        }

        label("source")
        player("Frank, did Hector ever tell you anything about...Rabid Jack?")
        npc(ChatAnim.SCARED, "How do you know that name?")
        player("I'll take that as a yes. I need to get your mark to take to Young Ralph. Can I have it?")
        npc("Hector told me that a day would come when his mark was needed on this matter. Now he's dead, I suppose I could mark in his place.")
        player("I already told Young Ralph that Hector was dead, and he agreed to take your mark.")
        npc(ChatAnim.THINKING, "Well, that's good and all, but the thing is-")
        player(ChatAnim.ASKING, "What?")
        npc("Well, I don't really think I can just hand over my mark without more proof.")
        player(ChatAnim.ANGRY, "More proof! He ordered the attack on Harmony Monastery! Wait a second... If I get you a letter from the head of the terrorised monks, would that be enough?")
        exec { player, _ -> setAttr(player, ATTR_FRANK, 1) }
        npc("I'd have to see it myself, but I suppose so.")
        player("Okay, wait right here.")

        label("coming")
        npc("How's that letter coming?")
        player("I'll have it for you in a moment.")

        label("letter")
        player("Frank! Here's the letter.")
        exec { player, _ -> removeItem(player, RockingOut.TRANQ_LETTER); setAttr(player, ATTR_FRANK, 2) }
        npc(ChatAnim.THINKING, "This certainly makes for an interesting reading, but-")
        player(ChatAnim.ANNOYED, "I hate those buts and I cannot lie...")
        npc("This Tranquility fella says that he did not see...him...with his own eyes. I'm sorry, ${p.username}, but I need better proof than this.")
        player("Well, what sort of proof do you want? I mean, this person seems to have left very few traces. Only me, Tranquility and Captain Donnie- Wait a sec, a plan occurs to me! How about this: if I were to get you proof from one of his captains, would that work?")
        npc("If you could do that, then I'd be a firm believer.")
        player("Right, I'll be aback with proof in a moment.")
        npc(ChatAnim.ASKING, "How do you plan to get this proof?")
        player(ChatAnim.HAPPY, "I have a cunning plan involving a pirate costume, a drunken zombie and a side order of sneaky shenanigans!")
        npc(ChatAnim.LAUGH, "Sounds like fun. I'll let you be off, then!")

        label("rubbing")
        player("Will these plans do, Frank?")
        exec { player, _ ->
            if (removeItem(player, RockingOut.RUBBING)) { addItemOrDrop(player, RockingOut.FRANK_MARK); setAttr(player, ATTR_FRANK, 3) }
        }
        npc("That's the devil's mark all right! I'm sorry I held ye up in this matter, but I had to be sure! This is a bad business, ${p.username}. Here, take my mark and I wish ye luck!")
        player("Thanks. I am getting the feeling I will need it.")

        label("after")
        npc("If even half of what I heard about this scurvy knave be true, then yer in fer a world of hurts, ${p.username}.")
        player("Oh come on! I'm sure he can't measure up to some of the things I've faced.")
        npc("Oh, I wouldn't rest on yer laurels. Not fer a moment.")
        player("I'm going to need to get training.")
    }
}

/** Brother Tranquility on Mos Le'Harmless: I Must Not Tell Lies. */
class TranquilityRockingDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        options(
            DialogueOption("else", "Something else.", skipPlayer = true),
            DialogueOption("about", "Talk about the letter for Frank.", skipPlayer = true)
        )
        label("else")
        exec { player, npc -> RockingOut.fallThrough(player, npc) }
        label("about")
        exec { player, _ ->
            loadLabel(player, if (attr(player, ATTR_TRANQ) == 0 || !inInventory(player, RockingOut.TRANQ_LETTER) && attr(player, ATTR_FRANK) == 1) "lies" else "use")
        }
        label("lies")
        player("Brother Tranquility! I have a favour to ask.")
        npc("Really? Well, I'll be glad to help repay your good works.")
        player("I need you to write a letter to a friend about what happened. You see, I am going to find out who this Rabid Jack person is and they need more proof that he was behind it.")
        npc("Well, I can write you a letter, but I cannot tell a lie and say that I saw Rabid Jack, or even that he was definitely behind it.")
        player(ChatAnim.ASKING, "What?")
        npc("Well, it's the truth! Not only did I never see Rabid Jack in person, but I only heard his name briefly mentioned in connection to the whole affair. You wouldn't ask me to lie, would you ${p.username}?")
        player("No, of course not. I just hope that will be enough proof for him.")
        exec { player, _ -> addItemOrDrop(player, RockingOut.TRANQ_LETTER); setAttr(player, ATTR_TRANQ, 1) }
        npc("Here you go.")
        player("Thanks.")
        label("use")
        npc(ChatAnim.ASKING, "Was that letter any use?")
        player("I still have to deliver it. Fingers crossed!")
        npc("Saradomin guide your steps, ${p.username}.")
    }
}

/** Captain Donnie under the brewery: Plan B. */
class DonnieRockingDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ ->
            loadLabel(player, when {
                attr(player, ATTR_DONNIE) == 1 && (inInventory(player, RockingOut.PLANS) || inInventory(player, RockingOut.RUBBING)) -> "read"
                else -> "orders"
            })
        }
        label("orders")
        player("Arr, Cap'n! I'm here to review the orders.")
        exec { player, _ -> if (!RockingOut.looksPirate(player)) loadLabel(player, "landlubber") }
        npc("Yer a fresh'un, alright. Orders, did ye say?")
        player("Aye, Cap'n. Just fished me out of the ocean, so they did. Yes, I'm going to need to see the orders so I can help out and pull my weight.")
        exec { player, _ -> addItemOrDrop(player, RockingOut.PLANS); setAttribute(player, ATTR_DONNIE, 1) }
        npc(ChatAnim.HAPPY, "Arr! Ye do me cold heart proud, ${if (p.isMale) "laddie" else "lassie"}. Keep good hold on em, you hear! Them's a secret.")
        player(ChatAnim.ASKING, "Thanks Cap. But the bottom half – I can't read this.")
        npc("Aye, they did get a little damp while we were comin' ashore.")
        player("I can't take this to Frank. You didn't make a copy of these, did you?")
        npc("What? No! Not much of one, anyway.")
        player(ChatAnim.ASKING, "Not much of one?")
        npc("I might of accidentally tripped and carved them into Luke's leg.")
        player(ChatAnim.ASKING, "That will do. Wait, how do you accidentally carve several lines of text into someone's leg?")
        npc(ChatAnim.DRUNK, "'Tis a long story! See, I was drinkin' rubbin' alcohol mixed with gunpowder and cinnamon-")
        player("On that note, I leave.")
        label("landlubber")
        npc(ChatAnim.ANGRY, "The what now? Who be ye? Yer not one of my men! Away with ye!")
        player("I guess I'll have to dress a little more like a pirate.")
        label("read")
        npc(ChatAnim.ASKING, "Have ye read them plans, then?")
        player("Arr, Cap'n!")
        npc(ChatAnim.HAPPY, "Good, ${lad(p)}. Now, come join me for a quick drink.")
    }
}

/** 50% Luke, after the charcoal: A Cure for All Ills. */
class LukeRubbingDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ASKING, "Did you just-?")
        player(ChatAnim.ASKING, "What?")
        npc(ChatAnim.ANGRY, "-take a rubbing of my leg?")
        player(ChatAnim.ANGRY, "How dare you suggest such a thing!")
        npc("But you're holding some paper!")
        player("I was going to blow my nose on it. I have allergies.")
        npc(ChatAnim.ASKING, "And what about the charcoal?")
        player("It's for a skin condition.")
        npc("I never heard of any skin condition that needs charcoal to treat it!")
        player(ChatAnim.ANGRY, "Well, for your information, Mr. Smarty-peg, I happen to have a skin condition that needs charcoal to treat – one that I'm very sensitive about. It's called Hydro...endo...cardio...spatula...it is...syndrome.")
        npc(ChatAnim.ASKING, "Hydroendocardiospatulaitis syndrome?")
        player(ChatAnim.ANGRY, "Yes! So, here I was, lamenting my allergies and hoping to find someplace private to apply my charcoal, and I HAPPEN to trip over. As there was nothing to steady myself on, both my hands HAPPENED to grab your leg...in a rubbing motion. CLEARLY I should have just hurled myself to the ground rather than support myself, eh?")
        npc(ChatAnim.SAD, "Look, sorry. Okay?")
        player(ChatAnim.ANGRY, "Oh, don't you 'sorry' me! Good day to you, sir!")
    }
}

/** Cap'n Izzy No-Beard at the Agility Arena: Fallen Friend, Fond Memories. */
class IzzyRockingDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        options(
            DialogueOption("about", "Talk about Rocking Out.", skipPlayer = true),
            DialogueOption("else", "Something else.", skipPlayer = true)
        )
        label("else")
        exec { player, npc -> RockingOut.fallThrough(player, npc) }
        label("about")
        exec { player, _ ->
            val i = attr(player, ATTR_IZZY)
            loadLabel(player, when {
                i >= 2 -> "holding"
                i == 1 && inInventory(player, RockingOut.BROOCH) -> "brooch"
                i == 1 -> "going"
                else -> "friend"
            })
        }
        label("friend")
        player("Izzy. I was wondering if I could have your mark.")
        npc(ChatAnim.SCARED, "My mark? But that means-")
        player("Yes, I need to speak to Young Ralph.")
        npc(ChatAnim.ASKING, "What's happened?")
        player("I don't know what's going on, but I think Rabid Jack is behind it.")
        npc(ChatAnim.SCARED, "Don't say his name!")
        line("Izzy's parrot starts flapping and cawing loudly.")
        npc(ChatAnim.NEUTRAL, PARROT, "Awwwk! Albatross! Albatross! Awk! Lives to the sea, me hearties. Awk!")
        npc("See! Look, if ye think that...he...is back, then I can give ye my mark, but ye'll have te perform a task for me.")
        player(ChatAnim.ANNOYED, "This is very important!")
        npc("I know, which is why it'll just be something easy. Ye've been to the customs prison, right?")
        player("Yes, that's how I learned about the marks.")
        npc(ChatAnim.ASKING, "Did ye stay in the cell with no back wall?")
        player("That's how you're talking to me now.")
        exec { player, _ -> setAttr(player, ATTR_IZZY, 1) }
        npc("Well, here is yer task: my friend, Wanda the Fish, died in the prison, and they will have stored her belongin's there. If ye can bring me the brooch she wore, then ye can have my mark. There be a set of lockpicks in the mattress, which will allow ye t' escape into the prison and get to the storage area.")
        player("Okay. I'll be back as soon as I can.")
        npc(ChatAnim.NEUTRAL, PARROT, "Awk! This Albatross! Lives aplenty! Awk!")
        npc("Ye shouldn't say his name by the way; it's bad luck!")
        label("going")
        npc(ChatAnim.ASKING, "How is it going?")
        player("I still have to get the brooch back.")
        npc("I wish ye luck with it. I know it's frustratin', but I need to know ye're up to the task before I give ye my mark.")
        label("brooch")
        player("Izzy, I have the brooch.")
        exec { player, _ ->
            if (removeItem(player, RockingOut.BROOCH)) { addItemOrDrop(player, RockingOut.IZZY_MARK); setAttr(player, ATTR_IZZY, 2) }
        }
        npc(ChatAnim.SAD, "Thank ye, ${p.username}. This brooch means a lot to me. Ye can have my mark.")
        player("Not a problem. I just hope I can get to the bottom of this soon.")
        label("holding")
        player(ChatAnim.ASKING, "How are you holding up, Izzy?")
        npc(ChatAnim.SAD, "Oh, just thinking about Wanda is all. Thank ye again for getting' the brooch.")
        player("No problem. Glad to help.")
    }
}

/** The Customs Sergeant in Rimmington: A Pirate Through and Through, depositing, Small World. */
class CustomsSergeantDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        val ships = RockingOut.ships(p) // [customs, sunk, got away]
        val title = RockingOut.TITLES[getAttribute(p, ATTR_TITLE, 0).coerceIn(0, 2)]
        val mr = if (p.isMale) "Mr" else "Mrs"
        val question = core.tools.RandomFunction.random(3)       // 0 the customs ship, 1 the sunk one, 2 the one that got away
        val served = 1 + core.tools.RandomFunction.random(2)     // which pirate ship he says you served on
        exec { player, _ ->
            val s = stage(player)
            val izzyArrest = s == SPOKEN_RALPH && attr(player, ATTR_IZZY) == 1 && !inInventory(player, RockingOut.BROOCH)
            loadLabel(player, when {
                getAttribute(player, ATTR_ARREST, false) && s == HANDED_FOLDER -> if (stripped(player)) "ready" else "store_all"
                getAttribute(player, ATTR_ARREST, false) -> if (stripped(player)) "last" else "store_all"
                s == STARTED || izzyArrest -> "pirate"
                s == SPOKEN_RALPH && RockingOut.hasAllMarks(player) -> "small_world"
                s == GOT_FOLDER && inInventory(player, RockingOut.MARKS_FOLDER) -> "hand_in"
                s == GOT_FOLDER && !inInventory(player, RockingOut.EMPTY_FOLDER) -> "small_world"
                s == HANDED_FOLDER -> "hand_in_again"
                else -> "sleep"
            })
        }

        label("sleep")
        npc(ChatAnim.SLEEPING, "Zzzzzzzzzzzzzzzzzzz.")

        label("pirate")
        npc(ChatAnim.SLEEPING, "Zzzzzzzzzzzzzzzzzzz.")
        player("Excuse me.")
        npc(ChatAnim.ANNOYED, "This had better be important.")
        options(
            DialogueOption("t0", "I'm a mighty pirate."),
            DialogueOption("t1", "I'm a reaving corsair."),
            DialogueOption("t2", "I'm a plundering scallywag.")
        )
        label("t0"); exec { player, _ -> titled(player, 0) }
        label("t1"); exec { player, _ -> titled(player, 1) }
        label("t2"); exec { player, _ -> titled(player, 2) }

        label("first")
        npc(ChatAnim.ASKING, "Huh? What? Who?")
        player("...and I've come to be arrested.")
        goto("look")
        label("again")
        npc("Oh, it's you. The '$title'.")
        player(ChatAnim.HAPPY, "That's me!")
        goto("look")

        label("look")
        line("The Customs Officer looks you up and down warily.")
        exec { player, _ -> if (!RockingOut.looksPirate(player)) loadLabel(player, "not_pirate") }
        npc("Well, well, a mighty pirate, eh? You certainly look the part.")
        player(ChatAnim.HAPPY, "Well, of course!")
        npc("Okay then, $mr '$title', if you are a pirate, you'll no doubt have heard about how our forces boarded ${ships[question]}.")
        options(
            DialogueOption(if (question == 2) "arrest" else "close", "Heard about it? I was there!"),
            DialogueOption(if (question == 1) "lucky" else "close", "Is this a trick? That ship was sunk!"),
            DialogueOption(if (question == 0) "served" else "close", "That's one of your ships!")
        )

        label("not_pirate")
        npc(ChatAnim.ANNOYED, "Pull the other one-it's got bells on. You don't even look like a pirate.")
        player("Well, I am.")
        npc("Yeah, whatever.")
        player(ChatAnim.ANGRY, "I am! Arr! Shiver the mainsails! Splice the gunwalls, cap'n!")
        npc(ChatAnim.SLEEPING, "Zzzzzzzzzzzzzzzzzzz.")
        player(ChatAnim.SAD, "Awww. I'd best get dressed up like a pirate, so he believes me next time.")

        label("served")
        npc("Okay, you got me! Well, if you know that, you must have served on ${ships[served]}, right?")
        options(
            DialogueOption(if (served == 2) "arrest" else "close", "Yes, that's right, I served on her."),
            DialogueOption(if (served == 1) "arrest" else "close", "Don't try and fool me...she sank.")
        )

        label("lucky")
        npc("Lucky guess. Well, ${ships[2]} sent it down to the bottom nice and easy.")
        options(
            DialogueOption("arrest", "Not likely, I served on that fine pirate vessel."),
            DialogueOption("close", "She gave a good account against your Customs tub.")
        )

        label("close")
        npc(ChatAnim.LAUGH, "Close, but not quite! Nice disguise, but you can't talk the talk.")
        player(ChatAnim.ANNOYED, "Curses. There has to be something around here I can use to outsmart him.")

        label("arrest")
        npc(ChatAnim.AMAZED, "You ARE a pirate!")
        player(ChatAnim.HAPPY, "That's what I keep telling you!")
        npc("I'm arresting you under Article 4 of Maritime Law! It's prison for you.")
        player(ChatAnim.HAPPY, "Great!")
        npc(ChatAnim.ASKING, "What?")
        player(ChatAnim.SCARED, "Errr. Great blistering barracudas! I've been caught.")
        exec { player, _ -> setAttribute(player, ATTR_ARREST, true) }
        npc(ChatAnim.HAPPY, "There'll be a promotion in this for me! Now, put all of your belongings into that locker as evidence. I can't transport you if you have anything that might help you escape. It will all go into the bank. We can ask the bankers to list all of the items they think are stolen, ready for your trial.")

        label("store_all")
        npc(ChatAnim.ANGRY, "I said store ALL of it, prisoner.")
        player("Okay, okay, I'll store everything.")

        label("last")
        player("That's the last of it.")
        npc("Let's see how chirpy you are when Heavy-Handed Harry has had a go at you. Now, let's put you in the cage where you belong, pirate.")
        exec { player, _ -> RockingOut.imprison(player, stage(player) == STARTED) }

        label("small_world")
        npc(ChatAnim.AMAZED, "You? How did you escape?")
        player("With awesome daring and courage. Say, do you have a folder or something? I wrote out a confession and have evidence of the many, many crimes that I think your superiors will want to see.")
        exec { player, _ -> if (!inInventory(player, RockingOut.EMPTY_FOLDER)) addItemOrDrop(player, RockingOut.EMPTY_FOLDER); RockingOut.setStage(player, GOT_FOLDER) }
        npc("Err, okay. Here you are. Now, put it all in nice and neat, so we can get you back to prison where you belong.")

        label("hand_in")
        player("Here you go.")
        exec { player, _ -> if (removeItem(player, RockingOut.MARKS_FOLDER)) { RockingOut.setStage(player, HANDED_FOLDER); setAttribute(player, ATTR_ARREST, true) } }
        npc("Now, store everything you have in the locker and come back to see me.")

        label("hand_in_again")
        exec { player, _ -> setAttribute(player, ATTR_ARREST, true) }
        npc("Now, store everything you have in the locker and come back to see me.")

        label("ready")
        npc(ChatAnim.ASKING, "Are you ready to go now that you've confessed?")
        player("Sure, let's get going.")
        npc("Right, let's see if you can get out this time.")
        exec { player, _ -> RockingOut.setStage(player, REARRESTED); RockingOut.imprison(player, false) }
    }

    private fun titled(player: core.game.node.entity.player.Player, t: Int) {
        val first = !getAttribute(player, ATTR_MET_SERGEANT, false)
        setAttribute(player, ATTR_TITLE, t)
        setAttribute(player, ATTR_MET_SERGEANT, true)
        loadLabel(player, if (first) "first" else "again")
    }

    private fun stripped(player: core.game.node.entity.player.Player) =
        player.inventory.freeSlots() == player.inventory.capacity() && player.equipment.itemCount() == 0 && !player.familiarManager.hasFamiliar()
}

/** The Locker Officer in the evidence room: Wanda's effects, the player's own file. */
class LockerOfficerDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ ->
            loadLabel(player, when {
                stage(player) == REARRESTED && !inInventory(player, RockingOut.MARKS_FOLDER) -> "own_file"
                attr(player, ATTR_IZZY) == 1 && !RockingOut.hasItem(player, RockingOut.BROOCH) -> "wanda"
                else -> "nice_day"
            })
        }
        label("wanda")
        player("Hello there.")
        npc("Hi. How can I help you?")
        player("I need the personal effects of Wanda the Fish.")
        npc(ChatAnim.SAD, "Yes. A tragic case of food poisoning. Do you have the file number?")
        exec { player, _ -> if (!inInventory(player, RockingOut.WANDA_FILE)) loadLabel(player, "no_file") }
        player("Here it is.")
        exec { player, _ -> if (removeItem(player, RockingOut.WANDA_FILE)) addItemOrDrop(player, RockingOut.BROOCH) }
        npc("Everything seems to be in order. Here are all the personal effects.")
        label("no_file")
        player("Oh, I seem to have forgotten it.")
        npc("That's okay. It's got to be in the cabinets somewhere.")
        label("own_file")
        player("Can I get the file on ${p.username}, please?")
        exec { player, _ -> addItemOrDrop(player, RockingOut.MARKS_FOLDER); RockingOut.setStage(player, FOLDER_BACK) }
        npc("Sure, I hadn't got around to filing it yet. Have fun!")
        label("nice_day")
        player("Nice day, isn't it?")
        npc("I suppose so. IF you like sitting on an island in the middle of nowhere, staring at the walls.")
        player(ChatAnim.ASKING, "Do you?")
        npc(ChatAnim.SAD, "The saddest thing is – yes.")
    }
}

/**
 * Shouting through the barred window to Young Ralph: The Perfect Plan, Sworn to Silence, Retrieving the Marks, the
 * tale (the flashback is RockingOutCutscenes.TaleCutscene) and the post-quest visit.
 */
class RalphWindowDialogue(private val gull: Boolean = false) : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                gull -> "gull"
                s >= COMPLETE -> "visit"
                s == RockingOut.ARRESTED -> if (getAttribute(player, "${RockingOut.A}shouted", false)) "shout_again" else "shout"
                s == FOLDER_BACK && inInventory(player, RockingOut.MARKS_FOLDER) -> "tale"
                s == REARRESTED || s == FOLDER_BACK -> "smuggled"
                else -> "not_yet"
            })
        }
        label("shout")
        player(ChatAnim.ANGRY, "Hey, you!")
        player(ChatAnim.ANGRY, "Hey! Can't you hear me?")
        player(ChatAnim.ANGRY, "Look, are you Young Ralph? I need to talk to you.")
        npc(ChatAnim.ANGRY, HARRY, "Stop wasting your breath! He's as deaf as a post.")
        exec { player, _ -> setAttribute(player, "${RockingOut.A}shouted", true) }
        player(ChatAnim.THINKING, "Deaf? How am I supposed to make him turn around? I'll have to find some way to make him look over at me. I'm sure my natural ingenuity will help me to make something out of the things at hand.")
        label("shout_again")
        player(ChatAnim.THINKING, "I still need to find a way to attract his attention. Come on ${p.username}, time to break out the old ingenuity.")

        label("gull")
        npc(ChatAnim.SCARED, RALPH, "Aaaaaaaargh!")
        exec { player, _ -> setVarbit(player, RockingOut.VB_RALPH, 2, true) }
        line("Young Ralph turns around.")
        player(ChatAnim.HAPPY, "I love it when a plan comes together.")
        player(ChatAnim.ASKING, "Can you hear me?")
        npc(RALPH, "Mumblemumblemumble!")
        player(ChatAnim.ASKING, "What was that? I can't hear you.")
        npc(ChatAnim.ANGRY, RALPH, "I said 'No I can't! Ten years firing a cannon will do that to ye!'")
        player(ChatAnim.ASKING, "How did you hear that, then?")
        npc(RALPH, "I didn't. I read yer flappin' lips.")
        player("So long as you can understand me.")
        npc(ChatAnim.ANGRY, HARRY, "Stop shouting you two, or you're off to solitary. Both of you.")
        player("Okay, okay.")
        line("You turn and mouth your words to Ralph so the guard cannot hear. He whispers back and you have to strain to hear him.")
        npc(ChatAnim.ASKING, RALPH, "Are ye gonna tell me why yer firing seagulls near my head?")
        player(mouthed("Yes! I've been sent to find you. I have to ask you about... Rabid Jack."))
        npc(ChatAnim.ANGRY, RALPH, "You didn't say his name! Curse his hide t' the deeps and back.")
        player(mouthed("You have to help me, Ralph! I have to know who he is, and Bill Teach told me you were the only person that could help."))
        npc(ChatAnim.SAD, RALPH, "I came here to forget 'Im, and here ye are. Have you the captains' marks?")
        player(mouthed("The what?"))
        npc(RALPH, "When This Albatross was sunk right and true, the Cap'ins swore on Gentleman Mallard's compass that they'd never speak of this again, and charged me with keepin' the secret. None of them will tell ye, but they will let me tell ye if yer a pirate, right and true. They did give ye the marks, right?")
        player(mouthed("No, all they did was tell me to come see you."))
        npc(RALPH, "They likely thought I'd get soft in me old age and tell ye what happened without, but I remember the oath, and there's no way I can tell ye without the marks. Well, I'll tell ye the tale but ye'll need t' get the marks of the Cap'ins that were there that black day.")
        player(mouthed("And who were they?"))
        npc(RALPH, "Cap'n Braindeath, Izzy No-Beard, Bill Teach, Brass Hand Harry and One-Eyed Hector.")
        player(mouthed("I'm sorry, but Hector is dead."))
        npc(ChatAnim.SAD, RALPH, "'Tis a shame. Is his boatswain, Frank, still alive?")
        player(mouthed("Yes, he is."))
        npc(RALPH, "He'll do. I knew him well enough to take his mark on this matter.")
        player(mouthed("I've come such a long way. Will you not give me a hint as to who he is?"))
        npc(RALPH, "No. 'Tis a superstition amongst those that were there that even sayin' his name be an ill omen.")
        exec { player, _ -> RockingOut.setStage(player, SPOKEN_RALPH) }
        player(mouthed("Right. Well, I'll get these marks and come right back."))
        npc(ChatAnim.LAUGH, RALPH, "Aye, I see ye've got the guest suite there. Best room in the house.")

        label("not_yet")
        npc(ChatAnim.ASKING, RALPH, "Have ye the Cap'ns marks?")
        player(mouthed("Not yet."))
        npc(RALPH, "Aye, then ye'll have te wait te hear my tale.")

        label("smuggled")
        npc(ChatAnim.ASKING, RALPH, "Have ye the Cap'ns marks?")
        player(mouthed("Yes, sort of."))
        npc(ChatAnim.ASKING, RALPH, "Eh? How's that work?")
        player(mouthed("I have smuggled them onto the island, but they are up in the locker room. I'll be back with them shortly."))
        npc(ChatAnim.LAUGH, RALPH, "Arr, yer a smart one alright. I'll get meself in a tale-tellin' frame o' mind.")

        label("tale")
        npc(ChatAnim.ASKING, RALPH, "Have ye the Cap'ns marks?")
        player(mouthed("Here they are."))
        npc(RALPH, "Harken ye well, ${p.username}, for this is not a tale fer multiple tellin's. Back in the day, Rabid Jack were the captain of The Scourge. He were a black-hearted one and no mistake. He got greedy fer power and booty, and saught te take over Mos le'Harmless with his cronies. He brought his fleet te the port and laid it te siege, only te be repulsed. In his rage he renamed his ship This Albatross, sayin' that it would be a curse upon us all. Then, he and his corsairs sailed the seas, reavin' and plunderin' and burnin' anythin' they couldn't carry. The Customs Office, who we had a bit of an accord with, turned against us and hunted us down like dogs, tarrin' us all with that swine's brush. So, we did the only thing we could do.")
        player(ChatAnim.ASKING, "You did what?")
        npc(RALPH, "We hunted down that mad dog and put him down, ${p.username}. To the south of Harmony, there is a number of islands we call the Cursed Archipelago. They be filled with wicked magicks and evil spirits, and that dog had taken his fleet and made camp there without them touchin' him. He thought us too afeared to follow, and he was wrong. We caught him at anchor and...")
        exec { player, _ -> RockingOutCutscenes.TaleCutscene(player).start() }

        label("visit")
        player(mouthed("Do you want me to help you to escape?"))
        npc(RALPH, "If what yer sayin' is true, and that sea-devil is back, then this is the safest place te be.")
        player(mouthed("That does make sense. I suppose I'll come by to visit you when I can, Ralph."))
        npc(RALPH, "Aye. I'll be seein' ye, ${p.username}.")
    }
}

/** Ralph's last words after the flashback, then the disclaimer and the kittens. */
class RalphEpilogueDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        npc(ChatAnim.SAD, RALPH, "...we had te put the rest of his crew te the sword, and scuttle the ships. They fought like the lash of Jack wer on their backs, even though he was dead and gone. We never found the body, mind, and none that went divin' fer it ever came back to the surface. So, we swore to never speak of the butcher and his black deeds, for if his name were to be a curse te us, we thought it best te forget it and let it rot on the ocean floor with his cursed bones.")
        player(ChatAnim.WORRIED, "But now he's back.")
        npc(ChatAnim.SAD, RALPH, "I hope yer wrong, ${p.username}, I truly do. Now, fer better or worse, yer know the tale of Rabid Jack, Captain of This Albatross.")
        exec { player, _ -> RockingOutCutscenes.kittens(player) }
    }
}

/** Heavy-Handed Harry through the cell door: Note to Self, the stew, the door. */
class CellDoorDialogue(private val what: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, what) }

        label("shout")
        exec { player, _ ->
            loadLabel(player, when {
                !getAttribute(player, RockingOut.ATTR_IMPLEMENTS, false) -> "implements"
                !inInventory(player, RockingOut.PAPER) && !inInventory(player, RockingOut.INKY_PAPER) && !inInventory(player, RockingOut.VACUUM_PUMP) && !inInventory(player, RockingOut.PUMP_AND_GULL) && stage(player) == RockingOut.ARRESTED -> "paper"
                else -> "nothing"
            })
        }
        label("implements")
        player(ChatAnim.THINKING, "Hmm, I wonder if I can get some writing implements from the guard. At the very least I can get the items necessary to draw up some plans. Guard!")
        npc(ChatAnim.ANNOYED, HARRY, "What do you want now?")
        player("I want to write out a confession.")
        exec { player, _ ->
            setAttribute(player, RockingOut.ATTR_IMPLEMENTS, true)
            addItemOrDrop(player, RockingOut.QUILL); addItemOrDrop(player, RockingOut.INK); addItemOrDrop(player, RockingOut.PAPER)
        }
        npc(ChatAnim.LAUGH, HARRY, "Hah! Broken already? Well, we'll get you all you need. There you go. Now, write fast – it may shave some time off your sentence.")
        player("Yes, the mighty walls of this bastion are so escape-proof that I'd have no means to leave otherwise.")
        label("paper")
        player(ChatAnim.ANGRY, "Guard! I need more paper.")
        exec { player, _ -> addItemOrDrop(player, RockingOut.PAPER) }
        npc(ChatAnim.AMAZED, HARRY, "You've used that lot up confessing already? Wow! Here, keep going.")
        label("nothing")
        player(ChatAnim.ANGRY, "You'll not get anything from me!")
        npc(ChatAnim.ANNOYED, HARRY, "We're already getting a lot of unwanted noise.")

        label("open")
        player("I can't get this open.")
        npc(HARRY, "Oh dear, the hinges must be stuck. We'll get someone to look at that.")
        player(ChatAnim.ASKING, "Really?")
        npc(ChatAnim.ANGRY, HARRY, "No! Now stop rattling those bars or I'll come in there and rattle you!")

        label("cup0")
        player(ChatAnim.ANGRY, "Hey, guard! I'm hungry.")
        npc(ChatAnim.ANGRY, HARRY, "Shut your whiny yap-hole, prisoner! You're disturbing my lunch.")
        line("Harry seems irritated, but you did not get your stew. Maybe you should try again.")
        label("cup1")
        player(ChatAnim.ANGRY, "Hey, guard! Give me some of that stew.")
        npc(ChatAnim.ANGRY, HARRY, "You'll get fed when I say you get fed and not before!")
        line("Harry seems a lot angrier, but you still did not get your stew. Maybe you should try again.")
        label("cup2")
        player(ChatAnim.ANGRY, "I demand stew! Give me some food! This is cruel and unusual punishment.")
        npc(ChatAnim.ANGRY, HARRY, "You want stew? Here, have some.")
        exec { player, _ -> RockingOutListeners.stew(player) }
        line("The guard tosses a bowl of stew in your face. The fish stew soaks into the cheap fabric of your prison top, making it reek of seafood.")
        player(ChatAnim.SCARED, "Gah! That's hot!")
        npc(ChatAnim.LAUGH, HARRY, "Eat up, loudmouth. That's all you're going to get.")
        label("cup3")
        player(ChatAnim.WORRIED, "I'd better not attract the guards, or they will see how I used the shirt to lure the seagull.")

        label("confession")
        player("Here is my confession.")
        npc(ChatAnim.LAUGH, HARRY, "Hah! Toss it through the bars and I'll take a look, prisoner.")
        exec { player, _ -> removeItem(player, RockingOut.CONFESSION) }
        line("You toss the confession to Harry, who starts reading.")
        npc(ChatAnim.ANGRY, HARRY, "Mumble mumble mumble. What? You sick little monkey! I should have you flogged!")
        player(ChatAnim.LAUGH, "That's what she said!")
        npc(ChatAnim.DISGUSTED, HARRY, "Oh I feel ill. I should dump you in solitary for what you did, filth – but I don't want to touch you!")
        line("Harry screws up the confession and drops it in a slop bucket.")

        label("write")
        player(ChatAnim.ANGRY, "No, I'll not confess! I'll die first.")
        npc(HARRY, "That's what they all say.")
        player(ChatAnim.THINKING, "I suppose I should write something.")
        options(
            DialogueOption("note", "Write a note to Ralph.", skipPlayer = true),
            DialogueOption("serious", "Write a serious confession.", skipPlayer = true),
            DialogueOption("blank", "Write nothing.", skipPlayer = true)
        )
        label("note")
        exec { player, _ -> if (removeItem(player, RockingOut.PAPER)) addItemOrDrop(player, RockingOut.NOTE) }
        line("You scribble a little note onto the paper.")
        label("serious")
        exec { player, _ -> if (removeItem(player, RockingOut.PAPER)) addItemOrDrop(player, RockingOut.CONFESSION) }
        line("You scribble a confession note onto the paper.")
        label("blank")
    }
}

/** The evidence cabinets on the prison's top floor. Wanda's file is the northern cabinet of the second row from the west. */
class CabinetDialogue(private val single: String?) : DialogueLabeller() {
    companion object {
        val FILES = listOf("Ash the Loud-Mouthed Braggart", "Burglars without prejudice", "Curly the Stooge", "Dr. Verystrangelove",
            "Emu the Emo", "Fnords (10 cases of)", "Gloomy the Cheerful", "Henry the Psychotic Portrait-Painter", "Imos with Crossbows",
            "Jason the Malevolent", "Kings (Yellow-clad only)", "Larry the Stooge", "Mo the Stooge", "Q the Winged Serpent",
            "Really Small Criminals", "Vincent the Price", "X the Unknown")
    }
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                inInventory(player, RockingOut.WANDA_FILE) || inInventory(player, RockingOut.OTHER_FILE) -> "have"
                single != null -> "single"
                else -> "multi"
            })
        }
        label("have")
        player("I already have a file. I don't need another.")
        label("single")
        line("This cabinet has only one likely file. Do you take it?")
        options(
            DialogueOption(if (single == "Wanda the Fish") "wanda" else "other", "Yes. ${single ?: ""}", skipPlayer = true),
            DialogueOption("none", "No.", skipPlayer = true)
        )
        label("multi")
        line("You open the cabinet and leaf through the files. Which do you take?")
        goto("page0")
        for (page in 0..4) {
            label("page$page")
            val names = FILES.drop(page * 4).take(4)
            val opts = names.map { DialogueOption("other", it, skipPlayer = true) }.toMutableList()
            opts.add(if (page < 4) DialogueOption("page${page + 1}", "More...", skipPlayer = true) else DialogueOption("none", "None", skipPlayer = true))
            options(*opts.toTypedArray())
        }
        label("wanda")
        exec { player, _ -> addItemOrDrop(player, RockingOut.WANDA_FILE) }
        player("I think this is the right file.")
        label("other")
        exec { player, _ -> addItemOrDrop(player, RockingOut.OTHER_FILE) }
        player("I think this is the right file.")
        label("none")
    }
}
