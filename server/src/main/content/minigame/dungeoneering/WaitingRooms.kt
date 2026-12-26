package content.minigame.dungeoneering

import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import content.system.groupfinder.Match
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
 * Ours: a room's team fills while its people wait in it, up to five, people first: the longest-waiting person's party, then
 * everyone else who waits, and from [PEOPLE_TICKS] on bots for the empty places (DaemonheimBots sends them in). A full team
 * goes at once, two or more after [TEAM_TICKS], a person alone after [SOLO_TICKS]. A party formed outside stays together: it
 * waits for its own to come in, as long as someone alone would, and goes at its leader's floor and complexity where the
 * room and all in the team have them. Otherwise the floor is the deepest of the room's floors every member has open, at the
 * highest complexity all have (Frozen's room plays complexity 6); the size is the largest the party's count allows, made
 * for its full count.
 */
object WaitingRooms {
    /** A waiting room: its barriers' group name, the floors it teams up for, the room's tiles, and what it [takes] of who [may] pass. */
    class Room(val group: String, val floors: IntRange, val area: ZoneBorders, val inside: Location, val outside: Location, val takes: String, val may: (Member) -> Boolean) {
        /** Players waiting here, by the tick each came in. */
        val waiting = LinkedHashMap<Player, Int>()
    }

    /**
     * 601's map: the barriers in clockwise order from the south-west, Frozen's facing south, Abandoned 1's west, the rest
     * north, each before a closed room; the two east of Abandoned 2's have no barrier in 601's map (Occult's and Warped's
     * came later) and stand empty.
     */
    val ROOMS: List<Room> = listOf(
        Room("frozen", 1..11, ZoneBorders(3438, 3726, 3443, 3731), Location(3441, 3728, 0), Location(3444, 3733, 0), "complexity 6") { it.progress.complexity >= 6 },
        Room("abandoned 1", 12..17, ZoneBorders(3433, 3732, 3440, 3738), Location(3437, 3735, 0), Location(3443, 3734, 0), "floor 12") { it.open > 11 },
        Room("furnished", 18..29, ZoneBorders(3438, 3739, 3443, 3744), Location(3440, 3742, 0), Location(3443, 3737, 0), "floor 18") { it.open > 17 },
        Room("free-for-all", 1..Floors.LAST, ZoneBorders(3444, 3739, 3455, 3748), Location(3449, 3744, 0), Location(3449, 3737, 0), "") { true },
        Room("abandoned 2", 30..35, ZoneBorders(3456, 3739, 3461, 3744), Location(3458, 3742, 0), Location(3456, 3737, 0), "floor 30") { it.open > 29 },
    )

    /** The empty places are people's alone this long; bots take them after. */
    const val PEOPLE_TICKS = 8
    const val TEAM_TICKS = 50
    const val SOLO_TICKS = 100

    fun of(group: String): Room? = ROOMS.firstOrNull { it.group == group }
    fun roomAt(l: Location): Room? = ROOMS.firstOrNull { it.area.insideBorder(l) }

    /** [p] uses the barrier of [group]: out of its room, or in if they may; false when they may not, and why is said. */
    fun pass(p: Player, group: String): Boolean {
        val room = of(group) ?: return false
        if (room.area.insideBorder(p.location)) { leave(p, room); return true }
        why(p, room)?.let { sendMessage(p, it); return false }
        room.waiting.keys.forEach { sendMessage(it, "${p.username} joins you in the waiting room.") }
        room.waiting[p] = getWorldTicks()
        p.properties.teleportLocation = room.inside
        sendMessage(p, "Your team for the ${room.group} floors fills while you wait here.")
        return true
    }

    /** Why [p] may not wait in [room], or null. */
    fun why(p: Player, room: Room): String? = Dungeon.canEnter(p) ?: when {
        !room.may(Dungeoneering.member(p)) -> "This room takes those who have unlocked ${room.takes}. The free-for-all room in the middle takes everyone."
        GroupFinder.groupOf(p) != null && Parties.group(p) == null -> "Leave your Group Finder group before you join a waiting room."
        Match.searching(p) -> "You are looking for a duel: leave that before you join a waiting room."
        else -> null
    }

    private fun leave(p: Player, room: Room) {
        room.waiting.remove(p)
        p.properties.teleportLocation = room.outside
    }

    /** Once a tick: drops those gone from a room, and sends down each team that is ready. */
    fun tick(now: Int = getWorldTicks()) {
        for (room in ROOMS) {
            // one just let through still stands at the barrier till the tick's movement: where they are going counts
            room.waiting.keys.removeAll { !it.isActive || !room.area.insideBorder(it.properties.teleportLocation ?: it.location) || Dungeon.of(it) != null }
            team(room, now)
        }
    }

    /** Who goes down together, from when the first of them came in ([since]), and the [places] their team has. */
    private class Team(val members: List<Player>, val since: Int, val places: Int) {
        val people get() = members.filter { !it.isArtificial }
    }

    /** The people waiting in [room] as they came, a party's own together; without those whose party is still coming in. */
    private fun parties(room: Room, now: Int): List<Team> = room.waiting.entries.sortedBy { it.value }.groupBy { Parties.group(it.key) ?: it.key }
        .map { (g, all) ->
            val here = all.map { it.key }
            val leader = (g as? GroupFinder.Group)?.leader
            Team(here.sortedBy { if (it.isArtificial) 2 else if (it.name == leader) 0 else 1 }, all.first().value, (g as? GroupFinder.Group)?.size?.coerceAtMost(Floors.MAX_PARTY) ?: Floors.MAX_PARTY)
        }.filter { t ->
            t.people.isNotEmpty() && (now - t.since >= SOLO_TICKS || Parties.group(t.members[0])?.let { Parties.members(it) }.orEmpty().all { it in t.members })
        }

    /** [first] with everyone else its places hold: the other parties of [all], then, once people have had their time, the bots who fit. */
    private fun filled(room: Room, first: Team, all: List<Team>, now: Int): Team {
        val team = first.members.toMutableList()
        val g = Parties.group(first.members[0])
        fun meets(p: Player) = g == null || GroupFinder.lacks(p, g).isEmpty() // the needs a leader set in the Group Finder
        for (t in all) if (t !== first && team.size + t.members.size <= first.places && t.members.all(::meets)) team += t.members
        if (now - first.since >= PEOPLE_TICKS) for (b in room.waiting.keys) if (team.size < first.places && b.isArtificial && Parties.group(b) == null && meets(b) && fits(b, team, room)) team += b
        return Team(team, first.since, first.places)
    }

    /** Whether bot [b] suits [team] in [room]: it may go in, and [suits] them on its floors. */
    fun fits(b: Player, team: List<Player>, room: Room): Boolean = team.all { it.isArtificial } || room.may(Dungeoneering.member(b)) && suits(b, team, room.floors.last)

    /** Whether bot [b] suits [team] on floors down to [last]: it keeps them from no floor or complexity, and is not so far above them that the floor's monsters, as strong as the party's best fighter, are too much for them. */
    fun suits(b: Player, team: List<Player>, last: Int = Floors.LAST): Boolean {
        val people = team.filter { !it.isArtificial }.ifEmpty { return true }
        val theirs = Parties.of(people); val its = Dungeoneering.member(b)
        return its.open >= minOf(theirs.deepest, last) && its.progress.complexity >= theirs.complexity &&
            people.all { b.properties.currentCombatLevel <= it.properties.currentCombatLevel + 25 }
    }

    /** The team in [room] bots may fill now and how many places it has left; null while there is none. */
    fun wanting(room: Room, now: Int = getWorldTicks()): Pair<List<Player>, Int>? {
        val all = parties(room, now)
        val first = all.firstOrNull { now - it.since >= PEOPLE_TICKS } ?: return null
        val t = filled(room, first, all, now)
        return (t.members to t.places - t.members.size).takeIf { it.second > 0 }
    }

    /** Sends down [room]'s teams that are ready: full, or as many as came in the time they waited. */
    fun team(room: Room, now: Int = getWorldTicks()): List<Dungeon> {
        val started = ArrayList<Dungeon>()
        while (true) {
            val all = parties(room, now)
            val go = all.map { filled(room, it, all, now) }.firstOrNull { t ->
                val waited = now - t.since
                t.members.size >= t.places || t.members.size > 1 && waited >= TEAM_TICKS || waited >= SOLO_TICKS
            } ?: break
            started += start(room, go.members) ?: break
        }
        return started
    }

    /** [party] (its leader first) down to [room]'s floor for it, in the leader's own party or a new one; null if it cannot go. */
    fun start(room: Room, party: List<Player>): Dungeon? {
        // one who may not go down after all is put out rather than holding up the rest
        val barred = party.filter { p -> Dungeon.canEnter(p)?.also { sendMessage(p, it) } != null }
        if (barred.isNotEmpty()) { barred.forEach { leave(it, room) }; return null }
        val lead = party.first()
        val all = Parties.of(party)
        val deepest = minOf(all.deepest, room.floors.last)
        if (deepest < room.floors.first) return null
        val a = Activities.get(Parties.ACTIVITY) ?: return null
        val picked = Parties.picked(lead)
        val g = Parties.group(lead)?.also { if (Parties.members(it).none { m -> Dungeon.of(m) != null }) it.state = GroupFinder.FORMING }
            ?: GroupFinder.create(lead, a, size = Floors.MAX_PARTY, kinds = GroupFinder.Kind.PEOPLE.bit or GroupFinder.Kind.BOT.bit, first = -1) ?: return null
        for (p in party) if (Parties.group(p) !== g) {
            if (Parties.group(p) != null) Parties.leave(p)
            g.asked += p.name // let in whatever kinds the leader's group takes
            GroupFinder.join(p, g)
        }
        party.forEach { room.waiting.remove(it) }
        val floor = picked?.first?.takeIf { it in room.floors.first..deepest } ?: deepest
        val complexity = if (room.group == "frozen") 6 else picked?.second?.takeIf { it <= all.complexity } ?: all.complexity
        if (picked != null && picked != floor to complexity) sendMessage(lead, "Your team goes to floor $floor at complexity $complexity: " +
            (all.floorShut(picked.first, lead.username) ?: all.complexityShut(picked.second, lead.username) ?: "this room is for the ${room.group} floors."))
        return Dungeoneering.start(party, DungeonSettings(floor, complexity, Floors.sizes(party.size).last(), party.size, guide = Parties.guide(lead)))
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
