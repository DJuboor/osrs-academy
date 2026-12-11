package content.quest.templeatsenntisten

import content.area.varrock.Kudos
import content.data.Quests
import content.quest.templeatsenntisten.TempleIds as I
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * The Temple at Senntisten (3 December 2009). Ali the Wise sends the player to Dr Nabanik at the Dig Site, who is
 * Azzanadra in disguise: Terry Balando's restoration certificate lets him restore the temple under the site, and while
 * his workmen build, he sends the player for two artefacts of power, the Barrows icon (every brother beaten before the
 * chest) and the Frostenhorn from Ghorrock's frozen fortress (the heat-globe puzzle and the ice demon). The assassin of
 * Devious Minds brings the last, Entrana's relic; with the three on the altar Azzanadra speaks with Zaros, and the
 * player is given the Ancient Hymnal, whose reading lets the Altar of Zaros grant the Ancient Curses.
 *
 * Steps, requirements and rewards are the 2009-2010 wiki's; dialogue is the RuneScape Wiki's transcript read at run time
 * ([TempleTalk]); the temple and its npcs are build 575's, Ghorrock's dungeon build 619's ([TempleIds]). The stage is
 * varbit 5859 (varp 3630 bits 8-15), which the quest list reads as complete at 100.
 */
@Initializable
class TempleAtSenntisten : Quest(Quests.THE_TEMPLE_AT_SENNTISTEN, 167, 11, 2, VARP, VARBIT, 0, 1, COMPLETE) {

    companion object {
        const val VARP = 3630
        const val VARBIT = 5859

        const val STARTED = 10      // Ali sent the player to Dr Nabanik
        const val MET = 15          // Nabanik is Azzanadra
        const val ASKED = 20        // he wants a restoration certificate from Terry Balando
        const val CERTIFICATE = 30  // Terry gave it
        const val TEMPLE = 40       // Nabanik has it: meet him in the temple under the Dig Site
        const val MISSIONS = 50     // the two artefacts: the Barrows icon and the Frostenhorn
        const val ARTEFACTS = 60    // both are in: collect the last from the contact by the winch
        const val RELIC = 70        // the assassin gave the relic
        const val CONTACT = 80      // Azzanadra has spoken with Zaros: the reward
        const val COMPLETE = 100

        fun stage(p: Player) = getQuestStage(p, Quests.THE_TEMPLE_AT_SENNTISTEN)
        fun setStage(p: Player, s: Int) { if (stage(p) < s) setQuestStage(p, Quests.THE_TEMPLE_AT_SENNTISTEN, s) }

        const val KUDOS = 125

        fun meetsRequirements(p: Player) =
            QuestRequirements.SENNTISTEN.requirements.all { it.evaluate(p).first } && Kudos.total(p) >= KUDOS

        /** Ali the Wise (Missing My Mummy's NPC) asks this first: true when the quest answered. */
        @JvmStatic fun talk(player: Player, npc: NPC): Boolean = TempleTalk.answer(player, npc)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val s = getStage(player)
        if (s == 0) {
            line(player, "I can start this quest by speaking to !!Ali the Wise?? in !!Nardah??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "!!Level 50 Prayer??", ln++, getStatLevel(player, Skills.PRAYER) >= 50)
            line(player, "!!Desert Treasure??, !!Devious Minds?? and !!The Curse of Arrav??", ln++,
                QuestRequirements.SENNTISTEN.requirements.filterIsInstance<core.game.requirement.QuestReq>().all { it.evaluate(player).first })
            line(player, "!!$KUDOS Kudos?? from the !!Varrock Museum??", ln++, Kudos.total(player) >= KUDOS)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Ali the Wise told me that Dr Nabanik, at the Exam Centre of", ln++, s >= MET)
        line(player, "the Varrock Dig Site, has some work for me.", ln++, s >= MET)
        if (s == STARTED) { limitScrolling(player, ln, false); return }
        ln++
        line(player, "Dr Nabanik is Azzanadra in disguise. He wants to restore the", ln++, s >= CERTIFICATE)
        line(player, "temple under the Dig Site, and needs a restoration certificate.", ln++, s >= CERTIFICATE)
        if (s < CERTIFICATE) {
            if (s >= ASKED) line(player, "I should persuade !!Terry Balando?? in the !!Exam Centre?? to issue one.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Terry Balando gave me the certificate.", ln++, s >= TEMPLE)
        if (s == CERTIFICATE) {
            line(player, "I should take it to !!Dr Nabanik?? outside the !!Exam Centre??.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "Azzanadra's workmen are restoring the temple. He asked me to", ln++, s >= MISSIONS)
        line(player, "meet him there, down the !!winch?? at the Dig Site.", ln++, s >= MISSIONS)
        if (s == TEMPLE) { limitScrolling(player, ln, false); return }
        if (s == MISSIONS) {
            val icon = TempleTalk.flag(player, TempleTalk.ICON_GIVEN)
            val horn = TempleTalk.flag(player, TempleTalk.HORN_GIVEN)
            line(player, "He needs two artefacts of power:", ln++)
            line(player, "the !!Barrows icon??, guarded by the !!Barrows Brothers??", ln++, icon)
            line(player, "the !!Frostenhorn??, from a !!frozen fortress?? in the far north", ln++, horn)
            if (TempleTalk.flag(player, TempleTalk.DEMON_KILLED) && !horn) {
                if (inInventory(player, I.FROSTENHORN)) line(player, "I've found the Frostenhorn. I should take it to !!Azzanadra??.", ln++)
                else line(player, "I defeated a demon who dropped the !!Frostenhorn??, but I no longer have it.", ln++)
            }
            limitScrolling(player, ln, false); return
        }
        line(player, "I brought Azzanadra the Barrows icon and the Frostenhorn.", ln++, true)
        if (s == ARTEFACTS) {
            line(player, "A contact of his is waiting by the !!winch?? with the last artefact.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "The assassin I met on Entrana gave me its relic.", ln++, s > RELIC)
        if (s == RELIC) {
            line(player, "I should take the !!relic?? to !!Azzanadra?? in the temple.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "With the three on the altar, Azzanadra spoke with Zaros.", ln++, s > CONTACT)
        if (s == CONTACT) {
            line(player, "I should talk to !!Azzanadra?? about my reward.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Temple at Senntisten!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, I.HYMNAL, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "10,000 Prayer XP", ln++)
        drawReward(player, "Two combat lamps (20,000 XP each)", ln++)
        drawReward(player, "An experience lamp (23,000 XP)", ln++)
        drawReward(player, "The Ancient Hymnal", ln++)
        drawReward(player, "Use of the Altar of Zaros", ln++)
        rewardXP(player, Skills.PRAYER, 10000.0)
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
