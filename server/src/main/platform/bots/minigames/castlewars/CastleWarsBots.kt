package platform.bots.minigames.castlewars

import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsTeam
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.Matching
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.RoleMix
import platform.bots.minigames.Scan
import platform.bots.minigames.pick
import kotlin.random.Random

/** The Castle Wars roles. */
enum class CwRole {
    /** goes for the enemy standard, carries it home and captures it; picks up a dropped one */
    RUNNER,
    /** holds its own standard's floor, fights whoever comes up, takes back its own standard */
    DEFENDER,
    /** barricades by its own castle, rocks for the catapult, explosives on enemy barricades, a toolkit for repairs */
    UTILITY,
    /** fights in the middle of the field: whoever is nearest, the enemy's runner first */
    PKER,
}

/**
 * Castle Wars bots ([CwBrains] plays them, [CwCalls] gives their team calls). Bots log in by the lobby bank while a
 * person is about and mill about the bank and the portals; when a person waits in a team's room, bots step through
 * the god portals until both rooms hold [perSide] (or match the bigger human side), and leave through the room's
 * portal if the people go before the game starts. As they go into the arena the bots become two even sides built around the
 * people in the game ([Matching]); the lobby's crowd is of every level.
 */
object CastleWarsBots : PopulationController("cw") {
    /** inside the lobby's walls: the columns x 2438 and 2446 hold tiles that are walkable and walled off, and a bot logged in on one never reached a portal */
    override val spawnArea = ZoneBorders(2439, 3083, 2445, 3094)
    private val LOBBY = ZoneBorders(2430, 3075, 2450, 3100)

    val ROLES = RoleMix(listOf(CwRole.RUNNER to 26, CwRole.DEFENDER to 30, CwRole.UTILITY to 16, CwRole.PKER to 28))
    private val AGGRESSION = mapOf(CwRole.PKER to 0.95, CwRole.DEFENDER to 0.85, CwRole.RUNNER to 0.4, CwRole.UTILITY to 0.5)
    /** the lobby crowd's combat-level bands, and a game's without people: centre and share */
    val BANDS = listOf(25 to 25, 45 to 40, 70 to 28, 90 to 7)

    private val portals = mapOf(CastleWarsTeam.SARADOMIN to Location(2438, 3096, 0), CastleWarsTeam.ZAMORAK to Location(2438, 3082, 0))

    override fun peopleAround() = people().any { LOBBY.insideBorder(it) || CastleWarsGame.teamOf(it) != null || CastleWarsGame.waitingTeamOf(it) != null }

    override fun newProfile(): BotProfile {
        val role = ROLES.next(bots.map { role(it) })
        return profile(role)
    }

    fun profile(role: CwRole): BotProfile {
        val centre = pick(BANDS) { it.second }.first
        val levels = HashMap(Levels.combat(centre + if (role == CwRole.PKER) 8 else 0, 12))
        levels[Skills.AGILITY] = Levels.around(centre, 15)
        levels[Skills.MINING] = Levels.around(centre - 5, 20)
        levels[Skills.THIEVING] = Levels.around(centre - 10, 20)
        val tier = Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)) + (if (Random.nextInt(4) == 0) -1 else 0)
        return BotProfile(role.name, levels, tier.coerceIn(1, 6), (AGGRESSION.getValue(role) + Random.nextDouble(-0.1, 0.1)).coerceIn(0.0, 1.0), Competence.roll())
    }

    /** The styles of a side built around people: about one in six a mage, one in four a ranger. */
    private val STYLES = RoleMix(listOf(Pvp.Style.MELEE to 58, Pvp.Style.RANGED to 26, Pvp.Style.MAGIC to 16))

    /** The player for [place] on either side of a game built around people, of combat level [combat]; a fighter's a little higher. */
    fun matched(place: Int, combat: Int, style: Pvp.Style): BotProfile {
        val role = ROLES.at(place)
        val levels = HashMap(Levels.build(minOf(combat + if (role == CwRole.PKER) 4 else 0, Levels.MAXED), Matching.lean(style)))
        val centre = Levels.centreFor(combat)
        for ((skill, less) in listOf(Skills.AGILITY to 0, Skills.MINING to 5, Skills.THIEVING to 10)) levels[skill] = if (Levels.maxed(place)) 99 else Levels.around(centre - less, 12)
        return BotProfile(role.name, levels, Matching.tier(levels, style), AGGRESSION.getValue(role), Competence.at(place, combat))
    }

    /**
     * [bot] as it goes into the game on [team]: refitted for the people in it, so both sides are the same row of players
     * around them, one replacing another in mid-game included. Everyone is on their way into the arena then, so nobody sees it.
     */
    private fun match(bot: MinigameBot, team: CastleWarsTeam) {
        val side = CastleWarsGame.playing.getValue(team)
        val people = CastleWarsGame.playing.values.flatten().filter { isPerson(it) }
        if (Matching.fit(bot, this, side.size, side.filter { isPerson(it) }, people, bots.filter { it.player in side }, STYLES, ::matched)) {
            bot.player.equipment.replace(Item(team.cloak), EquipmentContainer.SLOT_CAPE)
            CastleWarsGame.wearHood(bot.player, team)
        }
    }

    fun role(bot: MinigameBot) = CwRole.valueOf(bot.profile.role)

    override fun dress(bot: MinigameBot) {
        // one in six a mage (the ancients' ice spells held many a flag room), one in four a ranger, the rest melee
        val roll = Random.nextInt(100)
        val style = Matching.style(bot)
        val mage = if (style != null) style == Pvp.Style.MAGIC else roll < 16
        val ranged = if (style != null) style == Pvp.Style.RANGED else !mage && (roll < 40 || bot.level(Skills.RANGE) > bot.level(Skills.ATTACK) + 5 && Random.nextInt(3) == 0)
        val food = when (role(bot)) { CwRole.RUNNER -> 4; CwRole.DEFENDER -> 6; CwRole.PKER -> 8; CwRole.UTILITY -> 3 }
        // no helms or capes: the arena turns them away
        Gear.dress(bot.player, bot.profile.gearTier, ranged = ranged, helm = false, food = food, mage = mage)
        if (!platform.rl.Seats.rl(bot, key)) Gear.swaps(bot)
        bot.player.equipment.replace(null, EquipmentContainer.SLOT_CAPE) // the tier's cape comes off: the portal lets no cape in
        if (role(bot) == CwRole.UTILITY) bot.player.inventory.add(Item(590)) // a tinderbox, for the enemy's barricades and catapult
    }

    override fun committed(bot: MinigameBot): Boolean {
        val p = bot.player
        if (CastleWarsGame.teamOf(p) != null) return true
        return CastleWarsGame.waitingTeamOf(p) != null && (waitingPeople().isNotEmpty() || bot.side != null)
    }

    override fun inGame(bot: MinigameBot) = CastleWarsGame.teamOf(bot.player) != null

    private fun waitingPeople() = CastleWarsGame.waiting.values.flatten().filter { isPerson(it) }

    /** Bots per side when a person waits: two fifths of the population each, so a few stay in the lobby as its crowd. */
    fun perSide() = (MinigameBots.count(key) * 2 + 4) / 5

    override fun organise() {
        CwCalls.tick(bots, now)
        for (b in bots) {
            val team = CastleWarsGame.teamOf(b.player)
            val inGame = team != null
            if (team != null && b.memory["inGame"] != true) match(b, team)
            if (b.memory["inGame"] == true && !inGame) {
                b.gamesPlayed++
                Pvp.forget(b)
                b.memory.clear()
                if (Random.nextInt(3) == 0) b.say(listOf("gg", "gg wp", "ggs", "rematch?", "gf").random())
                // back from a game: one of the lobby's mixed crowd again
                refit(b, profile(role(b)))
            }
            b.memory["inGame"] = inGame
        }
        val waiting = waitingPeople()
        if (waiting.isEmpty()) {
            // a game being played with the sides uneven (a person joined it, or left): bots from the lobby go to the short
            // side's room, as many as it is short, and the game takes them in
            val sizes = CastleWarsTeam.values().associateWith { CastleWarsGame.playing.getValue(it).size }
            val short = CastleWarsTeam.values().minByOrNull { sizes.getValue(it) }!!
            val gap = if (CastleWarsGame.running) sizes.getValue(short.other) - sizes.getValue(short) else 0
            val free = bots.filter { CastleWarsGame.teamOf(it.player) == null }
            val going = free.filter { it.side == short }.take(gap)
            free.forEach { if (it !in going) it.side = null }
            free.filter { it.side == null && !it.retiring }.take(gap - going.size).forEach { it.side = short }
            return
        }
        val people = CastleWarsTeam.values().associateWith { t -> CastleWarsGame.waiting.getValue(t).count { isPerson(it) } }
        val wanted = botsWanted(people, perSide(), 50)
        for ((team, n) in wanted) {
            val mine = bots.filter { it.side == team && CastleWarsGame.teamOf(it.player) == null }
            if (mine.size < n) {
                val roles = mine.map { role(it) }.toMutableList()
                for (i in mine.size until n) {
                    val want = ROLES.next(roles)
                    val free = bots.filter { it.side == null && !it.retiring && CastleWarsGame.teamOf(it.player) == null }
                    val b = free.firstOrNull { role(it) == want } ?: free.firstOrNull() ?: break
                    b.side = team; roles.add(role(b))
                }
            } else if (mine.size > n) {
                mine.sortedBy { if (CastleWarsGame.waitingTeamOf(it.player) == null) 0 else 1 }.take(mine.size - n).forEach { it.side = null }
            }
        }
    }

    /** Ticks a bot sent to a side may take to get into its room before another goes in its place. */
    const val JOIN_TICKS = 100
    private const val JOINING = "cw:joinSince"
    private val refusedAt = HashMap<String, Int>()

    /** The portal turned [bot], one of these bots, away for [why]: logged at most once a bot in 500 ticks. */
    fun refused(bot: core.game.node.entity.player.Player, why: String) {
        val t = core.game.world.GameWorld.ticks
        if (t - (refusedAt[bot.username] ?: -500) < 500) return
        refusedAt[bot.username] = t
        core.api.log(this::class.java, core.tools.Log.WARN, "cw bot ${bot.username} refused at the portal: $why")
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val team = CastleWarsGame.teamOf(p)
        if (team != null) { if (CastleWarsGame.running) CwBrains.play(bot, team); return }
        // the lobby's crowd trades as every crowd does (A-5): its purse and goods come back out after a game
        if (bot.side == null && CastleWarsGame.waitingTeamOf(p) == null) {
            platform.bots.BotTrade.unstash(bot); platform.bots.BotTrade.enlist(bot)
            if (platform.bots.BotTrade.think(bot)) { bot.acted(); return }
        }
        if (!bot.ready() || bot.busy()) return
        bot.closeInterfaces()
        val waitingIn = CastleWarsGame.waitingTeamOf(p)
        val want = bot.side as? CastleWarsTeam
        if (waitingIn != null || want == null) bot.memory.remove(JOINING)
        when {
            waitingIn != null && waitingIn != want -> { bot.task = "leaving the waiting room"; leaveRoom(bot, waitingIn) }
            waitingIn == null && want != null -> {
                bot.task = "joining ${want.teamName}"
                val since = bot.memory.getOrPut(JOINING) { now } as Int
                // a bot that has not got in by now makes way for another (an update's drain turns everyone away: no churn then)
                if (now - since > JOIN_TICKS && !platform.live.Update.draining()) {
                    core.api.log(this::class.java, core.tools.Log.WARN, "cw bot ${p.username} sent to ${want.teamName} ${now - since} ticks ago is not in its room (at ${p.location}): it retires for another")
                    bot.memory.remove(JOINING); bot.side = null; bot.retiring = true; bot.acted(); return
                }
                platform.bots.BotTrade.stash(bot) // no coins or noted goods through the portal
                val portalId = if (want == CastleWarsTeam.SARADOMIN) CastleWars.joinSaradominTeamPortal else CastleWars.joinZamorakTeamPortal
                val portal = Scan.nearest(portals.getValue(want), 3, portalId) ?: Scenery(if (want == CastleWarsTeam.SARADOMIN) CastleWars.joinSaradominTeamPortal else CastleWars.joinZamorakTeamPortal, portals.getValue(want))
                bot.interact(portal, "Enter")
            }
            waitingIn != null -> {
                bot.task = "waiting for the game"
                if (now >= nextLine && Random.nextInt(6) == 0) { nextLine = now + Random.nextInt(8, 20); CwCalls.say(bot, WAITING_LINES.random()) }
                else bot.idleAround(p.location, 3)
            }
            bot.retiring -> {}
            else -> lobby(bot)
        }
        bot.acted()
    }

    // ---- the lobby's crowd ------------------------------------------------------------------------------------------

    private val LINES = listOf("sara or zammy?", "zammy ftw", "sara ftw", "join sara!", "join zammy", "anyone going sara?", "cw anyone?",
        "how long till next game?", "gl all", "need more on zammy", "need more on sara", "zammy always wins lol", "who's defending?",
        "i'll run flag", "def this time pls", "100 tickets to go", "need 1 more for my cape", "anyone got a ring of duelling?", "lol",
        "guthix portal is the way", "brb bank", "last game was close", "gg last game", "come on lets go")
    private val WAITING_LINES = listOf("gl all", "lets win this one", "who's running?", "i'll def", "rush their flag", "def our flag pls",
        "go go go", "sara!", "zammy!", "how long?", "we got this")
    /** Yes, cheer, wave, beckon, clap, dance, laugh, think. */
    private val EMOTES = intArrayOf(855, 862, 863, 864, 865, 866, 861, 857)
    private var nextLine = 0
    /** ticks a bot walks toward a lobby spot before it picks another */
    const val SPOT_TICKS = 40

    /** Where the crowd stands about: the bank, before each god's portal, and the Guthix one. */
    private val lobbySpots by lazy {
        listOfNotNull(CastleWars.lobbyBankArea.randomWalkableLoc, portals.getValue(CastleWarsTeam.SARADOMIN).transform(2, 0, 0),
            portals.getValue(CastleWarsTeam.ZAMORAK).transform(2, 0, 0), Scan.nearest(Location(2440, 3089, 0), 12, CastleWars.joinGuthixTeamPortal)?.location?.transform(1, 1, 0))
    }

    /** A bot with no side mills about as a 2009 lobby did: bank to portal and back, a line now and then, an emote. */
    private fun lobby(bot: MinigameBot) {
        val p = bot.player
        val spot = bot.memory["lobbySpot"] as? Location
        // a spot it has not reached after a while has no way to it (the lobby has walled-off tiles by the portals): four
        // bots stood a tile short of theirs for good
        val stale = spot != null && !bot.near(spot, 2) && now - (bot.memory["lobbySpotAt"] as? Int ?: now) > SPOT_TICKS
        // one there stands a minute or two before the next: a new spot every few seconds is pacing
        if (spot == null || stale || (bot.near(spot, 2) && Random.nextInt(40) == 0)) {
            bot.memory["lobbySpot"] = lobbySpots.random().transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0)
            bot.memory["lobbySpotAt"] = now
        }
        val at = bot.memory["lobbySpot"] as Location
        if (!bot.near(at, 2)) { bot.task = "walking about the lobby"; bot.walkTo(at); return }
        bot.task = "waiting in the lobby"
        when {
            now >= nextLine && Random.nextInt(4) == 0 -> { nextLine = now + Random.nextInt(6, 16); CwCalls.say(bot, LINES.random()) }
            Random.nextInt(25) == 0 -> p.animate(Animation(EMOTES.random()))
            else -> bot.idleAround(at, 1)
        }
    }

    /** The waiting room's own exit portal. */
    private fun leaveRoom(bot: MinigameBot, team: CastleWarsTeam) {
        val id = if (team == CastleWarsTeam.SARADOMIN) CastleWars.saradominLeaveLobbyPortal else CastleWars.zamorakLeaveLobbyPortal
        val room = team.waitingRoom
        val portal = Scan.objects(room.southWestX - 1, room.southWestY - 1, room.northEastX + 1, room.northEastY + 1, 0) { it.id == id }.firstOrNull()
        if (portal != null) bot.interact(portal, "Exit") else CastleWarsGame.leave(bot.player)
    }
}
