package content.scenery

import core.api.*
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Things about the world with one small answer each. The sand, the winch, the combat camp's dummy and the empty crate are the
 * 2004 scripts'; the rat traps and Edgeville's wall the 2009 and RuneScape wikis'; the mirror and the jail door OSRS's.
 */
class OldCurios : InteractionListener {
    override fun defineListeners() {
        // Shilo Village's sand, by the size of the pile; a bucket takes one lot
        val piles = mapOf(2977 to "large", 2978 to "medium", 2979 to "small")
        on(piles.keys.toIntArray(), IntType.SCENERY, "look") { player, node -> sendMessage(player, "This looks like a ${piles[node.id]} pile of sand."); return@on true }
        onUseWith(IntType.SCENERY, Items.BUCKET_1925, *piles.keys.toIntArray()) { player, used, with ->
            if (!removeItem(player, used)) return@onUseWith true
            animate(player, 895)
            addItem(player, Items.BUCKET_OF_SAND_1783)
            sendMessage(player, "You scoop some sand into your bucket.")
            if (with.id == 2979) removeScenery(with as Scenery) else replaceScenery(with as Scenery, with.id + 1, 100)
            return@onUseWith true
        }

        on(255, IntType.SCENERY, "operate") { player, _ -> sendMessage(player, "It seems the winch is jammed - I can't move it."); return@on true } // the Fishing Trawler's

        on(2038, IntType.SCENERY, "hit") { player, _ -> // King Lathas's training camp
            val hits = getAttribute(player, "/save:lathas-dummy", 0)
            when {
                player.getSwingHandler(false).type == CombatStyle.RANGE -> sendMessage(player, "You can't use ranged attacks on the dummy.")
                hits >= 6 -> sendMessage(player, "There's no more to learn from hitting this dummy.")
                else -> {
                    setAttribute(player, "/save:lathas-dummy", hits + 1)
                    lock(player, 3)
                    animate(player, player.properties.attackAnimation)
                    rewardXP(player, Skills.ATTACK, 50.0)
                    sendMessage(player, "You hit the dummy.")
                }
            }
            return@on true
        }

        on(64, IntType.SCENERY, "hide-in") { player, _ -> // at Keep Le Faye: back to Catherby by ship
            sendDialogueOptions(player, "Would you like to hide inside the crate?", "Yes.", "No.")
            addDialogueAction(player) { _, button ->
                closeDialogue(player)
                if (button == 2) shipped(player)
            }
            return@on true
        }

        on(intArrayOf(10290, 10291), IntType.SCENERY, "take") { player, node -> // a rat trap: it goes off and stays where it is
            animate(player, 832)
            impact(player, 3)
            sendMessage(player, "The trap snaps shut on your fingers!")
            if (node.id == BAITED && freeSlots(player) > 0) { addItem(player, Items.CHEESE_1985); replaceScenery(node as Scenery, 10290, 100) }
            return@on true
        }

        on(16708, IntType.SCENERY, "admire") { player, _ -> // the Moonclan's tall mirror
            emote(player, listOf(Emotes.YES, Emotes.NO, Emotes.BOW, Emotes.THINK, Emotes.WAVE, Emotes.LAUGH, Emotes.DANCE).random())
            sendChat(player, "Lookin' good!")
            return@on true
        }

        on(intArrayOf(29360, 29362), IntType.SCENERY, "push") { player, node -> // the small room in Edgeville Dungeon
            handleAutowalkDoor(player, node as Scenery)
            return@on true
        }

        on(40186, IntType.SCENERY, "open") { player, _ -> sendMessage(player, "The door is locked."); return@on true } // Port Sarim's jail
        on(40186, IntType.SCENERY, "pick-lock") { player, node ->
            animate(player, 537)
            lock(player, 2)
            if (RandomFunction.random(2) == 0) { rewardXP(player, Skills.THIEVING, 0.5); sendMessage(player, "You fail to pick the lock."); return@on true }
            rewardXP(player, Skills.THIEVING, 4.0)
            sendMessage(player, "You manage to pick the lock.")
            handleAutowalkDoor(player, node as Scenery)
            return@on true
        }

        // the Ship Yard's charter ship: its plank, aboard and ashore
        on(17396, IntType.SCENERY, "cross") { player, _ -> teleport(player, ClimbActionHandler.landing(Location.create(2998, 3032, 1))); return@on true }
        on(17397, IntType.SCENERY, "cross") { player, _ -> teleport(player, ClimbActionHandler.landing(Location.create(3001, 3032, 0))); return@on true }

        // a bell that fetches the stall's keeper, Tindel Marchant
        on(5831, IntType.SCENERY, "ring-bell") { player, node ->
            val tindel = findLocalNPC(player, 1799)
            if (tindel == null) sendMessage(player, "Nobody comes.") else InteractionListeners.run(tindel.id, IntType.NPC, "talk-to", player, tindel)
            return@on true
        }
    }

    private fun shipped(player: Player) {
        lock(player, 12)
        val told = listOf("You climb inside the crate and wait.", "You feel the crate being lifted.", "You feel the ship start to move.", "The ship comes to a stop.", "You feel the crate being put down.")
        queueScript(player, 0) { stage ->
            if (stage < told.size) { player.dialogueInterpreter.sendPlainMessage(true, told[stage]); return@queueScript delayScript(player, 2) }
            closeDialogue(player)
            teleport(player, CATHERBY)
            return@queueScript stopExecuting(player)
        }
    }

    companion object {
        const val BAITED = 10291
        val CATHERBY: Location = Location.create(2802, 3441, 0)
    }
}
