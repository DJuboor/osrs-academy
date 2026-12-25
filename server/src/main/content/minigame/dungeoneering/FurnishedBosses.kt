package content.minigame.dungeoneering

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
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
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
 * Stomp (wiki): stands still with three bars of life points and fights in melee and ranged (rocks thrown at all), adding
 * a single-target magic ball below two thirds and a slow stone landing on a target's square below a third. Each third
 * taken, it turns invulnerable and spits out two crystals while rocks fall where shadows lie; put both crystals in the
 * two lodestones before the rocks stop and a bar is gone, else it heals a third. Ours (the fan server's): the stance
 * lasts 37 ticks, eleven shadows, the rocks fall three ticks in and hit up to 80% of life points, the stone a quarter;
 * the crystal colour is one of three at random.
 */
class Stomp(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13448)))
    /** Bars gone (3: dead). */
    var stage = 0; private set
    /** Ticks of the invulnerable stance left. */
    var stance = 0; private set
    var colour = 0; private set
    val charged = BooleanArray(2)
    val shadows = ArrayList<Location>()
    private val crystals = ArrayList<GroundItem>()

    /** The lodestones' tiles (the template's 5, 10 and 10, 10: its two idle ones). */
    private val lodestones = ArrayList<Location>()

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true)
        val front = dungeon.map.tile(npc.room, 7, 2)
        npc.direction = core.game.world.map.Direction.getDirection(dungeon.map.tile(npc.room, 7, 10), front)
        npc.face(null)
        npc.faceLocation(front)
        lodestones += listOf(IDLE, IDLE + 1).mapNotNull { id -> FurnishedBosses.find(this, listOf(id)).firstOrNull()?.location }
    }

    fun lodestone(i: Int): Location = lodestones[i]
    fun lodestones(): List<Location> = lodestones

    override fun hit(state: BattleState) {
        val lp = npc.skills.lifepoints
        if (stance > 0) { state.neutralizeHits(); return }
        // only the last bar's lodestones kill it
        if (state.estimatedHit >= lp) state.estimatedHit = lp - 1
        if (state.secondaryHit > 0) state.secondaryHit = 0
    }

    override fun tick(): Boolean {
        if (stance > 0) { stanceTick(); return true }
        val lp = npc.skills.lifepoints; val max = npc.skills.maximumLifepoints
        if (lp <= 1 || lp * 3 <= max * (2 - stage)) { stand(); return true }
        if (!specialDue(4..6)) return false
        val t = target() ?: return false
        when (RandomFunction.random(if (stage == 0) 2 else 3)) {
            0 -> rocks()
            1 -> if (stage >= 1) ball(t) else rocks()
            else -> if (stage >= 2 && RandomFunction.random(3) == 0) stone(t) else ball(t)
        }
        return false
    }

    fun rocks() {
        animate(npc, Bosses.anim(13449)); npc.graphics(Bosses.gfx(2401))
        for (p in party()) {
            Projectile.create(npc, p, Dg.spot(2402), 16, 16, 41, 71).send()
            runWorldTask(1) { p.graphics(Bosses.gfx(2403)) }
            AbandonedBosses.strike(this, p, CombatStyle.RANGE, max(CombatStyle.RANGE, p))
        }
    }

    fun ball(t: Player) {
        animate(npc, Bosses.anim(13450)); npc.graphics(Bosses.gfx(2404))
        Projectile.create(npc, t, Dg.spot(2405), 30, 16, 41, 65).send()
        runWorldTask(2) { t.graphics(Bosses.gfx(2406)) }
        AbandonedBosses.strike(this, t, CombatStyle.MAGIC, max(CombatStyle.MAGIC, t), 2)
    }

    /** The slow stone on [t]'s square: a quarter of the life points of whoever stands there as it lands. */
    fun stone(t: Player) {
        val at = t.location
        sendGraphics(Bosses.gfx(2400), at)
        runTask(npc, 4) { for (p in party()) if (p.location == at) p.impactHandler.manualHit(npc, p.skills.maximumLifepoints / 4, HitsplatType.NORMAL) }
    }

    /** The defensive stance: lodestones open, crystals out, shadows down. */
    fun stand() {
        stopFighting()
        stance = STANCE
        colour = RandomFunction.random(3)
        animate(npc, Bosses.anim(13451))
        for (p in party()) sendMessage(p, "Stomp enters a defensive stance. It is currently invulnerable, but no longer protecting the portal's lodestones!")
        charged.fill(false)
        for (i in 0..1) setLodestone(i, CHARGE + 2 * colour + i)
        val free = FurnishedBosses.free(this, 3, 12).shuffled()
        shadows.clear()
        free.take(11).forEach { SceneryBuilder.add(Scenery(Dg.loc(SHADOW), it, 22, 0), FALL); shadows += it }
        free.drop(11).take(2).forEach { crystals += DungeonDrops.place(Dg.obj(CRYSTALS[colour]), 1, it) }
    }

    private fun setLodestone(i: Int, id601: Int) {
        val at = lodestones.getOrNull(i) ?: return
        val old = RegionManager.getObject(at.x, at.y, at.z, type = 10) ?: return
        SceneryBuilder.replace(old, old.transform(Dg.like(old.id, id601)))
    }

    /** [p] puts a crystal in lodestone [i]. */
    fun charge(p: Player, i: Int) {
        if (stance <= 1 || charged[i]) return
        val crystal = Dg.obj(CRYSTALS[colour])
        if (!removeItem(p, crystal)) {
            sendMessage(p, "You need a ${getItemName(crystal).lowercase()} to activate this lodestone."); return
        }
        animate(p, 833)
        charged[i] = true
        setLodestone(i, POWERED[colour])
        sendMessage(p, "You place the crystal into the device and it powers up.")
        if (charged.all { it }) party().forEach { sendMessage(it, "The lodestone has been fully activated.") }
    }

    /** Cover lasts only as long as a real debris object lies between the portal and this tile. */
    internal fun sheltered(at: Location): Boolean {
        val from = npc.centerLocation
        val dx = at.x - from.x
        val dy = at.y - from.y
        val steps = maxOf(abs(dx), abs(dy))
        for (i in 1 until steps) {
            val x = from.x + Math.round(i * dx.toDouble() / steps).toInt()
            val y = from.y + Math.round(i * dy.toDouble() / steps).toInt()
            if (RegionManager.getObject(x, y, at.z, Dg.loc(DEBRIS)) != null) return true
        }
        return false
    }

    private fun stanceTick() {
        val elapsed = STANCE - stance + 1
        if (elapsed == FALL) {
            party().forEach { sendMessage(it, "Take cover behind fallen rocks before Stomp fires!") }
            for (s in shadows) {
                SceneryBuilder.add(Scenery(Dg.loc(DEBRIS), s, 10, 0), 50)
                for (p in party()) if (p.location == s) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(p.skills.maximumLifepoints * 8 / 10), HitsplatType.NORMAL)
            }
        }
        if (elapsed == BEAM && !charged.all { it }) {
            npc.graphics(Bosses.gfx(2407))
            for (p in party()) {
                if (sheltered(p.location)) sendMessage(p, "The fallen rocks shield you from Stomp's beam.")
                else AbandonedBosses.strike(this, p, CombatStyle.MAGIC, max(CombatStyle.MAGIC, p))
            }
        }
        if (--stance > 0) return
        if (charged.all { it }) {
            stage++
            party().forEach { sendMessage(it, "The portal weakens, harming Stomp!") }
            val max = npc.skills.maximumLifepoints
            if (stage >= 3) npc.impactHandler.manualHit(party().firstOrNull() ?: npc, npc.skills.lifepoints, HitsplatType.NORMAL)
            else npc.skills.lifepoints = minOf(npc.skills.lifepoints, max * (3 - stage) / 3)
        } else heal(npc, npc.skills.maximumLifepoints / 3)
        for (i in 0..1) setLodestone(i, IDLE + i)
        crystals.forEach { if (it.isActive) GroundItemManager.destroy(it) }
        crystals.clear()
    }

    companion object {
        const val STANCE = 37
        const val FALL = 3
        const val BEAM = FALL + 6
        const val SHADOW = 49269; const val DEBRIS = 49268
        const val IDLE = 49270; const val CHARGE = 49274
        /** Red, green, blue: the crystals and the lodestones they power. */
        val CRYSTALS = listOf(15752, 15751, 15750)
        val POWERED = listOf(51099, 51601, 51647)
    }
}

/**
 * Har'Lakk the Riftsplitter (wiki): melee and magic; the magic drains prayer rather than hurting those who pray against
 * it; he opens 3 by 3 portals to other planes, fire (damage growing over time), miasma (poison) and draining (every
 * stat): step out of them; his death cures the poison. Ours (the fan server's): a portal one swing in four, at the
 * target's feet, open 35 ticks, working every second tick on those inside and harder each time (half again); fire 35%
 * to 55% of his max hit, miasma 10% to 30% of it as poison, drain two or three levels of a random stat; those under him
 * are smashed twice with their prayers off. He moves on To'Kash's skeleton (601's own seqs are To'Kash's).
 */
class HarLakk(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13600)))
    class Portal(val type: Int, val tiles: List<Location>) { var age = 0; var power = 0.5 }
    val portals = ArrayList<Portal>()
    private val poisoned = HashSet<Player>()

    override fun tick(): Boolean {
        for (c in portals.toList()) {
            if (++c.age >= 35) { portals.remove(c); continue }
            if (c.age % 15 == 0) showPortal(c)
            if (c.age % 2 != 0) continue
            for (p in party()) if (p.location in c.tiles) { c.power += 0.5; work(c, p) }
        }
        for (p in party()) if (Bosses.gap(npc, p.location) == 0 && getWorldTicks() % 5 == 0) smash(p)
        if (!specialDue(6..10)) return false
        val t = target() ?: return false
        if (RandomFunction.random(4) == 0) portal(t, RandomFunction.random(3)) else magic(t)
        return true
    }

    private fun work(c: Portal, p: Player) {
        val m = maxHit()
        when (c.type) {
            0 -> p.impactHandler.manualHit(npc, (RandomFunction.random(m * 35 / 100, m * 55 / 100 + 1) * c.power).toInt(), HitsplatType.NORMAL)
            1 -> { applyPoison(p, npc, maxOf(1, (RandomFunction.random(m / 10, m * 3 / 10 + 1) * c.power).toInt())); poisoned += p }
            else -> AbandonedBosses.COMBAT.random().let { s -> p.skills.updateLevel(s, -(RandomFunction.random(2, 4) * c.power).toInt(), 0) }
        }
    }

    private fun maxHit() = maxOf(1, npc.properties.currentCombatLevel / 4)

    /** Opens a portal of [type] (fire, miasma, drain) on the 3 by 3 round [t]. */
    fun portal(t: Player, type: Int) {
        val tiles = (-1..1).flatMap { x -> (-1..1).map { y -> t.location.transform(x, y, 0) } }
        if (portals.any { c -> c.tiles.any { it in tiles } }) { magic(t); return }
        npc.sendChat(listOf("A flame portal will flush you out!", "Taste miasma!", "This will cut you down to size!")[type])
        animate(npc, Bosses.anim(13604))
        portals += Portal(type, tiles).also { showPortal(it) }
    }

    private fun showPortal(c: Portal) {
        for (l in c.tiles) sendGraphics(Bosses.gfx(RAIN[c.type] + if (RandomFunction.random(3) == 0) 1 else 0), l)
    }

    fun magic(t: Player) {
        animate(npc, Bosses.anim(13604))
        Projectile.create(npc, t, Dg.spot(2579), 50, 30, 41, 81).send()
        runWorldTask(1) { t.graphics(Bosses.gfx(2580)) }
        val dmg = max(CombatStyle.MAGIC, t)
        if (t.hasProtectionPrayer(CombatStyle.MAGIC) && t.skills.prayerPoints > 0) {
            t.skills.decrementPrayerPoints(maxOf(1, dmg / 2).toDouble())
            sendMessage(t, "Your prayer points feel drained.")
        } else AbandonedBosses.strike(this, t, null, dmg)
    }

    fun smash(p: Player) {
        animate(npc, Bosses.anim(13600))
        p.prayer.active.filter { it.name.startsWith("PROTECT_FROM") }.forEach { p.prayer.toggle(it) }
        repeat(2) { AbandonedBosses.strike(this, p, null, max(CombatStyle.MELEE, p) * 3 / 4) }
    }

    override fun died() {
        portals.clear()
        for (p in poisoned) curePoison(p)
    }

    companion object { val RAIN = listOf(2581, 2583, 2585) }
}

/**
 * Lexicus Runewright (wiki): in a library; teleports about; "Book Barrage!" sends exploding books from the shelves at
 * where players stand, three seconds before they burst for very high damage; "Almanac Army, attack!" brings books of 10
 * life points that hit hard in all three styles; a third of melee damage done to him rebounds. Ours (the fan server's):
 * he works through army, barrage and teleport in turn, each after the first a one-in-four chance a swing; two books an
 * army, three a player (at most four players' worth) in all; a burst takes 60% to 90% of life points; his teleports
 * are the room's centre and four corners.
 */
class Lexicus(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13469)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13470), Bosses.gfx(2408), null, Bosses.shot(2409)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13470), Bosses.gfx(2424), null, Bosses.shot(2425)),
    )
    var turn = 0; private set
    val books = ArrayList<DungeonMonster>()
    /** Where the barrage's books land, and the tick they burst. */
    val barrage = HashMap<Location, Int>()

    override fun hit(state: BattleState) {
        val p = state.attacker as? Player ?: return
        if (state.style != CombatStyle.MELEE || state.estimatedHit <= 0) return
        p.impactHandler.manualHit(npc, state.estimatedHit / 3, HitsplatType.NORMAL)
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        books.removeIf { !it.isActive || it.skills.lifepoints <= 0 }
        for ((l, at) in barrage.entries.toList()) if (now >= at) {
            barrage.remove(l)
            sendGraphics(Bosses.gfx(2423), l)
            for (p in party()) if (p.location == l) p.impactHandler.manualHit(npc, p.skills.maximumLifepoints * RandomFunction.random(60, 91) / 100, HitsplatType.NORMAL)
        }
        if (!specialDue(5..8)) return false
        when (turn) {
            0 -> { army(); turn = 1 }
            1 -> if (RandomFunction.random(4) == 0) { bookBarrage(); turn = 2 }
            else -> if (RandomFunction.random(4) == 0) { teleport(); turn = if (books.size >= cap()) 1 else 0 }
        }
        return false
    }

    private fun cap() = minOf(dungeon.partySize, 4) * 3

    fun army() {
        npc.sendChat("Almanac Army, attack!")
        val t = target()
        repeat(2) {
            if (books.size >= cap()) return
            val at = dungeon.map.tile(npc.room, 6 + RandomFunction.random(4), 6 + RandomFunction.random(4))
            val kind = RandomFunction.random(3)
            val id = (0 until 14).map { Dg.npc(TOMES + 3 * it + kind) }
                .let { l -> l.lastOrNull { core.cache.def.impl.NPCDefinition.forId(it).combatLevel <= dungeon.monsterLevel } ?: l.first() }
            val b = DungeonMonster(id, at, dungeon, npc.room).also { it.init() }
            b.skills.setStaticLevel(Skills.HITPOINTS, 1); b.skills.lifepoints = 1
            if (t != null) b.attack(t)
            books += b
        }
    }

    fun bookBarrage() {
        npc.sendChat("Book barrage!")
        val shelves = Dg.locs(SHELVES).toSet()
        val b = dungeon.map.roomBase(npc.room)
        val from = (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.x + x, b.y + y, 0)?.takeIf { it.id in shelves } } }.shuffled()
        var k = 0
        for (p in party()) {
            val at = p.location
            barrage[at] = getWorldTicks() + 4
            repeat(3) { from.getOrNull(k++)?.let { s -> Projectile.create(s.location, at, Dg.spot(2422), 60, 0, 30, 60, 16, 0).send() } }
        }
    }

    fun teleport() {
        animate(npc, Bosses.anim(13499)); npc.graphics(Bosses.gfx(1576))
        stopFighting()
        val (x, y) = TELEPORTS.random()
        val to = FurnishedBosses.free(this).minByOrNull { it.getDistance(dungeon.map.tile(npc.room, x, y)) } ?: return
        runTask(npc, 2) {
            npc.properties.teleportLocation = to
            animate(npc, Bosses.anim(13500)); npc.graphics(Bosses.gfx(1577))
        }
    }

    override fun died() { books.forEach { if (it.isActive) it.clear() }; books.clear() }

    companion object {
        const val TOMES = 9856
        val SHELVES = listOf(49280, 49281, 49282)
        val TELEPORTS = listOf(8 to 7, 3 to 3, 3 to 12, 12 to 12, 12 to 3)
    }
}

/**
 * Sagittare (wiki): in a spiral room, Protect from Missiles up all fight; ranged that can stop your run and magic that can
 * freeze you; as his life points pass set marks he teleports away with an "Arrow Rain" that can be dodged. Ours (the
 * fan server's): ranged takes 40% on him; a bind one swing in five each (the magic one unless you pray against magic,
 * the ranged one half the time) holds for eight ticks and turns run off; the rain at three quarters, a half and a
 * quarter of his life points ("Back off!", then "Arrow-rain!" over the 3 by 3 round where he stood, landing three ticks
 * on for his ranged max hit, holding whoever is there), and he lands on a wall of the room.
 */
class Sagittare(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13271), Bosses.gfx(2532), null, Bosses.shot(2533)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13271), Bosses.gfx(2534), null, Bosses.shot(2535)),
    )
    var marks = 3; private set
    /** The rain's middle and the tick it lands, while it falls. */
    var rain: Pair<Location, Int>? = null; private set

    override fun spawned() { npc.isWalks = false; npc.setNeverWalks(true) }

    override fun hit(state: BattleState) {
        if (state.style != CombatStyle.RANGE) return
        state.estimatedHit = state.estimatedHit * 4 / 10
        if (state.secondaryHit > 0) state.secondaryHit = state.secondaryHit * 4 / 10
    }

    override fun tick(): Boolean {
        val r = rain
        if (r != null) {
            if (getWorldTicks() >= r.second) land(r.first)
            return true
        }
        if (marks > 0 && npc.skills.lifepoints * 4 <= npc.skills.maximumLifepoints * marks) { marks--; arrowRain(); return true }
        if (!specialDue(5..8)) return false
        val t = target() ?: return false
        bind(t, RandomFunction.random(2) == 0)
        return false
    }

    /** A bind at [t]: magic or ranged. */
    fun bind(t: Player, magic: Boolean) {
        animate(npc, Bosses.anim(13271)); npc.graphics(Bosses.gfx(if (magic) 2536 else 2539))
        Projectile.create(npc, t, Dg.spot(if (magic) 2537 else 2540), 65, 50, 54, 89).send()
        AbandonedBosses.strike(this, t, CombatStyle.MAGIC, max(CombatStyle.MAGIC, t))
        val holds = if (magic) !t.hasProtectionPrayer(CombatStyle.MAGIC) else RandomFunction.random(2) == 0
        if (holds) hold(t)
    }

    private fun hold(t: Player) {
        registerTimer(t, spawnTimer<Frozen>(8, true))
        t.settings.setRunToggled(false)
        runWorldTask(1) { t.graphics(Bosses.gfx(2541)) }
    }

    fun arrowRain() {
        stopFighting()
        npc.sendChat("Back off!")
        val at = npc.centerLocation
        rain = at to getWorldTicks() + 8
        runWorldTask(2) { if (!npc.isActive) return@runWorldTask; npc.sendChat("Arrow-rain!"); animate(npc, Bosses.anim(13270)); npc.graphics(Bosses.gfx(2542)) }
        runWorldTask(5) { if (!npc.isActive) return@runWorldTask; animate(npc, Bosses.anim(8939)); npc.graphics(Bosses.gfx(1576)) }
        runWorldTask(7) {
            if (!npc.isActive) return@runWorldTask
            for (x in -1..1) for (y in -1..1) Projectile.create(npc.location, at.transform(x, y, 0), Dg.spot(2533), 250, 0, 40, 80, 16, 0).send()
            val wall = FurnishedBosses.free(this).filter { l -> listOf(l.x - dungeon.map.roomBase(npc.room).x, l.y - dungeon.map.roomBase(npc.room).y).any { it == 1 || it == 14 } }
            wall.randomOrNull()?.let { npc.properties.teleportLocation = it }
            animate(npc, Bosses.anim(8941)); npc.graphics(Bosses.gfx(1577))
        }
    }

    private fun land(c: Location) {
        rain = null
        for (p in party()) if (abs(p.location.x - c.x) <= 1 && abs(p.location.y - c.y) <= 1) {
            hold(p)
            sendMessage(p, "You have been injured and can't move.")
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(max(CombatStyle.RANGE, p)), HitsplatType.NORMAL)
        }
    }
}

/**
 * Night-gazer Khighorahk (wiki): cannot be hurt unless one of the four pillars of light in the room's corners is lit:
 * each lit pillar lets a quarter of the damage through; they go out soon after. Magic and ranged, draining run energy;
 * leaps and smashes down on those beside him (over 700 life points: dodge by running a few squares away); nearly dead
 * he rejuvenates once to full, a little weaker, all pillars staying lit, and gains a stun. Ours (the fan server's): a
 * pillar burns 30 seconds less 3 a party member and hurts those within two tiles (up to a quarter of their life
 * points) as it goes out; the smash takes up to 74% of life points three ticks after the leap and throws them back
 * two tiles; his ranged hits drain a tenth of run energy, his magic stuns for three ticks in his second form (ours).
 */
class NightGazer(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13431), null, Bosses.gfx(2386), Bosses.shot(2385)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13434), null, null, Bosses.shot(2385)),
    )
    var second = false; private set
    /** Each lit pillar and the tick it goes out. */
    val lit = HashMap<Location, Int>()
    private var smashing = 0
    private val pillars = ArrayList<Location>()

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true)
        pillars += FurnishedBosses.find(this, listOf(PILLAR)).map { it.location }
    }

    override fun hit(state: BattleState) {
        if (!second) {
            val n = lit.size
            state.estimatedHit = state.estimatedHit * n / 4
            if (state.secondaryHit > 0) state.secondaryHit = state.secondaryHit * n / 4
        }
        // a killing blow the first time: he rises again at full instead
        if (!second && state.estimatedHit + maxOf(0, state.secondaryHit) >= npc.skills.lifepoints) { state.neutralizeHits(); rejuvenate() }
    }

    override fun formatHit(state: BattleState, hit: Double): Double {
        val p = state.victim as? Player
        if (p != null && state.style == CombatStyle.RANGE && hit > 0) p.settings.updateRunEnergy(10.0)
        if (p != null && second && state.style == CombatStyle.MAGIC && hit > 0) stun(p, 3, false)
        return hit
    }

    fun rejuvenate() {
        second = true
        animate(npc, Bosses.anim(13424))
        npc.transform(rejuvenated(npc.id))
        npc.skills.lifepoints = npc.skills.maximumLifepoints
        for (l in pillars()) if (l !in lit) light(l, null)
        lit.replaceAll { _, _ -> Int.MAX_VALUE }
    }

    /** The four pillars' tiles (the room's corners). */
    fun pillars(): List<Location> = pillars

    /** Lights the pillar at [l] ([p] lit it, or he did). */
    fun light(l: Location, p: Player?) {
        if (l !in pillars) return
        if (l in lit || lit.size >= 4) { p?.let { sendMessage(it, "The pillar is already lit.") }; return }
        if (p != null && !Dg.hasTool(p, Provisions.TINDERBOX)) { sendMessage(p, "You need a tinderbox to light the pillar."); return }
        val s = RegionManager.getObject(l.x, l.y, l.z, type = 10) ?: return
        p?.let { content.skill.firemaking.FireCatch.strike(it) } // the tinderbox's loop stops once it is lit, with the fire's sound
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, LIT)))
        lit[l] = if (second) Int.MAX_VALUE else getWorldTicks() + maxOf(10, 50 - 5 * dungeon.partySize)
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
        for ((l, until) in lit.entries.toList()) if (now >= until) goOut(l)
        if (smashing > 0) { if (--smashing == 0) land(); return true }
        val near = party().filter { Bosses.gap(npc, it.location, 1) <= 0 || Bosses.gap(npc, it.location) <= 1 }
        if (near.isNotEmpty() && specialDue(8..12)) { leap(); return true }
        if (specialDue(14..20)) volley()
        return false
    }

    fun leap() {
        stopFighting()
        animate(npc, Bosses.anim(if (second) 13427 else 13429)); npc.graphics(Bosses.gfx(2390))
        smashing = 3
    }

    private fun land() {
        animate(npc, Bosses.anim(if (second) 13426 else 13428))
        val c = npc.centerLocation
        for (p in party()) if (Bosses.gap(npc, p.location) <= 1) {
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(p.skills.maximumLifepoints * 74 / 100), HitsplatType.NORMAL)
            val dx = (p.location.x - c.x).sign; val dy = (p.location.y - c.y).sign
            var to = p.location
            repeat(2) { to.transform(dx, dy, 0).takeIf { dungeon.map.roomAt(it) == npc.room && RegionManager.getClippingFlag(it) == 0 }?.let { to = it } }
            if (to != p.location) forceMove(p, p.location, to, 0, 30)
        }
    }

    fun volley() {
        animate(npc, Bosses.anim(13425))
        for (p in party()) {
            Projectile.create(npc, p, Dg.spot(2385), 60, 16, 41, 71).send()
            AbandonedBosses.strike(this, p, CombatStyle.RANGE, max(CombatStyle.RANGE, p) * 6 / 10)
        }
    }

    companion object {
        const val PILLAR = 49265; const val LIT = 49266
        /** 601 gives him fourteen steps twice: his starting forms, then each one's rejuvenated pair, a little weaker. */
        val STARTING = Dg.npc(9725)..Dg.npc(9738)
        val REJUVENATED = Dg.npc(9739)..Dg.npc(9752)
        /** The rejuvenated form of starting form [id]. */
        fun rejuvenated(id: Int): Int = REJUVENATED.first + (id - STARTING.first)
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
    }
}
