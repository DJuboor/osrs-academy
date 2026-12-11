package content.quest.legends

import content.quest.legends.LegendsQuest.Companion as L
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.rs09.consts.NPCs

/**
 * Nezikchened's three fights and the three dead heroes, from `nezikchened.rs2`, `echned_zekin.rs2` and the heroes'
 * scripts. Every summoned NPC belongs to one player (attribute [OWNER]) and leaves after 500 ticks.
 */
object LegendsCombat {
    const val OWNER = "legends:owner"
    const val FINAL = "legends:final"
    val HEROES = listOf(Triple(NPCs.SAN_TOJALON_936, L.B_DEFEATED_SAN_FINAL, "San Tojalon"), Triple(NPCs.IRVIG_SENAY_937, L.B_DEFEATED_IRVIG_FINAL, "Irvig Senay"),
        Triple(NPCs.RANALPH_DEVERE_938, L.B_DEFEATED_RANALPH_FINAL, "Ranalph Devere"))

    fun spawn(id: Int, at: Location, owner: Player, ticks: Int = 500): NPC {
        val npc = NPC.create(id, at)
        // a tile it can be fought on: beside the totem pole "one east of the player" is the pole itself, and nothing
        // standing on a solid tile can be reached by a melee swing
        if (RegionManager.isClipped(at)) RegionManager.getSpawnLocation(owner, npc)?.let { npc.location = it }
        npc.isRespawn = false
        npc.setAttribute(OWNER, owner.name)
        npc.init()
        GameWorld.Pulser.submit(object : Pulse(ticks) {
            override fun pulse(): Boolean { if (npc.isActive && !npc.inCombat()) npc.clear(); return true }
        })
        return npc
    }

    fun owns(player: Entity, npc: NPC) = player is Player && npc.getAttribute(OWNER, "") == player.name

    private fun demon(player: Player, say: String): NPC {
        val npc = spawn(NPCs.NEZIKCHENED_934, player.location.transform(1, 1, 0), player)
        sendChat(npc, say)
        sendMessage(player, "Nezikchened: $say")
        npc.attack(player)
        return npc
    }

    /** The Book of Binding held open before Ungadulu: the first fight, with nine tenths of your prayer gone. */
    fun summonFromUngadulu(player: Player) {
        if (L.stage(player) == L.FILLED_BOWL) L.setStage(player, L.SUMMONED_NEZIKCHENED_FIRE)
        if (findLocalNPCs(player, intArrayOf(NPCs.NEZIKCHENED_934), 12).any { owns(player, it) }) return
        demon(player, "Your faith will help you little here.")
        sendMessage(player, "A sense of hopelessness fills your body...")
        player.skills.decrementPrayerPoints(player.skills.prayerPoints * 0.9)
    }

    /** Echned Zekin shows what he is, by the dagger returned or the Holy Force spell: the second fight, 18 prayer gone. */
    fun revealAtSource(player: Player, echned: NPC, say: String) {
        sendMessage(player, "A terrible fear comes over you.")
        sendMessage(player, "You feel a terrible sense of loss...")
        player.skills.decrementPrayerPoints(18.0)
        echned.clear()
        demon(player, say)
    }

    /** The totem pole used on the corrupted one: the dead heroes first if Viyeldi was killed, then the demon. */
    fun summonFinal(player: Player) {
        if (L.stage(player) == L.COLLECTED_TOTEM) L.setStage(player, L.SPAWNED_NEZIKCHENED_FINAL)
        if (findLocalNPCs(player, intArrayOf(NPCs.NEZIKCHENED_934, NPCs.SAN_TOJALON_936, NPCs.IRVIG_SENAY_937, NPCs.RANALPH_DEVERE_938), 12).any { owns(player, it) }) return
        val hero = if (L.bit(player, L.B_KILLED_VIYELDI)) HEROES.firstOrNull { !L.bit(player, it.second) } else null
        if (hero != null) {
            sendMessage(player, "Nezikchened: Protectors of source, alive in death, do not rest while this Vacu draws breath!")
            sendMessage(player, "The demon is summoning the dead heroes from the Viyeldi caves!")
            val npc = spawn(hero.first, player.location.transform(1, 0, 0), player)
            npc.setAttribute(FINAL, true)
            sendChat(npc, "Corrupted are we now that Viyeldi is slain...")
            sendMessage(player, "${hero.third}: Bent to this demon's will and forced to bring you pain...")
            npc.attack(player)
            return
        }
        sendMessage(player, "Nezikchened: And now you try to defile my sanctuary... I will teach thee!")
        demon(player, "I'll kill you myself!")
        sendMessage(player, "You feel a great sense of loss...")
        player.skills.decrementPrayerPoints(player.skills.prayerPoints * 0.75)
    }

    fun inLowerCave(l: Location) = l.x in 2368..2431 && l.y in 4672..4735
}

class NezikchenedBehavior : NPCBehavior(NPCs.NEZIKCHENED_934) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val player = attacker as? Player ?: return false
        if (!LegendsCombat.owns(player, self)) {
            if (shouldSendMessage) sendMessage(player, "It's not after you...")
            return false
        }
        if (L.stage(player) !in intArrayOf(L.SUMMONED_NEZIKCHENED_FIRE, L.PUSHED_BOULDER, L.RECEIVED_DAGGER, L.SPAWNED_NEZIKCHENED_FINAL)) {
            if (shouldSendMessage) sendMessage(player, "Your attack glides straight through the demon, as if he isn't even there.")
            return false
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        if (!LegendsCombat.owns(player, self)) return
        val at = player.location
        when {
            L.stage(player) == L.SUMMONED_NEZIKCHENED_FIRE && at.y > 9000 -> {
                L.setStage(player, L.DEFEATED_NEZIKCHENED_FIRE)
                sendMessage(player, "Nezikchened: Ha ha ha... I shall return for you when the time is right.")
                sendMessage(player, "Nezikchened: But I will leave you with a taste of my power...")
                sendMessage(player, "As he finishes the incantation a powerful bolt of energy strikes you.")
                impact(player, core.tools.RandomFunction.random(17))
                sendMessage(player, "The demon's body falls to the floor in a pile of ashes...")
            }
            LegendsCombat.inLowerCave(at) && L.stage(player) in L.HEART_IN_RECESS..L.RECEIVED_DAGGER -> {
                L.setStage(player, L.DEFEATED_NEZIKCHENED_WATER)
                sendMessage(player, "The demon seems very angry now...")
                sendMessage(player, "Nezikchened: You would bite the hand that feeds you?")
                sendMessage(player, "You deliver a final devastating blow to the demon.")
                sendMessage(player, "Nezikchened: Very well, I will ready myself for our next encounter...")
                sendMessage(player, "And its unearthly frame crumbles into dust.")
            }
            L.stage(player) == L.SPAWNED_NEZIKCHENED_FINAL -> {
                L.setStage(player, L.DEFEATED_NEZIKCHENED_FINAL)
                sendMessage(player, "You deliver the final killing blow to the foul demon.")
                sendMessage(player, "Nezikchened: I am beaten by a mere mortal... I will revenge myself upon you...")
                sendChat(player, "Yeah, yeah, yeah! Heard it all before!")
            }
        }
    }
}

/** San Tojalon, Irvig Senay and Ranalph Devere: each gives a piece of the heart crystal below, or serves the demon above. */
class DeadHeroBehavior : NPCBehavior(NPCs.SAN_TOJALON_936, NPCs.IRVIG_SENAY_937, NPCs.RANALPH_DEVERE_938) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        val n = LegendsCombat.HEROES.indexOfFirst { it.first == self.id }
        val hero = LegendsCombat.HEROES[n]
        if (self.getAttribute(LegendsCombat.FINAL, false)) {
            if (!LegendsCombat.owns(player, self)) return
            L.setBit(player, hero.second)
            sendMessage(player, "A nerve tingling scream echoes around you as you slay ${hero.third}.")
            sendMessage(player, "${hero.third}: Forever must I live in this torment till this beast is slain.")
            self.clear()
            LegendsCombat.summonFinal(player)
            return
        }
        val piece = 741 + n
        val smelted = intArrayOf(L.B_SMELTING_CHUNK, L.B_SMELTING_HUNK, L.B_SMELTING_LUMP)[n]
        if (L.stage(player) in L.ENTER_LOWER_DUNGEON until L.HEART_IN_RECESS && L.total(player, piece) == 0 && L.total(player, 744) == 0 && L.total(player, 745) == 0 && !L.bit(player, smelted)) {
            addItemOrDrop(player, piece)
            sendMessage(player, "${hero.third}: You have proved yourself of the honour.")
            sendItemDialogue(player, piece, "A ${arrayOf("chunk", "hunk", "lump")[n]} of crystal forms mid-air and falls to the floor. You place the crystal into your inventory.")
        } else sendMessage(player, "${hero.third}: You have fought the good fight this day.")
    }
}
