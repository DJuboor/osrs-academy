package content.quest.myarm

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Completion config value 320 (helper's last value is 310).
 * - Kitchen My Arm wrapper 4950, Ardougne 4953, Brimhaven 4955, village 4956, Barnaby-on-deck 4961->4962 (varbit
 *   2798), dwarf's leg 4970->4969 (varbit 2796), soil patch 18867 (varbit 2799) child values: read from the cache,
 *   not guessed. Patch value meanings beyond the cache's child objects (6 raked, 7 composted, 8 planted, 10
 *   diseased, 12 growing, 14 grown) are mine.
 * - Cutscene tiles: adventurer's pot (2847,10058,1), the ship's deck (1888,4870,1 in region 7500), the jungle My Arm
 *   smashes, the dwarf's path: placed by eye from the walkthrough. Lead cutscene's Troll Generals' cave tiles (plane
 *   2 of region 11421) approximate.
 * - Bucket spawn (2864,3587,0) and the dung pile (trough + (1,2)).
 * - Anim 422 for the broodoo victim's and Jagbakoba's hits, 860 for Murcaily crying, 830 dig, 1157 knockback (as
 *   TrollCave).
 * - Murcaily's favour: attribute `/save:tbwcu:favour`, read as 100 while the Cleanup minigame is unbuilt; 60 is
 *   spent only once that attribute exists.
 */

/**
 * My Arm's Big Adventure (2006): Burntmeat's assistant My Arm wants to grow goutweed. A goutweedy lump from the
 * Death Plateau cooking pot, a soil patch on the Stronghold roof treated with Ugthanki dung and supercompost, a boat
 * to Karamja with a troll who sinks, Murcaily's hardy gout tubers (and My Arm's Rumble in da Jungle), then the planting
 * on the roof, a drunken dwarf, a baby roc and its mother. Burntmeat pays in burnt meat; My Arm pays in herb lore and a
 * disease-free herb patch.
 *
 * Built by the content README's method for a quest with no 2004 script: dialogue is the OSRS wiki transcript verbatim
 * (`archive/online/osrs/transcripts-quests`), steps and varbits are the OSRS quest helper's, ids are the 530 cache's
 * (its NPC and object morphs read straight from the cache: varbit 2790 shows My Arm in the kitchen at 20-70, on
 * Ardougne dock at 150 and 220, Brimhaven at 160 and the village at 170-210; varbit 2799 is the roof soil patch).
 * Internal stages are the quest's config value divided by five, so journal, code and guide share one numbering.
 */
@Initializable
class MyArmsBigAdventure : Quest(Quests.MY_ARMS_BIG_ADVENTURE, 94, 93, 1, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 905
        const val VARBIT = 2790            // MYARM: the quest's config value
        const val VARBIT_COMPLETE = 320    // guessed: one step past the helper's last value (310)
        const val VB_DUNG = 2791           // buckets of Ugthanki dung dug into the roof patch (0-3)
        const val VB_SUPERCOMPOST = 2792   // buckets of supercompost dug in (0-7)
        const val VB_TUBERS = 2794         // My Arm holds the hardy gout tubers
        const val VB_RAKEJOKE = 2795       // My Arm has already broken the rake once
        const val VB_DWARFJOKE = 2796      // the drunken dwarf's leg lies on the roof (npc 4970 -> 4969)
        const val VB_FIRSTROC = 2797       // the baby roc is dead
        const val VB_BARNABY = 2798        // Captain Barnaby stands on his ship's deck (npc 4961 -> 4962)
        const val VB_PATCH = 2799          // My Arm's roof patch, object 18867 (see Patch below)

        // Stages: the config value / 5
        const val STARTED = 2              // 10. Burntmeat's story has begun
        const val HEARD_STORY = 4          // 20. the cooked adventurer's story is told; My Arm is in the kitchen
        const val AGREED = 8               // 40. agreed to lend My Arm a hand
        const val FETCH_LUMP = 12          // 60. My Arm wants the goutweedy lump from the Death Plateau pot
        const val GAVE_LUMP = 14           // 70. My Arm ate the lump and leads the way to the roof
        const val ON_ROOF = 16             // 80. on the roof: talk to My Arm
        const val GOT_MANUAL = 18          // 90. read Farmer Gricoller's Farming Manual
        const val READ_MANUAL = 20         // 100. tell My Arm what the manual says
        const val TREAT_PATCH = 22         // 110. 3 Ugthanki dung and 7 supercompost into the soil patch
        const val PATCH_TREATED = 24       // 120. the patch is ready: talk to My Arm
        const val AT_ARDOUGNE = 30         // 150. on Ardougne dock: ask Captain Barnaby
        const val SAILED = 32              // 160. the crossing
        const val AT_VILLAGE = 34          // 170. find My Arm outside Tai Bwo Wannai
        const val SEE_MURCAILY = 36        // 180. ask Murcaily for a hardy gout tuber
        const val MURCAILY_WAITING = 38    // 190. Murcaily wanted more favour or a free inventory slot
        const val GOT_TUBERS = 42          // 210. talk to My Arm with the tubers
        const val BACK_TO_ROOF = 44        // 220. meet My Arm at the roof patch, ready to fight
        const val GROWING = 48             // 240. hand My Arm the farming tools
        const val BABY_ROC = 50            // 250. kill the baby roc
        const val GIANT_ROC = 52           // 260. kill the giant roc
        const val HARVEST = 54             // 270. give My Arm a spade
        const val SEE_BURNTMEAT = 58       // 290. tell Burntmeat
        const val GOT_MEAT = 62            // 310. tell My Arm about the reward
        const val COMPLETE = 100

        /** Varbit 2799's values: the child objects of 18867 at each value (read from the cache). */
        object Patch {
            const val SOIL = 0             // 18845, My Arm's failed soil
            const val TREATED = 1          // 18846
            const val WEEDS_3 = 2          // 18847
            const val WEEDS_2 = 3          // 18848
            const val WEEDS_1 = 4          // 18849
            const val RAKED = 6            // 18850, new farming patch
            const val COMPOSTED = 7        // 18850
            const val PLANTED = 8          // 18851, hardy goutweed
            const val DISEASED = 10        // 18852
            const val GROWING = 12         // 18854
            const val GROWN = 14           // 18855, Pick
        }

        /** Favour in Tai Bwo Wannai, kept by the Cleanup minigame. That minigame is not built yet (board item
         *  m-tai-bwo-wannai-cleanup): until it writes this attribute, an account reads as having the favour. */
        const val ATTR_FAVOUR = "/save:tbwcu:favour"
        const val FAVOUR_NEEDED = 60
        fun favour(player: Player): Int = content.minigame.tbwcleanup.TbwCleanup.myArmFavour(player) // academy: the Cleanup keeps favour now
        fun spendFavour(player: Player) {
            content.minigame.tbwcleanup.TbwCleanup.myArmSpend(player, FAVOUR_NEEDED) // academy: the Cleanup keeps favour now
        }

        const val ATTR_COMPOSTED = "/save:myarm:composted" // super/ultracompost given to My Arm's patch
        const val ATTR_CURED = "/save:myarm:cured"

        val KITCHEN_DOOR = Location(2839, 3690, 0)
        val ROOF = ZoneBorders(2822, 3665, 2838, 3701, 0)
        val ROOF_LANDING = Location(2829, 3678, 0)          // under the Troll ladder's top (18833 at 2828,3677)
        val ARDOUGNE_DOCK = Location(2683, 3272, 0)
        val BRIMHAVEN_DOCK = Location(2772, 3225, 0)
        val PATCH_LOC = Location(2830, 3695, 0)             // object 18867
        val MY_ARM_ROOF = Location(2829, 3697, 0)

        // NPCs. My Arm 4947 is the cache's talking My Arm; 4950/4953/4955/4956 are varbit 2790 wrappers for him.
        const val MY_ARM = 4947
        const val MY_ARM_KITCHEN = 4950
        const val MY_ARM_ARDOUGNE = 4953
        const val MY_ARM_BRIMHAVEN = 4955
        const val MY_ARM_VILLAGE = 4956
        val MY_ARMS = intArrayOf(MY_ARM, MY_ARM_KITCHEN, MY_ARM_ARDOUGNE, MY_ARM_BRIMHAVEN, MY_ARM_VILLAGE)
        const val BURNTMEAT = 1151
        const val ADVENTURER = 4960        // the man in Burntmeat's pot
        const val BARNABY_SHIP = 4961      // wrapper: Captain Barnaby 4962 while varbit 2798 is 1
        const val BARNABY_QUEST = 4962
        const val MURCAILY = 2529
        const val MURCAILY_NOSTICKS = 2530
        const val JAGBAKOBA = 4964
        const val QUTIEDOLL = 2576
        const val BROODOO_VICTIM = 2499
        const val DRUNKEN_DWARF = 956
        const val TROLL_CHILD = 4968
        const val BABY_ROC_NPC = 4971
        const val GIANT_ROC_NPC = 4972
        const val ROC_SHADOW = 4973
        const val LEPRECHAUN = 4965

        // Objects
        const val COOKING_POT = 3662       // Death Plateau
        const val FAKE_PATCH = 18867
        const val TROUGH_A = 6255          // Pollnivneach, by Ali the Camel Man's camels
        const val TROUGH_B = 6256
        const val DUNG = 6257

        // Music
        const val MUSIC_JOURNEY = 203      // My Arm's Journey
        const val MUSIC_ROC = 204          // Roc and Roll

        fun stage(player: Player) = getQuestStage(player, Quests.MY_ARMS_BIG_ADVENTURE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MY_ARMS_BIG_ADVENTURE, stage) }
        fun patch(player: Player) = getVarbit(player, VB_PATCH)
        fun setPatch(player: Player, value: Int) = setVarbit(player, VB_PATCH, value, true)
        fun configValue(stage: Int) = if (stage >= COMPLETE) VARBIT_COMPLETE else stage * 5

        /** Burntmeat's talk-to belongs to Eadgar's Ruse; once that is done, he talks about this quest. */
        @JvmStatic
        fun answerBurntmeat(player: Player, npc: NPC): Boolean {
            if (!isQuestComplete(player, Quests.EADGARS_RUSE)) return false
            core.game.dialogue.DialogueLabeller.open(player, BurntmeatMyArmDialogue(), npc)
            return true
        }

        /** Captain Barnaby on Ardougne dock belongs to the boat listener; at the quest's dock stage he talks about My Arm. */
        @JvmStatic
        fun answerBarnaby(player: Player, npc: NPC): Boolean {
            if (stage(player) != AT_ARDOUGNE) return false
            core.game.dialogue.DialogueLabeller.open(player, BarnabyMyArmDialogue(), npc)
            return true
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Burntmeat?? in the", ln++)
            line(player, "kitchen of the !!Troll Stronghold??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "Level 29 Farming", ln++, getStatLevel(player, Skills.FARMING) >= 29)
            line(player, "Level 10 Woodcutting", ln++, hasLevelStat(player, Skills.WOODCUTTING, 10))
            line(player, "To have completed !!Eadgar's Ruse??", ln++, isQuestComplete(player, Quests.EADGARS_RUSE))
            line(player, "To have completed !!The Feud??", ln++, hasRequirement(player, Quests.THE_FEUD, false))
            line(player, "To have completed !!Jungle Potion??", ln++, isQuestComplete(player, Quests.JUNGLE_POTION))
            line(player, "!!60%?? favour in !!Tai Bwo Wannai Village?? would help.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Burntmeat wants his assistant, My Arm, to learn to grow", ln++, stage >= AGREED)
        line(player, "goutweed. Burntmeat promises never to cook another human.", ln++, stage >= AGREED)
        if (stage < AGREED) {
            line(player, "I should hear Burntmeat out in the !!kitchen??.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        if (stage < FETCH_LUMP) { line(player, "I should talk to !!My Arm??, east of Burntmeat.", ln++); limitScrolling(player, ln, false); return }
        line(player, "My Arm wanted a goutweedy lump from the cooking pot on", ln++, stage >= GAVE_LUMP)
        line(player, "Death Plateau.", ln++, stage >= GAVE_LUMP)
        if (stage == FETCH_LUMP) {
            line(player, "I need to search the !!cooking pot?? on !!Death Plateau?? with a", ln++)
            line(player, "!!bucket??, then bring the lump to !!My Arm??.", ln++)
            line(player, "!!Burntmeat?? can tell me the way.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        if (stage < GOT_MANUAL) { line(player, "My Arm took me up to his farm on the !!Stronghold roof??. I", ln++); line(player, "should talk to him there.", ln++); limitScrolling(player, ln, false); return }
        line(player, "My Arm gave me a farming manual he took off a farmer he ate.", ln++, stage >= READ_MANUAL)
        if (stage == GOT_MANUAL) { line(player, "I should !!read?? the !!farming manual??.", ln++); limitScrolling(player, ln, false); return }
        if (stage == READ_MANUAL) { line(player, "I should tell !!My Arm?? what the manual says.", ln++); limitScrolling(player, ln, false); return }
        line(player, "The manual says mountain soil needs 3 buckets of camel dung", ln++, stage >= PATCH_TREATED)
        line(player, "and 7 buckets of supercompost.", ln++, stage >= PATCH_TREATED)
        if (stage == TREAT_PATCH) {
            line(player, "I need to dig !!3 Ugthanki dung?? (${getVarbit(player, VB_DUNG)} so far) and !!7 supercompost??", ln++)
            line(player, "(${getVarbit(player, VB_SUPERCOMPOST)} so far) into the patch with a !!spade??.", ln++)
            line(player, "Camels in !!Pollnivneach?? like !!red hot sauce?? in their trough.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        if (stage < AT_ARDOUGNE) { line(player, "The soil is ready. I should talk to !!My Arm??.", ln++); limitScrolling(player, ln, false); return }
        line(player, "My Arm wants to see Murcaily in Tai Bwo Wannai Village.", ln++, stage >= AT_VILLAGE)
        if (stage == AT_ARDOUGNE) { line(player, "We're on Ardougne dock. I should ask !!Captain Barnaby?? to", ln++); line(player, "take us to Karamja.", ln++); limitScrolling(player, ln, false); return }
        if (stage == AT_VILLAGE) { line(player, "My Arm ran off at Brimhaven. I should find him on the way", ln++); line(player, "to !!Tai Bwo Wannai Village??.", ln++); limitScrolling(player, ln, false); return }
        if (stage in SEE_MURCAILY until GOT_TUBERS) {
            line(player, "I should ask !!Murcaily?? for a !!hardy gout tuber??. He wants", ln++)
            line(player, "!!60%?? favour in the village.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "My Arm made a mess of the village, and Murcaily gave me lots", ln++, stage >= BACK_TO_ROOF)
        line(player, "of hardy gout tubers.", ln++, stage >= BACK_TO_ROOF)
        if (stage == GOT_TUBERS) { line(player, "I should talk to !!My Arm?? in the village.", ln++); limitScrolling(player, ln, false); return }
        if (stage == BACK_TO_ROOF) {
            line(player, "My Arm warned me about a !!big bird??. I should get my fighting", ln++)
            line(player, "gear and meet him at the patch on the !!Stronghold roof??.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        if (stage == GROWING) {
            line(player, "I need to hand My Arm a !!rake??, !!supercompost??, the !!hardy gout??", ln++)
            line(player, "!!tubers?? and a !!seed dibber??, and !!plant cure?? if the patch sickens.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "A baby roc came for the goutweed.", ln++, stage > BABY_ROC)
        if (stage == BABY_ROC) { line(player, "I must kill the !!baby roc?? before it eats the goutweed.", ln++); limitScrolling(player, ln, false); return }
        line(player, "Then its mother came for me.", ln++, stage > GIANT_ROC)
        if (stage == GIANT_ROC) { line(player, "I must kill the !!giant roc??.", ln++); limitScrolling(player, ln, false); return }
        ln++
        if (stage == HARVEST) { line(player, "The goutweed is grown. My Arm needs a !!spade?? to harvest it.", ln++); limitScrolling(player, ln, false); return }
        line(player, "My Arm harvested his goutweed.", ln++, true)
        if (stage == SEE_BURNTMEAT) { line(player, "I should tell !!Burntmeat?? the good news.", ln++); limitScrolling(player, ln, false); return }
        line(player, "Burntmeat rewarded me with burnt meat.", ln++, true)
        if (stage == GOT_MEAT) { line(player, "!!My Arm?? said he might reward me better.", ln++); limitScrolling(player, ln, false); return }
        line(player, "My Arm told me a secret about herbs and made me a herb", ln++, true)
        line(player, "patch that never catches disease.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed My Arm's Big Adventure!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.GOUTWEED_3261, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "10,000 Herblore XP", ln++)
        drawReward(player, "5,000 Farming XP", ln++)
        drawReward(player, "A disease-free herb patch on", ln++)
        drawReward(player, "the Troll Stronghold roof", ln++)
        rewardXP(player, Skills.HERBLORE, 10000.0)
        rewardXP(player, Skills.FARMING, 5000.0)
    }

    /** Quest.start would set stage 10; this quest's stage is its config value / 5, so it starts at 2 (config 10). */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player): Boolean =
        getStatLevel(player, Skills.FARMING) >= 29 && hasLevelStat(player, Skills.WOODCUTTING, 10) &&
            isQuestComplete(player, Quests.EADGARS_RUSE) && isQuestComplete(player, Quests.JUNGLE_POTION) &&
            hasRequirement(player, Quests.THE_FEUD, false) // The Feud may be unbuilt: its soft gate decides then

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        setVarbit(player, VARBIT, configValue(stage(player)), true)
        setVarbit(player, VB_BARNABY, if (stage(player) == AT_ARDOUGNE) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
