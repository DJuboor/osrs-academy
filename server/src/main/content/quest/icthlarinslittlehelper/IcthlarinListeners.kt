package content.quest.icthlarinslittlehelper

import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion as I

/**
 * Icthlarin's Little Helper in the world: the rock into Sophanem, the pyramid's door, ladder and pit, the two chamber
 * doors and the tile puzzle on the west one, the canopic jars, the sarcophagi, the chest, the suntrap, and the
 * talk-to listeners for the quest's people (their lines are the transcript's, [IcthlarinTalk]). The pyramid's own
 * scenes and traps are in IcthlarinPyramid.kt, the other scenes in IcthlarinScenes.kt, the fights in IcthlarinFoes.kt.
 */
class IcthlarinListeners : InteractionListener, InterfaceListener, StartupListener, LoginListener {

    companion object {
        const val EMBALMER = 1980
        const val CARPENTER = 1981
        const val RAETUL = 1982
        const val SIAMUN = 1983
        const val WORKER = 1979
        /** 1984 (the ceremony's) and 1985 (the temple's) both draw 1986. */
        const val HIGH_PRIEST = 1986
        val HIGH_PRIESTS = intArrayOf(1984, 1985, 1986)
        val PRIESTS = intArrayOf(1987, 1988, 1989)
        const val SPHINX = 1990
        const val POSSESSED_PRIEST = 1991
        /** 2002 to 2004 draw 2006 by varbit 415. */
        const val WANDERER = 2006
        val WANDERERS = intArrayOf(2002, 2003, 2004, 2005, 2006)
        /** Het, Scabaras, Apmeken and Crondis, in the order of [IcthlarinsLittleHelper.JARS]. */
        val GUARDIANS = intArrayOf(2007, 2009, 2008, 2010)
        const val ICTHLARIN = 2012
        val ICTHLARINS = intArrayOf(2011, 2012)
        const val KLENTER = 2014
        val KLENTERS = intArrayOf(2013, 2014)

        /** The rock north-east of the Wanderer's tent: 6621 draws 6623 (Enter) once varbit 395 is set. */
        val ROCK = intArrayOf(6621, 6623)
        const val PYRAMID_DOOR = 6614
        const val LADDER = 6645
        const val PIT = 6632
        /** Both chamber doors: the west at 3280,9199 and the east at 3306,9199. */
        const val CHAMBER_DOOR = 6643
        /** The closed doorway on the way to the chest, and the tables and the chest itself. */
        val CHEST = intArrayOf(6646, 6647)
        val TABLES = intArrayOf(6644, 33129)
        const val TENT_FLAP = 6581
        const val COUNTER = 31
        /** The four jar spots (6634, 6636, 6638, 6640) and the jars they draw. */
        val JAR_SPOTS = intArrayOf(6634, 6635, 6636, 6637, 6638, 6639, 6640, 6641)
        const val SARCOPHAGUS = 6630
        const val LAKE_WATER = 6605
        const val SUN_TRAP = 6606
        const val TILE_DOOR = 147

        const val POUR = 832
        private const val BOW_DOWN = 827
        private const val TILE_WIN = 192

        val PYRAMID = ZoneBorders(3264, 9152, 3327, 9215)
        val WEST_CHAMBER = ZoneBorders(3276, 9191, 3288, 9199)
        val EAST_CHAMBER = ZoneBorders(3299, 9191, 3312, 9199)
        val OUTSIDE_PYRAMID: Location = Location.create(3294, 2781, 0)
        val SOPHANEM: Location = Location.create(3320, 2796, 0)

        fun insideSophanem(l: Location) = l.y in 2740..2809 && l.x in 3264..3322

        /* ---- the west door's tiles ---- */

        /** Turning a tile turns the eight around it too. */
        fun turn(mask: Int, tile: Int): Int = turned(tile).fold(mask) { m, t -> m xor (1 shl t) }
        private fun turned(tile: Int): List<Int> {
            val row = tile / 5
            val col = tile % 5
            return (row - 1..row + 1).flatMap { r -> (col - 1..col + 1).mapNotNull { c -> if (r in 0..4 && c in 0..4) r * 5 + c else null } }
        }
        /** The door as it looks after these tiles (a bit mask) are turned from all gold. */
        fun layout(tiles: Int): Int = (0 until 25).filter { tiles and (1 shl it) != 0 }.fold(0) { m, t -> turn(m, t) }

        private fun showTiles(player: Player, before: Int, mask: Int, tiles: Iterable<Int>) {
            for (i in 0 until 25) setVarbit(player, I.VB_TILE + i, (mask shr i) and 1)
            for (i in tiles) if ((before xor mask) shr i and 1 == 1) sendAnimationOnInterface(player, if ((mask shr i) and 1 == 1) 2001 else 2002, TILE_DOOR, i + 5)
        }

        private fun describe(solution: Int): String = (0 until 25).filter { solution and (1 shl it) != 0 }
            .joinToString(", ") { "row ${it / 5 + 1} tile ${it % 5 + 1}" }

        private fun store(player: Player, state: Int, solution: Int) {
            setAttribute(player, I.ATTR_PUZZLE, state)
            setAttribute(player, I.ATTR_SOLUTION, solution)
            setAttribute(player, I.ATTR_ANSWER, describe(solution))
        }

        /** Five different tiles pressed at random from all gold, as the door does each time it is looked at. */
        private fun scramble(player: Player) {
            var solution: Int
            do {
                solution = 0
                while (Integer.bitCount(solution) < 5) solution = solution or (1 shl RandomFunction.random(25))
            } while (layout(solution) == 0)
            store(player, layout(solution), solution)
            setAttribute(player, TMP_PRESSES, 0)
        }

        private const val TMP_PRESSES = "icthlarin:presses"
        private const val TMP_SOLVED = "icthlarin:solved"
        private const val TMP_DOOR = "icthlarin:door"

        private fun hasPuzzle(player: Player) = I.stage(player).let { it == I.FLASHBACK_1 || it == I.FLASHBACK_2_OVER }

        /** The tiles still to turn, as interface components, while this player has a door to solve; else null. */
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            if (!hasPuzzle(player)) return null
            if (getAttribute(player, I.ATTR_PUZZLE, 0) == 0) scramble(player)
            val solution = getAttribute(player, I.ATTR_SOLUTION, 0)
            return (0 until 25).filter { solution and (1 shl it) != 0 }
                .map { linkedMapOf<String, Any>("interface" to TILE_DOOR, "component" to it + 5, "option" to "Turn tile") }
        }

        fun openPuzzle(player: Player, door: Scenery) {
            removeAttribute(player, TMP_SOLVED)
            setAttribute(player, TMP_DOOR, door)
            openInterface(player, TILE_DOOR)
            resetPuzzle(player)
        }

        /** The big bird, and the door each time it is come to: another five tiles. */
        fun resetPuzzle(player: Player) {
            if (!hasPuzzle(player) || getAttribute(player, TMP_SOLVED, false)) return
            scramble(player)
            playAudio(player, IcthlarinSounds.TILE_RESET)
            showTiles(player, 0, getAttribute(player, I.ATTR_PUZZLE, 0), 0 until 25)
            sendAnimationOnInterface(player, 2003, TILE_DOOR, COUNTER)
        }

        fun turnTile(player: Player, tile: Int) {
            if (getAttribute(player, TMP_SOLVED, false)) return
            if (!hasPuzzle(player)) { closeInterface(player); return }
            val before = getAttribute(player, I.ATTR_PUZZLE, 0)
            val mask = turn(before, tile)
            store(player, mask, getAttribute(player, I.ATTR_SOLUTION, 0) xor (1 shl tile))
            playAudio(player, IcthlarinSounds.TILE_MOVE)
            showTiles(player, before, mask, turned(tile))
            val presses = getAttribute(player, TMP_PRESSES, 0) % 5 + 1
            setAttribute(player, TMP_PRESSES, presses)
            sendAnimationOnInterface(player, 2003 + minOf(presses, 4), TILE_DOOR, COUNTER)
            if (mask == 0) solved(player)
        }

        private fun solved(player: Player) {
            setAttribute(player, TMP_SOLVED, true)
            playJingle(player, TILE_WIN)
            runWorldTask(2) {
                if (!player.isActive) return@runWorldTask
                val door = getAttribute<Scenery?>(player, TMP_DOOR, null)
                removeAttributes(player, I.ATTR_PUZZLE, I.ATTR_SOLUTION, I.ATTR_SOLUTION_START, I.ATTR_ANSWER, TMP_SOLVED, TMP_DOOR)
                closeInterface(player)
                playAudio(player, IcthlarinSounds.UNLOCK)
                if (!PyramidMemory.inPyramid(player)) return@runWorldTask
                if (I.stage(player) == I.FLASHBACK_1) {
                    I.setStage(player, I.SEE_SPHINX)
                    PyramidScenes.outOfMemory(player) { heal(player, 99); IcthlarinTalk.play(player, IcthlarinTalk.SOLVED) }
                } else if (I.stage(player) == I.FLASHBACK_2_OVER) {
                    I.setStage(player, I.DOOR_OPEN)
                    if (door != null) PyramidScenes.stepThrough(player, door)
                }
            }
        }

        /* ---- the jar ---- */

        /**
         * The Wanderer takes the jar whose guardian comes at the player where they are weak: the strong and the accurate
         * get Het's, archers Apmeken's, mages Scabaras's. Nobody is given Crondis's any more.
         */
        fun chooseJar(player: Player) {
            if (getVarbit(player, I.VB_JAR) in 1..4) return
            fun level(skill: Int) = player.skills.getStaticLevel(skill)
            val melee = maxOf(level(Skills.ATTACK), level(Skills.STRENGTH))
            val range = level(Skills.RANGE)
            val magic = level(Skills.MAGIC)
            val jar = when {
                melee >= range && melee >= magic -> 1
                range >= magic -> 3
                else -> 2
            }
            setVarbit(player, I.VB_JAR, jar, true)
        }

        fun hypnotise(player: Player) = Hypnosis.start(player)

        /* ---- inside ---- */

        fun takeChest(player: Player) {
            if (getAttribute(player, I.ATTR_COINS, false)) return
            setAttribute(player, I.ATTR_COINS, true)
            addItemOrDrop(player, I.COINS, 50)
        }

        fun hideSymbol(player: Player) {
            if (I.stage(player) != I.FLASHBACK_3 || !PyramidMemory.inMemory(player) || !removeItem(player, I.UNHOLY_SYMBOL)) return
            player.animate(Animation(BOW_DOWN))
            I.setStage(player, I.DEFILED)
            playAudio(player, IcthlarinSounds.PUT_DOWN)
            IcthlarinTalk.play(player, IcthlarinTalk.HIDE, until = "The flashback ends")
        }

        private fun jarIndex(spot: Location): Int = when (spot.y) {
            9194 -> 0   // Het
            9196 -> 1   // Scabaras
            9193 -> 2   // Apmeken
            else -> 3   // Crondis, 9195
        }

        private fun inEast(player: Player, l: Location) = PyramidMemory.real(player, l).x >= 3295
    }

    override fun startup() {
        registerMapZone(PyramidZone.INSTANCE, PYRAMID)
    }

    /** The pyramid is never logged in to: a visit ends with the session, and the one before this was shared by all. */
    override fun login(player: Player) = PyramidMemory.login(player)

    override fun defineInterfaceListeners() {
        on(TILE_DOOR) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                in 5..29 -> turnTile(player, buttonID - 5)
                30 -> resetPuzzle(player)
            }
            return@on true
        }
    }

    override fun defineDestinationOverrides() {
        // the two tiles in front of the pyramid door are its steps: it is worked from the foot of them
        setDest(IntType.SCENERY, intArrayOf(PYRAMID_DOOR), "touch", "open") { _, _ -> OUTSIDE_PYRAMID }
        // the pit is two halves, near and far: whichever is clicked, it is jumped from the player's own side
        setDest(IntType.SCENERY, intArrayOf(PIT), "jump-across") { entity, node ->
            val player = entity as? core.game.node.entity.player.Player ?: return@setDest node.location
            val north = PyramidMemory.real(player, player.location).y > 9195
            val x = PyramidMemory.real(player, node.location).x
            PyramidMemory.inst(player, Location.create(x, if (north) 9197 else 9193, 0))
        }
    }

    override fun defineListeners() {
        on(WANDERERS, IntType.NPC, "talk-to") { player, node -> IcthlarinTalk.wanderer(player, node as NPC); return@on true }
        for (item in intArrayOf(I.WATERSKIN_4, I.TINDERBOX)) for (her in WANDERERS) onUseWith(IntType.NPC, item, her) { player, _, with ->
            if (I.stage(player) != I.STARTED) return@onUseWith false
            IcthlarinTalk.wanderer(player, with as NPC)
            return@onUseWith true
        }
        on(SPHINX, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.tailoftwocats.sphinxAnswers(player)) { DialogueLabeller.open(player, content.quest.tailoftwocats.SphinxTwoCatsDialogue(), node as NPC); return@on true } // academy: A Tail of Two Cats
            IcthlarinTalk.sphinx(player, node as NPC)
            return@on true
        }
        on(HIGH_PRIESTS, IntType.NPC, "talk-to") { player, node ->
            if (!PyramidMemory.inPyramid(player) && content.quest.contact.ContactListeners.highPriest(player, node as NPC)) return@on true // Contact! takes him over once this quest is done
            IcthlarinTalk.highPriest(player, node as NPC)
            return@on true
        }
        on(PRIESTS, IntType.NPC, "talk-to") { player, node -> IcthlarinTalk.priest(player, node as NPC); return@on true }
        on(EMBALMER, IntType.NPC, "talk-to") { player, node -> IcthlarinTalk.embalmer(player, node as NPC); return@on true }
        on(CARPENTER, IntType.NPC, "talk-to") { player, node -> IcthlarinTalk.carpenter(player, node as NPC); return@on true }
        on(RAETUL, IntType.NPC, "talk-to") { player, node -> IcthlarinTalk.raetul(player, node as NPC); return@on true }
        on(WORKER, IntType.NPC, "talk-to") { player, node -> IcthlarinTalk.worker(player, node as NPC); return@on true }
        on(KLENTERS, IntType.NPC, "talk-to") { player, node -> IcthlarinTalk.klenter(player, node as NPC); return@on true }
        on(SIAMUN, IntType.NPC, "talk-to") { player, node ->
            if (content.area.alkharid.RogueTrader.siamun(player, node as NPC)) return@on true // academy: Rogue Trader's clothes
            IcthlarinTalk.siamun(player, node)
            return@on true
        }
        on(EMBALMER, IntType.NPC, "trade") { player, node ->
            DialogueLabeller.open(player, SophanemBuyerDialogue(I.BUCKET_OF_SAP, 30, "buckets of sap"), node as NPC)
            return@on true
        }
        on(CARPENTER, IntType.NPC, "trade") { player, node ->
            DialogueLabeller.open(player, SophanemBuyerDialogue(I.WILLOW_LOGS, 40, "willow logs"), node as NPC)
            return@on true
        }

        on(TENT_FLAP, IntType.SCENERY, "enter") { player, _ -> IcthlarinTalk.play(player, IcthlarinTalk.TENT); return@on true }

        // The rock: the secret passage into Sophanem.
        on(ROCK, IntType.SCENERY, "enter") { player, _ ->
            val stage = I.stage(player)
            if (stage < I.HYPNOTISED) { sendMessage(player, "Nothing interesting happens."); return@on true }
            if (stage == I.HYPNOTISED) { Hypnosis.start(player); return@on true }
            val s = Steps.begin(player) ?: return@on true
            Screen.toBlack(player)
            s.after(2) { teleport(player, SOPHANEM) }
            s.after(3) { Screen.fromBlack(player); s.done() }
            return@on true
        }

        // The pyramid's door: touched, it brings the first memory back; later your cat opens it.
        on(PYRAMID_DOOR, IntType.SCENERY, "touch", "open") { player, _ ->
            val stage = I.stage(player)
            when {
                stage < I.HYPNOTISED -> if (hasRequirement(player, content.data.Quests.ICTHLARINS_LITTLE_HELPER)) sendMessage(player, "The door won't open.")
                stage >= I.FREED -> IcthlarinTalk.play(player, IcthlarinTalk.STAY_OUT)
                stage == I.HYPNOTISED -> Hypnosis.start(player)
                stage == I.FLASHBACK_4 -> LastFlashback.start(player) // one who left before its end
                stage <= I.FLASHBACK_1 -> PyramidScenes.touchDoor(player)
                stage < I.RETURN_JAR -> IcthlarinTalk.play(player, IcthlarinTalk.LOCKED)
                stage in I.HAVE_SYMBOL until I.PRIEST_DEAD && I.hasCat(player) && !inInventory(player, I.HOLY_SYMBOL) -> IcthlarinTalk.play(player, IcthlarinTalk.NO_SYMBOL)
                else -> IcthlarinTalk.openPyramid(player)
            }
            return@on true
        }

        on(LADDER, IntType.SCENERY, "climb-up") { player, _ -> PyramidScenes.climbOut(player); return@on true }

        on(PIT, IntType.SCENERY, "jump-across") { player, node ->
            PyramidScenes.pit(player, PyramidMemory.real(player, node.location))
            return@on true
        }

        on(CHAMBER_DOOR, IntType.SCENERY, "open") { player, node ->
            if (!PyramidMemory.inPyramid(player)) return@on true
            val door = node as Scenery
            val stage = I.stage(player)
            val inside = player.location.y <= door.location.y
            if (!inEast(player, door.location)) {
                when {
                    inside -> PyramidScenes.stepThrough(player, door)
                    PyramidMemory.inMemory(player) -> if (stage == I.FLASHBACK_1) openPuzzle(player, door) else PyramidScenes.stepThrough(player, door)
                    stage == I.FLASHBACK_2_OVER -> openPuzzle(player, door)
                    stage == I.DOOR_OPEN -> PyramidScenes.stepThrough(player, door)
                    else -> IcthlarinTalk.play(player, IcthlarinTalk.JAMMED)
                }
                return@on true
            }
            when {
                PyramidMemory.inMemory(player) -> when {
                    stage == I.DEFILED && inside -> PyramidScenes.outOfMemory(player, I.FLASHBACK_3_OVER, Location.create(3292, 9192, 0)) {
                        IcthlarinTalk.play(player, IcthlarinTalk.HIDE, from = "The wanderer! She's going")
                    }
                    stage == I.FLASHBACK_3 || stage == I.DEFILED -> PyramidScenes.stepThrough(player, door)
                    else -> sendMessage(player, "Locked! What are the chances!")
                }
                stage < I.FLASHBACK_3_OVER -> sendMessage(player, "Locked! What are the chances!")
                stage == I.FLASHBACK_3_OVER -> if (!inside) PyramidScenes.stepThrough(player, door) { Ceremony.start(player) } else PyramidScenes.stepThrough(player, door)
                stage in I.POSSESSED until I.PRIEST_DEAD ->
                    if (inside) { IcthlarinFoes.leavePriest(player); PyramidScenes.stepThrough(player, door) }
                    else PyramidScenes.stepThrough(player, door) { IcthlarinFoes.possessedPriest(player) }
                stage in I.LEAVE_CHAMBER..I.FLASHBACK_4 && inside -> LastFlashback.start(player)
                else -> PyramidScenes.stepThrough(player, door)
            }
            return@on true
        }

        // The jars on the west chamber's floor. Only your own stirs anything: its guardian, then the jar itself.
        on(JAR_SPOTS, IntType.SCENERY, "take") { player, node ->
            val stage = I.stage(player)
            val index = jarIndex(PyramidMemory.real(player, node.location))
            when {
                !PyramidMemory.inMemory(player) -> IcthlarinTalk.play(player, IcthlarinTalk.ANOTHER_JAR)
                getVarbit(player, I.VB_JAR) != index + 1 || getAttribute(player, I.ATTR_JAR_HELD, false) -> IcthlarinTalk.play(player, IcthlarinTalk.WRONG_JAR)
                IcthlarinFoes.foe(player) != null -> IcthlarinTalk.play(player, IcthlarinTalk.FIGHTING)
                stage < I.GUARDIAN_DEAD -> {
                    I.setStage(player, I.GUARDIAN)
                    IcthlarinFoes.guardian(player, index)
                }
                freeSlots(player) < 1 -> IcthlarinTalk.play(player, IcthlarinTalk.FULL)
                else -> {
                    addItem(player, I.JARS[index])
                    setAttribute(player, I.ATTR_JAR_HELD, true)
                    PyramidMemory.refresh(player)
                    playAudio(player, IcthlarinSounds.PICK_UP)
                    IcthlarinTalk.play(player, IcthlarinTalk.TAKE_JAR)
                }
            }
            return@on true
        }

        // Put down in its own chamber the jar is back; anywhere else it is dust, and lies waiting at the door again.
        on(I.JARS, IntType.ITEM, "drop") { player, node ->
            removeItem(player, node.asItem())
            val home = !PyramidMemory.inMemory(player) && PyramidMemory.inPyramid(player) &&
                PyramidMemory.real(player, player.location).let { WEST_CHAMBER.insideBorder(it.x, it.y) }
            if (home && I.stage(player) == I.DOOR_OPEN && node.id == I.jar(player)) {
                I.setStage(player, I.JAR_RETURNED)
                playAudio(player, IcthlarinSounds.PUT_DOWN)
                IcthlarinTalk.play(player, IcthlarinTalk.RETURN_JAR)
                return@on true
            }
            if (PyramidMemory.inMemory(player)) { setAttribute(player, I.ATTR_JAR_HELD, false); PyramidMemory.refresh(player) }
            sendMessage(player, "The burial jar magically turns to dust as you drop it.")
            return@on true
        }
        on(I.UNHOLY_SYMBOL, IntType.ITEM, "drop") { player, node ->
            if (PyramidMemory.inMemory(player)) IcthlarinTalk.play(player, IcthlarinTalk.KEEP_SYMBOL) else removeItem(player, node.asItem())
            return@on true
        }

        onUseWith(IntType.SCENERY, I.UNHOLY_SYMBOL, SARCOPHAGUS) { player, _, with ->
            if (I.stage(player) != I.FLASHBACK_3 || !inEast(player, with.location)) return@onUseWith false
            hideSymbol(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, I.UNHOLY_SYMBOL, *TABLES) { player, _, _ ->
            if (I.stage(player) != I.FLASHBACK_3) return@onUseWith false
            IcthlarinTalk.play(player, IcthlarinTalk.TABLE)
            return@onUseWith true
        }

        on(SARCOPHAGUS, IntType.SCENERY, "search") { player, node ->
            when {
                !PyramidMemory.inMemory(player) -> IcthlarinTalk.play(player, IcthlarinTalk.GRAVE_ROBBING)
                I.stage(player) == I.FLASHBACK_3 && inEast(player, node.location) && inInventory(player, I.UNHOLY_SYMBOL) -> IcthlarinTalk.play(player, IcthlarinTalk.SARCOPHAGUS)
                else -> Sarcophagi.search(player)
            }
            return@on true
        }

        // The chest at the end of the trapped corridor: fifty coins, once.
        on(CHEST[0], IntType.SCENERY, "open") { player, node ->
            player.animate(Animation(536))
            playAudio(player, 52)
            replaceScenery(node as Scenery, CHEST[1], 100)
            return@on true
        }
        on(CHEST[1], IntType.SCENERY, "search") { player, _ ->
            if (getAttribute(player, I.ATTR_COINS, false)) sendMessage(player, "You search the chest but find nothing.")
            else IcthlarinTalk.play(player, IcthlarinTalk.CHEST)
            return@on true
        }
        on(CHEST[1], IntType.SCENERY, "shut") { player, node ->
            player.animate(Animation(535))
            playAudio(player, 51)
            replaceScenery(node as Scenery, CHEST[0], -1)
            return@on true
        }

        // Salt for the Embalmer: lake water north of the city, dried in the suntrap in the south-east corner.
        onUseWith(IntType.SCENERY, I.BUCKET, LAKE_WATER) { player, used, _ ->
            if (removeItem(player, used.asItem())) {
                player.animate(Animation(POUR))
                playAudio(player, 2609)
                addItem(player, I.SALT_WATER)
                sendMessage(player, "You fill the bucket with salty water from the lake.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, I.SALT_WATER, SUN_TRAP) { player, _, _ -> IcthlarinTalk.play(player, IcthlarinTalk.SUNTRAP); return@onUseWith true }
        on(SUN_TRAP, IntType.SCENERY, "search") { player, _ ->
            IcthlarinTalk.play(player, if (getAttribute(player, I.ATTR_SUNTRAP, false)) IcthlarinTalk.SALT else IcthlarinTalk.SUNTRAP)
            return@on true
        }
    }
}
