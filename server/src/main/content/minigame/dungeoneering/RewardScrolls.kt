package content.minigame.dungeoneering

import content.minigame.dungeoneering.RewardItems as R
import content.skill.farming.PatchType
import content.skill.farming.Plantable
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The Rewards trader's skill scrolls (the 2011 wiki), each read once for good (a saved flag; the scroll is used up):
 *  - the scroll of life: a harvested non-tree, non-flower patch gives its seed back one time in ten, a dead herb patch
 *    cleared a random herb seed, and a dead or dug-up tree its seed one time in twenty;
 *  - the scroll of cleansing: one potion in eight is mixed in two ticks rather than three, and one in ten keeps its
 *    secondary;
 *  - the scroll of efficiency: an item of three bars or more saves a bar, bronze 50% of the time, iron 25%, steel
 *    20%, mithril 10%, adamant 8% and rune 5%.
 * The scrolls of rigour and augury are content.skill.prayer.ScrollPrayers' (the prayers 530's book has); the scroll of
 * renewal has no prayer to teach here (530's prayer book has no Rapid Renewal).
 */
object RewardScrolls {
    private class Scroll(val skill: Int, val level: Int, val dg: Int, val learnt: String)
    private val SCROLLS = mapOf(
        R.SCROLL_OF_LIFE to Scroll(Skills.FARMING, 25, 25, "You learn the secrets of nature: your harvests will sometimes leave you a seed."),
        R.SCROLL_OF_CLEANSING to Scroll(Skills.HERBLORE, 49, 49, "You learn the secrets of Herblore: your potions will sometimes come quicker or spare a secondary."),
        R.SCROLL_OF_EFFICIENCY to Scroll(Skills.SMITHING, 1, 55, "You learn the secrets of smithing: your larger pieces will sometimes spare a bar."),
    )

    private fun key(scroll: Int) = "/save:dg:scroll:$scroll"
    fun known(p: Player, scroll: Int): Boolean = p.getAttribute(key(scroll), false)

    fun read(p: Player, scroll: Int) {
        val s = SCROLLS[scroll] ?: return
        if (known(p, scroll)) { sendMessage(p, "You already know what this scroll teaches."); return }
        if (getStatLevel(p, s.skill) < s.level || getStatLevel(p, Skills.DUNGEONEERING) < s.dg) {
            sendMessage(p, "You need ${if (s.level > 1) "${s.level} ${Skills.SKILL_NAME[s.skill]} and " else ""}${s.dg} Dungeoneering to understand this scroll.")
            return
        }
        if (!removeItem(p, scroll)) return
        setAttribute(p, key(scroll), true)
        sendMessage(p, s.learnt)
    }

    private val TREES = setOf(PatchType.TREE_PATCH, PatchType.FRUIT_TREE_PATCH)
    private val NO_SEED = TREES + setOf(PatchType.FLOWER_PATCH, PatchType.SPIRIT_TREE_PATCH, PatchType.CALQUAT_TREE_PATCH)
    /** A tree's seed, for its sapling. */
    private val TREE_SEEDS = mapOf(Plantable.OAK_SAPLING to Items.ACORN_5312, Plantable.WILLOW_SAPLING to Items.WILLOW_SEED_5313,
        Plantable.MAPLE_SAPLING to Items.MAPLE_SEED_5314, Plantable.YEW_SAPLING to Items.YEW_SEED_5315, Plantable.MAGIC_SAPLING to Items.MAGIC_SEED_5316,
        Plantable.APPLE_SAPLING to Items.APPLE_TREE_SEED_5283, Plantable.BANANA_SAPLING to Items.BANANA_TREE_SEED_5284,
        Plantable.ORANGE_SAPLING to Items.ORANGE_TREE_SEED_5285, Plantable.CURRY_SAPLING to Items.CURRY_TREE_SEED_5286,
        Plantable.PINEAPPLE_SAPLING to Items.PINEAPPLE_SEED_5287, Plantable.PAPAYA_SAPLING to Items.PAPAYA_TREE_SEED_5288,
        Plantable.PALM_SAPLING to Items.PALM_TREE_SEED_5289)
    private val HERB_SEEDS = Plantable.values().filter { it.applicablePatch == PatchType.HERB_PATCH && it != Plantable.GOUT_TUBER }

    private fun seed(p: Player, id: Int) { addItemOrDrop(p, id); sendMessage(p, "You manage to save a seed.") }

    /** A patch harvested to empty: its seed back one time in ten ([roll] under 0.1), but not from trees or flowers. */
    @JvmStatic @JvmOverloads fun harvested(p: Player, type: PatchType, plantable: Plantable, roll: Double = RandomFunction.RANDOM.nextDouble()) {
        if (known(p, R.SCROLL_OF_LIFE) && type !in NO_SEED && roll < 0.1) seed(p, plantable.itemID)
    }

    /** A dead patch cleared, or a tree dug up: a tree's seed one time in twenty, a herb patch's a random herb seed one in ten. */
    @JvmStatic @JvmOverloads fun cleared(p: Player, type: PatchType, plantable: Plantable?, roll: Double = RandomFunction.RANDOM.nextDouble()) {
        if (!known(p, R.SCROLL_OF_LIFE) || plantable == null) return
        when {
            type in TREES -> if (roll < 0.05) TREE_SEEDS[plantable]?.let { seed(p, it) }
            type == PatchType.HERB_PATCH -> if (roll < 0.1) seed(p, HERB_SEEDS.random().itemID)
            type !in NO_SEED -> if (roll < 0.1) seed(p, plantable.itemID)
        }
    }

    /** The ticks until the next potion: two one time in eight with the scroll of cleansing read, else three. */
    @JvmStatic @JvmOverloads fun potionDelay(p: Player, roll: Double = RandomFunction.RANDOM.nextDouble()) = if (known(p, R.SCROLL_OF_CLEANSING) && roll < 0.125) 2 else 3

    /** A potion mixed: its secondary back one time in ten with the scroll of cleansing read. */
    @JvmStatic @JvmOverloads fun keepSecondary(p: Player, secondary: Int, roll: Double = RandomFunction.RANDOM.nextDouble()) {
        if (!known(p, R.SCROLL_OF_CLEANSING) || roll >= 0.1) return
        addItemOrDrop(p, secondary)
        sendMessage(p, "Your knowledge of Herblore lets you save the ${getItemName(secondary).lowercase()}.")
    }

    private val BAR_SAVE = mapOf(Items.BRONZE_BAR_2349 to 0.5, Items.IRON_BAR_2351 to 0.25, Items.STEEL_BAR_2353 to 0.2,
        Items.MITHRIL_BAR_2359 to 0.1, Items.ADAMANTITE_BAR_2361 to 0.08, Items.RUNITE_BAR_2363 to 0.05)

    /** The bars an item of [required] [bar]s takes: one fewer, by the bar's chance, at three or more with the scroll of efficiency read. */
    @JvmStatic @JvmOverloads fun barsUsed(p: Player, bar: Int, required: Int, roll: Double = RandomFunction.RANDOM.nextDouble()): Int {
        if (required < 3 || !known(p, R.SCROLL_OF_EFFICIENCY) || roll >= (BAR_SAVE[bar] ?: 0.0)) return required
        sendMessage(p, "Your knowledge of smithing saves you a bar.")
        return required - 1
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            on(SCROLLS.keys.toIntArray(), IntType.ITEM, "read") { player, node -> read(player, node.id); true }
        }
    }
}
