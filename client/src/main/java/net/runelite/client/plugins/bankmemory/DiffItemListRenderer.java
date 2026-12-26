/*
 * Copyright (c) 2020, Samuel Holloway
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
package net.runelite.client.plugins.bankmemory;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import net.runelite.api.Constants;
import net.runelite.client.ui.FontManager;

/**
 * Special renderer needed for reasons:
 * - The icons returned by the item manager won't paint on "-1"s to the icons for some reason. It will do positive 1s
 *   and other negative numbers, but not -1.
 * - Actually paint '+' symbol with positive numbers.
 * - Green/red colouring of numbers!
 * - Display numbers left of item icon so a mix of icon colour/text colour isn't unreadable, and reduce overlapping.
 *   The UI doesn't give us much width though, so we're fine with some overlapping on long numbers.
 */
class DiffItemListRenderer extends JLabel implements ListCellRenderer<ItemListEntry>
{
	private final BankItems items;

	DiffItemListRenderer(BankItems items)
	{
		this.items = items;
	}

	@Override
	public Component getListCellRendererComponent(JList<? extends ItemListEntry> list, ItemListEntry value, int index, boolean isSelected, boolean cellHasFocus)
	{
		setText(value.getItemName());
		// Quantity num is painted here, but still give quantity so item stacks show nicely
		setIcon(new IconWithQuantity(items.picture(value.getItemId(), value.getQuantity(), false, list::repaint), value.getQuantity()));
		return this;
	}

	private static class IconWithQuantity implements Icon
	{
		// A roughly worked out gap that seems fine
		private static final int LEFT_PAD = (int) (Constants.ITEM_SPRITE_WIDTH * 1.2);

		private final Icon picture;
		private final int quantity;

		IconWithQuantity(Icon picture, int quantity)
		{
			this.picture = picture;
			this.quantity = quantity;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			picture.paintIcon(c, g, x + LEFT_PAD, y);

			String displayNum = quantity < 0 ? Integer.toString(quantity) : "+" + quantity;
			Graphics g2 = g.create();
			g2.setFont(FontManager.getRunescapeFont());
			int height = g2.getFontMetrics().getHeight();
			g2.setColor(Color.BLACK);
			g2.drawString(displayNum, 1, height + 1);
			g2.setColor(quantity < 0 ? Color.RED : Color.GREEN);
			g2.drawString(displayNum, 0, height);
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return picture.getIconWidth() + LEFT_PAD;
		}

		@Override
		public int getIconHeight()
		{
			return picture.getIconHeight();
		}
	}
}
