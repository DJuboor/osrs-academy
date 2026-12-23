package rt4;

import java.awt.Shape;
import net.runelite.api.Actor;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: a client player as RuneLite's Player: one per player for as long as it is the same one at its index (plugins
 * compare them by ==), reading the player as it is now. The local player is index PlayerList.SELF, as the client keeps it.
 */
final class AcademyPlayer implements net.runelite.api.Player {
	final Player player;
	private final int index;

	AcademyPlayer(Player player, int index) {
		this.player = player;
		this.index = index;
	}

	@Override
	public int getAnimation() {
		return player.seqId;
	}

	@Override
	public int getId() {
		return index == PlayerList.SELF ? PlayerList.selfId : index;
	}

	@Override
	public int getGraphic() {
		return player.spotAnimId;
	}

	@Override
	public String getName() {
		return player.username == null ? null : player.username.toString();
	}

	@Override
	public WorldPoint getWorldLocation() {
		return WorldPoint.fromLocal(AcademyRuneLite.rl, player.xFine, player.yFine, Player.plane);
	}

	@Override
	public LocalPoint getLocalLocation() {
		return new LocalPoint(player.xFine, player.yFine);
	}

	@Override
	public int getCombatLevel() {
		return player.combatLevel;
	}

	@Override
	public Actor getInteracting() {
		return AcademyRuneLite.rl.actor(player.faceEntity);
	}

	@Override
	public int getHealthRatio() {
		return player.hitpointsBarVisibleUntil > client.loop ? player.hitpointsBar : -1;
	}

	@Override
	public int getHealthScale() {
		return player.hitpointsBarVisibleUntil > client.loop ? 255 : -1;
	}

	/** Its render key (ScriptRunner's player sceneKey), for its hull. */
	@Override
	public Shape getConvexHull() {
		return AcademyRuneLite.hull((long) index << 32);
	}

	@Override
	public int getSkullIcon() {
		return player.skullHeadIcon;
	}

	@Override
	public int getOverheadIcon() {
		return player.prayerHeadIcon;
	}

	@Override
	public int getLogicalHeight() {
		return player.getModelHeight();
	}

	@Override
	public java.awt.Polygon getCanvasTilePoly() {
		return net.runelite.api.Perspective.getCanvasTileAreaPoly(AcademyRuneLite.rl, getLocalLocation(), player.getSize());
	}

	@Override
	public net.runelite.api.Point getCanvasTextLocation(java.awt.Graphics2D graphics, String text, int zOffset) {
		return net.runelite.api.Perspective.getCanvasTextLocation(AcademyRuneLite.rl, graphics, getLocalLocation(), text, zOffset);
	}

	@Override
	public net.runelite.api.Point getMinimapLocation() {
		return net.runelite.api.Perspective.localToMinimap(AcademyRuneLite.rl, getLocalLocation());
	}

	/** FriendsList.contains also answers for the local player's own name; RuneLite's isFriend doesn't. */
	@Override
	public boolean isFriend() {
		return player != PlayerList.self && FriendsList.contains(player.username);
	}

	@Override
	public boolean isIgnored() {
		return IgnoreList.contains(player.username);
	}

	@Override
	public boolean isClanMember() {
		for (int i = 0; player.username != null && ClanChat.members != null && i < ClanChat.size; i++) {
			ClanMember member = ClanChat.members[i];
			if (member != null && player.username.equalsIgnoreCase(member.username)) {
				return true;
			}
		}
		return false;
	}

	// worn items that put a player on a side, should the cache give them no team: Castle Wars's Saradomin and Zamorak
	// hooded cloaks, Stealing Creation's blue and red capes (the server's CastleWars and StealingCreation)
	private static final int[][] TEAM_ITEMS = {{4041, 4042}, {14387, 14389}};
	private static final int CAPE_SLOT = 1;

	/** The cache's team (530's team capes set it, as OSRS's), else a minigame side from the worn cape, as 1001 up. */
	@Override
	public int getTeam() {
		if (player.team != 0 || player.appearance == null) {
			return player.team;
		}
		int cape = player.appearance.wornObj(CAPE_SLOT);
		for (int game = 0; game < TEAM_ITEMS.length; game++) {
			for (int side = 0; side < TEAM_ITEMS[game].length; side++) {
				if (TEAM_ITEMS[game][side] == cape) {
					return 1001 + game * 2 + side;
				}
			}
		}
		return 0;
	}

	@Override
	public String toString() {
		return "Player " + getName() + " #" + index;
	}
}
