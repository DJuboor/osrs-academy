package content.minigame.inferno

import core.api.animateScenery
import core.api.getAttribute
import core.api.removeScenery
import core.api.replaceScenery
import core.api.sendGraphics
import core.api.sendMessage
import core.api.setAttribute
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import content.minigame.inferno.Inferno.seq
import platform.scaling.Scaling

/**
 * Wave 69, TzKal-Zuk (OSRS wiki): 1,200 hitpoints, hit only by ranged and magic. Every 10 ticks (7 once enraged) a
 * typeless blast of 0-148 at the player, its accuracy and their defence each the average of ranged's and magic's, stopped
 * by the Ancestral Glyph sliding east and west in front of him (first either way, 1 tile a tick, a 5-tick pause at each
 * end) when the player stands behind it, where the wave puts them. A Jal-Xil and a Jal-Zek come 72 ticks in, then every
 * 350, each still a moment as it comes; at 600 hitpoints that timer pauses and gains 175 ticks, to run again when JalTok-Jad comes at 480 (its 3 Yt-HurKot at half its
 * hitpoints). The Zuk wave's monsters go for the glyph (600 hitpoints against them) until the player hits them. At 240
 * he enrages and four Jal-MejJak heal him 15-24 every 3 ticks until the player hits them, after which nothing hurts them
 * for a moment and they rain lava in front of them, three at a time (5-10 to the 3x3 each lands on). His death takes all of them with him.
 */
class ZukFight(val run: InfernoRun) {
    var zuk: NPC? = null
    var glyph: NPC? = null
    private var glyphLoc: Scenery? = null
    private var dir = 1
    private var pause = 0
    /** The glyph's way (+1 east, -1 west) and the ticks left of its rest at an end (the RL task's view). */
    val glyphDir get() = dir
    val glyphPause get() = pause
    var nextAttack = 0
        private set
    /** When the next set comes, whether 600 hitpoints has paused it, whether Jad has come (a player's timer shows them). */
    var setAt = 0
        private set
    var setPaused = false
        private set
    var jadCalled = false
        private set
    /** When 600 paused the set timer: it stands still from then until Jad. */
    private var pausedAt = 0
    var enraged = false
        private set
    val minions = ArrayList<NPC>()
    /** Minions still going for the glyph (not yet hit by the player). */
    private val onGlyph = HashSet<NPC>()
    /** Jal-MejJak still healing; the rest drop lava. */
    private val healing = HashSet<NPC>()
    private val lavaAt = HashMap<NPC, Int>()

    private fun local(x: Int, y: Int) = run.local(x, y)

    fun begin() {
        val now = GameWorld.ticks
        glyphLoc = RegionManager.getObject(local(GLYPH_TEMPLATE.first, GLYPH_TEMPLATE.second))?.takeIf { it.id == Inferno.GLYPH_LOC }
        glyphLoc?.let { removeScenery(it) }
        fall()
        val g = NPC.create(Inferno.GLYPH, local(GLYPH_X.first + (GLYPH_X.last - GLYPH_X.first) / 2, GLYPH_Y))
        g.setRespawn(false)
        g.isWalks = false
        setAttribute(g, Inferno.ATTR_RUN, run)
        g.init()
        glyph = g
        val z = NPC.create(Inferno.ZUK, local(ZUK_AT.first, ZUK_AT.second))
        z.setRespawn(false)
        z.isWalks = false
        z.isNeverWalks = true
        z.properties.isRetaliating = false
        setAttribute(z, Inferno.ATTR_RUN, run)
        z.init()
        z.animate(Animation(seq(7563)))
        zuk = z
        nextAttack = now + 14
        setAt = now + FIRST_SET
        dir = if (RandomFunction.random(2) == 0) 1 else -1
        val p = run.player
        p.properties.combatPulse.stop()
        p.pulseManager.clear()
        p.walkingQueue.reset()
        p.properties.teleportLocation = local(START.first, START.second)
    }

    /** His prison's walls fall to either side: each its falling loc, its animation a tick on (a client animates the loc it
     *  already has), then what is left of it. */
    private fun fall() {
        val walls = WALLS.mapNotNull { (x, y) -> RegionManager.getObject(local(x, y)) }.filter { it.id in Inferno.WALLS }
        fun swap(to: List<Int>) { for (w in walls) RegionManager.getObject(w.location)?.let { replaceScenery(it, to[Inferno.WALLS.indexOf(w.id)], -1) } }
        swap(Inferno.WALLS_FALLING)
        GameWorld.Pulser.submit(object : core.game.system.task.Pulse(1) {
            var fallen = false
            override fun pulse(): Boolean {
                if (run.over) return true
                if (fallen) { swap(Inferno.WALLS_FALLEN); return true }
                for (w in walls) RegionManager.getObject(w.location)?.let { animateScenery(it, seq(if (w.id == Inferno.WALLS[0]) 7559 else 7560)) }
                fallen = true
                delay = WALL_FALLS
                return false
            }
        })
    }

    fun alive(n: NPC?) = n != null && run.alive(n)

    fun tick() {
        val z = zuk ?: return
        if (!alive(z)) return
        val now = GameWorld.ticks
        minions.removeAll { !it.isActive }
        moveGlyph()
        val hp = z.skills.lifepoints
        if (!setPaused && !jadCalled && hp <= 600) { setPaused = true; pausedAt = now; setAt += 175 }
        if (!jadCalled && hp <= 480) {
            jadCalled = true
            if (setPaused) setAt += now - pausedAt
            setPaused = false
            minion(Inferno.ZUK_JAD, local(JAD_AT.first, JAD_AT.second), 7)
        }
        if (!setPaused && now >= setAt) {
            setAt = now + SET_EVERY
            minion(Inferno.ZUK_XIL, local(XIL_AT.first, XIL_AT.second), 9)
            minion(Inferno.ZUK_ZEK, local(ZEK_AT.first, ZEK_AT.second), 7)
        }
        if (!enraged && hp <= 240) enrage()
        if (now >= nextAttack) attack(z)
        for (m in ArrayList(minions)) when {
            m.id == Inferno.MEJJAK && m in healing -> if (now % 3 == 0) { z.skills.heal(RandomFunction.random(15, 25)); mend(m, z) }
            m.id == Inferno.MEJJAK -> lava(m, now)
            m in onGlyph && !alive(glyph) -> { onGlyph.remove(m); m.attack(run.player) }
        }
    }

    /** The glyph slides one tile a tick, resting 5 ticks at each end. */
    private fun moveGlyph() {
        val g = glyph ?: return
        if (!alive(g)) return
        if (pause > 0) { pause--; return }
        val x = g.location.x + dir
        val lo = local(GLYPH_X.first, GLYPH_Y).x
        val hi = local(GLYPH_X.last, GLYPH_Y).x
        g.walkingQueue.reset()
        g.walkingQueue.addPath(x.coerceIn(lo, hi), g.location.y)
        if (x <= lo || x >= hi) { dir = -dir; pause = 5 }
    }

    /** The glyph's x in [ticks] ticks, as [moveGlyph] will move it: where to stand for a blast that far off. */
    fun glyphXIn(ticks: Int): Int {
        val g = glyph ?: return -1
        var x = g.location.x
        var d = dir
        var p = pause
        val lo = local(GLYPH_X.first, GLYPH_Y).x
        val hi = local(GLYPH_X.last, GLYPH_Y).x
        repeat(ticks) {
            if (p > 0) p-- else {
                val nx = x + d
                x = nx.coerceIn(lo, hi)
                if (nx <= lo || nx >= hi) { d = -d; p = 5 }
            }
        }
        return x
    }

    /** Whether the glyph stands between Zuk and the player now. */
    fun shielded(): Boolean {
        val g = glyph ?: return false
        if (!alive(g)) return false
        val p = run.player.location
        val south = local(0, SHIELD_Y.first).y
        val north = local(0, SHIELD_Y.last).y
        return p.x in g.location.x - 1..g.location.x + 3 && p.y in south..north
    }

    private fun attack(z: NPC) {
        nextAttack = GameWorld.ticks + if (enraged) 7 else 10
        val p = run.player
        val shielded = shielded()
        Jal.attack(Inferno.ZUK, CombatStyle.RANGE)!!.draw(z, if (shielded) glyph!! else p)
        if (shielded) return
        p.impactHandler.manualHit(z, if (lands(z, p)) RandomFunction.random(MAX_HIT + 1) else 0, HitsplatType.NORMAL, BLAST_LANDS)
    }

    /** The blast's one roll (OSRS wiki, TzKal-Zuk): his ranged and magic accuracy averaged, against the player's ranged and magic defence averaged. */
    private fun lands(z: NPC, p: Player): Boolean {
        val own = z.properties.attackStyle
        var attack = 0; var defence = 0
        for ((style, bonus) in listOf(CombatStyle.RANGE to WeaponInterface.BONUS_RANGE, CombatStyle.MAGIC to WeaponInterface.BONUS_MAGIC)) {
            z.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_CONTROLLED, bonus) // the rolls read the attacker's style
            attack += style.swingHandler.calculateAccuracy(z); defence += style.swingHandler.calculateDefence(p, z)
        }
        z.properties.attackStyle = own
        val a = (attack / 2).toDouble(); val d = (defence / 2).toDouble()
        return platform.rl.Rolls.chance() < if (a > d) 1 - (d + 2) / (2 * (a + 1)) else a / (2 * (d + 1)) // CombatSwingHandler.hitChance's
    }

    /** One of the set, or Jad: it stands [still] ticks before it walks or attacks (it turns on whoever hits it meanwhile). */
    private fun minion(id: Int, at: Location, still: Int): NPC {
        val n = run.spawn(id, at, null)
        minions.add(n)
        val g = glyph
        if (g != null && alive(g)) { onGlyph.add(n); n.attack(g) } else n.attack(run.player)
        n.properties.combatPulse.setNextAttack(still)
        n.locks.lockMovement(still)
        return n
    }

    private fun enrage() {
        enraged = true
        sendMessage(run.player, "<col=ff0000>TzKal-Zuk becomes enraged!</col>")
        for ((x, y) in MEJJAKS) {
            val m = run.spawn(Inferno.MEJJAK, local(x, y), null)
            m.isAggressive = false
            m.animate(Animation(seq(2864)))
            zuk?.let { m.face(it) }
            minions.add(m)
            healing.add(m)
        }
    }

    /**
     * A Jal-MejJak no longer healing rains lava on the ground in front of it (OSRS wiki) every 3 ticks: three 3x3s on the
     * arena's northern rows across from it, the first on the player when they are there, each 5-10 to the player if they stand
     * in it as it lands 3 ticks on. The rows, the width and the three are the trainer's.
     */
    private fun lava(m: NPC, now: Int) {
        if (now < (lavaAt[m] ?: 0)) return
        lavaAt[m] = now + 3
        val west = m.location.x - 5
        val south = local(0, LAVA_Y.first).y
        fun anywhere() = Location.create(west + RandomFunction.random(10), south + RandomFunction.random(4), 0)
        val at = run.player.location
        val first = if (at.x in west until west + 10 && at.y in south until south + 4) at else anywhere()
        m.animate(Animation(seq(2868)))
        for (target in listOf(first, anywhere(), anywhere())) {
            spark(m, target)
            GameWorld.Pulser.submit(object : core.game.system.task.Pulse(LAVA_LANDS) {
                override fun pulse(): Boolean {
                    val p = run.player
                    if (!run.over && Math.abs(p.location.x - target.x) <= 1 && Math.abs(p.location.y - target.y) <= 1) {
                        p.impactHandler.manualHit(m, platform.rl.Rolls.with(p) { RandomFunction.random(5, 11) }, HitsplatType.NORMAL)
                    }
                    return true
                }
            })
        }
    }

    fun isHealing(m: NPC) = m in healing

    /** The player hit [n]: a minion leaves the glyph for them; a MejJak stops healing, and no hit counts on it for a moment. */
    fun attacked(n: NPC) {
        if (onGlyph.remove(n)) n.attack(run.player)
        if (healing.remove(n)) { n.impactHandler.setDisabledTicks(UNTOUCHED); n.face(run.player) }
    }

    fun killed() {
        for (m in minions) if (m.isActive) m.clear()
        minions.clear()
        glyph?.let { if (it.isActive) it.clear() }
        run.won()
    }

    fun end() {
        for (m in minions) if (m.isActive) m.clear()
        minions.clear()
        glyph?.let { if (it.isActive) it.clear() }
        zuk?.let { if (it.isActive && it.skills.lifepoints > 0) it.clear() }
    }

    companion object {
        const val MAX_HIT = 148
        /** Ticks from his swing to the blast's hit. */
        const val BLAST_LANDS = 4
        /** Ticks from a healer's cast to its lava on the ground, or to its heal on Zuk. */
        const val LAVA_LANDS = 3

        /** A Jal-MejJak healing [zuk] as clients see it: its cast, and the lava it sends him. */
        fun mend(m: Entity, zuk: Entity) {
            m.animate(Animation(seq(2868)))
            Projectile.create(m, zuk, Inferno.LAVA, 40, 96, 20, LAVA_LANDS * Scaling.cyclesPerTick()).send()
        }

        /** One of a Jal-MejJak's lava balls as clients see it: high over to [target], where it bursts as it lands. */
        fun spark(m: Entity, target: Location) {
            Projectile.create(m.location, target, Inferno.LAVA, 40, 0, 20, LAVA_LANDS * Scaling.cyclesPerTick(), 40, 0).send()
            sendGraphics(Graphics(Inferno.LAVA_LANDS, 0, LAVA_LANDS * Scaling.cyclesPerTick()), target)
        }
        const val FIRST_SET = 72
        const val SET_EVERY = 350
        /** Ticks a Jal-MejJak takes no harm once first hit: the wiki has "a few seconds", this many is chosen. */
        const val UNTOUCHED = 5
        /** Where the wave puts the player, in front of him. */
        val START = 2271 to 5357
        /** The rows the healers' lava falls on. */
        val LAVA_Y = 5355..5358
        /** Zuk's south-west tile; the glyph's lane; where the player is behind it (template coordinates). */
        val ZUK_AT = 2268 to 5363
        val GLYPH_X = 2257..2283
        const val GLYPH_Y = 5360
        val SHIELD_Y = 5356..5358
        val GLYPH_TEMPLATE = 2270 to 5363
        /** The south-west tiles of his prison's walls ([Inferno.WALLS]' order), and the ticks their fall plays. */
        val WALLS = listOf(2273 to 5364, 2268 to 5364)
        const val WALL_FALLS = 6
        /**
         * Where the set and Jad come, behind the player: the trainer's tiles, which put them at the distances OSRS's wiki has
         * (Inferno/Strategies, "Attack ranges"): the mager 6 from the west corner safespot, the ranger 5 from the east one, Jad
         * 10 from the west and 8 from the east; the corners are its tile markers' (2260,5358) and (2282,5358). South-west tiles,
         * template coordinates.
         */
        val ZEK_AT = 2266 to 5351
        val XIL_AT = 2275 to 5351
        val JAD_AT = 2270 to 5347
        val CORNERS = listOf(2260 to 5358, 2282 to 5358)
        /** The four Jal-MejJak, on the lava in front of him: the trainer's tiles, which every tile of the northern rows sees. */
        val MEJJAKS = listOf(2262 to 5363, 2266 to 5363, 2276 to 5363, 2280 to 5363)
    }

    /** TzKal-Zuk: never by melee; his death ends the run. */
    class Behavior : NPCBehavior(Inferno.ZUK) {
        override fun tick(self: NPC): Boolean {
            val r = Inferno.run(self)
            if (r == null || r.over) { if (self.isActive && self.skills.lifepoints > 0) self.clear(); return false }
            return true
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val r = Inferno.run(self) ?: return false
            if (attacker !== r.player) return false
            if (style == CombatStyle.MELEE) {
                if (shouldSendMessage && attacker is Player) sendMessage(attacker, "TzKal-Zuk is out of reach.")
                return false
            }
            return true
        }

        override fun onDeathStarted(self: NPC, killer: Entity) {
            Inferno.run(self)?.zuk?.killed()
        }
    }

    /** The Ancestral Glyph: the player can't hit it; the Zuk wave's monsters can. */
    class GlyphBehavior : NPCBehavior(Inferno.GLYPH) {
        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean = attacker is NPC
        override fun tick(self: NPC): Boolean {
            val r = Inferno.run(self)
            if (r == null || r.over) { if (self.isActive) self.clear(); return false }
            return true
        }
    }

    /** Jal-MejJak: the player's to hit, which stops its healing. */
    class MejJakBehavior : NPCBehavior(Inferno.MEJJAK) {
        override fun canSelectTarget(self: NPC, target: Entity): Boolean = false
        override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
            val r = Inferno.run(self) ?: return
            if (attacker === r.player) r.zuk?.attacked(self)
        }
        override fun tick(self: NPC): Boolean {
            val r = Inferno.run(self)
            if (r == null || r.over) { if (self.isActive) self.clear(); return false }
            return true
        }
    }
}
