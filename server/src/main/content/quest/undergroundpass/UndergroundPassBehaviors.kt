package content.quest.undergroundpass

import content.quest.undergroundpass.UndergroundPass.Companion.ATTR_BLOOD
import content.quest.undergroundpass.UndergroundPass.Companion.HAVE_DOLL
import content.quest.undergroundpass.UndergroundPass.Companion.IBAN_DEAD
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The creatures of the Underground Pass: what they drop for the quest, who they turn on, and what can't be fought.
 * Their talk is in UndergroundPassDialogues; the scenery around them in UndergroundPassListeners and IbansLairListeners.
 */

/** Sir Jerro, Sir Carl and Sir Harry carry the three crests the second well wants; once Iban is gone they remember you. */
class PaladinBehavior : NPCBehavior(NPCs.SIR_JERRO_988, NPCs.SIR_CARL_989, NPCs.SIR_HARRY_990) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.add(Item(when (self.id) { NPCs.SIR_JERRO_988 -> Items.PALADINS_BADGE_1488; NPCs.SIR_CARL_989 -> Items.PALADINS_BADGE_1489; else -> Items.PALADINS_BADGE_1490 }))
    }

    override fun tick(self: NPC): Boolean {
        if (GameWorld.ticks % 5 == 0 && !self.inCombat()) {
            val target = RegionManager.getLocalPlayers(self.location, 3).firstOrNull { isQuestComplete(it, content.data.Quests.UNDERGROUND_PASS) && !it.inCombat() }
            if (target != null) { sendChat(self, "You again... die Zamorakian scum!"); self.attack(target) }
        }
        return true
    }
}

/** Disciples of Iban wear his robes and drop them; anyone near the temple not in robes is an impostor to them. */
class DiscipleBehavior : NPCBehavior(NPCs.DISCIPLE_OF_IBAN_1002) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.add(Item(Items.ZAMORAK_ROBE_1033))
        drops.add(Item(Items.ZAMORAK_ROBE_1035))
    }

    override fun tick(self: NPC): Boolean {
        if (GameWorld.ticks % 5 == 0 && !self.inCombat()) {
            val target = RegionManager.getLocalPlayers(self.location, 3).firstOrNull { !wearingRobes(it) && !it.inCombat() }
            if (target != null) { sendChat(self, "An impostor... Die, scum!"); self.attack(target) }
        }
        return true
    }

    companion object {
        fun wearingRobes(player: Player) = inEquipment(player, Items.ZAMORAK_ROBE_1033) && inEquipment(player, Items.ZAMORAK_ROBE_1035)
    }
}

/** Kalrag's blood is the doll's second element: it soaks in as he dies, if you carry the doll. */
class KalragBehavior : NPCBehavior(NPCs.KALRAG_997) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        sendMessage(player, "Kalrag slumps to the floor...")
        if (UndergroundPass.stage(player) < HAVE_DOLL || getAttribute(player, ATTR_BLOOD, false)) return
        if (!UndergroundPass.hasDoll(player)) {
            sendMessage(player, "Poison flows from the corpse, but without the doll it seeps away into the rock.")
            return
        }
        sendMessage(player, "Poison flows from the corpse over the soil.")
        sendMessage(player, "You smear the doll of Iban in the poisoned flood...")
        sendMessage(player, "It smells horrible.")
        UndergroundPass.smear(player, ATTR_BLOOD)
    }
}

/** Doomion, Othainian and Holthion keep Iban's shadow: each drops its amulet. */
class IbanDemonBehavior : NPCBehavior(NPCs.OTHAINIAN_998, NPCs.DOOMION_999, NPCs.HOLTHION_1000) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.add(Item(when (self.id) { NPCs.OTHAINIAN_998 -> Items.AMULET_OF_OTHANIAN_1497; NPCs.DOOMION_999 -> Items.AMULET_OF_DOOMION_1498; else -> Items.AMULET_OF_HOLTHION_1499 }))
    }
}

/** Lord Iban can't be fought: in his temple he hurls spells that throw you back to the door. */
class IbanBehavior : NPCBehavior(NPCs.LORD_IBAN_1003) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "Iban's magic shields him. Only the witch's doll can undo him.")
        return false
    }

    override fun tick(self: NPC): Boolean {
        if (GameWorld.ticks % 3 != 0) return true
        for (player in RegionManager.getLocalPlayers(self.location, 12)) {
            if (!TEMPLE.insideBorder(player.location) || UndergroundPass.stage(player) >= IBAN_DEAD || player.isTeleporting || player.locks.isMovementLocked) continue  // not while the well's script plays
            if (RandomFunction.random(3) != 0) continue
            self.faceTemporary(player, 2)
            spawnProjectile(self, player, IBAN_BLAST_PROJECTILE)
            runTask(player, 2) {
                impact(player, RandomFunction.random(3, 8))
                sendMessage(player, "Iban's magic throws you back across the temple!")
                teleport(player, TEMPLE_DOOR_INSIDE)
            }
        }
        return true
    }

    companion object {
        const val IBAN_BLAST_PROJECTILE = 88
        val TEMPLE = ZoneBorders(2128, 4641, 2142, 4654, 1)
        val TEMPLE_DOOR_INSIDE = Location(2142, 4647, 1)
        val TEMPLE_DOOR_OUTSIDE = Location(2145, 4647, 1)
    }
}

/** The caged half-soulless, the boulder, the unicorn and the witch's cat are not fights. */
class PassBystanderBehavior : NPCBehavior(NPCs.HALF_SOULLESS_991, NPCs.BOULDER_986, NPCs.UNICORN_987, NPCs.WITCHS_CAT_993) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, when (self.id) {
            NPCs.HALF_SOULLESS_991 -> "It's caged; there's no fighting it."
            NPCs.BOULDER_986 -> "It's a boulder."
            NPCs.UNICORN_987 -> "The unicorn is caged. You can't reach it."
            else -> "That would be cruel."
        })
        return false
    }
}
