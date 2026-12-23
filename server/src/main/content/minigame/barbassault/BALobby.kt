package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.api.TickListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.repository.Repository
import platform.bots.minigames.barbassault.BarbAssaultBots

/**
 * A team forming in a wave room: its leader (who holds the recruitment scroll), each member's role, and the
 * countdown to the next wave once a wave is won (60 seconds, cancelled by walking out of the room).
 */
class BATeam(var leader: Player, var wave: Int) {
    val roles = LinkedHashMap<Player, Role?>()
    var countdown = -1
    fun humans() = roles.keys.filter { !it.isArtificial }
    /** A role is full once someone holds it; a team of five has two attackers. */
    fun taken(role: Role, except: Player? = null) = roles.count { it.value == role && it.key !== except } >= (if (role == Role.ATTACKER) 2 else 1)
}

/**
 * The lobby under the outpost: ten wave rooms, each with a scroll table and a ladder down. Teams form by scroll (OSRS
 * wiki, "Forming a team"); a player alone simply climbs down and picks a role; every role nobody holds is filled by
 * a bot (playable solo; people always get the seat, rule M4). After a won wave the team waits in the next wave's
 * room for a minute and goes down together.
 */
object BALobby {
    val teams = ArrayList<BATeam>()
    private const val INVITE = "ba:invite"
    /** 60 seconds of the 2009 game: 100 ticks. */
    const val NEXT_WAVE = 100

    fun teamOf(p: Player): BATeam? = teams.firstOrNull { p in it.roles }

    fun lead(p: Player, room: Int): BATeam {
        teamOf(p)?.let { if (it.leader === p) { it.wave = room; return it } else leaveTeam(p) }
        val t = BATeam(p, room)
        t.roles[p] = null
        teams.add(t)
        showTeam(p)
        return t
    }

    fun setLeaderRole(p: Player, role: Role) {
        val t = teamOf(p)?.takeIf { it.leader === p } ?: lead(p, BarbAssault.roomAt(p.location).coerceAtLeast(1))
        if (t.taken(role, p)) {
            val bot = volunteer(t, role) ?: run { sendMessage(p, "Someone in your team is already the ${role.title.lowercase()}."); return }
            removeMember(t, bot)
        }
        t.roles[p] = role
        sendMessage(p, "You write your role on the scroll: ${role.title}.")
        refresh(t)
    }

    /** A waiting volunteer yields only when the person commits to that role. */
    private fun volunteer(t: BATeam, role: Role): Player? =
        t.roles.entries.firstOrNull { (m, r) -> r == role && m.isArtificial && BASessions.of(m) == null }?.key

    /** The leader uses the scroll on [target]: they are offered a place (interface 493), the leader sees the team (492). */
    fun recruit(leader: Player, target: Player) {
        val t = teamOf(leader)?.takeIf { it.leader === leader } ?: run { sendMessage(leader, "Take a scroll from the table first."); return }
        if (target === leader) return
        if (BarbAssault.roomAt(target.location) != t.wave) { sendMessage(leader, "${target.username} isn't in this wave room."); return }
        if (teamOf(target) != null) { sendMessage(leader, "${target.username} is already in a team."); return }
        if (t.roles.size >= 5 && (target.isArtificial || Role.values().none { volunteer(t, it) != null })) {
            sendMessage(leader, "Your team is full.")
            return
        }
        if (BarbAssault.wave(target) < t.wave) { sendMessage(leader, "${target.username} hasn't reached wave ${t.wave} yet."); return }
        if (target.isArtificial) {
            // a barbarian volunteer: takes the first role the team lacks
            val role = Role.values().firstOrNull { !t.taken(it) } ?: run { sendMessage(leader, "Every role is taken."); return }
            t.roles[target] = role
            refresh(t)
            return
        }
        setAttribute(target, INVITE, t)
        BAInterfaces.recruitScreen(target, t)
        BAInterfaces.leaderScreen(leader, t)
        sendMessage(leader, "You offer ${target.username} a place in your team.")
    }

    /** The recruit's answer from interface 493. */
    fun answer(p: Player, role: Role?) {
        val t = getAttribute<BATeam?>(p, INVITE, null) ?: return
        removeAttribute(p, INVITE)
        closeInterface(p)
        if (role == null || t !in teams) { sendMessage(t.leader, "${p.username} declined your offer."); return }
        // The team may have changed, started the wave or lost this player since the invitation.
        if (!p.isActive || BASessions.of(p) != null || teamOf(p) != null ||
            BarbAssault.roomAt(p.location) != t.wave || BarbAssault.wave(p) < t.wave) {
            sendMessage(p, "You must be free in the team's wave room to join.")
            return
        }
        if (t.taken(role) || t.roles.size >= 5) {
            val bot = volunteer(t, role) ?: run { sendMessage(p, "That place is already taken."); return }
            removeMember(t, bot)
        }
        t.roles[p] = role
        sendMessage(t.leader, "${p.username} joins your team as the ${role.title.lowercase()}.")
        refresh(t)
    }

    fun kick(leader: Player, index: Int) {
        val t = teamOf(leader)?.takeIf { it.leader === leader } ?: return
        val p = t.roles.keys.filter { it !== leader }.getOrNull(index) ?: return
        removeMember(t, p)
        sendMessage(p, "You have been removed from the team.")
        refresh(t)
    }

    fun leaveTeam(p: Player) {
        val t = teamOf(p) ?: return
        if (t.leader === p) disband(p) else { removeMember(t, p); refresh(t) }
    }

    private fun removeMember(t: BATeam, p: Player) {
        t.roles.remove(p)
        if (p.isArtificial) BarbAssaultBots.release(p) else BAInterfaces.closeLobby(p)
    }

    fun disband(leader: Player) {
        val t = teamOf(leader) ?: return
        teams.remove(t)
        removeItem(leader, Item(BarbAssault.SCROLL))
        for (m in t.roles.keys) if (m.isArtificial) BarbAssaultBots.release(m) else { BAInterfaces.closeLobby(m); if (m !== leader) sendMessage(m, "Your team has been disbanded.") }
    }

    /** The people in a wave room, by room: what their room-count overlay shows, kept as people come and go. */
    val inRooms = HashMap<Player, Int>()

    /**
     * Once a tick: a person who stepped into a wave room gets its count (489), refreshed as the room fills; one out of it
     * by any way (the door, a teleport, a logout, the ladder down) has the room's overlays shut and leaves their team.
     */
    fun rooms() {
        for (p in Repository.players) {
            if (p.isArtificial || !p.isActive || BASessions.of(p) != null) continue
            BAInterfaces.tutorOver(p)
            val room = BarbAssault.roomAt(p.location)
            if (room > 0 && inRooms[p] != room) { inRooms[p] = room; BAInterfaces.roomCount(p, room, open = true) }
        }
        for ((p, room) in inRooms.toList()) {
            if (p.isActive && BASessions.of(p) == null && BarbAssault.roomAt(p.location) == room) { BAInterfaces.roomCount(p, room, open = false); continue }
            inRooms.remove(p)
            if (!p.isActive) continue
            if (BASessions.of(p) == null) leftRoom(p, room)
        }
    }

    private fun leftRoom(p: Player, room: Int) {
        BAInterfaces.closeLobby(p)
        if (teamOf(p)?.wave == room) { sendMessage(p, "You leave your team."); leaveTeam(p) }
    }

    fun showTeam(p: Player) {
        val t = teamOf(p) ?: run { sendMessage(p, "You aren't in a team."); return }
        BAInterfaces.teamOverlay(p, t)
    }

    private fun refresh(t: BATeam) { for (m in t.humans()) BAInterfaces.teamOverlay(m, t) }

    /** The wave room's ladder: the leader takes the team down; someone alone picks a role and goes with bots. */
    fun climbDown(p: Player, room: Int) {
        if (room == 0 || BASessions.of(p) != null) return
        val t = teamOf(p)
        if (t != null && t.leader !== p) { sendMessage(p, "Only your team's leader can start the wave."); return }
        if (t == null) {
            if (cantGo(p)) return
            sendDialogueOptions(p, "Which role will you play?", "Attacker", "Defender", "Collector", "Healer")
            addDialogueAction(p) { pl, button ->
                pl.dialogueInterpreter.close()
                val role = Role.values().getOrNull(button - 2) ?: return@addDialogueAction
                start(room, linkedMapOf(pl to role), null)
            }
            return
        }
        val leaderRole = t.roles[p] ?: run { sendMessage(p, "Write your own role on the scroll first (right-click it)."); return }
        val present = LinkedHashMap<Player, Role>()
        present[p] = leaderRole
        for ((m, r) in t.roles) if (m !== p && r != null && (m.isArtificial || BarbAssault.roomAt(m.location) == room)) present[m] = r
        for (m in present.keys) if (!m.isArtificial && cantGo(m)) { if (m !== p) sendMessage(p, "${m.username} isn't ready to go down."); return }
        teams.remove(t)
        start(room, present, t)
    }

    private fun cantGo(p: Player): Boolean {
        val why = BarbAssault.forbidden(p) ?: return false
        sendNPCDialogue(p, BarbAssault.CAIN, "Wait a minute! I'm not giving a tutorial to someone carrying that stuff. Use that bank chest over there first!")
        sendMessage(p, why)
        return true
    }

    /** Fills every empty role with a bot, the Group Finder group's own first, and the fifth place with a second attacker; starts the wave. */
    fun start(wave: Int, people: LinkedHashMap<Player, Role>, team: BATeam?) {
        val all = LinkedHashMap(people)
        val grouped = BarbAssaultBots.groupBots(people.keys)
        for (role in Role.values()) {
            if (role in all.values) continue
            val bot = grouped[role]?.firstOrNull { it !in all && BASessions.of(it) == null && teamOf(it) == null }?.also { BarbAssaultBots.draft(it, role) }
                ?: BarbAssaultBots.draft(role, BarbAssault.roomSpot(wave)) ?: continue
            all[bot] = role
        }
        if (all.size < 5 && all.values.count { it == Role.ATTACKER } < 2) BarbAssaultBots.draft(Role.ATTACKER, BarbAssault.roomSpot(wave))?.let { all[it] = Role.ATTACKER }
        BarbAssaultBots.fit(all, wave)
        for (p in all.keys) if (!p.isArtificial) { BAInterfaces.closeLobby(p); removeItem(p, Item(BarbAssault.SCROLL)) }
        BASessions.start(wave, all)
    }

    /** A wave has ended: the winners wait in the next wave's room, everyone else returns to the lobby. */
    fun afterWave(team: Map<Player, Role>, next: Int) {
        val humans = team.keys.filter { !it.isArtificial && it.isActive }
        if (next == 0 || humans.isEmpty()) {
            for (p in team.keys) if (p.isArtificial) BarbAssaultBots.release(p) else if (p.isActive) teleport(p, BarbAssault.LOBBY)
            return
        }
        val t = BATeam(humans.first(), next)
        // west and north of the ladder: its own tile is by the east wall, and past that is the next room
        for ((p, r) in team) if (p.isActive) { t.roles[p] = r; teleport(p, BarbAssault.roomSpot(next).transform(-(0..3).random(), (1..3).random(), 0)) }
        t.countdown = NEXT_WAVE
        teams.add(t)
        addItem(t.leader, BarbAssault.SCROLL)
        refresh(t)
        for (h in humans) sendMessage(h, "The next wave starts in 60 seconds. Your leader can recruit players to replace volunteers. Leave the room to drop out.")
    }

    /** Once a tick (BALobbyTicker): the countdowns, and members who wandered off. */
    fun tick() {
        for (t in teams.toList()) {
            for (m in t.roles.keys.toList()) {
                // one just sent to the room from the arena still stands there till the tick's movement: where they are going counts
                if (!m.isActive || (!m.isArtificial && BarbAssault.roomAt(m.properties.teleportLocation ?: m.location) != t.wave && BASessions.of(m) == null)) removeMember(t, m)
            }
            if (t.humans().isEmpty()) { teams.remove(t); for (m in t.roles.keys) BarbAssaultBots.release(m); continue }
            if (t.leader !in t.roles) t.leader = t.humans().first()
            if (t.countdown < 0) continue
            t.countdown--
            if (t.countdown <= 0 && platform.live.Update.draining()) t.countdown = 50 // no new wave while an update's countdown runs
            if (t.countdown % 5 == 0) for (h in t.humans()) BAInterfaces.countdown(h, t.countdown)
            if (t.countdown <= 0) {
                val present = LinkedHashMap<Player, Role>()
                val lr = t.roles[t.leader]
                if (lr != null) present[t.leader] = lr
                for ((m, r) in t.roles) if (m !== t.leader && r != null) present[m] = r
                if (present.keys.any { !it.isArtificial && BarbAssault.forbidden(it) != null }) { t.countdown = -1; continue }
                teams.remove(t)
                start(t.wave, present, t)
            }
        }
    }
}

/** Drives [BALobby.tick] and [BALobby.rooms] from the world's tick. */
class BALobbyTicker : TickListener {
    override fun tick() { BALobby.tick(); BALobby.rooms() }
}
