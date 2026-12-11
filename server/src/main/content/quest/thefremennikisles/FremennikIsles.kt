package content.quest.thefremennikisles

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
 * - Throne room guard: id 5491 (530 has no third guard id; OSRS's 1949 is its own) at OSRS's tile 2408,3806, facing
 *   south.
 * - Tower ladder landings 2362,3799 on planes 2 and 0 (mirror of Jatizso's 2374,3800).
 * - Stone ladder 21592 in the caves: no surface end exists in the map; it leaves the caves like the openings.
 * - Western cave mouth return tile 2316,3893 (one south of 21585), and the visit's arrival at the cave's north mouth
 *   2394,10299 (the map's only entry).
 * - Militia animations 390/388/836 (generic slash, block, death); the King's knock-back move animation 1157.
 * - Ice freeze 8 ticks; special chance 1 in 5.
 */

/**
 * The Fremennik Isles (2007): King Gjuki Sorvott IV of Jatizso sends the player to spy on Burgher Mawnis Burowgar of
 * Neitiznot dressed as a jester; the Burgher in turn has the player spin rope, split arctic pine and mend the bridges to
 * the troll isles, then go back to Jatizso to learn the King's plans (by collecting his window and beard taxes and
 * jestering a second time). The King's decree of war goes to the Burgher, the player makes yak-hide armour and a round
 * shield, swears the Champion's oath, leads the militia into the ice troll caves and brings back the Troll King's head.
 *
 * Built by the content README's method from the OSRS transcript (every line through [IslesScript]), the quest helper's step
 * order, `dump.json` and the 530 cache's own definitions (varbits 3313-3315 for the three bridges, 3316 for the
 * Burgher's crown, interface 506 for the jester controls). The stages are this engine's (100 is complete); the OSRS
 * varp value each one stands for is noted beside it so the helper's steps map one to one.
 */
@Initializable
class FremennikIsles : Quest(Quests.THE_FREMENNIK_ISLES, 133, 132, 1, 0, VARBIT, 0, 5, VARBIT_COMPLETE) {

    companion object {
        /** The quest's own varbit (OSRS FRIS_QUEST), read by the quest list; it holds the OSRS stage values. */
        const val VARBIT = 3311
        const val VARBIT_COMPLETE = 340
        private val OSRS_VALUE = intArrayOf(0, 5, 20, 20, 30, 50, 55, 60, 90, 100, 110, 140, 160, 200, 210, 230, 235, 240, 260, 270, 280, 290, 300, 320, 325)

        const val STARTED = 1             // osrs 5/10: Mord has ferried the player; see King Sorvott
        const val FETCH_TUNA = 2          // osrs 20: Hrafn wants raw tuna
        const val CAT_FED = 3             // osrs 20: the tuna went straight to Hrafn
        const val BRING_ORE = 4           // osrs 30: ore for the Keldagrim traders
        const val GET_COSTUME = 5         // osrs 40/50: the costume in the King's chest; Slug on Neitiznot
        const val SLUG_BRIEFED = 6        // osrs 55: entertain the Burgher
        const val PERFORMED = 7           // osrs 60: report to Slug
        const val SPY_REPORTED = 8        // osrs 90: gain the Burgher's trust
        const val ROPES = 9               // osrs 100: eight ropes for Thakkrad
        const val SPLIT_LOGS = 10         // osrs 110/120: eight split arctic pine logs
        const val REPAIRING = 11          // osrs 140: mend the west and central bridges
        const val TO_JATIZSO = 12         // osrs 160: learn King Sorvott's plans
        const val WINDOW_TAX = 13         // osrs 200: the window tax
        const val BEARD_TAX = 14          // osrs 210: the beard tax
        const val SPY_AGAIN = 15          // osrs 230: back to Slug
        const val SLUG_BRIEFED_AGAIN = 16 // osrs 235: jester again
        const val PERFORMED_AGAIN = 17    // osrs 240: report to Slug again
        const val REPORT_KING = 18        // osrs 260: back to the King
        const val DECREE = 19             // osrs 270: the decree to the Burgher
        const val ARMOUR = 20             // osrs 280: yak-hide armour
        const val SHIELD = 21             // osrs 290: the round shield
        const val KILL_KING = 22          // osrs 300/310: the troll caves
        const val DECAPITATE = 23         // osrs 320: the King is dead; take his head
        const val HEAD = 24               // osrs 325: the head to the Burgher
        const val COMPLETE = 100

        // the cache's varbits: 1 shows the mended bridge (21509) in place of the broken one (21510); 3316 the Burgher
        // without his crown (5504) in place of 5503
        const val VARBIT_WEST_BRIDGE = 3313
        const val VARBIT_CENTRE_BRIDGE = 3314
        const val VARBIT_RUNITE_BRIDGE = 3315
        const val VARBIT_BURGHER = 3316

        const val ATTR_WEST = "/save:fremisles:west-bridge"
        const val ATTR_CENTRE = "/save:fremisles:centre-bridge"
        const val ATTR_TAX = "/save:fremisles:tax"                 // coins in the bag
        const val ATTR_TAXED = "/save:fremisles:taxed"             // bit per merchant this round
        const val ATTR_VANLIGGA = "/save:fremisles:vanligga"       // 1 taxed, 2 the player paid for her, 3 refunded
        const val ATTR_JESTED = "/save:fremisles:jested"           // performances given (first or encore)
        const val ATTR_TROLLS = "/save:fremisles:trolls"           // trolls killed in the caves
        const val ATTR_SUPPLIES = "/save:fremisles:supplies"       // bit per Bork supply claimed
        const val ATTR_ORE = "/save:fremisles:ore"                 // which ore the King asked for (0 tin, 1 coal, 2 mithril)
        const val ATTR_WRONG = "fremisles:wrong"

        val JESTER = intArrayOf(Items.SILLY_JESTER_HAT_10836, Items.SILLY_JESTER_TOP_10837, Items.SILLY_JESTER_TIGHTS_10838, Items.SILLY_JESTER_BOOTS_10839)
        val TAX_BAGS = intArrayOf(Items.EMPTY_TAX_BAG_10831, Items.LIGHT_TAX_BAG_10832, Items.NORMAL_TAX_BAG_10833, Items.HEFTY_TAX_BAG_10834, Items.BULGING_TAXBAG_10835)

        fun stage(player: Player) = getQuestStage(player, Quests.THE_FREMENNIK_ISLES)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.THE_FREMENNIK_ISLES, stage) }
        /** What the quest unlocks is this player's: done. */
        fun unlocked(player: Player) = isQuestComplete(player, Quests.THE_FREMENNIK_ISLES)

        fun fremennikName(player: Player): String = content.quest.thefremenniktrials.FremennikName.of(player)
        fun wearingJester(player: Player) = JESTER.all { inEquipment(player, it) }
        fun handsFree(player: Player) = player.equipment.get(3) == null && player.equipment.get(5) == null

        /** The ore the King asks for, by Mining level as in 2009: tin to 29, coal to 54, mithril from 55. */
        fun oreKind(player: Player): Int {
            val saved = getAttribute(player, ATTR_ORE, -1)
            if (saved >= 0) return saved
            val level = getStatLevel(player, Skills.MINING)
            return if (level >= 55) 2 else if (level >= 30) 1 else 0
        }
        fun oreId(kind: Int) = intArrayOf(Items.TIN_ORE_438, Items.COAL_453, Items.MITHRIL_ORE_447)[kind]
        fun oreAmount(kind: Int) = intArrayOf(8, 7, 6)[kind]
        fun oreReward(kind: Int) = intArrayOf(1000, 2500, 5000)[kind]

        fun bridgesMended(player: Player) = getAttribute(player, ATTR_WEST, false) && getAttribute(player, ATTR_CENTRE, false)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Mord Gunnars?? on the", ln++)
            line(player, "northernmost pier of !!Rellekka??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!The Fremennik Trials??", ln++, isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS))
            line(player, "Level 20 !!Construction??", ln++, getStatLevel(player, Skills.CONSTRUCTION) >= 20)
            line(player, "To be able to defeat a level 122 !!Troll King??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        fun step(done: Boolean, vararg lines: String) { for (l in lines) line(player, l, ln++, done); ln++ }
        step(stage > STARTED, "Mord Gunnars ferried me to !!Jatizso?? to meet !!King Sorvott IV??.")
        if (stage in FETCH_TUNA..CAT_FED) step(false, "The King's cat !!Hrafn?? keeps interrupting him. I should bring", "the cat some !!raw tuna??.")
        if (stage > CAT_FED) step(true, "I fed the King's cat, Hrafn.")
        if (stage == BRING_ORE) {
            val kind = oreKind(player)
            step(false, "Chancellor !!Thorkel?? needs !!${oreAmount(kind)} ${arrayOf("tin ore", "coal", "mithril ore")[kind]}?? for the Keldagrim traders.")
        }
        if (stage > BRING_ORE) step(true, "I brought the ore for the dwarven traders.")
        if (stage in GET_COSTUME..PERFORMED) step(false,
            "The King wants me to spy on !!Burgher Mawnis Burowgar?? of",
            "!!Neitiznot?? disguised as a jester. The !!costume?? is in the chest",
            "behind the King's throne; his spymaster !!Slug?? will brief me.",
            "The password is 'free stuff please'.")
        if (stage == PERFORMED) step(false, "I entertained the Burgher. I should report what his advisors", "said to !!Slug??.")
        if (stage > PERFORMED) step(true, "I spied on the Burgher and reported to Slug.")
        if (stage in SPY_REPORTED..REPAIRING) step(false, "I must gain the !!Burgher's?? trust and find out when Neitiznot's", "bridges will be repaired.")
        if (stage == ROPES) step(false, "!!Thakkrad?? needs !!eight ropes??; yak hair spins into rope.")
        if (stage == SPLIT_LOGS) step(false, "!!Thakkrad?? needs !!eight split arctic pine logs??.")
        if (stage == REPAIRING) {
            line(player, "I must repair the two bridges to the northern isle with four", ln++)
            line(player, "!!ropes??, four !!split logs?? and a !!knife?? each:", ln++)
            line(player, "The !!western?? bridge", ln++, getAttribute(player, ATTR_WEST, false))
            line(player, "The !!central?? bridge", ln++, getAttribute(player, ATTR_CENTRE, false))
            ln++
        }
        if (stage > REPAIRING) step(true, "I mended Neitiznot's bridges. The Burgher plans to raid the", "trolls, and wants to know King Sorvott's plans.")
        if (stage == TO_JATIZSO) step(false, "I should report to !!King Sorvott?? on !!Jatizso??.")
        if (stage == WINDOW_TAX) step(false, "I am the King's tax collector. I must collect the !!window tax??", "(1000 coins a window) from Jatizso's shopkeepers.")
        if (stage == BEARD_TAX) step(false, "Now I must collect the !!beard tax?? from everyone in Jatizso", "with facial hair.")
        if (stage > BEARD_TAX) step(true, "I filled the King's coffers.")
        if (stage in SPY_AGAIN..PERFORMED_AGAIN) step(false, "The King wants me to spy on the Burgher again. I should talk to", "!!Slug?? on Neitiznot.")
        if (stage > PERFORMED_AGAIN) step(true, "I spied on the Burgher a second time.")
        if (stage == REPORT_KING) step(false, "I should report to !!King Sorvott??.")
        if (stage == DECREE) step(false, "The King gave me a !!royal decree?? for !!Burgher Mawnis Burowgar??.")
        if (stage > DECREE) step(true, "I delivered King Sorvott's decree.")
        if (stage == ARMOUR) step(false, "To lead the Burgher's raid I must make a set of !!yak-hide??", "!!armour??. !!Thakkrad?? cures yak-hide.")
        if (stage == SHIELD) step(false, "I must make a !!Fremennik round shield?? on the woodcutting stump", "from two !!arctic pine logs??, a !!rope??, a !!bronze nail?? and a !!hammer??.")
        if (stage > SHIELD) step(true, "I swore the oath and became Champion of Neitiznot.")
        if (stage == KILL_KING) step(false, "I must lead the militia in the !!eastern cave?? of the northern isle",
            "and kill the !!Troll King??.")
        if (stage == DECAPITATE) step(false, "I killed the Troll King. I should take his !!head??.")
        if (stage == HEAD) step(false, "I should bring the Troll King's head to !!Burgher Mawnis Burowgar??.")
        if (stage >= COMPLETE) {
            step(true, "I killed the Troll King and was rewarded with the Burgher's helm.")
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Fremennik Isles!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.HELM_OF_NEITIZNOT_10828, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "5,000 Construction XP", ln++)
        drawReward(player, "5,000 Crafting XP", ln++)
        drawReward(player, "10,000 Woodcutting XP", ln++)
        drawReward(player, "2 x 10,000 combat XP", ln++)
        drawReward(player, "The Helm of Neitiznot", ln++)
        rewardXP(player, Skills.CONSTRUCTION, 5000.0)
        rewardXP(player, Skills.CRAFTING, 5000.0)
        rewardXP(player, Skills.WOODCUTTING, 10000.0)
        updateVarps(player)
    }

    /** Quest.start would set stage 10; this quest's stages count from 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else OSRS_VALUE[stage.coerceIn(0, OSRS_VALUE.size - 1)], true)
        val all = unlocked(player)
        setVarbit(player, VARBIT_WEST_BRIDGE, if (all || stage > REPAIRING || getAttribute(player, ATTR_WEST, false)) 1 else 0)
        setVarbit(player, VARBIT_CENTRE_BRIDGE, if (all || stage > REPAIRING || getAttribute(player, ATTR_CENTRE, false)) 1 else 0)
        setVarbit(player, VARBIT_RUNITE_BRIDGE, if (all) 1 else 0)
        setVarbit(player, VARBIT_BURGHER, if (stage >= COMPLETE) 1 else 0)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
