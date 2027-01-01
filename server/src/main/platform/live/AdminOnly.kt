package platform.live

import core.ServerConstants
import core.api.LoginListener
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights

/**
 * A world whose staff powers are its administrators' alone (world.admin_only_powers, [ServerConstants.ADMIN_ONLY_POWERS]).
 * On such a world:
 * - a player moderator keeps the crown and has a player's rights in force (PlayerDetails.getRights), so every check of a
 *   moderator's rank, one written later too, answers as for a player; the staff portal's actions need an administrator
 *   ([Staff.MAY]);
 * - "::" commands are an administrator's ([mayRun]), whatever dev, i_want_to_cheat or a command's own rank says, but for
 *   the few of a player's own in [PLAYERS], which stay as player_commands has them; the rest answer nothing, so nobody
 *   learns which exist;
 * - ::teleto and the names' "Teleport to" are an administrator's own character's, not every one of a staff login
 *   ([Staff.mayTeleport]);
 * - /help and the client's "/" list are an administrator's to see; a player's / lines still run ([VARP] tells the client).
 */
object AdminOnly {
    /** 1 on such a world: the client's AcademyStaff.LOCK_VARP. */
    const val VARP = 3594

    /** The "::" commands of a player's own: the rules' screen, closing a window, a reply, prayers, chat and the quest list. */
    val PLAYERS = setOf("rules", "confirmrules", "xface", "reply", "rigor", "augury", "muteglobal", "quests", "wheel")

    @JvmStatic val on: Boolean get() = ServerConstants.ADMIN_ONLY_POWERS

    /** The rights in force of an account whose own are [rights] (members.rights). */
    @JvmStatic fun inForce(rights: Int): Int = if (on && rights < Rights.ADMINISTRATOR.ordinal) 0 else rights

    /** Whether the staff's side of the game is kept from [p]: they are no administrator, on such a world. */
    @JvmStatic fun hidden(p: Player): Boolean = on && p.rights != Rights.ADMINISTRATOR

    /** Whether [p] may try "::[command]" at all; the command's own rank is asked after this. */
    fun mayRun(p: Player, command: String): Boolean = !hidden(p) || command in PLAYERS
}

/** Tells each client at login whether the world's staff powers are its administrators' alone. */
class AdminOnlyLogin : LoginListener {
    override fun login(player: Player) = setVarp(player, AdminOnly.VARP, if (AdminOnly.on) 1 else 0)
}
