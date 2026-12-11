package content.quest.meetinghistory

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Quest-list colour: varbit 5075 (varp 1274), what the quest list (clientscript 5) reads: 20 complete, 0 not started.
 * - Jack 8015 used in both eras (no second Jack id near the quest's); Laura 8004 = Past A, 8005 = Past B; Roger 8006
 *   = A, 8018 = B.
 * - Interface 774 buttons: 12 loop -> Present, 13 stem -> Past B, 14 teeth -> Past A (by the order of the text
 *   labels).
 * - Campfire varbit values per tasks done (7/10/10/15/20 from the objects' child tables; which task drives which
 *   fire is inferred).
 * - Tiles: landings A 3295,5272 and B 3357,5208 (both through getTeleportLocation); NPC spawns (Laura A 3303,5289;
 *   Jack 3301,5280 / 3364,5210; Roger 3295,5288 / 3357,5218; Baby Sarah on the basket 3296,5287; Snowy 3299,5281;
 *   Laura B 3366,5222; Sarah 3347,5219; Max 3370,5205); spades 3287,5283 and 3372,5225; Haluned 3268,5283; garden
 *   trigger box 3279-3287 x 5273-5294. None checked against clipping.
 * - Animations: dig 830, grind 364, bury/stroke 827, Haluned teleport 8939 + gfx 1576.
 */

/**
 * Meeting History (5 August 2008), the sequel to Making History: Jorral's papers say the enchanted key can be rubbed to
 * travel. Rubbed on the flowers west of the sheep pen north of East Ardougne it takes the player to the First Age, to
 * the farm of the first human family on Gielinor (Past A, map region 13138), and later to the same farm about twenty
 * years on (Past B, region 13393). Helping the family in the earlier past changes the later one: Jack's quiz and the
 * fruit trees, baby Sarah's medicine, a map for Laura and her buried brooch. Each of Jack, Roger and Laura then tells a
 * story (three cutscenes on the portal map, region 13650), and Jorral hears the whole picture.
 *
 * Sources: dialogue word for word from `archive/online/rs/transcripts-quests/Transcript_Meeting History.wikitext`,
 * taking the "historical dialogue" lines where the transcript marks a line as rewritten after 2009 ("RuneScape" for
 * "Gielinor"); steps from the RS quest page and quick guide; requirements (Making History and Druidic Ritual), reward
 * and the after-quest treasure hunt from the 2009 wiki snapshot. Ids and tiles are this cache's: the six fruit-tree
 * patches of Past A and the six trees of Past B share one varbit each (5079-5084, values 1 pear .. 6 plum, 0 empty),
 * the five campfires of Past B are varbits 5075-5078, the museum's case is 5091, and interface 774 is the key's
 * "Where do you want to rub the key?" screen. The quest list (clientscript 5) reads the first campfire's varbit, 5075, as
 * the quest's own (20 complete; its fire shows at 15 and 20), and the stage numbers below are
 * this world's, shared by journal, code and guide.
 */
@Initializable
class MeetingHistory : Quest(Quests.MEETING_HISTORY, 156, 155, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1274
        const val VARBIT = 5075
        const val VARBIT_COMPLETE = 20

        const val NOTES_GIVEN = 10   // Jorral gave the enchanted key notes: find the spot and rub the key
        const val IN_THE_PAST = 20   // the first trip: Ardougne Ago
        const val MET_LAURA = 30     // Laura says this is RuneScape: back to Jorral
        const val RESEARCHED = 40    // Jorral: rub different parts of the key; help the family
        const val ALL_TOLD = 90      // all three stories heard: tell Jorral
        const val COMPLETE = 100

        // items
        const val KEY = 13591            // the enchanted key with its Rub option
        const val OLD_KEY = 6754         // Making History's key, before the Meeting History image
        const val NOTES = 13569
        const val BOWL = 13570
        const val MILK = 13571
        const val GUAM = 13572
        const val HONEY = 13573
        const val MILK_HONEY = 13574
        const val MEDICINE = 13575
        const val MAP = 13576
        const val PAPYRUS = 13577
        const val CHARCOAL = 13578
        const val SPADE = 13579
        const val POT = 13580
        const val PESTLE = 13587
        const val GROUND_GUAM = 13588
        const val BUCKET = 13589
        const val BROOCH = 13592
        const val TOME = 13593
        /** The six seedlings in their varbit order: 1 pear, 2 mango, 3 quince, 4 lemon, 5 avocado, 6 plum. */
        val SEEDLINGS = intArrayOf(13581, 13582, 13583, 13584, 13585, 13586)
        val TREE_NAMES = arrayOf("pear", "mango", "quince", "lemon", "avocado", "plum")
        val PAST_ITEMS = intArrayOf(BOWL, MILK, GUAM, HONEY, MILK_HONEY, MEDICINE, MAP, PAPYRUS, CHARCOAL, SPADE, POT,
            PESTLE, GROUND_GUAM, BUCKET, BROOCH) + SEEDLINGS

        // people
        const val JORRAL = 2932
        const val JORRAL_2 = 8007
        const val SARAH = 8003        // Sarah grown up, Past B
        const val LAURA_A = 8004
        const val LAURA_B = 8005
        const val ROGER_A = 8006
        const val GUTHIX = 8008
        const val MAX = 8009
        val FIRST_HUMANS = intArrayOf(8010, 8011, 8012, 8013)
        const val HALUNED = 8014
        const val JACK = 8015         // the boy in Past A and the young man in Past B
        const val BABY_SARAH = 8016
        const val SNOWY = 8017
        const val ROGER_B = 8018

        // scenery
        const val BEDSIDE_TABLE = 38100
        const val SIDE_TABLE = 38101
        const val TALL_SHELVES = 38105    // the south-west and south-east corners: papyrus and charcoal
        const val SHORT_SHELVES = 38106   // the bowl
        const val BASKET = 38107
        const val POTS = 38114
        const val SOIL_MOUND = 38126
        const val BEEHIVE = 38026
        const val GRAVE = 38047
        const val BARRIER_A = 38144
        const val BARRIER_B = 38145
        val SEEDLING_OBJECTS = intArrayOf(38013, 38014, 38015, 38016, 38017, 38018)
        const val EMPTY_PATCH = 38019
        /** Past B's trees: alive and dead, in the seedlings' order. */
        val LIVE_TREES = intArrayOf(38057, 38055, 38061, 38053, 38051, 38059)
        val DEAD_TREES = intArrayOf(38058, 38056, 38062, 38054, 38052, 38060)

        class Patch(val wrapper: Int, val varbit: Int, val right: Int, val wrong: Int)
        /** Past A's six patches (Past B's trees at the same varbits sit 64 east and 64 south). The right tree is the one
         *  Past B's patch draws alive; the starting layout puts every seedling in another's patch. */
        val PATCHES = listOf(
            Patch(38153, 5083, 5, 3), // 3285,5276: avocado, by the water (Sarah: "closer to water")
            Patch(38155, 5082, 4, 5), // 3281,5276: lemon
            Patch(38157, 5080, 2, 4), // 3281,5281: mango
            Patch(38159, 5079, 1, 2), // 3281,5286: pear
            Patch(38161, 5084, 6, 1), // 3281,5291: plum
            Patch(38163, 5081, 3, 6), // 3285,5291: quince
        )
        val CAMPFIRE_VARBITS = intArrayOf(5075, 5076, 5077, 5078)
        const val VARBIT_MUSEUM = 5091
        const val KEY_INTERFACE = 774

        // places
        val SPOT = Location(2592, 3365, 0)            // the flowers west of the sheep pen
        const val PAST_A_REGION = 13138
        const val PAST_B_REGION = 13393
        const val STORY_REGION = 13650                // the portal of the first humans
        val LAND_A = Location(3295, 5272, 0)
        val LAND_B = Location(3357, 5208, 0)
        val SPADE_A = Location(3287, 5283, 0)         // the backyard, by the pile of pots
        val SPADE_B = Location(3372, 5225, 0)         // inside Laura's finished shed

        // progress, one attribute per family member
        const val ATTR_JACK = "/save:meetinghistory:jack"     // 1 met the boy, 2 the quiz (trees asked), 4 story heard
        const val ATTR_ROGER = "/save:meetinghistory:roger"   // 1 story begun, 2 story heard
        const val ATTR_LAURA = "/save:meetinghistory:laura"   // 1 wants a map, 2 map given, 3 brooch lost, 4 buried, 5 dug up, 6 story heard
        const val ATTR_RUBBED = "/save:meetinghistory:rubbed"
        const val ATTR_TOME = "/save:meetinghistory:tome"
        const val JACK_MET = 1; const val JACK_TREES = 2; const val JACK_DONE = 4
        const val ROGER_STORY = 1; const val ROGER_DONE = 2
        const val LAURA_WANTS_MAP = 1; const val LAURA_MAP = 2; const val LAURA_BROOCH = 3
        const val LAURA_BURIED = 4; const val LAURA_DUG = 5; const val LAURA_DONE = 6

        fun stage(p: Player) = getQuestStage(p, Quests.MEETING_HISTORY)
        fun setStage(p: Player, stage: Int) { if (stage(p) < stage) setQuestStage(p, Quests.MEETING_HISTORY, stage) }
        fun jack(p: Player) = getAttribute(p, ATTR_JACK, 0)
        fun roger(p: Player) = getAttribute(p, ATTR_ROGER, 0)
        fun laura(p: Player) = getAttribute(p, ATTR_LAURA, 0)
        fun setJack(p: Player, v: Int) { if (jack(p) < v) setAttribute(p, ATTR_JACK, v); sync(p) }
        fun setRoger(p: Player, v: Int) { if (roger(p) < v) setAttribute(p, ATTR_ROGER, v); sync(p) }
        fun setLaura(p: Player, v: Int) { if (laura(p) < v) setAttribute(p, ATTR_LAURA, v); sync(p) }

        fun owns(p: Player, id: Int) = inInventory(p, id) || inEquipment(p, id) || inBank(p, id)
        fun ownsKey(p: Player) = owns(p, KEY) || owns(p, OLD_KEY)

        fun treesRight(p: Player) = PATCHES.all { getVarbit(p, it.varbit) == it.right }

        /** The family members helped, as Max counts them by the campfires: Jack, Roger, Laura's map, Laura's brooch. */
        fun helped(p: Player): Int = (if (jack(p) >= JACK_DONE) 1 else 0) + (if (roger(p) >= ROGER_DONE) 1 else 0) +
            (if (laura(p) >= LAURA_MAP) 1 else 0) + (if (laura(p) >= LAURA_DONE) 1 else 0)

        fun allTold(p: Player) = jack(p) >= JACK_DONE && roger(p) >= ROGER_DONE && laura(p) >= LAURA_DONE

        fun era(p: Player): Int = when (p.location.regionId) { PAST_A_REGION -> 1; PAST_B_REGION -> 2; else -> 0 }

        /** The varbits the past and the museum are drawn from, from the saved state. */
        fun sync(p: Player) {
            val h = helped(p)
            setVarbit(p, 5078, when { h >= 4 -> 20; h >= 1 -> 7; else -> 0 }, true)
            setVarbit(p, 5076, if (h >= 2) 10 else 0, true)
            setVarbit(p, 5077, if (h >= 3) 10 else 0, true)
            // the quest list's varbit too: 20 complete, else 1 while in progress (its fire shows only at 15 and 20)
            setVarbit(p, VARBIT, when { stage(p) >= COMPLETE -> VARBIT_COMPLETE; h >= 4 -> 15; stage(p) > 0 -> 1; else -> 0 }, true)
            setVarbit(p, VARBIT_MUSEUM, if (stage(p) >= COMPLETE) 1 else 0, true)
        }

        /** The seedlings as Laura first planted them, each in another's patch. Set once, when the quest starts. */
        fun plantWrong(p: Player) {
            for (patch in PATCHES) setVarbit(p, patch.varbit, patch.wrong, true)
        }

        fun landing(era: Int): Location = RegionManager.getTeleportLocation(if (era == 1) LAND_A else LAND_B, 2)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Jorral?? at the !!outpost??", ln++)
            line(player, "north-west of !!West Ardougne??.", ln++)
            line(player, "I will need to have completed:", ln++)
            line(player, "!!Making History??", ln++, isQuestComplete(player, Quests.MAKING_HISTORY))
            line(player, "!!Druidic Ritual??", ln++, isQuestComplete(player, Quests.DRUIDIC_RITUAL))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Jorral has papers that speak of a second use for the", ln++, at > NOTES_GIVEN)
        line(player, "!!enchanted key??. I should !!feel?? the key to find where to !!rub?? it,", ln++, at > NOTES_GIVEN)
        line(player, "carrying nothing but the key and his notes.", ln++, at > NOTES_GIVEN)
        if (at in IN_THE_PAST until RESEARCHED) {
            ln++
            line(player, "The key took me somewhere strange.", ln++, at >= MET_LAURA)
            if (at < MET_LAURA) line(player, "I should find out where I am from the people living here.", ln++)
            else {
                line(player, "!!Laura?? says this is RuneScape, but there are no castles: I am", ln++)
                line(player, "in the past. I should rub the key and tell !!Jorral??.", ln++)
            }
        }
        if (at >= RESEARCHED) {
            ln++
            line(player, "I went back in time, to the first human family on RuneScape.", ln++, true)
            line(player, "Rubbing different parts of the key takes me to different", ln++, at >= ALL_TOLD)
            line(player, "times. I should help the family and learn their stories:", ln++, at >= ALL_TOLD)
            val j = jack(player)
            line(player, when {
                j >= JACK_DONE -> "Jack told me how magic began."
                j >= JACK_TREES && treesRight(player) -> "The fruit trees grow. I should talk to !!Jack?? in the later past."
                j >= JACK_TREES -> "!!Jack?? wants to know why his mother's !!fruit trees?? never grew."
                else -> "!!Jack?? wants to be a great druid."
            }, ln++, j >= JACK_DONE)
            line(player, if (roger(player) >= ROGER_DONE) "Roger told me where the family came from."
                else "!!Roger??'s baby !!Sarah?? will not stop crying.", ln++, roger(player) >= ROGER_DONE)
            val l = laura(player)
            line(player, when {
                l >= LAURA_DONE -> "Laura told me about Guthix."
                l >= LAURA_DUG -> "I dug up !!Laura??'s brooch: I should give it back to her."
                l >= LAURA_BURIED -> "I buried the brooch. It may still be there years later."
                l >= LAURA_BROOCH -> "!!Laura?? lost a family !!brooch?? on her travels."
                l >= LAURA_MAP -> "I gave the young !!Laura?? a map of the lands."
                l >= LAURA_WANTS_MAP -> "!!Laura?? wishes she'd had a !!map?? when she was young."
                else -> "!!Laura?? is busy building a shed."
            }, ln++, l >= LAURA_DONE)
        }
        if (at == ALL_TOLD) {
            ln++
            line(player, "I have all the information I need: I should tell !!Jorral??.", ln++)
        }
        if (at >= COMPLETE) {
            ln++
            line(player, "Jorral heard how the first humans came to RuneScape.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Meeting History Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, TOME, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "An old tome: 2,500 experience", ln++)
        drawReward(player, "in skills of level 25 or more", ln++)
        drawReward(player, "More treasure hunting with the", ln++)
        drawReward(player, "enchanted key", ln++)
        sync(player)
    }

    /** Quest.start would set stage 10 without the notes; Jorral starts it as he hands them over. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, NOTES_GIVEN)
        player.questRepository.syncronizeTab(player)
        plantWrong(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.MAKING_HISTORY) && isQuestComplete(player, Quests.DRUIDIC_RITUAL)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) = sync(player)

    override fun newInstance(`object`: Any?): Quest = this
}

/** Items carried other than the key and Jorral's notes, inventory and worn. */
internal fun carriesOtherThanKey(p: Player): Boolean =
    p.inventory.toArray().filterNotNull().any { it.id != MeetingHistory.KEY && it.id != MeetingHistory.NOTES } || !p.equipment.isEmpty

/** Jorral's offer: everything carried and worn except the key and the notes goes to the bank. */
internal fun depositAllButKey(p: Player) {
    val keep = p.inventory.toArray().filterNotNull().filter { it.id == MeetingHistory.KEY || it.id == MeetingHistory.NOTES }
    keep.forEach { p.inventory.remove(it) }
    dumpContainer(p, p.inventory)
    dumpContainer(p, p.equipment)
    keep.forEach { p.inventory.add(Item(it.id, it.amount)) }
}
