package content.quest.mourningsendparti

import content.data.Quests
import content.skill.cooking.CookingRewrite
import content.quest.mourningsendparti.MourningsEndPartI.Companion.APPLE_BARREL
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BARREL
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BARREL_OF_NAPHTHA
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BELLOWS
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BLOODY_TOP
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BOOTS
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BUCKET
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BUCKET_OF_WATER
import content.quest.mourningsendparti.MourningsEndPartI.Companion.CLOAK
import content.quest.mourningsendparti.MourningsEndPartI.Companion.CRUNCHIES
import content.quest.mourningsendparti.MourningsEndPartI.Companion.DYE_SHEEP
import content.quest.mourningsendparti.MourningsEndPartI.Companion.FEATHER
import content.quest.mourningsendparti.MourningsEndPartI.Companion.FIXED_DEVICE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GAS_MASK
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GET_DISGUISE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GLOVES
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_AGREED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_FREE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_KNOWN
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_TICKLED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.INSIDE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.LETTER
import content.quest.mourningsendparti.MourningsEndPartI.Companion.NAPHTHA_APPLE_MIX
import content.quest.mourningsendparti.MourningsEndPartI.Companion.POISON
import content.quest.mourningsendparti.MourningsEndPartI.Companion.POISONED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.PREMADE_CRUNCHIES
import content.quest.mourningsendparti.MourningsEndPartI.Companion.RIPPED_TROUSERS
import content.quest.mourningsendparti.MourningsEndPartI.Companion.ROTTEN_APPLE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.ROTTEN_APPLES
import content.quest.mourningsendparti.MourningsEndPartI.Companion.SIEVE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.SOAP
import content.quest.mourningsendparti.MourningsEndPartI.Companion.STARTED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TARNISHED_KEY
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TOP
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TOXIC_NAPHTHA
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TOXIC_POWDER
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TROUSERS
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_AMMO
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_ELUNED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_GNOME
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_SHEEP_BLUE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_SHEEP_GREEN
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_SHEEP_RED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_SHEEP_YELLOW
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_STORES
import core.api.*
import core.api.utils.PlayerCamera
import core.game.event.DialogueCloseEvent
import core.game.event.EventHook
import core.game.interaction.InterfaceListener
import core.game.dialogue.DialogueLabeller
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics as Gfx

/**
 * Mourning's End Part I's objects, items and people: the roving elves' start, Arianwyn, the mourner on the pass and
 * what he drops, Tegid's soap, Oronwen's mending, the headquarters' door, trapdoor and torture room, the gnome and his
 * device, dyed bellows and toads, the four flocks, Elena's toxin and the three grain stores. Lines are in
 * [MourningsEndDialogues.kt].
 */
class MourningsEndListeners : InteractionListener {

    /** One colour of the device's ammunition: the dye, its bellows, its toad, the flock it suits. */
    class Colour(val label: String, val dye: Int, val bellows: Int, val toad: Int, val ammo: Int, val sheep: Int, val varbit: Int, val projectile: Int, val burst: Int)

    companion object {
        const val ELUNED = 1679
        const val ISLWYN = 1680
        const val ARIANWYN = 1202
        const val ORONWEN = 2353
        const val TEGID = 1213
        const val HEAD_MOURNER = 2372
        const val GNOME = 2649
        const val PASS_MOURNER = 2349
        const val DOOR_GUARD = 347
        const val SWAMP_TOAD = 1013

        const val RACK = 36309             // drawn from varbit 799: 9328 with the gnome, 9329 empty
        const val RACK_GNOME = 9328
        const val TORTURE_DOOR = 8788
        const val LAUNDRY_BASKET = 28761
        const val APPLE_PILE = 8809
        const val APPLE_PRESS = 8807
        /** West Ardougne's grain: the north-west house, upstairs in the church, outside the south-west house. */
        val GRAIN_STORES = intArrayOf(8801, 8802, 8803)

        /**
         * The flocks are Sheep Herder's, spawned as the cache's wrapper NPCs 292 to 295: each shows its faded form until
         * its varbit is set for a player, then the dyed one. The projectile and burst are the toad's own spotanims.
         */
        val COLOURS = arrayOf(
            Colour("red", 1763, 6085, 6090, 1, 292, VB_SHEEP_RED, 420, 421),
            Colour("green", 1771, 6088, 6092, 2, 293, VB_SHEEP_GREEN, 424, 425),
            Colour("blue", 1767, 6086, 6089, 3, 294, VB_SHEEP_BLUE, 418, 419),
            Colour("yellow", 1765, 6087, 6091, 4, 295, VB_SHEEP_YELLOW, 422, 423)
        )
        val SHEEP = COLOURS.map { it.sheep }.toIntArray()

        const val ELUNED_IN_LLETYA = 2376   // the form wrapper 2375 shows once varbit 797 is set
        const val BASEMENT_MOURNER = 2373
        const val TICKLER = 2374            // the mourner standing over the rack
        const val AIM_SCREEN = 264          // "paint_cannon": 1 aim left, 2 right, 3 up, 4 down, 5 FIRE!
        const val ANIM_FIRE = 2326
        const val ANIM_TICKLE = 2332
        const val ANIM_TREAD_APPLES = 2306
        const val ANIM_BELLOWS = 1026
        const val ANIM_TOAD_INFLATE = 1019
        const val GFX_BELLOWS = 241
        private const val YAW = "mourning:aim-yaw"
        private const val PITCH = "mourning:aim-pitch"
        private const val YAW_STEPS = 32
        /** How far the toad carries at each elevation, in tiles. */
        private val REACH = arrayOf(1..5, 3..10, 8..15)

        val BASEMENT: Location = Location.create(2044, 4649, 0)
        val GNOME_SPOT: Location = Location.create(2037, 4632, 0)

        private fun guard(player: Player, line: String) = sendNPCDialogue(player, DOOR_GUARD, line)

        /**
         * The headquarters' door, for whoever Biohazard's doctor rule does not cover. Returns false to leave the door to
         * Biohazard (leaving, the doctor, and everyone it turns away). In: the mourner's outfit and nothing else, once
         * Arianwyn has asked for it (the first time with the letter).
         */
        fun frontDoor(player: Player, door: Scenery): Boolean {
            val end = DoorActionHandler.getEndLocation(player, door)
            val leaving = if (door.location.y <= 3320) end.y < player.location.y else end.y > player.location.y
            if (leaving) return false
            val stage = MourningsEndPartI.stage(player)
            val dressed = stage >= GET_DISGUISE && MourningsEndPartI.wearingGear(player)
            val regulation = MourningsEndPartI.wearingOnlyGear(player)
            if (dressed && regulation && stage == GET_DISGUISE && inInventory(player, LETTER)) {
                MourningsEndPartI.setStage(player, INSIDE)
                guard(player, "A letter of recommendation? Another recruit, then. The head mourner is in the basement: take the trapdoor in the north-west corner.")
                handleAutowalkDoor(player, door)
                return true
            }
            if (!dressed) return false
            when {
                !regulation -> guard(player, "You should know better than to wear non-regulation gear. Lose it, and I will let it pass this time.")
                stage == GET_DISGUISE -> guard(player, "I don't know you. Where is your letter of recommendation?")
                else -> handleAutowalkDoor(player, door)
            }
            return true
        }

        /** The trapdoor to the basement: a mourner in the outfit, once Arianwyn has asked for it. */
        fun trapdoor(player: Player) {
            val dressed = MourningsEndPartI.stage(player) >= GET_DISGUISE && MourningsEndPartI.wearingGear(player)
            if (dressed) teleport(player, BASEMENT)
            else sendMessage(player, "The trapdoor is locked. Only the mourners go down there.")
        }

        /** The combat tab's first option with the device wielded opens the aiming screen, looking where the player faces. */
        @JvmStatic
        fun aimAndFire(player: Player): Boolean {
            if (!inEquipment(player, FIXED_DEVICE)) return false
            val facing = player.direction
            val yaw = Math.floorMod(Math.round(Math.atan2(facing.stepX.toDouble(), facing.stepY.toDouble()) / (2 * Math.PI) * YAW_STEPS).toInt(), YAW_STEPS)
            setAttribute(player, YAW, yaw)
            setAttribute(player, PITCH, 1)
            openInterface(player, AIM_SCREEN)
            aimCamera(player)
            return true
        }

        private fun aim(player: Player): Pair<Double, Double> {
            val angle = getAttribute(player, YAW, 0) * 2 * Math.PI / YAW_STEPS
            return Pair(Math.sin(angle), Math.cos(angle))
        }

        /** The view over the player's shoulder along the barrel, to where the toad would land. */
        private fun aimCamera(player: Player) {
            val (dx, dy) = aim(player)
            val reach = REACH[getAttribute(player, PITCH, 1)]
            val mid = (reach.first + reach.last) / 2.0
            val at = player.location
            val camera = PlayerCamera(player)
            camera.panTo(Math.round(at.x - dx * 2).toInt(), Math.round(at.y - dy * 2).toInt(), 420, 100)
            camera.rotateTo(Math.round(at.x + dx * mid).toInt(), Math.round(at.y + dy * mid).toInt(), 60, 100)
        }

        /** A button of the aiming screen: the four arrows turn and tilt the device, FIRE! looses the toad. */
        fun aimButton(player: Player, button: Int) {
            val yaw = getAttribute(player, YAW, 0)
            val pitch = getAttribute(player, PITCH, 1)
            when (button) {
                1 -> setAttribute(player, YAW, Math.floorMod(yaw - 1, YAW_STEPS))
                2 -> setAttribute(player, YAW, Math.floorMod(yaw + 1, YAW_STEPS))
                3 -> setAttribute(player, PITCH, minOf(pitch + 1, REACH.size - 1))
                4 -> setAttribute(player, PITCH, maxOf(pitch - 1, 0))
                5 -> {
                    val (dx, dy) = aim(player)
                    val reach = REACH[pitch]
                    val at = player.location
                    // the sheep in the line of fire: ahead, within a tile and a half of the line, at this elevation's reach
                    val sheep = findLocalNPCs(player, SHEEP, 16).filter {
                        val ox = (it.location.x - at.x).toDouble()
                        val oy = (it.location.y - at.y).toDouble()
                        val distance = Math.hypot(ox, oy)
                        ox * dx + oy * dy > 0 && Math.abs(ox * dy - oy * dx) <= 1.5 && distance >= reach.first - 0.5 && distance <= reach.last + 0.5
                    }.minByOrNull { it.location.getDistance(at) }
                    val mid = (reach.first + reach.last) / 2.0
                    val ground = Location.create(Math.round(at.x + dx * mid).toInt(), Math.round(at.y + dy * mid).toInt(), at.z)
                    closeInterface(player)
                    PlayerCamera(player).reset()
                    shoot(player, sheep, ground)
                    return
                }
                else -> return
            }
            aimCamera(player)
        }

        /**
         * Looses the loaded toad at a sheep, or at the ground where no sheep stands in the line of fire. The right colour
         * dyes that flock for this player; the wrong one, or a miss, wastes the toad.
         */
        fun shoot(player: Player, sheep: NPC?, ground: Location): Boolean {
            val colour = COLOURS.firstOrNull { it.ammo == getVarbit(player, VB_AMMO) }
            if (MourningsEndPartI.stage(player) != DYE_SHEEP) {
                sendMessage(player, "You have no reason to fire the device at anything.")
                return true
            }
            if (colour == null) {
                sendMessage(player, "The device is not loaded. Use a dyed toad on it first.")
                return true
            }
            setVarbit(player, VB_AMMO, 0, true)
            animate(player, ANIM_FIRE)
            if (sheep == null) {
                spawnProjectile(player.location, ground, colour.projectile, 40, 0, 30, 60, 15)
                runTask(player, 2) { sendGraphics(colour.burst, ground) }
                sendMessage(player, "The toad sails off and bursts on the grass. You hit nothing.")
                return true
            }
            face(player, sheep)
            spawnProjectile(player, sheep, colour.projectile)
            runTask(player, 2) {
                sendGraphics(colour.burst, sheep.location)
                val flock = COLOURS.first { it.sheep == sheep.id }
                when {
                    getVarbit(player, flock.varbit) == 1 -> sendMessage(player, "The toad bursts over the sheep, but this flock is already freshly dyed.")
                    flock !== colour -> sendMessage(player, "The toad bursts over the sheep, but it is the wrong colour for this flock and the dye does not take.")
                    else -> {
                        setVarbit(player, flock.varbit, 1, true)
                        sendMessage(player, "The toad bursts over the sheep and the whole flock is ${flock.label} again.")
                        if (MourningsEndPartI.sheepDyed(player) == 4) sendMessage(player, "All four flocks are dyed. The head mourner will want to know.")
                    }
                }
            }
            return true
        }

        /** The first sight of the torture room: the camera goes to the rack while the mourner works on the gnome's feet. */
        fun tortureScene(player: Player) {
            if (MourningsEndPartI.stage(player) != DYE_SHEEP || getVarbit(player, VB_GNOME) >= GNOME_FREE) return
            if (getAttribute(player, "/save:mourning:seen-torture", false)) return
            setAttribute(player, "/save:mourning:seen-torture", true)
            lock(player, 8)
            val camera = PlayerCamera(player)
            camera.panTo(2037, 4633, 330, 100)
            camera.rotateTo(2035, 4630, 110, 100)
            val tickler = findLocalNPCs(player, intArrayOf(TICKLER), 10).firstOrNull()
            if (tickler != null) {
                tickler.faceLocation(Location.create(2035, 4630, 0))
                animate(tickler, ANIM_TICKLE)
                sendChat(tickler, "Tell us how to mend it, gnome!")
            }
            runWorldTask(3) {
                if (tickler != null) animate(tickler, ANIM_TICKLE)
                sendMessage(player, "The gnome shrieks with helpless laughter, and says nothing.")
            }
            runWorldTask(7) { PlayerCamera(player).reset() }
        }

        /** The camera closes on whoever is speaking and returns when the conversation ends. */
        fun closeUp(player: Player, speaker: NPC) {
            val camera = PlayerCamera(player)
            camera.panTo(player.location.x, player.location.y, 300, 100)
            camera.rotateTo(speaker.location.x, speaker.location.y, 110, 100)
            player.hook(Event.DialogueClosed, object : EventHook<DialogueCloseEvent> {
                override fun process(entity: Entity, event: DialogueCloseEvent) {
                    val you = entity as Player
                    you.unhook(this)
                    PlayerCamera(you).reset()
                }
            })
        }

        /** Oronwen has the trousers on her table (the time she will be done, in seconds since 1970; 0 when she has none). */
        const val MENDING = "/save:mourning:mending"

        /** Tegid talks about his soap while the bloodied top needs washing (asked by Eadgar's Ruse, which owns his talk-to). */
        fun wantsSoap(player: Player) = MourningsEndPartI.stage(player) == GET_DISGUISE &&
            hasAnItem(player, BLOODY_TOP).exists() && !hasAnItem(player, SOAP).exists()

        private fun swap(player: Player, from: Int, to: Int): Boolean = removeItem(player, Item(from)) && addItem(player, to)
    }

    override fun defineListeners() {
        // The roving elves start the quest; everything else they do is their own dialogue
        on(intArrayOf(ELUNED, ISLWYN), IntType.NPC, "talk-to") { player, node ->
            val stage = MourningsEndPartI.stage(player)
            val quest = player.questRepository.getQuest(Quests.MOURNINGS_END_PART_I)
            if (stage == STARTED || (stage == 0 && quest != null && quest.hasRequirements(player))) DialogueLabeller.open(player, RovingElfStartDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        // Eluned stands in Lletya for those she has led there, with the same services as in the woods
        on(ELUNED_IN_LLETYA, IntType.NPC, "talk-to") { player, node ->
            player.dialogueInterpreter.open(ELUNED, node)
            return@on true
        }
        on(ARIANWYN, IntType.NPC, "talk-to") { player, node ->
            // once this quest is done he speaks for Mourning's End Part II
            if (MourningsEndPartI.stage(player) >= MourningsEndPartI.COMPLETE) DialogueLabeller.open(player, content.quest.mourningsendpartii.ArianwynTempleDialogue(), node as NPC)
            else DialogueLabeller.open(player, ArianwynDialogue(), node as NPC)
            return@on true
        }

        // The disguise: the letter, Tegid's soap, Oronwen's mending
        on(LETTER, IntType.ITEM, "read") { player, _ ->
            sendDialogueLines(player, "To the head mourner, West Ardougne.", "The bearer is a loyal and capable recruit, sent to you from", "the pass to strengthen the death guard. Put him to work.")
            return@on true
        }
        // Tegid's talk-to belongs to Eadgar's Ruse, which asks wantsSoap
        on(LAUNDRY_BASKET, IntType.SCENERY, "search") { player, _ ->
            val stage = MourningsEndPartI.stage(player)
            if (stage in GET_DISGUISE until MourningsEndPartI.COMPLETE && !hasAnItem(player, SOAP).exists()) openDialogue(player, LaundryBasketDialogue(), NPC(TEGID))
            else sendMessage(player, "You search the laundry basket but find nothing of interest.")
            return@on true
        }
        onUseWith(IntType.ITEM, SOAP, BLOODY_TOP) { player, _, _ ->
            if (!inInventory(player, BUCKET_OF_WATER)) {
                sendMessage(player, "You need a bucket of water to wash the top in.")
            } else if (removeItem(player, Item(BLOODY_TOP)) && removeItem(player, Item(BUCKET_OF_WATER))) {
                addItem(player, TOP)
                addItem(player, BUCKET)
                sendMessage(player, "You scrub the top with Tegid's soap. The blood lifts out and washes away.")
            }
            return@onUseWith true
        }
        on(ORONWEN, IntType.NPC, "talk-to") { player, node ->
            val mending = getAttribute(player, MENDING, 0) != 0
            if (mending || (MourningsEndPartI.stage(player) == GET_DISGUISE && hasAnItem(player, RIPPED_TROUSERS).exists() && !hasAnItem(player, TROUSERS).exists()))
                DialogueLabeller.open(player, OronwenMendDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }

        // The basement: the head mourner, the torture room and its gnome
        on(HEAD_MOURNER, IntType.NPC, "talk-to") { player, node ->
            // Mourning's End Part II: the key is back from the locksmith
            if (MourningsEndPartI.wearingGear(player) && content.quest.mourningsendpartii.MourningsEndPartII.stage(player) in 1..99)
                DialogueLabeller.open(player, content.quest.mourningsendpartii.EssylltTempleDialogue(), node as NPC)
            else DialogueLabeller.open(player, HeadMournerDialogue(), node as NPC)
            return@on true
        }
        on(TORTURE_DOOR, IntType.SCENERY, "open") { player, node ->
            val door = node.asScenery()
            val entering = DoorActionHandler.getEndLocation(player, door).y < player.location.y
            if (entering && !inInventory(player, TARNISHED_KEY)) {
                sendMessage(player, "The door is locked.")
                return@on true
            }
            handleAutowalkDoor(player, door)
            if (entering) runTask(player, 2) { tortureScene(player) }
            return@on true
        }
        on(intArrayOf(RACK, RACK_GNOME), IntType.SCENERY, "talk-to") { player, _ ->
            openDialogue(player, GnomeRackDialogue(), NPC(GNOME))
            return@on true
        }
        on(intArrayOf(RACK, RACK_GNOME), IntType.SCENERY, "release") { player, _ ->
            when {
                MourningsEndPartI.stage(player) != DYE_SHEEP || getVarbit(player, VB_GNOME) < GNOME_AGREED ->
                    sendMessage(player, "The mourners would want to know why you let their gnome go.")
                getVarbit(player, VB_GNOME) >= GNOME_FREE -> sendMessage(player, "The rack is empty.")
                !inInventory(player, TARNISHED_KEY) -> sendMessage(player, "The straps are locked. You need the tarnished key.")
                else -> {
                    setVarbit(player, VB_GNOME, GNOME_FREE, true)
                    sendMessage(player, "You unlock the straps and help the gnome down from the rack.")
                }
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, FEATHER, RACK, RACK_GNOME) { player, _, _ ->
            val gnome = getVarbit(player, VB_GNOME)
            when {
                MourningsEndPartI.stage(player) != DYE_SHEEP -> sendMessage(player, "Nothing interesting happens.")
                gnome >= GNOME_FREE -> sendMessage(player, "The rack is empty.")
                gnome >= GNOME_TICKLED -> sendMessage(player, "The gnome has had more than enough tickling.")
                gnome < GNOME_KNOWN -> sendMessage(player, "You tickle the gnome's feet. He squeals, but says nothing useful. Perhaps you should talk to him first.")
                !inInventory(player, CRUNCHIES) && !inInventory(player, PREMADE_CRUNCHIES) -> {
                    animate(player, ANIM_TICKLE)
                    sendMessage(player, "You tickle the gnome's feet. He howls, but will not give in. Something he loves might tip the balance.")
                }
                else -> {
                    animate(player, ANIM_TICKLE)
                    setVarbit(player, VB_GNOME, GNOME_TICKLED, true)
                    sendNPCDialogue(player, GNOME, "Hahaha! Stop! Stop it! Are those... toad crunchies? Alright! Alright, I'll talk!")
                }
            }
            return@onUseWith true
        }
        on(GNOME, IntType.NPC, "talk-to") { player, node ->
            if (MourningsEndPartI.stage(player) == DYE_SHEEP && getVarbit(player, VB_GNOME) >= GNOME_FREE) DialogueLabeller.open(player, FreedGnomeDialogue(), node as NPC)
            else sendMessage(player, "The gnome has nothing to say to you.")
            return@on true
        }

        // Ammunition: dye on empty ogre bellows, the bellows on a swamp toad, the toad into the device
        onUseWith(IntType.ITEM, COLOURS.map { it.dye }.toIntArray(), BELLOWS) { player, used, _ ->
            val colour = COLOURS.first { it.dye == used.id }
            if (removeItem(player, Item(colour.dye)) && swap(player, BELLOWS, colour.bellows)) sendMessage(player, "You pour the ${colour.label} dye into the bellows.")
            return@onUseWith true
        }
        onUseWith(IntType.NPC, COLOURS.map { it.bellows }.toIntArray(), SWAMP_TOAD) { player, used, toad ->
            val colour = COLOURS.first { it.bellows == used.id }
            if (freeSlots(player) < 1) {
                sendMessage(player, "You have no room to carry a toad.")
            } else if (swap(player, colour.bellows, BELLOWS)) {
                addItem(player, colour.toad)
                visualize(player, ANIM_BELLOWS, Gfx(GFX_BELLOWS, 80))
                animate(toad.asNpc(), ANIM_TOAD_INFLATE)
                sendMessage(player, "You puff the dye into the toad. It swells up, bright ${colour.label}.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, COLOURS.map { it.toad }.toIntArray(), FIXED_DEVICE) { player, used, _ ->
            val colour = COLOURS.first { it.toad == used.id }
            if (getVarbit(player, VB_AMMO) != 0) {
                sendMessage(player, "The device is already loaded.")
            } else if (removeItem(player, Item(colour.toad))) {
                setVarbit(player, VB_AMMO, colour.ammo, true)
                sendMessage(player, "You load the ${colour.label} toad into the device.")
            }
            return@onUseWith true
        }
        on(FIXED_DEVICE, IntType.ITEM, "empty") { player, _ ->
            val colour = COLOURS.firstOrNull { it.ammo == getVarbit(player, VB_AMMO) }
            if (colour == null) {
                sendMessage(player, "The device is empty.")
            } else if (!addItem(player, colour.toad)) {
                sendMessage(player, "You have no room to carry the toad.")
            } else {
                setVarbit(player, VB_AMMO, 0, true)
                sendMessage(player, "You take the ${colour.label} toad out of the device.")
            }
            return@on true
        }
        // The device can also be pointed straight at a sheep
        onUseWith(IntType.NPC, FIXED_DEVICE, *SHEEP) { player, _, with ->
            shoot(player, with.asNpc(), with.location)
            return@onUseWith true
        }

        // Elena's toxin: rotten apples mashed in the orchard's press, naphtha, her sieve, a range
        on(APPLE_PILE, IntType.SCENERY, "take-from") { player, _ ->
            if (addItem(player, ROTTEN_APPLE)) sendMessage(player, "You take a rotten apple from the pile.")
            else sendMessage(player, "You have no room for a rotten apple.")
            return@on true
        }
        onUseWith(IntType.SCENERY, BARREL, APPLE_PILE) { player, _, _ ->
            if (swap(player, BARREL, ROTTEN_APPLES)) sendMessage(player, "You fill the barrel with rotten apples.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, ROTTEN_APPLES, APPLE_PRESS) { player, _, _ ->
            if (swap(player, ROTTEN_APPLES, APPLE_BARREL)) {
                animate(player, ANIM_TREAD_APPLES)
                sendMessage(player, "You tip the apples into the press and tread them down. The mush runs back into your barrel.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, BARREL_OF_NAPHTHA, APPLE_BARREL) { player, _, _ ->
            if (removeItem(player, Item(BARREL_OF_NAPHTHA)) && swap(player, APPLE_BARREL, NAPHTHA_APPLE_MIX)) {
                addItemOrDrop(player, BARREL)
                sendMessage(player, "You pour the naphtha over the apple mush.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, SIEVE, NAPHTHA_APPLE_MIX) { player, _, _ ->
            if (swap(player, NAPHTHA_APPLE_MIX, TOXIC_NAPHTHA)) sendMessage(player, "You strain the mix through the sieve. What is left in the barrel is toxic naphtha.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, TOXIC_NAPHTHA, *CookingRewrite.COOKING_OBJs.distinct().toIntArray()) { player, _, with ->
            if (with.name.lowercase().contains("fire")) {
                if (removeItem(player, Item(TOXIC_NAPHTHA))) {
                    impact(player, 10)
                    sendMessage(player, "The naphtha catches on the open flame and the barrel explodes!")
                }
            } else if (freeSlots(player) < 2) {
                sendMessage(player, "You need two free inventory spaces for what the barrel will leave.")
            } else if (removeItem(player, Item(TOXIC_NAPHTHA))) {
                addItem(player, TOXIC_POWDER, 2)
                addItem(player, BARREL)
                sendMessage(player, "You heat the barrel gently on the range. The naphtha boils away and leaves two heaps of toxic powder.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, TOXIC_POWDER, *GRAIN_STORES) { player, _, with ->
            val store = VB_STORES[GRAIN_STORES.indexOf(with.id)]
            when {
                MourningsEndPartI.stage(player) != POISON -> sendMessage(player, "You have no reason to poison the grain.")
                getVarbit(player, store) == 1 -> sendMessage(player, "You have already poisoned this grain store.")
                removeItem(player, Item(TOXIC_POWDER)) -> {
                    setVarbit(player, store, 1, true)
                    sendMessage(player, "You sprinkle the toxic powder over the grain.")
                    if (MourningsEndPartI.storesPoisoned(player) >= 2) {
                        MourningsEndPartI.setStage(player, POISONED)
                        sendMessage(player, "Two of the three stores are poisoned. The head mourner will want to know.")
                    }
                }
            }
            return@onUseWith true
        }
    }
}

/**
 * The mourners crossing the Arandar pass. Each carries a draught that drops an attacker's combat stats to 20, and, for
 * someone Arianwyn has sent, leaves behind whichever parts of the outfit and the letter that player lacks.
 */
class PassMournerBehavior : NPCBehavior(MourningsEndListeners.PASS_MOURNER) {
    override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val player = attacker as? Player ?: return
        if (getAttribute(player, "mourning:sapped", 0) > GameWorld.ticks) return
        setAttribute(player, "mourning:sapped", GameWorld.ticks + 200)
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)) {
            if (player.skills.getLevel(skill) > 20) player.skills.setLevel(skill, 20)
        }
        if (player.skills.lifepoints > 20) player.skills.lifepoints = 20
        if (player.skills.prayerPoints > 20.0) player.skills.prayerPoints = 20.0
        sendMessage(player, "The mourner throws a vial at you. You feel your strength drain away.")
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        val stage = MourningsEndPartI.stage(player)
        if (stage < GET_DISGUISE) return
        fun lacks(vararg ids: Int) = ids.none { hasAnItem(player, it).exists() }
        val drops = ArrayList<Int>()
        for (piece in intArrayOf(GAS_MASK, GLOVES, BOOTS, CLOAK)) if (lacks(piece)) drops.add(piece)
        if (lacks(BLOODY_TOP, TOP)) drops.add(BLOODY_TOP)
        if (lacks(RIPPED_TROUSERS, TROUSERS)) drops.add(RIPPED_TROUSERS)
        if (stage == GET_DISGUISE && lacks(LETTER)) drops.add(LETTER)
        for (drop in drops) produceGroundItem(player, drop, 1, self.location)
        if (drops.isNotEmpty()) sendMessage(player, "The mourner's gear lies where he fell. The top is bloodied and the trousers are ripped.")
    }
}

/** The aiming screen of the fixed device. */
class AimScreenListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(MourningsEndListeners.AIM_SCREEN) { player, _, _, buttonID, _, _ ->
            MourningsEndListeners.aimButton(player, buttonID)
            return@on true
        }
        onClose(MourningsEndListeners.AIM_SCREEN) { player, _ ->
            PlayerCamera(player).reset()
            return@onClose true
        }
    }
}

/**
 * The gnome off his rack. One NPC stands beside it for good; a player sees him only between releasing him and the end of
 * the sheep job (the cache draws the rack itself, with or without him, from varbit 799).
 */
class FreedGnomeNPC : NPC(MourningsEndListeners.GNOME, MourningsEndListeners.GNOME_SPOT) {
    init {
        isWalks = false
        isRespawn = false
    }

    override fun isHidden(player: Player): Boolean =
        super.isHidden(player) || MourningsEndPartI.stage(player) != DYE_SHEEP || getVarbit(player, VB_GNOME) < GNOME_FREE
}

/** The level 108 mourners of the basement leave alone anyone in the full mourner outfit, and go for everyone else. */
class BasementMournerBehavior : NPCBehavior(MourningsEndListeners.BASEMENT_MOURNER) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        !(target is Player && MourningsEndPartI.wearingGear(target))
}
