package content.minigame.dungeoneering

import content.skill.summoning.Familiar
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.EFlagType
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.EntityFlags
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import core.tools.cyclesToTicks
import java.util.EnumMap
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The Warped bosses' fights (floors 48-60), as the 2011 wiki's boss pages tell them (README), with a fan server's boss
 * scripts for which seq and spot is whose and for the numbers the wiki never gave (named so). The bosses, their summons
 * and their seqs and spots are 634's (Dg.npc634; Dg.seq and Dg.spot by 634's id). Life points are tenths, as theirs.
 */
object WarpedBosses {
    /** Where an npc of [size] stands whose south-west is template tile ([x], [y]) of [fight]'s room, the room turned. */
    fun sized(fight: BossFight, x: Int, y: Int, size: Int = fight.npc.size()): Location {
        val (tx, ty) = DungeonMap.turnSized(x, y, size, size, fight.dungeon.plan.getValue(fight.npc.room).turns)
        return fight.dungeon.map.roomBase(fight.npc.room).transform(tx, ty, 0)
    }

    fun praying(p: Player) = PRAYED.any { p.hasProtectionPrayer(it) }
    private val PRAYED = listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC)

    /** A [style] hit through a prayer against it at [kept] of itself: the engine stops a prayed-against hit whole. */
    fun through(state: BattleState, hit: Double, style: CombatStyle, kept: Double): Double {
        val p = state.victim as? Player ?: return hit
        return if (state.style == style && p.hasProtectionPrayer(style)) state.estimatedHit * kept else hit
    }

    /** A random hit from [lo] to [hi] percent of [max]. */
    fun share(max: Int, lo: Int, hi: Int): Int = RandomFunction.random(max * lo / 100, maxOf(max * lo / 100, max * hi / 100) + 1)
}

/**
 * Blink (floors 48 to 60), as Jagex's files, the wiki of 2010 to 2013 and players' guides have him. His room has sixteen sunken
 * pillars in lines between portals on its walls. He runs along the lines, from the west wall to the east or from the south to the
 * north (wiki, 2011-11 on), a shape with no level and no Attack option (634's npc 12879), and nothing hurts him then: he stands at
 * the portal for a second, runs, and past the third pillar lets off steam at everyone within four tiles whom no raised pillar
 * hides, once a run, halved by Protect from Missiles alone. A pillar raised in his way throws him on his back ("Oof!"). One
 * stands at a time, for eight ticks (Jagex's animation of it), and the south-western one is broken. Stopped, he stabs whoever is
 * beside him, throws a knife, throws one into a portal so that many come out of the others at everyone, casts, and at times
 * shouts "Magicinyaface!" with a spell no prayer stops. "H..here it comes!" warns of his Kapow, magic through prayer on
 * everyone he sees: a raised pillar, the room's two alcoves or the way out save you. At 90%, 70% and 40% of his life points he
 * runs again. Three ticks between his attacks (Jagex's parameter 14).
 * A fan server's (634): two tiles a tick, the steam's 200 to 600 of the old life points, the five ticks from warning to Kapow, one
 * in ten attacks and one in seven spells, two stabs in three beside him, a throw in three otherwise. Ours: half of his throws go into
 * a portal, three volleys come out, and Protect from Missiles halves them; the Kapow takes 50% to 75% of your life points (Jagex's own words for it, but of
 * 2026); when he is stopped he lies there as long as his animation does.
 */
class Blink(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { STAB, KNIFE, PORTAL_KNIVES, SPELL, IN_YOUR_FACE, KAPOW }
    /** How often he has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    /** How often he has let off steam. */
    var steamed = 0; private set
    private val level = npc.definition.combatLevel

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14951)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(14949), null, null, Bosses.shot(2853)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14956), Graphics(CLOUD), Graphics(CLOUD)),
    ) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most(current.style!!, level)
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val p = victim as? Player ?: return super.swing(entity, victim, state)
            val move = pick(CombatStyle.MELEE.swingHandler.canSwing(npc, p) == InteractionType.STILL_INTERACT)
            if (move == Move.KAPOW || move == Move.PORTAL_KNIVES) {
                // in the swing's place, here: by his own tick he has always swung
                npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
                npc.properties.combatPulse.setCombatFlags(p)
                if (move == Move.KAPOW) warn() else portalKnives()
                return -1
            }
            done.merge(move, 1, Int::plus)
            next = attacks[when (move) { Move.STAB -> 0; Move.KNIFE -> 1; else -> 2 }]
            val ticks = super.swing(entity, victim, state)
            unstoppable = null
            if (move == Move.IN_YOUR_FACE) {
                npc.sendChat("Magicinyaface!")
                state!!.estimatedHit = 1 + RandomFunction.random(most(CombatStyle.MAGIC, level))
                unstoppable = state
            }
            return ticks
        }
    }
    /** The spell under way that no prayer stops. */
    private var unstoppable: BattleState? = null
    override fun formatHit(state: BattleState, hit: Double): Double = if (state === unstoppable) state.estimatedHit.toDouble() else hit

    private fun pick(beside: Boolean): Move = when {
        RandomFunction.random(KAPOW_IN) == 0 -> Move.KAPOW
        beside && RandomFunction.random(3) != 0 -> Move.STAB
        RandomFunction.random(3) == 0 -> if (RandomFunction.random(2) == 0) Move.PORTAL_KNIVES else Move.KNIFE
        RandomFunction.random(FACE_IN) == 0 -> Move.IN_YOUR_FACE
        else -> Move.SPELL
    }

    var rushing = true; private set
    /** Ticks into a run: he vanishes, appears at a portal, runs. */
    private var pass = 0
    private var line = 0; private var seen = false
    /** How many of [RUNS_AT] he has passed. */
    private var runs = 0
    private var up: Scenery? = null
    private var raisedUntil = 0
    /** The pillar raised, while it stands: kept by the clock, not [tick], which stops when he dies. */
    val raised: Scenery? get() = up?.takeIf { getWorldTicks() < raisedUntil }
    /** Down, or gathering himself for the Kapow, until then; and whom he fights after. */
    private var busyUntil = 0
    private var foe: Player? = null
    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    override fun spawned() = shape(true)
    override fun attackable(by: Entity, message: Boolean): Boolean {
        if (rushing && message && by is Player) sendMessage(by, "He is too fast for you to hit.")
        return !rushing
    }
    override fun hit(state: BattleState) { if (rushing) state.neutralizeHits() }
    override fun takes(hit: Int, state: BattleState?): Int = if (rushing) 0 else hit

    /** The shape he is seen in: running, 634's Blink without a level or an Attack option. He stays the npc he is. */
    private fun shape(running: Boolean) {
        if (!running) npc.updateMasks.unregisterSynced(EntityFlags.getOrdinal(EFlagType.NPC, EntityFlag.TypeSwap))
        npc.updateMasks.register(EntityFlag.TypeSwap, if (running) Dg.npc634(RUNNER) else npc.id, running)
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val acts = due.filter { now >= it.first }
        due.removeAll(acts)
        acts.forEach { it.second() }
        if (rushing) { run(); return true }
        if (runsOff()) {
            while (runsOff()) runs++
            rushing = true; pass = 0; busyUntil = 0; foe = null
            npc.properties.isRetaliating = true
            npc.walkingQueue.reset()
            stopFighting(); shape(true)
            return true
        }
        if (busyUntil > 0) {
            stopFighting(); npc.walkingQueue.reset()
            if (now < busyUntil) return true
            busyUntil = 0
            npc.properties.isRetaliating = true
            foe?.takeIf { it in party() }?.let { npc.attack(it) }
            foe = null
        }
        return false
    }

    private fun runsOff() = runs < RUNS_AT.size && npc.skills.lifepoints * 100 <= npc.skills.maximumLifepoints * RUNS_AT[runs]

    private fun busy(ticks: Int, then: Player?) {
        busyUntil = getWorldTicks() + ticks; foe = then
        npc.properties.isRetaliating = false // a hit does not get him going sooner
        npc.walkingQueue.reset()
    }

    /** Tile [i] (0-11) of line [l] (0-3 the rows from the south, 4-7 the columns from the west), portal to portal the way he runs. */
    fun at(i: Int, l: Int = line): Location =
        if (l < 4) dungeon.map.tile(npc.room, 2 + i, 3 + 3 * l) else dungeon.map.tile(npc.room, 3 + 3 * (l - 4), 2 + i)

    /** Sets him at the portal line [l] starts from, about to run. */
    fun appear(l: Int) {
        line = l; pass = STANDS
        npc.properties.teleportLocation = at(0)
        npc.isInvisible = false
    }

    private fun run() {
        stopFighting()
        if (pass == 0 && party().isEmpty()) return
        when (++pass) {
            1 -> {
                if (!seen) { seen = true; npc.sendChat("He saw me!") } else speak()
                animate(npc, Bosses.anim(14994), true); npc.graphics(Bosses.gfx(2868))
            }
            2 -> npc.isInvisible = true
            3 -> { line = RandomFunction.random(8); npc.properties.teleportLocation = at(0) }
            STANDS -> { npc.isInvisible = false; speak() }
        }
        if (pass < STANDS + 2) return
        // two tiles a tick from where he stands on the line, short of a raised pillar
        val here = (0..11).firstOrNull { at(it) == npc.location } ?: run { pass = 0; return }
        if (here == 11) { pass = 0; return }
        var to = here
        for (n in 1..2) {
            if (to == 11) break
            if (raised?.location == at(to + 1)) { if (to == here) { stop(); return }; break }
            to++
        }
        val l = at(to)
        npc.walkingQueue.reset(); npc.walkingQueue.setRunning(true); npc.walkingQueue.addPath(l.x, l.y)
        if (THIRD_PILLAR in here until to) steam(l)
    }

    private fun speak() { if (RandomFunction.random(3) == 0) npc.sendChat(QUOTES.random()) }

    private fun stop() {
        rushing = false; pass = 0
        // stopped in the portal itself, four of them solid, he could neither get out nor be reached: beside the pillar then
        if (npc.location == at(0)) (if (line < 4) listOf(1 to 1, 1 to -1) else listOf(1 to 1, -1 to 1)).mapNotNull { (x, y) ->
            // out of the portal by a tile, and one to a side
            val (px, py) = if (line < 4) 2 to 3 + 3 * line else 3 + 3 * (line - 4) to 2
            dungeon.map.tile(npc.room, px + x, py + y).takeIf { px + x in 3..12 && py + y in 3..12 && !Bosses.blocked(it) }
        }.let { free -> free.firstOrNull { l -> party().none { it.location == l } } ?: free.firstOrNull() }?.let { npc.properties.teleportLocation = it }
        shape(false)
        npc.sendChat("Oof!")
        animate(npc, Bosses.anim(14955), true)
        busy(DOWN, if (npc.isAggressive) party().randomOrNull() else null)
    }

    /** Whether someone at [from] sees [p]: nothing in his room but a raised pillar and the walls stops it. */
    private fun sees(from: Location, p: Player) = from == p.location || CombatSwingHandler.isProjectileClipped(from, p.location, false)

    fun steam(from: Location = npc.location) {
        steamed++
        animate(npc, Bosses.anim(14997), true)
        npc.graphics(Graphics(STEAM))
        for (p in party()) {
            if (!AbandonedBosses.near(p.location, from, 4) || !sees(from, p)) continue
            var hit = RandomFunction.random(20, 61)
            if (p.hasProtectionPrayer(CombatStyle.RANGE)) hit /= 2
            p.impactHandler.manualHit(npc, hit, HitsplatType.NORMAL, 1)
        }
    }

    /** He shouts and shakes, and in [WARNING] ticks comes the Kapow, even if he runs off meanwhile. */
    fun warn() {
        done.merge(Move.KAPOW, 1, Int::plus)
        npc.sendChat("H..here it comes!")
        animate(npc, Bosses.anim(14954), true)
        busy(WARNING + npc.properties.attackSpeed, target())
        after(WARNING) { kapow() }
    }

    private fun kapow() {
        npc.sendChat("Kapow!")
        if (!rushing) animate(npc, Bosses.anim(14956), true)
        for (p in party()) {
            if (hidden(p)) continue
            sendMessage(p, "You are hit by a powerful magical blast.")
            p.graphics(Graphics(KAPOW))
            strike(p, WarpedBosses.share(p.skills.maximumLifepoints, 50, 75), CombatStyle.MAGIC)
        }
    }

    /** A hit of his that is no swing, one that Vengeance and a ring of recoil answer. */
    private fun strike(p: Player, hit: Int, style: CombatStyle) {
        val state = BattleState(npc, p).also { it.style = style; it.estimatedHit = hit }
        p.impactHandler.handleImpact(npc, hit, style, state)
        p.onImpact(npc, state)
    }

    /** Whether the Kapow misses [p]: out of his sight behind the raised pillar, or in one of the alcoves by the doors. */
    fun hidden(p: Player) = !sees(npc.location, p) || ALCOVES.any { (x, y) -> dungeon.map.tile(npc.room, x, y) == p.location }

    /** The ends of the eight lines, where the portals are. */
    private val portals by lazy { (0..7).flatMap { listOf(at(0, it), at(11, it)) } }

    /** A knife into the nearest portal, and [VOLLEYS] volleys of them out of the others: at each player's tile and one beside it. */
    fun portalKnives() {
        done.merge(Move.PORTAL_KNIVES, 1, Int::plus)
        val into = portals.minByOrNull { it.getDistance(npc.location) }!!
        npc.faceLocation(into)
        animate(npc, Bosses.anim(14949), true)
        if (into != npc.location) knife(npc.location, into, 41)
        for (v in 0 until VOLLEYS) after(2 + v) {
            val tiles = party().flatMap { p ->
                val beside = (-1..1).flatMap { x -> (-1..1).map { y -> p.location.transform(x, y, 0) } }
                    .filter { it != p.location && dungeon.map.roomAt(it) == npc.room && !Bosses.blocked(it) }
                listOfNotNull(p.location, beside.randomOrNull())
            }.distinct()
            for (l in tiles) knife(portals.filter { it != l && it != into }.random(), l, 0)
            after(FLIES) { for (p in party()) if (p.location in tiles) cut(p) }
        }
    }

    private fun knife(from: Location, to: Location, leaves: Int) =
        Projectile.create(from, to, Dg.spot(2853), 41, 16, leaves, leaves + FLIES * 30 - 5, 5, 0).send()

    private fun cut(p: Player) {
        var hit = if (CombatStyle.RANGE.swingHandler.isAccurateImpact(npc, p, CombatStyle.RANGE)) CombatSwingHandler.rollHit(most(CombatStyle.RANGE, level)) else 0
        if (p.hasProtectionPrayer(CombatStyle.RANGE)) hit /= 2
        strike(p, hit, CombatStyle.RANGE)
    }

    /** [p] raises sunken pillar [s]. */
    fun raise(p: Player, s: Scenery) {
        if (s.location == dungeon.map.tile(npc.room, 3, 3)) { sendMessage(p, "This pillar seems to be broken, and will not rise."); return }
        if (raised != null) { sendMessage(p, "The mechanism will not respond while the other pillar is raised."); return }
        if (npc.location == s.location || party().any { it.location == s.location }) {
            sendMessage(p, "The mechanism cannot be activated while someone is standing there."); return
        }
        val i = SUNKEN.indexOf(Dg.loc601(s.id)).takeIf { it >= 0 } ?: return
        animate(p, 832)
        val up = s.transform(Dg.loc(RAISED[i]))
        SceneryBuilder.replace(s, up, STANDS_UP)
        this.up = up; raisedUntil = getWorldTicks() + STANDS_UP
    }

    override fun died() { npc.isInvisible = false }

    companion object {
        /** The sunken pillars (634's) and each one raised: the pillar of its model. */
        val SUNKEN = listOf(32195, 32201, 32231)
        val RAISED = listOf(32184, 32196, 32202)
        /** As he runs (2011 to 2013), each a voice file of Jagex's too but the last two. */
        val QUOTES = listOf("Grrrr...", "More t...tea Alice?", "Where...who?", "See you all next year!", "And a nice c...chianti!",
            "Coo-coo-ca-choo!", "Ah! Grrrr...", "Aha! Huh? Ahaha!", "Bli...bli..", "A face! A huuuge face!", "Aaahaahaha!",
            "C...can't catch me!", "A whole new world!", "Over here!", "There's no place like home.",
            "The...spire...doors...everywhere...", "I... it's you.", "I see you!")
        /** 634's effects 2854, 2855 and 2869, particles our client can't draw, made of models (the cache tool's BLINK_SPOTS). */
        const val CLOUD = 3660
        const val KAPOW = 3661
        const val STEAM = 3662
        /** 634's Blink without a level. */
        const val RUNNER = 12879
        /** The percentages of his life points at which he runs again. */
        val RUNS_AT = listOf(90, 70, 40)
        /** How long a raised pillar stands: as its animation (634's 14960, 240 cycles). */
        const val STANDS_UP = 8
        /** How long he lies there: as 14955 lasts. */
        const val DOWN = 4
        const val WARNING = 5
        private const val KAPOW_IN = 10
        private const val FACE_IN = 7
        private const val VOLLEYS = 3
        private const val FLIES = 2
        /** The tick of a run at which he shows at his portal; he sets off two on. */
        private const val STANDS = 4
        private const val THIRD_PILLAR = 7
        private val ALCOVES = listOf(7, 8).flatMap { x -> listOf(0, 1, 2, 13).map { x to it } }

        /** Melee, ranged and magic strength by combat level, ten times ours (Jagex's parameters 641, 643 and 965). */
        private val STRENGTH = listOf(120 to intArrayOf(700, 675, 700), 145 to intArrayOf(746, 704, 735), 188 to intArrayOf(792, 733, 771),
            232 to intArrayOf(838, 762, 806), 281 to intArrayOf(885, 790, 842), 327 to intArrayOf(931, 819, 877), 379 to intArrayOf(977, 848, 912),
            413 to intArrayOf(1023, 877, 948), 465 to intArrayOf(1069, 906, 983), 513 to intArrayOf(1115, 935, 1018), 553 to intArrayOf(1162, 963, 1054),
            605 to intArrayOf(1208, 992, 1089), 641 to intArrayOf(1254, 1021, 1125), 710 to intArrayOf(1300, 1050, 1160))

        /**
         * His most in [style] by combat level: 22 at 188 (223 of the old life points, read off him before 2012-11). The others, ours: his
         * strength bonus with a level that grows as the necrolord's does, set by that one.
         */
        fun most(style: CombatStyle, level: Int): Int {
            val bonus = (STRENGTH.lastOrNull { it.first <= level } ?: STRENGTH.first()).second[style.ordinal] / 10.0
            return ((39 + level * 0.325) * (bonus + 64) / 640).roundToInt()
        }
    }
}

/**
 * Warped Gulega (wiki): a tentacle from the ground (melee), a glowing ball (magic) and a brown bolt (ranged), each
 * stopped whole by its protection prayer, its swing short of warning; and it smashes its arm down, four tentacles
 * closing in on the player it faces, who is left with one life point unless he runs. Players' damage to it is halved;
 * Gorajo familiars' isn't. The fan server's: the tentacles close at two tiles, one, then none, a tick between, landing
 * a tick after; one swing in four. Ours: one target a swing (theirs hit all); the tentacles every 14 to 22 ticks it
 * fights. Which swing is which is the fan server's: magic 15007 with shot 2880, ranged 15001 with 2882 to 2884.
 */
class WarpedGulega(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(15004), null, Bosses.gfx(2878)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(15007), null, Bosses.gfx(2881), Bosses.shot(2880)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(15001), Bosses.gfx(2882), Bosses.gfx(2884), Bosses.shot(2883)),
    )
    /** Where the tentacles close, and the tick they began. */
    var trap: Location? = null; private set
    private var trapTick = 0
    /** Who its tentacles caught (the Daemonheim task "Gulega-d to Rest" is its kill solo without). */
    private val caught = HashSet<Player>()

    override fun hit(state: BattleState) {
        if (state.attacker is Familiar) return
        // the swing capped the hit at its life points left (CombatSwingHandler.capAtSwing): a capped hit keeps at least
        // 1, or at its last life point every hit halved to 0 and it never died
        val capped = state.estimatedHit > 0 && state.estimatedHit >= npc.skills.lifepoints
        state.estimatedHit = if (capped) maxOf(1, state.estimatedHit / 2) else state.estimatedHit / 2
        if (state.secondaryHit > 0) state.secondaryHit = state.secondaryHit / 2
    }

    override fun tick(): Boolean {
        trap?.let { c ->
            when (getWorldTicks() - trapTick) {
                1 -> ring(c, 2); 3 -> ring(c, 1); 5 -> sendGraphics(Bosses.gfx(2878), c)
                6 -> {
                    for (p in party()) if (p.location == c) {
                        caught += p
                        if (p.skills.lifepoints > 1) p.impactHandler.manualHit(npc, p.skills.lifepoints - 1, HitsplatType.NORMAL)
                    }
                    trap = null
                }
            }
        }
        if (trap == null && specialDue(14..22)) target()?.let { tentacles(it) }
        return false
    }

    override fun died() {
        val p = dungeon.players.singleOrNull() ?: return
        if (p !in caught) DaemonheimTasks.complete(p, DaemonheimTasks.Task.GULEGA_D_TO_REST)
    }

    /** Its arm smashes down: the tentacles close on where [p] stands. */
    fun tentacles(p: Player) {
        animate(npc, Bosses.anim(15004))
        trap = p.location; trapTick = getWorldTicks()
    }

    private fun ring(c: Location, k: Int) {
        for ((dx, dy) in listOf(-k to k, k to k, -k to -k, k to -k)) sendGraphics(Bosses.gfx(2878), c.transform(dx, dy, 0))
    }
}

/**
 * Dreadnaut (wiki): melee, Protect from Melee strongly advised; his shield's red beam hits through prayer and stops
 * protection prayers for five seconds; he leaves orange blobs on the ground that hurt whoever stands on them; once he
 * shouts "You cannot run from me forever!" his hits lower Magic by a tenth of the damage. The fan server's: his melee
 * through prayer at 60%; the beam one swing in five; the blobs where his splash (on all within two tiles of his target)
 * lands, for 50 ticks, every second tick up to a quarter of the life points of whoever stands on one; the shout once
 * he has fought 25 ticks with someone more than a tile away. Ours: the beam or the splash every 8 to 14 ticks he fights
 * in melee reach; the prayers off 8 ticks.
 */
class Dreadnaut(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14973), Bosses.gfx(2856)))
    val noPrayer = HashMap<Player, Int>()
    /** Each blob's tile and the tick it dries. */
    val puddles = HashMap<Location, Int>()
    private var apart = 0
    var drains = false; private set

    override fun formatHit(state: BattleState, hit: Double): Double {
        val h = WarpedBosses.through(state, hit, CombatStyle.MELEE, 0.6)
        val p = state.victim as? Player
        if (drains && p != null && h >= 10) p.skills.updateLevel(Skills.MAGIC, -(h / 10).toInt(), 0)
        return h
    }

    override fun tick(): Boolean {
        FurnishedBosses.keepPrayersOff(noPrayer)
        val now = getWorldTicks()
        puddles.entries.removeIf { now >= it.value }
        if (now % 2 == 0) for (l in puddles.keys) {
            sendGraphics(Bosses.gfx(2859), l)
            for (p in party()) if (p.location == l) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, p.skills.lifepoints / 4)), HitsplatType.NORMAL)
        }
        if (!drains && npc.inCombat() && party().any { Bosses.gap(npc, it.location) > 1 } && ++apart >= 25) {
            drains = true; npc.sendChat("You cannot run from me forever!")
        }
        if (!specialDue(8..14)) return false
        val t = target()?.takeIf { inMelee(it) } ?: return false
        if (RandomFunction.random(2) == 0) beam(t) else splash(t)
        return false
    }

    fun beam(t: Player) {
        animate(npc, Bosses.anim(14982)); npc.graphics(Bosses.gfx(2865))
        t.graphics(Bosses.gfx(2866))
        t.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MELEE, t) + 1), HitsplatType.NORMAL, 1)
        sendMessage(t, "You have been injured and are unable to use protection prayers.")
        noPrayer[t] = getWorldTicks() + 8
    }

    fun splash(t: Player) {
        animate(npc, Bosses.anim(14973)); npc.graphics(Bosses.gfx(2856))
        for (p in party()) {
            if (!AbandonedBosses.near(p.location, t.location, 2)) continue
            Projectile.create(npc, p, Dg.spot(2857), 30, 30, 25, 35).send()
            var hit = RandomFunction.random(max(CombatStyle.MELEE, p) + 1)
            if (p.hasProtectionPrayer(CombatStyle.MELEE)) hit = hit * 6 / 10
            if (hit > 0) puddles[p.location] = getWorldTicks() + 50 else p.graphics(Bosses.gfx(2858))
            p.impactHandler.manualHit(npc, hit, HitsplatType.NORMAL, 1)
        }
    }
}

/**
 * Hope devourer (wiki): its aura hits everyone in the room at regular intervals for the same small amount, unblockable,
 * and lowers their combat stats; its melee is strong and accurate, stopped whole by Protect from Melee; its knock-back
 * goes through prayer and lowers Defence; its prayer-eating roar ("Grrrrrrrrrroooooooooaaaarrrrr") hits only those
 * praying against a style, turns their protection off and heals it; and it can't walk over players (the blocking
 * method). The fan server's: the aura every 20 ticks for 10% to 15% of its max hit (set once a fight), lowering one
 * combat stat by 1% to 6%; the roar one swing in ten, landing two ticks on for 85% to 100% of its max hit; the
 * knock-back one swing in five for 85% to 100%, Defence down a twentieth of the damage, two tiles back; whoever stands
 * under it is stomped. Ours: the roar or the knock-back every 12 to 20 ticks it fights; the roar's prayers off 3 ticks.
 */
class HopeDevourer(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14457)))
    val noPrayer = HashMap<Player, Int>()
    private var aura = -1
    private var auraAt = 0
    private var roarAt = 0

    override fun tick(): Boolean {
        FurnishedBosses.keepPrayersOff(noPrayer)
        val now = getWorldTicks()
        block()
        if (party().isNotEmpty()) { if (auraAt == 0) auraAt = now + 20; if (now >= auraAt) { auraAt = now + 20; aura() } }
        if (roarAt in 1..now) { roarAt = 0; eat() }
        val under = OccultBosses.under(this)
        if (under.isNotEmpty() && now % 4 == 0) {
            animate(npc, Bosses.anim(14459))
            for (p in under) p.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MELEE, p) + 1), HitsplatType.NORMAL)
            return true
        }
        if (!specialDue(12..20)) return false
        val t = target()
        if (t != null && inMelee(t) && RandomFunction.random(2) == 0) knock(t) else roar()
        return false
    }

    /** It won't step where a player stands: its next step is dropped if its footprint would take one in. */
    private fun block() {
        val q = npc.walkingQueue.queue
        val next = q.firstOrNull { it.x != npc.location.x || it.y != npc.location.y } ?: return
        val s = npc.size()
        if (party().any { it.location.x - next.x in 0 until s && it.location.y - next.y in 0 until s }) npc.walkingQueue.reset()
    }

    fun aura() {
        val all = party()
        if (aura < 0) aura = all.firstOrNull()?.let { WarpedBosses.share(max(CombatStyle.MELEE, it), 10, 15) } ?: return
        for (p in all) {
            p.impactHandler.manualHit(npc, aura, HitsplatType.NORMAL)
            val s = AbandonedBosses.COMBAT.random()
            p.skills.updateLevel(s, -maxOf(1, p.skills.getLevel(s) * RandomFunction.random(1, 7) / 100), 0)
            sendMessage(p, "You feel hopeless...")
        }
    }

    fun roar() { npc.sendChat("Grrrrrrrrrroooooooooaaaarrrrr"); roarAt = getWorldTicks() + 2 }

    private fun eat() {
        animate(npc, Bosses.anim(14460)); npc.graphics(Bosses.gfx(2844))
        var healed = 0
        for (p in party()) {
            if (!WarpedBosses.praying(p)) continue
            val hit = WarpedBosses.share(max(CombatStyle.MELEE, p), 85, 100)
            p.graphics(Bosses.gfx(2845))
            p.impactHandler.manualHit(npc, hit, HitsplatType.NORMAL)
            noPrayer[p] = getWorldTicks() + 3
            healed += hit
        }
        if (healed > 0) heal(npc, healed)
    }

    fun knock(t: Player) {
        animate(npc, Bosses.anim(14458))
        val hit = WarpedBosses.share(max(CombatStyle.MELEE, t), 85, 100)
        t.impactHandler.manualHit(npc, hit, HitsplatType.NORMAL)
        t.skills.updateLevel(Skills.DEFENCE, -maxOf(1, hit / 20 / 10), 0)
        val c = npc.centerLocation
        val dx = (t.location.x - c.x).sign; val dy = (t.location.y - c.y).sign
        var to = t.location
        repeat(2) {
            val n = Bosses.step(to, dx, dy)
            if (n == null || dungeon.map.roomAt(n) != npc.room) return@repeat
            to = n
        }
        if (to != t.location) forceMove(t, t.location, to, 0, 30)
    }
}

/**
 * World-gorger Shukarhazh (wiki): melee with its tail (rarely, with more than one player in the room), magic partly
 * blocked by prayer, and a stomp on whoever moves under it; three famished eyes in the walls (warrior, ranger, mage)
 * fire a splashing ranged ball, stopped whole by Protect from Missiles. While all three eyes are open its damage taken
 * is capped (about 50), one closed raises the cap (150), two lift it. An eye is weak to its own style; hurt enough it
 * closes, and opens again some time later ("The creature shifts, and one of its many eyes opens."). A closed eye makes
 * the body almost immune to that eye's style. The fan server's: the caps 500 and 1500 (its life points are tenths; ours
 * are hitpoints, so the wiki's 50 and 150); a closed eye's style does a tenth on the body; an eye takes a fifth from the others; it
 * stays closed 45 ticks; its ball lands on a 3 by 3 two ticks after it fires, for 25% to 100% of its max hit, its first
 * 5 to 15 ticks into the fight and then every 5 to 35. Ours: its magic through prayer at 60%; which eye stands in which
 * wall is the fan server's.
 */
class WorldGorger(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14892)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14893), Bosses.gfx(2846), Bosses.gfx(2848)),
    )
    val eyes = ArrayList<DungeonMonster>()

    override fun spawned() {
        val level = dungeon.monsterLevel * 3 / 2
        for ((i, t) in EYES.withIndex()) {
            val (first, n) = FAMILIES[i]
            val ids = (first until first + n).map { Dg.npc634(it) }
            val id = ids.lastOrNull { NPCDefinition.forId(it).combatLevel <= level } ?: ids.first()
            eyes += DungeonMonster(id, dungeon.map.tile(npc.room, t.first, t.second), dungeon, npc.room, boss = true).also {
                it.fight = FamishedEye(it, i); it.init()
            }
        }
    }

    fun eye(style: CombatStyle?): FamishedEye? = eyes.mapNotNull { it.fight as? FamishedEye }.firstOrNull { it.style == style }
    fun closed(): Int = eyes.count { (it.fight as? FamishedEye)?.closed == true }

    /** The cap on a hit while [closed] eyes are shut, or none. */
    fun cap(): Int? = when (closed()) { 0 -> 50; 1 -> 150; else -> null }

    override fun hit(state: BattleState) {
        if (eye(state.style)?.closed == true) { state.estimatedHit /= 10; if (state.secondaryHit > 0) state.secondaryHit /= 10 }
        val cap = cap() ?: return
        if (state.estimatedHit > cap) state.estimatedHit = cap
        if (state.secondaryHit > cap) state.secondaryHit = cap
    }

    override fun formatHit(state: BattleState, hit: Double): Double = WarpedBosses.through(state, hit, CombatStyle.MAGIC, 0.6)

    override fun tick(): Boolean {
        val under = OccultBosses.under(this)
        if (under.isNotEmpty() && getWorldTicks() % 4 == 0) {
            animate(npc, Bosses.anim(14894))
            for (p in under) {
                sendMessage(p, "The creature crushes you as you move underneath it.")
                p.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MELEE, p) + 1), HitsplatType.NORMAL)
            }
            return true
        }
        return false
    }

    override fun died() { eyes.filter { it.isActive }.forEach { poofClear(it) }; eyes.clear() }

    companion object {
        /** The eyes' walls (the mage's, the warrior's, the ranger's: the fan server's) and families (634's first, steps). */
        val EYES = listOf(0 to 7, 7 to 15, 15 to 8)
        val FAMILIES = listOf(12436 to 12, 12448 to 15, 12463 to 15)
        val STYLES = listOf(CombatStyle.MAGIC, CombatStyle.MELEE, CombatStyle.RANGE)
    }
}

/** A famished eye in World-gorger's walls: it never dies, it closes (see [WorldGorger]). */
class FamishedEye(npc: DungeonMonster, i: Int) : BossFight(npc) {
    val style: CombatStyle = WorldGorger.STYLES[i]
    private var closedAt = -1
    val closed get() = closedAt >= 0
    private var shotAt = 0

    override fun spawned() { npc.isWalks = false; npc.setNeverWalks(true); npc.setAggressive(false) }

    override fun hit(state: BattleState) {
        if (closed) { state.neutralizeHits(); return }
        if (state.style != style) { state.estimatedHit /= 5; if (state.secondaryHit > 0) state.secondaryHit /= 5 }
        if (state.estimatedHit + maxOf(0, state.secondaryHit) < npc.skills.lifepoints) return
        state.neutralizeHits()
        close()
    }

    fun close() {
        closedAt = getWorldTicks()
        stopFighting()
        animate(npc, Bosses.anim(14917))
        party().forEach { sendMessage(it, "The creature shifts, and one of its many eyes closes.") }
    }

    override fun tick(): Boolean {
        stopFighting()
        val now = getWorldTicks()
        if (closed) {
            if (now - closedAt < 45) return true
            closedAt = -1
            npc.skills.lifepoints = npc.skills.maximumLifepoints
            animate(npc, Animation(-1))
            party().forEach { sendMessage(it, "The creature shifts, and one of its many eyes opens.") }
            return true
        }
        val all = party()
        if (all.isEmpty()) return true
        if (shotAt == 0) shotAt = now + RandomFunction.random(5, 16)
        if (now >= shotAt) { shotAt = now + RandomFunction.random(5, 36); shoot(all.random()) }
        return true
    }

    fun shoot(t: Player) {
        animate(npc, Bosses.anim(14916))
        val at = t.location
        Projectile.create(npc.location, at, Dg.spot(2849), 35, 30, 41, 81, 15, 0).send()
        val around = (-1..1).flatMap { x -> (-1..1).map { y -> at.transform(x, y, 0) } }
        runWorldTask(1) { if (npc.isActive) for (l in around) if (l != at) Projectile.create(at, l, Dg.spot(2851), 35, 0, 26, 40, 16, 0).send() }
        runWorldTask(2) {
            if (!npc.isActive) return@runWorldTask
            for (l in around) if (l != at) sendGraphics(Bosses.gfx(2852), l)
            for (p in party()) if (p.location in around && !p.hasProtectionPrayer(CombatStyle.RANGE))
                p.impactHandler.manualHit(npc, WarpedBosses.share(max(CombatStyle.MAGIC, p), 25, 100), HitsplatType.NORMAL)
        }
    }

    override fun ends(): Boolean = false
}

/**
 * Kal'Ger the Warmonger (wiki): damage to him is capped at 500. "NOW IT'S YOUR TURN!" and he leaps to the party and
 * fights in melee; hurt enough, he takes his weapons from the walls in turn, healing a little each time: his primal
 * longsword, his celestial staff across the room (magic), his primal 2h sword, his sagittarian shortbow (ranged) and,
 * last, his primal maul, with which he hits hardest and steals a player's Piety or Turmoil ("Your gods can't help
 * you now!"). His hits go through protection prayers in part; each one a prayer stops angers him, and at ten
 * ("ENOUGH!") he turns the prayer off and hits for nearly all a player's life points. A warped sphere across the lava
 * teleports players to his side. Left alone too long he shouts "You dare hide from me? BURN!" and throws everyone into
 * the lava; whoever stands under him is smashed by his leap; dying ("Impossible!") he strikes all near him for close to
 * their life points. The fan server's: his forms 15 ids apart; the fly tiles, the weapons' and the sphere's; healing
 * 15% at each weapon; his hits through prayer at 60% (30% with the 2h, whole once he has stolen an effect); the lava
 * pull after 35 ticks without a swing, six ticks of 33 to 87 and then beside him again; the smash on all within five
 * tiles; his death blow within eight, two ticks after. Ours: a weapon each sixth of his life points (theirs each fifth,
 * the maul at his death); the smash for 75% to 100% of his max hit; the death blow 70% to 95% of life points; anger
 * lost one a hit he lands on one not praying; the prayers off 3 ticks. 2011's life points are ten to our hitpoint, so
 * the cap is 50, the lava 3 to 8 a tick and the sphere's touch 10.
 */
class KalGer(npc: DungeonMonster) : BossFight(npc) {
    private val forms: List<CombatSwingHandler> = listOf(
        MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14392))),
        MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14416))),
        MultiSwingHandler(SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14996), Bosses.gfx(2874), Bosses.gfx(2873), Bosses.shot(2875))),
        MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14450))),
        MultiSwingHandler(SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(14537), Bosses.gfx(2885), null, Bosses.shot(2886))),
        MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14963))),
    )
    override val handler: CombatSwingHandler get() = forms[form - 1]
    private val step = ((Dg.id634(npc.id) ?: FIRST) - FIRST) % 15
    /** 1 unarmed, then longsword, staff, 2h sword, shortbow, maul. */
    var form = 1; private set
    /** The form he is taking up and the ticks into it, or -1. */
    private var next = 1
    var swap = 0; private set
    private var idle = 0
    var pull = 0; private set
    private val pulled = ArrayList<Player>()
    var anger = 0; private set
    var stolen = false; private set
    var sphere: DungeonMonster? = null; private set
    private val noPrayer = HashMap<Player, Int>()

    override fun spawned() {
        npc.sendChat("NOW IT'S YOUR TURN!")
        sphere = DungeonMonster(Dg.npc634(SPHERE), dungeon.map.tile(npc.room, 11, 12), dungeon, npc.room).also {
            it.init(); it.setAggressive(false); it.setWalkRadius(5)
        }
    }

    override fun hit(state: BattleState) {
        if (swap >= 0) { state.neutralizeHits(); return }
        if (state.estimatedHit > CAP) state.estimatedHit = CAP
        if (state.secondaryHit > CAP) state.secondaryHit = CAP
        if (form == 6) return
        val at = npc.skills.maximumLifepoints * (6 - form) / 6
        val lp = npc.skills.lifepoints
        if (lp - state.estimatedHit - maxOf(0, state.secondaryHit) >= at) return
        state.estimatedHit = maxOf(0, lp - at); state.secondaryHit = -1
        next = form + 1; swap = 0
    }

    override fun formatHit(state: BattleState, hit: Double): Double {
        idle = 0
        val p = state.victim as? Player ?: return hit
        val style = state.style ?: return hit
        if (!p.hasProtectionPrayer(style)) { if (hit > 0 && anger > 0) anger--; return hit }
        val kept = if (style == CombatStyle.MELEE && stolen) 1.0 else if (style == CombatStyle.MELEE && form == 4) 0.3 else 0.6
        anger++
        if (anger == 8) npc.sendChat("GRRRR!")
        if (anger >= 10) {
            anger = 0
            npc.sendChat("ENOUGH!")
            sendMessage(p, "You have been injured and cannot use protective prayers.")
            noPrayer[p] = getWorldTicks() + 3
            return maxOf(0, p.skills.lifepoints - 1).toDouble()
        }
        return state.estimatedHit * kept
    }

    override fun tick(): Boolean {
        FurnishedBosses.keepPrayersOff(noPrayer)
        sphereStep()
        if (swap >= 0) { if (party().isNotEmpty()) swapStep(); stopFighting(); return true }
        if (pull > 0) { pullStep(); return true }
        if (form != 3 && form != 5 && OccultBosses.under(this).isNotEmpty() && getWorldTicks() % 4 == 0) { smash(); return true }
        if (npc.inCombat() || party().isNotEmpty()) if (++idle >= 35) startPull()
        return false
    }

    private fun swapStep() {
        when (++swap) {
            1 -> { if (next > 1) heal(npc, npc.skills.maximumLifepoints * 15 / 100); animate(npc, Bosses.anim(14995)); npc.graphics(Bosses.gfx(2870)) }
            3 -> FLY[next - 1]?.let { (x, y) -> npc.properties.teleportLocation = WarpedBosses.sized(this, x, y) }
            5 -> if (next == 1) swap = 12 else weapon()?.let { forceWalk(npc, it.location, "smart") }
            7 -> { weapon()?.let { npc.faceLocation(it.location) }; animate(npc, Bosses.anim(15027)) }
            9 -> animate(npc, Bosses.anim(14922 + next))
            10 -> {
                weapon()?.let { SceneryBuilder.remove(it) }
                npc.transformWithHpCarryover(Dg.npc634(FIRST + 15 * (next - 1) + step))
                form = next
            }
            13 -> {
                swap = -1; idle = 0
                if (form == 6) steal()
                sphereTo(form - 1)
                if (npc.isAggressive) party().randomOrNull()?.let { npc.attack(it) }
            }
        }
    }

    /** The weapon he goes for, on its wall. */
    fun weapon(): Scenery? = weaponOf(next)

    /** Form [f]'s weapon where it stands in the room, if still there (by id: other locs share its tile). */
    fun weaponOf(f: Int): Scenery? {
        val id = WEAPONS[f - 1]?.let { Dg.loc(it) } ?: return null
        val b = dungeon.map.roomBase(npc.room)
        return (0 until 16).firstNotNullOfOrNull { x -> (0 until 16).firstNotNullOfOrNull { y ->
            RegionManager.getObject(b.x + x, b.y + y, 0, id)?.takeIf { it.location.x == b.x + x && it.location.y == b.y + y }
        } }
    }

    private fun steal() {
        npc.sendChat("Your gods can't help you now!")
        for (p in party()) {
            val piety = p.prayer.get(PrayerType.PIETY)
            if (!piety && !p.prayer.get(PrayerType.TURMOIL)) continue
            sendMessage(p, "The Warmonger steals your ${if (piety) "Piety" else "Turmoil"} effects!")
            stolen = true
        }
    }

    fun startPull() {
        idle = 0; pull = 1
        npc.sendChat("You dare hide from me? BURN!")
        animate(npc, Bosses.anim(14996))
        stopFighting()
    }

    private fun pullStep() {
        // the throw is timed in client cycles: it lands later in ticks on a fast clock (step 5 at 600 ms, 15 at 100 ms),
        // and the burn and the release beside him wait for it, or its landing put them back in the lava
        val land = 3 + cyclesToTicks(THROW)
        when (++pull) {
            2 -> {
                pulled.clear(); pulled += party()
                val lava = dungeon.map.tile(npc.room, 9, 8)
                for (p in pulled) {
                    forceMove(p, p.location, lava, 0, THROW, null, Dg.seq(14388))
                    registerTimer(p, spawnTimer<Frozen>(land + 3, true))
                }
            }
            in land until land + 6 -> for (p in pulled) if (p.isActive && dungeon.map.roomAt(p.location) == npc.room) {
                if (RandomFunction.random(5) == 0) p.sendChat("Ow!")
                if (pull == land + 4) animate(npc, Bosses.anim(14996))
                p.impactHandler.manualHit(npc, RandomFunction.random(3, 9), HitsplatType.NORMAL)
            }
            land + 6 -> {
                val by = FurnishedBosses.free(this).filter { Bosses.gap(npc, it) == 1 }
                for (p in pulled) if (p.isActive) by.randomOrNull()?.let { p.properties.teleportLocation = it }
                pulled.clear(); pull = 0
                if (npc.isAggressive) party().randomOrNull()?.let { npc.attack(it) }
            }
        }
    }

    private fun smash() {
        animate(npc, Bosses.anim(14968)); npc.graphics(Bosses.gfx(2867))
        val c = npc.centerLocation
        for (p in party()) if (AbandonedBosses.near(p.location, c, 5)) p.impactHandler.manualHit(npc, WarpedBosses.share(max(CombatStyle.MELEE, p), 75, 100), HitsplatType.NORMAL)
    }

    /** The sphere at its tile for [stage] (the form he took, less one): it sends who touches it to the tiles past the lava. */
    private fun sphereTo(stage: Int) {
        val s = sphere ?: return
        val (x, y) = ORB[stage] ?: return
        val l = dungeon.map.tile(npc.room, x, y)
        s.properties.spawnLocation = l
        s.properties.teleportLocation = l
    }

    private fun sphereStep() {
        val s = sphere?.takeIf { it.isActive } ?: return
        val (x, y) = SENDS[form - 1]?.takeIf { swap < 0 } ?: return
        for (p in party()) if (p.location == s.location) {
            p.impactHandler.manualHit(s, 10, HitsplatType.NORMAL)
            p.graphics(Bosses.gfx(2870))
            p.properties.teleportLocation = dungeon.map.tile(npc.room, x, y)
        }
    }

    override fun died() {
        sphere?.takeIf { it.isActive }?.let { poofClear(it) }
        npc.sendChat("Impossible!")
        npc.graphics(Bosses.gfx(2754))
        val c = npc.centerLocation
        for (p in party()) runWorldTask(2) {
            if (p.isActive && AbandonedBosses.near(p.location, c, 8)) p.impactHandler.manualHit(npc, WarpedBosses.share(p.skills.lifepoints, 70, 95), HitsplatType.NORMAL)
        }
    }

    companion object {
        const val FIRST = 12752
        const val SPHERE = 12842
        const val CAP = 50
        /** The throw into the lava, in client cycles. */
        const val THROW = 60
        /** Where he flies to take each form (null: he stays). */
        val FLY = listOf(4 to 2, null, 10 to 10, 10 to 2, 5 to 10, 5 to 3)
        /** Each form's weapon on the walls (634's): none, longsword, staff, 2h sword, shortbow, maul. */
        val WEAPONS = listOf(null, 56057, 56054, 56056, 56055, 56053)
        /** The sphere's tile and where it sends a player, each form (null: it waits). */
        val ORB = listOf(null, null, 13 to 4, 11 to 12, 3 to 4, 3 to 12)
        val SENDS = listOf(null, null, 6 to 11, 10 to 4, 10 to 11, 10 to 4)
    }
}

/** The Warped boss rooms' own locs: Blink's sunken pillars. */
class WarpedBossListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        on(Blink.SUNKEN.map { Dg.loc(it) }.toIntArray(), IntType.SCENERY, "raise") { p, node ->
            val b = Dungeon.of(p)?.bossMonster?.fight as? Blink
            if (b == null) sendMessage(p, "The mechanism doesn't respond.") else b.raise(p, node as Scenery)
            true
        }
    }
}
