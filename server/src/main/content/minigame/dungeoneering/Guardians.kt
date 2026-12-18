package content.minigame.dungeoneering

import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Graphics

/** The puzzle rooms fought through: their monsters, made to the floor's level as a room's are (Monsters). */
abstract class FightRoom(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    val monsters = ArrayList<DungeonMonster>()

    /** A monster [id] on template tile ([x], [y]), with [fight]'s rules if given. */
    fun spawn(id: Int, x: Int, y: Int, fight: ((DungeonMonster) -> BossFight)? = null): DungeonMonster {
        val m = DungeonMonster(id, tile(x, y), dungeon, room)
        fight?.let { m.fight = it(m) }
        m.init()
        monsters += m
        return m
    }

    fun alive(m: NPC) = m.isActive && m.skills.lifepoints > 0

    /** Of 634's npcs [ids] (one per level step), the one nearest [level] from below. */
    fun pick634(ids: IntRange, level: Int): Int {
        val steps = ids.map { Dg.npc634(it) }.map { it to NPCDefinition.forId(it).combatLevel }.sortedBy { it.second }
        return (steps.lastOrNull { it.second <= level } ?: steps.first()).first
    }

    /** A free template tile near ([x], [y]) for one more monster. */
    fun near(x: Int, y: Int): Pair<Int, Int> = (0 until 20).map { (x + rnd.nextInt(-2, 3)).coerceIn(1, 14) to (y + rnd.nextInt(-2, 3)).coerceIn(1, 14) }
        .firstOrNull { (tx, ty) -> RegionManager.getClippingFlag(tile(tx, ty)) == 0 } ?: (x to y)
}

/**
 * Ghosts: several ghosts, only the one the spirit possesses can be hurt (wiki: "a ghost that is possessed ... is the only
 * one that can be damaged"); the spirit moves on now and then, and to the nearest ghost when its own dies. All of them
 * dead solve the room. They have half their kind's life points and their magic does no harm, their melee does (wiki);
 * the ghost the spirit leaves heals (tip.it: "The ghost heals when the spirit transfers"). Ours: three and one more for
 * each party member, at most [MOST]; the spirit moves every [MOVE] ticks, seen flying to the next ghost and glowing in
 * it (its spot, a fan server's, unused there).
 */
class GhostsPuzzle(dungeon: Dungeon, room: Int) : FightRoom(dungeon, room) {
    override val solvedMessage = "The last ghost fades away, and you hear a click. All the doors in the room are now unlocked."
    var spirit: DungeonMonster? = null; private set
    private var moved = 0

    override fun start() {
        val id = Monsters.pick("Ghost", dungeon.monsterLevel) ?: return solve()
        for ((x, y) in spots(SPOTS, dungeon.partySize) { x, y -> near(x, y) }) spawn(id, x, y) { GhostFight(it) }
        possess(monsters[rnd.nextInt(monsters.size)])
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (solved) return true
                if (++moved >= MOVE) monsters.filter { alive(it) && it != spirit }.randomOrNull()?.let { spirit?.let { left -> heal(left) }; possess(it) }
                return false
            }
        })
    }

    fun possess(g: DungeonMonster) {
        val from = spirit
        spirit = g
        moved = 0
        if (from != null && from.isActive) {
            Projectile.create(from, g, Dg.spot(SPIRIT), 40, 40, 0, 60).send()
            g.graphics(Graphics(Dg.spot(SPIRIT), 0, 60))
        } else g.graphics(Graphics(Dg.spot(SPIRIT)))
    }

    /** The spirit's glow as it moves into a ghost: the one that can be hurt. */
    override fun seen(): Map<String, Any?>? = spirit?.takeIf { alive(it) }?.let { mapOf("possessed" to listOf(it.location.x, it.location.y)) }

    inner class GhostFight(npc: DungeonMonster) : BossFight(npc) {
        override fun hit(state: BattleState) { if (npc != spirit) state.neutralizeHits() }
        override fun spawned() {
            val half = maxOf(1, npc.skills.maximumLifepoints / 2)
            npc.skills.setStaticLevel(Skills.HITPOINTS, half)
            npc.skills.lifepoints = half
        }
        override fun formatHit(state: BattleState, hit: Double): Double = if (state.style == CombatStyle.MAGIC) 0.0 else hit
        override fun died() {
            val left = monsters.filter { it != npc && alive(it) }
            if (left.isEmpty()) { solve(); return }
            if (npc == spirit) possess(left.minByOrNull { it.location.getDistance(npc.location) }!!)
        }
    }

    companion object {
        val SPOTS = listOf(4 to 10, 11 to 10, 7 to 5)
        const val MOVE = 15
        const val SPIRIT = 2383
        const val MOST = 8

        /** Where a room of ghosts for a party of [party] stands them: the template's [three], then [near] the room's middle for each member. */
        fun spots(three: List<Pair<Int, Int>>, party: Int, near: (Int, Int) -> Pair<Int, Int>): List<Pair<Int, Int>> {
            val spots = three.toMutableList()
            val want = minOf(three.size + maxOf(party, 1), MOST)
            for (k in 0 until 50) { if (spots.size >= want) break; near(7, 8).let { if (it !in spots) spots += it } }
            while (spots.size < want) spots += near(7, 8) // a crowded room: two may share a tile
            return spots
        }

        /** The ghost the spirit leaves heals to full. */
        fun heal(g: NPC) { if (g.isActive && g.skills.lifepoints > 0) g.skills.lifepoints = g.skills.maximumLifepoints }
    }
}

/**
 * Mercenary leader: a leader who calls in his mercenaries while he fights (wiki); kill him and they leave. Ours: a
 * forgotten warrior, ranger or mage of the room's level comes every [CALL] ticks he is fighting, at most three at once.
 */
class MercenaryLeader(dungeon: Dungeon, room: Int) : FightRoom(dungeon, room) {
    override val solvedMessage = "The mercenaries flee their fallen leader, and you hear a click. All the doors in the room are now unlocked."
    lateinit var leader: DungeonMonster

    override fun start() {
        leader = spawn(pick634(LEADERS, dungeon.monsterLevel), 7, 10) { LeaderFight(it) }
    }

    inner class LeaderFight(npc: DungeonMonster) : BossFight(npc) {
        private var calm = 0
        override fun tick(): Boolean {
            if (!npc.inCombat() || ++calm < CALL) return false
            calm = 0
            if (monsters.count { it != npc && alive(it) } >= 3) return false
            val id = Monsters.pick(MINIONS.random(), dungeon.monsterLevel) ?: return false
            val (x, y) = near(7, 10)
            spawn(id, x, y).graphics(Graphics(TELEPORT))
            return false
        }
        override fun died() {
            monsters.filter { it != npc && alive(it) }.forEach { it.clear() }
            solve()
        }
    }

    companion object {
        /** 634's leaders, one per level step. */
        val LEADERS = 12973..12983
        val MINIONS = listOf("Forgotten warrior", "Forgotten ranger", "Forgotten mage")
        const val CALL = 15
        const val TELEPORT = 342
    }
}

/**
 * Ramokee familiars: a deathslinger, a stormbringer, a skinweaver and a bloodrager around the summoning obelisk; the
 * skinweaver heals the others (wiki). All four dead solve the room. Ours: where they stand, and the heal (a tenth of
 * the most hurt one's life points every [HEAL] ticks).
 */
class RamokeeFamiliars(dungeon: Dungeon, room: Int) : FightRoom(dungeon, room) {
    override val solvedMessage = "The last familiar falls, and you hear a click. All the doors in the room are now unlocked."

    override fun start() {
        for ((k, ids) in KINDS.withIndex()) {
            val (x, y) = SPOTS[k]
            spawn(pick634(ids, dungeon.monsterLevel), x, y) { if (k == SKINWEAVER) Healer(it) else Familiar(it) }
        }
    }

    open inner class Familiar(npc: DungeonMonster) : BossFight(npc) {
        override fun died() { if (monsters.none { alive(it) && it != npc }) solve() }
    }

    inner class Healer(npc: DungeonMonster) : Familiar(npc) {
        private var wait = 0
        override fun tick(): Boolean {
            if (++wait < HEAL) return false
            wait = 0
            val hurt = monsters.filter { alive(it) && it != npc && it.skills.lifepoints < it.skills.maximumLifepoints }
                .minByOrNull { it.skills.lifepoints.toDouble() / it.skills.maximumLifepoints } ?: return false
            npc.animate(core.game.world.update.flag.context.Animation(Dg.seq(13678)))
            hurt.skills.heal(maxOf(1, hurt.skills.maximumLifepoints / 10))
            return false
        }
    }

    companion object {
        /** 634's deathslingers, stormbringers, skinweavers and bloodragers, each one per level step. */
        val KINDS = listOf(12984..12993, 12994..13003, 13004..13013, 13014..13023)
        const val SKINWEAVER = 2
        val SPOTS = listOf(4 to 4, 4 to 11, 10 to 4, 10 to 11)
        const val HEAL = 10
    }
}

/**
 * Monolith: activate the monolith and keep the shades off it while it charges (wiki: shades drain it); full, it solves
 * the room; drained, it bursts, hurting the room, and must be woken again. Ours: it charges [FULL] ticks; a shade of the
 * room's level comes every [EVERY] ticks while it charges; each shade not fighting drains it a tick's charge.
 */
class Monolith(dungeon: Dungeon, room: Int) : FightRoom(dungeon, room) {
    override val solvedMessage = "The monolith is fully charged, and you hear a click. All the doors in the room are now unlocked."
    lateinit var monolith: NPC
    var charge = 0; private set
    var charging = false; private set
    private var since = 0

    override fun start() {
        monolith = NPC(Dg.npc(ASLEEP, dungeon.theme), tile(7, 7))
        monolith.isWalks = false; monolith.isNeverWalks = true
        monolith.init()
        for (dx in 0..1) for (dy in 0..1) RegionManager.addClippingFlag(monolith.location.transform(dx, dy, 0), false, BLOCKED)
    }

    fun activate(p: Player) {
        if (charging || solved) return
        charging = true
        charge = 1
        since = 0
        monolith.transform(Dg.npc(AWAKE, dungeon.theme))
        sendMessage(p, "The monolith begins to hum as it gathers energy.")
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!charging) return true
                tick()
                return !charging
            }
        })
    }

    fun tick() {
        val shades = monsters.filter { alive(it) }
        val idle = shades.filter { !it.inCombat() }
        idle.forEach { it.faceLocation(monolith.location); it.animate(core.game.world.update.flag.context.Animation(Dg.seq(DRAIN))) }
        charge += 1 - idle.size
        if (charge >= FULL) {
            charging = false
            shades.forEach { it.clear() }
            solve()
            return
        }
        if (charge <= 0) {
            charging = false
            charge = 0
            monolith.transform(Dg.npc(ASLEEP, dungeon.theme))
            for (p in party()) { sendMessage(p, "The drained monolith bursts with a flash of energy!"); impact(p, p.skills.maximumLifepoints / 5) }
            shades.forEach { it.clear() }
            return
        }
        if (++since >= EVERY) {
            since = 0
            val id = Monsters.pick("Mysterious shade", dungeon.monsterLevel) ?: return
            val (x, y) = near(rnd.nextInt(3, 13), rnd.nextInt(3, 13))
            spawn(id, x, y)
        }
    }

    fun count(p: Player) = sendMessage(p, "The monolith is ${charge * 100 / FULL}% charged.")

    companion object {
        /** 601's monolith asleep (Activate) and charging (Count-charges). */
        const val ASLEEP = 10975
        const val AWAKE = 10978
        const val FULL = 50
        const val EVERY = 8
        const val DRAIN = 13398
        private const val BLOCKED = 0x100
    }
}
