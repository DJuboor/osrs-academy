package content.minigame.castlewars

import content.skill.summoning.BurdenBeast
import content.minigame.TeamSeats
import core.api.*
import core.game.component.Component
import core.game.container.impl.EquipmentContainer
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.ticksPerMinute
import org.rs09.consts.Components

enum class FlagState { SAFE, TAKEN, DROPPED }

/**
 * The one Castle Wars game: who is waiting, who is playing, the clock, the flags and the score.
 * [CastleWarsWaitingArea] and [CastleWarsGameArea] feed it from the map; [tick] drives the clock.
 * The lengths are vars so a test can run a short game.
 */
object CastleWarsGame {
    var gameTicks = CastleWars.gameTimeMinutes * ticksPerMinute
    var waitTicks = CastleWars.gameCooldownMinutes * ticksPerMinute
    /** academy: how long a dropped standard lies before it returns to its stand (no 2009 source gives a length: two minutes) */
    var droppedFlagTicks = 2 * ticksPerMinute
    /** 2009: a player logged out of a game for longer than this comes back in their side's waiting room; sooner, they play on. */
    var logoutGraceTicks = 2 * ticksPerMinute
    private const val LEFT_TEAM = "/save:cw:left-team"
    private const val LEFT_MATCH = "/save:cw:left-match"
    private const val LEFT_AT = "cw:left-at"
    private const val HINT = "cw:hint"

    val waiting = mapOf(CastleWarsTeam.SARADOMIN to mutableSetOf<Player>(), CastleWarsTeam.ZAMORAK to mutableSetOf<Player>())
    val playing = mapOf(CastleWarsTeam.SARADOMIN to mutableSetOf<Player>(), CastleWarsTeam.ZAMORAK to mutableSetOf<Player>())
    val barricades = mapOf(CastleWarsTeam.SARADOMIN to mutableListOf<NPC>(), CastleWarsTeam.ZAMORAK to mutableListOf<NPC>())

    var running = false
        private set
    /** academy: the game under way (or the last one) on the spectator page's fights and in its result line (platform.live.Games) */
    var matchId = ""
        private set
    /** Ticks left in the game, or until the next one starts. */
    var ticksLeft = 0
        private set
    val score = mutableMapOf(CastleWarsTeam.SARADOMIN to 0, CastleWarsTeam.ZAMORAK to 0)
    val flagState = mutableMapOf(CastleWarsTeam.SARADOMIN to FlagState.SAFE, CastleWarsTeam.ZAMORAK to FlagState.SAFE)
    /** Who carries each team's flag (an enemy taking it home, or an own-team player holding it). */
    val flagCarrier = mutableMapOf<CastleWarsTeam, Player>()
    private val droppedFlag = mutableMapOf<CastleWarsTeam, Scenery>()
    /** Ticks until each dropped standard returns to its stand. */
    private val droppedTicksLeft = mutableMapOf<CastleWarsTeam, Int>()
    private val emptyStand = mutableMapOf<CastleWarsTeam, Scenery>()

    fun teamOf(player: Player): CastleWarsTeam? = CastleWarsTeam.values().firstOrNull { player in playing.getValue(it) }
    fun waitingTeamOf(player: Player): CastleWarsTeam? = CastleWarsTeam.values().firstOrNull { player in waiting.getValue(it) }
    fun carrying(player: Player): CastleWarsTeam? = flagCarrier.entries.firstOrNull { it.value == player }?.key

    /** The side with fewer people, for the Guthix portal, then fewer players; a coin toss when they are level (academy: people first). */
    fun smallerTeam(): CastleWarsTeam {
        val all = { t: CastleWarsTeam -> waiting.getValue(t).size + playing.getValue(t).size }
        return CastleWarsTeam.values().toList().shuffled().minWithOrNull(compareBy<CastleWarsTeam>({ people(it) }, { all(it) }))!!
    }

    /** academy: the people (not bots) on a side, waiting or playing; the sides are balanced on these. */
    fun people(team: CastleWarsTeam) = (waiting.getValue(team) + playing.getValue(team)).count { !it.isArtificial }

    /** academy: a person may take a side's own portal unless that side already has more people than the other (2009's balance rule; bots never count; mid-game [joinRunning] balances instead). An AI character following its account's others there is held by [seatRefusal]'s rule instead. */
    fun mayJoin(player: Player, team: CastleWarsTeam): Boolean =
        player.isArtificial || running || people(team) <= CastleWarsTeam.values().filter { it != team }.minOf { people(it) } ||
            TeamSeats.sideOf(player, sides()) == team

    /** academy: one account's characters in a game, at most (TeamSeats; a cap chosen for this world, no 2009 source) */
    const val ACCOUNT_CAP = 10

    /** Each side's players, waiting and playing. */
    fun sides(): Map<CastleWarsTeam, Collection<Player>> = CastleWarsTeam.values().associateWith { waiting.getValue(it) + playing.getValue(it) }

    /** academy: why [player], a player's AI character, may not join [team] (TeamSeats: its account's side, at most [ACCOUNT_CAP] a game), or null. */
    fun seatRefusal(player: Player, team: CastleWarsTeam): String? =
        TeamSeats.refusal(player, team, sides(), ACCOUNT_CAP, "Castle Wars", { it.teamName }, ::people)

    /** academy: the AI character waiting for [team] that gives its place to [person] (TeamSeats), sent back to the lobby; whether one did. */
    fun giveWay(person: Player, team: CastleWarsTeam): Boolean {
        val ai = TeamSeats.yielder(person, waiting.getValue(team)) ?: return false
        leave(ai)
        sendMessage(ai, TeamSeats.GIVE_WAY)
        return true
    }

    // ---- lobby and clock ----------------------------------------------------------------------------------------

    /** world.minigames_solo: anyone waiting on either side starts the countdown, for a solo test pass. */
    fun solo() = GameWorld.settings?.minigames_solo == true

    private fun readyToStart() =
        if (solo()) waiting.values.any { it.isNotEmpty() } else CastleWarsTeam.values().all { waiting.getValue(it).isNotEmpty() }

    /** academy: seconds a game runs on with no person (only bots) playing before it ends (rule M3) */
    const val ABANDON_SECONDS = 30
    private var unattended = 0

    fun tick() {
        if (running) {
            ticksLeft--
            refreshCastles()
            // academy: a person who reaches a waiting room mid-game goes straight into it (people before AI characters)
            waiting.values.flatten().filter { !it.isArtificial }.sortedBy(TeamSeats::rank).forEach { joinRunning(it) }
            // academy: and a bot waiting for the side that is a player short goes in to make it up (platform.bots sends
            // one to the room when a person's coming or going leaves the sides uneven)
            for (team in CastleWarsTeam.values()) if (playing.getValue(team).size < playing.getValue(team.other).size)
                waiting.getValue(team).firstOrNull { it.isArtificial }?.let { joinRunning(it, team) }
            // academy: and a game nobody is playing any more ends, so the next person is not kept out by the bots' game
            unattended = if (playing.values.any { side -> side.any { !it.isArtificial } }) 0 else unattended + 1
            if (ticksLeft % ticksPerMinute == 0) refreshClocks()
            if (ticksLeft <= 0 || unattended >= ABANDON_SECONDS * ticksPerMinute / 60) endGame()
            playing.values.flatten().forEach { noHeadgear(it) }
            for (team in droppedFlag.keys.toList()) {
                val left = droppedTicksLeft.getValue(team) - 1
                if (left > 0) { droppedTicksLeft[team] = left; continue }
                returnFlag(team)
                playing.values.flatten().forEach { sendMessage(it, "The ${team.teamName} standard has returned to its stand.") }
            }
            return
        }
        if (!readyToStart()) {
            if (ticksLeft != waitTicks) { ticksLeft = waitTicks; refreshClocks() }
            return
        }
        ticksLeft--
        if (ticksLeft % ticksPerMinute == 0) refreshClocks()
        // no new game while an update's countdown runs: the waiting rooms wait another minute
        if (ticksLeft <= 0) { if (platform.live.Update.draining()) ticksLeft = ticksPerMinute else startGame() }
    }

    /** Varp 380 is the minutes shown by the lobby overlay (57) and the team overlays (58, 59). */
    fun refreshClocks() {
        val minutes = (ticksLeft + ticksPerMinute - 1) / ticksPerMinute
        waiting.values.flatten().forEach { setVarp(it, 380, if (readyToStart() || running) minutes + (if (running) CastleWars.gameCooldownMinutes else 0) else 0) }
        playing.values.flatten().forEach { setVarp(it, 380, minutes) }
    }

    fun sendScore(player: Player) {
        for (team in CastleWarsTeam.values()) {
            setVarbit(player, team.flagVarbit, flagState.getValue(team).ordinal)
            setVarbit(player, team.scoreVarbit, score.getValue(team))
        }
    }

    /** What [team]'s overlay says of its castle, in the order of its varbits (from [CastleWarsTeam.castleVarbit]). */
    private fun castleState(team: CastleWarsTeam): List<Int> = listOf(
        platform.rl.Castle.DOORS.getValue(team).minOf { CastleWarsListeners.doorHealth[it] ?: 100 }.coerceAtLeast(0),
        if (platform.rl.Castle.sideOpen(team)) 1 else 0,
        if (getScenery(CastleWars.rockSites[team.mouths[0]])?.id in rocks) 0 else 1,
        if (getScenery(CastleWars.rockSites[team.mouths[1]])?.id in rocks) 0 else 1,
        if (CastleWarsListeners.catapultBroken(team)) 1 else 0)
    private val rocks = listOf(CastleWars.tunnelRocks, CastleWars.tunnelRocksWeakened)
    private val castleShown = mutableMapOf<CastleWarsTeam, List<Int>>()

    private fun sendCastle(player: Player, team: CastleWarsTeam) =
        castleState(team).forEachIndexed { i, value -> setVarbit(player, team.castleVarbit + i, value) }

    /** Each side's castle on its players' overlay, when something about it changed. */
    private fun refreshCastles() {
        for (team in CastleWarsTeam.values()) {
            val now = castleState(team)
            if (castleShown.put(team, now) != now) playing.getValue(team).forEach { sendCastle(it, team) }
        }
    }

    private fun sendScoreToAll() {
        playing.values.flatten().forEach { sendScore(it) }
        refreshHints()
    }

    /** 2009 (Castle Wars update): the yellow arrow points to the opponents' standard while it is carried or dropped. */
    private fun refreshHints() = playing.forEach { (team, players) -> players.forEach { hint(it, team) } }

    private fun hint(player: Player, team: CastleWarsTeam) {
        clearHint(player)
        val target: Node = flagCarrier[team.other] ?: droppedFlag[team.other] ?: return
        setAttribute(player, HINT, HintIconManager.registerHintIcon(player, target))
    }

    private fun clearHint(player: Player) {
        HintIconManager.removeHintIcon(player, getAttribute(player, HINT, -1))
        removeAttribute(player, HINT)
    }

    /**
     * academy: a person in a waiting room while a game runs joins it on the side with fewer people (then fewer players,
     * then the room they chose), in that side's colours; an AI character on its account's side (TeamSeats).
     */
    private fun joinRunning(player: Player, side: CastleWarsTeam? = null) {
        val chosen = waitingTeamOf(player) ?: return
        val people = { t: CastleWarsTeam -> playing.getValue(t).count { !it.isArtificial } }
        val team = side ?: TeamSeats.sideOf(player, sides()) ?: CastleWarsTeam.values().minWithOrNull(compareBy<CastleWarsTeam>({ people(it) }, { playing.getValue(it).size }, { if (it == chosen) 0 else 1 }))!!
        waiting.getValue(chosen).remove(player)
        playing.getValue(team).add(player)
        if (team != chosen) {
            player.equipment[EquipmentContainer.SLOT_HAT]?.takeIf { it.id in CastleWars.teamHoods }?.let { player.equipment.remove(it) }
            sendMessage(player, "The ${team.teamName} team is short of players: you join them.")
        }
        sendMessage(player, "A game is under way: you join it.")
        player.properties.teleportLocation = team.respawnRoom.randomWalkableLoc
    }

    fun startGame() {
        running = true
        matchId = platform.live.Games.newId("castle_wars") // academy
        unattended = 0 // academy
        ticksLeft = gameTicks
        score.keys.forEach { score[it] = 0 }
        for (team in CastleWarsTeam.values()) {
            val set = playing.getValue(team)
            set.addAll(waiting.getValue(team))
            waiting.getValue(team).clear()
            for (player in set) {
                player.properties.teleportLocation = team.respawnRoom.randomWalkableLoc
            }
        }
        refreshClocks()
    }

    /** Called by [CastleWarsGameArea] when a player of [team] arrives in the arena (at the start, or respawning). */
    fun enterArena(player: Player, team: CastleWarsTeam) {
        // the waiting room's sheep, imp or rabbit is themselves again for the game
        if (player.appearance.isNpc) {
            player.appearance.transformNPC(-1)
            player.interfaceManager.restoreTabs()
            player.walkingQueue.isRunDisabled = false
        }
        player.properties.isSafeZone = true
        player.properties.safeRespawn = platform.rl.Rolls.with(player) { team.respawnRoom.randomWalkableLoc } // academy: an RL game's own rolls (platform.rl.Castle)
        player.interaction.set(Option._P_ATTACK)
        if (!inEquipment(player, team.cloak)) player.equipment.replace(Item(team.cloak), EquipmentContainer.SLOT_CAPE)
        wearHood(player, team) // academy: the hood shows in the head slot
        openOverlay(player, team.overlay)
        sendScore(player)
        sendCastle(player, team)
        hint(player, team)
        setVarp(player, 380, (ticksLeft + ticksPerMinute - 1) / ticksPerMinute)
    }

    fun endGame() {
        running = false
        val s = score.getValue(CastleWarsTeam.SARADOMIN)
        val z = score.getValue(CastleWarsTeam.ZAMORAK)
        CastleWarsScoreboard.record(s, z, playing.values.any { side -> side.any { !it.isArtificial } }) // academy: the lobby scoreboards
        // academy: the match's result on the spectator page's rail: the captures each side, the winner
        platform.live.Games.result("castle_wars", matchId, if (s == z) "Saradomin and Zamorak drew, $s flag captures each" else if (s > z) "Saradomin won, $s flag captures to $z" else "Zamorak won, $z flag captures to $s",
            listOf("Saradomin", "Zamorak"), listOf(s, z), if (s > z) "Saradomin" else if (z > s) "Zamorak" else null, playing.values.flatten())
        for (team in CastleWarsTeam.values()) {
            val mine = score.getValue(team)
            val theirs = score.getValue(team.other)
            val tickets = if (mine > theirs) 2 else if (mine == theirs) 1 else 0
            for (player in playing.getValue(team).toList()) {
                val outcome = if (mine > theirs) "won" else if (mine == theirs) "drew" else "lost"
                sendMessage(player, "The game has ended. Saradomin $s - $z Zamorak. Your team $outcome!")
                if (tickets > 0) {
                    addItemOrBank(player, CastleWars.cwTicket, tickets)
                    sendMessage(player, "You have been awarded $tickets Castle Wars ticket${if (tickets > 1) "s" else ""}.")
                }
                leave(player)
            }
        }
        resetArena()
        ticksLeft = waitTicks
        refreshClocks()
    }

    /** Takes a player out of the game or the waiting room: strips the arena's items and puts them in the lobby. */
    fun leave(player: Player) {
        carrying(player)?.let { dropFlag(player, it, returnToStand = true) }
        waiting.values.forEach { it.remove(player) }
        playing.values.forEach { it.remove(player) }
        val lobby by lazy { platform.rl.Rolls.with(player) { CastleWars.lobbyBankArea.randomWalkableLoc } } // academy: an RL game's own rolls (platform.rl.Castle)
        if (core.game.node.entity.combat.DeathTask.isDead(player)) {
            // academy: a death under way as the game ends is still the arena's: nothing lost, the respawn in the lobby; ordinary once it is over
            player.properties.safeRespawn = lobby
            core.game.world.GameWorld.Pulser.submit(object : core.game.system.task.Pulse(1) {
                override fun pulse(): Boolean {
                    if (core.game.node.entity.combat.DeathTask.isDead(player)) return false
                    player.properties.isSafeZone = false
                    player.properties.safeRespawn = null
                    return true
                }
            })
        } else {
            player.properties.isSafeZone = false
            player.properties.safeRespawn = null
        }
        player.interaction.remove(Option._P_ATTACK)
        player.appearance.transformNPC(-1)
        player.interfaceManager.restoreTabs()
        player.walkingQueue.isRunDisabled = false
        closeOverlay(player)
        clearHint(player)
        stripArenaItems(player)
        if (CastleWarsGameArea.borders.any { it.insideBorder(player.location) } || CastleWarsTeam.values().any { it.waitingRoom.insideBorder(player.location) }) {
            player.properties.teleportLocation = lobby
        }
    }

    /** academy: the team's hood in an empty head slot (the portal lets nobody in with a hat on). */
    fun wearHood(player: Player, team: CastleWarsTeam) {
        if (player.equipment[EquipmentContainer.SLOT_HAT] == null) player.equipment.replace(Item(team.hood), EquipmentContainer.SLOT_HAT)
    }

    /** Notes the tinderboxes and buckets a player brings in: the arena's own respawn on its floor and stay behind. */
    fun noteBrought(player: Player) {
        CastleWars.spawnedTools.forEachIndexed { i, ids -> setAttribute(player, CastleWars.broughtAttributes[i], ids.sumOf { player.inventory.getAmount(it) }) }
    }

    /** Takes everything the arena handed out: its items wherever they are, and any tinderboxes or buckets past those brought in. */
    fun stripArenaItems(player: Player) {
        player.equipment.removeAll(CastleWars.arenaItems)
        player.inventory.removeAll(CastleWars.arenaItems)
        player.equipment[EquipmentContainer.SLOT_HAT]?.takeIf { it.id in CastleWars.teamHoods }?.let { player.equipment.remove(it) } // academy: the team hood (one a player brought is counted below)
        (player.familiarManager.familiar as? BurdenBeast)?.container?.removeAll(CastleWars.arenaItems)
        CastleWars.spawnedTools.forEachIndexed { i, ids ->
            var extra = ids.sumOf { player.inventory.getAmount(it) } - getAttribute(player, CastleWars.broughtAttributes[i], 0)
            for (id in ids) {
                val n = minOf(extra, player.inventory.getAmount(id))
                if (n > 0 && player.inventory.remove(Item(id, n))) extra -= n
            }
            removeAttribute(player, CastleWars.broughtAttributes[i])
        }
    }

    /**
     * Back inside the arena or a waiting room. 2009: from a game logged out of within [logoutGraceTicks], on the same
     * side where they stood; from one longer ago (or one since ended), in their side's waiting room without the arena's
     * items; otherwise (a waiting room, or a restart) out to the lobby without them.
     */
    fun login(player: Player) {
        val left = getAttribute<String?>(player, LEFT_TEAM, null)?.let { name -> CastleWarsTeam.values().firstOrNull { it.name == name } }
        val match = getAttribute(player, LEFT_MATCH, "")
        val at = getAttribute(player, LEFT_AT, Int.MIN_VALUE / 2)
        listOf(LEFT_TEAM, LEFT_MATCH, LEFT_AT).forEach { removeAttribute(player, it) }
        val inArena = CastleWarsGameArea.borders.any { it.insideBorder(player.location) }
        val inside = inArena || CastleWarsTeam.values().any { it.waitingRoom.insideBorder(player.location) }
        if (!inside || teamOf(player) != null || waitingTeamOf(player) != null) return
        if (left != null && inArena && running && match == matchId && getWorldTicks() - at <= logoutGraceTicks) {
            playing.getValue(left).add(player)
            enterArena(player, left)
            return
        }
        stripArenaItems(player)
        if (left != null && inArena) {
            waiting.getValue(left).add(player)
            player.location = left.waitingRoom.randomWalkableLoc
            return
        }
        player.location = CastleWars.lobbyBankArea.randomWalkableLoc
    }

    /** Out of a running game: the standard goes home and they stay where they stood, with their items, for [login]. */
    fun logout(player: Player) {
        val team = teamOf(player)
        if (team != null && running) {
            carrying(player)?.let { dropFlag(player, it, returnToStand = true) }
            playing.getValue(team).remove(player)
            clearHint(player)
            setAttribute(player, LEFT_TEAM, team.name)
            setAttribute(player, LEFT_MATCH, matchId)
            setAttribute(player, LEFT_AT, getWorldTicks())
            return
        }
        if (team == null && waitingTeamOf(player) == null) return
        leave(player)
        player.location = CastleWars.lobbyBankArea.randomWalkableLoc
    }

    /** Hats, capes and helms stay outside; the hooded cloak is the team's colours. */
    private fun noHeadgear(player: Player) {
        val hat = player.equipment[EquipmentContainer.SLOT_HAT] ?: return
        if (hat.id in CastleWars.teamHoods) return // academy: the team's hood
        if (player.equipment.remove(hat) && !player.inventory.add(hat)) produceGroundItem(player, hat.id, hat.amount, player.location)
        sendMessage(player, "You can't wear hats, capes, or helms in the arena.")
    }

    // ---- flags --------------------------------------------------------------------------------------------------

    /** Takes [team]'s flag off its stand; the caller has checked the taker is an enemy and the flag is SAFE. */
    fun takeFlag(player: Player, team: CastleWarsTeam, stand: Scenery) {
        if (!holdFlag(player, team)) return
        flagState[team] = FlagState.TAKEN
        emptyStand[team] = Scenery(team.emptyStand, stand.location, stand.type, stand.rotation).also { SceneryBuilder.replace(stand, it) }
        sendMessage(player, "You take the ${team.teamName} standard!")
        sendScoreToAll()
    }

    /** Puts the flag in the player's hands (the banner is two-handed, so the weapon and shield go to the inventory). */
    private fun holdFlag(player: Player, team: CastleWarsTeam): Boolean {
        val weapon = player.equipment[EquipmentContainer.SLOT_WEAPON]
        val shield = player.equipment[EquipmentContainer.SLOT_SHIELD]
        val needed = (if (weapon != null) 1 else 0) + (if (shield != null) 1 else 0)
        if (freeSlots(player) < needed) {
            sendMessage(player, "You don't have enough inventory space to hold the standard.")
            return false
        }
        if (weapon != null) { player.equipment.remove(weapon); player.inventory.add(weapon) }
        if (shield != null) { player.equipment.remove(shield); player.inventory.add(shield) }
        player.equipment.replace(Item(team.flag), EquipmentContainer.SLOT_WEAPON)
        flagCarrier[team] = player
        return true
    }

    /** The carrier of [team]'s flag drops it where they stand (death, unequip, logout) or sends it home. */
    fun dropFlag(player: Player, team: CastleWarsTeam, returnToStand: Boolean = false) {
        if (flagCarrier[team] != player) return
        flagCarrier.remove(team)
        player.equipment.remove(Item(team.flag))
        player.inventory.remove(Item(team.flag))
        val loc = player.location
        val standable = RegionManager.isTeleportPermitted(loc) && CastleWarsGameArea.borders.any { it.insideBorder(loc) }
        if (returnToStand || !standable || (teamOf(player) == team && team.castle.insideBorder(loc))) {
            returnFlag(team)
            return
        }
        flagState[team] = FlagState.DROPPED
        droppedFlag[team] = SceneryBuilder.add(Scenery(team.droppedFlag, loc, 10, 0))
        droppedTicksLeft[team] = droppedFlagTicks
        sendMessage(player, "You drop the ${team.teamName} standard.")
        sendScoreToAll()
    }

    /** academy: where [team]'s standard lies while it is dropped (the bots go and get it, as players did). */
    fun droppedAt(team: CastleWarsTeam): Location? = if (flagState[team] == FlagState.DROPPED) droppedFlag[team]?.location else null

    /** Picks a dropped flag up: an enemy carries it on, the owning team returns it if inside their castle. */
    fun pickUpFlag(player: Player, team: CastleWarsTeam, flag: Scenery) {
        if (flagState[team] != FlagState.DROPPED || droppedFlag[team]?.location != flag.location) {
            sendMessage(player, "The standard isn't here any more.")
            return
        }
        if (teamOf(player) == team && team.castle.insideBorder(flag.location)) {
            SceneryBuilder.remove(droppedFlag.remove(team))
            returnFlag(team)
            sendMessage(player, "You return the ${team.teamName} standard to its stand.")
            return
        }
        if (!holdFlag(player, team)) return
        SceneryBuilder.remove(droppedFlag.remove(team))
        flagState[team] = FlagState.TAKEN
        sendMessage(player, "You pick up the ${team.teamName} standard.")
        sendScoreToAll()
    }

    /** The enemy's flag on your own stand, which must hold your own flag: a point. */
    fun captureFlag(player: Player, ownTeam: CastleWarsTeam) {
        val carried = carrying(player)
        if (carried == null || carried == ownTeam) {
            sendMessage(player, "You need to be holding the enemy's standard to capture it.")
            return
        }
        if (flagState[ownTeam] != FlagState.SAFE) {
            sendMessage(player, "Your own standard must be on its stand before you can capture.")
            return
        }
        flagCarrier.remove(carried)
        player.equipment.remove(Item(carried.flag))
        score[ownTeam] = score.getValue(ownTeam) + 1
        returnFlag(carried)
        playing.values.flatten().forEach { sendMessage(it, "${player.username} has captured the ${carried.teamName} standard for ${ownTeam.teamName}!") }
    }

    /** A carrier of their own flag who walks into their castle gives it back to the stand. */
    fun step(player: Player, to: Location) {
        val team = carrying(player) ?: return
        if (teamOf(player) == team && team.castle.insideBorder(to)) {
            dropFlag(player, team, returnToStand = true)
            sendMessage(player, "The ${team.teamName} standard returns to its stand.")
        }
    }

    private fun returnFlag(team: CastleWarsTeam) {
        droppedFlag.remove(team)?.let { SceneryBuilder.remove(it) }
        droppedTicksLeft.remove(team)
        emptyStand.remove(team)?.let { SceneryBuilder.replace(it, Scenery(team.stand, it.location, it.type, it.rotation)) }
        flagState[team] = FlagState.SAFE
        sendScoreToAll()
    }

    // ---- reset ----------------------------------------------------------------------------------------------------

    private fun resetArena() {
        flagCarrier.clear()
        CastleWarsTeam.values().forEach { returnFlag(it) }
        barricades.values.forEach { list -> list.forEach { if (it.isActive) it.clear() }; list.clear() }
        CastleWarsListeners.resetScenery()
        // the floors' tinderboxes and buckets
        core.game.system.config.GroundSpawnLoader.restore { at -> CastleWarsGameArea.borders.any { it.insideBorder(at) } }
    }

    /** For the tests: forget everything. */
    fun reset() {
        running = false
        waiting.values.forEach { it.clear() }
        playing.values.forEach { it.clear() }
        resetArena()
        ticksLeft = waitTicks
    }
}

/** The scanner wants a class with a public constructor; this one hands the world's ticks and logouts to the game. */
class CastleWarsClock : TickListener, LoginListener, LogoutListener {
    override fun tick() = CastleWarsGame.tick()
    override fun login(player: Player) = CastleWarsGame.login(player)
    override fun logout(player: Player) = CastleWarsGame.logout(player)
}
