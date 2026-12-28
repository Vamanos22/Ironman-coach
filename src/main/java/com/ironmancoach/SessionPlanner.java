package com.ironmancoach;

import java.util.ArrayList;
import java.util.List;

/** Fills the time the player has: runs when they are ready, the best suggestion in between. */
class SessionPlanner
{
	private static final int BIRDHOUSE_MINUTES = 3;
	private static final int HERB_MINUTES = 8;
	private static final int BIRDHOUSE_AGAIN = 50;
	private static final int HERB_AGAIN = 80;
	/** A run this close is waited for instead of starting something else. */
	private static final int SHORT_GAP = 5;

	static class Block
	{
		final int start;
		final int minutes;
		final String what;

		Block(int start, int minutes, String what)
		{
			this.start = start;
			this.minutes = minutes;
			this.what = what;
		}
	}

	private static class Run
	{
		String name;
		int due;
		int minutes;
		int again;
	}

	static List<Block> plan(List<RunStatus> statuses, String main, int minutes, long now)
	{
		final List<Run> runs = new ArrayList<>();
		for (RunStatus status : statuses)
		{
			if (status.known())
			{
				final Run run = new Run();
				run.name = status.name;
				run.due = status.planted == 0 ? 0 : (int) Math.max(0, (status.readyAt - now + 59) / 60);
				run.minutes = status.birdhouses ? BIRDHOUSE_MINUTES : HERB_MINUTES;
				run.again = status.birdhouses ? BIRDHOUSE_AGAIN : HERB_AGAIN;
				runs.add(run);
			}
		}

		final List<Block> blocks = new ArrayList<>();
		int time = 0;
		while (time < minutes)
		{
			Run next = null;
			for (Run run : runs)
			{
				final int start = Math.max(time, run.due);
				if (start + run.minutes <= minutes && (next == null || run.due < next.due))
				{
					next = run;
				}
			}

			final int until = next == null ? minutes : Math.max(time, next.due);
			if (until - time > (next == null ? 0 : SHORT_GAP))
			{
				blocks.add(new Block(time, until - time, main));
			}
			time = until;
			if (next != null)
			{
				blocks.add(new Block(time, next.minutes, next.name));
				time += next.minutes;
				next.due = time + next.again;
			}
		}
		return blocks;
	}
}
