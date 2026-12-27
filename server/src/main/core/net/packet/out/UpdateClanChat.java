package core.net.packet.out;

import core.game.system.communication.ClanEntry;
import core.game.system.communication.ClanRepository;
import core.net.packet.IoBuffer;
import core.net.packet.OutgoingPacket;
import core.net.packet.PacketHeader;
import core.net.packet.context.ClanContext;
import core.tools.StringUtils;

/**
 * Handles the update clan chat outgoing packet.
 * @author Emperor
 */
public final class UpdateClanChat implements OutgoingPacket<ClanContext> {

	@Override
	public void send(ClanContext context) {
		IoBuffer buffer = new IoBuffer(55, PacketHeader.SHORT);
		ClanRepository clan = context.getClan();
		if (!context.isLeave()) {
			String leader = content.system.groupfinder.GroupFinder.owner(clan); // academy: a Group Finder group's channel names its leader
			buffer.putLong(StringUtils.stringToLong(leader != null ? leader : clan.getOwner()));
			buffer.putLong(StringUtils.stringToLong(clan.getName()));
			buffer.put(clan.getKickRequirement().getValue());
			java.util.List<ClanEntry> players = new java.util.ArrayList<>(clan.getPlayers()); // academy: a logout takes its player off the list on a thread of its own
			players.removeIf(java.util.Objects::isNull);
			int size = players.size();
			if (size > 100) {
				size = 100;
			}
			buffer.put(size);
			for (int i = 0; i < size; i++) {
				ClanEntry entry = players.get(i);
				String name = entry.getName();
				buffer.putLong(StringUtils.stringToLong(name)).putShort(entry.getWorldId());
				buffer.put(clan.getRank(entry).getValue());
				String column = content.system.groupfinder.GroupFinder.column(clan, name); // academy: a group's members: kind icon and share of the fight
				String icon = entry.getKind() == 0 ? "" : "@k" + entry.getKind() + "@ "; // academy: a person, a bot or an AI (the client's AcademyGroupFinder.column)
				buffer.putString(column != null ? column : icon + "World " + platform.accounts.WorldGroups.numberOf(entry.getWorldId())); // academy: the number players see
			}
		} else {
			buffer.putLong(0);
		}
		buffer.cypherOpcode(context.getPlayer().getSession().getIsaacPair().getOutput());context.getPlayer().getSession().write(buffer);
	}

}