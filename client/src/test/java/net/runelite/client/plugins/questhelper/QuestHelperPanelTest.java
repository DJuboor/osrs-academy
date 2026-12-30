package net.runelite.client.plugins.questhelper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.List;
import java.util.Map;
import org.junit.Test;

public class QuestHelperPanelTest {
	@SuppressWarnings("unchecked")
	private static Map<String, Object> item(String json) {
		return new com.google.gson.Gson().fromJson(json, Map.class);
	}

	@Test
	public void itemStatusIsTheWorldsElseWorkedOutFromTheCounts() {
		assertEquals("bank", QuestOverviewPanel.status(item("{\"item\": \"Bucket\", \"need\": 1, \"have\": 0, \"bank\": 1, \"status\": \"bank\"}")));
		assertEquals("carried", QuestOverviewPanel.status(item("{\"item\": \"Bucket\", \"need\": 2, \"have\": 2, \"bank\": 0}")));
		assertEquals("bank", QuestOverviewPanel.status(item("{\"item\": \"Bucket\", \"need\": 2, \"have\": 1, \"bank\": 1}")));
		assertEquals("missing", QuestOverviewPanel.status(item("{\"item\": \"Bucket\", \"need\": 2, \"have\": 0, \"bank\": 1}")));
	}

	@Test
	public void itemRowReadsAsQuestHelpers() {
		assertEquals("Bucket", QuestOverviewPanel.itemText(item("{\"item\": \"Bucket\", \"need\": 1}")));
		assertEquals("3 x Iron bar or Steel bar (worn)", QuestOverviewPanel.itemText(item("{\"item\": \"Iron bar\", \"need\": 3, \"or\": [\"Steel bar\"], \"worn\": true}")));
	}

	@Test
	@SuppressWarnings("unchecked")
	public void questListIsFilteredSearchedAndGroupedAsOrdered() {
		List<Map<String, Object>> quests = (List<Map<String, Object>>) item("{\"quests\": ["
			+ "{\"quest\": \"The Dig Site\", \"state\": \"done\", \"implemented\": true, \"helper\": \"verified\"},"
			+ "{\"quest\": \"Dragon Slayer\", \"state\": \"in progress\", \"implemented\": true, \"helper\": \"unverified\"},"
			+ "{\"quest\": \"Desert Treasure\", \"state\": \"not started\", \"implemented\": true},"
			+ "{\"quest\": \"Myths of the White Lands\", \"state\": \"not started\", \"implemented\": false}]}").get("quests");
		QuestHelperConfig.QuestFilter all = QuestHelperConfig.QuestFilter.SHOW_ALL;
		// A - Z under one header, completed quests hidden unless shown, "The" ignored in the order
		assertEquals("{Quests=[Desert Treasure, Dragon Slayer, Myths of the White Lands]}",
			names(QuestHelperPanel.sections(quests, "", all, QuestHelperConfig.QuestOrdering.A_TO_Z, false)));
		assertEquals("{Quests=[Desert Treasure, The Dig Site, Dragon Slayer, Myths of the White Lands]}",
			names(QuestHelperPanel.sections(quests, "", all, QuestHelperConfig.QuestOrdering.A_TO_Z, true)));
		assertEquals("{In progress=[Dragon Slayer], Completed=[The Dig Site]}",
			names(QuestHelperPanel.sections(quests, "", QuestHelperConfig.QuestFilter.WITH_GUIDE, QuestHelperConfig.QuestOrdering.BY_STATE, true)));
		assertEquals("{Quests=[Desert Treasure]}",
			names(QuestHelperPanel.sections(quests, "  treasure DES ", QuestHelperConfig.QuestFilter.IMPLEMENTED, QuestHelperConfig.QuestOrdering.Z_TO_A, false)));
	}

	@Test
	@SuppressWarnings("unchecked")
	public void aQuestInPartsStandsAtItsOwnPlaceInPlayOrder() {
		List<Map<String, Object>> quests = (List<Map<String, Object>>) item("{\"quests\": ["
			+ "{\"quest\": \"Rune Mysteries\", \"state\": \"not started\"},"
			+ "{\"quest\": \"RFD: Mountain Dwarf\", \"of\": \"Recipe for Disaster\", \"n\": 2, \"state\": \"in progress\"},"
			+ "{\"quest\": \"RFD: Another Cook's Quest\", \"of\": \"Recipe for Disaster\", \"n\": 1, \"state\": \"done\"},"
			+ "{\"quest\": \"Priest in Peril\", \"state\": \"not started\"}]}").get("quests");
		QuestHelperConfig.QuestFilter all = QuestHelperConfig.QuestFilter.SHOW_ALL;
		assertEquals("{Quests=[Priest in Peril, RFD: Another Cook's Quest, RFD: Mountain Dwarf, Rune Mysteries]}",
			names(QuestHelperPanel.sections(quests, "", all, QuestHelperConfig.QuestOrdering.A_TO_Z, true)));
		assertEquals("{Quests=[Rune Mysteries, RFD: Another Cook's Quest, RFD: Mountain Dwarf, Priest in Peril]}",
			names(QuestHelperPanel.sections(quests, "", all, QuestHelperConfig.QuestOrdering.Z_TO_A, true)));
		assertEquals("{Quests=[RFD: Mountain Dwarf]}",
			names(QuestHelperPanel.sections(quests, "recipe disaster dwarf", all, QuestHelperConfig.QuestOrdering.A_TO_Z, true)));
	}

	@Test
	public void aQuestThatOnlyHasToBeStartedSaysSo() {
		List<QuestOverviewPanel.Row> rows = QuestOverviewPanel.general(item("{\"quests\": ["
			+ "{\"quest\": \"Lost City\", \"state\": \"in progress\"},"
			+ "{\"quest\": \"Legend's Quest\", \"state\": \"in progress\", \"need\": \"started\", \"ok\": true}]}"));
		assertEquals("Finished Lost City", rows.get(0).text);
		assertEquals(QuestOverviewPanel.FAIL, rows.get(0).colour);
		assertEquals("Started Legend's Quest", rows.get(1).text);
		assertEquals(QuestOverviewPanel.PASS, rows.get(1).colour);
	}

	@Test
	public void stepSectionsAreTheCurrentStepThenTheStepsToCome() {
		List<QuestOverviewPanel.Section> s = QuestOverviewPanel.sections(item("{\"state\": \"in progress\", "
			+ "\"step\": {\"text\": \"Search the crate.\", \"n\": 7, \"of\": 26, \"dialogue\": [\"Yes.\"], \"items\": [{\"item\": \"Rope\", \"need\": 1}],"
			+ " \"next\": {\"leg\": 1, \"of\": 2, \"text\": \"Climb down the ladder.\"}},"
			+ "\"remaining\": [\"Open the gate. @ Gate 2513,9580,0\", \"Talk to Golrie.\"]}"));
		assertEquals(2, s.size());
		assertEquals("Step 7 of 26", s.get(0).title);
		assertEquals(0, s.get(0).current);
		assertEquals("Search the crate.\n\nOn the way (1 of 2): Climb down the ladder.\n\nChat options:\n- Yes.", s.get(0).rows.get(0));
		assertEquals(1, s.get(0).items.size());
		assertEquals("Later steps", s.get(1).title);
		assertEquals(List.of("Open the gate.", "Talk to Golrie."), s.get(1).rows);
		assertEquals(-1, s.get(1).current);

		// a finished quest's journal is the whole quest's log: the panel says it is done, not the log
		List<QuestOverviewPanel.Section> done = QuestOverviewPanel.sections(item("{\"state\": \"done\", "
			+ "\"journal\": \"I spoke to the cook.\\nI gave him an egg, milk and flour.\\nQUEST COMPLETE!\", \"remaining\": []}"));
		assertEquals(1, done.size());
		assertEquals("Quest complete", done.get(0).title);
		assertEquals(List.of("You have completed this quest."), done.get(0).rows);
	}

	private static String names(Map<String, List<Map<String, Object>>> sections) {
		StringBuilder s = new StringBuilder("{");
		sections.forEach((k, v) -> {
			if (s.length() > 1) {
				s.append(", ");
			}
			s.append(k).append("=[");
			for (int i = 0; i < v.size(); i++) {
				s.append(i > 0 ? ", " : "").append(v.get(i).get("quest"));
			}
			s.append("]");
		});
		return s.append("}").toString();
	}

	@Test
	public void walkingDoesNotRedrawThePanelANewStepDoes() {
		String step = "{\"state\": \"in progress\", \"step\": {\"text\": \"Talk to Romeo.\", \"n\": 1, \"of\": 9, \"distance\": %d,"
			+ " \"target\": {\"kind\": \"npc\", \"x\": 3211, \"y\": 3424, \"z\": 0},"
			+ " \"next\": {\"leg\": 1, \"of\": 2, \"text\": \"%s\", \"distance\": %d}}}";
		Object far = QuestOverviewPanel.shownPart(item(String.format(step, 40, "Walk to Varrock.", 30)));
		assertEquals("the distances change as the player walks; nothing shown does",
			far.toString(), QuestOverviewPanel.shownPart(item(String.format(step, 12, "Walk to Varrock.", 2))).toString());
		assertNotEquals(far.toString(), QuestOverviewPanel.shownPart(item(String.format(step, 12, "Enter the square.", 2))).toString());
	}

	@Test
	public void safeTilesComeFromTheStep() {
		Map<String, Object> step = item("{\"safe_tiles\": [{\"x\": 2476, \"y\": 9678, \"z\": 0}, {\"x\": 2475, \"y\": 9678}]}");
		assertEquals(List.of(new net.runelite.api.coords.WorldPoint(2476, 9678, 0), new net.runelite.api.coords.WorldPoint(2475, 9678, 0)),
			QuestHelperPlugin.safeTiles(step));
		assertEquals(0, QuestHelperPlugin.safeTiles(item("{}")).size());
		assertEquals(0, QuestHelperPlugin.safeTiles(null).size());
	}

	@Test
	public void notesAreTheGuidesNotesWithoutItsAuthoringDifferences() {
		assertEquals("No levels or quests.", QuestOverviewPanel.notes(item("{\"requirements\": {\"notes\": \"No levels or quests.\"},"
			+ " \"differences\": \"The 2009 wiki says the bucket is in the castle cellar; this guide cannot see that.\"}")));
		assertEquals("", QuestOverviewPanel.notes(item("{\"differences\": \"The 2009 wiki says...\"}")));
	}

	@Test
	public void listOpensOnPlayableQuests() {
		assertEquals(QuestHelperConfig.QuestFilter.IMPLEMENTED, new QuestHelperConfig() {}.filterListBy());
	}
}
