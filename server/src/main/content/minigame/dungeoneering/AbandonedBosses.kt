package content.minigame.dungeoneering

import content.skill.prayer.AncientCurses
import core.api.*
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
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.SpellType
import core.game.node.entity.impl.Animator
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.system.timer.impl.FrozenImmunity
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.Sounds
import java.util.EnumMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The Abandoned bosses' fights (floors 12-17 and 30-35), as the 2010-11 wiki's Bosses page and each boss's own page tell
 * them (README), with a fan server's boss scripts for which seq and spot is whose and for the numbers the wiki never
 * gave (named so). Seqs and spots are 601's.
 */
object AbandonedBosses {
    /** The combat stats a drain takes: Attack, Defence, Strength, Ranged and Magic. */
    val COMBAT = listOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.RANGE, Skills.MAGIC)

    fun near(a: Location, b: Location, r: Int) = maxOf(abs(a.x - b.x), abs(a.y - b.y)) <= r

    /** A hit of up to [max] on [p], none through a protection prayer against [style] (null: through any prayer). */
    fun strike(fight: BossFight, p: Player, style: CombatStyle?, max: Int, delay: Int = 1) {
        val hit = if (style != null && p.hasProtectionPrayer(style)) 0 else RandomFunction.random(max + 1)
        p.impactHandler.manualHit(fight.npc, hit, HitsplatType.NORMAL, delay)
    }
}

/**
 * The bulwark beast, by the wiki's pages of 2010 to 2012, Tip.It's and other guides of 2010, the Smuggler's words, a Jagex
 * answer of April 2012, Jagex's own files and a video of a player alone against it at level 129 before the Evolution of Combat
 * ("the video"). Plates of stone stop melee and ranged; a pickaxe chips them at every swing and never misses, a bar at the top
 * of the screen shows what is left, and once they are gone it is hurt like any other. Magic goes through them all along, and
 * so does whatever is no swing of a player's (a familiar's, recoil, retribution).
 *
 * It attacks every four ticks and walks up to whoever it fights: a breath of stone at everyone in the room (ranged), a bolt
 * of lightning (magic) that jumps from the one it fights to the nearest it has not struck, till all are, or its teeth.
 * Each is stopped by its own protection prayer; lightning that jumps to someone who prays against it drains their prayer
 * instead. Now and then it stamps and rocks fall on everyone, that no prayer stops and nobody outruns, on itself too: they
 * chip its plates. Whoever runs under it is trampled, through prayer; one it steps over itself is not.
 *
 * Ours: the plates' 500 (tenths of our points) at any level (the video's bar and a fan server's 50); a chip's most, 40 with a
 * novite pickaxe and 2 more a tier (40 seen in April 2010 and 57 in the video with a promethium one, and Jagex's "scale the
 * damage accordingly"); one attack in 15 is rocks (the fan server's; two of 38 in the video) and hurts up to seven tenths of
 * its most, itself 2 to 6; the others four breaths to a bolt to a bite (23, 6 and 7 in the video); the 10 prayer points; a
 * jump a tick; that it stands still over whoever ran under it till it tramples them; which of its animations is the trample's; that it turns to another of a party every 30 to 60 ticks; its
 * most between and past the levels known.
 */
class BulwarkBeast(npc: DungeonMonster) : BossFight(npc) {
    /** Its most, by any attack. */
    val most = most(npc.definition.combatLevel)
    /** What is left of its plates, in tenths of our hit points. */
    var armour = ARMOUR; private set

    private var turnAt = 0
    private var was: Location? = null
    /** Whom it stepped over, till they are out from under it. */
    private val steppedOver = HashSet<Player>()
    /** Who sees its bar. */
    val watching = HashSet<Player>()

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13001))) {
        /** It closes in between its attacks, and shoots from where it has got to if one is due. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            val melee = CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            if (melee == InteractionType.STILL_INTERACT || victim !is Player || npc.properties.combatPulse.getNextAttack() > getWorldTicks()) return melee
            return CombatStyle.RANGE.swingHandler.canSwing(entity, victim)
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            if (trample()) { npc.properties.combatPulse.setCombatFlags(victim); return -1 } // in a swing's place
            val t = victim as? Player ?: return super.swing(entity, victim, state)
            val beside = CombatStyle.MELEE.swingHandler.canSwing(npc, t) == InteractionType.STILL_INTERACT
            when {
                RandomFunction.random(ROCKS_IN) == 0 -> rocks()
                else -> when (RandomFunction.random(if (beside) BREATHS + 2 else BREATHS + 1)) {
                    in 0 until BREATHS -> breath()
                    BREATHS -> lightning(t)
                    else -> return super.swing(entity, victim, state)
                }
            }
            npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
            npc.properties.combatPulse.setCombatFlags(t)
            return -1 // in a swing's place
        }
    }

    override fun spawned() {
        // the armoured form is the first of each pair
        val first = Dg.npc(FIRST)
        if ((npc.id - first) % 2 != 0) npc.transform(npc.id - 1)
    }

    override fun hit(state: BattleState) {
        val p = state.attacker as? Player ?: return
        if (armour <= 0 || state.style == CombatStyle.MAGIC) return
        state.neutralizeHits()
        val tier = if (state.style == CombatStyle.MELEE) pickaxe(p) else -1
        if (tier < 0) { sendMessage(p, "Your weapon fails to break through the beast's armour plates."); return }
        chip(1 + RandomFunction.random(chipMost(tier)))
        sendMessage(p, if (armour > 0) "Your pickaxe chips away at the beast's armour plates." else "Your pickaxe finally breaks through the heavy armour plates.")
    }

    /** [n] goes from its plates; at none it stands bare. */
    fun chip(n: Int) {
        if (armour <= 0) return
        armour = (armour - n).coerceAtLeast(0)
        if (armour == 0) { bar(); npc.transformWithHpCarryover(npc.id + 1) } else watching.forEach { ArmourBar.set(it, armour, ARMOUR) }
    }

    override fun tick(): Boolean {
        val now = getWorldTicks(); val party = party()
        bar(party)
        trample()
        if (now >= turnAt) {
            if (turnAt > 0 && target() != null) party.filter { it != target() }.randomOrNull()?.let { npc.properties.combatPulse.attack(it) }
            turnAt = now + TURN.random()
        }
        return false
    }

    /** The bar for each of [who], and for nobody else, while it has plates. */
    private fun bar(who: List<Player> = emptyList()) {
        watching.filter { it !in who || armour <= 0 }.forEach { watching.remove(it); ArmourBar.hide(it) }
        if (armour > 0) for (p in who) if (watching.add(p)) ArmourBar.show(p, "Bulwark Beast's Armour", armour, ARMOUR)
    }

    /** It tramples whoever ran under it, one of its attacks and so in a swing's place, once it is due; [steppedOver] are let be. False with nobody to trample. */
    private fun trample(): Boolean {
        val under = OccultBosses.under(this)
        steppedOver.retainAll(under)
        if (was != null && was != npc.location) steppedOver += under
        was = npc.location
        val hurt = under.filter { it !in steppedOver }
        if (hurt.isEmpty()) return false
        if (npc.properties.combatPulse.getNextAttack() > getWorldTicks()) { npc.walkingQueue.reset(); return false } // it stands over them till then
        npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
        animate(npc, Bosses.anim(13003))
        for (p in hurt) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
        return true
    }

    /** What [style] takes from [p] now: none through its protection prayer, else by the usual rolls. */
    private fun roll(p: Player, style: CombatStyle): Int =
        if (!p.hasProtectionPrayer(style) && style.swingHandler.isAccurateImpact(npc, p, style)) CombatSwingHandler.rollHit(most) else 0

    /** [then] in [ticks], if it and [p] are still at it. */
    private fun after(ticks: Int, p: Player, then: () -> Unit) = runWorldTask(ticks) {
        if (npc.isActive && npc.skills.lifepoints > 0 && p in party()) then()
    }

    /** Stone breathed at everyone in the room. */
    fun breath() {
        animate(npc, Bosses.anim(13006)); npc.graphics(Bosses.gfx(2394))
        for (p in party()) {
            val flight = 60 + 5 * Bosses.gap(npc, p.location)
            Projectile.create(npc, p, Dg.spot(2395), 35, 30, 41, flight).send()
            val hit = roll(p, CombatStyle.RANGE)
            after(flight / 30, p) { p.graphics(Bosses.gfx(2396)); p.impactHandler.handleImpact(npc, hit, CombatStyle.RANGE) }
        }
    }

    /** A bolt at [t] that jumps on to the nearest of the party, a tick a jump, till each is struck once. */
    fun lightning(t: Player) {
        animate(npc, Bosses.anim(13004)); npc.graphics(Bosses.gfx(2397))
        val flight = 60 + 5 * Bosses.gap(npc, t.location)
        Projectile.create(npc, t, Dg.spot(2398), 28, 28, 30, flight).send()
        after(flight / 30, t) { strike(t, hashSetOf(t)) }
    }

    private fun strike(p: Player, struck: HashSet<Player>) {
        p.graphics(Bosses.gfx(2399))
        p.impactHandler.handleImpact(npc, roll(p, CombatStyle.MAGIC), CombatStyle.MAGIC)
        if (struck.size > 1 && p.hasProtectionPrayer(CombatStyle.MAGIC)) p.skills.decrementPrayerPoints(DRAIN)
        val next = party().filter { it !in struck }.minByOrNull { it.location.getDistance(p.location) } ?: return
        struck += next
        Projectile.create(p, next, Dg.spot(2398), 28, 28, 0, 30).send()
        after(1, next) { strike(next, struck) }
    }

    /** It stamps, and rocks fall on everyone, its own back first. */
    fun rocks() {
        animate(npc, Bosses.anim(13007))
        for (p in party()) {
            p.graphics(Bosses.gfx(2400))
            after(ROCK_FALLS, p) { p.impactHandler.manualHit(npc, 1 + RandomFunction.random((most * 7 / 10).coerceAtLeast(1)), HitsplatType.NORMAL) }
        }
        runWorldTask(1) {
            if (!npc.isActive || npc.skills.lifepoints <= 0) return@runWorldTask
            val n = OWN_ROCK.random()
            npc.impactHandler.manualHit(npc, minOf(n, npc.skills.lifepoints - 1), HitsplatType.NORMAL)
            chip(10 * n)
        }
    }

    override fun left(p: Player) { if (watching.remove(p)) ArmourBar.hide(p) }
    override fun dying() = bar()

    companion object {
        const val FIRST = 10073
        const val ARMOUR = 500
        /** The rock in the room's corner a pickaxe is taken from, and the rock without it. */
        const val ROCK = 49295
        const val ROCK_EMPTY = 49296
        private const val ROCKS_IN = 15
        private const val BREATHS = 4
        private const val DRAIN = 10.0
        /** From its stamp to the rocks' landing (the video; 601's spot has its crash there). */
        private const val ROCK_FALLS = 3
        /** What a rock takes from itself (18 and 59 of the old life points in the video, "between 20 and 30" in May 2010). */
        private val OWN_ROCK = 2..6
        private val TURN = 30..60

        /** The tier (0-10) of the pickaxe [p] holds, or -1 for anything else; a bound one's name ends in (b). */
        fun pickaxe(p: Player): Int = p.equipment[3]?.name?.takeIf { "pickaxe" in it.lowercase() }?.let { n -> Supplies.METALS.indexOfFirst { n.startsWith(it, true) }.coerceAtLeast(0) } ?: -1
        /** The most a pickaxe of [tier] takes from the plates. */
        fun chipMost(tier: Int): Int = 40 + 2 * tier

        /** Its max hits the wiki has (2010-12 to 2012-11), by combat level, over ten; the first, between and past them ours, on a straight line. */
        private val MOST = listOf(19 to 35, 115 to 180, 129 to 199, 142 to 217, 153 to 239, 169 to 282)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = if (level > MOST.last().first) MOST.first() else MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt().coerceAtLeast(1)
        }
    }
}

/**
 * The hobgoblin geomancer, as he was from 2010 to 2012: the wiki's revisions of those years, Tip.It's, RuneHQ's and Global RuneScape's
 * guides, Jagex's files of builds 601 to 727, and a video of him at level 120 with its sound ("the video"; the package's README
 * has each source). A swing every five ticks (his files, the wiki, the video): his staff at whoever is beside him, earth blasts at
 * one or all, which Protect from Magic stops, and in their place now and then one of three spells that can miss. An
 * entangle holds one player for 12 seconds, though not from attacking or eating; once it has taken he teleports, always: right
 * beside a player he stood away from, far from one he stood beside (the video, four of four; its three that missed moved him
 * nowhere). A curse, in the colours of Confuse or of Weaken, takes 5% at most off every combat stat. A white ball at everyone in
 * the room hurts through any prayer, puts prayers out and keeps them out for 15 seconds; from whoever was praying it takes a few
 * points, and heals him a little, off one player only (the wiki of 2010, "slightly", and the video, six points a time at level
 * 120; later pages say all of them).
 * Ours: how often each comes (weights fitted to the video's 46 swings); an earth blast at all one time in three in a party; no
 * entangle at one still held, or just let go; the points taken, a twentieth of his level, and the life points healed, a twentieth of
 * his own, both fitted to the video; the most the ball and the entangle's touch hurt.
 */
class Geomancer(npc: DungeonMonster) : BossFight(npc) {
    /** His most, by staff or earth blast. */
    val most = most(npc.definition.combatLevel)

    enum class Spell(val weight: Int) { EARTH(6), STAFF(4), ENTANGLE(2), PRAYER(2), CURSE(1) }
    /** How often he has done each. */
    val cast = EnumMap<Spell, Int>(Spell::class.java)

    /** Players who may not pray, and until which tick. */
    val noPrayer = HashMap<Player, Int>()
    /** Players he holds, and until which tick. */
    private val held = HashMap<Player, Int>()
    private var toldAt = 0
    /** What is still to happen, by tick: spells in flight, his teleport. */
    private val due = ArrayList<Pair<Int, () -> Unit>>()
    private fun after(ticks: Int, act: () -> Unit) { due += getWorldTicks() + ticks to act }

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(12990), Graphics(Dg.spot(2715)), null, Bosses.shot(2720)),
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(12989)),
    ) {
        private var took = false
        /** Whom else this earth blast goes for. */
        private var others = emptyList<Player>()

        /** From anywhere in his room that a shot reaches: he stays where he has teleported to. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            if (!sees(victim)) return InteractionType.NO_INTERACT
            type = CombatStyle.MAGIC // left at melee by a swing of his staff, he would have to walk up to whoever is off
            npc.walkingQueue.reset()
            return isAttackable(entity, victim)
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val p = victim as? Player ?: return super.swing(entity, victim, state)
            val spell = pick(p)
            cast.merge(spell, 1, Int::plus)
            others = emptyList()
            when (spell) {
                Spell.EARTH -> {
                    if (RandomFunction.random(ALL_IN) == 0) others = party() - p
                    next = attacks[0]
                }
                Spell.STAFF -> next = attacks[1]
                else -> { // in the swing's place, here: by his own tick he has always swung
                    val pulse = npc.properties.combatPulse
                    pulse.setNextAttack(npc.properties.attackSpeed)
                    pulse.setCombatFlags(victim)
                    when (spell) { Spell.ENTANGLE -> entangle(p); Spell.PRAYER -> prayerSpell(p); else -> curse(p) }
                    return -1
                }
            }
            return super.swing(entity, victim, state).also { took = (state?.estimatedHit ?: 0) > 0 }
        }

        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            super.visualize(entity, victim, state)
            if (state?.style != CombatStyle.MAGIC) return
            playGlobalAudio(npc.location, Sounds.EARTHBLAST_CAST_AND_FIRE_128, 20)
            for (o in others) Bosses.shot(2720).transform(npc, o, true, 46, 10).send()
        }

        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
            if (state?.style != CombatStyle.MAGIC) return super.visualizeImpact(entity, victim, state)
            victim!!.animate(victim.properties.defenceAnimation)
            burst(victim, took)
        }

        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            if (state?.style != CombatStyle.MAGIC) return
            for (o in others) if (o in party()) {
                val hit = if (lands(o)) CombatSwingHandler.rollHit(most) else 0
                burst(o, hit > 0)
                o.impactHandler.handleImpact(npc, if (o.hasProtectionPrayer(CombatStyle.MAGIC)) 0 else hit, CombatStyle.MAGIC)
            }
            others = emptyList()
        }
    }

    private fun sees(e: Entity) = dungeon.map.roomAt(e.location) == npc.room && CombatSwingHandler.isProjectileClipped(npc, e, false)

    private fun burst(e: Entity, took: Boolean) {
        if (!took) return splash(e)
        e.graphics(Graphics(Dg.spot(2725), 96))
        playGlobalAudio(e.location, Sounds.EARTHBLAST_HIT_129)
    }

    private fun splash(e: Entity) {
        e.graphics(Graphics(85, 96))
        playGlobalAudio(e.location, Sounds.SPELLFAIL_227)
    }

    /** Whether a spell of his takes on [p]. */
    private fun lands(p: Player) = CombatStyle.MAGIC.swingHandler.isAccurateImpact(npc, p, CombatStyle.MAGIC)
    /** The ticks a spell takes to reach [p]. */
    private fun flight(p: Player) = 2 + ceil(npc.location.getDistance(p.location) * 0.3).toInt()

    private fun pick(p: Player): Spell {
        val beside = CombatStyle.MELEE.swingHandler.canSwing(npc, p) == InteractionType.STILL_INTERACT
        val holds = !hasTimerActive<Frozen>(p) && !hasTimerActive<FrozenImmunity>(p)
        val able = Spell.values().filter { it != Spell.ENTANGLE || holds }
        var n = RandomFunction.random(able.sumOf { it.weight })
        val spell = able.first { n -= it.weight; n < 0 }
        return if (spell == Spell.STAFF && !beside) Spell.EARTH else spell
    }

    /** Holds [p] if it takes, and then he is off. */
    fun entangle(p: Player, takes: Boolean = lands(p)) {
        animate(npc, Bosses.anim(12992), true)
        npc.graphics(Graphics(177, 96))
        playGlobalAudio(npc.location, Sounds.ENTANGLE_CAST_AND_FIRE_151)
        Projectile.create(npc, p, 178, 40, 36, 52, 75, 15, 11).send()
        val flight = flight(p)
        if (!takes) return after(flight) { if (p in party()) splash(p) }
        registerTimer(p, spawnTimer<Frozen>(HOLD, true, false))
        held[p] = getWorldTicks() + HOLD
        p.walkingQueue.reset()
        after(1) { if (p in party()) p.impactHandler.manualHit(npc, RandomFunction.random(most / 8 + 1), HitsplatType.NORMAL) }
        after(flight) { if (p in party()) { p.graphics(Graphics(179, 96)); playGlobalAudio(p.location, Sounds.ENTANGLE_HIT_153) } }
        npc.walkingQueue.reset()
        npc.locks.lockMovement(LANDS)
        npc.properties.combatPulse.setNextAttack(LANDS + 1) // a tick later than his other swings (the video, each time)
        after(2) {
            animate(npc, Bosses.anim(12991), true); npc.graphics(Bosses.gfx(1576))
            playGlobalAudio(npc.location, Sounds.TELEPORT_ALL_200)
        }
        after(LANDS) { teleport(p) }
    }

    /** Right beside [p] from afar, far off from beside. */
    fun teleport(p: Player) {
        val away = inMelee(p)
        val base = dungeon.map.roomBase(npc.room)
        val open = (1..14).flatMap { x -> (1..14).map { y -> base.transform(x, y, 0) } }
            .filter { l -> !Bosses.beset(l) && RegionManager.isTeleportPermitted(l) && party().none { it.location == l } }
        val (near, far) = open.sortedBy { it.getDistance(p.location) }.partition { AbandonedBosses.near(it, p.location, FAR - 1) }
        val to = (if (away) far.shuffled() + near.reversed() else near + far).firstOrNull { l -> Pathfinder.find(l, p.location).let { it.isSuccessful && !it.isMoveNear } } ?: return
        npc.properties.teleportLocation = to
        after(1) {
            npc.graphics(Bosses.gfx(1577))
            if (target() == null && p in party()) npc.attack(p)
        }
    }

    /** Every combat stat of [p] down, to 95% at the lowest, if it takes. */
    fun curse(p: Player, takes: Boolean = lands(p)) {
        val confuse = RandomFunction.random(2) == 0
        val first = if (confuse) 102 else 105
        animate(npc, Bosses.anim(12992), true)
        npc.graphics(Graphics(first, 96))
        playGlobalAudio(npc.location, if (confuse) Sounds.CONFUSE_CAST_AND_FIRE_119 else Sounds.WEAKEN_CAST_AND_FIRE_3011)
        Projectile.create(npc, p, first + 1, 40, 36, 52, 75, 15, 11).send()
        if (takes) {
            for (s in AbandonedBosses.COMBAT) p.skills.drainLevel(s, 0.05, 0.05)
            sendMessage(p, "You feel weakened.") // as he casts it, not as it lands (the video)
        }
        after(flight(p)) {
            if (p !in party()) return@after
            if (!takes) return@after splash(p)
            p.graphics(Graphics(first + 2, 96))
            playGlobalAudio(p.location, if (confuse) Sounds.CONFUSE_HIT_121 else Sounds.WEAKEN_HIT_3010)
        }
    }

    /** At everyone in the room; [first] is whom he fights, and whose prayer heals him if any does. */
    fun prayerSpell(first: Player, takes: (Player) -> Boolean = ::lands) {
        animate(npc, Bosses.anim(12988), true)
        npc.graphics(Bosses.gfx(2147))
        var healed = false
        for (p in party().sortedBy { it != first }) {
            val flight = flight(p) - 1
            p.graphics(Bosses.gfx(2147))
            Projectile.create(npc, p, Dg.spot(2368), 40, 36, 30, flight * 30, 5, 11).send()
            if (!takes(p)) { after(flight) { if (p in party()) splash(p) }; continue }
            after(flight) {
                if (p !in party()) return@after
                p.graphics(Bosses.gfx(2147))
                if (p.prayer.active.isNotEmpty()) {
                    p.skills.decrementPrayerPoints(minOf(p.skills.prayerPoints, share(npc.definition.combatLevel).toDouble()))
                    if (!healed) { healed = true; heal(npc, share(npc.skills.maximumLifepoints)); npc.graphics(Bosses.gfx(2369)) }
                    p.prayer.reset()
                }
                noPrayer[p] = getWorldTicks() + NO_PRAYER
                sendMessage(p, "Your prayers have been disabled.")
                p.impactHandler.manualHit(npc, RandomFunction.random(most / 2 + 1), HitsplatType.NORMAL)
            }
        }
    }

    private fun share(of: Int) = maxOf(1, of / 20)

    override fun tick(): Boolean {
        val now = getWorldTicks()
        val acts = due.filter { now >= it.first }
        due.removeAll(acts)
        acts.forEach { it.second() }
        for (m in listOf(held, noPrayer)) m.keys.removeIf { it.skills.lifepoints <= 0 } // the dead wake in the start room free of both
        for ((p, until) in noPrayer.entries.toList()) if (now >= until) noPrayer.remove(p) else if (p.prayer.active.isNotEmpty()) {
            sendMessage(p, "You have been injured and can't use ${if (p.prayer.active.any { it.isCurse }) "curses" else "prayers"}.")
            p.prayer.reset()
        }
        held.values.removeIf { now >= it }
        for (p in held.keys) if (p.walkingQueue.isMoving) {
            p.walkingQueue.reset()
            if (now >= toldAt) { toldAt = now + 5; sendMessage(p, "A magical force stops you from moving.") }
        }
        return false
    }

    override fun left(p: Player) {
        noPrayer.remove(p)
        if (held.remove(p) != null) removeTimer(p, "frozen")
    }

    companion object {
        /** 12 and 15 seconds (wiki, 2010 on). */
        const val HOLD = 20
        const val NO_PRAYER = 25
        /** From the entangle to where he teleports to (the video). */
        const val LANDS = 5
        private const val FAR = 7
        private const val ALL_IN = 3
        /**
         * His max hits by combat level, ten times ours: the wiki's (2010-11 to 2012-06) from 103 on, the first Lakhrahnaz's;
         * between and past them ours, on a straight line.
         */
        private val MOST = listOf(5 to 16, 103 to 140, 120 to 176, 164 to 258, 529 to 520)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt()
        }
    }
}

/**
 * The unholy cursebearer, by the wiki's page (its every revision of 2010 to 2013), Tip.It's and other guides of 2010, the
 * Smuggler's words and Jagex's own files. One attack every five ticks, four from level 139 on: his staff at one beside him, or a
 * red skull at one or at everyone in the room; each is stopped by its own protection prayer. He goes for whoever
 * uses magic or ranged, and turns to one in melee for an attack or two now and then.
 *
 * From the time he fights, an undead rot eats at everyone in his room: it takes from every combat stat, down to none (not from
 * life points or prayer; more, the stronger he is), and hurts through any prayer, 2 more each time up to a tenth of one's life
 * points. It ends when one leaves the room and starts afresh when one is back; whoever hits him once or twice and is gone
 * again feels none of it. Once it has worked a while, the unholy fonts by the far wall may be used (said in chat): they give
 * the stats back and the rot starts small again, and he is healed an eighth of his life points.
 *
 * Ours: the rot works every 13 ticks and the fonts from its sixth time (a fan server's numbers), the first time 13 ticks after
 * one is in the fight; it takes 1 to 3 points a stat at the lowest levels and to 7 at the highest (the fan server's 1 to 5 at
 * any); staff or spell as often beside him, and one or everyone as often; the spell at everyone hurts up to six tenths (the fan
 * server's); how long he stays on one; his most between the levels known.
 */
class Cursebearer(npc: DungeonMonster) : BossFight(npc) {
    /** His most, with staff or spell. */
    val most = most(npc.definition.combatLevel)
    /** The most the rot takes from a stat at a time. */
    val drain = 3 + npc.definition.combatLevel / 100

    /** The rot in one player: how many times it has worked since it began or a font last eased it, and when it does next. */
    class Rot(var next: Int) { var times = 0; var told = false }
    val rot = HashMap<Player, Rot>()
    private var turnAt = 0

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13169))) {
        /** From where he stands, if a spell reaches. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? = CombatStyle.RANGE.swingHandler.canSwing(entity, victim)
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val t = victim ?: return -1
            val beside = CombatStyle.MELEE.swingHandler.canSwing(npc, t) == InteractionType.STILL_INTERACT
            if (beside && RandomFunction.random(2) == 0) return super.swing(entity, victim, state)
            if (RandomFunction.random(2) == 0) volley(t) else bolt(t)
            npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
            npc.properties.combatPulse.setCombatFlags(t)
            return -1 // in a swing's place
        }
    }

    override fun tick(): Boolean {
        val now = getWorldTicks(); val party = party()
        rot.keys.retainAll(party.toSet())
        if (rot.isNotEmpty() || fighting()) party.forEach { rot.getOrPut(it) { Rot(now + EVERY) } }
        for ((p, r) in rot.entries.toList()) if (now >= r.next) { r.next = now + EVERY; rotOn(p) }
        if (now >= turnAt && target() != null && party.size > 1) turn(party, now)
        return false
    }

    /** Whom of [party] he fights next, and how long. */
    private fun turn(party: List<Player>, now: Int) {
        val (melee, far) = party.partition { it.properties.autocastSpell == null && it.getSwingHandler(false).type == CombatStyle.MELEE }
        val shift = far.isNotEmpty() && melee.isNotEmpty() && RandomFunction.random(SHIFT_IN) == 0
        val next = (if (shift) melee else far.ifEmpty { melee }).random()
        turnAt = now + if (shift) npc.properties.attackSpeed * RandomFunction.random(1, 3) - 1 else STAYS.random()
        if (next != target()) npc.properties.combatPulse.attack(next)
    }

    /** The rot works on [p] once. */
    fun rotOn(p: Player) {
        val r = rot.getOrPut(p) { Rot(getWorldTicks() + EVERY) }
        r.times++
        if (!r.told) { r.told = true; sendMessage(p, "An undead rot starts to work at your body.") }
        for (s in AbandonedBosses.COMBAT) p.skills.updateLevel(s, -(1..drain).random(), 0)
        p.graphics(Bosses.gfx(2440))
        p.impactHandler.manualHit(npc, minOf(2 * r.times, maxOf(1, p.skills.maximumLifepoints / 10)), HitsplatType.NORMAL)
        if (r.times == CLEANSED_FROM) sendMessage(p, "The undead rot can now be cleansed by the unholy font.")
    }

    /** The skull at [t]. */
    fun bolt(t: Entity) {
        animate(npc, Bosses.anim(13175))
        skull(t, 30, most)
    }

    /** A skull at everyone in the room, and at [t] if it is no player. */
    fun volley(t: Entity? = null) {
        animate(npc, Bosses.anim(13176)); npc.graphics(Bosses.gfx(2441))
        for (e in (party() + listOfNotNull(t)).distinct()) skull(e, 40, most * 6 / 10)
    }

    private fun skull(e: Entity, leaves: Int, max: Int) {
        val lands = leaves + 15 + 5 * Bosses.gap(npc, e.location)
        Projectile.create(npc, e, SKULL, 50, 30, leaves, lands).send()
        val hit = if (!e.hasProtectionPrayer(CombatStyle.MAGIC) && CombatStyle.MAGIC.swingHandler.isAccurateImpact(npc, e, CombatStyle.MAGIC)) CombatSwingHandler.rollHit(max) else 0
        runWorldTask(lands / 30) {
            if (npc.isActive && npc.skills.lifepoints > 0 && e.isActive && e.skills.lifepoints > 0 && (e !is Player || e in party())) e.impactHandler.handleImpact(npc, hit, CombatStyle.MAGIC)
        }
    }

    /** [p] uses an unholy font. */
    fun font(p: Player) {
        val r = rot[p]
        if (r == null || r.times < CLEANSED_FROM) { sendMessage(p, "You can't restore your stats yet."); return }
        for (s in AbandonedBosses.COMBAT) p.skills.setLevel(s, maxOf(p.skills.getLevel(s), p.skills.getStaticLevel(s)))
        r.times = 0
        if (npc.skills.lifepoints > 0) heal(npc, npc.skills.maximumLifepoints / 8)
        sendMessage(p, "You restore your combat stats, and the skeletal archmage is healed in the process.")
        sendMessage(p, "The font lessens the effect of the rot within your body.")
    }

    companion object {
        const val FONT = 49297
        /** Iban Blast's skull, 530's own. */
        private const val SKULL = 88
        const val EVERY = 13
        const val CLEANSED_FROM = 6
        private const val SHIFT_IN = 4
        private val STAYS = 20..40

        /**
         * His max hits the wiki has (2012-09, levels 115, 279, 366 and 401), by combat level, over ten; the others ours, from
         * Jagex's strength bonus of each level (its parameter 641) with a Strength level on a straight line between.
         */
        private val MOST = listOf(22 to 34, 33 to 47, 53 to 71, 71 to 95, 92 to 125, 115 to 163, 139 to 190, 169 to 224, 205 to 263,
            246 to 307, 279 to 346, 308 to 356, 336 to 364, 366 to 371)
        fun most(level: Int): Int = ((MOST.lastOrNull { it.first <= level } ?: MOST.first()).second / 10.0).roundToInt()
    }
}

/**
 * Shadow-forger Ihlakhizan, by the wiki's pages (every revision of 2010 to 2012), Tip.It's and other guides of 2010, a
 * live-game bot of February 2012 and Jagex's own files. He hangs over a pit by four tentacles round its pillars, never walks or turns, and
 * attacks every three ticks: his body swings round the rim at everyone beside him, stopped whole by Protect from Melee; an
 * orange beam gathers on his head and strikes one player, through any prayer and armour; green acid falls all over the
 * room, most often after a beam, and burns whoever is by a blob as it lands, each blob for itself, half under Protect from
 * Missiles. Now and then he glows (said in chat), rises and flashes: whoever he sees then has each combat stat halved from
 * what it is and loses about four fifths of their life points. Behind a pillar he sees nobody, but one who stays there
 * too long is clawed by a shadow out of the floor, never while he glows. He dies as his tentacles snap one by one.
 *
 * Ours: the share of each attack; ten blobs (a fan server's), each reaching the tiles round it (one revision of July 2010; were
 * it only its own, two at once, which many tell of, would hardly ever happen); the glow every 40 to 60 ticks ("about
 * once every thirty seconds", April to June 2010); the shadow after ten ticks, every ten ticks, for up to a tenth of
 * one's life points (the fan server's tenth); whom he turns to; his most between the levels known.
 */
class Ihlakhizan(npc: DungeonMonster) : BossFight(npc) {
    /** His most, by any plain attack. */
    val most = most(npc.definition.combatLevel)

    /** The tick he flashes, while he glows. */
    var flashAt = -1; private set
    private var glowAt = -1
    private var beamed = false
    private var turnAt = 0
    /** Whether a fight has begun, till the room is empty. */
    private var begun = false
    /** How long each hider has been behind a pillar. */
    private val hiding = HashMap<Player, Int>()

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13029))) {
        /** From his pit, whoever in the room he sees. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? =
            if (dungeon.map.roomAt(victim.location) == npc.room && !hidden(victim.location)) isAttackable(entity, victim) else InteractionType.NO_INTERACT

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val t = victim ?: return -1
            val now = getWorldTicks()
            if (glowAt < 0) glowAt = now + GLOWS.random()
            var rest = npc.properties.attackSpeed
            if (now >= glowAt) { glow(); glowAt = now + GLOWS.random(); rest = GLOW_TICKS }
            else {
                val beside = inMelee(t) || party().any { inMelee(it) }
                when {
                    beamed && RandomFunction.random(3) > 0 -> acid()
                    beside && RandomFunction.random(2) == 0 -> sweep(t)
                    RandomFunction.random(5) < 3 -> beam(t)
                    else -> acid()
                }
            }
            npc.properties.combatPulse.setNextAttack(rest)
            npc.properties.combatPulse.setCombatFlags(t)
            return -1 // in a swing's place
        }
    }

    override fun spawned() { npc.isWalks = false; npc.setNeverWalks(true) }

    /** The tiles of the room's four pillars. */
    val pillars: Set<Location> by lazy {
        val id = Dg.loc(PILLAR, dungeon.theme); val b = dungeon.map.roomBase(npc.room)
        (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.x + x, b.y + y, 0, id)?.takeIf { it.location == b.transform(x, y, 0) } } }
            .flatMap { s -> (0 until maxOf(1, s.definition.sizeX)).flatMap { dx -> (0 until maxOf(1, s.definition.sizeY)).map { dy -> s.location.transform(dx, dy, 0) } } }.toSet()
    }

    /** Whether a pillar stands between him and [l]: on the line from the middle of his body to the middle of the tile. */
    fun hidden(l: Location): Boolean = pillars.any { p ->
        // in half tiles from the pillar's south-west corner; the line crosses its square if it is inside on both axes at once
        val s = npc.size()
        val x0 = 2 * (npc.location.x - p.x) + s; val y0 = 2 * (npc.location.y - p.y) + s
        val dx = 2 * (l.x - p.x) + 1 - x0; val dy = 2 * (l.y - p.y) + 1 - y0
        var from = 0.0; var to = 1.0
        for ((a, d) in listOf(x0 to dx, y0 to dy)) {
            if (d == 0) { if (a <= 0 || a >= 2) return@any false; continue }
            val u = -a / d.toDouble(); val v = (2 - a) / d.toDouble()
            from = maxOf(from, minOf(u, v)); to = minOf(to, maxOf(u, v))
        }
        from < to
    }

    override fun tick(): Boolean {
        val now = getWorldTicks(); val party = party()
        if (party.isEmpty()) { begun = false; glowAt = -1; flashAt = -1; beamed = false; hiding.clear(); return false }
        if (target() != null || npc.inCombat()) begun = true
        if (flashAt in 0..now) flash()
        if (begun) { shadows(party); turn(party, now) }
        return false
    }

    /** To someone he sees, when he fights nobody or one behind a pillar; else to another now and then. */
    private fun turn(party: List<Player>, now: Int) {
        val seen = party.filter { !hidden(it.location) }
        if (seen.isEmpty() || (target() in seen && now < turnAt)) return
        val next = seen.filter { it != target() }.randomOrNull()
        turnAt = now + STAYS.random()
        if (next != null) npc.properties.combatPulse.attack(next)
    }

    /** The shadow at those who stay behind a pillar; none while he glows, and they start afresh after it. */
    private fun shadows(party: List<Player>) {
        hiding.keys.retainAll { it in party && hidden(it.location) }
        if (flashAt >= 0) { hiding.clear(); return }
        for (p in party) if (hidden(p.location)) {
            val n = (hiding[p] ?: 0) + 1
            hiding[p] = n
            if (n % SHADOW_EVERY == 0) shadow(p)
        }
    }

    /** [then] in [ticks], if he lives and [p] is still in the room. */
    private fun after(ticks: Int, p: Player, then: () -> Unit) = runWorldTask(ticks) { if (alive() && p in party()) then() }
    private fun alive() = npc.isActive && npc.skills.lifepoints > 0

    fun shadow(p: Player) {
        p.graphics(Bosses.gfx(2378))
        after(2, p) { p.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, p.skills.maximumLifepoints / 10)), HitsplatType.NORMAL) }
    }

    /** Round the rim, at everyone beside him, and at [t] if it is no player. */
    fun sweep(t: Entity? = null) {
        beamed = false
        animate(npc, Bosses.anim(13029))
        for (e in (party() + listOfNotNull(t)).distinct()) if (inMelee(e)) {
            val hit = if (!e.hasProtectionPrayer(CombatStyle.MELEE) && CombatStyle.MELEE.swingHandler.isAccurateImpact(npc, e, CombatStyle.MELEE)) CombatSwingHandler.rollHit(most) else 0
            runWorldTask(1) { if (alive() && e.isActive && e.skills.lifepoints > 0) e.impactHandler.handleImpact(npc, hit, CombatStyle.MELEE) }
        }
    }

    /** The beam at [t]: it gathers on his head for two ticks and a half. */
    fun beam(t: Entity) {
        beamed = true
        animate(npc, Bosses.anim(13025)); npc.graphics(Bosses.gfx(2375))
        val lands = 90 + 5 * Bosses.gap(npc, t.location).coerceIn(0, 5)
        Projectile.create(npc, t, Dg.spot(2376), 120, 30, 75, lands).send()
        runWorldTask(lands / 30) {
            if (!alive() || !t.isActive || t.skills.lifepoints <= 0 || (t is Player && t !in party())) return@runWorldTask
            t.graphics(Bosses.gfx(2377))
            t.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
        }
    }

    /** Acid out of the top of his head on ten tiles of the room. */
    fun acid() {
        beamed = false
        animate(npc, Bosses.anim(13019)); npc.graphics(Bosses.gfx(2370))
        val b = dungeon.map.roomBase(npc.room)
        val tiles = (2..13).flatMap { x -> (2..13).map { y -> b.transform(x, y, 0) } }.filter { Bosses.gap(npc, it) > 0 && it !in pillars }.shuffled().take(BLOBS)
        for (l in tiles) Projectile.create(npc.centerLocation, l, Dg.spot(2371), 120, 0, 30, 62, 16, 0).send()
        runWorldTask(2) { if (alive()) land(tiles) }
    }

    /** The blobs land on [tiles]. */
    fun land(tiles: List<Location>) {
        for (l in tiles) sendGraphics(Bosses.gfx(2374), l)
        for (p in party()) for (l in tiles) if (AbandonedBosses.near(p.location, l, 1) && p.skills.lifepoints > 0) {
            val hit = CombatSwingHandler.rollHit(most)
            p.impactHandler.handleImpact(npc, if (p.hasProtectionPrayer(CombatStyle.RANGE)) hit / 2 else hit, CombatStyle.RANGE)
        }
    }

    fun glow() {
        beamed = false
        npc.animate(Animation(Dg.seq(13030), Animator.Priority.HIGH)); npc.graphics(Bosses.gfx(2600)) // no hit on him hides it
        party().forEach { sendMessage(it, "The shadow forger starts to glow.") }
        flashAt = getWorldTicks() + FLASH_AFTER
    }

    /** Whoever he sees now is caught: their stats at once, the hurt a tick later, so that one who teleports in time keeps only the first. */
    private fun flash() {
        flashAt = -1
        for (p in party()) if (!hidden(p.location)) {
            for (s in AbandonedBosses.COMBAT) p.skills.updateLevel(s, -(p.skills.getLevel(s) / 2), 0)
            after(1, p) { p.impactHandler.manualHit(npc, p.skills.maximumLifepoints * FLASH_HURTS.random() / 100, HitsplatType.NORMAL) }
        }
    }

    companion object {
        const val PILLAR = 51110
        const val BLOBS = 10
        /** From the glow to the flash: his animation and the glow's both burst 4.4 ticks in. */
        const val FLASH_AFTER = 4
        /** How long the glow's animation lasts: he does nothing else meanwhile. */
        const val GLOW_TICKS = 6
        val GLOWS = 40..60
        const val SHADOW_EVERY = 10
        /** Of one's life points in a hundred: "about 80%", "normally 750+", 850 at the most (the wiki, June to December 2010, of 990). */
        val FLASH_HURTS = 75..85
        private val STAYS = 20..40

        /**
         * His max hits the wiki has (2010-11 to 2012-11, levels 117, 146, 467 and 520), by combat level, over ten; the others ours, from Jagex's
         * strength bonus of each level (its parameter 641) with a Strength level on a straight line between.
         */
        private val MOST = listOf(87 to 113, 103 to 134, 117 to 161, 146 to 202, 178 to 231, 204 to 273, 238 to 305, 268 to 354,
            300 to 391, 353 to 434, 407 to 483, 467 to 528, 520 to 530, 566 to 533)
        fun most(level: Int): Int = ((MOST.lastOrNull { it.first <= level } ?: MOST.first()).second / 10.0).roundToInt()
    }
}

/**
 * Bal'lak the Pummeller, by every revision of the wiki's pages of 2010 to 2012, Tip.It's, Global RuneScape's and other guides
 * of those years, the Smuggler's words, a journal of Jagex's and Jagex's own files. A bar at the top of the screen, "Demon's
 * Defence", fills for as long as anyone is in his room and takes its share off all damage done to him, till none is left; once
 * everybody is out it empties, four times as fast (half a minute from full: the wiki of 2010-07, Tip.It, a live-game bot's
 * wait). As he is attacked he roars and brings both hammers down, and the floor splits into three pools of fumes, anywhere in
 * the room: they burn and drain whoever stands on or beside one, the worse the longer they stay, and wear his bar down by up to
 * 30 each while he is on or beside it himself. They bubble every other tick for 20 ticks (601's spot 2587 and its sounds), and
 * his bar does not fill meanwhile (Global RuneScape, 2010-09).
 *
 * He attacks every two ticks, "as darts on rapid" (Jagex's npc parameter 14; the wiki, 2010-06 on), and walks after whoever he
 * fights: his hammers, often twice over, which Protect from Melee stops; a skull like Iban Blast's at everyone, which Protect
 * from Magic only softens; and both hammers clapped together, two blows on everyone beside him that no prayer stops, and
 * whoever they hurt can use no protection prayer for 8 ticks. He keeps to one player till they die or leave; one who fights him
 * defensively draws him off. Whoever stays under him is hammered.
 *
 * Ours: the bar's rise of one every two ticks (the fan server's; "every second it will gradually go up", 2010-04); the roar at
 * one swing in five with no pools out, the clap at one in five beside him, half the rest skulls (the fan server's); a second
 * blow every other time; the skull's most, 60% of his own (the fan server's), and half of it through prayer (Tip.It: "partly");
 * a pool's 3 to 11 a time ("30's, to 110 or something" of the old points, 2011-03) and one point each of Defence and Prayer; the
 * 8 ticks (the wiki's page on it, of after 2012, and the fan server's older code); three ticks of grace under him; his most
 * between and past the levels known; which of his animations is which attack's (told by eye and by their sounds).
 */
class Ballak(npc: DungeonMonster) : BossFight(npc) {
    /** His most with a hammer. */
    val most = most(npc.definition.combatLevel)
    /** His defence, 0 to 100: the share of all damage he does not feel. */
    var bar = 0
    /** Each pool's middle and the tick it opened. */
    val pools = HashMap<Location, Int>()
    /** Players who may use no protection prayer, and until which tick. */
    val injured = HashMap<Player, Int>()
    /** Who sees his bar. */
    val watching = HashSet<Player>()
    /** How often in a row the fumes have burnt each. */
    private val burnt = HashMap<Player, Int>()
    /** How long each has been under him. */
    private val beneath = HashMap<Player, Int>()
    /** The one he keeps to. */
    var grudge: Player? = null; private set
    private var opensAt = -1
    private var hammerAt = 0
    private var otherHammer = false
    private var lastTick = getWorldTicks()

    override val handler = object : MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(HAMMERS[0]))) {
        /** He closes in between his attacks, and casts from where he has got to if one is due. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            val melee = CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            if (melee == InteractionType.STILL_INTERACT || victim !is Player || npc.properties.combatPulse.getNextAttack() > getWorldTicks()) return melee
            return CombatStyle.MAGIC.swingHandler.canSwing(entity, victim)
        }

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val t = player(victim) ?: return -1
            keepPrayersOff()
            if (hammerBeneath()) { npc.properties.combatPulse.setCombatFlags(t); return -1 } // in the swing's place, here: by his own tick he has always swung
            val beside = CombatStyle.MELEE.swingHandler.canSwing(npc, t) == InteractionType.STILL_INTERACT
            when {
                pools.isEmpty() && opensAt < 0 && npc.inCombat() && RandomFunction.random(ROAR_IN) == 0 -> roar() // only as he is attacked
                beside && RandomFunction.random(CLAP_IN) == 0 -> clap()
                beside && RandomFunction.random(2) == 0 -> hammer(t)
                else -> skulls()
            }
            npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
            npc.properties.combatPulse.setCombatFlags(t)
            return -1 // in a swing's place
        }
    }

    override fun takes(hit: Int, state: BattleState?): Int = hit * (100 - bar) / 100

    override fun tick(): Boolean {
        val now = getWorldTicks(); val party = party()
        show(party)
        val worn = pools.keys.any { wearing(it) }
        fumes(now, party)
        if (party.isEmpty()) moveBar(-FALL * (now - lastTick).coerceIn(1, 100)) // he may not tick with nobody near
        else if (now % 2 == 0 && !worn) moveBar(1)
        lastTick = now
        keepPrayersOff()
        choose(party)
        val under = OccultBosses.under(this)
        beneath.keys.retainAll(under.toSet())
        under.forEach { beneath.merge(it, 1, Int::plus) }
        if (npc.properties.combatPulse.getNextAttack() <= now) hammerBeneath() // a turn gone by without a swing
        return false
    }

    private fun moveBar(by: Int) {
        val v = (bar + by).coerceIn(0, 100)
        if (v == bar) return
        bar = v
        watching.forEach { ArmourBar.set(it, bar, 100) }
    }

    /** The bar for each of [who], and for nobody else. */
    private fun show(who: List<Player>) {
        watching.filter { it !in who }.forEach { watching.remove(it); ArmourBar.hide(it) }
        for (p in who) if (watching.add(p)) ArmourBar.show(p, "Demon's Defence", bar, 100)
    }

    /** Whether the pool at [c] wears his bar down: he stands on or beside it. */
    private fun wearing(c: Location) = Bosses.gap(npc, c) <= 1

    private fun fumes(now: Int, party: List<Player>) {
        if (opensAt in 0..now) { opensAt = -1; open(3) }
        val beating = pools.filter { (_, since) -> now > since && (now - since) % 2 == 0 }.keys
        for (c in beating) if (wearing(c)) {
            if (bar > 0 && dungeon.players.size == 1) DaemonheimTasks.complete(dungeon.players[0], DaemonheimTasks.Task.HOOF_ROT)
            moveBar(-WEAR)
        }
        for (p in party) {
            val by = beating.count { AbandonedBosses.near(p.location, it, 1) }
            repeat(by) {
                p.impactHandler.manualHit(npc, 3 + RandomFunction.random(minOf(9, 3 + 2 * burnt.getOrDefault(p, 0))), HitsplatType.NORMAL)
                p.skills.updateLevel(Skills.DEFENCE, -1, 0)
                p.skills.decrementPrayerPoints(1.0)
            }
            if (by > 0) burnt.merge(p, 1, Int::plus) else if (pools.keys.none { AbandonedBosses.near(p.location, it, 1) }) burnt.remove(p)
        }
        pools.entries.removeIf { now - it.value >= POOL_TICKS }
    }

    /** [n] pools on open tiles anywhere in the room. */
    private fun open(n: Int) {
        val b = dungeon.map.roomBase(npc.room)
        val free = (2..13).flatMap { x -> (2..13).map { y -> b.transform(x, y, 0) } }.filter { !Bosses.beset(it) }
        free.shuffled().take(n).forEach { pool(it) }
    }

    fun pool(l: Location) {
        pools[l] = getWorldTicks()
        sendGraphics(Bosses.gfx(2587), l)
    }

    /** He keeps to his [grudge], but for one who fights him defensively. */
    private fun choose(party: List<Player>) {
        val t = target() ?: return
        if (grudge !in party) grudge = t.takeIf { it in party }
        val want = party.filter { defending(it) }.let { d -> d.firstOrNull { it == t } ?: d.firstOrNull() } ?: grudge ?: return
        if (want != t) npc.properties.combatPulse.attack(want)
    }

    private fun defending(p: Player) = p.properties.combatPulse.getVictim() === npc && p.properties.attackStyle?.style in DEFENSIVE

    /** Whoever stays under him takes both hammers, through prayer, in an attack's place; false with nobody there, or too soon. */
    private fun hammerBeneath(): Boolean {
        val now = getWorldTicks()
        val hurt = OccultBosses.under(this).filter { beneath.getOrDefault(it, 0) > GRACE }
        if (hurt.isEmpty() || now < hammerAt) return false
        hammerAt = now + 2 * npc.properties.attackSpeed
        npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
        animate(npc, Bosses.anim(SLAM))
        for (p in hurt) repeat(2) { p.impactHandler.manualHit(npc, RandomFunction.random((most + 1) / 2, most + 1), HitsplatType.NORMAL) }
        return true
    }

    /** What [style] takes from [p] now, up to [of], by the usual rolls. */
    private fun roll(p: Player, style: CombatStyle, of: Int): Int =
        if (style.swingHandler.isAccurateImpact(npc, p, style)) CombatSwingHandler.rollHit(of) else 0

    /** [then] in [ticks], if he and [p] are still at it. */
    private fun after(ticks: Int, p: Player, then: () -> Unit) = runWorldTask(ticks) {
        if (npc.isActive && npc.skills.lifepoints > 0 && p in party()) then()
    }

    /** He roars and splits the floor. */
    fun roar() {
        animate(npc, Bosses.anim(SLAM))
        sendChat(npc, "Rrrraargh!")
        opensAt = getWorldTicks() + 1
    }

    /** A hammer at [p], and every other time the second right after it. */
    fun hammer(p: Player) {
        otherHammer = !otherHammer
        animate(npc, Bosses.anim(HAMMERS[if (otherHammer) 0 else 1]))
        for (blow in 0..RandomFunction.random(2)) {
            val hit = if (p.hasProtectionPrayer(CombatStyle.MELEE)) 0 else roll(p, CombatStyle.MELEE, most)
            after(1 + blow, p) { p.impactHandler.handleImpact(npc, hit, CombatStyle.MELEE) }
        }
    }

    /** A skull at each of the party. */
    fun skulls() {
        animate(npc, Bosses.anim(13611)); npc.graphics(Bosses.gfx(2589))
        for (p in party()) {
            val flight = 60 + 5 * Bosses.gap(npc, p.location)
            Projectile.create(npc, p, SKULL, 50, 30, 45, flight).send()
            val hit = roll(p, CombatStyle.MAGIC, (most * 6 + 5) / 10).let { if (p.hasProtectionPrayer(CombatStyle.MAGIC)) (it + 1) / 2 else it }
            after(flight / 30, p) { p.impactHandler.handleImpact(npc, hit, CombatStyle.MAGIC) }
        }
    }

    /** Both hammers clapped together: two blows on everyone beside him, and no protection prayer for whoever they hurt. */
    fun clap() {
        animate(npc, Bosses.anim(13606))
        for (p in party()) if (inMelee(p)) {
            val hits = listOf(CombatSwingHandler.rollHit(most), CombatSwingHandler.rollHit(most))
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
            val lit = PROTECTION.map { AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }
            lit.forEach { p.prayer.toggle(it) }
            if (lit.isNotEmpty() && until - now < INJURED_TICKS) sendMessage(p, INJURED)
        }
    }

    override fun left(p: Player) {
        if (watching.remove(p)) ArmourBar.hide(p)
        injured.remove(p); burnt.remove(p); beneath.remove(p)
        if (grudge == p) grudge = null
    }

    override fun dying() { opensAt = -1; pools.clear(); injured.clear(); show(emptyList()) }

    companion object {
        const val POOL_TICKS = 20
        /** What a pool takes from his bar at each of its ten beats. */
        const val WEAR = 3
        const val INJURED_TICKS = 8
        const val INJURED = "You have been injured and can't use protection prayers!"
        /** What his bar loses a tick with nobody in the room. */
        const val FALL = 2
        private const val ROAR_IN = 5
        private const val CLAP_IN = 5
        private const val GRACE = 3
        /** One hammer brought down, and one swung across. */
        private val HAMMERS = listOf(13600, 13605)
        /** Both raised and brought down on the floor. */
        private const val SLAM = 13603
        /** Iban Blast's skull; 634 gives him a spot of his own with the same model (2872). */
        private const val SKULL = 88
        val PROTECTION = listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_SUMMONING)
        private val DEFENSIVE = setOf(WeaponInterface.STYLE_DEFENSIVE, WeaponInterface.STYLE_LONG_RANGE, WeaponInterface.STYLE_DEFENSIVE_CAST)

        /**
         * His max hits by combat level, ten times ours: the wiki's (2011-06) at 127, 150, 388 and 433, and at the others ours,
         * from each level's strength in Jagex's files (npc parameter 641) and those four.
         */
        private val MOST = listOf(91 to 130, 108 to 146, 127 to 166, 150 to 188, 174 to 203, 196 to 215, 228 to 226, 262 to 236,
            301 to 247, 343 to 257, 388 to 272, 433 to 280, 487 to 287, 543 to 297)
        fun most(level: Int): Int = ((MOST.lastOrNull { it.first <= level } ?: MOST.first()).second / 10.0).roundToInt()
    }
}

/**
 * The skeletal horde, as the game had it from 2010 to 2012 (every revision of the wiki's pages on it and on the divine
 * skinweaver, their pictures, Tip.It's and RSBandB's guides, 601's files, two live-game bots; the package's README has
 * each source). Skeletons of the three styles, five at most, come out of the room's tunnels, with half their life points
 * and a weaker defence, and drop nothing; the shadow silk hood does not hide from them, and they hit as hard as the wiki
 * of June 2012 has them ([maxHit]). Every third one dead she calls for a tunnel to be blocked: a
 * call is good for one tunnel, and those killed while it stands count for nothing. A tunnel blocked before that shocks for
 * a quarter of one's life points, through any prayer. On her platform she heals one player at a time, more the longer they
 * have stood there, but nobody on her own tile. Every tunnel blocked and every skeleton dead, she is told, and the ladder
 * out stands. Those the party left behind wait for it.
 * Ours: a skeleton every ten ticks (one fan server's, whose five at most is the guides' too; another has 20 and 20); the heal
 * every four ticks in four steps to 35% of one's life points (the fan server's shares, which it gives by distance; the
 * two heals the wiki tells of, 171 and 276, fit them); their level, nine tenths to one and a half times the floor's; half their
 * Defence; how far off they notice someone.
 */
class SkeletalHorde(npc: DungeonMonster) : BossFight(npc) {
    val skeletons = ArrayList<DungeonMonster>()
    /** Dead since the last tunnel was blocked, while she has not called. */
    var killed = 0; private set
    var callForBlock = false; private set
    var blocked = 0; private set
    private var spawnAt = 0
    private var healAt = 0
    /** When she says it: a tunnel can be blocked as soon as the third is dead, a moment before her words (2012). */
    private var callAt = -1
    /** Who stands on her platform, and since which tick. */
    private val standing = HashMap<Player, Int>()

    override fun spawned() {
        npc.isAggressive = false; npc.isWalks = false; npc.isNeverWalks = true
        // no combat level and so no life points: a monster ticks only while alive
        if (npc.skills.lifepoints <= 0) { npc.skills.setStaticLevel(Skills.HITPOINTS, 10); npc.skills.lifepoints = 10 }
    }

    /** The room's tunnels still open. */
    fun tunnels(): List<Scenery> {
        val ids = (TUNNELS).map { Dg.loc(it, dungeon.theme) }; val b = dungeon.map.roomBase(npc.room)
        return (0 until 16).flatMap { x -> (0 until 16).flatMap { y -> ids.mapNotNull { RegionManager.getObject(b.x + x, b.y + y, 0, it) } } }.distinct()
    }

    val done: Boolean get() = blocked >= TUNNEL_COUNT && skeletons.none { it.isActive }

    /** Over her head, and in the party's chat box (Jagex's update of 2011-03-15). */
    private fun say(line: String) {
        npc.sendChat(line)
        party().forEach { sendMessage(it, "Divine skinweaver: <col=647828>$line") }
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        // one counts once it has fallen and gone (until 2018 the fight waited for that)
        val gone = skeletons.count { !it.isActive }
        skeletons.removeAll { !it.isActive }
        repeat(gone) {
            if (blocked < TUNNEL_COUNT && !callForBlock && ++killed == KILLS) { killed = 0; callForBlock = true; callAt = now + 2 }
        }
        if (now == callAt) say(CALLS.random())
        val party = party()
        standing.keys.removeAll { it !in party || !onPlatform(it) }
        if (party.isEmpty()) return true
        party.filter { onPlatform(it) }.forEach { standing.putIfAbsent(it, now) }
        if (blocked < TUNNEL_COUNT && skeletons.size < MOST && now >= spawnAt) { spawnAt = now + SPAWN_TICKS; spawnSkeleton() }
        if (now >= healAt) healNearest(now)
        return true
    }

    /** Her platform is 601's raised floor, seven tiles by five about her: the tiles within three of her. */
    private fun onPlatform(p: Player) = Bosses.gap(npc, p.location) <= 3

    /** A skeleton out of one of the open tunnels, on the free tile nearest it; null if none could come. */
    fun spawnSkeleton(): DungeonMonster? {
        val t = tunnels().randomOrNull() ?: return null
        val at = (-2..2).flatMap { dx -> (-2..2).map { dy -> t.location.transform(dx, dy, 0) } }
            .filter { dungeon.map.roomAt(it) == npc.room && RegionManager.getClippingFlag(it) == 0 }
            .minByOrNull { it.getDistance(t.location) } ?: return null
        val level = dungeon.monsterLevel * (90..150).random() / 100
        val steps = STYLES.random().groupBy { core.cache.def.impl.NPCDefinition.forId(Dg.npc(it)).combatLevel }
        val first = steps[steps.keys.filter { it <= level }.maxOrNull() ?: steps.keys.minOrNull()!!]!!.random()
        val s = DungeonMonster(Dg.npc(first), at, dungeon, npc.room)
        s.summoned = true // it drops nothing, and there is no end to them
        s.seesHidden = true
        s.init()
        s.aggressiveHandler.radius = NOTICE
        s.properties.attackSpeed = ticks(first)
        strengthen(s, first)
        if (first in MAGIC) { s.properties.autocastSpell = Flame(s); s.properties.spell = null }
        s.skills.setStaticLevel(Skills.DEFENCE, maxOf(1, s.skills.getStaticLevel(Skills.DEFENCE) / 2))
        s.skills.setLevel(Skills.DEFENCE, s.skills.getStaticLevel(Skills.DEFENCE))
        s.skills.lifepoints = maxOf(1, s.skills.maximumLifepoints / 2)
        skeletons += s
        return s
    }

    /** Strength bonuses that give [s], 601's skeleton [first], its highest hit: see [maxHit]. */
    private fun strengthen(s: DungeonMonster, first: Int) {
        val hit = maxHit(first, s.definition.combatLevel)
        val bonuses = s.properties.bonuses.copyOf() // the config's own array, shared by every npc of the id
        when (first) {
            in MAGIC -> { // MagicSwingHandler: 1 + (14 + level + bonus / 8 + level * bonus * 0.016865) / 10
                val level = s.skills.getStaticLevel(Skills.MAGIC)
                // the swing rolls below the highest hit, not up to it as a blade's and a shot's do
                bonuses[13] = maxOf(bonuses[13], ceil((hit * 10 - 14 - level) / (0.125 + level * 0.016865)).toInt())
            }
            else -> { // Melee- and RangeSwingHandler: 0.5 + (level + 9) * (bonus + 64) / 640
                val slot = if (first in RANGED) 14 else 11
                val level = s.skills.getStaticLevel(if (first in RANGED) Skills.RANGE else Skills.STRENGTH)
                bonuses[slot] = maxOf(bonuses[slot], ceil((hit - 0.5) * 640 / (level + 9)).toInt() - 64)
            }
        }
        s.properties.bonuses = bonuses
    }

    private fun healNearest(now: Int) {
        val p = standing.keys.filter { it.skills.lifepoints < it.skills.maximumLifepoints && it.location != npc.location }
            .minByOrNull { it.location.getDistance(npc.location) } ?: return
        face(npc, p.location)
        animate(npc, Bosses.anim(13678)); npc.graphics(Bosses.gfx(2445))
        // the wiki's moving pictures of 2010 and 2014: the life points at once, the swirl about the player as hers ends
        p.graphics(Graphics(Bosses.gfx(2443).id, 0, 60))
        val step = minOf(HEAL_STEPS, 1 + (now - standing.getValue(p)) / HEAL_TICKS)
        heal(p, maxOf(1, p.skills.maximumLifepoints * step * HEAL_MOST / (100 * HEAL_STEPS)))
        healAt = now + HEAL_TICKS
    }

    /** [p] blocks the tunnel [s]: only when she calls for it. */
    fun block(p: Player, s: Scenery) {
        if (blocked >= TUNNEL_COUNT) return
        animate(p, core.game.world.update.flag.context.Animation(833))
        if (!callForBlock) {
            sendMessage(p, "The portal is fully powered and shocks you with a large burst of energy.")
            p.impactHandler.manualHit(p, maxOf(1, p.skills.maximumLifepoints / 4), HitsplatType.NORMAL)
            return
        }
        callForBlock = false
        callAt = -1
        blocked++
        val open = TUNNELS.first { Dg.loc(it, dungeon.theme) == s.id }
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, open + TO_BLOCKED)))
    }

    /** [p] talks to her: her call again, or a shout, while they fight; the ladder once the horde is beaten. */
    fun talk(p: Player) {
        if (dungeon.cleared) { sendNPCDialogue(p, npc.id, "Move on with my thanks, brah."); return }
        if (!done) { say(if (callForBlock) CALLS.random() else "Chat later and kill the skeletons now, brah."); return }
        say("I see little danger in this room so move on to the next with my thanks.")
        dungeon.bossKilled()
        for ((id, n) in DungeonDrops.boss(npc.name, npc.definition.combatLevel.takeIf { it > 0 } ?: dungeon.monsterLevel))
            DungeonDrops.place(id, n, npc.location)
    }

    override fun died() { skeletons.filter { it.isActive }.forEach { poofClear(it) } }

    companion object {
        const val SKINWEAVER = 10058
        val TUNNELS = listOf(49286, 49287, 49288)
        /** Each tunnel's own wall, whole again, is three ids on (601: they share their model's points pair by pair). */
        const val TO_BLOCKED = 3
        const val TUNNEL_COUNT = 5
        const val KILLS = 3
        const val MOST = 5
        const val SPAWN_TICKS = 10
        const val HEAL_TICKS = 4
        const val HEAL_STEPS = 4
        const val HEAL_MOST = 35
        /** The wiki's shot of 2013 has a mage cast at the platform from the tunnel's mouth, eleven tiles off. */
        const val NOTICE = 11
        private val MELEE = 10629..10669
        private val RANGED = 10670..10681
        private val MAGIC = 10682..10693
        val STYLES = listOf(MELEE, RANGED, MAGIC)
        /** The warriors with the quicker weapons. */
        private val QUICK = setOf(10629, 10630, 10631, 10633, 10637, 10640, 10642, 10643, 10645, 10646, 10654, 10659, 10663, 10667)
        /** Ticks between the swings of 601's skeleton [first] (Jagex's own, npc parameter 14 of 2012). */
        fun ticks(first: Int) = when (first) { in RANGED -> 3; in MAGIC -> 5; in QUICK -> 4; else -> 5 }
        /**
         * The highest hit of 601's skeleton [first] at combat [level]. The wiki gives each style's lowest and highest (June 2012,
         * constitution's, ten times ours): melee 27 to 409, ranged 28 to 234, magic 40 to 309. The straight line between them is
         * ours; it agrees with the page of March 2011, on which those of level 120 and up hit over 200.
         */
        fun maxHit(first: Int, level: Int): Int {
            val (levels, hits) = when (first) {
                in RANGED -> (13 to 136) to (2.8 to 23.4)
                in MAGIC -> (11 to 135) to (4.0 to 30.9)
                else -> (15 to 178) to (2.7 to 40.9)
            }
            val share = (level - levels.first).toDouble() / (levels.second - levels.first)
            return (hits.first + (hits.second - hits.first) * share.coerceIn(0.0, 1.0)).toInt()
        }
        // the first two as the wiki's shots of 2018 and 2013 show them; the others the fan server's
        val CALLS = listOf("Ride the wind and smite the tunnel, brah!", "The tunnel will soon collapse. Bring it down!",
            "We have little time, tear down the tunnel.", "Churra! Bring down the tunnel while you can.")
    }
}

/**
 * A skeletal mage's spell: the purple flame with its tails that the wiki's shot of 2013 has two of them cast, which is the
 * shot npc_configs names for them (601's own 1651, over 1650 about the caster) and the spell id beside it, Water Strike,
 * hid. Its sounds are Water Strike's still: nothing tells the real ones.
 */
private class Flame(npc: DungeonMonster) : CombatSpell(
    SpellType.BOLT, SpellBookManager.SpellBook.MODERN, 0, 0.0, Sounds.WATERSTRIKE_CAST_AND_FIRE_211, Sounds.WATERSTRIKE_CAST_AND_FIRE_211 + 1,
    npc.properties.magicAnimation, Graphics(1650), Projectile.create(null as Entity?, null, 1651, 40, 36, 52, 75, 15, 11), null,
) {
    // a monster's hit comes from its level and strength bonus (MagicSwingHandler), whatever the spell
    override fun getMaximumImpact(entity: Entity, victim: Entity, state: BattleState): Int = 2
    override fun newInstance(arg: SpellType?): Plugin<SpellType> = this
}

/** The Abandoned boss rooms' own locs, and the skinweaver. */
class AbandonedBossListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        fun <T : BossFight> fight(p: Player, kind: Class<T>): T? = Dungeon.of(p)?.bossMonster?.fight?.takeIf { kind.isInstance(it) }?.let { kind.cast(it) }
        on(Dg.locs(SkeletalHorde.TUNNELS), IntType.SCENERY, "block") { p, node -> fight(p, SkeletalHorde::class.java)?.block(p, node as Scenery); true }
        on(Dg.npc(SkeletalHorde.SKINWEAVER), IntType.NPC, "talk-to") { p, _ -> fight(p, SkeletalHorde::class.java)?.talk(p); true }
        on(Dg.locs(BulwarkBeast.ROCK), IntType.SCENERY, "take-pickaxe") { p, node ->
            if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return@on true }
            addItem(p, Dg.obj(GatherTool.PICKAXE.first601))
            SceneryBuilder.replace(node as Scenery, node.transform(Dg.like(node.id, BulwarkBeast.ROCK_EMPTY)))
            sendMessage(p, "You take a pickaxe from the rock.")
            true
        }
        on(Dg.locs(Cursebearer.FONT), IntType.SCENERY, "recharge-stats") { p, _ -> fight(p, Cursebearer::class.java)?.font(p); true }
    }
}
