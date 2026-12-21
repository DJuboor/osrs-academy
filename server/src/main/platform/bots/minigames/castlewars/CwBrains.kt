package platform.bots.minigames.castlewars

import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsTeam
import content.minigame.castlewars.FlagState
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import platform.bots.minigames.Gear
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Pvp
import platform.bots.minigames.Route
import platform.bots.minigames.Scan
import kotlin.random.Random

/**
 * How each [CwRole] plays Castle Wars, with the arena's own clicks: Pass on the energy barrier out of the respawn
 * room, Capture on a standard, Take on a dropped one, the supply tables' Take options, Set-up on a barricade, a
 * tinderbox or an explosive potion used on an enemy barricade, Attack and Eat. Getting about the castles' floors and
 * doors is [Route], the world planner's walk.
 *
 * Every role, before its own job, does what a 2009 player did without thinking: fights back when hit, swings at an
 * enemy who comes close, runs down whoever carries its team's standard, and closes in around a teammate carrying the
 * enemy's standard home. Defenders hold the standard's room and the castle's stairs; runners gather at their gate and
 * push in a group; fighters roam the middle of the field and both gates.
 */
object CwBrains {
    fun play(bot: MinigameBot, team: CastleWarsTeam) {
        val p = bot.player
        if (!bot.ready()) return
        if (Pvp.sustain(bot, *Gear.FOOD) || (bot.hp < bot.maxHp * bot.profile.competence.eatAt && bandage(bot))) { bot.acted(); return }
        // prayers against whoever is on it, by its skill (off again when nobody is)
        Pvp.pray(bot, attackerOf(bot, team))
        // a standard on the move is everyone's business: break off whatever else to chase it or guard it
        val urgent = thief(team) != null || escorting(team) != null || CastleWarsGame.carrying(p) != null || CastleWarsGame.flagState.values.any { it == FlagState.DROPPED }
        // a fight is not "busy": the bot keeps deciding through it (whom to hit, who has come into the castle)
        if (bot.busy() && !Route.travelling(bot) && !urgent && !bot.fighting()) return
        bot.closeInterfaces()
        if (!urgent && bot.fumble()) return
        if (team.respawnRoom.insideBorder(p.location)) { leaveRespawnRoom(bot, team); bot.acted(); return }
        if (breakThrough(bot, team) || instincts(bot, team)) { bot.acted(); return }
        when (CastleWarsBots.role(bot)) {
            CwRole.RUNNER -> runner(bot, team)
            CwRole.DEFENDER -> defender(bot, team)
            CwRole.UTILITY -> utility(bot, team)
            CwRole.PKER -> pker(bot, team)
        }
        bot.acted()
    }

    // ---- what every role does first ---------------------------------------------------------------------------------

    /** The thief: an enemy holding [team]'s standard. */
    fun thief(team: CastleWarsTeam): Player? = CastleWarsGame.flagCarrier[team]?.takeIf { CastleWarsGame.teamOf(it) == team.other }

    /** A teammate (bot or person) carrying the enemy's standard. */
    fun escorting(team: CastleWarsTeam): Player? = CastleWarsGame.flagCarrier[team.other]?.takeIf { CastleWarsGame.teamOf(it) == team }

    /**
     * An enemy barricade the bot has come to a stop against is hit down: the planner walks as if barricades weren't
     * there, and a carrier with one across the one-tile passage in Zamorak's castle stood behind it for the rest of the
     * game. A bot fighting a player keeps to that fight unless it carries a standard.
     */
    private fun breakThrough(bot: MinigameBot, team: CastleWarsTeam): Boolean {
        val p = bot.player
        val barricade = enemyBarricadeNear(p.location, 2, team)?.takeIf { bot.near(it.location, 1) } ?: return false
        if (victim(bot) !== barricade) {
            if (p.walkingQueue.isMoving || (victim(bot) is Player && CastleWarsGame.carrying(p) == null)) return false
            if (p.inventory.contains(CastleWars.cwExplosivePotion, 1) && bot.useItemOn(CastleWars.cwExplosivePotion, barricade)) {
                bot.task = "blowing up a barricade"
                return true
            }
            if (barricade.id != CastleWars.burningBarricade && p.inventory.contains(590, 1) && bot.useItemOn(590, barricade)) {
                bot.task = "lighting a barricade"
                return true
            }
            bot.attack(barricade)
        }
        bot.task = "breaking down a barricade"
        return true
    }

    /** True when the bot did something here and its role should wait. */
    internal fun instincts(bot: MinigameBot, team: CastleWarsTeam): Boolean {
        val p = bot.player
        val carrying = CastleWarsGame.carrying(p)
        // our own standard in hand (picked up off the field): walking into the castle puts it back
        if (carrying == team) { bot.task = "bringing our standard home"; Route.go(bot, team.standLocation, 6); return true }
        // theirs in hand, whatever the bot's role: home with it (a fighter who picked it up off the field fought on with
        // it in hand for the rest of the game)
        if (carrying != null) { carryHome(bot, team); return true }
        // Two close escorts stay with the runner even when both standards are out.
        val runner = escorting(team)
        val escorts = if (runner == null) emptyList() else CastleWarsBots.bots.asSequence()
            .filter { it.player !== runner && it.player.isActive && it.hp > 0 && !team.respawnRoom.insideBorder(it.player.location) &&
                CastleWarsGame.teamOf(it.player) == team &&
                it.player.location.z == runner.location.z && it.near(runner.location, 14) }
            .sortedBy { it.player.location.getDistance(runner.location) }.take(2).toList()
        if (bot in escorts && runner != null) {
            val threat = enemiesNear(runner.location, team, 7).firstOrNull { bot.near(it.location, 10) }
            if (threat != null) engage(bot, threat)
            else follow(bot, runner, if (escorts.first() === bot) 2 else 4)
            bot.task = "covering ${runner.username}"
            return true
        }
        // the thief, run down from anywhere: every floor, the tunnels, the other castle
        thief(team)?.let { bot.task = "chasing ${it.username} for our standard"; hunt(bot, it); return true }
        // a standard on the ground, wherever it fell: ours is fetched by our defenders and runners (and anyone of ours
        // near it), theirs carried on by our runners and whoever of ours is near. Left where it lay (out of sight of
        // everyone's fifteen tiles) it stopped both teams' runners for the rest of the game.
        val role = CastleWarsBots.role(bot)
        for (flagTeam in CastleWarsTeam.values()) {
            val at = CastleWarsGame.droppedAt(flagTeam) ?: continue
            val close = at.z == p.location.z && bot.near(at, 15)
            if (!close && role != CwRole.RUNNER && !(flagTeam == team && role == CwRole.DEFENDER)) continue
            // Leave a nearby teammate the pickup. Stop the other team from getting it back.
            if (close && allies(bot, team).any { it.near(at, 2) && !bot.near(at, 1) }) {
                enemiesNear(at, team, 8).firstOrNull { bot.near(it.location, 10) }?.let {
                    bot.task = "covering the dropped standard"
                    engage(bot, it)
                    return true
                }
            }
            val obj = Scan.objects(at.x, at.y, at.x, at.y, at.z) { it.id == flagTeam.droppedFlag }.firstOrNull() ?: continue
            bot.task = if (flagTeam == team) "fetching our standard" else "taking the dropped ${flagTeam.teamName} standard"
            if (bot.near(at, 1)) bot.interact(obj, "Take") else Route.go(bot, at, 1)
            return true
        }
        // an enemy inside our castle, on any floor: the defenders go for them wherever they are (up the stairs, down
        // the ladders), and anyone else of ours who is near enough to hear the shout joins in. Nobody strolls about our base.
        val intruder = intruders(team).minByOrNull { it.location.getDistance(p.location) + Math.abs(it.location.z - p.location.z) * 12 }
        if (intruder != null && (role == CwRole.DEFENDER || (role != CwRole.RUNNER && intruder.location.withinDistance(p.location, 30)))) {
            if (victim(bot) !== intruder && Random.nextInt(6) == 0) CwCalls.say(bot, listOf("Enemy in our base!", "Defend!", "Def the flag!", "They're on the stairs!", "Help defend!", "Kill ${intruder.username}!").random())
            // the pile: everyone of ours on the same intruder, unless a better fighter sees one nearer death
            val here = intruders(team).filter { it.location.z == p.location.z && it.location.withinDistance(p.location, 12) && bot.canAttack(it) }
            val pick = Pvp.choose(bot, here, allies(bot, team)) ?: intruder
            bot.task = "defending the castle from ${pick.username}"
            hunt(bot, pick)
            return true
        }
        // a runner on its push runs on, past whoever swings at it: a push that stops to trade blows at the gate dies
        // there (the fighters and its escort do the fighting), and a game of such pushes ended without a capture
        if (role == CwRole.RUNNER && bot.memory["phase"] == "push" && CastleWarsGame.flagState[team.other] == FlagState.SAFE) {
            if (victim(bot) != null) p.properties.combatPulse.stop()
            return false
        }
        // otherwise: whoever is hitting us gets hit back, and an enemy close by gets a swing (how close depends on the
        // role). Whom, of several, is the bot's skill: the nearest, its attacker, or the one its team is piling.
        val notice = when (role) { CwRole.PKER -> 10; CwRole.DEFENDER -> 7; CwRole.UTILITY -> 4; CwRole.RUNNER -> 3 }
        val on = attackerOf(bot, team)
        val foes = (enemiesNear(p.location, team, notice) + listOfNotNull(on)).distinct().filter { bot.canAttack(it) }
        if (foes.isEmpty()) return false
        val current = victim(bot) as? Player
        if (current == null && on == null && Random.nextDouble() >= 0.4 + bot.profile.aggression * 0.6) return false
        val pick = Pvp.choose(bot, foes, allies(bot, team)) ?: return false
        // the less skilled stay on whoever they are already hitting
        if (current != null && pick !== current && bot.profile.competence.ordinal < Competence.SKILLED.ordinal) return true
        engage(bot, pick)
        return true
    }

    /** Enemies inside [team]'s castle walls, any floor, not counting their own side's dead in limbo. */
    fun intruders(team: CastleWarsTeam): List<Player> = CastleWarsGame.playing.getValue(team.other)
        .filter { it.isActive && team.castle.insideBorder(it.location.x, it.location.y) && !team.respawnRoom.insideBorder(it.location) }

    /** The bots of [team] about [bot]: whose targets a skilled bot joins. */
    private fun allies(bot: MinigameBot, team: CastleWarsTeam): List<MinigameBot> =
        CastleWarsBots.bots.filter { it !== bot && CastleWarsGame.teamOf(it.player) == team && it.player.location.withinDistance(bot.player.location, 14) }

    /** Out through the energy barrier: the respawn room's only way to the castle, which the planner doesn't know. */
    private fun leaveRespawnRoom(bot: MinigameBot, team: CastleWarsTeam) {
        val p = bot.player
        // nothing to eat: a few bandages from the room's table on the way out
        if (Gear.FOOD.none { p.inventory.contains(it, 1) } && !p.inventory.contains(CastleWars.cwBandages, 1) && bot.memory["bandaged"] != true) {
            supplyTable(team, CastleWars.cwBandages)?.let { bot.memory["bandaged"] = true; bot.task = "taking bandages"; bot.interact(it, "Take-4"); return }
        }
        bot.memory.remove("bandaged")
        val r = team.respawnRoom
        val barrierId = if (team == CastleWarsTeam.SARADOMIN) CastleWars.saradominEnergyBarrier else CastleWars.zamorakEnergyBarrier
        val barrier = Scan.objects(r.southWestX - 1, r.southWestY - 1, r.northEastX + 1, r.northEastY + 1, p.location.z) { it.id == barrierId }
            .minByOrNull { it.location.getDistance(p.location) } ?: return
        bot.task = "out of the respawn room"
        bot.interact(barrier, "Pass")
        bot.memory.remove("resupply")
        bot.memory.remove("rallySince")
        bot.memory.remove("phase") // back from a death: the runner gathers again
    }

    /** The enemy's standard home: captured once our own is on its stand, else the bot holds the stand and fights. */
    private fun carryHome(bot: MinigameBot, team: CastleWarsTeam) {
        bot.task = "carrying the ${team.other.teamName} standard home"
        if (near(bot, team.standLocation)) {
            if (CastleWarsGame.flagState[team] == FlagState.SAFE) standAt(team)?.let { bot.interact(it, "Capture") }
            else enemiesNear(bot.player.location, team, 4).firstOrNull()?.let { engage(bot, it) }
            return
        }
        // a carrier doesn't stop to trade blows: it runs, and its escort does the fighting
        if (victim(bot) != null) bot.player.properties.combatPulse.stop()
        Route.go(bot, team.standLocation, 1)
    }

    // ---- roles ------------------------------------------------------------------------------------------------------

    private fun runner(bot: MinigameBot, team: CastleWarsTeam) {
        val enemy = team.other
        if (CastleWarsGame.flagState[enemy] != FlagState.SAFE) return pker(bot, team)
        if (near(bot, enemy.standLocation)) { bot.task = "taking the ${enemy.teamName} standard"; standAt(enemy)?.let { bot.interact(it, "Capture") }; return }
        // On the way out take a way through the enemy gate. Never spend a life clicking a blocked table.
        if (bot.memory["phase"] != "push" && team.castle.insideBorder(bot.player.location.x, bot.player.location.y) &&
            bot.player.location.z == 0 && !bot.player.inventory.isFull && !bot.player.inventory.contains(CastleWars.cwExplosivePotion, 1)) {
            val since = bot.memory.getOrPut("resupply") { bot.now } as Int
            if (bot.now - since < 12) supplyTable(team, CastleWars.cwExplosivePotion)?.let { table ->
                bot.task = "taking an explosive for the gate"
                if (bot.near(table.location, 1)) bot.interact(table, "take-from") else Route.go(bot, table.location, 1)
                return
            }
        }
        // attackers go in groups: gather outside our gate until a few have come, then push together
        if (bot.memory["phase"] != "push") {
            val rally = bot.memory.getOrPut("rally") { rallyPoint(team) } as Location
            if (!bot.near(rally, 4)) { bot.task = "gathering at the gate"; return Route.go(bot, rally, 2) }
            val since = bot.memory.getOrPut("rallySince") { bot.now } as Int
            val group = attackersNear(team, rally, 7)
            if (group < 2 && bot.now - since < 6 + (bot.player.index and 7)) { bot.task = "waiting for the group ($group)"; bot.idleAround(rally, 2); return }
            bot.memory["phase"] = "push"
            bot.memory.remove("rallySince"); bot.memory.remove("rally")
            if (Random.nextInt(3) == 0) CwCalls.say(bot, listOf("Go go go!", "Push!", "Attack!", "Charge!", "With me!", "To their flag!").random())
        }
        bot.task = "pushing for the ${enemy.teamName} standard"
        Route.go(bot, enemy.standLocation, 1)
    }

    private fun defender(bot: MinigameBot, team: CastleWarsTeam) {
        val p = bot.player
        val post = bot.memory.getOrPut("post") { post(team) } as Location
        // anyone inside our walls is fair game, and further off for the keen ones
        enemiesNear(p.location, team, (6 + bot.profile.aggression * 8).toInt()).firstOrNull { team.castle.insideBorder(it.location) }?.let {
            if (Random.nextInt(4) == 0) CwCalls.say(bot, listOf("Enemy in our base!", "Defend!", "Def the flag!", "They're on the stairs!", "Help defend!").random())
            engage(bot, it); return
        }
        if (!near(bot, post, 3)) { bot.task = "back to my post"; return Route.go(bot, post, 2) }
        bot.task = if (post.z == team.standLocation.z) "guarding the standard" else "holding the stairs"
        bot.idleAround(post, 2)
    }

    internal fun utility(bot: MinigameBot, team: CastleWarsTeam) {
        val p = bot.player
        val job = bot.memory.getOrPut("job") { listOf("barricades", "barricades", "explosives", "repair", "catapult", "catapult").random() } as String
        val wantItem = when (job) { "barricades" -> CastleWars.cwBarricade; "explosives" -> CastleWars.cwExplosivePotion; "catapult" -> CastleWars.cwRock; else -> CastleWars.cwToolkit }
        val count = p.inventory.getAmount(wantItem)
        // one take a tick (a second click in the same tick replaces the first) until it holds its load or has no room
        if (count >= (if (wantItem == CastleWars.cwToolkit) 1 else 3) || p.inventory.isFull) bot.memory["stocked"] = true
        if (bot.memory["stocked"] != true) {
            val table = supplyTable(team, wantItem) ?: return pker(bot, team)
            bot.task = "taking $job from the table"
            if (near(bot, table.location, 1)) { bot.interact(table, "take-from"); return }
            return Route.go(bot, table.location, 1)
        }
        if (count == 0) { bot.memory.remove("stocked"); bot.memory.remove("job"); return pker(bot, team) }
        // a tinderbox for the enemy's barricades on the way
        if (p.inventory.contains(590, 1)) enemyBarricadeNear(p.location, 3, team)?.let { bot.useItemOn(590, it); return }
        when (wantItem) {
            CastleWars.cwBarricade -> {
                val spot = bot.memory.getOrPut("spot") { gate(team).transform(Random.nextInt(-4, 5), Random.nextInt(-4, 5), 0) } as Location
                if (!near(bot, spot, 1)) { bot.task = "setting up barricades"; return Route.go(bot, spot, 0) }
                bot.task = "setting up a barricade"
                bot.interact(p.inventory.get(p.inventory.getSlot(Item(wantItem))), "Set-up")
                bot.memory.remove("spot")
            }
            CastleWars.cwRock -> {
                // the catapult: rocks onto wherever the other team is thickest out in the open
                val catapult = Scan.objects(team.catapult.x - 2, team.catapult.y - 2, team.catapult.x + 2, team.catapult.y + 2, 0) { it.id in CastleWars.catapults }.firstOrNull()
                    ?: run { bot.memory.remove("job"); return defender(bot, team) }
                if (!near(bot, catapult.location, 2)) { bot.task = "going to the catapult"; return Route.go(bot, catapult.location, 2) }
                bot.task = "manning the catapult"
                if (bot.now < (bot.memory["nextShot"] as? Int ?: 0)) return
                val outside = CastleWarsGame.playing.getValue(team.other).filter { it.isActive && it.location.z == 0 && !team.other.castle.insideBorder(it.location.x, it.location.y) && !it.location.withinDistance(catapult.location, 8) }
                val aim = outside.maxByOrNull { o -> outside.count { it.location.withinDistance(o.location, 2) } } ?: return
                // a novice's aim is a few squares off; the pad is two tiles a step
                val off = (3 - bot.profile.competence.ordinal).coerceAtLeast(0)
                val at = aim.location.transform(Random.nextInt(-off, off + 1) * 2, Random.nextInt(-off, off + 1) * 2, 0)
                val (x, y) = if (team == CastleWarsTeam.SARADOMIN) (at.x - 2369) / 2 to (at.y - 3073) / 2 else (2430 - at.x) / 2 to (3134 - at.y) / 2
                if (p.inventory.remove(Item(CastleWars.cwRock))) {
                    p.faceLocation(catapult.location)
                    content.minigame.castlewars.CastleWarsCatapult.fire(p, team, catapult.location, x.coerceIn(0, 30), y.coerceIn(0, 30))
                    bot.memory["nextShot"] = bot.now + Random.nextInt(6, 14)
                }
            }
            CastleWars.cwExplosivePotion -> {
                val target = enemyBarricadeNear(p.location, 20, team) ?: return Route.go(bot, gate(team.other), 6)
                bot.task = "blowing up a barricade"
                bot.useItemOn(wantItem, target)
            }
            else -> {
                val broken = catapultBroken(team)
                if (broken != null) { bot.task = "repairing the catapult"; bot.useItemOn(wantItem, broken) } else defender(bot, team)
            }
        }
    }

    /** The field: the middle, our gate and theirs, where the fighting is. */
    private fun pker(bot: MinigameBot, team: CastleWarsTeam) {
        val p = bot.player
        if (bot.fighting() && victim(bot) != null) return
        val target = enemiesNear(p.location, team, (10 + bot.profile.aggression * 10).toInt()).firstOrNull()
        if (target != null) return engage(bot, target)
        val spot = bot.memory["patrol"] as? Location
        if (spot == null || bot.near(spot, 3)) {
            bot.memory["patrol"] = when (Random.nextInt(5)) {
                0, 1 -> Location(2400 + Random.nextInt(-8, 9), 3103 + Random.nextInt(-8, 9), 0)
                2, 3 -> gate(team.other).transform(Random.nextInt(-5, 6), Random.nextInt(-5, 6), 0)
                else -> gate(team).transform(Random.nextInt(-5, 6), Random.nextInt(-5, 6), 0)
            }
            if (spot != null) { bot.task = "looking for a fight"; return bot.idleAround(p.location, 2) }
        }
        bot.task = "looking for a fight"
        Route.go(bot, bot.memory["patrol"] as Location, 3)
    }

    // ---- fighting and chasing ---------------------------------------------------------------------------------------

    /** Who the bot is swinging at now, if anyone. */
    fun victim(bot: MinigameBot): Entity? = bot.player.properties.combatPulse.let { if (it.isAttacking) it.getVictim() else null }

    /** Attacks [target] unless already on it; a target the zone won't allow yet is walked up to instead. */
    private fun engage(bot: MinigameBot, target: Player) {
        if (victim(bot) === target && Pvp.kit(bot) != Pvp.Style.MAGIC) return
        if (bot.canAttack(target)) Pvp.engage(bot, target) else follow(bot, target, 1)
    }

    /**
     * Runs [target] down wherever it goes. On its floor and close, the attack's own follow keeps up; on another floor
     * the planner's walk takes the stairs, ladders and tunnels after it. The goal moves only when the target has moved
     * well away from it or changed floor, so a trip isn't thrown away (half-way up a staircase) every time the target steps.
     */
    private fun hunt(bot: MinigameBot, target: Player) {
        if (bot.near(target.location, 12)) {
            if (bot.canAttack(target) && target.location.z == bot.player.location.z) { engage(bot, target); bot.memory.remove("chase"); return }
        }
        follow(bot, target, 2)
    }

    /** Heads for [target]'s spot with a sticky goal (see [hunt]). */
    private fun follow(bot: MinigameBot, target: Player, reach: Int) {
        val at = target.location
        val old = bot.memory["chase"] as? Location
        // a new goal when the target has left the old one behind (or the bot got there and the target didn't stay)
        val goal = if (old == null || old.z != at.z || !old.withinDistance(at, 5) || bot.near(old, reach)) Location(at.x, at.y, at.z) else old
        bot.memory["chase"] = goal
        Route.go(bot, goal, reach)
    }

    /** An enemy whose attack is on this bot. */
    private fun attackerOf(bot: MinigameBot, team: CastleWarsTeam): Player? =
        enemiesNear(bot.player.location, team, 10).firstOrNull { it.properties.combatPulse.isAttacking && it.properties.combatPulse.getVictim() === bot.player }

    /** Enemies on [at]'s floor within [range], nearest first; none in their own respawn room, where nobody can reach. */
    fun enemiesNear(at: Location, team: CastleWarsTeam, range: Int): List<Player> =
        CastleWarsGame.playing.getValue(team.other)
            .filter { it.isActive && it.location.z == at.z && it.location.withinDistance(at, range) && !team.other.respawnRoom.insideBorder(it.location) }
            .sortedBy { it.location.getDistance(at) }

    /** Our runners and fighters (and people) within [r] of [at]. */
    private fun attackersNear(team: CastleWarsTeam, at: Location, r: Int): Int = CastleWarsGame.playing.getValue(team).count { pl ->
        pl.isActive && pl.location.z == at.z && pl.location.withinDistance(at, r) &&
            CastleWarsBots.bots.firstOrNull { it.player === pl }?.let { CastleWarsBots.role(it) in setOf(CwRole.RUNNER, CwRole.PKER) } != false
    }

    // ---- the arena --------------------------------------------------------------------------------------------------

    private fun near(bot: MinigameBot, loc: Location, d: Int = 1) = bot.near(loc, d)

    private fun standAt(team: CastleWarsTeam): Scenery? {
        val l = team.standLocation
        return Scan.objects(l.x, l.y, l.x, l.y, l.z) { it.id == team.stand || it.id == team.emptyStand }.firstOrNull()
    }

    /** The middle of the castle's gate, outside, on the ground. */
    fun gate(team: CastleWarsTeam): Location = if (team == CastleWarsTeam.SARADOMIN) Location(2414, 3080, 0) else Location(2385, 3127, 0)

    /** Where runners gather: a few steps out from our gate toward the middle. */
    private fun rallyPoint(team: CastleWarsTeam): Location {
        val g = gate(team)
        val dx = if (g.x > 2400) -4 else 4
        val dy = if (g.y > 3103) -4 else 4
        return g.transform(dx + Random.nextInt(-2, 3), dy + Random.nextInt(-2, 3), 0)
    }

    /** A defender's post: by the standard (about half of them) or at the head or foot of one of the castle's stairs. */
    private fun post(team: CastleWarsTeam): Location {
        val stairs = stairs.getOrPut(team) {
            val c = team.castle
            (1..2).flatMap { z -> Scan.objects(c.southWestX, c.southWestY, c.northEastX, c.northEastY, z) { it.id == CastleWars.stairHead || it.id in CastleWars.stairFeet } }
                .map { it.location }.filter { !team.respawnRoom.insideBorder(it) }
        }
        if (stairs.isEmpty() || Random.nextInt(2) == 0) return team.standLocation.transform(Random.nextInt(-3, 2), Random.nextInt(-2, 3), 0)
        val s = stairs.random()
        return s.transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0)
    }
    private val stairs = HashMap<CastleWarsTeam, List<Location>>()

    private fun supplyTable(team: CastleWarsTeam, item: Int): Scenery? {
        val ids = CastleWars.cwTableItemRewardMap.filterValues { it == item }.keys
        val c = team.castle
        return tableCache.getOrPut(team to item) {
            Scan.objects(c.southWestX, c.southWestY, c.northEastX, c.northEastY, 0) { it.id in ids }.firstOrNull()
                ?: Scan.objects(c.southWestX, c.southWestY, c.northEastX, c.northEastY, 1) { it.id in ids }.firstOrNull()
        }
    }
    private val tableCache = HashMap<Pair<CastleWarsTeam, Int>, Scenery?>()

    private fun enemyBarricadeNear(at: Location, r: Int, team: CastleWarsTeam): NPC? =
        RegionManager.getLocalNPCs(at, r).filter { it.id in CastleWars.barricades && it.isActive && it.originalId == team.other.barricade }.minByOrNull { it.location.getDistance(at) }

    private fun catapultBroken(team: CastleWarsTeam): Scenery? =
        Scan.objects(team.catapult.x - 2, team.catapult.y - 2, team.catapult.x + 2, team.catapult.y + 2, 0) { it.id in CastleWars.catapultsBroken }.firstOrNull()

    private fun bandage(bot: MinigameBot): Boolean {
        val p = bot.player
        val slot = p.inventory.getSlot(Item(CastleWars.cwBandages))
        if (slot < 0) return false
        return bot.interact(p.inventory.get(slot), "Heal")
    }
}
