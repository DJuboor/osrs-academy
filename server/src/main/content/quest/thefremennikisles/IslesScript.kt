package content.quest.thefremennikisles

// Generated from the OSRS wiki transcript of The Fremennik Isles (archive/online/osrs/transcripts-quests) by a
// converter: every line, option and branch is the transcript's, word for word. Do not edit by hand;
// IslesDialogues.kt decides which section plays and what each condition and action means. A section is named for
// the line its heading sits on in the transcript.

object IslesScript {
    private fun l(vararg n: N): List<N> = n.toList()

    /** Starting off / Learning about Jatizso / Talking to Maria Gunnars */
    fun L7(): List<N> = l(
        C("Before starting the quest:", l(S("Maria Gunnars", "Hello, are you [Fremennik name]?"), S("Player", "I am, but who are you?"), S("Maria Gunnars", "I am Maria Gunnars, Mord's wife."), S("Maira Gunnars", "You should speak with my husband. He has been looking for you."), A("end"))),
        C("After starting the quest:", l(S("Maria Gunnars", "I am Maria Gunnars."), S("Maria Gunnars", "You should speak with my husband."), S("Mord", "Hello, [Fremennik name]."), A("end"))),
    )

    /** Starting off / Learning about Jatizso / Talking to Mord Gunnars in Rellekka */
    fun L20(): List<N> = l(
        C("Before starting the quest:", l(S("Mord Gunnars", "Hello, are you [Fremennik name]? by any chance?"), S("Player", "Well my name is [player name], but I am known as [Fremennik name] by the Fremennik. May I ask who you are?"), S("Mord Gunnars", "Of course, I am Mord Gunnars, a humble ferryman."), S("Mord Gunnars", "I come from an island north of here called Jatizso, while my wife Maria is from Neitiznot."), S("Maria", "Hello."), S("Mord Gunnars", "The King of Jatizso has requested that I take you to him, as he has an important task for you."), Sel("Start The Fremennik Isles quest?", listOf(Opt("Yes.", l(A("(Show options below)"))), Opt("No.", l(A("end"))))))),
        C("After starting the quest:", l(S("Player", "Hello Mord."))),
        Sel("Select an Option", listOf(Opt("Tell me more about Jatizso's history.", l(S("Player", "Tell me more about Jatizso."), S("Mord Gunnars", "Well now, the history of the isles is a bloody tale. When told in its intended form it takes 9 days and 9 nights. However, I will give you the abridged version."), S("Player", "Phew!"), S("Mord Gunnars", "Four generations ago there was a mighty king who ruled wisely and was loved by all."), S("Mord Gunnars", "He had many sons, most of whom proved themselves in the usual Fremennik ways of fighting, sailing, drinking and so on."), S("Mord Gunnars", "His youngest two sons, however, were a problem. Ever since they were old enough to hit one another they had bickered and fought."), S("Maria Gunnars", "Their names were Jatizso and Neitiznot."), S("Mord Gunnars", "Hey! Who's telling this story?"), S("Mord Gunnars", "Ahem. At the time it was customary for the Kings' sons to claim a prize from his treasury when they came of age."), S("Mord Gunnars", "Each brother rallied support and strode out to confront the other on the field of battle to claim the same prize."), S("Mord Gunnars", "The brothers met on the field, limbs were bruised, bones were crushed and heads clashed."), S("Maria Gunnars", "They probably didn't notice the head-clashing bit. Too thick skulled!"), S("Mord Gunnars", "Can I finish the story without interruptions?"), S("Maria Gunnars", "Carry on dear."), S("Mord Gunnars", "Anyway, long into the night they fought, until they stood alone, facing each other."), S("Mord Gunnars", "On the second day the old king, whose patience was exhausted, strode out onto the field and demanded to know who had claimed his prize."), S("Mord Gunnars", "Jatizso looked at his father and told him yes, it was his, to which the other called out 'No! It's not'."), S("Mord Gunnars", "And so, the argument continued through to the third day, with the sounds of 'Jah! 'tis so!', 'Ne! It's not!' echoing over the field, becoming more hoarse as the darkness enveloped the brothers."), S("Maria Gunnars", "Bah! What they needed was a good clip round the ear."), S("Mord Gunnars", "At the end of the third day, when the brothers lay unable to move, let alone stand, the King stood between them in shame."), S("Mord Gunnars", "As punishment for their squabbling he banished his sons from his realm, ordering that neither should return until they had conquered lands of their own."), S("Mord Gunnars", "Jatizso set sail with a band of loyal followers, sailing into the east, while Neitiznot went west."), S("Mord Gunnars", "Jatizso ventured far into uncharted oceans, his crew dwindling as the trials of sailing and sea monsters took them."), S("Mord Gunnars", "Jatizso's ship limped through the frozen wastes, in need of repairs, fighting off pirates who thought them easy pickings."), S("Mord Gunnars", "At last a promising land was sighted, a land rich in minerals, deep fjords and sweeping mountains."), S("Mord Gunnars", "Jatizso claimed the land and named it after himself."), S("Mord Gunnars", "A mighty citadel was constructed to protect his land; then Jatizso set forth to explore his new kingdom."), S("Mord Gunnars", "Crossing a few fjords, Jatizso spied an island which remained green and fertile, even at such latitude."), S("Mord Gunnars", "With a mighty cheer Jatizso and his men marched on the island. Upon reaching the island, however, they discovered a wooden stockade."), S("Mord Gunnars", "Determined to be master of all the land, Jatizso stood in front of the gates. He looked up and demanded that those within the stockade surrendered."), S("Mord Gunnars", "Jatizso was horrified when his brother appeared on the battlements and cried 'This is my land! Go find yer own'. To which his brother replied 'No it's not!', throwing some rocks for good measure."), S("Mord Gunnars", "And so the blood feud continued."), S("Mord Gunnars", "The fighting between the towns has continued for generations with little sign of improvement."), S("Mord Gunnars", "Quite recently a massive troll army seized one of the islands to the north, while our townships' militias were busy fighting one another."), S("Mord Gunnars", "They marched down and razed Neitiznot to the ground while Neitiznot's troops laid siege to Jatizso."), S("Maria Gunnars", "The smoke damage was atrocious, I had to replace my entire wardrobe."), S("Mord Gunnars", "Yes, dear."), S("Mord Gunnars", "Anyway, a hasty sort of peace has been agreed until the trolls are dealt with."), S("Mord Gunnars", "But you can still see the bitter rivalry as guards hurl insults between the towns."), A("previous"))), Opt("Tell me more about the King of Jatizso.", l(S("Player", "Tell me more about the King of Jatizso."), S("Mord Gunnars", "Ha! Our benevolent King Gjuki Sorvott IV."), S("Mord Gunnars", "He is short-tempered, arrogant and cares little about anything except outdoing Neitiznot's Burgher."), S("Maria", "He's not at all like Burgher Burowgar."), S("Mord Gunnars", "I'm surprised King Sorvott wishes to talk to you. Don't expect much in the way of gratitude."), A("previous"))), Opt("Can you ferry me to Jatizso?", l(S("Player", "Can you ferry me to Jatizso?"), S("Mord Gunnars", "Of course."), M("Leaving Rellekka for Jatizso."))), Opt("I'm too busy to help your King.", l(S("Player", "I'm too busy to help your King."), S("Mord Gunnars", "I guess I won't be getting paid for finding you, then."), S("Player", "I may be back later."), O("Mord Gunnars", "Bye"), A("end"))))),
    )

    /** Starting off / Learning about Jatizso / Talking to Mord Gunnars in Jatizso */
    fun L95(): List<N> = l(
        S("Mord Gunnars", "Hi, [Fremennik name], you should speak with King Sorvott in the main chambers."),
        S("Mord Gunnars", "The chambers have the town's banner erected outside."),
        S("Player", "Thank you for bringing me here Mord."),
        S("Mord Gunnars", "Is there anything I can do for you?"),
        Sel("Select an option", listOf(Opt("Tell me more about Jatizso.", l(S("Player", "Tell me more about Jatizso."), S("Mord Gunnars", "Jatizso is a small Fremennik town, which is far less closed to the world than other Fremennik tribes."), S("Mord Gunnars", "We maintain trade links with many powers in the world and have moved beyond some traditions to take advantage of modern advances."), S("Mord Gunnars", "We do, however, continue to 'enlighten' our neighbours in Neitiznot. Unfortunately, some of the Islands are infested with trolls."), S("Mord Gunnars", "We should really be trying to deal with the trolls, but the King tends to get a bit preoccupied with his cousin, the Burgher of Neitiznot."), A("previous"))), Opt("I'm too busy to help your King.", l(S("Player", "I'm too busy to help your King."), S("Mord Gunnars", "I guess I won't be getting paid for finding you, then."), S("Player", "I may be back later."), O("Mord Gunnars", "Bye!"), A("end"))), Opt("Tell me more about the King of Jatizso.", l(S("Player", "Tell me more about the King of Jatizso."), S("Mord Gunnars", "Ha! Our benevolent King Gjuki Sorvott IV. He doesn't have much of an opinion about anyone, apart from his cousin Mawnis who rules the other Island. He hates him with a passion that can occasionally be quite scary."), S("Mord Gunnars", "You might be able to talk to him if you help out around Jatizso. Don't expect much in the way of gratitude though."), A("previous"))), Opt("Can you ferry me to Rellekka?", l(S("Player", "Can you ferry me to Rellekka?"), S("Mord Gunnars", "Sure."), M("Leaving Jatizso for Rellekka."))), Opt("No, I'm fine right now.", l(S("Player", "No, I'm fine right now."), A("end"))))),
    )

    /** Starting off / First meetings in Jatizso / Talking to Keepa Kettilon */
    fun L127(): List<N> = l(
        S("Keepa Kettilon", "Oh, hello stranger. If you're new to town you should speak with our ruler, King Gjuki Sorvott IV. He'll want to meet you - he always wants to have a chat with any strangers in town. They could be spies you know."),
        S("Player", "Spies?"),
        S("Keepa Kettilon", "Yes, spies from Neitiznot. They're everywhere. Apparently. That's what the King says anyway."),
        S("Player", "So what do you do here?"),
        S("Keepa Kettilon", "Me? I'm a cook. Fish dishes a speciality. I hate fish. But fish is about all we have. Except for yak. But we're not allowed to eat yak."),
        S("Player", "Why not, is yak meat bad for you?"),
        S("Keepa Kettilon", "Certainly not! Yak meat is both sweet and delicately flavoured. Yak is juicier than buffalo and elk - but never gamey. It goes wonderfully well with a glass of red wine, and it's healthy too!"),
        S("Player", "So why aren't you allowed to eat it?"),
        S("Keepa Kettilon", "King's orders. They breed and eat yaks on Neitiznot, so WE'RE not allowed to. It's unjust I tell you! I had a dream last night about a juicy fillet of yak, served on a bed of deep-fried seaweed and topped with a garnish"),
        S("Keepa Kettilon", "of crumbly yak's cheese."),
        S("Player", "That's a little sad. So do you have any cooked food I could buy?"),
        S("Keepa Kettilon", "No. It would only be fish anyway. Why would you want to eat fish?"),
        S("Player", "Well, I wouldn't mind a few shark and swordfish steaks as back-up you know."),
        S("Keepa Kettilon", "If you insist. Sorry the stock is so low, but I just can't be bothered to cook any more."),
        A("opens=Keepa Kettilon's store"),
    )

    /** Starting off / First meetings in Jatizso / Talking to Vanligga Gastfrihet */
    fun L144(): List<N> = l(
        S("Player", "Hello. What's happening in town at the moment?"),
        S("Vanligga Gastfrihet", "These dwarves have arrived from Keldagrim - the Chancellor has asked me to look after them, but they are eating all of our food and drinking all of our booze."),
        S("Player", "What are the dwarves doing here?"),
        S("Vanligga Gastfrihet", "They are organising some sort of trade agreement. I don't know what they are trading."),
        S("Player", "Thanks."),
        A("end"),
    )

    /** Starting off / First meetings in Jatizso / Talking to Brendt or Grundt */
    fun L152(): List<N> = l(
        S("Brendt", "Hmm, interesting place this. It feels a little like Kelda, except without the good bits."),
        S("Grundt", "Bored, bored, bored. These Fremenniks are taking ages."),
        S("Player", "Hey, they're doing their best. You arrived early."),
        S("Grundt", "Hey, we arrived precisely when we told your representatives. Lack of planning on your part does not constitute an emergency on my part."),
        S("Vanligga Gastfrihet", "Please, someone get these guys their ore quickly. They are eating all the good food on the island, and complaining about it!"),
        S("Player", "I'd better get a move on!"),
        A("end"),
    )

    /** Starting off / First meetings in Jatizso / Talking to the throne room guard */
    fun L161(): List<N> = l(
        S("Guard", "Welcome, [Fremennik name]."),
        A("end"),
    )

    /** Starting off / First meetings in Jatizso / Talking to Thorkel */
    fun L165(): List<N> = l(
        S("Thorkel Silkbeard", "Please introduce yourself to our ruler, His Royal Greatness King Gjuki Sorvott IV."),
        A("end"),
    )

    /** Starting off / Talking to King Sorvott IV */
    fun L169(): List<N> = l(
        S("King Sorvott IV", "Guard, who is this outlander?"),
        S("Hrafn", "Meeow? (An outlander, how unusual. Welcome.)"),
        S("Guard", "This is [Fremennik name], your majesty."),
        S("King Sorvott IV", "Is this true? You are the outlander who has been given a Fremennik name?"),
        S("Hrafn", "Miouw...meow. (You have a human Fremennik name, how unusual.)"),
        S("Player", "Indeed I am."),
        S("King Sorvott IV", "Excellent."),
        S("Player", "How may I assist your Highness?"),
        S("Hrafn", "Meouw! (Well, outlander, one requires a fish immediately.)"),
        S("King Sorvott IV", "Behave Hrafn!"),
        S("Hrafn", "Meeeiouw! Mewwww! (Behave yourself human! One shall behave as one likes.)"),
        S("King Sorvott IV", "I have a task that requires your unique-"),
        S("Hrafn", "MEEEEOOOUW!!!! (Will you stop interrupting one? For the last time one requires tuna immediately.)"),
        S("King Sorvott IV", "Not now, Hrafn."),
        S("King Sorvott IV", "Now where was I?"),
        S("Player", "You mentioned a task requiring my unique-"),
        S("King Sorvott IV", "Ah, yes."),
        S("King Sorvott IV", "Your unique position among Fremennik-"),
        S("Hrafn", "MEEEIOOOOUW! MIOOOOOEW! YOOWLLL! (For goodness' sake! One might acquire the mistaken impression that the human rules this place. I command you to feed me.)"),
        S("King Sorvott IV", "Hrafn! Oh, alright, alright, I give in."),
        S("Hrafn", "Purrr. (And about time too, insolent human-pet.)"),
        S("King Sorvott IV", "Look, could you fetch my cat some fish?"),
        S("King Sorvott IV", "Then we can finish our conversation in peace."),
        S("Player", "Yes, that's probably a good idea."),
        S("King Sorvott IV", "Thank you."),
        S("King Sorvott IV", "Hrafn will only eat raw tuna."),
        S("Player", "Will any raw tuna do?"),
        S("King Sorvott IV", "Yes, fussy though Hrafn is, he doesn't care where the tuna comes from."),
        S("King Sorvott IV", "If you don't already have any, you can catch some down by the docks, or you can buy some from my fishmonger, Flosi Dalksson."),
        A("end"),
    )

    /** Starting off / Tuna delivery / Talking to the throne room guard */
    fun L202(): List<N> = l(
        S("Guard", "Halt, in the name of King Gjuki Sorvott IV."),
        S("Guard", "Oh, its you again."),
        A("end"),
    )

    /** Starting off / Tuna delivery / Talking to Thorkel */
    fun L207(): List<N> = l(
        S("Thorkel Silkbeard", "Hello, [Fremennik name]. That cat really is a pain isn't he? Always interrupting the King."),
        S("Player", "Oh, I've met worse. Still, I'd better get him his fish, otherwise he'll never keep quiet."),
        S("Thorkel Silkbeard", "Oh, go and talk to Flosi Dalksson in his shop. He'll have some tuna if you don't have any. You could also fish it from one of the spots round here, if you prefer."),
        S("Player", "Thanks!"),
        A("end"),
    )

    /** Starting off / Tuna delivery / Giving tuna to Hrafn directly / When given cooked tuna */
    fun L215(): List<N> = l(
        S("Player", "Here you go, enjoy your fish."),
        S("Hrafn", "What is the meaning of this serf? One specifically asked for RAW tuna, not fish defiled by human fire!"),
        A("end"),
    )

    /** Starting off / Tuna delivery / Giving tuna to Hrafn directly / When given noted raw or cooked tuna */
    fun L220(): List<N> = l(
        S("Player", "Here you go. Enjoy your fish."),
        S("Hrafn", "What is the meaning of this serf? How is one supposed to eat a piece of paper?"),
        A("end"),
    )

    /** Starting off / Tuna delivery / Giving tuna to Hrafn directly / When given raw tuna */
    fun L225(): List<N> = l(
        S("Player", "Here you go. enjoy your fish!"),
        S("Hrafn", "Purrrrrrrrrr (One is satisfied with the freshness of the tuna. The humans have acted satisfactorily in this matter.)"),
        B("Hopefully Hrafn won't disturb your discussion with the King now."),
        A("end"),
    )

    /** Starting off / Tuna delivery / Talking to King Sorvott IV */
    fun L231(): List<N> = l(
        S("King Sorvott IV", "Hello again, [Fremennik name]."),
        S("King Sorvott IV", "Do you have a piece of raw tuna for Hrafn?"),
        C("If the player doesn't have the raw tuna:", l(S("Player", "Not yet, your Highness."), S("Hrafn", "Miouw! (Then get a move on human!!)"), S("King Sorvott IV", "Well, what are you waiting for?"), A("end"))),
        S("Player", "Yes, I have your pet's fish."),
        S("Hrafn", "Meow. (Hmmm, one will lower oneself to eat the fish, despite the human's insult.)"),
        S("King Sorvott IV", "Excellent."),
        B("You feed Hrafn the tuna."),
        S("Hrafn", "Purrr. (One is satisfied with the freshness of the tuna. The humans have acted satisfactorily in this matter.)"),
        S("King Sorvott IV", "Now, what was I saying?"),
        S("King Sorvott IV", "Ah, yes, so the Burgher of Neitiznot Island is an enemy of free-thinking Jatizso citizens. My informants tell me an increased number of trade ships have been seen docking at their ports. They must be preparing for something. Chancellor, fill in the details."),
        S("Thorkel Silkbeard", "Sire, Sire! The Kelda merchants have arrived, they are three days early. We're not ready!"),
        S("King Sorvott IV", "What? We cannot afford to offend the Red Axe traders. Where are they now?"),
        S("Thorkel Silkbeard", "They are in the hall, eating and drinking us out of food and beer. It's costing us a fortune."),
        S("King Sorvott IV", "Another good reason to get them their ore and get them out of town. Get all our miners on the job now!"),
        S("Thorkel Silkbeard", "I already have. They'll never get enough ore in time, the bunch of lazy no-good layabouts."),
        S("King Sorvott IV", "Bah! Those miners haven't learned their lesson."),
        S("King Sorvott IV", "It may be time for some extra incentives."),
        S("Player", "Wait a minute! I'm fairly handy with a pick axe. Maybe I can help; what do you need?"),
        S("Thorkel Silkbeard", "We need [six/seven/eight] pieces of [tin/coal/mithril] for Keldagrim's merchants."),
        S("Thorkel Silkbeard", "The entrance to our mines are to the north-east of the western gatehouse, outside the walls."),
        S("Player", "If I just happen to have the ore you need in the bank, do I need to go down to your mines?"),
        S("Thorkel Silkbeard", "If you bring us the ore, we won't ask where it came from. Don't worry we're discreet."),
        S("Player", "Hmmm, interesting. I'll get the ore then."),
        A("end"),
    )

    /** Starting off / Ore delivery / Talking to Flosi Dalksson */
    fun L262(): List<N> = l(
        S("Player", "Can you tell me where to find the nearest mines?"),
        S("Flosi Dalksson", "Err, there are some mines just outside the western gatehouse. I don't know what the rocks contain there though, you'll have to have a look."),
        S("Flosi Dalksson", "Is there anything I can help you with?"),
        Sel("Select an option", listOf(Opt("Can I have a look at your stock please?", l(S("Player", "Can I have a look at your stock please?"), A("opens=Flosi's Fishmongers"))), Opt("No, nothing just now thanks.", l(S("Player", "No, nothing just now thanks."), A("end"))))),
    )

    /** Starting off / Ore delivery / Talking to Thorkel */
    fun L274(): List<N> = l(
        S("Thorkel Silkbeard", "Do you have the ore?"),
        C("If the player doesn't have the ore:", l(S("Player", "Can you remind me of what those Dwarven traders need?"), S("Thorkel Silkbeard", "Of course. Please bring [six/seven/eight] pieces of [tin/coal/mithril] ore."), S("Player", "And the mines are..."), S("Thorkel Silkbeard", "The entrance to the mines is outside the western gatehouse, on the north side of the town."), S("Player", "Thanks."), A("end"))),
        C("If the player has the ore noted:", l(S("Player", "I have bank notes to the value of the ore here."), A("continue"))),
        C("If the player has the ore unnoted:", l(S("Player", "I have the ore here."), A("continue"))),
        S("Thorkel Silkbeard", "Excellent. This [man/woman] has gathered the [six/seven/eight] pieces of [tin/coal/mithril] ore needed by Keldagrim's merchants, sire."),
        S("King Sorvott IV", "Good, good. Please reward this [man/woman] for [his/her] efforts."),
        A("continue"),
    )

    /** Starting off / Ore delivery / Talking to King Sorvott IV */
    fun L293(): List<N> = l(
        S("King Sorvott IV", "Hello again, [Fremennik name]."),
        S("King Sorvott IV", "Do you have all the ore my Chancellor requested?"),
        C("If the player doesn't have the ore:", l(S("Player", "Not yet."), S("King Sorvott IV", "Please hurry back with [six/seven/eight] [tin/coal/mithril], Keldagrim's traders are drinking my cellars dry."), A("end"))),
        S("Player", "I have the ore here, sir."),
        S("King Sorvott IV", "This [man/woman] has gathered the remaining ore needed by Keldagrim's merchants."),
        S("Thorkel Silkbeard", "Excellent news, your majesty."),
        S("King Sorvott IV", "Please reward this [man/woman] for [his/her] efforts."),
        S("Thorkel Silkbeard", "Of course, your majesty."),
        B("Thorkel Silkbeard takes [six/seven/eight] lumps of [tin/coal/mithril]."),
        B("Thorkel Silkbeard hands you [amount] coins."),
        S("Thorkel Silkbeard", "Thank you [Fremennik name]. If only our miners were as efficient as you."),
        S("King Sorvott IV", "Right. Now let us get down to business, young [Fremennik name]. Let us hope we have no more interruptions."),
        S("Player", "Certainly, your Majesty."),
        S("King Sorvott IV", "Neitiznot's Burgher, Mawnis Burowgar, is a simpleton and a fool."),
        S("King Sorvott IV", "I have bested him before and will do so again!"),
        S("King Sorvott IV", "He is surely plotting a new plan to defeat me."),
        S("King Sorvott IV", "He's up to something, he's always up to something."),
        S("King Sorvott IV", "I will not be kept in the dark about his plans any longer. I must know what underhand tricks he'll use to undermine me. He's out to get me! Get me I say!"),
        S("Player", "Ahem, I see, sir. How may I help in this matter?"),
        S("King Sorvott IV", "Well, I have heard that some call you 'bard' in Rellekka. Your lyre-playing reputation has carried this far."),
        S("Player", "You want me to play the lyre? Well actually, I've been working on a few tunes in my spare time. I have this new song about-"),
        S("King Sorvott IV", "Silence! I do not wish to hear your wailing. All bards are charlatans and fools."),
        S("King Sorvott IV", "However, a fool is exactly what I need right now."),
        S("Player", "Oh."),
        S("Player", "It's a great tune, very catching, you'll love-"),
        S("King Sorvott IV", "Bah! Bards are all the same, they never shut up! If I need to be entertained I'll hire a mime; maybe I'll get some rest then. Now if you'll listen, I'll explain what I need you to do."),
        S("King Sorvott IV", "In the past I have sent my Spymaster to 'entertain' the Burgher, and to see what he can find out."),
        S("King Sorvott IV", "You see, the Burgher of Neitiznot and his aides like a drink when they are being entertained, and their tongues are loose when they drink."),
        S("King Sorvott IV", "However, yesterday my spy had an accident and could no longer help me in this task. However he is still stationed on Neitiznot."),
        S("Player", "So this is a covert operation into Neitiznot? You need me to infiltrate the Burgher's hall, undercover, and uncover his evil plans?"),
        S("King Sorvott IV", "Exactly, [Fremennik name]. So are you interested?"),
        S("Player", "Sounds like a task for an elite adventurer like myself. Mission accepted."),
        S("King Sorvott IV", "Excellent, [Fremennik name], you and I will get on very well."),
        S("Player", "So what is the easiest way to get to Neitiznot?"),
        S("King Sorvott IV", "I suggest you catch Mord's ferry back to Rellekka and then catch a ferry from there."),
        S("Player", "Are you sure that's the best way?"),
        S("King Sorvott IV", "You may find a way across the islands, but the bridges are almost certainly broken, and there are trolls which are a bit of a nuisance. The ferry is probably both quicker and safer."),
        S("Player", "I'll be off then"),
        S("King Sorvott IV", "Oh, there is one more thing. In order to gain an audience with the Burgher, you will need my Spymaster's, err, costume."),
        S("Player", "Costume?"),
        S("King Sorvott IV", "The costume is in my chest. Don't forget to pick up all the pieces."),
        S("King Sorvott IV", "Then travel to Neitiznot and talk to my Spymaster. He is still over there. He will fill you in with the details, and you may report to him."),
        S("King Sorvott IV", "Oh, the Spymaster is a secretive kind of guy. He will require a password. The password is 'free stuff please'."),
        S("Player", "What sort of password is that?"),
        S("King Sorvott IV", "Don't ask me, it was his idea."),
        S("Player", "Fine. What's his name?"),
        S("King Sorvott IV", "His name is Slug Hemligssen, but don't expect him to answer to it."),
        S("Player", "So how will I recognise him?"),
        S("King Sorvott IV", "Don't worry, you'll find him."),
        A("end"),
    )

    /** Starting off / Ore delivery / Talking to Brendt after delivering the ore */
    fun L348(): List<N> = l(
        S("Player", "Why are you still here?"),
        S("Brendt", "Well it seemed rude not to finish the food they gave us."),
        S("Vanligga Gastfrihet", "Feel free to leave it. Please leave."),
        S("Grundt", "I'll just finish the roast off."),
        A("end"),
    )

    /** Starting off / Ore delivery / Talking to Grundt after delivering the ore */
    fun L355(): List<N> = l(
        S("Grundt", "Ah, yes. Now that's what I call a meal."),
        S("Vanligga Gastfrihet", "That's funny, I called it fourteen meals yesterday."),
        A("end"),
    )

    /** Jestering around / Before departing from Jatizso / Talking to King Sorvott */
    fun L365(): List<N> = l(
        S("King Sorvott IV", "Have you finished the covert operation I asked you to complete?"),
        S("Player", "No, not yet."),
        S("King Sorvott IV", "Well, what are you waiting for? Hop to it!"),
        S("Player", "Yes sir!"),
        A("end"),
    )

    /** Jestering around / Before departing from Jatizso / Talking to Thorkel */
    fun L372(): List<N> = l(
        S("Thorkel Silkbeard", "Have you completed your undercover mission to Neitiznot yet?"),
        S("Player", "No, not yet."),
        S("Thorkel Silkbeard", "Then make sure you have your costume and go. There is no time to play around!"),
        A("end"),
    )

    /** Jestering around / Before departing from Jatizso / Talking to Skuli, Raum, or Hring */
    fun L378(): List<N> = l(
        C("Without the full jester outfit equipped:", l(S("Skuli Myrka/Raum Urda-Stein/Hring Hring", "You will look lovely in that outfit."))),
        C("With the full jester outfit equipped:", l(S("Skuli Myrka/Raum Urda-Stein/Hring Hring", "You look lovely in that outfit."))),
        S("Skuli Myrka/Raum Urda-Stein/Hring Hring", "Is there anything else I can help you with?"),
        Sel("Select an Option", listOf(Opt("Can I have a look at your stock, please?", l(A("Trade interface opens"))), Opt("No, nothing just now thanks.", l(S("Player", "No, nothing just now thanks."), A("end"))))),
    )

    /** Jestering around / Before departing from Jatizso / Talking to Mord Gunnars */
    fun L391(): List<N> = l(
        C("With the full jester outfit equipped:", l(S("Mord Gunnars", "What do you think you're wearing, [Fremennik name]?"), S("Player", "It's a Spymaster costume. Apparently."), S("Mord Gunnars", "Is that so? I've half a mind not to let you on the boat wearing that outfit. All those bells will scare the fish and maybe even attract pirates."), S("Player", "This outfit wasn't my idea."), S("Mord Gunnars", "Designed to subtly blend into the background, no doubt?"), S("Player", "Clearly."))),
        S("Mord Gunnars", "Is there anything I can do for you?"),
        A("above"),
    )

    /** Jestering around / Learning about Neitiznot / Talking to Maria Gunnars at Relleka */
    fun L403(): List<N> = l(
        S("Maria Gunnars", "Hello, [Fremennik name]?"),
        S("Player", "Hello."),
        S("Maria Gunnars", "I am Maria Gunnars. What can I do for you?"),
        Sel("Select an Option", listOf(Opt("Tell me about Neitiznot's geography.", l(S("Player", "Tell me about Neitiznot's geography."), S("Maria Gunnars", "Sure."), S("Mord", "Well, as I have mentioned, I am from an island called Jatizso, while my wife is from another island called Neitiznot. Neitiznot is a far less sophisticated and successful island which will not see reason with Jatizso."), S("Maria Gunnars", "Ne it iz not!"), S("Mord", "Ja it iz so!"), S("Maria Gunnars", "Ahem, anyway, the islands are in a small volcanic archipelago north of here."), S("Maria Gunnars", "Along with the main isles there are numerous small islands and a frozen northern island that was recently overrun by trolls."), S("Mord", "Jatizso is rich in minerals, and trades extensively, while Neitiznot has stolen all the decent arable land."), S("Maria Gunnars", "Only because Jatizso hogs all the wealth."), S("Mord", "Well, that wealth is needed to buy the food from Neitiznot at extortionate rates!"), S("Maria Gunnars", "Only because Jatizso hogs all the wealth!"), S("Mord", "Ok Maria, stop that!"), S("Maria Gunnars", "Ok dear!"), S("Mord", "Thank you!"), S("Maria Gunnars", "Where was I? Yup, that covers the layout of the islands."), A("previous"))), Opt("Tell me about the islands' history.", l(A("(Same as Mord Gunnars' \"Tell me more about Jatizso's history\" option)"))), Opt("Tell me about Burger Mawnis Burowgar.", l(S("Player", "Tell me about Burger Mawnis Burowgar."), S("Maria Gunnars", "Well Burgher Mawnis Burowgar is a gentle soul at heart. His kinsfolk are happy and content with their lot."), S("Mord", "'Soft' is the word we use in Jatizso."), S("Maria Gunnars", "Well a soft Burgher is better than a stupid King."), S("Maria Gunnars", "Anyway, there was a time when Burgher Burowgar was similar to King Sorvott."), S("Maria Gunnars", "Argumentative, short tempered; I am sure you know what I mean."), S("Maria Gunnars", "The change happened when the trolls came and razed Neitiznot to the ground."), S("Mord", "You mean while Neitiznot's militias were assaulting Jatizso."), S("Maria Gunnars", "Yes, well our tribes have been at war for nearly four generations now."), S("Maria Gunnars", "Anyway, the Burgher lost his wife and youngest son in the trolls' raid and has been a changed man since."), S("Mord", "May their journey to our ancestors' halls be swift."), S("Maria Gunnars", "Personally, I am much happier with the considerate Burgher we have now."), A("previous"))), Opt("Can you ferry me to Neitiznot?", l(S("Player", "Can you ferry me to Neitiznot?"), S("Maria Gunnars", "Let's set sail then."), M("Leaving Rellekka for Neitiznot."))), Opt("I just stopped to say 'hello'.", l(S("Player", "I just stopped to say hello."), S("Maria Gunnars", "Thanks, and good luck with the Burgher's tasks."), S("Player", "I may be back later."), O("Maria Gunnars", "Bye"), A("end"))))),
    )

    /** Jestering around / Learning about Neitiznot / Talking to Maria Gunnars on Neitiznot */
    fun L452(): List<N> = l(
        S("Maria Gunnars", "Hi, [Fremennik name], you should speak with Burgher Mawnis Burowgar in the main chambers. Do you have any questions?"),
        Sel("What do you want to know about?", listOf(Opt("Tell me about your husband.", l(S("Player", "Tell me about your husband."), S("Maria Gunnars", "My husband is a typical Fremennik, being both headstrong and brave."), S("Maria Gunnars", "We fell in love when we were young, but as there was a war between our isles, we were ordered to stop seeing each other by our parents."), S("Maria Gunnars", "This didn't stop Mord climbing the wailing tower, on his side of the channel between our isles, to sing to me every night."), S("Maria Gunnars", "After Mord's voice broke, his singing voice was lost, but I still listened to his terrible sonnets each and every night."), S("Maria Gunnars", "Until one night there was no singing! Then, far below me, I heard a gentle voice calling my name."), S("Maria Gunnars", "Mord had stolen his father's boat to come and fetch me from my prison"), S("Maria Gunnars", "and from that day forth we have lived in Rellekka."), A("previous"))), Opt("Tell me about Jatizso.", l(S("Player", "Tell me about Jatizso."), S("Maria Gunnars", "My husband does not speak of the inhabitants of the isle of Jatizso much."), S("Maria Gunnars", "He has little positive to say about his parents, so he chooses not to speak of them in my presence. The only thing I've noticed is that everyone on that island seems very sad..."), Sel("Who do you want to know about?", listOf(Opt("Tell me about King Sorvott IV.", l(S("Player", "Tell me about King Sorvott IV."), S("Maria Gunnars", "King Sorvott IV follows in the footsteps of a line of kings who have reigned since Jatizso himself passed away. It is rumoured that the King has no heir and is seeking a bride to bear him children. Given his"), S("Maria Gunnars", "personality I'm not surprised he hasn't found a bride yet!"), A("previous"))), Opt("What were you saying before?", l(A("initial"))))))), Opt("Tell me about Neitiznot.", l(S("Player", "Tell me about Neitiznot."), S("Maria Gunnars", "To be honest with you, I do not keep up to date with all the goings on here now that I have a home in Rellekka."), S("Maria Gunnars", "However, Neitiznot seems a happy place! The Burgher seems a wiser rule than King Sorvott, although I believe he is worried about the trolls at the moment. They seem to be a big threat."), A("previous"))), Opt("Can you ferry me to Rellekka?", l(S("Player", "Can you ferry me to Rellekka?"), S("Maria Gunnars", "Sure."), M("Leaving Neitiznot for Rellekka."))), Opt("I have nothing to ask you right now.", l(S("Player", "I have nothing to ask you right now."), S("Maria Gunnars", "Fare thee well."), A("end"))))),
    )

    /** Jestering around / First meetings in Neitiznot / Talking to an honour guard */
    fun L492(): List<N> = l(
        S("Player", "Good day!"),
        S("Honour guard", "Can't talk now, I'm on duty."),
        A("end"),
    )

    /** Jestering around / First meetings in Neitiznot / Talking to Kjedelig or Trogen */
    fun L497(): List<N> = l(
        S("Player", "Hello."),
        S("Kjedelig Uppsen/Trogen Konungarde", "Hello, outlander. Don't disturb the Burgher, he has many important duties to take care of."),
        S("Player", "Oh, I'll come back later."),
        A("end"),
    )

    /** Jestering around / First meetings in Neitiznot / Talking to Mawnis */
    fun L503(): List<N> = l(
        S("Mawnis Burowgar", "Guards! Please escort this outlander to the docks. She is not welcome in my court."),
        S("Player", "I am known as [Fremennik name] by those in Rellekka."),
        S("Mawnis Burowgar", "Do you have me confused with the King of Jatizso? Guards!"),
        S("Player", "I shall return to Rellekka. You have no need to call your guards."),
        A("end"),
    )

    /** Jestering around / First meetings in Neitiznot / Talking to Thakkrad */
    fun L510(): List<N> = l(
        C("With the full jester outfit equipped:", l(S("Thakkrad Sigmundson", "Oh, jester! Do not disturb the Burgher, he is busy with matters of import."), A("end"))),
        C("Without the full jester outfit equipped:", l(S("Thakkrad Sigmundson", "What are you doing in Neitiznot, outlander?"), S("Player", "I am no outlander, but maybe you can help me."), S("Player", "I am looking for King Sorvott IV?"), S("Thakkrad Sigmundson", "Then you should get back on a ship and sail to Jatizso then, fool. You will need to ask Maria to ferry you back to Rellekka first."), S("Player", "Thanks, Thakkrad."), A("end"))),
    )

    /** Jestering around / First meetings in Neitiznot / Talking to Fridleif */
    fun L522(): List<N> = l(
        C("With the full jester outfit equipped:", l(S("Fridleif Shieldson", "Please jester, we don't have time for entertainment right now."), A("end"))),
        C("Without the full jester outfit equipped:", l(S("Fridleif Shieldson", "Guards, what is this outlander doing in the Burgher's chambers?"), S("Honourguard", "Halt outlander!"), S("Player", "I am no outlander, but maybe you can help me."), S("Player", "I am looking for King Sorvott IV?"), S("Fridleif Shieldson", "Well you are on the wrong island. You should return to Rellekka and ask Mord to take you to Jatizso."), S("Player", "Thanks. I'll be on my way."), A("end"))),
    )

    /** Your mission, should you choose to accept it / Meeting Slug */
    fun L536(): List<N> = l(
        Sel("What do you want to say?", listOf(Opt("Hello.", l(S("Player", "Hello."), S("Slug Hemligssen", "Hello."), S("Player", "..."), S("Slug Hemligssen", "..."), S("Player", "Not very talkative are you?"), S("Slug Hemligssen", "Nope."), S("Player", "..."), S("Slug Hemligssen", "..."), S("Player", "I'll be off then."), S("Slug Hemligssen", "Yup."), A("end"))), Opt("The blue fish leap northwards at dawn.", l(S("Player", "The blue fish leap northwards at dawn.."), S("Slug Hemligssen", "Oranges are not the only fruit."), S("Player", "The cabbages bloom in the spring."), S("Slug Hemligssen", "My cows produce milk in the evening."), S("Player", "I bought an aardvark from Ardougne market."), S("Slug Hemligssen", "Yellow balloons are heavier in boxes."), S("Player", "...err...sprockets wangle burps in the forked flan."), S("Slug Hemligssen", "You have no idea what you are talking about do you?"), S("Player", "No, not really."), A("end"))), Opt("It rains frogs during the Winter in Neitiznot.", l(S("Player", "It rains frogs during the Winter in Neitiznot."), S("Slug Hemligssen", "Oranges are not the only fruit."), A("(Continues above)"))), Opt("Free stuff please.", l(S("Player", "Free stuff please."), S("Slug Hemligssen", "Ah, Operative Budgie. Welcome to the island."), S("Player", "Budgie? That's not my name, you can call me-"), S("Slug Hemligssen", "Shh!"), S("Slug Hemligssen", "No names! Names are unnecessary. Loose lives cost tongues."), S("Player", "Shouldn't that be...never mind. So Mr Hemli-"), S("Slug Hemligssen", "Shhhhhhhhhhhhhhhhhhhhhhhhhhhhhh!"), S("Player", "Sorry, no names. I forgot."), S("Slug Hemligssen", "Call me Operative Nighthawk."), S("Player", "How come you get the cool name, and I get called Budgie? Can't I be called Operative Panther? Yeah I like that, panthers are cool. Rarrrr!"), S("Slug Hemligssen", "This is not a democracy, Operative! Panther already exists and he's working on a mission in Al Kharid. It's my way or the highway."), S("Player", "Fine, whatever, I don't care anyway."), S("Slug Hemligssen", "To business. Here are the details of your operation. You will infiltrate Burgher Burowgar's hall, deep undercover as a travelling entertainer. Burgher Burowgar and his men are known to relax in the"), S("Slug Hemligssen", "presence of a jester - and a few barrels of beer. To get the information required from the court of Burgher Burowgar you must entertain him."), S("Slug Hemligssen", "While you are obeying the Burgher's instructions you should listen in on the conversations of his council and make note of what they discuss."), S("Slug Hemligssen", "When you return I shall ask you a few questions about what you have learned."), S("Player", "Very well."), S("Slug Hemligssen", "You must wear all four pieces of the jester costume without anything in your hands, as the Burgher's guards will search you thoroughly."), S("Slug Hemligssen", "Are you ready to begin?"), Sel("Select an Option", listOf(Opt("I am ready.", l(C("If not wearing the full jester outfit or holding something:", l(S("Player", "I am ready."), S("Slug Hemligssen", "Not dressed like that you're not! You'd better get the rest of your kit, or empty your hands if you have anything in them."), A("end"))), C("If wearing the full jester outfit and not holding anything:", l(S("Player", "I am ready."), S("Slug Hemligssen", "Indeed, you look very dapper in your costume."), S("Player", "Hmmm. I'm beginning to think that this spy malarkey is not as cool as I thought."), S("Slug Hemligssen", "You're ready to entertain the Burgher. Good luck with you mission, Operative Budgie. Stay alert."), S("Slug Hemligssen", "When you are done, come back and talk to me to give your report. I will make sure the King is informed."), A("end"))))), Opt("I just need to visit the bank.", l(S("Player", "I just need to visit the bank."), S("Slug Hemligssen", "Hurry back; we must know what Neitiznot's ruler is planning."), S("Player", "I shall return soon."), A("end"))))))), Opt("Colourless green ideas sleep furiously.", l(S("Player", "Colourless green ideas sleep furiously."), S("Slug Hemligssen", "Oranges are not the only fruit."), A("(Continues above)"))))),
    )

    /** Your mission, should you choose to accept it / After discussing the mission / Talking to Slug again */
    fun L604(): List<N> = l(
        S("Slug Hemligssen", "Have you infiltrated the Burgher's leisure quarters?"),
        S("Player", "Not yet. I'll do that now."),
        A("end"),
    )

    /** Your mission, should you choose to accept it / After discussing the mission / Talking to Maria Gunnars at Relleka */
    fun L609(): List<N> = l(
        S("Maria Gunnars", "I am Maria Gunnars."),
        S("Maria Gunnars", "You should speak with my husband."),
        S("Mord", "Hello, [Fremennik name]."),
        A("end"),
    )

    /** Your mission, should you choose to accept it / After discussing the mission / Talking to Kjedelig or Trogen */
    fun L615(): List<N> = l(
        S("Player", "Err, hello. I'm an unemployed jester looking for work."),
        S("Kjedelig Uppsen/Trogen Konungarde", "Ah! A fool. Excellent. The Burgher enjoys a watching a fool. Are you a fool? Ha Ha!"),
        S("Player", "That was very clever what you did there - using the double meaning for humour. I've never heard that before. Genius."),
        S("Kjedelig Uppsen/Trogen Konungarde", "So, are you a fool? HA HA HA!"),
        S("Player", "Yes, I am a fool. Are you happy now?"),
        S("Kjedelig Uppsen/Trogen Konungarde", "HA HA HA!"),
        S("Player", "*sigh* Simple things entertain simple minds."),
        S("Kjedelig Uppsen/Trogen Konungarde", "Pardon?"),
        S("Player", "Nothing. Are you going to let me perform for the Burgher?"),
        S("Kjedelig Uppsen/Trogen Konungarde", "Mmm? Oh yes of course. You'd better introduce yourself."),
        A("end"),
    )

    /** Your mission, should you choose to accept it / Performing for the Burgher / Talking to Mawnis */
    fun L629(): List<N> = l(
        S("Player", "Errr, hello. I'm an unemployed jester looking for work."),
        S("Mawnis Burowgar", "Ah! A fool. Excellent. The last entertainer I had was not up to standard."),
        S("Player", "Well, I'm as entertaining as a juggler with a bag of ferrets down his trousers."),
        S("Mawnis Burowgar", "HA HA HA! Now that's funny."),
        S("Player", "I like an easy, I mean appreciative, audience."),
        S("Player", "Shall I start?"),
        S("Mawnis Burowgar", "Mm? Oh yes of course...bag of ferrets eh? Haha!"),
        C("If the player is holding something:", l(B("You will need to empty your hands of items before performing your tricks."), A("end"))),
        C("If the player's hands are free:", l(A("The screen fades to black..."), C("First performance:", l(S("Mawnis Burowgar", "Well, new Jester! This had better be good."), S("Player", "I hope I can amuse and delight as much as your last jester."), S("Mawnis Burowgar", "If you can amuse or delight me at all, you'll be doing much better than the last one."), S("Guard", "Actually his juggling was quite funny. Shame about the accident though."), S("Mawnis Burowgar", "Bah, if he'd been a decent juggler, he could have juggled the battleaxe, flaming torches, and greased pigs we threw at him."), S("Player", "I see, a tough crowd then. I'd better get this right!"))), C("Subsequent performances:", l(S("Mawnis Burowgar", "Aha! An encore?"), S("Mawnis Burowgar", "Every good performance deserves a reprise."))), O("Player", "Let me entertain you!"), A("end"))),
    )

    /** Your mission, should you choose to accept it / Performing for the Burgher / Mawnis' instructions */
    fun L655(): List<N> = l(
        O("Mawnis Burowgar", "Talk, fool"),
        O("Mawnis Burowgar", "Dance, fool"),
        O("Mawnis Burowgar", "Juggle, fool"),
        O("Mawnis Burowgar", "Skip, fool"),
        O("Mawnis Burowgar", "Pie in your face"),
        O("Mawnis Burowgar", "Jig, you fool"),
    )

    /** Your mission, should you choose to accept it / Performing for the Burgher / Honour guard overhead during the performance */
    fun L664(): List<N> = l(
        O("Honour guard", "Och..."),
        O("Honour guard", "The jester's not bad."),
        O("Honour guard", "What was in that bottle you found?"),
        O("Honour guard", "The bottle had a paper hat in it."),
        O("Honour guard", "Go on, drop it!"),
        O("Honour guard", "I wonder what's for dinner?"),
        O("Honour guard", "Fancy a pint at the Yellow Hind later?"),
        O("Honour guard", "I have seen better jesters."),
        O("Honour guard", "Coming over for a game of cards later?"),
        O("Honour guard", "Is your helmet chafing?"),
    )

    /** Your mission, should you choose to accept it / Performing for the Burgher / Friedleif and Thakkrad's plans */
    fun L676(): List<N> = l(
        O("Fridleif Shieldson", "When do we assault the caves?"),
        O("Thakkrad Sigmundson", "I can be ready in two days."),
        O("Fridleif Shieldson", "Good, my recruits are nearly ready"),
        O("Thakkrad Sigmundson", "How many militia have you trained?"),
        O("Fridleif Shieldson", "Seventeen, so far"),
        O("Thakkrad Sigmundson", "More shields will be completed by noon."),
        O("Fridleif Shieldson", "And the armour?"),
        O("Thakkrad Sigmundson", "I will finish their armour tomorrow"),
        O("Fridleif Shieldson", "And the two bridges we need repaired?"),
        O("Thakkrad Sigmundson", "I will fix them as soon as I can."),
    )

    /** Your mission, should you choose to accept it / Performing for the Burgher / Failing or doing nothing */
    fun L688(): List<N> = l(
        O("Mawnis Burowgar", "Useless fool! Return when you routine is more polished!"),
    )

    /** Your mission, should you choose to accept it / Performing for the Burgher / After a successful performance */
    fun L691(): List<N> = l(
        S("Mawnis Burowgar", "Well, thank you, that was much better than the last jester."),
        S("Player", "Thanks."),
        A("end"),
    )

    /** Your mission, should you choose to accept it / Performing for the Burgher / Talking to Kjedelig or Trogen after the performance */
    fun L696(): List<N> = l(
        S("Player", "The fool is back."),
        S("Kjedelig Uppsen/Trogen Konungarde", "Ha, more fool you! Ha Ha Ha!"),
        S("Player", "Your wit has no end. Or beginning or middle. I'd better talk to the Burgher and see if he wants to be entertained."),
        A("end"),
    )

    /** Burgher buddy / Reporting to Slug */
    fun L703(): List<N> = l(
        S("Slug Hemligssen", "Have you obtained the information we require?"),
        Sel("Select an Option", listOf(Opt("Yes I have.", l(S("Player", "Yes I have."), S("Slug Hemligssen", "Now I will ask you some questions, but be warned I have other sources of information that will corroborate your answers."), S("Player", "I am ready to answer your questions, Operative Nighthawk."), S("Slug Hemligssen", "How soon does Thakkrad think Neitiznot's troops can be ready?"), Sel("Select an Option", listOf(Opt("They are ready now.", l()), Opt("They will be ready tomorrow.", l()), Opt("They will be ready in two days.", l(S("Player", "They will be ready in two days."), S("Slug Hemligssen", "How many militia have been trained?"), Sel("Select an Option", listOf(Opt("Sixteen militia have been trained.", l()), Opt("Seventeen militia have been trained.", l(S("Player", "Seventeen militia have been trained."), S("Slug Hemligssen", "How many bridges does Thakkrad need repairing?"), Sel("Select an Option", listOf(Opt("There are two bridges to repair.", l(S("Player", "There are two bridges to repair."), C("If all the correct options were picked:", l(S("Slug Hemligssen", "Hmmm. I believe you're telling me the truth."), S("Player", "I would not lie to you."), S("Slug Hemligssen", "Well done! I shall inform the King of your good work. I have been authorised to give you this..."), B("Slug Hemligssen hands you 2500 coins."), S("Slug Hemligssen", "Thanks to you, we know a little more about Neitiznot's plans."), S("Slug Hemligssen", "While you were deep undercover, I received instructions from 'Big Daddy'."), S("Player", "'Big Daddy'? Do you mean the K-"), S("Slug Hemligssen", "Shhhh! Yes, I mean the head operative back at home-base. He has given me permission to follow up any leads based on your intelligence."), S("Slug Hemligssen", "It would be useful to know exactly when the Neitiznot engineers intend to repair the bridges. I'd do it myself but my injury stops me."), S("Slug Hemligssen", "Curse this arm and my reckless bravery in the pursuit of intelligence!"), S("Player", "I heard you had an accident whilst juggling?"), S("Slug Hemligssen", "*ahem* Misinformation my [boy/girl]. Misinformation and misdirection."), S("Player", "Is that so?"), S("Slug Hemligssen", "Anyway, enough chit-chat."), S("Slug Hemligssen", "You should gain the trust of the Burgher."), S("Slug Hemligssen", "You must not mention our arrangement."), S("Slug Hemligssen", "Indeed, if you are offered tasks by Neitiznot's folk or Burgher, you should go along with them to avoid arousing suspicion."), S("Slug Hemligssen", "Once you know that the bridges have been repaired then return to me."), A("end"))), C("If any of the incorrect options were picked:", l(S("Slug Hemligssen", "Do not think you can lie to me. Come back when you are more inclined to give me the information I require."), A("end"))))), Opt("There are three bridges to repair.", l()), Opt("There are four bridges to repair.", l()))))), Opt("Eighteen militia have been trained.", l()))))))))), Opt("I need to make a fool of myself again.", l(S("Player", "I need to make a fool of myself again."), S("Slug Hemligssen", "You'd better go back to the Burgher and get entertaining."), S("Player", "I shall, Mr Nighthawk."), A("end"))))),
    )

    /** Burgher buddy / After relaying the information / Talking to Slug again */
    fun L758(): List<N> = l(
        S("Player", "What am I supposed to be doing again?"),
        S("Slug Hemligssen", "Operative 'Big Daddy' requests that you gain the trust of Mawnis Burowgar, and determine whether they intend to repair the bridges that link their island to home-base. Mission understood?"),
        S("Player", "Yes, I think so."),
        S("Slug Hemligssen", "Get a move on then."),
        S("Slug Hemligssen", "Oh, and stay away from me unless you need to contact me. It will begin to look suspicious."),
        S("Player", "Right. Yes. You blend right in otherwise."),
        A("end"),
    )

    /** Burgher buddy / After relaying the information / Talking to Kjedelig or Trogen */
    fun L767(): List<N> = l(
        C("With the full jester outfit equipped:", l(S("Kjedelig Uppsen/Trogen Konungarde", "The Burgher does not require entertainment at the moment, jester."))),
        C("Without the full jester outfit equipped:", l(S("Kjedelig Uppsen/Trogen Konungarde", "Ho, outlander! Please introduce yourself to the Burgher."))),
        A("end"),
    )

    /** Burgher buddy / After relaying the information / Fridleif Shieldson */
    fun L774(): List<N> = l(
        C("With the full jester outfit equipped:", l(S("Fridleif Shieldson", "Please jester, we don't have time for entertainment right now."))),
        C("Without the full jester outfit equipped:", l(S("Fridleif Shieldson/Thakkrad Sigmundson", "Ah! Are you the outlander called [Fremmenik name]?"), S("Player", "Yes I am. What can I do for you?"), S("Fridleif Shieldson/Thakkrad Sigmundson", "The Burgher would like to talk to you urgently. Please talk to him right away."))),
        A("end"),
    )

    /** Burgher buddy / After relaying the information / Talking to Maria Gunnars in Relleka */
    fun L783(): List<N> = l(
        S("Maria Gunnars", "Welcome back [Fremennik name], how was your time on Jatizso?"),
        S("Player", "Very rewarding, thank you Maria."),
        S("Maria Gunnars", "I have been asked to ferry you to Neitiznot, as Burgher Mawnis Burowgar would like to make you an offer."),
        S("Maria Gunnars", "Do you have any questions?"),
        Sel("What do you want to know about?", listOf(Opt("Tell me about your husband.", l(A("above"))), Opt("Tell me about Jatizso.", l(A("above"))), Opt("Tell me about Neitiznot.", l(A("above"))), Opt("Can you ferry me to Neitiznot?", l(A("above"))), Opt("I just stopped to say 'hello'.", l(S("Player", "I just stopped to say hello."), S("Maria Gunnars", "Thanks, and good luck with the Burgher's tasks."), S("Player", "I may be back later."), O("Maria Gunnars", "Bye"), A("end"))))),
    )

    /** Burgher buddy / After relaying the information / Talking to Maria Gunnars in Neitiznot */
    fun L804(): List<N> = l(
        S("Maria Gunnars", "Welcome to Neitiznot, [Fremennik name]; Mawnis Burowgar lives in the largest hut in the township."),
        S("Maria Gunnars", "He is expecting you, so you should not keep him waiting for too long."),
        S("Player", "Thank you for ferrying me here Maria. See you soon."),
        S("Maria Gunnars", "If you have any questions I would be happy to answer them."),
        A("above"),
    )

    /** Burgher buddy / After relaying the information / Talking to Skuli, Raum, or Hring */
    fun L811(): List<N> = l(
        S("Skuli Myrka/Raum Urda-Stein/Hring Hring", "Good luck in Neitiznot."),
        S("Skuli Myrka/Raum Urda-Stein/Hring Hring", "Is there anything else I can help you with?"),
        A("above"),
    )

    /** Burgher buddy / After relaying the information / Speaking to the throne room guard */
    fun L816(): List<N> = l(
        S("Guard", "Welcome, [Fremennik name]."),
        A("end"),
    )

    /** Burgher buddy / Talking to Mawnis Burowgar */
    fun L820(): List<N> = l(
        C("With the full jester outfit equipped:", l(C("After giving Slug the info but before being tasked with gaining the trust of Mawnis:", l(S("Mawnis Burowgar", "Go away! I'm busy right now with important matters of state."), A("end"))), C("After giving Slug the info and tasked with gaining the trust of Mawnis:", l(S("Mawnis Burowgar", "Ah, jester. I am not currently in need of jest."), B("The Burgher gives you a hard stare."), S("Mawnis Burowgar", "Right now I need a Champion, not a jester."), S("Player", "Ah yes."), S("Player", "The Burgher is both wise and perceptive."), S("Mawnis Burowgar", "Ha! Fortunately for you he also has a sense of humour."), A("end"))))),
        S("Mawnis Burowgar", "Hmmmm. Guard! Who is this outlander who has been brought before me?"),
        S("Fridleif", "Sire, this is the one who has been honoured with a Fremennik name. A rare honour indeed, for an outlander."),
        S("Mawnis Burowgar", "You jest! [He/She] doesn't look that impressive to me."),
        S("Player", "Ahem. I am indeed known as [Fremennik name] by those in Rellekka."),
        S("Player", "If I am the one you seek, then how may I assist you?"),
        S("Mawnis Burowgar", "Well, I have sought an audience with you for several days now."),
        S("Mawnis Burowgar", "I have need for a courageous and valiant individual."),
        S("Mawnis Burowgar", "One who will not flee at the sight of jest a few trolls."),
        S("Player", "Ha! It is trolls that fear me! I am Fremennik!"),
        S("Mawnis Burowgar", "Ha! Well said! However, this is no jesting matter. Although a Fremennik name goes a great way towards gaining my trust, I must ask that you prove your loyalty to me and my kinsfolk."),
        S("Fridleif", "Sire, surely that isn't necessary! Anyone who has done the Fremennik Trials can be trusted."),
        S("Mawnis Burowgar", "Trust me Fridleif, I think in this case it is necessary. Anyway, there are many tasks that need to be done. Some of them are menial, and [Fremennik name] needs to show me that [he/she] can handle these as well as the ones that"),
        S("Mawnis Burowgar", "simply require bravery. We on Neitiznot are warriors, but we are not just warriors."),
        S("Fridleif", "I apologise for speaking out of turn. The Burgher is wise as always."),
        S("Player", "I would be honoured to assist you and your tribe, Burgher Burowgar. Indeed I expected no less. This sort of thing seems to happen to me a lot."),
        S("Mawnis Burowgar", "Good."),
        S("Mawnis Burowgar", "Thakkrad, which tasks remain?"),
        S("Thakkrad Sigmundson", "There are a few building projects that could do with a strong extra hand."),
        S("Mawnis Burowgar", "Well then, [Fremennik name], are you willing to assist my engineer?"),
        S("Player", "Of course, Mawnis Burowgar."),
        S("Thakkrad Sigmundson", "The bridges to the troll islands need repairing if we are to send a party over. First of all, we will need eight lengths of rope; maybe [Fremennik name] could assist me with this."),
        C("If the player doesn't have 8 ropes in the inventory or bank:", l(S("Thakkrad Sigmundson", "It's quite simple really. Gather some yak hair and take it to the spinning wheel in the south-east of the village."), S("Thakkrad Sigmundson", "There you will be able to spin the yak hair you have gathered into strong lengths of rope."), S("Player", "Is any rope fine for this?"), S("Mawnis Burowgar", "Of course not. Neitiznot rope is the best. Real men use yak rope. You need to make the rope yourself."), S("Player", "Hmmm, the rope I've seen round here looks exactly the same as the rope I'm used to. It's exactly the same isn't it?"), S("Mawnis Burowgar", "Well yes, of course it is. We supply rope to all of the rope traders in Gielinor. Its an excellent business."), S("Mawnis Burowgar", "Anyway, once you have obtained the rope we shall speak more about the quest I have for you. So get a move on!"), A("end"))),
        C("If the player has at least 8 ropes in their bank:", l(S("Player", "Right! I'll just go to the bank and get some rope."), S("Mawnis Burowgar", "Bank? Why do you need to go to a bank? Neitiznot is the home of quality rope. The hairs of the local yak have the perfect combination of strength and hardiness required from modern rope. Yak rope is stronger and"), S("Mawnis Burowgar", "better than any other rope."), S("Player", "I thought rope was made from wool. Not yak hair."), S("Mawnis Burowgar", "Wool? Wool? What a load of old rope. Wool would make awful rope - its far too soft and it would soak up the water too easily."), S("Player", "So how come Ned from Draynor makes rope out of wool?"), S("Mawnis Burowgar", "Ned? I don't know anything about Ned. I do know we make regular trades with someone in that area. We send them rope, and we get wool in return."), S("Player", "So Ned doesn't make the rope? What a fraud! He had me fooled for so long."), S("Player", "Anyway, so that means that all rope is made by Neitiznot from yak hair."), S("Mawnis Burowgar", "Indeed."), S("Player", "So if I happen to have some rope in the bank then that would also be made from high quality Neitiznot yak hair."), S("Mawnis Burowgar", "Well, yes."), S("Player", "So I could just give you the rope I already have, rather than make more rope?"), S("Mawnis Burowgar", "I suppose so. You should really try to make some rope yourself though. Fighting the dual challenges of the yak's hooves and its smell is part of becoming a man over here."), S("Player", "I've had enough of strange 'coming of age' rituals for the time being. I'm going to go to the bank and get the rope you need."), S("Mawnis Burowgar", "Suit yourself."), A("end"))),
        C("If the player has at least 8 noted ropes in their inventory:", l(S("Player", "As it happens, I'm carrying a note for enough rope on me right now."), S("Mawnis Burowgar", "A note? How do you fix a bridge with a note? Go bring me some real rope."), A("end"))),
        C("If the player has at least 8 ropes in their inventory:", l(S("Player", "As it happens, I'm carrying enough rope on me right now."), S("Mawnis Burowgar", "That's a coincidence."), S("Player", "It is."), S("Mawnis Burowgar", "Do you normally carry all that rope around with you?"), S("Player", "Err, no. I had a feeling I'd need it."), S("Mawnis Burowgar", "Are you some kind of seer?"), S("Player", "Not exactly."), S("Mawnis Burowgar", "Hey! You're not some sort of witch are you? Maybe I have trusted you too much."), S("Player", "No, no, no! Its just a coincidence. Err, I spend my time trading rope. Yes that's right. I'm a rope trader and I just happen to have my wares on me."), S("Mawnis Burowgar", "You have come to the home of all rope to sell us...rope. What a load of old rope (ahem)."), S("Player", "You asked for it! Do you want this rope or not?"), S("Mawnis Burowgar", "Alright then. Let's have a look at his rope then."), B("You show the Burgher the rope."), C("Without free inventory space:", l(S("Thakkrad Sigmundson", "You don't have space for the Burgher's reward."), A("end"))), C("With free inventory space:", l(B("Thakkrad Sigmundson hands you 1000 coins."), A("continue"))))),
    )

    /** Rope gathering / Talking to Kjedelig or Trogen */
    fun L907(): List<N> = l(
        S("Kjedelig Uppsen/Trogen Konungarde", "Hello, [sir/ma'am]! If you need help with your tasks then you are welcome to talk to the Burgher or his advisors."),
        A("end"),
    )

    /** Rope gathering / Talking to Mawnis Burowgar */
    fun L911(): List<N> = l(
        S("Mawnis Burowgar", "Hello again. Do you have the eight pieces of rope that Thakkrad asked you for?th"),
        S("Player", "No, I still don't have them."),
        S("Mawnis Burowgar", "You can collect pieces of hair from the yaks that roam our isle, then spin it into rope."),
        S("Player", "Thank you, I shall return soon."),
        S("Mawnis Burowgar", "There is a spinning wheel in the south-east of the village."),
        A("end"),
    )

    /** Rope gathering / Talking to Fridleif or Thakkrad */
    fun L919(): List<N> = l(
        S("Fridleif Shieldson/Thakkrad Sigmundson", "Have you collected all the rope we need yet?"),
        S("Player", "No, I still don't have them."),
        S("Mawnis Burowgar", "You can collect pieces of hair from the yaks that roam our isle, then spin it into rope."),
        S("Player", "Thank you, I shall return soon."),
        S("Mawnis Burowgar", "There is a spinning wheel in the south-east of the village."),
        A("end"),
    )

    /** Rope gathering / Talking to Slug */
    fun L927(): List<N> = l(
        S("Player", "Hello, Operative Nigh-"),
        S("Slug Hemligssen", "Shhh, and stay away from me unless you need to contact me. It will begin to look suspicious."),
        S("Player", "Right. Yes. You blend right in otherwise."),
        A("end"),
    )

    /** Rope gathering / Rope delivery */
    fun L933(): List<N> = l(
        S("Mawnis Burowgar", "Hello again. Do you have the eight pieces of rope that Thakkrad asked you for?"),
        S("Player", "I have them right here!"),
        S("Thakkrad Sigmundson", "Ah, excellent quality rope. Good work, [Fremennik name]."),
        S("Mawnis Burowgar", "Thakkrad! Please reward [Fremennik name] for [his/her] efforts."),
        C("Without free inventory space:", l(S("Thakkrad Sigmundson", "You don't have space for the Burgher's reward."), A("end"))),
        C("With free inventory space:", l(B("Thakkrad Sigmundson hands you 1000 coins."), S("Thakkrad Sigmundson", "Good work, we will need that rope later. Put it somewhere safe for the time being would you?"), S("Player", "I'll do that shortly."), S("Player", "So, I've done your menial task; what is this secret quest? That's what really interests me."), S("Mawnis Burowgar", "My, you are both impertinent and impatient. I have two more tasks for you before I am willing to tell you the full details."), S("Player", "Very well, what must I do next?"), S("Mawnis Burowgar", "Thakkrad?"), S("Thakkrad Sigmundson", "I require eight arctic pine logs, which have been split in two. Arctic pines grow around the village and there is a 'Woodcutting stump' in the centre of the village you can split the logs on."), S("Player", "I see. That shouldn't be a problem."), S("Thakkrad Sigmundson", "Once you have eight pieces of rope and eight split logs I will explain how you can use them to repair the bridges that the trolls attacked a few days ago."), S("Mawnis Burowgar", "Well then, [Fremennik name], are you willing to assist my engineer?"), S("Player", "I would be happy to help your kinsfolk, Mawnis Burowgar."), S("Mawnis Burowgar", "Ah, a bit more respect. That's better."), S("Mawnis Burowgar", "I shall speak with you again once you have prepared these split logs."), A("end"))),
    )

    /** Rope gathering / Trying to repair or cross the bridges early */
    fun L958(): List<N> = l(
        M("The bridge is broken. I should speak to Thakkrad about repairing these."),
    )

    /** Bridge building / Split log delivery */
    fun L962(): List<N> = l(
        C("If speaking to Mawnis:", l(S("Mawnis Burowgar", "Hello again; do you have the eight split logs that Thakkrad asked you to make?"))),
        C("If speaking to Thakkrad:", l(S("Thakkrad Sigmundson", "Hello again, do you have the eight split logs that I asked you to make?"))),
        C("Without the items in your inventory:", l(S("Player", "No, I still don't have them."), S("Mawnis Burowgar", "You must fell eight arctic pine then split the logs in two with an axe."), S("Player", "Thank you sir, I shall return soon."), A("end"))),
        C("With the items in your inventory:", l(S("Player", "I have them right here."), S("Thakkrad Sigmundson", "My, that was fast."), S("Mawnis Burowgar", "[Fremennik name] has returned with the split logs you asked for. Please reward [him/her] for [his/her] efforts."), C("Without free inventory space:", l(S("Thakkrad Sigmundson", "You don't have space for the Burgher's reward."))), C("With free inventory space:", l(B("Thakkrad Sigmundson hands you 1500 coins."), S("Thakkrad Sigmundson", "Good work. Now that you have both the rope and split logs I shall explain how you go about repairing our bridges."), S("Mawnis Burowgar", "Once this is complete I shall explain the quest I have for you."), S("Player", "Very well, what must I do next?"), S("Mawnis Burowgar", "Thakkrad, could you explain what needs doing next?"), S("Thakkrad Sigmundson", "I would like you to repair the two bridges leading to the northern isle."), S("Thakkrad Sigmundson", "To repair each bridge you will need four pieces of rope, four split logs and a knife."), S("Player", "Very well, I shall get on with that now."), S("Fridleif Shieldson", "You may find a bridge to a small isle, rich in resources. You will not be able to repair it, as I still have to replace the main supports. Leave that bridge - we don't need it to make our raid."), S("Mawnis Burowgar", "I shall speak with you again once you have repaired the bridges."), A("end"))))),
    )

    /** Bridge building / Repairing the bridges / Talking to Fridleif Shieldson */
    fun L992(): List<N> = l(
        S("Fridleif Shieldson", "You should speak to Burgher Mawnis Burowgar about repairing our bridges."),
        A("end"),
    )

    /** Bridge building / Repairing the bridges / Talking to Thakkrad */
    fun L996(): List<N> = l(
        S("Thakkrad Sigmundson", "Do you need any help with the bridge repairs?"),
        Sel("Select an Option", listOf(Opt("How do I repair these bridges again?", l(S("Player", "How do I repair these bridges again?"), S("Thakkrad Sigmundson", "You will the need the split arctic pine logs and the coils of rope you collected earlier. You will need one for of each per bridge. You will also require a knife."), A("end"))), Opt("Where do I find these bridges?", l(S("Player", "Where do I find these bridges?"), S("Thakkrad Sigmundson", "If you leave the west gate you will find a couple of bridges that lead to a thin strip of island north of this one. Both bridges that need to be repaired lead northwards from this island; one to the west and"), S("Thakkrad Sigmundson", "another near the centre. There is another bridge to the East, but you don't need to worry about that one."))), Opt("No, thanks.", l(S("Player", "No, thanks."), A("end"))))),
    )

    /** Bridge building / Repairing the bridges / Talking to Mawnis */
    fun L1011(): List<N> = l(
        S("Mawnis Burowgar", "Ho there! have you repaired both bridges for my engineer?"),
        S("Player", "Not yet."),
        S("Mawnis Burowgar", "Do you need any help?"),
        Sel("Select an Option", listOf(Opt("How do I repair these bridges again?", l(S("Player", "How do I repair these bridges again?"), S("Mawnis Burowgar", "Thakkrad? Can you fill in the details?"), A("above"))), Opt("Where do I find these bridges?", l(S("Player", "Where do I find these bridges?"), S("Mawnis Burowgar", "Thakkrad? Can you fill in the details?"), A("above"))), Opt("No, thanks.", l(A("above"))))),
    )

    /** Bridge building / Repairing the bridges / Trying to fix a bridge without the requirements */
    fun L1027(): List<N> = l(
        M("You need a Construction level of 20 to repair the bridge."),
        M("You will need a knife to repair the bridge."),
        M("You need four split logs to repair the bridge."),
        M("You need four lengths of rope to repair the bridge."),
    )

    /** Bridge building / Repairing the bridges / Trying to repair a fixed bridge */
    fun L1033(): List<N> = l(
        M("I have already repaired this bridge; I can cross it."),
    )

    /** Bridge building / Repairing the bridges / Trying to cross bridge to runite rock */
    fun L1036(): List<N> = l(
        M("Thakkrad will repair this bridge after you have completed all of Burgher Mawnis Burowgar's tasks."),
    )

    /** Bridge building / Talking to Mawnis after repairing both bridges */
    fun L1039(): List<N> = l(
        S("Mawnis Burowgar", "Ho there! have you repaired both bridges for my engineer?"),
        S("Player", "I have carried out your orders, Sir."),
        S("Mawnis Burowgar", "Excellent. We are one step closer to putting my plan into action."),
        S("Mawnis Burowgar", "Now that the bridges are repaired I feel I can tell you of our plans."),
        S("Mawnis Burowgar", "First, I shall have my engineer reward you for you efforts."),
        S("Mawnis Burowgar", "[Fremennik name] has repaired both bridges. Please reward [him/her] for [his/her] efforts, Thakkrad."),
        S("Player", "That is most generous of you, Sir."),
        S("Thakkrad Sigmundson", "We are a generous folk, over here on Neitiznot."),
        C("Without free inventory space:", l(S("Thakkrad Sigmundson", "You don't have space for the Burgher's reward."), A("end"))),
        C("With free inventory space:", l(B("Thakkrad Sigmundson hands you 1500 coins."), S("Thakkrad Sigmundson", "Good work! Now that you have repaired our bridges I can make the final preparations for our assault on the troll caves."), S("Player", "Troll caves!"), S("Mawnis Burowgar", "Long ago, the ancestors of this isle fought heroically against the troll menace upon these isles."), S("Mawnis Burowgar", "But, for the last few generations, we have been preoccupied with fighting our neighbours on Jatizso."), S("Mawnis Burowgar", "In our complacency, the trolls have grown in number and strength and have become increasingly brazen in their raids, attacking our kinsfolk, stealing and destroying our belongings. Now the time has come for"), S("Mawnis Burowgar", "us to drive the trolls from this isle. We must defeat their leader, the foul Troll King."), S("Mawnis Burowgar", "Although I am confident we will be victorious, I am a cautious man."), S("Mawnis Burowgar", "We have suffered for many generations and the blood of our ancestors grows weak."), S("Mawnis Burowgar", "But now, in this time of prosperity, Fridleif has recruited the bravest Fremennik warriors from far and wide to win back our honour."), S("Mawnis Burowgar", "Now that you have proven your loyalty, I offer you the honour of leading my forces into battle."), S("Mawnis Burowgar", "What say you, [Fremennik name]?"), S("Player", "I am honoured, Burowgar."), S("Player", "I gratefully accept your offer to lead the charge against your foes."), S("Mawnis Burowgar", "Excellent! Once Fridleif's militia arrive and are fully equipped we shall head north into the troll caves."), S("Thakkrad Sigmundson", "Glory to the Fremenniks."), S("Honourguard", "Death to the trolls."), S("Mawnis Burowgar", "I have one last concern. I suspect that King Sorvott may have some idea that we intend to make this raid."), S("Player", "I'm afraid that may be true sire."), S("Mawnis Burowgar", "If he and his men were willing to aid us in this task then that would not be a problem, however I suspect that Sorvott will see our actions and misinterpret them. He may well attempt to prevent us. I need to know the"), S("Mawnis Burowgar", "extent of his knowledge so that I may plan. [Fremennik name], I suspect that you may be able to help us here. I find underhand methods distasteful, however I ask you to go to Jatizso and find the King's plans by whatever means"), S("Mawnis Burowgar", "you are familiar with."), S("Player", "I can do this sire."), S("Mawnis Burowgar", "Do you need anything from me to help you?"), S("Player", "Err, no. I believe I already have all the...contacts I need."), S("Mawnis Burowgar", "Excellent. Then make your way with haste."), A("end"))),
    )

    /** Bridge building / After learning about Mawnis' plans / Talking to Mawnis again */
    fun L1081(): List<N> = l(
        S("Mawnis Burowgar", "My militia are still gathering in Rellekka. Have you found out anything about Jatizso's plans yet?"),
        S("Player", "Not yet sir, but I shall return soon."),
        A("end"),
    )

    /** Bridge building / After learning about Mawnis' plans / Talking to Thakkrad */
    fun L1086(): List<N> = l(
        S("Thakkrad Sigmundson", "Have you found out about Jatizso's plans yet, [Fremennik name]?"),
        S("Player", "Thanks Thakkrad, i'm on my way there now."),
        A("end"),
    )

    /** Bridge building / After learning about Mawnis' plans / Talking to Fridleif */
    fun L1091(): List<N> = l(
        S("Fridleif Shieldson", "Our militia are still preparing themselves for our raid against the trolls."),
        S("Fridleif Shieldson", "Have you found out about Jatizso's plans yet?"),
        S("Player", "Not yet, but I am on my way there now."),
        A("end"),
    )

    /** Bridge building / After learning about Mawnis' plans / Trying to enter the western or middle troll caves */
    fun L1097(): List<N> = l(
        M("Entering these caves without the support of the Burgher's guards would be suicide."),
    )

    /** Bridge building / After learning about Mawnis' plans / Trying to enter the eastern troll caves */
    fun L1100(): List<N> = l(
        B("Entering these caves without support from the Neitiznot militia would be suicide. I should speak with Mawnis Burowgar in Neitiznot."),
    )

    /** Bridge building / After learning about Mawnis' plans / Talking to Maria Gunnars in Neitiznot */
    fun L1103(): List<N> = l(
        S("Maria Gunnars", "Hello again, [Fremennik name], I hear you are to be appointed as the Burgher's Champion?"),
        S("Player", "He said something about leading his forces into battle, but I didn't hear the Burgher use the word 'champion'."),
        S("Maria Gunnars", "Well you see, Mawnis Burowgar is a superstitious man. He lost a Champion, several years back. It was really embarrassing..."),
        S("Maria Gunnars", "The Champion strapped so much armour to himself that he fell straight through the jetty on arrival here and didn't even meet the Burgher."),
        S("Maria Gunnars", "So you see, Mawnis won't use the term 'Champion' often, as he believes it brings bad luck."),
        S("Maria Gunnars", "If you have any questions I would be happy to answer them."),
        A("above"),
    )

    /** Bridge building / After learning about Mawnis' plans / Talking to Maria Gunnars in Relleka */
    fun L1112(): List<N> = l(
        S("Maria Gunnars", "Welcome back [Fremennik name]. How was your time on Neitiznot?"),
        S("Player", "Very rewarding, thank you Maria."),
        S("Maria Gunnars", "You should speak with my husband. King Sorvott has been asking for you."),
        A("end"),
    )

    /** Return to Jatizso / Becoming a tax collector / Talking to Thorkel */
    fun L1120(): List<N> = l(
        S("Thorkel Silkbeard", "I hope your mission was successful. Talk with the King, I'm sure he has some things he wishes to discuss with you."),
        A("end"),
    )

    /** Return to Jatizso / Becoming a tax collector / Talking to King Sorvott */
    fun L1124(): List<N> = l(
        S("King Sorvott IV", "Have you gathered the information about when Neitiznot's bridges will be repaired?"),
        S("Player", "I have, sir. They have been repaired."),
        S("King Sorvott IV", "Outrageous, how are they working so rapidly?"),
        S("Player", "The Fremennik are a very resourceful folk, your majesty."),
        S("Thorkel Silkbeard", "That may be, but we are very different from the vermin on Neitiznot."),
        S("King Sorvott IV", "We must amass our troops immediately. We must be ready for Neitiznot's army to attack us."),
        S("Player", "Your majesty."),
        S("King Sorvott IV", "Chancellor, how are the city's coffers? We will need to pay for weapons and food for our soldiers."),
        S("Thorkel Silkbeard", "Would you like the financial report now, sir?"),
        S("Thorkel Silkbeard", "Once we have paid for all the supplies you...err...I have ordered, your Royal Highness, then the coffers will be at their lowest ebb for some time. However, if we tighten our belts and delay your plans for extra"),
        S("Thorkel Silkbeard", "defences, then-"),
        S("King Sorvott IV", "What! That is not acceptable! How am I supposed to run this city when I am surrounded by incompetence!"),
        S("King Sorvott IV", "Now, more than ever, we need to protect ourselves from the threat from Neitiznot. This is a time of national crisis. Every citizen of Jatizso must bear the burden of protecting our homes. If it means that as"),
        S("King Sorvott IV", "citizens we must sacrifice some luxuries for the good of Jatizso, then it must be so. We must raise more taxes."),
        S("Thorkel Silkbeard", "But we have already collected Island Taxes this month! We'll never persuade anyone to pay it. Everyone is surviving on coppers as it is."),
        S("King Sorvott IV", "Yes, well, whatever. Needs must. Think up a new tax."),
        S("Thorkel Silkbeard", "A new tax!"),
        S("Player", "I'm not sure that's such-"),
        S("King Sorvott IV", "Be quiet serf."),
        S("Player", "Hey you-"),
        B("The King ignores your protests."),
        S("King Sorvott IV", "Yes, I was having a discussion with King Vargas the other day. He was saying some places have taxes for all kinds of things; fur taxes, blueberry taxes, tea taxes, playing card taxes. All we need to do is pick something"),
        S("King Sorvott IV", "that lots of people have. How about a Window Tax? We have windows on the island."),
        S("Thorkel Silkbeard", "A Window Tax?"),
        S("King Sorvott IV", "Yes, yes. That's an excellent idea. I now institute a new Window Tax. Every building with windows. Other countries have Window Taxes, we need them as well."),
        S("Player", "Err, what? I'm not sure I agree with-"),
        S("Thorkel Silkbeard", "How am I going to sell this one?"),
        S("King Sorvott IV", "Well, you had better find a way, and fast! Oh, [Fremennik name] you seem like someone who gets things done. I now appoint you official tax collector of Jatizso!"),
        S("Player", "Why would I want to be a tax collector for a-"),
        S("King Sorvott IV", "Did you say something?"),
        S("Thorkel Silkbeard", "Shhh! Please whisper, [Fremennik name]! For both our sakes just agree, otherwise he'll get into one of his moods, and who knows what he'll pronounce."),
        S("King Sorvott IV", "[Fremennik name]! I command you to refill the royal coffers! Thorkel will work out the details."),
        C("Without free inventory space:", l(S("Thorkel Silkbeard", "You don't have space for the King's tax bag."), A("end"))),
        C("With free inventory space:", l(B("You hear Thorkel muttering to himself under his breath."), S("Thorkel Silkbeard", "How is this island supposed to develop if we keep spending all our money on his paranoid schemes?"), S("Player", "Thorkel, can you tell me about this taxation?"), S("Thorkel Silkbeard", "You need to speak with some of the citizens of Jatizso and collect their taxes."), S("Thorkel Silkbeard", "Count the number of windows on each building and tax the people who work inside. 1000 per window."), S("Thorkel Silkbeard", "The only people who earn any real money on the island are shopkeepers. Soldiers clearly do not need to be taxed, as paying soldiers' wages is part of the reason for the tax in the first place."), S("Thorkel Silkbeard", "Once you have finished collecting the taxes, come and speak to me again."), B("Thorkel Silkbeard hands you an empty money bag, which bears the symbol of King Sorvott IV."), S("Thorkel Silkbeard", "Thank you for helping our fine city [Fremennik name]."), A("end"))),
    )

    /** Return to Jatizso / After becoming a tax collector / Talking to King Sorvott again */
    fun L1173(): List<N> = l(
        S("King Sorvott IV", "Have you collected the Window Taxes yet?"),
        S("Player", "Not yet, though I've just noticed that this building has more windows in it than any other building."),
        S("King Sorvott IV", "And your point is?"),
        S("Player", "Oh, nothing. I'll get back to collecting taxes."),
        S("King Sorvott IV", "Good [lad/lass]."),
        S("King Sorvott IV", "Hurry, I need to see my treasury overflowing!"),
        S("King Sorvott IV", "Go and speak with Thorkel if you need to know who to tax."),
        A("end"),
    )

    /** Return to Jatizso / After becoming a tax collector / Talking to Thorkel */
    fun L1183(): List<N> = l(
        S("Player", "Can you tell me who I should tax?"),
        S("Thorkel Silkbeard", "Well, for the Window Tax, only those who use a building."),
        S("Thorkel Silkbeard", "Go to each of the buildings in town:"),
        S("Thorkel Silkbeard", "The armourer's hut and the weaponsmith's hut, the eating hall, and the fish shop; all these buildings need to be taxed. The royal hall doesn't need to be taxed, nor the bank or any empty buildings."),
        S("Thorkel Silkbeard", "Count the number of windows the building has and then ask one of the people who works there to pay the tax."),
        S("Thorkel Silkbeard", "The tax is currently 1000gp per window."),
        S("Thorkel Silkbeard", "As you do so your tax bag will fill up slowly. When you've taxed everyone you can, come back here and talk to me or the King."),
        A("end"),
    )

    /** Return to Jatizso / After becoming a tax collector / Talking to Mord Gunnars on Jatizso */
    fun L1193(): List<N> = l(
        S("Mord Gunnars", "Oh, hello. Tax collector, huh? You're not going to tax me are you?"),
        S("Player", "Not right now. You haven't lived here for a while anyway, and the King seems most keen to tax shopkeepers, so I reckon you are tax exempt!"),
        S("Mord Gunnars", "Phew! In that case, can I do anything for you?"),
        Sel("Select an Option", listOf(Opt("Can you ferry me to Rellekka?", l(A("above"))), Opt("No, I'm fine right now.", l(S("Player", "No, I'm fine right now."), A("end"))))),
    )

    /** Return to Jatizso / After becoming a tax collector / Talking to Mawnis Burowgar */
    fun L1204(): List<N> = l(
        S("Mawnis Burowgar", "My militia are still gathering in Rellekka. Have you found out anything about Jatizso's plans yet?"),
        S("Player", "Not yet. I have a small task I must complete in order to ingratiate myself with King Sorvott."),
        S("Mawnis Burowgar", "Really?"),
        S("Player", "I jest not."),
        S("Mawnis Burowgar", "Well then, you'd better get on with it."),
        A("end"),
    )

    /** Return to Jatizso / Tax bag interactions / Using the tax bag on Thorkel before it's full */
    fun L1213(): List<N> = l(
        S("Thorkel Silkbeard", "Don't give me the tax bag until you have collected tax from everyone!"),
        S("Player", "Ah, sorry. I'll be right back"),
        A("end"),
    )

    /** Return to Jatizso / Tax bag interactions / Reclaiming tax bag if lost */
    fun L1218(): List<N> = l(
        C("Without free inventory space:", l(B("Please come back after you have cleared some space in your inventory for your replacement tax bag."))),
        C("With free inventory space:", l(S("King Sorvott IV", "Something odd has happenend to your tax bag. Let's try and sort it out."), A("end"))),
    )

    /** Return to Jatizso / Tax bag interactions / Talking to King Sorvott with the tax bag in the bank */
    fun L1225(): List<N> = l(
        S("King Sorvott IV", "Where's your tax bag?"),
        S("Player", "I've left it in the bank."),
        S("King Sorvott IV", "Hey! Carry that tax bag around with you while collecting tax, otherwise where will you put the money?"),
        S("Player", "Ah, yes."),
        A("end"),
    )

    /** Return to Jatizso / Tax bag interactions / Checking empty tax bag */
    fun L1232(): List<N> = l(
        M("The bag contains 0 gold pieces."),
    )

    /** Return to Jatizso / Tax bag interactions / Something odd */
    fun L1235(): List<N> = l(
        M("Something odd has happened to your taxbag."),
        M("Please clear some space in your inventory for your replacement tax bag."),
        M("Then try collecting tax again."),
    )

    /** Return to Jatizso / Tax time: Windows / Eric */
    fun L1241(): List<N> = l(
        S("Player", "Hello, I'm the tax collector. Got any windows I can tax?"),
        S("Eric", "I dream of windows."),
        A("end"),
    )

    /** Return to Jatizso / Tax time: Windows / Magnus Gram */
    fun L1246(): List<N> = l(
        Sel("Select an Option", listOf(Opt("I'd like to access my bank account, please.", l()), Opt("I'd like to check my PIN settings.", l()), Opt("I'd like to collect items, please.", l()), Opt("More options...", l(Sel("Select an Option", listOf(Opt("I'd like to buy more bank slots.", l()), Opt("I need to talk to you about tax.", l(S("Player", "I need to talk to you about tax."), S("Magnus Gram", "Hmm, a fascinating subject, I'm sure."), S("Player", "I think you owe the state some tax."), S("Magnus Gram", "Is that so?"), S("Player", "So hand it over!"), S("Magnus Gram", "I will do, I will do. Oh, I have a question. Do you use a bank?"), S("Player", "Of course!"), S("Magnus Gram", "Often?"), S("Player", "Yes, every day."), S("Magnus Gram", "Wouldn't it be awkward if banks started charging for their services?"), S("Player", "Err..."), S("Magnus Gram", "And what would happen if those charges were backdated to all previous bank visits?"), S("Magnus Gram", "How much would that be I wonder? Say, if we charged 10gp per transaction. Let me work it out and you can take it away from the tax. 10, 20, 30..."), S("Player", "Okay, I get the picture. I'm happy to announce you are exempt from taxation this year."), S("Magnus Gram", "Really? That's fortunate - I won't need to implement bank charges then."), S("Player", "Ho hum, I suppose bankers know how to save money..."), A("end"))), Opt("Don't mind me.", l()), Opt("Previous options...", l()))))))),
    )

    /** Return to Jatizso / Tax time: Windows / Flosi Dalksson */
    fun L1275(): List<N> = l(
        S("Player", "I have been appointed by the King to collect taxes."),
        S("Flosi Dalksson", "That's nice for you."),
        S("Player", "I'm afraid the King has instituted a new tax on windows. It is 1000gp per window. Fortunately you only need to pay once per building."),
        S("Flosi Dalksson", "Oh, another one of the King's paranoid schemes. He's like a parasite sucking the life out of the town. Alright, how much does he want?"),
        C("Inputting too low an amount:", l(S("Flosi Dalksson", "What? Can't you count? I'm not paying my tax to someone who can't count."), A("end"))),
        C("Inputting too high an amount:", l(S("Flosi Dalksson", "That's not right. I'm not paying you that much!"), A("end"))),
        C("Inputting the right amount:", l(S("Flosi Dalksson", "*sigh* It seems a lot of money for some windows."), S("Player", "This tax does seem a little harsh on you."), Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up!"), B("Flosi Dalksson puts 5000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))))),
    )

    /** Return to Jatizso / Tax time: Windows / Keepa Kettilon */
    fun L1299(): List<N> = l(
        S("Player", "I have been appointed by the King to collect taxes."),
        S("Keepa Kettilon", "More taxes? How depressing."),
        S("Player", "I'm afraid the King has instituted a new Window Tax to pay for the defence of the realm. It is 1000gp per window. The tax is per building so only one of you have to pay."),
        S("Keepa Kettilon", "Why should I pay Window Tax when I don't want any windows. I'd be more than happy staring at the blank walls. How much money are we supposed to pay?"),
        C("Inputting too low an amount:", l(S("Keepa Kettilon", "What? Can't you count? I'm not paying my tax to someone who can't count."), A("end"))),
        C("Inputting too high an amount:", l(S("Keepa Kettilon", "That's not right. I'm not paying you that much!"), A("end"))),
        C("Inputting the right amount:", l(S("Keepa Kettilon", "*sigh* It seems a lot of money for some windows."), S("Player", "This tax does seem a little harsh on you."), Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up!"), B("Keepa Kettilon puts 5000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))))),
    )

    /** Return to Jatizso / Tax time: Windows / Vanligga Gastfrihet */
    fun L1323(): List<N> = l(
        S("Player", "It's tax time I'm afraid."),
        S("Vanligga Gastfrihet", "But we only paid our Island Tax last week!"),
        S("Player", "I'm afraid the King has instituted a new Window Tax. 1000gp per window."),
        S("Vanligga Gastfrihet", "What?"),
        S("Vanligga Gastfrihet", "*sigh* How much do you want?"),
        C("Inputting too low an amount:", l(S("Vanligga Gastfrihet", "What? Can't you count? I'm not paying my tax to someone who can't count."), A("end"))),
        C("Inputting too high an amount:", l(S("Vanligga Gastfrihet", "That's not right. I'm not paying you that much!"), A("end"))),
        C("Inputting the right amount:", l(S("Vanligga Gastfrihet", "*sigh* It seems a lot of money for some windows."), S("Player", "This tax does seem a little harsh on you."), Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up!"), B("Vanligga Gastfrihet puts 5000gp into the tax bag."), A("end"))), Opt("I suppose I could pay the tax for you.", l(C("Without 5000 coins in your inventory:", l(B("You'll have to bring some money if you want to pay the tax."), A("end"))), C("With at least 5000 coins in your inventory:", l(S("Player", "I suppose I could pay the tax for you."), S("Vanligga Gastfrihet", "Thank you, thank you! I owe you one."), A("end"))))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))))),
    )

    /** Return to Jatizso / Tax time: Windows / Skuli Myrka */
    fun L1356(): List<N> = l(
        S("Player", "It's tax time I'm afraid."),
        S("Skuli Myrka", "But we only paid our Island Tax last week!"),
        S("Player", "I'm afraid the King has instituted a new Window Tax. 1000gp per window."),
        S("Skuli Myrka", "What?"),
        S("Skuli Myrka", "*sigh* How much do you want?"),
        C("Inputting too low an amount:", l(S("Skuli Myrka", "What? Can't you count? I'm not paying my tax to someone who can't count."), A("end"))),
        C("Inputting too high an amount:", l(S("Skuli Myrka", "That's not right. I'm not paying you that much!"), A("end"))),
        C("Inputting the right amount:", l(S("Skuli Myrka", "*sigh* It seems a lot of money for some windows."), S("Player", "This tax does seem a little harsh on you."), Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up!"), B("Skuli Myrka puts 6000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))))),
    )

    /** Return to Jatizso / Tax time: Windows / Raum Urda-Stein */
    fun L1381(): List<N> = l(
        S("Player", "I have been appointed by the King to collect taxes."),
        S("Raum Urda-Stein", "I thought that was all done for the month."),
        S("Player", "I'm afraid the King has instituted a new Window Tax to pay for the defence of the realm. It is 1000gp per window. The tax is paid on a building-by-building basis. Only one of you needs to pay..."),
        S("Raum Urda-Stein", "You expect me to pay a tax for THESE windows. They're not windows, they are holes in the wall! Bah! How much do you want?"),
        C("Inputting too low an amount:", l(S("Raum Urda-Stein", "What? Can't you count? I'm not paying my tax to someone who can't count."), A("end"))),
        C("Inputting too high an amount:", l(S("Raum Urda-Stein", "That's not right. I'm not paying you that much!"), A("end"))),
        C("Inputting the right amount:", l(S("Raum Urda-Stein", "*sigh* It seems a lot of money for some windows."), S("Player", "This tax does seem a little harsh on you."), Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up!"), B("Raum Urda-Stein puts 8000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))))),
    )

    /** Return to Jatizso / Tax time: Windows / Talking to a taxed merchant again */
    fun L1405(): List<N> = l(
        S("[Merchant]", "You do not need to collect taxes from me this time. Begone with you!"),
        A("end"),
    )

    /** Return to Jatizso / Returning with the window taxes / Talking to King Sorvott */
    fun L1410(): List<N> = l(
        S("Player", "I've collected the Window Taxes as instructed."),
        S("King Sorvott IV", "Excellent. Chancellor, we must have enough money to pay for the new equipment."),
        B("Chancellor Silkbeard checks the bag."),
        S("Thorkel Silkbeard", "Err, not quite."),
        S("King Sorvott IV", "Bah! Again, brave Jatizso citizens, sacrifices must be made."),
        S("Thorkel Silkbeard", "Yes sire."),
        S("King Sorvott IV", "Hmmm. Any ideas anyone?"),
        S("Thorkel Silkbeard", "How about beer?"),
        S("King Sorvott IV", "Beer? No that's a silly thing to tax. No, that really would cause a riot. Hmmm, beer, beers, beards. Beards!"),
        S("King Sorvott IV", "Beards. Only the King and his advisors should be allowed un-taxed beards."),
        S("King Sorvott IV", "I now proclaim there will be a new tax on beards."),
        S("Player", "So NOW you want me to collect money from everyone that has a beard. I'm not sure whether to laugh or cry."),
        S("Player", "What about moustaches?"),
        S("King Sorvott IV", "Oh yes, tax those too."),
        S("Player", "Grrr. Of course you do, sire."),
        A("end"),
    )

    /** Return to Jatizso / Returning with the window taxes / Talking to King Sorvott again */
    fun L1428(): List<N> = l(
        S("King Sorvott IV", "Hurry, I need to see my treasury overflowing! You have a Beard Tax to collect."),
        S("King Sorvott IV", "Go and speak with Thorkel if you need to know who to tax."),
        A("end"),
    )

    /** Return to Jatizso / Returning with the window taxes / Talking to Thorkel */
    fun L1433(): List<N> = l(
        S("Player", "Can you tell me who I should tax?"),
        S("Thorkel Silkbeard", "Well for the Beard Tax, talk to anyone who works in the town; shopkeepers and the like. Don't ask anyone else, as they won't have the money to be taxed! Also don't bother with the bank manager - he has plenty of"),
        S("Thorkel Silkbeard", "money, but seems most adept at keeping it."),
        S("Thorkel Silkbeard", "So, talk to each of the following and assess whether they are taxable or not."),
        S("Thorkel Silkbeard", "Raum Urda-Stein trades armour and Hring Hring trades ores. Skuli Myrka trades in weapons, Vanligga Gastfrihet looks after the food hall, Flosi Dalksson sells raw fish and Keepa Kettilon supposedly cooks - though"),
        S("Thorkel Silkbeard", "I haven't seen him actually cook anything for months."),
        S("Thorkel Silkbeard", "Once you've talked to everyone, come back here and we will check the tax bag again. Hopefully it will be enough to satisfy the King this time."),
        A("end"),
    )

    /** Return to Jatizso / Tax time: Beards / Eric */
    fun L1444(): List<N> = l(
        S("Player", "Hello, I'm the tax collector. I'm taxing beards and I can't help noticing you have a beard."),
        S("Eric", "What? I'm a beggar. Do I look as if I have any money? Look, take everything I own why don't you?"),
        C("With free inventory space:", l(B("The beggar throws a cabbage at you with disdain."), A("receives=a cabbage"), S("Player", "Err, thanks. Maybe I don't need to tax you."), S("Eric", "No, take it!"), S("Eric", "I don't care any more."), A("end"))),
        C("Without free inventory space:", l(S("Eric", "You ask me for tax but your bag is so full of stuff you can't even hold the pittance that is the whole of my belongings! Go away and leave me to beg in peace."), A("end"))),
    )

    /** Return to Jatizso / Tax time: Beards / Raum Urda-Stein */
    fun L1458(): List<N> = l(
        S("Player", "I return once more..."),
        S("Raum Urda-Stein", "I would say I'm happy to see you, but that would be a lie."),
        S("Player", "Well, I can't say I blame you, since I need to tax you again."),
        S("Raum Urda-Stein", "Gah! What weak excuse for sucking his populace dry has the King come up with this time?"),
        S("Player", "This time the King has decided to tax facial hair!"),
        S("Player", "According to my books, you owe 1000gp!"),
        S("Raum Urda-Stein", "By all that is holy, this is a travesty!"),
        S("Player", "You may have a point there."),
        Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up! You owe the state 1000."), B("Raum Urda-Stein puts 1000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))),
    )

    /** Return to Jatizso / Tax time: Beards / Flosi Dalksson */
    fun L1477(): List<N> = l(
        S("Player", "I'm back for more tax."),
        S("Flosi Dalksson", "I should have guessed."),
        S("Player", "This time the King has decided to tax facial hair!"),
        S("Flosi Dalksson", "Please no. I have a wife and seven kids to support."),
        Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up! You owe the state 1000."), B("Flosi Dalksson puts 1000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))),
    )

    /** Return to Jatizso / Tax time: Beards / Hring Hring */
    fun L1492(): List<N> = l(
        S("Player", "I'm back for more tax."),
        S("Hring Hring", "No more! Haven't we all suffered enough?"),
        S("Player", "I sympathise; it's been a very taxing day for me as well."),
        S("Hring Hring", "Groan! Your lame attempts at humour do not save me money. Come on, break it to me gently, what is it this time?"),
        S("Player", "This time the King has decided to tax facial hair!"),
        S("Player", "According to my books, you owe 1000gp!"),
        S("Hring Hring", "But I don't have a beard!"),
        S("Player", "Yes you do!"),
        S("Hring Hring", "No, this hair is just an extension of my head hair, which is currently not being taxed."),
        S("Player", "Yeah right, no more excuses!"),
        S("Hring Hring", "Awww come on, be a gent."),
        Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up! You owe the state 1000."), B("Hring Hring puts 1000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))),
    )

    /** Return to Jatizso / Tax time: Beards / Skuli Myrka */
    fun L1514(): List<N> = l(
        S("Player", "I'm back for more tax."),
        S("Skuli Myrka", "No more! This is an outrage!"),
        S("Player", "It is a bit, isn't it. Still, he's your King not mine!"),
        S("Skuli Myrka", "Oh, thanks a lot 'friend'. What is it this time?"),
        S("Player", "Don't ask me why, but this time it's beards!"),
        S("Player", "According to my books, you owe 1000gp!"),
        S("Skuli Myrka", "WHAT? This is the last straw. My father wore a beard, my father's father wore a beard; many generations of Fremennik have worn beards with pride, without having to worry whether his pride and joy"),
        S("Skuli Myrka", "would cost him money. A beard is the core of a Fremennik's identity, it is the gateway to his soul, it is..."),
        S("Player", "Alright, I get the idea."),
        Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up! You owe the state 1000."), B("Skuli Myrka puts 1000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))),
    )

    /** Return to Jatizso / Tax time: Beards / Keepa Kettilon */
    fun L1534(): List<N> = l(
        S("Player", "I'm back for more tax."),
        S("Keepa Kettilon", "I cannot take any more of this! What ridiculous thing is worthy of taxation this time?"),
        S("Player", "Errm, it's beards this time!"),
        S("Player", "According to my books, you owe 1000gp!"),
        S("Keepa Kettilon", "But I don't have a beard, I have a finely waxed moustache. I'm definitely not beardy at all."),
        S("Player", "I'm afraid all facial hair counts for tax purposes."),
        S("Keepa Kettilon", "Surely, facial hair should be taxed on percentage of the face covered. In which case I should owe no more than 20% of the tax that wild-bearded Fremennik men pay."),
        S("Player", "Sorry, facial hair is facial hair and is liable for taxation. No arguments."),
        S("Keepa Kettilon", "That's not fair!"),
        Sel("What do you want to say?", listOf(Opt("But rules are rules. Pay up!", l(S("Player", "But rules are rules. Pay up! You owe the state 1000."), S("Keepa Kettilon", "My faith in humanity has been sapped again. Thanks for that. Here take the money and get out of my sight."), B("Keepa Kettilon puts 1000gp into the tax bag."), A("end"))), Opt("I'll think about it a bit.", l(S("Player", "I'll think about it a bit."), S("Player", "I'll be back later."), A("end"))))),
    )

    /** Return to Jatizso / Tax time: Beards / Talking to a taxed merchant again */
    fun L1555(): List<N> = l(
        S("[Merchant]", "You do not need to collect taxes from me this time. Begone with you!"),
        A("end"),
    )

    /** Return to Jatizso / Returning with beard taxes / Talking to King Sorvott or Thorkel */
    fun L1560(): List<N> = l(
        S("Player", "I have taken money from those with significant facial hair."),
        S("King Sorvott IV", "Good, good. Chancellor, how do our finances look now?"),
        S("Thorkel Silkbeard", "Errr."),
        B("Chancellor Silkbeard checks the bag a second time."),
        S("Thorkel Silkbeard", "Thank the gods, we finally have enough."),
        S("King Sorvott IV", "Ah, much better. I always find the sound of gold coins being poured into the treasury relaxing."),
        S("Player", "Yes, I don't think your citizens would have coped with another round of tax."),
        S("King Sorvott IV", "I have another task for you. Your espionage mission was so successful that I need you to do the same thing again. Except this time I want you to find out more about the bridge repairs they have been doing."),
        S("Player", "Bridge repairing?"),
        S("King Sorvott IV", "Indeed! I have heard rumours that they have been getting some help from somewhere."),
        S("Player", "Really? I wonder who?"),
        S("King Sorvott IV", "You'd better find out and quickly. Get on it!"),
        S("King Sorvott IV", "Go to Neitiznot with all haste! The Spymaster will have the details, as last time."),
        A("end"),
    )

    /** Return to Jatizso / Returning with beard taxes / Talking to King Sorvott again */
    fun L1576(): List<N> = l(
        S("King Sorvott IV", "I have another task for you. Your espionage mission was so successful that I need you to do the same thing again. Except this time I want you to find out more about the bridge repairs they have been doing."),
        S("Player", "Bridge repairing?"),
        S("King Sorvott IV", "Indeed! I have heard rumours that they have been getting some help from somewhere."),
        S("Player", "Really? I wonder who?"),
        S("King Sorvott IV", "You'd better find out and quickly. Get on it!"),
        S("King Sorvott IV", "Go to Neitiznot with all haste! The Spymaster will have the details, as last time."),
        A("end"),
    )

    /** Return to Jatizso / Returning with beard taxes / Talking to Thorkel */
    fun L1585(): List<N> = l(
        S("Thorkel Silkbeard", "I'm afraid i'm not allowed to talk to you any more. It would be more than my life is worth!"),
        S("Player", "Fair enough. I'd better go ..."),
        A("end"),
    )

    /** Return to Jatizso / Returning with beard taxes / Talking to Vanligga */
    fun L1590(): List<N> = l(
        C("If the player collected tax from Vanligga:", l(S("Vanligga Gastfrihet", "Hello tax collector."), S("Player", "I had a job to do. That's the way it goes sometimes."), S("Player", "But I do feel a little guilty about the tax actually."), Sel("Select an Option", listOf(Opt("Do you know what? I'll give you a refund.", l(C("Without 5000 coins in your inventory:", l(S("Player", "Or at least I would do if I had the 5000 gp on me..."), A("end"))), C("With at least 5000 coins in your inventory:", l(S("Vanligga Gastfrihet", "Thanks! I didn't expect that. Maybe you do have a heart."), S("Vanligga Gastfrihet", "Can you keep a secret?"), A("continue"))))), Opt("Well I'm off then.", l(S("Vanligga Gastfrihet", "Well I'm off then."), S("Player", "Fine."), S("Vanligga Gastfrihet", "Whatever."), A("end"))))))),
        C("If the player paid the tax for Vanligga:", l(S("Player", "Hello, Vanligga!"), S("Vanligga Gastfrihet", "Oh, hello [Fremennik name]. Always good to see a friend."), S("Vanligga Gastfrihet", "Hmmm, I suppose I can trust you, since you have done me a favour in the past. Can you keep a secret?"), A("continue"))),
        S("Player", "Of course."),
        S("Vanligga Gastfrihet", "Well as you probably already know all yak meat and yak products are banned on this island - orders of the King ..."),
        S("Player", "That King has some very strange attitudes."),
        S("Vanligga Gastfrihet", "Well, I have a contact on the other island. Are you interested in obtaining some produce?"),
        Sel("Select an Option", listOf(Opt("Yes, please.", l(A("opens=Contraband yak produce."))), Opt("No, thanks.", l(S("Player", "No, thanks."), S("Vanligga Gastfrihet", "Well, any time you need black market yak produce, you know where to come."), A("end"))))),
    )

    /** Return to Jatizso / Returning with beard taxes / Talking to Keepa */
    fun L1626(): List<N> = l(
        S("Keepa Kettilon", "You should speak with the ruler of this isle, King Gjuki Sorvott IV."),
        A("end"),
    )

    /** Return to Jatizso / Returning with beard taxes / Talking to Skuli/Flosi/Raum/Hring */
    fun L1630(): List<N> = l(
        S("Skuli Myrka/Flosi Dalksson/Raum Urda-Stein/Hring Hring", "You should speak with the ruler of this isle, King Gjuki Sorvott IV."),
        S("Skuli Myrka/Flosi Dalksson/Raum Urda-Stein/Hring Hring", "Is there anything else I can help you with?"),
        A("above"),
    )

    /** Jestering again / Meeting with Slug again */
    fun L1636(): List<N> = l(
        C("If not wearing the outfit and with something in hands:", l(S("Slug Hemligssen", "I am sure you know what I require of you by now."), S("Slug Hemligssen", "You must entertain the ruler of Neitiznot while listening to the conversations of his council."), S("Slug Hemligssen", "When you return I shall ask you a few questions about what you have learned."), S("Player", "That should not be a problem."), S("Slug Hemligssen", "You must wear all four pieces of the jester costume and nothing in your hands, as the Burgher's guards will search you thoroughly."), S("Slug Hemligssen", "Don't forget to put your costume on, then visit the Burgher and get jestering."), M("You are not wearing the jester's hat."), M("You are not wearing the jester's shirt."), M("You are not wearing the jester's leggings."), M("You are not wearing the jester's boots."), M("You still have items in your hands."), A("end"))),
        C("With the jester outfit equipped and nothing in hands:", l(S("Slug Hemligssen", "I am sure you know what I require of you by now."), S("Slug Hemligssen", "You must entertain the ruler of Neitiznot while listening to the conversations of his council."), S("Slug Hemligssen", "You must wear all four pieces of the jester costume and nothing in your hands, as the Burgher's guards will search you thoroughly."), S("Player", "Well, I've got the ridiculous costume on again."), S("Slug Hemligssen", "Excellent. Time to visit the Burgher and get jestering."), A("end"))),
    )

    /** Jestering again / After discussing the new mission / Talking to Trogen or Kjedelig */
    fun L1659(): List<N> = l(
        S("Trogen Konungarde/Kjedelig Uppsen", "Ah, hello jester. Hey! I've just noticed, you look a little similar to our new champion!"),
        S("Player", "You have a jester and a fool as a Champion?"),
        S("Trogen Konungarde/Kjedelig Uppsen", "No, of course not, that would be silly. You just...look similar."),
        S("Player", "We must both be outlanders. We all look the same you know."),
        S("Trogen Konungarde/Kjedelig Uppsen", "Yes, you're right of course. Anyway, I think the Burgher is in the mood for some more entertainment, so carry on through."),
        A("end"),
    )

    /** Jestering again / After discussing the new mission / Talking to Fridleif Shieldson */
    fun L1667(): List<N> = l(
        S("Fridleif Shieldson", "Hello jester. Have a chat with the Burgher, I think he's in the mood for jest."),
        A("end"),
    )

    /** Jestering again / After discussing the new mission / Talking to Thakkrad Sigmundson */
    fun L1671(): List<N> = l(
        S("Thakkrad Sigmundson", "I think the Burgher could do with a laugh right now. Why don't you ask him?"),
        A("end"),
    )

    /** Jestering again / After discussing the new mission / Talking to King Sorvott */
    fun L1675(): List<N> = l(
        S("King Sorvott IV", "Have you finished your spying task yet?"),
        S("Player", "Not yet. I'll finish it off now."),
        A("end"),
    )

    /** Jestering again / Performing for the Burgher again / Talking to Mawnis Burowgar */
    fun L1681(): List<N> = l(
        C("First performance:", l(S("Mawnis Burowgar", "Ah, good timing. I was just thinking I needed a bit of light entertainment."), A("The screen fades to black..."), S("Mawnis Burowgar", "Ah, back again. I hope you've got a new act."), S("Player", "Err, of course sire. I assure you this act will be somewhat different."), S("Mawnis Burowgar", "Get on with it then."))),
        C("Subsequent performances:", l(S("Mawnis Burowgar", "Ah, good timing. I was just thinking I needed a bit of light entertainment."), A("The screen fades to black..."), S("Mawnis Burowgar", "When you said you had a new act you were lying weren't you?"), S("Player", "I can recite the epic tale of Beowulf if you prefer. It'll only take four or five hours."), S("Mawnis Burowgar", "No, no, no, your old act is fine. I've had more than enough Beowulf. My tutor made me study that tale again and again."), S("Mawnis Burowgar", "**Yawwwn**."), S("Mawnis Burowgar", "Get on with it! The more slapstick, the better."), S("Player", "I'm happy to humiliate myself for your entertainment, sire."))),
    )

    /** Jestering again / Performing for the Burgher again / Mawnis' instructions */
    fun L1698(): List<N> = l(
        A("above"),
    )

    /** Jestering again / Performing for the Burgher again / Honour guard overhead during the performance */
    fun L1701(): List<N> = l(
        A("above"),
    )

    /** Jestering again / Performing for the Burgher again / Friedleif and Thakkrad's plans */
    fun L1704(): List<N> = l(
        O("Fridleif Shieldson", "So what do you think of the Burgher's Champion?"),
        O("Thakkrad Sigmundson", "[He/She] seems honourable and courageous to me."),
        O("Fridleif Shieldson", "What about their collaboration with King Sorvott?"),
        O("Thakkrad Sigmundson", "Well I trust Mord Gunnars, and he works for the King."),
        O("Fridleif Shieldson", "And the Champion did help repair your bridges."),
        O("Thakkrad Sigmundson", "Yes, well. So are your militia ready?"),
        O("Fridleif Shieldson", "I have them anchored near Etceteria."),
        O("Thakkrad Sigmundson", "Then I shall sail the potions to them tonight."),
        O("Fridleif Shieldson", "Then we are ready to launch our raid at dawn?"),
        O("Thakkrad Sigmundson", "Absolutely. Long live Burgher Burowgar"),
    )

    /** Jestering again / Performing for the Burgher again / After a successful performance */
    fun L1716(): List<N> = l(
        A("above"),
    )

    /** Jestering again / Reporting in / Talking to Slug */
    fun L1720(): List<N> = l(
        S("Slug Hemligssen", "Are you ready to make your report, [Fremennik name]?"),
        Sel("Select an Option", listOf(Opt("Yes, I am.", l(S("Player", "Yes, I am."), S("Slug Hemligssen", "Now I will ask you some questions, but be warned I have other sources of information that can corroborate your answers."), S("Player", "I am ready to answer your questions."), S("Slug Hemligssen", "Where are Neitiznot's militia?"), Sel("Select an Option", listOf(Opt("They are in a secluded bay, near Miscellania.", l()), Opt("They are in a secluded bay, near Etceteria.", l(S("Player", "They are in a secluded bay, near Etceteria."), S("Slug Hemligssen", "What will Thakkrad deliver to Neitiznot's militia tonight?"), Sel("Select an Option", listOf(Opt("They will be given some potions.", l(S("Player", "They will be given some potions."), S("Slug Hemligssen", "Who has been helping Burgher Mawnis Burowgar?"), Sel("Select an Option", listOf(Opt("Chieftain Brundt of Rellekka has been helping Neitiznot.", l()), Opt("Advisor Ghrim of Miscellania has been helping Neitiznot.", l()), Opt("I have been helping Neitiznot.", l(C("If any of the incorrect options were picked:", l(S("Slug Hemligssen", "Do not think you can lie to me. Come back when you are more inclined to give me the information I require."), A("end"))), C("If all of the correct options were picked:", l(S("Player", "I have been helping Neitiznot."), S("Slug Hemligssen", "Hmmm, that is very interesting. I believe you're telling me the truth."), S("Player", "I would not lie to you."), S("Slug Hemligssen", "Clearly not. Well, here is your fee."), C("With a full inventory:", l(S("Slug Hemligssen", "You don't have space for the King's reward."), A("end"))), C("With free inventory space:", l(B("The Spymaster hands you 2500 coins."), S("Slug Hemligssen", "Right, [Fremennik name], you had better go and talk to the King. I expect he'll want to discuss your intelligence."), A("end"))))))))))), Opt("They will be given some fine ale and meat.", l()), Opt("They will be given some party hats and balloons.", l()))))), Opt("They are in a secluded bay, near Rellekka.", l()))))), Opt("No, I need to make a fool of myself again.", l(S("Player", "No, I need to make a fool of myself again."), S("Slug Hemligssen", "Please pay more attention to what the Burgher's advisors say this time. Are you ready?"), C("If wearing the jester outfit with nothing equipped in hands:", l(S("Player", "I am ready."), S("Slug Hemligssen", "Indeed, you look very dapper in your costume."), S("Player", "Hmmm. I'm beginning to think that this spy malarkey is not as cool as I thought."), S("Slug Hemligssen", "You're ready to entertain the Burgher. Good luck with you mission, Operative Budgie. Stay alert."), S("Slug Hemligssen", "When you are done, come back and talk to me to give your report. I will make sure the King is informed."), A("end"))), C("If not wearing the jester outfit or with something equipped in hands:", l(S("Player", "I am ready."), S("Player", "I am ready."), S("Slug Hemligssen", "Not dressed like that you're not! You'd better get the rest of your kit, or empty your hands if you have anything in them."), A("end"))))))),
    )

    /** Jestering again / Reporting in / Talking to Slug again */
    fun L1775(): List<N> = l(
        S("Slug Hemligssen", "Shhh. Go away. I'm not allowed to talk to you."),
        S("Player", "Fine, whatever ..."),
        A("end"),
    )

    /** Jestering again / Reporting in / Returning to King Sorvott */
    fun L1780(): List<N> = l(
        S("King Sorvott IV", "I have just one final task before you leave [Fremennik name]."),
        S("King Sorvott IV", "Guards, secure the doors!"),
        S("King Sorvott IV", "So you admit that it was you who repaired Neitiznot's bridges?"),
        S("Player", "I was following your orders, Sir."),
        S("Player", "I was given strict instructions to go along with Mawnis Burowgar's orders while investigating their island."),
        S("Player", "As I told your fool of a Spymaster, Neitiznot's militia are not going to attack you."),
        S("King Sorvott IV", "Then why does Burgher Mawnis Burowgar amass an army?"),
        S("Player", "It is no army Neitiznot has trained, but a raiding party, sire."),
        S("Player", "Mawnis Burowgar's goal is to see the leader of the trolls beheaded."),
        S("King Sorvott IV", "Do you take me for a fool [Fremennik name]? It's all lies!"),
        S("King Sorvott IV", "You must have been brainwashed by my cousin! He is EVIL and wants to destroy me! Jah! Tiz so! Jah! Tiz so!"),
        S("Player", "..."),
        S("Player", "Right! That's it! I've had enough!"),
        S("Player", "No more lying! No more biting my tongue! Do I take you for a fool? Yes I do!"),
        S("Player", "You are so paranoid about Neitiznot that you are running this island into the ground!"),
        S("Player", "Neitiznot is not going to attack Jatizso. I'll say it again to try and force it into your thick skull! Neitiznot is not going to attack Jatizso. They don't care about Jatizso. They care about the trolls and Troll King who"),
        S("Player", "are the real threats to the islands. You are so obsessed with your cousin, however, that you stick your head"),
        S("Player", "in the sand whenever it comes to the trolls. But I'm not sure it matters, since I think there is a good chance that you will destroy this village long before the trolls get here!"),
        S("Player", "You do not have to dress in a jester's costume to act the fool, your royal crown is more than enough!"),
        S("King Sorvott IV", "..."),
        S("King Sorvott IV", "No-one has ever talked to me like that before."),
        S("Player", "Maybe if they had, you wouldn't be in this mess."),
        S("King Sorvott IV", "I should have you beheaded."),
        S("Player", "I'd like to see you try."),
        S("King Sorvott IV", "So it seems that my cousin's plan is to demonstrate his superiority by killing the Troll King. I cannot let that happen! I will not let him steal the glory."),
        S("Player", "You haven't listened to a single word I've been saying, have you?"),
        S("King Sorvott IV", "We amass our forces now! There is no time to lose."),
        S("King Sorvott IV", "At dawn my men will march upon my ancestor's nemesis, the Troll King."),
        S("Player", "Do you even know where to find the Troll King? Your warriors are underfed and tired; your weapons inadequate. You don't stand a chance. Join with your brethren and you may share the glory and perhaps find"),
        S("Player", "a way to make peace between your lands. I'm sure the Burgher would be glad of your aid."),
        S("King Sorvott IV", "Bah! Don't be ridiculous! He would just stab me in the back and claim the glory himself. My brave warriors will find the Troll King and slay him first. How could they not, they are Jatizso warriors, not Neitiznot scum."),
        S("King Sorvott IV", "You will deliver my decree to Burgher Mawnis Burowgar."),
        S("King Sorvott IV", "You shall inform him that my troops attack the western troll caves at dawn and that his interference shall be considered an act of WAR! Long live Jatizso! Long live ME!"),
        S("Player", "Fine. I give up. I will do this final task for you. After that you're on your own - may the gods be with your troops - they're going to need it."),
        S("King Sorvott IV", "Fine. Take the decree and go."),
        C("With a full inventory:", l(M("You don't have space for the King's decree"), A("end"))),
        C("With open inventory space:", l(B("King Sorvott hands you a document."), A("end"))),
    )

    /** Jestering again / Reporting in / Talking to King Sorvott again */
    fun L1823(): List<N> = l(
        S("King Sorvott IV", "Have you delivered the decree yet?"),
        C("If the player has the decree:", l(S("Player", "Not yet."), S("King Sorvott IV", "Well, get a move-on."))),
        C("If the decree was lost:", l(S("Player", "Not yet, I've lost the decree."), S("King Sorvott IV", "You've lost it! Bah! It's a good thing I'm used to working with incompetents!"), C("With a full inventory:", l(S("Player", "I'm afraid I don't have the space to carry it."), S("King Sorvott IV", "More incompetence! Well, come back when you have."), A("end"))), C("With open inventory space:", l(B("King Sorvott hands you a sealed document."), S("King Sorvott IV", "Well? Get moving!"), A("end"))))),
    )

    /** Gear of a champion / Learning about the gear / Talking to Trogen or Kjedelig */
    fun L1842(): List<N> = l(
        S("Trogen Konungarde/Kjedelig Uppsen", "Ah [Fremennik name], the Burgher is keen to see you. Walk on through."),
        A("end"),
    )

    /** Gear of a champion / Learning about the gear / Talking to Thakkrad */
    fun L1846(): List<N> = l(
        S("Thakkrad Sigmundson", "You should speak to Fridleif or the Burgher about crafting yourself the traditional armour of a Fremennik warrior."),
        S("Player", "Thanks, Thakkrad."),
        A("end"),
    )

    /** Gear of a champion / Learning about the gear / Talking to Mawnis Burowgar */
    fun L1851(): List<N> = l(
        S("Mawnis Burowgar", "My militia are en route from Rellekka. Have you found out anything about Jatizso's plans yet?"),
        C("If the royal decree was lost:", l(S("Player", "I was instructed to give you this, err, now where did I put the King's decree?"), B("You should return to King Sorvott to get another copy of his note."), S("Player", "I'll be back shortly."), A("end"))),
        C("If the player has the royal decree:", l(S("Player", "I have, sir."), S("Player", "I was instructed to give you this decree by King Sorvott."), B("You hand King Sorvott's document to Mawnis Burowgar."), S("Player", "King Sorvott has spies that have learnt of the troops you have trained."), S("Player", "Until recently, they believed that you planned to assault their town."), S("Mawnis Burowgar", "The paranoid fool."), S("Mawnis Burowgar", "It would bring great shame upon my family to break the truce that was signed between King Sorvott III and my father."), S("Player", "Now that Jatizso's spies have learnt of your plans to attack the troll caves, King Sorvott is raising his guards to assault them himself."), S("Player", "I believe he plans to depart before you can be ready."), S("Mawnis Burowgar", "Well, if he thinks the folk of Neitiznot can be intimidated by his threats, he best be ready to accept defeat."), S("Fridleif Shieldson", "Blasted spies, how can King Sorvott call himself a Fremennik when he resorts to such dishonourable tactics?"), S("Mawnis Burowgar", "We have no time to lose. Fridleif, please guide [Fremennik name] through the traditions laid down by our ancestors."), S("Mawnis Burowgar", "Once you have completed these rites I shall appoint you as head of my raiding party."), S("Fridleif Shieldson", "Indeed, it is written in the sagas of Neitiznot that the Champion of the isle must equip himself with the tools of a Fremennik warrior."), S("Thakkrad Sigmundson", "I offer to act as guide to [Fremennik name] during the traditional rites."), S("Player", "Very well. What do these rites entail?"), S("Thakkrad Sigmundson", "Firstly, you must equip yourself with the traditional armour of Neitiznot."), S("Thakkrad Sigmundson", "You will need to cull several yaks in order to craft yourself a suit of yak-hide armour."), S("Thakkrad Sigmundson", "Once you have a few pieces of yak-hide, return to me and I shall cure them for you."), S("Thakkrad Sigmundson", "Then I will give you instruction on how this hide may be crafted into a thick jerkin, ideal for protecting yourself from the granite clubs that the trolls of these isles prefer to wield."), S("Player", "Thank you, Fridleif. I shall return with the yak-hides soon."), A("end"))),
    )

    /** Gear of a champion / Learning about the gear / Talking to Mawnis again */
    fun L1882(): List<N> = l(
        S("Player", "I have still to complete the traditional armour of a Fremennik warrior."),
        S("Mawnis Burowgar", "Thakkrad? Explain to [Fremennik name] what she needs to do again."),
        S("Thakkrad Sigmundson", "Of course, sire."),
        S("Thakkrad Sigmundson", "You will need to cull several yaks in order to craft yourself a suit of yak-hide armour. There is a fenced-in field to the west of the village where yaks roam freely. Once you have a few pieces of yak-hide, return to me"),
        S("Player", "Thanks, Thakkrad."),
        A("end"),
    )

    /** Gear of a champion / Learning about the gear / Talking to Fridleif */
    fun L1890(): List<N> = l(
        S("Fridleif Shieldson", "To make the traditional armour of a Neitiznot warrior you will need some yak-hide to make the armour."),
        S("Fridleif Shieldson", "Once you have the yak-hide, Thakkrad can cure it for you."),
        S("Fridleif Shieldson", "To make the shield you will need some arctic pine, rope and bronze nails. Then you will need to find the 'Woodcutting stumps' to make make the shield on."),
        S("Player", "Thanks for the advice, Fridlief. Where are these 'Woodcutting stumps'?"),
        S("Fridleif Shieldson", "You will find the Woodcutting stumps near the town's 'geyser'."),
        A("end"),
    )

    /** Gear of a champion / Learning about the gear / Talking to King Sorvott */
    fun L1898(): List<N> = l(
        S("King Sorvott IV", "Oh, it's you. Why are you talking to me? Surely you should be hanging out with your Neitiznot friends now."),
        S("Player", "Alright I will - if that's the way you're going to be about it."),
        S("King Sorvott IV", "Goodbye."),
        S("Player", "Goodbye."),
        A("end"),
    )

    /** Gear of a champion / Making yak-hide armor / Talking with Thakkrad or Maris with yak-hide */
    fun L1906(): List<N> = l(
        S("Thakkrad Sigmundson/Mawnis Burowgar", "You are carrying yak-hide, are you not?"),
        S("Player", "How did you know that?"),
        S("Thakkrad Sigmundson/Mawnis Burowgar", "The aroma, outlander! It's very distinctive. So, do you wish to get your hide cured?"),
        Sel("Select an option", listOf(Opt("Cure my yak-hide, please.", l(S("Player", "Cure my yak-hide, please."), S("Thakkrad Sigmundson", "I will cure yak-hide for a fee of 5 gp per hide."), C("If the player doesn't have enough money for all hides:", l(S("Thakkrad Sigmundson", "You don't have enough gold to pay me!"), A("end"))), Sel("How many hides do you want cured?", listOf(Opt("Cure all my hides.", l(S("Thakkrad Sigmundson", "There you go."), A("end"))), Opt("Cure one hide.", l(S("Thakkrad Sigmundson", "There you go."), A("end"))), Opt("Cure no hide.", l(S("Thakkrad Sigmundson", "Bye."), A("end"))), Opt("Can you cure any other type of leather?", l(S("Player", "Can you cure any other type of leather?"), S("Thakkrad Sigmundson", "Other types of leather? Why would you need any other type of leather?"), S("Player", "I'll take that as a no then."), A("end"))))))), Opt("No thanks, I'll be off then.", l(S("Player", "No, thanks. I'll be off then."), A("end"))))),
    )

    /** Gear of a champion / Making yak-hide armor / Crafting the armor */
    fun L1936(): List<N> = l(
        C("Without at least 43 Crafting:", l(B("You need a Crafting level of 43 to make armour from yak hide."))),
        C("Without 43-45 Crafting:", l(B("You need a Crafting level of 46 to make yak-hide body armour."))),
        C("Using uncured yak-hide on needle:", l(M("You must cure this hide before you may fashion it into armour."))),
        C("Using needle on uncured yak-hide:", l(B("You need to cure this hide first."))),
        C("Using needle on cured yak-hide without thread:", l(B("You need some thread to make armour from yak hide."))),
        C("Trying to make a yak-hide body with only 1 piece of cured yak-hide:", l(M("You need 2 pieces of cured yak hide to make yak-hide body armour."))),
        C("Making a yak-hide body:", l(M("You make yak-hide body armour."))),
        C("Making yak-hide legs:", l(M("You make yak-hide leg armour."))),
    )

    /** Gear of a champion / Making yak-hide armor / Talking to Mawnis after having made one piece of yak-hide armour */
    fun L1954(): List<N> = l(
        S("Mawnis Burowgar", "I see you have made some of the armour. Do you need assistance with the other part?"),
        Sel("Select an Option", listOf(Opt("Yes please, I've forgotten how to make the armour.", l(S("Player", "Yes please, I've forgotten how to make the armour."), S("Mawnis Burowgar", "Thakkrad, can you explain?"), S("Thakkrad Sigmundson", "You will need to cull several yaks in order to craft yourself a suit of yak-hide armour. There is a fenced-in field to the west of the village where yaks roam freely. Once you have a few pieces of yak-hide, return to me"), S("Thakkrad Sigmundson", "and I shall cure them for you. Once cured, a normal needle and thread will be needed to craft the yak leather in the same way as any other leather."), S("Player", "Thanks, Thakkrad."), A("end"))), Opt("No, thanks. I'll be off then.", l(S("Player", "No, thanks. I'll be off then."), A("end"))))),
    )

    /** Gear of a champion / Making yak-hide armor / Talking to Mawnis after making a full set of yak-hide */
    fun L1968(): List<N> = l(
        S("Mawnis Burowgar", "Have you completed your suit of yak armour?"),
        S("Player", "Thakkrad has helped me to complete the traditional armour of a Fremennik warrior."),
        S("Mawnis Burowgar", "Excellent news. Now you have just one more item to craft and I can appoint you as leader of my warband; then you may lead our raid against the trolls."),
        S("Mawnis Burowgar", "The final piece of traditional arms is a large Fremennik round shield."),
        S("Mawnis Burowgar", "With this you will be able to deflect the large rocks that some of the trolls like to throw at you."),
        S("Player", "How may this be crafted?"),
        S("Thakkrad Sigmundson", "You will need two arctic pine logs, a length of rope, some bronze nails and a hammer."),
        S("Thakkrad Sigmundson", "When you have all of these you should find the tree stump outside of my hut. You will be able to hammer together the shield."),
        S("Player", "Thank you. I shall return with a shield soon."),
        A("end"),
    )

    /** Gear of a champion / Making the Neitiznot shield / Talking to Mawnis before making the shield */
    fun L1981(): List<N> = l(
        S("Mawnis Burowgar", "Have you completed the final piece of your Fremennik garb?"),
        S("Player", "I have still to complete the traditional shield of a Fremennik warrior."),
        A("end"),
    )

    /** Gear of a champion / Making the Neitiznot shield / Crafting the shield */
    fun L1986(): List<N> = l(
        M("You make a Neitiznot shield."),
    )

    /** Gear of a champion / Swearing your oaths / Talking to Mawnis */
    fun L1990(): List<N> = l(
        S("Mawnis Burowgar", "Have you completed the final piece of your Fremennik garb?"),
        S("Player", "Fridleif has helped me to complete the traditional shield of the Fremennik warrior."),
        S("Mawnis Burowgar", "Excellent work, [Fremennik name]."),
        S("Mawnis Burowgar", "There is little more for me to say. You have proven your worth to my kinsmen and I, but I must continue with the traditions so..."),
        S("Mawnis Burowgar", "Do you, [Fremennik name], solemnly swear to uphold the virtues of courage and honour?"),
        S("Thakkrad Sigmundson", "Thakkrad whispers in your ear. Just repeat what I say."),
        S("Thakkrad Sigmundson", "'I, [Fremennik name], swear to uphold the virtues of courage and honour.'"),
        S("Player", "I [Fremennik name] swear to uphold the virtues of courage and honour."),
        S("Mawnis Burowgar", "Then it is done."),
        S("Mawnis Burowgar", "I hearby appoint [Fremennik name] as Champion of Neitiznot."),
        S("Fridleif Shieldson", "Praise be; may the blood of our ancestors flow strongly in our new Champion."),
        S("Thakkrad Sigmundson", "Welcome to the clan of Neitiznot; you shall be welcome in this township forever more."),
        S("Mawnis Burowgar", "You have made our township very proud today. We hope you continue to match up to our hopes in the quest which we have for you."),
        S("Mawnis Burowgar", "As my kinsmen have mentioned, there is a foul beast dwelling in the caves on the northernmost isle."),
        S("Mawnis Burowgar", "We ask that you lead our militia against this brute and return with the beast's head as proof of your heroism."),
        S("Fridleif Shieldson", "My guards have secured a foothold within the easternmost caves."),
        S("Fridleif Shieldson", "We have not seen Jatizso's militia yet, but some of my scouts have reported hearing distant fighting in the tunnels."),
        S("Player", "I shall make my way over to them now, so that we may defeat this foul Troll King."),
        S("Fridleif Shieldson", "You should head to the eastern end of the northern isle. You don't want to run in to Jatizso's troops now."),
        A("end"),
    )

    /** Gear of a champion / Swearing your oaths / Talking to Thakkrad */
    fun L2012(): List<N> = l(
        S("Thakkrad Sigmundson", "Fridleif's scouts have reported that the militia have entered the caves to the east of the northern isle. They are waiting for you to lead them in battle."),
        S("Player", "Thanks Thakkrad, i'm on my way there now."),
        A("end"),
    )

    /** Gear of a champion / Swearing your oaths / Talking to Fridleif */
    fun L2017(): List<N> = l(
        S("Fridleif Shieldson", "Our militia have entered the caves to the east of the northern isle."),
        S("Fridleif Shieldson", "You should hurry to meet them before they are discovered by the trolls. Make sure you go to the right cave entrance, otherwise you won't find them!"),
        S("Player", "Right, the eastern caves on the northern isle. Thanks Fridleif, I'm on my way there now."),
        A("end"),
    )

    /** Facing the trolls / Attempting to enter the western or central caves */
    fun L2024(): List<N> = l(
        M("Just inside the cave mouth lays the body of one of Jatizso's guards."),
        M("Maybe I should enter the caves to the east, so I can find Neitiznot's militia."),
    )

    /** Facing the trolls / Entering the eastern cave */
    fun L2028(): List<N> = l(
        S("Player", "Hmm. Left, right, then left again... I'm lost. Best I head toward the sound of the fighting."),
        S("Bork Sigmundson", "Hold your ground men!"),
        S("Honour guard", "The Champion had better arrive soon. We can't wait much longer!"),
        S("Bork Sigmundson", "[He/She] will be here soon. The Burgher trusts [Him/Her]. That's good enough for me."),
        S("Bork Sigmundson", "Sir, Champion [Fremennik name] has arrived! I knew [He/She] wouldn't let us down!"),
        S("Player", "It was a hard journey here. I trust you all made it here intact?"),
        S("Bork Sigmundson", "A little bruised but nothing a true Fremennik can't handle!"),
        S("Player", "Well said!"),
        S("Honour guard", "Our supplies are starting to run a little low; we should make our charge soon."),
        S("Honour guard", "Once you have helped to slay 10 trolls then you should be able to assault the Troll King."),
        S("Honour guard", "We will hold back the troll forces while you cross the bridge to the south of the cave."),
        S("Player", "I will find the Troll King there, correct?"),
        S("Bork Sigmundson", "Yes [sir/madam]! I have some supplies with me if you need them, but I only have a small amount left. We took a heavy toll getting here."),
        S("Player", "The fact you've saved any at all proves your bravery."),
        S("Bork Sigmundson", "Thank you [sir/madam]. We have food, Strength potions and Prayer potions to see us through this battle."),
        S("Bork Sigmundson", "A fine tale we will tell once you have claimed the beast's head."),
        S("Bork Sigmundson", "Men, follow [Fremennik name]'s orders."),
        S("Player", "Ready, men?"),
        O("Honour guard", "Aye Champion!."),
        O("Bork Sigmundson", "Aye [sir/madam]!"),
        S("Player", "Warriors, advance!"),
        O("Bork Sigmundson", "Charge!"),
        A("end"),
    )

    /** Facing the trolls / Talking to Bork */
    fun L2053(): List<N> = l(
        S("Player", "Bork! The battle rages on and we are strong, but I need supplies!"),
        S("Bork Sigmundson", "What do you need, brave [Fremennik name], [sir/madam]?"),
        Sel("Select an Option", listOf(Opt("Give me food, Bork!", l(S("Player", "Give me food, Bork!"), O("Player", "Give me food, Bork!"), S("Bork Sigmundson", "Here, take this tuna quickly, [sir/madam]!"), M("Bork Sigmundson hands you some Tuna."), A("end"))), Opt("I need Strength potions!", l(S("Player", "I need Strength potions."), O("Player", "I need Strength potions."), S("Bork Sigmundson", "Strength be with you, [Fremennik name]!"), M("Bork Sigmundson hands you some Strength potions."), A("end"))), Opt("I need Prayer potions!", l(S("Player", "I need Prayer potions."), O("Player", "I need Prayer potions."), S("Bork Sigmundson", "May the gods be with you [Fremennik name]!"), M("Bork Sigmundson hands you some Prayer potions."), A("end"))), Opt("I don't need anything.", l(S("Player", "I don't need anything."), A("end"))))),
    )

    /** Facing the trolls / Talking to Bork after claiming all supplies */
    fun L2079(): List<N> = l(
        S("Bork Sigmundson", "I've run out of supplies, [Fremennik name]! Only our bravery remains."),
        A("end"),
    )

    /** Facing the trolls / Talking to King Sorvott after the start of the battle */
    fun L2083(): List<N> = l(
        S("King Sorvott IV", "My guards will beat you to your goal yet."),
        S("King Sorvott IV", "The weakness of wood and leather will be bested by my steel and mithril; mark my words."),
        S("Player", "I sense defeat in your voice already, mighty King."),
        S("Player", "You and I both know that Burgher Burowgar's forces are better prepared and trained than your men."),
        S("King Sorvott IV", "Guards, prepare my gallows at once."),
        S("Thorkel Silkbeard", "I would be leaving now if I were you, [Fremennik name]."),
        S("Player", "I think you're right Thorkel, goodbye."),
        A("end"),
    )

    /** Facing the trolls / Trying to cross the bridge before killing 10 trolls */
    fun L2093(): List<N> = l(
        M("You have X more trolls to kill before you can kill the Troll King."),
        M("You have one more troll to kill before you can kill the Troll King."),
    )

    /** Facing the trolls / After defeating 10 trolls */
    fun L2097(): List<N> = l(
        M("You have defeated enough trolls to attack the King."),
    )

    /** Facing the trolls / Facing the Ice Troll King */
    fun L2100(): List<N> = l(
        O("Player", "What was that!"),
        O("Ice Troll King", "Gruurg!"),
        A("end"),
    )

    /** Returning victorious / Talking to King Sorvott */
    fun L2106(): List<N> = l(
        S("King Sorvott IV", "What are you doing in my court? Guards!"),
        S("Player", "I have come to inform you that you may recall your guards; the Troll King was slain by my hand."),
        S("King Sorvott IV", "Preposterous. Lies, I tell you, lies!"),
        S("Thorkel Silkbeard", "Yes, your majesty, of course your majesty."),
        S("King Sorvott IV", "Guards."),
        S("Player", "Guards! Where are your Guards?"),
        S("Player", "Oh. Are they still recovering from their defeat against the trolls?"),
        S("King Sorvott IV", "Outlander, leave me in peace before I am forced to bear arms against you myself."),
        S("Player", "Very well, your Highness, I leave you to contemplate this..."),
        S("Player", "Should you have approached me honestly and truthfully, rather than with lies and secrecy,"),
        S("Player", "then it could have been you holding the head of the Troll King aloft today."),
        S("King Sorvott IV", "Be gone with you. I have heard enough of your insults for one day."),
        S("Thorkel Silkbeard", "Thanks, [Fremennik name], you are the first person to stand up to the King's bullying in many a year. Maybe he has learnt something today?"),
        S("Player", "We can but hope Thorkel."),
        S("Thorkel Silkbeard", "Fare thee well brave warrior, fare thee well."),
        S("Hrafn", "Purrrrz! (One wishes the tuna-bearing outlander well. One would prefer for [him/her] to stay.)"),
        S("King Sorvott IV", "Useless, disloyal cat."),
        A("end"),
    )

    /** Returning victorious / Talking to Mord Gunnars */
    fun L2126(): List<N> = l(
        S("Mord Gunnars", "Hail the conquering hero!"),
        S("Player", "Heh. Thanks - I was pretty heroic even if I say so myself."),
        S("Mord Gunnars", "Is there anything I can do for you?"),
        A("above"),
    )

    /** Returning victorious / Talking to Thakkrad or Fridleif */
    fun L2132(): List<N> = l(
        S("Thakkrad Sigmundson/Fridleif Shieldson", "Congratulations on defeating the Troll King. I hope you have collected the fine rewards that the Burgher Mawnis Burowgar has for you."),
        A("end"),
    )

    /** Returning victorious / Returning to Mawnis victorious */
    fun L2136(): List<N> = l(
        S("Player", "I have returned victorious, Mawnis Burowgar."),
        C("Without the ice troll king head:", l(S("Fridleif Shieldson", "Do you bring proof of your victory?"), S("Player", "Nope."), S("Fridleif Shieldson", "You should bring proof to present to the Burgher."), A("end"))),
        C("With the ice troll king head:", l(S("Player", "I have returned victorious, Mawnis Burowgar."), S("Fridleif Shieldson", "Hail, Champion of Neitiznot."), S("Player", "I offer the beast's head as proof that I have completed your task, sir."), S("Mawnis Burowgar", "I thank you for bringing me this trophy, [Fremennik name], you have done much to bring honour to this isle."), B("You hold aloft the Troll King's head."), S("Player", "My thanks for the honour you have bestowed upon me, Mawnis Burowgar."), B("You hand the Troll King's head to Mawnis Burowgar."), S("Mawnis Burowgar", "As a mark of my gratitude for slaying my nemesis, the foul Troll King, I offer you my helm."), B("The Burgher hands you his crown."), S("Player", "I thank you for presenting me with such a finely crafted helm, sir."), S("Mawnis Burowgar", "It makes me proud to know that the helm of my ancestors will be worn in battle."), S("Mawnis Burowgar", "I thank you on behalf of all my Kinsmen, [Fremennik name]."), S("Fridleif Shieldson", "Praise be to our brave Champion."), S("Thakkrad Sigmundson", "Hail, Champion [Fremennik name]."), S("Mawnis Burowgar", "Thakkrad, I believe you have finished repairing the remaining bridge."), S("Thakkrad Sigmundson", "That I have sir, we should be able to mine 'runite' once again; now that I have repaired the north-eastern bridge."), S("Mawnis Burowgar", "Ah, so that is how we compete with the mineral wealth of Jatizso."), S("Mawnis Burowgar", "Indeed, the wealth of these isles may not be spread evenly, but we certainly make the most of what we have."), S("Player", "I look forward to any other tasks you may have for me in the future, Burgher Burowar."), S("Mawnis Burowgar", "My next task is to make peace with the King of Jatizso."), S("Player", "I do not think I can help you with that sire. I don't think King Sorvott is speaking with me anymore."), S("Mawnis Burowgar", "Ah, I see you too have angered King Sorvott IV."), S("Mawnis Burowgar", "Not to worry, I have my ways of pacifying the King."), S("Mawnis Burowgar", "Fare thee well, my Champion."), S("Fridleif Shieldson", "Fare thee well."), S("Player", "Fair thee well, kinsmen of Neitiznot."), A("Congratulations! Quest complete!"))),
    )

    /** Post-quest / Talking to Mawnis Burowgar */
    fun L2173(): List<N> = l(
        S("Mawnis Burowgar", "I am proud that the helm of my ancestors will be worn in battle. I thank you on behalf of all my kinsmen, [Fremennik name]."),
        Sel("Select an Option", listOf(Opt("I thank you again for presenting me with such a helm.", l(S("Player", "I thank you again for presenting me with such a helm."), A("end"))), Opt("Have you got any more of those helms?", l(S("Player", "Have you got any more of those helms?"), C("If the player does not have any helms of Neitiznot in their inventory or bank:", l(S("Mawnis Burowgar", "What, the priceless heirloom that I gave to you as a sign of my trust and gratitude?"), S("Player", "Err yes, that one. I may have mislaid it."), S("Mawnis Burowgar", "It's a good job I have alert and loyal men who notice when such a precious item is left laying around, and who pick it up."), S("Mawnis Burowgar", "I'm afraid I'm going to have to charge you a 50,000 coin handling cost."), A("continue"))), C("If the player does have a helm of Neitiznot in their inventory or bank:", l(S("Mawnis Burowgar", "Well, yes, I do. But I'm going to have to charge you 50,000 coins - these are precious, you know!"), A("continue"))), C("If the player doesn't have 50,000 coins in their inventory:", l(S("Player", "I don't have that much money on me."), S("Mawnis Burowgar", "Well, come back when you do."), A("end"))), Sel("Select an Option", listOf(Opt("Very well, I accept.", l(S("Player", "Very well, I accept."), A("Reclaim interface opens"), C("If buying 1 helm:", l(B("The Burgher hands you his helm."), A("end"))), C("If buying more than 1 helm:", l(B("The Burgher hands you [number] helms."), A("end"))))), Opt("I don't think I can afford that, sorry.", l(S("Player", "I don't think I can afford that, sorry."), S("Mawnis Burowgar", "Well, come back when you can."), A("end"))))))))),
    )

    /** Post-quest / Talking to King Sorvott */
    fun L2209(): List<N> = l(
        S("King Sorvott IV", "What are you doing in my court? Guards!"),
        S("Player", "I have come to inform you that you may recall your guards; the Troll King was slain by my hand."),
        S("King Sorvott IV", "Preposterous. Lies, I tell you, lies!"),
        S("Thorkel Silkbeard", "Yes, your majesty, of course your majesty."),
        S("King Sorvott IV", "Guards."),
        S("Player", "Guards! Where are your Guards?"),
        S("Player", "Oh. Are they still recovering from their defeat against the trolls?"),
        S("King Sorvott IV", "Outlander, leave me in peace before I am forced to bear arms against you myself."),
        S("Player", "Very well, your Highness, I leave you to contemplate this..."),
        S("Player", "Should you have approached me honestly and truthfully, rather than with lies and secrecy,"),
        S("Player", "then it could have been you holding the head of the Troll King aloft today."),
        S("King Sorvott IV", "Be gone with you. I have heard enough of your insults for one day."),
        S("Thorkel Silkbeard", "Thanks, [Fremennik name], you are the first person to stand up to the King's bullying in many a year. Maybe he has learnt something today?"),
        A("end"),
    )

    /** Post-quest / Talking to Trogen or Kjedelig */
    fun L2225(): List<N> = l(
        S("Trogen Konungarde/Kjedelig Uppsen", "Ho, [Fremennik name]! The brave warrior returns!"),
        S("Player", "It was a hard-fought battle, but we Fremennik prevailed!"),
        S("Trogen Konungarde/Kjedelig Uppsen", "I expect we'll be hearing songs about the 'Slayer of the Troll King' for many years to come."),
        S("Player", "It would be an honour to be remembered in such a way! Thanks."),
        A("end"),
    )

    /** Post-quest / Talking to Thakkrad */
    fun L2232(): List<N> = l(
        S("Thakkrad Sigmundson", "Thank you for leading the Burgher's militia against the Troll King."),
        S("Thakkrad Sigmundson", "Now that the trolls are leaderless I have repaired the bridge to the central isle for you as best I can."),
        S("Player", "Thanks Thakkrad. Does that mean I have access to the runite ores on that island?"),
        S("Thakkrad Sigmundson", "Yes, you should be able to mine runite there if you wish."),
        A("end"),
    )

    /** Post-quest / Talking to Fridleif */
    fun L2239(): List<N> = l(
        S("Fridleif Shieldson", "Congratulations, Champion [Fremennik name]. Thank you for defeating the Troll King."),
        A("end"),
    )

    /** Chest (Jester costume) */
    fun L9000(): List<N> = l(
        Sel("Select an Option", listOf(Opt("Take the jester's hat.", l(B("You take the jester's hat. It's pointy."), A("other"))), Opt("Take the jester's top.", l(B("You take the jester's top. It's top."), A("other"))), Opt("Take the jester's tights.", l(B("You take the jester's tights. They're tight."), A("other"))), Opt("Take the jester's boots.", l(B("You take the jester's boots. They're, err, booty!"), A("other"))))),
    )

}
