package net.runelite.api.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.runelite.api.ChatMessageType;

/** RuneLite's ChatMessage, without its MessageNode: a line added to 530's chat (Chat.add). */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class ChatMessage
{
	private ChatMessageType type;
	private String name;
	private String message;
	private String sender;
	private int timestamp;
}
