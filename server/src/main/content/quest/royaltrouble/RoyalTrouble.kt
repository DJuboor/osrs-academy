package content.quest.royaltrouble

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.Music

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Arrival tiles** for the ladders, crevices, lift top and bottom, tunnel ends, rope up (2621,3866) and hole down
 *   (2618,10266). The cache gives the object's tile, not where its user lands.
 * - **Ropeswing landing:** 2 tiles past the rock, same y.
 * - **Plank crossing:** 1 tile past each rock.
 * - **Rock-fall area:** box 2556–2568, 10247–10258, 1-in-4 chance a step, 1–8 damage. No source gives the tiles or
 *   the damage, only "between the fourth and fifth fires".
 * - **Cutscene actor and camera tiles** in both scenes, and where the kids hide.
 * - **Diary spread split:** which entries sit on which of the five pages. The wiki shows five spreads but not their
 *   contents.
 * - **Animations not named by the gameval list:** squeeze 2594, crawl 2589/2591, swing 751, pickaxe take 832, lift-
 *   building 3676, rope throw 774.
 * - **Snake projectile timing:** 41/46/5/11.
 */

/**
 * Royal Trouble (2006): King Vargas and Queen Sigrid are at war again, each sure the other's soldiers robbed their
 * people. The regent hears both sides, gets the King's scroll past the dungeon guard, props open a crack, rebuilds an
 * AMCE lift, follows a burnt diary's pages through the caves to five Rellekka teenagers who staged the whole thing, and
 * kills the Giant Sea Snake nesting on the stolen goods. Sigrid apologises by letter; the Etceterians join the
 * kingdom's workforce.
 *
 * Built by the content README's method for a quest with no 2004 script: dialogue is the OSRS wiki transcript's, word for word
 * (2009-era variants: the partner is Astrid for a man and Brand for a woman, as Throne of Miscellania had it); the
 * step order and varbits are the OSRS quest helper's, which are this cache's (`server/dumps/530/config`: the lift, ropeswing,
 * exit and hole multilocs read 2141, 2146 and 2147); ids and tiles are `dump.json`'s; rewards and the dungeon link are
 * the 2009 wiki's.
 *
 * Stages: the quest's own varbit 2140 (varp 730): 0, 10 after Advisor Ghrim, 20 after the prince and princess; the
 * client's quest list and the kingdom interface read 30 as complete, which is [COMPLETE] here. Progress inside stage 20
 * is the cache's two sub-stage varbits, 2141 (Miscellania, [M_ASKED] to [M_DONE]) and 2142 (Etceteria, [E_ASKED] to
 * [E_DONE]), and the helper varbits below; each is kept in a saved attribute and sent again at login.
 */
@Initializable
class RoyalTrouble : Quest(Quests.ROYAL_TROUBLE, 106, 105, 1, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 730
        const val VARBIT = 2140
        const val VARBIT_COMPLETE = 30

        const val STARTED = 10   // Ghrim: talk to the prince and princess
        const val PLANNED = 20   // the throne room: Brand's wedding plan; everything else is in 2141 and 2142
        const val COMPLETE = 100 // varbit 30

        // varbit 2141, Miscellania's side
        const val VB_MISC = 2141
        const val M_ASKED = 10      // Vargas: find out what happened to the missing goods
        const val M_REPORTED = 20   // both sides heard: ask Ghrim who the soldiers could be
        const val M_GHRIM = 30      // Ghrim: ask the sailor about new arrivals
        const val M_SAILOR = 40     // the sailor: teenagers from Rellekka, in the dungeons
        const val M_SCROLL = 50     // Vargas's scroll for the dungeon guard
        const val M_DUNGEON = 60    // down the ladder
        const val M_THORODIN = 70   // Thorodin: Donal saw a monster
        const val M_DONAL = 80      // Donal's mining prop
        const val M_DIARY = 90      // all five pages found and read: the crevice can be squeezed through
        const val M_KIDS_SEEN = 100 // the teenagers' scene
        const val M_KIDS = 110      // Armod's story: the Giant Sea Snake
        const val M_KILLED = 120    // the snake is dead: the light shows a rope (multiloc 15193 and hole 15203)
        const val M_DONE = 130

        // varbit 2142, Etceteria's side
        const val VB_ETC = 2142
        const val E_ASKED = 10      // Sigrid: ask the Etceterians
        const val E_REPORTED = 20   // both stories told: the regent must sort it out
        const val E_BOX = 30        // the heavy box handed over: the guard lets people down the hole
        const val E_DONE = 40       // Sigrid's letter and her 20,000 coins

        // helper varbits, all in varp 731
        const val VB_MISC_TOLD = 2143        // a Miscellanian worker told of the tithes
        const val VB_ETC_TOLD = 2144         // an Etceterian told of the tribute
        const val VB_PROP = 2145             // the mining prop is in the crack
        const val VB_LIFT = 2146             // the lift: 1 pulley, 2 top beam, 3 second pulley, 4 rope, 5 platform, 6 engine, 7 working, 9 up
        const val VB_ROPE = 2147             // the rope tied to the rock over the water
        const val VB_PAGES = 2148            // diary pages found
        const val VB_READ_1 = 2149           // 2149 to 2153: the diary read with 1 to 5 pages
        const val VB_NOTICED_FIRE = 2154     // "I can see the embers of a fire up ahead"
        const val VB_PLATFORM_TOP = 2155     // the lift's platform is at the top
        const val VB_COAL = 2156             // coal in the engine, 0 to 5
        const val VB_KIDS_SCENE = 2157       // the teenagers' scene has played
        const val VB_MISC_UNSURE = 2159      // Vargas heard the Miscellanians' story
        const val VB_ETC_UNSURE = 2160       // Sigrid heard the Etceterians' story
        val SAVED_VARBITS = intArrayOf(VB_MISC, VB_ETC, VB_MISC_TOLD, VB_ETC_TOLD, VB_PROP, VB_LIFT, VB_ROPE, VB_PAGES,
            2149, 2150, 2151, 2152, 2153, VB_NOTICED_FIRE, VB_PLATFORM_TOP, VB_COAL, VB_KIDS_SCENE, VB_MISC_UNSURE, VB_ETC_UNSURE)

        const val LIFT_WORKING = 7
        const val LIFT_UP = 9

        /** The fires searched, bit 0 for the first; [VB_PAGES] counts them. */
        const val ATTR_FIRES = "/save:royal:fires"
        /** Set once the snake has been fought for, so a new snake is not raised on every visit. */
        const val ATTR_SNAKE = "royal:snake"

        val DIARIES = intArrayOf(Items.BURNT_DIARY_7961, Items.BURNT_DIARY_7962, Items.BURNT_DIARY_7963, Items.BURNT_DIARY_7964, Items.BURNT_DIARY_7965)

        fun stage(player: Player) = getQuestStage(player, Quests.ROYAL_TROUBLE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.ROYAL_TROUBLE, stage) }
        fun done(player: Player) = isQuestComplete(player, Quests.ROYAL_TROUBLE)

        private fun attr(varbit: Int) = "/save:royal:vb$varbit"
        fun vb(player: Player, varbit: Int): Int = getAttribute(player, attr(varbit), 0)
        fun setVb(player: Player, varbit: Int, value: Int) {
            setAttribute(player, attr(varbit), value)
            setVarbit(player, varbit, value)
        }
        /** Raises a stage varbit, never lowers it. */
        fun advance(player: Player, varbit: Int, value: Int) { if (vb(player, varbit) < value) setVb(player, varbit, value) }
        fun misc(player: Player) = vb(player, VB_MISC)
        fun etc(player: Player) = vb(player, VB_ETC)

        /** Throne of Miscellania done. */
        fun regent(player: Player) = hasRequirement(player, Quests.THRONE_OF_MISCELLANIA, false)

        /**
         * The heir the regent is promised to. 2009's Throne of Miscellania paired a man with Princess Astrid and a woman
         * with Prince Brand; Throne of Miscellania (q-throne's Courtship) records the choice as `/save:misc:partner`,
         * 1 for Brand and 2 for Astrid.
         */
        fun partnerIsAstrid(player: Player): Boolean = when (getAttribute(player, "/save:misc:partner", 0)) {
            2 -> true
            1 -> false
            else -> player.isMale
        }
        fun partnerTitle(player: Player) = if (partnerIsAstrid(player)) "princess" else "prince"
        fun name(player: Player): String = content.quest.thefremenniktrials.FremennikName.of(player)

        /** The diary the player carries, 0 for none, else its page count. */
        fun diaryPages(player: Player): Int {
            for (i in DIARIES.indices.reversed()) if (inInventory(player, DIARIES[i])) return i + 1
            return 0
        }

        /**
         * The quest's say on talking to [npc], before whichever handler owns the NPC: true when this quest opened a
         * dialogue. Throne of Miscellania and the dungeon's own dialogues run when this returns false.
         */
        @JvmStatic fun answer(player: Player, npc: NPC): Boolean = RoyalTroubleDialogues.answer(player, npc)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val m = misc(player)
        val e = etc(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Advisor Ghrim?? in the", ln++)
            line(player, "castle on !!Miscellania??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Level 40 Agility??", ln++, getDynLevel(player, Skills.AGILITY) >= 40)
            line(player, "!!Level 40 Slayer??", ln++, getDynLevel(player, Skills.SLAYER) >= 40)
            line(player, "To have completed !!Throne of Miscellania??", ln++, regent(player))
            line(player, "I must be able to defeat a level 149 !!Giant Sea Snake??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Advisor Ghrim told me that King Vargas has quarrelled with", ln++, true)
        line(player, "Queen Sigrid of Etceteria again.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I should talk to !!Prince Brand?? and !!Princess Astrid?? in the castle", ln++)
            line(player, "to find out more about the situation.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "Brand thinks the King and Queen should marry. I'm not so sure.", ln++, true)
        ln++
        if (m < M_ASKED) {
            line(player, "I should speak to !!King Vargas?? about the quarrel.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "Goods have gone missing from Miscellania.", ln++, m >= M_REPORTED)
        line(player, "I talked to a Miscellanian worker about the thefts.", ln++, vb(player, VB_MISC_TOLD) == 1 && m >= M_REPORTED)
        if (vb(player, VB_MISC_TOLD) == 0) {
            line(player, "I should ask the !!workers?? of Miscellania what they know.", ln++)
        } else if (e < E_ASKED) {
            line(player, "They blame Etceterian soldiers. I should ask !!Queen Sigrid??", ln++)
            line(player, "in her castle on !!Etceteria?? what she thinks she is doing.", ln++)
        }
        if (e >= E_ASKED) {
            line(player, "Queen Sigrid blames Miscellanian soldiers for her own", ln++, e >= E_REPORTED)
            line(player, "citizens' losses.", ln++, e >= E_REPORTED)
            if (vb(player, VB_ETC_TOLD) == 0) line(player, "I should ask the !!citizens of Etceteria?? what happened.", ln++)
            else if (e < E_REPORTED) line(player, "I should tell !!Queen Sigrid?? what her citizens said.", ln++)
        }
        if (e >= E_REPORTED && m < M_REPORTED) {
            line(player, "Neither kingdom has an army. I should tell !!King Vargas??.", ln++)
        }
        ln++
        if (m >= M_REPORTED) {
            line(player, "Neither kingdom has an army, so the soldiers came from", ln++, m >= M_GHRIM)
            line(player, "somewhere else.", ln++, m >= M_GHRIM)
            if (m == M_REPORTED) line(player, "King Vargas wants me to ask !!Advisor Ghrim?? about them.", ln++)
            if (m == M_GHRIM) line(player, "Ghrim suggests I ask the !!sailor?? at the docks about visitors.", ln++)
        }
        if (m >= M_SAILOR) {
            line(player, "The sailor brought five teenagers from Rellekka, who said", ln++, m >= M_SCROLL)
            line(player, "they had relatives in the dungeons under the castle.", ln++, m >= M_SCROLL)
            if (m == M_SAILOR) line(player, "I need !!King Vargas's?? permission to enter the dungeons.", ln++)
        }
        if (m == M_SCROLL) {
            line(player, "King Vargas gave me a !!scroll?? to show the !!dungeon guard??.", ln++)
            line(player, "The entrance is by the south-east corner of the palace.", ln++)
        }
        if (m >= M_DUNGEON) {
            ln++
            line(player, "I am in the dungeons, where the King has heard reports of", ln++, m >= M_THORODIN)
            line(player, "monsters in the new caves.", ln++, m >= M_THORODIN)
            if (m == M_DUNGEON) line(player, "I should ask the !!dwarves?? who are excavating about them.", ln++)
            if (m == M_THORODIN) line(player, "Thorodin told me to find !!Donal??, who is in the !!inn??.", ln++)
        }
        if (m >= M_DONAL) {
            line(player, "Donal gave me a mining prop for the crack where the dwarves", ln++, m >= M_DIARY)
            line(player, "are digging, and told me to fix the broken lift beyond it.", ln++, m >= M_DIARY)
            if (m == M_DONAL) {
                val lift = vb(player, VB_LIFT)
                if (vb(player, VB_PROP) == 0) line(player, "I should use the !!mining prop?? on the !!crack in the wall??.", ln++)
                else if (lift < LIFT_WORKING) {
                    line(player, "The !!lift?? needs pulley beams, a top beam, a rope, a platform", ln++)
                    line(player, "beam and an engine full of !!coal??. The !!lift manual?? explains.", ln++)
                } else {
                    line(player, "The lift works. Somebody has been lighting !!fires?? in the caves", ln++)
                    line(player, "above it: I should search their remains.", ln++)
                    val pages = vb(player, VB_PAGES)
                    if (pages > 0) line(player, "I have found $pages of the burnt diary's five pages.", ln++)
                    if (pages >= 5) line(player, "I should read the !!diary??.", ln++)
                }
            }
        }
        if (m >= M_DIARY) {
            line(player, "The diary is Armod's, one of five teenagers from Rellekka who", ln++, true)
            line(player, "started the war to end it and be taken for adults.", ln++, true)
            if (m < M_KIDS) line(player, "I should go through the !!crevice?? at the end of the caves.", ln++)
        }
        if (m >= M_KIDS) {
            line(player, "I found them. Their stolen goods are in a nest a !!Giant Sea", ln++, m >= M_KILLED)
            line(player, "!!Snake?? has made in the caves beyond.", ln++, m >= M_KILLED)
            if (m == M_KIDS) line(player, "I must kill it.", ln++)
        }
        if (m >= M_KILLED) {
            line(player, "I killed the snake and found a box of Etceterian items.", ln++, e >= E_BOX)
            if (e < E_BOX) {
                line(player, "I should take the !!heavy box?? to !!Queen Sigrid??. If I lose it, the", ln++)
                line(player, "guard by the hole in Etceteria may have it.", ln++)
            }
        }
        if (e >= E_DONE && stage < COMPLETE) {
            line(player, "Queen Sigrid gave me a !!letter?? to take to !!King Vargas??.", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "I gave Sigrid's apology to King Vargas. Peace is restored,", ln++, true)
            line(player, "and the Etceterians have pledged a share of their work to", ln++, true)
            line(player, "my treasury.", ln++, true)
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Royal Trouble!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.LETTER_7966, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "5,000 Agility XP", ln++)
        drawReward(player, "5,000 Slayer XP", ln++)
        drawReward(player, "5,000 Hitpoints XP", ln++)
        drawReward(player, "Improved kingdom resources", ln++)
        drawReward(player, "The dungeon between the islands", ln++)
        rewardXP(player, Skills.AGILITY, 5000.0)
        rewardXP(player, Skills.SLAYER, 5000.0)
        rewardXP(player, Skills.HITPOINTS, 5000.0)
        for (track in intArrayOf(Music.LAND_DOWN_UNDER_506, Music.CORRIDORS_OF_POWER_509, Music.MEDDLING_KIDS_508, Music.SLITHER_AND_THITHER_510)) {
            player.musicPlayer.unlock(track, false)
        }
        setVb(player, VB_MISC, M_DONE)
    }

    /** Quest.start would set stage 10 anyway; here it also clears what an abandoned attempt left. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
        updateVarps(player)
    }

    override fun hasRequirements(player: Player): Boolean =
        regent(player) && hasLevelDyn(player, Skills.AGILITY, 40) && hasLevelDyn(player, Skills.SLAYER, 40)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage)
        for (v in SAVED_VARBITS) setVarbit(player, v, vb(player, v))
        if (stage >= COMPLETE) setVarbit(player, VB_MISC, M_DONE)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
