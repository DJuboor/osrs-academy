package tests

import MockPlayer
import TestUtils
import content.boss.kalphiteking.KalphiteKing
import content.minigame.riseofthesix.RiseOfTheSix
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The player the two fights' numbers are of: 99s in Torva with a whip and Piety. */
internal object TorvaPlayer {
    val GEAR = listOf(16006 to EquipmentContainer.SLOT_HAT, 16007 to EquipmentContainer.SLOT_CHEST, 16008 to EquipmentContainer.SLOT_LEGS,
        4151 to EquipmentContainer.SLOT_WEAPON, 8850 to EquipmentContainer.SLOT_SHIELD, 6585 to EquipmentContainer.SLOT_AMULET,
        6570 to EquipmentContainer.SLOT_CAPE, 7462 to EquipmentContainer.SLOT_HANDS, 11732 to EquipmentContainer.SLOT_FEET, 6737 to EquipmentContainer.SLOT_RING)

    fun dress(p: Player) {
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS)) p.skills.setStaticLevel(s, 99)
        for ((id, slot) in GEAR) p.equipment.replace(Item(id), slot)
        EquipmentContainer.updateBonuses(p)
        PrayerType.PIETY.toggle(p, true)
    }

    /** The chance [n]'s hit by [style] lands on [p]. */
    fun hitBy(n: NPC, p: Player, style: CombatStyle): Double = style.swingHandler.hitChance(n, p)
}

/**
 * The Kalphite King and Rise of the Six fought out, seeded, by teams of four 99s in Torva with a whip, twenty sharks and
 * a pack yak's thirty, four karambwans and eight prayer potions each. The teams are scripted (a fixture: none of this is play for skills, commons or training):
 * one plays the mechanics (the right protection prayer, off every marked tile, the goo broken, no damage into an aura or
 * a soak, the marauders first, Guthan's spear walked out, Verac's bind stood on, the brothers brought down together),
 * the other fights on where it stands with Piety alone. The second must lose every fight; the first wins most
 * (40 fights here, 300 in the kernel: the King 100% and 95%, the Six 90% and 92%), of which the gate's three can only
 * tell that it wins.
 * `-Dbossfights.n=` sets the fights a side.
 *
 * The max team (a team in fully maxed gear that ignores some of a boss's mechanics,
 * not all, still kills it): three in the malevolent helm, cuirass and greaves with dual drygore rapiers, a tank in the same
 * with a rapier and the Elysian spirit shield. Playing all but one of the fight's mechanics ([SKIPS]) it wins most fights,
 * but for the ones it must play ([MUST]); ignoring them all it still loses most. Those rates are taken at [RATES] fights
 * or more: the King's ignoring all wins three in ten, which three fights cannot tell from a half. At the gate's three
 * the max team need only win most of those it plays whole (19 in 20 over many); after a change to either fight, run
 * `deploy/ship/host-test.sh 'BossFightsTest#aMaxedTeam*'` with `MVN_ARGS='-Dbossfights.n=500'` (about 7 minutes on the test host).
 */
class BossFightsTest {
    companion object {
        init {
            TestUtils.preTestSetup(); KalphiteKing.configure(); RiseOfTheSix.configure()
            for (b in listOf(KalphiteKing.Behavior(), KalphiteKing.MarauderBehavior(), RiseOfTheSix.Behavior())) NPCBehavior.register(b.ids, b) // as ClassScanner does
        }
        val FIGHTS: Int = Integer.getInteger("bossfights.n", 3)
        /** The fights a script at which the max team's rates are asserted. */
        const val RATES = 100
    }

    private val GEAR = TorvaPlayer.GEAR
    private val MAX = listOf(16309 to EquipmentContainer.SLOT_HAT, 16310 to EquipmentContainer.SLOT_CHEST, 16311 to EquipmentContainer.SLOT_LEGS,
        16300 to EquipmentContainer.SLOT_WEAPON, 16303 to EquipmentContainer.SLOT_SHIELD) + GEAR.drop(5)
    private val TANK = MAX.map { if (it.second == EquipmentContainer.SLOT_SHIELD) 13742 to it.second else it }

    /**
     * The one mechanic each partial script skips, by fight: the King's marks (his orbs, cracks, lanes and his own 5x5), the
     * goo (a teammate held in it left to his blow) or the prayer swaps (Protect from Melee whatever his stance); the Six's
     * floor (every mark and Verac's deathcopter), Guthan's spear and Verac's soul bind (the speared one fights where they
     * stand, the bound one off the tile), or the split (the seats that keep Ahrim and Dharok off one player).
     */
    internal val SKIPS = mapOf("kk" to listOf("marks", "goo", "prayer"), "six" to listOf("floor", "spearbind", "split"))

    /** The skips that lose even in max gear, as ignoring all does: the Six's floor, which wins 1% of the kernel's 300 fights. */
    private val MUST = mapOf("six" to listOf("floor"))

    /** The King's marks left alone about halve the max team's fights (the kernel's 44%: a team stood in every orb at once): held to neither side. */
    private val EVEN = mapOf("kk" to listOf("marks"))

    /** One scripted player: its potions left, where it runs to, and the damage it took by whom. */
    private class Fighter(val p: MockPlayer) {
        var sharks = 50
        var combos = 4
        var pots = 8
        var nextEat = 0
        var to: Location? = null
        var died = false
        var last = 99
        val by = HashMap<String, Int>()
    }

    private fun tally(team: List<Fighter>) {
        for (f in team) { val hp = f.p.skills.lifepoints; if (hp < f.last) f.by.merge(f.p.impactHandler.lastSource?.name?.substringBefore(' ') ?: "?", f.last - hp, Int::plus); f.last = hp }
    }

    private fun fighter(name: String, gear: List<Pair<Int, Int>> = GEAR): Fighter {
        val p = TestUtils.getMockPlayer(name)
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS)) p.skills.setStaticLevel(s, 99)
        p.skills.lifepoints = 99
        p.skills.prayerPoints = 99.0
        p.setAttribute(content.quest.kingsransom.KnightWaves.ATTR_DONE, true) // Piety asks for the Knight Waves
        for ((id, slot) in gear) p.equipment.replace(Item(id), slot)
        EquipmentContainer.updateBonuses(p)
        p.settings.isRunToggled = true
        p.properties.isRetaliating = false
        return Fighter(p)
    }

    /** What every player does: a shark at 65 or below (one each 3 ticks), a karambwan with it at 40 or below, a potion below 25 prayer, Piety and [protect] up. */
    private fun upkeep(f: Fighter, t: Int, protect: PrayerType?) {
        val p = f.p
        if (p.skills.lifepoints in 1..65 && t >= f.nextEat && f.sharks > 0) {
            f.sharks--
            val more = p.skills.lifepoints <= 40 && f.combos > 0
            if (more) f.combos--
            p.skills.heal(if (more) 38 else 20); f.nextEat = t + 3; f.last = p.skills.lifepoints
        }
        if (p.skills.prayerPoints < 25 && f.pots > 0) { f.pots--; p.skills.prayerPoints = min(99.0, p.skills.prayerPoints + 31) }
        for (pr in listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (pr != protect && p.prayer.get(pr)) p.prayer.toggle(pr)
        for (pr in listOfNotNull(PrayerType.PIETY, protect)) if (!p.prayer.get(pr) && p.skills.prayerPoints > 0) p.prayer.toggle(pr)
    }

    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))

    /** The nearest walkable tile [ok] allows, out to 7 tiles. */
    private fun nearest(from: Location, ok: (Location) -> Boolean): Location? {
        for (r in 1..7) for (dx in -r..r) for (dy in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            val t = from.transform(dx, dy, 0)
            if (RegionManager.isTeleportPermitted(t) && ok(t)) return t
        }
        return null
    }

    private fun run(f: Fighter, to: Location) {
        f.p.properties.combatPulse.stop()
        f.to = to
        Pathfinder.find(f.p, to).walk(f.p)
    }

    private fun running(f: Fighter): Boolean {
        val to = f.to ?: return false
        if (f.p.location == to || !f.p.walkingQueue.hasPath()) f.to = null
        return f.to != null
    }

    private fun swingAt(f: Fighter, target: NPC?) {
        val pulse = f.p.properties.combatPulse
        if (target == null) { pulse.stop(); return }
        if (pulse.getVictim() !== target || !pulse.isAttacking) f.p.attack(target)
    }

    /** Off a marked tile (running to the nearest clear one), or (if [wary]) waiting beside a mark till it lands: true while so. */
    private fun dodging(f: Fighter, marks: List<content.boss.Mark>, wary: Boolean = true, ok: (Location) -> Boolean = { true }): Boolean {
        val p = f.p
        val danger = { l: Location -> marks.any { it.covers(l) } }
        if (danger(p.location)) {
            if (f.to == null || danger(f.to!!) || !p.walkingQueue.hasPath()) nearest(p.location) { !danger(it) && ok(it) }?.let { run(f, it) }
            return true
        }
        if (running(f)) return true
        if (wary && marks.any { cheb(it.tile, p.location) <= it.radius + 1 }) { p.properties.combatPulse.stop(); return true }
        return false
    }

    internal data class Result(val won: Boolean, val ticks: Int, val deaths: Int, val detail: String) {
        override fun toString() = "${if (won) "won" else "LOST"} t$ticks d$deaths $detail"
    }

    /** The four players: Torva, or the max team (the fourth its tank); named by the fight, the script and the seed. */
    private fun players(fight: String, seed: Long, plays: Boolean, max: Boolean, skip: String?) =
        (1..4).map { fighter("$fight-${if (plays) "p" else "i"}${if (max) "m" else ""}${skip?.take(2) ?: ""}$seed-$it", if (!max) GEAR else if (it == 4) TANK else MAX) }

    /** One Kalphite King fight by four players; [skip] the one mechanic ([SKIPS]) a playing team leaves. */
    internal fun kalphiteKing(seed: Long, plays: Boolean, max: Boolean = false, skip: String? = null): Result {
        platform.rl.Seed.seed(seed)
        val team = players("kk", seed, plays, max, skip)
        val lair = KalphiteKing.open()
        try {
            for (f in team) lair.join(f.p)
            team.forEachIndexed { i, f -> f.p.location = lair.local(KalphiteKing.LAIR_ARRIVE).transform(i % 2, i / 2, 0) }
            lair.begin()
            var t = 0
            while (t < 3000) {
                val k = lair.king ?: break
                if (k.skills.lifepoints <= 0 || lair.over || lair.players.isEmpty()) break
                val marks = lair.marks()
                for (f in team) {
                    val p = f.p
                    if (p !in lair.players) { f.died = true; continue }
                    if (!plays) { upkeep(f, t, null); swingAt(f, k); continue }
                    // his stance's prayer; melee while a teammate is in the goo, as the swings that free them draw his blow
                    val goo = lair.goo != null && lair.goo !== p && skip != "goo"
                    upkeep(f, t, KalphiteKing.protection(when {
                        goo || skip == "prayer" -> CombatStyle.MELEE
                        lair.stance == KalphiteKing.MELEE -> CombatStyle.MELEE
                        lair.stance == KalphiteKing.RANGED -> CombatStyle.RANGE
                        else -> CombatStyle.MAGIC
                    }))
                    val target = k.takeIf { goo && !lair.burrowed } // the goo breaks only on the King's damage
                        ?: lair.marauders.filter { it.isActive && it.skills.lifepoints > 0 }.minByOrNull { it.location.getDistance(p.location) }
                        ?: k.takeIf { !lair.shielded(it) }
                    // beside the King and going for him, a swing walks nowhere: no waiting out a mark nearby
                    val beside = target === k && (p.location.x in k.location.x - 1..k.location.x + 5) && (p.location.y in k.location.y - 1..k.location.y + 5)
                    if (!lair.held(p) && skip != "marks" && dodging(f, marks, wary = !beside)) continue
                    swingAt(f, target)
                }
                TestUtils.advanceTicks(1, false)
                tally(team)
                t++
            }
            val k = lair.king
            return Result(k != null && k.skills.lifepoints <= 0, t, team.count { it.died || it.p !in lair.players },
                "king ${k?.skills?.lifepoints} by ${team.map { it.by }} sharks ${team.map { it.sharks }}")
        } finally {
            lair.end()
            for (f in team) f.p.close()
            for (id in lair.regionIds) RegionManager.removeRegion(id) // its copy, else 2,500 fights fill the heap
        }
    }

    /**
     * Where seat [i] starts (0 and 2 west, 1 and 3 east; 0 and 1 north): each brother keeps the player he first takes, the
     * nearest on his side (RiseOfTheSix.targetFor), so one seat stands by the north brother, one by the south, and the
     * middle one's nearest is whichever keeps Ahrim and Dharok off one seat: under both, no prayer covers it.
     */
    private fun seat(i: Int, west: List<Int>): Pair<Int, Int> {
        val side = if (i % 2 == 0) west else RiseOfTheSix.BROTHERS.filter { it !in west }
        val pair = setOf(RiseOfTheSix.AHRIM, RiseOfTheSix.DHAROK)
        val south = if (side[0] in pair && side[1] in pair) 1 else 0 // the middle brother to the south seat, else the north
        return (if (i % 2 == 0) 33 else 52) to if (i < 2) 33 + south else 26 + south
    }

    /** One Rise of the Six fight by four players, two a side; [skip] the one mechanic ([SKIPS]) a playing team leaves. */
    internal fun riseOfTheSix(seed: Long, plays: Boolean, max: Boolean = false, skip: String? = null): Result {
        platform.rl.Seed.seed(seed)
        val team = players("six", seed, plays, max, skip)
        val split = plays && skip != "split"
        val fight = RiseOfTheSix.open()
        try {
            for (f in team) fight.join(f.p)
            fight.west = RiseOfTheSix.west(seed) // a day's sides a seed
            team.forEachIndexed { i, f -> val (x, y) = if (split) seat(i, fight.west) else (if (i % 2 == 0) 33 else 52) to 29 + i / 2; f.p.location = fight.local(x, y, false) }
            fight.begin()
            var t = 0
            while (t < 4000 && !fight.over && fight.players.isNotEmpty()) {
                val now = GameWorld.ticks
                val marks = fight.marks()
                val spinning = { n: NPC -> marks.any { it.tile == n.location && it.radius >= 1 } }
                if (split && t < 5 && fight.alive.values.any { !it.properties.combatPulse.isAttacking }) { TestUtils.advanceTicks(1, false); t++; continue } // the seats held while each brother takes his
                for (f in team) {
                    val p = f.p
                    if (p !in fight.players) { f.died = true; continue }
                    val west = fight.westOf(p.location)
                    val mine = fight.alive.values.filter { fight.westOf(it.location) == west && it.skills.lifepoints > 0 }
                    val cross = { p.location = Location.create(fight.base.x + if (west) 45 else 40, p.location.y, p.location.z); f.to = null }
                    if (mine.isEmpty()) { if (fight.alive.isNotEmpty()) cross(); continue }
                    if (!plays) { upkeep(f, t, null); swingAt(f, mine.minByOrNull { it.location.getDistance(p.location) }); continue }
                    // pray against what goes through Torva: Ahrim's magic first, then the melee brothers, then Karil
                    val on = mine.filter { it.properties.combatPulse.getVictim() === p }.map { it.id }
                    upkeep(f, t, when {
                        RiseOfTheSix.AHRIM in on -> PrayerType.PROTECT_FROM_MAGIC
                        on.any { it != RiseOfTheSix.KARIL } -> PrayerType.PROTECT_FROM_MELEE
                        on.isNotEmpty() -> PrayerType.PROTECT_FROM_MISSILES
                        else -> PrayerType.PROTECT_FROM_MELEE
                    })
                    if (fight.held(p)) continue
                    val guthan = fight.alive[RiseOfTheSix.GUTHAN]
                    if (skip != "spearbind" && fight.speared === p && guthan != null && !spinning(guthan)) { swingAt(f, guthan); continue } // never into his spin
                    val bind = fight.bindTile
                    if (skip != "spearbind" && fight.bound === p && bind != null && marks.none { it.covers(bind) }) {
                        if (p.location != bind && f.to != bind) run(f, bind)
                        if (p.location == bind) { val near = mine.firstOrNull { cheb(it.location, p.location) <= 1 && !fight.shielded(it) }; if (near != null) swingAt(f, near) else p.properties.combatPulse.stop() }
                        continue
                    }
                    val followed = fight.followed === p && now < fight.followEnds && skip != "floor"
                    if (followed && !running(f)) { nearest(p.location) { marks.none { m -> m.covers(it) } && fight.westOf(it) == west && cheb(it, p.location) >= 2 }?.let { run(f, it) }; continue }
                    if (skip != "floor" && dodging(f, marks) { fight.westOf(it) == west }) continue
                    val ok = mine.filter { !fight.shielded(it) && !spinning(it) }
                    val torag = ok.firstOrNull { it.id == RiseOfTheSix.TORAG }
                    // all six worn down to FINISH, then killed together inside the revive window
                    val current = (p.properties.combatPulse.getVictim() as? NPC)?.takeIf { it in ok && p.properties.combatPulse.isAttacking }
                    val finishing = fight.alive.values.all { it.skills.lifepoints <= FINISH }
                    val above = ok.filter { it.skills.lifepoints > FINISH }
                    val target = when {
                        fight.pinned != null && fight.pinned !== p && torag != null -> torag
                        finishing -> current ?: ok.minByOrNull { it.skills.lifepoints }
                        current != null && current.skills.lifepoints > FINISH -> current
                        else -> above.maxByOrNull { it.skills.lifepoints }
                    }
                    // this side worn down: over to help the other
                    if (target == null && !finishing && mine.all { it.skills.lifepoints <= FINISH } && fight.alive.values.any { fight.westOf(it.location) != west && it.skills.lifepoints > FINISH }) { cross(); continue }
                    swingAt(f, target)
                }
                TestUtils.advanceTicks(1, false)
                tally(team)
                t++
            }
            return Result(fight.over && fight.alive.isEmpty() && fight.chest != null, t, team.count { it.died },
                "kills ${fight.kills} left ${fight.alive.values.map { "${it.name.substringBefore(' ')}:${it.skills.lifepoints}" }} by ${team.map { it.by }} sharks ${team.map { it.sharks }}")
        } finally {
            fight.end()
            for (f in team) f.p.close()
            for (id in fight.regionIds) RegionManager.removeRegion(id)
        }
    }

    /**
     * The playing team wears every brother down to this, then kills them together (a kill revives in 50 ticks). Over 2,000
     * kernel seeds 60 lost 0.05% and 40 lost 0.3%: from 40 every kill's heal (25) sent the team back to wearing the rest.
     */
    private val FINISH = 60

    private fun verdict(fight: (Long, Boolean) -> Result) {
        val played = (1..FIGHTS).map { fight(it.toLong(), true) }
        val ignored = (1..FIGHTS).map { fight(it.toLong(), false) }
        val report = "played ${played.count { it.won }}/$FIGHTS ignored ${ignored.count { it.won }}/$FIGHTS\n played:\n  ${played.joinToString("\n  ")}\n ignored:\n  ${ignored.joinToString("\n  ")}"
        println(report)
        Assertions.assertTrue(played.count { it.won } >= (if (FIGHTS >= RATES) FIGHTS / 2 + 1 else 1) && ignored.none { it.won }, report)
    }

    @Test fun aTeamThatPlaysTheKalphiteKingsMechanicsWinsAndOneThatIgnoresThemLoses() = verdict { s, plays -> kalphiteKing(s, plays) }

    @Test fun aTeamThatPlaysTheBrothersMechanicsWinsAndOneThatIgnoresThemLoses() = verdict { s, plays -> riseOfTheSix(s, plays) }

    /** The max team: playing every mechanic, all but each of [SKIPS]' one by one, and none; playing them all wins
     *  most fights, and from [RATES] fights the rates a script, each over half but [MUST]'s and none's. */
    private fun maxVerdict(key: String, fight: (Long, Boolean, Boolean, String?) -> Result) {
        val scripts = listOf<Pair<String, String?>>("plays" to null) + SKIPS.getValue(key).map { "skips $it" to it }
        val rows = scripts.map { (name, skip) -> name to (1..FIGHTS).map { fight(it.toLong(), true, true, skip) } } +
            ("ignores" to (1..FIGHTS).map { fight(it.toLong(), false, true, null) })
        val report = rows.joinToString("\n") { (name, rs) -> "$name ${rs.count { it.won }}/$FIGHTS: mean ${rs.sumOf { it.ticks } / FIGHTS} ticks, ${rs.sumOf { it.deaths }} deaths" }
        println("$key max\n$report")
        Assertions.assertTrue(rows[0].second.count { it.won } * 2 > FIGHTS, report)
        val loses = MUST[key].orEmpty().map { "skips $it" } + "ignores"
        val even = EVEN[key].orEmpty().map { "skips $it" }
        if (FIGHTS >= RATES) Assertions.assertTrue(rows.all { (name, rs) -> name in even || (rs.count { it.won } * 2 > FIGHTS) != (name in loses) }, report)
    }

    @Test fun aMaxedTeamSkippingOneOfTheKingsMechanicsWinsAndOneIgnoringThemAllLoses() = maxVerdict("kk", ::kalphiteKing)

    @Test fun aMaxedTeamSkippingOneOfTheBrothersMechanicsWinsAndOneIgnoringThemAllLoses() = maxVerdict("six", ::riseOfTheSix)
}
