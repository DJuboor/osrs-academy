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

import net.runelite.client.ui.components.shadowlabel.JShadowedLabel;
import net.runelite.client.util.ImageUtil;
import rt4.AcademyWiki;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Displays a button to open a URL in the web browser.
 * <p>
 * Supports text and images.
 */
public class LinkButton extends JShadowedLabel {
    private boolean underlined;
    private Font textFont; // academy: for the underline

    /**
     * Creates the link button with an image.
     * <p>
     * The image is illuminated on hover with a factor of 2 by default.
     * @param image The image displayed by the link button.
     * @param url The url that should be opened by the web browser
     * @param tooltip The tooltip that is displayed when hovering over the button.
     */
    public LinkButton (final Image image, final String url, final String tooltip) {
        this(image, url, tooltip, 2);
    }

    /**
     * Creates the link button with an image.
     * <p>
     * The image is illuminated on hover.
     * @param image The image displayed by the link button.
     * @param url The url that should be opened by the web browser
     * @param tooltip The tooltip that is displayed when hovering over the button.
     * @param luminancePercentage The scale of the image illumination on hover.
     */
    public LinkButton (final Image image, final String url, final String tooltip, final float luminancePercentage) {
        final ImageIcon icon = new ImageIcon(image);
        final ImageIcon illuminatedIcon = new ImageIcon(ImageUtil.luminanceScale(image, luminancePercentage));
        super.setToolTipText(tooltip);
        super.setIcon(icon);
        super.setHorizontalAlignment(SwingConstants.CENTER);
        super.setVerticalAlignment(SwingConstants.CENTER);
        super.addMouseListener(new MouseAdapter()
        {
            @Override
            public void mousePressed(final MouseEvent e)
            {
                AcademyWiki.browse(url);
            }

            @Override
            public void mouseEntered(final MouseEvent e)
            {
                LinkButton.super.setIcon(illuminatedIcon);
            }

            @Override
            public void mouseExited(final MouseEvent e)
            {
                LinkButton.super.setIcon(icon);
            }
        });
    }

    /**
     * Creates the link button with text.
     * <p>
     * The text is underlined on hover.
     * @param text The text displayed by the link button.
     * @param url The url that should be opened by the web browser
     * @param tooltip The tooltip that is displayed when hovering over the button.
     * @param font The font of the text displayed by the button.
     */
    public LinkButton(final String text, final String url, final String tooltip, final Font font) {
        super.setText(text);
        super.setToolTipText(tooltip);
        super.setFont(font);
        this.textFont = font;

        super.addMouseListener(new MouseAdapter()
        {
            @Override
            public void mousePressed(final MouseEvent e)
            {
                AcademyWiki.browse(url);
            }

            @Override
            public void mouseEntered(final MouseEvent e)
            {
                LinkButton.this.setUnderlined(true);
            }

            @Override
            public void mouseExited(final MouseEvent e)
            {
                LinkButton.this.setUnderlined(false);
            }
        });
    }

    private void setUnderlined(final boolean underlined) {
        this.underlined = underlined;
        super.repaint();
    }

    /** academy: the line is drawn here, as the browser client's fonts have no text attributes. */
    @Override
    protected void paintComponent(final Graphics graphics) {
        super.paintComponent(graphics);
        if (this.underlined) {
            final FontMetrics metrics = graphics.getFontMetrics(this.textFont);
            final int y = (super.getHeight() + metrics.getHeight()) / 2 - metrics.getDescent() + 1;
            graphics.setColor(super.getForeground());
            graphics.drawLine(0, y, metrics.stringWidth(super.getText()) - 1, y);
        }
    }
}
