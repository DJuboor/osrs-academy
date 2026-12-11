package content.quest.scabaras

import content.skill.agility.AgilityHandler
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_FIGHTS
import content.quest.scabaras.DealingWithScabaras.Companion.PEACE
import content.quest.scabaras.DealingWithScabaras.Companion.PRIEST
import content.quest.scabaras.DealingWithScabaras.Companion.STARTED
import content.quest.scabaras.DealingWithScabaras.Companion.CORPSE_SEEN
import content.quest.scabaras.DealingWithScabaras.Companion.VAULT
import content.quest.scabaras.DealingWithScabaras.Companion.VB_BOX
import content.quest.scabaras.DealingWithScabaras.Companion.VB_FURNACE
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.global.action.DoorActionHandler
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.update.flag.context.Animation
import core.net.packet.PacketRepository
import core.net.packet.context.DisplayModelContext
import core.net.packet.context.DisplayModelContext.ModelType
import core.net.packet.out.DisplayModel
import core.tools.RandomFunction

/**
 * The storehouses of Ullek (plane 1 of regions 13456 and 13712): the clay golem's furnace powers four levers, one in
 * each room off the hall, and all four must be pulled while it burns. Power goes highest, second highest, second
 * lowest, lowest; the chances per level are the RuneScape wiki's room tables (0%, 50% and 100% levels, straight lines
 * between). A run lives on the player until it succeeds, burns out, or the player leaves the dungeon.
 */
object ScabarasStorehouse {
    /** Room order everywhere: the narrow walkway (NE), the empty room (SE), the scarab (NW), the mysterious box (SW). */
    val SHORT = arrayOf("narrow walkway", "empty", "scarab", "mysterious box")
    val LONG = arrayOf("room with the narrow walkway", "empty room with the huge lever", "room with the huge scarab", "room with the mysterious box")
    val LEVERS = intArrayOf(28436, 28437, 28435, 28438)
    /** Doors off the hall, in room order; rooms at y 9256 lie north, at 9248 south. */
    val DOORS: Array<Location> = arrayOf(Location.create(3433, 9256, 1), Location.create(3433, 9248, 1), Location.create(3426, 9256, 1), Location.create(3426, 9248, 1))
    /** Agility, Strength and Thieving by power (highest first): the level for 0% and for 100%. */
    private val AGILITY = arrayOf(40 to 50, 45 to 65, 55 to 75, 60 to 80)
    private val STRENGTH = arrayOf(45 to 75, 60 to 80, 65 to 85, 70 to 90)
    private val THIEVING = arrayOf(40 to 60, 50 to 70, 65 to 85, 70 to 90)
    /** Life points the steam takes off the scarab, by power (the wiki's 1050/700/350/10, a tenth here). */
    val SCARAB_DAMAGE = intArrayOf(105, 70, 35, 1)

    const val GIANT_SCARAB = 6770
    const val SCARAB_SWARM = 2001
    /** Ticks one log keeps the furnace burning once the power is set (not in any source: two minutes). */
    const val BURN_TICKS = 200
    /** Logs and the Firemaking level the furnace asks for each (the wiki's table: twenty over the usual). */
    val LOGS = linkedMapOf(1511 to 21, 2862 to 21, 1521 to 35, 1519 to 50, 6333 to 55, 10810 to 62, 1517 to 65,
        6332 to 70, 12581 to 78, 1515 to 80, 1513 to 95)

    private const val A_STOKED = "scab:stoked"
    private const val A_PICKED = "scab:picked"
    private const val A_POWER = "scab:power"
    private const val A_BURN = "scab:burn-until"
    private const val A_PULLED = "scab:pulled"
    private const val A_SCARAB_DEAD = "scab:scarab-dead"
    private const val A_BOX_SOLVED = "scab:box-solved"
    private const val A_RESET = "scab:needs-reset"
    private const val A_SCARAB = "scab:scarab-npc"
    private const val A_SEALED_MSG = "scab:sealed-msg"
    const val A_VAULT = "/save:scab:vault"
    const val A_OWNER = "scab:owner"

    fun vaultOpen(player: Player) = getAttribute(player, A_VAULT, false) || DealingWithScabaras.stage(player) >= VAULT
    fun stoked(player: Player) = getAttribute(player, A_STOKED, false)
    fun needsReset(player: Player) = getAttribute(player, A_RESET, false)
    @Suppress("UNCHECKED_CAST")
    fun picked(player: Player) = getAttribute(player, A_PICKED, ArrayList<Int>()) as ArrayList<Int>
    fun power(player: Player): IntArray? = getAttribute<IntArray?>(player, A_POWER, null)
    fun level(player: Player, room: Int) = power(player)?.get(room) ?: 3
    fun burning(player: Player) = power(player) != null && GameWorld.ticks < getAttribute(player, A_BURN, 0)
    @Suppress("UNCHECKED_CAST")
    fun pulled(player: Player) = getAttribute(player, A_PULLED, HashSet<Int>()) as HashSet<Int>

    private fun chance(level: Int, range: Pair<Int, Int>): Int =
        if (level >= range.second) 100 else if (level <= range.first) 0 else (level - range.first) * 100 / (range.second - range.first)

    fun succeeds(player: Player, skill: Int, room: Int): Boolean {
        val table = when (skill) { Skills.AGILITY -> AGILITY; Skills.STRENGTH -> STRENGTH; else -> THIEVING }
        return RandomFunction.random(100) < chance(getDynLevel(player, skill), table[level(player, room)])
    }

    // --- The golem's allocation ---------------------------------------------------------------------------------

    fun canPick(player: Player, room: Int) = room !in picked(player)
    fun beginAllocation(player: Player) = setAttribute(player, A_PICKED, ArrayList<Int>())
    fun pick(player: Player, room: Int) {
        val list = picked(player)
        if (list.isEmpty()) {
            sendMessage(player, "The furnace fire dies down as power is diverted elsewhere.")
            setAttribute(player, A_STOKED, false)
            setVarbit(player, VB_FURNACE, 0)
        }
        if (room !in list) list.add(room)
        setAttribute(player, A_PICKED, list)
    }
    fun lastRoom(player: Player) = (0..3).firstOrNull { it !in picked(player) } ?: 3
    fun finishAllocation(player: Player) {
        val order = picked(player).toMutableList().also { it.add(lastRoom(player)) }
        val power = IntArray(4)
        order.forEachIndexed { level, room -> power[room] = level }
        setAttribute(player, A_POWER, power)
        setAttribute(player, A_PULLED, HashSet<Int>())
        setAttribute(player, A_SCARAB_DEAD, false)
        setAttribute(player, A_BOX_SOLVED, false)
        setAttribute(player, A_BURN, 0)
        removeAttribute(player, A_PICKED)
    }
    fun abandonAllocation(player: Player) {
        if (picked(player).isNotEmpty()) setAttribute(player, A_STOKED, false)
        removeAttribute(player, A_PICKED)
    }
    fun reset(player: Player) {
        removeAttributes(player, A_POWER, A_PULLED, A_SCARAB_DEAD, A_BOX_SOLVED, A_BURN, A_RESET, A_STOKED, A_PICKED)
        setVarbit(player, VB_FURNACE, 0)
        setVarbit(player, VB_BOX, 0)
        clearScarab(player)
    }

    // --- The furnace --------------------------------------------------------------------------------------------

    fun addLog(player: Player, log: Item) {
        val need = LOGS[log.id] ?: run { sendMessage(player, "That won't burn in this furnace."); return }
        if (getStatLevel(player, Skills.FIREMAKING) < need) {
            sendMessage(player, "You need a Firemaking level of $need to arrange these logs in the furnace.")
            return
        }
        if (!removeItem(player, log.id)) return
        player.animate(Animation(832))
        sendDialogue(player, "You place the logs in the furnace, carefully arranging them with your Firemaking skill. An inbuilt mechanism ignites them.")
        setVarbit(player, VB_FURNACE, 1)
        if (power(player) == null || needsReset(player)) {
            setAttribute(player, A_STOKED, true)
            return
        }
        val first = getAttribute(player, A_BURN, 0) <= GameWorld.ticks
        setAttribute(player, A_BURN, maxOf(GameWorld.ticks, getAttribute(player, A_BURN, 0)) + BURN_TICKS)
        if (first) watch(player)
    }

    /** Checks the run every two ticks until it is won, burns out, or the player is gone. */
    private fun watch(player: Player) {
        GameWorld.Pulser.submit(object : Pulse(2, player) {
            override fun pulse(): Boolean {
                if (!player.isActive || power(player) == null) return true
                if (getAttribute(player, A_VAULT, false)) return true
                if (GameWorld.ticks < getAttribute(player, A_BURN, 0)) return false
                sendMessage(player, "The furnace burns out, and you hear the levers slip back into place.")
                setVarbit(player, VB_FURNACE, 0)
                removeAttributes(player, A_POWER, A_PULLED, A_SCARAB_DEAD, A_BOX_SOLVED, A_BURN)
                setAttribute(player, A_RESET, true)
                clearScarab(player)
                return true
            }
        })
    }

    // --- Doors, levers, rooms -----------------------------------------------------------------------------------

    fun room(door: Location) = DOORS.indexOfFirst { it.x == door.x && it.y == door.y }

    fun door(player: Player, door: Scenery) {
        val room = room(door.location)
        if (room < 0) return
        val y = door.location.y
        val inside = if (y == 9256) player.location.y >= y else player.location.y <= y   // the door's own tile is the room's
        // sealed against going in; a player in a room when the furnace goes out still walks back to the hall
        if (!inside && !vaultOpen(player) && !burning(player)) {
            sendMessage(player, "The door is currently sealed.")
            return
        }
        val end = when {
            y == 9256 && inside -> Location.create(door.location.x, 9255, 1)
            y == 9256 -> Location.create(door.location.x, 9257, 1)
            inside -> Location.create(door.location.x, 9249, 1)
            else -> Location.create(door.location.x, 9247, 1)
        }
        DoorActionHandler.handleAutowalkDoorWithLocation(player, door, end)
        if (!inside && room == 2) runTask(player, 3) { spawnScarab(player) }
    }

    fun lever(player: Player, room: Int) {
        if (vaultOpen(player) && DealingWithScabaras.stage(player) >= VAULT) { sendMessage(player, "The lever has done its work."); return }
        if (!burning(player)) { sendMessage(player, "The lever won't move; there is no power to it."); return }
        if (room in pulled(player)) { sendMessage(player, "You have already pulled this lever."); return }
        when (room) {
            1 -> if (!succeeds(player, Skills.STRENGTH, room)) {
                player.animate(Animation(2140))
                sendMessage(player, "You strain against the huge lever, but it will not budge.")
                return
            }
            2 -> if (!getAttribute(player, A_SCARAB_DEAD, false)) { sendMessage(player, "The giant scarab won't let you near the lever."); return }
            3 -> if (!getAttribute(player, A_BOX_SOLVED, false)) { sendMessage(player, "The lever is locked by the mysterious mechanism."); return }
        }
        player.animate(Animation(2140))
        val done = pulled(player).also { it.add(room) }
        setAttribute(player, A_PULLED, done)
        sendMessage(player, "You pull the lever.")
        if (done.size == 4) {
            setAttribute(player, A_VAULT, true)
            DealingWithScabaras.setStage(player, VAULT)
            sendMessage(player, "You hear a distant grinding as the last lever falls into place; the way west is open.")
            clearScarab(player)
        }
    }

    // --- The narrow walkway -------------------------------------------------------------------------------------

    private val PIPE_SOUTH = Location.create(3433, 9259, 1)
    private val PIPE_NORTH = Location.create(3433, 9264, 1)
    private val PIT = Location.create(3433, 9261, 0)

    fun crossPipe(player: Player) {
        val northward = player.location.y <= 9260
        val start = if (northward) PIPE_SOUTH else PIPE_NORTH
        val end = if (northward) PIPE_NORTH else PIPE_SOUTH
        if (!succeeds(player, Skills.AGILITY, 0) && DealingWithScabaras.stage(player) < VAULT) {
            AgilityHandler.fail(player, 2, PIT, Animation(770), RandomFunction.random(2, 6), "You slip on the greasy pipe and fall into the cesspit below!")
            return
        }
        AgilityHandler.walk(player, -1, start, end, Animation(762), 0.0, null)
    }

    // --- The scarab room ----------------------------------------------------------------------------------------

    fun spawnScarab(player: Player) {
        if (!burning(player) || getAttribute(player, A_SCARAB_DEAD, false)) return
        val current = getAttribute<NPC?>(player, A_SCARAB, null)
        if (current != null && current.isActive) return
        val npc = NPC.create(GIANT_SCARAB, Location.create(3424, 9261, 1))
        npc.isRespawn = false
        npc.isAggressive = true
        setAttribute(npc, A_OWNER, player)
        npc.init()
        setAttribute(player, A_SCARAB, npc)
        val steam = SCARAB_DAMAGE[level(player, 2)]
        npc.skills.lifepoints = maxOf(1, npc.skills.lifepoints - steam)
        sendMessage(player, "A jet of steam scalds the giant scarab.")
        npc.attack(player)
    }

    fun clearScarab(player: Player) {
        val npc = getAttribute<NPC?>(player, A_SCARAB, null) ?: return
        if (npc.isActive) npc.clear()
        removeAttribute(player, A_SCARAB)
    }

    fun scarabKilled(player: Player) {
        setAttribute(player, A_SCARAB_DEAD, true)
        removeAttribute(player, A_SCARAB)
    }

    /** Leaving the storehouses before the vault opens brings a new scarab guardian and ends the box's work. */
    fun left(player: Player) {
        if (getAttribute(player, A_VAULT, false)) return
        setAttribute(player, A_SCARAB_DEAD, false)
        clearScarab(player)
    }

    fun boxSolved(player: Player) = setAttribute(player, A_BOX_SOLVED, true)

    // --- The quest helper's trial ---------------------------------------------------------------------------------

    private val GOLEM_AT = Location.create(3442, 9245, 1)
    private val FURNACE_AT = Location.create(3440, 9259, 1)
    private val BOX_AT = Location.create(3439, 9256, 1)
    private val MECHANISM_AT = Location.create(3426, 9244, 1)
    private val LEVER_AT = arrayOf(Location.create(3433, 9265, 1), Location.create(3433, 9242, 1), Location.create(3425, 9265, 1), Location.create(3426, 9242, 1))
    /** The power the trial is set to and the order its levers are pulled: the box highest, then the walkway, the empty room, the scarab. */
    private val ORDER = intArrayOf(3, 0, 1, 2)
    /** The golem's options for that power, in the order he asks (the box highest, the walkway, the empty room). */
    val POWER_LINES = listOf("I am ready for you to operate the levers.", "Set the mysterious box room to highest power.",
        "Set the narrow walkway room to second highest power.", "Set the empty room to second lowest power.")
    /** Burn the trial keeps in hand before it starts on a lever (each log is [BURN_TICKS]). */
    private const val BURN_HELD = 600

    /** The room off the hall [l] stands in (room order), or null in the hall. */
    fun roomAt(l: Location): Int? {
        if (l.z != 1) return null
        val east = l.x in 3429..3437; val west = l.x in 3420..3428
        return when {
            east && l.y >= 9257 -> 0; east && l.y <= 9247 -> 1; west && l.y >= 9257 -> 2; west && l.y <= 9247 -> 3; else -> null
        }
    }

    /**
     * The quest helper's trial (puzzle scab-golem): a log in the furnace and the golem's power set (the box highest,
     * the walkway, the empty room, the scarab lowest), the burn started and kept in hand while logs last, then each
     * lever in turn: the box's mechanism solved triple by triple (the server knows its runes), the greasy pipe crossed,
     * the huge lever pulled until it gives, the giant scarab killed. Null once the vault is open.
     */
    fun golemMove(player: Player): Map<String, Any>? {
        if (vaultOpen(player)) return null
        val here = player.location
        fun at(name: String, l: Location) = mapOf("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
        fun shown(l: Location, fallback: String) = getScenery(l)?.let { it.getChild(player)?.name ?: it.name }?.takeIf { it.isNotBlank() && it != "null" } ?: fallback
        fun option(o: String, name: String, l: Location) = mapOf("action" to mapOf("option" to o), "target" to at(name, l))
        val log = LOGS.keys.firstOrNull { inInventory(player, it) && getStatLevel(player, Skills.FIREMAKING) >= LOGS[it]!! }
        fun stoke(): Map<String, Any>? = log?.let { mapOf("action" to mapOf("use" to getItemName(it)), "target" to at(shown(FURNACE_AT, "Furnace"), FURNACE_AT)) }
            ?: if (getVarbit(player, VB_BOX) < 3) option("Remove fuel", shown(BOX_AT, "Storage box"), BOX_AT) else null
        val talk = mapOf("action" to mapOf("option" to "Talk-to"), "dialogue" to POWER_LINES, "target" to at("Clay golem", GOLEM_AT))
        val power = power(player)
        if (power == null) return if (needsReset(player) || stoked(player)) talk else stoke()
        if (!burning(player) || getAttribute(player, A_BURN, 0) - GameWorld.ticks < BURN_HELD) stoke()?.let { if (log != null || !burning(player)) return it }
        val room = ORDER.firstOrNull { it !in pulled(player) } ?: return null
        if (here.z == 0) {   // slipped off the pipe into the cesspit: its ladder up
            (-10..10).flatMap { dx -> (-10..10).mapNotNull { dy -> getScenery(here.transform(dx, dy, 0)) } }
                .filter { it.id in ScabarasListeners.PIT_LADDERS_UP }.minByOrNull { it.location.getDistance(here) }
                ?.let { return option("Climb", it.name, it.location) }
        }
        val inside = roomAt(here)
        if (inside != null && inside != room) return option("Open", "Door", DOORS[inside])   // back to the hall
        if (inside == null) return option("Open", "Door", DOORS[room])
        return when (room) {
            3 -> {
                if (getAttribute(player, A_BOX_SOLVED, false)) option("Pull", "Lever", LEVER_AT[3])
                else MechanismPuzzle.clicks(player)?.let { mapOf("clicks" to it) } ?: option("Investigate", "Mysterious mechanism", MECHANISM_AT)
            }
            0 -> when {
                here.y >= 9264 -> option("Pull", "Lever", LEVER_AT[0])
                else -> option("Cross", "Pipe", Location.create(3433, 9260, 1))
            }
            2 -> getAttribute<NPC?>(player, A_SCARAB, null)?.takeIf { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) }
                ?.let { option("Attack", "${it.name} (${it.id})", it.location) } ?: option("Pull", "Lever", LEVER_AT[2])
            else -> option("Pull", "Lever", LEVER_AT[room])
        }
    }

    // --- The High Priest of Scabaras ----------------------------------------------------------------------------

    /** The fighting forms: melee 6789, ranged 6790, magic 6791 (anims as the lancer, ranger and mage). */
    fun priestAttacks(player: Player, priest: NPC, style: CombatStyle?) {
        val chosen = style ?: arrayOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC)[RandomFunction.random(3)]
        val id = when (chosen) { CombatStyle.RANGE -> 6790; CombatStyle.MAGIC -> 6791; else -> 6789 }
        val old = getAttribute<NPC?>(player, "scab:priest-npc", null)
        if (old != null && old.isActive) return
        val npc = NPC.create(id, priest.location)
        npc.isRespawn = false
        npc.isWalks = false
        setAttribute(npc, A_OWNER, player)
        npc.init()
        setAttribute(player, "scab:priest-npc", npc)
        npc.attack(player)
    }

    fun priestBeaten(player: Player, npc: NPC) {
        removeAttribute(player, "scab:priest-npc")
        if (DealingWithScabaras.stage(player) in PRIEST until PEACE) setAttribute(player, ATTR_FIGHTS, getAttribute(player, ATTR_FIGHTS, 0) + 1)
        findLocalNPCs(npc.location, 10).filter { it.id == SCARAB_SWARM && getAttribute<Player?>(it, A_OWNER, null) == player }.forEach { poofClear(it) }
        sendMessage(player, "The High Priest of Scabaras staggers, beaten; he looks dazed.")
    }

    // --- The vault: traps ---------------------------------------------------------------------------------------

    private fun key(x: Int, y: Int) = (x shl 14) or y
    /** Floor traps (28525), each pair one trap. */
    val TRAPS: Set<Int> = setOf(key(3363, 9244), key(3363, 9245), key(3368, 9241), key(3369, 9241), key(3381, 9263), key(3381, 9264),
        key(3383, 9249), key(3384, 9249), key(3416, 9252), key(3417, 9252))
    private const val A_DISARMED = "scab:disarmed"

    @Suppress("UNCHECKED_CAST")
    private fun disarmed(player: Player) = getAttribute(player, A_DISARMED, HashSet<Int>()) as HashSet<Int>

    fun searchTrap(player: Player, at: Location) {
        lock(player, 3)
        player.animate(Animation(881))
        queueScript(player, 2) {
            if (RandomFunction.random(100) < minOf(95, 50 + getDynLevel(player, Skills.THIEVING) / 2)) {
                val mine = disarmed(player)
                TRAPS.filter { Math.abs((it shr 14) - at.x) <= 1 && Math.abs((it and 0x3FFF) - at.y) <= 1 }.forEach { mine.add(it) }
                setAttribute(player, A_DISARMED, mine)
                sendMessage(player, "You find the trigger plate and jam it.")
            } else {
                sendMessage(player, "You set off the trap!")
                impact(player, RandomFunction.random(2, 5))
                applyPoison(player, player, 30)
            }
            return@queueScript stopExecuting(player)
        }
    }

    fun stepped(player: Player) {
        val k = key(player.location.x, player.location.y)
        if (player.location.z != 1 || k !in TRAPS || k in disarmed(player)) return
        if (GameWorld.ticks - getAttribute(player, "scab:trap-tick", -100) < 4) return
        setAttribute(player, "scab:trap-tick", GameWorld.ticks)
        sendMessage(player, "A plate shifts under your foot and something vile sprays up at you!")
        impact(player, RandomFunction.random(6, 12))
        applyPoison(player, player, 60)
    }

    fun clearTraps(player: Player) = removeAttribute(player, A_DISARMED)

    fun sealedMessage(player: Player) {
        if (GameWorld.ticks - getAttribute(player, A_SEALED_MSG, -100) < 5) return
        setAttribute(player, A_SEALED_MSG, GameWorld.ticks)
        sendMessage(player, "The door is currently sealed.")
    }
}

/** The dungeon under the cliffs of Ullek: the sealed way west, the vault's floor traps, the High Priest's room. */
class ScabarasDungeonZone : MapZone("Scabaras dungeon", true) {
    companion object {
        val INSTANCE = ScabarasDungeonZone()
        fun inPriestRoom(l: Location) = l.z == 1 && l.x in 3363..3373 && l.y in 9259..9268
    }

    override fun move(e: Entity, from: Location, to: Location): Boolean {
        val player = e as? Player ?: return true
        if (to.z == 1 && from.x >= 3420 && to.x < 3420 && to.y in 9240..9265 && !ScabarasStorehouse.vaultOpen(player)) {
            ScabarasStorehouse.sealedMessage(player)
            return false
        }
        return true
    }

    override fun locationUpdate(e: Entity, last: Location?) {
        val player = e as? Player ?: return
        ScabarasStorehouse.stepped(player)
        val was = last != null && inPriestRoom(last)
        if (!was && inPriestRoom(player.location)) {
            player.musicPlayer.unlock(455)
            val priest = findLocalNPCs(player.location, 12).firstOrNull { it.id == SCAB_PRIEST }
            if (priest != null && DealingWithScabaras.stage(player) in DealingWithScabaras.DUNGEON until PEACE)
                runTask(player, 1) { core.game.dialogue.DialogueLabeller.open(player, ScabPriestDialogue(), priest) }
        }
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) {
            ScabarasStorehouse.left(e)
            ScabarasStorehouse.clearTraps(e)
            getAttribute<NPC?>(e, "scab:priest-npc", null)?.let { if (it.isActive) it.clear() }
        }
        return super.leave(e, logout)
    }
}

/** The room's giant scarab (level 191, 285 life points less the steam): melee and an earth-blast-looking ranged attack. */
class StorehouseScarabBehavior : NPCBehavior(ScabarasStorehouse.GIANT_SCARAB) {
    private val attacks = MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(7596, Priority.HIGH)).setMaximumHit(20),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(7596, Priority.HIGH), null, null,
            Projectile.create(null as Entity?, null, 139, 40, 30, 50, 50, 14, 255)).setMaximumHit(20))

    private fun owner(self: NPC) = getAttribute<Player?>(self, ScabarasStorehouse.A_OWNER, null)

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = attacks
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = owner(self).let { it == null || it == target }
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self) ?: return true
        if (attacker == owner) return true
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "It's not after you...")
        return false
    }
    override fun tick(self: NPC): Boolean {
        val owner = owner(self) ?: return true
        if (!owner.isActive || owner.location.regionId != self.location.regionId) { self.clear(); return true }
        if (!self.inCombat() && owner.skills.lifepoints > 0) self.attack(owner)
        return true
    }
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim is Player && state.estimatedHit > 0 && RandomFunction.roll(4)) applyPoison(victim, self, 45)
    }
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        ScabarasStorehouse.scarabKilled(owner)
        sendMessage(owner, "The giant scarab collapses. The lever is free.")
    }
}

/** The High Priest of Scabaras fighting: one style per form, and now and then a scarab swarm at his call. */
class ScabPriestBehavior : NPCBehavior(6789, 6790, 6791) {
    private val melee = MultiSwingHandler(true, SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(7612, Priority.HIGH)).setMaximumHit(16))
    private val range = MultiSwingHandler(true, SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(7607, Priority.HIGH), null, null,
        Projectile.create(null as Entity?, null, 11, 40, 30, 40, 50, 14, 255)).setMaximumHit(16))
    private val magic = MultiSwingHandler(true, SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(7615, Priority.HIGH), null, null,
        Projectile.create(null as Entity?, null, 139, 40, 30, 40, 50, 14, 255)).setMaximumHit(16))

    private fun owner(self: NPC) = getAttribute<Player?>(self, ScabarasStorehouse.A_OWNER, null)

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler =
        when (self.id) { 6790 -> range; 6791 -> magic; else -> melee }
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = owner(self).let { it == null || it == target }
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        owner(self).let { it == null || it == attacker }
    override fun tick(self: NPC): Boolean {
        val owner = owner(self) ?: return true
        if (!owner.isActive || !ScabarasDungeonZone.inPriestRoom(owner.location)) { self.clear(); return true }
        if (!self.inCombat() && owner.skills.lifepoints > 0) self.attack(owner)
        val t = getAttribute(self, "scab:t", 0) + 1
        setAttribute(self, "scab:t", t)
        if (t % 25 == 12) {
            val swarms = findLocalNPCs(self.location, 10).count { it.id == ScabarasStorehouse.SCARAB_SWARM && getAttribute<Player?>(it, ScabarasStorehouse.A_OWNER, null) == owner }
            if (swarms < 2) {
                self.animate(Animation(7615))
                val at = RegionManager.getSpawnLocation(owner, self) ?: self.location
                val swarm = NPC.create(ScabarasStorehouse.SCARAB_SWARM, at)
                swarm.isRespawn = false
                setAttribute(swarm, ScabarasStorehouse.A_OWNER, owner)
                swarm.init()
                swarm.attack(owner)
            }
        }
        return true
    }
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim is Player && state.estimatedHit > 0 && RandomFunction.roll(5)) applyPoison(victim, self, 45)
    }
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        ScabarasStorehouse.priestBeaten(owner, self)
    }
}

/**
 * The mysterious mechanism (interface 269, "buttons cogs pinion counter 20"): 36 tiles (components 8 to 43) hide
 * twelve runes three times each; up to three show at once, and three alike stay. Every third tile turned costs a try
 * from the counter (components 48 and 49, tens and units). The cog, pinion and switch (45 to 47) each work once a
 * go: a Thieving roll at the room's power adds five tries, a slip takes one or two away. Closing the box is a failed go.
 */
object MechanismPuzzle {
    const val IFACE = 269
    const val SCRATCHY = 661
    /** The tile face and the twelve rune faces: unreferenced models beside the face in the cache (guessed order). */
    const val FACE = 31025
    val RUNES = intArrayOf(31026, 31027, 31028, 31029, 31031, 31032, 31033, 31034, 31035, 31036, 31038, 31039)

    class State(val layout: IntArray, var tries: Int) {
        val solved = BooleanArray(36)
        val open = ArrayList<Int>()
        val parts = BooleanArray(3)
        var flips = 0
    }

    private const val A_STATE = "scab:mechanism"
    fun state(player: Player) = getAttribute<State?>(player, A_STATE, null)

    fun open(player: Player) {
        if (ScabarasStorehouse.power(player) == null || !ScabarasStorehouse.burning(player)) {
            sendMessage(player, "The mechanism is still; there is no power to it.")
            return
        }
        val layout = (0 until 36).map { it / 3 }.shuffled().toIntArray()
        setAttribute(player, A_STATE, State(layout, 20))
        openInterface(player, IFACE)
        redraw(player)
    }

    fun redraw(player: Player) {
        val s = state(player) ?: return
        for (i in 0 until 36) {
            val model = if (s.solved[i] || i in s.open) RUNES[s.layout[i]] else FACE
            PacketRepository.send(DisplayModel::class.java, DisplayModelContext(player, ModelType.MODEL, model, 0, IFACE, 8 + i))
        }
        setInterfaceText(player, (s.tries / 10).toString(), IFACE, 48)
        setInterfaceText(player, (s.tries % 10).toString(), IFACE, 49)
    }

    fun press(player: Player, tile: Int) {
        val s = state(player) ?: return
        if (s.solved[tile] || tile in s.open) return
        if (s.open.size == 3) s.open.clear()
        s.open.add(tile)
        if (s.open.size == 3) {
            s.tries--
            if (s.open.map { s.layout[it] }.distinct().size == 1) { s.open.forEach { s.solved[it] = true }; s.open.clear() }
        }
        redraw(player)
        if (s.solved.all { it }) {
            removeAttribute(player, A_STATE)
            closeInterface(player)
            ScabarasStorehouse.boxSolved(player)
            sendMessage(player, "The runes click into place and the mechanism releases the lever.")
        } else if (s.tries <= 0 && s.open.size != 1 && s.open.size != 2) {
            fail(player, "The mechanism grinds to a halt. You will have to start again.")
        }
    }

    fun manipulate(player: Player, part: Int) {
        val s = state(player) ?: return
        if (s.parts[part]) return
        s.parts[part] = true
        if (ScabarasStorehouse.succeeds(player, Skills.THIEVING, 3)) {
            s.tries += 5
            sendMessage(player, "You interfere with the mechanism and win yourself more time.")
        } else {
            s.tries = maxOf(0, s.tries - RandomFunction.random(1, 3))
            sendMessage(player, "The mechanism jerks the wrong way.")
        }
        redraw(player)
        if (s.tries <= 0) fail(player, "The mechanism grinds to a halt. You will have to start again.")
    }

    /**
     * The mechanism's answer while it is open: each rune's three tiles in turn, the one half turned finished first, so
     * every try turns a matching three (twelve tries of the twenty).
     */
    fun clicks(player: Player): List<Map<String, Any>>? {
        val s = state(player) ?: return null
        val first = s.open.firstOrNull()?.let { s.layout[it] }
        val runes = (listOfNotNull(first) + (0 until 12)).distinct().filter { r -> (0 until 36).any { s.layout[it] == r && !s.solved[it] } }
        if (s.open.isNotEmpty() && s.open.map { s.layout[it] }.distinct().size > 1) {
            // a mixed half turn from before: finish it with any tile, then the triples
            val pad = (0 until 36).first { !s.solved[it] && it !in s.open }
            return (listOf(pad) + runes.flatMap { r -> (0 until 36).filter { s.layout[it] == r && !s.solved[it] && it != pad } })
                .map { linkedMapOf<String, Any>("interface" to IFACE, "component" to 8 + it, "option" to "Select") }
        }
        return runes.flatMap { r -> (0 until 36).filter { s.layout[it] == r && !s.solved[it] && it !in s.open } }
            .map { linkedMapOf<String, Any>("interface" to IFACE, "component" to 8 + it, "option" to "Select") }
    }

    fun fail(player: Player, message: String) {
        removeAttribute(player, A_STATE)
        closeInterface(player)
        sendMessage(player, message)
    }

    fun closed(player: Player) {
        if (state(player) != null) {
            removeAttribute(player, A_STATE)
            sendMessage(player, "You let go of the mechanism and the runes spin back.")
        }
    }
}

class MechanismInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(MechanismPuzzle.IFACE) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                in 8..43 -> MechanismPuzzle.press(player, buttonID - 8)
                in 45..47 -> MechanismPuzzle.manipulate(player, buttonID - 45)
            }
            return@on true
        }
        onClose(MechanismPuzzle.IFACE) { player, _ ->
            MechanismPuzzle.closed(player)
            return@onClose true
        }
    }
}

/**
 * Up the ladder east of the High Priest's altar: the corpse on the embalming table sits up. Played in a copy of
 * Sophanem's middle square (13099); the embalming room is plane 2 at local 13..22, 13..24.
 */
class CorpseCutscene(player: Player) : Cutscene(player) {
    private val priest = HIGH_PRIEST
    private val corpse = 6783

    override fun setup() {
        setExit(Location.create(3282, 2769, 2))
        loadRegion(13099)
        addNPC(priest, 19, 21, Direction.SOUTH, 2)
        addNPC(corpse, 17, 20, Direction.EAST, 2)
    }

    override fun runStage(stage: Int) {
        val e = FacialExpression.NEUTRAL
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> { teleport(player, 18, 18, 2); moveCamera(18, 16, 400); rotateCamera(17, 20, 150); fadeFromBlack(); timedUpdate(3) }
            2 -> dialogueUpdate(priest, e, "Here is the young lady whose corpse you are supposed to see. Go closer and see if you can identify her. If we know her name, Icthlarin's blessings will come to her faster.")
            3 -> playerDialogueUpdate(FacialExpression.HALF_ASKING, "Are you sure I should know her? She doesn't look at all familiar, to be honest.")
            4 -> dialogueUpdate(priest, e, "I was afraid that might be the case. I suppose we should start the embalming process with all haste. Until it is complete we can't be sure that her spirit is at rest.")
            5 -> dialogueUpdate(priest, FacialExpression.SAD, "Indeed, I have a feeling as if her spirit could be in some great anguish.")
            6 -> playerDialogueUpdate(FacialExpression.HALF_ASKING, "Is there anything I could do to help?")
            7 -> dialogueUpdate(priest, e, "I wouldn't have thought so. The process of embalming is extremely grisly. I will have to replace her internal organs with herbs, spices, and resin.")
            8 -> dialogueUpdate(priest, e, "It's certainly not a job for an amateur. I'll start with the brain...")
            9 -> { getNPC(priest)?.animate(Animation(832)); dialogueUpdate(corpse, FacialExpression.SAD, "Uuurgh... Don't pull my brain out... I still need it.") }
            10 -> playerDialogueUpdate(FacialExpression.AMAZED, "It's a miracle! She lives!")
            11 -> dialogueUpdate(priest, FacialExpression.ANGRY, "It's a disaster! Icthlarin promotes peaceful death.")
            12 -> playerDialogueUpdate(e, "But this young lady can go on to enjoy a rich and fulfilling life.")
            13 -> dialogueUpdate(priest, FacialExpression.SAD, "I'll be defrocked for promoting revivification! Woe is me!")
            14 -> playerDialogueUpdate(e, "You are the High Priest. Just exert your religious prerogatives on your minions.")
            15 -> dialogueUpdate(priest, FacialExpression.THINKING, "I'm not sure what that means but it sounds promising.")
            16 -> dialogueUpdate(corpse, FacialExpression.ANNOYED, "Would you two argue more quietly. I'm not feeling so good here.")
            17 -> dialogueUpdate(priest, FacialExpression.ANGRY, "Why couldn't you just be dead? The youth of today are always causing trouble.")
            18 -> dialogueUpdate(corpse, FacialExpression.ANNOYED, "Can't you just let me recover? Those cadavaberries aren't exactly good for the digestion.")
            19 -> dialogueUpdate(corpse, FacialExpression.ANNOYED, "Plus, I have a terrible headache, my clothes have been ruined and this priest is gibbering like a loon.")
            20 -> playerDialogueUpdate(FacialExpression.HALF_ASKING, "Maisa?")
            21 -> dialogueUpdate(priest, e, "I can tell when I'm not wanted. I shall leave you two to your delightful reunion.")
            22 -> end {
                DealingWithScabaras.setStage(player, CORPSE_SEEN)
                resetCamera()
            }
        }
    }
}
