package com.ironmancoach;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ranks what the account should do next. A goal that is ready scores on its value against the time it takes, and
 * goals from the same place are counted together. A goal that is not ready passes its value on to whatever blocks
 * it: a level, a quest or another goal.
 */
class Advisor
{
	private static final double PASS_ON = 0.6;
	/** Share of a goal's value that goes to levels that are recommended but not required. */
	private static final double PASS_ON_ADVICE = 0.35;
	/** How much the other goals of a place add to its best one. */
	private static final double ALSO = 0.35;
	private static final double ON_TASK = 1.6;
	private static final double OFF_TASK = 0.4;
	private static final double PINNED = 3;
	/** Puts the steps of the player's own goal above everything else, however long they take. */
	private static final double FIRST = 1000;
	/** What is left of the value of a goal for every phase it is too far ahead. */
	private static final double LATER = 0.5;
	/** How much of what other goals want from a skill counts for its nearest level. */
	private static final double BACKLOG = 0.15;
	private static final double MOST_BACKLOG = 40;
	/** From this level on combat is trained along with Slayer, because crabs give no Slayer XP. */
	private static final int SLAYER_FROM = 60;
	private static final List<String> MELEE = Arrays.asList("ATTACK", "STRENGTH", "DEFENCE");
	/** What is left of the value of a combat skill that Slayer trains as well. */
	private static final double ALONG = 0.4;
	/** Skills that take little time a day, and so should not fall behind the rest. */
	private static final List<String> KEEP_UP = Arrays.asList("FARMING", "HERBLORE", "CONSTRUCTION", "AGILITY");
	private static final int BEHIND = 5;
	private static final double PER_LEVEL_BEHIND = 3;
	private static final double PER_ADVICE_MISSING = 0.85;
	/** What an item for training is still worth when the skill is nearly done. */
	private static final double TRAINED = 0.05;
	/** Share of the value of a quest that goes to the quests before it. */
	private static final double PASS_ON_QUEST = 0.85;
	/** Average number of levels below the advice at which a goal is too early for the account. */
	private static final int TOO_EARLY = 12;
	/** How many quests of the growing path are suggested, and how far ahead their levels count. */
	private static final int PATH = 5;
	private static final int PATH_AHEAD = 15;
	private static final int PATH_LEVELS = 12;
	private static final int PATH_VALUE = 95;
	private static final int PATH_STEP = 7;
	/** From this level on a skill can go straight to its goal; below it, it goes up in steps of ten. */
	private static final int GROWN = 70;
	private static final int BASE_SKILL_VALUE = 25;
	private static final int MAX_METHODS = 3;
	private static final int MAX_LATER = 2;
	static final int COINS = 995;
	/** How many levels ahead a quest is judged by the time it saves, and in what steps. */
	private static final int LEVELS_AHEAD = 25;
	private static final int LEVELS_STEP = 5;
	/** Value of a quest that makes training faster: a start, more for every hour it saves, and the most it can be. */
	private static final double FASTER = 20;
	private static final double PER_HOUR_SAVED = 10;
	private static final double MOST_FASTER = 70;
	/** How far below his level a player looks for materials he can gather. */
	private static final int LOWER_KIND = 10;
	/** Half-made things count from this part of the XP that is still needed. */
	private static final double WORTH_FINISHING = 0.05;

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
		/** What goals that need a higher level add up to. */
		double later;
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
		/** The goal the player picked, and the goals that one needs. */
		final Set<String> own = new HashSet<>();
		/** The first phase of the game with something left to get. */
		int phase;
		final List<Suggestion> ready = new ArrayList<>();
		final List<Suggestion> locked = new ArrayList<>();
		final QuestLog log;

		Work(CoachData data, PlayerState state, Mode mode)
		{
			this.log = new QuestLog(data, state);
			this.state = state;
			this.mode = mode;
		}
	}

	List<Suggestion> advise(PlayerState state, Mode mode)
	{
		final Work work = new Work(data, state, mode);
		for (CoachData.Goal goal : data.goals)
		{
			if (!isDone(goal, state) && !state.hidden.contains(key(goal)))
			{
				work.open.put(goal.id, goal);
			}
		}

		work.open.values().stream().filter(goal -> key(goal).equals(state.pinned)).findFirst().ifPresent(goal -> addOwn(goal, work));
		work.phase = work.open.values().stream().mapToInt(goal -> goal.phase).filter(phase -> phase > 0).min().orElse(0);

		final List<CoachData.Goal> playable = new ArrayList<>();
		for (CoachData.Goal goal : work.open.values())
		{
			if (!passOnBlockers(goal, work))
			{
				playable.add(goal);
			}
		}
		playable.stream().filter(goal -> mode.accepts(mode(goal))).forEach(goal -> work.ready.add(goalSuggestion(goal, work)));

		if (mode == Mode.ALL || mode == Mode.ACTIVE)
		{
			fasterTraining(work);
		}
		resolveQuests(work);
		final Map<String, Double> path = growingPath(work);

		final List<Suggestion> result = combine(work.ready);
		if (mode == Mode.ALL || mode == Mode.ACTIVE)
		{
			final Set<String> quests = new LinkedHashSet<>(path.keySet());
			quests.addAll(work.quests.keySet());
			for (String quest : quests)
			{
				if (state.hidden.contains("quest:" + quest))
				{
					continue;
				}
				if (work.log.ready(quest))
				{
					result.add(questSuggestion(quest, work.quests.get(quest), path.getOrDefault(quest, 0.0), work));
				}
				else if (("quest:" + quest).equals(state.pinned))
				{
					result.add(lockedQuest(quest, work));
				}
			}
			result.addAll(combineLocked(work.locked));
		}
		combatToSlayer(work);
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

	private static double value(CoachData.Goal goal, Work work)
	{
		final PlayerState state = work.state;
		if (key(goal).equals(state.pinned))
		{
			return goal.value * PINNED;
		}
		return goal.training == null ? goal.value * (goal.phase == 0 ? 1 : Math.pow(LATER, goal.phase - work.phase))
			: goal.value * Math.max(TRAINED, 1 - (double) state.xp.getOrDefault(goal.training, 0) / xpFor(99));
	}

	private static void addOwn(CoachData.Goal goal, Work work)
	{
		if (goal != null && work.own.add(goal.id))
		{
			orEmpty(goal.needs).forEach(need -> addOwn(work.open.get(need), work));
		}
	}

	/** Passes the value of a goal on to what blocks it. Returns whether anything does. */
	private boolean passOnBlockers(CoachData.Goal goal, Work work)
	{
		final PlayerState state = work.state;
		final CoachData.Source source = sources.get(goal.source);
		final double value = value(goal, work);
		final double passed = value * PASS_ON;
		final List<String> missing = new ArrayList<>();

		final Map<String, Integer> skills = new LinkedHashMap<>(orEmpty(goal.skills));
		final List<String> quests = new ArrayList<>(orEmpty(goal.quests));
		if (source != null)
		{
			orEmpty(source.skills).forEach((skill, level) -> skills.merge(skill, level, Math::max));
			quests.addAll(orEmpty(source.quests));
		}
		final Map<String, Integer> advice = advice(goal, source);
		final Map<String, Integer> all = new LinkedHashMap<>(advice);
		skills.forEach((skill, level) -> all.merge(skill, level, Math::max));
		orEmpty(goal.wear).forEach((skill, level) -> all.merge(skill, level, Math::max));
		final boolean early = tooEarly(all, state);
		final boolean pinned = work.own.contains(goal.id);
		// Something that is still far away should not decide what a young account does now, unless the player wants it.
		final double levels = early && !pinned ? passed / 2 : passed;
		final List<String> aim = new ArrayList<>();
		advice.forEach((skill, level) ->
		{
			if (state.level(skill) < level)
			{
				addLevel(work, skill, level, early ? levels : value * PASS_ON_ADVICE, goal.name, pinned);
				aim.add(level + " " + skillName(skill));
			}
		});
		// Too far away to be of any use now, even when nothing forbids it.
		if (early && !aim.isEmpty())
		{
			missing.add("levels that make this doable: " + String.join(", ", aim));
		}
		double distance = all.entrySet().stream().mapToInt(e -> Math.max(0, e.getValue() - state.level(e.getKey()))).sum() / 10.0;

		skills.forEach((skill, level) ->
		{
			if (state.level(skill) < level)
			{
				if (!aim.contains(level + " " + skillName(skill)))
				{
					missing.add(level + " " + skillName(skill) + " (you have " + state.level(skill) + ")");
				}
				addLevel(work, skill, level, levels, goal.name, pinned);
			}
		});
		orEmpty(goal.wear).forEach((skill, level) ->
		{
			if (state.level(skill) < level && skills.getOrDefault(skill, 0) < level)
			{
				if (!early || advice.getOrDefault(skill, 0) < level)
				{
					missing.add(level + " " + skillName(skill) + " to use it (you have " + state.level(skill) + ")");
				}
				addLevel(work, skill, level, levels, "using " + goal.name, pinned);
			}
		});
		for (String quest : quests)
		{
			if (!state.finishedQuests.contains(quest))
			{
				final int first = work.log.chain(quest).size() - 1;
				missing.add(work.log.name(quest) + (first > 0 ? ", with " + first + (first == 1 ? " quest" : " quests") + " to do first" : ""));
				distance += first;
				if (!early || pinned)
				{
					addQuest(work, quest, passed, goal.name, pinned);
				}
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
		s.tip = tip(goal, state);
		s.map = source == null ? goal.map : source.map;
		s.source = goal.source;
		s.missing.addAll(missing);
		if (costsPoints(goal, state))
		{
			s.kills = new SlayerPoints(data, state).text(goal.points);
		}
		s.checked = true;
		// Closest first: fewer things missing beats more value.
		s.score = value / (1.0 + missing.size() + distance) / 100;
		work.locked.add(s);
		return true;
	}

	/** What to know about a goal, and where the player may already have it without the plugin knowing. */
	private String tip(CoachData.Goal goal, PlayerState state)
	{
		final String places = data.stores.stream()
			.filter(store -> store.goals.contains(goal.id) && !state.opened.contains(store.name))
			.filter(store -> store.items == null || state.owns(store.items))
			.filter(store -> orEmpty(store.skills).entrySet().stream().allMatch(needed -> state.level(needed.getKey()) >= needed.getValue()))
			.map(store -> store.name).collect(Collectors.joining(" or "));
		return places.isEmpty() ? goal.tip : (goal.tip == null ? "" : goal.tip + " ") + "Is it in your " + places + "? Open that once, so it counts.";
	}

	private static Map<String, Integer> advice(CoachData.Goal goal, CoachData.Source source)
	{
		final Map<String, Integer> advice = new LinkedHashMap<>(orEmpty(goal.adviceSkills));
		if (source != null)
		{
			orEmpty(source.adviceSkills).forEach((skill, level) -> advice.merge(skill, level, Math::max));
		}
		return advice;
	}

	/** True when the account is on average a lot of levels away from what is sensible. */
	private static boolean tooEarly(Map<String, Integer> advice, PlayerState state)
	{
		return advice.entrySet().stream().mapToInt(e -> Math.max(0, e.getValue() - state.level(e.getKey()))).average().orElse(0) > TOO_EARLY;
	}

	/** Returns true when this made the quest more wanted. */
	private static boolean addQuest(Work work, String quest, double value, String reason, boolean pinned)
	{
		final Demand demand = work.quests.computeIfAbsent(quest, k -> new Demand());
		final double before = demand.value;
		if (pinned && !demand.pinned)
		{
			// The player's own goal is the reason to show.
			demand.reasons.clear();
		}
		if (pinned || !demand.pinned)
		{
			demand.add(value, reason);
		}
		final boolean more = demand.value > before || pinned && !demand.pinned;
		demand.pinned |= pinned;
		return more;
	}

	/** A quest that makes training a lot faster is a goal too, as soon as the player can do it. */
	private void fasterTraining(Work work)
	{
		final PlayerState state = work.state;
		for (CoachData.SkillPlan plan : data.skills)
		{
			final int level = state.level(plan.skill);
			final Map<String, Double> saved = new LinkedHashMap<>();
			if (state.hidden.contains("skill:" + plan.skill))
			{
				continue;
			}
			for (int from = level; from < Math.min(99, level + LEVELS_AHEAD); from += LEVELS_STEP)
			{
				final int at = from;
				final int xp = Math.max(1, xpFor(Math.min(99, from + LEVELS_STEP)) - (from == level ? state.xp.getOrDefault(plan.skill, 0) : xpFor(from)));
				final List<Training> ways = plan.methods.stream()
					.filter(method -> at >= method.level && (method.until == 0 || at <= method.until) && Mode.ALL.accepts(method.mode)
						&& hasSkills(method, state) && lock(method, state) == null && (method.varbit == 0 || state.varbits.contains(method.varbit)))
					.map(method -> new Training(method, null, xp, state))
					.filter(way -> way.missingLevels().isEmpty()).collect(Collectors.toList());
				// With nothing open at all, the advice for the skill already says which quest comes first.
				ways.stream().filter(way -> opened(way.method, state)).mapToDouble(way -> way.hours).min().ifPresent(now ->
				{
					final Map<String, Double> best = new LinkedHashMap<>();
					ways.stream().filter(way -> !opened(way.method, state)).forEach(way -> best.merge(way.method.quest, way.hours, Math::min));
					best.forEach((quest, hours) -> saved.merge(quest, Math.max(0, now - hours), Double::sum));
				});
			}
			saved.forEach((quest, hours) ->
			{
				final Set<String> chain = work.log.chain(quest);
				final double gain = hours - chain.stream().mapToDouble(q -> work.log.info(q).hours).sum();
				if (gain > 0 && chain.stream().allMatch(q -> work.log.levels(q).isEmpty() && work.log.strongEnough(q) && state.questPoints >= work.log.info(q).points))
				{
					addQuest(work, quest, Math.min(MOST_FASTER, FASTER + gain * PER_HOUR_SAVED), "faster " + skillName(plan.skill) + " training", ("skill:" + plan.skill).equals(state.pinned));
				}
			});
		}
	}

	/** Passes the value of quests that cannot be started yet on to the quests and levels before them. */
	private void resolveQuests(Work work)
	{
		if (work.state.pinned != null && work.state.pinned.startsWith("quest:"))
		{
			final String quest = work.state.pinned.substring("quest:".length());
			if (!work.log.finished(quest))
			{
				addQuest(work, quest, PATH_VALUE * PINNED, "your goal", true);
			}
		}
		final Deque<String> todo = new ArrayDeque<>(work.quests.keySet());
		while (!todo.isEmpty())
		{
			final String quest = todo.poll();
			final Demand demand = work.quests.get(quest);
			for (String before : work.log.before(quest))
			{
				if (addQuest(work, before, demand.value * PASS_ON_QUEST, work.log.name(quest), demand.pinned))
				{
					todo.add(before);
				}
			}
		}
		work.quests.forEach((quest, demand) -> addLevels(work, quest, demand.value * PASS_ON, demand.pinned));
	}

	/** The levels a quest needs, and combat when the player is too weak for it. */
	private static void addLevels(Work work, String quest, double value, boolean pinned)
	{
		final String name = work.log.name(quest);
		work.log.levels(quest).forEach((skill, level) -> addLevel(work, skill, level, value, name, pinned));
		if (!work.log.strongEnough(quest))
		{
			// With these three at the same level, the combat level is a little higher than that.
			final int level = Math.max(10, (int) (work.log.info(quest).combat * 0.8));
			for (String skill : new String[]{"ATTACK", "STRENGTH", "DEFENCE"})
			{
				if (work.state.level(skill) < level)
				{
					addLevel(work, skill, level, value, "fighting in " + name, pinned);
				}
			}
		}
	}

	/** From 0 for a new account to 1 at an average level of 60. */
	private static double grown(PlayerState state)
	{
		return Math.max(0, Math.min(1, (state.averageLevel() - 10) / 50.0));
	}

	/** The next quests for an account of this size, with their value. A young account gains the most from them. */
	private static Map<String, Double> growingPath(Work work)
	{
		final double youth = Math.max(0.15, Math.min(1, (60 - work.state.averageLevel()) / 50));
		final Map<String, Double> path = new LinkedHashMap<>();
		int ahead = 0;
		for (String quest : work.log.open())
		{
			if (work.state.hidden.contains("quest:" + quest))
			{
				continue;
			}
			if (work.log.ready(quest))
			{
				if (path.size() < PATH)
				{
					path.put(quest, (PATH_VALUE - PATH_STEP * path.size()) * youth);
				}
			}
			else if (ahead < PATH_AHEAD && work.log.before(quest).isEmpty()
				&& work.log.levels(quest).entrySet().stream().allMatch(e -> e.getValue() - work.state.level(e.getKey()) <= PATH_LEVELS))
			{
				addLevels(work, quest, PATH_VALUE * PASS_ON * youth * (PATH_AHEAD - ahead) / PATH_AHEAD, false);
			}
			ahead++;
			if (path.size() >= PATH && ahead >= PATH_AHEAD)
			{
				break;
			}
		}
		return path;
	}

	static boolean isDone(CoachData.Goal goal, PlayerState state)
	{
		if (goal.tier > 0)
		{
			return state.achievementTiers >= goal.tier;
		}
		if (goal.varbits != null)
		{
			return isUnlocked(goal, state) || goal.better != 0 && state.varbits.contains(goal.better);
		}
		return missingParts(goal, state).isEmpty();
	}

	/** True when only the bank can tell whether the player has it. */
	static boolean needsBank(CoachData.Goal goal)
	{
		return goal.varbits == null && goal.tier == 0;
	}

	/** True when the goal itself is unlocked, and not just something better. */
	static boolean isUnlocked(CoachData.Goal goal, PlayerState state)
	{
		return state.varbits.containsAll(goal.varbits);
	}

	private static List<CoachData.Part> missingParts(CoachData.Goal goal, PlayerState state)
	{
		return orEmpty(goal.parts).stream().filter(part -> !state.owns(part.items)).collect(Collectors.toList());
	}

	private static void addLevel(Work work, String skill, int level, double value, String reason, boolean pinned)
	{
		final Demand demand = work.levels.computeIfAbsent(skill, k -> new Demand());
		if (demand.pinned && !pinned)
		{
			return;
		}
		// Aim for the nearest level first; later ones follow once it is reached.
		if (demand.level == 0 || pinned && !demand.pinned || level < demand.level)
		{
			demand.later += demand.value;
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
		else
		{
			demand.later += value;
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
		s.tip = tip(goal, state);
		s.icon = goal.icon;
		s.wiki = goal.name;
		s.map = source == null ? goal.map : source.map;
		s.source = goal.source;
		s.hours = goal.hours;
		if (costsPoints(goal, state))
		{
			final SlayerPoints points = new SlayerPoints(data, state);
			s.kills = points.text(goal.points);
			s.hours += points.hours(goal.points);
			s.map = points.master().map;
		}
		if (goal.tier > 0 && goal.tier <= state.achievementThresholds.size() && state.achievementThresholds.get(goal.tier - 1) > 0)
		{
			final int needed = state.achievementThresholds.get(goal.tier - 1);
			final int points = Math.min(needed, state.achievementPoints);
			s.kills = "You have " + number(points) + " of " + number(needed) + " points";
			s.hours *= Math.max(0.05, 1 - (double) points / needed);
			if (points == needed)
			{
				s.where = "You have enough points: claim it from Ghommal at the Warriors' Guild.";
			}
		}

		double factor = 1;
		if (source != null)
		{
			final double kills = kills(goal, left);
			final Double own = state.pace.get(source.id);
			s.ownPace = own != null;
			s.wikiPace = source.wiki != null && goal.hours == 0;
			if (kills > 0)
			{
				final int points = source.pointsPerWin(state);
				s.hours += kills / (own != null ? own : source.perHour * points);
				final Integer kc = state.killCounts.get(source.id);
				s.kills = "About " + number(kills) + " " + (source.unit == null ? "kills" : source.unit) + (goal.inOrder && source.unit != null ? " to go" : " on average") + (kc == null ? "" : " (your count: " + number(kc) + ")") + luck(goal, left, kc);
				final CoachData.Level level = source.level(state);
				if (level != null)
				{
					s.kills += ": " + number(Math.ceil(kills / points)) + " wins on the " + level.name + ", " + points + " points each"
						+ (points > level.points ? " with your Combat Achievements" : "");
				}
			}
			factor = checkAdvice(goal, source, state, s) * checkTask(source, state, s);
		}
		else if (goal.adviceSkills != null)
		{
			factor = checkAdvice(goal, null, state, s);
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

		s.score = score(value(goal, work) + work.bonus.getOrDefault(goal.id, 0.0), s.hours) * factor;
		if (s.waiting == null && work.own.contains(goal.id))
		{
			s.score += FIRST;
		}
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

	private static double checkAdvice(CoachData.Goal goal, CoachData.Source source, PlayerState state, Suggestion s)
	{
		s.checked = true;
		advice(goal, source).forEach((skill, level) ->
		{
			if (state.level(skill) < level)
			{
				s.advised.add(level + " " + skillName(skill) + " (you have " + state.level(skill) + ")");
			}
		});
		for (CoachData.Gear gear : source == null ? Collections.<CoachData.Gear>emptyList() : orEmpty(source.adviceGear))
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

	/** What a hidden card is called, or null when it no longer exists or is done. */
	String title(String key, PlayerState state)
	{
		final String id = key.substring(key.indexOf(':') + 1);
		if (key.startsWith("skill:"))
		{
			return skillName(id);
		}
		if (key.startsWith("quest:"))
		{
			final CoachData.QuestInfo quest = data.quests.get(id);
			if (quest == null || state.finishedQuests.contains(id))
			{
				return null;
			}
			return quest.name == null ? questName(id) : quest.name;
		}
		return data.goals.stream().filter(goal -> key(goal).equals(key) && !isDone(goal, state)).map(goal -> goal.name).findFirst().orElse(null);
	}

	private CoachData.Goal goal(String key)
	{
		return data.goals.stream().filter(goal -> key(goal).equals(key)).findFirst().orElseThrow(IllegalStateException::new);
	}

	private static Suggestion lockedQuest(String quest, Work work)
	{
		final Suggestion s = new Suggestion();
		s.type = Suggestion.Type.LOCKED;
		s.key = "quest:" + quest;
		s.title = work.log.name(quest);
		s.wiki = s.title;
		s.where = "Follow the steps with the Quest Helper plugin.";
		s.why = work.log.rewards(quest);
		s.missing.addAll(work.log.missing(quest));
		s.checked = true;
		return s;
	}

	/** Demand is null for a quest that is only a good next step. */
	private static Suggestion questSuggestion(String quest, Demand demand, double pathValue, Work work)
	{
		final Suggestion s = new Suggestion();
		final String name = work.log.name(quest);
		s.type = Suggestion.Type.QUEST;
		s.key = "quest:" + quest;
		s.title = name;
		s.where = "Follow the steps with the Quest Helper plugin.";
		s.why = (pathValue > 0 ? "A good next step for your account. " : "") + (demand == null ? "" : "Needed for: " + shortList(demand.reasons) + ". ")
			+ work.log.rewards(quest);
		s.tip = work.log.info(quest).tip;
		s.wiki = name;
		s.hours = work.log.info(quest).hours;
		s.score = score(Math.max(pathValue, demand == null ? 0 : demand.value), s.hours) + first(s.key, demand, work.state);
		return s;
	}

	/** True when this combat skill is better trained with Slayer tasks. */
	private static boolean alongSlayer(String skill, Demand demand, PlayerState state)
	{
		return MELEE.contains(skill) && state.level(skill) >= SLAYER_FROM && state.level("SLAYER") < state.level(skill) && !state.hidden.contains("skill:SLAYER")
			&& first("skill:" + skill, demand, state) == 0;
	}

	/** What goals want most from combat goes to Slayer, once that trains it. */
	private static void combatToSlayer(Work work)
	{
		final Demand most = MELEE.stream().map(skill -> alongSlayer(skill, work.levels.get(skill), work.state) ? work.levels.get(skill) : null)
			.filter(Objects::nonNull).max(Comparator.comparingDouble(demand -> demand.value)).orElse(null);
		if (most != null)
		{
			final int next = Math.min(99, (work.state.level("SLAYER") / 10 + 1) * 10);
			addLevel(work, "SLAYER", next, most.value, "training your combat at the same time", false);
		}
	}

	private Suggestion skillSuggestion(CoachData.SkillPlan plan, PlayerState state, Demand demand, Mode mode)
	{
		final int level = state.level(plan.skill);
		if (level >= 99)
		{
			return null;
		}

		final List<CoachData.Method> open = plan.methods.stream().filter(method -> unlocked(method, level, state)).collect(Collectors.toList());
		final boolean wanted = demand != null || ("skill:" + plan.skill).equals(state.pinned);
		List<CoachData.Method> methods = open.stream()
			.filter(method -> mode.accepts(method.mode) || method.main && wanted && mode == Mode.ALL).collect(Collectors.toList());
		if (methods.isEmpty() && mode == Mode.ALL && wanted)
		{
			// Something needs this level, and short runs are the only way to get it.
			methods = open;
		}
		String first = "";
		if (methods.isEmpty() && open.isEmpty() && wanted)
		{
			// Nothing to train with yet: say what opens this skill, the quest of its first method before any other.
			final String entrance = plan.methods.get(0).quest;
			methods = plan.methods.stream()
				.filter(method -> level >= method.level && (method.until == 0 || level <= method.until) && mode.accepts(method.mode))
				.sorted(Comparator.comparing((CoachData.Method method) -> entrance != null && entrance.equals(method.quest)
					&& !state.finishedQuests.contains(entrance)).thenComparingInt(method -> method.xph).reversed())
				.limit(1).collect(Collectors.toList());
			first = methods.isEmpty() ? "" : "First: " + needed(methods.get(0), state) + ". Then: ";
		}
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
			// A new account starts with quests; what is far away only counts once it has grown.
			value = demand.value + Math.min(MOST_BACKLOG, BACKLOG * demand.later) * grown(state);
			why = "Level " + target + " for: " + shortList(demand.reasons) + ".";
		}

		// An account grows step by step, so a far level first gets a nearer one.
		final int step = level >= GROWN ? 99 : level < 10 ? 10 : (level / 10 + 1) * 10;
		if (step < target)
		{
			value *= 0.4 + 0.6 * step / target;
			why = target == 99 ? "Your next step in this skill." : "On the way to l" + why.substring(1);
			target = step;
		}

		final int behind = (int) state.averageLevel() - level - BEHIND;
		if (behind > 0 && KEEP_UP.contains(plan.skill))
		{
			value += behind * PER_LEVEL_BEHIND;
		}
		final boolean along = alongSlayer(plan.skill, demand, state);
		if (along)
		{
			value *= ALONG;
		}

		final boolean locked = !first.isEmpty();
		final Suggestion s = new Suggestion();
		final int xpLeft = Math.max(1, xpFor(target) - state.xp.getOrDefault(plan.skill, 0));
		// Fastest from where the player stands: gathering what is missing counts as well.
		final List<Training> ways = locked ? Collections.singletonList(new Training(methods.get(0), null, xpLeft, state))
			: ways(plan, methods, level, xpLeft, state, mode);
		final List<Training> sorted = ways.stream()
			.sorted(Comparator.comparing((Training way) -> !along || !way.method.name.startsWith("Slayer")).thenComparingDouble(way -> way.hours))
			.collect(Collectors.toList());
		final List<Training> others = sorted.subList(1, Math.min(MAX_METHODS, sorted.size()));
		// What is half made comes first, when that is quicker.
		final CoachData.HalfMade half = locked ? null : halfMade(plan, level, xpLeft, state);
		final Training finish = new Training(sorted.get(0).method, half, xpLeft, state);
		final Training best = finish.hours < sorted.get(0).hours ? finish : sorted.get(0);
		s.type = Suggestion.Type.SKILL;
		s.key = "skill:" + plan.skill;
		s.skill = plan.skill;
		s.level = target;
		s.title = skillName(plan.skill) + " " + level + " to " + target;
		s.where = first + best.text(name(best.method, state));
		s.why = why;
		final Integer pace = state.xpPace.get(plan.skill);
		s.tip = number(xpLeft) + " XP to go"
			+ (pace == null ? "." : ", you now get " + number(Math.max(100, Math.round(pace / 100.0) * 100)) + " per hour.");
		s.materials.addAll(best.materials());
		// What would be faster once something else is done, at most one method for each thing to do first.
		final Map<String, CoachData.Method> later = new LinkedHashMap<>();
		plan.methods.stream()
			.filter(method -> !locked && level >= method.level && (method.until == 0 || level <= method.until) && mode.accepts(method.mode))
			.map(method -> new Training(method, null, xpLeft, state))
			.filter(way -> way.hours < best.hours && (!opened(way.method, state) || hasSkills(way.method, state) && !way.missingLevels().isEmpty()))
			.sorted(Comparator.comparingDouble(way -> way.hours))
			.forEach(way -> later.putIfAbsent(opened(way.method, state) ? way.missingLevels() : needed(way.method, state), way.method));
		later.entrySet().stream().limit(MAX_LATER)
			.forEach(entry -> s.tip += " Faster after " + entry.getKey() + ": " + name(entry.getValue(), state) + ".");
		for (Training other : others)
		{
			final List<String> needed = other.materials();
			s.also.add(name(other.method, state) + ", " + other.rate() + (needed.isEmpty() ? "" : ": " + String.join(", ", needed)));
		}
		s.wiki = skillName(plan.skill) + " training";
		if (best.rest > 0)
		{
			s.source = best.method.source;
			s.map = locked ? null : best.method.name.contains("{master}") ? new SlayerPoints(data, state).master().map : best.method.map;
		}
		s.hours = best.hours;
		s.wikiPace = !best.isEstimate();
		if (!locked)
		{
			s.gathering.addAll(best.steps());
			final String now = best.now();
			if (now != null && s.key.equals(state.pinned))
			{
				s.where = now + ". Then: " + s.where;
				s.map = best.nowMap() == null ? s.map : best.nowMap();
			}
		}
		s.score = score(value, s.hours) + first(s.key, demand, state);
		if (pace != null)
		{
			// Only the time follows what the player does now; the order of the advice stays as it is.
			s.hours = (double) xpLeft / pace;
			s.ownPace = true;
		}
		return s;
	}

	/** Ways to train, without those with materials the player cannot gather yet and does not have; a lower kind then takes their place. */
	private List<Training> ways(CoachData.SkillPlan plan, List<CoachData.Method> methods, int level, int xpLeft, PlayerState state, Mode mode)
	{
		final List<Training> all = methods.stream().map(method -> new Training(method, null, xpLeft, state)).collect(Collectors.toList());
		final List<Training> possible = all.stream().filter(way -> way.missingLevels().isEmpty()).collect(Collectors.toList());
		if (possible.size() == all.size())
		{
			return all;
		}
		final List<Training> lower = plan.methods.stream()
			.filter(method -> method.materials != null && method.until > 0 && method.until < level && mode.accepts(method.mode)
				&& opened(method, state) && hasSkills(method, state))
			.map(method -> new Training(method, null, xpLeft, state))
			.filter(way -> way.missingLevels().isEmpty()).collect(Collectors.toList());
		final int closest = lower.stream().mapToInt(way -> way.method.level).max().orElse(0);
		lower.stream().filter(way -> way.method.level > closest - LOWER_KIND).forEach(possible::add);
		return possible.isEmpty() ? all : possible;
	}

	/** The half-made things that are worth the most XP, or null when there is nothing worth finishing. */
	private static CoachData.HalfMade halfMade(CoachData.SkillPlan plan, int level, int xpLeft, PlayerState state)
	{
		return orEmpty(plan.halfMade).stream()
			.filter(half -> level >= half.level && (half.quest == null || state.finishedQuests.contains(half.quest)))
			.filter(half -> state.count(half.items) * half.xp >= xpLeft * WORTH_FINISHING)
			.max(Comparator.comparingDouble(half -> state.count(half.items) * half.xp)).orElse(null);
	}

	/** True when Slayer points still have to be spent for this. */
	private static boolean costsPoints(CoachData.Goal goal, PlayerState state)
	{
		return goal.points > 0 && (goal.bought == 0 || !state.varbits.contains(goal.bought));
	}

	private String name(CoachData.Method method, PlayerState state)
	{
		if (!method.name.contains("{master}"))
		{
			return method.name;
		}
		final SlayerPoints points = new SlayerPoints(data, state);
		return method.name.replace("{master}", points.name(points.master()));
	}

	/** The goal that opens this method, or null when it is reached or there is none. */
	private CoachData.Goal lock(CoachData.Method method, PlayerState state)
	{
		return method.unlock == null ? null : data.goals.stream()
			.filter(goal -> goal.id.equals(method.unlock) && !isDone(goal, state)).findFirst().orElse(null);
	}

	private boolean opened(CoachData.Method method, PlayerState state)
	{
		return (method.quest == null || state.finishedQuests.contains(method.quest)) && lock(method, state) == null
			&& (method.varbit == 0 || state.varbits.contains(method.varbit));
	}

	private boolean unlocked(CoachData.Method method, int level, PlayerState state)
	{
		return level >= method.level && (method.until == 0 || level <= method.until)
			&& opened(method, state) && hasSkills(method, state);
	}

	private static boolean hasSkills(CoachData.Method method, PlayerState state)
	{
		return orEmpty(method.skills).entrySet().stream().allMatch(e -> state.level(e.getKey()) >= e.getValue());
	}

	/** What still has to be done before this method can be used. */
	private String needed(CoachData.Method method, PlayerState state)
	{
		final List<String> parts = new ArrayList<>();
		if (method.quest != null && !state.finishedQuests.contains(method.quest))
		{
			parts.add(questTitle(method.quest));
		}
		final CoachData.Goal lock = lock(method, state);
		if (lock != null)
		{
			parts.add(lock.name + (lock.points == 0 ? "" : " (" + number(lock.points) + " Slayer points, you have " + number(state.slayerPoints) + ")"));
		}
		if (method.varbit > 0 && !state.varbits.contains(method.varbit))
		{
			parts.add(method.after);
		}
		orEmpty(method.skills).forEach((skill, level) ->
		{
			if (state.level(skill) < level)
			{
				parts.add(skillName(skill) + " " + level);
			}
		});
		return String.join(", ", parts);
	}

	private static double first(String key, Demand demand, PlayerState state)
	{
		return key.equals(state.pinned) || demand != null && demand.pinned ? FIRST : 0;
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

	static String number(double value)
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
		// Quests need levels and other quests of their own.
		final QuestLog log = new QuestLog(data, state);
		final Set<String> chain = new LinkedHashSet<>();
		quests.forEach(quest -> chain.addAll(log.chain(quest)));
		chain.forEach(quest -> orEmpty(log.info(quest).skills).forEach((skill, level) -> skills.merge(skill, level, Math::max)));
		final Need need = new Need();
		need.name = goal.name;
		skills.forEach((skill, level) -> need.xp += Math.max(0, xpFor(level) - xp.getOrDefault(skill, 0)));
		need.quests = chain.size();
		need.done = isDone(goal, state);
		return need;
	}

	static String skillName(String skill)
	{
		return skill.charAt(0) + skill.substring(1).toLowerCase();
	}

	private String questTitle(String quest)
	{
		return data.quests.containsKey(quest) ? data.quests.get(quest).name : questName(quest);
	}

	/** A readable name for a quest that is not in the list. */
	static String questName(String quest)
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
