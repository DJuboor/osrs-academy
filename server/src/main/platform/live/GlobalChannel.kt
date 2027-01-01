package platform.live

import core.ServerConstants
import core.game.node.entity.player.Player
import core.game.system.communication.ClanEntry
import core.game.system.communication.ClanRepository
import core.game.world.GameWorld
import core.worker.ManagementEvents
import proto.management.ClanJoinNotification
import proto.management.ClanMessage
import proto.management.ClanLeaveNotification
import proto.management.RequestClanInfo

/**
 * The Global clan channel, 2009scape's default clan: everyone online is put in it at login, on every world of the account
 * group at once (platform.accounts.GroupEvents carries its lines and its members), unless they are in a channel of their
 * own or left it and joined no other ([LEFT]). A character its player's own AI logged in is put in too, with the AI's icon
 * beside its name; the world's own (the Ladder's bots, the Discord player) are not: it is for people. It is a room of
 * strangers: no team, no war and no shared loot comes of it.
 */
object GlobalChannel {
    /** Set by leaving Global with the clan tab's button, cleared by joining any channel. */
    const val LEFT = "/save:academy:global-left"

    /** Set as a login asks for the player's channel, gone once they are in one: Global then says nothing, the welcome did. */
    const val JOINING = "academy:login-join"

    /** The channel's owner, one name for the whole group (world.default_clan, else the world's own), as names are keyed. */
    val owner: String get() = key(ServerConstants.DEFAULT_CLAN.ifBlank { ServerConstants.SERVER_NAME })

    private fun key(name: String) = name.trim().lowercase().replace(' ', '_')

    fun on(): Boolean = GameWorld.settings?.enable_default_clan == true

    @JvmStatic fun isIt(clan: String?): Boolean = clan != null && key(clan) == owner

    /** The channel [p] joins at login: the one they were last in, else Global; null for none. A world's own channel from
     *  before the worlds shared one is Global. */
    fun atLogin(p: Player): String? {
        val last = p.communication.currentClan.orEmpty()
        if (!on()) return last.ifEmpty { null }
        val global = last.isEmpty() || isIt(last) || key(last) == key(ServerConstants.SERVER_NAME)
        if (!global) return last
        if (p.session is platform.agent.AgentSession && platform.agent.Agents.get(p.username)?.playersOwn != true) return null
        if (last.isNotEmpty()) return owner
        return owner.takeIf { !p.isArtificial && p.getAttribute("tutorial:complete", false) && !p.getAttribute(LEFT, false) }
    }

    /** At world start: the channel is made before anyone asks for it, and the group's other worlds say who of theirs is in it. */
    fun start() {
        if (on()) ManagementEvents.publish(RequestClanInfo.newBuilder().setClanOwner(owner).setWorld(GameWorld.settings!!.worldId).build())
    }

    /** Another world of the group started: nobody is in it yet, and it is told who is in the channel here. */
    fun tell(world: Int) {
        val clan = ClanRepository.getClans()[owner] ?: return
        clan.players.removeIf { it.worldId == world }
        val me = GameWorld.settings!!.worldId
        for (e in clan.players.filter { it.worldId == me }) say(e)
        clan.update()
    }

    /** [p] came from the server before this one: the other worlds took this world's members off as it started ([tell]). */
    fun here(p: Player) {
        if (isIt(p.communication.clan?.owner)) say(ClanEntry(p))
    }

    /** Tells the group's other worlds that [e], of this one, is in the channel, and who plays them. */
    private fun say(e: ClanEntry) =
        ManagementEvents.publish(ClanJoinNotification.newBuilder().setUsername(e.name).setWorld(GameWorld.settings!!.worldId).setClanName(owner).setKind(e.kind).build())

    /** An AI took the controls of [p] or gave them back: their channel's lists show it. */
    fun changed(p: Player) {
        val clan = p.communication.clan ?: return
        clan.update()
        if (isIt(clan.owner)) say(ClanEntry(p))
    }

    /** Whether the group's other worlds are told of [event]: Global's lines and members, no other channel's. */
    fun shared(event: com.google.protobuf.Message): Boolean = when (event) {
        is ClanMessage -> isIt(event.clanName)
        is ClanJoinNotification -> isIt(event.clanName)
        is ClanLeaveNotification -> isIt(event.clanName)
        is RequestClanInfo -> isIt(event.clanOwner)
        else -> true
    }
}
