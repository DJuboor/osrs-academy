package content.quest.deviousminds

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Generic animations (no local source names them for this cutscene):** slash 407, bow 426, staff blow 393, pick-
 *   up 827, priest's flinch 424, arrow projectile 10.
 * - **Jingle 92:** the OSRS wiki's cacheid for "Assassin Attack!", fetched once. It is assumed to be the same id in
 *   530's jingle index. Saving the page under `archive/online/` was refused by the permission check, so it is not
 *   saved locally.
 * - **Altar varbit meaning** (0 plain, 1 pouch, 2 scorched): from RuneLite's gameval names DEVIOUS_ALTAR_POUCH and
 *   DEVIOUS_ALTAR_SCORCHED. Keeping it scorched from stage 40 until completion is my choice.
 * - **Body shown from stage 40, not 50:** my choice; the monk is gone once the theft happens.
 * - **Varbit complete value 80 and quest index 46:** guessed by the neighbours' pattern (Death Plateau is 44/43;
 *   QuestTabUtils lists Devious Minds as 45).
 * - **Cutscene tiles:** the aisle at y 3348, the monks starting around 2842 to 2844, the player at 2852,3351. Chosen
 *   from the church's pews and door placements.
 * - **Lines of this world's own, where the transcript has none:**
 *   - "You need a Smithing level of 65 to grind this blade."
 *   - "You need a Fletching level of 50 to string this blade."
 *   - "Your pouch has decayed too much to keep the orb safe."
 *   - "You need level 50 Runecrafting to use this pouch."
 *   - "You need to empty the essence out of the pouch first."
 *   - "The orb leaves no room in the pouch for essence." (Fill)
 *   - The High Priest after the report (stage 70): "You must report this to Sir Tiffy Cashien in Falador Park." It
 *     reuses his own earlier line.
 *   - A player failing the requirements gets the monk's "Ah, well do come and see me if you change your mind."
 * - **Journal text:** written from the walkthrough. No local source has the 2009 journal.
 */

/**
 * Devious Minds (December 2005): a monk outside Paterdomus has a weapon from the far east built (a mithril two-hander
 * ground thin on Doric's whetstone and strung as a bow-sword), then asks for a gift to be smuggled onto Entrana
 * through the Abyss, hidden in a large essence pouch. The "gift" is a teleport beacon: an assassin steals the relic
 * from the church's ceremony, the real monk lies dead at Paterdomus, and the High Priest sends the player to Sir
 * Tiffy Cashien. Leads on to the Temple Knight and Mahjarrat stories.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2005): dialogue is the OSRS wiki transcript
 * word for word, stages are the OSRS quest helper's (they are the quest's own varbit, 1465 in varp 622, which also
 * holds the altar's look, varbit 1466, and which monk Paterdomus shows, varbit 1467), ids and tiles are this cache's.
 * This engine reads 100 as complete; the varbit is sent as 80 then.
 */
@Initializable
class DeviousMinds : Quest(Quests.DEVIOUS_MINDS, 46, 45, 1, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 622
        const val VARBIT = 1465
        const val VARBIT_COMPLETE = 80
        /** Entrana's altar (loc 10638): 0 the plain altar, 1 the glowing pouch on it, 2 scorched. */
        const val VARBIT_ALTAR = 1466
        /** Paterdomus: 0 the hooded monk (npc 3074 shows 3075), 1 his body (npc 3076 shows 3077). */
        const val VARBIT_MONK = 1467

        const val STARTED = 10          // make the bow-sword
        const val GIVEN_SWORD = 20      // the monk has the bow-sword; he has more to ask
        const val HAVE_ORB = 30         // smuggle the orb onto Entrana in a large pouch, through the Abyss
        const val CUTSCENE = 40         // the relic is stolen: speak to the High Priest
        const val FIND_MONK = 50        // back to Paterdomus to look for the monk
        const val FOUND_BODY = 60       // a dead monk, killed by magic: tell the High Priest
        const val SEE_TIFFY = 70        // report to Sir Tiffy Cashien in Falador Park
        const val COMPLETE = 100

        const val MONK = 3074           // the hooded monk's spawn (varbit 1467 = 0 shows 3075)
        const val MONK_SHOWN = 3075
        const val DEAD_MONK = 3076      // his body's spawn (varbit 1467 = 1 shows 3077)
        const val DEAD_MONK_SHOWN = 3077
        const val ALTAR = 10638         // Entrana church altar, varbit 1466 picks 409, 10639 or 10640
        val ALTAR_IDS = intArrayOf(ALTAR, 409, 10639, 10640)
        val ALTAR_AT: Location = Location.create(2853, 3348, 0)

        const val SLENDER_BLADE = Items.SLENDER_BLADE_6817
        const val BOW_SWORD = Items.BOW_SWORD_6818
        const val ORB_POUCH = Items.LARGE_POUCH_6819
        const val ORB = Items.ORB_6821
        const val LARGE_POUCH = Items.LARGE_POUCH_5512

        /** Enter the Abyss: the Zamorak mage's varp, 4 when the miniquest is done (platform.scaling.Errands). */
        const val ABYSS_VARP = 492

        const val ATTR_MET = "/save:devious:met-monk"

        fun stage(player: Player) = getQuestStage(player, Quests.DEVIOUS_MINDS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.DEVIOUS_MINDS, stage) }

        /** The orb is somewhere the player can get it: carried, banked, or hidden in the pouch. */
        fun hasOrb(player: Player) = inInventory(player, ORB) || inBank(player, ORB) || inInventory(player, ORB_POUCH) || inBank(player, ORB_POUCH)

        fun skillsShort(player: Player) = !hasLevelStat(player, Skills.SMITHING, 65) || !hasLevelStat(player, Skills.RUNECRAFTING, 50) ||
            !hasLevelStat(player, Skills.FLETCHING, 50)

        /** Hook for the High Priest of Entrana's own dialogue (one academy line there): true when this quest answered. */
        fun answerHighPriest(player: Player, npc: core.game.node.entity.npc.NPC?): Boolean {
            npc ?: return false
            if (stage(player) !in CUTSCENE..SEE_TIFFY) return false
            openDialogue(player, HighPriestDeviousDialogue(), npc)
            return true
        }

        /** Hook for Sir Tiffy Cashien's own dialogue (one academy line there): true when this quest answered. */
        fun answerTiffy(player: Player, npc: core.game.node.entity.npc.NPC?): Boolean {
            npc ?: return false
            if (getAttribute(player, SirTiffyDeviousDialogue.ATTR_SKIP, false)) {
                removeAttribute(player, SirTiffyDeviousDialogue.ATTR_SKIP)
                return false
            }
            if (stage(player) != SEE_TIFFY) return false
            openDialogue(player, SirTiffyDeviousDialogue(), npc)
            return true
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!Monk?? just outside", ln++)
            line(player, "!!Paterdomus??, the temple on the !!River Salve??.", ln++)
            ln++
            line(player, "To start this quest I will need:", ln++)
            line(player, "Level 65 !!Smithing??", ln++, hasLevelStat(player, Skills.SMITHING, 65))
            line(player, "Level 50 !!Runecrafting??", ln++, hasLevelStat(player, Skills.RUNECRAFTING, 50))
            line(player, "Level 50 !!Fletching??", ln++, hasLevelStat(player, Skills.FLETCHING, 50))
            line(player, "To have completed !!Wanted!??", ln++, isQuestComplete(player, Quests.WANTED))
            line(player, "To have completed !!Troll Stronghold??", ln++, isQuestComplete(player, Quests.TROLL_STRONGHOLD))
            line(player, "To have completed !!Doric's Quest??", ln++, isQuestComplete(player, Quests.DORICS_QUEST))
            line(player, "To have completed !!Enter the Abyss??", ln++, getVarp(player, ABYSS_VARP) >= 4)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "A monk near Paterdomus asked me to build him a weapon from", ln++, stage > STARTED)
        line(player, "the lands to the far east.", ln++, stage > STARTED)
        if (stage == STARTED) {
            line(player, "I need to grind a !!mithril two-handed sword?? into a slender", ln++)
            line(player, "blade on the whetstone of the !!dwarf north of Falador??, then", ln++)
            line(player, "string it with a !!bow string??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I made him a bow-sword.", ln++, true)
        ln++
        if (stage <= HAVE_ORB) {
            line(player, "He gave me an !!orb?? to smuggle onto !!Entrana?? as a gift for a", ln++)
            line(player, "ceremony. I must hide it in a !!large pouch??, travel through", ln++)
            line(player, "the !!Abyss?? to the !!Law Altar??, and place it on the altar in", ln++)
            line(player, "!!Entrana's church??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I smuggled the monk's orb onto Entrana. It was a teleport", ln++, true)
        line(player, "beacon: an assassin used it to steal the church's relic.", ln++, true)
        ln++
        when (stage) {
            CUTSCENE -> line(player, "I should speak to the !!High Priest?? in Entrana's church.", ln++)
            FIND_MONK -> {
                line(player, "The !!High Priest?? wants me to return to !!Paterdomus?? and look", ln++)
                line(player, "for any trace of the monk.", ln++)
            }
            FOUND_BODY -> {
                line(player, "At Paterdomus I found only a dead monk, killed by magic.", ln++, true)
                line(player, "I should tell the !!High Priest?? on !!Entrana??.", ln++)
            }
            SEE_TIFFY -> {
                line(player, "At Paterdomus I found only a dead monk, killed by magic.", ln++, true)
                line(player, "The relic was part of a powerful artefact. I must report to", ln++)
                line(player, "!!Sir Tiffy Cashien?? in !!Falador Park??.", ln++)
            }
            else -> {
                line(player, "At Paterdomus I found only a dead monk, killed by magic.", ln++, true)
                line(player, "I told Sir Tiffy Cashien everything. The Temple Knights", ln++, true)
                line(player, "will be in touch.", ln++, true)
                ln++
                line(player, "<col=FF0000>QUEST COMPLETE!</col>", ln++)
            }
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Devious Minds!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, BOW_SWORD, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "5,000 Fletching XP", ln++)
        drawReward(player, "5,000 Runecrafting XP", ln++)
        drawReward(player, "6,500 Smithing XP", ln++)
        rewardXP(player, Skills.FLETCHING, 5000.0)
        rewardXP(player, Skills.RUNECRAFTING, 5000.0)
        rewardXP(player, Skills.SMITHING, 6500.0)
    }

    /**
     * The monk takes anyone who has the three quests and the Abyss; levels short of the requirements only draw the
     * transcript's warning. A prerequisite not built yet is judged by its own soft gate (core.game.requirement.QuestReq).
     */
    override fun hasRequirements(player: Player) =
        hasRequirement(player, Quests.WANTED, false) && hasRequirement(player, Quests.TROLL_STRONGHOLD, false) &&
            hasRequirement(player, Quests.DORICS_QUEST, false) && getVarp(player, ABYSS_VARP) >= 4

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest's own varbit, the monk at Paterdomus (gone from the theft on, his body left), and Entrana's altar. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        setVarbit(player, VARBIT_MONK, if (stage >= CUTSCENE) 1 else 0, true)
        setVarbit(player, VARBIT_ALTAR, if (stage in CUTSCENE until COMPLETE) 2 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
