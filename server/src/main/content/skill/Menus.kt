package content.skill

import content.data.Quests
import content.skill.crafting.DragonCraftPulse
import content.skill.crafting.HardCraftPulse
import content.skill.crafting.LeatherCrafting
import content.skill.crafting.LeatherCrafting.DragonHide
import content.skill.crafting.LeatherCrafting.SoftLeather
import content.skill.crafting.SoftCraftPulse
import content.skill.cooking.DairyChurnPulse
import content.skill.cooking.DairyProduct
import content.skill.crafting.SpinningItem
import content.skill.crafting.SpinningPulse
import content.skill.smithing.Bar
import content.skill.smithing.SmeltingPulse
import platform.scaling.Batching
import core.api.inInventory
import core.api.isQuestComplete
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * The make menus 530 drew with interfaces of their own, as OSRS's Make-X ([MakeX]): what each lists, in OSRS's order
 * where it differs, and the same pulse each of 530's buttons started.
 */
object Menus {
    /** A furnace: the bars (Blurite once The Knight's Sword is done, as 530 named it only then); All makes what the ores in the inventory make. */
    @JvmStatic fun smelting(player: Player) {
        val bars = Bar.values().filter { it != Bar.BLURITE || isQuestComplete(player, Quests.THE_KNIGHTS_SWORD) }
        MakeX.open(player, MakeX.Menu(bars.map { Item(it.product.id) }, title = "What would you like to smelt?", verb = "Smelt",
            all = { i -> bars[i].ores.minOf { content.system.MiningBag.available(player, it.id) / it.amount } },
            make = { i, n -> player.pulseManager.run(SmeltingPulse(player, null, bars[i], n)) },
            recipes = bars.map { MakeX.Recipe(Skills.SMITHING, it.level, it.ores.toList(), smelting = true) }))
    }

    /** Leather and a needle: OSRS's order (gloves, boots, cowl, vambraces, body, chaps, coif). */
    private val SOFT = listOf(SoftLeather.GLOVES, SoftLeather.BOOTS, SoftLeather.COWL, SoftLeather.VAMBRACES, SoftLeather.ARMOUR, SoftLeather.CHAPS, SoftLeather.COIF)

    @JvmStatic fun softLeather(player: Player) {
        MakeX.open(player, MakeX.Menu(SOFT.map { it.product },
            all = { Batching.held(player, LeatherCrafting.LEATHER) },
            make = { i, n -> player.pulseManager.run(SoftCraftPulse(player, null, SOFT[i], n)) },
            recipes = SOFT.map { leather(it.level, LeatherCrafting.LEATHER, 1) }))
    }

    /** A leather item's recipe: the Crafting level, the leather and a thread (the needle is what opened the menu). */
    private fun leather(level: Int, leather: Int, amount: Int) =
        MakeX.Recipe(Skills.CRAFTING, level, listOf(Item(leather, amount), LeatherCrafting.THREAD))

    @JvmStatic fun hardLeather(player: Player) {
        MakeX.open(player, MakeX.Menu(listOf(Item(1131)),
            all = { Batching.held(player, LeatherCrafting.HARD_LEATHER) },
            make = { _, n -> player.pulseManager.run(HardCraftPulse(player, null, n)) },
            recipes = listOf(leather(28, LeatherCrafting.HARD_LEATHER, 1))))
    }

    /** Dragon leather: vambraces, chaps and body of its colour. */
    @JvmStatic fun dragonLeather(player: Player, leather: Int) {
        val hides = DragonHide.values().filter { it.leather == leather }
        if (hides.isEmpty()) return
        MakeX.open(player, MakeX.Menu(hides.map { Item(it.product) },
            all = { i -> Batching.held(player, leather) / hides[i].amount },
            make = { i, n -> player.pulseManager.run(DragonCraftPulse(player, null, hides[i], n)) },
            recipes = hides.map { leather(it.level, leather, it.amount) }))
    }

    /** A dairy churn: cream, butter and cheese, each from any of the dairy before it (the first carried is its recipe's). */
    @JvmStatic fun churning(player: Player) {
        val products = DairyProduct.values().toList()
        val uses = minOf(28, content.boss.early.MilkBucket.count(player, Items.BUCKET_OF_MILK_1927)) // academy: a bottomless milk bucket's, a pack's worth at a time
        fun input(p: DairyProduct): Item = p.inputs.firstOrNull { inInventory(player, it.id) } ?: p.inputs.firstOrNull { Batching.held(player, it.id) > 0 }
            ?: Item(content.boss.early.MilkBucket.FILLED).takeIf { uses > 0 } ?: p.inputs[0]
        MakeX.open(player, MakeX.Menu(products.map { it.product },
            all = { i -> products[i].inputs.sumOf { Batching.held(player, it.id) } + uses },
            make = { i, n -> player.pulseManager.run(DairyChurnPulse(player, Item(Items.BUCKET_OF_MILK_1927), products[i], n)) },
            recipes = products.map { MakeX.Recipe(Skills.COOKING, it.level, listOf(Item(input(it).id))) }))
    }

    /** A spinning wheel: 530's spins, crossbow string from sinew if carried, else from tree roots. */
    private val SPINS = listOf(SpinningItem.WOOL, SpinningItem.FLAX, SpinningItem.ROOT, SpinningItem.SINEW, SpinningItem.YACK)

    private fun spin(player: Player, i: Int): SpinningItem =
        if (SPINS[i] == SpinningItem.SINEW && Batching.held(player, SpinningItem.SINEW.need) == 0) SpinningItem.TREE_ROOTS else SPINS[i]

    @JvmStatic fun spinning(player: Player) {
        MakeX.open(player, MakeX.Menu(SPINS.map { Item(it.product) }, title = "What would you like to spin?", verb = "Spin",
            all = { i -> Batching.held(player, spin(player, i).need) },
            make = { i, n ->
                val s = spin(player, i)
                if (Batching.held(player, s.need) == 0) sendMessage(player, "You need " + Item(s.need).name.lowercase() + " to make this.")
                else player.pulseManager.run(SpinningPulse(player, Item(s.need, 1), n, s))
            },
            recipes = SPINS.indices.map { spin(player, it).let { s -> MakeX.Recipe(Skills.CRAFTING, s.level, listOf(Item(s.need))) } }))
    }
}
