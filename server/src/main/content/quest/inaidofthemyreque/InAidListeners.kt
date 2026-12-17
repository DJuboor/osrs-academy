package content.quest.inaidofthemyreque

import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BANKER
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BANK_WALL_FIXED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BLESSED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BOARDS
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.BOOTH_FIXED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.CELLAR_CLEAR
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.ENCHANTED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FED_CHEST
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FIX_BANK
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FIX_STORE
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FURNACE_FIXED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.FURNACE_FUELLED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.IN_CELLAR
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.KEY
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.LIBRARY
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.MOULD
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.READ
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.ROD
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.ROOF_FIXED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.RUBBLE_LOADS
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.STARTED
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.STOCKING
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.TITHE
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.TRAPDOOR_CLEAR
import content.quest.inaidofthemyreque.InAidOfTheMyreque.Companion.WALL_FIXED
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location

/**
 * In Aid of the Myreque's objects and items: Burgh de Rott's gate and food chest, the inn's rubble, trapdoor and
 * cellar, the general store's roof, wall and crate, the bank's booth and wall, the furnace, the Paterdomus library,
 * Ivandis's tomb and the rod. Ids are this cache's, confirmed by tile; the boxes' words are the OSRS transcript's.
 */
class InAidListeners : InteractionListener {

    companion object {
        // items
        const val HAMMER = 2347
        const val PLANK = 960
        const val SWAMP_PASTE = 1941
        const val BUCKET = 1925
        const val SPADE = 952
        const val POT = 1931
        const val TINDERBOX = 590
        const val BRONZE_AXE = 1351
        const val STEEL_BAR = 2353
        const val COAL = 453
        const val SOFT_CLAY = 1761
        const val ROPE = 954
        const val SILVER_BAR = 2355
        const val MITHRIL_BAR = 2359
        const val SAPPHIRE = 1607
        const val PLASTER_FRAGMENT = 7628
        const val DUSTY_SCROLL = 7629
        const val CRATE = 7630
        const val LIBRARY_KEY = 7632
        const val SLEEPING_SEVEN = 7633
        const val HISTORIES = 7634
        const val MODERN_DAY = 7635
        const val SILVTHRILL_ROD = 7637
        const val ENCHANTED_ROD = 7638
        const val ROD_OF_IVANDIS = 7639
        const val ROD_MOULD = 7649
        const val GADDERHAMMER = 7668
        val RODS_OF_IVANDIS = (7639..7648).toList().toIntArray()
        /** One, two and three loads of rubble. */
        val RUBBLE_BUCKETS = intArrayOf(7622, 7624, 7626)
        val NAILS = intArrayOf(4819, 4820, 1539, 4821, 4822, 4823, 4824)
        val PICKAXES = intArrayOf(1265, 1267, 1269, 1273, 1271, 1275)
        val MACKEREL = intArrayOf(353, 355)
        val SNAILS = intArrayOf(3363, 3365, 3367, 3369, 3371, 3373)

        // scenery
        const val GATE_A = 12816
        const val GATE_B = 12817
        const val FOOD_CHEST = 12736
        const val FOOD_TABLE = 12734
        const val MARIUS = 12775
        const val INN_WALL = 12737             // the broken down wall between the inn's trapdoor room and its bar
        const val TRAPDOOR_RUBBLE = 12738      // children 12739 (rubble) and 12740 (mined), varbit 1970
        const val TRAPDOOR_CLOSED = 12744
        const val TRAPDOOR_OPEN = 12745
        const val CELLAR_LADDER = 12779
        const val CELLAR_RUBBLE = 12812        // "Mine"; 12746 has the same look but upstream lists it as a copper rock
        const val CELLAR_PILE = 12747          // what mining leaves: scooped with a spade
        const val PLAQUE = 12750
        const val RUBBLE_PILE = 12749          // outside the inn: buckets are emptied here
        const val STORE_LADDER_UP = 12780
        const val STORE_LADDER_DOWN = 12781
        const val BROKEN_ROOF = 12782
        const val REPAIRED_ROOF = 12783
        const val DAMAGED_WALL = 12787         // the store's at 3517,3238 and the bank's at 3491,3211
        const val BROKEN_BOOTH = 12799
        const val FIXED_BOOTH = 12798
        const val BROKEN_FURNACE = 12806
        const val REPAIRED_FURNACE = 12807
        const val FUELLED_FURNACE = 12808
        const val KEYHOLE = 12765
        const val LIBRARY_TRAPDOOR = 37088     // child of 2185, varbit 1982
        const val LIBRARY_LADDER = 12764
        const val BOOKCASE_A = 12766
        const val BOOKCASE_B = 12767
        const val TOMB_BOARDS = 12773          // child of 12772, varbit 1983
        const val TOMB_BOARDS_WRAPPER = 12772
        const val TOMB_ENTRANCE = 12770
        const val TOMB_EXIT = 12771
        const val TOMB = 12802
        const val SALVE_WELL = 3485
        const val TREK_EXIT = 12820

        val INN: Location = Location.create(3491, 3232, 0)
        val LIBRARY: Location = Location.create(3414, 9867, 2)
        val BY_DREZEL: Location = Location.create(3439, 9897, 0)
        val IN_TOMB: Location = Location.create(3462, 9822, 2)
        val BY_BOARDS: Location = Location.create(3483, 9832, 0)
        /** Where the cellar's five heaps of rubble lie (plane 1, the cellar as it was found). */
        val RUBBLE_TILES = arrayOf(Location.create(3492, 9627, 1), Location.create(3494, 9629, 1), Location.create(3497, 9630, 1),
            Location.create(3498, 9626, 1), Location.create(3492, 9624, 1))

        const val ATTR_LOOSE = "/save:inaid:loose-rubble"      // loads mined and not yet scooped
        const val ATTR_LOST = "/save:inaid:lost-finds"         // bit 1 plaster fragment, bit 2 dusty scroll, thrown out with the rubble
        const val ATTR_FOOD = "/save:inaid:crate-food"         // 1 mackerel, 2 snails
        const val ATTR_CRATE_AXES = "/save:inaid:crate-axes"
        const val ATTR_CRATE_FOOD = "/save:inaid:crate-fish"
        const val ATTR_CRATE_BOXES = "/save:inaid:crate-boxes"

        fun cellar(player: Player): Location = Location.create(3490, 9631, InAidOfTheMyreque.cellarPlane(player))
        fun inCellar(player: Player) = player.location.x in 3486..3503 && player.location.y in 9619..9635
        fun inBurgh(player: Player) = player.location.x in 3470..3535 && player.location.y in 3186..3250

        fun foodName(player: Player) = if (getAttribute(player, ATTR_FOOD, 1) == 2) "snails of any type" else "raw mackerel"
        fun nails(player: Player): Int = NAILS.sumOf { amountInInventory(player, it) }
        private fun takeNails(player: Player, amount: Int) {
            var left = amount
            for (id in NAILS) {
                val take = minOf(left, amountInInventory(player, id))
                if (take > 0) { removeItem(player, Item(id, take)); left -= take }
            }
        }
        private fun hasPickaxe(player: Player) = PICKAXES.any { inInventory(player, it) || inEquipment(player, it) }

        /** A plank-and-nail repair: true when the materials were there and are now spent. */
        private fun repair(player: Player, planks: Int, nailCount: Int, paste: Boolean = false): Boolean {
            if (!inInventory(player, HAMMER) || amountInInventory(player, PLANK) < planks || nails(player) < nailCount || (paste && !inInventory(player, SWAMP_PASTE))) return false
            removeItem(player, Item(PLANK, planks))
            takeNails(player, nailCount)
            if (paste) removeItem(player, Item(SWAMP_PASTE, 1))
            animate(player, 898)
            return true
        }

        fun ensureRubble() {
            for (tile in RUBBLE_TILES) if (getScenery(tile) == null) addScenery(CELLAR_RUBBLE, tile, 0, 10)
        }

        /** The booth works once Cornelius stands behind it (BankBoothListener asks before opening 12798). */
        @JvmStatic fun boothBlocked(player: Player, node: Node): Boolean {
            if (node.id != FIXED_BOOTH || getVarbit(player, InAidOfTheMyreque.VB_CORNELIUS) == 1) return false
            sendDialogue(player, "While the booth looks functional, there still isn't anyone working behind the booth to serve you.")
            return true
        }

        /** The silver casting screen's rod button (SilverCraftingListener). */
        @JvmStatic fun castRod(player: Player) {
            closeInterface(player)
            when {
                InAidOfTheMyreque.stage(player) < MOULD -> sendMessage(player, "You can't do that yet.")
                getStatLevel(player, Skills.CRAFTING) < 25 -> sendMessage(player, "You need a Crafting level of 25 to make this.")
                !inInventory(player, ROD_MOULD) || !inInventory(player, SILVER_BAR) || !inInventory(player, MITHRIL_BAR) || !inInventory(player, SAPPHIRE) ->
                    sendMessage(player, "You need a rod mould, a silver bar, a mithril bar and a cut sapphire to make this.")
                else -> {
                    animate(player, 899)
                    removeItem(player, Item(SILVER_BAR)); removeItem(player, Item(MITHRIL_BAR)); removeItem(player, Item(SAPPHIRE))
                    addItemOrDrop(player, SILVTHRILL_ROD)
                    rewardXP(player, Skills.CRAFTING, 55.0)
                    sendMessage(player, "You cast a silvthrill rod in the mould.")
                    InAidOfTheMyreque.setStage(player, ROD)
                }
            }
        }

        /** Lvl-1 Enchant has just turned a silvthrill rod into its enchanted form (EnchantSpell). */
        @JvmStatic fun rodEnchanted(player: Player) {
            sendItemDialogue(player, ENCHANTED_ROD, "As you cast the enchantment on the rod, it seems to vibrate and glow.")
            InAidOfTheMyreque.setStage(player, ENCHANTED)
        }

        private fun addFind(player: Player, item: Int, bit: Int, what: String) {
            if (freeSlots(player) > 0) {
                addItem(player, item)
                sendItemDialogue(player, item, "You find a $what with some interesting ${if (bit == 1) "inscriptions" else "writing"} on it.")
            } else {
                setAttribute(player, ATTR_LOST, getAttribute(player, ATTR_LOST, 0) or bit)
                sendItemDialogue(player, item, "You find a $what with some interesting ${if (bit == 1) "inscriptions" else "writing"} on it, but you don't have enough space to keep it. You throw it into the bucket with the rest of the rubble.")
            }
        }

        /** The camera turns to the plaque on the cellar's north wall when the last load is out. */
        private fun cellarCleared(player: Player) {
            InAidOfTheMyreque.setStage(player, CELLAR_CLEAR)
            lock(player, 8)
            sendDialogue(player, "You clear out the last of the rubble.")
            val camera = core.api.utils.PlayerCamera(player)
            queueScript(player, 2, QueueStrength.SOFT) { step ->
                when (step) {
                    0 -> { camera.panTo(3494, 9628, 350, 30); camera.rotateTo(3494, 9632, 200, 30); return@queueScript delayScript(player, 5) }
                    else -> {
                        camera.reset()
                        sendDialogue(player, "As you clear away the last of the rubble, you notice a dusty looking wall plaque which you hadn't spotted before.")
                        return@queueScript stopExecuting(player)
                    }
                }
            }
        }
    }

    override fun defineListeners() {
        // The gate: locked until the townspeople have been fed
        on(intArrayOf(GATE_A, GATE_B), IntType.SCENERY, "open") { player, node ->
            if (InAidOfTheMyreque.gateOpen(player)) { handleAutowalkDoor(player, node.asScenery()); return@on true }
            val florin = findLocalNPC(player, InAidDialogues.FLORIN)
            florin?.let { sendChat(it, "Get out of it! You're not having our food or our blood!"); animate(it, 385); face(it, player) }
            setVarbit(player, 1969, minOf(3, getVarbit(player, 1969) + 1), true)
            DialogueLabeller.open(player, FlorinGateDialogue(), florin ?: NPC(InAidDialogues.FLORIN))
            return@on true
        }
        on(FOOD_TABLE, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "If you placed food here, it would just get ruined. You decide against it.")
            return@on true
        }
        // (items used on the table are TableListener's: it owns every table's use-with)
        on(FOOD_CHEST, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "The chest contains some empty packages. It looks like they were used to hold food.")
            return@on true
        }
        onUseAnyWith(IntType.SCENERY, FOOD_CHEST) { player, used, _ ->
            val item = used.asItem()
            if (item.definition.inventoryOptions?.any { it.equals("eat", true) } != true) { sendMessage(player, "Nothing interesting happens."); return@onUseAnyWith true }
            if (InAidOfTheMyreque.stage(player) < STARTED) { sendMessage(player, "You have no reason to leave food here."); return@onUseAnyWith true }
            if (!removeItem(player, Item(item.id, 1))) return@onUseAnyWith true
            animate(player, 832)
            sendDialogue(player, "You gingerly place the food into the chest.")
            findLocalNPC(player, InAidDialogues.FLORIN)?.let {
                sendChat(it, "Blimey, did you see that? ${if (player.isMale) "He" else "She"} put some food in the chest for us! ${if (player.isMale) "He" else "She"}'s probably not after anything!", 2)
            }
            if (InAidOfTheMyreque.stage(player) in STARTED until FED_CHEST) {
                InAidOfTheMyreque.setStage(player, FED_CHEST)
                setAttribute(player, InAidDialogues.ATTR_FLORIN_CHEST, true)
            }
            return@onUseAnyWith true
        }
        on(MARIUS, IntType.SCENERY, "talk-to") { player, _ ->
            sendDialogue(player, "The man is too ill to talk.")
            return@on true
        }

        // The inn: the rubble over the trapdoor, the trapdoor, the cellar
        onUseWith(IntType.SCENERY, PICKAXES, TRAPDOOR_RUBBLE, 12739) { player, _, _ ->
            when {
                InAidOfTheMyreque.stage(player) < FED_CHEST -> sendMessage(player, "You have no reason to shift this rubble.")
                getVarbit(player, InAidOfTheMyreque.VB_TRAPDOOR_RUBBLE) == 1 -> sendMessage(player, "The rubble has already been cleared from the trapdoor.")
                getStatLevel(player, Skills.MINING) < 15 -> sendMessage(player, "You need a Mining level of 15 to break up this rubble.")
                else -> {
                    lock(player, 4)
                    animate(player, 625)
                    sendMessage(player, "You swing your pickaxe at the rubble...")
                    queueScript(player, 3, QueueStrength.SOFT) {
                        sendMessage(player, "...and successfully break it down.")
                        setVarbit(player, InAidOfTheMyreque.VB_TRAPDOOR_RUBBLE, 1, true)
                        InAidOfTheMyreque.setStage(player, TRAPDOOR_CLEAR)
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            return@onUseWith true
        }
        on(INN_WALL, IntType.SCENERY, "climb-over") { player, _ ->
            val to = if (player.location.y > 3230) Location.create(3491, 3229, 0) else Location.create(3491, 3231, 0)
            forceMove(player, player.location, to, 0, 30, null, 839)
            return@on true
        }
        on(TRAPDOOR_CLOSED, IntType.SCENERY, "open") { player, _ ->
            if (getVarbit(player, InAidOfTheMyreque.VB_TRAPDOOR_RUBBLE) == 0 && InAidOfTheMyreque.stage(player) < TRAPDOOR_CLEAR) {
                sendMessage(player, "The trapdoor is covered with rubble.")
            } else setVarbit(player, InAidOfTheMyreque.VB_TRAPDOOR_OPEN, 1, true)
            return@on true
        }
        on(TRAPDOOR_OPEN, IntType.SCENERY, "close") { player, _ ->
            setVarbit(player, InAidOfTheMyreque.VB_TRAPDOOR_OPEN, 0, true)
            return@on true
        }
        on(TRAPDOOR_OPEN, IntType.SCENERY, "climb-down") { player, _ ->
            ensureRubble()
            InAidOfTheMyreque.setStage(player, IN_CELLAR)
            animate(player, 827)
            teleport(player, cellar(player))
            return@on true
        }
        on(CELLAR_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            animate(player, 828)
            teleport(player, INN)
            return@on true
        }
        on(CELLAR_RUBBLE, IntType.SCENERY, "prospect") { player, _ ->
            sendMessage(player, "It's a heap of rubble. A pickaxe would break it up.")
            return@on true
        }
        on(CELLAR_RUBBLE, IntType.SCENERY, "mine") { player, node ->
            when {
                !hasPickaxe(player) -> sendMessage(player, "You need a pickaxe to mine this rubble.")
                getStatLevel(player, Skills.MINING) < 15 -> sendMessage(player, "You need a Mining level of 15 to mine this rubble.")
                getVarbit(player, InAidOfTheMyreque.VB_RUBBLE_REMOVED) >= RUBBLE_LOADS -> sendMessage(player, "You have mined all the rubble that needs moving.")
                else -> {
                    lock(player, 4)
                    animate(player, 625)
                    queueScript(player, 3, QueueStrength.SOFT) {
                        val first = getVarbit(player, InAidOfTheMyreque.VB_RUBBLE_REMOVED) == 0 && getAttribute(player, ATTR_LOOSE, 0) == 0
                        // a pile settles back into a heap: with all fifteen loads mined and some not yet scooped, breaking a
                        // heap up again only uncovers those, or nothing would be left to mine or to scoop
                        val loose = getAttribute(player, ATTR_LOOSE, 0)
                        setAttribute(player, ATTR_LOOSE, minOf(loose + 3, RUBBLE_LOADS - getVarbit(player, InAidOfTheMyreque.VB_RUBBLE_REMOVED)))
                        val heap = node.asScenery()
                        if (getScenery(heap.location)?.id == CELLAR_RUBBLE) replaceScenery(heap, CELLAR_PILE, 100)
                        if (first) sendDialogue(player, "You manage to mine the rubble to pieces. You should be able to move what's left out of the cellar now. Though you'll need something to carry it in.")
                        else sendMessage(player, "You manage to mine the rubble to pieces.")
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(SPADE, POT), CELLAR_PILE) { player, used, _ ->
            val bucket = intArrayOf(7624, 7622, BUCKET).firstOrNull { inInventory(player, it) }
            when {
                getAttribute(player, ATTR_LOOSE, 0) <= 0 -> sendMessage(player, "You haven't broken up any rubble to move. Mine a heap first.")
                bucket == null -> sendMessage(player, "You need an empty bucket to carry the rubble in.")
                else -> {
                    animate(player, 830)
                    removeItem(player, Item(bucket))
                    addItem(player, when (bucket) { BUCKET -> 7622; 7622 -> 7624; else -> 7626 })
                    setAttribute(player, ATTR_LOOSE, getAttribute(player, ATTR_LOOSE, 0) - 1)
                    val removed = getVarbit(player, InAidOfTheMyreque.VB_RUBBLE_REMOVED) + 1
                    setVarbit(player, InAidOfTheMyreque.VB_RUBBLE_REMOVED, removed, true)
                    sendMessage(player, "You use a ${if (used.id == POT) "pot" else "spade"} to scoop the rubble into a bucket.")
                    when (removed) {
                        3, 8, 13 -> {
                            for ((id, n) in listOf(4819 to 10, 4820 to 5, 1539 to 3, 4821 to 2, 4822 to 1, 968 to 1, 1469 to 1)) addItemOrDrop(player, id, n)
                            sendDoubleItemDialogue(player, 4819, 968, "Some rubbish falls out of the rubble as you pick it up. It's too big to fit in the bucket.")
                        }
                        5 -> addFind(player, PLASTER_FRAGMENT, 1, "piece of plaster")
                        10 -> addFind(player, DUSTY_SCROLL, 2, "scroll")
                        RUBBLE_LOADS -> cellarCleared(player)
                    }
                }
            }
            return@onUseWith true
        }
        on(PLAQUE, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "You read the wall plaque: 'Blessings on Efaritay, our icyene queen from far off lands and her loving children of Hallowed name.'")
            return@on true
        }
        on(RUBBLE_BUCKETS, IntType.ITEM, "empty", "drop") { player, node ->
            val verb = if (getUsedOption(player) == "drop") "drop" else "empty"
            when {
                inCellar(player) -> sendItemDialogue(player, 7626, "You'll just fill the room up with rubble again if you $verb the bucket here.")
                inBurgh(player) -> sendItemDialogue(player, 7626, "The people of Burgh de Rott would not be happy if you dumped the rubble here.")
                else -> {
                    val slot = node.asItem().slot
                    replaceSlot(player, slot, Item(BUCKET))
                    sendMessage(player, "You empty the rubble out of the bucket.")
                }
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, RUBBLE_BUCKETS, RUBBLE_PILE) { player, used, _ ->
            animate(player, 832)
            replaceSlot(player, used.asItem().slot, Item(BUCKET))
            sendMessage(player, "You empty the bucket onto the rubble pile.")
            return@onUseWith true
        }
        on(RUBBLE_PILE, IntType.SCENERY, "search") { player, _ ->
            val lost = getAttribute(player, ATTR_LOST, 0)
            when {
                lost and 1 != 0 && freeSlots(player) > 0 -> { addItem(player, PLASTER_FRAGMENT); setAttribute(player, ATTR_LOST, lost and 1.inv()); sendItemDialogue(player, PLASTER_FRAGMENT, "You find a piece of plaster with some interesting inscriptions on it.") }
                lost and 2 != 0 && freeSlots(player) > 0 -> { addItem(player, DUSTY_SCROLL); setAttribute(player, ATTR_LOST, lost and 2.inv()); sendItemDialogue(player, DUSTY_SCROLL, "You find a scroll with some interesting writing on it.") }
                else -> sendMessage(player, "You search the rubble pile but find nothing of interest.")
            }
            return@on true
        }
        on(PLASTER_FRAGMENT, IntType.ITEM, "read") { player, _ ->
            openDialogue(player, PlasterFragmentDialogue(), NPC(InAidDialogues.FLORIN))
            return@on true
        }

        // The general store
        on(STORE_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ ->
            animate(player, 828)
            teleport(player, Location.create(3513, 3239, 2))
            return@on true
        }
        on(STORE_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            animate(player, 827)
            teleport(player, Location.create(3513, 3237, 0))
            return@on true
        }
        on(BROKEN_ROOF, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, RepairDialogue("The roof looks like it's seen better days. The planks are all rotten and the nails have gone rusty.", "Fix the roof?") {
                if (InAidOfTheMyreque.stage(player) < FIX_STORE) sendMessage(player, "You have no reason to repair the roof yet.")
                else if (!repair(player, 3, 12)) sendDoubleItemDialogue(player, PLANK, 1539, "You do not have the required items to do that. You need a hammer, 3 basic planks and 12 nails of any kind.")
                else {
                    setVarbit(player, InAidOfTheMyreque.VB_ROOF, 1, true)
                    InAidOfTheMyreque.setStage(player, ROOF_FIXED)
                    sendDoubleItemDialogue(player, PLANK, 1539, "You use some wooden planks and nails to patch up the hole in the roof.")
                }
            }, NPC(InAidDialogues.AUREL))
            return@on true
        }
        on(REPAIRED_ROOF, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "The hole in the roof has been patched up.")
            return@on true
        }
        on(DAMAGED_WALL, IntType.SCENERY, "search") { player, node ->
            val bank = node.location.x < 3500
            openDialogue(player, RepairDialogue("The wall has a large hole in it surrounded by rotten wood and rusty metal. It looks like it was once boarded up with nails and wooden planks.", "Fix the wall?") {
                val ready = if (bank) InAidOfTheMyreque.stage(player) >= BOOTH_FIXED else InAidOfTheMyreque.stage(player) >= ROOF_FIXED
                if (!ready) sendMessage(player, if (bank) "You should repair the bank booth first." else "You should repair the roof first.")
                else if (!repair(player, 3, 12)) sendDoubleItemDialogue(player, PLANK, 1539, "You do not have the required items to do that. You need a hammer, 3 basic planks and 12 nails of any kind.")
                else {
                    setVarbit(player, if (bank) InAidOfTheMyreque.VB_BANK_WALL else InAidOfTheMyreque.VB_STORE_WALL, 1, true)
                    InAidOfTheMyreque.setStage(player, if (bank) BANK_WALL_FIXED else WALL_FIXED)
                    sendDoubleItemDialogue(player, PLANK, 1539, "You use some wooden planks and nails to fix up the wall.")
                }
            }, NPC(InAidDialogues.AUREL))
            return@on true
        }
        on(CRATE, IntType.ITEM, "search") { player, _ ->
            val axes = 10 - getAttribute(player, ATTR_CRATE_AXES, 0)
            val food = 10 - getAttribute(player, ATTR_CRATE_FOOD, 0)
            val boxes = 3 - getAttribute(player, ATTR_CRATE_BOXES, 0)
            val foodWord = if (getAttribute(player, ATTR_FOOD, 1) == 2) "snails" else "mackerel"
            sendDialogue(player, when {
                axes == 10 && food == 10 && boxes == 3 -> "The crate is empty."
                axes == 0 && food == 0 && boxes == 0 -> "The crate is packed with stock. You should return it to the store."
                else -> "More still needs adding to the crate. You need to collect $axes bronze axes, $food $foodWord, and $boxes tinderboxes."
            })
            return@on true
        }
        onUseWith(IntType.ITEM, intArrayOf(BRONZE_AXE, TINDERBOX) + MACKEREL + SNAILS, CRATE) { player, used, _ ->
            val (attr, need, word) = when (used.id) {
                BRONZE_AXE -> Triple(ATTR_CRATE_AXES, 10, "bronze axes")
                TINDERBOX -> Triple(ATTR_CRATE_BOXES, 3, "tinderboxes")
                else -> Triple(ATTR_CRATE_FOOD, 10, "food")
            }
            val wrongFood = attr == ATTR_CRATE_FOOD && ((used.id in MACKEREL) != (getAttribute(player, ATTR_FOOD, 1) == 1))
            when {
                wrongFood -> sendMessage(player, "Aurel asked for ${foodName(player)}, not that.")
                getAttribute(player, attr, 0) >= need -> sendItemDialogue(player, CRATE, "You've already filled the crate with $word.")
                else -> openDialogue(player, CrateDialogue(used.id, attr, need, word), NPC(InAidDialogues.AUREL))
            }
            return@onUseWith true
        }

        // The bank
        on(BROKEN_BOOTH, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, RepairDialogue("This bank booth is in an awful condition. There's a lot of broken glass and most of the wooden structure of the booth has been destroyed.", "Fix the booth?") {
                if (InAidOfTheMyreque.stage(player) < FIX_BANK) sendMessage(player, "You have no reason to repair the booth yet.")
                else if (!repair(player, 2, 8, paste = true)) sendDoubleItemDialogue(player, PLANK, 1539, "You do not have the required items to do that. You need a hammer, 1 swamp paste, 2 basic planks and 8 nails of any kind.")
                else {
                    setVarbit(player, InAidOfTheMyreque.VB_BOOTH, 1, true)
                    InAidOfTheMyreque.setStage(player, BOOTH_FIXED)
                    sendDoubleItemDialogue(player, SWAMP_PASTE, PLANK, "You use some swamp paste to fix the bits of glass back together and then repair the structure of the booth with some wooden planks and nails.")
                }
            }, NPC(InAidDialogues.AUREL))
            return@on true
        }

        // The furnace: repaired, fuelled, lit
        on(BROKEN_FURNACE, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, RepairDialogue("There's a large hole in the chimney of the furnace which is probably why it doesn't work.", "Fix the chimney?") {
                if (InAidOfTheMyreque.stage(player) < BANKER) sendMessage(player, "You have no reason to repair the furnace yet.")
                else if (!inInventory(player, HAMMER) || amountInInventory(player, STEEL_BAR) < 2) sendItemDialogue(player, STEEL_BAR, "You do not have the required items to do that. You need a hammer and 2 steel bars.")
                else {
                    removeItem(player, Item(STEEL_BAR, 2))
                    animate(player, 898)
                    setVarbit(player, InAidOfTheMyreque.VB_FURNACE, 1, true)
                    InAidOfTheMyreque.setStage(player, FURNACE_FIXED)
                    sendItemDialogue(player, STEEL_BAR, "You use some steel bars to fix the hole in the furnace chimney.")
                }
            }, NPC(InAidDialogues.AUREL))
            return@on true
        }
        on(REPAIRED_FURNACE, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, RepairDialogue("The furnace has been repaired now. However, it needs some fuel before it can be used.", "Refuel the furnace?") {
                if (!removeItem(player, Item(COAL))) sendItemDialogue(player, COAL, "You need some coal to refuel the furnace.")
                else {
                    setVarbit(player, InAidOfTheMyreque.VB_FURNACE, 2, true)
                    InAidOfTheMyreque.setStage(player, FURNACE_FUELLED)
                    sendItemDialogue(player, COAL, "You place some coal into the newly fixed furnace.")
                }
            }, NPC(InAidDialogues.AUREL))
            return@on true
        }
        on(FUELLED_FURNACE, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, RepairDialogue("The furnace has been repaired and refueled. It just needs lighting now.", "Light the furnace?") {
                if (!inInventory(player, TINDERBOX)) sendItemDialogue(player, TINDERBOX, "You need a tinderbox to light the furnace.")
                else {
                    animate(player, 733)
                    sendItemDialogue(player, TINDERBOX, "You light the furnace...")
                    setVarbit(player, InAidOfTheMyreque.VB_FURNACE, 3, true)
                    setVarbit(player, InAidOfTheMyreque.VB_TITHE, 1, true)
                    InAidOfTheMyreque.setStage(player, TITHE)
                    queueScript(player, 2, QueueStrength.SOFT) {
                        closeDialogue(player)
                        CastleDrakanCutscene(player).start()
                        return@queueScript stopExecuting(player)
                    }
                }
            }, NPC(InAidDialogues.AUREL))
            return@on true
        }

        // Paterdomus: the keyhole, the library and its books
        on(KEYHOLE, IntType.SCENERY, "search") { player, _ ->
            if (getVarbit(player, InAidOfTheMyreque.VB_LIBRARY) == 1 || !inInventory(player, LIBRARY_KEY)) {
                sendDialogue(player, "You inspect the panel. It looks like there's some sort of keyhole in it.")
            } else openDialogue(player, RepairDialogue("You inspect the panel. It looks like there's some sort of keyhole in it.", "Insert the library key?") { useKey(player) }, NPC(InAidDialogues.AUREL))
            return@on true
        }
        onUseWith(IntType.SCENERY, LIBRARY_KEY, KEYHOLE) { player, _, _ ->
            useKey(player)
            return@onUseWith true
        }
        on(LIBRARY_TRAPDOOR, IntType.SCENERY, "climb-down") { player, _ ->
            animate(player, 827)
            teleport(player, LIBRARY)
            return@on true
        }
        on(LIBRARY_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            animate(player, 828)
            teleport(player, BY_DREZEL)
            return@on true
        }
        on(BOOKCASE_B, IntType.SCENERY, "search") { player, _ ->
            findBook(player, SLEEPING_SEVEN, "The Sleeping Seven")
            return@on true
        }
        on(BOOKCASE_A, IntType.SCENERY, "search") { player, _ ->
            if (!inInventory(player, HISTORIES)) findBook(player, HISTORIES, "Histories of the Hallowland") else findBook(player, MODERN_DAY, "Modern day Morytania")
            return@on true
        }
        on(SLEEPING_SEVEN, IntType.ITEM, "read") { player, node ->
            InAidBooks.open(player, "The Sleeping Seven", InAidBooks.SLEEPING_SEVEN)
            storeBookInHouse(player, node)
            if (InAidOfTheMyreque.stage(player) in InAidOfTheMyreque.LIBRARY until READ) InAidOfTheMyreque.setStage(player, READ)
            return@on true
        }
        on(HISTORIES, IntType.ITEM, "read") { player, node ->
            InAidBooks.open(player, "Histories of the Hallowland", InAidBooks.HISTORIES)
            storeBookInHouse(player, node)
            return@on true
        }
        on(MODERN_DAY, IntType.ITEM, "read") { player, node ->
            InAidBooks.open(player, "Modern Day Morytania", InAidBooks.MODERN_DAY)
            storeBookInHouse(player, node)
            return@on true
        }

        // Ivandis's tomb and the rod
        onUseWith(IntType.SCENERY, HAMMER, TOMB_BOARDS, TOMB_BOARDS_WRAPPER) { player, _, _ ->
            if (InAidOfTheMyreque.stage(player) < READ) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            openDialogue(player, RepairDialogue("There's some boards blocking the cave entrance.", "Remove the boards?") {
                animate(player, 898)
                setVarbit(player, InAidOfTheMyreque.VB_BOARDS, 1, true)
                InAidOfTheMyreque.setStage(player, BOARDS)
                sendItemDialogue(player, HAMMER, "You manage to break up the boards using a hammer.")
            }, NPC(InAidDialogues.AUREL))
            return@onUseWith true
        }
        on(TOMB_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            teleport(player, IN_TOMB)
            return@on true
        }
        on(TOMB_EXIT, IntType.SCENERY, "enter") { player, _ ->
            teleport(player, BY_BOARDS)
            return@on true
        }
        on(TOMB, IntType.SCENERY, "search") { player, _ ->
            sendItemDialogue(player, ROD_OF_IVANDIS, "It's an ancient coffin with a strange rod fused to the top. The rod gives out a mixture of both mortal and divine energies and seems to be made out of a unique silver and mithril alloy.")
            return@on true
        }
        onUseWith(IntType.SCENERY, SOFT_CLAY, TOMB) { player, used, _ ->
            if (InAidOfTheMyreque.stage(player) < READ) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (inInventory(player, ROD_MOULD)) { sendMessage(player, "You already have a mould of the rod."); return@onUseWith true }
            replaceSlot(player, used.asItem().slot, Item(ROD_MOULD))
            InAidOfTheMyreque.setStage(player, BOARDS)
            InAidOfTheMyreque.setStage(player, MOULD)
            sendItemDialogue(player, ROD_MOULD, "You use some clay to create a mould of the rod.")
            return@onUseWith true
        }
        on(SILVTHRILL_ROD, IntType.ITEM, "look-at") { player, _ ->
            sendItemDialogue(player, SILVTHRILL_ROD, "This rod looks very similar to the rod you saw fused to the top of the coffin. However, this rod lacks both mortal and divine energies that the original gave off.")
            return@on true
        }
        on(ENCHANTED_ROD, IntType.ITEM, "look-at") { player, _ ->
            sendItemDialogue(player, ENCHANTED_ROD, "This rod looks very similar to the rod you saw fused to the top of the coffin. However, this rod lacks the divine energies that the original gave off.")
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(SILVTHRILL_ROD, ENCHANTED_ROD), SALVE_WELL) { player, used, _ ->
            when {
                used.id == SILVTHRILL_ROD -> sendItemDialogue(player, SILVTHRILL_ROD, "You lower the rod into the Salve and withdraw it shortly after. It seems to be wet, but otherwise nothing has changed.")
                !inInventory(player, ROPE) -> sendItemDialogue(player, ENCHANTED_ROD, "You'd lose the rod if you just dropped it down there.")
                else -> {
                    animate(player, 832)
                    replaceSlot(player, used.asItem().slot, Item(ROD_OF_IVANDIS))
                    InAidOfTheMyreque.setStage(player, BLESSED)
                    sendItemDialogue(player, ROD_OF_IVANDIS, "You lower the rod into the Salve and withdraw it shortly after. It seems to glow in a rather strange way.")
                }
            }
            return@onUseWith true
        }

        // The swamp path Ivan is escorted along
        on(TREK_EXIT, IntType.SCENERY, "search", "escape") { player, _ ->
            if (getUsedOption(player) == "search") sendMessage(player, "A path leads out of the swamp, back towards Canifis.")
            else InAidTrek.escape(player)
            return@on true
        }
    }

    private fun useKey(player: Player) {
        if (getVarbit(player, InAidOfTheMyreque.VB_LIBRARY) == 1) { sendMessage(player, "The library is already unlocked."); return }
        setVarbit(player, InAidOfTheMyreque.VB_LIBRARY, 1, true)
        InAidOfTheMyreque.setStage(player, KEY)
        InAidOfTheMyreque.setStage(player, InAidOfTheMyreque.LIBRARY)
        sendDialogue(player, "You use the library key in the keyhole and you hear a click to the left of you.")
    }

    private fun findBook(player: Player, book: Int, title: String) {
        if (inInventory(player, book)) { sendMessage(player, "You search the bookcase but find nothing new."); return }
        if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough space in your inventory."); return }
        addItem(player, book)
        sendItemDialogue(player, book, "You find a book called $title.")
    }
}

/** A box describing something broken, then a Yes/No on mending it. */
class RepairDialogue(private val description: String, private val question: String, private val mend: () -> Unit) : DialogueLabeller() {
    override fun addConversation() {
        line(description)
        options(DialogueOption("yes", "Yes.", skipPlayer = true), DialogueOption("no", "No.", skipPlayer = true), title = question)
        label("yes")
            exec { player, _ -> runTask(player, 1) { mend() } } // after this dialogue has closed, so the result box stays up
        label("no")
            exec { _, _ -> }
    }
}

/** Filling Aurel's crate: all of the item, or one. */
class CrateDialogue(private val item: Int, private val attr: String, private val need: Int, private val word: String) : DialogueLabeller() {
    private fun add(player: Player, all: Boolean) {
        val have = getAttribute(player, attr, 0)
        val family = when (item) { in InAidListeners.MACKEREL -> InAidListeners.MACKEREL; in InAidListeners.SNAILS -> InAidListeners.SNAILS; else -> intArrayOf(item) }
        var added = 0
        val want = if (all) need - have else 1
        for (id in intArrayOf(item) + family) while (added < want && removeItem(player, Item(id, 1))) added++
        setAttribute(player, attr, have + added)
        val left = need - have - added
        sendDialogueLines(player, if (all) "You add $added $word to the crate." else "You add a ${getItemName(item).lowercase()} to the crate.",
            if (left > 0) "You need another $left $word to fill this crate." else "The crate is now full of $word.")
    }
    override fun addConversation() {
        options(DialogueOption("all", "Yes, I'll fill the crate.", skipPlayer = true), DialogueOption("one", "No, I just want to add one.", skipPlayer = true),
            title = "Would you like to fill the crate with $word?")
        label("all")
            exec { player, _ -> runTask(player, 1) { add(player, true) } }
        label("one")
            exec { player, _ -> runTask(player, 1) { add(player, false) } }
    }
}

/** The plaster fragment from the cellar's rubble. */
class PlasterFragmentDialogue : DialogueLabeller() {
    override fun addConversation() {
        val fragment = Item(InAidListeners.PLASTER_FRAGMENT)
        item(fragment, "The plaster has a small map of Morytania carved into it. The map depicts seven figures near the Salve, where Paterdomus now stands.")
        item(fragment, "One figure stands in front of the others. He seems to have some sort of rod in one hand which he holds aloft. In his other hand he holds a small container.")
        item(fragment, "Two rays of light emanate from the sky and surround the figure. One is green, likely to represent Guthix. The other is silver, likely to represent Saradomin.")
        item(fragment, "In front of the figure, a dark creature seems to be held in a powerful spell, with the figure using the container to administer some sort of potion to it.")
        item(fragment, "Various words are also carved into the plaster. Below the dark creature the words 'silver', 'garlic', 'harralander' and 'red eggs' are caved. As well as this, the word 'silvthrill' is carved by the figure.")
        item(fragment, "This is clearly an artist's impression of some moment in Morytania's history.")
    }
}
