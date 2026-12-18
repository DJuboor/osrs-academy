package content.quest.whileguthixsleeps

import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * Everything the player does with things in the quest, from Taverley to the White Knights' Castle, the Feldip pit
 * trap, Movario's base and its puzzles, the Black Knights' catacombs and Lucien's camp. Messages are the
 * transcripts' boxes ([WgsTranscript.box]); the chasm and the temple are in [WgsChasm].
 */
class WgsListeners : InteractionListener {
    private val G = "RS:Movario's base"

    override fun defineDestinationOverrides() {
        // the lens is held up in the shop's doorway, not at the counter
        setDest(IntType.SCENERY, intArrayOf(W.BETTY_COUNTER_SEED), "use") { _, _ -> W.BETTY_DOORWAY }
        setDest(IntType.SCENERY, intArrayOf(W.CATACOMB_WALL_DOWN), "jump-down") { _, node -> node.location.transform(0, 1, 0) }
        // the one tile of the snow wall by the temple, where the map has no way onto the climb
        setDest(IntType.SCENERY, intArrayOf(W.CLIMB_DOWN_WALL), "climb-down") { _, node -> node.location.transform(1, 0, 0) }
    }

    override fun defineListeners() {
        // ---- the quest's own people
        on(intArrayOf(W.IVY, W.THAERISK, W.THAERISK_CASTLE, W.IDRIA, W.IDRIA_CASTLE, W.AKRISAE, W.LAUNDERER, W.SPY_CELL_TALK,
            W.SPY_DRAYNOR, W.OUTSIDER, W.ELITE_KNIGHT_LADDER, W.MOVARIO, W.DARVE, W.CAVE_GOBLIN, W.MOVARIO_STONE, W.DARVE_STONE,
            W.SUROK_CAUGHT) + W.SILIF, IntType.NPC, "talk-to") { player, node ->
            if (!WgsTalk.answer(player, node as NPC)) sendDialogue(player, "They seem too busy to talk to you.")
            true
        }

        // ---- Taverley: the assassins can be called again if the player left the fight
        // ---- Feldip Hills: the pit trap for a broav
        on(W.PIT, IntType.SCENERY, "trap") { player, node ->
            if (Q.stage(player) < Q.GET_BROAV) { sendMessage(player, "You have no reason to set a trap here."); return@on true }
            if (!hasLevelStat(player, Skills.HUNTER, 55)) { sendMessage(player, "You need a Hunter level of 55 to catch a broav."); return@on true }
            animate(player, 5212)
            replaceScenery(node as Scenery, W.PIT_SET, 200)
            sendMessage(player, "You set up the pit trap.")
            true
        }
        onUseWith(IntType.SCENERY, W.MORT_MYRE_FUNGUS, W.PIT_SET) { player, used, with ->
            if (!removeItem(player, used.asItem())) return@onUseWith true
            val pit = with as Scenery
            replaceScenery(pit, W.PIT_BAITED, 200)
            sendMessage(player, "You bait the trap with the fungus.")
            // the baited pit is the object there now, not the set one it replaced
            runTask(player, 8) {
                val baited = getScenery(pit.location)?.takeIf { it.id == W.PIT_BAITED } ?: return@runTask
                replaceScenery(baited, W.PIT_CAUGHT, 100); sendMessage(player, "A broav falls into the pit!")
            }
            true
        }
        on(W.PIT_CAUGHT, IntType.SCENERY, "dismantle") { player, node ->
            replaceScenery(node as Scenery, W.PIT, 1)
            if (inInventory(player, W.UNCONSCIOUS_BROAV) || inInventory(player, W.BROAV)) {
                sendDialogue(player, WgsTranscript.box("Monitoring Movario/Catching a broav/Catching another broav"))
            } else {
                addItemOrDrop(player, W.UNCONSCIOUS_BROAV)
                rewardXP(player, Skills.HUNTER, 300.0)
                sendDialogue(player, WgsTranscript.box("Monitoring Movario/Catching a broav"))
            }
            true
        }
        // the trained broav, dropped near the battlefield, follows the dirty laundry's scent to the broken table
        onUseWith(IntType.ITEM, W.DIRTY_LAUNDRY, W.UNCONSCIOUS_BROAV) { player, _, _ ->
            WgsTalk.play(player, "Monitoring Movario/Using the dirty shirt on the broav before training it", W.BROAV_PET)
            true
        }
        on(W.BROAV, IntType.ITEM, "drop") { player, node ->
            if (Q.stage(player) != Q.TRACK_MOVARIO && Q.stage(player) != Q.FOUND_TABLE) {
                sendMessage(player, "The broav only stirs to follow a scent."); return@on true
            }
            if (!inInventory(player, W.DIRTY_LAUNDRY)) { sendMessage(player, "The broav needs something with Movario's scent on it."); return@on true }
            if (!player.location.withinDistance(W.TABLE_SPOT, 40)) { sendMessage(player, "The broav sniffs the air, but Movario's scent is nowhere near here."); return@on true }
            if (!removeItem(player, node.asItem())) return@on true
            val broav = WgsFights.spawn(player, W.BROAV_PET, player.location, attack = false)
            sendMessage(player, "You let the broav sniff the dirty laundry. It sets off at once!")
            forceWalk(broav, W.BESIDE_TABLE, "smart")
            runWorldTask(12) {
                broav.clear()
                addItemOrDrop(player, W.BROAV)
                Q.setStage(player, Q.FOUND_TABLE)
                sendMessage(player, "The broav stops by the broken table, sniffing furiously.")
            }
            true
        }

        // ---- the broken table over Movario's base
        on(W.TABLE_SEARCHED, IntType.SCENERY, "search") { player, node ->
            if (Q.stage(player) < Q.FOUND_TABLE) { sendMessage(player, "It's just a broken table."); return@on true }
            replaceScenery(node as Scenery, W.TABLE_TRAPDOOR, 100)
            sendMessage(player, "You search the table and find a hidden catch.")
            true
        }
        on(W.TABLE_TRAPDOOR, IntType.SCENERY, "open") { player, node ->
            replaceScenery(node as Scenery, W.TRAPDOOR_OPEN, 100); true
        }
        on(W.TRAPDOOR_OPEN, IntType.SCENERY, "climb-into") { player, _ ->
            if (Q.stage(player) < Q.FOUND_TABLE) { sendMessage(player, "You have no reason to go down there."); return@on true }
            Q.setStage(player, Q.IN_BASE)
            climb(player, W.BASE_ARRIVAL)
            sendDialogue(player, WgsTranscript.box("Monitoring Movario/Entering Movario's base").ifEmpty { "Hey! Intruder alert!" })
            true
        }
        on(W.TRAPDOOR_OPEN, IntType.SCENERY, "close") { _, node -> replaceScenery(node as Scenery, W.TABLE, 1); true }
        on(W.BASE_LADDER, IntType.SCENERY, "climb") { player, _ -> climb(player, W.BESIDE_TABLE); true }
        on(W.BASE_STAIRS_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            climb(player, W.DOOR_ROOM)
            sendMessage(player, "You sense magical disturbance of the sort to disrupt teleportation.")
            true
        }
        on(W.BASE_STAIRS_UP, IntType.SCENERY, "climb-up") { player, _ -> climb(player, W.FIRST_ROOM_STAIRS); true }
        on(W.JAIL_GATE, IntType.SCENERY, "open") { player, _ -> sendMessage(player, "The gate is locked."); true }
        on(W.JAIL_GATE, IntType.SCENERY, "pick-lock") { player, _ ->
            if (RandomFunction.random(100) < 40 + getStatLevel(player, Skills.THIEVING) / 2) {
                sendMessage(player, "You pick the lock on the gate.")
                teleport(player, if (player.location.y < 4360) W.OUT_OF_JAIL else W.JAIL)
            } else sendMessage(player, "You fail to pick the lock.")
            true
        }

        // the old battered door: search reads the sign, the right rune unlocks it, a second search finds the trap
        val batteredDoor = intArrayOf(W.BATTERED_DOOR, *W.BATTERED_DOOR_FRONT)
        on(batteredDoor, IntType.SCENERY, "open") { player, _ ->
            when {
                Q.stage(player) >= Q.COMPLETE || Q.flag(player, "door-trap") != 0 -> {
                    teleport(player, if (player.location.y >= 4389) W.LIBRARY_IN else W.BEFORE_DOOR)
                    if (Q.stage(player) == Q.IN_BASE) {
                        Q.setStage(player, Q.LIBRARY)
                        WgsBase.enterLibrary(player)
                    }
                }
                Q.flag(player, "door-rune") != 0 -> {
                    impact(player, 5 + RandomFunction.random(10))
                    sendMessage(player, "A trap goes off as you open the door!")
                }
                else -> sendMessage(player, "The door seems to be locked and impossible to force.")
            }
            true
        }
        on(batteredDoor, IntType.SCENERY, "search") { player, _ -> WgsBase.searchDoor(player); true }
        onUseWith(IntType.SCENERY, intArrayOf(W.FIRE_RUNE, W.WATER_RUNE, W.AIR_RUNE, W.EARTH_RUNE, W.MIND_RUNE), *batteredDoor) { player, used, _ ->
            WgsBase.runeOnDoor(player, used.id); true
        }

        // the library: seven bookcases hide levers; the live wires run to some of them
        on(W.BOOKCASES, IntType.SCENERY, "search") { player, node -> WgsBase.bookcase(player, W.BOOKCASES.indexOf(node.id)); true }
        on(W.BOOKCASES, IntType.SCENERY, "look-at") { player, node -> WgsBase.lookBookcase(player, W.BOOKCASES.indexOf(node.id)); true }
        on(W.SPIRAL_UP, IntType.SCENERY, "search") { player, _ ->
            Q.setFlag(player, "stairs-trap"); sendMessage(player, "You search the stairs and find a trap. You disable it."); true
        }
        on(W.SPIRAL_UP, IntType.SCENERY, "climb-up") { player, _ -> WgsBase.climbSpiral(player); true }
        on(W.SPIRAL_DOWN, IntType.SCENERY, "climb-down") { player, _ -> climb(player, W.LIBRARY_STAIRS); true }

        // the study
        on(W.DESKS, IntType.SCENERY, "look-at") { player, _ ->
            sendMessage(player, "There are a few scattered random papers on the desk, nothing too interesting so far as you can tell."); true
        }
        on(W.DESKS, IntType.SCENERY, "search") { player, _ ->
            if (Q.stage(player) < Q.STUDY || Q.stage(player) >= Q.COMPLETE) { sendMessage(player, "You find nothing of interest."); return@on true }
            if (inInventory(player, W.NOTES_1) || Q.flag(player, "notes1") != 0 && Q.stage(player) > Q.GOT_NOTES) {
                sendMessage(player, "You remember that you found some research notes on this desk.")
            } else {
                addItemOrDrop(player, W.NOTES_1); Q.setFlag(player, "notes1")
                sendItemDialogue(player, W.NOTES_1, "You search the desk and compile a selection of research notes into a loose-leaf collection.")
            }
            true
        }
        on(W.BASKET, IntType.SCENERY, "look-at") { player, _ ->
            sendMessage(player, "It looks like it's just full of rubbish. You check through anyway, but only see paperwork regarding tedious, everyday details."); true
        }
        on(W.BASKET, IntType.SCENERY, "pick-up") { player, _ ->
            if (inInventory(player, W.WASTE_BASKET) || inInventory(player, W.RUBY_KEY)) { sendMessage(player, "You already have that."); return@on true }
            addItemOrDrop(player, W.WASTE_BASKET); sendMessage(player, "You pick up the waste-paper basket."); true
        }
        on(W.WASTE_BASKET, IntType.ITEM, "look-at") { player, _ -> sendMessage(player, "It looks like an ordinary waste-paper basket."); true }
        on(W.WASTE_BASKET, IntType.ITEM, "search") { player, node ->
            if (removeItem(player, node.asItem())) {
                addItemOrDrop(player, W.RUBY_KEY)
                sendItemDialogue(player, W.RUBY_KEY, "You search the waste-paper basket and find a small key with a tiny ruby embedded into it. The basket is shredded in the process.")
            }
            true
        }
        on(W.RUBY_BOOKCASE, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "You search the bookcase and find a book locked in place, which you cannot budge. You see what looks like a hole in the side of the bookcase, with a little red gem positioned above it."); true
        }
        on(W.RUBY_BOOKCASE, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A bookcase full of Movario's books."); true }
        onUseWith(IntType.SCENERY, W.RUBY_KEY, W.RUBY_BOOKCASE) { player, _, _ ->
            Q.setFlag(player, "steps")
            Q.setStage(player, Q.BEDROOM)
            WgsBase.showSteps(player)
            sendDialogue(player, "You place the gem key into the keyhole and turn it gently. A set of steps rises out of the floor.")
            true
        }
        on(W.CONTRAPTION, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A strange machine of cogs and pipes."); true }
        on(W.CONTRAPTION, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the strange machine - it looks as if it's linked to something underground, but you can't tell any more than that."); true
        }
        on(intArrayOf(W.TILING, W.HIDDEN_STAIRS_UP), IntType.SCENERY, "climb-up") { player, _ ->
            if (Q.flag(player, "steps") == 0) return@on false
            climb(player, W.BEDROOM); sendMessage(player, "You climb up the stairs."); true
        }
        on(W.HIDDEN_STAIRS_DOWN, IntType.SCENERY, "climb-down") { player, _ -> climb(player, W.STUDY_FROM_BED); sendMessage(player, "You climb down the stairs."); true }

        // the bedroom
        on(W.BED, IntType.SCENERY, "search") { player, _ ->
            if (Q.stage(player) < Q.BEDROOM) { sendMessage(player, "You search the bed."); return@on true }
            Q.setFlag(player, "bed-chest")
            WgsBase.showChest()
            sendDialogue(player, "You search the bed and pull the sheets back, revealing a chest.")
            true
        }
        on(W.BED, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "Movario's bed. It looks rather comfortable."); true }
        on(W.BED_CHEST, IntType.SCENERY, "search") { player, _ -> WgsBase.searchChest(player); true }
        on(W.BED_CHEST, IntType.SCENERY, "open") { player, _ -> WgsBase.openChest(player); true }
        onUseWith(IntType.SCENERY, W.RUBY_KEY, W.BED_CHEST) { player, _, _ -> WgsBase.keyOnChest(player); true }

        // back downstairs: the painting, the drawers, the weights and the statue, the office door
        on(W.PAINTING, IntType.SCENERY, "search") { player, _ -> WgsBase.painting(player); true }
        on(W.PAINTING, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A painting of a rather severe-looking mage."); true }
        on(W.HIDDEN_DOORWAY, IntType.SCENERY, "climb-through") { player, _ ->
            sendMessage(player, "You climb through the hole in the wall.")
            teleport(player, if (player.location.x < 2077) W.WEIGHT_ROOM else Location.create(2075, 4382, 0)); true
        }
        on(W.DRAWERS, IntType.SCENERY, "search") { player, _ ->
            if (!inInventory(player, W.PRESSURE_NOTES)) addItemOrDrop(player, W.PRESSURE_NOTES)
            sendDialogue(player, "You find a small piece of paper entitled 'A treatise on pressure'. You suspect that these notes were placed here for a reason, perhaps as a reminder?")
            true
        }
        on(W.DRAWERS, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A set of drawers."); true }
        on(W.THERMOMETER, IntType.SCENERY, "look-at") { player, _ ->
            sendDialogue(player, "You check the heat gauge. It reads: ${WgsBase.tickits(player)} 'tickits'."); true
        }
        on(W.WEIGHTS_PILE, IntType.SCENERY, "take") { player, _ -> WgsBase.takeWeight(player); true }
        on(W.WEIGHTS_PILE, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A pile of weights: one, two and five kilograms."); true }
        on(W.WEIGHT_STATUES, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A statue holding a set of scales. ${WgsBase.onStatue(player)}kg sits in its pan."); true }
        on(W.WEIGHT_STATUES, IntType.SCENERY, "search") { player, _ -> sendMessage(player, "${WgsBase.onStatue(player)}kg of weights sit in the statue's pan."); true }
        onUseWith(IntType.SCENERY, intArrayOf(W.WEIGHT_1, W.WEIGHT_2, W.WEIGHT_5), *W.WEIGHT_STATUES) { player, used, _ ->
            WgsBase.weightOnStatue(player, used.id); true
        }
        on(W.OFFICE_DOOR, IntType.SCENERY, "open") { player, _ -> WgsBase.officeDoor(player); true }
        on(W.TUNNEL, IntType.SCENERY, "enter") { player, _ -> climb(player, W.BESIDE_TABLE); sendMessage(player, "You follow the tunnel back to the surface."); true }
        on(W.TUNNEL, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A tunnel leads up towards the battlefield."); true }
        // after the quest, Movario's stores are the player's to take
        on(W.TREASURE, IntType.SCENERY, "take") { player, _ -> WgsBase.loot(player, -1); true }
        on(W.TREASURE, IntType.SCENERY, "search") { player, _ -> WgsBase.loot(player, -1); true }
        on(W.TREASURE, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "Movario's hoard of supplies."); true }
        on(W.LOOT_PILES, IntType.SCENERY, "take") { player, node -> WgsBase.loot(player, node.id); true }
        on(W.LOOT_PILES, IntType.SCENERY, "look-at") { player, node -> sendMessage(player, "A pile of ${sceneryDefinition(node.id).name.removeSuffix(" pile").lowercase()}."); true }

        // ---- the White Knights' Castle
        on(W.CASTLE_CELL, IntType.SCENERY, "open") { player, _ -> WgsCastle.cellDoor(player); true }
        on(W.CASTLE_DRAWERS, IntType.SCENERY, "open") { player, node -> replaceScenery(node as Scenery, W.CASTLE_DRAWERS_OPEN, 100); true }
        on(W.CASTLE_DRAWERS_OPEN, IntType.SCENERY, "search") { player, _ -> WgsCastle.drawers(player); true }
        on(W.CASTLE_DRAWERS_OPEN, IntType.SCENERY, "shut") { player, node -> replaceScenery(node as Scenery, W.CASTLE_DRAWERS, 1); true }
        onUseWith(IntType.NPC, W.TELEORB, W.SPY_DRAYNOR, W.OUTSIDER) { player, _, with -> WgsCastle.plantOrb(player, with as NPC); true }
        onUseWith(IntType.NPC, W.SUPER_SERUM, W.SPY_CELL, W.SPY_CELL_TALK) { player, _, _ -> WgsCastle.serumOnSpy(player); true }
        onUseWith(IntType.NPC, W.SKETCH, W.IDRIA, W.IDRIA_CASTLE) { player, _, _ ->
            WgsTalk.play(player, "Forming a fellowship/Second Recruitment/Talking to the group after talking to the spy", W.IDRIA); true
        }
        onUseWith(IntType.ITEM, W.ENRICHED_SNAPDRAGON, W.TRUTH_SERUM) { player, _, _ -> WgsCastle.mixSerum(player); true }
        // charcoal on papyrus is registered once, by HallowvaleListeners, which asks WgsCastle.sketching first
        onUseWith(IntType.SCENERY, W.ROSE_LENS, W.BETTY_COUNTER_SEED) { player, _, _ -> WgsCastle.lensOnCounter(player); true }
        on(W.BETTY_COUNTER_ENRICHED, IntType.SCENERY, "search") { player, _ -> WgsCastle.takeSeed(player); true }
        onUseWith(IntType.SCENERY, W.ENRICHED_SEED, W.HERB_PATCH) { player, _, _ -> WgsCastle.plant(player); true }
        on(W.HERB_PATCH, IntType.SCENERY, "inspect") { player, _ -> sendMessage(player, "A small herb patch, tended by the castle's druid."); true }
        on(W.HERBS_GROWING, IntType.SCENERY, "inspect") { player, _ -> sendMessage(player, "The enriched snapdragon is still growing."); true }
        on(W.HERBS_READY, IntType.SCENERY, "pick") { player, _ -> WgsCastle.harvest(player); true }
        on(W.HERBS_READY, IntType.SCENERY, "inspect") { player, _ -> sendMessage(player, "The enriched snapdragon is ready to pick."); true }

        // ---- the Black Knights' Fortress and its catacombs
        on(W.CARVED_TILE, IntType.SCENERY, "look-at") { player, _ ->
            sendMessage(player, "The tile is carved with an orb, wreathed in lightning."); true
        }
        on(W.CARVED_TILE, IntType.SCENERY, "search") { player, _ -> WgsCatacombs.searchTile(player); true }
        on(W.CATACOMB_TRAPDOOR, IntType.SCENERY, "climb-down") { player, _ -> WgsCatacombs.enter(player); true }
        on(W.CATACOMB_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ -> WgsCatacombs.leave(player); true }
        on(W.CATACOMB_BRIDGE, IntType.SCENERY, "jump-to") { player, node -> WgsCatacombs.bridge(player, node as Scenery); true }
        on(W.CATACOMB_WALL, IntType.SCENERY, "climb-up") { player, node -> climb(player, Location.create(node.location.x, 9974, 2)); true }
        on(W.CATACOMB_WALL_DOWN, IntType.SCENERY, "jump-down") { player, node -> climb(player, Location.create(node.location.x, 9972, 1)); true }
        on(W.CATACOMB_CELL, IntType.SCENERY, "open") { player, _ -> WgsCatacombs.cell(player); true }
        on(W.SOLID_DOOR_HQ, IntType.SCENERY, "open") { player, node -> WgsCatacombs.hqDoor(player, node as Scenery); true }
        on(W.SOLID_DOOR_NORTH, IntType.SCENERY, "open") { player, node -> WgsCatacombs.hqDoor(player, node as Scenery); true }
        on(W.WARDROBE_ELITE, IntType.SCENERY, "open") { player, node -> replaceScenery(node as Scenery, W.WARDROBE_ELITE_OPEN, 100); true }
        on(W.WARDROBE_ELITE_OPEN, IntType.SCENERY, "search") { player, _ -> WgsCatacombs.eliteWardrobe(player); true }
        on(intArrayOf(W.WARDROBE_ELITE_OPEN, W.WARDROBE_SQUALL_OPEN), IntType.SCENERY, "close") { player, node ->
            // the open one stands in for the shut one (the southern is a varbit object): that one goes back, for good
            val open = node as Scenery
            val shut = (open as? core.game.node.scenery.Constructed)?.replaced
            core.game.node.scenery.SceneryBuilder.replace(open, shut ?: open.transform(if (open.id == W.WARDROBE_ELITE_OPEN) W.WARDROBE_ELITE else W.WARDROBE_SQUALL))
            true
        }
        on(W.WARDROBE_SQUALL, IntType.SCENERY, "open") { player, node -> replaceScenery(node as Scenery, W.WARDROBE_SQUALL_OPEN, 100); true }
        on(W.WARDROBE_SQUALL_OPEN, IntType.SCENERY, "search") { player, _ -> WgsCatacombs.squallWardrobe(player); true }
        on(W.KEY_RACK, IntType.SCENERY, "search") { player, _ -> WgsCatacombs.keyRack(player); true }
        on(W.KEY_RACK, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A rack of keys for the cells."); true }
        on(W.HQ_DESKS, IntType.SCENERY, "search") { player, node -> WgsCatacombs.desk(player, node as Scenery); true }
        on(W.HQ_DESKS, IntType.SCENERY, "look-at") { player, _ -> sendMessage(player, "A desk covered in the Dark Squall's papers."); true }
        on(W.HQ_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ -> WgsCatacombs.ladderUp(player); true }
        on(W.HQ_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ -> climb(player, Location.create(3054, 10104, 1)); true }
        onUseWith(IntType.NPC, intArrayOf(W.LOBSTER) + W.RESTORES, *W.SILIF) { player, used, _ -> WgsCatacombs.useOnSilif(player, used.id); true }
        onUseWith(IntType.NPC, W.ELITE, *W.SILIF) { player, _, _ -> WgsTalk.armour(player); true }
        onUseWith(IntType.NPC, W.TELEORB, W.SUROK_CAUGHT) { player, _, _ ->
            WgsTalk.play(player, "The Dark Squall/Planting the teleorb on Surok after defeating him", W.SUROK_CAUGHT)
            Q.setStage(player, Q.SUROK_CAUGHT)
            true
        }
        on(W.STRANGE_TELEORB, IntType.ITEM, "activate") { player, _ -> WgsCatacombs.strangeOrb(player); true }
        on(W.STRANGE_TELEORB, IntType.ITEM, "inspect") { player, _ -> sendMessage(player, "A teleorb, set to some place far to the north."); true }

        // ---- Lucien's camp and the Chaos Temple
        on(W.ICE_WALL, IntType.SCENERY, "climb-up") { player, _ -> climb(player, Location.create(2943, 3822, 1)); true }
        on(W.CLIMB_DOWN_WALL, IntType.SCENERY, "climb-down") { player, _ -> climb(player, Location.create(2941, 3822, 0)); true }
        on(W.SNOW_ROCK_JUMP, IntType.SCENERY, "jump-to") { player, _ -> WgsCatacombs.ledge(player); true }
        on(W.LEDGE, IntType.SCENERY, "jump-to") { player, _ -> teleport(player, Location.create(2943, 3822, 1)); true }
    }

    private fun climb(player: Player, to: Location) {
        animate(player, 828)
        lock(player, 2)
        runTask(player, 1) { teleport(player, to) }
    }
}
