package content.quest.regicide

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.skill.smithing.FurnaceOptionPlugin
import content.quest.regicide.Regicide.Companion.ATTR_GUARD_FED
import content.quest.regicide.Regicide.Companion.FOREST_LORE
import content.quest.regicide.Regicide.Companion.FOUND_TRACKS
import content.quest.regicide.Regicide.Companion.HAVE_LETTER
import content.quest.regicide.Regicide.Companion.TRACKER_HELPING
import content.quest.regicide.Regicide.Companion.TYRAS_DEAD
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

typealias REG = Regicide

/**
 * Every object Regicide touches, in the order the quest is walked: the Well of Voyage and the well back up from the
 * cavern below, the tracks at Tyras's old camp, the sulphur and tar of the poisoned lake, the furnace and the pestle for
 * the quicklime and sulphur, the Rimmington still, the bomb's assembly, the catapult, the tent flap, and the gate of
 * Arandar. Dense forest and the traps stay in RovingElvesObstacles/IsafdarZone (the forest is gated there on this quest).
 */
class RegicideListeners : InteractionListener {

    companion object {
        // The post-quest temple (a second copy of Iban's lair, base 1984,4672) holds the Well of Voyage
        val WELL_ROOM_ARRIVE = Location(2010, 4711, 1)      // beside the well, coming back up
        val PASSAGE_ARRIVE = Location(2340, 9622, 0)        // beside the well in the cavern under Isafdar
        val CAMP_AMBUSH = Location(2190, 3161, 0)           // just inside the camp's north corridor
        const val WELL_OF_VOYAGE = 4004
        const val WELL_BELOW = 4005
        const val TRACKS = 3941
        const val TAR = 3975
        const val TENT_FLAP = 3980
        const val STILL = 4026
        val SULPHUR = intArrayOf(3962, 3963, 3964)
        val HUGE_GATE = intArrayOf(3944, 3945)
        /** The Tyras camp catapult is varbit-driven (4443): the three columns and the children they show. */
        val CATAPULT = intArrayOf(3976, 3977, 3978, 29436, 29437, 29438, 29439, 29440, 29441, 29442, 29443, 29444)
        const val PROTRUDING_ROCKS = 3927
        const val SMALL_FURNACE = 3994   // Tyras camp's, not in the smelting list
        val FURNACES = FurnaceOptionPlugin.SmeltUseWithHandler.furnaceIDS + SMALL_FURNACE
        const val COAL_FOR_STILL = 5
        private const val GRIND = 364

        /** The leaf-trap pits under Isafdar (the 2x2 rock tiles you stand on) and the surface tile each climbs out to. */
        val PITS = mapOf(
            Location(2313, 9656, 0) to Location(2209, 3201, 0),
            Location(2336, 9656, 0) to Location(2274, 3172, 0),
            Location(2354, 9643, 0) to Location(2274, 3261, 0),
            Location(2354, 9656, 0) to Location(2267, 3201, 0),
        )

        /** The rocks in a leaf-trap pit lead back up beside the leaves; false if [node] is not one of the pits' rocks. */
        fun climbOutOfPit(player: Player, node: Node): Boolean {
            val l = node.location
            val up = PITS.entries.firstOrNull { (pit, _) -> l.x in pit.x..pit.x + 1 && l.y in pit.y..pit.y + 1 && l.z == 0 }?.value ?: return false
            sendMessage(player, "You climb out of the pit.")
            teleport(player, up)
            return true
        }

        fun wearingGloves(player: Player) = getItemFromEquipment(player, EquipmentSlot.HANDS) != null

        private val CAMP_BURNS = listOf("You load the barrel bomb onto the catapult...", "...and light the fuse with your tinderbox.", "You pull the release lever.",
            "The barrel arcs high over the trees...", "...and lands square on the king's pavilion!", "A huge explosion rocks the camp as the tent goes up in a ball of flame.",
            "Shouts of alarm rise from the camp. King Tyras is dead.")

        private const val LEFT = 55
        private const val RIGHT = 66
        private fun page(first: Int, vararg lines: String) = Page(*lines.mapIndexed { i, line -> BookLine(line, first + i) }.toTypedArray())
        /** The Big Book of Bangs, by Mel Achy (the OSRS transcript; no 2009 copy survives). */
        private val BANGS = arrayOf(
            PageSet(
                page(LEFT, "Introduction:", "", "In my travels, I have", "witnessed many explosive", "creations. One of", "particular note, is fire",
                    "oil. Used in the far east,", "fire oil has an incredible", "explosive capability.", "However, it also sticks to", "anything it touches."),
                page(RIGHT, "The following pages detail", "the required ingredients", "to create fire oil, along", "with the process of", "combining them.")
            ),
            PageSet(
                page(LEFT, "Quicklime:", "", "This is a highly caustic", "compound. It is created", "by the endothermic", "reaction of heating",
                    "limestone. Ensure it is", "crushed before use. To", "avoid bodily harm, suitable", "containers and hand", "protection should be used."),
                page(RIGHT, "Sulphur:", "", "Also known as yellow", "crystals. Odourless,", "insoluble and brittle as a", "solid. But as gas, quite",
                    "toxic, preventing", "respiration. Like", "quicklime, it should be", "crushed before use.")
            ),
            PageSet(
                page(LEFT, "Naphtha:", "", "A colourless, flammable", "solvent. One of the more", "volatile fractions of the", "fractional distillation of", "coal tar."),
                page(RIGHT, "Preparation:", "", "The quicklime, sulphur and", "naphtha can be mixed at", "any time. A large", "container, such as a",
                    "barrel, is recommended for", "holding them in.", "Once combined, exposure to", "a naked flame will result", "in an instant reaction so")
            ),
            PageSet(
                page(LEFT, "great care must be taken.", "A fuse of some sort should", "be used to provide a", "suitable delay."),
                page(RIGHT)
            )
        )
    }

    override fun defineListeners() {
        // The Well of Voyage, in the room that was Iban's temple, and the well in the cavern under Isafdar
        on(WELL_OF_VOYAGE, IntType.SCENERY, "climb-down") { player, _ ->
            if (!REG.started(player)) sendMessage(player, "The well is dark and silent. The King's magi have not finished their work on it.")
            else {
                lock(player, 4)
                sendMessage(player, "You climb into the Well of Voyage...")
                runTask(player, 2) { teleport(player, PASSAGE_ARRIVE); sendMessage(player, "...and come out in a cavern far to the west.") }
            }
            return@on true
        }
        on(WELL_BELOW, IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 4)
            sendMessage(player, "You climb into the well...")
            runTask(player, 2) { teleport(player, WELL_ROOM_ARRIVE); sendMessage(player, "...and come out by the Well of Voyage, under the mountains.") }
            return@on true
        }

        // The tracks at the west end of Tyras's old camp
        on(TRACKS, IntType.SCENERY, "follow") { player, _ ->
            val stage = REG.stage(player)
            when {
                stage < TRACKER_HELPING -> sendMessage(player, "Some footprints lead off west into the trees.")
                stage == TRACKER_HELPING -> { sendDialogue(player, "You try to follow the footprints but they lead into impassable woodland."); REG.setStage(player, FOUND_TRACKS) }
                stage == FOUND_TRACKS -> sendDialogue(player, "You try to follow the footprints but they lead into impassable woodland.")
                else -> sendMessage(player, "The footprints lead west into the dense forest. You know what to look for now.")
            }
            return@on true
        }

        // The poisoned lake's shore: sulphur to take, tar for a barrel
        on(SULPHUR, IntType.SCENERY, "take") { player, _ ->
            if (freeSlots(player) == 0) sendMessage(player, "You don't have enough room to take the sulphur.")
            else { addItem(player, Items.SULPHUR_3209); sendMessage(player, "You take a piece of sulphur.") }
            return@on true
        }
        // the tar lies in the swamp: it is used from the shore, not stood beside
        setDest(IntType.SCENERY, intArrayOf(TAR), "take", "use") { entity, _ -> entity.location }
        on(TAR, IntType.SCENERY, "take") { player, _ -> sendMessage(player, "The tar is thick and sticky. You'd need a barrel to carry any."); return@on true }
        onUseWith(IntType.SCENERY, Items.BARREL_3216, TAR) { player, barrel, tar ->
            if (player.location.getDistance(tar.location) > 3.0) { sendMessage(player, "You need to be closer to the tar."); return@onUseWith true }
            if (removeItem(player, Item(barrel.id, 1))) {
                addItem(player, Items.BARREL_OF_COAL_TAR_3220)
                sendMessage(player, "You fill the barrel with coal tar.")
            }
            return@onUseWith true
        }

        // Quicklime: limestone heated in any furnace, with gloves on
        onUseWith(IntType.SCENERY, Items.LIMESTONE_3211, *FURNACES) { player, limestone, _ ->
            if (!removeItem(player, Item(limestone.id, 1))) return@onUseWith true
            if (wearingGloves(player)) {
                sendMessage(player, "You heat the limestone in the furnace. It glows white hot...")
                sendMessage(player, "...and you take it out as quicklime.")
                addItem(player, Items.QUICKLIME_3213)
            } else {
                sendMessage(player, "You heat the limestone in the furnace. It glows white hot and burns your bare hands!")
                sendChat(player, "Ouch!")
                impact(player, RandomFunction.random(4, 8))
            }
            return@onUseWith true
        }
        // Ground sulphur and a pot of quicklime, with a pestle and mortar
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.SULPHUR_3209) { player, _, sulphur ->
            if (removeItem(player, Item(sulphur.id, 1))) {
                animate(player, GRIND)
                addItem(player, Items.GROUND_SULPHUR_3215)
                sendMessage(player, "You grind the sulphur to a fine yellow powder.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.QUICKLIME_3213) { player, _, quicklime ->
            if (!inInventory(player, Items.EMPTY_POT_1931)) sendMessage(player, "You need an empty pot to hold the ground quicklime.")
            else if (removeItem(player, Item(quicklime.id, 1)) && removeItem(player, Item(Items.EMPTY_POT_1931, 1))) {
                animate(player, GRIND)
                addItem(player, Items.POT_OF_QUICKLIME_3214)
                sendMessage(player, "You grind the quicklime into the pot.")
            }
            return@onUseWith true
        }

        // The Rimmington chemist's still: coal tar in, coal to keep it hot, naphtha out
        on(STILL, IntType.SCENERY, "operate") { player, _ ->
            sendMessage(player, "The still is cold. It needs a barrel of coal tar and plenty of coal to run.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.BARREL_OF_COAL_TAR_3220, STILL) { player, tar, _ ->
            if (amountInInventory(player, Items.COAL_453) < COAL_FOR_STILL) {
                sendMessage(player, "You'll need plenty of coal to keep the still hot: at least $COAL_FOR_STILL pieces.")
                return@onUseWith true
            }
            if (!removeItem(player, Item(tar.id, 1))) return@onUseWith true
            lock(player, 12)
            sendMessage(player, "You pour the coal tar into the still and feed coal into the burner...")
            queueScript(player, 2, QueueStrength.SOFT) { stage ->
                when (stage) {
                    0 -> { removeItem(player, Item(Items.COAL_453, COAL_FOR_STILL)); sendMessage(player, "The still heats up. You watch the pressure and the tar flow..."); delayScript(player, 3) }
                    1 -> { sendMessage(player, "...and a clear, sharp-smelling liquid drips through into the barrel."); delayScript(player, 3) }
                    else -> { addItem(player, Items.BARREL_OF_NAPHTHA_3221); sendMessage(player, "You have a barrel of naphtha."); stopExecuting(player) }
                }
            }
            return@onUseWith true
        }

        // The bomb: naphtha, then quicklime and sulphur in either order, then a strip of cloth for the fuse
        onUseWith(IntType.ITEM, Items.POT_OF_QUICKLIME_3214, Items.BARREL_OF_NAPHTHA_3221, Items.NAPHTHA_MIX_3222) { player, pot, barrel ->
            mix(player, pot, barrel, if (barrel.id == Items.BARREL_OF_NAPHTHA_3221) Items.NAPHTHA_MIX_3223 else Items.BARREL_BOMB_3218, "You add the quicklime to the barrel.", Items.EMPTY_POT_1931)
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.GROUND_SULPHUR_3215, Items.BARREL_OF_NAPHTHA_3221, Items.NAPHTHA_MIX_3223) { player, sulphur, barrel ->
            mix(player, sulphur, barrel, if (barrel.id == Items.BARREL_OF_NAPHTHA_3221) Items.NAPHTHA_MIX_3222 else Items.BARREL_BOMB_3218, "You add the ground sulphur to the barrel.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.STRIP_OF_CLOTH_3224, Items.BARREL_BOMB_3218) { player, cloth, barrel ->
            mix(player, cloth, barrel, Items.BARREL_BOMB_3219, "You push the strip of cloth into the bung as a fuse. The bomb is ready.")
            return@onUseWith true
        }
        on(Items.BIG_BOOK_OF_BANGS_3230, IntType.ITEM, "read") { player, _ ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ -> BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, "The Big Book of Bangs", BANGS); true }
            return@on true
        }

        // The catapult north of the camp, once its guard is busy with his rabbit
        onUseWith(IntType.SCENERY, intArrayOf(Items.BARREL_BOMB_3218, Items.BARREL_BOMB_3219), *CATAPULT) { player, bomb, _ ->
            when {
                REG.stage(player) >= TYRAS_DEAD -> sendMessage(player, "The catapult has done its work. The king is dead.")
                bomb.id == Items.BARREL_BOMB_3218 -> sendMessage(player, "The barrel needs a fuse before it will do any good.")
                !getAttribute(player, ATTR_GUARD_FED, false) -> {
                    findLocalNPC(player, NPCs.TYRAS_GUARD_1200)?.let { sendChat(it, "Oi! Don't mess with that.") }
                    sendMessage(player, "The guard is watching the catapult too closely.")
                }
                !inInventory(player, Items.TINDERBOX_590) -> sendMessage(player, "You'll need a tinderbox to light the fuse.")
                !removeItem(player, Item(bomb.id, 1)) -> {}
                else -> {
                    lock(player, CAMP_BURNS.size * 2 + 2)
                    queueScript(player, 1, QueueStrength.SOFT) { stage ->
                        sendMessage(player, CAMP_BURNS[stage])
                        if (stage + 1 < CAMP_BURNS.size) delayScript(player, 2) else { REG.setStage(player, TYRAS_DEAD); stopExecuting(player) }
                    }
                }
            }
            return@onUseWith true
        }

        // The big tent: its guard turns you away, and tells you of the king's death afterwards
        on(TENT_FLAP, IntType.SCENERY, "enter") { player, _ ->
            val guard = findLocalNPC(player, NPCs.TYRAS_GUARD_1206)
            if (guard == null) sendMessage(player, "The tent flap is tied shut.")
            else openDialogue(player, NPCs.TYRAS_GUARD_1206, guard, true)
            return@on true
        }

        // Arandar's gate, in Lord Iorwerth's gift once the deed is done
        on(HUGE_GATE, IntType.SCENERY, "enter") { player, node ->
            if (REG.stage(player) < HAVE_LETTER) sendMessage(player, "The gate is barred. Lord Iorwerth's elves let no stranger through the pass of Arandar.")
            else {
                sendMessage(player, "The elves open the gate for you.")
                val x = player.location.x.coerceIn(2384, 2387)
                teleport(player, Location(x, if (player.location.y <= node.location.y) node.location.y + 1 else node.location.y - 1, 0))
            }
            return@on true
        }
    }

    /** One ingredient into the barrel: [into] replaces [barrel], [used] is consumed, and [back] (an empty pot) is returned. */
    private fun mix(player: Player, used: Node, barrel: Node, into: Int, message: String, back: Int? = null) {
        if (!removeItem(player, Item(used.id, 1))) return
        replaceSlot(player, (barrel as Item).slot, Item(into))
        if (back != null) addItem(player, back)
        sendMessage(player, message)
    }
}
