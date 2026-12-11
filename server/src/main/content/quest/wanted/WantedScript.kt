package content.quest.wanted

/** Generated from the Wanted! transcript (archive/online/osrs/transcripts-quests); one function per section. */
@Suppress("FunctionName")
object WantedScript {
    private fun l(vararg n: N): List<N> = n.toList()

    /** Starting off */
    fun L6(): List<N> = l(
        S("Sir Tiffy Cashien", "What ho, [sirrah/milady]. Jolly good show on the old training grounds thingy, what?"),
        Sel("Select an option", listOf(Opt("Do you have any jobs for me yet?", l(S("Player", "Do you have any jobs for me yet?"), S("Sir Tiffy Cashien", "Well old [boy/gal/bean], looking at the old dossier we have on you here there seems to be a tiny problem, what?"), S("Player", "Problem? What problem? Er...  and you have a dossier on me???"), S("Sir Tiffy Cashien", "Well OF COURSE we have a dossier on you! We have a dossier on EVERYONE! It's our job, dontchaknow!"), S("Player", "Um... okay... So what's the problem?"), S("Sir Tiffy Cashien", "Well now, seems we made a tiny blunder when we first contacted you to join the Temple Knights, what?"), S("Sir Tiffy Cashien", "Entirely our own fault, could have been avoided and all that, but bit of a show-stopper, what?"), S("Player", "What is?"), S("Sir Tiffy Cashien", "Well old [boy/gal/bean], here's the thing; Only members of the White Knights may join the Temple Knights. By ancient decree, dontchaknow."), S("Player", "What? But I am a member of the White Knights! I went and did that stuff with the cabbage and the potion!"), S("Player", "And I've already done your stupid little mind test thing! You can't get rid of me that easily!"), S("Sir Tiffy Cashien", "Calm yourself down old [boy/gal/bean]... We have no intention of 'getting rid of you', we are very keen on seeing you join us..."), S("Player", "Then what's the problem?"), S("Sir Tiffy Cashien", "Well, it's like this: Although you have performed a mission on behalf of the White Knights, you were never actually working for them."), S("Sir Tiffy Cashien", "As I say, when our order was founded, we were expected to take the best of the best, and it was assumed that anyone worth having on the team would have been a White Knight already, what?"), S("Sir Tiffy Cashien", "Sadly, this is not the case anymore, and the fact that you have to serve as a Squire to a White Knight for a minimum period of five years before you can actually become one tends to put the more short-attention"), S("Sir Tiffy Cashien", "spanned adventurers off joining, what?"), S("Player", "You want me to be a squire for five years?!?!"), S("Sir Tiffy Cashien", "Haw Haw Haw! No, no, goodness me, no!"), S("Sir Tiffy Cashien", "Five years is a very long period of time nowadays - ANYTHING could happen in that time, and we need capable heroes like yourself as soon as possible."), S("Sir Tiffy Cashien", "No, I had a bit of a chat with Sir Vey, and we came up with... A different solution to the problem. Assuming you're still interested of course."), Sel("Start the Wanted! quest?", listOf(Opt("Yes.", l(S("Player", "I'm still up for joining the Temple Knights, I just don't really feel like spending five years running around shining peoples boots for them."), S("Sir Tiffy Cashien", "Haw Haw Haw!"), S("Sir Tiffy Cashien", "I quite understand, what? No, don't worry, we were doing a little research into the White Knight Charter, and found an interesting loophole, what?"), S("Player", "Loophole? What kind of loophole?"), S("Sir Tiffy Cashien", "Well, you don't need to worry about the details, you just do as I tell you and it will all work out for us both, what?"), S("Player", "I guess... I don't really like blindly following orders though..."), Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(A("below"))), Opt("Ask about buying armour", l()), Opt("Can I switch respawns, please?", l()))))), Opt("No.", l(S("Player", "No, to be honest I'm getting sick of all these excuses and procrastination. Plus being an inititiate was nowhere near as fun as I thought it would be."), S("Player", "I'd rather just go off by myself and kill stuff for cash."), S("Sir Tiffy Cashien", "Well, sorry to hear you say that old [boy/gal/bean], but I can't hold it against you."), S("Sir Tiffy Cashien", "You will of course still be entitled to all that we can provide you with at an initiate level, but sadly you will never advance beyond that in our order. Was there anything you wanted?"), Sel("Select an option", listOf(Opt("Can I buy some armour?", l()), Opt("Can I switch respawns please?", l()), Opt("Goodbye.", l()))))))))))),
    )

    /** Starting off / Continuing the dialogue */
    fun L53(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "So what exactly do you want me to do?"), S("Sir Tiffy Cashien", "Well now, it's really very simple. I want you to go to Sir Amik, tell him that you have decided to not join the Temple Knights, and that you have decided to become a White Knight instead."), S("Sir Tiffy Cashien", "He will then offer you to join as a squire; You will then decline his offer, and ask if you can be deputised instead."), S("Player", "Okaaaay...."), S("Sir Tiffy Cashien", "If you run into any problems with that, come and see me."), Sel("Select an option", listOf(Opt("How will all that help?", l(S("Player", "I don't exactly understand how that will help me become a White Knight..."), S("Sir Tiffy Cashien", "Ah, your curiosity does you credit old [boy/gal/bean]! Let me tell you a little history lesson;"), S("Sir Tiffy Cashien", "Many centuries ago, the founders of the White Knights realised that in times of crisis, a long waiting period for new Knights could be disastrous for the kingdom, so they added a clause to the founding charter that would"), S("Sir Tiffy Cashien", "allow any citizen who has performed an act in the name of the White Knights to become deputised on a purely temporary basis to a full-fledged White Knight."), S("Player", "So how does that affect me?"), S("Sir Tiffy Cashien", "Well now, your actions in the Black Knights' Fortress on behalf of the White Knights make you eligible to be deputised."), S("Player", "But if that's only temporary, and I have to be a 'proper' White Knight to then become a Temple Knight, doesn't that mean that I am still going to have to squire for Amik for five years?"), S("Sir Tiffy Cashien", "Ah, well this is where the beauty of the plan lies, dontchaknow?"), S("Sir Tiffy Cashien", "Once you have been deputised, for the time that you are still working for their order, you are subject to all of the same rules and regulations that normal White Knights are, which means you are also eligible for"), S("Sir Tiffy Cashien", "battlefield promotions."), S("Player", "I... don't understand..."), S("Sir Tiffy Cashien", "Let me put it like this; As a deputy you will be considered the lowest possible rank of White Knight, and may be removed entirely from their order at a whim."), S("Sir Tiffy Cashien", "However, should you achieve some great feat while serving as a White Knight that you would be eligible for a promotion from, then by their own rules you would then have to be raised to a higher level within their"), S("Sir Tiffy Cashien", "order, and it would therefore become impossible to remove your rank, or make you no longer a deputy."), S("Player", "So I get to be a White Knight without having to do five years of pointless busywork?"), S("Sir Tiffy Cashien", "Indeed. We Temple Knights have our reputation for a reason, dontchaknow?"), S("Player", "Okay, I guess that makes sense... But we're not in a time of crisis, so doesn't that mean I won't actually get deputised?"), S("Sir Tiffy Cashien", "Ah, do not concern yourself with THAT old [boy/gal/bean]; Crisis is such a subjective term, and as you will find out when you join us fully in the Temple Knights, there is always some potential crisis or other brewing."), S("Sir Tiffy Cashien", "If we weren't as good at our jobs as we were, almost every day would be a day of crisis!"), S("Sir Tiffy Cashien", "All we really need to do is allow the old White Knights to handle a problem that we would normally deal with, and that should be a sufficient crisis to allow you to be deputised, dontchaknow."), A("other"))), Opt("Do I really have to quit the Temple Knights?", l(S("Player", "But... Do I really need to quit the Temple Knights?"), S("Player", "You seem pretty cool, and I really like the armour..."), S("Sir Tiffy Cashien", "Haw Haw Haw!"), S("Sir Tiffy Cashien", "No, not at all, this is merely a ruse; Sir Amik knows full well that his authority over our organisation is limited, so he will not deputise you unless he thinks that you are entirely unaffiliated with us."), S("Sir Tiffy Cashien", "You are simply going to tell him that you have decided not to join us so that he will in turn deputise you to join the White Knights! We of course still want you to join us, it is just a"), S("Sir Tiffy Cashien", "little... misdirection."), A("other"))), Opt("What am I supposed to be doing again?", l(Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "What am I supposed to be doing again?"), S("Sir Tiffy Cashien", "You are to go to Sir Amik Varze, leader of the White Knights of Falador, and are to tell him that you have decided not to join the Temple Knights."), S("Sir Tiffy Cashien", "We will send him a messenger confirming this. He will offer you the opportunity to become his squire, you are to decline, and ask if you can be deputised instead."), S("Sir Tiffy Cashien", "If you run into any problems with that, you are then to come and see me for further advice."), S("Sir Tiffy Cashien", "Understood?"), S("Player", "Um, yeah, I think so..."), A("end"))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))))))))))),
    )

    /** Falador Castle: First visit to Sir Amik */
    fun L105(): List<N> = l(
        S("Player", "Hello Sir Amik."),
        S("Sir Amik Varze", "Hello, friend!"),
        C("If the player has not asked Tiffy about his plan:", l(S("Sir Amik Varze", "Well, I did have something you may have been interested in, but I've been given orders not to approach you for trivial matters now that you are a member of the Temple Knights."), S("Player", "Aaaaawwwww..."), A("end"))),
        S("Player", "Got any jobs for me to do today?"),
        S("Sir Amik Varze", "Well, I did have something you may have been interested in, but I've been given orders not to-"),
        S("Player", "Can I just stop you right there?"),
        S("Player", "I am no longer a member of the Temple Knights, I have entirely renounced my application because after many hours of soul searching I have come to the conclusion that I desperately want to become a White"),
        S("Player", "Knight instead!"),
        C("If the player is wearing Initiate Armour:", l(S("Sir Amik Varze", "You don't want to be a Temple Knight anymore?"), S("Player", "That is correct, yes."), S("Sir Amik Varze", "But you are wearing their armour!"), S("Player", "So? Did you hear me bad mouth the armour? The armour is cool, I keep the armour!"), A("continues"))),
        S("Sir Amik Varze", "I'm not sure I understand... You wish to desert the Temple Knights in favour of my own humble White Knights?"),
        S("Player", "Absolutely!"),
        S("Player", "And this is definitely not some kind of elaborate hoax to get my application processed faster."),
        S("Sir Amik Varze", "I'm sorry, did you say something just then?"),
        S("Player", "No... Not if you didn't hear it..."),
        S("Sir Amik Varze", "... Well anyway, for the fine work you achieved at that incident in the Black Knights Fortress, I would be honoured to accept you as my Squire."),
        S("Sir Amik Varze", "So what do you say?"),
        Sel("Select an option", listOf(Opt("What does being a Squire entail?", l(S("Player", "So what exactly does being a squire consist of, then?"), S("Sir Amik Varze", "You will spend the next five years of your life running various errands for me."), S("Sir Amik Varze", "If I consider you to have done a more than adequate job of this, then I will begin to consider possibly moving your name forwards to becoming a full-fledged member of the Order of the White Knights."), S("Player", "So... No killing stuff for you, or anything fun like that...?"), S("Sir Amik Varze", "Not as such, no. Unless you consider killing time by running errands fun...?"), S("Player", "Well, erm..."), S("Sir Amik Varze", "So what say you [player name]? Spend five long years of your life doing pointless busywork without pay for me, on the off chance that at some point in the future I may put your name forward"), S("Sir Amik Varze", "as a novice White Knight?"), A("other"))), Opt("Yes please!", l(S("Player", "Yes please! I would LOVE to be your squire!"), S("Player", "Wait... Didn't Sir Tiffy tell me to decline...?"), S("Player", "Nah, Squire me up, Amik!"), S("Sir Amik Varze", "As you wish, from this day forth you are my Squire!"), A("end"))), Opt("No, not right now...", l(S("Player", "Um... As tempting an offer as that sounds Sir Amik, I am really not a fan of waiting around..."), S("Player", "Now, I heard from some completely random stranger that was definitely not Sir Tiffy Cashien as part of an elaborate ruse to fast track my application into the White Knights, that I could be deputised directly as a"), S("Player", "White Knight, and entirely bypass that whole boring waiting for five years thing..."), S("Sir Amik Varze", "That is entirely correct [player name], but I have no idea where you may have heard that, for it is a secret guarded only to members of our order!"), S("Player", "Right. Well anyway, can I do that instead?"), S("Sir Amik Varze", "Well, a fine adventurer such as yourself would be a perfect candidate as a deputy in my eyes, but fortunately this can only be done in a time of crisis, and all is currently well."), S("Player", "All is well, huh? I'll be right back, I just have to go and ask..."), S("Player", "nobody in particular if they can organise... nothing at all to happen."), S("Sir Amik Varze", "You are a strange one [player name]..."), A("end"))))),
    )

    /** Falador Castle: First visit to Sir Amik / Talking to Sir Amik after refusing to become his squire */
    fun L159(): List<N> = l(
        S("Player", "Hello Sir Amik."),
        S("Sir Amik Varze", "Hello, friend!"),
        S("Player", "Got any jobs for me to do today?"),
        S("Sir Amik Varze", "Only to become my Squire. Do you wish to become my squire?"),
        S("Player", "No, not really. So there isn't a crisis yet?"),
        S("Sir Amik Varze", "Thank Saradomin, no! We have not had a crisis for many years now!"),
        S("Player", "Right. Well, I'll go and see if Tiffy can fix that for me then."),
        S("Player", "Er, I mean: How fortunate for us all that nothing terrible has happened or is conveniently about to happen."),
        S("Sir Amik Varze", "Indeed!"),
        A("end"),
    )

    /** Falador Castle: First visit to Sir Amik / Talking to Sir Amik after becoming his squire */
    fun L171(): List<N> = l(
        S("Player", "Hello Sir Amik."),
        S("Sir Amik Varze", "Hello, friend!"),
        S("Player", "So do you have any squiring for me today Amik?"),
        S("Sir Amik Varze", "Yes, yes in fact I do. I would like you to bring me an Asgarnian Ale."),
        S("Sir Amik Varze", "No matured Ale, no other brand, simply an Asgarnian Ale."),
        S("Player", "Okay boss."),
        S("Sir Amik Varze", "That is 'Sir Amik' or 'My Liege' – not 'Boss'."),
        S("Player", "Gotcha, boss."),
        A("end"),
    )

    /** Falador Castle: First visit to Sir Amik / Returning with Asgarnian Ale */
    fun L182(): List<N> = l(
        S("Player", "Hello Sir. Amik"),
        S("Sir Amik Varze", "Hello Friend"),
        S("Player", "Hi boss."),
        S("Sir Amik Varze", "Call me Sir Amik, or liege."),
        S("Player", "Sure thing, boss. I brought you a beer."),
        S("Player", "Anything else you want boss?"),
        S("Sir Amik Varze", "Well, another Asgarnian Ale would be greatly appreciated. And stop calling me Boss."),
        S("Player", "Sure thing boss!"),
        A("end"),
    )

    /** Falador Park: The Crisis / Talking to Sir Tiffy after agreeing to be Amik's Squire */
    fun L194(): List<N> = l(
        S("Player", "I did it Tiffy! I became Sir Amik's squire!"),
        S("Player", "That means in just five short years I can be a White Knight!"),
        S("Sir Tiffy Cashien", "...What? I told you to decline!"),
        S("Player", "Yeeeesssssss.... But I thought it would be more fun to do this?"),
        S("Sir Tiffy Cashien", "*sigh* This is a less than illustrious start to your career with us [player name]."),
        S("Sir Tiffy Cashien", "Never mind, all is not lost, I have sent word to Amik that a dangerous criminal we once thought exiled is on the loose again, and that he should send all available White Knights to confront him."),
        S("Sir Tiffy Cashien", "This should give him enough of a scare to deputise you immediately."),
        S("Sir Tiffy Cashien", "Go and speak to Amik again, and then immediately come back here, we will need to prepare you for your mission."),
        A("end"),
    )

    /** Falador Park: The Crisis / Talking to Sir Tiffy after declining to be Amik's Squire */
    fun L205(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "Hello again Tiffy. I've just spoken to Amik, and he says he's fine for me to be deputised as a White Knight, there just needs to be a crisis first."), S("Player", "I assume you can arrange a small crisis for me?"), S("Sir Tiffy Cashien", "Haw Haw Haw, fitting right in with the Temple Knight way of thinking, what?"), S("Sir Tiffy Cashien", "Well, as a matter of fact, I will not have to organise anything, there is a particularly vicious and dangerous criminal currently at loose!"), S("Sir Tiffy Cashien", "I have already notified Sir Amik through the usual channels, so just go and speak to him quickly, then pop back here and we'll get you equipped for the hunt, what?"), S("Player", "You know... Is all this back and forth strictly necessary?"), S("Player", "I don't mean to sound ungrateful for the help you're giving me here, but you could have just got this sorted out before sending me off there in the first place!"), S("Sir Tiffy Cashien", "Ah, yes, well most awfully sorry about all the running around you've been doing old bean, but when it comes to our line of work, sometimes the indirect route is the best, what?"), S("Player", "I don't understand...?"), S("Player", "And stop calling me bean! I am not a vegetable, I am a human bean, er, being!"), S("Sir Tiffy Cashien", "Awfully sorry dear heart, it's just a term of affection, what? Anyway..."), S("Sir Tiffy Cashien", "This criminal is a very dangerous fellow, and has some very dangerous friends."), S("Sir Tiffy Cashien", "If he has no reason to suspect you to be working for us, then he will be a little sloppier than he otherwise might be, because he will just assume you to be one of those stupid White Knights."), S("Sir Tiffy Cashien", "We want this man caught, for the good of the country, and if we need to fool a few people into thinking you're nothing to do with us, and you have to do a little extra walking, then that's what is going to happen, what?"), S("Player", "I guess... But this spy stuff is a lot more boring than it sounded at first..."), A("end"))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))),
    )

    /** Falador Park: The Crisis / Talking to Sir Tiffy before revisiting Sir Amik */
    fun L227(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "Hi Tiffy. What am I supposed to be doing again?"), S("Sir Tiffy Cashien", "Go and report to Sir Amik for 'orders'. You will be unsurprised to find out he will now be prepared to deputise you."), S("Sir Tiffy Cashien", "After you have spoken to him return here immediately, your life will be at risk without our assistance, and we don't want you dying on your first mission for us, what?"), A("end"))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))),
    )

    /** Falador Castle: Second visit to Sir Amik */
    fun L237(): List<N> = l(
        S("Player", "Hello Sir Amik."),
        S("Sir Amik Varze", "Hello, friend!"),
        S("Sir Amik Varze", "Thank Saradomin you have come back here!"),
        S("Sir Amik Varze", "We have received word from one of our scouts that the evil Solus Dellagar has returned to Asgarnia!"),
        S("Sir Amik Varze", "What is worse, it seems he is in possession of dangerous new magics that we are powerless against!"),
        S("Sir Amik Varze", "Please, I implore you in the name of all that is holy, assist us in banishing him from our kingdom once more!"),
        S("Sir Amik Varze", "I cannot bear to think of the troubles he may bring us..."),
        Sel("Select an option", listOf(Opt("Who is Solus?", l(S("Player", "Solus Dellagar? Who - or what - is that?"), S("Sir Amik Varze", "You have not heard of the infamous murder-mage? He terrorised these lands many years past, thinking himself above the law with his powerful enchantments, but the White Knights finally managed to bring him to"), S("Sir Amik Varze", "justice and he was permanently exiled."), S("Player", "Exiled? Why didn't you just kill him? Or, you know, imprison him or whatever?"), S("Sir Amik Varze", "Kill an unarmed foe? That is not the way of Saradomin, nor of the White Knights."), S("Sir Amik Varze", "As for imprisonment... Solus is a highly dangerous man not just because of his mastery of the magical arts, but for his uncanny resourcefulness."), S("Sir Amik Varze", "To tell you the truth, I fear that I would be unable to guarantee his captivity in any holding cell belonging to us..."), S("Player", "So if you can't imprison him, and exile obviously didn't work, you want me to kill him?"), S("Sir Amik Varze", "I did not say that. I did not say that at all. That is against all of our codes of honour."), S("Sir Amik Varze", "However, should you find yourself in combat with him, and there is no other way, then perhaps for him to die would be best for us all."), S("Sir Amik Varze", "You understand me, [player name]?"), S("Player", "Oh yes. You've made yourself very clear."), S("Sir Amik Varze", "So will you aid us in this fight?"), A("other"))), Opt("What will I get for helping?", l(S("Player", "So what will I get if I help you out against this, er, solus doolalala guy then?"), S("Sir Amik Varze", "Why, you will help keep Asgarnia free of malicious influence, and perform a good deed in the name of King Vallance and of the White Knights!"), S("Player", "Yes, yes I see. So... No monetary compensation or other actual reward then?"), S("Sir Amik Varze", "As Saradomin has told us, 'a good deed is its own reward'."), S("Player", "So I don't actually get anything out of this then?"), S("Sir Amik Varze", "Nothing tangible, no, but you will be deputized to act as a White Knight, and you will feel a warm glow inside of having done the right thing."), S("Player", "But you can't buy things with a warm glow..."), S("Sir Amik Varze", "So what say you [player name]? Fight with honour in the name of the White Knights against the terrible Solus?"), A("other"))), Opt("Sure, I'll help you!", l(S("Player", "Hey, there's nothing I like more than fighting! Deputise me up, and I'll go get this guy for you!"), S("Sir Amik Varze", "Very well then; In the name of King Valence, and for the honour of Saradomin, I now pronounce you a fully deputised White Knight."), S("Sir Amik Varze", "May honour and glory follow you in every action."), S("Player", "So where should I start looking for this Solus guy anyway?"), S("Sir Amik Varze", "I haven't the faintest idea. Good luck!"), A("end"))), Opt("I don't feel like helping you right now.", l(S("Player", "A scary mage huh? Sounds like I could get KILLED!"), S("Player", "Forget that, and forget you! No way am I risking my neck unless there's a big fat reward on the table for it!"), S("Player", "And sometimes not even then..."), S("Sir Amik Varze", "It is a tragedy to hear you speak so, but we must trust in our valour and the wisdom of Saradomin to protect us from this evil man if we cannot enlist help against him."), A("end"))))),
    )

    /** Falador Castle: Second visit to Sir Amik / Talking to Sir Amik after agreeing to go after Solus */
    fun L285(): List<N> = l(
        S("Player", "Hello Sir Amik."),
        S("Sir Amik Varze", "Hello, friend!"),
        S("Sir Amik Varze", "[player name]... Solus Dellagar is still loose... Please, for the safety of my lands you must find him immediately..."),
        S("Player", "Any hints on where he might be?"),
        S("Sir Amik Varze", "We have no idea where he might be now... His magic is too powerful for us, I do not know how to stop him..."),
        S("Player", "Hum. I wonder if Sir Tiffy might be able to help?"),
        A("end"),
    )

    /** Falador Park: Mission details */
    fun L294(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "Tiffy, it worked exactly to plan! Sir Amik deputised me to take care of this Solus Doolally dude, so let's go get him!"), S("Sir Tiffy Cashien", "His name is Solus Dellagar, and honestly, he is one of the most dangerous men in Gielinor."), S("Sir Tiffy Cashien", "Not only is he extremely adept at magic, he is also quite prepared to use that magic at a moments notice, because he is quite, quite mad."), S("Player", "So... Dragonhide armour and an elemental shield and I'm laughing?"), S("Sir Tiffy Cashien", "No, no, no. Listen to me [boy/girl/kid]; You are under NO CIRCUMSTANCES to engage him directly in combat!"), S("Sir Tiffy Cashien", "You are to act as our agent and track him down, when you have managed to corner him somewhere then we will send in a field recovery team directly to take him away without incident."), S("Sir Tiffy Cashien", "I cannot stress this enough; You are to observe and locate, you are NOT to enter a combat situation!"), S("Player", "Riiiiight... So I'm just going to scout him out for you then."), S("Player", "Any tips on how to find him?"), S("Sir Tiffy Cashien", "Well old bean, we will need to equip you for the task, but you'll need to get something for me first, what?"), S("Player", "What kind of stuff?"), S("Sir Tiffy Cashien", "Well, we teach our operatives the value of their equipment by making them pay for it, what?"), S("Sir Tiffy Cashien", "You have two choices here, you can either give me cash directly, and I will hand it over, or you can bring me the raw materials and I will make you one."), Sel("What would you like to do?", listOf(Opt("Buy One", l(C("If the player does not have enough inventory space:", l(S("Sir Tiffy Cashien", "Well we in the Temple Knights have some specific equipment for situations such as this dontchaknow, but you'll need to free up some inventory space first!"), A("end"))), C("If the player has enough inventory space and enough money:", l(S("Sir Tiffy Cashien", "It's 10,000 coins for the Temple Knight Communication Orb. You have that kind of money with you?"), Sel("Select an option", listOf(Opt("YES", l(S("Player", "Oh yeah, I got your money."), S("Sir Tiffy Cashien", "Then you wish to purchase a Temple Knight Communication Orb?"), Sel("Select an option", listOf(Opt("YES", l(S("Sir Tiffy Cashien", "Here, take this Communications Orb, or 'CommOrb' for short."), S("Sir Tiffy Cashien", "It is a precise magical mechanism that we can use to track him, by sending data of the surrounding area back to one of our information operatives at the Temple Knight headquarters."), S("Sir Tiffy Cashien", "Your information operative is known as Savant, I suggest you contact them using your CommOrb at your earliest convenience."), S("Sir Tiffy Cashien", "They will be able to send you any useful data about Solus directly through it for your perusal, dontchaknow."), S("Player", "Okay, thanks Tiffy!"), A("end"))), Opt("NO", l(S("Player", "Actually, no thanks."), S("Sir Tiffy Cashien", "As you wish, what?"), A("end"))))))), Opt("NO", l(S("Player", "I don't have that kind of money with me..."), S("Sir Tiffy Cashien", "Perhaps you would like to just bring me the components of it then, what?"), S("Sir Tiffy Cashien", "Bring me one Law Rune, one Slayer Gem and one piece of Molten Glass and I will make you a Communication Orb."), C("If the player has one of the items needed:", l(S("Player", "Can I give you the components I have with me now?"), S("Sir Tiffy Cashien", "Heavens, kid! I am not a pawn shop, to be holding bits and pieces for you while you go off and do something else!"), S("Sir Tiffy Cashien", "No, no you bring me all three components at the same time, what?"), S("Player", "Okay Tiffy."))), A("end"))))))))), Opt("Have One Made", l(C("If the player doesn't have the materials:", l(S("Sir Tiffy Cashien", "Bring me one Law Rune, one Slayer Gem and one piece of Molten Glass and I will make you a Communication Orb."))), C("If the player has one of the items needed:", l(S("Player", "Can I give you the components I have with me now?"), S("Sir Tiffy Cashien", "Heavens, boy! I am not a pawn shop, to be holding bits and pieces for you while you go off and do something else!"), S("Sir Tiffy Cashien", "No, no you bring me all three components at the same time, what?"))), C("If the player has all the materials:", l(S("Player", "I have all three components for you to make me a Communication Orb out of now Tiffy."), S("Sir Tiffy Cashien", "Excellent! You wish me to make you one now then, what?"), Sel("Select an option", listOf(Opt("Yes", l(A("above"))), Opt("No", l(S("Player", "Actually, no thanks."), S("Sir Tiffy Cashien", "As you wish, what?"), A("end"))))))))))))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))),
    )

    /** Falador Park: Mission details / Talking to Tiffy after being told what you need for the Communication Orb but before making it */
    fun L362(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l()))),
        S("Sir Tiffy Cashien", "It's 10,000 coins for the Temple Knight Communication Orb. You have that kind of money with you?"),
        Sel("Select an option", listOf(Opt("YES", l(A("above"))), Opt("NO", l(A("above"))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))),
    )

    /** Falador Park: Mission details / Talking to Tiffy before using the Communication Orb */
    fun L374(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "Hi Tiffy. What am I supposed to be doing again?"), S("Sir Tiffy Cashien", "You are hunting for Solus Dellagar, the evil criminal mastermind."), S("Sir Tiffy Cashien", "I suggest you contact Savant through your CommOrb and see if she can send you any relevant information about your assignment."), A("end"))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))),
    )

    /** Falador Park: Mission details / Claiming another Communication Orb from Tiffy */
    fun L384(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "Hey Tiffy, I lost my CommOrb..."), S("Sir Tiffy Cashien", "Very careless of you, what? Here, take another, but be careful of this one!"), A("above"))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))),
    )

    /** Falador Park: Mission details / Contacting Savant */
    fun L393(): List<N> = l(
        S("Player", "Hello...?"),
        S("Savant", "Well, hello! You must be [player name]? Sir Tiffy told me to expect you to call in on this frequency!"),
        S("Savant", "So what do you think? Pretty nifty little piece of kit this crystal, huh?"),
        S("Player", "Yeah, it must be very useful."),
        S("Savant", "Oh, trust me you'll find out exactly how useful! Now, was there something you wanted?"),
        Sel("What would you like to ask about?", listOf(Opt("Current Assignment", l(S("Player", "Hi Savant! I was wondering if you could give me details on my current assignment?"), S("Savant", "Okaaaaay... Bringing up your current assignment details..."), S("Savant", "Oh! You're chasing Solus Dellagar?"), S("Player", "Oh yeah! So any information you can give me?"), S("Savant", "Listen [player name]. Solus is an incredibly dangerous criminal, and I don't think his grasp on reality is too tight, if you understand what I'm saying."), S("Savant", "You really need to take care with this one. I'm amazed you got an assignment as tough as this one as a first assignment to be honest!"), S("Player", "So, how would you suggest I go about finding him?"), S("Savant", "Well, this CommOrb can use the scan function to find him, but its range is very limited."), S("Player", "So I have to just wander around the place looking for him?"), S("Savant", "No, that would take far too long... Listen, I am going to transfer all information on Solus that we currently have to your CommOrb."), S("Savant", "You should be able to find a hint of where to find him by examining it."), S("Savant", "The Library tells me that we have two visual recordings from SpyOrbs available to you, as well as a standard dossier."), S("Savant", "I would suggest the people that the SpyOrbs were observing, when they picked up records of Solus, would be a good place to start your investigation."), S("Player", "Who are these people then?"), S("Savant", "Okay, just checking now..."), S("Savant", "Record one is from a routine monitoring of Lord Daquarius."), S("Savant", "In case you haven't heard of him, he is the leader of the Kinshra, also known as the Black Knights."), S("Savant", "As a major enemy of the White Knights we have had him under observation for some time now, so it was pretty lucky that Solus decided to visit him."), S("Player", "So where would I find this Lord Daquarius?"), S("Savant", "He has a secret Black Knight training ground deep in the heart of Taverley dungeon, along with holding facilities for prisoners who they wish to interrogate later."), S("Savant", "He is almost certain to be found thereabouts."), S("Player", "And what is Record 2 about?"), S("Savant", "Just checking... Ah yes."), S("Savant", "This shady fellow is a member of the Zamorakian Magical Institute."), S("Savant", "We suspect them to be the group responsible for destroying the Wizards Tower all of those years ago, as well as other more recent acts of sabotage."), S("Savant", "We also suspect that they have been responsible for a number of thefts of a mysterious rock that the Wizards Tower has started producing, but don't have much intelligence about that."), S("Savant", "We set up an observation SpyOrb in a known Zamorakian shrine in south-east Varrock, but he moves between there and the wilderness just north of Edgeville quite frequently."), S("Savant", "He doesn't seem much of a threat, but we placed him under observation anyway, which seems to have paid off by getting some more information about Solus."), S("Savant", "From the look of the record, he would be worth talking to as well."), S("Player", "Thanks Savant!"), S("Savant", "Any time, [player name]. Over and out."), A("end"))), Opt("Savant", l(S("Player", "So... Savant... That's an unusual name..."), S("Savant", "Well, obviously it's not my real name!"), S("Savant", "My real name is Elyssa Van Lendes, but for operational purposes I am called Savant."), S("Player", "So what exactly do you do for the Temple Knights?"), S("Savant", "I am the S.M.R and Chief Librarian for the Temple Knights."), S("Player", "S.M.R? What's that?"), S("Savant", "It stands for Senior Mystical Researcher. The Temple Knights have a world class research team investigating new types of magic constantly. As senior researcher, and field liaison, I can pass on"), S("Savant", "information to the rest of the Temple Knights."), S("Savant", "Many of the devices used by the Temple Knights such as our CommOrbs and SpyOrbs were first designed by my team as experimental devices, and have since become standard field equipment!"), S("Savant", "I have always had a gift for magic, and have spent most of my life trying to find applications for it that would serve our order and give us an edge over our opponents."), S("Player", "Your opponents?"), S("Savant", "Oh yes, don't think for a second that we are the only secret organisation in Gielinor!"), S("Savant", "There are many factions in these lands, some almost as magically advanced and organised as ourselves!"), S("Savant", "It is a constant struggle to keep our operatives with advanced magical equipment that our opponents don't have - this is why we have the self-destruct safeguards, to prevent our equipment ever falling into unfriendly"), S("Savant", "hands."), S("Player", "So how did you end up working for the Temple Knights?"), S("Player", "I would have thought someone like you would have ended up researching at the Wizards' Tower or something instead..."), S("Savant", "Oh yes... The Wizards' Tower..."), S("Savant", "Let me tell you something, the mages who work there are idiots! They told me that magical research wasn't suitable for 'just a girl' and that I would be 'too scared' to research"), S("Savant", "for them effectively!"), S("Savant", "Luckily the Temple Knights are far more open minded about things, and I really feel like my work is making a difference to them!"), S("Player", "Ok, thanks Savant, that was very interesting."), S("Savant", "Hey, we're all Temple Knights here, right? Glad I could help, [player name]"), S("Savant", "Savant over and out."), A("end"))), Opt("The Temple Knights", l(S("Player", "Hi Savant. I was just wondering if you could give me a little information about the Temple Knights?"), S("Player", "I've just realised that I really don't know very much about them..."), S("Savant", "Well, you are not yet officially a full fledged Temple Knight now, are you Initiate [player name]?"), S("Savant", "I am afraid that means for security reasons I can only give you a brief overview of the organisation..."), S("Player", "Well, that's better than nothing right?"), S("Savant", "That is usually the case, yes, I agree. Well, let's see if I remember how this goes... 'Legends tell us that Lord Saradomin once walked these lands amongst us, and delivered his wisdom unto us"), S("Savant", "personally, so that we could grow wise in his honour."), S("Savant", "But then came the war, that shattered our lands, and the interloper banished our land from us!"), S("Savant", "But the wisdom of Saradomin knew that such events might occur, and he laid plans in secret amongst his most devout followers!"), S("Savant", "Those warriors whose hearts were as pure as their minds were sharp were called to him, and were made into his Temple Knights, for they were the Knights that guarded his very first Temple."), S("Savant", "All who dwelled in his lands knew that the Temple Knights were the honoured, the blessed, the personally chosen warriors of Saradomin, and thus were they given great freedom and authority in all of our Lords"), S("Savant", "lands."), S("Savant", "But with Saradomin no longer with us, the Temple Knights were no longer honoured and respected by all!"), S("Savant", "Rather, they were made targets by Saradomins enemies, and driven from the lands unjustly!"), S("Savant", "Thus it was that they became a secret force, hidden from the eyes of Saradomins enemies, that could strike against evil in his name swiftly and quietly whenever they may be needed.'"), S("Savant", "Something like that I think, it's been a long time since I heard it last..."), S("Player", "Okay, thanks Savant."), A("end"))), Opt("Nothing", l(S("Player", "Nothing thanks Savant, I was just checking this thing still worked!"), S("Savant", "You shouldn't really waste my time like this, [player name]..."), S("Savant", "Still no harm done, I guess! Call me if you need me!"), S("Player", "Okay Savant, will do."), S("Savant", "Savant out."), A("end"))))),
    )

    /** Falador Park: Mission details / Contacting Savant again */
    fun L486(): List<N> = l(
        S("Savant", "Hello there [player name]. What can I help you with?"),
        Sel("What would you like to ask about?", listOf(Opt("Current Assignment", l(S("Player", "Hi Savant! Any ideas on how I should track down Solus?"), S("Savant", "Yes, you should investigate the two people in the observation records I sent you!"), S("Savant", "Record 1 shows Lord Daquarius in his lair in Taverley Dungeon and Record 2 is some Zamorakian mage that runs a rune-smuggling business between the wilderness north of Edgeville and Varrock."), S("Savant", "They are the last known people to have seen Solus, so they must have some information about where he is hiding out!"), S("Player", "Okay, thanks Savant."), A("end"))), Opt("Savant", l(A("above"))), Opt("The Temple Knights", l(A("above"))), Opt("Nothing", l(A("above"))))),
    )

    /** CommOrb Files / Playback */
    fun L504(): List<N> = l(
        Sel("Select Information", listOf(Opt("Current Assignment", l(Sel("Select Information Log", listOf(Opt("Dossier on Solus Dellagar", l(A("below"))), Opt("Solus Observation Record 1", l(C("Outside of the White Knights' Castle:", l(S("Savant", "Our observation records are classified, you can't go viewing them in unsecure areas. I recommend you secure youself within the White Knights' Castle if you want to watch it."), A("end"))), C("Inside of the White Knights' Castle:", l(A("below"))))), Opt("Solus Observation Record 2", l(C("Outside of the White Knights' Castle:", l(S("Savant", "Our observation records are classified, you can't go viewing them in unsecure areas. I recommend you secure youself within the White Knights' Castle if you want to watch it."), A("end"))), C("Inside of the White Knights' Castle:", l(A("below"))))), Opt("Related Dossiers", l(Sel("Select Dossier", listOf(Opt("Lord Daquarius", l(A("below"))), Opt("Zamorakian Research Mage", l(A("below"))), Opt("Cancel", l(A("end"))))))), Opt("Cancel", l(A("end"))))))), Opt("Previous Assignments", l(M("You have no previous information recorded for playback."))))),
    )

    /** CommOrb Files / Playback / Dossier of Solus Dellagar */
    fun L535(): List<N> = l(
        B("CLASSIFIED"),
        B("Unknown."),
        B("Unknown."),
        B("Solus Darkheart"),
        B("The Murder-mage"),
        B("'Mad Solus'"),
        B("Stealthy Pete"),
        B("Solus Dellagar has shown time and time again that he"),
        B("considers others to be mere pawns in his schemes, and will"),
        B("discard them at the first viable opportunity."),
        B("Despite having been associated with many criminal and"),
        B("undesirable elements known to us, these will not be listed"),
        B("as affiliates, because as a general rule, if you have"),
        B("worked with Solus once you are unlikely to ever do so"),
        B("again."),
        B("The only loyalty he has ever managed to inspire in others"),
        B("is through threat of force, and he is indeed powerful, but"),
        B("the general hatred of him amongst those he has"),
        B("encountered means that an experienced field operative"),
        B("will find opportunities to turn associates against him."),
        B("Solus' exact history is still unknown to us, but we suspect"),
        B("he originated in or close to the city of Ardougne."),
        B("He was first brought to our attention as a possible threat"),
        B("in the infamous zombie attack of Varrock masterminded"),
        B("by the Mahjarrat Lucien, but did not serve a particularly"),
        B("key role."),
        B("Reports of his whereabouts after that are somewhat"),
        B("sketchy, but he seems to have trained a quite formidable"),
        B("magical aptitude in the decades immediately following."),
        B("Although he has kept a low profile from conventional"),
        B("authorities, he has made quite a name for himself"),
        B("amongst various underworld circles, especially amongst"),
        B("Zamorakians, where his particularly brutal method have"),
        B("been cause from some concern."),
        B("He earned the nickname 'Murder-mage' and 'Mad Solus' in"),
        B("the incident at Edgeville where he was eventually"),
        B("apprehended by one of our field teams, but not after the"),
        B("wilful slaughter of over 800 civilians, as well as an equal"),
        B("number of White and Black Knights - we are still unsure as"),
        B("to why Lord Daquarius allowed his men to be involved in"),
        B("this affair , because it was distinctly against his usual"),
        B("methods, and this is the only report on file of him making"),
        B("an action under someone else's direct command."),
        B("Solus' reputation as an evil, bloodthirsty, greedy and"),
        B("dangerous individual is well deserved, and field"),
        B("operatives should avoid direct confrontation at all costs."),
        B("Standard observation rules apply, and if you find"),
        B("yourself in a position where confrontation seems likely,"),
        B("then guidelines suggest you immediately contact your"),
        B("handler who will provide you ample backup - your chances"),
        B("of surviving a one on one assault are slim to none."),
        B("End of Report."),
    )

    /** CommOrb Files / Playback / Dossier of Lord Daquarius */
    fun L604(): List<N> = l(
        B("CLASSIFIED"),
        B("34."),
        B("Falador."),
        B("Lord of the Kinshra"),
        B("Daquarius Rennard"),
        B("Leader of the Kinshra, commonly known as the Black"),
        B("Knights."),
        B("Has occasional ties to various other Zamorakian agencies."),
        B("Has been linked with the Witch Lensig and her familiar"),
        B("Greebo most recently."),
        B("Has a number of jail guard in his employ deep in the"),
        B("Taverley dungeon, where enemies of the Kinshra are often"),
        B("imprisoned."),
        B("The charismatic Lord Daquarius was the youngest Black"),
        B("Knight to ever take lead of the Kinshra, being unanimously"),
        B("voted into leadership after the death of Lord Shadwell in"),
        B("the infamous incident at Edgeville."),
        B("As leader of the Kinshra, he has been a high priority"),
        B("threat to the White Knights, and his activities with the"),
        B("Black Knights have been a constant thorn in both the side"),
        B("of the White Knights and of the Temple Knights."),
        B("However, while the White Knights still actively seek his"),
        B("capture and execution for crimes against the state,"),
        B("the Temple Knights have taken a more reactive position of"),
        B("observation."),
        B("Those of us who survived the Edgeville incident and recall"),
        B("what the Black Knights activities under Lord Shadwell were"),
        B("like, can see that Lord Daquarius is better to keep around"),
        B("than risk another fanatical extremist taking his place."),
        B("For all of his misguided belief in Zamorak, Daquarius is an"),
        B("undeniably noble man; we have numerous reports of him"),
        B("risking personal injury so that he may save a fellow"),
        B("Kinshra from harm or death."),
        B("His belief in his men as more than simply subjects to be"),
        B("used in war against the White Knights makes him a"),
        B("predictable and easily manipulated enemy that is worth"),
        B("keeping in place, and also accounts for the high regard"),
        B("in which he is held by the rest of the Kinshra."),
        B("End of Report."),
    )

    /** CommOrb Files / Playback / Dossier of Zamorakian Research Mage */
    fun L659(): List<N> = l(
        B("CLASSIFIED"),
        B("Unknown."),
        B("Unknown."),
        B("Unknown"),
        B("The Zamorakian Magical Institute, a research group that"),
        B("we have classified as fairly innocuous that primarily"),
        B("focuses on magical research dedicated to assisting"),
        B("Zamorak."),
        B("Observation suggests that the Z.M.I. is the same faction"),
        B("of Zamorakians that burnt down the Wizards Tower in"),
        B("Operation: Phoenix, but firm conclusions as to the reason"),
        B("for this remain at best sketchy and unsupported by"),
        B("evidence."),
        B("It is certainly worthwhile to keep any known members of"),
        B("the Z.M.I. under observation, however."),
        B("Recently this unidentified mage has begun to base his"),
        B("activities in and around the area of Varrock, specifically"),
        B("the Temple to Zamorak that was foolishly allowed to be"),
        B("built there."),
        B("We have some evidence that this Mage also works as a"),
        B("rune-dealer in the vicinity of Edgeville, but preventing his"),
        B("operations in the Wilderness is far beyond our"),
        B("jurisdiction, and any actions taken there would bring"),
        B("unwanted attention to our own order by various entities."),
        B("We have installed standard observation devices in the"),
        B("Zamorakian temple, but his activities have apparently"),
        B("been limited to a small degree of smuggling and the"),
        B("purchasing and resale of various pieces of contraband."),
        B("Although no obvious threat from his presence has been"),
        B("detected, we will continue standard observation in case he"),
        B("turns out to be a bigger fish than he at first glance"),
        B("seems."),
        B("End of Report."),
    )

    /** CommOrb Files / Playback / Solus Observation Record 1 */
    fun L706(): List<N> = l(
        B("Observation Orb #BK-LD-577786 Record begins..."),
        A("q:Solus approaches Lord Daquarius, who is guarded by two Black Knights."),
        S("Solus Dellagar", "Lord Daquarius!"),
        S("Solus Dellagar", "Still festering in your pathetic little dungeon, I see."),
        S("Lord Daquarius", "Solus."),
        S("Lord Daquarius", "I thought you dead many moons past..."),
        S("Solus Dellagar", "Ha!"),
        S("Solus Dellagar", "Wishful thinking, perhaps?"),
        S("Lord Daquarius", "Cut the banter, Solus."),
        S("Lord Daquarius", "What do you want?"),
        S("Lord Daquarius", "You know you are not welcome here."),
        S("Solus Dellagar", "Now is that any way to talk to a fellow Zamorakian?"),
        S("Lord Daquarius", "You are not a Zamorakian! You worship nothing but your own selfish greed."),
        S("Solus Dellagar", "Ah..."),
        S("Solus Dellagar", "Such mistrust of your forgotten ally!"),
        S("Solus Dellagar", "Why did I ever leave these lands?"),
        S("Lord Daquarius", "You left because your own stupidity brought the wrath of the Temple Knights upon you."),
        S("Lord Daquarius", "Now I ask you a final time before I draw my blade:"),
        S("Lord Daquarius", "WHAT do you WANT?"),
        S("Solus Dellagar", "Oh... nothing much."),
        S("Solus Dellagar", "I just thought you would like to know that I have returned as your new master."),
        S("Lord Daquarius", "The Kinshra are not your personal soldiers Solus!"),
        S("Lord Daquarius", "I will not waste any of my warriors in your foolish schemes!"),
        S("Solus Dellagar", "And is that your final answer Daquarius?"),
        S("Lord Daquarius", "Leave."),
        S("Lord Daquarius", "Now."),
        S("Lord Daquarius", "Or there will be blood shed between us."),
        S("Solus Dellagar", "You would threaten Solus Dellagar?"),
        S("Solus Dellagar", "Have you forgotten just who I am?"),
        S("Solus Dellagar", "Perhaps you need reminding!"),
        A("q:Solus casts Ice Barrage, killing the two Black Knights next to Lord Daquarius, and leaving him barely alive."),
        S("Solus Dellagar", "Still alive Daquarius?"),
        S("Solus Dellagar", "Good!"),
        S("Solus Dellagar", "I won't have to remind you of my power again next time!"),
        S("Solus Dellagar", "Make sure you are more prepared to follow orders next time I come to your little Taverley hideout!"),
        A("q:Solus teleports away."),
        S("Lord Daquarius", "I swear... in the name of *cough* Zamorak... I will see you rot for this Solus..."),
        A("end"),
    )

    /** CommOrb Files / Playback / Solus Observation Record 2 */
    fun L746(): List<N> = l(
        B("Observation Orb #VA-ZM-000964 Record begins..."),
        A("q:Solus teleports to the Chaos altar in the middle of Varrock."),
        S("Mage of Zamorak", "What?"),
        S("Mage of Zamorak", "Who dares..."),
        S("Mage of Zamorak", "Oh."),
        S("Mage of Zamorak", "Oh no."),
        S("Mage of Zamorak", "Oh no, no, no..."),
        S("Solus Dellagar", "Well, what have we here?"),
        S("Solus Dellagar", "A shrine to Zamorak in the middle of Varrock?"),
        S("Mage of Zamorak", "S-S-Solus???"),
        S("Solus Dellagar", "I assume my reputation precedes me!"),
        S("Mage of Zamorak", "Please..."),
        S("Mage of Zamorak", "Please don't kill me..."),
        S("Mage of Zamorak", "I have no riches, I am but a magical researcher..."),
        S("Solus Dellagar", "Kill you?"),
        S("Solus Dellagar", "HAH HAH HAH!"),
        A("q:Solus performs the laugh emote."),
        S("Solus Dellagar", "My dear fellow, if I wanted you dead, you ALREADY WOULD BE!"),
        S("Mage of Zamorak", "I... I don't know w-what you want Solus, but whatever it is, please, just t-take it and leave, please..."),
        S("Solus Dellagar", "Well I am particularly interested in your brains at the moment!"),
        S("Solus Dellagar", "But you wouldn't want me taking those and leaving, now would you?"),
        S("Mage of Zamorak", "My b-brains?"),
        S("Mage of Zamorak", "I... I don't understand..."),
        S("Solus Dellagar", "I am interested in your research!"),
        S("Mage of Zamorak", "My... r-research?"),
        S("Mage of Zamorak", "I..."),
        S("Mage of Zamorak", "I c-cannot let you have my research, it is being done in order to assist my lord Zamorak..."),
        S("Solus Dellagar", "Ah!"),
        S("Solus Dellagar", "But he is not here, is he?"),
        S("Mage of Zamorak", "No... I..."),
        A("q:The Mage of Zamorak attempts to teleport away, but Solus stops him with a spell that teleblocks and binds him."),
        S("Solus Dellagar", "Ah-ah-ah!"),
        S("Solus Dellagar", "You are going nowhere just yet sir"),
        S("Mage of Zamorak", "P-please..."),
        S("Mage of Zamorak", "I meant no disrespect Solus, please do not kill me..."),
        S("Solus Dellagar", "If I killed you then you would no longer continue with your most interesting research!"),
        S("Solus Dellagar", "No, I will be content with simply taking your money sir!"),
        S("Mage of Zamorak", "Take it, take it all!"),
        S("Solus Dellagar", "Well, a most productive trip on all accounts!"),
        S("Solus Dellagar", "I will see you again..."),
        S("Solus Dellagar", "Very soon!"),
        A("end"),
    )

    /** Lord Daquarius */
    fun L790(): List<N> = l(
        S("Player", "Hello."),
        S("Lord Daquarius", "What want you, with the Lord of the Kinshra? Speak!"),
        S("Player", "I am here on behalf of the White Knights..."),
        S("Lord Daquarius", "Pah! Begone, fool, or prepare to taste my blade!"),
        S("Player", "Now wait a minute, this concerns a friend of yours..."),
        S("Lord Daquarius", "A friend of mine? What friend of mine would the Temple Knights show any intere-"),
        S("Lord Daquarius", "Oh. This... This is about Solus, isn't it?"),
        S("Player", "Bingo."),
        S("Lord Daquarius", "Then let me assure you, that monster is no 'friend' of mine - if indeed such a creature even has 'friends'!"),
        S("Lord Daquarius", "No, that man is certainly no friend of mine nor of the Kinshra."),
        S("Player", "So you will help me find him?"),
        S("Lord Daquarius", "No fool... You and your White Knight cronies are no friend of the Kinshra either."),
        S("Lord Daquarius", "I will help neither of you, and I wish you all a slow and painful death."),
        S("Player", "You know... I'm sure I could MAKE you tell me where he is..."),
        S("Lord Daquarius", "Is that a threat, whelp? Do your worst. I care not for my own life, I stand only for the protection of the Kinshra!"),
        S("Savant", "[player name]? I've been monitoring you. He's telling the truth, so don't try to bluff him by starting a fight."),
        S("Savant", "All of our records show that the only thing he will make a stand for is the protection of his men, and he has little regard for his own safety in comparison."),
        S("Savant", "You're going to have to find some other way to intimidate him into giving you the information we need."),
        S("Player", "Understood. [player name] out."),
        A("end"),
    )

    /** Lord Daquarius / Talking to Lord Daquarius again before killing any knights */
    fun L812(): List<N> = l(
        S("Player", "Hello."),
        S("Lord Daquarius", "What want you, with the Lord of the Kinshra? Speak!"),
        S("Player", "I still want to know the whereabouts of Solus Dellagar!"),
        S("Lord Daquarius", "Well you will not hear that from me, White Knight dog!"),
        S("Lord Daquarius", "And you can threaten me all you want, I care for nothing in this world save the welfare of my Kinshra brothers!"),
        A("end"),
    )

    /** Lord Daquarius / After killing a Black Knight */
    fun L820(): List<N> = l(
        S("Lord Daquarius", "Stop! I will tell you what you want! Please... leave my men be..."),
        A("end"),
    )

    /** Lord Daquarius / Talking to Lord Daquarius after killing a Black Knight */
    fun L824(): List<N> = l(
        S("Player", "Hello."),
        S("Lord Daquarius", "What want you, with the Lord of the Kinshra? Speak!"),
        S("Player", "Okay Daquarius, you tell me the whereabouts of Solus Dellagar right now, or I will put every Black Knight here to their death in front of you!"),
        S("Lord Daquarius", "*sigh* I should have known the White Knights would be my ruin once again..."),
        S("Lord Daquarius", "I do not know his exact whereabouts, and when last we met we did not leave... on the best of terms."),
        S("Lord Daquarius", "All I know is that he left behind some fur when he left, I would expect him to be in an area with furred creatures of some sort."),
        S("Player", "What kind of fur? Dog? Bear? Wolf?"),
        S("Lord Daquarius", "I do not know, I am a warrior, not a zookeeper. It was not bear fur, I know that much."),
        S("Player", "That's it? That's your help? You'd better not be lying Daquarius, or..."),
        S("Savant", "Calm yourself [player name], he is telling the truth."),
        S("Player", "How do you know?"),
        S("Savant", "I am monitoring your conversation through the CommOrb, his physiology shows none of the changes we usually get when someone lies to us."),
        S("Player", "So this CommOrb thing can work as a lie-detector? That's pretty useful!"),
        S("Savant", "Yes, it is, but back to the task at hand. I suggest you head to the next subject of our observations, he might be more help in locating Solus."),
        S("Player", "You mean that Zamorakian mage in Varrock?"),
        S("Savant", "Yes, he would seem a likely bet. Savant out."),
        A("end"),
    )

    /** Lord Daquarius / Talking to Lord Daquarius after learning about Solus */
    fun L843(): List<N> = l(
        S("Player", "Hello."),
        S("Lord Daquarius", "What want you, with the Lord of the Kinshra? Speak!"),
        S("Player", "Okay Daquarius, tell me all that you know of Solus, or I will kill some more Black Knights!"),
        S("Lord Daquarius", "I have already told you, I know nothing except that he left some fur behind."),
        S("Lord Daquarius", "Now leave me and my men be, or it will be the worse for you!"),
        A("end"),
    )

    /** Zamorakian Mage */
    fun L851(): List<N> = l(
        Sel("What would you like to talk about?", listOf(Opt("Solus Dellagar.", l(S("Player", "I am looking for information about a very dangerous man... I believe he visited you quite recently."), S("Mage of Zamorak", "Ah, you mean that accursed Solus!"), S("Player", "Yes, him. I need to find him and make sure he doesn't come back to these lands."), S("Mage of Zamorak", "You are working for the Temple Knights, correct?"), S("Mage of Zamorak", "No, don't deny it, I recognise the magical signature of your Communication Orb, a very nice piece of equipment indeed."), S("Mage of Zamorak", "I will tell you what I know in exchange for it, I believe such a device could be very useful to my research..."), S("Savant", "[player name], I've been monitoring your conversation; You can't let him have Temple Knight equipment, he is a Zamorakian!"), S("Savant", "Even if we wanted to let the Z.M.I. have access to our research, the built in security magics would destroy it before trading anyway!"), S("Player", "Sorry, I cannot trade you my Communications Orb..."), S("Mage of Zamorak", "Ah well, it was worth a try, but I did not seriously expect you to part with it."), S("Player", "Then perhaps you will be willing to trade something else for your information...?"), S("Mage of Zamorak", "I have little information, and would give it freely to make sure Solus is... disposed of... but unfortunately I am somewhat... financially distraught at the moment due to a recent... incident."), S("Player", "You mean Solus robbed you of all of your money?"), S("Mage of Zamorak", "...Yes. He took a large degree of my research into various things as well, but my research is inside my mind and easily replaceable, the money I possessed was essential"), S("Mage of Zamorak", "for my experimentation, and as I have no real skills to speak of, is not so easily replacable..."), S("Player", "You want me to pay you for information?"), S("Mage of Zamorak", "No... not as such. You know of the substance known as 'rune essence' yes?"), S("Mage of Zamorak", "A small number of those will allow me to create runes from them, which I may then sell and get myself back on my feet."), S("Mage of Zamorak", "Twenty parts of rune essence is my price for my information. You may take it or leave it..."), S("Savant", "Hi [player name], it sounds like a pretty good deal for this kind of information to me, but it's your call. We REALLY need to find Solus as soon as possible though, who knows what kind of damage he might cause"), S("Savant", "now he is at large again!"), S("Player", "Okay, I'll see what I can do."), A("end"))), Opt("Something else.", l()))),
    )

    /** Zamorakian Mage / The essence deal */
    fun L879(): List<N> = l(
        S("Player", "So you have information about the whereabouts of Solus Dellagar?"),
        S("Mage of Zamorak", "I do indeed. My price for this information is 20 pieces of rune essence."),
        C("If the player does not have essence:", l(S("Player", "Okay. I'll go get those for you then."), A("end"))),
        C("If the player has less than 20 essence:", l(S("Player", "I have some essences with me, if you would take those...?"), S("Mage of Zamorak", "I will not haggle with you on my price. 20 Rune essences, and not a single essence less."), S("Player", "Okay, I'll go get those for you then."), A("end"))),
        C("If the player has 20 essence:", l(S("Player", "I have your essences right here, take them."), S("Player", "Okay, now you have your essence, give me my information."), S("Mage of Zamorak", "Certainly. As I say, I have little information, but the cost was not too dear, was it?"), S("Player", "Get on with it, I haven't got all day to waste."), S("Mage of Zamorak", "As you wish. As a powerful magician, I could sense his aura once I had encountered him, and it definitely moved East of here when he left me."), S("Player", "He went East. That's it? That's your 'information'?"), S("Mage of Zamorak", "I am sorry I cannot be more specific, but that is all of the information I have to offer..."), S("Savant", "Okay, so Daquarius told us he was probably somewhere with furry animals of some kind, and this mage has told us that he is East of here..."), S("Savant", "Any ideas? Frankly, I'm stumped. I just don't have enough information to work out where he might be..."), S("Player", "Hmmm. Wolf fur... and the East... I know where he is."), S("Savant", "You do?"), S("Player", "He will be in Canifis. He must be."), S("Savant", "Wow, that's some good thinking [player name]! Okay, let's head there and get him!"), A("end"))),
    )

    /** Zamorakian Mage / Talking to the Mage of Zamorak again */
    fun L906(): List<N> = l(
        Sel("What would you like to talk about?", listOf(Opt("Solus Dellagar.", l(S("Player", "Okay, now you have your essence, give me my information."), A("above"))), Opt("Something else.", l()))),
    )

    /** Approaching Canifis */
    fun L913(): List<N> = l(
        S("Savant", "Okay [player name], I'm going to begin a low level scan for Solus now..."),
        S("Player", "Any signs?"),
        S("Savant", "Hmmm... These readings are very strange..."),
        S("Savant", "There's... SOMETHING here... You know, I'm sure I've seen readings like this somewhere before..."),
        S("Player", "What's wrong?"),
        S("Savant", "Just give me a minute to cross reference the records in the Library, I KNOW that I've seen readings like this before..."),
        S("Savant", "GAH! This is infuriating! It's on the tip of my tongue..."),
        S("Player", "Well, that Zamorakian mage mentioned that he had a strong magical aura, perhaps that is it?"),
        S("Savant", "No... no, it is something..."),
        S("Savant", "Oh my! I know what it is!"),
        S("Player", "Savant...?"),
        S("Savant", "Many years ago the Temple Knights were studying teleportation techniques, and found a strange dimension that was accessed when teleporting.."),
        S("Savant", "We stopped the research as it was too dangerous to be practically useful, but our initial studies showed that we could use the entire dimension as a kind of scrying glass to see a precise point where we wished to teleport"),
        S("Savant", "to, then teleport extremely slowly between two points."),
        S("Player", "How is teleporting really slowly particularly useful?"),
        S("Savant", "Well, basically, you are stretched so thinly between dimensions that you effectively become invisible!"),
        S("Savant", "From your perspective you can see three places simultaneously, and can choose to move between all three at will!"),
        S("Player", "I'm... not sure I follow..."),
        S("Savant", "Let me give you an example: If you were in Falador castle, and you wished to teleport to Varrock, then you could use this 'slow- teleport' technique to be in both places simultaneously,"),
        S("Savant", "but invisible to anyone in either."),
        S("Savant", "You could also move freely between the two invisibly and then choose which place you wished to end up, simply by concentrating on the location you wanted to appear in."),
        S("Savant", "Needless to say, in our line of work this could come in very handy for sneaking around unobserved..."),
        S("Player", "But you abandoned this research? Why?"),
        S("Savant", "It is far too dangerous. In my example I only used two places, but in practice there is a third place involved. It is a strange, empty dimension that teleports seem to"),
        S("Savant", "pass through."),
        S("Savant", "Frankly, the human mind isn't equipped to cope with processing so much information simultaneously, and the test subjects started to display... behavioural problems..."),
        S("Player", "Er... That doesn't sound good..."),
        S("Savant", "No, it wasn't: Aggressiveness was highly increased, and there were numerous perceptual faults, hallucinations and the like."),
        S("Savant", "We ceased experimentation immediately, there are enough things in this world to haunt a Temple Knight, we did not see the need to create anymore."),
        S("Player", "But this signature you are finding is the same as this 'slow-teleport' experiment created?"),
        S("Savant", "No... it is not exactly the same..."),
        S("Savant", "But it is close enough to be a cause of concern."),
        S("Savant", "Either someone else has found this strange dimension and begun their own research, and reached the same conclusions that we did..."),
        S("Savant", "Or... We have had a security leak within the Temple Knights and abandoned research has been sold to our enemies!"),
        S("Player", "Well, I can see how that might be a cause for concern, but right now our priority is Solus, right?"),
        S("Savant", "Yes [player name], you're right. But if he is using this 'slow-teleport' technique, then that means it is going to be a lot harder to catch him!"),
        S("Player", "Because he is invisible and in three separate places simultaneously?"),
        S("Savant", "Exactly. Listen, I might be able to block his teleportation magics using your CommOrb, but I will need you to get close to him, and if we're unlucky then he will end up"),
        S("Savant", "teleporting to the point away from you instead of appearing in front of you"),
        S("Player", "Well, we have nothing else to try, right? What will I have to do?"),
        S("Savant", "Use the 'Scan' function of your CommOrb, if he is in the vicinity it should knock him out of his 'in-between' state, and make him appear."),
        S("Player", "So I should try a scan here in Canifis?"),
        S("Savant", "That would seem best... Savant over and out."),
        A("end"),
    )

    /** Approaching Canifis / Talking to Savant again afterwards */
    fun L959(): List<N> = l(
        S("Savant", "Hello there [player name]. What can I help you with?"),
        Sel("Select an option", listOf(Opt("Current Assignment", l(S("Player", "Hi Savant. Where am I supposed to be looking for Solus again?"), S("Savant", "The clue was that Solus is somewhere where you might find Fur, East of Varrock..."), A("end"))), Opt("Savant", l(A("above"))), Opt("The Temple Knights", l(A("above"))), Opt("Nothing", l(A("above"))))),
    )

    /** Approaching Canifis / Failing Scans */
    fun L972(): List<N> = l(
        A("trandom"),
        Sel("Select an option", listOf(Opt("Dialogue 1", l(S("Savant", "There doesn't seem to be anything unusual about these readings [player name]... Looks like your hunch was wrong. Savant out."))), Opt("Dialogue 2", l(S("Savant", "Negative result, [player name]. Looks like you're barking up the wrong tree. Savant out."))), Opt("Dialogue 3", l(S("Savant", "Scan results are negative, [player name]. Savant out."))), Opt("Dialogue 4", l(S("Savant", "Background magical levels all seem within normal tolerable limits [player name]..."), S("Savant", "I don't think this can be the right place... Savant out."))), Opt("Dialogue 5", l(S("Savant", "Checking incoming data..."), S("Savant", "Nope, all clear here. Savant out."))), Opt("Dialogue 6", l(S("Savant", "Nope... I'm not picking up anything unusual near here... Savant out."))), Opt("Dialogue 7", l(S("Savant", "Analysis is negative I'm afraid, [player name]. Savant out."))), Opt("Dialogue 8", l(S("Savant", "The background magical levels are slightly above average here, but not enough to signify anything."), S("Savant", "I think you're in the wrong place. Savant out."))), Opt("Dialogue 9", l(S("Savant", "Results are all-clear, [player name]. Savant out."))), Opt("Dialogue 10", l(S("Savant", "Not picking up any unusual readings here, [player name]... Savant out."))))),
        A("end"),
    )

    /** Approaching Canifis / Scanning in Canifis */
    fun L999(): List<N> = l(
        S("Solus Dellagar", "What the...?"),
        S("Solus Dellagar", "Well well well! I was wondering when the White Knights would come looking for me!"),
        S("Solus Dellagar", "Well you'll have to be quicker than that, my friend!"),
        A("q:(Solus teleports)"),
        S("Savant", "Argh!"),
        S("Savant", "He got away..."),
        S("Player", "So what can we do now?"),
        S("Savant", "Wait a second..."),
        S("Savant", "There was another item in the teleport with him..."),
        S("Player", "What does that mean?"),
        S("Savant", "Well, I might be able to retrieve it from the slow-teleport!"),
        S("Savant", "It might give us a clue as to the second location Solus is in!"),
        S("Player", "Well what are you waiting for? Try and get it!"),
        C("If the item is Greenman's ale:", l(B("Savant transfers the item to you.", "Greenman's ale detail.png"), S("Savant", "It's... a beer?"), S("Player", "I doubt he's getting drunk in hiding..."), S("Savant", "That type of beer is only sold in one place that I know of."), A("continues"))),
        C("If the item is Wizard hat:", l(B("Savant transfers the item to you.", "Blue wizard hat detail.png"), S("Savant", "It's... a wizard hat?"), S("Player", "So he is improving his dress sense you think?"), S("Savant", "I think it's more likely he happens to be in an area where there are many wizards around."), A("continues"))),
        C("If the item is Ear muffs:", l(B("Savant transfers the item to you.", "Earmuffs detail.png"), S("Savant", "It's... ear muffs?"), S("Player", "Why on gielinor would he be wearing those?"), S("Savant", "Well, they are standard equipment for any slayer looking to kill Banshees..."), A("continues"))),
        C("If the item is Goblin armour:", l(B("Savant transfers the item to you.", "Goblin mail detail.png"), S("Savant", "It's... goblin armour?"), S("Player", "Goblin armour? Why would he wear that?"), S("Savant", "Well, it must be a place here there is a lot of it around for it to have been caught in his teleport..."), A("continues"))),
        C("If the item is Fake beard:", l(B("Savant transfers the item to you.", "Fake beard detail.png"), S("Savant", "It's...a fake beard?"), S("Player", "What the...? You think he is in disguise somewhere?"), S("Savant", "I've seen this design of beard before... But I cannot remember where..."), A("continues"))),
        C("If the item is Bear fur:", l(B("Savant transfers the item to you.", "Fur detail.png"), S("Savant", "It's... fur?"), S("Player", "Fur? How does that help us find him?"), S("Savant", "Well, this is not fur directly from an animal, look it has been prepared for sale..."), A("continues"))),
        C("If the item is Eye patch:", l(B("Savant transfers the item to you.", "Right eye patch detail.png"), S("Savant", "It's... an eye patch?"), S("Player", "Do you think he might be injured?"), S("Savant", "No, I think he must be somewhere where there are a lot of people who wear eye patches..."), A("continues"))),
        C("If the item is Wizard's hat (Cream):", l(B("Savant transfers the item to you.", "Cream hat detail.png"), S("Savant", "It's... a hat?"), S("Player", "How does a hat help us?"), S("Savant", "I'm sorry, I don't know. Maybe somewhere where hats like this are common?"), A("continues"))),
        C("If the item is Castle wars ticket:", l(B("Savant transfers the item to you.", "Castle wars ticket detail.png"), S("Savant", "It's... a ticket?"), S("Player", "I am sure I have seen tickets like that somewhere before..."), S("Savant", "Well, wherever it is that you have seen them, I would guess he is nearby!"), A("continues"))),
        C("If the item is Fremennik cloak:", l(B("Savant transfers the item to you.", "Fremennik green cloak detail.png"), S("Savant", "It's... a cloak?"), S("Player", "Very stylish, but it doesn't seem to be his colour."), S("Savant", "I don't think he would have been wearing it... But he might be nearby somewhere that sells this type of cloak."), A("continues"))),
        C("If the item is Toy horsey:", l(B("Savant transfers the item to you.", "Black toy horsey detail.png"), S("Savant", "It's... a toy horse?"), S("Player", "What a weird thing to be carrying..."), S("Savant", "Well [player name], bear in mind that it might just be an object that as in the vicinity rather than something he was carrying..."), A("continues"))),
        C("If the item is Giant frog legs:", l(B("Savant transfers the item to you.", "Giant frog legs detail.png"), S("Savant", "It's... some big frog legs?"), S("Player", "The frog those came from must be huge!"), S("Savant", "I have heard rumours of giant frogs in a subterranean area..."), A("continues"))),
        C("If the item is Unholy symbol:", l(B("Savant transfers the item to you.", "Unholy symbol detail.png"), S("Savant", "It's... an Unholy Symbol!"), S("Player", "The symbol of Zamorak? That tells us nothing."), S("Savant", "Yes, sadly there are many Zamorakians in these lands...But it must be somewhere of special significance..."), A("continues"))),
        C("If the item is Red Vine Worm:", l(B("Savant transfers the item to you.", "Red vine worm detail.png"), S("Savant", "It's... a worm?"), S("Player", "Maybe he's doing a little fishing?"), S("Savant", "No, this is a very specific worm that is only found in one place..."), A("continues"))),
        C("If the item is Banana:", l(B("Savant transfers the item to you.", "Banana detail.png"), S("Savant", "It's... a banana?"), S("Player", "A banana? How is that a clue to where he is?"), S("Savant", "Well, for it to have got caught in his teleport, it must be a place where there are many around..."), A("continues"))),
        S("Savant", "[player name], I want you to search for him, and use your Comm-Orb to scan for him if you think he is nearby!"),
        S("Player", "Okay I'll head off immediately. Let's hope we're not too late."),
        A("end"),
    )

    /** Approaching Canifis / Talking to Savant again */
    fun L1107(): List<N> = l(
        S("Savant", "Hello there [player name]. What can I help you with?"),
        Sel("Select an option", listOf(Opt("Current Assignment", l(S("Player", "Hi Savant. Where am I supposed to be looking for Solus again?"), C("If the item is Greenman's ale:", l(S("Savant", "The clue was that Solus is somewhere where you might find Greenmans Ale..."), A("end"))), C("If the item is Wizard hat:", l(S("Savant", "The clue was that Solus is somewhere that has blue wizard hats..."), A("end"))), C("If the item is Ear muffs:", l(S("Savant", "The clues seem to point towards a place filled with Banshees..."), A("end"))), C("If the item is Goblin armour:", l(S("Savant", "The clue was that Solus is somewhere where you might find goblin mail..."), A("end"))), C("If the item is Fake beard:", l(S("Savant", "The clue was that Solus is somewhere where you might find Fake Beards..."), A("end"))), C("If the item is Bear fur:", l(A("tmissing"))), C("If the item is Eye patch:", l(S("Savant", "The clue was that Solus is somewhere where you might find eyepatches..."), A("end"))), C("If the item is Wizard's hat (Cream):", l(S("Savant", "The clue was that Solus is somewhere where you might find that pastel shaded wizard hat..."), A("end"))), C("If the item is Castle wars ticket:", l(S("Savant", "The clue was that Solus is somewhere where you might find those tickets..."), A("end"))), C("If the item is Fremennik cloak:", l(S("Savant", "The clue was that Solus is somewhere where you might find that distinctive type of cloak..."), A("end"))), C("If the item is Toy horsey:", l(S("Savant", "The clue was that Solus is somewhere where you might find seeds for sale..."), A("end"))), C("If the item is Giant frog legs:", l(S("Savant", "The clue was that Solus is somewhere that has REALLY BIG frogs!"), A("end"))), C("If the item is Unholy symbol:", l(S("Savant", "The clue was that Solus is somewhere which has some signifiance to Zamorakians..."), A("end"))), C("If the item is Red Vine Worm:", l(S("Savant", "The clue was that Solus is somewhere where red vine worms might be..."), A("end"))), C("If the item is Banana:", l(S("Savant", "The clue was that Solus is somewhere where you might find bananas..."), A("end"))), C("If the item is Cake:", l(S("Savant", "The clue was that Solus is somewhere where you might find bananas..."), A("end"))), C("If the item is a blue cape:", l(S("Savant", "The clue was that Solus is somewhere where you might find Blue Capes..."), A("end"))), C("If the item is a bone spear:", l(S("Savant", "The clue was that Solus is somewhere where you might find strange weapons made of bone..."), A("end"))), C("If the item is rune essence:", l(S("Savant", "The clue was that Solus is somewhere where you might find those strange magical rocks..."), A("end"))))), Opt("Savant", l(A("above"))), Opt("The Temple Knights", l(A("above"))), Opt("Nothing", l(A("above"))))),
    )

    /** Scanning the second location */
    fun L1174(): List<N> = l(
        S("Solus Dellagar", "You again???"),
        S("Solus Dellagar", "I warn you, if you interfere with my plans I will see you suffer!"),
        S("Player", "Solus! I am here by authority of the White Knights of Falador!"),
        S("Solus Dellagar", "Ha! Like I care!"),
        S("Savant", "Okay, I am attempting to block his teleport..."),
        S("Solus Dellagar", "Oh, we have a little magical skill do we?"),
        S("Solus Dellagar", "Then let's see how you deal with this!"),
        A("q:The player is teleported to Camelot."),
        S("Savant", "Argh!"),
        S("Savant", "I should have known he would try something like that!"),
        S("Savant", "I'm sorry [player name], I should have stopped him using that spell..."),
        S("Player", "That doesn't matter right now Savant, did you get a reading of where his teleport was coming from?"),
        S("Savant", "The spell is still running, wait a moment... There!"),
        S("Player", "Well?"),
        B("Savant transfers the item to you.", "Blue cape detail.png"),
        S("Savant", "It's a cape..."),
        S("Savant", "I'm not sure how much help in tracking him that is."),
        S("Player", "More than you might think Savant. This type of cape used to be called the Cape of Champions..."),
        S("Savant", "Well I still don't know what help that is, but if you have an idea where he might be you should head there immediately!"),
        A("end"),
    )

    /** Scanning at Champion's Guild */
    fun L1196(): List<N> = l(
        S("Solus Dellagar", "Well now, I am beginning to get sick of your constant interference!"),
        S("Solus Dellagar", "Or at least I would be if you weren't so laughably easy to escape from!"),
        A("q:(Screen goes black)"),
        S("Player", "*cough* Savant? *cough* I can't... *cough*"),
        S("Player", "He threw some kind of smoke at me or something..."),
        S("Savant", "Don't worry about it [player name], he may have escaped AGAIN, but I still have him on my tracking spell..."),
        S("Savant", "Okay, the smoke's cleared, and you don't seem to have been damaged by it!"),
        S("Savant", "You're lucky I think, readings show it was highly poisonous!"),
        S("Savant", "Let's see if I grabbed anything useful from him while he was teleporting..."),
        A("(A random item is given to the player; see Scanning in Canifis section for full list)"),
        S("Player", "Okay, I'm on my way. This Solus guy is really beginning to get on my nerves!"),
        A("end"),
    )

    /** Scanning the fourth location */
    fun L1210(): List<N> = l(
        S("Solus Dellagar", "This is getting very tiresome!"),
        S("Solus Dellagar", "Little White Knight, I command powers beyond your imagination!"),
        S("Solus Dellagar", "If you do not cease pursuing me, I will be forced to use them upon you!"),
        S("Player", "You can't threaten me old man..."),
        S("Player", "Dead or alive, you're coming with me."),
        S("Solus Dellagar", "This charade bores me!"),
        S("Savant", "[player name] I am reading a huge power surge from Solus, be very careful..."),
        A("q:Solus casts Flames of Zamorak."),
        S("Savant", "[player name]!!!"),
        A("q:The player wakes up outside Falador Castle."),
        S("Player", "Ow! What happened?"),
        S("Savant", "I managed to shield you from most of his attack, and bring you back to Falador Castle, but you are lucky I was monitoring, that could have killed you!"),
        S("Player", "I don't understand though Savant, you said he could only be in a few places simultaneously..."),
        S("Player", "But he keeps getting away! And he keeps moving around!"),
        S("Savant", "You're right [player name], I don't know how he is doing it..."),
        S("Savant", "But he can't run forever, and every time he tries something against you, I can update your CommOrb to prevent it."),
        S("Player", "So he isn't going to shoot me like that again?"),
        S("Savant", "No, [player name]. I am sorry that I let him hurt you like that..."),
        S("Savant", "But keep chasing him, together we are going to bring him to justice!"),
        S("Player", "You're right about that, there's no way I'm letting him get away with treating me like that!"),
        S("Player", "So did we get any clues to his real location from that last scan?"),
        S("Savant", "That's the spirit [player name]! Just awaiting the data to come through..."),
        B("Savant transfers the item to you.", "Bone spear detail.png"),
        S("Savant", "It's... a very strange weapon?"),
        S("Player", "I recognise that..."),
        S("Player", "It's the type of spear used by the Dorgeshuun goblins."),
        S("Savant", "The who? I've never heard of them before..."),
        S("Savant", "Well, if you know who or what they are, you should go and see them, Solus must be nearby!"),
        S("Savant", "You should probably take a minute to restock on supplies and heal up though [player name]."),
        S("Savant", "I know we can find him and bring him to justice, but we don't want you dying while doing so!"),
        S("Player", "Okay Savant, I'll heal up, then go looking for him amongst the Dorgeshuun."),
        A("end"),
    )

    /** Scanning in Dorgeshuun Mines */
    fun L1244(): List<N> = l(
        S("Woman", "Oh thank you, you have freed me!"),
        S("Player", "W-what? Who are you?"),
        S("Woman", "Oh, I am but a poor maiden kidnapped by the evil Solus!"),
        S("Woman", "But you chased him so hard, that now I am free..."),
        S("Savant", "[player name], I am getting some strange readings from this 'maiden'..."),
        S("Solus Dellagar", "Muhahaha! Sucker!"),
        A("(Solus stuns the player and escapes)"),
        S("Savant", "Sorry [player name], I should have spotted his little trick earlier..."),
        S("Savant", "Are you okay? That looked like a nasty sucker punch..."),
        S("Player", "Oooohhhh..."),
        S("Player", "Did anyone get the number of that wagon?"),
        S("Savant", "Don't worry [player name], I am reconfiguring your CommOrb to compensate for any camouflage magics."),
        S("Player", "Please tell me you have a reading on his actual location by now, this chasing him around the houses is becoming irritating..."),
        S("Savant", "No, but every time he escapes you I am shutting down his teleport to a specific area."),
        S("Savant", "I think we are on the final stretch now [player name]!"),
        S("Savant", "I will be able to shut his teleports down permanently in 2, perhaps 3, more scans..."),
        S("Savant", "Keep up the chase [player name]! We nearly have him cornered!"),
        S("Player", "Uh... Out of interest, what am I going to do with an insane super-powerful murderous mage when he's cornered?"),
        S("Savant", "Leave that to me and the Temple Knights [player name]."),
        S("Savant", "Just follow your orders and continue the chase, and his days are numbered."),
        S("Player", "Well okay then, where should I head now?"),
        S("Savant", "Examining readings now..."),
        S("Savant", "Let's see what we managed to snag in the scan this time!"),
        A("(A random item is given to the player; see Scanning in Canifis section for full list)"),
        S("Player", "Okay, I'm on my way – and Solus had better watch out, I am up to here with his annoying tricks!"),
        A("end"),
    )

    /** Scanning the sixth location */
    fun L1272(): List<N> = l(
        S("Solus Dellagar", "Well you ARE a persistent one, aren't you?"),
        S("Player", "I am here to take you in, Solus. You can forget your little tricks."),
        S("Solus Dellagar", "Little tricks, you say? Well how about this one!"),
        S("Solus", "Say hello to my little friend! And goodbye to me!"),
        A("q:A Black Knight appears."),
        O("Solus commands you die now!"),
        A("end"),
    )

    /** Scanning the sixth location / After the Black Knight is defeated */
    fun L1281(): List<N> = l(
        B("Savant transfers the item to you.", "Pure essence detail.png"),
        S("Savant", "Okay, we have our scan results..."),
        S("Savant", "It's some kind of highly magically susceptible rock..."),
        S("Savant", "Isn't that the same rock that you gave that Zamorakian mage in Varrock?"),
        S("Player", "Yeah it is, which means I know where he is, and how to get there!"),
        S("Player", "It's a mine for Rune Essence, but there are only supposed to be a few people who know how to get there..."),
        S("Savant", "Let's worry about that later; Go get Solus!"),
        A("end"),
    )

    /** Rune Essence Mine: Ending the hunt */
    fun L1291(): List<N> = l(
        S("Savant", "There he is!"),
        S("Savant", "Okay, I've blocked all exits from this place except for Temple Knight teleports..."),
        S("Savant", "I think we finally have him!"),
        S("Solus Dellagar", "Argh! I am so sick of your interference!"),
        S("Solus Dellagar", "I think it is time we end this once and for all!"),
        S("Player", "Agreed."),
        S("Player", "In the name of the White Knights of Falador, and of the Temple Knights of Saradomin, I am placing you under arrest!"),
        S("Solus Dellagar", "Oh yes?"),
        S("Solus Dellagar", "You and what army?"),
        A("q:Savant teleports in Temple Knight rangers."),
        S("Savant", "This one, Solus!"),
        S("Solus Dellagar", "Ha!"),
        S("Solus Dellagar", "You'll never take me alive!"),
        A("q:Solus casts Ice Barrage, killing all of the Temple Knight rangers."),
        S("Solus Dellagar", "You... You meddlesome... You meddlesome freak!"),
        S("Savant", "[player name], Solus is very weakened, and we don't have any more men to spare!"),
        S("Savant", "Take him out now! This might be your only chance!"),
        O("YOU DIE NOW!"),
        A("end"),
    )

    /** Rune Essence Mine: Ending the hunt / After defeating Solus */
    fun L1312(): List<N> = l(
        S("Savant", "Now that Solus is defeated you should take his hat to Sir Amik to prove that you were responsible."),
        S("Savant", "Now let's head back..."),
        S("Savant", "...and may I say:"),
        S("Savant", "VERY well done, [player name]. Very well done indeed."),
        A("end"),
    )

    /** Rune Essence Mine: Ending the hunt / Communicating with Savant after defeating Solus */
    fun L1319(): List<N> = l(
        S("Savant", "Hello there [player name]. What can I help you with?"),
        Sel("Select an option", listOf(Opt("Current Assignment", l(S("Player", "Hi Savant. Where am I supposed to be looking for Solus again?"), S("Savant", "You're not looking for Solus [player name], you are supposed to be taking his hat to Sir Amik of the White Knights as proof that you have defeated him."), C("If the player lost the hat:", l(S("Player", "But I lost his hat..."), S("Savant", "I have sent you a duplicate, try not to lose it."), S("Savant", "Go and take it to Sir Amik so that he can make you a full-fledged White Knight!"))), A("end"))))),
    )

    /** Completing the quest / Talking to Tiffy */
    fun L1331(): List<N> = l(
        Sel("Select an option", listOf(Opt("Ask about the Wanted! Quest", l(S("Player", "I did it Tiffy! I brought Solus in for capture!"), S("Sir Tiffy Cashien", "Had a little help doing it though, didn't you, what?"), S("Player", "Yes... But I did all the legwork..."), S("Sir Tiffy Cashien", "Haw Haw Haw!"), S("Sir Tiffy Cashien", "That you did Initiate, that you did."), S("Sir Tiffy Cashien", "Now take that hat of Solus over to Sir Amik, and we can begin to process your application form as a Temple Knight again, what?"), S("Player", "Okay Tiffy, I'll be back in a jiffy!"), A("end"))), Opt("Ask about buying armour.", l()), Opt("Can I switch respawns, please?", l()))),
    )

    /** Completing the quest / Talking to Sir Amik */
    fun L1345(): List<N> = l(
        S("Player", "Hello Sir Amik."),
        S("Sir Amik Varze", "Hello, friend!"),
        S("Sir Amik Varze", "You are supposed to be looking for Solus Dellagar!"),
        S("Sir Amik Varze", "The insane magician who is loose once more upon these lands? Remember?"),
        S("Player", "But... I've already done that!"),
        S("Sir Amik Varze", "You have??? Then you must have some proof of your encounter!"),
        S("Sir Amik Varze", "A weapon perhaps, or an item of clothing?"),
        C("If the player lost the hat:", l(S("Player", "Well of course I do! I mean I did... Look, I lost it okay? Stop hassling me!"), S("Sir Amik Varze", "Look, I am very sorry [player name], but if you have no proof of your encounter, I can hardly promote you to be a full White Knight, now can I?"), S("Player", "Oh man... I think I've messed up... Maybe Savant can help me out somehow? I'd better speak to her."), A("end"))),
        C("If the player has the hat in the bank:", l(S("Player", "Well of course I do! I just happened to think it would be a good idea to leave it in the bank for safe keeping."), S("Sir Amik Varze", "Well bring it here so that I can authenticate your claim and make you a White Knight!"), A("end"))),
        C("If the player has the hat:", l(S("Player", "Well of course I do! I have it right here!"), S("Sir Amik Varze", "Well hand it over then, and let's see it!"), A("q:Congratulations! Quest complete!"), S("Sir Amik Varze", "Now that you are a White Knight I should perhaps explain a little about how our system works."), S("Sir Amik Varze", "Sadly we are not as rich as we once were, and there are many White Knights who foolishly lose their combat equipment."), S("Sir Amik Varze", "We do not think it fair to make a profit from our brethren, so we will sell you equipment at cost, and rebuy it at the same cost, but we will only sell equipment to those we consider responsible enough to"), S("Sir Amik Varze", "wield it correctly."), S("Sir Amik Varze", "By killing Black Knights, you will increase your reputation with us, by killing White Knights we will obviously think less of you."), S("Sir Amik Varze", "You can check your White Knight reputation level by looking at your quest journal for the Wanted! Quest, or Sir Vyvin will let you know what level you are at when you go to purchase equipment."), S("Sir Amik Varze", "Sir Vyvin can be found in Falador Castle, and he will sell you any equipment appropriate to your reputation level."), S("Sir Amik Varze", "Have fun, and go kill some Black Knights for me!"), S("Player", "Okay Amik, thanks for explaining!"), A("end"))),
    )

}
