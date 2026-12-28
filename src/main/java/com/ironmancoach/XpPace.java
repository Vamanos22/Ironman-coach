package com.ironmancoach;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The experience per hour the player gets in one skill at the moment. It looks at the last quarter of an hour of
 * training, so it follows when the player finds a faster way. Banking counts, breaks do not.
 */
class XpPace
{
	/** Seconds of training to look back. */
	private static final int WINDOW = 15 * 60;
	/** Without experience for longer than this it was a break. */
	private static final int BREAK = 5 * 60;
	/** Less than this says too little. */
	private static final int NEEDED_SECONDS = 2 * 60;
	private static final int NEEDED_GAINS = 5;
	/** This long after the last experience the player is doing something else. */
	private static final int FORGET = 30 * 60;

	private static class Gain
	{
		private final long seconds;
		private final int xp;

		private Gain(long seconds, int xp)
		{
			this.seconds = seconds;
			this.xp = xp;
		}
	}

	private final Deque<Gain> gains = new ArrayDeque<>();
	private long seconds;
	private long xp;
	private int total = -1;
	private long last;

	/** Takes the total experience in the skill, which may be the same as before. */
	void update(int newTotal, long now)
	{
		final int gained = newTotal - total;
		final boolean first = total < 0;
		if (!first && gained <= 0)
		{
			return;
		}
		total = newTotal;
		if (first)
		{
			return;
		}
		final long gap = now - last;
		last = now;
		if (gap < 0 || gap > BREAK)
		{
			// The start of training: nobody knows how long this first bit took.
			return;
		}
		gains.addLast(new Gain(gap, gained));
		seconds += gap;
		xp += gained;
		while (gains.size() > NEEDED_GAINS && seconds - gains.getFirst().seconds >= WINDOW)
		{
			final Gain old = gains.removeFirst();
			seconds -= old.seconds;
			xp -= old.xp;
		}
	}

	/** The next total is a new start, for example after logging in. */
	void pause()
	{
		total = -1;
	}

	/** Experience per hour, or 0 when it is too early to say or too long ago. */
	int perHour(long now)
	{
		return gains.size() < NEEDED_GAINS || seconds < NEEDED_SECONDS || now - last > FORGET ? 0 : (int) (xp * 3600 / seconds);
	}
}
