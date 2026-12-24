package platform.agent.nav

import content.quest.recipefordisaster.Guest
import content.quest.plaguecity.PlagueCityListeners
import content.skill.magic.AncientTeleportPlugin
import core.api.getAttribute
import core.api.hasRequirement
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import core.game.world.map.Location
import content.data.Quests
import org.rs09.consts.Items

/** One of a spellbook's teleports: its level, runes and landing, and whether the player has learnt it. */
class BookTeleport(val name: String, val level: Int, val to: Location, val runes: Array<Item>, val learnt: Boolean = true)

/** The teleports of the book a player has open, as its spells cast them (ModernListeners, AncientTeleportPlugin, LunarListeners). */
object BookTeleports {
    private val LAW = Items.LAW_RUNE_563; private val AIR = Items.AIR_RUNE_556; private val WATER = Items.WATER_RUNE_555
    private val EARTH = Items.EARTH_RUNE_557; private val FIRE = Items.FIRE_RUNE_554; private val ASTRAL = Items.ASTRAL_RUNE_9075
    private val ANCIENT = listOf("Paddewwa", "Senntisten", "Kharyrll", "Lassar", "Dareeyak", "Carrallangar", "Annakarl", "Ghorrock", "Barrows")

    private fun spell(name: String, level: Int, x: Int, y: Int, z: Int, vararg runes: Pair<Int, Int>, learnt: Boolean = true) =
        BookTeleport(name, level, Location(x, y, z), runes.map { Item(it.first, it.second) }.toTypedArray(), learnt)

    fun of(p: Player): List<BookTeleport> = when (p.spellBookManager.spellBook) {
        SpellBookManager.SpellBook.MODERN.interfaceId -> modern(p)
        SpellBookManager.SpellBook.ANCIENT.interfaceId -> ancient()
        SpellBookManager.SpellBook.LUNAR.interfaceId -> LUNAR
        else -> emptyList()
    }

    private fun modern(p: Player): List<BookTeleport> {
        val seers = p.achievementDiaryManager.getDiary(DiaryType.SEERS_VILLAGE).level == 2 && p.equipment.get(0)?.id == Items.SEERS_HEADBAND_14631
        val exchange = getAttribute(p, "diaries:varrock:alttele", false)
        val trollheim = content.travel.Trollheim.landing()
        return listOf(
            if (exchange) spell("Varrock", 25, 3165, 3472, 0, AIR to 3, FIRE to 1, LAW to 1) else spell("Varrock", 25, 3213, 3424, 0, AIR to 3, FIRE to 1, LAW to 1),
            spell("Lumbridge", 31, 3221, 3219, 0, AIR to 3, EARTH to 1, LAW to 1),
            spell("Falador", 37, 2965, 3378, 0, AIR to 3, WATER to 1, LAW to 1),
            if (seers) spell("Camelot", 45, 2725, 3485, 0, AIR to 5, LAW to 1) else spell("Camelot", 45, 2758, 3478, 0, AIR to 5, LAW to 1),
            spell("Ardougne", 51, 2662, 3307, 0, WATER to 2, LAW to 2, learnt = getAttribute(p, PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE, false)),
            spell("Watchtower", 58, 2549, 3112, 0, EARTH to 2, LAW to 2, learnt = hasRequirement(p, Quests.WATCHTOWER, false)),
            spell("Trollheim", 61, trollheim.x, trollheim.y, trollheim.z, FIRE to 2, LAW to 2, learnt = hasRequirement(p, Quests.EADGARS_RUSE, false)),
            spell("Ape Atoll", 64, 2795, 2798, 1, FIRE to 2, WATER to 2, LAW to 2, Items.BANANA_1963 to 1, learnt = Guest.AWOWOGEI.freed(p)),
            spell("Tirannwn", 74, 2341, 3171, 0, LAW to 2, EARTH to 2, WATER to 2, learnt = hasRequirement(p, Quests.MOURNINGS_END_PART_I, false)))
    }

    private fun ancient(): List<BookTeleport> = AncientTeleportPlugin.BUTTONS.zip(ANCIENT).mapNotNull { (button, name) ->
        (SpellBookManager.SpellBook.ANCIENT.getSpell(button) as? AncientTeleportPlugin)?.let { BookTeleport(name, it.level, it.location, it.castRunes) }
    }

    private val LUNAR = listOf(
        spell("Moonclan", 69, 2111, 3916, 0, ASTRAL to 2, LAW to 1, EARTH to 2),
        spell("Ourania", 71, 2469, 3247, 0, ASTRAL to 2, LAW to 1, EARTH to 6),
        spell("Waterbirth", 72, 2527, 3739, 0, ASTRAL to 2, LAW to 1, WATER to 1),
        spell("Barbarian", 75, 2544, 3572, 0, ASTRAL to 2, LAW to 2, FIRE to 3),
        spell("Khazard", 78, 2656, 3157, 0, ASTRAL to 2, LAW to 2, WATER to 4),
        spell("Fishing Guild", 85, 2611, 3393, 0, ASTRAL to 3, LAW to 3, WATER to 10),
        spell("Catherby", 87, 2804, 3433, 0, ASTRAL to 3, LAW to 3, WATER to 10),
        spell("Ice Plateau", 89, 2972, 3873, 0, ASTRAL to 3, LAW to 3, WATER to 8))
}
