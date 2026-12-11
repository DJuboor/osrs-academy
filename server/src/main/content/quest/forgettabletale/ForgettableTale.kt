package content.quest.forgettabletale

import content.data.Quests
import content.quest.thegiantdwarf.TheGiantDwarf
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Forgettable Tale of a Drunken Dwarf (2005), part two of the Rise of the Red Axe. Commander Veldaban wants to know
 * where the Red Axe went; his only witness is the Drunken Dwarf of Keldagrim-East, who talks for Kelda stout. Four
 * Kelda seeds (his own, the Rowdy dwarf's, Gauss's and Khorvak's) grow in the palace garden's patch, the hops brew in
 * the Laughing Miner's vat, and his tale leads to a boarded-up cart tunnel the player's director has opened: three
 * track-junction puzzles, a room to eavesdrop in, a library, and the Red Axe's chaos dwarves, after which Grunsh
 * wipes the player's memory and the quest ends over a kebab and a beer.
 *
 * Built by the content README's method without a 2004 script: steps and the puzzle answers are the OSRS quest helper's,
 * varbits, interfaces (128, 129, 130) and ids are this cache's, dialogue is the OSRS transcript word for word
 * ([FtTalk]). The cache's quest varbit (822 in varp 521) runs to 140, so stages keep its values up to 80 and are
 * packed above that; [VARBIT_OF] gives the varbit for each.
 */
@Initializable
class ForgettableTale : Quest(Quests.FORGETTABLE_TALE, 63, 62, 2, VARP, VARBIT, 0, 10, 140) {

    companion object {
        const val VARP = 521
        const val VARBIT = 822
        const val VB_PATCH = 823            // the Kelda patch (object 8877): 0 to 3 weeds, 4 to 7 growing, 8 grown
        const val VB_BOARDS = 825           // 1 removes the boards (object 8885) from the tunnel
        const val VB_SEED_ROWDY = 826
        const val VB_SEED_GAUSS = 827
        const val VB_SEED_KHORVAK = 828
        const val VB_TOLD_ROWDY = 829
        const val VB_TOLD_GAUSS = 830
        const val VB_TOLD_KHORVAK = 831
        const val VB_LETTER = 832           // Rind's letter: 1 carrying, 2 delivered, 3 rewarded, 4 refused
        const val VB_BOOKCASE = 833
        const val VB_PAPER1 = 834
        const val VB_PAPER2 = 835
        const val VB_BEER_GIVEN = 838
        const val VB_PAN1 = 839             // the three first looks across the chasm
        const val VB_JUNCTION = 842         // 842 to 860: junction 1 to 19, 0 empty, 1 green, 2 yellow
        const val VB_GREEN = 861
        const val VB_YELLOW = 862
        const val VB_BOX = 863              // 863 the start box, 864 and 865 the boxes across the chasm
        const val VB_LISTENED = 870

        const val TALK_DRUNK = 10   // Veldaban: the drunken dwarf in Keldagrim-East knows something
        const val BEER = 20         // he wants some of the good stuff
        const val SEEDS = 30        // he wants Kelda stout: four seeds
        const val GROW = 40         // Rind lets you use the palace garden's patch
        const val BREW = 50         // the hops are harvested
        const val GIVE_STOUT = 60   // a glass of Kelda stout is poured
        const val TALE = 65         // he has the stout and is telling his tale
        const val CONDUCTOR = 70    // the boarded-up tunnel south of the cart station
        const val DIRECTOR = 80     // only an influential friend can have it opened
        const val TUNNEL = 85       // the boards are gone (varbit 90)
        const val ROOM1 = 86        // first chasm (100)
        const val LISTEN = 87       // the Red Axe talking (105)
        const val ROOM2 = 88        // second chasm (110)
        const val LIBRARY = 89      // the Red Axe's papers (115)
        const val ROOM3 = 90        // third chasm (118)
        const val FINALE = 91       // the chaos dwarves (119)
        const val REPORT = 92       // memory wiped: tell Veldaban... something (120)
        const val KEBAB = 95        // a kebab and a beer in the Laughing Miner (130)
        const val COMPLETE = 100    // (140)
        val VARBIT_OF = mapOf(TUNNEL to 90, ROOM1 to 100, LISTEN to 105, ROOM2 to 110, LIBRARY to 115, ROOM3 to 118, FINALE to 119, REPORT to 120, KEBAB to 130, COMPLETE to 140)

        const val KELDA_SEED = 6112
        const val KELDA_HOPS = 6113
        const val KELDA_STOUT = 6118
        const val STONE_GREEN = 6119
        const val STONE_YELLOW = 6120
        const val LETTER = 6121
        const val BEER_ITEM = 1917
        const val BEER_GLASS = 1919
        const val DWARVEN_STOUT = 1913
        const val KEBAB_ITEM = 1971

        fun stage(player: Player) = getQuestStage(player, Quests.FORGETTABLE_TALE)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.FORGETTABLE_TALE, stage)
            sync(player)
        }
        fun sync(player: Player) {
            val stage = stage(player)
            setVarbit(player, VARBIT, VARBIT_OF[stage] ?: if (stage >= COMPLETE) 140 else stage, true)
            if (stage >= TUNNEL) setVarbit(player, VB_BOARDS, 1, true)
        }
        fun meets(player: Player) = isQuestComplete(player, Quests.THE_GIANT_DWARF) && isQuestComplete(player, Quests.FISHING_CONTEST) &&
            getStatLevel(player, Skills.COOKING) >= 22 && getStatLevel(player, Skills.FARMING) >= 17
        /** Seeds handed over so far: the Drunken Dwarf's own and one per drinking buddy. */
        fun seedsOwed(player: Player) = 1 + getVarbit(player, VB_SEED_ROWDY) + getVarbit(player, VB_SEED_GAUSS) + getVarbit(player, VB_SEED_KHORVAK)
        /** The Laughing Miner's vat poured a glass of Kelda stout (called from Vat.levelBarrel). */
        @JvmStatic fun brewed(player: Player) { if (stage(player) in GROW..BREW) setStage(player, GIVE_STOUT) }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 12
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Commander Veldaban??", ln++)
            line(player, "in the !!Black Guard headquarters?? in !!Keldagrim??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Level 22 Cooking??", ln++, getStatLevel(player, Skills.COOKING) >= 22)
            line(player, "!!Level 17 Farming??", ln++, getStatLevel(player, Skills.FARMING) >= 17)
            line(player, "I must have completed !!The Giant Dwarf??", ln++, isQuestComplete(player, Quests.THE_GIANT_DWARF))
            line(player, "and the !!Fishing Contest??.", ln++, isQuestComplete(player, Quests.FISHING_CONTEST))
            return
        }
        if (stage >= REPORT) {
            // the trivia of 2009: once the memory is gone, the journal is too
            line(player, "I had something important to tell !!Commander Veldaban??...", ln++, stage > REPORT)
            line(player, "I think. It's so hard to remember.", ln++, stage > REPORT)
            if (stage == KEBAB) {
                ln++
                line(player, "Mmm, kebabs. I should have a !!kebab?? and a !!beer?? in the", ln++)
                line(player, "!!Laughing Miner?? pub in Keldagrim-East.", ln++)
            }
            if (stage >= COMPLETE) {
                line(player, "I had a kebab and a beer and told the dwarves a tale.", ln++, true)
                ln++
                line(player, "!!QUEST COMPLETE!", ln++)
            }
            return
        }
        line(player, "Commander Veldaban asked me to find out where the Red Axe", ln++, true)
        line(player, "went. A drunken dwarf in Keldagrim-East may know.", ln++, true)
        when (stage) {
            TALK_DRUNK -> line(player, "I should talk to the !!Drunken Dwarf?? in the north-east of !!Keldagrim??.", ln++)
            BEER -> line(player, "The !!Drunken Dwarf?? wants some of the good stuff: a !!beer??.", ln++)
            SEEDS -> {
                line(player, "He wants !!Kelda stout??. I need four !!Kelda seeds??:", ln++)
                line(player, "The Drunken Dwarf's own seed", ln++, true)
                line(player, "The !!Rowdy dwarf?? outside the Laughing Miner", ln++, getVarbit(player, VB_SEED_ROWDY) == 1)
                line(player, "!!Gauss?? in the King's Axe Inn, Keldagrim-West", ln++, getVarbit(player, VB_SEED_GAUSS) == 1)
                line(player, "!!Khorvak?? in the pub under White Wolf Mountain", ln++, getVarbit(player, VB_SEED_KHORVAK) == 1)
                line(player, "Then I should ask !!Rind the gardener?? about growing them.", ln++)
            }
            GROW -> {
                line(player, "!!Rind?? lets me use the !!patch in the palace garden??. I must", ln++)
                line(player, "rake it, plant the four seeds and harvest the !!Kelda hops??.", ln++)
            }
            BREW -> {
                line(player, "I must brew the hops in the vat upstairs in the !!Laughing", ln++)
                line(player, "!!Miner??: 2 buckets of water, 2 barley malt, the hops, ale yeast.", ln++)
            }
            GIVE_STOUT, TALE -> line(player, "I should give the !!Kelda stout?? to the !!Drunken Dwarf??.", ln++)
            CONDUCTOR -> {
                line(player, "The dwarf spoke of an old mine south of the cart station.", ln++)
                line(player, "I should ask the !!Cart conductor?? about the boarded-up tunnel.", ln++)
            }
            DIRECTOR -> line(player, "I need an influential friend: my company's !!director??.", ln++)
            else -> {
                line(player, "The boards are gone. I should ride the !!cart?? on the southern", ln++)
                line(player, "track of Keldagrim's station and follow the tunnels.", ln++)
            }
        }
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Forgettable Tale...", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, 5747, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "5,000 Cooking XP", ln++)
        drawReward(player, "5,000 Farming XP", ln++)
        drawReward(player, "2 Dwarven stout(m)", ln++)
        rewardXP(player, Skills.COOKING, 5000.0)
        rewardXP(player, Skills.FARMING, 5000.0)
        addItemOrDrop(player, 5747, 2)
        sync(player)
    }

    /** Quest.start would set stage 10 too, but without the varbit. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, TALK_DRUNK)
        player.questRepository.syncronizeTab(player)
        sync(player)
    }

    override fun hasRequirements(player: Player) = meets(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) = sync(player)

    override fun newInstance(`object`: Any?): Quest = this
}

/** Which company a player answers to, for the director's line. */
internal fun companyTitle(player: Player) = TheGiantDwarf.company(player)?.title ?: "your company"
