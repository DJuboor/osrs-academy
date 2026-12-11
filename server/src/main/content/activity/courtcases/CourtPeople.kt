package content.activity.courtcases

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location

/** A defendant or witness waiting at the courthouse for one player's case: only they see it. */
class CourtPerson(val owner: Player, id: Int, at: Location, dir: Direction) : NPC(id, at) {
    init {
        isRespawn = false
        isWalks = false
        isNeverWalks = true
        direction = dir
    }

    override fun isHidden(player: Player): Boolean = super.isHidden(player) || player !== owner
}

/**
 * The people of a player's case: those "present at the courthouse" wait there for them (the defendant in the west cell,
 * the rest in the hall), the others are spoken to where they live (Ava and Veronica at Draynor Manor, the bank guard and
 * Morgan in Draynor, Doris, Aris and Oziach, Baba Yaga, the Entrance Guardian and Olaf). Talking to one plays the case's
 * "Talking to ..." section and marks them interviewed.
 */
object CourtPeople {
    private const val SPAWNED = "court:people"
    private val CELL = Location.create(2733, 3466, 0)
    private val HALL = listOf(Location.create(2734, 3470, 0), Location.create(2735, 3471, 0), Location.create(2733, 3471, 0))

    fun spawned(player: Player): List<CourtPerson> = getAttribute(player, SPAWNED, emptyList())

    /** The courthouse's people for the player's case now; called as a case is given, picked, given up or closed. */
    fun refresh(player: Player) {
        clear(player)
        val case = CourtCases.current(player) ?: return
        if (CourtCases.pendingReward(player) != null) return
        val ids = listOf(case.cell) + case.present.keys.filter { it != case.cell }
        val people = ids.filter { it > 0 }.mapIndexedNotNull { i, id ->
            val at = if (i == 0) CELL else HALL.getOrNull(i - 1) ?: return@mapIndexedNotNull null
            CourtPerson(player, id, at, if (i == 0) Direction.NORTH else Direction.SOUTH).also { it.init() }
        }
        setAttribute(player, SPAWNED, people)
    }

    fun clear(player: Player) {
        for (npc in spawned(player)) npc.clear()
        removeAttribute(player, SPAWNED)
    }

    /** Talk-to on [npc]: true when it is one of the player's case's people (or a crime scene's reflection). */
    fun talk(player: Player, npc: NPC): Boolean {
        if (CrimeScenes.inScene(player)) return CrimeScenes.operate(player, npc, "talk-to")
        val case = CourtCases.current(player) ?: return false
        val name = if (npc is CourtPerson) {
            if (npc.owner !== player) return false
            case.present[npc.id] ?: if (npc.id == case.cell) case.defendant else return false
        } else case.away[npc.id] ?: return false
        if (CourtCases.pendingReward(player) != null) return false
        if (CourtCases.side(player) == null) { CourtTalk.play(player, CourtTalk.EARLY, npc.id); return true }
        val key = CourtTalk.section(case, "Talking to $name")
        if (key == null) { sendMessage(player, "${npc.name} has nothing to say until the trial."); return true }
        CourtCases.hear(player, name)
        CourtTalk.play(player, key, npc.id)
        return true
    }
}
