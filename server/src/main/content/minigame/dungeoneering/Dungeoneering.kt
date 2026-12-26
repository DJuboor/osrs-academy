package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/** The way into a floor: the entrance's Climb-down for a player alone, the Group Finder for a party. */
object Dungeoneering {
    fun member(p: Player) = Member(p.username, getStatLevel(p, Skills.DUNGEONEERING), progress(p))

    private const val DONE = "/save:dg:done"; private const val PREVIOUS = "/save:dg:previous"
    private const val UNLOCKED = "/save:dg:unlocked"; private const val COMPLEXITY = "/save:dg:complexity"

    fun progress(p: Player) = DungeonProgress(p.getAttribute(DONE, 0L), p.getAttribute(PREVIOUS, 0), p.getAttribute(UNLOCKED, 1), p.getAttribute(COMPLEXITY, 1))

    private const val TOKENS = "/save:dg:tokens"
    fun tokens(p: Player): Int = p.getAttribute(TOKENS, 0)
    fun addTokens(p: Player, n: Int) { if (n > 0) setAttribute(p, TOKENS, tokens(p) + n) }
    fun spendTokens(p: Player, n: Int): Boolean = (n in 1..tokens(p)).also { if (it) setAttribute(p, TOKENS, tokens(p) - n) }

    fun save(p: Player, g: DungeonProgress) {
        setAttribute(p, DONE, g.done); setAttribute(p, PREVIOUS, g.previous)
        setAttribute(p, UNLOCKED, g.unlocked); setAttribute(p, COMPLEXITY, g.complexity)
    }

    /**
     * The entrance's Climb-down: the party's leader (or a player alone) picks the floor size the party's numbers allow
     * and the difficulty (up to the party's size), and goes down with every member on the peninsula. Floor and
     * complexity are the party interface's ([Parties.floorAndComplexity]); where a member can't play what the leader chose,
     * the leader is told who and asked before the party goes to the one all can.
     */
    fun climbDown(p: Player) {
        // 2010: a floor is a party's, even one of one, formed from the ring of kinship first
        val g = Parties.group(p) ?: run { sendMessage(p, "You must be in a party to enter a dungeon. Form one from your ring of kinship."); return }
        if (g.leader != p.name) { sendMessage(p, "Only the party leader can start a floor."); return }
        val others = Parties.members(g).filter { it !== p && waits(it) }
        val party = listOf(p) + others
        val (floor, complexity) = Parties.floorAndComplexity(p)
        Parties.lowered(p)?.let { why ->
            choose(p, "Play floor $floor, complexity $complexity?", listOf("Yes.", "No."), why) { if (it == 0) down(p, party, floor, complexity) }
            return
        }
        down(p, party, floor, complexity)
    }

    /** Whether [p] stands on the peninsula, to go down with the party. */
    private fun waits(p: Player) = p.isActive && Parties.PENINSULA.insideBorder(p.location) && Dungeon.of(p) == null

    /** [party] goes down as its leader [p] chose, unless somebody went elsewhere while they did: nobody is taken from there. */
    private fun go(p: Player, party: List<Player>, settings: DungeonSettings) {
        if (party.drop(1).all(::waits)) start(party, settings)
        else sendMessage(p, "Your party isn't all here any more. Climb down again.")
    }

    private fun down(p: Player, party: List<Player>, floor: Int, complexity: Int) {
        // hard mode, for a leader with the Elite tasks' aura and 95 Dungeoneering at complexity 6: its size by the party's, set for all of it
        if (complexity == 6 && DaemonheimTasks.hardMode(p)) {
            choose(p, "Activate Hard Mode?", listOf("Yes.", "No.")) { no ->
                if (no == 1) normal(p, party, floor, complexity)
                else go(p, party, DungeonSettings(floor, complexity, HardMode.size(party.size), party.size, hard = true, guide = Parties.guide(p)))
            }
            return
        }
        normal(p, party, floor, complexity)
    }

    /** The size and difficulty choices of a normal floor. */
    private fun normal(p: Player, party: List<Player>, floor: Int, complexity: Int) {
        val sizes = Floors.sizes(party.size)
        fun go(size: DungeonSize, difficulty: Int) = go(p, party, DungeonSettings(floor, complexity, size, difficulty, guide = Parties.guide(p)))
        fun difficulty(size: DungeonSize) {
            if (party.size == 1) go(size, 1)
            else choose(p, "Made for how many players?", (1..party.size).map { "$it" }) { go(size, it + 1) }
        }
        if (sizes.size == 1) difficulty(sizes[0])
        else choose(p, "Floor $floor, complexity $complexity: size?", sizes.map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }) { difficulty(sizes[it]) }
    }

    /** A chatbox choice of [options] (up to five), [first] said before it; [then] gets the index picked. */
    private fun choose(p: Player, title: String, options: List<String>, first: String? = null, then: (Int) -> Unit) {
        openDialogue(p, object : core.game.dialogue.DialogueFile() {
            init { if (first != null) stage = -1 }
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    -1 -> { dialogue(*first!!.split("<br>").flatMap { splitLines(it).toList() }.take(4).toTypedArray()); stage = 0 }
                    0 -> { options(*options.toTypedArray(), title = title); stage = 1 }
                    1 -> { end(); then(buttonID - 1) }
                }
            }
        })
    }

    /** Starts [settings] for [party] (its leader first), or tells the leader why not. */
    fun start(party: List<Player>, settings: DungeonSettings? = null): Dungeon? {
        val leader = party.first()
        party.firstNotNullOfOrNull { p -> Dungeon.canEnter(p)?.let { p to it } }?.let { (p, why) ->
            sendMessage(p, why); if (p != leader) sendMessage(leader, "${p.username} can't enter yet.")
            return null
        }
        val group = DungeonParty(member(leader)).apply { party.drop(1).forEach { join(member(it)) } }
        val s = settings ?: group.defaults()
        group.refuse(s)?.let { sendMessage(leader, it); return null }
        return Dungeon(s, party).also { it.start() }
    }
}
