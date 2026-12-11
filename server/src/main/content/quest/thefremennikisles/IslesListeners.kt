package content.quest.thefremennikisles

import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_CENTRE
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_TAX
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_WEST
import content.quest.thefremennikisles.FremennikIsles.Companion.CAT_FED
import content.quest.thefremennikisles.FremennikIsles.Companion.FETCH_TUNA
import content.quest.thefremennikisles.FremennikIsles.Companion.GET_COSTUME
import content.quest.thefremennikisles.FremennikIsles.Companion.REPAIRING
import content.quest.thefremennikisles.FremennikIsles.Companion.SHIELD
import content.quest.thefremennikisles.FremennikIsles.Companion.STARTED
import content.quest.thefremennikisles.FremennikIsles.Companion.VARBIT_CENTRE_BRIDGE
import content.quest.thefremennikisles.FremennikIsles.Companion.VARBIT_WEST_BRIDGE
import content.quest.thefremennikisles.FremennikIsles.Companion.stage
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** The rope bridges of the Fremennik Isles: each end object's partner, as an offset (the same in the caves' copies). */
object Bridges {
    private val PARTNER: Map<Int, IntArray> = mapOf(
        21306 to intArrayOf(0, 7), 21307 to intArrayOf(0, -7),   // Neitiznot to the thin isle, west
        21308 to intArrayOf(0, 7), 21309 to intArrayOf(0, -7),   // and east
        21310 to intArrayOf(0, 7), 21311 to intArrayOf(0, -7),   // the western bridge north (mended in the quest)
        21312 to intArrayOf(0, 7), 21313 to intArrayOf(0, -7),   // the central bridge north (mended in the quest)
        21314 to intArrayOf(0, 7), 21315 to intArrayOf(0, -7),   // to the runite isle (Thakkrad mends it after the quest)
        21316 to intArrayOf(0, -3), 21317 to intArrayOf(0, 3),   // the caves: south to the Troll King's lair
        21318 to intArrayOf(-3, 0), 21319 to intArrayOf(3, 0),   // the caves: east
    )
    val ALL = PARTNER.keys.toIntArray()

    /** The tile past the far end of the bridge whose end is [node]. */
    fun farSide(node: Scenery): Location {
        val o = PARTNER[node.id]!!
        val sx = Integer.signum(o[0]); val sy = Integer.signum(o[1])
        return node.location.transform(o[0] + sx, o[1] + sy, 0)
    }

    fun walk(player: Player, from: Location, to: Location, then: () -> Unit) {
        val start = player.location
        val tiles = maxOf(Math.abs(to.x - start.x), Math.abs(to.y - start.y)).coerceAtLeast(1)
        lock(player, tiles + 1)
        forceMove(player, start, to, 0, tiles * 20, null, 819) { then() }
    }

    fun mended(player: Player, id: Int) = when (id) {
        21310, 21311 -> getAttribute(player, ATTR_WEST, false) || stage(player) > REPAIRING || FremennikIsles.unlocked(player)
        21312, 21313 -> getAttribute(player, ATTR_CENTRE, false) || stage(player) > REPAIRING || FremennikIsles.unlocked(player)
        21314, 21315 -> FremennikIsles.unlocked(player)
        else -> true
    }

    fun cross(player: Player, node: Scenery) {
        if (node.id == 21316 || node.id == 21317) { TrollCave.crossKingBridge(player, node); return }
        if (!mended(player, node.id)) {
            IslesLines.say(player, if (node.id >= 21314) IslesScript.L1036() else IslesScript.L958())
            return
        }
        walk(player, node.location, farSide(node)) {}
    }

    /** Repair: four ropes, four split logs, a knife and 20 Construction (boostable), during the Burgher's task. */
    fun repair(player: Player, node: Scenery) {
        val west = node.id == 21310 || node.id == 21311
        if (getAttribute(player, if (west) ATTR_WEST else ATTR_CENTRE, false) || FremennikIsles.unlocked(player) || stage(player) > REPAIRING) {
            IslesLines.say(player, IslesScript.L1033()); return
        }
        if (stage(player) != REPAIRING) { IslesLines.say(player, IslesScript.L958()); return }
        // the transcript's four refusals, in its order: Construction, the knife, the split logs, the rope
        val missing = listOf(getDynLevel(player, Skills.CONSTRUCTION) < 20, !inInventory(player, Items.KNIFE_946),
            amountInInventory(player, Items.SPLIT_LOG_10812) < 4, amountInInventory(player, Items.ROPE_954) < 4).indexOf(true)
        if (missing >= 0) { IslesLines.say(player, IslesScript.L1027(), missing); return }
        lock(player, 6)
        animate(player, 5756)
        runTask(player, 5) {
            if (!removeItem(player, Item(Items.SPLIT_LOG_10812, 4)) || !removeItem(player, Item(Items.ROPE_954, 4))) return@runTask
            setAttribute(player, if (west) ATTR_WEST else ATTR_CENTRE, true)
            setVarbit(player, if (west) VARBIT_WEST_BRIDGE else VARBIT_CENTRE_BRIDGE, 1, true)
            sendMessage(player, "You repair the bridge.")
        }
    }
}

class IslesListeners : InteractionListener {
    companion object {
        val PEOPLE = intArrayOf(
            NPCs.MORD_GUNNARS_5481, NPCs.MORD_GUNNARS_5482, NPCs.MARIA_GUNNARS_5507, NPCs.MARIA_GUNNARS_5508,
            NPCs.KING_GJUKI_SORVOTT_IV_5478, NPCs.THORKEL_SILKBEARD_5480, NPCs.HRING_HRING_5483, NPCs.FLOSI_DALKSSON_5484,
            NPCs.RAUM_URDA_STEIN_5485, NPCs.SKULI_MYRKA_5486, NPCs.KEEPA_KETTILON_5487, NPCs.VANLIGGA_GASTFRIHET_5495,
            NPCs.ERIC_5499, NPCs.BRENDT_5501, NPCs.GRUNDT_5502, NPCs.MAWNIS_BUROWGAR_5503, NPCs.MAWNIS_BUROWGAR_5504, 5530,
            NPCs.FRIDLEIF_SHIELDSON_5505, NPCs.THAKKRAD_SIGMUNDSON_5506, NPCs.KJEDELIG_UPPSEN_5518, NPCs.TROGEN_KONUNGARDE_5519,
            NPCs.SLUG_HEMLIGSSEN_5520, NPCs.BORK_SIGMUNDSON_5477, NPCs.HONOUR_GUARD_5514, NPCs.HONOUR_GUARD_5515, NPCs.HONOUR_GUARD_5516,
        )

        /** The chest behind the King's throne (21299, 21300): the jester's costume, once the King has asked for the spying. */
        @JvmStatic fun kingsChest(player: Player): Boolean {
            if (stage(player) < GET_COSTUME) return false
            openDialogue(player, IslesTalk(listOf(IslesScript.L9000()), IslesDialogues.Rules()))
            return true
        }

        /** The woodcutting stump in Neitiznot (21305): split arctic pine, or make the round shield. */
        @JvmStatic fun stump(player: Player): Boolean {
            if (!inInventory(player, Items.ARCTIC_PINE_LOGS_10810)) { sendMessage(player, "You need some arctic pine logs to use the stump."); return true }
            if (mayMakeShield(player) && shieldMaterials(player)) openDialogue(player, StumpChoice()) else split(player)
            return true
        }

        fun mayMakeShield(player: Player) = stage(player) >= SHIELD || FremennikIsles.unlocked(player)
        fun shieldMaterials(player: Player) = amountInInventory(player, Items.ARCTIC_PINE_LOGS_10810) >= 2 && inInventory(player, Items.ROPE_954)
            && inInventory(player, Items.BRONZE_NAILS_4819) && inInventory(player, Items.HAMMER_2347)

        fun hasAxe(player: Player) = intArrayOf(Items.BRONZE_AXE_1351, Items.IRON_AXE_1349, Items.STEEL_AXE_1353, Items.BLACK_AXE_1361, Items.MITHRIL_AXE_1355,
            Items.ADAMANT_AXE_1357, Items.RUNE_AXE_1359, Items.DRAGON_AXE_6739, Items.INFERNO_ADZE_13661).any { inInventory(player, it) || inEquipment(player, it) }

        fun split(player: Player) {
            if (getStatLevel(player, Skills.WOODCUTTING) < 56) { sendMessage(player, "You need a Woodcutting level of 56 to split arctic pine logs."); return }
            if (!hasAxe(player)) { sendMessage(player, "You need an axe to split the logs."); return }
            lock(player, 3)
            animate(player, 879)
            runTask(player, 2) {
                if (removeItem(player, Items.ARCTIC_PINE_LOGS_10810)) {
                    addItem(player, Items.SPLIT_LOG_10812)
                    sendMessage(player, "You split the log.")
                }
            }
        }

        fun makeShield(player: Player) {
            if (getStatLevel(player, Skills.WOODCUTTING) < 56) { sendMessage(player, "You need a Woodcutting level of 56 to make the shield."); return }
            lock(player, 4)
            animate(player, 5754)
            runTask(player, 3) {
                if (!removeItem(player, Item(Items.ARCTIC_PINE_LOGS_10810, 2)) || !removeItem(player, Items.ROPE_954) || !removeItem(player, Items.BRONZE_NAILS_4819)) return@runTask
                addItem(player, Items.FREMENNIK_ROUND_SHIELD_10826)
                rewardXP(player, Skills.CRAFTING, 34.0)
                // the OSRS transcript's line, with the shield under this cache's name (OSRS renamed it the Neitiznot shield)
                sendMessage(player, IslesLines.text(player, IslesScript.L1986()).replace("Neitiznot shield", getItemName(Items.FREMENNIK_ROUND_SHIELD_10826)))
            }
        }
    }

    class StumpChoice : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> { options("Split the logs.", "Make a Fremennik round shield."); stage = 1 }
                1 -> { end(); if (buttonID == 1) split(player!!) else makeShield(player!!) }
            }
        }
    }

    override fun defineListeners() {
        on(PEOPLE, IntType.NPC, "talk-to") { player, node -> IslesDialogues.open(player, node as NPC); return@on true }
        on(NPCs.BORK_SIGMUNDSON_5477, IntType.NPC, "request-supplies") { player, node -> IslesDialogues.open(player, node as NPC); return@on true }

        // Hrafn: talk, and the tuna
        on(NPCs.HRH_HRAFN_5479, IntType.NPC, "talk-to") { player, node ->
            val catspeak = inEquipment(player, Items.CATSPEAK_AMULET_4677) || inEquipment(player, Items.CATSPEAK_AMULETE_6544)
            openDialogue(player, IslesTalk(listOf(listOf(S("Player", "Hello cat."), S("Hrafn", if (catspeak) "One does not wish to be disturbed." else "Meow!")) +
                (if (catspeak) listOf(S("Player", "What?")) else emptyList())), IslesDialogues.Rules()), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.RAW_TUNA_359, NPCs.HRH_HRAFN_5479) { player, _, with ->
            val st = stage(player)
            if (st == FETCH_TUNA) openDialogue(player, IslesTalk(listOf(IslesScript.L225()), IslesDialogues.Rules()), with as NPC)
            else sendMessage(player, "Hrafn glances at your gift with a disdain normally reserved for animal dung. He's unimpressed.")
            return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.TUNA_361, NPCs.HRH_HRAFN_5479) { player, _, with ->
            openDialogue(player, IslesTalk(listOf(IslesScript.L215()), IslesDialogues.Rules()), with as NPC); return@onUseWith true
        }
        onUseWith(IntType.NPC, intArrayOf(Items.RAW_TUNA_360, Items.TUNA_362), NPCs.HRH_HRAFN_5479) { player, _, with ->
            openDialogue(player, IslesTalk(listOf(IslesScript.L220()), IslesDialogues.Rules()), with as NPC); return@onUseWith true
        }

        // the tax bag
        on(FremennikIsles.TAX_BAGS, IntType.ITEM, "check tax", "check taxes") { player, _ ->
            // the transcript's empty bag ("The bag contains 0 gold pieces."), its count the bag's own
            sendMessage(player, IslesLines.text(player, IslesScript.L1232()).replace("0", getAttribute(player, ATTR_TAX, 0).toString()))
            return@on true
        }
        onUseWith(IntType.NPC, FremennikIsles.TAX_BAGS, NPCs.THORKEL_SILKBEARD_5480) { player, _, with ->
            val st = stage(player)
            val full = if (st == FremennikIsles.WINDOW_TAX) IslesDialogues.windowsDone(player) else IslesDialogues.beardsDone(player)
            if (full) IslesDialogues.open(player, with as NPC)
            else openDialogue(player, IslesTalk(listOf(IslesScript.L1213()), IslesDialogues.Rules()), with as NPC)
            return@onUseWith true
        }

        // yak-hide must be cured by Thakkrad before the needle will take it (the cured hide is YakArmourPlugin's)
        onUseWith(IntType.ITEM, Items.NEEDLE_1733, Items.YAK_HIDE_10818) { player, used, _ ->
            IslesLines.say(player, IslesScript.L1936(), cond = if (used.id == Items.YAK_HIDE_10818) "Using uncured yak-hide on needle:" else "Using needle on uncured yak-hide:")
            return@onUseWith true
        }

        // the chest's open state, the stump's logs
        on(21300, IntType.SCENERY, "search") { player, _ -> if (!kingsChest(player)) sendMessage(player, "The chest is empty."); return@on true }
        onUseWith(IntType.SCENERY, Items.ARCTIC_PINE_LOGS_10810, 21305) { player, _, _ -> stump(player); return@onUseWith true }

        // the rope bridges, and the two the quest mends
        on(Bridges.ALL, IntType.SCENERY, "walk-across", "cross-bridge") { player, node -> Bridges.cross(player, node as Scenery); return@on true }
        on(intArrayOf(21310, 21311, 21312, 21313), IntType.SCENERY, "repair") { player, node -> Bridges.repair(player, node as Scenery); return@on true }

        // the troll caves
        on(21584, IntType.SCENERY, "open") { player, _ -> TrollCave.enter(player); return@on true }
        on(intArrayOf(21585, 21586), IntType.SCENERY, "open") { player, node -> TrollCave.enterOther(player, node as Scenery); return@on true }
        on(intArrayOf(21597, 21598, 21599), IntType.SCENERY, "exit") { player, _ -> TrollCave.leave(player); return@on true }
        on(21560, IntType.SCENERY, "exit-cave") { player, _ -> TrollCave.leave(player); return@on true }
        on(21592, IntType.SCENERY, "climb-up") { player, _ -> animate(player, 828); runTask(player, 1) { TrollCave.leave(player) }; return@on true }
        on(TrollCave.CORPSE, IntType.SCENERY, "decapitate") { player, node -> TrollCave.decapitate(player, node as Scenery); return@on true }
    }
}
