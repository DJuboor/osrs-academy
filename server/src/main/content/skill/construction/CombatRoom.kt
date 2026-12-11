package content.skill.construction

import core.api.addDialogueAction
import core.api.addItem
import core.api.amountInInventory
import core.api.forceMove
import core.api.freeSlots
import core.api.removeItem
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.Option
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * The combat room's rings (2009 Combat room pages; Party Pete's game book). Climbing over the ropes (or walking
 * through a ranging pedestal's magic barrier, or stepping onto the balance beam) puts a player in the ring: there he
 * can fight any other player in the same ring, safely; whoever "dies" is put back outside the ropes at full health and
 * loses nothing. The ring's rules, checked on every attack:
 *  - boxing ring: melee, bare hands or boxing gloves, nothing else worn;
 *  - fencing ring: melee, a weapon and nothing else worn;
 *  - combat ring: anything goes;
 *  - ranging pedestals: Ranged or Magic only;
 *  - balance beam: the pugel only. Stand-on climbs onto the beam's near half (530's beam anims: 3599 up, 3598 down,
 *    3597 knocked off; render 1382 balances on it) and wields a pugel while the one taken from the rack stays in the
 *    pack (the cache's pugel has no Wield option but has worn models); the two fighters face each other on the beam's
 *    middle tiles and can't step off it. The loser is knocked off.
 * The glove rack gives boxing gloves; the weapons rack adds the wooden sword and shield, the extra rack the pugel.
 * None of them leaves the house (PohZone.leave strips them).
 */
object CombatRoom {
    enum class Ring { BOXING, FENCING, COMBAT, PEDESTALS, BEAM }

    const val RING = "poh:ring"
    const val OUT = "poh:ring-out"
    private const val STOWED = "poh:beam-stowed"

    val BOXING_ROPES = intArrayOf(13129, 13130, 13131, 13132)
    const val FENCING_ROPE = 13133
    const val COMBAT_ROPE = 13137
    val BEAM = intArrayOf(13142, 13143, 13144)
    val BARRIER = intArrayOf(13145, 13146)
    val GLOVES = intArrayOf(7671, 7673)
    const val WOODEN_SWORD = 7675
    const val WOODEN_SHIELD = 7676
    const val PUGEL = 7679
    /** The house's own items: they vanish when their holder leaves the house (the 2009 item pages). */
    @JvmField val HOUSE_ITEMS = intArrayOf(7671, 7673, WOODEN_SWORD, WOODEN_SHIELD, 7677, 7678, PUGEL)

    const val CLIMB_ANIM = 839
    const val BEAM_UP = 3599
    const val BEAM_DOWN = 3598
    const val BEAM_FALL = 3597
    /**
     * The pugel's balance-beam render set (item_configs.json gives it, with the set's stand 3594 and walk 3600: appearance
     * takes a weapon's render set only when the weapon names a walk anim).
     */
    const val PUGEL_RENDER = 1382

    fun ringFor(id: Int): Ring = when (id) {
        in BOXING_ROPES -> Ring.BOXING
        FENCING_ROPE -> Ring.FENCING
        COMBAT_ROPE -> Ring.COMBAT
        in BEAM -> Ring.BEAM
        else -> Ring.PEDESTALS
    }

    @JvmStatic fun ringOf(player: Player): Ring? = player.getAttribute<Ring?>(RING, null)

    /** True while [player] stands on the balance beam: he can't walk off it (HouseZone.move asks). */
    @JvmStatic fun onBeam(player: Player) = ringOf(player) == Ring.BEAM

    /**
     * The tile across [obj] from [from]. A rope is a wall on one edge of its tile (rotation 0 west, 1 north, 2 east,
     * 3 south): from the tile you cross to its neighbour past that edge, from the neighbour back onto the tile. Anything
     * else is stepped over, one tile past it.
     */
    @JvmStatic fun across(from: Location, obj: Scenery): Location {
        val loc = obj.location
        if (obj.type == 0) {
            val dx = intArrayOf(-1, 0, 1, 0)[obj.rotation and 3]
            val dy = intArrayOf(0, 1, 0, -1)[obj.rotation and 3]
            return if (from == loc) loc.transform(dx, dy, 0) else loc
        }
        return loc.transform(Integer.signum(loc.x - from.x), Integer.signum(loc.y - from.y), 0)
    }

    /** Why [player] can't fight in [ring] as he is dressed, or null if he can. */
    @JvmStatic fun dressViolation(player: Player, ring: Ring): String? {
        val eq = player.equipment
        when (ring) {
            Ring.BOXING -> {
                for (slot in 0 until eq.capacity()) {
                    val item = eq.get(slot) ?: continue
                    if (slot == EquipmentContainer.SLOT_WEAPON && item.id in GLOVES) continue
                    return "You can only wear boxing gloves in the boxing ring."
                }
            }
            Ring.FENCING -> {
                for (slot in 0 until eq.capacity()) {
                    if (slot == EquipmentContainer.SLOT_WEAPON || eq.get(slot) == null) continue
                    return "You can't wear armour or jewellery in the fencing ring."
                }
            }
            Ring.BEAM -> if (eq.get(EquipmentContainer.SLOT_WEAPON)?.id != PUGEL) return "You can only fight with the pugel on the balance beam."
            else -> {}
        }
        return null
    }

    /** Marks [player] as in [ring], to be put back at [out] when he leaves or loses. */
    @JvmStatic fun join(player: Player, ring: Ring, out: Location) {
        player.setAttribute(OUT, out)
        player.setAttribute(RING, ring)
        player.skullManager.isSkullCheckDisabled = true
        player.skullManager.isWilderness = true
        player.interaction.set(Option._P_ATTACK)
    }

    /** Puts [player] in [ring] at [to] at once (no climb). */
    @JvmStatic fun enter(player: Player, ring: Ring, to: Location) {
        dressViolation(player, ring)?.let { sendMessage(player, it); return }
        join(player, ring, player.location)
        player.properties.teleportLocation = to
    }

    /**
     * Takes [player] out of his ring, to [to] (or where he came in): climbing ([anim] with a forced move) or, with no
     * anim, at once. Off the beam, the pugel he wielded goes and his own weapon and shield go back on.
     */
    @JvmStatic fun leave(player: Player, to: Location? = null, anim: Int = -1) {
        val ring = ringOf(player)
        val out = player.getAttribute<Location?>(OUT, null)
        player.removeAttribute(RING)
        player.removeAttribute(OUT)
        player.skullManager.isWilderness = false
        player.skullManager.isSkullCheckDisabled = false
        player.interaction.remove(Option._P_ATTACK)
        player.properties.combatPulse.stop()
        if (ring == Ring.BEAM) unstow(player)
        val dest = to ?: out ?: return
        if (anim >= 0 && dest != player.location) forceMove(player, player.location, dest, 0, 40, null, anim)
        else if (dest != player.location) player.properties.teleportLocation = dest
    }

    /** May [attacker] hit [target] in the combat room with [style]? Null if neither is in a ring (not ours to say). */
    @JvmStatic fun allows(attacker: Player, target: Player, style: CombatStyle?, message: Boolean): Boolean? {
        val ring = ringOf(attacker)
        val other = ringOf(target)
        if (ring == null && other == null) return null
        val ok = ring != null && ring == other && when (ring) {
            Ring.BOXING, Ring.FENCING, Ring.BEAM -> style == null || style == CombatStyle.MELEE
            Ring.PEDESTALS -> style == null || style == CombatStyle.RANGE || style == CombatStyle.MAGIC
            Ring.COMBAT -> true
        } && dressViolation(attacker, ring) == null
        if (!ok && message) sendMessage(attacker, when {
            ring == null || ring != other -> "You can only fight someone in the same ring as you."
            dressViolation(attacker, ring) != null -> dressViolation(attacker, ring)!!
            ring == Ring.PEDESTALS -> "You can only use Ranged or Magic on the pedestals."
            else -> "You can only use melee in this ring."
        })
        return ok
    }

    /**
     * A fighter beaten in the ring: out of it (knocked off the beam), full health, nothing lost; whoever was fighting
     * him stops. True if [player] was in a ring.
     */
    @JvmStatic fun beaten(player: Player): Boolean {
        val ring = ringOf(player) ?: return false
        for (p in RegionManager.getLocalPlayers(player.location, 8)) {
            if (p === player || p.properties.combatPulse.getVictim() !== player) continue
            p.properties.combatPulse.stop()
            sendMessage(p, if (ring == Ring.BEAM) "You knock ${player.username} off the balance beam!" else "You have defeated ${player.username}!")
        }
        player.fullRestore()
        if (ring == Ring.BEAM) {
            sendMessage(player, "You have been knocked off the balance beam!")
            leave(player, anim = BEAM_FALL)
        } else {
            sendMessage(player, "You have been defeated!")
            leave(player)
        }
        return true
    }

    // --- the balance beam

    /** The run of beam tiles through [obj], end to end along the beam. */
    @JvmStatic fun beamTiles(obj: Scenery): List<Location> {
        fun isBeam(l: Location) = BEAM.any { RegionManager.getObject(l.x, l.y, l.z, it, -1) != null }
        val loc = obj.location
        val dx = if (isBeam(loc.transform(1, 0, 0)) || isBeam(loc.transform(-1, 0, 0))) 1 else 0
        val dy = 1 - dx
        var start = loc
        while (isBeam(start.transform(-dx, -dy, 0))) start = start.transform(-dx, -dy, 0)
        val tiles = ArrayList<Location>()
        var at = start
        while (isBeam(at) && tiles.size < 8) { tiles.add(at); at = at.transform(dx, dy, 0) }
        return tiles
    }

    /**
     * Where [player] stands on the beam through [obj], climbing on from [from]'s side of it: the middle tile on the half
     * he clicked, and the other middle tile, which he faces.
     */
    @JvmStatic fun beamSpot(obj: Scenery): Pair<Location, Location>? {
        val tiles = beamTiles(obj)
        if (tiles.size < 2) return null
        val mid = tiles.size / 2
        val a = tiles[mid - 1]
        val b = tiles[mid]
        return if (tiles.indexOf(obj.location) < mid) a to b else b to a
    }

    /** The floor tile beside [spot] (across the beam's line) nearest [from]: where a player climbs on and off. */
    @JvmStatic fun beside(spot: Location, facing: Location, from: Location): Location {
        val px = if (spot.x == facing.x) 1 else 0
        val py = 1 - px
        val one = spot.transform(px, py, 0)
        val two = spot.transform(-px, -py, 0)
        return if (from.getDistance(one) <= from.getDistance(two)) one else two
    }

    /** [player] climbs onto the beam through [obj]. */
    @JvmStatic fun standOn(player: Player, obj: Scenery): Boolean {
        if (ringOf(player) != null) return false
        val (spot, facing) = beamSpot(obj) ?: return false
        if (RegionManager.getLocalPlayers(spot, 0).any { it !== player && it.location == spot }) {
            sendMessage(player, "Someone is already standing on that end of the beam.")
            return false
        }
        if (amountInInventory(player, PUGEL) == 0 && player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id != PUGEL) {
            sendMessage(player, "You need a pugel from the weapons rack to fight on the balance beam.")
            return false
        }
        val held = listOf(EquipmentContainer.SLOT_WEAPON, EquipmentContainer.SLOT_SHIELD).mapNotNull { player.equipment.get(it) }
            .filter { it.id != PUGEL }
        if (held.size > freeSlots(player)) {
            sendMessage(player, "You need room in your pack to put away your weapon before you get on the beam.")
            return false
        }
        // put the player's own weapon and shield away; the pugel goes in his hands
        player.setAttribute(STOWED, held.map { it.id }.toIntArray())
        for (slot in listOf(EquipmentContainer.SLOT_WEAPON, EquipmentContainer.SLOT_SHIELD)) {
            val item = player.equipment.get(slot) ?: continue
            player.equipment.replace(null, slot)
            if (item.id != PUGEL) player.inventory.add(item)
        }
        player.equipment.replace(Item(PUGEL), EquipmentContainer.SLOT_WEAPON)
        player.appearance.sync()
        join(player, Ring.BEAM, player.location)
        val dir = Direction.getDirection(Integer.signum(facing.x - spot.x), Integer.signum(facing.y - spot.y))
        forceMove(player, player.location, spot, 0, 40, dir, BEAM_UP) { player.faceLocation(facing) }
        return true
    }

    /** Off the beam: the wielded pugel goes, the weapon and shield he had on come back out of the pack. */
    private fun unstow(player: Player) {
        if (player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == PUGEL) player.equipment.replace(null, EquipmentContainer.SLOT_WEAPON)
        for (id in player.getAttribute(STOWED, IntArray(0))) {
            if (!removeItem(player, Item(id))) continue
            if (!player.equipment.add(Item(id), true, false)) player.inventory.add(Item(id))
        }
        player.removeAttribute(STOWED)
        player.appearance.sync()
    }

    /** Strips the house's own items from [player] (he is leaving the house). */
    @JvmStatic fun stripHouseItems(player: Player) {
        for (id in HOUSE_ITEMS) {
            player.inventory.remove(Item(id, player.inventory.getAmount(id)))
            for (slot in 0 until player.equipment.capacity()) if (player.equipment.get(slot)?.id == id) player.equipment.replace(null, slot)
        }
    }
}

class CombatRoomListener : InteractionListener {
    override fun defineListeners() {
        on(CombatRoom.BOXING_ROPES + intArrayOf(CombatRoom.FENCING_ROPE, CombatRoom.COMBAT_ROPE), IntType.SCENERY, "climb-over") { player, node ->
            climb(player, node as Scenery, CombatRoom.CLIMB_ANIM)
            true
        }
        on(CombatRoom.BARRIER, IntType.SCENERY, "walk-through") { player, node ->
            climb(player, node as Scenery, 819)
            true
        }
        on(CombatRoom.BEAM, IntType.SCENERY, "stand-on") { player, node ->
            if (usable(player)) CombatRoom.standOn(player, node as Scenery)
            true
        }
        on(CombatRoom.BEAM, IntType.SCENERY, "get-down") { player, _ ->
            if (CombatRoom.onBeam(player)) CombatRoom.leave(player, anim = CombatRoom.BEAM_DOWN)
            true
        }
        on(13381, IntType.SCENERY, "search") { player, _ -> take(player, CombatRoom.GLOVES.toList()); true }
        on(13382, IntType.SCENERY, "search") { player, _ -> take(player, CombatRoom.GLOVES.toList() + listOf(CombatRoom.WOODEN_SWORD, CombatRoom.WOODEN_SHIELD)); true }
        on(13383, IntType.SCENERY, "search") { player, _ -> take(player, CombatRoom.GLOVES.toList() + listOf(CombatRoom.WOODEN_SWORD, CombatRoom.WOODEN_SHIELD, CombatRoom.PUGEL)); true }
    }

    override fun defineDestinationOverrides() {
        // walk to the rope's own tile from outside the ring, to the tile past its edge from inside (the default
        // destination for a wall is one side only, which can't be reached from the other)
        val ropes = CombatRoom.BOXING_ROPES + intArrayOf(CombatRoom.FENCING_ROPE, CombatRoom.COMBAT_ROPE) + CombatRoom.BARRIER
        setDest(IntType.SCENERY, ropes, "climb-over", "walk-through") { e, node ->
            val rope = node as Scenery
            if (e is Player && CombatRoom.ringOf(e) != null && rope.type == 0) CombatRoom.across(rope.location, rope)
            else rope.location.transform(0, 0, 0) // a copy: MovementPulse ignores an override that is the node's own location
        }
        // climb onto the beam from the floor beside the tile he'll stand on
        setDest(IntType.SCENERY, CombatRoom.BEAM, "stand-on", "get-down") { e, node ->
            val beam = node as Scenery
            if (CombatRoom.onBeam(e as Player)) return@setDest e.location.transform(0, 0, 0)
            val (spot, facing) = CombatRoom.beamSpot(beam) ?: return@setDest beam.location.transform(0, 0, 0)
            CombatRoom.beside(spot, facing, e.location)
        }
    }

    private fun usable(player: Player): Boolean {
        if (Poh.houseAt(player)?.isBuildingMode == true) {
            sendMessage(player, "You can't use the ring in building mode.")
            return false
        }
        return true
    }

    private fun climb(player: Player, rope: Scenery, anim: Int) {
        if (!usable(player)) return
        val to = CombatRoom.across(player.location, rope)
        if (CombatRoom.ringOf(player) != null) {
            CombatRoom.leave(player, to, anim)
            return
        }
        val ring = CombatRoom.ringFor(rope.id)
        CombatRoom.dressViolation(player, ring)?.let { sendMessage(player, it); return }
        CombatRoom.join(player, ring, player.location)
        forceMove(player, player.location, to, 0, 40, null, anim)
    }

    private fun take(player: Player, ids: List<Int>) {
        val names = ids.map { ItemDefinition.forId(it).name + if (it == 7673) " (blue)" else if (it == 7671) " (red)" else "" }
        sendDialogueOptions(player, "What would you like to take?", *names.take(5).toTypedArray())
        addDialogueAction(player) { p, button ->
            val id = ids.getOrNull(button - 2) ?: return@addDialogueAction
            if (freeSlots(p) == 0) sendMessage(p, "You don't have enough inventory space.") else addItem(p, id)
        }
    }
}
