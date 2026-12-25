package net.runelite.client.plugins.party;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Singleton;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: where the group's members are, as the world last told the Party Panel. Read every few seconds while the world
 * map shows, and once when a member too far away to see marks their tile (PartyMarkersPlugin).
 */
@Singleton
class PartyPlaces
{
	private final Map<String, WorldPoint> at = new ConcurrentHashMap<>();
	private volatile long asked, read;

	private static String key(String name)
	{
		return name.replace('\u00a0', ' ').replace('_', ' ').trim().toLowerCase(Locale.ROOT);
	}

	/** Where [name] is, if the world has said since [since] (nanoTime); null: not yet, or nowhere. */
	WorldPoint of(String name, long since)
	{
		return read - since > 0 ? at.get(key(name)) : null;
	}

	void ask()
	{
		asked = System.nanoTime();
	}

	/** Someone asked after the last answer. */
	boolean due()
	{
		return asked != 0 && asked - read > 0;
	}

	/** The world's answer, asked for at [sent]. */
	void told(java.util.List<PartyPanelPlugin.Member> members, long sent)
	{
		at.clear();
		for (PartyPanelPlugin.Member m : members)
		{
			WorldPoint p = m.at();
			if (p != null)
			{
				at.put(key(m.name), p);
			}
		}
		read = sent;
	}
}
