package net.runelite.client.plugins.fishing;

import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class FishingSessionTest
{
	@Test
	public void rateStartsAfterTheWholeFirstBatch()
	{
		FishingSession s = new FishingSession();
		Instant t = Instant.EPOCH;
		s.caught(0, t);
		s.caught(5, t.plusSeconds(1));
		assertEquals(0, s.getFishPerHour(t.plusMillis(1001)));
		s.caught(3, t.plusMillis(2200));
		assertEquals(9000, s.getFishPerHour(t.plusMillis(2200)));
	}
}
