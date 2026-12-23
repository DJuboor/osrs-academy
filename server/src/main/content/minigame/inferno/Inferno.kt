package content.minigame.inferno

import core.api.addItemOrDrop
import core.api.addScenery
import core.api.animateScenery
import core.api.getAttribute
import core.api.lock
import core.api.removeAttribute
import core.api.removeScenery
import core.api.sendMessage
import core.api.setAttribute
import core.api.teleport
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.build.LandscapeParser
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.map.zone.impl.MultiwayCombatZone
import core.game.world.update.flag.chunk.ObjectUpdateFlag
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/**
 * OSRS's Inferno (2017), ported: TzKal-Zuk's prison under Mor Ul Rek (content.area.morulrek), 69 waves of the Jal
 * ([InfernoWaves]) fought alone in the player's own copy of the arena (OSRS's map square 9043, ported in place by
 * server/tools/cache Inferno.kt), wave 69 TzKal-Zuk himself ([ZukFight]). Its ids mirror the cache tool's Inferno.kt.
 *
 * Entry is by the Inferno's mouth once a fire cape has been given to TzHaar-Ket-Keh (once). Three rocky supports
 * stand in the arena, damaged only by Jal-Nibs and collapsing (half the hitpoints of anyone beside them) when they
 * fall, or all together once wave 66 is cleared, hurting alike; while they stand they hide the player from the monsters
 * behind them ([sees]). A wave starts 9 ticks after the last is cleared. Logging out asks first, as the Fight Cave does: the
 * run pauses at the end of the wave and resumes at the next one on login (a forced logout repeats the wave). A death, or leaving by the cave exit, puts the player back at the mouth with everything
 * they had and Tokkul for the waves they cleared ([InfernoWaves.tokkul]); TzKal-Zuk's death gives the infernal cape,
 * 16,440 Tokkul and a 1/100 roll for Jal-Nib-Rek.
 *
 * Not from a source (guessed, the wiki gives none): the Tokkul for an unfinished run. Where its numbers come from, and which
 * are chosen: README.md.
 */
object Inferno {
    const val NIB = 9000
    const val MEJRAH = 9001
    const val AK = 9002
    const val AK_MEJ = 9003
    const val AK_XIL = 9004
    const val AK_KET = 9005
    const val IMKOT = 9006
    const val XIL = 9007
    const val ZEK = 9008
    const val JAD = 9009
    const val HURKOT = 9010
    const val ZUK_XIL = 9011
    const val ZUK_ZEK = 9012
    const val ZUK_JAD = 9013
    const val ZUK_HURKOT = 9014
    const val ZUK = 9015
    const val GLYPH = 9016
    const val MEJJAK = 9017
    const val SUPPORT = 9018
    const val PET_NPC = 9019
    const val KET_KEH = 9020
    const val HUR_RIN = 9021
    const val HUR_ZAL = 9022
    const val KET_YIL = 9023

    /** The rocky support's loc at 100, 75, 50 and 25% of its hitpoints. */
    const val SUPPORT_LOC = 63400
    /** TzKal-Zuk's prison: its east wall and its west, as they stand, as they fall ([seq] 7559 and 7560) and fallen, on
     *  [ZukFight.WALLS]. */
    val WALLS = listOf(63408, 63409)
    val WALLS_FALLING = listOf(63404, 63405)
    val WALLS_FALLEN = listOf(63406, 63407)
    const val EXIT = 63410
    const val GLYPH_LOC = 63411
    const val MOUTH = 63412
    const val VENT_DOOR = 63413
    const val BANK_CHEST = 63414
    const val DEPOSIT_BOX = 63415

    const val INFERNAL_CAPE = 16600
    const val PET_ITEM = 16601
    const val FIRE_CAPE = 6570
    const val TOKKUL = 6529
    const val PET_CHANCE = 100

    // spotanims (the cache tool's INFERNO_SPOTS)
    const val ZUK_BLAST = 2500
    const val ZEK_BALL = 2501
    const val XIL_SPINES = 2502
    const val AK_RANGED = 2503
    const val SPLIT_RANGED = 2504
    const val AK_MAGIC = 2505
    const val SPLIT_MAGIC = 2506
    const val MEJRAH_BALL = 2507
    // 530's own, OSRS's by the same ids: Jad's fireball (its launch, then its head, middle and tail), his rock, a fire's
    // hit, a healer's heal, and Jal-MejJak's lava in flight and as it lands (the Chaos Temple's in OSRS)
    const val FIRE_SPIT_LAUNCH = 2516
    const val FIRE_SPIT = 2517
    const val ROCK_SMASH = 2520
    const val FIRE_IMPACT = 2514
    const val HEAL = 2515
    const val LAVA = 2522
    const val LAVA_LANDS = 2521

    /** OSRS seq [osrs] as this cache has it (the cache tool's infernoSeq). */
    fun seq(osrs: Int): Int = when (osrs) {
        in 7559..7616 -> 11900 + osrs - 7559
        2863 -> 11958
        2867 -> 11959
        2868 -> 11960
        2864 -> 11967
        2866 -> 11968
        else -> error("no Inferno seq for OSRS $osrs")
    }

    const val SACRIFICED = "/save:academy:inferno:sacrificed"
    /** The wave a paused run resumes at; set while a run lasts. */
    const val SAVED_WAVE = "/save:academy:inferno:wave"
    const val KC = "/save:academy:inferno:kc"
    const val ATTR_RUN = "academy:inferno:run"

    /** The arena's template, OSRS's square 9043; [local] maps its tiles into a run's copy. */
    private val SOURCE = ZoneBorders(2240, 5312, 2304, 5376)
    const val BASE_X = 2240
    const val BASE_Y = 5312
    val START: Location = Location.create(2271, 5330, 0)
    /** Outside the mouth, in Mor Ul Rek: where a run ends. */
    val OUTSIDE: Location = Location.create(2497, 5117, 0)
    /** The arena's floor (template), inside its walls. */
    val FLOOR_X = 2257..2285
    val FLOOR_Y = 5329..5358
    /** The nine spawn tiles (south-west corners), north to south, as the OldSchoolSDK Inferno trainer has them
     *  (InfernoWaves.spawns), and the nine the Jal-Nibs come on, midway between the supports. */
    val SPOTS = listOf(2258 to 5353, 2279 to 5353, 2260 to 5347, 2280 to 5346, 2273 to 5341, 2262 to 5335, 2280 to 5333, 2258 to 5330, 2272 to 5330)
    val NIB_SPOTS = (0 until 9).map { 2265 + it % 3 to 5345 + it / 3 }
    /** The rocky supports' south-west tiles. */
    val SUPPORTS = listOf(2257 to 5349, 2274 to 5351, 2267 to 5335)
    const val SUPPORT_RADIUS = 1
    /** The last wave the supports stand in. */
    const val LAST_SUPPORTED = 66
    /** Wave 67's JalTok-Jad and wave 68's three (south-west corners), the trainer's. */
    val JAD_SPOT = 2269 to 5345
    val JAD_SPOTS = listOf(2264 to 5348, 2274 to 5348, 2269 to 5337)
    /** Where a Jal-Zek raises the fallen (south-west corners, the first free, west to east and each column north to south), and
     *  where when none is: the trainer's. */
    val RAISE_X = 2272..2278
    val RAISE_Y = 5348 downTo 5336
    val RAISE_ELSE = 2267 to 5350
    /** Ticks from a wave's clearing to the next. */
    const val WAVE_DELAY = 9

    @JvmStatic fun run(player: Player): InfernoRun? = getAttribute<InfernoRun?>(player, ATTR_RUN, null)
    @JvmStatic fun run(npc: NPC): InfernoRun? = getAttribute<InfernoRun?>(npc, ATTR_RUN, null)
    @JvmStatic fun killCount(player: Player): Int = getAttribute(player, KC, 0)
    @JvmStatic fun sacrificed(player: Player): Boolean = getAttribute(player, SACRIFICED, false)

    /** Tiles from [a]'s nearest edge to [b]'s (1 beside it, a corner too, 0 overlapping), as OSRS counts distance. */
    fun gap(a: Entity, b: Entity): Int {
        val dx = maxOf(a.location.x - (b.location.x + b.size() - 1), b.location.x - (a.location.x + a.size() - 1), 0)
        val dy = maxOf(a.location.y - (b.location.y + b.size() - 1), b.location.y - (a.location.y + a.size() - 1), 0)
        return maxOf(dx, dy)
    }

    /** Whether the footprint of [sa] tiles at [a] and that of [sb] at [b] share a tile. */
    fun overlap(a: Location, sa: Int, b: Location, sb: Int) = a.x < b.x + sb && b.x < a.x + sa && a.y < b.y + sb && b.y < a.y + sa

    /**
     * OSRS's line of sight between [p] (the player; a glyph) and the monster [m]: one ray, from [p]'s tile to the monster's
     * nearest, whichever of the two attacks. It goes a tile at a time along its longer axis, and every tile it crosses must let a
     * projectile by. None from under the monster. A support so hides whoever stands behind it, however wide the monster is.
     */
    fun sees(p: Entity, m: Entity): Boolean {
        if (gap(p, m) == 0) return false
        fun near(v: Int, lo: Int, size: Int) = v.coerceIn(lo, lo + size - 1)
        val x1 = near(m.location.x, p.location.x, p.size()); val y1 = near(m.location.y, p.location.y, p.size())
        return ray(x1, y1, near(x1, m.location.x, m.size()), near(y1, m.location.y, m.size()))
    }

    /** As [sees], from tile ([x1], [y1]) to tile ([x2], [y2]). */
    fun ray(x1: Int, y1: Int, x2: Int, y2: Int): Boolean {
        val dx = x2 - x1; val dy = y2 - y1
        val across = Math.abs(dx) > Math.abs(dy)
        val far = if (across) dx else dy; val off = if (across) dy else dx
        if (far == 0) return true
        val slope = off * 65536 / Math.abs(far)
        var side = ((if (across) y1 else x1) shl 16) + 0x8000 - (if (off < 0) 1 else 0)
        var at = if (across) x1 else y1
        fun solid(side: Int): Boolean {
            val x = if (across) at else side; val y = if (across) side else at
            return (RegionManager.getProjectileFlag(0, x, y) or RegionManager.getClippingFlag(0, x, y)) and 0x20000 != 0
        }
        while (at != (if (across) x2 else y2)) {
            at += Integer.signum(far)
            val was = side shr 16
            if (solid(was)) return false
            side += slope
            if (side shr 16 != was && solid(side shr 16)) return false
        }
        return true
    }

    /** One of the Inferno's monsters a player shoots ([sees] decides whether they can). */
    @JvmStatic fun jal(id: Int) = id in NIB..ZUK || id == MEJJAK

    /** The protection prayer [p] has up, null for none. */
    fun overhead(p: Player): CombatStyle? = when {
        p.prayer[PrayerType.PROTECT_FROM_MELEE] -> CombatStyle.MELEE
        p.prayer[PrayerType.PROTECT_FROM_MISSILES] -> CombatStyle.RANGE
        p.prayer[PrayerType.PROTECT_FROM_MAGIC] -> CombatStyle.MAGIC
        else -> null
    }

    private var zoneConfigured = false

    /** A fresh arena for [player], the run starting at [wave]. */
    @JvmStatic fun enter(player: Player, wave: Int = 1): InfernoRun {
        run(player)?.end()
        val regions = DynamicRegion.create(SOURCE)
        if (!zoneConfigured) { ZoneBuilder.configure(ArenaZone); zoneConfigured = true }
        // multicombat, as OSRS's Inferno is (wiki): its monsters all go for the player at once, and the player hits any of them
        regions.forEach { ArenaZone.registerRegion(it.id); MultiwayCombatZone.getInstance().registerRegion(it.id) }
        val r = InfernoRun(player, regions.first().baseLocation, regions.map { it.id }.toSet(), wave)
        setAttribute(player, ATTR_RUN, r)
        setAttribute(player, SAVED_WAVE, wave)
        lock(player, 3)
        teleport(player, r.local(START.x, START.y))
        r.begin()
        return r
    }

    /** A paused run's next wave, on login (LoginValidationPlugin). */
    @JvmStatic fun resume(player: Player) {
        val wave = getAttribute(player, SAVED_WAVE, -1)
        if (wave < 1) return
        enter(player, wave)
        sendMessage(player, "You return to the Inferno.")
    }

    /** The run is over for [player]: [cleared] waves' Tokkul, and out to the mouth. */
    fun finish(player: Player, cleared: Int, killedZuk: Boolean) {
        removeAttribute(player, SAVED_WAVE)
        val tokkul = InfernoWaves.tokkul(cleared + 1, killedZuk)
        if (tokkul > 0) addItemOrDrop(player, TOKKUL, tokkul)
    }

    /** TzKal-Zuk's death: the cape, the count and the pet's roll. */
    fun rewardZuk(player: Player) {
        val kc = killCount(player) + 1
        setAttribute(player, KC, kc)
        addItemOrDrop(player, INFERNAL_CAPE)
        sendMessage(player, "You were victorious! Your TzKal-Zuk kill count is: <col=ff0000>$kc</col>.")
        rollPet(player)
    }

    /** The 1 in [PET_CHANCE] for Jal-Nib-Rek: a Zuk kill's, or an infernal cape given to TzHaar-Ket-Keh. */
    fun rollPet(player: Player): Boolean {
        if (RandomFunction.random(PET_CHANCE) != 0) return false
        addItemOrDrop(player, PET_ITEM)
        sendMessage(player, "<col=ff0000>You have a funny feeling like you're being followed.</col>")
        return true
    }

    object ArenaZone : MapZone("the inferno", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS) {
        // academy: an RL fight's death ends its episode, not the run
        override fun startDeath(e: Entity, killer: Entity?): Boolean = !platform.rl.InfernoRl.intercept(e)

        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            val r = run(player) ?: return false
            r.died()
            return true
        }

        override fun canLogout(p: Player): Boolean {
            val r = run(p) ?: return true
            if (!r.logoutAsked) {
                r.logoutAsked = true
                sendMessage(p, "<col=4C0E00>Your logout request has been received. The minigame will be paused at the end of this wave.")
                sendMessage(p, "<col=4C0E00>If you try to log out before that, you will have to repeat this wave.")
                return false
            }
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val r = run(player) ?: return true
            if (logout) r.pause()
            else GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean { if (run(player) === r && !r.inArena(player)) r.end(); return true }
            })
            return true
        }
    }
}

/** One player's run through the Inferno, in their copy of the arena. */
class InfernoRun(val player: Player, val base: Location, val regionIds: Set<Int>, var wave: Int) {
    /** The wave's monsters still standing (and what they made: splits, healers, revived). */
    val monsters = ArrayList<NPC>()
    /** The wave's dead a Jal-Zek may raise. */
    val fallen = ArrayList<Int>()
    /** The Jal-Aks dying: the tick each splits and where it lies. */
    private val splits = ArrayList<Pair<Int, Location>>()
    val supports = ArrayList<Support>()

    /** The support the Jal-Nibs are at: one of those standing at random, drawn anew each wave and when it falls (OSRS wiki,
     *  Inferno: they "randomly pick any remaining pillar"). */
    private var chewed: Support? = null
    fun chewed(): Support? {
        if (chewed !in supports) chewed = if (supports.isEmpty()) null else supports[RandomFunction.RANDOM.nextInt(supports.size)]
        return chewed
    }
    var zuk: ZukFight? = null
    var waveStarted = 0
    private var nextWave = -1
    var logoutAsked = false
    var over = false
    private var pulse: Pulse? = null

    class Support(val sw: Location, var loc: Scenery, val npc: NPC, var state: Int = 0)

    fun local(x: Int, y: Int): Location = base.transform(x - Inferno.BASE_X, y - Inferno.BASE_Y, 0)
    fun inArena(e: Entity): Boolean = e.location.regionId in regionIds

    fun begin() {
        if (wave <= Inferno.LAST_SUPPORTED) for ((x, y) in Inferno.SUPPORTS) addSupport(local(x, y))
        nextWave = GameWorld.ticks + Inferno.WAVE_DELAY + 3
        val p = object : Pulse(1) {
            override fun pulse(): Boolean { platform.rl.Rolls.with(player) { tick() }; return over } // academy: an RL fight's own rolls (platform.rl.Rolls)
        }
        pulse = p
        GameWorld.Pulser.submit(p)
    }

    private fun addSupport(sw: Location) {
        val loc = addScenery(Inferno.SUPPORT_LOC, sw, 0, 10)
        val npc = NPC.create(Inferno.SUPPORT, sw)
        npc.setRespawn(false)
        npc.isWalks = false
        npc.isNeverWalks = true
        setAttribute(npc, Inferno.ATTR_RUN, this)
        npc.init()
        supports.add(Support(sw, loc, npc))
    }

    fun tick() {
        if (over) return
        if (!player.isActive) { pause(); return }
        monsters.removeAll { !it.isActive }
        updateSupports()
        val now = GameWorld.ticks
        while (splits.isNotEmpty() && splits[0].first <= now) split(splits.removeAt(0).second)
        zuk?.tick()
        if (nextWave in 0..now) { nextWave = -1; spawnWave() }
        else if (nextWave < 0 && zuk == null && splits.isEmpty() && monsters.none { alive(it) }) cleared()
    }

    fun alive(n: NPC) = n.isActive && n.skills.lifepoints > 0

    private fun spawnWave() {
        waveStarted = GameWorld.ticks
        fallen.clear()
        splits.clear()
        chewed = null
        sendMessage(player, "<col=ff0000>Wave: $wave</col>")
        if (wave == InfernoWaves.ZUK_WAVE) {
            for (s in ArrayList(supports)) collapse(s, false)
            zuk = ZukFight(this).also { it.begin() }
            return
        }
        val kinds = InfernoWaves.monsters(wave)
        val spots = Inferno.SPOTS.shuffled(RandomFunction.RANDOM)
        val nibSpots = Inferno.NIB_SPOTS.shuffled(RandomFunction.RANDOM)
        val turns = if (wave == 68) listOf(0, 1, 2).shuffled(RandomFunction.RANDOM) else listOf(0)
        var spot = 0
        var nib = 0
        for (k in kinds) {
            if (k == InfernoWaves.Kind.NIB) {
                val (x, y) = nibSpots[nib++]
                spawn(Inferno.NIB, local(x, y))
                continue
            }
            if (k == InfernoWaves.Kind.JAD) {
                val (x, y) = if (wave == 67) Inferno.JAD_SPOT else Inferno.JAD_SPOTS[spot]
                // wave 68's three attack 3 ticks apart (OSRS wiki), in any order
                spawn(Inferno.JAD, local(x, y)).properties.combatPulse.setNextAttack(1 + 3 * turns[spot++])
                continue
            }
            val (x, y) = spots[spot++ % spots.size]
            spawn(idOf(k), local(x, y))
        }
    }

    private fun idOf(k: InfernoWaves.Kind): Int = when (k) {
        InfernoWaves.Kind.NIB -> Inferno.NIB
        InfernoWaves.Kind.BAT -> Inferno.MEJRAH
        InfernoWaves.Kind.BLOB -> Inferno.AK
        InfernoWaves.Kind.MELEE -> Inferno.IMKOT
        InfernoWaves.Kind.RANGER -> Inferno.XIL
        InfernoWaves.Kind.MAGER -> Inferno.ZEK
        InfernoWaves.Kind.JAD -> Inferno.JAD
        InfernoWaves.Kind.ZUK -> Inferno.ZUK
    }

    /** A monster of this run at [at], after the player unless it is a Jal-Nib with supports left to chew. */
    fun spawn(id: Int, at: Location, target: Entity? = player): NPC {
        val n = NPC.create(id, at)
        n.setRespawn(false)
        n.isWalks = false
        n.isAggressive = id != Inferno.NIB
        setAttribute(n, Inferno.ATTR_RUN, this)
        n.init()
        n.aggressiveHandler?.isAllowTolerance = false // however long the player has been in the arena
        if (id == Inferno.AK) n.properties.attackSpeed = Jal.SCAN // from its attack to its next look, which is that long before the next
        monsters.add(n)
        if (target != null && (id != Inferno.NIB || supports.isEmpty())) n.attack(target)
        return n
    }

    /** A wave monster's death: Jal-Ak splits, and the fallen are noted for Jal-Zek. Once a death: DeathTask starts twice
     *  (NodeTask.schedule, then PulseManager.run), so its behaviour's onDeathStarted comes twice. */
    fun died(n: NPC) {
        if (!monsters.remove(n)) return
        val id = n.id
        if (id == Inferno.AK) splits.add(GameWorld.ticks + (n.properties.deathAnimation.duration.takeIf { it in 1..30 } ?: 6) to n.location) // DeathTask's length
        if (id in RAISABLE && !getAttribute(n, RAISED, false)) fallen.add(id)
    }

    /** A Jal-Ak's three, once its death has played, corner to corner over where it lay, to attack 4 ticks on. */
    private fun split(at: Location) {
        for ((k, id) in listOf(Inferno.AK_KET, Inferno.AK_XIL, Inferno.AK_MEJ).withIndex()) spawn(id, at.transform(k, k, 0)).properties.combatPulse.setNextAttack(4)
    }

    /**
     * A wave's Jal-Zek as it is about to attack: 1 time in 10, while the wave has fallen, it raises one of them at random
     * instead, on the first tile in the arena's middle clear of the others ([Inferno.RAISE_X]), at half its hitpoints and
     * never again, and attacks 8 ticks on. Whether it did.
     */
    fun raise(zek: NPC): Boolean {
        if (zek.id != Inferno.ZEK || fallen.isEmpty() || RandomFunction.random(10) != 0) return false
        val id = fallen.removeAt(RandomFunction.random(fallen.size))
        val size = NPCDefinition.forId(id).size
        val at = Inferno.RAISE_X.asSequence().flatMap { x -> Inferno.RAISE_Y.asSequence().map { y -> local(x, y) } }.firstOrNull { t ->
            monsters.none { alive(it) && Inferno.overlap(t, size, it.location, it.size()) } && supports.none { Inferno.overlap(t, size, it.sw, 3) }
        } ?: local(Inferno.RAISE_ELSE.first, Inferno.RAISE_ELSE.second)
        val n = spawn(id, at)
        setAttribute(n, RAISED, true)
        n.skills.lifepoints = n.skills.maximumLifepoints / 2
        n.properties.combatPulse.setNextAttack(n.properties.attackSpeed)
        if (id == Inferno.IMKOT) setAttribute(n, Jal.DIG_AT, GameWorld.ticks + RandomFunction.random(40, 61))
        zek.animate(Animation(Inferno.seq(7611)))
        zek.properties.combatPulse.setNextAttack(8)
        return true
    }

    private fun cleared() {
        if (wave >= InfernoWaves.LAST) return
        if (wave == Inferno.LAST_SUPPORTED) for (s in ArrayList(supports)) collapse(s, true)
        wave++
        setAttribute(player, Inferno.SAVED_WAVE, wave)
        if (logoutAsked) {
            over = true
            player.packetDispatch.sendLogout()
            return
        }
        nextWave = GameWorld.ticks + Inferno.WAVE_DELAY
    }

    /** Each support's loc follows its hitpoints (100, 75, 50, 25%). */
    private fun updateSupports() {
        for (s in ArrayList(supports)) {
            if (!s.npc.isActive) { collapse(s, true); continue }
            val frac = s.npc.skills.lifepoints * 4 / s.npc.skills.maximumLifepoints
            val state = (3 - frac).coerceIn(0, 3)
            if (state != s.state) {
                s.state = state
                removeScenery(s.loc)
                s.loc = addScenery(Inferno.SUPPORT_LOC + state, s.sw, 0, 10)
            }
        }
    }

    /** A support falls: gone, and (unless Zuk's wave cleared it away) half the hitpoints of anyone beside it. */
    fun collapse(s: Support, hurts: Boolean) {
        if (!supports.remove(s)) return
        // out of the way at once, and off the players' screens once its fall has played
        val loc = s.loc
        LandscapeParser.removeScenery(loc)
        animateScenery(loc, Inferno.seq(7561))
        GameWorld.Pulser.submit(object : Pulse(COLLAPSE) {
            override fun pulse(): Boolean { RegionManager.getRegionChunk(loc.location).flag(ObjectUpdateFlag(loc, true)); return true }
        })
        if (s.npc.isActive) s.npc.clear()
        if (!hurts) return
        fun near(e: Entity): Boolean {
            val r = Inferno.SUPPORT_RADIUS
            return e.location.x + e.size() - 1 >= s.sw.x - r && e.location.x <= s.sw.x + 2 + r &&
                e.location.y + e.size() - 1 >= s.sw.y - r && e.location.y <= s.sw.y + 2 + r
        }
        for (e in listOf<Entity>(player) + monsters.filter { alive(it) }) {
            if (near(e)) e.impactHandler.manualHit(s.npc, e.skills.lifepoints / 2, HitsplatType.NORMAL)
        }
        for (n in monsters) if (n.id == Inferno.NIB && alive(n) && supports.isEmpty()) n.attack(player)
    }

    /** The player died: out, keeping everything, Tokkul for the waves cleared. */
    fun died() {
        val cleared = wave - 1
        end()
        Inferno.finish(player, cleared, false)
        player.properties.teleportLocation = Inferno.OUTSIDE
        sendMessage(player, "You have been defeated!")
    }

    /** Left by the cave exit. */
    fun quit() {
        val cleared = wave - 1
        end()
        Inferno.finish(player, cleared, false)
        teleport(player, Inferno.OUTSIDE)
    }

    /** TzKal-Zuk is dead. */
    fun won() {
        Inferno.rewardZuk(player)
        Inferno.finish(player, InfernoWaves.LAST, true)
        end()
        player.animate(Animation(-1))
        GameWorld.Pulser.submit(object : Pulse(6) {
            override fun pulse(): Boolean { teleport(player, Inferno.OUTSIDE); return true }
        })
    }

    /** A logout: the wave is kept to resume ([Inferno.SAVED_WAVE]); the player is put outside for their login. */
    fun pause() {
        end()
        player.location = Inferno.OUTSIDE
    }

    /** The arena's monsters, supports and Zuk go; the player's link to the run too. */
    fun end() {
        over = true
        pulse?.stop()
        zuk?.end()
        for (n in monsters) if (n.isActive) n.clear()
        monsters.clear()
        for (s in ArrayList(supports)) { removeScenery(s.loc); if (s.npc.isActive) s.npc.clear() }
        supports.clear()
        if (Inferno.run(player) === this) removeAttribute(player, Inferno.ATTR_RUN)
        platform.rl.Rolls.area(regionIds, null) // academy: the arena's monsters back on the world's rolls
    }

    companion object {
        const val RAISED = "academy:inferno:raised"
        /** Ticks a support's fall plays. */
        const val COLLAPSE = 2
        /** What a Jal-Zek may raise: never a Nib or a split. */
        val RAISABLE = setOf(Inferno.MEJRAH, Inferno.AK, Inferno.IMKOT, Inferno.XIL, Inferno.ZEK)
    }
}
