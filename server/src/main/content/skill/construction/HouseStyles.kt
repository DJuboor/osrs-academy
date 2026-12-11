package content.skill.construction

import content.skill.construction.HousingStyle
import content.skill.construction.HousingStyle.*
import core.api.hasAnItem
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * The estate agent's house styles as OSRS's (EstateAgentDialogue's Redecorate): the six 530 styles and OSRS's later
 * ones, each for its Construction level and coins, and the later ones for what OSRS asks, adapted to this world:
 *
 * - Deathly mansion (OSRS: its Halloween event at Death's house): a Grim reaper hood, 2008's Halloween reward from
 *   Death's house, owned anywhere (worn, carried, banked or in the toy box).
 * - Cosy cabin (OSRS: its Christmas event in the Land of Snow): a snow globe, 2007's Land of Snow reward, the same way.
 * - Twisted theme (OSRS: Twisted blueprints, a Leagues reward for tasks across the game): every achievement diary's
 *   easy tier, this world's tasks across the game.
 * - Hosidius house (OSRS: Hosidius blueprints, from Amy for Carpenter points, Mahogany Homes's construction jobs):
 *   Hosidius blueprints from Gabooty's cooperative for trading sticks, the Tai Bwo Wannai repair jobs' points.
 * - Wilderness theme (OSRS: Annihilation blueprints, from the Deadman reward store for PvP points): Annihilation
 *   blueprints from the Castle Wars ticket exchange.
 *
 * Blueprints are handed in at the first redecoration and the style stays unlocked, as OSRS's Hosidius and Wilderness
 * blueprints; the hood, globe and diaries unlock their style the same way on the first redecoration.
 */
object HouseStyles {
    const val HOSIDIUS_BLUEPRINTS = 15630
    const val ANNIHILATION_BLUEPRINTS = 15631

    /** The order the agent lists them in, OSRS's. */
    val ORDER = listOf(BASIC_WOOD, BASIC_STONE, WHITEWASHED_STONE, FREMENNIK_STYLE_WOOD, TROPICAL_WOOD, FANCY_STONE,
        DEATHLY_MANSION, TWISTED_THEME, HOSIDIUS_HOUSE, COSY_CABIN, CANIFIS, CIVITAS, WILDERNESS_THEME)

    /** A later style's other requirement: its short name in the list, what the agent says is missing, and whether he has it. */
    private class Extra(val short: String, val missing: String, val blueprints: Int? = null, val has: (Player) -> Boolean)

    private fun owns(player: Player, id: Int) = hasAnItem(player, id, true, true).container != null

    private val EXTRAS = mapOf(
        DEATHLY_MANSION to Extra("reaper hood", "a Grim reaper hood, from Death's house at Halloween") { owns(it, Items.GRIM_REAPER_HOOD_11789) },
        COSY_CABIN to Extra("snow globe", "a snow globe, from the Land of Snow at Christmas") { owns(it, Items.SNOW_GLOBE_11949) },
        TWISTED_THEME to Extra("easy diaries", "every achievement diary's easy tasks done") { p ->
            DiaryType.values().all { p.achievementDiaryManager.getDiary(it)?.isComplete(0) == true }
        },
        HOSIDIUS_HOUSE to Extra("blueprints", "Hosidius blueprints; Gabooty in Tai Bwo Wannai trades them for trading sticks", HOSIDIUS_BLUEPRINTS) {
            it.inventory.contains(HOSIDIUS_BLUEPRINTS, 1)
        },
        WILDERNESS_THEME to Extra("blueprints", "Annihilation blueprints; Lanthus at Castle Wars trades them for tickets", ANNIHILATION_BLUEPRINTS) {
            it.inventory.contains(ANNIHILATION_BLUEPRINTS, 1)
        },
    )

    fun name(style: HousingStyle): String = style.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
        .replace("Fremennik style", "Fremennik-style")

    /** Its line in the agent's list: name, then level, coins and other requirement. */
    fun option(style: HousingStyle): String {
        val parts = listOfNotNull(if (style.level > 1) "lvl ${style.level}" else null, if (style.cost > 0) "%,d".format(style.cost) else null, EXTRAS[style]?.short)
        return "${name(style)} (${parts.joinToString(", ")})"
    }

    private fun attribute(style: HousingStyle) = "/save:academy:poh-style:${style.name.lowercase()}"

    fun unlocked(player: Player, style: HousingStyle) = player.getAttribute(attribute(style), false)

    /** What the agent says he lacks for [style] other than coins, or null. */
    fun missing(player: Player, style: HousingStyle): String? {
        if (!style.hasLevel(player)) return "You need a Construction level of ${style.level} to buy this style."
        val extra = EXTRAS[style] ?: return null
        if (unlocked(player, style) || extra.has(player)) return null
        return "For that style you'll need ${extra.missing}."
    }

    /** Redecorating to [style], its requirements met: blueprints handed in and the style unlocked for good. */
    fun redecorated(player: Player, style: HousingStyle) {
        val extra = EXTRAS[style] ?: return
        if (unlocked(player, style)) return
        extra.blueprints?.let { player.inventory.remove(Item(it, 1)) }
        player.setAttribute(attribute(style), true)
    }
}
