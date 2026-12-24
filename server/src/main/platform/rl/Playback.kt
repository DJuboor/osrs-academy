package platform.rl

import content.area.tzhaar.TzhaarFightCavesPlugin
import content.area.tzhaar.TzhaarFightCaveNPC
import content.boss.kalphiteking.KalphiteKing
import content.item.tier90.DualWield
import content.minigame.inferno.Inferno
import content.minigame.inferno.Jal
import content.minigame.inferno.ZukFight
import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsBarricade
import content.minigame.castlewars.CastleWarsTeam
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.json.simple.JSONValue
import platform.agent.Agents
import platform.agent.Tool
import platform.agent.ToolError
import platform.live.Live
import platform.live.Views
import java.util.concurrent.TimeUnit

/**
 * A graded fight played on a world: the kernel's record of it (rs_rl.tape) drawn by the engine, with no rolls. Each
 * tick every player and NPC of the record walks (or, a jump past a step or a floor, is put) to its tile, faces its
 * target, swings as the engine draws that swing (its swing handler's own animation, graphics and projectile; a spell's
 * own), takes the record's hits as hitsplats with the engine's impact graphics, eats, drinks and wears what the record
 * says, and has the record's hitpoints; nothing it does is decided here. The seats are env_reset's characters, in its
 * order; an NPC of the record is the seats' fight's own where it has one of that id, the world's nearest of that id,
 * else one made for the run. A Castle Wars record's score, standards and tunnel rocks are the replay's (LeagueReplays.score),
 * and its barricades stand as the game's own NPCs, made for the run: put up, set alight and knocked down as it says.
 */
object Playback {
    /** Food's and Potion's animation: the record's eat or drink. */
    private val EAT = Animation(829)

    /** A swing gone out and not yet landed: its hit draws the impact its handler draws. */
    /** A swing out at an actor; [due] the frame its hit lands on where that is known (the Inferno's monsters'), else 0. */
    private class Swing(val by: Entity, val style: CombatStyle, val spell: CombatSpell?, val due: Int = 0)

    private class Run(val frames: List<Map<*, *>>, val seats: List<String>, val players: List<Player>, val fight: Boss.Fight?, val dx: Int, val dy: Int, val dz: Int,
                      val task: String) {
        val castle = task == "castle-wars"
        var next = 0
        /** each actor's entity, in the record's order (a cave's monsters join as they come) */
        val actors = ArrayList<Entity?>()
        val view = View()
        val made = ArrayList<NPC>()
        val hp = ArrayList<Int>()
        val deaths = ArrayList<Int>()
        val pending = HashMap<Int, ArrayDeque<Swing>>()
        /** what a swing shows ticks after it goes out (a Jad's rock on its target), by the frame it shows on */
        val later = HashMap<Int, ArrayList<() -> Unit>>()
        /** the frame each actor's hitpoints ran out on */
        val fell = HashMap<Int, Int>()
        var score: Map<String, Int>? = null
        var standards: Map<String, Map<String, Any>>? = null
        /** each barricade standing, by the record's id, and the ones whose death has played; each mouth's rocks */
        val bars = HashMap<Int, NPC>()
        val dying = HashSet<Int>()
        var mouths: List<Int>? = null
        var doors: Int? = null
    }

    /** A monster made for a record: it goes when the record says so ([join], [end]), not as the world ends its death, which
     *  would give its index, its name in the replay, to the next while it still falls. */
    private class StandIn(id: Int, at: Location) : NPC(id, at) {
        override fun finalizeDeath(killer: Entity?) {}
    }

    /** Zuk and his glyph face south whatever they strike, as the fight never turns them (Zuk.begin). */
    private fun still(e: Entity) = e is NPC && (e.id == Inferno.ZUK || e.id == Inferno.GLYPH)

    private val HEALERS = setOf(Inferno.HURKOT, Inferno.ZUK_HURKOT, Inferno.MEJJAK)
    /** The Inferno's that come with an animation, by OSRS's seq: Zuk out of his prison, a Jal-MejJak out of the lava. */
    private val RISES = mapOf(Inferno.ZUK to 7563, Inferno.MEJJAK to 2864)
    private val STILL = core.game.node.entity.npc.NPCBehavior()

    /** The records being played, by their first seat: two Bench runs on one world each play their own. */
    private val runs = java.util.concurrent.ConcurrentHashMap<String, Run>()

    /** A record's score by team or player as its last played frame had it, for a scene of [seats]. */
    fun score(seats: List<String>): Map<String, Int>? = runs.values.firstOrNull { it.seats.any { s -> s in seats } }?.score

    /** A Castle Wars record's standards (LeagueReplays.standards' form), for a scene of [seats]. */
    fun standards(seats: List<String>): Map<String, Map<String, Any>>? = runs.values.firstOrNull { it.castle && it.seats.any { s -> s in seats } }?.standards

    /** A Castle Wars record's tunnel mouths' rocks (LeagueReplays.mouths' form), for a scene of [seats]. */
    fun mouths(seats: List<String>): List<Int>? = runs.values.firstOrNull { it.castle && it.seats.any { s -> s in seats } }?.mouths

    /** Open Castle Wars gates, then side doors, in team order. Older records have no door state. */
    fun doors(seats: List<String>): Int? = runs.values.firstOrNull { it.castle && it.seats.any { s -> s in seats } }?.doors

    /** Positions and HP come from the tape. A world tick can also move or heal the same actors before Feed runs. */
    class View {
        val visible = LinkedHashMap<Entity, Location>()
        val life = HashMap<Entity, Int>()
        val maximum = HashMap<Entity, Int>()
        val vitals = HashMap<Player, List<Int>>()
        val prayers = HashMap<Player, List<String>>()
        val swings = HashMap<Entity, String>()
        val fallen = HashSet<Entity>()
        val aimed = HashMap<Entity, Entity>()
        val casts = HashMap<Entity, Int>()
        val packs = HashMap<Int, List<Map<String, Any>>>()
        val followers = HashMap<Player, Map<String, Any>>()
        var stores: List<List<List<Int>>>? = null
        var barriers: List<List<Int>>? = null
        var jadSwing: Int? = null
        var wave: Int? = null
        var frame = -1

        /** The presentation world drains prayer and restores special energy on its own clock.
         *  Older tapes only know which prayers were on. Never report the stand-in's counters. */
        fun kit(player: Player): Map<String, Any?> {
            val out = Views.kit(player).toMutableMap()
            val prayer = mutableMapOf<String, Any>("active" to prayers[player].orEmpty())
            out["prayer"] = prayer
            out["familiar"] = followers[player]
            out.remove("spec")
            vitals[player]?.let { (points, max, energy) ->
                prayer["points"] = points
                prayer["max"] = max
                out["spec"] = energy
            }
            life[player]?.let { out["hp"] = listOf(it, maximum[player] ?: player.skills.maximumLifepoints) }
            return out
        }

        fun draw(e: Entity, row: Map<String, Any?>, fall: Boolean): Map<String, Any?> {
            val tile = visible[e] ?: return row
            val out = row.toMutableMap()
            out["x"] = tile.x; out["y"] = tile.y; out["z"] = tile.z
            life[e]?.let { out["hp"] = it }
            maximum[e]?.let { out["maxHp"] = it }
            if (e is NPC && (e in swings || e in fallen || out["anim"] in listOf(404, 422, 9055))) {
                KalphiteKing.replayAnimation(e.id, swings[e], e in fallen)?.let { out["anim"] = it }
            }
            aimed[e]?.let { out["target"] = if (it is Player) Live.key(it) else "#${it.index}" }
            // Keep a simultaneous block from hiding the launch, but always let a death win.
            if (!fall && e !in fallen) casts[e]?.let { out["anim"] = it }
            if (e is NPC && e.id == 2745) {
                if (out["anim"] in listOf(9276, 9277, 9300)) out.remove("anim")
                if (!fall) jadSwing?.let { out["anim"] = it }
            }
            return out
        }
    }

    fun view(seats: List<String>): View? = seats.firstOrNull()?.let { runs[it] }?.takeIf { it.seats == seats }?.view

    /** Whether a record is played on [seats] now. */
    fun plays(seats: List<String>): Boolean = runs.values.any { r -> r.seats.any { it in seats } }

    private fun num(x: Any?): Int = (x as Number).toInt()
    private fun ints(x: Any?): List<Int> = (x as List<*>).map(::num)

    /** [rec] on the world: where its tiles stand here, and its first frame (its actors found or made there). Game thread. */
    private fun load(rec: Map<*, *>, seats: List<String>): Run {
        val frames = (rec["frames"] as? List<*>)?.map { it as Map<*, *> }?.takeIf { it.isNotEmpty() } ?: throw ToolError("record: no frames")
        val tiles = (frames[0]["a"] as List<*>).map(::ints)
        val players = seats.map { Agents.get(it)?.player ?: throw ToolError("$it: not online (env_reset's characters, in its order)") }
        val anchor = players[0].location
        val episode = Env.episode(Live.key(seats[0]))
        val fight = episode?.fight
        // where the record's tiles stand on this world: a team fight's from its instance's corner and a Fight Cave's from
        // its copy's (the kernel's are from the template's), a fight's copy of its chamber, a duel's or an arena's tiles
        // from its first seat's (the kernel's are from its middle), else the map's own (a copy of its region moved there)
        val cave = players[0].getAttribute<TzhaarFightCavesPlugin?>(TzhaarFightCavesPlugin.CAVE, null)?.base
        val inferno = content.minigame.inferno.Inferno.run(players[0])?.base
        val (dx, dy, dz) = when {
            // Both kernels use local tiles. Applying the shift for absolute tiles sends them outside their rooms.
            rec["task"] == "stealing-creation" && (rec["relative"] == true || (frames[0]["s"] as? Map<*, *>)?.containsKey("plan") == true) -> {
                val game = requireNotNull(episode?.let { Sc.round(it) }).game
                val plan = (frames[0]["s"] as? Map<*, *>)?.get("plan")
                if (plan != null && ints(plan) != game.plan.flatMap { row -> row.map { it.first * 8 + it.second } })
                    throw ToolError("Stealing Creation playback needs the recorded sc_plan at reset")
                Triple(game.base.x, game.base.y, game.base.z)
            }
            rec["task"] == "corp" -> {
                val chamber = requireNotNull(fight).chamber
                Triple(chamber.southWestX, chamber.southWestY, fight.start.z)
            }
            rec["task"] == "zuk" -> requireNotNull(inferno).let { Triple(it.x, it.y, it.z) }
            fight?.stage is Team.Room -> (fight.stage as Team.Room).base.let { Triple(it.x, it.y, it.z) }
            cave != null -> Triple(cave.x, cave.y, cave.z)
            fight != null -> Triple(fight.dx, fight.dy, 0)
            rec["relative"] == true -> Triple(anchor.x - tiles[0][0], anchor.y - tiles[0][1], anchor.z - tiles[0][2])
            else -> (RegionManager.forId(anchor.regionId) as? DynamicRegion)?.takeIf { it.regionId >= 0 }
                ?.let { r -> Triple((r.x shl 6) - ((r.regionId shr 8) shl 6), (r.y shl 6) - ((r.regionId and 0xFF) shl 6), 0) } ?: Triple(0, 0, 0)
        }
        val r = Run(frames, seats.map { Live.key(it) }, players, fight, dx, dy, dz, rec["task"].toString())
        apply(r, 0, jump = true)
        r.next = 1
        return r
    }

    /** Actor [k] of the record, NPC [id] first seen at [at]: a seat in order for a player; for an NPC the fight's own of
     *  that id, the world's nearest, else one made for the run; each held still for the record to move. Game thread. */
    private fun join(r: Run, k: Int, id: Int, at: Location) {
        while (r.actors.size <= k) { r.actors.add(null); r.hp.add(-1); r.deaths.add(0) }
        (r.actors[k] as? NPC)?.let { old ->
            r.view.maximum.remove(old)
            if (r.made.remove(old)) old.clear() else old.isInvisible = true
            r.actors[k] = null
            r.hp[k] = -1
            r.pending.remove(k)
            r.fell.remove(k)
        }
        val e: Entity = if (id < 0) r.players.getOrNull(r.actors.count { it is Player }) ?: throw ToolError("record: more players than seats") else {
            val taken = r.actors.filterIsInstance<NPC>().toSet()
            // the caves' monsters are all made for the record: one the world would end gives its name to the next as it falls
            val own = if (r.task == "zuk" || r.task == "jad") null else r.fight?.npcs?.firstOrNull { it != null && it.id == id && it !in taken }
                ?: Repository.npcs.filter { it.id == id && it !in taken && it.location.z == at.z && it.location.withinDistance(at, 32) }.minByOrNull { it.location.getDistance(at) }
            // the Inferno's own behaviour takes away a monster of no live run: a stand-in has none
            (own ?: StandIn(id, at).also { if (r.task == "zuk") it.behavior = STILL; it.init(); r.made.add(it) }).also {
                RISES[id]?.let { osrs -> it.animate(Animation(Inferno.seq(osrs))); r.view.casts[it] = Inferno.seq(osrs) } // as the fight brings it (Zuk.begin, enrage)
                if (r.task == "zuk") it.behavior = STILL
                 it.setWalks(false); it.setNeverWalks(true); it.setAggressive(false) }
        }
        e.properties.combatPulse.stop()
        e.pulseManager.clear()
        e.walkingQueue.reset()
        e.impactHandler.impactQueue.clear()
        e.properties.teleportLocation = at
        r.actors[k] = e
    }

    /** The record's frame [k] on its actors: moves, looks, swings, hits, hitpoints and the game's state. Game thread. */
    private fun apply(r: Run, k: Int, jump: Boolean = false) {
        val f = r.frames[k]
        val view = r.view
        view.frame = k
        view.jadSwing = null
        view.stores = null
        view.barriers = null
        view.swings.clear()
        view.casts.clear()
        view.aimed.clear()
        view.fallen.clear()
        view.followers.clear()
        view.visible.clear()
        view.life.clear()
        val tiles = (f["a"] as List<*>).map(::ints)
        (f["n"] as? Map<*, *>)?.entries?.map { (a, n) -> a.toString().toInt() to ints(n) }?.sortedBy { it.first }?.forEach { (i, n) ->
            val e = r.actors.getOrNull(i)
            when {
                n[0] == -2 -> {} // an empty place (a familiar not summoned yet)
                // its first, or a new NPC at a place another had (the cave's next monster)
                e == null || e is NPC && n.getOrNull(2) == 1 -> join(r, i, n[0], Location.create(tiles[i][0] + r.dx, tiles[i][1] + r.dy, tiles[i][2] + r.dz))
                e is NPC && e.id != n[0] -> e.transform(n[0]) // a form's change
            }
            // A presentation character can have a different level from the recorded kit.
            if (n[0] != -2 && n[1] > 0) r.actors.getOrNull(i)?.let { view.maximum[it] = n[1] }
        }
        (f["w"] as? Map<*, *>)?.forEach { (a, ids) -> (r.actors.getOrNull(a.toString().toInt()) as? Player)?.let { wear(it, ints(ids)) } }
        (f["i"] as? Map<*, *>)?.forEach { (a, slots) ->
            val index = a.toString().toInt()
            val items = (slots as List<*>).map(::ints)
            val player = r.actors.getOrNull(index) as? Player
            if (player == null) {
                view.packs[index] = items.map { (slot, id, count) ->
                    mapOf("slot" to slot, "id" to id, "count" to count, "name" to Item(id, count).name)
                }
                return@forEach
            }
            val pack = items.associateBy { it[0] }
            for (slot in 0 until player.inventory.capacity()) {
                val item = pack[slot]
                val old = player.inventory[slot]
                if (old?.id != item?.get(1) || old?.amount != item?.get(2))
                    player.inventory.replace(item?.let { Item(it[1], it[2]) }, slot)
            }
        }
        (f["p"] as? Map<*, *>)?.forEach { (a, ps) ->
            val player = r.actors.getOrNull(a.toString().toInt()) as? Player ?: return@forEach
            view.prayers[player] = pray(player, ints(ps))
        }
        (f["b"] as? Map<*, *>)?.forEach { (a, bars) ->
            val player = r.actors.getOrNull(a.toString().toInt()) as? Player ?: return@forEach
            view.vitals[player] = ints(bars)
        }
        // Team boss tapes place a familiar directly after the party at its owner's index.
        // An owner on the walk back has no tile, even when the summon still reports itself out.
        val party = r.seats.size
        val teamBoss = r.task == "corp" || r.task == "kalphite-king" || r.task == "rise-of-the-six"
        fun away(a: List<Int>) = (a[0] == -4096 && a[1] == -4096) ||
            (teamBoss && r.task != "corp" && a[0] == 0 && a[1] == 0)
        for ((i, a) in tiles.withIndex()) {
            val e = r.actors.getOrNull(i) ?: continue
            // On the owner's first tick back the summon may still be offset from the offstage tile.
            val absentSummon = teamBoss && i in party until 2 * party &&
                (away(tiles[i - party]) || a[0] < 0 || a[1] < 0)
            if ((e is Player && away(a)) || absentSummon) {
                e.walkingQueue.reset()
                e.properties.combatPulse.setVictim(null)
                if (e is NPC) e.isInvisible = true
                continue
            }
            val to = Location.create(a[0] + r.dx, a[1] + r.dy, a[2] + r.dz)
            val at = e.location
            // the Inferno's record keeps its dead in the list: each is gone once its death has played
            val fell = r.fell.getOrPut(i) { k }.let { if (a[3] > 0) { r.fell[i] = k + 1; k + 1 } else it }
            val hidden = e is NPC && (a[5] == 0 || r.task == "zuk" && a[3] == 0 && k - fell >= (e.properties.deathAnimation.duration.takeIf { it in 1..30 } ?: 6))
            if (!hidden) {
                view.visible[e] = to
                val owner = if (teamBoss || r.task == "stealing-creation") i - party else 0
                if (e is NPC) view.packs[i]?.let { items ->
                    r.players.getOrNull(owner)?.let { view.followers[it] = mapOf("name" to e.name, "items" to items) }
                }
                if (a[3] >= 0) view.life[e] = a[3]
            }
            if (at != to && !hidden) {
                val far = jump || at.z != to.z || maxOf(Math.abs(at.x - to.x), Math.abs(at.y - to.y)) > 2 || e is NPC && e.isInvisible
                if (far) e.properties.teleportLocation = to else {
                    if (e is Player) e.settings.runEnergy = 100.0
                    e.walkingQueue.reset(maxOf(Math.abs(at.x - to.x), Math.abs(at.y - to.y)) > 1)
                    e.walkingQueue.addPath(to.x, to.y)
                }
            }
            if (e is NPC) e.isInvisible = hidden
            val victim = r.actors.getOrNull(a[4]).takeUnless { still(e) }
            if (e.properties.combatPulse.getVictim() !== victim) {
                e.properties.combatPulse.setVictim(victim)
                e.face(victim)
            }
        }
        r.later.remove(k)?.forEach { it() }
        for (ev in (f["e"] as? List<*>).orEmpty()) {
            val v = ev as List<*>
            when (v[0]) {
                "s" -> swing(r, num(v[1]), num(v[2]), num(v[3]), num(v[4]), v[5] == true || v[5] == 1L || v[5] == 1, num(v[6]))
                "h" -> hit(r, num(v[1]), num(v[2]), num(v[3]))
                "kk" -> r.actors.getOrNull(num(v[1]))?.let { view.swings[it] = v[2].toString() }
                "g" -> {
                    val plot = content.minigame.stealingcreation.StealingCreation.Plot.values()[num(v[2])]
                    r.actors.getOrNull(num(v[1]))?.animate(Animation(plot.animation(num(v[3]))))
                }
                "l" -> r.actors.getOrNull(num(v[1]))?.let { ZukFight.spark(it, Location.create(num(v[2]) + r.dx, num(v[3]) + r.dy, r.dz)) } // a Jal-MejJak's lava ball
                "u" -> r.actors.getOrNull(num(v[1]))?.animate(EAT)
                "v" -> r.actors.getOrNull(num(v[1]))?.let { SpellBook.LUNAR.getSpell(14)?.visualize(it, it) } // Vengeance's cast
            }
        }
        for ((i, a) in tiles.withIndex()) {
            val e = r.actors.getOrNull(i) ?: continue
            if (a[3] < 0) continue // hitpoints the record does not keep (a familiar's)
            if (e.skills.lifepoints != a[3]) e.skills.lifepoints = a[3]
            if (r.hp[i] > 0 && a[3] <= 0) { r.deaths[i]++; view.fallen.add(e); e.animate(e.properties.deathAnimation) }
            r.hp[i] = a[3]
        }
        // The tape omits unchanged state. Keep the last score until the next change.
        (f["s"] as? Map<*, *>)?.let { s ->
            when (r.task) {
                "jad", "zuk" -> (s["wave"] as? Number)?.let { view.wave = it.toInt() }
                "castle-wars" -> castle(r, s)
                "stealing-creation" -> {
                    r.score = listOf("blue", "red").zip(ints(s["score"])).toMap()
                    view.barriers = (s["barriers"] as? List<*>)?.map {
                        val b = ints(it)
                        listOf(b[0] + r.dx, b[1] + r.dy, r.dz) + b.drop(2)
                    }
                    view.stores = (s["stores"] as? List<*>)?.map { team -> (team as List<*>).map(::ints) }
                }
                "fist-of-guthix" -> r.score = r.seats.zip(ints(s["score"])).toMap()
                else -> Unit
            }
        }
        for (bar in r.bars.values) view.visible[bar] = bar.location
    }

    /** Each actor's hitpoints back to its frame's after the world's tick: the world's own regeneration is not the record's. */
    private fun hold(r: Run) {
        for ((i, e) in r.actors.withIndex()) if (e != null && r.hp[i] >= 0 && e.skills.lifepoints != r.hp[i]) e.skills.lifepoints = r.hp[i]
    }

    /** A swing as the engine draws it: [by]'s handler for [style] (its special's where [special]), a spell's own. */
    private fun swing(r: Run, by: Int, at: Int, style: Int, spellId: Int, special: Boolean, weapon: Int) {
        val e = r.actors.getOrNull(by) ?: return
        val v = r.actors.getOrNull(at) ?: return
        if (!still(e)) r.view.aimed[e] = v
        if (e is NPC) r.view.swings[e] = "attack"
        if (r.task == "zuk" && e is NPC && special) { // no attack: a Jal's dig, its way up or a raise, the animation in the weapon's place
            r.view.casts[e] = Inferno.seq(weapon)
            e.animate(Animation(Inferno.seq(weapon)))
            return
        }
        val cs = CombatStyle.values()[style.coerceIn(0, 2)]
        val spell = when {
            cs != CombatStyle.MAGIC -> null
            spellId >= 1000 -> SpellBook.ANCIENT.getSpell(spellId - 1000) as? CombatSpell
            spellId >= 0 -> SpellBook.MODERN.getSpell(spellId) as? CombatSpell
            else -> e.properties.autocastSpell
        }
        val state = state(e, v, cs, spell, 0)
        try {
            if (e is Player) {
                if (cs == CombatStyle.RANGE) (cs.swingHandler as RangeSwingHandler).configureRangeData(e, state)
                val h = if (special) cs.swingHandler.getSpecial(weapon) ?: cs.swingHandler
                    else DualWield.swingHandler(e, weapon, cs) ?: cs.swingHandler
                if (spell != null) spell.visualize(e, v) else h.visualize(e, v, state)
            } else if (r.task == "kalphite-king" && e.id == KalphiteKing.MARAUDER && cs == CombatStyle.MAGIC) {
                val flight = 2 + kotlin.math.ceil(e.location.getDistance(v.location) / 2.0).toInt()
                Projectile.create(e, v, KalphiteKing.ORB, 40, 36, 24, 30 * flight).send()
            } else if (r.task == "jad" && TzhaarFightCaveNPC.maxHit(e.id) > 0) {
                if (e.id == 2745) {
                    r.view.jadSwing = TzhaarFightCaveNPC.jadAnimation(cs)
                    // his rock falls the tick before it lands (its handler's visualizeImpact)
                    if (cs == CombatStyle.RANGE) later(r, TzhaarFightCaveNPC.JAD_HIT_DELAY - 1) { v.graphics(Graphics.create(451)) }
                }
                if (cs == CombatStyle.MAGIC && e.id != 2745) r.view.casts[e] = 9266
                TzhaarFightCaveNPC.visualizeSwing(e, v, cs)
            } else if (r.task == "zuk" && e is NPC) {
                // The generic NPC has no JalSwing state. Use the recorded style without picking a new attack.
                val a = Jal.attack(e.id, cs)
                when {
                    e.id == Inferno.MEJJAK -> { // its lava's own events draw what it throws
                        r.view.casts[e] = Inferno.seq(2868)
                        if (v is NPC) ZukFight.mend(e, v) else e.animate(Animation(Inferno.seq(2868)))
                    }
                    a != null -> {
                        r.view.casts[e] = a.anim
                        a.draw(e, v)
                        if (a.impact >= 0) later(r, Jal.JAD_READS) { v.graphics(Graphics(a.impact)) }
                        if (v is NPC && e.id in HEALERS) v.graphics(Graphics(Inferno.HEAL, 96))
                    }
                }
            } else {
                // an NPC's own handler (a general's slam) where it has one, else its style's
                val own = e.getSwingHandler(true)
                if (own.javaClass.`package`?.name == "core.game.node.entity.combat") cs.swingHandler.visualize(e, v, state) else own.visualize(e, v, state)
            }
        } catch (t: Exception) {
            e.animate(e.properties.attackAnimation) // a handler that wants a real swing's state: the plain attack
        }
        // a heal, a lava cast and a blast the glyph takes land no hit of their own
        if (r.task == "zuk" && (v is NPC && e is NPC && (v.id == Inferno.GLYPH && e.id == Inferno.ZUK || e.id in HEALERS) || e.id == Inferno.MEJJAK)) return
        val due = if (r.task == "zuk" && e is NPC) Jal.attack(e.id, cs)?.let { r.view.frame + it.lands(Inferno.gap(e, v)) } ?: 0 else 0
        val out = r.pending.getOrPut(at) { ArrayDeque() }
        out.add(out.indexOfFirst { it.due > due }.takeIf { due > 0 && it >= 0 } ?: out.size, Swing(e, cs, spell, due))
    }

    /** [draw] [ticks] frames after the one being applied. */
    private fun later(r: Run, ticks: Int, draw: () -> Unit) { r.later.getOrPut(r.view.frame + ticks) { ArrayList() }.add(draw) }

    /** A hit on [to]: its hitsplat (a miss, a hit or poison), and the impact its swing's handler draws (a splash). */
    private fun hit(r: Run, to: Int, dmg: Int, kind: Int) {
        val v = r.actors.getOrNull(to) ?: return
        val type = when { kind == 2 -> ImpactHandler.HitsplatType.POISON; dmg <= 0 -> ImpactHandler.HitsplatType.MISS; else -> ImpactHandler.HitsplatType.NORMAL }
        val sw = if (kind == 2) null else r.pending[to]?.let { out ->
            out.removeAll { it.due in 1 until r.view.frame - 1 } // one whose monster died before it landed
            out.removeFirstOrNull()
        }
        v.impactHandler.impactQueue.add(ImpactHandler.Impact(sw?.by, maxOf(dmg, 0), sw?.style, type))
        sw ?: return
        val hurt = if (dmg <= 0) -1 else when { // a fireball's burst on whom it hurts
            r.task == "zuk" && sw.by is NPC -> Jal.attack(sw.by.id, sw.style)?.hurt ?: -1
            r.task == "jad" && sw.by is NPC && sw.by.id == 2745 && sw.style != CombatStyle.MELEE -> 157
            else -> -1
        }
        if (hurt >= 0) v.graphics(Graphics(hurt, if (r.task == "zuk") 96 else 0))
        val state = state(sw.by, v, sw.style, sw.spell, if (kind < 0) -1 else dmg)
        try {
            if (sw.spell != null) sw.spell.visualizeImpact(sw.by, v, state) else sw.style.swingHandler.visualizeImpact(sw.by, v, state)
        } catch (_: Exception) {}
    }

    private fun state(e: Entity, v: Entity, style: CombatStyle, spell: CombatSpell?, hit: Int): BattleState {
        val inner = BattleState(e, v).also { it.style = style; it.spell = spell; it.estimatedHit = hit }
        return BattleState(e, v).also { it.style = style; it.spell = spell; it.estimatedHit = hit; it.targets = arrayOf(inner) }
    }

    /** What [p] wears as the record has it (an id a slot, -1 none). */
    private fun wear(p: Player, ids: List<Int>) {
        var changed = false
        for ((slot, id) in ids.withIndex()) {
            if ((p.equipment[slot]?.id ?: -1) == id) continue
            p.equipment.replace(if (id < 0) null else Item(id, if (slot == 13) 100 else 1), slot)
            changed = true
        }
        if (changed) p.appearance.sync()
    }

    /** [p]'s overhead as the prayers the record has on draw it (PrayerType's ICON_CACHE; AncientCurses.updateHeadIcon). */
    private fun pray(p: Player, ids: List<Int>): List<String> {
        val on = ids.mapNotNull { PrayerType.values().getOrNull(it) }.toSet()
        val summoning = PrayerType.PROTECT_FROM_SUMMONING in on
        val icon = when {
            PrayerType.PROTECT_FROM_MELEE in on -> if (summoning) 8 else 0
            PrayerType.PROTECT_FROM_MISSILES in on -> if (summoning) 9 else 1
            PrayerType.PROTECT_FROM_MAGIC in on -> if (summoning) 10 else 2
            summoning -> 7
            PrayerType.RETRIBUTION in on -> 3
            PrayerType.SMITE in on -> 4
            PrayerType.REDEMPTION in on -> 5
            PrayerType.DEFLECT_MELEE in on -> 12
            PrayerType.DEFLECT_MISSILES in on -> 14
            PrayerType.DEFLECT_MAGIC in on -> 13
            else -> -1
        }
        if (p.appearance.headIcon != icon) { p.appearance.headIcon = icon; p.appearance.sync() }
        return on.map { Views.title(it.name) }
    }

    /** A Castle Wars frame's score and standards (the kernel's: Saradomin's first; a standard on its stand 0, carried 1
     *  by its carrier, dropped 2 on a tile), its barricades (each `[id, team, x, y, z, burning, dying]`: one gone from the
     *  list knocked down) and its tunnel mouths' rocks (0 whole, 1 loosened, 2 cleared). */
    private fun castle(r: Run, s: Map<*, *>) {
        val teams = content.minigame.castlewars.CastleWarsTeam.values().map { it.teamName }
        r.score = teams.zip(ints(s["score"])).toMap()
        r.standards = teams.zip((s["flags"] as List<*>).map(::ints)).associate { (t, g) ->
            t to when (g[0]) {
                1 -> (r.actors.getOrNull(g[1]) as? Player)?.let { mapOf<String, Any>("state" to "carried", "by" to Live.key(it)) } ?: mapOf("state" to "stand")
                2 -> mapOf<String, Any>("state" to "dropped", "x" to g[2], "y" to g[3], "z" to g[4])
                else -> mapOf<String, Any>("state" to "stand")
            }
        }
        (s["bars"] as? List<*>)?.map(::ints)?.let { now ->
            for (id in r.bars.keys - now.map { it[0] }.toSet()) r.bars.remove(id)?.let { r.made.remove(it); it.clear() }
            for (b in now) {
                val npc = r.bars.getOrPut(b[0]) {
                    CastleWarsBarricade.spawn(CastleWarsTeam.values()[b[1]], Location.create(b[2] + r.dx, b[3] + r.dy, b[4] + r.dz)).also { r.made.add(it) }
                }
                if (b[5] == 1 && npc.id != CastleWars.burningBarricade) npc.transform(CastleWars.burningBarricade)
                if (b[6] == 1 && r.dying.add(b[0])) npc.animate(npc.properties.deathAnimation)
            }
        }
        (s["doors"] as? Number)?.let { r.doors = it.toInt() }
        (s["mouths"] as? List<*>)?.let { r.mouths = ints(it) }
    }

    /** The run's end: the NPCs made for it gone. Game thread. */
    private fun end(r: Run) {
        for (n in r.made) n.clear()
        runs.remove(r.seats[0], r)
    }

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(30, TimeUnit.SECONDS)

    private fun <T> held(body: () -> T): T = if (Lockstep.on) Lockstep.exclusive(body) else body()

    private fun status(r: Run, done: Boolean): Map<String, Any?> = linkedMapOf("at" to r.next, "frames" to r.frames.size, "done" to done,
        "hp" to r.actors.map { it?.skills?.lifepoints }, "deaths" to r.deaths.toList(), "score" to r.score)

    val tools: List<Tool> = listOf(
        Tool("env_playback", "Fixture worlds only (the dev world): plays a graded fight's record (rs_rl.tape: the kernel's own fight, the one the Bench graded) " +
            "on env_reset's characters, its NPCs the fight's own (or the world's, or made for it): each tick they walk to the record's tiles, swing as the engine " +
            "draws each swing (animations, graphics, projectiles, a spell's own), take its hits as hitsplats and have its hitpoints, wear, eat and pray as it says; " +
            "no roll is made. `record` (the record, or its JSON) with `players` (env_reset's characters, in its order) loads it and puts each at its first tile; " +
            "`ticks` (with the same `players`) plays that many more of its frames, a tick each (with `from`, the `at` it was asked at: a call sent again once its frames " +
            "are played plays none); the last frame's state, including scores, stays until `end` " +
            "(true), which takes away the NPCs made for it. Returns at (the next frame), frames, done, hp and deaths (each actor's, the world's), and " +
            "score (by team or player); league_bench records it as a Bench run's replay.",
            mapOf("record" to mapOf("type" to "object"), "players" to mapOf("type" to "array", "items" to mapOf("type" to "string")), "ticks" to mapOf("type" to "integer"),
                "from" to mapOf("type" to "integer"), "end" to mapOf("type" to "boolean")),
            emptyList()) { args ->
            platform.agent.Fixtures.check()
            args["record"]?.let { raw ->
                val rec = (if (raw is String) JSONValue.parse(raw) else raw) as? Map<*, *> ?: throw ToolError("record: rs_rl.tape's record")
                val seats = (args["players"] as? List<*>)?.map { it.toString() }?.takeIf { it.isNotEmpty() } ?: throw ToolError("players: env_reset's characters")
                return@Tool held {
                    val r = game { runs[Live.key(seats[0])]?.let(::end); load(rec, seats).also { runs[it.seats[0]] = it } }
                    // On a paused world the next call applies frame 1. Capture frame 0 before it can be overwritten.
                    if (Lockstep.on) Lockstep.step(1)
                    game { if (Lockstep.on) hold(r); status(r, r.next >= r.frames.size) }
                }
            }
            // the run of these players (another Bench run on the world plays its own); without players, the one loaded
            val r = (args["players"] as? List<*>)?.firstOrNull()?.let { runs[Live.key(it.toString())] } ?: runs.values.singleOrNull().takeIf { args["players"] == null }
            if (args["end"] == true) return@Tool r?.let { game { status(it, true).also { _ -> end(it) } } } ?: linkedMapOf("done" to true) // ended already: nothing to take away
            if (r == null) throw ToolError("no record loaded for these players: record and players first")
            val n = (args["ticks"] as? Number)?.toInt() ?: throw ToolError("ticks: frames to play, or end")
            val from = (args["from"] as? Number)?.toInt()
            // one call at a time, and a call sent again (a dropped connection's retry) after its frames are played plays none
            synchronized(r) { held {
                if (from != null && from != r.next) return@held game { status(r, r.next >= r.frames.size) }
                val k = minOf(n, r.frames.size - r.next)
                // a real-time world runs each call in its next tick: a frame a tick, the last tick's regen undone first
                if (Lockstep.on) {
                    repeat(k) { game { if (r.next < r.frames.size) apply(r, r.next++) }; Lockstep.step(1); game { hold(r) } }
                    return@held game { status(r, r.next >= r.frames.size) }
                }
                // the status read with the last frame, so a call's end costs no tick of its own
                var out: Map<String, Any?>? = null
                repeat(k) { out = game { hold(r); if (r.next < r.frames.size) apply(r, r.next++); status(r, r.next >= r.frames.size) } }
                out ?: game { status(r, r.next >= r.frames.size) }
            } }
        },
    )
}
