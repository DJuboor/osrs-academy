package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The Frozen bosses' fights beyond a plain swing, as the 2010-11 wiki's Dungeoneering and Bosses pages tell them
 * (README). Their seqs and spots are 601's (Dg.seq, Dg.spot), told by eye in the 3D viewer, with a fan server's boss
 * scripts for which spot is whose; every number the wiki never gave is ours and named so.
 */
object Bosses {
    /**
     * Each boss's own room among Frozen's six boss templates (its south-west tile in the template squares), and the tile
     * of it, unturned, where the boss stands: a fan server's boss-room table, its chunks as tiles. It gives the
     * luminescent icefiend To'Kash's room; ours gives it the one no boss had. The behemoth's
     * back row runs along the wall ([BY_WALL]). Sagittare's tile is ours, a corner of the outer path: a wiki shot of 2012-11 has
     * him in one at his first arrow rain, before he has gone anywhere.
     */
    val ROOMS: Map<Boss, Pair<Int, Int>> = mapOf(
        Boss.TOKASH_THE_BLOODCHILLER to (208 to 5008), Boss.PLANE_FREEZER_LAKHRAHNAZ to (208 to 4992),
        Boss.LUMINESCENT_ICEFIEND to (192 to 4992), Boss.ICY_BONES to (192 to 5008),
        Boss.GLUTTONOUS_BEHEMOTH to (224 to 4992), Boss.ASTEA_FROSTWEB to (240 to 4992),
        // Abandoned's six, its square's (3, 80)
        Boss.HOBGOBLIN_GEOMANCER to (192 to 5120), Boss.BULWARK_BEAST to (192 to 5136), Boss.UNHOLY_CURSEBEARER to (208 to 5120),
        Boss.BALLAK_THE_PUMMELLER to (208 to 5136), Boss.SHADOW_FORGER_IHLAKHIZAN to (224 to 5120), Boss.DIVINE_SKINWEAVER to (240 to 5120),
        // Furnished's six, its square's (3, 82)
        Boss.NIGHT_GAZER_KHIGHORAHK to (192 to 5248), Boss.SAGITTARE to (192 to 5264), Boss.LEXICUS_RUNEWRIGHT to (208 to 5264),
        Boss.RAMMERNAUT to (208 to 5248), Boss.HARLAKK_THE_RIFTSPLITTER to (224 to 5248), Boss.STOMP to (240 to 5248),
        // Occult's six, its square's (3, 84)
        Boss.SKELETAL_TRIO to (192 to 5376), Boss.YKLAGOR_THE_THUNDEROUS to (208 to 5376), Boss.GRAVECREEPER to (224 to 5376),
        Boss.NECROLORD to (240 to 5376), Boss.FLESH_SPOILER_HAASGHENAHK to (192 to 5392), Boss.RUNEBOUND_BEHEMOTH to (208 to 5392),
        // Warped's six, its square's (3, 86): Blink's sunken pillars, Gulega's, Dreadnaut's braziers, the Hope devourer's,
        // Kal'Ger's furnaces and weapons, World-gorger's eyes in the walls
        Boss.BLINK to (192 to 5504), Boss.WARPED_GULEGA to (208 to 5504), Boss.DREADNAUT to (224 to 5504),
        Boss.HOPE_DEVOURER to (240 to 5504), Boss.KALGER_THE_WARMONGER to (192 to 5520), Boss.WORLD_GORGER_SHUKARHAZH to (208 to 5520),
    )
    val SPAWN: Map<Boss, Pair<Int, Int>> = mapOf(
        Boss.TOKASH_THE_BLOODCHILLER to (5 to 10), Boss.PLANE_FREEZER_LAKHRAHNAZ to (7 to 11),
        Boss.LUMINESCENT_ICEFIEND to (7 to 11), Boss.ICY_BONES to (7 to 11),
        Boss.GLUTTONOUS_BEHEMOTH to (5 to 10), Boss.ASTEA_FROSTWEB to (8 to 12),
        Boss.HOBGOBLIN_GEOMANCER to (6 to 8), Boss.BULWARK_BEAST to (5 to 10), Boss.UNHOLY_CURSEBEARER to (6 to 8),
        Boss.BALLAK_THE_PUMMELLER to (6 to 8), Boss.SHADOW_FORGER_IHLAKHIZAN to (6 to 6), Boss.DIVINE_SKINWEAVER to (5 to 2),
        Boss.NIGHT_GAZER_KHIGHORAHK to (6 to 6), Boss.SAGITTARE to (1 to 14), Boss.LEXICUS_RUNEWRIGHT to (8 to 7),
        Boss.RAMMERNAUT to (7 to 7), Boss.HARLAKK_THE_RIFTSPLITTER to (6 to 6), Boss.STOMP to (6 to 9),
        Boss.SKELETAL_TRIO to (5 to 6), Boss.YKLAGOR_THE_THUNDEROUS to (5 to 5), Boss.GRAVECREEPER to (5 to 5),
        Boss.NECROLORD to (7 to 10), Boss.FLESH_SPOILER_HAASGHENAHK to (6 to 6), Boss.RUNEBOUND_BEHEMOTH to (6 to 8),
        Boss.BLINK to (5 to 6), Boss.WARPED_GULEGA to (8 to 8), Boss.DREADNAUT to (7 to 5), Boss.HOPE_DEVOURER to (8 to 6),
        Boss.KALGER_THE_WARMONGER to (6 to 9), Boss.WORLD_GORGER_SHUKARHAZH to (5 to 6),
    )

    /** The bosses whose own spot runs along a wall: they stand there all the same, on open floor. */
    val BY_WALL = setOf(Boss.GLUTTONOUS_BEHEMOTH, Boss.SAGITTARE)

    /** The bosses whose own spot nobody can stand on, one over a pit, one in the wall, one past his lava: they stay there, or they would stand beside it. */
    val OVER_PIT = setOf(Boss.SHADOW_FORGER_IHLAKHIZAN, Boss.STOMP, Boss.KALGER_THE_WARMONGER)

    fun fight(boss: Boss, npc: DungeonMonster): BossFight? = when (boss) {
        Boss.GLUTTONOUS_BEHEMOTH -> Behemoth(npc)
        Boss.ASTEA_FROSTWEB -> Astea(npc)
        Boss.ICY_BONES -> IcyBones(npc)
        Boss.LUMINESCENT_ICEFIEND -> Icefiend(npc)
        Boss.PLANE_FREEZER_LAKHRAHNAZ -> Lakhrahnaz(npc)
        Boss.TOKASH_THE_BLOODCHILLER -> ToKash(npc)
        Boss.DIVINE_SKINWEAVER -> SkeletalHorde(npc)
        Boss.HOBGOBLIN_GEOMANCER -> Geomancer(npc)
        Boss.BULWARK_BEAST -> BulwarkBeast(npc)
        Boss.UNHOLY_CURSEBEARER -> Cursebearer(npc)
        Boss.SHADOW_FORGER_IHLAKHIZAN -> Ihlakhizan(npc)
        Boss.BALLAK_THE_PUMMELLER -> Ballak(npc)
        Boss.RAMMERNAUT -> Rammernaut(npc)
        Boss.STOMP -> Stomp(npc)
        Boss.HARLAKK_THE_RIFTSPLITTER -> HarLakk(npc)
        Boss.LEXICUS_RUNEWRIGHT -> Lexicus(npc)
        Boss.SAGITTARE -> Sagittare(npc)
        Boss.NIGHT_GAZER_KHIGHORAHK -> NightGazer(npc)
        Boss.SKELETAL_TRIO -> SkeletalTrio(npc)
        Boss.RUNEBOUND_BEHEMOTH -> RuneboundBehemoth(npc)
        Boss.GRAVECREEPER -> Gravecreeper(npc)
        Boss.NECROLORD -> Necrolord(npc)
        Boss.FLESH_SPOILER_HAASGHENAHK -> FleshSpoiler(npc)
        Boss.YKLAGOR_THE_THUNDEROUS -> YkLagor(npc)
        Boss.BLINK -> Blink(npc)
        Boss.WARPED_GULEGA -> WarpedGulega(npc)
        Boss.DREADNAUT -> Dreadnaut(npc)
        Boss.HOPE_DEVOURER -> HopeDevourer(npc)
        Boss.WORLD_GORGER_SHUKARHAZH -> WorldGorger(npc)
        Boss.KALGER_THE_WARMONGER -> KalGer(npc)
        else -> null
    }

    fun anim(id601: Int) = Animation(Dg.seq(id601))
    fun gfx(id601: Int) = Graphics(Dg.spot(id601))
    /** A shot from a SwitchAttack (MultiSwingHandler aims it). */
    fun shot(id601: Int): Projectile = Projectile.create(null as Entity?, null, Dg.spot(id601), 41, 16, 41, 35)

    /** Tiles between [e]'s footprint and the square of radius [r] about [l] (0 overlapping, 1 beside). */
    /**
     * Whether nothing may stand on [l], from its clipping flags alone: [RegionManager.isClipped] also calls a tile with no
     * underlay or overlay void, and Lakhrahnaz's ice floor (601's map) has neither, though it walks.
     * A wall along a side of [l] (0xaa, a bit a side) does not stop standing on it, unless there is one on all four: [step] and
     * [beset] tell of walls.
     */
    fun blocked(l: Location): Boolean = RegionManager.getClippingFlag(l).let { it and 0x12c0100 != 0 || it and WALLS == WALLS }

    /** Whether [l] is [blocked] or has a wall along any side: for setting things down, clear of the walls. */
    fun beset(l: Location): Boolean = blocked(l) || RegionManager.getClippingFlag(l) and WALLS != 0

    private const val WALLS = 0xaa

    /** The tile a step of ([dx], [dy]) from [from] leads to, or null where something solid or a wall between the two stops it. */
    fun step(from: Location, dx: Int, dy: Int): Location? {
        fun open(x: Int, y: Int) = Direction.values().first { it.stepX == x && it.stepY == y }.canMove(from.transform(x, y, 0))
        if ((dx == 0 && dy == 0) || !open(dx, dy) || (dx != 0 && dy != 0 && !(open(dx, 0) && open(0, dy)))) return null
        return from.transform(dx, dy, 0).takeIf { !blocked(it) }
    }

    fun gap(e: Entity, l: Location, r: Int = 0): Int {
        val s = e.size(); val x = e.location.x; val y = e.location.y
        val dx = maxOf(0, x - (l.x + r), (l.x - r) - (x + s - 1))
        val dy = maxOf(0, y - (l.y + r), (l.y - r) - (y + s - 1))
        return maxOf(dx, dy)
    }
}

/** One boss's fight: [DungeonMonster] hands it each tick, its swings, the hits on it and its death. */
abstract class BossFight(val npc: DungeonMonster) {
    val dungeon: Dungeon get() = npc.dungeon!!

    /** The party in the boss's room, alive. */
    fun party(): List<Player> = dungeon.players.filter { it.isActive && it.skills.lifepoints > 0 && dungeon.map.roomAt(it.location) == npc.room }
    fun inMelee(e: Entity) = Bosses.gap(npc, e.location) <= 1
    fun max(style: CombatStyle, victim: Entity) = style.swingHandler.calculateHit(npc, victim, 1.0)
    /** The plain swings, or null for its config's. */
    open val handler: CombatSwingHandler? = null
    open fun spawned() {}
    /** Each tick while alive; true while the boss is about its own business (no plain fighting this tick). */
    open fun tick(): Boolean = false
    /** A hit on the boss, before it lands. */
    open fun hit(state: BattleState) {}
    /** Whether [by] may attack it now; with [message], they are told why not. */
    open fun attackable(by: Entity, message: Boolean): Boolean = true
    /** What it takes of a [hit] as it lands ([state] is the swing's, null for damage that is no swing). */
    open fun takes(hit: Int, state: BattleState?): Int = hit
    /** A swing of [by]'s has landed, a miss too. */
    open fun landed(by: Entity) {}
    /** A hit by the boss, as it lands ([Entity.getFormattedHit]). */
    open fun formatHit(state: BattleState, hit: Double): Double = hit
    /** Its last life point is gone, before it falls. */
    open fun dying() {}
    open fun died() {}
    /** [p] has left the floor. */
    open fun left(p: Player) {}
    /** Where its drop falls, dead at [l]. */
    open fun dropsAt(l: Location): Location = l
    /** Whether this death ends the fight (a boss of several dies with its last): the ladder and the boss's drop. */
    open fun ends(): Boolean = true

    private var specialAt = -1
    /** Whether it fights: one of the party in its room is its target, or it was hit in the last ten seconds ([DungeonMonster.inCombat], which is only that). */
    fun fighting(): Boolean = npc.inCombat() || target()?.let { it in party() } == true
    /** True once every [every] ticks (a random span each time, the first counted from the fight's start) while it is [fighting]. */
    fun specialDue(every: IntRange): Boolean {
        val now = getWorldTicks()
        if (!fighting()) return false
        if (specialAt < 0) specialAt = now + every.random()
        if (now < specialAt) return false
        specialAt = now + every.random()
        return true
    }
    /** Who the boss fights, if one of the party. */
    fun target(): Player? = npc.properties.combatPulse.getVictim() as? Player
    /** [victim] for a boss whose blows are all for players: from a familiar he turns to one of the party, and it is null. */
    fun player(victim: Entity?): Player? = victim as? Player ?: null.also { party().randomOrNull()?.let { npc.attack(it) } }
    fun stopFighting() = npc.properties.combatPulse.stop()
}

/**
 * Gluttonous behemoth (wiki, 601's to 727's files, a video of a level 108 one of 2010-11), as it was from Jagex's update of
 * 2011-03-15 on (less health, and "will only eat to full health once per dungeon"; the levels are that update's too). Five
 * tiles square, it holds its spot before the exit, a tile's gap on either side to the carcasses by the side walls (601's map;
 * two live-game bots of 2011-13 stand in that gap, as the players of the wiki's shots do), one for a party of one, two for
 * more, each its own (the wiki's shot of 2011-07: 49283 west, 49284 east). Melee, by its head, at whoever is beside it; magic
 * from its open mouth and ranged, spat with a throw of the head, at anyone. Below half its life points it steps to a carcass
 * nobody blocks and eats, to full once a dungeon; whoever stands in the gap blocks it, and "it will ferociously attack anyone
 * blocking its path" (the Smuggler; 2011-07: the rest of the party "can attack unscathed"; the video: from about half its life
 * points down it goes for no one else, before that for anyone). Each tick at the carcass gives it 5 to 9.9 back, whatever its
 * level (the video at level 108, read off its splats; Darkan has the same). Whoever stands under it is stomped, through
 * prayer (2010-06 on).
 * Ours: each style as often as the others; it reaches its whole room; a feed blocked short of full lets it eat again; once it
 * has eaten to full it no longer minds who stands by the food.
 */
class Behemoth(npc: DungeonMonster) : BossFight(npc) {
    /** Its most, whatever it hits with. */
    val most = most(npc.definition.combatLevel)

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13717)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13719), null, Bosses.gfx(2613), Bosses.shot(2612)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13721), null, Bosses.gfx(2611), Bosses.shot(2610)),
    ) {
        /** Anywhere in its room that a shot reaches: it does not follow. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? =
            if (dungeon.map.roomAt(victim.location) == npc.room && isProjectileClipped(entity, victim, false)) isAttackable(entity, victim)
            else InteractionType.NO_INTERACT
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
        /** Chosen as it swings, by where its victim is then: a melee swing out of reach would else always turn to magic. */
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            if (stomp()) { npc.properties.combatPulse.setCombatFlags(victim); return -1 } // in a swing's place
            val beside = victim != null && CombatStyle.MELEE.swingHandler.canSwing(npc, victim) == InteractionType.STILL_INTERACT
            next = attacks[if (beside) RandomFunction.random(3) else 1 + RandomFunction.random(2)]
            return super.swing(entity, victim, state)
        }
    }
    /** The carcasses' middle tiles. */
    val carcasses = ArrayList<Location>()
    var ateToFull = false; private set
    var eating: Location? = null; private set
    /** Hungry: below half its life points, and not yet eaten to full. */
    private val hungry get() = !ateToFull && npc.skills.lifepoints * 2 < npc.skills.maximumLifepoints
    /** Its bites so far at this carcass, and the tenths of a life point they are short of a whole one. */
    private var bites = 0
    private var crumbs = 0

    /** Set while it walks back to its spot from a feed: the tick it gives up trying. */
    private var homeBy = -1

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true) // neither wanders nor follows: only a feed moves it
        place(CARCASS, 1, 11, 3)
        if (dungeon.partySize >= 2) place(CARCASS_2, 11, 11, 2)
    }

    private fun place(loc: Int, x: Int, y: Int, rot: Int) {
        val turns = dungeon.plan.getValue(npc.room).turns
        val (tx, ty) = DungeonMap.turnSized(x, y, 3, 3, turns)
        val at = dungeon.map.roomBase(npc.room).transform(tx, ty, 0)
        SceneryBuilder.add(Scenery(Dg.loc(loc), at, 10, (rot + turns) and 3))
        carcasses += at.transform(1, 1, 0)
    }

    /** Who is right by the carcass whose middle tile is [c]: the gap between it and the behemoth is a tile wide. */
    private fun blockers(c: Location) = party().filter { maxOf(abs(it.location.x - c.x), abs(it.location.y - c.y)) <= 2 }
    fun blocked(c: Location) = blockers(c).isNotEmpty()

    override fun tick(): Boolean {
        val lp = npc.skills.lifepoints; val max = npc.skills.maximumLifepoints
        val c = eating
        if (c == null) {
            if (hungry) {
                eating = carcasses.firstOrNull { !blocked(it) }
                eating?.let {
                    homeBy = -1; bites = 0; crumbs = 0
                    npc.properties.isRetaliating = false // a hit does not turn it from its meal
                    stopFighting()
                    approach(it)
                    return true
                }
            }
            if (goingHome()) return true
            turnOnBlocker()
            if (npc.properties.combatPulse.getNextAttack() <= getWorldTicks()) stomp()
            return false
        }
        if (lp >= max || blocked(c)) {
            if (lp >= max) ateToFull = true
            eating = null
            // its meal's animation outranks its attacks' and runs on for minutes unless told to end
            npc.animator.forceAnimation(Animation(-1))
            homeBy = getWorldTicks() + HOME_TICKS
            return goingHome()
        }
        stopFighting()
        if (Bosses.gap(npc, c, 1) <= 1) {
            npc.walkingQueue.reset()
            face(npc, c)
            if (bites++ % CHEW == 0) animate(npc, Bosses.anim(13720))
            crumbs += 50 + RandomFunction.random(50)
            heal(npc, crumbs / 10)
            crumbs %= 10
        } else if (!npc.walkingQueue.isMoving) approach(c)
        return true
    }

    /** Walks it straight up to the carcass at [c]. */
    private fun approach(c: Location) {
        val on = Bosses.gap(npc, c, 1) - 1
        val dx = c.x - npc.centerLocation.x; val dy = c.y - npc.centerLocation.y
        forceWalk(npc, if (abs(dx) > abs(dy)) npc.location.transform(dx.sign * on, 0, 0) else npc.location.transform(0, dy.sign * on, 0), "smart")
    }

    /** Hungry, it turns from anyone else on whoever keeps it from a carcass. */
    private fun turnOnBlocker() {
        if (!hungry) return
        val foe = target() ?: return
        val by = carcasses.flatMap { blockers(it) }
        if (by.isNotEmpty() && foe !in by) npc.attack(by.random())
    }

    /** Walks it back to its spot after a feed; false once it is there (or can't get there), and it fights again. */
    private fun goingHome(): Boolean {
        if (homeBy < 0) return false
        val spot = npc.properties.spawnLocation
        if (npc.location == spot || getWorldTicks() >= homeBy) {
            homeBy = -1
            npc.properties.isRetaliating = true
            return false
        }
        stopFighting()
        if (!npc.walkingQueue.isMoving) forceWalk(npc, spot, "smart")
        return true
    }

    /** Its stomp on whoever hides under it, one of its attacks and so in a swing's place, whatever they pray; false with nobody there. */
    private fun stomp(): Boolean {
        val under = OccultBosses.under(this)
        if (under.isEmpty()) return false
        npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
        animate(npc, Bosses.anim(13718))
        for (p in under) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
        return true
    }

    companion object {
        const val CARCASS = 49283
        const val CARCASS_2 = 49284
        /** The ticks one run of its eating animation lasts. */
        private const val CHEW = 14
        private const val HOME_TICKS = 15
        /**
         * Its max hits by combat level, ten times ours: the wiki's (2010-11 to 2012-01), those at 91 and 170 read when the
         * same behemoths were levels 108 and 209 (the update took health alone: 169 at 156 and at 132 after it); between
         * and past them ours, on a straight line.
         */
        private val MOST = listOf(5 to 16, 91 to 135, 132 to 169, 170 to 221)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = if (level > MOST.last().first) MOST.first() else MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt()
        }
    }
}

/**
 * Astea Frostweb, by a video of 2010-11 of her at level 134 (youtube BeWRk1HimFo, "the video") and the pages of those years.
 * Magic every five ticks that Protect from Magic stops, an orb of ice on its target; every 14 to 22 seconds an ice barrage
 * instead, that freezes, beside its target too, for five seconds (wiki), through the prayer; from beside whoever she froze
 * she steps back a tile. Seldom melee beside you (Tip.It), swung as a staff she does not hold (wiki, 2010-12). Spikes of
 * ice under every player at once, that no prayer stops, one attack in nine (six of 54): whoever is still on their tile just
 * after they rise (wiki, 2012-11) is hurt as they break, 1.7 seconds after they rose, by 12 to 223 of the old life points
 * where her spell's most was 177. Ice spiders, the first as the fight starts, six at a time for one player and two each for
 * more (wiki, 2010-12); a call every 12 seconds or so against Protect from Magic and seldom without it (the video, and in kind the
 * wiki and Global RuneScape, 2010); one a player at a call in the video, and now and then two, since players met three to eight at once;
 * each goes after 30 seconds and all die with her. Her protection prayer turns to another at random every 20 seconds (601
 * gives her three forms at each level, by head icon: 9965 against melee, 9966 magic, 9967 ranged).
 * Ours: melee one time in eight beside her; two spiders one call in four; the spikes' most, half as much again as her spell's; the spread of the calls.
 */
class Astea(npc: DungeonMonster) : BossFight(npc) {
    private val base = npc.id - (npc.id - Dg.npc(FIRST)) % 3
    /** Her spiders about, each with whom it was called for and the tick it goes. */
    private val called = LinkedHashMap<DungeonMonster, Pair<Player, Int>>()
    val spiders: List<DungeonMonster> get() = called.keys.filter { it.isActive && it.skills.lifepoints > 0 }
    private var switchAt = getWorldTicks() + SWITCH
    /** How long to her next call, run down five times as fast against Protect from Magic; the first comes as the fight starts. */
    private var callIn = 0
    private var freezeAt = getWorldTicks() + FREEZE.random()
    /** Whom she has just frozen beside her: she steps away in her own tick, as her fight's pulse would clear the step. */
    private var backFrom: Player? = null
    /** Tiles with spikes coming up, and the tick they take hold; then whom they hurt, and when. */
    private val spikes = ArrayList<Pair<Location, Int>>()
    /** Whether spikes are coming up. */
    val spiking: Boolean get() = spikes.isNotEmpty()
    /** Where they are coming up. */
    val rising: List<Location> get() = spikes.map { it.first }
    private val caught = ArrayList<Pair<Player, Int>>()
    /** Her most, whatever she hits with. */
    val most = most(npc.definition.combatLevel)
    val mostSpikes = (most * 1.5).roundToInt()

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(711), null, Graphics(369), Projectile.create(null as Entity?, null, 368, 40, 36, 52, 75, 15, 11)),
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(419)),
    ) {
        /** Whether her last spell took: Protect from Magic stops its damage, not its ice. */
        private var took = false
        /** Whether it is the barrage that freezes. */
        private var barrage = false

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val pulse = npc.properties.combatPulse
            if (RandomFunction.random(SPIKES_IN) == 0) { // in the spell's place, here: by her own tick she has always swung
                spikes()
                pulse.setNextAttack(npc.properties.attackSpeed)
                pulse.setCombatFlags(victim)
                return -1
            }
            barrage = getWorldTicks() >= freezeAt
            next = attacks[if (!barrage && RandomFunction.random(MELEE_IN) == 0) 1 else 0]
            return super.swing(entity, victim, state).also {
                took = (state?.estimatedHit ?: 0) > 0
                if (barrage && took) freezeAt = getWorldTicks() + FREEZE.random()
            }
        }

        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            super.visualize(entity, victim, state)
            if (state?.style == CombatStyle.MAGIC) playGlobalAudio(entity.location, Sounds.ICE_CAST_171, 20)
        }

        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
            if (state?.style != CombatStyle.MAGIC) return super.visualizeImpact(entity, victim, state)
            victim!!.animate(victim.properties.defenceAnimation)
            if (took) ice(victim, barrage) else {
                victim.graphics(Graphics(85, 96))
                playGlobalAudio(victim.location, Sounds.SPELLFAIL_227, 20)
            }
        }

        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            if (state?.style != CombatStyle.MAGIC || victim !is Player || !took || !barrage) return
            for (p in party()) if (p != victim && maxOf(abs(p.location.x - victim.location.x), abs(p.location.y - victim.location.y)) <= 1) {
                val hit = if (isAccurateImpact(npc, p, CombatStyle.MAGIC)) CombatSwingHandler.rollHit(most) else 0
                p.impactHandler.handleImpact(npc, if (p.hasProtectionPrayer(CombatStyle.MAGIC)) 0 else hit, CombatStyle.MAGIC)
                if (hit > 0) { ice(p, true); freeze(p) }
            }
            if (freeze(victim) && inMelee(victim)) backFrom = victim
        }
    }

    /** The barrage's ice on [e] if it [freezes], or the orb of her other spells, and of a barrage on one already frozen. */
    private fun ice(e: Entity, freezes: Boolean) {
        e.graphics(if (!freezes || hasTimerActive<Frozen>(e) || hasTimerActive<FrozenImmunity>(e)) Graphics(1677, 96) else Graphics(369))
        playGlobalAudio(e.location, Sounds.ICE_BARRAGE_IMPACT_168, 20)
    }

    private fun freeze(p: Player): Boolean {
        if (hasTimerActive<Frozen>(p) || hasTimerActive<FrozenImmunity>(p)) return false
        registerTimer(p, spawnTimer<Frozen>(8, true))
        return true
    }

    /** A tile away from [p], straight back if she can. */
    private fun stepBack(p: Player) {
        val dx = (npc.location.x - p.location.x).sign; val dy = (npc.location.y - p.location.y).sign
        val at = listOf(dx to dy, dx to 0, 0 to dy, dx to 1, dx to -1, 1 to dy, -1 to dy).distinct().filter { it != 0 to 0 }
            .mapNotNull { (x, y) -> Bosses.step(npc.location, x, y) }
            .firstOrNull { Bosses.gap(p, it) > 1 && dungeon.map.roomAt(it) == npc.room } ?: return
        npc.walkingQueue.reset()
        npc.walkingQueue.addPath(at.x, at.y)
    }

    /** The style her prayer stops, by her form. */
    fun protects(): CombatStyle = when (npc.id - base) { 0 -> CombatStyle.MELEE; 1 -> CombatStyle.MAGIC; else -> CombatStyle.RANGE }

    override fun spawned() { npc.properties.protectStyle = protects() }

    /** To another of her three forms, life points kept. */
    fun switchPrayer() {
        npc.transformWithHpCarryover(base + (npc.id - base + 1 + (0..1).random()) % 3)
        npc.properties.protectStyle = protects()
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        if (now >= switchAt) { switchPrayer(); switchAt = now + SWITCH }
        called.entries.removeIf { (s, of) ->
            (!s.isActive || s.skills.lifepoints <= 0 || now >= of.second).also { if (it && s.isActive && s.skills.lifepoints > 0) poofClear(s) }
        }
        strike(now)
        backFrom?.let { backFrom = null; stepBack(it); return false }
        if (target() == null) return false
        callIn -= if (party().any { it.hasProtectionPrayer(CombatStyle.MAGIC) }) 5 else 1
        if (callIn <= 0) { callSpiders(); callIn = CALL.random() }
        return false
    }

    /** Spikes come up where each of the party stands. */
    fun spikes() {
        animate(npc, Bosses.anim(711))
        for (l in party().map { it.location }.distinct()) {
            sendGraphics(Bosses.gfx(SPIKE), l)
            spikes += l to getWorldTicks() + 2 // players step after monsters: a step taken as they rise is seen two ticks on
        }
    }

    private fun strike(now: Int) {
        for ((p, _) in caught.filter { now >= it.second }) if (p in party()) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(mostSpikes), HitsplatType.NORMAL)
        caught.removeAll { now >= it.second }
        val due = spikes.filter { now >= it.second }.ifEmpty { return }
        spikes.removeAll(due)
        for (p in party()) if (due.any { it.first == p.location }) caught += p to now + 1
    }

    /** [n] spiders for each of the party, as far as her limit goes. */
    fun callSpiders(n: Int = if (RandomFunction.random(TWO_IN) == 0) 2 else 1) {
        val party = party()
        val each = if (party.size == 1) 6 else 2
        for (p in party) repeat(minOf(n, each - spiders.count { called[it]?.first == p })) { callSpider(p) }
    }

    private fun callSpider(p: Player) {
        val id = Monsters.pick("Ice spider", dungeon.monsterLevel) ?: return
        val at = getPathableRandomLocalCoordinate(npc, 2, p.location)
        val s = DungeonMonster(id, at, dungeon, npc.room).also { it.summoned = true; it.init(); it.attack(p) }
        called[s] = p to getWorldTicks() + SPIDER_TICKS
    }

    override fun died() { spiders.forEach { poofClear(it) }; called.clear(); spikes.clear(); caught.clear() }

    companion object {
        const val FIRST = 9965
        /** 601's spikes: up in half a second, down after 1.6, a sound for each. */
        const val SPIKE = 2146
        private const val SPIKES_IN = 9
        private const val MELEE_IN = 8
        private const val TWO_IN = 4
        private const val SPIDER_TICKS = 50
        private const val SWITCH = 33
        private val FREEZE = 22..35
        private val CALL = 30..200
        /** Her max hits the wiki has (2012-11), by combat level, over ten; between and past them ours, on a straight line. */
        private val MOST = listOf(3 to 21, 97 to 124, 134 to 177, 155 to 197)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = if (level > MOST.last().first) MOST.first() else MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt()
        }
    }
}

/**
 * Icy Bones, by the wiki of 2010-13, Jagex's own files and a video of a player beside him at level 95 ("the video", 48 of his
 * attacks). He attacks every four ticks, and walks after whoever he fights between his attacks. Beside him: his club, two
 * times in three. Three swings in four draw a circle of ice about him (601's spot 2598) and hit every player next to him,
 * through Protect from Melee in part (wiki, 2010-09); a swing without the circle hits one, and the prayer stops it (wiki: "some
 * of his melee attacks"; RuneHQ). Stalagmites, one attack in five, wherever his target stands: a square eight tiles across with
 * two clear tiles about him and its corners open (the wiki's shot of 2013 too), or a passage past his target, from beside him
 * to the wall. They come up once, stand 12 ticks and stop steps, not shots; whoever is still on one just after it rises is
 * hurt (wiki: "you can run out of the stalagmites once they come up"). A ranged shot and a freeze, one attack in twelve each
 * beside him too; the shot is all he has in place of his club out of its reach (the Smuggler). The freeze hurts nobody (Tip.It,
 * the video), holds for six ticks and can come again at once.
 * Ours: his prayed-against circle keeps 60% of its hit (a fan server's), a stalagmite hurts up to his most, comes up on four in
 * five of its tiles; no prayer stops the freeze.
 */
class IcyBones(npc: DungeonMonster) : BossFight(npc) {
    /** The stalagmites standing. */
    val spikes = ArrayList<Scenery>()
    /** Tiles just risen on, and the tick they hurt whoever is on them. */
    private val hurting = ArrayList<Pair<Location, Int>>()
    val rising: List<Location> get() = hurting.map { it.first }
    /** His most, whatever he hits with. */
    val most = most(npc.definition.combatLevel)
    /** Whether his swing under way draws the circle that hits all beside him. */
    var circle = false; private set

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(CLUB), Bosses.gfx(CIRCLE)),
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(CLUB)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13628), Bosses.gfx(2594), null, Bosses.shot(2595)),
    ) {
        /** He closes in between his attacks, and shoots from where he has got to if one is due. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            val melee = CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            if (melee == InteractionType.STILL_INTERACT || npc.properties.combatPulse.getNextAttack() > getWorldTicks()) return melee
            return super.canSwing(entity, victim)
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val t = victim as? Player
            val what = pick(CIRCLES, PLAIN, SHOTS, SPIKES, FREEZES)
            if (what > 2 && t != null) {
                if (what == 4) freeze(t) else spikes(if (RandomFunction.random(3) == 0) passage(t.location) else square())
                npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
                npc.properties.combatPulse.setCombatFlags(t)
                return -1 // in a swing's place
            }
            next = attacks[minOf(what, 2)]
            return super.swing(entity, victim, state).also { circle = current === attacks[0] }
        }

        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            if (circle) for (p in party()) if (p != victim && inMelee(p)) {
                val hit = if (isAccurateImpact(npc, p, CombatStyle.MELEE)) CombatSwingHandler.rollHit(most) else 0
                p.impactHandler.handleImpact(npc, partial(p, hit.toDouble()).toInt(), CombatStyle.MELEE)
            }
        }
    }

    private fun partial(p: Player, hit: Double): Double {
        if (!p.hasProtectionPrayer(CombatStyle.MELEE) || hit <= 0) return hit
        sendMessage(p, "Your prayer offers only partial protection against the attack.")
        return hit * 0.6
    }

    /** The circle through prayer: the engine stops a prayed-against hit whole, so his own comes back to 60%. */
    override fun formatHit(state: BattleState, hit: Double): Double {
        val p = state.victim as? Player ?: return hit
        return if (circle && state.style == CombatStyle.MELEE && p.hasProtectionPrayer(CombatStyle.MELEE)) partial(p, state.estimatedHit.toDouble()) else hit
    }

    override fun tick(): Boolean {
        strike(getWorldTicks())
        return false
    }

    /** One of [weights] at random, by its place. */
    private fun pick(vararg weights: Int): Int {
        var r = RandomFunction.random(weights.sum())
        return weights.indexOfFirst { w -> (r < w).also { r -= w } }
    }

    private fun open(l: Location) = dungeon.map.roomAt(l) == npc.room && !RegionManager.isClipped(l)

    /** The square about him, two clear tiles from him, without its corners. */
    fun square(): List<Location> {
        val far = npc.size() + 2
        return (-2 until far).flatMap { listOf(it to -3, it to far, -3 to it, far to it) }.map { (dx, dy) -> npc.location.transform(dx, dy, 0) }.filter { open(it) }
    }

    /**
     * Two walls from him past [to], the way it is of him: along his sides for two tiles, then a tile further out and on to
     * the room's wall, or to whatever stands there.
     */
    fun passage(to: Location): List<Location> {
        val s = npc.size()
        // twice the way from his middle to it
        val x = 2 * (to.x - npc.location.x) - (s - 1); val y = 2 * (to.y - npc.location.y) - (s - 1)
        val d = if (abs(x) >= abs(y)) (if (x > 0) Direction.EAST else Direction.WEST) else if (y > 0) Direction.NORTH else Direction.SOUTH
        /** The tile [on] tiles ahead of his front row, [side] tiles from the first of its columns. */
        fun at(on: Int, side: Int): Location = npc.location.transform(
            if (d.stepX != 0) (if (d.stepX > 0) s - 1 + on else -on) else side,
            if (d.stepY != 0) (if (d.stepY > 0) s - 1 + on else -on) else side, 0)
        return listOf(-1 to -2, s to s + 1).flatMap { (near, out) ->
            (0..1).map { at(it, near) }.filter { open(it) } + generateSequence(2) { it + 1 }.map { at(it, out) }.takeWhile { open(it) }
        }
    }

    /** Stalagmites come up on four in five of [tiles], and sink [STAND] ticks later. */
    fun spikes(tiles: List<Location>) {
        animate(npc, Bosses.anim(13624))
        val up = tiles.filter { RandomFunction.random(5) != 0 }.map { Scenery(Dg.loc(STALAGMITE + RandomFunction.random(3)), it, 10, RandomFunction.random(4)) }
        up.forEach { SceneryBuilder.add(it) }
        spikes += up
        hurting += up.map { it.location to getWorldTicks() + 2 } // players step after monsters: a step taken as they rise is seen two ticks on
        runWorldTask(STAND) { for (sc in up) if (spikes.remove(sc)) SceneryBuilder.remove(sc) }
    }

    private fun strike(now: Int) {
        val due = hurting.filter { now >= it.second }.ifEmpty { return }
        hurting.removeAll(due)
        for (p in party()) if (due.any { it.first == p.location }) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(most), HitsplatType.NORMAL)
    }

    /** A ball of ice at [p], who is held where they stand but can still fight. */
    fun freeze(p: Player) {
        animate(npc, Bosses.anim(13631))
        npc.graphics(Bosses.gfx(2596))
        Projectile.create(npc, p, BIND, 41, 16, 30, 60).send()
        runWorldTask(2) {
            if (p !in party() || !npc.isActive || npc.skills.lifepoints <= 0) return@runWorldTask
            p.graphics(Bosses.gfx(2597))
            animate(p, Bosses.anim(13633))
            removeTimer<Frozen>(p) // a second holds for its own six ticks
            registerTimer(p, spawnTimer<Frozen>(FROZEN, false))
        }
    }

    override fun died() { spikes.forEach { SceneryBuilder.remove(it) }; spikes.clear(); hurting.clear() }

    companion object {
        const val STALAGMITE = 52285
        /** As long as 601's stalagmites take to rise, stand and sink. */
        const val STAND = 12
        /** As long as 601's ice, and its victim's pose, lasts. */
        const val FROZEN = 6
        private const val CLUB = 13636
        private const val CIRCLE = 2598
        /** The Bind spell's own shot, 530's: the video's. */
        private const val BIND = 178
        /** His 48 attacks in the video. */
        private const val CIRCLES = 23
        private const val PLAIN = 8
        private const val SHOTS = 4
        private const val SPIKES = 9
        private const val FREEZES = 4
        /** His max hits by combat level, ten times ours: the wiki's (2011-12), at 95 the video's 127; between and past them ours, on a straight line. */
        private val MOST = listOf(5 to 20, 95 to 130, 124 to 170, 188 to 267, 258 to 387)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = if (level > MOST.last().first) MOST.first() else MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt()
        }
    }
}

/**
 * Luminescent icefiend: a larger icefiend that holds its spot and strikes "with equal proficiency" by magic and ranged
 * (the smuggler's words), near or far. At three quarters, half and a quarter of its life points, and at its last one, it
 * encases itself in ice: no player can attack it and icicles fall where each of the party stood a tick ago. A hit of a
 * player's stops at each of those four (a video of 2010-11 at level 19, its 438 old life points taken in 110, 109, 109
 * and 109, then 1), and the ice closes on the next hit, a miss too (2012-01); what is no swing of a player's (a
 * familiar's, a burn, retribution) stops at none and starts none. Walking on, straight, dodges them; whoever stops, or
 * steps where a teammate was, is thrown down and struck each tick till up again. They pass prayer, stop below a tenth of
 * life points and never kill (wiki, 2010-04 to 2012-01).
 *
 * The times are the video's: ice for 18 ticks, icicles from the 6th, hurting from the 7th to the 17th, a fall of three.
 * Ours: that a fall is always three ticks, and an icicle's damage, a twentieth to three twentieths of the player's life
 * points (the nine seen in the video, 23 to 57 of about 390, and the wiki's 58 to 92, over ten).
 */
class Icefiend(npc: DungeonMonster) : BossFight(npc) {
    /** Its most by either style. */
    val most = most(npc.definition.combatLevel)

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13337), null, Bosses.gfx(2531), Bosses.shot(2530)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13352), null, Bosses.gfx(2528), Bosses.shot(2529)),
    ) {
        /** Anywhere in its room that a shot reaches: it does not follow. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? =
            if (dungeon.map.roomAt(victim.location) == npc.room && isProjectileClipped(entity, victim, false)) isAttackable(entity, victim)
            else InteractionType.NO_INTERACT
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        /** The same sound for both, as in Jagex's files of 2011 on; a spell of a monster's makes none by itself. */
        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            super.visualize(entity, victim, state)
            if (state?.style == CombatStyle.MAGIC) playGlobalAudio(entity.location, Sounds.ICEFIEND_ATTACK_531)
        }
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
    }

    /** The quarter of its life points the next ice closes at, 0 its last life point, -1 none left. */
    private var stage = 3
    private val floor: Int get() = if (stage < 0) 0 else maxOf(1, npc.skills.maximumLifepoints * stage / 4)
    /** A swing of a player's has landed since the last ice. */
    private var landed = false
    /** Ticks since the ice closed, or -1 out of it. */
    var block = -1; private set
    private var foe: Player? = null
    private val last = HashMap<Player, Location>()
    /** Whom an icicle threw down, and the tick of the ice they are up again. */
    private val down = HashMap<Player, Int>()
    fun isDown(p: Player) = p in down

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true)
        npc.properties.deathGfx = Bosses.gfx(2527)
    }

    override fun attackable(by: Entity, message: Boolean): Boolean {
        if (block < 0 || by !is Player) return true
        if (message) sendMessage(by, ENCASED)
        return false
    }

    override fun takes(hit: Int, state: BattleState?): Int =
        if (block < 0 && state?.attacker is Player) minOf(hit, maxOf(0, npc.skills.lifepoints - floor)) else hit

    override fun landed(by: Entity) { if (block < 0 && by is Player) landed = true }

    override fun tick(): Boolean {
        if (block < 0) {
            if (!landed) return false
            landed = false
            if (stage < 0 || npc.skills.lifepoints > floor) return false
            while (stage >= 0 && npc.skills.lifepoints <= floor) stage--
            encase()
            return true
        }
        stopFighting()
        if (++block >= ICE) { thaw(); return false }
        if (block >= FIRST - 1) icicles()
        return true
    }

    private fun encase() {
        block = 0
        foe = target()
        stopFighting()
        npc.properties.isRetaliating = false
        animate(npc, Bosses.anim(13338), true); npc.graphics(Bosses.gfx(2524))
        for (p in party()) {
            sendMessage(p, ENCASED)
            if (p.properties.combatPulse.getVictim() == npc) p.properties.combatPulse.stop()
        }
    }

    private fun thaw() {
        block = -1; last.clear(); down.clear()
        npc.properties.isRetaliating = true
        val party = party()
        (foe?.takeIf { it in party } ?: party.randomOrNull())?.let { npc.properties.combatPulse.setNextAttack(0); npc.attack(it) }
        foe = null
    }

    private fun icicles() {
        val party = party().filter { it.skills.lifepoints * 10 >= it.skills.maximumLifepoints }
        val falls = party.mapNotNull { last[it] }.toSet()
        falls.forEach { sendGraphics(Bosses.gfx(2525), it) }
        last.clear()
        for (p in party) {
            last[p] = p.location
            if (down[p]?.let { block >= it } == true) down -= p
            if (block <= FIRST) continue
            if (p !in down) { if (p.location in falls) fell(p) else continue }
            val hit = RandomFunction.random(maxOf(1, p.skills.maximumLifepoints / 20), maxOf(1, p.skills.maximumLifepoints * 3 / 20) + 1)
            p.impactHandler.manualHit(npc, minOf(hit, p.skills.lifepoints - 1), HitsplatType.NORMAL)
        }
    }

    /** Thrown down a tile on, away from the icefiend if there is room. */
    private fun fell(p: Player) {
        down[p] = block + DOWN
        p.walkingQueue.reset()
        val dx = (p.location.x - npc.centerLocation.x).sign; val dy = (p.location.y - npc.centerLocation.y).sign
        val at = (listOf(dx to dy, dx to 0, 0 to dy) + listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).shuffled()).filter { it != 0 to 0 }
            .map { (x, y) -> p.location.transform(x, y, 0) }
            .firstOrNull { Bosses.gap(npc, it) > 0 && dungeon.map.roomAt(it) == npc.room && !Bosses.blocked(it) }
        p.lock(DOWN)
        if (at != null) forceMove(p, p.location, at, 0, 30, null, FALL)
        animate(p, FALL, true)
    }

    override fun died() { last.clear(); down.clear() }

    companion object {
        const val ENCASED = "The Luminescent ice fiend is encased in ice and cannot be harmed!"
        /** A player thrown on their back and getting up, 530's own. */
        const val FALL = 10070
        private const val ICE = 18
        private const val FIRST = 6
        private const val DOWN = 3
        /** Its max hits the wiki has (2010-12), by combat level, over ten; between and past them ours, on a straight line. */
        private val MOST = listOf(3 to 15, 40 to 49, 95 to 111, 124 to 193, 197 to 300)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = if (level > MOST.last().first) 0 to 0 else MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt()
        }
    }
}

/**
 * Plane-freezer Lakhrahnaz, by the wiki's pages of 2010 to 2012, Tip.It's and RSBandB's guides, Jagex's files and a video of
 * him at level 262 before the Evolution of Combat ("the video"). His common attack is a blue orb, ranged, at one player near
 * or far; now and then he spins and throws spikes of ice at everyone in the room, magic; and his melee is a shove, his main eye
 * turning red: once in 15 to 20 seconds (wiki, 2011-04, after the cooldown of 15 March 2011) whoever is beside him goes a
 * tile straight away from him, and the ice carries them on until a wall, a pillar, he or snow stops them. Everyone beside him
 * goes at once (the video; the pages speak of "the player"). Snow is firm footing, where he cannot push you (wiki, 2010-08):
 * 601's map has it at the entrance, at the exit and in the four corners, and nowhere else. A protection prayer stops the
 * damage of its style, not the push. He hits often, but not hard, and hardly feels magic or ranged (wiki; 601's stats and bonuses).
 * He moves away from who comes near, the more the less life he has; a corner, a pillar or bodies in his way hold him. When the
 * room empties he goes back to its entrance and waits there, and stays a little after they return (wiki, 2010-08). His ice
 * stays when he dies (three live game bots of 2011-12), so his drop lies on the exit's snow.
 * Ours: spikes one attack in six (the video shows some five orbs to one); how often he backs off, one time in eight at full life
 * to one in two near death, for one to three tiles; ten seconds of waiting; the exit's snow for his drop; his most between the
 * levels known.
 */
class Lakhrahnaz(npc: DungeonMonster) : BossFight(npc) {
    /** His most, whatever he hits with. */
    val most = most(npc.definition.combatLevel)
    private var shoveAt = 0
    /** Tiles still to go of his backing off. */
    private var backing = 0
    /** Whether anyone has been in his room, whether it is empty again, and until when he keeps to its entrance. */
    private var met = false
    private var left = false
    private var waitTill = 0

    override val handler = object : MultiSwingHandler(
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13775), Bosses.gfx(2574), Bosses.gfx(2576), Bosses.shot(2575)),
    ) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        // a swing refused (-1) leaves the fight's pulse to come again next tick: the special takes its place and its ticks
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            if (!special()) return super.swing(entity, victim, state)
            npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
            npc.properties.combatPulse.setCombatFlags(victim)
            return -1
        }
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        if (party().isEmpty()) {
            if (met) { left = true; backing = 0; goHome() }
            return met
        }
        met = true
        if (left) { left = false; waitTill = now + WAIT }
        if (backing > 0) { backing--; if (!backOff()) backing = 0 }
        return false
    }

    /** His shove or his spikes in place of an orb, if it is time for one: whether he did either. */
    private fun special(): Boolean {
        val now = getWorldTicks()
        // a fight's pulse runs before his tick: his first swing at who comes back is thrown before the wait is counted
        if (!left && now >= waitTill && RandomFunction.random(backsIn()) == 0 && party().any { Bosses.gap(npc, it.location) <= 2 }) backing = (1..3).random()
        if (now >= shoveAt && party().any { canPush(it) }) { shoveAt = now + SHOVE.random(); shove() }
        else if (RandomFunction.random(SPIKES_IN) == 0) volley()
        else return false
        return true
    }

    private fun hit(p: Player, style: CombatStyle) {
        val hit = if (style.swingHandler.isAccurateImpact(npc, p, style) && !p.hasProtectionPrayer(style)) CombatSwingHandler.rollHit(most) else 0
        p.impactHandler.handleImpact(npc, hit, style)
    }

    /** He spins, and a spike of ice flies at each of the party. */
    fun volley() {
        animate(npc, Bosses.anim(13779))
        for (p in party()) Projectile.create(npc, p, Dg.spot(2577), 41, 16, 41, 71).send()
        runWorldTask(2) {
            if (npc.isActive && npc.skills.lifepoints > 0) for (p in party()) { p.graphics(Bosses.gfx(2578)); hit(p, CombatStyle.MAGIC) }
        }
    }

    /** His eye turns red, and a tick later whoever is beside him is hit and thrown back. */
    fun shove() {
        animate(npc, Bosses.anim(13770))
        runWorldTask(1) {
            if (npc.isActive && npc.skills.lifepoints > 0) for (p in party().filter { canPush(it) }) { push(p); hit(p, CombatStyle.MELEE) }
        }
    }

    /** The way straight from him to [l]: none of either axis where it is level with him. */
    fun away(l: Location): Pair<Int, Int> {
        val n = npc.location; val s = npc.size()
        fun of(v: Int, lo: Int) = if (v < lo) -1 else if (v >= lo + s) 1 else 0
        return of(l.x, n.x) to of(l.y, n.y)
    }

    /** Whether his shove moves [p]: beside him, on ice and with somewhere to go. */
    fun canPush(p: Player): Boolean {
        val l = p.location
        if (Bosses.gap(npc, l) != 1 || snow(l) || IceSlide.sliding(p)) return false
        val (dx, dy) = away(l)
        return slide(l, dx, dy) != l
    }

    private fun push(p: Player) {
        val from = p.location
        val (dx, dy) = away(from)
        p.pulseManager.clear()
        p.walkingQueue.reset(true)
        if (!step(p, from, from.transform(dx, dy, 0))) return
        val end = slide(from, dx, dy)
        p.walkingQueue.addPath(end.x, end.y)
    }

    private fun backsIn(): Int = 2 + 6 * npc.skills.lifepoints / npc.skills.maximumLifepoints.coerceAtLeast(1)

    /** A tile further from whoever is nearest him, if there is one free: false where he is held. */
    fun backOff(): Boolean {
        val from = party().minByOrNull { Bosses.gap(npc, it.location) } ?: return false
        val (ax, ay) = away(from.location)
        val others = (RegionManager.getLocalEntities(npc.location, 5)).filter { it !== npc && it.isActive }
        val s = npc.size()
        fun footing(l: Location) = (0 until s).flatMap { x -> (0 until s).map { y -> l.transform(x, y, 0) } }
        fun free(l: Location) = footing(l).all { f -> inside(f) && RegionManager.getClippingFlag(f) and SOLID == 0 && others.none { Bosses.gap(it, f) == 0 } }
        val at = listOf(-ax to -ay, -ax to 0, 0 to -ay, -ax to 1, -ax to -1, 1 to -ay, -1 to -ay).distinct()
            .filter { (x, y) -> (x != 0 || y != 0) && !(ax != 0 && x == ax) && !(ay != 0 && y == ay) }
            .map { (x, y) -> npc.location.transform(x, y, 0) }
            .firstOrNull { to ->
                val dx = to.x - npc.location.x; val dy = to.y - npc.location.y
                free(to) && (dx == 0 || dy == 0 || free(npc.location.transform(dx, 0, 0)) && free(npc.location.transform(0, dy, 0))) &&
                    centreGap(to, from.location) > centreGap(npc.location, from.location)
            } ?: return false
        npc.walkingQueue.reset()
        npc.walkingQueue.addPath(at.x, at.y)
        return true
    }
    /** Twice the distance from his middle, standing at [at], to [l], squared. */
    private fun centreGap(at: Location, l: Location): Int {
        val x = 2 * at.x + npc.size() - 1 - 2 * l.x; val y = 2 * at.y + npc.size() - 1 - 2 * l.y
        return x * x + y * y
    }

    /** Where he waits: before the snow of his room's entrance. */
    fun door(): Location {
        val (x, y) = DungeonMap.turnSized(7, 2, npc.size(), npc.size(), dungeon.plan.getValue(npc.room).turns)
        return dungeon.map.roomBase(npc.room).transform(x, y, 0)
    }

    private fun goHome() { if (npc.location != door() && !npc.walkingQueue.isMoving) forceWalk(npc, door(), "smart") }

    private val snows by lazy { SNOW.map { (x, y) -> dungeon.map.tile(npc.room, x, y) }.toSet() }
    /** Whether [l] is snow, which is not ice. */
    fun snow(l: Location): Boolean = l in snows

    private fun inside(l: Location): Boolean {
        val base = dungeon.map.roomBase(npc.room)
        return l.x - base.x in 1..14 && l.y - base.y in 1..14
    }

    /** Where a slide from [from] on [dx], [dy] ends: on until the room's edge, something solid or its corner, him or snow. */
    fun slide(from: Location, dx: Int, dy: Int): Location {
        if (dx == 0 && dy == 0) return from
        val way = Direction.getDirection(dx, dy)
        val stands = npc.isActive && npc.skills.lifepoints > 0
        var at = from
        while (true) {
            val next = at.transform(dx, dy, 0)
            // as a step goes, wall by wall and past no solid corner: the tiles along his walls are ice too ([Bosses.blocked] has them shut)
            if (!inside(next) || !way.canMoveFrom(at.z, at.x, at.y, RegionManager::getClippingFlag) || stands && Bosses.gap(npc, next) == 0) return at
            at = next
            if (snow(at)) return at
        }
    }

    /** [p] steps from [from] to [to]: within his room the step becomes a slide (IceSlide), he alive or dead. */
    fun step(p: Player, from: Location, to: Location): Boolean {
        if (dungeon.map.roomAt(from) != npc.room || dungeon.map.roomAt(to) != npc.room) return true
        return IceSlide.step(p, from, to, { dx, dy -> slide(from, dx, dy) }, SLIDING)
    }

    override fun dropsAt(l: Location): Location = dungeon.map.tile(npc.room, 7, 14)

    companion object {
        /** The room's snow, unturned: 601's map, locs 49331 to 49334. */
        val SNOW = setOf(7 to 1, 8 to 1, 7 to 14, 8 to 14, 1 to 1, 1 to 14, 14 to 1, 14 to 14)
        /** The arms-out stance of a player on ice (530's own, as the video has it). */
        private const val SLIDING = 1429
        /** Clipping flags of a tile nothing may stand on, walls along its sides aside. */
        private const val SOLID = 0x12c0100
        private val SHOVE = 25..33
        private const val SPIKES_IN = 6
        private const val WAIT = 17
        /** His max hits the wiki has, by combat level, over ten; between and past them ours, on a straight line. */
        private val MOST = listOf(5 to 20, 104 to 87, 174 to 147, 203 to 172, 262 to 254)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = if (level > MOST.last().first) MOST[1] else MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt().coerceAtLeast(1)
        }
    }
}

/**
 * To'Kash the Bloodchiller, by the wiki's pages of 2010 to 2012, the Smuggler's words, Tip.It's guides, Jagex's own files and a
 * video of a player alone against him at level 127 before the Evolution of Combat ("the video"). He walks up to whoever he
 * fights and claws them, or throws ice at them, from afar and now and then from beside; prayer softens both and stops
 * neither. Every 30 seconds, fought or not (wiki, 2010-04 and 2011-10; the video), he says "Sleep now, in the bitter
 * cold...", three ticks later "DEEP FREEZE!", and two more on everyone in his room is ice: they can eat, but neither move nor
 * attack. His next blow at one of them breaks the ice and hurts twice, by the ice, which nothing blocks, and by the blow;
 * whoever is out may free a teammate, unharmed. 16 ticks after that cry he shouts "I will shatter your soul!" and the ice
 * about whoever is still in it breaks on them, as hard as at his blow. He swings on through all of it.
 * Ours: prayer takes half off (Tip.It's "only partially reduce"; half is the wiki's of 2021), a throw from beside one time in
 * six (the video's 3 of 17), five ticks between swings two times in three and else four (the video; the files say four, the
 * wiki "varies"), ice hurts half his most to all of it (the video's 73 and 97 of 115), he turns to another of a party every
 * 30 to 60 ticks ("after some time"), and his most between and past the levels known.
 */
class ToKash(npc: DungeonMonster) : BossFight(npc) {
    /** His most, by either attack. */
    val most = most(npc.definition.combatLevel)

    /** A player's ice: since when, and the block a teammate clicks. */
    private class Ice(val since: Int) { var block: NPC? = null; var formed = false }
    private val ice = LinkedHashMap<Player, Ice>()
    fun frozen(p: Player) = p in ice
    /** The ice about [p] that a teammate can break, or null. */
    fun block(p: Player): NPC? = ice[p]?.block

    /** Where he is in his 50 ticks, below 0 before the first. */
    private var beat = -FIRST.random()
    private var turnAt = 0

    override val handler = object : MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13605)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13604), null, Bosses.gfx(2547), Bosses.shot(2546)),
    ) {
        /** He closes in between his attacks, and throws from where he has got to if one is due. */
        override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
            val melee = CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
            if (melee == InteractionType.STILL_INTERACT || npc.properties.combatPulse.getNextAttack() > getWorldTicks()) return melee
            return super.canSwing(entity, victim)
        }

        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)

        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            (victim as? Player)?.let { if (it in ice) shatter(it) }
            npc.properties.attackSpeed = if (RandomFunction.random(3) == 0) 4 else 5
            next = attacks[if (RandomFunction.random(THROW_IN) == 0) 1 else 0] // a claw out of reach is a throw
            return super.swing(entity, victim, state)
        }
    }

    /** The engine stops a prayed-against hit whole: half of his comes back. */
    override fun formatHit(state: BattleState, hit: Double): Double {
        val p = state.victim as? Player ?: return hit
        return if (state.style?.let { p.hasProtectionPrayer(it) } == true) state.estimatedHit * 0.5 else hit
    }

    override fun attackable(by: Entity, message: Boolean): Boolean {
        if (by !in ice) return true
        if (message && by is Player) sendMessage(by, "You're stunned.")
        return false
    }

    override fun tick(): Boolean {
        val now = getWorldTicks(); val party = party()
        for ((p, i) in ice.toList()) if (p !in party) thaw(p) else if (!i.formed && now >= i.since + GROWS) form(p, i)
        when (beat++.mod(CYCLE).takeIf { beat > 0 }) {
            0 -> sendChat(npc, "Sleep now, in the bitter cold...")
            CALL -> {
                sendChat(npc, "DEEP FREEZE!")
                animate(npc, Bosses.anim(13278), true); npc.graphics(Bosses.gfx(2544))
                val pulse = npc.properties.combatPulse
                pulse.setNextAttack(maxOf(pulse.getNextAttack() - now, REST.random()))
            }
            CALL + 2 -> party.forEach { freeze(it) }
            CALL + 16 -> {
                sendChat(npc, "I will shatter your soul!")
                animate(npc, Bosses.anim(13283), true); npc.graphics(Bosses.gfx(2549))
                ice.keys.toList().forEach { shatter(it) }
            }
        }
        if (now >= turnAt && ice.isEmpty()) { // he turns from nobody's ice
            if (turnAt > 0 && target() != null) party.filter { it != target() }.randomOrNull()?.let { npc.properties.combatPulse.attack(it) }
            turnAt = now + TURN.random()
        }
        return false
    }

    /** Ice grows about [p], who can no longer move or attack. */
    fun freeze(p: Player) {
        if (p in ice) return
        ice[p] = Ice(getWorldTicks())
        p.walkingQueue.reset(); p.pulseManager.clear(); p.properties.combatPulse.stop()
        p.locks.lockMovement(HELD); p.locks.lockTeleport(HELD)
        p.graphics(Bosses.gfx(2545))
        sendMessage(p, "You've been frozen solid!")
    }

    /** The ice is whole: [p] is a block of it, and in a party one the others can click stands on the same tile. */
    private fun form(p: Player, i: Ice) {
        i.formed = true
        val id = Dg.npc(FROZEN_ADVENTURER)
        p.faceLocation(npc.centerLocation)
        p.appearance.transformNPC(id); p.appearance.sync()
        if (dungeon.players.size > 1) i.block = NPC(id, p.location).also { it.isWalks = false; it.isNeverWalks = true; it.init(); it.faceLocation(npc.centerLocation) }
    }

    /** [by] breaks the ice of [block]: nobody is hurt. */
    fun free(by: Player, block: NPC) {
        if (by in ice) return
        val p = ice.entries.firstOrNull { it.value.block === block }?.key ?: return
        thaw(p)
        sendMessage(p, "${by.username} breaks the ice around you.")
    }

    private fun thaw(p: Player) {
        val i = ice.remove(p) ?: return
        i.block?.clear()
        if (i.formed) { p.appearance.transformNPC(-1); p.appearance.sync() }
        p.locks.unlockTeleport()
        if (p.skills.lifepoints > 0) { p.locks.unlockMovement(); p.graphics(Bosses.gfx(2548)) } // the dead are held by their death
    }

    /** The ice about [p] breaks on them. */
    private fun shatter(p: Player) {
        thaw(p)
        sendMessage(p, "The ice encasing you shatters violently.")
        p.impactHandler.manualHit(npc, RandomFunction.random((most + 1) / 2, most + 1), HitsplatType.NORMAL)
    }

    override fun left(p: Player) = thaw(p)
    override fun dying() { sendChat(npc, "RAAAAAAARGH!"); ice.keys.toList().forEach { thaw(it) } }

    companion object {
        /** 601's block of ice with someone in it; its twin 10023, for a woman, looks the same. */
        const val FROZEN_ADVENTURER = 10022
        const val CYCLE = 50
        /** From "Sleep now" to "DEEP FREEZE!". */
        private const val CALL = 3
        /** How long the ice takes to grow. */
        private const val GROWS = 2
        /** Longer than he ever leaves anyone in it. */
        private const val HELD = 20
        private const val THROW_IN = 6
        private val REST = 2..6
        private val FIRST = 10..40
        private val TURN = 30..60
        /** His max hits the wiki has (2011-06), by combat level, over ten; the first Lakhrahnaz's, between and past them ours, on a straight line. */
        private val MOST = listOf(5 to 20, 104 to 94, 127 to 115, 159 to 203, 188 to 260)
        fun most(level: Int): Int {
            val i = (1 until MOST.size - 1).firstOrNull { level <= MOST[it].first } ?: (MOST.size - 1)
            val (l0, h0) = if (level > MOST.last().first) MOST.first() else MOST[i - 1]
            val (l1, h1) = MOST[i]
            return ((h0 + (h1 - h0) * (level - l0) / (l1 - l0).toDouble()) / 10).roundToInt()
        }
    }
}
