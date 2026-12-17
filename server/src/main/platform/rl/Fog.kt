package platform.rl

import content.minigame.fistofguthix.FistOfGuthix as FoG
import content.minigame.fistofguthix.FogListeners
import content.minigame.fistofguthix.FogMatch
import content.minigame.fistofguthix.FogRules
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.`in`.Packet
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max

/**
 * Fist of Guthix as an RL task: `fog`, in a space of its own. A pair (0-1, 2-3, ...) plays the engine's
 * own match (content.minigame.fistofguthix.FogMatch) in the real arena: two rounds, each side the hunted once, the
 * hunted gathering charges with a stone of power, the hunter killing it. An episode is the whole match.
 *
 * Each side's kit is drawn as duel_macro_mixed draws one (Duel.draw: the pure, the tribrid, the NH tribrid, the main,
 * levels and tier varied) and made legal as the game's passage makes it: no food, potions or runes; the game's five
 * bandages, 1,000 elemental and 300 catalytic runes and its tele-orb instead. A round is [ROUND_TICKS] ticks (2009's ten
 * minutes at 0.6 s, whatever this world's tick) and runs its full time unless the hunted dies or its stone is full: the
 * lobby's rule that a stalled round ends early (FogMatch.stallCheck) is off here, as a side with a lead could wait it out; both sides run.
 *
 * Heads: duel_macro's fight (attack: a style with its whole set and its prayer; melee: the set or a special; mage: ice
 * or blood barrage, paid in the game's runes), the overhead, a move (two tiles one of eight ways, or to the Fist, the
 * nearest house's barrier, the nearest dispenser) and the game's own act (take a stone, wield it, pass a barrier, warp,
 * a bandage, the orb, run on). Pays charges: each side gets (its charges gained - its opponent's) / 1,000 a step, and at
 * the match's end 1 for the win, -1 for the loss, 0 for a tie.
 */
object Fog {
    const val SPACE = "fog"
    const val ROUND_TICKS = 1000
    /** Where a pair stands before its match takes it into the arena: the lobby, side by side (no zone of the game's acts there). */
    val LOBBY = Location(1700, 5600, 0)
    private const val PAY = 1000.0

    val task = Episodes.Task("fog", "Fist of Guthix: a 1v1 match of two rounds in the game's arena north of Varrock; each side the hunted once (the " +
        "first drawn), the hunted gathering charges with a wielded stone of power (more nearer the Fist, which drains its attack, defence, ranged and " +
        "magic and hurts it now and then; the houses shelter it), the hunter trying to kill it. Each side's kit is a duel_macro_mixed draw without food, " +
        "potions or runes, with the game's 5 bandages, 1,000 elemental and 300 catalytic runes and a tele-orb. Pays (charges gained - the opponent's) " +
        "/ 1,000 each step and 1 / -1 / 0 at the end for a win, loss or tie. Players pair in order (0-1, 2-3, ...). The space is `$SPACE`.",
        FoG.FIST, 50, 2 * (FogRules.COUNTDOWN_TICKS + ROUND_TICKS + 5) + 20, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, spaceName = SPACE)

    fun owns(task: Episodes.Task) = task.space == SPACE

    /** The arena's zone and the stone's two hands, once: a lean world has no class scan to load the game's listeners. */
    private var ready = false
    private fun ready() {
        if (ready) return
        core.game.world.map.zone.ZoneBuilder.configure(FogMatch.Arena)
        ready = true
    }

    /** [b]'s fixture made legal for the arena: its gear, the game's supplies, nothing the passage bans. */
    fun fixture(b: Duel.Build, i: Int): Map<String, Any?> {
        ready()
        val f = b.fixture(LOBBY.transform(i % 2, 0, 0)).toMutableMap()
        val bandage = core.cache.def.impl.ItemDefinition.forId(FoG.BANDAGES).isStackable
        f["inventory"] = (b.sets.drop(1).flatten() + b.items).filter { it !in b.sets[0] }.distinct().map { mapOf("id" to it) } +
            (if (bandage) listOf(mapOf("id" to FoG.BANDAGES, "count" to FogRules.BANDAGES)) else List(FogRules.BANDAGES) { mapOf("id" to FoG.BANDAGES) }) +
            listOf(mapOf("id" to FoG.ELEMENTAL_RUNE, "count" to FogRules.ELEMENTAL_RUNES), mapOf("id" to FoG.CATALYTIC_RUNE, "count" to FogRules.CATALYTIC_RUNES),
                mapOf("id" to FoG.TELE_ORB))
        return f
    }

    /** One side's match, what its last step counted, and the tick it ended on. */
    class Side(val match: FogMatch) { var mine = 0; var theirs = 0; var since = 0 }
    private val sides = java.util.WeakHashMap<Episodes.Episode, Side>()
    fun side(e: Episodes.Episode): Side? = sides[e]

    /** Starts a pair's match (game thread, both fixtures on): the engine's own, its round in 2009's ticks and no stall. */
    fun start(a: Player, b: Player, ea: Episodes.Episode, eb: Episodes.Episode) {
        ready()
        for (p in listOf(a, b)) { FogMatch.of(p)?.let { if (it.phase != FogMatch.Phase.OVER) it.finish(null) }; p.settings.setRunToggled(true) }
        val m = FogMatch(a, b, ROUND_TICKS, Int.MAX_VALUE)
        m.start()
        sides[ea] = Side(m); sides[eb] = Side(m)
    }

    /** A pair's match ended early (a restart before it was over): no pay, nobody's rating. */
    fun clear(p: Player) { FogMatch.of(p)?.let { if (it.phase != FogMatch.Phase.OVER) it.finish(null) } }

    // ---- a live match's seat ----

    /**
     * A person's character in a live match, handed to the policy by its own AI (platform.agent.Fights, Seats.playPerson):
     * its rows in this space as env_step reads them and its acts through [act], in its own gear as the passage left it
     * (Duel.read; the passage's bandages, runes and orb), against whoever the waiting room paired it with, from the
     * countdown to the match's end. The match is the lobby's own (FogLobby.start), so a round is the world's ten minutes,
     * not [ROUND_TICKS]: the row's time left is its share of that round ([arrays]).
     */
    class Live(val p: Player, val match: FogMatch) : Seats.Play {
        override val space = SPACE
        private val fight = Seats.Fight(p, task)
        private val side = Side(match).also { it.mine = match.charges(p); it.theirs = match.charges(match.opponent(p)); sides[fight.e] = it }
        init { fight.begin(match.opponent(p)) }

        override fun row(): Map<String, Any?>? {
            if (match.phase == FogMatch.Phase.OVER || FogMatch.of(p) !== match) return null
            fight.step()
            val o = match.opponent(p)
            val gained = max(0, match.charges(p) - side.mine); val lost = max(0, match.charges(o) - side.theirs)
            side.mine = match.charges(p); side.theirs = match.charges(o)
            val s = fight.side!!
            return arrays(fight.e, p, doubleArrayOf(s.dealt / 50.0, s.taken / 50.0, gained / 28.0, lost / 28.0))
        }

        override fun act(a: Agent, act: List<Int>): String = Fog.act(a, p, fight.e, act)

        override fun release() = fight.release()
    }

    // ---- the space ----

    class Entry(val name: String, val columns: List<String>, val doc: String) { val n get() = columns.size }

    val OBS = listOf(
        Entry("self", listOf("hitpoints", "prayer", "protect_magic", "protect_missiles", "protect_melee", "run_energy", "running", "special", "frozen",
            "attack_drained", "defence_drained", "bandages", "orb", "stone_worn", "stone_carried", "weapon_melee", "weapon_ranged", "weapon_magic",
            "ice_casts", "blood_casts"),
            "this side: hitpoints / 99, prayer / 99, its overheads, run energy / 100, running, special / 100, ticks frozen / 16, the share of its " +
                "attack and defence the stone has drained, bandages / 5, the orb carried, a stone wielded, a stone in the pack, the weapon held by " +
                "kind (a weapon's name: melee, ranged, magic), ice and blood barrages its runes pay for / 50"),
        Entry("opponent", listOf("visible", "hitpoints", "protect_magic", "protect_missiles", "protect_melee", "frozen", "stone_worn", "weapon_melee",
            "weapon_ranged", "weapon_magic", "dx", "dy", "distance"),
            "the opponent as this side sees it (all 0 while it shelters in a house): seen, its hitpoints' share, its overheads, ticks frozen / 16, " +
                "a stone wielded, its weapon by kind, dx and dy from this side / 48, the distance / 48"),
        Entry("game", listOf("hunted", "playing", "countdown", "round_two", "time_left", "my_charges", "their_charges", "packet_here", "next_packet",
            "hurt_in", "in_house", "house_cooldown", "house_open", "x", "y", "fist_distance", "house_dx", "house_dy", "dispenser_dx", "dispenser_dy"),
            "the match: this side the hunted, a round being played, its countdown, the second round, the round's ticks left / ${ROUND_TICKS}, the " +
                "charges this side and the opponent stored / ${FogRules.MAX_CHARGES}, the packet the stone would gather where this side stands / 28 " +
                "(the hunted's), ticks to the next packet / ${FogRules.PACKET_TICKS}, packets to the next hurt / ${FogRules.PACKETS_PER_HURT}, in a " +
                "house, ticks before a house takes it again / ${FogRules.HOUSE_COOLDOWN}, a house would take it now, where it stands from the Fist / 48, " +
                "its distance from the Fist / 48, dx and dy to the nearest house's nearest barrier and to the nearest dispenser / 48"),
        Entry("events", listOf("damage_dealt", "damage_taken", "gained", "their_gained"),
            "the step's damage dealt and taken / 50, charges this side and the opponent gathered / 28"),
        Entry(BuildView.ENTRY, BuildView.COLUMNS, BuildView.DOC))
    val PRIVILEGED = Entry("privileged", listOf("hitpoints_exact", "opp_hitpoints_exact", "opp_dx", "opp_dy"),
        "for a critic only: both sides' hitpoints / 1000, where the opponent is (in a house too) / 48")
    val HEADS = linkedMapOf("attack" to 4, "melee" to 6, "mage" to 3, "prayer" to 5, "move" to 12, "fog" to 8)
    val sizes: Pair<Int, Int> = (OBS.sumOf { it.n } + PRIVILEGED.n) to HEADS.values.sum()
    private val OVERHEADS = listOf(PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MELEE)
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)

    fun contract(): Map<String, Any?> = linkedMapOf(
        "observation" to OBS.map { linkedMapOf("name" to it.name, "shape" to listOf(it.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to it.doc, "columns" to it.columns) },
        "privileged" to listOf(linkedMapOf("name" to PRIVILEGED.name, "shape" to listOf(PRIVILEGED.n), "doc" to PRIVILEGED.doc)),
        "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
            "dependencies" to DuelMacro.DEPENDENCIES.filterKeys { it != "farcast" }.mapValues { (h, opts) -> opts.filterKeys { it < HEADS[h]!! }.entries.associate { (k, req) -> k.toString() to req.mapValues { (_, l) -> l.map { listOf(it.first, it.second) } } } },
            "doc" to "act is one integer per head, applied in the order prayer, fog, the style's set, move, attack. attack, melee and mage are " +
                "duel_macro's (1 magic, 2 ranged, 3 melee; melee 1 the set, 2-5 the godsword, claws, maul, dragon dagger's special; mage 1 ice, 2 " +
                "blood barrage, paid in the game's runes). prayer: 0 as it is, 1-3 protect from magic, missiles, melee, 4 every overhead off. move: " +
                "1-8 a walk two tiles north, north-east, east, south-east, south, south-west, west, north-west; 9 to the Fist; 10 to the nearest " +
                "house's nearest barrier; 11 to the nearest stone dispenser; a move breaks off an attack. fog: 1 take a stone (beside a dispenser), " +
                "2 wield the stone, 3 pass a house's barrier (in or out), 4 the house's portal, 5 a bandage, 6 the tele-orb, 7 run on; a pass, warp " +
                "or orb is the step's only act. Masks close what the game would refuse."),
        "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })

    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(PRIVILEGED.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    // ---- what a side can do ----

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun twoHanded(id: Int) = Duel.def(id).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false) == true
    fun stoneWorn(p: Player) = p.equipment[3]?.id?.let { it in FoG.STONES } == true
    fun stoneCarried(p: Player) = FoG.STONES.any { p.inventory.containsItem(Item(it)) }
    private fun alive(p: Player) = p.skills.lifepoints > 0 && !core.game.node.entity.combat.DeathTask.isDead(p)
    private fun playing(m: FogMatch) = m.phase == FogMatch.Phase.PLAYING

    /** The barriers of each house: two tiles off its portal on each side. */
    val BARRIERS: List<Location> = FoG.HOUSES.flatMap { h -> listOf(h.transform(0, 2, 0), h.transform(2, 0, 0), h.transform(0, -2, 0), h.transform(-2, 0, 0)) }
    private val DISPENSERS: List<Location> = FoG.DISPENSERS.flatMap { listOf(it.first, it.second) }
    /** The nearest of [ls] to [at] (ties: the list's order). */
    private fun nearest(at: Location, ls: List<Location>) = ls.minWithOrNull(compareBy { cheb(at, it) })!!

    /** Ice (k 0) or blood barrage (k 1): how many casts the runes pay for, the game's own reckoning (SpellUtils.hasRunes: the
     *  elemental and catalytic runes stand in for one rune of any of their kinds each). */
    fun casts(p: Player, k: Int): Int {
        val spell = SpellBookManager.SpellBook.ANCIENT.getSpell(Duel.SPELLS[k]) as? core.game.node.entity.combat.spell.CombatSpell ?: return 0
        val elemental = setOf(core.game.node.entity.combat.spell.Runes.AIR_RUNE, core.game.node.entity.combat.spell.Runes.WATER_RUNE,
            core.game.node.entity.combat.spell.Runes.EARTH_RUNE, core.game.node.entity.combat.spell.Runes.FIRE_RUNE).map { it.id }.toSet()
        var e = 0; var c = 0
        for (r in spell.castRunes) if (r.id in elemental) e += r.amount else c += r.amount
        val ne = p.inventory.getAmount(FoG.ELEMENTAL_RUNE); val nc = p.inventory.getAmount(FoG.CATALYTIC_RUNE)
        return minOf(if (e == 0) Int.MAX_VALUE else ne / e, if (c == 0) Int.MAX_VALUE else nc / c).coerceAtMost(999)
    }

    /** Ice (k 0) or blood barrage (k 1) for [p] now, where it has the book, the level and the runes; else null. */
    private fun payable(p: Player, k: Int) = (SpellBookManager.SpellBook.ANCIENT.getSpell(Duel.SPELLS[k]) as? core.game.node.entity.combat.spell.CombatSpell)
        ?.takeIf { p.spellBookManager.spellBook == SpellBookManager.SpellBook.ANCIENT.interfaceId && p.skills.getLevel(Skills.MAGIC) >= it.level && casts(p, k) > 0 }

    private fun castable(p: Player, o: Player, k: Int): Boolean {
        return payable(p, k) != null && p.getAttribute("magic-delay", 0) <= GameWorld.ticks && p.getAttribute("magic:delay", -1) <= GameWorld.ticks &&
            p.location.withinDistance(o.location, 10)
    }

    private fun meleeOk(p: Player, b: Duel.Build, k: Int): Boolean {
        val set = DuelMacro.loadout(b, 3, k) ?: return false
        if (!DuelMacro.holds(p, set)) return false
        if (k == 1) return true
        val w = DuelMacro.SPECS[k - 2]
        if (p.settings.specialEnergy < (Duel.SPECIALS[w] ?: Int.MAX_VALUE)) return false
        return !twoHanded(w) || p.equipment[5] == null || p.inventory.freeSlots() > 0
    }

    /** Whether a house would take [p] through the barrier beside it now. */
    private fun houseOpen(m: FogMatch, p: Player) = m.canEnterHouse(p) == null && cheb(p.location, nearest(p.location, BARRIERS)) <= 1

    fun masks(p: Player, e: Episodes.Episode): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        val s = sides[e]; val m = s?.match; val o = m?.opponent(p)
        val live = m != null && o != null && playing(m) && alive(p)
        val inHouse = live && m!!.inHouse(p)
        val fight = live && !inHouse && !m!!.inHouse(o!!)
        val b = e.build!!
        val free = Duel.frozen(p) == 0
        val melee = listOf(1) + (1..5).map { i(fight && meleeOk(p, b, it)) }
        val mage = listOf(1) + (0..1).map { i(fight && DuelMacro.styleSet(b, 1) != null && castable(p, o!!, it)) }
        val ranged = fight && DuelMacro.loadout(b, 2)?.let { DuelMacro.holds(p, it) } == true
        val attack = listOf(1, i(mage.drop(1).any { it == 1 }), i(ranged), i(melee.drop(1).any { it == 1 }))
        val pts = p.skills.prayerPoints > 0; val level = p.skills.getStaticLevel(Skills.PRAYER)
        val prayer = listOf(1) + OVERHEADS.map { i(live && pts && level >= it.level) } + i(live)
        val walk = live && !inHouse && free
        val hunted = live && m!!.hunted === p
        val move = listOf(1) + DIRS.map { i(walk) } + listOf(i(walk), i(walk), i(walk && hunted && !stoneWorn(p) && !stoneCarried(p)))
        val atDispenser = hunted && !inHouse && cheb(p.location, nearest(p.location, DISPENSERS)) <= 1
        val fog = listOf(1, i(atDispenser && !stoneWorn(p) && !stoneCarried(p) && p.inventory.freeSlots() > 0),
            i(hunted && stoneCarried(p)), i(inHouse || (hunted && houseOpen(m!!, p))), i(inHouse),
            i(live && p.skills.lifepoints < p.skills.maximumLifepoints && p.inventory.containsItem(Item(FoG.BANDAGES))),
            i(live && p.inventory.containsItem(Item(FoG.TELE_ORB))), i(live && !p.settings.isRunToggled && p.settings.runEnergy >= 1.0))
        return linkedMapOf("attack" to attack, "melee" to melee, "mage" to mage, "prayer" to prayer, "move" to move, "fog" to fog)
    }

    private val L = FogListeners()

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, e: Episodes.Episode, act: List<Int>): String {
        val m = sides[e]?.match ?: return "no match"
        val o = m.opponent(p)
        if (!playing(m) || !alive(p)) return "waiting"
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        when (val pr = head("prayer")) {
            in 1..3 -> OVERHEADS[pr - 1].let { if (!p.prayer.get(it) && p.skills.prayerPoints > 0) p.prayer.toggle(it); did.add("prayer $pr") }
            4 -> { OVERHEADS.filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }; did.add("overheads off") }
        }
        val g = head("fog")
        Rolls.with(p) { when (g) {
            1 -> if (L.takeStone(p)) did.add("take stone")
            2 -> if (Duel.click(a, p, FoG.STONES.toList(), "Wield")) did.add("wield stone")
            3 -> RegionManager.getObject(nearest(p.location, BARRIERS))?.let { if (L.pass(p, it)) did.add("pass") }
            4 -> if (FogListeners.portal(p)) did.add("warp")
            5 -> p.inventory.toArray().firstOrNull { it?.id == FoG.BANDAGES }?.let { if (FogListeners.bandage(p, it)) did.add("bandage") }
            6 -> p.inventory.toArray().firstOrNull { it?.id == FoG.TELE_ORB }?.let { if (FogListeners.orb(p, it)) did.add("orb") }
            7 -> { p.settings.setRunToggled(true); did.add("run") }
        }; Unit }
        if (g in 3..4 || g == 6 && "orb" in did) return did.joinToString(", ")
        val b = e.build!!
        val attack = head("attack").takeIf { it in 1..3 } ?: 0
        val melee = if (attack == 3) head("melee").coerceIn(1, 5) else 0
        val spell = if (attack == 1) head("mage").coerceIn(1, 2) else 0
        val fighting = p.properties.combatPulse.let { it.isAttacking && it.getVictim() === o }
        var wielded = false
        DuelMacro.loadout(b, attack, melee)?.forEach { id -> if (!p.equipment.containsItem(Item(id)) && Duel.click(a, p, listOf(id), "Wield", "Wear")) wielded = true }
        if (attack > 0 && p.skills.prayerPoints > 0) for (pr in DuelMacro.prayers(b, attack))
            if (!p.prayer.get(pr) && p.skills.getStaticLevel(Skills.PRAYER) >= pr.level) p.prayer.toggle(pr)
        if (attack > 0) {
            if (melee >= 2 && !p.settings.isSpecialToggled) {
                if (wielded) e.side?.respec = true
                else if (p.settings.specialEnergy >= (Duel.SPECIALS[p.equipment[3]?.id] ?: Int.MAX_VALUE)) {
                    p.settings.toggleSpecialBar()
                    if (fighting) content.interfaces.CombatTabInterface.instantSpec(p)
                }
            } else if (melee < 2 && p.settings.isSpecialToggled) p.settings.toggleSpecialBar()
            did.add("attack $attack" + (if (melee > 0) " melee $melee" else "") + (if (spell > 0) " mage $spell" else ""))
        }
        val mv = head("move")
        val to = when {
            Duel.frozen(p) > 0 || m.inHouse(p) -> null
            mv in 1..8 -> DIRS[mv - 1].let { (dx, dy) -> p.location.transform(dx, dy, 0) }
            mv == 9 -> FoG.FIST
            mv == 10 -> nearest(p.location, BARRIERS)
            mv == 11 -> nearest(p.location, DISPENSERS)
            else -> null
        }
        if (to != null) {
            a.send(Packet.WorldspaceWalk(p, to.x, to.y, false))
            did.add("move $mv")
            return did.joinToString(", ") // the step breaks an attack off: the set and prayer are on, nothing goes out
        }
        when {
            attack == 1 -> if (castable(p, o, spell - 1))
                a.send(Packet.ComponentPlayerAction(p, o.index, SpellBookManager.SpellBook.ANCIENT.interfaceId, Duel.SPELLS[spell - 1]))
            attack > 1 && e.side?.respec == true -> e.side?.reattack = true // a special waits for its bar (DuelMacro.act's)
            attack > 1 && (wielded || !fighting) -> a.send(Packet.PlayerAttack(p, o))
        }
        return if (did.isEmpty()) "noop" else did.joinToString(", ")
    }

    // ---- what it sees, what it pays ----

    private fun kind(id: Int?) = if (id == null) -1 else Duel.itemStyle(id)
    private fun overheads(p: Player) = OVERHEADS.map { b(p.prayer.get(it)) }

    fun arrays(e: Episodes.Episode, p: Player, ev: DoubleArray): Map<String, Any?> {
        val s = sides[e] ?: return waiting()
        val m = s.match; val o = m.opponent(p)
        val w = kind(p.equipment[3]?.id)
        val self = listOf(p.skills.lifepoints / 99.0, p.skills.prayerPoints / 99.0) + overheads(p) +
            listOf(p.settings.runEnergy / 100.0, b(p.settings.isRunToggled), p.settings.specialEnergy / 100.0, Duel.frozen(p) / 16.0,
                1.0 - p.skills.getLevel(Skills.ATTACK).toDouble() / p.skills.getStaticLevel(Skills.ATTACK), 1.0 - p.skills.getLevel(Skills.DEFENCE).toDouble() / p.skills.getStaticLevel(Skills.DEFENCE),
                p.inventory.getAmount(FoG.BANDAGES) / 5.0, b(p.inventory.containsItem(Item(FoG.TELE_ORB))), b(stoneWorn(p)), b(stoneCarried(p)),
                b(w == 0), b(w == 1), b(w == 2), casts(p, 0) / 50.0, casts(p, 1) / 50.0)
        val seen = !m.inHouse(o)
        val ow = kind(o.equipment[3]?.id)
        val opp = if (!seen) List(OBS[1].n) { 0.0 } else listOf(1.0, o.skills.lifepoints.toDouble() / o.skills.maximumLifepoints) + overheads(o) +
            listOf(Duel.frozen(o) / 16.0, b(stoneWorn(o)), b(ow == 0), b(ow == 1), b(ow == 2), (o.location.x - p.location.x) / 48.0, (o.location.y - p.location.y) / 48.0, cheb(o.location, p.location) / 48.0)
        val hunted = m.hunted === p
        val play = playing(m)
        val house = nearest(p.location, BARRIERS); val disp = nearest(p.location, DISPENSERS)
        // the round's time left as its share of the round: the task's is [ROUND_TICKS], a live match's the world's ten minutes
        val game = listOf(b(hunted), b(play), b(m.phase == FogMatch.Phase.COUNTDOWN), b(m.round == 2), if (play) m.ticks / m.roundLen.toDouble() else 0.0,
            m.charges(p) / FogRules.MAX_CHARGES.toDouble(), m.charges(o) / FogRules.MAX_CHARGES.toDouble(),
            if (hunted) FogRules.packet(FoG.distance(p.location)) / 28.0 else 0.0, (FogRules.PACKET_TICKS - m.sincePacket) / FogRules.PACKET_TICKS.toDouble(),
            (FogRules.PACKETS_PER_HURT - m.packets % FogRules.PACKETS_PER_HURT) / FogRules.PACKETS_PER_HURT.toDouble(),
            b(m.inHouse(p)), m.houseCooldown(p) / FogRules.HOUSE_COOLDOWN.toDouble(), b(play && hunted && houseOpen(m, p)),
            (p.location.x - FoG.FIST.x) / 48.0, (p.location.y - FoG.FIST.y) / 48.0, FoG.distance(p.location) / 48.0,
            (house.x - p.location.x) / 48.0, (house.y - p.location.y) / 48.0, (disp.x - p.location.x) / 48.0, (disp.y - p.location.y) / 48.0)
        val b = e.build!!
        val spells = if (DuelMacro.styleSet(b, 1) == null) emptyList() else (0..1).map { payable(p, it) }
        val styles = DuelMacro.styles(p, o.takeIf { seen }, b, spells.firstOrNull { it != null }?.let { it.getMaximumImpact(p, p, core.game.node.entity.combat.BattleState(p, p)) })
        val obs = linkedMapOf("self" to self, "opponent" to opp, "game" to game, "events" to ev.toList(),
            BuildView.ENTRY to BuildView.of(p, styles, spells.firstOrNull() != null, false))
        val priv = listOf(p.skills.lifepoints / 1000.0, o.skills.lifepoints / 1000.0, (o.location.x - p.location.x) / 48.0, (o.location.y - p.location.y) / 48.0)
        return linkedMapOf("obs" to obs, "mask" to masks(p, e), "privileged" to priv)
    }

    fun begin(e: Episodes.Episode, p: Player): Map<String, Any?> {
        val s = sides[e] ?: return waiting()
        s.mine = s.match.charges(p); s.theirs = s.match.charges(s.match.opponent(p)); s.since = GameWorld.ticks
        return arrays(e, p, DoubleArray(4)) // no step behind it: nothing dealt, taken or gathered
    }

    /** A step's result (game thread): the charges gathered on both sides, the match's end, the next observation. */
    fun settle(e: Episodes.Episode, p: Player?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds)
        val s = sides[e]
        if (p == null || s == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        val m = s.match; val o = m.opponent(p)
        val mine = m.charges(p); val theirs = m.charges(o)
        val gained = max(0, mine - s.mine); val lost = max(0, theirs - s.theirs)
        s.mine = mine; s.theirs = theirs
        val over = m.phase == FogMatch.Phase.OVER
        val won = over && m.result?.winner === p
        val end = if (!over) 0.0 else if (won) 1.0 else if (m.result?.winner == null) 0.0 else -1.0
        val r = (gained - lost) / PAY + end
        val truncated = !over && e.ticks >= e.task.budget
        e.done = over || truncated
        e.returned += r
        info["success"] = won; info["return"] = e.returned; info["charges"] = mine; info["their_charges"] = theirs
        // the duel's protected column (DuelMacro.shape), for a trainer's --prayer-reward: each of the opponent's swings at
        // this side since its last step, +- its attack speed / 5 by whether this side's overhead met it
        info["shape"] = linkedMapOf("protected" to Duel.log(o).filter { it.tick >= s.since }.sumOf { (if (it.prayer == it.style) 1.0 else -1.0) * it.speed / 5.0 })
        s.since = GameWorld.ticks
        if (e.done) info["fog"] = linkedMapOf("won" to won, "tie" to (over && m.result?.winner == null), "charges" to mine, "their_charges" to theirs, "round" to m.round)
        val ev = doubleArrayOf(dealt / 50.0, taken / 50.0, gained / 28.0, lost / 28.0)
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, p, ev) +
            linkedMapOf("reward" to r, "terminated" to over, "truncated" to truncated, "info" to info)
    }
}
