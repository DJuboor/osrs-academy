package content.boss.early

import content.boss.early.EarlyBosses.anim
import content.boss.early.EarlyBosses.distance
import content.boss.early.EarlyBosses.land
import content.boss.early.EarlyBosses.oneIn
import content.boss.early.EarlyBosses.roll
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Items

/**
 * Bryophyta, the Moss Giantess, as OSRS's: beside her half her attacks are blows (up to [MELEE], one in [POISON_ONE_IN] that
 * hurts poisons for [POISON]), the rest and all from further off earth blasts (up to [MAGIC]). Once she is down to three
 * quarters of her hitpoints each attack she makes, and each hit on her, has one chance in [SUMMON_ONE_IN] to raise
 * three growthlings, one batch at a time and [SUMMON_APART] ticks apart at least; while any of them lives nothing hurts
 * her. Only an axe or secateurs in hand kills a growthling, at one blow; the logs in her lair have an axe stuck in them.
 */
object Bryophyta {
    const val MELEE = 16
    const val MAGIC = 10
    const val RANGE = 8
    const val POISON = 8
    const val POISON_ONE_IN = 4
    const val SUMMON_ONE_IN = 5
    const val SUMMON_APART = 20
    private const val SUMMONED = "academy:bryophyta:summoned"
    private const val BLOW = 14720
    private const val CAST = 14723

    object Swing : BossSwing() {
        override fun reaches(npc: NPC, p: Entity): Boolean = distance(npc, p) in 1..RANGE && isProjectileClipped(npc, p, false)
        override fun attack(npc: NPC, p: Player) {
            if (EarlyBosses.beside(npc, p) && oneIn(2)) blow(npc, p) else blast(npc, p)
            raise(npc, p, npc.skills.lifepoints)
        }
    }

    private fun blow(npc: NPC, p: Player) {
        npc.animate(anim(BLOW))
        val hit = roll(npc, p, CombatStyle.MELEE, MELEE)
        p.animate(p.properties.defenceAnimation)
        land(npc, p, CombatStyle.MELEE, hit, 1, MELEE)
        if (hit > 0 && oneIn(POISON_ONE_IN)) runWorldTask(1) { if (p.isActive) applyPoison(p, npc, POISON * 5) }
    }

    private fun blast(npc: NPC, p: Player) {
        npc.animate(anim(CAST))
        val lands = 46 + 10 * distance(npc, p).coerceAtLeast(1)
        Projectile.create(npc, p, 139, 43, 31, 51, lands, 16).send()
        playAudio(p, 128)
        val hit = roll(npc, p, CombatStyle.MAGIC, MAGIC)
        p.graphics(Graphics(140, 124, lands))
        playAudio(p, 129, lands)
        land(npc, p, CombatStyle.MAGIC, hit, (lands + 29) / 30, MAGIC)
    }

    fun growthlings(npc: NPC): List<NPC> = Lair.of(npc)?.helpers?.filter { it.isActive && it.skills.lifepoints > 0 }.orEmpty()

    /** The roll for her growthlings, when [left] hitpoints are low enough; true when they came up. */
    fun raise(npc: NPC, p: Player, left: Int): Boolean {
        val visit = Lair.of(npc) ?: return false
        if (left <= 0 || left > npc.skills.maximumLifepoints * 3 / 4 || !oneIn(SUMMON_ONE_IN)) return false
        if (growthlings(npc).isNotEmpty() || GameWorld.ticks - getAttribute(npc, SUMMONED, -SUMMON_APART) < SUMMON_APART) return false
        setAttribute(npc, SUMMONED, GameWorld.ticks)
        visit.helpers.clear()
        val tiles = around(npc).shuffled(core.tools.RandomFunction.RANDOM)
        for (at in tiles.take(3)) {
            val g = NPC.create(EarlyBosses.GROWTHLING, at)
            g.isRespawn = false
            setAttribute(g, KEEPER, visit)
            g.init()
            Graphics.send(Graphics(188), at)
            visit.helpers += g
            g.attack(p)
        }
        playGlobalAudio(npc.centerLocation, 1930)
        return visit.helpers.isNotEmpty()
    }
    const val KEEPER = "academy:growthling:visit"

    /** The tiles within five of her middle that can be walked to from beside her. */
    fun around(npc: NPC): List<Location> {
        val mid = npc.centerLocation
        val seen = LinkedHashSet<Location>(); val open = ArrayDeque<Location>()
        seen += mid; open += mid
        while (open.isNotEmpty()) {
            val at = open.removeFirst()
            for (d in Direction.values()) {
                if (d.stepX != 0 && d.stepY != 0) continue
                val to = at.transform(d.stepX, d.stepY, 0)
                if (to in seen || maxOf(kotlin.math.abs(to.x - mid.x), kotlin.math.abs(to.y - mid.y)) > 5 || !d.canMove(to)) continue
                seen += to; open += to
            }
        }
        return seen.filter { EarlyBosses.gap(npc, it) != (0 to 0) }
    }

    val AXES = setOf(1349, 1351, 1353, 1355, 1357, 1359, 1361, 6739, 13661, Items.SECATEURS_5329, Items.MAGIC_SECATEURS_7409)
    fun prunes(p: Player): Boolean = p.equipment[EquipmentSlot.WEAPON.ordinal]?.id in AXES

    /** An axe or secateurs used on [g], worn or not, kill it too. */
    fun prune(p: Player, g: NPC) {
        if (!g.isActive || g.skills.lifepoints <= 0) return
        p.animate(anim(CHOP))
        setAttribute(g, PRUNED, true)
        sendMessage(p, "You prune the Growthling.")
        g.impactHandler.manualHit(p, g.skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
    }
    const val PRUNED = "academy:growthling:pruned"
    private const val CHOP = 395

    /** The logs: a bronze axe for whoever has none; it is back in them [LOGS_BACK] ticks later. */
    fun takeAxe(p: Player, logs: core.game.node.scenery.Scenery) {
        if (AXES.any { it != Items.SECATEURS_5329 && it != Items.MAGIC_SECATEURS_7409 && (inInventory(p, it) || inEquipment(p, it)) }) { sendDialogue(p, "You already have an axe."); return }
        if (freeSlots(p) < 1) { sendDialogue(p, "You don't have enough inventory space."); return }
        addItem(p, Items.BRONZE_AXE_1351)
        playAudio(p, 2733)
        sendItemDialogue(p, Items.BRONZE_AXE_1351, "You take a bronze axe from the logs.")
        core.game.node.scenery.SceneryBuilder.replace(logs, logs.transform(BARE_LOGS), LOGS_BACK)
    }
    private const val LOGS_BACK = 49
    private const val BARE_LOGS = 5582
}

class BryophytaBehavior : NPCBehavior(EarlyBosses.BRYOPHYTA) {
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = Bryophyta.Swing
    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = 1.025
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target is Player

    /** Each splat of a hit may raise the growthlings, and the rest of the hit then does nothing. */
    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val p = attacker as? Player ?: return
        if (Bryophyta.growthlings(self).isNotEmpty()) { state.neutralizeHits(); return }
        if (state.estimatedHit <= 0) return
        if (Bryophyta.raise(self, p, self.skills.lifepoints - state.estimatedHit)) {
            if (state.secondaryHit > 0) state.secondaryHit = 0
        } else if (state.secondaryHit > 0) Bryophyta.raise(self, p, self.skills.lifepoints - state.estimatedHit - state.secondaryHit)
    }

    override fun onDeathStarted(self: NPC, killer: Entity) { Lair.of(self)?.killed(self) }
}

class GrowthlingBehavior : NPCBehavior(EarlyBosses.GROWTHLING) {
    override fun tick(self: NPC): Boolean {
        val visit = getAttribute<Lair.Visit?>(self, Bryophyta.KEEPER, null)
        if (visit == null || visit.over) { if (self.isActive) self.clear(); return false }
        return true
    }

    override fun takes(self: NPC, hit: Int, state: BattleState?): Int =
        if (getAttribute(self, Bryophyta.PRUNED, false) || state?.attacker.let { it is Player && Bryophyta.prunes(it) }) self.skills.lifepoints else minOf(hit, self.skills.lifepoints - 1)

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val p = attacker as? Player ?: return
        if (Bryophyta.prunes(p)) {
            state.estimatedHit = self.skills.lifepoints
            if (state.secondaryHit > 0) state.secondaryHit = 0
            sendMessage(p, "You prune the Growthling.")
            p.properties.combatPulse.setNextAttack(0)
        } else sendMessage(p, "Cut the growthling down with an axe or secateurs.")
    }
}

class BryophytaListener : InteractionListener {
    override fun defineListeners() {
        on(59613, IntType.SCENERY, "take-axe") { p, node -> Bryophyta.takeAxe(p, node.asScenery()); true }
        onUseWith(IntType.NPC, Bryophyta.AXES.toIntArray(), EarlyBosses.GROWTHLING) { p, _, with -> Bryophyta.prune(p, with.asNpc()); true }
    }
}
