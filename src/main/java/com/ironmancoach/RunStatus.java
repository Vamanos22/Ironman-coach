package com.ironmancoach;

import java.util.function.Function;

/**
 * When a run is ready, worked out from what RuneLite's Time Tracking plugin stores: "value:unix time" per spot.
 */
class RunStatus
{
	private static final long BIRDHOUSE_SECONDS = 50 * 60;
	private static final int HERB_TICK_MINUTES = 20;
	private static final int HERB_STAGES = 5;

	/** Region and varbit of every herb patch, as Time Tracking names them. */
	private static final String[] HERB_PATCHES = {
		"10548.4774", "11062.4774", "6192.4774", "12083.4774", "15148.4772",
		"6967.4774", "14391.4774", "11321.4771", "11325.4771", "4922.4775"
	};
	private static final int[] BIRDHOUSES = {1626, 1627, 1628, 1629};

	final String name;
	final boolean birdhouses;
	/** Spots that are growing or ready. */
	int planted;
	/** Spots that are empty. */
	int empty;
	/** Unix time at which the last spot is ready, 0 when nothing is growing. */
	long readyAt;

	private RunStatus(String name, boolean birdhouses)
	{
		this.name = name;
		this.birdhouses = birdhouses;
	}

	boolean known()
	{
		return planted + empty > 0;
	}

	boolean ready(long now)
	{
		return planted > 0 && readyAt <= now;
	}

	static RunStatus herbs(Function<String, String> stored)
	{
		final RunStatus run = new RunStatus("Herb run", false);
		final int offset = offset(stored);
		for (String patch : HERB_PATCHES)
		{
			final long[] saved = parse(stored.apply(patch));
			if (saved == null)
			{
				continue;
			}
			final int value = (int) saved[0];
			if (value <= 3 || value == 67)
			{
				run.empty++;
				continue;
			}
			run.planted++;
			// Every herb takes seven values: four growing stages and three harvests. Above 109 it is sick or dead.
			final int stage = value > 109 ? HERB_STAGES : (value - (value < 67 ? 4 : 68)) % 7;
			if (stage < HERB_STAGES - 1)
			{
				final long tick = HERB_TICK_MINUTES * 60L;
				final long shifted = saved[1] + offset;
				run.readyAt = Math.max(run.readyAt, shifted - shifted % tick + (HERB_STAGES - 1 - stage) * tick - offset);
			}
		}
		return run;
	}

	static RunStatus birdhouses(Function<String, String> stored)
	{
		final RunStatus run = new RunStatus("Birdhouses", true);
		for (int varp : BIRDHOUSES)
		{
			final long[] saved = parse(stored.apply("birdhouse." + varp));
			if (saved == null)
			{
				continue;
			}
			// Three values per kind of birdhouse; only the third has seeds in it.
			if (saved[0] > 0 && saved[0] % 3 == 0)
			{
				run.planted++;
				run.readyAt = Math.max(run.readyAt, saved[1] + BIRDHOUSE_SECONDS);
			}
			else
			{
				run.empty++;
			}
		}
		return run;
	}

	/** Seconds by which this account's farming ticks run early. */
	private static int offset(Function<String, String> stored)
	{
		final String precision = stored.apply("farmTickOffsetPrecision");
		final String minutes = stored.apply("farmTickOffset");
		try
		{
			if (precision != null && minutes != null && Integer.parseInt(precision) >= HERB_TICK_MINUTES)
			{
				return Integer.parseInt(minutes) % HERB_TICK_MINUTES * 60;
			}
		}
		catch (NumberFormatException e)
		{
			// Fall through: without an offset the estimate is at most one tick off.
		}
		return 0;
	}

	private static long[] parse(String saved)
	{
		if (saved == null)
		{
			return null;
		}
		final String[] parts = saved.split(":");
		try
		{
			return parts.length == 2 ? new long[]{Long.parseLong(parts[0]), Long.parseLong(parts[1])} : null;
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}
}
