package content.skill.construction

import content.skill.construction.HouseManager
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import org.rs09.consts.NPCs

/**
 * Talk-to on the skill hall's head trophies (the cockatrice has its own, [MountedCockatriceHead]). Each head answers its
 * owner one way and a guest another; the lines are the OSRS wiki transcripts' (`Transcript:<head> (mounted)`), which keep
 * the 2006 dialogue. The chatheads are the cache's head-only NPCs 4226-4234.
 */
class MountedHeads : InteractionListener {
    override fun defineListeners() {
        on(CRAWLING_HAND, IntType.SCENERY, "talk-to") { p, _ -> talk(p, NPCs.CRAWLING_HAND_4226) { CrawlingHandDialogue(it) } }
        on(BASILISK_HEAD, IntType.SCENERY, "talk-to") { p, _ -> talk(p, NPCs.BASILISK_4228) { BasiliskHeadDialogue(it) } }
        on(KURASK_HEAD, IntType.SCENERY, "talk-to") { p, _ -> talk(p, NPCs.KURASK_4229) { KuraskHeadDialogue(it) } }
        on(ABYSSAL_HEAD, IntType.SCENERY, "talk-to") { p, _ -> talk(p, NPCs.ABYSSAL_DEMON_4230) { AbyssalDemonHeadDialogue(it) } }
        on(KBD_HEADS, IntType.SCENERY, "talk-to") { p, _ -> talk(p, KBD_MIDDLE) { KbdHeadsDialogue(it) } }
        on(KQ_HEAD, IntType.SCENERY, "talk-to") { p, _ -> talk(p, NPCs.KALPHITE_QUEEN_4234) { KalphiteQueenHeadDialogue(it) } }
    }

    private fun talk(player: Player, chathead: Int, file: (Host?) -> DialogueLabeller): Boolean {
        DialogueLabeller.open(player, file(host(player)), NPC(chathead, player.location))
        return true
    }

    companion object {
        const val CRAWLING_HAND = 13481
        const val BASILISK_HEAD = 13483
        const val KURASK_HEAD = 13484
        const val ABYSSAL_HEAD = 13485
        const val KBD_HEADS = 13486
        const val KQ_HEAD = 13487
        const val KBD_LEFT = 4231
        const val KBD_MIDDLE = 4232
        const val KBD_RIGHT = 4233

        /** The house's owner when [player] is a guest in it; null in the player's own house. */
        fun host(player: Player): Host? {
            val house = player.getAttribute<HouseManager>("poh_entry", player.houseManager)
            if (house == player.houseManager) return null
            val owner = Repository.players.firstOrNull { it.houseManager == house }
                ?: return Host("The owner", "him", "he")
            val male = owner.appearance.isMale
            return Host(owner.username.replaceFirstChar { it.uppercase() }, if (male) "him" else "her", if (male) "he" else "she")
        }
    }
}

/** The owner of the house a guest stands in: name and pronouns for the heads' guest lines. */
data class Host(val name: String, val him: String, val he: String)

class CrawlingHandDialogue(private val host: Host?) : DialogueLabeller() {
    override fun addConversation() {
        if (host != null) {
            player(ChatAnim.HAPPY, "Hey, a crawling hand!")
            npc("Yes, what?")
            player("${host.name} must be pretty handy to have slayed that!")
            goto("nowhere")
            return
        }
        exec { p, _ -> loadLabel(p, listOf("lend", "armless", "food").random()) }
        label("lend") {
            player("Hey, I was going to make some furniture, do you think you could lend a HAND?")
            npc("Very funny.")
            goto("nowhere")
        }
        label("armless") {
            player("Hey, hand, do you want to know how I slayed you?")
            npc("I don't know, how?")
            player(ChatAnim.LAUGH, "Because you're just a hand! You're ARMLESS!")
            goto("nowhere")
        }
        label("food") {
            player(ChatAnim.ASKING, "Hey, you're just a hand, right? So what do you eat?")
            npc("Finger food, of course!")
            goto("nowhere")
        }
    }
}

class BasiliskHeadDialogue(private val host: Host?) : DialogueLabeller() {
    /** The mock is drawn once a conversation, word by word, from the transcript's lists. */
    private val insult = "You're a " + listOf("boring", "fat", "hideous", "puny", "smelly", "stupid").random() + " " +
        listOf("beetle", "chicken", "egg", "mud", "slime", "worm").random() + "-" +
        listOf("brained", "eating", "like", "loving", "smelling", "witted").random() + " " +
        listOf("basilisk", "idiot", "lizard", "mudworm", "slimeball", "weakling").random() + "!"

    override fun addConversation() {
        npc(ChatAnim.ANGRY, "What do you want?")
        if (host != null) {
            player(ChatAnim.SCARED, "Oh, er, nothing!")
            goto("nowhere")
            return
        }
        options(
            DialogueOption("mock", "I want to mock you", "I want to mock you."),
            DialogueOption("apologise", "I want to apologise for killing you", "I want to apologise for killing you."),
            DialogueOption("okay", "I just wanted to check that you're okay", "I just wanted to check that you're okay."),
            DialogueOption("nothing", "Nothing", "Nothing."),
        )
        label("mock") {
            npc("All right. Go on then.")
            player(ChatAnim.ANGRY, insult)
            npc("I'm going back to sleep.")
            goto("nowhere")
        }
        label("apologise") {
            npc("Go on then.")
            player(ChatAnim.SAD, "I'm, um, very sorry I killed you.")
            npc(ChatAnim.ASKING, "Really sorry?")
            options(
                DialogueOption("not_really", "No, not really", "No, not really!"),
                DialogueOption("yes_really", "Yes, really", "Yes really!"),
            )
        }
        label("not_really") {
            npc("I don't care.")
            goto("nowhere")
        }
        label("yes_really") {
            npc(ChatAnim.ASKING, "Really really?")
            options(
                DialogueOption("really_really", "Yes, really really", "Yes, really really!"),
                DialogueOption("dont_push", "Don't push it", "Don't push it!"),
            )
        }
        label("dont_push") {
            npc("I don't care anyway.")
            goto("nowhere")
        }
        label("really_really") {
            npc("Fat lot of good that does, I'm still dead.")
            options(
                DialogueOption("not_that_sorry", "I'm not THAT sorry", "I'm not THAT sorry!"),
                DialogueOption("forgive", "But will you forgive me?", "Will you forgive me?"),
                DialogueOption("promise", "I promise not to do it again", "I promise not to do it again."),
            )
        }
        label("not_that_sorry") {
            npc("I don't care.")
            goto("nowhere")
        }
        label("forgive") {
            npc("Of course I'll forgive you!")
            player(ChatAnim.HAPPY, "Really?")
            npc(ChatAnim.LAUGH, "No!")
            goto("nowhere")
        }
        label("promise") {
            npc("Of couse you won't do it again, you can only kill me once.")
            options(
                DialogueOption("no_point", "That's why I won't do it again", "That's why I won't do it again! There'd be no point!"),
                DialogueOption("other_basilisks", "But I won't do it to any other basilisks", "But I won't do it to any other basilisks!"),
            )
        }
        label("no_point") {
            npc("I don't care.")
            goto("nowhere")
        }
        label("other_basilisks") {
            npc(ChatAnim.ASKING, "Really?")
            options(
                DialogueOption("accepted", "Yes, really!"),
                DialogueOption("not_really_again", "No, not really!"),
                DialogueOption("dont_start", "Don't start that again!"),
            )
        }
        label("accepted") {
            npc("All right then. Apology accepted. Now leave me alone.")
            goto("nowhere")
        }
        label("not_really_again") {
            npc("I don't care.")
            goto("nowhere")
        }
        label("dont_start") {
            npc("Leave me alone then.")
            goto("nowhere")
        }
        label("okay") {
            npc("Apart from being dead and stuffed and hanging on a wall, you mean?")
            player(ChatAnim.HALF_ASKING, "Uh... yeah, apart from that are you okay?")
            npc("Actually there's something blocking my view of the far wall.")
            player(ChatAnim.HALF_ASKING, "I don't see anything.")
            npc("Perhaps if you were to move to one side of me.")
            exec { p, _ -> stepAside(p) }
            line("You walk to the side of the basilisk head...")
            player(ChatAnim.HALF_ASKING, "I still don't see anything.")
            npc("Oh, it's moved away. I can see now.")
            goto("nowhere")
        }
        label("nothing") {
            npc("Leave me alone.")
            goto("nowhere")
        }
    }

    /** The transcript's walk to one side: a step along the wall to a free tile beside the player. */
    private fun stepAside(player: Player) {
        val here = player.location
        for (d in listOf(core.game.world.map.Direction.EAST, core.game.world.map.Direction.WEST,
            core.game.world.map.Direction.NORTH, core.game.world.map.Direction.SOUTH)) {
            val to = here.transform(d.stepX, d.stepY, 0)
            if (core.game.world.map.RegionManager.isTeleportPermitted(to) && core.game.world.map.RegionManager.getObject(to) == null) {
                core.api.forceWalk(player, to, "smart")
                return
            }
        }
    }
}

class KuraskHeadDialogue(private val host: Host?) : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, "I KILL YOU!!!")
        if (host != null) {
            player(ChatAnim.LAUGH, "No, ${host.name} kill you!")
            goto("nowhere")
            return
        }
        player(ChatAnim.LAUGH, "No, I kill you!")
        npc(ChatAnim.ANGRY, "UUUHRG! Now I kill you!")
        player(ChatAnim.HALF_ASKING, "How are you going to do that? You're just a head on a wall!")
        npc(ChatAnim.ANGRY, "Uhhhhrrr...")
        options(
            DialogueOption("violent", "Why are you so violent?"),
            DialogueOption("think", "What do you think about up there?"),
            DialogueOption("easily_top", "I killed you really easily!"),
        )
        label("violent") {
            npc(ChatAnim.ANGRY, "You kill me! Uuurgh! That make me angry!")
            options(
                DialogueOption("angry_before", "You seemed pretty angry before I killed you", "You seemed pretty angry before I killed you!"),
                DialogueOption("sorry", "I'm sorry I killed you", "I'm sorry I killed you."),
                DialogueOption("easily", "I killed you really easily!"),
            )
        }
        label("angry_before") {
            npc(ChatAnim.ANGRY, "I like angry!")
            goto("nowhere")
        }
        label("sorry") {
            npc(ChatAnim.ANGRY, "I hate sorry! Makes me more angry! WANT TO KILL YOU!")
            options(
                DialogueOption("calm", "Please try to calm down", "Please try to calm down!"),
                DialogueOption("not_sorry", "I'm not really sorry", "I'm not really sorry!"),
            )
        }
        label("calm") {
            npc(ChatAnim.ANGRY, "Hate calm! Smash it! Hur hur hur!")
            goto("nowhere")
        }
        label("not_sorry") {
            npc(ChatAnim.ANGRY, "That make me more angry! Uuuurgh!")
            player(ChatAnim.HALF_ASKING, "Is there anything that doesn't make you angry?")
            npc(ChatAnim.ANGRY, "No! I like angry! Hur hur hur!")
            goto("nowhere")
        }
        label("easily") {
            npc(ChatAnim.ANGRY, "Uhhhhrrr...")
            goto("easily_top")
        }
        label("easily_top") {
            player(ChatAnim.LAUGH, "Yeah! I could kill you again in my sleep! I think I might go off and kill some other kurask!")
            npc(ChatAnim.ANGRY, "Uuuurrrrh! Hate you!")
            player(ChatAnim.LAUGH, "What are you going to do about it? Eh? I totally owned you!")
            npc(ChatAnim.ANGRY, "Hate you hate you hate you!!!")
            goto("nowhere")
        }
        label("think") {
            npc(ChatAnim.HALF_ASKING, "Think?")
            player(ChatAnim.HALF_ASKING, "You know, what goes through your tiny stuffed head?")
            npc("Little bugs...")
            player(ChatAnim.DISGUSTED, "You have bugs living in you? Eww!")
            npc(ChatAnim.ANGRY, "Little bugs! Stomp and crush and stomp!")
            options(
                DialogueOption("stomp", "Yeah! Stomp the bugs!"),
                DialogueOption("bugs_done", "What have the bugs done to you?"),
                DialogueOption("no_feet", "You can't, you've got no feet!"),
            )
        }
        label("stomp") {
            npc(ChatAnim.ANGRY, "Stomp crush splat!")
            npc(ChatAnim.ANGRY, "Smash! Destroy! Crunch break tear destroy splunch! Hurt wound kill hit punch stab slash kill!")
            options(
                DialogueOption("splunch", "'Splunch'? That's not a word!", "'Splunch'? That is not a word!"),
                DialogueOption("kill_twice", "You said 'kill' twice", "You said 'kill' twice!"),
                DialogueOption("kill_smash", "Yeah! Kill smash destroy!"),
            )
        }
        label("splunch") {
            npc(ChatAnim.ANGRY, "I HATE WORDS! Kill all words!")
            goto("nowhere")
        }
        label("kill_twice") {
            npc(ChatAnim.ANGRY, "I like kill! Hur hur hur hur!")
            goto("nowhere")
        }
        label("kill_smash") {
            npc(ChatAnim.ANGRY, "Kill smash destroy! Hur hur hur!")
            goto("nowhere")
        }
        label("bugs_done") {
            npc(ChatAnim.ANGRY, "Skitter skitter through head noise in ears behind eyes.")
            npc(ChatAnim.ANGRY, "HATE THEM! Kill kill kill!")
            goto("nowhere")
        }
        label("no_feet") {
            npc("No feet...")
            npc(ChatAnim.ANGRY, "Hate lack of feet! Stomp lack of feet! Kill crush destroy smash!")
            player(ChatAnim.HALF_ASKING, "That makes no sense! You can't destroy the absence of something!")
            npc(ChatAnim.ANGRY, "Hate requirement to make sense! Smash it kill it destroy kill kill!")
            player(ChatAnim.HALF_ASKING, "You can't physically destroy an abstract concept! It's impossible!")
            npc(ChatAnim.ANGRY, "Hate abstract concepts! Hate impossible! Kill kill kill destroy smash!")
            player("This is getting both surreal and repetitive.")
            goto("nowhere")
        }
    }
}

class AbyssalDemonHeadDialogue(private val host: Host?) : DialogueLabeller() {
    private val abyss = "<col=800000>THE ABYSS</col>"

    override fun addConversation() {
        if (host != null) {
            player(ChatAnim.HAPPY, "${host.name} killed an abyssal demon! Cool!")
            npc("Cool for ${host.him} maybe. How would you like to be stuck on a wall?")
            goto("nowhere")
            return
        }
        npc("Have you considered visiting $abyss?")
        options(
            DialogueOption("all_the_time", "I visit the abyss all the time", "I visit the abyss all the time!"),
            DialogueOption("scary", "It's too scary for me", "It's too scary for me!"),
            DialogueOption("whip", "Could I get an abyssal whip?"),
        )
        label("all_the_time") {
            npc("I bet you just rush through it though. Everyone there is in such a rush. No one stops to appreciate the beauty of $abyss.")
            options(
                DialogueOption("run", "I have to run through quickly or I'll die", "I have to run through it quickly or I'll die!"),
                DialogueOption("ugly", "The abyss looks pretty ugly to me", "The abyss looks pretty ugly to me."),
            )
        }
        label("run") {
            npc("Death is a small thing compared to the beauty of $abyss.")
            goto("nowhere")
        }
        label("ugly") {
            npc("Poor deluded fool. There is no hope for you at all.")
            goto("nowhere")
        }
        label("scary") {
            npc("But does not the fear contribute to your appreciation of $abyss?")
            options(
                DialogueOption("just_scary", "No, it's just scary", "No, it's just scary."),
                DialogueOption("senses", "I suppose fear does heighten the senses", "I suppose fear does heighten the senses."),
            )
        }
        label("just_scary") {
            npc("Poor human. You must not judge $abyss by the standards of this world. You must learn to embrace your fear as part of the experience of $abyss.")
            goto("nowhere")
        }
        label("senses") {
            npc("Then you should enhance them further by raising the stakes. Next time you go to $abyss you should take all your most valuable items with you.")
            goto("nowhere")
        }
        label("whip") {
            npc("You must take all your gold and all your most valued items, and take them into $abyss without weapons or armour.")
            player(ChatAnim.HALF_ASKING, "And then will I get an abyssal whip?")
            npc(ChatAnim.LAUGH, "You'll get an <col=800000>ABYSSAL WHIPPING</col>!")
            player(ChatAnim.ANNOYED, "That pun was abyssmal.")
            goto("nowhere")
        }
    }
}

class KbdHeadsDialogue(private val host: Host?) : DialogueLabeller() {
    private val left = MountedHeads.KBD_LEFT
    private val middle = MountedHeads.KBD_MIDDLE
    private val right = MountedHeads.KBD_RIGHT

    override fun addConversation() {
        if (host != null) {
            player(ChatAnim.HAPPY, "Hey, ${host.name} killed the King Black Dragon!")
            npc(ChatAnim.ANGRY, middle, "No ${host.he} didn't!")
            npc(ChatAnim.NEUTRAL, left, "What? Oh, ah, no, of course ${host.he} didn't. We're actually an artificial likeness of the King Black Dragon. No one could really kill the King Black Dragon!")
            npc(ChatAnim.NEUTRAL, middle, "No! We're - I mean, it's - far too powerful!")
            npc(ChatAnim.HALF_ASKING, right, "What are you talking about? Of course we're the King Black Dragon!")
            npc(ChatAnim.ANGRY, middle, "Shut up, you idiot!")
            goto("nowhere")
            return
        }
        npc(ChatAnim.NEUTRAL, middle, "What?")
        options(
            DialogueOption("powerful", "How do you feel about all the more powerful monsters?"),
            DialogueOption("which", "Which of you heads is..."),
        )
        label("powerful") {
            npc(ChatAnim.ANGRY, left, "There are no monsters more powerful than us!")
            npc(ChatAnim.NEUTRAL, middle, "We're the top monster of all Gielinor!")
            player("No you're not. The Kalphite Queen is more powerful than you!")
            npc(ChatAnim.HALF_ASKING, middle, "Kalphite Queen? What's that?")
            player("She's a giant insect who lives in the desert.")
            npc(ChatAnim.HALF_ASKING, middle, "An insect?")
            npc(ChatAnim.LAUGH, right, "Ha ha ha ha!")
            npc(ChatAnim.ANGRY, left, "No insect could be tougher than us! We're the best!")
            player("No, she's way tougher than you!")
            npc(ChatAnim.ANGRY, left, "I don't believe it!")
            npc(ChatAnim.NEUTRAL, middle, "And even if this Kalphite Queen is real, which I doubt, second best isn't bad, is it?")
            player("But it's not just the Kalphite Queen. What about the TzTok-Jad?")
            npc(ChatAnim.NEUTRAL, left, "Never heard of it!")
            player("Or the Dagannoth Rex?")
            npc(ChatAnim.ANGRY, right, "You're making it up!")
            player("Or the Chaos Elemental?")
            npc(ChatAnim.HALF_ASKING, middle, "Now then, how do you know you're not just making all these monsters up to demoralise us?")
            player("All right then, what about me?")
            npc(ChatAnim.LAUGH, left, "Puny human! You're not a fearsome monster!")
            player("I defeated you, didn't I? So I must be stronger than you!")
            npc(ChatAnim.ANGRY, left, "You got lucky! I'll get you next time!")
            player(ChatAnim.LAUGH, "Now that you're a stuffed head? I don't think so!")
            goto("nowhere")
        }
        label("which") {
            npc(ChatAnim.HAPPY, left, "I am!")
            npc(ChatAnim.ANGRY, right, "Shut up! I am!")
            npc(ChatAnim.NEUTRAL, middle, "Don't be silly! It's obvious that I am!")
            player(ChatAnim.HALF_ASKING, "But you don't even know what I was going to say!")
            npc(ChatAnim.NEUTRAL, middle, "It doesn't matter. I'm the strongest, cleverest, and most attractive. Whatever it is, I am the most of it!")
            npc(ChatAnim.HALF_ASKING, left, "Just a minute. What if it's something bad?")
            npc(ChatAnim.NEUTRAL, middle, "Good point. What is it you were going to say? Because if it's something good, I'm it, but if it's something bad then it's one of these two ugly mugs.")
            player(ChatAnim.HALF_ASKING, "I've forgotten what I was going to ask now.")
            npc(ChatAnim.HAPPY, right, "Me! I am!")
            npc(ChatAnim.HALF_ASKING, middle, "What?")
            npc(ChatAnim.NEUTRAL, right, "Sorry, just said that on reflex.")
            goto("nowhere")
        }
    }
}

class KalphiteQueenHeadDialogue(private val host: Host?) : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, "Soft-thing! How dare you approach the queen of the kalphite?")
        if (host != null) {
            player("${host.name} killed you! I can do what I like.")
            npc(ChatAnim.ANGRY, "${host.name} killed me but you could not. My successor will be as strong as me. Come down to meet her, she is unafraid.")
            goto("nowhere")
            return
        }
        player("I killed you, remember?")
        npc(ChatAnim.ANGRY, "Yes, you killed this queen, but by now another will have risen up! One kalphite may die but the hive goes on!")
        npc(ChatAnim.ANGRY, "The kalphite race grows stronger every day, and our young feed on the blood of the soft-things that invade from above!")
        npc(ChatAnim.ANGRY, "Someday we will overrun the world again and all soft creatures will die. But we will reserve the worst fate for those who have killed a queen and hung her head in their house.")
        npc(ChatAnim.ANGRY, "We will lay our eggs in your brain and you will not die until it explodes and a million kalphite emerge to make a grand hive of all the world!")
        options(
            DialogueOption("scare", "You don't scare me!"),
            DialogueOption("plead", "Please don't kill me!", expression = ChatAnim.SCARED),
        )
        label("scare") {
            npc(ChatAnim.ANGRY, "Your pitiful misplaced confidence is irrelevant. You will all die!")
            goto("nowhere")
        }
        label("plead") {
            npc(ChatAnim.LAUGH, "Ha ha ha! It is too late for pleading now, pathetic mammal! Your fate is sealed!")
            goto("nowhere")
        }
    }
}
