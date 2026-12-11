package content.quest.defenderofvarrock

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestRequirements
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Stage meanings.** The cache gives the values 10-250. What each one means is my reading: 10 accepted; 20 tracks
 *   found; 30 key; 40 trail end; 60 trapdoor open (the cache's trapdoor and Zemouregal wrappers switch here); 70
 *   first balcony; 75 first door; 80 Arrav; 90 second door; 100 army seen; 110 reported; 120 scrap; 150 dug and 160
 *   hole (the cache's hole wrapper switches here); 170, 175 and 180 for the forge; 190 shield; 200 Reldo; 210 list;
 *   220 read; 230 Fitzharmon; 240 saved. Values 50, 130, 140, 195 and 225 are unused.
 * - **Index 159 and button 158**, from the QuestTabUtils order (AFU 157/156, WGS 161/160).
 * - **Trail order.** The nine inspectables are real cache objects at their placed tiles, but the route through them
 *   is mine: rocks 3211,3657; bones 3197,3655; mushroom 3197,3646; stump 3202,3640; tree 3206,3635; tree 3211,3633
 *   (key); tree 3222,3639; tree 3245,3633; tree 3248,3629.
 * - **Footprints.** The cache does not place the footprint wrappers 38931-3 and 39042-65, so I place them on the
 *   segments at 1/4, 1/2 and 3/4, with a rotation by direction. 39063-65 show loc 335-337 to anyone whose varbit
 *   5386 is 0-2 (cache behaviour).
 * - **Palace grounds box.** Real 3196-3229 x 3456-3503 (all planes), copy 1872-1905 x 5574-5621.
 * - **Copy spawn tiles.** Mostly real spawns shifted. Ellamaria (3230,3494), Monk (3202,3478), the zombies and
 *   guards, and Arrav (3212,3465) are by eye.
 * - **Other tiles.** Graveyard arrival 3210,3665; Hartwin's graveyard area 3205-3245 x 3660-3697; Hartwin's allowed
 *   area x 3130-3330, y 3370-3720 plus the dungeon region; Ramarno 3046,9881; Camdozaal landing 3041,9902; Ice
 *   Mountain exit 3011,3497; corridor bottles 3229,10008 / 3230,10011 / 3221,10012 (armoured zombie spawn tiles).
 * - **Mist doors.** 39198 and 39199 take the mist; 39200 is plain.
 * - **Cutscene people positions** are all placed by eye.
 * - **Lines not from the transcript.** None of these is in the transcript:
 *   - Simon's lines (no transcript; written from the 2009 walkthrough).
 *   - Romeo, Juliet and Draul Leptoc follow the others' pattern; their own openings are absent.
 *   - Any message the transcript lacks: "You find nothing of interest.", the Hunter-level message, door/mist
 *     messages, "You fill the bottle...", "You place the blurite ore...", "The trapdoor is locked.", "You dig into
 *     the snow but find nothing.".
 * - **Adopted descendant.** Random from the four the transcript gives a Fitzharmon answer: Prysin, Aeonisig, Haig
 *   Halen, Horvik.
 * - **Animations.** 5208 inspect, 625 pick swing, 832 forge.
 * - The Ice Mountain exit is 3010,3496 (3011,3497 is not a tile to stand on).
 */

/**
 * Defender of Varrock (29 September 2008): zombies are organising in the Wilderness. Captain Rovin sends you with his
 * scout Hartwin to the Graveyard of Shadows; the tracks lead to a trapdoor under the Chaos Temple and Zemouregal's base,
 * where an undead Arrav leads the army. Thurgo points to the Sacred Forge in lost Camdozaal, the forge shows that only
 * the founder's bloodline can use the Shield of Arrav, the zombies take Varrock Palace, and the census, the list of
 * elders and the adopted descendants lead to Dimintheis Fitzharmon, who clears the palace with the shield.
 *
 * No 2004 script exists (2008 quest, never in OSRS). Dialogue is the RS wiki transcript's, word for word
 * (`archive/online/rs/transcripts-quests/Transcript_Defender of Varrock.wikitext`); the 2009 walkthrough, the census and
 * the list of elders are the 2009 snapshot's; ids, tiles and the stage values are this cache's.
 *
 * Stage values: the quest's own varbit 5387 (varp 1311) runs 0 to 250 in steps the cache names (the footprints,
 * trapdoor, Zemouregal's base and the hole on Ice Mountain switch on them). This engine reads a stage of 100 as
 * complete, so the quest stage is the varbit value times two fifths (250 -> 100, every value the cache uses is a
 * multiple of five); [vb] and [setVb] speak in the varbit's numbers, which journal, code and guide share.
 */
@Initializable
class DefenderOfVarrock : Quest(Quests.DEFENDER_OF_VARROCK, 159, 158, 2, VARP, VARBIT, 0, 1, VB_COMPLETE) {

    companion object {
        const val VARP = 1311
        const val VARBIT = 5387
        const val VB_COMPLETE = 250

        // Stage values (varbit 5387)
        const val STARTED = 10          // Rovin gave the mission: go with Hartwin to the Graveyard of Shadows
        const val TRACKING = 20         // Hartwin found the tracks leaving the graveyard
        const val FOUND_KEY = 30        // the grubby key was in the dead trees
        const val TRAIL_END = 40        // the tracks end at the Chaos Temple
        const val UNLOCKED = 60         // the key is stuck in the trapdoor: Zemouregal's base is open
        const val SEEN_BALCONY = 70     // Zemouregal, Sharathteerk and Arrav seen from the first balcony
        const val FIRST_DOOR = 75       // through the first mist door
        const val MET_ARRAV = 80        // Arrav spoke; the mist leaked from the bottles
        const val SECOND_DOOR = 90      // through the second mist door
        const val SEEN_ARMY = 100       // the army seen from the second balcony; Hartwin gave a Varrock teleport
        const val REPORTED = 110        // Rovin: ask Thurgo how to use the shield
        const val SCRAP = 120           // Thurgo gave the scrap of paper with Camdozaal's location
        const val DUG = 150             // dug the snow on Ice Mountain: rubble
        const val HOLE = 160            // cleared the rubble with a pick: the hole into Camdozaal
        const val FORGE_ASKED = 170     // Ramarno: stoke the forge with blurite
        const val FORGE_STOKED = 175    // blurite in the forge
        const val FORGE_SEEN = 180      // the forge's vision; Zemouregal's army is at Varrock: the palace falls
        const val SHIELD = 190          // Rovin gave the Shield of Arrav: look in the library
        const val RELDO = 200           // Reldo: the list of elders on the floor and the census on the lectern
        const val LIST = 210            // found the list of elders
        const val LIST_READ = 220       // read it: take the shield to the elders' descendants
        const val FITZHARMON = 230      // an adopted descendant named the Fitzharmon family
        const val SAVED = 240           // Dimintheis cleared the palace
        const val COMPLETE = VB_COMPLETE

        // Items
        const val HARTWIN_ITEM = 13757
        const val GRUBBY_KEY = 13758
        const val SCRAP_OF_PAPER = 13759
        const val BOTTLE = 13760
        const val BOTTLE_OF_MIST = 13761
        const val LIST_OF_ELDERS = 13762
        const val SHIELD_OF_ARRAV = 11164   // the restored shield
        const val VARROCK_TELEPORT = 8007
        const val BLURITE_ORE = 668
        const val REDBERRY_PIE = 2325
        val PICKAXES = intArrayOf(1265, 1267, 1269, 1273, 1271, 1275)

        // NPCs
        const val ROVIN = 884
        const val HARTWIN = 8139
        const val HARTWIN_SCENE = 8140
        const val SIMON = 1786
        const val ZEMOUREGAL = 8146
        const val SHARATHTEERK = 8165
        const val ARRAV = 8168
        const val ARRAV_TALK = 8169
        const val RAMARNO = 8170
        const val DIMINTHEIS = 8171
        const val DIMINTHEIS_2 = 8172
        const val THURGO = 604
        const val RELDO_NPC = 2660
        const val RELDO_NPC_2 = 2661
        const val KING_ROALD = 648
        const val AEONISIG = 4710
        const val SIR_PRYSIN = 883
        const val SIR_PRYSIN_2 = 4657
        const val CURATOR = 646
        const val HORVIK = 549
        const val ROMEO = 639
        const val JULIET = 637
        const val DRAUL = 3324
        const val TREZNOR = 2341
        const val ELLAMARIA = 8175
        const val ELLAMARIA_SCENE = 8179
        const val TRAIBORN_SCENE = 8180
        const val MONSTER_SCENE = 8181
        const val WISE_OLD_MAN_SCENE = 8182
        const val PALACE_GUARD = 8173
        const val MONK = 8178
        val DUNGEON_ZOMBIES = intArrayOf(8149, 8150, 8151, 8152, 8153)
        val SCENE_ZOMBIES = intArrayOf(8154, 8155, 8156, 8157, 8158)
        val PALACE_ZOMBIES = intArrayOf(8159, 8160, 8161, 8162, 8163, 8164)

        // Varbits beside the stage
        const val VB_TRACK_A = 5384     // tracks 1-2
        const val VB_TRACK_B = 5385     // tracks 3-5
        const val VB_TRACK_C = 5386     // tracks 6-9
        const val VB_MUSEUM_SHIELD = 5394 // the museum's display case is empty while the shield is at the palace

        // Saved attributes
        const val ATTR_TRACK = "/save:dov:track"            // trail objects inspected, 0..9
        const val ATTR_ADOPTED = "/save:dov:adopted"        // which elder's descendant was adopted (index into ADOPTABLE)
        const val ATTR_PIE = "/save:dov:pie"                // Ramarno had the redberry pie
        const val ATTR_MET_RAMARNO = "/save:dov:ramarno"
        const val ATTR_INVADED = "/save:dov:invaded"        // saw the palace fall
        const val ATTR_ADOPTED_NAME = "dov:adopted-name"    // for the quest guide's text

        // Places
        val ROVIN_ROOM = Location.create(3205, 3494, 2)
        val GRAVEYARD_ARRIVAL = Location.create(3210, 3665, 0)
        val DUNGEON_LANDING = Location.create(3241, 9991, 0)
        val CAMDOZAAL_LANDING = Location.create(3041, 9902, 0)
        val ICE_MOUNTAIN_HOLE = Location.create(3010, 3498, 0)
        val ICE_MOUNTAIN_EXIT = Location.create(3010, 3496, 0) // tile: 3011,3497 is not a tile to stand on

        /** The palace's copy in the cache (region 7511) lies at the real palace minus this offset. */
        const val COPY_DX = 1324
        const val COPY_DY = -2118
        fun toCopy(l: Location): Location = Location.create(l.x - COPY_DX, l.y - COPY_DY, l.z)
        fun toReal(l: Location): Location = Location.create(l.x + COPY_DX, l.y + COPY_DY, l.z)

        /** The descendants who may turn out adopted: the four the transcript gives the Fitzharmon answer to. */
        val ADOPTABLE = intArrayOf(SIR_PRYSIN, AEONISIG, CURATOR, HORVIK)

        fun vb(player: Player): Int = getQuestStage(player, Quests.DEFENDER_OF_VARROCK) * 5 / 2
        fun setVb(player: Player, value: Int) {
            if (vb(player) >= value) return
            setQuestStage(player, Quests.DEFENDER_OF_VARROCK, value * 2 / 5)
        }
        fun complete(player: Player) = isQuestComplete(player, Quests.DEFENDER_OF_VARROCK)

        fun adopted(player: Player): Int {
            var i = getAttribute(player, ATTR_ADOPTED, -1)
            if (i !in ADOPTABLE.indices) {
                i = core.tools.RandomFunction.random(ADOPTABLE.size)
                setAttribute(player, ATTR_ADOPTED, i)
            }
            return ADOPTABLE[i]
        }

        fun adoptedName(id: Int) = when (id) {
            SIR_PRYSIN -> "Sir Prysin"
            AEONISIG -> "Aeonisig Raispher"
            CURATOR -> "Curator Haig Halen"
            else -> "Horvik"
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val v = vb(player)
        if (v == 0) {
            line(player, "I can start this quest by speaking to !!Captain Rovin?? in the", ln++)
            line(player, "!!north-west tower?? of !!Varrock Palace??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "!!Level 51 Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 51)
            line(player, "!!Level 51 Hunter??", ln++, getStatLevel(player, Skills.HUNTER) >= 51)
            line(player, "!!Level 59 Mining??", ln++, getStatLevel(player, Skills.MINING) >= 59)
            line(player, "!!Level 54 Smithing??", ln++, getStatLevel(player, Skills.SMITHING) >= 54)
            for (q in listOf(Quests.SHIELD_OF_ARRAV, Quests.THE_KNIGHTS_SWORD, Quests.DEMON_SLAYER, Quests.TEMPLE_OF_IKOV,
                    Quests.FAMILY_CREST, Quests.WHAT_LIES_BELOW, Quests.GARDEN_OF_TRANQUILITY)) {
                line(player, "To have completed !!${q.questName}??", ln++, isQuestComplete(player, q))
            }
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Captain Rovin has had reports of zombies organising in the", ln++, true)
        line(player, "Wilderness. I'm to investigate with his scout, Hartwin.", ln++, true)
        ln++
        when {
            v < TRACKING -> {
                line(player, "I should go with !!Hartwin?? to the !!Graveyard of Shadows?? and", ln++)
                line(player, "look for the zombies.", ln++)
            }
            v < TRAIL_END -> {
                line(player, "The zombies have left the graveyard. I'm following their", ln++)
                line(player, "!!tracks??, inspecting the !!bushes, trees, stumps and bones??", ln++)
                line(player, "along the way.", ln++)
                if (v >= FOUND_KEY) line(player, "I found a small, !!grubby key?? along the trail.", ln++)
            }
            v < UNLOCKED -> {
                line(player, "The trail ended near the !!Chaos Temple??. There is a !!trapdoor??", ln++)
                line(player, "near the altar; perhaps the !!grubby key?? fits it.", ln++)
            }
            else -> line(player, "I tracked the zombies to a trapdoor under the Chaos Temple.", ln++, true)
        }
        if (v in UNLOCKED until SEEN_ARMY) {
            ln++
            line(player, "Below the trapdoor is the base of !!Zemouregal?? the mahjarrat.", ln++)
            if (v >= SEEN_BALCONY) {
                line(player, "Its doors only open to someone imbued with !!red mist??. I can", ln++)
                line(player, "catch the mist in !!bottles?? from the !!armoured zombies?? I kill.", ln++)
            }
            if (v >= MET_ARRAV) line(player, "Arrav spoke to us: his mind is still his own.", ln++, true)
        }
        if (v >= SEEN_ARMY) {
            ln++
            line(player, "Zemouregal plans to attack Varrock with Arrav leading his", ln++, true)
            line(player, "zombie army, and to claim the Shield of Arrav.", ln++, true)
        }
        if (v == SEEN_ARMY) line(player, "I must warn !!Captain Rovin?? in !!Varrock Palace??.", ln++)
        if (v == REPORTED) {
            line(player, "Rovin wants me to ask !!Thurgo??, the imcando dwarf south of", ln++)
            line(player, "!!Port Sarim??, how the shield can defend the city.", ln++)
        }
        if (v in SCRAP until HOLE) {
            line(player, "Thurgo told me about the Sacred Forge in !!Camdozaal??, under", ln++)
            line(player, "!!Ice Mountain??. His !!scrap of paper?? shows where to !!dig??.", ln++)
            if (v >= DUG) line(player, "I've found rubble under the snow. I need a !!pickaxe??.", ln++)
        }
        if (v in HOLE until FORGE_SEEN) {
            line(player, "I've found a way into Camdozaal. !!Ramarno??, the blind sage,", ln++)
            line(player, "guards the !!Sacred Forge??.", ln++)
            if (v >= FORGE_ASKED && v < FORGE_STOKED) line(player, "I must stoke the forge with !!blurite ore??.", ln++)
            if (v == FORGE_STOKED) line(player, "The forge is stoked. I should talk to !!Ramarno??.", ln++)
        }
        if (v >= FORGE_SEEN) {
            ln++
            line(player, "The forge showed me that only someone of the founder's", ln++, true)
            line(player, "bloodline can use the shield to defend Varrock.", ln++, true)
        }
        if (v == FORGE_SEEN) line(player, "Zemouregal's army is at Varrock! I must get to !!Captain Rovin??.", ln++)
        if (v in SHIELD until SAVED) {
            line(player, "Zombies have taken the palace. Rovin gave me the !!shield??.", ln++)
            if (v < LIST) line(player, "I should look for records in the !!palace library??.", ln++)
            if (v == LIST) line(player, "I should read the !!list of elders?? I found.", ln++)
            if (v == LIST_READ) {
                line(player, "The !!census?? names descendants of the !!first elders??. I'll", ln++)
                line(player, "see if any of them can use the shield.", ln++)
            }
            if (v == FITZHARMON) line(player, "The line married into the !!Fitzharmon?? family: !!Dimintheis??.", ln++)
        }
        if (v == SAVED) line(player, "Dimintheis saved the palace. I should talk to !!Captain Rovin??.", ln++)
        if (v >= COMPLETE) {
            ln++
            line(player, "Dimintheis Fitzharmon used the Shield of Arrav to destroy", ln++, true)
            line(player, "the zombies, and Zemouregal fled.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Defender of Varrock Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, SHIELD_OF_ARRAV, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "15,000 Hunter XP", ln++)
        drawReward(player, "10,000 Smithing XP", ln++)
        drawReward(player, "10,000 Mining XP", ln++)
        drawReward(player, "10,000 Defence XP", ln++)
        drawReward(player, "2,000 Agility XP", ln++)
        drawReward(player, "Access to the Chaos Temple dungeon", ln++)
        rewardXP(player, Skills.HUNTER, 15000.0)
        rewardXP(player, Skills.SMITHING, 10000.0)
        rewardXP(player, Skills.MINING, 10000.0)
        rewardXP(player, Skills.DEFENCE, 10000.0)
        rewardXP(player, Skills.AGILITY, 2000.0)
        removeItem(player, SHIELD_OF_ARRAV)
        removeItem(player, LIST_OF_ELDERS)
        removeItem(player, SCRAP_OF_PAPER)
    }

    /** Quest.start would set stage 10; this quest's first value is the varbit's 10. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED * 2 / 5)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        QuestRequirements.DEFENDER_VARROCK.requirements.all { it.evaluate(player).first }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val v = vb(player)
        setVarbit(player, VARBIT, if (complete(player)) VB_COMPLETE else v, true)
        val track = getAttribute(player, ATTR_TRACK, 0)
        setVarbit(player, VB_TRACK_A, track.coerceIn(0, 2), true)
        setVarbit(player, VB_TRACK_B, (track - 2).coerceIn(0, 3), true)
        setVarbit(player, VB_TRACK_C, (track - 5).coerceIn(0, 4), true)
        setVarbit(player, VB_MUSEUM_SHIELD, if (v in REPORTED until COMPLETE && !complete(player)) 1 else 0, true)
        if (v in LIST_READ until FITZHARMON) setAttribute(player, ATTR_ADOPTED_NAME, adoptedName(adopted(player)))
    }

    override fun newInstance(`object`: Any?): Quest = this
}
