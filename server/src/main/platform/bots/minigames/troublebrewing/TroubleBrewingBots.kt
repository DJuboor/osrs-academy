package platform.bots.minigames.troublebrewing

import content.minigame.troublebrewing.TroubleBrewing
import content.minigame.troublebrewing.TroubleBrewing.Ingredient
import content.minigame.troublebrewing.TroubleBrewing.Kind
import content.minigame.troublebrewing.TroubleBrewing.Team
import core.api.amountInInventory
import core.api.getScenery
import core.api.inInventory
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.repository.Repository
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.PopulationController
import platform.bots.minigames.RoleMix
import kotlin.random.Random

/** What a Trouble Brewing crewman does all game. */
enum class TbRole { WATER, WOOD, GRUBS, BARK, NUTS, COLOUR, PACKER, REPAIR, SABOTEUR }

/**
 * Trouble Brewing's regulars: pirates who hang about Honest Jimmy's hut and sign on with both crews whenever a person
 * waits or plays, so a lone player always has a game against a full still. Each works one job the way a player would:
 * the same hoppers, boilers, pumps and benches through the same listeners (a bench's choice and a recruiter's welcome,
 * which are menus, are called directly, as the kiln is in Stealing Creation). When no person is left in a game the bots
 * walk out and the game ends (M-1).
 */
object TroubleBrewingBots : PopulationController("tb") {
    override val spawnArea = ZoneBorders(3806, 3022, 3820, 3027)
    private val LOBBY = ZoneBorders(3795, 3008, 3832, 3032)

    val ROLES = RoleMix(listOf(TbRole.WATER to 20, TbRole.WOOD to 14, TbRole.GRUBS to 12, TbRole.BARK to 12, TbRole.NUTS to 10,
        TbRole.COLOUR to 14, TbRole.PACKER to 8, TbRole.REPAIR to 7, TbRole.SABOTEUR to 3))

    val MOUNDS = listOf(Location(3778, 3003, 0), Location(3783, 2949, 0), Location(3788, 2973, 0), Location(3801, 2995, 0), Location(3803, 2949, 0),
        Location(3817, 2975, 0), Location(3831, 2972, 0), Location(3832, 2948, 0), Location(3838, 2999, 0))
    val SCRAPEY = listOf(Location(3784, 2956, 0), Location(3787, 2991, 0), Location(3788, 3001, 0), Location(3789, 2972, 0),
        Location(3795, 2946, 0), Location(3814, 2975, 0), Location(3834, 2999, 0), Location(3835, 2953, 0))
    val BITTERNUT_TREES = listOf(Location(3783, 2972, 0), Location(3805, 2972, 0), Location(3833, 2975, 0))
    val JUNGLE = listOf(Location(3778, 2953, 0), Location(3781, 3002, 0), Location(3787, 2951, 0), Location(3788, 2996, 0), Location(3799, 2998, 0),
        Location(3801, 2950, 0), Location(3828, 2953, 0), Location(3828, 3000, 0), Location(3836, 2946, 0), Location(3780, 2992, 0),
        Location(3782, 2951, 0), Location(3786, 2946, 0), Location(3791, 2955, 0), Location(3794, 2992, 0), Location(3795, 3004, 0),
        Location(3827, 2946, 0), Location(3836, 3003, 0))
    val PIPES = mapOf(
        Team.RED to listOf(Location(3812, 3001, 0), Location(3813, 2999, 0), Location(3813, 3004, 0), Location(3818, 3003, 0)),
        Team.BLUE to listOf(Location(3814, 2948, 0), Location(3818, 2947, 0), Location(3820, 2952, 0), Location(3821, 2949, 0)))
    val FLOWER_PATCH = mapOf(Team.RED to Location(3807, 2951, 0), Team.BLUE to Location(3806, 3000, 0))
    val WATERING_HOLE = Location(3808, 2974, 0)

    /** A crew of five a side by default (`minigame_bots_tb`); kept here so the shared defaults table stays untouched. */
    override fun population() = platform.bots.minigames.MinigameBots.countOverride["tb"]
        ?: core.game.system.config.ServerConfigParser.tomlData?.getLong("world.minigame_bots_tb", 10L)?.toInt() ?: 10

    override fun peopleAround() = people().any { LOBBY.insideBorder(it) || TroubleBrewing.teamOf(it) != null || TroubleBrewing.waitingTeamOf(it) != null }

    override fun newProfile(): BotProfile {
        val role = ROLES.next(bots.map { role(it) })
        val levels = HashMap<Int, Int>()
        levels[Skills.COOKING] = Levels.around(60, 30).coerceAtLeast(40)
        for (s in intArrayOf(Skills.FIREMAKING, Skills.WOODCUTTING, Skills.CRAFTING, Skills.FLETCHING, Skills.HUNTER, Skills.AGILITY, Skills.STRENGTH))
            levels[s] = Levels.around(45, 35)
        levels[Skills.HITPOINTS] = Levels.around(40, 20).coerceAtLeast(10)
        return BotProfile(role.name, levels, 1, 0.0, Competence.roll())
    }

    fun role(bot: MinigameBot) = TbRole.valueOf(bot.profile.role)

    override fun committed(bot: MinigameBot) = TroubleBrewing.teamOf(bot.player) != null || TroubleBrewing.waitingTeamOf(bot.player) != null

    private fun humans(team: Team) = TroubleBrewing.waiting.getValue(team).count { isPerson(it) } + TroubleBrewing.players(team).count { isPerson(it) }
    private fun botsOn(team: Team) = bots.count { TroubleBrewing.teamOf(it.player) == team || TroubleBrewing.waitingTeamOf(it.player) == team }

    override fun organise() {
        val anyone = people().any { TroubleBrewing.teamOf(it) != null || TroubleBrewing.waitingTeamOf(it) != null }
        val humanInGame = TroubleBrewing.crews.keys.any { isPerson(it) }
        for (b in bots) {
            val p = b.player
            // M-1: no person left in the game, or in the rooms: the bots walk out
            if (TroubleBrewing.teamOf(p) != null && !humanInGame) { TroubleBrewing.leave(p); b.gamesPlayed++; b.side = null; continue }
            if (TroubleBrewing.waitingTeamOf(p) != null && !anyone) { TroubleBrewing.leave(p); b.side = null; continue }
            if (TroubleBrewing.running && humanInGame && TroubleBrewing.waitingTeamOf(p) != null) TroubleBrewing.joinRunning(p)
        }
        if (!anyone) return
        val half = maxOf(1, population() / 2)
        val wanted = botsWanted(Team.values().associateWith { humans(it) }, half, half + 4)
        for (team in Team.values()) {
            var need = wanted.getValue(team) - botsOn(team) - bots.count { it.side == team && !committed(it) }
            for (b in bots) {
                if (need <= 0) break
                if (b.side == null && !b.retiring && !committed(b)) { b.side = team; need-- }
            }
        }
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val team = TroubleBrewing.teamOf(p)
        if (team == null) { lobby(bot); return }
        if (!bot.ready() || bot.busy()) return
        bot.acted()
        if (packIfHolding(bot, team) || takeRumIfReady(bot, team)) return
        when (role(bot)) {
            TbRole.WATER -> water(bot, team)
            TbRole.WOOD -> wood(bot, team)
            TbRole.GRUBS -> grubs(bot, team)
            TbRole.BARK -> bark(bot, team)
            TbRole.NUTS -> nuts(bot, team)
            TbRole.COLOUR -> colour(bot, team)
            TbRole.PACKER -> water(bot, team)
            TbRole.REPAIR -> if (!repair(bot, team)) water(bot, team)
            TbRole.SABOTEUR -> if (!sabotage(bot, team)) wood(bot, team)
        }
    }

    // ---- the lobby ----
    private fun lobby(bot: MinigameBot) {
        val p = bot.player
        val waiting = TroubleBrewing.waitingTeamOf(p)
        if (waiting != null) { if (bot.ready() && !bot.busy()) { bot.idleAround(if (waiting.room.insideBorder(p.location)) p.location else waiting.room.randomWalkableLoc, 2); bot.acted(Random.nextInt(5, 15)) }; return }
        val side = bot.side as? Team
        if (side == null || bot.retiring) { if (bot.ready() && !bot.busy()) { bot.idleAround(Location(3812, 3024, 0), 5); bot.acted(Random.nextInt(5, 20)) }; return }
        if (!bot.ready() || bot.busy()) return
        bot.acted()
        val recruiter = Repository.findNPC(side.recruiter)
        if (recruiter == null) { TroubleBrewing.join(p, side); return }
        bot.task = "signing on with ${side.title}"
        bot.reachThen(recruiter) { TroubleBrewing.join(p, side) }
    }

    // ---- getting about the still ----
    /** True when on floor [z] of its own still; otherwise heads for the ladder. */
    private fun floor(bot: MinigameBot, team: Team, z: Int): Boolean {
        val here = bot.player.location
        if (here.z == z) return true
        val ladder = getScenery(team.ladder.x, team.ladder.y, here.z) ?: run { bot.walkTo(team.ladder); return false }
        bot.interact(ladder, if (z > here.z) "climb-up" else "climb-down")
        return false
    }

    private fun use(bot: MinigameBot, item: Int, at: Location): Boolean {
        val s = getScenery(at) ?: return false
        if (!bot.near(at, 1)) { bot.walkTo(at); return true }
        bot.task = "using ${core.api.getItemName(item)}"
        return bot.useItemOn(item, s)
    }

    private fun take(bot: MinigameBot, team: Team, item: Int): Boolean {
        if (!floor(bot, team, 0)) return true
        val bench = getScenery(team.toolBench) ?: return false
        bot.task = "taking a ${core.api.getItemName(item)}"
        bot.reachThen(bench) { TroubleBrewing.takeTool(bot.player, item) }
        return true
    }

    private fun has(bot: MinigameBot, item: Int) = inInventory(bot.player, item)
    private fun count(bot: MinigameBot, item: Int) = amountInInventory(bot.player, item)
    private fun hopperFor(team: Team, ing: Ingredient) = team.hoppers.entries.first { it.value == ing }.key

    private fun deposit(bot: MinigameBot, team: Team, item: Int, ing: Ingredient): Boolean {
        if (!floor(bot, team, 2)) return true
        return use(bot, item, hopperFor(team, ing))
    }

    private fun nearestOf(bot: MinigameBot, locs: List<Location>, team: Team? = null) =
        locs.filter { team == null || TroubleBrewing.sideOf(it) == team }.ifEmpty { locs }.minByOrNull { it.getDistance(bot.player.location) }!!

    // ---- the jobs ----
    private fun water(bot: MinigameBot, team: Team) {
        val full = count(bot, TroubleBrewing.BUCKET_OF_WATER)
        val empty = count(bot, TroubleBrewing.BUCKET)
        when {
            full > 0 && (empty == 0 || full >= 5) -> deposit(bot, team, TroubleBrewing.BUCKET_OF_WATER, Ingredient.WATER)
            full + empty < 5 -> take(bot, team, TroubleBrewing.BUCKET)
            !floor(bot, team, 0) -> {}
            TroubleBrewing.facilityAt(team.pump)?.broken == true -> use(bot, TroubleBrewing.BUCKET, WATERING_HOLE)
            else -> use(bot, TroubleBrewing.BUCKET, team.pump)
        }
    }

    private fun wood(bot: MinigameBot, team: Team) {
        val s = TroubleBrewing.stills.getValue(team)
        val logs = count(bot, TroubleBrewing.LOGS)
        val i = (0 until 3).minByOrNull { (if (s.boilerLit[it]) 0 else -100) + s.boilerLogs[it] }!!
        if (s.boilerLogs[i] >= 8 && s.boilerLit[i]) { if (logs > 0 && s.logStore < 20) { if (floor(bot, team, 0)) use(bot, TroubleBrewing.LOGS, team.logStore) } else bot.idleAround(team.spawn, 3); return }
        if (s.boilerLogs[i] > 0 && !s.boilerLit[i]) {
            if (!has(bot, TroubleBrewing.TINDERBOX)) { take(bot, team, TroubleBrewing.TINDERBOX); return }
            if (floor(bot, team, 0)) use(bot, TroubleBrewing.TINDERBOX, team.boilers[i])
            return
        }
        if (logs > 0) { if (floor(bot, team, 0)) use(bot, TroubleBrewing.LOGS, team.boilers[i]); return }
        if (s.logStore > 0) {
            if (!floor(bot, team, 0)) return
            val store = getScenery(team.logStore) ?: return
            bot.interact(store, "take-log")
            return
        }
        // the store is empty: cut more
        if (!has(bot, TroubleBrewing.BRONZE_AXE)) { take(bot, team, TroubleBrewing.BRONZE_AXE); return }
        if (!floor(bot, team, 0)) return
        val tree = nearestOf(bot, JUNGLE, team)
        val obj = getScenery(tree) ?: return
        if (!bot.near(tree, 1)) bot.walkTo(tree) else bot.interact(obj, "cut-down")
    }

    private fun grubs(bot: MinigameBot, team: Team) {
        when {
            has(bot, TroubleBrewing.SWEETGRUBS) && (count(bot, TroubleBrewing.SWEETGRUBS) >= 3 || !has(bot, TroubleBrewing.RAT_MEAT)) ->
                deposit(bot, team, TroubleBrewing.SWEETGRUBS, Ingredient.SWEETGRUBS)
            !has(bot, TroubleBrewing.RAT_MEAT) -> take(bot, team, TroubleBrewing.RAT_MEAT)
            !floor(bot, team, 0) -> {}
            else -> {
                val mound = MOUNDS.filter { getScenery(it)?.id == TroubleBrewing.SWEETGRUB_MOUND && !TroubleBrewing.swarms.containsKey(it) }
                    .minByOrNull { it.getDistance(bot.player.location) } ?: run { bot.idleAround(team.spawn, 4); return }
                use(bot, TroubleBrewing.RAT_MEAT, mound)
            }
        }
    }

    private fun bark(bot: MinigameBot, team: Team) {
        val p = bot.player
        when {
            has(bot, TroubleBrewing.SCRAPEY_BARK) -> deposit(bot, team, TroubleBrewing.SCRAPEY_BARK, Ingredient.BARK)
            has(bot, TroubleBrewing.SCRAPEY_LOGS) && has(bot, TroubleBrewing.KNIFE) -> {
                val logs = p.inventory.get(p.inventory.getSlot(Item(TroubleBrewing.SCRAPEY_LOGS)))
                bot.useItemOn(TroubleBrewing.KNIFE, logs)
            }
            !has(bot, TroubleBrewing.KNIFE) -> take(bot, team, TroubleBrewing.KNIFE)
            !has(bot, TroubleBrewing.BRONZE_AXE) -> take(bot, team, TroubleBrewing.BRONZE_AXE)
            !floor(bot, team, 0) -> {}
            else -> {
                val tree = SCRAPEY.filter { getScenery(it)?.id == TroubleBrewing.SCRAPEY_TREE }.minByOrNull { it.getDistance(p.location) }
                    ?: run { bot.idleAround(team.spawn, 4); return }
                if (!bot.near(tree, 1)) bot.walkTo(tree) else getScenery(tree)?.let { bot.interact(it, "cut-down") }
            }
        }
    }

    /** Fills bowls at the kettle (flowers first if it is dry); true while that is what it's doing. */
    private fun colouredWater(bot: MinigameBot, team: Team, want: Int): Boolean {
        if (count(bot, team.water) >= want) return false
        val s = TroubleBrewing.stills.getValue(team)
        if (count(bot, TroubleBrewing.BOWL) + count(bot, team.water) < want) { take(bot, team, TroubleBrewing.BOWL); return true }
        if (s.kettle > 0) { if (floor(bot, team, 0)) use(bot, TroubleBrewing.BOWL, team.kettle); return true }
        if (has(bot, team.flowers)) { if (floor(bot, team, 0)) use(bot, team.flowers, team.kettle); return true }
        if (!floor(bot, team, 0)) return true
        val patch = FLOWER_PATCH.getValue(team)
        val obj = getScenery(patch) ?: return true
        if (!bot.near(patch, 1)) bot.walkTo(patch) else repeat(1) { bot.interact(obj, "pick") }
        return true
    }

    private fun colour(bot: MinigameBot, team: Team) {
        if (count(bot, team.water) >= 3 || (has(bot, team.water) && TroubleBrewing.stills.getValue(team).kettle == 0 && !has(bot, team.flowers))) {
            deposit(bot, team, team.water, Ingredient.COLOUR); return
        }
        colouredWater(bot, team, 3)
    }

    private fun nuts(bot: MinigameBot, team: Team) {
        val p = bot.player
        val dyed = team.monkeys.firstOrNull { has(bot, it) }
        when {
            has(bot, TroubleBrewing.BITTERNUT) && (count(bot, TroubleBrewing.BITTERNUT) >= 2 || dyed == null && !has(bot, TroubleBrewing.MONKEY)) ->
                deposit(bot, team, TroubleBrewing.BITTERNUT, Ingredient.BITTERNUT)
            dyed != null -> { if (floor(bot, team, 0)) use(bot, dyed, nearestOf(bot, BITTERNUT_TREES)) }
            has(bot, TroubleBrewing.MONKEY) -> {
                if (colouredWater(bot, team, 1)) return
                val monkey = p.inventory.get(p.inventory.getSlot(Item(TroubleBrewing.MONKEY)))
                bot.useItemOn(team.water, monkey)
            }
            !floor(bot, team, 0) -> {}
            else -> {
                val wild = core.api.findLocalNPCs(p, intArrayOf(TroubleBrewing.WILD_MONKEY), 40).filter { !it.isInvisible }.minByOrNull { it.location.getDistance(p.location) }
                if (wild == null) bot.walkTo(nearestOf(bot, BITTERNUT_TREES)) else bot.interact(wild, "catch")
            }
        }
    }

    private fun repair(bot: MinigameBot, team: Team): Boolean {
        val job = TroubleBrewing.facilities.values.filter { it.side == team && it.broken && it.kind != Kind.TREE && it.kind != Kind.SCRAPEY }
            .minByOrNull { it.loc.getDistance(bot.player.location) } ?: return false
        val z = job.loc.z
        if (job.fire > 0) {
            if (!has(bot, TroubleBrewing.BUCKET_OF_WATER)) {
                if (!has(bot, TroubleBrewing.BUCKET)) return take(bot, team, TroubleBrewing.BUCKET)
                if (!floor(bot, team, 0)) return true
                return use(bot, TroubleBrewing.BUCKET, if (job.kind == Kind.PUMP || TroubleBrewing.facilityAt(team.pump)?.broken == true) WATERING_HOLE else team.pump)
            }
            if (!floor(bot, team, z)) return true
            return use(bot, TroubleBrewing.BUCKET_OF_WATER, job.loc)
        }
        val part = when (job.kind) { Kind.HOPPER -> TroubleBrewing.LUMBER_PATCH; Kind.BRIDGE -> TroubleBrewing.BRIDGE_SECTION; else -> TroubleBrewing.PIPE_SECTION }
        if (!has(bot, part)) return take(bot, team, part)
        if (!floor(bot, team, z)) return true
        return use(bot, part, job.loc)
    }

    private fun sabotage(bot: MinigameBot, team: Team): Boolean {
        if (Random.nextInt(4) != 0 && !has(bot, TroubleBrewing.LIT_TORCH)) return false
        when {
            has(bot, TroubleBrewing.LIT_TORCH) -> {
                if (!floor(bot, team, 0)) return true
                val enemy = team.other
                val targets = PIPES.getValue(enemy) + enemy.pump
                val target = targets.firstOrNull { TroubleBrewing.facilityAt(it)?.broken != true } ?: return false
                use(bot, TroubleBrewing.LIT_TORCH, target)
            }
            has(bot, TroubleBrewing.UNLIT_TORCH) && has(bot, TroubleBrewing.TINDERBOX) -> {
                val p = bot.player
                val torch = p.inventory.get(p.inventory.getSlot(Item(TroubleBrewing.UNLIT_TORCH)))
                bot.useItemOn(TroubleBrewing.TINDERBOX, torch)
            }
            !has(bot, TroubleBrewing.TINDERBOX) -> take(bot, team, TroubleBrewing.TINDERBOX)
            else -> take(bot, team, TroubleBrewing.UNLIT_TORCH)
        }
        return true
    }

    private fun packIfHolding(bot: MinigameBot, team: Team): Boolean {
        if (!has(bot, team.rum)) return false
        if (!floor(bot, team, 0)) return true
        return use(bot, team.rum, team.crates.minByOrNull { it.getDistance(bot.player.location) }!!)
    }

    private fun takeRumIfReady(bot: MinigameBot, team: Team): Boolean {
        val s = TroubleBrewing.stills.getValue(team)
        val crew = TroubleBrewing.crews[bot.player] ?: return false
        if (s.bottle == 0 || !TroubleBrewing.spendShare(crew, false)) return false
        if (role(bot) != TbRole.PACKER && !bot.near(team.conveyor, 12)) return false
        if (!floor(bot, team, 0)) return true
        val belt = getScenery(team.conveyor) ?: return false
        if (belt.id != TroubleBrewing.CONVEYOR_RUM) return false
        bot.interact(belt, "take-rum")
        return true
    }

    @Suppress("unused")
    private fun person(p: Player) = isPerson(p)
}
