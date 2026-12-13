package platform.rl

import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.world.GameWorld
import core.game.world.map.Location
import org.json.simple.JSONValue
import org.rs09.consts.Items
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.GZIPOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What a person does in a duel against a champion reaches RL training. A person who fights a
 * champion in its kit (Seat) has their own side recorded every tick in the macro space (DuelMacro, duel_macro's
 * contract), whatever space the champion plays in: the observation the policy would see from the person's seat, its
 * masks, and the macro heads the person's clicks that tick amount to. A match's trace (rs_rl.arena) holds the person
 * only as the champion sees them; this is their own side, for behaviour cloning (rs_rl.clone).
 *
 * The sample is taken at each tick's end ([tick], from MajorUpdateWorker), where a lockstep step's observation is read:
 * row t is the state after tick t-1, and its heads are what the person's clicks did in tick t, read from what changed
 * by the next sample (a person's clicks arrive as packets, applied in the tick's first phase). The mapping, head by head:
 *  - food 1, karambwan 1: a shark (the build's food), a karambwan (its combo food) went;
 *  - potion k: a dose of the potion head's kind k went (the first such kind in the head's order);
 *  - prayer: the overhead on after the tick (magic 1, missiles 2, melee 3, Smite 4; 0 none), as the macro always chooses one;
 *  - attack: the style of a weapon wielded this tick (a switch is the choice to attack in its style: staff/wand magic 1,
 *    bow ranged 2, anything else melee 3); else of a swing that went out at the champion this tick; else of the weapon
 *    worn when an attack on the champion began; else of an offensive prayer put on (Mystic Might 1, Eagle Eye 2, the
 *    build's melee boosts 3); else 0. A click sequence spread over ticks (a switch, then the attack a tick later) is
 *    each tick's own row: the switch's tick reads attack k, the swing's tick k again; a tick where nothing visible
 *    happened reads 0, which the macro's attack k would also have left as it was (already fighting in that set);
 *  - melee (with attack 3): the special of the weapon in hand (godsword 2, claws 3, maul 4, dragon dagger 5) unless it
 *    is the build's own melee weapon, else 1; mage (with attack 1): blood barrage 2 when a soul rune went (ice barrage takes none), else 1;
 *  - move: a walk click this tick (the walk packet, [walked]; not the engine's own path toward a target), by where it
 *    leads relative to the champion's tile before the tick: under it 2, next to it (not diagonal) 1, diagonal to it 4,
 *    else a farcast 3 at that distance (farcast = min(distance, 7) - 1).
 * Equips of single items that are no weapon, prayers off, and anything else the macro space cannot say are not in it.
 *
 * Each duel is one gzip JSONL file, data/logs/people/<person>/<started ms>-<champion>.jsonl.gz, written whole at the
 * duel's end (never appended, so never read while it grows): a header line (person, champion, its checkpoint, the
 * task and build, the space's entry and head sizes), one line a tick ({t, obs: {entry: floats}, mask: {head: 0/1},
 * act: heads, seen: what was read}), and an end line (result: win, loss, draw, ended). A duel past [MAX_ROWS] ticks
 * is cut there; only the newest [keep] files are kept. research/rl/people.sh collects them into a run's folder.
 */
object People {
    const val MAX_ROWS = 6000
    /** How many duels' files are kept under [dir], the newest by their name's start. */
    internal var keep = 2000
    internal var dir = File("data/logs/people")
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "people-rows").apply { isDaemon = true } }

    /** What the heads are read from: the person's state at a sample. */
    private class Snap(val food: Int, val combo: Int, val doses: List<Int>, val soul: Int, val weapon: Int, val overhead: Int,
                       val boosts: Set<PrayerType>, val spec: Boolean, val attacking: Boolean, val swings: Int,
                       val opp: Location, val hp: Int, val oppHp: Int)

    private class Recording(val p: Player, val o: Player, val side: Duel.Side, val e: Episodes.Episode, val header: Map<String, Any?>, val started: Long) {
        val rows = ArrayList<String>()
        var obs: String? = null; var mask: String? = null; var tick = 0; var last: Snap? = null
        /** Where the person's last walk click since the last sample leads. */
        var walk: Location? = null
        var result = "ended"
    }

    private val live = ArrayList<Recording>() // the game thread's

    /** Whether [p]'s side is being recorded now. */
    fun recording(p: Player): Boolean = live.any { it.p === p }

    /** A walk click of [p] to [to] (PacketProcessor's walk, on the game thread): the move head of the tick's row. */
    @JvmStatic fun walked(p: Player, to: Location) {
        if (live.isEmpty()) return
        live.firstOrNull { it.p === p }?.walk = to
    }

    /** Starts recording [p]'s side of its duel with [o], fought in [b] under [task] (on the game thread, once the
     *  duel has begun: [p]'s partner is [o]). [meta] goes into the header (the champion's checkpoint, its ladder). */
    fun start(p: Player, o: Player, b: Duel.Build, task: Episodes.Task, meta: Map<String, Any?> = emptyMap()) {
        if (recording(p)) return
        // a Bench bot's side is a model's code, never a person's play: it is not learned from (platform.live.Ladder.benchPlays)
        if (platform.live.Ladder.benchPlays(p.username) || platform.live.Ladder.benchPlays(o.username)) return
        val side = Duel.begin(p, o, b)
        val e = Episodes.Episode(p.username.lowercase().replace(' ', '_'), task, 0L, 0.99, null)
        val now = System.currentTimeMillis()
        val obs = Duel.OBS + DuelMacro.FIGHT + DuelMacro.KIT + DuelMacro.VENGE + DuelMacro.CLICKS + DuelMacro.GEAR // the rows' entries (DuelMacro.observe)
        val header = linkedMapOf<String, Any?>("kind" to "person_duel", "version" to 1, "space" to "duel_macro",
            "person" to e.player, "opponent" to o.username.lowercase().replace(' ', '_'), "task" to task.name, "build" to b.name,
            "started" to now, "tick" to GameWorld.ticks,
            "obs" to obs.map { listOf(it.name, it.n) }, "heads" to DuelMacro.HEADS.map { (k, n) -> listOf(k, n) }) + meta
        val r = Recording(p, o, side, e, header, now)
        live.add(r)
        if (!sample(r)) live.remove(r) // the first row's observation: where the duel starts
    }

    /** At each tick's end (MajorUpdateWorker): every recording's row for the tick before, and its sample for the next. */
    @JvmStatic fun tick() {
        if (live.isEmpty()) return
        val it = live.iterator()
        while (it.hasNext()) {
            val r = it.next()
            try { if (!sample(r)) { it.remove(); finish(r) } }
            catch (t: Throwable) { it.remove(); core.api.log(this::class.java, core.tools.Log.WARN, "people: ${r.e.player}: $t") }
        }
    }

    /** One sample of [r]: false when its duel is over. */
    private fun sample(r: Recording): Boolean {
        val p = r.p; val o = r.o; val b = r.side.build
        val fighting = p.isActive && Duel.partner(p) === o
        // the last tick's heads are read while the person still fights in the kit: on the live world the champion's
        // step can end the duel (Duel.release) within the tick of the death, before this sample
        val now = if (fighting || (p.isActive && Seat.seated(p))) snap(p, o, b) else null
        val prev = r.last
        if (now != null && prev != null && r.obs != null) {
            val (act, seen) = heads(p, b, prev, now, r.walk)
            r.rows.add("{\"t\":${r.tick},\"obs\":${r.obs},\"mask\":${r.mask},\"act\":[${act.joinToString(",")}],\"seen\":${JSONValue.toJSONString(seen)}}")
        }
        r.walk = null
        val dp = Duel.dead(p) || (p.isActive && p.skills.lifepoints <= 0); val dop = Duel.dead(o) || o.skills.lifepoints <= 0
        if (dp || dop) { r.result = if (dp && dop) "draw" else if (dp) "loss" else "win"; return false }
        if (!fighting || now == null) return false
        if (r.rows.size >= MAX_ROWS) return false
        // the step's bookkeeping, as a duel side's settle does it (Env.settleDuel): damage since the last sample, what the opponent showed
        val s = r.side
        // damage as the agent layer's events count it (Agent.watch): the opponent's hitpoints lost while this side was
        // attacking it, and its own lost
        s.dealt = if (prev == null || !prev.attacking) 0 else max(0, prev.oppHp - now.oppHp); s.taken = if (prev == null) 0 else max(0, prev.hp - now.hp)
        s.dealtTotal += s.dealt; s.takenTotal += s.taken
        Duel.watch(p, s)
        if (prev != null) { r.e.steps++; r.e.ticks++ } // the first observation is the duel's start, as an env reset's (0 ticks in)
        r.obs = json(DuelMacro.observe(p, s, r.e, if (prev == null) 0 else 1)); r.mask = json(DuelMacro.masks(p, s))
        r.tick = GameWorld.ticks; r.last = now
        return true
    }

    private fun snap(p: Player, o: Player, b: Duel.Build): Snap = Snap(Duel.count(p, b.food), Duel.count(p, b.combo),
        b.potions.map { Duel.doses(p, it.first) }, p.inventory.getAmount(Items.SOUL_RUNE_566), p.equipment[3]?.id ?: 0,
        OVERHEADS.indexOfFirst { p.prayer.get(it) } + 1, (b.boosts + b.styleBoosts).filter { p.prayer.get(it) }.toSet(),
        p.settings.isSpecialToggled, p.properties.combatPulse.let { it.isAttacking && it.getVictim() === o }, Duel.log(p).size,
        o.location, p.skills.lifepoints, o.skills.lifepoints)

    /** The overhead's options 1-4 (DuelMacro's prayer head). */
    private val OVERHEADS = listOf(PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MELEE, PrayerType.SMITE)
    /** The potion head's options 1-6 as build potion kinds (DuelMacro's order). */
    private val POTIONS = listOf(4, 5, 0, 1, 3, 2)

    /** A weapon's style as the attack head names it: magic 1 (staff, wand), ranged 2 (bow, dart, knife, javelin, thrownaxe), melee 3. */
    private fun style(id: Int): Int {
        val n = Duel.def(id).name.lowercase()
        return when { listOf("bow", "dart", "knife", "javelin", "thrownaxe").any { it in n } -> 2; "staff" in n || "wand" in n -> 1; else -> 3 }
    }

    /** The macro heads the change from [a] to [z] amounts to (the mapping in the class's doc), and what was read. */
    private fun heads(p: Player, b: Duel.Build, a: Snap, z: Snap, walk: Location?): Pair<IntArray, String> {
        val h = DuelMacro.HEADS.keys.toList()
        val act = IntArray(h.size)
        fun set(head: String, v: Int) { act[h.indexOf(head)] = v }
        val seen = ArrayList<String>()
        if (z.food < a.food) { set("food", 1); seen.add("ate") }
        if (z.combo < a.combo) { set("karambwan", 1); seen.add("karambwan") }
        POTIONS.withIndex().firstOrNull { (_, k) -> k < z.doses.size && z.doses[k] < a.doses[k] }?.let { (i, _) -> set("potion", i + 1); seen.add("drank ${i + 1}") }
        set("prayer", z.overhead)
        val swings = Duel.log(p).drop(a.swings)
        val attack = when {
            z.weapon != a.weapon && z.weapon > 0 -> style(z.weapon).also { seen.add("wielded ${z.weapon}") }
            swings.isNotEmpty() -> listOf(3, 2, 1)[swings.last().style.coerceIn(0, 2)].also { seen.add("swung ${swings.last().style}") }
            z.attacking && !a.attacking && z.weapon > 0 -> style(z.weapon).also { seen.add("attacked") }
            z.attacking && !a.attacking -> 3.also { seen.add("attacked") }
            else -> (z.boosts - a.boosts).let { on -> when {
                PrayerType.MYSTIC_MIGHT in on -> 1; PrayerType.EAGLE_EYE in on -> 2; on.any { it in b.boosts } -> 3
                a.spec && !z.spec -> 3 // the bar put off: an ordinary melee attack
                else -> 0 } }.also { if (it > 0) seen.add("prayer or bar for $it") }
        }
        set("attack", attack)
        // a special's weapon in hand is the special (the macro's melee 1 is the build's own melee weapon; a wield puts
        // the bar off, and a person turns it on after, often a tick later)
        val plain = DuelMacro.loadout(b, 3)?.firstOrNull { Duel.slot(it) == 3 }
        if (attack == 3) set("melee", DuelMacro.SPECS.indexOf(z.weapon).takeIf { it >= 0 && z.weapon != plain }?.plus(2) ?: 1)
        if (attack == 1) set("mage", if (z.soul < a.soul) 2 else 1)
        walk?.let { to ->
            val dx = to.x - a.opp.x; val dy = to.y - a.opp.y; val d = max(abs(dx), abs(dy))
            val move = when { d == 0 -> 2; abs(dx) + abs(dy) == 1 -> 1; d == 1 -> 4; else -> 3 }
            set("move", move)
            if (move == 3) set("farcast", min(d, 7) - 1)
            seen.add("walked ${to.x},${to.y}")
        }
        return act to seen.joinToString(", ")
    }

    /** Floats as the policy reads them (float32, shortest form), 0/1 masks as integers. */
    private fun json(m: Map<String, List<Number>>): String = m.entries.joinToString(",", "{", "}") { (k, v) ->
        "\"$k\":" + v.joinToString(",", "[", "]") { n -> if (n is Int) n.toString() else n.toFloat().let { f -> if (f == 0f) "0" else f.toString() } }
    }

    private fun finish(r: Recording) {
        if (r.rows.isEmpty()) return
        val end = JSONValue.toJSONString(linkedMapOf("end" to true, "result" to r.result, "rows" to r.rows.size, "ticks" to r.e.ticks))
        val head = JSONValue.toJSONString(r.header)
        val f = File(File(dir, r.e.player), "${r.started}-${r.header["opponent"]}.jsonl.gz")
        val rows = r.rows
        writer.execute {
            try {
                f.parentFile.mkdirs()
                val tmp = File(f.parentFile, f.name + ".tmp")
                GZIPOutputStream(tmp.outputStream().buffered()).bufferedWriter().use { w ->
                    w.write(head); w.write("\n")
                    for (row in rows) { w.write(row); w.write("\n") }
                    w.write(end); w.write("\n")
                }
                tmp.renameTo(f)
                prune()
            } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.WARN, "people: writing ${f.name}: ${e.message}") }
        }
    }

    /** Only the newest [keep] duels' files stay (their names start with the duel's start in milliseconds). */
    private fun prune() {
        val all = (dir.listFiles() ?: return).filter { it.isDirectory }.flatMap { d -> d.listFiles { x -> x.name.endsWith(".jsonl.gz") }?.toList() ?: emptyList() }
        if (all.size <= keep) return
        for (f in all.sortedBy { it.name.substringBefore('-').toLongOrNull() ?: 0L }.take(all.size - keep)) f.delete()
    }

    /** Waits for the files of the duels finished so far to be written (for a test). */
    internal fun flush() { writer.submit {}.get() }
}
