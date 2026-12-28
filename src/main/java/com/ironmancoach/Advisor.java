package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Ranks what the account should do next. A goal that is ready scores on its value against the time it takes, and
 * goals from the same place are counted together. A goal that is not ready passes its value on to whatever blocks
 * it: a level, a quest or another goal.
 */
class Advisor
{
	private static final double QUEST_HOURS = 3;
	private static final double PASS_ON = 0.6;
	/** Share of a goal's value that goes to levels that are recommended but not required. */
	private static final double PASS_ON_ADVICE = 0.35;
	/** How much the other goals of a place add to its best one. */
	private static final double ALSO = 0.35;
	private static final double ON_TASK = 1.6;
	private static final double OFF_TASK = 0.4;
	private static final double PINNED = 3;
	private static final double PER_ADVICE_MISSING = 0.85;
	/** What an item for training is still worth when the skill is nearly done. */
	private static final double TRAINED = 0.05;
	private static final int BASE_SKILL_VALUE = 25;
	private static final int MAX_METHODS = 3;

	private final CoachData data;
	private final Map<String, CoachData.Source> sources = new HashMap<>();

	Advisor(CoachData data)
	{
		this.data = data;
		data.sources.forEach(source -> sources.put(source.id, source));
	}

	private static class Demand
	{
		double value;
		int level;
		/** True once the player's own goal asked for this level; that one is then the target. */
		boolean pinned;
		final List<String> reasons = new ArrayList<>();

		void add(double value, String reason)
		{
			this.value = Math.max(this.value, value) + (reasons.isEmpty() || reasons.contains(reason) ? 0 : 5);
			if (!reasons.contains(reason))
			{
				reasons.add(reason);
			}
		}
	}

	/** Everything one call to advise works with. */
	private static class Work
	{
		final PlayerState state;
		final Mode mode;
		final Map<String, CoachData.Goal> open = new LinkedHashMap<>();
		final Map<String, Demand> levels = new HashMap<>();
		final Map<String, Demand> quests = new LinkedHashMap<>();
		final Map<String, Double> bonus = new HashMap<>();
		final List<Suggestion> ready = new ArrayList<>();
		final List<Suggestion> locked = new ArrayList<>();

		Work(PlayerState state, Mode mode)
		{
			this.state = state;
			this.mode = mode;
		}
	}

	List<Suggestion> advise(PlayerState state, Mode mode)
	{
		final Work work = new Work(state, mode);
		for (CoachData.Goal goal : data.goals)
		{
			if (!isDone(goal, state) && !state.hidden.contains(key(goal)))
			{
				work.open.put(goal.id, goal);
			}
		}

		final List<CoachData.Goal> playable = new ArrayList<>();
		for (CoachData.Goal goal : work.open.values())
		{
			if (!passOnBlockers(goal, work))
			{
				playable.add(goal);
			}
		}
		playable.stream().filter(goal -> mode.accepts(mode(goal))).forEach(goal -> work.ready.add(goalSuggestion(goal, work)));

		final List<Suggestion> result = combine(work.ready);
		if (mode == Mode.ALL || mode == Mode.ACTIVE)
		{
			work.quests.forEach((quest, demand) ->
			{
				if (!state.hidden.contains("quest:" + quest))
				{
					result.add(questSuggestion(quest, demand, state));
				}
			});
			result.addAll(combineLocked(work.locked));
		}
		for (CoachData.SkillPlan plan : data.skills)
		{
			final Suggestion suggestion = skillSuggestion(plan, state, work.levels.get(plan.skill), mode);
			if (suggestion != null && !state.hidden.contains(suggestion.key))
			{
				result.add(suggestion);
			}
		}

		result.sort(Comparator.comparingDouble((Suggestion s) -> s.score).reversed());
		return result;
	}

	private static String key(CoachData.Goal goal)
	{
		return "goal:" + goal.id;
	}

	private String mode(CoachData.Goal goal)
	{
		return goal.source == null ? goal.mode : sources.get(goal.source).mode;
	}

	private static double value(CoachData.Goal goal, PlayerState state)
	{
		if (key(goal).equals(state.pinned))
		{
			return goal.value * PINNED;
		}
		return goal.training == null ? goal.value
			: goal.value * Math.max(TRAINED, 1 - (double) state.xp.getOrDefault(goal.training, 0) / xpFor(99));
	}

	/** Passes the value of a goal on to what blocks it. Returns whether anything does. */
	private boolean passOnBlockers(CoachData.Goal goal, Work work)
	{
		final PlayerState state = work.state;
		final CoachData.Source source = sources.get(goal.source);
		final double value = value(goal, state);
		final double passed = value * PASS_ON;
		final List<String> missing = new ArrayList<>();

		final Map<String, Integer> skills = new LinkedHashMap<>(orEmpty(goal.skills));
		final List<String> quests = new ArrayList<>(orEmpty(goal.quests));
		if (source != null)
		{
			orEmpty(source.skills).forEach((skill, level) -> skills.merge(skill, level, Math::max));
			quests.addAll(orEmpty(source.quests));
			orEmpty(source.adviceSkills).forEach((skill, level) ->
			{
				if (state.level(skill) < level)
				{
					addLevel(work, skill, level, value * PASS_ON_ADVICE, source.name, goal);
				}
			});
		}

		skills.forEach((skill, level) ->
		{
			if (state.level(skill) < level)
			{
				missing.add(level + " " + skillName(skill) + " (you have " + state.level(skill) + ")");
				addLevel(work, skill, level, passed, goal.name, goal);
			}
		});
		orEmpty(goal.wear).forEach((skill, level) ->
		{
			if (state.level(skill) < level && skills.getOrDefault(skill, 0) < level)
			{
				missing.add(level + " " + skillName(skill) + " to use it (you have " + state.level(skill) + ")");
				addLevel(work, skill, level, passed, "using " + goal.name, goal);
			}
		});
		for (String quest : quests)
		{
			if (!state.finishedQuests.contains(quest))
			{
				missing.add(questName(quest));
				work.quests.computeIfAbsent(quest, k -> new Demand()).add(passed, goal.name);
			}
		}
		for (String need : orEmpty(goal.needs))
		{
			final CoachData.Goal needed = work.open.get(need);
			if (needed != null)
			{
				missing.add(needed.name);
				work.bonus.merge(need, passed / 4, Double::sum);
			}
		}

		if (missing.isEmpty())
		{
			return false;
		}
		final Suggestion s = new Suggestion();
		s.type = Suggestion.Type.LOCKED;
		s.key = key(goal);
		s.title = goal.name;
		s.icon = goal.icon;
		s.wiki = goal.name;
		s.where = source == null ? goal.where : source.name + ".";
		s.why = goal.why;
		s.tip = goal.tip;
		s.map = source == null ? goal.map : source.map;
		s.source = goal.source;
		s.missing.addAll(missing);
		s.checked = true;
		// Closest first: fewer things missing beats more value.
		s.score = value / (1.0 + missing.size()) / 100;
		work.locked.add(s);
		return true;
	}

	static boolean isDone(CoachData.Goal goal, PlayerState state)
	{
		if (goal.varbits != null)
		{
			return state.varbits.containsAll(goal.varbits);
		}
		return missingParts(goal, state).isEmpty();
	}

	private static List<CoachData.Part> missingParts(CoachData.Goal goal, PlayerState state)
	{
		return orEmpty(goal.parts).stream().filter(part -> !state.owns(part.items)).collect(Collectors.toList());
	}

	private static void addLevel(Work work, String skill, int level, double value, String reason, CoachData.Goal goal)
	{
		final Demand demand = work.levels.computeIfAbsent(skill, k -> new Demand());
		final boolean pinned = key(goal).equals(work.state.pinned);
		if (demand.pinned && !pinned)
		{
			return;
		}
		// Aim for the nearest level first; later ones follow once it is reached.
		if (demand.level == 0 || pinned && !demand.pinned || level < demand.level)
		{
			demand.pinned = pinned;
			demand.level = level;
			demand.value = 0;
			demand.reasons.clear();
			demand.add(value, reason);
		}
		else if (level == demand.level)
		{
			demand.add(value, reason);
		}
	}

	private Suggestion goalSuggestion(CoachData.Goal goal, Work work)
	{
		final PlayerState state = work.state;
		final CoachData.Source source = sources.get(goal.source);
		final List<CoachData.Part> left = missingParts(goal, state);
		final Suggestion s = new Suggestion();
		s.type = Suggestion.Type.ITEM;
		s.key = key(goal);
		s.title = goal.name;
		if (goal.parts != null && goal.parts.size() > 1)
		{
			s.title += " (" + (goal.parts.size() - left.size()) + "/" + goal.parts.size() + ")";
		}
		s.where = source == null ? goal.where : source.name + ".";
		s.why = goal.why;
		s.tip = goal.tip;
		s.icon = goal.icon;
		s.wiki = goal.name;
		s.map = source == null ? goal.map : source.map;
		s.source = goal.source;
		s.hours = goal.hours;

		double factor = 1;
		if (source != null)
		{
			final double kills = kills(goal, left);
			final Double own = state.pace.get(source.id);
			s.ownPace = own != null;
			if (kills > 0)
			{
				s.hours += kills / (own != null ? own : source.perHour);
				final Integer kc = state.killCounts.get(source.id);
				s.kills = "About " + number(kills) + " " + (source.unit == null ? "kills" : source.unit) + (goal.inOrder && source.unit != null ? " to go" : " on average") + (kc == null ? "" : " (your count: " + number(kc) + ")") + luck(goal, left, kc);
			}
			factor = checkAdvice(source, state, s) * checkTask(source, state, s);
		}

		for (CoachData.Step step : orEmpty(goal.steps))
		{
			if (!state.owns(step.items))
			{
				s.where = "Now: " + step.name + ". " + step.where;
				break;
			}
			s.hours = Math.max(1, s.hours - step.hours);
			s.kills = null;
		}

		s.score = score(value(goal, state) + work.bonus.getOrDefault(goal.id, 0.0), s.hours) * factor;
		return s;
	}

	/** How many players would have had it by now, or an empty text when that says nothing. */
	static String luck(CoachData.Goal goal, List<CoachData.Part> left, Integer kc)
	{
		// Parts in order are bought or guaranteed, so luck does not come into it.
		if (kc == null || goal.inOrder || goal.guaranteed || left.stream().anyMatch(part -> part.rate <= 1))
		{
			return "";
		}
		double without = 1;
		for (CoachData.Part part : left)
		{
			without *= Math.pow(1 - 1 / part.rate, kc);
		}
		final long percent = Math.min(99, Math.round((1 - without) * 100));
		return percent < 1 ? "" : ". By now " + percent + "% of players have " + (left.size() > 1 ? "at least one of these" : "it")
			+ (percent >= 75 ? ", so you are unlucky" : "");
	}

	/** Average number of completions to get every missing part. */
	private static double kills(CoachData.Goal goal, List<CoachData.Part> left)
	{
		final double[] rates = left.stream().mapToDouble(part -> part.rate).filter(rate -> rate > 0).sorted().toArray();
		double kills = 0;
		for (int i = 0; i < rates.length; i++)
		{
			// Any order: with n parts left the next one comes n times as fast.
			kills += goal.inOrder ? rates[i] : rates[i] / (i + 1);
		}
		return kills;
	}

	private static double checkAdvice(CoachData.Source source, PlayerState state, Suggestion s)
	{
		s.checked = true;
		orEmpty(source.adviceSkills).forEach((skill, level) ->
		{
			if (state.level(skill) < level)
			{
				s.advised.add(level + " " + skillName(skill) + " (you have " + state.level(skill) + ")");
			}
		});
		for (CoachData.Gear gear : orEmpty(source.adviceGear))
		{
			if (!state.canUse(gear.items))
			{
				s.advised.add(gear.name);
			}
		}
		return Math.pow(PER_ADVICE_MISSING, s.advised.size());
	}

	private static double checkTask(CoachData.Source source, PlayerState state, Suggestion s)
	{
		if (source.tasks == null)
		{
			return 1;
		}
		if (state.slayerTask != null && source.tasks.stream().anyMatch(state.slayerTask.toLowerCase()::contains))
		{
			s.why = "You are on this Slayer task! " + s.why;
			return ON_TASK;
		}
		if (source.taskOnly)
		{
			s.waiting = "waiting for a " + source.tasks.get(0) + " task";
			return OFF_TASK;
		}
		return 1;
	}

	/** Goals from the same place become one suggestion, led by the best of them. */
	private List<Suggestion> combine(List<Suggestion> ready)
	{
		final Map<String, Suggestion> best = new LinkedHashMap<>();
		ready.sort(Comparator.comparingDouble((Suggestion s) -> s.score).reversed());
		for (Suggestion s : ready)
		{
			final CoachData.Goal goal = goal(s.key);
			final Suggestion lead = best.putIfAbsent(goal.source == null ? s.key : goal.source, s);
			if (lead != null)
			{
				lead.also.add(s.title);
				lead.score += s.score * ALSO;
			}
		}
		return new ArrayList<>(best.values());
	}

	private List<Suggestion> combineLocked(List<Suggestion> locked)
	{
		final Map<String, Suggestion> best = new LinkedHashMap<>();
		locked.sort(Comparator.comparingDouble((Suggestion s) -> s.score).reversed());
		for (Suggestion s : locked)
		{
			final CoachData.Goal goal = goal(s.key);
			final Suggestion lead = best.putIfAbsent(goal.source == null ? s.key : goal.source + s.missing, s);
			if (lead != null)
			{
				lead.also.add(s.title);
			}
		}
		return new ArrayList<>(best.values());
	}

	private CoachData.Goal goal(String key)
	{
		return data.goals.stream().filter(goal -> key(goal).equals(key)).findFirst().orElseThrow(IllegalStateException::new);
	}

	private static Suggestion questSuggestion(String quest, Demand demand, PlayerState state)
	{
		final Suggestion s = new Suggestion();
		final String name = questName(quest);
		s.type = Suggestion.Type.QUEST;
		s.key = "quest:" + quest;
		s.title = name;
		s.where = "Follow the steps with the Quest Helper plugin.";
		s.why = "Needed for: " + shortList(demand.reasons) + ".";
		s.wiki = name;
		s.hours = QUEST_HOURS;
		s.score = score(demand.value * (s.key.equals(state.pinned) ? PINNED : 1), s.hours);
		return s;
	}

	private static Suggestion skillSuggestion(CoachData.SkillPlan plan, PlayerState state, Demand demand, Mode mode)
	{
		final int level = state.level(plan.skill);
		if (level >= 99)
		{
			return null;
		}

		final List<CoachData.Method> methods = plan.methods.stream()
			.filter(method -> mode.accepts(method.mode) && unlocked(method, level, state))
			.collect(Collectors.toList());
		if (methods.isEmpty())
		{
			return null;
		}

		int target = 99;
		double value = BASE_SKILL_VALUE;
		String why = "Next step towards 99.";
		for (CoachData.Milestone milestone : orEmpty(plan.milestones))
		{
			if (milestone.level > level)
			{
				target = milestone.level;
				value = milestone.value;
				why = "Level " + target + ": " + milestone.text + ".";
				break;
			}
		}
		if (demand != null && (demand.pinned || demand.value > value || demand.level < target))
		{
			target = demand.level;
			value = demand.value;
			why = "Level " + target + " for: " + shortList(demand.reasons) + ".";
		}

		final Suggestion s = new Suggestion();
		final int xpLeft = Math.max(1, xpFor(target) - state.xp.getOrDefault(plan.skill, 0));
		// Fastest from where the player stands: gathering what is missing counts as well.
		methods.sort(Comparator.comparingDouble(method -> hours(method, xpLeft, state)));
		final CoachData.Method best = methods.get(0);
		s.type = Suggestion.Type.SKILL;
		s.key = "skill:" + plan.skill;
		s.skill = plan.skill;
		s.title = skillName(plan.skill) + " " + level + " to " + target;
		s.where = best.name + ", about " + rate(best, xpLeft, state) + ".";
		s.why = why;
		s.tip = number(xpLeft) + " XP to go.";
		s.materials.addAll(materials(best, xpLeft, state));
		plan.methods.stream()
			.filter(method -> method.quest != null && !state.finishedQuests.contains(method.quest))
			.filter(method -> hours(method, xpLeft, state) < hours(best, xpLeft, state) && level >= method.level && mode.accepts(method.mode))
			.max(Comparator.comparingInt(method -> method.xph))
			.ifPresent(method -> s.tip += " Faster after " + questName(method.quest) + ": " + method.name + ".");
		for (CoachData.Method other : methods.subList(1, Math.min(MAX_METHODS, methods.size())))
		{
			final List<String> needed = materials(other, xpLeft, state);
			s.also.add(other.name + ", " + rate(other, xpLeft, state)
				+ (needed.isEmpty() ? "" : ": " + String.join(", ", needed)));
		}
		s.wiki = skillName(plan.skill) + " training";
		s.map = best.map;
		s.source = best.source;
		s.hours = hours(best, xpLeft, state);
		addGathering(best, xpLeft, state, s);
		s.score = score(value * (s.key.equals(state.pinned) ? PINNED : 1), s.hours);
		return s;
	}

	private static boolean unlocked(CoachData.Method method, int level, PlayerState state)
	{
		return level >= method.level && (method.until == 0 || level <= method.until)
			&& (method.quest == null || state.finishedQuests.contains(method.quest))
			&& orEmpty(method.skills).entrySet().stream().allMatch(e -> state.level(e.getKey()) >= e.getValue());
	}

	/** Hours to the target, with gathering what the player does not have yet. */
	private static double hours(CoachData.Method method, int xpLeft, PlayerState state)
	{
		double hours = (double) xpLeft / method.xph;
		if (!method.allIn)
		{
			for (CoachData.Material material : orEmpty(method.materials))
			{
				if (material.perHour > 0)
				{
					hours += missing(method, material, xpLeft, state) / material.perHour;
				}
			}
		}
		return hours;
	}

	private static double missing(CoachData.Method method, CoachData.Material material, int xpLeft, PlayerState state)
	{
		return Math.max(0, Math.ceil(Math.ceil(xpLeft / method.xp) * material.amount) - state.count(material.items));
	}

	private static String rate(CoachData.Method method, int xpLeft, PlayerState state)
	{
		final long thousands = Math.round(xpLeft / hours(method, xpLeft, state) / 1000);
		final boolean gathering = method.materials != null && !method.allIn
			&& method.materials.stream().anyMatch(m -> m.perHour > 0 && missing(method, m, xpLeft, state) > 0);
		return Math.max(1, thousands) + "k XP per hour" + (gathering || method.allIn ? " with gathering" : "");
	}

	/** Tells where the missing materials come from; the first one is the next step when this skill is the goal. */
	private static void addGathering(CoachData.Method method, int xpLeft, PlayerState state, Suggestion s)
	{
		boolean first = true;
		for (CoachData.Material material : orEmpty(method.materials))
		{
			final double missing = missing(method, material, xpLeft, state);
			if (missing <= 0 || material.where == null)
			{
				continue;
			}
			s.gathering.add(number(missing) + " " + material.name + ": " + material.where
				+ (material.perHour > 0 ? ", about " + number(Math.max(1, missing / material.perHour)) + " h" : ""));
			if (first && s.key.equals(state.pinned))
			{
				s.where = "Now: get " + number(missing) + " " + material.name + ". Then " + s.where;
				if (material.map != null)
				{
					s.map = material.map;
				}
			}
			first = false;
		}
	}

	private static List<String> materials(CoachData.Method method, int xpLeft, PlayerState state)
	{
		final List<String> lines = new ArrayList<>();
		if (method.xp <= 0)
		{
			return lines;
		}
		final long actions = (long) Math.ceil(xpLeft / method.xp);
		if (method.unit != null)
		{
			lines.add(number(actions) + " " + method.unit);
		}
		for (CoachData.Material material : orEmpty(method.materials))
		{
			final int have = state.count(material.items);
			lines.add(number(Math.ceil(actions * material.amount)) + " " + material.name
				+ (have > 0 ? " (you have " + number(have) + ")" : ""));
		}
		return lines;
	}

	private static double score(double value, double hours)
	{
		return value / Math.sqrt(hours + 4);
	}

	/** Total xp needed for a level. */
	static int xpFor(int level)
	{
		double points = 0;
		for (int i = 1; i < level; i++)
		{
			points += Math.floor(i + 300 * Math.pow(2, i / 7.0));
		}
		return (int) Math.floor(points / 4);
	}

	private static String number(double value)
	{
		return String.format("%,d", Math.round(value));
	}

	private static String shortList(List<String> names)
	{
		final int max = 3;
		return names.size() <= max ? String.join(", ", names)
			: String.join(", ", names.subList(0, max)) + " and " + (names.size() - max) + " more";
	}

	static int levelFor(int xp)
	{
		int level = 1;
		while (level < 99 && xpFor(level + 1) <= xp)
		{
			level++;
		}
		return level;
	}

	/** What a goal still needs. */
	static class Need
	{
		String name;
		int xp;
		int quests;
		boolean done;
	}

	/** Counts what is left for the goal with this key, using the given xp. Null when it is not an item goal. */
	Need need(String key, PlayerState state, Map<String, Integer> xp)
	{
		final CoachData.Goal goal = data.goals.stream().filter(g -> key(g).equals(key)).findFirst().orElse(null);
		if (goal == null)
		{
			return null;
		}
		final CoachData.Source source = sources.get(goal.source);
		final Map<String, Integer> skills = new HashMap<>(orEmpty(goal.skills));
		final List<String> quests = new ArrayList<>(orEmpty(goal.quests));
		if (source != null)
		{
			orEmpty(source.skills).forEach((skill, level) -> skills.merge(skill, level, Math::max));
			quests.addAll(orEmpty(source.quests));
		}
		final Need need = new Need();
		need.name = goal.name;
		skills.forEach((skill, level) -> need.xp += Math.max(0, xpFor(level) - xp.getOrDefault(skill, 0)));
		need.quests = (int) quests.stream().filter(quest -> !state.finishedQuests.contains(quest)).count();
		need.done = isDone(goal, state);
		return need;
	}

	static String skillName(String skill)
	{
		return skill.charAt(0) + skill.substring(1).toLowerCase();
	}

	private static String questName(String quest)
	{
		final StringBuilder name = new StringBuilder();
		for (String word : quest.replace("__", "_-_").split("_"))
		{
			if (name.length() > 0)
			{
				name.append(' ');
			}
			final boolean keep = word.matches("[IVX]+") || word.length() < 2;
			final boolean small = name.length() > 0 && word.matches("OF|THE|FOR|WITH|FROM|IN|TO");
			name.append(keep ? word : small ? word.toLowerCase() : word.charAt(0) + word.substring(1).toLowerCase());
		}
		return name.toString();
	}

	private static <T> List<T> orEmpty(List<T> list)
	{
		return list == null ? Collections.emptyList() : list;
	}

	private static Map<String, Integer> orEmpty(Map<String, Integer> map)
	{
		return map == null ? Collections.emptyMap() : map;
	}
}
