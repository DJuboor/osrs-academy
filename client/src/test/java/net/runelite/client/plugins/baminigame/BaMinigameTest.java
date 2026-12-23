package net.runelite.client.plugins.baminigame;

import java.awt.Color;
import java.time.Instant;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;
import static org.junit.Assert.*;

public class BaMinigameTest
{
	private static final BaMinigameConfig DEFAULTS = new BaMinigameConfig()
	{
	};

	/** The numbers of the server's BarbarianAssaultTest: a collector in wave 3, five red and two omega eggs loaded. */
	@Test
	public void theServersVarpsAreReadAsItPacksThem()
	{
		int state = 3 | 2 << 4 | 5 << 6 | 2 << 15;
		assertEquals(3, BaIds.wave(state));
		assertEquals(Role.COLLECTOR, BaIds.role(state));
		assertEquals(5, BaIds.launcherEggs(state, CollectorEgg.RED.getSlot()));
		assertEquals(0, BaIds.launcherEggs(state, CollectorEgg.GREEN.getSlot()));
		assertEquals(0, BaIds.launcherEggs(state, CollectorEgg.BLUE.getSlot()));
		assertEquals(2, BaIds.launcherEggs(state, CollectorEgg.OMEGA.getSlot()));
		int score = 9 | 1 << 7 | 504 << 14;
		assertEquals(8, BaIds.eggs(score));
		assertEquals(504, BaIds.hpHealed(score));
		int first = 1000 | 1001 << 13, second = 1002 | 1003 << 13;
		for (Role role : Role.values())
		{
			assertEquals(1000 + role.ordinal(), BaIds.points(first, second, role));
		}
		int breakdown = 2 | 6 << 5 | 1 << 10 | 28 << 15 | 3 << 20;
		int[] signed = {-2, -6, 1, 28, -3};
		for (int i = 0; i < signed.length; i++)
		{
			assertEquals(signed[i], BaIds.breakdown(breakdown, i));
		}
	}

	@Test
	public void aRoleIsDoneWhenItsOwnPenanceAreDead()
	{
		int fighters = 1 << 18, rangers = 1 << 19, healers = 1 << 20, runners = 1 << 21;
		assertFalse(BaMinigamePlugin.isRoleComplete(Role.ATTACKER, fighters | healers | runners));
		assertTrue(BaMinigamePlugin.isRoleComplete(Role.ATTACKER, fighters | rangers));
		assertTrue(BaMinigamePlugin.isRoleComplete(Role.COLLECTOR, fighters | rangers));
		assertFalse(BaMinigamePlugin.isRoleComplete(Role.HEALER, runners));
		assertTrue(BaMinigamePlugin.isRoleComplete(Role.HEALER, healers));
		assertTrue(BaMinigamePlugin.isRoleComplete(Role.DEFENDER, runners));
	}

	@Test
	public void aTeammatesRoleIsFoundByTheirIndex()
	{
		int team = 7 | 1 << 11 | (2047 | 3 << 11) << 13; // the server's BarbarianAssaultTest holds this very number
		assertEquals(Role.DEFENDER, BaIds.teamRole(team, 7));
		assertEquals(Role.HEALER, BaIds.teamRole(team, 2047));
		assertNull(BaIds.teamRole(team, 8));
		assertNull(BaIds.teamRole(7, 0)); // an empty place is nobody
	}

	@Test
	public void aCallStandsForItsItem()
	{
		assertEquals(BaIds.STEEL_ARROW, Role.ATTACKER.getListenItemId("Aggressive/Steel/Earth"));
		assertEquals(BaIds.CRACKERS, Role.DEFENDER.getListenItemId("Crackers"));
		assertEquals(BaIds.POISON_MEAT, Role.HEALER.getListenItemId("Poison meat"));
		assertEquals(-1, Role.HEALER.getListenItemId(""));
		assertTrue(BaMinigamePlugin.isCalledEgg("Red egg", "Red eggs"));
		assertFalse(BaMinigamePlugin.isCalledEgg("Blue egg", "Red eggs"));
		assertFalse(BaMinigamePlugin.isCalledEgg("Red egg", ""));
	}

	@Test
	public void theCallTimerCountsThirtySecondsFromTheLastChange()
	{
		Instant start = Instant.ofEpochSecond(1000);
		Timer timer = new Timer(start);
		assertEquals(30, timer.getTimeUntilCallChange(start));
		assertEquals(1, timer.getTimeUntilCallChange(start.plusSeconds(29)));
		assertEquals(30, timer.getTimeUntilCallChange(start.plusSeconds(30)));
		timer.setCallTime(start.plusSeconds(32)); // a slow world's change came late
		assertEquals(20, timer.getTimeUntilCallChange(start.plusSeconds(42)));
		for (int i = 0; i < 100; i++)
		{
			timer.onGameTick();
		}
		assertEquals("1:00.0", timer.getWaveTimeFormatted(start, TimeUnits.TICKS));
		assertEquals("1:05", timer.getWaveTimeFormatted(start.plusMillis(65400), TimeUnits.SECONDS));
		assertEquals("1:05.4", timer.getWaveTimeFormatted(start.plusMillis(65400), TimeUnits.TENTHS_OF_SECOND));
		assertEquals("01:01", timer.getRoundTimeFormatted(start.plusSeconds(3661), TimeUnits.SECONDS));
	}

	private static Wave won(int number, Role role, int... points)
	{
		Role[] team = {Role.HEALER, Role.ATTACKER, null, null, null};
		Wave wave = new Wave(number, role, team);
		System.arraycopy(points, 0, wave.getRolesPoints(), 0, 4);
		wave.getAmounts()[2] = 10;
		wave.getPoints()[2] = 2;
		return wave;
	}

	@Test
	public void aRoundAddsUpToTheQueen()
	{
		Round round = new Round(9, new Timer(Instant.EPOCH));
		assertEquals(9, round.getNextWave());
		round.addWave(won(9, Role.ATTACKER, 20, 21, 22, 23), RolePointsTrackingMode.MINE);
		assertEquals(10, round.getNextWave());
		assertFalse(round.isComplete());
		round.addWave(won(10, Role.ATTACKER, 80, 80, 80, 80), RolePointsTrackingMode.MINE);
		assertTrue(round.isComplete());
		assertEquals("Attacker: 100 / Defender: 5 / Collector: 5 / Healer: 5", round.getRoundPointsMessage(false));
		assertEquals("Wrong att.: 0 / Runners passed: 0 / Eggs: 20 (+4) / Heal: 0 / Wrong pois.: 0", round.getRoundSummaryMessage(false));
		assertEquals(23, round.getCollectedEggsCount(3));
	}

	@Test
	public void pointsAreTrackedForWhomTheSettingNames()
	{
		int[][] expected = {
			{0, 0, 22, 0}, {20, 21, 22, 23}, // mine (a collector's), all
			{0, 0, 0, 23}, {20, 0, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}, // players 1-5: a healer, an attacker, nobody
			{20, 0, 0, 0}, {0, 21, 0, 0}, {0, 0, 22, 0}, {0, 0, 0, 23}, // attacker, defender, collector, healer
		};
		for (RolePointsTrackingMode mode : RolePointsTrackingMode.values())
		{
			Session session = new Session();
			session.addWave(won(2, Role.COLLECTOR, 20, 21, 22, 23), mode);
			assertArrayEquals(mode.name(), expected[mode.ordinal()], session.getRolesPoints());
		}
		assertEquals(Role.HEALER, BaMinigamePlugin.getTeamRole("Some One (Healer)"));
		assertNull(BaMinigamePlugin.getTeamRole("Some One (no role)"));
		assertNull(BaMinigamePlugin.getTeamRole("-----"));
	}

	@Test
	public void theLeftClickSwapsFollowTheirSettings()
	{
		assertEquals("Get-rewards", MenuEntrySwapper.getSwap("Talk-to", "Commander Connad", DEFAULTS));
		assertEquals("Empty", MenuEntrySwapper.getSwap("Look-in", "Collection bag", DEFAULTS));
		assertNull(MenuEntrySwapper.getSwap("Look-in", "Egg hopper", DEFAULTS));
		assertNull(MenuEntrySwapper.getSwap("Use", "Red egg", DEFAULTS));
		assertNull(MenuEntrySwapper.getSwap("Drink-from", "Healer spring", DEFAULTS));
		BaMinigameConfig on = new BaMinigameConfig()
		{
			@Override
			public boolean swapCollectorHorn()
			{
				return true;
			}

			@Override
			public boolean swapDestroyEggs()
			{
				return true;
			}

			@Override
			public boolean swapHealerSpring()
			{
				return true;
			}
		};
		assertEquals("Tell-style4", MenuEntrySwapper.getSwap("Use", "Collector horn", on));
		assertEquals("Destroy", MenuEntrySwapper.getSwap("Use", "Red egg", on));
		assertNull(MenuEntrySwapper.getSwap("Use", "Red egg -> Healer spring", on));
		assertNull(MenuEntrySwapper.getSwap("Use", "Yellow egg", on));
		assertEquals("Take-from", MenuEntrySwapper.getSwap("Drink-from", "Healer spring", on));
	}

	@Test
	public void onlyTheAttackerKeepsAttack()
	{
		assertFalse(MenuEntrySwapper.shouldHideAttack(null, DEFAULTS));
		assertFalse(MenuEntrySwapper.shouldHideAttack(Role.ATTACKER, DEFAULTS));
		assertTrue(MenuEntrySwapper.shouldHideAttack(Role.HEALER, DEFAULTS));
		assertTrue(MenuEntrySwapper.isPenanceAttack("Attack", "Penance Fighter (level-32)"));
		assertTrue(MenuEntrySwapper.isPenanceAttack("Attack", "Queen spawn"));
		assertFalse(MenuEntrySwapper.isPenanceAttack("Examine", "Penance Fighter"));
		assertFalse(MenuEntrySwapper.isPenanceAttack("Attack", "Guard"));
	}

	@Test
	public void groundItemsAreMarkedForTheRoleThatNeedsThem()
	{
		assertEquals(BaMinigamePlugin.LIGHT_RED, GroundItemsOverlay.getColor(Role.COLLECTOR, BaIds.RED_EGG, "Red eggs", DEFAULTS));
		assertNull(GroundItemsOverlay.getColor(Role.COLLECTOR, BaIds.BLUE_EGG, "Red eggs", DEFAULTS));
		assertEquals(Color.YELLOW, GroundItemsOverlay.getColor(Role.COLLECTOR, BaIds.YELLOW_EGG, "", DEFAULTS));
		assertNull(GroundItemsOverlay.getColor(Role.ATTACKER, BaIds.RED_EGG, "Red eggs", DEFAULTS));
		assertEquals(Color.WHITE, GroundItemsOverlay.getColor(Role.DEFENDER, BaIds.HAMMER, "Tofu", DEFAULTS));
		assertFalse("nothing is left to the plugin while it is off", BaMinigamePlugin.drawsGroundItem(BaIds.LOGS, new WorldPoint(1, 1, 0)));
	}

	@Test
	public void aStylesButtonIsKnownByItsTooltip()
	{
		assertTrue(AttackStyleOverlay.isStyle("(Controlled)(Stab)(Shared XP)", "Controlled/Bronze/Wind"));
		assertFalse(AttackStyleOverlay.isStyle("(Accurate)(Slash)(Attack XP)", "Controlled/Bronze/Wind"));
		assertFalse(AttackStyleOverlay.isStyle("(Accurate)(Ranged XP)", "Accurate/Iron/Water"));
		assertFalse(AttackStyleOverlay.isStyle("Lunge", "Controlled/Bronze/Wind"));
		assertFalse(AttackStyleOverlay.isStyle(null, "Controlled/Bronze/Wind"));
	}

	@Test
	public void aTeammatesBarFollowsTheirHitpoints()
	{
		assertEquals(0.5, TeamHealthBarOverlay.getRatio("HP 39/78"), 0);
		assertEquals(1, TeamHealthBarOverlay.getRatio("HP 90/78"), 0);
		assertEquals(-1, TeamHealthBarOverlay.getRatio(""), 0);
		assertEquals(new Color(225, 35, 0, 55), TeamHealthBarOverlay.getBarColor(0.2, DEFAULTS.teammateHealthBarTransparency()));
	}

	@Test
	public void theCallFlashesThreeTimes()
	{
		int lit = 0;
		for (int ms = 0; ms < 10000; ms += 100)
		{
			lit += CallFlashOverlay.isFlashing(ms) ? 1 : 0;
		}
		assertEquals(9, lit);
		assertTrue(CallFlashOverlay.isFlashing(0));
		assertFalse(CallFlashOverlay.isFlashing(300));
	}

	@Test
	public void theOutpostAndItsLobbyShowThePoints()
	{
		assertTrue(BaMinigamePlugin.isAtOutpost(new WorldPoint(2534, 3573, 0)));
		assertTrue(BaMinigamePlugin.isAtOutpost(new WorldPoint(2593, 5262, 0)));
		assertFalse(BaMinigamePlugin.isAtOutpost(new WorldPoint(3222, 3218, 0)));
	}
}
