package core.net.packet.out;

import core.game.node.entity.player.Player;
import core.game.world.map.Location;
import core.game.world.map.Region;
import core.game.world.map.RegionChunk;
import core.game.world.map.RegionManager;
import core.game.world.map.build.DynamicRegion;
import core.game.world.map.zone.ZoneBorders;
import core.game.world.update.MapChunkRenderer;
import core.net.packet.IoBuffer;
import core.net.packet.OutgoingPacket;
import core.net.packet.PacketHeader;
import core.net.packet.context.DynamicSceneContext;
import core.game.system.config.XteaParser;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Emperor
 */
public final class BuildDynamicScene implements OutgoingPacket<DynamicSceneContext> {

	@Override
	public void send(DynamicSceneContext context) {
		IoBuffer buffer = new IoBuffer(214, PacketHeader.SHORT);
		List<Integer> regionIds = new ArrayList<>(20);
		Player player = context.getPlayer();
		Location anchor = context.anchor != null ? context.anchor : player.getLocation(); // academy: a watcher's snapshot's (platform.live.Watch)
		buffer.putLEShortA(player.getLocation().getSceneX(anchor));
		buffer.putLEShortA(anchor.getRegionX());
		buffer.putS(player.getLocation().getZ());
		buffer.putLEShortA(player.getLocation().getSceneY(anchor));
		buffer.setBitAccess();
		RegionChunk[][][] chunks = chunks(anchor);
		for (int plane = 0; plane < Region.PLANES; plane++) {
			for (int offsetX = 0; offsetX < MapChunkRenderer.BUILD_AREA_SIZE; offsetX++) {
				for (int offsetY = 0; offsetY < MapChunkRenderer.BUILD_AREA_SIZE; offsetY++) {
					RegionChunk c = chunks[offsetX][offsetY][plane];
					if (c == null || c.getBase().getX() < 0 || c.getBase().getY() < 0) {
						buffer.putBits(1, 0);
						continue;
					}
					int realRegionX = c.getBase().getRegionX();
					int realRegionY = c.getBase().getRegionY();
					int realPlane = c.getBase().getZ();
					int rotation = c.getRotation();
					int id = (realRegionX >> 3) << 8 | (realRegionY >> 3);
					if (!regionIds.contains(id)) {
						regionIds.add(id);
					}
					buffer.putBits(1, 1);
					buffer.putBits(26, (rotation << 1) | (realPlane << 24) | (realRegionX << 14) | (realRegionY << 3));
				}
			}
		}
		buffer.setByteAccess();
		for (int id : regionIds) {
			int[] keys = XteaParser.Companion.getRegionXTEA(id);
			buffer.putIntB(keys[0]).putIntB(keys[1]).putIntB(keys[2]).putIntB(keys[3]);
		}
		buffer.putShort(anchor.getRegionY());
		buffer.cypherOpcode(context.getPlayer().getSession().getIsaacPair().getOutput());context.getPlayer().getSession().write(buffer);
	}

	/**
	 * The chunks of the build area around [l] (13 a side, on every plane): those of the instance [l] is in, null for the
	 * rest, which the client draws black. academy: only that instance's regions (the ones sharing its borders); any dynamic
	 * region nearby was sent before, and a copy left beside it (an instance freed, its region still cached) showed past the
	 * edge of a house or a boss's lair, as in no instance of the real game.
	 */
	public static RegionChunk[][][] chunks(Location l) {
		RegionChunk[][][] chunks = new RegionChunk[MapChunkRenderer.BUILD_AREA_SIZE][MapChunkRenderer.BUILD_AREA_SIZE][Region.PLANES];
		Region own = RegionManager.forId(l.getRegionId());
		ZoneBorders borders = own instanceof DynamicRegion ? ((DynamicRegion) own).getBorders() : null;
		int baseX = l.getRegionX() - 6;
		int baseY = l.getRegionY() - 6;
		for (int x = baseX; x <= l.getRegionX() + 6; x++) {
			for (int y = baseY; y <= l.getRegionY() + 6; y++) {
				Region r = RegionManager.forId((x >> 3) << 8 | (y >> 3));
				if (!(r instanceof DynamicRegion) || borders != null && !borders.equals(((DynamicRegion) r).getBorders())) {
					continue;
				}
				for (int z = 0; z < Region.PLANES; z++) {
					chunks[x - baseX][y - baseY][z] = r.getChunks()[x - (r.getX() << 3)][y - (r.getY() << 3)][z];
				}
			}
		}
		return chunks;
	}
}