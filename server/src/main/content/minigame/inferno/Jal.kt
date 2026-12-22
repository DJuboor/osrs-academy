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
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import content.minigame.inferno.Inferno.seq

/**
 * The Jal: each Inferno monster's attacks (OSRS wiki's max hits) and what it does besides, run by the combat pulse with
 * a [JalSwing]. Jal-Nib chews the rocky supports while any stand; Jal-MejRah drains run energy and a combat stat unless
 * prayed against; Jal-Ak picks a style the player's prayer of 3 ticks before does not cover and splits in three when
 * it dies; Jal-ImKot burrows to the player when its timer runs out (50 ticks into a wave, then every 40-60, reset by
 * fighting); Jal-Xil and Jal-Zek use melee from beside the player; Jal-Zek raises the wave's fallen (once each, at half
 * their hitpoints); JalTok-Jad's ranged and magic are read for prayer as they land, and at half its hitpoints it calls
 * Yt-HurKot (5 on wave 67, 3 otherwise), who heal it 15-24 every 4 ticks until the player hits them.
 */
object Jal {
    const val RANGE = 15
    const val SWING = "academy:inferno:swing"
    const val DIG_AT = "academy:inferno:dig-at"
    const val HEALERS = "academy:inferno:healers"
    const val HEALING = "academy:inferno:healing"
    const val NEXT = "academy:inferno:next"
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

    /** [id]'s next attack on [victim]. */
    fun pick(npc: NPC, victim: Entity): JalAttack? {
        val close = adjacent(npc, victim)
        return when (npc.id) {
            Inferno.NIB -> melee(4, 7574)
            Inferno.MEJRAH -> ranged(19, 7578, Inferno.MEJRAH_BALL)
            Inferno.AK -> akAttack(npc, victim, close)
            Inferno.AK_MEJ -> magic(18, 7581, Inferno.SPLIT_MAGIC)
            Inferno.AK_XIL -> ranged(18, 7583, Inferno.SPLIT_RANGED)
            Inferno.AK_KET -> melee(18, 7582)
            Inferno.IMKOT -> JalAttack(CombatStyle.MELEE, 49, seq(7597))
            Inferno.XIL, Inferno.ZUK_XIL -> if (close) melee(19, 7604) else ranged(46, 7605, Inferno.XIL_SPINES)
            Inferno.ZEK, Inferno.ZUK_ZEK -> if (close) melee(52, 7612) else magic(70, 7610, Inferno.ZEK_BALL)
            Inferno.JAD, Inferno.ZUK_JAD -> jadAttack(close)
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

    /** Jal-Ak: a style the prayer it saw 3 ticks ago leaves open (melee only from beside), random when unprayed. */
    private fun akAttack(npc: NPC, victim: Entity, close: Boolean): JalAttack {
        val prayed = Inferno.run(npc)?.prayerAgo(3)
        val styles = listOfNotNull(CombatStyle.RANGE, CombatStyle.MAGIC, if (close) CombatStyle.MELEE else null).filter { it != prayed }
        return when (styles[RandomFunction.random(styles.size)]) {
            CombatStyle.MELEE -> melee(29, 7582)
            CombatStyle.MAGIC -> magic(29, 7581, Inferno.AK_MAGIC)
            else -> ranged(29, 7583, Inferno.AK_RANGED)
        }
    }

    /** Each one's melee as OSRS types it (its wiki infobox): the bonus its accuracy and the player's defence are read from. */
    fun meleeType(id: Int): Int = when (id) {
        Inferno.IMKOT -> WeaponInterface.BONUS_SLASH
        Inferno.ZEK, Inferno.ZUK_ZEK, Inferno.JAD, Inferno.ZUK_JAD -> WeaponInterface.BONUS_STAB
        else -> WeaponInterface.BONUS_CRUSH
    }

    private fun jadAttack(close: Boolean): JalAttack {
        val roll = RandomFunction.random(if (close) 3 else 2)
        return when (roll) {
            0 -> JalAttack(CombatStyle.MAGIC, 113, seq(7592), 1627, lands = JAD_LANDS)
            1 -> JalAttack(CombatStyle.RANGE, 113, seq(7593), impact = 451, lands = JAD_LANDS)
            else -> melee(113, 7590)
        }
    }

    /** Jal-MejRah's hit, unprayed: 3 run energy and a combat stat (1 level) drained. */
    private fun mejrahHit(v: Entity, a: JalAttack) {
        val p = v as? Player ?: return
        if (p.hasProtectionPrayer(a.style)) return
        p.settings.updateRunEnergy(3.0)
        val skill = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)[RandomFunction.random(5)]
        p.skills.updateLevel(skill, -1, 0)
    }

    fun swing(npc: NPC): JalSwing = getAttribute<JalSwing?>(npc, SWING, null) ?: JalSwing(npc, RANGE) { n, v -> pick(n, v) }.also { s ->
        s.onHit = { n, v, a, _ ->
            if (n.id == Inferno.MEJRAH) mejrahHit(v, a)
            if (n.id == Inferno.IMKOT) resetDig(n)
        }
        setAttribute(npc, SWING, s)
    }

    /** Jal-ImKot fought the player: its dig timer starts again (not in a wave's first 30 ticks). */
    private fun resetDig(n: NPC) {
        val r = Inferno.run(n) ?: return
        if (GameWorld.ticks - r.waveStarted >= 30) setAttribute(n, DIG_AT, GameWorld.ticks + RandomFunction.random(40, 61))
    }

    /** Jal-ImKot's burrow: down, up beside the player 3 ticks later, and 6 ticks before it strikes. */
    private fun dig(n: NPC, r: InfernoRun) {
        val p = r.player
        setAttribute(n, DIG_AT, GameWorld.ticks + 1000)
        n.properties.combatPulse.stop()
        n.lock(10)
        n.animate(Animation(seq(7600)))
        GameWorld.Pulser.submit(object : core.game.system.task.Pulse(3) {
            override fun pulse(): Boolean {
                if (r.over || !r.alive(n)) return true
                val s = n.size()
                val sides = listOf(
                    Location.create(p.location.x - 1, p.location.y - s, 0), Location.create(p.location.x - 1, p.location.y + 1, 0),
                    Location.create(p.location.x - s, p.location.y - 1, 0), Location.create(p.location.x + 1, p.location.y - 1, 0),
                )
                val to = sides.firstOrNull { inFloor(r, it, s) } ?: sides.first()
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

    /** A Jad at half its hitpoints calls its healers, beside it. */
    private fun callHealers(jad: NPC, r: InfernoRun) {
        setAttribute(jad, HEALERS, true)
        val n = if (jad.id == Inferno.ZUK_JAD) 3 else if (r.wave == 67) 5 else 3
        val id = if (jad.id == Inferno.ZUK_JAD) Inferno.ZUK_HURKOT else Inferno.HURKOT
        for (i in 0 until n) {
            val at = jad.location.transform(i + (jad.size() - n) / 2, jad.size(), 0) // along its north edge, each beside it (OSRS wiki: "always spawn north of it")
            val h = r.spawn(id, at, null)
            setAttribute(h, HEALING, jad)
            h.isAggressive = false
        }
    }

    /** A healer beside its Jad heals it 15-24 every 4 ticks; away from it, it walks back. */
    private fun heal(h: NPC, jad: NPC, r: InfernoRun) {
        if (!r.alive(jad)) { removeHealing(h, r); return }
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

    /** Jal-Nib: to the nearest support and at it (2-4 every 4 ticks) while any stand. */
    private fun chew(n: NPC, r: InfernoRun) {
        val s = r.supports.minByOrNull { it.sw.getDistance(n.location) } ?: return
        if (!adjacent(n, s.npc)) {
            if (!n.walkingQueue.isMoving) {
                n.walkingQueue.reset()
                n.walkingQueue.addPath(s.sw.x + 1, s.sw.y - 1)
            }
            return
        }
        if (GameWorld.ticks < getAttribute(n, NEXT, 0)) return
        setAttribute(n, NEXT, GameWorld.ticks + 4)
        n.face(s.npc)
        n.animate(Animation(seq(7574)))
        s.npc.impactHandler.manualHit(n, RandomFunction.random(2, 5), HitsplatType.NORMAL)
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
                Inferno.ZEK, Inferno.ZUK_ZEK -> if (r.fallen.isNotEmpty() && now >= getAttribute(self, NEXT, 0)) {
                    setAttribute(self, NEXT, now + 4)
                    if (RandomFunction.random(10) == 0 && r.raise() != null) {
                        self.animate(Animation(seq(7611)))
                        self.properties.combatPulse.delayNextAttack(8)
                    }
                }
                Inferno.JAD, Inferno.ZUK_JAD ->
                    if (!getAttribute(self, HEALERS, false) && self.skills.lifepoints <= self.skills.maximumLifepoints / 2) callHealers(self, r)
                Inferno.HURKOT, Inferno.ZUK_HURKOT -> getAttribute<NPC?>(self, HEALING, null)?.let { heal(self, it, r) }
            }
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
