package content.quest.whileguthixsleeps

import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import content.area.lumbridge.TormentedDemonNPC
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Graphics

/**
 * The quest's fights. Each spawns its foes for the one player (no respawn, "wgs:owner" names whose fight it is),
 * watches them, and moves the quest on when the last falls; leaving or dying ends the fight and it can be started
 * again from the same NPC or place.
 */
object WgsFights {
    const val OWNER = "wgs:owner"
    private const val FIGHTING = "wgs:fighting"

    fun spawn(player: Player, id: Int, at: Location, attack: Boolean = true): NPC {
        // Surok's fighting form has a class of its own in Bork's lair (NPC.create), where nobody can strike him
        val npc = if (id == W.SUROK_FIGHT) NPC(id, at) else NPC.create(id, at)
        npc.isRespawn = false
        npc.isWalks = true
        setAttribute(npc, OWNER, player.username)
        npc.init()
        if (attack) runTask(npc, 2) { if (npc.isActive && player.isActive) npc.attack(player) }
        return npc
    }

    fun ownedBy(npc: NPC, player: Player) = getAttribute(npc, OWNER, "") == player.username

    /**
     * Watches [foes]; [won] runs once all are dead, the fight is dropped when the player dies, leaves or wanders off. On
     * the world's clock: the player's own scripts stop at death, which would leave the foes standing.
     */
    fun watch(player: Player, foes: List<NPC>, allies: List<NPC> = emptyList(), won: () -> Unit) {
        val start = player.location
        setAttribute(player, FIGHTING, true)
        submitWorldPulse(object : Pulse(2) {
            override fun pulse(): Boolean {
                val beaten = foes.all { !it.isActive || DeathTask.isDead(it) }
                val gone = !player.isActive || DeathTask.isDead(player) || !player.location.withinDistance(start, 32)
                if (!beaten && !gone) return false
                removeAttribute(player, FIGHTING)
                if (beaten) won() else (foes + allies).forEach { if (it.isActive) it.clear() }
                return true
            }
        })
    }

    /** Taverley, upstairs: two assassins come up the stairs. */
    fun assassins(player: Player) {
        if (Q.stage(player) != Q.ASSASSINS || getAttribute(player, FIGHTING, false)) return
        val foes = listOf(spawn(player, W.ASSASSIN, Location.create(2913, 3450, 1)), spawn(player, W.ASSASSIN, Location.create(2912, 3448, 1)))
        watch(player, foes) {
            Q.setStage(player, Q.FIND_MOVARIO)
            WgsTalk.play(player, "The Crux Eqal/Talking to Thaerisk after killing the assassins", W.THAERISK)
        }
    }

    /** McGrubor's Wood: two mercenary axemen and a mercenary mage on Idria and the Guardians. */
    fun mercenaries(player: Player) {
        if (Q.stage(player) != Q.MERCENARIES || getAttribute(player, FIGHTING, false)) return
        val base = W.MCGRUBORS
        val foes = listOf(
            spawn(player, W.MERC_AXEMAN, base.transform(-2, 1, 0)), spawn(player, W.MERC_AXEMAN, base.transform(2, 1, 0)),
            spawn(player, W.MERC_MAGE, base.transform(0, 3, 0)),
        )
        watch(player, foes) {
            Q.setStage(player, Q.MEET_IDRIA)
            sendMessage(player, "The last of the mercenaries falls. Idria wants a word.")
        }
    }

    /** The Dark Squall's room: Surok Magis, hurt only by magic and not through a powered staff. */
    fun surok(player: Player) {
        if (Q.stage(player) != Q.CATACOMBS || getAttribute(player, FIGHTING, false)) return
        val surok = spawn(player, W.SUROK_FIGHT, W.SQUALL_SPOT)
        watch(player, listOf(surok)) {
            Q.setFlag(player, "surok-beaten")
            fallen(player)
            sendMessage(player, "Surok Magis collapses. Now is the time to plant the teleorb.")
        }
    }

    /** Surok where he fell, for as long as the player stays in the room; he goes when they leave it or log out. */
    fun fallen(player: Player) {
        if (core.game.world.map.RegionManager.getLocalNPCs(W.SQUALL_SPOT, 10).any { it.id == W.SUROK_CAUGHT && ownedBy(it, player) }) return
        val caught = spawn(player, W.SUROK_CAUGHT, W.SQUALL_SPOT, attack = false)
        caught.isWalks = false
        submitWorldPulse(object : Pulse(5) {
            override fun pulse(): Boolean {
                if (player.isActive && player.location.withinDistance(W.SQUALL_SPOT, 16)) return false
                if (caught.isActive) caught.clear()
                return true
            }
        })
    }

    /** Before the mysterious stone: the Balance Elemental, which turns melee, ranged and magic in turn. */
    fun balance(player: Player) {
        if (Q.stage(player) != Q.BALANCE || getAttribute(player, FIGHTING, false)) return
        val e = spawn(player, W.BALANCE_ELEMENTAL[0], W.BESIDE_STONE)
        watch(player, listOf(e)) {
            Q.setFlag(player, "balance-beaten")
            WgsTalk.play(player, "RS:The mysterious stone/Battling the Balance Elemental/Upon dying", W.BALANCE_ELEMENTAL[0])
        }
    }

    /**
     * Movario and Darve behind a player who touched the Stone of Jas, to talk to again when their talk broke off; gone
     * when Lucien comes or the player leaves. Where they stand is chosen here: the sources say only "behind the player".
     */
    fun finders(player: Player) {
        val here = RegionManager.getLocalNPCs(W.BESIDE_STONE, 10).any { it.id == W.MOVARIO_STONE && ownedBy(it, player) }
        if (Q.stage(player) != Q.STONE_OF_JAS || here) return
        val two = listOf(spawn(player, W.MOVARIO_STONE, W.BESIDE_STONE.transform(-1, 1, 0), attack = false), spawn(player, W.DARVE_STONE, W.BESIDE_STONE.transform(-1, -1, 0), attack = false))
        two.forEach { it.isWalks = false }
        submitWorldPulse(object : Pulse(2) {
            override fun pulse(): Boolean {
                if (player.isActive && Q.stage(player) == Q.STONE_OF_JAS && player.location.withinDistance(W.BESIDE_STONE, 32)) return false
                two.forEach { if (it.isActive) it.clear() }
                return true
            }
        })
    }

    /** Lucien's parting gift: two tormented demons, with Idria and the Guardians beside the player. */
    fun demons(player: Player) {
        if (Q.stage(player) != Q.DEMONS || getAttribute(player, FIGHTING, false)) return
        val at = W.BESIDE_STONE
        val foes = listOf(spawn(player, W.TORMENTED_DEMON, at.transform(-2, 2, 0)), spawn(player, W.TORMENTED_DEMON, at.transform(2, 2, 0)))
        val idria = spawn(player, W.IDRIA, at.transform(-1, -1, 0), attack = false)
        val guards = listOf(spawn(player, W.GUARDIAN_FIGHTER, at.transform(1, -1, 0), attack = false), spawn(player, W.GUARDIAN_FIGHTER, at.transform(0, -2, 0), attack = false))
        empower(player)
        runTask(player, 3) { guards.zip(foes).forEach { (g, d) -> if (g.isActive && d.isActive) g.attack(d) } }
        watch(player, foes, guards + idria) {
            Q.setFlag(player, "demons-beaten")
            sendMessage(player, "The tormented demons fall. Idria is waiting.")
            runWorldTask(200) { (guards + idria).forEach { if (it.isActive) it.clear() } }
        }
    }

    private val JAS_SKILLS = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)
    const val JAS_LEVEL = 255
    private const val JAS = "wgs:jas"

    /**
     * The Stone of Jas' power in a player who touched it: every combat stat but prayer stands at 255, and so do the
     * hitpoints, seconds after a blow, for as long as the demons are fought (the 2009 walkthrough).
     */
    private fun empower(player: Player) {
        registerLogoutListener(player, JAS) { p -> weaken(p) }
        submitWorldPulse(object : Pulse(3) {
            override fun pulse(): Boolean {
                if (!player.isActive) return true
                if (!getAttribute(player, FIGHTING, false) || DeathTask.isDead(player)) {
                    clearLogoutListener(player, JAS)
                    weaken(player)
                    return true
                }
                for (skill in JAS_SKILLS) if (player.skills.getLevel(skill) != JAS_LEVEL) player.skills.setLevel(skill, JAS_LEVEL)
                player.skills.lifepoints = JAS_LEVEL
                return false
            }
        })
    }

    private fun weaken(player: Player) {
        for (skill in JAS_SKILLS) player.skills.setLevel(skill, player.skills.getStaticLevel(skill))
        player.skills.lifepoints = player.skills.lifepoints.coerceAtMost(player.skills.maximumLifepoints)
    }

    /**
     * The quest helper's next blow in the temple's two fights: the Balance Elemental with the prayer against the form it
     * is in, the nearest tormented demon with the weapon of [weapons] (melee, range) it does not pray against.
     */
    fun nextBlow(player: Player, weapons: Map<*, *>): Map<String, Any>? {
        val foe = RegionManager.getLocalNPCs(player.location, 20).filter { ownedBy(it, player) && !DeathTask.isDead(it) && (it.id in W.BALANCE_ELEMENTAL || it is TormentedDemonNPC) }
            .minByOrNull { it.location.getDistance(player.location) } ?: return null
        val weapon = weapons[if (foe is TormentedDemonNPC && foe.properties.protectStyle == CombatStyle.MELEE) "range" else "melee"] ?: return null
        val blow = mapOf("npc" to foe.name, "x" to foe.location.x, "y" to foe.location.y, "wield" to weapon, "switch" to true)
        val form = W.BALANCE_ELEMENTAL.indexOf(foe.id)
        return if (form < 0) blow else blow + ("pray" to listOf("Protect from Missiles", "Protect from Melee", "Protect from Magic")[form])
    }
}

/** The temple's own tormented demons are the quest's reward: until then they leave a player be, and only the two Lucien leaves fight. */
class TormentedDemonGuard : NPCBehavior(W.TORMENTED_DEMON, 8358) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        target !is Player || Q.stage(target) >= Q.COMPLETE || WgsFights.ownedBy(self, target)
}

/** Surok in the Dark Squall's room: only spells hurt him, and not those cast through a powered staff. */
class SurokFightBehavior : NPCBehavior(W.SUROK_FIGHT) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && !WgsFights.ownedBy(self, attacker)) return false
        if (style != CombatStyle.MAGIC) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, "Surok's dark magic turns your blow aside. Only magic will hurt him.")
            return false
        }
        return true
    }

    override fun tick(self: NPC): Boolean {
        val t = getAttribute(self, "wgs:t", 0) + 1
        setAttribute(self, "wgs:t", t)
        val target = self.properties.combatPulse.getVictim()
        if (t % 25 == 0 && target is Player) {
            // the lit explosive: thrown at the player's feet, three ticks to step away
            val at = target.location
            sendChat(self, "Take this!")
            runTask(self, 3) { if (target.location.withinDistance(at, 1)) impact(target, 15 + core.tools.RandomFunction.random(10)) }
        }
        return true
    }
}

/**
 * The Balance Elemental's three forms (ranged, melee, magic: 8281-8283, its first attack ranged) change every so often
 * with its life points kept, and at two thirds and one third of its life it speaks (the transcript's lines) and weakens the player's stats.
 */
class BalanceElementalBehavior : NPCBehavior(*W.BALANCE_ELEMENTAL) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        attacker !is Player || WgsFights.ownedBy(self, attacker)

    override fun tick(self: NPC): Boolean {
        val t = getAttribute(self, "wgs:t", 0) + 1
        setAttribute(self, "wgs:t", t)
        if (t % 20 == 0) {
            val next = W.BALANCE_ELEMENTAL[(W.BALANCE_ELEMENTAL.indexOf(self.id) + 1) % 3]
            val fighting = self.properties.combatPulse.getVictim()
            self.transformWithHpCarryover(next)
            fighting?.let { self.attack(it) }
        }
        val left = self.skills.lifepoints.toDouble() / self.skills.maximumLifepoints
        val victim = self.properties.combatPulse.getVictim() as? Player
        if (victim != null) {
            if (left <= 2.0 / 3 && getAttribute(self, "wgs:two", false) == false) {
                setAttribute(self, "wgs:two", true)
                drain(victim)
                WgsTalk.play(victim, "RS:The mysterious stone/Battling the Balance Elemental/Upon reaching 2/3 health", self.id)
            } else if (left <= 1.0 / 3 && getAttribute(self, "wgs:one", false) == false) {
                setAttribute(self, "wgs:one", true)
                drain(victim)
                WgsTalk.play(victim, "RS:The mysterious stone/Battling the Balance Elemental/Upon reaching 1/3 health", self.id)
            }
        }
        return true
    }

    private fun drain(p: Player) {
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)) {
            val now = p.skills.getLevel(skill)
            p.skills.setLevel(skill, (now - now / 10).coerceAtLeast(1))
        }
        p.graphics(Graphics(110))
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {}
}
