package content.quest.icthlarinslittlehelper

import content.data.Quests
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.ATTR_ANSWER
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.ATTR_JAR_HELD
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.ATTR_PUZZLE
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.ATTR_SOLUTION
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.ATTR_SOLUTION_START
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.ATTR_SUNTRAP
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.AWOKE
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.BUCKET
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.BUCKET_OF_SAP
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.COMPLETE
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.DEFILED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.DOOR_OPEN
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FLASHBACK_1
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FLASHBACK_2
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FLASHBACK_2_OVER
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FLASHBACK_3
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FLASHBACK_3_OVER
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FLASHBACK_4
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.FREED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.GUARDIAN
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.GUARDIAN_DEAD
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.HAVE_SYMBOL
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.HOLY_SYMBOL
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.HYPNOTISED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.JARS
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.JAR_RETURNED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.LEAVE_CHAMBER
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.PILE_OF_SALT
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.POSSESSED
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.PRIEST_DEAD
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.RETURN_JAR
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.SALT_WATER
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.SEE_SPHINX
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.UNHOLY_SYMBOL
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.VB_JAR
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.VB_TILE
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion.WILLOW_LOGS
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * Icthlarin's Little Helper in the world: the rock into Sophanem, the pyramid's door and ladder, the pit, the two
 * chamber doors and the tile puzzle on the west one, the canopic jars and their guardians, the sarcophagi, the salt
 * from the sun trap, and the talk-to listeners for the quest's people (their lines are in [IcthlarinDialogues.kt]).
 *
 * The first three flashbacks (stages 4, 8 to 11, 17 and 18) are played in a private copy of the pyramid
 * ([PyramidMemory]); every tile here is the real pyramid's, translated for a player who is in one. The scenes are in
 * [IcthlarinScenes.kt].
 */
class IcthlarinListeners : InteractionListener, InterfaceListener, StartupListener {

    companion object {
        const val EMBALMER = 1980
        const val CARPENTER = 1981
        const val RAETUL = 1982
        const val SIAMUN = 1983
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
        /** The four jar spots (6634, 6636, 6638, 6640) and the jars they draw. */
        val JAR_SPOTS = intArrayOf(6634, 6635, 6636, 6637, 6638, 6639, 6640, 6641)
        const val SARCOPHAGUS = 6630
        const val LAKE_WATER = 6605
        const val SUN_TRAP = 6606
        const val TILE_DOOR = 147

        val PYRAMID = ZoneBorders(3264, 9152, 3327, 9215)
        val WEST_CHAMBER = ZoneBorders(3276, 9192, 3287, 9198)
        val OUTSIDE_PYRAMID: Location = Location.create(3294, 2781, 0)
        /** Where the Wanderer's sleepwalker comes round, beside Klenter's ghost. */
        val ARRIVAL: Location = Location.create(3291, 2783, 0)
        val INSIDE_PYRAMID: Location = Location.create(3278, 9172, 0)
        val SOPHANEM: Location = Location.create(3320, 2796, 0)
        val SOUTH_OF_PIT: Location = Location.create(3292, 9193, 0)
        val GUARDIAN_TILE: Location = Location.create(3284, 9196, 0)
        val POSSESSED_TILE: Location = Location.create(3303, 9195, 0)
        const val CORRIDOR_Y = 9200

        const val ATTR_FOE = "icthlarin:foe"
        const val ATTR_OWNER = "icthlarin:owner"

        /** Turning a tile turns the eight around it too. */
        fun turn(mask: Int, tile: Int): Int {
            var m = mask
            val row = tile / 5
            val col = tile % 5
            for (r in row - 1..row + 1) for (c in col - 1..col + 1) {
                if (r in 0..4 && c in 0..4) m = m xor (1 shl (r * 5 + c))
            }
            return m
        }
        /** The door as it looks after these tiles (a bit mask) are turned from all gold. */
        fun layout(tiles: Int): Int = (0 until 25).filter { tiles and (1 shl it) != 0 }.fold(0) { m, t -> turn(m, t) }

        private fun showTiles(player: Player, mask: Int) {
            for (i in 0 until 25) setVarbit(player, VB_TILE + i, (mask shr i) and 1)
        }

        private fun describe(solution: Int): String = (0 until 25).filter { solution and (1 shl it) != 0 }
            .joinToString(", ") { "row ${it / 5 + 1} tile ${it % 5 + 1}" }

        private fun store(player: Player, state: Int, solution: Int) {
            setAttribute(player, ATTR_PUZZLE, state)
            setAttribute(player, ATTR_SOLUTION, solution)
            setAttribute(player, ATTR_ANSWER, describe(solution))
        }

        /**
         * This player's door: three to six tiles turned at random from all gold, kept until it is solved. The tiles
         * that made it are its answer, and each one the player turns is struck from (or added to) what is left.
         */
        fun ensurePuzzle(player: Player) {
            if (getAttribute(player, ATTR_PUZZLE, 0) != 0) return
            var solution: Int
            do {
                solution = 0
                val count = RandomFunction.random(3, 7)
                while (Integer.bitCount(solution) < count) solution = solution or (1 shl RandomFunction.random(25))
            } while (layout(solution) == 0)
            setAttribute(player, ATTR_SOLUTION_START, solution)
            store(player, layout(solution), solution)
        }

        /** The tiles still to turn, as interface components, while this player has a door to solve; else null. */
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            val stage = IcthlarinsLittleHelper.stage(player)
            if (stage != FLASHBACK_1 && stage != FLASHBACK_2_OVER) return null
            ensurePuzzle(player)
            val solution = getAttribute(player, ATTR_SOLUTION, 0)
            return (0 until 25).filter { solution and (1 shl it) != 0 }
                .map { linkedMapOf<String, Any>("interface" to TILE_DOOR, "component" to it + 5, "option" to "Turn tile") }
        }

        fun openPuzzle(player: Player) {
            ensurePuzzle(player)
            showTiles(player, getAttribute(player, ATTR_PUZZLE, 0))
            openInterface(player, TILE_DOOR)
            sendMessage(player, "The door is covered in tiles. Turning one turns the eight around it; all must show gold.")
        }

        fun resetPuzzle(player: Player) {
            val start = getAttribute(player, ATTR_SOLUTION_START, 0)
            if (start == 0) return
            store(player, layout(start), start)
            showTiles(player, layout(start))
        }

        fun turnTile(player: Player, tile: Int) {
            val stage = IcthlarinsLittleHelper.stage(player)
            if (stage != FLASHBACK_1 && stage != FLASHBACK_2_OVER) { closeInterface(player); return }
            val mask = turn(getAttribute(player, ATTR_PUZZLE, 0), tile)
            store(player, mask, getAttribute(player, ATTR_SOLUTION, 0) xor (1 shl tile))
            showTiles(player, mask)
            if (mask != 0) return
            removeAttributes(player, ATTR_PUZZLE, ATTR_SOLUTION, ATTR_SOLUTION_START, ATTR_ANSWER)
            closeInterface(player)
            if (stage == FLASHBACK_1) {
                IcthlarinsLittleHelper.setStage(player, SEE_SPHINX)
                heal(player, 99)
                PyramidMemory.leave(player, OUTSIDE_PYRAMID)
                sendDialogueLines(player, "The tiles turn gold and the door grinds open... and the memory ends.",
                    "You are outside the pyramid again, whole and rested, the jar still in", "your hands. You need help: perhaps the Sphinx will give it.")
            } else {
                IcthlarinsLittleHelper.setStage(player, DOOR_OPEN)
                teleport(player, Location.create(3280, 9198, 0))
                sendMessage(player, "The tiles turn gold and the door grinds open. You step into the chamber.")
            }
        }

        /** The jar the Wanderer's errand left you with; it comes back if it is ever lost. */
        private fun ensureJar(player: Player) {
            val stage = IcthlarinsLittleHelper.stage(player)
            if (stage !in AWOKE..RETURN_JAR && stage !in FLASHBACK_2_OVER..DOOR_OPEN) return
            if (getVarbit(player, VB_JAR) !in 1..4) setVarbit(player, VB_JAR, RandomFunction.random(1, 5), true)
            if (IcthlarinsLittleHelper.hasJar(player)) return
            addItemOrDrop(player, IcthlarinsLittleHelper.jar(player))
            sendMessage(player, "You see a strange jar on the floor. It seems oddly familiar, as if you'd seen it before, so you decide to pick it up.")
        }

        private fun refresh(player: Player) = player.questRepository.getQuest(Quests.ICTHLARINS_LITTLE_HELPER).updateVarps(player)

        /** The Wanderer's spell: the scene at her tent, and hours later you are outside the pyramid with a jar. */
        fun hypnotise(player: Player) {
            IcthlarinsLittleHelper.setStage(player, HYPNOTISED)
            closeDialogue(player)
            HypnosisCutscene(player).start()
        }

        /** Coming round in Sophanem: a jar of the Wanderer's choosing in your hands. */
        fun arrive(player: Player) {
            if (getVarbit(player, VB_JAR) !in 1..4) setVarbit(player, VB_JAR, RandomFunction.random(1, 5), true)
            IcthlarinsLittleHelper.setStage(player, AWOKE)
            if (!IcthlarinsLittleHelper.hasJar(player)) addItemOrDrop(player, IcthlarinsLittleHelper.jar(player))
            refresh(player)
            sendDialogueLines(player, "You come to your senses in a strange city. It is hours later, and",
                "there is a canopic jar in your hands that you cannot bring yourself", "to put down. A ghost beside you is shouting at you.")
        }

        /** Amascut takes a priest: the Possessed Priest attacks. */
        fun possess(player: Player) {
            IcthlarinsLittleHelper.setStage(player, POSSESSED)
            summon(player, POSSESSED_PRIEST, POSSESSED_TILE)
        }

        /** Icthlarin breaks the spell at the ladder; the player wakes outside. */
        fun freed(player: Player) {
            IcthlarinsLittleHelper.setStage(player, FREED)
            heal(player, 99)
            sendMessage(player, "The last of the Wanderer's spell is gone. The High Priest will want to hear of it.")
        }

        /** One foe per player at a time: the jar's guardian or the Possessed Priest. */
        fun summon(player: Player, id: Int, realTile: Location) {
            val old = getAttribute<NPC?>(player, ATTR_FOE, null)
            if (old != null && old.isActive && old.id == id) { old.attack(player); return }
            old?.clear()
            val foe = NPC.create(id, PyramidMemory.inst(player, realTile))
            foe.isRespawn = false
            foe.isWalks = true
            setAttribute(foe, ATTR_OWNER, player.name)
            foe.init()
            foe.attack(player)
            setAttribute(player, ATTR_FOE, foe)
        }

        private fun jarIndex(spot: Location): Int = when (spot.y) {
            9194 -> 0   // Het
            9196 -> 1   // Scabaras
            9193 -> 2   // Apmeken
            else -> 3   // Crondis, 9195
        }

        /** Through the pyramid door: into the memory while one is being relived, else into the pyramid itself. */
        private fun enterPyramid(player: Player) {
            ensureJar(player)
            val stage = IcthlarinsLittleHelper.stage(player)
            if (stage == FLASHBACK_1 || stage in FLASHBACK_2..GUARDIAN_DEAD || stage == FLASHBACK_3 || stage == DEFILED) {
                PyramidMemory.enter(player, INSIDE_PYRAMID)
            } else {
                teleport(player, INSIDE_PYRAMID)
            }
        }

        /** A jump can fall short below 80 Agility: five damage, and a climb out into the room past the trapped hall. */
        fun jumpFails(player: Player): Boolean =
            RandomFunction.random(100) < 40 - player.skills.getLevel(Skills.AGILITY) / 2
    }

    override fun startup() {
        registerMapZone(PyramidZone.INSTANCE, PYRAMID)
    }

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
    }

    override fun defineListeners() {
        on(WANDERERS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, WandererDialogue(), node as NPC)
            return@on true
        }
        on(SPHINX, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.tailoftwocats.sphinxAnswers(player)) { DialogueLabeller.open(player, content.quest.tailoftwocats.SphinxTwoCatsDialogue(), node as NPC); return@on true } // academy: A Tail of Two Cats
            DialogueLabeller.open(player, SphinxDialogue(), node as NPC)
            return@on true
        }
        on(HIGH_PRIESTS, IntType.NPC, "talk-to") { player, node ->
            val inPyramid = node.location.y > 9000
            if (!inPyramid && content.quest.contact.ContactListeners.highPriest(player, node as NPC)) return@on true // Contact! takes him over once this quest is done
            DialogueLabeller.open(player, if (inPyramid) HighPriestCeremonyDialogue() else HighPriestDialogue(), node as NPC)
            return@on true
        }
        on(PRIESTS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SophanemPriestDialogue(), node as NPC)
            return@on true
        }
        on(EMBALMER, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, EmbalmerDialogue(), node as NPC)
            return@on true
        }
        on(EMBALMER, IntType.NPC, "trade") { player, node ->
            DialogueLabeller.open(player, SophanemBuyerDialogue(BUCKET_OF_SAP, 30, "buckets of sap"), node as NPC)
            return@on true
        }
        on(CARPENTER, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CarpenterDialogue(), node as NPC)
            return@on true
        }
        on(CARPENTER, IntType.NPC, "trade") { player, node ->
            DialogueLabeller.open(player, SophanemBuyerDialogue(WILLOW_LOGS, 40, "willow logs"), node as NPC)
            return@on true
        }
        on(RAETUL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RaetulDialogue(), node as NPC)
            return@on true
        }
        on(SIAMUN, IntType.NPC, "talk-to") { player, node ->
            if (content.area.alkharid.RogueTrader.siamun(player, node as NPC)) return@on true // academy: Rogue Trader's clothes
            DialogueLabeller.open(player, SiamunDialogue(), node as NPC)
            return@on true
        }
        on(KLENTERS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KlenterDialogue(), node as NPC)
            return@on true
        }
        on(ICTHLARINS, IntType.NPC, "talk-to") { player, _ ->
            if (IcthlarinsLittleHelper.stage(player) == FLASHBACK_4) IcthlarinCutscene(player).start()
            return@on true
        }

        // The rock: the way into Sophanem the Wanderer showed you, usable from then on.
        on(ROCK, IntType.SCENERY, "enter") { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            when {
                stage == HYPNOTISED -> { teleport(player, ARRIVAL); arrive(player) }
                stage > HYPNOTISED -> {
                    sendMessage(player, "You squeeze into the rock and follow the passage into Sophanem.")
                    teleport(player, SOPHANEM)
                }
                else -> sendMessage(player, "It's just a rock.")
            }
            return@on true
        }

        // The pyramid's north door. Touching it at first brings the first memory back; after that it is the way in.
        on(PYRAMID_DOOR, IntType.SCENERY, "touch", "open") { player, _ ->
            val stage = IcthlarinsLittleHelper.stage(player)
            when {
                stage == 0 || stage >= COMPLETE ->
                    if (hasRequirement(player, Quests.ICTHLARINS_LITTLE_HELPER)) teleport(player, INSIDE_PYRAMID)
                stage < HYPNOTISED -> sendMessage(player, "The door will not open.")
                stage == HYPNOTISED -> arrive(player)
                stage == AWOKE -> {
                    IcthlarinsLittleHelper.setStage(player, FLASHBACK_1)
                    ensurePuzzle(player)
                    enterPyramid(player)
                    sendDialogueLines(player, "As you touch the door a memory stirs: you have been through it",
                        "before, in the dark, with the Wanderer's voice in your head.", "You follow the memory inside.")
                }
                stage == FLASHBACK_1 -> enterPyramid(player)
                stage < RETURN_JAR -> sendMessage(player, "You have no reason to go back in there until someone tells you what to do with the jar.")
                stage < PRIEST_DEAD && !IcthlarinsLittleHelper.hasCat(player) ->
                    sendDialogue(player, "The dead of the pyramid are restless. The High Priest told you to bring your cat: it should be following you.")
                stage in HAVE_SYMBOL until PRIEST_DEAD && !inInventory(player, HOLY_SYMBOL) && stage != FLASHBACK_3 && stage != DEFILED ->
                    sendDialogue(player, "You should have the holy symbol with you. The Carpenter can make another.")
                else -> enterPyramid(player)
            }
            return@on true
        }

        // The ladder out. In the last memory Icthlarin stops you here.
        on(LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            if (IcthlarinsLittleHelper.stage(player) == FLASHBACK_4) IcthlarinCutscene(player).start()
            else PyramidMemory.leave(player, OUTSIDE_PYRAMID)
            return@on true
        }

        // The pit: its edges are y 9194 (south) and 9196 (north). Jumping needs a fifth of your run energy.
        on(PIT, IntType.SCENERY, "jump-across") { player, node ->
            if (player.settings.runEnergy < 20.0) {
                sendPlayerDialogue(player, "I think I need to rest before trying this again.")
                return@on true
            }
            val here = PyramidMemory.real(player, player.location)
            val x = PyramidMemory.real(player, node.location).x
            val north = here.y <= 9195
            val stage = IcthlarinsLittleHelper.stage(player)
            val fails = jumpFails(player)
            lock(player, 3)
            player.animate(Animation(741))
            queueScript(player, 2) {
                if (fails) {
                    teleport(player, PyramidMemory.inst(player, PyramidZone.AFTER_TRAPS))
                    impact(player, 5)
                    sendMessage(player, "You fall short and drop into the pit. You climb out, bruised, in the room beyond the trapped hall.")
                    return@queueScript stopExecuting(player)
                }
                val land = Location.create(x, if (north) 9197 else 9193, 0)
                if (north && stage == RETURN_JAR) {
                    IcthlarinsLittleHelper.setStage(player, FLASHBACK_2)
                    JARS.forEach { jar -> while (removeItem(player, jar)) { /* every copy */ } }
                    setAttribute(player, ATTR_JAR_HELD, false)
                    refresh(player)
                    PyramidMemory.enter(player, land)
                    sendDialogueLines(player, "As you land, another memory takes hold: the jar is gone from your",
                        "hands. You remember the west chamber, and the jars on its floor.")
                } else if (!north && stage == GUARDIAN_DEAD && IcthlarinsLittleHelper.hasJar(player)) {
                    IcthlarinsLittleHelper.setStage(player, FLASHBACK_2_OVER)
                    ensurePuzzle(player)
                    PyramidMemory.leave(player, land)
                    sendPlayerDialogue(player, "So that's how I got it. I should put this jar back where it belongs.")
                } else {
                    teleport(player, PyramidMemory.inst(player, land))
                }
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        on(CHAMBER_DOOR, IntType.SCENERY, "open") { player, node ->
            val stage = IcthlarinsLittleHelper.stage(player)
            val x = PyramidMemory.real(player, node.location).x
            val entering = PyramidMemory.real(player, player.location).y >= CORRIDOR_Y
            val realThrough = Location.create(x, if (entering) 9198 else CORRIDOR_Y, 0)
            val through = PyramidMemory.inst(player, realThrough)
            if (!entering && x >= 3290) {
                when (stage) {
                    DEFILED -> {
                        IcthlarinsLittleHelper.setStage(player, FLASHBACK_3_OVER)
                        while (removeItem(player, UNHOLY_SYMBOL)) { /* every copy */ }
                        PyramidMemory.leave(player, SOUTH_OF_PIT)
                        sendPlayerDialogue(player, "I should not have done that! The ceremony... I have to get back to that chamber before it starts.")
                        return@on true
                    }
                    LEAVE_CHAMBER -> {
                        IcthlarinsLittleHelper.setStage(player, FLASHBACK_4)
                        sendDialogue(player, "One last memory is stirring: someone was waiting for you by the ladder on your way out.")
                    }
                }
                teleport(player, through)
                return@on true
            }
            if (!entering || stage == 0 || stage >= COMPLETE) {
                teleport(player, through)
                return@on true
            }
            if (x < 3290) {
                when (stage) {
                    FLASHBACK_1, FLASHBACK_2_OVER -> openPuzzle(player)
                    in SEE_SPHINX..RETURN_JAR -> sendMessage(player, "The door is sealed tight.")
                    else -> teleport(player, through)
                }
                return@on true
            }
            when {
                stage < HAVE_SYMBOL -> sendMessage(player, "The door is sealed tight.")
                stage == HAVE_SYMBOL || (stage == FLASHBACK_3 && !PyramidMemory.inMemory(player)) -> {
                    IcthlarinsLittleHelper.setStage(player, FLASHBACK_3)
                    if (!inInventory(player, UNHOLY_SYMBOL)) addItemOrDrop(player, UNHOLY_SYMBOL)
                    PyramidMemory.enter(player, realThrough)
                    sendDialogueLines(player, "As you step into the chamber another memory takes hold. There is",
                        "an unholy symbol in your hands, and the Wanderer's voice is telling", "you to hide it in a sarcophagus.")
                }
                stage == FLASHBACK_3 -> {
                    if (!inInventory(player, UNHOLY_SYMBOL)) addItemOrDrop(player, UNHOLY_SYMBOL)
                    teleport(player, through)
                }
                stage == FLASHBACK_3_OVER -> {
                    if (!inInventory(player, HOLY_SYMBOL)) {
                        sendDialogue(player, "You should have the holy symbol with you. The Carpenter can make another.")
                        return@on true
                    }
                    CeremonyCutscene(player).start()
                }
                stage in POSSESSED until PRIEST_DEAD -> {
                    teleport(player, through)
                    summon(player, POSSESSED_PRIEST, POSSESSED_TILE)
                }
                else -> teleport(player, through)
            }
            return@on true
        }

        // The jars on the west chamber's floor. Only your own stirs anything: its guardian, then the jar itself.
        on(JAR_SPOTS, IntType.SCENERY, "take") { player, node ->
            val stage = IcthlarinsLittleHelper.stage(player)
            val index = jarIndex(PyramidMemory.real(player, node.location))
            when {
                stage !in FLASHBACK_2..GUARDIAN_DEAD -> sendMessage(player, "You had better leave the jars where they are.")
                getVarbit(player, VB_JAR) != index + 1 -> sendMessage(player, "This isn't the jar you remember taking. You leave it alone.")
                stage < GUARDIAN_DEAD -> {
                    IcthlarinsLittleHelper.setStage(player, GUARDIAN)
                    summon(player, GUARDIANS[index], GUARDIAN_TILE)
                    sendMessage(player, "As you reach for the jar its guardian appears!")
                }
                getAttribute(player, ATTR_JAR_HELD, false) -> sendMessage(player, "You already have the jar.")
                freeSlots(player) < 1 -> sendMessage(player, "You need a free inventory space to take the jar.")
                else -> {
                    addItem(player, JARS[index])
                    setAttribute(player, ATTR_JAR_HELD, true)
                    refresh(player)
                    sendMessage(player, "You take the canopic jar. Now to get it out: back over the pit.")
                }
            }
            return@on true
        }

        // The jar cannot be put down until the west door is open again, and then only in its chamber.
        on(JARS, IntType.ITEM, "drop") { player, node ->
            val stage = IcthlarinsLittleHelper.stage(player)
            when {
                stage == 0 || stage >= JAR_RETURNED -> {
                    removeItem(player, node.asItem())
                    sendMessage(player, "The jar crumbles to dust as it leaves your hands.")
                }
                stage == DOOR_OPEN && inBorders(player, WEST_CHAMBER) -> {
                    removeItem(player, node.asItem())
                    IcthlarinsLittleHelper.setStage(player, JAR_RETURNED)
                    sendDialogueLines(player, "You set the canopic jar down where it stood. Somewhere above you,",
                        "a ghost stops shouting. The High Priest should be told.")
                }
                stage == DOOR_OPEN -> sendMessage(player, "The jar belongs in the west chamber, with the others.")
                else -> sendMessage(player, "You cannot bring yourself to put the jar down.")
            }
            return@on true
        }

        onUseWith(IntType.SCENERY, UNHOLY_SYMBOL, SARCOPHAGUS) { player, used, with ->
            if (IcthlarinsLittleHelper.stage(player) != FLASHBACK_3 || PyramidMemory.real(player, with.location).x < 3295) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            removeItem(player, used.asItem())
            IcthlarinsLittleHelper.setStage(player, DEFILED)
            sendDialogueLines(player, "You slide the unholy symbol into the sarcophagus, as you did that", "night. You remember it all now. You should leave the chamber.")
            return@onUseWith true
        }

        // Nothing in this world's sources says the chambers' sarcophagi hold anything: the dead are left to rest.
        on(SARCOPHAGUS, IntType.SCENERY, "search") { player, _ ->
            player.animate(Animation(827))
            sendMessage(player, "You search the sarcophagus. Its lid is sealed with resin, and you find nothing you would want to take.")
            return@on true
        }

        // Salt for the Embalmer: lake water north of the city, dried in the sun trap in the south-east corner.
        onUseWith(IntType.SCENERY, BUCKET, LAKE_WATER) { player, used, _ ->
            if (removeItem(player, used.asItem())) {
                player.animate(Animation(832))
                addItem(player, SALT_WATER)
                sendMessage(player, "You fill the bucket with salty water from the lake.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, SALT_WATER, SUN_TRAP) { player, used, _ ->
            if (getAttribute(player, ATTR_SUNTRAP, false)) {
                sendMessage(player, "There is already salt in the centre piece. Search it.")
                return@onUseWith true
            }
            if (removeItem(player, used.asItem())) {
                player.animate(Animation(832))
                addItem(player, BUCKET)
                setAttribute(player, ATTR_SUNTRAP, true)
                sendMessage(player, "You pour the water into the centre piece. The mirrors boil it away at once and leave a crust of salt.")
            }
            return@onUseWith true
        }
        on(SUN_TRAP, IntType.SCENERY, "search") { player, _ ->
            when {
                !getAttribute(player, ATTR_SUNTRAP, false) -> sendMessage(player, "The centre piece is dry and empty.")
                freeSlots(player) < 1 -> sendMessage(player, "You need a free inventory space to take the salt.")
                else -> {
                    removeAttribute(player, ATTR_SUNTRAP)
                    player.animate(Animation(827))
                    addItem(player, PILE_OF_SALT)
                    sendMessage(player, "You scrape up a pile of salt.")
                }
            }
            return@on true
        }
    }
}

/**
 * The four jar guardians and the Possessed Priest: each belongs to one player and moves the quest on when it dies.
 * The guardians carry staves (the cache gives all four the staff stance) and fight with them up close and with magic
 * at range, as the 2009 bestiary has it; the Possessed Priest casts only.
 */
class IcthlarinFoeBehavior : NPCBehavior(2007, 2008, 2009, 2010, IcthlarinListeners.POSSESSED_PRIEST) {
    companion object {
        private val STAFF_BASH = Animation(419)
        private val CAST = Animation(711)
        /** Fire Strike's flight (99, 100, 101), which every 530 client has. */
        private fun bolt() = Projectile.create(null as Entity?, null, 100, 40, 36, 52, 75, 15, 11)
        private val GUARDIAN_STYLE = MultiSwingHandler(
            SwitchAttack(CombatStyle.MELEE.swingHandler, STAFF_BASH),
            SwitchAttack(CombatStyle.MAGIC.swingHandler, CAST, Graphics(99, 96), Graphics(101, 96), bolt()))
        private val PRIEST_STYLE = MultiSwingHandler(false,
            SwitchAttack(CombatStyle.MAGIC.swingHandler, CAST, Graphics(99, 96), Graphics(101, 96), bolt()))
    }

    private fun owner(self: NPC): Player? = getAttribute<String?>(self, IcthlarinListeners.ATTR_OWNER, null)?.let { Repository.getPlayerByName(it) }

    override fun tick(self: NPC): Boolean {
        val name = getAttribute<String?>(self, IcthlarinListeners.ATTR_OWNER, null) ?: return true
        val owner = Repository.getPlayerByName(name)
        if (owner == null || !owner.isActive || !owner.location.withinDistance(self.location, 24)) self.clear()
        return true
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler =
        if (self.id == IcthlarinListeners.POSSESSED_PRIEST) PRIEST_STYLE else GUARDIAN_STYLE

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self) ?: return true
        if (attacker is Player && attacker != owner) {
            if (shouldSendMessage) sendMessage(attacker, "It isn't interested in you.")
            return false
        }
        return true
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        // bones always (2009 bestiary); the Possessed Priest also leaves a four-dose attack, strength, defence, magic or agility potion
        if (drops.none { it.id == 526 }) drops.add(Item(526))
        if (self.id == IcthlarinListeners.POSSESSED_PRIEST) drops.add(Item(intArrayOf(2428, 113, 2432, 3040, 3032).random()))
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: (killer as? Player) ?: return
        val stage = IcthlarinsLittleHelper.stage(player)
        if (self.id == IcthlarinListeners.POSSESSED_PRIEST) {
            if (stage in POSSESSED until PRIEST_DEAD) {
                IcthlarinsLittleHelper.setStage(player, PRIEST_DEAD)
                sendMessage(player, "The darkness leaves the priest. You should talk to the High Priest.")
            }
        } else if (stage in FLASHBACK_2 until GUARDIAN_DEAD) {
            IcthlarinsLittleHelper.setStage(player, GUARDIAN_DEAD)
            sendMessage(player, "The guardian is gone. The jar is yours to take.")
        }
    }
}
