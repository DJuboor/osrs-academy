package net.runelite.client;

import javax.inject.Inject;
import net.runelite.client.callback.ClientThread;

/** academy: RuneLite's Notifier as a chat line in the game (no tray or OS notifications). */
public class Notifier
{
	@Inject
	private ClientThread clientThread;

	public void notify(String message)
	{
		clientThread.invokeLater(() -> rt4.AcademyRuneLite.gameMessage(message));
	}
}
