package core.game.world.update.flag.chunk;

import core.game.node.entity.Entity;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.player.Player;
import core.game.world.map.Location;
import core.game.world.update.flag.UpdateFlag;
import core.net.packet.IoBuffer;

/**
 * Handles the projectile updating.
 * @author Emperor
 */
public final class ProjectileUpdateFlag extends UpdateFlag<Projectile> {

	/**
	 * Constructs a new {@code ProjectileUpdateFlag} {@code Object}.
	 * @param projectile The projectile.
	 */
	public ProjectileUpdateFlag(Projectile projectile) {
		super(projectile);
	}

	@Override
	public void write(IoBuffer buffer) {
		Projectile p = context;
		Location start = p.getSourceLocation();
		Entity target = p.getVictim();
		Location end = p.isLocationBased() ? p.getEndLocation() : target.getLocation();
		if (p.getAsideX() != 0 || p.getAsideY() != 0) { // academy: MAP_PROJANIM_3, whose tiles are halves
			int midX = start.getChunkOffsetX() * 2 + 1, midY = (start.getChunkOffsetY() & 0x7) * 2 + 1;
			int x = Math.min(midX + p.getAsideX(), 15), y = Math.min(midY + p.getAsideY(), 15); // the chunk's edge
			buffer.put((byte) 121).put((x << 4) | y)
			.put((end.getX() - start.getX()) * 2 + midX - x)
			.put((end.getY() - start.getY()) * 2 + midY - y);
		} else {
			buffer.put((byte) 16) //opcode
			.put((start.getChunkOffsetX() << 4) | (start.getChunkOffsetY() & 0x7))
			.put(end.getX() - start.getX())
			.put(end.getY() - start.getY());
		}
		buffer
		.putShort(target != null ? (target instanceof Player ? -(target.getIndex() + 1) : (target.getIndex() + 1)) : -1)
		.putShort(p.getProjectileId())
		.put(p.getStartHeight())
		.put(p.getEndHeight())
		.putShort(p.getStartDelay())
		.putShort(p.getSpeed())
		.put(p.getAngle())
		.put(p.getDistance());
	}

	@Override
	public int data() {
		return 0;
	}

	@Override
	public int ordinal() {
		return 2;
	}

}