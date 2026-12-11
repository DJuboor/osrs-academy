package content.quest.tailoftwocats

import content.data.Quests
import content.skill.summoning.Pet
import content.skill.summoning.Pets
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - The amulet interface's component roles (4 nose, 5/6/7 eyes and mouth, 8/9 whisker buttons, 15-22 edge glows by
 *   position) are read from the cache's interface 48 layout and default animations, not from a script.
 * - Summon puff gfx 86, arrow projectile 10, dragonfire projectile 393, KBD breath anim 81, death anim 836, bow anim
 *   426, bed/table anim 832, rake 2273, dibber 2291: common ids, not checked against the 2006 scene.
 * - Cutscene tiles inside regions 13100, 7494, 13099, 9033, 8011 are chosen, not taken from the original.
 * - Bob's 10 haunt tiles (the three named by the OSRS page are its coordinates; the rest are town centres matching
 *   his place chat).
 * - White robes accepted: desert shirt 1833 / robe 1835, druid's robe 538 / 540.
 */

/**
 * A Tail of Two Cats (2006): Unferth of Burthorpe has lost Bob, his cat. Hild enchants your catspeak amulet to find
 * him; Bob is lovesick for Neite, who wants a cat of family and status. Gertrude and Reldo point at Robert the Strong,
 * the Sphinx hypnotises Bob and his memory of the dragonkin proves it, and Bob leaves you his human to look after:
 * five chores, then a hypochondriac to "cure" with a vial of water while dressed as a doctor or nurse.
 *
 * Built by the content README's method for a quest with no 2004 script. Dialogue is the OSRS transcript's, word for word
 * (`archive/online/osrs/transcripts-quests/Transcript_A Tail of Two Cats.wikitext`, the RS one where OSRS has a gap);
 * the stage numbers are the cache's own varbit 1028 (varp 568, complete at 70), which also draws Neite by Unferth's
 * house at 60 to 70; the chores are the cache's varbits 1029 to 1033 on the same varp, drawing the bed, fireplace,
 * table, Unferth's hair (NPC 2654) and his patch. Ids and tiles are this world's cache and map.
 */
@Initializable
class ATailOfTwoCats : Quest(Quests.A_TAIL_OF_TWO_CATS, 119, 118, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 568
        const val VARBIT = 1028
        const val VARBIT_COMPLETE = 70
        /** The chores, as the cache draws them: bed 0 unmade 1 made; fire 0 out 1 laid 2 lit; table 0 bare 1 empty
         *  dishes 2 milk 3 cake 4 both; hair 0 bald, 4 long, 8 cut; patch 0-2 weeds 3 raked 4-7 growing 8 grown. */
        const val VB_BED = 1029
        const val VB_FIRE = 1030
        const val VB_TABLE = 1031
        const val VB_HAIR = 1032
        const val VB_PATCH = 1033
        /** Which way the amulet's nose points, 0 north clockwise to 7 north-west. */
        const val VB_LOCATOR = 1034

        const val STARTED = 5           // Unferth: ask Hild
        const val SPOKEN_HILD = 10      // Hild: bring five death runes
        const val ENCHANTED = 15        // the amulet finds Bob
        const val FOUND_BOB = 20        // Bob is lovesick: ask Gertrude about his parents
        const val ASKED_GERTRUDE = 25   // ask Reldo about Robert the Strong
        const val ASKED_RELDO = 30      // back to Bob
        const val TOLD_BOB = 35         // the Sphinx
        const val CHORES = 40           // Bob's list
        const val CHORES_DONE = 45      // talk to Unferth
        const val UNFERTH_ILL = 50      // the Apothecary
        const val GOT_HAT = 55          // cure Unferth as a doctor or nurse
        const val CURED = 60            // find Bob once more
        const val HOLIDAY_SEEN = 65     // Unferth
        const val COMPLETE = 100

        const val CATSPEAK = 4677
        const val CATSPEAK_E = 6544
        const val MOUSE_TOY = 6541
        const val PRESENT = 6542
        const val LAMP = 6543
        const val CHORES_LIST = 6545
        const val RECIPE = 6546
        const val DOCTORS_HAT = 6547
        const val NURSE_HAT = 6548
        const val DEATH_RUNE = 560
        const val VIAL_OF_WATER = 227
        const val CHOCOLATE_CAKE = 1897
        const val BUCKET_OF_MILK = 1927
        const val BUCKET = 1925
        const val SHEARS = 1735
        const val RAKE = 5341
        const val DIBBER = 5343
        const val POTATO_SEED = 5318
        const val TINDERBOX = 590
        /** White robes Unferth believes: the desert shirt and robe, and the druid's robes. */
        val WHITE_TOPS = intArrayOf(1833, 538)
        val WHITE_BOTTOMS = intArrayOf(1835, 540)

        /** When the potatoes were planted (ms) and how long they take, 15 to 35 minutes. */
        const val ATTR_PLANTED = "/save:twocats:planted"
        const val ATTR_GROW_MS = "/save:twocats:grow-ms"

        fun stage(player: Player) = getQuestStage(player, Quests.A_TAIL_OF_TWO_CATS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.A_TAIL_OF_TWO_CATS, stage) }

        /** The cat following you, if a cat or kitten is (Unferth, Hild, Bob and the Sphinx talk to it). */
        fun cat(player: Player): Pet? = (player.familiarManager.familiar as? Pet)?.takeIf { p ->
            p.name.lowercase().let { "cat" in it || "kitten" in it }
        }
        fun hasCat(player: Player) = cat(player) != null
        /** The NPC whose head speaks the cat's lines. */
        fun catHead(player: Player) = cat(player)?.id ?: 768

        private val CAT_ITEMS: IntArray by lazy {
            listOf(Pets.CAT, Pets.CAT_1, Pets.CAT_2, Pets.CAT_3, Pets.CAT_4, Pets.CAT_5, Pets.CAT_6, Pets.HELLCAT)
                .flatMap { listOf(it.babyItemId, it.grownItemId, it.overgrownItemId) }.filter { it > 0 }.toIntArray()
        }
        /** A cat of your own anywhere: following, carried or banked. */
        fun ownsCat(player: Player) = hasCat(player) || CAT_ITEMS.any { inInventory(player, it) || inBank(player, it) }

        fun wearingCatspeak(player: Player) = inEquipment(player, CATSPEAK) || inEquipment(player, CATSPEAK_E)
        fun hasAmuletE(player: Player) = inInventory(player, CATSPEAK_E) || inEquipment(player, CATSPEAK_E) || inBank(player, CATSPEAK_E)
        fun hasHat(player: Player) = intArrayOf(DOCTORS_HAT, NURSE_HAT).any { inInventory(player, it) || inEquipment(player, it) || inBank(player, it) }
        /** "Doctor" or "Nurse", by the hat you wear (Doctor when neither). */
        fun title(player: Player) = if (inEquipment(player, NURSE_HAT)) "Nurse" else "Doctor"

        fun choresDone(player: Player) = getVarbit(player, VB_BED) == 1 && getVarbit(player, VB_FIRE) == 2 &&
            getVarbit(player, VB_TABLE) == 4 && getVarbit(player, VB_HAIR) == 8 && getVarbit(player, VB_PATCH) == 8
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = stage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Unferth?? in his house in", ln++)
            line(player, "!!Burthorpe??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Icthlarin's Little Helper??", ln++, isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER))
            line(player, "A !!cat?? of my own following me", ln++, hasCat(player))
            line(player, "To wear an !!Amulet of Catspeak??", ln++, wearingCatspeak(player))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Unferth hasn't seen Bob, his cat, for a week.", ln++, true)
        ln++
        when {
            stage < SPOKEN_HILD -> line(player, "His friend !!Hild?? lives just up the road and may be able to help.", ln++)
            stage < ENCHANTED -> {
                line(player, "Hild can enchant my !!Amulet of Catspeak?? to find Bob if I bring", ln++)
                line(player, "her !!5 death runes??.", ln++)
            }
            else -> line(player, "Hild enchanted my Amulet of Catspeak so it can find Bob.", ln++, true)
        }
        if (stage == ENCHANTED) {
            line(player, "I should !!open the amulet?? and use the whiskers to point its nose", ln++)
            line(player, "towards !!Bob??.", ln++)
        }
        if (stage >= FOUND_BOB) {
            ln++
            line(player, "Bob has fallen for Neite, who won't have a cat with no family.", ln++, stage > FOUND_BOB)
            if (stage == FOUND_BOB) line(player, "!!Gertrude??, west of Varrock, raised Bob. She may know his parents.", ln++)
        }
        if (stage >= ASKED_GERTRUDE) {
            line(player, "Gertrude knows nothing; my cat thinks of Robert the Strong.", ln++, stage > ASKED_GERTRUDE)
            if (stage == ASKED_GERTRUDE) line(player, "!!Reldo?? in the Varrock Palace library knows the legend.", ln++)
        }
        if (stage >= ASKED_RELDO) {
            line(player, "Reldo read me the tale of Robert the Strong and the dragonkin.", ln++, stage > ASKED_RELDO)
            if (stage == ASKED_RELDO) line(player, "We should ask !!Bob?? if he is Robert the Strong.", ln++)
        }
        if (stage >= TOLD_BOB) {
            line(player, "Bob remembers nothing of it.", ln++, stage > TOLD_BOB)
            if (stage == TOLD_BOB) line(player, "The !!Sphinx?? in Sophanem may be able to reach his memories.", ln++)
        }
        if (stage >= CHORES) {
            ln++
            line(player, "Bob is Robert the Strong! He and Neite have gone away together", ln++, true)
            line(player, "and left me a list of chores to look after Unferth.", ln++, true)
            if (stage == CHORES) {
                line(player, "Tidy House", ln++, getVarbit(player, VB_BED) == 1)
                line(player, "Warm Human", ln++, getVarbit(player, VB_FIRE) == 2)
                line(player, "Feed Human", ln++, getVarbit(player, VB_TABLE) == 4)
                line(player, "Tidy Human", ln++, getVarbit(player, VB_HAIR) == 8)
                line(player, "Tend Garden", ln++, getVarbit(player, VB_PATCH) == 8)
            }
        }
        if (stage == CHORES_DONE) line(player, "The chores are done. I should see !!Unferth??.", ln++)
        if (stage >= UNFERTH_ILL) {
            line(player, "Unferth says he is ill and wants a doctor.", ln++, stage > UNFERTH_ILL)
            if (stage == UNFERTH_ILL) line(player, "The !!Apothecary?? in Varrock may know what to do.", ln++)
        }
        if (stage == GOT_HAT) {
            line(player, "I must dress in !!white robes?? and my !!hat??, hold nothing in my hands,", ln++)
            line(player, "and give !!Unferth?? a !!vial of water?? as a cure.", ln++)
        }
        if (stage >= CURED) {
            line(player, "Unferth is 'cured'.", ln++, true)
            if (stage == CURED) line(player, "!!Bob?? should be back by now; I should find him.", ln++)
        }
        if (stage == HOLIDAY_SEEN) line(player, "Bob and Neite had quite a holiday. I should tell !!Unferth??.", ln++)
        if (stage >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed A Tail of Two Cats!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, PRESENT, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "A present from Bob and Neite:", ln++)
        drawReward(player, "two 2,500 XP lamps and a mouse toy", ln++)
        drawReward(player, "A Doctor's or Nurse hat to keep", ln++)
        addItemOrDrop(player, PRESENT)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 5. */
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
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
