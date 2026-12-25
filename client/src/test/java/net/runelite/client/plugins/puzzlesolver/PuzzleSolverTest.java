package net.runelite.client.plugins.puzzlesolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Random;
import net.runelite.client.plugins.puzzlesolver.solver.PuzzleState;
import net.runelite.client.plugins.puzzlesolver.solver.heuristics.ManhattanDistance;
import net.runelite.client.plugins.puzzlesolver.solver.pathfinding.IDAStar;
import net.runelite.client.plugins.puzzlesolver.solver.pathfinding.IDAStarMM;
import org.junit.Test;

/** RuneLite's solvers on boxes scrambled as the world does: by moves from the solved picture. */
public class PuzzleSolverTest
{
	private static int[] scrambled(Random random, int moves)
	{
		int[] pieces = new int[25];
		for (int i = 0; i < 24; i++)
		{
			pieces[i] = i;
		}
		pieces[24] = -1;
		int blank = 24;
		for (int i = 0; i < moves; )
		{
			int[] steps = {-5, 5, -1, 1};
			int to = blank + steps[random.nextInt(4)];
			if (to < 0 || to > 24 || Math.abs(to % 5 - blank % 5) + Math.abs(to / 5 - blank / 5) != 1)
			{
				continue;
			}
			pieces[blank] = pieces[to];
			pieces[to] = -1;
			blank = to;
			i++;
		}
		return pieces;
	}

	private static void assertSolves(int[] pieces, List<PuzzleState> path)
	{
		assertNotNull(path);
		int blank = new PuzzleState(pieces).getEmptyPiece();
		for (PuzzleState step : path)
		{
			int to = step.getEmptyPiece();
			assertTrue(to == blank || Math.abs(to % 5 - blank % 5) + Math.abs(to / 5 - blank / 5) == 1);
			blank = to;
		}
		assertTrue(path.get(path.size() - 1).hasPieces(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, -1}));
	}

	@Test
	public void theQuickSolverSolvesEveryBox()
	{
		Random random = new Random(530);
		for (int i = 0; i < 40; i++)
		{
			int[] pieces = scrambled(random, 400);
			assertSolves(pieces, new IDAStarMM(new ManhattanDistance()).computePath(new PuzzleState(pieces)));
		}
	}

	@Test
	public void theShortestWayIsTakenWhileThereIsTime()
	{
		int[] pieces = scrambled(new Random(7), 12);
		List<PuzzleState> path = new IDAStar(new ManhattanDistance(), 5_000_000_000L).computePath(new PuzzleState(pieces));
		assertSolves(pieces, path);
		assertTrue(path.size() <= 13);
	}

	@Test
	public void theShortestWayGivesUpInTime()
	{
		int[] pieces = scrambled(new Random(3), 4000);
		long start = System.nanoTime();
		assertNull(new IDAStar(new ManhattanDistance(), 1_000_000L).computePath(new PuzzleState(pieces)));
		assertEquals(0, (System.nanoTime() - start) / 5_000_000_000L);
	}
}
