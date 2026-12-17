package platform.rl

import content.minigame.bountyhunter.BHOptionHandler
import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.bountyhunter.CraterType
import core.game.activity.ActivityManager
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.`in`.Packet
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Bounty Hunter as an RL task: `bounty`, in a space of its own over duel_macro's fight. A pair (0-1,
 * 2-3, ...) enters the engine's own crater (content.minigame.bountyhunter.BountyHunterActivity, 2009's rules: single
 * combat, skulled by carried value, 6 s of immunity after entering, protection prayers and freezes as anywhere, no
 * teleport out, exits only, the rogue's pick-up penalty and the leave penalty).
 *
 * The crater is the highest whose combat bracket the pair's lower level fits (CraterType.canEnter's: 3-55, 50-100,
 * 95+); each side lands at one of the crater's entry points (enterCrater's draw). Targets are the task's, not
 * findTarget's (BountyHunterActivity.assigned): half the pairs are each other's target, the other half only one side
 * hunts, so the other is a rogue if it kills. Kits are duel_macro_mixed draws with at most [WEAPONS] weapons (2009's
 * rule; the rest left out of the pack), food and potions kept (combat items).
 *
 * An episode ends at a death (once the engine's death sequence is over: the killer's rogue status and its pick-up,
 * the victim's items dropped), an exit through a portal, or the budget (a draw). A death pays the victim -1 less what
 * it lost (DeathTask's lost container: skulled, nothing kept but Protect Item's one, at guide prices / [PRICE]) and
 * the killer +1 plus that loot, which it picks up (a rogue's pick-up starts its leave penalty, carried by the engine
 * into its next crater). An exit pays 0 to both, as the budget does.
 */
object Bounty {
    const val SPACE = "bounty"
    const val BUDGET = 1000
    const val PRICE = 10_000_000.0
    const val WEAPONS = 4
    /** A walk's leg toward or away from the opponent, in tiles. */
    const val LEG = 16
    const val ATTR = "rl:bounty"
    /** Where a pair is kitted before the crater takes it: the Bounty Hunter lobby, outside every crater (not wilderness). */
    val LOBBY: Location = CraterType.LOW_LEVEL.exitLocation
    const val PORTAL = 28122

    val task = Episodes.Task("bounty", "Bounty Hunter (2009 rules): a 1v1 in the engine's crater for the pair's combat level; each side lands at " +
        "an entry point, its target set by the task (each the other's, or one side hunting a rogue), skulled by what it carries. Kits are " +
        "duel_macro_mixed draws with at most 4 weapons. Ends at a death (the victim -1 less its loss at guide prices / 10M, the killer +1 plus " +
        "that loot), an exit through a portal (0) or the budget (0). Players pair in order (0-1, 2-3, ...). The space is `$SPACE`.",
        LOBBY, 50, BUDGET, emptyMap(), success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, spaceName = SPACE)

    fun owns(task: Episodes.Task) = task.space == SPACE

    private var ready = false
    /** Each crater's exit portals (south-west tiles), from the map once. */
    lateinit var portals: Map<CraterType, List<Location>>
    /** Each portal's footprint on the map, x by y tiles (its definition's 1 x 2 turned by its rotation). */
    lateinit var portalSize: Map<Location, Pair<Int, Int>>
    internal fun ready() {
        if (ready) return
        if (ActivityManager.getActivity("BH low_level") == null) ActivityManager.register(BountyHunterActivity())
        BountyHunterActivity.assigned = java.util.function.Predicate { it.getAttribute(ATTR, false) == true }
        val found = CraterType.values().associateWith { c ->
            val z = c.zone
            (z.southWestX..z.northEastX).flatMap { x -> (z.southWestY..z.northEastY).mapNotNull { y -> RegionManager.getObject(x, y, 0)?.takeIf { it.id == PORTAL } } }
        }
        portals = found.mapValues { (_, l) -> l.map { it.location } }
        portalSize = found.values.flatten().associate { it.location to (it.sizeX to it.sizeY) }
        ready = true
    }
    fun activity(c: CraterType) = ActivityManager.getActivity("BH " + c.name.lowercase()) as BountyHunterActivity

    /** The highest crater whose bracket [level] fits (CraterType.canEnter without its messages). */
    fun crater(level: Int): CraterType = CraterType.values().last { c ->
        level >= c.level && (c.ordinal == CraterType.values().size - 1 || level <= CraterType.values()[c.ordinal + 1].level + 5)
    }

    fun isWeapon(id: Int) = core.cache.def.impl.ItemDefinition.forId(id).getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1) == 3

    /** [b]'s fixture for the crater at the lobby: duel_macro_mixed's kit with its weapons past [WEAPONS] left out. */
    fun fixture(b: Duel.Build, i: Int): Map<String, Any?> {
        ready()
        val f = b.fixture(LOBBY.transform(i % 2, 0, 0)).toMutableMap()
        @Suppress("UNCHECKED_CAST") val worn = (f["worn"] as List<Map<String, Any?>>).map { it["id"] as Int }
        var weapons = worn.count { isWeapon(it) }
        @Suppress("UNCHECKED_CAST")
        f["inventory"] = (f["inventory"] as List<Map<String, Any?>>).filter { m -> !isWeapon(m["id"] as Int) || weapons++ < WEAPONS }
        return f
    }

    /** A pair's crater, targets and how its episode went. */
    class Side(val crater: CraterType, val a: Player, val b: Player, val hunts: BooleanArray) {
        var linked = false
        var fell = -1; var victim: Player? = null; var lost = 0L; var exited: Player? = null
        fun other(p: Player) = if (p === a) b else a
        fun idx(p: Player) = if (p === a) 0 else 1
    }
    private val sides = java.util.WeakHashMap<Episodes.Episode, Side>()
    fun side(e: Episodes.Episode): Side? = sides[e]

    /** Starts a pair's episode (game thread, both fixtures on): the crater, each side's entry point, the targets. */
    fun start(a: Player, b: Player, ea: Episodes.Episode, eb: Episodes.Episode) {
        ready()
        val c = crater(minOf(a.properties.currentCombatLevel, b.properties.currentCombatLevel))
        val act = activity(c)
        val hunts = Rolls.with(a) {
            act.enterCrater(a); act.enterCrater(b)
            when (core.tools.RandomFunction.random(4)) { 2 -> booleanArrayOf(true, false); 3 -> booleanArrayOf(false, true); else -> booleanArrayOf(true, true) }
        }
        for (p in listOf(a, b)) { p.setAttribute(ATTR, true); p.settings.setRunToggled(true) }
        val s = Side(c, a, b, hunts)
        sides[ea] = s; sides[eb] = s
    }

    /** Once both sides stand in the crater: each one's target as the task drew it. */
    private fun link(s: Side) {
        if (s.linked) return
        val act = activity(s.crater)
        val ea = act.entry(s.a) ?: return; val eb = act.entry(s.b) ?: return
        ea.target = if (s.hunts[0]) s.b else null; eb.hunter = if (s.hunts[0]) s.a else null
        eb.target = if (s.hunts[1]) s.a else null; ea.hunter = if (s.hunts[1]) s.b else null
        s.linked = true
    }

    // ---- a live crater's seat ----

    /**
     * A person's character in a crater, handed to the policy by its own AI (platform.agent.Fights, Seats.playPerson): its
     * rows in this space and its acts through [act], in its own gear as it stands, while it is in the crater. The space
     * is a 1v1, so its opponent is one player at a time: the one it is fighting, else whoever attacks it (the nearest),
     * else its target (the crater's own, findTarget's); each new one is a new fight (the episode's clock at 0). With
     * nobody to fight its row is the waiting one, every head shut. It leaves by the portal's Exit only (the bounty head),
     * a death or its player's word; looting stays its AI's.
     */
    class Live(val p: Player) : Seats.Play {
        override val space = SPACE
        private val fight = Seats.Fight(p, task)
        /** its opponent now, and those of its opponents that fell while they were */
        var foe: Player? = null; private set
        var kills = 0; private set
        private var fell = false

        private fun attacking(a: Player, v: Player) = a.properties.combatPulse.let { it.isAttacking && it.getVictim() === v }

        override fun row(): Map<String, Any?>? {
            ready()
            val act = p.getExtension<BountyHunterActivity>(BountyHunterActivity::class.java) ?: return null
            val entry = act.entry(p) ?: return null
            fun inside(o: Player?) = o != null && o.isActive && act.entry(o) != null
            var o = foe?.takeIf { inside(it) }
            if (o != null && dying(o) && !fell) { fell = true; kills++ }
            if (o == null || !(dying(o) || attacking(o, p) || attacking(p, o)))
                o = RegionManager.getLocalPlayers(p.location, 16).filter { it !== p && inside(it) && !dying(it) && attacking(it, p) }
                    .minByOrNull { cheb(it.location, p.location) } ?: o ?: entry.target?.takeIf { inside(it) && !dying(it) }
            if (o == null) { foe = null; return waiting() }
            if (o !== foe) {
                foe = o; fell = false
                fight.begin(o)
                sides[fight.e] = Side(act.type, p, o, booleanArrayOf(entry.target === o, act.entry(o)?.target === p))
            }
            fight.step()
            return arrays(fight.e, p, fight.side!!, 1)
        }

        override fun act(a: Agent, act: List<Int>): String = fight.side?.let { Bounty.act(a, p, it, fight.e, act) } ?: "nobody to fight"

        override fun release() = fight.release()
    }

    // ---- the space ----

    val BOUNTY_COLS = listOf("in_crater", "my_target", "its_target", "immune", "opp_immune", "pickup_penalty", "exit_penalty", "protect_item",
        "carried", "opp_carried", "opp_dx", "opp_dy", "opp_distance", "portal_dx", "portal_dy", "portal_distance", "at_portal", "time_left",
        "crater_low", "crater_mid", "crater_high", "dying", "opp_dying")
    internal val BOUNTY = Duel.Entry("bounty", BOUNTY_COLS.size, "the crater as this side sees it: in the crater, the opponent is its target, it is the " +
        "opponent's target, ticks of entry immunity left / 10 (its own, the opponent's), ticks of pick-up and leave penalty left / 300, Protect Item " +
        "on, what it and the opponent carry at guide prices / 10M, the opponent's dx, dy and distance / 96, the nearest exit portal's / 32, beside " +
        "it, the budget's ticks left / ${BUDGET}, the crater (low, mid, high), each side in its death", BOUNTY_COLS)
    val HEADS = linkedMapOf("attack" to 4, "melee" to 6, "mage" to 3, "potion" to 7, "food" to 2, "karambwan" to 2, "prayer" to 5, "walk" to 12, "bounty" to 4)
    private val OBS get() = DuelMacro.observation() + BOUNTY
    val sizes: Pair<Int, Int> get() = (OBS.sumOf { it.n } + Duel.PRIVILEGED.n) to HEADS.values.sum()
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)

    fun contract(): Map<String, Any?> {
        val macro = DuelMacro.contract()
        @Suppress("UNCHECKED_CAST") val obs = (macro["observation"] as List<Map<String, Any?>>).filter { it["name"] != DuelMacro.VENGE.name && it["name"] != DuelMacro.CLICKS.name && it["name"] != DuelMacro.GEAR.name } // no venge head, no click budget, no gear entry here
        return linkedMapOf(
            "observation" to obs + linkedMapOf("name" to BOUNTY.name, "shape" to listOf(BOUNTY.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to BOUNTY.doc, "columns" to BOUNTY.columns),
            "privileged" to macro["privileged"],
            "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
                "dependencies" to DuelMacro.DEPENDENCIES.filterKeys { it != "farcast" && it != "move" }.mapValues { (h, opts) -> opts.filterKeys { it < HEADS[h]!! }.entries.associate { (k, req) -> k.toString() to req.mapValues { (_, l) -> l.map { listOf(it.first, it.second) } } } },
                "doc" to "act is one integer per head. attack, melee, mage, potion, food, karambwan and prayer are duel_macro's. walk: 1-8 two tiles " +
                    "north, north-east, east, south-east, south, south-west, west, north-west; 9 toward the opponent, 10 to the nearest exit portal, 11 " +
                    "away from the opponent (a leg of at most $LEG tiles); a walk breaks off an attack. bounty: 1 leave by the portal beside it, 2 Protect " +
                    "Item on, 3 run on. Masks close what the game would refuse."),
            "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })
    }

    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(Duel.PRIVILEGED.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun dying(p: Player) = DeathTask.isDead(p) || p.skills.lifepoints <= 0
    private fun inCrater(s: Side, p: Player) = activity(s.crater).entry(p) != null
    private fun nearestPortal(s: Side, p: Player) = portals[s.crater]!!.minWithOrNull(compareBy { cheb(p.location, it) })!!
    /** Whether [at] is on or beside the portal at [portal]: its whole footprint ([portalSize]), not its south-west tile alone
     *  (from an entry point north or east of a portal the tile beside it is two off that corner, and a person's Exit click
     *  works there). */
    fun atPortal(at: Location, portal: Location): Boolean {
        val (w, h) = portalSize.getValue(portal)
        return at.x in portal.x - 1..portal.x + w && at.y in portal.y - 1..portal.y + h
    }
    /** Ticks left of [p]'s [key] (bh_joined, pickup_penalty, exit_penalty) in the crater; outside it the engine keeps what is left, unshown. */
    fun penalty(p: Player, key: String) = if (p.getExtension<BountyHunterActivity>(BountyHunterActivity::class.java)?.entry(p) == null) 0 else max(0, p.getAttribute(key, 0) - GameWorld.ticks)
    /** What [p] carries at guide prices. */
    fun carried(p: Player): Long = (p.inventory.toArray() + p.equipment.toArray()).filterNotNull().sumOf { Boss.guide(it.id) * it.amount }
    /** What a death now would lose (DeathTask's lost container under the PvP rule) at guide prices. */
    fun atRisk(p: Player): Long = DeathTask.getContainers(p, true)[1].toArray().filterNotNull().sumOf { Boss.guide(it.id) * it.amount }

    /** Whether [p] can act this step: in the crater, both sides standing, the episode not over. */
    private fun live(s: Side, p: Player) = inCrater(s, p) && inCrater(s, s.other(p)) && !dying(p) && !dying(s.other(p)) && s.exited == null

    /** A leg toward ([sign] 1) or away from (-1) [o], at most [LEG] tiles. */
    private fun leg(p: Player, o: Player, sign: Int): Location {
        val dx = (o.location.x - p.location.x) * sign; val dy = (o.location.y - p.location.y) * sign
        val d = max(abs(dx), abs(dy))
        if (d <= LEG) return p.location.transform(dx, dy, 0)
        return p.location.transform((dx * LEG.toDouble() / d).roundToInt(), (dy * LEG.toDouble() / d).roundToInt(), 0)
    }

    fun masks(p: Player, ds: Duel.Side, e: Episodes.Episode): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        val s = sides[e] ?: return HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } }
        val live = live(s, p)
        val m = DuelMacro.masks(p, ds)
        val out = linkedMapOf<String, List<Int>>()
        for (h in listOf("attack", "melee", "mage", "potion", "food", "karambwan", "prayer")) out[h] = if (live) m[h]!!.take(HEADS[h]!!) else List(HEADS[h]!!) { if (it == 0) 1 else 0 }
        if (live) { val a = out["attack"]!!.toMutableList(); a[0] = 1; out["attack"] = a } // no forced engagement in the crater
        val walk = live && Duel.frozen(p) == 0
        out["walk"] = listOf(1) + List(11) { i(walk) }
        val portal = nearestPortal(s, p)
        out["bounty"] = listOf(1, i(live && atPortal(p.location, portal) && penalty(p, "exit_penalty") == 0),
            i(live && !p.prayer.get(PrayerType.PROTECT_ITEMS) && p.skills.prayerPoints > 0 && p.skills.getStaticLevel(Skills.PRAYER) >= PrayerType.PROTECT_ITEMS.level && penalty(p, "exit_penalty") == 0),
            i(live && !p.settings.isRunToggled && p.settings.runEnergy >= 1.0))
        return out
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, ds: Duel.Side, e: Episodes.Episode, act: List<Int>): String {
        val s = sides[e] ?: return "no crater"
        if (!live(s, p)) return "waiting"
        val o = s.other(p)
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        when (head("bounty")) {
            1 -> { val portal = nearestPortal(s, p)
                if (atPortal(p.location, portal)) RegionManager.getObject(portal)?.let { if (BHOptionHandler().handle(p, it, "exit") && penalty(p, "exit_penalty") == 0) { s.exited = p; did.add("exit") } } }
            2 -> if (!activity(s.crater).actionButton(p, 271, 25, -1, -1, 0) && !p.prayer.get(PrayerType.PROTECT_ITEMS)) { p.prayer.toggle(PrayerType.PROTECT_ITEMS); did.add("protect item") }
            3 -> { p.settings.setRunToggled(true); did.add("run") }
        }
        if (s.exited != null) return did.joinToString(", ")
        val w = head("walk")
        val to = when {
            Duel.frozen(p) > 0 -> null
            w in 1..8 -> DIRS[w - 1].let { (dx, dy) -> p.location.transform(dx, dy, 0) }
            w == 9 -> leg(p, o, 1)
            w == 10 -> nearestPortal(s, p)
            w == 11 -> leg(p, o, -1)
            else -> null
        }
        // duel_macro's heads, the walk in place of its move (no forced engagement, no fight zone)
        val macro = DuelMacro.HEADS.keys.map { k -> if (k == "move" || k == "farcast") 0 else head(k) }
        did.add(DuelMacro.act(a, p, ds, macro, walk = to))
        return did.joinToString(", ")
    }

    // ---- what it sees, what it pays ----

    fun arrays(e: Episodes.Episode, p: Player, ds: Duel.Side, stepTicks: Int): Map<String, Any?> {
        val s = sides[e] ?: return waiting()
        val o = s.other(p)
        val ea = activity(s.crater).entry(p)
        val portal = nearestPortal(s, p)
        val bounty = listOf(b(ea != null), b(ea?.target === o), b(activity(s.crater).entry(o)?.target === p),
            penalty(p, "bh_joined") / 10.0, penalty(o, "bh_joined") / 10.0, penalty(p, "pickup_penalty") / 300.0, penalty(p, "exit_penalty") / 300.0,
            b(p.prayer.get(PrayerType.PROTECT_ITEMS)), carried(p) / PRICE, carried(o) / PRICE,
            (o.location.x - p.location.x) / 96.0, (o.location.y - p.location.y) / 96.0, cheb(o.location, p.location) / 96.0,
            (portal.x - p.location.x) / 32.0, (portal.y - p.location.y) / 32.0, cheb(portal, p.location) / 32.0, b(atPortal(p.location, portal)),
            (BUDGET - e.ticks).coerceAtLeast(0) / BUDGET.toDouble(), b(s.crater == CraterType.LOW_LEVEL), b(s.crater == CraterType.MID_LEVEL),
            b(s.crater == CraterType.HIGH_LEVEL), b(dying(p)), b(dying(o)))
        return linkedMapOf("obs" to DuelMacro.observe(p, ds, e, stepTicks) - DuelMacro.VENGE.name - DuelMacro.CLICKS.name - DuelMacro.GEAR.name + (BOUNTY.name to bounty), "mask" to masks(p, ds, e), "privileged" to Duel.privileged(p, ds))
    }

    fun begin(e: Episodes.Episode, p: Player, ds: Duel.Side): Map<String, Any?> = arrays(e, p, ds, 0)

    /**
     * A step's result (game thread): a side whose hitpoints fell is priced as it falls (its lost container then), and
     * the episode ends once its death is over (the engine's death: the killer's rogue status, the victim out of the
     * crater), the killer picking up its loot then; an exit ends it once the side is out.
     */
    fun settle(e: Episodes.Episode, p: Player?, ds: Duel.Side?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds)
        val s = sides[e]
        if (p == null || s == null || ds == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        link(s)
        Duel.watch(p, ds, dealt, taken)
        val o = s.other(p)
        for (q in listOf(s.a, s.b)) if (s.victim == null && s.fell < 0 && dying(q) && inCrater(s, q)) { s.victim = q; s.fell = GameWorld.ticks; s.lost = atRisk(q) }
        val v = s.victim
        val over = v != null && !DeathTask.isDead(v) && !inCrater(s, v) || s.exited?.let { !inCrater(s, it) } == true
        var r = 0.0
        if (over && v != null) {
            r = if (v === p) -1.0 - s.lost / PRICE else 1.0 + s.lost / PRICE
            // the killer picks up its loot (BountyHunterActivity's take: a rogue's pick-up penalty becomes its leave penalty)
            if (v !== p) activity(s.crater).actionButton(p, 192, 19, -1, -1, 55)
        }
        val truncated = !over && e.ticks >= e.task.budget
        e.done = over || truncated
        e.returned += r
        info["success"] = over && v != null && v !== p; info["return"] = e.returned; info["died"] = over && v === p
        info["exited"] = over && s.exited === p; info["lost"] = if (over && v === p) s.lost else 0L; info["loot"] = if (over && v != null && v !== p) s.lost else 0L
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, p, ds, stepTicks) +
            linkedMapOf("reward" to r, "terminated" to over, "truncated" to truncated, "info" to info)
    }
}
