package content.minigame.dungeoneering

import content.skill.prayer.AncientCurses
import content.skill.summoning.Familiar
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.api.utils.PlayerCamera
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
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.system.timer.impl.FrozenImmunity
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Sounds
import java.util.EnumMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The Occult bosses' fights (floors 36-47), as the 2011 wiki's boss pages tell them (README), with a fan server's boss
 * scripts for which seq and spot is whose and for the numbers the wiki never gave (named so). The bosses, their summons
 * and most of their seqs and spots only 634 has: an npc goes by 634's id (Dg.npc634), a seq or spot by 634's id where
 * 601 has none of that number. 634 gives each boss one definition per level step (15), the skeletal trio's in threes
 * (protection from melee, ranged, magic) and the runebound behemoth's in eight looks (the prayers it has up).
 */
object OccultBosses {
    /** The level step (0-14) of our npc [id] in the family of 634's [first] whose steps come [per] ids apart. */
    fun step(id: Int, first: Int, per: Int = 1): Int = ((Dg.id634(id) ?: first) - first) / per

    /** Players standing in [fight]'s npc's footprint. */
    fun under(fight: BossFight): List<Player> {
        val n = fight.npc; val s = n.size()
        return fight.party().filter { it.location.x - n.location.x in 0 until s && it.location.y - n.location.y in 0 until s }
    }
}

/**
 * The skeletal trio, as the game had it from 2010 to 2012 (the wiki's revisions, Tip.It, RuneHQ, RSBandB, Jagex's files): a
 * warrior with a two-handed sword (6 ticks a swing), a sorcerer casting Earth Wave and an archer (4 each), all three at once.
 * Each prays against one style at a time, which then does nothing to it, and changes at random, each by itself, so two or
 * all may pray alike. Each is weak where the combat triangle has it (Jagex's bonuses, npc_configs.json). A player's own
 * protection prayer stops each one's hits; binding holds them, whatever they pray. They "tend to pile onto one target",
 * then turn to another all at once; the warrior turns by himself too, "much like Commander Zilyana". One's death
 * changes nothing for the others; the last to die ends the fight and gives the drop. None says anything.
 * No source gives how often they change: one tick in [CHANGE] each is a fan server's, and fits every player's "every few
 * seconds"; one in three of its picks is the prayer it has. Ours: how often they turn, [TURN] and [WARRIOR_TURN], and the
 * warrior's Attack, a third of the others' level ("very low": he hits hard but seldom).
 */
open class TrioMember(npc: DungeonMonster, val first: Int) : BossFight(npc) {
    /** The three of them, and whom they all go for. */
    class Band(val members: List<DungeonMonster>) {
        var mark: Player? = null; private set
        /** How often they have all turned. */
        var turns = 0; private set
        private val alive get() = members.filter { it.isActive && it.skills.lifepoints > 0 }.map { it.fight as TrioMember }

        /** Settles, once a tick, whom they go for: whoever one of them fights first, till they all turn to another. */
        fun lead(by: TrioMember) {
            val alive = alive
            if (alive.firstOrNull() !== by) return
            val foes = by.foes()
            if (mark !in foes) mark = alive.firstNotNullOfOrNull { m -> m.target()?.takeIf { it in foes } }
            else if (foes.size > 1 && RandomFunction.random(TURN) == 0) {
                mark = foes.filter { it !== mark }.random()
                turns++
                alive.forEach { it.own = null }
            }
        }
    }
    var band = Band(listOf(npc))
    val trio: List<DungeonMonster> get() = band.members
    /** Whom the warrior has turned to by himself. */
    private var own: Player? = null
    /** Its attacks, prayer picks and turns by itself so far. */
    var swings = 0; private set
    var picks = 0; private set
    var turns = 0; private set

    /** Which prayer its look has: 0 melee, 1 ranged, 2 magic (634's head icons in that order). */
    fun look(): Int = ((Dg.id634(npc.id) ?: first) - first) % 3
    fun protects(): CombatStyle = when (look()) { 0 -> CombatStyle.MELEE; 1 -> CombatStyle.RANGE; else -> CombatStyle.MAGIC }
    private fun step() = OccultBosses.step(npc.id, first, 3)
    /** Its highest hit. */
    val most: Int get() = (if (first == ARCHER) MOST_ARCHER else MOST)[step()]

    override val handler = object : MultiSwingHandler(when (first) {
        WARRIOR -> SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13052))
        SORCERER -> SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14209), Bosses.gfx(2716), Graphics(Dg.spot(2726), 60), shot(2721, 51))
        else -> SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13037), Graphics(Dg.spot(2486), 96), null, shot(2487, 41))
    }) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            swings++
            if (first == WARRIOR && RandomFunction.random(WARRIOR_TURN) == 0)
                foes().filter { it !== victim }.randomOrNull()?.let { own = it; turns++ }
            return super.swing(entity, victim, state)
        }
        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            super.visualize(entity, victim, state)
            if (first == SORCERER) playGlobalAudio(entity.location, Sounds.EARTHWAVE_CAST_AND_FIRE_134)
        }
        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.visualizeImpact(entity, victim, state)
            if (first == SORCERER && victim != null) playGlobalAudio(victim.location, Sounds.EARTHWAVE_HIT_135)
        }
    }

    /** Prays [look], life points kept. */
    fun pray(look: Int) {
        npc.transformWithHpCarryover(Dg.npc634(first + 3 * step() + look))
        npc.properties.protectStyle = protects()
    }

    override fun spawned() { pray(RandomFunction.random(3)) }

    override fun tick(): Boolean {
        if (RandomFunction.random(CHANGE) == 0) {
            picks++
            RandomFunction.random(3).let { if (it != look()) pray(it) }
        }
        band.lead(this)
        val foes = foes()
        if (own !in foes) own = null
        val foe = own ?: band.mark
        if (foe != null && foe in foes && target() !== foe) npc.attack(foe)
        return false
    }

    /** Whom it may go for: the party in its room that it can see. */
    private fun foes() = party().filter { npc.canSelectTarget(it) }

    override fun ends(): Boolean = trio.all { it === npc || !it.isActive } // the last to be gone, not to fall: two may fall together

    companion object {
        const val WARRIOR = 11940; const val SORCERER = 11999; const val ARCHER = 12044
        const val CHANGE = 15
        const val TURN = 25
        const val WARRIOR_TURN = 3
        /**
         * The warrior's and the sorcerer's highest hits by level step, ten times ours in 2010-12: 200, 361, 600, 733 and 750 at
         * the first, third, ninth, twelfth and thirteenth (players' figures on the wiki and forums); a straight line between and past them (ours).
         */
        val MOST = listOf(20, 28, 36, 40, 44, 48, 52, 56, 60, 64, 69, 73, 75, 77, 78)
        /** The archer's: 228 at the third step, 500 at the twelfth and thirteenth. */
        val MOST_ARCHER = listOf(13, 18, 23, 26, 29, 32, 35, 38, 41, 44, 47, 50, 50, 51, 52)

        /** 601's spot [id], shot as Earth Wave's and an arrow are, leaving at cycle [leaves]. */
        private fun shot(id: Int, leaves: Int) = Projectile.create(null as Entity?, null, Dg.spot(id), 40, 36, leaves, 35)
    }
}

/** The trio's warrior, the floor's boss: it brings the sorcerer and the archer, at its own level step. */
class SkeletalTrio(npc: DungeonMonster) : TrioMember(npc, WARRIOR) {
    override fun spawned() {
        super.spawned()
        val step = OccultBosses.step(npc.id, WARRIOR, 3)
        // the fan server's spawn tiles
        val others = listOf(Triple(SORCERER, 7, 6), Triple(ARCHER, 7, 9)).map { (first, x, y) ->
            DungeonMonster(Dg.npc634(first + 3 * step), dungeon.map.tile(npc.room, x, y), dungeon, npc.room, boss = true).also {
                it.fight = TrioMember(it, first); it.init()
            }
        }
        band = Band(listOf(npc) + others)
        others.forEach { (it.fight as TrioMember).band = band }
    }
}

/**
 * The Gravecreeper, by the wiki's pages of 2010 to 2012, Tip.It's bestiary and other guides of those years, Jagex's Smuggler and
 * updates, bots of the live game and Jagex's own files (the package's README has each source). A zombie with a sword and an axe
 * in a mausoleum of sixteen plinths, each with its tomb. An attack every four ticks: his sword, that Protect from Melee stops, at
 * whoever is beside him, or his axe, thrown from anywhere in the room, that comes partly through Protect from Missiles.
 *
 * "Burrrn": the ground about him, three squares by three, catches fire a tick later. Whoever stands there then loses their
 * prayers (they may put them on again), and as long as one stays it burns through prayer, two prayer points a time.
 *
 * Three times in a fight he burrows, at two thirds and one third of his life points and with one left, which nothing takes
 * before. Some plinths glow as he digs in; when he climbs out again their tombs burst, hurting whoever is near, and a pool like his
 * burn's stays round each to the fight's end. Whoever blesses a tomb first saves its plinth, for five prayer points or as many
 * life points, and brings him up at once. After the last he falls to a hit of one. A hit on him gives double combat experience.
 *
 * Ours: how often he burns, and that melee is two of three attacks beside him; that a burn is out before he lights the next; where the
 * first two burrows come (a guide of after 2012 has the thirds). A fan server's: six tenths of the axe through prayer, a
 * plinth in five glowing a player, a tenth of one's life points from a tomb within two squares.
 */
class Gravecreeper(npc: DungeonMonster) : BossFight(npc) {
    /** What he is about: a fight, or a burrow's steps in turn: to the plinth, into the floor, under it, a hand out of it. */
    enum class Phase { FIGHTS, WALKS, DIGS, UNDER, RISES }

    /** The most his sword, his axe and his fire do. */
    val most = most(npc.definition.combatLevel)
    var phase = Phase.FIGHTS; private set
    /** The tick [phase] ends. */
    private var until = 0
    /** Which burrow he is at or has done last, 1 to 3. */
    var burrows = 0; private set
    /** How often he has done each. */
    var swords = 0; private set
    var axes = 0; private set
    var burnt = 0; private set
    /** The middle of his burning ground, from when it catches until when it goes out; the shout comes a tick before. */
    var fire: Location? = null; private set
    var fireFrom = 0; private set
    var fireOut = 0; private set
    /** The plinths that glow, and those with a pool about them, by their index (x, y) in the 4 by 4 grid. */
    val glowing = LinkedHashSet<Pair<Int, Int>>()
    val pools = LinkedHashSet<Pair<Int, Int>>()
    private var foe: Player? = null

    init { npc.behavior = object : NPCBehavior() { override fun getXpMultiplier(self: NPC, attacker: Entity) = 2.0 } }

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14503)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(14504), null, null, Bosses.shot(2753)),
    ) {
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? =
            if (dungeon.map.roomAt(victim.location) == npc.room && isProjectileClipped(entity, victim, false)) isAttackable(entity, victim)
            else InteractionType.NO_INTERACT
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            if (getWorldTicks() >= fireOut && RandomFunction.random(BURN_IN) == 0) {
                burn()
                npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
                npc.properties.combatPulse.setCombatFlags(victim)
                return -1 // in a swing's place
            }
            val sword = victim != null && CombatStyle.MELEE.swingHandler.canSwing(npc, victim) == InteractionType.STILL_INTERACT && RandomFunction.random(3) > 0
            next = attacks[if (sword) 0 else 1]
            if (sword) swords++ else axes++
            return super.swing(entity, victim, state)
        }

        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.visualizeImpact(entity, victim, state)
            if (state?.style == CombatStyle.RANGE && state.estimatedHit > 0 && victim != null) playGlobalAudio(victim.location, AXE_HITS)
        }
    }

    override fun spawned() { npc.aggressiveHandler?.radius = 16 } // the whole room (ours)

    override fun formatHit(state: BattleState, hit: Double): Double = WarpedBosses.through(state, hit, CombatStyle.RANGE, 0.6)

    override fun attackable(by: Entity, message: Boolean): Boolean = phase == Phase.FIGHTS

    /** The core has a behaviour's experience for all but spells: those have it here (their Hitpoints share stays single). */
    override fun hit(state: BattleState) { if (state.style == CombatStyle.MAGIC && state.spell != null) CombatSwingHandler.EXPERIENCE_MOD *= 2 }

    /** Never his last life point before his last burrow. */
    override fun takes(hit: Int, state: BattleState?): Int = if (burrows == 3 && phase == Phase.FIGHTS) hit else minOf(hit, npc.skills.lifepoints - 1)

    override fun tick(): Boolean {
        val now = getWorldTicks()
        blaze(now)
        if (phase == Phase.FIGHTS) {
            val lp = npc.skills.lifepoints
            val due = if (lp <= 1) 3 else (1..2).count { lp * 3 <= npc.skills.maximumLifepoints * (3 - it) }
            if (due <= burrows) return false
            burrow(due)
            return true
        }
        when (phase) {
            Phase.WALKS -> walk(now)
            Phase.DIGS -> if (now >= until) { npc.isInvisible = true; enter(Phase.UNDER, UNDER) }
            Phase.UNDER -> if (now >= until) rise()
            else -> if (now >= until) burst()
        }
        return true
    }

    private fun enter(p: Phase, ticks: Int) { phase = p; until = getWorldTicks() + ticks }

    /** The shout, and [CATCHES] later his square and those about it alight. */
    fun burn() {
        burnt++
        npc.sendChat("Burrrn")
        animate(npc, Bosses.anim(14509)); npc.graphics(Bosses.gfx(301))
        fire = npc.location
        fireFrom = getWorldTicks() + CATCHES
        fireOut = fireFrom + BURNS
    }

    private fun blaze(now: Int) {
        if (now >= fireOut) fire = null
        val lit = fire?.takeIf { now >= fireFrom }
        if (lit != null && (now - fireFrom) % 4 == 0) playGlobalAudio(lit, FIRE)
        if (lit != null && now == fireFrom) for (p in party()) if (AbandonedBosses.near(p.location, lit, 1) && p.prayer.active.isNotEmpty()) p.prayer.reset()
        if ((now - fireFrom) % 2 != 0) return
        val grounds = pools.map { (x, y) -> plinthAt(x, y) } + listOfNotNull(lit)
        for (g in grounds) sendGraphics(Bosses.gfx(133), g)
        for (p in party()) if (grounds.any { AbandonedBosses.near(p.location, it, 1) }) {
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
            p.skills.decrementPrayerPoints(2.0)
        }
    }

    /** Off to the nearest plinth for burrow [n]. */
    private fun burrow(n: Int) {
        burrows = n
        foe = target()
        npc.sendChat(if (n == 3) "Braaains" else listOf("Buuury", "Diiig").random())
        npc.properties.isRetaliating = false // what still lands does not turn him from it
        stopFighting()
        npc.walkingQueue.reset()
        enter(Phase.WALKS, WALKS)
        walk(getWorldTicks())
    }

    private fun walk(now: Int) {
        val at = npc.location
        val to = (0..3).flatMap { x -> (0..3).map { y -> plinthAt(x, y) } }.minByOrNull { it.getDistance(at) }!!
        val step = if (now >= until) null else Bosses.step(at, (to.x - at.x).sign, (to.y - at.y).sign)
        if (step != null) npc.walkingQueue.run { reset(); addPath(step.x, step.y) } else dig()
    }

    /** Into the floor, plinths glowing about the room: [PLINTHS] in 15 a player, one at least, never more than nine. */
    private fun dig() {
        animate(npc, Bosses.anim(14507)); npc.graphics(Bosses.gfx(175))
        enter(Phase.DIGS, 2)
        val dark = (0..3).flatMap { x -> (0..3).map { y -> x to y } }.filter { it !in pools && plinth(it.first, it.second) != null }
        val some = dark.filter { RandomFunction.random(15) < minOf(9, PLINTHS * dungeon.partySize) }.ifEmpty { listOfNotNull(dark.randomOrNull()) }
        for ((x, y) in some) {
            glowing += x to y
            turn(plinth(x, y), 1); turn(tomb(x, y), 1)
            tomb(x, y)?.let { sendGraphics(Bosses.gfx(2752), it.location) }
        }
    }

    /** A hand out of a glowing plinth, or any, and himself after it. */
    private fun rise() {
        val (x, y) = glowing.randomOrNull() ?: (RandomFunction.random(4) to RandomFunction.random(4))
        npc.properties.teleportLocation = plinthAt(x, y)
        npc.isInvisible = false
        animate(npc, Bosses.anim(14506))
        enter(Phase.RISES, RISES)
    }

    /** He is out: the tombs nobody blessed burst, and he fights on. */
    private fun burst() {
        phase = Phase.FIGHTS
        val tombs = glowing.mapNotNull { (x, y) -> tomb(x, y) }
        for ((x, y) in glowing) turn(tomb(x, y), -1)
        pools += glowing; glowing.clear()
        for (t in tombs) { sendGraphics(Bosses.gfx(2751), t.location); sendGraphics(Bosses.gfx(2750), t.location) }
        for (p in party()) if (!sheltered(p.location) && tombs.any { AbandonedBosses.near(p.location, it.location, 2) })
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, p.skills.maximumLifepoints / 10)), HitsplatType.NORMAL)
        npc.properties.isRetaliating = true
        foe?.takeIf { it in party() }?.let { npc.attack(it) }
    }

    /** The room's recesses, the way in among them, that no tomb's burst reaches (wiki). */
    private fun sheltered(l: Location): Boolean = dungeon.map.roomBase(npc.room).let { l.x - it.x !in 2..13 || l.y - it.y !in 2..13 }

    /** [s] to the next id up or down: glowing or not. */
    private fun turn(s: Scenery?, by: Int) { if (s != null) SceneryBuilder.replace(s, s.transform(Dg.like(s.id, Dg.loc601(s.id)!! + by))) }

    fun plinthAt(x: Int, y: Int): Location = dungeon.map.tile(npc.room, 3 + 3 * x, 3 + 3 * y)

    fun plinth(x: Int, y: Int): Scenery? {
        val l = plinthAt(x, y)
        return RegionManager.getObject(l.x, l.y, l.z, type = 22)?.takeIf { it.location == l }
    }

    fun tomb(x: Int, y: Int): Scenery? {
        val (tx, ty) = TOMBS[y][x]
        val l = dungeon.map.tile(npc.room, tx, ty)
        return RegionManager.getObject(l.x, l.y, l.z, type = 10)?.takeIf { it.location == l }
    }

    /** [p] blesses the glowing tomb [s]: its plinth is dark again, and he comes up. */
    fun cleanse(p: Player, s: Scenery) {
        val (x, y) = glowing.firstOrNull { (i, j) -> tomb(i, j)?.location == s.location } ?: return
        animate(p, 645)
        sendMessage(p, "Blessing the grave costs prayer points, but evil retreats.")
        playGlobalAudio(s.location, BLESSED)
        val short = ceil(BLESSING - p.skills.prayerPoints).toInt()
        p.skills.decrementPrayerPoints(BLESSING)
        if (short > 0) p.impactHandler.manualHit(p, short, HitsplatType.NORMAL)
        glowing -= x to y
        turn(s, -1); turn(plinth(x, y), -1)
        sendGraphics(Bosses.gfx(2320), plinthAt(x, y))
        if (phase == Phase.UNDER) until = getWorldTicks()
    }

    override fun died() {
        fire = null
        for ((x, y) in pools + glowing) turn(plinth(x, y), -1)
        for ((x, y) in glowing) turn(tomb(x, y), -1)
        pools.clear(); glowing.clear()
    }

    companion object {
        /** Each plinth's tomb ([y][x], the plinths at 3 + 3x, 3 + 3y): Jagex's map. */
        val TOMBS = listOf(listOf(2 to 2, 6 to 2, 9 to 2, 13 to 2), listOf(2 to 6, 7 to 7, 8 to 7, 13 to 6),
            listOf(2 to 9, 7 to 8, 8 to 8, 13 to 9), listOf(2 to 13, 6 to 13, 9 to 13, 13 to 13))
        /** The tombs lit (each 634 tomb's next id). */
        val LIT_TOMBS = listOf(54440, 54442, 54446, 54448, 54452, 54454, 54456)

        /** One attack in so many is his burn, with none alight. */
        const val BURN_IN = 8
        const val CATCHES = 1
        /** As long as the pool Jagex first drew for him in 2010 lasts (634's spot 132). */
        const val BURNS = 20
        /** The longest he walks to a plinth. */
        private const val WALKS = 4
        /** Under the floor from his digging in to the hand; then as long as 14506 takes to have him standing. */
        const val UNDER = 3
        const val RISES = 6
        private const val PLINTHS = 3
        /** 50 of 2011's prayer points (a guide), as many life points without (wiki). */
        const val BLESSING = 5.0

        /** Of his own block of sounds, 634's, those no animation of his names (which is which: ours, by their sound and length). */
        private const val AXE_HITS = 9693
        private const val FIRE = 9691
        private const val BLESSED = 9696

        /** His most hit by combat level, ten times ours: the wiki's (2010 to 2012); between and past them ours, on the same line. */
        private val MOST = listOf(150 to 145, 174 to 153, 553 to 316)
        fun most(level: Int): Int {
            val (a, b) = MOST.zipWithNext().firstOrNull { level <= it.second.first } ?: MOST.zipWithNext().last()
            return ((a.second + (b.second - a.second).toDouble() * (level - a.first) / (b.first - a.first)) / 10).roundToInt()
        }
    }
}

/**
 * The Necrolord, by the wiki's pages of 2010 to 2012, Tip.It's and RSBandB's guides, players' shots of those years, Jagex's
 * Smuggler and Jagex's own files (the package's README has each source). A mage behind a row of dead hands across his room, over
 * which only magic and arrows go. He walks about at the far side till someone comes in, then up to the hands before them, and
 * stays there. An attack every five ticks, now and then a tick sooner or later ("to thwart prayer flashing"): Earth Wave at one
 * player, which Protect from Magic stops whole, or, at the spot a player stands on, an Entangle that holds or a curse like
 * Vulnerability that halves run energy ("You feel weary."). Those two hurt everyone within a square of the spot, through prayer;
 * whoever is away by the time they land feels nothing.
 *
 * Again and again he throws a purple ball a player on to the floor on their side, and a skeletal minion, of the same step of
 * fifteen as he is, stands up from each: see [Minion]. They stay till they are killed, he dies, or the room has stood empty for 30 seconds.
 * He says nothing.
 *
 * A fan server's, as no other source has numbers: one attack in ten brings minions too, two in four are Earth Wave and one each of
 * the others, the bind holds eight ticks. Ours: one attack in [IRREGULAR] is off by a tick; how long the two take to land; that his
 * spells pass over his minions.
 */
class Necrolord(npc: DungeonMonster) : BossFight(npc) {
    enum class Spell { WAVE, BIND, WEARY }
    /** How often he has done each. */
    val cast = EnumMap<Spell, Int>(Spell::class.java)
    /** How often he has raised minions, a set a time. */
    var raised = 0; private set
    val minions = ArrayList<DungeonMonster>()
    /** The most any of his spells does. */
    val most = MOST[OccultBosses.step(npc.id, FIRST)]
    /** Whether he has come up to the hands. */
    /** Where his two spells at a spot are on their way to. */
    val falls = ArrayList<Location>()
    var posted = false; private set
    private var post: Location? = null
    private var postBy = 0
    /** Since when nobody has been in the room. */
    private var emptySince = -1
    /** Where each minion bars the way, as the map has it. */
    private val barred = HashMap<DungeonMonster, Location>()
    /** What is still to land, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    override val handler = object : MultiSwingHandler(SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14209), Bosses.gfx(2716),
        Graphics(Dg.spot(2726), 60), Projectile.create(null as Entity?, null, Dg.spot(2721), 40, 36, 51, 35))) {
        /** From his place, at anyone in his room no wall hides. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? =
            if (posted && dungeon.map.roomAt(victim.location) == npc.room && isProjectileClipped(entity, victim, false)) isAttackable(entity, victim)
            else InteractionType.NO_INTERACT
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            npc.properties.attackSpeed = if (RandomFunction.random(IRREGULAR) == 0) listOf(TICKS - 1, TICKS + 1).random() else TICKS
            if (RandomFunction.random(RAISE_IN) == 0) raise()
            val spell = listOf(Spell.WAVE, Spell.WAVE, Spell.BIND, Spell.WEARY).random()
            cast.merge(spell, 1, Int::plus)
            if (spell == Spell.WAVE || victim !is Player) return super.swing(entity, victim, state)
            blast(victim, spell == Spell.BIND)
            npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
            npc.properties.combatPulse.setCombatFlags(victim)
            return -1 // in a swing's place
        }

        // Earth Blast's sounds, not Earth Wave's (the wiki, 2011)
        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            super.visualize(entity, victim, state)
            playGlobalAudio(entity.location, Sounds.EARTHBLAST_CAST_AND_FIRE_128)
        }
        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.visualizeImpact(entity, victim, state)
            if (victim != null) playGlobalAudio(victim.location, Sounds.EARTHBLAST_HIT_129)
        }
    }

    override fun spawned() { npc.aggressiveHandler?.radius = 16 } // the whole room

    /** Not over the head of a minion that stands between. */
    override fun attackable(by: Entity, message: Boolean): Boolean = !shielded(by)

    /** Whether a minion stands on the line from [by] to him, as a shot flies. */
    fun shielded(by: Entity): Boolean {
        val standing = minions.filter { it !== by && it.isActive && it.skills.lifepoints > 0 }
        if (standing.isEmpty()) return false
        var at = by.location; val to = npc.location
        while (true) {
            at = at.transform((to.x - at.x).sign, (to.y - at.y).sign, 0)
            if (at == to) return false
            if (standing.any { it.location == at }) return true
        }
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val lands = due.filter { now >= it.first }
        due.removeAll(lands)
        lands.forEach { it.second() }
        minions.removeIf { !it.isActive || it.skills.lifepoints <= 0 }
        bar()
        if (party().isNotEmpty()) emptySince = -1
        else if (emptySince < 0) emptySince = now
        else if (now - emptySince >= CRUMBLE) crumble()
        return !posted && comeUp(now)
    }

    /** Up to the hands, once someone is in: true while he walks. */
    private fun comeUp(now: Int): Boolean {
        val to = post ?: run {
            val p = party().minByOrNull { it.location.getDistance(npc.location) } ?: return false
            npc.isWalks = false; npc.isNeverWalks = true
            postBy = now + WALKS
            POSTS.map { (x, y) -> dungeon.map.tile(npc.room, x, y) }.minByOrNull { it.getDistance(p.location) }!!.also { post = it }
        }
        if (npc.location == to || now >= postBy) {
            posted = true
            npc.walkingQueue.reset()
            npc.locks.lockMovement(STAYS)
            return false
        }
        stopFighting()
        if (!npc.walkingQueue.isMoving) forceWalk(npc, to, "smart")
        return true
    }

    /** The bind ([bind]) or the weary blast, at where [t] stands. */
    fun blast(t: Player, bind: Boolean) {
        val at = t.location
        falls += at
        animate(npc, Animation(if (bind) 710 else 729)); npc.graphics(Graphics(if (bind) 177 else 167, 96))
        playGlobalAudio(npc.location, if (bind) Sounds.ENTANGLE_CAST_AND_FIRE_151 else Sounds.VULNERABILITY_CAST_AND_FIRE_3009)
        val arrives = 70 + 5 * npc.location.getDistance(at).toInt()
        Projectile.create(npc.location, at, if (bind) 178 else 168, 40, 18, 70, arrives, 5, 0).send()
        after(ceil(arrives / 30.0).toInt()) {
            falls -= at
            for (p in party()) if (AbandonedBosses.near(p.location, at, 1)) {
                p.graphics(Graphics(if (bind) 179 else 169, 60))
                playGlobalAudio(p.location, if (bind) Sounds.ENTANGLE_HIT_153 else Sounds.VULNERABILITY_IMPACT_3008)
                if (!bind) {
                    sendMessage(p, "You feel weary.")
                    p.settings.updateRunEnergy(p.settings.runEnergy / 2)
                } else if (!hasTimerActive<Frozen>(p) && !hasTimerActive<FrozenImmunity>(p)) {
                    registerTimer(p, spawnTimer<Frozen>(HOLD, true, false))
                    p.walkingQueue.reset()
                }
                p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
            }
        }
    }

    /** A skeletal minion a player, about the floor on their side, clear of the hands. */
    fun raise() {
        raised++
        val taken = dungeon.players.map { it.location }
        val tiles = (2..13).flatMap { x -> (1..7).map { y -> dungeon.map.tile(npc.room, x, y) } }
            .filter { it !in taken && RegionManager.getClippingFlag(it) == 0 }.shuffled().take(dungeon.players.size)
        after(2) { for (l in tiles) Projectile.create(npc.location, l, Dg.spot(2590), 65, 0, 0, 55, 16, 0).send() }
        after(4) {
            for (l in tiles) {
                sendGraphics(Bosses.gfx(2399), l)
                val m = DungeonMonster(Dg.npc634(Minion.FIRST + OccultBosses.step(npc.id, FIRST)), l, dungeon, npc.room)
                m.summoned = true
                m.fight = Minion(m)
                m.init()
                minions += m
            }
            bar()
        }
    }

    /** Nobody walks through a minion, nor another minion: the map has each one's tile shut. */
    private fun bar() {
        for ((m, l) in barred.entries.toList()) if (m !in minions || m.location != l) {
            RegionManager.removeClippingFlag(l, false, SHUT)
            barred.remove(m)
        }
        for (m in minions) if (m !in barred && m.location !in barred.values) {
            RegionManager.addClippingFlag(m.location, false, SHUT)
            barred[m] = m.location
        }
    }

    private fun crumble() {
        minions.filter { it.isActive && it.skills.lifepoints > 0 }.forEach { it.startDeath(null) }
        minions.clear()
        bar()
    }

    override fun died() { due.clear(); crumble() }

    /**
     * A skeleton he has raised (the wiki, 2010 to 2012): quick, accurate and hard of hit, with next to no life points or defence. It wanders
     * till someone is near, then keeps to them; it hits partly through Protect from Melee, bars the way and shots, gives no combat experience
     * and drops nothing. Ours: how near. The fan server's: six tenths of a hit through prayer.
     */
    class Minion(npc: DungeonMonster) : BossFight(npc) {
        init { npc.behavior = object : NPCBehavior() { override fun getXpMultiplier(self: NPC, attacker: Entity) = 0.0 } }
        override fun spawned() { npc.aggressiveHandler?.radius = NOTICE; npc.setWalkRadius(14) }
        /** The core has a behaviour's experience for all but spells: those have it here. */
        override fun hit(state: BattleState) { if (state.style == CombatStyle.MAGIC && state.spell != null) CombatSwingHandler.EXPERIENCE_MOD = 0.0 }
        override fun formatHit(state: BattleState, hit: Double): Double = WarpedBosses.through(state, hit, CombatStyle.MELEE, 0.6)
        companion object {
            const val FIRST = 11722
            const val NOTICE = 7
        }
    }

    companion object {
        const val FIRST = 11737
        const val TICKS = 5
        const val IRREGULAR = 4
        const val RAISE_IN = 10
        const val HOLD = 8
        /** 30 seconds (the wiki, 2011-05). */
        const val CRUMBLE = 50
        private const val WALKS = 15
        private const val STAYS = 1_000_000
        private const val SHUT = 0x100
        /** The tiles on his side against the hands, west to east (601's map: the hands run across at rows 9 to 11). */
        val POSTS = listOf(3 to 11, 4 to 11, 5 to 10, 6 to 10, 7 to 10, 8 to 10, 9 to 11, 10 to 11, 11 to 12, 12 to 12)
        /**
         * His most by level step: 76, 107, 299 and 316 of the old life points at the second, third, twelfth and thirteenth (the wiki, 2011, two by
         * Monster Examine). The others from the old game's own rules, which give those four to the point: a Magic level out of
         * his combat level less his life points' share, then the most a spell does by it and his bonus in Jagex's files (parameter 965).
         */
        val MOST = listOf(5, 8, 11, 12, 15, 19, 21, 23, 25, 27, 28, 30, 32, 33, 35)
    }
}

/**
 * The runebound behemoth, as the game had him from 2010 to 2012 (the wiki's revisions, Tip.It, players' chat, Jagex's files). He
 * prays against all three styles, and a style he prays against does nothing to him; a familiar's hits and Vengeance get through
 * (2010-11, 2012-03), poison does not. Each of the room's three crystals ([CRYSTALS]) puts one prayer out for a while, and is spent for
 * longer: "the beast will get the prayer back before the crystal gets activated" (2011-04). A swing every six ticks (npc
 * parameter 14): ranged and magic at any distance, melee too at whoever is beside him, and never the style its target prays
 * against (2010-08, 2011-07). A crystal between them stops his shots, and he walks round to the other side. Whoever stands under him
 * "for even a second" is trampled, through prayer, and off their feet for a second (2010-08, Tip.It).
 * While no prayer is out he may roar in a swing's place (2010-10, Tip.It, players' chat): he crouches, an orb gathers over his
 * back, and as he rises it scatters, four orbs about where each player then stands ("usually 4 hitsplats on each player", 2010-08-19).
 * They land, and "after a short delay" burst for about 900 of the old life points in all, whatever one prays, so run. It takes
 * nearly all of a full bar but "will never kill you" (Tip.It, 2011-07; before that it could). It puts his prayers back, and spent crystals stay spent.
 * With nobody in his room he roars now and then all the same, and no orbs come (2011-04).
 * 634's files: the crouch, hold and rise (14428 to 14430) with the orb over his back (2769 to 2771), an orb on the floor (2773).
 * The fan server's: [OFF] ticks a prayer stays out ("a few seconds", and long enough to keep one out with two crystals in turn),
 * how long he holds and the orbs fly, a trample's five ticks. Ours: how often he roars ([ROAR_IN], [IDLE]), each style as often as
 * the others, how near the orbs fall and burst, an orb's share of one's life points, and the trample's share of his highest hit.
 */
class RuneboundBehemoth(npc: DungeonMonster) : BossFight(npc) {
    private val step = OccultBosses.step(npc.id, LOOKS) % 15
    /** His highest hit, in any style. */
    val most = MOST[step]
    /** How often he has swung in each style, roared at the party, roared at nobody, and trampled someone. */
    val swings = java.util.EnumMap<CombatStyle, Int>(CombatStyle::class.java)
    var roars = 0; private set
    var idleRoars = 0; private set
    var tramples = 0; private set

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14423)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14427), null, Bosses.gfx(2417), Bosses.shot(2414)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(14424), Bosses.gfx(2394), Bosses.gfx(2396), Bosses.shot(2395)),
    ) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            swungAt = getWorldTicks()
            if (roarsNow()) { // in the swing's place, here: by his own tick he has always swung
                npc.properties.combatPulse.setCombatFlags(victim)
                roar()
                return -1
            }
            val beside = victim != null && CombatStyle.MELEE.swingHandler.canSwing(npc, victim) == InteractionType.STILL_INTERACT
            next = attacks.filter { (it.style != CombatStyle.MELEE || beside) && (victim as? Player)?.hasProtectionPrayer(it.style) != true }.random()
            swings.merge(next.style, 1, Int::plus)
            return super.swing(entity, victim, state)
        }
    }

    /** The tick each crystal (melee, ranged, magic) was last used, and the prayers now out. */
    private val used = arrayOfNulls<Int>(3)
    private val out = BooleanArray(3)
    /** Where he is in his roar, 0 for not roaring, and whether the orbs come. */
    var roaring = 0; private set
    private var scatters = false
    private var foe: Player? = null
    /** Where each orb comes down. */
    val orbs = ArrayList<Location>()
    /** When he last swung, or had the time to. */
    private var swungAt = 0
    private var trampleAt = 0
    private var idleAt = getWorldTicks() + IDLE.random()

    /** Whether his prayer against style [i] (0 melee, 1 ranged, 2 magic) is out. */
    fun down(i: Int): Boolean = out[i]
    /** Whether crystal [i] may not be used yet. */
    fun spent(i: Int): Boolean = used[i]?.let { getWorldTicks() - it < SPENT_FOR } ?: false

    override fun spawned() {
        // a monster's five tiles, from every side of him: they count from his south-west corner
        npc.aggressiveHandler?.radius = 5 + npc.size() - 1
        look()
    }

    /** His look for the prayers he has up (the fan server's offsets, which 634's head icons bear out). */
    private fun look() {
        val m = !out[0]; val r = !out[1]; val g = !out[2]
        val off = when {
            m && r && g -> 60; m && r -> 0; m && g -> 30; r && g -> 45; m -> 105; r -> 75; g -> 90; else -> 15
        }
        val id = Dg.npc634(LOOKS + off + step)
        if (npc.id != id) npc.transformWithHpCarryover(id)
    }

    override fun hit(state: BattleState) {
        if (state.attacker is Familiar) return
        val i = when (state.style) { CombatStyle.MELEE -> 0; CombatStyle.RANGE -> 1; CombatStyle.MAGIC -> 2; else -> return }
        if (!out[i]) state.neutralizeHits()
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        for (i in 0..2) if (out[i] && now - used[i]!! >= OFF) { out[i] = false; look() }
        if (roaring > 0) { roarOn(); return true }
        if (now >= trampleAt && now > swungAt) { // never in the tick he swings
            val under = OccultBosses.under(this)
            if (under.isNotEmpty()) { trample(under); return true }
        }
        if (party().isEmpty()) {
            if (now >= idleAt) roar()
            return roaring > 0
        }
        idleAt = now + IDLE.random()
        if (target() == null) swungAt = now
        else if (now - swungAt > npc.properties.attackSpeed) { // his turn has gone by with nobody in reach
            swungAt = now
            if (roarsNow()) { roar(); return true }
        }
        return false
    }

    private fun roarsNow() = out.none { it } && RandomFunction.random(ROAR_IN) == 0

    /** Roars; [roarOn] has the rest, from the next tick. */
    fun roar() {
        scatters = party().isNotEmpty()
        if (scatters) roars++ else idleRoars++
        foe = target()
        npc.sendChat("Rraaaaawr!")
        npc.properties.isRetaliating = false // a hit does not turn him from it
        npc.walkingQueue.reset()
        stopFighting()
        roaring = 1
    }

    private fun roarOn() {
        stopFighting()
        npc.walkingQueue.reset()
        when (roaring++) {
            1 -> pose(14428, 2769)
            in 2 until RISE -> pose(14429, 2770)
            RISE -> { pose(14430, 2771); prayAgain(); if (scatters) scatter() }
            LAND -> orbs.distinct().forEach { sendGraphics(Bosses.gfx(2773), it) }
            BURST -> { burst(); fightOn() }
        }
    }

    private fun pose(seq: Int, spot: Int) { npc.animator.forceAnimation(Bosses.anim(seq)); npc.graphics(Bosses.gfx(spot)) }

    /** All three prayers come back; the crystals are none the sooner ready. */
    private fun prayAgain() { out.fill(false); look() }

    private fun scatter() {
        val free = FurnishedBosses.free(this, 0, 15)
        for (p in party()) {
            val about = free.filter { it != p.location && AbandonedBosses.near(it, p.location, 1) }.shuffled()
            for (l in listOf(p.location) + (0 until ORBS - 1).map { about.getOrElse(it) { p.location } }) {
                orbs += l
                Projectile.create(npc.centerLocation, l, Dg.spot(2414), 120, 0, 10, 60, 40, 0).send()
            }
        }
    }

    /** Each orb bursts on whoever is on its tile or beside it, [ORBS] on one player at most, and never takes their last life point. */
    private fun burst() {
        orbs.distinct().forEach { sendGraphics(Bosses.gfx(2417), it) }
        for (p in party()) repeat(minOf(ORBS, orbs.count { AbandonedBosses.near(it, p.location, 1) })) {
            val hit = p.skills.maximumLifepoints * ORB_PERCENT.random() / 100
            p.impactHandler.manualHit(npc, minOf(hit, p.skills.lifepoints - 1).coerceAtLeast(0), HitsplatType.NORMAL)
        }
        orbs.clear()
    }

    private fun fightOn() {
        roaring = 0
        idleAt = getWorldTicks() + IDLE.random()
        swungAt = getWorldTicks()
        npc.properties.isRetaliating = true
        foe?.takeIf { it in party() }?.let { npc.attack(it) }
        foe = null
    }

    private fun trample(under: List<Player>) {
        tramples++
        trampleAt = getWorldTicks() + TRAMPLE
        swungAt = getWorldTicks()
        npc.properties.combatPulse.setNextAttack(TRAMPLE)
        npc.walkingQueue.reset()
        npc.animator.forceAnimation(Bosses.anim(14426))
        for (p in under) {
            sendMessage(p, "The beast tramples you.")
            p.walkingQueue.reset()
            p.locks.lockMovement(2)
            p.properties.combatPulse.delayNextAttack(2) // down for a second, and then on with the fight
            animate(p, FLOORED, true)
            p.impactHandler.manualHit(npc, most * TRAMPLE_PERCENT.random() / 100, HitsplatType.NORMAL)
        }
    }

    /** [p] uses crystal [s]. */
    fun deactivate(p: Player, s: Scenery) {
        val i = CRYSTALS.indexOf(Dg.loc601(s.id)).takeIf { it >= 0 && !spent(it) } ?: return
        animate(p, 832)
        used[i] = getWorldTicks()
        out[i] = true
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, SPENT[i])), SPENT_FOR)
        look()
    }

    override fun died() { orbs.clear() }

    companion object {
        /** 634's first look (its melee and ranged prayers up), its others 15 apart. */
        const val LOOKS = 11752
        /** The crystals of the warrior, ranger and mage (634's), charged and spent. */
        val CRYSTALS = listOf(53977, 53979, 53978)
        val SPENT = listOf(53980, 53982, 53981)
        /** Ticks a prayer stays out, and a crystal spent ("nearly 30 seconds"). */
        const val OFF = 25
        const val SPENT_FOR = 50
        /** With every prayer up, one turn in this many is a roar. */
        const val ROAR_IN = 5
        private val IDLE = 40..80
        /** Ticks from his roar to his rising, the orbs' landing and their bursting. */
        const val RISE = 5
        const val LAND = 7
        const val BURST = 8
        const val ORBS = 4
        /** An orb's hit, of one's full life points: 190 to 230 at 990. */
        val ORB_PERCENT = 19..23
        const val TRAMPLE = 5
        /** 300 to 400 of the old life points, where his highest hit was some 540. */
        val TRAMPLE_PERCENT = 56..75
        /** A player flung off their feet, as the Rammernaut's. */
        private const val FLOORED = 10070
        /**
         * His highest hits by level step, ten times ours in 2010-11: 167, 223, 500 and 520 at levels 99, 145, 417 and 437
         * (Monster Examine, the wiki); a straight line between and past them (ours).
         */
        val MOST = listOf(17, 22, 28, 33, 36, 38, 41, 43, 46, 48, 50, 52, 54, 56, 58)
    }
}

/**
 * Yk'Lagor the Thunderous, as the game had him from 27 August 2010 (his pillars, the teleport rule) to 2012: the wiki's
 * revisions and pictures of those years, RSBandB (2011-09), Tip.It, RuneHQ and Jagex's files of 2010, 2011 and 2013.
 *
 * Bound: eight mysterious mages (8 npcs of Jagex's, one each) hold him down and leave everyone be till attacked, then cast
 * Fire Blast. Once four have been drawn away, by a fight or dead, he breaks out: "My turn!", and with "You dare steal my
 * power?" a blast at everyone that kills every mage left. Nothing can touch him till then.
 * Free, he never leaves his spot, reaches his whole room and swings every three ticks (Jagex's npc parameter 14). While
 * all he can see are beside him it is melee, at any of them, that Protect from Melee stops but for a little prayer; as soon
 * as one of them is not, "Fear my wrath!" and magic at everyone, behind a pillar or not, that Protect from Magic stops
 * most of. With everyone behind a pillar he throws nothing.
 * After every five to eight attacks (5, 7 and 6 in the wiki's example of 2010-08) a special, in turn, the first always the
 * pull, and before any attack: "Come closer!" drags everyone in sight to his side, heals him 15% a player, drains prayer,
 * puts protection prayers out and stuns "for a relatively long time", so that one can pray again before it is over;
 * "This is... TRUE POWER!" hits everyone in sight for up to all their life points, whatever they pray, but no familiar.
 *
 * The fan server's (its numbers where the pages have none): one chance in five a tick to break out, ten ticks from there to
 * the blast and five more to the pull, the pull seven ticks after his shout and the quake's hit seven after his.
 * Ours: how often he and the mages cry out; that the pull takes hold as its purple light shows, five ticks after the shout;
 * half of one's prayer points drained by it and one by a blocked blow (the pages differ on whether that drains at all);
 * [NO_PRAYER] (RuneHQ's later 4 seconds) and [HELD]; that 40% of his magic gets through the prayer; most of [MOST].
 */
class YkLagor(npc: DungeonMonster) : BossFight(npc) {
    enum class Move { MELEE, MAGIC, PULL, QUAKE }

    /** How often he has done each. */
    val done = EnumMap<Move, Int>(Move::class.java)
    /** The most his blows and his magic do. */
    val most = MOST[OccultBosses.step(npc.id, FIRST)]
    val mages = ArrayList<DungeonMonster>()
    /** Held down by the mages, the ten ticks of his breaking out too. */
    var channelling = true; private set
    /** The tick his blast comes, once he breaks out. */
    private var blastAt = -1
    /** Whether the mages still have him, and nothing has begun to give: his music is another till then. */
    val subdued: Boolean get() = channelling && blastAt < 0
    private var lieAt = 0
    /** The party in his room a tick ago. */
    private var watched = emptySet<Player>()
    /** How many of the party's deaths he has crowed over. */
    var gloats = 0; private set

    /** His plain attacks left before his next special, and which that is. */
    private var plain = 0
    private var special = Move.PULL
    private var busyUntil = 0
    private var strikesAt = -1
    /** He has cried out and his special has yet to land: the time to get behind a pillar. */
    val warning: Boolean get() = getWorldTicks() <= strikesAt
    /** Whom his next blow is for. */
    private var mark: Player? = null
    /** What is still to happen, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    /** Whom the pull has stunned, and until which tick; and whose protection prayers stay out till when. */
    val held = HashMap<Player, Int>()
    val injured = HashMap<Player, Int>()
    private val shaken = HashSet<Player>()

    override val handler = object : MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14392))) {
        /** Anyone in his room holds his mind: whom he can see is asked as he swings. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? =
            if (!channelling && dungeon.map.roomAt(victim.location) == npc.room) isAttackable(entity, victim) else InteractionType.NO_INTERACT

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            if (getWorldTicks() < busyUntil) return -1
            val seen = party().filter { !hidden(it) }
            if (seen.isEmpty()) return -1 // everyone behind a pillar
            keepPrayersOff()
            val t = (victim as? Player)?.takeIf { it in seen } ?: seen.random()
            val move = when {
                plain <= 0 -> special
                seen.all(::inMelee) -> Move.MELEE
                else -> Move.MAGIC
            }
            start(move, t)
            mark = seen.random()
            npc.properties.combatPulse.setNextAttack(busyUntil - getWorldTicks())
            npc.properties.combatPulse.setCombatFlags(t)
            return -1 // in a swing's place
        }
    }

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true)
        npc.aggressiveHandler?.radius = 16 // his whole room
        // on his face towards the way in, as the wiki's picture of 2011-12 has him
        npc.direction = Direction.getDirection(dungeon.map.tile(npc.room, 7, 10), dungeon.map.tile(npc.room, 7, 2))
        MAGES.forEachIndexed { i, (x, y) ->
            val m = DungeonMonster(Dg.npc634(MAGE + i), dungeon.map.tile(npc.room, x, y), dungeon, npc.room)
            m.fight = MysteriousMage(m)
            m.init(); m.setAggressive(false); m.isWalks = false; m.setNeverWalks(true)
            mages += m
        }
    }

    /** Whether [m] has let go of him: dead, or in a fight. */
    private fun distracted(m: DungeonMonster): Boolean = !m.isActive || m.skills.lifepoints <= 0 || m.inCombat() || (m.fight as MysteriousMage).foe in party()
    fun distracted(): Int = mages.count(::distracted)

    /** The tiles to hide on, one behind each pillar. */
    val hides: List<Location> by lazy { PILLARS.map { (x, y) -> dungeon.map.tile(npc.room, x, y) } }
    /** Whether [p] stands behind one of the pillars. */
    fun hidden(p: Player): Boolean = p.location in hides

    override fun attackable(by: Entity, message: Boolean): Boolean {
        if (channelling) {
            if (message && by is Player) sendMessage(by, "The mages' power keeps you from harming him.")
            return false
        }
        if (by !is Player || by !in held) return true
        if (message) sendMessage(by, "You're stunned.")
        return false
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val ready = due.filter { it.first <= now }
        due.removeAll(ready)
        ready.forEach { it.second() }
        held.entries.removeIf { (p, until) -> now >= until || !p.isActive || p.skills.lifepoints <= 0 }
        keepPrayersOff()
        val newcomer = party().any { it !in watched }
        gloat()
        if (channelling) { stopFighting(); bound(now, newcomer); return true }
        // "as soon as he sees a player" (RuneHQ): the first to come back is seen at once
        if (npc.isAggressive && target() == null) party().filter { !hidden(it) }.randomOrNull()?.let { npc.attack(it) }
        // on to another of those about him: his fight turns him only to the one it is at
        mark?.let { if (it in party() && target() != null && target() !== it) npc.properties.combatPulse.attack(it) }
        mark = null
        return false
    }

    /** Whoever of the party was standing here a tick ago and has died gets a word. */
    private fun gloat() {
        if (!channelling && watched.any { it.skills.lifepoints <= 0 && dungeon.map.roomAt(it.location) == npc.room }) {
            gloats++
            npc.sendChat("Another kill for the Thunderous!")
        }
        watched = party().toSet()
    }

    private fun bound(now: Int, newcomer: Boolean) {
        if (blastAt >= 0) {
            if (now >= blastAt) myTurn()
            return
        }
        // his writhing runs 14 ticks and a bit; begun anew for whoever comes in
        if (now >= lieAt || newcomer) {
            lieAt = now + LIES
            act(14442); npc.graphics(Graphics(165))
        }
        if (distracted() >= FREE_AT && RandomFunction.random(5) == 0) {
            act(14443); npc.graphics(Graphics(166)); npc.sendChat("My turn!")
            blastAt = now + BREAKS
            shake(BREAKS)
            return
        }
        if (RandomFunction.random(CRIES) == 0) npc.sendChat("RELEASE ME!")
        val chanting = mages.filter { !distracted(it) }
        if (now % 5 == 0) for (m in chanting) {
            m.faceLocation(npc.centerLocation)
            animate(m, Animation(3645)); Projectile.create(m.location, npc.location.transform(2, 2, 0), Dg.spot(2704), 39, 39, 55, 70, 0, 0).send()
        }
        if (RandomFunction.random(CRIES) == 0) chanting.randomOrNull()?.sendChat(QUOTES.random())
    }

    /** Free: his blast at everyone, and the end of every mage left. */
    fun myTurn() {
        channelling = false
        npc.sendChat("You dare steal my power?")
        blast()
        for (m in mages) if (m.isActive && m.skills.lifepoints > 0) {
            m.graphics(Bosses.gfx(2755))
            m.impactHandler.manualHit(npc, m.skills.lifepoints, HitsplatType.NORMAL)
        }
        busyUntil = getWorldTicks() + 5
        party().randomOrNull()?.let { npc.attack(it) }
    }

    /** [move], at [t] if it is at one. */
    fun start(move: Move, t: Player) {
        done.merge(move, 1, Int::plus)
        busyUntil = getWorldTicks() + when (move) {
            Move.MELEE -> { plain--; strike(t); npc.properties.attackSpeed }
            Move.MAGIC -> { plain--; npc.sendChat("Fear my wrath!"); blast(); npc.properties.attackSpeed }
            Move.PULL -> comeCloser()
            Move.QUAKE -> truePower()
        }
        if (move != Move.PULL && move != Move.QUAKE) return
        plain = BETWEEN.random()
        special = if (move == Move.PULL) Move.QUAKE else Move.PULL
    }

    /** 634's animation [id], that his blocks do not cut short. */
    private fun act(id: Int) = npc.animator.forceAnimation(Animation(Dg.seq(id), Animator.Priority.HIGH))

    private fun prays(p: Player, prayer: PrayerType) = p.prayer.get(AncientCurses.inOpenBook(p, prayer))
    private fun roll(p: Player, style: CombatStyle) = if (style.swingHandler.isAccurateImpact(npc, p, style)) CombatSwingHandler.rollHit(most) else 0

    private fun strike(p: Player) {
        act(14392)
        var hit = roll(p, CombatStyle.MELEE)
        if (prays(p, PrayerType.PROTECT_FROM_MELEE)) {
            AncientCurses.deflect(p, npc, CombatStyle.MELEE, hit)
            hit = 0
            p.skills.decrementPrayerPoints(1.0)
        }
        after(1) { if (p in party()) p.impactHandler.handleImpact(npc, hit, CombatStyle.MELEE) }
    }

    /** His magic, at everyone in the room, behind a pillar too. */
    private fun blast() {
        act(14525); npc.graphics(Bosses.gfx(2754))
        for (p in party()) {
            val lands = 41 + 35 + 5 * Bosses.gap(npc, p.location)
            Projectile.create(npc, p, Dg.spot(2733), 75, 30, 41, lands).send()
            var hit = roll(p, CombatStyle.MAGIC)
            if (prays(p, PrayerType.PROTECT_FROM_MAGIC)) {
                AncientCurses.deflect(p, npc, CombatStyle.MAGIC, hit)
                hit = hit * THROUGH / 100
            }
            after(lands / 30) {
                if (p !in party()) return@after
                p.graphics(Bosses.gfx(2755))
                p.impactHandler.handleImpact(npc, hit, CombatStyle.MAGIC)
            }
        }
    }

    private fun comeCloser(): Int {
        npc.sendChat("Come closer!")
        strikesAt = getWorldTicks() + GRABS
        after(GRABS) {
            act(14390); npc.graphics(Bosses.gfx(2768))
            val (safe, seen) = party().partition(::hidden)
            safe.forEach { sendMessage(it, "Hiding behind the pillar manages to stop Yk'Lagor from pulling you in.") }
            if (seen.isNotEmpty()) after(2) { npc.sendChat("There is no escape!") }
            seen.forEach(::pull)
        }
        return GRABS + 4
    }

    /** Drags [p] to his side. */
    fun pull(p: Player) {
        sendMessage(p, "Yk'Lagor sees you and pulls you closer, energising him.")
        heal(npc, npc.skills.maximumLifepoints * 15 / 100)
        p.pulseManager.clear(); p.walkingQueue.reset()
        p.graphics(Bosses.gfx(2767))
        p.skills.decrementPrayerPoints(p.skills.prayerPoints / 2)
        val now = getWorldTicks()
        injured[p] = now + NO_PRAYER
        keepPrayersOff()
        sendMessage(p, INJURED)
        held[p] = now + HELD
        p.locks.lockMovement(HELD)
        val others = party().filter { it !== p }.map { it.location }
        val to = FurnishedBosses.free(this).filter { Bosses.gap(npc, it) == 1 && it !in others }.minByOrNull { it.getDistance(p.location) }
        if (to == null || to == p.location) animate(p, Dg.seq(14388)) else forceMove(p, p.location, to, 0, 30, null, Dg.seq(14388))
        // a player stunned at once would never be moved
        after(3) {
            val until = held[p] ?: return@after
            p.clocks[Clocks.STUN] = until
            playAudio(p, Sounds.STUNNED_2727)
            sendMessage(p, "You've been stunned.")
        }
    }

    private fun truePower(): Int {
        npc.sendChat("This is...")
        strikesAt = getWorldTicks() + QUAKES
        after(3) { act(14412); npc.graphics(Bosses.gfx(2776)) }
        after(5) {
            npc.sendChat("TRUE POWER!")
            for ((x, y) in CRACKS) sendGraphics(Graphics(1551, 20, 10), dungeon.map.tile(npc.room, x, y))
            shake(3)
        }
        after(QUAKES) { for (p in party()) if (!hidden(p)) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(p.skills.maximumLifepoints), HitsplatType.NORMAL) }
        return QUAKES + 1
    }

    /** The whole room shakes for [ticks]. */
    private fun shake(ticks: Int) {
        for (p in party()) { shaken += p; PlayerCamera(p).shake(0, 2, 1, 10, 120) }
        after(ticks, ::settle)
    }
    private fun settle() { shaken.forEach { PlayerCamera(it).reset() }; shaken.clear() }

    /** The injured's protection prayers go out, the Deflect curses too; they are told when they try one. */
    private fun keepPrayersOff() {
        val now = getWorldTicks()
        for ((p, until) in injured.entries.toList()) {
            if (now >= until || !p.isActive) { injured.remove(p); continue }
            val lit = Ballak.PROTECTION.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }
            lit.forEach { p.prayer.toggle(it) }
            if (lit.isNotEmpty() && until - now < NO_PRAYER) sendMessage(p, INJURED)
        }
    }

    override fun left(p: Player) { release(p); injured.remove(p); if (shaken.remove(p)) PlayerCamera(p).reset() }
    override fun dying() { due.clear(); held.keys.toList().forEach(::release); injured.clear(); settle() }
    override fun died() { mages.filter { it.isActive }.forEach { poofClear(it) }; mages.clear() }

    private fun release(p: Player) {
        if (held.remove(p) != null) { p.locks.unlockMovement(); p.clocks[Clocks.STUN] = 0 }
    }

    /**
     * One of the mages that hold him: it fights back with Fire Blast, for 15 at most (150 of the old life points), and
     * minds whoever drew it away as long as they are in the room (ours), in its sight or not.
     */
    class MysteriousMage(npc: DungeonMonster) : BossFight(npc) {
        var foe: Player? = null; private set
        override fun tick(): Boolean {
            val at = target()
            if (at != null) foe = at else foe?.let { if (it in party()) npc.attack(it) else foe = null }
            return false
        }
        override val handler = object : MultiSwingHandler(SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(711), Graphics(129, 96),
            Graphics(131, 96), Projectile.create(null as Entity?, null, 130, 40, 36, 52, 75, 15, 11))) {
            override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = MAGE_MOST
            override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
            override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
                super.visualize(entity, victim, state)
                playGlobalAudio(entity.location, Sounds.FIREBLAST_CAST_AND_FIRE_155)
            }
            override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
                super.visualizeImpact(entity, victim, state)
                if (victim != null) playGlobalAudio(victim.location, Sounds.FIREBLAST_HIT_156)
            }
        }
    }

    companion object {
        /** 634's first of his fifteen, and of the eight mages. */
        const val FIRST = 11872
        const val MAGE = 11887
        const val MAGE_MOST = 15
        /** How many mages must let go. */
        const val FREE_AT = 4
        /** From "My turn!" to his blast. */
        const val BREAKS = 10
        /** From "Come closer!" to the pull, and from "This is..." to the quake's hit. */
        const val GRABS = 5
        const val QUAKES = 7
        /** For how many ticks a pulled player can't use a protection prayer, and can't move or fight. */
        const val NO_PRAYER = 7
        const val HELD = 10
        val BETWEEN = 5..8
        const val INJURED = "You've been injured and you cannot use protective prayers!"
        /** What gets through Protect from Magic, of a hundred. */
        const val THROUGH = 40
        private const val LIES = 14
        private const val CRIES = 30
        val MAGES = listOf(7 to 3, 4 to 5, 3 to 8, 4 to 11, 7 to 12, 10 to 11, 11 to 8, 10 to 5)
        /** The tiles between each pillar and the wall behind it. */
        val PILLARS = listOf(1 to 6, 1 to 9, 14 to 9, 14 to 6)
        val CRACKS = listOf(5 to 11, 2 to 13, 10 to 11, 13 to 12, 11 to 8, 11 to 6, 13 to 4, 9 to 5, 10 to 3, 3 to 3, 4 to 9, 7 to 4, 4 to 6)
        val QUOTES = listOf("We will break you!", "You've outlived your use!", "You do not belong here.", "Your soul belongs to us!",
            "Mah zodas'bakh me'ah.", "There is no escape!", "So much power!")
        /**
         * His most by level step (levels 141 to 740), ten times ours in 2010-12: 275 at level 200, "300-400+" at the most
         * a party of five meets (the wiki, 2010); a line through them, ours.
         */
        val MOST = listOf(25, 26, 28, 29, 31, 32, 34, 35, 37, 38, 40, 41, 43, 44, 46)
    }
}

/**
 * Flesh-Spoiler Haasghenahk, as the game had him from 2010 to 2012 (the wiki's revisions, Tip.It, live-game bots, Jagex's files; the
 * package's README has each source). A stalker of five tiles square, a swing every eight ticks in both his forms, his spawn's every
 * three (npc parameter 14).
 *
 * First form. Magic: his eye lights up and hurts his target from afar. Melee: he shoots his eyeball out of its socket at whoever is
 * beside him and pushes it back in with his tongue. He opens with magic alone, till it meets a Protect from Magic (wiki 2010-09,
 * Tip.It); from then on "he changes attack styles based on what your protection prayer you're using" (wiki, 2010-11-24): the eyeball
 * at who prayed against magic as he last struck, the light at who prayed against melee, going from one of the party to another.
 * Whoever has turned to Protect from Melee by the time the eyeball lands has him for good: he "will stay on that person and only use
 * melee" (Tip.It; the wiki's trick of 2011-11: pray against magic, let him attack, then turn to melee), with a light at everyone in
 * the room now and then. "It is impossible to walk under" him: he slams down on whoever is, through prayer (wiki, 2010-11 on). Every
 * 15 seconds his flesh-spoiling hurts everyone in the room, whatever they pray (wiki 2012-06, Tip.It), in both forms.
 *
 * Killed, he swells up, bursts, and leaves his eye standing on its spine, whole again, and five spawn. The eye stays where it is,
 * faces south as it appears (2011-04) and has only its light (wiki 2010-09 to 2012-06; Tip.It and the wiki of 2014 say it had not even
 * that). The spawn run, and all go for one player at a time (wiki 2012-08); Protect from Melee stops them. They die with the eye.
 *
 * 634's files: the burst (2766) starts in the very pose his death (14467) ends in, his whole body swollen, and the eye's coming (14472) has it
 * fall from there; a spawn flies as 2765 and lands with 14477; its leap (14474) carries it a tile and a half, its bite (14475) none.
 * The pair 2774 and 2775 (an orb and its burst, the runebound behemoth's looks again) we take for his flesh-spoiling: the
 * fan server plays the second at it, and the wiki of 2010 has him "occasionally" fire "a green orb at a player".
 * The fan server's: the group's light one turn in five, a pulse from 1 to his highest hit, the spawn's landing within six
 * tiles, three ticks after. Ours: either style as often at one who prays against neither, [PATIENCE], what a slam does and how
 * often, one leap in three beside its prey, a spawn's Attack (half again its level: "very accurate", wiki 2012-08).
 */
class FleshSpoiler(npc: DungeonMonster) : BossFight(npc) {
    enum class Blow { LIGHT, LIGHT_ALL, EYEBALL, SLAM, PULSE }

    private val step = (Dg.id634(npc.id) ?: FIRST).let { if (it >= FIRST) it - FIRST else it - EYE }
    /** His highest hit in either style and either form, and a spawn's. */
    val most = MOST[step]
    val mostSpawn = MOST_SPAWN[step]
    /** How often he has done each. */
    val done = EnumMap<Blow, Int>(Blow::class.java)

    var eye = false; private set
    val spawn = ArrayList<DungeonMonster>()
    /** Whom his spawn all go for. */
    var prey: Player? = null; private set
    /** Whether his light has met a Protect from Magic, and who holds him with a Protect from Melee. */
    var turned = false; private set
    var held: Player? = null; private set
    /** The tick he was brought down in his first form, or 0. */
    private var downAt = 0
    private var swelling = false
    val bursting get() = downAt > 0
    private var pulseAt = 0
    private var slamAt = 0
    /** The tick he last swung: the blow lands in the next. */
    private var swungAt = 0
    /** Since when his target has kept out of the eyeball's reach, or 0. */
    private var waits = 0
    /** Whom to turn on, in his own tick: his fight is still at its blow as that lands. */
    private var turnTo: Player? = null

    /** The next turn's dice: whether his light is for everyone, and which style for one who prays against neither. */
    private var forAll = false
    private var coin = false
    private fun roll() { forAll = RandomFunction.random(ALL_IN) == 0; coin = RandomFunction.random(2) == 0 }

    /** What each of the party prayed against as he last struck, melee or magic: his next blow goes by it. */
    val read = HashMap<Player, CombatStyle?>()
    private fun prays(p: Player) = listOf(CombatStyle.MAGIC, CombatStyle.MELEE).firstOrNull { p.hasProtectionPrayer(it) }

    /** Whether he means to use his eyeball on [p] this turn. */
    private fun eyeballs(p: Entity): Boolean = when {
        eye || !turned || forAll -> false
        p === held -> true
        p !is Player -> coin
        else -> when (if (p in read) read[p] else prays(p)) { CombatStyle.MAGIC -> true; CombatStyle.MELEE -> false; else -> coin }
    }

    /** What is still to land, by tick. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14463)),
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13320)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14469)),
    ) {
        private fun beside(victim: Entity) = Bosses.gap(npc, victim.location) == 0 || CombatStyle.MELEE.swingHandler.canSwing(npc, victim) == InteractionType.STILL_INTERACT

        /** His light from anywhere in the room; for his eyeball he comes up, but not for ever. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            if (dungeon.map.roomAt(victim.location) != npc.room) return InteractionType.NO_INTERACT
            val now = getWorldTicks()
            if (eyeballs(victim) && !beside(victim)) {
                if (npc.properties.combatPulse.getNextAttack() > now) return InteractionType.NO_INTERACT
                if (waits == 0) waits = now
                if (now - waits < PATIENCE) return InteractionType.NO_INTERACT
            }
            type = CombatStyle.MAGIC // left at melee by his eyeball, he would have to walk up to whoever is off
            return if (Bosses.gap(npc, victim.location) == 0 || isProjectileClipped(entity, victim, false)) isAttackable(entity, victim) else InteractionType.NO_INTERACT
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            swungAt = getWorldTicks()
            val melee = victim != null && eyeballs(victim) && beside(victim)
            next = attacks[if (melee) 1 else if (eye) 2 else 0]
            waits = 0
            val all = !melee && !eye && turned && forAll
            did(if (melee) Blow.EYEBALL else if (all) Blow.LIGHT_ALL else Blow.LIGHT)
            if (all) party().filter { it != victim }.let { others -> after(1) { others.forEach(::light) } }
            roll()
            super.swing(entity, victim, state)
            return 1 // his light flies no way, and his eyeball is out in half a second (a recording of 2012)
        }

        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            val p = victim as? Player
            if (state?.style == CombatStyle.MELEE) held = p?.takeIf { it.hasProtectionPrayer(CombatStyle.MELEE) }
            else if (p?.hasProtectionPrayer(CombatStyle.MAGIC) == true) turned = true
            read.clear()
            party().associateWithTo(read, ::prays)
            if (held == null) party().takeIf { it.size > 1 }?.let { turnTo = it.random() }
        }
    }

    private fun did(b: Blow) { done.merge(b, 1, Int::plus) }

    /** His light on [p], one of many. */
    private fun light(p: Player) {
        if (eye || bursting || p !in party()) return
        val hit = if (CombatStyle.MAGIC.swingHandler.isAccurateImpact(npc, p, CombatStyle.MAGIC)) CombatSwingHandler.rollHit(most) else 0
        val prayer = AncientCurses.inOpenBook(p, PrayerType.PROTECT_FROM_MAGIC)
        if (p.prayer.get(prayer)) AncientCurses.deflect(p, npc, CombatStyle.MAGIC, hit)
        p.impactHandler.handleImpact(npc, if (p.prayer.get(prayer)) 0 else hit, CombatStyle.MAGIC)
    }

    override fun spawned() {
        // a monster's five tiles, from every side of him: they count from his south-west corner
        npc.aggressiveHandler?.radius = 5 + npc.size() - 1
        roll()
    }

    override fun takes(hit: Int, state: BattleState?): Int {
        if (bursting) return 0
        if (eye || hit < npc.skills.lifepoints) return hit
        downAt = getWorldTicks()
        return npc.skills.lifepoints - 1
    }

    override fun left(p: Player) { if (held === p) held = null; if (prey === p) prey = null; if (turnTo === p) turnTo = null; read.remove(p) }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val party = party()
        val lands = due.filter { now >= it.first }
        due.removeAll(lands)
        lands.forEach { it.second() }
        held?.let { if (it !in party) held = null else if (it !== target()) npc.attack(it) }
        if (bursting) {
            stopFighting(); npc.walkingQueue.reset()
            if (!swelling) { swelling = true; npc.properties.isRetaliating = false; npc.animator.forceAnimation(Bosses.anim(14467)) }
            if (now - downAt >= SWELLS) burst()
            return true
        }
        turnTo?.let { turnTo = null; if (it in party && it !== target()) npc.attack(it) }
        if (pulseAt == 0 && party.isNotEmpty()) pulseAt = now + PULSE
        if (pulseAt in 1..now) { pulseAt = now + PULSE; if (party.isNotEmpty()) pulse(party) }
        if (!eye && now >= slamAt && now > swungAt + 1) OccultBosses.under(this).takeIf { it.isNotEmpty() }?.let { slamAt = now + SLAM; slam(it) }
        if (eye) hunt(party)
        return false
    }

    /** An orb to each of [party], that nothing stops. */
    private fun pulse(party: List<Player>) {
        did(Blow.PULSE)
        if (eye) animate(npc, Bosses.anim(14469), true)
        for (p in party) {
            Projectile.create(npc, p, Dg.spot(2774), if (eye) 90 else 70, 25, 15, 50, 10, 0).send()
            after(2) {
                if (p !in party()) return@after
                p.graphics(Bosses.gfx(2775))
                p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
            }
        }
    }

    private fun slam(under: List<Player>) {
        did(Blow.SLAM)
        for (p in under) {
            sendMessage(p, "The creature slams down on you from above!")
            p.impactHandler.manualHit(npc, most * SLAM_PERCENT.random() / 100, HitsplatType.NORMAL)
        }
    }

    /** The eye and his spawn. */
    private fun burst() {
        downAt = 0
        eye = true
        turned = false; held = null; turnTo = null
        val centre = npc.centerLocation
        sendGraphics(Bosses.gfx(2766), centre)
        npc.transform(Dg.npc634(EYE + step))
        npc.skills.lifepoints = npc.skills.maximumLifepoints
        npc.isWalks = false; npc.setNeverWalks(true)
        npc.aggressiveHandler?.radius = 16 // the whole room (ours): it comes to nobody
        npc.properties.isRetaliating = true
        npc.properties.teleportLocation = centre.transform(-1, -1, 0) // in the middle of where he stood
        npc.animator.forceAnimation(Bosses.anim(14472))
        npc.faceLocation(centre.transform(0, -5, 0))
        npc.properties.combatPulse.setNextAttack(BORN)
        val free = FurnishedBosses.free(this).filter { maxOf(abs(it.x - centre.x), abs(it.y - centre.y)) in 2..6 }.shuffled()
        val tiles = free.filter { reaches(centre, it) }.ifEmpty { free }.take(SPAWNED)
        for (l in tiles) Projectile.create(centre, l, Dg.spot(2765), 150, 0, 5, FLIES * 30, 40, 0).send()
        after(FLIES) { tiles.forEach(::land) }
    }

    /** Whether nothing stands between [from] and [l]. */
    private fun reaches(from: Location, l: Location) = CombatSwingHandler.isProjectileClipped(from, l, false)

    private fun land(l: Location) {
        val s = DungeonMonster(Dg.npc634(SPAWN + step), l, dungeon, npc.room)
        s.summoned = true // it drops nothing
        s.fight = Spawn(s)
        s.init()
        s.properties.isRetaliating = false // [hunt] says whom it goes for
        s.isWalks = false
        s.walkingQueue.setRunning(true)
        s.animator.forceAnimation(Bosses.anim(14477))
        s.properties.combatPulse.setNextAttack(2)
        spawn += s
    }

    /** All his spawn go for one of [party], till they are gone. */
    private fun hunt(party: List<Player>) {
        spawn.removeIf { !it.isActive || it.skills.lifepoints <= 0 }
        if (prey !in party) prey = party.randomOrNull()
        val p = prey ?: return spawn.forEach { it.properties.combatPulse.stop() }
        for (s in spawn) { s.walkingQueue.setRunning(true); if (s.properties.combatPulse.getVictim() !== p) s.attack(p) }
    }

    /** His spawn die with him. */
    override fun dying() { spawn.filter { it.isActive && it.skills.lifepoints > 0 }.forEach { it.skills.lifepoints = 0; it.startDeath(npc) } }
    override fun died() { due.clear(); spawn.clear() }

    /** One of his spawn: a bite beside its prey, or a leap at it, from a tile off too. */
    inner class Spawn(npc: DungeonMonster) : BossFight(npc) {
        override val handler = object : MultiSwingHandler(true,
            SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14475)), SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14474)),
        ) {
            private fun beside(victim: Entity) = CombatStyle.MELEE.swingHandler.canSwing(npc, victim) == InteractionType.STILL_INTERACT
            override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
                if (Bosses.gap(npc, victim.location) == 0) return InteractionType.NO_INTERACT // it steps out from under them
                if (beside(victim) || (Bosses.gap(npc, victim.location) == 2 && isProjectileClipped(entity, victim, true))) return isAttackable(entity, victim)
                return InteractionType.NO_INTERACT
            }
            override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = mostSpawn
            override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
            override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
                val leaps = victim == null || !beside(victim) || RandomFunction.random(3) == 0
                current = attacks[if (leaps) 1 else 0]
                type = CombatStyle.MELEE
                if (leaps) leapt++ else bitten++
                state!!.style = CombatStyle.MELEE
                state.maximumHit = mostSpawn
                state.estimatedHit = if (isAccurateImpact(entity, victim, CombatStyle.MELEE)) rollHit(mostSpawn) else 0
                return 1
            }
        }
        override fun ends() = false
    }
    /** How often his spawn have bitten and leapt. */
    var bitten = 0; private set
    var leapt = 0; private set

    companion object {
        const val FIRST = 11925; const val EYE = 11895; const val SPAWN = 11910
        /** Him in his first form, of the step nearest [level] from below. */
        fun whole(level: Int): Int = (0..14).map { Dg.npc634(FIRST + it) }.let { ids -> ids.lastOrNull { NPCDefinition.forId(it).combatLevel <= level } ?: ids.first() }
        /** His light is for everyone one turn in so many. */
        const val ALL_IN = 5
        /** "Every 15 seconds". */
        const val PULSE = 25
        /** As long as his swelling (14467) and the eye's coming (14472) last. */
        const val SWELLS = 6
        private const val BORN = 2
        /** The spawn, and the ticks they fly. */
        const val SPAWNED = 5
        const val FLIES = 3
        /** How long he comes after someone with his eyeball before he turns his light on them. */
        const val PATIENCE = 8
        /** The runebound behemoth's trample ("a unique ability that the Behemoths use", wiki 2012-06), as often and as hard. */
        const val SLAM = 5
        val SLAM_PERCENT = 56..75
        /**
         * His highest hits by level step, ten times ours in 2010 to 2012: 265, 349 and 563 at levels 84, 151 and 327 (the wiki, Monster
         * Examine); a straight line between and past them (ours).
         */
        val MOST = listOf(27, 35, 40, 43, 46, 48, 50, 51, 53, 54, 55, 56, 57, 58, 59)
        /** A spawn's: 56 at level 45, "up to low 100s" by the levels most met him at; a straight line, 110 at 104 (ours). */
        val MOST_SPAWN = listOf(6, 7, 8, 9, 9, 10, 10, 10, 11, 11, 11, 11, 12, 12, 12)
    }
}

/** The Occult boss rooms' own locs: the runebound behemoth's crystals, the gravecreeper's lit tombs. */
class OccultBossListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        fun <T : BossFight> fight(p: Player, kind: Class<T>): T? = Dungeon.of(p)?.bossMonster?.fight?.takeIf { kind.isInstance(it) }?.let { kind.cast(it) }
        on(Dg.locs(RuneboundBehemoth.CRYSTALS), IntType.SCENERY, "deactivate") { p, node -> fight(p, RuneboundBehemoth::class.java)?.deactivate(p, node as Scenery); true }
        on(Dg.locs(Gravecreeper.LIT_TOMBS), IntType.SCENERY, "cleanse") { p, node -> fight(p, Gravecreeper::class.java)?.cleanse(p, node as Scenery); true }
    }
}
