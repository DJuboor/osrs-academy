package net.runelite.client.game.chatbox;

import net.runelite.client.callback.ClientThread;

/**
 * academy: RuneLite's ChatboxPanelManager for text input: openTextInput(prompt).value(..).onDone(..).build() opens a
 * prompt over the chat line (rt4.AcademyPrompt). RuneLite's menu input (option lists) is not here yet.
 */
public class ChatboxPanelManager
{
	private final ClientThread clientThread = new ClientThread();

	public ChatboxTextInput openTextInput(String prompt)
	{
		return new ChatboxTextInput(clientThread).prompt(prompt);
	}

	public void close()
	{
		clientThread.invokeLater(rt4.AcademyPrompt::close);
	}
}
