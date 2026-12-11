package content.quest.smokingkills

import content.skill.slayer.SlayerEquipmentFlags
import content.skill.slayer.SlayerUtils
import content.quest.smokingkills.SmokingKills.Companion.ATTR_BOSSES
import content.quest.smokingkills.SmokingKills.Companion.BANSHEE_VOICE
import content.quest.smokingkills.SmokingKills.Companion.IN_DUNGEON
import content.quest.smokingkills.SmokingKills.Companion.MAGIC_PATH_KEY
import content.quest.smokingkills.SmokingKills.Companion.MISTRESS
import content.quest.smokingkills.SmokingKills.Companion.RANGED_PATH_KEY
import content.quest.smokingkills.SmokingKillsListeners.Companion.ATTR_BOSS
import content.quest.smokingkills.SmokingKillsListeners.Companion.ATTR_OWNER
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.tools.RandomFunction

private fun ownerOf(self: NPC): Player? = getAttribute<String?>(self, ATTR_OWNER, null)?.let { Repository.getPlayerByName(it) }

/** A foe that belongs to one player: gone when they are, and nobody else's to attack. */
open class OwnedBehavior(vararg ids: Int = intArrayOf()) : NPCBehavior(*ids) {
    override fun tick(self: NPC): Boolean {
        val name = getAttribute<String?>(self, ATTR_OWNER, null) ?: return true
        val owner = Repository.getPlayerByName(name)
        if (owner == null || !owner.isActive || !owner.location.withinDistance(self.location, 40)) { self.clear(); return true }
        owned(self, owner)
        return true
    }

    open fun owned(self: NPC, owner: Player) {}

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = ownerOf(self) ?: return true
        if (attacker is Player && attacker != owner) {
            if (shouldSendMessage) sendMessage(attacker, "It isn't interested in you.")
            return false
        }
        return true
    }
}

/** A mighty banshee gives up its voice while the quest needs one, and never a second. */
class MightyBansheeBehavior : NPCBehavior(SmokingKillsListeners.MIGHTY_BANSHEE) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val player = killer as? Player ?: return
        if (SmokingKills.stage(player) == IN_DUNGEON && !inInventory(player, BANSHEE_VOICE) && RandomFunction.random(2) == 0) drops.add(Item(BANSHEE_VOICE))
    }
}

/**
 * The Banshee Mistress (level 111, 222 hitpoints): a magical melee, Water Blast now and then, and a scream that goes
 * straight through earmuffs for up to 13 and knocks you off your feet. Under half health she calls her four assassins.
 */
class BansheeMistressBehavior : OwnedBehavior(SmokingKillsListeners.MISTRESS_NPC) {
    override fun owned(self: NPC, owner: Player) {
        if (self.skills.lifepoints * 2 <= self.skills.maximumLifepoints && !getAttribute(self, "called", false)) {
            setAttribute(self, "called", true)
            sendChat(self, "Minions, assist me!")
            for (npc in SmokingKillsListeners.fightNpcs(owner)) {
                if (npc.id != SmokingKillsListeners.ASSASSIN_IDLE || !npc.isActive) continue
                npc.transform(SmokingKillsListeners.ASSASSIN)
                npc.attack(owner)
            }
        }
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler =
        if (RandomFunction.random(4) == 0) CombatStyle.MAGIC.swingHandler else original

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim !is Player || RandomFunction.random(6) != 0) return
        animate(self, 9382)
        state.estimatedHit = RandomFunction.random(14)
        victim.walkingQueue.reset()
        victim.locks.lockMovement(3)
        victim.properties.combatPulse.stop()
        animate(victim, 1572)
        sendMessage(victim, "The mistress's scream cuts through your earmuffs and knocks you off your feet!")
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = ownerOf(self) ?: (killer as? Player) ?: return
        if (SmokingKills.stage(player) == MISTRESS) SmokingKillsListeners.victory(player) else SmokingKillsListeners.endFight(player)
    }
}

/** Her insectoid assassins (level 141): four of them, shooting from the alcoves for up to 18 each once she calls. */
class InsectoidAssassinBehavior : OwnedBehavior(SmokingKillsListeners.ASSASSIN, SmokingKillsListeners.ASSASSIN_IDLE) {
    override fun owned(self: NPC, owner: Player) {
        if (self.id == SmokingKillsListeners.ASSASSIN && !self.inCombat() && SmokingKills.stage(owner) == MISTRESS) self.attack(owner)
    }
}

/** The skeletons and zombies of the tomb's two inner rooms: with all four of a room dead, its mummy warrior rises. */
class TombMinionBehavior : NPCBehavior(7774, 7775, 7789, 7790, 7778, 7815, 7791, 7792) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        val west = self.location.x < 3487
        val attr = if (west) SmokingKillsListeners.ATTR_KILLS_WEST else SmokingKillsListeners.ATTR_KILLS_EAST
        val kills = getAttribute(player, attr, 0) + 1
        setAttribute(player, attr, kills)
        if (kills < 4) return
        val old = getAttribute<NPC?>(player, SmokingKillsListeners.ATTR_MUMMY, null)
        if (old != null && old.isActive) return
        if (inInventory(player, if (west) RANGED_PATH_KEY else MAGIC_PATH_KEY)) return
        // 2009: the warrior stays in its sarcophagus while a protection prayer is on
        if (PROTECTIONS.any { player.prayer.get(it) }) {
            sendMessage(player, "Something stirs in the sarcophagus, then is still. It will not wake while your prayers shield you.")
            return
        }
        sendMessage(player, "You freeze in fear as an evil presence pervades the chamber.")
        lock(player, 2)
        val mummy = SmokingKillsListeners.spawn(player, if (west) SmokingKillsListeners.MUMMY_WEST else SmokingKillsListeners.MUMMY_EAST,
            if (west) Location(3473, 9258, 0) else Location(3502, 9258, 0), true)
        animate(mummy, 5551)
        setAttribute(player, SmokingKillsListeners.ATTR_MUMMY, mummy)
        setAttribute(player, attr, 0)
    }

    companion object {
        val PROTECTIONS = arrayOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_SUMMONING)
    }
}

/** The two mummy warriors (level 54): the west one carries the ranged path key, the east one the magic path key. */
class MummyWarriorBehavior : OwnedBehavior(SmokingKillsListeners.MUMMY_WEST, SmokingKillsListeners.MUMMY_EAST) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.add(Item(if (self.id == SmokingKillsListeners.MUMMY_WEST) RANGED_PATH_KEY else MAGIC_PATH_KEY))
    }
}

/**
 * The four guardians of the lower level and what they call up. Each is fought once, in its cave's own copy, and pays
 * 1,000 Slayer XP whatever the task.
 *  - Monstrous cave crawler (180): ranged, and a poison that cuts through immunity and saps the combat stats.
 *  - Basilisk boss (240): the glare; a mirror shield takes the worst of it but the stats still drain.
 *  - Mightiest turoth (180) and its swarming turoths (89), kurask overlord (240) and its kurask minions (106): only
 *    leaf-bladed weapons, broad ammunition and Magic Dart harm them.
 */
class DungeonGuardianBehavior : OwnedBehavior(7797, 7798, 7799, 7800, 7805, 1611) {
    private fun cave(self: NPC) = Cave.values().firstOrNull { it.boss == self.id }

    override fun owned(self: NPC, owner: Player) {
        val (minion, limit, every) = when (self.id) {
            7800 -> Triple(1611, 4, 20)
            7797 -> Triple(7805, 3, 40)
            else -> return
        }
        if (!self.inCombat()) return
        val clock = getAttribute(self, "summon", 0) + 1
        setAttribute(self, "summon", clock)
        if (clock % every != 0) return
        val mine = getAttribute<ArrayList<NPC>?>(owner, ATTR_BOSS, null) ?: return
        mine.removeIf { !it.isActive }
        if (mine.count { it.id == minion } >= limit) return
        animate(self, if (self.id == 7800) 9411 else 9412)
        mine.add(SmokingKillsListeners.spawn(owner, minion, getPathableRandomLocalCoordinate(self, 3, self.location), true))
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.id == 7798 || attacker !is Player) return
        if (self.id == 7799) {
            if (!SlayerEquipmentFlags.hasMirrorShield(attacker)) state.neutralizeHits()
        } else if (!SlayerUtils.hasBroadWeaponEquipped(attacker, state)) state.neutralizeHits()
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim !is Player) return
        when (self.id) {
            7798 -> if (state.estimatedHit > 0) {
                removeTimer(victim, "poison:immunity")
                applyPoison(victim, self, 30)
                for (skill in CORRODED) victim.skills.updateLevel(skill, -2, 0)
            }
            7799 -> if (SlayerEquipmentFlags.hasMirrorShield(victim)) {
                for (skill in GLARED) victim.skills.updateLevel(skill, -2, 0)
            } else {
                state.estimatedHit = maxOf(state.estimatedHit, 20)
                for (skill in GLARED) victim.skills.updateLevel(skill, -(victim.skills.getStaticLevel(skill) / 4), 0)
                sendMessage(victim, "The basilisk boss's glare saps your strength. A mirror shield would turn it aside.")
            }
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val cave = cave(self) ?: return
        val player = ownerOf(self) ?: (killer as? Player) ?: return
        getAttribute<ArrayList<NPC>?>(player, ATTR_BOSS, null)?.forEach { if (it !== self && it.isActive) it.clear() }
        removeAttribute(player, ATTR_BOSS)
        if (cave.dead(player)) return
        setAttribute(player, ATTR_BOSSES, getAttribute(player, ATTR_BOSSES, 0) or (1 shl cave.ordinal))
        rewardXP(player, Skills.SLAYER, 1000.0)
        sendMessage(player, "You have slain the ${cave.bossName}. Its caves, beyond the barrier, are yours to hunt in.")
    }

    companion object {
        val CORRODED = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.MAGIC, Skills.RANGE, Skills.AGILITY)
        val GLARED = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)
    }
}
