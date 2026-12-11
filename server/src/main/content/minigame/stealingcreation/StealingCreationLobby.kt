package content.minigame.stealingcreation

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.ticksPerMinute

/**
 * The Mystic's Camp: two fenced pens either side of the Head mystic, entered over a stile. Once both pens hold a team,
 * a countdown runs and the next game takes everyone waiting. Nothing may be carried in.
 */
object StealingCreationLobby : MapArea, TickListener, LoginListener, LogoutListener, InteractionListener {
    val blue = LinkedHashSet<Player>()
    val red = LinkedHashSet<Player>()
    /** ticks left until the next game starts; -1 while a team is short */
    var countdown = -1
    /** the newest game; [games] holds every one running (each is its own instance, so a second starts while one runs) */
    var game: StealingCreationGame? = null
    val games = LinkedHashSet<StealingCreationGame>()

    override fun defineAreaBorders() = arrayOf(StealingCreation.WEST_PEN, StealingCreation.EAST_PEN)

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        val west = StealingCreation.WEST_PEN.insideBorder(player)
        // a pen holds nothing from outside, whatever the way in (a stile checks; a login or a bot may land inside)
        StealingCreation.storeOwnItems(player)
        // already waiting: a step onto the fence line and back is not a new arrival
        if (!(if (west) blue else red).add(player)) return
        (if (west) red else blue).remove(player)
        sendMessage(player, "You join the ${if (west) "blue" else "red"} team's waiting area.")
        announce(player)
    }

    /**
     * Stepping over the zone's edge is not leaving the pen: the fence stands a tile or two outside the zone in places
     * (by the stiles and in the corners), and a walk through those tiles dropped the player from the team, stopped the
     * countdown and started it again on the way back. A player leaves by a stile, a logout or a teleport, which
     * [tick] sees as being clear of the pen.
     */
    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        if (logout || !nearPen(player)) { blue.remove(player); red.remove(player) }
    }

    /** Inside a pen or on its fence line: within two tiles of the zone, which stops short of the yard beyond the stiles. */
    private fun nearPen(player: Player): Boolean {
        val pen = if (player in blue) StealingCreation.WEST_PEN else if (player in red) StealingCreation.EAST_PEN else return false
        val l = player.location
        return l.z == 0 && l.x in pen.southWestX - 2..pen.northEastX + 2 && l.y in pen.southWestY - 2..pen.northEastY + 2
    }

    override fun logout(player: Player) {
        blue.remove(player); red.remove(player)
    }

    /**
     * Arena items never leave the arena: a login with no game running takes them (a logout normally has, but a restart
     * or a crash saves the player mid-game), and one saved in the arena wakes in the camp.
     */
    override fun login(player: Player) {
        if (StealingCreationGame.of(player) != null) return
        StealingCreation.stripArenaItems(player)
        StealingCreationFamiliars.dismiss(player)
        if (getAttribute(player, StealingCreation.IN_ARENA, false)) {
            removeAttribute(player, StealingCreation.IN_ARENA)
            StealingCreationGame.clearPlayerState(player)
            player.location = StealingCreation.CAMP_EXIT
        }
    }

    override fun defineListeners() {
        on(StealingCreation.WEST_STILES + StealingCreation.EAST_STILES, IntType.SCENERY, "climb-over") { player, node ->
            val stile = node as Scenery
            val pen = if (stile.id in StealingCreation.WEST_STILES) StealingCreation.WEST_PEN else StealingCreation.EAST_PEN
            if (GameWorld.settings?.enable_stealing_creation != true && !pen.insideBorder(player)) {
                sendMessage(player, "Stealing Creation is not open on this world yet.")
                return@on true
            }
            if (pen.insideBorder(player)) {
                climb(player, stile, outside(stile, pen))
                return@on true
            }
            if (platform.live.Update.refuse(player, "Stealing Creation games")) return@on true
            if (!player.inventory.isEmpty || !player.equipment.isEmpty) {
                sendMessage(player, "You cannot take anything into the game. The bank chest by the Head mystic will hold it for you.")
                return@on true
            }
            if (player.familiarManager.hasFamiliar()) {
                sendMessage(player, "You cannot take a familiar into the game.")
                return@on true
            }
            val team = if (pen === StealingCreation.WEST_PEN) blue else red
            // a bot never holds a place against a person (rule M4): a pen is full for a person only when it is full of
            // people; the bots over the limit are left behind by [start] and climb back out
            if ((if (player.isArtificial) team.size else team.count { !it.isArtificial }) >= StealingCreation.MAX_TEAM) {
                sendMessage(player, "That team is full.")
                return@on true
            }
            climb(player, stile, inside(stile, pen))
            return@on true
        }
        // each base's way out: leaves the game, strips the arena's items, back to the camp
        on(StealingCreationLayout.EXIT_PORTAL, IntType.SCENERY, "leave") { player, _ ->
            val game = StealingCreationGame.of(player) ?: return@on true
            sendMessage(player, "You leave the game.")
            game.leave(player, false)
            return@on true
        }
        on(StealingCreation.ENTRY_PORTAL, IntType.SCENERY, "enter") { player, _ ->
            sendMessage(player, "The portal is for players returning from the arena. Climb a stile to join a team.")
            return@on true
        }
    }

    private fun climb(player: Player, stile: Scenery, to: Location) {
        lock(player, 3)
        animate(player, 839)
        runTask(player, 2) { teleport(player, to) }
    }

    /** The tile just inside [pen] from [stile]: a stile is two tiles wide, 3131-3132 on the west pen, 3138-3139 on the east. */
    private fun inside(stile: Scenery, pen: ZoneBorders) = Location(if (pen === StealingCreation.WEST_PEN) stile.location.x - 1 else stile.location.x + 2, stile.location.y, 0)
    private fun outside(stile: Scenery, pen: ZoneBorders) = Location(if (pen === StealingCreation.WEST_PEN) stile.location.x + 2 else stile.location.x - 1, stile.location.y, 0)

    private fun announce(player: Player) {
        if (countdown > 0) sendMessage(player, "The game starts in ${(countdown + ticksPerMinute - 1) / ticksPerMinute} minute${if (countdown > ticksPerMinute) "s" else ""}.")
        else sendMessage(player, "${if (games.any { it.active }) "A game is in progress; another starts beside it when both teams are ready. " else ""}Blue team: ${blue.size}, red team: ${red.size}. ${if (solo()) "The game starts when anyone is waiting." else "Each team needs ${StealingCreation.MIN_TEAM} players to start."}")
    }

    /** 2009's ticks a minute (600 ms each): the RL kernel's game, twenty minutes of them (platform.rl.Sc's task). */
    const val TICKS_2009 = 100

    /** academy: the RL members' live check staged (platform.rl.Seats.staged, `rl_bots_sc_stage` on a measuring world): the
     *  countdown and the game counted in 2009's ticks, the game the policy trained on (2,000 ticks), whatever the world's
     *  tick (on the dev world's 100 ms, 3 minutes 20 seconds). */
    fun staged() = platform.rl.Seats.staged("sc")

    /** world.minigames_solo: one player waiting, on either team, is enough for a game (a solo test pass). */
    fun solo() = GameWorld.settings?.minigames_solo == true

    private fun ready() = if (solo()) blue.size + red.size >= 1 else blue.size >= StealingCreation.MIN_TEAM && red.size >= StealingCreation.MIN_TEAM

    override fun tick() {
        blue.removeIf { !it.isActive || !nearPen(it) }; red.removeIf { !it.isActive || !nearPen(it) }
        if (!ready()) {
            if (countdown != -1) { countdown = -1; (blue + red).forEach { sendMessage(it, "A team is short; the countdown has stopped.") } }
            return
        }
        if (countdown == -1) {
            countdown = StealingCreation.WAIT_MINUTES * if (staged()) TICKS_2009 else ticksPerMinute
            (blue + red).forEach { sendMessage(it, "${if (solo()) "A player is waiting." else "Both teams are ready."} The game starts in ${StealingCreation.WAIT_MINUTES} minutes.") }
            return
        }
        countdown--
        if (countdown > 0 && countdown % ticksPerMinute == 0) (blue + red).forEach { sendMessage(it, "The game starts in ${countdown / ticksPerMinute} minute${if (countdown > ticksPerMinute) "s" else ""}.") }
        if (countdown == 0) {
            // no new game while an update's countdown runs: the pens wait another minute
            if (platform.live.Update.draining()) { countdown = ticksPerMinute; return }
            countdown = -1
            start()
        }
    }

    /** Starts a game with whoever is in the pens. */
    fun start(): StealingCreationGame {
        // people first, then bots up to the team's size; a bot left over stays in its pen for the next game
        val teams = listOf(blue, red).map { pen -> pen.sortedBy { it.isArtificial }.take(StealingCreation.MAX_TEAM) }
        val g = StealingCreationGame(teams[0], teams[1])
        if (staged()) g.ticksLeft = StealingCreation.GAME_MINUTES * TICKS_2009
        blue.removeAll(teams[0].toSet()); red.removeAll(teams[1].toSet())
        game = g
        games.add(g)
        g.start()
        return g
    }
}

/**
 * What the class scanner loads: it instantiates content classes by their public constructor, which a Kotlin object
 * lacks, so this shell forwards the lobby's four content interfaces to the object (without it none of the lobby's
 * stiles, ticks, logouts or pen zones registered on world 8).
 */
class StealingCreationLobbyPlugin : MapArea by StealingCreationLobby, TickListener by StealingCreationLobby,
    LoginListener by StealingCreationLobby, LogoutListener by StealingCreationLobby, InteractionListener by StealingCreationLobby
