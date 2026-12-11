package net.runelite.api;

/** academy: as much of RuneLite's Projectile as the ported plugins read (530's ProjAnim). */
public interface Projectile
{
	/** The spotanim it shows. */
	int getId();

	/** Where it starts, in local units. */
	int getX1();

	int getY1();

	/** The client cycle (Client.getGameCycle) it starts moving at. */
	int getStartCycle();
}
