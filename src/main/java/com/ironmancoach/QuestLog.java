package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Knows what every quest needs, so that only quests the account is ready for are suggested. */
class QuestLog
{
	private static final String DISH = "RECIPE_FOR_DISASTER__";

	private final Map<String, CoachData.QuestInfo> quests;
	private final PlayerState state;

	QuestLog(CoachData data, PlayerState state)
	{
		this.quests = data.quests;
		this.state = state;
	}

	/** Never null; a quest that is not in the list has no known requirements. */
	CoachData.QuestInfo info(String quest)
	{
		return quests.getOrDefault(quest, new CoachData.QuestInfo());
	}

	boolean finished(String quest)
	{
		return state.finishedQuests.contains(quest);
	}

	/** Every quest, in the order that suits a growing account. */
	Set<String> all()
	{
		return quests.keySet();
	}

	/** True when this quest is started or finished. */
	boolean isStarted(String quest)
	{
		return finished(quest) || state.startedQuests.contains(quest);
	}

	/** True when this quest is started, or can be: levels only matter further on. */
	boolean canStart(String quest)
	{
		return isStarted(quest) || before(quest).isEmpty() && state.questPoints >= info(quest).points;
	}

	/** Quests that have to be done right before this one. */
	List<String> before(String quest)
	{
		final List<String> before = new ArrayList<>(info(quest).quests == null ? Collections.emptyList() : info(quest).quests);
		before.removeIf(this::finished);
		return before;
	}

	/** This quest and everything before it that is not finished. */
	Set<String> chain(String quest)
	{
		final Set<String> chain = new LinkedHashSet<>();
		follow(quest, chain);
		return chain;
	}

	/** This quest and everything before it, finished or not. */
	Set<String> whole(String quest)
	{
		final Set<String> whole = new LinkedHashSet<>();
		addWhole(quest, whole);
		return whole;
	}

	private void addWhole(String quest, Set<String> whole)
	{
		if (whole.add(quest) && info(quest).quests != null)
		{
			info(quest).quests.forEach(other -> addWhole(other, whole));
		}
	}

	private void follow(String quest, Set<String> chain)
	{
		if (!finished(quest) && chain.add(quest))
		{
			before(quest).forEach(other -> follow(other, chain));
		}
	}

	/** What the player still has to make or get for this quest, because he cannot buy it from others. */
	private List<CoachData.Make> make(String quest)
	{
		final List<CoachData.Make> make = info(quest).make;
		return make == null || state.account == Account.NORMAL || finished(quest) ? Collections.emptyList()
			: make.stream().filter(item -> state.count(item.items) < Math.max(1, item.count)).collect(Collectors.toList());
	}

	/** The levels for this quest, with those for what an ironman has to make for it. */
	Map<String, Integer> skills(String quest)
	{
		final Map<String, Integer> skills = new LinkedHashMap<>(Advisor.orEmpty(info(quest).skills));
		make(quest).stream().filter(item -> item.given == null || finished(item.given))
			.forEach(item -> Advisor.orEmpty(item.skills).forEach((skill, level) -> skills.merge(skill, level, Math::max)));
		return skills;
	}

	/** What the player still has to get for this quest and how, one thing a line. */
	List<String> bring(String quest)
	{
		return make(quest).stream().map(item -> item.text).collect(Collectors.toList());
	}

	/** What to know for this quest, or null. */
	String tip(String quest)
	{
		return info(quest).tip;
	}

	/** The levels the player does not have yet for this quest. */
	Map<String, Integer> levels(String quest)
	{
		final Map<String, Integer> missing = skills(quest);
		missing.entrySet().removeIf(needed -> state.level(needed.getKey()) >= needed.getValue());
		return missing;
	}

	boolean strongEnough(String quest)
	{
		return state.combatLevel() >= info(quest).combat;
	}

	boolean ready(String quest)
	{
		return before(quest).isEmpty() && levels(quest).isEmpty() && strongEnough(quest) && state.questPoints >= info(quest).points;
	}

	/** What is in the way of this quest, to show to the player. */
	List<String> missing(String quest)
	{
		final List<String> missing = new ArrayList<>();
		levels(quest).forEach((skill, level) -> missing.add(level + " " + Advisor.skillName(skill) + " (you have " + state.level(skill) + ")"));
		if (!strongEnough(quest))
		{
			missing.add("combat level " + info(quest).combat + " advised (you have " + state.combatLevel() + ")");
		}
		if (state.questPoints < info(quest).points)
		{
			missing.add(info(quest).points + " quest points (you have " + state.questPoints + ")");
		}
		before(quest).forEach(other -> missing.add(name(other)));
		return missing;
	}

	/** The rewards in experience, the largest first, or an empty text. */
	String rewards(String quest)
	{
		final Map<String, Integer> xp = info(quest).xp;
		if (xp == null)
		{
			return "";
		}
		final List<String> parts = new ArrayList<>();
		xp.forEach((skill, amount) -> parts.add(String.format(Locale.ENGLISH, "%,d %s", amount, Advisor.skillName(skill))));
		final int more = parts.size() - 3;
		return "Gives " + String.join(", ", parts.subList(0, Math.min(3, parts.size()))) + " XP" + (more > 0 ? " and more" : "") + ".";
	}

	/** The page on the wiki. */
	String wiki(String quest)
	{
		return info(quest).wiki == null ? name(quest) : info(quest).wiki;
	}

	/** The parts of Recipe for Disaster to do for this many in total, in the usual order. */
	List<String> dishes(int needed)
	{
		final List<String> parts = quests.keySet().stream().filter(quest -> quest.startsWith(DISH)).collect(Collectors.toList());
		final long done = parts.stream().filter(this::finished).count();
		return parts.stream().filter(quest -> !finished(quest)).limit(Math.max(0, needed - done)).collect(Collectors.toList());
	}

	String name(String quest)
	{
		return info(quest).name == null ? Advisor.questName(quest) : info(quest).name;
	}
}
