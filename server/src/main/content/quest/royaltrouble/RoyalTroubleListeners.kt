package content.quest.royaltrouble

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.royaltrouble.RoyalTrouble.Companion.ATTR_FIRES
import content.quest.royaltrouble.RoyalTrouble.Companion.DIARIES
import content.quest.royaltrouble.RoyalTrouble.Companion.E_BOX
import content.quest.royaltrouble.RoyalTrouble.Companion.LIFT_UP
import content.quest.royaltrouble.RoyalTrouble.Companion.LIFT_WORKING
import content.quest.royaltrouble.RoyalTrouble.Companion.M_DIARY
import content.quest.royaltrouble.RoyalTrouble.Companion.M_DONAL
import content.quest.royaltrouble.RoyalTrouble.Companion.M_DUNGEON
import content.quest.royaltrouble.RoyalTrouble.Companion.M_KIDS
import content.quest.royaltrouble.RoyalTrouble.Companion.M_KIDS_SEEN
import content.quest.royaltrouble.RoyalTrouble.Companion.M_KILLED
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_COAL
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_KIDS_SCENE
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_LIFT
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_MISC
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_NOTICED_FIRE
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_PAGES
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_PROP
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_READ_1
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_ROPE
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Royal Trouble's objects and items: the dungeon ladder and its guard, the crack Donal's prop holds open, the AMCE
 * lift (pulley beams, rope, platform beam, engine and five coal, in the cache's lift varbit 2146), the tunnel, the
 * ropeswing over the water (varbit 2147), the slippery rocks a plank crosses, the five fires and Armod's diary, the
 * crevice into the teenagers' cave, the sea snake's lair ([RoyalTroubleLair]) and the rope up to Etceteria. Messages
 * are the OSRS transcript's word for word (archive/online/osrs/transcripts-quests/Transcript_Royal Trouble.wikitext);
 * the diary, manual and letter texts are the OSRS wiki's item transcripts (archive/online/osrs/transcripts-items-royal).
 */
class RoyalTroubleListeners : InteractionListener {
    companion object {
        /** Set by the dungeon guard once he has read the King's scroll. */
        const val ATTR_GUARD_OK = "/save:royal:guard-ok"
        /** Set while a plank carries the player over the wet rocks, so they do not slip. */
        const val ATTR_PLANKING = "royal:planking"

        // Vargas, Ghrim and Sigrid talk through Throne of Miscellania (ThroneListeners), which asks RoyalTrouble.answer first
        val TALKERS = intArrayOf(RoyalTroubleDialogues.BRAND,
            RoyalTroubleDialogues.ASTRID, NPCs.SAILOR_1385, NPCs.GUARD_3941, NPCs.GUARD_3942,
            NPCs.THORODIN_3936, NPCs.DONAL_3938, *RoyalTroubleDialogues.ETC_CITIZENS, // the Miscellania workers talk through ThroneListeners too
            *RoyalTroubleDialogues.TOWNSFOLK, *RoyalTroubleDialogues.KIDS)

        // objects (ids are this cache's, confirmed by tile in dump.json; names are the OSRS gameval's ROYAL_* set)
        const val LADDER_DOWN = 15116      // (2509, 3846), the castle courtyard
        const val LADDER_UP = 15115        // (2509, 10246)
        const val CRACK = 15186            // (2505, 10281): the crevice Donal's prop shores up
        const val CRACK_EXIT = 15187       // (2505, 10282)
        const val PICKAXE_ROCK = 15127     // (2506, 10279): "Take-axe"
        const val CRATE_BEAM = 15243
        const val CRATE_PULLEY = 15244
        const val CRATE_ROPE = 15245
        const val ENGINE_PLATFORM = 15238  // multiloc on varbit 2146: (2508, 10287)
        const val LIFT_PLATFORM = 15239    // multiloc on varbit 2146: (2508, 10288); 15225 "Use-lift" at 7
        const val SCAFFOLD = 15240         // multiloc on varbit 2146: (2508, 10286)
        const val SCAFFOLD_TOP = 15241     // the same scaffold's upper half, plane 1
        const val LIFT_TOP = 15237         // "Use-lift" at the top (multiloc 15242 at 9)
        const val LIFT_BOTTOM = 15225
        const val TUNNEL_IN = 15188        // (2511, 10287, 1)
        const val TUNNEL_OUT = 15189       // (2514, 10290, 0)
        const val ROPE_ROCK = 15252        // multiloc on varbit 2147: 15217 bare rock, 15216 ropeswing
        const val ROPESWING = 15216
        const val WET_ROCKS = 15213
        val FIRES = intArrayOf(15206, 15207, 15208, 15209, 15210)
        const val KIDS_CREVICE = 15194     // (2585, 10260)
        const val KIDS_CREVICE_OUT = 15195 // (2585, 10261)
        const val LAIR_IN = 15196          // (2617, 10272)
        const val LAIR_OUT = 15197         // (2617, 10273)
        const val LIGHT_EXIT = 15191       // multiloc 15193 on varbit 2141: the rope up, from 120
        const val HOLE = 15202             // multiloc 15203 on varbit 2141 at (2620, 3865): the hole with a rope, from 120

        const val PULLEY_BEAM = Items.PULLEY_BEAM_7969
        const val LONG_PULLEY_BEAM = Items.LONG_PULLEY_BEAM_7970
        const val LONGER_PULLEY_BEAM = Items.LONGER_PULLEY_BEAM_7971
        const val BEAM = Items.BEAM_7973
        const val ENGINE = Items.ENGINE_7967
        const val MANUAL = Items.LIFT_MANUAL_7972
        val LIFT_ITEMS = intArrayOf(PULLEY_BEAM, LONG_PULLEY_BEAM, LONGER_PULLEY_BEAM, BEAM, ENGINE, Items.ROPE_954, Items.COAL_453)
        val TUNNEL_TOO_BIG = intArrayOf(BEAM, PULLEY_BEAM, LONG_PULLEY_BEAM, LONGER_PULLEY_BEAM)

        // tiles: arrivals are guessed beside each object (the cache gives the object's tile, not where its user lands)
        val DUNGEON_ARRIVAL = Location(2509, 10245, 0)
        val SURFACE_LADDER = Location(2509, 3847, 0)
        val INSIDE_CRACK = Location(2505, 10283, 0)
        val OUTSIDE_CRACK = Location(2505, 10280, 0)
        val LIFT_TOP_TILE = Location(2509, 10288, 1)
        val LIFT_BOTTOM_TILE = Location(2507, 10288, 0)
        val TUNNEL_EAST = Location(2515, 10292, 0) // 10290 sits walled in beside the tunnel; 10292 opens onto the cave east
        val TUNNEL_WEST = Location(2510, 10287, 1)
        val KIDS_SIDE = Location(2585, 10262, 0)
        val FIRE_SIDE = Location(2585, 10259, 0)
        val LAIR_MOUTH = Location(2617, 10271, 0)
        val UNDER_HOLE = Location(2618, 10266, 0)
        val ETCETERIA_HOLE = Location(2621, 3866, 0)

        val FIRST_FIRE = Location(2555, 10295, 0)

        /** Where the ropeswing at [rock] sets down a player swinging from [from]: the water runs 2540-2542 east of it. */
        fun swingTo(from: Location, rock: Location): Location =
            Location(if (from.x <= rock.x) rock.x + 4 else rock.x - 1, from.y, 0)
        /** The wide steam vents (15214): 9 damage a tick while stood on. The double vents (15215) cannot be walked on. */
        val VENTS = setOf(Location(2549, 10265, 0), Location(2551, 10268, 0), Location(2551, 10273, 0), Location(2555, 10266, 0), Location(2556, 10271, 0))
        val DOUBLE_VENTS = setOf(Location(2552, 10268, 0), Location(2552, 10273, 0), Location(2553, 10270, 0), Location(2554, 10267, 0), Location(2554, 10272, 0))
        /** The slippery rocks (15213): 8 damage every two ticks without a plank. */
        val ROCKS = setOf(Location(2548, 10288, 0), Location(2545, 10287, 0), Location(2542, 10287, 0), Location(2539, 10286, 0))
        /**
         * Where rocks fall from the cliffs (between the fourth and fifth fires, the 2009 guide says). The exact tiles are
         * not in any local source: this box is the stretch of path between those fires.
         */
        val ROCKFALL = ZoneBorders(2556, 10247, 2568, 10258, 0)

        private const val ATTR_VENT = "royal:on-vent"
        private const val ATTR_SLIP = "royal:on-rocks"

        fun inProgress(player: Player) = RoyalTrouble.stage(player) in RoyalTrouble.STARTED until RoyalTrouble.COMPLETE
        fun misc(player: Player) = RoyalTrouble.misc(player)

        /**
         * May go down the courtyard ladder: with the guard's leave during the quest, or the quest done.
         */
        fun mayEnterDungeon(player: Player) =
            RoyalTrouble.done(player) || misc(player) >= M_DUNGEON || getAttribute(player, ATTR_GUARD_OK, false)

        // ---- the diary ----

        private const val DIARY_HEADER = "Property of Armod Brundtson. Read at your peril! If you steal this book, my dad will beat you up!"
        /** Armod's entries by the page they are written on; a diary of n pages reads pages 1 to n. */
        fun diaryPage(player: Player, page: Int): List<String> {
            val kin = if (RoyalTrouble.partnerIsAstrid(player)) "daughter" else "son"
            return when (page) {
                1 -> listOf(DIARY_HEADER, "Year 3 of trials, day 20", "We're doing really badly at the trials. Beigarth broke his lyre for the fifth time, Hild got lost in the maze again, and Reinn and Signy were both sick all over Manni. When are we going to finish these trials and become adults? My father keeps telling me to improve, saying that I should try harder to become a proper Fremennik adult.")
                2 -> listOf("Year 4 of trials, day 144", "The trials aren't going well. I broke my arm while fighting a cow, and Beigarth almost fell into the furnace. Luckily, my father saved him and Signy from spilling molten iron all over the adults. Askeladden's already become an adult and keeps making fun of us. He really annoys me.",
                    "Year 5 of trials, day 78", "It's not fair! Father said that me and my friends might never pass our trials. They don't want us helping other people with their trials, either. And now he says we have to leave Rellekka! How can they exile us?")
                3 -> listOf("Year 5 of trials, day 89", "Signy said she heard about two island kingdoms that had been at war for hundreds of years. If we go there and make peace, will my father finally agree that we're true Fremennik adults?",
                    "Year 5 of trials, day 93", "Life's not fair! We got to the island kingdoms and they said that an adventurer had recently made peace, by promising to marry the $kin of the king! Why does this always happen to us? If we'd just been a little earlier, I could have married the king's $kin.")
                4 -> listOf("Year 5 of trials, day 95", "Beigarth says that just because they're at peace now doesn't mean they always will be. He says he has a plan.",
                    "Year 5 of trials, day 95", "Beigarth's plan is great! Now all we have to do is find the right armour, and a place in one of the caves. Father's going to be so impressed with me...")
                else -> listOf("Year 5 of trials, day 98", "The plan's worked! The kingdoms are at war again, and no-one knows we were those soldiers. All we need to do is make peace, and the council at home will be so impressed that they'll make us adults right away!",
                    "Year 5 of trials, day 99", "Why did it go so wrong? We were just about to get the goods back, but there are MONSTERS in there! I'm not going anywhere near that giant snake, and I think the others agree with me. We're cold and hungry and can't go back to the town, because we got drunk in the inn and then couldn't pay. It's so bad that we've had to burn bits of my diary to keep warm.",
                    "Someone, please help us...")
            }
        }

        val MANUAL_TEXT = listOf("Troubleshooting your AMCE Lift-In-A-Box", "'My lift doesn't work!'",
            "1. Have you added the pulleys? Make sure you have a long top beam with a pulley, and pulleys on the two crossbeams. We recommend AMCE Pulley- Beams-In-A-Box.",
            "2. Have you attached a rope? Wind one of your AMCE Ropes-In-A-Box through the pulleys.",
            "3. Is the platform broken? Repair it with one of your AMCE Beams-In-A-Box.",
            "4. Have you added the engine? The AMCE Lift-In-A-Box does not include an engine.",
            "5. Have you added coal to the engine? All compatible coal engines have a maximum load of five chunks of coal.",
            "(AMCE Lift-In-A-Box, Pulley-Beams-In-A-Box, Beams-In-A-Box and Ropes-In-A-Box are all registered trademarks of Ali Morrisane Commercial Enterprises (AMCE) Ltd.)")

        fun letterText(player: Player): List<String> {
            val he = if (player.isMale) "he" else "she"
            val him = if (player.isMale) "him" else "her"
            return listOf("Vargas, I'm sorry to tell you I won't be declaring war. Your Regent has uncovered a plot to make us distrust each other, and I'd rather have my own reasons to go to war than be tricked into it.",
                "Your Regent told me about the snake $he killed (you made a good choice of $him as ruler), and how our kingdoms are linked by caves. Perhaps we should be working on our dungeons together.",
                "And if you ever find someone to take that yeti curse off you, please let me know. You're a warmongering fool, but so am I. I think we'd be well suited to each other.")
        }

        /** Paragraphs wrapped to the fancy book's 26-character lines, eleven a page, a blank line between paragraphs. */
        fun pages(paragraphs: List<String>): Array<PageSet> {
            val lines = ArrayList<String>()
            for (para in paragraphs) {
                if (lines.isNotEmpty()) lines.add("")
                var current = ""
                for (word in para.split(" ")) {
                    if (current.isNotEmpty() && current.length + 1 + word.length > 26) { lines.add(current); current = word }
                    else current = if (current.isEmpty()) word else "$current $word"
                }
                if (current.isNotEmpty()) lines.add(current)
            }
            return lines.chunked(22).map { set ->
                PageSet(Page(*set.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray()),
                    Page(*set.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray()))
            }.toTypedArray()
        }

        fun openBook(player: Player, title: String, text: Array<PageSet>, onLast: (Player) -> Unit = {}) {
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { reader, page, _ ->
                BookInterface.pageSetup(reader, BookInterface.FANCY_BOOK_3_49, title, text)
                if (BookInterface.isLastPage(page, text.size)) onLast(reader)
                true
            }
        }

        fun readDiary(player: Player, pages: Int) {
            val text = pages((1..pages).flatMap { diaryPage(player, it) })
            val title = if (pages < 5) "Armod's Charred Diary" else "Armod's Burnt Diary"
            openBook(player, title, text) { reader ->
                RoyalTrouble.setVb(reader, VB_READ_1 + pages - 1, 1)
                if (pages == 5 && misc(reader) >= M_DONAL) RoyalTrouble.advance(reader, VB_MISC, M_DIARY)
            }
        }

        /** True once the five-page diary has been read to its end: the crevice to the teenagers opens. */
        fun diaryRead(player: Player) = RoyalTrouble.vb(player, VB_READ_1 + 4) == 1 || misc(player) >= M_DIARY

        fun firesSearched(player: Player) = getAttribute(player, ATTR_FIRES, 0)

        /** Replaces whatever diary the player carries with one of [pages] pages. */
        fun giveDiary(player: Player, pages: Int) {
            for (d in DIARIES) while (removeItem(player, d)) { }
            addItemOrDrop(player, DIARIES[pages - 1])
        }

        fun searchFire(player: Player, index: Int) {
            val mask = firesSearched(player)
            val bit = 1 shl index
            if (mask and bit != 0) {
                sendMessage(player, "You don't find any more diary pages in the embers.")
                // a lost diary comes back from the fire it was last added to
                if (RoyalTrouble.diaryPages(player) == 0 && !DIARIES.any { inBank(player, it) }) giveDiary(player, Integer.bitCount(mask))
                return
            }
            val pages = Integer.bitCount(mask) + 1
            setAttribute(player, ATTR_FIRES, mask or bit)
            RoyalTrouble.setVb(player, VB_PAGES, pages)
            animate(player, 827)
            if (pages == 1) {
                sendMessage(player, "You find a burnt diary with one page in the embers.")
            } else {
                sendMessage(player, "You find some diary pages in the embers.")
                sendMessage(player, "You add them to the diary you have.")
            }
            giveDiary(player, pages)
        }

        // ---- the hazards ----

        fun startVent(player: Player) {
            if (getAttribute(player, ATTR_VENT, false)) return
            setAttribute(player, ATTR_VENT, true)
            GameWorld.Pulser.submit(object : Pulse(1, player) {
                override fun pulse(): Boolean {
                    if (!player.isActive || player.location !in VENTS) { removeAttribute(player, ATTR_VENT); return true }
                    player.graphics(Graphics(671))
                    animate(player, 4028, true)
                    sendMessage(player, "As you walk over a steam vent, a plume of steam shoots up and hits you!")
                    impact(player, 9)
                    return false
                }
            })
        }

        fun startSlip(player: Player) {
            if (getAttribute(player, ATTR_SLIP, false) || getAttribute(player, ATTR_PLANKING, false)) return
            setAttribute(player, ATTR_SLIP, true)
            GameWorld.Pulser.submit(object : Pulse(2, player) {
                init { slip() }
                fun slip() {
                    animate(player, 4030, true)
                    sendMessage(player, "You slip and fall on the wet rocks.")
                    impact(player, 8)
                }
                override fun pulse(): Boolean {
                    if (!player.isActive || player.location !in ROCKS || getAttribute(player, ATTR_PLANKING, false)) { removeAttribute(player, ATTR_SLIP); return true }
                    slip()
                    return false
                }
            })
        }

        fun rockfall(player: Player) {
            val dir = RandomFunction.random(4)
            // the rock-fall spotanims and their animations, north, east, south, west (OSRS gameval ROYAL_ROCK_FALL_*)
            player.graphics(Graphics(intArrayOf(672, 673, 674, 675)[dir]))
            sendMessage(player, "Rocks tumble from the cave walls as you walk under them!")
            impact(player, RandomFunction.random(1, 8))
        }

        fun dungeonStep(player: Player, to: Location) {
            if (to in VENTS) startVent(player)
            if (to in ROCKS) startSlip(player)
            if (ROCKFALL.insideBorder(to) && RandomFunction.random(4) == 0) rockfall(player)
            if (RoyalTrouble.vb(player, VB_NOTICED_FIRE) == 0 && inProgress(player) && misc(player) >= M_DONAL &&
                to.withinDistance(FIRST_FIRE, 7)) {
                RoyalTrouble.setVb(player, VB_NOTICED_FIRE, 1)
                sendPlayerDialogue(player, "I can see the embers of a fire up ahead. Has someone else been in these caves?", FacialExpression.THINKING)
            }
        }

        /** The safe tiles of the vent cave and the rocks, for the planner (Collision.NEVER_WALKED). */
        fun safeTiles(x1: Int, y1: Int, x2: Int, y2: Int, hazards: Set<Location>): Set<Location> {
            val out = HashSet<Location>()
            for (x in x1..x2) for (y in y1..y2) { val l = Location(x, y, 0); if (l !in hazards) out.add(l) }
            return out
        }
        val VENT_SAFE: Set<Location> by lazy { safeTiles(2548, 10264, 2557, 10274, VENTS + DOUBLE_VENTS) }
        val ROCKS_SAFE: Set<Location> by lazy { safeTiles(2538, 10285, 2549, 10289, ROCKS) }
    }

    override fun defineListeners() {
        // ---- talk ----
        on(TALKERS, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (npc.id in RoyalTroubleDialogues.KIDS) {
                if (RoyalTroubleCutscenes.kidsTalk(player, npc)) return@on true
                player.dialogueInterpreter.open(npc.id, npc)
                return@on true
            }
            if (!RoyalTroubleDialogues.answer(player, npc)) player.dialogueInterpreter.open(npc.id, npc)
            return@on true
        }

        // ---- the courtyard ladder ----
        on(LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            if (!mayEnterDungeon(player)) {
                val guard = findLocalNPC(player, NPCs.GUARD_3941) ?: NPC(NPCs.GUARD_3941)
                if (RoyalTroubleDialogues.topic(player, NPCs.GUARD_3941) != null) RoyalTroubleDialogues.answer(player, guard)
                else sendNPCDialogue(player, NPCs.GUARD_3941, "Sorry, but nobody's allowed down there by order of the King.")
                return@on true
            }
            if (getAttribute(player, ATTR_GUARD_OK, false) || (inProgress(player) && misc(player) == RoyalTrouble.M_SCROLL)) {
                // the scroll is gone as soon as the regent goes down (the transcript's note)
                removeItem(player, Items.SCROLL_7968)
                removeAttribute(player, ATTR_GUARD_OK)
                if (inProgress(player)) RoyalTrouble.advance(player, VB_MISC, M_DUNGEON)
            }
            ClimbActionHandler.climb(player, Animation(827), DUNGEON_ARRIVAL)
            return@on true
        }
        on(LADDER_UP, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), SURFACE_LADDER)
            return@on true
        }

        // ---- Thorodin's rock of pickaxes ----
        on(PICKAXE_ROCK, IntType.SCENERY, "take-axe") { player, _ ->
            if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return@on true }
            animate(player, 832)
            addItemOrDrop(player, Items.BRONZE_PICKAXE_1265)
            sendMessage(player, "You take a pickaxe from the rocks.")
            return@on true
        }

        // ---- the crack and Donal's prop ----
        onUseWith(IntType.SCENERY, Items.MINING_PROP_7958, CRACK) { player, used, _ ->
            sendMessage(player, "You approach the crack in the wall...")
            lock(player, 2)
            animate(player, 832)
            runTask(player, 2) {
                if (removeItem(player, used.asItem())) {
                    RoyalTrouble.setVb(player, VB_PROP, 1)
                    sendMessage(player, "You wedge the prop in the wall to stop the rocks falling.")
                }
            }
            return@onUseWith true
        }
        on(CRACK, IntType.SCENERY, "squeeze-through") { player, _ ->
            if (RoyalTrouble.vb(player, VB_PROP) != 1 && !RoyalTrouble.done(player)) {
                sendPlayerDialogue(player, "It's not safe. I need to shore up the walls before I can go through.", FacialExpression.WORRIED)
                return@on true
            }
            squeeze(player, INSIDE_CRACK)
            return@on true
        }
        on(CRACK_EXIT, IntType.SCENERY, "squeeze-through") { player, _ -> squeeze(player, OUTSIDE_CRACK); return@on true }

        // ---- the lift ----
        on(CRATE_PULLEY, IntType.SCENERY, "take-pulley-beam") { player, _ -> crate(player, PULLEY_BEAM, "...and pull out a beam with a pulley on it."); return@on true }
        on(CRATE_BEAM, IntType.SCENERY, "take-beam") { player, _ -> crate(player, BEAM, "...and pull out a beam."); return@on true }
        on(CRATE_ROPE, IntType.SCENERY, "take-rope") { player, _ -> crate(player, Items.ROPE_954, "...and pull out a rope."); return@on true }

        onUseWith(IntType.ITEM, BEAM, PULLEY_BEAM) { player, used, with -> joinBeams(player, used, with, LONG_PULLEY_BEAM, "You attach the beams together to form a longer beam.") }
        onUseWith(IntType.ITEM, BEAM, LONG_PULLEY_BEAM) { player, used, with -> joinBeams(player, used, with, LONGER_PULLEY_BEAM, "You attach the beams together to form a very long beam.") }
        onUseWith(IntType.ITEM, Items.COAL_453, ENGINE) { player, used, _ -> addCoal(player, used.asItem().id) }

        onUseWith(IntType.SCENERY, LIFT_ITEMS, SCAFFOLD, SCAFFOLD_TOP, LIFT_PLATFORM, ENGINE_PLATFORM) { player, used, with ->
            useOnLift(player, used.asItem().id, with.asScenery())
        }
        on(LIFT_BOTTOM, IntType.SCENERY, "use-lift") { player, _ ->
            if (RoyalTrouble.vb(player, VB_LIFT) < LIFT_WORKING) return@on true
            ride(player, true)
            return@on true
        }
        on(LIFT_TOP, IntType.SCENERY, "use-lift") { player, _ -> ride(player, false); return@on true }
        on(MANUAL, IntType.ITEM, "read") { player, _ -> openBook(player, "Lift manual", pages(MANUAL_TEXT)); return@on true }

        // ---- the tunnel ----
        on(TUNNEL_IN, IntType.SCENERY, "enter") { player, _ ->
            if (TUNNEL_TOO_BIG.any { inInventory(player, it) }) {
                for (id in TUNNEL_TOO_BIG) while (removeItem(player, id)) { }
                sendMessage(player, "The planks with pulleys won't fit through the hole, so you throw them away.")
            }
            crawl(player, TUNNEL_EAST)
            return@on true
        }
        on(TUNNEL_OUT, IntType.SCENERY, "enter") { player, _ -> crawl(player, TUNNEL_WEST); return@on true }

        // ---- the ropeswing ----
        onUseWith(IntType.SCENERY, Items.ROPE_954, ROPE_ROCK, 15217) { player, used, _ ->
            if (RoyalTrouble.vb(player, VB_ROPE) == 1) return@onUseWith false
            if (!removeItem(player, used.asItem())) return@onUseWith false
            animate(player, 774)
            RoyalTrouble.setVb(player, VB_ROPE, 1)
            sendMessage(player, "You throw the rope up and lash it around the rock formation.")
            return@onUseWith true
        }
        on(ROPESWING, IntType.SCENERY, "swing-on") { player, node ->
            forceMove(player, player.location, swingTo(player.location, node.location), 0, 60, null, 751)
            return@on true
        }

        // ---- the slippery rocks ----
        on(WET_ROCKS, IntType.SCENERY, "look-at") { player, _ ->
            sendMessage(player, "The water's making the rocks too slippery to walk on.")
            sendMessage(player, "Maybe if you had a board or plank...")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.PLANK_960, WET_ROCKS) { player, _, with ->
            val rock = with.location
            val dest = if (player.location.x > rock.x) Location(rock.x - 1, rock.y, 0) else Location(rock.x + 1, rock.y, 0)
            sendMessage(player, "You place the board across the slippery rocks...")
            setAttribute(player, ATTR_PLANKING, true)
            forceMove(player, player.location, dest, 0, 60, null, 819) {
                removeAttribute(player, ATTR_PLANKING)
                sendMessage(player, "...and quickly walk over.")
            }
            return@onUseWith true
        }

        // ---- the fires and the diary ----
        for ((i, fire) in FIRES.withIndex()) {
            on(fire, IntType.SCENERY, "search") { player, _ ->
                if (!inProgress(player) || misc(player) < M_DONAL) { sendMessage(player, "You find nothing of interest."); return@on true }
                searchFire(player, i)
                return@on true
            }
        }
        for ((i, diary) in DIARIES.withIndex()) {
            on(diary, IntType.ITEM, "read") { player, _ -> readDiary(player, i + 1); return@on true }
        }
        on(Items.LETTER_7966, IntType.ITEM, "read") { player, _ -> openBook(player, "Letter", pages(letterText(player))); return@on true }

        // ---- the teenagers' crevice ----
        on(KIDS_CREVICE, IntType.SCENERY, "squeeze-through") { player, _ ->
            val m = misc(player)
            if (RoyalTrouble.done(player) || m >= M_KIDS_SEEN) { squeeze(player, KIDS_SIDE); return@on true }
            if (!inProgress(player) || RoyalTrouble.diaryPages(player) < 5 || !diaryRead(player)) {
                sendPlayerDialogue(player, "I should explore this cave more before I jump through any more cracks in the walls...", FacialExpression.THINKING)
                return@on true
            }
            squeeze(player, KIDS_SIDE) { RoyalTroubleCutscenes.KidsScene(player).start() }
            return@on true
        }
        on(KIDS_CREVICE_OUT, IntType.SCENERY, "squeeze-through") { player, _ -> squeeze(player, FIRE_SIDE); return@on true }

        // ---- the sea snake's lair ----
        on(LAIR_IN, IntType.SCENERY, "squeeze-through") { player, _ ->
            val m = misc(player)
            when {
                RoyalTrouble.done(player) || m >= M_KILLED -> sendMessage(player, "The snake's nest has collapsed. There is no way back in.")
                !inProgress(player) || m < M_KIDS -> sendPlayerDialogue(player, "I should explore this cave more before I jump through any more cracks in the walls...", FacialExpression.THINKING)
                else -> RoyalTroubleLair.enter(player)
            }
            return@on true
        }
        on(LAIR_OUT, IntType.SCENERY, "squeeze-through") { player, _ -> RoyalTroubleLair.leave(player, true); return@on true }

        // ---- the way up to Etceteria, and back down ----
        on(LIGHT_EXIT, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), ETCETERIA_HOLE)
            return@on true
        }
        on(HOLE, IntType.SCENERY, "climb-down") { player, _ ->
            if (!RoyalTrouble.done(player) && RoyalTrouble.etc(player) < E_BOX) {
                DialogueLabeller.open(player, HoleGuardDialogue("back_in"), findLocalNPC(player, NPCs.GUARD_3942) ?: NPC(NPCs.GUARD_3942))
                return@on true
            }
            ClimbActionHandler.climb(player, Animation(827), UNDER_HOLE)
            return@on true
        }
    }

    private fun squeeze(player: Player, dest: Location, after: (() -> Unit)? = null) {
        lock(player, 3)
        animate(player, 2594)
        runTask(player, 2) {
            teleport(player, dest)
            animate(player, -1)
            after?.invoke()
        }
    }

    private fun crawl(player: Player, dest: Location) {
        lock(player, 3)
        animate(player, 2589)
        runTask(player, 2) { teleport(player, dest); animate(player, 2591) }
    }

    private fun crate(player: Player, item: Int, found: String) {
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return }
        sendMessage(player, "You reach into the crate...")
        animate(player, 832)
        addItemOrDrop(player, item)
        sendMessage(player, found)
    }

    private fun joinBeams(player: Player, used: Node, with: Node, result: Int, message: String): Boolean {
        if (!removeItem(player, used.asItem()) || !removeItem(player, with.asItem())) return false
        addItemOrDrop(player, result)
        sendMessage(player, message)
        return true
    }

    private fun addCoal(player: Player, coal: Int): Boolean {
        if (RoyalTrouble.vb(player, VB_COAL) >= 5) { sendMessage(player, "The engine seems to be full of coal already."); return true }
        if (!removeItem(player, coal)) return false
        RoyalTrouble.setVb(player, VB_COAL, RoyalTrouble.vb(player, VB_COAL) + 1)
        sendMessage(player, "You put the coal into the engine.")
        checkWorking(player)
        return true
    }

    /** Engine on the scaffold and five coal in it: the lift works. */
    private fun checkWorking(player: Player) {
        if (RoyalTrouble.vb(player, VB_LIFT) == 6 && RoyalTrouble.vb(player, VB_COAL) >= 5) {
            RoyalTrouble.setVb(player, VB_LIFT, LIFT_WORKING)
            getScenery(Location(2508, 10287, 0))?.let { animateScenery(player, it, 4022) }
        }
    }

    /** The lift's repair order is the cache's varbit 2146: 1 pulley, 2 top beam, 3 pulley, 4 rope, 5 platform, 6 engine. */
    private fun useOnLift(player: Player, item: Int, target: Scenery): Boolean {
        val stage = RoyalTrouble.vb(player, VB_LIFT)
        if (stage >= LIFT_WORKING) {
            sendMessage(player, "The lift seems to be working now. It doesn't need further repair.")
            return true
        }
        val scaffold = target.id == SCAFFOLD || target.id == SCAFFOLD_TOP || target.wrapper?.id == SCAFFOLD || target.wrapper?.id == SCAFFOLD_TOP
        val platform = target.id == LIFT_PLATFORM || target.wrapper?.id == LIFT_PLATFORM
        val engineSpot = target.id == ENGINE_PLATFORM || target.wrapper?.id == ENGINE_PLATFORM
        fun step(next: Int, vararg messages: String): Boolean {
            if (!removeItem(player, item)) return false
            animate(player, 3676)
            RoyalTrouble.setVb(player, VB_LIFT, next)
            for (m in messages) sendMessage(player, m)
            checkWorking(player)
            return true
        }
        return when {
            scaffold && item == PULLEY_BEAM && stage == 0 -> step(1, "You add the plank to the scaffold as a crossbeam.", "It looks more stable now.")
            scaffold && item == LONGER_PULLEY_BEAM && stage == 1 -> step(2, "You carefully add the top beam to the scaffold.")
            scaffold && item == PULLEY_BEAM && stage == 2 -> step(3, "You add the plank to the scaffold as a crossbeam.", "It looks more stable now.")
            scaffold && item == Items.ROPE_954 && stage == 3 -> step(4, "You carefully add the top beam to the scaffold.")
            platform && item == BEAM && stage == 4 -> step(5, "You repair the platform with the beam.")
            engineSpot && item == ENGINE && stage == 5 -> step(6, "You put the coal engine onto the scaffold. It appears to fit perfectly.")
            item == Items.COAL_453 && (engineSpot || platform) && stage == 6 -> addCoal(player, item)
            else -> false
        }
    }

    private fun ride(player: Player, up: Boolean) {
        lock(player, 4)
        sendMessage(player, if (up) "Going up..." else "Going down...")
        animate(player, if (up) 4023 else 4024)
        player.graphics(Graphics(if (up) 669 else 670))
        runTask(player, 3) {
            teleport(player, if (up) LIFT_TOP_TILE else LIFT_BOTTOM_TILE)
            RoyalTrouble.setVb(player, VB_LIFT, if (up) LIFT_UP else LIFT_WORKING)
        }
    }
}

/** The steam vents, the slippery rocks, the rock falls and the first fire's embers, step by step in the dungeon. */
class RoyalTroubleDungeon : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(ZoneBorders(2494, 10240, 2625, 10304, 0))
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        RoyalTroubleListeners.dungeonStep(player, location)
    }
}

/** The Etceterian guard by the hole: the shout down to the regent, and refusing the way back in. */
class HoleGuardDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }

        label("shout")
            npc("Hello down there! Are you all right?")
            player(ChatAnim.ASKING, "Who's that?")
            npc("I'm up here, above this hole.")
            npc("I've thrown down a rope - you sounded like you were trapped in there.")

        label("back_in")
            npc("Wait a minute! You can't go down there.")
            player(ChatAnim.ASKING, "Why not? I came up through that hole...")
            npc("Yes, and I'm surprised you managed to get out of there without breaking any bones.")
            npc("Still, I can't let you go back down there until the Queen says it's safe.")
    }
}
