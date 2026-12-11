package content.quest.slugmenace

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Interface 460's component ids (torn-page layers 13-15, outlines 16-18, models 1-6, whole page 12, congratulation
 *   19) are OSRS's (RuneLite gameval). 530's 460 is an if1 interface, undumped. 462's buttons come from the 530 if3
 *   dump: Select 22-24, Show 25-27 (taken from the "Show/Select" header column order), Rotate 28, Up 29, Right 30,
 *   Left 31, Down 32, Flip 33.
 * - Fragment turn animations: base 1113 (4811-4818, no NPC linked) is taken as the four turns plus the four flipped
 *   turns, with 4811 as "home". Start offsets are mine.
 * - Dead sea slug tile 2347,5096 ("just west of the imposing door"): the nearest the shrine path reaches; 2346,5093 is walled off.
 * - Shrine geometry: the wall's Enter puts you at 2321,5104 (the 530 copy of the room is offset -381,-4584). Passage
 *   18440 crosses one tile along x. Shortcut 18444 crosses on x with a 1-in-4 slip.
 * - Prince and Mayor spawn on a free tile next to the player at the doors. The Mother Mallum appears 2 north of
 *   where the Prince died. The emergency teleport lands at 2697,3283, outside the ruin.
 * - Shaping and empowering odds: `min(95, 40 + level)` percent. 2006's odds are not on record.
 * - Chat-heads: possessed O'Niall uses npc 4873 and possessed Maledict uses 4879. The world NPCs 4872/4878 are not
 *   morphed per player, because the cache has no wrapper for them.
 * - Lines with no transcript text, written by me: the page "Read" text, "You place the X rune into the door.", "Only
 *   melee attacks can hurt the Slug Prince.", "You need all three fragments of the page.", "There is no answer."
 *   (Contact outside the quest), and Jorral's / Jeb's fallback "Hello there." All journal text.
 * - The shrine's Enter lands on 2323,5104 (2321,5104 is not a tile to stand on).
 */

/**
 * The Slug Menace (2006): Sir Tiffy sends a Temple Knight to Witchaven, where Col. O'Niall suspects the Mayor. The
 * shrine west of the town hides a door the Temple Knights sealed over the Mother Mallum; Jorral reads its glyphs, the
 * three pages of Maledict's holy book (one torn in three and stuck with Bailey's sea slug glue) teach five runes, and
 * the runes open the door onto the Slug Prince. Savant pulls the player out before the Mother Mallum takes them.
 *
 * Built by the content README's method from sources with no 2004 script: dialogue word for word from the OSRS transcript
 * (`archive/online/osrs/transcripts-quests/Transcript_The Slug Menace.wikitext`), steps from the OSRS quest helper,
 * ids and tiles from this cache (`server/dumps/530/config`) and dump.json. The stage numbers are the quest's own varbit
 * (2610, varp 874: 14 when complete), so the cache's NPC morphs (the villagers taken one by one, Jeb on the
 * platform) and the helper's steps key on them unchanged.
 */
@Initializable
class SlugMenace : Quest(Quests.THE_SLUG_MENACE, 110, 109, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 874
        const val VARBIT = 2610               // SLUG2_MAIN: the stage itself, 14 when complete
        const val VARBIT_COMPLETE = 14

        const val STARTED = 1                 // Sir Tiffy: report to Col. O'Niall in Witchaven
        const val MET_ONIALL = 2              // speak to Mayor Hobb, Brother Maledict and Holgart
        const val SEARCH_SHRINE = 3           // O'Niall: take a good look at the shrine
        const val DOOR_SCANNED = 4            // the door's glyphs transcribed: Jorral can read them
        const val TRANSLATED = 5              // Jorral: the Mother Mallum
        const val SAVANT_MALLUM = 6           // Savant has told the history
        const val TOLD_ONIALL = 7             // O'Niall: ask the priest
        const val MALEDICT_TAKEN = 8          // the Mayor has made Maledict one of the family
        const val FIND_PAGES = 9              // the three pages of the holy book
        const val NEED_GLUE = 10              // swamp paste would ruin the parchment: render a dead sea slug
        const val HAVE_GLUE = 11              // the page, the runes, the door
        const val PRINCE_DEAD = 12            // Savant pulled the player out: report to Sir Tiffy
        const val COMPLETE = 100

        // The quest's own varbits (RuneLite's gameval names), all on varp 874
        const val VB_FIXED_PAGE = 2611
        const val VB_SAVANT_GOTINFO = 2612
        const val VB_SAVANT_SCAN = 2613
        const val VB_TRACK_HOLGART = 2614     // also turns the platform's Holgart into Jeb (npc 4871)
        const val VB_TRACK_HOBB = 2615
        const val VB_TRACK_MALEDICT = 2616
        const val VB_ALL_TRACKS = 2617        // the three above together: 7
        const val VB_DOORBIT = 2618           // the shrine's false wall (loc 18463): 0 the wall, 1 the opening
        const val VB_TORN_PAGES = 2619
        const val VB_DOORSCAN = 2620
        const val VB_SCAN_MAYOR = 2621
        const val VB_USED_EARTH = 2622
        const val VB_USED_AIR = 2623
        const val VB_USED_FIRE = 2624
        const val VB_USED_WATER = 2625
        const val VB_USED_MIND = 2626
        const val VB_USED_RUNES = 2627        // the five above together: 31
        const val VB_HAVESLUG = 2631

        // NPCs (530 ids, by name and tile in dump.json and npc_spawns.json)
        const val TIFFY = 2290
        const val SAVANT = 2748
        const val ONIALL = 4872
        const val ONIALL_TAKEN = 4873
        const val HOBB = 4874
        const val MALEDICT = 4878
        const val MALEDICT_FAMILY = 4879
        const val HOLGART = 700
        const val JEB = 4896                  // the boatman (the cache shows him from stage 2 and on the platform)
        const val BAILEY = 695
        const val LOVECRAFT = 4856
        const val JORRAL = 2932
        const val MOTHER_MALLUM = 4889
        const val SLUG_PRINCE = 4890
        val VILLAGERS = intArrayOf(4883, 4885, 4887)          // the shown forms the cache drops as the quest goes on
        val TAKEN_VILLAGERS = intArrayOf(4884, 4886, 4888)    // the shown forms it adds

        // Items
        const val COMMORB = 6635              // Wanted!'s
        const val COMMORB_V2 = 9681
        const val SLUG_GLUE = 9680
        const val TRANSCRIPTION = 9682
        const val DEAD_SLUG = 9683
        const val PAGE_1 = 9684               // Shape-Earth, Shape-Air
        const val PAGE_2 = 9685               // Shape-Fire, Shape-Water
        const val PAGE_3 = 9686               // Shape-Mind
        val FRAGMENTS = intArrayOf(9687, 9688, 9689)
        const val SWAMP_PASTE = 1941
        const val CHISEL = 1755
        val ESSENCE = intArrayOf(7936, 1436)  // pure first

        const val ATTR_DESK = "/save:slug2:desk"
        const val ATTR_LOVECRAFT = "/save:slug2:lovecraft"
        const val ATTR_BAILEY = "/save:slug2:bailey"

        fun stage(player: Player) = getQuestStage(player, Quests.THE_SLUG_MENACE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.THE_SLUG_MENACE, stage) }
        fun vb(player: Player, id: Int) = getVarbit(player, id)
        fun setVb(player: Player, id: Int, value: Int) = setVarbit(player, id, value, true)
        fun hasOrb(player: Player) = inInventory(player, COMMORB_V2)
        fun ownsOrb(player: Player) = hasAnItem(player, COMMORB_V2, true).exists()
        fun allTracks(player: Player) = vb(player, VB_ALL_TRACKS) == 7

        /** Mark one of the three people O'Niall named as spoken to (bits 11 to 13 of the varp). */
        fun track(player: Player, varbit: Int) = setVb(player, varbit, 1)

        /**
         * Hooked from the older Witchaven and Falador dialogue plugins (one `// academy:` line each): true when this quest has
         * something to say to [npc] and has opened it.
         */
        @JvmStatic
        fun answer(player: Player, npc: NPC?): Boolean {
            npc ?: return false
            val dialogue = SlugMenaceDialogues.forNpc(player, npc) ?: return false
            openDialogue(player, dialogue, npc)
            return true
        }

        /** Can the player buy proselyte armour from Sir Tiffy? */
        fun proselyteAllowed(player: Player) = isQuestComplete(player, Quests.THE_SLUG_MENACE)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Sir Tiffy Cashien?? in", ln++)
            line(player, "!!Falador Park??.", ln++)
            ln++
            line(player, "To start this quest I will need:", ln++)
            line(player, "To have completed !!Wanted!??", ln++, hasRequirement(player, Quests.WANTED, false))
            line(player, "To have completed !!Sea Slug??", ln++, isQuestComplete(player, Quests.SEA_SLUG))
            line(player, "Level 30 !!Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= 30)
            line(player, "Level 30 !!Runecrafting??", ln++, getStatLevel(player, Skills.RUNECRAFTING) >= 30)
            line(player, "Level 30 !!Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 30)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Sir Tiffy Cashien has sent me to Witchaven on a mission.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I should report to !!Col. O'Niall?? on the pier in !!Witchaven??.", ln++)
            line(player, "The code phrase is 'In Falador, the geese fly backwards on", ln++)
            line(player, "Tuesdays'.", ln++)
        }
        if (stage >= MET_ONIALL) {
            line(player, "Col. O'Niall has told me about the Mayor's strange behaviour.", ln++, stage > MET_ONIALL)
            ln++
        }
        if (stage == MET_ONIALL) {
            line(player, "I should speak to !!Mayor Hobb??.", ln++, vb(player, VB_TRACK_HOBB) == 1)
            line(player, "I should speak to !!Brother Maledict?? at the church.", ln++, vb(player, VB_TRACK_MALEDICT) == 1)
            line(player, "I should speak to !!Holgart?? the fisherman.", ln++, vb(player, VB_TRACK_HOLGART) == 1)
            if (allTracks(player)) line(player, "Then report back to !!Col. O'Niall??.", ln++)
        }
        if (stage == SEARCH_SHRINE) {
            line(player, "I need to investigate the !!shrine?? west of Witchaven.", ln++)
        }
        if (stage >= DOOR_SCANNED) {
            line(player, "I found a hidden passage under the shrine leading to a pair", ln++, true)
            line(player, "of imposing doors covered in glyphs.", ln++, true)
            ln++
        }
        if (stage == DOOR_SCANNED) {
            line(player, "!!Jorral??, north-west of Ardougne, may be able to translate", ln++)
            line(player, "the !!door transcription??.", ln++)
        }
        if (stage >= TRANSLATED) {
            line(player, "Jorral told me the doors hold back the Mother Mallum.", ln++, true)
            ln++
        }
        if (stage in TRANSLATED..SAVANT_MALLUM) {
            line(player, "I should tell !!Col. O'Niall?? what I have learned.", ln++)
        }
        if (stage in TOLD_ONIALL..MALEDICT_TAKEN) {
            line(player, "Col. O'Niall suggested I speak to !!Brother Maledict??.", ln++)
        }
        if (stage >= FIND_PAGES) {
            line(player, "Three pages of Maledict's holy book have been stolen.", ln++, stage > FIND_PAGES)
            ln++
        }
        if (stage == FIND_PAGES) {
            line(player, "I need to find the !!three pages??.", ln++)
            line(player, "!!Page 1??", ln++, getAttribute(player, ATTR_DESK, false))
            line(player, "!!Page 2??", ln++, getAttribute(player, ATTR_LOVECRAFT, false))
            line(player, "!!Page 3??", ln++, vb(player, VB_TORN_PAGES) == 1)
        }
        if (stage == NEED_GLUE) {
            line(player, "Swamp paste would ruin the parchment. Savant says a", ln++)
            line(player, "!!dead sea slug?? rendered down by someone who knows", ln++)
            line(player, "aquatic cooking will make a glue.", ln++)
        }
        if (stage == HAVE_GLUE) {
            if (vb(player, VB_FIXED_PAGE) == 0) {
                line(player, "I need to glue the !!three fragments?? of the last page", ln++)
                line(player, "back together.", ln++)
            } else {
                line(player, "The pages show how to shape !!air, water, earth, fire?? and", ln++)
                line(player, "!!mind?? runes and empower them at their altars.", ln++)
                line(player, "Then I can open the !!imposing doors?? beneath the shrine.", ln++)
            }
        }
        if (stage >= PRINCE_DEAD) {
            line(player, "I opened the doors and killed the Slug Prince, but the", ln++, true)
            line(player, "Mother Mallum is free. Savant teleported me out.", ln++, true)
            ln++
        }
        if (stage == PRINCE_DEAD) {
            line(player, "I should report to !!Sir Tiffy Cashien?? in Falador Park.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "Sir Tiffy has promoted me to Proselyte.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Slug Menace!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, COMMORB_V2, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "3,500 Crafting XP", ln++)
        drawReward(player, "3,500 Runecrafting XP", ln++)
        drawReward(player, "3,500 Thieving XP", ln++)
        drawReward(player, "Promotion to Proselyte", ln++)
        rewardXP(player, Skills.CRAFTING, 3500.0)
        rewardXP(player, Skills.RUNECRAFTING, 3500.0)
        rewardXP(player, Skills.THIEVING, 3500.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        QuestRequirements.SLUG_MENACE.requirements.all { it.evaluate(player).first }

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
