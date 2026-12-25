package content.minigame.dungeoneering

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import kotlin.math.roundToInt

/**
 * The end-of-floor screen ("WINterface"): 634's 933 with Jagex's own clientscripts, ported to our 761
 * (DgEndScreen634.kt). They play it on the player's client, a step each 20 ms: the window fades in, then each line comes
 * in turn with its sound, the bars and numbers count up, a skull for each death, and last the total XP and the tokens. A
 * click anywhere on the window, or on its arrow, finishes it at once. The world sends what they show ([Varc]) from
 * [FloorXp], so the lines always add up to what was paid, and the party's names and titles ([Titles]) down the side.
 *
 * Once it is over each member's numbered box stands in the title bar, amber until they pick: Ready (green) or Leave (red),
 * on their own box ([FloorEnd]); closing the window early asks them in the chatbox ([closed]). The chatbox counts the time to the next floor down meanwhile ([countdown]).
 */
object EndScreen {
    const val IFACE = 761
    /** The numbered boxes, the first member's on. */
    val BOXES = listOf(322, 321, 320, 319, 318)
    /** Our clientscript that takes the five names. */
    const val NAMES_SCRIPT = 3284

    /** The varcs its scripts read: 634's own, then ours in place of its varbits and fixed percentages (the cache tool's EndVarc). */
    object Varc {
        const val SIZE = 1188; const val PARTY = 1191; const val GLOW = 1192; const val BONUS_ROOMS = 1195
        const val MEMBERS = 1198; const val TITLES = 1203
        const val LEVEL_MOD = 1236; const val FLOOR_XP = 1237; const val PRESTIGE_XP = 1238; const val BASE_XP = 1239
        const val FLOOR = 1319; const val COMPLEXITY_LEVEL = 1320; const val UNBALANCED = 1321
        const val MEDIUM = 1322; const val LARGE = 1323; const val BONUS_MOST = 1324; const val DIFFICULTY = 1325
        const val COMPLEXITY = 1326; const val GUIDE = 1327; const val DEATHS_KEPT = 1328
        const val XP = 1329; const val TOKENS_FROM = 1330; const val TOKENS = 1331; const val DEATHS = 1332; const val PRESTIGE = 1333
        /** Each member's box: 0 amber, 1 green, 2 red. */
        const val CHOICES = 1397
    }

    /** The most skulls the screen has room for. */
    const val SKULLS = 15
    const val TITLES_EACH = 6
    /** A whole, as the scripts count fractions. */
    private const val WHOLE = 10000

    private fun parts(f: Double) = (f * WHOLE).roundToInt()

    /**
     * The varcs for [x]. The scripts add size, bonus rooms, difficulty and level mod to 100%, then multiply by what
     * complexity, guide mode and deaths leave, showing each one's gain or loss in points of the total. Ours are all added
     * ([Floors.xp]), so each of those three is sent as the share of the total so far that its own points leave.
     */
    fun values(x: FloorXp): Map<Int, Int> {
        val r = x.result
        var total = WHOLE + parts(x.bonusRooms) + parts(x.difficulty) + parts(x.levelMod)
        fun kept(change: Double): Int {
            if (total <= 0) return 0
            val after = (total + parts(change)).coerceAtLeast(0)
            return (after * WHOLE.toDouble() / total).roundToInt().also { total = after }
        }
        return linkedMapOf(
            Varc.SIZE to r.size.ordinal + 1, Varc.PARTY to r.partySize * 10 + r.difficulty, Varc.GLOW to 1,
            Varc.BONUS_ROOMS to parts(r.bonusOpened), Varc.BONUS_MOST to if (r.bonusOpened > 0) (parts(x.bonusRooms) / r.bonusOpened).roundToInt() else 0,
            Varc.MEDIUM to 0, Varc.LARGE to 0, // size is in the floor XP (Floors.floorXp)
            Varc.DIFFICULTY to parts(x.difficulty), Varc.LEVEL_MOD to parts(x.levelMod),
            Varc.COMPLEXITY_LEVEL to r.complexity, Varc.COMPLEXITY to kept(x.complexity), Varc.GUIDE to kept(x.guideMode),
            Varc.DEATHS to r.deaths.coerceAtMost(SKULLS), Varc.DEATHS_KEPT to kept(x.deaths), Varc.UNBALANCED to 0,
            Varc.FLOOR to r.floor, Varc.PRESTIGE to if (r.repeat) 0 else r.prestige,
            // tenths of XP, hundredths of a token
            Varc.FLOOR_XP to x.floor * 10, Varc.PRESTIGE_XP to x.prestige * 10, Varc.BASE_XP to x.base * 10, Varc.XP to x.xp * 10,
            Varc.TOKENS_FROM to if (x.xp > 0) (x.tokens * 100.0 * x.base / x.xp).roundToInt() else 0, Varc.TOKENS to x.tokens * 100,
        )
    }

    /** Opens it for [p]; [party] is the floor's members, in the order every member's screen shows them. */
    fun open(p: Player, d: Dungeon, x: FloorXp, party: List<Player> = d.players.toList()) {
        for ((varc, value) in values(x)) setVarc(p, varc, value)
        val titles = Titles.of(d)
        for (i in BOXES.indices) {
            val member = party.getOrNull(i)
            setVarc(p, Varc.MEMBERS + i, if (member == null) 0 else 1)
            val mine = member?.let { titles[it.name] }.orEmpty()
            for (t in 0 until TITLES_EACH) setVarc(p, Varc.TITLES + i * TITLES_EACH + t, mine.getOrNull(t)?.id ?: 0)
        }
        runcs2(p, NAMES_SCRIPT, *Array<Any>(BOXES.size) { party.getOrNull(it)?.username ?: "" })
        openInterface(p, IFACE)
        FloorMusic.ended(p) // Dungeon Defeated
        sendMessage(p, "Your numbered box shows when the count is done: click it to be ready for the next floor, right-click it to leave.")
    }

    /** A click on one of its components: a member's own box is Ready (its first option) or Leave (its second). */
    fun click(p: Player, button: Int, opcode: Int) {
        val i = BOXES.indexOf(button)
        if (i < 0) return // the arrow, and a member's titles unfolding, are the client's
        if (i != FloorEnd.place(p)) { sendMessage(p, "That is another member's box."); return }
        FloorEnd.choose(p, if (opcode == OP2) FloorEnd.LEAVE else FloorEnd.READY)
    }

    /** [p] closed it (Escape) and their box with it: until they have picked, the chatbox asks instead, a tick on, as the closing takes the chatbox's window too. */
    fun closed(p: Player) { if (FloorEnd.undecided(p)) submitWorldPulse(object : Pulse(1) { override fun pulse(): Boolean { ask(p); return true } }) }

    private fun ask(p: Player) {
        if (!FloorEnd.undecided(p)) return
        openDialogue(p, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> { options("Yes, I'm ready.", "No, leave the dungeon.", title = "Go on to the next floor?"); stage = 1 }
                    1 -> { end(); FloorEnd.choose(player!!, if (buttonID == 2) FloorEnd.LEAVE else FloorEnd.READY) }
                }
            }
        })
    }

    /** A component's second option. */
    private const val OP2 = 196

    /** Shows [p] what [who], the [place]th member, picked. */
    fun chosen(p: Player, place: Int, who: String, choice: Int, waiting: Int) {
        if (place in BOXES.indices) setVarc(p, Varc.CHOICES + place, if (choice == FloorEnd.LEAVE) 2 else 1)
        sendMessage(p, "$who ${if (choice == FloorEnd.LEAVE) "leaves" else "is ready"}${if (waiting > 0) ": waiting for $waiting more." else "."}")
    }

    /** The counts 2010's chatbox gave. */
    private val COUNTS = setOf(30, 25, 20, 15, 10, 5, 4, 3, 2, 1)

    /** Tells [p] the count, on those it is told at. */
    fun countdown(p: Player, count: Int) { if (count in COUNTS) sendMessage(p, "Time until next dungeon: $count") }

    fun close(p: Player) {
        if (p.interfaceManager.hasMainComponent(IFACE)) closeInterface(p) else closeDialogue(p) // the chatbox's question ([closed])
    }
}
