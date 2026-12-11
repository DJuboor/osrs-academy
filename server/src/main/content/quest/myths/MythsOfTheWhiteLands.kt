package content.quest.myths

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Lamp item 13446 (one of the cache's unhandled free antique lamps).
 * - Completed value of varbit 5733 = 60: the quest list (clientscript 5) reads 60 or more as complete.
 * - Sixth cavern block start tiles (2005,5714) and (2008,5716) and the push rule (a pushed block slides): the 2009
 *   and current wiki move lists for that cavern do not reproduce on this map under any push rule tried; the images
 *   were not fetchable (network refused).
 * - Isidor's tile; arrival tile (2071,5802) (chosen because S,NE,E from it reaches the cave entrance); yeti object
 *   tile (2027,5720); agility platform tile (2042,5698) and the platform extents; imps' tiles.
 * - Exit-room semantics (own cavern's start, sixth's to the fifth's east doorway).
 * - The second yeti-room copy at x 2032 (pipe, stones, crevice) is not used.
 */

/**
 * Myths of the White Lands (Christmas 2008, kept as a permanent quest). Explorer Jack in Lumbridge heard from a snow
 * imp of precious dark stones in the frozen caves of the Land of Snow. Wizard Isidor in the Wizards' Tower teleports
 * the player there on the phrase "Ectosum glissendo"; six ice-sliding caverns lead to a yeti guarding the stones. A
 * cave painting shows how to knock it out (shouting down a pipe), the stones turn out to be yeti dung, and the three
 * snow imps who set up the prank enchant it so it only thaws for Jack.
 *
 * No 2004 script exists (2008 content). Dialogue is the RuneScape Wiki transcript's, word for word; the ids, varbits
 * and tiles are this cache's own (map region 8025 for the caverns, 8282 for the snowfield, varp 1365 for the quest);
 * the ice and the caverns are [LandOfSnow].
 *
 * The stage numbers are the quest's own varbit 5733 values where the cache shows them: the yeti-room pipe (object
 * 41678) gains its Shout-in option at 21, after the cave painting is studied.
 */
@Initializable
class MythsOfTheWhiteLands : Quest(Quests.MYTHS_OF_THE_WHITE_LANDS, 163, 162, 1, VARP, VB_STAGE, 0, 10, VB_COMPLETE) {

    companion object {
        const val VARP = 1365
        const val VB_STAGE = 5733        // the quest's stage while in progress
        const val VB_COMPLETE = 60       // its value once complete: the quest list (clientscript 5) reads 60 or more as done
        const val VB_TRIES = 5734        // times the yeti's scream has blown the player back (0-7)
        const val VB_NICHE_WEST = 5735   // a stone block in the west niche of the sixth cavern's ledge
        const val VB_NICHE_EAST = 5736   // and in the east one
        const val VB_CRAFT_WALL = 5737   // the second cavern's wall cleared (Clear -> Study)
        const val VB_WC_WALL = 5738      // the roots by the yeti room's crevice cleared (Clear -> Study)
        const val VB_STONES = 5741       // 1 once the stones are picked up (the pile in the yeti room hides)

        const val STARTED = 10           // Jack asked for the stones
        const val ARRIVED = 20           // Isidor teleported the player to the Land of Snow
        const val STUDIED = 21           // the painting by the yeti shows the pipe
        const val FAINTED = 22           // the shout down the pipe knocked the yeti out
        const val GOT_STONES = 23        // the stones are in the pack
        const val ENCHANTED = 24         // the snow imps enchanted them
        const val COMPLETE = 100

        const val STONES = Items.STONES_14597
        const val ENCHANTED_STONES = Items.ENCHANTED_STONES_14598
        /** 500 experience in any skill; which of the cache's unhandled free lamps 2008 used is a guess. */
        const val LAMP = Items.ANTIQUE_LAMP_13446

        const val ATTR_DONE_AT = "/save:myths:done-at"     // when Jack took the stones (ms)
        const val ATTR_TRUTH = "/save:myths:truth"         // told Jack what the stones are
        const val ATTR_PAID = "/save:myths:paid"           // the witch's 5,000 coins collected
        const val ATTR_PAINTINGS = "/save:myths:paintings" // bit per cave painting studied (yeti, agility, crafting, woodcutting)

        fun stage(player: Player) = getQuestStage(player, Quests.MYTHS_OF_THE_WHITE_LANDS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MYTHS_OF_THE_WHITE_LANDS, stage) }

        fun paintingSeen(player: Player, bit: Int) {
            setAttribute(player, ATTR_PAINTINGS, getAttribute(player, ATTR_PAINTINGS, 0) or (1 shl bit))
        }
        fun paintingsSeen(player: Player) = Integer.bitCount(getAttribute(player, ATTR_PAINTINGS, 0))
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = stage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Explorer Jack?? in his", ln++)
            line(player, "house west of the !!Lumbridge General Store??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Explorer Jack heard from a snow imp of precious dark stones", ln++, true)
        line(player, "hidden in the frozen caves of the Land of Snow.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I should ask !!Wizard Isidor?? in the !!Wizards' Tower?? to teleport", ln++)
            line(player, "me there. The phrase is !!'Ectosum glissendo'??.", ln++)
        } else {
            line(player, "Isidor teleported me to the Land of Snow.", ln++, true)
            ln++
        }
        if (stage == ARRIVED) {
            line(player, "I need to slide my way through the !!icy caverns?? to the", ln++)
            line(player, "stones, past the !!yeti?? that guards them.", ln++)
        }
        if (stage == STUDIED) {
            line(player, "A painting on the cave wall showed a !!shout down the pipe??", ln++)
            line(player, "knocking the yeti out.", ln++)
        }
        if (stage == FAINTED) {
            line(player, "The yeti is unconscious. I should pick up the !!stones??.", ln++)
        }
        if (stage >= GOT_STONES) {
            line(player, "I found the stones in the yeti's cave.", ln++, true)
            ln++
        }
        if (stage == GOT_STONES) {
            line(player, "I should take them back out of the cave.", ln++)
        }
        if (stage >= ENCHANTED) {
            line(player, "Three snow imps told me the stones are really yeti dung,", ln++, stage > ENCHANTED)
            line(player, "and enchanted them so they only thaw for Explorer Jack.", ln++, stage > ENCHANTED)
            ln++
        }
        if (stage == ENCHANTED) {
            line(player, "I should take them to !!Explorer Jack?? in !!Lumbridge??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "I gave Explorer Jack the stones.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Myths of the White Lands!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, ENCHANTED_STONES, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "An antique lamp (500 XP)", ln++)
        drawReward(player, "Access to the Land of Snow", ln++)
        addItemOrDrop(player, LAMP)
        setAttribute(player, ATTR_DONE_AT, platform.clock.GameClock.wallMillis()) // academy: game clock
    }

    /** Quest.start would set stage 10 too, but through its own config table: set it here so the varbit follows. */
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
        setVarbit(player, VB_STAGE, if (stage >= COMPLETE) VB_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
