package content.quest

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Spawn tiles** were taken from OSRS (mejrs) by name: nest Nickolaus 2006,4959,3 and all hub and eyrie eagles
 *   and the boulder. The OSRS NPC ids differ, so I mapped them to 530 ids:
 *   - 5133 is the guard (cache op Walk-past).
 *   - 5130/5131/5132 are the perched desert/jungle/polar eagles. 5121-5123 are their size-5 flying models and are
 *     unused.
 *   - 5134 wraps the hub's desert eagle (shown at 40).
 * - **Eyries:** every inside and landing tile is a guess from the exit objects' placements. The desert's way in is
 *   cave 19425 at 3405,3159,0, where OSRS has it, and the handholds' west end the nearest tile of the hunting ground.
 * - **Bronze pedestal:** I placed 19980 at 1974,4915,2 (the OSRS helper's tile). The map has no pedestal.
 * - **Animations:** lever 2140, pickup 832 and climb 828/740 are guesses.
 *   5210/5211/5293/5296/5297/5299/5300/5309/5311/1773/5175/5281 are gameval names, assumed equal in 530.
 * - **Gold puzzle state model:** a step counter over the OSRS guide's numbered solution. The helper's bird varbits
 *   are set per feed. Lever states are free toggles; a feed works only at the solution's next feeder with the right
 *   levers.
 * - The cave's landing tiles are in the tile comments on their constants.
 */

/**
 * Eagles' Peak (2007): Charlie at Ardougne Zoo lost a northern ferret, and the huntsman Nickolaus who went west of
 * the Gnome Stronghold to catch another has not come back. A metal feather in his camp opens the peak; inside, a
 * giant eagle has him in its nest. Asyff in Varrock makes two eagle costumes from the nest's feathers; a bronze, a
 * silver and a golden feather from three puzzle caves open the stone door to the nest; back at camp Nickolaus shows
 * how a box trap takes a ferret, and Charlie gets his attraction.
 *
 * Built by the content README's method, with no 2004 script (2007 content). Dialogue is the OSRS transcript's, word for word;
 * the step order and sub-states are the OSRS quest helper's; every varbit, object and NPC morph is the 530 cache's own
 * (varp 934 and 935, varbits 2780 and 3087-3113, named by RuneLite's gameval): the stage is the quest varbit 2780's
 * value (5 to 35, 40 complete in the client's quest list), so the helper's steps key on it unchanged. 2009 differs
 * from OSRS in one place the cache shows: the giant kebbit in the silver feather's cave has Attack, not Threaten, and
 * is fought (the 2009 walkthrough).
 */
@Initializable
class EaglesPeak : Quest(Quests.EAGLES_PEAK, 51, 50, 2, VARP, VARBIT, 0, STARTED, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 934
        const val VARBIT = 2780
        const val VARBIT_COMPLETE = 40

        const val STARTED = 5           // Charlie: find Nickolaus west of the Gnome Stronghold
        const val FOUND_FEATHER = 10    // the bird book's metal feather
        const val OPENED_PEAK = 15      // the feather opened the rocky outcrop: the dungeon, the nest, the costumes
        const val DOOR_OPEN = 20        // bronze, silver and golden feathers in the stone door
        const val NICK_DISGUISED = 25   // Nickolaus has his costume and meets you at the camp
        const val LESSON = 30           // Nickolaus is showing you the box trap
        const val HAS_FERRET = 35       // a ferret for Charlie
        const val COMPLETE = 100

        // The cache's own sub-state varbits (RuneLite gameval names in brackets)
        const val VB_DESERT_UNBLOCKED = 3088 // EAGLEPEAK_UNBLOCKED_DESERT
        const val VB_GOLD_ALL = 3089    // EAGLEPEAK_PUZZLE1_RESET: bits of every gate and bird below
        val VB_GATE = intArrayOf(3090, 3091, 3092, 3093)        // the levers 19946..19949
        val VB_BIRD = intArrayOf(3094, 3095, 3096, 3097, 3098)  // MECHBIRD1..5
        const val VB_TRACKING = 3099    // 1 pedestal, 2 first rocks, 3 second rocks, 4 kebbit out, 5 kebbit beaten, 6 feather in the door
        val VB_WINCH = intArrayOf(3101, 3102, 3103, 3104)       // WINCH1..4 (objects 19976..19979)
        const val VB_NET_TRAP = 3105    // 1 while the net holds the bronze pedestal up
        const val VB_DOOR = 3106        // EAGLEDOOR_STATUS: 1 golden, 2 silver, 4 bronze feather in place
        const val VB_JUNGLE_VINE = 3109 // 0 none, 1 planted, 2 growing, 3 tall
        const val VB_NICK_CHAT = 3110   // 1 met across the chasm, 3 asked for the disguise, 4 Asyff asked, 5 costumes made
        const val VB_ENTERED_GOLD = 3111
        const val VB_ENTERED_SILVER = 3112
        const val VB_ENTERED_BRONZE = 3113

        const val ATTR_GOLD_STEP = "/save:eaglespeak:gold-step"
        const val ATTR_VINE_PLANTED = "/save:eaglespeak:vine-planted"

        // Items (530 ids; the OSRS ids of the quest items are the same)
        const val ROPE = 954
        const val YELLOW_DYE = 1765
        const val SWAMP_TAR = 1939
        const val COINS = 995
        const val BOX_TRAP = 10008
        const val FERRET = 10092
        const val EAGLE_FEATHER = 10167
        const val EAGLE_CAPE = 10171
        const val FAKE_BEAK = 10172
        const val BIRD_BOOK = 10173
        const val METAL_FEATHER = 10174
        const val GOLDEN_FEATHER = 10175
        const val SILVER_FEATHER = 10176
        const val BRONZE_FEATHER = 10177
        const val BIRD_SEED = 10178
        const val FEATHERED_JOURNAL = 10179

        // NPCs
        const val CHARLIE = 5138
        const val ASYFF = 554
        const val NICK_NEST = 5124      // wrapper: 15 shout-to (5127), 20 talk-to (5128), 25 disguised (5129)
        const val NICK_CAMP = 5125      // wrapper: shown at 0 and from 25
        const val NICK_SHOUT = 5127
        const val NICK = 5128
        const val NICK_DISGUISE = 5129
        const val EAGLE_GUARD = 5133
        const val DESERT_EAGLE = 5130
        const val JUNGLE_EAGLE = 5131
        const val POLAR_EAGLE = 5132
        const val DESERT_EAGLE_HUB = 5134 // wrapper: the hub's desert eagle, shown at 40
        const val KEBBIT = 5137
        const val BOULDER = 5140
        const val FERRET_NPC = 5081

        const val MUSIC_WHERE_EAGLES_LAIR = 620

        fun stage(player: Player) = getQuestStage(player, Quests.EAGLES_PEAK)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.EAGLES_PEAK, stage) }
        fun vb(player: Player, id: Int) = getVarbit(player, id)
        fun setVb(player: Player, id: Int, value: Int) = setVarbit(player, id, value, true)
        fun disguised(player: Player) = inEquipment(player, EAGLE_CAPE) && inEquipment(player, FAKE_BEAK)
        fun has(player: Player, item: Int) = inInventory(player, item) || inEquipment(player, item) || inBank(player, item)
        fun doorFeathers(player: Player) = vb(player, VB_DOOR)

        /** The eagle transport: done the quest. */
        fun transportUnlocked(player: Player) = hasRequirement(player, Quests.EAGLES_PEAK, false)

        /**
         * Box traps (and so ferrets, chinchompas and the rest) are the quest's unlock. From Nickolaus' lesson on, so a
         * player who loses the zoo's ferret can catch another.
         */
        fun boxTrapsAllowed(player: Player) = stage(player) >= LESSON || hasRequirement(player, Quests.EAGLES_PEAK, false)

        // ---- The golden feather's cave (puzzle 1) --------------------------------------------------------------
        /** One feed of the solution: the feeder, the levers that must be down (bit i = lever 19946+i) and the bird it moves. */
        class GoldStep(val feeder: Int, val x: Int, val y: Int, val levers: Int, val bird: Int)

        /**
         * The solution as the OSRS guide's numbered map gives it (lever 1943,4911 down; feed 1966,4890 and 1962,4894;
         * lever 1978,4891 down; lever 1943,4911 up; feed 1947,4898; lever 1935,4902 down; feed 1945,4915; lever 1925,4915
         * down; feed 1935,4897 and 1947,4898 again) with the helper's bird varbits for each feed.
         */
        val GOLD = listOf(
            GoldStep(19939, 1966, 4890, 0b0100, 4), // MECHBIRD5
            GoldStep(19938, 1962, 4894, 0b0100, 3), // MECHBIRD4
            GoldStep(19937, 1947, 4898, 0b1000, 1), // MECHBIRD2
            GoldStep(19936, 1945, 4915, 0b1001, 0), // MECHBIRD1
            GoldStep(19941, 1935, 4897, 0b1011, 2), // MECHBIRD3
            GoldStep(19937, 1947, 4898, 0b1011, -1), // the last stone eagle leaves the pedestal's corridor
        )
        val LEVERS = intArrayOf(19946, 19947, 19948, 19949)
        val LEVER_TILES = arrayOf(intArrayOf(1935, 4902), intArrayOf(1925, 4915), intArrayOf(1943, 4911), intArrayOf(1978, 4891))
        val FEEDERS = intArrayOf(19936, 19937, 19938, 19939, 19940, 19941, 19942, 19943, 19944)

        fun goldStep(player: Player) = getAttribute(player, ATTR_GOLD_STEP, 0)
        fun leverMask(player: Player) = VB_GATE.indices.fold(0) { m, i -> if (vb(player, VB_GATE[i]) == 1) m or (1 shl i) else m }
        fun goldSolved(player: Player) = goldStep(player) >= GOLD.size

        fun setGoldStep(player: Player, step: Int) {
            setAttribute(player, ATTR_GOLD_STEP, step)
            for (i in VB_BIRD.indices) setVb(player, VB_BIRD[i], if (GOLD.take(step).any { it.bird == i }) 1 else 0)
        }

        fun resetGold(player: Player) {
            setVb(player, VB_GOLD_ALL, 0)
            setGoldStep(player, 0)
        }

        // ---- The bronze feather's cave (puzzle 3) --------------------------------------------------------------
        fun winchesDone(player: Player) = VB_WINCH.all { vb(player, it) == 1 }
        fun bronzeSolved(player: Player) = winchesDone(player) && vb(player, VB_NET_TRAP) == 0

        /**
         * The next clicks of the three feather puzzles and the stone door for this player, for quest_helper's
         * `clicks` (the server knows every answer: the four winches, the trail's two rocks, the feeders and levers in
         * order, the feathers into the door). Each is an object with its tile, and the option or the item to use on it.
         */
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            val st = stage(player)
            if (st != OPENED_PEAK) return null
            val out = ArrayList<Map<String, Any>>()
            fun click(obj: Int, x: Int, y: Int, z: Int, option: String? = null, use: Int? = null) {
                val m = linkedMapOf<String, Any>("object" to obj, "x" to x, "y" to y, "z" to z)
                if (option != null) m["option"] = option
                if (use != null) m["use"] = use
                out.add(m)
            }
            val door = doorFeathers(player)
            // bronze: reach for the feather, wind the four winches, take it
            if (door and 4 == 0 && !inInventory(player, BRONZE_FEATHER)) {
                if (vb(player, VB_NET_TRAP) == 0 && !winchesDone(player)) click(19980, 1974, 4915, 2, "Take-from")
                else if (!winchesDone(player)) {
                    val tiles = arrayOf(intArrayOf(1970, 4919), intArrayOf(1978, 4919), intArrayOf(1970, 4910), intArrayOf(1978, 4910))
                    VB_WINCH.indices.filter { vb(player, VB_WINCH[it]) == 0 }.forEach { click(19976 + it, tiles[it][0], tiles[it][1], 2, "Operate") }
                } else click(19980, 1974, 4915, 2, "Take-from")
                return out
            }
            // silver: the pedestal, the two rocks of the trail, the opening, the kebbit, the opening again
            if (door and 2 == 0 && !inInventory(player, SILVER_FEATHER)) {
                when (vb(player, VB_TRACKING)) {
                    0 -> click(19974, 1947, 4873, 2, "Inspect")
                    1 -> click(19969, 1961, 4875, 2, "Inspect")
                    2 -> click(19970, 1967, 4879, 2, "Inspect")
                    3, 4 -> click(36713, 1971, 4886, 2, "Inspect")
                    else -> click(36713, 1971, 4886, 2, "Inspect")
                }
                return out
            }
            // gold: six handfuls of seed, then levers and feeders in the solution's order
            if (door and 1 == 0 && !inInventory(player, GOLDEN_FEATHER)) {
                val step = goldStep(player)
                if (step >= GOLD.size) { click(19950, 1928, 4907, 2, "Take-from"); return out }
                val need = GOLD.size - step
                if (amountInInventory(player, BIRD_SEED) < need) { click(19919, 1958, 4906, 2, "Take-from"); return out }
                val want = GOLD[step].levers
                val have = leverMask(player)
                for (i in LEVERS.indices) {
                    val bit = 1 shl i
                    if (want and bit != have and bit) click(LEVERS[i], LEVER_TILES[i][0], LEVER_TILES[i][1], 2, if (want and bit != 0) "Pull-down" else "Push-up")
                }
                if (out.isEmpty()) click(GOLD[step].feeder, GOLD[step].x, GOLD[step].y, 2, use = BIRD_SEED)
                return out
            }
            // the door: each feather still in the pack goes into the engraving
            for (f in intArrayOf(BRONZE_FEATHER, SILVER_FEATHER, GOLDEN_FEATHER)) if (inInventory(player, f)) click(19991, 2003, 4948, 3, use = f)
            return out.ifEmpty { null }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val st = stage(player)
        if (st == 0) {
            line(player, "I can start this quest by speaking to !!Charlie??, one of the", ln++)
            line(player, "keepers at !!Ardougne Zoo??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "Level 27 Hunter", ln++, getStatLevel(player, Skills.HUNTER) >= 27)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Charlie the zookeeper asked me to find the huntsman Nickolaus,", ln++, st > STARTED)
        line(player, "who went to catch a northern ferret for the zoo.", ln++, st > STARTED)
        if (st == STARTED) {
            line(player, "He is most likely camping somewhere to the !!west of the??", ln++)
            line(player, "!!Gnome Stronghold??.", ln++)
        }
        ln++
        if (st >= FOUND_FEATHER) line(player, "I found a metal feather in a book at Nickolaus' camp.", ln++, st > FOUND_FEATHER)
        if (st == FOUND_FEATHER) {
            line(player, "There must be somewhere on !!Eagles' Peak?? it fits.", ln++)
        }
        if (st >= OPENED_PEAK) {
            ln++
            line(player, "The feather opened a tunnel into the mountain.", ln++, st > OPENED_PEAK)
        }
        if (st == OPENED_PEAK) {
            val chat = vb(player, VB_NICK_CHAT)
            if (chat == 0) line(player, "I should look for !!Nickolaus?? inside !!Eagles' Peak??.", ln++)
            if (chat in 1..2) line(player, "!!Nickolaus?? is in a giant eagle's nest. I should talk to him.", ln++)
            if (chat >= 3) {
                line(player, "Nickolaus is stuck in a giant eagle's nest. He wants a", ln++, chat >= 5)
                line(player, "disguise, one for each of us, from the !!fancy dress shop??", ln++, chat >= 5)
                line(player, "!!in Varrock??.", ln++, chat >= 5)
            }
            if (chat == 4) {
                line(player, "!!Asyff?? needs !!10 eagle feathers??, !!swamp tar?? and !!yellow dye??,", ln++)
                line(player, "and 50 coins, to make the costumes.", ln++)
            }
            if (chat >= 5) {
                line(player, "Asyff made two eagle costumes.", ln++, true)
                val door = doorFeathers(player)
                line(player, "The !!stone door?? to the nest needs three feathers:", ln++)
                line(player, "!!a bronze feather??", ln++, door and 4 != 0)
                line(player, "!!a silver feather??", ln++, door and 2 != 0)
                line(player, "!!a golden feather??", ln++, door and 1 != 0)
            }
        }
        if (st == DOOR_OPEN) {
            line(player, "The stone door is open. I should take !!Nickolaus?? his costume,", ln++)
            line(player, "wearing mine to get past the !!eagle??.", ln++)
        }
        if (st >= NICK_DISGUISED) {
            ln++
            line(player, "I gave Nickolaus his disguise.", ln++, st > NICK_DISGUISED)
        }
        if (st == NICK_DISGUISED || st == LESSON) line(player, "He will meet me back at his !!camp??.", ln++)
        if (st >= HAS_FERRET) {
            line(player, "Nickolaus showed me how to catch a ferret in a box trap.", ln++, st > HAS_FERRET)
        }
        if (st == HAS_FERRET) {
            if (inInventory(player, FERRET)) line(player, "I should take the !!ferret?? to !!Charlie?? at !!Ardougne Zoo??.", ln++)
            else line(player, "I need a !!ferret?? for Charlie: a !!box trap?? near the camp will catch one.", ln++)
        }
        if (st >= COMPLETE) {
            line(player, "Charlie has his ferret.", ln++, true)
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Eagles' Peak!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, FERRET, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "2,500 Hunter XP", ln++)
        drawReward(player, "Box trapping, and ferrets", ln++)
        drawReward(player, "The eagle transport system", ln++)
        drawReward(player, "A box trap", ln++)
        rewardXP(player, Skills.HUNTER, 2500.0)
        addItemOrDrop(player, BOX_TRAP)
        player.musicPlayer.unlock(MUSIC_WHERE_EAGLES_LAIR)
    }

    /** Quest.start would set stage 10; this quest's stages are the varbit's values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
        updateVarps(player)
    }

    override fun hasRequirements(player: Player) = getStatLevel(player, Skills.HUNTER) >= 27

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val st = stage(player)
        setVarbit(player, VARBIT, if (st >= COMPLETE) VARBIT_COMPLETE else st, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
