package content.skill.construction

import content.skill.construction.HouseManager
import core.api.sendMessage
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player

/** HouseZone's academy hooks: each one-line call there lands here. */
object PohZone {
    private const val DUNGEON_PVP = "poh:dungeon-pvp"

    /** [player] moved inside [house]. */
    @JvmStatic fun step(player: Player, house: HouseManager) {
        DungeonTraps.step(player, house)
        if (Oubliette.inPit(house, player) && !Poh.isOwner(player, house)) Oubliette.watch(house)
        // PvP challenge mode: everyone in the dungeon may fight
        val pvp = Poh.state(house).challenge == PohState.PVP && Poh.inDungeon(player.location, house)
        if (pvp != player.getAttribute(DUNGEON_PVP, false) && CombatRoom.ringOf(player) == null) {
            if (pvp) player.setAttribute(DUNGEON_PVP, true) else player.removeAttribute(DUNGEON_PVP)
            player.skullManager.isSkullCheckDisabled = pvp
            player.skullManager.isWilderness = pvp
            if (pvp) player.interaction.set(Option._P_ATTACK) else player.interaction.remove(Option._P_ATTACK)
        }
    }

    /** [player] died in the house: true if the ring took it (he stays in the house). */
    @JvmStatic fun death(player: Player): Boolean = CombatRoom.beaten(player)

    /** [player] left the house: undo the ring, the dungeon's PvP and any cage, and building mode's varp; the house's own items stay behind. */
    @JvmStatic fun leave(player: Player, house: HouseManager) {
        if (CombatRoom.ringOf(player) != null) CombatRoom.leave(player, player.location)
        CombatRoom.stripHouseItems(player)
        GamesRoom.left(player, house)
        if (player.getAttribute(DUNGEON_PVP, false)) {
            player.removeAttribute(DUNGEON_PVP)
            player.skullManager.isWilderness = false
            player.skullManager.isSkullCheckDisabled = false
            player.interaction.remove(Option._P_ATTACK)
        }
        if (Poh.state(house).caged.remove(player)) player.locks.unlockMovement()
        if (Poh.isOwner(player, house)) HouseOptions.left(player, house)
    }

    /** May [e] attack [target] here? The rings' rules between players; everything else as before. */
    @JvmStatic fun continueAttack(e: Entity, target: Node, style: CombatStyle?, message: Boolean): Boolean {
        if (e !is Player || target !is Player) return true
        return CombatRoom.allows(e, target, style, message) ?: true
    }

    /** An interaction in the house: true if it is stopped here. */
    @JvmStatic fun interact(e: Entity, target: Node, option: Option, house: HouseManager): Boolean {
        if (e !is Player) return false
        if (target.id in ThroneRoom.OUBLIETTE_LADDERS && option.name.equals("climb", true) &&
            Poh.state(house).challenge != PohState.OFF && !Poh.isOwner(e, house)) {
            sendMessage(e, "The ladder is locked in challenge mode.")
            return true
        }
        return false
    }
}
