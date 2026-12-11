package content.quest.backtomyroots

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Quest tab:** index 143 / button 142 (from neighbours' pattern and QuestTabUtils 142).
 * - **Animations:**
 *   - Vine magic 7247 (next to its melee 7246 and death 7249).
 *   - Climb 828/827, crawl 2589, machete 2382, swing 751, balance 762, fall 770.
 *   - Secateurs cut 2279, trowel 2272, rake 2273, dig 830, open 832.
 * - **Horacio's binding:** shown as Horacio locked in place; no "tangled" animation id was found.
 * - **Fight NPCs:** quest vine 3409, farmed vine 3410 (all four ids share stats).
 * - **Garden copy layout:** stand 2636,3313; Horacio 2635,3315; dog 2641,3312. The fight ends when the player is
 *   more than 12 tiles from the patch.
 * - **Maze drop points:** fall and swim landing tiles come from a nearest-walkable search.
 * - **Numbers with no 2009 source:**
 *   - Growth 2 h per stage; branches 5 min then 40 min each; prune 30 XP (today's wiki); rake 4 XP and weeds.
 *   - Disease odds 1/12, 1/24, 1/48 by compost.
 *   - Poison severity 38 (vine magic) and 28 (snake).
 *   - Slip rate: rolled every 12 steps on the branches, failure multiplied by 0.34.
 * - **Agility XP:** none on success, because no source gives a number.
 */

/**
 * Back to my Roots (2007): Horacio, Lord Handelmort's gardener, wants a cutting of the jade vine that grows wild east of
 * Shilo Village. Wizard Cromperty's "preservation device" is stuck at the R.P.D.T. depot (it is a pot lid, and it is
 * broken), so the player opens the smelly package there (a hand of Clarence, Zavistic Rarve's murdered apprentice),
 * makes Cromperty a new pot lid, learns from Garth in Brimhaven how to take a root cutting, and fights through the jade
 * vine maze to its trunk. The cutting, sealed in a pot, is planted in Horacio's patch, grows wild and has to be killed
 * with a hatchet. Horacio's seed then grows the player's own jade vine in the other patch: a Farming and Slayer loop.
 *
 * No 2004 script exists (2007 quest). Dialogue is the RuneScape wiki transcript, verbatim. Stage numbers are the
 * quest's own varbit 4055 (varp 1077 bits 0-7) values, read off the cache's multilocs: the depot's package (27190),
 * Cromperty's table (27189), the maze entrance (27127), Horacio's patch (27196) and his flowerbeds (27075).
 */
@Initializable
class BackToMyRoots : Quest(Quests.BACK_TO_MY_ROOTS, 143, 142, 1, VARP, VARBIT, 0, STARTED, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1077
        const val VARBIT = 4055
        const val VARBIT_COMPLETE = 65

        const val STARTED = 5            // Horacio: see Wizard Cromperty about preservation magic
        const val CROMPERTY_ASKED = 10   // Cromperty: his parcel is stuck at the R.P.D.T. (the smelly package is on the depot's table)
        const val RPDT_SPOKEN = 15       // the employee: you're not an R.P.D.T. worker, you open it (the package gets its Open option)
        const val PACKAGE_OPENED = 20    // the hand is out; the parcel sits on Cromperty's table
        const val LID_BROKEN = 25        // Cromperty: "It's a pot lid." Make him a new one
        const val LID_MADE = 30          // Cromperty: go and see Garth on Karamja (the parcel is gone from his table)
        const val GARTH_SPOKEN = 35      // Garth: how to take a cutting (the maze's entrance vine can be climbed)
        const val SEALED_POT = 40        // the cutting took and is sealed in the pot
        const val REPORTED = 45          // Horacio: plant and grow it yourself
        const val PLANTED = 50           // the sealed pot is in Horacio's patch (the moment of the fade)
        const val VINE_WILD = 55         // it has grown wild: fight it (patch 27062 has Attack; the flowerbeds are replanted)
        const val VINE_KILLED = 60       // the wild jade vine is dead: cut what is left of it
        const val VINE_CUT = 62          // cut: back to Horacio (the varbit shows 60, its patch, until the quest is complete)
        const val COMPLETE = 100

        /** Each of the five roots by the trunk: 0 loose soil (Dig), 1 roots (Cut), 2 cut roots. */
        val ROOT_VARBITS = intArrayOf(4058, 4059, 4060, 4061, 4062)
        val ROOT_WRAPPERS = intArrayOf(27191, 27192, 27193, 27194, 27195)
        /** The root cutting each root gives: the cache has one item per root. */
        val ROOT_CUTTINGS = intArrayOf(11770, 11771, 11772, 11773, 11774)
        /** Cromperty's double beside his table (NPC 6386 shows 6375 while this is 1): his "teleport" to the parcel. */
        const val VARBIT_CROMPERTY_AT_TABLE = 4056

        const val HAND = 11763
        const val WILTED_CUTTING = 11775
        const val POTTED_ROOT = 11776
        const val SEALED_POT_ITEM = 11777
        const val JADE_VINE_SEED = 11778
        const val POT_LID = 4440
        const val EMPTY_POT = 1931
        const val FILLED_PLANT_POT = 5354
        const val SPADE = 952
        const val SECATEURS = 5329
        const val MAGIC_SECATEURS = 7409
        val MACHETES = intArrayOf(975, 6313, 6315, 6317)
        val HATCHETS = intArrayOf(1351, 1349, 1353, 1361, 1355, 1357, 1359, 6739)

        const val HORACIO = 845
        const val RPDT_EMPLOYEE = 843
        const val CROMPERTY = 2328
        const val CROMPERTY_DOUBLE = 6386
        const val GARTH = 2330
        const val ZAVISTIC = 2059

        /** Which of the five roots will take: chosen once per player when Garth explains (the server knows the answer). */
        const val ATTR_GOOD_ROOT = "/save:backtomyroots:good-root"
        /** A pot lid fired after Cromperty asked for one (a lid made or bought before will not do). */
        const val ATTR_NEW_LID = "/save:backtomyroots:new-lid"
        /** The cutting in the potted root has taken. */
        const val ATTR_TAKEN = "/save:backtomyroots:taken"
        const val ATTR_HAND_GIVEN = "/save:backtomyroots:hand-given"

        fun stage(player: Player) = getQuestStage(player, Quests.BACK_TO_MY_ROOTS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.BACK_TO_MY_ROOTS, stage) }
        fun goodRoot(player: Player): Int {
            var r = getAttribute(player, ATTR_GOOD_ROOT, -1)
            if (r !in 0..4) { r = (0..4).random(); setAttribute(player, ATTR_GOOD_ROOT, r) }
            return r
        }
        fun hasSecateurs(player: Player) = inInventory(player, SECATEURS) || inInventory(player, MAGIC_SECATEURS) || inEquipment(player, MAGIC_SECATEURS)
        fun hasMachete(player: Player) = MACHETES.any { inInventory(player, it) || inEquipment(player, it) }
        fun wieldsHatchet(player: Player) = HATCHETS.any { inEquipment(player, it) }

        /** The pottery oven calls this when it fires a pot lid: only a lid made after Cromperty asked will do. */
        @JvmStatic fun firedPotLid(player: Player) {
            val s = stage(player)
            if (s in LID_BROKEN until SEALED_POT) setAttribute(player, ATTR_NEW_LID, true)
        }

        /** The quest's varbit for a stage: its own values, the cut vine still showing its patch, complete as 65. */
        fun varbitFor(stage: Int) = when {
            stage >= COMPLETE -> VARBIT_COMPLETE
            stage >= VINE_KILLED -> VINE_KILLED
            else -> stage
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Horacio??, the gardener", ln++)
            line(player, "outside !!Lord Handelmort's mansion?? in !!East Ardougne??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "!!Level 55 Agility??", ln++, hasLevelStat(player, Skills.AGILITY, 55))
            line(player, "!!Level 53 Farming??", ln++, hasLevelStat(player, Skills.FARMING, 53))
            line(player, "!!Level 59 Slayer??", ln++, hasLevelStat(player, Skills.SLAYER, 59))
            line(player, "!!Level 72 Woodcutting??", ln++, hasLevelStat(player, Skills.WOODCUTTING, 72))
            line(player, "To have completed !!Tribal Totem??", ln++, isQuestComplete(player, Quests.TRIBAL_TOTEM))
            line(player, "To have completed !!One Small Favour??", ln++, isQuestComplete(player, Quests.ONE_SMALL_FAVOUR))
            line(player, "To have completed !!A Fairy Tale I - Growing Pains??", ln++, isQuestComplete(player, Quests.FAIRYTALE_I_GROWING_PAINS))
            line(player, "To have completed !!The Hand in the Sand??", ln++, isQuestComplete(player, Quests.THE_HAND_IN_THE_SAND))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Horacio wants a cutting of the rare !!Jade Vine?? that grows wild", ln++, stage > STARTED)
        line(player, "on !!Karamja??, just east of !!Shilo Village??.", ln++, stage > STARTED)
        ln++
        if (stage == STARTED) {
            line(player, "To keep the cutting alive I should ask !!Wizard Cromperty??, north-", ln++)
            line(player, "east of the market, about his !!preservation magic??.", ln++)
        }
        if (stage >= CROMPERTY_ASKED) {
            line(player, "Wizard Cromperty's magical preserving device is missing a part.", ln++, stage > RPDT_SPOKEN)
            if (stage < PACKAGE_OPENED) {
                line(player, "His parcel is held up at the !!R.P.D.T. depot??, south of the", ln++)
                line(player, "southern bank in Ardougne.", ln++)
            }
            if (stage == RPDT_SPOKEN) {
                line(player, "The workers won't open the !!smelly package?? on their table,", ln++)
                line(player, "but I can.", ln++)
            }
            ln++
        }
        if (stage >= PACKAGE_OPENED) {
            line(player, "I opened the package and found a wizard's hand inside.", ln++, true)
            if (stage == PACKAGE_OPENED) line(player, "I should tell !!Wizard Cromperty?? his parcel is on its way.", ln++)
            ln++
        }
        if (stage >= LID_BROKEN) {
            line(player, "The 'specialist magical equipment' was a broken pot lid.", ln++, stage > LID_BROKEN)
            if (stage == LID_BROKEN) {
                line(player, "I need to make Cromperty a new !!pot lid?? from !!soft clay?? and", ln++)
                line(player, "fire it in a !!pottery oven??.", ln++)
            }
            ln++
        }
        if (stage == LID_MADE) {
            line(player, "I should talk to !!Garth??, the farmer at the fruit tree patch", ln++)
            line(player, "in !!Brimhaven??, about taking a root cutting.", ln++)
        }
        if (stage >= GARTH_SPOKEN) {
            line(player, "Garth told me how to take a root cutting.", ln++, stage > GARTH_SPOKEN)
            if (stage == GARTH_SPOKEN) {
                line(player, "I need a !!plant pot full of soil??, !!secateurs??, a !!spade??, a", ln++)
                line(player, "!!hatchet??, a !!machete??, an !!empty pot?? and the !!pot lid??.", ln++)
                line(player, "I must climb into the !!vine maze?? east of Shilo Village and take", ln++)
                line(player, "a cutting close to the main trunk, then seal it in the pot.", ln++)
            }
            ln++
        }
        if (stage >= SEALED_POT) {
            line(player, "I have a jade vine cutting sealed in a pot.", ln++, stage > SEALED_POT)
            if (stage == SEALED_POT) line(player, "I should take it to !!Horacio?? in East Ardougne.", ln++)
            ln++
        }
        if (stage == REPORTED) {
            line(player, "Horacio wants me to plant the vine myself in the !!patch?? he", ln++)
            line(player, "has kept free of weeds.", ln++)
        }
        if (stage in PLANTED until VINE_KILLED) {
            line(player, "The vine has grown wild! I need to !!kill it?? with a !!hatchet??.", ln++)
        }
        if (stage in VINE_KILLED until COMPLETE) {
            line(player, "I killed the wild jade vine.", ln++, true)
            if (stage == VINE_KILLED) line(player, "I should !!cut?? what is left of it.", ln++)
            else line(player, "I should talk to !!Horacio??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "I killed the wild jade vine and Horacio gave me a seed.", ln++, true)
            ln++
            line(player, "I can grow my own jade vine in the other patch.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Back to my Roots!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, JADE_VINE_SEED, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "24,000 Farming XP", ln++)
        drawReward(player, "40,000 Woodcutting XP", ln++)
        drawReward(player, "23,000 Slayer XP", ln++)
        drawReward(player, "15,000 Agility XP", ln++)
        drawReward(player, "A jade vine seed and its patch", ln++)
        rewardXP(player, Skills.FARMING, 24000.0)
        rewardXP(player, Skills.WOODCUTTING, 40000.0)
        rewardXP(player, Skills.SLAYER, 23000.0)
        rewardXP(player, Skills.AGILITY, 15000.0)
    }

    /** Quest.start would set stage 10, which is this quest's Cromperty stage; it starts at its own value 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        core.game.requirement.QuestRequirements.BACK_TO_MY_ROOTS.requirements.all { it.evaluate(player).first }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        setVarbit(player, VARBIT, varbitFor(stage(player)), true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
