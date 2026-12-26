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

import java.util.Collection;
import java.util.Objects;

/**
 * {@link net.runelite.client.plugins.emoteclueitems.ui.components.DataGrid} extension to display {@link net.runelite.client.plugins.emoteclueitems.ui.components.FoldablePanel} entries.
 * <p>
 * Adjusts {@link net.runelite.client.plugins.emoteclueitems.ui.components.FoldablePanel} fold behaviour to limit the number of simultaneously unfolded panels to one.
 *
 * @param <T> Type of {@link net.runelite.client.plugins.emoteclueitems.ui.components.FoldablePanel} to display.
 */
public class FoldablePanelGrid<T extends FoldablePanel> extends DataGrid<T>
{
	private FoldablePanel unfoldedPanel;

	/**
	 * Creates the grid.
	 *
	 * @param palette            Colour scheme for the grid.
	 * @param minSearchBarHeight Minimum height for the grid's searchbar.
	 */
	public FoldablePanelGrid(final EmoteClueItemsPalette palette, final int minSearchBarHeight)
	{
		super(palette, minSearchBarHeight);
	}

	/**
	 * Specify which data set the {@link net.runelite.client.plugins.emoteclueitems.ui.components.FoldablePanelGrid} should display. Replaces possible existing displayed data set.
	 * <p>
	 * Adjusts {@link net.runelite.client.plugins.emoteclueitems.ui.components.FoldablePanel} fold behaviour to limit the number of simultaneously unfolded panels to one.
	 *
	 * @param entries data set for the {@link net.runelite.client.plugins.emoteclueitems.ui.components.DataGrid} to display.
	 */
	@Override
	public void load(final Collection<T> entries)
	{
		this.unfoldedPanel = null;
		for (final T entry : entries)
		{
			entry.setDisplayMode(FoldablePanel.DisplayMode.Default);
			entry.setOnHeaderMousePressed(() ->
			{
				if (entry.getExpanded())
				{
					entry.fold();
					this.unfoldedPanel = null;
				}
				else
				{
					if (Objects.nonNull(this.unfoldedPanel))
					{
						this.unfoldedPanel.fold();
					}
					entry.unfold();
					this.unfoldedPanel = entry;
				}
			});
		}
		super.load(entries);
	}

	/**
	 * Toggles the grid's visibility.
	 * <p>
	 * Folds all entries when set to invisible.
	 * <p>
	 * Sets all entries to {@link net.runelite.client.plugins.emoteclueitems.ui.components.FoldablePanel.DisplayMode} Default when set to visible.
	 *
	 * @param visible set the grid to visible if true, invisible otherwise.
	 */
	@Override
	public void setVisible(final boolean visible)
	{
		if (!visible)
		{
			for (final T entry : super.entries)
			{
				entry.fold();
			}
		}
		else
		{
			for (final T entry : super.entries)
			{
				entry.setDisplayMode(FoldablePanel.DisplayMode.Default);
			}
		}
		super.setVisible(visible);
	}

	/**
	 * Clears all query parameters, including filter and sort buttons and displays the resulting entries.
	 * <p>
	 * Collapses any un-collapsed entry.
	 */
	@Override
	public void reset()
	{
		for (final T entry : super.entries)
		{
			entry.fold();
		}
		super.reset();
	}
}
