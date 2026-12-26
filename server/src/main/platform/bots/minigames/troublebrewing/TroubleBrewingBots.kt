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

/** A Trouble Brewing crewman's jobs: the one it likes best is its profile's, the one it does is what the still is shortest of. */
enum class TbRole { WATER, WOOD, GRUBS, BARK, NUTS, COLOUR, PACKER, REPAIR, SABOTEUR }

/**
 * Trouble Brewing's regulars: pirates who hang about Honest Jimmy's hut and sign on with both crews whenever a person
 * waits or plays, so a lone player always has a game against a full still. Each works a job a load at a time, then looks at
 * the still and at what the rest of the crew, people first, are carrying, and takes up what is short ([shortest]). It works
 * the way a player would: the same hoppers, boilers, pumps and benches through the same listeners (a bench's choice and a recruiter's welcome,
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
        // as able as the people at the hut, a bell curve about them with one maxed pirate among a full house
        val around = people().filter { LOBBY.insideBorder(it) || TroubleBrewing.teamOf(it) != null }
        val place = bots.size
        val near = around.getOrNull(if (around.isEmpty()) 0 else place % around.size)
        val levels = Levels.combat(Levels.matched(around, place)?.let { Levels.centreFor(it) } ?: Levels.around(45, 30), 8).toMutableMap()
        for (s in intArrayOf(Skills.COOKING, Skills.FIREMAKING, Skills.WOODCUTTING, Skills.CRAFTING, Skills.FLETCHING, Skills.HUNTER, Skills.AGILITY))
            levels[s] = if (near != null && Levels.maxed(place)) 99 else Levels.around(near?.skills?.getStaticLevel(s) ?: 50, 25)
        levels[Skills.COOKING] = levels.getValue(Skills.COOKING).coerceAtLeast(40) // the crews' own rule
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
            // a crew signs on nobody with anything in their pack, the last game's pay included: that is banked
            if (!committed(b) && !p.inventory.isEmpty) { p.inventory.clear(); b.closeInterfaces(); b.memory.clear() }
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
        when (job(bot, team)) {
            TbRole.WATER -> water(bot, team)
            TbRole.WOOD -> wood(bot, team)
            TbRole.GRUBS -> grubs(bot, team)
            TbRole.BARK -> bark(bot, team)
            TbRole.NUTS -> nuts(bot, team)
            TbRole.COLOUR -> colour(bot, team)
            TbRole.PACKER -> bot.idleAround(team.conveyor, 2)
            TbRole.REPAIR -> if (!repair(bot, team)) done(bot)
            TbRole.SABOTEUR -> if (!sabotage(bot, team)) done(bot)
        }
    }

    // ---- who does what ----
    private val PRODUCTS = mapOf(
        TbRole.WATER to { _: Team -> intArrayOf(TroubleBrewing.BUCKET_OF_WATER) },
        TbRole.COLOUR to { t: Team -> intArrayOf(t.water, t.flowers) },
        TbRole.GRUBS to { _: Team -> intArrayOf(TroubleBrewing.SWEETGRUBS, TroubleBrewing.RAT_MEAT) },
        TbRole.BARK to { _: Team -> intArrayOf(TroubleBrewing.SCRAPEY_BARK, TroubleBrewing.SCRAPEY_LOGS) },
        TbRole.NUTS to { t: Team -> intArrayOf(TroubleBrewing.BITTERNUT, TroubleBrewing.MONKEY) + t.monkeys },
        TbRole.WOOD to { _: Team -> intArrayOf(TroubleBrewing.LOGS) })
    private val INGREDIENTS = mapOf(TbRole.WATER to Ingredient.WATER, TbRole.COLOUR to Ingredient.COLOUR, TbRole.GRUBS to Ingredient.SWEETGRUBS,
        TbRole.BARK to Ingredient.BARK, TbRole.NUTS to Ingredient.BITTERNUT)

    private const val JOB = "tb:job"
    private const val SINCE = "tb:since"
    private const val LOADED = "tb:loaded"
    private const val GAVE_UP = "tb:gave-up"
    /** Ticks a job may take without a load delivered before it is given up as not working, and left alone as long. */
    private const val PATIENCE = 350

    fun jobOf(bot: MinigameBot) = bot.memory[JOB] as? TbRole
    private fun done(bot: MinigameBot) { bot.memory.remove(JOB); bot.memory.remove(LOADED) }

    private fun carried(p: Player, team: Team, job: TbRole) = PRODUCTS[job]?.invoke(team)?.sumOf { amountInInventory(p, it) } ?: 0

    /** The job in hand until its load is in the still; then what the still is shortest of. */
    private fun job(bot: MinigameBot, team: Team): TbRole {
        val had = jobOf(bot)
        if (had != null) {
            val loaded = carried(bot.player, team, had) > 0
            if (bot.memory[LOADED] == true && !loaded) done(bot)
            else if (now - (bot.memory[SINCE] as? Int ?: now) > PATIENCE) { bot.memory[GAVE_UP] = had to now + PATIENCE; done(bot) }
            else { if (loaded) bot.memory[LOADED] = true; return had }
        }
        val job = shortest(bot, team)
        bot.memory[JOB] = job; bot.memory[SINCE] = now
        return job
    }

    /**
     * The job the still needs most: for each ingredient, the bottles its hopper and what the crew carry would make, a
     * bottle and more off for each of the crew already at it (a person is at whatever they carry). Fires, breakages and a boiler going out come first, for one bot; with plenty of
     * everything somebody takes a torch to the other still. A poor crewman misjudges it now and then.
     */
    private fun shortest(bot: MinigameBot, team: Team): TbRole {
        val s = TroubleBrewing.stills.getValue(team)
        val crew = TroubleBrewing.players(team).filter { it !== bot.player }
        val mates = bots.filter { it !== bot && TroubleBrewing.teamOf(it.player) == team }
        fun at(job: TbRole) = mates.count { jobOf(it) == job } + crew.count { isPerson(it) && carried(it, team, job) > 0 }
        val given = (bot.memory[GAVE_UP] as? Pair<*, *>)?.takeIf { (it.second as Int) > now }?.first
        val worth = INGREDIENTS.mapValues { (job, ing) ->
            (s.stock[ing.ordinal] + crew.sumOf { carried(it, team, job) }).toDouble() / ing.per + 1.5 * at(job)
        }
        if (Random.nextDouble() < bot.profile.competence.mistakeRate * 2) return worth.keys.filter { it != given }.random()
        val broken = TroubleBrewing.facilities.values.any { it.side == team && it.broken && it.kind != Kind.TREE && it.kind != Kind.SCRAPEY }
        if (broken && at(TbRole.REPAIR) == 0 && given != TbRole.REPAIR) return TbRole.REPAIR
        val ready = Ingredient.values().all { s.stock[it.ordinal] >= it.per }
        val cold = (0 until 3).any { s.boilerLogs[it] < 6 || ready && !s.boilerLit[it] }
        if (cold && at(TbRole.WOOD) < (if (ready) 2 else 1) && given != TbRole.WOOD) return TbRole.WOOD
        if (at(TbRole.SABOTEUR) == 0 && given != TbRole.SABOTEUR && worth.values.all { it >= if (role(bot) == TbRole.SABOTEUR) 1.5 else 4.0 }) return TbRole.SABOTEUR
        return worth.entries.filter { it.key != given }.minByOrNull { (job, n) -> n - (if (job == role(bot)) 0.5 else 0.0) + Random.nextDouble(0.3) }!!.key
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
        if (s.boilerLogs[i] >= 8 && s.boilerLit[i]) { if (logs > 0) { if (floor(bot, team, 0)) use(bot, TroubleBrewing.LOGS, team.logStore) } else done(bot); return }
        // a lit boiler eats logs whether or not there is anything to brew: filled first, lit when there is
        val ready = Ingredient.values().all { s.stock[it.ordinal] >= it.per }
        if (!s.boilerLit[i] && !ready && s.boilerLogs.all { it >= 6 }) { if (logs > 0) { if (floor(bot, team, 0)) use(bot, TroubleBrewing.LOGS, team.logStore) } else done(bot); return }
        if (!s.boilerLit[i] && ready && s.boilerLogs[i] >= (if (logs > 0) 6 else 3)) {
            if (!has(bot, TroubleBrewing.TINDERBOX)) { take(bot, team, TroubleBrewing.TINDERBOX); return }
            if (floor(bot, team, 0)) use(bot, TroubleBrewing.TINDERBOX, team.boilers[i])
            return
        }
        // an armful at a time while it stands at the store or the trees, not a log a walk
        val armful = (0 until 3).sumOf { 10 - s.boilerLogs[it] }.coerceAtMost(if (bot.profile.competence == Competence.NOVICE) 4 else 12)
        val gathering = logs < armful && (if (s.logStore > 0) bot.near(team.logStore, 2) else JUNGLE.any { bot.near(it, 2) && (getScenery(it)?.id ?: 0) in TroubleBrewing.JUNGLE_TREES.toList() })
        if (logs > 0 && !gathering) { if (floor(bot, team, 0)) use(bot, TroubleBrewing.LOGS, team.boilers[i]); return }
        if (s.logStore > 0) {
            if (!floor(bot, team, 0)) return
            val store = getScenery(team.logStore) ?: return
            bot.interact(store, "take-log")
            return
        }
        // the store is empty: cut more
        if (!has(bot, TroubleBrewing.BRONZE_AXE)) { take(bot, team, TroubleBrewing.BRONZE_AXE); return }
        if (!floor(bot, team, 0)) return
        val tree = nearestOf(bot, JUNGLE.filter { (getScenery(it)?.id ?: 0) in TroubleBrewing.JUNGLE_TREES.toList() }.ifEmpty { JUNGLE }, team)
        val obj = getScenery(tree) ?: return
        if (!bot.near(tree, 1)) bot.walkTo(tree) else bot.interact(obj, "cut-down")
    }

    private fun grubs(bot: MinigameBot, team: Team) {
        when {
            has(bot, TroubleBrewing.SWEETGRUBS) && (count(bot, TroubleBrewing.SWEETGRUBS) >= 3 || !has(bot, TroubleBrewing.RAT_MEAT)) ->
                deposit(bot, team, TroubleBrewing.SWEETGRUBS, Ingredient.SWEETGRUBS)
            // meat for a few tries: the bench is a long walk from the mounds
            !has(bot, TroubleBrewing.RAT_MEAT) || count(bot, TroubleBrewing.RAT_MEAT) < 4 && bot.near(team.toolBench, 2) -> take(bot, team, TroubleBrewing.RAT_MEAT)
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
            count(bot, TroubleBrewing.SCRAPEY_BARK) >= 2 || has(bot, TroubleBrewing.SCRAPEY_BARK) &&
                SCRAPEY.none { getScenery(it)?.id == TroubleBrewing.SCRAPEY_TREE && it.withinDistance(p.location, 15) } -> deposit(bot, team, TroubleBrewing.SCRAPEY_BARK, Ingredient.BARK)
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
        // the patch is by the other still: all the flowers one can carry (five) while it is there, for whoever is at the kettle next
        val patch = FLOWER_PATCH.getValue(team)
        val picking = count(bot, team.flowers) < 5 && bot.near(patch, 1)
        if (has(bot, team.flowers) && !picking) { if (floor(bot, team, 0)) use(bot, team.flowers, team.kettle); return true }
        if (!floor(bot, team, 0)) return true
        val obj = getScenery(patch) ?: return true
        if (!bot.near(patch, 1)) bot.walkTo(patch) else bot.interact(obj, "pick")
        return true
    }

    private fun colour(bot: MinigameBot, team: Team) {
        if (count(bot, team.water) >= 5 || (has(bot, team.water) && TroubleBrewing.stills.getValue(team).kettle == 0 && !has(bot, team.flowers))) {
            deposit(bot, team, team.water, Ingredient.COLOUR); return
        }
        colouredWater(bot, team, 5)
    }

    /** Two bitternuts a trip, the most one can carry: two bowls of dye taken along, the monkeys caught, dyed and sent up at the trees. */
    private fun nuts(bot: MinigameBot, team: Team) {
        val p = bot.player
        val dyed = team.monkeys.firstOrNull { has(bot, it) }
        val nuts = count(bot, TroubleBrewing.BITTERNUT)
        val up = TroubleBrewing.monkeysUp.count { it.owner === p }
        val wild = count(bot, TroubleBrewing.MONKEY)
        val coming = nuts + up + team.monkeys.sumOf { count(bot, it) } + wild
        when {
            nuts >= 2 || nuts > 0 && coming == nuts && !has(bot, team.water) -> deposit(bot, team, TroubleBrewing.BITTERNUT, Ingredient.BITTERNUT)
            dyed != null -> { if (floor(bot, team, 0)) use(bot, dyed, nearestOf(bot, BITTERNUT_TREES)) }
            wild > 0 && has(bot, team.water) -> bot.useItemOn(team.water, p.inventory.get(p.inventory.getSlot(Item(TroubleBrewing.MONKEY))))
            coming >= 2 -> bot.idleAround(p.location, 1)
            // two bowls of dye taken along: the kettle is a long walk from the trees
            !has(bot, team.water) && colouredWater(bot, team, 2) -> {}
            count(bot, team.water) < 2 && coming == 0 && !bot.near(nearestOf(bot, BITTERNUT_TREES), 12) && colouredWater(bot, team, 2) -> {}
            !floor(bot, team, 0) -> {}
            else -> {
                val npc = core.api.findLocalNPCs(p, intArrayOf(TroubleBrewing.WILD_MONKEY), 40).filter { !it.isInvisible }.minByOrNull { it.location.getDistance(p.location) }
                if (npc == null) bot.walkTo(nearestOf(bot, BITTERNUT_TREES)) else bot.interact(npc, "catch")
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
        // one fire set, or its torch out, is a job done
        if (bot.memory.remove("tb:lit") == true && !has(bot, TroubleBrewing.LIT_TORCH)) return false
        when {
            has(bot, TroubleBrewing.LIT_TORCH) -> {
                bot.memory["tb:lit"] = true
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
        // one goes for it: a person beside the belt, else a packer, else whoever is nearest
        val people = TroubleBrewing.players(team).filter { isPerson(it) && it.location.withinMaxnormDistance(team.conveyor, 3) && TroubleBrewing.spendShare(TroubleBrewing.crews.getValue(it), false) }
        if (people.isNotEmpty() && s.bottle > TroubleBrewing.bottleLifeTicks / 2) return false
        fun way(b: MinigameBot) = b.player.location.let { maxOf(Math.abs(it.x - team.conveyor.x), Math.abs(it.y - team.conveyor.y)) + it.z * 8 } - (if (role(b) == TbRole.PACKER) 15 else 0)
        val nearest = bots.filter { b -> TroubleBrewing.crews[b.player]?.let { it.team == team && TroubleBrewing.spendShare(it, false) } == true }.minByOrNull { way(it) }
        if (nearest !== bot) return false
        if (!floor(bot, team, 0)) return true
        val belt = getScenery(team.conveyor) ?: return false
        if (belt.id != TroubleBrewing.CONVEYOR_RUM) return false
        bot.interact(belt, "take-rum")
        return true
    }
}
