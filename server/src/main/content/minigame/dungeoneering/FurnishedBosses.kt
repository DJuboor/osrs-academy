package content.minigame.dungeoneering

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import kotlin.math.abs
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
 * Rammernaut (wiki): hits hard in melee; shouts "CHARGE!!!" and runs at a player, knocking whoever he reaches back six
 * squares and stunning them for five seconds with their prayers off for about ten, and lowering their Defence by one
 * with his next blow; run into a wall and he says "Oooof!" and stands dazed. Ours (the fan server's): a charge every
 * 18 to 30 ticks he fights, two tiles a tick; whoever he reaches takes up to 60% of their life points; the daze lasts
 * six ticks.
 */
class Rammernaut(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13701)))
    val noPrayer = HashMap<Player, Int>()
    /** Who he charges and the way he runs, while he does. */
    var charging: Player? = null; private set
    private var dx = 0; private var dy = 0
    var dazedUntil = 0; private set
    private var drainNext: Player? = null
    /** Whom he has reached, and whether he has run into a wall (the Daemonheim task "Nice to meet you, Wall"). */
    private val charged = HashSet<Player>()
    private var stunnedHimself = false

    override fun tick(): Boolean {
        FurnishedBosses.keepPrayersOff(noPrayer)
        if (getWorldTicks() < dazedUntil) { stopFighting(); return true }
        val t = charging
        if (t != null) { step(t); return true }
        val v = target() ?: return false
        if (drainNext == v && inMelee(v)) { drainNext = null; v.skills.updateLevel(Skills.DEFENCE, -1, 0) }
        if (specialDue(18..30)) charge(v)
        return charging != null
    }

    /** Shouts and starts his run at [p]. */
    fun charge(p: Player) {
        npc.sendChat("CHAAAAAARGE!")
        stopFighting()
        charging = p
        val c = npc.centerLocation
        dx = (p.location.x - c.x).sign; dy = (p.location.y - c.y).sign
        if (dx == 0 && dy == 0) dx = 1
    }

    /** Two tiles a tick along his line, until he reaches [t] or a wall. */
    private fun step(t: Player) {
        if (Bosses.gap(npc, t.location) <= 1) { hit(t); return }
        val s = npc.size()
        fun clear(l: Location) = (0 until s).all { i -> (0 until s).all { j -> l.transform(i, j, 0).let { dungeon.map.roomAt(it) == npc.room && RegionManager.getClippingFlag(it) == 0 } } }
        val one = npc.location.transform(dx, dy, 0)
        if (!clear(one)) { crash(); return }
        val two = one.transform(dx, dy, 0)
        val to = if (clear(two)) two else one
        npc.walkingQueue.reset()
        npc.walkingQueue.setRunning(true)
        npc.walkingQueue.addPath(to.x, to.y)
    }

    private fun hit(t: Player) {
        charging = null
        charged += t
        animate(npc, Bosses.anim(13698))
        t.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, t.skills.maximumLifepoints * 6 / 10)), HitsplatType.NORMAL)
        stun(t, 8, false)
        sendMessage(t, "You've been stunned.")
        if (t.prayer.active.isNotEmpty()) sendMessage(t, "Your prayers have been disabled.")
        noPrayer[t] = getWorldTicks() + 16
        drainNext = t
        var to = t.location
        repeat(6) {
            val n = to.transform(dx, dy, 0)
            if (dungeon.map.roomAt(n) != npc.room || RegionManager.getClippingFlag(n) != 0) return@repeat
            to = n
        }
        if (to != t.location) forceMove(t, t.location, to, 0, 30)
    }

    private fun crash() {
        charging = null
        animate(npc, Bosses.anim(13707))
        npc.sendChat("Oooof!!")
        dazedUntil = getWorldTicks() + 6
        stunnedHimself = true
    }

    override fun died() {
        party().filter { stunnedHimself || it !in charged }.forEach { DaemonheimTasks.complete(it, DaemonheimTasks.Task.NICE_TO_MEET_YOU_WALL) }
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
