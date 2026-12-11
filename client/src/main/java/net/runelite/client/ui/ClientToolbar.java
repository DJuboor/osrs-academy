package net.runelite.client.ui;

/** academy: RuneLite's ClientToolbar: plugins add and remove their sidebar buttons here. */
public class ClientToolbar
{
	private final ClientUI clientUI;

	public ClientToolbar(ClientUI clientUI)
	{
		this.clientUI = clientUI;
	}

	public void addNavigation(NavigationButton button)
	{
		clientUI.addNavigation(button);
	}

	public void removeNavigation(NavigationButton button)
	{
		clientUI.removeNavigation(button);
	}

	public void openPanel(NavigationButton button)
	{
		clientUI.openPanel(button);
	}
}
