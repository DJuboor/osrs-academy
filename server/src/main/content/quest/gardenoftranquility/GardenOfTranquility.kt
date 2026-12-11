package content.quest.gardenoftranquility

import content.data.Quests
import content.skill.farming.FarmingPatch
import content.skill.farming.Patch
import content.skill.farming.Plantable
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
 * - Trolley NPC 2585 (varbit 965 wrapper: 0 empty 2584, 1 Saradomin 2582, 2 king 2583, per the RuneLite helper).
 * - Lumbridge king 36755 (varbit 964) at 3231,3217 and queen 36749 at 3231,3220, by tile and varbit. Falador square
 *   statue 9250 (varbit 963).
 * - Edgeville well 26945 at 3083,3500; the OSRS tile is 3085,3503.
 * - Animations are OSRS gameval ids (2565-2580), assumed the same as 530's. The cutscenes use 390 (attack), 836
 *   (death) and 827 (bury).
 * - Crossing borders: the trolley's x >= 3245 east of the Lum, and y >= 3397 at Falador's north gate. The arrival
 *   point at Varrock is 3216,3500 (the helper's path).
 * - Cutscene local tiles are not checked against walls.
 * - 4 seeds per gardener and 3+3 orchid seeds (the helper's counts). Five-minute recapture: the quest page says
 *   five, the transcript says two.
 */

/**
 * Garden of Tranquillity (2005). Queen Ellamaria wants a garden to surprise King Roald. The Wise Old Man activates the
 * Ring of Charos after a diplomacy test; with it the player charms seeds out of six people (Elstan, Lyra, Kragen,
 * Dantaera, Brother Althric, Bernald with Alain's help), grows them in the palace garden, pushes two statues to it on
 * a trolley, and fetches the King.
 *
 * No 2004 script exists (the quest is from 2005). Dialogue is the OSRS transcript's, word for word; steps are the OSRS
 * quest helper's; ids, varbits and tiles are this cache's (varp 553 and 554, varbits 961-988, whose names match
 * RuneLite's gameval). The stage is varbit 961: 60 in the cache's quest list means complete, 100 here.
 */
@Initializable
class GardenOfTranquility : Quest(Quests.GARDEN_OF_TRANQUILITY, 66, 65, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 553
        const val VARBIT = 961
        const val VARBIT_COMPLETE = 60

        const val SEE_WOM = 10          // Ellamaria gave the list: see the Wise Old Man
        const val FETCH_RING = 20       // he wants to see the Ring of Charos
        const val TEST_FAILED = 30      // the diplomacy test was taken and failed
        const val GATHERING = 40        // the ring is active: seeds, statues, planting
        const val FETCH_KING = 50       // the garden is grown: bring King Roald
        const val COMPLETE = 100

        // Varbits (RuneLite gameval names in brackets).
        const val VB_CUTSCENE = 962     // GARDEN_CUTSCENE_BILLYBOB: the Falador guard scene has played
        const val VB_SARA = 963         // 0 in Falador, 1 on the trolley, 2 on the garden plinth
        const val VB_KING = 964         // 0 in Lumbridge, 1 on the trolley, 2 on the garden plinth
        const val VB_TROLLEY = 965      // 0 empty, 1 Saradomin, 2 the king
        const val VB_WELL = 966         // the ring is down the Edgeville well
        const val VB_ELSTAN = 967       // 1 asked, 2 marigolds planted, 3 picked, 4 given
        const val VB_LYRA = 968         // 1 asked, 2 onions grown, 3 seeds given
        const val VB_PHAS_NW = 969      // onions planted for Lyra in her north-west allotment
        const val VB_PHAS_SE = 970
        const val VB_KRAGEN = 971       // 1 asked, 2 cabbages grown, 3 seeds given
        const val VB_ARD_N = 974        // cabbages planted for Kragen in his northern allotment
        const val VB_ARD_S = 975
        const val VB_DANTAERA = 976     // 1 told, 2 shoot cut
        const val VB_ALTHRIC = 977      // 1 charmed (he sensed the ring), 2 the ring is gone: seeds allowed
        const val VB_BERNALD = 988      // 1 deal, 2 plant cure failed, 3 Alain told, 4 cured, 5 seeds given

        /** The garden's own beds and pots, by the varbit that draws each. */
        enum class Bed(val varbit: Int, val wrapper: Int, val seed: Int, val count: Int, val label: String, val plural: Boolean, val ripe: Int) {
            DELPHINIUM(982, 9165, Items.DELPHINIUM_SEED_6457, 4, "delphinium", true, 7),
            RED_ROSE(979, 9175, Items.RED_ROSE_SEED_6454, 4, "red rosebush", false, 7),
            WHITE_ROSE(980, 9174, Items.WHITE_ROSE_SEED_6453, 4, "white rosebush", false, 7),
            PINK_ROSE(981, 9176, Items.PINK_ROSE_SEED_6455, 4, "pink rosebush", false, 7),
            SNOWDROP(983, 9223, Items.SNOWDROP_SEED_6460, 4, "snowdrop", true, 7),
            VINE(987, 9232, Items.VINE_SEED_6456, 4, "Burthorpe vine", true, 7),
            WHITE_TREE(985, 9209, Items.WHITE_TREE_SAPLING_6464, 1, "White Tree", false, 8),
            PINK_ORCHID(984, 9197, Items.ORCHID_SEED_6458, 3, "pink orchid", true, 7),
            YELLOW_ORCHID(986, 9198, Items.ORCHID_SEED_6459, 3, "yellow orchid", true, 7);

            val isPot get() = this == PINK_ORCHID || this == YELLOW_ORCHID
            /** The patch name Ellamaria uses when it is not finished. */
            val growing get() = when (this) {
                DELPHINIUM -> "delphiniums haven't"
                SNOWDROP -> "snowdrops haven't"
                VINE -> "Burthorpe vines haven't"
                PINK_ORCHID -> "pink orchids haven't"
                YELLOW_ORCHID -> "yellow orchids haven't"
                WHITE_TREE -> "White Tree hasn't"
                else -> "$label hasn't"
            }

            companion object {
                fun forWrapper(id: Int) = values().firstOrNull { it.wrapper == id }
                fun forSeed(id: Int) = values().firstOrNull { it.seed == id }
            }
        }

        /** Bed state: 0-3 weeds, 3 raked, 4 planted, 5 and 6 growing, 7 grown (the White Tree: 8 grown, 9-12 with fruit). */
        const val RAKED = 3
        const val PLANTED = 4
        /** The garden's soil is magic: each stage takes this long, so a bed is grown in 10-15 minutes. */
        const val STAGE_MILLIS = 4 * 60_000L

        fun stage(player: Player) = getQuestStage(player, Quests.GARDEN_OF_TRANQUILITY)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.GARDEN_OF_TRANQUILITY, stage) }
        fun vb(player: Player, varbit: Int) = getVarbit(player, varbit)
        fun setVb(player: Player, varbit: Int, value: Int) = setVarbit(player, varbit, value, true)

        fun charmed(player: Player) = inEquipment(player, Items.RING_OF_CHAROSA_6465)
        fun hasRing(player: Player) = anyInEquipment(player, Items.RING_OF_CHAROS_4202, Items.RING_OF_CHAROSA_6465) ||
            anyInInventory(player, Items.RING_OF_CHAROS_4202, Items.RING_OF_CHAROSA_6465)
        fun ringStored(player: Player) = inBank(player, Items.RING_OF_CHAROS_4202) || inBank(player, Items.RING_OF_CHAROSA_6465)
        fun hasAny(player: Player, id: Int) = inInventory(player, id) || inBank(player, id) || inEquipment(player, id)

        // Bed growth: the time each bed was planted, saved; checked on login, on a timer while growing, and on talk.
        private fun plantedAttr(bed: Bed) = "/save:garden:planted:${bed.varbit}"

        fun plant(player: Player, bed: Bed) {
            setAttribute(player, plantedAttr(bed), platform.clock.GameClock.millis()) // academy: game clock
            setVb(player, bed.varbit, PLANTED)
            GardenListeners.startGrowth(player)
        }

        /** Moves every planted bed on to the stage its time has reached. Returns true while one is still growing. */
        fun grow(player: Player): Boolean {
            var growing = false
            for (bed in Bed.values()) {
                val v = vb(player, bed.varbit)
                if (v < PLANTED || v >= bed.ripe) continue
                val since = getAttribute(player, plantedAttr(bed), 0L)
                if (since == 0L) { setAttribute(player, plantedAttr(bed), platform.clock.GameClock.millis()); growing = true; continue } // academy: game clock
                val reached = (PLANTED + ((platform.clock.GameClock.millis() - since) / STAGE_MILLIS).toInt()).coerceAtMost(bed.ripe) // academy: game clock
                if (reached > v) setVb(player, bed.varbit, reached)
                if (reached < bed.ripe) growing = true
            }
            return growing
        }

        fun bedGrown(player: Player, bed: Bed) = vb(player, bed.varbit) >= bed.ripe
        fun bedPlanted(player: Player, bed: Bed) = vb(player, bed.varbit) >= PLANTED
        fun unfinished(player: Player): List<Bed> { grow(player); return Bed.values().filter { !bedGrown(player, it) } }
        fun statuesPlaced(player: Player) = vb(player, VB_SARA) == 2 && vb(player, VB_KING) == 2

        // The three gardeners who want something grown in their own patch.

        private val LYRA_PATCHES = mapOf(FarmingPatch.PORT_PHAS_ALLOTMENT_NW to VB_PHAS_NW, FarmingPatch.PORT_PHAS_ALLOTMENT_SE to VB_PHAS_SE)
        private val KRAGEN_PATCHES = mapOf(FarmingPatch.ARDOUGNE_ALLOTMENT_N to VB_ARD_N, FarmingPatch.ARDOUGNE_ALLOTMENT_S to VB_ARD_S)

        /** Called by Patch.plant: marks a crop sown for Elstan, Lyra or Kragen. */
        @JvmStatic
        fun planted(player: Player, patch: FarmingPatch, plantable: Plantable) {
            if (stage(player) != GATHERING) return
            when {
                patch == FarmingPatch.S_FALADOR_FLOWER_C && plantable == Plantable.MARIGOLD_SEED && vb(player, VB_ELSTAN) in 1..2 -> setVb(player, VB_ELSTAN, 2)
                patch in LYRA_PATCHES && plantable == Plantable.ONION_SEED && vb(player, VB_LYRA) == 1 -> setVb(player, LYRA_PATCHES[patch]!!, 1)
                patch in KRAGEN_PATCHES && plantable == Plantable.CABBAGE_SEED && vb(player, VB_KRAGEN) == 1 -> setVb(player, KRAGEN_PATCHES[patch]!!, 1)
            }
        }

        /** Called by the crop harvester before the patch empties: picked marigolds, and crops grown in full. */
        @JvmStatic
        fun harvested(player: Player, patch: Patch) {
            if (stage(player) != GATHERING) return
            val fp = patch.patch
            when {
                fp == FarmingPatch.S_FALADOR_FLOWER_C && patch.plantable == Plantable.MARIGOLD_SEED && vb(player, VB_ELSTAN) == 2 -> setVb(player, VB_ELSTAN, 3)
                fp in LYRA_PATCHES && patch.plantable == Plantable.ONION_SEED && vb(player, LYRA_PATCHES[fp]!!) == 1 && vb(player, VB_LYRA) == 1 -> setVb(player, VB_LYRA, 2)
                fp in KRAGEN_PATCHES && patch.plantable == Plantable.CABBAGE_SEED && vb(player, KRAGEN_PATCHES[fp]!!) == 1 && vb(player, VB_KRAGEN) == 1 -> setVb(player, VB_KRAGEN, 2)
            }
        }

        /** Lyra and Kragen watch the crop: grown in full in a patch sown for them counts, picked or not. */
        fun checkGrown(player: Player) {
            for ((fp, flag) in LYRA_PATCHES) {
                val p = fp.getPatchFor(player)
                if (vb(player, VB_LYRA) == 1 && vb(player, flag) == 1 && p.plantable == Plantable.ONION_SEED && p.isGrown() && !p.isDead) setVb(player, VB_LYRA, 2)
            }
            for ((fp, flag) in KRAGEN_PATCHES) {
                val p = fp.getPatchFor(player)
                if (vb(player, VB_KRAGEN) == 1 && vb(player, flag) == 1 && p.plantable == Plantable.CABBAGE_SEED && p.isGrown() && !p.isDead) setVb(player, VB_KRAGEN, 2)
            }
        }

        /** The gardener's answer when asked to watch the crop grown for them; null when they will. */
        @JvmStatic
        fun refusesProtection(player: Player, patch: Patch): String? {
            if (stage(player) != GATHERING) return null
            val crop = when {
                patch.patch == FarmingPatch.S_FALADOR_FLOWER_C && vb(player, VB_ELSTAN) == 2 -> "marigolds"
                patch.patch in LYRA_PATCHES && vb(player, LYRA_PATCHES[patch.patch]!!) == 1 && vb(player, VB_LYRA) < 2 -> "onions"
                patch.patch in KRAGEN_PATCHES && vb(player, KRAGEN_PATCHES[patch.patch]!!) == 1 && vb(player, VB_KRAGEN) < 2 -> "cabbages"
                else -> return null
            }
            return "I can't believe you're asking me to do that! I asked you to grow some $crop for me, not for me to look after them for you! No, I won't look after them!"
        }

    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Queen Ellamaria?? in the", ln++)
            line(player, "garden east of !!Varrock Palace??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 25 Farming", ln++, getStatLevel(player, Skills.FARMING) >= 25)
            line(player, "To have completed !!Creature of Fenkenstrain??", ln++, isQuestComplete(player, Quests.CREATURE_OF_FENKENSTRAIN))
            line(player, "and to have the !!Ring of Charos??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Queen Ellamaria wants a garden to surprise King Roald.", ln++, stage >= COMPLETE)
        if (stage in SEE_WOM until GATHERING) {
            line(player, "She sent me to the !!Wise Old Man?? in !!Draynor Village?? to learn", ln++)
            line(player, "the art of persuasion.", ln++)
            if (stage == FETCH_RING) line(player, "He wants to see my !!Ring of Charos??.", ln++)
            if (stage == TEST_FAILED) line(player, "I failed his diplomacy test, but I can ask to take it again.", ln++)
        }
        if (stage in GATHERING until COMPLETE) {
            line(player, "The Wise Old Man activated my Ring of Charos. I must wear it", ln++, stage > GATHERING)
            line(player, "to charm people into giving me what the Queen's list asks for.", ln++, stage > GATHERING)
        }
        if (stage == GATHERING) {
            ln++
            line(player, "Delphinium seeds from !!Elstan?? south of !!Falador??", ln++, vb(player, VB_ELSTAN) == 4)
            line(player, "Orchid seeds from !!Lyra?? west of !!Port Phasmatys??", ln++, vb(player, VB_LYRA) == 3)
            line(player, "Snowdrop seeds from !!Kragen?? north of !!Ardougne??", ln++, vb(player, VB_KRAGEN) == 3)
            line(player, "A White Tree, which !!Dantaera?? in !!Catherby?? knows of", ln++, vb(player, VB_DANTAERA) == 2)
            line(player, "Rose seeds from !!Brother Althric?? at the !!Monastery??", ln++, vb(player, VB_ALTHRIC) == 2)
            line(player, "Burthorpe Vine seeds from !!Bernald?? in !!Burthorpe??", ln++, vb(player, VB_BERNALD) == 5)
            line(player, "A statue of a !!King?? from !!Lumbridge Castle??", ln++, vb(player, VB_KING) == 2)
            line(player, "The statue of !!Saradomin?? from !!Falador?? square", ln++, vb(player, VB_SARA) == 2)
            if (vb(player, VB_WELL) == 1) line(player, "My ring is down the !!Edgeville well??; a !!fishing rod?? may get it back.", ln++)
            ln++
            line(player, "When everything is planted and grown, I should tell the !!Queen??.", ln++)
        }
        if (stage == FETCH_KING) {
            ln++
            line(player, "The garden is finished. I must bring !!King Roald?? to see it,", ln++)
            line(player, "wearing my !!Ring of Charos?? to persuade him.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "I grew the Queen's garden and brought the King to see it.", ln++, true)
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Garden of Tranquillity Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.WHITE_TREE_FRUIT_6469, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "5,000 Farming XP", ln++)
        drawReward(player, "An activated Ring of Charos", ln++)
        drawReward(player, "An acorn, an apple tree seed, 5 guam seeds", ln++)
        drawReward(player, "A supercompost potion", ln++)
        drawReward(player, "White Tree fruit from the Queen's garden", ln++)
        rewardXP(player, Skills.FARMING, 5000.0)
        if (!hasAny(player, Items.RING_OF_CHAROSA_6465) && !hasAny(player, Items.RING_OF_CHAROS_4202)) addItemOrDrop(player, Items.RING_OF_CHAROSA_6465)
        addItemOrDrop(player, Items.ACORN_5312)
        addItemOrDrop(player, Items.APPLE_TREE_SEED_5283)
        addItemOrDrop(player, Items.GUAM_SEED_5291, 5)
        addItemOrDrop(player, Items.COMPOST_POTION4_6470)
        updateVarps(player)
    }

    /** Quest.start would set stage 10, which is this quest's first stage anyway; kept so the varbit follows. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, SEE_WOM)
        player.questRepository.syncronizeTab(player)
        updateVarps(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.CREATURE_OF_FENKENSTRAIN) && getStatLevel(player, Skills.FARMING) >= 25

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
    }

    override fun reset(player: Player) {
        for (vb in intArrayOf(VB_CUTSCENE, VB_SARA, VB_KING, VB_TROLLEY, VB_WELL, VB_ELSTAN, VB_LYRA, VB_PHAS_NW, VB_PHAS_SE,
                VB_KRAGEN, VB_ARD_N, VB_ARD_S, VB_DANTAERA, VB_ALTHRIC, VB_BERNALD)) setVb(player, vb, 0)
        for (bed in Bed.values()) { setVb(player, bed.varbit, 0); removeAttribute(player, plantedAttr(bed)) }
    }

    override fun newInstance(`object`: Any?): Quest = this
}
