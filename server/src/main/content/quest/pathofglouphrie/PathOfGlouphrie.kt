package content.quest.pathofglouphrie

import content.data.Quests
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
 * - The vulnerable forms are 6322-6332 and 6297. The configs' examine texts support it, but this is a guess.
 * - The quest index and button (142, 141) follow the Eyes/Biohazard pattern of index = tab button + 1.
 * - The complete varbit value is 200, what the quest list (clientscript 5) reads as complete.
 * - Monolith start tiles are the OSRS helper's step tiles. Whether they make a solvable layout in the 2009 map was
 *   not simulated; they are pushed one tile per push.
 * - The disc sets in the three chests were chosen by me.
 * - Grapple landing tiles 2333,3087 (north bank) and 2333,3075 (south bank).
 * - Sewer inside and out: 1985,4173 and 2323,3100.
 * - Spirit tree destination 2339,3108.
 * - Warped spawn tiles: placed on the gas-jet floor tiles of the rooms.
 * - Boss spawn tiles in the final room.
 * - Cutscene local tiles and the speakers' NPC ids: Bolrie 6304 and 6306, Advisor 6307, Guard 21/72 6314/6315 with
 *   their "panicked" forms 6316/6317.
 * - Animations: push 3065, chime 3674 (playing wind chimes), bowl 832 (an arm held out), grapple 4230, Healthorg's
 *   turn to stone 7085, Hazelmere's seed pod 811 plus gfx 1229.
 * - The sewer's way out is 2321,3098 (2323,3100 is not a tile to stand on).
 */

/**
 * The Path of Glouphrie (3 September 2007). King Bolren's new pet Dumpling is another of Glouphrie's watchers. Golrie's
 * storeroom under the Tree Gnome Village holds his grandfather Bolrie's elven hoard: monoliths to push aside, a strongroom
 * with Bolrie's diary and Yewnock's anti-illusion machine, and the singing bowl that grows a crystal chime. The machine
 * unmasks Dumpling; Aluft Gianne jnr. knows where Longramble the explorer is; Longramble found the Poison Waste outlet;
 * the sick spirit tree Incomitatus (Hazelmere in a mind meld) is cleansed with the chime and parts its roots; three
 * warped terrorbirds guard the hatch door, and Hazelmere pulls the player out of the gas trap.
 *
 * Built by the content README's method, for a quest with no 2004 script: the step order and stage values are the OSRS quest
 * helper's (thepathofglouphrie, which keys on the quest's own varbit, 3954 here); dialogue is the OSRS transcript's
 * (archive/online/osrs/transcripts-quests) with the 2007 original's lines where OSRS rewrote them (Bolrie's diary,
 * the game messages, Golrie's warped-things answer, Hazelmere at his tower: archive/online/rs/transcripts-quests);
 * the 2009 rules (crystal chime from the small crystal seed at the storeroom's singing bowl, the chime used on warped
 * creatures, one quest point, XP rather than lamps, the spirit tree network opened up) are the 2009 wiki snapshot's.
 */
@Initializable
class PathOfGlouphrie : Quest(Quests.THE_PATH_OF_GLOUPHRIE, 142, 141, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        /** The quest's own varbit (varp 1063 bits 0-8): the stage while in progress, 200 once complete (the quest list's clientscript 5). */
        const val VARP = 1063
        const val VARBIT = 3954
        const val VARBIT_COMPLETE = 200
        /** Incomitatus (multi-loc 26723): 0 sick (Talk-to), 3 healed (Talk-to, Teleport). */
        const val VB_TREE = 3959
        /** The hatch door to the terrorbird guards' room (multi-loc 26805). */
        const val VB_HATCH = 3966

        const val STARTED = 2            // Bolren: Dumpling is evil; look for Yewnock's device in the caves
        const val ASK_GOLRIE = 4         // (the helper's) see Golrie
        const val STOREROOM = 6          // Golrie: the storeroom, through the small tunnel in the other chamber
        const val IN_STOREROOM = 8       // crawled into the storeroom: monoliths to push, chests to search
        const val KEY_TO_CHEST = 10      // a key to a chest and Yewnock's notes from the small chest
        const val STRONGROOM_KEY = 12    // the strongroom key from the mahogany chest
        const val STRONGROOM = 14        // inside the strongroom: Bolrie's diary on the lectern
        const val MACHINE = 16           // Yewnock's machine wants its discs
        const val MACHINE_ON = 18        // the machine runs: Dumpling's illusion is gone
        const val KILL_CREATURE = 20     // Bolren: get rid of the nasty creature
        const val CREATURE_DEAD = 22     // tell Bolren
        const val SEE_GIANNE = 24        // Bolren: Aluft Gianne jnr. can find Longramble
        const val COORDINATES = 26       // Gianne jnr.: 2 deg 7 min south, 3 deg 7 min west
        const val FIND_OUTLET = 30       // Longramble: the outlet to the west, a warped tortoise
        const val MIND_MELD = 32         // Incomitatus talked to; Hazelmere joined the meld
        const val SENSED = 34            // the nightmare: the tree's roots find only ichor
        const val USE_CHIME = 36         // Hazelmere: a pure note of elven crystal will cleanse it
        const val TREE_HEALED = 38       // Incomitatus parted its roots
        const val ENTER_SEWER = 40       // the tree: seek the source of the taint
        const val BATTLE = 42            // in the final room with the three warped terrorbirds
        const val ROOM_CLEARED = 44      // all three dead: peek through the hatch door
        const val CUTSCENE = 46          // the guards, the red button, the tar and the gas
        const val RESCUED = 48           // at Hazelmere's: he talks
        const val COMPLETE = 100

        const val CHIME = Items.CRYSTAL_CHIME_11749
        const val SEED = Items.SMALL_CRYSTAL_SEED_9626
        const val SAW = Items.CRYSTAL_SAW_9625
        const val CHEST_KEY = Items.A_KEY_TO_A_CHEST_11747
        const val STRONG_KEY = Items.STRONGROOM_KEY_11748
        const val NOTES = Items.YEWNOCKS_NOTES_11750

        const val ATTR_TOLD_GOLRIE = "/save:pog:told-golrie"      // Golrie heard the device works
        const val ATTR_HAD_CHIME = "/save:pog:had-chime"          // the bowl has grown a chime for this player
        const val ATTR_ROOTS = "/save:pog:roots-tried"            // tried to pass the warped roots
        const val ATTR_TORTOISE = "/save:pog:tortoise-tried"      // tried to fight a warped creature unchimed
        const val ATTR_KILLS = "/save:pog:boss-kills"             // warped terrorbirds killed in the final room

        fun stage(player: Player) = getQuestStage(player, Quests.THE_PATH_OF_GLOUPHRIE)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.THE_PATH_OF_GLOUPHRIE, stage)
        }
        fun complete(player: Player) = isQuestComplete(player, Quests.THE_PATH_OF_GLOUPHRIE)

        /** Whether the cleansed Incomitatus' roots are parted and its teleport works for this player. */
        fun treeHealed(player: Player) = complete(player) || stage(player) >= TREE_HEALED

        fun refresh(player: Player) {
            val st = stage(player)
            setVarbit(player, VARBIT, if (st >= COMPLETE) VARBIT_COMPLETE else st, true)
            setVarbit(player, VB_TREE, if (treeHealed(player)) 3 else 0, true)
            setVarbit(player, VB_HATCH, if (st >= ROOM_CLEARED) 1 else 0, true)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val st = getStage(player)
        if (st == 0) {
            line(player, "I can start this quest by speaking to !!King Bolren?? in the", ln++)
            line(player, "!!Tree Gnome Village??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!The Eyes of Glouphrie??", ln++, isQuestComplete(player, Quests.THE_EYES_OF_GLOUPHRIE))
            line(player, "To have completed !!Tree Gnome Village??", ln++, isQuestComplete(player, Quests.TREE_GNOME_VILLAGE))
            line(player, "To have completed !!Waterfall Quest??", ln++, isQuestComplete(player, Quests.WATERFALL_QUEST))
            line(player, "!!Level 45 Agility??", ln++, hasLevelStat(player, Skills.AGILITY, 45))
            line(player, "!!Level 47 Ranged??", ln++, hasLevelStat(player, Skills.RANGE, 47))
            line(player, "!!Level 56 Slayer??", ln++, hasLevelStat(player, Skills.SLAYER, 56))
            line(player, "!!Level 56 Thieving??", ln++, hasLevelStat(player, Skills.THIEVING, 56))
            line(player, "!!Level 60 Strength??", ln++, hasLevelStat(player, Skills.STRENGTH, 60))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "King Bolren has a new pet, Dumpling. It is another of", ln++, st > STARTED)
        line(player, "Glouphrie's evil watchers, but he will not believe me.", ln++, st > STARTED)
        ln++
        if (st < IN_STOREROOM) {
            line(player, "Yewnock, Oaknock's son, worked in the caves below the", ln++)
            line(player, "village. I should ask !!Golrie?? about an anti-illusion device.", ln++)
            if (st >= STOREROOM) line(player, "Golrie says it may be in his !!storeroom??, through the small tunnel.", ln++)
        } else line(player, "Golrie let me search his grandfather's storeroom.", ln++, true)
        if (st in IN_STOREROOM until STRONGROOM) {
            line(player, "I need to push the !!monoliths?? aside and search the !!chests?? for", ln++)
            line(player, "the key to the !!strongroom??.", ln++)
        }
        if (st in STRONGROOM until MACHINE_ON) {
            line(player, "Yewnock's machine is in Bolrie's strongroom. I need to give", ln++)
            line(player, "it the right !!crystal discs?? to switch it on.", ln++)
        }
        if (st >= MACHINE_ON) line(player, "I switched on Yewnock's machine and Dumpling was unmasked.", ln++, true)
        if (st in MACHINE_ON until CREATURE_DEAD) line(player, "I need to kill the !!evil creature?? by King Bolren.", ln++)
        if (st == CREATURE_DEAD) line(player, "I should tell !!King Bolren?? the creature is dead.", ln++)
        if (st >= SEE_GIANNE) { ln++; line(player, "Bolren wants to find Glouphrie, in the hidden city of Arposandra.", ln++, st > SEE_GIANNE) }
        if (st == SEE_GIANNE) line(player, "!!Aluft Gianne jnr.?? at the Grand Tree may know where !!Longramble?? is.", ln++)
        if (st == COORDINATES) {
            line(player, "Longramble is at !!two degrees, seven minutes south, three??", ln++)
            line(player, "!!degrees, seven minutes west??.", ln++)
        }
        if (st >= FIND_OUTLET) line(player, "I found Longramble west of Castle Wars, across the river.", ln++, true)
        if (st in FIND_OUTLET until MIND_MELD) line(player, "He says a waste !!outlet?? to the west may come from Arposandra.", ln++)
        if (st in MIND_MELD until TREE_HEALED) {
            line(player, "The spirit tree !!Incomitatus?? is sick. Hazelmere says a pure", ln++)
            line(player, "note of elven crystal, a !!crystal chime??, would cleanse it.", ln++)
        }
        if (st >= TREE_HEALED) line(player, "I cleansed Incomitatus and it moved its roots for me.", ln++, true)
        if (st in TREE_HEALED until BATTLE) line(player, "I should find the source of the taint in the !!sewers??.", ln++)
        if (st == BATTLE) line(player, "Three !!warped terrorbirds?? guard the final room.", ln++)
        if (st == ROOM_CLEARED) line(player, "I should peek through the !!hatch door??.", ln++)
        if (st in CUTSCENE until COMPLETE) line(player, "Hazelmere saved me from the trap. I should talk to !!Hazelmere??.", ln++)
        if (st >= COMPLETE) {
            ln++
            line(player, "Hazelmere saved me from the terrorbirds' trap and told me", ln++, true)
            line(player, "of his vision of the future.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Path of Glouphrie!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, CHIME, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "30,000 Strength XP", ln++)
        drawReward(player, "20,000 Slayer XP", ln++)
        drawReward(player, "6,000 Magic XP", ln++)
        drawReward(player, "5,000 Thieving XP", ln++)
        drawReward(player, "Access to the Poison Waste dungeon", ln++)
        drawReward(player, "Use of the spirit tree Incomitatus", ln++)
        rewardXP(player, Skills.STRENGTH, 30000.0)
        rewardXP(player, Skills.SLAYER, 20000.0)
        rewardXP(player, Skills.MAGIC, 6000.0)
        rewardXP(player, Skills.THIEVING, 5000.0)
        removeAttribute(player, ATTR_KILLS)
        refresh(player)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 2. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
        refresh(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.THE_EYES_OF_GLOUPHRIE) && isQuestComplete(player, Quests.TREE_GNOME_VILLAGE) &&
            isQuestComplete(player, Quests.WATERFALL_QUEST) && hasLevelStat(player, Skills.AGILITY, 45) &&
            hasLevelStat(player, Skills.RANGE, 47) && hasLevelStat(player, Skills.SLAYER, 56) &&
            hasLevelStat(player, Skills.THIEVING, 56) && hasLevelStat(player, Skills.STRENGTH, 60)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        refresh(player)
    }

    override fun updateVarps(player: Player) = refresh(player)

    override fun newInstance(`object`: Any?): Quest = this
}
