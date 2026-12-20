package net.runelite.client.game;

import net.runelite.api.GameState;
import org.junit.Test;
import static org.junit.Assert.*;

public class ItemRefreshTest
{
	@Test
	public void regionLoadsKeepTheCatalogButHopsAndLoginsRefreshIt()
	{
		ItemManager.LoginRefresh refresh = new ItemManager.LoginRefresh();
		assertTrue(refresh.enter(GameState.LOGGED_IN, "a"));
		assertFalse(refresh.enter(GameState.LOADING, "a"));
		assertFalse(refresh.enter(GameState.LOGGED_IN, "a"));
		assertTrue(refresh.enter(GameState.LOGGED_IN, "b"));
		assertFalse(refresh.enter(GameState.LOGIN_SCREEN, "b"));
		assertTrue(refresh.enter(GameState.LOGGED_IN, "b"));
		assertFalse(refresh.enter(GameState.CONNECTION_LOST, "b"));
		assertTrue(refresh.enter(GameState.LOGGED_IN, "b"));
	}
}
