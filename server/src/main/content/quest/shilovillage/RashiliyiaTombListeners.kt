package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_BONES_IN_DOOR
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_DEFEATED_NAZA
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_DEFEAT_NAZA
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_ENTER_BERVI
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_ENTER_W_BEADS
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_GET_CORPSE
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_UNLOCK_RASHI
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_UNLOCK_TOMB
import content.quest.shilovillage.UndeadOneNPCBehavior
import core.api.*
import core.api.utils.PlayerCamera
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.global.action.PickupHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.system.task.Pulse
import core.game.world.GameWorld.Pulser
import core.game.world.map.Direction
import core.game.world.map.Location
import core.tools.RandomFunction
import core.tools.minutesToTicks
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery


/**
 * Shilo Village, listeners for Rashiliyia's tomb.
 */

class RashiliyiaTombListeners : InteractionListener {

    companion object {
        // the bone doors that you need to add bones to
        private val BONE_DOORS = intArrayOf(
            Scenery.TOMB_DOORS_2246, // left door,  0 bones
            Scenery.TOMB_DOORS_2247, // right door, 0 bones
            Scenery.TOMB_DOORS_2248, // left door,  1 bone
            Scenery.TOMB_DOORS_2249, // left door,  2 bones
            Scenery.TOMB_DOORS_2250, // right door, 1 bone
        )

        // tracks the logout listener for the dynamic region of the tomb
        const val ATTR_IN_RASHI_TOMB = "shilo_in_rashi_tomb"

        fun nextBoss(player: Player) {
            val base = player.location.region.baseLocation
            val nazNPC = when (getAttribute(player, ATTR_DEFEATED_NAZA, 0)) { // 0, 1, 2, 3 for how many stages of Naz you've defeated
                0 -> NPCs.NAZASTAROOL_507
                1 -> NPCs.NAZASTAROOL_508
                2 -> NPCs.NAZASTAROOL_509
                else -> NPCs.NAZASTAROOL_507 // falling back to else allows you to fight him again if you've lost Rashiliyia's remains
            }
            val lilNazX = core.game.node.entity.npc.NPC.create(nazNPC, base.transform(11, 12, 0))
            lilNazX.isRespawn = false
            lilNazX.isAggressive = true

            queueScript(player, 0, QueueStrength.STRONG) { stage ->
                when (stage) {
                    0 -> {
                        lilNazX.init()
                        face(lilNazX, player)
                        return@queueScript delayScript(player, 2)
                    }

                    1 -> {
                        lilNazX.attack(player)
                        return@queueScript stopExecuting(player)
                    }
                }
                return@queueScript stopExecuting(player)
            }
        }
    }

    override fun defineListeners() {

        // the covered up doors
        on(intArrayOf(Scenery.FOLIAGE_37404, Scenery.FOLIAGE_37405), IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the foliage...")
            sendMessage(player, "...and reveal an ancient doorway set into the side of the hill!")
            setVarbit(player, ShiloVillage.RASH_TOMB_DOOR_VB, 1, true)
            return@on true
        }

        // after you search the foliage and uncover the doors
        on(intArrayOf(Scenery.ANCIENT_DOOR_37438, Scenery.ANCIENT_DOOR_37440), IntType.SCENERY, "search") { player, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            sendDialogue(player, "Examining the door, you see that it has a very strange lock. You're shocked to find that it seems to be made out of bone!")
            if (stage in SHILO_ENTER_BERVI..SHILO_GET_CORPSE) setAttribute(player, ShiloVillage.ATTR_FOUND_RASHI_TOMB, true)
            return@on true
        }

        // after you search the foliage and uncover the doors
        on(intArrayOf(Scenery.ANCIENT_DOOR_37438, Scenery.ANCIENT_DOOR_37440), IntType.SCENERY, "open") { player, _ ->
            sendDialogue(player, "There seems to be some sort of recepticle on the door. Perhaps it needs a key?") // recepticle is authentic
            return@on true
        }

        // use key to open door. authentically, you must use the key on the door. how many players will whine that the door doesn't simply open???...
        // the doors are two multilocs (37446 at 2917,3091 and 37447 at 2916,3091, varbit 4882): a use-with arrives with the parent id
        onUseWith(IntType.SCENERY, Items.BONE_KEY_605, Scenery.ANCIENT_DOOR_37438, Scenery.ANCIENT_DOOR_37440, 37446, 37447) { player, _, _ ->
            if (getVarbit(player, ShiloVillage.RASH_TOMB_DOOR_VB) < 1) { sendMessage(player, "There is nothing here but foliage."); return@onUseWith true }
            if (getVarbit(player, ShiloVillage.RASH_TOMB_DOOR_VB) >= 2) { sendMessage(player, "The doors are already open."); return@onUseWith true }
            sendMessage(player, "You try the bone key with the lock.")
            queueScript(player, 1) { _ ->
                sendMessage(player, "A shimmering light dances over the doors, before you can blink, the doors creak open.")
                setVarbit(player, ShiloVillage.RASH_TOMB_DOOR_VB, 2, true)
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }

        // enter the tomb after you search the foliage and uncover the doors and unlock them with the key
        on(intArrayOf(Scenery.ANCIENT_DOOR_37442, Scenery.ANCIENT_DOOR_37444), IntType.SCENERY, "enter") { player, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)

            teleport(player, Location(2929, 9525, 0))
            sendDialogue(player, "The doors close behind you with the sound of crunching bone. Before you stretches a winding tunnel blocked by an ancient gate.")
            setVarbit(player, ShiloVillage.RASH_TOMB_DOOR_VB, 1, true)
            if (stage == SHILO_ENTER_BERVI) setQuestStage(player, Quests.SHILO_VILLAGE, SHILO_UNLOCK_RASHI)

            // player gets ambushed by Rashiliyia's ghost if they aren't wearing beads of the dead on entry
            if (!inEquipment(player, Items.BEADS_OF_THE_DEAD_616)) {
                rashiAmbush(player)
            }

            return@on true
        }

        // exit from tomb. need to use key on door to escape
        on(Scenery.TOMB_EXIT_2243, IntType.SCENERY, "open") { player, _ ->
            if (inEquipment(player, Items.BEADS_OF_THE_DEAD_616)) {
                sendMessage(player, "The Beads of the Dead start to glow...")
            }
            sendMessage(player, "The door seems to be locked!")
            queueScript(player, 1, QueueStrength.STRONG) { stage ->
                when (stage) {
                    0 -> {
                        sendChat(player, "Oh no, I'm going to be stuck in here forever!")
                        return@queueScript delayScript(player, 4)
                    }

                    1 -> {
                        sendChat(player, "How will I ever get out!")
                        return@queueScript delayScript(player, 4)
                    }

                    2 -> {
                        sendChat(player, "I'm too young to die!")
                        return@queueScript delayScript(player, 1)
                    }

                    3 -> {
                        if (!inEquipment(player, Items.BEADS_OF_THE_DEAD_616)) {
                            rashiAmbush(player)
                        }
                        return@queueScript stopExecuting(player)
                    }
                }
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // exit from tomb
        on(Scenery.TOMB_EXIT_2243, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "You can see a small recepticle, not unlike the one on the opposite side of the door!") // 'recepticle' authentic
            return@on true
        }

        // use key to open door. authentically, you must use the key on the door. how many players will whine that the door doesn't simply open???...
        onUseWith(IntType.SCENERY, Items.BONE_KEY_605, Scenery.TOMB_EXIT_2243) { player, _, _ ->
            sendMessage(player, "You unlock the door with the key.")
            queueScript(player, 1) { _ ->
                sendMessage(player, "The doors creak open revealing bright daylight.")
                sendMessage(player, "You walk outside into the warmth of the jungle heat.")
                if (!isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                    sendMessage(player, "You get a sense that something seems incomplete.")
                }
                teleport(player, Location(2917, 3092, 0))
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }

        // rocks to climb up/down
        on(Scenery.ROCKS_2257, IntType.SCENERY, "climb") { player, _ ->
            // success chance is unknown, but I'm copying the same chance from Bervirius's Tomb
            val successChance = RandomFunction.getSkillSuccessChance(40.0, 98.0, getDynLevel(player, Skills.AGILITY))
            val succeed = RandomFunction.random(0.0, 100.0) < successChance
            val base = player.location.region.baseLocation
            val goingDown = player.location.y > base.transform(49, 41, 0).y

            val topLoc = base.transform(48, 44, 0)
            val midLoc = base.transform(49, 41, 0)
            val lowLoc = base.transform(48, 39, 0)

            // authentically you just appear to walk down the slope
            queueScript(player, 0, QueueStrength.SOFT) { stage ->
                when (stage) {
                    0 -> {
                        if (goingDown) sendMessage(player, "You carefully try to pick your way down the rocks.")
                        else sendMessage(player, "You carefully try to pick your way up the rocks.")
                        return@queueScript delayScript(player, 1)
                    }

                    1 -> {
                        // fuck all forcemovement someone please make a nicer system to work with this looks like shit
                        forceMove(player, player.location, midLoc, 0, 60, Direction.getDirection(player.location, midLoc))
                        if (!succeed && goingDown) sendMessage(player, "You fall!")
                        return@queueScript delayScript(player, 3)
                    }

                    2 -> {
                        if (goingDown) forceMove(player, player.location, lowLoc, 0, 60, Direction.getDirection(player.location, lowLoc))
                        else forceMove(player, player.location, topLoc, 0, 60, Direction.getDirection(player.location, topLoc))
                        return@queueScript delayScript(player, 3)
                    }

                    3 -> {
                        if (goingDown) {
                            // you can't fall on the way up
                            if (!succeed) {
                                sendMessage(player, "You take damage!")
                                sendChat(player, "Ooooff!")
                                impact(player, 2)
                            }
                            sendMessage(player, "You manage to carefully clamber down.")
                        } else {
                            sendMessage(player, "You carefully try to pick your way up the rocks.")
                        }
                        return@queueScript stopExecuting(player)
                    }
                }
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // metal gates, need beads of the dead to pass
        on(intArrayOf(Scenery.ANCIENT_METAL_GATE_2255, Scenery.ANCIENT_METAL_GATE_2256), IntType.SCENERY, "open") { player, node ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (inEquipment(player, Items.BEADS_OF_THE_DEAD_616)) {
                sendMessage(player, "The Beads of the Dead start to glow...")
                handleAutowalkDoor(player, node.asScenery())
                if (stage == SHILO_UNLOCK_RASHI) setQuestStage(player, Quests.SHILO_VILLAGE, SHILO_ENTER_W_BEADS)
            } else sendDialogue(player, "The gate seems locked. Maybe you should try searching it.") // needs authentic text
            return@on true
        }

        // metal gates, need beads of the dead to pass
        on(intArrayOf(Scenery.ANCIENT_METAL_GATE_2255, Scenery.ANCIENT_METAL_GATE_2256), IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "There is an ancient symbol on the gate. It looks like a human figure with something around its neck. It looks pretty scary.")
            return@on true
        }

        // bone doors, need to add bones to
        on(BONE_DOORS, IntType.SCENERY, "open") { player, node ->
            val bones = getAttribute(player, ATTR_BONES_IN_DOOR, 0)
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (bones == 3 || isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                handleAutowalkDoor(player, node.asScenery())
                if (stage == SHILO_ENTER_W_BEADS) setQuestStage(player, Quests.SHILO_VILLAGE, SHILO_UNLOCK_TOMB)
            } else sendDialogue(player, "This door is completely sealed, it is very ornately carved.")
            return@on true
        }

        // bone doors, need to add bones to
        on(BONE_DOORS, IntType.SCENERY, "search") { player, _ ->
            val bones = getAttribute(player, ATTR_BONES_IN_DOOR, 0)
            when (bones) {
                1 -> sendDialogue(player, "The door is ornately carved with depictions of skeletal warriors. You notice that some of the skeletal warriors depictions are not complete.Instead, there are recesses where some of the bones should be. There are two recesses.")
                2 -> sendDialogue(player, "The door is ornately carved with depictions of skeletal warriors. You notice that some of the skeletal warriors depictions are not complete.Instead, there are recesses where some of the bones should be. There is one recess.")
                3 -> sendDialogue(player, "The door is ornately carved with depictions of skeletal warriors. All the skeletons are complete. It looks as if you could walk through this door.")
                else -> sendDialogue(player, "The door is ornately carved with depictions of skeletal warriors. You notice that some of the skeletal warriors depictions are not complete. Instead, there are recesses where some of the bones should be. There are three recesses.")
            }
            return@on true
        }

        // using bones with doors
        onUseWith(IntType.SCENERY, Items.BONES_526, *BONE_DOORS) { player, used, _ ->
            val boneAmt = getAttribute(player, ATTR_BONES_IN_DOOR, 0)

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "There are no more recesses to fill, you filled them all.")
                return@onUseWith true
            }

            when (boneAmt) {
                0 -> {
                    if (removeItem(player, used)) {
                        setAttribute(player, ATTR_BONES_IN_DOOR, 1)
                        sendMessage(player, "You carefully place a bone in the door...")
                        sendItemDialogue(player, Items.BONES_526, "You place the bone into the skeletal door and it fits. There are two recesses left now.")
                        sendMessage(player, "You fit the bone into the recess.")
                    }
                }

                1 -> {
                    if (removeItem(player, used)) {
                        setAttribute(player, ATTR_BONES_IN_DOOR, 2)
                        sendMessage(player, "You carefully place a bone in the door...")
                        sendItemDialogue(player, Items.BONES_526, "You place the bone into the skeletal door and it fits. There is just one recess left now.")
                        sendMessage(player, "You fit the bone into the recess.")
                    }
                }

                2 -> {
                    if (removeItem(player, used)) {
                        setAttribute(player, ATTR_BONES_IN_DOOR, 3)
                        sendMessage(player, "You carefully place a bone in the door...")
                        openDialogue(player, object : DialogueLabeller() {
                            override fun addConversation() {
                                item(Items.BONES_526.asItem(), "You place the bone into the last recess on the skeletal door and it fits.", "All the recesses are filled...")
                                line("The door seems to change slightly. Two depictions", "of skeletal warriors turn their heads towards you.", "They are alive! The Skeletons wrench themselves free", "of the door. Stepping out of the door, with grinning", "teeth they push the huge doors open.")
                            }
                        })
                        sendMessage(player, "You fit the bone into the recess.")
                    }
                }

                else -> sendDialogue(player, "There are no more recesses to fill, you filled them all.")
            }

            updateBoneDoors(player)
            return@onUseWith true
        }

        // rashi's dolmen
        on(Scenery.TOMB_DOLMEN_2258, IntType.SCENERY, "look-at", "search") { player, node ->
            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendMessage(player, "You have already completed this quest.")
                sendMessage(player, "Rashiliyia's remains have been put to rest.")
                return@on true
            }

            // check if you've lost the corpse
            if (!hasAnItem(player, Items.RASHILIYIA_CORPSE_609).exists()) {
                openDialogue(player, object : DialogueLabeller() {
                    override fun addConversation() {
                        line("You touch the dolmen, and the ground starts to shake. You hear an", "unearthly voice booming and you step away from the dolmen in", "anticipation.")
                        exec { player, _ ->
                            queueScript(player, 0, QueueStrength.STRONG) { stage ->
                                when (stage) {
                                    0 -> {
                                        // what the fuck do all these values mean
                                        PlayerCamera(player).shake(
                                            cameraType = 0,
                                            jitter = 10,
                                            amplitude = 10,
                                            frequency = 10,
                                            speed = 200
                                        )
                                        return@queueScript delayScript(player, 5)
                                    }

                                    1 -> {
                                        PlayerCamera(player).reset()
                                        nextBoss(player)
                                        return@queueScript stopExecuting(player)
                                    }
                                }
                                return@queueScript stopExecuting(player)
                            }
                        }
                    }
                }, NPC(NPCs.NAZASTAROOL_507)) // pass an NPC because otherwise the exec function freaks out
            } else sendDialogue(player, "You find nothing of interest.") // need authentic text
            return@on true
        }

        // fake coins spawn undead ones if you are a greedy fuck. Authentically, telegrab can be used to take them, per OSRS wiki
        on(Items.COINS_617, IntType.GROUNDITEM, "take") { player, _ ->
            val base = player.location.region.baseLocation
            sendMessage(player, "As soon as you touch the coins you hear the grinding sound of bones against stone")
            sendMessage(player, "as you see skeletons and zombies rising up out of the ground.")
            sendMessage(player, "The coins turn to dust in your hands.")

            // the specifics of this ambush need a source
            val spawns = arrayOf(
                intArrayOf(NPCs.UNDEAD_ONE_505, 38, 32),
                intArrayOf(NPCs.UNDEAD_ONE_5356, 35, 33),
                intArrayOf(NPCs.UNDEAD_ONE_504, 34, 32),
                intArrayOf(NPCs.UNDEAD_ONE_5353, 36, 29),
            )

            for ((id, x, y) in spawns) {
                val npc = core.game.node.entity.npc.NPC.create(id, base.transform(x, y, 0))
                npc.isWalks = true
                npc.isRespawn = false
                npc.init()
                npc.attack(player)
                visualize(npc, -1, UndeadOneNPCBehavior.UNDEAD_APPEAR_GFX)
            }
            return@on false
        }

        // special message when you take the corpse
        on(Items.RASHILIYIA_CORPSE_609, IntType.GROUNDITEM, "take") { player, node ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            sendItemDialogue(player, Items.RASHILIYIA_CORPSE_609.asItem(), "You take the mummified remains of a human female. You feel certain that these are Rashiliyia's remains. You carefully place the remains in your inventory.")
            if (stage == SHILO_DEFEAT_NAZA) setQuestStage(player, Quests.SHILO_VILLAGE, SHILO_GET_CORPSE)

            // before you ask, Temple of Ikov also does this with the arma staff
            PickupHandler.take(player, node as GroundItem)
            return@on true
        }

        // dropping the corpse
        on(Items.RASHILIYIA_CORPSE_609, IntType.ITEM, "drop") { player, node ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    item(node.asItem(), "The remains of Rashiliyia look quite delicate. You sense that a spirit needs to be put to rest. Are you sure that you want to drop the remains?")
                    options(
                        DialogueOption("yes", "Yes, I am sure.", skipPlayer = true),
                        DialogueOption("end", "No, I'll keep hold of the remains.", skipPlayer = true),
                    )

                    label("yes")
                    exec { player, _ -> removeItem(player, node) }
                    npc("You have my gratitude for releasing me, there is still much that needs to be done before Shilo Village is utterly destroyed. Please excuse me, I have plans and people to execute!")
                    line("The figure turns and soars away quickly disapearing into the distance.")
                    goto("end")
                }
            }, NPC(NPCs.RASHILIYIA_506))
            return@on true
        }
    }

    // handles the updating of the bone doors as bones are placed
    fun updateBoneDoors(player: Player) {
        val base = player.location.region.baseLocation
        val leftDoor = getScenery(base.transform(12, 8, 0))
        val rightDoor = getScenery(base.transform(13, 8, 0))
        val bones = getAttribute(player, ATTR_BONES_IN_DOOR, 0)

        // TODO: replace pulse with queueWorldScript or a better version of replaceScenery that allows 'into'

        // resets the doors after 2 minutes
        val doorPulse = object : Pulse(minutesToTicks(2)) {
            override fun pulse(): Boolean {
                if (leftDoor != null) replaceScenery(leftDoor, Scenery.TOMB_DOORS_2246, -1)
                if (rightDoor != null) replaceScenery(rightDoor, Scenery.TOMB_DOORS_2247, -1)

                // return true stops the pulse
                return true
            }
        }

        Pulser.submit(doorPulse)

        if (leftDoor != null && rightDoor != null) {
            when (bones) {
                1 -> replaceScenery(rightDoor, Scenery.TOMB_DOORS_2250, -1)

                2 -> {
                    replaceScenery(rightDoor, Scenery.TOMB_DOORS_2250, -1)
                    replaceScenery(leftDoor, Scenery.TOMB_DOORS_2248, -1)
                }

                3 -> {
                    replaceScenery(rightDoor, Scenery.TOMB_DOORS_2250, -1)
                    replaceScenery(leftDoor, Scenery.TOMB_DOORS_2249, -1)
                }
            }
        }
    }

    // if the player enters or exits the tomb without wearing beads of the dead, they are ambushed by the spirit of Rashiliyia
    fun rashiAmbush(player: Player) {
        queueScript(player, 2, QueueStrength.SOFT) {
            val base = player.location.region.baseLocation
            val rashi = core.game.node.entity.npc.NPC.create(NPCs.RASHILIYIA_506, base.transform(50, 52, 0))
            rashi.init()

            queueScript(rashi, 1, QueueStrength.SOFT) { stage ->
                when (stage) {
                    0 -> {
                        lock(player, 4)
                        sendChat(rashi, "Which non-kin dares enter my tomb?")
                        face(rashi, player)
                        face(player, rashi)
                        return@queueScript delayScript(rashi, 6)
                    }

                    1 -> {
                        sendChat(rashi, "Let me squeeze the life from your mortal frame.")
                        sendMessage(player, "You feel invisible hands starting to choke you...")
                        sendChat(player, "* Gaaaa.... *")
                        impact(player, 3)
                        return@queueScript delayScript(rashi, 6)
                    }

                    2 -> {
                        sendChat(rashi, "My minions will finish thee!")
                        return@queueScript delayScript(rashi, 4)
                    }

                    3 -> {
                        val spawns = arrayOf(
                            intArrayOf(NPCs.UNDEAD_ONE_505, 50, 49),
                            intArrayOf(NPCs.UNDEAD_ONE_5356, 47, 50),
                            intArrayOf(NPCs.UNDEAD_ONE_504, 48, 47),
                        )

                        for ((id, x, y) in spawns) {
                            val npc = core.game.node.entity.npc.NPC.create(id, base.transform(x, y, 0))
                            npc.isWalks = true
                            npc.isRespawn = false
                            npc.init()
                            npc.attack(player)
                            visualize(npc, -1, UndeadOneNPCBehavior.UNDEAD_APPEAR_GFX)
                        }
                        return@queueScript delayScript(rashi, 2)
                    }

                    4 -> {
                        rashi.clear()
                        return@queueScript stopExecuting(rashi)
                    }
                }
                return@queueScript stopExecuting(rashi)
            }
            return@queueScript stopExecuting(player)
        }
    }
}