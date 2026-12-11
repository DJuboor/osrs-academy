package content.quest.curseofarrav

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestRequirements
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * The Curse of Arrav (21 July 2009). Ali the Wise in Nardah sends the player through Lamistard's tunnels under
 * Trollweiss to Zemouregal's fort, where the undead Arrav, held by his master, fights until he can speak and points to
 * the flame tapestry: behind it, the plans and key of Zemouregal's inner base, where Arrav's heart is kept. Senliten
 * gives a canopic jar to carry the heart in (sacred oil, three dwellberries, a ring of life), and the heist itself goes
 * by the sewers (insulated boots), a familiar's remote view past the patrolling zombies, a keypad read with decoder
 * strips and a grapple over the fire traps.
 *
 * Steps, requirements and rewards are the 2009-2010 wiki's (the walkthrough of May 2010); dialogue is the RuneScape
 * Wiki's transcript, read at run time ([ArravTalk]). Maps, locs, npcs and objs are build 575's ([ArravIds]). The stage
 * is varbit 5858 (varp 3630 bits 0-7), which the quest list reads as complete at 100.
 */
@Initializable
class CurseOfArrav : Quest(Quests.THE_CURSE_OF_ARRAV, 166, 10, 1, VARP, VARBIT, 0, 1, COMPLETE) {

    companion object {
        const val VARP = 3630
        const val VARBIT = 5858

        const val STARTED = 10       // Ali sent the player to the tunnels under Trollweiss
        const val ARRAV_FREED = 20   // Arrav spoke at 75% of his life and was called away: the tapestry
        const val PLANS = 30         // the base plans and key from behind the tapestry
        const val SHOWN_PLANS = 40   // Ali has seen the plans: ask Senliten about the heart
        const val JAR = 50           // Senliten gave the canopic jar: fill it
        const val PLAN = 60          // Ali has heard of the full jar: into the base
        const val HEART = 70         // the heart is in the jar: back to Ali
        const val COMPLETE = 100

        fun stage(p: Player) = getQuestStage(p, Quests.THE_CURSE_OF_ARRAV)
        fun setStage(p: Player, s: Int) { if (stage(p) < s) setQuestStage(p, Quests.THE_CURSE_OF_ARRAV, s) }

        /** Senliten fully restored (Missing My Mummy's last part), which the quest needs on top of its requirement row. */
        fun senlitenRestored(p: Player) = isQuestComplete(p, Quests.MISSING_MY_MUMMY)

        fun meetsRequirements(p: Player) =
            core.game.requirement.QuestReq(QuestRequirements.CURSE_OF_ARRAV).evaluate(p).first && senlitenRestored(p)

        /** Ali the Wise and Senliten (Missing My Mummy's NPCs) ask this first: true when the quest answered. */
        @JvmStatic fun talk(player: Player, npc: NPC): Boolean = ArravTalk.answer(player, npc)

        val SKILLS = listOf(Skills.SLAYER to 37, Skills.SUMMONING to 41, Skills.AGILITY to 61, Skills.RANGE to 64,
            Skills.STRENGTH to 64, Skills.MINING to 64, Skills.THIEVING to 66)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val s = getStage(player)
        if (s == 0) {
            line(player, "I can start this quest by speaking to !!Ali the Wise?? in !!Nardah??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            for ((skill, level) in SKILLS) line(player, "!!Level $level ${Skills.SKILL_NAME[skill]}??", ln++, getStatLevel(player, skill) >= level)
            line(player, "!!Defender of Varrock??, !!Shades of Mort'ton??, !!Troll Romance??,", ln++)
            line(player, "!!The Tale of the Muspah?? and !!Missing My Mummy??", ln++, meetsRequirements(player))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Ali the Wise told me of tunnels under the plateau where the", ln++, s > STARTED)
        line(player, "Mahjarrat's Ritual is to be held, on top of Trollweiss Mountain.", ln++, s > STARTED)
        if (s == STARTED) {
            line(player, "I should mine my way through the !!tunnels?? and see where they lead.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "The tunnels led to Zemouregal's fort, where Arrav fought me", ln++, s > ARRAV_FREED)
        line(player, "until he could speak, and told me to look behind a tapestry.", ln++, s > ARRAV_FREED)
        if (s == ARRAV_FREED) {
            line(player, "I should search the !!flame tapestry?? in the room to the south.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "Behind it were the plans of Zemouregal's base and a key.", ln++, s > PLANS)
        if (s == PLANS) {
            line(player, "I should show the plans to !!Ali the Wise?? in !!Nardah??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Ali found Arrav's heart marked on the plans, deep in the base.", ln++, s > SHOWN_PLANS)
        if (s == SHOWN_PLANS) {
            line(player, "I should ask !!Senliten?? how to carry a living heart.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "Senliten gave me a canopic jar to keep the heart in.", ln++, s > JAR)
        if (s == JAR) {
            line(player, "I must fill it with !!sacred oil??, then !!three dwellberries??", ln++, inInventory(player, ArravIds.FULL_JAR))
            line(player, "and finally a !!ring of life??, and tell !!Ali the Wise??.", ln++, inInventory(player, ArravIds.FULL_JAR))
            limitScrolling(player, ln, false); return
        }
        ln++
        if (s == PLAN) {
            line(player, "To steal the heart from !!Zemouregal's base?? under the !!Chaos Temple??", ln++)
            line(player, "I need !!insulated boots??, a familiar with !!remote view??, a", ln++)
            line(player, "!!mithril grapple?? and a !!crossbow??, the !!base key?? and the full jar.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I crept through Zemouregal's base and took Arrav's heart.", ln++, s > HEART)
        if (s == HEART) {
            line(player, "I should take the heart to !!Ali the Wise?? in !!Nardah??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Ali will look for a way to return the heart to Arrav.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Curse of Arrav!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, ArravIds.HEART_JAR, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "30,000 Mining XP", ln++)
        drawReward(player, "14,000 Thieving XP", ln++)
        drawReward(player, "9,000 Ranged, Agility, Strength XP", ln++)
        drawReward(player, "4,000 Summoning XP", ln++)
        drawReward(player, "2,500 Slayer XP", ln++)
        rewardXP(player, Skills.MINING, 30000.0)
        rewardXP(player, Skills.THIEVING, 14000.0)
        rewardXP(player, Skills.RANGE, 9000.0)
        rewardXP(player, Skills.AGILITY, 9000.0)
        rewardXP(player, Skills.STRENGTH, 9000.0)
        rewardXP(player, Skills.SUMMONING, 4000.0)
        rewardXP(player, Skills.SLAYER, 2500.0)
    }

    /** Quest.start would set its own stage; this quest's stages are its varbit's values. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        setVarbit(player, VARBIT, getStage(player).coerceAtMost(COMPLETE), true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
