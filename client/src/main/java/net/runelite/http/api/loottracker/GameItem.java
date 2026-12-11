package net.runelite.http.api.loottracker;

import lombok.Value;

/** RuneLite's item-and-quantity record (its http-api module). */
@Value
public class GameItem
{
	int id;
	int qty;
}
