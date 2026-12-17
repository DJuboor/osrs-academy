package content.quest.whatliesbelow;

import core.game.node.entity.Entity;
import core.game.node.entity.npc.AbstractNPC;
import core.game.world.map.Location;

/**
 * Handles the outlaw npc.
 * @author adam
 */
public class OutlawNPC extends AbstractNPC {

	/**
	 * Constructs a new {@Code OutlawNPC} {@Code Object}
	 */
	public OutlawNPC() {
		super(-1, null);
	}

	/**
	 * Constructs a new {@Code OutlawNPC} {@Code Object}
	 * @param id the id.
	 * @param location the location.
	 */
	public OutlawNPC(int id, Location location) {
		super(id, location);
	}

	@Override
	public void onAttack(Entity e) {
		sendChat("Stand and deliver!");
	}

	@Override
	public AbstractNPC construct(int id, Location location, Object... objects) {
		return new OutlawNPC(id, location);
	}

	@Override
	public int[] getIds() {
		return new int[] { 5842, 5843, 5844, 5845, 5846, 5847, 5848, 5849, 5850, 5852 };
	}

}
