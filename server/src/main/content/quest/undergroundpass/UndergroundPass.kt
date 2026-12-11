package content.quest.undergroundpass

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Underground Pass (2003): King Lathas sends you through the pass under the mountains west of Ardougne to destroy
 * Iban, the self-styled son of Zamorak who holds the Well of Voyage. Regicide follows it.
 *
 * Stages run in order through the pass; the free-order parts (the four orbs, the well offerings, the doll's four
 * elements) are saved attributes, listed below. The scenery is in the cache and nothing in it is varbit-driven, so
 * every change of state (the bridge, the portcullis, the doors, the tomb) is a temporary scenery swap gated by the
 * player's stage and attributes.
 *
 * Sources: the 2009-02 wiki article, the 2008-12 video transcript (upstream issue 1373) and the OSRS wiki transcript
 * for the game messages the video skipped.
 */
@Initializable
class UndergroundPass : Quest(Quests.UNDERGROUND_PASS, 129, 128, 5, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: 0 not started, 1-10 in progress, 11 complete (what the quest list colours by). */
        const val VARP = 161
        const val VARP_COMPLETE = 10 // what the quest list (clientscript 5) reads as complete
        const val STARTED_VARP = 162 // its bit 11 is what the quest list reads as started
        const val STARTED_BIT = 1 shl 11

        // Stages, in the order the pass is walked
        const val STARTED = 10          // King Lathas: find Koftik at the west side of West Ardougne
        const val MET_KOFTIK = 20       // Koftik outside the pass: he will meet you at the bridge
        const val GOT_CLOTH = 30        // Koftik at the bridge gave the damp cloth: fire an arrow at the guide rope
        const val CROSSED_BRIDGE = 40   // the bridge fell and you crossed: the rope swing, the grid, the portcullis
        const val PAST_PORTCULLIS = 50  // the wall traps, the four orbs of light and the furnace
        const val WELL_OPEN = 60        // the four orbs are destroyed: the well lets you down
        const val DOORS_OPEN = 70       // three badges and the horn in the well: the great doors open on Iban's lair
        const val MET_NILOOF = 80       // Niloof told you of the witch Kardia
        const val HAVE_DOLL = 90        // the witch's chest: the doll of Iban and the history of Iban
        const val DOLL_COMPLETE = 95    // shadow, ashes, blood and dove on the doll: the temple
        const val IBAN_DEAD = 99        // the doll went into the well; talk to Koftik, then King Lathas
        const val COMPLETE = 100

        // Saved attributes (free-order progress within a stage)
        const val ATTR_ORBS = "/save:up:orbs"            // bitmask of orbs 1481..1484 destroyed in the furnace
        const val ATTR_WELL = "/save:up:well"            // bitmask: 1,2,4 the three badges, 8 the horn, thrown into the well
        const val ATTR_RAILING = "/save:up:railing"      // the boulder crushed the unicorn's cage
        const val ATTR_CAT = "/save:up:cat"              // Kardia has her cat: her door opens
        const val ATTR_SHADOW = "/save:up:doll-shadow"
        const val ATTR_ASHES = "/save:up:doll-ashes"
        const val ATTR_BLOOD = "/save:up:doll-blood"
        const val ATTR_DOVE = "/save:up:doll-dove"
        const val ATTR_BREW = "/save:up:brew"            // dwarf brew poured over the tomb
        const val ATTR_TOMB_BURNT = "/save:up:tomb-burnt"
        const val ATTR_CRATES = "/save:up:crates"        // the second level's crates searched for food
        const val ATTR_PALADIN_FOOD = "/save:up:paladin-food"
        const val ATTR_NILOOF_FOOD = "/save:up:niloof-food"
        const val ATTR_KAMEN_FOOD = "/save:up:kamen-food"
        const val ATTR_GAUNTLETS = "/save:up:gauntlets"  // Klank gave his gauntlets
        const val ATTR_READ_HISTORY = "/save:up:read-history"

        val ORBS = intArrayOf(Items.ORB_OF_LIGHT_1481, Items.ORB_OF_LIGHT_1482, Items.ORB_OF_LIGHT_1483, Items.ORB_OF_LIGHT_1484)
        val BADGES = intArrayOf(Items.PALADINS_BADGE_1488, Items.PALADINS_BADGE_1489, Items.PALADINS_BADGE_1490)
        val ELEMENTS = arrayOf(ATTR_SHADOW, ATTR_ASHES, ATTR_BLOOD, ATTR_DOVE)

        /** Ranged 25 and Biohazard. */
        fun canStart(player: Player) = getStatLevel(player, Skills.RANGE) >= 25 && hasRequirement(player, QuestReq(QuestRequirements.BIOHAZARD), false)

        fun stage(player: Player) = getQuestStage(player, Quests.UNDERGROUND_PASS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.UNDERGROUND_PASS, stage) }
        fun hasDoll(player: Player) = inInventory(player, Items.DOLL_OF_IBAN_1492)
        fun elementsDone(player: Player) = ELEMENTS.count { getAttribute(player, it, false) }
        fun dollComplete(player: Player) = elementsDone(player) == ELEMENTS.size

        /** Marks one element on the doll; the fourth completes it. */
        fun smear(player: Player, element: String) {
            setAttribute(player, element, true)
            if (dollComplete(player)) setStage(player, DOLL_COMPLETE)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!King Lathas?? in", ln++)
            line(player, "!!Ardougne Castle??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 25 Ranged", ln++, getStatLevel(player, Skills.RANGE) >= 25)
            line(player, "To have completed !!Biohazard??", ln++, hasRequirement(player, QuestReq(QuestRequirements.BIOHAZARD), false))
            line(player, "I must be able to defeat three !!level 91 demons??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        if (stage >= STARTED) {
            line(player, "!!King Lathas?? asked me to find a way through the", ln++, stage >= MET_KOFTIK)
            line(player, "!!Underground Pass?? to the west, and to meet his tracker", ln++, stage >= MET_KOFTIK)
            line(player, "!!Koftik?? at the west side of West Ardougne.", ln++, stage >= MET_KOFTIK)
            ln++
        }
        if (stage >= MET_KOFTIK) {
            line(player, "Koftik warned me of the pass and went ahead. I should", ln++, stage >= GOT_CLOTH)
            line(player, "find him again at the !!bridge?? inside the caverns.", ln++, stage >= GOT_CLOTH)
            ln++
        }
        if (stage >= GOT_CLOTH) {
            line(player, "Koftik gave me a !!damp cloth?? found by some charred arrows.", ln++, stage >= CROSSED_BRIDGE)
            line(player, "A cloth on an arrow, lit at the fire, could bring the bridge", ln++, stage >= CROSSED_BRIDGE)
            line(player, "down if I fired it at the !!guide rope?? from the right spot.", ln++, stage >= CROSSED_BRIDGE)
            ln++
        }
        if (stage >= CROSSED_BRIDGE) {
            line(player, "I crossed the bridge. Beyond it lie a pit, a strange", ln++, stage >= PAST_PORTCULLIS)
            line(player, "!!grid?? of stones and a portcullis.", ln++, stage >= PAST_PORTCULLIS)
            ln++
        }
        if (stage >= PAST_PORTCULLIS) {
            val orbs = Integer.bitCount(getAttribute(player, ATTR_ORBS, 0))
            line(player, "Randas' journal says he left four !!orbs of light?? in", ln++, stage >= WELL_OPEN)
            line(player, "the tunnels around the well. Iban's furnace destroys them;", ln++, stage >= WELL_OPEN)
            line(player, "the well will not take me while their light remains.", ln++, stage >= WELL_OPEN)
            if (stage < WELL_OPEN) line(player, "I have destroyed $orbs of the four orbs.", ln++)
            ln++
        }
        if (stage >= WELL_OPEN) {
            val well = getAttribute(player, ATTR_WELL, 0)
            line(player, "I climbed down the well into the lower caverns. A second", ln++, stage >= DOORS_OPEN)
            line(player, "well before some great doors asks for three !!crests of the", ln++, stage >= DOORS_OPEN)
            line(player, "blessed?? and a !!creature's remains??.", ln++, stage >= DOORS_OPEN)
            if (stage < DOORS_OPEN) {
                line(player, "I have thrown ${Integer.bitCount(well and 7)} of the three paladins' badges into it.", ln++)
                line(player, "I have thrown the unicorn's horn into it.", ln++, well and 8 != 0)
            }
            ln++
        }
        if (stage >= DOORS_OPEN) {
            line(player, "The doors opened on a vast cavern, Iban's lair. Koftik is", ln++, stage >= MET_NILOOF)
            line(player, "losing his mind down here. He spoke of !!dwarves?? to the south.", ln++, stage >= MET_NILOOF)
            ln++
        }
        if (stage >= MET_NILOOF) {
            line(player, "Niloof the dwarf says only the witch !!Kardia?? knows how to", ln++, stage >= HAVE_DOLL)
            line(player, "destroy Iban. She lives on the platforms above.", ln++, stage >= HAVE_DOLL)
            ln++
        }
        if (stage >= HAVE_DOLL) {
            line(player, "Kardia's chest held a !!doll of Iban?? and her history of him.", ln++, stage >= DOLL_COMPLETE)
            line(player, "The doll needs Iban's four elements to undo him:", ln++, stage >= DOLL_COMPLETE)
            line(player, "his !!shadow??, kept by three demons", ln++, getAttribute(player, ATTR_SHADOW, false))
            line(player, "his !!flesh??, the ashes of his tomb", ln++, getAttribute(player, ATTR_ASHES, false))
            line(player, "his !!blood??, from the giant spider Kalrag", ln++, getAttribute(player, ATTR_BLOOD, false))
            line(player, "his !!conscience??, the dove in one of the cages", ln++, getAttribute(player, ATTR_DOVE, false))
            ln++
        }
        if (stage >= DOLL_COMPLETE) {
            line(player, "The doll is complete. Only followers of Zamorak may enter", ln++, stage >= IBAN_DEAD)
            line(player, "Iban's !!temple??; its well is where the doll must go.", ln++, stage >= IBAN_DEAD)
            ln++
        }
        if (stage >= IBAN_DEAD) {
            line(player, "Iban is destroyed and his temple fell. I should find !!Koftik??", ln++, stage >= COMPLETE)
            line(player, "and tell !!King Lathas?? the pass is open.", ln++, stage >= COMPLETE)
            ln++
        }
        if (stage >= COMPLETE) {
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Underground Pass Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.IBANS_STAFF_1409, 230)
        drawReward(player, "5 Quest Points", ln++)
        drawReward(player, "3,000 Agility XP", ln++)
        drawReward(player, "3,000 Attack XP", ln++)
        drawReward(player, "Iban's staff and the Iban Blast spell", ln++)
        drawReward(player, "15 death runes, 30 fire runes", ln++)
        rewardXP(player, Skills.AGILITY, 3000.0)
        rewardXP(player, Skills.ATTACK, 3000.0)
        addItemOrDrop(player, Items.DEATH_RUNE_560, 15)
        addItemOrDrop(player, Items.FIRE_RUNE_554, 30)
        if (!hasAnItem(player, arrayOf(Items.IBANS_STAFF_1409, Items.IBANS_STAFF_1410)).exists()) addItemOrDrop(player, Items.IBANS_STAFF_1409)
    }

    override fun hasRequirements(player: Player) = canStart(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        val value = when { stage == 0 -> 0; stage >= COMPLETE -> VARP_COMPLETE; else -> minOf(10, maxOf(1, stage / 10)) }
        setVarp(player, VARP, value, true)
        // the quest list (clientscript 5) reads a started Underground Pass from bit 11 of varp 162, not from varp 161
        val started = getVarp(player, STARTED_VARP)
        setVarp(player, STARTED_VARP, if (stage in 1 until COMPLETE) started or STARTED_BIT else started and STARTED_BIT.inv(), true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
