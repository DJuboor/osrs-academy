package net.runelite.client.plugins.cooking;

import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** academy: the Cooked line's rate is the food after the first over the time since it, as the fishing counter's. */
public class CookingSessionTest
{
	@Test
	public void oneCookHasNoRateYet()
	{
		CookingSession s = new CookingSession();
		Instant t = Instant.parse("2026-12-20T12:00:00Z");
		s.increaseCookAmount(t);
		assertEquals("one cook a moment ago was millions an hour", 0, s.perHour(t.plusMillis(600)));
	}

	@Test
	public void aCookEveryTwoTicksIsThreeThousandAnHour()
	{
		CookingSession s = new CookingSession();
		Instant t = Instant.parse("2026-12-20T12:00:00Z");
		for (int i = 0; i < 28; i++)
		{
			s.increaseCookAmount(t.plusMillis(1200L * i));
		}
		assertEquals(3000, s.perHour(t.plusMillis(1200L * 27)));
	}
	@Test
	public void rateStartsAfterTheWholeFirstBatch()
	{
		CookingSession s = new CookingSession();
		Instant t = Instant.EPOCH;
		s.cooked(0, t);
		s.cooked(5, t.plusSeconds(1));
		assertEquals(0, s.perHour(t.plusMillis(1001)));
		s.cooked(3, t.plusMillis(2200));
		assertEquals(9000, s.perHour(t.plusMillis(2200)));
	}
}
