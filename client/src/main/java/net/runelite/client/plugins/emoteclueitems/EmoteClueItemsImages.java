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

package net.runelite.client.plugins.emoteclueitems;

import net.runelite.client.plugins.emoteclueitems.data.EmoteClueDifficulty;
import net.runelite.client.util.ImageUtil;

import java.awt.image.BufferedImage;

/**
 * Provides static objects for each image used by {@link EmoteClueItemsPlugin}.
 *
 * @author Lars van Soest
 * @since 2.0.0
 */
public abstract class EmoteClueItemsImages
{
	private static final String folder = "images";

	private static BufferedImage getBufferedImage(final String folder, final String name)
	{
		return ImageUtil.loadImageResource(EmoteClueItemsPlugin.class, path(folder, name));
	}

	private static String path(final String current, final String next)
	{
		return String.format("%s/%s", current, next);
	}

	public static final class Icons
	{
		private static final String folder = path(EmoteClueItemsImages.folder, "icons");
		public static final BufferedImage CLOSE = getBufferedImage(Icons.folder, "close.png");
		public static final BufferedImage GITHUB = getBufferedImage(Icons.folder, "github.png");
		public static final BufferedImage PAYPAL = getBufferedImage(Icons.folder, "paypal.png");
		public static final BufferedImage QUESTION = getBufferedImage(Icons.folder, "question.png");

		private Icons()
		{
		}

		public static final class CheckSquare
		{
			private static final String folder = path(Icons.folder, "check-square");

			public static final BufferedImage UNKNOWN = getBufferedImage(CheckSquare.folder, "unknown.png");
			public static final BufferedImage COMPLETE = getBufferedImage(CheckSquare.folder, "complete.png");
			public static final BufferedImage INCOMPLETE = getBufferedImage(CheckSquare.folder, "incomplete.png");

			private CheckSquare()
			{
			}
		}

		public static final class Chevron
		{
			private static final String folder = path(Icons.folder, "chevron");

			public static final BufferedImage DOWN = getBufferedImage(Chevron.folder, "down.png");
			public static final BufferedImage LEFT = getBufferedImage(Chevron.folder, "left.png");

			private Chevron()
			{
			}
		}

		public static final class RuneScape
		{
			private static final String folder = path(Icons.folder, "runescape");

			public static final BufferedImage INVENTORY = getBufferedImage(RuneScape.folder, "inventory.png");

			private RuneScape()
			{
			}

			public static final class EmoteClue
			{
				private static final String folder = path(RuneScape.folder, "emote-clue");

				private EmoteClue()
				{
				}

				public static final class Ribbon
				{
					private static final String folder = path(EmoteClue.folder, "ribbon");

					public static final BufferedImage ALL = getBufferedImage(Ribbon.folder, "all.png");
					public static final BufferedImage EASY = getBufferedImage(Ribbon.folder, "easy.png");
					public static final BufferedImage MEDIUM = getBufferedImage(Ribbon.folder, "medium.png");
					public static final BufferedImage HARD = getBufferedImage(Ribbon.folder, "hard.png");

					private Ribbon()
					{
					}

					public static BufferedImage get(final EmoteClueDifficulty emoteClueDifficulty)
					{
						switch (emoteClueDifficulty)
						{
							case Easy:
								return Ribbon.EASY;
							case Medium:
								return Ribbon.MEDIUM;
							case Hard:
								return Ribbon.HARD;
							default:
								throw new IllegalArgumentException();
						}
					}
				}

				public static final class Scroll
				{
					private static final String folder = path(EmoteClue.folder, "scroll");
					public static final BufferedImage EASY = getBufferedImage(Scroll.folder, "easy.png");
					public static final BufferedImage MEDIUM = getBufferedImage(Scroll.folder, "medium.png");
					public static final BufferedImage HARD = getBufferedImage(Scroll.folder, "hard.png");

					private Scroll()
					{
					}

					public static BufferedImage get(final EmoteClueDifficulty emoteClueDifficulty)
					{
						switch (emoteClueDifficulty)
						{
							case Easy:
								return Scroll.EASY;
							case Medium:
								return Scroll.MEDIUM;
							case Hard:
								return Scroll.HARD;
							default:
								throw new IllegalArgumentException();
						}
					}
				}
			}
		}

		public static final class SortType
		{
			private static final String folder = path(Icons.folder, "sort-type");

			public static final BufferedImage NAME_ASCENDING = getBufferedImage(SortType.folder, "name-ascending.png");
			public static final BufferedImage NAME_DESCENDING = getBufferedImage(SortType.folder, "name-descending.png");
			public static final BufferedImage QUANTITY_ASCENDING = getBufferedImage(SortType.folder, "quantity-ascending.png");
			public static final BufferedImage QUANTITY_DESCENDING = getBufferedImage(SortType.folder, "quantity-descending.png");

			private SortType()
			{
			}
		}
	}
}
