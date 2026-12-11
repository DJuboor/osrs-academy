package content.quest.darknessofhallowvale

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * Kneel animation 645 (the altar-prayer kneel); Safalaan's glow and blast gfx 1576/1577; teleport anim/gfx
 *   8939/1576; the
 * loaded-pyre id each log type draws (30470-30477 in cache order); Firemaking levels and XP for
 *   maple/arctic/eucalyptus/yew/magic
 * pyre logs on the stand; Retainer special cost 50% and hold 30 ticks; jutting wall direction (north-south through y
 *   9826) and
 * 6 Agility XP; the guard and Vyrewatch stats in npc_configs.
 */

/**
 * The Darkness of Hallowvale (2006): with the Myreque settled under Burgh de Rott, Veliaf sends the player into the
 * walled Sanguinesti region. A boat repaired in Burgh de Rott lands at the southern end of Meiyerditch's wall; a citizen
 * whispers of Old Man Ral, who says to follow the sickle symbols over the rooftops to sector three, where Vertida keeps
 * the Sanguinesti Myreque's hideout. Drezel's werewolf trouble at Paterdomus and King Roald's Guthixian edicts follow;
 * then the wall route to Castle Drakan, three sketches of the castle, Vanstrom Klause, Sarius Guile's riddle, a
 * portrait's key, a hidden laboratory and the first volume of Haemalchemy for Safalaan.
 *
 * Built by the content README's method. There is no 2004 script (the quest is from 2006): the stage order and the per-player
 * varbits are the OSRS quest helper's, which are this cache's (varbit 2573 is the quest, 2585 to 2601 the boat, chute,
 * floorboards, rug, bush, Safalaan, Sarius, tapestry, portrait, statue, table trapdoor, ladder top and the three walls
 * that fall into bridges: the cache's own multilocs and multinpcs switch on them). Dialogue is the OSRS wiki
 * transcript's (archive/online/osrs/transcripts-quests and transcripts-npcs), word for word; ids and tiles are this
 * world's (dump.json, every object confirmed by tile); requirements, rewards, the shortcut key and the music are the
 * 2009 wiki snapshot's.
 *
 * The quest's own config runs to 320 (complete in the client's quest list script), and this engine reads any stage
 * of 100 or more as complete, so a stage here is the config divided by four, rounded (config 65 is stage 16), and the
 * varbit is sent as the config value from [CONFIG].
 */
@Initializable
class DarknessOfHallowvale : Quest(Quests.DARKNESS_OF_HALLOWVALE, 42, 41, 2, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 869
        const val VARBIT = 2573
        const val VARBIT_COMPLETE = 320

        const val STARTED = 3           // config 10. Veliaf: find a way into the Sanguinesti region
        const val BOAT_FIXED = 5        // 20. the boat in the boathouse is mended: now the chute
        const val CHUTE_FIXED = 8       // 30. push the boat down the chute and board it
        const val ARRIVED = 10          // 40. landed on Meiyerditch's wall
        const val IN_CITY = 12          // 50. over the rubble into sector one: ask the citizens
        const val WHISPERED = 13        // 52. a citizen knows of the Myreque but won't talk
        const val INSISTED = 14         // 54. "Go and talk to Old Man Ral"
        const val KNOW_RAL = 15         // 60. what to say to Ral
        const val FOLLOW_SYMBOLS = 16   // 65. Ral: follow the symbols to sector three
        const val FOUND_HIDEOUT = 18    // 70. through the latched wall
        const val IN_HIDEOUT = 20       // 80. down the trapdoor
        const val GOT_MESSAGE = 23      // 90. Vertida's message for Veliaf
        const val MESSAGE_GIVEN = 25    // 100. Veliaf has it
        const val SEE_DREZEL = 28       // 110. Veliaf: Drezel at Paterdomus, then King Roald
        const val SEARCH_BUSH = 30      // 120. Drezel: noises west of the temple
        const val AMBUSHED = 33         // 130. knocked out by two werewolves: back to Drezel
        const val SEE_ROALD = 35        // 140. Drezel's runes: warn King Roald
        const val ROALD_SPOKEN = 43     // 170. no troops, a mercenary protocol: back to Veliaf
        const val INFORM_SANGUINESTI = 45 // 180. Veliaf: tell the Meiyerditch Myreque
        const val SEE_SAFALAAN = 48     // 190. Vertida: Safalaan is sketching the castle; the wall route
        const val ROCKS_SEARCHED = 49   // 195. the barricade under the wall is unlocked
        const val SKETCHING = 50        // 200. Safalaan's charcoal and papyrus: north first
        const val NORTH_SKETCHED = 53   // 210. then west
        const val WEST_SKETCHED = 55    // 220. then south
        const val VANSTROM = 58         // 230. Vanstrom Klause on the wall
        const val KNOCKED_OUT = 60      // 240. Sarius Guile stands over the player
        const val SARIUS_SPOKE = 63     // 250. finish the south sketch; the riddle
        const val SKETCHES_GIVEN = 65   // 260. Safalaan has the sketches: find Sarius's message
        const val MESSAGE_SHOWN = 68    // 270. the message names a laboratory
        const val STATUE_KEYED = 70     // 280. the statue holds the key: the inner door is open
        const val IN_LAB = 73           // 290. down the laboratory stairs
        const val GOT_BOOK = 75         // 300. Haemalchemy volume 1 in hand
        const val SEALED_MESSAGE = 78   // 310. Safalaan's sealed message for Veliaf
        const val COMPLETE = 100        // 320

        /** Each stage's config value for varbit 2573. */
        val CONFIG: Map<Int, Int> = mapOf(
            0 to 0, STARTED to 10, BOAT_FIXED to 20, CHUTE_FIXED to 30, ARRIVED to 40, IN_CITY to 50, WHISPERED to 52,
            INSISTED to 54, KNOW_RAL to 60, FOLLOW_SYMBOLS to 65, FOUND_HIDEOUT to 70, IN_HIDEOUT to 80, GOT_MESSAGE to 90,
            MESSAGE_GIVEN to 100, SEE_DREZEL to 110, SEARCH_BUSH to 120, AMBUSHED to 130, SEE_ROALD to 140,
            ROALD_SPOKEN to 170, INFORM_SANGUINESTI to 180, SEE_SAFALAAN to 190, ROCKS_SEARCHED to 195, SKETCHING to 200,
            NORTH_SKETCHED to 210, WEST_SKETCHED to 220, VANSTROM to 230, KNOCKED_OUT to 240, SARIUS_SPOKE to 250,
            SKETCHES_GIVEN to 260, MESSAGE_SHOWN to 270, STATUE_KEYED to 280, IN_LAB to 290, GOT_BOOK to 300,
            SEALED_MESSAGE to 310, COMPLETE to 320,
        )

        // The cache's per-player varbits (RuneLite's MYQ3_* names); objects and NPCs switch on them
        const val VB_RUNECASE = 2584      // broken rune case searched
        const val VB_BOAT = 2585          // 0 broken, 1 mended, 2 pushed out of the boathouse
        const val VB_CHUTE = 2586         // 0 broken, 1 mended
        const val VB_SEA_BOAT = 2587      // 1 the boat waits in the water by the boathouse
        const val VB_CART = 2588          // ore in the Meiyerditch mine cart, 0 to 15
        const val VB_FLOORBOARDS = 2589   // 1 the weak floorboards on the entry wall are kicked in
        const val VB_TRAPDOOR = 2590      // 0 rug, 1 lumpy rug, 2 open trapdoor (hideout entrance)
        const val VB_BUSH = 2591          // 1 the bush west of Paterdomus can be searched
        const val VB_SAFALAAN = 2592      // 1 on the castle walls, 2 in the hideout
        const val VB_SARIUS = 2593        // 1 Sarius Guile on the castle walls
        const val VB_TAPESTRY = 2594      // 1 slashed
        const val VB_PORTRAIT = 2595      // 0 whole, 1 slashed with the key inside, 2 slashed and empty
        const val VB_STATUE = 2596        // 1 the statue holds the key
        const val VB_TABLE = 2597         // 0 table, 1 trapdoor table, 2 open
        const val VB_LADDER_TOP = 2598    // 0 on the wall, 1 taken, 2 fixed to the broken ladder
        const val VB_WALL_4 = 2599        // the three walls that fall into bridges: 0 standing, 1 falling, 2 down
        const val VB_WALL_6 = 2600
        const val VB_WALL_24 = 2601
        const val VB_LOCKED_DOOR = 2578   // 1 the locked door north of Ral's is unlocked (the key stays in it)

        // Saved progress the varbits are rebuilt from at login
        const val ATTR_BOAT_PUSHED = "/save:hallowvale:boat-pushed"
        const val ATTR_FLOORBOARDS = "/save:hallowvale:floorboards"
        const val ATTR_TABLE = "/save:hallowvale:table"
        const val ATTR_LADDER_TOP = "/save:hallowvale:ladder-top"
        const val ATTR_DOOR = "/save:hallowvale:door"
        const val ATTR_WALLS = "/save:hallowvale:walls"            // bit 0 wall 4, bit 1 wall 6, bit 2 wall 24
        const val ATTR_LATCH = "/save:hallowvale:latch"            // the hideout wall's latch is unhooked
        const val ATTR_PRESSED = "/save:hallowvale:pressed"        // decorated wall pressed: lumpy rug
        const val ATTR_RUG = "/save:hallowvale:rug"                // rug opened: trapdoor
        const val ATTR_CART = "/save:hallowvale:cart"
        const val ATTR_IN_MINE = "/save:hallowvale:in-mine"
        const val ATTR_SKETCHES_GIVEN = "/save:hallowvale:sketches-given"
        const val ATTR_TAPESTRY = "/save:hallowvale:tapestry"
        const val ATTR_PORTRAIT = "/save:hallowvale:portrait"
        const val ATTR_RUNECASE = "/save:hallowvale:runecase"
        const val ATTR_TOME_OWED = "/save:hallowvale:tome-owed"
        const val ATTR_ROALD_TELEPORT = "/save:hallowvale:roald-teleport"
        const val ATTR_CITIZEN_RAL = "/save:hallowvale:citizen-ral"   // a citizen said to see Ral (gates Ral's option)

        // Items (530 ids, by name and the quest helper's order)
        const val PLANK = 960
        const val HAMMER = 2347
        val NAILS = intArrayOf(4819, 4820, 1539, 4821, 4822, 4823, 4824)
        const val KNIFE = 946
        const val DAEYALT_ORE = 9632
        const val VERTIDA_MESSAGE = 9633
        const val SKETCH_1 = 9646
        const val SKETCH_2 = 9647
        const val SKETCH_3 = 9648
        const val FIREPLACE_MESSAGE = 9649
        const val LARGE_ORNATE_KEY = 9651
        const val HAEMALCHEMY = 9652
        const val SEALED_MESSAGE_ITEM = 9653
        const val DOOR_KEY = 9654
        const val LADDER_TOP = 9655
        const val TOME_3 = 9656
        const val TOME_2 = 9657
        const val TOME_1 = 9658
        const val SHORTCUT_KEY = 9662
        const val PAPYRUS = 970
        const val CHARCOAL = 973
        const val BRONZE_PICKAXE = 1265
        const val SILVER_SICKLE = 2961
        const val SILVER_SICKLE_B = 2963
        const val LAW_RUNE = 563
        const val AIR_RUNE = 556
        const val FIRE_RUNE = 554
        const val WATER_RUNE = 555
        const val MIND_RUNE = 558

        // People (530 ids: the OSRS order shifted by 936/937, confirmed by name in the cache)
        const val VELIAF = 1569
        const val OLD_MAN_RAL = 4708
        const val VERTIDA = 4709
        const val AEONISIG = 4710
        const val SAFALAAN_WALLS = 4711  // multinpc on varbit 2592 = 1
        const val SAFALAAN_HIDEOUT = 4712 // multinpc on varbit 2592 = 2
        const val SAFALAAN = 4713
        const val SARIUS_WRAPPER = 4714  // multinpc on varbit 2593 = 1
        const val SARIUS = 4715
        const val TRADER_SVEN = 4716
        val CITIZENS = (4717..4745).toList().toIntArray()
        val CHILDREN = (4746..4755).toList().toIntArray()
        val MINERS = (4756..4761).toList().toIntArray()
        val SHADOWY_FIGURES = intArrayOf(4762, 4763, 4764)
        val STRAY_DOGS = intArrayOf(4766, 4767)
        val CATS = intArrayOf(4768, 4769)
        val MINE_GUARDS = intArrayOf(4772, 4773)
        val JUVENILES = intArrayOf(4774, 4775)
        val JUVINATES = intArrayOf(4776, 4777)
        const val VANSTROM_HUMAN = 4791
        const val VANSTROM_VYRE = 4792
        const val VANSTROM_ATTACK = 4793
        const val VANSTROM_FLYING = 4795
        const val VANESCULA = 4797
        const val VANESCULA_VYRE = 4798
        const val RANIS = 4801
        const val RANIS_VYRE = 4802
        const val TRAY_JUVINATE = 4782
        /** The walking and flying vyrewatch of Meiyerditch (the OSRS 3709 to 3732 and 3748 to 3771, here 4805 to 4852). */
        val VYREWATCH = (4805..4852).toList().toIntArray()

        // Places
        val BURGH_LANDING: Location = Location.create(3522, 3171, 0)   // beside the boat in the water by the boathouse
        val WALL_LANDING: Location = Location.create(3605, 3161, 1)    // the boat moored at the foot of the wall
        val WALL_TOP: Location = Location.create(3601, 3163, 1)        // the southern end of the wall walk
        val MINE: Location = Location.create(2390, 4628, 2)
        val MINE_EXIT: Location = Location.create(3623, 3324, 0)       // north-east Meiyerditch, by the mine entrance
        val HIDEOUT_LANDING: Location = Location.create(3626, 9618, 0)
        val PATERDOMUS_BASEMENT: Location = Location.create(3439, 9894, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.DARKNESS_OF_HALLOWVALE)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) in 1 until stage) setQuestStage(player, Quests.DARKNESS_OF_HALLOWVALE, stage)
        }
        fun done(player: Player) = isQuestComplete(player, Quests.DARKNESS_OF_HALLOWVALE)
        fun atLeast(player: Player, stage: Int) = stage(player) >= stage
        fun hasNails(player: Player, amount: Int = 4): Boolean = NAILS.any { amountInInventory(player, it) >= amount }
        fun removeNails(player: Player, amount: Int = 4): Boolean {
            val id = NAILS.firstOrNull { amountInInventory(player, it) >= amount } ?: return false
            return removeItem(player, core.game.node.item.Item(id, amount))
        }
        fun hasHammer(player: Player) = inInventory(player, HAMMER)
        fun ownsItem(player: Player, id: Int) = hasAnItem(player, id).container != null

        /** The mended boat waits in the water: the way to and from Meiyerditch stays open after the quest. */
        fun boatOut(player: Player) = getAttribute(player, ATTR_BOAT_PUSHED, false) || done(player)
        fun wallBit(player: Player, bit: Int) = (getAttribute(player, ATTR_WALLS, 0) shr bit) and 1 == 1

        /** Every per-player varbit the quest's objects and people switch on, rebuilt from the stage and saved progress. */
        fun syncVarbits(player: Player) {
            val stage = stage(player)
            val done = stage >= COMPLETE
            setVarbit(player, VARBIT, CONFIG[stage] ?: CONFIG.filterKeys { it <= stage }.maxByOrNull { it.key }!!.value)
            setVarbit(player, VB_BOAT, if (boatOut(player)) 2 else if (stage >= BOAT_FIXED) 1 else 0)
            setVarbit(player, VB_CHUTE, if (stage >= CHUTE_FIXED) 1 else 0)
            setVarbit(player, VB_SEA_BOAT, if (boatOut(player)) 1 else 0)
            setVarbit(player, VB_FLOORBOARDS, if (getAttribute(player, ATTR_FLOORBOARDS, false) || done) 1 else 0)
            setVarbit(player, VB_TRAPDOOR, when {
                getAttribute(player, ATTR_RUG, false) -> 2
                getAttribute(player, ATTR_PRESSED, false) -> 1
                else -> 0
            })
            setVarbit(player, VB_BUSH, if (stage in SEARCH_BUSH until AMBUSHED) 1 else 0)
            setVarbit(player, VB_SAFALAAN, when {
                stage in SEE_SAFALAAN until NORTH_SKETCHED -> 1   // waits on the south wall until the first sketch
                stage >= NORTH_SKETCHED -> 2                      // then back in the hideout
                else -> 0
            })
            setVarbit(player, VB_SARIUS, if (stage == KNOCKED_OUT) 1 else 0)
            setVarbit(player, VB_TAPESTRY, if (getAttribute(player, ATTR_TAPESTRY, false) || done) 1 else 0)
            setVarbit(player, VB_PORTRAIT, getAttribute(player, ATTR_PORTRAIT, if (done) 2 else 0))
            setVarbit(player, VB_STATUE, if (stage >= STATUE_KEYED) 1 else 0)
            setVarbit(player, VB_TABLE, getAttribute(player, ATTR_TABLE, 0))
            setVarbit(player, VB_LADDER_TOP, getAttribute(player, ATTR_LADDER_TOP, 0))
            setVarbit(player, VB_WALL_4, if (wallBit(player, 0)) 2 else 0)
            setVarbit(player, VB_WALL_6, if (wallBit(player, 1)) 2 else 0)
            setVarbit(player, VB_WALL_24, if (wallBit(player, 2)) 2 else 0)
            setVarbit(player, VB_LOCKED_DOOR, if (getAttribute(player, ATTR_DOOR, false)) 1 else 0)
            setVarbit(player, VB_CART, getAttribute(player, ATTR_CART, 0).coerceIn(0, 15))
            setVarbit(player, VB_RUNECASE, if (getAttribute(player, ATTR_RUNECASE, false)) 1 else 0)
        }
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun updateVarps(player: Player) = syncVarbits(player)

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Veliaf Hurtz?? in the", ln++)
            line(player, "!!Myreque?? hideout beneath the pub in !!Burgh de Rott??.", ln++)
            ln++
            line(player, "To start this quest I need to have completed:", ln++)
            line(player, "!!In Aid of the Myreque??", ln++, isQuestComplete(player, Quests.IN_AID_OF_THE_MYREQUE))
            line(player, "I also need:", ln++)
            for ((skill, level) in REQUIRED_SKILLS) {
                line(player, "!!Level $level ${Skills.SKILL_NAME[skill]}??", ln++, getStatLevel(player, skill) >= level)
            }
            line(player, "and to be able to survive a few hits from a !!level 169?? vampyre.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Veliaf Hurtz asked me to find a way into the Sanguinesti", ln++, at > ARRIVED)
        line(player, "region and contact the Myreque there.", ln++, at > ARRIVED)
        when {
            at == STARTED -> {
                line(player, "There is a broken !!boat?? in the boathouse south-east of", ln++)
                line(player, "!!Burgh de Rott??. I need !!planks??, !!nails?? and a !!hammer?? to mend it.", ln++)
            }
            at == BOAT_FIXED -> line(player, "I mended the boat. The !!chute?? to the sea needs mending too.", ln++)
            at == CHUTE_FIXED -> line(player, "Both are mended. I should !!push?? the boat out and !!board?? it.", ln++)
            at == ARRIVED -> {
                line(player, "The boat took me to the foot of !!Meiyerditch's?? wall. I should", ln++)
                line(player, "find a way down into the city and ask the !!citizens??.", ln++)
            }
        }
        if (at > ARRIVED) line(player, "I found my way into Meiyerditch.", ln++, true)
        if (at in IN_CITY until KNOW_RAL) line(player, "I should quietly ask the !!citizens?? about the !!Myreque??.", ln++)
        if (at == KNOW_RAL) {
            line(player, "A citizen told me to talk to !!Old Man Ral?? in the centre of", ln++)
            line(player, "!!sector one??. He likes to be called the !!sage of Sanguinesti??.", ln++)
        }
        if (at > KNOW_RAL) line(player, "Old Man Ral told me the Myreque are in sector three.", ln++, true)
        if (at in FOLLOW_SYMBOLS until IN_HIDEOUT) {
            line(player, "I need to follow the !!sickle symbols?? across the rooftops to", ln++)
            line(player, "!!sector three??. A !!knife?? may be useful on the way.", ln++)
        }
        if (at == IN_HIDEOUT) line(player, "I found the hideout. I should talk to !!Vertida?? in the north room.", ln++)
        if (at >= GOT_MESSAGE) line(player, "Vertida Sefalatis gave me a message for Veliaf.", ln++, at > GOT_MESSAGE)
        if (at == GOT_MESSAGE) line(player, "I should take it to !!Veliaf?? in !!Burgh de Rott??.", ln++)
        if (at >= SEE_DREZEL) {
            line(player, "Veliaf sent me to Drezel at Paterdomus, then to King Roald.", ln++, at > SEE_DREZEL)
        }
        if (at == SEE_DREZEL) line(player, "I should talk to !!Drezel?? beneath the temple of !!Paterdomus??.", ln++)
        if (at == SEARCH_BUSH) {
            line(player, "Drezel heard strange noises in front of the temple. I should", ln++)
            line(player, "search the area !!west of the temple steps??.", ln++)
        }
        if (at >= AMBUSHED) line(player, "I was knocked out by beasts, werewolves I think.", ln++, at > AMBUSHED)
        if (at == AMBUSHED) line(player, "I should tell !!Drezel?? what happened.", ln++)
        if (at == SEE_ROALD) line(player, "Drezel gave me runes. I must warn !!King Roald?? in !!Varrock??.", ln++)
        if (at >= ROALD_SPOKEN) line(player, "King Roald will not send troops into Morytania.", ln++, at > ROALD_SPOKEN)
        if (at == ROALD_SPOKEN) line(player, "I should report back to !!Veliaf?? in !!Burgh de Rott??.", ln++)
        if (at == INFORM_SANGUINESTI) line(player, "I must take the news to !!Vertida?? in the !!Meiyerditch?? hideout.", ln++)
        if (at in SEE_SAFALAAN until SKETCHING) {
            line(player, "!!Safalaan?? is on the walls of !!Castle Drakan??. The way is under", ln++)
            line(player, "the wall: search the !!rocks?? south-east of the !!barricade??.", ln++)
        }
        if (at >= SKETCHING) line(player, "Safalaan asked me to sketch Castle Drakan.", ln++, at >= SARIUS_SPOKE && !needsSketches(player))
        when (at) {
            SKETCHING -> line(player, "I need a sketch from the !!sickle marker?? on the !!north?? wall first.", ln++)
            NORTH_SKETCHED -> line(player, "Next the !!west?? side of the castle.", ln++)
            WEST_SKETCHED, VANSTROM -> line(player, "Finally the !!south?? side, where Safalaan stood.", ln++)
            KNOCKED_OUT -> line(player, "Vanstrom beat me down. A woman, !!Sarius Guile??, stands over me.", ln++)
        }
        if (at >= SARIUS_SPOKE) {
            line(player, "Sarius Guile saved me and left a message for Safalaan", ln++, at > SARIUS_SPOKE)
            line(player, "'behind tiles where smoke is carried away from the depiction", ln++, at > SKETCHES_GIVEN)
            line(player, "of statuesque evil'.", ln++, at > SKETCHES_GIVEN)
        }
        if (at in SARIUS_SPOKE until SKETCHES_GIVEN) line(player, "I should take all !!three sketches?? to !!Safalaan?? in the hideout.", ln++)
        if (at == SKETCHES_GIVEN) line(player, "I should find that message and show it to !!Safalaan??.", ln++)
        if (at in MESSAGE_SHOWN until GOT_BOOK) {
            line(player, "The message tells of a !!laboratory?? somewhere in Meiyerditch.", ln++, at > MESSAGE_SHOWN)
            if (at >= STATUE_KEYED) line(player, "The statue behind the tapestry opened the way.", ln++, at > STATUE_KEYED)
            if (at == MESSAGE_SHOWN) line(player, "I should look for it near the !!eastern city wall??.", ln++)
            if (at >= STATUE_KEYED) line(player, "I should search the !!laboratory?? for anything of use.", ln++)
        }
        if (at == GOT_BOOK) line(player, "I found a book on !!Haemalchemy??. !!Safalaan?? should see it.", ln++)
        if (at == SEALED_MESSAGE) line(player, "Safalaan gave me a !!sealed message?? for !!Veliaf??.", ln++)
        if (at >= COMPLETE) {
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    private fun needsSketches(player: Player) = !getAttribute(player, ATTR_SKETCHES_GIVEN, false) && stage(player) < SKETCHES_GIVEN

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        content.minigame.templetrekking.TrekLogin().login(player) // academy: Temple Trekking's people show at once
        setInterfaceText(player, "You have completed The Darkness of Hallowvale!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, HAEMALCHEMY, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "7,000 Agility XP", ln++)
        drawReward(player, "6,000 Thieving XP", ln++)
        drawReward(player, "2,000 Construction XP", ln++)
        drawReward(player, "A Tome of Experience (3 x 2,000 XP)", ln++)
        drawReward(player, "Shortcuts through Meiyerditch", ln++)
        rewardXP(player, Skills.AGILITY, 7000.0)
        rewardXP(player, Skills.THIEVING, 6000.0)
        rewardXP(player, Skills.CONSTRUCTION, 2000.0)
        if (!addItem(player, TOME_3)) {
            setAttribute(player, ATTR_TOME_OWED, true)
            sendMessage(player, "You have no room for the tome of experience. Veliaf will keep it for you.")
        }
        syncVarbits(player)
    }

    /** What Veliaf asks before he offers the quest; asking hasRequirement for the quest itself would ask whether it is already complete. */
    override fun hasRequirements(player: Player) =
        core.game.requirement.QuestRequirements.HALLOWVALE.requirements.all { it.evaluate(player).first }

    override fun newInstance(`object`: Any?): Quest = this
}

/** 2009's requirements: In Aid of the Myreque and these levels (the journal lists them; Requirement.kt checks them). */
val REQUIRED_SKILLS = listOf(Skills.CONSTRUCTION to 5, Skills.MINING to 20, Skills.THIEVING to 22, Skills.AGILITY to 26,
    Skills.CRAFTING to 32, Skills.MAGIC to 33, Skills.STRENGTH to 40)
