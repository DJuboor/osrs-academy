/*
 * BSD 2-Clause License
 *
 * Copyright (c) 2020, Lars van Soest
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package net.runelite.client.plugins.emoteclueitems.ui.components;

import net.runelite.client.plugins.emoteclueitems.ui.EmoteClueItemsPalette;
import lombok.Getter;

/**
 * A requirement progression visualisation {@link javax.swing.JPanel} extension with changeable {@link Status} representation.
 *
 * @author Lars van Soest
 * @see FoldablePanel
 * @since 2.0.0
 */
public class RequirementPanel extends FoldablePanel implements StatusPanel
{
	@Getter
	private Status status;

	/**
	 * Creates the panel.
	 *
	 * @param emoteClueItemsPalette Colour scheme for the panel.
	 * @param name                  Name displayed as the panel header text.
	 * @param headerNameWidth       Fixed panel width to contain the panel header text.
	 * @param headerMinHeight       Minimum panel header height.
	 */
	public RequirementPanel(final EmoteClueItemsPalette emoteClueItemsPalette, final String name, final int headerNameWidth, final int headerMinHeight)
	{
		this(emoteClueItemsPalette, name, headerNameWidth, headerMinHeight, Status.InComplete);
	}

	/**
	 * Creates the panel.
	 *
	 * @param emoteClueItemsPalette Colour scheme for the panel.
	 * @param name                  Name displayed as the panel header text.
	 * @param headerNameWidth       Fixed panel width to contain the panel header text.
	 * @param headerMinHeight       Minimum panel header height.
	 * @param status                The status to be displayed.
	 */
	public RequirementPanel(final EmoteClueItemsPalette emoteClueItemsPalette, final String name, final int headerNameWidth, final int headerMinHeight, Status status)
	{
		super(emoteClueItemsPalette, name, headerNameWidth, headerMinHeight);
		this.setStatus(status);
	}

	/**
	 * Change the status of the requirement.
	 * <p>
	 * Changes the header text color the color corresponding with given {@link StatusPanel.Status}.
	 *
	 * @param status the new status of the panel.
	 */
	public void setStatus(final Status status)
	{
		super.setHeaderColor(status.colour);
		this.status = status;
	}
}
