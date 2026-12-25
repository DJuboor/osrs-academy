package content.quest.missingmymummy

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
 * Missing My Mummy (19 May 2009). Leela, Osman's agent in Draynor, sends the player into the mastaba south of Uzer to
 * make contact with the Pharaoh Queen buried there. Her presence was split by the burial rites into body, body double,
 * spirit, shadow, personality and name; the player puts her back together to three quarters or more and reports to
 * Leela. Restoring all of her is The Curse of Arrav's requirement ([fullyRestored]).
 *
 * Dialogue is the 2009 transcript's ([MummyDialogues]); the steps, the floor puzzle and the restoration's 25 parts (4%
 * each) are the 2009 wiki's. The squares are 575's: outside 13871, the upper level 5965 (shared), the tomb level 5963
 * (the player's own copy, [MummyTomb]) and the scarabs' pit 6219. Varbit 5827 (varp 3610) shows the quest list's row.
 */
@Initializable
class MissingMyMummy : Quest(Quests.MISSING_MY_MUMMY, 165, 8, 1, VARP, VARBIT, 0, 1, 100) {

    companion object {
        const val VARP = 3610
        const val VARBIT = 5827

        const val STARTED = 10      // Leela sent the player to the pyramid
        const val READ_SCROLL = 20  // Leela read the scroll of the dead: the tomb level is open
        const val RESTORED = 50     // three quarters of the queen restored: report to Leela
        const val COMPLETE = 100

        const val ATTR_PARTS = "/save:mummy:parts"
        const val ATTR_GOLEM = "/save:mummy:golem"

        /** The 25 parts of her, one bit each. */
        const val BODY = 0
        const val HAND = 1
        const val JAR = 2               // 2-5, one per canopic jar
        const val STATUE = 6            // 6-10, one per broken statue, in the order they are restored
        const val SHADOW = 11           // 11-15, one per shadow defeated
        const val FURNITURE = 16
        const val WINE = 17
        const val GRAIN = 18
        const val USHABTI = 19          // 19-21: made, carved, carved again
        const val NAME_COPY = 22
        const val NAME = 23
        const val PERSONALITY = 24
        const val ALL_PARTS = (1 shl 25) - 1
        /** Leela's demand: three quarters. */
        const val ENOUGH = 19

        fun stage(player: Player) = getQuestStage(player, Quests.MISSING_MY_MUMMY)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MISSING_MY_MUMMY, stage) }
        fun meetsReqs(player: Player) = QuestRequirements.MUMMY.requirements.all { it.evaluate(player).first }

        fun parts(player: Player) = getAttribute(player, ATTR_PARTS, 0)
        fun has(player: Player, part: Int) = parts(player) and (1 shl part) != 0
        fun count(player: Player, from: Int, n: Int) = (from until from + n).count { has(player, it) }
        fun percent(player: Player) = Integer.bitCount(parts(player)) * 4
        /** Every part of her restored: The Curse of Arrav asks this. */
        @JvmStatic fun fullyRestored(player: Player) = parts(player) == ALL_PARTS

        /**
         * Marks [part] restored and says so in the 2009 words: "Your actions have restored part of the mummy's [what].
         * She is now N% complete." with [tail] after. At three quarters she is restored enough for Leela.
         */
        fun restore(player: Player, part: Int, what: String, tail: String = "", verb: String = "restored part of", prefix: String = "") {
            if (has(player, part)) return
            setAttribute(player, ATTR_PARTS, parts(player) or (1 shl part))
            sendMessage(player, "${prefix}Your actions have $verb the mummy's $what. She is now ${percent(player)}% complete.$tail")
            if (Integer.bitCount(parts(player)) >= ENOUGH && stage(player) in READ_SCROLL until RESTORED) {
                setStage(player, RESTORED)
                sendDialogue(player, "You have completed the mummy's restoration to the extent of Leela's demands. You may return to her now.")
            }
            MummyTomb.current(player)?.let { MummyTomb.queen(player, it) }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Leela?? in !!Draynor Village??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "!!Prince Ali Rescue??", ln++, isQuestComplete(player, Quests.PRINCE_ALI_RESCUE))
            line(player, "!!The Golem??", ln++, isQuestComplete(player, Quests.THE_GOLEM))
            line(player, "!!Icthlarin's Little Helper??", ln++, isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER))
            for ((skill, name) in listOf(Skills.CONSTRUCTION to "Construction", Skills.COOKING to "Cooking", Skills.CRAFTING to "Crafting", Skills.MAGIC to "Magic", Skills.PRAYER to "Prayer"))
                line(player, "!!Level 35 $name??", ln++, getStatLevel(player, skill) >= 35)
            line(player, "I must be able to defeat creatures of level 41 to 72.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Leela, in Draynor, asked me to make contact with the inhabitant", ln++, true)
        line(player, "of an ancient pyramid on the coast near Uzer: a Pharaoh Queen.", ln++, true)
        ln++
        if (stage < READ_SCROLL) {
            line(player, "I should search the !!pyramid south of Uzer?? and take Leela", ln++)
            line(player, "anything that tells of its !!inhabitant??.", ln++)
            limitScrolling(player, ln, true); return
        }
        line(player, "Leela read the scroll of the dead I found: the burial rites split the", ln++, true)
        line(player, "Pharaoh Queen into body, body double, spirit, shadow, personality", ln++, true)
        line(player, "and name.", ln++, true)
        ln++
        if (stage < RESTORED) {
            line(player, "I must restore her in the tomb below the !!golem guard?? to at", ln++)
            line(player, "least !!75%??. She is now !!${percent(player)}%?? complete.", ln++)
            limitScrolling(player, ln, true); return
        }
        if (stage < COMPLETE) {
            line(player, "The Pharaoh Queen is restored to ${percent(player)}%. I should tell !!Leela??.", ln++)
            limitScrolling(player, ln, true); return
        }
        line(player, "I restored the Pharaoh Queen, Senliten, and Leela rewarded me.", ln++, true)
        ln++
        line(player, "<col=FF0000>QUEST COMPLETE!</col>", ln++)
        if (!fullyRestored(player)) line(player, "She is ${percent(player)}% restored; I could restore her wholly.", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Missing My Mummy!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, MummyIds.SENLITENS_MUMMY, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "5,000 coins", ln++)
        drawReward(player, "7,000 Hitpoints XP", ln++)
        drawReward(player, "Access to Amascut's altar", ln++)
        platform.market.CoinFlow.pay(player, "quests", 5000)
        rewardXP(player, Skills.HITPOINTS, 7000.0)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = meetsReqs(player)

    override fun newInstance(`object`: Any?): Quest = this
}
