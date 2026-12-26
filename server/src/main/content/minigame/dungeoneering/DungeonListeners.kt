package content.minigame.dungeoneering

import core.api.*
import core.game.global.action.DoorActionHandler
import core.game.global.action.PickupHandler
import core.game.node.item.GroundItem
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Constructed
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.tools.END_DIALOGUE
import org.rs09.consts.Sounds

/** A floor's doors, their locks and obstacles, and the start room's ladder out. */
class DungeonListeners : InteractionListener {
    /**
     * The sliding tiles are moved from where one stands ("You strain your powers of telekenesis"): their frame's rim is
     * walled off, so walking up to a block ended in "I can't reach that." and none could be moved.
     */
    override fun defineDestinationOverrides() {
        setDest(IntType.NPC, SLIDING_BLOCKS, "move") { mover, _ -> mover.location }
        // a monster is marked from where one stands
        setDest(IntType.NPC, "mark") { mover, _ -> mover.location }
        // a fish is thrown over the water from where one stands
        setDest(IntType.SCENERY, Dg.locs(FishingFerret.TILE, FishingFerret.PLATE), "use") { mover, _ -> mover.location }
        // a gap is jumped from the stone beside it (no walk into the pit), a pondskater caught from where one stands (within two tiles)
        setDest(IntType.SCENERY, Dg.locs(LodestonePower.GAP), "jump-over") { mover, _ -> mover.location }
        setDest(IntType.NPC, intArrayOf(Dg.npc634(Pondskaters.KEY), Dg.npc634(Pondskaters.PLAIN)), "catch") { mover, _ -> mover.location }
    }

    override fun defineListeners() {
        // a floor's key goes to the party's keys (Dungeon.keys); one outside a floor is an ordinary pick-up
        on(Door.Key.OBJS, IntType.GROUNDITEM, "take") { player, node ->
            Dungeon.of(player)?.takeKey(player, node as GroundItem) ?: PickupHandler.take(player, node as GroundItem)
            true
        }
        if (Dg.locs.isEmpty()) return
        onEquip(SlayerUniques.hoods()) { p, _ -> runTask(p, 1) { SlayerUniques.tellConcealed(p) }; true }
        on(IntType.NPC, "mark") { player, node -> Dungeon.of(player)?.mark(node as NPC); true }
        val doors = (listOf(Dungeon.PLAIN_DOOR, Dungeon.GUARDIAN_DOOR, Dungeon.BOSS_DOOR) + (0 until 64).flatMap { listOf(Dungeon.KEY_DOORS + it, Dungeon.KEY_LOCKS + it) } +
            SkillDoor.values().flatMap { listOfNotNull(it.closed, it.opened) } + Puzzle.values().map { it.door } +
            OTHER_DOOR).let { Dg.locs(it) } // puzzles share the plain door
        on(doors, IntType.SCENERY, *DOOR_OPTIONS) { player, node ->
            val dungeon = Dungeon.of(player) ?: return@on true
            val (room, side) = dungeon.doorway(node.location) ?: return@on true
            val door = dungeon.door(room, side) ?: node as Scenery
            dungeon.use(player, room, side, door, dungeon.clickedAt(player))
            return@on true
        }

        // a room's own inner doors, to its closets; every theme's swings as its one loc (Warped has no open one)
        on(Dg.locs(INNER_DOOR), IntType.SCENERY, "open") { player, node ->
            playAudio(player, if ((node as? Constructed)?.replaced == null) Sounds.DOOR_OPEN_62 else 60 /* the shut door's, as DoorActionHandler plays it */)
            swing(node as Scenery)
            return@on true
        }

        // the toxin maze's chest is a thief's chest too: ResourceListeners opens it and hands a puzzle room's to the puzzle
        on(Puzzle.values().flatMap { it.locs }.distinct().filter { it != ToxinMaze.CHEST }.let { Dg.locs(it) }, IntType.SCENERY, *Puzzle.OPTIONS) { player, node ->
            Dungeon.of(player)?.puzzleAt(node.location)?.use(player, node as Scenery, getUsedOption(player))
            return@on true
        }

        on(Dg.npcs(SlidingStatues.PUSHED), IntType.NPC, "push") { player, node ->
            (Dungeon.of(player)?.puzzleAt(node.location) as? SlidingStatues)?.push(player, node as NPC)
            return@on true
        }

        onUseWith(IntType.SCENERY, Dg.obj(FishingFerret.VILE_FISH), *Dg.locs(FishingFerret.TILE, FishingFerret.PLATE)) { player, _, with ->
            (Dungeon.of(player)?.puzzleAt(with.location) as? FishingFerret)?.throwFish(player, with as Scenery)
            return@onUseWith true
        }

        onUseWith(IntType.SCENERY, Dg.obj(FishingFerret.RAW_VILE_FISH), *Dg.locs(FishingFerret.FIRE)) { player, _, with ->
            val puzzle = Dungeon.of(player)?.puzzleAt(with.location) as? FishingFerret ?: return@onUseWith false
            puzzle.cook(player)
            return@onUseWith true
        }

        on(SLIDING_BLOCKS, IntType.NPC, "move") { player, node ->
            (Dungeon.of(player)?.puzzleAt(node.location) as? SlidingTiles)?.move(player, node as NPC)
            return@on true
        }

        val recessBlocks = (0..4).map { Dg.npc634(ColouredRecess.BLOCK + it) }.toIntArray()
        on(recessBlocks, IntType.NPC, "push", "pull") { player, node ->
            (Dungeon.of(player)?.puzzleAt(node.location) as? ColouredRecess)?.move(player, node as NPC, getUsedOption(player) == "push")
            return@on true
        }

        for ((c, vial) in ColouredRecess.VIALS.withIndex()) onUseWith(IntType.NPC, Dg.obj634(vial), *recessBlocks) { player, _, with ->
            (Dungeon.of(player)?.puzzleAt(with.location) as? ColouredRecess)?.colour(player, with as NPC, c)
            return@onUseWith true
        }

        // the rest of Frozen's puzzles: their npcs, and the objs worked in hand
        fun <T : PuzzleRoom> npcs(ids: IntArray, option: String, kind: Class<T>, act: (T, Player, NPC) -> Unit) = on(ids, IntType.NPC, option) { player, node ->
            Dungeon.of(player)?.puzzleAt(node.location)?.let { if (kind.isInstance(it)) act(kind.cast(it), player, node as NPC) }
            return@on true
        }
        on(Dg.npc(ToKash.FROZEN_ADVENTURER), IntType.NPC, "free") { player, node ->
            (Dungeon.of(player)?.bossMonster?.fight as? ToKash)?.free(player, node as NPC)
            return@on true
        }
        val unarmed = Dg.npcs(StoneWeapons.UNARMED)
        npcs(unarmed, "arm", PuzzleRoom::class.java) { r, p, n -> (r as? ThreeStatueWeapon)?.arm(p, n); (r as? TenStatueWeapon)?.arm(p, n) }
        npcs(intArrayOf(Dg.npc634(StatueBridge.STATUE)), "push", StatueBridge::class.java) { r, p, n -> r.push(p, n) }
        npcs(Dg.npcs(listOf(Monolith.ASLEEP)), "activate", Monolith::class.java) { r, p, _ -> r.activate(p) }
        npcs(Dg.npcs(listOf(Monolith.AWAKE)), "count-charges", Monolith::class.java) { r, p, _ -> r.count(p) }
        npcs((0..2).map { Dg.npc(MagicalConstruct.DAMAGED + it) }.toIntArray(), "repair", MagicalConstruct::class.java) { r, p, _ -> r.repair(p) }
        npcs(intArrayOf(Dg.npc(MagicalConstruct.DORMANT)), "charge", MagicalConstruct::class.java) { r, p, _ -> r.charge(p) }
        npcs(intArrayOf(Dg.npc(HunterFerret.FERRET)), "catch", HunterFerret::class.java) { r, p, _ -> r.catch(p) }
        npcs((0 until 4).map { Dg.npc(SeekerSentinel.SPAWN + 2 * it) }.toIntArray(), "subdue", SeekerSentinel::class.java) { r, p, n -> r.subdue(p, n) }
        npcs(intArrayOf(Dg.npc634(Pondskaters.KEY), Dg.npc634(Pondskaters.PLAIN)), "catch", Pondskaters::class.java) { r, p, n -> r.catch(p, n) }
        npcs(ColouredFerrets.FERRETS.map { Dg.npc634(it) }.toIntArray(), "scare", ColouredFerrets::class.java) { r, p, n -> r.scare(p, n) }
        npcs(intArrayOf(Dg.npc634(UnhappyGhost.GHOST)), "talk", UnhappyGhost::class.java) { r, p, _ -> r.talk(p) }
        for (o in listOf("talk-to", "get-riddle")) npcs(intArrayOf(Dg.npc634(Hoardstalker.STALKER)), o, Hoardstalker::class.java) { r, p, _ -> r.ask(p) }
        onUseWith(IntType.NPC, Hoardstalker.ANSWERS, Dg.npc634(Hoardstalker.STALKER)) { player, used, with ->
            (Dungeon.of(player)?.puzzleAt(with.location) as? Hoardstalker)?.show(player, used.id)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Dg.obj634(Poltergeist.CONSECRATED), *Dg.locs(Poltergeist.CENSER)) { player, _, with ->
            (Dungeon.of(player)?.puzzleAt(with.location) as? Poltergeist)?.fill(player, with as Scenery)
            return@onUseWith true
        }
        on(Poltergeist.Herb.values().map { Dg.obj634(it.obj) }.toIntArray(), IntType.ITEM, "consecrate") { player, node ->
            (Dungeon.of(player)?.puzzleAt(player.location) as? Poltergeist)?.consecrate(player, node.id) ?: sendMessage(player, "There is nothing here to consecrate them to.")
            true
        }
        on(Dg.obj634(KeystoneBridge.ROCK_OBJ), IntType.ITEM, "carve") { player, _ ->
            (Dungeon.of(player)?.puzzleAt(player.location) as? KeystoneBridge)?.carve(player) ?: sendMessage(player, "You can't think of anything to carve it into here.")
            true
        }

        on(Dg.obj(StoneWeapons.BLOCK), IntType.ITEM, "carve") { player, _ -> StoneWeapons.ask(player); true }
        on(Dg.obj(MagicalConstruct.LUMP), IntType.ITEM, "carve") { player, _ ->
            (Dungeon.of(player)?.puzzleAt(player.location) as? MagicalConstruct)?.ask(player) ?: sendMessage(player, "You can't think of anything to carve it into here.")
            true
        }
        for (k in 0..2) on(Dg.obj(MagicalConstruct.UNIMBUED + k), IntType.ITEM, "imbue") { player, _ ->
            (Dungeon.of(player)?.puzzleAt(player.location) as? MagicalConstruct)?.imbue(player, k) ?: sendMessage(player, "Nothing here can imbue it.")
            true
        }
        on(Dg.obj(HunterFerret.LOGS), IntType.ITEM, "make-trap") { player, _ ->
            (Dungeon.of(player)?.puzzleAt(player.location) as? HunterFerret)?.makeTrap(player) ?: sendMessage(player, "There is nothing here worth trapping.")
            true
        }
        on(Dg.obj(HunterFerret.TRAP_OBJ), IntType.ITEM, "lay") { player, _ ->
            (Dungeon.of(player)?.puzzleAt(player.location) as? HunterFerret)?.lay(player) ?: sendMessage(player, "There is nothing here worth trapping.")
            true
        }
        onUseWith(IntType.ITEM, Dg.obj634(HookRoom.HEAD), Dg.obj634(HookRoom.ROPE)) { player, _, _ ->
            if (removeItem(player, Dg.obj634(HookRoom.HEAD)) && removeItem(player, Dg.obj634(HookRoom.ROPE))) {
                addItem(player, Dg.obj634(HookRoom.HOOK)); sendMessage(player, "You tie the hook head to the rope.")
            }
            true
        }
        onUseWith(IntType.SCENERY, Dg.obj634(HookRoom.BROKEN_HEAD), *Dg.locs(HookRoom.ANVIL)) { player, _, with ->
            (Dungeon.of(player)?.puzzleAt(with.location) as? HookRoom)?.smith(player); true
        }
        onUseWith(IntType.SCENERY, Dg.obj634(HookRoom.MEATCORN), *Dg.locs(HookRoom.WHEEL)) { player, _, with ->
            (Dungeon.of(player)?.puzzleAt(with.location) as? HookRoom)?.spin(player) ?: sendMessage(player, "Nothing interesting happens.")
            true
        }

        on(Dg.npc(FremennikCamp.SCOUT), IntType.NPC, "talk-to") { player, node ->
            (Dungeon.of(player)?.puzzleAt(node.location) as? FremennikCamp)?.talk(player)
            return@on true
        }

        on(Dg.locs(DungeonAltars.ALTARS), IntType.SCENERY, "pray-at", "recharge") { player, _ -> DungeonAltars.pray(player, quick = false); true }
        on(Dg.locs(DungeonAltars.ALTARS), IntType.SCENERY, "quick-recharge") { player, _ -> DungeonAltars.pray(player, quick = true); true }
        onUseWith(IntType.SCENERY, DungeonAltars.BONES.map { it.itemId }.toIntArray(), *Dg.locs(DungeonAltars.ALTARS)) { player, used, _ ->
            DungeonAltars.offer(player, used.id)
            return@onUseWith true
        }

        // the start room's ladder out (601's 51156, Climb-up): a player leaves the floor before its end, as at the boss
        // room's ladder before the boss falls (it had no handler, so a floor could not be left)
        on(Dg.locs(Dungeon.EXIT), IntType.SCENERY, "climb-up") { player, node ->
            val dungeon = Dungeon.of(player) ?: return@on true
            openDialogue(player, object : DialogueFile() {
                override fun handle(componentID: Int, buttonID: Int) {
                    when (stage) {
                        0 -> options("Yes, leave the dungeon.", "No, stay.", title = "Leave the dungeon? Its progress is lost.").also { stage++ }
                        1 -> { end(); if (buttonID == 1) dungeon.ladder(player!!, node.location) }
                        else -> stage = END_DIALOGUE
                    }
                }
            })
            return@on true
        }

        on(Dg.locs(Dungeon.LADDER), IntType.SCENERY, "end-dungeon") { player, node ->
            val dungeon = Dungeon.of(player) ?: return@on true
            openDialogue(player, object : DialogueFile() {
                override fun handle(componentID: Int, buttonID: Int) {
                    when (stage) {
                        0 -> options("Yes, leave the dungeon.", "No, stay.").also { stage++ }
                        1 -> { end(); if (buttonID == 1) dungeon.ladder(player!!, node.location) }
                        else -> stage = END_DIALOGUE
                    }
                }
            })
            return@on true
        }
    }

    companion object {
        /** The sliding tiles' blocks, every theme's. */
        val SLIDING_BLOCKS: IntArray by lazy { (SlidingTiles.BLOCKS + SlidingTiles.WARPED_BLOCKS).map { Dg.npc634(it) }.toIntArray() }

        /** A plain Door (Enter) of its own that some Abandoned and Furnished puzzle rooms have in their north doorway. */
        const val OTHER_DOOR = 50341
        const val INNER_DOOR = 51258

        /** Opens an inner door, or shuts an open one. */
        fun swing(door: Scenery) {
            val shut = (door as? Constructed)?.replaced
            if (shut != null) SceneryBuilder.replace(door, shut) else DoorActionHandler.open(door, null, door.id, -1, true, -1, false)
        }

        /** What a floor's doors, their locks and their obstacles offer: each opens the doorway as its kind asks (Dungeon.use). */
        val DOOR_OPTIONS = arrayOf("enter", "open", "unlock", "force-bar", "imbue-energy", "destroy", "burn", "dispel", "exorcise",
            "chop-down", "repair-key", "fix-pulley", "disarm", "pick-lock", "dismiss", "add-compound", "prune-vines", "repair", "mine")
    }
}
