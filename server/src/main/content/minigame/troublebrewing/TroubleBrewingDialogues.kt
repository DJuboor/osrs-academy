package content.minigame.troublebrewing

import content.minigame.troublebrewing.TroubleBrewing.Refusal
import content.minigame.troublebrewing.TroubleBrewing.Team
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.shops.Shops
import core.tools.END_DIALOGUE

/*
 * Talk-to dialogues of Trouble Brewing: Fancy Dan, San Fan and Honest Jimmy, word for word from their OSRS wiki
 * transcripts (archive/online/osrs/pages-troublebrewing). The monkey's monkeyspeak lines have no transcript and are
 * written from the minigame page.
 */

private const val CAPTAIN_BRAINDEATH = 2827

/** Why a recruiter turns someone away, or null when they may join. Shared by talk-to and Join-Crew. */
private fun refusalLabel(player: Player, team: Team): String? = when (TroubleBrewing.refusal(player, team)) {
    Refusal.COOKING -> "cooking"
    Refusal.HAT -> "hat"
    Refusal.ITEMS -> "items"
    Refusal.FULL -> "full"
    Refusal.CAT -> "cat"
    Refusal.FOLLOWER -> "follower"
    null -> null
}

/** Fancy Dan (red crew, west room) and San Fan (blue crew, east room). [quick] is the right-click Join-Crew. */
class RecruiterDialogue(val team: Team, val quick: Boolean = false) : DialogueLabeller() {
    private var topic = ""
    private var visited = false
    private val dan = team == Team.RED

    override fun addConversation() {
        exec { player, _ ->
            if (quick) loadLabel(player, refusalLabel(player, team)?.let { "q_$it" } ?: "welcome")
            else loadLabel(player, "greet")
        }

        label("greet")
        if (dan) {
            npc(ChatAnim.HAPPY, "Arr!")
            npc("Is there something I can help ye with?")
        } else npc("Hey you, you here for a reason or do you just like hanging around?")
        options(
            DialogueOption("join", "I would like to join your crew."),
            DialogueOption("who", "Who are you, and what is this place?"),
        )

        label("join")
        npc(if (dan) "Of course you would!" else "Well you say that now, but I wonder if you can measure up.")
        exec { player, _ -> loadLabel(player, refusalLabel(player, team) ?: "welcome") }

        label("cooking")
        if (dan) {
            npc("So, how well can you cook?")
            player("Well, I can, err, cook a bit...")
            npc("Well 'a bit' doesn't cut it in here. Come back when you have a cooking level of 40.")
        } else {
            npc("Sorry, I don't take anyone that can't cook.")
            player(ChatAnim.ASKING, "Why not?")
            npc("Aside from anything else, if you have less than 40 Cooking, then you don't have much of an idea of health and safety when it comes to food.")
            player("Oh yeah, Saradomin forbid that the 'rum' made from whatever is lying around gets a bit of hair in it.")
        }

        label("hat")
        if (dan) {
            npc("However, I don't let anyone on the team if they are wearing a hat or a helmet.")
            npc("You can go and store it in the deposit box next to Jimmy's stall.")
            goto("hat_why")
        } else {
            npc("Well, for a start off, come and see me when you don't have that thing on your head.")
            player(ChatAnim.ASKING, "Why can't I help out while wearing this?")
            npc("I need to know you aren't a spy for the other crew, so you'll need to wear a blue bandana.")
            npc("If you still want to join my crew then go deposit it in the deposit box and come back without anything on your head.")
        }

        label("q_hat")
        if (dan) {
            npc("I don't let anyone on the team if they are wearing a hat or a helmet.")
            npc("You can go and store it in the deposit box next to Jimmy's stall.")
            goto("hat_why")
        } else goto("hat")

        label("hat_why")
        player(ChatAnim.ASKING, "Why not?")
        npc("Well, in order to tell my crew from San Fan's I will need to give you a hat like mine.")
        npc("If you are wearing a hat it might get lost when I give you my crew's hat.")
        npc("You wouldn't want that would you?")
        player("No, that sounds very reasonable in fact.")

        label("items")
        if (dan) {
            npc("Well, I'll be glad to have you aboard, but you will need to go and store all of your gear first.")
            npc("Well, you will need all of your inventory space for the ingredients, and all of the other things I'll need you to haul about.")
            npc("There is a bank deposit box next to Jimmy's stall if you need it. Come and see me when you have a fully empty inventory.")
        } else {
            npc(ChatAnim.HAPPY, "Hah, think that I'm going to assign you the easy tasks eh?")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("Well, I can see you have some items in your inventory. If you want to join my crew you will need all of it free so you are able to work as hard as everyone else.")
            npc("There is a bank deposit box next to that greasy oaf Jimmy's stall, go and use it and then come back.")
        }

        label("q_items")
        if (dan) {
            npc("I'll be glad to have you aboard, but you will need to go and store all of your gear first.")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("Well, you will need all of your inventory space for the ingredients, and all of the other things I'll need you to haul about.")
            npc("There is a bank deposit box next to Jimmy's stall if you need it. Come and see me when you have a fully empty inventory.")
        } else goto("items")

        label("full")
        if (dan) {
            npc("Sadly for you however, I have more than enough people on my crew.")
            player(ChatAnim.SAD, "Oh, all right.")
        } else {
            npc("You seem keen enough, but I have plenty of people on my crew.")
            npc("If that idiot Dan tries to pressgang more pirates I'll be glad to even the numbers out with you though.")
            player("Ok, fair enough.")
        }

        label("q_full")
        if (dan) {
            npc("Sadly for you I have more than enough people on my crew.")
            player(ChatAnim.SAD, "Oh, all right.")
        } else goto("full")

        label("cat", "q_cat")
        if (dan) {
            npc(ChatAnim.ASKING, "Is that... thing yours?")
            player(ChatAnim.ASKING, "You mean my cat?")
            npc(ChatAnim.ANGRY, "Yes, I mean your cat! I HATE cats! Get it out of here!")
            npc(ChatAnim.ANGRY, "Filthy things, no better than the rats that they catch.")
        } else {
            npc(ChatAnim.ASKING, "That's quite a nice cat. Is it yours?")
            player(ChatAnim.ASKING, "Yes, why do you ask?")
            npc("I'm a bit of a cat person myself. That's why I'll have to ask you to leave it outside.")
            npc("There's likely to be quite a lot of stuff going on fire in there, and I don't want to see it get hurt.")
        }

        label("follower", "q_follower", "q_cooking")
        exec { player, _ ->
            if (refusalLabel(player, team) == "cooking") loadLabel(player, "cooking")
        }
        line("You cannot take your follower into the game.")

        label("welcome")
        if (dan) {
            npc(ChatAnim.HAPPY, "Arr, well we'll get you sorted out with a team hat right away.")
            npc("Go wait in the waiting room, I'll call you when we are ready to begin.")
        } else {
            npc(ChatAnim.HAPPY, "Heh, ok, well we'll get you sorted out. Welcome to the crew.")
            npc("Go wait in the waiting room. I'll call you when we are ready to start.")
        }
        exec { player, _ -> TroubleBrewing.join(player, team) }

        // ---- the story ----
        label("who")
        if (dan) {
            npc(ChatAnim.HAPPY, "Arrharrharr!")
            npc("Do you not recognise me? I am the famous dandy pirate 'Fancy' Dan!")
            player("Yes, of course, any pirate knows who you are.")
            npc("But of course.")
            npc("As for what this place is, it is my glorious still, producing the best quality 'rum' this side of Braindeath Island.")
            npc("Oh, and the run-down swill-producing ditch that San Fan over there calls a still.")
            player(ChatAnim.ASKING, "So with two stills you have plenty of 'rum' right?")
            npc(ChatAnim.ANGRY, "Well we would do, if that hatchet-faced harridan wouldn't keep trying to torch the place!")
            npc("A little while ago we had some real problems getting rum to the island, hence the two stills.")
            npc("However, after a little misunderstanding involving San's still and a barrel of gunpowder our relationship seems to have become a little strained.")
            npc("Apparently it is perfectly within the pirate code to burn each others stills, so long as nobody directly attacks the other person's crew, so rum production has taken a slight dip of late.")
        } else {
            npc(ChatAnim.HAPPY, "Well, well, looks like someone is fresh off the boat and no mistake!")
            npc("A little while ago we had some real problem shipping 'rum' in the island. The Braindeath crew said it had something to do with zombies and the like.")
            npc("All the pirates on the island got together and decided to make our own still, but of course things got a little out of hand, and now we have two.")
            player(ChatAnim.ASKING, "So with two stills you have plenty of 'rum' right?")
            npc(ChatAnim.ANGRY, "Well we would do, if that scurvy, whelk-eating foppish dog wouldn't keep trying to burn our still to the ground!")
            player(ChatAnim.AMAZED, "I say!")
            npc("Neither of us can really corner the 'rum' market at the moment, but we are giving it our best shot.")
            npc("The code of the island says that we can't attack each other, but after consulting with our fearsome pirate lawyers, we have discovered that destroying each other's property is fine.")
            npc(ChatAnim.ANGRY, "Hence, that sniveling, hat-wearing cur keeps trying to burn down my still.")
            npc("Of course he claims I started this whole thing, but who would trust him anyway?")
        }
        player(ChatAnim.ASKING, "Can I help out?")
        npc("Yes, probably. I have a bunch of jobs that need doing, if you feel up to it.")
        goto("menu")

        label("menu")
        npc("What would you like to know about?")
        goto("menu_options")

        label("menu_options")
        options(
            DialogueOption("brewing", "Brewing 'Rum'", "How do I help you brew 'Rum'?"),
            DialogueOption("repairing", "Repairing the Still", "How do I repair the still?"),
            DialogueOption("sabotage", if (dan) "Sabotaging San's Still" else "Sabotaging the Still", "So...how would I go about sabotaging the enemy still?"),
            DialogueOption("pay", "What will you pay me?", "So what will you give me for helping out?"),
            DialogueOption("enough", "Ok, I think I've heard enough"),
        )

        label("enough")
        npc("Fine. Glad I could help.")

        label("anything")
        npc("Anything else?")
        goto("menu_options")

        label("brewing")
        exec { _, _ -> topic = ""; visited = false }
        npc("Well the stills we have set up are based on the ones on Braindeath island... well roughly at any rate.")
        npc("All you have to do is help put the ingredients into the hoppers and keep the boilers burning.")
        npc("If you add enough ingredients to the hoppers then you have the ability to pick up a single bottle of rum when it brews.")
        npc("So, if ye add 5 buckets of water to the hoppers, then ye get access to one bottle. If you add 3 bowls of coloured water you get access to one bottle, and if you add one of anything else you get access to one bottle.")
        npc("This is cumulative, meaning that if you add (for example) 10 buckets of water, 3 sweetgrubs and 6 bowls of coloured water, then you have a chance to collect 7 bottles of rum for the team.")
        npc("The boilers are easy as pie to sort out. You just put some logs in, light them with a tinderbox, and then keep putting logs in until they are good and hot.")
        npc("Three logs should do it, but it's best to keep heaping them in just in case.")
        npc("The ingredients are; Bitternuts, Scrapey Tree Bark, Sweetgrubs, Buckets of Water and some Coloured Water.")
        goto("ingredients")

        label("ingredients")
        options(
            DialogueOption("else", "Can I ask about something else?", optionIf = { _, _ -> visited }),
            DialogueOption("nuts", "Where can I get Bitternuts?", optionIf = { _, _ -> topic != "nuts" }),
            DialogueOption("bark", "Where can I get Scrapey Tree Bark?", "Where can I get Scrapey tree bark...and why do I get the feeling I won't like the answer?", optionIf = { _, _ -> topic != "bark" }),
            DialogueOption("grubs", "Where can I get Sweetgrubs?", "Sweetgrubs? What are they?", optionIf = { _, _ -> topic != "grubs" }),
            DialogueOption("buckets", "Where can I get buckets of water?", "How do I get...", optionIf = { _, _ -> topic != "buckets" }),
            DialogueOption("colour", "Where can I get coloured water?", "What sort of coloured water are we talking about here?", optionIf = { _, _ -> topic != "colour" }),
        )

        label("else")
        npc("Ok, what else?")
        goto("menu_options")

        label("nuts")
        exec { _, _ -> topic = "nuts"; visited = true }
        npc("There are plenty of Bitternut trees inside this walled off area. The problem is that the trees are too tricky for a human to climb.")
        npc("You will need to catch a monkey and send it up the tree to get the nut for you.")
        player(ChatAnim.ASKING, "Send it up the tree? How does that work?")
        npc("Well, if you were a monkey, and some random person grabbed you, dumped some dye in your fur and shoved you up a tree, you would hurl the closest heavy object at them too.")
        player(ChatAnim.AMAZED, "Wait a second, dye?")
        npc("Yes, you'll need to get a bowl of coloured water and pour it on the monkey. Otherwise you won't be able to tell which team the monkey belongs too.")
        player(ChatAnim.THINKING, "That makes sense...I think...")
        npc("Anything else?")
        goto("ingredients")

        label("bark")
        exec { _, _ -> topic = "bark"; visited = true }
        npc("Inside this walled area there are a few Scrapey trees. They are the big, ill looking ones, you can't miss them.")
        npc("Basically, you cut them down and then carve the bark off with a knife.")
        npc("It's pretty simple, except the sap tends so make people feel kind off ill if they get any on themselves.")
        player(ChatAnim.ASKING, "How ill?")
        npc("Don't worry, we aren't talking deadly ill or anything.")
        npc("It's more like you'll feel quite dizzy and weak for a bit.")
        player(ChatAnim.SAD, "Joy...")
        npc("Anything else?")
        goto("ingredients")

        label("grubs")
        exec { _, _ -> topic = "grubs"; visited = true }
        npc("Well, lacking any sluglings in the area, we add these little grubs called Sweetgrubs. If you ignore the gag- inducing aftertaste, they are quite sweet.")
        player(ChatAnim.AMAZED, "How... how can you drink this stuff?")
        npc(ChatAnim.HAPPY, "Quite easily!")
        npc("Pirates are renowned as being tough for a reason.")
        player(ChatAnim.ASKING, "So where do I get these grubs from anyway?")
        npc("Well, there are a few sweetgrub mounds inside there. We have a handful of rat meat that you can use on the mounds to draw the grubs to the surface.")
        npc("Mind your fingers though, they are voracious little things.")
        player("And here was me thinking that nothing could be more disgusting than Braindeath 'Rum'.")
        exec { player, _ -> if (!player.appearance.isMale) loadLabel(player, "braindeath_lass") }
        npc(ChatAnim.HAPPY, CAPTAIN_BRAINDEATH, "Arr, that's where ye'd be wrong lad, 'cos new, improved Braindeath 'Rum' Classic is now 200% more disgustin' than any leadin' competitor!")
        goto("braindeath")

        label("braindeath_lass")
        npc(ChatAnim.HAPPY, CAPTAIN_BRAINDEATH, "Arr, that's where ye'd be wrong lass, 'cos new, improved Braindeath 'Rum' Classic is now 200% more disgustin' than any leadin' competitor!")
        goto("braindeath")

        label("braindeath")
        npc(ChatAnim.NEUTRAL, CAPTAIN_BRAINDEATH, "Legal disclaimer; the dangerous amount of disgustin' in new Braindeath 'Rum' Classic be too much for pregnant women, donkeys and anyone with more than seven letters in their last name.")
        player(ChatAnim.ASKING, "What was that?")
        npc(ChatAnim.ASKING, "What was what?")
        npc("Is there anything else?")
        goto("ingredients")

        label("buckets")
        exec { _, _ -> topic = "buckets"; visited = true }
        player(ChatAnim.HALF_GUILTY, "Wait, no, that question makes me sound like I haven't a clue what I'm doing.")
        player("Where can I get buckets in there?")
        npc("There are a few lying about. Help yourself.")
        npc("There is a pump in the still, so long as it's working you should have almost unlimited water.")
        player(ChatAnim.ASKING, "Hold on, do I have to add anything disgusting and/or potential lethal to the water before I pour it in?")
        npc(ChatAnim.AMAZED, "Perish the thought!")
        player("Ok, just checking.")
        npc("Anything else?")
        goto("ingredients")

        label("colour")
        exec { _, _ -> topic = "colour"; visited = true }
        npc("Well, the other still has an area of waste ground with a flower growing on it. If you go and grab one of the flowers and jam it in the kettle, the water will boil out the colour.")
        npc("We use the colour to keep our rum easily identifiable.")
        player(ChatAnim.ASKING, "So I just empty the kettle into the hopper, right?")
        npc("No, no, you'll need to take an empty bowl and fill it from the kettle.")
        npc("That way you can use the stuff on a monkey if you need to.")
        player(ChatAnim.THINKING, "Use it on a monkey...of course.")
        npc("Anything else?")
        goto("ingredients")

        label("repairing")
        exec { _, _ -> topic = ""; visited = false }
        npc("Well, assuming those scurvy dogs have managed to set any of it on fire, then you'll need to tip a bucket of water on it before you can repair it.")
        npc("Then, it all comes down to what part of it was damaged.")
        goto("repairs")

        label("repairs")
        options(
            DialogueOption("else", "Can I ask about something else?", optionIf = { _, _ -> visited }),
            DialogueOption("hoppers", "How do I repair Hoppers?", "How can I repair hoppers?", optionIf = { _, _ -> topic != "hoppers" }),
            DialogueOption("pipes", "How do I repair Pipes and the pump?", optionIf = { _, _ -> topic != "pipes" }),
            DialogueOption("bridges", "How do I repair Bridges?", optionIf = { _, _ -> topic != "bridges" }),
            DialogueOption("parts", "How do I get repair items?", "Where do I get all this stuff anyway?", optionIf = { _, _ -> topic != "parts" }),
            DialogueOption("enough", "Ok, I think I've heard enough", optionIf = { _, _ -> !visited || topic != "" }),
        )

        label("hoppers")
        exec { _, _ -> topic = "hoppers"; visited = true }
        npc("Well, assuming that they are not on fire, all you need to do is use the heavy lumber patches. They are big enough to cover most holes.")
        player(ChatAnim.ASKING, "Will I need a hammer?")
        npc("No, just shove it into place and whack it until it lines up.")
        npc("Anything else?")
        goto("repairs")

        label("pipes")
        exec { _, _ -> topic = "pipes"; visited = true }
        npc("Well, if you use a pipe section on the damaged part you should be able to replace it easily.")
        player(ChatAnim.ASKING, "Will I need a hammer?")
        npc("No, likely you'll just need to whack the old one out and slot the new one in with your hands.")
        npc("Anything else?")
        goto("repairs")

        label("bridges")
        exec { _, _ -> topic = "bridges"; visited = true }
        npc("Well, we have these handy bridge sections you can use to repair the bridges.")
        npc("The main problem is, while a still will keep working if a bit of it is only damaged, the bridges are completely out of commission if they are even slightly damaged.")
        player(ChatAnim.ASKING, "Is that going to be a problem? I mean, I can jump across I think.")
        npc(ChatAnim.AMAZED, "Don't try that! Our lawyers tell us we aren't covered for injuries sustained while jumping over burned bridges.")
        npc("Seriously, just keep off the bridges until they are fixed.")
        npc("Anything else?")
        goto("repairs")

        label("parts")
        exec { _, _ -> topic = "parts"; visited = true }
        npc("We have a load of items already on a table inside the still. You can also make new ones if you grab some logs.")
        player(ChatAnim.ASKING, "How does that work?")
        npc("We have a work table set up in the still. If you use the logs in it you can craft up a handy replacement for part of the still.")
        npc("Don't worry about them fitting, the things are held together by nails, replacement parts and soot by now.")
        player(ChatAnim.HALF_GUILTY, "Well...how sanitary...")
        npc("Anything else?")
        goto("repairs")

        label("sabotage")
        npc("Ok, here's what you need to do.")
        npc("The wood around here is really dry and flammable, so take one of the torches, light it up, and then go and attack the enemy still with it.")
        player(ChatAnim.ASKING, "That's it?")
        npc("Most of their still is soaked in 'alcohol' and made from tinder dry wood.")
        npc("Essentially, if it isn't ours, try using a torch on it and see what happens.")
        player("Ok, I get you.")
        goto("anything")

        label("pay")
        npc(ChatAnim.HAPPY, "Hahahaha! What a mercenary attitude! You'll do fine here.")
        npc("Well, for each bottle that your team produces, I'll give you ten pieces of eight.")
        npc("If you manage to set something on fire then I'll toss in another, same for repairing the still.")
        player(ChatAnim.ASKING, "What can I use these pieces of eight for?")
        npc("See Honest Jimmy there? He'll trade you some pretty nice stuff for them.")
        player(ChatAnim.HAPPY, "Great!")
        goto("anything")
    }
}

/** Honest Jimmy: the stuff, the maps, and Join-Team (whichever crew is smaller). */
class HonestJimmyDialogue(val joinTeam: Boolean = false) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (!joinTeam) loadLabel(player, "greet")
            else loadLabel(player, when (TroubleBrewing.refusal(player, null)) {
                Refusal.HAT -> "hat"; Refusal.ITEMS -> "items"; Refusal.CAT -> "cat"; Refusal.FOLLOWER -> "follower"
                Refusal.COOKING -> "cooking"; else -> "join"
            })
        }

        label("greet")
        npc("You here for the...stuff?")
        player(ChatAnim.ASKING, "What stuff?")
        exec { player, _ -> if (!player.appearance.isMale) loadLabel(player, "greet_miss") }
        npc("Look pal I got the goods if you have the cash.")
        goto("language")

        label("greet_miss")
        npc("Look miss I got the goods if you have the cash.")
        goto("language")

        label("language")
        npc("We talkin' the same language yet?")
        options(
            DialogueOption("shop", "Yes, I am here for the stuff.", skipPlayer = true),
            DialogueOption("what", "What stuff is this again?"),
            DialogueOption("maps", "I hear you are the man to talk to about maps."),
            DialogueOption("sling", "I have no idea what you mean.", "I have no idea what you are talking about."),
        )

        label("shop")
        exec { player, _ -> Shops.shopsByNpc[TroubleBrewing.HONEST_JIMMY]?.openFor(player) }

        label("what")
        npc("The sort of stuff you use in brewing.")
        npc("The sort of stuff the Cooking Guild banned last year.")
        npc("The sort of stuff that (if added to a vat of brewing ingredients just before the hops) has a higher chance of producin' a mature batch of whatever ale you wanted to make.")
        npc("That sort of stuff.")
        player(ChatAnim.ASKING, "What was that bit about adding it to something?")
        npc("I said, it's the sort of Stuff you add to a brewing vat after you have put the water and barley malt in.")
        npc("THEN you add the sort of stuff I'm talking about, followed by the hops and the yeast.")
        npc("Then, when whatever you are making brews it will have a higher chance of being a mature batch of ale.")
        npc(ChatAnim.ANGRY, "That clear enough for you or am I going to have to start drawin' pictures on the wall of the hut?")
        options(
            DialogueOption("shop", "Yes, I am here for the stuff.", skipPlayer = true),
            DialogueOption("sling", "No."),
        )

        label("sling")
        npc(ChatAnim.ANGRY, "Then sling yer 'ook!")

        label("maps")
        npc("I might be, you got something for me?")
        player(ChatAnim.ASKING, "Like what?")
        npc("Like...5000 Pieces of Eight?")
        exec { player, _ -> if (!inInventory(player, TroubleBrewing.PIECES_OF_EIGHT, 5000)) loadLabel(player, "no_cash") }
        player("I might have 5000 Pieces of Eight with your name on them if you have a map for me.")
        npc("Look, I might have a little something for you for that amount of cash, but I'll have to check.")
        npc("You sure you want in on this?")
        options(DialogueOption("buy_map", "Yes", skipPlayer = true), DialogueOption("sling", "No."))

        label("buy_map")
        exec { player, _ -> if (!TroubleBrewing.buyMap(player)) loadLabel(player, "no_cash") }
        npc("Ok, there you go, now try and keep this to yourself, ok?")

        label("no_cash")
        player(ChatAnim.HALF_GUILTY, "Well, no but...")
        npc("Look, you want something or not?")
        options(DialogueOption("shop", "Yes, what are you selling?", skipPlayer = true), DialogueOption("sling", "No."))

        label("hat")
        npc("Sorry, no hats allowed. Shove it in the deposit box if you want to play.")
        player(ChatAnim.ASKING, "Why not?")
        npc("Cos it's one of the rules, you got a problem with rules?")
        player(ChatAnim.HAPPY, "Yes, I am sort of a pirate after all.")
        npc(ChatAnim.HAPPY, "Good answer!")
        npc("But still, no hats. They give you a hat to show what team you are on, and if you got a hat on, it might get nicked, see?")
        player("Oh, ok.")

        label("items")
        npc("Might want to dump that stuff yer holdin'.")
        player(ChatAnim.ASKING, "What do you mean?")
        npc("Well, if you are carrying anything in there, then it might get damaged. Burned up, that kind of thing.")
        npc("You might want to put it in the bank, nice and safe like.")

        label("cat")
        npc("No cats.")
        player(ChatAnim.ASKING, "Are you sure?")
        npc("Yep, they might get into the brew, and I know a few pirates that are allergic to them.")

        label("follower")
        line("You cannot take your follower into the game.")

        label("cooking")
        npc(ChatAnim.ASKING, "You a good cook?")
        player(ChatAnim.HALF_GUILTY, "Well, not very...")
        npc("Then you don't get in. Cooking 40 or over, Cooking Guild regulations, if you catch my drift.")

        label("join")
        exec { player, _ -> TroubleBrewing.join(player, TroubleBrewing.smallerTeam()) }
    }
}

/** Fancy Dan's room: once a minute, a game in progress may be joined. */
class JoinRunningDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { options("Yes, join the game in progress.", "No, wait for the next game.", title = "A game is in progress. Join it?"); stage = 1 }
            1 -> { end(); if (buttonID == 1) TroubleBrewing.joinRunning(p) }
        }
    }
}

/** The tool bench (Take-tool): two pages of tools, then the spare parts. */
class ToolBenchDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { options("Bucket", "Bowl", "Tinderbox", "Knife", "More...", title = "Take which tool?"); stage = 1 }
            1 -> when (buttonID) {
                5 -> { options("Axe", "Torch", "Rat meat", "Repair parts...", "Nothing", title = "Take which tool?"); stage = 2 }
                else -> { end(); TroubleBrewing.takeTool(p, intArrayOf(TroubleBrewing.BUCKET, TroubleBrewing.BOWL, TroubleBrewing.TINDERBOX, TroubleBrewing.KNIFE)[buttonID - 1]) }
            }
            2 -> when (buttonID) {
                4 -> { options("Pipe section", "Lumber patch", "Bridge section", "Nothing", title = "Take which part?"); stage = 3 }
                5 -> end()
                else -> { end(); TroubleBrewing.takeTool(p, intArrayOf(TroubleBrewing.BRONZE_AXE, TroubleBrewing.UNLIT_TORCH, TroubleBrewing.RAT_MEAT)[buttonID - 1]) }
            }
            3 -> { end(); if (buttonID in 1..3) TroubleBrewing.takeTool(p, intArrayOf(TroubleBrewing.PIPE_SECTION, TroubleBrewing.LUMBER_PATCH, TroubleBrewing.BRIDGE_SECTION)[buttonID - 1]) }
            else -> stage = END_DIALOGUE
        }
    }
}

/** Talk-To on a caught monkey: with a monkeyspeak amulet it can be taunted (quicker) or cautioned (wins its fights). */
class MonkeyTalkDialogue(val itemId: Int) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        val amulet = inEquipment(p, 4021) || inEquipment(p, 4022)
        when (stage) {
            0 -> if (!amulet) { sendDialogue(p, "The monkey chatters at you. Without a monkeyspeak amulet you can't understand a word."); stage = END_DIALOGUE }
                 else if (itemId == TroubleBrewing.MONKEY) { sendDialogue(p, "Monkey: Ook! Let me go! I don't want to be dyed any colour!"); stage = END_DIALOGUE }
                 else { options("Taunt the monkey so it climbs fast and angry.", "Leave it to climb as it likes.", "Tell it to be careful up there.", title = "What do you say to the monkey?"); stage = 1 }
            1 -> {
                val style = when (buttonID) { 1 -> 1; 3 -> 2; else -> 0 }
                TroubleBrewing.setMonkeyStyle(p, itemId, style)
                sendDialogue(p, when (style) {
                    1 -> "The monkey screeches angrily. It'll be up that tree and pelting you with nuts in no time."
                    2 -> "The monkey nods solemnly. It'll take its time, and keep an eye out for other monkeys."
                    else -> "The monkey shrugs."
                })
                stage = END_DIALOGUE
            }
            else -> end()
        }
    }
}
