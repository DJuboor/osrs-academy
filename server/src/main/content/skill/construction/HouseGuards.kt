package content.skill.construction

import content.skill.construction.Decoration
import content.skill.construction.HouseManager
import content.skill.construction.RoomProperties
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.agg.AggressiveBehavior
import core.game.node.entity.npc.agg.AggressiveHandler
import core.game.node.entity.player.Player
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion

/**
 * The dungeon's guards and monsters (2009: the oubliette's, the dungeon rooms' and the treasure room's guardian). In
 * building mode they stand as scenery the owner places; with building mode off each is taken down and its NPC spawned
 * in its place when the house loads. They attack the house's guests and never its owner, respawn like any monster,
 * drop nothing, and a guest killed by one loses nothing (HouseZone's death rule). The oubliette's guard and the
 * Rocnar only fight while the throne lever's challenge mode is on (the 2009 Oubliette page).
 */
object HouseGuards {
    /** The NPC that each guard decoration becomes (the 530 cache's house monsters, 3581-3594). */
    @JvmField val NPCS = mapOf(
        Decoration.SKELETON_GUARD to 3581, Decoration.GUARD_DOG to 3582, Decoration.HOBGOBLIN to 3583,
        Decoration.TROLL to 3584, Decoration.HUGE_SPIDER to 3585, Decoration.HELLHOUND to 3586,
        Decoration.BABY_RED_DRAGON to 3588, Decoration.KALPHITE_SOLDIER to 3589, Decoration.STEEL_DRAGON to 3590,
        Decoration.DAGANNOTH to 3591, Decoration.TOK_XIL to 3592, Decoration.DEMON to 3593, Decoration.ROCNAR to 3594,
    )
    private val GUARDIANS = setOf(Decoration.DEMON, Decoration.KALPHITE_SOLDIER, Decoration.TOK_XIL, Decoration.DAGANNOTH, Decoration.STEEL_DRAGON)

    /** NPC attribute: the house the NPC guards. */
    const val HOUSE = "poh:house"
    /** NPC attribute: it fights only in challenge mode. */
    const val CHALLENGE_ONLY = "poh:challenge-only"

    /** Guests of the guard's house, never its owner. */
    @JvmField val GUESTS_ONLY = object : AggressiveBehavior() {
        override fun canSelectTarget(entity: Entity, target: Entity): Boolean {
            if (target !is Player || !target.isActive || DeathTask.isDead(target)) return false
            val npc = entity as? NPC ?: return false
            return targetable(npc, target) && (target.properties.isMultiZone || !target.inCombat())
        }
    }

    /** Whether the house guard [npc] may fight [player]: a guest in its house (and challenge mode, if it waits for it). */
    @JvmStatic fun targetable(npc: NPC, player: Player): Boolean {
        val house = npc.getAttribute<HouseManager?>(HOUSE, null) ?: return false
        if (Poh.isOwner(player, house) || !Poh.inHouse(player, house)) return false
        if (npc.getAttribute(CHALLENGE_ONLY, false) && Poh.state(house).challenge == PohState.OFF) return false
        return true
    }

    /** Spawns the house's dungeon guards and its menageries' kept pets (none in building mode); clears the last load's first. */
    @JvmStatic fun spawn(house: HouseManager) {
        clear(house)
        Poh.state(house).apply { challenge = PohState.OFF; caged.forEach { it.locks.unlockMovement() }; caged.clear(); games.clear() } // a new instance: its guests, expelled, leave after this and are caged no longer
        if (house.isBuildingMode) return
        Menagerie.spawn(house)
        DungeonTraps.hide(house)
        val dungeon = house.dungeonRegion as? DynamicRegion ?: return
        val state = Poh.state(house)
        val rooms = house.rooms[3]
        for (x in 0 until 8) for (y in 0 until 8) {
            val room = rooms[x][y] ?: continue
            val chunk = dungeon.chunks[x][y][0] ?: continue
            for (spot in room.hotspots) {
                val deco = spot.hotspot.decorations.getOrNull(spot.decorationIndex) ?: continue
                val id = NPCS[deco] ?: continue
                val loc = chunk.currentBase.transform(spot.currentX, spot.currentY, 0)
                RegionManager.getObject(loc.x, loc.y, loc.z, deco.objectId, -1)?.let { SceneryBuilder.remove(it) }
                val npc = NPC(id, loc)
                npc.setAttribute(HOUSE, house)
                if (room.properties == RoomProperties.OUBILETTE) npc.setAttribute(CHALLENGE_ONLY, true)
                npc.setAttribute("disable:drop", true)
                npc.isRespawn = true
                npc.isWalks = deco != Decoration.ROCNAR
                npc.walkRadius = 3
                npc.init()
                npc.isAggressive = true
                npc.aggressiveHandler = AggressiveHandler(npc, GUESTS_ONLY).apply {
                    radius = 6
                    isAllowTolerance = false
                    chanceRatio = 10
                }
                state.npcs.add(npc)
                if (deco in GUARDIANS) state.guardian = npc
            }
        }
    }

    /**
     * Takes the house's NPCs spawned in [regionIds] (an instance being torn down) out of the world, except in the
     * regions the owner is in now: toggling building mode rebuilds the house, and the new instance keeps its own.
     */
    @JvmStatic fun clearIn(house: HouseManager, owner: Player, vararg regionIds: Int) {
        val state = Poh.state(house)
        val live = if (Poh.inHouse(owner, house)) setOf(house.houseRegion?.id, house.dungeonRegion?.id) else emptySet()
        val gone = state.npcs.filter { val r = it.properties.spawnLocation?.regionId; r in regionIds.toList() && r !in live }
        for (npc in gone) npc.clear()
        state.npcs.removeAll(gone)
        if (state.guardian in gone) state.guardian = null
    }

    /** Takes the house's guards out of the world. */
    @JvmStatic fun clear(house: HouseManager) {
        val state = Poh.state(house)
        for (npc in state.npcs) npc.clear()
        state.npcs.clear()
        state.guardian = null
    }

    /** Whether the treasure room's guardian is down (or none was built): its chest opens. */
    @JvmStatic fun guardianDown(house: HouseManager): Boolean {
        val npc = Poh.state(house).guardian ?: return true
        return !npc.isActive || npc.isRespawning || DeathTask.isDead(npc)
    }
}
