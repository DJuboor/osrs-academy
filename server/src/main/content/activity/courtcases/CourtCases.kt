package content.activity.courtcases

import content.data.Quests
import content.skill.thieving.Pickpockets
import core.api.*
import core.tools.RandomFunction
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/** Which side the player argues: prosecuting needs 65 Attack and pays Attack experience, defending Defence. */
enum class Side(val skill: Int) { PROSECUTE(Skills.ATTACK), DEFEND(Skills.DEFENCE) }

/** The twelve members of the jury, in the jury interface's order (634's interface 987, ours 1191), with the hover text a ring of charos (a) shows. */
enum class Juror(val title: String, val background: String) {
    ELDERLY_CITIZEN("Elderly Citizen", "An elderly gentleman. He doesn't like parties or noise."),
    DESERT_DWELLER("Desert Dweller", "A desert citizen. She doesn't have much love for mainlanders."),
    SHADY_INDIVIDUAL("Shady Individual", "A shady-looking fellow. He covers up his face to hide his identity."),
    YOUNG_WOMAN("Young Woman", "A young woman. She's concerned with the safety of her children."),
    ELDERLY_GENTLEMAN("Elderly Gentleman", "An elderly gentleman. He's worried about his safety and a rise in crime."),
    BARBARIAN("Barbarian", "A barbarian. He is sensitive to any disrespect of his culture."),
    YOUNG_MAN("Young Man", "A young man. He's concerned with starting his own business and making money. Also enjoys a rowdy party."),
    SHADY_GENTLEMAN("Shady Gentleman", "A shady-looking gentleman. He's likely involved in the criminal underworld."),
    COOK("Cook", "A cook, he spends all day making bread and stopping people stealing his cakes. He hates stew."),
    MINER("Miner", "A miner, works hard all day mining rocks. Likes to party in the evenings."),
    RANGER("Ranger", "A ranger, he prefers the bow and arrow to all other combat. He's a straight arrow and hates evil doers."),
    WIZARD("Wizard", "A wizard, he researches the mysteries of life and performs magic."),
}

/**
 * A case's fingerprint report: the three suspects the culprit's print is matched against (as case report 1 names them)
 * and which of them left it.
 */
class Prints(val suspects: List<String>, val culprit: Int)

/**
 * One of the sixteen cases. [slug] names its transcript (`data/academy/transcripts/court_cases/<slug>.wikitext`); [jurors]
 * are the members a side's closing statement must be aimed at (the case's walkthrough; none: no closing wins it);
 * [defendant] and [crime] fill the judge's opening line; [present] are the people waiting at the courthouse to be
 * interviewed and [away] those interviewed where they live, by the name their transcript section gives them ("Talking to
 * X"); [cell] is the one held in the cells.
 */
class CourtCase(
    val id: Int, val title: String, val slug: String, val batch: Int, val xp: Double, val rewards: List<Item>,
    val jurors: Map<Side, Set<Juror>>, val defendant: String, val crime: String, val prints: Prints? = null, val orb: Boolean = false,
    val present: Map<Int, String> = emptyMap(), val away: Map<Int, String> = emptyMap(), val cell: Int = present.keys.firstOrNull() ?: -1,
)

/**
 * Court Cases, the Distraction and Diversion of 9 June 2010 (batch 1, five cases) and 1 September 2010 ("Back in
 * Session", eleven more), at the Seers' Village courthouse after King's Ransom. A court summons (monster drops,
 * pickpocketing, caskets, hard clues; one at a time) names a case; the clerk starts it, the filing cabinet gives its
 * reports, its people are interviewed, and the trial below is argued in front of the judge and a jury of twelve. Every
 * word is the RuneScape Wiki's transcript of it ([CourtTalk]); the rules are January 2012's pages: 65 Attack to
 * prosecute, one case completed every fourteen days, the reward collected from the clerk before the next case, a
 * barrister wig after five, a barrister top after ten, a gavel and the title "the Detective" after all sixteen.
 * Ids: objs 21600-21620 and 21640-21659 (build 634's, Drops2011.kt), npcs 14400-14499.
 */
object CourtCases {
    const val SUMMONS = 21600
    const val REPORT_1 = 21601
    const val REPORT_2 = 21602
    const val REPORT_3 = 21603
    const val ORB = 21604
    const val GLASS = 21605
    const val HUMBLE_PIE = 21610
    const val MYSTERY_BOX = 21611
    const val WIG = 21619
    const val GAVEL = 21620
    const val TOP = 21640
    const val AFRO = 21652
    val DOCUMENTS = intArrayOf(REPORT_1, REPORT_2, REPORT_3, ORB, GLASS)

    const val MUGGER = 14400; const val JUDGE_634 = 14410; const val ROGER_MURRAY = 14401; const val RIVER_TROLL = 14402; const val MOIRA = 14403
    const val MOLLY = 14404; const val OFFICER = 14405; const val BOTROS = 14406; const val OLIVER = 14407
    const val RICHARD_MANEY = 14408; const val CLERK = 14409; const val JURY = 14411; const val DEFENDER = 14412
    const val MIME = 14420; const val GAMDIN = 14421; const val VIDAR = 14423; const val BARBARIAN = 14461
    const val WIZARD = 14462; const val ERNEST = 14463; const val FLORA = 14464; const val PARTY_PETE = 14465
    const val IKIS_KRUM = 14466; const val WILL = 14469; const val SAWMILL_OPERATOR = 14470; const val SIMON_SEZ = 14471; const val FROG = 14472
    /** King's Ransom's courtroom people, in 530's cache. */
    const val JUDGE = 6181; const val JURY_530 = 6182; const val PROSECUTOR = 6185; const val GUARD_1 = 6183; const val GUARD_2 = 6184

    // the player's record (saved)
    private const val CASE = "/save:court:case"          // the case a summons or the clerk gave, 0 none
    private const val SIDE = "/save:court:side"          // 0 not picked, 1 prosecute, 2 defend
    private const val DONE = "/save:court:done"          // completed cases, bit (id - 1)
    private const val REWARD = "/save:court:reward"      // a won case whose reward waits at the clerk, 0 none
    private const val LAST = "/save:court:last"          // when the last case was completed (ms)
    private const val COUNT = "/save:court:count"        // cases completed, for the wig, top and gavel
    private const val GIVEN = "/save:court:given"        // the clerk's count rewards given: 1 wig, 2 top, 4 gavel
    const val MATCHED = "/save:court:print"              // 1 the fingerprint matched, 2 a wrong one picked
    const val HEARD = "/save:court:heard"                // the people interviewed this case, by transcript name
    const val JUDGED = "/save:court:judged"              // the judge has stepped the player through a first case
    const val ORB_SHOWN = "/save:court:orbintro"         // the clerk has explained a viewing orb
    const val FOUND = "/save:court:found"                // what the magnifying glass found at the crime scene

    /** A second-batch case is completed fourteen days after the last case at the soonest; the summons tells how long is left (1 September 2010). */
    const val WAIT_MS = 14L * 24 * 60 * 60 * 1000

    private fun j(vararg j: Juror) = j.toSet()

    val CASES: List<CourtCase> = listOf(
        CourtCase(1, "Mugger v. Roger Murray", "mugger_v_roger_murray", 1, 2000.0, emptyList(),
            mapOf(Side.PROSECUTE to j(Juror.ELDERLY_GENTLEMAN), Side.DEFEND to j(Juror.SHADY_INDIVIDUAL, Juror.SHADY_GENTLEMAN)),
            "alleged Mugger (level: 6)", "Assault and Battery", cell = MUGGER),
        CourtCase(2, "River troll v. The People", "river_troll_v_the_people", 1, 3500.0, listOf(Item(385, 20)),
            mapOf(Side.PROSECUTE to j(Juror.YOUNG_WOMAN), Side.DEFEND to j(Juror.BARBARIAN)),
            "the river troll", "disturbing the peace of Catherby", present = mapOf(RIVER_TROLL to "the River troll")),
        CourtCase(3, "Drunken Dwarf v. The People", "drunken_dwarf_v_the_people", 1, 5000.0, listOf(Item(444, 20), Item(1971)),
            mapOf(Side.PROSECUTE to j(Juror.YOUNG_WOMAN), Side.DEFEND to j(Juror.MINER)), "the Drunken Dwarf", "assault",
            prints = Prints(listOf("Botros", "Drunken Dwarf", "Kebab Seller"), 1), present = mapOf(956 to "the Drunken Dwarf")),
        CourtCase(4, "Evil Twin v. Good Twin", "evil_twin_v_good_twin", 1, 6500.0, listOf(Item(1623, 5)),
            mapOf(Side.PROSECUTE to j(Juror.COOK), Side.DEFEND to emptySet()), "Moira", "identity theft",
            prints = Prints(listOf("Arresting officer", "Molly", "Moira"), 2), present = mapOf(MOIRA to "Moira", MOLLY to "Molly", OFFICER to "Arresting officer")),
        CourtCase(5, "Rick Turpentine v. The (Rich) People", "rick_turpentine_v_the_rich_people", 1, 8000.0, listOf(Item(1619, 3)),
            mapOf(Side.PROSECUTE to j(Juror.YOUNG_WOMAN), Side.DEFEND to j(Juror.SHADY_GENTLEMAN, Juror.SHADY_INDIVIDUAL)),
            "Rick Turpentine", "assault and theft", prints = Prints(listOf("Rick Turpentine", "Richard Maney", "Oliver B'Gard"), 0),
            present = mapOf(2476 to "Rick Turpentine", RICHARD_MANEY to "Richard Maney", OLIVER to "Oliver B'Gard")),
        CourtCase(6, "The Frog Prince v. The People", "the_frog_prince_v_the_people", 2, 9000.0, listOf(Item(MYSTERY_BOX)),
            mapOf(Side.PROSECUTE to j(Juror.RANGER), Side.DEFEND to j(Juror.DESERT_DWELLER, Juror.BARBARIAN)), "the Frog Prince", "falsely claiming royal birth",
            present = mapOf(FROG to "Frog Prince", FLORA to "Flora", OFFICER to "Arresting officer")),
        CourtCase(7, "Sawmill Man v. The People", "sawmill_man_v_the_people", 2, 9000.0, listOf(Item(8780, 30)),
            mapOf(Side.PROSECUTE to j(Juror.YOUNG_MAN), Side.DEFEND to j(Juror.YOUNG_MAN)), "Bill, the sawmill owner", "monopolising the plank industry",
            present = mapOf(SAWMILL_OPERATOR to "Sawmill operator", WILL to "Will", 4247 to "Estate Agent")),
        CourtCase(8, "Party Pete v. His Neighbours", "party_pete_v_his_neighbours", 2, 9000.0, listOf(Item(AFRO)),
            mapOf(Side.PROSECUTE to j(Juror.ELDERLY_CITIZEN), Side.DEFEND to j(Juror.YOUNG_MAN)), "Party Pete", "disturbing the peace", orb = true,
            present = mapOf(PARTY_PETE to "Party Pete", IKIS_KRUM to "Ikis Krum", 661 to "Megan")),
        CourtCase(9, "Ernest v. Professor Oddenstein", "ernest_v_professor_oddenstein", 2, 10000.0,
            listOf(Item(314, 100), Item(10088, 15), Item(10090, 15), Item(10089, 15), Item(9978, 20)),
            mapOf(Side.PROSECUTE to j(Juror.YOUNG_WOMAN), Side.DEFEND to j(Juror.ELDERLY_CITIZEN)), "Professor Oddenstein", "unlawfully turning Ernest into a chicken",
            orb = true, present = mapOf(286 to "Professor Oddenstein", ERNEST to "Ernest"), away = mapOf(5198 to "Ava", 285 to "Veronica")),
        CourtCase(10, "Miss Schism v. Draynor Village", "miss_schism_v_draynor_village", 2, 9000.0, listOf(Item(HUMBLE_PIE)),
            mapOf(Side.PROSECUTE to j(Juror.SHADY_INDIVIDUAL), Side.DEFEND to j(Juror.COOK)), "Miss Schism", "slander and obstructing an investigation",
            prints = Prints(listOf("Bank Guard", "Miss Schism", "Wise Old Man"), 1), present = mapOf(2634 to "Miss Schism"),
            away = mapOf(2574 to "bank guard", 755 to "Morgan")),
        CourtCase(11, "EVIL DAVE v. The People", "evil_dave_v_the_people", 2, 9000.0, listOf(Item(7479, 5)),
            mapOf(Side.PROSECUTE to j(Juror.RANGER), Side.DEFEND to j(Juror.SHADY_GENTLEMAN, Juror.SHADY_INDIVIDUAL)), "EVIL DAVE", "evilness",
            present = mapOf(3378 to "Evil Dave", OFFICER to "Arresting officer"), away = mapOf(3381 to "Doris", 882 to "Aris", 747 to "Oziach")),
        CourtCase(12, "H.A.M. v. Dorgeshuun", "h_a_m_v_dorgeshuun", 2, 15000.0, listOf(Item(10981, 100), Item(1619, 5)),
            mapOf(Side.PROSECUTE to j(Juror.BARBARIAN), Side.DEFEND to j(Juror.COOK)), "the H.A.M. Group", "wrongful imprisonment", orb = true,
            present = mapOf(GAMDIN to "Gamdin", VIDAR to "Vidar Ilknot")),
        CourtCase(13, "The Sandwich Lady v. The People", "the_sandwich_lady_v_the_people", 2, 9000.0, listOf(Item(MYSTERY_BOX)),
            mapOf(Side.PROSECUTE to j(Juror.YOUNG_WOMAN), Side.DEFEND to j(Juror.COOK)), "the Sandwich Lady", "assault with a baguette",
            prints = Prints(listOf("Market Guard", "Victim", "Sandwich Lady"), 2), present = mapOf(3117 to "the Sandwich Lady")),
        CourtCase(14, "The Mime v. The People", "the_mime_v_the_people", 2, 9000.0, listOf(Item(MYSTERY_BOX)),
            emptyMap(), "the Mime", "mimicry and loitering", present = mapOf(MIME to "The Mime")),
        CourtCase(15, "Barbarians v. Wizards", "barbarians_v_wizards", 2, 20000.0, listOf(Item(6155, 10), Item(563, 50)),
            mapOf(Side.PROSECUTE to j(Juror.WIZARD), Side.DEFEND to j(Juror.BARBARIAN)), "the barbarians", "the destruction of the Mage Training Arena",
            present = mapOf(BARBARIAN to "the Barbarian", WIZARD to "the Wizard"),
            away = mapOf(4513 to "Baba Yaga", 3097 to "the Entrance Guardian", 1269 to "Olaf the Bard")),
        CourtCase(16, "The Gravedigger v. The People", "the_gravedigger_v_the_people", 2, 9000.0, listOf(Item(MYSTERY_BOX)),
            mapOf(Side.PROSECUTE to j(Juror.ELDERLY_CITIZEN, Juror.ELDERLY_GENTLEMAN), Side.DEFEND to j(Juror.ELDERLY_CITIZEN)), "Leo the gravedigger", "graverobbing",
            orb = true, present = mapOf(3508 to "Leo")),
    )

    /** The Mime's summary, acted out: the emotes for the mime, the party, the rude gesture and the boyfriend's reaction. */
    val MIME_EMOTES = mapOf(Side.PROSECUTE to listOf("Bow.", "Dance.", "Raspberry.", "Angry."), Side.DEFEND to listOf("Bow.", "Dance.", "Raspberry.", "Cheer."))

    fun case(id: Int): CourtCase? = CASES.getOrNull(id - 1)

    // ---- the record

    fun current(player: Player): CourtCase? = case(getAttribute(player, CASE, 0))
    fun side(player: Player): Side? = when (getAttribute(player, SIDE, 0)) { 1 -> Side.PROSECUTE; 2 -> Side.DEFEND; else -> null }
    /** A case is active once its side is picked: the cabinet, the people and the courtroom open. */
    fun active(player: Player): CourtCase? = if (side(player) != null) current(player) else null
    fun done(player: Player, case: CourtCase) = getAttribute(player, DONE, 0) and (1 shl (case.id - 1)) != 0
    fun doneCount(player: Player) = CASES.count { done(player, it) }
    fun pendingReward(player: Player): CourtCase? = case(getAttribute(player, REWARD, 0))

    fun unlocked(player: Player) = isQuestComplete(player, Quests.KINGS_RANSOM)

    /** Days left before the player's case can be heard, 0 when it can: a first-batch case never waits. */
    fun daysLeft(player: Player, now: Long = platform.clock.GameClock.wallMillis()): Int {
        if (current(player)?.batch != 2) return 0
        val last = getAttribute(player, LAST, 0L)
        if (last == 0L) return 0
        val left = last + WAIT_MS - now
        return if (left <= 0) 0 else ((left + 86_399_999L) / 86_400_000L).toInt()
    }

    fun pick(player: Player, side: Side) {
        setAttribute(player, SIDE, if (side == Side.PROSECUTE) 1 else 2)
        for (a in arrayOf(MATCHED, HEARD, FOUND)) removeAttribute(player, a)
        CourtPeople.refresh(player)
    }

    /** The clerk takes the case back: the summons and every document go, the work is forgotten. */
    fun giveUp(player: Player) {
        for (id in DOCUMENTS + SUMMONS) while (removeItem(player, id)) Unit
        for (a in arrayOf(CASE, SIDE, MATCHED, HEARD, FOUND)) removeAttribute(player, a)
        CourtPeople.refresh(player)
    }

    /** A person's name as the transcripts' headings and menus give it, for matching one to the other ("the Barbarian", "Barbarian."). */
    fun norm(name: String) = name.trim().trimEnd('.').lowercase().removePrefix("the ")
    fun heard(player: Player, name: String) = getAttribute(player, HEARD, "").split('|').contains(norm(name))
    fun hear(player: Player, name: String) {
        if (!heard(player, name)) setAttribute(player, HEARD, getAttribute(player, HEARD, "") + "|" + norm(name))
    }
    fun found(player: Player, what: String) = getAttribute(player, FOUND, "").split('|').contains(norm(what))
    fun find(player: Player, what: String) {
        if (!found(player, what)) setAttribute(player, FOUND, getAttribute(player, FOUND, "") + "|" + norm(what))
    }
    fun foundAny(player: Player) = getAttribute(player, FOUND, "").isNotEmpty()
    fun heardAnyone(player: Player) = getAttribute(player, HEARD, "").isNotEmpty()

    // ---- summonses

    /** Whether a summons would reach the player: King's Ransom done, no summons or case already, a case left to do. */
    fun canReceive(player: Player) = unlocked(player) && doneCount(player) > 0 && getAttribute(player, CASE, 0) == 0 &&
        !inInventory(player, SUMMONS) && !inBank(player, SUMMONS) && pendingReward(player) == null && CASES.any { !done(player, it) }

    /** Called as a summons is dropped, pickpocketed or rewarded: true when the player can't have one (it never appears). */
    @JvmStatic fun refuse(player: Player?, id: Int): Boolean = id == SUMMONS && (player == null || !canReceive(player))

    /**
     * The 2010 pickpocketing sources (the wiki's table: Al-Kharid warriors and warrior women, Knights of Ardougne, paladins,
     * gnomes and heroes; its dwarf traders are not pickpocketed here). The wiki gives no rate, only "5 to 45 minutes" at the
     * warriors: one success in 250 is ours.
     */
    private val PICKPOCKETED = setOf(Pickpockets.WARRIOR, Pickpockets.KNIGHT_OF_ADROUGNE, Pickpockets.PALADIN, Pickpockets.GNOME, Pickpockets.HERO)
    const val PICKPOCKET_CHANCE = 250
    fun pickpocket(player: Player, mark: Pickpockets): Item? =
        if (mark in PICKPOCKETED && RandomFunction.roll(PICKPOCKET_CHANCE) && canReceive(player)) Item(SUMMONS) else null

    /** A reward's summonses: one at most, and none to one who can't take a case. */
    @JvmStatic fun onePerPlayer(player: Player, loot: MutableList<Item>) {
        val keep = loot.firstOrNull { it.id == SUMMONS }?.takeIf { !refuse(player, SUMMONS) }
        loot.removeAll { it.id == SUMMONS && it !== keep }
    }

    /** A summons names a case not yet done, drawn when first read or shown to the clerk; the first is always the mugger's. */
    fun summoned(player: Player): CourtCase? {
        current(player)?.let { return it }
        if (!inInventory(player, SUMMONS)) return null
        val left = CASES.filter { !done(player, it) }
        // the first case is always the mugger's; then a second-batch case comes a quarter as often as a first-batch one (the
        // wiki: batch 1 "rare", batch 2 "very rare")
        val case = if (doneCount(player) == 0 && !done(player, CASES[0])) CASES[0]
            else left.flatMap { c -> List(if (c.batch == 1) 4 else 1) { c } }.randomOrNull() ?: return null
        setAttribute(player, CASE, case.id)
        CourtPeople.refresh(player)
        return case
    }

    /** The first case is the clerk's to give, with no summons needed. */
    fun starter(player: Player): Boolean {
        if (doneCount(player) > 0 || getAttribute(player, CASE, 0) != 0 || pendingReward(player) != null) return false
        setAttribute(player, CASE, 1)
        CourtPeople.refresh(player)
        return true
    }

    // ---- the verdict and the reward

    /** A won trial: the reward waits at the clerk; the documents and summons go. */
    fun won(player: Player, case: CourtCase) {
        setAttribute(player, REWARD, case.id)
        for (id in DOCUMENTS + SUMMONS) while (removeItem(player, id)) Unit
    }

    /** The clerk's reward for the last won case: its experience in the side's skill and its items. */
    fun collect(player: Player): Boolean {
        val case = pendingReward(player) ?: return false
        val side = side(player) ?: Side.DEFEND
        rewardXP(player, side.skill, case.xp)
        case.rewards.forEach { addItemOrDrop(player, it.id, it.amount) }
        setAttribute(player, DONE, getAttribute(player, DONE, 0) or (1 shl (case.id - 1)))
        setAttribute(player, COUNT, doneCount(player))
        setAttribute(player, LAST, platform.clock.GameClock.wallMillis())
        for (a in arrayOf(REWARD, CASE, SIDE, MATCHED, HEARD, FOUND)) removeAttribute(player, a)
        sendMessage(player, "You have completed ${case.title}.")
        CourtPeople.refresh(player)
        return true
    }

    /** The clerk's count rewards not yet given: 1 the wig (five cases), 2 the top (ten), 4 the gavel (all sixteen). */
    fun countReward(player: Player): Int {
        val n = doneCount(player); val given = getAttribute(player, GIVEN, 0)
        return when {
            n >= 16 && given and 4 == 0 -> 4
            n >= 10 && given and 2 == 0 -> 2
            n >= 5 && given and 1 == 0 -> 1
            else -> 0
        }
    }

    fun giveCountReward(player: Player, which: Int) {
        val item = when (which) { 1 -> WIG; 2 -> TOP; else -> GAVEL }
        addItemOrDrop(player, item)
        setAttribute(player, GIVEN, getAttribute(player, GIVEN, 0) or which)
    }

    /** Count rewards earned, not held anywhere: the clerk's lost and found. */
    fun lost(player: Player): List<Int> {
        val given = getAttribute(player, GIVEN, 0)
        val earned = listOfNotNull(WIG.takeIf { given and 1 != 0 }, TOP.takeIf { given and 2 != 0 }, GAVEL.takeIf { given and 4 != 0 },
            AFRO.takeIf { CASES.getOrNull(7)?.let { done(player, it) } == true })
        return earned.filter { hasAnItem(player, it, checkInactiveBank = true).container == null }
    }
}
