package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.api.LoginListener
import core.api.TickListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.repository.Repository
import platform.bots.minigames.barbassault.BarbAssaultBots

/**
 * A team forming in a wave room: its leader (who holds the recruitment scroll), each member's role, and the
 * countdown to the next wave once a wave is won ([BALobby.NEXT_WAVE], cancelled by walking out of the room).
 */
class BATeam(var leader: Player, var wave: Int) {
    val roles = LinkedHashMap<Player, Role?>()
    var countdown = -1
    /** The place now on offer: one recruit at a time, as the leader's screen (492) shows one. */
    var offer: BAOffer? = null
    fun humans() = roles.keys.filter { !it.isArtificial }
    /** Five places for four roles: any one role may be held twice (OSRS wiki), the others once. */
    fun taken(role: Role, except: Player? = null): Boolean {
        val held = roles.entries.filter { it.key !== except }.mapNotNull { it.value }.groupingBy { it }.eachCount()
        return (held[role] ?: 0) >= if (held.any { it.key != role && it.value > 1 }) 1 else 2
    }
}

/** A place offered to [target]: the [role] they picked so far, and whether they have [answered] and wait for the leader. */
class BAOffer(val target: Player) {
    var role: Role? = null
    var answered = false
}

/**
 * The lobby under the outpost: ten wave rooms, each with a scroll table and a ladder down. Teams form by scroll (OSRS
 * wiki, "Forming a team"): the recruit picks a role, the leader sees their level in it and accepts or declines. The
 * team is the leader's: out of the room they lose the scroll and the team breaks up. The arrow room makes a team by
 * itself ([quickStart]). A player alone may simply climb down and pick a role; every role nobody holds is filled by a
 * bot (playable solo; people always get the seat, rule M4). After a won wave the team waits in the next wave's room for
 * half a minute and goes down together.
 */
object BALobby {
    val teams = ArrayList<BATeam>()
    /** 30 seconds: what the wait was from 2 October 2007 on (RuneScape wiki, Barbarian Assault's update history). */
    const val NEXT_WAVE = 50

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
            val bot = volunteer(t, role) ?: run { sendMessage(p, "Your team has no place left for another ${role.title.lowercase()}."); return }
            removeMember(t, bot)
        }
        t.roles[p] = role
        sendMessage(p, "You write your role on the scroll: ${role.title}.")
        refresh(t)
    }

    /** A waiting volunteer yields only when the person commits to that role. */
    private fun volunteer(t: BATeam, role: Role): Player? =
        t.roles.entries.firstOrNull { (m, r) -> r == role && m.isArtificial && BASessions.of(m) == null }?.key

    /** Whether [p] takes recruitment offers: Accept Aid is on. An ironman, who can't turn it on, may be asked too (OSRS, 13 November 2014). */
    private fun takesOffers(p: Player) = p.isArtificial || p.settings.isAcceptAid || p.ironmanManager.isIronman

    /** Why [target] can't be in [t], or null: they are in its room, free, and have reached its wave. */
    private fun unfit(t: BATeam, target: Player): String? = when {
        !target.isActive || BASessions.of(target) != null || BarbAssault.roomAt(target.location) != t.wave -> "${target.username} isn't in this wave room."
        teamOf(target) != null -> "${target.username} is already in a team."
        BarbAssault.wave(target) < t.wave -> "${target.username} hasn't reached wave ${t.wave} yet."
        else -> null
    }

    /**
     * The leader uses the scroll on [target]. One of the team: the leader's screen (492) opens, to remove them. Anyone else
     * is offered a place: they pick a role on theirs (493), which the leader then accepts or declines on 492.
     */
    fun recruit(leader: Player, target: Player) {
        val t = teamOf(leader)?.takeIf { it.leader === leader } ?: run { sendMessage(leader, "Take a scroll from the table first."); return }
        if (target === leader) return
        if (target in t.roles) { withdraw(t); BAInterfaces.leaderScreen(leader, t); return }
        unfit(t, target)?.let { sendMessage(leader, it); return }
        if (t.roles.size >= 5 && (target.isArtificial || t.roles.keys.none { it.isArtificial })) { sendMessage(leader, "Your team is full."); return }
        if (teams.any { it !== t && it.offer?.target === target }) { sendMessage(leader, "${target.username} is busy at the moment."); return }
        if (!takesOffers(target)) {
            sendMessage(leader, "${target.username} isn't accepting aid at the moment.")
            sendMessage(target, "${leader.username} wants you in their team. Turn Accept Aid on to be recruited.")
            return
        }
        withdraw(t)
        val offer = BAOffer(target)
        t.offer = offer
        if (target.isArtificial) {
            // a barbarian volunteers for the first role nobody has yet
            offer.role = Role.values().firstOrNull { it !in t.roles.values } ?: Role.values().first { !t.taken(it) }
            offer.answered = true
        } else {
            if (target.interfaceManager.opened != null) { t.offer = null; sendMessage(leader, "${target.username} is busy at the moment."); return }
            BAInterfaces.recruitScreen(target, t)
            sendMessage(leader, "You offer ${target.username} a place in your team.")
        }
        BAInterfaces.leaderScreen(leader, t)
    }

    private fun offerTo(p: Player): BATeam? = teams.firstOrNull { it.offer?.target === p }

    /** The recruit picks a role on their screen: the leader sees it, and their level in it. */
    fun pick(p: Player, role: Role) {
        val t = offerTo(p) ?: return
        val offer = t.offer!!
        if (offer.answered) return
        offer.role = role
        BAInterfaces.recruitScreen(p, t)
        BAInterfaces.leaderScreen(t.leader, t)
    }

    /** The recruit's Accept or Decline: accepted, it is the leader's turn. */
    fun answer(p: Player, accept: Boolean) {
        val t = offerTo(p) ?: return
        val offer = t.offer!!
        if (!accept) { sendMessage(t.leader, "${p.username} declined your offer."); withdraw(t); return }
        if (offer.role == null) { sendMessage(p, "Please select a role!"); return }
        offer.answered = true
        BAInterfaces.recruitScreen(p, t)
        BAInterfaces.leaderScreen(t.leader, t)
    }

    /** The leader's Accept or Decline of the recruit on their screen. */
    fun decide(leader: Player, accept: Boolean) {
        val t = teamOf(leader)?.takeIf { it.leader === leader } ?: return
        val offer = t.offer ?: run { closeInterface(leader); return }
        val p = offer.target
        if (!accept) {
            if (!p.isArtificial) sendMessage(p, "${leader.username} declined your request to join.")
            withdraw(t)
            return
        }
        val role = offer.role
        if (!offer.answered || role == null) { sendMessage(leader, "${p.username} hasn't chosen a role yet."); return }
        // the team may have changed, or the recruit gone, since the offer
        unfit(t, p)?.let { sendMessage(leader, it); withdraw(t); return }
        if (p.isArtificial && BarbAssaultBots.taken(p)) { sendMessage(leader, "${p.username} has joined another team."); withdraw(t); return }
        // a person takes a volunteer's place: the one in their role, else, for a role that may be held twice, one the team can spare
        val spare = if (p.isArtificial) null else volunteer(t, role)
            ?: t.roles.entries.firstOrNull { (m, r) -> t.roles.size >= 5 && m.isArtificial && r != null && t.roles.values.count { it == r } > 1 && !t.taken(role, m) }?.key
        if (spare != null) removeMember(t, spare)
        else if (t.taken(role) || t.roles.size >= 5) { sendMessage(leader, "Your team has no place left for another ${role.title.lowercase()}."); return }
        t.roles[p] = role
        withdraw(t)
        if (!p.isArtificial) sendMessage(p, "You join ${leader.username}'s team as the ${role.title.lowercase()}.")
        sendMessage(leader, "${p.username} joins your team as the ${role.title.lowercase()}.")
        refresh(t)
    }

    /** Ends the offer on the table, its two screens shut. */
    private fun withdraw(t: BATeam) {
        val offer = t.offer ?: return
        t.offer = null
        if (BAInterfaces.isOpen(offer.target, BAInterfaces.RECRUIT)) closeInterface(offer.target)
        if (BAInterfaces.isOpen(t.leader, BAInterfaces.LEADER)) closeInterface(t.leader)
    }

    /** An offer lasts while both have their screens open and the recruit is still there for the team. */
    private fun checkOffer(t: BATeam) {
        val offer = t.offer ?: return
        val p = offer.target
        if (BAInterfaces.isOpen(t.leader, BAInterfaces.LEADER) && unfit(t, p) == null && (p.isArtificial || BAInterfaces.isOpen(p, BAInterfaces.RECRUIT))) return
        withdraw(t)
        if (!p.isArtificial) for (m in listOf(t.leader, p)) if (m.isActive) sendMessage(m, "The offer to join the team has lapsed.")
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

    /** Takes every recruitment scroll [p] carries. */
    fun takeScroll(p: Player) {
        val n = amountInInventory(p, BarbAssault.SCROLL)
        if (n > 0) removeItem(p, Item(BarbAssault.SCROLL, n))
    }

    /** The scroll's "Clear": everyone off it but its leader, who keeps it and their own role. One left over from a lost team is thrown away. */
    fun clearScroll(p: Player) {
        val t = teamOf(p)?.takeIf { it.leader === p } ?: run { takeScroll(p); sendMessage(p, "You throw the old scroll away."); return }
        val role = t.roles[p]
        withdraw(t)
        for (m in t.roles.keys.toList()) if (m !== p) { removeMember(t, m); if (!m.isArtificial) sendMessage(m, "Your team has been disbanded.") }
        t.roles[p] = role
        t.countdown = -1
        if (p.interfaceManager.overlay?.id == BAInterfaces.TIMER) BAInterfaces.roomCount(p, t.wave, open = true)
        refresh(t)
        sendMessage(p, "You clear the scroll. Your team is disbanded.")
    }

    fun disband(leader: Player) {
        val t = teamOf(leader) ?: return
        withdraw(t)
        teams.remove(t)
        takeScroll(leader)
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
            val room = BarbAssault.lobbyRoom(p.location)
            if (room > 0 && inRooms[p] != room) { inRooms[p] = room; BAInterfaces.roomCount(p, room, open = true) }
        }
        for ((p, room) in inRooms.toList()) {
            if (p.isActive && BASessions.of(p) == null && BarbAssault.lobbyRoom(p.location) == room) { BAInterfaces.roomCount(p, room, open = false); continue }
            inRooms.remove(p)
            if (!p.isActive) continue
            if (BASessions.of(p) == null) leftRoom(p, room)
        }
    }

    private fun leftRoom(p: Player, room: Int) {
        BAInterfaces.closeLobby(p)
        signedUp.remove(p)
        takeScroll(p)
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
        withdraw(t)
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
        for (p in all.keys) if (!p.isArtificial) { BAInterfaces.closeLobby(p); signedUp.remove(p); takeScroll(p) }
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
        for (h in humans) sendMessage(h, "The next wave starts in 30 seconds. Your leader can recruit players to replace volunteers. Leave the room to drop out.")
    }

    /** Whether [m] has left [t]'s room. One just sent there from the arena still stands there till the tick's movement: where they are going counts. */
    private fun away(t: BATeam, m: Player) = !m.isActive ||
        (!m.isArtificial && BarbAssault.roomAt(m.properties.teleportLocation ?: m.location) != t.wave && BASessions.of(m) == null)

    // ---- the arrow room ---------------------------------------------------------------------------------------------

    /** Who has signed up in the arrow room, first come first, and the role each wants (null: any). */
    val signedUp = LinkedHashMap<Player, Role?>()
    /** Ticks since someone last signed up. */
    private var quiet = 0
    /** How long the arrow room waits for more people before barbarians take the empty places: 9 seconds. */
    const val QUICK_WAIT = 15
    private const val ASKED = "ba:quick-asked"

    /** The arrow room asks each newcomer for a role; one who shut the question is asked again after a while. */
    private fun askRole(p: Player) {
        if (p in signedUp || teamOf(p) != null || p.interfaceManager.opened != null || p.interfaceManager.hasChatbox()) return
        val now = core.game.world.GameWorld.ticks
        if (now < getAttribute(p, ASKED, 0)) return
        setAttribute(p, ASKED, now + 15)
        sendDialogueOptions(p, "Which role will you play?", "Attacker", "Defender", "Collector", "Healer", "Any")
        addDialogueAction(p) { pl, button ->
            pl.dialogueInterpreter.close()
            if (button in 2..6) signUp(pl, Role.values().getOrNull(button - 2))
        }
    }

    fun signUp(p: Player, role: Role?) {
        if (BarbAssault.lobbyRoom(p.location) != BarbAssault.ARROW_ROOM || BASessions.of(p) != null || cantGo(p)) return
        signedUp[p] = role
        quiet = 0
        sendMessage(p, "You sign up as ${role?.let { if (it == Role.ATTACKER) "an attacker" else "a ${it.title.lowercase()}" } ?: "whatever is needed"}. A game starts shortly; barbarians take any empty places.")
    }

    /**
     * The arrow room's team: the first five who signed up and whose roles go together, on the highest wave all of them have
     * reached (Tip.It's guide). Five go at once; fewer once nobody else has signed up for [QUICK_WAIT].
     */
    private fun quickStart() {
        for (p in Repository.players) if (!p.isArtificial && p.isActive && BASessions.of(p) == null && BarbAssault.lobbyRoom(p.location) == BarbAssault.ARROW_ROOM) askRole(p)
        signedUp.keys.removeAll { !it.isActive || BASessions.of(it) != null || BarbAssault.lobbyRoom(it.location) != BarbAssault.ARROW_ROOM }
        if (signedUp.isEmpty()) { quiet = 0; return }
        quiet++
        if (platform.live.Update.draining()) return // no new wave while an update's countdown runs
        val t = BATeam(signedUp.keys.first(), 1)
        // one whose role would leave another without anybody waits for the next team
        for ((p, role) in signedUp) if (t.roles.size < 5 && (role == null || !t.taken(role))) t.roles[p] = role
        if (t.roles.size < 5 && quiet < QUICK_WAIT) return
        for ((p, role) in t.roles.toList()) if (role == null) t.roles[p] = Role.values().firstOrNull { it !in t.roles.values } ?: Role.values().first { !t.taken(it, p) }
        val people = LinkedHashMap<Player, Role>()
        for ((p, role) in t.roles) if (cantGo(p)) signedUp.remove(p) else people[p] = role!!
        if (people.size < t.roles.size) return
        start(people.keys.minOf { BarbAssault.wave(it) }, people, null)
    }

    /** Once a tick (BALobbyTicker): the countdowns, and members who wandered off; a leader who did ends the team. */
    fun tick() {
        quickStart()
        for (t in teams.toList()) {
            if (away(t, t.leader)) {
                if (t.leader.isActive) { BAInterfaces.closeLobby(t.leader); sendMessage(t.leader, "You leave the room, and your team is disbanded.") }
                disband(t.leader)
                continue
            }
            checkOffer(t)
            for (m in t.roles.keys.toList()) {
                if (away(t, m)) { removeMember(t, m); if (m.isActive) sendMessage(m, "You leave your team."); refresh(t) }
            }
            if (t.countdown < 0) continue
            t.countdown--
            if (t.countdown <= 0 && platform.live.Update.draining()) t.countdown = 50 // no new wave while an update's countdown runs
            if (t.countdown % 5 == 0) for (h in t.humans()) BAInterfaces.countdown(h, t.countdown)
            if (t.countdown <= 0) {
                val present = LinkedHashMap<Player, Role>()
                val lr = t.roles[t.leader]
                if (lr != null) present[t.leader] = lr
                for ((m, r) in t.roles) if (m !== t.leader && r != null) present[m] = r
                if (present.keys.any { !it.isArtificial && BarbAssault.forbidden(it) != null }) {
                    t.countdown = -1
                    for (h in t.humans()) {
                        val why = BarbAssault.forbidden(h)
                        sendMessage(h, why ?: "Someone in your team can't go down yet. Your leader can start the wave by the ladder.")
                        BAInterfaces.roomCount(h, t.wave, open = true)
                    }
                    continue
                }
                withdraw(t)
                teams.remove(t)
                start(t.wave, present, t)
            }
        }
    }
}

/** Drives [BALobby.tick] and [BALobby.rooms] from the world's tick; a scroll kept through a logout is gone at login, as its team is. */
class BALobbyTicker : TickListener, LoginListener {
    override fun tick() { BALobby.tick(); BALobby.rooms() }
    override fun login(player: Player) { if (BALobby.teamOf(player) == null) BALobby.takeScroll(player) }
}
