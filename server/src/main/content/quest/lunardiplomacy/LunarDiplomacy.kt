package content.quest.lunardiplomacy

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Lunar Diplomacy (2006): Lokar Searunner wants peace between the Fremennik and the Moon Clan. With the chieftain's
 * seal of passage the pirates of the Lady Zay will sail for Lunar Isle, once the five jinxes a Moon Clan girl left
 * on the ship are found with an emerald lantern and rubbed away. On the isle the Oneiromancer asks for a waking
 * sleep potion, a lunar staff and the eight ceremonial clothes, then sends the player through the brazier into the
 * Dream World: six challenges and a fight with yourself.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2006): stages and step order are the OSRS
 * quest helper's, ids and tiles are this world's, requirements and rewards are the 2009 wiki's. Dialogue is written
 * for this world from the walkthrough, not copied from a transcript. This engine reads any stage of 100 or more as
 * complete and the quest's own config (varbit 2448) runs to 190, so a stage here is half its config value, rounded
 * down (config 145 is stage 72), and complete is 100; the varbit is sent as the config value.
 */
@Initializable
class LunarDiplomacy : Quest(Quests.LUNAR_DIPLOMACY, 85, 84, 2, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 823
        const val VARBIT = 2448
        const val VARBIT_COMPLETE = 190

        const val STARTED = 5             // config 10. Lokar: get a seal of passage from Brundt
        const val GOT_SEAL = 10           // 20. Brundt gave the seal: back to Lokar
        const val AT_COVE = 15            // 30. at Pirates' Cove: ask Captain Bentley to sail
        const val TALK_JACK = 20          // 40. the ship went in a circle: the navigator
        const val TALK_BENTLEY_AGAIN = 22 // 45. Jack says nothing is wrong
        const val TALK_JACK_AGAIN = 25    // 50. Bentley: check again
        const val TALK_SHULTZ = 30        // 60. a jinx: ask the crew, the lookout first
        const val TALK_BURNS = 35         // 70
        const val TALK_LEE = 40           // 80
        const val TALK_DAVEY = 45         // 90
        const val TALK_CABIN_BOY = 50     // 100
        const val SYMBOLS = 55            // 110 to 118: two for every symbol rubbed away
        const val SET_SAIL = 60           // 120. all five gone: Bentley can sail
        const val ARRIVED = 62            // 125. on Lunar Isle
        const val TALK_ONEIROMANCER = 65  // 130
        const val TALK_YAGA = 67          // 135. the waking sleep potion: Baba Yaga
        const val MAKE_POTION = 70        // 140
        const val MAKE_STAFF = 72         // 145. a dramen staff through the four altars
        const val GET_CLOTHES = 77        // 155. the eight ceremonial clothes
        const val ENTER_DREAM = 80        // 160. soaked kindling in the lit brazier
        const val IN_DREAM = 82           // 165. talk to the Ethereal being
        const val CHALLENGES = 85         // 170. the six challenges
        const val FIGHT_ME = 87           // 175
        const val DEFEATED_ME = 90        // 180. back to the Oneiromancer
        const val COMPLETE = 100          // 190

        // The jinxes rubbed away (bits 0 to 4), the errands heard, and the Dream World's six challenges
        const val ATTR_SYMBOLS = "/save:lunar:symbols"
        const val ATTR_METEORA = "/save:lunar:meteora"
        const val ATTR_SELENE = "/save:lunar:selene"
        const val ATTR_RIMAE = "/save:lunar:rimae"
        const val ATTR_RACE = "/save:lunar:race"
        const val ATTR_NUMBERS = "/save:lunar:numbers"   // sequences solved, 6 to finish
        const val ATTR_MIMIC = "/save:lunar:mimic"       // emotes copied, 5 to finish
        const val ATTR_CHANCE = "/save:lunar:chance"     // totals rolled, 5 to finish
        const val ATTR_MEMORY = "/save:lunar:memory"
        const val ATTR_TREES = "/save:lunar:trees"

        const val NUMBERS_NEEDED = 6
        const val MIMIC_NEEDED = 5
        const val CHANCE_NEEDED = 5

        fun stage(player: Player) = getQuestStage(player, Quests.LUNAR_DIPLOMACY)
        fun setStage(player: Player, stage: Int) { if (stage(player) in 1 until stage) setQuestStage(player, Quests.LUNAR_DIPLOMACY, stage) }
        /** Started and not finished: the part of the quest where the Moon Clan still has to be won over. */
        fun inProgress(player: Player) = stage(player) in 1 until COMPLETE
        fun symbolsLeft(player: Player) = 5 - Integer.bitCount(getAttribute(player, ATTR_SYMBOLS, 0))

        /** The quest's own config value for a stage: the odd ones (45, 125, 135, 145, 155, 165, 175) lose their 5 to the halving. */
        fun configValue(stage: Int, symbolsGone: Int = 0): Int = when {
            stage >= COMPLETE -> VARBIT_COMPLETE
            stage == SYMBOLS -> 110 + 2 * symbolsGone.coerceIn(0, 4)
            stage in intArrayOf(TALK_BENTLEY_AGAIN, ARRIVED, TALK_YAGA, MAKE_STAFF, GET_CLOTHES, IN_DREAM, FIGHT_ME) -> stage * 2 + 1
            else -> stage * 2
        }

        fun raceDone(player: Player) = getAttribute(player, ATTR_RACE, false)
        fun numbersDone(player: Player) = getAttribute(player, ATTR_NUMBERS, 0) >= NUMBERS_NEEDED
        fun mimicDone(player: Player) = getAttribute(player, ATTR_MIMIC, 0) >= MIMIC_NEEDED
        fun chanceDone(player: Player) = getAttribute(player, ATTR_CHANCE, 0) >= CHANCE_NEEDED
        fun memoryDone(player: Player) = getAttribute(player, ATTR_MEMORY, false)
        fun treesDone(player: Player) = getAttribute(player, ATTR_TREES, false)
        fun challengesLeft(player: Player): List<String> = listOfNotNull(
            "the race".takeUnless { raceDone(player) }, "the numbers".takeUnless { numbersDone(player) },
            "the mimic".takeUnless { mimicDone(player) }, "the game of chance".takeUnless { chanceDone(player) },
            "the cloud path".takeUnless { memoryDone(player) }, "the trees".takeUnless { treesDone(player) })
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Lokar Searunner?? on", ln++)
            line(player, "the westernmost dock of !!Rellekka??. I need to have completed:", ln++)
            line(player, "!!The Fremennik Trials??", ln++, isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS))
            line(player, "!!Lost City??", ln++, isQuestComplete(player, Quests.LOST_CITY))
            line(player, "!!Rune Mysteries??", ln++, isQuestComplete(player, Quests.RUNE_MYSTERIES))
            line(player, "!!Shilo Village??", ln++, isQuestComplete(player, Quests.SHILO_VILLAGE))
            ln++
            line(player, "I also need:", ln++)
            for ((skill, level) in REQUIRED_SKILLS) {
                line(player, "!!Level $level ${Skills.SKILL_NAME[skill]}??", ln++, getStatLevel(player, skill) >= level)
            }
            line(player, "and to be able to defeat !!level 111 enemies??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Lokar Searunner wants peace between the Fremennik and", ln++, true)
        line(player, "the Moon Clan, and asked me to go to Lunar Isle.", ln++, true)
        if (at == STARTED) {
            line(player, "I need a !!Seal of Passage?? from !!Brundt the Chieftain?? in the", ln++)
            line(player, "!!Rellekka?? longhall, or the Moon Clan won't speak to me.", ln++)
        }
        if (at >= GOT_SEAL) line(player, "Brundt gave me a Seal of Passage.", ln++, true)
        if (at == GOT_SEAL) line(player, "I should go back to !!Lokar?? on the docks.", ln++)
        if (at >= AT_COVE) line(player, "Lokar took me to Pirates' Cove, where the Lady Zay is moored.", ln++, true)
        if (at == AT_COVE) line(player, "I should ask !!Captain Bentley?? to sail for !!Lunar Isle??.", ln++)
        if (at in TALK_JACK until SET_SAIL) {
            line(player, "The ship sailed in a circle and came back to the cove.", ln++, true)
            when (at) {
                TALK_JACK -> line(player, "I should ask the navigator, !!'Bird's-Eye' Jack??, below deck.", ln++)
                TALK_BENTLEY_AGAIN -> line(player, "Jack says nothing is wrong. I should tell !!Captain Bentley??.", ln++)
                TALK_JACK_AGAIN -> line(player, "The captain wants !!'Bird's-Eye' Jack?? to check again.", ln++)
                TALK_SHULTZ -> {
                    line(player, "Jack says the ship is jinxed. I should ask the crew, starting", ln++)
                    line(player, "with the lookout, !!'Eagle-eye' Shultz??, on the main deck.", ln++)
                }
                TALK_BURNS -> line(player, "I should ask the cook, !!'Beefy' Burns??, on the bottom deck.", ln++)
                TALK_LEE -> line(player, "I should ask !!'Lecherous' Lee?? on the top deck.", ln++)
                TALK_DAVEY -> line(player, "I should ask !!First mate 'Davey-boy'?? on the main deck.", ln++)
                TALK_CABIN_BOY -> line(player, "Everything points at the !!Cabin boy?? on the top deck.", ln++)
                else -> {
                    line(player, "The Cabin boy let a Moon Clan girl hide five jinxes on the", ln++, true)
                    line(player, "ship. A lit !!emerald lantern?? shows them: something big and", ln++)
                    line(player, "metal, a wall, a container, a crate and a support.", ln++)
                    line(player, "!!${symbolsLeft(player)}?? still to rub away.", ln++)
                }
            }
        }
        if (at >= SET_SAIL) line(player, "I rubbed away all five jinxes on the ship.", ln++, true)
        if (at == SET_SAIL) line(player, "!!Captain Bentley?? can sail for !!Lunar Isle?? now.", ln++)
        if (at >= ARRIVED) line(player, "The Lady Zay brought me to Lunar Isle.", ln++, true)
        if (at == ARRIVED || at == TALK_ONEIROMANCER) {
            line(player, "I should find the !!Oneiromancer?? in the south-east of the", ln++)
            line(player, "isle, keeping my !!Seal of Passage?? with me.", ln++)
        }
        if (at >= TALK_YAGA) {
            line(player, "The Oneiromancer will send me into the Dream World if I", ln++, true)
            line(player, "bring a potion, a staff and ceremonial clothes.", ln++, true)
        }
        if (at == TALK_YAGA) {
            line(player, "First the !!waking sleep potion??: !!Baba Yaga??, in the house", ln++)
            line(player, "on chicken legs in the north of the village, knows it.", ln++)
        }
        if (at == MAKE_POTION) {
            line(player, "Baba Yaga gave me a vial. Fill it with !!water??, add !!guam??", ln++)
            line(player, "and !!marrentill??, then a !!ground suqah tooth??, and show the", ln++)
            line(player, "!!Oneiromancer??.", ln++)
        }
        if (at >= MAKE_STAFF) line(player, "I made the waking sleep potion.", ln++, true)
        if (at == MAKE_STAFF) {
            line(player, "Next the !!lunar staff??: a !!dramen staff?? used on the !!air??,", ln++)
            line(player, "!!fire??, !!water?? and !!earth?? altars, in that order.", ln++)
        }
        if (at >= GET_CLOTHES) line(player, "I made the lunar staff.", ln++, true)
        if (at == GET_CLOTHES) {
            line(player, "Last the ceremonial clothes, to show the !!Oneiromancer??:", ln++)
            line(player, "!!helm?? (ore from the mine in the north-east, smelted and", ln++)
            line(player, "smithed), !!cape?? (Pauline Polaris), !!amulet?? (Meteora),", ln++)
            line(player, "!!ring?? (Selene), !!torso, legs, gloves and boots?? (suqah", ln++)
            line(player, "hides tanned by Rimae Sirsalis, then needle and thread).", ln++)
        }
        if (at >= ENTER_DREAM) line(player, "I showed the Oneiromancer all the ceremonial clothes.", ln++, true)
        if (at == ENTER_DREAM) {
            line(player, "Wearing them all with the staff, I should pour the !!potion??", ln++)
            line(player, "on the !!kindling??, light the !!brazier?? in the west of the", ln++)
            line(player, "village and put the soaked kindling in it.", ln++)
        }
        if (at == IN_DREAM) line(player, "I am in the Dream World. I should talk to the !!Ethereal Man??.", ln++)
        if (at == CHALLENGES) {
            line(player, "I must pass six challenges in the Dream World. Still to do:", ln++)
            for (left in challengesLeft(player)) line(player, "!!$left??", ln++)
            if (challengesLeft(player).isEmpty()) line(player, "None: I should talk to the !!Ethereal Man??.", ln++)
        }
        if (at >= FIGHT_ME) line(player, "I passed all six challenges of the Dream World.", ln++, true)
        if (at == FIGHT_ME) line(player, "The last challenge is to defeat !!myself??.", ln++)
        if (at >= DEFEATED_ME) line(player, "I defeated myself in the Dream World.", ln++, true)
        if (at == DEFEATED_ME) {
            line(player, "I should leave by the lectern and tell the !!Oneiromancer??.", ln++)
        }
        if (at >= COMPLETE) {
            line(player, "The Oneiromancer welcomed me as a friend of the Moon Clan.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Lunar Diplomacy!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, LunarItems.LUNAR_STAFF, 240)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "5,000 Magic XP", ln++)
        drawReward(player, "5,000 Runecrafting XP", ln++)
        drawReward(player, "50 astral runes", ln++)
        drawReward(player, "The Lunar spellbook, Lunar Isle", ln++)
        drawReward(player, "and the Astral Altar", ln++)
        rewardXP(player, Skills.MAGIC, 5000.0)
        rewardXP(player, Skills.RUNECRAFTING, 5000.0)
        addItemOrDrop(player, LunarItems.ASTRAL_RUNE, 50)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS) && isQuestComplete(player, Quests.LOST_CITY) &&
            isQuestComplete(player, Quests.RUNE_MYSTERIES) && isQuestComplete(player, Quests.SHILO_VILLAGE) &&
            REQUIRED_SKILLS.all { (skill, level) -> getStatLevel(player, skill) >= level }

    /** The quest starts at its own first config value, not the engine's default. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest list reads the quest's own varbit. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, configValue(stage, 5 - symbolsLeft(player)), true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

val REQUIRED_SKILLS = listOf(Skills.CRAFTING to 61, Skills.DEFENCE to 40, Skills.FIREMAKING to 49, Skills.HERBLORE to 5,
    Skills.MAGIC to 65, Skills.MINING to 60, Skills.WOODCUTTING to 55)

/** The quest's items, people and objects on this world (cache ids, each confirmed against the knowledge dump). */
object LunarItems {
    const val SEAL_OF_PASSAGE = 9083
    const val BULLSEYE_LANTERN = 4548       // unlit, with oil
    const val BULLSEYE_LANTERN_LIT = 4550
    const val EMERALD_LENS = 9066
    const val EMERALD_LANTERN = 9064
    const val EMERALD_LANTERN_LIT = 9065
    const val DREAM_LOG = 9067
    const val ASTRAL_RUNE = 9075
    const val LUNAR_ORE = 9076
    const val LUNAR_BAR = 9077
    const val SUQAH_TOOTH = 9079
    const val SUQAH_HIDE = 9080
    const val SUQAH_LEATHER = 9081
    const val GROUND_TOOTH = 9082
    const val LUNAR_STAFF = 9084
    const val EMPTY_VIAL = 9085
    const val VIAL_OF_WATER = 9086
    const val WAKING_SLEEP_VIAL = 9087
    const val GUAM_VIAL = 9088
    const val MARR_VIAL = 9089
    const val GUAM_MARR_VIAL = 9090
    const val STAFF_PT1 = 9091
    const val STAFF_PT2 = 9092
    const val STAFF_PT3 = 9093
    const val KINDLING = 9094
    const val SOAKED_KINDLING = 9095
    const val LUNAR_HELM = 9096
    const val LUNAR_TORSO = 9097
    const val LUNAR_LEGS = 9098
    const val LUNAR_GLOVES = 9099
    const val LUNAR_BOOTS = 9100
    const val LUNAR_CAPE = 9101
    const val LUNAR_AMULET = 9102
    const val SPECIAL_TIARA = 9103
    const val LUNAR_RING = 9104
    const val DRAMEN_STAFF = 772
    const val GUAM = 249
    const val MARRENTILL = 251
    const val PESTLE = 233
    const val TINDERBOX = 590
    const val SPADE = 952
    const val NEEDLE = 1733
    const val THREAD = 1734
    const val HAMMER = 2347
    const val BRONZE_AXE = 1351
    const val COINS = 995

    /** The eight ceremonial clothes, in the order the Oneiromancer names them. */
    val CLOTHES = intArrayOf(LUNAR_HELM, LUNAR_CAPE, LUNAR_AMULET, LUNAR_RING, LUNAR_TORSO, LUNAR_LEGS, LUNAR_GLOVES, LUNAR_BOOTS)
    val CLOTHES_NAMES = arrayOf("helm", "cape", "amulet", "ring", "torso", "legs", "gloves", "boots")
    /** What suqah leather is sewn into, in order. */
    val SEWN = intArrayOf(LUNAR_TORSO, LUNAR_LEGS, LUNAR_GLOVES, LUNAR_BOOTS)
}

object LunarNpcs {
    const val ETHEREAL_MAN = 4501
    const val ETHEREAL_LADY = 4502
    const val NUMERATOR = 4503
    const val EXPERT = 4504
    const val PERCEPTIVE = 4505
    const val GUIDE = 4506
    const val FLUKE = 4507
    const val MIMIC = 4508
    const val ME_MALE = 4509
    const val ME_FEMALE = 4510
    const val ONEIROMANCER = 4511
    const val BABA_YAGA = 4513
    const val PAULINE = 4514
    const val METEORA = 4515
    const val SELENE = 4517
    const val RIMAE = 4518
    val SUQAH = intArrayOf(4527, 4528, 4529, 4530, 4531, 4532, 4533)
    const val LOKAR_RELLEKKA = 4537
    const val CABIN_BOY = 4539
    const val BENTLEY = 4540
    const val BURNS = 4541
    const val SHULTZ = 4542
    const val DAVEY = 4543
    const val JACK = 4544
    const val LEE = 4556
}
