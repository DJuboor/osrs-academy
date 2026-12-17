package content.quest.toktzketdill

import content.data.skill.SkillingTool
import content.quest.toktzketdill.TokTzKetDill.Companion.CHAMBER
import content.quest.toktzketdill.TokTzKetDill.Companion.CHISEL
import content.quest.toktzketdill.TokTzKetDill.Companion.COMPLETE
import content.quest.toktzketdill.TokTzKetDill.Companion.GUIDE
import content.quest.toktzketdill.TokTzKetDill.Companion.HAMMER
import content.quest.toktzketdill.TokTzKetDill.Companion.HUR_BREKT
import content.quest.toktzketdill.TokTzKetDill.Companion.HUR_FROK
import content.quest.toktzketdill.TokTzKetDill.Companion.HUR_KLAG
import content.quest.toktzketdill.TokTzKetDill.Companion.IFACE_NUMBERS
import content.quest.toktzketdill.TokTzKetDill.Companion.IFACE_TABLET
import content.quest.toktzketdill.TokTzKetDill.Companion.KET_GROL
import content.quest.toktzketdill.TokTzKetDill.Companion.KET_JOK
import content.quest.toktzketdill.TokTzKetDill.Companion.KET_LURK
import content.quest.toktzketdill.TokTzKetDill.Companion.KET_ROK
import content.quest.toktzketdill.TokTzKetDill.Companion.KILLED
import content.quest.toktzketdill.TokTzKetDill.Companion.MEJ_KOL
import content.quest.toktzketdill.TokTzKetDill.Companion.MEJ_LOR
import content.quest.toktzketdill.TokTzKetDill.Companion.MEJ_MALK
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_JOK
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_KLAG
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_KOL
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_MOR
import content.quest.toktzketdill.TokTzKetDill.Companion.OAK_PLANK
import content.quest.toktzketdill.TokTzKetDill.Companion.PERMITTED
import content.quest.toktzketdill.TokTzKetDill.Companion.PILLAR
import content.quest.toktzketdill.TokTzKetDill.Companion.RELDO
import content.quest.toktzketdill.TokTzKetDill.Companion.STONE_SLAB
import content.quest.toktzketdill.TokTzKetDill.Companion.STONE_TABLET
import content.quest.toktzketdill.TokTzKetDill.Companion.TAUGHT
import content.quest.toktzketdill.TokTzKetDill.Companion.TOURIST_GUIDE
import content.quest.toktzketdill.TokTzKetDill.Companion.TRAPPED_HUR
import content.quest.toktzketdill.TokTzKetDill.Companion.TREATED_PLANK
import content.quest.toktzketdill.TokTzKetDill.Companion.TUNNEL_1
import content.quest.toktzketdill.TokTzKetDill.Companion.XIL_MOR
import content.quest.toktzketdill.TokTzKetDill.Companion.XIL_TOG
import content.quest.toktzketdill.TokTzKetDill.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location

class TokTzKetDillListeners : InteractionListener {
    companion object {
        /** The stone slab vein: the obsidian walls east of Hur-Brekt (9376 as placed; 31229 the cache's vein, 31230 worked out). */
        val VEINS = intArrayOf(9376, 31229)
        const val VEIN_SPENT = 31230
        /** Slabs taken from each vein tile since it last refilled: two each (2009 snapshot). */
        private val worked = HashMap<Location, Int>()

        /** The Varrock Palace library bookcase with the guide (31207 at 3207,3492; the id is also placed in a cave far south). */
        val GUIDE_SHELF: Location = Location.create(3207, 3492, 0)

        val MINE_DOOR: Location = Location.create(2526, 5181, 0)
        /** The TzHaar mine, the closed ring of caves to the north-east with the obsidian walls: its own mouth, and the tile before it. */
        val MINE_EXIT: Location = Location.create(2542, 5190, 0)
        val MINE_IN: Location = Location.create(2543, 5192, 0)
        val CORRIDOR_SOUTH: Location = Location.create(2509, 5181, 0)
        val CORRIDOR_NORTH: Location = Location.create(2508, 5191, 0)
        val LAIR_DOOR: Location = Location.create(2508, 5215, 0)

        /**
         * The city's cave entrances (31292, also shown by the multilocs 31276-31278) that are this quest's: the TzHaar
         * mine behind Ket-Rok, the two ends of the corridor from the collapse to the TokTz-Ket-Dill mine, and the lair.
         * Hooked from [content.area.tzhaar.TzhaarListeners], which owns the option. False for the others.
         */
        @JvmStatic
        fun goThrough(player: Player, obj: Scenery): Boolean {
            val at = obj.location
            when {
                at == MINE_DOOR -> {
                    val stage = stage(player)
                    if (stage < PERMITTED && stage < COMPLETE) {
                        sendNPCDialogue(player, KET_ROK, "No. Ket-Grol has not said JalYt may enter.", FacialExpression.ANGRY) // not in the transcript
                        return true
                    }
                    teleport(player, MINE_IN)
                }
                at == MINE_EXIT -> teleport(player, Location.create(2527, 5180, 0))
                at == CORRIDOR_SOUTH -> teleport(player, Location.create(2509, 5193, 0))
                at == CORRIDOR_NORTH -> teleport(player, Location.create(2510, 5180, 0))
                at == LAIR_DOOR -> {
                    val stage = stage(player)
                    when {
                        stage == CHAMBER -> openDialogue(player, LairWarningDialogue())
                        else -> sendMessage(player, "The small cave is empty now.") // not in the transcript
                    }
                }
                else -> return false
            }
            return true
        }

        /**
         * What the quest helper shows in the tunnels: each damage still to fix that can be walked to from here, its tile in the
         * player's copy and the material. The third tunnel's west lies beyond a cave-in as wide as the way ([DillTunnels.GAP]):
         * it is jumped, the far side mended and jumped again before its pillar goes up, or that pillar is pushed over.
         */
        @JvmStatic
        fun puzzleRepairs(player: Player): List<Map<String, Any>>? {
            val run = DillTunnels.current(player) ?: return null
            val done = DillTunnels.repaired(player)
            fun reached(l: Location) = getScenery(l)?.let { core.game.world.map.path.Pathfinder.find(player, it) }?.let { it.isSuccessful && !it.isMoveNear } == true
            fun at(l: Location, option: String) = listOf(linkedMapOf<String, Any>("x" to l.x, "y" to l.y, "z" to l.z, "option" to option))
            val left = DillTunnels.here(player, run)
            val gap = run.local(DillTunnels.GAP)
            val (pillar, rest) = left.partition { DillTunnels.GAP in it.tiles }
            val near = rest.filter { s -> s.tiles.any { reached(run.local(it)) } }
            if (near.isEmpty() && run.source(player.location).z == DillTunnels.GAP.z) {
                if (rest.isNotEmpty()) return at(gap, if (pillar.isEmpty()) "Push-over" else "Jump-over")
                if (pillar.isNotEmpty() && DillTunnels.beyondGap(run.source(player.location))) return at(gap, "Jump-over")
            }
            return near.ifEmpty { pillar }.flatMap { spot ->
                spot.tiles.filter { DillTunnels.key(it) !in done }.map { tile ->
                    val l = run.local(tile)
                    linkedMapOf<String, Any>("x" to l.x, "y" to l.y, "z" to l.z, "use" to if (spot.pillar) "Pillar" else "Treated oak plank",
                        "amount" to if (spot.pillar) 1 else if (spot.wall) 1 else 2)
                }
            }
        }
    }

    override fun defineListeners() {
        // ---- people ----
        on(intArrayOf(MEJ_MALK, XIL_TOG, HUR_FROK), IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, GuardsDialogue(), node as NPC); true }
        onUseWith(IntType.NPC, OAK_PLANK, HUR_FROK) { player, _, with -> DialogueLabeller.open(player, GuardsDialogue(), with as NPC); true }
        on(KET_GROL, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, GrolDialogue(), node as NPC); true }
        on(KET_ROK, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, RokDialogue(), node as NPC); true }
        on(KET_LURK, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, LurkDialogue(), node as NPC); true }
        on(MEJ_LOR, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MejLorDialogue(), node as NPC); true }
        on(HUR_BREKT, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, BrektDialogue(), node as NPC); true }
        on(KET_JOK, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MinerDialogue(MINER_JOK), node as NPC); true }
        on(XIL_MOR, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MinerDialogue(MINER_MOR), node as NPC); true }
        on(MEJ_KOL, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MinerDialogue(MINER_KOL), node as NPC); true }
        on(HUR_KLAG, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MinerDialogue(MINER_KLAG), node as NPC); true }
        on(TRAPPED_HUR, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, TrappedHurDialogue(), node as NPC); true }

        // ---- the list, the guide and the vein ----
        on(STONE_TABLET, IntType.ITEM, "read") { player, _ -> openInterface(player, IFACE_TABLET); true }
        on(TOURIST_GUIDE, IntType.ITEM, "read") { player, _ -> openDialogue(player, GuideReading()); true }

        on(31207, IntType.SCENERY, "search") { player, node ->
            if (node.location != GUIDE_SHELF) { sendMessage(player, "You search the bookcase but find nothing of interest."); return@on true }
            if (stage(player) in RELDO until COMPLETE && !inInventory(player, TOURIST_GUIDE)) {
                addItemOrDrop(player, TOURIST_GUIDE)
                sendItemDialogue(player, TOURIST_GUIDE, "You find the TzHaar Tourist Guide.")
            } else sendMessage(player, "You search the bookcase but find nothing of interest.")
            true
        }

        on(VEINS, IntType.SCENERY, "mine") { player, node -> mineSlab(player, node as Scenery) }
        on(VEIN_SPENT, IntType.SCENERY, "mine") { player, _ -> sendMessage(player, "There is no more stone in this part of the vein."); true }

        onUseWith(IntType.ITEM, CHISEL, STONE_SLAB) { player, _, _ ->
            if (!inInventory(player, HAMMER)) { sendMessage(player, "You need a hammer to shape the slab."); return@onUseWith true }
            if (!hasLevelDyn(player, Skills.CRAFTING, 43)) { sendMessage(player, "You need a Crafting level of 43 to make a pillar."); return@onUseWith true }
            if (removeItem(player, STONE_SLAB)) {
                animate(player, 885)
                addItem(player, PILLAR)
                rewardXP(player, Skills.CRAFTING, 20.0)
                sendMessage(player, "You chisel the stone slab into a pillar.")
            }
            true
        }

        // ---- the city's crack and caves ----
        on(DillTunnels.CRACK, IntType.SCENERY, "go-through") { player, node ->
            if (DillTunnels.current(player) != null) return@on DillTunnels.goBack(player, node as Scenery)
            val stage = stage(player)
            when {
                stage in TUNNEL_1 until CHAMBER -> DillTunnels.enterFromCity(player)
                stage >= CHAMBER -> sendMessage(player, "The tunnels are safe now: the TzHaar use the main tunnel again.") // not in the transcript
                else -> sendNPCDialogue(player, KET_GROL, "Ket-Grol cannot possibly let JalYt enter unless JalYt is prepared.", FacialExpression.ANGRY)
            }
            true
        }
        on(intArrayOf(31276, 31277, 31278), IntType.SCENERY, "go-through") { player, node -> goThrough(player, node as Scenery) || run { sendMessage(player, "Nothing interesting happens."); true } }
        on(intArrayOf(31276, 31277, 31278, 31258), IntType.SCENERY, "mine-through") { player, _ ->
            sendNPCDialogue(player, MEJ_MALK, "If we mine, we risk another collapse. TokTz-Ket-Dill's tunnels are very unstable and run right under TzHaar city.")
            true
        }

        // ---- inside the tunnels ----
        onUseWith(IntType.SCENERY, intArrayOf(TREATED_PLANK, PILLAR), *(DillTunnels.WALLS + DillTunnels.CAVE_INS)) { player, used, with ->
            DillTunnels.repair(player, used as Item, with as Scenery)
        }
        on(DillTunnels.CAVE_INS, IntType.SCENERY, "jump-over") { player, node -> DillTunnels.jumpCaveIn(player, node as Scenery) }
        on(DillTunnels.STONE_PILLAR, IntType.SCENERY, "push-over") { player, node -> DillTunnels.pushOver(player, node as Scenery) }
        on(intArrayOf(DillTunnels.COLLAPSED_1, DillTunnels.COLLAPSED_2, DillTunnels.COLLAPSED_3), IntType.SCENERY, "mine-through") { player, node ->
            DillTunnels.mineThrough(player, node as Scenery)
        }
        on(intArrayOf(DillTunnels.BACK_2, DillTunnels.BACK_3), IntType.SCENERY, "go-through") { player, node -> DillTunnels.goBack(player, node as Scenery) }
        on(DillTunnels.STEPPING_STONES, IntType.SCENERY, "jump-over") { player, _ -> DillTunnels.jumpStones(player) }
        on(DillTunnels.ROCK, IntType.SCENERY, "push") { player, node -> DillTunnels.pushRock(player, node as Scenery) }
    }

    /** Magma mining: taught by Hur-Brekt, Mining 41, any pickaxe; 40 Mining experience a slab. */
    private fun mineSlab(player: Player, obj: Scenery): Boolean {
        val stage = stage(player)
        if (stage < TAUGHT) { sendMessage(player, "You do not know the technique to mine stone slabs."); return true }
        if (!hasLevelDyn(player, Skills.MINING, 41)) { sendMessage(player, "You need a Mining level of 41 to mine stone slabs."); return true }
        val pick = SkillingTool.getPickaxe(player)
        if (pick == null) { sendMessage(player, "You need a pickaxe to mine this rock."); return true }
        if (freeSlots(player) == 0) { sendMessage(player, "Your inventory is too full to hold any more stone."); return true }
        animate(player, pick.getAnimation())
        lock(player, 3)
        runTask(player, 3) {
            if (!obj.isActive) return@runTask
            addItem(player, STONE_SLAB)
            rewardXP(player, Skills.MINING, 40.0)
            sendMessage(player, "You manage to mine a stone slab.")
            val n = (worked[obj.location] ?: 0) + 1
            if (n >= 2) { worked.remove(obj.location); replaceScenery(obj, VEIN_SPENT, 20) } else worked[obj.location] = n
        }
        return true
    }
}

/** "You open a book and see that there is a note stuck to the inside of the cover." */
class GuideReading : DialogueLabeller() {
    override fun addConversation() {
        line("You open a book and see that there is a note stuck to the inside of the cover.")
        options(
            DialogueOption("book", "Read the book.", skipPlayer = true),
            DialogueOption("note", "Read the note.", skipPlayer = true),
            title = "What do you want to do?"
        )
        label("book")
            exec { player, _ -> read(player) }
            // unfinished: the guide's own pages (runescape.wiki "TzHaar Tourist Guide") could not be fetched, so the book's text is owed
            line("The book explains TzHaar words for visiting JalYt. With it you can", "make sense of TzHaar-Ket-Grol's list.")
        label("note")
            exec { player, _ -> read(player); openInterface(player, IFACE_NUMBERS) }
    }

    private fun read(player: Player) { if (stage(player) == RELDO) TokTzKetDill.setStage(player, GUIDE) }
}
