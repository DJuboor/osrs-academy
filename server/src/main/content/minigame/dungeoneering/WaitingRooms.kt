package content.minigame.dungeoneering

import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import core.api.*
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders

/**
 * The castle hall's waiting rooms behind its barriers (the wiki's Dungeoneering page, 2012-01-22 capture): "In the
 * central 'Free-for-all' barrier, players are automatically teamed up to form a party to any floor. Using any of the
 * other barriers will allow you to enter a dungeon with other people in the room to that specific type of floor. If
 * there are no other suitable adventurers waiting, can solo the dungeon by themselves." Each themed barrier opens to
 * those who have that theme's floors ("Abandoned 1 floors barrier - if unlocked floor level above 11", Furnished above
 * 17, Abandoned 2 above 29; Frozen "if unlocked access to complexity level 6"); a waiting room is Daemonheim's inside,
 * so only the ring of kinship goes through ([Dungeon.canEnter]).
 *
 * Ours: everyone waiting in a room is teamed up every [TEAM_TICKS], up to five a party, those who have waited longest
 * first and the longest-waiting person leading; a person alone goes in solo once he has waited [SOLO_TICKS]. The floor
 * is the deepest of the room's floors every member has open, at the highest complexity all have (Frozen's room plays
 * complexity 6), the largest size the party's count allows, made for its full count.
 */
object WaitingRooms {
    /** A waiting room: its barriers' group name, the floors it teams up for, who may pass, and the room's tiles. */
    class Room(val group: String, val floors: IntRange, val area: ZoneBorders, val inside: Location, val outside: Location, val may: (Member) -> Boolean) {
        /** Players waiting here, by the tick each came in. */
        val waiting = LinkedHashMap<Player, Int>()
    }

    /**
     * 601's map: the barriers in clockwise order from the south-west, Frozen's facing south, Abandoned 1's west, the rest
     * north, each before a closed room; the two east of Abandoned 2's have no barrier in 601's map (Occult's and Warped's
     * came later) and stand empty.
     */
    val ROOMS: List<Room> = listOf(
        Room("frozen", 1..11, ZoneBorders(3438, 3726, 3443, 3731), Location(3441, 3728, 0), Location(3444, 3733, 0)) { it.progress.complexity >= 6 },
        Room("abandoned 1", 12..17, ZoneBorders(3433, 3732, 3440, 3738), Location(3437, 3735, 0), Location(3443, 3734, 0)) { it.open > 11 },
        Room("furnished", 18..29, ZoneBorders(3438, 3739, 3443, 3744), Location(3440, 3742, 0), Location(3443, 3737, 0)) { it.open > 17 },
        Room("free-for-all", 1..Floors.LAST, ZoneBorders(3444, 3739, 3455, 3748), Location(3449, 3744, 0), Location(3449, 3737, 0)) { true },
        Room("abandoned 2", 30..35, ZoneBorders(3456, 3739, 3461, 3744), Location(3458, 3742, 0), Location(3456, 3737, 0)) { it.open > 29 },
    )

    const val TEAM_TICKS = 50
    const val SOLO_TICKS = 100

    fun of(group: String): Room? = ROOMS.firstOrNull { it.group == group }
    fun roomAt(l: Location): Room? = ROOMS.firstOrNull { it.area.insideBorder(l) }

    /** [p] uses the barrier of [group]: out of its room, or in if they may; false when they may not. */
    fun pass(p: Player, group: String): Boolean {
        val room = of(group) ?: return false
        if (room.area.insideBorder(p.location)) { leave(p, room); return true }
        why(p, room)?.let { sendMessage(p, it); return false }
        room.waiting[p] = getWorldTicks()
        p.properties.teleportLocation = room.inside
        sendMessage(p, "You wait to be teamed up for the ${room.group} floors.")
        return true
    }

    /** Why [p] may not wait in [room], or null. */
    fun why(p: Player, room: Room): String? = Dungeon.canEnter(p)
        ?: if (Parties.group(p) != null) "Leave your party before you join a waiting room."
        else if (!room.may(Dungeoneering.member(p))) "You have not unlocked the ${room.group} floors."
        else null

    private fun leave(p: Player, room: Room) {
        room.waiting.remove(p)
        p.properties.teleportLocation = room.outside
    }

    /** Once a tick: drops those gone from a room, and teams up each room's waiting players when it is time. */
    fun tick(now: Int = getWorldTicks()) {
        for (room in ROOMS) {
            // one just let through still stands at the barrier till the tick's movement: where they are going counts
            room.waiting.keys.removeAll { !it.isActive || !room.area.insideBorder(it.properties.teleportLocation ?: it.location) || Dungeon.of(it) != null }
            if (now % TEAM_TICKS != 0) continue
            team(room, now)
        }
    }

    /** Teams up [room]'s waiting players: parties of up to five, each led by its longest-waiting person. */
    fun team(room: Room, now: Int = getWorldTicks()): List<Dungeon> {
        val started = ArrayList<Dungeon>()
        val queue = room.waiting.entries.sortedBy { it.value }.map { it.key }.toMutableList()
        while (queue.isNotEmpty()) {
            val lead = queue.firstOrNull { !it.isArtificial } ?: break // bots alone are teamed with a person, never among themselves
            val alone = queue.size == 1
            if (alone && now - room.waiting.getValue(lead) < SOLO_TICKS) break
            val party = (listOf(lead) + queue.filter { it !== lead }).take(Floors.MAX_PARTY)
            queue.removeAll(party)
            start(room, party)?.let { started += it }
        }
        return started
    }

    /** [party] (its leader first) into the deepest of [room]'s floors all of them have open; null if it cannot go. */
    fun start(room: Room, party: List<Player>): Dungeon? {
        val members = DungeonParty(Dungeoneering.member(party.first())).apply { party.drop(1).forEach { join(Dungeoneering.member(it)) } }
        val floor = minOf(members.deepest, room.floors.last)
        if (floor < room.floors.first) return null
        val complexity = if (room.group == "frozen") 6 else members.complexity
        val size = Floors.sizes(party.size).last()
        val a = Activities.get(Parties.ACTIVITY) ?: return null
        val g = GroupFinder.create(party.first(), a, size = Floors.MAX_PARTY, kinds = GroupFinder.Kind.PEOPLE.bit or GroupFinder.Kind.BOT.bit, first = -1) ?: return null
        party.drop(1).forEach { GroupFinder.join(it, g) }
        party.forEach { room.waiting.remove(it) }
        return Dungeoneering.start(party, DungeonSettings(floor, complexity, size, party.size))
    }

    /** Who is waiting in [room] now. */
    fun waiting(room: Room): List<Player> = room.waiting.keys.toList()

    /** Tests: every room empty. */
    fun clear() { ROOMS.forEach { it.waiting.clear() } }

    /** Every waiting player's room, for a bot choosing one. */
    fun people(): Map<Room, Int> = ROOMS.associateWith { r -> r.waiting.keys.count { !it.isArtificial } }
}

/** The world's tick teams up the waiting rooms. */
class WaitingRoomsTicker : core.api.TickListener { override fun tick() { if (Dg.locs.isNotEmpty()) WaitingRooms.tick() } }
