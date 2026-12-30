package content.event.random

import content.event.random.MysteriousOldManNPC
import core.api.getAttribute
import core.api.playGlobalAudio
import core.api.poofClear
import core.api.removeAttribute
import core.api.sendMessage
import core.api.setAttribute
import core.ServerConstants
import core.api.utils.WeightBasedTable
import core.game.interaction.MovementPulse
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.agg.AggressiveBehavior
import core.game.node.entity.npc.agg.AggressiveHandler
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Graphics
import platform.integrations.discord.Discord
import core.tools.RandomFunction
import core.tools.secondsToTicks
import core.tools.ticksToCycles
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds
import kotlin.random.Random
import kotlin.reflect.full.createInstance

abstract class RandomEventNPC(id: Int) : NPC(id) {
    lateinit var player: Player
    abstract var loot: WeightBasedTable?
    var spawnLocation: Location? = null
    val SMOKE_GRAPHICS = Graphics(86)
    var initialized = false
    var finalized = false
    var ticksLeft = secondsToTicks(180)
    /** academy: it comes to a player it can't walk to ([EventFollow]). The ones that only fight, and those rooted to their spot, don't. */
    open val comes: Boolean get() = true
    private val following = EventFollow(this)
    /** academy: it stands by its player until spoken to; the others fight, or carry the player off at once. */
    open val waits: Boolean get() = ask != null
    /** academy: for one that carries its player off: what it asks first where events can be refused, else it doesn't ask. */
    open val ask: EventAsk? get() = null
    /** academy: ignored, it leaves after a minute with no harm done, and can be dismissed ([OptionalEvents]). */
    val quiet: Boolean get() = waits && ServerConstants.OPTIONAL_RANDOM_EVENTS
    /** academy: the ticks it stays unless it is answered. */
    val stay: Int get() = secondsToTicks(if (quiet) 60 else 180)
    private val combatBracket = intArrayOf(10, 20, 40, 60, 90)

    open fun create(player: Player, loot: WeightBasedTable? = null, type: String = ""): RandomEventNPC {
        val event = this::class.createInstance()
        if (event is MysteriousOldManNPC) event.type = type
        event.loot = loot
        event.player = player
        event.spawnLocation = EventFollow.beside(player, this) // academy: on the player's side of a fence
        setAttribute(event, "spawned-by-ame", true)
        return event
    }

    open fun terminate() {
        pulseManager.clear(PulseType.STANDARD)
        if (initialized && !finalized) {
            poofClear(this)
            playGlobalAudio(this.location, Sounds.SMOKEPUFF_1930, ticksToCycles(1))
        }
        removeAttribute(player, "random:pause")
        OptionalEvents.withdraw(this)
        finalized = true
    }

    open fun follow() {
        pulseManager.run((object : MovementPulse(this, player, Pathfinder.DUMB) {
            override fun pulse(): Boolean {
                face(player)
                return false
            }
        }), PulseType.STANDARD)
    }

    /** academy: takes the player to its place, at once or once they have agreed. */
    open fun carryOff() {}

    override fun tick() {
        if (quiet && !finalized) ask?.let { a -> sayLine(this, a.calls.map { it.replace("@name", player.username) }.toTypedArray(), true, false) }
        super.tick()
        if(player.getAttribute<RandomEventNPC?>("re-npc", null) != this){
            terminate()
            return
        }
        if (!busy()) {
            ticksLeft--
        }
        if (!pulseManager.hasPulseRunning() && !finalized) {
            follow()
        }
        if (!player.isActive || outrun()) {
            terminate()
        }
        if (!finalized && RandomEventPlaces.walkedInto(player)) { terminate(); return } // into a quest place or up to a bank, the event leaves
        if (!finalized && initialized && comes) following.tick(player)
        if (ticksLeft <= 0 && initialized) {
            if (quiet) terminate() else onTimeUp()
            initialized = false
        }
    }

    /** academy: the player has left it behind for good. */
    protected fun outrun(): Boolean = if (comes) following.outrun(player) else !player.location.withinDistance(location, EventFollow.RANGE)

    /** academy: its minute stands still while the player is answering it, or fighting it. */
    private fun busy(): Boolean = if (quiet) OptionalEvents.answering(player) || inCombat() else player.getAttribute("random:pause", false)

    override fun init() {
        initialized = true
        if (quiet) ticksLeft = stay
        finalized = false
        spawnLocation ?: terminate()
        location = spawnLocation
        player.setAttribute("re-npc", this)
        super.init()
        if (quiet) OptionalEvents.offer(this)
        super.aggressiveHandler = AggressiveHandler(this, object : AggressiveBehavior() {
            override fun canSelectTarget(entity: Entity, target: Entity): Boolean {
                return target == player
            }
        })
    }

    open fun onTimeUp() {
        terminate()
    }

    fun noteAndTeleport() {
        player.pulseManager.clear()
        for (item in player.inventory.toArray()) {
            if (item == null) continue
            if (item.definition.isUnnoted) {
                player.inventory.remove(item)
                player.inventory.add(Item(item.noteChange, item.amount))
            }
        }
        if (Random.nextBoolean()) {
            player.properties.teleportLocation = Location.create(3197, 3223, 0)
        } else {
            player.properties.teleportLocation = Location.create(3212, 9620, 0)
        }
        player.graphics(SMOKE_GRAPHICS)
        Discord.postPlayerAlert(player.username, "Ignored Random")
    }

    override fun clear() {
        super.clear()
        if(player.getAttribute<RandomEventNPC?>("re-npc", null) == this) player.removeAttribute("re-npc")
    }

    abstract fun talkTo(npc: NPC)

    open fun mandatoryInstanceRecapture(player: Player) {} // academy: instanced randoms take a player back in at login (RandomEventInstance)

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        if (entity != player) {
            if (entity is Player) {
                sendMessage(entity, "It isn't interested in fighting you.") //TODO authentic message
            }
            return false
        }
        return super.isAttackable(entity, style, message)
    }

    fun idForCombatLevel(ids: List<Int>, player: Player): Int {
        val index = combatBracket.indexOfFirst { player.properties.currentCombatLevel <= it }.takeIf { it != -1 }?: ids.lastIndex
        return ids[index]
    }

    fun sayLine(npc: NPC, phrases: Array<String>, hasOpeningPhrase: Boolean, hasOverTimePhrase: Boolean) {
        val inInteraction = busy() // used by Certer
        if ((ticksLeft % 20 == 0 || ticksLeft <= 2) && !inInteraction) { //speak every 20 ticks, or in the 2nd-to-last tick before attack/note-&-teleport
            var playDwarfWhistle = true
            if (ticksLeft == stay && hasOpeningPhrase) {
                sendChat(phrases[0])
            } else if (ticksLeft <= 2 && quiet) {
                if (ticksLeft == 2) sendChat(ask?.later ?: "Maybe later.") // academy: nobody is angry
                return
            } else if (ticksLeft <= 2 && hasOverTimePhrase) {
                sendChat(phrases[phrases.size - 1])
                playDwarfWhistle = false
            } else {
                val start = if (hasOpeningPhrase) 0 else 1
                val end = if (hasOverTimePhrase) phrases.size - 2 else phrases.size - 1
                sendChat(phrases[RandomFunction.random(start, end + 1)])
            }
            if (npc.id == NPCs.DRUNKEN_DWARF_956 && playDwarfWhistle) {
                playGlobalAudio(this.location, Sounds.DWARF_WHISTLE_2297)
            }
        }
    }
}
