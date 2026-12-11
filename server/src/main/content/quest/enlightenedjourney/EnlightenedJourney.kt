package content.quest.enlightenedjourney

import content.data.Quests
import core.api.addItemOrDrop
import core.api.getAttribute
import core.api.getQuestPoints
import core.api.getQuestStage
import core.api.hasLevelStat
import core.api.inInventory
import core.api.removeAttributes
import core.api.rewardXP
import core.api.sendItemZoomOnInterface
import core.api.setInterfaceText
import core.api.setVarbit
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Release of a dyed balloon uses the plain balloon's gfx 882 for every colour; anim 5142, gfx 880, sound 3245
 *   reused from the experiment cutscene.
 * - Black balloon from black mushroom ink 4622 (530 has no black dye).
 * - Item constants `YELLOW_BALLOON_9935`..`BLACK_BALLOON_9942`, `BLACK_MUSHROOM_INK_4622`, `PINK_DYE_6955`,
 *   `BLACK_CANDLE_38` assumed to exist under those names in `org.rs09.consts.Items` (ids confirmed in dump.json).
 * - quest_helper option labels for interface 471 buttons ("Drop sandbag", "Burn log", "Relax", "Pull rope", "Pull
 *   red rope") are mine; the component ids are upstream's.
 * - Upstream's flight grids, route sequences, start rows and crash-zone boundaries are taken as is.
 */

/**
 * Enlightened Journey quest.
 * @author Edith
 */

@Initializable
class EnlightenedJourney : Quest(Quests.ENLIGHTENED_JOURNEY, 55, 54, 1, 0,
    VARBIT_QUEST_PROGRESS_2866, QUEST_PROGRESS_NOT_STARTED_0, QUEST_PROGRESS_STARTED_1, QUEST_PROGRESS_COMPLETED_200) {

    companion object {
        val questName = Quests.ENLIGHTENED_JOURNEY

        /** Quest progress varbit and states used by the quest tab. */
        const val VARBIT_QUEST_PROGRESS_2866 = 2866
        const val QUEST_PROGRESS_NOT_STARTED_0 = 0
        const val QUEST_PROGRESS_STARTED_1 = 1
        const val QUEST_PROGRESS_COMPLETED_200 = 200

        /** Entrana balloon scenery state varbit. */
        const val VARBIT_ENTRANA_BALLOON_2867 = 2867
        const val ENTRANA_BALLOON_COMPLETE_2 = 2

        /** Taverley balloon scenery and NPC state varbit. */
        const val VARBIT_TAVERLEY_BALLOON_2868 = 2868
        const val TAVERLEY_BALLOON_AUGUSTE_1 = 1
        const val TAVERLEY_BALLOON_STAN_2 = 2

        /** Standard balloon route states. */
        const val BALLOON_ROUTE_LOCKED_0 = 0
        const val BALLOON_ROUTE_UNLOCKED_1 = 1

        /** Completing a ballooning route unlocks the respective destination. */
        const val VARBIT_CASTLEWARS_BALLOON_2869 = 2869
        const val VARBIT_GRANDTREE_BALLOON_2870 = 2870
        const val VARBIT_CRAFTINGGUILD_BALLOON_2871 = 2871
        const val VARBIT_VARROCK_BALLOON_2872 = 2872

        /** Attributes used during the quest. */
        const val ATTRIBUTE_YELLOW_DYE_DELIVERED = "/save:enlightenedjourney_yellow_dye_delivered"
        const val ATTRIBUTE_RED_DYE_DELIVERED = "/save:enlightenedjourney_red_dye_delivered"
        const val ATTRIBUTE_SANDBAGS_DELIVERED = "/save:enlightenedjourney_sandbags_delivered"
        const val ATTRIBUTE_SILK_DELIVERED = "/save:enlightenedjourney_silk_delivered"
        const val ATTRIBUTE_BOWL_DELIVERED = "/save:enlightenedjourney_bowl_delivered"
        const val ATTRIBUTE_SAPLING_PLANTED = "/save:enlightenedjourney_sapling_planted"

        /** Player has started the quest and Auguste is explaining what a "balloo-what?" is. */
        const val STAGE_QUEST_STARTED = 5

        /** Player has agreed to help Auguste and needs to gather the materials for the first balloon experiment. */
        const val STAGE_GATHER_MATERIALS = 10

        /** Player has gathered the first experiment materials and needs to make an origami balloon. */
        const val STAGE_ORIGAMI_BALLOON = 20

        /** Player has made an origami balloon and needs to give it to Auguste for the first balloon experiment. */
        const val STAGE_FIRST_EXPERIMENT = 30

        /** Player has completed the first balloon experiment and needs to prepare the second balloon experiment. */
        const val STAGE_SECOND_EXPERIMENT = 40

        /** Player has completed both balloon experiments and needs to gather the materials for the main balloon. */
        const val STAGE_MAIN_BALLOON = 50

        /** Player has delivered the main balloon materials to Auguste and needs to prepare the willow basket. */
        const val STAGE_WILLOW_BASKET = 60

        /** Player has built the main balloon and needs to fly it to Taverley. */
        const val STAGE_FLIGHT = 70

        /** Player has flown the balloon to Taverley and can now claim the quest reward from Auguste. */
        const val STAGE_CLAIM_REWARD = 80

        /** Player has completed Enlightened Journey. */
        const val STAGE_COMPLETE = 100

        /** Taverley balloon NPC state: Auguste "returns" to Entrana and Assistant Stan now manages the route from Taverley. */
        const val ATTRIBUTE_TAVERLEY_AUGUSTE_REPLACED = "/save:enlightenedjourney_taverley_auguste_replaced"

        /** Player has heard Augustes post-quest explanation of the expanded balloon network. */
        const val ATTRIBUTE_AUGUSTE_POST_EXPLANATION = "/save:enlightenedjourney_auguste_post_explanation"
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var line = 12

        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Auguste?? on !!Entrana??.", line++)
            line(player, "Minimum Requirements:", line++)
            line(player, "Level 36 Crafting", line++, hasLevelStat(player, Skills.CRAFTING, 36))
            line(player, "Level 30 Farming", line++, hasLevelStat(player, Skills.FARMING, 30))
            line(player, "Level 20 Firemaking", line++, hasLevelStat(player, Skills.FIREMAKING, 20))
            line(player, "20 Quest Points", line, getQuestPoints(player) >= 20)
        }

        if (stage >= STAGE_QUEST_STARTED) {
            line(player, "I have agreed to help Auguste build an !!air balloon??.", line++, stage > STAGE_QUEST_STARTED)
            line(player, "I have no idea what he's talking about.", line++, stage > STAGE_QUEST_STARTED)
            line(player, "Auguste thinks if he pumps hot air into a sack it will rise and", line++, stage > STAGE_QUEST_STARTED)
            line(player, "take us along with it.", line++, stage > STAGE_QUEST_STARTED)
            line(player, "But we're going to run some tests first. Thank goodness.", line++, stage > STAGE_QUEST_STARTED)
        }

        if (stage in STAGE_GATHER_MATERIALS until STAGE_ORIGAMI_BALLOON) {
            line(player, "I need to gather the materials Auguste required:", line++, stage > STAGE_GATHER_MATERIALS)
            line(player, "three sheets of papyrus", line++, stage > STAGE_GATHER_MATERIALS || inInventory(player, Items.PAPYRUS_970, 3))
            line(player, "a ball of wool", line++, stage > STAGE_GATHER_MATERIALS || inInventory(player, Items.BALL_OF_WOOL_1759))
            line(player, "a full sack of potatoes", line++, stage > STAGE_GATHER_MATERIALS || inInventory(player, Items.POTATOES10_5438))
            line(player, "one unlit candle.", line++, stage > STAGE_GATHER_MATERIALS || inInventory(player, Items.CANDLE_36))
        }

        if (stage >= STAGE_ORIGAMI_BALLOON) {
            line(player, "I gathered all the materials Auguste required:", line++, true)
            line(player, "three sheets of papyrus, a ball of wool,", line++, true)
            line(player, "a full sack of potatoes and one unlit candle.", line++, true)
        }

        if (stage in STAGE_ORIGAMI_BALLOON until STAGE_FIRST_EXPERIMENT) {
            line(player, "I need to make the first test balloon with the ball of wool,", line++)
            line(player, "a sheet of papyrus and an unlit candle and then give it to", line++)
            line(player, "Auguste.", line++)
        }

        if (stage >= STAGE_FIRST_EXPERIMENT) {
            line(player, "I made an !!origami balloon??.", line++, true)
            line(player, "Auguste said I could make these any time I want if", line++, true)
            line(player, "I have the materials.", line++, true)
        }

        if (stage >= STAGE_FIRST_EXPERIMENT) {
            line(player, "Auguste conducted the first experiment.", line++, stage > STAGE_FIRST_EXPERIMENT)
            line(player, "There was an awful lot of fire.", line++, stage > STAGE_FIRST_EXPERIMENT)
        }

        if (stage in STAGE_FIRST_EXPERIMENT until STAGE_SECOND_EXPERIMENT) {
            line(player, "I need to give Auguste two sheets of papyrus and a full", line++)
            line(player, "sack of potatoes.", line++)
        }

        if (stage >= STAGE_SECOND_EXPERIMENT) {
            line(player, "Auguste conducted the second experiment.", line++, stage > STAGE_SECOND_EXPERIMENT)
            line(player, "A flash mob appeared. They seem to have a grudge against", line++, stage > STAGE_SECOND_EXPERIMENT)
            line(player, "science.", line++, stage > STAGE_SECOND_EXPERIMENT)
        }

        if (stage in STAGE_MAIN_BALLOON until STAGE_WILLOW_BASKET) {
            line(player, "I need to gather the supplies for Auguste's main balloon:", line++)
            line(player, "red dye", line++, getAttribute(player, ATTRIBUTE_RED_DYE_DELIVERED, false) || inInventory(player, Items.RED_DYE_1763))
            line(player, "yellow dye", line++, getAttribute(player, ATTRIBUTE_YELLOW_DYE_DELIVERED, false) || inInventory(player, Items.YELLOW_DYE_1765))
            line(player, "ten pieces of silk", line++, getAttribute(player, ATTRIBUTE_SILK_DELIVERED, false) || inInventory(player, Items.SILK_950, 10))
            line(player, "a bowl", line++, getAttribute(player, ATTRIBUTE_BOWL_DELIVERED, false) || inInventory(player, Items.BOWL_1923))
            line(player, "eight sandbags", line++, getAttribute(player, ATTRIBUTE_SANDBAGS_DELIVERED, false) || inInventory(player, Items.SANDBAG_9943, 8))
        }

        if (stage in STAGE_WILLOW_BASKET until STAGE_FLIGHT) {
            line(player, "I've given all the materials to Auguste, now I just need to", line++)
            line(player, "use the 12 willow branches to build the basket.", line++)
        }

        if (stage >= STAGE_FLIGHT) {
            line(player, "I gave Auguste all the supplies and made the basket for the", line++, stage > STAGE_FLIGHT)
            line(player, "balloon.", line++, stage > STAGE_FLIGHT)
            line(player, "The balloon is all made and looks impressive!", line++, stage > STAGE_FLIGHT)
            line(player, "Let's hope it doesn't end the way the experiments did.", line++, stage > STAGE_FLIGHT)
        }

        if (stage >= STAGE_CLAIM_REWARD) {
            line(player, "Whew! We survived our first balloon flight.", line++, stage > STAGE_CLAIM_REWARD)
            line(player, "We successfully flew the first balloon to !!Taverley??!", line++, stage > STAGE_CLAIM_REWARD)
            line++
        }

        if (stage >= STAGE_COMPLETE) {
            line(player, "%%QUEST COMPLETE!&&", line++)
            line++
            line(player, "I can now make !!Origami balloons??.", line++)
            line(player, "I can also use the !!balloon transport system??.", line++)
            line(player, "To go to new locations I should speak to !!Auguste?? on", line++)
            line(player, "!!Entrana??.", line)
        }
    }

    override fun hasRequirements(player: Player): Boolean {
        return hasLevelStat(player, Skills.CRAFTING, 36) &&
                hasLevelStat(player, Skills.FARMING, 30) &&
                hasLevelStat(player, Skills.FIREMAKING, 20) &&
                getQuestPoints(player) >= 20
    }

    override fun finish(player: Player) {
        super.finish(player)
        var line = 10

        setInterfaceText(player, "You have completed Enlightened Journey!", 277, 4)
        sendItemZoomOnInterface(player, 277, 5, Items.BOMBER_CAP_9945)

        drawReward(player, "1 Quest Point", line++)
        drawReward(player, "2,000 Crafting XP", line++)
        drawReward(player, "3,000 Farming XP", line++)
        drawReward(player, "1,500 Woodcutting XP", line++)
        drawReward(player, "4,000 Firemaking XP", line++)
        drawReward(player, "Balloon Transport System", line++)
        drawReward(player, "Origami Balloons", line)

        rewardXP(player, Skills.CRAFTING, 2000.0)
        rewardXP(player, Skills.FARMING, 3000.0)
        rewardXP(player, Skills.WOODCUTTING, 1500.0)
        rewardXP(player, Skills.FIREMAKING, 4000.0)

        addItemOrDrop(player, Items.BOMBER_JACKET_9944)
        addItemOrDrop(player, Items.BOMBER_CAP_9945)

        setVarbit(player, VARBIT_QUEST_PROGRESS_2866, QUEST_PROGRESS_COMPLETED_200, true)
        setVarbit(player, VARBIT_ENTRANA_BALLOON_2867, ENTRANA_BALLOON_COMPLETE_2, true)
        setVarbit(player, VARBIT_TAVERLEY_BALLOON_2868, TAVERLEY_BALLOON_AUGUSTE_1, true)
    }

    override fun reset(player: Player) {
        setVarbit(player, VARBIT_QUEST_PROGRESS_2866, QUEST_PROGRESS_NOT_STARTED_0, true)
        setVarbit(player, VARBIT_ENTRANA_BALLOON_2867, BALLOON_ROUTE_LOCKED_0, true)
        setVarbit(player, VARBIT_TAVERLEY_BALLOON_2868, BALLOON_ROUTE_LOCKED_0, true)
        setVarbit(player, VARBIT_CASTLEWARS_BALLOON_2869, BALLOON_ROUTE_LOCKED_0, true)
        setVarbit(player, VARBIT_GRANDTREE_BALLOON_2870, BALLOON_ROUTE_LOCKED_0, true)
        setVarbit(player, VARBIT_CRAFTINGGUILD_BALLOON_2871, BALLOON_ROUTE_LOCKED_0, true)
        setVarbit(player, VARBIT_VARROCK_BALLOON_2872, BALLOON_ROUTE_LOCKED_0, true)
        removeAttributes(
            player, ATTRIBUTE_YELLOW_DYE_DELIVERED,
            ATTRIBUTE_RED_DYE_DELIVERED,
            ATTRIBUTE_SANDBAGS_DELIVERED,
            ATTRIBUTE_SILK_DELIVERED,
            ATTRIBUTE_BOWL_DELIVERED,
            ATTRIBUTE_SAPLING_PLANTED,
            ATTRIBUTE_TAVERLEY_AUGUSTE_REPLACED,
            ATTRIBUTE_AUGUSTE_POST_EXPLANATION
        )
    }

    override fun updateVarps(player: Player) {
        val stage = getQuestStage(player, questName)

        setVarbit(
            player, VARBIT_QUEST_PROGRESS_2866, when {
                stage >= STAGE_COMPLETE -> QUEST_PROGRESS_COMPLETED_200
                stage > 0 -> QUEST_PROGRESS_STARTED_1
                else -> QUEST_PROGRESS_NOT_STARTED_0
            }, true
        )

        setVarbit(player, VARBIT_ENTRANA_BALLOON_2867, if (stage >= STAGE_FLIGHT) ENTRANA_BALLOON_COMPLETE_2 else BALLOON_ROUTE_LOCKED_0, true)
        val taverleyBalloonState = when {
            stage >= STAGE_COMPLETE && getAttribute(player, ATTRIBUTE_TAVERLEY_AUGUSTE_REPLACED, false) -> TAVERLEY_BALLOON_STAN_2
            stage >= STAGE_CLAIM_REWARD -> TAVERLEY_BALLOON_AUGUSTE_1
            else -> BALLOON_ROUTE_LOCKED_0
        }
        setVarbit(player, VARBIT_TAVERLEY_BALLOON_2868, taverleyBalloonState, true)
    }

    override fun newInstance(`object`: Any?): Quest {
        return this
    }
}
