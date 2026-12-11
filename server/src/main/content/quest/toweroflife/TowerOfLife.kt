package content.quest.toweroflife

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
 * - **Interface components.** 510, 511 and 509 have no client scripts, so the server picks each component by
 *   position, size and model in `server/dumps/530/interface/ *.if3`. Each mapping below is a guess:
 *   - 510: valve buttons 82-89 (by their Turn left/right ops). Lever layers 24/94 and 25/95. Leak layers 75-78 with
 *     models 151-154. Plug layers 92/90/93/91. "Full pipe" layers 6/17/66/18. Balls 114-117, moved 8 px per level.
 *   - 511: pieces 4-8 and their slots in layer 3 (comps 23-27), paired in order. Targets are slot centres. Step 10
 *     px. Piece 4 (the largest) is the one that rotates and starts turned twice.
 *   - 509: side layers 5→6→7→4 for sides 1-4. Bar components per side: 42/41/40, 46/44/45, 48/49/50, 36/37/38. A bar
 *     is hidden until fixed.
 * - **Homunculus overlay 508** is if1 and undecoded. The code sets varbit 3358 (0 magic … 7 … 14 logic) and opens
 *   the overlay, assuming the overlay draws its arrow from that varbit.
 * - **Pressure hole positions** (1, 1, 4, 5 from a start of 3) and lever routes are derived from the two
 *   walkthroughs. Both walkthroughs' sequences solve them.
 * - **Crates 21908 and 21916** give nothing; their contents are not in any source.
 * - **Animation and spotanim ids** use RuneLite gameval names (TOL_*). They are assumed equal to 530's because the
 *   Frogeel's death anim, 5841, matches npc_configs.
 * - **Cutscene placement** is a guess: the alchemists around the cage in region 10546, plane 3.
 * - **Dungeon arrival tiles** are guesses: 3038,4376 down and 2648,3214 up.
 */

/**
 * Tower of Life (2007): the alchemists Effigy, 'Transmute' and 'Currency' have built a tower south of Ardougne whose
 * builders are on strike. Dressed as a builder and passed by Bonafido, you fix its pressure machine, pipe machine and
 * cage; the alchemists create a Homunculus in the cage, it turns on them, and you settle its mind between magic and
 * logic. It scares the alchemists off and stays in the dungeon below, where it makes creatures (Creature Creation).
 *
 * Built by the content README's method without a 2004 script (the quest is from 2007). Dialogue is the OSRS wiki's transcript,
 * word for word (`archive/online/osrs/transcripts-quests/Transcript_Tower of Life.wikitext`); the step order and the
 * stage values are the OSRS quest helper's, which are this cache's varbit 3337 (varp 977) values; ids, varbits and
 * tiles are this cache's (`server/dumps/530/config`, `dump.json`); requirements and rewards are the 2009 wiki's.
 */
@Initializable
class TowerOfLife : Quest(Quests.TOWER_OF_LIFE, 134, 133, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 977
        /** The quest's own progress varbit: Effigy, the alchemists and the caged Homunculus are drawn from it. */
        const val VARBIT = 3337
        const val VARBIT_COMPLETE = 18

        const val STARTED = 2            // Effigy: talk to Bonafido
        const val SPOKEN_BONAFIDO = 4    // dress as a builder
        const val BUILDER = 6            // Bonafido's quiz passed: go into the tower
        const val ENTERED = 8            // inside: fix the three machines
        const val FIXED = 10             // Effigy told: the alchemists went to the top
        const val CREATED = 11           // the Homunculus is made and the alchemists fled
        const val SENT = 12              // Effigy asked you to talk to it
        const val TALKING = 14           // it has spoken to you; its mind is still muddled
        const val MIND_FIXED = 16        // its mind is settled: go and scare the alchemists
        const val SCARED = 17            // the alchemists are gone: meet it in the dungeon
        const val COMPLETE = 100

        // The cache's own varbits for the machines (varp 977 and 978), so their objects draw from the same state
        const val VB_PRES_PROG = 3338     // 0 unbuilt, 1 built, 2 working
        const val VB_PIPE_PROG = 3339     // 0 unbuilt, 1 built, 2 working (draws loc 21943)
        const val VB_CAGE_PROG = 3340     // 0 unbuilt, 1 built, 2 working
        const val VB_PIPE_PIECE1 = 3341   // 3341 to 3345: a pipe piece locked into place
        const val VB_PRES_SOLVED1 = 3347  // 3347 to 3350: a pressure pipe's leak blocked
        val VB_PRES_LEVEL = intArrayOf(3351, 3352, 3353, 3355)
        const val VB_CAGE_STATE = 3354    // 1 draws loc 21941 as the finished cage
        const val VB_LEVER1 = 3356
        const val VB_LEVER2 = 3357
        const val VB_HOMON_ALIGN = 3358   // the Homunculus's mind, 0 all magic to 14 all logic, 7 muddled
        const val VB_HOMONC_PRES = 3359   // 1 draws the Homunculus beside Effigy (NPC 5600)
        const val VB_TRAPDOOR = 3372      // 1 draws the trapdoor open (loc 21944)
        const val VB_NOFINGERS_ASKED = 3376

        val HARD_HAT = Items.HARD_HAT_10862
        val SHIRT = Items.BUILDERS_SHIRT_10863
        val TROUSERS = Items.BUILDERS_TROUSERS_10864
        val BOOTS = Items.BUILDERS_BOOTS_10865
        val COSTUME = intArrayOf(HARD_HAT, SHIRT, TROUSERS, BOOTS)

        /** The tower's floors, ground to top, and its dungeon. */
        val TOWER_SW: Location = Location.create(2640, 3208, 0)
        val TOWER_NE: Location = Location.create(2657, 3225, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.TOWER_OF_LIFE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.TOWER_OF_LIFE, stage) }
        fun dressed(player: Player) = allInEquipment(player, *COSTUME)
        fun towerFixed(player: Player) = getVarbit(player, VB_PRES_PROG) == 2 && getVarbit(player, VB_PIPE_PROG) == 2 && getVarbit(player, VB_CAGE_PROG) == 2

        /** What varbit 3337 shows: Effigy and the alchemists stand outside at 12, so the two steps after it show as 12. */
        fun shown(stage: Int) = when {
            stage >= COMPLETE -> VARBIT_COMPLETE
            stage == TALKING || stage == MIND_FIXED -> SENT
            else -> stage
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Effigy?? outside the", ln++)
            line(player, "!!tower?? south of !!Ardougne??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 10 Construction", ln++, hasLevelStat(player, Skills.CONSTRUCTION, 10))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Effigy wants me to get the builders working on the tower.", ln++, true)
        ln++
        if (stage == STARTED) line(player, "I should speak to !!Bonafido??, the head builder.", ln++)
        if (stage == SPOKEN_BONAFIDO) {
            line(player, "Bonafido will let me try out as a builder if I come to him", ln++)
            line(player, "wearing a builder's outfit:", ln++)
            line(player, "!!Hard hat??", ln++, hasAnItem(player, HARD_HAT).exists())
            line(player, "!!Builder's shirt??", ln++, hasAnItem(player, SHIRT).exists())
            line(player, "!!Builder's trousers??", ln++, hasAnItem(player, TROUSERS).exists())
            line(player, "!!Builder's boots??", ln++, hasAnItem(player, BOOTS).exists())
        }
        if (stage > SPOKEN_BONAFIDO) {
            line(player, "I dressed as a builder and Bonafido accepted me as one.", ln++, true)
            ln++
        }
        if (stage == BUILDER) line(player, "I can go into the !!tower?? now, wearing my builder's outfit.", ln++)
        if (stage == ENTERED) {
            line(player, "The tower has three unfinished machines to fix. The", ln++)
            line(player, "materials are in the crates on the ground floor.", ln++)
            line(player, "!!Pressure machine??", ln++, getVarbit(player, VB_PRES_PROG) == 2)
            line(player, "!!Pipe machine??", ln++, getVarbit(player, VB_PIPE_PROG) == 2)
            line(player, "!!Cage??", ln++, getVarbit(player, VB_CAGE_PROG) == 2)
            if (towerFixed(player)) line(player, "The tower is working. I should tell !!Effigy??.", ln++)
        }
        if (stage > ENTERED) {
            line(player, "I fixed the tower's machines.", ln++, true)
            ln++
        }
        if (stage == FIXED) line(player, "The alchemists ran to the !!top of the tower??. I should follow.", ln++)
        if (stage > FIXED) {
            line(player, "The alchemists created a Homunculus in the cage, and it", ln++, true)
            line(player, "turned on them.", ln++, true)
            ln++
        }
        if (stage == CREATED) line(player, "I should confront !!Effigy?? outside the tower.", ln++)
        if (stage == SENT || stage == TALKING) {
            line(player, "Effigy wants me to talk to the !!Homunculus?? at the top of", ln++)
            line(player, "the tower.", ln++)
        }
        if (stage > TALKING) {
            line(player, "I helped the Homunculus make sense of its mind.", ln++, true)
            ln++
        }
        if (stage == MIND_FIXED) line(player, "It wants me to speak to the alchemists, so it can surprise them.", ln++)
        if (stage > MIND_FIXED) {
            line(player, "The Homunculus scared the alchemists away.", ln++, true)
            ln++
        }
        if (stage == SCARED) line(player, "I should meet the !!Homunculus?? in the dungeon under the tower.", ln++)
        if (stage >= COMPLETE) {
            line(player, "The Homunculus lives in the dungeon under the tower, where", ln++, true)
            line(player, "it can create creatures for me to fight.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Tower of Life Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, HARD_HAT, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "1,000 Construction XP", ln++)
        drawReward(player, "500 Crafting XP", ln++)
        drawReward(player, "500 Thieving XP", ln++)
        drawReward(player, "Access to Creature Creation", ln++)
        drawReward(player, "Builder's costume", ln++)
        rewardXP(player, Skills.CONSTRUCTION, 1000.0)
        rewardXP(player, Skills.CRAFTING, 500.0)
        rewardXP(player, Skills.THIEVING, 500.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values, so it starts at 2. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = hasLevelStat(player, Skills.CONSTRUCTION, 10)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        setVarbit(player, VARBIT, shown(stage(player)), true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
