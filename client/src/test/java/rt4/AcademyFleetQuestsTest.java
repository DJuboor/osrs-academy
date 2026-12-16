package rt4;

import static org.junit.Assert.assertEquals;

import com.google.gson.Gson;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;

/** The Fleet view's Quests: the world's answer read, sorted, each quest's colour and each character's state. */
public class AcademyFleetQuestsTest {
	/** zander and woody_alt: Cook's Assistant both finished, Demon Slayer woody_alt on it, Rune Mysteries nobody. */
	private static final String ANSWER = "{\"world\":\"express\","
		+ "\"characters\":[{\"character\":\"zander@express\",\"name\":\"zander\",\"live\":true,\"points\":1},"
		+ "{\"character\":\"woody_alt@express\",\"name\":\"woody_alt\",\"live\":false,\"points\":1}],"
		+ "\"quests\":[{\"quest\":\"Cook's Assistant\",\"done\":2,\"started\":0,\"stages\":[100,100]},"
		+ "{\"quest\":\"Demon Slayer\",\"done\":0,\"started\":1,\"stages\":[0,2]},"
		+ "{\"quest\":\"Rune Mysteries\",\"done\":0,\"started\":0,\"stages\":[0,0]}]}";

	private static AcademyFleetQuests.Journal journal() {
		return new Gson().fromJson(ANSWER, AcademyFleetQuests.Journal.class);
	}

	private static List<String> names(List<AcademyFleetQuests.Quest> qs) {
		return qs.stream().map(q -> q.quest).collect(Collectors.toList());
	}

	@Test
	public void sortsByHowManyFinishedOrByName() {
		AcademyFleetQuests.Journal j = journal();
		assertEquals(List.of("Cook's Assistant", "Demon Slayer", "Rune Mysteries"), names(AcademyFleetQuests.sorted(j, AcademyFleetQuests.DONE)));
		assertEquals("fewest finished first, then the most under way", List.of("Demon Slayer", "Rune Mysteries", "Cook's Assistant"),
			names(AcademyFleetQuests.sorted(j, AcademyFleetQuests.FEWEST)));
		assertEquals(List.of("Cook's Assistant", "Demon Slayer", "Rune Mysteries"), names(AcademyFleetQuests.sorted(j, AcademyFleetQuests.NAME)));
	}

	@Test
	public void aQuestIsGreenWhenAllFinishedYellowWhenAnyBegunRedWhenNone() {
		List<AcademyFleetQuests.Quest> qs = journal().quests;
		assertEquals(AcademyFleetQuests.GREEN, AcademyFleetQuests.colour(qs.get(0), 2));
		assertEquals(AcademyFleetQuests.YELLOW, AcademyFleetQuests.colour(qs.get(1), 2));
		assertEquals(AcademyFleetQuests.RED, AcademyFleetQuests.colour(qs.get(2), 2));
		assertEquals("2/2", AcademyFleetQuests.count(qs.get(0), 2));
	}

	@Test
	public void eachCharacterIsFinishedOnItOrNotStarted() {
		assertEquals("Finished", AcademyFleetQuests.state(100));
		assertEquals("Stage 2", AcademyFleetQuests.state(2));
		assertEquals("Not started", AcademyFleetQuests.state(0));
		assertEquals(AcademyFleetQuests.GREEN, AcademyFleetQuests.stageColour(100));
		assertEquals(AcademyFleetQuests.YELLOW, AcademyFleetQuests.stageColour(2));
		assertEquals(AcademyFleetQuests.RED, AcademyFleetQuests.stageColour(0));
	}
}
