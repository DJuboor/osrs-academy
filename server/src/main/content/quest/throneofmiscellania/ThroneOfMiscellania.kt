package content.quest.throneofmiscellania

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Raking the castle garden: option "rake" on 15079/15084 and children 15075-15083, varbits 2138 (flax) / 2139
 *   (herbs), states 0-3 like a farming patch. The dump lists no options on these objects; upstream MR 2030 rakes
 *   them through the farming patch code, so the option is assumed to exist in the client's definition. Not seen in
 *   game.
 * - Rake animation 2273 (PatchRaker's); emote tab iface 464.
 * - Throne room door "inside" = west of the door's x (Vargas at 2502, doors at 2506).
 */

/**
 * Throne of Miscellania (2004): King Vargas, cursed into a yeti in the icelands, wants a regent. The player makes peace
 * with Queen Sigrid of Etceteria (a new anthem, Prince Brand's awful one corrected by Advisor Ghrim, a treaty signed with
 * a giant pen from Derrik's nib), wins the heir (Princess Astrid for a man, Prince Brand for a woman, as in 2009) through
 * three rounds of flattery, gifts and emotes ending in a ring and a proposal, and earns 75% of the people's approval by
 * helping them at their work. The reward is the kingdom: Managing Miscellania ([MiscKingdom]).
 *
 * Built by the content README's method without a 2004 script (the quest is from late 2004, after LostCity's revision): dialogue is
 * the OSRS transcript's, verbatim, except where 2009 differed (the heir is chosen by the player's gender, a ring is a
 * proposal; the later OSRS heir swap, "Thane" and second thoughts are not 2009's); the step order and the approval
 * threshold (96 of 127) are the quest helper's; ids and tiles are this cache's (`dump.json`), the kingdom's interface
 * (391/392), its varbits and client script 1395 are the 530 cache's own. Stages are this engine's; varp 359 is the
 * quest's list colour (0, 1, 100), as script 5 reads it.
 */
@Initializable
class ThroneOfMiscellania : Quest(Quests.THRONE_OF_MISCELLANIA, 122, 121, 1, 359, 0, 1, 100) {

    companion object {
        const val STARTED = 10         // Vargas: make peace with Etceteria; win the heir
        const val SIGRID = 20          // Sigrid: Vargas must recognise Etceteria
        const val VARGAS_ANTHEM = 30   // Vargas: only if the anthem changes
        const val NEW_ANTHEM = 40      // Sigrid: find a bard
        const val AWFUL_ANTHEM = 50    // Brand wrote one
        const val GOOD_ANTHEM = 60     // Ghrim corrected it
        const val TREATY = 70          // Sigrid signed the treaty
        const val PEN = 80             // Vargas needs a giant pen
        const val SIGNED = 90          // the treaty is signed: the heir and the people remain
        const val COMPLETE = 100

        /** 75% of 127, the quest helper's MISC_APPROVAL >= 96. */
        const val APPROVAL_NEEDED = 96

        val MISCELLANIA = ZoneBorders(2490, 3835, 2588, 3905)
        val ETCETERIA = ZoneBorders(2589, 3835, 2635, 3905)
        val CASTLE_UPSTAIRS = ZoneBorders(2497, 3845, 2511, 3875, 1, false)
        val BRAND_ROOM = ZoneBorders(2498, 3849, 2504, 3854, 1, false)
        val ASTRID_ROOM = ZoneBorders(2498, 3866, 2504, 3871, 1, false)

        val FLOWERS = (Items.FLOWERS_2460..Items.FLOWERS_2476 step 2).toList().toIntArray()
        val CAKES = intArrayOf(Items.CAKE_1891, Items.TWO_THIRDS_CAKE_1893, Items.SLICE_OF_CAKE_1895,
            Items.CHOCOLATE_CAKE_1897, Items.TWO_THIRDS_CHOCOLATE_CAKE_1899, Items.CHOCOLATE_SLICE_1901)
        val BOWS = intArrayOf(Items.SHORTBOW_841, Items.LONGBOW_839, Items.OAK_SHORTBOW_843, Items.OAK_LONGBOW_845,
            Items.WILLOW_SHORTBOW_849, Items.WILLOW_LONGBOW_847, Items.MAPLE_SHORTBOW_853, Items.MAPLE_LONGBOW_851,
            Items.YEW_SHORTBOW_857, Items.YEW_LONGBOW_855)
        /** A ring with a gem, or gold (the quest helper's list; silver rings do not do). */
        val RINGS = intArrayOf(Items.GOLD_RING_1635, Items.SAPPHIRE_RING_1637, Items.EMERALD_RING_1639, Items.RUBY_RING_1641,
            Items.DIAMOND_RING_1643, Items.DRAGONSTONE_RING_1645)
        val LOGS = intArrayOf(Items.LOGS_1511, Items.OAK_LOGS_1521, Items.WILLOW_LOGS_1519, Items.MAPLE_LOGS_1517,
            Items.YEW_LOGS_1515, Items.MAGIC_LOGS_1513)

        const val ATTR_ENTERED = "/save:misc:throne-door"   // the guard let the player through once

        fun stage(player: Player) = getQuestStage(player, Quests.THRONE_OF_MISCELLANIA)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.THRONE_OF_MISCELLANIA, stage) }
        fun complete(player: Player) = isQuestComplete(player, Quests.THRONE_OF_MISCELLANIA)
        fun name(player: Player): String = content.quest.thefremenniktrials.FremennikName.of(player)
        /** The heir's title as the King's subjects use it: always royal once the regency is the player's (2009). */
        fun royal(player: Player) = complete(player)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!King Vargas?? in", ln++)
            line(player, "!!Miscellania??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need to have completed:", ln++)
            line(player, "!!Heroes' Quest??", ln++, isQuestComplete(player, Quests.HEROES_QUEST))
            line(player, "!!The Fremennik Trials??", ln++, isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS))
            line(player, "", ln++)
            line(player, "It would be an advantage to have at least one of the", ln++)
            line(player, "following skills:", ln++)
            line(player, "!!Level 10 Farming??, !!Level 30 Mining??, !!Level 35 Fishing??", ln++)
            line(player, "or !!Level 45 Woodcutting??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "I offered to become the new ruler of Miscellania.", ln++, true)
        ln++
        fun step(doneAt: Int, from: Int, done: String, vararg todo: String) {
            if (stage >= doneAt) { for (l in done.split("\n")) line(player, l, ln++, true) }
            else if (stage >= from) { for (l in todo) line(player, l, ln++) }
        }
        step(SIGRID, STARTED, "I talked to Queen Sigrid.", "I need to negotiate peace with !!Etceteria??.", "I should go talk to !!Queen Sigrid??.")
        step(VARGAS_ANTHEM, SIGRID, "She wants King Vargas to recognise Etceteria as a\nsovereign nation. I talked to King Vargas.",
            "She wants !!King Vargas?? to recognise Etceteria as a", "sovereign nation.")
        step(NEW_ANTHEM, VARGAS_ANTHEM, "King Vargas will recognise Etceteria if it changes its\nnational anthem. I talked to Queen Sigrid.",
            "King Vargas will recognise Etceteria if it changes its", "!!national anthem??.")
        step(AWFUL_ANTHEM, NEW_ANTHEM, "Prince Brand composed an anthem, but it's not very good.", "I need to find a !!bard?? to compose the anthem.")
        step(GOOD_ANTHEM, AWFUL_ANTHEM, "Advisor Ghrim made a better version.", "Maybe I should find someone to correct it.")
        step(TREATY, GOOD_ANTHEM, "Queen Sigrid gave me the treaty for the King to sign.", "I should show the anthem to !!Queen Sigrid??.")
        step(PEN, TREATY, "I gave the King the treaty.", "I should show this to !!King Vargas??.")
        step(SIGNED, PEN, "I gave the King the giant pen, and he signed the treaty.", "The King needs a !!large pen?? to sign the treaty.")
        val heir = if (Courtship.partner(player) == Courtship.BRAND) "Prince" else "Princess"
        if (Courtship.engaged(player)) line(player, "The $heir agreed to marry me.", ln++, true)
        else line(player, "I need to get the !!$heir?? to agree to marry me.", ln++)
        if (stage >= SIGNED) {
            if (stage >= COMPLETE) line(player, "I got the support of the population.", ln++, true)
            else if (MiscKingdom.approval(player) < APPROVAL_NEEDED) line(player, "I need to get the !!support?? of the population.", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!</col>", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun start(player: Player) {
        super.start(player)
        MiscKingdom.begin(player)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Throne of Miscellania!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.GIANT_PEN_3898, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "Management of Miscellania", ln++)
        drawReward(player, "10,000 coins in the coffers", ln++)
        MiscKingdom.crown(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.HEROES_QUEST) && isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)

    override fun reset(player: Player) {
        Courtship.reset(player)
        removeAttribute(player, ATTR_ENTERED)
        MiscKingdom.reset(player)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
