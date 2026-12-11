package content.minigame.fistofguthix

import content.minigame.fistofguthix.FistOfGuthix as Fog
import core.ServerStore
import core.ServerStore.Companion.getInt
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction

/**
 * The cave: the stairs up to the Wilderness, the lobby (Reggie, the banker, the druids, the scoreboards and Fiara) and
 * the waiting room beyond the passage by Fiara. Fiara must have explained the game once; then the passage hands out the
 * supplies and the waiting room pairs whoever waits by combat level ([pairs]).
 */
object FogLobby : MapArea, TickListener, LogoutListener, InteractionListener {
    /** players in the waiting room, in the order they arrived */
    val waiting = LinkedHashSet<Player>()
    /** when each waiting player came in */
    private val since = HashMap<Player, Int>()
    val matches = ArrayList<FogMatch>()
    /** called each tick while exactly one person waits alone (world.minigames_solo): the bots bring them an opponent */
    var lonePlayer: ((Player) -> Unit)? = null
    private var arenaConfigured = false

    const val MAX_PLAYERS = 250
    /** seconds between waves of games */
    const val WAVE_SECONDS = 20
    private var nextWave = 0

    override fun defineAreaBorders() = arrayOf(Fog.LOBBY)

    override fun areaEnter(entity: Entity) {
        val p = entity as? Player ?: return
        openOverlay(p, Fog.LOBBY_OVERLAY)
        lobbyOverlay(p, null)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val p = entity as? Player ?: return
        if (!Fog.WAITING_ROOM.insideBorder(p.location)) closeOverlay(p)
    }

    /** The lobby's overlay: the rating on the left, a line on the right, the banned-item banner when there is one. */
    fun lobbyOverlay(p: Player, text: String?, banned: String? = null) {
        setInterfaceText(p, "Rating: ${Fog.rating(p)}", Fog.LOBBY_OVERLAY, Fog.LOBBY_RATING)
        setComponentVisibility(p, Fog.LOBBY_OVERLAY, Fog.LOBBY_TEXT_PANEL, text == null)
        if (text != null) setInterfaceText(p, text, Fog.LOBBY_OVERLAY, Fog.LOBBY_TEXT)
        setComponentVisibility(p, Fog.LOBBY_OVERLAY, Fog.LOBBY_BANNED_PANEL, banned == null)
        if (banned != null) setInterfaceText(p, "The following item is not allowed in the arena: $banned", Fog.LOBBY_OVERLAY, Fog.LOBBY_BANNED)
    }

    override fun defineListeners() {
        if (!arenaConfigured) { ZoneBuilder.configure(FogMatch.Arena); arenaConfigured = true }
        on(Fog.CAVE_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            if (!Fog.enabled()) { sendMessage(player, "The druids aren't letting anyone into the cave on this world yet."); return@on true }
            teleport(player, Fog.LOBBY_ARRIVAL)
            return@on true
        }
        on(Fog.STAIRS, IntType.SCENERY, "exit") { player, _ ->
            teleport(player, Fog.SURFACE)
            return@on true
        }
        on(Fog.PASSAGEWAY, IntType.SCENERY, "go-through") { player, node ->
            if (node.location == Fog.LOBBY_PASSAGE || Fog.LOBBY.insideBorder(player.location)) enterWaitingRoom(player)
            else leaveWaitingRoom(player)
            return@on true
        }
        on(Fog.FIARA, IntType.NPC, "talk-to") { player, node -> openDialogue(player, FiaraDialogue(), node as NPC); true }
        on(Fog.GETORIX, IntType.NPC, "talk-to") { player, node -> openDialogue(player, FogDruidDialogue("This cave was sealed since the god wars. Fiara has guarded the Fist all that time; we druids only gather what she allows."), node as NPC); true }
        on(Fog.PONTIMER, IntType.NPC, "talk-to") { player, node -> openDialogue(player, FogDruidDialogue("The stones of power store the Fist's energy. Every charge you bring back serves Guthix's balance."), node as NPC); true }
        on(Fog.ALRAN, IntType.NPC, "talk-to") { player, node -> openDialogue(player, FogDruidDialogue("The hunted grows weaker the closer they stand to the Fist. Balance, always balance."), node as NPC); true }
        on(Fog.SCOREBOARD, IntType.SCENERY, "look-at") { player, _ -> FogHiscores.show(player); true }
    }

    /** M4: the cave's limit counts only people against a person: the bots waiting or playing (FistOfGuthixBots keeps 100 here) never keep one out. */
    fun full(p: Player, limit: Int = MAX_PLAYERS): Boolean {
        val inside = waiting + matches.flatMap { listOf(it.first, it.second) }
        return (if (p.isArtificial) inside.size else inside.count { !it.isArtificial }) >= limit
    }

    /** Through the passage by Fiara: the checks, the supplies, then the waiting room. */
    fun enterWaitingRoom(p: Player): Boolean {
        if (platform.live.Update.refuse(p, "Fist of Guthix matches")) return false
        if (!Fog.enabled()) { sendMessage(p, "Fist of Guthix is not open on this world yet."); return false }
        if (!getAttribute(p, Fog.MET_FIARA, false)) {
            sendNPCDialogue(p, Fog.FIARA, "Not so fast, human. Speak to me before you go through.")
            return false
        }
        val bad = Fog.banned(p)
        if (bad != null) {
            lobbyOverlay(p, null, bad.name)
            if (Fog.heartInCape(p, bad)) sendMessage(p, "You can't take a Max cape holding an imbued heart into the arena: take the heart out first.")
            else sendMessage(p, "You can't take ${bad.name.lowercase()} into the arena: no food, potions, runes, essence, talismans or crafting items, nor anything that holds or stands in for them.")
            return false
        }
        if (freeSlots(p) < FogRules.BANDAGES + 3) { sendMessage(p, "You need ${FogRules.BANDAGES + 3} free inventory spaces for the supplies Fiara hands out."); return false }
        if (full(p)) { sendMessage(p, "The waiting room is full. Try again in a few minutes."); return false }
        addItem(p, Fog.BANDAGES, FogRules.BANDAGES)
        addItem(p, Fog.ELEMENTAL_RUNE, FogRules.ELEMENTAL_RUNES)
        addItem(p, Fog.CATALYTIC_RUNE, FogRules.CATALYTIC_RUNES)
        addItem(p, Fog.TELE_ORB)
        lobbyOverlay(p, null)
        teleport(p, Fog.WAITING_ARRIVAL)
        return true
    }

    fun leaveWaitingRoom(p: Player) {
        waiting.remove(p)
        takeGameItems(p)
        teleport(p, Fog.LOBBY_EXIT)
    }

    /** The bandages, runes, orb and stone go back to the druids. */
    fun takeGameItems(p: Player) {
        for (c in listOf(p.inventory, p.equipment)) for (item in c.toArray()) if (item != null && item.id in Fog.GAME_ITEMS) c.remove(item)
    }

    override fun logout(player: Player) {
        if (waiting.remove(player) || Fog.WAITING_ROOM.insideBorder(player.location)) {
            takeGameItems(player)
            player.location = Fog.LOBBY_EXIT
        }
    }

    fun queue(p: Player) {
        if (waiting.add(p)) since[p] = core.game.world.GameWorld.ticks
    }

    override fun tick() {
        waiting.removeIf { !it.isActive || FogMatch.of(it) != null || !Fog.WAITING_ROOM.insideBorder(it.location) }
        since.keys.retainAll(waiting)
        // games start in waves, as the 2009 waiting room's did: everyone waiting is paired when the wave comes round,
        // and until then they stand in the room together and the overlay counts down
        val now = core.game.world.GameWorld.ticks
        if (now >= nextWave) {
            nextWave = now + core.tools.secondsToTicks(WAVE_SECONDS)
            if (!platform.live.Update.draining()) for ((a, b) in pairs()) start(a, b) // none while an update's countdown runs
        } else if ((nextWave - now) % core.tools.secondsToTicks(1).coerceAtLeast(1) == 0) {
            val secs = core.tools.ticksToSeconds(nextWave - now)
            for (p in waiting) if (!p.isArtificial) lobbyOverlay(p, "Next game in ${secs}s. Waiting: ${waiting.size}")
        }
        if (waiting.size == 1 && Fog.solo()) waiting.first().let { if (!it.isArtificial) lonePlayer?.invoke(it) }
    }

    /** Seconds [p] has been waiting. */
    fun waited(p: Player) = core.tools.ticksToSeconds(core.game.world.GameWorld.ticks - (since[p] ?: core.game.world.GameWorld.ticks))

    /**
     * How far apart in combat level [p] will be matched: [FogRules.MATCH_LEVELS] at first, widening by as much again
     * every [FogRules.MATCH_WIDEN_SECONDS] waited, so nobody waits for ever on an empty world.
     */
    fun tolerance(p: Player) = FogRules.MATCH_LEVELS * (1 + waited(p) / FogRules.MATCH_WIDEN_SECONDS)

    /**
     * Who plays whom: the longest waiting first, each with the waiting player nearest their combat level, if the gap is
     * within either one's tolerance.
     */
    fun pairs(): List<Pair<Player, Player>> {
        val out = ArrayList<Pair<Player, Player>>()
        val left = ArrayList(waiting)
        while (left.size >= 2) {
            val a = left.removeAt(0)
            val b = left.minByOrNull { Math.abs(level(it) - level(a)) } ?: break
            if (Math.abs(level(b) - level(a)) > maxOf(tolerance(a), tolerance(b))) continue
            left.remove(b)
            out.add(a to b)
        }
        return out
    }

    fun level(p: Player) = p.properties.currentCombatLevel

    fun start(a: Player, b: Player): FogMatch {
        waiting.remove(a); waiting.remove(b)
        val m = FogMatch(a, b)
        matches.add(m)
        for (p in listOf(a, b)) (if (p === a) b else a).let { sendMessage(p, "You have been matched with ${it.username} (level ${level(it)}).") }
        m.start()
        return m
    }

    fun ended(m: FogMatch) { matches.remove(m) }
}

/** The waiting room: entering it joins the queue; leaving it any way but into a game hands the supplies back. */
object FogWaitingRoom : MapArea {
    override fun defineAreaBorders() = arrayOf(Fog.WAITING_ROOM)
    override fun getRestrictions() = arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON)

    override fun areaEnter(entity: Entity) {
        val p = entity as? Player ?: return
        if (FogMatch.of(p) != null) return
        FogLobby.queue(p)
        openOverlay(p, Fog.LOBBY_OVERLAY)
        FogLobby.lobbyOverlay(p, "Waiting for an opponent")
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val p = entity as? Player ?: return
        FogLobby.waiting.remove(p)
        if (FogMatch.of(p) != null) return  // into a game: the match has opened the arena's overlay
        if (!logout) FogLobby.takeGameItems(p)
        if (!Fog.LOBBY.insideBorder(p.location)) closeOverlay(p)
    }
}

/** The minigame's hiscores: the rating every game changes, and a table of everyone rated [FogRules.HISCORE_MIN] or more. */
object FogHiscores {
    private const val ARCHIVE = "fog-hiscores"

    /** Changes [p]'s rating by [delta] (never below zero) and keeps the table; bots never rank. */
    fun rate(p: Player, delta: Int) {
        val now = (Fog.rating(p) + delta).coerceAtLeast(0)
        p.savedData.activityData.fogRating = now
        if (p.isArtificial) return
        val table = ServerStore.getArchive(ARCHIVE)
        if (now >= FogRules.HISCORE_MIN) table[p.username] = now else table.remove(p.username)
    }

    fun top(n: Int = 10): List<Pair<String, Int>> {
        val table = ServerStore.getArchive(ARCHIVE)
        return table.keys.map { it.toString() to table.getInt(it.toString()) }.sortedByDescending { it.second }.take(n)
    }

    fun show(p: Player) {
        val top = top()
        sendMessage(p, "Fist of Guthix hiscores (rating ${FogRules.HISCORE_MIN} or more):")
        if (top.isEmpty()) sendMessage(p, "Nobody has a rating of ${FogRules.HISCORE_MIN} yet.")
        top.forEachIndexed { i, (name, r) -> sendMessage(p, "${i + 1}. $name - $r") }
        sendMessage(p, "Your rating: ${Fog.rating(p)}.")
    }
}

/**
 * What the class scanner loads: it instantiates content classes by their public constructor, which a Kotlin object
 * lacks, so these shells forward to the objects.
 */
class FogLobbyPlugin : MapArea by FogLobby, TickListener by FogLobby, LogoutListener by FogLobby, InteractionListener by FogLobby
class FogWaitingRoomPlugin : MapArea by FogWaitingRoom
