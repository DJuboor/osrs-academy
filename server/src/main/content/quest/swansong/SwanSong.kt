package content.quest.swansong

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - The dreadlocked "master crafter by the door" is 2733 (YoungMasterCrafter, at 2932,3286); 805 and 2732 give the
 *   "That's horrible" line.
 * - Sea troll anims: attack 3985, block 3986, death 3988, rise 3983. General: attack 3979, block 3980, death 3981.
 *   Wise Old Man knocked down: 3974 with gfx 663. Queen magic 3990, block 3992 (her melee 3991 and death 3993 come
 *   from the config). These are from the cache's skeleton groups, but which seq is which is a guess.
 * - Sea troll 65 and 87 stats (37 and 50, hp 50 and 75), General and skeleton-mage stats.
 * - Saradomin Strike 811/gfx 76; Water Wave projectile 162 and hit 163; teleport 714/308; ogre shaman 2417,
 *   Shaikahan 1173, Kalphite Queen 3835, Dad 1125; the Dad knock-back anim 284.
 * - Tiles:
 *   - Kathy's landings: 2367,3487 and 2356,3640.
 *   - Malignius drops you at 2343,3665.
 *   - Facing the Queen: 2349,3701; the Queen at 2347,3704; the coma Wise Old Man at 2345,3700.
 *   - The office Wise Old Man spawn at 2355,3680.
 *   - The crossing tiles 2344,3650 and 2344,3655.
 *   - None of these is checked for walkability.
 * - Fresh monkfish catch and burn rates are written as formulas (no source for the exact curve). Fishing xp 1 and
 *   cooking xp 10 come from the OSRS item page.
 */

/**
 * Swan Song (2006). Sea trolls are overrunning Herman Caranos's Piscatoris Fishing Colony, and his reading says only a
 * legendary adventurer can save it: the Wise Old Man of Draynor, who takes it on as his last quest, his swan song. The
 * player brings him runes, fights through a troll ambush at the Colony's tunnel, patches the west wall with iron sheets
 * from Franklin's press, fishes and cooks fresh monkfish for Arnold's empty stores, raises an army of skeletal magi
 * through Wizard Frumscone, the necromancer Malignius Mortifer and the Crafting Guild's pot-with-a-lid, and finally
 * kills the Sea Troll Queen after she fells the Wise Old Man. Herman opens the Colony and its monkfish to the player.
 *
 * Built by the content README's method for a quest with no 2004 script: dialogue is the OSRS wiki transcript, verbatim; steps
 * and varbits are the quest helper's checked against this cache (dump.npc/dump.loc multivar on varbit 2098, varp 723);
 * rewards are the 2009 wiki's. The quest's own varbit 2098 runs 0..200 with stages at 5, 15, 55, 65 and 95, so a stage
 * here is half of it rounded down ([VARBITS] maps back) and complete is 100. Varp 723's other bits are the cache's own
 * switches: Franklin's press (2099), the five wall patches (2100-2104), Arnold's fish (2105, which also hides the quest
 * fishing spot when he has all five), fresh monkfish caught (2106), fishing trolls raised (2107) and bones given
 * to Malignius (2108). They hold the quest's progress themselves, saved with the varp.
 */
@Initializable
class SwanSong : Quest(Quests.SWAN_SONG, 117, 116, 2, VARP, VARBIT, 0, 1, 200) {

    companion object {
        const val VARP = 723
        const val VARBIT = 2098
        const val VB_FRANKLIN = 2099  // 0 not asked, 1 asked, 2 logs in the firebox, 3 lit, 4 walls reported
        val VB_WALLS = intArrayOf(2100, 2101, 2102, 2103, 2104) // wall patches 14933-14937: 1 patched
        const val VB_ARNOLD = 2105    // 0 not asked, 1 asked, 1 + fish handed in, 6 done (quest spot 14939 hides)
        const val VB_FISH = 2106      // fresh monkfish caught (troll on the 1st, 3rd and 4th)
        const val VB_TROLLS = 2107    // fishing trolls raised so far
        const val VB_BONES = 2108     // bones given to Malignius

        // Stages (varbit 2098 through VARBITS)
        const val STARTED = 5         // fetch the Wise Old Man
        const val RUNES_ASKED = 7     // he wants 5 blood, 10 lava and 10 mist runes
        const val WOM_AT_COLONY = 15  // he waits outside the Colony
        const val READY = 20          // into the tunnel: the ambush
        const val TROLLS_BEATEN = 25  // eight sea trolls dead
        const val ENTERED = 27        // inside: find Herman
        const val JOBS = 35           // help Franklin and Arnold
        const val JOBS_DONE = 40      // tell Herman
        const val SEE_FRUMSCONE = 45  // ask Frumscone for an army
        const val DECLINED = 47       // walked away from Frumscone
        const val SEE_MALIGNIUS = 50  // the necromancer south of Falador
        const val BONES = 55          // 7 bones for Malignius
        const val SEE_CRAFTER = 60    // a container, from the Crafting Guild
        const val CRAFTER_TOLD = 65   // a pot with a lid
        const val HAVE_SEEDS = 70     // bone seeds: back to Herman
        const val SEEDS_GIVEN = 75    // Herman has the seeds: ready to fight?
        const val BATTLE = 80         // the battle cutscene
        const val QUEEN = 85          // kill the Sea Troll Queen
        const val QUEEN_DEAD = 90     // tell Herman
        const val COMPLETE = 100

        val VARBITS = mapOf(0 to 0, STARTED to 10, RUNES_ASKED to 15, WOM_AT_COLONY to 30, READY to 40, TROLLS_BEATEN to 50,
            ENTERED to 55, 30 to 60, 32 to 65, JOBS to 70, JOBS_DONE to 80, SEE_FRUMSCONE to 90, DECLINED to 95,
            SEE_MALIGNIUS to 100, BONES to 110, SEE_CRAFTER to 120, CRAFTER_TOLD to 130, HAVE_SEEDS to 140,
            SEEDS_GIVEN to 150, BATTLE to 160, QUEEN to 170, QUEEN_DEAD to 180, 95 to 190, COMPLETE to 200)

        const val FRESH_RAW = Items.FRESH_MONKFISH_7942
        const val FRESH_COOKED = Items.FRESH_MONKFISH_7943
        const val BURNT = Items.BURNT_MONKFISH_7948
        const val IRON_SHEET = Items.IRON_SHEET_7941
        const val BONE_SEEDS = Items.BONE_SEEDS_7950
        const val HERMANS_BOOK = Items.HERMANS_BOOK_7951
        const val AIRTIGHT_POT = Items.AIRTIGHT_POT_4436

        fun quest(player: Player): Quest = player.questRepository.getQuest(Quests.SWAN_SONG)
        fun stage(player: Player): Int = getQuestStage(player, Quests.SWAN_SONG)
        fun complete(player: Player) = stage(player) >= COMPLETE
        fun setStage(player: Player, stage: Int) = setQuestStage(player, Quests.SWAN_SONG, stage)
        fun sync(player: Player) = quest(player).updateVarps(player)

        fun vb(player: Player, id: Int) = getVarbit(player, id)
        fun setVb(player: Player, id: Int, value: Int) = setVarbit(player, id, value, true)
        fun wallsPatched(player: Player) = VB_WALLS.count { vb(player, it) == 1 }
        fun franklinDone(player: Player) = vb(player, VB_FRANKLIN) >= 4
        fun arnoldDone(player: Player) = vb(player, VB_ARNOLD) >= 6

        fun mayFishMonkfish(player: Player) = complete(player)

        /** The Colony's tunnel (14922): the quest's own stages first, else the soft gate exactly as before the quest existed. */
        @JvmStatic
        fun mayUseHole(player: Player, hole: Scenery): Boolean {
            val at = stage(player)
            if (at in READY until COMPLETE) {
                if (at == READY && hole.location.y < 3653) SwanSongScenes.ambushAfterCrawl(player)
                if (at in BATTLE..QUEEN && hole.location.y < 3653) runTask(player, 7) { SwanSongDialogues.battleAgain(player) }
                return true
            }
            if (at == WOM_AT_COLONY && hole.location.y < 3653) {
                SwanSongDialogues.talkWomAtColony(player) // he asks whether you are ready before the tunnel
                return false
            }
            return hasRequirement(player, Quests.SWAN_SONG)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = stage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Herman Caranos?? outside the", ln++)
            line(player, "!!Piscatoris Fishing Colony??, north of the Gnome Stronghold.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "!!100 Quest Points??", ln++, player.questRepository.points >= 100)
            line(player, "!!One Small Favour??", ln++, isQuestComplete(player, Quests.ONE_SMALL_FAVOUR))
            line(player, "!!Garden of Tranquillity??", ln++, isQuestComplete(player, Quests.GARDEN_OF_TRANQUILITY))
            for ((skill, level) in REQUIRED_SKILLS) {
                line(player, "!!Level $level ${Skills.SKILL_NAME[skill]}??", ln++, getStatLevel(player, skill) >= level)
            }
            line(player, "and to be able to defeat a !!level 170 Sea Troll Queen??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Sea trolls are attacking Herman Caranos's Fishing Colony, and he", ln++, at > STARTED)
        line(player, "wants a famous adventurer to save it.", ln++, at > STARTED)
        if (at in STARTED..RUNES_ASKED) line(player, "I should fetch the !!Wise Old Man?? from !!Draynor Village??.", ln++)
        if (at == RUNES_ASKED) line(player, "He needs !!5 Blood runes??, !!10 Lava runes?? and !!10 Mist runes??.", ln++)
        if (at >= WOM_AT_COLONY) line(player, "The Wise Old Man agreed: this will be his swan song.", ln++, true)
        if (at in WOM_AT_COLONY..READY) line(player, "He is waiting for me outside the !!Colony??. I should be armed.", ln++)
        if (at >= TROLLS_BEATEN) line(player, "We fought off a troll ambush at the Colony's tunnel.", ln++, true)
        if (at in TROLLS_BEATEN..ENTERED) line(player, "I should tell !!Herman?? the Wise Old Man is here. His office is in the east.", ln++)
        if (at >= JOBS) line(player, "Herman wanted me to help out around the Colony.", ln++, at >= JOBS_DONE)
        if (at == JOBS) {
            val walls = wallsPatched(player)
            if (franklinDone(player)) line(player, "I patched the west wall for Franklin.", ln++, true)
            else if (vb(player, VB_FRANKLIN) == 0) line(player, "!!Franklin?? by the gate wants a hand with something.", ln++)
            else {
                line(player, "Franklin needs !!5 iron sheets?? hammered onto the !!west wall??.", ln++)
                if (vb(player, VB_FRANKLIN) < 3) line(player, "I must fill the !!press's firebox?? with logs and light it.", ln++)
                if (walls > 0) line(player, "I have patched $walls of the 5 broken sections.", ln++)
            }
            if (arnoldDone(player)) line(player, "I gave Arnold five fresh monkfish.", ln++, true)
            else if (vb(player, VB_ARNOLD) == 0) line(player, "!!Arnold?? the storemaster wants an extra pair of hands.", ln++)
            else line(player, "Arnold wants !!${6 - vb(player, VB_ARNOLD)} cooked fresh monkfish?? from the north-west corner.", ln++)
        }
        if (at == JOBS_DONE) line(player, "I should tell !!Herman?? I have helped Franklin and Arnold.", ln++)
        if (at >= SEE_FRUMSCONE) line(player, "To beat the trolls once and for all, the Colony needs an army.", ln++, true)
        if (at in SEE_FRUMSCONE..DECLINED) line(player, "I should ask !!Wizard Frumscone?? in the Wizards' Guild in !!Yanille??.", ln++)
        if (at >= SEE_MALIGNIUS) line(player, "Frumscone sent me to a necromancer.", ln++, true)
        if (at == SEE_MALIGNIUS) line(player, "I should find !!Malignius Mortifer?? south of !!Falador??.", ln++)
        if (at == BONES) line(player, "Malignius needs !!${7 - vb(player, VB_BONES)} more bones??.", ln++)
        if (at in SEE_CRAFTER..CRAFTER_TOLD) line(player, "I need a container for bone seeds. The !!Crafting Guild's?? master crafters may know.", ln++)
        if (at == CRAFTER_TOLD) line(player, "A !!pot with a lid?? will do: I should take one to !!Malignius??.", ln++)
        if (at >= HAVE_SEEDS) line(player, "Malignius sealed an army of skeletal magi into bone seeds.", ln++, true)
        if (at in HAVE_SEEDS..SEEDS_GIVEN) line(player, "I should take the army to !!Herman?? and get ready to fight.", ln++)
        if (at in BATTLE..QUEEN) line(player, "The !!Sea Troll Queen?? felled the Wise Old Man. I must kill her!", ln++)
        if (at >= QUEEN_DEAD) line(player, "I killed the Sea Troll Queen.", ln++, true)
        if (at in QUEEN_DEAD until COMPLETE) line(player, "I should see !!Herman?? in his office about that reward.", ln++)
        if (at >= COMPLETE) {
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!</col>", ln++)
            line(player, "I may fish monkfish at the Colony, and Malignius will fill", ln++)
            line(player, "another airtight pot with bone seeds for me.", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Swan Song!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.MONKFISH_7946, 240)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "15,000 Magic XP", ln++)
        drawReward(player, "10,000 Prayer XP", ln++)
        drawReward(player, "10,000 Fishing XP", ln++)
        drawReward(player, "25,000 coins", ln++)
        drawReward(player, "Monkfish fishing in the Colony", ln++)
        rewardXP(player, Skills.MAGIC, 15000.0)
        rewardXP(player, Skills.PRAYER, 10000.0)
        rewardXP(player, Skills.FISHING, 10000.0)
        updateVarps(player)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
        updateVarps(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest list reads varbit 2098, and so do the cache's switched people (Herman/the Wise Old Man at the gate, in
     *  the office and in Draynor, Kathy's boat, the colonists) and the Saradomin staff on the Wise Old Man's wall. */
    override fun updateVarps(player: Player) {
        val at = stage(player)
        setVarbit(player, VARBIT, VARBITS[at] ?: (at * 2), true)
        if (at >= COMPLETE) {
            setVb(player, VB_FRANKLIN, 4)
            for (wall in VB_WALLS) setVb(player, wall, 1)
            setVb(player, VB_ARNOLD, 6)
        }
    }

    override fun newInstance(`object`: Any?): Quest = this
}

val REQUIRED_SKILLS = listOf(Skills.MAGIC to 66, Skills.COOKING to 62, Skills.FISHING to 62, Skills.SMITHING to 45,
    Skills.FIREMAKING to 42, Skills.CRAFTING to 40)
