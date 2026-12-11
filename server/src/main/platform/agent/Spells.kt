package platform.agent

/**
 * Spell names to their spellbook buttons (192 modern, 193 ancient, 430 lunar, 1170 Daemonheim's). The 530 cache keeps no spell names on
 * the spellbook interface (the client's scripts draw them), so the table follows the server's registrations
 * (SpellBook.*.register and the spellconsts used by SpellListeners).
 */
object Spells {
    private val MODERN = listOf("Home Teleport", "Wind Strike", "Confuse", "Enchant Crossbow Bolt", "Water Strike", "Lvl-1 Enchant", "Earth Strike",
        "Weaken", "Fire Strike", "Bones to Bananas", "Wind Bolt", "Curse", "Bind", "Low Level Alchemy", "Water Bolt", "Varrock Teleport", "Lvl-2 Enchant",
        "Earth Bolt", "Lumbridge Teleport", "Telekinetic Grab", "Fire Bolt", "Falador Teleport", "Crumble Undead", "Teleport to House", "Wind Blast",
        "Superheat Item", "Camelot Teleport", "Water Blast", "Lvl-3 Enchant", "Iban Blast", "Snare", "Magic Dart", "Ardougne Teleport", "Earth Blast",
        "High Level Alchemy", "Charge Water Orb", "Lvl-4 Enchant", "Watchtower Teleport", "Fire Blast", "Charge Earth Orb", "Bones to Peaches",
        "Saradomin Strike", "Claws of Guthix", "Flames of Zamorak", "Trollheim Teleport", "Wind Wave", "Charge Fire Orb", "Ape Atoll Teleport",
        "Water Wave", "Charge Air Orb", "Vulnerability", "Lvl-5 Enchant", "Earth Wave", "Enfeeble", "Tirannwn Teleport", "Fire Wave", "Entangle",
        "Stun", "Charge", "Teleother Falador", null, "Lvl-6 Enchant", "Teleother Camelot", "Tele Block")
    private val ANCIENT = listOf("Ice Rush", "Ice Blitz", "Ice Burst", "Ice Barrage", "Blood Rush", "Blood Blitz", "Blood Burst", "Blood Barrage",
        "Smoke Rush", "Smoke Blitz", "Smoke Burst", "Smoke Barrage", "Shadow Rush", "Shadow Blitz", "Shadow Burst", "Shadow Barrage",
        "Miasmic Rush", "Miasmic Blitz", "Miasmic Burst", "Miasmic Barrage", "Paddewwa Teleport", "Senntisten Teleport", "Kharyrll Teleport",
        "Lassar Teleport", "Dareeyak Teleport", "Carrallangar Teleport", "Annakarl Teleport", "Ghorrock Teleport", "Home Teleport") +
        List(9) { null } + "Barrows Teleport" // the academy client's button after the book's 38 components
    private val LUNAR = listOf("Barbarian Teleport", "Cure Other", "Fertile Soil", "Cure Group", "NPC Contact", "Energy Transfer", "Monster Examine",
        "Humidify", "Hunter Kit", "Stat Spy", "Dream", "Plank Make", "Spellbook Swap", "Magic Imbue", "Vengeance", "Bake Pie", "Home Teleport",
        "Fishing Guild Teleport", "Khazard Teleport", "Vengeance Other", "Moonclan Teleport", "Catherby Teleport", "String Jewellery", "Cure Me",
        "Waterbirth Teleport", "Superglass Make", "Boost Potion Share", "Stat Restore Pot Share", "Ice Plateau Teleport", "Heal Other", "Heal Group",
        "Ourania Teleport", "Cure Plant", "Moonclan Group Teleport", "Waterbirth Group Teleport", "Barbarian Group Teleport", "Khazard Group Teleport",
        "Fishing Guild Group Teleport", "Catherby Group Teleport", "Ice Plateau Group Teleport")

    /** Daemonheim's book (DgSpellbook): its standard and lunar spells by their own books' names, then its own. */
    private val DAEMONHEIM by lazy {
        val dg = content.minigame.dungeoneering.DgSpellbook
        (dg.MODERN.mapValues { MODERN[it.value] } + dg.LUNAR.mapValues { LUNAR[it.value] })
            .entries.filter { it.value != null }.associate { it.value!!.lowercase() to it.key } +
            mapOf("home teleport" to dg.HOME, "dungeon home teleport" to dg.HOME, "create gatestone" to dg.CREATE, "gatestone teleport" to dg.TELEPORT,
                "group gatestone teleport" to dg.GROUP, "wind surge" to 61, "water surge" to 62, "earth surge" to 63, "fire surge" to 66)
    }

    /** Lowercase spell name to button, for the spellbook interface [book]. */
    fun names(book: Int): Map<String, Int> {
        if (book == content.minigame.dungeoneering.DgSpellbook.IFACE) return DAEMONHEIM
        val list = when (book) { 193 -> ANCIENT; 430 -> LUNAR; else -> MODERN }
        return list.withIndex().filter { it.value != null }.associate { it.value!!.lowercase() to it.index }
    }
}
