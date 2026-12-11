package content.quest.perilsoficemountain

import content.quest.perilsoficemountain.PerilsOfIceMountain.Companion as Q
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.END_DIALOGUE

/**
 * Perils of Ice Mountain's people, objects and items. Drorkar, Lakki, Arblenap and the baby icefiends are spawned as the
 * cache's varbit wrappers (7729, 7728, 7731, 7732 to 7735) and Brother Bordiss as 7730 at the Monastery (7729 shows him
 * at the power station once the quest is done); listeners sit on the ids they show. Nurmof, the Oracle and Bordiss keep
 * their own dialogue plugins, which these listeners open whenever the quest has nothing to say.
 */
class PerilsListeners : InteractionListener {
    companion object {
        /** Althric while this quest needs him; false otherwise (Garden of Tranquility then talks). */
        @JvmStatic fun althric(player: Player, npc: NPC): Boolean {
            val s = Q.stage(player)
            when {
                s == Q.WATERED -> RosesCutscene(player).start()
                s >= Q.ROSES_WILT && s < Q.COMPLETE -> MonasteryDialogue(true).let { DialogueLabeller.open(player, it, npc) }
                else -> return false
            }
            return true
        }
        const val LAKKI = 7722
        const val DRORKAR = 7723
        const val BORDISS = 7724
        const val ARBLENAP = 7725
        const val ALTHRIC = 2588
        const val ORACLE = 746
        const val NURMOF = 594
        const val BABY = 7713
        /** The four baby icefiend wrappers, in the order of their varbits 4686 to 4689. */
        const val BABY_WRAPPER_FIRST = 7732

        /** The eight bushes along the western road, one of which hides each player's crate. */
        val BUSHES = intArrayOf(31018, 31019, 31020, 31021, 31022, 31023, 31024, 31025)
        val BUSH_TILES = arrayOf(
            Location(2986, 3426, 0), Location(2989, 3426, 0), Location(2986, 3422, 0), Location(2989, 3422, 0),
            Location(2981, 3419, 0), Location(2981, 3416, 0), Location(2976, 3417, 0), Location(2976, 3413, 0)
        )
        const val DYING_ROSES = 30804
        const val WRECKED_TENT = 31014
        const val TENT_REMAINS = 31015
        /** Bordiss's chest against the north wall of the alcove west of Drogo's shop (3032,9849). */
        const val CHEST = 30963
        const val TRAPDOOR_SHUT = 31011
        const val TRAPDOOR_OPEN = 31010
        const val MINE_LADDER = 31002
        val STATION_FLOOR = Location(2998, 3452, 0)
        val MINE_FOOT = Location(2996, 9845, 0)

        const val BUCKET = 1925
        val COMPOSTS = intArrayOf(6032, 6034)
        const val EMPTY_CAN = 5331
        val FULL_CANS = intArrayOf(5333, 5334, 5335, 5336, 5337, 5338, 5339, 5340)
        val PLANKS = intArrayOf(960, 8778, 8780, 8782)
        val NAILS = intArrayOf(4819, 4820, 1539, 4821, 4822, 4823, 4824)
        const val HAMMER = 2347
        const val SAW = 8794

        fun hasCompost(player: Player) = COMPOSTS.any { inInventory(player, it) }

        /** Gives Arblenap every baby icefiend carried; returns how many he has now. Four sets off the avalanche. */
        fun deliverBabies(player: Player): Int {
            var n = amountInInventory(player, Q.BABY_ICEFIEND)
            removeItem(player, Item(Q.BABY_ICEFIEND, n))
            val total = minOf(4, Q.delivered(Q.stage(player)) + n)
            for (i in 0 until 4) if (n > 0 && Q.babyState(player, i) == 2) { Q.setBabyState(player, i, 3); n-- }
            for (i in 0 until 4) if (n > 0 && Q.babyState(player, i) != 3) { Q.setBabyState(player, i, 3); n-- }
            Q.setStage(player, if (total >= 4) Q.AVALANCHE else Q.CATCHING + total * 10)
            return total
        }

        /** The two planks of one kind and two nails of one kind the tent needs, or null. */
        fun materials(player: Player): Pair<Int, Int>? {
            val plank = PLANKS.firstOrNull { inInventory(player, it, 2) } ?: return null
            val nail = NAILS.firstOrNull { inInventory(player, it, 2) } ?: return null
            return plank to nail
        }

        fun hasTools(player: Player) =
            (inInventory(player, HAMMER) || content.item.Toolbelt.holds(player, HAMMER)) &&
                (inInventory(player, SAW) || content.item.Toolbelt.holds(player, SAW))

        private fun talk(player: Player, npc: NPC, dialogue: DialogueLabeller) = DialogueLabeller.open(player, dialogue, npc)
        private fun ordinary(player: Player, id: Int, npc: NPC) = player.dialogueInterpreter.open(id, npc)
    }

    override fun defineListeners() {
        on(LAKKI, IntType.NPC, "talk-to") { player, node ->
            if (Q.stage(player) < Q.LETTER) talk(player, node as NPC, LakkiDialogue())
            return@on true
        }

        on(DRORKAR, IntType.NPC, "talk-to") { player, node ->
            talk(player, node as NPC, DrorkarDialogue())
            return@on true
        }

        on(DRORKAR, IntType.NPC, "pickpocket") { player, node ->
            val s = Q.stage(player)
            if (s !in Q.LETTER until Q.COMPLETE || getAttribute(player, Q.ATTR_CHEST_OPEN, false)) {
                sendMessage(player, "Nothing interesting happens.")
                return@on true
            }
            when {
                inInventory(player, Q.DWARVEN_KEY) -> sendMessage(player, "You are already holding the key you stole from Drorkar.")
                freeSlots(player) == 0 -> sendMessage(player, "You have no space to hold anything you might steal.")
                else -> {
                    lock(player, 2)
                    animate(player, Animation(881))
                    face(player, node)
                    addItem(player, Q.DWARVEN_KEY)
                    sendItemDialogue(player, Q.DWARVEN_KEY, "You steal a key from Drorkar's pocket.")
                }
            }
            return@on true
        }

        on(BORDISS, IntType.NPC, "talk-to") { player, node ->
            val s = Q.stage(player)
            val sigil = intArrayOf(13746, 13748, 13750, 13752).any { inInventory(player, it) } && inInventory(player, 13736)
            if (!sigil && (s in Q.LETTER until Q.COMPLETE || s >= Q.COMPLETE)) talk(player, node as NPC, MonasteryDialogue(false))
            else ordinary(player, BORDISS, node as NPC)
            return@on true
        }

        // Brother Althric's talk-to belongs to Garden of Tranquility (GardenListeners), which asks althric() first

        on(ARBLENAP, IntType.NPC, "talk-to") { player, node ->
            if (Q.stage(player) in Q.GNOME..90) talk(player, node as NPC, ArblenapDialogue())
            return@on true
        }

        on(ORACLE, IntType.NPC, "talk-to") { player, node ->
            val s = Q.stage(player)
            if (s == Q.AVALANCHE || s == Q.TENT_FIXED) talk(player, node as NPC, OracleQuestDialogue())
            else ordinary(player, ORACLE, node as NPC)
            return@on true
        }

        on(NURMOF, IntType.NPC, "talk-to") { player, node ->
            val s = Q.stage(player)
            if (s in Q.SEE_NURMOF..Q.BORDISS_TOLD || s >= Q.COMPLETE) talk(player, node as NPC, NurmofQuestDialogue())
            else ordinary(player, NURMOF, node as NPC)
            return@on true
        }

        // ---- The crate ----

        on(BUSHES, IntType.SCENERY, "search") { player, node ->
            val s = Q.stage(player)
            val mine = BUSHES.indexOf(node.id) == getAttribute(player, Q.ATTR_BUSH, -1)
            if ((s == Q.STARTED || s == Q.CRATE_FOUND) && mine && !inInventory(player, Q.CRATE)) {
                if (freeSlots(player) == 0) {
                    sendItemDialogue(player, Q.CRATE, "You can see a crate in this bush but you do not have enough space in your inventory to carry it.")
                } else {
                    addItem(player, Q.CRATE)
                    Q.setStage(player, Q.CRATE_FOUND)
                    sendItemDialogue(player, Q.CRATE, "You find a crate in the bush.")
                }
            } else {
                sendMessage(player, "You find nothing of interest in this bush.")
            }
            return@on true
        }

        on(Q.CRATE, IntType.ITEM, "look-inside") { player, _ ->
            sendItemDialogue(player, Q.CRATE, "You look through a crack in the crate. Inside you can see what looks like a large egg of some kind.")
            return@on true
        }

        on(Q.LETTER_ITEM, IntType.ITEM, "read") { player, _ ->
            sendItemDialogue(player, Q.LETTER_ITEM, "The letter is written in an impenetrable dwarven script.<br>Only a dwarf would be able to decipher it.")
            return@on true
        }

        on(Q.PLANS, IntType.ITEM, "read") { player, _ ->
            sendItemDialogue(player, Q.PLANS, "A bundle of technical diagrams: Bordiss's plans for an alternative power station.")
            return@on true
        }

        // ---- Brother Althric's roses ----

        onUseWith(IntType.SCENERY, COMPOSTS, DYING_ROSES) { player, used, _ ->
            if (Q.stage(player) != Q.COMPOST) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            if (removeItem(player, used.id)) {
                addItem(player, BUCKET)
                animate(player, Animation(2283))
                Q.setStage(player, Q.WATER)
                sendItemDialogue(player, used.id, "You apply the compost to the red roses. Now you need to water them.")
            }
            return@onUseWith true
        }

        onUseWith(IntType.SCENERY, FULL_CANS + EMPTY_CAN, DYING_ROSES) { player, used, _ ->
            water(player, used.id)
            return@onUseWith true
        }

        on(DYING_ROSES, IntType.SCENERY, "take-seed") { player, _ ->
            if (Q.stage(player) != Q.WATER) {
                sendMessage(player, "Nothing interesting happens.")
                return@on true
            }
            val can = FULL_CANS.reversed().firstOrNull { inInventory(player, it) }
            when {
                can != null -> water(player, can)
                inInventory(player, EMPTY_CAN) -> sendMessage(player, "Your watering can is empty.")
                else -> sendMessage(player, "You don't have a watering can to water the roses.")
            }
            return@on true
        }

        // ---- The baby icefiends ----

        on(BABY, IntType.NPC, "catch") { player, node ->
            val i = node.id - BABY_WRAPPER_FIRST
            if (i !in 0 until 4 || Q.stage(player) !in Q.CATCHING..90 || Q.babyState(player, i) != 1) return@on true
            when {
                !inEquipment(player, Q.ICEFIEND_NET) -> sendItemDialogue(player, Q.ICEFIEND_NET, "You must be wielding the appropriate net to catch these icefiends.")
                freeSlots(player) == 0 -> sendMessage(player, "You have no free space to store the baby icefiend.")
                else -> {
                    lock(player, 2)
                    face(player, node)
                    animate(player, Animation(6999))
                    addItem(player, Q.BABY_ICEFIEND)
                    Q.setBabyState(player, i, 2)
                    sendMessage(player, "You catch the baby icefiend.")
                }
            }
            return@on true
        }

        on(Q.BABY_ICEFIEND, IntType.ITEM, "release") { player, node ->
            if (removeItem(player, node.asItem())) {
                (0 until 4).firstOrNull { Q.babyState(player, it) == 2 }?.let { Q.setBabyState(player, it, 1) }
                sendMessage(player, "You release the baby icefiend.")
            }
            return@on true
        }

        // ---- The Oracle's tent ----

        on(WRECKED_TENT, IntType.SCENERY, "take") { player, _ ->
            if (Q.stage(player) != Q.AVALANCHE) return@on true
            if (freeSlots(player) == 0) {
                sendMessage(player, "You must free some inventory space before you pick up the tent.")
                return@on true
            }
            addItem(player, Q.TENT)
            setAttribute(player, Q.ATTR_TENT_TAKEN, true)
            Q.quest(player).updateVarps(player)
            sendItemDialogue(player, Q.TENT, "You pick up the remains of the tent. You could repair it with two wooden planks and two nails.")
            return@on true
        }

        onUseWith(IntType.ITEM, PLANKS + NAILS, Q.TENT) { player, _, _ ->
            sendMessage(player, "You can't just rebuild the Oracle's tent anywhere. You should use the tent on the place where it used to stand.")
            return@onUseWith true
        }

        onUseWith(IntType.SCENERY, Q.TENT, TENT_REMAINS) { player, _, _ ->
            if (Q.stage(player) != Q.AVALANCHE) return@onUseWith true
            val m = materials(player)
            when {
                m == null -> sendMessage(player, "To fix the tent you will need two wooden planks and two nails.")
                !hasTools(player) -> sendMessage(player, "You will need a hammer and a saw to fix the tent.")
                else -> {
                    if (!removeItem(player, Q.TENT) || !removeItem(player, Item(m.first, 2)) || !removeItem(player, Item(m.second, 2))) return@onUseWith true
                    lock(player, 4)
                    animate(player, Animation(3676))
                    Q.setStage(player, Q.TENT_FIXED)
                    sendMessage(player, "You fix the tent.")
                    runTask(player, 4) {
                        val oracle = findLocalNPC(player, ORACLE) ?: return@runTask
                        DialogueLabeller.open(player, OracleQuestDialogue("fixed"), oracle)
                    }
                }
            }
            return@onUseWith true
        }

        // ---- Bordiss's chest ----

        on(CHEST, IntType.SCENERY, "open") { player, _ ->
            val s = Q.stage(player)
            val open = getAttribute(player, Q.ATTR_CHEST_OPEN, false)
            when {
                s == Q.BORDISS_TOLD && open && hasAnItem(player, Q.PLANS).container == null -> {
                    if (freeSlots(player) == 0) sendMessage(player, "You don't have enough inventory space.")
                    else { addItem(player, Q.PLANS); sendItemDialogue(player, Q.PLANS, "Inside the chest you find a bundle of technical diagrams.") }
                }
                s == Q.BORDISS_TOLD && !open && inInventory(player, Q.DWARVEN_KEY) -> openDialogue(player, ChestDialogue())
                else -> sendMessage(player, "The chest is locked fast. The lock is of very high quality and you can't see any way of opening it without the right key.")
            }
            return@on true
        }

        // ---- The power station's ladder, the quest's reward ----

        on(TRAPDOOR_SHUT, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "The trapdoor is locked.")
            return@on true
        }

        on(TRAPDOOR_OPEN, IntType.SCENERY, "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, MINE_FOOT)
            return@on true
        }

        on(MINE_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            if (Q.stage(player) >= Q.COMPLETE) ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, STATION_FLOOR)
            else sendMessage(player, "The trapdoor at the top is locked.")
            return@on true
        }
    }

    private fun water(player: Player, can: Int) {
        if (Q.stage(player) != Q.WATER) {
            sendMessage(player, "Nothing interesting happens.")
            return
        }
        if (can == EMPTY_CAN) {
            sendMessage(player, "Your watering can is empty.")
            return
        }
        if (!removeItem(player, can)) return
        addItem(player, if (can == 5333) EMPTY_CAN else can - 1)
        animate(player, Animation(2293))
        Q.setStage(player, Q.WATERED)
        runTask(player, 2) { RosesCutscene(player).start() }
    }
}

/** Opening Bordiss's chest with Drorkar's key: two item boxes. */
class ChestDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> {
                sendItemDialogue(p, Q.DWARVEN_KEY, "The key you stole from Drorkar's pocket fits into the lock. You press the hidden catch, like Bordiss told you, and the chest opens.")
                if (removeItem(p, Q.DWARVEN_KEY)) {
                    addItemOrDrop(p, Q.PLANS)
                    setAttribute(p, Q.ATTR_CHEST_OPEN, true)
                }
                stage++
            }
            1 -> { sendItemDialogue(p, Q.PLANS, "Inside the chest you find a bundle of technical diagrams."); stage = END_DIALOGUE }
        }
    }
}
