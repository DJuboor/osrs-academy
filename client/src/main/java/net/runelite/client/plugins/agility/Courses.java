/*
 * Copyright (c) 2018, Seth <http://github.com/sethtroll>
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

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import lombok.Getter;
import net.runelite.api.coords.WorldPoint;

/**
 * academy: this world's courses, by the region and tiles where its lap bonus is given (where the last obstacle's
 * handler in the server leaves the player). RuneLite's per-course xp totals are cut: the world multiplies xp, so the
 * session measures a lap's xp instead.
 */
enum Courses
{
	// global/skill/agility/GnomeStrongholdCourse.kt: the pipes end at x 2484 or 2487, y 3437
	GNOME(9781, new WorldPoint(2484, 3437, 0), new WorldPoint(2487, 3437, 0)),
	// global/skill/agility/BarbarianOutpostCourse.kt: the second low wall (2539, 3553) is the last flagged obstacle
	BARBARIAN(10039, new WorldPoint(2540, 3553, 0)),
	// global/skill/agility/WildernessCourse.kt: the rocks end at (2994, 3933)
	WILDERNESS(11837, new WorldPoint(2994, 3933, 0)),
	// global/skill/agility/pyramid/AgilityPyramidCourse.java: the doorway gives its xp and puts the player at the base
	PYRAMID(13356, new WorldPoint(3364, 2830, 0)),
	// region/morytania/werewolfagility/AgilityCourse.kt: the zip line's endTile
	WEREWOLF(14234, new WorldPoint(3528, 9873, 0));

	private final static Map<Integer, Courses> coursesByRegion;

	@Getter
	private final int regionId;

	@Getter
	private final WorldPoint[] courseEndWorldPoints;

	static
	{
		ImmutableMap.Builder<Integer, Courses> builder = new ImmutableMap.Builder<>();

		for (Courses course : values())
		{
			builder.put(course.regionId, course);
		}

		coursesByRegion = builder.build();
	}

	Courses(int regionId, WorldPoint... courseEndWorldPoints)
	{
		this.regionId = regionId;
		this.courseEndWorldPoints = courseEndWorldPoints;
	}

	static Courses getCourse(int regionId)
	{
		return coursesByRegion.get(regionId);
	}
}
