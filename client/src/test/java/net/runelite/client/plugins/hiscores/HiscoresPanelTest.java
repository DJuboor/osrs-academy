package net.runelite.client.plugins.hiscores;

import static org.junit.Assert.assertEquals;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class HiscoresPanelTest {
	// the world sends a page's skills by skill id (platform.live.Academy.SKILLS: Runecrafting as the client's "Runecraft"), Overall first
	private static final String[] WORLD = {"Overall", "Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Cooking",
		"Woodcutting", "Fletching", "Fishing", "Firemaking", "Crafting", "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer",
		"Farming", "Runecraft", "Hunter", "Construction", "Summoning", "Dungeoneering"};

	private static HiscoresProfile page(String... names) {
		HiscoresProfile p = new HiscoresProfile();
		p.name = "hero";
		p.combat = 3;
		p.skills = new ArrayList<>();
		for (String n : names) {
			HiscoresProfile.Skill s = new HiscoresProfile.Skill();
			s.skill = n;
			s.level = 1;
			p.skills.add(s);
		}
		return p;
	}

	private static List<String> drawn(HiscoresProfile p) {
		List<String> asked = new ArrayList<>();
		HiscoresPanel panel = new HiscoresPanel(n -> { }, name -> {
			asked.add(name);
			return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		});
		panel.show(p, null);
		return asked;
	}

	@Test
	public void theSkillsAreLaidOutRowByRowAsTheSkillsTab() {
		assertEquals(Arrays.asList(
			"Attack", "Hitpoints", "Mining",
			"Strength", "Agility", "Smithing",
			"Defence", "Herblore", "Fishing",
			"Ranged", "Thieving", "Cooking",
			"Prayer", "Crafting", "Firemaking",
			"Magic", "Fletching", "Woodcutting",
			"Runecraft", "Slayer", "Farming",
			"Construction", "Hunter", "Summoning",
			"Dungeoneering", "Combat", "Overall"), drawn(page(WORLD)));
	}

	@Test
	public void runecraftingByEitherNameTakesItsPlaceInTheTab() {
		assertEquals(Arrays.asList("Runecrafting", "Slayer", "Combat", "Overall"), drawn(page("Slayer", "Overall", "Runecrafting")));
	}

	@Test
	public void aSkillTheTabDoesNotNameComesAfterTheOthers() {
		assertEquals(Arrays.asList("Attack", "Mining", "Defence", "Sailing", "Combat", "Overall"),
			drawn(page("Sailing", "Defence", "Overall", "Mining", "Attack")));
	}
}
