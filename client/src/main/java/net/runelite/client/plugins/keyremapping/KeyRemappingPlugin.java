/*
 * Copyright (c) 2018, Adam <Adam@sigterm.info>
 * Copyright (c) 2018, Abexlry <abexlry@gmail.com>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.keyremapping;

import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.ClientTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import rt4.AcademyChat;

/**
 * academy: RuneLite's Key Remapping on this client's own "Press Enter to Chat" (rt4.AcademyChat, All Settings' Enter
 * to Chat): while the chat line is closed and nothing else takes the keyboard, WASD turn the camera and, if set, the
 * number row is F1-F12 (which open the side tabs All Settings' keys give them, rt4.AcademyHotkeys). RuneLite's own chat
 * locking ("Press Enter to Chat...", the typed text kept back) is AcademyChat's here, so the plugin only remaps keys; it
 * does nothing while Enter to Chat is off, when every key is typing.
 */
@PluginDescriptor(
	name = "Key Remapping",
	description = "Allows use of WASD keys for camera movement with 'Press Enter to Chat', and remapping number keys to F-keys",
	tags = {"enter", "chat", "wasd", "camera"},
	enabledByDefault = false
)
public class KeyRemappingPlugin extends Plugin
{
	/** Frames an Enter or "/" pressed on the closed chat line counts as typing, until AcademyChat has opened the line. */
	private static final int OPENING_FRAMES = 3;

	@Inject
	private Client client;

	@Inject
	private KeyManager keyManager;

	@Inject
	private KeyRemappingListener inputListener;

	@Inject
	private KeyRemappingConfig config; // academy: the field PluginManager finds the plugin's config by

	// the game's state for the key listener (the AWT thread), read on the game thread each frame
	private volatile int opening;
	private volatile boolean keyboardFree;
	private volatile int dialogueButtons;

	@Override
	protected void startUp() throws Exception
	{
		opening = 0;
		keyboardFree = false;
		keyManager.registerKeyListener(inputListener);
	}

	@Override
	protected void shutDown() throws Exception
	{
		keyManager.unregisterKeyListener(inputListener);
	}

	@Subscribe
	public void onClientTick(ClientTick tick)
	{
		if (opening > 0)
		{
			opening--;
		}
		keyboardFree = client.getGameState() == GameState.LOGGED_IN && !AcademyChat.keyboardTaken();
		dialogueButtons = AcademyChat.dialogueButtonCount();
	}

	/** RuneLite's: the chat line is closed and nothing else is taking key input. */
	boolean chatboxFocused()
	{
		return keyboardFree && opening == 0;
	}

	/** RuneLite's: a dialogue is open that takes number keys (530's continue and option dialogues, which AcademyChat answers with 1-9 and space). */
	boolean isDialogOpen()
	{
		return dialogueButtons > 0;
	}

	boolean isOptionsDialogOpen()
	{
		return dialogueButtons > 1;
	}

	/** Enter or "/" on the closed chat line: AcademyChat opens it at its next frame; until then the keys are typing. */
	void chatOpening()
	{
		opening = OPENING_FRAMES;
		keyboardFree = false;
	}
}
