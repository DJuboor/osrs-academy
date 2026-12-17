package content.event.random

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.*
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.Scenery

class GravediggerListeners : InteractionListener {

    companion object {
        /** Solution array<Int> that denotes the actual coffin id to be placed in that order. **/
        const val GRAVEDIGGER_ATTRIBUTE_SOLUTION = "gravedigger:solution"
        /** Current array<Int> that shows what coffin id is laid in the ground. Becomes 0 when empty. **/
        const val GRAVEDIGGER_ATTRIBUTE_CURRENT = "gravedigger:current"
        const val GRAVEDIGGER_ATTRIBUTE_NOT_FIRST_CHAT = "gravedigger:not-first-chat"

        private const val COMPONENT_COFFIN = 141
        private const val COMPONENT_GRAVESTONE = 143

        private const val APRON = 13382
        private const val BONES = 13383
        private const val BOWL = 13384
        private const val CAKE = 13385
        private const val CHEF_HAT = 13386
        private const val SEED_DIBBER = 13387
        private const val AXE = 13388
        private const val KEBAB = 13389
        private const val KNIFE = 13390
        private const val ORE = 13391
        private const val PICKAXE = 13392
        private const val PLANT_POT = 13393
        private const val POT = 13394
        private const val POTATO_SEED = 13395
        private const val SECATEURS = 13396
        private const val SKULL = 13397
        private const val LOGS = 13404

        private const val LUMBERJACK_MARKER = 13398
        // private const val BLANK_MARKER = 13399
        private const val COOK_MARKER = 13400
        private const val MINER_MARKER = 13401
        private const val FARMER_MARKER = 13402
        private const val POTTER_MARKER = 13403

        val OWNER_LIST = intArrayOf(COOK_MARKER, FARMER_MARKER, LUMBERJACK_MARKER, MINER_MARKER, POTTER_MARKER)
        val OWNERS = arrayOf(
            intArrayOf(SKULL, CAKE, CHEF_HAT, KEBAB), // COOK Models Items.COFFIN_7587
            intArrayOf(SKULL, SEED_DIBBER, POTATO_SEED, SECATEURS), // FARMER Models Items.COFFIN_7588
            intArrayOf(SKULL, AXE, KNIFE, LOGS), // LUMBERJACK Models Items.COFFIN_7589
            intArrayOf(SKULL, APRON, ORE, PICKAXE), // MINER Models Items.COFFIN_7590
            intArrayOf(SKULL, BOWL, PLANT_POT, POT), // POTTER Models Items.COFFIN_7591
        )

        private val BEND_DOWN = Animation.create(827)

    }

    override fun defineListeners() {
        on(Scenery.MAUSOLEUM_12731, IntType.SCENERY, "deposit") { player, _ ->
            openDialogue(player, object : DialogueFile(){
                override fun handle(componentID: Int, buttonID: Int) {
                    when(stage){
                        // https://www.youtube.com/watch?v=STsaIKFy9tQ
                        0 -> sendDialogueLines(player,"Don't forget that when you have completed this event you will be", "deposited where you left, so only deposit items that you can do", "without when you get back.").also { stage++ }
                        1 -> openDepositBox(player).also { end() }
                    }
                }
            })
            return@on true
        }

        // Take coffin out of grave.
        on(intArrayOf(Scenery.GRAVE_12721, Scenery.GRAVE_12722, Scenery.GRAVE_12723, Scenery.GRAVE_12724, Scenery.GRAVE_12725), IntType.SCENERY, "take-coffin") { player, node ->
            val current = getAttribute(player, GRAVEDIGGER_ATTRIBUTE_CURRENT, intArrayOf(0,0,0,0,0))
            if (!addItem(player, current[node.id - 12721])) {
                sendMessage(player, "You don't have enough space in your inventory.")
                return@on true
            }
            current[node.id - Scenery.GRAVE_12721] = 0 // Remove 12721 to offset down to 0,1,2,3,4 for index.
            setAttribute(player, GRAVEDIGGER_ATTRIBUTE_CURRENT, current)
            replaceScenery(node as core.game.node.scenery.Scenery, node.id + 5, -1)
            sendMessage(player, "You take the coffin from the grave.")
            animate(player, BEND_DOWN)
            return@on true
        }

        // Place coffin into grave.
        onUseWith(IntType.SCENERY, intArrayOf(Items.COFFIN_7587, Items.COFFIN_7588, Items.COFFIN_7589, Items.COFFIN_7590, Items.COFFIN_7591), Scenery.GRAVE_12726, Scenery.GRAVE_12727, Scenery.GRAVE_12728, Scenery.GRAVE_12729, Scenery.GRAVE_12730) { player, used, with ->
            val current = getAttribute(player, GRAVEDIGGER_ATTRIBUTE_CURRENT, intArrayOf(0,0,0,0,0))
            if (!removeItem(player, used)) {
                return@onUseWith true
            }
            current[with.id - Scenery.GRAVE_12726] = used.id // Remove 12726 to offset down to 0,1,2,3,4 for index.
            setAttribute(player, GRAVEDIGGER_ATTRIBUTE_CURRENT, current)
            replaceScenery(with as core.game.node.scenery.Scenery, with.id - 5, -1)
            sendMessage(player, "You put the coffin into the grave.")
            animate(player, BEND_DOWN)
            return@onUseWith true
        }

        // Read gravestones.
        on(intArrayOf(Scenery.GRAVESTONE_12716, Scenery.GRAVESTONE_12717, Scenery.GRAVESTONE_12718, Scenery.GRAVESTONE_12719, Scenery.GRAVESTONE_12720), IntType.SCENERY, "read") { player, node ->
            if (content.activity.courtcases.CrimeScenes.operate(player, node, "read")) return@on true // academy: Court Cases' crime scene copy of the graveyard
            val solution = getAttribute<IntArray?>(player, GRAVEDIGGER_ATTRIBUTE_SOLUTION, null) ?: return@on true // not Leo's guest
            sendMessage(player, "You examine the gravestone. It shows...")
            val coffinId = solution[node.id - Scenery.GRAVESTONE_12716]

            player.packetDispatch.sendModelOnInterface(OWNER_LIST[coffinId - Items.COFFIN_7587], COMPONENT_GRAVESTONE, 2, 0)

            openInterface(player, COMPONENT_GRAVESTONE)
            return@on true
        }

        // View coffin contents.
        on(intArrayOf(Items.COFFIN_7587, Items.COFFIN_7588, Items.COFFIN_7589, Items.COFFIN_7590, Items.COFFIN_7591), IntType.ITEM, "check") { player, node ->
            val newArray = IntArray(5) { BONES } + OWNERS[node.id - 7587] // Make 9 items with 5 BONES and whatever items.
            newArray.shuffle()
            for (i in 0..8) {
                player.packetDispatch.sendModelOnInterface(newArray[i], COMPONENT_COFFIN, i + 3, 0)
            }
            openInterface(player, COMPONENT_COFFIN)
            return@on true
        }

    }
}