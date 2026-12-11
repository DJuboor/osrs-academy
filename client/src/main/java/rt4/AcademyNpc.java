package rt4;

import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Shape;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: a client NPC as RuneLite's NPC: one per NPC for as long as it is in the list (plugins key maps by it), reading
 * the NPC as it is now; once gone it keeps reading the NPC's last state.
 */
final class AcademyNpc implements NPC {
	final Npc npc;
	private final int index;
	private NpcType last;

	AcademyNpc(Npc npc, int index) {
		this.npc = npc;
		this.index = index;
		this.last = npc.type;
	}

	/**
	 * Its type, or the last one read once it is gone: 530 clears a removed NPC's type in the NPC packet, before the
	 * despawn is posted (the loot tracker names the drop by it). The scene's diff reads every NPC's id each tick.
	 */
	private NpcType type() {
		NpcType t = npc.type;
		if (t != null) {
			last = t;
		}
		return last;
	}

	/** Its key in the scene's render (ScriptRunner's npc sceneKey), for its hull. */
	long key() {
		return (long) index << 32 | 0x20000000L;
	}

	@Override
	public int getIndex() {
		return index;
	}

	@Override
	public int getId() {
		NpcType type = type();
		return type == null ? -1 : type.id;
	}

	@Override
	public String getName() {
		NpcType type = type();
		return type == null || type.name == null ? null : type.name.toString();
	}

	@Override
	public NPCComposition getComposition() {
		final NpcType type = type();
		return new NPCComposition() {
			@Override
			public int getId() {
				return type == null ? -1 : type.id;
			}

			@Override
			public String getName() {
				return type == null || type.name == null ? null : type.name.toString();
			}

			@Override
			public int getCombatLevel() {
				return type == null ? -1 : type.combatLevel;
			}

			@Override
			public int getSize() {
				return type == null ? 1 : type.size;
			}

			@Override
			public boolean isFollower() {
				return type != null && type.isFollower();
			}

			@Override
			public String[] getActions() {
				String[] actions = new String[5];
				for (int i = 0; type != null && i < actions.length; i++) {
					actions[i] = type.ops[i] == null ? null : type.ops[i].toString();
				}
				return actions;
			}
		};
	}

	@Override
	public NPCComposition getTransformedComposition() {
		return getComposition();
	}

	@Override
	public WorldPoint getWorldLocation() {
		return new WorldPoint(npc.movementQueueX[0] + Camera.originX, npc.movementQueueY[0] + Camera.originY, Player.plane);
	}

	@Override
	public LocalPoint getLocalLocation() {
		return new LocalPoint(npc.xFine, npc.yFine);
	}

	@Override
	public boolean isInCombat() {
		return npc.hitpointsBarVisibleUntil > client.loop;
	}

	@Override
	public int getHealthRatio() {
		return isInCombat() ? npc.hitpointsBar : -1;
	}

	@Override
	public int getOrientation() {
		return npc.currentAngle;
	}

	@Override
	public int getLogicalHeight() {
		return npc.getModelHeight();
	}

	@Override
	public Shape getConvexHull() {
		return AcademyRuneLite.hull(key());
	}

	@Override
	public Polygon getCanvasTilePoly() {
		return Perspective.getCanvasTileAreaPoly(AcademyRuneLite.rl, getLocalLocation(), getComposition().getSize());
	}

	@Override
	public Point getCanvasTextLocation(Graphics2D graphics, String text, int zOffset) {
		return Perspective.getCanvasTextLocation(AcademyRuneLite.rl, graphics, getLocalLocation(), text, zOffset);
	}

	@Override
	public Point getMinimapLocation() {
		return Perspective.localToMinimap(AcademyRuneLite.rl, getLocalLocation());
	}

	@Override
	public String toString() {
		return "NPC " + getName() + " #" + index;
	}

	@Override
	public int getCombatLevel() {
		NpcType type = type();
		return type == null ? -1 : type.combatLevel;
	}

	@Override
	public net.runelite.api.Actor getInteracting() {
		return AcademyRuneLite.rl.actor(npc.faceEntity);
	}

	/** 530's bars are out of 255 (-1 with no bar showing). */
	@Override
	public int getHealthScale() {
		return isInCombat() ? 255 : -1;
	}
}
