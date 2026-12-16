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
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import kotlin.math.abs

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
 * The bulwark beast (wiki): stone armour stops melee and ranged until a pickaxe breaks it (one lies in a rock in the
 * room's corner); magic goes through. It swings melee at one and throws rocks and sparks at all; whoever runs under it
 * is stomped, through prayer; sparks drain the prayer of those it is not fighting who pray against magic. 601 gives it
 * two forms a level, armoured and bare. Ours (the fan server's): the armour takes 50 points, a pickaxe chips 1 to 5 a
 * hit; a volley every 8 to 14 ticks it fights; a spark drains 10 prayer points.
 */
class BulwarkBeast(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13001)))
    var armour = ARMOUR; private set

    override fun spawned() {
        // the armoured form is the first of each pair
        val first = Dg.npc(FIRST)
        if ((npc.id - first) % 2 != 0) npc.transform(npc.id - 1)
    }

    override fun hit(state: BattleState) {
        if (armour <= 0 || state.style == CombatStyle.MAGIC) return
        state.neutralizeHits()
        val p = state.attacker as? Player ?: return
        if (state.style != CombatStyle.MELEE || p.equipment[3]?.name?.lowercase()?.endsWith("pickaxe") != true) {
            sendMessage(p, "The beast's armour is too hard to damage like that.")
            return
        }
        chip(p, RandomFunction.random(1, 6))
    }

    /** [p]'s pickaxe takes [n] from the armour; at none the beast stands bare. */
    fun chip(p: Player, n: Int) {
        armour = (armour - n).coerceAtLeast(0)
        if (armour > 0) { sendMessage(p, "Your pickaxe chips away at the beast's armour plates."); return }
        sendMessage(p, "Your pickaxe finally breaks through the heavy armour plates.")
        npc.transformWithHpCarryover(npc.id + 1)
    }

    override fun tick(): Boolean {
        for (p in party()) if (Bosses.gap(npc, p.location) == 0 && getWorldTicks() % 4 == 0) stomp(p)
        if (!specialDue(8..14)) return false
        if (RandomFunction.random(2) == 0) rocks() else sparks()
        return false
    }

    fun stomp(p: Player) {
        animate(npc, Bosses.anim(13007))
        p.graphics(Bosses.gfx(2400))
        p.impactHandler.manualHit(npc, 1 + RandomFunction.random(max(CombatStyle.MELEE, p) * 7 / 10 + 1), HitsplatType.NORMAL)
    }

    fun rocks() {
        animate(npc, Bosses.anim(13006)); npc.graphics(Bosses.gfx(2394))
        for (p in party()) {
            Projectile.create(npc, p, Dg.spot(2395), 35, 30, 41, 81).send()
            runWorldTask(1) { p.graphics(Bosses.gfx(2396)) }
            AbandonedBosses.strike(this, p, CombatStyle.RANGE, max(CombatStyle.RANGE, p))
        }
    }

    fun sparks() {
        animate(npc, Bosses.anim(13004)); npc.graphics(Bosses.gfx(2397))
        val t = target()
        for (p in party()) {
            AbandonedBosses.strike(this, p, CombatStyle.MAGIC, max(CombatStyle.MAGIC, p))
            if (p != t && p.hasProtectionPrayer(CombatStyle.MAGIC)) p.skills.decrementPrayerPoints(10.0)
        }
    }

    companion object {
        const val FIRST = 10073
        const val ARMOUR = 50
        /** The rock in the room's corner a pickaxe is taken from, and the rock without it. */
        const val ROCK = 49295
        const val ROCK_EMPTY = 49296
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
 * The unholy cursebearer (wiki): melee and magic at one or all; while you fight him an undead rot eats at every combat
 * stat, prayer no help, until the unholy fonts by the far wall cleanse it, which they do only once the rot has worked
 * a while ("notified by the chatbox"), healing him an eighth of his life points each time. Ours (the fan server's):
 * the rot works every 12 ticks in his room, taking 1 to 5 from each combat stat and 2 life points a time it has worked
 * (a tenth of yours at most); the fonts cleanse from its sixth time.
 */
class Cursebearer(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13169)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13175), null, null, Projectile.create(null as core.game.node.entity.Entity?, null, 88, 50, 30, 41, 40)),
    )
    /** How many times the rot has worked on each player. */
    val rot = HashMap<Player, Int>()
    private var nextRot = -1

    override fun tick(): Boolean {
        val party = party()
        rot.keys.retainAll(party.toSet())
        if (!npc.inCombat() && rot.isEmpty()) return false
        val now = getWorldTicks()
        if (nextRot < 0) nextRot = now
        if (now >= nextRot) { nextRot = now + 12; party.forEach { rotOn(it) } }
        if (specialDue(10..16)) volley()
        return false
    }

    fun rotOn(p: Player) {
        val n = (rot[p] ?: 0) + 1
        rot[p] = n
        if (n == 1) sendMessage(p, "An undead rot starts to work at your body.")
        for (s in AbandonedBosses.COMBAT) p.skills.updateLevel(s, -RandomFunction.random(1, 6), 0)
        p.graphics(Bosses.gfx(2440))
        p.impactHandler.manualHit(npc, minOf(2 * n, maxOf(1, p.skills.maximumLifepoints / 10)), HitsplatType.NORMAL)
        if (n == 6) sendMessage(p, "The undead rot can now be cleansed by the unholy font.")
    }

    fun volley() {
        animate(npc, Bosses.anim(13176)); npc.graphics(Bosses.gfx(2441))
        for (p in party()) AbandonedBosses.strike(this, p, CombatStyle.MAGIC, max(CombatStyle.MAGIC, p) * 6 / 10)
    }

    /** [p] drinks from an unholy font: cleansed once the rot has worked six times, healing him an eighth. */
    fun font(p: Player) {
        if ((rot[p] ?: 0) < 6) { sendMessage(p, "The font's waters do nothing for you yet."); return }
        for (s in AbandonedBosses.COMBAT) p.skills.setLevel(s, maxOf(p.skills.getLevel(s), p.skills.getStaticLevel(s)))
        rot[p] = 0
        heal(npc, npc.skills.maximumLifepoints / 8)
        sendMessage(p, "You feel the undead rot leave your body; the skeletal archmage draws on the font too.")
    }

    companion object { const val FONT = 49297 }
}

/**
 * Shadow-forger Ihlakhizan (wiki): hangs over a pit by four tentacles round the room's pillars and never moves. Its
 * melee sweeps all beside it (the one attack prayer blocks whole); an orange beam at one goes through prayer; green
 * acid falls on the floor about it; it glows (said in chat) and flashes for about 80% of your life points, halving your
 * stats, unless you are behind a pillar; one hiding there too long is hit by a shadow. Ours (the fan server's): a
 * special at one in four of its swings, acid one time in three (ten tiles, two ticks to land), else the flash three
 * ticks after the glow, 1 to 74% of your life points; the shadow takes up to a tenth, once a swing.
 */
class Ihlakhizan(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13029)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(13025), Bosses.gfx(2375), Bosses.gfx(2377), Bosses.shot(2376)),
    )
    var flashAt = -1; private set
    private val shadowed = HashSet<Player>()

    override fun spawned() { npc.isWalks = false; npc.isNeverWalks = true }

    /** The room's pillars' tiles. */
    val pillars: Set<Location> by lazy {
        val id = Dg.loc(PILLAR, dungeon.theme); val b = dungeon.map.roomBase(npc.room)
        // every tile a pillar covers
        (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.x + x, b.y + y, 0, id)?.takeIf { it.location == b.transform(x, y, 0) } } }
            .flatMap { s -> (0 until maxOf(1, s.definition.sizeX)).flatMap { dx -> (0 until maxOf(1, s.definition.sizeY)).map { dy -> s.location.transform(dx, dy, 0) } } }.toSet()
    }

    /** Whether a pillar stands between it and [p]: on the line from its middle to them. */
    fun hidden(p: Player): Boolean = hidden(p.location)

    fun hidden(l: Location): Boolean {
        val c = npc.centerLocation
        val n = maxOf(abs(l.x - c.x), abs(l.y - c.y))
        return (1 until n).any { i -> Location(c.x + (l.x - c.x) * i / n, c.y + (l.y - c.y) * i / n, 0) in pillars }
    }

    override fun formatHit(state: BattleState, hit: Double): Double {
        // the beam goes through prayer
        val p = state.victim as? Player ?: return hit
        return if (state.style == CombatStyle.MAGIC && p.hasProtectionPrayer(CombatStyle.MAGIC)) state.estimatedHit.toDouble() else hit
    }

    override fun tick(): Boolean {
        if (flashAt >= 0) {
            if (getWorldTicks() >= flashAt) flash()
            return true
        }
        for (p in party()) if (hidden(p) && p !in shadowed) {
            shadowed += p
            p.graphics(Bosses.gfx(2378))
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, p.skills.maximumLifepoints / 10)), HitsplatType.NORMAL)
        }
        if (!specialDue(12..20)) return false
        shadowed.clear()
        if (RandomFunction.random(3) == 0) acid() else glow()
        return false
    }

    fun acid() {
        animate(npc, Bosses.anim(13019)); npc.graphics(Bosses.gfx(2370))
        val b = dungeon.map.roomBase(npc.room)
        val tiles = (0 until 10).map { b.transform(2 + RandomFunction.random(12), 2 + RandomFunction.random(12), 0) }.filter { Bosses.gap(npc, it) > 0 }
        for (t in tiles) Projectile.create(npc.centerLocation, t, Dg.spot(2371), 120, 30, 41, 71, 16, 0).send()
        runTask(npc, 2) {
            for (t in tiles) sendGraphics(Bosses.gfx(2374), t)
            for (p in party()) if (p.location in tiles) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(max(CombatStyle.RANGE, p)), HitsplatType.NORMAL)
        }
    }

    fun glow() {
        npc.graphics(Bosses.gfx(2600))
        party().forEach { sendMessage(it, "The shadow-forger starts to glow.") }
        stopFighting()
        flashAt = getWorldTicks() + 3
    }

    fun flash() {
        flashAt = -1
        animate(npc, Bosses.anim(13016))
        for (p in party()) {
            if (hidden(p)) continue
            p.impactHandler.manualHit(npc, 1 + RandomFunction.random(p.skills.maximumLifepoints * 74 / 100), HitsplatType.NORMAL)
            for (s in AbandonedBosses.COMBAT + Skills.PRAYER) p.skills.drainLevel(s, 0.5, 0.5)
            sendMessage(p, "You are caught in a blinding explosion!")
        }
    }

    companion object { const val PILLAR = 51110 }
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
 * The skeletal horde (wiki, its page and the divine skinweaver's): skeletons pour out of the room's tunnels while the
 * divine skinweaver heals whoever stands on her platform, the nearer the more; after every three skeletons killed she
 * calls for a tunnel to be blocked, and blocking one before then shocks you for 100-300 (a fifth of your life points,
 * the fan server's); once every tunnel is blocked and every skeleton dead, talk to her and the ladder out stands. The
 * skeletons have half their life points. Ours (the fan server's): a skeleton every 20 ticks, twenty at most, of a
 * random style four fifths the floor's level; she heals every four ticks the nearest hurt player within three tiles, up
 * to 35% of their life points.
 */
class SkeletalHorde(npc: DungeonMonster) : BossFight(npc) {
    val skeletons = ArrayList<DungeonMonster>()
    var killed = 0; private set
    var callForBlock = false; private set
    var blocked = 0; private set
    private var spawnAt = 0
    private var healAt = 0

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

    val done: Boolean get() = blocked >= TUNNEL_COUNT && skeletons.none { it.isActive && it.skills.lifepoints > 0 }

    override fun tick(): Boolean {
        val gone = skeletons.filter { !it.isActive || it.skills.lifepoints <= 0 }
        skeletons.removeAll(gone)
        if (blocked < TUNNEL_COUNT) for (g in gone) if (++killed % 3 == 0 && !callForBlock) {
            callForBlock = true
            val line = CALLS.random()
            npc.sendChat(line); party().forEach { sendMessage(it, "Divine skinweaver: $line") }
        }
        val party = party()
        if (party.isEmpty()) return true
        val now = getWorldTicks()
        if (blocked < TUNNEL_COUNT && skeletons.size < 20 && now >= spawnAt) { spawnAt = now + 20; spawnSkeleton() }
        if (now >= healAt) healNearest(party)
        return true
    }

    /** A skeleton out of one of the open tunnels, on the free tile nearest it; null if none could come. */
    fun spawnSkeleton(): DungeonMonster? {
        val t = tunnels().randomOrNull() ?: return null
        val at = (-2..2).flatMap { dx -> (-2..2).map { dy -> t.location.transform(dx, dy, 0) } }
            .filter { dungeon.map.roomAt(it) == npc.room && RegionManager.getClippingFlag(it) == 0 }
            .minByOrNull { it.getDistance(t.location) } ?: return null
        val pool = listOf(10629..10669, 10670..10681, 10682..10693).random().map { Dg.npc(it) }
        val level = dungeon.monsterLevel * 4 / 5
        val id = pool.map { it to (core.cache.def.impl.NPCDefinition.forId(it)?.combatLevel ?: 0) }.filter { it.second > 0 }
            .let { l -> (l.filter { it.second <= level }.maxByOrNull { it.second } ?: l.minByOrNull { it.second })?.first } ?: return null
        val s = DungeonMonster(id, at, dungeon, npc.room).also { it.init() }
        s.skills.lifepoints = maxOf(1, s.skills.maximumLifepoints / 2)
        skeletons += s
        return s
    }

    private fun healNearest(party: List<Player>) {
        val p = party.filter { it.skills.lifepoints < it.skills.maximumLifepoints && it.location != npc.location }
            .minByOrNull { it.location.getDistance(npc.location) } ?: return
        val d = maxOf(abs(p.location.x - npc.location.x), abs(p.location.y - npc.location.y))
        if (d > 3) return
        animate(npc, Bosses.anim(13678)); npc.graphics(Bosses.gfx(2445)); p.graphics(Bosses.gfx(2443))
        heal(p, maxOf(1, (4 - d) * p.skills.maximumLifepoints * 35 / 400))
        healAt = getWorldTicks() + 4
    }

    /** [p] blocks the tunnel [s]: only when she calls for it. */
    fun block(p: Player, s: Scenery) {
        if (blocked >= TUNNEL_COUNT) return
        animate(p, core.game.world.update.flag.context.Animation(833))
        if (!callForBlock) {
            sendMessage(p, "The portal is fully powered and shocks you with a large burst of energy.")
            p.impactHandler.manualHit(p, maxOf(1, p.skills.maximumLifepoints / 5), HitsplatType.NORMAL)
            return
        }
        callForBlock = false
        blocked++
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, BLOCKED)))
    }

    /** [p] talks to her: the ladder once the horde is beaten. */
    fun talk(p: Player) {
        if (!done) { sendNPCDialogue(p, npc.id, "Chat later and kill the skeletons now, brah."); return }
        if (dungeon.cleared) { sendNPCDialogue(p, npc.id, "Move on with my thanks, brah."); return }
        val line = "I see little danger in this room so move on to the next with my thanks."
        npc.sendChat(line); party().forEach { sendMessage(it, "Divine skinweaver: $line") }
        dungeon.bossKilled()
        for ((id, n) in DungeonDrops.boss(npc.name, npc.definition.combatLevel.takeIf { it > 0 } ?: dungeon.monsterLevel))
            DungeonDrops.place(id, n, npc.location)
    }

    override fun died() { skeletons.filter { it.isActive }.forEach { poofClear(it) } }

    companion object {
        const val SKINWEAVER = 10058
        val TUNNELS = listOf(49286, 49287, 49288)
        const val BLOCKED = 49289
        const val TUNNEL_COUNT = 5
        val CALLS = listOf("Ride the wind and smite the tunnel.", "We have little time, tear down the tunnel.", "Churra! Bring down the tunnel while you can.")
    }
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
