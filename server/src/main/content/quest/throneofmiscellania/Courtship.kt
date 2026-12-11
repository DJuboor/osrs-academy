package content.quest.throneofmiscellania

import content.quest.throneofmiscellania.ThroneOfMiscellania.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.DialoguePlugin
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.plugin.Initializable
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Winning the heir: three rounds of conversation (each three random questions with one flattering answer, the OSRS
 * quest helper's MISC_S1_D1..S3_D3), a gift and an emote between them (flowers and a dance or a cheer; a bow or a cake;
 * a blown kiss), then a ring and a proposal. 2009 chose the heir by the player's gender: a man courts Princess Astrid, a
 * woman Prince Brand; the choice is kept from the King's first words, so a later makeover changes nothing.
 * Every line is the OSRS transcript's; `%n` is the player's Fremennik name, `@g[..]` the interpreter's gendered form.
 */
object Courtship {
    const val BRAND = 1
    const val ASTRID = 2

    const val ATTR_PARTNER = "/save:misc:partner"
    /** 0 not yet introduced, 1 first round, 2 formally introduced, 3 asked about the kingdom, 4 engaged. */
    const val ATTR_COURT = "/save:misc:court"
    /** Bits: 0..2 the round's three questions, 3 its gift, 4 its emote. */
    const val ATTR_FLAGS = "/save:misc:court-flags"

    const val GIFT = 3
    const val EMOTE = 4

    fun partner(player: Player): Int = getAttribute(player, ATTR_PARTNER, if (player.isMale) ASTRID else BRAND)
    fun partnerNpc(player: Player) = if (partner(player) == BRAND) NPCs.PRINCE_BRAND_1371 else NPCs.PRINCESS_ASTRID_1372
    fun court(player: Player) = getAttribute(player, ATTR_COURT, 0)
    fun engaged(player: Player) = court(player) >= 4
    fun flags(player: Player) = getAttribute(player, ATTR_FLAGS, 0)
    fun flag(player: Player, bit: Int) = flags(player) and (1 shl bit) != 0
    fun setFlag(player: Player, bit: Int) = setAttribute(player, ATTR_FLAGS, flags(player) or (1 shl bit))
    fun questionsDone(player: Player) = flags(player) and 7 == 7
    fun advance(player: Player, to: Int) { setAttribute(player, ATTR_COURT, to); setAttribute(player, ATTR_FLAGS, 0) }

    fun choose(player: Player) {
        if (getAttribute(player, ATTR_PARTNER, 0) == 0) setAttribute(player, ATTR_PARTNER, if (player.isMale) ASTRID else BRAND)
        setAttribute(player, "/save:throne:partner", if (partner(player) == ASTRID) "astrid" else "brand") // Royal Trouble reads this
    }
    fun reset(player: Player) { removeAttribute(player, ATTR_PARTNER); removeAttribute(player, ATTR_COURT); removeAttribute(player, ATTR_FLAGS) }

    fun isPartner(player: Player, npcId: Int) = npcId == partnerNpc(player) && Q.stage(player) >= Q.STARTED
    fun fill(player: Player, s: String) = s.replace("%n", Q.name(player))

    class Line(val npc: Boolean, val text: String, val anim: ChatAnim = ChatAnim.NEUTRAL)
    class Opt(val label: String, val correct: Boolean, val lines: List<Line>, val spoken: String = label)
    class Branch(val intro: List<Line>, val options: List<Opt>)
    private fun n(t: String, a: ChatAnim = ChatAnim.NEUTRAL) = Line(true, t, a)
    private fun p(t: String, a: ChatAnim = ChatAnim.NEUTRAL) = Line(false, t, a)

    /** One of these is the fourth option of every question; the heir answers "...What?". */
    val NONSENSE = listOf(
        "Beards? Dangerous, flammable and make you look mad!", "Care to sign my petition for pet frogs?",
        "Cattle prod? Weapon of choice I reckon.", "Don't threaten me with a dead fish!",
        "He is clearly 1 cup short of a full service.", "I'm a little teapot, short and stout...",
        "I'm rubber you're glue.........!", "Lies!!! It's all lies!!!", "Look over there! A King Black Dragon!",
        "Lumbridge? No, I wouldn't be seen dead there.", "Nah, that Kalphite was weedier than your garden.",
        "Selling ring of poverty 30 mil!", "Sneaky sneaky stick da chompy.", "What level do you need to cook cats?")

    private const val SIR = "@g[sir,madam]"

    /** [partner][round 1..3][question 0..2] */
    val BRANCHES: Map<Int, List<List<Branch>>> = mapOf(
        BRAND to listOf(
            listOf(
                Branch(listOf(n("I composed a poem, would you like to hear it?"), p("Of course, I'd love to."),
                    n("I got up This morning, And had an egg For breakfast")), listOf(
                    Opt("And then what happened?", false, listOf(n("No, that's the whole poem."), p("Oh. I see."))),
                    Opt("Be still, my heart.", true, listOf(n("I'm glad you liked it.", ChatAnim.HAPPY))),
                    Opt("That doesn't even rhyme!", false, listOf(n("Quiet! What would you know about poetry?", ChatAnim.ANGRY))))),
                Branch(listOf(p("I am surprised you do not have hordes of admirers vying to be your significant other, Your Highness."),
                    n("And why do you think that might be, $SIR?")), listOf(
                    Opt("No-one's ever heard of you.", false, listOf(n("I am insulted, $SIR!", ChatAnim.ANGRY))),
                    Opt("They don't understand your poetry as I do.", true, listOf(n("Mmm, a very good answer, $SIR.", ChatAnim.HAPPY))),
                    Opt("They're all already married.", false, listOf(n("Hm, no, I don't think that's the right reason."))))),
                Branch(listOf(p("So, you practice the harp? I see you have one over there."),
                    n("Yes; I play the lyre and the harp, and compose songs, poems and sagas to move you, to delight you and entertain you! Sadly, my father does not think much of the art. What do you think?")), listOf(
                    Opt("You should listen to your father.", false, listOf(n("I'm sorry you feel that way.", ChatAnim.SAD))),
                    Opt("You will be the greatest bard!", true, listOf(n("I'm so glad you agree!", ChatAnim.HAPPY))),
                    Opt("You're an awful bard.", false, listOf(n("I am insulted, $SIR!", ChatAnim.ANGRY)))))),
            listOf(
                Branch(listOf(p("So, why did you decide to become a bard?"),
                    n("Poetry and music have always fascinated me. I am drawn to them like a moth to an overenthusiastic mage who has set himself on fire.")), listOf(
                    Opt("How poetic.", true, listOf(n("Why thank you. Sometimes I amaze even myself.", ChatAnim.HAPPY))),
                    Opt("That's a strange metaphor...", false, listOf(n("It is a simile, but what do you know of poetry?", ChatAnim.ANNOYED))),
                    Opt("Wait, are you the moth or the mage?", false, listOf(n("The moth!"))))),
                Branch(listOf(n("I composed a saga, would you like to hear it?"), p("I don't know if I have time for a whole saga..."),
                    n("Don't worry, it's quite short. Here we go!"),
                    n("Once upon a time there was a Prince, And Brand was his name, He always had a song in his heart, And a rhyme in his head,"),
                    n("And he became the world's greatest bard, And delighted one and all, With his songs and sagas, And Brand was his name!")), listOf(
                    Opt("How inspiring!", true, listOf(n("Thank you! I thought I would compose something for future generations, to tell them my story.", ChatAnim.HAPPY))),
                    Opt("I think my ears are bleeding.", false, listOf(n("If you don't appreciate my singing, you are free to leave!", ChatAnim.ANGRY))),
                    Opt("That's not a saga!", false, listOf(n("It's a short one, I'll admit..."))))),
                Branch(listOf(p("What would you do if you became ruler of Miscellania?"),
                    n("Oh, I would never concern myself with such trivial matters as those involved in ruling a Kingdom. My interests lie solely in the arts.")), listOf(
                    Opt("A much nobler pursuit, to be sure.", true, listOf(n("I am glad you agree.", ChatAnim.HAPPY))),
                    Opt("If only you were any good at them...", false, listOf(n("I am insulted, %n!", ChatAnim.ANGRY))),
                    Opt("You're just afraid of responsibility.", false, listOf(n("Perhaps you are right...", ChatAnim.SAD)))))),
            listOf(
                Branch(listOf(n("I wrote a song about you. Would you like to hear it?"), p("I'd love to!"),
                    n("Your hair is like a waterfall Or perhaps a bramble bush Your eyes are like an ocean on which I want to sail the ship of our connection!")), listOf(
                    Opt("Eyes...ship...sail...what?", false, listOf(n("Was it really that hard to understand?"))),
                    Opt("That was awful!", false, listOf(n("Fine! See if I write you any more songs!", ChatAnim.ANGRY))),
                    Opt("That was lovely. I'm touched!", true, listOf(n("I'm glad you liked it, my dear.", ChatAnim.HAPPY))))),
                Branch(listOf(n("Tell me, have you ever composed any poems yourself?")), listOf(
                    Opt("I wouldn't presume to have the skill...", true, listOf(n("You're right, it takes great skill and inspiration to be a great poet such as myself.", ChatAnim.HAPPY))),
                    Opt("Not really, but it can't be that hard.", false, listOf(n("You don't seem to understand poetry at all..."))),
                    Opt("There once was a man from Varrock...", false, listOf(n("Don't lower the art of poetry with such bawdy rhymes!", ChatAnim.ANGRY))))),
                Branch(listOf(p("What do you think of your sister?"),
                    n("We don't always see eye-to-eye, but she understands my art better than our father.")), listOf(
                    Opt("I'm glad to hear it.", true, listOf(n("Of course, she couldn't understand as well as you do, my dear.", ChatAnim.HAPPY))),
                    Opt("What art is that?", false, listOf(n("Music and poetry. Surely you haven't forgotten already?"))),
                    Opt("You should listen to your father.", false, listOf(n("I'm sorry you think so.", ChatAnim.SAD))))))),
        ASTRID to listOf(
            listOf(
                Branch(listOf(p("So, you practice archery? I see you have a bow mounted on your wall."),
                    n("Yes; my father thinks it is a cowardly art, but I find there is just as much courage, and more skill, involved in going into combat with just a bow and quiver. What do you think?")), listOf(
                    Opt("Archers are all cowards!", false, listOf(n("I am insulted, $SIR!", ChatAnim.ANGRY))),
                    Opt("Archery is a noble art!", true, listOf(n("I'm so glad you agree!", ChatAnim.HAPPY))),
                    Opt("You should listen to your father.", false, listOf(n("I'm sorry you feel that way.", ChatAnim.SAD))))),
                Branch(listOf(p("So, tell me about all these other admirers you have."),
                    n("They never cease to bother me. They swarm around me like flies, all hoping to win my heart."),
                    n("Perhaps I should use them for target practice!")), listOf(
                    Opt("I don't know why they bother...", false, listOf(n("I don't know why YOU bother.", ChatAnim.ANNOYED))),
                    Opt("You monster!", false, listOf(n("I was only joking."))),
                    Opt("Hahahaha!", true, listOf(p("I can hold them still for you if you like.", ChatAnim.LAUGH),
                        n("How do you know I wouldn't hit you as well?"), p("I have confidence in your skills, Your Royal Highness.")), spoken = "Hahahaha!"))),
                Branch(listOf(p("What do you think of Advisor Ghrim?"),
                    n("He's a bit scary sometimes, but he's always so nice to me! When I was young, I called him Uncle Ghrim.")), listOf(
                    Opt("I think he's far too grumpy.", false, listOf(n("I'm sure he'd lighten up if you were nicer."))),
                    Opt("He's been very helpful.", true, listOf(n("Yes, my father made a wise decision when he chose him to be his advisor.", ChatAnim.HAPPY))),
                    Opt("No wonder you turned out like this...", false, listOf(n("I'm insulted, $SIR!", ChatAnim.ANGRY)))))),
            listOf(
                Branch(listOf(p("What would you do if you ruled this Kingdom?"),
                    n("Very little. It's not as if there's much to it... I might try to set up trade with other islands.")), listOf(
                    Opt("That's not very enterprising.", false, listOf(n("Fine. You try to do better!", ChatAnim.ANNOYED))),
                    Opt("That sounds like a good idea.", true, listOf(n("Thank you.", ChatAnim.HAPPY))),
                    Opt("What a silly idea!", false, listOf(n("Watch it, or you won't get the chance to do better.", ChatAnim.ANGRY)),
                        spoken = "What a silly idea! As if anyone would be interested!"))),
                Branch(listOf(p("So what's the history of these islands?"),
                    n("Well, nothing very exciting ever happened until my father declared war on Etceteria..."),
                    p("Why did he do that?"), n("Queen Sigrid of Etceteria insulted him.")), listOf(
                    Opt("Hahahaha!", false, listOf(n("It's not that funny.", ChatAnim.ANNOYED), p("Well excuse me, Princess!"))),
                    Opt("He probably deserved it.", false, listOf(n("I'm insulted, %n!", ChatAnim.ANGRY))),
                    Opt("What happened next?", true, listOf(n("He realised that neither of us have an army."))))),
                Branch(listOf(p("So why are you so interested in archery?"),
                    n("I'm not sure. Even when I was little, archery always fascinated me.")), listOf(
                    Opt("I'm quite fond of it myself.", true, listOf(n("It's good to know someone who shares my interests.", ChatAnim.HAPPY))),
                    Opt("You should stick to knitting.", false, listOf(n("I'll knit you a lovely jumper, shall I? It'll keep you warm when I have you exiled to the icelands.", ChatAnim.ANGRY))),
                    Opt("You should try swordfighting instead.", false, listOf(n("That's not really the kind of thing I'm interested in.")))))),
            listOf(
                Branch(listOf(n("So, my dear, what do you think of Miscellania?")), listOf(
                    Opt("It's a lovely little country.", true, listOf(n("I'm glad you like it.", ChatAnim.HAPPY))),
                    Opt("It's boring.", false, listOf(n("Then perhaps you shouldn't be thinking of becoming its ruler.", ChatAnim.ANNOYED))),
                    Opt("Well, I've seen better...", false, listOf(n("I'm quite fond of it myself..."))))),
                Branch(listOf(p("What do you think of your brother?"),
                    n("We don't always get along, but I'm sure he's a nice guy at heart.")), listOf(
                    Opt("And what a great bard he makes!", true, listOf(n("Haha! Oh yes, quite the bard, he is.", ChatAnim.LAUGH))),
                    Opt("I have heard better drains!", false, listOf(n("You don't sound like a nightingale yourself!", ChatAnim.ANNOYED))),
                    Opt("I really don't like him.", false, listOf(n("That's not a nice thing to say."))))),
                Branch(listOf(p("Do you go out into battle often?"), n("Not often, no. I sometimes go hunting...")), listOf(
                    Opt("And you call yourself an archer?", false, listOf(n("I take what chance for practice I can get."))),
                    Opt("Hunting the mighty rabbits outside the castle?", false, listOf(n("That's not funny.", ChatAnim.ANNOYED)),
                        spoken = "Hunting the mighty rabbits outside the castle? Slaying the foul fowl that terrorises the town?"),
                    Opt("I suppose you don't have much opportunity to.", true, listOf(n("Exactly! Perhaps you could take me with you sometime, dear.", ChatAnim.HAPPY))))))))

    /** A question of this round not yet answered well, picked at random, or -1. */
    fun pickQuestion(player: Player): Int {
        val open = (0..2).filter { !flag(player, it) }
        return if (open.isEmpty()) -1 else open.random()
    }

    /** What talking to [npcId] leads to, as a label of [HeirDialogue]. */
    fun route(player: Player, npcId: Int): String {
        val stage = Q.stage(player)
        if (npcId == NPCs.PRINCE_BRAND_1371 && stage in Q.NEW_ANTHEM until Q.TREATY &&
            !inInventory(player, Items.AWFUL_ANTHEM_3894) && !inInventory(player, Items.GOOD_ANTHEM_3895))
            return if (stage == Q.NEW_ANTHEM) "anthem" else "anthem-lost"
        if (!isPartner(player, npcId)) return if (stage >= Q.COMPLETE) "sibling-after" else "sibling"
        return when (court(player)) {
            0 -> "introduce"
            1 -> if (!questionsDone(player)) "question" else if (flag(player, GIFT) && flag(player, EMOTE)) "formal" else "round1-done"
            2 -> if (!questionsDone(player)) "question" else if (flag(player, GIFT)) "fond" else "round2-done"
            3 -> if (!questionsDone(player)) "question" else "round3-done"
            else -> if (stage >= Q.COMPLETE) "married" else "engaged"
        }
    }

    /** The heir's answer to an emote, and the round's emote when it is the right one in the heir's own room. */
    fun emoted(player: Player, emote: Emotes) {
        if (!Q.CASTLE_UPSTAIRS.insideBorder(player)) return
        val brand = Q.BRAND_ROOM.insideBorder(player)
        val astrid = Q.ASTRID_ROOM.insideBorder(player)
        if (!brand && !astrid) return
        val npcId = if (brand) NPCs.PRINCE_BRAND_1371 else NPCs.PRINCESS_ASTRID_1372
        val npc = findLocalNPC(player, npcId) ?: return
        val reply = emoteReply(player, npcId, emote) ?: return
        if (isPartner(player, npcId)) {
            val c = court(player)
            if (c == 1 && (if (npcId == NPCs.PRINCE_BRAND_1371) emote in BRAND_ROUND1 else emote in DANCES)) setFlag(player, EMOTE)
            if (c == 3 && emote == Emotes.BLOW_KISS) setFlag(player, EMOTE)
        }
        face(npc, player)
        sendNPCDialogue(player, npcId, fill(player, reply), if (emote == Emotes.BLOW_KISS && court(player) >= 3) ChatAnim.HAPPY else ChatAnim.NEUTRAL)
    }

    private val GREET = setOf(Emotes.BOW, Emotes.WAVE, Emotes.GOBLIN_BOW)
    private val WRONG = setOf(Emotes.ANGRY, Emotes.CRY, Emotes.SALUTE, Emotes.PANIC)
    private val SILLY = setOf(Emotes.JUMP_FOR_JOY, Emotes.RASPBERRY, Emotes.GLASS_BOX, Emotes.CLIMB_ROPE, Emotes.LEAN, Emotes.GLASS_WALL)
    val DANCES = setOf(Emotes.DANCE, Emotes.JIG, Emotes.SPIN, Emotes.HEADBANG, Emotes.GOBLIN_SALUTE, Emotes.ZOMBIE_DANCE)
    val BRAND_ROUND1 = setOf(Emotes.CHEER, Emotes.CLAP)

    fun emoteReply(player: Player, npcId: Int, emote: Emotes): String? {
        val brand = npcId == NPCs.PRINCE_BRAND_1371
        if (!isPartner(player, npcId)) return when (emote) {
            in GREET -> "Hello!"
            in WRONG -> "What's wrong, $SIR?"
            Emotes.CHEER -> if (brand) "Thank you, $SIR." else "If you want to cheer someone on, $SIR, I suggest you find my brother."
            Emotes.CLAP -> if (brand) "Thank you, $SIR." else "If you want to applaud someone, $SIR, I suggest you find my brother."
            Emotes.BECKON -> "I'm staying right here."
            Emotes.LAUGH -> "What's so funny, $SIR?"
            in SILLY -> "Hmph!"
            in DANCES -> "You dance well, $SIR."
            Emotes.BLOW_KISS -> "Sorry, $SIR, but I'm not interested."
            else -> null
        }
        val c = court(player)
        val you = when { c <= 1 -> SIR; c == 2 -> "%n"; else -> "dear" }
        return when (emote) {
            in GREET -> "Hello!"
            in WRONG -> "What's wrong, $you?"
            Emotes.CHEER -> if (brand) "Thank you. It's nice to be appreciated." else "If you want to cheer someone on, $you, I suggest you find my brother."
            Emotes.CLAP -> if (brand) (if (c <= 1) "Thank you. It's nice to be appreciated." else "Thank you, $you.")
                else "If you want to applaud someone, $you, I suggest you find my brother."
            Emotes.BECKON -> "I'm staying right here."
            Emotes.LAUGH -> "What's so funny, $you?"
            in SILLY -> "You are silly!"
            in DANCES -> if (brand) "You dance well, $you." else "Impressive. I like someone who knows how to dance."
            Emotes.BLOW_KISS -> when {
                c < 3 -> "Let's not get ahead of ourselves now, $you!"
                brand -> "You flatter me, my dear."
                else -> if (RandomFunction.random(2) == 0) "*giggle* My, aren't you the charmer?" else "That's very sweet, darling."
            }
            else -> null
        }
    }

    /** Using an item on either heir; true when handled (always). */
    fun gift(player: Player, npc: NPC, item: Int) {
        val brand = npc.id == NPCs.PRINCE_BRAND_1371
        if (!isPartner(player, npc.id)) { line(player, npc, "No thank you, $SIR."); return }
        val c = court(player)
        val you = when { c <= 1 -> SIR; c == 2 -> "%n"; else -> "dear" }
        when {
            item in Q.RINGS -> when {
                c >= 4 -> line(player, npc, "You've already given me one, remember?")
                c == 3 && questionsDone(player) && flag(player, EMOTE) -> DialogueLabeller.open(player, GiftDialogue(item, GiftDialogue.RING), npc)
                else -> line(player, npc, "I couldn't possibly accept this.")
            }
            item in Q.FLOWERS && c >= 1 -> if (c > 1 || flag(player, GIFT)) line(player, npc, "You've already given me some, but thank you.")
                else DialogueLabeller.open(player, GiftDialogue(item, GiftDialogue.FLOWERS), npc)
            (if (brand) item in Q.CAKES else item in Q.BOWS) && c >= 2 -> if (c > 2 || flag(player, GIFT)) line(player, npc, "You've already given me one, but thank you.")
                else DialogueLabeller.open(player, GiftDialogue(item, GiftDialogue.SECOND), npc)
            else -> line(player, npc, "No thank you, $you.")
        }
    }

    private fun line(player: Player, npc: NPC, text: String) {
        face(npc, player)
        sendNPCDialogue(player, npc.id, fill(player, text))
    }
}

/** "Is this for me? Really?": flowers, the round's second gift, or the ring and the proposal. */
class GiftDialogue(private val item: Int, private val kind: Int) : DialogueLabeller() {
    companion object { const val FLOWERS = 0; const val SECOND = 1; const val RING = 2 }

    override fun addConversation() {
        val p = player!!
        val brand = Courtship.partner(p) == Courtship.BRAND
        npc(ChatAnim.HAPPY, if (kind == FLOWERS) "Are these for me? Really?" else "Is this for me? Really?")
        options(DialogueOption("yes", "Yes", skipPlayer = true), DialogueOption("no", "No", skipPlayer = true))
        label("yes")
        exec { player, _ -> if (kind == RING) loadLabel(player, "ring") }
        player(ChatAnim.HAPPY, when {
            kind == FLOWERS -> "Of course, Your Royal Highness."
            brand -> "Of course, Prince."
            else -> "Of course, Princess."
        })
        exec { player, _ ->
            if (removeItem(player, item)) Courtship.setFlag(player, Courtship.GIFT)
        }
        npc(ChatAnim.HAPPY, if (kind == FLOWERS) "Thank you! They're lovely!" else "Thank you! It's lovely!")
        goto("end")
        label("ring")
        player(ChatAnim.HAPPY, if (brand) "Yes, a gift fit for my prince!" else "Yes, a gift fit for my Princess!")
        player(if (brand) "Prince Brand, will you marry me?" else "Princess Astrid, will you marry me?")
        exec { player, _ -> if (removeItem(player, item)) Courtship.advance(player, 4) }
        npc(ChatAnim.HAPPY, if (brand) "My heart is an open book to you, my dear, and all the pages say yes... ''Yes''!"
            else "Oh, my dear, I thought you'd never ask! Of course I'll marry you!")
        npc(ChatAnim.HAPPY, "We'll have to put off the actual ceremony until we can find a priest, but you can tell my father I have agreed to marry you.")
        goto("end")
        label("no")
        player(if (kind != RING) "No, I was just showing you." else if (brand) "No, my dear, I was just showing you." else "No, my darling, I was just showing you.")
        npc("Oh, all right.")
        label("end")
    }
}

@Initializable
class HeirDialoguePlugin(player: Player? = null) : DialoguePlugin(player) {
    override fun newInstance(player: Player?): DialoguePlugin = HeirDialoguePlugin(player)
    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        openDialogue(player, HeirDialogue(), npc)
        return false
    }
    override fun getIds() = intArrayOf(NPCs.PRINCE_BRAND_1371, NPCs.PRINCESS_ASTRID_1372)
}

/** Talking to Prince Brand or Princess Astrid: the anthem, the courtship by round, and the heir after the regency. */
class HeirDialogue : DialogueLabeller() {
    private var question = -2
    private var nonsense = ""
    private var order = listOf(0, 1, 2)
    private var round = 1

    override fun addConversation() {
        val p = player!!
        val brand = npc!!.id == NPCs.PRINCE_BRAND_1371
        if (question == -2) {
            question = Courtship.pickQuestion(p)
            nonsense = Courtship.NONSENSE.random()
            order = listOf(0, 1, 2).shuffled()
            round = Courtship.court(p).coerceIn(1, 3)
        }
        val branch = if (question >= 0) Courtship.BRANCHES[Courtship.partner(p)]!![round - 1][question] else null
        fun say(l: Courtship.Line) { val t = Courtship.fill(p, l.text); if (l.npc) npc(l.anim, t) else player(l.anim, t) }

        exec { player, npc -> loadLabel(player, Courtship.route(player, npc.id)) }

        label("anthem")
        player("I need someone to compose a new anthem for Etceteria.")
        npc(ChatAnim.HAPPY, "You've come to the right bard! I'll write one for you immediately!")
        player("You can take your time, really...")
        npc(ChatAnim.HAPPY, "No problem, I'm already done! Here, listen!")
        npc("'Etceteria, Etceteria, Oh what a great country it is, Etceteria, Etceteria, So I wrote a song about it.'")
        npc("'It's somewhere in the sea, And it looks very nice, If it weren't for your ancestors, It wouldn't be there at all,'")
        npc("'And when things aren't going too well, We sing this lovely song, And then we'll all feel so much better, It won't take very long.'")
        goto("anthem-copy")
        label("anthem-lost")
        player("I lost my copy of the *ahem* theme you composed...")
        npc(ChatAnim.HAPPY, "Fear not! I made many, many more!")
            goto("anthem-copy")
        label("anthem-copy")
        npc(ChatAnim.HAPPY, "Here's a copy, you can keep it!")
        exec { player, _ ->
            addItemOrDrop(player, Items.AWFUL_ANTHEM_3894)
            Q.setStage(player, Q.AWFUL_ANTHEM)
        }
        player("...that's lovely, thanks.")
        npc(if (Courtship.engaged(p) && Courtship.isPartner(p, npc!!.id)) "Don't mention it, dear." else "Don't mention it, @g[sir,madam].")

        label("sibling")
        npc("Good day, @g[sir,madam].")
        player("Good day, Your Royal Highness.")
        label("sibling-after")
        npc(Courtship.fill(p, "Good day, %n."))
        player(if (brand) "Good day, Prince Brand." else "Good day, Princess Astrid.")

        label("introduce")
        npc("Good day, @g[sir,madam].")
        player("Good day, Your Royal Highness.")
        player("As I'm sure you are aware, your father the King is seeking someone to rule the Kingdom in his stead. I have put myself forward, but in order for me to become ruler...")
        npc("...you have to earn my approval?")
        player("Yes, Your Royal Highness.")
        exec { player, _ -> loadLabel(player, if (brand) "introduce-brand" else "introduce-astrid") }
        label("introduce-brand")
        npc(ChatAnim.LAUGH, "Ahahahaha!")
        npc("Come now, what interest would I have in a crass adventurer like yourself? What would you know of the poetry that flows through my veins like an avalanche through a peaceful mountain village?")
        player("I think you may find I know good poetry when I see it, Your Royal Highness...")
        npc("This may be the case. I am willing to give you a chance; if you impress me enough, I will consider trusting you as our regent.")
        exec { player, _ -> if (Courtship.court(player) == 0) Courtship.advance(player, 1) }
        goto("end")
        label("introduce-astrid")
        npc("You realise, I hope, that many have tried to impress me.")
        player("I take it you are not especially inspired by any of them?")
        npc("That is true. However, I am willing to give you a chance; if you impress me enough, I will consider trusting you as our regent.")
        exec { player, _ -> if (Courtship.court(player) == 0) Courtship.advance(player, 1) }
        goto("end")

        label("question")
        if (branch != null) {
            for (l in branch.intro) say(l)
            options(*order.map { DialogueOption("ans$it", branch.options[it].label, Courtship.fill(p, branch.options[it].spoken)) }.toTypedArray(),
                DialogueOption("nonsense", nonsense))
            for (i in 0..2) {
                label("ans$i")
                for (l in branch.options[i].lines) say(l)
                if (branch.options[i].correct) exec { player, _ -> Courtship.setFlag(player, question) }
                goto("end")
            }
        }
        label("nonsense")
        npc(ChatAnim.THINKING, "...What?")
        goto("end")

        label("round1-done")
        npc("Good day, @g[sir,madam].")
        player("Good day, Your Royal Highness.")
        goto("end")

        label("formal")
        npc(ChatAnim.HAPPY, if (brand) "You have perhaps more poetry in your soul than I first thought, @g[sir,madam]..."
            else "You are perhaps a more interesting person than I first took you for, @g[sir,madam]...")
        exec { player, _ -> loadLabel(player, if (brand) "formal-brand" else "formal-astrid") }
        label("formal-brand")
        player("I'm flattered to hear you say so, Your Royal Highness.")
        npc("Oh, but I realise you have not yet told me your name!")
        player(Courtship.fill(p, "My name is %n, Your Highness."))
        npc(Courtship.fill(p, "Then I shall I call you %n, @g[sir,madam], and you shall call me Prince."))
        player("Very well, Prince.")
        exec { player, _ -> if (Courtship.court(player) == 1) Courtship.advance(player, 2) }
        goto("end")
        label("formal-astrid")
        npc("Oh, but I realise you have not yet told me your name!")
        player(Courtship.fill(p, "My name is %n, Your Highness."))
        npc(Courtship.fill(p, "Then may I call you %n, @g[sir,madam]?"))
        player("If I may call you Astrid, Your Royal Highness.")
        npc("You may call me 'Princess'.")
        player("Very well, Princess.")
        exec { player, _ -> if (Courtship.court(player) == 1) Courtship.advance(player, 2) }
        goto("end")

        label("round2-done")
        npc(Courtship.fill(p, "Good day, %n."))
        player(if (brand) "Good day, my Prince." else "Good day, Princess.")
        goto("end")

        label("fond")
        npc(ChatAnim.HAPPY, Courtship.fill(p, "I must admit I am growing quite fond of you, %n."))
        exec { player, _ -> loadLabel(player, if (brand) "fond-brand" else "fond-astrid") }
        label("fond-brand")
        player("Could it be, my Prince, that you would consider trusting a crass adventurer such as myself to run your kingdom?")
        npc("Not quite yet, my good friend; let us just say, the future is a maze of inescapable decisions, and you are one possible answer.")
        exec { player, _ -> if (Courtship.court(player) == 2) Courtship.advance(player, 3) }
        goto("end")
        label("fond-astrid")
        player("My, could it be that I have succeeded where so many before me have failed, and finally earned the trust of the Princess?")
        npc("Not yet, my dear; let us just say you have made it onto the shortlist.")
        exec { player, _ -> if (Courtship.court(player) == 2) Courtship.advance(player, 3) }
        goto("end")

        label("round3-done")
        npc(ChatAnim.HAPPY, if (brand) "Hello, dear" else "Hello, dear.")
        player(if (brand) "Hello, my Prince." else "Hello, darling.")
        goto("end")

        label("engaged")
        npc(ChatAnim.HAPPY, if (brand) "How are you doing, dear? Have you convinced my father yet?" else "How are you doing, darling? Have you convinced my father yet?")
        player(if (brand) "Not yet, my dear." else "Not yet, my darling.")
        goto("end")

        label("married")
        options(DialogueOption("priest", "Discuss relationship", skipPlayer = true), DialogueOption("end", "Never mind.", skipPlayer = true))
        label("priest")
        player("Have you found a priest for our marriage yet?")
        npc(if (brand) "I'm afraid not, dear. I don't think there is one to be had on these islands for love nor money..."
            else "I'm afraid not, darling. I don't think there is one to be had on these islands for love nor money...")
        npc("Do not fear, though; I shall call for you as soon as one is found.")
        label("end")
    }
}
