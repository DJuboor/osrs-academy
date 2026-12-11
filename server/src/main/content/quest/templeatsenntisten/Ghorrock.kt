package content.quest.templeatsenntisten

import content.quest.templeatsenntisten.TempleAtSenntisten.Companion as Q
import content.quest.templeatsenntisten.TempleIds as I
import content.skill.magic.SpellListener
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation

/**
 * Ghorrock's frozen fortress and the dungeon under it, The Temple at Senntisten's way to the Frostenhorn.
 *
 * The fortress: the heat globe from the ruined backpack on the entrance pedestal melts the ice block enough to squeeze
 * past (575's multilocs on varbit 5860, the player's own); the courtyard's walls and ramparts lead to the trapdoor down;
 * the imperfect globe pushed from the smashed globe-holder (5861) rolls down the snowdrift into the dungeon's pit.
 *
 * The dungeon: ten pedestals (61100-61109; with a globe on, their radiant forms 61180-61189) each hold the ice blocks
 * they face melted while a heat globe sits on them; a melting block lets out a waterfiend, which a refreezing block turns
 * into an icefiend. Globes are placed, taken, or telegrabbed from across the ice (the spell, or the pedestal's own
 * option with its runes); one more is shot through the alcove's pipe with a hammer onto the south-east pedestal. The
 * dungeon's state is the world's, as 575's loc swaps make it; it goes back to its start once nobody is in the dungeon.
 *
 * Which block each pedestal faces is this file's reading of the walkthrough of December 2009 (the steps it names: the
 * middle room's pedestal opens the way west, the north-west room's the trapdoor down, the lower floor's north pedestal
 * the way east, the pit the long corridor, the pipe's pedestal the south rooms); the four blocks it does not name are
 * given to the pedestals it does not use; the eighth block (2892,10318 upper floor) is left frozen. 619's map puts its
 * loose globe (61085, varbit 5864) in the upper south-west corner, where the 2009 walkthrough has the player pick one up
 * in the lower floor's room south of the trapdoor: a second copy stands there, and either gives the one globe.
 */
object Ghorrock {
    /** The ten pedestals, in id order from 61100. */
    val PEDESTALS = listOf(
        Location.create(2911, 10336, 0), // 0: the pit, under the courtyard's snowdrift
        Location.create(2927, 10320, 0), // 1: the south-east room, under the pipe's far end
        Location.create(2896, 10319, 0), // 2: the south-west room: a globe at the start
        Location.create(2927, 10351, 0), // 3: the north-east room: the imperfect globe at the start
        Location.create(2896, 10351, 0), // 4: the lower north-west room, below the trapdoor
        Location.create(2896, 10352, 1), // 5: the upper north-west room, by the trapdoor
        Location.create(2927, 10320, 1), // 6: the upper south-east room
        Location.create(2905, 10352, 1), // 7: the middle room, west of the stairs
        Location.create(2927, 10352, 1), // 8: the upper north-east room: a globe at the start
        Location.create(2913, 10352, 1), // 9: the middle room, east of the stairs
    )
    private val START = mapOf(2 to I.HEAT_GLOBE, 3 to I.IMPERFECT_GLOBE, 8 to I.HEAT_GLOBE)

    class Ice(val at: Location, val id: Int, val rotation: Int, val fiends: Int = 1)

    val ICE = listOf(
        Ice(Location.create(2901, 10352, 1), 61095, 2),    // 0: the middle room's west way
        Ice(Location.create(2908, 10351, 0), 61096, 1, 2), // 1: the lower floor's way east
        Ice(Location.create(2909, 10327, 0), 61096, 1),    // 2: the long corridor
        Ice(Location.create(2919, 10319, 0), 61096, 1),    // 3: the south rooms
        Ice(Location.create(2911, 10325, 1), 61096, 2),    // 4: the upper south room's way north
        Ice(Location.create(2895, 10335, 1), 61097, 2),    // 5: the upper west corridor
        Ice(Location.create(2926, 10335, 1), 61097, 2),    // 6: the upper east corridor
    )

    /** Pedestal to the ice blocks a heat globe on it holds melted (5 also thaws the trapdoor down). */
    private val LINKS = mapOf(7 to listOf(0), 5 to listOf(0), 4 to listOf(1), 0 to listOf(2), 1 to listOf(3), 6 to listOf(4),
        9 to listOf(5), 8 to listOf(6))

    /** What sits on each pedestal: 0, a heat globe or the imperfect one. */
    private val holding = IntArray(10) { START[it] ?: 0 }
    private val melted = BooleanArray(ICE.size) { shouldMelt(it) }
    private val fiends = arrayOfNulls<MutableList<NPC>>(ICE.size)
    private var pipeHolds = false
    private var changed = true
    private var empty = 0

    /** Counts the dungeon's resets: a loose floor globe taken before the last one is there again. */
    var epoch = 0
        private set
    const val FLOOR_TAKEN = "tas:floor-globe-epoch"

    fun holding(i: Int) = holding[i]

    /** A heat globe's warmth on pedestal [i] (the pit's globe, pushed down from the courtyard, is the imperfect one). */
    fun warm(i: Int) = holding[i] == I.HEAT_GLOBE || (i == 0 && holding[0] != 0)

    fun trapdoorThawed() = warm(5)

    fun isMelted(ice: Int) = melted[ice]

    /** Back to the start: the three globes on their pedestals, every block frozen but those a starting globe melts. */
    fun reset() {
        for (i in holding.indices) holding[i] = START[i] ?: 0
        pipeHolds = false
        for (i in PEDESTALS.indices) showPedestal(i)
        showPipe()
        for (i in ICE.indices) { melted[i] = !shouldMelt(i); fiends[i]?.forEach { if (it.isActive) it.clear() }; fiends[i] = null }
        refresh(spawn = false)
        changed = false
        epoch++
    }

    private fun shouldMelt(ice: Int) = LINKS.any { (p, list) -> ice in list && warm(p) }

    /** Melts or refreezes each block to match the pedestals. */
    private fun refresh(spawn: Boolean = true) {
        for (i in ICE.indices) {
            val want = shouldMelt(i)
            if (want == melted[i]) continue
            melted[i] = want
            val ice = ICE[i]
            val there = RegionManager.getObject(ice.at)
            if (want) {
                if (there != null && there.id == ice.id) removeScenery(there)
                if (spawn) release(i)
            } else {
                if (there == null || there.id != ice.id) addScenery(ice.id, ice.at, ice.rotation, 10)
                fiends[i]?.forEach { if (it.isActive && it.id == I.WATERFIEND) it.transform(I.ICEFIEND) }
            }
        }
    }

    /** A melted block's waterfiends, unless the last are still about. */
    private fun release(ice: Int) {
        if (fiends[ice]?.any { it.isActive && !DeathTask.isDead(it) } == true) return
        fiends[ice] = (0 until ICE[ice].fiends).map { n ->
            NPC.create(I.WATERFIEND, ICE[ice].at.transform(n, 0, 0)).also { it.isRespawn = false; it.isWalks = true; it.init() }
        }.toMutableList()
    }

    private fun showPedestal(i: Int) {
        val at = PEDESTALS[i]
        val there = RegionManager.getObject(at) ?: return
        val want = if (holding[i] != 0) I.RADIANT_MIN + i else I.PEDESTAL_MIN + i
        if (there.id != want) replaceScenery(there, want, -1)
    }

    private fun showPipe() {
        val there = RegionManager.getObject(I.PIPE_AT) ?: return
        val want = if (pipeHolds) I.PIPE_WITH_GLOBE else I.PIPE
        if (there.id != want) replaceScenery(there, want, -1)
    }

    fun pedestalIndex(id: Int) = when (id) {
        in I.PEDESTAL_MIN..I.PEDESTAL_MIN + 9 -> id - I.PEDESTAL_MIN
        in I.RADIANT_MIN..I.RADIANT_MIN + 9 -> id - I.RADIANT_MIN
        else -> -1
    }

    /** The globe the player would place: a heat globe first, the imperfect one otherwise. */
    private fun carried(p: Player) = when {
        inInventory(p, I.HEAT_GLOBE) -> I.HEAT_GLOBE
        inInventory(p, I.IMPERFECT_GLOBE) -> I.IMPERFECT_GLOBE
        else -> 0
    }

    fun place(p: Player, i: Int, globe: Int = carried(p)): Boolean {
        if (holding[i] != 0) return false
        if (globe == 0 || !removeItem(p, globe)) {
            sendMessage(p, "You need a heat globe to place on the pedestal.")
            return false
        }
        holding[i] = globe
        changed = true
        showPedestal(i)
        sendMessage(p, TempleTalk.boxes("Ghorrock/Placing the heat globe in the pedestal").firstOrNull() ?: "You place the globe and the area warms.")
        refresh()
        return true
    }

    fun take(p: Player, i: Int): Boolean {
        val globe = holding[i]
        if (globe == 0) return false
        if (freeSlots(p) < 1) { sendMessage(p, "You don't have enough inventory space."); return false }
        holding[i] = 0
        changed = true
        addItem(p, globe)
        if (globe == I.IMPERFECT_GLOBE) setVarbit(p, I.VB_HOLDER, 0, true)
        showPedestal(i)
        sendMessage(p, TempleTalk.boxes("Ghorrock/Taking the globe from the radiant pedestal").firstOrNull() ?: "You take the heat globe and the area cools.")
        refresh()
        return true
    }

    /** Telekinetic Grab's runes and level, for the pedestals' own Telegrab-globe option. */
    fun telegrabRunes(p: Player): Boolean {
        if (getStatLevel(p, core.game.node.entity.skill.Skills.MAGIC) < 33) {
            sendMessage(p, "You need a magic level of 33 to cast this spell.")
            return false
        }
        if (!inInventory(p, I.LAW) || !inInventory(p, I.AIR)) {
            sendMessage(p, "You do not have enough runes to cast this spell.")
            return false
        }
        removeItem(p, Item(I.LAW))
        removeItem(p, Item(I.AIR))
        return true
    }

    fun telegrabVisual(p: Player, at: Location) {
        p.faceLocation(at)
        visualize(p, 711, 142)
        rewardXP(p, core.game.node.entity.skill.Skills.MAGIC, 43.0)
    }

    /** The pit's globe, pushed down the snowdrift from the courtyard's globe-holder. */
    fun intoPit(globe: Int) {
        if (holding[0] != 0) return
        holding[0] = globe
        changed = true
        showPedestal(0)
        refresh()
    }

    fun placeInPipe(p: Player): Boolean {
        if (pipeHolds) return false
        val globe = carried(p)
        if (globe != I.HEAT_GLOBE || !removeItem(p, globe)) { sendMessage(p, "You need a heat globe to place in the pipe."); return false }
        pipeHolds = true
        changed = true
        showPipe()
        sendMessage(p, "The globe gets stuck in the mouth of the pipe.")
        return true
    }

    fun removeFromPipe(p: Player): Boolean {
        if (!pipeHolds) return false
        if (freeSlots(p) < 1) { sendMessage(p, "You don't have enough inventory space."); return false }
        pipeHolds = false
        addItem(p, I.HEAT_GLOBE)
        showPipe()
        return true
    }

    /** The hammer shoots the stuck globe out of the pipe's far end, onto the south-east room's pedestal. */
    fun whack(p: Player): Boolean {
        if (!pipeHolds) return false
        if (!inInventory(p, I.HAMMER)) { sendMessage(p, "You need a hammer to free the globe."); return false }
        animate(p, 3676)
        pipeHolds = false
        changed = true
        showPipe()
        if (holding[1] == 0) {
            holding[1] = I.HEAT_GLOBE
            showPedestal(1)
            sendMessage(p, "You whack the pipe and the globe shoots out of its far end.")
            refresh()
        } else {
            addItemOrDrop(p, I.HEAT_GLOBE)
            sendMessage(p, "You whack the pipe and the globe falls back out.")
        }
        return true
    }

    /**
     * Every 50 ticks: once nobody has been in the dungeon or the fortress above it for ten checks (five minutes), it goes
     * back to its start. The fortress counts: the walkthrough's player leaves the dungeon to push the imperfect globe.
     */
    fun watch() {
        GameWorld.Pulser.submit(object : Pulse(50) {
            override fun pulse(): Boolean {
                val anyone = listOf(I.DUNGEON_REGION, FORTRESS_REGION).any { r ->
                    val region = RegionManager.forId(r)
                    (0..1).any { region.assemblePlayerList(it).isNotEmpty() }
                }
                empty = if (anyone) 0 else empty + 1
                if (changed && empty >= 10) reset()
                return false
            }
        })
    }

    const val FORTRESS_REGION = 11581

    /**
     * The player's own Ghorrock varbits. 575's multilocs show their item at 0: the Frostenhorn on the courtyard's table
     * (5862) only for one whose demon dropped it and who has lost it; the dungeon's loose globe (5864) unless taken
     * since the dungeon's last reset.
     */
    fun refreshVarbits(p: Player) {
        setVarbit(p, I.VB_HORN, if (hornOnTable(p)) 0 else 1, true)
        setVarbit(p, I.VB_FLOOR_GLOBE, if (getAttribute(p, FLOOR_TAKEN, -1) == epoch) 1 else 0, true)
    }

    fun hornOnTable(p: Player) = TempleTalk.flag(p, TempleTalk.DEMON_KILLED) && !TempleTalk.flag(p, TempleTalk.HORN_GIVEN) &&
        hasAnItem(p, I.FROSTENHORN).container == null

    /** The ice demon guards the Frostenhorn for one who seeks it, on the upper floor's south room. */
    fun demonFor(p: Player) {
        if (Q.stage(p) != Q.MISSIONS || TempleTalk.flag(p, TempleTalk.DEMON_KILLED) || TempleTalk.flag(p, TempleTalk.HORN_GIVEN)) return
        if (getAttribute<NPC?>(p, DEMON, null)?.isActive == true) return
        val demon = IceDemonNPC(p, I.ICE_DEMON_AT)
        demon.init()
        setAttribute(p, DEMON, demon)
    }

    const val DEMON = "tas:ice-demon"
}

/** The ice demon: one player's, gone if that player leaves. */
class IceDemonNPC(val owner: Player, at: Location) : NPC(I.ICE_DEMON, at) {
    init {
        isRespawn = false
        isWalks = true
    }

    override fun isHidden(player: Player): Boolean = super.isHidden(player) || player !== owner
}

class IceDemonBehavior : NPCBehavior(I.ICE_DEMON) {
    private val attacks = MultiSwingHandler(
        true,
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(11590, Priority.HIGH), null, null,
            Projectile.create(null as Entity?, null, 500, 40, 30, 50, 50, 14, 255)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(11591, Priority.HIGH), null, null,
            Projectile.create(null as Entity?, null, 16, 40, 30, 50, 50, 14, 255)),
    )

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = attacks

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (self is IceDemonNPC && attacker is Player && attacker !== self.owner) {
            if (shouldSendMessage) sendMessage(attacker, "The demon is not interested in you.")
            return false
        }
        return true
    }

    override fun tick(self: NPC): Boolean {
        if (self !is IceDemonNPC) return true
        val owner = self.owner
        if (!owner.isActive || owner.location.getDistance(self.location) > 32) {
            removeAttribute(owner, Ghorrock.DEMON)
            if (self.isActive) self.clear()
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = (self as? IceDemonNPC)?.owner ?: return
        TempleTalk.set(owner, TempleTalk.DEMON_KILLED)
        removeAttribute(owner, Ghorrock.DEMON)
        GroundItemManager.create(Item(I.FROSTENHORN), self.location, owner)
        GroundItemManager.create(Item(I.ASHES), self.location, owner)
    }
}

/** The dungeon's waterfiends (115 from the melted blocks, 134 from the rune crate): magic and magical ranged. */
class GhorrockFiendBehavior : NPCBehavior(I.WATERFIEND, I.WATERFIEND_134) {
    private val attacks = MultiSwingHandler(
        true,
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(299, Priority.HIGH), null, null,
            Projectile.create(null as Entity?, null, 500, 15, 30, 50, 50, 14, 255)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(299, Priority.HIGH), null, null,
            Projectile.create(null as Entity?, null, 16, 15, 30, 50, 50, 14, 255)),
    )

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = attacks
}

/** Telekinetic Grab on a radiant pedestal: its globe, from across the ice. */
class GhorrockSpells : SpellListener("modern") {
    override fun defineListeners() {
        onCast(19, OBJECT, *(I.RADIANT_MIN + 1..I.RADIANT_MIN + 9).toList().toIntArray(), I.ENTRANCE_PEDESTAL) { player, node ->
            val obj = node as? Scenery ?: return@onCast
            requires(player, 33, arrayOf(Item(I.AIR), Item(I.LAW)))
            if (obj.id == I.ENTRANCE_PEDESTAL) {
                if (getVarbit(player, I.VB_ENTRANCE) != 2) return@onCast
                removeRunes(player)
                Ghorrock.telegrabVisual(player, obj.location)
                GhorrockListeners.takeEntranceGlobe(player)
                return@onCast
            }
            val i = Ghorrock.pedestalIndex(obj.id)
            if (i < 0 || Ghorrock.holding(i) == 0) return@onCast
            removeRunes(player)
            Ghorrock.telegrabVisual(player, obj.location)
            Ghorrock.take(player, i)
        }
    }
}

class GhorrockListeners : InteractionListener, core.api.StartupListener {

    override fun startup() {
        val at = I.FLOOR_GLOBE_AT
        if (getScenery(at)?.id != I.FLOOR_GLOBE) RegionManager.forId(at.regionId).addSceneries.add(addScenery(I.FLOOR_GLOBE, at, 0, 10))
        Ghorrock.reset()
        Ghorrock.watch()
    }

    companion object {
        fun takeEntranceGlobe(p: Player) {
            if (freeSlots(p) < 1) { sendMessage(p, "You don't have enough inventory space."); return }
            addItem(p, I.HEAT_GLOBE)
            setVarbit(p, I.VB_ENTRANCE, 1, true)
            sendMessage(p, TempleTalk.boxes("Ghorrock/Taking the globe from the radiant pedestal").firstOrNull() ?: "You take the heat globe and the area cools.")
        }

        val RUSTED = "Many centuries of rust have fused the hinges in place. There's no hope of opening it."
        const val RUNE_CRATE = "/save:tas:rune-crate"
    }

    override fun defineListeners() {
        // --- the fortress ---
        on(I.ENTRANCE_PEDESTAL, IntType.SCENERY, "place-globe", "take-globe", "telegrab-globe") { player, _ ->
            when (getVarbit(player, I.VB_ENTRANCE)) {
                1 -> if (inInventory(player, I.HEAT_GLOBE) && removeItem(player, I.HEAT_GLOBE)) {
                    setVarbit(player, I.VB_ENTRANCE, 2, true)
                    sendMessage(player, "You place the globe and the area warms.")
                } else sendMessage(player, "You need a heat globe to place on the pedestal.")
                2 -> if (getUsedOption(player) == "telegrab-globe") {
                    if (Ghorrock.telegrabRunes(player)) { Ghorrock.telegrabVisual(player, I.ENTRANCE_ICE_AT); takeEntranceGlobe(player) }
                } else takeEntranceGlobe(player)
                else -> sendMessage(player, "Nothing interesting happens.")
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, I.HEAT_GLOBE, I.ENTRANCE_PEDESTAL) { player, _, _ ->
            if (getVarbit(player, I.VB_ENTRANCE) == 1 && removeItem(player, I.HEAT_GLOBE)) {
                setVarbit(player, I.VB_ENTRANCE, 2, true)
                sendMessage(player, "You place the globe and the area warms.")
            } else sendMessage(player, "Nothing interesting happens.")
            return@onUseWith true
        }
        on(I.ENTRANCE_ICE, IntType.SCENERY, "squeeze-past") { player, node ->
            if (getVarbit(player, I.VB_ENTRANCE) != 2) {
                sendDialogue(player, TempleTalk.boxes("Ghorrock/Attempting to squeeze past the ice block").firstOrNull() ?: "That seems impassable at the moment.")
                return@on true
            }
            val ice = node.location
            val north = player.location.y <= ice.y - 1
            Ghorrock.refreshVarbits(player)
            teleport(player, ice.transform(0, if (north) 1 else -2, 0))
            return@on true
        }
        on(I.DOORS, IntType.SCENERY, "open") { player, _ ->
            sendDialogue(player, RUSTED)
            return@on true
        }
        on(I.STAIRS_WEST_UP, IntType.SCENERY, "climb") { player, _ -> climb(player, Location.create(2905, 3933, 1)); true }
        on(I.STAIRS_EAST_UP, IntType.SCENERY, "climb") { player, _ -> climb(player, Location.create(2923, 3933, 1)); true }
        on(I.STAIRS_DOWN, IntType.SCENERY, "climb-down") { player, node ->
            climb(player, if (node.location.x < 2915) Location.create(2909, 3932, 0) else Location.create(2922, 3932, 0))
            true
        }
        on(I.DAMAGED_WALL_EAST, IntType.SCENERY, "scale") { player, _ -> climb(player, Location.create(2922, 3937, 1)); true }
        on(I.DAMAGED_WALL_WEST, IntType.SCENERY, "scale") { player, _ -> climb(player, Location.create(2908, 3942, 1)); true }
        on(I.RAMPARTS, IntType.SCENERY, "climb") { player, node ->
            climb(player, if (node.location.x < 2915) Location.create(2910, 3942, 0) else Location.create(2920, 3937, 0))
            true
        }
        on(intArrayOf(I.GLOBE_HOLDER, I.SMASHED_PEDESTAL), IntType.SCENERY, "insert-globe", "push") { player, node ->
            if (getUsedOption(player) == "push") push(player) else insert(player, node.id)
            return@on true
        }
        onUseWith(IntType.SCENERY, I.IMPERFECT_GLOBE, I.GLOBE_HOLDER, I.SMASHED_PEDESTAL) { player, _, with ->
            insert(player, with.id)
            return@onUseWith true
        }
        on(I.HORN_TABLE, IntType.SCENERY, "take") { player, _ ->
            if (Ghorrock.hornOnTable(player) && freeSlots(player) > 0) {
                addItem(player, I.FROSTENHORN)
                setVarbit(player, I.VB_HORN, 1, true)
            }
            return@on true
        }
        on(I.FORT_TRAPDOOR, IntType.SCENERY, "enter") { player, _ ->
            Ghorrock.refreshVarbits(player)
            climb(player, I.DUNGEON_ARRIVAL)
            return@on true
        }

        // --- the dungeon ---
        on(I.DUNGEON_STAIRS, IntType.SCENERY, "ascend") { player, _ ->
            Ghorrock.refreshVarbits(player)
            climb(player, I.FORT_TRAPDOOR_OUT)
            return@on true
        }
        on(I.TRAPDOOR_NW, IntType.SCENERY, "enter") { player, _ ->
            if (Ghorrock.trapdoorThawed()) climb(player, I.NW_DOWN)
            else sendMessage(player, "The trapdoor is frozen shut.")
            return@on true
        }
        on(I.TRAPDOOR_SE, IntType.SCENERY, "enter") { player, _ -> climb(player, I.SE_DOWN); true }
        on(I.LADDER, IntType.SCENERY, "climb") { player, node ->
            if (node.location.x < 2910) climb(player, I.NW_UP)
            else { climb(player, I.SE_UP); Ghorrock.demonFor(player) }
            return@on true
        }
        val pedestals = (0..9).map { I.PEDESTAL_MIN + it }.toIntArray()
        val radiant = (1..9).map { I.RADIANT_MIN + it }.toIntArray()
        on(pedestals, IntType.SCENERY, "place-globe") { player, node ->
            Ghorrock.place(player, Ghorrock.pedestalIndex(node.id))
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(I.HEAT_GLOBE, I.IMPERFECT_GLOBE), *pedestals) { player, used, with ->
            Ghorrock.place(player, Ghorrock.pedestalIndex(with.id), used.id)
            return@onUseWith true
        }
        on(radiant, IntType.SCENERY, "take-globe") { player, node ->
            Ghorrock.take(player, Ghorrock.pedestalIndex(node.id))
            return@on true
        }
        defineInteraction(IntType.SCENERY, radiant, "telegrab-globe", allowedDistance = 10) { player, node, _ ->
            val i = Ghorrock.pedestalIndex(node.id)
            if (Ghorrock.holding(i) != 0 && Ghorrock.telegrabRunes(player)) {
                Ghorrock.telegrabVisual(player, node.location)
                Ghorrock.take(player, i)
            }
            return@defineInteraction true
        }
        on(I.PIPE, IntType.SCENERY, "place-globe") { player, _ -> Ghorrock.placeInPipe(player); true }
        onUseWith(IntType.SCENERY, I.HEAT_GLOBE, I.PIPE) { player, _, _ -> Ghorrock.placeInPipe(player); true }
        on(I.PIPE_WITH_GLOBE, IntType.SCENERY, "remove-globe") { player, _ -> Ghorrock.removeFromPipe(player); true }
        on(I.PIPE_WITH_GLOBE, IntType.SCENERY, "whack") { player, _ -> Ghorrock.whack(player); true }
        onUseWith(IntType.SCENERY, I.HAMMER, I.PIPE_WITH_GLOBE) { player, _, _ -> Ghorrock.whack(player); true }
        on(I.FLOOR_GLOBE, IntType.SCENERY, "take") { player, _ ->
            if (getAttribute(player, Ghorrock.FLOOR_TAKEN, -1) != Ghorrock.epoch && freeSlots(player) > 0) {
                addItem(player, I.HEAT_GLOBE)
                setAttribute(player, Ghorrock.FLOOR_TAKEN, Ghorrock.epoch)
                setVarbit(player, I.VB_FLOOR_GLOBE, 1, true)
            }
            return@on true
        }
        on(I.CRATE, IntType.SCENERY, "loot") { player, node ->
            loot(player, node.location)
            return@on true
        }
    }

    private fun climb(player: Player, to: Location) {
        animate(player, if (to.z > player.location.z) 828 else 827)
        lock(player, 2)
        runTask(player, 1) { teleport(player, to) }
    }

    private fun insert(player: Player, id: Int) {
        if (id == I.SMASHED_PEDESTAL) { sendMessage(player, "Nothing interesting happens."); return }
        if (getVarbit(player, I.VB_HOLDER) != 0) { sendMessage(player, "There is already a globe in the holder."); return }
        if (!removeItem(player, I.IMPERFECT_GLOBE)) { sendMessage(player, "Nothing interesting happens."); return }
        setVarbit(player, I.VB_HOLDER, 1, true)
        sendMessage(player, "You insert the globe into the holder.")
    }

    /** The globe rolls down the snowdrift, thawing it, and drops into the pit below the courtyard. */
    private fun push(player: Player) {
        if (getVarbit(player, I.VB_HOLDER) != 1) { sendMessage(player, "Nothing interesting happens."); return }
        animate(player, 3065)
        lock(player, 4)
        setVarbit(player, I.VB_HOLDER, 2, true)
        sendMessage(player, "You push the globe and it rolls down the snowdrift into the hole below.")
        runTask(player, 3) { Ghorrock.intoPit(I.IMPERFECT_GLOBE) }
    }

    private fun loot(player: Player, at: Location) {
        when (at) {
            I.RUNE_CRATE_AT -> if (!getAttribute(player, RUNE_CRATE, false) && freeSlots(player) >= 2) {
                setAttribute(player, RUNE_CRATE, true)
                addItem(player, I.LAW, 40)
                addItem(player, I.AIR, 300)
                sendMessage(player, "You find some runes in the crate, and something stirs in the ice behind it!")
                core.game.node.entity.npc.NPC.create(I.WATERFIEND_134, at.transform(1, 0, 0)) // qualified: a listener's own NPC is the interaction type.also { it.isRespawn = false; it.init(); it.attack(player) }
            } else sendMessage(player, "You find nothing of interest.")
            I.HAMMER_CRATE_AT -> if (!inInventory(player, I.HAMMER) && freeSlots(player) > 0) {
                addItem(player, I.HAMMER)
                sendMessage(player, "You find a hammer in the crate.")
            } else sendMessage(player, "The crate is empty.")
            else -> sendMessage(player, "You find nothing of interest.")
        }
    }
}
