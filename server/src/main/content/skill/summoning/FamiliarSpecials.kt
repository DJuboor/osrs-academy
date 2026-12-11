package content.skill.summoning

import content.skill.summoning.Familiar
import content.skill.summoning.FamiliarSpecial
import core.api.applyPoison
import core.api.produceGroundItem
import core.api.stun
import core.game.node.entity.Entity
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * Animations and graphics were taken from the cache. A familiar's own sequences share its attack animation's
 *   skeleton, and its effect spot animations sit right after those sequences. None of these was seen in game.
 * | Special | Anim | Cast | Projectile | Impact |
 * |---|---|---|---|---|
 * | Acorn Missile | 7855 | 1361 | 1362 | 1363 |
 * | Doomsphere | 7974 | — | 1478 | 1479 |
 * | Ebon Thunder | 7986 | 1494 | 1492 | 1493 |
 * | Mantis Strike | 8072 | — | 1379 | 1380 |
 * | Spike Shot | 7787 | — | 1426 | 1428 |
 * | Swamp Plague | 8223 | 1460 | 1461 | 1462 |
 * | Deadly Claw | 8043 | none found | none found | none found |
 * | Sandstorm | 8517 | 1350 | 1349 (upstream's commented code) | — |
 * Feather headdress colour order is taken as the cache order: 12210, 12213, 12216, 12219, 12222.
 */

/**
 * The specials upstream left returning false (the scroll did nothing). Numbers are the 2009 wiki's where it gave one
 * (Acorn Missile 17 to three, Doomsphere 16, Spike Shot 18, Sandstorm five targets); the rest are scaled from the
 * later wiki's figures at the same ratio (Ebon Thunder 22, Swamp Plague 18, Deadly Claw 3 x 17). Animation and
 * graphic ids come from the cache: each familiar's own sequences (same skeleton as its attack) and the spot
 * animations whose effect sequences sit beside them.
 */
object FamiliarSpecials {

    private fun fire(f: Familiar, target: Entity, anim: Int, cast: Int, projectile: Int, max: Int, impact: Int) {
        f.faceTemporary(target, 2)
        f.animate(Animation.create(anim))
        if (cast > 0) f.graphics(Graphics.create(cast))
        if (projectile > 0) Projectile.magic(f, target, projectile, 40, 36, 51, 10).send()
        f.sendFamiliarHit(target, max, if (impact > 0) Graphics.create(impact) else null)
    }

    /** Opponents beside [target] the familiar may also hit, nearest first, up to [extra]. */
    private fun around(f: Familiar, target: Entity, radius: Int, extra: Int): List<Entity> =
        RegionManager.getLocalNPCs(target.location, radius)
            .filter { it !== target && it !is Familiar && it.isActive && f.canCombatSpecial(it, false) }
            .sortedBy { it.location.getDistance(target.location) }
            .take(extra)

    /** Giant ent, Acorn Missile: up to 17 to the target and two more beside it; acorns sometimes fall. */
    @JvmStatic
    fun acornMissile(f: Familiar, special: FamiliarSpecial): Boolean {
        val target = special.target ?: return false
        if (!f.canCombatSpecial(target)) return false
        val all = listOf(target) + around(f, target, 1, 2)
        f.animate(Animation.create(7855))
        f.graphics(Graphics.create(1361))
        for (e in all) {
            Projectile.magic(f, e, 1362, 40, 36, 51, 10).send()
            f.sendFamiliarHit(e, 17, Graphics.create(1363))
        }
        if (RandomFunction.random(4) == 0) produceGroundItem(f.owner, Items.ACORN_5312, 1, target.location)
        return true
    }

    /** Karamthulhu overlord, Doomsphere: a water blast of up to 16. */
    @JvmStatic
    fun doomsphere(f: Familiar, special: FamiliarSpecial): Boolean {
        val target = special.target ?: return false
        if (!f.canCombatSpecial(target)) return false
        fire(f, target, 7974, -1, 1478, 16, 1479)
        return true
    }

    /** Lava titan, Ebon Thunder: up to 22, and a player hit loses a tenth of their special attack energy. */
    @JvmStatic
    fun ebonThunder(f: Familiar, special: FamiliarSpecial): Boolean {
        val target = special.target ?: return false
        if (!f.canCombatSpecial(target)) return false
        fire(f, target, 7986, 1494, 1492, 22, 1493)
        if (target is Player) {
            val s = target.settings
            s.specialEnergy = maxOf(0, s.specialEnergy - 10)
        }
        return true
    }

    /** Praying mantis, Mantis Strike: up to 17, binds the target for three ticks and drains a player's prayer. */
    @JvmStatic
    fun mantisStrike(f: Familiar, special: FamiliarSpecial): Boolean {
        val target = special.target ?: return false
        if (!f.canCombatSpecial(target)) return false
        fire(f, target, 8072, -1, 1379, 17, 1380)
        target.walkingQueue.reset()
        target.locks.lockMovement(3)
        if (target is Player) target.skills.decrementPrayerPoints(maxOf(1.0, target.skills.getStaticLevel(Skills.PRAYER) * 0.05))
        return true
    }

    /** Spirit dagannoth, Spike Shot: up to 18; a hit stuns for two ticks. */
    @JvmStatic
    fun spikeShot(f: Familiar, special: FamiliarSpecial): Boolean {
        val target = special.target ?: return false
        if (!f.canCombatSpecial(target)) return false
        fire(f, target, 7787, -1, 1426, 18, 1428)
        GameWorld.Pulser.submit(object : Pulse(2 + (f.location.getDistance(target.location) * 0.5).toInt(), f, target) {
            override fun pulse(): Boolean {
                if (target.isActive && RandomFunction.random(2) == 0) stun(target, 2)
                return true
            }
        })
        return true
    }

    /** Spirit kalphite, Sandstorm: up to five opponents around the owner, 2 each. */
    @JvmStatic
    fun sandstorm(f: Familiar, special: FamiliarSpecial): Boolean {
        val first = special.target
        val near = RegionManager.getLocalNPCs(f.owner.location, 6)
            .filter { it !is Familiar && it.isActive && f.canCombatSpecial(it, false) }
            .sortedBy { it.location.getDistance(f.owner.location) }
        val targets = (listOfNotNull(first?.takeIf { f.canCombatSpecial(it, false) }) + near).distinct().take(5)
        if (targets.isEmpty()) {
            if (first != null) f.canCombatSpecial(first) // its message
            return false
        }
        f.animate(Animation.create(8517))
        f.graphics(Graphics.create(1350))
        for (e in targets) {
            Projectile.magic(f, e, 1349, 40, 36, 50, 5).send()
            f.sendFamiliarHit(e, 2)
        }
        return true
    }

    /** Swamp titan, Swamp Plague: up to 18 and poisons. */
    @JvmStatic
    fun swampPlague(f: Familiar, special: FamiliarSpecial): Boolean {
        val target = special.target ?: return false
        if (!f.canCombatSpecial(target)) return false
        fire(f, target, 8223, 1460, 1461, 18, 1462)
        applyPoison(target, f.owner, 20)
        return true
    }

    /** Talon beast, Deadly Claw: three magic hits of up to 17. */
    @JvmStatic
    fun deadlyClaw(f: Familiar, special: FamiliarSpecial): Boolean {
        val target = special.target ?: return false
        if (!f.canCombatSpecial(target)) return false
        f.faceTemporary(target, 2)
        f.animate(Animation.create(8043))
        repeat(3) { f.sendFamiliarHit(target, 17) }
        return true
    }

    /**
     * The 2009 right-click attacks: the smoke devil's Flames (an instant fire spell for 2 Summoning points) and the void
     * torcher's Strike (an instant attack, a point harder than its normal swing), at the owner's opponent.
     */
    @JvmStatic
    fun instantAttack(player: Player, f: Familiar, bonus: Int, summoningCost: Int) {
        val combat = player.properties.combatPulse
        val target = combat.getVictim() ?: player.getAttribute<Entity>("combat-attacker", null)
        if (target == null || (!combat.isAttacking && !player.inCombat())) {
            player.sendMessage("Your familiar can only attack when you're in combat.")
            return
        }
        if (!f.canCombatSpecial(target)) return
        if (summoningCost > 0) {
            if (player.skills.getLevel(Skills.SUMMONING) < summoningCost) {
                player.sendMessage("You don't have enough Summoning points left to do that.")
                return
            }
            player.skills.updateLevel(Skills.SUMMONING, -summoningCost, 0)
        }
        val max = f.properties.combatPulse.style.swingHandler.calculateHit(f, target, 1.0)
        f.faceTemporary(target, 2)
        f.animate(f.properties.attackAnimation)
        f.sendFamiliarHit(target, max + bonus)
        f.setAttribute("special-delay", GameWorld.ticks + 3)
    }
}
