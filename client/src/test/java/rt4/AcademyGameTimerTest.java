package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyGameTimerTest {
	@Test
	public void showsMinutesAndSeconds() {
		assertEquals("20:00", AcademyGameTimer.text(1200));
		assertEquals("5:07", AcademyGameTimer.text(307));
		assertEquals("0:09", AcademyGameTimer.text(9));
	}

	@Test
	public void whiteThenFlashingYellowFromFiveMinutesThenFlashingRedFromOne() {
		assertEquals(AcademyGameTimer.WHITE, AcademyGameTimer.colour(301, 0));
		assertEquals(AcademyGameTimer.WHITE, AcademyGameTimer.colour(301, 500));
		assertEquals(AcademyGameTimer.YELLOW, AcademyGameTimer.colour(300, 0));
		assertEquals(AcademyGameTimer.WHITE, AcademyGameTimer.colour(300, 500));
		assertEquals(AcademyGameTimer.YELLOW, AcademyGameTimer.colour(61, 1000));
		assertEquals(AcademyGameTimer.RED, AcademyGameTimer.colour(60, 0));
		assertEquals(AcademyGameTimer.WHITE, AcademyGameTimer.colour(60, 700));
	}
}
