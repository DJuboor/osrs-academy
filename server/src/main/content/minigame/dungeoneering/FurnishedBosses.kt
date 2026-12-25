package content.minigame.dungeoneering

import content.skill.firemaking.FireCatch
import content.skill.magic.BindSpell
import content.skill.prayer.AncientCurses
import core.api.*
import core.game.interaction.Clocks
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
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.system.timer.impl.Frozen
import core.game.system.timer.impl.FrozenImmunity
import core.game.system.timer.impl.Poison
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Sounds
import java.util.EnumMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The Furnished bosses' fights (floors 18-29), as the 2011 wiki's Bosses page tells them (README), with a fan server's
 * boss scripts for which seq and spot is whose and for the numbers the wiki never gave (named so). Seqs and spots are
 * 601's. The wiki's life points are ten times ours.
 */
object FurnishedBosses {
    /** Free tiles of [fight]'s room from [lo] to [hi] each way (the template's, unturned). */
    fun free(fight: BossFight, lo: Int = 1, hi: Int = 14): List<Location> =
        (lo..hi).flatMap { x -> (lo..hi).map { y -> fight.dungeon.map.tile(fight.npc.room, x, y) } }.filter { RegionManager.getClippingFlag(it) == 0 }

    /** The room's locs of any of [ids601] (every theme's), west to east and south to north as they stand. */
    fun find(fight: BossFight, ids601: List<Int>): List<Scenery> {
        val ours = Dg.locs(ids601).toSet()
        val b = fight.dungeon.map.roomBase(fight.npc.room)
        return (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.x + x, b.y + y, 0)?.takeIf { it.id in ours && it.location.x == b.x + x && it.location.y == b.y + y } } }
    }

    /** Players who may not pray, and until which tick: their prayers go out each tick till then. */
    fun keepPrayersOff(noPrayer: HashMap<Player, Int>) {
        val now = getWorldTicks()
        for ((p, until) in noPrayer.entries.toList()) if (now >= until) noPrayer.remove(p) else if (p.prayer.active.isNotEmpty()) p.prayer.reset()
    }
}

/**
 * The Rammernaut, by the wiki of 2010-04 to 2012-11 (its four attacks are 2010-07-07's to the end), the guides of those
 * years, Jagex's files of 2010-13 and a clip of 2010-04-13 of his charge. Melee alone, a swing every six ticks (Jagex's npc
 * parameter 14): his maul brought down (13703), which Protect from Melee stops; now and then one that looks the same and
 * puts out protection prayers (13706, the same swing in 601's files but for the cry that opens it); and a spin that ends
 * with the maul in the ground (13705), at everyone within two squares, that Protect from Melee stops and that lowers
 * Defence by one if it hurts.
 * "He's known to get very angry if the gods try to influence the outcome of his fights" (the Smuggler): against Protect
 * from Melee he charges every 5 to 10 seconds, without it seldom. He shouts, turns, and runs two tiles a tick at where he
 * last saw his target, looking up only now and then: too early a step aside and he follows, but one in good time sees him
 * run into the wall, "Oooof!", and lie there for the eight ticks 13707 lasts. In a corner he has no room to turn and falls
 * at once. Whoever he reaches, and anyone before him there, is flung up to six squares, straight back and facing him, hurt
 * through prayer as they land, stunned for eight ticks (they can eat, not walk or fight) and without any prayer for
 * sixteen; his next blow at them is the spin, through prayer, that lowers Defence whether or not it hurts. Binding spells
 * do not hold him; the Stormbringer and the ring of kinship's Blaster do.
 * Ours: how often each comes (a spin one in five and a charge one in ten without the prayer are the fan server's), how
 * long the lookalike keeps protection prayers out, the charge's half of his most at least, how he steers.
 */
class Rammernaut(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { SWING, BREAKER, SPIN, CRUSH, CHARGE }
    /** How often he has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    /** His most, whatever he hits with. */
    val most = most(npc.definition.combatLevel)

    override val handler = object : MultiSwingHandler(false,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13703)),
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13706)),
    ) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val p = victim as? Player ?: return super.swing(entity, victim, state)
            val move = pick(p)
            if (move == Move.SWING || move == Move.BREAKER) {
                done.merge(move, 1, Int::plus)
                next = attacks[if (move == Move.SWING) 0 else 1]
                return super.swing(entity, victim, state)
            }
            // in the swing's place, here: by his own tick he has always swung
            val pulse = npc.properties.combatPulse
            pulse.setNextAttack(npc.properties.attackSpeed)
            pulse.setCombatFlags(victim)
            if (move == Move.CHARGE) charge(p) else spin(if (move == Move.CRUSH) p else null)
            return -1
        }

        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            if (current === attacks[1] && victim is Player) {
                noProtection[victim] = getWorldTicks() + NO_PROTECTION
                if (protections(victim).isNotEmpty()) sendMessage(victim, "Your prayers have been disabled.")
                shutPrayers()
            }
        }
    }

    /** Players who may not pray, those who may not use protection prayers, and those stunned, each until which tick. */
    val noPrayer = HashMap<Player, Int>()
    val noProtection = HashMap<Player, Int>()
    private val stunned = HashMap<Player, Int>()
    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    /** Who he charges, from his shout on. */
    var charging: Player? = null; private set
    private var runAt = 0
    /** The way he runs, of [WAYS], and for how many ticks he has. */
    private var way = 0
    private var ran = 0
    /** Where he last saw who he runs at. */
    private var aim = npc.location
    /** When he fights on: after his fall, or once whoever he reached has been flung. */
    var busyUntil = 0; private set
    private var foe: Player? = null
    /** Who gets his follow-up, and until when. */
    private var crushNext: Player? = null
    private var crushBy = 0
    private var chargeAt = 0
    /** For how many ticks his target has kept out of his reach. */
    private var apart = 0
    private var unbindUntil = 0
    /** Whom he has reached, and whether he has run into a wall (the Daemonheim task "Nice to meet you, Wall"). */
    private val charged = HashSet<Player>()
    private var stunnedHimself = false

    private fun pick(p: Player): Move = when {
        crushNext == p -> Move.CRUSH
        angry(p) || RandomFunction.random(CHARGE_IN) == 0 -> Move.CHARGE
        RandomFunction.random(SPIN_IN) == 0 -> Move.SPIN
        RandomFunction.random(BREAKER_IN) == 0 -> Move.BREAKER
        else -> Move.SWING
    }

    private fun angry(p: Player) = getWorldTicks() >= chargeAt && p.hasProtectionPrayer(CombatStyle.MELEE)

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val acts = due.filter { now >= it.first }
        due.removeAll(acts)
        acts.forEach { it.second() }
        shutPrayers()
        stunned.values.removeIf { now >= it }
        for (p in stunned.keys) p.properties.combatPulse.stop()
        if (now < unbindUntil) npc.locks.unlockMovement()
        if (crushNext != null && now >= crushBy) crushNext = null
        if (busyUntil > 0) {
            if (now < busyUntil) { stopFighting(); return true }
            busyUntil = 0
            fightOn()
            return false
        }
        charging?.let { stopFighting(); if (now >= runAt) run(it); return true }
        val v = target() ?: return false
        if (inMelee(v)) { apart = 0; return false }
        apart++
        val tries = apart % npc.properties.attackSpeed == 0 && RandomFunction.random(CHARGE_IN) == 0
        if (crushNext != v && v in party() && (tries || (apart >= 2 && angry(v)))) charge(v)
        return charging != null
    }

    /** Shouts, and in [WIND_UP] ticks he runs at [p]. */
    fun charge(p: Player) {
        done.merge(Move.CHARGE, 1, Int::plus)
        npc.sendChat("CHAAAAAARGE!")
        val now = getWorldTicks()
        charging = p; foe = p
        apart = 0; ran = 0
        runAt = now + WIND_UP
        chargeAt = now + CHARGE_EVERY.random()
        npc.properties.isRetaliating = false // a hit does not turn him from it
        npc.walkingQueue.reset()
        npc.face(p)
    }

    private fun fightOn() {
        npc.properties.isRetaliating = true
        foe?.takeIf { it in party() }?.let { npc.attack(it) }
        foe = null
    }

    /** Where he would stand after a step along way [w] from [from], or null at a wall. A doorway is too narrow for him. */
    private fun step(from: Location, w: Int): Location? {
        val (dx, dy) = WAYS[w]
        val to = from.transform(dx, dy, 0)
        val b = dungeon.map.roomBase(npc.room); val s = npc.size()
        if (to.x - b.x !in 1..15 - s || to.y - b.y !in 1..15 - s) return null
        val clear = (0 until s).all { i -> (0 until s).all { j -> Bosses.step(from.transform(i, j, 0), dx, dy) != null } }
        return to.takeIf { clear }
    }

    /** The way from him, at [from], to [to]; null if he is on top of it. */
    private fun wayTo(from: Location, to: Location): Int? {
        fun side(d: Int) = if (d < 0) -1 else if (d >= npc.size()) 1 else 0
        return WAYS.indexOf(side(to.x - from.x) to side(to.y - from.y)).takeIf { it >= 0 }
    }

    /** Whoever of the party is beside him, at [from], on the side he runs to. */
    /** Whether [l] is on the way of his charge: his own width and a tile either side, ahead of him. Before he runs, it is the way to who he is after. */
    fun inWay(l: Location): Boolean {
        val t = charging ?: return false
        val (dx, dy) = WAYS[(if (ran == 0) wayTo(npc.location, t.location) else null) ?: way]; val s = npc.size()
        // twice the way from his middle to the tile's, along his course and across it
        val x = 2 * (l.x - npc.location.x) + 1 - s; val y = 2 * (l.y - npc.location.y) + 1 - s
        val across = kotlin.math.abs(x * dy - y * dx)
        return x * dx + y * dy > 0 && across <= (s + 1) * (if (dx != 0 && dy != 0) 2 else 1)
    }
    /** Whether he is off: before that he only paws the ground, and turns to wherever the one he is after goes. */
    val running: Boolean get() = charging != null && ran > 0

    private fun before(from: Location): List<Player> = party().filter { p ->
        val (dx, dy) = WAYS[way]; val s = npc.size()
        val x = p.location.x - from.x; val y = p.location.y - from.y
        x in -1..s && y in -1..s && dx * (2 * x + 1 - s) + dy * (2 * y + 1 - s) > 0
    }

    /** Two tiles on at where he last saw [t], and straight on past it. */
    private fun run(t: Player) {
        if (ran == 0) {
            way = wayTo(npc.location, t.location) ?: way
            val walls = (0 until 8 step 2).map { step(npc.location, it) == null }
            if (walls.indices.any { walls[it] && walls[(it + 1) % 4] }) return fall() // cornered, he has no room to turn
            aim = t.location
        } else if (ran % LOOKS_UP == 0 && t in party()) { aim = t.location; wayTo(npc.location, aim)?.let { way = turned(it) } }
        if (ran++ >= TIRED) { charging = null; fightOn(); return }
        var at = npc.location
        var steps = 0
        while (steps < 2) {
            val reached = before(at)
            val go = wayTo(at, aim)?.takeIf { (it - way) and 7 in listOf(7, 0, 1) } ?: way // past it: straight on
            val to = step(at, go)
            val s = npc.size()
            if (t in reached || (to != null && reached.any { it.location.x - to.x in 0 until s && it.location.y - to.y in 0 until s })) {
                if (steps == 0) return reach(reached)
                break
            }
            if (to == null) { if (steps == 0) return fall(); break }
            at = to; steps++
            npc.walkingQueue.run { if (steps == 1) { reset(); setRunning(true) }; addPath(at.x, at.y) }
        }
    }

    /** As far round towards way [to] as he can turn: an eighth. */
    private fun turned(to: Int): Int = when ((to - way) and 7) { 0 -> way; in 1..4 -> (way + 1) and 7; else -> (way + 7) and 7 }

    private fun reach(who: List<Player>) {
        charging = null
        charged += who
        busyUntil = getWorldTicks() + npc.properties.attackSpeed
        npc.walkingQueue.reset()
        npc.animator.forceAnimation(Bosses.anim(13698))
        crushNext = foe?.takeIf { it in who } ?: who.first()
        foe = crushNext
        crushBy = getWorldTicks() + CRUSH_WITHIN
        for (p in who) { p.walkingQueue.reset(); p.locks.lockMovement(3) }
        after(1) { who.filter { it in party() }.forEach(::fling) }
    }

    private fun fling(p: Player) {
        if (p.prayer.active.isNotEmpty()) sendMessage(p, "Your prayers have been disabled.")
        noPrayer[p] = getWorldTicks() + NO_PRAYER
        shutPrayers()
        val (dx, dy) = WAYS[wayTo(npc.location, p.location) ?: way]
        var to = p.location
        for (n in 1..FLUNG) to = Bosses.step(to, dx, dy)?.takeIf { dungeon.map.roomAt(it) == npc.room } ?: break
        if (to == p.location) return land(p)
        forceMove(p, p.location, to, 0, 30, Direction.getDirection(-dx, -dy), FLYING)
        after(2) { if (p in party()) land(p) }
    }

    private fun land(p: Player) {
        stunned[p] = getWorldTicks() + STUN
        p.walkingQueue.reset()
        p.pulseManager.clear()
        p.locks.lockMovement(STUN)
        p.clocks[Clocks.STUN] = getWorldTicks() + STUN
        p.graphics(Graphics(80, 96))
        playAudio(p, Sounds.STUNNED_2727)
        sendMessage(p, "You've been stunned.")
        p.impactHandler.manualHit(npc, (most + 1) / 2 + RandomFunction.random(most / 2 + 1), HitsplatType.NORMAL)
    }

    private fun fall() {
        charging = null
        npc.walkingQueue.reset()
        npc.animator.forceAnimation(Bosses.anim(13707))
        npc.sendChat("Oooof!")
        busyUntil = getWorldTicks() + DOWN
        stunnedHimself = true
    }

    /** His spin: at everyone within two squares, and through prayer at [crushed], whom he has just charged. */
    fun spin(crushed: Player? = null) {
        done.merge(if (crushed != null) Move.CRUSH else Move.SPIN, 1, Int::plus)
        if (crushed != null) crushNext = null
        animate(npc, Bosses.anim(13705), true)
        after(2) {
            for (p in party()) if (p == crushed || Bosses.gap(npc, p.location) <= 2) {
                val rolled = if (CombatStyle.MELEE.swingHandler.isAccurateImpact(npc, p, CombatStyle.MELEE)) CombatSwingHandler.rollHit(most) else 0
                val hit = if (p != crushed && p.hasProtectionPrayer(CombatStyle.MELEE)) 0 else rolled
                p.animate(p.properties.defenceAnimation)
                p.impactHandler.handleImpact(npc, hit, CombatStyle.MELEE)
                if (hit > 0 || p == crushed) p.skills.updateLevel(Skills.DEFENCE, -1, 0)
            }
        }
    }

    private fun protections(p: Player) = PROTECTIONS.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }

    private fun shutPrayers() {
        FurnishedBosses.keepPrayersOff(noPrayer)
        val now = getWorldTicks()
        noProtection.values.removeIf { now >= it }
        for (p in noProtection.keys) protections(p).forEach { p.prayer.toggle(it) }
    }

    /** No binding spell holds him. */
    override fun hit(state: BattleState) { if (state.spell is BindSpell) unbindUntil = getWorldTicks() + 6 }

    override fun left(p: Player) {
        noPrayer.remove(p); noProtection.remove(p)
        if (stunned.remove(p) != null) { p.locks.unlockMovement(); p.clocks[Clocks.STUN] = 0 }
    }

    override fun died() {
        due.clear(); noPrayer.clear(); noProtection.clear()
        party().filter { stunnedHimself || it !in charged }.forEach { DaemonheimTasks.complete(it, DaemonheimTasks.Task.NICE_TO_MEET_YOU_WALL) }
    }

    companion object {
        /** The eight ways he runs, clockwise from north. */
        private val WAYS = listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1)
        private val PROTECTIONS = listOf(PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_SUMMONING)
        private const val CHARGE_IN = 10
        private const val SPIN_IN = 5
        private const val BREAKER_IN = 8
        /** 5 to 10 seconds, shout to shout (wiki, 2010-11). */
        private val CHARGE_EVERY = 8..17
        /** From his shout to his run (the fan server's). */
        const val WIND_UP = 3
        private const val TIRED = 20
        /** For how many ticks he runs blindly before he looks where they are. */
        private const val LOOKS_UP = 3
        const val FLUNG = 6
        /** 5 seconds (wiki, 2010-04; 4.8 measured, 2022). */
        const val STUN = 8
        /** About 10 seconds (wiki, 2010-04). */
        const val NO_PRAYER = 16
        const val NO_PROTECTION = 8
        const val CRUSH_WITHIN = 25
        /** As long as 13707 lasts. */
        const val DOWN = 8
        /** The player thrown back (the clip; the fan servers have the same). */
        private const val FLYING = 10070

        /**
         * His most by combat level: the wiki's 232, 312 and 653 of the old life points at 116, 154 and 416 (2011-06 to 2012-11) and
         * a player's 170 at 88 (2010-04; its page's 104 is a third of 154's 312, made up). Turned into a Strength by his strength bonus at
         * each level (Jagex's parameter 641) they lie on one gentle curve, so the other levels are read off that; ours.
         */
        fun most(level: Int): Int {
            val i = (1 until STRENGTH.size - 1).firstOrNull { level <= STRENGTH[it].first } ?: (STRENGTH.size - 1)
            val (l0, s0) = STRENGTH[i - 1]; val (l1, s1) = STRENGTH[i]
            val bonus = when { level < 116 -> 66; level < 154 -> 82; level < 195 -> 104; level < 227 -> 115; level < 265 -> 125; else -> 130 }
            return ((s0 + (s1 - s0) * (level - l0) / (l1 - l0)) * (bonus + 64) / 640).roundToInt()
        }
        private val STRENGTH = listOf(88 to 83.7, 116 to 101.7, 154 to 118.9, 416 to 215.4)
    }
}

/**
 * Stomp, as he was from 2010 to 2012: the wiki's revisions of those years, Tip.It's, RuneHQ's, Sonic's and other guides, Jagex's
 * files of builds 601 to 727 and patch notes, the wiki's pictures, and two bots of the live game (the package's README has each
 * source). He is stuck in his portal in the middle of the far wall, a lodestone on either side: his model holds the wall round
 * him, so he never turns. An attack every four ticks: a claw at whoever is beside him, or stones thrown at everyone in the
 * room, which break fallen rocks; below two thirds of his life points also a ball of magic from his mouth, at one; below a
 * third also a slow stone at the square one stands on, a quarter of the life points of whoever is within a square of it as it
 * lands. Protection prayers stop his claw, stones and ball, but in the last third only half of each.
 * As each third is gone he throws back his head and lights the ceiling: nothing hurts him and he does not attack. Shadows show
 * where things will fall: two crystals first, then rocks, a quarter of the life points of whoever still stands under one (that
 * square stays clear). Protect from Missiles halves both kinds of stone. Both crystals in the two lodestones before the light
 * goes and the third stays gone, the third time for good; else he takes it back, and a crystal picked up works the next time.
 * The first third's are blue, the second's green and the last's red. The rocks lie about till he breaks them, or anyone with a
 * pickaxe does (Jagex, by April 2012). Dead, he lies where the portal shut on him.
 * Ours: how often each attack comes (the slow stone one in ten, the fan server's), the slow stone's four ticks in the air, the
 * 27 ticks of light (a fan server's; the guides say from ten to fifteen seconds), eleven rocks and six to eight broken at a
 * time, the most he hits but at level 122.
 */
class Stomp(npc: DungeonMonster) : BossFight(npc) {
    enum class Attack { CLAW, STONES, BALL, SLOW_STONE }
    /** How often he has done each. */
    val done = EnumMap<Attack, Int>(Attack::class.java)
    /** His most, by claw, stones or ball. */
    val most = most(npc.definition.combatLevel)

    override val handler = object : MultiSwingHandler(false, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13448))) {
        /** Anyone in his room: he cannot follow, and his wall and the furniture stop none of his. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            if (dungeon.map.roomAt(victim.location) != npc.room) return InteractionType.NO_INTERACT
            type = CombatStyle.RANGE // left at melee by a claw, he would want to walk up to the next
            return isAttackable(entity, victim)
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val pulse = npc.properties.combatPulse
            val p = victim as? Player
            val attack = if (p != null) pick(p) else if (inMelee(victim!!)) Attack.CLAW else Attack.STONES
            if (attack == Attack.CLAW) { done.merge(attack, 1, Int::plus); return super.swing(entity, victim, state) }
            // in the swing's place, here: by his own tick he has always swung
            pulse.setNextAttack(npc.properties.attackSpeed)
            pulse.setCombatFlags(victim)
            when (attack) {
                Attack.BALL -> ball(p!!)
                Attack.SLOW_STONE -> slowStone(p!!)
                else -> stones()
            }
            return -1
        }
    }

    private fun pick(p: Player): Attack = when {
        stage == 2 && RandomFunction.random(SLOW_IN) == 0 -> Attack.SLOW_STONE
        inMelee(p) && RandomFunction.random(2) == 0 -> Attack.CLAW
        stage >= 1 && RandomFunction.random(2) == 0 -> Attack.BALL
        else -> Attack.STONES
    }

    /** Thirds gone for good (3: dead). */
    var stage = 0; private set
    /** The tick he took his stance, or -1 while he fights. */
    private var stoodAt = -1
    val invulnerable: Boolean get() = stoodAt >= 0
    /** Which of [CRYSTALS] his lodestones take in this third. */
    val colour: Int get() = COLOURS[minOf(stage, 2)]
    val charged = BooleanArray(2)
    /** Where rocks and crystals are about to fall. */
    val shadows = ArrayList<Location>()
    private val crystalSpots = ArrayList<Location>()
    /** The crystals nobody has picked up. */
    val crystals = ArrayList<GroundItem>()
    /** The fallen rocks, by their tile; and those on their way down. */
    val rocks = HashSet<Location>()
    val falling = HashSet<Location>()
    /** Where the great slow stone is to come down, while it is in the air. */
    var slow: Location? = null; private set
    /** Set as the portal shuts: nothing else kills him. */
    private var ending = false
    private var foe: Player? = null

    /** The lodestones' tiles (the template's 5, 10 and 10, 10: its two idle ones). */
    private val lodestones = ArrayList<Location>()

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true)
        // set, not faced: turned to face a tile he would stand a little askew, and the wall in his model with him
        npc.direction = Direction.getDirection(dungeon.map.tile(npc.room, 7, 10), dungeon.map.tile(npc.room, 7, 2))
        lodestones += listOf(IDLE, IDLE + 1).mapNotNull { id -> FurnishedBosses.find(this, listOf(id)).firstOrNull()?.location }
    }

    fun lodestones(): List<Location> = lodestones

    override fun attackable(by: Entity, message: Boolean): Boolean {
        if (!invulnerable) return true
        if (message && by is Player) sendMessage(by, "Stomp is currently invulnerable!")
        return false
    }

    override fun hit(state: BattleState) { if (invulnerable) state.neutralizeHits() }

    /** Nothing while he stands guard, and never his last life point: only his lodestones take that. */
    override fun takes(hit: Int, state: BattleState?): Int = when {
        ending || hit <= 0 -> hit
        invulnerable -> 0
        else -> minOf(hit, npc.skills.lifepoints - 1)
    }

    override fun formatHit(state: BattleState, hit: Double): Double = if (stage == 2) WarpedBosses.through(state, hit, CombatStyle.MELEE, 0.5) else hit

    override fun tick(): Boolean {
        if (invulnerable) { stand(getWorldTicks() - stoodAt); return true }
        val lp = npc.skills.lifepoints
        if (lp <= 1 || lp * 3 <= npc.skills.maximumLifepoints * (2 - stage)) { stand(); return true }
        return false
    }

    /** What [style] takes from [p]: by the usual rolls, none through its protection prayer, half in his last third. */
    private fun roll(p: Player, style: CombatStyle): Int {
        val hit = if (style.swingHandler.isAccurateImpact(npc, p, style)) CombatSwingHandler.rollHit(most) else 0
        return if (!p.hasProtectionPrayer(style)) hit else if (stage == 2) hit / 2 else 0
    }

    /** A quarter of [p]'s life points, whatever they wear; half that behind Protect from Missiles. */
    private fun crush(p: Player) =
        p.impactHandler.manualHit(npc, maxOf(1, p.skills.maximumLifepoints / if (p.hasProtectionPrayer(CombatStyle.RANGE)) 8 else 4), HitsplatType.NORMAL)

    /** [then] in [ticks], if he lives. */
    private fun after(ticks: Int, then: () -> Unit) = runWorldTask(ticks) { if (npc.isActive && npc.skills.lifepoints > 0) then() }

    /** Stones at everyone in the room; they break some of the rocks lying about. */
    fun stones() {
        done.merge(Attack.STONES, 1, Int::plus)
        animate(npc, Bosses.anim(13449)); npc.graphics(Bosses.gfx(2401))
        for (p in party()) {
            val flight = 45 + 5 * Bosses.gap(npc, p.location)
            Projectile.create(npc, p, Dg.spot(2402), 16, 16, 41, flight).send()
            val hit = roll(p, CombatStyle.RANGE)
            after(flight / 30) { if (p in party()) { p.graphics(Bosses.gfx(2403)); p.impactHandler.handleImpact(npc, hit, CombatStyle.RANGE) } }
        }
        after(2) { rocks.shuffled().take(BREAKS.random()).forEach { clear(it) } }
    }

    /** A ball of magic at [t]. */
    fun ball(t: Player) {
        done.merge(Attack.BALL, 1, Int::plus)
        animate(npc, Bosses.anim(13450)); npc.graphics(Bosses.gfx(2404))
        val flight = 65 + 5 * Bosses.gap(npc, t.location)
        Projectile.create(npc, t, Dg.spot(2405), 30, 16, 41, flight).send()
        val hit = roll(t, CombatStyle.MAGIC)
        after(flight / 30) { if (t in party()) { t.graphics(Bosses.gfx(2406)); t.impactHandler.handleImpact(npc, hit, CombatStyle.MAGIC) } }
    }

    /** A slow stone at the square [t] stands on now: it hurts whoever is within a square of it as it lands. */
    fun slowStone(t: Player) {
        done.merge(Attack.SLOW_STONE, 1, Int::plus)
        val at = t.location
        animate(npc, Bosses.anim(13449)); npc.graphics(Bosses.gfx(2401))
        Projectile.create(npc.centerLocation, at, Dg.spot(2402), 16, 0, 41, 30 * SLOW_FLIGHT, 5, npc.size() shl 5).send()
        slow = at
        after(SLOW_FLIGHT) {
            slow = null
            sendGraphics(Bosses.gfx(2403), at)
            for (p in party()) if (AbandonedBosses.near(p.location, at, 1)) crush(p)
        }
    }

    /** A third is gone: he stands guard, his lodestones light up, and shadows show what will fall. */
    fun stand() {
        foe = target()
        npc.properties.isRetaliating = false // what still lands does not turn him from it
        stopFighting()
        stoodAt = getWorldTicks()
        animate(npc, Bosses.anim(13451)); npc.graphics(Bosses.gfx(2407))
        for (p in party()) sendMessage(p, "Stomp enters a defensive stance. It is currently invulnerable, but no longer protecting the portal's lodestones!")
        charged.fill(false)
        for (i in 0..1) setLodestone(i, CHARGE + 2 * colour + i)
        val spots = FurnishedBosses.free(this, 2, 13).filter { it !in rocks }.shuffled()
        crystalSpots += spots.take(2)
        shadows += spots.drop(2).take(ROCKS)
        for (l in crystalSpots + shadows) SceneryBuilder.add(Scenery(Dg.loc(SHADOW), l, 10, 0))
    }

    /** [n] ticks into his stance. */
    private fun stand(n: Int) {
        stopFighting()
        when (n) {
            CRYSTALS_LAND -> {
                for (l in crystalSpots) { clear(l); crystals += DungeonDrops.place(Dg.obj(CRYSTALS[colour]), 1, l) }
                crystalSpots.clear()
            }
            ROCKS_DROP -> { // the rock's own animation drops it from the ceiling, to land three ticks on
                for (l in shadows) RegionManager.getObject(l.x, l.y, l.z, type = 10)?.let { SceneryBuilder.replace(it, Scenery(Dg.loc(DEBRIS), l, 10, 0)) }
                falling += shadows; shadows.clear()
            }
            ROCKS_LAND -> {
                for (p in party()) if (p.location in falling) { crush(p); falling.remove(p.location); clear(p.location) }
                rocks += falling; falling.clear()
            }
        }
        if (n >= STANCE) end()
    }

    private fun end() {
        stoodAt = -1
        npc.properties.isRetaliating = true
        for (i in 0..1) setLodestone(i, IDLE + i)
        crystals.forEach { if (it.isActive) GroundItemManager.destroy(it) }
        crystals.clear()
        if (charged.all { it }) {
            stage++
            party().forEach { sendMessage(it, "The portal weakens, harming Stomp!") }
            if (stage >= 3) {
                ending = true
                npc.impactHandler.manualHit(foe?.takeIf { it in party() } ?: party().firstOrNull() ?: npc, npc.skills.lifepoints, HitsplatType.NORMAL)
                return
            }
        } else heal(npc, npc.skills.maximumLifepoints / 3)
        foe?.takeIf { it in party() }?.let { npc.attack(it) }
        foe = null
    }

    /** Takes away the shadow or rock on [l]. */
    private fun clear(l: Location) {
        rocks.remove(l)
        RegionManager.getObject(l.x, l.y, l.z, type = 10)?.takeIf { it.id == Dg.loc(DEBRIS) || it.id == Dg.loc(SHADOW) }?.let { SceneryBuilder.remove(it) }
    }

    /** [p] mines the rock on [l] away. */
    fun mine(p: Player, l: Location) {
        if (l !in rocks) return
        val t = GatherTool.PICKAXE.best(p) ?: run { sendMessage(p, "You do not have a pickaxe or do not have the required level to use the pickaxe."); return }
        animate(p, Dg.seq(GatherTool.PICKAXE.seq601 + t))
        lock(p, MINING)
        after(MINING) { if (l in rocks) clear(l) }
    }

    private fun setLodestone(i: Int, id601: Int) {
        val at = lodestones.getOrNull(i) ?: return
        val old = RegionManager.getObject(at.x, at.y, at.z, type = 10) ?: return
        SceneryBuilder.replace(old, old.transform(Dg.like(old.id, id601)))
    }

    /** [p] puts a crystal in lodestone [i]. */
    fun charge(p: Player, i: Int) {
        if (!invulnerable || charged[i]) return
        val crystal = Dg.obj(CRYSTALS[colour])
        if (!removeItem(p, crystal)) {
            sendMessage(p, "You need a ${getItemName(crystal).lowercase()} to activate this lodestone."); return
        }
        animate(p, PLACES)
        charged[i] = true
        setLodestone(i, POWERED[colour])
        sendMessage(p, "You place the crystal into the device and it powers up.")
        if (charged.all { it }) party().forEach { sendMessage(it, "The lodestone has been fully activated.") }
    }

    override fun died() {
        for (l in rocks + falling + shadows + crystalSpots) clear(l)
        falling.clear(); shadows.clear(); crystalSpots.clear()
        crystals.forEach { if (it.isActive) GroundItemManager.destroy(it) }
        crystals.clear()
        Body(npc).init()
    }

    /** On open floor before him: he lies in the wall. */
    override fun dropsAt(l: Location): Location = dungeon.map.tile(npc.room, 7, 7)

    /** What is left of him, for as long as the floor stands: the wall is in his model, and without it there would be a hole. */
    class Body(of: NPC) : NPC(Dg.npc(BODY), of.location) {
        private var age = 0
        init { direction = of.direction; isWalks = false; setNeverWalks(true) }
        override fun handleTickActions() {
            // his fall, then again and again how he lies, for whoever comes in later
            if (age == 0) animate(Bosses.anim(13460)) else if (age > FALLS && age % 5 == 0) animate(Bosses.anim(13461))
            age++
        }
    }

    companion object {
        /** Ticks from the start of his stance: its end, and what falls when. */
        const val STANCE = 27
        const val CRYSTALS_LAND = 2
        const val ROCKS_DROP = 3
        const val ROCKS_LAND = 6
        const val ROCKS = 11
        /** How many rocks each throw of his breaks (4 or 5 in 2010, more from 15 March 2011 on). */
        private val BREAKS = 6..8
        private const val SLOW_IN = 10
        const val SLOW_FLIGHT = 4
        private const val MINING = 3
        /** A player puts a crystal in (a bot of the live game waits for it). */
        private const val PLACES = 551
        const val BODY = 9781
        private const val FALLS = 17
        const val SHADOW = 49269; const val DEBRIS = 49268
        const val IDLE = 49270; const val CHARGE = 49274
        /** Red, green, blue: the crystals and the lodestones they power. */
        val CRYSTALS = listOf(15752, 15751, 15750)
        val POWERED = listOf(51099, 51601, 51647)
        /** Each third's of those: blue, green, red. */
        private val COLOURS = listOf(2, 1, 0)

        /** Strength bonuses by combat level (Jagex's parameters 641, 643 and 965, the same for each style). */
        private val BONUS = listOf(54 to 11, 59 to 12, 65 to 14, 75 to 17, 88 to 21, 104 to 25, 122 to 30, 143 to 36, 168 to 43, 195 to 50, 225 to 59, 258 to 68,
            294 to 78, 333 to 88, 374 to 100)
        /**
         * His most by combat level: 13 at 122 (the wiki's 129 of the old life points, 2010 to 2012). The others, ours: his Strength bonus with
         * a Strength that grows with his level as the Rammernaut's does, set by that one.
         */
        fun most(level: Int): Int {
            val bonus = BONUS.last { it.first <= maxOf(level, 54) }.second
            return ((48.0 + level * 0.325) * (bonus + 64) / 640).roundToInt()
        }
    }
}

/**
 * Har'Lakk the Riftsplitter, by every revision of the wiki's pages of 2010 to 2012 and its pictures, Tip.It's, RSBandB's and
 * German guides of those years, the Smuggler's words, two live-game bots and Jagex's own files. An attack every five ticks
 * (npc parameter 14): a swipe at whoever he stands beside, or grey sludge from afar; as often the one as the other beside him,
 * but nothing but sludge at one who prays against melee or magic. Against Protect from Magic it takes prayer points in place of
 * life points, when it hits. He "will only rarely close in" (2011-07). Whoever is under him has him swing both arms
 * together: two blows at everyone under or beside him, through prayer, and those they hurt can use no protection prayer.
 *
 * Now and then he opens a portal over his target instead, three tiles by three, and what comes through falls there for 20
 * ticks (601's spots 2581 to 2586 last just that), working every other tick, the harder the longer the portal has been open,
 * whoever was in it before ("the damage compounds according to the actual time, not time of damage to player", 2011-07):
 * fire takes 5% of one's life points, then 10%, to 50% (2012-06 and 07; "500+ near the end" and "over 400" of some 990 fit);
 * miasma adds as much to one's poison; the third takes a level off every skill but Constitution, Prayer, Summoning and
 * Dungeoneering (2011-07), then two (Tip.It) and so on, down to 1. No prayer helps, nor is he or a familiar hurt. Whoever comes to a
 * halt where he cannot walk up to them has one over them at once; two standing close have more of them, one who prays against
 * magic fewer (Tip.It). Whoever stands in one has no other opened over them (a German guide, 2010-07). His death ends the
 * portals (Jagex's update of 2013-01-28 mended that they went on) and cures the poison he gave.
 *
 * Ours: a portal one attack in four (the fan server's), twice as often or half as often as above; miasma three times in six, fire twice, the third
 * once ("the most common", 2010-04; "fairly uncommon", 2012-01); a hit of sludge takes half of itself in prayer points (the fan server's); he walks up to
 * someone after one cast in ten; 8 ticks without protection prayers, as Bal'lak's, whose clap is the same (a fan server's too);
 * one who runs through him loses him one time in three;
 * his most between the levels known; which of the launch demons' animations is which attack's (told by eye). They are To'Kash's
 * and Bal'lak's too: until November 2010 the three moved alike (601's render set 1784).
 */
class HarLakk(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { SWIPE, SLUDGE, SWEEP, FIRE, MIASMA, DRAIN }
    class Portal(val type: Move, val tiles: Set<Location>, val since: Int)

    /** How often he has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    val most = most(npc.definition.combatLevel)
    val portals = ArrayList<Portal>()
    /** Players who may use no protection prayer, and until which tick. */
    val injured = HashMap<Player, Int>()
    private val poisoned = HashSet<Player>()
    private val drained = HashSet<Player>()
    private var portalAt = -100
    private var closingUntil = 0
    /** Where his target stood a tick ago, and whether that was under him. */
    private var stoodAt: Location? = null
    private var ranUnder: Player? = null

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(SWIPE))) {
        /** He casts from where he is, unless he is walking up to them; beside them he stops, so as not to walk on over them. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            val melee = CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            if (Bosses.gap(npc, victim.location) == 1) npc.walkingQueue.reset()
            if (melee == InteractionType.STILL_INTERACT || getWorldTicks() < closingUntil) return melee
            return CombatStyle.MAGIC.swingHandler.canSwing(entity, victim)
        }

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val t = victim as? Player ?: return -1
            keepPrayersOff()
            attack(t)
            npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
            npc.properties.combatPulse.setCombatFlags(t)
            return -1 // in a swing's place
        }
    }

    private fun attack(t: Player) {
        val praying = prays(t, PrayerType.PROTECT_FROM_MAGIC)
        when {
            OccultBosses.under(this).isNotEmpty() -> sweep()
            !rainedOn(t) && (cornered(t) || RandomFunction.random(portalIn(t, praying)) == 0) -> portal(t, PORTALS.random())
            inMelee(t) && !praying && !prays(t, PrayerType.PROTECT_FROM_MELEE) && RandomFunction.random(2) == 0 -> swipe(t)
            else -> {
                sludge(t)
                if (!inMelee(t) && !praying && RandomFunction.random(CLOSES_IN) == 0) closingUntil = getWorldTicks() + CLOSING
            }
        }
    }

    /** One attack in this many at [t] is a portal. */
    private fun portalIn(t: Player, praying: Boolean): Int {
        val close = party().any { it !== t && AbandonedBosses.near(it.location, t.location, 1) }
        return PORTAL_IN * (if (praying) 2 else 1) / (if (close) 2 else 1)
    }

    private fun prays(p: Player, type: PrayerType) = p.prayer.get(AncientCurses.inOpenBook(p, type))

    private fun rainedOn(p: Player) = portals.any { p.location in it.tiles }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        rain(now)
        keepPrayersOff()
        val t = target()?.takeIf { it in party() }
        val still = t != null && t.location == stoodAt
        stoodAt = t?.location
        if (t == null) { ranUnder = null; return false }
        val under = OccultBosses.under(this)
        val pulse = npc.properties.combatPulse
        if (under.isNotEmpty() && pulse.getNextAttack() < now) { sweep(); pulse.setNextAttack(npc.properties.attackSpeed) }
        else if (still && now >= portalAt + npc.properties.attackSpeed && !rainedOn(t) && under.isEmpty() && cornered(t)) {
            portal(t, PORTALS.random())
            pulse.setNextAttack(npc.properties.attackSpeed)
        }
        // "if done repeatedly in a team, the Riftsplitter will eventually focus on an other player" (running through him, 2011-07)
        val through = ranUnder
        ranUnder = t.takeIf { it in under }
        if (through === t && t !in under && RandomFunction.random(LOSES) == 0) party().filter { it !== t }.randomOrNull()?.let { pulse.attack(it) }
        return false
    }

    private fun rain(now: Int) {
        for (c in portals) {
            val age = now - c.since
            if (age > 0 && age % 2 == 0) for (p in party()) if (p.location in c.tiles) work(c.type, p, age / 2)
        }
        portals.removeIf { now - it.since >= PORTAL_TICKS }
    }

    /** What the [n]th fall from a portal does to [p]. */
    private fun work(type: Move, p: Player, n: Int) {
        val share = maxOf(1, (p.skills.maximumLifepoints * SHARE * n / 100.0).roundToInt())
        when (type) {
            Move.FIRE -> p.impactHandler.manualHit(npc, share, HitsplatType.NORMAL)
            Move.MIASMA -> {
                // a poison's hit is a fifth of its severity
                applyPoison(p, npc, minOf((getTimer<Poison>(p)?.severity ?: 0) + 5 * share, 5 * p.skills.maximumLifepoints))
                if (isPoisoned(p)) poisoned += p
            }
            else -> {
                drained += p
                for (s in DRAINED) if (p.skills.getLevel(s) > 1) p.skills.updateLevel(s, -n, 1)
            }
        }
    }

    /** Opens a portal of [type] on the 3 by 3 round [t]: nothing falls where nobody can stand ("Props can be used to reduce portal attack area", 2010-07). */
    fun portal(t: Player, type: Move) {
        val tiles = (-1..1).flatMap { x -> (-1..1).map { y -> t.location.transform(x, y, 0) } }.filter { !Bosses.blocked(it) }
        did(type)
        animate(npc, Bosses.anim(CAST))
        val (shout, spot) = when (type) {
            Move.FIRE -> "A flame portal will flush you out!" to 2581
            Move.MIASMA -> "Taste miasma!" to 2583
            else -> "This will cut you down to size!" to 2585
        }
        sendChat(npc, shout)
        portalAt = getWorldTicks()
        portals += Portal(type, tiles.toSet(), portalAt)
        // the two of a pair fall a little apart in time
        for (l in tiles) sendGraphics(Bosses.gfx(spot + RandomFunction.random(2)), l)
    }

    /** What [style] takes from [p] now, by the usual rolls. */
    private fun roll(p: Player, style: CombatStyle): Int =
        if (style.swingHandler.isAccurateImpact(npc, p, style)) CombatSwingHandler.rollHit(most) else 0

    /** [then] in [ticks], if he and [p] are still at it. */
    private fun after(ticks: Int, p: Player, then: () -> Unit) = runWorldTask(ticks) {
        if (npc.isActive && npc.skills.lifepoints > 0 && p in party()) then()
    }

    private fun did(m: Move) { done.merge(m, 1, Int::plus) }

    fun swipe(p: Player) {
        did(Move.SWIPE)
        animate(npc, Bosses.anim(SWIPE))
        val hit = if (prays(p, PrayerType.PROTECT_FROM_MELEE)) 0 else roll(p, CombatStyle.MELEE)
        after(1, p) { p.impactHandler.handleImpact(npc, hit, CombatStyle.MELEE) }
    }

    fun sludge(p: Player) {
        did(Move.SLUDGE)
        animate(npc, Bosses.anim(CAST))
        val flight = 60 + 5 * Bosses.gap(npc, p.location)
        Projectile.create(npc, p, Dg.spot(2579), 50, 30, 41, flight).send()
        p.graphics(Graphics(Dg.spot(2580), 0, flight))
        val hit = roll(p, CombatStyle.MAGIC)
        val drains = prays(p, PrayerType.PROTECT_FROM_MAGIC)
        after(flight / 30, p) {
            if (!drains) p.impactHandler.handleImpact(npc, hit, CombatStyle.MAGIC)
            else {
                p.impactHandler.handleImpact(npc, 0, CombatStyle.MAGIC)
                if (hit > 0) { p.skills.decrementPrayerPoints(((hit + 1) / 2).toDouble()); sendMessage(p, "Your prayer points feel drained.") }
            }
        }
    }

    /** Both arms swung together: two blows at everyone under or beside him. */
    fun sweep() {
        did(Move.SWEEP)
        animate(npc, Bosses.anim(SWEEP))
        for (p in party()) if (inMelee(p)) {
            val hits = listOf(roll(p, CombatStyle.MELEE), roll(p, CombatStyle.MELEE))
            after(1, p) {
                hits.forEach { p.impactHandler.manualHit(npc, it, HitsplatType.NORMAL) }
                if (hits.any { it > 0 }) {
                    if (injured.put(p, getWorldTicks() + INJURED_TICKS) == null) sendMessage(p, INJURED)
                    keepPrayersOff()
                }
            }
        }
    }

    /** The injured's protection prayers go out, the Deflect curses too; they are told when they try one. */
    private fun keepPrayersOff() {
        val now = getWorldTicks()
        for ((p, until) in injured.entries.toList()) {
            if (now >= until || !p.isActive) { injured.remove(p); continue }
            val lit = Ballak.PROTECTION.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }
            lit.forEach { p.prayer.toggle(it) }
            if (lit.isNotEmpty() && until - now < INJURED_TICKS) sendMessage(p, INJURED)
        }
    }

    /** Where his south-west corner can get to from where he first stood: the stacks of props and what is behind them stop him. */
    private val reach: Set<Location> by lazy {
        val b = dungeon.map.roomBase(npc.room); val size = npc.size()
        fun fits(l: Location) = l.x - b.x in 1..15 - size && l.y - b.y in 1..15 - size &&
            (0 until size).all { x -> (0 until size).all { y -> !Bosses.blocked(l.transform(x, y, 0)) } }
        val seen = hashSetOf(npc.location); val next = ArrayDeque(seen)
        while (next.isNotEmpty()) {
            val at = next.removeFirst()
            for (d in Direction.values()) at.transform(d.stepX, d.stepY, 0).let { if (it !in seen && fits(it)) { seen += it; next += it } }
        }
        seen
    }

    /** Whether he can get nowhere beside [p]. */
    fun cornered(p: Player): Boolean {
        val l = p.location; val size = npc.size()
        return reach.none { l.x - it.x in -1..size && l.y - it.y in -1..size }
    }

    override fun left(p: Player) {
        injured.remove(p)
        if (poisoned.remove(p)) curePoison(p)
        if (drained.remove(p)) for (s in DRAINED) if (p.skills.getLevel(s) < p.skills.getStaticLevel(s)) p.skills.setLevel(s, p.skills.getStaticLevel(s))
    }

    override fun dying() {
        portals.clear(); injured.clear()
        poisoned.forEach { curePoison(it) }; poisoned.clear()
    }

    companion object {
        /** An arm swung across, both arms swung together, and both flung wide and brought down. */
        private const val SWIPE = 13599
        private const val SWEEP = 13606
        private const val CAST = 13604
        const val PORTAL_TICKS = 20
        /** Of one's life points in a hundred, what each fall adds. */
        const val SHARE = 5
        const val INJURED_TICKS = 8
        const val INJURED = "You've been injured and can't use protection prayers!"
        private const val PORTAL_IN = 4
        private const val CLOSES_IN = 10
        private const val CLOSING = 10
        private const val LOSES = 3
        private val PORTALS = listOf(Move.MIASMA, Move.MIASMA, Move.MIASMA, Move.FIRE, Move.FIRE, Move.DRAIN)
        val DRAINED = (0 until Skills.NUM_SKILLS).filter { it !in setOf(Skills.HITPOINTS, Skills.PRAYER, Skills.SUMMONING, Skills.DUNGEONEERING) }

        /**
         * His max hits by combat level, ten times ours: the wiki's (2011-06 and 07) at 84, 117, 162 and 508; the others ours, on
         * a straight line from step to step ("up to 550" for each blow of the sweep at 472, 2010-09, fits it).
         */
        private val MOST = listOf(84 to 170, 117 to 212, 162 to 254, 205 to 293, 243 to 332, 283 to 370, 321 to 409, 358 to 448,
            397 to 487, 433 to 525, 472 to 564, 508 to 603, 547 to 642, 582 to 681)
        fun most(level: Int): Int = ((MOST.lastOrNull { it.first <= level } ?: MOST.first()).second / 10.0).roundToInt()
    }
}

/**
 * Lexicus Runewright, by every revision of the wiki's pages of 2010 to 2012 and its picture of 2010-04-16, Sonic's, Tip.It's
 * and other guides of those years, the Smuggler's words, three live-game bots and Jagex's own files. An attack every four
 * ticks (npc parameter 14): glowing words from his book (magic) most of the time, now and then its pages (ranged), and the
 * book itself at whoever he stands beside; each is stopped by its own protection prayer. He comes up to those he fights ("WILL
 * try to move towards you", Sonic; "if he is one space from player he is very likely to step closer", 2010-05). A third of what
 * melee does to him rebounds, rounded down, a message with it even when it is nothing (2010-07).
 *
 * "Almanac army, attack!" as the fight starts and each time he has teleported: two tomes a player ("solo summons 2 tomes at a
 * time, and 10 per summon in a 5:5 team", Sonic), fewer from his low levels (Jagex, 2011-03-15), near the players (2010-04),
 * and they stay until killed. [Tome] has theirs. After it he fights nobody till he is confronted again (2010-04 on).
 *
 * "Book barrage!", in an attack's place: glowing books leave the shelves, through any wall, for the spot each player stands on
 * as he calls, and burst there three seconds later. Every book hurts by itself, up to a fifth of 990 life points ("up to 200
 * damage per book", 2010-06 to 2012-07; "over 200" after; "large damage proportional to his level", 2010-05), whatever anyone
 * prays, those close by too ("will stack if multiple books splashes a single player in radius"), and a familiar for 1000.
 *
 * He teleports "a fixed number of times" (2010-06 to 2012-07), "after losing certain percentages of his life points" (2016-05),
 * by 601's own animations (13499 up and away, 13500 down), and now and then with nobody to fight, shouting for an army that
 * does not come (2010-07, 2014-11): here half a minute after the last blow either way, so also when the one he is after stays
 * behind the shelves, which stop his words as they stop arrows.
 *
 * Ours: the marks, each fifth of his life points; where he comes down (the fan server's: the middle and the four corner bays);
 * one tome a player from the two lowest of his levels; two to four books a player ("two or more", "three", "about 3-4"), a
 * tile's reach, half a book's most at least and 25 at most; how often each attack comes; 13471, his arm in the air over
 * the open book, for the shouts (nobody tells what it is); his most between and past the levels known.
 */
class Lexicus(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { SLAM, WORDS, PAGES, BARRAGE, ARMY, TELEPORT }
    class Book(val at: Location, val bursts: Int)

    /** How often he has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    val most = most(npc.definition.combatLevel)
    private val tier = npc.id - Dg.npc(FIRST)
    val books = ArrayList<DungeonMonster>()
    /** The barrage's books on their way. */
    val barrage = ArrayList<Book>()
    /** The teleports he has left. */
    var marks = MARKS; private set
    private var met = false
    private var sinceBarrage = 0
    private var closingUntil = 0
    /** The tick of the last blow he struck or took. */
    private var blow = getWorldTicks()
    /** The tick he left at, while he is about his teleport. */
    private var leftAt = -1

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13469)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13470), Bosses.gfx(2424), bursting(2426), shot(2425)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13470), Bosses.gfx(2408), bursting(2410), shot(2409)),
    ) {
        /** He casts from where he is, but walks up to one a step away, or to anyone while he is closing in. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            val melee = CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            if (melee == InteractionType.STILL_INTERACT) return melee
            val between = npc.properties.combatPulse.getNextAttack() > getWorldTicks()
            if (between && (getWorldTicks() < closingUntil || Bosses.gap(npc, victim.location) == 2)) return melee
            return super.canSwing(entity, victim)
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val pulse = npc.properties.combatPulse
            blow = getWorldTicks()
            if (++sinceBarrage > BARRAGE_AFTER && RandomFunction.random(BARRAGE_IN) == 0) {
                bookBarrage()
                pulse.setNextAttack(npc.properties.attackSpeed)
                pulse.setCombatFlags(victim)
                return -1 // in a swing's place
            }
            val beside = victim != null && CombatStyle.MELEE.swingHandler.canSwing(npc, victim) == InteractionType.STILL_INTERACT
            val what = if (beside && RandomFunction.random(2) == 0) Move.SLAM else if (RandomFunction.random(PAGES_IN) == 0) Move.PAGES else Move.WORDS
            if (!beside && RandomFunction.random(CLOSES_IN) == 0) closingUntil = getWorldTicks() + CLOSING
            did(what)
            next = attacks[what.ordinal]
            return super.swing(entity, victim, state)
        }
    }

    private fun did(m: Move) { done.merge(m, 1, Int::plus) }

    /** What a player's melee does to him, as it lands: a third goes back. */
    override fun takes(hit: Int, state: BattleState?): Int {
        blow = getWorldTicks()
        val p = state?.attacker as? Player ?: return hit
        if (state.style != CombatStyle.MELEE) return hit
        sendMessage(p, "The Librarimancer reflects some of your damage at you!")
        p.impactHandler.manualHit(npc, minOf(hit, npc.skills.lifepoints) / 3, HitsplatType.NORMAL)
        return hit
    }

    /** Nobody reaches him between two places. */
    override fun attackable(by: Entity, message: Boolean): Boolean = leftAt < 0

    override fun tick(): Boolean {
        val now = getWorldTicks()
        books.removeIf { !it.isActive || it.skills.lifepoints <= 0 }
        burst(now)
        if (leftAt >= 0) return true
        if (npc.skills.lifepoints * (MARKS + 1) <= npc.skills.maximumLifepoints * marks) {
            while (npc.skills.lifepoints * (MARKS + 1) <= npc.skills.maximumLifepoints * marks) marks--
            teleport()
            return true
        }
        if (!met && fighting() && target() in party()) {
            met = true
            blow = now
            animate(npc, Bosses.anim(CALL))
            army()
            npc.properties.combatPulse.setNextAttack(PAUSE)
        }
        if (now - blow < IDLE) return false
        teleport(true)
        return true
    }

    /** His call, and [each] tomes a player two ticks on. */
    fun army(each: Int = if (tier < FEWER) 1 else 2) {
        npc.sendChat("Almanac army, attack!")
        did(Move.ARMY)
        runWorldTask(2) { if (npc.isActive && npc.skills.lifepoints > 0) for (p in party()) repeat(each) { tome(p, it == 0) } }
    }

    /** A tome out of the air near [p], with a [sound] or without. */
    private fun tome(p: Player, sound: Boolean) {
        val free = FurnishedBosses.free(this).filter { l -> Bosses.gap(p, l) in 1..5 && books.none { it.location == l } && CombatSwingHandler.isProjectileClipped(p, l, false) }
        val at = free.shuffled().minByOrNull { maxOf(Bosses.gap(p, it), 2) } ?: p.location
        val b = DungeonMonster(Dg.npc(TOMES + 3 * tier + RandomFunction.random(3)), at, dungeon, npc.room)
        b.summoned = true
        b.fight = Tome(b, this)
        b.init()
        animate(b, Bosses.anim(if (sound) 13482 else 13483))
        b.attack(p)
        b.properties.combatPulse.setNextAttack(PAUSE)
        books += b
    }

    /** Books from the shelves to where each of the party stands. */
    fun bookBarrage() {
        npc.sendChat("Book barrage!")
        animate(npc, Bosses.anim(CALL))
        did(Move.BARRAGE)
        sinceBarrage = 0
        val from = FurnishedBosses.find(this, SHELVES)
        for (at in party().map { it.location }) repeat(2 + RandomFunction.random(3)) {
            barrage += Book(at, getWorldTicks() + FLIGHT)
            // 13503 draws the book 320 units under its path: 155 puts it by a shelf's top, 107 at a player's chest
            from.randomOrNull()?.let { Projectile.create(it.location, at, Dg.spot(2422), 155, 107, 20, 30 * FLIGHT, 0, 0).send() }
        }
    }

    private fun burst(now: Int) {
        val due = barrage.filter { now >= it.bursts }.ifEmpty { return }
        barrage.removeAll(due)
        due.map { it.at }.distinct().forEach { sendGraphics(Bosses.gfx(2423), it) }
        for (p in party()) {
            for (b in due) if (AbandonedBosses.near(p.location, b.at, SPLASH)) p.impactHandler.manualHit(npc, RandomFunction.random((mostBook + 1) / 2, mostBook + 1), HitsplatType.NORMAL)
            val f = p.familiarManager.familiar ?: continue
            if (due.any { AbandonedBosses.near(f.location, it.at, SPLASH) }) f.impactHandler.manualHit(npc, FAMILIAR, HitsplatType.NORMAL)
        }
    }
    val mostBook = minOf(most, BOOK)

    /** Up and away, down in another part of the room, and his call; when he is [alone] no tome answers it. */
    fun teleport(alone: Boolean = false) {
        leftAt = getWorldTicks()
        did(Move.TELEPORT)
        stopFighting()
        npc.walkingQueue.reset()
        npc.properties.isRetaliating = false // a blow on its way does not have him fight from the air
        animate(npc, Bosses.anim(13499)); npc.graphics(Bosses.gfx(1576))
        runWorldTask(3) {
            if (!npc.isActive || npc.skills.lifepoints <= 0) return@runWorldTask
            places().filter { !AbandonedBosses.near(it, npc.location, 3) }.randomOrNull()?.let { npc.properties.teleportLocation = it }
            animate(npc, Bosses.anim(13500)); npc.graphics(Bosses.gfx(1577))
            if (alone) npc.sendChat("Almanac army, attack!") else army()
        }
        runWorldTask(6) { leftAt = -1; blow = getWorldTicks(); npc.properties.isRetaliating = true }
    }

    /** Where he may come down: the free tile nearest each of [TELEPORTS], none a player's. */
    fun places(): List<Location> {
        val free = FurnishedBosses.free(this) - party().map { it.location }.toSet()
        return TELEPORTS.mapNotNull { (x, y) -> dungeon.map.tile(npc.room, x, y).let { m -> free.minByOrNull { it.getDistance(m) } } }
    }

    /** They fall with him (2010-07: "deactivated as soon as Lexicus is defeated"). */
    override fun dying() { barrage.clear(); books.filter { it.isActive && it.skills.lifepoints > 0 }.forEach { it.skills.lifepoints = 0; it.startDeath(npc) }; books.clear() }

    /**
     * A tome of his army (Strength, Ranging or Magic), of the step he is of his fourteen (the level 169 one's were 39 and 29, 2011-06). All
     * three hit from afar, that of Strength too ("renowned as one of the monsters to use melee at a very long range"), every five
     * ticks (npc parameter 14), and protection prayers stop only part. Any hit kills it: it has one life point.
     * Ours: its most, the wiki's 74 of the level 169 one's by his at other levels; its aim; the part a prayer lets through (a fan server's).
     */
    class Tome(npc: DungeonMonster, private val of: Lexicus) : BossFight(npc) {
        val most = (of.most * 74 / 263.0).roundToInt()
        private val attack = when ((npc.id - Dg.npc(TOMES)) % 3) {
            0 -> SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13479))
            1 -> SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13480), null, bursting(2410), shot(2409))
            else -> SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13480), null, bursting(2426), shot(2425))
        }
        override val handler = object : MultiSwingHandler(false, attack) {
            override fun canSwing(entity: Entity, victim: Entity): InteractionType? = CombatStyle.RANGE.swingHandler.canSwing(entity, victim)
            /** As sure as his own blows: "the books hit very often" (2010-05 to 2012-07), which no level of theirs would. */
            override fun calculateAccuracy(entity: Entity?): Int = attack.handler.calculateAccuracy(of.npc)
            override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
            override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
        }

        /** The engine stops a prayed-against hit whole: its part comes back. */
        override fun formatHit(state: BattleState, hit: Double): Double {
            val p = state.victim as? Player ?: return hit
            return if (state.estimatedHit > 0 && p.hasProtectionPrayer(attack.style)) state.estimatedHit * THROUGH else hit
        }
    }

    companion object {
        const val FIRST = 9842
        const val TOMES = 9856
        val SHELVES = listOf(49280, 49281, 49282)
        val TELEPORTS = listOf(8 to 7, 3 to 3, 3 to 12, 12 to 12, 12 to 3)
        const val MARKS = 4
        /** Ticks from the barrage's shout to its books' bursting. */
        const val FLIGHT = 5
        const val SPLASH = 1
        const val THROUGH = 0.6
        private const val CALL = 13471
        /** How many of his levels, from the lowest, call fewer tomes. */
        private const val FEWER = 2
        private const val BOOK = 25
        private const val FAMILIAR = 100
        private const val PAUSE = 5
        private const val IDLE = 50
        private const val BARRAGE_AFTER = 2
        private const val BARRAGE_IN = 6
        private const val PAGES_IN = 4
        private const val CLOSES_IN = 4
        private const val CLOSING = 6

        /** Words or pages in flight, and their bursting where the flight ends. */
        private fun shot(spot601: Int): Projectile = Projectile.create(null as Entity?, null, Dg.spot(spot601), 40, 40, 41, 35)
        private fun bursting(spot601: Int) = Graphics(Dg.spot(spot601), 40)

        /** His max hits by combat level, ten times ours: the wiki's (2011-06); between and past them ours, on the same line. */
        fun most(level: Int): Int = ((205 + (263 - 205) * (level - 108) / (169 - 108).toDouble()) / 10).roundToInt()
    }
}

/**
 * Sagittare, by the wiki's pages of 2010 to 2012, Tip.It's and other guides of those years, Jagex's updates of 2010 and 2011
 * and Jagex's own files. He holds a spiral path over a pit and never walks: he shoots across the gaps every three ticks, a
 * tick later after the arrows that hinder. Protect from Missiles is up all fight, so ranged does nothing to him.
 *
 * Half his shots are ranged and half magic, whatever one prays: a plain arrow; barbed arrows at everyone, that may stop one's
 * running even through Protect from Missiles; an arrow of ice, at one or at everyone; freezing arrows at everyone, that hold
 * whom they hurt (so Protect from Magic stops them whole). At each fifth of his life points, and once more at his last life
 * point, "Back off!" and "Arrow-rain!": he teleports away and arrows fall where he stood, on everyone within two squares,
 * through prayer, holding them and stopping their running. The blow that would kill him leaves him that last life point;
 * anything that hurts him after it (poison, a Deflect curse, a hit already on its way) kills him before he is off.
 *
 * Jagex 2011-03-15: "Sagittare will now teleport closer to the player to prevent excessive running". A guide of 2011-07 has him
 * go from the outer path to the inner and then the middle, the wiki his last teleport always to the middle.
 *
 * Ours: how often each shot (the fan server has each as often); the barbs take half the time (the fan server's); the ticks
 * of the rain's parts (the fan server's, which fit his animations to the tick) and its damage, from a tenth of his most to all
 * of it (the fan server's); how far off he lands, and inward three times in four.
 */
class Sagittare(npc: DungeonMonster) : BossFight(npc) {
    /** His shots: how often of ten, the style, whether at everyone, the ticks to his next, his animation, the arrow on his bow and in flight, and the cycle it leaves the string. */
    enum class Shot(val weight: Int, val style: CombatStyle, val all: Boolean, val ticks: Int, val anim: Int, val drawn: Int, val leaves: Int) {
        ARROW(3, CombatStyle.RANGE, false, 3, QUICK, 2532, 28),
        BARBS(2, CombatStyle.RANGE, true, 4, FULL, 2539, 42),
        ICE(1, CombatStyle.MAGIC, false, 3, FULL, 2534, 42),
        ICE_ALL(2, CombatStyle.MAGIC, true, 3, FULL, 2534, 42),
        FREEZE(2, CombatStyle.MAGIC, true, 4, FULL, 2536, 42),
    }

    /** How often he has done each. */
    val done = EnumMap<Shot, Int>(Shot::class.java)
    val most = most(npc.definition.combatLevel)

    /** The fifths of his life points still to pass, and how many arrow rains there have been. */
    var marks = 4; private set
    var rains = 0; private set
    /** Down to his last life point, and whether the rain for it has begun. */
    var last = false; private set
    private var lastRain = false
    /** The rain's middle and the tick it began, while it goes on. */
    var rain: Pair<Location, Int>? = null; private set
    private var foe: Player? = null

    /** Whom he holds, who may not run, and until which tick. */
    private val held = HashMap<Player, Int>()
    val injured = HashMap<Player, Int>()
    private val toldAt = HashMap<Player, Int>()

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(QUICK))) {
        /** From anywhere in his room that a shot reaches; on his own tile too, or whoever stood there were safe, as he never steps off it. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? = when {
            victim.location == npc.location -> InteractionType.STILL_INTERACT
            sees(victim) -> isAttackable(entity, victim)
            else -> InteractionType.NO_INTERACT
        }

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val t = victim as? Player ?: return -1
            if (rain == null) {
                val shot = pick()
                shoot(shot, t)
                npc.properties.combatPulse.setNextAttack(shot.ticks)
                npc.properties.combatPulse.setCombatFlags(t)
            }
            return -1 // in a swing's place
        }
    }

    private fun sees(e: Entity) = e.location == npc.location || dungeon.map.roomAt(e.location) == npc.room && CombatSwingHandler.isProjectileClipped(npc, e, false)

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true)
        npc.aggressiveHandler?.radius = 16 // the whole room (ours): he comes to nobody
        npc.properties.protectStyle = CombatStyle.RANGE
    }

    private fun pick(): Shot {
        var n = RandomFunction.random(Shot.values().sumOf { it.weight })
        return Shot.values().first { n -= it.weight; n < 0 }
    }

    /** [shot] at [t], or at everyone he sees. */
    fun shoot(shot: Shot, t: Player) {
        done.merge(shot, 1, Int::plus)
        animate(npc, Bosses.anim(shot.anim))
        npc.graphics(Graphics(Dg.spot(shot.drawn), 96))
        for (p in if (shot.all) party().filter { it === t || sees(it) } else listOf(t)) {
            val lands = shot.leaves + 10 + 5 * Bosses.gap(npc, p.location)
            if (p.location != npc.location) Projectile.create(npc, p, Dg.spot(shot.drawn + 1), 65, 50, shot.leaves, lands, 5, 11).send()
            var hit = if (shot.style.swingHandler.isAccurateImpact(npc, p, shot.style)) CombatSwingHandler.rollHit(most) else 0
            val prayer = AncientCurses.inOpenBook(p, if (shot.style == CombatStyle.MAGIC) PrayerType.PROTECT_FROM_MAGIC else PrayerType.PROTECT_FROM_MISSILES)
            if (p.prayer.get(prayer)) {
                AncientCurses.deflect(p, npc, shot.style, hit)
                hit = 0
            }
            after(maxOf(1, lands / 30), p) {
                p.impactHandler.handleImpact(npc, hit, shot.style)
                if (shot == Shot.BARBS && RandomFunction.random(2) == 0) {
                    p.graphics(Bosses.gfx(2541))
                    injure(p)
                }
                if (shot == Shot.FREEZE && hit > 0 && hold(p)) {
                    p.graphics(Bosses.gfx(2538))
                    playGlobalAudio(p.location, FREEZES)
                }
            }
        }
    }

    /** [then] in [ticks], if he and [p] are still at it. */
    private fun after(ticks: Int, p: Player, then: () -> Unit) = runWorldTask(ticks) {
        if (npc.isActive && npc.skills.lifepoints > 0 && p in party()) then()
    }

    /** Holds [p] to the spot, unless they are held or were just now; [surely], even then. */
    private fun hold(p: Player, surely: Boolean = false): Boolean {
        if (surely) { removeTimer(p, "frozen"); removeTimer(p, "frozen:immunity") }
        else if (hasTimerActive<Frozen>(p) || hasTimerActive<FrozenImmunity>(p)) return false
        registerTimer(p, spawnTimer<Frozen>(HOLD, true, false))
        p.walkingQueue.reset()
        held[p] = getWorldTicks() + HOLD
        toldAt[p] = getWorldTicks() + 1
        sendMessage(p, "You are bound to the spot.")
        return true
    }

    /** [p] can't run for a while. */
    private fun injure(p: Player) {
        if (injured.put(p, getWorldTicks() + NO_RUN) == null) sendMessage(p, "You have been injured and cannot run.")
        p.walkingQueue.isRunDisabled = true
    }

    private fun mend(p: Player) { if (injured.remove(p) != null) p.walkingQueue.isRunDisabled = false }

    override fun attackable(by: Entity, message: Boolean): Boolean = rain == null

    override fun takes(hit: Int, state: BattleState?): Int {
        if (last || hit < npc.skills.lifepoints) return hit
        last = true
        return npc.skills.lifepoints - 1
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        for ((p, until) in injured.entries.toList()) if (now >= until || !p.isActive || p.skills.lifepoints <= 0) mend(p)
        held.entries.removeIf { (p, until) -> now >= until || p.skills.lifepoints <= 0 }
        for (p in held.keys) if (p.walkingQueue.isMoving) {
            p.walkingQueue.reset()
            if (now >= toldAt.getOrDefault(p, 0)) { toldAt[p] = now + 5; sendMessage(p, "A magical force stops you from moving.") }
        }
        rain?.let { (at, since) -> rainOn(at, now - since); return true }
        val lp = npc.skills.lifepoints
        if (lp <= 1) last = true
        var due = last && !lastRain
        while (marks > 0 && lp * 5 <= npc.skills.maximumLifepoints * marks) { marks--; due = true }
        if (!due) return false
        if (last) { lastRain = true; marks = 0 }
        foe = target()
        rains++
        rain = npc.location to now
        stopFighting()
        npc.sendChat("Back off!")
        return true
    }

    /** [n] ticks into the rain round [at]. */
    private fun rainOn(at: Location, n: Int) {
        stopFighting()
        when (n) {
            2 -> { npc.sendChat("Arrow-rain!"); animate(npc, Bosses.anim(RAIN)); npc.graphics(Graphics(Dg.spot(2542), 93)) }
            5 -> { animate(npc, Bosses.anim(8939)); npc.graphics(Bosses.gfx(1576)) }
            7 -> {
                // the middle one from beside: the client loses a shot that goes nowhere (it divides by the way it has to go)
                for (x in -1..1) for (y in -1..1) Projectile.create(if (x == 0 && y == 0) at.transform(1, 0, 0) else at, at.transform(x, y, 0), Dg.spot(2533), 250, 0, 0, 30, 0, 0).send()
                npc.properties.teleportLocation = landing()
                animate(npc, Bosses.anim(8941)); npc.graphics(Bosses.gfx(1577))
            }
            8 -> {
                rain = null
                for (p in party()) if (AbandonedBosses.near(p.location, at, 2)) {
                    p.impactHandler.manualHit(npc, maxOf(1, most / 10) + RandomFunction.random(most - maxOf(1, most / 10) + 1), HitsplatType.NORMAL)
                    hold(p, surely = true)
                    injure(p)
                }
                (foe?.takeIf { it in party() } ?: party().filter { sees(it) }.randomOrNull())?.let {
                    npc.attack(it)
                    npc.properties.combatPulse.setNextAttack(2)
                }
                foe = null
            }
        }
    }

    /** Every tile of the spiral, by the steps to it from the door. */
    val path: Map<Location, Int> by lazy {
        val seen = LinkedHashMap<Location, Int>()
        for (x in 7..8) seen[dungeon.map.tile(npc.room, x, 1)] = 0
        val next = ArrayDeque(seen.keys)
        while (next.isNotEmpty()) {
            val at = next.removeFirst()
            for (d in Direction.values()) Bosses.step(at, d.stepX, d.stepY)?.let { if (it !in seen && dungeon.map.roomAt(it) == npc.room && !door(it)) { seen[it] = seen.getValue(at) + 1; next += it } }
        }
        seen
    }
    private fun door(l: Location) = dungeon.map.roomBase(npc.room).let { l.x - it.x !in 1..14 || l.y - it.y !in 1..14 }

    /** Where he teleports to: a short walk along the spiral from whom he fights, more often inward; the last time to its middle. */
    private fun landing(): Location {
        val free = path.keys.filter { l -> party().none { it.location == l } }
        if (last) (7..8).flatMap { x -> (7..8).map { y -> dungeon.map.tile(npc.room, x, y) } }.filter { it in free }.randomOrNull()?.let { return it }
        val here = path[foe?.takeIf { it in party() }?.location] ?: path[npc.location] ?: 0
        val inward = free.filter { path.getValue(it) - here in WALK }
        val outward = free.filter { here - path.getValue(it) in WALK }
        return (if (outward.isEmpty() || inward.isNotEmpty() && RandomFunction.random(4) != 0) inward else outward).randomOrNull() ?: npc.location
    }

    override fun left(p: Player) {
        mend(p); toldAt.remove(p)
        if (held.remove(p) != null) removeTimer(p, "frozen")
    }

    override fun dying() {
        rain = null
        injured.keys.toList().forEach { mend(it) }
    }

    companion object {
        /** A quick arrow, a slower one off a full draw, and one shot straight up. */
        private const val QUICK = 13276
        private const val FULL = 13271
        private const val RAIN = 13270
        /** Tip.It: "for about 5-10 seconds"; 4.8 measured in 2026 (wiki). */
        const val HOLD = 8
        /** 9 seconds, measured in 2026 (wiki). */
        const val NO_RUN = 15
        /** The sound of an animation by his ice's burst that no spot plays (ours). */
        private const val FREEZES = 9061
        /** How many steps along the spiral he lands from whom he fights. */
        val WALK = 8..16
        /** His most hit by combat level, ten times ours: the wiki's (2010-05 to 2011-08) to 201, past it ours, on the same line. */
        private val MOST = listOf(5 to 60, 67 to 120, 96 to 149, 134 to 184, 201 to 221, 483 to 430)
        fun most(level: Int): Int {
            val (a, b) = MOST.zipWithNext().firstOrNull { level <= it.second.first } ?: MOST.zipWithNext().last()
            return ((a.second + (b.second - a.second).toDouble() * (level - a.first) / (b.first - a.first)) / 10).roundToInt()
        }
    }
}

/**
 * Night-gazer Khighorahk, by the wiki's pages of 2010 to 2012, Tip.It's bestiary and forum guide and other guides of those years,
 * Jagex's updates, bots of the live game and Jagex's own files (the package's README has each source). A stalker rooted in the middle
 * of a dark room. Only light lets him be hurt: each of the four pillars in the corners that burns lets a quarter of the damage
 * through, none lit nothing. They need no tinderbox, go out one by one, sooner the larger the party, and hurt whoever is within
 * two squares as they do, through prayer.
 *
 * An attack every four ticks, or as long as his animation takes: his magic, weak, that Protect from Magic stops; now and then the
 * goo of his eye, stronger, that comes half through Protect from Missiles. Beside him one risks his slam: he rises in a sphere of
 * blue and crashes down three seconds later, on whoever was there and still is, for up to three quarters of their life points
 * whatever his level and their prayer, and throws them off; whoever has come since is only thrown. His spin flings goo at
 * everyone, which Protect from Magic stops, and takes three tenths of their run energy, which nothing stops; it blows pillars out.
 *
 * Killed, he rises once more as another, a little lower and with four fifths of the life points but whole: the pillars all light
 * themselves and stay lit, he floats about the room, and his eye may flash: a spell that stuns whom it reaches, through Protect
 * from Magic too, though that stops its damage.
 *
 * Ours: how often each attack; that half of the goo comes through; one pillar in two blown out by the spin; the fan server's 30
 * seconds less 3 a player for a pillar and up to a quarter of one's life points as it goes out; thrown two squares (the fan server's);
 * where he floats, and that he stays with whoever is beside him and comes up to nobody (a party that keeps off is never slammed).
 */
class NightGazer(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { MAGIC, GOO, SPIN, SLAM, FLASH }

    /** How often he has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    /** The most his magic does, and his goo; in his second form no less. */
    val most = most(npc.definition.combatLevel)
    val mostGoo = (most(npc.definition.combatLevel) * 4 / 3.0).roundToInt()

    var second = false; private set
    /** Down for the first time: he rises again on his next tick. */
    private var down = false
    /** Each lit pillar and the tick it goes out. */
    val lit = HashMap<Location, Int>()
    private val pillars = ArrayList<Location>()
    private var last: Move? = null
    private var busyUntil = 0
    private var stillUntil = 0
    /** Whom he has stunned, and until which tick he holds them. */
    val held = HashMap<Player, Int>()
    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13431))) {
        /** From anywhere in his room, whoever is under him too. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? = when {
            dungeon.map.roomAt(victim.location) != npc.room -> InteractionType.NO_INTERACT
            Bosses.gap(npc, victim.location) == 0 || isProjectileClipped(entity, victim, false) -> isAttackable(entity, victim)
            else -> InteractionType.NO_INTERACT
        }

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val t = victim as? Player ?: return -1
            if (getWorldTicks() < busyUntil) return -1
            start(pick(), t)
            npc.properties.combatPulse.setNextAttack(busyUntil - getWorldTicks())
            npc.properties.combatPulse.setCombatFlags(t)
            return -1 // in a swing's place
        }
    }

    override fun spawned() {
        pillars += FurnishedBosses.find(this, listOf(PILLAR)).map { it.location }
        rooted()
    }

    /** His own fight never walks him: his second form floats as [float] has it. */
    private fun rooted() {
        npc.isWalks = false; npc.setNeverWalks(true)
        npc.aggressiveHandler?.radius = 16 // the whole room (ours): he comes to nobody
    }

    private fun pick(): Move {
        if (last != Move.SLAM && RandomFunction.random(2) == 0 && party().any(::inMelee)) return Move.SLAM
        val n = RandomFunction.random(20)
        return when { n < 3 -> Move.SPIN; n < 7 -> Move.GOO; second && n < 10 -> Move.FLASH; else -> Move.MAGIC }
    }

    /** [move], at [t] if it is at one. */
    fun start(move: Move, t: Player) {
        done.merge(move, 1, Int::plus)
        last = move
        busyUntil = getWorldTicks() + when (move) {
            Move.MAGIC -> { act(if (second) 13430 else 13431); shoot(t, CombatStyle.MAGIC, most, 47); 4 }
            Move.GOO -> { act(if (second) 13496 else 13432); shoot(t, CombatStyle.RANGE, mostGoo, 32); 4 }
            Move.SPIN -> spin()
            Move.SLAM -> slam()
            Move.FLASH -> flash(t)
        }
        if (move == Move.MAGIC || move == Move.GOO) return // he floats on
        stillUntil = busyUntil
        floating = null; npc.walkingQueue.reset()
    }

    /** Animation [id601], that his blocks do not cut short. */
    private fun act(id601: Int) = npc.animator.forceAnimation(Animation(Dg.seq(id601), Animator.Priority.HIGH))

    /** Goo from his eye at [p], leaving it at cycle [leaves]. */
    private fun shoot(p: Player, style: CombatStyle, most: Int, leaves: Int, then: () -> Unit = {}) {
        val lands = leaves + 10 + 5 * Bosses.gap(npc, p.location)
        Projectile.create(npc, p, Dg.spot(2385), 60, 16, leaves, lands).send()
        val hit = blast(p, style, most).second
        after(maxOf(1, lands / 30)) {
            if (p !in party()) return@after
            p.graphics(Bosses.gfx(2386))
            p.impactHandler.handleImpact(npc, hit, style)
            then()
        }
    }

    /** Whether he hits [p] with [style], and for how much through their prayer. */
    private fun blast(p: Player, style: CombatStyle, most: Int): Pair<Boolean, Int> {
        val lands = style.swingHandler.isAccurateImpact(npc, p, style)
        val hit = if (lands) CombatSwingHandler.rollHit(most) else 0
        val prayer = AncientCurses.inOpenBook(p, if (style == CombatStyle.MAGIC) PrayerType.PROTECT_FROM_MAGIC else PrayerType.PROTECT_FROM_MISSILES)
        if (!p.prayer.get(prayer)) return lands to hit
        AncientCurses.deflect(p, npc, style, hit)
        return lands to if (style == CombatStyle.RANGE) hit / 2 else 0
    }

    /** His first form rises before it and settles after; his second is up already. */
    private fun spin(): Int {
        val up = if (second) 0 else RISE
        if (second) act(13425) else { act(13423); after(RISE) { act(13425) } }
        after(up) { npc.graphics(Bosses.gfx(2384)) }
        after(up + 2) {
            for (p in party()) shoot(p, CombatStyle.MAGIC, mostGoo, 10) { p.settings.updateRunEnergy(30.0) }
            if (!second) lit.keys.filter { RandomFunction.random(2) == 0 }.forEach(::goOut)
        }
        if (!second) after(up + SPIN) { act(13422) }
        return if (second) SPIN else RISE + SPIN + 2
    }

    /** Whether he is about to come down on all beside him. */
    val slamming: Boolean get() = last == Move.SLAM && getWorldTicks() < busyUntil

    private fun slam(): Int {
        val near = party().filter(::inMelee)
        act(if (second) 13427 else 13429); npc.graphics(Bosses.gfx(2390))
        after(2) { act(if (second) 13426 else 13428); npc.graphics(Bosses.gfx(2391)) }
        after(CRASH) {
            for (p in party().filter(::inMelee)) {
                throwOff(p)
                if (p in near) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(p.skills.maximumLifepoints * 3 / 4), HitsplatType.NORMAL)
            }
        }
        return 6
    }

    private fun throwOff(p: Player) {
        val c = npc.centerLocation
        val dx = (p.location.x - c.x).sign
        val dy = if (dx == 0 && p.location.y == c.y) -1 else (p.location.y - c.y).sign
        var to = p.location
        repeat(THROWN) { to = Bosses.step(to, dx, dy)?.takeIf { dungeon.map.roomAt(it) == npc.room } ?: to }
        p.walkingQueue.reset()
        if (to == p.location) animate(p, FLYING) else forceMove(p, p.location, to, 0, 30, Direction.getDirection(-dx, -dy), FLYING)
    }

    /** The glint in his eye, and the spell that stuns [t] if it gets to them. */
    private fun flash(t: Player): Int {
        act(13433); npc.graphics(Bosses.gfx(2388))
        after(3) {
            if (t !in party()) return@after
            val (reached, hit) = blast(t, CombatStyle.MAGIC, most)
            t.impactHandler.handleImpact(npc, hit, CombatStyle.MAGIC)
            if (reached) stun(t)
        }
        return 5
    }

    private fun stun(p: Player) {
        held[p] = getWorldTicks() + HELD
        p.walkingQueue.reset()
        p.pulseManager.clear()
        p.locks.lockMovement(HELD)
        p.clocks[Clocks.STUN] = getWorldTicks() + STUN
        playAudio(p, Sounds.STUNNED_2727)
        sendMessage(p, "You've been stunned.")
    }

    /** Whom he has stunned can't fight either. */
    override fun attackable(by: Entity, message: Boolean): Boolean {
        if (by !is Player || by !in held || !isStunned(by)) return true
        if (message) sendMessage(by, "You're stunned.")
        return false
    }

    override fun hit(state: BattleState) {
        if (second) return
        state.estimatedHit = through(state.estimatedHit)
        if (state.secondaryHit > 0) state.secondaryHit = through(state.secondaryHit)
    }

    /** What the light lets through of [hit]. */
    private fun through(hit: Int) = if (hit <= 0) hit else hit * lit.size / 4

    override fun takes(hit: Int, state: BattleState?): Int {
        if (second) return hit
        if (down) return 0
        val taken = if (state == null) (hit * lit.size + 3) / 4 else hit // a swing's is cut as it is made; this comes at most his life points, so up, or it could never kill
        if (taken < npc.skills.lifepoints) return taken
        down = true
        return npc.skills.lifepoints - 1
    }

    /** Killed, he sinks and rises on his legs in his second form. */
    fun rejuvenate() {
        val foe = target()
        second = true; down = false
        due.clear()
        npc.transform(rejuvenated(npc.id))
        rooted()
        npc.skills.lifepoints = npc.skills.maximumLifepoints
        act(13764)
        last = null
        busyUntil = getWorldTicks() + REBORN
        stillUntil = busyUntil
        floating = null; npc.walkingQueue.reset()
        floatAt = busyUntil + FLOATS.random()
        pillars.forEach { if (it !in lit) burn(it) }
        lit.replaceAll { _, _ -> Int.MAX_VALUE }
        if (foe != null && target() == null) npc.attack(foe)
        npc.properties.combatPulse.setNextAttack(REBORN)
    }

    /** The four pillars' tiles (the room's corners). */
    fun pillars(): List<Location> = pillars

    /** [p] lights the pillar at [l]. */
    fun light(l: Location, p: Player) {
        if (l !in pillars) return
        if (l in lit) { sendMessage(p, "The pillar is already lit."); return }
        animate(p, Bosses.anim(13355))
        p.pulseManager.run(object : Pulse(2, p) {
            override fun pulse(): Boolean {
                FireCatch.caught(p)
                if (l !in lit && npc.isActive && Dungeon.of(p) === dungeon) burn(l)
                return true
            }
        })
    }

    private fun burn(l: Location) {
        val s = RegionManager.getObject(l.x, l.y, l.z, type = 10) ?: return
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, LIT)))
        lit[l] = if (second) Int.MAX_VALUE else getWorldTicks() + burns(dungeon.partySize)
    }

    private fun goOut(l: Location) {
        lit.remove(l)
        val s = RegionManager.getObject(l.x, l.y, l.z, type = 10) ?: return
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, PILLAR)))
        for (p in party()) if (AbandonedBosses.near(p.location, l, 2)) {
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(p.skills.maximumLifepoints / 4), HitsplatType.NORMAL)
            sendMessage(p, "You are damaged by the shadows engulfing the pillar of light.")
        }
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        if (down) rejuvenate()
        for ((l, until) in lit.entries.toList()) if (now >= until) goOut(l)
        held.entries.removeIf { (p, until) -> now >= until || !p.isActive || p.skills.lifepoints <= 0 }
        for (p in held.keys) if (isStunned(p)) p.graphics(Graphics(Dg.spot(2389), 96))
        val ready = due.filter { it.first <= now }
        due.removeAll(ready)
        ready.forEach { it.second() }
        if (second && now >= stillUntil && fighting()) float(now)
        return false
    }

    /** Where he floats to, and when he next sets off. */
    private var floating: Location? = null
    private var floatAt = 0

    /** A step, now and then a few, about the room, never up to anyone nor away from whoever is beside him. */
    private fun float(now: Int) {
        val at = npc.location
        val party = party()
        fun near(l: Location) = party.any { it.location.x - l.x in -1..npc.size() && it.location.y - l.y in -1..npc.size() }
        if (near(at)) { floating = null; return }
        if (floating == null && now >= floatAt) {
            floatAt = now + FLOATS.random()
            val b = dungeon.map.roomBase(npc.room)
            floating = FLOOR.flatMap { x -> FLOOR.map { y -> b.transform(x, y, 0) } }.filter { it != at && AbandonedBosses.near(it, at, FAR) && !near(it) }.randomOrNull()
        }
        val to = floating ?: return
        val next = at.transform((to.x - at.x).sign, (to.y - at.y).sign, 0)
        if (near(next)) { floating = null; return }
        npc.walkingQueue.run { reset(); addPath(next.x, next.y) }
        if (next == to) floating = null
    }

    override fun left(p: Player) = free(p)
    override fun dying() { due.clear(); held.keys.toList().forEach(::free) }

    private fun free(p: Player) {
        if (held.remove(p) != null) { p.locks.unlockMovement(); p.clocks[Clocks.STUN] = 0 }
    }

    companion object {
        const val PILLAR = 49265; const val LIT = 49266
        /** 601 gives him fourteen steps twice: his starting forms, then each one's rejuvenated pair, a little weaker. */
        val STARTING = Dg.npc(9725)..Dg.npc(9738)
        val REJUVENATED = Dg.npc(9739)..Dg.npc(9752)
        /** The rejuvenated form of starting form [id]. */
        fun rejuvenated(id: Int): Int = REJUVENATED.first + (id - STARTING.first)

        /** As long as his animations last: up (13423), about (13425), and from sinking to standing on his legs (13764). */
        private const val RISE = 3
        private const val SPIN = 5
        const val REBORN = 5
        /** From his rising to his crash: 13429 and 13428 to its sound; "2 or 3 seconds", "about three" (wiki, 2010). */
        const val CRASH = 5
        const val THROWN = 2
        /** The player thrown back (two bots of the live game look for it). */
        private const val FLYING = 10070
        /** 3 seconds stunned and 9 bound (wiki, 2022); "about 10 seconds or so" in a guide of before 2012. */
        const val STUN = 5
        const val HELD = 15
        /** Where his second form's south-west square may be: a square clear of the walls and the pillars. */
        val FLOOR = 2..9
        private val FLOATS = 6..14
        private const val FAR = 4

        /** For how many ticks a pillar burns: "longer in solo dungeons" (Jagex, 2011-03-15), by the size the dungeon is made for (RuneHQ). */
        fun burns(party: Int): Int = maxOf(10, 50 - 5 * party)
        /** His magic's most by combat level, ten times ours: the wiki's 71 at 85 and 88 at 117 (2010-2012); the rest on their line, ours. */
        fun most(level: Int): Int = ((71 + (88 - 71) * (level - 85) / (117 - 85).toDouble()) / 10).roundToInt()
    }
}

class FurnishedBossListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        fun <T : BossFight> fight(p: Player, kind: Class<T>): T? = Dungeon.of(p)?.bossMonster?.fight?.takeIf { kind.isInstance(it) }?.let { kind.cast(it) }
        on(Dg.locs(NightGazer.PILLAR), IntType.SCENERY, "light") { p, node ->
            fight(p, NightGazer::class.java)?.light(node.location, p) ?: sendMessage(p, "You don't need to light anymore.")
            true
        }
        on(Dg.locs((0 until 6).map { Stomp.CHARGE + it }), IntType.SCENERY, "charge") { p, node ->
            val s = fight(p, Stomp::class.java) ?: return@on true
            (0..1).firstOrNull { s.lodestones().getOrNull(it) == node.location }?.let { s.charge(p, it) }
            true
        }
        on(Dg.locs(Stomp.DEBRIS), IntType.SCENERY, "mine") { p, node ->
            fight(p, Stomp::class.java)?.mine(p, node.location)
            true
        }
    }
}
