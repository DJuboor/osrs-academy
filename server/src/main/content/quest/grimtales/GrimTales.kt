package content.quest.grimtales

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Tiles: arrival in the mouse walls 2276,5528,0; out through the mouse hole to 2903,3466,0; tower top 2969,3467,2
 *   and base 2968,3463,0; crumbling wall crossing one tile either side; manhole bottom 2900,9866,0 and top
 *   2899,3468,0; beside the stalk 2920,3427,0; cloud arrival 2141,5524,3 (2139,5520 is inside the
 *   beanstalk's top, boxed in) and Glod 2143,5533,3; glyph room borders
 *   2901-2907,3465-3467.
 * - Mice: OSRS 5127 taken as 5994, 5128 as 5995.
 * - Varbit values not in any helper: GRIM_BEARD_CLIMB 1/2/3/4 meaning, GRAMMA_CHECK 0/1/2, which UE..LG note varbit
 *   lights; Rupert 6000/6001 shown when climbing up.
 * - Animations: Grimgnash's lash 6508, climb 828/827, wall 839, take 832, watering 2293, planting 2291, piano key
 *   press 3675 (playing a chapel organ; a guess).
 * - Lines with no transcript (written, not verbatim): drain pipe "Climb", beard and stalk level messages, follower-
 *   on-stalk message, drinking away from the hole, music-stand find, gramophone wind/kick/off messages, taking
 *   feathers while he is awake (he lashes out), the replacement helmet's purchase box.
 * - Damage of Grimgnash's lash 5-16; Glod's heal 8-16 and 15% power-up; Experiment's ranged hit 0-12.
 */

/**
 * Grim Tales (2009): Sylas in Taverley trades magic beans for a griffin's feather and a dwarf's helmet. Grimgnash the
 * griffin sleeps only after a good bedtime story; Rupert the Beard is locked in Princess Miazrqa's tower and lets down
 * his beard; the princess frees him for her pendant, which a mouse carried into the Taverley witch's walls (her piano's
 * tune opens the recipe for the Shrink-me-quick that gets you in). The beans grow into a beanstalk to Glod the cloud
 * giant and his golden goblin; a second potion shrinks the stalk so it can be chopped down.
 *
 * Built by the content README's method without a 2004 script: steps from the OSRS quest helper, ids, varbits, multilocs, anims
 * and interfaces from this cache (the helper's gameval varbits are this cache's: varp 1016/1017), dialogue verbatim from
 * the OSRS transcript, rewards the 2009 ones. Stages are the quest varbit's own values (2783; 60 is complete there).
 */
@Initializable
class GrimTales : Quest(Quests.GRIM_TALES, 140, 139, 1, 1016, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARBIT = 2783
        const val VARBIT_COMPLETE = 60

        // quest stages (the varbit's values)
        const val STARTED = 10          // feather and helmet wanted
        const val GAVE_ITEMS = 12       // both given; Sylas tells about the beans
        const val HAS_BEANS = 20
        const val STALK_GROWN = 30
        const val GAVE_GOBLIN = 40
        const val STALK_CUT = 50
        const val COMPLETE = 100

        // the quest's other varbits (OSRS gameval names)
        const val VB_STALK_CUT = 2784       // GRIM_STALK_CUT
        const val VB_STORYLINE = 3693       // GRIM_STORYLINE: 1 once Grimgnash has been met
        const val VB_DWARFQUEST = 3694      // GRIM_DWARFQUEST: 5 pipe, 10 beard, 15 Rupert, 20 Miazrqa, 25 pendant given
        const val VB_DWARFSPOKEN = 3695     // spoke through the pipe before the quest
        const val VB_REASON = 3696          // GRIM_LISTENTOREASON
        const val VB_PIANOTRACK = 3697      // notes of the tune played so far
        const val VB_PIANO_USED = 3698      // compartment open (piano 24722)
        const val VB_INFORMED = 3699        // GRIM_DWARFINFORMED: Miazrqa told about her cousin
        const val VB_GRAMOPHONE = 3700      // GRIM_GRAMMA_CHECK: 0 wind-up, 1 stuck (kick), 2 playing (turn-off)
        const val VB_DWARF_VIS = 3701       // Rupert outside the tower
        val VB_NOTES = intArrayOf(3702, 3703, 3704, 3705, 3706, 3707, 3708) // UE UF UD UC LA LE LG
        const val VB_SHEET_FOUND = 3709
        const val VB_BEARD = 3710           // GRIM_BEARD_CLIMB: 1 Rupert at the window, 2 beard down, 3 met, 4 freed
        const val VB_DWARF_VIS_TOWER = 3711
        const val VB_SMALL = 3712
        const val VB_STALK = 3714           // 0 mound, 1 beans, 2 stalk, 3 shrunk stalk, 4 stump
        const val VB_GIANT_DEAD = 3715
        const val VB_HEAD_FOUND = 3716      // piano searched
        const val VB_GRIFFIN_ASLEEP = 3717
        const val VB_MANHOLE_OPEN = 3718
        const val VB_GIVEN_FEATHER = 3719
        const val VB_GIVEN_HELMET = 3720
        const val VB_HAVE_PENDANT = 3721
        const val VB_SHOW_GLYPH = 3722
        const val VB_SHOW_SHEET = 3723

        const val ATTR_RUPERT_TOLD = "/save:grimtales:rupert-told"
        const val ATTR_MIAZ_MID = "/save:grimtales:miazrqa-mid"
        const val ATTR_BEANS_TALK = "/save:grimtales:beans-talk"

        // ids
        const val SYLAS = 5987
        const val MIAZRQA = 5988
        const val GRIMGNASH = 5989
        const val GRIMGNASH_WRAPPER = 5997
        const val DRAIN_PIPE_NPC = 5991
        const val EXPERIMENT = 5993
        const val MOUSE_A = 5994
        const val MOUSE_B = 5995
        const val GLOD = 5996
        const val RUPERT_GROUND = 5998   // wrapper: 5999 when freed
        const val RUPERT_FREE = 5999
        const val RUPERT_TOWER = 6000    // wrapper: 5992, or 6001 to talk to
        const val RUPERT_TOWER_TALK = 6001
        const val WINKIN = 6003

        val TOWER_BASE = Location.create(2968, 3463, 0)
        val TOWER_TOP = Location.create(2969, 3467, 2)
        val SYLAS_TILE = Location.create(2891, 3455, 0)
        val MOUND = Location.create(2921, 3424, 0)
        val BESIDE_STALK = Location.create(2920, 3427, 0)
        val GLYPH = Location.create(2903, 3466, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.GRIM_TALES)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.GRIM_TALES, stage) }
        fun vb(player: Player, id: Int) = getVarbit(player, id)
        fun set(player: Player, id: Int, v: Int) = setVarbit(player, id, v, true)

        fun meetsRequirements(player: Player) =
            isQuestComplete(player, Quests.WITCHS_HOUSE) && getStatLevel(player, Skills.FARMING) >= 45 &&
                getStatLevel(player, Skills.HERBLORE) >= 52 && getStatLevel(player, Skills.THIEVING) >= 58 &&
                getStatLevel(player, Skills.AGILITY) >= 59 && getStatLevel(player, Skills.WOODCUTTING) >= 71

        /**
         * Shrink-me-quick: mixed from the moment the piano gives up its recipe, and after the quest.
         */
        @JvmStatic fun canMakeShrinkPotion(player: Player): Boolean =
            vb(player, VB_HEAD_FOUND) == 1 || stage(player) >= COMPLETE

        fun owns(player: Player, item: Int) = hasAnItem(player, item).container != null
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Sylas?? by the", ln++)
            line(player, "!!house portal?? in !!Taverley??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Witch's House??", ln++, isQuestComplete(player, Quests.WITCHS_HOUSE))
            line(player, "!!Level 45 Farming??", ln++, getStatLevel(player, Skills.FARMING) >= 45)
            line(player, "!!Level 52 Herblore??", ln++, getStatLevel(player, Skills.HERBLORE) >= 52)
            line(player, "!!Level 58 Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 58)
            line(player, "!!Level 59 Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 59)
            line(player, "!!Level 71 Woodcutting??", ln++, getStatLevel(player, Skills.WOODCUTTING) >= 71)
            line(player, "I must be able to defeat a !!level 138 cloud giant??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Sylas, a collector in Taverley, will trade me his magic", ln++, stage >= GAVE_ITEMS)
        line(player, "beans for two items for his collection.", ln++, stage >= GAVE_ITEMS)
        if (stage == STARTED) {
            ln++
            val feather = vb(player, VB_GIVEN_FEATHER) == 1
            line(player, "He wants a feather of !!Grimgnash the griffin??, who nests", ln++, feather)
            line(player, "on !!White Wolf Mountain??.", ln++, feather)
            if (!feather) when {
                owns(player, Items.GRIFFIN_FEATHER_11196) -> line(player, "I have the feather. I should take it to !!Sylas??.", ln++)
                vb(player, VB_GRIFFIN_ASLEEP) == 1 -> line(player, "Grimgnash is asleep. I should take a !!feather?? from his nest.", ln++)
                vb(player, VB_STORYLINE) == 1 -> line(player, "Grimgnash can't sleep. Perhaps a !!bedtime story?? would help.", ln++)
            }
            ln++
            val helmet = vb(player, VB_GIVEN_HELMET) == 1
            line(player, "He also wants the helmet of !!Rupert the Beard??, in a tower", ln++, helmet)
            line(player, "between the !!Goblin Village?? and !!Ice Mountain??.", ln++, helmet)
            if (!helmet) {
                val dq = vb(player, VB_DWARFQUEST)
                when {
                    owns(player, Items.RUPERTS_HELMET_11199) -> line(player, "I have Rupert's helmet. I should take it to !!Sylas??.", ln++)
                    dq >= 25 -> line(player, "Rupert is free. I should talk to him about his !!helmet??.", ln++)
                    dq >= 20 -> {
                        line(player, "Princess !!Miazrqa?? will free Rupert if I find her !!pendant??.", ln++)
                        line(player, "A mouse took it into the walls of her cousin's house,", ln++)
                        line(player, "the !!witch's house?? in Taverley.", ln++)
                        if (vb(player, VB_HAVE_PENDANT) == 1) line(player, "I have found the pendant. I should return it to !!Miazrqa??.", ln++)
                        else if (vb(player, VB_HEAD_FOUND) == 1) line(player, "I found a recipe in the witch's !!piano?? for a potion to shrink me.", ln++)
                    }
                    dq >= 15 -> line(player, "Rupert is a prisoner. I should speak to !!Princess Miazrqa??.", ln++)
                    dq >= 10 -> line(player, "Rupert has let down his beard. I could !!climb?? it.", ln++)
                    dq >= 5 -> line(player, "Rupert is stuck in the tower. I need a way to !!get up?? to him.", ln++)
                }
            }
        }
        if (stage >= GAVE_ITEMS) {
            ln++
            line(player, "I gave Sylas the feather and Rupert's helmet.", ln++, true)
        }
        if (stage in GAVE_ITEMS until HAS_BEANS) line(player, "I should talk to !!Sylas?? about the beans.", ln++)
        if (stage >= HAS_BEANS) {
            line(player, "I must plant the !!magic beans?? in the earth mound south-east", ln++, stage >= STALK_GROWN)
            line(player, "of Taverley and water them.", ln++, stage >= STALK_GROWN)
        }
        if (stage >= STALK_GROWN) {
            ln++
            val got = stage >= GAVE_GOBLIN
            line(player, "A huge beanstalk has grown. At the top a giant named !!Glod??", ln++, got)
            line(player, "has the !!golden goblin?? Sylas wants.", ln++, got)
            if (!got && vb(player, VB_GIANT_DEAD) == 1) line(player, "I have defeated Glod. I should take the goblin to !!Sylas??.", ln++)
        }
        if (stage >= GAVE_GOBLIN) {
            ln++
            line(player, "The giant may have friends. I must cut the !!beanstalk?? down.", ln++, stage >= STALK_CUT)
            if (stage < STALK_CUT && vb(player, VB_STALK) < 3) line(player, "It is too thick to chop. Perhaps I could !!shrink?? it.", ln++)
        }
        if (stage in STALK_CUT until COMPLETE) line(player, "I should tell !!Sylas?? the beanstalk is gone.", ln++)
        if (stage >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Grim Tales!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.DWARVEN_HELMET_11200, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "4,000 Farming XP", ln++)
        drawReward(player, "5,000 Herblore XP", ln++)
        drawReward(player, "5,000 Hitpoints XP", ln++)
        drawReward(player, "14,000 Woodcutting XP", ln++)
        drawReward(player, "6,000 Agility XP", ln++)
        drawReward(player, "6,000 Thieving XP", ln++)
        drawReward(player, "A dwarven helmet", ln++)
        rewardXP(player, Skills.FARMING, 4000.0)
        rewardXP(player, Skills.HERBLORE, 5000.0)
        rewardXP(player, Skills.HITPOINTS, 5000.0)
        rewardXP(player, Skills.WOODCUTTING, 14000.0)
        rewardXP(player, Skills.AGILITY, 6000.0)
        rewardXP(player, Skills.THIEVING, 6000.0)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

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
