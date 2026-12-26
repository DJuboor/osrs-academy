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

package net.runelite.client.plugins.emoteclueitems.ui.clues;

import net.runelite.client.plugins.emoteclueitems.EmoteClueItemsImages;
import net.runelite.client.plugins.emoteclueitems.data.EmoteClueDifficulty;
import net.runelite.client.plugins.emoteclueitems.ui.EmoteClueItemsPalette;
import net.runelite.client.plugins.emoteclueitems.ui.components.DataGrid;
import net.runelite.client.plugins.emoteclueitems.ui.components.FoldablePanelGrid;
import net.runelite.client.plugins.emoteclueitems.ui.components.RequirementPanel;

import javax.swing.*;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Primary display of the {@link net.runelite.client.plugins.emoteclueitems.ui.EmoteClueItemsPanel} of the {@link net.runelite.client.plugins.emoteclueitems.EmoteClueItemsPlugin}, which displays {@link net.runelite.client.plugins.emoteclueitems.data.EmoteClueItem} requirement status progression.
 * <p>
 * Includes search bar, buttons to filter and sort by properties.
 *
 * @author Lars van Soest
 * @since 2.0.0
 */
public class EmoteClueItemGrid extends FoldablePanelGrid<EmoteClueItemPanel>
{
	/**
	 * Creates the grid.
	 *
	 * @param palette Colour scheme for the grid.
	 */
	public EmoteClueItemGrid(final EmoteClueItemsPalette palette)
	{
		super(palette, 25);

		this.createRequirementStatusFilterButton();
		this.createDifficultyFilterButton(palette);
		this.createSortFilterButton();
	}

	private void createRequirementStatusFilterButton()
	{
		final String filterKey = "status";
		final String toolTipTextFormat = "Toggle show %s statuses.";

		// academy: without STASH units or whole sets no requirement is ever "in progress"
		super.addFilter(filterKey, new ImageIcon(EmoteClueItemsImages.Icons.CheckSquare.UNKNOWN), DataGrid.getToolTipText(toolTipTextFormat, "all"), $ -> true);
		super.addFilter(
				filterKey,
				new ImageIcon(EmoteClueItemsImages.Icons.CheckSquare.INCOMPLETE),
				DataGrid.getToolTipText(toolTipTextFormat, "incomplete"),
				itemPanel -> itemPanel.getStatus() == RequirementPanel.Status.InComplete
		);
		super.addFilter(
				filterKey,
				new ImageIcon(EmoteClueItemsImages.Icons.CheckSquare.COMPLETE),
				DataGrid.getToolTipText(toolTipTextFormat, "complete"),
				itemPanel -> itemPanel.getStatus() == RequirementPanel.Status.Complete
		);
	}

	private void createDifficultyFilterButton(final EmoteClueItemsPalette palette)
	{
		final String filterKey = "difficulty";
		final String toolTipTextFormat = "Toggle show %s difficulties.";

		super.addFilter(filterKey, new ImageIcon(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.ALL), DataGrid.getToolTipText(toolTipTextFormat, "all"), $ -> true, palette.getBrandingColor());
		super.addFilter(
				filterKey,
				new ImageIcon(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.EASY),
				DataGrid.getToolTipText(toolTipTextFormat, "easy"),
				itemPanel -> Arrays.stream(itemPanel.getDifficulties()).anyMatch(difficulty -> difficulty == EmoteClueDifficulty.Easy),
				EmoteClueDifficulty.Easy.getColor()
		);
		super.addFilter(
				filterKey,
				new ImageIcon(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.MEDIUM),
				DataGrid.getToolTipText(toolTipTextFormat, "medium"),
				itemPanel -> Arrays.stream(itemPanel.getDifficulties()).anyMatch(difficulty -> difficulty == EmoteClueDifficulty.Medium),
				EmoteClueDifficulty.Medium.getColor()

		);
		super.addFilter(
				filterKey,
				new ImageIcon(EmoteClueItemsImages.Icons.RuneScape.EmoteClue.Ribbon.HARD),
				DataGrid.getToolTipText(toolTipTextFormat, "hard"),
				itemPanel -> Arrays.stream(itemPanel.getDifficulties()).anyMatch(difficulty -> difficulty == EmoteClueDifficulty.Hard),
				EmoteClueDifficulty.Hard.getColor()
		);
	}

	private void createSortFilterButton()
	{
		super.addSort(
				new ImageIcon(EmoteClueItemsImages.Icons.SortType.QUANTITY_ASCENDING),
				DataGrid.getToolTipText("Toggle order by %s (descending).", "quantity"),
				Comparator.comparingInt(EmoteClueItemPanel::getQuantity)
		);
		super.addSort(
				new ImageIcon(EmoteClueItemsImages.Icons.SortType.QUANTITY_DESCENDING),
				DataGrid.getToolTipText("Toggle order by %s (ascending).", "quantity"),
				Comparator.comparingInt(EmoteClueItemPanel::getQuantity).reversed()
		);
		super.addSort(
				new ImageIcon(EmoteClueItemsImages.Icons.SortType.NAME_ASCENDING),
				DataGrid.getToolTipText("Toggle order by %s (ascending).", "name"),
				Comparator.comparing(EmoteClueItemPanel::getName)
		);
		super.addSort(
				new ImageIcon(EmoteClueItemsImages.Icons.SortType.NAME_DESCENDING),
				DataGrid.getToolTipText("Toggle order by %s (ascending).", "name"),
				Comparator.comparing(EmoteClueItemPanel::getName).reversed()
		);
	}
}
