package content.quest.gardenoftranquility

import content.skill.farming.FarmingPatch
import content.skill.farming.Seedling
import content.skill.farming.SeedlingGrowth
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.Bed
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.COMPLETE
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.GATHERING
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.PLANTED
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.RAKED
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_ALTHRIC
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_BERNALD
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_CUTSCENE
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_DANTAERA
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_KING
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_SARA
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_TROLLEY
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_WELL
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.hasAny
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.setVb
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.stage
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.vb
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Everything in Garden of Tranquillity that is not a conversation: the Queen's beds and pots, the statues and the
 * trolley, the White Tree on Ice Mountain, the Edgeville well and the monastery roses (through EdgevilleNodePlugin),
 * Bernald's vines, the stronger plant cure, and the White Tree's fruit after the quest.
 */
class GardenListeners : InteractionListener, LoginListener {

    companion object {
        // Garden objects: each bed's own child ids (the cache's multilocs), so a click on any drawn state finds its bed.
        private val BED_CHILDREN = mapOf(
            Bed.DELPHINIUM to (9166..9173).toList(),
            Bed.PINK_ROSE to listOf(9177, 9178, 9179, 9180, 9195, 9196),
            Bed.WHITE_ROSE to listOf(9181, 9182, 9183, 9184, 9191, 9192),
            Bed.RED_ROSE to listOf(9185, 9186, 9187, 9188, 9193, 9194),
            Bed.PINK_ORCHID to (9199..9202).toList(),
            Bed.YELLOW_ORCHID to (9205..9208).toList(),
            Bed.WHITE_TREE to (9210..9222).toList(),
            Bed.SNOWDROP to (9224..9231).toList(),
            Bed.VINE to (9233..9240).toList(),
        )
        private val ROSE_SEEDLINGS = listOf(9189, 9190)   // shared by the three rose beds
        private val PLANTPOTS = listOf(9203, 9204)        // shared by the two orchid pots
        val GARDEN_IDS: IntArray = (Bed.values().map { it.wrapper } + BED_CHILDREN.values.flatten() + ROSE_SEEDLINGS + PLANTPOTS).distinct().toIntArray()

        const val KING_PLINTH = 9252
        const val SARA_PLINTH = 9253
        val PLINTH_IDS = intArrayOf(KING_PLINTH, SARA_PLINTH, 9246, 9248)
        val KING_PLINTH_TILE: Location = Location.create(3233, 3487, 0)
        val SARA_PLINTH_TILES = listOf(Location.create(3229, 3479, 0), Location.create(3230, 3479, 0))

        const val LUMBRIDGE_KING = 36755
        const val LUMBRIDGE_KING_SHOWN = 36751
        const val LUMBRIDGE_QUEEN = 36749
        const val FALADOR_SARADOMIN = 9250
        const val FALADOR_SARADOMIN_SHOWN = 9243
        const val WHITE_TREE_DEAD = 9263
        const val EDGEVILLE_WELL = 26945
        const val BURTHORPE_VINES = 9254
        val VINE_IDS = intArrayOf(9254, 9255, 9256)
        val TROLLEY_NPCS = intArrayOf(NPCs.TROLLEY_2582, NPCs.TROLLEY_2583, NPCs.TROLLEY_2585)

        val SECATEURS = intArrayOf(Items.SECATEURS_5329, Items.MAGIC_SECATEURS_7409)
        val WATERING_CANS = intArrayOf(Items.WATERING_CAN1_5333, Items.WATERING_CAN2_5334, Items.WATERING_CAN3_5335, Items.WATERING_CAN4_5336,
            Items.WATERING_CAN5_5337, Items.WATERING_CAN6_5338, Items.WATERING_CAN7_5339, Items.WATERING_CAN8_5340)
        val COMPOSTS = intArrayOf(Items.COMPOST_6032, Items.SUPERCOMPOST_6034)
        val ESSENCE = intArrayOf(Items.RUNE_ESSENCE_1436, Items.PURE_ESSENCE_7936)
        val QUEST_SEEDS = intArrayOf(Items.WHITE_ROSE_SEED_6453, Items.RED_ROSE_SEED_6454, Items.PINK_ROSE_SEED_6455, Items.VINE_SEED_6456,
            Items.DELPHINIUM_SEED_6457, Items.ORCHID_SEED_6458, Items.ORCHID_SEED_6459, Items.SNOWDROP_SEED_6460, Items.WHITE_TREE_SAPLING_6464)

        // The trolley: the varrock end of both journeys, and the borders whose crossing takes a statue there.
        val VARROCK_TROLLEY: Location = Location.create(3216, 3500, 0)
        val VARROCK_PLAYER: Location = Location.create(3215, 3500, 0)
        /** Five minutes to get a statue from its place onto the garden plinth before the guards take it back. */
        const val RECAPTURE_MILLIS = 5 * 60_000L
        private const val ATTR_TROLLEY = "garden:trolley"
        private const val ATTR_TAKEN = "garden:taken"
        private const val ATTR_GROWING = "garden:growing"
        private const val ATTR_FRUIT = "/save:garden:fruit"
        const val FRUIT_MILLIS = 5 * 60_000L

        const val PUSH = 2565
        const val PULL = 2566
        const val CUT_SHOOT = 2570
        const val CAST_WELL = 2575
        const val FISH_WELL = 2576
        const val PICKING = 2577

        fun bedFor(node: Node): Bed? {
            Bed.forWrapper(node.id)?.let { return it }
            BED_CHILDREN.entries.firstOrNull { node.id in it.value }?.let { return it.key }
            val x = node.location.x
            if (node.id in ROSE_SEEDLINGS) return when (x) { in 3226..3227 -> Bed.PINK_ROSE; in 3229..3230 -> Bed.RED_ROSE; else -> Bed.WHITE_ROSE }
            if (node.id in PLANTPOTS) return if (x <= 3229) Bed.PINK_ORCHID else Bed.YELLOW_ORCHID
            return null
        }

        fun startGrowth(player: Player) {
            if (getAttribute(player, ATTR_GROWING, false)) return
            setAttribute(player, ATTR_GROWING, true)
            GameWorld.Pulser.submit(object : Pulse(25, player) {
                override fun pulse(): Boolean {
                    val more = player.isActive && GardenOfTranquility.grow(player)
                    if (!more) removeAttribute(player, ATTR_GROWING)
                    return !more
                }
            })
        }

        /** After the quest the White Tree bears up to four fruit, one more every few minutes. */
        fun regrowFruit(player: Player) {
            if (stage(player) < COMPLETE) return
            val v = vb(player, Bed.WHITE_TREE.varbit)
            if (v < 8 || v >= 12) return
            val since = getAttribute(player, ATTR_FRUIT, 0L)
            if (since == 0L) { setAttribute(player, ATTR_FRUIT, platform.clock.GameClock.millis()); return } // academy: game clock
            val grown = ((platform.clock.GameClock.millis() - since) / FRUIT_MILLIS).toInt() // academy: game clock
            if (grown > 0) {
                setVb(player, Bed.WHITE_TREE.varbit, (v + grown).coerceAtMost(12))
                setAttribute(player, ATTR_FRUIT, platform.clock.GameClock.millis()) // academy: game clock
            }
        }

        // The trolley and its statue.

        fun trolley(player: Player): NPC? = getAttribute<NPC?>(player, ATTR_TROLLEY, null)

        /** The guards take the statue back: it returns to its place, and the trolley goes with them. */
        fun recapture(player: Player, message: Boolean) {
            val npc = trolley(player)
            removeAttribute(player, ATTR_TROLLEY)
            removeAttribute(player, ATTR_TAKEN)
            clearLogoutListener(player, ATTR_TROLLEY)
            npc?.clear()
            if (vb(player, VB_SARA) == 1) setVb(player, VB_SARA, 0)
            if (vb(player, VB_KING) == 1) setVb(player, VB_KING, 0)
            val had = vb(player, VB_TROLLEY)
            setVb(player, VB_TROLLEY, 0)
            if (message && had != 0) {
                if (had == 1) sendMessage(player, "The guards have recaptured the state of Saradomin, and placed it back in Falador.")
                else sendMessage(player, "The guards have recaptured the statue of the king, and placed it back in Lumbridge.")
            }
        }

        /** Puts a statue on the trolley where the player stands and steps the player back from it. */
        fun load(player: Player, statue: Scenery, which: Int) {
            if (!removeItem(player, Item(TROLLEY_ITEM))) return
            if (which == 1) setVb(player, VB_SARA, 1) else setVb(player, VB_KING, 1)
            setVb(player, VB_TROLLEY, which)
            val at = player.location
            val away = Direction.getDirection(statue.location, at)
            val back = at.transform(away.stepX, away.stepY, 0)
            if (away.canMove(back) && !RegionManager.isClipped(back)) {
                player.walkingQueue.reset()
                player.walkingQueue.addPath(back.x, back.y)
            }
            val npc = NPC.create(NPCs.TROLLEY_2585, at)
            npc.setWalks(false)
            npc.setRespawn(false)
            npc.init()
            setAttribute(player, ATTR_TROLLEY, npc)
            setAttribute(player, ATTR_TAKEN, platform.clock.GameClock.millis()) // academy: game clock
            registerLogoutListener(player, ATTR_TROLLEY) { p -> recapture(p, false) }
            GameWorld.Pulser.submit(object : Pulse(5, player) {
                override fun pulse(): Boolean {
                    val t = trolley(player) ?: return true
                    if (t !== npc) return true
                    val late = platform.clock.GameClock.millis() - getAttribute(player, ATTR_TAKEN, 0L) > RECAPTURE_MILLIS // academy: game clock
                    if (!player.isActive || late || player.location.getDistance(npc.location) > 12 || player.location.z != npc.location.z) {
                        recapture(player, true)
                        return true
                    }
                    return false
                }
            })
        }

        /** Moves the trolley (and the player behind or in front of it) one tile; false when something is in the way. */
        fun step(player: Player, npc: NPC, pull: Boolean): Boolean {
            val dir = towards(player.location, npc.location)
            val trolleyTo: Location
            val playerTo: Location
            if (pull) {
                trolleyTo = player.location
                playerTo = player.location.transform(-dir.stepX, -dir.stepY, 0)
                if (!dir.opposite.canMove(playerTo) || RegionManager.isClipped(playerTo)) return false
            } else {
                trolleyTo = npc.location.transform(dir.stepX, dir.stepY, 0)
                playerTo = npc.location
                if (!dir.canMove(trolleyTo) || RegionManager.isClipped(trolleyTo)) return false
            }
            animate(player, if (pull) PULL else PUSH)
            npc.walkingQueue.reset()
            npc.walkingQueue.addPath(trolleyTo.x, trolleyTo.y)
            player.walkingQueue.reset()
            player.walkingQueue.addPath(playerTo.x, playerTo.y)
            if (crossed(trolleyTo)) runTask(player, 2) { arrive(player, npc) }
            return true
        }

        private fun towards(from: Location, to: Location): Direction {
            val dx = to.x - from.x
            val dy = to.y - from.y
            return if (Math.abs(dx) >= Math.abs(dy)) (if (dx >= 0) Direction.EAST else Direction.WEST) else (if (dy >= 0) Direction.NORTH else Direction.SOUTH)
        }

        /** Over the River Lum east of Lumbridge Castle, or out through Falador's north gate. */
        private fun crossed(l: Location) = (l.x >= 3245 && l.x <= 3262 && l.y in 3215..3235) || (l.x in 2955..2975 && l.y >= 3397 && l.y <= 3420)

        private fun arrive(player: Player, npc: NPC) {
            if (trolley(player) !== npc) return
            sendMessage(player, "Much huffing and panting later...")
            npc.properties.teleportLocation = VARROCK_TROLLEY
            teleport(player, VARROCK_PLAYER)
            sendMessage(player, "You finally push the statue to the back of Varrock Castle.")
        }

        fun place(player: Player, npc: NPC) {
            val which = vb(player, VB_TROLLEY)
            val nearKing = npc.location.withinMaxnormDistance(KING_PLINTH_TILE, 1)
            val nearSara = SARA_PLINTH_TILES.any { npc.location.withinMaxnormDistance(it, 1) }
            if (!nearKing && !nearSara) {
                sendDialogue(player, "You need to move the trolley next to a plinth before you can place the statue - it's too heavy to carry very far.")
                return
            }
            if ((which == 1 && !nearSara) || (which == 2 && !nearKing)) {
                sendMessage(player, "This statue needs to go on the other plinth.")
                return
            }
            animate(player, PUSH)
            removeAttribute(player, ATTR_TROLLEY)
            removeAttribute(player, ATTR_TAKEN)
            clearLogoutListener(player, ATTR_TROLLEY)
            npc.clear()
            setVb(player, VB_TROLLEY, 0)
            if (which == 1) {
                setVb(player, VB_SARA, 2)
                sendMessage(player, "You place the state of Saradomin on the plinth.")
            } else {
                setVb(player, VB_KING, 2)
                sendMessage(player, "You place the statue of the king on a plinth.")
            }
            addItemOrDrop(player, TROLLEY_ITEM)
        }

        /** The monastery roses (EdgevilleNodePlugin's take-seed): true when the quest took the click. */
        @JvmStatic
        fun takeSeed(player: Player, rose: Scenery): Boolean {
            if (stage(player) != GATHERING || vb(player, VB_ALTHRIC) == 0) return false
            val althric = NPC(NPCs.BROTHER_ALTHRIC_2588)
            if (vb(player, VB_ALTHRIC) == 1) {
                val stillHas = hasAny(player, Items.RING_OF_CHAROSA_6465) || hasAny(player, Items.RING_OF_CHAROS_4202)
                if (stillHas) {
                    saySeq(player, althric,
                        true to "Are you messing about with my rosebushes again?",
                        false to "Er ... no ... I was just admiring them.",
                        true to "Nonsense, you reek of this evil power! I suggest that you throw whatever dark talisman it is that you are using down the Edgeville well, and never think of it again! Either that or just simply destroy it!")
                } else {
                    saySeq(player, althric,
                        true to "Are you messing about with my rosebushes again?",
                        false to "Er ... no ... I was just admiring them.",
                        true to "Ah, I sense that you speak so without the use of the evil power you carried before. That is good. As you have taken the road back towards the light, you may take any seeds that you wish.") { p -> setVb(p, VB_ALTHRIC, 2) }
                }
                return true
            }
            val (seed, colour) = when (rose.id) {
                9261 -> Items.PINK_ROSE_SEED_6455 to "pink"
                9262 -> Items.WHITE_ROSE_SEED_6453 to "white"
                else -> Items.RED_ROSE_SEED_6454 to "red"
            }
            if (!hasSpaceFor(player, Item(seed, 4))) {
                sendMessage(player, "You don't have enough inventory space to do that.")
                return true
            }
            animate(player, PICKING)
            addItem(player, seed, 4)
            sendItemDialogue(player, seed, "You take some seeds from the $colour rosebush.")
            return true
        }
    }

    override fun login(player: Player) {
        if (stage(player) in GATHERING until COMPLETE && GardenOfTranquility.grow(player)) startGrowth(player)
        regrowFruit(player)
        if (vb(player, VB_TROLLEY) != 0) recapture(player, false)
    }

    override fun defineListeners() {
        // People.
        on(ELLAMARIA, IntType.NPC, "talk-to") { player, node ->
            GardenOfTranquility.grow(player)
            DialogueLabeller.open(player, EllamariaDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.BERNALD_2580, IntType.NPC, "talk-to") { player, node ->
            if (stage(player) < GATHERING) ordinary(player, node as NPC)
            else DialogueLabeller.open(player, BernaldGardenDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.BROTHER_ALTHRIC_2588, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.perilsoficemountain.PerilsListeners.althric(player, node as NPC)) return@on true // academy: Perils of Ice Mountain
            DialogueLabeller.open(player, AlthricDialogue(), node as NPC)
            return@on true
        }

        // Things shown to the Queen.
        onUseWith(IntType.NPC, intArrayOf(LIST, TROLLEY_ITEM, Items.WHITE_TREE_SAPLING_6464), ELLAMARIA) { player, _, with ->
            saySeq(player, with as NPC, true to "Very good peasant, thank you for showing one that, but one has given you a job to do. Do it.")
            return@onUseWith true
        }
        onUseWith(IntType.NPC, intArrayOf(Items.WHITE_ROSE_SEED_6453, Items.RED_ROSE_SEED_6454, Items.PINK_ROSE_SEED_6455, Items.VINE_SEED_6456,
                Items.DELPHINIUM_SEED_6457, Items.ORCHID_SEED_6458, Items.ORCHID_SEED_6459, Items.SNOWDROP_SEED_6460), ELLAMARIA) { player, used, with ->
            val (what, patch) = when (used.id) {
                Items.DELPHINIUM_SEED_6457 -> "delphiniums" to "delphinium patch"
                Items.ORCHID_SEED_6458, Items.ORCHID_SEED_6459 -> "orchids" to "orchid patch"
                Items.VINE_SEED_6456 -> "Burthorpe vine" to "Burthorpe vine patch"
                Items.SNOWDROP_SEED_6460 -> "snowdrops" to "snowdrop patch"
                Items.RED_ROSE_SEED_6454 -> "a red rosebush" to "red rosebush patch"
                Items.WHITE_ROSE_SEED_6453 -> "a white rosebush" to "white rosebush patch"
                else -> "a pink rosebush" to "pink rosebush patch"
            }
            saySeq(player, with as NPC, true to "Yes, very good peasant, you've got the seed; but it's $what that one wishes, not seeds. Plant it in the $patch, and let it grow.")
            return@onUseWith true
        }

        // The list.
        on(LIST, IntType.ITEM, "read") { player, _ ->
            openDialogue(player, ListReading())
            return@on true
        }
        onUseWith(IntType.SCENERY, LIST, *GARDEN_IDS) { player, _, with ->
            val bed = bedFor(with) ?: return@onUseWith false
            sendMessage(player, "According to the list, ${listEntry(bed)} should be grown here.")
            return@onUseWith true
        }

        // The Queen's beds and pots.
        on(GARDEN_IDS, IntType.SCENERY, "inspect") { player, node ->
            val bed = bedFor(node) ?: return@on false
            val queen = NPC(ELLAMARIA)
            when (bed) {
                Bed.YELLOW_ORCHID -> saySeq(player, queen, true to "I want you to grow yellow orchids there.")
                Bed.PINK_ORCHID -> saySeq(player, queen, true to "I want you to grow pink orchids there.")
                else -> saySeq(player, queen, true to "I want you to grow ${listEntry(bed)} there.")
            }
            return@on true
        }
        on(PLINTH_IDS, IntType.SCENERY, "inspect") { player, node ->
            val queen = NPC(ELLAMARIA)
            if (node.id == KING_PLINTH || node.id == 9248) saySeq(player, queen, true to "I want you to place a statue of a Misthalin king there.")
            else saySeq(player, queen, true to "I want you to place a statue of Saradomin there.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.RAKE_5341, *GARDEN_IDS) { player, _, with ->
            val bed = bedFor(with) ?: return@onUseWith false
            if (bed.isPot) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            rake(player, bed)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, QUEST_SEEDS, *GARDEN_IDS) { player, used, with ->
            val bed = bedFor(with) ?: return@onUseWith false
            plant(player, bed, used.id)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, COMPOSTS, *GARDEN_IDS) { player, used, with ->
            val bed = bedFor(with) ?: return@onUseWith false
            if (!bed.isPot) {
                sendDialogue(player, "This patch doesn't really need treating with compost - the soil seems to be extremely fertile.")
                return@onUseWith true
            }
            if (vb(player, bed.varbit) != 0) { sendMessage(player, "This plantpot already has compost in it."); return@onUseWith true }
            if (removeItem(player, Item(used.id, 1))) {
                animate(player, 2283)
                addItem(player, Items.BUCKET_1925)
                setVb(player, bed.varbit, 1)
                sendMessage(player, "You fill the plantpot with compost.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.PLANT_POT_5354, *GARDEN_IDS) { player, _, with ->
            val bed = bedFor(with) ?: return@onUseWith false
            if (bed.isPot) sendMessage(player, "You need to fill it with compost rather than soil.") else sendMessage(player, "Nothing interesting happens.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, WATERING_CANS, *GARDEN_IDS) { player, _, _ ->
            sendDialogue(player, "These don't really need watering - the soil seems to be extremely fertile.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.SPADE_952, *GARDEN_IDS) { player, _, with ->
            val bed = bedFor(with) ?: return@onUseWith false
            if (GardenOfTranquility.bedPlanted(player, bed)) {
                saySeq(player, NPC(ELLAMARIA), true to "Hey, why are you digging that up? Leave it alone!", false to "Oh, sorry, didn't mean to...")
            } else sendMessage(player, "Nothing interesting happens.")
            return@onUseWith true
        }
        // Quest seeds anywhere else that grows things.
        onUseWith(IntType.SCENERY, QUEST_SEEDS, *FarmingPatch.patchNodes.toIntArray()) { player, _, _ ->
            sendMessage(player, "You can only plant those in the Varrock Palace garden.")
            return@onUseWith true
        }
        // The White Tree's fruit, after the quest.
        on(intArrayOf(9219, 9220, 9221, 9222, Bed.WHITE_TREE.wrapper), IntType.SCENERY, "pick-fruit") { player, _ ->
            regrowFruit(player)
            val v = vb(player, Bed.WHITE_TREE.varbit)
            if (v <= 8) { sendMessage(player, "There are no fruit left on the tree."); return@on true }
            if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough inventory space to do that."); return@on true }
            animate(player, PICKING)
            addItem(player, Items.WHITE_TREE_FRUIT_6469)
            if (v == 12) setAttribute(player, ATTR_FRUIT, platform.clock.GameClock.millis()) // academy: game clock
            setVb(player, Bed.WHITE_TREE.varbit, v - 1)
            sendMessage(player, "You pick a White Tree fruit.")
            whiteTreeFruitPicked(player)
            return@on true
        }

        // The statues.
        onUseWith(IntType.SCENERY, TROLLEY_ITEM, LUMBRIDGE_KING, LUMBRIDGE_KING_SHOWN) { player, _, with ->
            if (stage(player) != GATHERING || vb(player, VB_KING) != 0 || trolley(player) != null) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            load(player, with.asScenery(), 2)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, TROLLEY_ITEM, LUMBRIDGE_QUEEN) { player, _, _ ->
            sendPlayerDialogue(player, "I'm supposed to be getting a statue of a KING from Lumbridge. I'm no expert, but that looks like a QUEEN to me.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, TROLLEY_ITEM, FALADOR_SARADOMIN, FALADOR_SARADOMIN_SHOWN) { player, _, with ->
            if (stage(player) != GATHERING || vb(player, VB_SARA) != 0 || trolley(player) != null) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            val statue = with.asScenery()
            if (vb(player, VB_CUTSCENE) == 0) {
                sendPlayerDialogue(player, "(Hmmm ... better not let those guards see me...)")
                runTask(player, 2) { FaladorGuardsCutscene(player) { load(player, statue, 1) }.start() }
            } else load(player, statue, 1)
            return@onUseWith true
        }
        on(TROLLEY_NPCS, IntType.NPC, "push") { player, node -> move(player, node as NPC, false, 1); return@on true }
        on(TROLLEY_NPCS, IntType.NPC, "pull") { player, node -> move(player, node as NPC, true, 1); return@on true }
        on(TROLLEY_NPCS, IntType.NPC, "big-push") { player, node -> move(player, node as NPC, false, 4); return@on true }
        on(TROLLEY_NPCS, IntType.NPC, "place") { player, node ->
            if (trolley(player) !== node) { sendMessage(player, "That isn't your trolley."); return@on true }
            place(player, node as NPC)
            return@on true
        }

        // The White Tree on Ice Mountain, and the shoot.
        onUseWith(IntType.SCENERY, SECATEURS, WHITE_TREE_DEAD) { player, _, _ ->
            val d = vb(player, VB_DANTAERA)
            when {
                stage(player) != GATHERING || d == 0 -> sendMessage(player, "Nothing interesting happens.")
                !GardenDialogues.shootLost(player) -> sendPlayerDialogue(player, "I have already cut the shoot from the White Tree. I should quickly grow a new tree in Queen Ellamaria's garden.")
                d == 2 -> {
                    sendPlayerDialogue(player, "Ah, luckily there is another shoot here that I can cut. Better not lose this one...")
                    cutShoot(player)
                }
                else -> {
                    sendPlayerDialogue(player, "Here is the shoot that Dantaera spoke of. Everything she told me is true - this tree will die once I cut this shoot. Well, here goes...")
                    cutShoot(player)
                }
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.WHITE_TREE_SHOOT_6461, Items.PLANT_POT_5354) { player, used, with ->
            if (!inInventory(player, Items.GARDENING_TROWEL_5325)) { sendMessage(player, "You need a gardening trowel to do that."); return@onUseWith true }
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItem(player, Items.WHITE_TREE_SHOOT_6462)
                sendMessage(player, "You plant the White Tree shoot in the plant pot.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.WHITE_TREE_SHOOT_6462, *WATERING_CANS) { player, used, with ->
            val can = with.asItem()
            val next = if (can.id == Items.WATERING_CAN1_5333) Items.WATERING_CAN_5331 else can.id - 1
            if (removeItem(player, used.asItem()) && removeItem(player, can)) {
                addItem(player, Items.WHITE_TREE_SHOOT_6463)
                addItem(player, next)
                animate(player, 2293)
                getOrStartTimer<SeedlingGrowth>(player).seedlings.add(Seedling(Items.WHITE_TREE_SHOOT_6463,
                    platform.clock.GameClock.millis() + platform.scaling.Scaling.farmMillis(5), Items.WHITE_TREE_SAPLING_6464)) // academy: game clock
                sendMessage(player, "You water the White Tree shoot.")
            }
            return@onUseWith true
        }

        // The Edgeville well.
        onUseWith(IntType.SCENERY, intArrayOf(Items.RING_OF_CHAROSA_6465, Items.RING_OF_CHAROS_4202), EDGEVILLE_WELL) { player, used, _ ->
            if (stage(player) != GATHERING || vb(player, VB_ALTHRIC) == 0) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, used.asItem())) {
                animate(player, 832)
                sendMessage(player, "You throw the Ring of Charos down the well.")
                sendMessage(player, "You hear a splash from far below.")
                setVb(player, VB_WELL, 1)
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.FISHING_ROD_307, Items.FLY_FISHING_ROD_309), EDGEVILLE_WELL) { player, _, _ ->
            if (vb(player, VB_WELL) == 0) {
                sendPlayerDialogue(player, "Fish in a well? There can't be anything down there except water!! Perhaps I should try some place where I might expect to find fish - a fishing spot maybe?")
                return@onUseWith true
            }
            fishWell(player)
            return@onUseWith true
        }

        // Bernald's vines and the stronger plant cure.
        onUseWith(IntType.SCENERY, Items.PLANT_CURE_6036, *VINE_IDS) { player, used, _ ->
            val b = vb(player, VB_BERNALD)
            if (b == 0 || b >= 4) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, used.asItem())) {
                animate(player, 2288)
                addItem(player, Items.VIAL_229)
                sendMessage(player, "You treat the diseased grapevines with plant cure ...")
                sendMessage(player, "... but it doesn't seem to make any difference.")
                if (b == 1) setVb(player, VB_BERNALD, 2)
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.PLANT_CURE_6468, *VINE_IDS) { player, used, _ ->
            val b = vb(player, VB_BERNALD)
            if (b !in 1..3) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, used.asItem())) {
                animate(player, 2288)
                addItem(player, Items.VIAL_229)
                sendMessage(player, "You treat the diseased grapevines with strong plant cure ...")
                sendMessage(player, "... and they blossom with new found life!")
                setVb(player, VB_BERNALD, 4)
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, intArrayOf(Items.HAMMER_2347, Items.CHISEL_1755), *ESSENCE) { player, _, with ->
            if (vb(player, VB_BERNALD) < 3) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            val ess = with.asItem()
            if (removeItem(player, Item(ess.id, 1))) {
                addItem(player, Items.RUNE_SHARDS_6466)
                sendMessage(player, "You break up the ${if (ess.id == Items.PURE_ESSENCE_7936) "pure" else "rune"} essence into shards.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, *ESSENCE) { player, _, with ->
            if (vb(player, VB_BERNALD) < 3) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            sendMessage(player, "The ${if (with.id == Items.PURE_ESSENCE_7936) "pure" else "rune"} essence is too big to grind. You might want to break it up into shards first.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.RUNE_SHARDS_6466) { player, _, with ->
            if (removeItem(player, with.asItem())) {
                animate(player, 364)
                addItem(player, Items.RUNE_DUST_6467)
                sendMessage(player, "You break up the rune essence shards into dust.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.RUNE_DUST_6467, Items.PLANT_CURE_6036) { player, used, with ->
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItem(player, Items.PLANT_CURE_6468)
                sendMessage(player, "You mix the rune dust into the plant cure.")
            }
            return@onUseWith true
        }
    }

    private fun move(player: Player, npc: NPC, pull: Boolean, tiles: Int) {
        if (trolley(player) !== npc) { sendMessage(player, "That isn't your trolley."); return }
        lock(player, tiles + 1)
        if (!step(player, npc, pull)) { sendMessage(player, "The statue doesn't move."); return }
        if (tiles > 1) runTask(player, 1, tiles - 1) { step(player, npc, pull) }
    }

    private fun rake(player: Player, bed: Bed) {
        if (stage(player) < GATHERING) { sendMessage(player, "Nothing interesting happens."); return }
        if (vb(player, bed.varbit) >= RAKED) { sendMessage(player, "This patch doesn't need weeding right now."); return }
        queueScript(player, 0) { _ ->
            val v = vb(player, bed.varbit)
            if (v >= RAKED) return@queueScript stopExecuting(player)
            animate(player, 2273)
            setVb(player, bed.varbit, v + 1)
            addItemOrDrop(player, Items.WEEDS_6055)
            rewardXP(player, Skills.FARMING, 4.0)
            if (v + 1 >= RAKED) { sendMessage(player, "You successfully clear all the weeds."); return@queueScript stopExecuting(player) }
            return@queueScript delayScript(player, 3)
        }
    }

    private fun plant(player: Player, bed: Bed, seed: Int) {
        if (stage(player) < GATHERING) { sendMessage(player, "Nothing interesting happens."); return }
        val target = Bed.forSeed(seed)
        if (target != bed) {
            sendMessage(player, if (bed.isPot && target?.isPot == true) "These seeds need to be planted in the other plantpot." else "This isn't the right patch for that.")
            return
        }
        if (bed.isPot && vb(player, bed.varbit) == 0) { sendMessage(player, "This plantpot needs some compost in it first."); return }
        if (!bed.isPot && vb(player, bed.varbit) < RAKED) { sendMessage(player, "This patch needs weeding first."); return }
        if (GardenOfTranquility.bedPlanted(player, bed)) { sendMessage(player, "Something is already growing here."); return }
        val tool = if (bed == Bed.WHITE_TREE) Items.SPADE_952 else Items.SEED_DIBBER_5343
        if (!inInventory(player, tool)) { sendMessage(player, "You need a ${if (tool == Items.SPADE_952) "spade" else "seed dibber"} to plant that."); return }
        val count = bed.count.coerceAtMost(amountInInventory(player, seed))
        if (count < 1 || !removeItem(player, Item(seed, count))) return
        if (bed == Bed.WHITE_TREE) {
            animate(player, 830)
            addItem(player, Items.PLANT_POT_5350)
            sendMessage(player, "You plant the White Tree sapling in the White Tree patch.")
        } else {
            animate(player, 2291)
            val noun = if (bed.isPot) "plantpot" else "${bed.label} patch"
            sendMessage(player, "You plant $count seeds in the $noun.")
        }
        GardenOfTranquility.plant(player, bed)
    }

    private fun cutShoot(player: Player) {
        if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough inventory space to do that."); return }
        animate(player, CUT_SHOOT)
        addItem(player, Items.WHITE_TREE_SHOOT_6461)
        setVb(player, VB_DANTAERA, 2)
        sendMessage(player, "You cut a shoot from the White Tree.")
    }

    private fun fishWell(player: Player) {
        val chatter = listOf("la-de-da", "dum-de-dum", "Nice day for it.", "(whistles a happy tune)")
        lock(player, 8)
        animate(player, CAST_WELL)
        sendMessage(player, "You cast out your line into the well...")
        queueScript(player, 2) { stage ->
            when (stage) {
                0 -> { animate(player, FISH_WELL); sendMessage(player, "The hook catches onto something..."); return@queueScript delayScript(player, 2) }
                1 -> {
                    if (RandomFunction.random(2) == 0) sendChat(player, chatter.random())
                    return@queueScript delayScript(player, 2)
                }
                else -> {
                    if (RandomFunction.random(3) == 0) {
                        if (freeSlots(player) < 1) { sendMessage(player, "...but it drops back into the water with a splash."); return@queueScript stopExecuting(player) }
                        setVb(player, VB_WELL, 0)
                        addItem(player, Items.RING_OF_CHAROSA_6465)
                        sendItemDialogue(player, Items.RING_OF_CHAROSA_6465, "... and you retrieve the Ring of Charos.")
                    } else {
                        if (getAttribute(player, "garden:fished", 0) >= 3) sendChat(player, "oh come on...")
                        setAttribute(player, "garden:fished", getAttribute(player, "garden:fished", 0) + 1)
                        sendMessage(player, "...but it drops back into the water with a splash.")
                    }
                    return@queueScript stopExecuting(player)
                }
            }
        }
    }

    private fun listEntry(bed: Bed) = when (bed) {
        Bed.DELPHINIUM -> "delphiniums"
        Bed.SNOWDROP -> "snowdrops"
        Bed.VINE -> "Burthorpe vines"
        Bed.WHITE_TREE -> "a White Tree"
        Bed.PINK_ORCHID -> "pink orchids"
        Bed.YELLOW_ORCHID -> "yellow orchids"
        Bed.RED_ROSE -> "a red rosebush"
        Bed.WHITE_ROSE -> "a white rosebush"
        Bed.PINK_ROSE -> "a pink rosebush"
    }
}

/**
 * The Queen's list. Its text is on the OSRS wiki's Transcript:List page, which is not in the local archive; this is
 * the list's content (what goes in each of the garden's beds and who has it), not its wording.
 */
class ListReading : core.game.dialogue.DialogueFile() {
    private val pages = listOf(
        arrayOf("Queen Ellamaria's list:", "Delphiniums, from Falador.", "Pink and yellow orchids, from Morytania.", "Snowdrops, from Ardougne."),
        arrayOf("A White Tree.", "Red, pink and white rosebushes, from the Monastery.", "Burthorpe vines.", "Statues of Saradomin and of a Misthalin king.")
    )
    override fun handle(componentID: Int, buttonID: Int) {
        if (stage < pages.size) { player!!.dialogueInterpreter.sendDialogue(*pages[stage]); stage++ }
        else { end(); stage = core.tools.END_DIALOGUE }
    }
}
