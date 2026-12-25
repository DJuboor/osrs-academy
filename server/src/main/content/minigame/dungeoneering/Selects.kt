package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild

/**
 * The leader's floor choice: 601's 947 ("Select Floor"), ported to our 753 (Rs601.kt's DG_IFACES), 601's component
 * numbers kept. A row per floor (48 on: floor 1 at 48), shown up to the party's deepest; a click picks it, Confirm sets it.
 */
object FloorSelect {
    const val IFACE = 753
    const val FIRST_ROW = 48; const val CLOSE = 23; const val CONFIRM = 766
    const val HIGHLIGHT = 39; const val ROW_FLOOR = 44; const val ROW_THEME = 45; const val CHOSEN = 765
    /**
     * The five member columns (601's 947), member 1's to member 5's, each a run of components from the one given: a piece
     * of the coloured bar for each floor ([bar]), a layer, a veil for each floor that dims its piece but for a tick
     * ([tick]), and the yellow marker ([MARKER]).
     */
    val COLUMNS = intArrayOf(608, 486, 364, 242, 120)
    const val MARKER = 121
    fun bar(column: Int, floor: Int) = COLUMNS[column] + floor - 1
    fun tick(column: Int, floor: Int) = COLUMNS[column] + 60 + floor
    private const val PICK = "dg:floor-pick"
    /** The window's own words (601's), their middle paragraph as a world with the dg_floors_by_level dial has it. */
    const val HELP = 770
    private const val HELP_BY_LEVEL = "The deeper you go down into Daemonheim, the more powerful the creatures become. As the difficulty " +
        "increases with depth, so does the Dungeoneering XP reward you receive at the end of a raid.<br><br>On this world you may access " +
        "any floor you have the necessary Dungeoneering skill level for, whether or not you have completed a raid of the floor before " +
        "it.<br><br>All members of your party must have the floor unlocked for you to raid it. To see which floors are unlocked by all " +
        "players, look at the columns that run vertically down the screen to the left - there's a column for each member of your group."

    fun open(p: Player) {
        if (!Parties.isLeader(p)) { sendMessage(p, "Only the party leader can change the floor."); return }
        openInterface(p, IFACE)
        val party = Parties.mine(p)
        for (f in 1..Floors.LAST) setComponentVisibility(p, IFACE, FIRST_ROW + f - 1, f > party.deepest)
        // 601's scripts drew the columns; as the wiki's Select Floor shots of April 2010 have them: a member's bar is lit
        // down to their deepest open floor with the marker under it, and the floors cleared since their last reset are
        // ticked; an empty column is dark, its marker at the top
        for (i in COLUMNS.indices) {
            val m = party.members.getOrNull(i)
            val open = m?.open ?: 0
            for (f in 1..Floors.LAST) {
                setComponentVisibility(p, IFACE, bar(i, f), f > open)
                setComponentVisibility(p, IFACE, tick(i, f), m?.progress?.isDone(f) != true)
            }
            PacketRepository.send(RepositionChild::class.java, ChildPositionContext(p, IFACE, COLUMNS[i] + MARKER, 3, 10 * open))
        }
        if (platform.scaling.Scaling.dgFloorsByLevel) setInterfaceText(p, HELP_BY_LEVEL, IFACE, HELP)
        // the rows past the deepest take no click: who they are shut to
        party.floorShut(party.deepest + 1, p.username)?.takeIf { party.deepest < Floors.LAST }?.let { sendMessage(p, it) }
        show(p, Parties.floorAndComplexity(p).first)
    }

    private fun show(p: Player, floor: Int) {
        setAttribute(p, PICK, floor)
        setInterfaceText(p, "$floor", IFACE, CHOSEN)
        setInterfaceText(p, "$floor", IFACE, ROW_FLOOR)
        setInterfaceText(p, Floors.theme(floor).name.lowercase().replaceFirstChar { it.uppercase() }, IFACE, ROW_THEME)
        // the highlight over the chosen row (601's script moved it): floor 1's row at 61, ten down a floor
        PacketRepository.send(RepositionChild::class.java, ChildPositionContext(p, IFACE, HIGHLIGHT, 0, 61 + 10 * (floor - 1)))
    }

    fun click(p: Player, component: Int) {
        when (component) {
            CLOSE -> closeInterface(p)
            CONFIRM -> {
                Parties.choose(p, floor = p.getAttribute(PICK, 1))?.let { sendMessage(p, it) }
                closeInterface(p); PartyPanel.refreshParty(p)
            }
            in FIRST_ROW until FIRST_ROW + Floors.LAST -> {
                val floor = component - FIRST_ROW + 1
                Parties.mine(p).floorShut(floor, p.username)?.let { sendMessage(p, it) } ?: show(p, floor)
            }
        }
    }
}

/**
 * The leader's complexity choice: 601's 938 ("Select Complexity"), ported to our 714, 601's component numbers kept. Six
 * buttons (56 on, five apart), each with its marker container just after; the skills list's rows (an icon and a name,
 * 87-116) by the complexity that adds them, and the XP penalty line. A complexity shut to anyone in the party is a grey
 * number without its gem, which is its button, and the window's words say who it is shut to.
 */
object ComplexitySelect {
    const val IFACE = 714
    const val FIRST = 56; const val CLOSE = 20; const val CONFIRM = 39; const val CHOSEN = 42; const val PENALTY = 117
    /** A complexity's gem and its number, [FIRST] on; the window's own words. */
    fun gem(c: Int) = FIRST + 5 * (c - 1)
    fun number(c: Int) = gem(c) + 4
    const val HELP = 25
    private const val GREY = "9f9f9f"
    private const val WORDS = "The complexity of a dungeon determines how many of your skills and abilities will be tested in a raid. " +
        "Choosing a lower complexity will make the dungeon more straight-forward to complete, but it will also lower the Dungeoneering XP " +
        "reward you receive at the end.<br><br>"
    private const val WORDS_FIRST = "When you first start Dungeoneering, only complexity 1 will be unlocked. "
    private const val WORDS_NEXT = "You must complete at least one raid at that complexity before you can unlock the next."
    /** The skills list's rows (icon, name) in 601's order and the complexity each comes with. */
    private val ROWS = listOf(87 to 1, 89 to 2, 91 to 2, 93 to 2, 95 to 2, 97 to 3, 99 to 3, 101 to 3, 103 to 4, 105 to 4, 107 to 4,
        109 to 5, 111 to 5, 113 to 5, 115 to 6)
    private const val PICK = "dg:complexity-pick"

    fun open(p: Player) {
        if (!Parties.isLeader(p)) { sendMessage(p, "Only the party leader can change the complexity."); return }
        openInterface(p, IFACE)
        val party = Parties.mine(p)
        for (c in 1..6) {
            val shut = c > party.complexity
            setComponentVisibility(p, IFACE, gem(c), shut)
            setInterfaceText(p, if (shut) "<col=$GREY>$c</col>" else "$c", IFACE, number(c))
        }
        setInterfaceText(p, WORDS + (party.complexityShut(party.complexity + 1, p.username)?.takeIf { party.complexity < 6 }?.let { "$it " } ?: WORDS_FIRST) + WORDS_NEXT +
            (if (party.complexity == 5) " Complexity 6 also takes a Summoning pouch made on that floor." else ""), IFACE, HELP)
        show(p, Parties.floorAndComplexity(p).second)
    }

    private fun show(p: Player, c: Int) {
        setAttribute(p, PICK, c)
        setInterfaceText(p, "$c", IFACE, CHOSEN)
        for (i in 1..6) setComponentVisibility(p, IFACE, FIRST + 5 * (i - 1) + 1, i != c)
        for ((row, at) in ROWS) { setComponentVisibility(p, IFACE, row, at > c); setComponentVisibility(p, IFACE, row + 1, at > c) }
        setInterfaceText(p, "${100 - (Floors.complexityKept(c) * 100).toInt()}% XP Penalty", IFACE, PENALTY)
    }

    fun click(p: Player, component: Int) {
        when (component) {
            CLOSE -> closeInterface(p)
            CONFIRM -> {
                Parties.choose(p, complexity = p.getAttribute(PICK, 1))?.let { sendMessage(p, it) }
                closeInterface(p); PartyPanel.refreshParty(p)
            }
            else -> if (component >= FIRST && (component - FIRST) % 5 == 0 && (component - FIRST) / 5 < 6) {
                val c = (component - FIRST) / 5 + 1
                Parties.mine(p).complexityShut(c, p.username)?.let { sendMessage(p, it) } ?: show(p, c)
            }
        }
    }
}
