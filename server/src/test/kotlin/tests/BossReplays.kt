package tests

import content.boss.BossHitListener
import content.boss.BossHits
import content.boss.Mark
import content.boss.kalphiteking.KalphiteKing
import content.minigame.riseofthesix.RiseOfTheSix
import core.game.node.entity.Entity
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionChunk
import core.game.world.repository.Repository
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.UpdateFlag
import core.game.world.update.flag.chunk.GraphicUpdateFlag
import core.game.world.update.flag.chunk.ObjectUpdateFlag
import core.game.world.update.flag.chunk.ProjectileUpdateFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ChatMessage
import core.game.world.update.flag.context.ForceMoveCtx
import core.game.world.update.flag.context.Graphics
import core.game.world.update.flag.context.HitMark
import org.json.simple.JSONValue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import platform.live.Feed
import java.io.File

/**
 * The boss fights of [BossFightsTest] (its playing team, as scripted there) recorded tick by tick for the 3D viewer's
 * replay: every player's and NPC's tile, facing and hitpoints, what the update masks showed of each (animation, spot
 * animation, hits, facing, forced chat and movement), the projectiles, graphics on tiles and scenery the chunks sent, the
 * hits the bosses rolled outside the combat pulse, food, potions, prayers, deaths, spawns and despawns, and the boss's
 * own state (stance, phase, marks on the floor) when it changed. Tiles are the map's own (the instance's offset taken
 * off). A tool, not a check: it runs only with `-Dbossreplays.out=<dir>` (`-Dbossreplays.kk=1`, `-Dbossreplays.six=1,58`
 * pick the seeds), and writes `<dir>/<kk|six>-<seed>.json`.
 */
@EnabledIfSystemProperty(named = "bossreplays.out", matches = ".+")
class BossReplays {
    private val fights = BossFightsTest()
    private val out = File(System.getProperty("bossreplays.out", "target/replays")).also { it.mkdirs() }

    private fun seeds(key: String, default: String) = System.getProperty(key, default).split(',').filter { it.isNotBlank() }.map { it.trim().toLong() }

    /** Plays [BossFightsTest]'s fight [name] with its playing team at [seed], recorded; whether the team won. */
    private fun record(boss: String, seed: Long): Boolean {
        val rec = Rec(boss, "${if (boss == "kk") "kk" else "six"}-p$seed-")
        val chunks = RegionChunk.dirtyListener
        val field = RegionChunk::class.java.getDeclaredField("updateFlags").apply { isAccessible = true }
        RegionChunk.dirtyListener = core.game.world.update.ChunkDirtyListener { c ->
            chunks.onFlagged(c)
            @Suppress("UNCHECKED_CAST") (field.get(c) as List<UpdateFlag<*>>).lastOrNull()?.let { rec.chunk(it) }
        }
        val strikes = BossHitListener { npc, p, style, damage, delay, max -> rec.strike(npc, p, style?.name, damage, delay, max) }
        BossHits.listeners.add(strikes)
        Feed.tap = { rec.tick() }
        val result = try {
            (if (boss == "kk") fights.kalphiteKing(seed, true) else fights.riseOfTheSix(seed, true)).toString()
        } finally {
            Feed.tap = null
            BossHits.listeners.remove(strikes)
            RegionChunk.dirtyListener = chunks
        }
        val won = result.startsWith("won")
        val json = linkedMapOf<String, Any?>("boss" to boss, "seed" to seed, "won" to won, "result" to result,
            "ents" to rec.ents, "ticks" to rec.rows)
        File(out, "$boss-$seed.json").writeText(JSONValue.toJSONString(json))
        println("bossreplays $boss seed $seed: $result (${rec.rows.size} ticks)")
        return won
    }

    @Test fun record() {
        for (s in seeds("bossreplays.kk", "1")) record("kk", s)
        val six = seeds("bossreplays.six", "1,58")
        val lost = six.map { record("six", it) }.any { !it }
        // no losing fight among the seeds asked for: the first that loses past them
        if (!lost && System.getProperty("bossreplays.findloss") != null) {
            var s = six.max() + 1
            while (s < six.max() + 40 && record("six", s)) { File(out, "six-$s.json").delete(); s++ }
        }
    }

    /** One fight's recording. */
    private class Rec(val boss: String, val prefix: String) {
        val ents = LinkedHashMap<String, Map<String, Any?>>()
        val rows = ArrayList<Map<String, Any?>>()
        private val pending = ArrayList<List<Any?>>()
        private var t0 = -1
        private var off: Location? = null
        private var regions: Set<Int> = emptySet()
        private var lastNpcs = emptyMap<String, Int>()
        private val gone = HashSet<String>()
        private var lastState: String? = null
        private val sharks = HashMap<String, Int>()
        private val prayer = HashMap<String, Double>()
        private val prayers = HashMap<String, String>()
        private val dead = HashSet<String>()

        private fun team(): List<Player> = Repository.players.filterNotNull().filter { it.name.startsWith(prefix, true) }
            .sortedBy { it.name }

        private fun ref(e: Entity?): String? = when (e) {
            null -> null
            is Player -> if (e.name.startsWith(prefix, true)) "p" + e.name.substringAfterLast('-') else null
            is NPC -> "n${e.index}"
            else -> null
        }

        private fun inFight(l: Location) = l.regionId in regions
        private fun x(l: Location) = l.x - off!!.x
        private fun y(l: Location) = l.y - off!!.y
        private val now get() = GameWorld.ticks - t0

        /** The fight's lair or arena, from a player still in it: its regions and offset. */
        private fun find(): Boolean {
            if (off != null) return true
            for (p in team()) {
                KalphiteKing.lair(p)?.let { l -> off = l.local(0, 0); regions = l.regionIds }
                RiseOfTheSix.fight(p)?.let { f -> off = f.base.transform(-1920, -2304, 0); regions = f.regionIds }
                if (off != null) { t0 = GameWorld.ticks; return true }
            }
            return false
        }

        fun chunk(f: UpdateFlag<*>) {
            if (off == null) return
            when (f) {
                is ProjectileUpdateFlag -> {
                    val p = f.context as Projectile
                    val from = p.sourceLocation ?: p.source?.location ?: return
                    if (!inFight(from)) return
                    val to = p.endLocation ?: p.victim?.location
                    pending += listOf("p", ref(p.source), x(from), y(from), ref(p.victim), to?.let { x(it) }, to?.let { y(it) }, p.projectileId,
                        p.startHeight, p.endHeight, p.startDelay, p.speed, p.angle, p.distance)
                }
                is GraphicUpdateFlag -> {
                    val g = f.context as Graphics
                    val l = GraphicUpdateFlag::class.java.getDeclaredField("location").apply { isAccessible = true }.get(f) as Location
                    if (inFight(l)) pending += listOf("sg", x(l), y(l), l.z, g.id, g.height, g.delay)
                }
                is ObjectUpdateFlag -> {
                    val s = ObjectUpdateFlag::class.java.getDeclaredField("object").apply { isAccessible = true }.get(f) as Scenery
                    val remove = ObjectUpdateFlag::class.java.getDeclaredField("remove").apply { isAccessible = true }.getBoolean(f)
                    if (inFight(s.location)) pending += listOf("o", s.id, x(s.location), y(s.location), s.location.z, s.type, s.rotation, if (remove) 1 else 0)
                }
                else -> {}
            }
        }

        fun strike(npc: NPC, p: Player, style: String?, damage: Int, delay: Int, max: Int) {
            if (off != null) pending += listOf("s", ref(npc), ref(p), style, damage, delay, max)
        }

        /** The masks of [e] this tick, as events. */
        private fun shown(e: Entity, r: String, v: MutableList<List<Any?>>) {
            for ((flag, ctx) in e.updateMasks.academyFlags()) when (flag) {
                EntityFlag.Animate -> (ctx as? Animation)?.let { v += listOf("a", r, it.id, it.delay) }
                EntityFlag.SpotAnim -> (ctx as? Graphics)?.let { v += listOf("g", r, it.id, it.height, it.delay) }
                EntityFlag.PrimaryHit, EntityFlag.SecondaryHit -> (ctx as? HitMark)?.let { v += listOf("h", r, it.damage, it.type) }
                EntityFlag.FaceEntity -> v += listOf("f", r, ref(ctx as? Entity))
                EntityFlag.FaceLocation -> (ctx as? Location)?.let { v += listOf("fl", r, x(it), y(it)) }
                EntityFlag.ForceChat -> (ctx as? String)?.let { v += listOf("c", r, it) }
                EntityFlag.Chat -> (ctx as? ChatMessage)?.let { v += listOf("c", r, it.text) }
                EntityFlag.ForceMove -> (ctx as? ForceMoveCtx)?.let { v += listOf("fm", r, x(it.start), y(it.start), x(it.dest), y(it.dest), it.startArrive, it.destArrive) }
                else -> {}
            }
        }

        private fun row(e: Entity, r: String): List<Any?> {
            val d = e.direction
            return listOf(r, x(e.location), y(e.location), e.location.z, e.skills.lifepoints, if (d == null) 4 else (d.stepX + 1) * 3 + d.stepY + 1)
        }

        fun tick() {
            if (!find()) return
            val v = ArrayList<List<Any?>>(pending); pending.clear()
            val e = ArrayList<List<Any?>>()
            for (p in team()) {
                val r = ref(p)!!
                if (r !in ents) ents[r] = linkedMapOf("kind" to "player", "name" to p.name, "size" to 1, "max" to p.skills.maximumLifepoints,
                    "look" to Feed.look(p), "worn" to p.equipment.toArray().filterNotNull().map { it.id })
                if (!p.isActive || !inFight(p.location)) { if (dead.add(r)) v += listOf("out", r); continue }
                e += row(p, r)
                shown(p, r, v)
                val s = p.inventory.getAmount(385)
                if (s < (sharks[r] ?: s)) v += listOf("e", r, 385)
                sharks[r] = s
                val pp = p.skills.prayerPoints
                if (pp >= (prayer[r] ?: pp) + 20) v += listOf("pp", r)
                prayer[r] = pp
                val on = p.prayer.active.map { it.name }.sorted().joinToString(",")
                if (on != prayers[r]) { v += listOf("pr", r, on); prayers[r] = on }
                if (p.skills.lifepoints <= 0 && dead.add(r)) v += listOf("d", r)
            }
            val npcs = Repository.renderableNpcs.filter { it.isActive && inFight(it.location) }.associateBy { ref(it)!! }
            for ((r, n) in npcs) {
                if (r !in lastNpcs) {
                    ents[r] = linkedMapOf("kind" to "npc", "id" to n.id, "name" to n.name, "size" to n.size(), "max" to n.skills.maximumLifepoints)
                    v += listOf("sp", r, n.id, x(n.location), y(n.location))
                } else if (lastNpcs[r] != n.id) v += listOf("tf", r, n.id) // a transform (the King's stances)
                e += row(n, r)
                shown(n, r, v)
            }
            for (r in lastNpcs.keys - npcs.keys) v += listOf("ds", r)
            lastNpcs = npcs.mapValues { it.value.id }
            val st = state()
            val js = JSONValue.toJSONString(st)
            val out = linkedMapOf<String, Any?>("t" to now, "e" to e)
            if (v.isNotEmpty()) out["v"] = v
            if (js != lastState) { out["s"] = st; lastState = js }
            rows += out
        }

        private fun marks(ms: List<Mark>) = ms.map { listOf(x(it.tile), y(it.tile), it.radius, it.lands - t0, it.max) }

        private fun state(): Map<String, Any?> {
            val p = team().firstOrNull { KalphiteKing.lair(it) != null || RiseOfTheSix.fight(it) != null } ?: return emptyMap()
            KalphiteKing.lair(p)?.let { l ->
                return linkedMapOf("stance" to l.stance, "step" to l.step, "burrowed" to l.burrowed, "goo" to ref(l.goo), "aura" to l.aura,
                    "waves" to l.waves, "revived" to l.revived, "over" to l.over, "marks" to marks(l.marks()),
                    "marauders" to l.marauders.mapNotNull { ref(it) })
            }
            RiseOfTheSix.fight(p)?.let { f ->
                val tick = GameWorld.ticks
                return linkedMapOf("west" to f.west, "alive" to f.alive.keys.toList(), "dead" to f.dead.toList(), "kills" to f.kills,
                    "realm" to f.inRealm(), "flight" to (tick < f.flightEnds), "soak" to (f.soakEnds != 0), "pinned" to ref(f.pinned),
                    "bound" to ref(f.bound), "bindTile" to f.bindTile?.let { listOf(x(it), y(it)) }, "speared" to ref(f.speared),
                    "followed" to ref(f.followed), "chest" to (f.chest != null), "over" to f.over, "marks" to marks(f.marks()))
            }
            return emptyMap()
        }
    }
}
