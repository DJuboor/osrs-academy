package content.quest.mourningsendpartii

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Mourning's End Part II, The Temple of Light (2005): the mourners' dig team has found the temple Lord Iorwerth is
 * after. Arianwyn has its dead safeguard crystal copied, and the copy has to be charged at the Death Altar behind
 * the temple's light doors: six settings of mirrors and crystals in its pillars (see [LightTemple]).
 *
 * Built by the content README's method for a quest with no 2004 script: steps, option labels and stage numbers are the OSRS
 * quest helper's, dialogue is the OSRS transcript's word for word, ids and tiles are this world's cache and dump.
 * The stage numbers are the quest's own (varp 574, whose low byte is the cache's varbit 1103).
 */
@Initializable
class MourningsEndPartII : Quest(Quests.MOURNINGS_END_PART_II, 92, 91, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 574
        const val VARP_COMPLETE = 60

        const val STARTED = 5        // Arianwyn: get into the mourners' mine
        const val HAS_KEY = 10       // Essyllt gave the new key: find the dig team
        const val FOUND_TEAM = 15    // the dead dig team at the temple's door: tell Arianwyn
        const val SAMPLE = 20        // Arianwyn wants a shard of the blackened crystal
        const val ELUNED = 30        // Eluned has made the new crystal
        const val TEMPLE = 40        // charge it at the Death Altar, set it among the black shards
        const val SEALED = 50        // the safeguards are back: tell Arianwyn
        const val COMPLETE = 100

        // Saved bits of varp 594
        val VB_CHESTS = intArrayOf(1306, 1307, 1308, 1309, 1310)   // blue, magenta, yellow, cyan, magenta-and-yellow rooms' chests
        const val VB_LIST = 1311        // Thorgel has written his list
        const val VB_ROPE = 1328        // the rope on the rock (draws it on both floors)
        const val VB_ENTERED = 1329     // has stepped through the black door
        const val VB_DWARF = 1330       // draws Thorgel and opens the dwarves' tunnel
        const val VB_CRYSTAL = 1331     // the safeguard crystal shines again

        const val NEW_KEY = 6104
        const val COLOUR_WHEEL = 6638
        const val ITEM_LIST = 6648
        const val JOURNAL = 6649
        const val BLACKENED_CRYSTAL = 6650
        const val NEW_CRYSTAL = 6651
        const val CHARGED_CRYSTAL = 6652
        const val TRINKET = 6653
        const val DEATH_TALISMAN = 1456
        const val CHISEL = 1755
        const val ROPE = 954

        fun stage(player: Player) = getQuestStage(player, Quests.MOURNINGS_END_PART_II)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MOURNINGS_END_PART_II, stage) }
        fun chests(player: Player) = VB_CHESTS.count { getVarbit(player, it) == 1 }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Arianwyn?? in !!Lletya??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Mourning's End Part I??", ln++, isQuestComplete(player, Quests.MOURNINGS_END_PART_I))
            line(player, "Level 60 !!Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 60)
            line(player, "To survive the level 73 !!shadows?? of the temple", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Arianwyn asked me to get into the mourners' mine and", ln++, stage > STARTED)
        line(player, "see how close they are to the Temple of Light.", ln++, stage > STARTED)
        if (stage == STARTED) line(player, "The !!head mourner?? in the headquarters' basement has the key.", ln++)
        if (stage >= HAS_KEY) {
            line(player, "The head mourner gave me a !!new key?? to the mine's door and", ln++, stage > HAS_KEY)
            line(player, "sent me to look for his missing !!dig team??.", ln++, stage > HAS_KEY)
        }
        if (stage >= FOUND_TEAM) {
            line(player, "I found them dead at the temple's door, killed by shadows.", ln++, stage > FOUND_TEAM)
            if (stage == FOUND_TEAM) line(player, "I should tell !!Arianwyn??.", ln++)
        }
        if (stage >= SAMPLE) {
            line(player, "Arianwyn wants a sample of the !!blackened crystal?? that", ln++, stage > SAMPLE)
            line(player, "powered the temple's safeguards. A !!chisel?? will chip it.", ln++, stage > SAMPLE)
        }
        if (stage >= ELUNED) {
            line(player, "Eluned made a new crystal from the sample.", ln++, stage > ELUNED)
            if (stage == ELUNED) line(player, "I should ask !!Arianwyn?? what to do with it.", ln++)
        }
        if (stage >= TEMPLE) {
            line(player, "I must charge the !!newly made crystal?? on the !!Death Altar??", ln++, stage > TEMPLE)
            line(player, "at the end of the temple, then set it among the black", ln++, stage > TEMPLE)
            line(player, "shards on the top floor.", ln++, stage > TEMPLE)
        }
        if (stage == TEMPLE) {
            line(player, "The !!crystal collector?? on the middle floor gives mirrors and", ln++)
            line(player, "crystals to bend the light at the temple's doors.", ln++)
            line(player, "Chests opened: ${chests(player)} of 5.", ln++)
            line(player, "The black door to the altar", ln++, getVarbit(player, VB_ENTERED) == 1)
            if (getVarbit(player, VB_LIST) == 1) line(player, "!!Thorgel?? will trade a death talisman for the things on his !!list??.", ln++)
        }
        if (stage >= SEALED) {
            line(player, "The temple's safeguards are restored.", ln++, stage > SEALED)
            if (stage == SEALED) line(player, "I should return to !!Arianwyn??.", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Mourning's End Part II!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, TRINKET, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "20,000 Agility XP", ln++)
        drawReward(player, "A crystal trinket", ln++)
        drawReward(player, "A death talisman", ln++)
        drawReward(player, "Death runes by Runecrafting, and dark beasts", ln++)
        rewardXP(player, Skills.AGILITY, 20000.0)
        addItemOrDrop(player, TRINKET)
        addItemOrDrop(player, DEATH_TALISMAN)
    }

    /** Quest.start would set stage 10; this quest's stages are its own, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.MOURNINGS_END_PART_I) && getStatLevel(player, Skills.AGILITY) >= 60

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, if (stage >= COMPLETE) VARP_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
