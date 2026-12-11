/*
 * Copyright (c) 2026, Adam <Adam@sigterm.info>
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
package net.runelite.client.ui.overlay;

import java.awt.Point;
import java.awt.Rectangle;

/**
 * academy: RuneLite's overlay origins. The widget origins are 530's top-level parts (rt4.AcademyOverlayOrigins): the side
 * panel, the chat box and the minimap, where they were last drawn.
 */
enum OverlayOrigin
{
	AUTO,
	MANUAL,
	SIDEPANEL
		{
			@Override
			Rectangle bounds()
			{
				return rt4.AcademyOverlayOrigins.sidePanel();
			}
		},
	CHATBOX
		{
			@Override
			Rectangle bounds()
			{
				return rt4.AcademyOverlayOrigins.chat();
			}
		},
	MINIMAP
		{
			@Override
			Rectangle bounds()
			{
				return rt4.AcademyOverlayOrigins.minimap();
			}
		};

	/** The widget's bounds on the canvas, or null (not a widget origin, or not drawn). */
	Rectangle bounds()
	{
		return null;
	}

	final Point coord = new Point();
}
