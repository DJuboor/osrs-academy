package content.minigame.soulwars

import content.minigame.TeamSeats
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.interaction.Option
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.GameWorld
import core.game.world.map.Location
import core.tools.RandomFunction
import core.tools.tick as tickMs
import platform.clock.GameClock
import core.tools.ticksPerMinute
import core.tools.ticksPerSecond

/**
 * The one Soul Wars game: who waits, who plays, the clock, who holds the obelisk and the graveyards, the avatars'
 * Slayer levels and deaths, everyone's activity bar, and the zeal at the end. [SoulWarsAreas] feed it from the map,
 * [SoulWarsClock] the ticks. The 2010 wiki's rules (README); the lengths are vars so a test can play a short game.
 */
object SoulWarsGame {
    var gameTicks = SoulWars.GAME_MINUTES * ticksPerMinute
    var lobbyTicks = SoulWars.LOBBY_MINUTES * ticksPerMinute
    /** academy: majority ticks to take a place from nobody (the wiki: "for a short period"); twice that from the enemy. */
    var captureTicks = 10
    var ghostTicks = SoulWars.GHOST_SECONDS * ticksPerSecond

    /**
     * The activity bar, in milliseconds of idling left: an idle player's empties in the wiki's five minutes of real
     * time on every world, whatever its tick (each tick takes the tick's length off).
     */
    const val ACTIVITY_MAX = 300_000
    /** academy: what each act puts back (the wiki: fighting, fragments, bones, bandaging the hurt, dying); a tick in combat three ticks' worth */
    val ACTIVITY_FIGHT get() = 3 * tickMs
    const val ACTIVITY_ACT = 30_000
    const val ACTIVITY_DEATH = 90_000
    /** academy: no joining in the last three minutes (the wiki: none with six or fewer left, lobby included) */
    val LATE_TICKS get() = 3 * ticksPerMinute
    /** academy: seconds a game runs on with no person playing before it ends (rule M3, as Castle Wars) */
    const val ABANDON_SECONDS = 30

    const val ZEAL = "/save:soulwars:zeal"
    private const val ACTIVITY = "sw:activity"
    private const val JOINED = "sw:joined"
    private const val GHOST_UNTIL = "sw:ghost-until"
    private const val DIED = "sw:died"
    private const val BAN_UNTIL = "/save:soulwars:ban-until"
    private const val LEFT_MATCH = "sw:left-match"
    private const val SENT = "sw:sent"

    val waiting = mapOf(SoulWarsTeam.BLUE to mutableSetOf<Player>(), SoulWarsTeam.RED to mutableSetOf<Player>())
    val playing = mapOf(SoulWarsTeam.BLUE to mutableSetOf<Player>(), SoulWarsTeam.RED to mutableSetOf<Player>())

    var running = false
        private set
    var matchId = ""
        private set
    var ticksLeft = 0
        private set
    /** Ticks into the game; joining after half of it earns no zeal. */
    val elapsed get() = gameTicks - ticksLeft

    var obeliskOwner: SoulWarsTeam? = null
        private set
    val graveOwner = mutableMapOf<Graveyard, SoulWarsTeam?>()
    /** Each place's capture meter: +[captureTicks] is blue's, -[captureTicks] red's. */
    private val meter = mutableMapOf<Any, Int>()
    /** The Slayer level each team's avatar needs. */
    val avatarLevel = mutableMapOf(SoulWarsTeam.BLUE to SoulWars.START_SLAYER_LEVEL, SoulWarsTeam.RED to SoulWars.START_SLAYER_LEVEL)
    /** How often each team's avatar has died: the score, for the other side. */
    val avatarDeaths = mutableMapOf(SoulWarsTeam.BLUE to 0, SoulWarsTeam.RED to 0)
    val avatars = mutableMapOf<SoulWarsTeam, NPC>()
    val barricades = mapOf(SoulWarsTeam.BLUE to mutableListOf<NPC>(), SoulWarsTeam.RED to mutableListOf<NPC>())
    private val creatures = mutableListOf<NPC>()
    /** People who left the game under way: no way back in until it ends (the wiki). */
    private val deserters = mutableSetOf<String>()
    private var unattended = 0

    fun teamOf(player: Player): SoulWarsTeam? = SoulWarsTeam.values().firstOrNull { player in playing.getValue(it) }
    fun waitingTeamOf(player: Player): SoulWarsTeam? = SoulWarsTeam.values().firstOrNull { player in waiting.getValue(it) }
    fun people(team: SoulWarsTeam) = (waiting.getValue(team) + playing.getValue(team)).count { !it.isArtificial }
    fun solo() = GameWorld.settings?.minigames_solo == true
    fun zeal(player: Player) = getAttribute(player, ZEAL, 0)
    fun activity(player: Player) = getAttribute(player, ACTIVITY, ACTIVITY_MAX)
    fun isGhost(player: Player) = getAttribute(player, GHOST_UNTIL, 0) > getWorldTicks()
    fun owner(place: Graveyard) = graveOwner[place]

    /** The side with fewer people, then fewer players, for the balance portal; a coin toss when level. */
    fun smallerTeam(): SoulWarsTeam {
        val all = { t: SoulWarsTeam -> waiting.getValue(t).size + playing.getValue(t).size }
        return SoulWarsTeam.values().toList().shuffled().minWithOrNull(compareBy<SoulWarsTeam>({ people(it) }, { all(it) }))!!
    }

    /** academy: a person may pick a side unless it already has more people than the other (bots never count). An AI
     *  character following its account's others there is held by [seatRefusal]'s rule instead. */
    fun mayJoin(player: Player, team: SoulWarsTeam) = player.isArtificial || people(team) <= people(team.other) || TeamSeats.sideOf(player, sides()) == team

    /** academy: one account's characters in a game, at most (TeamSeats; a cap chosen for this world, no source) */
    const val ACCOUNT_CAP = 10

    /** Each side's players, waiting and playing. */
    fun sides(): Map<SoulWarsTeam, Collection<Player>> = SoulWarsTeam.values().associateWith { waiting.getValue(it) + playing.getValue(it) }

    /** academy: why [player], a player's AI character, may not join [team] (TeamSeats: its account's side, at most [ACCOUNT_CAP] a game), or null. */
    fun seatRefusal(player: Player, team: SoulWarsTeam): String? =
        TeamSeats.refusal(player, team, sides(), ACCOUNT_CAP, "Soul Wars", { "the ${it.teamName} team" }, ::people)

    /** academy: the AI character waiting for [team] that gives its place to [person] (TeamSeats), sent back to the camp; whether one did. */
    fun giveWay(person: Player, team: SoulWarsTeam): Boolean {
        val ai = TeamSeats.yielder(person, waiting.getValue(team)) ?: return false
        leave(ai)
        sendMessage(ai, TeamSeats.GIVE_WAY)
        return true
    }

    /** Why [player] may not cross into a waiting room, or null. The wiki: no capes, no food; deserters and the kicked wait. */
    fun joinError(player: Player): String? {
        platform.live.Update.refusal("Soul Wars games")?.let { return it }
        // the clock's millisecond the ban ends at (an older save's ban holds world ticks, long past as a time)
        val left = getAttribute<Number>(player, BAN_UNTIL, 0).toLong() - GameClock.wallMillis()
        if (left > 0) return "You were removed from a game for inactivity: you may join again in ${(left + 59_999) / 60_000} minute(s)."
        if (running && player.username in deserters) return "You left the game under way: you may join again when it has ended."
        if (player.equipment[EquipmentContainer.SLOT_CAPE] != null) return "You can't wear a cape into Soul Wars: your team gives you its own."
        if (player.inventory.toArray().any { it != null && content.data.consumables.Consumables.getConsumableById(it.id) != null }) return "You can't take food or potions into Soul Wars."
        return null
    }

    // ---- lobby and clock ------------------------------------------------------------------------------------------

    /** A person waits (the bots in the rooms never start a game of their own) and, off solo, both rooms hold someone. */
    private fun readyToStart() = waiting.values.any { side -> side.any { !it.isArtificial } } &&
        (solo() || SoulWarsTeam.values().all { waiting.getValue(it).isNotEmpty() })

    fun tick() {
        if (running) {
            ticksLeft--
            if (ticksLeft > LATE_TICKS) waiting.values.flatten().filter { !it.isArtificial }.sortedBy(TeamSeats::rank).forEach { joinRunning(it) }
            for (team in SoulWarsTeam.values()) if (ticksLeft > LATE_TICKS && playing.getValue(team).size < playing.getValue(team.other).size)
                waiting.getValue(team).firstOrNull { it.isArtificial }?.let { joinRunning(it, team) }
            unattended = if (playing.values.any { side -> side.any { !it.isArtificial } }) 0 else unattended + 1
            capture()
            for (player in playing.values.flatten().toList()) playerTick(player)
            refreshAll()
            if (ticksLeft <= 0 || unattended >= ABANDON_SECONDS * ticksPerSecond) endGame()
            return
        }
        if (!readyToStart()) {
            if (ticksLeft != lobbyTicks) ticksLeft = lobbyTicks
        } else if (--ticksLeft <= 0) { if (platform.live.Update.draining()) ticksLeft = lobbyTicks else startGame() } // none while an update's countdown runs
        refreshAll()
    }

    /** academy: a person in a waiting room while a game runs goes in on the side with fewer people (then fewer players, then their room's); an AI character on its account's side (TeamSeats). */
    private fun joinRunning(player: Player, side: SoulWarsTeam? = null) {
        val chosen = waitingTeamOf(player) ?: return
        val people = { t: SoulWarsTeam -> playing.getValue(t).count { !it.isArtificial } }
        val team = side ?: TeamSeats.sideOf(player, sides()) ?: SoulWarsTeam.values().minWithOrNull(compareBy<SoulWarsTeam>({ people(it) }, { playing.getValue(it).size }, { if (it == chosen) 0 else 1 }))!!
        waiting.getValue(chosen).remove(player)
        if (team != chosen) {
            wearCape(player, team)
            sendMessage(player, "The ${team.teamName} team is short of players: you join them.")
        }
        enter(player, team)
    }

    fun startGame() {
        running = true
        matchId = platform.live.Games.newId("soul_wars")
        unattended = 0
        ticksLeft = gameTicks
        deserters.clear()
        obeliskOwner = null
        Graveyard.values().forEach { graveOwner[it] = null }
        meter.clear()
        SoulWarsTeam.values().forEach { avatarLevel[it] = SoulWars.START_SLAYER_LEVEL; avatarDeaths[it] = 0 }
        setScenery()
        spawnCreatures()
        for (team in SoulWarsTeam.values()) {
            for (player in waiting.getValue(team).toList()) enter(player, team)
            waiting.getValue(team).clear()
        }
    }

    /** Into the game on [team]: its spawn room, the overlay, a full bar. */
    private fun enter(player: Player, team: SoulWarsTeam) {
        waiting.values.forEach { it.remove(player) }
        playing.getValue(team).add(player)
        setAttribute(player, JOINED, elapsed)
        setAttribute(player, ACTIVITY, ACTIVITY_MAX)
        removeAttribute(player, SENT)
        player.properties.isSafeZone = true
        player.interaction.set(Option._P_ATTACK)
        player.properties.teleportLocation = team.spawnRoom.randomWalkableLoc
    }

    fun endGame() {
        running = false
        val blueScore = avatarDeaths.getValue(SoulWarsTeam.RED) // blue scores when red's avatar dies
        val redScore = avatarDeaths.getValue(SoulWarsTeam.BLUE)
        val winner = if (blueScore > redScore) SoulWarsTeam.BLUE else if (redScore > blueScore) SoulWarsTeam.RED else null
        platform.live.Games.result("soul_wars", matchId,
            if (winner == null) "Blue and red drew, $blueScore avatar kills each" else "${winner.teamName.replaceFirstChar { it.uppercase() }} won, ${maxOf(blueScore, redScore)} avatar kills to ${minOf(blueScore, redScore)}",
            listOf("Blue", "Red"), listOf(blueScore, redScore), winner?.teamName?.replaceFirstChar { it.uppercase() }, playing.values.flatten())
        for (team in SoulWarsTeam.values()) {
            val zeal = when (winner) { team -> 3; null -> 2; else -> 1 }
            val outcome = when (winner) { team -> "won"; null -> "drew"; else -> "lost" }
            for (player in playing.getValue(team).toList()) {
                sendMessage(player, "The game has ended. Blue $blueScore - $redScore Red. Your team $outcome!")
                if (getAttribute(player, JOINED, 0) <= gameTicks / 2) awardZeal(player, zeal)
                else sendMessage(player, "You joined after half the game had gone, so you earn no zeal.")
                leave(player)
            }
        }
        clearField()
        ticksLeft = lobbyTicks
    }

    /** Zeal for a game, at the preset's minigame_points (E7), never past the cap. */
    fun awardZeal(player: Player, base: Int) {
        val add = platform.scaling.Scaling.minigamePoints(base)
        val now = minOf(SoulWars.ZEAL_CAP, zeal(player) + add)
        setAttribute(player, ZEAL, now)
        sendMessage(player, "You receive $add zeal. You now have $now.")
    }

    /** Out of the game or a waiting room: the island's things taken, the overlay shut, back to the camp. */
    fun leave(player: Player) {
        if (running && teamOf(player) != null) deserters.add(player.username)
        waiting.values.forEach { it.remove(player) }
        playing.values.forEach { it.remove(player) }
        unghost(player)
        DeathTask.keepSafe(player, SoulWars.CAMP.randomWalkableLoc)
        player.properties.isSafeZone = false
        player.properties.safeRespawn = null
        player.interaction.remove(Option._P_ATTACK)
        closeOverlay(player)
        stripGameItems(player)
        listOf(ACTIVITY, JOINED, DIED, SENT).forEach { removeAttribute(player, it) }
        if (SoulWars.BATTLEFIELD.insideBorder(player.location) || SoulWarsTeam.values().any { it.waitingRoom.insideBorder(player.location) })
            player.properties.teleportLocation = SoulWars.CAMP.randomWalkableLoc
    }

    /** Endgame and desertion: no win for the one who left (the wiki), and their place stays empty until the end. */
    fun desert(player: Player) {
        leave(player)
        sendMessage(player, "You leave the game. You won't receive any zeal for it.")
    }

    fun wearCape(player: Player, team: SoulWarsTeam) {
        player.equipment.remove(Item(team.other.cape))
        player.equipment.replace(Item(team.cape), EquipmentContainer.SLOT_CAPE)
    }

    fun stripGameItems(player: Player) {
        player.equipment.removeAll(SoulWars.GAME_ITEMS)
        player.inventory.removeAll(SoulWars.GAME_ITEMS)
        (player.familiarManager.familiar as? content.skill.summoning.BurdenBeast)?.container?.removeAll(SoulWars.GAME_ITEMS)
    }

    // ---- the field -----------------------------------------------------------------------------------------------

    /** The places change hands by numbers: each tick the side with more of its living players inside pushes the meter. */
    private fun capture() {
        placeTick(OBELISK_KEY, SoulWars.OBELISK_AREA) { obeliskOwner = it; setScenery(); announce(it, "the Soul Obelisk") }
        for (g in Graveyard.values()) placeTick(g, g.area) { graveOwner[g] = it; setScenery(); announce(it, "the ${g.name.lowercase()} graveyard") }
    }

    private const val OBELISK_KEY = "obelisk"

    private fun placeTick(key: Any, area: core.game.world.map.zone.ZoneBorders, changed: (SoulWarsTeam?) -> Unit) {
        val count = { t: SoulWarsTeam -> playing.getValue(t).count { area.insideBorder(it.location) && !isGhost(it) && !DeathTask.isDead(it) } }
        val diff = count(SoulWarsTeam.BLUE) - count(SoulWarsTeam.RED)
        if (diff == 0) return
        val old = meter[key] ?: 0
        val now = (old + if (diff > 0) 1 else -1).coerceIn(-captureTicks, captureTicks)
        meter[key] = now
        val owner = if (key == OBELISK_KEY) obeliskOwner else graveOwner[key as Graveyard]
        // academy: an owner pushed back past the middle loses the place; the other side owns it at its own end
        val next = when {
            now == captureTicks -> SoulWarsTeam.BLUE
            now == -captureTicks -> SoulWarsTeam.RED
            owner == SoulWarsTeam.BLUE && now <= 0 -> null
            owner == SoulWarsTeam.RED && now >= 0 -> null
            else -> owner
        }
        if (next != owner) changed(next)
        // presence while a place is contested keeps the bar up (the 2010s wiki: assisting a capture)
        if (now != old) playing.values.flatten().filter { area.insideBorder(it.location) }.forEach { addActivity(it, ACTIVITY_FIGHT) }
    }

    private fun announce(team: SoulWarsTeam?, place: String) {
        val text = if (team == null) "Nobody controls $place now." else "The ${team.teamName} team has taken $place!"
        playing.values.flatten().forEach { sendMessage(it, text) }
    }

    /** The obelisk and the graveyards' barriers in their owners' colours. */
    private fun setScenery() {
        swapScenery(SoulWars.OBELISK_TILE, obeliskOwner?.obelisk ?: SoulWars.OBELISK, intArrayOf(SoulWars.OBELISK, SoulWars.OBELISK_BLUE, SoulWars.OBELISK_RED))
        for (g in Graveyard.values()) swapScenery(g.barrier, g.barrierFor(graveOwner[g]), intArrayOf(g.neutral, g.blue, g.red))
    }

    private fun swapScenery(at: Location, id: Int, family: IntArray) {
        val now = getScenery(at) ?: return
        if (now.id == id || now.id !in family) return
        SceneryBuilder.replace(now, Scenery(id, now.location, now.type, now.rotation))
    }

    private fun spawnCreatures() {
        for (team in SoulWarsTeam.values()) avatars[team] = SoulWarsAvatar.spawn(team)
        repeat(SoulWars.CREATURES_PER_AREA) { SoulWars.JELLY_AREAS.forEach { creatures.add(SoulWarsCreature.spawn(SoulWars.JELLY, it.randomWalkableLoc)) } }
        repeat(SoulWars.CREATURES_PER_AREA) { SoulWars.PYREFIEND_AREAS.forEach { creatures.add(SoulWarsCreature.spawn(SoulWars.PYREFIEND, it.randomWalkableLoc)) } }
    }

    private fun clearField() {
        avatars.values.forEach { if (it.isActive) it.clear() }
        avatars.clear()
        creatures.forEach { if (it.isActive) it.clear() }
        creatures.clear()
        barricades.values.forEach { list -> list.forEach { if (it.isActive) it.clear() }; list.clear() }
        obeliskOwner = null
        Graveyard.values().forEach { graveOwner[it] = null }
        meter.clear()
        setScenery()
    }

    // ---- the avatars -----------------------------------------------------------------------------------------------

    /** Fragments on the obelisk: each takes a level off the enemy avatar (the obelisk must be the team's). */
    fun offerFragments(player: Player): Boolean {
        val team = teamOf(player) ?: return false
        if (obeliskOwner != team) {
            sendMessage(player, "Your team must control the Soul Obelisk to offer it soul fragments.")
            return false
        }
        val n = amountInInventory(player, SoulWars.SOUL_FRAGMENT)
        if (n <= 0 || !removeItem(player, Item(SoulWars.SOUL_FRAGMENT, n))) return false
        val enemy = team.other
        avatarLevel[enemy] = maxOf(1, avatarLevel.getValue(enemy) - n)
        animate(player, 827)
        sendMessage(player, "You offer $n soul fragment${if (n > 1) "s" else ""} to the obelisk. The ${enemy.avatarName} now needs Slayer level ${avatarLevel.getValue(enemy)}.")
        addActivity(player, ACTIVITY_ACT * n)
        return true
    }

    /** Bones buried in the team's base or a graveyard it holds: half the time its avatar's level goes up one. */
    fun buryBones(player: Player, item: Item): Boolean {
        val team = teamOf(player) ?: return false
        val inOwnGrave = Graveyard.values().any { graveOwner[it] == team && it.area.insideBorder(player.location) }
        if (!inOwnGrave && !team.base.insideBorder(player.location)) {
            sendMessage(player, "You can only bury these in your base or in a graveyard your team controls.")
            return false
        }
        if (!removeItem(player, Item(item.id, 1))) return false
        animate(player, 827)
        player.skills.incrementPrayerPoints(getStatLevel(player, Skills.PRAYER) / 2.0)
        addActivity(player, ACTIVITY_ACT)
        if (RandomFunction.random(2) == 0 && avatarLevel.getValue(team) < SoulWars.START_SLAYER_LEVEL) {
            avatarLevel[team] = avatarLevel.getValue(team) + 1
            sendMessage(player, "You bury the bones. Your avatar grows stronger: it now needs Slayer level ${avatarLevel.getValue(team)}.")
        } else sendMessage(player, "You bury the bones.")
        return true
    }

    /** An avatar killed: a point for the other side, and it rises again whole at the Slayer level it started with. */
    fun avatarDied(team: SoulWarsTeam) {
        avatarDeaths[team] = avatarDeaths.getValue(team) + 1
        avatarLevel[team] = SoulWars.START_SLAYER_LEVEL
        playing.values.flatten().forEach { sendMessage(it, "The ${team.avatarName} has been slain!") }
    }

    // ---- players ---------------------------------------------------------------------------------------------------

    fun addActivity(player: Player, n: Int) {
        if (teamOf(player) == null) return
        setAttribute(player, ACTIVITY, (activity(player) + n).coerceIn(0, ACTIVITY_MAX))
    }

    private fun playerTick(player: Player) {
        if (getAttribute(player, DIED, false) && !DeathTask.isDead(player) && teamOf(player)?.let { t -> respawnAreas(t).any { it.insideBorder(player.location) } } == true) {
            removeAttribute(player, DIED)
            ghost(player)
        }
        val until = getAttribute(player, GHOST_UNTIL, 0)
        if (until != 0 && until <= getWorldTicks()) unghost(player)
        if (isGhost(player)) return
        var bar = activity(player) - tickMs
        if (player.properties.combatPulse.isAttacking) bar += ACTIVITY_FIGHT
        setAttribute(player, ACTIVITY, bar.coerceIn(0, ACTIVITY_MAX))
        if (bar <= 0) {
            leave(player)
            setAttribute(player, BAN_UNTIL, GameClock.wallMillis() + SoulWars.KICK_BAN_MINUTES * 60_000L)
            sendMessage(player, "You have been removed from the game for inactivity. You may not join again for ${SoulWars.KICK_BAN_MINUTES} minutes.")
        }
    }

    private fun respawnAreas(team: SoulWarsTeam) = listOf(team.spawnRoom) + Graveyard.values().map { it.pen }

    /** Where [player] rises: the nearest graveyard their team holds, else their base (the wiki). */
    fun respawnFor(player: Player, team: SoulWarsTeam): Location {
        val held = Graveyard.values().filter { graveOwner[it] == team }
        val g = held.minByOrNull { it.pen.getRandomLoc().getDistance(player.location) }
        return platform.rl.Rolls.with(player) { (g?.pen ?: team.spawnRoom).randomWalkableLoc }
    }

    /**
     * A death in the game: the bones and fragments go to whoever did the most damage (one set of bones always), the
     * tables' supplies are gone, and the player rises as a ghost at [respawnFor].
     */
    fun died(player: Player, killer: Entity?) {
        val team = teamOf(player) ?: return
        val to = (killer as? Player)?.takeIf { teamOf(it) != null }
        val at = player.location
        val bones = 1 + amountInInventory(player, SoulWars.BONES)
        val fragments = amountInInventory(player, SoulWars.SOUL_FRAGMENT)
        stripGameItems(player)
        GroundItemManager.create(Item(SoulWars.BONES), at, to)
        repeat(bones - 1) { GroundItemManager.create(Item(SoulWars.BONES), at, to) }
        if (fragments > 0) GroundItemManager.create(Item(SoulWars.SOUL_FRAGMENT, fragments), at, to)
        player.properties.safeRespawn = respawnFor(player, team)
        setAttribute(player, DIED, true)
        wearCape(player, team)
        addActivity(player, ACTIVITY_DEATH)
    }

    /** 15 seconds a ghost: no fighting, no barriers (the wiki). */
    fun ghost(player: Player) {
        setAttribute(player, GHOST_UNTIL, getWorldTicks() + ghostTicks)
        player.appearance.transformNPC(SoulWars.GHOST)
    }

    private fun unghost(player: Player) {
        if (getAttribute(player, GHOST_UNTIL, 0) == 0) return
        removeAttribute(player, GHOST_UNTIL)
        player.appearance.transformNPC(-1)
    }

    /** Back in after a logout: the island's things are gone and they stand in the camp (a game holds nobody's place). */
    fun login(player: Player) {
        val inside = SoulWars.BATTLEFIELD.insideBorder(player.location) || SoulWarsTeam.values().any { it.waitingRoom.insideBorder(player.location) }
        if (!inside || teamOf(player) != null || waitingTeamOf(player) != null) return
        stripGameItems(player)
        player.equipment.removeAll(intArrayOf(SoulWars.BLUE_CAPE, SoulWars.RED_CAPE))
        player.location = SoulWars.CAMP.randomWalkableLoc
    }

    fun logout(player: Player) {
        if (teamOf(player) == null && waitingTeamOf(player) == null) return
        leave(player)
        player.equipment.removeAll(intArrayOf(SoulWars.BLUE_CAPE, SoulWars.RED_CAPE))
        player.location = SoulWars.CAMP.randomWalkableLoc
    }

    // ---- the overlay (808, rt4.AcademySoulWars) ---------------------------------------------------------------------

    /** The overlay's lines, by component: what the client draws. */
    fun overlayLines(player: Player): List<String> {
        fun owner(t: SoulWarsTeam?) = t?.teamName ?: ""
        val minutes = (ticksLeft + ticksPerMinute - 1) / ticksPerMinute
        val hp = { t: SoulWarsTeam -> avatars[t]?.let { it.skills.lifepoints * 100 / maxOf(1, it.skills.maximumLifepoints) } ?: 100 }
        return listOf(
            owner(graveOwner[Graveyard.WEST]), owner(obeliskOwner), owner(graveOwner[Graveyard.EAST]),
            "${avatarDeaths.getValue(SoulWarsTeam.BLUE)}", "${avatarDeaths.getValue(SoulWarsTeam.RED)}",
            "${avatarLevel.getValue(SoulWarsTeam.BLUE)}", "${avatarLevel.getValue(SoulWarsTeam.RED)}",
            "${hp(SoulWarsTeam.BLUE)}", "${hp(SoulWarsTeam.RED)}",
            if (running && teamOf(player) != null) "$minutes min" else if (running) "Game: $minutes min" else if (readyToStart()) "New game: $minutes min" else "Waiting for players",
            if (teamOf(player) != null) "${activity(player) * 100 / ACTIVITY_MAX}" else "",
            "${playing.getValue(SoulWarsTeam.BLUE).size + waiting.getValue(SoulWarsTeam.BLUE).size} / ${playing.getValue(SoulWarsTeam.RED).size + waiting.getValue(SoulWarsTeam.RED).size}",
        )
    }

    private fun refreshAll() = (playing.values.flatten() + waiting.values.flatten()).forEach { refresh(it) }

    /** Sends the overlay's changed lines only. */
    fun refresh(player: Player) {
        if (player.isArtificial) return
        val lines = overlayLines(player)
        val sent = getAttribute<MutableList<String>?>(player, SENT, null) ?: MutableList(lines.size) { "\u0000" }.also {
            openOverlay(player, SoulWars.OVERLAY)
            setAttribute(player, SENT, it)
        }
        for (i in lines.indices) if (sent[i] != lines[i]) { sendString(player, lines[i], SoulWars.OVERLAY, i); sent[i] = lines[i] }
    }

    /** The creatures on the field now (the tests'). */
    fun creatures(): List<NPC> = creatures.toList()

    /** For the tests: everything forgotten. */
    fun reset() {
        running = false
        (waiting.values + playing.values).forEach { it.clear() }
        clearField()
        deserters.clear()
        SoulWarsTeam.values().forEach { avatarLevel[it] = SoulWars.START_SLAYER_LEVEL; avatarDeaths[it] = 0 }
        ticksLeft = lobbyTicks
    }
}

/** The scanner wants a class with a public constructor: the world's ticks, logins and logouts to the game. */
class SoulWarsClock : TickListener, LoginListener, LogoutListener {
    override fun tick() = SoulWarsGame.tick()
    override fun login(player: Player) = SoulWarsGame.login(player)
    override fun logout(player: Player) = SoulWarsGame.logout(player)
}
