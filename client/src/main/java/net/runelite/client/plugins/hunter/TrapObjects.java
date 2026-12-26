package net.runelite.client.plugins.hunter;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.runelite.client.plugins.hunter.HunterTrap.State;

/**
 * academy: the locs of this world's traps and the state each shows (the server's Traps, TrapNode and NetTrap), in the
 * place of the ObjectIDs in RuneLite's HunterPlugin. The traps are those RuneLite follows: bird snares, box traps, magic
 * boxes, deadfalls and net traps. Rabbit snares and pitfalls are not among them, there or here.
 */
final class TrapObjects
{
	/** How a trap is laid, which says whose it is. */
	enum Laid
	{
		/** From the player's own tile. */
		UNDER_PLAYER,
		/** At a boulder beside the player. */
		BESIDE_PLAYER,
		/** A net on the player's own tile, tied to the young tree next to it. The tree shows the trap's state. */
		NET
	}

	private static final Map<Integer, State> STATES = new HashMap<>();
	private static final Map<Integer, Laid> LAID = new HashMap<>();
	private static final Map<Integer, Integer> NET_TREES = new HashMap<>();

	static
	{
		// Bird snare
		LAID.put(19175, Laid.UNDER_PLAYER);
		put(State.OPEN, 19175);
		put(State.EMPTY, 19174);
		put(State.TRANSITION, 19177, 19179, 19181, 19183, 19185, 28931);
		put(State.FULL,
			19178, // Tropical wagtail
			19180, // Crimson swift
			19182, // Cerulean twitch
			19184, // Golden warbler
			19186, // Copper longtail
			28930); // Jungle bird, As a First Resort

		// Box trap: one pair of locs for every creature
		LAID.put(19187, Laid.UNDER_PLAYER);
		put(State.OPEN, 19187);
		put(State.EMPTY, 19192);
		put(State.TRANSITION, 19188);
		put(State.FULL, 19189);

		// Magic box
		LAID.put(19223, Laid.UNDER_PLAYER);
		put(State.OPEN, 19223);
		put(State.EMPTY, 19224);
		put(State.FULL, 19226);

		// Deadfall: it never fails, and a boulder (19205, 28935) stands there again once it is gone
		LAID.put(19206, Laid.BESIDE_PLAYER);
		LAID.put(28937, Laid.BESIDE_PLAYER);
		put(State.OPEN, 19206, 28937);
		put(State.TRANSITION, 19208, 19209, 19210, 19211, 19212, 19213, 19214, 28939, 28940);
		put(State.FULL,
			19216, // Sabre-toothed kebbit
			19217, // Barb-tailed and prickly kebbit
			19218, // Wild kebbit
			28941); // Jungle kebbit, As a First Resort

		// Net trap: the net, the bent tree, failing, failed, catching, caught
		net(19651, 19678, 19676, 19677, 19674, 19675); // Swamp lizard
		net(28566, 28563, 28752, 28753, 28750, 28751); // Squirrel
		net(19665, 19650, 19657, 19656, 19655, 19654); // Orange salamander
		net(19673, 19662, 19660, 19661, 19658, 19659); // Red salamander
		net(19681, 19670, 19668, 19669, 19666, 19667); // Black salamander
	}

	private TrapObjects()
	{
	}

	private static void put(State state, int... ids)
	{
		for (int id : ids)
		{
			STATES.put(id, state);
		}
	}

	private static void net(int net, int bent, int failing, int failed, int catching, int caught)
	{
		LAID.put(net, Laid.NET);
		NET_TREES.put(net, bent);
		put(State.OPEN, bent);
		put(State.TRANSITION, failing, catching);
		put(State.EMPTY, failed);
		put(State.FULL, caught);
	}

	/** The state a trap's loc shows, or null for a loc that is no trap. */
	static State state(int id)
	{
		return STATES.get(id);
	}

	/** How the trap this loc lays out is laid, or null for a loc that is not a freshly laid trap. */
	static Laid laid(int id)
	{
		return LAID.get(id);
	}

	/** The bent young tree a net is tied to, -1 for no net. */
	static int treeOf(int net)
	{
		return NET_TREES.getOrDefault(net, -1);
	}

	static Map<Integer, State> states()
	{
		return Collections.unmodifiableMap(STATES);
	}
}
