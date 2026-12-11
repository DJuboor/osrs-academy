package content.quest.spiritsoftheelid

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
 * - **Stage 25:** set when the robes are mended and the key is in hand (at robe mending or at the root), since no
 *   source says what sets it.
 * - **Key tile:** 3432,2928 (the table 10490's tile). The helper names 3432,2929.
 * - **Awusah's house:** ZoneBorders(3436,2906)-(3450,2920), worked out from the helper's "outside" zone (west of x
 *   3435).
 * - **Robe cupboard:** 10384/10385 is the one with the robes (the helper's north-west tile 3420,2930). 10386/10387
 *   are not placed anywhere and are not handled.
 * - **Golem rooms:** taken from the helper's zones, door tile included.
 * - **Direction tests:**
 *   - Golem doors: the room contains `getEndLocation`.
 *   - Robed doors: north means going in.
 *   - Lake doors: south of the door means blocked.
 * - **Animations:** 536/535 (cupboard), 2244 (Thieving the channel), 828/827 (climbing), 832 (plinth). The
 *   projectile graphic is 10, the bronze arrow's, for any ammunition.
 * - **Spawn facing:** spirits face south (6); the target faces west (3).
 */

/**
 * Spirits of the Elid (2005): Nardah's fountain has dried up. The Spirits of the Elid, behind three golem-guarded
 * channels at the river's source, withheld the water because the town threw away its statuette of Elidinis; a genie
 * in the crevice west of town trades it back for the mayor's sole, and on its plinth in the shrine the curse lifts.
 *
 * No 2004 script: stages are the OSRS quest helper's, which are this cache's own varbit 1444 values (the fountain and
 * the plinth change at 60); helper varbits 1446-1451 are the golems beaten and the channels cleared. Dialogue is the
 * OSRS transcript's word for word (the RS transcript for the lines OSRS lacks); ids and tiles are this world's.
 */
@Initializable
class SpiritsOfTheElid : Quest(Quests.SPIRITS_OF_THE_ELID, 116, 115, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 616
        /** The quest's stage, 0 to 60. The fountain (10388) and the plinth (10389) show their finished forms at 60. */
        const val VARBIT = 1444
        const val VARBIT_COMPLETE = 60
        const val VB_BLACK_GOLEM = 1446
        const val VB_WHITE_GOLEM = 1447
        const val VB_GREY_GOLEM = 1448
        /** Grey golem's room: the rocks cleared with a pickaxe. */
        const val VB_MINING_CHANNEL = 1449
        /** White golem's room: the spiked block removed with Thieving. */
        const val VB_THIEVING_CHANNEL = 1450
        /** Black golem's room: the target shot down. Also switches the target (3049) to its fallen form. */
        const val VB_RANGING_CHANNEL = 1451

        const val STARTED = 10          // Awusah: look around town
        const val BALLAD = 20           // Ghaslor gave the ballad: robes and key
        const val HAVE_KEY = 25         // the ancestral key is in hand: to the waterfall
        const val IN_CAVES = 27         // the doors are open: the golems and the channels
        const val CHANNELS = 30         // the water flows: the spirits
        const val SPOKEN = 35           // the spirits told of the statuette: back to Awusah
        const val CREVICE = 40          // Awusah: the crevice to the west
        const val DEAL = 50             // the genie wants the mayor's sole
        const val STATUETTE = 55        // traded: to the plinth
        const val COMPLETE = 100

        const val STATUETTE_ITEM = 6785
        const val ROBE_TOP = 6786
        const val ROBE_BOTTOM = 6787
        const val TORN_TOP = 6788
        const val TORN_BOTTOM = 6789
        const val SHOES = 6790
        const val SOLE = 6791
        const val KEY = 6792
        const val BALLAD_ITEM = 6793

        fun stage(player: Player) = getQuestStage(player, Quests.SPIRITS_OF_THE_ELID)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.SPIRITS_OF_THE_ELID, stage) }
        fun done(player: Player) = stage(player) >= COMPLETE
        fun owns(player: Player, id: Int) = inInventory(player, id) || inEquipment(player, id) || inBank(player, id)
        fun channelsCleared(player: Player) = getVarbit(player, VB_MINING_CHANNEL) == 1 &&
            getVarbit(player, VB_THIEVING_CHANNEL) == 1 && getVarbit(player, VB_RANGING_CHANNEL) == 1
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Awusah the Mayor?? in", ln++)
            line(player, "his house in the east of !!Nardah??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 33 Magic", ln++, getStatLevel(player, Skills.MAGIC) >= 33)
            line(player, "Level 37 Ranged", ln++, getStatLevel(player, Skills.RANGE) >= 37)
            line(player, "Level 37 Mining", ln++, getStatLevel(player, Skills.MINING) >= 37)
            line(player, "Level 37 Thieving", ln++, getStatLevel(player, Skills.THIEVING) >= 37)
            line(player, "To be able to defeat three !!level 75?? golems", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Nardah's fountain has dried up, and water brought from", ln++, stage > STARTED)
        line(player, "the river dries before it reaches town. Awusah the Mayor", ln++, stage > STARTED)
        line(player, "asked me to find the cause of the curse.", ln++, stage > STARTED)
        if (stage == STARTED) {
            line(player, "I should look around !!Nardah?? and ask the townspeople", ln++)
            line(player, "what they know.", ln++)
        }
        if (stage > STARTED) {
            line(player, "Ghaslor the Elder told me of the river spirits, and gave", ln++, true)
            line(player, "me the Ballad of Jareesh, an earlier quest to find them.", ln++, true)
            ln++
        }
        if (stage == BALLAD) {
            line(player, "The ballad says I need the !!robes for She?? and the", ln++)
            line(player, "!!ancestral key??. I should look in the !!shrine?? of Nardah.", ln++)
        }
        if (stage == HAVE_KEY) {
            line(player, "I have the ancestral key. Wearing the !!Robe of Elidinis??, I", ln++)
            line(player, "should take it to the !!source of the river Elid??, in the", ln++)
            line(player, "cave behind the waterfall north-west of Nardah.", ln++)
        }
        if (stage > HAVE_KEY) {
            line(player, "Clad in the robes, I opened the doors to the source.", ln++, true)
            ln++
        }
        if (stage == IN_CAVES) {
            line(player, "Three !!golems?? guard three chambers. Beyond each is a", ln++)
            line(player, "blocked !!water channel?? I must clear.", ln++)
            line(player, "South channel: ", ln++, getVarbit(player, VB_THIEVING_CHANNEL) == 1)
            line(player, "East channel: ", ln++, getVarbit(player, VB_MINING_CHANNEL) == 1)
            line(player, "North-east channel: ", ln++, getVarbit(player, VB_RANGING_CHANNEL) == 1)
        }
        if (stage > IN_CAVES) {
            line(player, "I beat the golems and set the water flowing again.", ln++, true)
            ln++
        }
        if (stage == CHANNELS) {
            line(player, "I should speak to the !!Spirits of the Elid?? across the lake.", ln++)
        }
        if (stage > CHANNELS) {
            line(player, "The spirits cursed Nardah because the town threw away", ln++, true)
            line(player, "its statuette of Elidinis.", ln++, true)
            ln++
        }
        if (stage == SPOKEN) {
            line(player, "I should tell !!Awusah the Mayor?? what the spirits said.", ln++)
        }
        if (stage == CREVICE) {
            line(player, "The statuette was thrown down a !!crevice?? west of Nardah.", ln++)
            line(player, "I will need a !!rope?? and a !!light source??.", ln++)
        }
        if (stage == DEAL) {
            line(player, "A !!genie?? in the crevice will trade the statuette for", ln++)
            line(player, "the !!sole?? of the mayor of Nardah.", ln++)
        }
        if (stage == STATUETTE) {
            line(player, "I traded a sole from the mayor's shoes for the statuette.", ln++, true)
            ln++
            line(player, "I should put the !!statuette?? back on its !!plinth?? in", ln++)
            line(player, "Nardah's !!shrine??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "I traded a sole from the mayor's shoes for the statuette", ln++, true)
            line(player, "and returned it to the shrine. Nardah's fountain flows.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Spirits of the Elid!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, STATUETTE_ITEM, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "8,000 Prayer XP", ln++)
        drawReward(player, "1,000 Thieving XP", ln++)
        drawReward(player, "1,000 Magic XP", ln++)
        drawReward(player, "Access to Nardah's fountain", ln++)
        drawReward(player, "and shrine", ln++)
        rewardXP(player, Skills.PRAYER, 8000.0)
        rewardXP(player, Skills.THIEVING, 1000.0)
        rewardXP(player, Skills.MAGIC, 1000.0)
    }

    /** Quest.start would set stage 10 too; overridden so the starting stage is stated with the others. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
