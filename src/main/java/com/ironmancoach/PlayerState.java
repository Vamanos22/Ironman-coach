package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A snapshot of the account. Skills and quests are keyed by their enum name. */
class PlayerState
{
	/** The most goals a player can have at the same time. */
	static final int MOST_GOALS = 4;

	Account account = Account.IRONMAN;
	final Map<String, Integer> xp = new HashMap<>();
	final Map<String, Integer> levels = new HashMap<>();
	final Set<String> finishedQuests = new HashSet<>();
	/** Quests that are started, but not finished. */
	final Set<String> startedQuests = new HashSet<>();
	/** Quantity per item id, for the items the data asks about. */
	final Map<Integer, Integer> items = new HashMap<>();
	/** Items that were in the group storage or in another store since the last check; the player did not get those by coming to own them. */
	final Set<Integer> stored = new HashSet<>();
	/** Items that are in none of the usual places, with where they are, such as "in your costume room". */
	final Map<Integer, String> kept = new HashMap<>();
	/** Names of the stores that the player has opened at least once. */
	final Set<String> opened = new HashSet<>();
	final Set<Integer> varbits = new HashSet<>();
	/** The kinds of boat the player owns: 0 for a raft, 1 for a skiff and 2 for a sloop. */
	final Set<Integer> boats = new HashSet<>();
	/** What the player has saved up in minigames that count it themselves, by varbit. */
	final Map<Integer, Integer> points = new HashMap<>();
	/** Number of tasks done per achievement diary, by goal id. */
	final Map<String, Integer> diaryTasks = new HashMap<>();
	/** Suggestions the player marked as done or not wanted. */
	final Set<String> hidden = new HashSet<>();
	/** The level at which a hidden skill comes back. */
	final Map<String, Integer> hiddenUntil = new HashMap<>();
	/** Key of the goal of the player that comes first, or null. */
	String pinned;
	/** The other goals of the player, in his own order. */
	final List<String> extraGoals = new ArrayList<>();
	/** The player's own completions per hour, per source id. */
	final Map<String, Double> pace = new HashMap<>();
	/** Experience per hour the player gets right now, per skill that is being trained. */
	final Map<String, Integer> xpPace = new HashMap<>();
	/** Kill count per source id. */
	final Map<String, Integer> killCounts = new HashMap<>();
	final List<RunStatus> runs = new ArrayList<>();
	int questPoints;
	/** The best way for this account to get coins. */
	CoachData.Earner earner;
	boolean bankKnown;
	/** True when the bank has been opened since logging in, so its contents are up to date. */
	boolean bankOpened;
	/** Current Slayer task, or null without one. */
	String slayerTask;
	int slayerLeft;
	int slayerPoints;
	/** Tasks done in a row; round numbers give extra points. */
	int slayerStreak;
	/** The same for Krystilia, who has her own count. */
	int wildernessStreak;
	/** The game's number for the master of the current task. */
	int slayerMaster;
	/** Tasks done with Mortimer, who counts them on their own. */
	int mortimerTasks;
	/** Everything the player can wear. */
	final List<Equip> gear = new ArrayList<>();
	/** Ids of what the player has on now. */
	final Set<Integer> worn = new HashSet<>();
	/** Damage per second with the best gear of the player, by source id. Empty until that is worked out. */
	final Map<String, Double> damage = new HashMap<>();
	/** What he wants to be different from the advice in the Gear tab. */
	Pins pins = new Pins();
	/** What to eat first. */
	Food food = Food.BEST;
	/** The item behind every open goal that can be worn, by goal id. */
	final Map<String, Equip> goalGear = new HashMap<>();
	/** Strong items that are not a goal, by item id. */
	final Map<String, Equip> extraGear = new HashMap<>();
	/** Every Combat Achievement, and the ids of those that are done. */
	List<Achievement> achievements = new ArrayList<>();
	final Set<Integer> achieved = new HashSet<>();
	/** Number of Combat Achievement tiers with the rewards unlocked, from easy up. */
	int achievementTiers;
	int achievementPoints;
	/** Points every tier takes, from easy up; empty until they are read. */
	final List<Integer> achievementThresholds = new ArrayList<>();
	/** The account at the start of this week, or null. */
	Week week;

	/** The goals of the player, the one that comes first at the front. */
	List<String> goals()
	{
		final List<String> goals = new ArrayList<>(extraGoals);
		if (pinned != null)
		{
			goals.add(0, pinned);
		}
		return goals;
	}

	boolean isGoal(String key)
	{
		return key.equals(pinned) || extraGoals.contains(key);
	}

	/** The same account later on, without the materials that are used up by then. */
	PlayerState later(Set<Integer> used)
	{
		final PlayerState later = new PlayerState();
		later.account = account;
		later.levels.putAll(levels);
		later.xp.putAll(xp);
		later.finishedQuests.addAll(finishedQuests);
		later.items.putAll(items);
		later.items.keySet().removeAll(used);
		later.varbits.addAll(varbits);
		later.boats.addAll(boats);
		later.diaryTasks.putAll(diaryTasks);
		later.killCounts.putAll(killCounts);
		later.points.putAll(points);
		later.gear.addAll(gear);
		later.worn.addAll(worn);
		later.pins = pins;
		later.earner = earner;
		later.slayerPoints = slayerPoints;
		later.slayerStreak = slayerStreak;
		later.questPoints = questPoints;
		return later;
	}

	int coins()
	{
		return items.getOrDefault(Advisor.COINS, 0);
	}

	int level(String skill)
	{
		return levels.getOrDefault(skill, 1);
	}

	/** The combat level, as the game counts it. */
	int combatLevel()
	{
		final double base = 0.25 * (level("DEFENCE") + Math.max(10, level("HITPOINTS")) + level("PRAYER") / 2);
		final double melee = 0.325 * (level("ATTACK") + level("STRENGTH"));
		final double ranged = 0.325 * (level("RANGED") * 3 / 2);
		final double magic = 0.325 * (level("MAGIC") * 3 / 2);
		return (int) (base + Math.max(melee, Math.max(ranged, magic)));
	}

	/** The average level of all skills, as a measure of how far the account is. */
	double averageLevel()
	{
		return levels.values().stream().mapToInt(Integer::intValue).average().orElse(1);
	}

	boolean owns(Collection<Integer> ids)
	{
		return ids.stream().anyMatch(items::containsKey);
	}

	/** Owns one of these and has the levels for it. */
	boolean canUse(Collection<Integer> ids)
	{
		return ids.stream().anyMatch(id -> items.containsKey(id)
			&& gear.stream().noneMatch(item -> item.id == id && !item.wearable(this)));
	}

	int count(Collection<Integer> ids)
	{
		return ids.stream().mapToInt(id -> items.getOrDefault(id, 0)).sum();
	}
}
