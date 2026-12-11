package content.quest.inpyreneed

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * In Pyre Need (6 January 2009): a Priest of Guthix waits at a cave mouth south-west of the Piscatoris Fishing Colony.
 * The phoenix has come home wounded and cannot rebuild its own pyre. Five caves each hold one of the eternal trees
 * (cinnamon, sassafras, ailanthus, cedar, mastic); their twigs, cut with secateurs and fletched into weaving ribbons,
 * are woven onto the pyre in the roost and lit, and the phoenix burns and is reborn.
 *
 * There is no 2004 script and no OSRS quest helper for this quest (it never reached OSRS). Structure, requirements
 * and rewards are the 2009 wiki snapshot's; ids, tiles and the per-player object states are this cache's (the stage
 * is varbit 5761, which the client's quest list reads as complete at 30; the pyre is varbit 5774; the priest shows as
 * Brian Twitcher on varbit 5766). Dialogue is written for this world from the walkthrough, not copied from a
 * transcript. The stages kept between visits are few on purpose: as in 2009, twigs and ribbons are lost on leaving
 * the lair, so the walk through the caves is one visit ([PhoenixLair.Run]).
 */
@Initializable
class InPyreNeed : Quest(Quests.IN_PYRE_NEED, 162, 161, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1370
        const val VARBIT = 5761
        const val VARBIT_COMPLETE = 30
        /** The cave-mouth NPC (8579) shows the Priest of Guthix at 0 and Brian Twitcher at 1. */
        const val VARBIT_BRIAN = 5766

        const val STARTED = 1    // the priest has explained the ritual: into the lair
        const val REBORN = 20    // the pyre burned and the phoenix rose: speak to her
        const val THANKED = 25   // she gave her quills: tell the priest
        const val COMPLETE = 100 // varbit 30

        const val FIREMAKING = 55
        const val FLETCHING = 53
        const val CRAFTING = 52

        const val QUILLS = 5

        fun stage(player: Player) = getQuestStage(player, Quests.IN_PYRE_NEED)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.IN_PYRE_NEED, stage) }

        fun meetsLevels(player: Player) = getStatLevel(player, Skills.FIREMAKING) >= FIREMAKING &&
            getStatLevel(player, Skills.FLETCHING) >= FLETCHING && getStatLevel(player, Skills.CRAFTING) >= CRAFTING

        /** Whether [player] may make the phoenix pouch: the quest's reward. */
        @JvmStatic fun canMakePouch(player: Player) = isQuestComplete(player, Quests.IN_PYRE_NEED)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!Priest of Guthix??", ln++)
            line(player, "outside a cave south-west of the !!Piscatoris Fishing Colony??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Level $FIREMAKING Firemaking??", ln++, getStatLevel(player, Skills.FIREMAKING) >= FIREMAKING)
            line(player, "!!Level $FLETCHING Fletching??", ln++, getStatLevel(player, Skills.FLETCHING) >= FLETCHING)
            line(player, "!!Level $CRAFTING Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= CRAFTING)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "The Priest of Guthix told me the phoenix lies wounded in its", ln++, true)
        line(player, "roost, too weak to build the pyre it needs to be reborn.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I need to enter the !!phoenix's lair?? and cut twigs from the", ln++)
            line(player, "tree in each of its five caves with !!secateurs??:", ln++)
            line(player, "!!Cinnamon twigs??", ln++, inInventory(player, Items.CINNAMON_TWIGS_14606) || inInventory(player, Items.CINNAMON_WEAVING_RIBBON_14611))
            line(player, "!!Sassafras twigs??", ln++, inInventory(player, Items.SASSAFRAS_TWIGS_14607) || inInventory(player, Items.SASSAFRAS_WEAVING_RIBBON_14612))
            line(player, "!!Ailanthus twigs??", ln++, inInventory(player, Items.AILANTHUS_TWIGS_14608) || inInventory(player, Items.AILANTHUS_WEAVING_RIBBON_14613))
            line(player, "!!Cedar twigs??", ln++, inInventory(player, Items.CEDAR_TWIGS_14609) || inInventory(player, Items.CEDAR_WEAVING_RIBBON_14614))
            line(player, "!!Mastic twigs??", ln++, inInventory(player, Items.MASTIC_TWIGS_14610) || inInventory(player, Items.MASTIC_WEAVING_RIBBON_14615))
            line(player, "In the roost I must fletch the twigs into !!weaving ribbons?? with", ln++)
            line(player, "a !!knife??, weave them onto the !!pyre?? and light it with a", ln++)
            line(player, "!!tinderbox??. If I leave the lair I will have to start again.", ln++)
        } else {
            line(player, "I gathered twigs from the five eternal trees, wove them", ln++, true)
            line(player, "onto the pyre and lit it. The phoenix burned and was reborn.", ln++, true)
            ln++
        }
        if (stage == REBORN) {
            line(player, "I should speak to the !!phoenix?? in her roost.", ln++)
        }
        if (stage >= THANKED) {
            line(player, "The phoenix thanked me and gave me five of her quills.", ln++, true)
            ln++
        }
        if (stage == THANKED) {
            line(player, "I should tell the !!Priest of Guthix?? outside the lair.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "The priest, Brian Twitcher, has waited fifty years to hear it.", ln++, true)
            line(player, "The phoenix will let me challenge her in her lair once a day.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed In Pyre Need!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.PHOENIX_QUILL_14616, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "14,400 Firemaking XP", ln++)
        drawReward(player, "12,500 Fletching XP", ln++)
        drawReward(player, "11,556 Crafting XP", ln++)
        drawReward(player, "5 phoenix quills", ln++)
        drawReward(player, "Access to the Phoenix Lair, once a day", ln++)
        drawReward(player, "The ability to make phoenix pouches", ln++)
        rewardXP(player, Skills.FIREMAKING, 14400.0)
        rewardXP(player, Skills.FLETCHING, 12500.0)
        rewardXP(player, Skills.CRAFTING, 11556.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = meetsLevels(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        setVarbit(player, VARBIT_BRIAN, if (stage >= COMPLETE) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
