package content.item

import content.data.Quests
import content.data.skill.SkillingTool
import content.skill.farming.CompostType
import content.skill.farming.FarmingPatch
import content.skill.farming.Patch
import content.skill.farming.PatchRaker
import content.skill.farming.PatchType
import content.skill.farming.Plantable
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationRewards
import core.api.addItemOrBank
import core.api.hasRequirement
import core.api.playAudio
import core.api.rewardXP
import core.api.sendMessage
import core.api.setInterfaceText
import core.api.setVarp
import core.game.component.Component
import core.game.global.action.DigSpadeHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListener
import core.game.interaction.NodeUsageEvent
import core.game.interaction.PluginInteractionManager
import core.game.interaction.UseWithHandler
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.zone.ZoneRestriction
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.SlayerRewards
import org.rs09.consts.Items
import org.rs09.consts.Sounds

private fun Int.fmt() = "%,d".format(this)

/**
 * The toolbelt and Slayer belt (Slayer rewards, content.skill.slayer.Gear): tools kept on the account rather than in the
 * inventory. A tool on the belt counts as carried: Player's inventory asks [holds] when a check for an item finds none
 * (Container.virtual), so every skill's "do you have a hammer" finds it and the best pickaxe or axe a level allows is
 * picked as if carried. A removal needs a real one in the inventory, so a recipe that turns a tool into something (blamish
 * oil on a rod, coke on a spade) takes a carried tool, never the belt's; only thread used up takes nothing
 * ([takesNothing], Container.virtualTake). Nothing on the belt is lost on death.
 *
 * Toolbelt tiers: 1 [GENERAL] tools (gathering, crafting, fishing, hunter) and Stealing Creation's [REWARD_TOOLS]; 2 also [FARMING] tools (farm without
 * carrying them); 3 endless water and supercompost ([tend]: a patch planted is composted and watered; the player's own supercompost where each reward has one home, [ownCompost]). Slayer belt tiers: 1 [SLAYER] tools and the bonecrusher; 2 also the
 * [STOCK] consumables, [STOCK_MAX] of each, which the finishing-blow unlocks take from it (Capability.finish).
 */
object Toolbelt {
    val PICKAXES = listOf(SkillingTool.BRONZE_PICKAXE, SkillingTool.IRON_PICKAXE, SkillingTool.STEEL_PICKAXE, SkillingTool.MITHRIL_PICKAXE,
        SkillingTool.ADAMANT_PICKAXE, SkillingTool.RUNE_PICKAXE, SkillingTool.DRAGON_PICKAXE).map { it.id }
    val AXES = listOf(SkillingTool.BRONZE_AXE, SkillingTool.IRON_AXE, SkillingTool.STEEL_AXE, SkillingTool.BLACK_AXE, SkillingTool.MITHRIL_AXE,
        SkillingTool.ADAMANT_AXE, SkillingTool.RUNE_AXE, SkillingTool.DRAGON_AXE).map { it.id }
    val SINGLE_TOOLS = listOf(Items.HAMMER_2347, Items.CHISEL_1755, Items.KNIFE_946, Items.NEEDLE_1733, Items.THREAD_1734, Items.TINDERBOX_590, Items.SAW_8794,
        Items.SHEARS_1735, Items.PESTLE_AND_MORTAR_233, Items.NOOSE_WAND_10150, Items.BUTTERFLY_NET_10010, Items.TEASING_STICK_10029)
    /** The glassblowing pipe and the furnace's moulds (jewellery, silver, cannonballs). */
    val CRAFTING_TOOLS = listOf(Items.GLASSBLOWING_PIPE_1785, Items.RING_MOULD_1592, Items.NECKLACE_MOULD_1597, Items.AMULET_MOULD_1595,
        Items.BRACELET_MOULD_11065, Items.TIARA_MOULD_5523, Items.HOLY_MOULD_1599, Items.UNHOLY_MOULD_1594, Items.SICKLE_MOULD_2976,
        Items.BOLT_MOULD_9434, Items.AMMO_MOULD_4)
    /** The fishing tools; bait and feathers are used up, so they stay in the inventory. */
    val FISHING_TOOLS = listOf(Items.SMALL_FISHING_NET_303, Items.BIG_FISHING_NET_305, Items.FISHING_ROD_307, Items.FLY_FISHING_ROD_309,
        Items.BARBARIAN_ROD_11323, Items.HARPOON_311, Items.LOBSTER_POT_301, Items.KARAMBWAN_VESSEL_3157, Items.CRAYFISH_CAGE_13431)
    val GENERAL: Set<Int> = (PICKAXES + AXES + SINGLE_TOOLS + CRAFTING_TOOLS + FISHING_TOOLS).toSet()
    val WATERING_CANS = listOf(Items.WATERING_CAN1_5333, Items.WATERING_CAN2_5334, Items.WATERING_CAN3_5335, Items.WATERING_CAN4_5336,
        Items.WATERING_CAN5_5337, Items.WATERING_CAN6_5338, Items.WATERING_CAN7_5339, Items.WATERING_CAN8_5340)
    val FARMING: Set<Int> = setOf(Items.RAKE_5341, Items.SPADE_952, Items.SEED_DIBBER_5343, Items.SECATEURS_5329, Items.MAGIC_SECATEURS_7409,
        Items.GARDENING_TROWEL_5325) + WATERING_CANS
    val SPRAYS = (Items.FUNGICIDE_SPRAY_10_7421..Items.FUNGICIDE_SPRAY_1_7430).toList()
    /** The bonecrusher (Gear.BONECRUSHER) with whatever tiers it has: on the belt it crushes as if carried (Collectors.collect). */
    val SLAYER: Set<Int> = setOf(Items.ROCK_HAMMER_4162, content.system.CollectorItems.BONECRUSHER) + SPRAYS
    val STOCK: Set<Int> = setOf(Items.BAG_OF_SALT_4161, Items.ICE_COOLER_6696, Items.FUNGICIDE_7432)
    const val STOCK_MAX = 1_000

    /** The supercompost the Master gardener's toolbelt stores where it isn't endless ([ownCompost]), loose or noted. */
    val COMPOST = intArrayOf(Items.SUPERCOMPOST_6034, Items.SUPERCOMPOST_6035)
    const val COMPOST_MAX = 1_000
    /** How many patches a bucket on the belt treats, as OSRS's bottomless compost bucket's two. */
    const val PATCHES_A_BUCKET = 2

    /** Whether the player supplies the top tier's supercompost (world.one_home_rewards, RewardHomes). */
    val ownCompost: Boolean get() = content.skill.slayer.RewardHomes.on

    /** The buckets on [player]'s belt; one that has treated a patch still counts. */
    fun buckets(player: Player): Int = (SlayerRewards.of(player).compost + PATCHES_A_BUCKET - 1) / PATCHES_A_BUCKET

    private fun depositCompost(player: Player, id: Int): String? {
        if (tier(player) < 3) return "The Master gardener's toolbelt holds that."
        val n = minOf(player.inventory.getAmount(id), COMPOST_MAX - buckets(player))
        if (n <= 0) return "Your toolbelt can't hold any more supercompost."
        if (!player.inventory.remove(Item(id, n))) return ""
        SlayerRewards.of(player).compost += n * PATCHES_A_BUCKET
        return null
    }

    /** Full buckets off the belt, as many as there's room for; a half-used one stays. */
    private fun withdrawCompost(player: Player): String? {
        val r = SlayerRewards.of(player)
        val full = r.compost / PATCHES_A_BUCKET
        if (full <= 0) return if (r.compost > 0) "The last bucket is half used; it treats one more patch." else "Your toolbelt has no supercompost."
        val n = minOf(full, player.inventory.freeSlots())
        if (n <= 0) return "You don't have enough inventory space."
        if (!player.inventory.add(Item(Items.SUPERCOMPOST_6034, n))) return ""
        r.compost -= n * PATCHES_A_BUCKET
        return null
    }

    /**
     * Stealing Creation's reward tools, sacred clay and volatile clay, each form beside the belt's own tool of its kind
     * (pickaxe, hatchet, harpoon, butterfly net, knife, hammer, needle): one of each form, which never swaps the plain tool
     * out. While one is on the belt it is the tool used ([rewardTool]: SkillingTool, StealingCreationRewards.bonus), and
     * when its charge runs out it leaves the belt as its base ([spent]).
     */
    val REWARD_TOOLS: Set<Int> = (StealingCreation.SACRED_TOOL_FORMS + StealingCreation.VOLATILE_TOOL_FORMS).toSet()

    /** The reward tool of [form] (StealingCreationRewards.PICKAXE...) on [player]'s belt, or -1 (also where the belt sits out). */
    @JvmStatic fun rewardTool(player: Player, form: Int): Int =
        intArrayOf(StealingCreation.SACRED_TOOL_FORMS[form], StealingCreation.VOLATILE_TOOL_FORMS[form]).firstOrNull { it in SlayerRewards.of(player).tools && holds(player, it) } ?: -1

    /** The reward [tool] ran out of charge: off the belt, and its [base] to the inventory (or the bank). */
    fun spent(player: Player, tool: Int, base: Int) {
        SlayerRewards.of(player).tools.remove(tool)
        addItemOrBank(player, base)
        refresh(player)
    }

    /** A tool that comes in grades, worst first: its belt slot holds one, and a better one swaps it out. */
    class Graded(val name: String, val ids: List<Int>)
    val GRADED = listOf(Graded("pickaxe", PICKAXES), Graded("hatchet", AXES),
        Graded("pair of secateurs", listOf(Items.SECATEURS_5329, Items.MAGIC_SECATEURS_7409)),
        Graded("watering can", WATERING_CANS), Graded("fungicide spray", SPRAYS.reversed()))
    fun graded(id: Int) = GRADED.firstOrNull { id in it.ids }

    /**
     * What the client knows of the belt: bit n set while [OP_TOOLS]' tool n is on it, which lists its materials' options
     * (ToolbeltListeners.OPS: leather's Craft, logs' Fletch, uncut gems' Cut, unicorn horn's Grind, molten glass's Blow...).
     */
    const val VARP = 3426
    val OP_TOOLS = listOf(Items.NEEDLE_1733, Items.KNIFE_946, Items.CHISEL_1755, Items.PESTLE_AND_MORTAR_233, Items.GLASSBLOWING_PIPE_1785,
        Items.HAMMER_2347, Items.TINDERBOX_590)

    fun tier(player: Player) = GearTiers.tier(player, Gear.TOOLBELT)
    fun slayerTier(player: Player) = GearTiers.tier(player, Gear.SLAYER_BELT)

    /** Whether [id] may go on [player]'s belts at their tiers. */
    fun accepts(player: Player, id: Int) = when (id) {
        in GENERAL, in REWARD_TOOLS -> tier(player) >= 1
        in FARMING -> tier(player) >= 2
        in SLAYER -> slayerTier(player) >= 1
        else -> false
    }

    /** Whether the belts hold [id] (Container.virtual: an inventory check that found none asks this). */
    @JvmStatic fun holds(player: Player, id: Int): Boolean {
        // an area flagged TOOLBELT (Castle Wars) takes only tools carried in; the belt sits it out
        if (player.zoneMonitor.isRestricted(ZoneRestriction.TOOLBELT)) return false
        val r = SlayerRewards.of(player)
        if (id in r.tools && accepts(player, id)) return true
        // a watering can on the belt is any watering can; the master gardener's never runs dry
        if (id in WATERING_CANS && (tier(player) >= 3 && platform.scaling.Power.on || tier(player) >= 2 && r.tools.any { it in WATERING_CANS })) return true
        return false
    }

    /** Whether a removal of [id] from the inventory may take nothing and succeed: the belt's thread, used up endlessly. */
    @JvmStatic fun takesNothing(player: Player, id: Int) = id == Items.THREAD_1734 && holds(player, id)

    /**
     * Whether [id] may be used on things from the belt (its panel's Use; PacketProcessor takes the use-with from the belt):
     * a tool held, not a watering can, as watering swaps the can used for the next one down, which would add a can each time.
     */
    @JvmStatic fun usable(player: Player, id: Int) = holds(player, id) && id !in WATERING_CANS

    /** The Slayer belt: a [SLAYER] tool held, or a [STOCK] consumable it has one of. */
    @JvmStatic fun beltHas(player: Player, id: Int): Boolean = when (id) {
        in STOCK -> slayerTier(player) >= 2 && SlayerRewards.of(player).belt.amount(id) > 0
        Items.FUNGICIDE_SPRAY_10_7421 -> slayerTier(player) >= 1 && SlayerRewards.of(player).tools.any { it in SPRAYS }
        else -> holds(player, id)
    }

    /** Takes one of a [STOCK] consumable off the Slayer belt (tools stay); true if there was one. */
    @JvmStatic fun beltTake(player: Player, id: Int): Boolean =
        if (id in STOCK) SlayerRewards.of(player).belt.take(id, 1) == 1 else beltHas(player, id)

    /** Puts [item] from the inventory on a belt; returns the message, or null when it went on. */
    fun deposit(player: Player, item: Item): String? {
        val r = SlayerRewards.of(player)
        if (ownCompost && item.id in COMPOST) return depositCompost(player, item.id)
        if (item.id in STOCK) {
            if (slayerTier(player) < 2) return "The stocked Slayer belt holds those."
            val n = minOf(player.inventory.getAmount(item.id), r.belt.room(item.id))
            if (n <= 0) return "Your Slayer belt can't hold any more of those."
            if (!player.inventory.remove(Item(item.id, n))) return ""
            r.belt.add(item.id, n)
            return null
        }
        if (!accepts(player, item.id)) return if (item.id in GENERAL || item.id in REWARD_TOOLS || item.id in FARMING || item.id in SLAYER) "Your belt can't hold that yet." else "That isn't a tool."
        if (item.id in REWARD_TOOLS) return depositReward(player, item)
        val g = graded(item.id)
        if (g == null) {
            if (item.id in r.tools) return "Your belt already holds ${item.name.lowercase()}."
            if (!player.inventory.remove(Item(item.id, 1))) return ""
            r.tools.add(item.id)
            return null
        }
        val held = r.tools.filter { it in g.ids }.maxByOrNull { g.ids.indexOf(it) }
        if (held != null && g.ids.indexOf(held) > g.ids.indexOf(item.id)) return "Your toolbelt already holds a better ${g.name}."
        if (held == item.id) return "Your toolbelt already holds the same ${g.name}."
        if (!player.inventory.remove(Item(item.id, 1))) return ""
        r.tools.removeAll(g.ids.toSet())
        r.tools.add(item.id)
        if (held != null) addItemOrBank(player, held)
        return null
    }

    /**
     * A reward tool goes on beside its form's plain tool, swapping out only a reward tool of the same form (to the
     * inventory, or the bank); a spent one stays off.
     */
    private fun depositReward(player: Player, item: Item): String? {
        val r = SlayerRewards.of(player)
        if (StealingCreationRewards.charge(player, StealingCreationRewards.baseOf(item.id)) <= 0)
            return "Your ${item.name.lowercase()} has no charge left. The Rewards mystic can recharge it."
        val form = StealingCreationRewards.formOf(item.id)
        val held = listOf(StealingCreation.SACRED_TOOL_FORMS[form], StealingCreation.VOLATILE_TOOL_FORMS[form]).firstOrNull { it in r.tools }
        if (held == item.id) return "Your toolbelt already holds a ${item.name.lowercase()}."
        if (!player.inventory.remove(Item(item.id, 1))) return ""
        if (held != null) r.tools.remove(held)
        r.tools.add(item.id)
        if (held != null) addItemOrBank(player, held)
        return null
    }

    /**
     * Every tool and consumable in the inventory the belts take (of a graded tool, only the best; of a reward tool's form,
     * the first); how many went on.
     */
    fun depositAll(player: Player): Int {
        val ids = player.inventory.toArray().filterNotNull().map { it.id }.distinct()
        val best = ids.filter { id -> graded(id).let { g -> g == null || ids.none { it in g.ids && g.ids.indexOf(it) > g.ids.indexOf(id) } } }
            .filter { id -> id !in REWARD_TOOLS || ids.first { StealingCreationRewards.formOf(it) == StealingCreationRewards.formOf(id) } == id }
        return best.count { id ->
            (ownCompost && id in COMPOST && tier(player) >= 3 || accepts(player, id) && id !in SlayerRewards.of(player).tools || id in STOCK && slayerTier(player) >= 2) && deposit(player, Item(id)) == null
        }
    }

    /**
     * A save from before the slots held one graded tool each: the best stays on the belt and the rest go to the bank,
     * with a message listing them. At login (GearLogin, after the save has loaded).
     */
    fun tidy(player: Player) {
        val r = SlayerRewards.of(player)
        val returned = GRADED.flatMap { g -> r.tools.filter { it in g.ids }.sortedByDescending { g.ids.indexOf(it) }.drop(1) }
        if (returned.isEmpty()) return
        r.tools.removeAll(returned.toSet())
        for (id in returned) if (!player.bank.add(Item(id))) addItemOrBank(player, id)
        sendMessage(player, "Your toolbelt now holds one of each tool. Returned to your bank: ${returned.joinToString(", ") { Item(it).name.lowercase() }}.")
    }

    /** Takes [id] off a belt into the inventory (a consumable's whole stack, as far as there's room); the message, or null. */
    fun withdraw(player: Player, id: Int): String? {
        val r = SlayerRewards.of(player)
        if (ownCompost && id == Items.SUPERCOMPOST_6034) return withdrawCompost(player)
        if (id in STOCK) {
            val n = r.belt.amount(id)
            if (n <= 0) return "Your Slayer belt has none of those."
            if (!player.inventory.hasSpaceFor(Item(id, n))) return "You don't have enough inventory space."
            player.inventory.add(Item(id, r.belt.take(id, n)))
            return null
        }
        if (id !in r.tools) return "Your belt doesn't hold that."
        if (player.inventory.freeSlots() < 1) return "You don't have enough inventory space."
        r.tools.remove(id)
        player.inventory.add(Item(id))
        return null
    }

    /**
     * The master gardener's toolbelt: a patch just planted is treated with supercompost (if it had none) and watered (if
     * its crop takes water), with nothing carried (UseWithPatchHandler, as the patch is planted). Not a scarecrow: it
     * grows nothing, and picked up and put back it was composted again each time, for the XP. Nothing where the
     * world's power is switched off (platform.scaling.Power).
     */
    @JvmStatic fun tend(player: Player, p: Patch) {
        if (!platform.scaling.Power.on || tier(player) < 3 || p.plantable == Plantable.SCARECROW) return
        val r = SlayerRewards.of(player)
        if (p.compost == CompostType.NONE && ownCompost && r.compost <= 0) sendMessage(player, "Your toolbelt has no supercompost for this patch.")
        else if (p.compost == CompostType.NONE) {
            if (ownCompost && --r.compost == 0) sendMessage(player, "Your toolbelt has used the last of its supercompost.")
            p.compost = CompostType.SUPERCOMPOST
            rewardXP(player, Skills.FARMING, 26.0)
        }
        if (p.patch.type == PatchType.ALLOTMENT || p.patch.type == PatchType.FLOWER_PATCH || p.patch.type == PatchType.HOPS_PATCH) p.water()
    }

    /** Uses [tool] on [material] as a player would (item on item), for the belt's material options (ToolbeltListeners.OPS). */
    fun use(player: Player, tool: Int, material: Item) {
        val t = Item(tool)
        if (InteractionListeners.run(t, material, IntType.ITEM, player) || InteractionListeners.run(material, t, IntType.ITEM, player)) return
        val event = if (t.id < material.id) NodeUsageEvent(player, 0, material, t) else NodeUsageEvent(player, 0, t, material)
        if (PluginInteractionManager.handle(player, event)) return
        UseWithHandler.run(event)
    }

    /** The varp and the equipment tab's toolbelt text: at login and whenever the belts or their tiers change. */
    @JvmStatic fun refresh(player: Player) {
        setVarp(player, VARP, OP_TOOLS.withIndex().sumOf { (i, id) -> if (holds(player, id)) 1 shl i else 0 })
        setInterfaceText(player, ToolbeltInterface.info(player), ToolbeltInterface.EQUIPMENT, ToolbeltInterface.INFO)
        if (ToolbeltInterface.isOpen(player)) ToolbeltInterface.send(player)
        content.skill.SkillingTaskVarps.send(player) // the task panel shows which of the task's tools are on the belt
    }
}

/**
 * The toolbelt's panel over the inventory (530's unused 768, which the academy client draws as an OSRS panel: the client's
 * AcademyToolbelt) and its button on the worn equipment tab (387, added by the client). The world sends the panel's slots as
 * text, section by section: "title;id:count:flags,..." with sections split by "|" (flags: 1 held, 2 its tier is
 * locked, 4 it can be used on things, 8 it digs). A slot's ops: Dig (the spade's, as its inventory Dig), Take (off the
 * belt), Use (the client's own: the tool is picked as an inventory item's Use picks it, and the world takes the use-with
 * from the belt, PacketProcessor.used) and Examine.
 */
object ToolbeltInterface {
    const val PANEL = 768
    const val CLOSE = 2
    const val DEPOSIT = 3
    const val SLOTS_TEXT = 4
    const val SLOT = 10 // 10..69: the slots in list order
    const val SLOTS = 60
    const val EQUIPMENT = 387
    const val BUTTON = 68 // 387:68, the client's toolbelt button (after 387's 64 and the client's Call follower row, 64..67)
    const val INFO = 69 // 387:69, its hover text
    const val DIG = 155 // a slot's ops (the client's IF ops 1, 2 and 4; its 3, Use, stays in the client)
    const val TAKE = 196
    const val EXAMINE = 199
    const val USABLE = 4
    const val DIGS = 8
    private const val OPEN = "academy:toolbelt-open"

    fun isOpen(player: Player) = player.getAttribute(OPEN, false)

    /**
     * One of the panel's slots: what it shows (an id and count), whether its tier is unlocked, and whether it's the
     * endless water or supercompost (shown, never taken off).
     */
    data class Slot(val id: Int, val count: Int, val open: Boolean, val endless: Boolean = false)

    /**
     * The panel's sections and slots in order: Tools, Crafting tools and Fishing tools (the toolbelt's first tier), Farming
     * tools (its second, then its third's endless water and supercompost), the Slayer belt (its tools, then the stocked
     * belt's consumables), and Sacred clay tools (Toolbelt.REWARD_TOOLS, the first tier's: each form held or its ghost).
     */
    fun sections(player: Player): List<Pair<String, List<Slot>>> {
        val r = SlayerRewards.of(player)
        fun best(ids: List<Int>, ghost: Int) = ids.lastOrNull { it in r.tools } ?: ghost
        val t = Toolbelt.tier(player)
        val s = Toolbelt.slayerTier(player)
        fun tool(id: Int, open: Boolean) = Slot(id, if (id in r.tools) 1 else 0, open)
        return listOf(
            "Tools" to (listOf(tool(best(Toolbelt.PICKAXES, Items.RUNE_PICKAXE_1275), t >= 1), tool(best(Toolbelt.AXES, Items.RUNE_AXE_1359), t >= 1)) +
                Toolbelt.SINGLE_TOOLS.map { tool(it, t >= 1) }),
            "Crafting tools" to Toolbelt.CRAFTING_TOOLS.map { tool(it, t >= 1) },
            "Fishing tools" to Toolbelt.FISHING_TOOLS.map { tool(it, t >= 1) },
            "Farming tools" to (listOf(Items.RAKE_5341, Items.SPADE_952, Items.SEED_DIBBER_5343).map { tool(it, t >= 2) } +
                listOf(tool(best(listOf(Items.SECATEURS_5329, Items.MAGIC_SECATEURS_7409), Items.SECATEURS_5329), t >= 2), tool(Items.GARDENING_TROWEL_5325, t >= 2),
                    tool(best(Toolbelt.WATERING_CANS, Items.WATERING_CAN8_5340), t >= 2)) +
                listOf(Items.WATERING_CAN8_5340, Items.SUPERCOMPOST_6034).map {
                    if (it == Items.SUPERCOMPOST_6034 && Toolbelt.ownCompost) Slot(it, Toolbelt.buckets(player), t >= 3)
                    else Slot(it, if (t >= 3) 1 else 0, t >= 3, endless = true)
                }),
            "Slayer belt" to (listOf(tool(Items.ROCK_HAMMER_4162, s >= 1), tool(best(Toolbelt.SPRAYS.reversed(), Items.FUNGICIDE_SPRAY_10_7421), s >= 1),
                tool(content.system.CollectorItems.BONECRUSHER, s >= 1)) +
                Toolbelt.STOCK.map { Slot(it, r.belt.amount(it), s >= 2) }),
            // last, so a client from before it lays out the rest as before
            "Sacred clay tools" to StealingCreation.SACRED_TOOL_FORMS.indices.map { form ->
                val held = listOf(StealingCreation.SACRED_TOOL_FORMS[form], StealingCreation.VOLATILE_TOOL_FORMS[form]).firstOrNull { it in r.tools }
                tool(held ?: StealingCreation.SACRED_TOOL_FORMS[form], t >= 1)
            },
        )
    }

    /** The panel's text for the client (see the object's doc). */
    fun text(player: Player): String = sections(player).joinToString("|") { (title, slots) ->
        title + ";" + slots.joinToString(",") { "${it.id}:${it.count}:${flags(player, it)}" }
    }

    private fun flags(player: Player, slot: Slot): Int {
        val held = slot.count > 0 && slot.open
        val usable = held && Toolbelt.usable(player, slot.id)
        return (if (held) 1 else 0) or (if (slot.open) 0 else 2) or (if (usable) USABLE else 0) or (if (usable && slot.id == Items.SPADE_952) DIGS else 0)
    }

    /** The belted spade's Dig: the spade's inventory Dig (SpadeDigOptionPlugin) at the player's tile. */
    fun dig(player: Player) {
        if (!Toolbelt.holds(player, Items.SPADE_952) || player.locks.isInteractionLocked) return
        playAudio(player, Sounds.DIGSPADE_1470)
        if (!DigSpadeHandler.dig(player)) sendMessage(player, "You dig but find nothing.")
    }

    fun send(player: Player) = setInterfaceText(player, text(player), PANEL, SLOTS_TEXT)

    /** The equipment tab button's hover: what the belts do, their tiers and prices, and where to unlock them. */
    fun info(player: Player): String {
        val b = StringBuilder()
        for (gear in listOf(Gear.TOOLBELT, Gear.SLAYER_BELT)) {
            val t = GearTiers.tier(player, gear)
            b.append(gear.label).append(';').append(if (t == 0) "<col=ff0000>Locked</col>" else "$t of ${gear.max} unlocked").append(';')
            b.append(gear.tiers.joinToString("~") { tier -> "${tier.name}^${tier.cost.fmt()} ${content.skill.slayer.RewardHomes.pointsLabel(gear)} points" }).append('|')
        }
        b.append("Keeps your tools on your account instead of in your inventory: they count as carried for skilling, and nothing is lost on death.")
        b.append('|').append(if (content.skill.slayer.RewardHomes.on) "Unlock the toolbelt from the Skilling master's Rewards, and the Slayer belt from a Slayer master's (Unlock tab)."
            else "Unlock them from a Slayer master's or the Skilling master's Rewards (Unlock tab).")
        return b.toString()
    }

    fun open(player: Player) {
        if (Toolbelt.tier(player) == 0 && Toolbelt.slayerTier(player) == 0) {
            sendMessage(player, if (content.skill.slayer.RewardHomes.on) "The Skilling master can unlock your toolbelt, and a Slayer master your Slayer belt." else "A Slayer master or the Skilling master can unlock your toolbelt.")
            return
        }
        player.interfaceManager.openSingleTab(Component(PANEL))?.setCloseEvent { p, _ -> p.removeAttribute(OPEN); true }
        player.setAttribute(OPEN, true)
        send(player)
    }

    fun click(player: Player, opcode: Int, button: Int): Boolean {
        when (button) {
            CLOSE -> { player.interfaceManager.closeSingleTab(); player.removeAttribute(OPEN) }
            DEPOSIT -> {
                val n = Toolbelt.depositAll(player)
                sendMessage(player, if (n == 0) "You have no tools your belts can hold." else "You put your tools on your belt.")
            }
            in SLOT until SLOT + SLOTS -> {
                val slot = sections(player).flatMap { it.second }.getOrNull(button - SLOT) ?: return true
                when (opcode) {
                    EXAMINE -> {
                        sendMessage(player, core.cache.def.impl.ItemDefinition.forId(slot.id).examine)
                        if (slot.id in Toolbelt.REWARD_TOOLS && slot.count > 0)
                            sendMessage(player, "It has ${StealingCreationRewards.charge(player, StealingCreationRewards.baseOf(slot.id)) * 100 / StealingCreationRewards.FULL}% of its charge left.")
                        return true
                    }
                    DIG -> { if (slot.id == Items.SPADE_952) dig(player); return true }
                    TAKE -> {}
                    else -> return true
                }
                if (!slot.open || slot.count == 0 || slot.endless) return true
                Toolbelt.withdraw(player, slot.id)?.let { if (it.isNotEmpty()) sendMessage(player, it) }
            }
            else -> return false
        }
        Toolbelt.refresh(player)
        return true
    }
}

class ToolbeltListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        // a tool's work as its material's option once the tool is on the belt (the client shows the option only then)
        for (op in OPS) on(op.ids, IntType.ITEM, op.option.lowercase()) { player, node -> craft(player, op.tool, node.asItem()); true }
        on(WEEDY_PATCHES, IntType.SCENERY, "rake") { player, node -> rake(player, node.asScenery().let { it.wrapper ?: it }); true }
    }

    /** A weedy patch's Rake (the cache's, server/tools/cache Edits.kt): weeds it with a rake carried or on the belt. */
    private fun rake(player: Player, scenery: core.game.node.scenery.Scenery) {
        val patch = FarmingPatch.forObject(scenery) ?: return
        if (patch == FarmingPatch.TROLL_STRONGHOLD_HERB && !hasRequirement(player, Quests.MY_ARMS_BIG_ADVENTURE)) return
        if (!player.inventory.containsItem(Item(Items.RAKE_5341))) {
            sendMessage(player, "You need a rake to weed a farming patch.")
            return
        }
        player.faceLocation(scenery.location)
        PatchRaker.rake(player, patch)
    }

    private fun craft(player: Player, tool: Int, material: Item) {
        if (!player.inventory.containsItem(Item(tool))) {
            sendMessage(player, "You need ${Item(tool).name.lowercase().let { if (it.first() in "aeiou") "an $it" else "a $it" }} for that.")
            return
        }
        Toolbelt.use(player, tool, material)
    }

    override fun defineInterfaceListeners() {
        on(ToolbeltInterface.PANEL) { player, _, opcode, button, _, _ -> ToolbeltInterface.click(player, opcode, button) }
        on(ToolbeltInterface.EQUIPMENT, ToolbeltInterface.BUTTON) { player, _, _, _, _, _ -> ToolbeltInterface.open(player); true }
    }

    /** A belted tool's work on [ids] as their option: runs what using [tool] on one does (Toolbelt.use). */
    class ToolOp(val option: String, val tool: Int, val ids: IntArray) {
        /** The toolbelt varp's bit that lists the option (Toolbelt.OP_TOOLS). */
        val bit get() = Toolbelt.OP_TOOLS.indexOf(tool)
    }

    companion object {
        val LEATHERS = intArrayOf(Items.LEATHER_1741, Items.HARD_LEATHER_1743, Items.GREEN_D_LEATHER_1745, Items.BLUE_D_LEATHER_2505,
            Items.RED_DRAGON_LEATHER_2507, Items.BLACK_D_LEATHER_2509, Items.SNAKESKIN_6289, Items.CURED_YAK_HIDE_10820)
        val LOGS = intArrayOf(Items.LOGS_1511, Items.OAK_LOGS_1521, Items.WILLOW_LOGS_1519, Items.MAPLE_LOGS_1517, Items.YEW_LOGS_1515,
            Items.MAGIC_LOGS_1513, Items.TEAK_LOGS_6333, Items.MAHOGANY_LOGS_6332, Items.ACHEY_TREE_LOGS_2862)
        val GEMS = intArrayOf(Items.UNCUT_OPAL_1625, Items.UNCUT_JADE_1627, Items.UNCUT_RED_TOPAZ_1629, Items.UNCUT_SAPPHIRE_1623,
            Items.UNCUT_EMERALD_1621, Items.UNCUT_RUBY_1619, Items.UNCUT_DIAMOND_1617, Items.UNCUT_DRAGONSTONE_1631, Items.UNCUT_ONYX_6571)
        /** Fruit, fish and quest items a knife cuts (FruitCutting, WatermelonSliceListener, CalquatKeg, KnifeWithFish, the quests'). */
        val KNIFE_CUTS = intArrayOf(Items.PINEAPPLE_2114, Items.BANANA_1963, Items.LEMON_2102, Items.LIME_2120, Items.ORANGE_2108,
            Items.WATERMELON_5982, Items.CALQUAT_FRUIT_5980, Items.LEAPING_TROUT_11328, Items.LEAPING_SALMON_11330, Items.LEAPING_STURGEON_11332,
            Items.EVIL_TURNIP_12134, Items.DRAMEN_BRANCH_771, Items.RED_BANANA_7572, Items.BREAD_2309, Items.BATTERED_BOOK_2886, Items.BRANCH_3692)
        /** Cut gems and wolf bones a chisel makes bolt tips and arrowtips of (GemBoltListeners, ChompyBird). */
        val CHISEL_FLETCHES = intArrayOf(Items.OPAL_1609, Items.JADE_1611, Items.OYSTER_PEARL_411, Items.OYSTER_PEARLS_413, Items.RED_TOPAZ_1613,
            Items.SAPPHIRE_1607, Items.EMERALD_1605, Items.RUBY_1603, Items.DIAMOND_1601, Items.DRAGONSTONE_1615, Items.ONYX_6573, Items.WOLF_BONES_2859)
        /** Limestone, snail shells and the quests' stone and bone a chisel crafts (ChiselLimestonePlugin, SnelmCraftPlugin, Tears of Guthix, Shilo Village). */
        val CHISEL_CRAFTS = intArrayOf(Items.LIMESTONE_3211, Items.BLAMISH_MYRE_SHELL_3345, Items.BLAMISH_RED_SHELL_3347, Items.BLAMISH_OCHRE_SHELL_3349,
            Items.BLAMISH_BLUE_SHELL_3351, Items.BLAMISH_BARK_SHELL_3353, Items.BLAMISH_MYRE_SHELL_3355, Items.BLAMISH_RED_SHELL_3357,
            Items.BLAMISH_OCHRE_SHELL_3359, Items.BLAMISH_BLUE_SHELL_3361, Items.MAGIC_STONE_4703, Items.BONE_SHARD_604)
        val GRANITE = intArrayOf(Items.GRANITE_2KG_6981, Items.GRANITE_5KG_6983)
        /**
         * What a pestle and mortar grinds: Herblore's (GrindingItem), sq'irks (the Sorceress's Garden), and the quests'
         * (Regicide, Recipe for Disaster, The Golem, the suqah tooth, the thin snail).
         */
        val GRINDS = intArrayOf(Items.UNICORN_HORN_237, Items.KEBBIT_TEETH_10109, Items.BIRDS_NEST_5075, Items.DESERT_GOAT_HORN_9735, Items.MUD_RUNE_4698,
            Items.ASHES_592, Items.POISON_KARAMBWAN_3146, Items.FISHING_BAIT_313, Items.SEAWEED_401, Items.BAT_BONES_530, Items.CHARCOAL_973,
            Items.ASTRAL_RUNE_SHARDS_11156, Items.GARLIC_1550, Items.BLUE_DRAGON_SCALE_243, Items.ANCHOVIES_319, Items.CHOCOLATE_BAR_1973, Items.CLEAN_GUAM_249,
            Items.SPRING_SQIRK_10844, Items.SUMMER_SQIRK_10845, Items.AUTUMN_SQIRK_10846, Items.WINTER_SQIRK_10847, Items.SULPHUR_3209, Items.QUICKLIME_3213,
            Items.TCHIKI_MONKEY_NUTS_7573, Items.RAW_COD_341, Items.KELP_7516, Items.CRAB_MEAT_7518, Items.SUQAH_TOOTH_9079, Items.BLACK_MUSHROOM_4620,
            Items.THIN_SNAIL_3363)
        /** Candles, torches, lanterns and the Fremennik Trials' strange object, which a tinderbox lights (LightSourceLighter, BuglanternPlugin). */
        val LIGHTS = intArrayOf(Items.CANDLE_36, Items.BLACK_CANDLE_38, Items.UNLIT_TORCH_596, Items.CANDLE_LANTERN_4529, Items.CANDLE_LANTERN_4532,
            Items.OIL_LAMP_4522, Items.OIL_LANTERN_4537, Items.BULLSEYE_LANTERN_4548, Items.SAPPHIRE_LANTERN_4701, Items.EMERALD_LANTERN_9064,
            Items.UNLIT_BUG_LANTERN_7051, Items.STRANGE_OBJECT_3713)

        /** Every material option; mirrors server/tools/cache Edits.kt's TOOL_OPS (ToolbeltTest fails if they drift apart). */
        val OPS = listOf(
            ToolOp("Craft", Items.NEEDLE_1733, LEATHERS),
            ToolOp("Fletch", Items.KNIFE_946, LOGS),
            ToolOp("Cut", Items.KNIFE_946, KNIFE_CUTS),
            ToolOp("Cut", Items.CHISEL_1755, GEMS),
            ToolOp("Fletch", Items.CHISEL_1755, CHISEL_FLETCHES),
            ToolOp("Craft", Items.CHISEL_1755, CHISEL_CRAFTS),
            ToolOp("Split", Items.CHISEL_1755, GRANITE),
            ToolOp("Grind", Items.PESTLE_AND_MORTAR_233, GRINDS),
            ToolOp("Blow", Items.GLASSBLOWING_PIPE_1785, intArrayOf(Items.MOLTEN_GLASS_1775)),
            ToolOp("Break", Items.HAMMER_2347, intArrayOf(Items.COCONUT_5974)),
            ToolOp("Hammer", Items.HAMMER_2347, intArrayOf(Items.SELECTED_IRON_10488)),
            ToolOp("Light", Items.TINDERBOX_590, LIGHTS),
        )
        /** The patches' weedy states, which carry Rake; mirrors server/tools/cache Edits.kt's WEEDY_PATCHES. */
        val WEEDY_PATCHES = intArrayOf(7558, 7559, 7560, 7574, 7575, 7576, 7744, 7745, 7746, 7773, 7774, 7775, 7841, 7842, 7843, 7844,
            7845, 7846, 8048, 8049, 8050, 8133, 8134, 8135, 8136, 8137, 8138, 8208, 8209, 8210, 8312, 8313, 8314, 8340, 8341, 8342,
            8393, 8394, 8395, 8574, 8575, 8576, 8577, 8578, 8579, 18819, 18820, 18821)
    }
}
