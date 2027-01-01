package content.quest.whileguthixsleeps

import content.data.Quests
import content.quest.templeofikov.TempleOfIkov
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Map areas:** Movario's base, the chasm and the catacombs use their RuneScape 2008 coordinates. They were
 *   matched by placed objects in dump.json; OSRS helper tiles do not apply. Teleport tiles between rooms in the base
 *   were inferred from those placements.
 * - **The chasm and the temple:** every object is the map's own, but for the mysterious stone, which `WgsWorld` sets on
 *   the map's plinth. The temple's places are the OSRS helper's, whose temple is this one 24 regions east and 21 south.
 *   The upper skull's recessed block is not on the map: its orb and its key go into the skull's mouth itself.
 * - **The statues:** the map has no statues, so a freed spirit leaves its dolmens instead of potion ingredients.
 * - **The stone cube's lights:** which of its bits (varbit 5573) stands for which block is assumed.
 * - **NPC roles:** Thaerisk 8418 (Taverley) and 8419 (castle); Idria 8336 and 8337; Silif 8430 (jail), 8431
 *   (armoured), 8433 (castle); the cell spy 8339/8340; the Draynor spy 8435; Surok's fight form 7136 (from What Lies
 *   Below); the Balance Elemental's three forms 8281/8282/8283 in an assumed order; a guardian fighter 8344. Movario
 *   and Darve 8449/8450 vs 8452/8453 at the stone.
 * - **Desk mapping:** the Dark Squall desks are told apart by x/y position, guessed.
 * - **Spawn tiles:** the cache's varbit 5564 shows Movario, Darve and the goblins (8471-8473) with the rope at the
 *   chasm's north edge (3225,9527). Movario's tile is the RuneScape wiki's; Darve's and the two goblins' are read off
 *   the OSRS wiki's picture of them. The druid spirits stand on the temple's paths near the stone table.
 * - **Quest config:** varbit 5491 (varp 1330), 1000 once complete: the quest list (clientscript 5) reads over 900 as done.
 */

/**
 * While Guthix Sleeps (2008): Radimus Erkle sends the player to the Crux Eqal in Taverley. Movario's notes from his
 * base under the Khazard battlefield, Lucien's spy caught with a teleorb and a super truth serum, eight heroes recruited
 * at the White Knights' Castle, Silif freed from the Dark Squall's catacombs under the Black Knights' Fortress, Surok
 * Magis unmasked, Lucien's army at the Chaos Temple, the chasm under the Tears of Guthix cave, the Ancient Guthix
 * Temple's statues and dolmens, the Balance Elemental, the Stone of Jas, Lucien's tormented demons.
 *
 * No 2004 script exists. Stages follow the OSRS quest helper's varbit values (in the comments) compressed under 100;
 * dialogue is word for word from the transcripts ([WgsTranscript]): the OSRS one where it is complete, the 2008
 * RuneScape one for the start, the chasm's keys, the temple's dolmens, the Stone of Jas and the 2009 rewards.
 */
@Initializable
class WhileGuthixSleeps : Quest(Quests.WHILE_GUTHIX_SLEEPS, 161, 160, 5, 1330, 5491, 0, 1, 1000) {

    companion object {
        const val STARTED = 1           // osrs 0-1: Radimus sent me to Ivy Sophista with a passphrase
        const val MEET_THAERISK = 2     // osrs 2: Ivy: Thaerisk upstairs
        const val ASSASSINS = 3         // osrs 3: the assassins attack
        const val FIND_MOVARIO = 4      // osrs 4: Thaerisk: find Movario near the Khazard battlefield
        const val GET_BROAV = 5         // osrs 5: the launderer's dirty laundry; a broav from the Feldip hunting expert
        const val TRACK_MOVARIO = 6     // osrs 6-7: the broav follows Movario's scent
        const val FOUND_TABLE = 7       // osrs 8-9: the broav found the broken table
        const val IN_BASE = 8           // osrs 10-11: inside; the old battered door
        const val LIBRARY = 9           // osrs 12-13: through the rune door; the bookcase levers
        const val STUDY = 10            // osrs 14-17: up the spiral stairs: desk, waste-paper basket, ruby key
        const val BEDROOM = 11          // osrs 18-20: the bed chest
        const val GOT_NOTES = 12        // osrs 21: both volumes: out by the painting and the weighted door
        const val NOTES_TO_THAERISK = 13 // osrs 22: Thaerisk sends me to McGrubor's Wood
        const val MERCENARIES = 14      // osrs 23-24: mercenaries at McGrubor's Wood
        const val MEET_IDRIA = 15       // osrs 25: Idria: the White Knights' Castle
        const val AKRISAE = 16          // osrs 26-29: the group at the castle; the teleorb
        const val PLANT_TELEORB = 17    // osrs 30: plant the teleorb on the shady stranger at Draynor
        const val SERUM_BROKE = 18      // osrs 31-34: the spy is caught; the druid's serum broke
        const val ENRICHED_SEED = 19    // osrs 35-37: Betty's rose-tinted lens enriches a snapdragon seed
        const val PLANT_SEED = 20       // osrs 38: plant it on the castle roof
        const val RECRUIT_ONE = 21      // osrs 39-40: Turael, Mazchna, Duradel, Cyrisus
        const val HARVEST = 22          // osrs 41: pick the enriched snapdragon
        const val MAKE_SERUM = 23       // osrs 42-43: Thaerisk's druid makes the super truth serum
        const val SKETCH = 24           // osrs 44, 410, 420: the spy talks; sketch the suspect
        const val SKETCH_TO_IDRIA = 25  // osrs 430
        const val RECRUIT_TWO = 26      // osrs 440: Ghommal, Harrallak, Sloane
        const val BRIEFING = 27         // osrs 450-465: Hazelmere; the plan: the Black Knights' Fortress
        const val CHARGE_TILE = 28      // osrs 470: charge an orb on the carved tile under the fortress
        const val CATACOMBS = 29        // osrs 480-597: Silif; the Dark Squall
        const val SUROK_CAUGHT = 30     // osrs 600-610: back to Akrisae
        const val SQUALL_DISGUISE = 31  // osrs 620-660: in the Dark Squall's robes; Lucien's camp; the Chaos Temple
        const val AFTER_TEMPLE = 32     // osrs 670-680: Idria after the heroes fell
        const val FIND_ENTRANCE = 33    // osrs 690-700: Movario and Darve at the Tears of Guthix
        const val INTO_CHASM = 34       // osrs 710: a light creature into the chasm
        const val CHASM_PUZZLE = 35     // osrs 720-740: the orbs, keys and doors of the skulls
        const val TEMPLE = 36           // osrs 760-770: the Ancient Guthix Temple: druid spirits and dolmens
        const val BALANCE = 37          // osrs 780-800: the mysterious stone and the Balance Elemental
        const val STONE_OF_JAS = 38     // osrs 840-870: the vision; Movario and Darve; Lucien
        const val DEMONS = 39           // osrs 880: the tormented demons
        const val RETURN_IDRIA = 40     // osrs 890: Idria at the castle
        const val COMPLETE = 100

        /** Account-bound quest state; every value survives a log-out. */
        const val ATTR = "/save:wgs:"
        const val XP_CLAIMS = "/save:wgs:xp-claims"         // 100,000 xp claims taken from Idria (0..4)
        const val REWARD_PIECE = "/save:wgs:reward-piece"   // the ruined dragon armour piece Idria handed over

        fun stage(player: Player) = getQuestStage(player, Quests.WHILE_GUTHIX_SLEEPS)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.WHILE_GUTHIX_SLEEPS, stage)
        }

        fun flag(player: Player, name: String) = getAttribute(player, ATTR + name, 0)
        fun setFlag(player: Player, name: String, value: Int = 1) = setAttribute(player, ATTR + name, value)

        /** Temple of Ikov: 1 sided with the Guardians of Armadyl, 2 with Lucien. */
        fun sidedWithLucien(player: Player) = getAttribute(player, TempleOfIkov.attributeChosenEnding, 0) == 2
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val s = getStage(player)
        fun done(text: String) { line(player, text, ln++, true) }
        fun todo(text: String) { line(player, text, ln++) }
        if (s == 0) {
            todo("I can start this quest by speaking to !!Radimus Erkle?? in the")
            todo("!!Legends' Guild??, north of !!East Ardougne??.")
            ln++
            todo("To complete this quest I need:")
            line(player, "!!Level 65 Defence??", ln++, hasLevelStat(player, Skills.DEFENCE, 65))
            line(player, "!!Level 75 Magic??", ln++, hasLevelStat(player, Skills.MAGIC, 75))
            line(player, "!!Level 65 Herblore??", ln++, hasLevelStat(player, Skills.HERBLORE, 65))
            line(player, "!!Level 60 Thieving??", ln++, hasLevelStat(player, Skills.THIEVING, 60))
            line(player, "!!Level 55 Hunter??", ln++, hasLevelStat(player, Skills.HUNTER, 55))
            line(player, "!!Level 65 Farming??", ln++, hasLevelStat(player, Skills.FARMING, 65))
            line(player, "!!Level 23 Summoning??", ln++, hasLevelStat(player, Skills.SUMMONING, 23))
            for (q in PREREQS) line(player, "!!${q.questName}??", ln++, isQuestComplete(player, q))
            line(player, "!!180 Quest Points??", ln++, player.questRepository.points >= 180)
            line(player, "!!Be able to enter the Warriors' Guild??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        val steps = listOf(
            STARTED to "Radimus Erkle sent me to !!Ivy Sophista?? in !!Taverley?? with a passphrase.",
            MEET_THAERISK to "Ivy told me to meet !!Thaerisk?? upstairs.",
            ASSASSINS to "Assassins attacked us! I must defeat them.",
            FIND_MOVARIO to "Thaerisk asked me to find !!Movario??, who was seen near the !!Khazard battlefield??.",
            GET_BROAV to "I need a !!broav?? from the !!hunting expert?? in the !!Feldip Hills?? and Movario's !!dirty laundry??.",
            TRACK_MOVARIO to "My broav can follow Movario's scent from the !!Khazard battlefield??.",
            FOUND_TABLE to "The broav found a !!broken table?? on the Khazard side of the battlefield.",
            IN_BASE to "I am in Movario's base. An !!old battered door?? bars the way.",
            LIBRARY to "Past the door, the !!bookcases?? hide levers that switch off the electrified floor.",
            STUDY to "Upstairs is Movario's !!study??.",
            BEDROOM to "Movario's !!bed?? hides a chest.",
            GOT_NOTES to "I have both volumes of !!Movario's notes??. I must leave by the weighted door.",
            NOTES_TO_THAERISK to "I should show the notes to !!Thaerisk?? in Taverley.",
            MERCENARIES to "Mercenaries are attacking Idria at !!McGrubor's Wood??!",
            MEET_IDRIA to "I should talk to !!Idria?? at McGrubor's Wood.",
            AKRISAE to "The group meets in the !!White Knights' Castle??. I should talk to !!Akrisae??.",
            PLANT_TELEORB to "I must plant the !!teleorb?? on the !!shady stranger?? near !!Draynor Village??.",
            SERUM_BROKE to "The spy is caught, but the druid's truth serum is broken.",
            ENRICHED_SEED to "!!Betty?? in !!Port Sarim?? can help me enrich a !!snapdragon seed??.",
            PLANT_SEED to "I should plant the !!enriched snapdragon seed?? on the castle's top floor.",
            RECRUIT_ONE to "!!Idria?? asked me to recruit !!Turael??, !!Mazchna??, !!Duradel?? and !!Cyrisus??.",
            HARVEST to "The !!enriched snapdragon?? should be ready to pick.",
            MAKE_SERUM to "I need to make the !!super truth serum?? and use it on the spy.",
            SKETCH to "The spy will describe his contact: I need !!charcoal?? and !!papyrus?? for a sketch.",
            SKETCH_TO_IDRIA to "I should give the !!suspect sketch?? to !!Idria??.",
            RECRUIT_TWO to "I need to recruit !!Ghommal??, !!Harrallak Menarous?? and !!Sloane??.",
            BRIEFING to "All of the heroes are here. I should talk to !!Akrisae??.",
            CHARGE_TILE to "Under the !!Black Knights' Fortress?? a carved tile needs a !!charge orb?? spell.",
            CATACOMBS to "I must find !!Silif?? in the catacombs and unmask the !!Dark Squall??.",
            SUROK_CAUGHT to "The Dark Squall was Surok Magis! I should report to !!Akrisae??.",
            SQUALL_DISGUISE to "Disguised as the Dark Squall, I am going to meet Lucien.",
            AFTER_TEMPLE to "Lucien slew the heroes. I should talk to !!Idria??.",
            FIND_ENTRANCE to "I need to find !!Movario?? and !!Darve?? near the !!Tears of Guthix??.",
            INTO_CHASM to "A !!light creature?? can carry me into the !!chasm??.",
            CHASM_PUZZLE to "The !!skulls?? at the bottom of the chasm hide the way on.",
            TEMPLE to "I am in the !!Ancient Guthix Temple??. The !!stone table?? needs eight !!dolmens??.",
            BALANCE to "The !!mysterious stone?? is guarded by a !!Balance Elemental??.",
            STONE_OF_JAS to "I found the !!Stone of Jas??.",
            DEMONS to "Lucien left !!tormented demons?? to kill me!",
            RETURN_IDRIA to "I should talk to !!Idria?? at the !!White Knights' Castle??.",
        )
        for ((at, text) in steps) {
            if (s > at) done(text.replace("!!", "").replace("??", ""))
            else if (s == at) { todo(text); break }
        }
        if (s >= COMPLETE) {
            ln++
            todo("!!QUEST COMPLETE!??")
            val left = 4 - getAttribute(player, XP_CLAIMS, 0)
            if (left > 0) todo("!!Idria?? still owes me !!$left?? x !!100,000?? experience.")
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed While Guthix Sleeps!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, W.LUMP, 230)
        drawReward(player, "5 Quest Points", ln++)
        drawReward(player, "A piece of ruined dragon armour", ln++)
        drawReward(player, "5,000 coins", ln++)
        drawReward(player, "Talk to Idria for 4 x 100,000 XP", ln++)
        drawReward(player, "in skills of level 65 or more", ln++)
        drawReward(player, "Movario's base can be looted", ln++)
        drawReward(player, "Tormented demons can be fought", ln++)
    }

    override fun updateVarps(player: Player) {
        super.updateVarps(player)
        WgsCastle.show(player)
        WgsChasm.show(player)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player): Boolean =
        hasLevelStat(player, Skills.DEFENCE, 65) && hasLevelStat(player, Skills.MAGIC, 75) &&
            hasLevelStat(player, Skills.HERBLORE, 65) && hasLevelStat(player, Skills.THIEVING, 60) &&
            hasLevelStat(player, Skills.HUNTER, 55) && hasLevelStat(player, Skills.FARMING, 65) &&
            hasLevelStat(player, Skills.SUMMONING, 23) && PREREQS.all { isQuestComplete(player, it) } &&
            player.questRepository.points >= 180

    override fun newInstance(`object`: Any?): Quest = this
}

/** The quests While Guthix Sleeps needed in 2009. */
val PREREQS = listOf(
    Quests.DEFENDER_OF_VARROCK, Quests.DREAM_MENTOR, Quests.THE_HAND_IN_THE_SAND, Quests.KINGS_RANSOM,
    Quests.LEGENDS_QUEST, Quests.MOURNINGS_END_PART_II, Quests.THE_PATH_OF_GLOUPHRIE, Quests.RECIPE_FOR_DISASTER,
    Quests.SUMMERS_END, Quests.SWAN_SONG, Quests.TEARS_OF_GUTHIX, Quests.ZOGRE_FLESH_EATERS,
)
