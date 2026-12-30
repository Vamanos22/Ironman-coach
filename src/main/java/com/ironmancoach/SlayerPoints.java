package com.ironmancoach;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Which Slayer masters this account can use, and how many tasks it takes to earn points with them. */
class SlayerPoints
{
	private static final int MOST_TASKS = 1000;
	/** After this many tasks Mortimer lets you choose from three. */
	private static final int MORE_CHOICE = 50;
	/** A rough time for one task, with banking. */
	private static final double HOURS_PER_TASK = 0.75;

	private final CoachData data;
	private final PlayerState state;
	/** The best master for normal tasks. */
	private final CoachData.Master master;
	/** The one that gives the most for the tasks that count more. */
	private final CoachData.Master most;

	SlayerPoints(CoachData data, PlayerState state)
	{
		this.data = data;
		this.state = state;
		final List<CoachData.Master> open = data.masters.stream().filter(m -> missing(m).isEmpty() && !m.wilderness).collect(Collectors.toList());
		this.master = open.stream().filter(m -> !m.places && !m.aside).reduce((a, b) -> b).orElse(data.masters.get(0));
		this.most = open.stream().reduce(master, (a, b) -> points(b) > points(a) ? b : a);
	}

	CoachData.Master master()
	{
		return master;
	}

	/** Some masters are followed up by another one after a quest. */
	String name(CoachData.Master of)
	{
		return of.laterName != null && state.finishedQuests.contains(of.laterQuest) ? of.laterName : of.name;
	}

	int points(CoachData.Master of)
	{
		return of.elitePoints > 0 && state.varbits.contains(of.eliteVarbit) ? of.elitePoints : of.points;
	}

	/** What the player still needs for this master, or an empty text. */
	String missing(CoachData.Master of)
	{
		if (of.quest != null && !state.finishedQuests.contains(of.quest))
		{
			return Advisor.questName(of.quest) + (of.partly ? " (a part of it is enough)" : "");
		}
		if (state.level("SLAYER") < of.slayer)
		{
			return of.slayer + " Slayer";
		}
		// With 99 Slayer the combat level no longer matters.
		return state.combatLevel() < of.combat && state.level("SLAYER") < 99 ? "combat level " + of.combat + " (you have " + state.combatLevel() + ")" : "";
	}

	/** Tasks from this master until there are this many points, or 0 when that does not work. */
	private int tasks(int points, CoachData.Master from, CoachData.Master forRound)
	{
		if (points(from) == 0)
		{
			return 0;
		}
		final int streak = from.wilderness ? state.wildernessStreak : state.slayerStreak;
		int have = state.slayerPoints;
		int tasks = 0;
		while (have < points && tasks < MOST_TASKS)
		{
			tasks++;
			final int times = times(streak + tasks, from.noPoints);
			have += times * points(times > 1 ? forRound : from);
		}
		return tasks;
	}

	double hours(int points)
	{
		return tasks(points, master, most) * HOURS_PER_TASK;
	}

	/** How many times the normal points this task in a row gives. */
	private static int times(int task, int without)
	{
		return task <= without ? 0 : task % 1000 == 0 ? 50 : task % 250 == 0 ? 35 : task % 100 == 0 ? 25 : task % 50 == 0 ? 15 : task % 10 == 0 ? 5 : 1;
	}

	/** What is left to do for something that costs this many points, with every kind of master. */
	String text(int points)
	{
		final String have = number(points) + " Slayer points; you have " + number(state.slayerPoints);
		if (state.slayerPoints >= points)
		{
			return have + ", enough to buy it now";
		}
		final StringBuilder text = new StringBuilder(have);
		final int tasks = tasks(points, master, most);
		if (tasks == 0)
		{
			text.append(". Points start with Mazchna at combat level 20 after Priest in Peril, or Vannaka at 40");
		}
		else
		{
			text.append(". About ").append(count(tasks)).append(" from ").append(name(master));
			if (most != master && tasks >= 10 - state.slayerStreak % 10)
			{
				text.append(", with every tenth one from ").append(name(most));
			}
		}
		for (CoachData.Master other : data.masters)
		{
			if ((other.places || other.wilderness && !state.account.isHardcore()) && missing(other).isEmpty() && state.combatLevel() >= other.sensible)
			{
				text.append(". Or ").append(count(tasks(points, other, other))).append(" from ").append(name(other)).append(", ").append(other.note);
			}
		}
		return text.toString();
	}

	/** Who gives the next task: another one when it counts for more. */
	CoachData.Master nextMaster()
	{
		return times(state.slayerStreak + 1, master.noPoints) > 1 ? most : master;
	}

	/** The points for the next task in a row that counts for more. */
	int tenth()
	{
		return times((state.slayerStreak / 10 + 1) * 10, 0) * points(most);
	}

	/** Where to get the next task. */
	String next()
	{
		final int task = state.slayerStreak + 1;
		final int times = times(task, master.noPoints);
		if (points(master) == 0)
		{
			return "Next task: " + name(master) + ". He gives no points yet.";
		}
		if (times == 0)
		{
			return "Next task: " + name(master) + ". The first " + master.noPoints + " tasks in a row give no points; this is number " + task + ".";
		}
		return times > 1 ? "Your next task is number " + task + " in a row: it gives " + times + " times the points. Take it from " + name(most) + " for " + times * points(most) + " points!"
			: "Next task: " + name(master) + ", for " + points(master) + " points. After " + (10 - task % 10) + " more there is one with 5 times the points.";
	}

	/** What one master gives, for the list. */
	String describe(CoachData.Master of)
	{
		if (of.about != null)
		{
			return of.where + ". " + (state.mortimerTasks < MORE_CHOICE ? of.about : of.about.replace("one of two tasks", "one of three tasks")) + unlocks(of);
		}
		final int points = points(of);
		return of.where + ". " + (points == 0 ? "No points" : points + " points a task, " + 5 * points + " for every tenth") + (of.note == null ? "" : ", " + of.note) + ".";
	}

	/** What the player gets after more tasks with a master that has something to unlock. */
	private String unlocks(CoachData.Master of)
	{
		final Map.Entry<Integer, String> next = of.unlocks == null ? null : of.unlocks.higherEntry(state.mortimerTasks);
		return next == null ? "" : " You did " + state.mortimerTasks + (state.mortimerTasks == 1 ? " task" : " tasks") + " with him; at " + next.getKey() + " you unlock " + next.getValue() + ".";
	}

	private static String count(int tasks)
	{
		return tasks + (tasks == 1 ? " more task" : " more tasks");
	}

	private static String number(int value)
	{
		return String.format(Locale.ENGLISH, "%,d", value);
	}
}
