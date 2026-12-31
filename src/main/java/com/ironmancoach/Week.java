package com.ironmancoach;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** How the account looked at the start of the week. */
class Week
{
	LocalDate monday;
	final Map<String, Integer> xp = new HashMap<>();
	final Map<String, Integer> kills = new HashMap<>();
	/** Goals the player already had when they were first checked this week. */
	final Set<String> done = new HashSet<>();
	/** Goals the player did not have yet when they were first checked this week. */
	final Set<String> open = new HashSet<>();
	/** Open goals the player got, and did not just take from a store. Putting the item away later does not undo that. */
	final Set<String> got = new HashSet<>();

	static LocalDate mondayOf(LocalDate day)
	{
		return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
	}

	static Week start(LocalDate today, PlayerState state)
	{
		final Week week = new Week();
		week.monday = mondayOf(today);
		week.xp.putAll(state.xp);
		week.kills.putAll(state.killCounts);
		return week;
	}

	/**
	 * Sorts the goals that were not checked yet this week into done and open. Items wait until the bank has been
	 * opened, because the saved bank can be out of date. Returns true when something changed.
	 */
	boolean check(PlayerState state, Collection<CoachData.Goal> goals)
	{
		boolean changed = false;
		for (CoachData.Goal goal : goals)
		{
			if (!isChecked(goal) && (!Advisor.needsBank(goal) || state.bankOpened))
			{
				(Advisor.isDone(goal, state) ? done : open).add(goal.id);
				changed = true;
			}
			if (open.contains(goal.id) && !got.contains(goal.id) && Advisor.isDone(goal, state))
			{
				if (isOwn(goal, state))
				{
					got.add(goal.id);
				}
				else
				{
					// It was in the group storage or another store all along.
					open.remove(goal.id);
					done.add(goal.id);
				}
				changed = true;
			}
		}
		return changed;
	}

	/** True when the player has it without anything from the group storage or another store. */
	private static boolean isOwn(CoachData.Goal goal, PlayerState state)
	{
		// A prayer scroll is gone once you have read it.
		return goal.parts == null || goal.varbits != null || goal.parts.stream().allMatch(part -> part.items.stream()
			.anyMatch(id -> state.items.containsKey(id) && !state.stored.contains(id)));
	}

	/** True while there are items that can only be checked in the bank. */
	boolean needsBank(Collection<CoachData.Goal> goals)
	{
		return goals.stream().anyMatch(goal -> Advisor.needsBank(goal) && !isChecked(goal));
	}

	/** The goals the player got since they were first checked this week. */
	List<CoachData.Goal> reached(PlayerState state, Collection<CoachData.Goal> goals)
	{
		return goals.stream()
			.filter(goal -> open.contains(goal.id) && Advisor.isDone(goal, state) && !Advisor.isOutgrown(goal, state))
			.filter(goal -> !goal.exact || state.items.containsKey(goal.icon))
			.filter(goal -> goal.varbits == null || Advisor.isUnlocked(goal, state))
			.collect(Collectors.toList());
	}

	private boolean isChecked(CoachData.Goal goal)
	{
		return done.contains(goal.id) || open.contains(goal.id);
	}

	String save()
	{
		return monday + "|" + join(xp) + "|" + join(kills) + "|" + String.join(",", done) + "|" + String.join(",", open) + "|" + String.join(",", got);
	}

	/** Returns null when nothing usable was saved. */
	static Week parse(String saved)
	{
		if (saved == null)
		{
			return null;
		}
		final String[] parts = saved.split("\\|", -1);
		// Older versions saved four parts, without the open goals, or five.
		if (parts.length < 4 || parts.length > 6)
		{
			return null;
		}
		try
		{
			final Week week = new Week();
			week.monday = LocalDate.parse(parts[0]);
			split(parts[1], week.xp);
			split(parts[2], week.kills);
			Arrays.stream(parts[3].split(",")).filter(id -> !id.isEmpty()).forEach(week.done::add);
			if (parts.length > 4)
			{
				Arrays.stream(parts[4].split(",")).filter(id -> !id.isEmpty()).forEach(week.open::add);
			}
			if (parts.length > 5)
			{
				Arrays.stream(parts[5].split(",")).filter(id -> !id.isEmpty()).forEach(week.got::add);
			}
			return week;
		}
		catch (DateTimeParseException | NumberFormatException | ArrayIndexOutOfBoundsException e)
		{
			return null;
		}
	}

	private static String join(Map<String, Integer> values)
	{
		return values.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(","));
	}

	private static void split(String saved, Map<String, Integer> into)
	{
		for (String pair : saved.split(","))
		{
			if (!pair.isEmpty())
			{
				final String[] parts = pair.split("=");
				into.put(parts[0], Integer.valueOf(parts[1]));
			}
		}
	}
}
