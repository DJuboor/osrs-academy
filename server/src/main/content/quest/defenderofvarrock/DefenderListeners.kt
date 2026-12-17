package content.quest.defenderofvarrock

import content.data.Quests
import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import content.item.SpadeDigListener
import content.skill.crafting.LightSources
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ATTR_INVADED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ATTR_TRACK
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.BLURITE_ORE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.BOTTLE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.BOTTLE_OF_MIST
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.CAMDOZAAL_LANDING
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.DUG
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.DUNGEON_LANDING
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.DUNGEON_ZOMBIES
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FIRST_DOOR
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FITZHARMON
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FORGE_ASKED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FORGE_SEEN
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FORGE_STOKED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FOUND_KEY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.GRAVEYARD_ARRIVAL
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.GRUBBY_KEY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.HARTWIN
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.HOLE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ICE_MOUNTAIN_EXIT
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ICE_MOUNTAIN_HOLE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.LIST
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.LIST_OF_ELDERS
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.LIST_READ
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.MET_ARRAV
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.PICKAXES
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.RELDO
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.REPORTED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ROVIN_ROOM
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SAVED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SCRAP
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SCRAP_OF_PAPER
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SECOND_DOOR
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SEEN_ARMY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SEEN_BALCONY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.STARTED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.TRACKING
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.TRAIL_END
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.UNLOCKED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.adopted
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.adoptedName
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.complete
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.setVb
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.toCopy
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.toReal
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.vb
import core.api.*
import core.api.LoginListener
import core.api.StartupListener
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.global.action.ClimbActionHandler
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.MovementPulse
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.Direction
import core.tools.END_DIALOGUE
import org.rs09.consts.Components

/**
 * Everything of Defender of Varrock that is not talk: the trail, Zemouregal's base, Camdozaal, the fallen palace.
 *
 * Talk-to on the people the quest borrows (Rovin, Thurgo, Reldo, the descendants, Dimintheis, Simon) belongs to their
 * own DialoguePlugins, which no listener claims; this listener takes talk-to on them and hands it back to the plugin
 * ([fallback]) whenever the quest has nothing to say.
 */
class DefenderListeners : InteractionListener, LoginListener, StartupListener {

    companion object {
        // Scenery
        val TRAIL_OBJECTS = (38900..38914).toList().toIntArray()
        const val TRAPDOOR_CLOSED = 39188
        const val TRAPDOOR_OPEN = 39189
        const val TRAPDOOR_WRAPPER = 39190
        val FIRST_BALCONY = intArrayOf(39192, 39194)
        val SECOND_BALCONY = intArrayOf(39195, 39196)
        const val MIST_DOOR_1 = 39198
        const val MIST_DOOR_2 = 39199
        const val BASE_DOOR = 39200
        const val CHURNED_SNOW = 39202
        const val HOLE_OBJ = 39203
        const val HOLE_WRAPPER = 39204
        const val RUBBLE_MOUND = 39206
        const val SACRED_FORGE = 39207
        const val LIBRARY_BOOK = 39212
        const val LIBRARY_SCROLLS = 39213
        const val RED_MIST = 39214
        /** Set while a red mist of the player's hangs in the air, for the quest guide. */
        const val ATTR_MIST = "dov:red-mist"
        val GARDEN_GUARDS = intArrayOf(39215, 39216, 39217, 39218, 39219)

        /**
         * The zombies' trail from the graveyard to the Chaos Temple: the objects to inspect, in order. The cache has the
         * inspectable bushes, trees, stumps, mushrooms and bones placed around the graveyard but not which of them the
         * trail ran past; this order follows the walkthrough (west out of the graveyard, south through the dead trees,
         * where the key lies, then east to rockier ground by the temple).
         */
        val TRAIL = listOf(
            Triple(38905, 3211, 3657), Triple(38906, 3197, 3655), Triple(38908, 3197, 3646),
            Triple(38909, 3202, 3640), Triple(38911, 3206, 3635), Triple(38912, 3211, 3633),
            Triple(38911, 3222, 3639), Triple(38914, 3245, 3633), Triple(38914, 3248, 3629)
        )
        const val KEY_STEP = 6  // the sixth object hides the grubby key
        val LAST_TREE_STAND: Location = Location.create(3249, 3631, 0)

        /** Footprint wrappers per trail segment (shown by the track varbits 5384-5386), segment k runs from object k to k+1. */
        val SEGMENT_PRINTS = listOf(
            intArrayOf(39042, 39043, 39044), intArrayOf(39045, 39046, 39047), intArrayOf(39048, 39049, 39050),
            intArrayOf(39051, 39052, 39053), intArrayOf(39054, 39055, 39056), intArrayOf(39057, 39058, 39059),
            intArrayOf(39060, 39061, 39062), intArrayOf(39063, 39064, 39065)
        )
        /** The prints Hartwin finds leaving the graveyard (shown from stage 20 by the quest varbit). */
        val GRAVEYARD_PRINTS = intArrayOf(38931, 38932, 38933)

        /** Varrock Palace and its grounds, where the zombie army breaks in (real tiles). */
        val PALACE = ZoneBorders(3196, 3456, 3229, 3503)
        val PALACE_COPY = ZoneBorders(3196 - DefenderOfVarrock.COPY_DX, 3456 - DefenderOfVarrock.COPY_DY, 3229 - DefenderOfVarrock.COPY_DX, 3503 - DefenderOfVarrock.COPY_DY)
        val COPY_REGION = ZoneBorders(1856, 5568, 1919, 5631)

        val BOTTLE_TILES = listOf(Location.create(3229, 10008, 0), Location.create(3230, 10011, 0), Location.create(3221, 10012, 0))

        /** This quest's part for people other quests own: Thurgo, Reldo, Treznor, Horvik. False when it has nothing to say. */
        @JvmStatic fun answer(player: Player, npc: NPC): Boolean {
            val v = vb(player)
            val d: core.game.dialogue.DialogueLabeller = when (npc.id) {
                DefenderOfVarrock.THURGO -> if (v in REPORTED until FORGE_SEEN) ThurgoDefenderDialogue() else return false
                DefenderOfVarrock.RELDO_NPC, DefenderOfVarrock.RELDO_NPC_2 -> if (invasion(player) && inBorders(player, COPY_REGION)) ReldoDefenderDialogue() else return false
                DefenderOfVarrock.TREZNOR -> if (invasion(player) && inBorders(player, COPY_REGION)) DescendantDialogue() else return false
                DefenderOfVarrock.HORVIK -> if (v in LIST_READ until SAVED) DescendantDialogue() else return false
                else -> return false
            }
            DialogueLabeller.open(player, d, npc)
            return true
        }
        fun invasion(p: Player) = vb(p) in FORGE_SEEN until SAVED

        /** Arrav has spoken: every bottle of mist carried is an empty bottle again. */
        fun mistLeaks(p: Player) {
            val mist = amountInInventory(p, BOTTLE_OF_MIST)
            if (mist > 0 && removeItem(p, Item(BOTTLE_OF_MIST, mist))) addItemOrDrop(p, BOTTLE, mist)
        }

        fun giveBottles(p: Player) {
            val have = amountInInventory(p, BOTTLE) + amountInInventory(p, BOTTLE_OF_MIST)
            for (i in have until 3) produceGroundItem(p, BOTTLE, 1, BOTTLE_TILES[i])
        }

        /**
         * The answer the server holds for this player's current puzzle, for quest_helper: the next trail object to
         * inspect, or the descendant who will name the Fitzharmons.
         */
        @JvmStatic
        fun puzzleAnswer(p: Player): Map<String, Any?>? {
            val v = vb(p)
            if (v in TRACKING until TRAIL_END) {
                val step = getAttribute(p, ATTR_TRACK, 0).coerceIn(0, TRAIL.size - 1)
                val (id, x, y) = TRAIL[step]
                return linkedMapOf("kind" to "object", "loc" to id, "x" to x, "y" to y, "z" to 0, "option" to "Inspect", "step" to step + 1, "of" to TRAIL.size)
            }
            if (v in LIST_READ until FITZHARMON) {
                val id = adopted(p)
                val tile = when (id) {
                    DefenderOfVarrock.SIR_PRYSIN -> intArrayOf(1880, 5588)
                    DefenderOfVarrock.AEONISIG -> intArrayOf(1898, 5593)
                    DefenderOfVarrock.CURATOR -> intArrayOf(3257, 3447)
                    else -> intArrayOf(3229, 3438)
                }
                return linkedMapOf("kind" to "npc", "npc" to id, "name" to adoptedName(id), "x" to tile[0], "y" to tile[1], "z" to 0, "option" to "Talk-to")
            }
            return null
        }

        /** The trapdoor before the key is in it, for someone on the quest (WildernessPlugin asks first). */
        @JvmStatic
        fun lockedTrapdoor(p: Player): Boolean {
            val v = vb(p)
            if (v == 0 || v >= UNLOCKED || complete(p)) return false
            sendMessage(p, if (v < TRAIL_END) "You see no reason to do that yet." else "The trapdoor is locked.")
            return true
        }

        private fun segmentRotation(dx: Int, dy: Int) = when {
            kotlin.math.abs(dy) >= kotlin.math.abs(dx) -> if (dy > 0) 0 else 2
            else -> if (dx > 0) 1 else 3
        }
    }

    override fun defineDestinationOverrides() {
        // the trail's last tree stands among rocks: no tile the walk picks beside it can be stood on ("I can't reach
        // that"), so it is inspected from the open ground to its north-east (3247,3631, the old stand, is no floor)
        setDest(IntType.SCENERY, intArrayOf(38914), "inspect") { _, node ->
            if (node.location.x == 3248 && node.location.y == 3629) LAST_TREE_STAND.transform(0, 0, 0) else node.location
        }
    }

    override fun defineListeners() {
        // --- People ---
        on(DefenderOfVarrock.ROVIN, IntType.NPC, "talk-to") { player, node ->
            val v = vb(player)
            val quest = player.questRepository.getQuest(Quests.DEFENDER_OF_VARROCK)
            if (complete(player) || (v == 0 && !quest.hasRequirements(player))) { fallback(player, node as NPC); return@on true }
            DialogueLabeller.open(player, RovinDialogue(), node as NPC)
            return@on true
        }
        on(HARTWIN, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.curseofarrav.CurseOfArrav.talk(player, node as NPC)) return@on true // academy: The Curse of Arrav's ride to the Chaos Temple
            if (Hartwin.of(player) !== node) { sendMessage(player, "Hartwin is busy with somebody else's mission."); return@on true }
            DialogueLabeller.open(player, HartwinDialogue(), node as NPC)
            return@on true
        }
        on(DefenderOfVarrock.SIMON, IntType.NPC, "talk-to") { player, node ->
            if (vb(player) in TRAIL_END until UNLOCKED) DialogueLabeller.open(player, SimonDialogue(), node as NPC) else fallback(player, node as NPC)
            return@on true
        }
        on(DefenderOfVarrock.RAMARNO, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RamarnoDialogue(), node as NPC)
            return@on true
        }
        // Thurgo and Reldo (The Giant Dwarf), Treznor (Fairytale I) and Horvik (One Small Favour) belong to those quests'
        // listeners, which ask DefenderListeners.answer first
        // the palace's people while the zombies hold it, and the descendants once the list of elders is read
        on(intArrayOf(DefenderOfVarrock.KING_ROALD, DefenderOfVarrock.AEONISIG, DefenderOfVarrock.SIR_PRYSIN, DefenderOfVarrock.SIR_PRYSIN_2,
                DefenderOfVarrock.ELLAMARIA, DefenderOfVarrock.ARRAV_TALK), IntType.NPC, "talk-to") { player, node ->
            val inCopy = inBorders(player, COPY_REGION)
            if ((invasion(player) && inCopy) || vb(player) in LIST_READ until SAVED && node.id != DefenderOfVarrock.TREZNOR && node.id != DefenderOfVarrock.ELLAMARIA && node.id != DefenderOfVarrock.ARRAV_TALK) {
                DialogueLabeller.open(player, DescendantDialogue(), node as NPC)
            } else if (node.id == DefenderOfVarrock.ARRAV_TALK || node.id == DefenderOfVarrock.ELLAMARIA) {
                sendMessage(player, "They don't seem interested in talking to you.")
            } else fallback(player, node as NPC)
            return@on true
        }
        on(intArrayOf(DefenderOfVarrock.CURATOR, DefenderOfVarrock.ROMEO, DefenderOfVarrock.JULIET, DefenderOfVarrock.DRAUL), IntType.NPC, "talk-to") { player, node ->
            if (vb(player) in LIST_READ until SAVED) DialogueLabeller.open(player, DescendantDialogue(), node as NPC) else fallback(player, node as NPC)
            return@on true
        }
        on(intArrayOf(DefenderOfVarrock.DIMINTHEIS, DefenderOfVarrock.DIMINTHEIS_2), IntType.NPC, "talk-to") { player, node ->
            if (vb(player) == FITZHARMON) DialogueLabeller.open(player, DimintheisDefenderDialogue(), node as NPC) else fallback(player, node as NPC)
            return@on true
        }
        on(GARDEN_GUARDS, IntType.SCENERY, "talk-to") { player, _ ->
            openDialogue(player, GardenGuardDialogue())
            return@on true
        }

        // --- The trail ---
        // the bushes, trees, stumps, rocks and bones off it
        on((26200..26206).toList().toIntArray() + (38859..38899).toList().toIntArray(), IntType.SCENERY, "inspect") { player, _ ->
            sendMessage(player, "Nothing seems out of place here.")
            return@on true
        }
        on(TRAIL_OBJECTS, IntType.SCENERY, "inspect") { player, node ->
            inspect(player, node as Scenery)
            return@on true
        }

        // --- The trapdoor under the Chaos Temple ---
        onUseWith(IntType.SCENERY, GRUBBY_KEY, TRAPDOOR_CLOSED, TRAPDOOR_WRAPPER) { player, _, _ ->
            if (vb(player) !in TRAIL_END until UNLOCKED) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (!removeItem(player, GRUBBY_KEY)) return@onUseWith true
            sendMessage(player, "You unlock the trapdoor with the grubby key.")
            sendMessage(player, "The key gets stuck in the lock.")
            setVb(player, UNLOCKED)
            return@onUseWith true
        }
        on(TRAPDOOR_OPEN, IntType.SCENERY, "enter") { player, _ ->
            if (vb(player) in SEEN_BALCONY until SECOND_DOOR) giveBottles(player)
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, DUNGEON_LANDING, "You descend into the cavern below.")
            return@on true
        }

        // --- Zemouregal's base ---
        on(FIRST_BALCONY, IntType.SCENERY, "look-over") { player, _ ->
            if (vb(player) == UNLOCKED) DefenderCutscenes.BalconyCutscene(player).start() else sendMessage(player, "You look over the balcony.")
            return@on true
        }
        on(SECOND_BALCONY, IntType.SCENERY, "look-over") { player, _ ->
            if (vb(player) == SECOND_DOOR) DefenderCutscenes.ArmyCutscene(player).start() else sendMessage(player, "You look over the balcony.")
            return@on true
        }
        on(intArrayOf(MIST_DOOR_1, MIST_DOOR_2, BASE_DOOR), IntType.SCENERY, "open") { player, node ->
            if (node.id == BASE_DOOR && content.quest.curseofarrav.ArravTalk.baseDoor(player)) return@on true // academy: the base key, on into Zemouregal's inner base
            door(player, node as Scenery)
            return@on true
        }
        onUseWith(IntType.SCENERY, BOTTLE, RED_MIST) { player, _, with ->
            if (!removeItem(player, BOTTLE)) return@onUseWith true
            addItemOrDrop(player, BOTTLE_OF_MIST)
            removeScenery(with as Scenery)
            removeAttribute(player, ATTR_MIST)
            sendMessage(player, "You fill the bottle with the red mist.")
            return@onUseWith true
        }

        // --- Ice Mountain and Camdozaal ---
        on(SCRAP_OF_PAPER, IntType.ITEM, "read") { player, _ ->
            ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, arrayOf(
                ScrollLine("10 degrees, 31 minutes north", 5),
                ScrollLine("17 degrees, 48 minutes east", 6)
            ))
            return@on true
        }
        onUseWith(IntType.SCENERY, PICKAXES, CHURNED_SNOW, HOLE_WRAPPER) { player, _, _ ->
            if (vb(player) !in DUG until HOLE) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            animate(player, 625)
            sendMessage(player, "You swing your pick at the rubble. You clear the rubble, revealing a hole in the ground.")
            setVb(player, HOLE)
            return@onUseWith true
        }
        on(HOLE_OBJ, IntType.SCENERY, "enter") { player, _ ->
            if (LightSources.values().any { inInventory(player, it.litID) }) {
                ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, CAMDOZAAL_LANDING)
            } else openDialogue(player, DarkHoleDialogue())
            return@on true
        }
        on(RUBBLE_MOUND, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, ICE_MOUNTAIN_EXIT)
            return@on true
        }
        onUseWith(IntType.SCENERY, BLURITE_ORE, SACRED_FORGE) { player, _, _ ->
            if (vb(player) != FORGE_ASKED) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (!removeItem(player, BLURITE_ORE)) return@onUseWith true
            animate(player, 832)
            sendMessage(player, "You place the blurite ore in the Sacred Forge.")
            setVb(player, FORGE_STOKED)
            return@onUseWith true
        }

        // --- The palace library ---
        on(LIBRARY_SCROLLS, IntType.SCENERY, "search") { player, _ ->
            val v = vb(player)
            when {
                v !in RELDO until SAVED -> sendMessage(player, "You find nothing of interest.")
                inInventory(player, LIST_OF_ELDERS) -> sendDialogue(player, "You've already got the list of names from here. There doesn't seem to be anything else of use.")
                else -> {
                    addItemOrDrop(player, LIST_OF_ELDERS)
                    setVb(player, LIST)
                    sendItemDialogue(player, LIST_OF_ELDERS, "You find a fragment of a document that might be of use.")
                }
            }
            return@on true
        }
        on(LIBRARY_BOOK, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "These aren't the documents you're looking for.")
            return@on true
        }
        on(LIST_OF_ELDERS, IntType.ITEM, "read") { player, _ ->
            ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, arrayOf(
                ScrollLine("The Council of Varrock", 3),
                ScrollLine("Tarrlo Remanis", 5), ScrollLine("Damar Leptoc", 6), ScrollLine("Khom Prysin", 7),
                ScrollLine("Dathero Raispher", 8), ScrollLine("Marv Halen", 9), ScrollLine("Ramone Ravitz", 10),
                ScrollLine("Laris Gontamue", 11)
            ))
            if (vb(player) == LIST) setVb(player, LIST_READ)
            player.questRepository.getQuest(Quests.DEFENDER_OF_VARROCK).updateVarps(player)
            return@on true
        }
    }

    override fun startup() {
        ZoneBuilder.configure(PalaceZone)
        ZoneBuilder.configure(PalaceCopyZone)
        for (dx in -1..1) for (dy in -1..1) SpadeDigListener.registerListener(ICE_MOUNTAIN_HOLE.transform(dx, dy, 0)) { dig(it) }
        placeFootprints()
        spawnPalaceCopy()
        spawn(DefenderOfVarrock.RAMARNO, Location.create(3046, 9881, 0), true)
    }

    override fun login(player: Player) {
        if (inBorders(player, COPY_REGION) && !invasion(player)) player.properties.teleportLocation = toReal(player.location)
    }

    // ---------------------------------------------------------------------------------------------------------------

    private fun inspect(player: Player, obj: Scenery) {
        val v = vb(player)
        val step = getAttribute(player, ATTR_TRACK, 0)
        val at = TRAIL.indexOfFirst { it.first == obj.id && it.second == obj.location.x && it.third == obj.location.y }
        if (v < TRACKING || at < 0) { sendMessage(player, "You find nothing of interest."); return }
        if (at < step) {
            if (at == KEY_STEP - 1 && v < UNLOCKED && !inInventory(player, GRUBBY_KEY)) {
                addItemOrDrop(player, GRUBBY_KEY)
                sendMessage(player, "You find a small key.")
            } else sendMessage(player, "You find nothing of interest.")
            return
        }
        if (at > step) { sendMessage(player, "You find nothing of interest."); return }
        if (step == 0 && getStatLevel(player, Skills.HUNTER) < 51) {
            sendMessage(player, "You need a Hunter level of 51 to make sense of these tracks.")
            return
        }
        animate(player, 5208)
        setAttribute(player, ATTR_TRACK, step + 1)
        player.questRepository.getQuest(Quests.DEFENDER_OF_VARROCK).updateVarps(player)
        when {
            step + 1 == KEY_STEP -> {
                addItemOrDrop(player, GRUBBY_KEY)
                setVb(player, FOUND_KEY)
                sendMessage(player, "You uncover some more tracks. You also uncover a small, grubby key.")
            }
            step + 1 == TRAIL.size -> {
                setVb(player, TRAIL_END)
                sendMessage(player, "The trail seems to stop as it reaches rockier ground. Hopefully you can find out what happened to the zombies in this area.")
            }
            else -> sendMessage(player, "You uncover some more tracks.")
        }
    }

    private fun door(player: Player, door: Scenery) {
        val v = vb(player)
        val open = complete(player)
        when (door.id) {
            MIST_DOOR_1 -> when {
                open || v >= MET_ARRAV -> handleAutowalkDoor(player, door)
                v == FIRST_DOOR -> { handleAutowalkDoor(player, door); runTask(player, 3) { DefenderCutscenes.ArravCutscene(player, player.location).start() } }
                // the bottles stay: they leak while Arrav speaks ([mistLeaks]), and are filled again for the second door
                v == SEEN_BALCONY && amountInInventory(player, BOTTLE_OF_MIST) >= 3 -> {
                    setVb(player, FIRST_DOOR)
                    sendMessage(player, "The red mist seeps from the bottles and into you. The door opens.")
                    handleAutowalkDoor(player, door)
                    runTask(player, 3) { DefenderCutscenes.ArravCutscene(player, player.location).start() }
                }
                v == SEEN_BALCONY -> sendMessage(player, "The door won't open. You'll need three bottles of the zombies' red mist.")
                else -> sendMessage(player, "The door won't open.")
            }
            MIST_DOOR_2 -> when {
                open || v >= SECOND_DOOR -> handleAutowalkDoor(player, door)
                v == MET_ARRAV && amountInInventory(player, BOTTLE_OF_MIST) >= 3 -> {
                    removeItem(player, Item(BOTTLE_OF_MIST, 3))
                    setVb(player, SECOND_DOOR)
                    sendMessage(player, "The red mist seeps from the bottles and into you. The door opens.")
                    handleAutowalkDoor(player, door)
                }
                v == MET_ARRAV -> sendMessage(player, "The door won't open. You'll need three bottles of the zombies' red mist.")
                else -> sendMessage(player, "The door won't open.")
            }
            else -> if (open || v >= SECOND_DOOR) handleAutowalkDoor(player, door) else sendMessage(player, "The door won't open.")
        }
    }

    private fun dig(player: Player) {
        when (vb(player)) {
            in SCRAP until DUG -> {
                setVb(player, DUG)
                sendMessage(player, "You dig a hole in the snow. Under the snow, you find there is a lot of rubble.")
            }
            in DUG until HOLE -> sendMessage(player, "You'll need something better than a spade to get through the rubble.")
            else -> sendMessage(player, "You dig into the snow but find nothing.")
        }
    }

    private fun placeFootprints() {
        fun place(ids: IntArray, from: Location, to: Location) {
            val rot = segmentRotation(to.x - from.x, to.y - from.y)
            ids.forEachIndexed { i, id ->
                val f = (i + 1) / (ids.size + 1.0)
                addLastingScenery(core.game.node.scenery.Scenery(id, Location.create(from.x + ((to.x - from.x) * f).toInt(), from.y + ((to.y - from.y) * f).toInt(), 0), 22, rot))
            }
        }
        val start = TRAIL.first().let { Location.create(it.second, it.third, 0) }
        place(GRAVEYARD_PRINTS, GRAVEYARD_ARRIVAL, start)
        for (k in 0 until TRAIL.size - 1) {
            val a = TRAIL[k]; val b = TRAIL[k + 1]
            place(SEGMENT_PRINTS[k], Location.create(a.second, a.third, 0), Location.create(b.second, b.third, 0))
        }
    }

    private fun spawn(id: Int, at: Location, walks: Boolean, face: Direction = Direction.SOUTH): NPC =
        NPC(id, at).also { it.setDirection(face); it.isWalks = walks; it.init() }

    /** The palace's people in the palace's copy, where a player stands while the zombies hold it (real tile -> copy). */
    private fun spawnPalaceCopy() {
        fun c(x: Int, y: Int, z: Int = 0) = toCopy(Location.create(x, y, z))
        spawn(DefenderOfVarrock.ROVIN, c(3204, 3495, 2), false)
        spawn(DefenderOfVarrock.RELDO_NPC, c(3208, 3496), true)
        spawn(DefenderOfVarrock.KING_ROALD, c(3220, 3471), false)
        spawn(DefenderOfVarrock.AEONISIG, c(3222, 3475), false)
        spawn(DefenderOfVarrock.SIR_PRYSIN, c(3204, 3470), true)
        spawn(DefenderOfVarrock.ELLAMARIA, c(3230, 3494), false)
        spawn(DefenderOfVarrock.TREZNOR, c(3229, 3456), true)
        spawn(DefenderOfVarrock.ARRAV_TALK, c(3212, 3465), false, Direction.NORTH)
        spawn(DefenderOfVarrock.MONK, c(3202, 3478), false)
        for ((i, xy) in listOf(3206 to 3460, 3210 to 3462, 3214 to 3460, 3218 to 3463, 3208 to 3466, 3216 to 3466).withIndex())
            spawn(DefenderOfVarrock.PALACE_ZOMBIES[i % DefenderOfVarrock.PALACE_ZOMBIES.size], c(xy.first, xy.second), true)
        for ((i, xy) in listOf(3212 to 3473, 3216 to 3478, 3220 to 3486, 3224 to 3484).withIndex())
            spawn(DefenderOfVarrock.PALACE_ZOMBIES[(i + 2) % DefenderOfVarrock.PALACE_ZOMBIES.size], c(xy.first, xy.second), true)
        for (xy in listOf(3209 to 3463, 3215 to 3463)) spawn(DefenderOfVarrock.PALACE_GUARD, c(xy.first, xy.second), true)
    }

    /** The palace grounds: while the zombies hold them, walking in puts you in the palace's copy. */
    object PalaceZone : MapZone("dov palace", true) {
        override fun configure() { register(PALACE) }
        override fun enter(e: Entity): Boolean {
            val p = e as? Player ?: return true
            if (!invasion(p) || p.getAttribute<Any?>("cutscene", null) != null) return true
            val target = toCopy(p.location)
            runTask(p, 1) {
                if (!getAttribute(p, ATTR_INVADED, false)) DefenderCutscenes.InvasionCutscene(p, target).start()
                else teleport(p, target)
            }
            return true
        }
    }

    /** The palace's copy: walking out of its grounds puts you back in the real Varrock. */
    object PalaceCopyZone : MapZone("dov palace copy", true) {
        override fun configure() { register(PALACE_COPY) }
        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            if (!logout) runTask(p, 1) { if (inBorders(p, COPY_REGION) && !inBorders(p, PALACE_COPY)) teleport(p, toReal(p.location)) }
            return true
        }
    }

    /** "The cave is very dark and you don't have a light source." */
    class DarkHoleDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> { sendDialogue(p, "The cave is very dark and you don't have a light source. Are you sure you want to go down?"); stage++ }
                1 -> { options("I'm not scared of the dark!", "I'm scared of the dark.", title = "Choose an option"); stage++ }
                2 -> {
                    end()
                    if (buttonID == 1) ClimbActionHandler.climb(p, ClimbActionHandler.CLIMB_DOWN, CAMDOZAAL_LANDING)
                }
            }
        }
    }

    /** The guards at the queen's garden during the invasion (scenery, so no NPC to speak for them). */
    class GardenGuardDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> { player(core.game.dialogue.FacialExpression.ASKING, "What are you doing here?"); stage++ }
                1 -> { npc(DefenderOfVarrock.PALACE_GUARD, "Making sure that the zombies don't get to the Queen."); stage = END_DIALOGUE }
            }
        }
    }
}

/** The red mist rises from a dying armoured zombie in Zemouregal's base while the quest needs it. */
class ArmouredZombieBehavior : NPCBehavior(*DUNGEON_ZOMBIES) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val p = killer as? Player ?: return
        if (vb(p) !in SEEN_BALCONY until SECOND_DOOR || !inInventory(p, BOTTLE)) return
        val mist = addScenery(DefenderListeners.RED_MIST, self.location, 0, 10)
        sendMessage(p, "A strange red mist rises from the dying zombie.")
        setAttribute(p, DefenderListeners.ATTR_MIST, true)
        GameWorld.Pulser.submit(object : Pulse(50) {
            override fun pulse(): Boolean { if (mist.isActive) { removeScenery(mist); removeAttribute(p, DefenderListeners.ATTR_MIST) }; return true }
        })
    }
}

/** Hartwin, Rovin's scout, follows you from the palace to the Wilderness and back. */
object Hartwin {
    private const val ATTR = "dov:hartwin"

    fun of(p: Player): NPC? = getAttribute<NPC?>(p, ATTR, null)?.takeIf { it.isActive }
    fun following(p: Player) = of(p) != null

    fun summon(p: Player, near: NPC?) {
        if (following(p)) return
        val npc = NPC.create(HARTWIN, (near?.location ?: p.location).transform(0, -1, 0))
        npc.isWalks = false
        npc.setRespawn(false)
        npc.init()
        setAttribute(p, ATTR, npc)
        registerLogoutListener(p, "dov-hartwin") { dismiss(it) }
        follow(p, npc)
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!npc.isActive || !p.isActive || of(p) !== npc) { if (npc.isActive) npc.clear(); return true }
                if (!allowed(p)) {
                    dismiss(p)
                    sendMessage(p, "You're going the wrong way for the mission, so Hartwin has left. Speak to Rovin when you need Hartwin again.")
                    return true
                }
                if (npc.location.z != p.location.z || npc.location.getDistance(p.location) > 10) {
                    npc.properties.teleportLocation = p.location.transform(0, -1, 0)
                    follow(p, npc)
                }
                return false
            }
        })
    }

    private fun follow(p: Player, npc: NPC) {
        npc.pulseManager.run(object : MovementPulse(npc, p, Pathfinder.DUMB) {
            override fun pulse(): Boolean = false
        })
    }

    fun dismiss(p: Player) {
        of(p)?.clear()
        removeAttribute(p, ATTR)
        p.logoutListeners.remove("dov-hartwin")
    }

    /** Varrock, the road north and the graveyard, the Chaos Temple and the base beneath it. */
    private fun allowed(p: Player): Boolean {
        val l = p.location
        return (l.x in 3130..3330 && l.y in 3370..3720) || l.regionId == DefenderCutscenes.DUNGEON || p.getAttribute<Any?>("cutscene", null) != null
    }

    fun inGraveyard(p: Player) = inBorders(p, 3205, 3660, 3245, 3697)
    fun nearBase(p: Player) = inBorders(p, 3180, 3590, 3270, 3700) || p.location.regionId == DefenderCutscenes.DUNGEON

    fun teleportToGraveyard(p: Player) {
        if (!following(p)) summon(p, null)
        p.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_TO_BLACK_120))
        lock(p, 4)
        runTask(p, 3) {
            teleport(p, GRAVEYARD_ARRIVAL)
            of(p)?.properties?.teleportLocation = GRAVEYARD_ARRIVAL.transform(0, -1, 0)
            p.interfaceManager.closeOverlay()
            p.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_FROM_BLACK_170))
        }
    }

    fun teleportHome(p: Player) {
        dismiss(p)
        teleport(p, ROVIN_ROOM, core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL)
    }

    /** "Screen fade out/in." */
    fun fade(p: Player) {
        p.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_TO_BLACK_120))
        runTask(p, 2) {
            p.interfaceManager.closeOverlay()
            p.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_FROM_BLACK_170))
        }
    }
}
