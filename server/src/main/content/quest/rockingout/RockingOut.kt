package content.quest.rockingout

import content.data.Quests
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Items mapped by name/examine and RS wiki item pages: files 13329 empty folder, 13330 marks folder, 13300 Wanda's
 *   file, 13301 "other" file; 13311 note; 13312/13314 ink full/empty; 13304 Karamthulhu's key.
 * - Broken hand -> piece mapping 13381..13385 -> fingers/thumb/hand/wrist/brace (one piece each; order guessed).
 * - Parrot chathead NPC 4535 for Izzy's parrot.
 * - Young Ralph spawn is multi-form 7859 (dump.npc: 0 -> 7832, 1 -> 7835, 2 -> 7834); facing = 2 is a guess between
 *   7834/7835.
 * - Tiles: Heavy-Handed Harry 3031,2985; officers' patrol tiles; Karamja landing 2970,2976; seabed arrival
 *   3796,9937,1; chain top 3817,3571; underwater spawns; flashback NPC tiles on region 7249; arrest-cutscene tiles.
 *   Walkability unverified.
 * - Customs Officer stats (27/27/27, 45 hp), giant lobster/crab (50s, 80 hp); pirate impling xp 497 (Gielinor)/350
 *   (Puro), table weight 5, loot from the RS wiki's first table; Braindeath 'rum' price 5 coins; a round for the
 *   barman 4 coins (his 20 gp refund / 5).
 * - Animations: 832 (tap/pick), 6723 (dive), 6999 (catch), 830 (dig), 536 (chest), 898 (assemble), 390/836 in the
 *   flashback.
 */

/**
 * Rocking Out (June 2008): Bill Teach sends you to be arrested so you can reach Young Ralph on Rock Island; Ralph will
 * only tell the tale of Rabid Jack once you carry the marks of the five captains who sank This Albatross (Braindeath,
 * Bill Teach, Brass Hand Harry, Izzy No-Beard, and Redbeard Frank for the dead One-Eyed Hector). The marks are
 * smuggled back into the prison in a confession folder, and Ralph's tale ends the quest.
 *
 * No 2004 script exists (the quest is 2008 and never reached OSRS): dialogue is Transcript:Rocking Out
 * (runescape.wiki, archive/online/rs) word for word, the step order is the RS quick guide's, and every id, varbit and
 * interface is this cache's: the quest's config is varbit 4797 (varp 1236 bits 0-10, complete at 100, from the 530
 * quest-list clientscript), and the cache's own multi-forms supply the rest (the bed 4793, Karamthulhu 4795, the
 * mess 4796, the pipes 4806, the perch rock 4811, Young Ralph 4812).
 */
@Initializable
class RockingOut : Quest(Quests.ROCKING_OUT, 154, 153, 2, VARP, VARBIT, 0, 1, COMPLETE_CONFIG) {

    companion object {
        const val VARP = 1236
        const val VARBIT = 4797
        const val COMPLETE_CONFIG = 100

        const val STARTED = 5           // Bill Teach: get arrested at the Rimmington Customs Office and see Young Ralph
        const val ARRESTED = 10         // in the cell on Rock Island: get Ralph's attention
        const val SPOKEN_RALPH = 20     // Ralph wants the five captains' marks
        const val GOT_FOLDER = 30       // the sergeant gave a folder for the "confession"
        const val HANDED_FOLDER = 40    // the folder of marks is with the sergeant: store everything and be taken back
        const val REARRESTED = 50       // back in the cell; the folder is in the evidence room
        const val FOLDER_BACK = 60      // the locker officer gave the folder back: show Ralph
        const val COMPLETE = 100

        // ---- varbits the cache's multi-forms read ----
        const val VB_BED = 4793         // 31687/31688: 0 a bed, 1 the bed with Izzy's lockpicks (Search)
        const val VB_KARAMTHULHU = 4795 // 7858: 0 Karamthulhu (Catch), 1 caught
        const val VB_MESS = 4796        // 31689: 0 planks, 1-3 sand, 4 the idol
        const val VB_PIPES = 4806       // 31690: 0 Listen/Tap, 1 Jiggle (the pipe is out)
        const val VB_PERCH = 4811       // 31691: 0 bare, 1 the fishy shirt, 2 a seagull on it
        const val VB_RALPH = 4812       // 7859: 0 back turned (7832), 1 7835, 2 facing the window (7834)

        // ---- saved progress that is not the stage ----
        const val A = "/save:rocko:"
        const val ATTR_SHIPS = "${A}ships"            // which of the three ships is the customs ship, the sunk one, the one that got away
        const val ATTR_ANSWER = "${A}answer"          // the notice board in words, for quest_helper ({attr:rocko:answer})
        const val ATTR_MET_SERGEANT = "${A}met-sergeant"
        const val ATTR_TITLE = "${A}title"
        const val ATTR_ARREST = "${A}arrest"          // arrested: store everything in the locker and talk to the sergeant
        const val ATTR_CUPS = "${A}cups"              // tin cup on the door: 3 is a face full of stew
        const val ATTR_IMPLEMENTS = "${A}implements"  // Harry handed over quill, ink and paper
        const val ATTR_PERCH = "${A}perch"
        const val ATTR_BILL = "${A}bill"              // 1 errand given (and the letter), 2 sworn into Mufassah's crew, 3 mark
        const val ATTR_HARRY = "${A}harry"            // 1 broken hands given, 2 ink pad and paper given, 3 mark shown
        const val ATTR_BRAIN = "${A}braindeath"       // 1 disguises, 2 asked for 'rum', 3 order written, 4 mark, 5 paid
        const val ATTR_DRINKS = "${A}drinks"
        const val ATTR_DISGUISES = "${A}disguises"    // bit per disguise the drunk barman fell for
        const val ATTR_FRANK = "${A}frank"            // 1 wants proof, 2 letter read (wants a captain's proof), 3 mark
        const val ATTR_TRANQ = "${A}tranquility"      // 1 letter written
        const val ATTR_DONNIE = "${A}donnie"          // 1 plans handed over
        const val ATTR_IZZY = "${A}izzy"              // 1 task (Wanda's brooch), 2 mark
        const val ATTR_KARAM = "${A}karamthulhu"
        const val ATTR_CHEST = "${A}chest"            // 1 unlocked
        const val ATTR_MESS = "${A}mess"
        const val ATTR_PARROT = "${A}parrot"          // 1 Mufassah handed over Achmed's parrot
        const val ATTR_CAGE = "${A}cage"              // 1 Bill handed over the magical cage
        const val ATTR_SKIP = "rocko:skip"            // "Something else": fall through to the NPC's own dialogue

        // ---- places ----
        val CELL = Location(3033, 2987, 0)
        val OUTSIDE_CELL = Location(3033, 2985, 0)
        val KARAMJA_SHORE = Location(2970, 2976, 0)   // by the glider, where the channel swim lands
        val SEABED = Location(3796, 9937, 1)
        val CHAIN_TOP = Location(3817, 3571, 0)
        val OFFICE = Location(2966, 3195, 0)

        // ---- items ----
        const val PRISON_TOP = Items.PRISON_UNIFORM_TOP_13316
        const val PRISON_LEGS = Items.PRISON_UNIFORM_TROUSERS_13317
        const val FISHY_TOP = Items.FISHY_PRISON_UNIFORM_TOP_13318
        const val TIN_CUP = Items.TIN_CUP_13319
        const val PAPER = Items.PAPER_13309
        const val CONFESSION = Items.CONFESSION_13310
        const val NOTE = Items.NOTE_13311
        const val INK = Items.INK_BOTTLE_13312
        const val INKY_PAPER = Items.INKY_PAPER_13313
        const val EMPTY_INK = Items.INK_BOTTLE_13314
        const val SMASHED_BOTTLE = Items.SMASHED_BOTTLE_13315
        const val PIPE = Items.PIPE_13321
        const val ACCORDION = Items.ACCORDION_13322
        const val HOLEY_ACCORDION = Items.ACCORDION_13323
        const val PIPE_ACCORDION = Items.ACCORDION_13324
        const val VACUUM_PUMP = Items.VACUUM_PUMP_13325
        const val PUMP_AND_GULL = Items.VACUUM_PUMP_AND_GULL_13326
        const val QUILL = Items.QUILL_13327
        const val INKY_QUILL = Items.INKY_QUILL_13328
        const val LOCKPICK = Items.CRUDE_LOCKPICK_13296
        const val CUSTOMS_SHIRT = Items.CUSTOMS_SHIRT_13297
        const val CUSTOMS_TROUSERS = Items.CUSTOMS_TROUSERS_13298
        const val CUSTOMS_HAT = Items.CUSTOMS_HAT_13299
        const val WANDA_FILE = Items.FILE_13300      // "A folder containing some documents."
        const val OTHER_FILE = Items.FILE_13301      // any other case's folder
        const val EMPTY_FOLDER = Items.FILE_13329
        const val MARKS_FOLDER = Items.FILE_13330
        const val BROOCH = Items.BROOCH_13302
        const val KEY = Items.KEY_13304              // "A key, once carried by a karamthulhu."
        const val CROWBAR = Items.CROWBAR_13305
        const val IDOL = Items.IDOL_OF_MANY_HEADS_13307
        const val INTRO_LETTER = Items.INTRODUCTION_LETTER_13380
        val BROKEN_HANDS = intArrayOf(13381, 13382, 13383, 13384, 13385)
        val HAND_PIECES = intArrayOf(13386, 13387, 13388, 13389, 13390) // fingers, thumb, hand, wrist, brace
        const val BRASS_HAND = Items.BRASS_HAND_13391
        const val INK_PAD = Items.INK_PAD_13392
        const val INKY_HAND = Items.INKY_HAND_13393
        const val HARRY_PAPER = Items.PAPER_13394
        val DISGUISES = intArrayOf(13396, 13397, 13398, 13399, 13400) // beard, moustache and nose, monocle, curly wig, straight wig
        const val ORDER = Items.ORDER_13401
        const val TRANQ_LETTER = Items.LETTER_13292
        const val PLANS = Items.PLANS_13293
        const val RUBBING = Items.CHARCOAL_RUBBING_13294
        const val EX_PARROT = Items.EX_PARROT_13331
        const val MAGIC_CAGE = Items.MAGICAL_CAGE_13332
        const val CAGED_PARROT = Items.EX_PARROT_IN_A_MAGIC_CAGE_13333
        const val CAGED_EX_EX = Items.EX_EX_PARROT_IN_A_MAGIC_CAGE_13334
        const val EX_EX_PARROT = Items.EX_EX_PARROT_13335

        const val BILL_MARK = Items.BILL_TEACHS_MARK_13308
        const val HARRY_MARK = Items.BRASS_HAND_HARRYS_MARK_13395
        const val BRAIN_MARK = Items.BRAINDEATHS_MARK_13402
        const val FRANK_MARK = Items.FRANKS_MARK_13295
        const val IZZY_MARK = Items.IZZYS_MARK_13303
        val MARKS = intArrayOf(BILL_MARK, HARRY_MARK, BRAIN_MARK, FRANK_MARK, IZZY_MARK)

        /** Everything the prison hands out or the island yields: it does not leave the Rock with you. */
        val PRISON_ITEMS = intArrayOf(PRISON_TOP, PRISON_LEGS, FISHY_TOP, TIN_CUP, Items.TIN_CUP_13320, PAPER, CONFESSION,
            NOTE, INK, INKY_PAPER, EMPTY_INK, SMASHED_BOTTLE, PIPE, ACCORDION, HOLEY_ACCORDION, PIPE_ACCORDION, VACUUM_PUMP,
            PUMP_AND_GULL, QUILL, INKY_QUILL, LOCKPICK, CUSTOMS_SHIRT, CUSTOMS_TROUSERS, CUSTOMS_HAT, OTHER_FILE)

        /** Pirate clothing the sergeant (and Captain Donnie) take as proof: three pieces worn. */
        val PIRATE_CLOTHES = intArrayOf(2651, 10774, 8949, 8950, 2997, 1025, 7110, 7112, 7114, 7116, 7122, 7124, 7126, 7128,
            7130, 7132, 7134, 7136, 7138, 8924, 8925, 8926, 8927, 8928, 13339, 13340, 13341, 13342, 13343, 13344, 13345,
            13346, 13347, 13348, 13349, 13350, 13351, 13352, 13353, 13354, 13355, 13357, 13358, 13360, 13362, 13364, 13366,
            13368, 13370, 13372, 13374, 13376, 13377, 13378)

        val SHIP_NAMES = arrayOf("The Reaver", "The Gnome's Promise", "The Saucy Wench")
        val TITLES = arrayOf("mighty pirate", "reaving corsair", "plundering scallywag")

        fun stage(player: Player) = getQuestStage(player, Quests.ROCKING_OUT)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.ROCKING_OUT, stage) }
        fun attr(player: Player, key: String) = getAttribute(player, key, 0)
        fun setAttr(player: Player, key: String, value: Int) { setAttribute(player, key, value); refresh(player) }
        fun refresh(player: Player) = player.questRepository.getQuest(Quests.ROCKING_OUT)?.updateVarps(player)
        fun lad(player: Player) = if (player.isMale) "lad" else "lass"
        fun pirateParts(player: Player) = PIRATE_CLOTHES.count { inEquipment(player, it) }
        fun looksPirate(player: Player) = pirateParts(player) >= 3
        fun customsDisguise(player: Player) = inEquipment(player, CUSTOMS_SHIRT) && inEquipment(player, CUSTOMS_TROUSERS) && inEquipment(player, CUSTOMS_HAT)
        fun hasAllMarks(player: Player) = MARKS.all { inInventory(player, it) }
        fun hasItem(player: Player, id: Int) = inInventory(player, id) || inEquipment(player, id) || inBank(player, id)

        /** The three ships, in the player's own roles: [customs ship, the one sunk, the one boarded that got away]. */
        fun ships(player: Player): Array<String> {
            var seed = getAttribute(player, ATTR_SHIPS, -1)
            if (seed !in 0..5) {
                seed = core.tools.RandomFunction.random(6)
                setAttribute(player, ATTR_SHIPS, seed)
                val s = order(seed)
                setAttribute(player, ATTR_ANSWER, "${s[0]} is the customs ship; ${s[1]} was sunk; ${s[2]} was boarded and got away")
            }
            return order(seed)
        }
        private fun order(seed: Int): Array<String> {
            val perms = arrayOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 1), intArrayOf(1, 0, 2), intArrayOf(1, 2, 0), intArrayOf(2, 0, 1), intArrayOf(2, 1, 0))
            return perms[seed].map { SHIP_NAMES[it] }.toTypedArray()
        }

        /** True when a talk-to on [npc] belongs to Rocking Out; opens the quest's dialogue. */
        @JvmStatic
        fun answer(player: Player, npc: NPC): Boolean {
            if (getAttribute(player, ATTR_SKIP, false)) { removeAttribute(player, ATTR_SKIP); return false }
            val dialogue: Any = when (npc.id) {
                NPCs.BILL_TEACH_3155, NPCs.BILL_TEACH_3159 -> if (billHasSomething(player)) BillTeachRockingDialogue() else return false
                NPCs.REDBEARD_FRANK_375 -> if (stage(player) >= SPOKEN_RALPH) RedbeardRockingDialogue() else return false
                NPCs.BARTENDER_734 -> if (attr(player, ATTR_BRAIN) >= 1) RustyAnchorRockingDialogue() else return false
                NPCs.CAPTAIN_BRAINDEATH_2827 -> if (stage(player) >= SPOKEN_RALPH && attr(player, ATTR_BRAIN) < 6) BraindeathRockingDialogue() else return false
                NPCs.CAPTAIN_DONNIE_2830 -> if (attr(player, ATTR_FRANK) >= 2 && attr(player, ATTR_FRANK) < 3) DonnieRockingDialogue() else return false
                NPCs.CAPN_IZZY_NO_BEARD_437 -> if (stage(player) >= SPOKEN_RALPH && attr(player, ATTR_IZZY) < 3) IzzyRockingDialogue() else return false
                5667, 5668 -> if (attr(player, ATTR_FRANK) == 1 || attr(player, ATTR_TRANQ) == 1 && attr(player, ATTR_FRANK) < 2) TranquilityRockingDialogue() else return false
                else -> return false
            }
            core.game.dialogue.DialogueLabeller.open(player, dialogue, npc)
            return true
        }

        private fun billHasSomething(player: Player): Boolean {
            val s = stage(player)
            if (s in 1 until COMPLETE) return true
            if (s >= COMPLETE) return true
            return player.questRepository.getQuest(Quests.ROCKING_OUT)?.hasRequirements(player) == true
        }

        /** "Something else": the NPC's own dialogue, as if the quest had nothing to say. */
        fun fallThrough(player: Player, npc: NPC) {
            setAttribute(player, ATTR_SKIP, true)
            when (npc.id) {
                NPCs.BILL_TEACH_3155, NPCs.BILL_TEACH_3159 -> { removeAttribute(player, ATTR_SKIP); core.game.dialogue.DialogueLabeller.open(player, content.quest.cabinfever.BillTeachInnDialogue(), npc) }
                NPCs.CAPN_IZZY_NO_BEARD_437 -> { removeAttribute(player, ATTR_SKIP); openDialogue(player, content.area.brimhaven.CapnIzzyDialogue(0), npc) }
                NPCs.CAPTAIN_BRAINDEATH_2827 -> { removeAttribute(player, ATTR_SKIP); core.game.dialogue.DialogueLabeller.open(player, content.quest.rumdeal.CaptainBraindeathDialogue(), npc) }
                NPCs.CAPTAIN_DONNIE_2830 -> { removeAttribute(player, ATTR_SKIP); core.game.dialogue.DialogueLabeller.open(player, content.quest.rumdeal.CaptainDonnieDialogue(), npc) }
                5667, 5668 -> { removeAttribute(player, ATTR_SKIP); core.game.dialogue.DialogueLabeller.open(player, content.quest.greatbrainrobbery.TranquilityDialogue(), npc) }
                else -> openDialogue(player, npc.id, npc) // a dialogue plugin (Redbeard Frank, the Rusty Anchor's barman, Brother Tranquility's listener)
            }
        }

        /** Strips the player and sends them to the cell (the first time with Heavy-Handed Harry's welcome). */
        fun imprison(player: Player, first: Boolean) {
            removeAttribute(player, ATTR_ARREST)
            player.equipment.replace(Item(PRISON_TOP), EquipmentContainer.SLOT_CHEST)
            player.equipment.replace(Item(PRISON_LEGS), EquipmentContainer.SLOT_LEGS)
            player.musicPlayer.unlock(549) // Jailbird
            if (first) {
                RockingOutCutscenes.ArrestCutscene(player).start()
            } else {
                teleport(player, CELL)
            }
        }

        /** The channel swim and every other way off the Rock: the prison's things stay behind. */
        fun leaveRock(player: Player) {
            for (id in PRISON_ITEMS) {
                while (removeItem(player, id)) Unit
                if (inEquipment(player, id)) removeItem(player, id, core.api.Container.EQUIPMENT)
            }
        }

        // ---- hooks for the shared NPCs other quests own (one // academy: line at each owner) ----
        @JvmStatic
        fun needsNoBook(player: Player) = isQuestComplete(player, Quests.ROCKING_OUT)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Bill Teach?? in the !!Green??", ln++)
            line(player, "!!Ghost?? inn in !!Port Phasmatys?? or !!The Other Inn?? on !!Mos Le'Harmless??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!The Great Brain Robbery??", ln++, isQuestComplete(player, Quests.THE_GREAT_BRAIN_ROBBERY))
            line(player, "Level 60 Agility", ln++, hasLevelStat(player, Skills.AGILITY, 60))
            line(player, "Level 63 Thieving", ln++, hasLevelStat(player, Skills.THIEVING, 63))
            line(player, "Level 66 Crafting", ln++, hasLevelStat(player, Skills.CRAFTING, 66))
            line(player, "Level 69 Smithing", ln++, hasLevelStat(player, Skills.SMITHING, 69))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Bill Teach won't tell me who Rabid Jack is. He swore an oath.", ln++, stage > STARTED)
        if (stage == STARTED) {
            line(player, "The only one who can tell me is !!Young Ralph??, locked up in the", ln++)
            line(player, "!!Rock Island prison??. I need to get myself arrested for piracy", ln++)
            line(player, "at the !!Customs Office?? in south-east !!Rimmington??, dressed in", ln++)
            line(player, "at least !!three pieces of pirate clothing??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I got myself arrested and thrown into the Rock.", ln++, true)
        ln++
        if (stage == ARRESTED) {
            line(player, "!!Young Ralph?? is in the next cell, but he is deaf and has his", ln++)
            line(player, "back to me. I need to find something to make him !!turn around??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I fired a seagull at Young Ralph and he finally turned round.", ln++, true)
        ln++
        if (stage == SPOKEN_RALPH) {
            line(player, "Ralph will only tell the tale if I bring the !!marks?? of the", ln++)
            line(player, "captains who were there:", ln++)
            line(player, "!!Captain Braindeath?? on !!Braindeath Island??", ln++, inInventory(player, BRAIN_MARK))
            line(player, "!!Bill Teach?? in !!Port Phasmatys?? or !!Mos Le'Harmless??", ln++, inInventory(player, BILL_MARK))
            line(player, "!!Brass Hand Harry?? on !!Mos Le'Harmless??", ln++, inInventory(player, HARRY_MARK))
            line(player, "!!Cap'n Izzy No-Beard?? at the !!Brimhaven Agility Arena??", ln++, inInventory(player, IZZY_MARK))
            line(player, "!!Redbeard Frank?? in !!Port Sarim??, for One-Eyed Hector", ln++, inInventory(player, FRANK_MARK))
            ln++
            line(player, "I can swim back off the Rock from the !!pier?? on its east side.", ln++)
            if (hasAllMarks(player)) {
                line(player, "I have all five marks. Now I need to smuggle them to Ralph", ln++)
                line(player, "through the !!Customs Sergeant?? in !!Rimmington??.", ln++)
            }
            limitScrolling(player, ln, false); return
        }
        line(player, "I collected the marks of all five captains.", ln++, true)
        ln++
        when (stage) {
            GOT_FOLDER -> {
                line(player, "The !!Customs Sergeant?? gave me a folder for my 'confession'.", ln++)
                line(player, "I should put the !!marks?? in it and hand it to him.", ln++)
            }
            HANDED_FOLDER -> {
                line(player, "The sergeant has my folder of marks. I must store everything", ln++)
                line(player, "in the !!locker?? and talk to him to be taken back to the Rock.", ln++)
            }
            REARRESTED -> {
                line(player, "I'm back in my cell. My folder of marks is with the !!Locker??", ln++)
                line(player, "!!Officer?? on the top floor. Izzy's lockpicks are in the !!bed??,", ln++)
                line(player, "and a !!customs uniform?? would get me past the guards.", ln++)
            }
            FOLDER_BACK -> {
                line(player, "I have the folder of marks. I need to get back into my cell", ln++)
                line(player, "and show them to !!Young Ralph?? through the window.", ln++)
            }
        }
        if (stage >= COMPLETE) {
            line(player, "Young Ralph told me the tale of Rabid Jack, captain of", ln++, true)
            line(player, "This Albatross, and of the day the captains sank him.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Rocking Out!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, IDOL, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "25,000 Thieving, Smithing, Agility", ln++)
        drawReward(player, "and Crafting XP", ln++)
        drawReward(player, "Free entry to Brimhaven Agility Arena", ln++)
        drawReward(player, "The Rock Island evidence files", ln++)
        drawReward(player, "Pirate implings and the ex-ex-parrot", ln++)
        rewardXP(player, Skills.THIEVING, 25000.0)
        rewardXP(player, Skills.SMITHING, 25000.0)
        rewardXP(player, Skills.AGILITY, 25000.0)
        rewardXP(player, Skills.CRAFTING, 25000.0)
        player.musicPlayer.unlock(551) // A Pirate's Life for Me
    }

    /** Quest.start would set stage 10; this quest's first stage is 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.THE_GREAT_BRAIN_ROBBERY) &&
        hasLevelStat(player, Skills.AGILITY, 60) && hasLevelStat(player, Skills.THIEVING, 63) &&
        hasLevelStat(player, Skills.CRAFTING, 66) && hasLevelStat(player, Skills.SMITHING, 69)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) COMPLETE_CONFIG else stage, true)
        setVarbit(player, VB_RALPH, if (stage >= SPOKEN_RALPH) 2 else 0, true)
        val lockpicks = (attr(player, ATTR_IZZY) == 1 || stage in HANDED_FOLDER until COMPLETE) && !inInventory(player, LOCKPICK)
        setVarbit(player, VB_BED, if (lockpicks) 1 else 0, true)
        setVarbit(player, VB_PIPES, if (hasItem(player, PIPE) || stage > ARRESTED) 1 else 0, true)
        setVarbit(player, VB_PERCH, attr(player, ATTR_PERCH), true)
        setVarbit(player, VB_MESS, attr(player, ATTR_MESS), true)
        setVarbit(player, VB_KARAMTHULHU, if (attr(player, ATTR_KARAM) > 0) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
