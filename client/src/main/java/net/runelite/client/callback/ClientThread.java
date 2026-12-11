package net.runelite.client.callback;

import java.util.function.BooleanSupplier;
import rt4.AcademyRuneLite;

/** academy: RuneLite's ClientThread: work for the game thread, run at the start of its next frame. */
public class ClientThread
{
	public void invoke(Runnable r)
	{
		AcademyRuneLite.clientThreadLater(r);
	}

	public void invokeLater(Runnable r)
	{
		AcademyRuneLite.clientThreadLater(r);
	}

	/** Runs until it returns true, once a frame. */
	public void invoke(BooleanSupplier r)
	{
		AcademyRuneLite.clientThreadLater(() ->
		{
			if (!r.getAsBoolean())
			{
				invoke(r);
			}
		});
	}

	public void invokeLater(BooleanSupplier r)
	{
		invoke(r);
	}
}
