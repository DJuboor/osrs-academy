package net.runelite.client.events;

import lombok.Value;

/** One portion consumed. Value each portion against the guide price of the full item. */
@Value
public class SupplyUsed
{
	int itemId;
	int portions;
	boolean food;
}
