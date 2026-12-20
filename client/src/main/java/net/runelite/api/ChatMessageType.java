package net.runelite.api;

/** academy: RuneLite's ChatMessageType for 530's chat types (Chat.add's type), only the ones the plugins read. */
public enum ChatMessageType
{
	/** Type 0: a message from the game. */
	GAMEMESSAGE(0),
	/** Type 2: a player's public chat. */
	PUBLICCHAT(2),
	CLAN_CHAT(9),
	UNKNOWN(-1);

	private final int type;

	ChatMessageType(int type)
	{
		this.type = type;
	}

	public int getType()
	{
		return type;
	}

	public static ChatMessageType of(int type)
	{
		for (ChatMessageType t : values())
		{
			if (t.type == type)
			{
				return t;
			}
		}
		return UNKNOWN;
	}
}
