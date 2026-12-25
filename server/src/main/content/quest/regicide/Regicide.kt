package content.quest.regicide

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Regicide (2004): King Lathas sends you through the reopened Well of Voyage into Tirannwn to kill his brother Tyras.
 * Lord Iorwerth's elves point you at the camp, a barrel bomb from the Big Book of Bangs burns it, and Iorwerth's letter
 * home turns out to be a note about the Dark Lord. Follows Underground Pass; Roving Elves and the Arandar pass follow it.
 *
 * Stages run in the order the forest is walked. The bomb's ingredients are items, not stages. Nothing in this cache is
 * varbit-driven, so the scenes (Idris at the cave, the catapult) are scripted message sequences with temporary NPCs.
 *
 * Sources: the 2009-02 wiki article, the 2009 video transcript (upstream issue 1370) and the OSRS wiki transcript for
 * the lines the video skipped.
 */
@Initializable
class Regicide : Quest(Quests.REGICIDE, 104, 103, 3, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: 0 not started, 1-14 in progress, 15 complete (what the quest list colours by). */
        const val VARP = 328
        const val VARP_COMPLETE = 15

        // Stages, in the order the quest is walked
        const val STARTED = 10          // King Lathas: through the pass and the Well of Voyage; Koftik waits by the well
        const val MET_ELVES = 15        // Morvran and Essyllt met you outside the cave: find Lord Iorwerth in the north west
        const val MET_IORWERTH = 20     // Iorwerth sent you to his tracker at Tyras's old camp
        const val TRACKER_REFUSED = 25  // the tracker wants proof you come from Iorwerth
        const val HAVE_PENDANT = 30     // Iorwerth gave the crystal pendant
        const val TRACKER_HELPING = 35  // the tracker is searching the east side; you take the west end of the camp
        const val FOUND_TRACKS = 40     // footprints lead west into impassable woodland
        const val FOREST_LORE = 45      // the tracker told you how to pass dense forest
        const val FOUND_CAMP = 50       // General Hining: the camp is found; tell Iorwerth
        const val HAVE_BOOK = 55        // Iorwerth gave the Big Book of Bangs
        const val BOMB_PLAN = 60        // Iorwerth: use one of Tyras's own catapults, and bring a tinderbox
        const val TYRAS_DEAD = 70       // the bomb flew; the camp burned
        const val HAVE_LETTER = 80      // Iorwerth's letter for King Lathas, and the Arandar pass is yours
        const val LETTER_READ = 90      // Arianwyn broke the seal on the way to Lathas
        const val COMPLETE = 100

        // Saved attributes
        const val ATTR_STEW = "/save:reg:stew"            // Koftik fed you by the well
        const val ATTR_AMBUSH = "/save:reg:ambush"        // the Tyras guard at the forest's edge is dead
        const val ATTR_GUARD_FED = "/save:reg:guard-fed"  // the catapult guard has his rabbit and is eating

        const val AGILITY_FOR_FOREST = 56

        fun stage(player: Player) = getQuestStage(player, Quests.REGICIDE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.REGICIDE, stage) }
        fun started(player: Player) = stage(player) >= STARTED
        /** Underground Pass done and Crafting 10 (for the strip of cloth); Agility 56 is only recommended. */
        fun canStart(player: Player) = hasRequirement(player, QuestReq(QuestRequirements.UNDERGROUND_PASS), false) && getStatLevel(player, Skills.CRAFTING) >= 10
        fun hasPendant(player: Player) = inInventory(player, Items.CRYSTAL_PENDANT_3208) || inEquipment(player, Items.CRYSTAL_PENDANT_3208)
        /** Dense forest opens once the tracker has explained it, or after the quest; Agility 56 either way. */
        fun canPassForest(player: Player) = stage(player) >= FOREST_LORE && getDynLevel(player, Skills.AGILITY) >= AGILITY_FOR_FOREST
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!King Lathas?? in", ln++)
            line(player, "!!Ardougne Castle??, once his magi have reopened the Well of Voyage.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Underground Pass??", ln++, hasRequirement(player, QuestReq(QuestRequirements.UNDERGROUND_PASS), false))
            line(player, "Level 10 Crafting", ln++, getStatLevel(player, Skills.CRAFTING) >= 10)
            line(player, "Level 56 Agility is recommended for the forest.", ln++)
            line(player, "I must be able to defeat a !!level 110 Tyras guard??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        if (stage >= STARTED) {
            line(player, "!!King Lathas?? wants his brother !!Tyras?? dead. I am to go", ln++, stage >= MET_ELVES)
            line(player, "through the Underground Pass and the !!Well of Voyage??; the", ln++, stage >= MET_ELVES)
            line(player, "elves will meet me on the other side.", ln++, stage >= MET_ELVES)
            ln++
        }
        if (stage >= MET_ELVES) {
            line(player, "Two elves met me outside the cave. I should speak to their", ln++, stage >= MET_IORWERTH)
            line(player, "lord, !!Iorwerth??, at his camp in the north west of the forest.", ln++, stage >= MET_IORWERTH)
            ln++
        }
        if (stage >= MET_IORWERTH) {
            line(player, "Lord Iorwerth has a !!tracker?? at Tyras's old camp, south east", ln++, stage >= TRACKER_HELPING)
            line(player, "of his, north of the poisoned lake. I should join him.", ln++, stage >= TRACKER_HELPING)
            if (stage == TRACKER_REFUSED) line(player, "The tracker wants proof that Iorwerth sent me.", ln++)
            if (stage == HAVE_PENDANT) line(player, "Iorwerth gave me his !!crystal pendant?? to show the tracker.", ln++)
            ln++
        }
        if (stage >= TRACKER_HELPING) {
            line(player, "The tracker searches the east side of the old camp; I am to", ln++, stage >= FOUND_TRACKS)
            line(player, "check the !!west end?? and tell him what I find.", ln++, stage >= FOUND_TRACKS)
            ln++
        }
        if (stage >= FOUND_TRACKS) {
            line(player, "Footprints lead west into dense woodland I cannot pass.", ln++, stage >= FOREST_LORE)
            ln++
        }
        if (stage >= FOREST_LORE) {
            line(player, "The tracker says the forest is not as dense as it looks: with", ln++, stage >= FOUND_CAMP)
            line(player, "a closer look (and level 56 Agility) I can find ways through.", ln++, stage >= FOUND_CAMP)
            line(player, "I should follow the tracks to !!Tyras's camp??.", ln++, stage >= FOUND_CAMP)
            ln++
        }
        if (stage >= FOUND_CAMP) {
            line(player, "I found the camp south of the elves', and its !!General Hining??.", ln++, stage >= HAVE_BOOK)
            line(player, "The king sees no one. I should tell !!Lord Iorwerth??.", ln++, stage >= HAVE_BOOK)
            ln++
        }
        if (stage >= HAVE_BOOK) {
            line(player, "Iorwerth gave me the !!Big Book of Bangs??: a barrel bomb of", ln++, stage >= TYRAS_DEAD)
            line(player, "!!naphtha?? (coal tar from the poisoned lake, distilled at the", ln++, stage >= TYRAS_DEAD)
            line(player, "Rimmington chemist's still with coal), !!quicklime?? (limestone", ln++, stage >= TYRAS_DEAD)
            line(player, "heated in a furnace, then ground into a pot), !!ground sulphur??", ln++, stage >= TYRAS_DEAD)
            line(player, "from the lake's shore, and a !!strip of cloth?? for a fuse.", ln++, stage >= TYRAS_DEAD)
            if (stage >= BOMB_PLAN && stage < TYRAS_DEAD) {
                line(player, "Iorwerth says to fire it from one of Tyras's own !!catapults??,", ln++)
                line(player, "and to bring a !!tinderbox?? for the fuse.", ln++)
            }
            ln++
        }
        if (stage >= TYRAS_DEAD) {
            line(player, "The bomb flew true and the king's tent went up in flames.", ln++, stage >= HAVE_LETTER)
            line(player, "I should report to !!Lord Iorwerth??.", ln++, stage >= HAVE_LETTER)
            ln++
        }
        if (stage >= HAVE_LETTER) {
            line(player, "Iorwerth gave me a !!letter?? for King Lathas as proof, and", ln++, stage >= COMPLETE)
            line(player, "opened the pass of !!Arandar?? in the north east of the forest.", ln++, stage >= COMPLETE)
            ln++
        }
        if (stage >= LETTER_READ) {
            line(player, "An elf, !!Arianwyn??, opened the letter: Lathas and Iorwerth", ln++, stage >= COMPLETE)
            line(player, "serve a Dark Lord. I am to deliver it and act as if nothing", ln++, stage >= COMPLETE)
            line(player, "happened.", ln++, stage >= COMPLETE)
            ln++
        }
        if (stage >= COMPLETE) {
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Regicide Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.BARREL_BOMB_3219, 230)
        drawReward(player, "3 Quest Points", ln++)
        drawReward(player, "13,750 Agility XP", ln++)
        drawReward(player, "15,000 coins", ln++)
        drawReward(player, "Access to Tirannwn, Arandar and Port Tyras", ln++)
        drawReward(player, "The dragon halberd from Tyras Camp", ln++)
        rewardXP(player, Skills.AGILITY, 13750.0)
        platform.market.CoinFlow.pay(player, "quests", 15000)
    }

    override fun hasRequirements(player: Player) = canStart(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        val value = when { stage == 0 -> 0; stage >= COMPLETE -> VARP_COMPLETE; else -> minOf(14, maxOf(1, stage / 7)) }
        setVarp(player, VARP, value, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
