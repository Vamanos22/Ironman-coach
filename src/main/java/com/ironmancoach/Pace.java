package com.ironmancoach;

/**
 * The player's own completions per hour at one place. Banking counts, long breaks do not.
 */
class Pace
{
	private static final int NEEDED = 5;
	private static final double WEIGHT = 0.1;
	private static final int BREAK_FACTOR = 5;

	private int count;
	private double seconds;
	private long last;

	/** Reads "count:seconds", starting empty when that fails. */
	static Pace parse(String saved)
	{
		final Pace pace = new Pace();
		if (saved != null)
		{
			final String[] parts = saved.split(":");
			try
			{
				if (parts.length == 2)
				{
					final int count = Integer.parseInt(parts[0]);
					final double seconds = Double.parseDouble(parts[1]);
					if (count > 0 && seconds > 0)
					{
						pace.count = count;
						pace.seconds = seconds;
					}
				}
			}
			catch (NumberFormatException e)
			{
				return pace;
			}
		}
		return pace;
	}

	/** Records a completion. Returns true when it changed the pace. */
	boolean complete(long now, double typicalPerHour)
	{
		final long gap = now - last;
		final boolean first = last == 0;
		last = now;
		if (first || gap <= 0 || gap > BREAK_FACTOR * 3600 / typicalPerHour)
		{
			return false;
		}
		count++;
		seconds += (gap - seconds) * Math.max(WEIGHT, 1.0 / count);
		return true;
	}

	/** Completions per hour, or 0 while there are too few to say. */
	double perHour()
	{
		return count < NEEDED ? 0 : 3600 / seconds;
	}

	String save()
	{
		return count + ":" + Math.round(seconds);
	}
}
