package content.minigame.stealingcreation

import content.minigame.stealingcreation.StealingCreation.Kind
import content.minigame.stealingcreation.StealingCreation.Plot
import core.api.*
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.RegionZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.tools.RandomFunction
import core.tools.ticksPerMinute

/**
 * One game: an instance of the arena, two teams, twenty minutes. Scores are per player; a team's score is the sum, and
 * the winning team's players get ten percent more before the score turns into reward points.
 */
class StealingCreationGame @JvmOverloads constructor(blueTeam: List<Player>, redTeam: List<Player>, recordedPlan: List<Int>? = null) {
    enum class Team(val label: String, val cape: Int) { BLUE("blue", StealingCreation.BLUE_CAPE), RED("red", StealingCreation.RED_CAPE) }

    /** chunks a side: the arena grows with the player count ([StealingCreationLayout.sizeFor]) */
    val size = StealingCreationLayout.sizeFor(blueTeam.size + redTeam.size)
    /** the template chunk each of the arena's cells copies (academy: kept for the RL kernel's golden files, platform.rl.Sc) */
    val plan = recordedPlan?.let { StealingCreationLayout.recorded(size, it) } ?: StealingCreationLayout.plan(size)
    val regions: List<DynamicRegion> = StealingCreationLayout.build(size, plan)
    val region: DynamicRegion = regions[0]
    val base: Location = region.baseLocation
    /** the arena's tiles: a square of [size] chunks from [base] */
    val borders = ZoneBorders(base.x, base.y, base.x + size * 8 - 1, base.y + size * 8 - 1)
    /** the fog banks' footprints: inside one you can neither attack nor be attacked */
    val fogs = ArrayList<ZoneBorders>()
    private val mystics = ArrayList<NPC>()
    // in the pens' order: by a player's identity hash, the order everyone entered (and drew a start tile) and ticked in
    // changed from one run of a seeded game to the next
    val teams: HashMap<Player, Team> = LinkedHashMap<Player, Team>().apply { blueTeam.forEach { put(it, Team.BLUE) }; redTeam.forEach { put(it, Team.RED) } }
    val scores = HashMap<Player, Int>()
    /** academy: this game on the spectator page's fights and in its result line (platform.live.Games) */
    val id = platform.live.Games.newId("stealing_creation")
    /** what each base's tables hold: item id -> count */
    val stores = mapOf(Team.BLUE to HashMap<Int, Int>(), Team.RED to HashMap<Int, Int>())
    /** One outstanding request per player. A supplier can carry an order for a minute.
     * A delivery goes onto the shared table and costs the ordinary withdrawal points. */
    private class Order(val kind: Kind, val expires: Int, var carrier: Player? = null, var retry: Int = 0)
    private val orders = linkedMapOf<Player, Order>()

    internal fun request(player: Player, kind: Kind): Boolean {
        val team = teamOf(player) ?: return false
        if (player.isArtificial || of(player) !== this || teamAt(player.location) != team ||
            ticksLeft <= ticksPerMinute || StealingCreation.ITEM_TABLES.values.none { kind in it }) return false
        if (stores.getValue(team).any { (id, count) -> count > 0 && Kind.of(id)?.first == kind }) {
            sendMessage(player, "Your team already has that on the table.")
            return false
        }
        if (orders[player]?.kind != kind || ticksLeft <= orders.getValue(player).expires) {
            orders.remove(player)
            orders[player] = Order(kind, ticksLeft - 3 * ticksPerMinute)
        }
        sendMessage(player, "Requested ${kind.label.lowercase()}. Check this table when it arrives.")
        return true
    }

    /** Take the oldest feasible request. An interrupted trip can be picked up by another supplier. */
    internal fun orderFor(maker: Player): Kind? {
        if (orders.isEmpty() || ticksLeft <= ticksPerMinute) return null
        val team = teamOf(maker) ?: return null
        orders.entries.removeIf { (owner, order) -> ticksLeft <= order.expires || teamOf(owner) == null }
        for ((owner, order) in orders) {
            if (teamOf(owner) != team || owner === maker) continue
            if (order.carrier != null && ticksLeft > order.retry && teamOf(order.carrier!!) == team) {
                if (order.carrier === maker) return order.kind
                continue
            }
            if (StealingCreationKiln.usableClass(maker, order.kind) < 1) continue
            order.carrier = maker
            order.retry = ticksLeft - ticksPerMinute
            return order.kind
        }
        return null
    }

    private fun delivered(team: Team, kind: Kind) {
        if (orders.isEmpty()) return
        val owner = orders.entries.firstOrNull { (owner, order) ->
            teamOf(owner) == team && order.kind == kind && ticksLeft > order.expires
        }?.key ?: return
        orders.remove(owner)
        sendMessage(owner, "Your team deposited ${kind.label.lowercase()}. Take it from the table at your base.")
    }

    /** the bases' take tables by location (the table's loc id), and what each shows: item id -> its ground item on the table */
    val tables = HashMap<Location, Int>()
    private val shown = HashMap<Location, HashMap<Int, GroundItem>>()
    /** clay left in each deposit object, by its location */
    val stock = HashMap<Location, Int>()
    /** the barriers standing, by their ring's south-west corner, and each of their pieces by its tile */
    val barriers = HashMap<Location, StealingCreationBarriers.Barrier>()
    val barrierPieces = HashMap<Location, StealingCreationBarriers.Barrier>()
    private val damageSeen = HashMap<Player, HashMap<Int, Int>>()
    var ticksLeft = StealingCreation.GAME_MINUTES * ticksPerMinute
    /** academy: the clock's whole length, set at the start (the RL rows' time left is a share of it, platform.rl.Sc) */
    var length = ticksLeft
    /** academy: each player's game in numbers, for the RL members' live check (platform.rl.Seats.result): clay gathered,
     *  points deposited (a familiar's scroll's too), items made at a kiln, players of the other team killed */
    val tally = HashMap<Player, IntArray>()
    fun tally(p: Player) = tally.getOrPut(p) { IntArray(4) }
    var active = false
    /** ticks since a person (not a bot) was last in the game: at [ABANDON_SECONDS] the game ends, so bots never hold the arena */
    private var unattended = 0
    private var shownSeconds = -1
    val zone = Arena()
    /** the result once the game has ended: player -> reward points paid */
    val rewards = HashMap<Player, Int>()

    val players get() = teams.keys
    fun teamOf(player: Player): Team? = teams[player]
    fun score(player: Player) = scores[player] ?: 0
    fun teamScore(team: Team?) = teams.filterValues { it == team }.keys.sumOf { score(it) }
    fun baseOf(team: Team): ZoneBorders {
        val c = if (team == Team.BLUE) 0 else StealingCreationLayout.redBaseChunk(size) * 8
        return ZoneBorders(base.x + c, base.y + c, base.x + c + 7, base.y + c + 7)
    }
    fun inFog(loc: Location) = fogs.any { it.insideBorder(loc) }
    fun teamAt(loc: Location): Team? = Team.values().firstOrNull { baseOf(it).insideBorder(loc) }

    /** each base's tiles with a way out to its force fields, found once a game */
    private val roomy = HashMap<Team, List<Location>>()

    /**
     * A tile in [team]'s base to start or wake on, one its player can walk out of: the exit portal, a tool table and the
     * base's corner shut one tile in (blue's 1,0 and red's turned copy), and a bot put there stood in it all game.
     */
    fun spawnIn(team: Team): Location = roomy.getOrPut(team) {
        val b = baseOf(team)
        val ids = if (team == Team.BLUE) StealingCreationLayout.BLUE_FIELDS else StealingCreationLayout.RED_FIELDS
        // walked from the force fields' own tiles, which lie inside the base
        val seen = regions.flatMap { it.assembleObjectList(0) }.filter { it.id in ids && b.insideBorder(it.location) }.map { it.location }.toHashSet()
        val todo = ArrayDeque(seen)
        while (todo.isNotEmpty()) {
            val l = todo.removeFirst()
            for (d in arrayOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                val n = l.transform(d.stepX, d.stepY, 0)
                if (b.insideBorder(n) && n !in seen && d.canMoveFrom(l.z, l.x, l.y) { z, x, y -> RegionManager.getClippingFlag(z, x, y) }) { seen.add(n); todo.add(n) }
            }
        }
        seen.toList()
    }.randomOrNull() ?: baseOf(team).randomWalkableLoc

    fun start() {
        // the whole arena is multi-combat, as in 2009
        val multi = RegionZone(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance(), borders)
        regions.forEach { it.flagActive(); it.regionZones.add(RegionZone(zone, borders)); it.regionZones.add(multi) }
        for (o in regions.flatMap { it.assembleObjectList(0) }) {
            if (o.id in Plot.ALL_FULL) stock[o.location] = StealingCreation.plotStock(StealingCreation.depositClass(o.id), teams.size)
            if (o.id == StealingCreationLayout.FOG_LOC) fogs.add(ZoneBorders(o.location.x, o.location.y, o.location.x + StealingCreationLayout.FOG_SIZE - 1, o.location.y + StealingCreationLayout.FOG_SIZE - 1))
            if (o.id in TABLE_KINDS) tables[o.location] = o.id
        }
        for (team in Team.values()) {
            val b = baseOf(team)
            val (ox, oy) = if (team == Team.BLUE) StealingCreationLayout.MYSTIC_OFFSET else StealingCreationLayout.RED_MYSTIC_OFFSET
            val npc = NPC.create(StealingCreation.BASE_MYSTIC, Location(b.southWestX + ox, b.southWestY + oy, 0))
            npc.isWalks = false
            npc.init()
            mystics.add(npc)
        }
        active = true
        length = ticksLeft
        for ((p, team) in teams) enter(p, team)
        submitWorldPulse(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!active) return true
                tick()
                return !active
            }
        })
    }

    private fun enter(p: Player, team: Team) {
        // nothing from outside comes in, by any way in (a stile checks, but a login or a bot can land straight in a pen)
        StealingCreation.storeOwnItems(p)
        // damage counts from here: a player's impact log lasts until they die, so what it holds from an earlier game or
        // fight is seen already (each game scores only the damage done in it)
        damageSeen[p] = HashMap(p.impactHandler.playerImpactLog)
        setAttribute(p, ATTR, this)
        playing.incrementAndGet()
        setAttribute(p, StealingCreation.IN_ARENA, true)
        p.properties.teleportLocation = spawnIn(team)
        p.equipment.replace(Item(team.cape), 1)
        registerLogoutListener(p, "sc-game") { leave(it, true) }
        // the spellbook and the autocast menu count elemental runes while this varbit is set
        setVarbit(p, VARBIT_IN_GAME, team.ordinal + 1)
        setVarp(p, VARP_TIMER, secondsLeft())
        // each game's kiln starts at Make 1, whatever the last game left chosen
        setVarp(p, StealingCreationKiln.Window.VARP_QTY, 0, true)
        sendMessage(p, "The game has begun. You are on the ${team.label} team; gather sacred clay and bring it home.")
    }

    /** The game's time left in real seconds, rounded up (what the timer at the top of the screen shows). */
    fun secondsLeft() = (ticksLeft.toLong() * core.tools.tick + 999).div(1000).toInt().coerceAtLeast(0)
    /** The ticks left in the timer's seconds (rounded up) at the source game's 600 ms tick: what a game's rules and a
     *  row read, alike on a world of any clock (the varp timer shows the world's own seconds). */
    fun gameSeconds() = ((ticksLeft.toLong() * 600 + 999) / 1000).toInt().coerceAtLeast(0)

    private fun tick() {
        ticksLeft--
        val secs = secondsLeft()
        if (secs != shownSeconds) { shownSeconds = secs; players.forEach { setVarp(it, VARP_TIMER, secs) } }
        settleDamage()
        for (p in players) { val fogged = if (inFog(p.location)) 1 else 0; if (getVarp(p, VARP_FOG) != fogged) setVarp(p, VARP_FOG, fogged) }
        if (ticksLeft > 0 && ticksLeft % (5 * ticksPerMinute) == 0) players.forEach { sendMessage(it, "${ticksLeft / ticksPerMinute} minutes remain.") }
        if (ticksLeft == ticksPerMinute) players.forEach { sendMessage(it, "One minute remains. Deposit what you hold!") }
        unattended = if (players.any { !it.isArtificial }) 0 else unattended + 1
        if (ticksLeft <= 0 || players.isEmpty() || unattended >= ABANDON_SECONDS * ticksPerMinute / 60) end()
    }

    /** Five points per point of damage done to an opponent: read off the victims' impact logs since the last look. */
    private fun settleDamage() {
        for (victim in players) {
            val seen = damageSeen.getOrPut(victim) { HashMap() }
            for ((uid, total) in victim.impactHandler.playerImpactLog) {
                val before = seen[uid] ?: 0
                if (total <= before) continue
                seen[uid] = total
                val dealer = players.firstOrNull { it.details.uid == uid } ?: continue
                if (teams[dealer] != teams[victim]) addScore(dealer, StealingCreation.DAMAGE_POINTS * (total - before), null)
            }
        }
    }

    /**
     * [points] more (or fewer) on [player]'s score, which falls below zero when they take more out of the base than they
     * have earned, as RuneScape's did: held at zero, a stack taken out and put straight back would pay its whole worth.
     */
    fun addScore(player: Player, points: Int, reason: String?) {
        scores[player] = score(player) + points
        if (reason != null) sendMessage(player, "${if (points < 0) "You lose" else "You earn"} ${Math.abs(points)} points for $reason. Your score: ${score(player)}.")
    }

    // ---- gathering ----

    /** Starts gathering from [plot] if the player has the class and the tool allows it. */
    fun gather(player: Player, plot: Scenery) {
        val left = stock[plot.location] ?: 0
        if (left <= 0) { sendMessage(player, "There is no sacred clay left here."); return }
        if (plot.id == StealingCreation.FRAGMENTS) {
            take(player, plot, 1)
            return
        }
        val type = Plot.of(plot.id) ?: return
        val clazz = type.classOf(plot.id)
        if (getStatLevel(player, type.skill) < StealingCreation.levelFor(clazz)) {
            sendMessage(player, "You need a ${core.game.node.entity.skill.Skills.SKILL_NAME[type.skill]} level of ${StealingCreation.levelFor(clazz)} to gather class $clazz clay here.")
            return
        }
        if (freeSlots(player) == 0) { sendMessage(player, "Your inventory is too full to hold any more clay."); return }
        val tool = StealingCreation.toolClass(player, type.tool)
        sendMessage(player, if (tool == 0) "You start to ${type.verb} the clay with your bare hands..." else "You ${type.verb} at the clay...")
        player.pulseManager.run(object : Pulse(1, player, plot) {
            var ticks = 0
            override fun pulse(): Boolean {
                if (!active || (stock[plot.location] ?: 0) <= 0) return true
                if (ticks % 4 == 0) animate(player, type.animation(tool))
                if (++ticks % 4 != 0) return false
                // a tool of the clay's class succeeds about every other roll; bare hands or a weak tool rarely
                val chance = if (tool == 0) 6 else 20 + 30 * tool / clazz
                if (platform.rl.Rolls.with(player) { RandomFunction.random(100) } >= chance) return false // academy: an RL game's own rolls (platform.rl.Sc)
                take(player, plot, clazz)
                return freeSlots(player) == 0 || (stock[plot.location] ?: 0) <= 0
            }
            override fun stop() { super.stop(); resetAnimator(player) }
        })
    }

    private fun take(player: Player, plot: Scenery, clazz: Int) {
        if (freeSlots(player) == 0) { sendMessage(player, "Your inventory is too full to hold any more clay."); return }
        if (player.inventory.add(Item(Kind.CLAY.item(clazz)))) {
            addScore(player, StealingCreation.GATHER_POINTS * clazz, "gathering class $clazz clay")
            tally(player)[0]++
            val left = (stock[plot.location] ?: 1) - 1
            stock[plot.location] = left
            if (left <= 0) {
                val emptyId = if (plot.id == StealingCreation.FRAGMENTS) StealingCreation.FRAGMENTS_EMPTY else Plot.of(plot.id)!!.emptyOf(plot.id)
                SceneryBuilder.replace(plot, Scenery(emptyId, plot.location, plot.type, plot.rotation))
                sendMessage(player, "The sacred clay here is spent.")
            }
        }
    }

    fun remainingClayReport(): String {
        val byClass = IntArray(6)
        for ((loc, left) in stock) {
            val obj = getScenery(loc) ?: continue
            val c = if (obj.id == StealingCreation.FRAGMENTS) 1 else Plot.of(obj.id)?.classOf(obj.id) ?: 0
            if (c > 0) byClass[c] += left
        }
        return "Clay left in the arena: " + (1..5).joinToString(", ") { "class $it: ${byClass[it]}" } + "."
    }

    // ---- the base ----

    /** What the deposit table's options put in (academy: the cache's table has Deposit-all only; server/tools/cache Edits adds the rest). */
    enum class Deposit {
        /** everything but the best gathering tool of each kind the player can use (as 2009: the lower ones go in too) */
        ALL,
        /** only the clay */
        CLAY,
        /** only the gathering tools the player won't use: the lower ones, and those past their level */
        TOOLS,
        /** all but a fighter's kit: the best tools, food, potions, and the ammunition or runes for the weapon they wield */
        ALL_BUT_KIT,
    }

    /**
     * Deposits the player's inventory by [mode] (what they wear stays on), or only [only] when given; clay pays 15 a
     * class, items 30, and runes and arrows the same per fifteen (two points each a class).
     */
    fun deposit(player: Player, only: Int? = null, mode: Deposit = Deposit.ALL): Int {
        val team = teams[player] ?: return 0
        val kept = when {
            only != null || mode == Deposit.CLAY -> emptySet()
            mode == Deposit.ALL_BUT_KIT -> keptTools(player) + keptKit(player)
            else -> keptTools(player)
        }
        var points = 0
        for (item in player.inventory.toArray()) {
            if (item == null) continue
            if (only != null && item.id != only) continue
            val (kind, clazz) = Kind.of(item.id) ?: continue
            if (mode == Deposit.CLAY && kind != Kind.CLAY) continue
            if (mode == Deposit.TOOLS && kind !in Kind.GATHER_TOOLS) continue
            if (item.slot in kept) continue
            if (!player.inventory.remove(item)) continue
            stores[team]!!.merge(item.id, item.amount, Int::plus)
            show(team, item.id)
            delivered(team, kind)
            points += worth(kind, clazz, item.amount)
        }
        if (points == 0) sendMessage(player, "You have nothing to deposit.") else addScore(player, points, "depositing")
        tally(player)[1] += points
        return points
    }

    /** A clay deposit scroll's work: everything in [container] (a clay familiar's) goes to [player]'s team store, scoring as a deposit. */
    fun depositFrom(player: Player, container: core.game.container.Container): Int {
        val team = teams[player] ?: return 0
        var points = 0
        for (item in container.toArray()) {
            if (item == null) continue
            val (kind, clazz) = Kind.of(item.id) ?: continue
            if (!container.remove(item)) continue
            stores[team]!!.merge(item.id, item.amount, Int::plus)
            show(team, item.id)
            delivered(team, kind)
            points += worth(kind, clazz, item.amount)
        }
        if (points > 0) addScore(player, points, "your familiar's load sent home")
        tally(player)[1] += points
        return points
    }

    /** What [amount] of [kind] at [clazz] pays to deposit (and costs to take back): runes and arrows by the single one. */
    private fun worth(kind: Kind, clazz: Int, amount: Int): Int =
        (if (kind == Kind.CLAY) StealingCreation.DEPOSIT_CLAY_POINTS else StealingCreation.DEPOSIT_ITEM_POINTS) * clazz * amount / (if (kind.stackable) kind.perClay else 1)

    /** The inventory slots Deposit-all-but-kit also keeps: food, potions, and the arrows or runes the wielded weapon fires. */
    private fun keptKit(player: Player): Set<Int> {
        val weapon = player.equipment.get(core.game.container.impl.EquipmentContainer.SLOT_WEAPON)?.let { Kind.of(it.id)?.first }
        val ammo = when (weapon) { Kind.BOW -> listOf(Kind.ARROWS); Kind.STAFF -> listOf(Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES); else -> emptyList() }
        return player.inventory.toArray().filterNotNull().filter { Kind.of(it.id)?.first.let { k -> k == Kind.FOOD || k == Kind.POTION || k in ammo } }.map { it.slot }.toSet()
    }

    /** The inventory slots of the tools Deposit-all leaves: of each gathering kind, the best class the player's skill can use. */
    private fun keptTools(player: Player): Set<Int> {
        val out = HashSet<Int>()
        for (plot in Plot.values()) {
            val level = getStatLevel(player, plot.skill)
            val best = player.inventory.toArray().filterNotNull()
                .filter { plot.tool.classOf(it.id).let { c -> c > 0 && level >= StealingCreation.levelFor(c) } }
                .maxByOrNull { plot.tool.classOf(it.id) } ?: continue
            out.add(best.slot)
        }
        return out
    }

    /**
     * Takes [count] of [itemId] from the team's store (single runes and arrows for those; as many as the store and the
     * pack hold), which costs what depositing them paid.
     */
    fun withdraw(player: Player, itemId: Int, count: Int = 1): Boolean {
        val team = teams[player] ?: return false
        val store = stores[team]!!
        val have = store[itemId] ?: 0
        if (have <= 0) { sendMessage(player, "There are none left."); return false }
        val (kind, clazz) = Kind.of(itemId) ?: return false
        val amount = if (kind.stackable) minOf(count, have) else minOf(count, have, freeSlots(player))
        if (amount <= 0 || !player.inventory.add(Item(itemId, amount))) { sendMessage(player, "You don't have enough inventory space."); return false }
        if (have - amount <= 0) store.remove(itemId) else store[itemId] = have - amount
        show(team, itemId)
        addScore(player, -worth(kind, clazz, amount), "taking ${if (amount > 1) "$amount x " else ""}${getItemName(itemId).lowercase()} from the base")
        return true
    }

    /** The take table in [team]'s base that holds [itemId]'s kind. */
    fun tableFor(team: Team, itemId: Int): Location? {
        val kind = Kind.of(itemId)?.first ?: return null
        val b = baseOf(team)
        return tables.entries.firstOrNull { (loc, id) -> b.insideBorder(loc) && kind in TABLE_KINDS[id]!! }?.key
    }

    /** Puts what the team's store holds of [itemId] on its table as one ground item (or clears it): the team sees what is there and takes it off the table. */
    private fun show(team: Team, itemId: Int) {
        val loc = tableFor(team, itemId) ?: return
        val onTable = shown.getOrPut(loc) { HashMap() }
        onTable.remove(itemId)?.let { GroundItemManager.destroy(it) }
        val count = stores[team]!![itemId] ?: 0
        if (count <= 0) return
        val gi = GroundItem(Item(itemId, count), loc, -1, Int.MAX_VALUE)
        gi.forceVisible = true
        GroundItemManager.create(gi)?.let { onTable[itemId] = it }
    }

    /** The team whose table [item] lies on, or null when it is not a table's. */
    fun tableTeam(item: GroundItem): Team? = if (shown[item.location]?.get(item.id) === item) teamAt(item.location) else null

    // ---- leaving, dying, ending ----

    fun leave(p: Player, logout: Boolean) {
        teams.remove(p) ?: return
        orders.remove(p)
        orders.values.filter { it.carrier === p }.forEach { it.carrier = null }
        if (!logout) clearLogoutListener(p, "sc-game")  // a logout is already walking the listeners
        removeAttribute(p, ATTR)
        playing.decrementAndGet()
        removeAttribute(p, StealingCreation.IN_ARENA)
        setVarp(p, VARP_FOG, 0)
        // whatever they were in the middle of ends here: a Take or a pick-up still on its way would land an arena item
        // in the pack after it was emptied (and the stile then turns them away for carrying it)
        p.pulseManager.clear()
        // and a force field pass, rift jump or wall climb still to land: it would put them back in the arena after the
        // move to the camp (a bot fleeing home through its field as the game ended stood in the ended arena)
        p.scripts.removeSoftScripts()
        StealingCreation.stripArenaItems(p)
        StealingCreationFamiliars.dismiss(p)
        clearPlayerState(p)
        p.skullManager.isWilderness = false
        p.interaction.remove(Option._P_ATTACK)
        core.game.node.entity.combat.DeathTask.keepSafe(p, StealingCreation.CAMP_EXIT)
        if (logout) p.location = StealingCreation.CAMP_EXIT else p.properties.teleportLocation = StealingCreation.CAMP_EXIT
    }

    fun end() {
        if (!active) return
        active = false
        settleDamage()
        val blue = teamScore(Team.BLUE); val red = teamScore(Team.RED)
        val winner = if (blue > red) Team.BLUE else if (red > blue) Team.RED else null
        val leavers = players.toList()
        // academy: the game's result on the spectator page's rail: the teams' scores, the winner
        platform.live.Games.result("stealing_creation", id, if (winner == null) "the teams drew, $blue points each" else "the ${winner.label} team won, ${maxOf(blue, red)} points to ${minOf(blue, red)}",
            listOf("blue", "red"), listOf(blue, red), winner?.label, leavers)
        // academy: the RL members' end, their tallies and their team's score (for the live check), while the teams stand
        platform.bots.minigames.stealingcreation.StealingCreationBots.ended(this)
        for (p in leavers) {
            val team = teams[p]!!
            var total = score(p)
            if (team == winner) total += total / 10
            val reward = StealingCreation.rewardPoints(total)
            rewards[p] = reward
            setAttribute(p, StealingCreation.REWARD_POINTS, getAttribute(p, StealingCreation.REWARD_POINTS, 0) + reward)
            sendMessage(p, if (winner == null) "The game is a draw: $blue points each." else "The ${winner.label} team wins, $blue to $red." )
            sendMessage(p, "Your score of $total earns you $reward reward point${if (reward == 1) "" else "s"}. The Rewards mystic will exchange them.")
            leave(p, false)
        }
        // the arena's clay goes with it: the tables' shown stores and what lay on the ground stayed on the freed area, and the
        // next game built there (the same reserved area) found them as clay to take
        GroundItemManager.getItems().filter { borders.insideBorder(it.location) }.forEach { GroundItemManager.destroy(it) }
        shown.clear()
        StealingCreationLobby.games.remove(this)
        if (StealingCreationLobby.game === this) StealingCreationLobby.game = StealingCreationLobby.games.lastOrNull()
        submitWorldPulse(object : Pulse(5) { override fun pulse(): Boolean {
            mystics.forEach { it.clear() }; regions.forEach { it.regionZones.clear() }; region.flagInactive(true); return true
        } })
    }

    /** The arena's rules: opponents only, no teleports, deaths drop the clay and send you home to your base. */
    inner class Arena : MapZone("stealing creation arena", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FIRES, ZoneRestriction.TOOLBELT) {
        override fun enter(e: Entity): Boolean {
            val p = e as? Player ?: return true
            if (p !in teams) return true
            p.skullManager.isWilderness = true
            p.interaction.set(Option._P_ATTACK)
            p.interaction.set(Option._P_PICKPOCKET)
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            // the game's leave, not this one (which called itself); and out means out of the whole arena, which spans
            // several regions once it grows past 64 tiles
            if (p in teams && !borders.insideBorder(p.location)) this@StealingCreationGame.leave(p, logout)
            return true
        }

        override fun continueAttack(e: Entity, target: Node, style: CombatStyle?, message: Boolean): Boolean {
            val a = e as? Player ?: return true
            val b = target as? Player ?: return true
            if (teams[a] == null || teams[b] == null) return false
            if (teams[a] == teams[b]) { if (message) sendMessage(a, "You can't attack your own team."); return false }
            if (inFog(a.location)) { if (message) sendMessage(a, "You can't attack from inside the fog."); return false }
            if (inFog(b.location)) { if (message) sendMessage(a, "You can't see them in the fog."); return false }
            // a base shelters its own team: no one can be attacked inside one, but its team may strike out at raiders
            // camped at the gap (2009: "everyone ... should attempt to defeat them, or drive them away")
            if (teamAt(b.location) != null) { if (message) sendMessage(a, "They are safe inside their base."); return false }
            return true
        }

        override fun move(e: Entity, from: Location, to: Location): Boolean {
            val p = e as? Player ?: return true
            val team = teams[p] ?: return true
            if (!borders.insideBorder(to)) return false
            val into = teamAt(to) ?: return true
            if (into != team && teamAt(from) != into) { sendMessage(p, "You can't enter the other team's base."); return false }
            return true
        }

        override fun teleport(e: Entity, type: Int, node: Node?): Boolean {
            if (e is Player && e in teams && type != -1) { sendMessage(e, "You can't teleport out of the arena."); return false }
            return true
        }

        override fun canLogout(p: Player) = true

        override fun death(e: Entity, killer: Entity): Boolean {
            val p = e as? Player ?: return false
            val team = teams[p] ?: return false
            val kept = if (p.prayer.get(PrayerType.PROTECT_ITEMS)) mostValuable(p) else null
            val looter = killer as? Player ?: p
            if (looter !== p && teams[looter] != null && teams[looter] != team) tally(looter)[3]++
            for (c in listOf(p.inventory, p.equipment)) for (item in c.toArray()) {
                if (item == null || item === kept || Kind.of(item.id) == null) continue
                c.remove(item)
                GroundItemManager.create(item, p.location, looter)
            }
            p.properties.teleportLocation = platform.rl.Rolls.with(p) { spawnIn(team) } // academy: an RL game's own rolls (platform.rl.Sc)
            sendMessage(p, "You wake in your base, your clay left where you fell.")
            return true
        }

        private fun mostValuable(p: Player): Item? = (p.inventory.toArray() + p.equipment.toArray()).filterNotNull()
            .filter { Kind.of(it.id) != null }.maxByOrNull { val (k, c) = Kind.of(it.id)!!; (if (k == Kind.CLAY) 15 else 30) * c }
    }

    companion object {
        const val ATTR = "sc:game"
        /** Stealing Creation's own varbit: while nonzero the cache's rune-count script (cs2 19) counts elemental runes as air, water, earth and fire (catalytic runes it always counts) */
        const val VARBIT_IN_GAME = 5493
        /** academy: the game's seconds left for this client's timer at the top of the screen (AcademyGameTimer); 0 hides it */
        const val VARP_TIMER = 3480

        /** What a game sets on a player and leaving undoes on every way out: the skull, the rune varbit, the timer. */
        fun clearPlayerState(p: Player) {
            removeTimer(p, "skulled")
            p.skullManager.reset()
            setVarbit(p, VARBIT_IN_GAME, 0)
            setVarp(p, VARP_TIMER, 0)
        }
        /** academy: 1 while the player stands in a fog bank: the client then leaves them off their own screen too (the server leaves everyone else out) */
        const val VARP_FOG = 3489
        /** every take table (the clay table and the typed ones) with the kinds it holds */
        val TABLE_KINDS: Map<Int, List<Kind>> = StealingCreation.ITEM_TABLES + (StealingCreation.CLAY_TABLE to listOf(Kind.CLAY))
        /** seconds a game runs on with no person in it before it ends (rule M3: nobody holds the one arena hostage) */
        const val ABANDON_SECONDS = 30

        fun of(player: Player): StealingCreationGame? = player.getAttribute(ATTR, null)

        /** academy: the players in a game now: with none, [hiddenFrom] answers without reading both players' attributes,
         *  which every view asks of every pair it holds each render (an eighth of a crowded render) */
        private val playing = java.util.concurrent.atomic.AtomicInteger()

        /**
         * True when an attack in flight lands on [victim] standing in a fog bank: it misses (no damage, no effect). For a
         * spell that hits several targets, only those in fog are spared.
         */
        @JvmStatic
        fun missesInFog(victim: Entity?, state: BattleState?): Boolean {
            fun fogged(e: Entity?) = e is Player && of(e)?.inFog(e.location) == true
            if (fogged(victim)) return true
            state?.targets?.forEach { if (it != null && it !== state && fogged(it.victim)) it.estimatedHit = -1 }
            return false
        }

        /**
         * True when [other] stands in a fog bank, or [viewer] does: the player update leaves them out, so they vanish
         * from the viewer's screen and minimap until they step out. In fog you see no one (2009), yourself included
         * ([VARP_FOG]).
         */
        @JvmStatic
        fun hiddenFrom(viewer: Player, other: Player): Boolean {
            if (viewer === other || playing.get() == 0) return false
            val game = of(other) ?: of(viewer) ?: return false
            return game.inFog(other.location) || game.inFog(viewer.location)
        }
    }
}
