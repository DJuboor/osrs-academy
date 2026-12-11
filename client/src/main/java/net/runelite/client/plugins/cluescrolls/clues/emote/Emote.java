/*
 * Copyright (c) 2018, Lotto <https://github.com/devLotto>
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
package net.runelite.client.plugins.cluescrolls.clues.emote;

import lombok.Getter;

/**
 * academy: the emotes this world's clues ask for, each with its button on 530's emote tab (interface 464, the ids
 * the server's Emotes enum handles) where RuneLite has the OSRS emote's sprite.
 */
@Getter
public enum Emote
{
	YES("Yes", 2),
	NO("No", 3),
	BOW("Bow", 4),
	ANGRY("Angry", 5),
	THINK("Think", 6),
	WAVE("Wave", 7),
	SHRUG("Shrug", 8),
	CHEER("Cheer", 9),
	BECKON("Beckon", 10),
	JUMP_FOR_JOY("Jump for Joy", 11),
	LAUGH("Laugh", 12),
	YAWN("Yawn", 13),
	DANCE("Dance", 14),
	JIG("Jig", 15),
	SPIN("Spin", 16),
	HEADBANG("Headbang", 17),
	CRY("Cry", 18),
	BLOW_KISS("Blow Kiss", 19),
	PANIC("Panic", 20),
	RASPBERRY("Raspberry", 21),
	CLAP("Clap", 22),
	SALUTE("Salute", 23),
	;

	public static final int INTERFACE = 464;

	private final String name;
	/** The emote's button, a child of 464's scroll layer (464:1). */
	private final int button;

	Emote(String name, int button)
	{
		this.name = name;
		this.button = button;
	}

	public int getComponentId()
	{
		return INTERFACE << 16 | button;
	}
}
