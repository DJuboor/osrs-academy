package content.quest.undergroundpass

import content.skill.agility.AgilityHandler
import content.quest.regicide.RegicideListeners
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

typealias UP = UndergroundPass

/**
 * The pass from the West Ardougne cave to the great doors of Iban's lair: every object the quest touches, in the
 * order it is walked. Falls and traps send the player back the way the 2009 walkthrough describes; the scenery
 * swaps (the bridge, the portcullis, the plank) are temporary, since nothing here is varbit-driven in this cache.
 */
class UndergroundPassListeners : InteractionListener {

    companion object {
        val OUTSIDE = Location(2438, 3315, 0)
        val INSIDE = Location(2495, 9715, 0)
        val GRID_EAST = Location(2478, 9678, 0)        // where the grid drops you back to
        val BRIDGE_EAST = Location(2447, 9716, 0)
        val BRIDGE_WEST = Location(2441, 9716, 0)
        val SWING_WEST = Location(2460, 9692, 0)      // the rope swing spans 2461-2463 at y 9692
        val SWING_EAST = Location(2465, 9692, 0)
        val BELOW_WELL = Location(2419, 9657, 0)
        val TUNNEL_EXIT = Location(2371, 9646, 0)        // where the dug tunnel comes out, the pocket north of the ledge
        val LEDGE_NORTH = Location(2373, 9644, 0)       // the ledge runs down x 2374 from y 9644 to 9639
        val LEDGE_SOUTH = Location(2373, 9638, 0)
        /** Tunnels and pipes bore through the rock: the object's tile -> the two mouths. */
        val BORES = mapOf(
            Location(2375, 9611, 0) to (Location(2375, 9610, 0) to Location(2375, 9617, 0)), Location(2376, 9611, 0) to (Location(2376, 9610, 0) to Location(2375, 9617, 0)),
            Location(2400, 9611, 0) to (Location(2400, 9610, 0) to Location(2400, 9619, 0)), Location(2401, 9611, 0) to (Location(2401, 9610, 0) to Location(2400, 9619, 0)),
            Location(2370, 9665, 0) to (Location(2372, 9659, 0) to Location(2371, 9667, 0)), Location(2371, 9665, 0) to (Location(2372, 9659, 0) to Location(2371, 9667, 0)),
            Location(2388, 9605, 0) to (Location(2387, 9605, 0) to Location(2395, 9605, 0)),
            Location(2413, 9605, 0) to (Location(2412, 9605, 0) to Location(2419, 9605, 0)), Location(2418, 9605, 0) to (Location(2412, 9605, 0) to Location(2419, 9605, 0)),
        )
        val LAIR_ENTRANCE = Location(2172, 4725, 1)
        val GUIDE_ROPE = Location(2443, 9718, 0)
        val BRIDGE = Location(2443, 9716, 0)
        val PORTCULLIS = listOf(Location(2465, 9674, 0), Location(2465, 9676, 0), Location(2465, 9678, 0), Location(2465, 9680, 0))

        /** arrow -> (unlit fire arrow, lit fire arrow) */
        val FIRE_ARROWS = mapOf(882 to (598 to 942), 884 to (2532 to 2533), 886 to (2534 to 2535), 888 to (2536 to 2537), 890 to (2538 to 2539), 892 to (2540 to 2541))
        val LIT_ARROWS = FIRE_ARROWS.values.map { it.second }.toSet()
        const val DISARMED = "up:disarmed:"   // + the wall trap's x: the tick until which it is safe
        const val DUG = "up:dug"
        const val CLIMB = 839
        const val SWING = 751
        const val SQUEEZE = 10580
        const val BALANCE = 157
        const val FIRE_BOW = 426

        private val TABLETS = mapOf(
            SceneryObj.STONE_TABLET_3295 to "Turn back. The pass belongs to Iban, son of Zamorak.",
            SceneryObj.STONE_TABLET_3296 to "The light of Saradomin has no place in these caverns.",
            SceneryObj.STONE_TABLET_3297 to "Join us, and know the glory of Zamorak.",
            SceneryObj.STONE_TABLET_3298 to "The Well of Iban. None may enter while light still remains.",
            SceneryObj.STONE_TABLET_3299 to "Here lie the bones of Iban. Stay away from my body.",
        )

        /** The tile just past [scenery] on the side away from [player], along the axis the player approaches on. */
        fun farSide(player: Player, scenery: Scenery): Location {
            val rot = scenery.rotation
            val w = if (rot % 2 == 1) scenery.definition.sizeY else scenery.definition.sizeX
            val h = if (rot % 2 == 1) scenery.definition.sizeX else scenery.definition.sizeY
            val l = scenery.location
            val p = player.location
            val dx = when { p.x < l.x -> (l.x + w) - p.x; p.x > l.x + w - 1 -> (l.x - 1) - p.x; else -> 0 }
            val dy = when { p.y < l.y -> (l.y + h) - p.y; p.y > l.y + h - 1 -> (l.y - 1) - p.y; else -> 0 }
            return if (Math.abs(dx) >= Math.abs(dy) && dx != 0) Location(p.x + dx, p.y, p.z) else Location(p.x, p.y + dy, p.z)
        }

        fun stepOver(player: Player, scenery: Scenery, anim: Int = CLIMB, cycles: Int = 60) {
            val dest = farSide(player, scenery)
            if (!RegionManager.isTeleportPermitted(dest)) { sendMessage(player, "You can't climb over from here."); return }   // the far side is rock: never strand the player in it
            forceMove(player, player.location, dest, 0, cycles, null, anim)
        }

        /** A Thieving roll for the pass's locks and traps: impossible below [level], near certain well above it. */
        fun thievingRoll(player: Player, level: Int): Boolean {
            if (getStatLevel(player, Skills.THIEVING) < level) return false
            return RandomFunction.random(100) < minOf(95, 30 + getDynLevel(player, Skills.THIEVING))
        }

        /** The mouth of the bore at [bore] nearest [from]: where the player walks to before going through. */
        fun mouth(from: Location, bore: Location): Location {
            val (a, b) = BORES[bore] ?: return bore
            return if (from.getDistance(a) <= from.getDistance(b)) a else b
        }

        /** Through a tunnel or pipe: to whichever mouth is farther from the player. */
        fun bore(player: Player, scenery: Scenery, anim: Int, cycles: Int) {
            val (a, b) = BORES[scenery.location] ?: run { stepOver(player, scenery, anim, cycles); return }
            val p = player.location
            val dest = if (p.getDistance(a) < p.getDistance(b)) b else a
            forceMove(player, p, dest, 0, cycles, null, anim)
        }

        fun fall(player: Player, message: String, hit: Int, dest: Location) {
            lock(player, 3)
            sendMessage(player, message)
            runTask(player, 2) { impact(player, hit); teleport(player, dest) }
        }
    }

    override fun defineListeners() {
        // The cave in West Ardougne, and the way out
        on(SceneryObj.CAVE_ENTRANCE_36000, IntType.SCENERY, "enter") { player, _ ->
            if (UP.stage(player) < UP.STARTED) sendMessage(player, "The cave is dark and forbidding. King Lathas's scout would know more about it.")
            else teleport(player, INSIDE)
            return@on true
        }
        on(SceneryObj.UNDERGROUND_PASS_EXIT_3214, IntType.SCENERY, "leave") { player, _ -> teleport(player, OUTSIDE); return@on true }

        // Rocks to climb over, everywhere in the pass
        on(intArrayOf(SceneryObj.ROCKSLIDE_3309, SceneryObj.PILE_OF_ROCKS_3265, SceneryObj.ROCKPILE_3307, SceneryObj.ROCK_PILE_3343, SceneryObj.PROTRUDING_ROCKS_3365, 3927),
            IntType.SCENERY, "climb-over", "climb") { player, node ->
            if (RegicideListeners.climbOutOfPit(player, node)) return@on true   // Isafdar's leaf-trap pits share the rocks' id
            stepOver(player, node.asScenery())
            return@on true
        }

        // The swamps: the middle path at the entrance and the pit's edge sink you to the bottom; the second level's mud spits you back
        on(SceneryObj.SWAMP_3263, IntType.SCENERY, "cross") { player, node ->
            if (node.location.y > 9650 || AgilityHandler.hasFailed(player, 1, 0.2)) fall(player, "You step into the swamp, sink to your waist and haul yourself back out.", RandomFunction.random(2, 6), player.location)
            else { sendMessage(player, "You pick your way over the bubbling mud."); stepOver(player, node.asScenery(), 819, 45) }
            return@on true
        }

        // A damp cloth on an arrow, the arrow on Koftik's fire
        onUseWith(IntType.ITEM, Items.DAMP_CLOTH_1485, *FIRE_ARROWS.keys.toIntArray()) { player, cloth, arrow ->
            val unlit = FIRE_ARROWS[arrow.id]!!.first
            if (removeItem(player, Item(cloth.id, 1)) && removeItem(player, Item(arrow.id, 1))) {
                addItem(player, unlit)
                sendMessage(player, "You wrap the damp cloth around the arrow.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, FIRE_ARROWS.values.map { it.first }.toIntArray(), SceneryObj.FIRE_32099) { player, arrow, _ ->
            val lit = FIRE_ARROWS.values.first { it.first == arrow.id }.second
            if (removeItem(player, Item(arrow.id, 1))) { addItem(player, lit); sendMessage(player, "You light the arrow.") }
            return@onUseWith true
        }

        // The guide rope: a lit arrow from the little room north of the fire brings the bridge down (shot from where you stand)
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.GUIDE_ROPE_3340), "fire-at") { entity, _ -> entity.location }
        on(SceneryObj.GUIDE_ROPE_3340, IntType.SCENERY, "fire-at") { player, node ->
            val weapon = getItemFromEquipment(player, EquipmentSlot.WEAPON)
            val ammo = getItemFromEquipment(player, EquipmentSlot.AMMO)
            val name = weapon?.name?.lowercase() ?: ""
            when {
                player.location.x < 2443 -> sendMessage(player, "You can't shoot the bridge from this side.")
                !name.contains("bow") || name.contains("crossbow") -> sendMessage(player, "You'll need a bow to do that.")
                ammo == null || ammo.id !in LIT_ARROWS -> sendMessage(player, "You'll need something that will make the bridge drop. A lit arrow, perhaps.")
                player.location.y !in 9721..9725 || player.location.x !in 2444..2452 -> sendMessage(player, "You can't get a clear shot from here.")
                else -> {
                    removeItem(player, Item(ammo.id, 1), Container.EQUIPMENT)
                    player.faceLocation(node.location)
                    animate(player, FIRE_BOW)
                    if (RandomFunction.random(100) < 60 + getStatLevel(player, Skills.RANGE) / 2) {
                        lock(player, 8)
                        sendMessage(player, "You fire the arrow and it arcs over the river...")
                        runTask(player, 2) {
                            sendMessage(player, "...the arrow impales the rope support.")
                            replaceScenery(node.asScenery(), SceneryObj.GUIDE_ROPE_3341, 15)
                            getScenery(BRIDGE)?.let { replaceScenery(it, SceneryObj.BRIDGE_3240, 15) }
                            sendMessage(player, "You rush across the bridge as it falls.")
                            teleport(player, BRIDGE_EAST)
                            runTask(player, 1) { forceMove(player, BRIDGE_EAST, BRIDGE_WEST, 0, 90) { UP.setStage(player, UP.CROSSED_BRIDGE) } }
                        }
                    } else sendMessage(player, "The arrow falls short and hisses out in the river.")
                }
            }
            return@on true
        }

        // The lever on the far bank lowers the bridge for the way back
        on(SceneryObj.LEVER_3241, IntType.SCENERY, "pull") { player, node ->
            sendMessage(player, "You pull the old lever...")
            replaceScenery(node.asScenery(), SceneryObj.LEVER_3242, 6)
            getScenery(BRIDGE)?.let { replaceScenery(it, SceneryObj.BRIDGE_3240, 8) }
            runTask(player, 1) {
                sendMessage(player, "You cross the lowered bridge.")
                teleport(player, BRIDGE_WEST)
                runTask(player, 1) { forceMove(player, BRIDGE_WEST, BRIDGE_EAST, 0, 90) }
            }
            return@on true
        }

        // The rope swing over the pit
        on(intArrayOf(SceneryObj.ROPE_SWING_36746, 35967), IntType.SCENERY, "swing-on") { player, _ ->
            val west = player.location.x <= 2461
            val from = if (west) SWING_WEST else SWING_EAST
            val to = if (west) SWING_EAST else SWING_WEST
            if (AgilityHandler.hasFailed(player, 1, 0.3)) {
                animate(player, SWING)
                fall(player, "You lose your grip, fall into the pit and scramble back out the way you came.", RandomFunction.random(2, 6), from)
            } else {
                sendMessage(player, "You skillfully swing across the rope swing.")
                forceMove(player, from, to, 0, 60, null, SWING)
            }
            return@on true
        }

        // The lever by the portcullis, once the grid is behind you
        on(SceneryObj.LEVER_3337, IntType.SCENERY, "pull") { player, node ->
            val goingWest = player.location.x >= 2465
            sendMessage(player, "You pull the lever.")
            replaceScenery(node.asScenery(), SceneryObj.LEVER_3242, 5)
            runTask(player, 1) {
                sendMessage(player, "The portcullis opens.")
                for (loc in PORTCULLIS) getScenery(loc)?.let { replaceScenery(it, SceneryObj.PORTCULLIS_3304, 5) }
                teleport(player, if (goingWest) Location(2463, 9677, 0) else Location(2467, 9677, 0))
                if (goingWest) UP.setStage(player, UP.PAST_PORTCULLIS)
                runTask(player, 4) { sendMessage(player, "The portcullis closes.") }
            }
            return@on true
        }

        // The wall traps: search the odd markings to disarm one for a while
        on(SceneryObj.ODD_MARKINGS_3234, IntType.SCENERY, "search") { player, node ->
            sendMessage(player, "You carefully search the markings and find the trap's trigger...")
            if (thievingRoll(player, 1)) {
                sendMessage(player, "...and succeed, you quickly walk past.")
                setAttribute(player, DISARMED + node.location.x, getWorldTicks() + 100)
            } else {
                sendMessage(player, "...and fail, activating the trap!")
                impact(player, RandomFunction.random(2, 9))
                sendChat(player, "Ouch!")
            }
            return@on true
        }

        // The furnace eats the orbs of light; the well won't take you while any still shine
        onUseWith(IntType.SCENERY, UP.ORBS, SceneryObj.FURNACE_3294) { player, orb, _ ->
            if (!removeItem(player, Item(orb.id, 1))) return@onUseWith true
            sendMessage(player, "You throw the glowing orb into the furnace...")
            sendMessage(player, "You feel a cold shudder run down your spine as the light of the orb fades.")
            val bit = 1 shl UP.ORBS.indexOf(orb.id)
            val orbs = getAttribute(player, UP.ATTR_ORBS, 0) or bit
            setAttribute(player, UP.ATTR_ORBS, orbs)
            if (orbs == 15) UP.setStage(player, UP.WELL_OPEN)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, UP.ORBS, SceneryObj.WELL_32024) { player, _, _ ->
            sendMessage(player, "You place the orb in the well...")
            sendMessage(player, "A mystical force blasts the orb back out.")
            return@onUseWith true
        }
        on(SceneryObj.WELL_32024, IntType.SCENERY, "climb-down") { player, _ ->
            if (UP.stage(player) < UP.WELL_OPEN) {
                sendMessage(player, "You try to climb into the well, but a magical force holds you back.")
                sendDialogueLines(player, "An inscription on the well reads:", "The Well of Iban.", "None may enter while light still remains.")
            } else {
                lock(player, 4)
                sendMessage(player, "You climb into the well...")
                runTask(player, 2) {
                    sendMessage(player, "...you feel the grip of icy hands slowly dragging you further into the caverns.")
                    teleport(player, BELOW_WELL)
                }
            }
            return@on true
        }

        // The flat rocks in the tunnels are pressure traps: a plank across them, or a steady hand
        on(SceneryObj.FLAT_ROCK_3230, IntType.SCENERY, "search") { player, node ->
            sendMessage(player, "The rock appears to move slightly... It's a trap!")
            if (thievingRoll(player, 40)) {
                sendMessage(player, "You wedge the mechanism and step carefully over it.")
                stepOver(player, node.asScenery(), CLIMB)
            } else sendMessage(player, "Maybe you can find a way to cross over it...")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.PLANK_960, SceneryObj.FLAT_ROCK_3230) { player, _, rock ->
            sendMessage(player, "You place the plank across the flat rock...")
            replaceScenery(rock.asScenery(), SceneryObj.PLANK_3231, 4)
            sendMessage(player, "...and quickly walk over.")
            stepOver(player, rock.asScenery(), 819, 45)
            return@onUseWith true
        }

        // The fourth orb sits on a trapped stone
        on(SceneryObj.FLAT_ROCK_3339, IntType.SCENERY, "search") { player, _ ->
            val orb = Items.ORB_OF_LIGHT_1484
            if (inInventory(player, orb) || getAttribute(player, UP.ATTR_ORBS, 0) and 8 != 0) {
                sendMessage(player, "You no longer feel the need to mess around with this.")
            } else if (!thievingRoll(player, 1)) {
                sendMessage(player, "You accidentally trigger the trap!")
                sendMessage(player, "A log swings out of the dark and slams into you.")
                impact(player, RandomFunction.random(5, 10))
            } else if (freeSlots(player) == 0) {
                sendMessage(player, "You try to take the orb but you don't have enough room for it. You hear the trap resetting itself.")
            } else {
                addItem(player, orb)
                sendMessage(player, "You succeed at disarming the trap. You take the orb. You hear the trap resetting itself as you do so.")
            }
            return@on true
        }

        // The obstacle pipe between the furnace and the pit: one way, and the grate shuts behind you
        on(SceneryObj.OBSTACLE_PIPE_3236, IntType.SCENERY, "squeeze-through") { player, _ ->
            sendMessage(player, "The other end of the pipe is blocked by a grill.")
            return@on true
        }
        on(SceneryObj.OBSTACLE_PIPE_3235, IntType.SCENERY, "squeeze-through") { player, _ ->
            sendMessage(player, "You open the grate and crawl through the pipe.")
            forceMove(player, Location(2451, 9688, 0), Location(2451, 9694, 0), 0, 90, null, SQUEEZE) { sendMessage(player, "You hear the grate slam shut behind you.") }
            return@on true
        }

        // Zamorakian tablets along the way
        on(TABLETS.keys.toIntArray(), IntType.SCENERY, "read") { player, node ->
            sendDialogueLines(player, "The tablet reads:", TABLETS[node.id]!!)
            return@on true
        }

        // The second level: the crates by Koftik hold food, once
        on(SceneryObj.CRATE_3360, IntType.SCENERY, "search") { player, _ ->
            when {
                getAttribute(player, UP.ATTR_CRATES, false) -> sendMessage(player, "You search the crate but find nothing of interest.")
                freeSlots(player) < 4 -> sendMessage(player, "You find some food, but you don't have enough room to take it.")
                else -> {
                    sendMessage(player, "You search the crate and find some food.")
                    addItem(player, Items.SALMON_329, 2); addItem(player, Items.MEAT_PIE_2327, 2)
                    setAttribute(player, UP.ATTR_CRATES, true)
                }
            }
            return@on true
        }

        // The cells: pick a lock to get inside; the first cell's floor hides a tunnel
        // The cells are reached along their east face (x 2394); the first cell's door at 2393 lets you into its floor at 2393,9652
        on(SceneryObj.CAGE_3266, IntType.SCENERY, "pick-lock") { player, node ->
            if (thievingRoll(player, 1)) {
                sendMessage(player, "You pick the lock and slip through the cell door.")
                val l = node.location
                teleport(player, if (player.location.x >= l.x + 1 || player.location.y >= 9655) Location(l.x, 9652, 0) else Location(2394, 9656, 0))
            } else sendMessage(player, "You fail to pick the lock.")
            return@on true
        }
        on(SceneryObj.CAGE_3266, IntType.SCENERY, "search") { player, _ -> sendMessage(player, "A wretched slave of Iban cowers at the back of the cell."); return@on true }
        onUseWith(IntType.SCENERY, Items.SPADE_952, SceneryObj.MUD_3216) { player, _, _ ->
            animate(player, 830)
            sendMessage(player, "You dig through the mud and find it's a filled in tunnel.")
            setAttribute(player, DUG, true)
            return@onUseWith true
        }
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.CAVE_3217), "enter") { entity, _ -> entity.location }
        on(SceneryObj.CAVE_3217, IntType.SCENERY, "enter") { player, _ ->
            if (player.location.x !in 2390..2397 || player.location.y !in 9650..9654) { sendMessage(player, "You can't reach the tunnel from here; it starts in the first cell."); return@on true }
            if (!getAttribute(player, DUG, false) && UP.stage(player) < UP.DOORS_OPEN) {
                if (!inInventory(player, Items.SPADE_952)) { sendMessage(player, "The way is filled in with mud. A spade would get through it."); return@on true }
                animate(player, 830)
                sendMessage(player, "You dig through the mud and find it's a filled in tunnel.")
                setAttribute(player, DUG, true)
            }
            sendMessage(player, "You climb up through the tunnel.")
            teleport(player, TUNNEL_EXIT)
            return@on true
        }

        // The narrow ledge
        on(SceneryObj.LEDGE_3238, IntType.SCENERY, "cross") { player, _ ->
            val north = player.location.y >= 9641
            val from = if (north) LEDGE_NORTH else LEDGE_SOUTH
            val to = if (north) LEDGE_SOUTH else LEDGE_NORTH
            if (AgilityHandler.hasFailed(player, 1, 0.25)) fall(player, "You edge along the ledge... but you slip, land among the rats and climb back up.", RandomFunction.random(2, 4), from)
            else {
                sendMessage(player, "You edge along the ledge... you make it across safely.")
                lock(player, 8)
                teleport(player, Location(2374, if (north) 9644 else 9639, 0))
                runTask(player, 1) { forceMove(player, Location(2374, if (north) 9644 else 9639, 0), Location(2374, if (north) 9639 else 9644, 0), 0, 90, null, BALANCE) { teleport(player, to) } }
            }
            return@on true
        }

        // The maze of raised beams, or the door for a thief
        on(SceneryObj.STONE_BRIDGE_3276, IntType.SCENERY, "cross") { player, node ->
            if (AgilityHandler.hasFailed(player, 1, 0.3)) fall(player, "You start to cross the rock bridge... and lose your footing! You climb back up to where you started.", RandomFunction.random(3, 6), player.location)
            else {
                sendMessage(player, "You start to cross the rock bridge... and make it.")
                stepOver(player, node.asScenery(), 819, 45)
            }
            return@on true
        }
        on(SceneryObj.CAGE_3268, IntType.SCENERY, "pick-lock") { player, node ->
            when {
                getStatLevel(player, Skills.THIEVING) < 50 -> sendMessage(player, "You need a Thieving level of 50 to pick this lock.")
                thievingRoll(player, 50) -> { sendMessage(player, "You pick the lock and slip through."); stepOver(player, node.asScenery(), 819, 45) }
                else -> sendMessage(player, "You fail to pick the lock.")
            }
            return@on true
        }
        on(SceneryObj.CAGE_3268, IntType.SCENERY, "search") { player, _ -> sendMessage(player, "The gate is locked. A skilled thief could pick it."); return@on true }
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.OBSTACLE_PIPE_3237), "squeeze-through") { entity, node -> mouth(entity.location, node.location) }
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.TUNNEL_3218, SceneryObj.TUNNEL_3219), "pass-through") { entity, node -> mouth(entity.location, node.location) }
        on(SceneryObj.OBSTACLE_PIPE_3237, IntType.SCENERY, "squeeze-through") { player, node -> bore(player, node.asScenery(), SQUEEZE, 90); return@on true }
        on(intArrayOf(SceneryObj.TUNNEL_3218, SceneryObj.TUNNEL_3219), IntType.SCENERY, "pass-through") { player, node -> bore(player, node.asScenery(), 819, 90); return@on true }

        // The caged unicorn: a loose railing, a boulder, and what is left of its horn
        on(SceneryObj.CAGE_3267, IntType.SCENERY, "search") { player, _ ->
            when {
                !getAttribute(player, UP.ATTR_RAILING, false) -> {
                    sendMessage(player, "You search the cage...")
                    if (inInventory(player, Items.RAILING_14)) sendMessage(player, "The unicorn watches you nervously.")
                    else if (freeSlots(player) == 0) sendMessage(player, "You find a loose railing lying on the floor, but you have no room for it.")
                    else { sendMessage(player, "You find a loose railing lying on the floor."); addItem(player, Items.RAILING_14) }
                }
                inInventory(player, Items.UNICORN_HORN_1487) || getAttribute(player, UP.ATTR_WELL, 0) and 8 != 0 -> sendMessage(player, "The unicorn was killed by the boulder. There is nothing left to take.")
                freeSlots(player) == 0 -> sendMessage(player, "All that remains is a damaged horn, but you have no room for it.")
                else -> {
                    sendMessage(player, "The unicorn was killed by the boulder.")
                    sendChat(player, "All that remains is a damaged horn.")
                    addItem(player, Items.UNICORN_HORN_1487)
                }
            }
            return@on true
        }
        on(NPCs.BOULDER_986, IntType.NPC, "push") { player, _ -> sendChat(player, "It's too heavy to move with just my hands."); return@on true }
        onUseWith(IntType.NPC, Items.RAILING_14, NPCs.BOULDER_986) { player, _, boulder ->
            if (getAttribute(player, UP.ATTR_RAILING, false)) { sendMessage(player, "The boulder has already done its work."); return@onUseWith true }
            lock(player, 6)
            face(player, boulder, 5)
            sendMessage(player, "You use the pole as leverage...")
            runTask(player, 2) {
                sendMessage(player, "... and tip the boulder onto its side...")
                runTask(player, 2) {
                    sendMessage(player, "... It tumbles down the slope..")
                    sendChat(player, "I heard something breaking.")
                    removeItem(player, Item(Items.RAILING_14, 1))
                    setAttribute(player, UP.ATTR_RAILING, true)
                    (boulder as? NPC)?.let { npc -> findLocalNPC(npc, NPCs.UNICORN_987)?.let { u -> u.animate(u.properties.deathAnimation) } }
                }
            }
            return@onUseWith true
        }

        // The second well wants three crests of the blessed and the creature's remains; then the great doors open
        on(SceneryObj.WELL_32023, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the stone structure...")
            sendMessage(player, "On the side you find an old inscription. It reads...")
            sendDialogueLines(player, "While I sense the soft beating of a good heart I will not open.",
                "Feed me three crests of the blessed and the creature's remains,",
                "throw them to me as an offering... a gift of hatred, a token.",
                "Then finally rejoice as all goodness dies in my flames.")
            return@on true
        }
        onUseWith(IntType.SCENERY, UP.BADGES + Items.UNICORN_HORN_1487, SceneryObj.WELL_32023) { player, item, _ ->
            val bit = if (item.id == Items.UNICORN_HORN_1487) 8 else 1 shl UP.BADGES.indexOf(item.id)
            if (!removeItem(player, Item(item.id, 1))) return@onUseWith true
            if (item.id == Items.UNICORN_HORN_1487) sendMessage(player, "You throw the unicorn horn into the well. You hear a howl in the distance as you do.")
            else sendMessage(player, "You throw the coat of arms into the well. You hear a howl in the distance as you do.")
            val well = getAttribute(player, UP.ATTR_WELL, 0) or bit
            setAttribute(player, UP.ATTR_WELL, well)
            if (well == 15) { sendMessage(player, "You hear a click from the skull above the door."); UP.setStage(player, UP.DOORS_OPEN) }
            return@onUseWith true
        }
        on(intArrayOf(SceneryObj.DOOR_3220, SceneryObj.DOOR_3221), IntType.SCENERY, "open") { player, _ ->
            if (UP.stage(player) >= UP.DOORS_OPEN) {
                sendMessage(player, "You pass through the doors...")
                teleport(player, LAIR_ENTRANCE)
            } else sendMessage(player, "The door is locked.")
            return@on true
        }
    }
}
