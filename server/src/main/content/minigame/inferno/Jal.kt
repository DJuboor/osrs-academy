package content.minigame.inferno

import core.api.getAttribute
import core.api.sendMessage
import core.api.setAttribute
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import content.minigame.inferno.Inferno.seq

/**
 * The Jal: each Inferno monster's attacks (OSRS wiki's max hits) and what it does besides, run by the combat pulse with
 * a [JalSwing]. Jal-Nib chews the rocky supports while any stand; a Jal-MejRah's hit that hurts drains run energy and
 * now and then the combat levels, which it gains; Jal-Ak looks at the player's overhead, attacks with the other style 3 ticks on ([JalSwing.scan]) and
 * splits in three once its death has played; Jal-ImKot burrows to the player when its timer runs out (50 ticks into a
 * wave, then every 40-60, reset by fighting); Jal-Ak, Jal-Xil, Jal-Zek and JalTok-Jad use melee half the time from beside
 * the player, a corner too; a wave's Jal-Zek raises one of the fallen in place of 1 attack in 10 ([InfernoRun.raise]);
 * JalTok-Jad's ranged and magic are read for prayer as they land, and at half its hitpoints it calls Yt-HurKot (5 on wave
 * 67, 3 otherwise), who heal it 15-24 every 4 ticks until the player hits them and die with it. No two of them walk onto
 * each other's tiles, the Jal-Nibs aside ([step]).
 */
object Jal {
    const val RANGE = 15
    /** Jal-MejRah's (OSRS wiki, Inferno/Strategies: "a fairly short range of four tiles"). */
    const val BAT_RANGE = 4
    /** Ticks from Jal-Ak's look at the player to its attack, and from that to its next look. */
    const val SCAN = 3
    /** Ticks a Jal-ImKot is under the ground. */
    const val DIG = 6
    /** 1 in this many of a Jal-MejRah's hits drains the combat levels: the wiki has "a chance", this share is chosen. */
    const val BAT_DRAIN = 4
    /** Tiles from the player past which a healer goes back to its Jad: the wiki has "too far"; 15, as far as a player sees, is chosen. */
    const val HEALER_LEASH = 15
    const val SWING = "academy:inferno:swing"
    const val DIG_AT = "academy:inferno:dig-at"
    const val HEALERS = "academy:inferno:healers"
    const val HEALING = "academy:inferno:healing"
    const val NEXT = "academy:inferno:next"
    /** The Jad a Yt-HurKot is of. */
    const val OF = "academy:inferno:of"
    /** The ticks a Jad's ranged and magic take to land; the prayer is read then (TzhaarFightCaveNPC's JAD_HIT_DELAY). */
    const val JAD_LANDS = 4

    /** Whether [v] stands beside [n] (not diagonally, not under). */
    fun adjacent(n: Entity, v: Entity): Boolean {
        val nx = n.location.x; val ny = n.location.y; val ns = n.size()
        val vx = v.location.x; val vy = v.location.y; val vs = v.size()
        val dx = when { vx + vs - 1 < nx -> nx - (vx + vs - 1); vx > nx + ns - 1 -> vx - (nx + ns - 1); else -> 0 }
        val dy = when { vy + vs - 1 < ny -> ny - (vy + vs - 1); vy > ny + ns - 1 -> vy - (ny + ns - 1); else -> 0 }
        return (dx == 1 && dy == 0) || (dx == 0 && dy == 1)
    }

    private fun melee(max: Int, osrsAnim: Int) = JalAttack(CombatStyle.MELEE, max, seq(osrsAnim))
    private fun ranged(max: Int, osrsAnim: Int, projectile: Int, lands: Int = 0, impact: Int = -1) = JalAttack(CombatStyle.RANGE, max, seq(osrsAnim), projectile, impact = impact, lands = lands)
    private fun magic(max: Int, osrsAnim: Int, projectile: Int, lands: Int = 0) = JalAttack(CombatStyle.MAGIC, max, seq(osrsAnim), projectile, lands = lands)

    /** Whether [id] fights with melee alone. */
    fun meleeOnly(id: Int) = id == Inferno.NIB || id == Inferno.AK_KET || id == Inferno.IMKOT || id == Inferno.HURKOT || id == Inferno.ZUK_HURKOT

    /** [npc]'s attack on [victim] as it goes out: from beside it (a corner too), one that has a melee uses it half the time. */
    fun pick(npc: NPC, victim: Entity): JalAttack? {
        fun close() = Inferno.gap(npc, victim) == 1 && RandomFunction.random(2) == 0
        return when (npc.id) {
            Inferno.NIB -> melee(4, 7574)
            Inferno.MEJRAH -> ranged(19, 7578, Inferno.MEJRAH_BALL)
            Inferno.AK -> akAttack(swing(npc).scan, ::close)
            Inferno.AK_MEJ -> magic(18, 7581, Inferno.SPLIT_MAGIC)
            Inferno.AK_XIL -> ranged(18, 7583, Inferno.SPLIT_RANGED)
            Inferno.AK_KET -> melee(18, 7582)
            Inferno.IMKOT -> JalAttack(CombatStyle.MELEE, 49, seq(7597))
            Inferno.XIL, Inferno.ZUK_XIL -> if (close()) melee(19, 7604) else ranged(46, 7605, Inferno.XIL_SPINES)
            Inferno.ZEK, Inferno.ZUK_ZEK -> if (close()) melee(52, 7612) else magic(70, 7610, Inferno.ZEK_BALL)
            Inferno.JAD, Inferno.ZUK_JAD -> jadAttack(close()).also {
                // 4 ticks after a melee, else 8, and 9 among wave 68's three (OSRS wiki)
                npc.properties.attackSpeed = if (it.style == CombatStyle.MELEE) 4 else if (Inferno.run(npc)?.wave == 68) 9 else 8
            }
            Inferno.HURKOT, Inferno.ZUK_HURKOT -> JalAttack(CombatStyle.MELEE, 18, 9252)
            else -> null
        }
    }

    /** [id]'s attack of [style], for a record of a fight to draw (platform.rl.Playback): its animation and what it throws. */
    fun drawn(id: Int, style: CombatStyle): JalAttack? = when (id) {
        Inferno.NIB -> melee(4, 7574)
        Inferno.MEJRAH -> ranged(19, 7578, Inferno.MEJRAH_BALL)
        Inferno.AK -> when (style) {
            CombatStyle.MELEE -> melee(29, 7582)
            CombatStyle.MAGIC -> magic(29, 7581, Inferno.AK_MAGIC)
            else -> ranged(29, 7583, Inferno.AK_RANGED)
        }
        Inferno.AK_MEJ -> magic(18, 7581, Inferno.SPLIT_MAGIC)
        Inferno.AK_XIL -> ranged(18, 7583, Inferno.SPLIT_RANGED)
        Inferno.AK_KET -> melee(18, 7582)
        Inferno.IMKOT -> melee(49, 7597)
        Inferno.XIL, Inferno.ZUK_XIL -> if (style == CombatStyle.MELEE) melee(19, 7604) else ranged(46, 7605, Inferno.XIL_SPINES)
        Inferno.ZEK, Inferno.ZUK_ZEK -> if (style == CombatStyle.MELEE) melee(52, 7612) else magic(70, 7610, Inferno.ZEK_BALL)
        Inferno.JAD, Inferno.ZUK_JAD -> when (style) {
            CombatStyle.MELEE -> melee(113, 7590)
            CombatStyle.MAGIC -> JalAttack(style, 113, seq(7592), 1627, lands = JAD_LANDS)
            else -> JalAttack(style, 113, seq(7593), impact = 451, lands = JAD_LANDS)
        }
        Inferno.HURKOT, Inferno.ZUK_HURKOT -> JalAttack(CombatStyle.MELEE, 18, 9252)
        Inferno.ZUK -> JalAttack(style, 251, seq(7566), Inferno.ZUK_BLAST, lands = 4)
        Inferno.MEJJAK -> JalAttack(style, 0, seq(2868))
        else -> null
    }

    /** Jal-Ak: ranged against the magic it saw prayed, magic against missiles, either otherwise; its melee never into the prayer it saw. */
    private fun akAttack(seen: CombatStyle?, close: () -> Boolean): JalAttack {
        if (seen != CombatStyle.MELEE && close()) return melee(29, 7582)
        val casts = seen == CombatStyle.RANGE || seen != CombatStyle.MAGIC && RandomFunction.random(2) == 0
        return if (casts) magic(29, 7581, Inferno.AK_MAGIC) else ranged(29, 7583, Inferno.AK_RANGED)
    }

    /** Each one's melee as OSRS types it (its wiki infobox): the bonus its accuracy and the player's defence are read from. */
    fun meleeType(id: Int): Int = when (id) {
        Inferno.IMKOT -> WeaponInterface.BONUS_SLASH
        Inferno.ZEK, Inferno.ZUK_ZEK, Inferno.JAD, Inferno.ZUK_JAD -> WeaponInterface.BONUS_STAB
        else -> WeaponInterface.BONUS_CRUSH
    }

    private fun jadAttack(close: Boolean): JalAttack {
        if (close) return melee(113, 7590)
        return if (RandomFunction.random(2) == 0) JalAttack(CombatStyle.MAGIC, 113, seq(7592), 1627, lands = JAD_LANDS)
        else JalAttack(CombatStyle.RANGE, 113, seq(7593), impact = 451, lands = JAD_LANDS)
    }

    private val COMBAT = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)

    /** Jal-MejRah's hit that hurts: 3 run energy, and now and then a level of each combat stat, which the bat gains. */
    private fun mejrahHit(n: NPC, v: Entity) {
        val p = v as? Player ?: return
        p.settings.updateRunEnergy(3.0)
        if (RandomFunction.random(BAT_DRAIN) != 0) return
        for (skill in COMBAT) {
            p.skills.updateLevel(skill, -1, 0)
            n.skills.updateLevel(skill, 1, n.skills.getStaticLevel(skill) + 99)
        }
    }

    fun swing(npc: NPC): JalSwing = getAttribute<JalSwing?>(npc, SWING, null) ?: JalSwing(npc, if (npc.id == Inferno.MEJRAH) BAT_RANGE else RANGE).also { s ->
        s.onHit = { n, v, _, hit ->
            if (n.id == Inferno.MEJRAH && hit > 0) mejrahHit(n, v)
            if (n.id == Inferno.IMKOT) resetDig(n)
        }
        setAttribute(npc, SWING, s)
    }

    /** Jal-ImKot fought the player: its dig timer starts again (not in a wave's first 30 ticks). */
    private fun resetDig(n: NPC) {
        val r = Inferno.run(n) ?: return
        if (GameWorld.ticks - r.waveStarted >= 30) setAttribute(n, DIG_AT, GameWorld.ticks + RandomFunction.random(40, 61))
    }

    /** Jal-ImKot's burrow: down, up over where the player stood [DIG] ticks later, their fight with it broken off, and 6 ticks
     *  before it strikes. */
    private fun dig(n: NPC, r: InfernoRun) {
        val p = r.player
        val s = n.size()
        val at = p.location
        val to = listOf(1 - s to 1 - s, 0 to 0, 1 - s to 0, 0 to 1 - s).map { (x, y) -> at.transform(x, y, 0) }
            .firstOrNull { inFloor(r, it, s) && r.supports.none { p -> Inferno.overlap(it, s, p.sw, 3) } } ?: at.transform(-1, -1, 0)
        setAttribute(n, DIG_AT, GameWorld.ticks + 1000)
        n.properties.combatPulse.stop()
        n.walkingQueue.reset()
        n.lock(10)
        n.animate(Animation(seq(7600)))
        GameWorld.Pulser.submit(object : core.game.system.task.Pulse(DIG) {
            override fun pulse(): Boolean {
                if (r.over || !r.alive(n)) return true
                if (p.properties.combatPulse.getVictim() === n) p.properties.combatPulse.stop()
                n.properties.teleportLocation = to
                n.animate(Animation(seq(7601)))
                n.unlock()
                n.attack(p)
                n.properties.combatPulse.delayNextAttack(6)
                setAttribute(n, DIG_AT, GameWorld.ticks + platform.rl.Rolls.with(p) { RandomFunction.random(40, 61) })
                return true
            }
        })
    }

    private fun inFloor(r: InfernoRun, sw: Location, size: Int): Boolean {
        val lo = r.local(Inferno.FLOOR_X.first, Inferno.FLOOR_Y.first)
        val hi = r.local(Inferno.FLOOR_X.last, Inferno.FLOOR_Y.last)
        return sw.x >= lo.x && sw.y >= lo.y && sw.x + size - 1 <= hi.x && sw.y + size - 1 <= hi.y
    }

    /** A Jad at half its hitpoints calls its healers next to it: Zuk's along its north edge, a wave's on any tiles around it. */
    private fun callHealers(jad: NPC, r: InfernoRun) {
        setAttribute(jad, HEALERS, true)
        val zuks = jad.id == Inferno.ZUK_JAD
        val n = if (!zuks && r.wave == 67) 5 else 3
        val s = jad.size()
        val around = if (zuks) (0 until n).map { it + (s - n) / 2 to s }.toMutableList() // OSRS wiki: "always spawn north of it"
            else (-1..s).flatMap { x -> (-1..s).map { y -> x to y } }.filter { (x, y) -> (x !in 0 until s || y !in 0 until s) && inFloor(r, jad.location.transform(x, y, 0), 1) }.toMutableList()
        repeat(n) {
            val (x, y) = around.removeAt(if (zuks) 0 else RandomFunction.random(around.size))
            val h = r.spawn(if (zuks) Inferno.ZUK_HURKOT else Inferno.HURKOT, jad.location.transform(x, y, 0), null)
            setAttribute(h, OF, jad)
            setAttribute(h, HEALING, jad)
            h.isAggressive = false
        }
    }

    /** A healer's tick: it dies with its Jad; hit by the player it fights them, and goes back to its Jad once they are
     *  [HEALER_LEASH] tiles off. */
    private fun tend(h: NPC, r: InfernoRun) {
        val jad = getAttribute<NPC?>(h, OF, null) ?: return
        if (!r.alive(jad)) {
            h.skills.lifepoints = 0
            h.startDeath(h)
            return
        }
        if (getAttribute<NPC?>(h, HEALING, null) == null) {
            if (Inferno.gap(h, r.player) <= HEALER_LEASH) return
            h.properties.combatPulse.stop()
            setAttribute(h, HEALING, jad)
            h.isAggressive = false
        }
        heal(h, jad)
    }

    /** A healer beside its Jad heals it 15-24 every 4 ticks; away from it, it walks back. */
    private fun heal(h: NPC, jad: NPC) {
        if (GameWorld.ticks < getAttribute(h, NEXT, 0)) return
        if (!adjacent(h, jad)) {
            h.walkingQueue.reset()
            h.walkingQueue.addPath(jad.location.x, jad.location.y - 1)
            return
        }
        setAttribute(h, NEXT, GameWorld.ticks + 4)
        h.face(jad)
        h.animate(Animation(9252))
        val amount = RandomFunction.random(15, 25)
        jad.skills.heal(amount)
        jad.graphics(Graphics(444, 96))
    }

    private fun removeHealing(h: NPC, r: InfernoRun) {
        h.removeAttribute(HEALING)
        h.isAggressive = true
        h.attack(r.player)
    }

    /** Jal-Nib: to the run's chosen support and at it (2-4 every 4 ticks) while any stand: from the north the westernmost
     *  tile of its north side (OSRS wiki, Inferno/Strategies), else its south side. */
    private fun chew(n: NPC, r: InfernoRun) {
        val s = r.chewed() ?: return
        if (!adjacent(n, s.npc)) {
            if (!n.walkingQueue.isMoving) {
                n.walkingQueue.reset()
                if (n.location.y > s.sw.y + 2) n.walkingQueue.addPath(s.sw.x, s.sw.y + 3)
                else n.walkingQueue.addPath(s.sw.x + 1, s.sw.y - 1)
            }
            return
        }
        if (GameWorld.ticks < getAttribute(n, NEXT, 0)) return
        setAttribute(n, NEXT, GameWorld.ticks + 4)
        n.face(s.npc)
        n.animate(Animation(seq(7574)))
        s.npc.impactHandler.manualHit(n, RandomFunction.random(2, 5), HitsplatType.NORMAL)
    }

    /**
     * [n]'s next step, kept off the tiles of another Jal's (OSRS's monsters stand in each other's way, which is what a stack
     * behind a support is made of): the step's x alone or its y alone where that is free, else it stands. The Jal-Nibs
     * walk through and are walked through, and two that already overlap walk apart.
     */
    private fun step(n: NPC, r: InfernoRun) {
        val next = n.walkingQueue.queue.firstOrNull { it.direction != null } ?: return
        val dx = next.diffX; val dy = next.diffY
        val s = n.size()
        fun free(x: Int, y: Int): Boolean {
            val to = n.location.transform(x, y, 0)
            return r.monsters.none { it !== n && it.id != Inferno.NIB && r.alive(it) && Inferno.overlap(to, s, it.location, it.size()) && !Inferno.overlap(n.location, s, it.location, it.size()) }
        }
        if (free(dx, dy)) return
        n.walkingQueue.reset()
        if (dx == 0 || dy == 0) return
        for ((x, y) in listOf(dx to 0, 0 to dy)) {
            val to = n.location.transform(x, y, 0)
            if (!free(x, y) || Pathfinder.DUMB.find(n.location, s, to, 0, 0, 0, 0, 0, false, RegionManager::getClippingFlag).points.isEmpty()) continue
            n.walkingQueue.addPath(to.x, to.y)
            return
        }
    }

    class Behavior : NPCBehavior(Inferno.NIB, Inferno.MEJRAH, Inferno.AK, Inferno.AK_MEJ, Inferno.AK_XIL, Inferno.AK_KET, Inferno.IMKOT,
        Inferno.XIL, Inferno.ZEK, Inferno.JAD, Inferno.HURKOT, Inferno.ZUK_XIL, Inferno.ZUK_ZEK, Inferno.ZUK_JAD, Inferno.ZUK_HURKOT) {

        override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = swing(self)

        override fun tick(self: NPC): Boolean {
            val r = Inferno.run(self)
            if (r == null || r.over) { if (self.isActive) self.clear(); return false }
            if (!r.alive(self)) return true
            val now = GameWorld.ticks
            when (self.id) {
                Inferno.NIB -> if (r.supports.isNotEmpty()) chew(self, r)
                Inferno.IMKOT -> {
                    val at = getAttribute(self, DIG_AT, r.waveStarted + 50)
                    if (now >= at && !adjacent(self, r.player)) dig(self, r)
                }
                Inferno.JAD, Inferno.ZUK_JAD ->
                    if (!getAttribute(self, HEALERS, false) && self.skills.lifepoints <= self.skills.maximumLifepoints / 2) callHealers(self, r)
                Inferno.HURKOT, Inferno.ZUK_HURKOT -> tend(self, r)
            }
            if (self.id != Inferno.NIB) step(self, r)
            return true
        }

        override fun canSelectTarget(self: NPC, target: Entity): Boolean {
            val r = Inferno.run(self) ?: return false
            if (self.id == Inferno.NIB && r.supports.isNotEmpty()) return false
            if (getAttribute<NPC?>(self, HEALING, null) != null) return false
            return target === r.player || target is NPC
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val r = Inferno.run(self) ?: return false
            if (attacker is Player && attacker !== r.player) {
                if (shouldSendMessage) sendMessage(attacker, "This isn't your fight.")
                return false
            }
            return true
        }

        override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
            val r = Inferno.run(self) ?: return
            if (attacker !== r.player) return
            if (getAttribute<NPC?>(self, HEALING, null) != null) removeHealing(self, r)
            r.zuk?.attacked(self)
        }

        override fun onDeathStarted(self: NPC, killer: Entity) {
            Inferno.run(self)?.died(self)
        }
    }

    /** The rocky supports: the player can't hit them; their fall is the run's. */
    class SupportBehavior : NPCBehavior(Inferno.SUPPORT) {
        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean = false
        override fun onDeathStarted(self: NPC, killer: Entity) {
            val r = Inferno.run(self) ?: return
            r.supports.firstOrNull { it.npc === self }?.let { r.collapse(it, true) }
        }
    }
}
