package content.minigame.questing

import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.system.config.GroundSpawnLoader
import core.game.world.GameWorld
import java.util.concurrent.ConcurrentHashMap

/**
 * OSRS's speedrunning worlds' rules on the Questing world (its wiki's Speedrunning worlds page; notes.md, the world
 * rules), each a hook where the engine decides:
 *  - every account is treated as an ironman, so no trade and no Grand Exchange (IronmanManager);
 *  - no PvP (Player.isAttackable), and no Castle Wars (its world flag, off here), Duel Arena (ChallengeOptionPlugin),
 *    Falador Party Room (PartyRoomPlugin), Fight Pits, Trouble Brewing, nor the PvP minigames Clan Wars and Bounty
 *    Hunter ([closed]); the Rat Pits stay open, as Ratcatchers' own steps need them;
 *  - shops keep a static stock that never sells out, and what is sold to them is deleted (Shop);
 *  - floor spawns are each player's own ([takeSpawn]); dropped items are deleted when the run ends ([endRun]);
 *  - fires burn out after a minute and their ashes are the lighter's alone ([fireTicks], FireMakingPulse); fired ammo
 *    is the shooter's alone (RangeSwingHandler);
 *  - off a run, no experience and safe deaths (Skills, Player.finalizeDeath).
 * OSRS also pauses teleport cooldowns on logout; this world's home teleport has no cooldown.
 */
object QuestingRules {
    val on: Boolean get() = Questing.on

    /** On Questing with no run going. */
    fun offRun(p: Player): Boolean = on && Questing.runs[Questing.key(p)] == null

    @JvmStatic fun ironman(): Boolean = on
    @JvmStatic fun noPvp(): Boolean = on
    @JvmStatic fun noXp(p: Player): Boolean = offRun(p)
    @JvmStatic fun safeDeath(p: Player): Boolean = offRun(p)
    @JvmStatic fun staticShops(): Boolean = on

    /** The activities (ActivityManager's names) closed here. */
    val CLOSED_ACTIVITIES = setOf("fight pits", "Clan wars", "BH low_level", "BH mid_level", "BH high_level")

    /** True, with a line to [p], when [what] is closed on Questing. */
    @JvmStatic fun closed(p: Player, what: String): Boolean {
        if (!on) return false
        sendMessage(p, "$what is closed on the Questing world.")
        return true
    }

    @JvmStatic fun closedActivity(p: Player, name: String): Boolean = name in CLOSED_ACTIVITIES && closed(p, "That activity")

    /** A minute of ticks: how long a fire lit here burns ([life] elsewhere). */
    @JvmStatic fun fireTicks(life: Int): Int = if (on) (60_000 / core.ServerConstants.TICK_MS).toInt().coerceAtLeast(1) else life

    /** When each player last took each floor spawn ([GroundSpawnLoader.GroundSpawn] by identity): theirs again after its respawn time. */
    private val taken = ConcurrentHashMap<String, ConcurrentHashMap<GroundItem, Int>>()

    /**
     * A floor spawn taken on Questing: the item is [p]'s and the spawn stays for everyone else; [p] can take it again
     * once its respawn time has passed. False when [p] took it too recently (a line says so).
     */
    @JvmStatic fun takeSpawn(p: Player, spawn: GroundSpawnLoader.GroundSpawn): Boolean {
        val mine = taken.getOrPut(Questing.key(p)) { ConcurrentHashMap() }
        val at = mine[spawn]
        if (at != null && GameWorld.ticks < at + spawn.respawnDuration) {
            sendMessage(p, "You have taken that already; another will appear for you shortly.")
            return false
        }
        mine[spawn] = GameWorld.ticks
        return true
    }

    /** A run's end: the items [p] dropped are deleted, and [p]'s spawns are fresh for the next run. */
    fun endRun(p: Player) {
        taken.remove(Questing.key(p))
        for (item in ArrayList(GroundItemManager.getItems())) if (item !is GroundSpawnLoader.GroundSpawn && item.droppedBy(p)) GroundItemManager.destroy(item)
    }
}
