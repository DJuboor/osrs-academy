package content.minigame.dungeoneering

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
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.SpellType
import core.game.node.entity.impl.Animator
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.Sounds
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
 * jump a tick; which of its animations is the trample's; that it turns to another of a party every 30 to 60 ticks; its
 * most between and past the levels known.
 */
class BulwarkBeast(npc: DungeonMonster) : BossFight(npc) {
    /** Its most, by any attack. */
    val most = most(npc.definition.combatLevel)
    /** What is left of its plates, in tenths of our hit points. */
    var armour = ARMOUR; private set

    private var turnAt = 0
    private var trampleAt = 0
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
        trample(now)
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

    /** Whoever ran under it is trampled, once a swing; [steppedOver] are not. */
    private fun trample(now: Int) {
        val under = OccultBosses.under(this)
        steppedOver.retainAll(under)
        if (was != null && was != npc.location) steppedOver += under
        was = npc.location
        val hurt = under.filter { it !in steppedOver }
        if (hurt.isEmpty() || now < trampleAt) return
        trampleAt = now + npc.properties.attackSpeed
        npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
        animate(npc, Bosses.anim(13003))
        for (p in hurt) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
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
 * The hobgoblin geomancer (wiki): a spear in melee, earth spells at one or all, a snare that holds for 12 seconds, a
 * curse that weakens every combat stat (5% at most), and a spell that stops prayer for 15 seconds, draining what prayer
 * there is and healing him by it; he teleports about the room as his life points fall. Ours (the fan server's): one of
 * the spells every 6 to 10 ticks he fights; the teleports at three quarters, a half and a quarter of his life points.
 */
class Geomancer(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(12989)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(12990), null, null, Bosses.shot(2368)),
    )
    private var stage = 3
    /** Players who may not pray, and until which tick. */
    val noPrayer = HashMap<Player, Int>()

    override fun tick(): Boolean {
        val now = getWorldTicks()
        for ((p, until) in noPrayer.entries.toList()) if (now >= until) noPrayer.remove(p) else if (p.prayer.active.isNotEmpty()) p.prayer.reset()
        if (stage > 0 && npc.skills.lifepoints * 4 < npc.skills.maximumLifepoints * stage) { stage--; teleport(); return true }
        if (!specialDue(6..10)) return false
        val t = target() ?: return false
        when (RandomFunction.random(4)) {
            0 -> earth()
            1 -> snare(t)
            2 -> weaken(t)
            else -> prayerSpell()
        }
        return false
    }

    /** To a free tile of the room away from the party. */
    fun teleport() {
        animate(npc, Bosses.anim(12991))
        val base = dungeon.map.roomBase(npc.room)
        val tiles = (2..13).flatMap { x -> (2..13).map { y -> base.transform(x, y, 0) } }.filter { !RegionManager.isClipped(it) }
        val far = tiles.filter { l -> party().none { AbandonedBosses.near(it.location, l, 3) } }.ifEmpty { tiles }
        stopFighting()
        npc.properties.teleportLocation = far.random()
    }

    fun earth() {
        animate(npc, Bosses.anim(12990))
        for (p in party()) {
            Projectile.create(npc, p, Dg.spot(2368), 50, 18, 50, 100).send()
            AbandonedBosses.strike(this, p, CombatStyle.MAGIC, max(CombatStyle.MAGIC, p) * 7 / 10)
        }
    }

    fun snare(p: Player) {
        animate(npc, Bosses.anim(12992))
        sendMessage(p, "You have been snared!")
        registerTimer(p, spawnTimer<Frozen>(20, true))
    }

    fun weaken(p: Player) {
        animate(npc, Bosses.anim(12992))
        for (s in AbandonedBosses.COMBAT) p.skills.drainLevel(s, 0.05, 0.05)
        sendMessage(p, "Your stats have been significantly lowered.")
    }

    fun prayerSpell() {
        animate(npc, Bosses.anim(12988))
        for (p in party()) {
            val points = p.skills.prayerPoints.toInt()
            if (points > 0) { heal(npc, points); p.skills.decrementPrayerPoints(points.toDouble()) }
            p.prayer.reset()
            noPrayer[p] = getWorldTicks() + 25
            sendMessage(p, "Your prayers have been disabled.")
            AbandonedBosses.strike(this, p, null, max(CombatStyle.MAGIC, p) / 2)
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
        if (party.isEmpty()) { begun = false; glowAt = -1; beamed = false; hiding.clear(); return false }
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
 * Bal'lak the Pummeller (wiki): melee with twin hammers and magic; a defence bar fills while he fights and cuts the
 * damage he takes by its share; his smash splits the floor into pools of noxious fumes that hurt and drain the defence
 * of those beside them, and lure him onto one to lower his bar; a double blow stops protection prayers for a while;
 * standing under him hurts. Ours (the fan server's): the bar rises a point every two ticks he fights and falls one out
 * of a fight, two a pool he stands by; three pools for 30 ticks, 1 to 25% of your life points every two ticks beside
 * one; a smash at one in five swings with no pools out, or whenever one stands under him.
 */
class Ballak(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13600)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13604), null, null, Bosses.shot(2546)),
    )
    var bar = 0
    /** Each pool's middle and the tick it dries. */
    val pools = HashMap<Location, Int>()
    private var told = 0

    override fun hit(state: BattleState) {
        if (bar <= 0) return
        state.estimatedHit = state.estimatedHit * (100 - bar) / 100
        if (state.secondaryHit > 0) state.secondaryHit = state.secondaryHit * (100 - bar) / 100
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        pools.entries.removeIf { it.value <= now }
        if (now % 2 == 0) {
            var lowered = false
            for (c in pools.keys) {
                for (dx in -1..1) for (dy in -1..1) sendGraphics(Bosses.gfx(2588), c.transform(dx, dy, 0))
                if (Bosses.gap(npc, c, 1) == 0) {
                    moveBar(bar - 2); lowered = true
                    if (dungeon.players.size == 1) DaemonheimTasks.complete(dungeon.players[0], DaemonheimTasks.Task.HOOF_ROT)
                }
                for (p in party()) if (AbandonedBosses.near(p.location, c, 1)) {
                    p.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, p.skills.lifepoints / 4)), HitsplatType.NORMAL)
                    p.skills.updateLevel(Skills.DEFENCE, -1, 0)
                }
            }
            if (!lowered) moveBar(if (npc.inCombat()) bar + 1 else bar - 1)
        }
        if (party().any { Bosses.gap(npc, it.location) == 0 }) { smash(); return false }
        if (!specialDue(8..14)) return false
        if (pools.isEmpty() && RandomFunction.random(2) == 0) smash() else doubleBlow()
        return false
    }

    private fun moveBar(v: Int) {
        bar = v.coerceIn(0, 100)
        // the wiki's bar is an overlay; ours tells the room each quarter it crosses
        val q = bar / 25
        if (q != told) { told = q; party().forEach { sendMessage(it, "Bal'lak's defence: $bar%.") } }
    }

    fun smash() {
        animate(npc, Bosses.anim(13600))
        npc.sendChat("Rrrraargh!")
        for (p in party()) if (Bosses.gap(npc, p.location) == 0) p.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MELEE, p) + 1), HitsplatType.NORMAL)
        val b = dungeon.map.roomBase(npc.room)
        val free = (2..13).flatMap { x -> (2..13).map { y -> b.transform(x, y, 0) } }.filter { !RegionManager.isClipped(it) && it !in pools }
        repeat(3) { free.randomOrNull()?.let { pools[it] = getWorldTicks() + 30 } }
    }

    fun doubleBlow() {
        val t = target() ?: return
        if (!inMelee(t)) return
        animate(npc, Bosses.anim(13600))
        repeat(2) { AbandonedBosses.strike(this, t, null, max(CombatStyle.MELEE, t), 1) }
        t.prayer.active.filter { it.name.startsWith("PROTECT_FROM") }.forEach { t.prayer.toggle(it) }
        sendMessage(t, "You are injured and currently cannot use protection prayers.")
    }

    /** Lures him by [l]: for a test, his tile. */
    fun pool(l: Location) { pools[l] = getWorldTicks() + 30 }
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
