/*
 * Copyright (c) 2018, Lotto <https://github.com/devLotto>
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
package net.runelite.client.plugins.cluescrolls.clues;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.List;
import lombok.Getter;
import net.runelite.api.NPC;
import net.runelite.api.coords.WorldPoint;
import static net.runelite.client.plugins.cluescrolls.ClueScrollOverlay.TITLED_CONTENT_COLOR;
import net.runelite.client.plugins.cluescrolls.ClueScrollPlugin;
import static net.runelite.client.plugins.cluescrolls.ClueScrollWorldOverlay.IMAGE_Z_OFFSET;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * academy: RuneLite's AnagramClue with this world's anagrams (the server's TextClues): its clue ids, the person and
 * their spawn tile, and the challenge scroll the person hands over with its answer. The area is RuneLite's where it
 * has the anagram.
 */
@Getter
public class AnagramClue extends ClueScroll implements NpcClueScroll, LocationClueScroll
{
	public static final List<AnagramClue> CLUES = List.of(
		new AnagramClue(3542, "A Bas", "Saba", new WorldPoint(2269, 4758, 0), "Cave on the way to Death Plateau"),
		new AnagramClue(3544, "Ace Match Elm", "Cam the Camel", new WorldPoint(3296, 3227, 0), "North of the glider in Al Kharid"),
		new AnagramClue(3546, "Aha Jar", "Jaraah", new WorldPoint(3362, 3276, 0), "Duel Arena hospital"),
		new AnagramClue(3548, "A Zen She", "Zenesha", new WorldPoint(2660, 3291, 0), "East Ardougne market"),
		new AnagramClue(3550, "Arc O Line", "Caroline", new WorldPoint(2716, 3303, 0), "North Witchaven next to the row boat", 2842, "11"),
		new AnagramClue(3552, "Are Col", "Oracle", new WorldPoint(3010, 3502, 0), "Ice Mountain West of Edgeville", 2844, "48"),
		new AnagramClue(3554, "Bail Trims", "Brimstail", new WorldPoint(2409, 9817, 0), "West of Stronghold Slayer Cave", 2846, "6859"),
		new AnagramClue(3556, "By Look", "Bolkoy", new WorldPoint(2526, 3160, 1), "Tree Gnome Village general store", 7269, "13"),
		new AnagramClue(3558, "C on game hoc", "Gnome Coach", new WorldPoint(2406, 3498, 0), "Gnome Ball course", 7271, "6"),
		new AnagramClue(3560, "Dt Run B", "Brundt the Chieftain", new WorldPoint(2658, 3673, 0), "Rellekka, main hall", 2854, "4"),
		new AnagramClue(3562, "El Ow", "Lowe", new WorldPoint(3232, 3423, 0), "Varrock archery store"),
		new AnagramClue(3564, "Err Cure It", "Recruiter", new WorldPoint(2542, 3306, 0), "East Ardougne, by the gate to West Ardougne", 2850, "20"),
		new AnagramClue(3566, "Goblin Kern", "King Bolren", new WorldPoint(2542, 3169, 0), "Tree Gnome Village"),
		new AnagramClue(3568, "Gulag Run", "Uglug Nar", new WorldPoint(2442, 3049, 0), "Gu'Tanoth market"),
		new AnagramClue(3570, "Halt Us", "Luthas", new WorldPoint(2939, 3156, 0), "Banana plantation, Karamja"),
		new AnagramClue(3572, "I Eat Its Chart Hints Do U", "Shiratti the Custodian", new WorldPoint(3428, 2928, 0), "Nardah"),
		new AnagramClue(3573, "Land Doomd", "Odd Old Man", new WorldPoint(3361, 3505, 0), "North-west of the limestone quarry, east of Varrock"),
		new AnagramClue(3574, "Lark In Dog", "King Roald", new WorldPoint(3220, 3471, 0), "Ground floor of Varrock castle"),
		new AnagramClue(3579, "Or Zinc Fumes Ward", "Wizard Frumscone", new WorldPoint(2590, 9488, 0), "Wizards' Guild basement, Yanille"),
		new AnagramClue(3580, "Peaty Pert", "Party Pete", new WorldPoint(3052, 3373, 0), "Falador Party Room"),
		new AnagramClue(3582, "Profs Lose Wrong Pie", "Professor Onglewip", new WorldPoint(3115, 3160, 0), "Wizards' Tower"),
		new AnagramClue(3584, "R Ak Mi", "Karim", new WorldPoint(3272, 3182, 0), "Al Kharid Kebab shop", 2852, "5"),
		new AnagramClue(3586, "Sequin Dirge", "Queen Sigrid", new WorldPoint(2612, 3875, 1), "Etceteria castle"),
		new AnagramClue(3588, "Snah", "Hans", new WorldPoint(3221, 3218, 0), "Lumbridge Castle courtyard")
	);

	private final int itemId;
	private final String text;
	private final String npc;
	private final WorldPoint location;
	private final String area;
	/** The challenge scroll with the person's question, or -1. */
	private final int challengeId;
	private final String answer;

	private AnagramClue(int itemId, String text, String npc, WorldPoint location, String area)
	{
		this(itemId, text, npc, location, area, -1, null);
	}

	private AnagramClue(int itemId, String text, String npc, WorldPoint location, String area, int challengeId, String answer)
	{
		this.itemId = itemId;
		this.text = text;
		this.npc = npc;
		this.location = location;
		this.area = area;
		this.challengeId = challengeId;
		this.answer = answer;
	}

	@Override
	public WorldPoint getLocation(ClueScrollPlugin plugin)
	{
		return location;
	}

	@Override
	public String[] getNpcs(ClueScrollPlugin plugin)
	{
		return new String[]{npc};
	}

	@Override
	public void makeOverlayHint(PanelComponent panelComponent, ClueScrollPlugin plugin)
	{
		panelComponent.getChildren().add(TitleComponent.builder().text("Anagram Clue").build());
		panelComponent.getChildren().add(LineComponent.builder().left("NPC:").build());
		panelComponent.getChildren().add(LineComponent.builder()
			.left(npc)
			.leftColor(TITLED_CONTENT_COLOR)
			.build());

		panelComponent.getChildren().add(LineComponent.builder().left("Location:").build());
		panelComponent.getChildren().add(LineComponent.builder()
			.left(area)
			.leftColor(TITLED_CONTENT_COLOR)
			.build());

		if (answer != null)
		{
			panelComponent.getChildren().add(LineComponent.builder().left("Answer:").build());
			panelComponent.getChildren().add(LineComponent.builder()
				.left(answer)
				.leftColor(TITLED_CONTENT_COLOR)
				.build());
		}

		renderOverlayNote(panelComponent, plugin);
	}

	@Override
	public void makeWorldOverlayHint(Graphics2D graphics, ClueScrollPlugin plugin)
	{
		if (!location.isInScene(plugin.getClient()))
		{
			return;
		}

		// Mark NPC
		for (NPC npc : plugin.getNpcsToMark())
		{
			OverlayUtil.renderActorOverlayImage(graphics, npc, plugin.getClueScrollImage(), Color.ORANGE, IMAGE_Z_OFFSET);
		}
	}

	/** By its scroll, or by the challenge scroll its person hands over. */
	public static AnagramClue forItemId(int itemId)
	{
		for (AnagramClue clue : CLUES)
		{
			if (clue.itemId == itemId || clue.challengeId != -1 && clue.challengeId == itemId)
			{
				return clue;
			}
		}

		return null;
	}
}
