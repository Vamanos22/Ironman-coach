package com.ironmancoach;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The way to a goal: its quests, the goals it needs and its levels, in an order that works. */
class GoalPath
{
	/** From this many points on, a part of them is easier to read as a percentage. */
	private static final int LONGEST_LABEL = 8;

	static class Step
	{
		final String name;
		/** Page on the wiki, or null when there is none. */
		String wiki;
		/** Without the levels, and 0 when it is not known. */
		double hours;
		/** Levels the player does not have, unless a step before this one already asks for them. */
		final Map<String, Integer> levels = new LinkedHashMap<>();
		/** What else is in the way. */
		final List<String> missing = new ArrayList<>();
		final List<String> notes = new ArrayList<>();
		/** World map x and y, or null. */
		List<Integer> map;

		Step(String name)
		{
			this.name = name;
		}

		private void note(String note)
		{
			if (note != null && !note.isEmpty())
			{
				notes.add(note);
			}
		}
	}

	final String name;
	final List<Step> steps = new ArrayList<>();
	/** The goal itself, which comes after the steps. */
	final Step end;
	/** Item to show, or 0. */
	int icon;
	/** Skill to show, or null. */
	String skill;
	/** What it is good for, or an empty text. */
	String why = "";
	/** How far the player is, from 0 to 1. */
	double part;
	/** The same in a few characters. */
	String label;
	/** The same in words. */
	String text;
	/** Time for all steps together, without the levels. */
	double hours;
	/** True when there is nothing left to do. */
	final boolean done;

	private final PlayerState state;
	private final QuestLog log;
	/** The highest level the steps up to here ask for, by skill. */
	private final Map<String, Integer> asked = new HashMap<>();

	/** Now is the card of this goal in the advice, or null when it is not in there. */
	GoalPath(CoachData data, Advisor advisor, PlayerState state, String key, Suggestion now)
	{
		this.state = state;
		log = new QuestLog(data, state);
		name = advisor.name(key);
		end = new Step(key.startsWith("skill:") ? "Level 99" : name);
		end.wiki = name;
		done = advisor.isReached(key, state);
		final String id = key.substring(key.indexOf(':') + 1);
		if (key.startsWith("skill:"))
		{
			skill = id;
			addSkill(data.skills.stream().filter(plan -> plan.skill.equals(id)).findFirst().orElseThrow(IllegalStateException::new), advisor.need(key, state, state.xp), now);
			return;
		}
		final Set<String> whole = new LinkedHashSet<>();
		String tasks = null;
		if (key.startsWith("quest:"))
		{
			whole.addAll(log.whole(id));
			why = log.rewards(id);
			addQuests(whole);
			if (!done)
			{
				// The quest itself is at the end.
				final Step last = steps.remove(steps.size() - 1);
				end.hours = last.hours;
				end.levels.putAll(last.levels);
				end.missing.addAll(last.missing);
				end.notes.addAll(last.notes);
				end.notes.remove(why);
				end.note(steps.isEmpty() ? null : log.info(id).tip);
			}
		}
		else
		{
			final CoachData.Goal goal = data.goals.stream().filter(other -> other.id.equals(id)).findFirst().orElseThrow(IllegalStateException::new);
			icon = goal.icon;
			why = goal.why;
			final List<CoachData.Goal> goals = advisor.inOrder(goal, state);
			goals.forEach(part -> advisor.quests(part, state).forEach(quest -> whole.addAll(log.whole(quest))));
			tasks = goal.diary == null ? null : advisor.need(key, state, state.xp).tasks;
			final boolean collect = goal.diary != null && state.diaryTasks.getOrDefault(id, 0) >= goal.diary.tasks;
			if (!done && !collect)
			{
				addQuests(whole);
				goals.subList(0, goals.size() - 1).forEach(part -> steps.add(goal(advisor, part)));
				final Step ready = new Step("Get ready for it");
				addNeeds(ready, advisor, goal);
				if (!ready.levels.isEmpty() || !ready.missing.isEmpty())
				{
					steps.add(ready);
				}
			}
			addCard(end, advisor.card(goal, state));
		}
		hours = Stream.concat(steps.stream(), Stream.of(end)).mapToDouble(step -> step.hours).sum();
		count(whole, tasks, now);
	}

	/** The next level of a skill, and the levels after it that open something. */
	private void addSkill(CoachData.SkillPlan plan, Advisor.Need need, Suggestion now)
	{
		final int level = state.level(skill);
		final int next = now == null ? Advisor.levelFor(need.xp + state.xp.getOrDefault(skill, 0)) : now.level;
		final double left = Math.max(0, Advisor.xpFor(next) - state.xp.getOrDefault(skill, 0));
		end.note("You have level " + level + " now.");
		if (done)
		{
			count(1, "Done", "You have reached this one");
			return;
		}
		if (next < 99)
		{
			final Step step = new Step("Level " + next);
			if (now != null)
			{
				addCard(step, now);
			}
			steps.add(step);
			Advisor.orEmpty(plan.milestones).stream().filter(milestone -> milestone.level > next).sorted(Comparator.comparingInt(milestone -> milestone.level)).forEach(milestone ->
			{
				final Step later = new Step("Level " + milestone.level);
				later.note("For " + milestone.text);
				steps.add(later);
			});
		}
		else if (now != null)
		{
			addCard(end, now);
		}
		why = now == null ? "" : now.why;
		hours = now == null ? 0 : now.hours;
		final double share = 1 - left / Advisor.xpFor(next);
		count(share, percent(share), Advisor.number(left) + " XP to level " + next);
	}

	/** The quests that are left. What can be done now comes first, and the others follow in the usual order. */
	private void addQuests(Set<String> whole)
	{
		final List<String> order = new ArrayList<>(log.all());
		whole.stream().filter(quest -> !log.finished(quest))
			.sorted(Comparator.comparing((String quest) -> !log.ready(quest)).thenComparingInt(order::indexOf)).forEach(quest ->
			{
				final Step step = new Step(log.name(quest));
				step.wiki = step.name;
				step.hours = log.info(quest).hours;
				ask(step, Advisor.orEmpty(log.info(quest).skills));
				askCombat(step, log.info(quest).combat, true);
				askPoints(step, log.info(quest).points);
				final List<String> before = log.before(quest).stream().map(log::name).collect(Collectors.toList());
				step.note(before.isEmpty() ? null : "After " + String.join(", ", before).replaceFirst(", ([^,]*)$", " and $1") + ".");
				if (steps.isEmpty())
				{
					step.note(log.info(quest).tip);
					step.note(log.rewards(quest));
				}
				steps.add(step);
			});
	}

	private Step goal(Advisor advisor, CoachData.Goal goal)
	{
		final Step step = new Step(goal.name);
		addCard(step, advisor.card(goal, state));
		addNeeds(step, advisor, goal);
		return step;
	}

	private void addNeeds(Step step, Advisor advisor, CoachData.Goal goal)
	{
		ask(step, advisor.levels(goal, state));
		if (advisor.isTooHard(goal, state) && !step.levels.isEmpty())
		{
			step.note("Not all of these levels are a must, but they make it doable.");
		}
		askCombat(step, Math.max(goal.combat, goal.adviceCombat), goal.adviceCombat > goal.combat);
		askPoints(step, goal.questPoints);
		Advisor.orEmpty(goal.started).stream().filter(quest -> !log.canStart(quest)).forEach(quest ->
		{
			step.missing.add("a start on " + log.name(quest));
			askPoints(step, log.info(quest).points);
		});
	}

	private static void addCard(Step step, Suggestion card)
	{
		step.wiki = card.wiki;
		step.hours = card.hours;
		step.map = card.map;
		CoachPanel.steps(card.where).forEach(step::note);
		step.note(card.saved);
		step.note(card.kills == null ? null : card.kills + ".");
		step.note(card.costs);
	}

	private void ask(Step step, Map<String, Integer> levels)
	{
		levels.forEach((name, level) ->
		{
			if (level > Math.max(state.level(name), asked.getOrDefault(name, 0)))
			{
				step.levels.put(name, level);
				asked.put(name, level);
			}
		});
	}

	private void askCombat(Step step, int level, boolean advised)
	{
		if (state.combatLevel() < level)
		{
			step.missing.add("combat level " + level + (advised ? " advised" : "") + ", you have " + state.combatLevel());
		}
	}

	private void askPoints(Step step, int points)
	{
		if (state.questPoints < points)
		{
			step.missing.add(points + " quest points, you have " + state.questPoints);
		}
	}

	/** Counts what says the most about how far the player is. */
	private void count(Set<String> whole, String tasks, Suggestion now)
	{
		final long finished = whole.stream().filter(log::finished).count();
		if (done)
		{
			count(1, "Done", "You have reached this one");
		}
		else if (tasks != null)
		{
			final String[] parts = tasks.split(" ");
			count(Double.parseDouble(parts[0]) / Double.parseDouble(parts[2]), parts[0] + " of " + parts[2], tasks);
		}
		else if (finished < whole.size() && (whole.size() > 1 || icon > 0))
		{
			count((double) finished / whole.size(), finished + " of " + whole.size(), finished + " of " + whole.size() + " quests done");
		}
		else if (!asked.isEmpty())
		{
			final double wanted = asked.values().stream().mapToDouble(Advisor::xpFor).sum();
			final double have = asked.entrySet().stream().mapToDouble(e -> Math.min(Advisor.xpFor(e.getValue()), state.xp.getOrDefault(e.getKey(), 0))).sum();
			count(have / wanted, percent(have / wanted), percent(have / wanted) + " of the XP");
		}
		else if (steps.stream().anyMatch(step -> !step.missing.isEmpty()))
		{
			count(0, "Not yet", "Not ready yet");
		}
		else if (now != null && now.part >= 0)
		{
			count(now.part, now.left.length() > LONGEST_LABEL ? percent(now.part) : now.left, now.left);
		}
		else
		{
			count(1, "Ready", "You can do it now");
		}
	}

	private void count(double part, String label, String text)
	{
		this.part = Math.max(0, Math.min(1, part));
		this.label = label;
		this.text = text;
	}

	/** Rounded down, so it only says 100% when that is so. */
	private static String percent(double part)
	{
		return (int) (Math.max(0, Math.min(1, part)) * 100) + "%";
	}

	/** True when there are levels to train, which are not in the time. */
	boolean hasLevels()
	{
		return !asked.isEmpty();
	}
}
