package content.quest.swansong

import content.quest.swansong.SwanSong.Companion.BURNT
import content.quest.swansong.SwanSong.Companion.FRESH_COOKED
import content.quest.swansong.SwanSong.Companion.FRESH_RAW
import content.quest.swansong.SwanSong.Companion.HERMANS_BOOK
import content.quest.swansong.SwanSong.Companion.IRON_SHEET
import content.quest.swansong.SwanSong.Companion.JOBS
import content.quest.swansong.SwanSong.Companion.VB_ARNOLD
import content.quest.swansong.SwanSong.Companion.VB_FISH
import content.quest.swansong.SwanSong.Companion.VB_FRANKLIN
import content.quest.swansong.SwanSong.Companion.VB_WALLS
import content.quest.swansong.SwanSongDialogues.n
import content.quest.swansong.SwanSongDialogues.p
import core.api.*
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Swan Song's objects and items: Franklin's press and firebox, the west wall's five broken sections, the quest's
 * fishing spot and the kitchen range for fresh monkfish, the barrels, Herman's desk and book, the tool pile, the bone
 * seeds, and the talk-to on the NPCs no other quest owns. Lines are the transcript's.
 */
class SwanSongListeners : InteractionListener {
    companion object {
        const val FIREBOX_EMPTY = 14958
        const val FIREBOX_LOGS = 14959
        const val FIREBOX_LIT = 14960
        const val PRESS_HOT = 14956
        const val PRESS_COLD = 14957
        val BROKEN_WALLS = intArrayOf(14945, 14946, 14947)
        val PATCHED_WALLS = intArrayOf(14948, 14949, 14950)
        const val QUEST_FISHING_SPOT = 14938
        const val COLONY_RANGE = 14919
        const val BARREL = 14964
        const val HERMANS_DESK = 14971
        const val PICKAXE_PILE = 14910
        const val AXE_PILE = 14912

        val LOGS = intArrayOf(Items.LOGS_1511, Items.OAK_LOGS_1521, Items.WILLOW_LOGS_1519, Items.MAPLE_LOGS_1517,
            Items.YEW_LOGS_1515, Items.MAGIC_LOGS_1513, Items.TEAK_LOGS_6333, Items.MAHOGANY_LOGS_6332, Items.ACHEY_TREE_LOGS_2862)
        val WOM_RUNES = intArrayOf(Items.BLOOD_RUNE_565, Items.AIR_RUNE_556, Items.FIRE_RUNE_554)

        /** The wall patch under this section: 14933 at y 3688 is varbit 2100, down to 14937 at y 3684 (2104). */
        fun wallVarbit(wall: Scenery) = VB_WALLS[(3688 - wall.location.y).coerceIn(0, 4)]

        private fun say(player: Player, text: String) = sendPlayerDialogue(player, text, FacialExpression.NEUTRAL)
        private fun franklin(player: Player) = if (SwanSong.stage(player) == JOBS) SwanSong.vb(player, VB_FRANKLIN) else if (SwanSong.complete(player)) 4 else 0
    }

    override fun defineListeners() {
        // ---- people
        on(SwanSongDialogues.HERMAN, IntType.NPC, "talk-to") { player, node -> SwanSongDialogues.herman(player, node as NPC); true }
        on(intArrayOf(SwanSongDialogues.WOM_TALK, SwanSongDialogues.WOM_3838), IntType.NPC, "talk-to") { player, node -> SwanSongDialogues.wom(player, node as NPC); true }
        on(SwanSongDialogues.FRANKLIN, IntType.NPC, "talk-to") { player, node -> SwanSongDialogues.franklin(player, node as NPC); true }
        on(SwanSongDialogues.FRUMSCONE, IntType.NPC, "talk-to") { player, node -> SwanSongDialogues.frumscone(player, node as NPC); true }
        on(intArrayOf(SwanSongDialogues.CRAFTER_DOOR, *SwanSongDialogues.OTHER_CRAFTERS), IntType.NPC, "talk-to") { player, node ->
            SwanSongDialogues.crafter(player, node as NPC); true
        }
        on(intArrayOf(SwanSongDialogues.KATHY_RIVER, SwanSongDialogues.KATHY), IntType.NPC, "talk-to") { player, node -> SwanSongDialogues.kathy(player, node as NPC, false); true }
        on(SwanSongDialogues.KATHY, IntType.NPC, "travel") { player, node -> SwanSongDialogues.kathy(player, node as NPC, true); true }
        on(SwanSongDialogues.ARNOLD, IntType.NPC, "trade") { player, node ->
            if (!SwanSongDialogues.arnold(player, node as NPC, "trade")) openNpcShop(player, SwanSongDialogues.ARNOLD)
            true
        }
        onUseWith(IntType.NPC, IRON_SHEET, SwanSongDialogues.FRANKLIN) { player, _, with ->
            SwanSongDialogues.play(player, with as NPC, listOf(n(SwanSongDialogues.FRANKLIN, "You should be sticking the sheets to the wall, not to me!", FacialExpression.ANNOYED)))
            true
        }
        onUseWith(IntType.NPC, WOM_RUNES, SwanSongDialogues.WOM_FIGHTING) { player, _, with ->
            if (SwanSongScenes.runesForWom(player)) sendChat(with as NPC, "Thank you!")
            else sendMessage(player, "Nothing interesting happens.")
            true
        }

        // ---- Franklin's press: the firebox at the east end, the rollers at the west
        onUseWith(IntType.SCENERY, LOGS, FIREBOX_EMPTY) { player, used, _ ->
            if (franklin(player) !in 1..1) return@onUseWith nothing(player)
            if (removeItem(player, Item((used as Item).id, 1))) {
                SwanSong.setVb(player, VB_FRANKLIN, 2)
                sendDialogue(player, "The firebox of the press is now filled with wood.")
            }
            true
        }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, FIREBOX_LOGS) { player, _, _ ->
            if (franklin(player) != 2) return@onUseWith nothing(player)
            animate(player, 733)
            SwanSong.setVb(player, VB_FRANKLIN, 3)
            rewardXP(player, Skills.FIREMAKING, 40.0)
            sendDialogue(player, "The press is now hot enough to process iron.")
            true
        }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, FIREBOX_LIT) { player, _, _ -> say(player, "It's already lit!"); true }
        onUseWith(IntType.SCENERY, Items.IRON_BAR_2351, FIREBOX_EMPTY, FIREBOX_LOGS, FIREBOX_LIT) { player, _, _ ->
            say(player, "I should probably try putting metal bars into the OTHER end of the machine."); true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.TINDERBOX_590, *LOGS), PRESS_COLD, PRESS_HOT) { player, _, _ ->
            say(player, "The firebox is at the other end of the machine!"); true
        }
        onUseWith(IntType.SCENERY, Items.IRON_BAR_2351, PRESS_COLD) { player, _, _ -> say(player, "It's not hot enough to work at the moment."); true }
        onUseWith(IntType.SCENERY, Items.IRON_BAR_2351, PRESS_HOT) { player, _, _ ->
            if (franklin(player) != 3) return@onUseWith nothing(player)
            if (removeItem(player, Items.IRON_BAR_2351)) {
                animate(player, 898)
                addItemOrDrop(player, IRON_SHEET)
                sendMessage(player, "You press an iron bar into a sheet of iron.")
            }
            true
        }
        onUseWith(IntType.SCENERY, IRON_SHEET, PRESS_COLD, PRESS_HOT) { player, _, _ -> sendDialogue(player, "The iron sheet is not changed in any way."); true }
        onUseAnyWith(IntType.SCENERY, FIREBOX_EMPTY, FIREBOX_LOGS, FIREBOX_LIT, PRESS_COLD, PRESS_HOT) { player, _, _ ->
            say(player, "I'm not putting that into the press! I don't want to break it!"); true
        }

        // ---- the west wall
        onUseWith(IntType.SCENERY, IRON_SHEET, *BROKEN_WALLS) { player, _, with ->
            if (franklin(player) != 3) return@onUseWith nothing(player)
            if (!inInventory(player, Items.HAMMER_2347)) return@onUseWith run { sendMessage(player, "You need a hammer to fix the wall."); true }
            if (removeItem(player, IRON_SHEET)) {
                animate(player, 898)
                SwanSong.setVb(player, wallVarbit(with as Scenery), 1)
                sendDialogue(player, "The section of the wall is now fixed.")
            }
            true
        }
        onUseWith(IntType.SCENERY, Items.HAMMER_2347, *BROKEN_WALLS) { player, _, _ ->
            animate(player, 898)
            sendChat(player, "YAAAAARRRRGH!")
            sendDialogue(player, "You feel a lot calmer now, but it didn't achieve anything else. Maybe you should be using the iron sheet on the wall instead.")
            true
        }
        onUseAnyWith(IntType.SCENERY, *BROKEN_WALLS) { player, _, _ -> say(player, "I don't think that will help."); true }
        onUseWith(IntType.SCENERY, IRON_SHEET, *PATCHED_WALLS) { player, _, _ ->
            say(player, "This bit of wall is fine. I don't need to mess around with it now."); true
        }
        onUseWith(IntType.SCENERY, Items.HAMMER_2347, *PATCHED_WALLS) { player, _, _ ->
            animate(player, 898)
            sendChat(player, "YAAAAARRRRGH!")
            sendDialogue(player, "You feel a lot calmer now, but it didn't achieve anything else.")
            true
        }

        // ---- fresh monkfish
        on(QUEST_FISHING_SPOT, IntType.SCENERY, "net") { player, _ -> fish(player); true }
        onUseWith(IntType.SCENERY, FRESH_RAW, COLONY_RANGE) { player, _, _ -> cook(player); true }
        on(BARREL, IntType.SCENERY, "take-from") { player, _ ->
            if (SwanSong.stage(player) == JOBS && !SwanSong.arnoldDone(player)) say(player, "I think I should maybe catch my own.")
            else sendMessage(player, "Nothing interesting happens.")
            true
        }

        // ---- the rest of the Colony
        on(HERMANS_DESK, IntType.SCENERY, "search") { player, _ ->
            if (hasAnItem(player, HERMANS_BOOK).exists()) sendMessage(player, "You find nothing of interest.")
            else {
                addItemOrDrop(player, HERMANS_BOOK)
                sendItemDialogue(player, HERMANS_BOOK, "Amongst the papers on Herman's desk is a book. You 'borrow' it.")
            }
            true
        }
        on(HERMANS_BOOK, IntType.ITEM, "read") { player, _ -> HermansBook.read(player); true }
        on(PICKAXE_PILE, IntType.SCENERY, "take") { player, _ -> takeTool(player, Items.BRONZE_PICKAXE_1265); true }
        on(AXE_PILE, IntType.SCENERY, "take") { player, _ -> takeTool(player, Items.BRONZE_AXE_1351); true }
        on(SwanSong.BONE_SEEDS, IntType.ITEM, "open") { player, _ ->
            sendMessage(player, "Malignius told you to open the pot at the Colony: Herman will want to see it.")
            true
        }
    }

    private fun nothing(player: Player): Boolean {
        sendMessage(player, "Nothing interesting happens.")
        return true
    }

    private fun takeTool(player: Player, id: Int) {
        if (inInventory(player, id)) return sendMessage(player, "You already have one of those.")
        if (!hasSpaceFor(player, Item(id))) return sendMessage(player, "You don't have enough inventory space.")
        animate(player, 832)
        addItem(player, id)
    }

    /** Fresh monkfish for Arnold: level 62, a small net, and a sea troll after the first, third and fourth catch. */
    private fun fish(player: Player) {
        val arnold = SwanSong.vb(player, VB_ARNOLD)
        if (SwanSong.stage(player) != JOBS || arnold !in 1..5) { nothing(player); return }
        if (!inInventory(player, Items.SMALL_FISHING_NET_303)) return sendDialogue(player, "You need a net to catch these fish.")
        if (!hasLevelDyn(player, Skills.FISHING, 62)) return sendDialogue(player, "You need a Fishing level of at least 62 to net these fish.")
        if (SwanSongScenes.fishingTrollAlive(player)) return sendMessage(player, "The sea troll won't let you fish!")
        sendMessage(player, "You cast out your net...")
        submitIndividualPulse(player, object : Pulse(5) {
            override fun pulse(): Boolean {
                if (SwanSongScenes.fishingTrollAlive(player)) return true
                if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough inventory space."); return true }
                animate(player, 621)
                val level = getDynLevel(player, Skills.FISHING)
                if (RandomFunction.random(100) < (30 + (level - 62) * 2).coerceIn(30, 90)) {
                    addItem(player, FRESH_RAW)
                    rewardXP(player, Skills.FISHING, 1.0)
                    sendMessage(player, "You catch a fresh monkfish!")
                    val caught = (SwanSong.vb(player, VB_FISH) + 1).coerceAtMost(7)
                    SwanSong.setVb(player, VB_FISH, caught)
                    SwanSongScenes.afterCatch(player, caught)
                }
                return false
            }
            override fun stop() { super.stop(); animate(player, -1) }
        })
    }

    /** Cooking a fresh monkfish on the kitchen range: 10 Cooking xp; burns less as Cooking passes 62. */
    private fun cook(player: Player) {
        submitIndividualPulse(player, object : Pulse(4) {
            override fun pulse(): Boolean {
                if (!inInventory(player, FRESH_RAW)) return true
                animate(player, 883)
                removeItem(player, FRESH_RAW)
                val level = getDynLevel(player, Skills.COOKING)
                if (RandomFunction.random(100) < (55 + (level - 62) * 2).coerceIn(55, 100)) {
                    addItem(player, FRESH_COOKED)
                    rewardXP(player, Skills.COOKING, 10.0)
                    sendMessage(player, "You cook the monkfish.")
                } else {
                    addItem(player, BURNT)
                    sendMessage(player, "You accidentally burn the monkfish.")
                }
                return !inInventory(player, FRESH_RAW)
            }
        })
    }
}
