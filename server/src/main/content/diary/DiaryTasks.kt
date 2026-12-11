package content.diary

import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.player.link.diary.DiaryType.*

/**
 * What the journal shows beside DiaryType's tasks: what each task needs (the 2009 wiki's quest and skill columns, as
 * "40 Mining, Dragon Slayer"), what each tier's reward does here, and who hands it out.
 */
object DiaryTasks {
    private val NEEDS: Map<DiaryType, Array<Map<Int, String>>> = mapOf(
        KARAMJA to arrayOf(
            mapOf(1 to "10 Agility", 2 to "40 Mining", 5 to "15 Agility", 6 to "5 Fishing"),
            mapOf(1 to "Dragon Slayer", 2 to "Dragon Slayer", 3 to "Shilo Village", 5 to "16 Cooking", 6 to "Shilo Village",
                7 to "35 Woodcutting", 8 to "50 Woodcutting", 9 to "65 Fishing", 11 to "The Grand Tree", 12 to "27 Farming",
                13 to "41 Hunter", 14 to "10 Woodcutting", 15 to "12 Agility", 17 to "The Grand Tree", 18 to "40 Mining, Shilo Village"),
            mapOf(3 to "44 Runecrafting, Rune Mysteries", 4 to "30 Cooking", 6 to "53 Agility, 42 Ranged, 21 Strength",
                8 to "50 Slayer, 100 combat, Shilo Village"),
        ),
        VARROCK to arrayOf(
            mapOf(1 to "Rune Mysteries", 2 to "15 Mining", 5 to "13 Agility", 9 to "8 Crafting", 11 to "10 Construction",
                12 to "50 quest points", 13 to "Rune Mysteries", 15 to "10 Mining", 16 to "20 Fishing"),
            mapOf(1 to "32 quest points", 2 to "What Lies Below, 42 Mining", 5 to "Tree Gnome Village", 7 to "Gertrude's Cat",
                8 to "21 Agility", 9 to "A Soul's Bane", 10 to "The Dig Site", 12 to "40 Thieving", 13 to "25 Magic",
                14 to "40 combat", 17 to "50 Smithing", 20 to "Dragon Slayer"),
            mapOf(0 to "70 Farming", 1 to "51 Agility", 3 to "73 Smithing", 4 to "54 Magic, Desert Treasure", 6 to "66 Crafting",
                7 to "40 Construction", 8 to "25 Magic", 9 to "Family Crest", 10 to "57 Woodcutting", 11 to "Desert Treasure"),
        ),
        LUMBRIDGE to arrayOf(
            mapOf(15 to "The Restless Ghost"),
            mapOf(0 to "15 Mining", 4 to "25 Fishing", 5 to "30 Smithing", 11 to "5 Runecrafting, Rune Mysteries",
                12 to "The Restless Ghost", 14 to "Rune Mysteries"),
            mapOf(0 to "36 Smithing", 2 to "31 Magic", 3 to "30 Firemaking", 4 to "40 Cooking, Cook's Assistant", 6 to "30 Woodcutting",
                7 to "20 Smithing", 8 to "16 Crafting", 9 to "30 Fishing", 10 to "20 Mining", 11 to "30 Mining"),
        ),
        FALADOR to arrayOf(
            mapOf(2 to "10 Defence", 4 to "16 Construction"),
            mapOf(0 to "36 Crafting, 30 Farming", 1 to "26 Agility", 2 to "11 Agility, 19 Ranged, 37 Strength",
                5 to "49 Firemaking, 49 Crafting, 49 Smithing", 6 to "40 Thieving", 7 to "23 Farming",
                8 to "20 Defence, 10 Prayer, Recruitment Drive", 9 to "13 Smithing, The Knight's Sword", 10 to "37 Magic"),
            mapOf(0 to "30 Defence, 20 Prayer", 1 to "70 Prayer, 16 Construction", 2 to "66 Runecrafting, Rune Mysteries",
                3 to "60 Farming, 60 Woodcutting", 5 to "The Hand in the Sand", 6 to "60 Mining", 7 to "32 Slayer",
                8 to "72 Slayer", 9 to "56 Summoning, Wolf Whistle"),
        ),
        FREMENNIK to arrayOf(
            mapOf(0 to "10 Slayer"),
            mapOf(0 to "The Fremennik Trials", 2 to "The Fremennik Trials", 3 to "33 Crafting, The Fremennik Trials",
                4 to "The Fremennik Trials", 5 to "20 Defence", 6 to "48 Cooking", 8 to "The Fremennik Trials", 9 to "55 Hunter",
                10 to "42 Thieving, The Fremennik Trials"),
            mapOf(0 to "The Fremennik Trials", 1 to "70 Slayer", 2 to "35 Agility", 3 to "30 Mining, Lunar Diplomacy",
                4 to "52 Crafting, 52 Firemaking", 5 to "55 Fishing, 35 Strength", 6 to "65 Magic, Lunar Diplomacy",
                8 to "70 Fishing, 45 Agility, 45 Strength"),
        ),
        SEERS_VILLAGE to arrayOf(
            mapOf(4 to "10 Crafting", 5 to "Murder Mystery", 7 to "13 Farming", 11 to "16 Fishing"),
            mapOf(0 to "48 Agility", 1 to "Scorpion Catcher", 2 to "30 Mining", 4 to "Elemental Workshop I", 5 to "45 Magic",
                6 to "40 Ranged", 7 to "40 Ranged", 8 to "40 Ranged", 9 to "46 Summoning, 45 Firemaking",
                11 to "46 Fishing, 43 Cooking"),
            mapOf(1 to "60 Woodcutting", 2 to "80 Fletching", 3 to "70 Prayer, King's Ransom", 5 to "75 Firemaking",
                6 to "55 Magic", 7 to "76 Fishing", 8 to "80 Cooking, Family Crest", 9 to "56 Magic",
                10 to "22 Strength, 36 Agility, 39 Ranged"),
        ),
    )

    /** What each tier's reward does in this world (2009's item effects), a line each. */
    private val PERKS: Map<DiaryType, Array<List<String>>> = mapOf(
        KARAMJA to arrayOf(
            listOf("Karamja gloves 1: cheaper shops on Karamja", "and 15-coin boat trips to and from Karamja"),
            listOf("Karamja gloves 2: also 10% more Agility XP", "in the Brimhaven Agility Arena and for its tickets"),
            listOf("Karamja gloves 3: teleport to the gem mine", "under Shilo Village, and its ladder down"),
        ),
        VARROCK to arrayOf(
            listOf("Varrock armour 1: a chance of an extra ore up to coal,", "and of two bars up to steel at the Edgeville furnace;", "16 battlestaves a day from Zaff; better Varrock prices"),
            listOf("Varrock armour 2: extra ores up to mithril, two bars", "up to mithril; a chance of smithing faster;", "32 battlestaves a day"),
            listOf("Varrock armour 3: extra ores and bars up to", "adamantite; 64 battlestaves a day;", "enter the Cooks' Guild and use its bank"),
        ),
        LUMBRIDGE to arrayOf(
            listOf("Explorer's ring 1: restore half your run energy", "once a day; the Explore emote"),
            listOf("Explorer's ring 2: run energy twice a day; 30 Low Level", "Alchemy casts a day; a chance of an extra air, water,", "earth or fire rune per essence"),
            listOf("Explorer's ring 3: run energy three times a day;", "teleport to the cabbage field south of Falador"),
        ),
        FALADOR to arrayOf(
            listOf("Falador shield 1: restore a quarter of your", "Prayer points once a day"),
            listOf("Falador shield 2: restore half your Prayer once a day;", "10% more Farming XP at the patches north of Port Sarim"),
            listOf("Falador shield 3: restore all your Prayer once a day;", "Wyson trades mole skins for white lily seeds"),
        ),
        FREMENNIK to arrayOf(
            listOf("Fremennik sea boots 1: Peer the Seer banks for you;", "the Fossegrimen gives your lyre two more charges"),
            listOf("Fremennik sea boots 2: one free lyre teleport a day;", "operate them with a raw shark to charge an empty lyre"),
            listOf("Fremennik sea boots 3: Advisor Ghrim can set", "your lyre to take you to Waterbirth Island"),
        ),
        SEERS_VILLAGE to arrayOf(
            listOf("Seers' headband: 30 flax a day from Geoffrey;", "a chance of extra arrows when fletching"),
            listOf("Headband: 60 flax a day; 10% more XP cutting maples;", "two logs from normal trees in Seers' Village"),
            listOf("Headband: 120 flax a day; faster spinning in Seers';", "the Lady of the Lake enhances Excalibur"),
        ),
    )

    private val CLAIM: Map<DiaryType, Array<String>> = mapOf(
        KARAMJA to arrayOf("Pirate Jackie the Fruit in Brimhaven", "Kaleb Paramaya in Shilo Village", "a Jungle forester by the Kharazi Jungle"),
        VARROCK to arrayOf("Rat Burgiss, south of Varrock", "Reldo in the Varrock Palace library", "Vannaka in Edgeville Dungeon"),
        LUMBRIDGE to arrayOf("Explorer Jack in Lumbridge", "Bob in his axe shop in Lumbridge", "Ned in Draynor Village"),
        FALADOR to arrayOf("Redbeard Frank in Port Sarim", "the Chemist in Rimmington", "Sir Vyvin's squire at the White Knights' Castle"),
        FREMENNIK to arrayOf("the Council workman on the bridge to Rellekka", "Yrsa in her clothes shop in Rellekka", "Advisor Ghrim on Miscellania"),
        SEERS_VILLAGE to arrayOf("a seer in Seers' Village", "Stankers by the coal trucks", "Sir Kay in Camelot"),
    )

    fun needs(type: DiaryType, level: Int, task: Int): String = NEEDS[type]?.getOrNull(level)?.get(task) ?: ""
    fun perks(type: DiaryType, level: Int): List<String> = PERKS[type]?.getOrNull(level) ?: emptyList()
    fun claimFrom(type: DiaryType, level: Int): String = CLAIM[type]?.getOrNull(level) ?: ""
}
