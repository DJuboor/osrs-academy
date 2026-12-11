package net.runelite.http.api.loottracker;

import java.util.Collection;
import lombok.Value;

/** academy: RuneLite's loot record, as far as saving it here needs (no cloud submission). */
@Value
public class LootRecord
{
	String eventId;
	LootRecordType type;
	Collection<GameItem> drops;
	int amount;
}
