package content.quest.throneofmiscellania

import content.data.Quests
import content.clue.ClueLevel
import content.clue.ScrollBoxes
import content.diary.FremennikAchievementDiary
import core.game.diary.DiaryLevel
import core.game.node.entity.player.link.diary.DiaryType
import content.quest.throneofmiscellania.ThroneOfMiscellania.Companion as Q
import core.api.*
import core.game.container.access.InterfaceContainer
import core.game.container.impl.BankContainer
import core.game.dialogue.ChatAnim
import core.game.event.EventHook
import core.game.event.NPCKillEvent
import core.game.event.ResourceProducedEvent
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Managing Miscellania: the regent's subjects gather for the coffers' wage. Each kingdom day (the world's
 * [platform.scaling.TimeGates.day]: midnight UTC at a time_gates of 1, that many days a day above it) a tenth of the coffers
 * plus 5 coins, at most 50,000 (75,000 after Royal Trouble), is paid out and turns into resource points in proportion to
 * the approval rating; approval falls towards 25% each day. What the points buy is decided when the resources are
 * collected, by the workers' assignment at that moment, at 2009's rates (the OSRS wiki's calculator module, the same
 * inverse costs and secondary tables Jagex published in 2017). Nothing is paid or gathered while the regent stays away
 * from the islands for more than 30 days. The coffers are the sink for what the subjects bring (E1); no dial but
 * time_gates touches it (E8).
 *
 * The interface is the cache's own (391, its varbits 74/81-84/135/2131-2134 and client script 1395; 392 for what was
 * collected). Approval is 0..127 as Jagex keeps it, shown as a percentage.
 */
object MiscKingdom {
    const val IFACE = 391
    const val COLLECTED = 392
    private const val SCRIPT = 1395

    const val ATTR_APPROVAL = "/save:misc:approval"
    const val ATTR_COFFER = "/save:misc:coffer"
    const val ATTR_POINTS = "/save:misc:points"
    const val ATTR_DAY = "/save:misc:day"
    const val ATTR_VISIT = "/save:misc:visit"
    const val ATTR_KILLED = "/save:misc:killed"
    const val ATTR_HERBS_FLAX = "/save:misc:flax"     // 0 herbs, 1 flax
    const val ATTR_COOKED = "/save:misc:cooked"       // 0 raw, 1 cooked
    const val ATTR_HARDWOOD = "/save:misc:hardwood"   // 0 mahogany, 1 teak, 2 both
    const val ATTR_REMOTE = "misc:remote"             // opened by NPC Contact: the coffers can't be touched

    const val START_APPROVAL = 32
    const val MAX_APPROVAL = 127
    const val MAX_POINTS = 262_143
    private val ETCETERIA_LOGS = intArrayOf(Items.LOGS_1511, Items.TEAK_LOGS_6333, Items.MAHOGANY_LOGS_6332)

    enum class Work(val attr: String, val varbit: Int, val add: Int, val remove: Int, val extended: Boolean) {
        WOOD("/save:misc:w-wood", 81, 62, 63, false),
        HERBS("/save:misc:w-herbs", 82, 49, 50, false),
        FISHING("/save:misc:w-fishing", 83, 79, 80, false),
        MINING("/save:misc:w-mining", 84, 35, 37, false),
        HARDWOOD("/save:misc:w-hardwood", 2131, 125, 126, true),
        FARM("/save:misc:w-farm", 2132, 146, 147, true);
    }

    // ---- state ----

    /** Royal Trouble's improvements: the quest done. */
    fun extended(player: Player) = hasRequirement(player, Quests.ROYAL_TROUBLE, false)
    fun approval(player: Player) = getAttribute(player, ATTR_APPROVAL, START_APPROVAL)
    fun percent(player: Player) = (approval(player) * 100 / 127.0).roundToInt()
    fun setApproval(player: Player, value: Int) = setAttribute(player, ATTR_APPROVAL, value.coerceIn(0, MAX_APPROVAL))
    fun coffer(player: Player) = getAttribute(player, ATTR_COFFER, 0)
    fun points(player: Player) = getAttribute(player, ATTR_POINTS, 0)
    fun workers(player: Player, w: Work) = if (w.extended && !extended(player)) 0 else getAttribute(player, w.attr, 0)
    fun totalWorkers(player: Player) = if (extended(player)) 15 else 10
    fun idle(player: Player) = totalWorkers(player) - Work.values().sumOf { workers(player, it) }
    fun maxCoffer(player: Player) = if (extended(player)) 7_500_000 else 5_000_000
    fun active(player: Player) = Q.complete(player)

    fun begin(player: Player) { if (getAttribute<Int?>(player, ATTR_APPROVAL, null) == null) setAttribute(player, ATTR_APPROVAL, START_APPROVAL) }

    /** The regency begins: 10,000 coins in the coffers, the first kingdom day today. */
    fun crown(player: Player) {
        setAttribute(player, ATTR_COFFER, coffer(player) + 10_000)
        val today = platform.scaling.TimeGates.day()
        setAttribute(player, ATTR_DAY, today)
        setAttribute(player, ATTR_VISIT, today)
    }

    fun reset(player: Player) {
        for (a in listOf(ATTR_APPROVAL, ATTR_COFFER, ATTR_POINTS, ATTR_DAY, ATTR_VISIT, ATTR_KILLED, ATTR_HERBS_FLAX, ATTR_COOKED, ATTR_HARDWOOD))
            removeAttribute(player, a)
        for (w in Work.values()) removeAttribute(player, w.attr)
    }

    // ---- the days ----

    /** One day's wage from [coffer] and the points it buys at [approval]: Pair(wage, points). */
    fun day(coffer: Int, approval: Int, maxWage: Int): Pair<Int, Int> {
        val wage = minOf(5 + coffer / 10, maxWage, coffer)
        val effectiveness = wage * 100 / 8333
        return Pair(wage, effectiveness * approval / 100)
    }

    /** Approval after a day: it drifts down towards 32 (25%), more slowly after Royal Trouble. */
    fun decay(approval: Int, extended: Boolean): Int {
        if (approval <= START_APPROVAL) return approval
        val sub = if (extended) 131 else 160
        return maxOf(START_APPROVAL, approval - ceil((sub - approval) / 15.0).toInt())
    }

    /** Runs the kingdom days since the last time it was looked at, up to 30 days past the regent's last visit. */
    fun catchUp(player: Player, today: Long = platform.scaling.TimeGates.day()) {
        if (!active(player)) return
        // a regent with no day kept (crowned before the days were): the count starts now
        val last = getAttribute<Long?>(player, ATTR_DAY, null) ?: return setAttribute(player, ATTR_DAY, today)
        if (today <= last) { if (today < last) setAttribute(player, ATTR_DAY, today); return }
        val visit = getAttribute(player, ATTR_VISIT, today)
        val end = minOf(today, visit + 30)
        var coffer = coffer(player)
        var approval = approval(player)
        var points = points(player)
        val ext = extended(player)
        var d = last + 1
        var n = 0
        while (d <= end && n < 400) {
            val (wage, gained) = day(coffer, approval, if (ext) 75_000 else 50_000)
            coffer -= wage
            points = minOf(MAX_POINTS, points + gained)
            approval = decay(approval, ext)
            d++; n++
        }
        setAttribute(player, ATTR_COFFER, coffer)
        setAttribute(player, ATTR_APPROVAL, approval)
        setAttribute(player, ATTR_POINTS, points)
        setAttribute(player, ATTR_DAY, today)
    }

    /** The regent is on the islands: days owed are run first, then the 30-day clock starts again. */
    fun visited(player: Player) {
        if (!active(player)) return
        catchUp(player)
        setAttribute(player, ATTR_VISIT, platform.scaling.TimeGates.day())
    }

    // ---- what the points buy ----

    private class W(val id: Int, val weight: Int, val max: Int = Int.MAX_VALUE)

    private val NESTS = listOf(W(5073, 65), W(5074, 32), W(5070, 1), W(5071, 1), W(5072, 1))
    private val MINING_GEMS = listOf(W(Items.UNCUT_SAPPHIRE_1623, 32), W(Items.UNCUT_EMERALD_1621, 16), W(Items.UNCUT_RUBY_1619, 8), W(Items.UNCUT_DIAMOND_1617, 2))
    /** 2009's 530 cache has no Fremennik gloves: their weight stays with the boots. */
    private val FISHING_LOOT = listOf(W(Items.UNCUT_SAPPHIRE_1623, 32), W(Items.UNCUT_EMERALD_1621, 16), W(Items.UNCUT_RUBY_1619, 8),
        W(Items.UNCUT_DIAMOND_1617, 2), W(Items.CASKET_405, 32), W(Items.FREMENNIK_BOOTS_3791, 8),
        W(Items.LOOP_HALF_OF_A_KEY_987, 1), W(Items.TOOTH_HALF_OF_A_KEY_985, 1), W(-1, 4))
    private val HERBS = listOf(W(Items.GRIMY_TARROMIN_203, 10), W(Items.GRIMY_HARRALANDER_205, 9), W(Items.GRIMY_IRIT_209, 6),
        W(Items.GRIMY_AVANTOE_211, 6), W(Items.GRIMY_RANARR_207, 3), W(Items.GRIMY_KWUARM_213, 3), W(Items.GRIMY_CADANTINE_215, 3),
        W(Items.GRIMY_DWARF_WEED_217, 3), W(Items.GRIMY_LANTADYME_2485, 3))
    private fun herbSeeds(ranarrMax: Int) = listOf(W(Items.GUAM_SEED_5291, 320), W(Items.MARRENTILL_SEED_5292, 218), W(Items.TARROMIN_SEED_5293, 149),
        W(Items.HARRALANDER_SEED_5294, 101), W(Items.RANARR_SEED_5295, 69, ranarrMax), W(Items.TOADFLAX_SEED_5296, 47), W(Items.IRIT_SEED_5297, 32),
        W(Items.AVANTOE_SEED_5298, 22), W(Items.KWUARM_SEED_5299, 15), W(Items.SNAPDRAGON_SEED_5300, 10), W(Items.CADANTINE_SEED_5301, 7),
        W(Items.LANTADYME_SEED_5302, 5), W(Items.DWARF_WEED_SEED_5303, 3), W(Items.TORSTOL_SEED_5304, 2))
    /** Seeds this cache has (the later snape grass, potato cactus and seaweed spores are not 2009's). */
    private val FARM_SEEDS = listOf(W(Items.POTATO_SEED_5318, 1567735), W(Items.ONION_SEED_5319, 1180708), W(Items.CABBAGE_SEED_5324, 619972),
        W(Items.TOMATO_SEED_5322, 561932), W(Items.BARLEY_SEED_5305, 497148), W(Items.HAMMERSTONE_SEED_5307, 494318), W(Items.MARIGOLD_SEED_5096, 409668),
        W(Items.ASGARNIAN_SEED_5308, 369067), W(Items.JUTE_SEED_5306, 368455), W(Items.REDBERRY_SEED_5101, 343409), W(Items.NASTURTIUM_SEED_5098, 270351),
        W(Items.YANILLIAN_SEED_5309, 245383), W(Items.CADAVABERRY_SEED_5102, 242164), W(Items.SWEETCORN_SEED_5320, 197249), W(Items.ROSEMARY_SEED_5097, 173977),
        W(Items.DWELLBERRY_SEED_5103, 172110), W(Items.GUAM_SEED_5291, 135320), W(Items.WOAD_SEED_5099, 129804), W(Items.KRANDORIAN_SEED_5310, 122649),
        W(Items.LIMPWURT_SEED_5100, 103567), W(Items.STRAWBERRY_SEED_5323, 97042), W(Items.MARRENTILL_SEED_5292, 93062), W(Items.JANGERBERRY_SEED_5104, 69567),
        W(Items.WILDBLOOD_SEED_5311, 62976), W(Items.TARROMIN_SEED_5293, 62551), W(Items.WATERMELON_SEED_5321, 47071), W(Items.HARRALANDER_SEED_5294, 43198),
        W(Items.WHITEBERRY_SEED_5105, 24586), W(Items.TOADFLAX_SEED_5296, 19990), W(Items.MUSHROOM_SPORE_5282, 19266), W(Items.IRIT_SEED_5297, 14019),
        W(Items.BELLADONNA_SEED_5281, 11594), W(Items.AVANTOE_SEED_5298, 9229), W(Items.POISON_IVY_SEED_5106, 9199), W(Items.CACTUS_SEED_5280, 7850),
        W(Items.KWUARM_SEED_5299, 6599), W(Items.RANARR_SEED_5295, 5305, 2), W(Items.SNAPDRAGON_SEED_5300, 3901), W(Items.CADANTINE_SEED_5301, 2817),
        W(Items.LANTADYME_SEED_5302, 2097), W(Items.DWARF_WEED_SEED_5303, 1208), W(Items.TORSTOL_SEED_5304, 810))
    private val TREE_SEEDS = listOf(W(Items.ACORN_5312, 214, 4), W(Items.APPLE_TREE_SEED_5283, 170, 4), W(Items.WILLOW_SEED_5313, 135, 4),
        W(Items.BANANA_TREE_SEED_5284, 108, 4), W(Items.ORANGE_TREE_SEED_5285, 85, 4), W(Items.CURRY_TREE_SEED_5286, 68, 4), W(Items.MAPLE_SEED_5314, 54, 4),
        W(Items.PINEAPPLE_SEED_5287, 42, 4), W(Items.PAPAYA_TREE_SEED_5288, 34, 4), W(Items.YEW_SEED_5315, 27, 4), W(Items.PALM_TREE_SEED_5289, 22, 4),
        W(Items.CALQUAT_TREE_SEED_5290, 17, 4), W(Items.SPIRIT_SEED_5317, 11, 4), W(Items.MAGIC_SEED_5316, 5, 4))

    private fun roll(out: MutableMap<Int, Int>, table: List<W>, count: Int) {
        repeat(count) {
            val open = table.filter { (out[it.id] ?: 0) < it.max }
            if (open.isEmpty()) return
            var r = RandomFunction.random(open.sumOf { it.weight })
            for (w in open) { r -= w.weight; if (r < 0) { add(out, w.id, 1); break } }
        }
    }
    private fun add(out: MutableMap<Int, Int>, id: Int, n: Int) { if (n > 0) out[id] = (out[id] ?: 0) + n }

    /** How many of a category's main resource [points] buy with [workers] at the category's inverse cost. */
    fun base(workers: Int, inverseCost: Int, points: Int) = (workers.toLong() * inverseCost * points / 2048).toInt()

    /** The resources [points] buy under this player's current assignment. Clue scrolls are id -1 until rolled. */
    fun resources(player: Player, points: Int = points(player)): Map<Int, Int> {
        val out = linkedMapOf<Int, Int>()
        val maple = base(workers(player, Work.WOOD), 160, points)
        add(out, Items.MAPLE_LOGS_1517, maple)
        roll(out, NESTS, minOf(999, maple / 100))
        val coal = base(workers(player, Work.MINING), 98, points)
        add(out, Items.COAL_453, coal)
        roll(out, MINING_GEMS, (coal / 200.0 + 0.5).toInt())
        val fish = base(workers(player, Work.FISHING), 158, points)
        val cooked = getAttribute(player, ATTR_COOKED, 0) == 1
        add(out, if (cooked) Items.TUNA_361 else Items.RAW_TUNA_359, fish / 2)
        add(out, if (cooked) Items.SWORDFISH_373 else Items.RAW_SWORDFISH_371, (fish * 0.15).toInt())
        roll(out, FISHING_LOOT, fish / 200)
        if (getAttribute(player, ATTR_HERBS_FLAX, 0) == 1) {
            val flax = base(workers(player, Work.HERBS), 224, points)
            add(out, Items.FLAX_1779, flax)
            roll(out, herbSeeds(Int.MAX_VALUE), flax / 600)
        } else {
            val herbs = base(workers(player, Work.HERBS), 11, points)
            roll(out, HERBS, herbs)
            roll(out, herbSeeds(2), herbs / 100)
        }
        when (getAttribute(player, ATTR_HARDWOOD, 0)) {
            0 -> base(workers(player, Work.HARDWOOD), 40, points).let { add(out, Items.MAHOGANY_LOGS_6332, it); roll(out, NESTS, it / 350) }
            1 -> base(workers(player, Work.HARDWOOD), 54, points).let { add(out, Items.TEAK_LOGS_6333, it); roll(out, NESTS, it / 350) }
            else -> base(workers(player, Work.HARDWOOD), 47, points).let {
                add(out, Items.MAHOGANY_LOGS_6332, it / 2); add(out, Items.TEAK_LOGS_6333, it / 2); roll(out, NESTS, it / 350)
            }
        }
        val seeds = base(workers(player, Work.FARM), 86, points)
        roll(out, FARM_SEEDS, seeds)
        roll(out, TREE_SEEDS, seeds / 200)
        out.remove(-1)?.let { clues -> add(out, ScrollBoxes.box(ClueLevel.EASY).id, minOf(clues, ScrollBoxes.room(player, ClueLevel.EASY))) }
        return out
    }

    /** Free bank slots the collection still needs, or 0 when it fits. */
    fun spaceNeeded(player: Player, items: Map<Int, Int>): Int {
        val fresh = items.keys.count { !player.bank.contains(it, 1) }
        return maxOf(0, fresh - player.bank.freeSlots())
    }

    /** Puts what the subjects gathered in the bank and clears the points. */
    fun deliver(player: Player, items: Map<Int, Int>) {
        for ((id, n) in items) player.bank.add(Item(id, n))
        setAttribute(player, ATTR_POINTS, 0)
        // the Fremennik hard diary's "Get mahogany from your Etceterian subjects": hardwood is Etceteria's, after Royal Trouble
        if ((items[Items.MAHOGANY_LOGS_6332] ?: 0) > 0 && extended(player))
            finishTask(player, DiaryType.FREMENNIK, DiaryLevel.HARD, FremennikAchievementDiary.Companion.HardTasks.GET_MAHOGANY_FROM_ETCETERIA)
    }

    // ---- the interface ----

    fun open(player: Player, remote: Boolean = false) {
        if (remote) setAttribute(player, ATTR_REMOTE, true) else removeAttribute(player, ATTR_REMOTE)
        openInterface(player, IFACE)
    }

    fun refresh(player: Player) {
        setVarbit(player, 74, coffer(player))
        for (w in Work.values()) setVarbit(player, w.varbit, workers(player, w))
        setVarp(player, 261, idle(player))
        setVarbit(player, 2134, getAttribute(player, ATTR_HERBS_FLAX, 0))
        setVarbit(player, 135, getAttribute(player, ATTR_COOKED, 0))
        setVarbit(player, 2133, getAttribute(player, ATTR_HARDWOOD, 0))
        if (extended(player) && getVarbit(player, 2140) < 30) setVarbit(player, 2140, 30)
        player.packetDispatch.sendRunScript(SCRIPT, "")
    }

    fun change(player: Player, w: Work, by: Int) {
        if (w.extended && !extended(player)) return
        val now = workers(player, w)
        if (by > 0 && (now >= 10 || idle(player) <= 0)) return
        if (by < 0 && now <= 0) return
        setAttribute(player, w.attr, now + by)
    }

    fun deposit(player: Player) {
        val carried = amountInInventory(player, Items.COINS_995)
        if (carried <= 0) { sendDialogue(player, "You aren't carrying any coins."); return }
        sendInputDialogue(player, InputType.AMOUNT, "You are carrying $carried coins. Enter an amount to deposit in the coffers.") { value ->
            val asked = (value as? Int) ?: value.toString().toIntOrNull() ?: 0
            val room = maxCoffer(player) - coffer(player)
            val n = minOf(asked, amountInInventory(player, Items.COINS_995), room)
            if (n > 0 && removeItem(player, Item(Items.COINS_995, n))) {
                setAttribute(player, ATTR_COFFER, coffer(player) + n)
                platform.live.EconomyWatch.passed(player, Items.COINS_995, -n.toLong())
                sendDialogue(player, "Added $n coins to the coffers.")
            }
            open(player)
        }
    }

    fun withdraw(player: Player) {
        val held = coffer(player)
        if (held <= 0) { sendDialogue(player, "There are no coins to withdraw."); return }
        if (BankContainer.asksPin(player)) return
        sendInputDialogue(player, InputType.AMOUNT, "The coffers contain $held coins. Enter an amount to withdraw from the coffers.") { value ->
            val asked = (value as? Int) ?: value.toString().toIntOrNull() ?: 0
            val space = if (inInventory(player, Items.COINS_995) || player.inventory.freeSlots() > 0) Int.MAX_VALUE - amountInInventory(player, Items.COINS_995) else 0
            val n = minOf(asked, coffer(player), space)
            if (n > 0) {
                setAttribute(player, ATTR_COFFER, coffer(player) - n)
                addItem(player, Items.COINS_995, n)
                platform.live.EconomyWatch.passed(player, Items.COINS_995, n.toLong())
                sendDialogue(player, "Withdrew $n coins.")
            }
            open(player)
        }
    }

    // ---- approval from the islanders ----

    private fun subject(player: Player, npcId: Int): NPC? = findLocalNPC(player, npcId)

    /** The islander thanks the player and the approval rises; true when it did. */
    fun thank(player: Player, npcId: Int, by: Int = 1): Boolean {
        if (approval(player) >= MAX_APPROVAL) return false
        setApproval(player, approval(player) + by)
        subject(player, npcId)?.sendChat("Thanks!")
        sendMessage(player, "Your approval rating is now ${percent(player)}%.")
        if (approval(player) >= MAX_APPROVAL) sendMessage(player, "Your subjects can't approve of you any more than they do.")
        return true
    }

    fun full(player: Player) = approval(player) >= MAX_APPROVAL

    fun dontTrouble(player: Player, npcId: Int) =
        sendNPCDialogue(player, npcId, "Don't trouble yourself further, Your Highness, you've already done so much!", ChatAnim.HAPPY)

    fun storeroomsFull(player: Player) = active(player) && points(player) >= MAX_POINTS

    /** Helping at the islanders' work counts once the quest is begun; a newer account hands the catch over (2009). */
    fun helping(player: Player) = Q.stage(player) >= Q.STARTED && Q.MISCELLANIA.insideBorder(player)

    /** The islands' trees: Miscellania's once the quest is begun, Etceteria's after Royal Trouble. */
    fun mayChop(player: Player) = helping(player) || (Q.ETCETERIA.insideBorder(player) && isQuestComplete(player, Quests.ROYAL_TROUBLE))

    object Gathered : EventHook<ResourceProducedEvent> {
        override fun process(entity: Entity, event: ResourceProducedEvent) {
            val player = entity as? Player ?: return
            val src = event.source
            if (src is Scenery && (src.id == 4705 || src.id == 4706) && Q.MISCELLANIA.insideBorder(src)) {
                setApproval(player, approval(player) - 4)
                return
            }
            // Etceteria's trees give experience, never logs; Kjallak takes the hardwood, and it can be cut at full approval
            if (src is Scenery && event.itemId in ETCETERIA_LOGS && Q.ETCETERIA.insideBorder(player)) {
                event.claimed = true
                if (event.itemId != Items.LOGS_1511) thank(player, NPCs.CARPENTER_KJALLAK_3916)
                return
            }
            if (!helping(player)) return
            val (npc, chance) = when (event.itemId) {
                Items.COAL_453 -> NPCs.MINER_MAGNUS_1396 to 1.0
                Items.MAPLE_LOGS_1517 -> NPCs.LUMBERJACK_LEIF_1395 to 0.5
                Items.RAW_TUNA_359, Items.RAW_LOBSTER_377, Items.RAW_SWORDFISH_371 -> NPCs.FISHERMAN_FRODI_1397 to 0.5
                else -> return
            }
            event.claimed = true
            if (full(player)) {
                clearScripts(player)
                player.pulseManager.clear()
                dontTrouble(player, npc)
                return
            }
            if (RandomFunction.random(1000) < (chance * 1000).toInt()) thank(player, npc)
        }
    }

    object Killed : EventHook<NPCKillEvent> {
        override fun process(entity: Entity, event: NPCKillEvent) {
            val player = entity as? Player ?: return
            val npc = event.npc
            if (!Q.MISCELLANIA.insideBorder(npc) || npc.name == "Skraeling") return
            setApproval(player, approval(player) - 6)
            setAttribute(player, ATTR_KILLED, true)
        }
    }
}

/** Interface 391 (the kingdom) and 392 (what was collected). */
class MiscKingdomInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        onOpen(MiscKingdom.IFACE) { player, _ ->
            setVarp(player, 262, 0)
            MiscKingdom.refresh(player)
            return@onOpen true
        }
        on(MiscKingdom.IFACE) { player, _, _, button, _, _ ->
            val remote = getAttribute(player, MiscKingdom.ATTR_REMOTE, false)
            MiscKingdom.Work.values().firstOrNull { it.add == button }?.let { MiscKingdom.change(player, it, 1) }
            MiscKingdom.Work.values().firstOrNull { it.remove == button }?.let { MiscKingdom.change(player, it, -1) }
            when (button) {
                158, 159 -> setAttribute(player, MiscKingdom.ATTR_HERBS_FLAX, 0)
                160, 161 -> setAttribute(player, MiscKingdom.ATTR_HERBS_FLAX, 1)
                122, 123 -> setAttribute(player, MiscKingdom.ATTR_COOKED, 1 - getAttribute(player, MiscKingdom.ATTR_COOKED, 0))
                137, 140 -> if (MiscKingdom.extended(player)) setAttribute(player, MiscKingdom.ATTR_HARDWOOD, 0)
                138, 141 -> if (MiscKingdom.extended(player)) setAttribute(player, MiscKingdom.ATTR_HARDWOOD, 1)
                139, 142 -> if (MiscKingdom.extended(player)) setAttribute(player, MiscKingdom.ATTR_HARDWOOD, 2)
                17 -> setVarp(player, 262, if (getVarp(player, 262) == 1) 0 else 1)
                110 -> if (remote) sendMessage(player, "You can only reach the coffers in person.") else { closeInterface(player); MiscKingdom.deposit(player) }
                111 -> if (remote) sendMessage(player, "You can only reach the coffers in person.") else { closeInterface(player); MiscKingdom.withdraw(player) }
            }
            MiscKingdom.refresh(player)
            return@on true
        }
        onClose(MiscKingdom.IFACE) { player, _ -> removeAttribute(player, MiscKingdom.ATTR_REMOTE); return@onClose true }

        onOpen(MiscKingdom.COLLECTED) { player, _ ->
            val items = getAttribute<List<Item>>(player, "misc:collected", emptyList())
            InterfaceContainer.generateItems(player, items.toTypedArray(), arrayOf("Examine"), MiscKingdom.COLLECTED, 1, 10, 8)
            return@onOpen true
        }
        onClose(MiscKingdom.COLLECTED) { player, _ ->
            removeAttribute(player, "misc:collected")
            val remote = getAttribute(player, MiscKingdom.ATTR_REMOTE + ":next", false)
            removeAttribute(player, MiscKingdom.ATTR_REMOTE + ":next")
            queueScript(player, 1) {
                openDialogue(player, GhrimAfterCollection(remote), NPC(NPCs.ADVISOR_GHRIM_1375))
                return@queueScript stopExecuting(player)
            }
            return@onClose true
        }
    }
}
