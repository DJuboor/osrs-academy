package content.minigame.roguesden

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.ForceMovement
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.GroundSpawnLoader
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Player animations: pendulum/floor-blade knockdown 760 (HUMAN_SIDESTEP_FALL), wall-blade dodge 1110
 *   (AGILITYARENA_DARTDUCK), ledge walk 756, beam walk 762, gallery passage 1110, ladder 827. Trap/search/safe anims
 *   are named in RuneLite gameval (2195-2249, 1111-1114).
 * - Flash powder spotanim 408 (gameval ROGUESDEN_FLASH_POWDER; assumed equal in 530).
 * - Door one-way sides (own tile -> beyond for grills, shortcut and puzzle doors; beyond -> own for gallery doors)
 *   follow luna-rs's port; the decoded rotations agree with its geometry.
 * - Obstacle costs from the 2009 RS wiki table (ledge 5, bridge 2/tile, bars 5, blades 3, door 10); OSRS uses 4/7
 *   for ledges.
 * - XP region fractions from luna-rs (OSRS-measured), not 2009.
 * - Safe prize split 3/8 kit, 4/8 crate, 1/8 uncut gem (gem weight a guess; the 2009 wiki lists gems as an outcome
 *   without a rate).
 * - The crate is OSRS's 2017 mechanism; built as a dialogue choice with a saved pending count
 *   (no cache item). 2009 itself gave a random piece.
 * - Guard sight 4, daze 8 ticks, throw range 7.
 */

private const val GRILL_LIFT = 2216
private const val CONTORTION = 2240
private const val LEDGE_WALK = 756
private const val BEAM_WALK = 762
private const val KNOCKED_DOWN = 760
private const val DUCK = 1110
private const val CLIMB_DOWN = 827
private const val CRACK_START = 2247
private const val CRACK_MID = 2248
private const val SPIKED = 1113
private const val SPIKED_BACK = 1114
private const val FLASH_GFX = 408

/** Through a wall object or a short stretch of floor, at a walk, the player locked until there. */
private fun walkThrough(player: Player, from: Location, to: Location, anim: Int = -1, after: () -> Unit = {}) {
    val ticks = maxOf(1, from.getDistance(to).toInt())
    player.lock(ticks + 1)
    if (anim == -1) ForceMovement.run(player, from, to) else ForceMovement.run(player, from, to, Animation(anim), ForceMovement.WALKING_SPEED * ticks)
    runWorldTask(ticks + 1) { after() }
}

/**
 * Every object, item and person of the Rogues' Den: the lobby's safes, Brian and his jewel, the maze's doorway, grills,
 * doors, passages, gallery, ledges, bars, traps, puzzle doors and the centre's safes, and the rogue kit.
 */
class RoguesDenListeners : InteractionListener {
    override fun defineListeners() {
        on(RoguesDen.BRIAN, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, BrianDialogue(), node)
            return@on true
        }
        on(RoguesDen.BRIAN, IntType.NPC, "quick-start") { player, node ->
            openDialogue(player, BrianDialogue(quick = true), node)
            return@on true
        }
        on(RoguesDen.JEWEL, IntType.ITEM, "activate") { player, _ ->
            openDialogue(player, MysticJewelDialogue())
            return@on true
        }
        on(RoguesDen.JEWEL, IntType.ITEM, "drop") { player, node ->
            if (RoguesDen.run(player) != null) {
                sendMessage(player, "You don't want to lose that in here!")
            } else if (removeItem(player, node.asItem())) {
                sendMessage(player, "The jewel vanishes as it leaves your hand.")
            }
            return@on true
        }
        on(RoguesDen.ROGUE_KIT, IntType.ITEM, "build") { player, _ ->
            openDialogue(player, RogueKitDialogue())
            return@on true
        }

        // the doorway into the maze: the jewel and nothing else
        on(7256, IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            if (RoguesDen.run(player) != null || player.location != door.location) {
                sendMessage(player, "The door won't open!")
                return@on true
            }
            if (RoguesDen.missingSkill(player) != null) {
                openDialogue(player, BrianDialogue())
                return@on true
            }
            val entry = if (!RoguesDen.hasAccess(player)) RoguesDen.Entry.NO_JEWEL else RoguesDen.entryCheck(player)
            if (entry != RoguesDen.Entry.OK) {
                openDialogue(player, BrianDoorwayDialogue(entry))
                return@on true
            }
            RoguesDenMap.ensureLoaded()
            RoguesDen.enter(player)
            animateScenery(door, GRILL_LIFT) // the doorway is the grills' model, so its bars lift with theirs
            walkThrough(player, door.location, RoguesDenMap.beyond(door))
            return@on true
        }

        // grills open one way: from their own tile into the tile beyond
        on(7255, IntType.SCENERY, "open") { player, node ->
            val grill = node as Scenery
            if (player.location != grill.location) {
                sendMessage(player, "The grill won't open from this side.")
                return@on true
            }
            animateScenery(grill, GRILL_LIFT)
            walkThrough(player, grill.location, RoguesDenMap.beyond(grill))
            return@on true
        }

        // the 80 Thieving shortcut's locked doors: from their own side, 10 Thieving points to pick
        on(7246, IntType.SCENERY, "pick-lock") { player, node ->
            val door = node as Scenery
            val run = RoguesDen.run(player) ?: return@on true
            if (player.location != door.location) {
                sendMessage(player, "The door won't open!")
                return@on true
            }
            if (player.skills.getStaticLevel(Skills.THIEVING) < RoguesDen.SHORTCUT_LEVEL) {
                sendMessage(player, "You need a base Thieving level of ${RoguesDen.SHORTCUT_LEVEL} to unlock this door.")
                return@on true
            }
            if (!RoguesDen.spend(player, Skills.THIEVING, RoguesDen.SHORTCUT_COST)) {
                RoguesDen.fail(player, "You set off a trap in the lock!", SPIKED)
                return@on true
            }
            if (!run.leaving) {
                sendMessage(player, "You pick the lock.")
                walkThrough(player, door.location, RoguesDenMap.beyond(door))
            }
            return@on true
        }

        // the viewing gallery's doors, in from the maze only, which gives up the run's progress
        on(7222, IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            val run = RoguesDen.run(player) ?: return@on true
            if (door.location == RoguesDen.SEALED_DOOR || player.location != RoguesDenMap.beyond(door)) {
                sendMessage(player, "The door won't open!")
                return@on true
            }
            run.forfeited = true
            walkThrough(player, RoguesDenMap.beyond(door), door.location)
            return@on true
        }

        // the gallery: up a passage to a ladder above, and down the ladder to the passage again
        on(7220, IntType.SCENERY, "enter") { player, node ->
            val passage = node as Scenery
            if (RoguesDen.run(player) == null || player.location != RoguesDenMap.beyond(passage)) return@on true
            val landing = galleryLanding(passage) ?: return@on true
            player.lock(2)
            player.animate(Animation(DUCK))
            runTask(player, 1) { player.properties.teleportLocation = landing }
            return@on true
        }
        on(7221, IntType.SCENERY, "climb-down") { player, node ->
            if (RoguesDen.run(player) == null) return@on true
            val below = node.location.transform(0, 0, -1)
            val passage = (listOf(below) + Direction.values().filter { it.stepX == 0 || it.stepY == 0 }.map { below.transform(it) })
                .flatMap { RoguesDenMap.objectsAt(it) }.firstOrNull { it.id == 7220 } ?: return@on true
            player.lock(2)
            player.animate(Animation(CLIMB_DOWN))
            runTask(player, 1) { player.properties.teleportLocation = RoguesDenMap.beyond(passage) }
            return@on true
        }

        // the passages through the maze's walls, in pairs: in at one, out beyond the other
        on(7219, IntType.SCENERY, "enter") { player, node ->
            val passage = node as Scenery
            if (RoguesDen.run(player) == null || player.location != RoguesDenMap.beyond(passage)) return@on true
            val toward = RoguesDenMap.facing(passage.rotation + 2)
            val partner = RoguesDenMap.objectsAt(passage.location.transform(toward, 2)).firstOrNull { it.id == 7219 } ?: return@on true
            walkThrough(player, player.location, RoguesDenMap.beyond(partner))
            return@on true
        }

        // contortion bars: 5 Agility, one player at a time
        on(7251, IntType.SCENERY, "enter") { player, node ->
            val bars = node as Scenery
            val ends = barEnds(bars)
            if (RoguesDen.run(player) == null || player.location !in ends) return@on true
            if ((barsBusy[bars.location] ?: 0) > GameWorld.ticks) return@on true
            if (!RoguesDen.spend(player, Skills.AGILITY, RoguesDen.BARS_COST)) {
                sendMessage(player, "You don't have enough Agility skill left!")
                return@on true
            }
            barsBusy[bars.location] = GameWorld.ticks + 3
            val far = ends.first { it != player.location }
            player.lock(4)
            ForceMovement.run(player, player.location, far, Animation(CONTORTION), 60)
            return@on true
        }

        // the hand-hold ledges and the beam
        on(intArrayOf(7239, 7240), IntType.SCENERY, "climb") { player, node ->
            val ledge = RoguesDenMap.LEDGES.firstOrNull { node.location in it.tiles } ?: return@on true
            if (RoguesDen.run(player) == null || player.location !in ledge.ends) return@on true
            val forward = player.location == ledge.ends[0]
            val far = ledge.ends[if (forward) 1 else 0]
            if (!RoguesDen.spend(player, Skills.AGILITY, ledge.cost)) {
                RoguesDen.fail(player, "You lose your grip and fall!", SPIKED_BACK)
                return@on true
            }
            val tiles = ledge.tiles.size + 1
            player.lock(tiles + 1)
            ForceMovement.run(player, player.location, far, Animation(if (ledge.beam) BEAM_WALK else LEDGE_WALK), ForceMovement.WALKING_SPEED * tiles * 2)
            return@on true
        }

        // searching a trap: 1 Thieving, then it's safe for this player until they move on
        on(RoguesDenMap.Trap.values().map { it.id }.toIntArray(), IntType.SCENERY, "search") { player, node ->
            search(player, node as Scenery)
            return@on true
        }

        // the two puzzle doors open from their own side once solved
        on(7232, IntType.SCENERY, "open") { player, node ->
            if (RoguesDen.run(player) == null) return@on true
            if (player.location != node.location) sendMessage(player, "The door won't open!") else RoguesDenPuzzles.openDials(player)
            return@on true
        }
        on(7234, IntType.SCENERY, "open") { player, node ->
            if (RoguesDen.run(player) == null) return@on true
            if (player.location != node.location) sendMessage(player, "The door won't open!") else RoguesDenPuzzles.openMosaic(player)
            return@on true
        }

        // the centre's safes: a roll on the player's Thieving, then out of the maze with the prize or without
        on(7237, IntType.SCENERY, "crack") { player, node ->
            val run = RoguesDen.run(player) ?: return@on true
            if (run.leaving) return@on true
            run.leaving = true
            player.walkingQueue.reset()
            player.lock(5)
            face(player, node)
            submitIndividualPulse(player, object : Pulse(1) {
                var t = 0
                override fun pulse(): Boolean {
                    when (++t) {
                        1 -> {
                            sendMessage(player, "You start cracking the safe.")
                            player.animate(Animation(CRACK_START))
                        }
                        2 -> player.animate(Animation(CRACK_MID))
                        3 -> {
                            val prize = RoguesDen.safeRoll(player)
                            if (prize == RoguesDen.Prize.NOTHING) {
                                sendMessage(player, "You slip and trigger a trap!")
                                player.animate(Animation(SPIKED))
                            } else {
                                sendMessage(player, "You get some loot.")
                                RoguesDen.pay(player, prize)
                            }
                        }
                        4 -> {
                            RoguesDen.leave(player, RoguesDen.Exit.SAFE)
                            return true
                        }
                    }
                    return false
                }
            })
            return@on true
        }

        // the lobby's four safes: 50 Thieving, 70 XP, coins or an uncut gem; a slip springs a trap (rates as before)
        on(7236, IntType.SCENERY, "crack") { player, node ->
            crackLobbySafe(player, node as Scenery)
            return@on true
        }
    }

    override fun defineDestinationOverrides() {
        setDest(IntType.SCENERY, intArrayOf(7251), "enter") { e, node ->
            barEnds(node as Scenery).minByOrNull { it.getDistance(e.location) } ?: node.location
        }
        setDest(IntType.SCENERY, intArrayOf(7239, 7240), "climb") { e, node ->
            RoguesDenMap.LEDGES.firstOrNull { node.location in it.tiles }?.ends?.minByOrNull { it.getDistance(e.location) } ?: node.location
        }
        setDest(IntType.SCENERY, RoguesDenMap.Trap.values().map { it.id }.toIntArray(), "search") { e, node ->
            searchSpot(e, node as Scenery)
        }
    }

    companion object {
        val barsBusy = HashMap<Location, Int>()

        fun barEnds(bars: Scenery): List<Location> =
            if (bars.rotation % 2 == 1) listOf(bars.location.transform(-1, 0, 0), bars.location.transform(1, 0, 0))
            else listOf(bars.location.transform(0, -1, 0), bars.location.transform(0, 1, 0))

        /** A floor tile beside the gallery ladder above [passage]. */
        fun galleryLanding(passage: Scenery): Location? {
            val up = passage.location.transform(0, 0, 1)
            val cardinal = Direction.values().filter { it.stepX == 0 || it.stepY == 0 }
            val ladder = (listOf(up) + cardinal.map { up.transform(it) }).firstOrNull { tile ->
                RoguesDenMap.objectsAt(tile).any { it.id == 7221 }
            } ?: return null
            return cardinal.map { ladder.transform(it) }.firstOrNull { tile -> cardinal.any { it.canMove(tile.transform(it)) } }
        }

        /**
         * Where a player stands to search a trap, marking it as the one being searched so it doesn't fire under them
         * while they walk up: a wall trap from the tile it faces, a floor trap from the nearest tile beside it that
         * isn't a trap itself.
         */
        fun searchSpot(e: Entity, trap: Scenery): Location {
            val run = (e as? Player)?.let { RoguesDen.run(it) }
            run?.searching = trap.location
            run?.searchingUntil = GameWorld.ticks + 15
            val placed = RoguesDenMap.trapsAt[trap.location] ?: return trap.location
            if (placed.type.wall) return placed.triggers.first()
            val cardinal = Direction.values().filter { it.stepX == 0 || it.stepY == 0 }
            return cardinal.map { trap.location.transform(it) }
                .filter { it !in RoguesDenMap.traps && it in RoguesDenMap.regions }
                .minByOrNull { it.getDistance(e.location) } ?: trap.location
        }

        fun search(player: Player, trap: Scenery) {
            val run = RoguesDen.run(player) ?: return
            val placed = RoguesDenMap.trapsAt[trap.location] ?: return
            if (run.leaving) return
            if (trap.location in run.disarmed) {
                sendMessage(player, "You've already disarmed this trap.")
                return
            }
            player.walkingQueue.reset()
            face(player, trap)
            if (!RoguesDen.spend(player, Skills.THIEVING, 1)) {
                run.searching = null
                RoguesDen.fail(player, if (placed.type.wall) "You triggered a wall trap!" else "You triggered a floor trap!", placed.type.playerAnim, placed)
                return
            }
            player.lock(3)
            player.animate(Animation(placed.type.searchAnim))
            runTask(player, 2) {
                run.disarmed[trap.location] = placed.triggers
                run.searching = null
                sendMessage(player, "You temporarily disarm the trap!")
            }
        }

        /**
         * The lobby safe's loot, as this world paid it before the maze (ThievingGuidePlugin): half the time 20 or 40
         * coins, half the time an uncut sapphire, emerald or ruby, or a diamond (8%, else 20 coins). Kept as it was
         * so no account loses anything.
         */
        fun lobbyLoot(): Item {
            if (RandomFunction.random(2) == 0) return Item(995, if (RandomFunction.random(2) == 0) 20 else 40)
            return when (RandomFunction.random(4)) {
                0 -> Item(1623)
                1 -> Item(1621)
                2 -> Item(1619)
                else -> if (RandomFunction.random(100) < 8) Item(1617) else Item(995, 20)
            }
        }

        /** The lobby safe's success, as this world had it: a stethoscope narrows the margin. */
        fun lobbySuccessPercent(level: Int, stethoscope: Boolean): Double =
            Math.ceil((level * 50.0 - 50.0 * (if (stethoscope) 8 else 17)) / 50.0 / 3.0 * 4.0)

        fun crackLobbySafe(player: Player, safe: Scenery) {
            if (player.skills.getLevel(Skills.THIEVING) < 50) {
                sendMessage(player, "You need to be level 50 thief to crack this safe.")
                return
            }
            if (player.inventory.freeSlots() == 0) {
                sendMessage(player, "Not enough inventory space.")
                return
            }
            val stethoscope = player.inventory.contains(5560, 1)
            val success = lobbySuccessPercent(player.skills.getLevel(Skills.THIEVING), stethoscope) >= RandomFunction.random(99)
            player.lock(4)
            sendMessage(player, "You start cracking the safe.")
            player.animate(Animation(if (success) CRACK_MID else CRACK_START))
            runTask(player, 3) {
                if (success) {
                    SceneryBuilder.replace(safe, safe.transform(7238), 1)
                    sendMessage(player, "You get some loot.")
                    player.skills.addExperience(Skills.THIEVING, 70.0, true)
                    val loot = lobbyLoot()
                    addItemOrDrop(player, loot.id, loot.amount)
                } else {
                    sendMessage(player, "You slip and trigger a trap!")
                    player.animate(Animation(SPIKED))
                    player.impactHandler.manualHit(player, RandomFunction.random(2, 6), HitsplatType.NORMAL)
                    runTask(player, 1) { player.animate(Animation(-1)) }
                }
            }
        }
    }
}

/** Flash powder thrown at a guard from where the player stands dazes him for a few seconds. */
class RoguesDenFlashPowder : InteractionListener {
    override fun defineListeners() {
        flagInstant()
        onUseWith(IntType.NPC, RoguesDen.FLASH_POWDER, *RoguesDenNpcs.GUARDS) { player, used, with ->
            val guard = with as NPC
            if (RoguesDen.run(player) == null) return@onUseWith true
            if (!player.location.withinMaxnormDistance(guard.location, 7)) {
                sendMessage(player, "You need to get closer to throw the powder.")
                return@onUseWith true
            }
            if (!removeItem(player, Item(RoguesDen.FLASH_POWDER, 1))) return@onUseWith true
            face(player, guard)
            guard.graphics(Graphics(FLASH_GFX, 100))
            RoguesDenNpcs.daze(guard)
            return@onUseWith true
        }
    }
}

/** The gear door's dials and the mosaic door's tiles. */
class RoguesDenInterfaces : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(RoguesDenPuzzles.DIALS) { player, _, opcode, buttonID, _, _ ->
            val index = buttonID - RoguesDenPuzzles.FIRST_DIAL
            if (index in 0..8 && RoguesDenPuzzles.rotate(player, index, opcode != 196)) {
                closeInterface(player)
                sendMessage(player, "The door clicks open.")
                walkThrough(player, RoguesDenPuzzles.DIAL_DOOR, RoguesDenPuzzles.DIAL_DOOR.transform(Direction.WEST))
            }
            return@on true
        }
        on(RoguesDenPuzzles.MOSAIC) { player, _, _, buttonID, _, _ ->
            val tile = RoguesDenPuzzles.MOSAIC_BUTTONS[buttonID] ?: return@on true
            if (RoguesDen.run(player) == null || player.inventory.getAmount(tile) == 0) return@on true
            closeInterface(player)
            if (tile == RoguesDen.RIGHT_TILE) {
                removeItem(player, Item(tile, 1))
                sendMessage(player, "A perfect match!")
                walkThrough(player, RoguesDenPuzzles.MOSAIC_DOOR, RoguesDenPuzzles.MOSAIC_DOOR.transform(Direction.EAST))
            } else {
                RoguesDen.fail(player, "You triggered a floor trap!", SPIKED)
            }
            return@on true
        }
    }
}

/**
 * The maze and its gallery as an area: no teleports out but the jewel, no followers or random events, and each step
 * noted for the tick's checks. A player who logs out inside is put back in the lobby with their levels.
 */
class RoguesDenArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(ZoneBorders(2944, 4992, 3071, 5119, 1), ZoneBorders(2944, 4992, 3071, 5119, 2))
    override fun getRestrictions(): Array<ZoneRestriction> = arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.TELEPORT, ZoneRestriction.FOLLOWERS)

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        if (entity !is Player) return
        RoguesDen.run(entity)?.walked?.add(location)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity !is Player) return
        if (logout) RoguesDen.leave(entity, RoguesDen.Exit.LOGOUT)
        else if (RoguesDen.run(entity)?.leaving == false) RoguesDen.leave(entity, RoguesDen.Exit.FAIL)
    }
}

/** The maze's per-tick checks: levels held, regions, blades, guards, traps and the crossings that cost Agility. */
class RoguesDenTick : TickListener {
    override fun tick() {
        RoguesDenNpcs.tick()
        for ((player, run) in RoguesDen.inside) {
            if (!player.isActive) {
                RoguesDen.inside.remove(player)
                continue
            }
            check(player, run)
        }
    }

    fun check(player: Player, run: RoguesDen.Run) {
        val walked = ArrayList(run.walked)
        run.walked.clear()
        if (run.leaving) return
        // drained levels don't come back inside, and Prayer stays at nothing
        if (player.skills.getLevel(Skills.AGILITY) != run.agility) player.skills.setLevel(Skills.AGILITY, run.agility)
        if (player.skills.getLevel(Skills.THIEVING) != run.thieving) player.skills.setLevel(Skills.THIEVING, run.thieving)
        if (player.skills.getLevel(Skills.PRAYER) != 0) player.skills.setLevel(Skills.PRAYER, 0)
        val here = player.location
        if (here.z != 1) return
        if (!run.forfeited) RoguesDenMap.regions[here]?.let { run.multiplier = it }
        run.disarmed.values.removeIf { triggers -> triggers.none { it.withinMaxnormDistance(here, 1) } }
        if (run.searching != null && GameWorld.ticks > run.searchingUntil) run.searching = null
        if (here in RoguesDenMap.blades || walked.any { it in RoguesDenMap.blades } || RoguesDenNpcs.bladeTouches(here, walked)) {
            RoguesDen.fail(player, "The blades catch you!", SPIKED_BACK)
            return
        }
        if (RoguesDenNpcs.guardCatches(here)) {
            RoguesDen.fail(player, "The guard grabs you and throws you out!", SPIKED_BACK)
            return
        }
        val trap = RoguesDenMap.traps[here]?.firstOrNull { it.scenery.location !in run.disarmed && it.scenery.location != run.searching }
        if (trap != null) {
            RoguesDen.fail(player, if (trap.type.wall) "You triggered a wall trap!" else "You triggered a floor trap!", trap.type.playerAnim, trap)
            return
        }
        var crossing = run.crossing
        for (tile in walked + here) {
            val next = RoguesDenMap.crossings[tile] ?: -1
            if (next != -1 && next != crossing) {
                if (!RoguesDen.spend(player, Skills.AGILITY, RoguesDen.JUMP_COST)) {
                    RoguesDen.fail(player, "You're too tired to get past!", SPIKED_BACK)
                    return
                }
                if (RoguesDenMap.crossingKind[tile] in RoguesDenMap.KNOCKDOWNS) {
                    player.walkingQueue.reset()
                    player.animate(Animation(KNOCKED_DOWN))
                } else {
                    player.animate(Animation(DUCK))
                }
            }
            crossing = next
        }
        run.crossing = crossing
    }
}

/** The maze's guards, spin blades, flash powder and mosaic tiles. */
class RoguesDenStartup : StartupListener {
    override fun startup() {
        RoguesDenNpcs.spawn()
        for ((id, amount, at) in RoguesDenPuzzles.GROUND_SPAWNS) GroundSpawnLoader.GroundSpawn(10, Item(id, amount), at).init()
    }
}

/** A player whose run a crash or a dropped connection cut short comes back in the lobby with their levels. */
class RoguesDenLogin : LoginListener {
    override fun login(player: Player) {
        if (RoguesDen.run(player) == null && RoguesDenMap.inBox(player.location)) {
            player.skills.setLevel(Skills.AGILITY, player.skills.getStaticLevel(Skills.AGILITY))
            player.skills.setLevel(Skills.THIEVING, player.skills.getStaticLevel(Skills.THIEVING))
            player.skills.setLevel(Skills.PRAYER, player.skills.getStaticLevel(Skills.PRAYER))
            player.location = RoguesDen.START
        }
    }
}
