package content.system.groupfinder

import content.data.Quests
import content.minigame.questing.QuestingRules
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.Location
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController

/**
 * What the Group Finder lists: the team content this world has, by tab. An activity's places
 * are its roles (Barbarian Assault) or jobs (Blast Furnace), else the leader's Tank/Damage split; its needs are what its
 * own door asks (the God Wars bosses' rooms, the Trawler's Fishing, Trouble Brewing's quest) and are checked on Join.
 * [taught]: residents have been taught it (the bosses and team skilling, not the minigames);
 * [bots]: the scripted bots that play it (platform/bots/minigames); [at]: where Teleport goes (none into the Wilderness but
 * the King Black Dragon's lever room, under the Lava Maze: a teleport to every boss);
 * [off]: the world has it switched off, and its row is greyed.
 */
object Activities {
    const val BOSSES = 0
    const val MINIGAMES = 1
    const val SKILLING = 2
    const val DUELS = 3

    class Need(val skill: Int = -1, val level: Int = 0, val quest: Quests? = null) {
        val text: String get() = quest?.questName ?: "$level ${Skills.SKILL_NAME[skill]}"
    }

    class Activity(
        val key: String, val name: String, val tab: Int, val min: Int, val max: Int,
        /** The row's icon: a skill's icon (client sprites/skills, 197 on). */
        val icon: Int,
        val needs: List<Need> = emptyList(),
        val places: List<String> = emptyList(),
        val taught: Boolean = false,
        val bots: (() -> PopulationController)? = null,
        val at: Location? = null,
        /** Drops to share: the bosses'. A minigame's rewards and team skilling's products are each player's own. */
        val loot: Boolean = tab == BOSSES,
        val off: () -> Boolean = { false },
    ) {
        val team: String get() = if (min == max) "$min" else "$min-$max"
        val index: Int get() = ALL.indexOf(this)
        fun isOff(): Boolean = QuestingRules.on || off()
    }

    private fun skill(name: String) = Skills.SKILL_NAME.indexOfFirst { it.equals(name, true) }
    /** A skill's icon sprite (the client's AcademyQuesting.SKILL_ICON). */
    private fun icon(name: String): Int = when (name) {
        "Attack" -> 197; "Strength" -> 198; "Defence" -> 199; "Ranged" -> 200; "Prayer" -> 201; "Magic" -> 202
        "Hitpoints" -> 203; "Agility" -> 204; "Crafting" -> 207; "Smithing" -> 210; "Fishing" -> 211; "Cooking" -> 212
        "Firemaking" -> 213; "Runecrafting" -> 215; "Slayer" -> 216
        else -> 197
    }

    private val GWD = Location(2915, 3746, 0)

    val ALL: List<Activity> = listOf(
        Activity("graardor", "General Graardor", BOSSES, 3, 5, icon("Strength"), listOf(Need(skill("Strength"), 70)), taught = true, at = GWD),
        Activity("zilyana", "Commander Zilyana", BOSSES, 2, 4, icon("Prayer"), listOf(Need(skill("Agility"), 70)), taught = true, at = GWD),
        Activity("kril", "K'ril Tsutsaroth", BOSSES, 3, 5, icon("Attack"), listOf(Need(skill("Hitpoints"), 70)), taught = true, at = GWD),
        Activity("kreearra", "Kree'arra", BOSSES, 2, 4, icon("Ranged"), listOf(Need(skill("Ranged"), 70)), taught = true, at = GWD),
        Activity("corp", "Corporeal Beast", BOSSES, 3, 5, icon("Magic"), taught = true, at = Location(2885, 4372, 2)), // the cave's passage, where its entrance lands
        Activity("dks", "Dagannoth Kings", BOSSES, 3, 3, icon("Defence"), taught = true, at = Location(2544, 3759, 0)), // Waterbirth Island, where Jarvald lands
        Activity("kq", "Kalphite Queen", BOSSES, 2, 3, icon("Hitpoints"), taught = true, at = Location(3229, 3109, 0)),
        Activity("kbd", "King Black Dragon", BOSSES, 2, 3, icon("Firemaking"), taught = true, at = Location(3069, 10257, 0)), // the lever room, where its ladder lands
        Activity("kk", "Kalphite King", BOSSES, 2, 5, icon("Slayer"), at = content.boss.kalphiteking.KalphiteKing.OUTSIDE), // the spike in the desert
        Activity("rots", "Rise of the Six", BOSSES, 2, 4, icon("Prayer"), at = content.minigame.riseofthesix.RiseOfTheSix.OUTSIDE), // by the well; one Barrows totem a team
        Activity("tob", "Theatre of Blood", BOSSES, 2, 5, icon("Attack"), at = content.minigame.theatreofblood.Lobby.OUTSIDE, loot = false), // Ver Sinhaza; each has a chest of their own

        Activity("ba", "Barbarian Assault", MINIGAMES, 5, 5, icon("Ranged"), places = listOf("Attacker", "Attacker", "Defender", "Healer", "Collector"),
            bots = { platform.bots.minigames.barbassault.BarbAssaultBots }, at = content.minigame.barbassault.BarbAssault.OUTPOST),
        Activity("cw", "Castle Wars", MINIGAMES, 2, 10, icon("Defence"), bots = { platform.bots.minigames.castlewars.CastleWarsBots },
            at = Location(2442, 3090, 0), off = { GameWorld.settings?.enable_castle_wars != true }),
        Activity("sw", "Soul Wars", MINIGAMES, 2, 30, icon("Slayer"), bots = { platform.bots.minigames.soulwars.SoulWarsBots },
            at = Location(1891, 3177, 0), off = { !content.minigame.soulwars.SoulWars.ported() }), // Nomad's camp, before the bank chest
        Activity("clanwars", "Clan Wars", MINIGAMES, 2, 20, icon("Attack"), bots = { platform.bots.minigames.clanwars.ClanWarsBots }),
        Activity("pc", "Pest Control", MINIGAMES, 2, 10, icon("Slayer"), bots = { platform.bots.minigames.pestcontrol.PestControlBots }, at = Location(2658, 2654, 0)),
        Activity("sc", "Stealing Creation", MINIGAMES, 2, 5, icon("Crafting"), bots = { platform.bots.minigames.stealingcreation.StealingCreationBots },
            off = { GameWorld.settings?.enable_stealing_creation != true }),
        Activity("fog", "Fist of Guthix", MINIGAMES, 2, 2, icon("Magic"), bots = { platform.bots.minigames.fistofguthix.FistOfGuthixBots },
            at = content.minigame.fistofguthix.FistOfGuthix.LOBBY_ARRIVAL, off = { !content.minigame.fistofguthix.FistOfGuthix.enabled() }),

        Activity("bf", "Blast Furnace", SKILLING, 2, 4, icon("Smithing"), places = listOf("Pedals", "Pump", "Stove", "Belt"), taught = true,
            at = content.minigame.blastfurnace.BlastConsts.ENTRANCE_LOC),
        Activity("gop", "Great Orb Project", SKILLING, 2, 6, icon("Runecrafting"), taught = true, at = Location(3109, 3159, 0)),
        Activity("tb", "Trouble Brewing", SKILLING, 2, 5, icon("Cooking"), listOf(Need(quest = Quests.CABIN_FEVER), Need(skill("Cooking"), 40)), taught = true,
            bots = { platform.bots.minigames.troublebrewing.TroubleBrewingBots }, at = content.minigame.troublebrewing.TroubleBrewing.LOBBY),
        Activity("trawler", "Fishing Trawler", SKILLING, 2, 8, icon("Fishing"), listOf(Need(skill("Fishing"), 15)), taught = true,
            bots = { platform.bots.minigames.fishingtrawler.FishingTrawlerBots }, at = Location(2676, 3170, 0)),
        Activity("afu", "All Fired Up", SKILLING, 2, 14, icon("Firemaking"), listOf(Need(quest = Quests.ALL_FIRED_UP)), taught = true),
        Activity("tt", "Temple Trekking", SKILLING, 1, 3, icon("Agility"), taught = true),

        // last, so the others keep their index (varp 3466): a Daemonheim party (content.minigame.dungeoneering.Parties),
        // its leader climbs down; the row's icon Slayer's, as 530 has no Dungeoneering icon
        Activity("dg", "Dungeoneering", MINIGAMES, 1, 5, icon("Slayer"), bots = { platform.bots.minigames.daemonheim.DaemonheimBots },
            at = content.area.daemonheim.Daemonheim.ENTRANCE_RETURN, off = { content.minigame.dungeoneering.Dg.locs.isEmpty() }),
    )

    /** The least combat level an activity's own door asks (the Novice lander's 40), checked on Join like a skill need. */
    val COMBAT_NEED = mapOf("pc" to 40)

    fun tab(tab: Int): List<Activity> = ALL.filter { it.tab == tab }
    fun get(key: String): Activity? = ALL.firstOrNull { it.key == key }

    /** Whether the world runs scripted bots at all, and has any for [a]. */
    fun hasBots(a: Activity): Boolean = a.bots != null && MinigameBots.enabled
}
