package content.minigame.dungeoneering

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.player.Player
import kotlin.math.roundToInt

/**
 * The end-of-floor screen ("WINterface"): 601's 933, ported to our 761 (Rs601.kt's DG_IFACES), 601's component numbers
 * kept. The world fills it from [FloorXp]: base XP (floor, prestige, their average), the modifier lines in the wiki's
 * order (size, bonus rooms, difficulty, level mod, complexity, guide mode, deaths), the total modifier, total XP and
 * tokens, and the party's names down the side, each with its titles ([Titles]). Ready and Leave are asked in the chatbox beside it ([FloorEnd]).
 */
object EndScreen {
    const val IFACE = 761
    /** Skip: closes the screen; Ready or Leave stays in the chatbox. */
    const val SKIP = 13
    const val TOTAL_XP = 39; const val TOKENS = 41
    const val SIZE_SMALL = 71; const val SIZE_BOXES = 68; const val SIZE_MOD = 74
    const val BONUS_MOD = 75; const val PARTY = 57; const val DIFFICULTY_MOD = 59; const val LEVEL_MOD = 76
    const val COMPLEXITY = 58; const val COMPLEXITY_MOD = 60; const val GUIDE_MOD = 77; const val DEATHS_MOD = 67
    const val TOTAL_MOD = 96; const val UNBALANCED = 84
    const val FLOOR_LABEL = 240; const val FLOOR_XP = 241; const val PRESTIGE_LABEL = 227; const val PRESTIGE_XP = 228; const val BASE_XP = 215
    /** 601's three opaque boxes (sprite 3055) drawn over the Base XP boxes, which its scripts kept out of sight (the 2011
     *  wiki shot shows the text); left up, they hid it. */
    val BASE_FLASHES = 20..22
    /** The party column: each member's box (its name, then six title lines). */
    val MEMBERS = listOf(265 to 309, 266 to 267, 276 to 277, 286 to 287, 296 to 301)

    fun pct(f: Double): String = (f * 100).roundToInt().let { if (it >= 0) "+$it%" else "$it%" }

    fun open(p: Player, d: Dungeon, x: FloorXp) {
        openInterface(p, IFACE)
        FloorMusic.ended(p) // Dungeon Defeated
        val r = x.result
        setInterfaceText(p, "%,d".format(x.xp), IFACE, TOTAL_XP)
        setInterfaceText(p, "%,d".format(x.tokens), IFACE, TOKENS)
        for (c in BASE_FLASHES) setComponentVisibility(p, IFACE, c, true)
        for (s in DungeonSize.values()) setComponentVisibility(p, IFACE, SIZE_BOXES + s.ordinal, s != r.size)
        setInterfaceText(p, "x${r.size.ordinal + 1}", IFACE, SIZE_MOD) // size is in the floor XP (Floors.floorXp)
        setInterfaceText(p, pct(x.bonusRooms), IFACE, BONUS_MOD)
        setInterfaceText(p, "${r.partySize} : ${r.difficulty}", IFACE, PARTY)
        setInterfaceText(p, pct(x.difficulty), IFACE, DIFFICULTY_MOD)
        setInterfaceText(p, pct(x.levelMod), IFACE, LEVEL_MOD)
        setInterfaceText(p, "${r.complexity}", IFACE, COMPLEXITY)
        setInterfaceText(p, pct(x.complexity), IFACE, COMPLEXITY_MOD)
        setInterfaceText(p, pct(x.guideMode), IFACE, GUIDE_MOD)
        setInterfaceText(p, "${r.deaths}: ${pct(x.deaths)}", IFACE, DEATHS_MOD)
        setInterfaceText(p, "${(x.modifier * 100).roundToInt()}%", IFACE, TOTAL_MOD)
        setComponentVisibility(p, IFACE, UNBALANCED, true)
        setInterfaceText(p, "Floor ${r.floor}:", IFACE, FLOOR_LABEL)
        setInterfaceText(p, "%,d".format(x.floor), IFACE, FLOOR_XP)
        setInterfaceText(p, "Prestige: ${if (r.repeat) 0 else r.prestige}", IFACE, PRESTIGE_LABEL)
        setInterfaceText(p, "%,d".format(x.prestige), IFACE, PRESTIGE_XP)
        setInterfaceText(p, "%,d".format(x.base), IFACE, BASE_XP)
        val names = d.players.map { it.username }
        val titles = Titles.of(d)
        for ((i, box) in MEMBERS.withIndex()) {
            setComponentVisibility(p, IFACE, box.first, i >= names.size)
            if (i < names.size) setInterfaceText(p, names[i], IFACE, box.second)
            val mine = d.players.getOrNull(i)?.let { titles[it.name] }.orEmpty()
            for (t in 1..6) {
                val title = mine.getOrNull(t - 1)
                setComponentVisibility(p, IFACE, box.second + t, title == null)
                if (title != null) setInterfaceText(p, title.second.tag + title.first, IFACE, box.second + t)
            }
        }
        ask(p, d)
    }

    /** Ready or Leave, in the chatbox under the screen. */
    private fun ask(p: Player, d: Dungeon) {
        val next = FloorEnd.following(d.settings, Parties.of(d.players), d.players.size).floor
        openDialogue(p, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> { options("Ready: on to floor $next.", "Leave the dungeon.", title = "The next floor starts when everyone is ready"); stage = 1 }
                    1 -> { end(); FloorEnd.choose(player!!, if (buttonID == 2) FloorEnd.LEAVE else FloorEnd.READY) }
                }
            }
        })
    }

    /** Tells [p] who has picked what so far. */
    fun choices(p: Player, d: Dungeon, choice: Map<String, Int>) {
        val waiting = d.players.count { it.name !in choice }
        val last = choice.entries.lastOrNull() ?: return
        val who = d.players.firstOrNull { it.name == last.key }?.username ?: last.key
        sendMessage(p, "$who ${if (last.value == FloorEnd.LEAVE) "leaves" else "is ready"}${if (waiting > 0) ": waiting for $waiting more." else "."}")
    }

    fun close(p: Player) {
        if (p.interfaceManager.hasMainComponent(IFACE)) closeInterface(p)
        p.interfaceManager.closeChatbox()
    }
}
