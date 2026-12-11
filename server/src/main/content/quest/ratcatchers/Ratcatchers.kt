package content.quest.ratcatchers

import content.data.Quests
import content.skill.summoning.Pet
import content.skill.summoning.Pets
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Rat pole:** 6773 is empty (it has no Remove-rat option) and 6774-6779 hold one to six rats.
 * - **Pit rat ids:** OSRS 1020-1022 map to 3007-3009 (Port Sarim). OSRS 4610-4618 map to 3010-3012 (Varrock),
 *   3013-3015 (Ardougne) and 3016-3018 (Keldagrim). This is by the id blocks: OSRS 1010-1013 map to 530 2997-3000 by
 *   name.
 * - **Rats needed to win:** 6 in Varrock, 7 in Keldagrim, 8 in Port Sarim. Only Ardougne's 5 is sourced.
 * - **Fights:**
 *   - Cats tire after 60 rounds.
 *   - Hit and damage formulas, the tactic modifiers, and the house cat's stats are mine.
 *   - Fish heals 3 (karambwanji 1).
 *   - A careful cat flees at a quarter of its hitpoints.
 * - **Rat catch chances by cat kind** (20/60/85/40) and the 1-in-5 lazy-to-wily chance.
 * - **Mansion:** the guards' second patrol points, and the save-point tiles (2847,5066 / 2847,5101 / 2848,5104 plane
 *   1). Trellis landings are 5104 plane 1 and 5106 plane 0. Jimmy's return tile is 2562,3318.
 *   No source gives the guards' real rounds (the OSRS wiki's guard tiles are an image not in the archive; quest-helper
 *   has only the climb path), so a save-point teleport gives 5 ticks in which no one spots the player (Mansion.GRACE).
 *   Upstairs, taking the source's checkpoint "on the balcony behind the wall" as the fixed point, the balcony guard
 *   walks the corridor's middle (2842-2850 along y 5100) and the hall guard paces the hall (2846-2848 along y 5093):
 *   no guard ever sees the checkpoint or the trellis top, and every upstairs rat can be reached unseen at every phase
 *   (tested at the game's own sight).
 * - **King rat corner** (3271,3379,1), its cat tile (3272,3379,1), and the warehouse "leave" box. No clipping was
 *   printed.
 * - **Pit tiles:**
 *   - Landing tiles for Ardougne (2661,9640), Varrock (2896,5097) and Keldagrim (1944,4703,1).
 *   - Exit tiles.
 *   - Arena centres (from the active rat walls).
 * - **Snake charm accepts** the low D raised an octave, or the eighth hole (itself a high D), for the fifth note.
 * - **Port Sarim playing area:** 3005-3060 × 3185-3260. The cutscene's dock tile is 3028,3229.
 * - **Diary wording** "Have a full rat pole" and "Earn a cat training medal from Gertrude" (2009's exact text not
 *   found).
 * - **Rats caught for the medal** are counted per player, not per cat.
 * - Keldagrim's pit landing is 1943,4705,1 (1944,4703 is not a tile to stand on).
 */

/**
 * Ratcatchers (2005). Gertrude sends a cat owner to the Sisters Grime in the Varrock sewers; then Jimmy Dazzler's
 * mansion, Hooknosed Jack's warehouse and the King rat, Smokin' Joe's rats in Keldagrim, and Felkrash's task in Port
 * Sarim, done the way she once did it: a snake charmer's tune that walks every rat in the port into the sea. Each step
 * opens a city's rat pit (RatPits.kt).
 *
 * Sources: the dialogue is the RuneScape Wiki transcript, played from `data/academy/transcripts/ratcatchers.wikitext`
 * (RcBook); the stages are the quest's own varbit (1404, on varp 607, complete at 127) as the OSRS quest helper keys
 * them; ids and tiles are this cache's and `dump.json`'s. A config that runs past 100 cannot be kept as stage numbers
 * here (the engine reads 100 as complete), so each stage is the varbit's value halved and [updateVarps] sends the real
 * value ([VARBIT_OF]).
 */
@Initializable
class Ratcatchers : Quest(Quests.RATCATCHERS, 101, 100, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 607
        const val VARBIT = 1404
        const val VARBIT_COMPLETE = 127

        // Stages: the varbit's value halved (the varbit value in the comment).
        const val STARTED = 2           // 5: Gertrude: the two ladies in the Varrock sewers
        const val CATCH_EIGHT = 5       // 10: the sisters: catch 8 rats with your cat
        const val CAUGHT_EIGHT = 7      // 15: back to the sisters
        const val SEE_JIMMY = 10        // 20: Jimmy Dazzler in Ardougne
        const val HAVE_DIRECTIONS = 12  // 25: follow the directions to the mansion
        const val IN_MANSION = 15       // 30: catch the six party rats unseen
        const val MANSION_CLEAR = 17    // 35: back to Jimmy
        const val SEE_JACK = 20         // 40: Hooknosed Jack in south-east Varrock
        const val POISON_HOLES = 25     // 50: poison the four holes in the warehouse
        const val HOLES_POISONED = 27   // 55: back to Jack
        const val POX_SICK = 28         // 57: Jack's cat Pox ate the poisoned rats
        const val SEE_APOTHECARY = 30   // 60: the apothecary
        const val GET_INGREDIENTS = 32  // 65: milk, unicorn horn dust, marrentill
        const val HAVE_ANTIPOISON = 35  // 70: take the cat antipoison to Jack
        const val POX_CURED = 37        // 75: Jack has more to say
        const val KILL_KING_RAT = 40    // 80: one rat survived
        const val KING_RAT_DEAD = 42    // 85: back to Jack
        const val SEE_JOE = 45          // 90: Smokin' Joe in Keldagrim
        const val SMOKE_RATS = 47       // 95: smoke the rat hole
        const val RATS_SMOKED = 50      // 100: back to Joe
        const val SEE_FELKRASH = 52     // 105: Felkrash in the Port Sarim pits
        const val ONE_STROKE = 55       // 110: rid the port of rats in one stroke
        const val SEE_CHARMER = 57      // 115: the snake charmer of Pollnivneach
        const val HAVE_TUNE = 60        // 120: play the tune in Port Sarim
        const val RATS_DROWNED = 62     // 125: Felkrash saw it
        const val COMPLETE = 100        // 127

        private val VARBIT_OF = mapOf(STARTED to 5, CATCH_EIGHT to 10, CAUGHT_EIGHT to 15, SEE_JIMMY to 20,
            HAVE_DIRECTIONS to 25, IN_MANSION to 30, MANSION_CLEAR to 35, SEE_JACK to 40, POISON_HOLES to 50,
            HOLES_POISONED to 55, POX_SICK to 57, SEE_APOTHECARY to 60, GET_INGREDIENTS to 65, HAVE_ANTIPOISON to 70,
            POX_CURED to 75, KILL_KING_RAT to 80, KING_RAT_DEAD to 85, SEE_JOE to 90, SMOKE_RATS to 95,
            RATS_SMOKED to 100, SEE_FELKRASH to 105, ONE_STROKE to 110, SEE_CHARMER to 115, HAVE_TUNE to 120,
            RATS_DROWNED to 125)

        fun varbitValue(stage: Int) = if (stage >= COMPLETE) VARBIT_COMPLETE else VARBIT_OF.filterKeys { it <= stage }.maxByOrNull { it.key }?.value ?: 0

        // The quest's other varbits on varp 607 (RuneLite's names)
        val RATHOLE = intArrayOf(1406, 1407, 1408, 1409)   // RATCATCH_RATHOLE_1..4
        const val CAT_KNOWS_DRILL = 1410                    // RATCATCH_CATKNOWSDRILL
        const val FLUTE_FINGERS = 1412                      // VC_FINGERS_CURRENT: the note shown on the flute
        const val FLUTE_HIGH = 1413                         // VC_NOTE_CURRENT_HI: the octave button
        val MANSION_RAT = intArrayOf(1424, 1425, 1426, 1427, 1428, 1429) // VC_RATON_OFF1..6: hides each party rat

        const val ATTR_SEWER_RATS = "/save:ratcatchers:sewer-rats"     // rats the cat caught for the sisters
        const val ATTR_RATS_CAUGHT = "/save:ratcatchers:rats-caught"   // every rat the cat has caught (Gertrude's medal)
        const val ATTR_SMOKED_ONCE = "/save:ratcatchers:smoked-once"   // the first smoking failed
        const val ATTR_HEARD_STORY = "/save:ratcatchers:face-story"    // The Face told the snake charmer story
        const val ATTR_TACTIC = "ratcatchers:tactic"                    // the King rat fight: 1 careful, 2 go get it

        const val CATSPEAK = Items.CATSPEAK_AMULET_4677
        const val CATSPEAK_E = Items.CATSPEAK_AMULETE_6544
        val RAT_POLES = intArrayOf(Items.RAT_POLE_6773, Items.RAT_POLE_6774, Items.RAT_POLE_6775, Items.RAT_POLE_6776, Items.RAT_POLE_6777, Items.RAT_POLE_6778, Items.RAT_POLE_6779)

        fun stage(player: Player) = getQuestStage(player, Quests.RATCATCHERS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.RATCATCHERS, stage) }
        fun catspeak(player: Player) = inEquipment(player, CATSPEAK) || inEquipment(player, CATSPEAK_E)

        /** The player's cat on the ground, if the follower is one. */
        fun cat(player: Player): Pet? {
            val pet = player.familiarManager.familiar as? Pet ?: return null
            return if (kind(pet.itemId) != CatKind.NONE) pet else null
        }

        /** A cat item in the backpack (a picked-up cat). */
        fun catItem(player: Player): Int? = player.inventory.toArray().filterNotNull().map { it.id }.firstOrNull { kind(it) != CatKind.NONE }

        fun kind(itemId: Int): CatKind {
            val pet = Pets.forId(itemId) ?: return CatKind.NONE
            return when (pet) {
                Pets.CAT, Pets.CAT_1, Pets.CAT_2, Pets.CAT_3, Pets.CAT_4, Pets.CAT_5, Pets.CAT_6, Pets.HELLCAT -> when (itemId) {
                    pet.babyItemId -> CatKind.KITTEN
                    pet.grownItemId -> CatKind.CAT
                    else -> CatKind.OVERGROWN
                }
                else -> if (pet.name.startsWith("WILY_")) (if (itemId == pet.babyItemId) CatKind.WILY else CatKind.LAZY) else CatKind.NONE
            }
        }

        /** The NPC that shows a cat item (for the fights). */
        fun catNpc(itemId: Int): Int = Pets.forId(itemId)?.getNpcId(itemId) ?: org.rs09.consts.NPCs.CAT_768
    }

    enum class CatKind { NONE, KITTEN, CAT, OVERGROWN, WILY, LAZY }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Gertrude?? in her house", ln++)
            line(player, "west of !!Varrock??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Icthlarin's Little Helper??", ln++, isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER))
            line(player, "A !!cat?? or !!kitten??", ln++)
            line(player, "To have started !!The Giant Dwarf?? to reach !!Keldagrim??", ln++, getQuestStage(player, Quests.THE_GIANT_DWARF) > 0)
            limitScrolling(player, ln, true)
            return
        }
        fun step(done: Boolean, vararg text: String) { for (t in text) line(player, t, ln++, done); ln++ }
        step(stage > STARTED, "Gertrude told me about two ladies in the !!Varrock sewers?? who", "know a lot about rat catching.")
        if (stage >= CATCH_EIGHT) step(stage > CATCH_EIGHT, "Grimesquit and Phingspet want my cat to catch !!8 rats?? in the", "sewers before they will tell me anything.${if (stage == CATCH_EIGHT) " (" + getAttribute(player, ATTR_SEWER_RATS, 0) + "/8)" else ""}")
        if (stage >= CAUGHT_EIGHT) step(stage > CAUGHT_EIGHT, "My cat caught the rats. I should go back to the sisters.")
        if (stage >= SEE_JIMMY) step(stage > SEE_JIMMY, "The sisters gave me a rat pole and sent me to !!Jimmy Dazzler??", "in his house west of the Flying Horse Inn in !!East Ardougne??.")
        if (stage >= HAVE_DIRECTIONS) step(stage > IN_MANSION, "Jimmy wants a merchant's !!mansion?? cleared of !!six rats?? without", "the guards seeing me. His !!directions?? will take me there.")
        if (stage >= MANSION_CLEAR) step(stage > MANSION_CLEAR, "My cat caught every rat in the mansion. Jimmy will want to know.")
        if (stage >= SEE_JACK) step(stage > SEE_JACK, "Jimmy opened the Ardougne rat pits to me and sent me to", "!!Hooknosed Jack?? in the roughest part of south-east !!Varrock??.")
        if (stage >= POISON_HOLES) step(stage > POISON_HOLES, "Jack wants the four rat holes in the !!warehouse?? south of him", "poisoned with !!poisoned cheese??.")
        if (stage >= HOLES_POISONED) step(stage > HOLES_POISONED, "I poisoned all four holes.")
        if (stage >= POX_SICK) step(stage > POX_SICK, "Jack's cat !!Pox?? ate some of the poisoned rats.")
        if (stage >= SEE_APOTHECARY) step(stage > GET_INGREDIENTS, "The !!Apothecary?? in Varrock can make a cat antipoison from a", "!!bucket of milk??, !!unicorn horn dust?? and a clean !!marrentill??.")
        if (stage >= HAVE_ANTIPOISON) step(stage > HAVE_ANTIPOISON, "I have the !!cat antipoison??. Pox needs it quickly.")
        if (stage >= POX_CURED) step(stage > POX_CURED, "Pox is cured.")
        if (stage >= KILL_KING_RAT) step(stage > KILL_KING_RAT, "One rat survived: the !!King rat??. My cat will have to fight it", "through the !!hole in the wall?? of the warehouse. I can pass it", "!!fish?? through the hole.")
        if (stage >= KING_RAT_DEAD) step(stage > KING_RAT_DEAD, "My cat killed the King rat.")
        if (stage >= SEE_JOE) step(stage > SEE_JOE, "Jack opened the Varrock rat pits to me and sent me to", "!!Smokin' Joe?? in east !!Keldagrim??.")
        if (stage >= SMOKE_RATS) step(stage > SMOKE_RATS, "Joe needs his rats smoked out: a !!pot of weeds??, lit with a", "!!tinderbox??, used on the rat hole beside him.")
        if (stage >= RATS_SMOKED) step(stage > RATS_SMOKED, "My cat and I smoked out the rats.")
        if (stage >= SEE_FELKRASH) step(stage > SEE_FELKRASH, "Joe showed me the Keldagrim pits and sent me to !!The Face?? in", "!!Port Sarim??. Felkrash in the Port Sarim rat pits wants me.")
        if (stage >= ONE_STROKE) step(stage > ONE_STROKE, "Felkrash wants every rat in Port Sarim gone in !!one stroke??.")
        if (stage >= SEE_CHARMER) step(stage > SEE_CHARMER, "The Face's story: Felkrash learned to charm animals from the", "!!snake charmer?? of !!Pollnivneach??.")
        if (stage >= HAVE_TUNE) step(stage > HAVE_TUNE, "The snake charmer sold me a !!snake charm?? and a !!music scroll??.", "I must play the tune in !!Port Sarim??.")
        if (stage >= RATS_DROWNED) step(stage > RATS_DROWNED, "Every rat in the port followed my tune into the sea.", "I should tell !!Felkrash??.")
        if (stage >= COMPLETE) line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, stage < COMPLETE)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Ratcatchers Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.RAT_POLE_6779, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "4,500 Thieving XP", ln++)
        drawReward(player, "A rat pole", ln++)
        drawReward(player, "Overgrown cats can be trained", ln++)
        drawReward(player, "Access to the rat pits", ln++)
        rewardXP(player, Skills.THIEVING, 4500.0)
        if (RAT_POLES.none { hasAnItem(player, it).exists() }) addItemOrDrop(player, Items.RAT_POLE_6773)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values halved, so it starts at 2. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        setVarbit(player, VARBIT, varbitValue(stage(player)), true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
