package content.skill.thieving

import core.api.hasLineOfSight
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.rs09.consts.NPCs

/**
 * Who watches a market stall, and from where. A guard sees a thief within [RANGE] tiles in his line of sight, so a wall or
 * a stall between them hides the theft. Every guard minds every stall of his market; in Ardougne the knights mind silk and
 * dearer, the paladins silver and dearer, the heroes gems alone. The highest of them who sees it comes, the nearest of his
 * kind; one already fighting doesn't look.
 * Sources: the RuneScape wiki's pages on each Ardougne stall, the OSRS wiki's Thieving page, and LostCity's 2004 scripts,
 * whose distance this is (no wiki gives one). Called from StallThiefPulse and the silk merchant.
 */
object StallGuards {
    const val RANGE = 5
    private val GUARDS = intArrayOf(
        NPCs.GUARD_32, // Ardougne
        NPCs.MARKET_GUARD_2236, NPCs.MARKET_GUARD_2571, // Draynor
        NPCs.MARKET_GUARD_1317, // Rellekka
        NPCs.SKRAELING_1367, NPCs.SKRAELING_1368, NPCs.SKRAELING_1389, NPCs.SKRAELING_1391, // Miscellania and Etceteria
    ) + KeldagrimStalls.GUARDS
    private val KNIGHTS = intArrayOf(NPCs.KNIGHT_OF_ARDOUGNE_23, NPCs.KNIGHT_OF_ARDOUGNE_26)
    private val PALADINS = intArrayOf(NPCs.PALADIN_20, NPCs.PALADIN_365, NPCs.PALADIN_2256)
    private val HEROES = intArrayOf(NPCs.HERO_21)

    /** The kinds who mind [stall], the first to come first. */
    fun watchers(stall: Stall): List<IntArray> = when (stall) {
        Stall.CANDLES, Stall.CUSTOMS_EVIDENCE_FILES -> emptyList() // no market's
        Stall.GEM_STALL -> listOf(HEROES, PALADINS, KNIGHTS, GUARDS)
        Stall.SILVER_STALL, Stall.SPICE_STALL -> listOf(PALADINS, KNIGHTS, GUARDS)
        Stall.SILK_STALL, Stall.FUR_STALL -> listOf(KNIGHTS, GUARDS)
        else -> listOf(GUARDS)
    }

    private fun idle(near: Location) = RegionManager.getLocalNPCs(near, RANGE).filter { !it.properties.combatPulse.isAttacking && !DeathTask.isDead(it) }

    /** The guard who sees [player] at [stall], or null. */
    fun witness(player: Player, stall: Stall): NPC? {
        val kinds = watchers(stall)
        if (kinds.isEmpty()) return null
        val near = idle(player.location)
        for (kind in kinds)
            near.filter { it.id in kind }.sortedBy { it.location.getDistance(player.location) }
                .firstOrNull { hasLineOfSight(it, player) }?.let { return it }
        return null
    }

    /** Whether a guard sees [player] steal from [stall]; he shouts and goes for them. */
    @JvmStatic fun spot(player: Player, stall: Stall): Boolean {
        val guard = witness(player, stall) ?: return false
        guard.sendChat("Hey! Get your hands off there!")
        guard.properties.combatPulse.attack(player)
        return true
    }

    /** [owner] calls the guards on [player], who stole from them: the nearest to the player of any kind, within [RANGE] of the owner and with the player in sight, comes. */
    @JvmStatic fun called(owner: NPC, player: Player) {
        idle(owner.location).filter { n -> (GUARDS + KNIGHTS + PALADINS + HEROES).contains(n.id) && hasLineOfSight(n, player) }
            .minByOrNull { it.location.getDistance(player.location) }?.properties?.combatPulse?.attack(player)
    }
}
