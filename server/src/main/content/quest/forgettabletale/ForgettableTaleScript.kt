package content.quest.forgettabletale

import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption

/**
 * Every line of the quest's dialogue, generated word for word from the OSRS transcript (archive/online/osrs/
 * transcripts-quests/Transcript_Forgettable Tale....wikitext) by a script: one label per section of the transcript, an
 * option's branch at "<label>/o<n>" and a condition's at "<label>/c<n>". What a branch does (items, stages) is in
 * [Ft]: branch picks the condition, act runs the transcript's stage directions, done runs before a branch's last line.
 */
class FtTalk(private val start: String, private val who: String, private val item: String = "", private val company: String = "") : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ -> loadLabel(p, start) }
        label("other")
            exec { p, n -> Ft.other(p, n, start) }
        label("nofish")
            player("Hi there, Veldaban! Have you got any new quests for me?")
            npc(ChatAnim.OLD_NORMAL, 2129, "Not at the moment, no, $who.")
            player("That's too bad, I'm starting to get a little bored.")
            npc(ChatAnim.OLD_NORMAL, 2129, "Then perhaps you should try your hand at the Hemenster Fishing Contest.")
            player("Er, that's a bit of a random suggestion. Why would I go on a fishing contest?")
            npc(ChatAnim.OLD_NORMAL, 2129, "We dwarves don't know much about fishing, but a couple of our brothers at White Wolf Mountain want to win the competition.")
            player("Why would they want to do that if they don't know much about fishing?")
            npc(ChatAnim.OLD_NORMAL, 2129, "Ah, you see, the trophy is made of pure gold. And these dwarves in particular love gold.")
            player("Alright, sounds interesting, I'll check it out. White Wolf mountain, you said?")
            exec { p, n -> Ft.done(p, n, "nofish") }
            npc(ChatAnim.OLD_NORMAL, 2129, "Yes, you can speak to a dwarf at either side of the mountain.")
        label("v_start")
            npc(ChatAnim.OLD_NORMAL, 2129, "$who! Have you heard?")
            player("You mean, half the world has suddenly become a sailor?")
            npc(ChatAnim.OLD_NORMAL, 2129, "No, not that. It's the Red Axe!")
            player("What have those grumpy little guys done now?")
            npc(ChatAnim.OLD_NORMAL, 2129, "They've left the city! They were already boycotting the trade floor, but now they've completely left the city.")
            player("Oh dear, is that serious?")
            npc(ChatAnim.OLD_NORMAL, 2129, "It's never happened before! At the moment it's unclear yet if they've left the Consortium as well. The directors are in turmoil!")
            player("So what happens now?")
            exec { p, n -> Ft.done(p, n, "v_start") }
            npc(ChatAnim.OLD_NORMAL, 2129, "Well... I may require your services again. Are you interested in hearing more?")
            options(DialogueOption("v_start/o0", "Very interested!", skipPlayer = true), DialogueOption("v_start/o1", "Some other time, perhaps.", skipPlayer = true))
            label("v_start/o0")
                player("Very interested!")
                npc(ChatAnim.OLD_NORMAL, 2129, "We need some more information about what the Red Axe is up to.")
                player("Are you asking me to... spy on them? Isn't that treason?")
                npc(ChatAnim.OLD_NORMAL, 2129, "The other directors of the Consortium don't think so and are likely to expel the Red Axe completely anyway.")
                player("So where would you like me to go?")
                npc(ChatAnim.OLD_NORMAL, 2129, "That's the problem. We don't know where they moved their headquarters to. But we may have one lead...")
                player("Yes?")
                exec { p, n -> Ft.done(p, n, "v_start/o0") }
                npc(ChatAnim.OLD_NORMAL, 2129, "There is a dwarf, all the way to the northeast in Keldagrim-East. He talks about kebabs a lot. Don't suppose you've met him?")
                options(DialogueOption("v_start/o0/o0", "Yes.", skipPlayer = true), DialogueOption("v_start/o0/o1", "No.", skipPlayer = true))
                label("v_start/o0/o0")
                    player("Yes, I do believe I have. Smashed glasses, wrecked house? Poor personal hygiene standards? Brother or cousin to that other drunken dwarf?")
                    npc(ChatAnim.OLD_NORMAL, 2129, "That's him, poor fellow. He didn't always used to be like that.")
                    goto("v_start/cont")
                label("v_start/o0/o1")
                    player("No, I don't believe so.")
                    npc(ChatAnim.OLD_NORMAL, 2129, "He lives in his brother's house.")
                    npc(ChatAnim.OLD_NORMAL, 2129, "Or was it his cousin?")
                    npc(ChatAnim.OLD_NORMAL, 2129, "In any case, he's a bit of a drunk these days. Well, when I say a bit, he's actually smashed all the time.")
                    goto("v_start/cont")
                    label("v_start/cont")
                    npc(ChatAnim.OLD_NORMAL, 2129, "But he seems to know something about the Red Axe for some odd reason. He speaks of them sometimes in one of his many rants.")
                    npc(ChatAnim.OLD_NORMAL, 2129, "Problem is, no one believes him. Everyone thinks he's completely mad. And perhaps they're right.")
                    npc(ChatAnim.OLD_NORMAL, 2129, "But if he does indeed know something about the Red Axe or where their headquarters may be, we need to find out.")
                    exec { p, n -> Ft.done(p, n, "v_start/o0/o1") }
                    npc(ChatAnim.OLD_NORMAL, 2129, "What do you say then, $who? Do you want to help the Black Guard with this?")
                    options(DialogueOption("v_start/o0/o1/o0", "Yes.", skipPlayer = true), DialogueOption("v_start/o0/o1/o1", "No.", skipPlayer = true), title = "Start the Forgettable Tale... quest?")
                    label("v_start/o0/o1/o0")
                        player("Sounds like just the job for me!")
                        npc(ChatAnim.OLD_NORMAL, 2129, "Excellent, good luck to you in your quest! May Guthix protect you!")
                        exec { p, n -> Ft.act(p, n, "v_start/o0/o1/o0", "qact|A cutscene plays, showing the statu") }
                        exec { p, n -> Ft.done(p, n, "v_start/o0/o1/o0") }
                        player("Well, here I am... at the drunken dwarf's relative's residence, who is also drunken. I wonder what drunken tales he can tell me.")
                    label("v_start/o0/o1/o1")
                        player("No, I try to stay away from drunken dwarves.")
                        player("Although I wish they would try to stay away from me too...")
                        exec { p, n -> Ft.done(p, n, "v_start/o0/o1/o1") }
                        npc(ChatAnim.OLD_NORMAL, 2129, "Very well. Come back when you change your mind.")
            label("v_start/o1")
                player("Some other time, perhaps.")
                exec { p, n -> Ft.done(p, n, "v_start/o1") }
                npc(ChatAnim.OLD_NORMAL, 2129, "Very well.")
        label("v_again")
            npc(ChatAnim.OLD_NORMAL, 2129, "How goes the search for the Red Axe?")
            exec { p, n -> Ft.done(p, n, "v_again") }
            player("Haven't found them yet, sorry.")
        label("dd_first")
            options(DialogueOption("other", "Hello there! Are you alright?", skipPlayer = true), DialogueOption("dd_first/o1", "I need to know about the Red Axe...", skipPlayer = true))
            label("dd_first/o1")
                player("I need to know about the Red Axe...")
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "THE RED AXE WILL COME FOR YOU!")
                player("What, what do you mean?")
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I don't know... I c-c-c-can't think shtraight when I'm *hic* sober.")
                player("You don't look very sober to me!")
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "DON'T contradict me! Or I won't tell you about ehm... about the... whatever it is you wanted to know.")
                player("Have you ever considered to stop drinking? It's bad for you.")
                exec { p, n -> Ft.done(p, n, "dd_first/o1") }
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I'll shtop, right after you get me shome of the good shtuff!")
        label("dd_beer")
            options(DialogueOption("other", "Hello there! Are you alright?", skipPlayer = true), DialogueOption("dd_beer/o1", "I need to know about the Red Axe...", skipPlayer = true))
            label("dd_beer/o1")
                player("I need to know about the Red Axe...")
                exec { p, n -> Ft.done(p, n, "dd_beer/o1") }
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Did you get me shome of the good stuff yet?")
                exec { p, n -> loadLabel(p, "dd_beer/o1/c" + Ft.branch(p, n, "dd_beer/o1")) }
                label("dd_beer/o1/c0")
                    player("Yes, here you go.")
                    exec { p, n -> Ft.act(p, n, "dd_beer/o1/c0", "tact|gives=beer") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "What wash that? *hic* No no no, this ish noooooo good! I want some of the REALLY good stuff.")
                    player("What's the REALLY good stuff then?")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Some of them original Kelda Stout! Ash blue ash the river! Ash strong ash ole Dondakan's rock. Ash foul tasting ash ash.")
                    player("Hey, er, I don't think that's good for you.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I know, but get me shome of it anyway. 'ere, have a seed.")
                    player("What am I supposed to do with a seed?")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "You silly human! Silly shilly silly *hic* hman. You need FOUR seeds, and grow them into hops.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Hop hop hop! *hic*")
                    player("Where do I get the other seeds then?")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Some of me drinking buddies might have 'em. They're quite rare, you shee. Oh yesh, quite rare.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Drinking buddies. Yes, find me some drinking buddies. No, find the other seeds. Yes.")
                    player("Right, I think what you're trying to say is... I need to find some other drunken dwarves, collect Kelda seeds from them until I have four, then grow them into hops so I can make Kelda stout.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "You're awfully shmart for a human!")
                    exec { p, n -> Ft.done(p, n, "dd_beer/o1/c0") }
                    player("Maybe that's just because I don't drink as much as you.")
                    exec { p, n -> Ft.act(p, n, "dd_beer/o1/c0", "tact|receives=Kelda seed") }
                label("dd_beer/o1/c1")
                    player("No, sorry.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Jusht pop down to the Laughing Miner and get some, will you?")
                    player("The Laughing Miner?")
                    exec { p, n -> Ft.done(p, n, "dd_beer/o1/c1") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "It'sh the pub to the... er. North. No, shouth. South.")
        label("dd_seeds")
            options(DialogueOption("other", "Hello there! Are you alright?", skipPlayer = true), DialogueOption("dd_seeds/o1", "I need to know about the Red Axe...", skipPlayer = true))
            label("dd_seeds/o1")
                player("I need to know about the Red Axe...")
                exec { p, n -> Ft.done(p, n, "dd_seeds/o1") }
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Got me my Kelda stout?")
                exec { p, n -> loadLabel(p, "dd_seeds/o1/c" + Ft.branch(p, n, "dd_seeds/o1")) }
                label("dd_seeds/o1/c0")
                    exec { p, n -> Ft.done(p, n, "dd_seeds/o1/c0") }
                    player("Not yet, no. I'm still trying to collect all of the seeds.")
                label("dd_seeds/o1/c1")
                    player("I'm having some problems with the seeds...")
                    exec { p, n -> Ft.done(p, n, "dd_seeds/o1/c1") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Oh, you bothershome human. Here.")
                    exec { p, n -> Ft.act(p, n, "dd_seeds/o1/c1", "tact|receives=Kelda seed") }
                label("dd_seeds/o1/c2")
                    exec { p, n -> Ft.done(p, n, "dd_seeds/o1/c2") }
                    player("Not yet, no. I need to grow my seeds into hops first.")
        label("barmaid")
            npc(ChatAnim.OLD_NORMAL, 2178, "Welcome to the Laughing Miner pub, human traveller.")
            options(DialogueOption("other", "Who is that man walking around outside?", skipPlayer = true), DialogueOption("other", "I'd like a beer please.", skipPlayer = true), DialogueOption("other", "I'd like some food please.", skipPlayer = true), DialogueOption("barmaid/o3", "I'd like a Kelda stout please.", skipPlayer = true), DialogueOption("other", "I have to go.", skipPlayer = true))
            label("barmaid/o3")
                player("I'd like a Kelda stout please.")
                npc(ChatAnim.OLD_NORMAL, 2178, "Sorry, we've stopped serving those. The seeds were too hard to get.")
                exec { p, n -> Ft.done(p, n, "barmaid/o3") }
                player("Yeah, tell me about it.")
        label("rowdy_first")
            player("Hold on a second there, I need your help!")
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Help, from me? You musht be more drunk than I am.")
            player("No, I try not to get drunk, it's not good for you. But I do need help in brewing some beer.")
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Mmmm, beer.")
            player("I need to brew Kelda stout, but I haven't got enough seeds to grow the hops.")
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Mmmm, Kelda stout.")
            player("Do you know where I can find any seeds?")
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "I might... oh yeah, I jusht might have a sheed like that.")
            player("But you're not going to just give it to me, are you?")
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "No.")
            player("Alright then, what do you want for it?")
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Lemme think... oh yesh. Get me... $item.")
            player("What?? Where am I going to get that!")
            exec { p, n -> Ft.done(p, n, "rowdy_first") }
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "You can at least make the effort.")
        label("rowdy_again")
            player("Do you have any Kelda seeds?")
            exec { p, n -> Ft.done(p, n, "rowdy_again") }
            npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Where's my ehm... What wash it again? Oh yesh... $item.")
            exec { p, n -> loadLabel(p, "rowdy_again/c" + Ft.branch(p, n, "rowdy_again")) }
            label("rowdy_again/c0")
                player("Look, I've got it here!")
                npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Shplendid! Give that to me please!")
                exec { p, n -> Ft.act(p, n, "rowdy_again/c0", "tact|gives=item") }
                exec { p, n -> Ft.act(p, n, "rowdy_again/c0", "tact|receives=Kelda seed") }
                player("Now how about those seeds?")
                npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Well, I've got a Kelda hop seed right here! Pashed down generation after generation in my family...")
                player("Wow, really?")
                npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Nah, I'm just kidding! Here, have the seed, you won't catch me farming in shome dirt patch anyway!")
                player("I suppose you wouldn't ever have a proper job or do some decent hard work, no.")
                npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "What wash that?")
                exec { p, n -> Ft.done(p, n, "rowdy_again/c0") }
                player("Nothing...")
            label("rowdy_again/c1")
                player("I'm still looking for that.")
                exec { p, n -> Ft.done(p, n, "rowdy_again/c1") }
                npc(ChatAnim.OLD_DRUNK_RIGHT, 2187, "Look a little harder!")
        label("khorvak")
            options(DialogueOption("other", "Talk about multicannon schematics.", skipPlayer = true), DialogueOption("khorvak/o1", "Talk about Kelda hop seeds.", skipPlayer = true))
            label("khorvak/o1")
                player("Hello there. I'm looking for some Kelda hop seeds.")
                npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Oh, we've got an expert here! Kelda shtout is delishious!")
                player("It sounds ghastly to me. But I want to brew some to help out, errr, a friend of mine.")
                npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Oh, I've got a sheed you might like to borrow!")
                player("Borrow?? How can I borrow a seed? I can hardly give it back once I've grown it.")
                exec { p, n -> Ft.done(p, n, "khorvak/o1") }
                npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Then we've got no deal!")
                goto("khorvak/o1/deal")
                label("khorvak/o1/deal")
                options(DialogueOption("khorvak/o1/o0", "What if I offer you a drink?", skipPlayer = true), DialogueOption("khorvak/o1/o1", "No wait, I want to borrow it after all.", skipPlayer = true))
                label("khorvak/o1/o0")
                    player("What if I offer you a drink?")
                    exec { p, n -> Ft.done(p, n, "khorvak/o1/o0") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Ah, err, are you offering?")
                    exec { p, n -> loadLabel(p, "khorvak/o1/o0/c" + Ft.branch(p, n, "khorvak/o1/o0")) }
                    label("khorvak/o1/o0/c0")
                        player("I just thought I'd save myself the trouble of waiting for you to ask me this time.")
                        npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "I've never ashked you for a drink in my life!")
                        player("No, but it seems just about everyone else has!")
                        npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Well it'sh hardly a big deal, ish it? We've got a huge shupply of dwarven shtouts right here.")
                        player("That's not the point!")
                        npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "And a dwarven shtout against a Kelda hop seed? I'm not sure if that'sh a fair trade.")
                        player("Look!")
                        player("Dwarven stout, here!")
                        player("Now do you want it or not? I'm not asking you again!")
                        npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Alright, you talked me into it.")
                        exec { p, n -> Ft.act(p, n, "khorvak/o1/o0/c0", "tact|gives=dwarven stout") }
                        exec { p, n -> Ft.act(p, n, "khorvak/o1/o0/c0", "tact|receives=Kelda seed") }
                        exec { p, n -> Ft.done(p, n, "khorvak/o1/o0/c0") }
                        npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Hmm, that shtout was delicious... here, have my invaluable Kelda hop sheed now, it wash my lasht one.")
                    label("khorvak/o1/o0/c1")
                        player("Er, well, I was going to offer you a dwarven stout, but I seem to have left it in my other pants.")
                        npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Haha, you make me laugh human!")
                        player("Shtouts are just on the table over there, help yourshelf!")
                label("khorvak/o1/o1")
                    player("No wait, I want to borrow it after all.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "You are going to give it back after you're done widdit, right?")
                    player("Of course, of course! After I've grown my Kelda seeds into hops, then harvested the hops and brewed my Kelda stout... sure, I'll give you back your seed!")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "That'sh very deshent of you, human.")
                    player("Only too happy to help!")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Hey, err... wait... wait a second! Hey, wait!")
                    player("Err, yes?")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "How are you goin' to give me back my sheed once you've made the Kelda stout? You'll be too drunk to find your way back here!")
                    player("Oh, don't worry... like I said, it's not for myself, it's for a friend.")
                    exec { p, n -> Ft.done(p, n, "khorvak/o1/o1") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "That'sh alright then, here you go.")
                    exec { p, n -> Ft.act(p, n, "khorvak/o1/o1", "tact|receives=Kelda seed") }
        label("khorvak_again")
            options(DialogueOption("other", "Talk about multicannon schematics.", skipPlayer = true), DialogueOption("khorvak_again/o1", "Talk about Kelda hop seeds.", skipPlayer = true))
            label("khorvak_again/o1")
                player("I'm still looking for some Kelda hop seeds.")
                npc(ChatAnim.OLD_DRUNK_LEFT, 1842, "Oh, I've got a sheed you might like to borrow!")
                goto("khorvak/o1/deal")
        label("barman")
            npc(ChatAnim.OLD_NORMAL, 2179, "Yes? Can I help you with something?")
            options(DialogueOption("other", "A beer please.", skipPlayer = true), DialogueOption("other", "A dwarven stout please.", skipPlayer = true), DialogueOption("other", "A fine wine please.", skipPlayer = true), DialogueOption("barman/o3", "A Kelda stout please.", skipPlayer = true), DialogueOption("other", "Nothing, thanks", skipPlayer = true))
            label("barman/o3")
                player("I'd like a Kelda stout please.")
                npc(ChatAnim.OLD_NORMAL, 2179, "We don't serve that sort of brew here, this is a high class establishment!")
                player("Oh, I'm sorry... perhaps you can tell me where to get some then?")
                npc(ChatAnim.OLD_NORMAL, 2179, "If you insist. You might want to try the Laughing Miner in East. If anyone is selling that, it would be them.")
                npc(ChatAnim.OLD_NORMAL, 2179, "But I doubt it. Kelda stout is very rare these days. Fortunately.")
                exec { p, n -> Ft.done(p, n, "barman/o3") }
                player("Alright, I'll check it out, thanks.")
        label("gauss")
            npc(ChatAnim.OLD_HAPPY, 2196, "A good day to you, sir!")
            player("And to you!")
            player("Say, you know a lot about beer, right?")
            npc(ChatAnim.OLD_HAPPY, 2196, "A fair bit if I say so myself, yes. What do you want to know?")
            player("Do you know anything about Kelda stout?")
            npc(ChatAnim.OLD_HAPPY, 2196, "Ah, very rare that is! Very rare indeed. This place doesn't stock it. Don't think the Laughing Miner does either.")
            player("Yes, that's what I heard, so I'm going to brew it myself.")
            npc(ChatAnim.OLD_HAPPY, 2196, "Then you'll probably need some seeds!")
            player("Have you got any?")
            exec { p, n -> Ft.done(p, n, "gauss") }
            npc(ChatAnim.OLD_HAPPY, 2196, "Have a toast to our good health with me and I'll tell you!")
            goto("gauss/toast")
            label("gauss/toast")
            exec { p, n -> loadLabel(p, "gauss/c" + Ft.branch(p, n, "gauss")) }
            label("gauss/c0")
                player("Drinking is bad for you, but I'll make an exception this time.")
                npc(ChatAnim.OLD_HAPPY, 2196, "Hurrah for the human!")
                player("Cheers!")
                npc(ChatAnim.OLD_HAPPY, 2196, "Cheers!")
                exec { p, n -> Ft.act(p, n, "gauss/c0", "qact|Gauss and the player toast") }
                exec { p, n -> Ft.act(p, n, "gauss/c0", "tact|receives=Kelda seed") }
                exec { p, n -> Ft.done(p, n, "gauss/c0") }
                npc(ChatAnim.OLD_HAPPY, 2196, "That was fun! Here, I've got one Kelda seed left. A sociable chap like you is more than welcome to it.")
            label("gauss/c1")
                player("I don't have anything suitable to toast with.")
                exec { p, n -> Ft.done(p, n, "gauss/c1") }
                npc(ChatAnim.OLD_HAPPY, 2196, "Then go get something from the bar!")
        label("gauss_again")
            player("So did you have any Kelda seeds?")
            npc(ChatAnim.OLD_HAPPY, 2196, "Were you going to have a toast to our good health?")
            goto("gauss/toast")
        label("noperm")
            exec { p, n -> Ft.done(p, n, "noperm") }
            player("I'd better ask the gardener for permission to use this patch first.")
        label("rind_first")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            player("I have four Kelda seeds here, but need some advice on growing them.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Marvelous, those seeds are quite rare don't you know!")
            npc(ChatAnim.OLD_NORMAL, 2170, "First of all, you must remember that these seeds only grow underground. Sunlight is harmful to them, for some strange reason.")
            npc(ChatAnim.OLD_NORMAL, 2170, "There is a patch in the palace garden that you're more than welcome to use.")
            player("Thanks! Is there anything else I need to know?")
            npc(ChatAnim.OLD_NORMAL, 2170, "Just take care of the weed in the patch and plant your seeds. They'll grow into hops very quickly, if you're lucky. Kelda seeds have a remarkably fast grow rate.")
            exec { p, n -> Ft.done(p, n, "rind_first") }
            player("Thank you! Your advice is much appreciated!")
        label("rind_again")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            player("I think I need some more help with this whole farming business.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Just get rid of the weeds in the patch, plant you seeds and wait for the hops to grow. The miracle of nature will do the rest!")
            player("Do I have to wait here all this time then?")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes and no. Yes, you do have to wait, but no, you don't have to stay here. You can help out people in the city, for instance, there's always someone who needs help with an urgent job.")
            player("You mean the mining companies? I did jobs for them, they're not very profitable.")
            npc(ChatAnim.OLD_NORMAL, 2170, "No no, just people like shopkeepers and such, they're quite willing to teach you things in exchange for the jobs as well.")
            npc(ChatAnim.OLD_NORMAL, 2170, "But here, tell you what, I'll give you some seeds if you can deliver this letter to a friend in Falador.")
            player("Do I have to do that? I just want to grow my hops and get on with my quest for Veldaban.")
            exec { p, n -> Ft.done(p, n, "rind_again") }
            npc(ChatAnim.OLD_NORMAL, 2170, "Oh no, you don't have to do it all, I just thought you wanted something to do while you were waiting.")
            options(DialogueOption("rind_again/o0", "Alright, I'll deliver that letter for you.", skipPlayer = true), DialogueOption("rind_again/o1", "I'd rather just sit here and stare at this patch, thanks.", skipPlayer = true))
            label("rind_again/o0")
                player("Alright, I'll deliver that letter for you.")
                npc(ChatAnim.OLD_NORMAL, 2170, "Happy to hear that! His name is Elstan, he lives just south of Falador.")
                exec { p, n -> Ft.act(p, n, "rind_again/o0", "tact|receives=Letter (Forgettable Tale") }
                exec { p, n -> Ft.done(p, n, "rind_again/o0") }
                player("I'll be right back!")
            label("rind_again/o1")
                player("I'd rather just sit here and stare at this patch, thanks.")
                exec { p, n -> Ft.done(p, n, "rind_again/o1") }
                npc(ChatAnim.OLD_NORMAL, 2170, "Very well. That can be quite relaxing, actually, I often do it myself.")
        label("rind_letter")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            exec { p, n -> Ft.done(p, n, "rind_letter") }
            npc(ChatAnim.OLD_NORMAL, 2170, "Hello again, $who! Have you been able to deliver that letter yet?")
            options(DialogueOption("rind_letter/o0", "No, I haven't been to Falador yet, but I will soon.", skipPlayer = true), DialogueOption("rind_letter/o1", "No, I've decided not to deliver it after all.", skipPlayer = true), DialogueOption("rind_letter/o2", "No, sorry, I've lost your letter.", skipPlayer = true, optionIf = { p, _ -> Ft.lostLetter(p) }))
            label("rind_letter/o0")
                player("No, I haven't been to Falador yet, but I will soon.")
                exec { p, n -> Ft.done(p, n, "rind_letter/o0") }
                npc(ChatAnim.OLD_NORMAL, 2170, "Much appreciated, $who!")
            label("rind_letter/o1")
                player("No, I've decided not to deliver it after all.")
                npc(ChatAnim.OLD_NORMAL, 2170, "Oh, I'm sad to hear that.")
                exec { p, n -> Ft.done(p, n, "rind_letter/o1") }
                npc(ChatAnim.OLD_NORMAL, 2170, "Oh well, I'll see if I can find someone else instead.")
                exec { p, n -> Ft.act(p, n, "rind_letter/o1", "tact|gives=Letter (Forgettable Tale") }
            label("rind_letter/o2")
                player("No, sorry, I lost your letter.")
                exec { p, n -> Ft.done(p, n, "rind_letter/o2") }
                npc(ChatAnim.OLD_NORMAL, 2170, "That's a little clumsy, $who! Here, I've got a copy, please deliver this one instead.")
        label("elstan")
            player("Hello there. Are you Elstan?")
            npc(ChatAnim.FRIENDLY, 2323, "Why yes, I am. Have I become that well known?")
            player("Well, I've got a letter here from your friend in Keldagrim.")
            npc(ChatAnim.FRIENDLY, 2323, "Ah, you mean Rind? Great to hear from the little fellow again. Can I see it please?")
            player("Of course.")
            exec { p, n -> Ft.act(p, n, "elstan", "tact|gives=Letter (Forgettable Tale") }
            exec { p, n -> Ft.done(p, n, "elstan") }
            npc(ChatAnim.FRIENDLY, 2323, "Most enlightening. Please give him my regards next time you see him, I look forward to the next conference.")
        label("rind_delivered")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            player("I've delivered your letter to Elstan, he told me to give you his regards.")
            exec { p, n -> Ft.done(p, n, "rind_delivered") }
            npc(ChatAnim.OLD_NORMAL, 2170, "Wonderful, that's just wonderful! Here, have these two seeds as a reward. They may not be Kelda hop seeds, but you should be able to grow a decent amount of herbs with them.")
            exec { p, n -> Ft.act(p, n, "rind_delivered", "tact|receives=two marrentill seeds") }
        label("rind_after")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            npc(ChatAnim.OLD_NORMAL, 2170, "How are you getting along with growing your seeds into hops, $who?")
            exec { p, n -> Ft.done(p, n, "rind_after") }
            player("Hmm, I'm not sure... let me check the patch.")
        label("rind_harvested")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            player("I've grown my seeds into hops, but I have no idea what to do with them. Can you turn them into stout for me please?")
            npc(ChatAnim.OLD_NORMAL, 2170, "Haha, it doesn't quite work like that, I'm afraid!")
            npc(ChatAnim.OLD_NORMAL, 2170, "You will have to bring your hops to a brewery.")
            player("Where's the nearest brewery then?")
            npc(ChatAnim.OLD_NORMAL, 2170, "Oh, there's one in Keldagrim-East, upstairs in the Laughing Miner. They brew their own beer they do.")
            player("How does it work though?")
            npc(ChatAnim.OLD_NORMAL, 2170, "I'm sure someone there will be able to help you out, it's not my specialty you see.")
            exec { p, n -> Ft.done(p, n, "rind_harvested") }
            player("Alright, thanks a lot!")
        label("rind_lost")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            player("I've grown my seeds into hops, but I seem to have mislaid them.")
            exec { p, n -> Ft.act(p, n, "rind_lost", "tact|receives=Kelda hops") }
            exec { p, n -> Ft.done(p, n, "rind_lost") }
            npc(ChatAnim.OLD_NORMAL, 2170, "Ah! Fortunately I found some hops after your recent harvest. Here, I believe this belongs to you.")
        label("dd_hops")
            options(DialogueOption("other", "Hello there! Are you alright?", skipPlayer = true), DialogueOption("dd_hops/o1", "I need to know about the Red Axe...", skipPlayer = true))
            label("dd_hops/o1")
                player("I need to know about the Red Axe...")
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I want my Kelda shtout!")
                exec { p, n -> Ft.done(p, n, "dd_hops/o1") }
                player("My hops still need fermenting, sorry.")
        label("rind_brewing")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            player("I'm brewing my hops into Kelda stout, but it seems to be taking an awfully long time.")
            exec { p, n -> Ft.done(p, n, "rind_brewing") }
            npc(ChatAnim.OLD_NORMAL, 2170, "Just have patience, my young friend! Have a wander around town, see if anyone has jobs for you!")
        label("rind_brewed")
            player("I need some help.")
            npc(ChatAnim.OLD_NORMAL, 2170, "Yes, $who? What can a humble gardener like myself help you with?")
            player("I'm just so angry, my hops aren't fermenting at all. I want my Kelda stout!")
            npc(ChatAnim.OLD_NORMAL, 2170, "Now now, my young human friend! Are you sure about that?")
            exec { p, n -> Ft.done(p, n, "rind_brewed") }
            npc(ChatAnim.OLD_NORMAL, 2170, "Perhaps you should go back to the brewery, I wouldn't be surprised if your stout has fermented by now.")
        label("drink")
            exec { p, n -> Ft.done(p, n, "drink") }
            player("This stout seems absolutely vile and disgusting. Besides, I'm supposed to bring it to my drunken, kebab obsessed friend.")
        label("barmaid2")
            npc(ChatAnim.OLD_NORMAL, 2178, "Welcome to the Laughing Miner pub, human traveller.")
            options(DialogueOption("other", "Who is that man walking around outside?", skipPlayer = true), DialogueOption("other", "I'd like a beer please.", skipPlayer = true), DialogueOption("other", "I'd like some food please.", skipPlayer = true), DialogueOption("barmaid2/o3", "I'd like a Kelda stout please.", skipPlayer = true), DialogueOption("other", "I have to go.", skipPlayer = true))
            label("barmaid2/o3")
                exec { p, n -> Ft.done(p, n, "barmaid2/o3") }
                player("I'd like a Kelda stout please")
                exec { p, n -> loadLabel(p, "barmaid2/o3/c" + Ft.branch(p, n, "barmaid2/o3")) }
                label("barmaid2/o3/c0")
                    npc(ChatAnim.OLD_NORMAL, 2178, "They're quite hard to come by, and I believe you've already got one.")
                    exec { p, n -> Ft.done(p, n, "barmaid2/o3/c0") }
                    player("Oh yes.")
                label("barmaid2/o3/c1")
                    npc(ChatAnim.OLD_NORMAL, 2178, "Here, I found a little left over Kelda stout, just enough for a glass. Take it.")
                    player("Wow, for free?")
                    exec { p, n -> Ft.act(p, n, "barmaid2/o3/c1", "tact|receives=Kelda stout") }
                    npc(ChatAnim.OLD_NORMAL, 2178, "I don't think I'd be able to sell it to anyone.")
                    exec { p, n -> Ft.done(p, n, "barmaid2/o3/c1") }
                    npc(ChatAnim.OLD_NORMAL, 2178, "So yes, go ahead.")
        label("barman2")
            npc(ChatAnim.OLD_NORMAL, 2179, "Yes? Can I help you with something?")
            options(DialogueOption("other", "A beer please.", skipPlayer = true), DialogueOption("other", "A dwarven stout please.", skipPlayer = true), DialogueOption("other", "A fine wine please.", skipPlayer = true), DialogueOption("barman2/o3", "A Kelda stout please.", skipPlayer = true), DialogueOption("other", "Nothing, thanks", skipPlayer = true))
            label("barman2/o3")
                player("I'd like a Kelda stout please.")
                npc(ChatAnim.OLD_NORMAL, 2179, "They're not easy to come by... and I believe you already have one?")
                exec { p, n -> Ft.done(p, n, "barman2/o3") }
                player("Oh yes, you're right.")
        label("dd_stout")
            options(DialogueOption("other", "Hello there! Are you alright?", skipPlayer = true), DialogueOption("dd_stout/o1", "I need to know about the Red Axe...", skipPlayer = true))
            label("dd_stout/o1")
                player("I need to know about the Red Axe...")
                exec { p, n -> Ft.done(p, n, "dd_stout/o1") }
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I want my Kelda shtout!")
                exec { p, n -> loadLabel(p, "dd_stout/o1/c" + Ft.branch(p, n, "dd_stout/o1")) }
                label("dd_stout/o1/c0")
                    player("Haven't got any on me, sorry.")
                    exec { p, n -> Ft.done(p, n, "dd_stout/o1/c0") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Well hurry up! I'm dying of thirsht!")
                label("dd_stout/o1/c1")
                    player("I've got some Kelda stout right here. I just brewed it in the Laughing Miner!")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Now there'sh a good human, gimme that!")
                    player("Are you sure? This is pretty bad stuff.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "You want to hear about the Red Kebabsh or what? I mean... the Red Axe.")
                    exec { p, n -> Ft.act(p, n, "dd_stout/o1/c1", "tact|gives=Kelda stout") }
                    player("Here you go then.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Ooooh, THAT'sh the good shtuff!")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "The Red Axe? You want to know about them, do you? Then let me tell you my tale. It is long and quite unforgettable...")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "A long time ago, quite a while ago, yes... I resigned from my mining company, the Magenta Accordion.")
                    player("The what? The Magenta Accordion? That's not a mining company!")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "It is, it is! It's one of the many minor companies, not part of the Consortium.")
                    player("Alright, if you say so...")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "Right, so I had just left my company. I'd had enough of slaving away in the mines and decided to become an explorer. Oh yes, like my cousin.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I explored this old mine, you know, just south of Keldagrim. I think it's boarded up now. Some amazing things I saw there.")
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "First of all...")
                    exec { p, n -> Ft.act(p, n, "dd_stout/o1/c1", "qact|Screen fades") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "...and then I nearly fell into the Abyss! But I...")
                    exec { p, n -> Ft.act(p, n, "dd_stout/o1/c1", "qact|Screen fades") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "...so I had to run for my life, but then...")
                    exec { p, n -> Ft.act(p, n, "dd_stout/o1/c1", "qact|Screen fades") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "...pink dragons...")
                    exec { p, n -> Ft.act(p, n, "dd_stout/o1/c1", "qact|Screen fades") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "...and I don't really remember anything after that. People think I'm a drunken fool.")
                    player("That was very interesting! I'll ignore that part with the pink dragons though...")
                    player("But I shall investigate that tunnel immediately! South of the cart station, just south of the carts to White Wolf mountain?")
                    exec { p, n -> Ft.done(p, n, "dd_stout/o1/c1") }
                    npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "If you shay sho... I just want to smash up shome shtuff now.")
        label("dd_after")
            options(DialogueOption("other", "Hello there! Are you alright?", skipPlayer = true), DialogueOption("dd_after/o1", "I need to know about the Red Axe...", skipPlayer = true))
            label("dd_after/o1")
                player("I need to know about the Red Axe...")
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I don't know anyshing about the Red Kebabs.")
                player("But that tale you told me!")
                exec { p, n -> Ft.done(p, n, "dd_after/o1") }
                npc(ChatAnim.OLD_DRUNK_LEFT, 2203, "I don't know what you're *hic* talking 'bout.")
        label("v_story")
            npc(ChatAnim.OLD_NORMAL, 2129, "How goes the search for the Red Axe?")
            player("I think I'm on to something! Something about a disused mine tunnel southeast of town.")
            exec { p, n -> Ft.done(p, n, "v_story") }
            npc(ChatAnim.OLD_NORMAL, 2129, "Happy to hear that, $who! Please go and check it out!")
        label("cond1")
            options(DialogueOption("cond1/o0", "Ask about closed off tunnel.", skipPlayer = true), DialogueOption("other", "Ask any other question.", skipPlayer = true))
            label("cond1/o0")
                player("Excuse me, can you tell me what's behind that boarded up tunnel to the south?")
                npc(ChatAnim.OLD_NORMAL, 2183, "Why, that part of the mines hasn't been used in a long time. I don't rightly know what you would find behind there.")
                player("I need to go through there. Can you open up the tunnel for me?")
                npc(ChatAnim.OLD_NORMAL, 2183, "I don't have the authority to do that kind of thing.")
                player("Then who do I talk to? I really need to get in.")
                exec { p, n -> Ft.done(p, n, "cond1/o0") }
                npc(ChatAnim.OLD_NORMAL, 2183, "I don't know. Perhaps you have an influential friend?")
        label("cond2")
            options(DialogueOption("cond2/o0", "Ask about closed off tunnel.", skipPlayer = true), DialogueOption("other", "Ask any other question.", skipPlayer = true))
            label("cond2/o0")
                player("I really need to go through that tunnel.")
                npc(ChatAnim.OLD_NORMAL, 2183, "I can't help you, sorry.")
                player("At least tell me who can, please?")
                exec { p, n -> Ft.done(p, n, "cond2/o0") }
                npc(ChatAnim.OLD_NORMAL, 2183, "I don't know that either. Don't you have any influential friends in the city?")
        label("v_cond")
            npc(ChatAnim.OLD_NORMAL, 2129, "How goes the search for the Red Axe?")
            player("I think I may have a good lead now!")
            player("But I need some boarding removed, I need to go through some disused mine cart tunnels.")
            npc(ChatAnim.OLD_NORMAL, 2129, "I see... I cannot make that decision, I'm afraid. Speak to the director of $company, he may be able to help you.")
            exec { p, n -> Ft.done(p, n, "v_cond") }
            player("Ah yes, I'm a member now, they must be able to help!")
        label("director")
            npc(ChatAnim.OLD_NORMAL, "Hello $who! Have you seen the statue? It looks beautiful! It's a pity it's been overshadowed by the departure of the Red Axe.")
            options(DialogueOption("other", "It's an honour to meet you!", skipPlayer = true), DialogueOption("other", "Do you have any more tasks for me?", skipPlayer = true), DialogueOption("director/o2", "Can you help me with a boarded up tunnel?", skipPlayer = true), DialogueOption("other", "Thank you for your time.", skipPlayer = true))
            label("director/o2")
                player("Can you help me with a boarded up tunnel?")
                npc(ChatAnim.OLD_NORMAL, "Ah, and what would be lurking behind this particular tunnel?")
                player("I think it leads to something that might be related to the Red Axe.")
                npc(ChatAnim.OLD_NORMAL, "The Red Axe!")
                npc(ChatAnim.OLD_NORMAL, "This is indeed an important issue. They've gone too far this time. A major company willingly leaving the Consortium has never happened before.")
                player("Can you help me get the boarding removed then?")
                npc(ChatAnim.OLD_NORMAL, "Forthwith, $who, forthwith! I'll order the removal at once!")
                exec { p, n -> Ft.done(p, n, "director/o2") }
                player("Thanks! I'll investigate the tunnel immediately!")
        label("v_dir")
            npc(ChatAnim.OLD_NORMAL, 2129, "And? What of the Red Axe?")
            player("I will have lots to tell you soon, Veldaban!")
            exec { p, n -> Ft.done(p, n, "v_dir") }
            npc(ChatAnim.OLD_NORMAL, 2129, "Happy to hear that!")
        label("room1_enter")
            exec { p, n -> Ft.act(p, n, "room1_enter", "qact|Camera pans across the railroad") }
            exec { p, n -> Ft.done(p, n, "room1_enter") }
            player("I'm deep underground now, but how am I supposed to get across here?")
        label("blocked")
            exec { p, n -> Ft.done(p, n, "blocked") }
            player("This junction is blocked. I'd better go back to the start and find some way to make it go left or right.")
        label("deadend")
            exec { p, n -> Ft.done(p, n, "deadend") }
            player("I've come to a dead end. I'd better get back to the start.")
        label("listen")
            npc(ChatAnim.OLD_ANGRY1, 2413, "What's the new plan?")
            npc(ChatAnim.OLD_NORMAL, 2418, "Me dead human!")
            npc(ChatAnim.OLD_NORMAL, 2411, "No, not yet. He may still prove useful to us.")
            npc(ChatAnim.OLD_ANGRY1, 2413, "My axe on his head would be more useful!")
            npc(ChatAnim.OLD_NORMAL, 2411, "Forget about the human and the statue for now. Our experiments are more important.")
            npc(ChatAnim.OLD_ANGRY1, 2413, "We are nearly ready with our next test.")
            npc(ChatAnim.OLD_NORMAL, 2418, "More little fire lookers?")
            npc(ChatAnim.OLD_NORMAL, 2411, "This time they'll survive, I hope.")
            npc(ChatAnim.OLD_ANGRY1, 2413, "Our slaves are too weak, it will never work.")
            npc(ChatAnim.OLD_NORMAL, 2411, "Yes, things would have been so much easier with the statue.")
            npc(ChatAnim.OLD_ANGRY1, 2413, "It was a great plan! Sabotaging the base of the statue and bribing that boatman to crash into it!")
            npc(ChatAnim.OLD_NORMAL, 2411, "And we would have gotten away with it too, if it wasn't for that pesky human.")
            exec { p, n -> Ft.done(p, n, "listen") }
            player("Pesky human, huh? Well, I think I have enough info now. I'd better explore the rest of these mines.")
        label("listen_more")
            exec { p, n -> Ft.done(p, n, "listen_more") }
            player("I should stay and listen for a bit longer...")
        label("room3_enter")
            exec { p, n -> Ft.act(p, n, "room3_enter", "qact|Camera pans across the railroad") }
            exec { p, n -> Ft.done(p, n, "room3_enter") }
            player("Looks like another chasm I need to cross.")
        label("lib_more")
            exec { p, n -> Ft.done(p, n, "lib_more") }
            player("I should explore this room fully before moving on. I should be able to find out a little bit more.")
        label("crate_admin")
            exec { p, n -> Ft.done(p, n, "crate_admin") }
            player("Statistical data, salary structures, shopping lists... no, I don't think there's anything interesting here.")
        label("room5_enter")
            exec { p, n -> Ft.act(p, n, "room5_enter", "qact|Camera pans across the railroad") }
            exec { p, n -> Ft.done(p, n, "room5_enter") }
            player("What the Guthix is this? Another chasm? And even more tracks!")
        label("v_report")
            player("Veldaban, I must tell you something incredibly important!")
            npc(ChatAnim.OLD_NORMAL, 2129, "What is it, $who?")
            player("I must tell you about... about...")
            player("...about my incredible craving for a kebab. Mmm, kebabs. A kebab and a beer, that sounds great right now.")
            npc(ChatAnim.OLD_NORMAL, 2129, "Errr, are you alright? Don't you have any important information about the Red Axe?")
            player("Mmm, yes, I'll be perfectly alright... just after I've had my beer and a kebab. Yes. I'll have a beer and a kebab in the Laughing Miner. Yum!")
            player("Watch out kebabs, I come for you!")
            exec { p, n -> Ft.done(p, n, "v_report") }
            npc(ChatAnim.OLD_NORMAL, 2129, "Poor $who, I think you've been bewitched.")
        label("v_report2")
            npc(ChatAnim.OLD_NORMAL, 2129, "$who, I thought you had something important to tell me?")
            player("Yes... yes... Red... ehm. Red...")
            player("Red Kebab? Red Ale?")
            exec { p, n -> Ft.done(p, n, "v_report2") }
            player("I will feast on kebabs and beer! Ahahaha!")
        label("v_post")
            npc(ChatAnim.OLD_NORMAL, 2129, "What happened, $who, did you finish your assignment?")
            player("I think... I think I must have. It's so hard to remember.")
            npc(ChatAnim.OLD_NORMAL, 2129, "Please, try to!")
            player("I have this terrible headache.")
            player("I don't know, I think something terrible has happened, but everyone seems to think I'm an idiot for some reason...")
            npc(ChatAnim.OLD_NORMAL, 2129, "Don't worry, $who, I believe you. You must have been put under a spell of some sort to make you forget.")
            exec { p, n -> Ft.done(p, n, "v_post") }
            npc(ChatAnim.OLD_NORMAL, 2129, "I suppose we'll just have to wait and see what happens.")
    }
}

/** The papers of the Red Axe's library, word for word. */
object FtPapers {
    val BOATMAN_LETTER = arrayOf(
        "I am writing to advise you that our secret preparations to the statue have been completed. All you need to do now is hit it with your boat. Take some gullible human along when you do, the mines are crawling with them these days. The human will surely get the major blame.",
        "After this, the statue is going to be rebuilt in the image of our great director. You need not concern yourself with the how and why, but rest assured you will be compensated greatly.",
        "Regards,",
        "Colonel Grimsson of the Red Axe"
    )
    val INTRUDER_REPORT = arrayOf(
        "Report on Intruder",
        "We found a dwarf wandering in our mines. We weren't sure if he was a spy or simply an explorer, but we couldn't take any risks. We decided to send him back with his memory wiped, rather than put him to use as one of our test subjects. We can't afford having to explain another mysterious disappearance at this point. Additionally, we added something to the spell that would make him hungry for kebabs and thirsty for beer, so that whatever he can remember will be dismissed as the ravings of a drunken fool. Grunsh did a good job, he seems to be fitting in well. Nevertheless, the spell seems to have been a little bit too strong, the subject is unlikely to recover from his condition. His obsession with kebabs is a bit too extreme. Will tell Grunsh to adjust his spell next time."
    )
    val EMPLOYEE_RECORDS = arrayOf(
        "Red Axe Employee Records",
        "",
        "Hreidmar, director of the Red Axe (employee #1)",
        "Information classified.",
        "",
        "Grimsson, the butcher of Barendir (employee #4297)",
        "Grimsson was once a soldier in the dwarven army and quickly made his way up the ranks, up to colonel. He served with the Black Guard at Ice Mountain and in Kandarin. He was present at the battle of Barendir when he fought against an army of trolls. It was here that he got his nickname, the Butcher of Barendir, as he mercilessly killed the trolls even as they retreated in defeat. Here, also, he got his distinctive scar running across his forehead in a hand-to-hand battle with a particularly ferocious troll. After this battle Grimsson became more and more aggressive, even to his fellow dwarves. Following a particularly vicious attack on a comrade, he was dismissed from the Black Guard. Soon after, he was recruited by the Red Axe. Here he's learned to control his rage and become even stronger. By now, he has become the right hand dwarf of the director. While he holds no official rank, he is still often affectionately referred to as 'The Colonel'.",
        "",
        "Grunsh, Ogre Shaman (employee #38262)",
        "Found lost and near death in the ice cold mountains above Keldagrim, Grunsh was nearly mistaken for a troll at first. Taken in by the Red Axe and nursed back to health, it turned out that he was in fact a powerful ogre shaman. Intelligent by ogre standards, and steadfastly loyal to his rescuers, he has taken up a prominent position in the ranks of the Red Axe. This is primarily due to the fact that since dwarves cannot use magic, they must rely on other races as spellcasters. Grunsh fits the bill perfectly."
    )
}
