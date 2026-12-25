package content.area.varrock

import content.data.Quests
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The ground floor's cleaning area: take an uncleaned find from the specimen rocks, clean it at a specimen table in
 * leather boots and gloves with a trowel, rock pick and specimen brush, show what turns up to an archaeologist, then
 * put the five museum-worthy artefacts in their cases (10 kudos each) and the rest in the storage crate for a reward.
 * Also the "Study" of every display case in the museum, from the case texts on the museum's interfaces.
 */
object Specimens {
    const val ROCKS = 24559
    val TABLES = intArrayOf(24555, 24556)
    const val CRATE = 24534
    val ARCHAEOLOGISTS = intArrayOf(5932, 5933, 5934, 5935, 5936, 5937)

    /** A find put on display: item, the varbit that fills its case, the case's number, the case's scenery ids. */
    class Find(val item: Int, val key: String, val varbit: Int, val case: Int, val scenery: IntArray)
    val FINDS = listOf(
        Find(Items.OLD_SYMBOL_11182, "Old symbol", Kudos.VB_SYMBOL_OLD, 36, intArrayOf(12137, 24539)),
        Find(Items.ANCIENT_SYMBOL_11181, "Ancient symbol", Kudos.VB_SYMBOL_ANCIENT, 37, intArrayOf(12138, 24540)),
        Find(Items.ANCIENT_COIN_11180, "Ancient coin", Kudos.VB_COIN_ANCIENT, 44, intArrayOf(12234, 24548)),
        Find(Items.OLD_COIN_11179, "Old coin", Kudos.VB_COIN_OLD, 45, intArrayOf(15484, 24549)),
        Find(Items.POTTERY_11178, "piece of pottery", Kudos.VB_POTTERY, 22, intArrayOf(12139, 24542, 24543)),
    )
    val CRATE_ITEMS = intArrayOf(Items.POTTERY_11178, Items.JEWELLERY_11177, Items.OLD_CHIPPED_VASE_11183, Items.ARROWHEADS_11176)

    fun equipped(player: Player) = inEquipment(player, Items.LEATHER_BOOTS_1061) && inEquipment(player, Items.LEATHER_GLOVES_1059) &&
        inInventory(player, Items.TROWEL_676) && inInventory(player, Items.ROCK_PICK_675) && inInventory(player, Items.SPECIMEN_BRUSH_670)

    private fun placed(player: Player, f: Find) = getVarbit(player, f.varbit) == 1
    private fun told(player: Player, f: Find) = getAttribute(player, "/save:vm:told:${f.key}", false)

    fun clean(player: Player, find: Item) {
        if (!equipped(player)) {
            sendMessage(player, "You need to wear leather boots and gloves, and carry a trowel, rock pick and specimen brush, to clean finds.")
            return
        }
        lock(player, 4)
        animate(player, Animation(6217))
        sendMessage(player, "You carefully begin to clean the find...")
        runTask(player, 3) {
            if (!removeItem(player, find.id)) return@runTask
            if (RandomFunction.random(100) < 14) {
                sendMessage(player, "The find crumbles to dust in your hands - oops! Better not let the professionals see that one!")
                return@runTask
            }
            val got = roll(player)
            addItemOrDrop(player, got.id, got.amount)
            sendMessage(player, "You find ${if (got.amount > 1) "some" else "a"} ${got.name.lowercase()}.")
        }
    }

    /** The cleaning table: uniques until each is found, the common artefacts, else the unremarkable finds. */
    private fun roll(player: Player): Item {
        val uniques = FINDS.filter { it.item != Items.POTTERY_11178 && !placed(player, it) && !inInventory(player, it.item) }.map { it.item }.toMutableList()
        if (getVarbit(player, Kudos.VB_NECKLACE) == 0 && !inInventory(player, Items.CLEAN_NECKLACE_11195)) uniques += Items.CLEAN_NECKLACE_11195
        val weights = uniques.map { if (it == Items.CLEAN_NECKLACE_11195) 1 else 3 }
        var r = RandomFunction.random(51)
        for ((i, w) in weights.withIndex()) { if (r < w) return Item(uniques[i]); r -= w }
        if (r < 38) return Item(CRATE_ITEMS[RandomFunction.random(CRATE_ITEMS.size)])
        val junk = listOf(Items.BROKEN_ARROW_687 to 26, Items.BROKEN_GLASS_1469 to 26, Items.IRON_DAGGER_1203 to 26, Items.UNCUT_JADE_1627 to 13, Items.BONES_526 to 13, Items.COINS_995 to 13)
        var x = RandomFunction.random(junk.sumOf { it.second })
        for ((id, w) in junk) { if (x < w) return Item(id, if (id == Items.COINS_995) 5 else 1); x -= w }
        return Item(Items.BONES_526)
    }

    /** The storage crate's rewards for a common artefact. */
    fun crate(player: Player, used: Item) {
        if (!removeItem(player, used.id)) return
        val table = listOf(
            19 to { Item(Items.COINS_995, RandomFunction.random(17, 70)) }, 21 to { Item(Items.BOWL_1923) }, 21 to { Item(Items.EMPTY_POT_1931) },
            10 to { Item(Items.IRON_BOLTS_9140, RandomFunction.random(1, 11)) }, 10 to { Item(Items.IRON_DAGGER_1203) }, 10 to { Item(Items.BRONZE_LIMBS_9420) },
            10 to { Item(Items.WOODEN_STOCK_9440) }, 10 to { Item(Items.TIN_ORE_438) }, 10 to { Item(Items.COPPER_ORE_436) }, 7 to { Item(Items.IRON_ORE_440) },
            10 to { Item(Items.COAL_453) }, 5 to { Item(Items.MITHRIL_ORE_447) }, 10 to { Item(Items.IRON_KNIFE_863) },
            10 to { Item(Items.IRON_DART_807, RandomFunction.random(1, 51)) }, 10 to { Item(Items.IRON_ARROWTIPS_40, RandomFunction.random(1, 50)) },
            5 to { Item(Items.UNCUT_JADE_1627) }, 5 to { Item(Items.UNCUT_OPAL_1625) }, 10 to { Item(Items.BIG_BONES_532) }, 2 to { Item(Kudos.LAMP_CRATE) },
        )
        var x = RandomFunction.random(table.sumOf { it.first })
        var got = Item(Items.EMPTY_POT_1931)
        for ((w, f) in table) { if (x < w) { got = f(); break }; x -= w }
        addItemOrDrop(player, got.id, got.amount)
        sendMessage(player, "You place your find in the crate and take ${if (got.amount > 1) "some" else "a"} ${got.name.lowercase()} from it.")
    }

    // ---- The archaeologists ----

    private fun a(player: Player, npc: NPC, raw: List<String>) = lines(player, npc.id, raw)

    fun archaeologist(player: Player, npc: NPC): List<Step> {
        val hello = a(player, npc, MuseumData.ARCH["hello${RandomFunction.random(1, 4)}"]!!)
        return hello + Choose("Select an Option", listOf(
            "Yes, how can I help out?" to { a(player, npc, MuseumData.ARCH["help"]!! + MuseumData.ARCH[if (equipped(player)) "gear" else "nogear"]!!) },
            "I found something interesting." to { a(player, npc, MuseumData.ARCH["found"]!!) + showFind(player, npc) },
            "No thanks." to { a(player, npc, MuseumData.ARCH["watch"]!!) },
        ))
    }

    /** What the archaeologist says of the first interesting thing in the inventory, in the transcript's order. */
    fun showFind(player: Player, npc: NPC, only: Int = -1): List<Step> {
        val order = listOf(Items.CLEAN_NECKLACE_11195, Items.OLD_COIN_11179, Items.ANCIENT_COIN_11180, Items.ANCIENT_SYMBOL_11181,
            Items.OLD_SYMBOL_11182, Items.POTTERY_11178, Items.ARROWHEADS_11176, Items.JEWELLERY_11177, Items.OLD_CHIPPED_VASE_11183)
        val item = order.firstOrNull { (only == -1 || it == only) && inInventory(player, it) } ?: return a(player, npc, MuseumData.ARCH["lost"]!!)
        return when (item) {
            Items.CLEAN_NECKLACE_11195 -> a(player, npc, MuseumData.FINDS["Clean necklace"]!![0]) + Act { p ->
                removeItem(p, Items.CLEAN_NECKLACE_11195)
                setVarbit(p, Kudos.VB_NECKLACE, 1, true)
            }
            Items.JEWELLERY_11177 -> a(player, npc, MuseumData.FINDS["piece of Jewellery"]!![0]).filter { it !is Box } +
                Act { p -> if (removeItem(p, Items.JEWELLERY_11177)) platform.market.CoinFlow.pay(p, "npc_trades", 5) } +
                Box("The archaeologist gives you 5 coins... must have been worth a lot in his day!")
            Items.ARROWHEADS_11176 -> a(player, npc, MuseumData.FINDS["Arrowheads"]!![0])
            Items.OLD_CHIPPED_VASE_11183 -> a(player, npc, MuseumData.FINDS["Old chipped vase"]!![0])
            else -> {
                val find = FINDS.first { it.item == item }
                val states = MuseumData.FINDS[find.key]!!
                val state = when { placed(player, find) -> 2; told(player, find) -> 1; else -> 0 }
                a(player, npc, states[minOf(state, states.size - 1)]) + Act { p -> if (state == 0) setAttribute(p, "/save:vm:told:${find.key}", true) }
            }
        }
    }

    /** Putting an artefact in its case: only once the archaeologist has said where it goes. */
    fun place(player: Player, used: Item, caseId: Int): Boolean {
        val f = FINDS.firstOrNull { it.item == used.id } ?: return false
        if (caseId !in f.scenery) {
            sendMessage(player, "That doesn't belong in this case.")
            return true
        }
        if (placed(player, f)) {
            sendMessage(player, "There is already one of those on display.")
            return true
        }
        if (!told(player, f)) {
            sendMessage(player, "You should show this to one of the archaeologists first.")
            return true
        }
        lock(player, 2)
        animate(player, Animation(6387))
        if (!removeItem(player, used.id)) return true
        setVarbit(player, f.varbit, 1, true)
        Kudos.add(player, 10)
        sendMessage(player, "You put the ${used.name.lowercase()} in display case ${f.case}.")
        return true
    }

    // ---- Studying the display cases ----

    /** Scenery id -> case number (OSRS wiki's display case pages; ids confirmed against this world's placements). */
    val CASE_IDS = mapOf(
        24645 to 1, 24650 to 2, 24663 to 3, 24647 to 4, 24651 to 5, 24641 to 6, 24655 to 7, 24629 to 8, 24654 to 9, 24660 to 10,
        24648 to 11, 24659 to 12, 24646 to 14, 24640 to 15, 24622 to 16, 24643 to 17, 24656 to 18, 24628 to 19, 24634 to 20,
        24631 to 21, 24543 to 22, 24542 to 22, 12139 to 22, 24637 to 23, 24551 to 24, 24649 to 25, 24657 to 26, 24621 to 27,
        24624 to 28, 24635 to 29, 24625 to 31, 24644 to 32, 24658 to 33, 24632 to 34, 24652 to 35,
        24539 to 36, 12137 to 36, 24540 to 37, 12138 to 37, 24541 to 38, 24544 to 40, 24545 to 41, 24546 to 42, 12232 to 42,
        24547 to 43, 12233 to 43, 24548 to 44, 12234 to 44, 24549 to 45, 15484 to 45, 24661 to 47, 24620 to 46, 24630 to 21,
    )
    private val GROUND = setOf(22, 27, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45)

    /** Case 24 and case 4 share 24647 in the wiki; tell them apart by floor. */
    fun caseNumber(id: Int, plane: Int): Int? = if (id == 24647 && plane == 1) 4 else CASE_IDS[id]

    private fun applies(player: Player, c: Case): Boolean {
        val cond = c.condition
        if (cond.isEmpty()) return true
        val quest = Quests.values().firstOrNull { cond.contains(it.questName) }
        return when {
            cond.startsWith("after adding pottery") -> getVarbit(player, Kudos.VB_POTTERY) == 1
            cond.startsWith("after telling about") -> Stories.ALL.any { cond.contains(it.key) && Stories.told(player, it) }
            cond.startsWith("before") -> quest != null && !isQuestComplete(player, quest)
            cond.startsWith("during") -> quest != null && getQuestStage(player, quest) in 1..99
            cond.startsWith("after") -> quest != null && isQuestComplete(player, quest)
            else -> false
        }
    }

    fun study(player: Player, id: Int, plane: Int) {
        val n = caseNumber(id, plane) ?: return
        val variants = MuseumData.CASES[n] ?: return
        val c = variants.lastOrNull { applies(player, it) } ?: variants.first()
        val iface = if (n in GROUND) 528 else 534
        animate(player, Animation(6383))
        openInterface(player, iface)
        setInterfaceText(player, c.text, iface, 2)
        setInterfaceText(player, n.toString(), iface, if (iface == 528) 16 else 84)
    }
}

class SpecimensListener : InteractionListener {
    override fun defineListeners() {
        on(Specimens.ROCKS, IntType.SCENERY, "take") { player, _ ->
            if (freeSlots(player) == 0) {
                sendMessage(player, "You don't have enough space in your inventory.")
                return@on true
            }
            animate(player, Animation(832))
            addItem(player, Items.UNCLEANED_FIND_11175)
            sendMessage(player, "You take a find from the pile.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.UNCLEANED_FIND_11175, *Specimens.TABLES) { player, used, _ ->
            Specimens.clean(player, used.asItem())
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Specimens.CRATE_ITEMS, Specimens.CRATE) { player, used, _ ->
            Specimens.crate(player, used.asItem())
            return@onUseWith true
        }
        val caseIds = Specimens.FINDS.flatMap { it.scenery.toList() }.distinct().toIntArray()
        onUseWith(IntType.SCENERY, Specimens.FINDS.map { it.item }.toIntArray(), *caseIds) { player, used, with ->
            Specimens.place(player, used.asItem(), with.id)
        }
        on(Specimens.ARCHAEOLOGISTS, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, Script(Specimens.archaeologist(player, node as NPC)), node)
            return@on true
        }
        val shown = intArrayOf(Items.CLEAN_NECKLACE_11195, Items.OLD_COIN_11179, Items.ANCIENT_COIN_11180, Items.ANCIENT_SYMBOL_11181,
            Items.OLD_SYMBOL_11182, Items.POTTERY_11178, Items.ARROWHEADS_11176, Items.JEWELLERY_11177, Items.OLD_CHIPPED_VASE_11183)
        onUseWith(IntType.NPC, shown, *Specimens.ARCHAEOLOGISTS) { player, used, with ->
            val npc = with as NPC
            openDialogue(player, Script(listOf(Say(PLAYER, "Take a look at this...")) + Specimens.showFind(player, npc, used.id)), npc)
            return@onUseWith true
        }
        on(Specimens.CASE_IDS.keys.toIntArray(), IntType.SCENERY, "study") { player, node ->
            Specimens.study(player, node.id, node.location.z)
            return@on true
        }
    }
}
