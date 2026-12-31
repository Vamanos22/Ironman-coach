package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The way to a goal: its quests, the goals it needs and its levels, in an order that works. */
class GoalPath
{
	/** Things to show next to their level in one step. */
	private static final int MOST_ON_THE_WAY = 6;
	private static final String SAME = "The same way as before.";
	/** Levels after which a step ends at a round number, and those that are too few for one more step. */
	private static final int LONG = 8;
	/** For this many quests, the things to get are shown. Further ahead is too early to collect them. */
	private static final int BRING_FOR = 3;
	private static final int SHORT = 5;
	/** How many levels the other skills are behind when the account grows along. */
	private static final int BEHIND = 10;
	/** To compare ways to train, enough to make a single run or item not matter. */
	private static final int COMPARE_XP = 200000;
	private static final double CLEARLY_FASTER = 0.9;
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
		/** What to get for a quest, and how. */
		final List<String> bring = new ArrayList<>();
		/** What needs a level that is reached in this step, by that level, and how much more there is. */
		final TreeMap<Integer, List<String>> onTheWay = new TreeMap<>();
		int more;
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
	/** What the player has to wait for, such as a Slayer task, or null. */
	String waiting;
	/** Time for all steps together, without the levels. */
	double hours;
	/** True when there is nothing left to do. */
	final boolean done;

	private final PlayerState state;
	private final QuestLog log;
	/** The highest level the steps up to here ask for, by skill. */
	private final Map<String, Integer> asked = new HashMap<>();
	/** The level in this skill that things need, with what says the most to the player first. */
	private final Map<String, Integer> wanted = new LinkedHashMap<>();

	/** Now is the card of this goal in the advice, or null when it is not in there. Without all, the steps of a skill stop at its next level, which is faster. */
	GoalPath(CoachData data, Advisor advisor, PlayerState state, String key, Suggestion now, boolean all)
	{
		this.state = state;
		log = new QuestLog(data, state);
		name = advisor.name(key);
		end = new Step(key.startsWith("skill:") ? "Level 99" : name);
		end.wiki = key.startsWith("quest:") ? log.wiki(key.substring(6)) : name;
		done = advisor.isReached(key, state);
		final String id = key.substring(key.indexOf(':') + 1);
		if (key.startsWith("skill:"))
		{
			skill = id;
			addSkill(data, advisor, data.skills.stream().filter(plan -> plan.skill.equals(id)).findFirst().orElseThrow(IllegalStateException::new), advisor.need(key, state, state.xp), now, all);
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
				end.note(steps.isEmpty() ? null : log.tip(id));
				end.bring.addAll(log.bring(id));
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
			final Suggestion card = advisor.card(goal, state);
			addCard(end, card);
			final CoachData.Unlock unlock = done ? null : advisor.locked(goal, state);
			if (unlock != null)
			{
				addUnlock(unlock, card);
			}
			end.note(card.tip);
			// Only when nothing else is in the way, because the task is the last thing to wait for.
			waiting = !done && steps.stream().allMatch(step -> step.name.equals(unlock == null ? null : unlock.name)) ? card.waiting : null;
			if (waiting != null)
			{
				(steps.isEmpty() ? end : steps.get(0)).missing.add(waiting);
			}
		}
		hours = Stream.concat(steps.stream(), Stream.of(end)).mapToDouble(step -> step.hours).sum();
		count(whole, tasks, now);
	}

	/** The next level of a skill, and then every level where the way to train changes, with what opens on the way. */
	private void addSkill(CoachData data, Advisor advisor, CoachData.SkillPlan plan, Advisor.Need need, Suggestion now, boolean whole)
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
		addWanted(data, advisor, plan);
		final Step step = new Step("Level " + level + " to " + next);
		if (now != null)
		{
			addCard(step, now);
			now.faster.forEach(step::note);
		}
		addOnTheWay(step, level, next);
		steps.add(step);
		if (whole)
		{
			addLater(data, advisor, plan, next);
		}
		end.hours = steps.stream().allMatch(other -> other.hours > 0) ? steps.stream().mapToDouble(other -> other.hours).sum() : 0;
		end.note(end.hours > 0 && steps.size() > 1 ? "The time is for all steps together, when your other skills and your quests grow along." : null);
		why = now == null ? "" : now.why;
		hours = now == null ? 0 : now.hours;
		final double share = 1 - left / Advisor.xpFor(next);
		count(share, percent(share), Advisor.number(left) + " XP to level " + next);
	}

	/** What needs a level in this skill and is not done yet, by level. What says the most to the player comes first. */
	private void addWanted(CoachData data, Advisor advisor, CoachData.SkillPlan plan)
	{
		final List<CoachData.Goal> goals = data.goals.stream().filter(goal -> !Advisor.isDone(goal, state))
			.sorted(Comparator.comparing((CoachData.Goal goal) -> !state.isGoal("goal:" + goal.id)).thenComparing(goal -> goal.diary != null)).collect(Collectors.toList());
		goals.stream().filter(goal -> state.isGoal("goal:" + goal.id)).forEach(goal -> addWanted(advisor.required(goal), goal.name));
		log.all().stream().filter(quest -> state.isGoal("quest:" + quest)).forEach(quest -> addWanted(log.skills(quest), log.name(quest)));
		Advisor.orEmpty(plan.milestones).forEach(milestone -> addWanted(Collections.singletonMap(skill, milestone.level), milestone.text));
		goals.stream().filter(goal -> goal.diary == null).forEach(goal -> addWanted(advisor.required(goal), goal.name));
		log.all().stream().filter(quest -> !log.finished(quest)).forEach(quest -> addWanted(log.skills(quest), log.name(quest)));
		goals.stream().filter(goal -> goal.diary != null).forEach(goal -> addWanted(advisor.required(goal), goal.name));
	}

	private void addWanted(Map<String, Integer> levels, String name)
	{
		if (levels.containsKey(skill))
		{
			wanted.putIfAbsent(name, levels.get(skill));
		}
	}

	/** Puts what needs one of the levels after the first one up to the last one in a step. */
	private void addOnTheWay(Step step, int from, int to)
	{
		final List<String> names = wanted.entrySet().stream().filter(e -> e.getValue() > from && e.getValue() <= to).map(Map.Entry::getKey).collect(Collectors.toList());
		names.stream().limit(MOST_ON_THE_WAY).forEach(name -> step.onTheWay.computeIfAbsent(wanted.get(name), k -> new ArrayList<>()).add(name));
		step.more = Math.max(0, names.size() - MOST_ON_THE_WAY);
	}

	/** The way to train for every level after this one, for an account that grows along: its other skills are a little behind, and the quests for those levels are done. */
	private void addLater(CoachData data, Advisor advisor, CoachData.SkillPlan plan, int from)
	{
		final Set<Integer> used = new HashSet<>(Collections.singleton(Advisor.COINS));
		plan.methods.stream().flatMap(method -> Advisor.orEmpty(method.materials).stream()).forEach(material ->
		{
			used.addAll(material.items);
			Advisor.orEmpty(material.from).forEach(part -> used.addAll(part.items));
		});
		final PlayerState later = state.later(used);
		// Hitpoints comes along with combat, so a time of its own says nothing.
		final boolean timed = !"HITPOINTS".equals(skill);
		final Map<Integer, Training> ways = new HashMap<>();
		final TreeMap<Integer, String> changes = new TreeMap<>();
		Training old = null;
		for (int level = from; level < 99; level++)
		{
			grow(data, later, level);
			final Training fastest = advisor.fastest(plan, level, COMPARE_XP, later);
			final Training same = old == null ? null : advisor.at(old.method, level, COMPARE_XP, later);
			// The same way goes on until something is clearly faster.
			old = same == null || fastest.hours < same.hours * CLEARLY_FASTER ? fastest : same;
			ways.put(level, old);
			final String title = old == null ? "" : advisor.nameOf(old, later) + ".";
			if (changes.isEmpty() || !changes.lastEntry().getValue().equals(title))
			{
				changes.put(level, title);
			}
		}
		// A long step ends at a round number, when there is something to reach on both sides of it.
		for (int level = (from / 10 + 1) * 10; level < 99; level += 10)
		{
			final int start = changes.floorKey(level);
			final Integer next = changes.higherKey(level);
			final int stop = next == null ? 99 : next;
			if (level - start >= LONG && stop - level >= SHORT && isWanted(start, level) && isWanted(level, stop))
			{
				changes.put(level, SAME);
			}
		}
		for (Map.Entry<Integer, String> change : changes.entrySet())
		{
			final int start = change.getKey();
			final Integer next = changes.higherKey(start);
			final int stop = next == null ? 99 : next;
			final Step step = new Step("Level " + start + " to " + stop);
			step.note(change.getValue());
			final String needs = ways.get(start) == null || change.getValue().equals(SAME) ? "" : advisor.needs(ways.get(start).method, state);
			step.note(needs.isEmpty() ? null : "Needs " + needs + ".");
			for (int level = start; level < stop && timed; level++)
			{
				step.hours += ways.get(level) == null ? 0 : ways.get(level).hours * (Advisor.xpFor(level + 1) - Advisor.xpFor(level)) / COMPARE_XP;
			}
			addOnTheWay(step, start, stop);
			steps.add(step);
		}
	}

	private boolean isWanted(int from, int to)
	{
		return wanted.values().stream().anyMatch(level -> level > from && level <= to);
	}

	private void grow(CoachData data, PlayerState later, int level)
	{
		data.skills.forEach(plan -> later.levels.merge(plan.skill, level - BEHIND, Math::max));
		later.levels.put(skill, level);
		for (String quest : log.all())
		{
			final CoachData.QuestInfo info = log.info(quest);
			if (later.finishedQuests.containsAll(Advisor.orEmpty(info.quests)) && later.combatLevel() >= info.combat
				&& log.skills(quest).entrySet().stream().allMatch(e -> later.level(e.getKey()) >= e.getValue()))
			{
				later.finishedQuests.add(quest);
			}
		}
	}

	/** The quests that are left. What can be done now comes first, and the others follow in the usual order. */
	private void addQuests(Set<String> whole)
	{
		final List<String> order = new ArrayList<>(log.all());
		whole.stream().filter(quest -> !log.finished(quest))
			.sorted(Comparator.comparing((String quest) -> !log.ready(quest)).thenComparingInt(order::indexOf)).forEach(quest ->
			{
				final Step step = new Step(log.name(quest));
				step.wiki = log.wiki(quest);
				step.hours = log.info(quest).hours;
				ask(step, log.skills(quest));
				askCombat(step, log.info(quest).combat, true);
				askPoints(step, log.info(quest).points);
				final List<String> before = log.before(quest).stream().map(log::name).collect(Collectors.toList());
				step.note(before.isEmpty() ? null : "After " + String.join(", ", before).replaceFirst(", ([^,]*)$", " and $1") + ".");
				if (steps.isEmpty())
				{
					step.note(log.tip(quest));
					step.note(log.rewards(quest));
				}
				if (steps.size() < BRING_FOR)
				{
					step.bring.addAll(log.bring(quest));
				}
				steps.add(step);
			});
	}

	/** Moves what has to be opened from the goal to a step of its own. */
	private void addUnlock(CoachData.Unlock unlock, Suggestion card)
	{
		final Step step = new Step(unlock.name);
		step.wiki = unlock.key;
		step.map = card.map;
		step.hours = Advisor.hours(unlock, state);
		step.note(unlock.text(state));
		steps.add(step);
		end.hours = Math.max(0, end.hours - step.hours);
		final List<String> parts = CoachPanel.steps(card.where);
		end.notes.removeAll(parts.subList(0, parts.size() - 1));
	}

	private Step goal(Advisor advisor, CoachData.Goal goal)
	{
		final Step step = new Step(goal.name);
		final Suggestion card = advisor.card(goal, state);
		addCard(step, card);
		if (card != null && card.waiting != null)
		{
			step.note(CoachPanel.capital(card.waiting) + ".");
		}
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
		else if (!steps.isEmpty())
		{
			// Something else comes first, such as the dragon harpoon for a crystal one.
			final String left = steps.size() + (steps.size() == 1 ? " step" : " steps");
			count(0, left, left + " to go");
		}
		else if (waiting != null)
		{
			count(1, "Waiting", CoachPanel.capital(waiting));
		}
		else
		{
			count(1, "Ready", end.bring.isEmpty() ? "You can do it now" : "Only the items are left");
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
