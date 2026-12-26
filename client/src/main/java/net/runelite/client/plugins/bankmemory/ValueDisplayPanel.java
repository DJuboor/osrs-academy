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
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import javax.swing.JComponent;

class ValueDisplayPanel extends JComponent
{
	private static final String GE = "GE: ";
	private static final String HA = "HA: ";

	private final ValueFormatter formatter = new ValueFormatter();
	private long geValue;
	private long haValue;
	private boolean styliseForDiffs;

	void setValues(long geValue, long haValue)
	{
		this.geValue = geValue;
		this.haValue = haValue;
		updateToolTip();
		repaint();
	}

	private void updateToolTip()
	{
		setToolTipText("<html>"
			+ "<p> Grand Exchange value: " + formatter.format(geValue) + "gp</p>"
			+ "</br>"
			+ "<p>High Alchemy value: " + formatter.format(haValue) + "gp</p>"
			+ "</html>");
	}

	void setStylisedForDiffs(boolean stylise)
	{
		formatter.setShowPositiveSign(stylise);
		styliseForDiffs = stylise;
		updateToolTip();
		repaint();
	}

	@Override
	public void paintComponent(Graphics g)
	{
		super.paintComponent(g);
		int half = getWidth() / 2;
		paintValue(g.create(0, 0, half, getHeight()), half, GE, geValue);
		paintValue(g.create(half, 0, half, getHeight()), half, HA, haValue);
	}

	private void paintValue(Graphics g, int width, String name, long value)
	{
		FontMetrics fm = g.getFontMetrics();
		int fontH = fm.getHeight();
		int nameW = fm.stringWidth(name);
		String numText = formatter.formatAbbreviated(value);
		int start = width / 2 - fm.stringWidth(name + numText) / 2;

		g.setColor(getForeground());
		g.drawString(name, start, fontH);
		if (styliseForDiffs)
		{
			g.setColor(Color.BLACK);
			g.drawString(numText, start + nameW + 1, fontH + 1);
			g.setColor(value == 0 ? getForeground() : value > 0 ? Color.GREEN : Color.RED);
		}
		g.drawString(numText, start + nameW, fontH);
		g.dispose();
	}

	@Override
	public Dimension getMinimumSize()
	{
		return getPreferredSize();
	}

	@Override
	public Dimension getPreferredSize()
	{
		FontMetrics fm = getFontMetrics(getFont());
		return new Dimension(
			fm.stringWidth(GE + formatter.formatAbbreviated(geValue) + " " + HA + formatter.formatAbbreviated(haValue)),
			fm.getHeight());
	}
}
