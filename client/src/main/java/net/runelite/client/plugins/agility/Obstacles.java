/*
 * Copyright (c) 2018, SomeoneWithAnInternetConnection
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
package net.runelite.client.plugins.agility;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Multimap;
import java.util.Set;

/**
 * academy: RuneLite's obstacle tables with this world's loc ids, read from the course handlers in the server
 * (server/src/main/content/...). Courses 530 doesn't have (rooftops, Ape Atoll, Penguin, Dorgesh-Kaan, Prifddinas,
 * Shayzien, Colossal Wyrm, Sepulchre, Meiyerditch) and the Prifddinas portals and pyramid traps are cut.
 */
class Obstacles
{
	static final Set<Integer> OBSTACLE_IDS = ImmutableSet.of(
		// Gnome: global/skill/agility/GnomeStrongholdCourse.kt (log, nets, tree, rope, trees down, pipes)
		2295, 2285, 35970, 2312, 2314, 2315, 2286, 154, 4058,
		// Barbarian: global/skill/agility/BarbarianOutpostCourse.kt (rope swing, log, net, ledge, low walls)
		2282, 2294, 20211, 2302, 1948,
		// Wilderness: global/skill/agility/WildernessCourse.kt (pipe, rope swing, stepping stones, log, rocks)
		2288, 2283, 37704, 2297, 2328,
		// Pyramid: global/skill/agility/pyramid/AgilityPyramidCourse.java
		16535, 16536, 10865, 10860, 10886, 10887, 10888, 10889, 10867, 10868, 10882, 10883, 10884, 10885,
		10861, 10862, 10863, 10864, 10857, 10858, 10851, 10859, 10855, 10856,
		// Brimhaven arena: global/skill/agility/brimhaven/BrimhavenCourse.java
		3566, 3578, 3565, 3553, 3557, 3570, 3571, 3572, 3559, 3561, 3564, 3551, 3583,
		// Werewolf: region/morytania/werewolfagility/AgilityCourse.kt (stepping stone, hurdles, pipe, slope, zip line)
		35996, 5133, 5134, 5135, 5152, 5136, 5139, 5140, 5141
	);

	static final Multimap<Integer, AgilityShortcut> SHORTCUT_OBSTACLE_IDS;

	static
	{
		final ImmutableMultimap.Builder<Integer, AgilityShortcut> builder = ImmutableMultimap.builder();
		for (final AgilityShortcut item : AgilityShortcut.values())
		{
			for (int obstacle : item.getObstacleIds())
			{
				builder.put(obstacle, item);
			}
		}
		SHORTCUT_OBSTACLE_IDS = builder.build();
	}
}
