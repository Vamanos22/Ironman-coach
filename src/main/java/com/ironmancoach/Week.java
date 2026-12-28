package com.ironmancoach;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** How the account looked at the start of the week. */
class Week
{
	LocalDate monday;
	final Map<String, Integer> xp = new HashMap<>();
	final Map<String, Integer> kills = new HashMap<>();
	final Set<String> done = new HashSet<>();

	static LocalDate mondayOf(LocalDate day)
	{
		return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
	}

	static Week start(LocalDate today, PlayerState state, Collection<CoachData.Goal> goals)
	{
		final Week week = new Week();
		week.monday = mondayOf(today);
		week.xp.putAll(state.xp);
		week.kills.putAll(state.killCounts);
		goals.stream().filter(goal -> Advisor.isDone(goal, state)).forEach(goal -> week.done.add(goal.id));
		return week;
	}

	String save()
	{
		return monday + "|" + join(xp) + "|" + join(kills) + "|" + String.join(",", done);
	}

	/** Returns null when nothing usable was saved. */
	static Week parse(String saved)
	{
		if (saved == null)
		{
			return null;
		}
		final String[] parts = saved.split("\\|", -1);
		if (parts.length != 4)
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
