package platform.bots.minigames.stealingcreation

import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreation.Kind
import content.minigame.stealingcreation.StealingCreation.Plot
import content.minigame.stealingcreation.StealingCreationBarriers
import content.minigame.stealingcreation.StealingCreationFamiliars
import content.minigame.stealingcreation.ClayFamiliar
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationKiln
import content.minigame.stealingcreation.StealingCreationLayout
import content.skill.summoning.FamiliarSpecial
import core.api.freeSlots
import core.api.getScenery
import core.game.container.impl.EquipmentContainer
import core.game.interaction.DestinationFlag
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.MovementPulse
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.ticksPerMinute
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Pvp
import platform.bots.minigames.Scan
import java.util.WeakHashMap
import kotlin.random.Random

/**
 * How each [ScRole] plays a game of Stealing Creation, through the arena's own clicks: Collect on a deposit, the kiln,
 * Deposit-all (or an item used on the deposit table), Build on a barrier base, Attack, Pickpocket and Eat; taking from a
 * table and the kiln's menu choice, which have no click of their own, are the game's own calls made once the bot stands
 * there. Fights come first ([ScCombat.respond]); every role makes and wears its own kit from the kiln as the game goes
 * on (PKers at once, gatherers after a few hauls), and gatherers spread over the whole arena, the better deposits drawing
 * the higher-levelled from further off. The able do more of what the arena offers: a clay familiar carries a second haul
 * and fights beside its owner, a clay deposit scroll sends its load home, a lost barrier goes up again round clay still
 * worth having, outgrown kit goes on the table for a teammate and better kit comes off it, the altar refills prayer, and
 * fighters with nobody to fight pull down the other team's barriers. [knows] says which bots do.
 */
object ScBrains {
    /** The fixed things in one arena, found once per game. */
    class Arena(game: StealingCreationGame) {
        val kilns = ArrayList<Scenery>()
        val altars = ArrayList<Scenery>()
        val barrierBases = ArrayList<Location>()
        val depositTable = HashMap<StealingCreationGame.Team, Scenery>()
        /** each team's force fields: the base gaps, passed with Pass-through */
        val fields = HashMap<StealingCreationGame.Team, ArrayList<Scenery>>()
        init {
            for (o in game.regions.flatMap { it.assembleObjectList(0) }) {
                if (!game.borders.insideBorder(o.location)) continue
                val team = game.teamAt(o.location)
                when {
                    o.id == StealingCreation.KILN -> kilns.add(o)
                    o.id == StealingCreation.ALTAR -> altars.add(o)
                    o.id in StealingCreationBarriers.BASES -> barrierBases.add(o.location)
                    team != null && o.id == StealingCreation.DEPOSIT_TABLE -> depositTable[team] = o
                    o.id in StealingCreationLayout.BLUE_FIELDS -> fields.getOrPut(StealingCreationGame.Team.BLUE) { ArrayList() }.add(o)
                    o.id in StealingCreationLayout.RED_FIELDS -> fields.getOrPut(StealingCreationGame.Team.RED) { ArrayList() }.add(o)
                }
            }
        }
    }

    private val arenas = WeakHashMap<StealingCreationGame, Arena>()
    fun arena(game: StealingCreationGame) = arenas.getOrPut(game) { Arena(game) }

    private val FOODS = (1..5).map { Kind.FOOD.item(it) }.toIntArray()

    fun other(team: StealingCreationGame.Team) = if (team == StealingCreationGame.Team.BLUE) StealingCreationGame.Team.RED else StealingCreationGame.Team.BLUE

    fun play(bot: MinigameBot, game: StealingCreationGame) {
        val p = bot.player
        val team = game.teamOf(p) ?: return
        if (bot.memory.put("arrived", true) == null) {
            p.settings.isRunToggled = true
            // when the bot starts on its own kit: PKers at once, the rest after a few hauls
            bot.memory["gearAt"] = when (StealingCreationBots.role(bot)) {
                ScRole.COLLECTOR, ScRole.BLITZER, ScRole.PICKPOCKET -> 0
                ScRole.BARRIER -> Random.nextInt(1, 4)
                ScRole.SUPPLIER -> Random.nextInt(3, 8)
                ScRole.SKILLER -> Random.nextInt(2, 9)
            } * ticksPerMinute
        }
        // a Group Finder RL member plays every act of the game by its policy (platform.rl.Seats.play, the game's
        // space: Sc.Live), in its role's kit; this brain's turn is its fallback for a tick with no act
        if (StealingCreationBots.member(bot) && platform.rl.Seats.rl(bot, StealingCreationBots.key)) {
            if (bot.memory.put("rl", true) == null) StealingCreationBots.kit(bot)
            if (platform.rl.Seats.play(bot, StealingCreationBots.key, { platform.rl.Sc.Live(p, game, StealingCreationBots.rlRole(bot)) }) { turn(bot, game, team) }) return
        }
        turn(bot, game, team)
    }

    /** Whether [bot] plays with [what], once a game: few beginners know it, every elite player does. */
    private fun knows(bot: MinigameBot, what: String) = bot.memory.getOrPut("knows:$what") {
        Random.nextInt(100) < when (bot.profile.competence) { Competence.NOVICE -> 25; Competence.AVERAGE -> 60; Competence.SKILLED -> 90; Competence.ELITE -> 100 }
    } as Boolean

    /** One tick of [bot]'s own play in [game]. */
    private fun turn(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        val p = bot.player
        // emergencies come before the reaction delay: a hit bot eats
        if (Pvp.sustain(bot, *FOODS.reversedArray())) { bot.acted(); return }
        if (!bot.ready()) return
        if (ScCombat.respond(bot, game, team)) { bot.acted(); return }
        // raiders camped at our base's gap are the business of everyone in it with a weapon: strike out at them (2009:
        // "everyone ... should attempt to defeat them, or drive them away"), the timid only with the numbers
        if (game.teamAt(p.location) == team && ScCombat.armed(bot)) ScCombat.pickTarget(bot, game, team, 10)?.let { ScCombat.engage(bot, game, team, it); bot.acted(); return }
        if (bot.busy() && !interruptible(bot, game)) return
        bot.closeInterfaces()
        wieldBest(bot)
        // walled in by the other team's barrier (it went up round the deposit the bot was working): Attack on it, the
        // only way out
        ringAt(game, p.location)?.takeIf { it.team != team }?.let { ring ->
            val piece = ring.pieces.keys.flatMap { Scan.objects(it.x, it.y, it.x, it.y, it.z) { o -> o.id in StealingCreationBarriers.OWN_FACES } }.minByOrNull { it.location.getDistance(p.location) }
            if (piece != null) { bot.task = "breaking out of a barrier"; bot.interact(StealingCreationBarriers.faceFor(piece, p), "attack"); bot.acted(); return }
        }
        if (bot.fumble()) return
        if (familiar(bot, game, team) || passOn(bot, game, team)) { bot.acted(); return }
        when (StealingCreationBots.role(bot)) {
            ScRole.SKILLER -> skiller(bot, game, team)
            ScRole.SUPPLIER -> supplier(bot, game, team)
            ScRole.BARRIER -> builder(bot, game, team)
            ScRole.COLLECTOR -> pker(bot, game, team, collector = true)
            ScRole.BLITZER -> pker(bot, game, team, collector = false)
            ScRole.PICKPOCKET -> pickpocket(bot, game, team)
        }
        bot.acted()
    }

    /** A gathering bot stops at its haul size, so it does not sit at a deposit until the pack is full. */
    private fun interruptible(bot: MinigameBot, game: StealingCreationGame): Boolean {
        if (bot.task != "gathering") return false
        if (haulIn(bot) || lastMinutes(game) || armNow(bot, game) || robbed(bot)) { bot.player.pulseManager.clear(); return true }
        return false
    }

    /**
     * Clay gone from the pack while the bot gathered: a pickpocket at work, a clay a take, about as fast as it comes (a
     * gatherer worked one deposit for half a game and was robbed to five clay). True while it has some left to save.
     */
    private fun robbed(bot: MinigameBot): Boolean {
        val held = clay(bot.player)
        val was = bot.memory.put("clayHeld", held) as? Int ?: held
        if (bot.task == "gathering" && held < was) bot.memory["robbed"] = true
        if (held == 0) bot.memory.remove("robbed")
        return bot.memory["robbed"] == true
    }

    /** Its time to gear has come, it has no weapon, and it holds clay its skill can make one of: that comes before the rest of the haul. */
    private fun armNow(bot: MinigameBot, game: StealingCreationGame): Boolean {
        val weapon = kit(bot).first()
        return gearing(bot, game) && !lastMinutes(game) && needs(bot.player, weapon) && StealingCreationKiln.usableClass(bot.player, weapon) > 0
    }

    // ---- the clay familiar ------------------------------------------------------------------------------------------

    /** Out of the pouch it goes at once, in the open; what it carries comes back at the base, or goes home by scroll. True if it took the turn. */
    private fun familiar(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team): Boolean {
        val p = bot.player
        val beast = beast(p)
        if (beast == null) {
            val pouch = p.inventory.toArray().firstOrNull { it != null && Kind.POUCH.classOf(it.id) > 0 } ?: return false
            if (p.familiarManager.hasFamiliar() || game.inFog(p.location) || StealingCreation.levelFor(Kind.POUCH.classOf(pouch.id)) > bot.level(Skills.SUMMONING)) return false
            bot.task = "summoning a familiar"
            return bot.interact(pouch, "summon") && p.familiarManager.hasFamiliar()
        }
        if (beast.container.isEmpty) return false
        if (p.inventory.contains(StealingCreationFamiliars.SCROLL, 1) && game.teamAt(p.location) == null) {
            bot.task = "sending the familiar's load home"
            return beast.executeSpecialMove(FamiliarSpecial(p))
        }
        val atHome = game.teamAt(p.location) == team
        val atKiln = !lastMinutes(game) && arena(game).kilns.any { p.location.withinDistance(it.location, 3) }
        if (!(atHome || atKiln) || clay(p) > 0 || freeSlots(p) == 0) return false
        beast.withdrawAll()
        // at the kiln it is shaped like the rest; at home it goes on the table as it is
        if (atHome) deposit(bot, game, team) else { bot.task = "unloading the familiar"; bot.memory["shaped"] = true }
        return true
    }

    private fun beast(p: Player) = p.familiarManager.familiar as? ClayFamiliar

    /** A haul's clay onto the familiar, so the next one fills the pack: true if any went. */
    private fun load(bot: MinigameBot): Boolean {
        val p = bot.player
        val beast = beast(p) ?: return false
        if (beast.container.freeSlots() == 0 || beast.container.itemCount() >= haul(bot) || !beast.location.withinDistance(p.location, 8)) return false
        bot.task = "loading the familiar"
        for (c in 5 downTo 1) {
            val n = minOf(p.inventory.getAmount(Kind.CLAY.item(c)), beast.container.freeSlots())
            if (n > 0) beast.transfer(Item(Kind.CLAY.item(c)), n, false)
        }
        return true
    }

    /** It would have a familiar and has none: the points for one, and clay to make the pouch of. */
    private fun wantsFamiliar(bot: MinigameBot, game: StealingCreationGame) =
        !bot.player.familiarManager.hasFamiliar() && knows(bot, "familiar") && game.ticksLeft > 5 * ticksPerMinute && StealingCreationKiln.usableClass(bot.player, Kind.POUCH) > 0

    // ---- kit from hand to hand ---------------------------------------------------------------------------------------

    /**
     * At home, kit it has outgrown goes on the tables for whoever still lacks it, and a piece of its own kit two classes
     * better than what it wears comes off them. True if it took the turn.
     */
    private fun passOn(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team): Boolean {
        val p = bot.player
        if (game.teamAt(p.location) != team || lastMinutes(game) || !knows(bot, "tables")) return false
        val kit = kit(bot).filter { it !in ammunition }
        val spare = p.inventory.toArray().filterNotNull().firstOrNull { Kind.of(it.id)?.let { (k, c) -> k in kit && c <= wornClass(p, k) } == true }
        val table = arena(game).depositTable[team] ?: return false
        if (spare != null) {
            bot.task = "leaving ${spare.name.lowercase()} for the team"
            if (!bot.useItemOn(spare.id, table)) bot.reachThen(table) { game.deposit(p, spare.id) }
            return true
        }
        if (freeSlots(p) == 0) return false
        val store = game.stores[team] ?: return false
        val better = kit.filter { k -> wornClass(p, k) > 0 && store.any { (id, n) -> n > 0 && k.classOf(id) >= wornClass(p, k) + 2 } }
        return better.isNotEmpty() && takeFromTables(bot, game, team, better, false)
    }

    private fun wornClass(p: Player, k: Kind) = p.equipment.toArray().filterNotNull().maxOfOrNull { k.classOf(it.id) } ?: 0

    // ---- roles ------------------------------------------------------------------------------------------------------

    private fun skiller(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        if (wantsToolFirst(bot) && clay(bot.player) > 0 && process(bot, game, toolKind(bot))) return
        cycle(bot, game, team) { produceKind(bot) }
    }

    private fun supplier(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        // A team order gets one kiln action and a direct trip back with the finished item.
        val p = bot.player
        val order = game.orderFor(p)
        if (order != null) {
            if (p.inventory.toArray().any { it != null && Kind.of(it.id)?.first == order })
                return depositEach(bot, game, team)
            if (process(bot, game, order)) return
        }
        if (order == null && fortifies(bot, game, team)) return builder(bot, game, team)
        // tools on the table first, then the fighters' kit
        if (carriesDepositable(bot.player, toolsToo = true) && (clay(bot.player) == 0 || freeSlots(bot.player) < 4)) {
            return depositEach(bot, game, team)
        }
        cycle(bot, game, team, toolsToo = true) { lacking(game, team, bot) }
    }

    /** While few of the team's rings stand, one of its crafters at a time lays them beside the builder, its first haul done. */
    private fun fortifies(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team): Boolean {
        val short = game.barriers.values.count { it.team == team } < 3 && !lastMinutes(game) &&
            StealingCreation.GAME_MINUTES * ticksPerMinute - game.ticksLeft > 2 * ticksPerMinute
        val taken = StealingCreationBots.bots.any { it !== bot && game.teamOf(it.player) == team && it.memory["fortifies"] == true }
        return (short && !taken).also { bot.memory["fortifies"] = it }
    }

    /** Only same-class pieces make a ring. Finish a partial set before spending clay on a new one. */
    internal fun ringClass(p: Player): Int? {
        val inv = p.inventory
        val level = core.api.getStatLevel(p, Skills.CONSTRUCTION)
        return (5 downTo 1).filter { c ->
            val held = inv.getAmount(Kind.BARRIER.item(c))
            level >= StealingCreation.levelFor(c) && held < StealingCreationBarriers.PIECES &&
                held + inv.getAmount(Kind.CLAY.item(c)) >= StealingCreationBarriers.PIECES
        }.maxByOrNull { inv.getAmount(Kind.BARRIER.item(it)) }
    }

    private fun builder(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        val p = bot.player
        // defend: an enemy by the deposits it guards gets a fight, if it is one worth having
        if (ScCombat.armed(bot)) ScCombat.pickTarget(bot, game, team, 7)?.let { if (Random.nextDouble() < bot.profile.aggression + 0.2) { ScCombat.engage(bot, game, team, it); return } }
        // a damaged barrier of ours, and a barrier of its class to mend it with
        val hurt = game.barriers.values.filter { it.team == team && it.hp < StealingCreationBarriers.maxHp(it.clazz) && p.inventory.getAmount(Kind.BARRIER.item(it.clazz)) > 0 }
            .minByOrNull { it.origin.getDistance(p.location) }
        if (hurt != null) {
            val piece = hurt.pieces.keys.flatMap { Scan.objects(it.x, it.y, it.x, it.y, it.z) { o -> o.id in StealingCreationBarriers.OWN_FACES } }.minByOrNull { it.location.getDistance(p.location) }
            if (piece != null) { bot.task = "repairing a barrier"; return go(bot, game, team, piece) { bot.interact(it, "repair") } }
        }
        // four of a class make a ring: round a good deposit our gatherers work (else near our base), on the site that class is worth (StealingCreationBarriers.bestSite)
        val ready = (5 downTo 1).filter { p.inventory.getAmount(Kind.BARRIER.item(it)) >= StealingCreationBarriers.PIECES && bot.level(Skills.CONSTRUCTION) >= StealingCreation.levelFor(it) }
        if (ready.isNotEmpty()) {
            val worked = claims(game, team, bot).keys.filter { plotClass(game, it) >= 2 }.let { all -> all.filter { plotClass(game, it) >= 3 }.ifEmpty { all } }
            // Keep a destination on the walk to a build site. Re-evaluate it once the ring goes up.
            val advance = game.stock.keys.filter { (game.stock[it] ?: 0) > 0 && !enemyRinged(game, team, it) }
                .minByOrNull { it.getDistance(home(game, other(team))) }
            val anchor = bot.memory.getOrPut("buildAt") {
                lost(game, team).minByOrNull { it.getDistance(p.location) } ?: (if (Random.nextInt(3) == 0) advance else null) ?: worked.randomOrNull() ?: home(game, team)
            } as Location
            val spot = ready.firstNotNullOfOrNull { StealingCreationBarriers.bestSite(game, it, anchor, team) }
            if (spot != null) { bot.task = "building a barrier"; return go(bot, game, team, spot) { bot.memory.remove("buildAt"); bot.interact(it, "build") } }
        }
        if (ready.isEmpty() && !lastMinutes(game)) {
            // a tool out of the first fragment: clay comes some five times as fast as by hand, and a ring takes four
            if (wantsToolFirst(bot)) {
                if (clay(p) == 0) return gather(bot, game, 1)
                if (process(bot, game, toolKind(bot))) { bot.memory.remove("plot"); return }
            }
            // and a better one out of clay two classes above it: a weak tool works good clay half as fast
            if (StealingCreationKiln.usableClass(p, toolKind(bot)) >= StealingCreation.toolClass(p, toolKind(bot)) + 2 && process(bot, game, toolKind(bot))) return
            val c = ringClass(p)
            if (c != null && process(bot, game, Kind.BARRIER, c)) return
            // what breaks off its gathering ([interruptible]) is seen to here: gathering again, it was broken off every tick
            if (armNow(bot, game) && process(bot, game, kit(bot).first())) return
            if (robbed(bot)) return cycle(bot, game, team) { Kind.BARRIER }
            // Keep the plot for a complete set. A high Mining level alone cannot build its walls.
            if (clay(p) < haul(bot) && freeSlots(p) > 0) return gather(bot, game, makes(bot, Kind.BARRIER))
        }
        cycle(bot, game, team) { Kind.BARRIER }
    }

    private val raised = WeakHashMap<StealingCreationGame, HashMap<Location, StealingCreationGame.Team>>()

    /** Where a barrier of [team]'s stood and fell, with clay (or a kiln) still inside worth walling in. */
    private fun lost(game: StealingCreationGame, team: StealingCreationGame.Team): List<Location> {
        val seen = raised.getOrPut(game) { HashMap() }
        for (b in game.barriers.values) seen[b.origin] = b.team
        return seen.filter { (at, whose) -> whose == team && at !in game.barriers && StealingCreationBarriers.siteClass(game, at) >= 2 }.keys.toList()
    }

    /** Pulls down a barrier of the other team's close by, when it walls in something worth having. True if it is at it. */
    private fun breach(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team): Boolean {
        val p = bot.player
        if (!knows(bot, "breach") || !ScCombat.armed(bot)) return false
        val ring = game.barriers.values.filter { it.team != team && it.origin.withinDistance(p.location, 14) && StealingCreationBarriers.siteClass(game, it.origin) >= 3 }
            .minByOrNull { it.origin.getDistance(p.location) } ?: return false
        val piece = ring.pieces.keys.flatMap { Scan.objects(it.x, it.y, it.x, it.y, it.z) { o -> o.id in StealingCreationBarriers.OWN_FACES } }.minByOrNull { it.location.getDistance(p.location) } ?: return false
        bot.task = "pulling down a barrier"
        bot.interact(StealingCreationBarriers.faceFor(piece, p), "attack")
        return true
    }

    /** To the arena's altar, when prayer is nearly out and one is near: it gives prayer, Summoning points and run back. */
    private fun pray(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team): Boolean {
        val p = bot.player
        if (!knows(bot, "altar") || p.skills.prayerPoints > p.skills.getStaticLevel(Skills.PRAYER) * 0.25) return false
        val altar = arena(game).altars.filter { it.location.withinDistance(p.location, 30) && !enemyRinged(game, team, it.location) }.minByOrNull { it.location.getDistance(p.location) } ?: return false
        bot.task = "going to the altar"
        go(bot, game, team, altar) { if (!bot.interact(it, "pray-at")) bot.interact(it, "pray") }
        return true
    }

    private fun pker(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, collector: Boolean) {
        val p = bot.player
        val food = foodCount(p)
        val foodWanted = if (collector) 5 else 2
        val late = game.ticksLeft < 6 * ticksPerMinute
        // kit first: a collector all of it, a blitzer its weapon and ammunition
        val kit = kit(bot).let { if (collector) it else it.take(if (ScCombat.style(bot) == ScStyle.MAGIC) 3 else 2) }
        val missing = kit.filter { needs(p, it) }
        val lowAmmo = missing.any { it in ammunition }
        val restock = lowAmmo && game.ticksLeft > ticksPerMinute
        if (restock || (!late && (missing.isNotEmpty() || food < foodWanted) &&
                !(hasWeapon(p) && food > 0 && Random.nextDouble() < bot.profile.aggression * 0.3))) {
            val order = if (restock) missing.sortedBy { it !in ammunition } else missing
            if (takeFromTables(bot, game, team, order, !late && food < foodWanted)) return
            val kind = order.firstOrNull { StealingCreationKiln.usableClass(p, it) > 0 } ?: Kind.FOOD.takeIf { food < foodWanted && StealingCreationKiln.usableClass(p, it) > 0 }
            if (kind != null && process(bot, game, kind)) return
            // clay too good for the skill that would shape it (gathered on a better gathering level) goes home for the
            // points; then clay of a class it can shape. Holding it and waiting left a PKer bare for the whole game.
            if (clay(p) > 0) return deposit(bot, game, team)
            return gather(bot, game, maxClass = makes(bot, order.firstOrNull() ?: Kind.FOOD))
        }
        // clay in the pack once it is armed makes a familiar, which fights beside it
        if (wantsFamiliar(bot, game) && process(bot, game, Kind.POUCH)) return
        // loot first: clay dropped where someone fell, and food or kit of its own style (so what it drops when it falls
        // is what a player in its role would carry); not the bases' tables: what lies there is the team's store
        val loot = GroundItemManager.getItems().filter { it.isActive && Kind.of(it.id)?.first.let { k -> k != null && (k in kit(bot) || k == Kind.CLAY || k == Kind.FOOD || k == Kind.POTION) } && it.location.withinDistance(p.location, 6) && (!it.isPrivate || it.droppedBy(p)) && game.teamAt(it.location) == null }
            .minByOrNull { it.location.getDistance(p.location) }
        if (loot != null && freeSlots(p) > 0) return bot.pickUp(loot)
        if (carriesLoot(p) && (freeSlots(p) < 3 || clay(p) >= 6 || lastMinutes(game))) return deposit(bot, game, team)
        if (bot.hp < bot.maxHp / 3 && food == 0) { if (!cross(bot, game, team, home(game, team))) bot.walkTo(home(game, team)); return healAtBase(bot, game, team) }
        if (pray(bot, game, team)) return
        val target = if (ScCombat.armed(bot)) ScCombat.pickTarget(bot, game, team, (10 + bot.profile.aggression * 12).toInt()) else null
        if (target != null) return ScCombat.engage(bot, game, team, target)
        if (breach(bot, game, team)) return
        roam(bot, game, team, hunting = true)
    }

    /** Steals from the other team's gatherers out in the field, and carries the takings home. */
    private fun pickpocket(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        val p = bot.player
        if (foodCount(p) < 2 && clay(p) > 0 && game.ticksLeft > 4 * ticksPerMinute && process(bot, game, Kind.FOOD)) return
        if (carriesLoot(p) && (freeSlots(p) < 4 || p.inventory.itemCount() >= 10 || lastMinutes(game))) return deposit(bot, game, team)
        val thieving = bot.level(Skills.THIEVING)
        val mark = game.players.filter { o ->
            game.teamOf(o) != team && o.isActive && game.teamAt(o.location) == null && !game.inFog(o.location) &&
                o.location.withinDistance(p.location, 18) && o.skills.getLevel(Skills.THIEVING) <= thieving + 20 &&
                o.properties.combatPulse.getVictim() == null && ScCombat.odds(bot, game, team, o) > 0.5
        }.minByOrNull { o -> o.location.getDistance(p.location) - (if (o.pulseManager.hasPulseRunning()) 6 else 0) }
        if (mark != null && !p.inCombat() && freeSlots(p) > 0) {
            bot.task = "pickpocketing ${mark.username}"
            bot.interact(mark, "pickpocket")
            bot.acted(Random.nextInt(1, 3))
            return
        }
        if (foodCount(p) < 2 && clay(p) == 0 && game.ticksLeft > 4 * ticksPerMinute) return gather(bot, game, maxClass = makes(bot, Kind.FOOD))
        roam(bot, game, team, hunting = false)
    }

    /** Heads for where the clay is good and the other team gathers, a new spot each time it gets there; anywhere in the arena. */
    private fun roam(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, hunting: Boolean) {
        val p = bot.player
        var to = bot.memory["roam"] as? Location
        if (to == null || bot.near(to, 4) || enemyRinged(game, team, to) || bot.now >= (bot.memory["roamUntil"] as? Int ?: 0)) {
            bot.memory["roamUntil"] = bot.now + 50
            val enemyBase = home(game, other(team))
            val spots = game.stock.filter { (loc, left) -> left > 0 && plotClass(game, loc) >= 2 && !enemyRinged(game, team, loc) }.keys
                // Roll once per candidate. Re-rolling during sort made the comparator inconsistent.
                .associateWith { loc ->
                    plotClass(game, loc) * 10.0 + game.players.count { game.teamOf(it) != team && it.location.withinDistance(loc, 10) } * 15 -
                        loc.getDistance(enemyBase) * (if (hunting) 0.15 else 0.05) + Random.nextDouble(0.0, 25.0)
                }.entries.sortedByDescending { it.value }.map { it.key }
            to = spots.take(6).filter { it != to && !bot.near(it, 4) }.randomOrNull() ?: game.borders.randomLoc
            // now and then a blitzer waits outside the other team's base for the gatherers coming out
            if (hunting && Random.nextInt(5) == 0) to = enemyBase.transform(if (team == StealingCreationGame.Team.BLUE) -9 else 9, if (team == StealingCreationGame.Team.BLUE) -9 else 9, 0)
            // Alternate the two corners away from the bases between hunting trips.
            val trip = (bot.memory["patrol"] as? Int ?: bot.player.index) + 1
            bot.memory["patrol"] = trip
            if (trip % 3 == 0 && spots.isNotEmpty()) {
                val b = game.borders
                val west = trip % 2 == 0
                val corner = Location(if (west) b.southWestX else b.northEastX, if (west) b.northEastY else b.southWestY, p.location.z)
                to = spots.minByOrNull { it.getDistance(corner) }
            }
            bot.memory["roam"] = to
        }
        bot.task = if (hunting) "hunting" else "looking for pockets"
        if (!cross(bot, game, team, to!!)) bot.walkTo(to)
    }

    // ---- the gathering cycle ----------------------------------------------------------------------------------------

    /** gather a haul, make its own kit once it is time, shape what the role makes at a kiln, carry it home, deposit */
    private fun cycle(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, toolsToo: Boolean = false, kind: () -> Kind?) {
        val p = bot.player
        if (armNow(bot, game) && process(bot, game, kit(bot).first())) return
        // a haul shaped at the kiln goes home before the next is gathered: back at the deposits with it, a gatherer
        // carried its making about until the pack was full (28 items once) and lost the lot when it fell
        if (bot.memory["shaped"] == true && clay(p) == 0) {
            if (carriesDepositable(p, toolsToo)) return if (toolsToo) depositEach(bot, game, team) else deposit(bot, game, team)
            bot.memory.remove("shaped")
        }
        // (what a familiar carries can't be pickpocketed)
        if ((haulIn(bot) || robbed(bot)) && !lastMinutes(game) && bot.memory["shaped"] != true && load(bot)) return
        val haulDone = clay(p) >= haul(bot) || freeSlots(p) == 0 || ((lastMinutes(game) || robbed(bot) || bot.memory["shaped"] == true) && clay(p) > 0)
        if (haulDone) {
            if (!lastMinutes(game) && (gearUp(bot, game) || summoning(bot, game))) return
            val k = kind()
            // (barriers stay with the builder, for its ring)
            if (k != null && !lastMinutes(game) && process(bot, game, k)) { if (k != Kind.BARRIER) bot.memory["shaped"] = true; return }
            if (clay(p) > 0 && !lastMinutes(game)) {
                // clay its skill can't shape into that: try anything it can make, else carry it home raw
                val any = produceKinds.firstOrNull { StealingCreationKiln.usableClass(p, it) > 0 }
                if (any != null && Random.nextInt(3) > 0 && process(bot, game, any)) { bot.memory["shaped"] = true; return }
            }
            return if (toolsToo) depositEach(bot, game, team) else deposit(bot, game, team)
        }
        if (carriesDepositable(p, toolsToo) && clay(p) == 0 && game.teamAt(p.location) == team) return deposit(bot, game, team)
        // its time come and still unarmed: a weapon off our tables while it is home, else this haul is clay its skill can
        // make one of (its best gathering skill is often classes above the skill that shapes its weapon)
        val weapon = kit(bot).first()
        if (gearing(bot, game) && needs(p, weapon)) {
            if (game.teamAt(p.location) == team && takeFromTables(bot, game, team, listOf(weapon), false)) return
            return gather(bot, game, maxClass = makes(bot, weapon))
        }
        gather(bot, game)
    }

    /** The haul's clay makes the bot's familiar and, once there is no time for another trip, the scroll that sends its load home. */
    private fun summoning(bot: MinigameBot, game: StealingCreationGame): Boolean {
        if (wantsFamiliar(bot, game)) return process(bot, game, Kind.POUCH)
        val beast = beast(bot.player) ?: return false
        return !beast.container.isEmpty && game.ticksLeft < 6 * ticksPerMinute && knows(bot, "scroll") && !bot.player.inventory.contains(StealingCreationFamiliars.SCROLL, 1) &&
            StealingCreationKiln.usableClass(bot.player, Kind.SCROLL) > 0 && process(bot, game, Kind.SCROLL)
    }

    /** The bot's time to start on its own kit has come ([play] sets it by role). */
    private fun gearing(bot: MinigameBot, game: StealingCreationGame) =
        StealingCreation.GAME_MINUTES * ticksPerMinute - game.ticksLeft >= (bot.memory["gearAt"] as? Int ?: 0)

    /**
     * Once its time has come, a haul's clay goes on the bot's own kit first: each piece it lacks that its skill can shape,
     * then a little food. (One piece a haul, counted when the walk to the kiln began, left most gatherers bare all game:
     * the count was spent before the piece was made.)
     */
    private fun gearUp(bot: MinigameBot, game: StealingCreationGame): Boolean {
        val p = bot.player
        if (!gearing(bot, game)) return false
        val kind = kit(bot).firstOrNull { needs(p, it) && StealingCreationKiln.usableClass(p, it) > 0 }
            ?: Kind.FOOD.takeIf { foodCount(p) < 3 && StealingCreationKiln.usableClass(p, it) > 0 } ?: return false
        return process(bot, game, kind)
    }

    /**
     * Collects from the deposit the bot likes best: high class (the better the bot, the further it goes for it), a tool
     * to hand, few teammates already on it, and enemies about only if it is bold. It keeps to that deposit until the
     * haul is done or the deposit spent.
     */
    private fun gather(bot: MinigameBot, game: StealingCreationGame, maxClass: Int = 5) {
        val p = bot.player
        val team = game.teamOf(p)!!
        var plot = (bot.memory["plot"] as? Location)?.takeIf { (game.stock[it] ?: 0) > 0 && !enemyRinged(game, team, it) }?.let { getScenery(it) }
            ?.takeIf { it.id in Plot.ALL_FULL && classFor(bot, it) in 1..maxClass }
        if (plot == null) {
            val claimed = claims(game, team, bot)
            val base = home(game, team)
            val kilns = arena(game).kilns.map { it.location }.filterNot { enemyRinged(game, team, it) }
            val shunned = (bot.memory["raided"] as? Pair<*, *>)?.let { (at, until) -> if (bot.now < until as Int) at as Location else null }
            var bestScore = Double.NEGATIVE_INFINITY
            for ((loc, left) in game.stock) {
                if (left <= 0 || enemyRinged(game, team, loc) || shunned?.withinDistance(loc, 8) == true) continue
                val o = getScenery(loc) ?: continue
                val clazz = classFor(bot, o)
                if (clazz == 0 || clazz > maxClass) continue
                val tool = Plot.of(o.id)?.let { StealingCreation.toolClass(p, it.tool) } ?: 1
                val enemies = game.players.count { game.teamOf(it) != team && it.location.withinDistance(loc, 6) }
                val via = kilns.minOfOrNull { loc.getDistance(it) + it.getDistance(base) } ?: loc.getDistance(base)
                val score = Math.pow(clazz.toDouble(), 1.6) * 12 * (if (tool == 0 && clazz > 1) 0.4 else 1.0) -
                    loc.getDistance(p.location) * 0.35 - via * 0.18 - (claimed[loc] ?: 0) * 32 +
                    enemies * (if (bot.profile.aggression > 0.5) 6 else -12) + Random.nextDouble(0.0, 14.0)
                if (score > bestScore) { bestScore = score; plot = o }
            }
            bot.memory["plot"] = plot?.location
        }
        val target = plot ?: return run { goHome(bot, game, team) }
        bot.task = "gathering"
        go(bot, game, team, target) { if (!bot.interact(it, "collect")) bot.reachThen(it) { game.gather(p, target) } }
    }

    /** Chased off the deposit it was working: it leaves that corner alone a while. */
    fun raided(bot: MinigameBot, game: StealingCreationGame) {
        val at = bot.memory.remove("plot") as? Location ?: return
        if (bot.player.location.withinDistance(at, 8) && bot.profile.competence != Competence.NOVICE) bot.memory["raided"] = at to bot.now + RAIDED
    }

    /** ticks a gatherer keeps away from where it was raided */
    private const val RAIDED = 150

    /** The clay class the bot can take from [o], or 0 when its level is short. */
    private fun classFor(bot: MinigameBot, o: Scenery): Int =
        if (o.id == StealingCreation.FRAGMENTS) 1 else Plot.of(o.id)?.let { t -> val c = t.classOf(o.id); if (bot.level(t.skill) >= StealingCreation.levelFor(c)) c else 0 } ?: 0

    private fun plotClass(game: StealingCreationGame, loc: Location): Int {
        val o = getScenery(loc) ?: return 0
        return if (o.id == StealingCreation.FRAGMENTS) 1 else Plot.of(o.id)?.classOf(o.id) ?: 0
    }

    /** The deposits the bot's teammates are working, with how many on each. */
    private fun claims(game: StealingCreationGame, team: StealingCreationGame.Team, except: MinigameBot): Map<Location, Int> =
        StealingCreationBots.bots.filter { it !== except && game.teamOf(it.player) == team }.mapNotNull { it.memory["plot"] as? Location }.groupingBy { it }.eachCount()

    /** Shapes one clay into [kind] at the nearest kiln; false if it can't (no usable clay, no kiln). */
    private fun process(bot: MinigameBot, game: StealingCreationGame, kind: Kind, ring: Int? = null): Boolean {
        val p = bot.player
        if (StealingCreationKiln.usableClass(p, kind) == 0) return false
        val kiln = arena(game).kilns.filter { !enemyRinged(game, game.teamOf(p)!!, it.location) }.minByOrNull { it.location.getDistance(p.location) } ?: return false
        bot.task = "shaping ${kind.label.lowercase()}"
        fun shape() {
            if (ring == null) StealingCreationKiln.make(p, game, kind)
            else if (kind == Kind.BARRIER && ringClass(p) == ring) StealingCreationKiln.make(p, game, Kind.BARRIER, ring)
        }
        if (p.location.withinDistance(kiln.location, 2)) shape()
        else go(bot, game, game.teamOf(p)!!, kiln) { bot.reachThen(it) { shape() } }
        return true
    }

    private fun deposit(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        val table = arena(game).depositTable[team] ?: return
        bot.task = "depositing"
        bot.memory.remove("tableTries")
        bot.memory.remove("plot")
        go(bot, game, team, table) { if (!bot.interact(it, "deposit-all")) bot.reachThen(it) { game.deposit(bot.player) } }
    }

    /** A plain deposit keeps gathering tools; a supplier hands each item over by using it on the table. */
    private fun depositEach(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        val p = bot.player
        val tool = p.inventory.toArray().filterNotNull().firstOrNull { Kind.of(it.id)?.first in Kind.GATHER_TOOLS }
        val table = arena(game).depositTable[team] ?: return
        if (tool == null) return deposit(bot, game, team)
        bot.task = "stocking the tool table"
        go(bot, game, team, table) { if (!bot.useItemOn(tool.id, it)) bot.reachThen(it) { game.deposit(p, tool.id) } }
    }

    private fun takeFromTables(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, missing: List<Kind>, wantFood: Boolean): Boolean {
        val p = bot.player
        val store = game.stores[team] ?: return false
        // the score cost of a withdrawal is the deposit's; a PKer still takes kit, as players did
        val wanted = missing + if (wantFood) listOf(Kind.FOOD) else emptyList()
        for (k in wanted) {
            val id = store.keys.filter { Kind.of(it)?.first == k && (store[it] ?: 0) > 0 }.maxByOrNull { Kind.of(it)!!.second } ?: continue
            val loc = game.tableFor(team, id) ?: continue
            val table = getScenery(loc) ?: continue
            val lying = GroundItemManager.getItems().firstOrNull { it.isActive && it.id == id && it.location == loc } ?: continue
            // a table it has clicked at a dozen times for nothing (no way to it from where it stands) is left for the kiln
            val tries = (bot.memory["tableTries"] as? Int ?: 0) + 1
            bot.memory["tableTries"] = tries
            if (tries > 12) { if (tries > 150) bot.memory.remove("tableTries"); return false }
            bot.task = "taking ${k.label.lowercase()}"
            // the deposit lies on its table: Take is the withdrawal, the click a person makes; runes and arrows by the handful
            // (a person's Take asks how many: the bot's answer is sixty)
            go(bot, game, team, table) {
                if (k.stackable) p.pulseManager.run(object : MovementPulse(p, lying, DestinationFlag.ITEM) { override fun pulse(): Boolean { game.withdraw(p, id, 60); return true } })
                else bot.interact(lying, "take")
            }
            return true
        }
        return false
    }

    private fun healAtBase(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        val p = bot.player
        if (game.teamAt(p.location) != team) return
        val mystic = RegionManager.getLocalNPCs(p.location, 10).firstOrNull { it.id in StealingCreation.BASE_MYSTICS } ?: return
        bot.task = "healing"
        bot.interact(mystic, "talk-to")
    }

    // ---- getting about ----------------------------------------------------------------------------------------------

    /**
     * Gets to [node] and does [then] there. Crossing our base's edge (out to the field, or home) goes through our force
     * field with Pass-through, as players cross it; a far target is walked toward first, a span at a time.
     */
    private fun go(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, node: Scenery, then: (Scenery) -> Unit) {
        if (cross(bot, game, team, node.location)) return
        if (!bot.near(node.location, 18)) return bot.walkTo(node.location)
        then(node)
    }

    /** Heads into our base, through our force field. */
    fun goHome(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        if (!cross(bot, game, team, home(game, team))) bot.walkTo(home(game, team))
    }

    /** True when the bot stands at one of our force fields, ready to pass through. */
    fun atField(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) =
        arena(game).fields[team]?.any { bot.player.location.withinDistance(it.location, 1) } == true

    /** True if the way to [dest] crosses our base's edge, after clicking Pass-through on the nearest of our fields. */
    private fun cross(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, dest: Location): Boolean {
        val p = bot.player
        // out of (or into) one of our own barrier rings first, by its door
        if (throughRing(bot, game, team, dest)) return true
        val inside = game.teamAt(p.location) == team
        if (inside == (game.teamAt(dest) == team)) return false
        // out by a gap nobody is camping, when there is one
        val camped = { f: Scenery -> if (inside && game.players.any { game.teamOf(it) != team && it.isActive && it.location.withinDistance(f.location, 8) }) 40 else 0 }
        val field = arena(game).fields[team]?.minByOrNull { it.location.getDistance(p.location) + it.location.getDistance(dest) / 4 + camped(it) } ?: return false
        bot.task = "passing through the ${team.label} force field"
        // the field is a wall on the outer edge of its tile, which is inside the base: Pass-through takes whoever stands
        // on that tile out, and whoever stands on the tile across the wall in. From any other tile (a diagonal counted
        // as "beside it" once, and bots stood there until the game ended) the pass goes nowhere useful.
        val across = when (field.rotation) { 0 -> field.location.transform(-1, 0, 0); 1 -> field.location.transform(0, 1, 0); 2 -> field.location.transform(1, 0, 0); else -> field.location.transform(0, -1, 0) }
        val front = if (inside) field.location else across
        if (p.location != front) { bot.walkTo(front); return true }
        p.pulseManager.clear()
        val pass = InteractionListeners.get(field.id, IntType.SCENERY.ordinal, "pass-through")
        if (pass != null) pass.invoke(p, field) else bot.interact(field, "pass-through")
        return true
    }

    /** The barrier ring enclosing [loc], if any. */
    private fun ringAt(game: StealingCreationGame, loc: Location) = game.barriers.values.firstOrNull { it.encloses(loc) }

    /**
     * True if the way to [dest] goes into or out of one of our barrier rings, after clicking Go-through on its nearest
     * door (only the builder's team passes). An enemy ring is a wall: [enemyRinged] keeps the bots from choosing what is in one.
     */
    private fun throughRing(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, dest: Location): Boolean {
        val p = bot.player
        val mine = ringAt(game, p.location)
        val theirs = ringAt(game, dest)
        if (mine === theirs) return false
        val ring = mine ?: theirs ?: return false
        if (ring.team != team) return false
        val door = ring.pieces.keys.flatMap { Scan.objects(it.x, it.y, it.x, it.y, it.z) { o -> o.id in StealingCreationBarriers.DOORS } }
            .minByOrNull { it.location.getDistance(p.location) } ?: return false
        // from inside our base the force field comes first: walking for the door from there, bots stood in their base
        // until the game ended (in 21 games of 30), and once a team deposited nothing for it
        if (game.teamAt(p.location) != game.teamAt(door.location)) return false
        bot.task = "going through our barrier"
        if (!bot.near(door.location, 1)) { bot.walkTo(door.location); return true }
        p.pulseManager.clear()
        val through = InteractionListeners.get(door.id, IntType.SCENERY.ordinal, "go-through")
        if (through != null) through.invoke(p, door) else bot.interact(door, "go-through")
        return true
    }

    private fun enemyRinged(game: StealingCreationGame, team: StealingCreationGame.Team, loc: Location) = ringAt(game, loc)?.let { it.team != team } == true

    // ---- what to make -----------------------------------------------------------------------------------------------

    private val produceKinds = listOf(Kind.FOOD, Kind.ARROWS, Kind.ELEMENTAL_RUNES, Kind.POTION, Kind.SCIMITAR, Kind.HELM, Kind.COIF, Kind.HAT)

    /** What a skiller shapes: the item its best making skill handles. */
    private fun produceKind(bot: MinigameBot): Kind =
        bot.memory.getOrPut("produce") { produceKinds.maxByOrNull { bot.level(it.skill) + Random.nextInt(10) }!! } as Kind

    /** The gathering tool for the skill the bot gathers best. */
    private fun toolKind(bot: MinigameBot): Kind = Plot.values().maxByOrNull { bot.level(it.skill) }!!.tool

    private fun wantsToolFirst(bot: MinigameBot) = StealingCreation.toolClass(bot.player, toolKind(bot)) == 0 && StealingCreationKiln.usableClass(bot.player, toolKind(bot)) > 0

    /** What the team's tables lack most, for a supplier: a tool of each kind, then fighting kit of every style, then food. */
    private fun lacking(game: StealingCreationGame, team: StealingCreationGame.Team, bot: MinigameBot): Kind? {
        val store = game.stores[team] ?: return null
        fun has(k: Kind) = store.keys.count { Kind.of(it)?.first == k }
        val order = Kind.GATHER_TOOLS + listOf(Kind.SCIMITAR, Kind.PLATEBODY, Kind.PLATELEGS, Kind.HELM, Kind.FOOD, Kind.FOOD, Kind.BOW, Kind.ARROWS,
            Kind.STAFF, Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES, Kind.LEATHER_BODY, Kind.ROBE_TOP, Kind.POTION)
        return order.filter { StealingCreationKiln.usableClass(bot.player, it) > 0 }.minByOrNull { has(it) }
    }

    private fun weaponKind(bot: MinigameBot): Kind = bot.memory.getOrPut("weapon") { listOf(Kind.SCIMITAR, Kind.SCIMITAR, Kind.WARHAMMER, Kind.DAGGER).random() } as Kind

    /** The bot's own kit, weapon and ammunition first: what its style fights with and wears. */
    private fun kit(bot: MinigameBot): List<Kind> = when (ScCombat.style(bot)) {
        ScStyle.MELEE -> listOf(weaponKind(bot), Kind.PLATEBODY, Kind.PLATELEGS, Kind.HELM)
        ScStyle.RANGED -> listOf(Kind.BOW, Kind.ARROWS, Kind.LEATHER_BODY, Kind.CHAPS, Kind.COIF)
        ScStyle.MAGIC -> listOf(Kind.STAFF, Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES, Kind.ROBE_TOP, Kind.ROBE_BOTTOM, Kind.HAT)
    }

    /** The best class of clay the bot's skill shapes into [k]. */
    private fun makes(bot: MinigameBot, k: Kind): Int = (5 downTo 1).first { bot.level(k.skill) >= StealingCreation.levelFor(it) }

    /** Whether the bot still lacks [k]: ammunition and runes run low, the rest is worn or not. */
    private val ammunition = setOf(Kind.ARROWS, Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES)

    internal fun needs(p: Player, k: Kind): Boolean = when (k) {
        Kind.ARROWS -> (p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.takeIf { Kind.ARROWS.classOf(it.id) > 0 }?.amount ?: 0) +
            (1..5).sumOf { p.inventory.getAmount(Kind.ARROWS.item(it)) } < 30
        Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES -> p.inventory.getAmount(k.first) < 36
        else -> !worn(p, k)
    }

    // ---- reading the bot --------------------------------------------------------------------------------------------

    private fun clay(p: Player) = (1..5).sumOf { p.inventory.getAmount(Kind.CLAY.item(it)) }

    private fun foodCount(p: Player) = FOODS.sumOf { p.inventory.getAmount(it) }

    private fun haul(bot: MinigameBot): Int = bot.memory.getOrPut("haul") {
        // a builder's is two rings
        if (StealingCreationBots.role(bot) == ScRole.BARRIER) StealingCreationBarriers.PIECES * 2 else Random.nextInt(5, 14)
    } as Int

    private fun haulIn(bot: MinigameBot) = clay(bot.player) >= haul(bot)

    /** time to carry everything home: the arena can be 128 tiles across */
    private fun lastMinutes(game: StealingCreationGame) = game.ticksLeft < 3 * ticksPerMinute

    private fun carriesDepositable(p: Player, toolsToo: Boolean) = p.inventory.toArray().filterNotNull().any { val k = Kind.of(it.id)?.first; k != null && (toolsToo || k !in Kind.GATHER_TOOLS) }

    /** Clay or items worth depositing that the bot is not keeping for itself (its food, runes and arrows stay). */
    private fun carriesLoot(p: Player) = p.inventory.toArray().filterNotNull().any { val k = Kind.of(it.id)?.first; k != null && k !in Kind.GATHER_TOOLS && k != Kind.POUCH && k != Kind.SCROLL && k != Kind.FOOD && k != Kind.ELEMENTAL_RUNES && k != Kind.CATALYTIC_RUNES }

    fun hasWeapon(p: Player) = p.equipment.toArray().filterNotNull().any { Kind.of(it.id)?.first in ScCombat.WEAPONS }
    private fun worn(p: Player, k: Kind) = (p.equipment.toArray() + p.inventory.toArray()).filterNotNull().any { Kind.of(it.id)?.first == k }

    /** Puts on what of its kit it carries, when better than what it wears (and its arrows, once it holds a bow). */
    private fun wieldBest(bot: MinigameBot) {
        val p = bot.player
        val kit = kit(bot)
        for (item in p.inventory.toArray().filterNotNull()) {
            val (k, c) = Kind.of(item.id) ?: continue
            if (k !in kit || k == Kind.ELEMENTAL_RUNES || k == Kind.CATALYTIC_RUNES) continue
            if (k == Kind.ARROWS && p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.let { Kind.of(it.id)?.first } != Kind.BOW) continue
            val wearing = p.equipment.toArray().filterNotNull().mapNotNull { Kind.of(it.id) }.filter { it.first == k }.maxOfOrNull { it.second } ?: 0
            if (k == Kind.ARROWS || c > wearing) bot.wield(item.id)
        }
    }

    fun home(game: StealingCreationGame, team: StealingCreationGame.Team): Location {
        val b = game.baseOf(team)
        return Location((b.southWestX + b.northEastX) / 2, (b.southWestY + b.northEastY) / 2, 0)
    }
}
