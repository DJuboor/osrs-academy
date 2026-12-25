package content.quest.kingsransom

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * King's Ransom (2007): the Sinclairs have left their mansion and King Arthur and his knights have vanished. Evidence
 * from the mansion, Anna Sinclair's trial in Seers' Village, Morgan Le Faye's jail, the Holy Grail in her keep and
 * King Arthur, a granite statue under the Black Knights' Fortress.
 *
 * No 2004 script exists. Stages and tiles are the OSRS quest helper's, ids and varbits this cache's (the quest's
 * varbit 3888 on varp 1049 hides and shows its people: Anna's cell at 5 to 40, Merlin in jail at 45 to 55, the statue
 * at 70 and 75, Arthur at 80 and 85), and every line of dialogue is played from the OSRS wiki transcript by
 * [content.quest.TranscriptDialogue]. The stage numbers are the varbit's; the varbit's 90 is this engine's 100.
 */
@Initializable
class KingsRansom : Quest(Quests.KINGS_RANSOM, 141, 140, 1, VARP, VARBIT, 0, 5, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1049
        const val VARBIT = 3888
        const val VARBIT_COMPLETE = 90

        const val STARTED = 5          // Gossip: the guard in the garden is investigating
        const val INVESTIGATE = 10     // the guard: break in and find evidence
        const val EVIDENCE = 15        // all three shown: learn the family history from the gossip
        const val HISTORY = 20         // asked Gossip something
        const val SEE_ANNA = 25        // Gossip: Anna is in the Seers' Village courthouse
        const val TRIAL = 30           // Anna's defence lawyer
        const val ACQUITTED = 35       // not guilty
        const val STATUE = 40          // Anna: the statue behind Camelot
        const val JAILED = 45          // Morgan Le Faye's jail
        const val PLAN = 50            // Merlin: get him out quietly
        const val MERLIN_OUT = 60      // Merlin is through the vent
        const val CELL_OPEN = 65       // the lock is picked: find the Grail
        const val GRAIL = 70           // the Grail: see Wizard Cromperty
        const val SCROLL = 75          // free the statue under the Black Knights' Fortress
        const val ARTHUR_FREE = 80     // he needs a guard's disguise
        const val DISGUISED = 85       // meet him at Camelot
        const val COMPLETE = 100

        /** The mansion's east window (26123): 0 as Murder Mystery left it, 2 mended, 1 smashed again. */
        const val VB_WINDOW = 3889
        const val VB_FORM = 3890
        const val VB_NOTE = 3891
        const val VB_HELM = 3892
        /** Bits 1, 2, 4: Gossip's three subjects. */
        const val VB_GOSSIP = 3893
        const val VB_TUMBLER_ANSWER = 3894   // to 3897
        const val VB_COURT_GOOD = 3898
        const val VB_COURT_THREAD = 3900
        const val VB_TUMBLER_POSITION = 3901 // to 3904
        const val VB_TUMBLER_CURRENT = 3905
        const val VB_GUESS = 3906
        /** Who stands in the witness box (NPC 6186): 1 Donovan, 2 Pierre, 3 Hobbes, 4 Louisa, 5 Mary, 6 Stanford. */
        const val VB_WITNESS = 3907
        const val VB_PROOF_POISON = 3912
        const val VB_PROOF_DAGGER = 3913
        const val VB_PROOF_NIGHT = 3915

        /** Set when the wrong box threw the player out of the keep: Morgan sends them back to the cell. */
        const val ATTR_THROWN = "/save:kingsransom:thrown"
        /** Bits: which knights have emptied their pockets. */
        const val ATTR_POCKETS = "/save:kingsransom:pockets"
        const val ATTR_ASKED_GOSSIP = "/save:kingsransom:asked-gossip"

        fun stage(player: Player) = getQuestStage(player, Quests.KINGS_RANSOM)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.KINGS_RANSOM, stage) }

        fun meetsRequirements(player: Player) =
            isQuestComplete(player, Quests.BLACK_KNIGHTS_FORTRESS) && isQuestComplete(player, Quests.HOLY_GRAIL) &&
                isQuestComplete(player, Quests.MURDER_MYSTERY) && isQuestComplete(player, Quests.ONE_SMALL_FAVOUR) &&
                getStatLevel(player, Skills.MAGIC) >= 45 && getStatLevel(player, Skills.DEFENCE) >= 65

        private val JOURNAL = listOf(
            STARTED to ("Gossip told me the Sinclairs have left their mansion, and that King Arthur and his knights have vanished." to "I should speak to the !!guard?? in the garden of the !!Sinclair Mansion??."),
            INVESTIGATE to ("The guard can't search the mansion himself and asked me to." to "I should !!break the east window?? of the mansion and look for evidence: a !!scrap of paper?? downstairs, an !!address form?? and a !!bookcase?? upstairs. Then show all three to the !!guard??."),
            EVIDENCE to ("The guard has his proof, but the council won't meet for a month." to "I should ask !!Gossip?? about the Sinclair family's history."),
            HISTORY to ("Gossip knows a good deal about the Sinclairs." to "I should ask !!Gossip?? about !!Anna Sinclair??."),
            SEE_ANNA to ("Anna Sinclair is held in the courthouse in Seers' Village." to "I should speak to !!Anna?? in the !!Seers' Village courthouse??."),
            TRIAL to ("Anna will show me a secret way into Camelot if I get her a 'not guilty' verdict. She gave me a thread." to "I can question the !!servants?? at the mansion, then go down the !!courthouse stairs??. In court: the !!dog handler?? about the !!poison??, the !!butler?? about the !!dagger??, the !!maid?? about the !!night of the murder??, and the !!handyman?? about the !!thread??."),
            ACQUITTED to ("The jury found Anna not guilty." to "I should speak to !!Anna?? in her !!cell?? in the courthouse."),
            STATUE to ("Anna says a statue behind Camelot opens a secret entrance." to "I should !!search the statue?? east of !!Camelot??, near the garden temple. I will need !!law and air runes?? for Telekinetic Grab, or a !!lockpick??."),
            JAILED to ("It was a trap. Morgan Le Faye knocked me out and I woke in a cell with Merlin and the knights." to "I should speak to !!Merlin??."),
            PLAN to ("Merlin can retake Camelot alone if he gets out quietly." to "I should !!reach for the vent?? in the north wall of the cell."),
            MERLIN_OUT to ("The knights made a pyramid and Merlin climbed out through the vent." to "I should open the !!cell door??: cast !!Telekinetic Grab?? on the !!guard?? combing his hair for a !!hair clip??, or use a !!lockpick??."),
            CELL_OPEN to ("I picked the lock and the knights are fighting the guards." to "I should climb the !!ladder?? to !!Keep Le Faye??, go to the !!top floor?? and !!search the table?? for the !!Holy Grail??: the !!purple round box??."),
            GRAIL to ("I have the Holy Grail." to "I should speak to !!Wizard Cromperty?? in !!East Ardougne??."),
            SCROLL to ("Cromperty gave me an animate rock scroll. It needs the Holy Grail and a piece of granite." to "I should enter the !!Black Knights' Fortress?? in a !!bronze med helm?? and !!iron chainbody??, push the !!wall?? in !!black full helm, platebody and platelegs??, climb down and !!free King Arthur?? with the !!scroll??, the !!Grail?? and !!granite??."),
            ARTHUR_FREE to ("King Arthur is flesh again." to "I should give !!King Arthur?? a !!bronze med helm?? and !!iron chainbody?? to escape in."),
            DISGUISED to ("King Arthur is disguised as a fortress guard." to "I should meet !!King Arthur?? at !!Camelot??."),
        )

        fun wrap(text: String, width: Int = 50): List<String> {
            val lines = ArrayList<String>()
            var current = StringBuilder()
            var visible = 0
            var open = false
            for (word in text.split(" ")) {
                val length = word.replace("!!", "").replace("??", "").length
                if (visible > 0 && visible + 1 + length > width) {
                    if (open) current.append("??")
                    lines.add(current.toString())
                    current = StringBuilder(if (open) "!!" else "")
                    visible = 0
                }
                if (visible > 0) { current.append(' '); visible++ }
                current.append(word)
                visible += length
                if (word.lastIndexOf("!!") > word.lastIndexOf("??")) open = true
                else if (word.contains("??")) open = false
            }
            if (visible > 0) lines.add(current.toString())
            return lines
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Gossip??, outside the", ln++)
            line(player, "!!Sinclair Mansion?? north of Camelot.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Black Knights' Fortress??", ln++, isQuestComplete(player, Quests.BLACK_KNIGHTS_FORTRESS))
            line(player, "!!Holy Grail??", ln++, isQuestComplete(player, Quests.HOLY_GRAIL))
            line(player, "!!Murder Mystery??", ln++, isQuestComplete(player, Quests.MURDER_MYSTERY))
            line(player, "!!One Small Favour??", ln++, isQuestComplete(player, Quests.ONE_SMALL_FAVOUR))
            line(player, "!!Level 45 Magic??", ln++, getStatLevel(player, Skills.MAGIC) >= 45)
            line(player, "!!Level 65 Defence??", ln++, getStatLevel(player, Skills.DEFENCE) >= 65)
            limitScrolling(player, ln, true)
            return
        }
        for ((at, text) in JOURNAL) {
            if (stage < at) break
            for (l in wrap(text.first)) line(player, l, ln++, true)
            if (stage == at) {
                ln++
                for (l in wrap(text.second)) line(player, l, ln++)
            }
        }
        if (stage >= COMPLETE) {
            for (l in wrap("Merlin drove the Sinclairs out of Camelot and King Arthur rewarded me. The squire on the top floor of Camelot keeps the knights' training ground.")) line(player, l, ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed King's Ransom!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, KingsRansomListeners.LAMP, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "33,000 Defence XP", ln++)
        drawReward(player, "5,000 Magic XP", ln++)
        drawReward(player, "An antique lamp: 5,000 XP in a", ln++)
        drawReward(player, "skill of level 50 or more", ln++)
        drawReward(player, "Access to the Knight Waves", ln++)
        drawReward(player, "Training Grounds", ln++)
        rewardXP(player, Skills.DEFENCE, 33000.0)
        rewardXP(player, Skills.MAGIC, 5000.0)
        addItemOrDrop(player, KingsRansomListeners.LAMP, 1)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The varbit carries the stage, so the cache shows the right people; the window is mended when the quest starts. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        if (stage in STARTED until COMPLETE && getVarbit(player, VB_WINDOW) == 0) setVarbit(player, VB_WINDOW, 2, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
