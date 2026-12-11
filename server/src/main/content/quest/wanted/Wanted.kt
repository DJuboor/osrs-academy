package content.quest.wanted

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Varbit 1051 for the quest list (OSRS's WANTED_MAIN; Wanted! predates the 2007 base, so it should match the 530
 *   cache, but this is not verified).
 * - Clue items:
 *   - Cream hat 662 ("Hat"; which of 656-665 is cream is unconfirmed).
 *   - Fremennik cloak 3765 (assumed green).
 *   - Toy horsey 2524 (assumed black).
 *   - Blue cape 1021.
 * - Animations and graphics are the OSRS gameval ids, assumed equal for 2006 content:
 *   - scan anim 2721 / gfx 454; Solus teleport gfx 455;
 *   - teleport-other 1818 / 343 / 342;
 *   - Flames of Zamorak 811 + 78;
 *   - Ice Barrage 1979 + 369;
 *   - stun 80 / anim 848.
 * - Tiles:
 *   - Canifis zone widened to 3470-3500 x 3465-3510;
 *   - Musa Point zone 2905-2930 x 3150-3170 (the helper's zone has a typo);
 *   - Camelot 2757,3477;
 *   - "outside Falador Castle" taken as the Saradomin respawn tile 2971,3340;
 *   - Lord Daquarius facing direction 6.
 * - Solus's combat stats (att 30, str 12, def 15, 40 HP, speed 3, anim 422) and the summoned knight's (copied from
 *   178).
 * - White Knight kill: -1 per kill (the size of the drop is not in any local source).
 */

/**
 * Wanted! (2006): Sir Tiffy's loophole makes the player a deputy White Knight, Sir Amik sends them after the murder-mage
 * Solus Dellagar, and the Temple Knights' Commorb and their operative Savant track him from Lord Daquarius and the
 * Zamorakian mage in Varrock across seven places to the rune essence mine, where he falls. The White Knight armoury
 * (Sir Vyvin, by Black Knight kills) opens on completion.
 *
 * There is no 2004 script (the quest postdates LostCity). Dialogue is the OSRS transcript, verbatim, played by
 * [WantedTalk] from [WantedScript]; the steps and stage numbers are the quest's own (varbit 1051, as the OSRS quest
 * helper keys on them: 1 started ... 10 Solus defeated, 11 complete); ids are this cache's, by name and place.
 */
@Initializable
class Wanted : Quest(Quests.WANTED, 130, 129, 1, 0, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARBIT = 1051
        const val VARBIT_COMPLETE = 11

        const val STARTED = 1        // agreed to Tiffy's plan: ask him about it
        const val PLAN = 3           // heard the plan: tell Sir Amik and decline the squireship
        const val DECLINED = 4       // declined: back to Tiffy
        const val CRISIS = 5         // Tiffy has a crisis: back to Amik
        const val DEPUTISED = 6      // Amik deputised the player: Tiffy has the mission details
        const val NEED_ORB = 7       // Tiffy offers the Commorb
        const val INVESTIGATE = 8    // Commorb in hand: Savant, Lord Daquarius, the Zamorakian mage
        const val HUNT = 9           // the hunt across the world
        const val DEFEATED = 10      // Solus is dead: his hat to Sir Amik
        const val COMPLETE = 100

        const val ATTR_SQUIRE = "/save:wanted:squire"        // took Amik's squireship (the joke option)
        const val ATTR_INTEL = "/save:wanted:intel"          // Savant gave the assignment
        const val ATTR_DAQ = "/save:wanted:daq"              // 1 spoken to Daquarius, 2 a Black Knight killed before him
        const val ATTR_DAQ_DONE = "/save:wanted:daq-done"    // Daquarius told about the fur
        const val ATTR_MAGE = "/save:wanted:mage"            // the mage asked for 20 essence
        const val ATTR_ESS = "/save:wanted:essence"          // the essence given: 1436 or 7936
        const val ATTR_CALLED = "/save:wanted:called"        // Savant called on the way to Canifis
        const val ATTR_SCANS = "/save:wanted:scans"          // scans that found Solus, 0..6
        const val ATTR_CLUE = "/save:wanted:clue"            // the last clue's [Clue] ordinal
        const val ATTR_TARGET = "/save:wanted:target"        // where Solus is now: a [Place] ordinal (the guide reads it)
        const val ATTR_USED = "/save:wanted:used"            // the random places already visited, a bit per Place
        const val ATTR_KILLS = "/save:wanted:bk-kills"       // White Knight reputation: Black Knights killed

        const val COMMORB = Items.COMMORB_6635
        const val HAT = Items.SOLUSS_HAT_6636
        val INITIATE = intArrayOf(Items.INITIATE_SALLET_5574, Items.INITIATE_HAUBERK_5575, Items.INITIATE_CUISSE_5576)

        val CASTLE = ZoneBorders(2954, 3327, 2998, 3353)
        val BLACK_KNIGHTS_BASE = ZoneBorders(2889, 9671, 2934, 9713)

        fun stage(player: Player) = getQuestStage(player, Quests.WANTED)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.WANTED, stage) }
        fun scans(player: Player) = getAttribute(player, ATTR_SCANS, 0)

        /** Ranks by Black Knights killed: Novice 100 ... Master 1300 (the OSRS table). */
        val RANKS = listOf(0 to "Unrated", 100 to "Novice", 200 to "Peon", 300 to "Page", 500 to "Noble", 800 to "Adept", 1300 to "Master")
        fun kills(player: Player) = getAttribute(player, ATTR_KILLS, 0)
        fun rank(player: Player): Int = RANKS.indexOfLast { kills(player) >= it.first }
        fun rankName(player: Player) = RANKS[rank(player)].second

        /** The armoury is open to anyone who finished the quest. */
        fun armouryOpen(player: Player) = isQuestComplete(player, Quests.WANTED)

        // the one-line hooks in the inherited dialogues
        @JvmStatic fun answerTiffy(player: Player, npc: NPC?): Boolean = WantedRules.tiffy(player, npc)
        @JvmStatic fun answerAmik(player: Player, npc: NPC?): Boolean = WantedRules.amik(player, npc)
        @JvmStatic fun answerMage(player: Player, npc: NPC?): Boolean = WantedRules.mage(player, npc)
        @JvmStatic fun answerVyvin(player: Player, npc: NPC?): Boolean = WantedArmoury.talk(player, npc)
        @JvmStatic fun canStart(player: Player): Boolean = stage(player) == 0 && QuestRepositoryAccess.meets(player)
    }

    /** The journal: not in any local source (OSRS's is unpublished); written from the steps, in the journal's voice. */
    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val st = stage(player)
        if (st == 0) {
            line(player, "I can start this quest by speaking to !!Sir Tiffy Cashien?? in", ln++)
            line(player, "!!Falador Park??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "!!32 Quest Points??", ln++, player.questRepository.points >= 32)
            line(player, "To have completed !!Recruitment Drive??", ln++, isQuestComplete(player, Quests.RECRUITMENT_DRIVE))
            line(player, "To have completed !!The Lost Tribe??", ln++, isQuestComplete(player, Quests.THE_LOST_TRIBE))
            line(player, "To have completed !!Priest in Peril??", ln++, isQuestComplete(player, Quests.PRIEST_IN_PERIL))
            line(player, "To be able to defeat a !!level 32 Black Knight??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Sir Tiffy told me the Temple Knights can only take White", ln++, st >= PLAN)
        line(player, "Knights, but he has found a loophole in the White Knight charter.", ln++, st >= PLAN)
        if (st < PLAN) line(player, "I should ask !!Sir Tiffy?? in !!Falador Park?? about his plan.", ln++)
        ln++
        if (st >= PLAN) {
            line(player, "I am to tell !!Sir Amik Varze?? I have left the Temple Knights,", ln++, st >= DECLINED)
            line(player, "decline to be his squire, and ask to be deputised instead.", ln++, st >= DECLINED)
            if (st == PLAN && getAttribute(player, ATTR_SQUIRE, false))
                line(player, "Oops: I became his !!squire??. !!Sir Tiffy?? may know how to undo it.", ln++)
            ln++
        }
        if (st >= DECLINED) {
            line(player, "Sir Amik says only a crisis lets him deputise me.", ln++, st >= CRISIS)
            if (st == DECLINED) line(player, "I should report back to !!Sir Tiffy?? in !!Falador Park??.", ln++)
            ln++
        }
        if (st >= CRISIS) {
            line(player, "Sir Tiffy has found a crisis: I should tell !!Sir Amik??.", ln++, st >= DEPUTISED)
            ln++
        }
        if (st >= DEPUTISED) {
            line(player, "Sir Amik deputised me to hunt the murder-mage Solus Dellagar.", ln++, st >= NEED_ORB)
            if (st == DEPUTISED) line(player, "!!Sir Tiffy?? will want to hear about it.", ln++)
            ln++
        }
        if (st >= NEED_ORB) {
            line(player, "Sir Tiffy will sell me a !!Commorb?? for !!10,000 coins??, or make one", ln++, st >= INVESTIGATE)
            line(player, "from a !!law rune??, an !!enchanted gem?? and !!molten glass??.", ln++, st >= INVESTIGATE)
            ln++
        }
        if (st >= INVESTIGATE) {
            val intel = getAttribute(player, ATTR_INTEL, false)
            line(player, "I should !!contact?? Savant on my Commorb for my assignment.", ln++, intel)
            if (intel) {
                val daqDone = getAttribute(player, ATTR_DAQ_DONE, false)
                line(player, "I am to question !!Lord Daquarius?? in the Black Knights' base", ln++, daqDone)
                line(player, "in !!Taverley Dungeon??.", ln++, daqDone)
                if (!daqDone && getAttribute(player, ATTR_DAQ, 0) >= 1)
                    line(player, "Savant suggests I kill one of his !!Black Knights?? in front of him.", ln++)
                if (daqDone) {
                    line(player, "He told me Solus is somewhere with a lot of fur, not bear fur.", ln++, true)
                    line(player, "Next, the !!Zamorakian mage?? in the !!Varrock?? chaos temple.", ln++, st >= HUNT)
                    if (st == INVESTIGATE && getAttribute(player, ATTR_MAGE, false))
                        line(player, "He wants !!20 rune essence?? or !!20 pure essence?? for what he knows.", ln++)
                }
            }
            ln++
        }
        if (st >= HUNT) {
            line(player, "Solus went east: fur and east means !!Canifis??.", ln++, scans(player) > 0)
            if (scans(player) > 0) {
                line(player, "I have found Solus ${scans(player)} time${if (scans(player) == 1) "" else "s"}; each time he escaped and left", ln++, st >= DEFEATED)
                line(player, "something behind.", ln++, st >= DEFEATED)
                if (st == HUNT) {
                    val clue = Clue.values().getOrNull(getAttribute(player, ATTR_CLUE, -1))
                    if (clue != null) line(player, "The last clue was !!${clue.journal}??: I should scan for him there.", ln++)
                }
            }
            ln++
        }
        if (st >= DEFEATED) {
            line(player, "I defeated Solus in the rune essence mine.", ln++, st >= COMPLETE)
            if (st == DEFEATED) line(player, "I should take !!Solus's hat?? to !!Sir Amik Varze??.", ln++)
            ln++
        }
        if (st >= COMPLETE) {
            line(player, "!!QUEST COMPLETE!", ln++)
            ln++
            line(player, "White Knight rank: !!${rankName(player)}?? (${kills(player)} Black Knights killed).", ln++)
            val next = RANKS.getOrNull(rank(player) + 1)
            if (next != null) line(player, "${next.first - kills(player)} more kills for !!${next.second}??.", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Wanted! Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, HAT, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "5,000 Slayer XP", ln++)
        drawReward(player, "Access to the White Knight", ln++)
        drawReward(player, "armoury", ln++)
        rewardXP(player, Skills.SLAYER, 5000.0)
        for (a in listOf(ATTR_SQUIRE, ATTR_INTEL, ATTR_DAQ, ATTR_DAQ_DONE, ATTR_MAGE, ATTR_CALLED, ATTR_USED)) removeAttribute(player, a)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = QuestRepositoryAccess.meets(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val st = stage(player)
        setVarbit(player, VARBIT, if (st >= COMPLETE) VARBIT_COMPLETE else st, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

/** Wanted!'s own requirements: 32 quest points, Recruitment Drive, The Lost Tribe, Priest in Peril (the 2009 list). */
object QuestRepositoryAccess {
    fun meets(player: Player) = player.questRepository.points >= 32 &&
            isQuestComplete(player, Quests.RECRUITMENT_DRIVE) && isQuestComplete(player, Quests.THE_LOST_TRIBE) &&
            isQuestComplete(player, Quests.PRIEST_IN_PERIL)
}

/**
 * The places Solus is hunted through. The first (Canifis), third (Champions' Guild), fifth (Dorgesh-Kaan mine) and the
 * last (the essence mine) are fixed; the second, fourth and sixth are drawn from the fifteen others, never twice.
 * Borders are the OSRS quest helper's zones, widened where its zone is a single room's floor.
 */
enum class Place(val borders: List<ZoneBorders>, val tile: IntArray, val label: String) {
    CANIFIS(listOf(ZoneBorders(3470, 3465, 3500, 3510)), intArrayOf(3485, 3481, 0), "Canifis"),
    CHAMPIONS_GUILD(listOf(ZoneBorders(3188, 3352, 3194, 3362)), intArrayOf(3191, 3357, 0), "inside the Champions' Guild"),
    DORGESH_KAAN_MINE(listOf(ZoneBorders(3310, 9600, 3327, 9656)), intArrayOf(3317, 9612, 0), "the mines before Dorgesh-Kaan"),
    ESSENCE_MINE(listOf(ZoneBorders(2880, 4800, 2943, 4863)), intArrayOf(3253, 3401, 0), "the rune essence mine"),
    MUSA_POINT(listOf(ZoneBorders(2905, 3150, 2930, 3170)), intArrayOf(2916, 3160, 0), "Musa Point's banana plantation"),
    DRAYNOR_MARKET(listOf(ZoneBorders(3077, 3246, 3085, 3254)), intArrayOf(3082, 3249, 0), "Draynor Village market"),
    GOBLIN_VILLAGE(listOf(ZoneBorders(2947, 3499, 2967, 3516)), intArrayOf(2956, 3506, 0), "the Goblin Village"),
    ARDOUGNE_MARKET(listOf(ZoneBorders(2655, 3301, 2668, 3313)), intArrayOf(2662, 3305, 0), "Ardougne market"),
    GRAND_TREE(listOf(ZoneBorders(2463, 3493, 2469, 3499)), intArrayOf(2465, 3496, 0), "the Grand Tree, by King Narnode"),
    SCORPIUS_SHRINE(listOf(ZoneBorders(2461, 3225, 2470, 3231)), intArrayOf(2465, 3227, 0), "the Shrine of Scorpius"),
    ALI_MORRISANE(listOf(ZoneBorders(3300, 3209, 3306, 3216)), intArrayOf(3304, 3211, 0), "Ali Morrisane's stall in Al Kharid"),
    WIZARDS_TOWER(listOf(ZoneBorders(3104, 3155, 3114, 3166)), intArrayOf(3109, 3164, 0), "the Wizards' Tower ground floor"),
    BRIMHAVEN_PUB(listOf(ZoneBorders(2791, 3154, 2800, 3170)), intArrayOf(2795, 3162, 0), "the Brimhaven pub"),
    CASTLE_WARS(listOf(ZoneBorders(2435, 3081, 2447, 3099)), intArrayOf(2441, 3090, 0), "Castle Wars"),
    RELLEKKA(listOf(ZoneBorders(2654, 3650, 2664, 3665)), intArrayOf(2660, 3657, 0), "Rellekka"),
    MCGRUBORS_WOOD(listOf(ZoneBorders(2624, 3470, 2654, 3502), ZoneBorders(2662, 3484, 2677, 3504)), intArrayOf(2640, 3486, 0), "McGrubor's Wood"),
    SLAYER_TOWER(listOf(ZoneBorders(3405, 3534, 3453, 3580)), intArrayOf(3428, 3537, 0), "the Slayer Tower"),
    YANILLE_PUB(listOf(ZoneBorders(2548, 3077, 2557, 3082)), intArrayOf(2551, 3081, 0), "the Dragon Inn in Yanille"),
    LUMBRIDGE_SWAMP_CAVES(listOf(ZoneBorders(3216, 9540, 3239, 9555)), intArrayOf(3221, 9550, 0), "the far end of the Lumbridge Swamp Caves");

    fun contains(player: Player) = borders.any { it.insideBorder(player) }

    companion object {
        val RANDOM = values().filter { it.ordinal >= MUSA_POINT.ordinal }
    }
}

/** What Savant pulls out of Solus's teleports: the transcript's name for it ("If the item is ..."), the item, the place. */
enum class Clue(val key: String, val item: Int, val place: Place, val journal: String) {
    GREENMANS_ALE("Greenman's ale", Items.GREENMANS_ALE_1909, Place.YANILLE_PUB, "a Greenman's ale"),
    WIZARD_HAT("Wizard hat", Items.WIZARD_HAT_579, Place.WIZARDS_TOWER, "a blue wizard hat"),
    EAR_MUFFS("Ear muffs", Items.EARMUFFS_4166, Place.SLAYER_TOWER, "ear muffs"),
    GOBLIN_ARMOUR("Goblin armour", Items.GOBLIN_MAIL_288, Place.GOBLIN_VILLAGE, "goblin armour"),
    FAKE_BEARD("Fake beard", Items.FAKE_BEARD_4593, Place.ALI_MORRISANE, "a fake beard"),
    BEAR_FUR("Bear fur", Items.BEAR_FUR_948, Place.ARDOUGNE_MARKET, "fur"),
    EYE_PATCH("Eye patch", Items.EYE_PATCH_1025, Place.BRIMHAVEN_PUB, "an eye patch"),
    CREAM_HAT("Wizard's hat (Cream)", 662, Place.GRAND_TREE, "a cream hat"),
    CASTLE_WARS_TICKET("Castle wars ticket", Items.CASTLE_WARS_TICKET_4067, Place.CASTLE_WARS, "a Castle wars ticket"),
    FREMENNIK_CLOAK("Fremennik cloak", Items.FREMENNIK_CLOAK_3765, Place.RELLEKKA, "a Fremennik cloak"),
    TOY_HORSEY("Toy horsey", Items.TOY_HORSEY_2524, Place.DRAYNOR_MARKET, "a toy horsey"),
    GIANT_FROG_LEGS("Giant frog legs", Items.GIANT_FROG_LEGS_4517, Place.LUMBRIDGE_SWAMP_CAVES, "giant frog legs"),
    UNHOLY_SYMBOL("Unholy symbol", Items.UNHOLY_SYMBOL_1724, Place.SCORPIUS_SHRINE, "an unholy symbol"),
    RED_VINE_WORM("Red Vine Worm", Items.RED_VINE_WORM_25, Place.MCGRUBORS_WOOD, "a red vine worm"),
    BANANA("Banana", Items.BANANA_1963, Place.MUSA_POINT, "a banana"),
    CAKE("Cake", Items.CAKE_1891, Place.ARDOUGNE_MARKET, "a cake"),
    BLUE_CAPE("a blue cape", Items.CAPE_1021, Place.CHAMPIONS_GUILD, "a blue cape"),
    BONE_SPEAR("a bone spear", Items.BONE_SPEAR_5016, Place.DORGESH_KAAN_MINE, "a bone spear"),
    ESSENCE("rune essence", Items.PURE_ESSENCE_7937, Place.ESSENCE_MINE, "noted essence");

    companion object {
        /** The clues Savant can draw at random (the Canifis scan's list, and the cake that also points to Ardougne). */
        val RANDOM = values().filter { it.ordinal <= CAKE.ordinal }
        fun byKey(key: String) = values().firstOrNull { it.key.equals(key, true) }
    }
}
