package content.minigame.dungeoneering

import content.minigame.dungeoneering.Summoning.Family
import content.skill.prayer.AncientCurses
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
import core.game.node.entity.impl.Animator
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.api.utils.PlayerCamera
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.ItemConfigParser
import core.game.system.timer.impl.Frozen
import core.game.world.map.Direction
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
    private var kapowAt = -1
    /** Whether his "Kapow!" is on its way: only out of his sight is one safe from it. */
    val warning: Boolean get() = getWorldTicks() < kapowAt
    /** The tiles still before him on the line he shows himself on, in the order he runs over them, or none while he is out of sight. */
    fun ahead(): List<Location> = if (!rushing || pass < STANDS) emptyList() else (0..11).map { at(it) }.let { l -> l.drop(l.indexOf(npc.location) + 1) }
    fun warn() {
        done.merge(Move.KAPOW, 1, Int::plus)
        npc.sendChat("H..here it comes!")
        animate(npc, Bosses.anim(14954), true)
        busy(WARNING + npc.properties.attackSpeed, target())
        kapowAt = getWorldTicks() + WARNING + 1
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
    fun hidden(p: Player) = hidden(p.location)
    fun hidden(l: Location) = l != npc.location && !CombatSwingHandler.isProjectileClipped(npc.location, l, false) || ALCOVES.any { (x, y) -> dungeon.map.tile(npc.room, x, y) == l }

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
 * Warped Gulega, as the game had it from 28 November 2011 ("the warped gulega's special attack now takes slightly longer
 * before it hits the player") to 2012: the wiki's revisions of those years, Tip.It (2010-11), RSBandB (2011-10), RuneHQ, a
 * live-game bot of 2011 to 2013 and Jagex's files of 2010, 2011 and 2013.
 *
 * It reaches its whole room and stays where it is while it fights ("it doesn't move much"), an attack every five ticks
 * (Jagex's npc parameter 14), each at everyone there, their familiars too ("as if they were players"): its arms strike the
 * floor and a pair of tentacles comes up under each (melee, without warning), a yellow orb (magic) or a brown bolt (ranged),
 * with time to change prayers for those two; each prayer stops its own whole. Or its arms strike the floor for the special, at
 * whom it faces: four pairs of tentacles come up two tiles off at the corners, go down, four more one tile off, and one pair on
 * the spot. Whoever stands there still, whatever they pray, is left with one life point; a step away is enough. Vengeance answers it.
 * Players' damage to it is halved; familiars', Vengeance's (700 or more back from the special in 2011-10) and poison's isn't.
 *
 * When each pair shows is 634's effect 2878: 42 cycles under the floor and gone by 102, so with two ticks between them one comes
 * up as the last goes down; it is of a piece with the strike in 15004, at 30 cycles, as is 2877, the floor breaking up about it
 * then (the bot's author saw 2877 on it). The fan server's: one attack in four each, the two ticks, six from the strike to the
 * hit, seven to the next attack, three to the orb's and the bolt's hits, and which of 15001 and 15007 is which. Ours: that the
 * melee misses who is off their tile a tick on, that it turns to anyone at random for the special, and 2877 at both strikes.
 */
class WarpedGulega(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { MELEE, MAGIC, RANGED, SPECIAL }
    /** How often it has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    /** Its highest hit, in any style. */
    val most = MOST[OccultBosses.step(npc.id, FIRST)]
    /** Where the tentacles are closing in. */
    var trap: Location? = null; private set
    /** Who its tentacles caught (the Daemonheim task "Gulega-d to Rest" is its kill solo without). */
    private val caught = HashSet<Player>()
    private val greeted = HashSet<Player>()
    /** Whom it turns to next. */
    private var mark: Player? = null
    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    override val handler = object : MultiSwingHandler(SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(15007))) {
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? =
            if (dungeon.map.roomAt(victim.location) == npc.room) isAttackable(entity, victim) else InteractionType.NO_INTERACT

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            npc.properties.combatPulse.setNextAttack(start(Move.values().random(), victim as? Player))
            npc.properties.combatPulse.setCombatFlags(victim)
            return -1 // in a swing's place
        }
    }

    override fun spawned() {
        // a monster's five tiles, from every side of it: they count from its south-west corner
        npc.aggressiveHandler?.radius = 5 + npc.size() - 1
    }

    override fun hit(state: BattleState) {
        if (state.attacker is Familiar) return
        // the swing capped the hit at its life points left (CombatSwingHandler.capAtSwing): a capped hit keeps at least
        // 1, or at its last life point every hit halved to 0 and it never died
        val capped = state.estimatedHit > 0 && state.estimatedHit >= npc.skills.lifepoints
        state.estimatedHit = if (capped) maxOf(1, state.estimatedHit / 2) else state.estimatedHit / 2
        if (state.secondaryHit > 0) state.secondaryHit = state.secondaryHit / 2
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val acts = due.filter { now >= it.first }
        due.removeAll(acts)
        acts.forEach { it.second() }
        greet()
        // its fight turns it only to the one it is at
        mark?.let { if (it in party() && target() != null && target() !== it) npc.properties.combatPulse.attack(it) }
        mark = null
        return false
    }

    /** The Gorajo know it: each fighter's familiar has a word as it first meets it. */
    private fun greet() {
        for (p in party()) {
            if (p in greeted) continue
            val f = p.familiarManager.familiar ?: continue
            val line = LINES[DgFamiliars.of(p)?.first] ?: continue
            if (dungeon.map.roomAt(f.location) != npc.room) continue
            greeted += p
            f.sendChat(line)
        }
    }

    /** Everyone in its room, the party's familiars too. */
    private fun everyone(): List<Entity> = party().flatMap { p -> listOfNotNull(p, p.familiarManager.familiar) }.filter(::here)
    private fun here(e: Entity) = e.isActive && e.skills.lifepoints > 0 && dungeon.map.roomAt(e.location) == npc.room

    /** Begins [move], the special at [facing]; the ticks to its next attack. */
    fun start(move: Move, facing: Player?): Int {
        done.merge(move, 1, Int::plus)
        // every attack animation of Jagex's roars, with recordings our client can't play: a stand-in's (MonsterSounds)
        MonsterSounds.audio(npc.name, 0)?.let { playGlobalAudio(npc.location, it.id) }
        when (move) {
            Move.MELEE -> {
                slam()
                val tiles = everyone().associateWith { it.location }
                tiles.values.distinct().forEach { sendGraphics(Bosses.gfx(2878), it) }
                after(1) {
                    for ((e, l) in tiles) if (here(e) && e.location == l) {
                        val hit = blow(e, CombatStyle.MELEE)
                        after(1) { if (here(e)) land(e, hit, CombatStyle.MELEE) }
                    }
                }
            }
            Move.MAGIC -> { act(15007); shoot(2880, 150, 75, 2881, CombatStyle.MAGIC) }
            Move.RANGED -> { act(15001); npc.graphics(Bosses.gfx(2882)); shoot(2883, 75, 25, 2884, CombatStyle.RANGE) }
            Move.SPECIAL -> {
                tentacles((party().randomOrNull() ?: facing) ?: return npc.properties.attackSpeed)
                return REST
            }
        }
        return npc.properties.attackSpeed
    }

    /** 634's animation [id], that its blocks do not cut short. */
    private fun act(id: Int) = npc.animator.forceAnimation(Animation(Dg.seq(id), Animator.Priority.HIGH))
    private fun slam() { act(15004); npc.graphics(Bosses.gfx(2877)) }

    /** Shot [id] at everyone, from height [from] to [to], bursting in [burst] as it lands: a prayer raised by then counts. */
    private fun shoot(id: Int, from: Int, to: Int, burst: Int, style: CombatStyle) {
        for (e in everyone()) {
            Projectile.create(npc, e, Dg.spot(id), from, to, 30, FLIES * 30 - 5, 5).send()
            after(FLIES) {
                if (!here(e)) return@after
                e.graphics(Bosses.gfx(burst))
                land(e, blow(e, style), style)
            }
        }
    }

    /** What an attack of [style] does to [e], none through its prayer. */
    private fun blow(e: Entity, style: CombatStyle): Int {
        val hit = if (style.swingHandler.isAccurateImpact(npc, e, style)) CombatSwingHandler.rollHit(most) else 0
        if (e !is Player || !e.hasProtectionPrayer(style)) return hit
        AncientCurses.deflect(e, npc, style, hit)
        return 0
    }

    /** A hit of its lands on [e], one that Vengeance and a ring of recoil answer. */
    private fun land(e: Entity, hit: Int, style: CombatStyle) {
        val state = BattleState(npc, e).also { it.style = style; it.estimatedHit = hit }
        animate(e, e.properties.defenceAnimation)
        e.impactHandler.handleImpact(npc, hit, style, state)
        e.onImpact(npc, state)
    }

    /** Its arms strike the floor: the tentacles close in on where [p] stands. */
    fun tentacles(p: Player) {
        mark = p
        slam()
        val c = p.location
        trap = c
        ring(c, 2)
        after(CLOSES) { ring(c, 1) }
        after(2 * CLOSES) { sendGraphics(Bosses.gfx(2878), c) }
        after(CATCHES) {
            trap = null
            for (e in everyone()) if (e.location == c) {
                if (e is Player) caught += e
                land(e, e.skills.lifepoints - 1, CombatStyle.MELEE)
            }
        }
    }

    /** A pair of tentacles at each corner of the square [k] tiles about [c], but where the room's walls are ("only two if you are near a wall"). */
    private fun ring(c: Location, k: Int) = corners(c, k).forEach { sendGraphics(Bosses.gfx(2878), it) }
    fun corners(c: Location, k: Int): List<Location> = listOf(-k to k, k to k, -k to -k, k to -k).map { (x, y) -> c.transform(x, y, 0) }
        .filter { dungeon.map.roomAt(it) == npc.room && !Bosses.blocked(it) }

    override fun dying() { due.clear(); trap = null }
    override fun died() {
        val p = dungeon.players.singleOrNull() ?: return
        if (p !in caught) DaemonheimTasks.complete(p, DaemonheimTasks.Task.GULEGA_D_TO_REST)
    }

    companion object {
        /** 634's first of its fifteen. */
        const val FIRST = 12737
        /** Ticks an orb or a bolt takes to land. */
        const val FLIES = 3
        /** Ticks between one ring of tentacles and the next, from the strike to the hit, and to its next attack. */
        const val CLOSES = 2
        const val CATCHES = 6
        const val REST = 7
        /**
         * Its highest hits by level step, a tenth of 2011's: "500+" (the wiki, 2012-10, at no level named) is where this has it at 424 to
         * 448. The old game's formula, 5 + (level + 8) * (bonus + 64) / 64, with Jagex's strength bonus at each step (npc parameters
         * 641, 643 and 965, alike) and the level the runebound behemoth's four known hits give a boss of such a combat level (ours).
         */
        val MOST = listOf(18, 23, 26, 30, 34, 37, 40, 43, 46, 50, 52, 55, 58, 60, 63)
        private val LINES = mapOf(
            Family.BLOODRAGER to "Come, brah! This Gulega's head will make a fine trophy!",
            Family.DEATHSLINGER to "It will be an honor to slay the Gulega with you, brah!",
            Family.STORMBRINGER to "My kind have incinerated Gulega for generations, naabe.")
    }
}

/**
 * Dreadnaut (floors 48 to 60), what the Warped floors made of the Rammernaut, as Jagex's files of 2010 to 2012, their pictures of 2010-10,
 * the wiki of 2010 to 2012 and players' guides have him. He walks, fights only whoever he can reach, and only what is before him ("It's best to
 * stay behind him, as he can only kill what he sees in front of him", the Smuggler). Five ticks between his attacks (Jagex's parameter
 * 14; the wiki's 6 of 2010 is an estimate, and its table of 2016 has 5):
 * - His maul, flat into the ground. Protect from Melee only softens it (Tip.It, RuneHQ). Goo bursts from under it over everyone else before
 *   him, as a ranged attack (Tip.It; Jagex's parameter 643 gives him a ranged strength near his melee's). Whoever it hurts may stand in
 *   a puddle of it then, that burns and drains Prayer (wiki, 2012-08).
 * - His shield's eye: a red beam at one, through prayer, that keeps protection prayers and deflect curses off for five seconds.
 * Kept out of reach long enough he shouts "You can't run forever!" and screams at everyone before him, however far, and each loses a Magic level for
 * every ten life points of the old game it hurts (wiki, 2010-11 to 2012-01: "10% of whatever amount of damage"), one of ours. The scream is
 * his own (634's 14980 with 2863, and 2864 on whom it reaches); then it all starts over.
 * Now and then two brutes stand by him as the party comes in and wonder aloud what became of him, till he kills both with one blow.
 * The Blaster ring's snare does not hold him (Tip.It); binding spells do.
 * A fan server's: one attack in five the beam; prayer leaves 60%; the goo reaches two tiles about his target; the puddles last 50 ticks and every second
 * tick take up to a quarter of the life points of whoever stands in one; 25 ticks out of reach till he shouts. Ours: three prayer points
 * a time in a puddle, Protect from Missiles softening goo and scream as the other does the maul, how often the brutes come, and the numbers
 * at every level but 173.
 */
class Dreadnaut(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { MAUL, BEAM, SCREAM }
    /** How often he has done each, and how many his goo has flown at. */
    val done = EnumMap<Move, Int>(Move::class.java)
    var splashed = 0; private set
    private val level = npc.definition.combatLevel
    /** His most with maul and beam, and with goo and scream. */
    val most = most(level, 66 + (level - FIRST_LEVEL) * 4 / 500.0)
    val mostRanged = most(level, 55 + (level - FIRST_LEVEL) * 15 / 500.0)

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14973), Bosses.gfx(2856))) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            apart = 0
            val p = victim as? Player ?: return super.swing(entity, victim, state)
            if (RandomFunction.random(BEAM_IN) == 0) {
                // in the swing's place, here: by his own tick he has always swung
                npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
                npc.properties.combatPulse.setCombatFlags(p)
                beam(p)
                return -1
            }
            done.merge(Move.MAUL, 1, Int::plus)
            goo(p)
            return super.swing(entity, victim, state)
        }

        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            if (victim is Player && state != null) puddle(victim, state.estimatedHit > 0)
        }
    }

    /** Whose protection prayers are off, and till when. */
    val noProtection = HashMap<Player, Int>()
    /** Each puddle's tile and the tick it dries. */
    val puddles = HashMap<Location, Int>()
    /** For how many ticks his target has kept him from attacking. */
    private var apart = 0
    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }
    /** When his scream is over, and whom he goes on fighting. */
    private var busyUntil = 0
    private var foe: Player? = null

    /** The brutes who talk to him, while they live, and how many ticks they have. */
    val brutes = ArrayList<DungeonMonster>()
    private var talk = 0

    override fun spawned() {
        npc.aggressiveHandler?.radius = 16 // the whole room: a monster measures from its south-west corner
        if (RandomFunction.random(BRUTES_IN) == 0) callBrutes()
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val acts = due.filter { now >= it.first }
        due.removeAll(acts)
        acts.forEach { it.second() }
        keepProtectionOff(now)
        burn(now)
        if (brutes.isNotEmpty()) { talkedTo(); return true }
        if (busyUntil > 0) {
            stopFighting(); npc.walkingQueue.reset()
            if (now < busyUntil) return true
            busyUntil = 0
            npc.properties.isRetaliating = true
            foe?.takeIf { it in party() }?.let { npc.attack(it) }
            foe = null
        }
        val t = target()?.takeIf { it in party() } ?: return false
        if (!inMelee(t) && ++apart >= PATIENCE) { scream(t); return true }
        return false
    }

    /** Whether [p] is on the side of him that [t], whom he faces, is on. */
    fun before(p: Entity, t: Entity): Boolean {
        return p === t || before(p.location, t.location)
    }
    fun before(l: Location, t: Location): Boolean {
        fun x(l: Location) = 2 * (l.x - npc.location.x) + 1 - npc.size()
        fun y(l: Location) = 2 * (l.y - npc.location.y) + 1 - npc.size()
        return x(l) * x(t) + y(l) * y(t) > 0
    }

    /** The goo from under his maul, at everyone else before him within two tiles of [t]. */
    private fun goo(t: Player) {
        for (p in party()) {
            if (p === t || !AbandonedBosses.near(p.location, t.location, 2) || !before(p, t)) continue
            splashed++
            Projectile.create(npc, p, Dg.spot(2857), 10, 30, 30, 60).send()
            after(2) { if (p in party()) puddle(p, ranged(p) > 0) }
        }
    }

    /** A ranged hit of his on [p] that is no swing; what it took. */
    private fun ranged(p: Player): Int {
        var hit = if (CombatStyle.RANGE.swingHandler.isAccurateImpact(npc, p, CombatStyle.RANGE)) CombatSwingHandler.rollHit(mostRanged) else 0
        if (p.hasProtectionPrayer(CombatStyle.RANGE)) hit = (hit * PRAYED).toInt()
        hit = minOf(hit, p.skills.lifepoints)
        p.animate(p.properties.defenceAnimation)
        p.impactHandler.handleImpact(npc, hit, CombatStyle.RANGE)
        return hit
    }

    /** A puddle where [p] stands if the blow [hurt]; else the goo only splashes on them. */
    private fun puddle(p: Player, hurt: Boolean) {
        if (!hurt) { p.graphics(Bosses.gfx(2858)); return }
        if (p.location !in puddles) sendGraphics(Bosses.gfx(2859), p.location)
        puddles[p.location] = getWorldTicks() + PUDDLE
    }

    private fun burn(now: Int) {
        puddles.values.removeIf { now >= it }
        for ((l, until) in puddles) {
            val age = PUDDLE - (until - now)
            if (age > 0 && age % BUBBLES == 0) sendGraphics(Bosses.gfx(2859), l)
            if (age == 0 || age % 2 != 0) continue
            for (p in party()) if (p.location == l) {
                p.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, p.skills.lifepoints / 4)), HitsplatType.NORMAL)
                p.skills.decrementPrayerPoints(PRAYER_DRAIN)
            }
        }
    }

    /** His shield's eye, at [t]. */
    fun beam(t: Player) {
        done.merge(Move.BEAM, 1, Int::plus)
        animate(npc, Bosses.anim(14982), true); npc.graphics(Bosses.gfx(2865))
        after(2) {
            if (t !in party()) return@after
            t.graphics(Bosses.gfx(2866))
            sendMessage(t, INJURED)
            noProtection[t] = getWorldTicks() + NO_PROTECTION
            keepProtectionOff(getWorldTicks())
            t.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
        }
    }

    private fun keepProtectionOff(now: Int) {
        noProtection.values.removeIf { now >= it }
        for (p in noProtection.keys) Ballak.PROTECTION.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }
    }

    /** At everyone before him he sees, for [t] who keeps away. */
    fun scream(t: Player) {
        done.merge(Move.SCREAM, 1, Int::plus)
        apart = 0
        foe = t; busyUntil = getWorldTicks() + SCREAMS
        npc.properties.isRetaliating = false // a hit does not get him going sooner
        stopFighting(); npc.walkingQueue.reset()
        npc.face(t)
        npc.sendChat("You can't run forever!")
        animate(npc, Bosses.anim(14980), true); npc.graphics(Graphics(SCREAM))
        after(2) {
            for (p in party()) {
                if (!before(p, t) || !CombatSwingHandler.isProjectileClipped(npc, p, false)) continue
                p.graphics(Graphics(SCREAMED_AT))
                val hit = ranged(p)
                if (hit > 0) p.skills.updateLevel(Skills.MAGIC, -hit, 0)
            }
        }
    }

    /** Two brutes beside him, on whichever sides have room. */
    fun callBrutes() {
        if (brutes.isNotEmpty()) return
        val s = npc.size()
        val spots = SIDES.map { (x, y) -> npc.location.transform(x, y, 0) }
            .filter { l -> (0 until s * s).all { i -> l.transform(i % s, i / s, 0).let { !Bosses.beset(it) && dungeon.map.roomAt(it) == npc.room } } }
        val at = listOfNotNull(spots.firstOrNull(), spots.firstOrNull { l -> maxOf(kotlin.math.abs(l.x - spots[0].x), kotlin.math.abs(l.y - spots[0].y)) >= s })
        if (at.size < 2) return
        talk = 0
        for ((i, l) in at.withIndex()) brutes += DungeonMonster(Dg.npc634(BRUTE + i), l, dungeon, npc.room).also {
            it.summoned = true
            it.init()
            it.isAggressive = false; it.isWalks = false; it.setNeverWalks(true)
            it.face(npc)
        }
        npc.isWalks = false
        npc.properties.isRetaliating = false
    }

    /** What the brutes say, from when someone comes in; then he turns on them. */
    private fun talkedTo() {
        stopFighting(); npc.walkingQueue.reset()
        if (talk == 0 && party().isEmpty()) return
        val line = SAID.indexOfFirst { it.first == talk }
        if (line >= 0) brutes[line % 2].sendChat(SAID[line].second)
        if (talk++ == ENOUGH) killBrutes()
    }

    /** One blow for both, 1,170 of the old life points each; their bones stay. */
    fun killBrutes() {
        val both = brutes.toList()
        if (both.isEmpty()) return
        brutes.clear()
        npc.face(both[0])
        animate(npc, Bosses.anim(14973), true); npc.graphics(Bosses.gfx(2856))
        if (foe == null && npc.isAggressive) foe = party().randomOrNull()
        busyUntil = getWorldTicks() + npc.properties.attackSpeed
        npc.isWalks = true
        after(1) {
            for (b in both) if (b.isActive) {
                b.impactHandler.manualHit(npc, BRUTE_LIFE, HitsplatType.NORMAL)
                DungeonDrops.place(DungeonDrops.id("Bones"), 1, b.location)
            }
        }
    }

    /** Whoever strikes him cuts the brutes short. */
    override fun hit(state: BattleState) { if (brutes.isNotEmpty()) { foe = state.attacker as? Player; killBrutes() } }

    override fun formatHit(state: BattleState, hit: Double): Double = WarpedBosses.through(state, hit, CombatStyle.MELEE, PRAYED)

    override fun left(p: Player) { noProtection.remove(p) }

    override fun died() {
        due.clear(); noProtection.clear(); puddles.clear()
        brutes.forEach { it.clear() }
        brutes.clear()
    }

    companion object {
        private const val BEAM_IN = 5
        /** What a protection prayer lets through. */
        const val PRAYED = 0.6
        /** Five seconds (wiki, 2010-11 to 2012-11). */
        const val NO_PROTECTION = 8
        private const val INJURED = "You have been injured and are unable to use protection prayers."
        const val PUDDLE = 50
        /** How long 15025, the puddle's bubbling, lasts. */
        private const val BUBBLES = 3
        const val PRAYER_DRAIN = 3.0
        /** How long he lets himself be kept off before he shouts. */
        const val PATIENCE = 25
        /** As long as 14980 and 2863 last. */
        private const val SCREAMS = 3
        /** 634's effects 2863 and 2864 (the cache tool's DREADNAUT_SPOTS_634). */
        const val SCREAM = 3680
        const val SCREAMED_AT = 3681
        /** 634's two brutes, without an Attack option. */
        const val BRUTE = 12863
        const val BRUTE_LIFE = 117
        private const val BRUTES_IN = 4
        /** Where they may stand, from him: before him first. */
        private val SIDES = listOf(-1 to -2, 1 to -2, -2 to 0, 2 to 0, -1 to 2, 1 to 2)
        /** Their words and when, each as long as its voice file (Jagex's 3040, 3037, 3047 and 3008); and when he has had enough. */
        private val SAID = listOf(1 to "Sir? What happened here?", 5 to "Something wrong, he not right.", 9 to "He still our commander!", 13 to "Not anymore. He warped and messed up now.")
        const val ENOUGH = 19

        private const val FIRST_LEVEL = 102
        /**
         * His most by combat level: 22 at 173 (219 of the old life points, read off him with Monster Examine on 2010-11-26). The others,
         * ours: his strength [bonus] at each level (Jagex's parameters 641 and 643, straight lines) with a Strength that grows as Blink's does.
         */
        private fun most(level: Int, bonus: Double): Int = ((51 + level * 0.325) * (bonus + 64) / 640).roundToInt()
    }
}

/**
 * Hope devourer (floors 51 to 60), as Jagex's files of 2010 to 2012, the wiki of 2010-11 to 2012-11, players' guides and two bots of the live
 * game (2011 to 2013) have it: a behemoth that feeds on prayers. It fights by melee, four ticks between its attacks (Jagex's parameter 14 and
 * the wiki's of 2016; the wiki's 5 of 2011 names no source):
 * - Its tusks, that Protect from Melee stops whole.
 * - A knock-back through prayer, "stunning the player", that lowers Defence.
 * - Its roar: "Grrrroooooaarr...", and only then its breath, at everyone in the room who still prays against a style, through that prayer. It heals
 *   by what it takes, keeps protection prayers and deflect curses off for a while and grows stronger ("it will heal somewhat, power up",
 *   2010-12). Whoever stops praying in time is left alone, whatever else they pray.
 * - A stomp on whoever is under it, through prayer.
 * Beside them its aura: the same small hit on everyone in the room every 12 seconds, whatever they pray, and a combat stat drained, Magic
 * too; Protect from Magic keeps the stat (2012-03: "Stat leech can be avoided"). It can't walk over players, so one of the party can stand in its way.
 * It keeps to one player while they fight it, and turns to another who does when they stop, sooner to one who doesn't pray against melee
 * (2011-09, 2012-06). Binding spells hold it. The wall that once hid players from it was mended on 2011-03-15 (Jagex's map files); our room is the later.
 * From the wiki of 2022: the words, the message and the four ticks from the shout to the hit. A fan server's: a roar one attack in ten, from any
 * distance, eight ticks to its next attack, and the breath two ticks after the shout; one other attack in five the knock-back, two tiles; both at 85% to
 * 100% of its most; prayers off for eight ticks; the aura's 20 ticks and its 1% to 6% of one stat at random. Ours: one Defence level a knock-back (the
 * wiki's of 2016, and the Rammernaut's of 2012), held for as long as Jagex's animation of the fall, [GROWS], and the numbers of each level.
 */
class HopeDevourer(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { MELEE, KNOCK_BACK, ROAR, STOMP }
    /** How often it has done each, and how often its roar has fed it. */
    val done = EnumMap<Move, Int>(Move::class.java)
    var fed = 0; private set
    private val step = OccultBosses.step(npc.id, FIRST)
    /** Its highest hit, as it is now, and what its aura takes, the same all fight. */
    val most get() = MOST[step] * (100 + GROWS * minOf(fed, GROWTHS)) / 100
    val aura = AURA[step]

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14457))) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val p = victim as? Player
            val under = OccultBosses.under(this@HopeDevourer)
            val move = when {
                under.isNotEmpty() -> Move.STOMP
                RandomFunction.random(ROAR_IN) == 0 -> Move.ROAR
                p != null && RandomFunction.random(KNOCK_IN) == 0 -> Move.KNOCK_BACK
                else -> Move.MELEE
            }
            if (move == Move.MELEE) { did(move); return super.swing(entity, victim, state) }
            // in the swing's place, here: by its own tick it has always swung
            npc.properties.combatPulse.setCombatFlags(victim)
            when (move) { Move.STOMP -> stomp(under); Move.ROAR -> roar(); else -> knock(p!!) }
            return -1
        }
    }

    /** Whose protection prayers are off, and till when. */
    val noProtection = HashMap<Player, Int>()
    /** When each player last struck it. */
    private val struck = HashMap<Player, Int>()
    /** Whom it fights, and since when. */
    private var foe: Player? = null
    private var since = 0
    /** When its next attack is due, when its roar is over, and when its aura is due. */
    private var readyAt = 0
    private var roarsUntil = 0
    var auraAt = 0; private set
    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    /** It has begun [move]: [ticks] to its next attack. */
    private fun did(move: Move, ticks: Int = npc.properties.attackSpeed) {
        done.merge(move, 1, Int::plus)
        readyAt = getWorldTicks() + ticks
        npc.properties.combatPulse.setNextAttack(ticks)
    }

    override fun spawned() {
        // a monster's five tiles, from every side of it: they count from its south-west corner
        npc.aggressiveHandler?.radius = 5 + npc.size() - 1
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val acts = due.filter { now >= it.first }
        due.removeAll(acts)
        acts.forEach { it.second() }
        keepProtectionOff(now)
        if (party().isEmpty()) auraAt = 0
        else if (auraAt == 0) auraAt = now + AURA_EVERY
        else if (now >= auraAt) { auraAt = now + AURA_EVERY; aura() }
        // kept from whom it fights, by another in its way or by its own roar, its fight times out: it takes them on again
        foe?.takeIf { target() == null && it in party() }?.let { npc.attack(it) }
        if (now < roarsUntil) { npc.walkingQueue.reset(); return false }
        if (now >= readyAt) OccultBosses.under(this).takeIf { it.isNotEmpty() }?.let { stomp(it) }
        turn(now)
        val t = target()?.takeIf { it in party() }
        if (t != null && now >= readyAt && !inMelee(t)) { // its turn has gone by with nobody in reach
            readyAt = now + npc.properties.attackSpeed
            if (RandomFunction.random(ROAR_IN) == 0) { npc.face(t); roar() }
        }
        block()
        return false
    }

    /** It won't step where a player stands: its next step is dropped if its footprint would take one in. */
    private fun block() {
        val next = npc.walkingQueue.queue.firstOrNull { it.x != npc.location.x || it.y != npc.location.y } ?: return
        val s = npc.size()
        if (party().any { it.location.x - next.x in 0 until s && it.location.y - next.y in 0 until s }) npc.walkingQueue.reset()
    }

    /** From one who has stopped fighting it to one who hasn't. */
    private fun turn(now: Int) {
        val t = target()
        if (t !== foe) { foe = t; since = now }
        if (t == null || now - maxOf(since, struck[t] ?: 0) < LOSES_INTEREST) return
        val others = party().filter { p -> p !== t && struck[p]?.let { now - it < LOSES_INTEREST } == true }
        val next = (others + others.filter { !it.hasProtectionPrayer(CombatStyle.MELEE) }).randomOrNull() ?: return
        npc.properties.combatPulse.attack(next)
    }

    override fun hit(state: BattleState) { (state.attacker as? Player)?.let { struck[it] = getWorldTicks() } }

    /** On everyone in its room: the hit whatever they pray, the stat but for those who pray against magic. */
    fun aura() {
        for (p in party()) {
            p.impactHandler.manualHit(npc, aura, HitsplatType.NORMAL)
            if (p.hasProtectionPrayer(CombatStyle.MAGIC)) continue
            val s = AbandonedBosses.COMBAT.random()
            p.skills.updateLevel(s, -maxOf(1, p.skills.getLevel(s) * RandomFunction.random(1, 7) / 100), 0)
            sendMessage(p, "You feel hopeless...")
        }
    }

    /** It shouts; its breath comes [BREATHES] ticks on and hurts at [EATS]. */
    fun roar() {
        did(Move.ROAR, ROARS)
        roarsUntil = getWorldTicks() + ROARS
        npc.walkingQueue.reset()
        npc.sendChat("Grrrroooooaarr...")
        after(BREATHES) { npc.animator.forceAnimation(Bosses.anim(14460)); npc.graphics(Bosses.gfx(2844)) }
        after(EATS) { eat() }
    }

    private fun prayers(p: Player) = Ballak.PROTECTION.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }

    private fun eat() {
        val most = most
        var eaten = 0
        for (p in party()) {
            if (!WarpedBosses.praying(p)) continue
            val hit = WarpedBosses.share(most, 85, 100)
            eaten += hit
            noProtection[p] = getWorldTicks() + NO_PROTECTION
            sendMessage(p, "The hope devourer consumes your prayers and becomes stronger!")
            p.graphics(Bosses.gfx(2845))
            p.impactHandler.manualHit(npc, hit, HitsplatType.NORMAL)
        }
        if (eaten == 0) return
        heal(npc, eaten)
        if (fed++ < GROWTHS) for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE))
            npc.skills.getStaticLevel(s).let { npc.skills.updateLevel(s, it * GROWS / 100, it * (100 + GROWS * GROWTHS) / 100) }
        keepProtectionOff(getWorldTicks())
    }

    private fun keepProtectionOff(now: Int) {
        noProtection.values.removeIf { now >= it }
        for (p in noProtection.keys) prayers(p).forEach { p.prayer.toggle(it) }
    }

    /** Its tusks throw [t] straight back from the side they stand at. */
    fun knock(t: Player) {
        did(Move.KNOCK_BACK)
        animate(npc, Bosses.anim(14458), true)
        after(1) {
            if (t !in party()) return@after
            val s = npc.size()
            fun off(at: Int, from: Int) = if (at < from) -1 else if (at >= from + s) 1 else 0
            val dx = off(t.location.x, npc.location.x); val dy = off(t.location.y, npc.location.y)
            var to = t.location
            for (n in 1..THROWS) to = Bosses.step(to, dx, dy)?.takeIf { dungeon.map.roomAt(it) == npc.room } ?: break
            t.walkingQueue.reset()
            t.locks.lockMovement(HELD)
            t.properties.combatPulse.delayNextAttack(HELD)
            if (to == t.location) animate(t, FLYING, true) else forceMove(t, t.location, to, 0, 30, Direction.getDirection(-dx, -dy), FLYING)
            t.skills.updateLevel(Skills.DEFENCE, -1, 0)
            t.impactHandler.manualHit(npc, WarpedBosses.share(most, 85, 100), HitsplatType.NORMAL)
        }
    }

    private fun stomp(under: List<Player>) {
        did(Move.STOMP)
        animate(npc, Bosses.anim(14459), true)
        for (p in under) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
    }

    override fun left(p: Player) { noProtection.remove(p); struck.remove(p) }
    override fun dying() { due.clear() }
    override fun died() { due.clear(); noProtection.clear(); struck.clear() }

    companion object {
        /** 634's first of its fifteen. */
        const val FIRST = 12886
        const val ROAR_IN = 10
        const val KNOCK_IN = 5
        /** Ticks from its shout to its breath, to the hit (2.4 seconds) and to its next attack; the breath's animation lasts five. */
        const val BREATHES = 2
        const val EATS = 4
        const val ROARS = 8
        /** Five seconds, as Dreadnaut's; "a short time" (wiki, 2010-11). */
        const val NO_PROTECTION = 8
        const val AURA_EVERY = 20
        /** Percent on its strength, Attack and Defence each time it feeds, and how many times. */
        const val GROWS = 5
        const val GROWTHS = 4
        const val THROWS = 2
        /** As long as 10070 lasts, the player thrown back (the fan servers' and, for the Rammernaut, a clip's). */
        const val HELD = 3
        private const val FLYING = 10070
        /** Ticks without a blow from the one it fights before it turns to another: a two-handed sword's swing and one more. */
        const val LOSES_INTEREST = 8
        /**
         * Its highest hits by level step, a tenth of 2011's: the old game's formula as for the Warped Gulega ([WarpedGulega.MOST]), with Jagex's strength
         * bonus at each step (npc parameter 641). The wiki has a knock-back of "300+" (2010-11), "up to 600 seen" (2011-08) and "easily 500+" (2011-09).
         */
        val MOST = listOf(17, 22, 26, 29, 33, 36, 39, 43, 46, 49, 52, 54, 57, 60, 64)
        /** Its aura's hit, a tenth of its highest: "about 42" (2010-11), "about 50" (2011-01), "up to 61" by its level (2011-09), of the old life points. */
        val AURA = listOf(2, 2, 3, 3, 3, 4, 4, 4, 5, 5, 5, 5, 6, 6, 6)
    }
}

/**
 * World-gorger Shukarhazh (floors 54 to 60), as Jagex's files of 2010, 2011 and 2013, the wiki of 2010 to 2012 (its best-tested account,
 * 2012-05), pictures of 2011-09 and 2012-04, Tip.It, and a live-game bot of 2011 to 2013 have him. Three famished eyes look in from the walls, the
 * mage's, the warrior's and the ranger's, and he has the same three on his body ("The creature shifts, and one of its many eyes opens").
 * - What an open eye sees by, he has no defence to at all but against crushing blows (Jagex's parameters 5 to 9: -64, and 115 to 363 once it is shut),
 *   but with all three open no hit does more than 5, with one shut no more than 15 (2011's 50 and 150); with two shut there is no cap. All three shut, he
 *   resists everything. He tells whoever hits him by how much.
 * - Eight ticks between his attacks (parameter 14): his tail, in melee, while no eye is shut; a white ball of magic, that Protect from Magic
 *   only softens, while one is (2012-05, and the wiki's since). Whoever stands under him is crushed, whatever they pray.
 * - Jagex's files have a body for each set of open eyes and an animation for each set that shuts or opens; [look] is which.
 * A fan server's: that prayer leaves 60% of his magic. Ours: his highest hits ([MOST]; "450-989" of the old life points on the wiki of 2012, no
 * level named), that he stands still over whoever is under him till he crushes them, and that he says how his hide takes it once to each fighter till an eye changes. 2012's edits that a shut eye makes him hit
 * harder in its style name no figure, and Jagex's strength bonuses are the same on all eight bodies: left out.
 */
class WorldGorger(npc: DungeonMonster) : BossFight(npc) {
    private val step = OccultBosses.step(npc.id, OPEN)
    /** How often he has attacked in each style. */
    val done = EnumMap<CombatStyle, Int>(CombatStyle::class.java)
    /** His highest hit, in either style. */
    val most = MOST[step]
    /** Whom he has told how well they hit him, and with which eyes shut. */
    private val told = HashMap<Player, Int>()
    /** The eyes shut ([bit]s) as his body last heard of it, and the tick his lids are down and he takes that look. */
    private var heard = 0
    private var lookAt = -1
    val eyes = ArrayList<DungeonMonster>()

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(Dg.seq(14892), Animator.Priority.HIGH)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(Dg.seq(14893), Animator.Priority.HIGH), Graphics(Dg.spot(2846), 100), Graphics(Dg.spot(2848), 100),
            Projectile.create(null as Entity?, null, BALL, 60, 36, 41, 0)),
    ) {
        /** His tail takes him up to his victim, his magic reaches all his room. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? = when {
            shut() == 0 -> CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            dungeon.map.roomAt(victim.location) == npc.room && isProjectileClipped(entity, victim, false) -> isAttackable(entity, victim)
            else -> InteractionType.NO_INTERACT
        }
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            if (stomp()) { npc.properties.combatPulse.setCombatFlags(victim); return -1 } // in a swing's place
            next = attacks[if (shut() == 0) 0 else 1]
            done.merge(next.style, 1, Int::plus)
            return super.swing(entity, victim, state)
        }
    }

    override fun spawned() {
        // a monster's five tiles, from every side of it: they count from its south-west corner
        npc.aggressiveHandler?.radius = 5 + npc.size() - 1
        for ((i, e) in EYES.withIndex()) {
            val at = dungeon.map.tile(npc.room, e.x, e.y)
            // the room's own wall fills the tile: with it in the way nothing, blade, arrow or spell, could be aimed at the eye. Its
            // floor stays shut to feet.
            for (shots in listOf(false, true)) RegionManager.removeClippingFlag(at, shots, WALL)
            eyes += DungeonMonster(Dg.npc634(e.first + step), at, dungeon, npc.room, boss = true).also {
                it.direction = facing(at)
                it.fight = FamishedEye(it, e.style, FIRST_BALL * (i + 1)); it.init()
            }
        }
    }

    /** The way an eye in the wall at [at] is to stand: its model looks west when it faces south. */
    private fun facing(at: Location): Direction {
        val b = dungeon.map.roomBase(npc.room)
        return when {
            at.x == b.x -> Direction.NORTH
            at.x == b.x + DungeonMap.ROOM - 1 -> Direction.SOUTH
            at.y == b.y -> Direction.WEST
            else -> Direction.EAST
        }
    }

    fun eye(style: CombatStyle?): FamishedEye? = eyes.mapNotNull { it.fight as? FamishedEye }.firstOrNull { it.style == style }
    /** The eyes shut now, a [bit] each. */
    private fun shutBits(): Int = eyes.mapNotNull { it.fight as? FamishedEye }.filter { it.closed }.sumOf { bit(it.style) }
    /** How many eyes are shut now. */
    fun shut(): Int = Integer.bitCount(shutBits())

    /** The cap on a hit with the eyes as they are, or none. */
    fun cap(): Int? = when (shut()) { 0 -> 5; 1 -> 15; else -> null }

    override fun hit(state: BattleState) {
        (state.attacker as? Player)?.let { p ->
            val bits = shutBits()
            if (told.put(p, bits) != bits) sendMessage(p, FEELS[Integer.bitCount(bits)])
        }
        val cap = cap() ?: return
        if (state.estimatedHit > cap) state.estimatedHit = cap
        if (state.secondaryHit > cap) state.secondaryHit = cap
    }

    override fun formatHit(state: BattleState, hit: Double): Double = WarpedBosses.through(state, hit, CombatStyle.MAGIC, 0.6)

    override fun tick(): Boolean {
        shift()
        stomp()
        // hard mode's (wiki, 2013-09): he heals while nobody is in his room
        if (dungeon.settings.hard && npc.skills.lifepoints < npc.skills.maximumLifepoints && party().isEmpty()) heal(npc, npc.skills.maximumLifepoints / 10)
        return false
    }

    /** His own eyes go as those in the walls do. */
    private fun shift() {
        val bits = shutBits()
        val opened = heard and bits.inv(); val closed = bits and heard.inv()
        heard = bits
        if (opened != 0) {
            look(bits and closed.inv())
            if (closed == 0) lids(OPENING[opened - 1])
        }
        if (closed != 0) {
            // the body with an eye shut has no lids to move: it is his once they are down
            lids(CLOSING[closed - 1])
            lookAt = getWorldTicks() + LIDS
        } else if (lookAt in 0..getWorldTicks()) { lookAt = -1; look(bits) }
    }
    private fun lids(seq: Int) = npc.animator.forceAnimation(Bosses.anim(seq))

    /** To the body with the eyes of [bits] shut, life points kept. */
    private fun look(bits: Int) {
        val id = Dg.npc634(LOOKS[bits] + step)
        if (npc.id != id) npc.transformWithHpCarryover(id)
    }

    /** He crushes whoever is under him, one of his attacks and so in a swing's place, once it is due, whatever they pray; false with nobody there. */
    private fun stomp(): Boolean {
        val under = OccultBosses.under(this)
        if (under.isEmpty()) return false
        if (npc.properties.combatPulse.getNextAttack() > getWorldTicks()) { npc.walkingQueue.reset(); return false } // he stands over them till then
        npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
        npc.animator.forceAnimation(Bosses.anim(14894))
        for (p in under) {
            sendMessage(p, "The creature crushes you as you move beneath it.")
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
        }
        return true
    }

    override fun died() { eyes.filter { it.isActive }.forEach { poofClear(it) }; eyes.clear() }

    /** An eye's wall tile in his room, as 634's map has it unturned, and the first of a run of fifteen of 634's npcs, one for each of his. */
    class Eye(val style: CombatStyle, val x: Int, val y: Int, val first: Int)

    companion object {
        /** 634's first of his fifteen with all three eyes open. */
        const val OPEN = 12493
        /** By the pictures: the ranger's across from the way in, the mage's to the right of it; so the warrior's to the left. */
        val EYES = listOf(Eye(CombatStyle.MELEE, 0, 7, 12448), Eye(CombatStyle.RANGE, 7, 15, 12463), Eye(CombatStyle.MAGIC, 15, 8, 12572))
        fun bit(style: CombatStyle): Int = when (style) { CombatStyle.MELEE -> 1; CombatStyle.RANGE -> 2; else -> 4 }
        /** 634's first of each fifteen, by the [bit]s of the eyes shut. */
        val LOOKS = listOf(OPEN, 12587, 12553, 12508, 12677, 12478, 12647, 12538)
        /** 634's animations of his lids by the bits of those that move, 1 to 7. */
        val CLOSING = listOf(14898, 14899, 14902, 14897, 14900, 14901, 14895)
        val OPENING = listOf(14906, 14907, 14910, 14905, 14908, 14909, 14904)
        /** What a solid loc does to its tile: nobody walks there (0x100) and no shot passes (0x20000). */
        private const val WALL = 0x20100
        /** Ticks his lids take. */
        const val LIDS = 2
        /** Between each eye's first ball and the next one's: so that three open eyes, 24 ticks each, make one every eight. */
        const val FIRST_BALL = 8
        /** 634's effect 2847, the white ball of his magic (the cache tool's WORLD_GORGER_SPOTS_634). */
        const val BALL = 3700
        /** What he feels of a hit, by how many eyes are shut (the wiki, 2011-01). */
        val FEELS = listOf("Your attack is highly ineffective.", "Your attack is not very effective.", "Your attack is less effective than before.",
            "The creature seems resistant to your weapon.")
        /**
         * His highest hits by level step, a tenth of 2011's: the old game's formula, as the Warped Gulega's ([WarpedGulega.MOST]), with
         * Jagex's strength bonus at each step (npc parameters 641 and 965, alike).
         */
        val MOST = listOf(17, 22, 26, 29, 33, 36, 39, 42, 44, 47, 50, 53, 55, 58, 60)
    }
}

/**
 * A famished eye in World-gorger's walls (see [WorldGorger]). Its own style always finds it, others seldom and crushing blows the most of them (Jagex's
 * parameters 5 to 9). Hurt enough it never dies: it shuts, and for thirty seconds (the wiki, 2014 on) is an engorged eye with no Attack
 * option (634's 12568). Open, it spits a red ball every 24 ticks (parameter 14) at where someone in the room stands, that bursts over the three
 * by three tiles about it: off them or behind Protect from Missiles it does nothing (wiki, 2011-09 and 2012-05).
 * A fan server's: 25% to 100% of its most ([MOST]) a ball. Ours: its life points, its level (theirs grow with it too); the three ticks a ball takes.
 */
class FamishedEye(npc: DungeonMonster, val style: CombatStyle, private val first: Int) : BossFight(npc) {
    private var closedAt = -1
    val closed get() = closedAt >= 0
    private var shotAt = -1
    val most = MOST[OccultBosses.step(npc.id, WorldGorger.EYES.first { it.style == style }.first)]
    /** Where its ball is coming down. */
    var falls: Location? = null; private set
    /** How often it has spat, and how often a ball of its has burst over each player. */
    var spat = 0; private set
    val burst = HashMap<Player, Int>()

    override fun spawned() { npc.isWalks = false; npc.setNeverWalks(true); npc.setAggressive(false) }

    override fun attackable(by: Entity, message: Boolean): Boolean = !closed

    override fun takes(hit: Int, state: BattleState?): Int {
        if (closed) return 0
        if (hit >= npc.skills.lifepoints) {
            npc.skills.lifepoints = hit + 1 // the whole hit shows, and it lives
            close()
        }
        return hit
    }

    fun close() {
        closedAt = getWorldTicks()
        stopFighting()
        npc.animator.forceAnimation(Bosses.anim(14917))
        party().forEach { sendMessage(it, "The creature shifts, and one of its many eyes closes.") }
    }

    private fun open() {
        closedAt = -1
        npc.skills.lifepoints = npc.skills.maximumLifepoints
        shape(false)
        npc.animator.forceAnimation(Bosses.anim(14919))
        party().forEach { sendMessage(it, "The creature shifts, and one of its many eyes opens.") }
    }

    /** The shape it is seen in: shut, 634's engorged eye. It stays the npc it is. */
    private fun shape(shut: Boolean) {
        if (!shut) npc.updateMasks.unregisterSynced(EntityFlags.getOrdinal(EFlagType.NPC, EntityFlag.TypeSwap))
        npc.updateMasks.register(EntityFlag.TypeSwap, if (shut) Dg.npc634(ENGORGED) else npc.id, shut)
    }

    override fun tick(): Boolean {
        stopFighting()
        val now = getWorldTicks()
        if (closed) {
            // its closing runs over and over unless told to end
            if (now - closedAt == CLOSES) { npc.animator.forceAnimation(Animation(-1)); shape(true) }
            if (now - closedAt >= SHUT) open()
        }
        val all = party()
        if (all.isEmpty()) return true
        if (shotAt < 0) shotAt = now + first
        if (now >= shotAt) { shotAt += npc.properties.attackSpeed; if (!closed) shoot(all.random()) }
        return true
    }

    fun shoot(t: Player) {
        animate(npc, Bosses.anim(14916))
        val at = t.location
        falls = at
        spat++
        Projectile.create(npc.location, at, Dg.spot(2849), 35, 30, 41, 71, 15, 0).send()
        val around = (-1..1).flatMap { x -> (-1..1).map { y -> at.transform(x, y, 0) } }
        runWorldTask(2) {
            if (!npc.isActive) return@runWorldTask
            sendGraphics(Graphics(Dg.spot(2850), 0, 11), at)
            for (l in around) if (l != at) Projectile.create(at, l, Dg.spot(2851), 35, 0, 11, 30, 16, 0).send()
        }
        runWorldTask(LANDS) {
            falls = null
            if (!npc.isActive) return@runWorldTask
            for (l in around) if (l != at && dungeon.map.roomAt(l) == npc.room && !Bosses.blocked(l)) sendGraphics(Bosses.gfx(2852), l)
            for (p in party()) if (p.location in around) {
                burst.merge(p, 1, Int::plus)
                val hit = WarpedBosses.share(most, 25, 100)
                if (p.hasProtectionPrayer(CombatStyle.RANGE)) AncientCurses.deflect(p, npc, CombatStyle.RANGE, hit)
                else p.impactHandler.manualHit(npc, hit, HitsplatType.NORMAL)
            }
        }
    }

    override fun ends(): Boolean = false

    companion object {
        /** 634's engorged eye. */
        const val ENGORGED = 12568
        /** Ticks it is shut: thirty seconds; and those its closing takes. */
        const val SHUT = 50
        const val CLOSES = 3
        /** Ticks from its spit to the burst. */
        const val LANDS = 3
        /** Its highest hits by level step, as [WorldGorger.MOST], with Jagex's ranged strength (parameter 643: 150 at every step). */
        val MOST = listOf(24, 25, 26, 27, 27, 27, 28, 28, 28, 29, 29, 29, 30, 30, 30)
    }
}

/**
 * Kal'Ger the Warmonger (floors 57 to 60), as Jagex's files of 2010 and 2011, two of Jagex's own pictures of 2010, the wiki of 2010 to 2012, Tip.It, RuneHQ
 * and RSBandB have him. The Kal'Gerion's leader waits past his lava. One of his four generals reports to him, and is dismissed or struck
 * dead, before he turns on the party: "Now it's your turn!", and he flies over.
 * - He fights bare-handed, with a longsword, a staff, a two-handed sword, a shortbow and a maul, in that order, each taken off its wall (Jagex has fifteen
 *   levels of each, 15 ids apart): the melee ones by the way in, the staff and the bow past the lava. Nothing hurts him from when he
 *   lets one go till he has the next. Before the maul he heals a little.
 * - No hit does more than 50 (2011's 500). In melee he is weak to magic and crushing blows, with the staff to arrows and stabs, with the bow to blades (Jagex's
 *   parameters 5 to 9). Four ticks between his attacks, three with the maul (parameter 14).
 * - The staff's orbs and the bow's arrows fly at everyone in the room, over the lava too (both pictures); his melee is for one. The maul takes up to 99,
 *   whatever his level.
 * - A prayer against him only softens a hit, and so does good armour, the best of it as much as a prayer. Each attack a prayer
 *   softens angers him, each hit on someone without one calms him: at eight he growls, at ten ("ENOUGH!") that prayer is out and its owner is left with one life point.
 * - Whoever stands under him in melee has him leap up and come down on all about him.
 * - Someone still past the lava when he is back for melee, and he throws the whole party into it ("You dare hide from me? BURN!"), Yk'Lagor's drag.
 * - With the maul he takes up the Piety or Turmoil of whoever he hits ("Your god can't help you now!").
 * - "IMPOSSIBLE!": his last blast nearly kills all about him.
 * - A warped sphere on the party's side of the lava carries who touches it across, for ten life points, while he has the staff; and on to him and back from then on.
 * A fan server's (634): a fifth of his life points a weapon, the bow to the end of them, and 15% healed; where he flies; what gets through a prayer (60%, 30% of the
 * two-handed sword); six ticks in the lava at 3 to 8 each; the drag too after 35 ticks without an attack; five tiles for his stomp, eight for his blast; the sphere's places.
 * Ours: his highest hits between levels ([MELEE], [BOW], [STAFF]); how long his general talks, and that he comes as often with good news as with bad; ten ticks to get back over
 * the lava; eight without a protection prayer (Dreadnaut's); 25 with another's Piety, a fifth on his Attack and Defence; and that armour counts by its tier, five pieces alike.
 */
class KalGer(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { MELEE, STAFF, BOW, STOMP, BURN }

    /** How often he has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    private val step = OccultBosses.step(npc.id, FIRST)

    /** What has been said of late, his general's words too. */
    val said = ArrayDeque<String>()
    private fun say(who: DungeonMonster, words: String) { who.sendChat(words); said += words; if (said.size > 9) said.removeFirst() }

    /** 1 unarmed, then longsword, staff, two-handed sword, shortbow, maul; 0 while he hears his general. */
    var form = 0; private set
    val style: CombatStyle get() = when (form) { 3 -> CombatStyle.MAGIC; 5 -> CombatStyle.RANGE; else -> CombatStyle.MELEE }
    private val melee: Boolean get() = style == CombatStyle.MELEE
    /** His most as he is now. */
    val most: Int get() = when (form) { 3 -> STAFF[step]; 5 -> BOW[step]; 6 -> MAUL; else -> MELEE[step] }

    /** With his general, or between two weapons: he fights nobody, and nothing hurts him. */
    var busy = true; private set
    /** The weapon he is after. */
    private var walking = false
    /** "Now it's your turn!" waits for someone to hear it. */
    private var waits = false
    var general: DungeonMonster? = null; private set

    /** Throwing the party into his lava. */
    var burning = false; private set
    private val thrown = ArrayList<Player>()
    /** When he took this weapon up, when he last attacked, and when he next may. */
    private var since = 0
    private var attackedAt = 0
    private var readyAt = 0
    private var foe: Player? = null

    var anger = 0; private set
    /** Whose protection prayers are off, and till when. */
    val noProtection = HashMap<Player, Int>()
    /** Till when he has another's Piety or Turmoil. */
    var stolenUntil = 0; private set

    var sphere: DungeonMonster? = null; private set
    private var sphereAt: Location? = null
    private val stoodAt = HashMap<Player, Location>()
    /** Whom the sphere has, on their way over. */
    private val sent = HashSet<Player>()
    private val shaken = HashSet<Player>()

    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    override val handler = object : MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14392))) {
        /** With staff or bow he reaches his whole room from where he stands. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? = when {
            busy || burning || dungeon.map.roomAt(victim.location) != npc.room -> InteractionType.NO_INTERACT
            melee -> CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            else -> isAttackable(entity, victim)
        }

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val now = getWorldTicks()
            if (now < readyAt || busy || burning) return -1
            keepProtectionOff(now)
            val under = OccultBosses.under(this@KalGer)
            npc.properties.combatPulse.setCombatFlags(victim)
            when {
                melee && under.isNotEmpty() -> stomp()
                victim !is Player -> return -1
                melee -> strike(victim)
                else -> volley()
            }
            return -1 // in a swing's place
        }
    }

    override fun spawned() {
        npc.isWalks = false
        npc.aggressiveHandler?.radius = 16 // his whole room
        npc.faceLocation(sized(GENERAL_AT).transform(2, 2, 0))
        sphere = DungeonMonster(Dg.npc634(SPHERE), dungeon.map.tile(npc.room, 11, 12), dungeon, npc.room).also {
            it.summoned = true
            it.init(); it.setAggressive(false); it.setWalkRadius(5)
        }
        hearGeneral(Report.values().random(), RandomFunction.random(2) == 0)
    }

    private fun sized(at: Pair<Int, Int>, size: Int = npc.size()) = WarpedBosses.sized(this, at.first, at.second, size)

    /** [who] comes, says how it stands on his floors, and goes as he came, or never. */
    fun hearGeneral(who: Report, safe: Boolean) {
        due.clear()
        general?.clear()
        val id = Dg.npc634(who.npc)
        val g = DungeonMonster(id, sized(GENERAL_AT, core.cache.def.impl.NPCDefinition.forId(id).size), dungeon, npc.room).also {
            it.summoned = true
            it.fight = object : BossFight(it) { override fun attackable(by: Entity, message: Boolean) = false }
            it.init()
            it.isAggressive = false; it.isWalks = false; it.setNeverWalks(true)
            it.skills.setStaticLevel(Skills.HITPOINTS, GENERAL_LIFE); it.skills.lifepoints = GENERAL_LIFE
            it.faceLocation(npc.centerLocation)
            it.animator.forceAnimation(Bosses.anim(14969))
        }
        general = g
        after(3) { say(g, "You summoned me, Master?") }
        after(6) { say(npc, "What news from your watch?") }
        after(10) { say(g, if (safe) who.safe else who.lost) }
        after(14) { say(npc, if (safe) who.dismissed else who.doomed) }
        if (safe) {
            after(17) { g.animator.forceAnimation(Bosses.anim(14968)) }
            after(18) { g.clear() }
        } else {
            after(15) { act(14390); npc.graphics(Bosses.gfx(2768)); g.graphics(Bosses.gfx(2767)) }
            after(17) { g.impactHandler.manualHit(npc, GENERAL_LIFE, HitsplatType.NORMAL) }
        }
        after(20) { general = null; waits = true }
    }

    override fun attackable(by: Entity, message: Boolean): Boolean {
        if (busy && message && by is Player) sendMessage(by, "You can't attack him now.")
        return !busy
    }

    override fun hit(state: BattleState) {
        if (busy) { state.neutralizeHits(); return }
        if (state.estimatedHit > 0) state.estimatedHit = felt(state.estimatedHit)
        if (state.secondaryHit > 0) state.secondaryHit = felt(state.secondaryHit)
    }

    /** His life points as he puts this weapon down for the next. */
    private fun line() = if (form == 6) 0 else maxOf(1, npc.skills.maximumLifepoints * (5 - form) / 5)
    /** What of [hit] he takes: 50 at most, and down to this weapon's end; short of it while his lava burns, so that he sees that through. */
    private fun felt(hit: Int) = minOf(hit, CAP, npc.skills.lifepoints - line() - if (burning) 1 else 0).coerceAtLeast(0)

    override fun takes(hit: Int, state: BattleState?): Int {
        if (busy) return 0
        val taken = felt(hit)
        if (form < 6 && npc.skills.lifepoints - taken <= line()) takeUp(form + 1)
        return taken
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val acts = due.filter { now >= it.first }
        due.removeAll(acts.toSet())
        acts.forEach { it.second() }
        keepProtectionOff(now)
        sphere()
        if (waits && party().isNotEmpty()) {
            waits = false
            say(npc, "Now it's your turn!")
            takeUp(1)
        }
        if (busy || burning) {
            stopFighting()
            if (!walking) npc.walkingQueue.reset()
            return true
        }
        val t = target()
        if (t != null) foe = t else if (npc.isAggressive) nextFoe()?.let { npc.attack(it) }
        if (melee && now >= readyAt && OccultBosses.under(this).isNotEmpty()) stomp()
        if (party().isEmpty()) attackedAt = now
        else if (now - attackedAt >= PATIENCE || melee && form > 3 && now - since >= GRACE && party().any { past(it.location) && it !in sent }) { burn(); return true }
        return false
    }

    /** Whom he goes on with, or anyone he can get at. */
    private fun nextFoe(): Player? = foe?.takeIf { it in party() && (!melee || !past(it.location)) }
        ?: party().filter { !melee || !past(it.location) }.randomOrNull()

    /** Whether [l] is past the lava from the way in. */
    fun past(l: Location): Boolean = (10..15).any { y -> (0..15).any { x -> dungeon.map.tile(npc.room, x, y) == l } }

    /** Lets go of what he holds for form [f]'s weapon: over the lava for it, or beside him on its wall. */
    private fun takeUp(f: Int) {
        busy = true
        due.clear()
        settle()
        stopFighting(); npc.walkingQueue.reset()
        val over = FLY[f - 1] ?: run { after(1) { fetch(f) }; return }
        val at = sized(over)
        npc.faceLocation(at.transform(2, 2, 0))
        act(14995); npc.graphics(Bosses.gfx(2870))
        after(FLIES / 2) { npc.properties.teleportLocation = at }
        after(FLIES) {
            if (f == 6) heal(npc, npc.skills.maximumLifepoints * HEALS / 100)
            if (f == 1) fight(1) else fetch(f)
        }
    }

    /** Up to form [f]'s weapon, what he held gone, and it in his hand. */
    private fun fetch(f: Int, tries: Int = 0) {
        val to = sized(STANDS[f - 1]!!)
        if (npc.location != to) {
            walking = true
            // straight there: the racks across the lava stand in his way, and he leans over them
            if (tries == 0) { npc.walkingQueue.reset(); npc.walkingQueue.addPath(to.x, to.y) } else if (tries > 8) npc.properties.teleportLocation = to
            after(1) { fetch(f, tries + 1) }
            return
        }
        walking = false
        val weapon = weaponOf(f)
        weapon?.let { w -> npc.faceLocation(dungeon.map.tile(npc.room, FACES[f - 1]!!.first, FACES[f - 1]!!.second).takeIf { w.isActive } ?: w.location) }
        var wait = 1
        if (form > 1) { after(1) { act(15027) }; wait = 4 }
        after(wait) {
            become(f)
            act(TAKES[f - 1]!!)
        }
        after(wait + 1) { weapon?.let { SceneryBuilder.remove(it) } }
        after(wait + 5) { fight(f) }
    }

    /** To form [f]'s body, his life points and his manners kept. */
    private fun become(f: Int) {
        val aggressive = npc.isAggressive; val sight = npc.aggressiveHandler
        npc.transformWithHpCarryover(Dg.npc634(FIRST + 15 * (f - 1) + step))
        npc.isAggressive = aggressive; npc.aggressiveHandler = sight
        npc.isWalks = false
    }

    private fun fight(f: Int) {
        form = f; busy = false
        val now = getWorldTicks()
        since = now; attackedAt = now; readyAt = now
        ORB[f - 1]?.let { (x, y) ->
            val l = dungeon.map.tile(npc.room, x, y)
            sphere?.let { it.properties.spawnLocation = l; it.properties.teleportLocation = l }
            sphereAt = null; stoodAt.clear()
        }
        if (npc.isAggressive) nextFoe()?.let { npc.attack(it) }
    }

    /** Form [f]'s weapon where it hangs, while it does (by id: other locs share its tile). */
    fun weaponOf(f: Int): Scenery? {
        val id = WEAPONS[f - 1]?.let { Dg.loc(it) } ?: return null
        val b = dungeon.map.roomBase(npc.room)
        return (0 until 16).firstNotNullOfOrNull { x -> (0 until 16).firstNotNullOfOrNull { y ->
            RegionManager.getObject(b.x + x, b.y + y, 0, id)?.takeIf { it.location.x == b.x + x && it.location.y == b.y + y }
        } }
    }

    /** 634's animation [id], that his blocks do not cut short. */
    private fun act(id: Int) = npc.animator.forceAnimation(Animation(Dg.seq(id), Animator.Priority.HIGH))

    private fun did(move: Move) {
        done.merge(move, 1, Int::plus)
        val now = getWorldTicks()
        attackedAt = now; readyAt = now + npc.properties.attackSpeed
        npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
    }

    private fun roll(p: Player) = if (style.swingHandler.isAccurateImpact(npc, p, style)) CombatSwingHandler.rollHit(most) else 0

    /** What a prayer against [style] or the armour on [p] leaves of [hit]. */
    private fun softened(p: Player, style: CombatStyle, hit: Int): Int {
        val prayed = p.hasProtectionPrayer(style)
        // the two-handed sword's a Deflect curse turns, but nothing of it comes back to him
        if (prayed) AncientCurses.deflect(p, npc, style, if (form == 4) 0 else hit)
        val through = if (!prayed) 100 else if (form == 4) THROUGH_SWORD else THROUGH
        return hit * minOf(through, 100 - (100 - THROUGH) * armour(p) / 100) / 100
    }

    private fun strike(t: Player) {
        did(Move.MELEE)
        val f = form
        act(SWINGS[f - 1])
        val hits = mapOf(t to roll(t))
        val struck = provoked(hits, CombatStyle.MELEE)
        after(1) {
            for ((p, hit) in struck) if (p in party()) {
                p.impactHandler.handleImpact(npc, hit, CombatStyle.MELEE)
                if (f == 6 && hit > 0) steal(p)
            }
        }
    }

    /** With staff or bow: at everyone. */
    private fun volley() {
        val style = style
        val staff = style == CombatStyle.MAGIC
        did(if (staff) Move.STAFF else Move.BOW)
        act(SWINGS[form - 1])
        npc.graphics(Bosses.gfx(if (staff) 2874 else 2885))
        val struck = provoked(party().associateWith { roll(it) }, style)
        for ((p, hit) in struck) {
            // the orb leaves the staff and the arrow the bow as 2874 and 2885 end, from where they end
            val leaves = if (staff) 36 else 51
            val lands = leaves + 10 + 5 * Bosses.gap(npc, p.location)
            Projectile.create(npc, p, if (staff) ORB_OF_HIS else Dg.spot(2886), if (staff) 78 else 75, 30, leaves, lands, if (staff) 5 else 2).send()
            after(maxOf(1, cyclesToTicks(lands))) {
                if (p !in party()) return@after
                if (staff) p.graphics(Graphics(BURST_OF_HIS, 60))
                p.impactHandler.handleImpact(npc, hit, style)
            }
        }
    }

    /** One attack of his at [hits]' players, as they take it, and what their prayers do to his temper. */
    private fun provoked(hits: Map<Player, Int>, style: CombatStyle): Map<Player, Int> {
        val praying = hits.keys.filter { it.hasProtectionPrayer(style) }
        var enough: Player? = null
        if (praying.isNotEmpty()) {
            anger++
            if (anger == GROWLS) say(npc, "GRRRR!")
            if (anger >= ENOUGH) {
                anger = 0
                say(npc, "ENOUGH!")
                enough = praying.random().also {
                    noProtection[it] = getWorldTicks() + NO_PROTECTION
                    keepProtectionOff(getWorldTicks())
                    sendMessage(it, INJURED.format(if (AncientCurses.isCursing(it)) "deflect curses" else "protection prayers"))
                }
            }
        } else if (anger > 0 && hits.values.any { it > 0 }) anger--
        return hits.mapValues { (p, hit) -> if (p === enough) p.skills.lifepoints - 1 else softened(p, style, hit) }
    }

    private fun keepProtectionOff(now: Int) {
        noProtection.values.removeIf { now >= it }
        for (p in noProtection.keys) Ballak.PROTECTION.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }
    }

    /** Up, and down on whoever is under him and all about. */
    private fun stomp() {
        did(Move.STOMP)
        act(14968); npc.graphics(Bosses.gfx(2867))
        after(2) {
            shake(1)
            val c = npc.centerLocation; val most = maxOf(STOMP_LEAST, MELEE[step])
            for (p in party()) if (AbandonedBosses.near(p.location, c, STOMPS)) p.impactHandler.manualHit(npc, RandomFunction.random(STOMP_LEAST, most + 1), HitsplatType.NORMAL)
        }
    }

    private fun shake(ticks: Int) {
        for (p in party()) { shaken += p; PlayerCamera(p).shake(0, 2, 1, 10, 120) }
        after(ticks, ::settle)
    }
    private fun settle() { shaken.forEach { PlayerCamera(it).reset() }; shaken.clear() }

    /** The maul has hurt [p]: their Piety or Turmoil is his as well for a while. Theirs still works. */
    private fun steal(p: Player) {
        val now = getWorldTicks()
        val turmoil = p.prayer.get(PrayerType.TURMOIL)
        if (now < stolenUntil || !turmoil && !p.prayer.get(PrayerType.PIETY)) return
        stolenUntil = now + STEALS
        say(npc, "Your god can't help you now!")
        sendMessage(p, "The Warmonger steals your ${if (turmoil) "Turmoil" else "Piety"} effects!")
        for (s in listOf(Skills.ATTACK, Skills.DEFENCE)) npc.skills.getStaticLevel(s).let { npc.skills.setLevel(s, it * 120 / 100) }
        after(STEALS) { for (s in listOf(Skills.ATTACK, Skills.DEFENCE)) npc.skills.setLevel(s, npc.skills.getStaticLevel(s)) }
    }

    /** Everyone into the lava, wherever they are, and out beside him. */
    fun burn() {
        done.merge(Move.BURN, 1, Int::plus)
        burning = true
        stopFighting(); npc.walkingQueue.reset()
        say(npc, "You dare hide from me? BURN!")
        act(14390); npc.graphics(Bosses.gfx(2768))
        heal(npc, npc.skills.maximumLifepoints * BURN_HEALS / 100)
        val lava = dungeon.map.tile(npc.room, 9, 8)
        // the throw is timed in client cycles: it lands later in ticks on a fast clock, and the burn and the way out wait for it
        val land = 2 + cyclesToTicks(THROW)
        after(1) {
            sent.clear()
            for (p in party()) {
                thrown += p
                p.pulseManager.clear(); p.walkingQueue.reset()
                p.graphics(Bosses.gfx(2767))
                forceMove(p, p.location, lava, 0, THROW, null, Dg.seq(14388))
                registerTimer(p, spawnTimer<Frozen>(land + BURNS + 1, true))
            }
        }
        for (n in 1..BURNS) after(land + n) {
            for (p in thrown) if (p in party()) {
                if (RandomFunction.random(5) == 0) p.sendChat("Ow!")
                p.impactHandler.manualHit(npc, RandomFunction.random(3, 9), HitsplatType.NORMAL)
            }
        }
        after(land + BURNS + 1) {
            val by = FurnishedBosses.free(this).filter { Bosses.gap(npc, it) == 1 }
            for (p in thrown) if (p in party()) by.randomOrNull()?.let { animate(p, Dg.seq(14388), true); p.properties.teleportLocation = it }
            thrown.clear(); burning = false
            val now = getWorldTicks()
            since = now; attackedAt = now; readyAt = now + 2
            if (npc.isAggressive) party().randomOrNull()?.let { npc.attack(it) }
        }
    }

    /** The sphere takes whoever steps on it, or it passes over, across the lava. */
    private fun sphere() {
        val s = sphere?.takeIf { it.isActive } ?: return
        val was = sphereAt; sphereAt = s.location
        val (x, y) = SENDS.getOrNull(form - 1)?.takeIf { !busy && !burning && getWorldTicks() - since > 1 } ?: return stoodAt.clear() // it is still on its way to its new place at first
        for (p in party()) {
            val from = stoodAt.put(p, p.location)
            val crossed = was != null && from != null && (p.location == was && from == s.location ||
                from.getDistance(p.location) <= 3 && was == s.location && from.x + p.location.x == 2 * s.location.x && from.y + p.location.y == 2 * s.location.y)
            if (p in sent || p.location != s.location && !crossed) continue
            sent += p
            p.pulseManager.clear(); p.walkingQueue.reset()
            p.lock(SPHERE_TAKES)
            p.impactHandler.manualHit(s, SPHERE_HURTS, HitsplatType.NORMAL)
            animate(p, Dg.seq(13493), true); p.graphics(Bosses.gfx(2437))
            runWorldTask(SPHERE_TAKES - 1) {
                if (p !in sent || p !in party()) { sent.remove(p); return@runWorldTask }
                p.properties.teleportLocation = dungeon.map.tile(npc.room, x, y)
                animate(p, Dg.seq(13494), true); p.graphics(Bosses.gfx(2435))
                runWorldTask(2) { sent.remove(p) } // there by then
            }
        }
    }

    override fun left(p: Player) { noProtection.remove(p); sent.remove(p); stoodAt.remove(p); if (shaken.remove(p)) PlayerCamera(p).reset() }

    override fun dying() {
        due.clear(); noProtection.clear(); sent.clear(); settle()
        // the sphere goes with him, and the ladder is on the near side: whoever is still past the lava lands where it sets them down
        for (p in party()) if (past(p.location)) { p.walkingQueue.reset(); p.properties.teleportLocation = dungeon.map.tile(npc.room, 10, 4) }
        say(npc, "IMPOSSIBLE!")
        npc.graphics(Bosses.gfx(2754))
        val c = npc.centerLocation
        runWorldTask(2) {
            for (p in party()) if (AbandonedBosses.near(p.location, c, BLASTS))
                p.impactHandler.manualHit(npc, minOf(p.skills.lifepoints - 1, WarpedBosses.share(p.skills.lifepoints, 90, 100)), HitsplatType.NORMAL)
        }
    }

    override fun died() {
        due.clear()
        sphere?.takeIf { it.isActive }?.let { poofClear(it) }
        general?.takeIf { it.isActive }?.clear()
    }

    /** His generals (634's npcs, that only he has), each with their floors' news and his answer to it. */
    enum class Report(val npc: Int, val safe: String, val dismissed: String, val lost: String, val doomed: String) {
        TOKASH(12843, "The frozen sectors are safe, Master.", "Acceptable, begone!", "Bad news, some invaders passed our sentries.", "PATHETIC!"),
        HARLAKK(12844, "The furnished areas have not been breached.", "Acceptable. Continue.", "Master, I was defeated.", "YOU DARE FAIL ME?"),
        BALLAK(12845, "The abandoned floors remain ours, Master.", "Remain vigilant.", "A group slipped past me.", "YOU ARE A DISGRACE!"),
        YKLAGOR(12846, "The occult floors remain strong, Master.", "Good. Continue.", "We've been infiltrated, Master.", "UNACCEPTABLE!"),
    }

    companion object {
        /** 634's first of his ninety, and his sphere. */
        const val FIRST = 12752
        const val SPHERE = 12842
        const val CAP = 50
        /** The maul's most, at any level (the wiki: 990 of the old life points, 2010-11 to 2012-06). */
        const val MAUL = 99
        /**
         * His most in melee, with the bow and with the staff by level step (168 to 792), a tenth of 2010's: "732+ melee 670+ mage and range" (2010-11-07) at the top, and
         * below it the old game's formula with Jagex's strength bonuses (npc parameters 641, 643 and 965).
         */
        val MELEE = listOf(16, 19, 22, 26, 29, 33, 36, 40, 45, 49, 53, 58, 63, 68, 73)
        val BOW = listOf(15, 18, 20, 23, 27, 30, 33, 37, 41, 45, 49, 53, 58, 62, 67)
        val STAFF = listOf(13, 15, 18, 21, 24, 28, 31, 35, 39, 43, 48, 52, 57, 62, 67)

        /** Where his general stands, by the way in. */
        private val GENERAL_AT = 6 to 3
        private const val GENERAL_LIFE = 99
        /** As long as 14995, his flight, lasts. */
        const val FLIES = 11
        const val HEALS = 15
        /** Where he flies to take each form (null: he is there), where he takes its weapon, and the tile of the wall he faces for it. */
        private val FLY = listOf(4 to 2, null, 10 to 10, 10 to 2, 5 to 10, 5 to 3)
        private val STANDS = listOf(null, 2 to 2, 8 to 10, 10 to 2, 3 to 10, 2 to 2)
        private val FACES = listOf(null, 4 to 1, 10 to 15, 12 to 1, 5 to 15, 1 to 4)
        /** Each form's weapon on the walls (634's locs), his grasp of it (Jagex's names: 14928 stab, 14925 magic, 14927 slash, 14926 range, 14924 crush), and his blows with it. */
        private val WEAPONS = listOf(null, 56057, 56054, 56056, 56055, 56053)
        val TAKES = listOf(null, 14928, 14925, 14927, 14926, 14924)
        val SWINGS = listOf(14392, 14416, 14996, 14450, 14537, 14963)
        /** The cache tool's KALGER_SPOTS: the staff's orb and its burst. */
        const val ORB_OF_HIS = 3718
        const val BURST_OF_HIS = 3719

        /** What of a hundred gets through a prayer, or the best armour, and through a prayer against the two-handed sword. */
        const val THROUGH = 60
        const val THROUGH_SWORD = 30
        const val GROWLS = 8
        const val ENOUGH = 10
        const val NO_PROTECTION = 8
        private const val INJURED = "You've been injured and can't use %s!"
        const val STEALS = 25

        /** "300+" of the old life points (the wiki, 2012-03). */
        const val STOMP_LEAST = 30
        const val STOMPS = 5
        const val BLASTS = 8

        /** Ticks he lets someone stay past the lava, and without an attack. */
        const val GRACE = 10
        const val PATIENCE = 35
        /** The throw into the lava, in client cycles, and the ticks in it. */
        const val THROW = 60
        const val BURNS = 6
        /** Percent of his life points the burning gives him (Tip.It, 2010-11: "about 20%"). */
        const val BURN_HEALS = 20

        /** The sphere's tile and where it sends a player, each form (null: it waits, or sends nobody). */
        private val ORB = listOf(null, null, 13 to 4, 11 to 12, 3 to 4, 3 to 12)
        private val SENDS = listOf(null, null, 6 to 11, 10 to 4, 10 to 11, 10 to 4)
        const val SPHERE_HURTS = 10
        const val SPHERE_TAKES = 6

        private val WORN = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HANDS, EquipmentSlot.FEET)
        /** How far [p]'s helm, body, legs, gloves and boots go, of a hundred: each by the level it takes, those of tier 10 (level 90) and up all the way. */
        fun armour(p: Player): Int = WORN.sumOf { slot ->
            val needs = getItemFromEquipment(p, slot)?.definition?.getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS)
            minOf(90, needs?.values?.maxOrNull() ?: 0)
        } * 100 / (90 * WORN.size)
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
