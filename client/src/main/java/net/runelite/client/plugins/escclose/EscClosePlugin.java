package net.runelite.client.plugins.escclose;

import java.awt.event.KeyEvent;
import javax.inject.Inject;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.Cheat;
import rt4.JagString;

/**
 * academy: 2009scape's Esc Close (Chisato) as a RuneLite plugin: Esc sends the world's ::xface, which closes the open
 * interface or dialogue. The key still reaches the game (the chat line, a menu, the client's own Esc).
 */
@PluginDescriptor(
	name = "Esc Close",
	description = "Esc closes the open interface or dialogue",
	tags = {"escape", "close", "interface", "dialogue"}
)
public class EscClosePlugin extends Plugin implements KeyListener
{
	private static final JagString XFACE = JagString.parse("::xface");

	@Inject
	private KeyManager keyManager;

	@Inject
	private ClientThread clientThread;

	@Override
	protected void startUp()
	{
		keyManager.registerKeyListener(this);
	}

	@Override
	protected void shutDown()
	{
		keyManager.unregisterKeyListener(this);
	}

	@Override
	public void keyPressed(KeyEvent e)
	{
		if (e.getKeyCode() == KeyEvent.VK_ESCAPE)
		{
			clientThread.invokeLater(() -> Cheat.sendCheatPacket(XFACE)); // the game thread writes the packets
		}
	}

	@Override
	public void keyTyped(KeyEvent e)
	{
	}

	@Override
	public void keyReleased(KeyEvent e)
	{
	}
}
