package net.runelite.api;

/** academy: a loc's definition (530's LocType), as much of RuneLite's as the ported plugins read. */
public interface ObjectComposition
{
	int getId();

	String getName();

	/** A multiloc's possible forms, else null. */
	int[] getImpostorIds();

	/** The form a multiloc shows as now (by its varbit), or null. */
	ObjectComposition getImpostor();
}
