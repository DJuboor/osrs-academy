package content.quest.kennith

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
 * - The cache's map has no minecarts or steam vents in region 10572 (spawned at runtime in 2008). Their tiles here
 *   are guessed from the rail decor (29771-29773) and the walkthrough: carts at the rail ends, vents round the
 *   centre (`KennithMine.CARTS`, `VENTS_TWO`, `VENTS_THREE`). The villagers' posts, turns and timings (`WATCHES`)
 *   are designed from the walkthrough, not a source, so that in the first cavern the weak wall can be reached unseen
 *   (a simulation of the quest helper's walk checks it): the middle cart worker (7166) turns with the other two, not
 *   against them (else one of them always looks at the door), and the north-east watcher turns north from the east
 *   wall, not west (west and south in turn leave no way past him).
 * - The church box for the lure (2723-2734, 3277-3288), Kimberly's house box, the villagers' starting tiles,
 *   Kennith's house tile (2711,3282 from the quest page's map pin), Kent at the guild (2728,3346), the guards' and
 *   Ezekial's shrine tiles.
 * - NPC ids: Kennith in his house is 6373 (the 2009 Kennith with Talk-to; 7171 is the cache's varbit-4511 form, not
 *   used); Kimberly following 7169, in the bubble 7170; Kennith in the lair 7172, calmed 7174; the stealth and lure
 *   villagers 7165-7167 (no options in the cache).
 * - Animations and graphics: crouch 4855, collapse 836 (held by replaying), Kennith's power 1818 with graphic 1577,
 *   the bubble graphic 1576, lever 2140, throw 385, pick-up 832. All guessed.
 * - The train spots: varbit 4513 value 1 is 29812 at 2704,3292 (Mayor Hobb's hint), 2 is 29813 at 2723,3269 (by the
 *   water), 3 is 29814 at 2735,3296 (Ezekial's). Which hint goes with which spot is inferred from the tiles.
 */

/**
 * Kennith's Concerns (March 2008): the possessed villagers of Witchaven dig again under the shrine. Kennith's parents
 * act strangely, Kent slips a note to meet at the Legends' Guild and asks you to look after Kimberly, whose parents are
 * gone; twice you lure the villagers chanting at her walls into the church. Ezekial Lovecraft talks you past the guards
 * into the new mines, where you sneak through three caverns of slug-possessed miners (prospect a weak wall, then knock
 * them out by dropping volatile rubium into the steam vents), find Kimberly's parents Clive and Katherine, and learn
 * that Kennith did all of it over a lost toy train. Find the train in Witchaven and use it on him.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2008 and never reached OSRS): dialogue is
 * verbatim from the RuneScape wiki transcript (`archive/online/rs/transcripts-quests/`), the step order and rewards are
 * the quest page's, and the ids, tiles and varbits are this cache's: the quest varbit 4505 (varp 1204, bits 0-7),
 * whose values the cache's own Kimberly (7191), Kent-at-the-guild (7195) and post-quest train (29815) key on; the train's
 * three spots are varbit 4513 (locs 29812-29814); the shrine's wall opening is varbit 2618 (loc 18463). The mines are
 * region 10572 (2624-2687, 4864-4927), copied per player.
 */
@Initializable
class KennithsConcerns : Quest(Quests.KENNITHS_CONCERNS, 149, 148, 1, VARP, VARBIT, 0, STARTED, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1204
        const val VARBIT = 4505
        const val VARBIT_COMPLETE = 100
        /** 1-3: where Kimberly lost the train (29812 by Mayor Hobb's, 29813 by the water, 29814 by Ezekial's). */
        const val VB_TRAIN = 4513
        /** The shrine's east wall: 0 the Slug Menace's wall to push, 1 the wall opening. */
        const val VB_WALL_OPENING = 2618

        const val STARTED = 5              // Kennith: see what the villagers are doing under the shrine
        const val SPOKEN_GUARD = 10        // a villager at the excavation turned you away; a rockfall on the way back
        const val TOLD_KENNITH = 15        // Kennith only wants his parents: find Kent and Caroline by the church
        const val GOT_NOTE = 20            // Kent's note: meet him at the Legends' Guild
        const val SPOKEN_KENT = 25         // Kent: check that Kimberly is safe
        const val LURE_ONE = 27            // Kimberly: lure the four villagers into the church
        const val AT_KENNITH = 30          // the villagers are locked up: follow Kimberly to Kennith's house
        const val LURE_TWO = 35            // they escaped: lock them up again
        const val TO_EZEKIAL = 40          // follow Kimberly to Ezekial's shop
        const val MEET_EZEKIAL = 45        // Ezekial waits in the shrine: talk to the guards with him
        const val IN_MINES = 50            // first cavern: find a way to the lever that opens the metal door
        const val LEVER_PULLED = 55        // Ezekial is through: the steam vents of the second cavern
        const val CAVERN_TWO = 60          // the second cavern's villagers have collapsed
        const val CAVERN_THREE = 65        // the third's too: Kimberly's parents are beyond
        const val FIND_KENNITH = 70        // Clive and Katherine: go and find Kennith (the metal door by the lever)
        const val FIND_TRAIN = 75          // Kennith holds Kimberly: find his toy train in Witchaven
        const val COMPLETE = 100

        /** Per-account quest state that lives outside the stage. */
        const val ATTR_ROCKFALL = "/save:kennith:rockfall"     // the rockfall has happened
        const val ATTR_GUARD_ASKED = "/save:kennith:guard"     // a guard has already turned you away once
        const val ATTR_NOTE_LOST = "/save:kennith:note-given"
        const val ATTR_CRACK = "/save:kennith:crack"           // the first cavern's weak wall is broken through
        const val ATTR_VENTS2 = "/save:kennith:vents2"         // bit per vent filled in the second cavern
        const val ATTR_VENTS3 = "/save:kennith:vents3"
        const val ATTR_ROCK3 = "/save:kennith:rock3"           // the third cavern's centre rocks are broken
        const val ATTR_PARENTS = "/save:kennith:parents"       // Clive and Katherine have been spoken to
        const val ATTR_LAIR_SEEN = "/save:kennith:lair"        // Kennith's reveal has played

        const val NOTE = Items.NOTE_12632
        const val TRAIN = Items.TOY_TRAIN_12631
        const val RUBIUM = Items.RUBIUM_12630

        // Surface places (the cache's and the 2009 wiki's)
        val KENNITH_HOUSE: Location = Location.create(2711, 3282, 0)
        val KIMBERLY_HOUSE: Location = Location.create(2714, 3309, 0)
        val EZEKIAL_SHOP: Location = Location.create(2732, 3292, 0)
        val SHRINE_ENTRANCE: Location = Location.create(2696, 3283, 0)
        val SHRINE_ARRIVE: Location = Location.create(2697, 9683, 0)
        val SURFACE_ARRIVE: Location = Location.create(2697, 3284, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.KENNITHS_CONCERNS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.KENNITHS_CONCERNS, stage) }
        fun complete(player: Player) = isQuestComplete(player, Quests.KENNITHS_CONCERNS)
        fun canStart(player: Player) =
            hasRequirement(player, Quests.THE_SLUG_MENACE, false) && hasLevelStat(player, Skills.MINING, 46)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Kennith?? in his house", ln++)
            line(player, "west of the church in !!Witchaven??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!The Slug Menace??", ln++, isQuestComplete(player, Quests.THE_SLUG_MENACE))
            line(player, "Level 46 !!Mining??", ln++, hasLevelStat(player, Skills.MINING, 46))
            line(player, "Level 30 !!Agility?? would help, but is not required.", ln++, hasLevelStat(player, Skills.AGILITY, 30))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Kennith told me the villagers are digging under the shrine", ln++, stage >= SPOKEN_GUARD)
        line(player, "to the west of Witchaven again.", ln++, stage >= SPOKEN_GUARD)
        if (stage == STARTED) {
            line(player, "I should go into the !!shrine?? and see what they are doing.", ln++)
        }
        if (stage >= SPOKEN_GUARD) {
            line(player, "The villagers would not let me into their new mines, and", ln++, stage >= TOLD_KENNITH)
            line(player, "a rockfall nearly crushed me on the way out.", ln++, stage >= TOLD_KENNITH)
        }
        if (stage == SPOKEN_GUARD) line(player, "I should tell !!Kennith?? what I found.", ln++)
        if (stage >= TOLD_KENNITH) {
            line(player, "Kennith lost all interest in the sea slugs. He only wants", ln++, stage >= GOT_NOTE)
            line(player, "his parents, so I went to find !!Kent?? and !!Caroline??.", ln++, stage >= GOT_NOTE)
        }
        if (stage == TOLD_KENNITH) line(player, "They are outside the east side of the !!church??.", ln++)
        if (stage >= GOT_NOTE) {
            line(player, "Kent slipped me a note: he wants to meet me at the", ln++, stage >= SPOKEN_KENT)
            line(player, "entrance of the !!Legends' Guild??.", ln++, stage >= SPOKEN_KENT)
        }
        if (stage >= SPOKEN_KENT) {
            line(player, "Kent is worried about a girl called !!Kimberly??, who lost", ln++, stage >= LURE_ONE)
            line(player, "Kennith's favourite toy train. She lives in the north of town.", ln++, stage >= LURE_ONE)
        }
        if (stage in LURE_ONE until TO_EZEKIAL) {
            line(player, "Villagers are chanting at Kimberly's walls. I must lure all", ln++, stage > LURE_ONE && stage != LURE_TWO)
            line(player, "four of them into the !!church?? and lock them in.", ln++, stage > LURE_ONE && stage != LURE_TWO)
            if (stage == AT_KENNITH) line(player, "Then follow Kimberly to !!Kennith's house??.", ln++)
            if (stage == LURE_TWO) line(player, "They escaped while we talked to Kennith. Lock them up again.", ln++)
        }
        if (stage >= TO_EZEKIAL) {
            line(player, "Twice I locked the villagers in the church, and Kimberly", ln++, stage >= MEET_EZEKIAL)
            line(player, "took me to !!Ezekial Lovecraft??.", ln++, stage >= MEET_EZEKIAL)
        }
        if (stage >= MEET_EZEKIAL) {
            line(player, "Ezekial will talk the guards in the !!shrine?? into letting", ln++, stage >= IN_MINES)
            line(player, "us into the mines.", ln++, stage >= IN_MINES)
        }
        if (stage >= IN_MINES) {
            line(player, "I sneaked through the first cavern and pulled the lever", ln++, stage >= LEVER_PULLED)
            line(player, "that opens the !!metal door?? for Ezekial.", ln++, stage >= LEVER_PULLED)
        }
        if (stage == IN_MINES) line(player, "Prospect the !!east wall?? for a weakness and break through.", ln++)
        if (stage >= LEVER_PULLED) {
            line(player, "Ezekial says !!rubium?? in the !!steam vents?? will overheat the", ln++, stage >= CAVERN_THREE)
            line(player, "villagers in the next caverns until they collapse.", ln++, stage >= CAVERN_THREE)
        }
        if (stage >= CAVERN_THREE) {
            line(player, "Beyond the third cavern are Kimberly's parents, !!Clive?? and", ln++, stage >= FIND_KENNITH)
            line(player, "!!Katherine??.", ln++, stage >= FIND_KENNITH)
        }
        if (stage >= FIND_KENNITH) {
            line(player, "I must find !!Kennith??. The metal door opposite the lever", ln++, stage >= FIND_TRAIN)
            line(player, "leads somewhere I have not been.", ln++, stage >= FIND_TRAIN)
        }
        if (stage >= FIND_TRAIN) {
            line(player, "Kennith did all of this for revenge on Kimberly for losing", ln++, stage >= COMPLETE)
            line(player, "his toy train. He holds her in an energy bubble.", ln++, stage >= COMPLETE)
            if (stage < COMPLETE) {
                line(player, "I must find the !!toy train?? in Witchaven and give it to him.", ln++)
                line(player, "!!Kimberly?? may remember where she lost it.", ln++)
            }
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
            line(player, "Ezekial will buy any !!rubium?? I mine for him.", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Kennith's Concerns!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, TRAIN, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "12,000 Mining XP", ln++)
        drawReward(player, "5,000 Agility XP", ln++)
        drawReward(player, "Access to the mines under Witchaven", ln++)
        drawReward(player, "Rubium to mine and sell to Ezekial", ln++)
        drawReward(player, "Super fishing explosives", ln++)
        rewardXP(player, Skills.MINING, 12000.0)
        rewardXP(player, Skills.AGILITY, 5000.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
        updateVarps(player)
    }

    override fun hasRequirements(player: Player) =
        hasRequirement(player, Quests.THE_SLUG_MENACE, false) && hasLevelStat(player, Skills.MINING, 46)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        // The shrine's wall opening stays open from the start of this quest (The Slug Menace opens it in 2009).
        if (stage > 0) setVarbit(player, VB_WALL_OPENING, 1, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
