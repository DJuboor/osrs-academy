package net.runelite.client.game.chatbox;

import java.util.function.Consumer;
import net.runelite.client.callback.ClientThread;

/** academy: RuneLite's ChatboxTextInput builder, over rt4.AcademyPrompt. */
public class ChatboxTextInput
{
	private final ClientThread clientThread;
	private String prompt;
	private String value = "";
	private Consumer<String> onDone = v -> { };
	private Runnable onClose = () -> { };

	ChatboxTextInput(ClientThread clientThread)
	{
		this.clientThread = clientThread;
	}

	public ChatboxTextInput prompt(String prompt)
	{
		this.prompt = prompt;
		return this;
	}

	public ChatboxTextInput value(String value)
	{
		this.value = value;
		return this;
	}

	public ChatboxTextInput onDone(Consumer<String> onDone)
	{
		this.onDone = onDone;
		return this;
	}

	public ChatboxTextInput onClose(Runnable onClose)
	{
		this.onClose = onClose;
		return this;
	}

	public ChatboxTextInput build()
	{
		clientThread.invokeLater(() -> rt4.AcademyPrompt.open(prompt, value, onDone, onClose, onChanged));
		return this;
	}

	private Consumer<String> onChanged;

	/** academy: RuneLite's onChanged, the text after each change while the prompt is open. */
	public ChatboxTextInput onChanged(Consumer<String> onChanged)
	{
		this.onChanged = onChanged;
		return this;
	}
}
