package content.quest.taleofthemuspah

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * The Tale of the Muspah (21 April 2009). Erjolf, a Fremennik youth after a trophy for his Trials, has found something
 * frozen in the ice of a cave on the mountain north-east of Rellekka. Fire rafts melt the ice around it; a natural
 * historian and Ali the Wise name it the Muspah, a myth; sapphires enchanted into the ice wake it, and it is Jhallan,
 * a Mahjarrat, who wants a new place to sleep under the ritual site. The player canoes there, guides him to a quiet
 * cave and freezes him again, and he conjures a tail for Erjolf's trophy.
 *
 * Dialogue is the 2009 transcript's ([MuspahDialogues]); the steps and puzzles are the 2009 wiki's. The squares are
 * 575's (the caves 13654 and 13910, the ritual site 11324, 11325, 11581 and its caverns 11425); the pool cave is the
 * player's own copy ([MuspahCave]). The stage is in the repository; varbit 5826 (varp 3610) shows the quest list's row.
 */
@Initializable
class TaleOfTheMuspah : Quest(Quests.THE_TALE_OF_THE_MUSPAH, 164, 7, 1, VARP, VARBIT, 0, 1, 100) {

    companion object {
        const val VARP = 3610
        const val VARBIT = 5826
        /** The desert statue (multiloc [MuspahIds.SAND_PILE]): 0 sand, 1 diggable, 3 the statue dug out. */
        const val VARBIT_STATUE = 5828
        /** The fallen log on the hunting area's west coast (multiloc [MuspahIds.FALLEN_LOG]): 0 log, 1 make-canoe, 2 canoe. */
        const val VARBIT_LOG = 5829

        const val FOLLOWED = 5      // Erjolf led the player into the cave
        const val TAUGHT = 10       // Erjolf showed the fire rafts: melt the ice
        const val MELTED = 20       // every pillar of ice is gone
        const val FROZEN_SEEN = 30  // Erjolf sent the player to the natural historian
        const val DESCRIBED = 40    // the historian heard the right description: find the statue
        const val STATUE = 50       // the statue is dug out and Ali the Wise has come
        const val ALI_TAUGHT = 60   // Ali taught the sapphire method
        const val BRIDGE = 70       // Erjolf heard Ali's tale and built a bridge to the ice
        const val BORED = 75        // four sapphires in the ice block
        const val AWAKE = 80        // the ice is gone, the Muspah moves, Erjolf has fled
        const val JHALLAN = 85      // the Muspah became Jhallan and asked for help
        const val CANOE_ADVICE = 88 // Erjolf will meet the player on the west coast
        const val CANOE_SHOWN = 90  // Erjolf showed the log
        const val CANOE_MADE = 92   // the canoe is carved
        const val UNDER_SITE = 94   // Jhallan waits under the ritual site
        const val RESTING = 96      // Jhallan lies in a quiet cave: bore the sapphires
        const val HIBERNATING = 98  // Jhallan is frozen again and the player has his tail
        const val COMPLETE = 100

        fun stage(player: Player) = getQuestStage(player, Quests.THE_TALE_OF_THE_MUSPAH)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.THE_TALE_OF_THE_MUSPAH, stage) }

        fun meetsLevels(player: Player) = QuestRequirements.MUSPAH.requirements.all { it.evaluate(player).first }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Erjolf?? at a cave entrance", ln++)
            line(player, "on the mountain path !!north-east of Rellekka??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "!!Level 6 Firemaking??", ln++, getStatLevel(player, Skills.FIREMAKING) >= 6)
            line(player, "!!Level 8 Mining??", ln++, getStatLevel(player, Skills.MINING) >= 8)
            line(player, "!!Level 10 Magic??", ln++, getStatLevel(player, Skills.MAGIC) >= 10)
            line(player, "!!Level 10 Woodcutting??", ln++, getStatLevel(player, Skills.WOODCUTTING) >= 10)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "I met Erjolf, a Fremennik youth, outside a cave north-east of", ln++, true)
        line(player, "Rellekka. He promised to show me something if I kept his secret.", ln++, true)
        ln++
        if (stage < MELTED) {
            line(player, "There is something frozen in the ice in the middle of a pool.", ln++)
            line(player, "I must !!build fire rafts?? from !!driftwood??, set the streams with my", ln++)
            line(player, "!!spade?? and launch the rafts so they !!melt the ice?? on every side.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I melted the ice around the frozen thing with fire rafts.", ln++, true)
        if (stage < DESCRIBED) {
            line(player, "It is a frozen monster. Erjolf wants me to describe it to a", ln++)
            line(player, "!!natural historian?? in the !!Trollweiss Hunter Area??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "The natural historian thought it a creaure of folk tales.", ln++, true)
        if (stage < STATUE) {
            line(player, "He had heard of a statue like it !!east of the Desert Mining Camp??.", ln++)
            line(player, "I should find it, and take a !!spade??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I dug a statue out of the desert sand and Ali the Wise appeared.", ln++, true)
        if (stage < ALI_TAUGHT) {
            line(player, "I should talk to !!Ali the Wise?? about the statue.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Ali the Wise says the creature in the ice is a muspah, a myth.", ln++, true)
        if (stage < AWAKE) {
            line(player, "I must bore !!four cut sapphires?? into the ice with a !!knife?? and", ln++)
            line(player, "enchant them with !!four water?? and !!four cosmic runes??.", ln++)
            if (stage < BRIDGE) line(player, "First I should tell !!Erjolf?? what I learned.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I melted the last of the ice. The Muspah was alive!", ln++, true)
        if (stage < JHALLAN) {
            line(player, "I should talk to the !!Muspah??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "The Muspah became Jhallan, a Mahjarrat, who wants to sleep", ln++, true)
        line(player, "again in the caves beneath the Mahjarrat ritual site.", ln++, true)
        if (stage < UNDER_SITE) {
            when {
                stage < CANOE_ADVICE -> line(player, "I should ask !!Erjolf?? how to get to the caves.", ln++)
                stage < CANOE_MADE -> line(player, "I must make a !!canoe?? on the !!west coast of the hunting area??.", ln++)
                else -> line(player, "I should take my !!canoe?? to the ritual site's caves.", ln++)
            }
            limitScrolling(player, ln, false); return
        }
        if (stage < HIBERNATING) {
            line(player, "I must guide !!Jhallan?? to somewhere cold, dark and quiet, out of", ln++)
            line(player, "the tunnels, then bore and enchant !!four sapphires?? around him.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Jhallan sleeps again, and conjured a Muspah tail for Erjolf.", ln++, true)
        if (stage < COMPLETE) {
            line(player, "I should give the !!tail?? to !!Erjolf??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I gave Erjolf his trophy.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Tale of the Muspah!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, MuspahIds.MUSPAH_TAIL, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "1,000 Magic XP", ln++)
        drawReward(player, "800 Mining XP", ln++)
        drawReward(player, "800 Woodcutting XP", ln++)
        drawReward(player, "500 Firemaking XP", ln++)
        drawReward(player, "4 sapphires", ln++)
        drawReward(player, "Access to the Muspah's cave", ln++)
        rewardXP(player, Skills.MAGIC, 1000.0)
        rewardXP(player, Skills.MINING, 800.0)
        rewardXP(player, Skills.WOODCUTTING, 800.0)
        rewardXP(player, Skills.FIREMAKING, 500.0)
        addItemOrDrop(player, Items.SAPPHIRE_1607, 4)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, FOLLOWED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = meetsLevels(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = getStage(player)
        setVarbit(player, VARBIT_STATUE, when { stage >= STATUE -> 3; stage >= DESCRIBED -> 1; else -> 0 })
        setVarbit(player, VARBIT_LOG, when { stage >= CANOE_MADE -> 2; stage >= CANOE_SHOWN -> 1; else -> 0 })
    }

    override fun newInstance(`object`: Any?): Quest = this
}
