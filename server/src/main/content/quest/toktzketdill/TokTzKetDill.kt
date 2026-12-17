package content.quest.toktzketdill

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Spawn tiles (no 2009 source; RS3's spawn list uses a rebuilt city): guards 2508/2510/2512,5178; Grol 2513,5168;
 *   Rok 2525,5179; Mej-Lor 2458,5212; trapped Hur 2510,5200 / 2512,5204 / 2507,5206.
 * - The miners stand in the TzHaar mine, the closed caves with the obsidian walls (2534-2558,5192-5212): Klag at its west
 *   wall, Kol directly north of it and Xil-Mor to the south-east as the walkthrough has them; where in it Brekt, Jok and
 *   Lurk stand is ours.
 * - Where the cave entrances lead is read from the map: the mine door (2526,5181) to the mine's own mouth (2542,5190), the
 *   corridor's south end (2509,5181) to its north end (2508,5191).
 * - The third tunnel arrives at 2510,5197; tunnel arrivals 2078,5674 p0, 2064,5663 p1, 2091,5650 p2; crossing banks;
 *   monster tiles (fire 2074,5671 p1; lava 2078,5673, fire 2081,5673, hidden lava 2067,5674 on p2). No clipping
 *   read: check them on world 8.
 * - The lair map is not in the cache under any square I could find, so the fight is in the player's copy of the
 *   third tunnel's east end (Dill at 2086,5655 p2).
 * - Dill animations 9331 ranged, 9332 melee, 9335 death, 9336 tail slam (from the bas 1230 ready anims 9333/9334 and
 *   the fire/lava monsters' numbering); jump 769, chisel 885, repair 898.
 * - Repaired-object swaps: plank walls → 31242/31244, pillars → 31248 on each tile, a planked cave-in is removed
 *   (31252 blocks walking).
 * - 31278 (2521,5199, open at stages 5-57): its destination is unknown, so it still does nothing.
 */

/**
 * TokTz-Ket-Dill (13 May 2008): a TokTz-Ket-Dill, an obsidian-armoured armadillo, has dug tunnels under TzHaar City and
 * trapped TzHaar-Hur behind a collapse. Ket-Grol's list of tools is in TzHaar, so the TzHaar Tourist Guide (Reldo's
 * copy in Varrock) translates it; Hur-Brekt teaches magma mining only once the player has rewritten its play until all
 * four old miners like it and taken a role each; stone slabs from the obsidian vein become pillars, Hur-Frok treats oak
 * planks against the heat, and three tunnels are shored up past a fire monster and lava monsters. The beast's armour
 * breaks only to a pickaxe.
 *
 * No 2004 script (an RS2 2008 quest, never in OSRS): stages are the cache's own varbit 4700 (varp 1227 bits 0-5) with
 * its values 0, 5 .. 60 and 63 for complete, read from the multilocs 31276-31278 that open the collapsed tunnels;
 * the quest-list script ([proc,script5], quest 119) reads 63 as done. Dialogue is the RuneScape wiki's transcript
 * (archive/online/rs/transcripts-quests/Transcript_TokTz-Ket-Dill.wikitext), the 2009 era's (JalYt titles: The
 * Elder Kiln and The Brink of Extinction did not exist). Mechanics are the 2009 wiki snapshot's.
 */
@Initializable
class TokTzKetDill : Quest(Quests.TOKTZ_KET_DILL, 152, 151, 1, VARP, VARBIT, 0, 5, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1227
        const val VARBIT = 4700
        const val VARBIT_COMPLETE = 63

        const val STARTED = 5      // the guards at the collapse: talk to Ket-Grol
        const val TABLET = 10      // Ket-Grol's list, in TzHaar: the library
        const val LIBRARY = 15     // Mej-Lor: the books came from Varrock's library
        const val RELDO = 17       // Reldo: the TzHaar Tourist Guide is in one of the bookcases
        const val GUIDE = 20       // the guide is read: back to Ket-Grol
        const val PERMITTED = 25   // Ket-Grol's test passed: the mine, and someone to teach magma mining
        const val PLAY = 30        // Hur-Brekt wants its play fixed and cast
        const val PLOT_AGREED = 35 // every miner likes the plot: hand out the roles
        const val TAUGHT = 40      // magma mining taught: slabs, pillars, treated planks, Ket-Grol
        const val TUNNEL_1 = 45    // Ket-Grol lets the player through the crack
        const val TUNNEL_2 = 50    // first tunnel shored up and mined through
        const val TUNNEL_3 = 55    // second tunnel done
        const val CHAMBER = 57     // third tunnel done: the trapped TzHaar-Hur; the main tunnel is open again
        const val KILLED = 60      // the TokTz-Ket-Dill is dead: tell the guards
        const val COMPLETE = 100

        // The play (Hur-Brekt's "ThreeTokKul Opera").
        const val ATTR_PLOT = "/save:toktz:plot"       // 0 first draft, 1 merely robs, 2 humans started it, 3 only humans, 4 no humans
        const val ATTR_HUR = "/save:toktz:hur"         // 0 none, 1 rich TzHaar-Hur (too good), 2 assaulted TzHaar-Hur
        const val ATTR_MEJ = "/save:toktz:mej"         // 0 none, 1 staged by a TzHaar-Mej (too good), 2 an aware TzHaar-Mej
        const val ATTR_XIL = "/save:toktz:xil"         // 0 none, 1 the criminal is a TzHaar-Xil, 2 who becomes military leader (too good)
        const val ATTR_KET = "/save:toktz:ket"         // 0 none, 1 a TzHaar-Ket captures and punishes it (too good)
        const val ATTR_ENDING = "/save:toktz:ending"   // 0 none, 1 foiled, 2 caught by all, 3 killed, 4 only sometimes foiled
        const val ATTR_ROLE = "/save:toktz:role-"      // + miner: 0 none, 1 Ek-Mack, 2 KetKul-Schmul, 3 JalYt-Jenny, 4 TzHaar-Hur
        const val ATTR_MOD = "/save:toktz:mod-"        // + miner: 0 as written, 1 changed to suit it, 2 changed too far
        const val ATTR_MEJLOR = "/save:toktz:asked-books"
        const val ATTR_REPAIRED = "/save:toktz:repaired" // tunnel repairs, "plane:x:y" joined by ';' (source tiles)
        const val ATTR_KILLED = "/save:toktz:monsters"   // bits: tunnel monsters already killed

        const val MINER_JOK = "jok"
        const val MINER_MOR = "mor"
        const val MINER_KOL = "kol"
        const val MINER_KLAG = "klag"

        // Items (cache 530).
        const val TREATED_PLANK = 13238
        const val STONE_TABLET = 13243
        const val TOURIST_GUIDE = 13244
        const val STONE_SLAB = 13245
        const val PILLAR = 13246
        const val OAK_PLANK = 8778
        const val CHISEL = 1755
        const val HAMMER = 2347

        // NPCs (cache 530; the second of each miner pair is its stage form, used in the play).
        const val MEJ_MALK = 7746
        const val XIL_TOG = 7747
        const val HUR_FROK = 7748
        const val KET_GROL = 7749
        const val KET_ROK = 7750
        const val KET_LURK = 7751
        const val MEJ_LOR = 7752
        const val HUR_BREKT = 7757
        const val KET_JOK = 7759
        const val XIL_MOR = 7761
        const val MEJ_KOL = 7763
        const val HUR_KLAG = 7765
        val TRAPPED_HUR = intArrayOf(7767, 7768, 7769)
        const val DILL = 7770
        const val DILL_BROKEN = 7771
        const val LAVA_MONSTER = 7772
        const val FIRE_MONSTER = 7773

        /** Interfaces 738 "dillo_tok-xil-im" (Ket-Grol's list) and 739 "dillo_tzhaar numbers" (the note in the guide). */
        const val IFACE_TABLET = 738
        const val IFACE_NUMBERS = 739

        /** The TokTz-Ket-Dill mine, where the trapped TzHaar-Hur wait (its rocks 31167-31174 are the quest's reward). */
        val CHAMBER_AREA = ZoneBorders(2500, 5192, 2520, 5214)
        val CHAMBER_ARRIVE: Location = Location.create(2510, 5197, 0)
        val CITY_CRACK_OUTSIDE: Location = Location.create(2512, 5168, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.TOKTZ_KET_DILL)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.TOKTZ_KET_DILL, stage) }

        /** The quest's three songs, unlocked by name from the music table. */
        fun unlockMusic(player: Player, name: String) {
            MusicEntry.getSongs().values.firstOrNull { it.name.equals(name, true) }?.let { player.musicPlayer.unlock(it.id, false) }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to one of the !!TzHaar?? guarding", ln++)
            line(player, "the !!collapsed tunnel?? in the south-east of !!TzHaar City??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 50 Construction", ln++, hasLevelStat(player, Skills.CONSTRUCTION, 50))
            line(player, "Level 43 Crafting", ln++, hasLevelStat(player, Skills.CRAFTING, 43))
            line(player, "Level 41 Mining", ln++, hasLevelStat(player, Skills.MINING, 41))
            line(player, "Level 45 Strength", ln++, hasLevelStat(player, Skills.STRENGTH, 45))
            line(player, "Level 40 Attack", ln++, hasLevelStat(player, Skills.ATTACK, 40))
            line(player, "I must be able to defeat a level 100 monster.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "A TokTz-Ket-Dill has dug tunnels under TzHaar City and", ln++, stage > STARTED)
        line(player, "trapped TzHaar-Hur behind a collapse. I offered to help.", ln++, stage > STARTED)
        if (stage == STARTED) line(player, "I should speak to !!TzHaar-Ket-Grol??, who guards the tunnel entrance.", ln++)
        if (stage >= TABLET) {
            ln++
            line(player, "TzHaar-Ket-Grol wrote me a list of what I need, in TzHaar.", ln++, stage > TABLET)
            if (stage == TABLET) line(player, "I should learn to read it in the !!TzHaar library??, north-west of the plaza.", ln++)
        }
        if (stage == LIBRARY) line(player, "The library's books are ashes. They came from !!Reldo?? in !!Varrock??.", ln++)
        if (stage == RELDO) line(player, "Reldo says the !!TzHaar Tourist Guide?? is in one of his bookcases.", ln++)
        if (stage == GUIDE) line(player, "I have read the guide. I should tell !!TzHaar-Ket-Grol?? what I need.", ln++)
        if (stage >= PERMITTED) {
            ln++
            line(player, "I need a pickaxe, oak planks and blocks of stone.", ln++, stage > PERMITTED)
            if (stage == PERMITTED) line(player, "Someone in the !!TzHaar mine?? must teach me to mine !!magma??.", ln++)
        }
        if (stage >= PLAY) {
            line(player, "TzHaar-Hur-Brekt will teach me if I help with its play.", ln++, stage >= TAUGHT)
            if (stage == PLAY) line(player, "All four !!miners?? must like the !!plot??.", ln++)
            if (stage == PLOT_AGREED) line(player, "The plot is agreed. I must give each miner a !!role?? it likes.", ln++)
        }
        if (stage >= TAUGHT) {
            ln++
            line(player, "Hur-Brekt taught me to mine stone slabs.", ln++, stage > TAUGHT)
            if (stage == TAUGHT) {
                line(player, "I should make !!pillars?? from !!stone slabs??, have !!Hur-Frok?? treat", ln++)
                line(player, "my !!oak planks?? and tell !!TzHaar-Ket-Grol?? I am ready.", ln++)
            }
        }
        if (stage in TUNNEL_1 until CHAMBER) {
            val n = when (stage) { TUNNEL_1 -> "first"; TUNNEL_2 -> "second"; else -> "third" }
            line(player, "I am repairing the !!$n tunnel?? beyond the crack.", ln++)
            line(player, "Planks for light damage, pillars for heavy.", ln++)
        }
        if (stage >= CHAMBER) {
            line(player, "I repaired all three tunnels and found the trapped TzHaar-Hur.", ln++, true)
            if (stage == CHAMBER) line(player, "The !!TokTz-Ket-Dill?? lives in a small cave to the north.", ln++)
        }
        if (stage == KILLED) line(player, "I killed the TokTz-Ket-Dill. I should tell the !!guards??.", ln++)
        if (stage >= COMPLETE) {
            ln++
            line(player, "I killed the TokTz-Ket-Dill and saved TzHaar City.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed TokTz-Ket-Dill!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, PILLAR, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "5,000 Attack XP", ln++)
        drawReward(player, "5,000 Strength XP", ln++)
        drawReward(player, "10,000 Crafting XP", ln++)
        drawReward(player, "15,000 Mining XP", ln++)
        drawReward(player, "20,000 Construction XP", ln++)
        drawReward(player, "Access to the TokTz-Ket-Dill mine", ln++)
        rewardXP(player, Skills.ATTACK, 5000.0)
        rewardXP(player, Skills.STRENGTH, 5000.0)
        rewardXP(player, Skills.CRAFTING, 10000.0)
        rewardXP(player, Skills.MINING, 15000.0)
        rewardXP(player, Skills.CONSTRUCTION, 20000.0)
    }

    /** Quest.start would set 10; this quest keeps its varbit's values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        hasLevelStat(player, Skills.CONSTRUCTION, 50) && hasLevelStat(player, Skills.CRAFTING, 43) &&
            hasLevelStat(player, Skills.MINING, 41) && hasLevelStat(player, Skills.STRENGTH, 45) && hasLevelStat(player, Skills.ATTACK, 40)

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
