package platform.bots.minigames.castlewars

import content.data.skill.SkillingTool
import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsTeam
import content.minigame.castlewars.FlagState
import core.game.global.action.ClimbActionHandler
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.map.RegionManager
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Pvp
import platform.bots.minigames.Route
import platform.bots.minigames.Scan
import platform.bots.minigames.Tactics
import platform.rl.Castle

/**
 * The ways about Castle Wars the world's planner doesn't know: the river's stepping stones and the castles' side doors, the
 * tunnels with their rocks, and the walk along a castle's wall. Each is a string of clicks a player makes (Jump-to, Unlock,
 * Mine, Climb-down), taken one decision at a time; everything between them is [Route].
 */
internal object CwRoutes {
    /** Ticks a runner gives a way round before it goes by the front after all. */
    private const val PATIENCE = 160
    private const val SINCE = "roundSince"
    private fun patient(bot: MinigameBot) = bot.now - (bot.memory.getOrPut(SINCE) { bot.now } as Int) <= PATIENCE

    /** Back from a death: every way round is begun again. */
    fun forget(bot: MinigameBot) { for (k in listOf("way", SINCE, "stones", "under", "dig", "digs", WALL)) bot.memory.remove(k) }

    // ---- the stepping stones and the side door ----------------------------------------------------------------------

    /** The crossing [team] takes to the enemy's side door, its stones in the order they are jumped. */
    private fun crossing(team: CastleWarsTeam): List<Location> =
        (if (team == CastleWarsTeam.SARADOMIN) Castle.CROSSINGS[0] else Castle.CROSSINGS[1].reversed()).map { Location(it.first, it.second, 0) }
    /** The way across, north for Saradomin's team and south for Zamorak's. */
    private fun ahead(team: CastleWarsTeam) = if (team == CastleWarsTeam.SARADOMIN) 1 else -1
    /** The tile outside [castle]'s side door, and one inside it. */
    private fun doorstep(castle: CastleWarsTeam) = if (castle == CastleWarsTeam.SARADOMIN) Location(2414, 3073, 0) else Location(2386, 3134, 0)
    private fun behindDoor(castle: CastleWarsTeam) = if (castle == CastleWarsTeam.SARADOMIN) Location(2416, 3073, 0) else Location(2383, 3134, 0)
    private fun stone(at: Location): Scenery? = RegionManager.getObject(at.x, at.y, 0, CastleWars.cwSteppingStones)

    fun onStones(bot: MinigameBot, team: CastleWarsTeam) = bot.player.location in crossing(team)

    /** Round by the stones and in by the side door. True while the bot is on its way; false once inside, or it gives up. */
    fun stones(bot: MinigameBot, team: CastleWarsTeam): Boolean {
        val p = bot.player
        val enemy = team.other
        val stones = crossing(team)
        val on = stones.indexOf(p.location)
        if (on >= 0) {
            bot.task = "crossing the stepping stones"
            bot.memory["stones"] = "over"
            val next = stones.getOrNull(on + 1)
            if (next != null) stone(next)?.let { bot.interact(it, "jump-to") } else bot.walkTo(p.location.transform(0, 2 * ahead(team), 0))
            return true
        }
        if (enemy.castle.insideBorder(p.location.x, p.location.y) || !patient(bot)) return false
        if (bot.memory["stones"] != "over") {
            val first = stones.first()
            bot.task = "going round by the stepping stones"
            if (bot.near(first, 1)) stone(first)?.let { bot.interact(it, "jump-to") } else Route.go(bot, first.transform(0, -ahead(team), 0), 0)
            return true
        }
        bot.task = "slipping round to the side door"
        if (!bot.near(doorstep(enemy), 1)) { Route.go(bot, doorstep(enemy), 0); return true }
        val door = lockedDoor(enemy)
        if (door != null) { bot.task = "picking the side door's lock"; bot.interact(door, "Unlock") } else bot.walkTo(behindDoor(enemy))
        return true
    }

    /** [castle]'s side door while it is shut. */
    private fun lockedDoor(castle: CastleWarsTeam): Scenery? = Castle.SIDE_DOORS.getValue(castle).let {
        RegionManager.getObject(it.x, it.y, 0, if (castle == CastleWarsTeam.SARADOMIN) CastleWars.saradominSideDoor else CastleWars.zamorakSideDoor)
    }

    /** A guard near its own side door locks it again when it finds it open. */
    fun lockUp(bot: MinigameBot, team: CastleWarsTeam): Boolean {
        val at = Castle.SIDE_DOORS.getValue(team)
        if (!bot.near(at, 8) || lockedDoor(team) != null) return false
        val door = Scan.nearest(at, 1, CastleWars.sideDoorsOpen[if (team == CastleWarsTeam.SARADOMIN) 0 else 1]) ?: return false
        bot.task = "locking the side door"
        bot.interact(door, "Lock")
        return true
    }

    // ---- the tunnels --------------------------------------------------------------------------------------------------

    /** The two ways under the field, from Saradomin's ladder to Zamorak's: tiles a short walk apart. */
    private val UNDER = listOf(
        listOf(2430 to 9483, 2418 to 9483, 2406 to 9488, 2403 to 9494, 2400 to 9498, 2393 to 9501, 2388 to 9501, 2377 to 9506, 2371 to 9516, 2369 to 9524),
        listOf(2430 to 9483, 2424 to 9494, 2414 to 9501, 2408 to 9503, 2403 to 9507, 2400 to 9511, 2398 to 9517, 2389 to 9525, 2377 to 9527, 2369 to 9524))
        .map { way -> way.map { Location(it.first, it.second, 0) } }
    /** The mouths each way passes (their places in CastleWars.rockSites). */
    /** Goes at one mouth's rocks before a bot tries the other way. */
    private const val DIGS = 4
    private val MOUTHS = listOf(listOf(1, 0), listOf(2, 3))
    fun trapdoorStep(castle: CastleWarsTeam) = if (castle == CastleWarsTeam.SARADOMIN) Location(2430, 3083, 0) else Location(2369, 3126, 0)

    fun under(at: Location) = at.y > 9400

    private fun rocks(k: Int): Scenery? = RegionManager.getObject(CastleWars.rockSites[k])?.takeIf { it.id == CastleWars.tunnelRocks || it.id == CastleWars.tunnelRocksWeakened }
    fun canDig(bot: MinigameBot) = SkillingTool.getPickaxe(bot.player) != null || bot.player.inventory.contains(CastleWars.cwExplosivePotion, 1)
    /** A way with no rocks left standing in it. */
    private fun clearWay(): Int? = MOUTHS.indices.firstOrNull { w -> MOUTHS[w].all { rocks(it) == null } }

    /** Down the trapdoor of [castle], where it stands. True while on its way; false when it can't go. */
    fun descend(bot: MinigameBot, castle: CastleWarsTeam): Boolean {
        if (!patient(bot)) return false
        val step = trapdoorStep(castle)
        bot.task = "heading down to the tunnels"
        if (!bot.near(step, 0)) { Route.go(bot, step, 0); return true }
        val hatch = Castle.climbNear(bot.player) ?: return false
        return hatch.scenery()?.let { bot.interact(it, hatch.option) } == true
    }

    /** Whether the enemy's standard can go home underground: the way the bot came by, with no rocks across it. */
    fun homeUnderground(bot: MinigameBot, team: CastleWarsTeam) =
        bot.memory["way"] == CwWay.TUNNEL && team.other.castle.insideBorder(bot.player.location.x, bot.player.location.y) && clearWay() != null

    /**
     * A bot in the tunnels: along them toward the enemy's ladder, or its own when it carries a standard or has nothing to
     * clear rocks with, digging what is in the way. It fights whoever comes at it down there unless it carries.
     */
    fun tunnels(bot: MinigameBot, team: CastleWarsTeam) {
        val p = bot.player
        val carrying = CastleWarsGame.carrying(p) != null
        if (!carrying) {
            // someone on the far side of the rocks can't be got at: on with the digging
            (CwBrains.victim(bot) as? Player)?.let { if (Tactics.stalled(bot, it)) { bot.memory["digOn"] = bot.now + 40; p.properties.combatPulse.stop() } }
            val foes = if (bot.now < (bot.memory["digOn"] as? Int ?: 0)) emptyList() else CwBrains.enemiesNear(p.location, team, 7).filter { bot.canAttack(it) }
            if (foes.isNotEmpty()) { Pvp.choose(bot, foes)?.let { Pvp.engage(bot, it) }; return }
        }
        // its swings at the rocks run on by themselves; any click would end them
        val digging = bot.memory["dig"] as? Int
        if (digging != null && rocks(digging) != null && bot.now - (bot.memory["digAt"] as Int) < 16) { bot.task = "clearing the tunnel"; return }
        bot.memory.remove("dig")
        // the way it came by unless the other one is clear and this isn't, or its rocks won't give
        val old = bot.memory["under"] as? Int ?: (p.index and 1)
        val digs = bot.memory["digs"] as? Int ?: 0
        val w = if (MOUTHS[old].all { rocks(it) == null }) old else (if (carrying || digs > DIGS || !canDig(bot)) clearWay() else null) ?: if (digs > DIGS) 1 - old else old
        if (w != old) bot.memory.remove("digs")
        bot.memory["under"] = w
        val back = carrying || (!canDig(bot) && MOUTHS[w].any { rocks(it) != null })
        val way = if ((if (back) team else team.other) == CastleWarsTeam.ZAMORAK) UNDER[w] else UNDER[w].reversed()
        bot.task = if (back) "coming back through the tunnels" else "going through the tunnels"
        if (bot.near(way.last(), 1)) { Castle.climbNear(p)?.let { l -> l.scenery()?.let { bot.interact(it, l.option) } }; return }
        // rocks a few steps on: a potion where it has one, else the pickaxe
        val block = MOUTHS[w].mapNotNull { k -> rocks(k)?.let { k to it } }.firstOrNull { bot.near(it.second.location, 6) }
        if (block != null && canDig(bot)) {
            bot.task = "clearing the tunnel"
            if (p.inventory.contains(CastleWars.cwExplosivePotion, 1)) { bot.useItemOn(CastleWars.cwExplosivePotion, block.second); return }
            bot.memory["digs"] = digs + 1
            bot.memory["dig"] = block.first; bot.memory["digAt"] = bot.now
            bot.interact(block.second, "Mine")
            return
        }
        val here = way.indices.minByOrNull { way[it].getDistance(p.location) }!!
        bot.walkTo(way[minOf(here + 1, way.lastIndex)])
    }

    // ---- the wall ---------------------------------------------------------------------------------------------------

    /** The foot of the steps up [team]'s wall, the head of them on it, and the place on it over the gate. */
    private fun foot(team: CastleWarsTeam) = if (team == CastleWarsTeam.SARADOMIN) Location(2417, 3078, 0) else Location(2382, 3129, 0)
    private fun head(team: CastleWarsTeam) = if (team == CastleWarsTeam.SARADOMIN) Location(2416, 3075, 0) else Location(2383, 3132, 0)
    private fun parapet(team: CastleWarsTeam) = if (team == CastleWarsTeam.SARADOMIN) Location(2421, 3088, 0) else Location(2378, 3119, 0)
    private const val WALL = "wall"
    /** Ticks an archer keeps the wall with nobody to shoot at. */
    private const val WALL_QUIET = 60

    fun onWall(bot: MinigameBot) = bot.memory[WALL] == true

    /** Up onto its own wall. False when it can't get there. */
    fun mount(bot: MinigameBot, team: CastleWarsTeam): Boolean {
        bot.task = "going up on the wall"
        if (!bot.near(foot(team), 1)) { Route.go(bot, foot(team), 0); return true }
        val up = Castle.climbNear(bot.player)?.takeIf { it.option == "climb-up" } ?: return false
        if (up.scenery()?.let { bot.interact(it, up.option) } != true) return false
        bot.memory[WALL] = true; bot.memory["wallAt"] = bot.now
        return true
    }

    /** A bot on the wall shoots down at who comes, and climbs down when nobody does or its standard is gone. */
    fun wall(bot: MinigameBot, team: CastleWarsTeam) {
        val called = CastleWarsGame.flagState.getValue(team) != FlagState.SAFE
        val foes = CwBrains.enemiesNear(bot.player.location, team, 10).filter { bot.canAttack(it) }
        if (foes.isNotEmpty() && !called) {
            bot.memory["wallAt"] = bot.now
            Pvp.choose(bot, foes)?.let { Pvp.engage(bot, it) }
            bot.task = "shooting from the wall"
            return
        }
        if (!called && bot.now - (bot.memory["wallAt"] as? Int ?: 0) < WALL_QUIET) {
            bot.task = "watching from the wall"
            if (bot.near(parapet(team), 2)) bot.idleAround(parapet(team), 2) else bot.walkTo(parapet(team))
            return
        }
        bot.task = "coming down off the wall"
        if (!bot.near(head(team), 1)) {
            val end = Pathfinder.find(bot.player, head(team), true, Pathfinder.SMART).points.peekLast()
            // no way to the steps' top: a fight broke into its climb, and it is still at their foot
            if (end == null || !head(team).equals(end.x, end.y, 0)) { bot.memory.remove(WALL); return }
            bot.walkTo(head(team))
            return
        }
        val down = Castle.climbNear(bot.player)
        if (down?.option != "climb-down") { bot.memory.remove(WALL); return }
        // the click's own walk to the steps finds no way from this side of them
        down.scenery()?.let { ClimbActionHandler.climbLadder(bot.player, it, down.option) }
        bot.memory.remove(WALL); bot.memory["wallPost"] = false
    }
}
