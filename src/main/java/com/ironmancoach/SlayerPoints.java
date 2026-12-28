package com.ironmancoach;

import java.util.Arrays;
import java.util.List;

/** How many Slayer tasks it takes to earn points, for this account. */
class SlayerPoints
{
	/** The first tasks of a streak give nothing. */
	private static final int NO_POINTS = 4;
	private static final int MOST_TASKS = 1000;
	/** A rough time for one task, with banking. */
	private static final double HOURS_PER_TASK = 0.75;

	private static final List<Master> MASTERS = Arrays.asList(
		new Master("Mazchna", 6, 20, 1, "PRIEST_IN_PERIL"),
		new Master("Vannaka", 8, 40, 1, null),
		new Master("Chaeldar", 10, 70, 1, "LOST_CITY"),
		new Master("Nieve", 12, 85, 1, null),
		new Master("Duradel", 15, 100, 50, "SHILO_VILLAGE"));
	/** Gives the most points, so worth a visit for the tasks that count more; the others are easier. */
	private static final Master KONAR = new Master("Konar", 18, 75, 1, null);

	private static class Master
	{
		final String name;
		final int points;
		final int combat;
		final int slayer;
		final String quest;

		Master(String name, int points, int combat, int slayer, String quest)
		{
			this.name = name;
			this.points = points;
			this.combat = combat;
			this.slayer = slayer;
			this.quest = quest;
		}

		boolean open(PlayerState state)
		{
			return state.combatLevel() >= combat && state.level("SLAYER") >= slayer && (quest == null || state.finishedQuests.contains(quest));
		}
	}

	private final PlayerState state;
	private final Master master;

	SlayerPoints(PlayerState state)
	{
		this.state = state;
		this.master = MASTERS.stream().filter(m -> m.open(state)).reduce((a, b) -> b).orElse(null);
	}

	/** The best master this account can use for normal tasks. */
	String master()
	{
		return master == null ? "Turael" : master.name;
	}

	/** Tasks until there are this many points, or 0 when no master gives points yet. */
	int tasks(int points)
	{
		if (master == null)
		{
			return 0;
		}
		int have = state.slayerPoints;
		int tasks = 0;
		while (have < points && tasks < MOST_TASKS)
		{
			tasks++;
			have += points(state.slayerStreak + tasks);
		}
		return tasks;
	}

	private int points(int task)
	{
		if (task <= NO_POINTS)
		{
			return 0;
		}
		final int times = task % 1000 == 0 ? 50 : task % 250 == 0 ? 35 : task % 100 == 0 ? 25 : task % 50 == 0 ? 15 : task % 10 == 0 ? 5 : 1;
		return times * (times > 1 && KONAR.open(state) ? Math.max(KONAR.points, master.points) : master.points);
	}

	static double hours(int tasks)
	{
		return tasks * HOURS_PER_TASK;
	}

	/** What is left to do for something that costs this many points. */
	String text(int points)
	{
		final String have = number(points) + " Slayer points; you have " + number(state.slayerPoints);
		if (state.slayerPoints >= points)
		{
			return have + ", enough to buy it now";
		}
		if (master == null)
		{
			return have + ". Points start with Mazchna at combat level 20 after Priest in Peril, or Vannaka at 40";
		}
		final int tasks = tasks(points);
		return have + ". About " + tasks + (tasks == 1 ? " more task" : " more tasks") + " from " + master.name
			+ (KONAR.open(state) && KONAR.points > master.points && tasks >= 10 - state.slayerStreak % 10 ? ", with every tenth one from Konar for more points" : "");
	}

	private static String number(int value)
	{
		return String.format("%,d", value);
	}
}
