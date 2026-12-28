package content.boss.nex

import content.data.Quests
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.map.Direction
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction

/**
 * The Frozen Door (OSRS's miniquest, its transcript word for word): after Desert Treasure a messenger brings an
 * important letter; reading it, the four generals of the God Wars Dungeon each drop their piece of the frozen key;
 * Assemble makes the key (NexItems); the key opens the frozen door for good, and Ashuelot Reis waits behind it (Prison).
 */
object FrozenDoor {
    /** The door's moans when it won't open (OSRS's six, one at random). */
    private val MOANS = listOf(
        "All those who oppose us will perish...", "Face me and know despair...", "Give me the power of shadow...",
        "Mortals, only death awaits you here...", "My revenge will be great...", "You cannot imprison me forever...",
    )

    /** The messenger's line for a player who has destroyed [destroyed] letters unread. */
    private fun messengerLine(destroyed: Int): String? = when (destroyed) {
        0 -> "I have a letter for you. I'm told it's quite important. Please read it when you get a chance."
        1 -> "Apparently you destroyed that last letter I gave you without reading it, or something like that. The sender doesn't appreciate that sort of thing, so I've got another one for you."
        2 -> "Look, you can destroy that letter as many times as you want, but it won't change anything. The sender isn't the kind of individual who takes no for an answer, so for both of our sakes, please just read it."
        3 -> "Please... don't keep doing this. You don't know who you're dealing with..."
        else -> null
    }

    /** Whether the messenger has a letter for [player]: Desert Treasure done, no letter held or read, the door shut. */
    @JvmStatic fun owesLetter(player: Player): Boolean = !player.isArtificial && isQuestComplete(player, Quests.DESERT_TREASURE) &&
        getAttribute(player, NexIds.ATTR_LETTER, 0) == 0 && !NexIds.doorOpen(player) && !inInventory(player, NexIds.LETTER) && !inBank(player, NexIds.LETTER)

    /** A while after [player] logs in or comes into the God Wars Dungeon, the messenger appears beside them. */
    @JvmStatic fun scheduleMessenger(player: Player) {
        if (!owesLetter(player) || getAttribute(player, "nex:messenger-coming", false)) return
        setAttribute(player, "nex:messenger-coming", true)
        submitWorldPulse(object : Pulse(RandomFunction.random(10, 40)) {
            override fun pulse(): Boolean {
                delay = 1
                if (player.isActive && busy(player)) return false // he waits till it is over
                removeAttribute(player, "nex:messenger-coming")
                if (player.isActive && owesLetter(player)) messenger(player)
                return true
            }
        })
    }

    /** A talk, a window, a fight or a place of their own (an instance): no time for a letter. */
    internal fun busy(player: Player): Boolean = player.interfaceManager.isOpened || player.interfaceManager.hasChatbox() || player.inCombat() ||
        player.location.region is core.game.world.map.build.DynamicRegion

    fun messenger(player: Player) {
        val spot = Direction.values().map { player.location.transform(it, 1) }.firstOrNull { core.game.world.map.RegionManager.isTeleportPermitted(it) } ?: player.location
        val npc = NPC(NexIds.MESSENGER, spot)
        npc.isRespawn = false
        npc.isWalks = false
        npc.init()
        face(npc, player)
        face(player, npc)
        val destroyed = getAttribute(player, NexIds.ATTR_DESTROYED, 0)
        val line = messengerLine(destroyed)
        if (line != null) sendNPCDialogue(player, NexIds.MESSENGER, line)
        else sendDialogue(player, "The messenger says nothing as he hands you another letter. However, the fear in his eyes is clear to see.")
        addItemOrDrop(player, NexIds.LETTER)
        setAttribute(player, NexIds.ATTR_LETTER, 1)
        runTask(npc, 8) { npc.clear() }
    }

    /**
     * A general's death (GodwarsBossNPC.finalizeDeath): its piece of the key for a killer who has read the letter, hasn't
     * opened the door and doesn't already hold that piece or the key (carried or banked).
     */
    @JvmStatic fun generalKilled(killer: Entity?, general: NPC) {
        val player = killer as? Player ?: return
        val piece = NexIds.GENERAL_PIECES[general.id] ?: return
        if (getAttribute(player, NexIds.ATTR_LETTER, 0) < 2 || NexIds.doorOpen(player)) return
        if (listOf(piece, NexIds.FROZEN_KEY).any { inInventory(player, it) || inBank(player, it) }) return
        produceGroundItem(player, piece, 1, general.location)
        sendMessage(player, "<col=ef1020>A piece of a frozen key falls from ${general.name}.</col>")
    }

    /** The door from the God Wars Dungeon: through for a player who opened it before; the key opens it for good. */
    fun openFromDungeon(player: Player) {
        if (player.isArtificial) return sendMessage(player, "The door is frozen solid.")
        when {
            NexIds.doorOpen(player) -> teleport(player, NexIds.ARRIVAL)
            inInventory(player, NexIds.FROZEN_KEY) -> {
                val at = player.location
                removeItem(player, NexIds.FROZEN_KEY)
                setAttribute(player, NexIds.ATTR_DOOR, true)
                sendDialogue(player, "You use the frozen key to unlock the door. It disintegrates as you do.")
                // the world's own pulse, not the player's: a monster's hit as the key turns would end that, and the trip with it
                submitWorldPulse(object : Pulse(2) {
                    override fun pulse(): Boolean {
                        if (player.isActive && player.location.withinDistance(at, 1)) teleport(player, NexIds.ARRIVAL)
                        return true
                    }
                })
            }
            else -> {
                sendDialogue(player, "You try to open the door, but it doesn't seem to budge.")
                sendMessage(player, "<col=7f00ff><i>${MOANS.random()}</i></col>")
            }
        }
    }

    /** The God Wars Dungeon, for the messenger's timing. */
    object Dungeon : MapZone("nex frozen door messenger", true) {
        override fun configure() {}
        override fun enter(e: Entity): Boolean {
            if (e is Player) scheduleMessenger(e)
            return true
        }
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            // the dungeon side (plane 2) and the copy on the prison side (plane 0, Prison.spawnScenery)
            on(NexIds.FROZEN_DOORS, IntType.SCENERY, "open") { player, node ->
                if (node.location.z == 0) teleport(player, NexIds.GWD_SIDE) else openFromDungeon(player)
                return@on true
            }
            registerMapZone(Dungeon, ZoneBorders(2816, 5248, 2943, 5375))
        }
    }

    class Login : LoginListener {
        override fun login(player: Player) = scheduleMessenger(player)
    }
}
