/*
 * Copyright (c) 2018, Yoav Ram <https://github.com/yoyo421>
 * Copyright (c) 2018, Infinitay <https://github.com/Infinitay>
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
package net.runelite.client.plugins.fairyring;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.Getter;

/**
 * academy: the codes that take you somewhere in this world (the server's FairyRingInterface.FairyRing with a tile),
 * with the world's own names for them, as its travel log writes them. RuneLite's OSRS names and tags are kept as tags,
 * so a search for either finds the ring. Codes the world dials to nowhere (BJR, BLQ, AIP, AIS, AKP and the rest) are
 * left out: the dials show "Invalid location" for them, as RuneLite's do.
 */
public enum FairyRing
{
	// A
	AIQ("Asgarnia: Mudskipper Point", "Mudskipper Point"),
	AIR("Islands: South of Witchaven", "(Island) South-east of Ardougne"),
	AJQ("Dungeons: Dark cave south of Dorgesh-Kaann", "Cave south of Dorgesh-Kaan"),
	AJR("Kandarin: Slayer cave south-east of Rellekka", "Slayer cave"),
	AJS("Islands: Penguins near Miscellania", "Penguins near Miscellania"),
	AKQ("Kandarin: Piscatoris Hunter area", "Piscatoris Hunter area"),
	AKS("Feldip Hills: Jungle Hunter area", "Feldip Hunter area"),
	ALQ("Morytania: Haunted Woods east of Canifis", "Haunted Woods east of Canifis"),
	ALR("Other realms: Abyssal Area", "Abyssal Area"),
	ALS("Kandarin: McGrubor's Wood", "McGrubor's Wood"),

	// B
	BIP("Islands: River Salve", "(Island) South-west of Mort Myre"),
	BIQ("Kharidian Desert: Near Kalphite hive", "Kalphite Hive"),
	BIS("Kandarin: Ardougne Zoo unicorns", "Ardougne Zoo - Unicorns"),
	BKP("Feldip Hills: South of Castle Wars", "South of Castle Wars"),
	BKQ("Other realms: Enchanted Valley", "Enchanted Valley"),
	BKR("Morytania: Mort Myre, south of Canifis", "Mort Myre Swamp, south of Canifis"),
	BLP("Dungeons: TzHaar area", "TzHaar area"),
	BLR("Kandarin: Legends' Guild", "Legends' Guild"),

	// C
	CIP("Islands: Miscellania", "(Island) Miscellania"),
	CIQ("Kandarin: North-west of Yanille", "North-west of Yanille"),
	CJR("Kandarin: Sinclair Mansion", "Sinclair Mansion falo bard"),
	CKP("Other realms: Cosmic Entity's plane", "Cosmic entity's plane"),
	CKR("Karamja: South of Tai Bwo Wannai Village", "South of Tai Bwo Wannai Village"),
	CKS("Morytania: Canifis", "Canifis"),
	CLP("Islands: South of Draynor Village", "(Island) South of Draynor Village"),
	CLS("Islands: Jungle spiders near Yanille", "(Island) Hazelmere's home"),

	// D
	DIR("Other realms: Goraks' Plane", "Gorak's Plane"),
	DIS("Misthalin: Wizards' Tower", "Wizards' Tower"),
	DJP("Kandarin: Tower of Life", "Tower of Life"),
	DJR("Kandarin: Sinclair Mansion (west)", ""),
	DKP("Karamja: South of Musa Point", "South of Musa Point"),
	DKR("Misthalin: Edgeville", "Edgeville, Grand Exchange"),
	DKS("Kandarin: Snowy Hunter area", "Polar Hunter area"),
	DLQ("Kharidian Desert: North of Nardah", "North of Nardah"),
	DLR("Islands: Poison Waste south of Isafdar", "(Island) Poison Waste south of Isafdar");

	private static final Map<String, FairyRing> BY_CODE = Arrays.stream(FairyRing.values())
		.collect(Collectors.toUnmodifiableMap(v -> v.name(), v -> v));

	@Getter
	private final String destination;

	@Getter
	private final String tags;

	FairyRing(String destination, String tags)
	{
		this.destination = destination;
		this.tags = tags.toLowerCase() + " " + destination.toLowerCase();
	}

	@Nullable
	public static FairyRing forCode(String code)
	{
		return BY_CODE.get(code);
	}
}
