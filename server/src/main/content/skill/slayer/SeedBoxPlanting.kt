package content.skill.slayer

import content.skill.farming.FarmingPatch
import content.skill.farming.PatchType
import content.skill.farming.Plantable
import core.api.addDialogueAction
import core.api.hasLevelDyn
import core.api.inInventory
import core.api.sendDialogue
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery

/**
 * Planting from the seed box: a seed dibber (UseWithPatchHandler) or the box used on a patch, with the box carried, asks
 * which seed to plant, listing only the box's seeds that fit that patch (and that it has enough of); the chosen seeds
 * come out of the box and are planted as if used on the patch. A box holding one kind that fits plants it at once.
 *
 * From the Grand seed box ([PLANT_TIER], the top tier short of the Master's saplings) an empty, weeded patch has its own
 * Plant option (the cache's, on the patches' empty states [EMPTY_PATCHES], which the client's AcademyMenu.locOpShown shows only
 * from that tier, by GearTiers.VARP): it plants the seed last planted from the box in that kind of patch while the box
 * still has enough of it, otherwise asks as above.
 */
object SeedBoxPlanting {
    const val PLANT_TIER = 3

    /** The patches' empty, weeded states (child locs), which carry Plant; mirrors server/tools/cache Edits.kt's EMPTY_PATCHES. */
    val EMPTY_PATCHES = intArrayOf(7557, 7573, 7743, 7772, 7840, 8047, 8132, 8207, 8311, 8339, 8392, 8573, 18818)

    private fun lastKey(type: PatchType) = "/save:academy:seedbox-last-${type.name.lowercase()}"

    /** The seed last planted from the box in a [type] patch, or -1. */
    fun last(player: Player, type: PatchType): Int = player.getAttribute(lastKey(type), -1)

    /** How many of [plantable] a patch takes, as UseWithPatchHandler plants them. */
    fun needed(plantable: Plantable): Int = when (plantable.applicablePatch) {
        PatchType.ALLOTMENT -> 3
        PatchType.HOPS_PATCH -> if (plantable == Plantable.JUTE_SEED) 3 else 4
        else -> 1
    }

    /** The box's seeds that [patch] takes, enough of each to plant, by name. */
    fun fitting(player: Player, patch: FarmingPatch): List<Plantable> {
        val seeds = SlayerRewards.of(player).seeds
        return seeds.contents.keys.mapNotNull { Plantable.forItemID(it) }
            .filter { it.applicablePatch == patch.type && seeds.amount(it.itemID) >= needed(it) }
            .sortedBy { it.displayName }
    }

    @JvmStatic fun choose(player: Player, scenery: Scenery) = from(player, scenery, false)

    /** The patch's Plant option: the last seed planted in its kind of patch, if the box still has it, else the choice. */
    @JvmStatic fun plantOption(player: Player, scenery: Scenery) {
        if (GearTiers.tier(player, Gear.SEED_BOX) < PLANT_TIER) {
            sendMessage(player, "Nothing interesting happens.")
            return
        }
        from(player, scenery, true)
    }

    private fun from(player: Player, scenery: Scenery, again: Boolean) {
        val patch = FarmingPatch.forObject(scenery) ?: return
        if (RewardItems.SEED_BOX !in player.inventory.toArray().filterNotNull().map { it.id }) {
            sendMessage(player, "Bring your seed box to plant from it.")
            return
        }
        val p = patch.getPatchFor(player)
        if (!p.isEmptyAndWeeded()) {
            sendMessage(player, "This patch needs to be empty and weeded to plant in it.")
            return
        }
        val seeds = fitting(player, patch)
        if (seeds.isEmpty()) {
            sendMessage(player, "Your seed box has no seeds for this patch.")
            return
        }
        val repeat = if (again) seeds.firstOrNull { it.itemID == last(player, patch.type) } else null
        if (repeat != null) plant(player, scenery, repeat) else page(player, scenery, seeds, 0)
    }

    /** Up to five seeds a page; a longer list ends each page with More. */
    private fun page(player: Player, scenery: Scenery, seeds: List<Plantable>, from: Int) {
        val more = seeds.size - from > 5
        val shown = seeds.drop(from).take(if (more) 4 else 5)
        val options = shown.map { "${it.displayName.replaceFirstChar(Char::uppercase)} (${"%,d".format(SlayerRewards.of(player).seeds.amount(it.itemID))})" } +
            if (more) listOf("More...") else emptyList()
        if (options.size == 1) { plant(player, scenery, shown[0]); return }
        sendDialogueOptions(player, "Plant which seed?", *options.toTypedArray())
        addDialogueAction(player) { p, button ->
            val i = button - 2
            when {
                more && i == shown.size -> page(p, scenery, seeds, from + shown.size)
                i in shown.indices -> plant(p, scenery, shown[i])
            }
        }
    }

    /** The tool planting [plantable] takes, as UseWithPatchHandler asks for it (the toolbelt's counts as carried). */
    private fun tool(plantable: Plantable): Int? = when (plantable.applicablePatch) {
        PatchType.TREE_PATCH, PatchType.FRUIT_TREE_PATCH, PatchType.SPIRIT_TREE_PATCH, PatchType.CALQUAT_TREE_PATCH -> Items.SPADE_952
        else -> if (plantable == Plantable.SCARECROW) null else Items.SEED_DIBBER_5343
    }

    fun plant(player: Player, scenery: Scenery, plantable: Plantable) {
        // refusals before the seeds leave the box, so a refused planting leaves none in the backpack
        if (!hasLevelDyn(player, Skills.FARMING, plantable.requiredLevel)) {
            sendMessage(player, "You need a Farming level of ${plantable.requiredLevel} to plant this.")
            return
        }
        val tool = tool(plantable)
        if (tool != null && !inInventory(player, tool)) {
            sendDialogue(player, if (tool == Items.SPADE_952) "You need a spade to plant that." else "You need a seed dibber to plant that.")
            return
        }
        val n = needed(plantable)
        if (RewardMoves.withdraw(player, SlayerRewards.of(player).seeds, plantable.itemID, n) < n) {
            sendMessage(player, "You don't have enough inventory space.")
            return
        }
        player.setAttribute(lastKey(plantable.applicablePatch), plantable.itemID)
        InteractionListeners.run(Item(plantable.itemID, n), scenery, IntType.SCENERY, player)
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            onUseWith(IntType.SCENERY, RewardItems.SEED_BOX, *FarmingPatch.patchNodes.toIntArray()) { player, _, with ->
                choose(player, with.asScenery()); true
            }
            on(EMPTY_PATCHES, IntType.SCENERY, "plant") { player, node -> plantOption(player, node.asScenery().let { it.wrapper ?: it }); true }
        }
    }
}
