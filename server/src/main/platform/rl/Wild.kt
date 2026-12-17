package platform.rl

import content.data.EnchantedJewellery
import core.api.hasTimerActive
import core.api.removeTimer
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.impl.WildernessZone
import core.net.packet.`in`.Packet
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A wilderness 1v1 with risk and escape as an RL task: `wild`, in a space of its own over duel_macro's
 * fight. A pair (0-1, 2-3, ...) fights in the open Wilderness under the engine's own rules (pre-December-2007, what this
 * world runs): the Wilderness level as the combat range (WildernessZone.continueAttack: each side within the lower of
 * the two levels of the other's combat level), a skull on attacking first (SkullManager.checkSkull), Protect Item,
 * Smite (duel_macro's prayer head), teleports refused past level 20 and a glory's past 30, Teleblock (the standard
 * book's, 85 Magic: 500 ticks, half under Protect from Magic), and a log out once 10 s have passed since the side was
 * last attacked (LogoutTabInterface's rule; the side leaves the Wilderness at once, not the world).
 *
 * The ground is a stretch of the real Wilderness north-west of Edgeville ([X0], [Y0], [W] x [H] tiles: levels 11 to 41,
 * its own trees, rocks, ruins and the dark warriors' fortress; north of 41 a ridge cuts it off); every walk's
 * destination is held inside it, so the only ways out are a teleport and a log out. The pair's first side lands at a
 * level drawn from the lowest at which the two can fight (their combat levels' difference, at least 11) up to 41, the
 * other within 10 tiles of it, at such a level too and a walk away. Kits are duel_macro_mixed draws; each side carries
 * a Varrock teleport tablet (a shark makes room in a full pack), and a side whose kit casts with 85 Magic is drawn onto
 * the standard book half the time (Teleblock in place of its Ancient barrages, with the law and chaos runes for two).
 *
 * An episode ends at a death (once the engine's death is over: skulled, nothing kept but Protect Item's one, else three),
 * an escape (the side out of the Wilderness alive: a teleport landed, or a log out), or the budget. A death pays the
 * victim -1 less what it lost (DeathTask's lost container at guide prices / [PRICE]) and the killer +1 plus that loot; an
 * escape or the budget pays 0 to both (the kernel's run pay prices an escape as a loss to the side that left).
 */
object Wild {
    const val SPACE = "wild"
    const val BUDGET = 1000
    const val PRICE = 10_000_000.0
    /** A walk's leg toward or away from the opponent, or south, in tiles. */
    const val LEG = 16
    /** The playable stretch: its south-west corner, width and height (levels 11 to 41). */
    const val X0 = 3008
    const val Y0 = 3600
    const val W = 64
    const val H = 248
    const val MIN_LEVEL = 11
    const val MAX_LEVEL = 41
    /** How far the second side lands from the first, at most, in each axis. */
    const val NEAR = 10
    /** A tile a side can stand on: none of the floor's or an object's blocking flags. */
    const val BLOCKED = 0x12c0100
    const val TAB = 8007
    const val LAW = 563
    const val CHAOS = 562
    const val DEATH = 560
    const val SHARK = 385
    const val TELEBLOCK_BUTTON = 63
    /** LogoutTabInterface's wait after the side was last attacked, in ms (Entity.inCombat: combat-time). */
    const val COMBAT_MS = 10_000L
    val GLORIES = listOf(1712, 1710, 1708, 1706)
    /** Where a pair is kitted, outside the Wilderness (Edgeville, beside the glory's landing). */
    val LOBBY: Location = Location.create(3087, 3496, 0)
    /** Drills (env_reset's `drill`, kept over the set's restarts), the game's own start first: `catch`, side 1 a
     *  runner on [RUNNER_HP] of its hitpoints; `escape`, side 1 a PvMer at full hitpoints whose hunter (side 0) is on the
     *  standard book wherever its kit can cast Teleblock. In both the pair lands at [DRILL_LEVEL] or deeper (out of the
     *  tablet's reach) and side 1 has just been attacked (no log out for 10 s). The kernel's run pay prices side 1's
     *  escape in a drill 0 to it and -1 to side 0; a world's pay is the game's. */
    val DRILLS = listOf("match", "catch", "escape")
    const val DRILL_LEVEL = 21
    const val RUNNER_HP = 0.4
    fun drill(e: Episodes.Episode) = DRILLS.indexOf(e.params["drill"] as? String ?: "match").coerceAtLeast(0)

    val task = Episodes.Task("wild", "A wilderness 1v1 (pre-Dec-2007 rules): the pair lands in the open Wilderness north-west of Edgeville " +
        "(levels 11-41, both at a level they can attack each other at, the second a walk of at most 10 tiles either way from the first), fights in duel_macro_mixed kits with a " +
        "teleport tablet each (an 85-Magic caster half the time on the standard book for Teleblock), the Wilderness level as the combat " +
        "range, a skull on attacking first, teleports past level 20 (a glory's past 30) refused. Ends at a death (the victim -1 less its " +
        "loss at guide prices / 10M, the killer +1 plus that loot), an escape out of the Wilderness by a teleport or a log out once 10 s " +
        "have passed since the side was attacked (0), or the budget (0). Players pair in order (0-1, 2-3, ...). The space is `$SPACE`.",
        LOBBY, 50, BUDGET, emptyMap(), success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, spaceName = SPACE)

    fun owns(task: Episodes.Task) = task.space == SPACE

    fun fixture(b: Duel.Build, i: Int): Map<String, Any?> = b.fixture(LOBBY.transform(i % 2, 0, 0))

    /** Skills.calculateCombatLevel's level a fixture leaves (no Summoning trained). */
    fun combat(p: Player) = p.properties.currentCombatLevel
    fun walkable(x: Int, y: Int) = RegionManager.getClippingFlag(0, x, y) and BLOCKED == 0
    /** The Wilderness level of the stretch's row [y] (WildernessZone.getWilderness). */
    fun levelAt(y: Int) = (y - 3520) / 8 + 1
    /** Whether a walk from [a] ends on [b]. */
    private fun walks(a: Location, b: Location) = Pathfinder.find(a, b).let { it.isSuccessful && !it.isMoveNear }
    fun inside(x: Int, y: Int) = x >= X0 && x < X0 + W && y >= Y0 && y < Y0 + H
    /** A kit that can cast Teleblock: 85 Magic and runes carried (the casters' kits). */
    fun caster(p: Player, b: Duel.Build) = b.runes.isNotEmpty() && p.skills.getStaticLevel(Skills.MAGIC) >= 85

    /** A pair's episode: who stands where, the books, how it went. */
    class Side(val a: Player, val b: Player, val standard: BooleanArray, val live: Boolean = false) {
        var fell = -1; var victim: Player? = null; var lost = 0L; var kit = 0L; var exited: Player? = null; var loggedOut: Player? = null
        fun other(p: Player) = if (p === a) b else a
        fun idx(p: Player) = if (p === a) 0 else 1
    }
    private val sides = java.util.WeakHashMap<Episodes.Episode, Side>()
    fun side(e: Episodes.Episode): Side? = sides[e]

    /** Adds [item] to [p]'s pack, a shark (the one in the highest slot) making room in a full one. */
    private fun carry(p: Player, item: Item) {
        if (p.inventory.freeSlots() == 0 && !(item.definition.isStackable && p.inventory.contains(item.id, 1))) {
            val s = (27 downTo 0).firstOrNull { p.inventory[it]?.id == SHARK } ?: return
            p.inventory.replace(null, s)
        }
        p.inventory.add(item)
    }

    /** The Wilderness zone, which a world's startup configures (ZoneBuilder) and a lean test world does not. */
    private fun ready() {
        // the stretch's own monsters (skeletons, chaos dwarves...) would join a 1v1 the kernel plays without them: they
        // go for good from the stretch and its margin, on the world that runs the task (a pool or test world)
        for (n in core.game.world.repository.Repository.npcs.toList()) {
            val l = n.location ?: continue
            if (l.x in X0 - CLEAR until X0 + W + CLEAR && l.y in Y0 - CLEAR until Y0 + H + CLEAR) { n.setRespawn(false); n.clear() }
        }
        val z = WildernessZone.getInstance()
        if (Location.create(X0, Y0, 0).region.regionZones.any { it.zone === z }) return
        z.borders.forEach { z.unregister(it) } // a world reset can drop the regions that held it: registered again in each
        core.game.world.map.zone.ZoneBuilder.configure(z)
    }
    /** How far about the stretch its monsters are cleared, in tiles. */
    const val CLEAR = 32

    /** Starts a pair's episode (game thread, both fixtures on): the level and tiles, the books, what is carried. */
    fun start(a: Player, b: Player, ea: Episodes.Episode, eb: Episodes.Episode, ba: Duel.Build, bb: Duel.Build) {
        ready()
        val rf = { n: Int -> core.tools.RandomFunction.random(n) }
        val drill = drill(ea)
        val (ta, tb, standard) = Rolls.with(a) {
            val lo = abs(combat(a) - combat(b)).coerceIn(if (drill > 0) DRILL_LEVEL else MIN_LEVEL, MAX_LEVEL)
            val level = lo + rf(MAX_LEVEL - lo + 1)
            var x: Int; var y: Int
            do { x = X0 + rf(W); y = 3520 + 8 * (level - 1) + rf(8) } while (!walkable(x, y))
            var bx: Int; var by: Int
            do { bx = x + rf(2 * NEAR + 1) - NEAR; by = y + rf(2 * NEAR + 1) - NEAR } while (!inside(bx, by) || !walkable(bx, by) || (bx == x && by == y) || levelAt(by) < lo || !walks(Location.create(x, y, 0), Location.create(bx, by, 0)))
            val std = booleanArrayOf(caster(a, ba) && (rf(2) == 0 || drill == 2), caster(b, bb) && rf(2) == 0) // escape: the hunter casts Teleblock where it can
            Triple(Location.create(x, y, 0), Location.create(bx, by, 0), std)
        }
        for ((k, p) in listOf(a, b).withIndex()) {
            // nothing of an earlier episode stays on the character: its skull, a teleblock, the 10 s after an attack, a
            // glory's teleport still queued (a soft script, which nothing else interrupts)
            p.scripts.removeSoftScripts(); p.properties.combatPulse.stop(); p.pulseManager.clear() // and no fight goes on from it
            // a tablet's teleport begun in the last episode stops (TeleportPulse.stop: unlocked, then locked 2 ticks)
            // rather than landing in this one (its pulse runs on the world's pulser, which pulseManager.clear leaves)
            p.teleporter.currentTeleport?.takeIf { it.isRunning }?.stop()
            removeTimer(p, "skulled"); removeTimer(p, "teleblock"); p.skullManager.reset(); p.removeAttribute("combat-time")
            if (standard[k]) {
                p.spellBookManager.setSpellBook(SpellBookManager.SpellBook.MODERN); p.spellBookManager.update(p)
                carry(p, Item(LAW, 2)); carry(p, Item(CHAOS, 2))
            }
            carry(p, Item(TAB, 1))
            p.settings.setRunToggled(true)
            p.properties.teleportLocation = if (k == 0) ta else tb
        }
        if (drill > 0) { // a drill: side 1 the runner, just attacked, low on hitpoints in `catch`
            b.setAttribute("combat-time", platform.clock.GameClock.millis() + COMBAT_MS)
            if (drill == 1) b.skills.lifepoints = (b.skills.getStaticLevel(Skills.HITPOINTS) * RUNNER_HP).toInt()
        }
        val s = Side(a, b, standard)
        sides[ea] = s; sides[eb] = s
    }

    // ---- a live fight's seat ----

    /**
     * A person's character in the Wilderness, handed to the policy by its own AI (platform.agent.Fights,
     * Seats.playPerson): its rows in this space and its acts through [act], in its own gear as it stands, while it is in
     * the Wilderness. The space is a 1v1, so its opponent is one player at a time: the one it is fighting, else whoever
     * attacks it (the nearest), else the player it attacked; each new one is a new fight (the episode's clock at 0), and
     * with nobody its row is the waiting one, every head shut. What differs from the task's stretch: inside it a walk
     * is held in it as trained, elsewhere a walk goes where it points (out of the Wilderness too); the log out is shut
     * (it would take the character out of the world under its player), so its escapes are its own tablet and glory;
     * and the levels under [MIN_LEVEL] and over [MAX_LEVEL], the multi-combat zones and the Wilderness's monsters are
     * nothing the task held.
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
            if (!inWild(p)) return null
            fun there(o: Player?) = o != null && o.isActive && inWild(o)
            var o = foe?.takeIf { there(it) }
            if (o != null && dying(o) && !fell) { fell = true; kills++ }
            if (o == null || !(dying(o) || attacking(o, p) || attacking(p, o)))
                o = RegionManager.getLocalPlayers(p.location, 16).filter { it !== p && there(it) && !dying(it) && attacking(it, p) }.minByOrNull { cheb(it.location, p.location) }
                    ?: o ?: (p.properties.combatPulse.takeIf { it.isAttacking }?.getVictim() as? Player)?.takeIf { there(it) && !dying(it) }
            if (o == null) { foe = null; return waiting() }
            if (o !== foe) {
                foe = o; fell = false
                fight.begin(o)
                sides[fight.e] = Side(p, o, booleanArrayOf(false, false), live = true)
            }
            fight.step()
            return arrays(fight.e, p, fight.side!!, 1)
        }

        override fun act(a: Agent, act: List<Int>): String = fight.side?.let { Wild.act(a, p, it, fight.e, act) } ?: "nobody to fight"

        override fun release() = fight.release()
    }

    // ---- the space ----

    val WILD_COLS = listOf("in_wild", "level", "opp_level", "in_range", "skulled", "opp_skulled", "teleblocked", "opp_teleblocked", "combat",
        "opp_combat", "protect_item", "carried", "opp_carried", "at_risk", "opp_dx", "opp_dy", "opp_distance", "tab_open", "glory_open",
        "standard", "teleporting", "opp_teleporting", "time_left", "dying", "opp_dying")
    internal val WILD = Duel.Entry("wild", WILD_COLS.size, "the Wilderness as this side sees it: in it, its level and the opponent's / " +
        "$MAX_LEVEL, the two within each other's combat range there, skulled (its own, the opponent's), ticks of teleblock left / 500 (its own, " +
        "the opponent's), ticks until a log out opens / 17 (its own, the opponent's), Protect Item on, what it and the opponent carry at guide " +
        "prices / 10M, what a death now would lose / 10M, the opponent's dx, dy and distance / 96, a tablet or glory teleport open now, on the " +
        "standard book, each side teleporting, the budget's ticks left / $BUDGET, each side in its death", WILD_COLS)
    val HEADS = linkedMapOf("attack" to 4, "melee" to 6, "mage" to 3, "potion" to 7, "food" to 2, "karambwan" to 2, "prayer" to 5, "walk" to 12, "wild" to 7)
    private val OBS get() = DuelMacro.observation() + WILD
    val sizes: Pair<Int, Int> get() = (OBS.sumOf { it.n } + Duel.PRIVILEGED.n) to HEADS.values.sum()
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)

    fun contract(): Map<String, Any?> {
        val macro = DuelMacro.contract()
        @Suppress("UNCHECKED_CAST") val obs = (macro["observation"] as List<Map<String, Any?>>).filter { it["name"] != DuelMacro.VENGE.name && it["name"] != DuelMacro.CLICKS.name && it["name"] != DuelMacro.GEAR.name } // no venge head, no click budget, no gear entry here
        return linkedMapOf(
            "observation" to obs + linkedMapOf("name" to WILD.name, "shape" to listOf(WILD.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to WILD.doc, "columns" to WILD.columns),
            "privileged" to macro["privileged"],
            "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
                "dependencies" to DuelMacro.DEPENDENCIES.filterKeys { it != "farcast" && it != "move" }.mapValues { (h, opts) -> opts.filterKeys { it < HEADS[h]!! }.entries.associate { (k, req) -> k.toString() to req.mapValues { (_, l) -> l.map { listOf(it.first, it.second) } } } },
                "doc" to "act is one integer per head. attack, melee, mage, potion, food, karambwan and prayer are duel_macro's (prayer 4 is " +
                    "Smite). walk: 1-8 two tiles north, north-east, east, south-east, south, south-west, west, north-west; 9 toward the " +
                    "opponent, 10 south (to a lower level), 11 away from the opponent (a leg of at most $LEG tiles, held inside the stretch); " +
                    "a walk breaks off an attack. wild: 1 break the teleport tablet (level 20 or lower), 2 a glory's teleport (30 or lower), 3 " +
                    "Teleblock the opponent (the standard book), 4 Protect Item on, 5 run on, 6 log out (10 s after the side was last " +
                    "attacked). A teleport or a log out is the step's only act; Teleblock takes the attack's place. Masks close what the game " +
                    "would refuse."),
            "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })
    }

    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(Duel.PRIVILEGED.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun dying(p: Player) = DeathTask.isDead(p) || p.skills.lifepoints <= 0
    fun inWild(p: Player) = WildernessZone.isInZone(p)
    fun level(p: Player) = if (inWild(p)) p.skullManager.level else 0
    /** WildernessZone.continueAttack between the two where they stand. */
    fun inRange(p: Player, o: Player): Boolean {
        val level = minOf(level(p), level(o))
        return inWild(p) && inWild(o) && combat(p) - level <= combat(o) && combat(p) + level >= combat(o)
    }
    /** Whether [p] stands in the Wilderness under the lowest level at which it and [o] can attack each other ([inRange] takes
     *  the lower of the two levels): the side that walked there ended the fight, as one that left the Wilderness did. */
    fun belowReach(p: Player, o: Player) = inWild(p) && level(p) < abs(combat(p) - combat(o))
    /** Ticks left of [p]'s teleblock (0 for none). */
    fun teleblocked(p: Player) = core.api.getTimer(p, "teleblock")?.let { if (it.nextExecution <= 0) it.runInterval else max(0, it.nextExecution - GameWorld.ticks) } ?: 0
    /** Ticks until [p] may log out (Entity.inCombat's combat-time, 0 for now). */
    fun combatTicks(p: Player) = max(0, ceil((p.getAttribute("combat-time", 0L) - platform.clock.GameClock.millis()) / 600.0).toInt())
    /** What [p] carries at guide prices. */
    fun carried(p: Player): Long = (p.inventory.toArray() + p.equipment.toArray()).filterNotNull().sumOf { Boss.guide(it.id) * it.amount }
    /** What a death now would lose (DeathTask's lost container under the PvP rule) at guide prices. */
    fun atRisk(p: Player): Long = DeathTask.getContainers(p, true)[1].toArray().filterNotNull().sumOf { Boss.guide(it.id) * it.amount }
    /** The glory [p] wears or carries, the worn one first, and whether it is worn. */
    private fun glory(p: Player): Pair<Item, Boolean>? = p.equipment[2]?.takeIf { it.id in GLORIES }?.let { it to true }
        ?: p.inventory.toArray().firstOrNull { it != null && it.id in GLORIES }?.let { it to false }
    private fun standard(p: Player) = p.spellBookManager.spellBook == SpellBookManager.SpellBook.MODERN.interfaceId
    /** A teleport by tablet (type 0, a spell's) or glory (type 1) the zone allows now: not teleblocked, the level. */
    fun canTeleport(p: Player, glory: Boolean): Boolean = if (glory) glory(p)?.let { (g, _) -> p.zoneMonitor.teleport(1, Item(EnchantedJewellery.AMULET_OF_GLORY.ids.let { ids -> ids[minOf(ids.indexOf(g.id) + 1, ids.size - 1)] })) } == true
        else p.inventory.contains(TAB, 1) && !p.isTeleBlocked && p.zoneMonitor.teleport(0, null)
    /** TeleblockSpell.cast's checks and Duel.castable's: the standard book, 85 Magic, the runes, the spell clock, 10 tiles. */
    fun canTeleblock(p: Player, o: Player) = standard(p) && p.skills.getLevel(Skills.MAGIC) >= 85 && p.inventory.contains(LAW, 1) && p.inventory.contains(CHAOS, 1) &&
        p.inventory.contains(DEATH, 1) && p.getAttribute("magic-delay", 0) <= GameWorld.ticks && p.getAttribute("magic:delay", -1) <= GameWorld.ticks &&
        p.location.withinDistance(o.location, 10) && inWild(p) && inWild(o) && !hasTimerActive(o, "teleblock")
    private fun teleporting(s: Side, p: Player) = p.locks.isMovementLocked && !dying(p) && s.exited == null

    /** Whether [p] can act this step: both in the Wilderness and standing, nobody gone, not mid-teleport. */
    private fun live(s: Side, p: Player) = inWild(p) && inWild(s.other(p)) && !dying(p) && !dying(s.other(p)) && s.exited == null && !p.locks.isMovementLocked

    private fun clamp(l: Location) = Location.create(l.x.coerceIn(X0, X0 + W - 1), l.y.coerceIn(Y0, Y0 + H - 1), 0)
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
        val o = s.other(p)
        val m = DuelMacro.masks(p, ds)
        val out = linkedMapOf<String, List<Int>>()
        for (h in listOf("attack", "melee", "mage", "potion", "food", "karambwan", "prayer")) out[h] = if (live) m[h]!!.take(HEADS[h]!!) else List(HEADS[h]!!) { if (it == 0) 1 else 0 } // duel_macro's first options (Bounty's rule: later options were appended)
        if (live) { val a = out["attack"]!!.toMutableList(); a[0] = 1; out["attack"] = a } // no forced engagement in the Wilderness
        val walk = live && Duel.frozen(p) == 0
        out["walk"] = listOf(1) + List(11) { i(walk) }
        out["wild"] = listOf(1, i(live && canTeleport(p, false)), i(live && canTeleport(p, true)), i(live && canTeleblock(p, o)),
            i(live && !p.prayer.get(PrayerType.PROTECT_ITEMS) && p.skills.prayerPoints > 0 && p.skills.getStaticLevel(Skills.PRAYER) >= PrayerType.PROTECT_ITEMS.level),
            i(live && !p.settings.isRunToggled && p.settings.runEnergy >= 1.0), i(live && !s.live && p.zoneMonitor.canLogout() && !p.inCombat() && !p.isTeleporting))
        return out
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, ds: Duel.Side, e: Episodes.Episode, act: List<Int>): String {
        val s = sides[e] ?: return "no episode"
        if (!live(s, p)) return "waiting"
        val o = s.other(p)
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        var teleblock = false
        when (head("wild")) {
            1 -> if (canTeleport(p, false) && Duel.click(a, p, listOf(TAB), "Break")) return "tablet"
            2 -> if (canTeleport(p, true)) glory(p)?.let { (g, worn) -> if (EnchantedJewellery.AMULET_OF_GLORY.attemptTeleport(p, g, 0, true, worn)) return "glory" }
            3 -> teleblock = canTeleblock(p, o)
            4 -> if (!p.prayer.get(PrayerType.PROTECT_ITEMS)) { p.prayer.toggle(PrayerType.PROTECT_ITEMS); did.add("protect item") }
            5 -> { p.settings.setRunToggled(true); did.add("run") }
            6 -> if (!s.live && p.zoneMonitor.canLogout() && !p.inCombat() && !p.isTeleporting) {
                // the log out: the side leaves the Wilderness at once (out of the world in the game; the agent stays logged in)
                s.exited = p; s.loggedOut = p; p.properties.teleportLocation = LOBBY.transform(s.idx(p), 0, 0); return "log out" }
        }
        val w = if (teleblock) 0 else head("walk")
        val to = when {
            Duel.frozen(p) > 0 -> null
            w in 1..8 -> DIRS[w - 1].let { (dx, dy) -> p.location.transform(dx, dy, 0) }
            w == 9 -> leg(p, o, 1)
            w == 10 -> p.location.transform(0, -LEG, 0)
            w == 11 -> leg(p, o, -1)
            else -> null
        }?.let { if (s.live && !inside(p.location.x, p.location.y)) it else clamp(it) } // a live seat off the stretch walks where it points
        // duel_macro's heads, the walk in place of its move (no forced engagement, no fight zone); Teleblock in the attack's place
        val macro = DuelMacro.HEADS.keys.map { k -> if (k == "move" || k == "farcast" || (teleblock && (k == "attack" || k == "melee" || k == "mage"))) 0 else head(k) }
        did.add(DuelMacro.act(a, p, ds, macro, walk = to))
        if (teleblock) { if (p.settings.isSpecialToggled) p.settings.toggleSpecialBar() /* a spell, no special: the bar goes off */; a.send(Packet.ComponentPlayerAction(p, o.index, SpellBookManager.SpellBook.MODERN.interfaceId, TELEBLOCK_BUTTON)); did.add("teleblock") }
        return did.joinToString(", ")
    }

    // ---- what it sees, what it pays ----

    fun arrays(e: Episodes.Episode, p: Player, ds: Duel.Side, stepTicks: Int): Map<String, Any?> {
        val s = sides[e] ?: return waiting()
        val o = s.other(p)
        val live = live(s, p)
        val wild = listOf(b(inWild(p)), level(p) / MAX_LEVEL.toDouble(), level(o) / MAX_LEVEL.toDouble(), b(inRange(p, o)), b(p.skullManager.isSkulled),
            b(o.skullManager.isSkulled), teleblocked(p) / 500.0, teleblocked(o) / 500.0, minOf(combatTicks(p), 17) / 17.0, minOf(combatTicks(o), 17) / 17.0,
            b(p.prayer.get(PrayerType.PROTECT_ITEMS)), carried(p) / PRICE, carried(o) / PRICE, atRisk(p) / PRICE,
            (o.location.x - p.location.x) / 96.0, (o.location.y - p.location.y) / 96.0, cheb(o.location, p.location) / 96.0,
            b(live && canTeleport(p, false)), b(live && canTeleport(p, true)), b(standard(p)), b(teleporting(s, p)), b(teleporting(s, o)),
            (BUDGET - e.ticks).coerceAtLeast(0) / BUDGET.toDouble(), b(dying(p)), b(dying(o)))
        return linkedMapOf("obs" to DuelMacro.observe(p, ds, e, stepTicks) - DuelMacro.VENGE.name - DuelMacro.CLICKS.name - DuelMacro.GEAR.name + (WILD.name to wild), "mask" to masks(p, ds, e), "privileged" to Duel.privileged(p, ds))
    }

    fun begin(e: Episodes.Episode, p: Player, ds: Duel.Side): Map<String, Any?> = arrays(e, p, ds, 0)

    /**
     * A step's result (game thread): a side whose hitpoints fell is priced as it falls (its lost container then), and
     * the episode ends once its death is over (the victim out of the Wilderness); a side out of the Wilderness alive
     * (a teleport landed, a log out) has escaped and ends it.
     */
    fun settle(e: Episodes.Episode, p: Player?, ds: Duel.Side?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds)
        val s = sides[e]
        if (p == null || s == null || ds == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        Duel.watch(p, ds, dealt, taken)
        for (q in listOf(s.a, s.b)) if (s.victim == null && s.fell < 0 && dying(q) && inWild(q)) { s.victim = q; s.fell = GameWorld.ticks; s.lost = atRisk(q); s.kit = carried(q) }
        if (s.victim == null && s.exited == null) for (q in listOf(s.a, s.b)) if (s.exited == null && !inWild(q) && !dying(q)) s.exited = q
        val v = s.victim
        val over = v != null && !DeathTask.isDead(v) && !inWild(v) || s.exited?.let { !inWild(it) } == true
        var r = 0.0
        if (over && v != null) r = if (v === p) -1.0 - s.lost / PRICE else 1.0 + s.lost / PRICE
        val truncated = !over && e.ticks >= e.task.budget
        e.done = over || truncated
        e.returned += r
        info["success"] = over && v != null && v !== p; info["return"] = e.returned; info["died"] = over && v === p
        info["exited"] = over && v == null && s.exited === p; info["logged_out"] = over && v == null && s.loggedOut === p
        info["below_reach"] = belowReach(p, s.other(p))
        info["lost"] = if (over && v === p) s.lost else 0L; info["loot"] = if (over && v != null && v !== p) s.lost else 0L
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, p, ds, stepTicks) +
            linkedMapOf("reward" to r, "terminated" to over, "truncated" to truncated, "info" to info)
    }
}
