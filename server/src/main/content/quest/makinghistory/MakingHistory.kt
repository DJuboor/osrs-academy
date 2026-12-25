package content.quest.makinghistory

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Main varbit 1383 complete value 4 (helper only shows 0-3).
 * - 1384 value 3 = journal in hand (helper uses 2 = chest, 4 = handed in); 1385: 1 = snubbed by Dron, 2 = briefed by
 *   Blanin (helper accepts 1 or 2); 1386: 2 = asked, 4 = forgiven.
 * - Letters: 6756 to the king, 6757 to Jorral (RuneLite LETTER1/LETTER2).
 * - Wrappers: 2933 = Melina (varbit 1387), 2936 = Droalak (1388) from dump.npc; consts misname them (JORRAL_2933,
 *   MELINA_2936).
 * - Quest dig tile 2442,3140 (helper; quick guide map 2442,3139), accepted within 1 step.
 * - Treasure loot: ores and essence given noted; tiles are OSRS's (RS later moved some).
 * - Cutscene camera positions are mine (no source gives them); Droalak spawn tile walkability not checked.
 */

/**
 * Making History (2005): Jorral wants the outpost north-west of West Ardougne saved from King Lathas' alchemists' lab.
 * Three people know its history, in any order: Erin the silver merchant lends his great grandfather's enchanted key,
 * which leads to a buried chest north of Castle Wars holding Drozal's journal; the ghost Droalak in Port Phasmatys
 * trades his scroll for a strung sapphire amulet taken to his wife Melina; the warrior Dron in Rellekka tells of the
 * Great Battle once his brother Blanin has said what Dron will ask. Jorral writes to the king, Lathas writes back.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2005). Dialogue is the OSRS transcript's, word
 * for word (`archive/online/osrs/transcripts-quests/Transcript_Making History.wikitext`; the books, displays and
 * the NPCs' own transcripts are under `archive/online/osrs/making-history-extra/`). The step order and the progress
 * varbits are the OSRS quest helper's and RuneLite's (varp 604: 1383 the main progress, 1384 the trader, 1385 the
 * warrior, 1386 the ghost, 1387/1388 Melina's and Droalak's presence, 1390 the museum), which this cache shares:
 * its NPC 2933/2936 wrappers and the museum displays switch on 1387, 1388 and 1390. The quest's stage here is the
 * main progress (1, 2, 3; 100 complete, sent as 4); each branch keeps its own saved attribute and its varbit.
 */
@Initializable
class MakingHistory : Quest(Quests.MAKING_HISTORY, 86, 85, 3, VARP, VARBIT_MAIN, 0, 1, MAIN_COMPLETE) {

    companion object {
        const val VARP = 604
        const val VARBIT_MAIN = 1383
        const val VARBIT_TRADER = 1384
        const val VARBIT_WARRIOR = 1385
        const val VARBIT_GHOST = 1386
        const val VARBIT_MELINA_GONE = 1387
        const val VARBIT_DROALAK_GONE = 1388
        const val VARBIT_MUSEUM = 1390
        const val MAIN_COMPLETE = 4

        const val STARTED = 1          // Jorral: find the three people
        const val LETTER_TO_KING = 2   // Jorral's letter for King Lathas
        const val LETTER_TO_JORRAL = 3 // the king's reply for Jorral
        const val COMPLETE = 100

        // Erin's branch (varbit 1384)
        const val TRADER_KEY = 1       // Erin lent the key
        const val TRADER_CHEST = 2     // dug up the chest
        const val TRADER_JOURNAL = 3   // opened the chest: the journal
        const val TRADER_DONE = 4      // Jorral has read the journal
        // Dron's branch (varbit 1385)
        const val WARRIOR_SNUBBED = 1  // Dron sent you to his brother
        const val WARRIOR_BRIEFED = 2  // Blanin told you what Dron will ask
        const val WARRIOR_ANSWERED = 3 // Dron told of the Great Battle
        const val WARRIOR_DONE = 4     // told Jorral
        // Droalak's branch (varbit 1386)
        const val GHOST_ASKED = 2      // Droalak wants Melina to have a strung sapphire amulet
        const val GHOST_FORGIVEN = 4   // Melina took the amulet and passed on
        const val GHOST_SCROLL = 5     // Droalak gave the scroll
        const val GHOST_DONE = 6       // Jorral has read the scroll

        const val ATTR_TRADER = "/save:makinghistory:trader"
        const val ATTR_WARRIOR = "/save:makinghistory:warrior"
        const val ATTR_GHOST = "/save:makinghistory:ghost"
        const val ATTR_DROALAK_RESTED = "/save:makinghistory:droalak-rested"

        const val KEY = Items.ENCHANTED_KEY_6754
        const val JOURNAL = Items.JOURNAL_6755
        const val LETTER_FOR_KING = Items.LETTER_6756
        const val LETTER_FOR_JORRAL = Items.LETTER_6757
        const val SCROLL = Items.SCROLL_6758
        const val CHEST = Items.CHEST_6759

        fun stage(player: Player) = getQuestStage(player, Quests.MAKING_HISTORY)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MAKING_HISTORY, stage) }

        fun trader(player: Player) = getAttribute(player, ATTR_TRADER, 0)
        fun warrior(player: Player) = getAttribute(player, ATTR_WARRIOR, 0)
        fun ghost(player: Player) = getAttribute(player, ATTR_GHOST, 0)
        fun setTrader(player: Player, v: Int) { setAttribute(player, ATTR_TRADER, v); sync(player) }
        fun setWarrior(player: Player, v: Int) { setAttribute(player, ATTR_WARRIOR, v); sync(player) }
        fun setGhost(player: Player, v: Int) { setAttribute(player, ATTR_GHOST, v); sync(player) }
        fun allReported(player: Player) = trader(player) == TRADER_DONE && warrior(player) == WARRIOR_DONE && ghost(player) == GHOST_DONE

        /** Every progress varbit from the saved state; the NPC wrappers and the museum read them. */
        fun sync(player: Player) {
            val stage = stage(player)
            setVarbit(player, VARBIT_MAIN, if (stage >= COMPLETE) MAIN_COMPLETE else stage, true)
            setVarbit(player, VARBIT_TRADER, trader(player), true)
            setVarbit(player, VARBIT_WARRIOR, warrior(player), true)
            setVarbit(player, VARBIT_GHOST, ghost(player), true)
            setVarbit(player, VARBIT_MELINA_GONE, if (ghost(player) >= GHOST_FORGIVEN || stage >= COMPLETE) 1 else 0, true)
            setVarbit(player, VARBIT_DROALAK_GONE, if (getAttribute(player, ATTR_DROALAK_RESTED, false)) 1 else 0, true)
            setVarbit(player, VARBIT_MUSEUM, if (stage >= COMPLETE) 1 else 0, true)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Jorral?? at the !!outpost??", ln++)
            line(player, "north-west of !!West Ardougne??.", ln++)
            line(player, "I will need to have completed:", ln++)
            line(player, "!!Priest in Peril??", ln++, isQuestComplete(player, Quests.PRIEST_IN_PERIL))
            line(player, "!!The Restless Ghost??", ln++, isQuestComplete(player, Quests.THE_RESTLESS_GHOST))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Jorral asked me to uncover the history of the outpost so", ln++, at > STARTED)
        line(player, "King Lathas will not tear it down for his alchemists' lab.", ln++, at > STARTED)
        ln++
        if (at == STARTED) {
            val t = trader(player)
            when {
                t == 0 -> line(player, "!!Erin??, a silver trader in !!East Ardougne??, may know something.", ln++)
                t == TRADER_KEY -> {
                    line(player, "Erin lent me his great grandfather's !!enchanted key??. It", ln++)
                    line(player, "changes temperature as I walk: it may lead to his belongings.", ln++)
                }
                t == TRADER_CHEST -> line(player, "The key led me to a buried !!chest??. I should open it.", ln++)
                t == TRADER_JOURNAL -> line(player, "The chest held a !!journal??. I should show it to !!Jorral??.", ln++)
                else -> line(player, "Jorral has read the journal Erin's key led me to.", ln++, true)
            }
            val g = ghost(player)
            when {
                g == 0 -> line(player, "A ghost named !!Droalak?? haunts !!Port Phasmatys??.", ln++)
                g < GHOST_FORGIVEN -> {
                    line(player, "Droalak wants his wife !!Melina?? to have a !!strung sapphire??", ln++)
                    line(player, "!!amulet??, like the one he gave her when he left.", ln++)
                }
                g == GHOST_FORGIVEN -> line(player, "Melina has forgiven him. I should tell !!Droalak??.", ln++)
                g == GHOST_SCROLL -> line(player, "Droalak gave me a !!scroll??. I should take it to !!Jorral??.", ln++)
                else -> line(player, "Jorral has read Droalak's scroll.", ln++, true)
            }
            val w = warrior(player)
            when {
                w < WARRIOR_BRIEFED -> line(player, "The warrior !!Dron?? in !!Rellekka?? studies wars; his brother !!Blanin?? may help.", ln++)
                w == WARRIOR_BRIEFED -> line(player, "Blanin told me what !!Dron?? will ask. I should be firm with him.", ln++)
                w == WARRIOR_ANSWERED -> line(player, "Dron told me of the Great Battle. I should tell !!Jorral??.", ln++)
                else -> line(player, "I have told Jorral what Dron said.", ln++, true)
            }
            if (allReported(player)) {
                ln++
                line(player, "I should talk to !!Jorral?? again.", ln++)
            }
        }
        if (at == LETTER_TO_KING) {
            line(player, "Jorral has written to the king. I must take his !!letter?? to", ln++)
            line(player, "!!King Lathas?? in his castle in !!East Ardougne??.", ln++)
        }
        if (at == LETTER_TO_JORRAL) {
            line(player, "King Lathas has replied. I must take his !!letter?? back to", ln++)
            line(player, "!!Jorral?? at the outpost.", ln++)
        }
        if (at >= COMPLETE) {
            line(player, "The king agreed to make the outpost into a museum.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Making History Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, KEY, 230)
        drawReward(player, "3 Quest Points", ln++)
        drawReward(player, "1,000 Crafting XP", ln++)
        drawReward(player, "1,000 Prayer XP", ln++)
        drawReward(player, "750 coins", ln++)
        drawReward(player, "An enchanted key", ln++)
        drawReward(player, "Access to the outpost's museum", ln++)
        rewardXP(player, Skills.CRAFTING, 1000.0)
        rewardXP(player, Skills.PRAYER, 1000.0)
        platform.market.CoinFlow.pay(player, "quests", 750)
        sync(player)
    }

    /** Quest.start would set stage 10; this quest's stage is its main progress varbit, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.PRIEST_IN_PERIL) && isQuestComplete(player, Quests.THE_RESTLESS_GHOST)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) = sync(player)

    override fun newInstance(`object`: Any?): Quest = this
}
