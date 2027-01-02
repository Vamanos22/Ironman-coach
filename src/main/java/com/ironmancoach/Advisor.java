package com.ironmancoach;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.IntSummaryStatistics;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Ranks what the account should do next. A goal that is ready scores on its value against the time it takes, and
 * goals from the same place are counted together. A goal that is not ready passes its value on to whatever blocks
 * it: a level, a quest or another goal.
 */
class Advisor
{
	private static final double PASS_ON = 0.6;
	/** Share of the value of a goal that goes to another goal it needs. */
	private static final double PASS_ON_GOAL = 0.15;
	/** Share of a goal's value that goes to levels that are recommended but not required. */
	private static final double PASS_ON_ADVICE = 0.35;
	/** How much the other goals of a place add to its best one. */
	private static final double ALSO = 0.35;
	/** How much the training that comes along with an item adds to it. */
	private static final double WHILE_TRAINING = 0.6;
	private static final double ON_TASK = 1.6;
	private static final double OFF_TASK = 0.4;
	private static final double PINNED = 3;
	/** The same for the goals after the first one. */
	private static final double PINNED_LATER = 2;
	/** Puts the steps of the player's own goals above everything else, however long they take, and those of every next goal a bit lower. */
	private static final double FIRST = 1000;
	private static final double PER_GOAL = 200;
	/** Who asks for something. The goals of the player come first, by their number in his list. */
	private static final int OTHER = PlayerState.MOST_GOALS;
	/** Only diaries. These never hide what something else asks for. */
	private static final int DIARY = OTHER + 1;
	/** What is left of the value of a goal for every phase it is too far ahead. */
	private static final double LATER = 0.5;
	private static final int LAST_PHASE = 5;
	/** Part of the value of a phase that can be left behind when the next one starts, and the most that one goal in it can be worth. */
	private static final double LEFT_BEHIND = 0.1;
	private static final int SMALL = 60;
	/** How much more the reward of a diary counts when only that is left to collect. */
	private static final double COLLECT = 3;
	private static final double HOURS_TO_COLLECT = 0.1;
	/** Of a goal that needs another item first: the time that puts it down as far as one more thing missing, and the time when nobody knows. */
	private static final double HOURS_LIKE_ONE_MORE = 3;
	/** How many levels a quest and another item are worth, to say how far away something is. */
	private static final int LIKE_A_QUEST = 5;
	private static final int LIKE_AN_ITEM = 10;
	private static final double FAR_AWAY = 10;
	/** Part of its value that another reason for the same level or quest adds, and the most it can be. */
	private static final double FOR_ALSO = 0.3;
	private static final double MOST_FOR_ALSO = 5;
	/** How much of what other goals want from a skill later on counts for its next level. */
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
	/** How far one combat level can be below the advice before a fight has to wait for it. */
	private static final int TOO_WEAK = 8;
	/** What is left of the value of something in the Wilderness for a hardcore. */
	private static final double WILD_FOR_HARDCORE = 0.2;
	/** The prayers that block damage come up to this level, so those have to be there. */
	private static final int PROTECTION = 43;
	private static final List<String> COMBAT = Arrays.asList("ATTACK", "STRENGTH", "DEFENCE", "RANGED", "MAGIC", "HITPOINTS", "PRAYER");
	private static final String HITPOINTS = "HITPOINTS";
	/** Skills that give Hitpoints XP as well, and how much XP it takes for one of those. */
	private static final List<String> FIGHTING = Arrays.asList("ATTACK", "STRENGTH", "DEFENCE", "RANGED");
	private static final int PER_HITPOINTS = 3;
	/** How many quests of the growing path are suggested, and how far ahead their levels count. */
	private static final int PATH = 5;
	private static final int PATH_AHEAD = 15;
	private static final int PATH_LEVELS = 12;
	/** Part of the quests before a diary that has to be done, whichever those are, and the least it is worth on the path from then on. */
	private static final double DUE = 0.75;
	private static final double DUE_VALUE = 43;
	private static final int PATH_VALUE = 95;
	private static final int PATH_STEP = 7;
	/** From this level on a skill can go straight to its goal; below it, it goes up in steps of ten. */
	private static final int GROWN = 70;
	private static final int BASE_SKILL_VALUE = 25;
	private static final int BASE_XP_PER_HOUR = 10000;
	private static final int MAX_METHODS = 3;
	/** So much that nobody has the materials for it. */
	private static final int MUCH_XP = 13000000;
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

	/** How many parts of a set the player has, behind the name. */
	private static final String COUNT = " \\(\\d+/\\d+\\)$";

	/** Total xp by level. */
	private static final int[] XP = new int[100];

	static
	{
		double points = 0;
		for (int level = 1; level < XP.length; level++)
		{
			XP[level] = (int) Math.floor(points / 4);
			points += Math.floor(level + 300 * Math.pow(2, level / 7.0));
		}
	}

	private final CoachData data;
	private final Map<String, CoachData.Source> sources = new HashMap<>();
	/** Diaries on the growing path, by the quest they come after. */
	private final Map<String, List<CoachData.Goal>> diaries = new HashMap<>();
	/** Methods that bring an item closer at the same time. */
	private final Map<CoachData.Method, Spot> spots = new HashMap<>();

	Advisor(CoachData data)
	{
		this.data = data;
		data.sources.forEach(source -> sources.put(source.id, source));
		data.goals.stream().filter(goal -> goal.diary != null && goal.diary.after != null)
			.forEach(goal -> diaries.computeIfAbsent(goal.diary.after, quest -> new ArrayList<>()).add(goal));
		data.sources.stream().filter(source -> source.trains != null).forEach(source -> data.skills.stream()
			.filter(plan -> plan.skill.equals(source.trains.skill)).flatMap(plan -> plan.methods.stream())
			.forEach(method -> source.trains.methods.forEach((name, share) ->
			{
				if (method.name.contains(name))
				{
					spots.put(method, source.trains.each ? new Spot(source.id, 1, share) : new Spot(source.id, share, 0));
				}
			})));
	}

	/** The place a method of training belongs to, how fast its items come along that way, and what one action brings when that is what counts. */
	private static class Spot
	{
		final String source;
		final double share;
		final double brings;

		Spot(String source, double share, double brings)
		{
			this.source = source;
			this.share = share;
			this.brings = brings;
		}
	}

	/** What it takes to get something in a place where the materials count, and the level after that. */
	private static class Road
	{
		double hours;
		int level;
	}

	/** A level or a quest that something else needs. */
	private static class Demand
	{
		double value;
		int level;
		/** The first of those who ask for it. */
		int rank = DIARY;
		/** What asks for it, with what that is worth. */
		final Map<String, Double> reasons = new LinkedHashMap<>();

		void add(double value, String reason, int rank)
		{
			// One more reason counts for a part of what it is worth, so many that are far away do not add up to something big.
			final double more = reasons.isEmpty() || reasons.containsKey(reason) ? 0 : Math.min(MOST_FOR_ALSO, FOR_ALSO * Math.min(this.value, value));
			this.value = Math.max(this.value, value) + more;
			this.rank = Math.min(this.rank, rank);
			reasons.merge(reason, value, Math::max);
		}

		/** What the best reason is worth by itself. */
		double best()
		{
			return Collections.max(reasons.values());
		}

		/** The best reasons first. */
		List<String> sorted()
		{
			return reasons.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).map(Map.Entry::getKey).collect(Collectors.toList());
		}

		/** What asks for it, as one line. */
		String text()
		{
			return shortList(sorted());
		}

		/** The best reason, and how many others there are. */
		String start()
		{
			return sorted().get(0) + (reasons.size() == 1 ? "" : " and " + (reasons.size() - 1) + " more");
		}
	}

	/** The next level to train a skill to, and why. */
	private static class Aim
	{
		int level = 99;
		double value = BASE_SKILL_VALUE;
		String why = "Next step towards 99.";
		int rank = OTHER;
	}

	/** Everything one call to advise works with. */
	private static class Work
	{
		final PlayerState state;
		final Mode mode;
		final Map<String, CoachData.Goal> open = new LinkedHashMap<>();
		/** What is wanted from every skill, by level. */
		final Map<String, TreeMap<Integer, Demand>> levels = new HashMap<>();
		final Map<String, Demand> quests = new LinkedHashMap<>();
		/** What a goal is worth to the goals that need it. */
		final Map<String, Double> bonus = new HashMap<>();
		/** The goals the player picked and the goals those need, with their number in his list. */
		final Map<String, Integer> own = new HashMap<>();
		/** The first phase of the game with something left to get. */
		int phase;
		final List<Suggestion> ready = new ArrayList<>();
		final List<Suggestion> locked = new ArrayList<>();
		/** Items by their place, that are not worth going for yet but come closer when the player trains there. */
		final Map<String, String> along = new HashMap<>();
		final QuestLog log;

		Work(CoachData data, PlayerState state, Mode mode)
		{
			this.log = new QuestLog(data, state);
			this.state = state;
			this.mode = mode;
		}
	}

	/** The best way for this account to make money. */
	private void findEarner(PlayerState state)
	{
		state.earner = data.earners.stream().filter(way -> way.isOpen(state)).max(Comparator.comparingInt(way -> way.perHour)).orElse(data.earners.get(0));
	}

	List<Suggestion> advise(PlayerState state, Mode mode)
	{
		findEarner(state);
		final Work work = new Work(data, state, mode);
		for (CoachData.Goal goal : data.goals)
		{
			if (!isDone(goal, state) && !isHidden(goal, state))
			{
				work.open.put(goal.id, goal);
			}
		}

		final List<String> goals = state.goals();
		for (int i = 0; i < goals.size(); i++)
		{
			final int number = i;
			work.open.values().stream().filter(goal -> key(goal).equals(goals.get(number))).findFirst().ifPresent(goal -> addOwn(goal, number, work));
		}
		work.phase = phase(work);

		for (CoachData.Goal goal : work.open.values())
		{
			orEmpty(goal.needs).stream().filter(work.open::containsKey).forEach(need -> work.bonus.merge(need, value(goal, work) * PASS_ON_GOAL, Double::sum));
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

		if (mode == Mode.ALL || mode == Mode.ACTIVE)
		{
			fasterTraining(work);
		}
		resolveQuests(work);
		final Map<String, Double> path = growingPath(work);

		final List<Suggestion> result = combine(work.ready);
		// What still takes time in a place, because training there brings it closer. With enough saved up there is nothing left but to buy it.
		final Map<String, Suggestion> items = new HashMap<>();
		result.stream().filter(item -> item.source != null && item.waiting == null && item.hours > HOURS_TO_COLLECT).forEach(item -> items.put(item.source, item));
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
				else if (state.isGoal("quest:" + quest))
				{
					result.add(lockedQuest(quest, work));
				}
			}
			result.addAll(combineLocked(work));
		}
		hitpointsToCombat(work);
		combatToSlayer(work);
		for (CoachData.SkillPlan plan : data.skills)
		{
			final String key = "skill:" + plan.skill;
			final boolean wanted = work.levels.containsKey(plan.skill);
			if (state.hidden.contains(key) || plan.skill.equals(HITPOINTS) && !wanted && !state.isGoal(key))
			{
				continue;
			}
			final Suggestion suggestion = skillSuggestion(plan, work, aim(plan, work), wanted, items);
			if (suggestion != null)
			{
				result.add(suggestion);
			}
		}

		result.sort(Comparator.comparingDouble((Suggestion s) -> s.score).reversed());
		return result;
	}

	/** The first phase of the game with enough left to get. Something small that is left behind, or a diary, does not hold back all that comes later. */
	private int phase(Work work)
	{
		int phase = 1;
		while (phase < LAST_PHASE)
		{
			final int now = phase;
			final int all = data.goals.stream().filter(goal -> goal.phase == now && goal.diary == null && isFor(goal, work.state)).mapToInt(goal -> goal.value).sum();
			final IntSummaryStatistics open = work.open.values().stream().filter(goal -> goal.phase == now && goal.diary == null).mapToInt(goal -> goal.value).summaryStatistics();
			if (open.getSum() > all * LEFT_BEHIND || open.getMax() > SMALL)
			{
				break;
			}
			phase++;
		}
		return phase;
	}

	private static String key(CoachData.Goal goal)
	{
		return "goal:" + goal.id;
	}

	/** Who does not want a diary does not want the harder ones of that region either. */
	private boolean isHidden(CoachData.Goal goal, PlayerState state)
	{
		return state.hidden.contains(key(goal)) || goal.diary != null && !state.isGoal(key(goal)) && data.goals.stream()
			.anyMatch(easier -> easier.diary != null && orEmpty(goal.needs).contains(easier.id) && !isDone(easier, state) && isHidden(easier, state));
	}

	private String mode(CoachData.Goal goal)
	{
		return goal.source == null ? goal.mode : sources.get(goal.source).mode;
	}

	private double value(CoachData.Goal goal, Work work)
	{
		final PlayerState state = work.state;
		if (state.isGoal(key(goal)))
		{
			return goal.value * (key(goal).equals(state.pinned) ? PINNED : PINNED_LATER);
		}
		final double value = goal.value * (state.account == Account.ULTIMATE && goal.ultimate > 0 ? goal.ultimate : 1)
			* (isAvoided(death(goal, sources.get(goal.source)), state) ? WILD_FOR_HARDCORE : 1);
		return goal.training == null ? value * (goal.phase == 0 ? 1 : Math.pow(LATER, Math.max(0, goal.phase - work.phase)))
			: value * Math.max(TRAINED, 1 - (double) state.xp.getOrDefault(goal.training, 0) / xpFor(99));
	}

	/** A hardcore only goes to the Wilderness for something he needs. */
	private static boolean isAvoided(CoachData.Death death, PlayerState state)
	{
		return death == CoachData.Death.WILD && state.account.isHardcore();
	}

	private static CoachData.Death death(CoachData.Goal goal, CoachData.Source source)
	{
		return goal.death != null || source == null ? goal.death : source.death;
	}

	/** What dying costs a hardcore here, or null when that does not matter. */
	static String risk(CoachData.Death death, PlayerState state)
	{
		if (death == null || !state.account.isHardcore())
		{
			return null;
		}
		if (!state.account.risks(death == CoachData.Death.SAFE))
		{
			return "Dying here is safe: you keep your hardcore status.";
		}
		return (death == CoachData.Death.WILD ? "Other players can attack you here, and dying " : "Dying here ") + state.account.price() + ".";
	}

	private static void addRisk(CoachData.Death death, PlayerState state, Suggestion s)
	{
		s.wild = death == CoachData.Death.WILD;
		if (s.wild)
		{
			s.tip = "This is in the Wilderness: only bring what you can afford to lose." + (s.tip == null ? "" : " " + s.tip);
		}
		s.risk = risk(death, state);
		s.safe = s.risk != null && !state.account.risks(death == CoachData.Death.SAFE);
	}

	private static void addOwn(CoachData.Goal goal, int number, Work work)
	{
		if (goal != null && work.own.putIfAbsent(goal.id, number) == null)
		{
			orEmpty(goal.needs).forEach(need -> addOwn(work.open.get(need), number, work));
		}
	}

	private static boolean isOwn(int rank)
	{
		return rank < OTHER;
	}

	/** Passes the value of a goal on to what blocks it. Returns whether anything does. */
	private boolean passOnBlockers(CoachData.Goal goal, Work work)
	{
		final PlayerState state = work.state;
		final boolean easierFirst = goal.diary != null && orEmpty(goal.needs).stream().map(work.open::get).anyMatch(need -> need != null && need.diary != null);
		if (goal.diary != null && tasksDone(goal, state) >= goal.diary.tasks)
		{
			// Only the reward is left, whatever the levels are.
			return easierFirst;
		}
		final CoachData.Source source = sources.get(goal.source);
		final double value = value(goal, work) + work.bonus.getOrDefault(goal.id, 0.0);
		final double passed = value * PASS_ON;
		final List<String> missing = new ArrayList<>();

		final Map<String, Integer> skills = new LinkedHashMap<>(orEmpty(goal.skills));
		final List<String> quests = new ArrayList<>(orEmpty(goal.quests));
		quests.addAll(work.log.dishes(goal.dishes));
		if (source != null)
		{
			orEmpty(source.skills).forEach((skill, level) -> skills.merge(skill, level, Math::max));
			quests.addAll(orEmpty(source.quests));
		}
		final Map<String, Integer> advice = advice(goal, source);
		final Map<String, Integer> all = new LinkedHashMap<>(advice);
		skills.forEach((skill, level) -> all.merge(skill, level, Math::max));
		orEmpty(goal.wear).forEach((skill, level) -> all.merge(skill, level, Math::max));
		final Map<String, Integer> sum = goal.sum == null ? Collections.emptyMap() : goal.sum.missing(state);
		sum.forEach((skill, level) -> all.merge(skill, level, Math::max));
		final boolean early = tooEarly(all, state);
		final boolean weak = tooWeak(advice, death(goal, source), state);
		final int rank = work.own.getOrDefault(goal.id, goal.diary == null ? OTHER : DIARY);
		final boolean pinned = isOwn(rank);
		// Something that is still far away should not decide what a young account does now, unless the player wants it.
		final double levels = early && !pinned ? passed / 2 : passed;
		final List<String> aim = new ArrayList<>();
		advice.forEach((skill, level) ->
		{
			if (state.level(skill) < level)
			{
				addLevel(work, skill, level, early || weak ? levels : value * PASS_ON_ADVICE, goal.name, rank);
				aim.add(level + " " + skillName(skill));
			}
		});
		// Too far away to be of any use now, even when nothing forbids it.
		if ((early || weak) && !aim.isEmpty())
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
				addLevel(work, skill, level, levels, goal.name, rank);
			}
		});
		if (!sum.isEmpty())
		{
			missing.add(goal.sum.level + " " + goal.sum.skills.stream().map(Advisor::skillName).collect(Collectors.joining(" and ")) + " together (you have " + goal.sum.have(state) + ")");
			sum.forEach((skill, level) -> addLevel(work, skill, level, levels, goal.name, rank));
		}
		orEmpty(goal.wear).forEach((skill, level) ->
		{
			if (state.level(skill) < level && skills.getOrDefault(skill, 0) < level)
			{
				if (!early && !weak || advice.getOrDefault(skill, 0) < level)
				{
					missing.add(level + " " + skillName(skill) + " to use it (you have " + state.level(skill) + ")");
				}
				addLevel(work, skill, level, levels, "using " + goal.name, rank);
			}
		});
		// A quest that opens a place to train is of use as soon as the player has the levels to train there.
		final boolean canTrain = source != null && source.trains != null && skills.entrySet().stream().allMatch(e -> state.level(e.getKey()) >= e.getValue());
		for (String quest : quests)
		{
			if (!state.finishedQuests.contains(quest))
			{
				final int first = work.log.chain(quest).size() - 1;
				missing.add(work.log.name(quest) + (first > 0 ? ", with " + first + (first == 1 ? " quest" : " quests") + " to do first" : ""));
				distance += first;
				if (!early || pinned || canTrain)
				{
					addQuest(work, quest, passed, goal.name, rank);
				}
			}
		}
		for (String quest : orEmpty(goal.started))
		{
			if (!work.log.canStart(quest))
			{
				final int first = work.log.chain(quest).size() - 1;
				missing.add("a start on " + work.log.name(quest) + (first > 0 ? ", with " + first + (first == 1 ? " quest" : " quests") + " to do first"
					: ", for " + work.log.info(quest).points + " quest points"));
				distance += first;
				if (!early || pinned)
				{
					work.log.before(quest).forEach(before -> addQuest(work, before, passed, goal.name, rank));
				}
			}
		}
		final int combat = Math.max(goal.combat, goal.adviceCombat);
		if (state.combatLevel() < combat)
		{
			missing.add("combat level " + combat + (state.combatLevel() < goal.combat ? "" : " advised") + " (you have " + state.combatLevel() + ")");
			distance += (combat - state.combatLevel()) / 10.0;
			addCombat(work, combat, levels, goal.name, rank);
		}
		if (state.questPoints < goal.questPoints)
		{
			missing.add(goal.questPoints + " quest points (you have " + state.questPoints + ")");
		}
		for (String need : orEmpty(goal.needs))
		{
			final CoachData.Goal needed = work.open.get(need);
			if (needed != null)
			{
				missing.add(needed.name);
			}
		}

		if (missing.isEmpty())
		{
			return false;
		}
		if ((early || weak) && missing.size() == 1 && source != null)
		{
			// Nothing forbids it, so it does come along with training there.
			work.along.merge(source.id, goal.name, (first, next) -> first + ", " + next);
		}
		if (easierFirst && missing.size() == 1 && !pinned)
		{
			// The easier diary of the same region is on the list itself.
			return true;
		}
		final Suggestion s = new Suggestion();
		s.type = Suggestion.Type.LOCKED;
		s.later = goal.diary == null ? Suggestion.Type.ITEM : Suggestion.Type.DIARY;
		s.key = key(goal);
		s.title = goal.name;
		s.icon = goal.icon;
		s.wiki = goal.wiki == null ? goal.name : goal.wiki;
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
		addRisk(death(goal, source), state, s);
		addCosts(goal, state, s);
		// Closest first: fewer things missing beats more value.
		s.score = value / (1.0 + missing.size() + distance) / 100;
		work.locked.add(s);
		return true;
	}

	/** What to know about a goal, and where the player may already have it without the plugin knowing. */
	private String tip(CoachData.Goal goal, PlayerState state)
	{
		final String places = data.stores.stream()
			.filter(store -> store.goals.contains(goal.id) && !state.opened.contains(store.name) && store.isFor(state))
			.filter(store -> store.items == null || state.owns(store.items))
			.filter(store -> orEmpty(store.skills).entrySet().stream().allMatch(needed -> state.level(needed.getKey()) >= needed.getValue()))
			.map(store -> store.name).collect(Collectors.joining(" or "));
		final String fights = goal.diary == null || goal.diary.fights == null ? null : "You fight " + goal.diary.fights + ".";
		final String tip = fights == null ? goal.tip : goal.tip == null ? fights : fights + " " + goal.tip;
		return places.isEmpty() ? tip : (tip == null ? "" : tip + " ") + "Is it in your " + places + "? Open that once, so it counts.";
	}

	/** Something in reach that is a better use of the same Slayer points, or null. A small purchase does not have to wait for it. */
	private CoachData.Goal pointsFirst(CoachData.Goal goal, Work work)
	{
		return work.state.isGoal(key(goal)) ? null : work.open.values().stream()
			.filter(other -> other.value > goal.value && other.points <= goal.points * 2 && costsPoints(other, work.state))
			.filter(other -> work.locked.stream().noneMatch(locked -> locked.key.equals(key(other))))
			.max(Comparator.comparingInt(other -> other.value)).orElse(null);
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

	/** True when this account is not ready for the fight that gives a goal. */
	static boolean tooSoon(CoachData.Goal goal, CoachData.Source source, PlayerState state)
	{
		final Map<String, Integer> advice = advice(goal, source);
		return tooEarly(advice, state) || tooWeak(advice, death(goal, source), state);
	}

	/** True when the account is on average a lot of levels away from what is sensible. */
	private static boolean tooEarly(Map<String, Integer> advice, PlayerState state)
	{
		return advice.entrySet().stream().mapToInt(e -> Math.max(0, e.getValue() - state.level(e.getKey()))).average().orElse(0) > TOO_EARLY;
	}

	/**
	 * True when one combat level is so far below the advice that a fight makes no sense yet, however good the others are.
	 * Who has something to lose by dying waits until he has all of them.
	 */
	static boolean tooWeak(Map<String, Integer> advice, CoachData.Death death, PlayerState state)
	{
		final int margin = death != null && state.account.risks(death == CoachData.Death.SAFE) ? 0 : TOO_WEAK;
		return advice.entrySet().stream().filter(e -> COMBAT.contains(e.getKey()))
			.anyMatch(e -> state.level(e.getKey()) < e.getValue() - (e.getKey().equals("PRAYER") && e.getValue() <= PROTECTION ? 0 : margin));
	}

	/** Returns true when this made the quest more wanted. */
	private static boolean addQuest(Work work, String quest, double value, String reason, int rank)
	{
		final Demand demand = work.quests.computeIfAbsent(quest, k -> new Demand());
		final double before = demand.value;
		final int last = demand.rank;
		if (isOwn(rank) && rank < last)
		{
			// The player's own goal is the reason to show, and the first one before the others.
			demand.reasons.clear();
		}
		if (rank <= last || !isOwn(last))
		{
			demand.add(value, reason, rank);
		}
		return demand.value > before || demand.rank != last;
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
						&& hasSkills(method, state) && lock(method, state) == null)
					.map(method -> new Training(method, null, xp, state))
					.filter(way -> way.missingLevels().isEmpty()).collect(Collectors.toList());
				// With nothing open at all, the advice for the skill already says which quest comes first.
				ways.stream().filter(way -> opened(way.method, state)).mapToDouble(way -> way.hours).min().ifPresent(now ->
				{
					final Map<String, Double> best = new LinkedHashMap<>();
					// One quest that opens it on its own; with more of them in the way, a single one saves nothing yet.
					ways.stream().filter(way -> way.method.missing(state.finishedQuests).size() == 1)
						.forEach(way -> best.merge(way.method.missing(state.finishedQuests).get(0), way.hours, Math::min));
					best.forEach((quest, hours) -> saved.merge(quest, Math.max(0, now - hours), Double::sum));
				});
			}
			saved.forEach((quest, hours) ->
			{
				final Set<String> chain = work.log.chain(quest);
				final double gain = hours - chain.stream().mapToDouble(q -> work.log.info(q).hours).sum();
				if (gain > 0 && chain.stream().allMatch(q -> work.log.levels(q).isEmpty() && work.log.strongEnough(q) && state.questPoints >= work.log.info(q).points))
				{
					addQuest(work, quest, Math.min(MOST_FASTER, FASTER + gain * PER_HOUR_SAVED), "faster " + skillName(plan.skill) + " training", rank("skill:" + plan.skill, state));
				}
			});
		}
	}

	/** Passes the value of quests that cannot be started yet on to the quests and levels before them. */
	private void resolveQuests(Work work)
	{
		for (String goal : work.state.goals())
		{
			final String quest = goal.substring(goal.indexOf(':') + 1);
			if (goal.startsWith("quest:") && !work.log.finished(quest))
			{
				addQuest(work, quest, PATH_VALUE * (goal.equals(work.state.pinned) ? PINNED : PINNED_LATER), "your goal", rank(goal, work.state));
			}
		}
		final Deque<String> todo = new ArrayDeque<>(work.quests.keySet());
		while (!todo.isEmpty())
		{
			final String quest = todo.poll();
			final Demand demand = work.quests.get(quest);
			for (String before : work.log.before(quest))
			{
				if (addQuest(work, before, demand.value * PASS_ON_QUEST, work.log.name(quest), demand.rank))
				{
					todo.add(before);
				}
			}
		}
		work.quests.forEach((quest, demand) -> addLevels(work, quest, demand.value * PASS_ON, demand.rank));
	}

	/** The levels a quest needs, and combat when the player is too weak for it. */
	private static void addLevels(Work work, String quest, double value, int rank)
	{
		final String name = work.log.name(quest);
		work.log.levels(quest).forEach((skill, level) -> addLevel(work, skill, level, value, name, rank));
		if (!work.log.strongEnough(quest))
		{
			addCombat(work, work.log.info(quest).combat, value, "fighting in " + name, rank);
		}
	}

	private static void addCombat(Work work, int combat, double value, String reason, int rank)
	{
		// With these three at the same level, the combat level is a little higher than that.
		final int lowest = MELEE.stream().mapToInt(work.state::level).min().orElse(1);
		final int level = Math.min(99, Math.max(Math.max(10, lowest + 1), (int) (combat * 0.8)));
		MELEE.stream().filter(skill -> work.state.level(skill) < level).forEach(skill -> addLevel(work, skill, level, value, reason, rank));
	}

	/** From 0 for a new account to 1 at an average level of 60. */
	private static double grown(PlayerState state)
	{
		return Math.max(0, Math.min(1, (state.averageLevel() - 10) / 50.0));
	}

	/**
	 * The next quests for an account of this size, with their value. A young account gains the most from them. Diaries
	 * that belong between these quests get the same value.
	 */
	private Map<String, Double> growingPath(Work work)
	{
		final double youth = Math.max(0.25, Math.min(1, (70 - work.state.averageLevel()) / 60));
		final Map<String, Double> path = new LinkedHashMap<>();
		int ahead = 0;
		int waiting = 0;
		int before = 0;
		for (String quest : work.log.all())
		{
			before++;
			final double value = (PATH_VALUE - PATH_STEP * (path.size() + waiting)) * youth;
			final double levels = PATH_VALUE * PASS_ON * youth * Math.max(1, PATH_AHEAD - ahead) / PATH_AHEAD;
			if (!work.log.finished(quest) && !work.state.hidden.contains("quest:" + quest))
			{
				if (work.log.ready(quest))
				{
					if (path.size() < PATH && !isAvoided(work.log.info(quest).death, work.state))
					{
						path.put(quest, value);
					}
				}
				else if (ahead < PATH_AHEAD && work.log.before(quest).isEmpty() && isNear(work.log.levels(quest), work.state))
				{
					addLevels(work, quest, levels, OTHER);
				}
				ahead++;
			}
			// A diary is due once the quest before it is done, or about as many quests as come before it, even when others are left behind.
			final boolean due = work.log.finished(quest) || work.state.finishedQuests.size() >= before * DUE;
			if (due || path.size() < PATH && ahead < PATH_AHEAD)
			{
				for (CoachData.Goal goal : diaries.getOrDefault(quest, Collections.emptyList()))
				{
					if (work.open.containsKey(goal.id) && !isAvoided(goal.death, work.state) && addDiary(work, goal, due ? Math.max(value, DUE_VALUE) : value, levels))
					{
						// However many there are, together they come before the next quests as one step.
						waiting = 1;
					}
				}
			}
		}
		return path;
	}

	private static boolean isNear(Map<String, Integer> levels, PlayerState state)
	{
		return levels.entrySet().stream().allMatch(e -> e.getValue() - state.level(e.getKey()) <= PATH_LEVELS);
	}

	/** Gives a diary its value on the growing path, or passes that on when it only needs a few more levels. Returns true when it is ready. */
	private boolean addDiary(Work work, CoachData.Goal goal, double value, double levels)
	{
		final PlayerState state = work.state;
		final Suggestion ready = work.ready.stream().filter(s -> s.key.equals(key(goal))).findFirst().orElse(null);
		if (ready != null)
		{
			ready.score = Math.max(ready.score, score(value, ready.hours) * progress(goal, state));
			return true;
		}
		if (orEmpty(goal.quests).stream().allMatch(work.log::finished) && orEmpty(goal.started).stream().allMatch(work.log::canStart)
			&& orEmpty(goal.needs).stream().noneMatch(work.open::containsKey) && isNear(orEmpty(goal.skills), state))
		{
			orEmpty(goal.skills).entrySet().stream().filter(e -> state.level(e.getKey()) < e.getValue())
				.forEach(e -> addLevel(work, e.getKey(), e.getValue(), levels, goal.name, OTHER));
		}
		return false;
	}

	/** Number of tasks that are done in a diary. */
	private static int tasksDone(CoachData.Goal goal, PlayerState state)
	{
		return state.diaryTasks.getOrDefault(goal.id, 0);
	}

	private static String tasks(CoachData.Goal goal, PlayerState state)
	{
		return tasksDone(goal, state) + " of " + goal.diary.tasks + " tasks done";
	}

	/** How much more a diary counts because of what is done: up to twice, and most when only the reward is left to collect. */
	private static double progress(CoachData.Goal goal, PlayerState state)
	{
		final int done = tasksDone(goal, state);
		return goal.diary == null ? 1 : done >= goal.diary.tasks ? COLLECT : 1 + (double) done / goal.diary.tasks;
	}

	/** Shows how far a diary is, and what to do next for it. */
	private static void showTasks(CoachData.Goal goal, Work work, Suggestion s)
	{
		final int done = tasksDone(goal, work.state);
		if (done >= goal.diary.tasks)
		{
			s.where = "All tasks are done: talk to " + goal.diary.npc + " for your reward.";
			s.tip = null;
			s.risk = null;
			s.wild = false;
			s.hours = HOURS_TO_COLLECT;
			return;
		}
		orEmpty(goal.started).stream().filter(quest -> !work.log.isStarted(quest)).findFirst()
			.ifPresent(quest -> s.where = "First start " + work.log.name(quest) + ". " + s.where);
		s.kills = tasks(goal, work.state);
		setPart(s, done, goal.diary.tasks);
		s.rest = goal.diary.hardest == 0 ? "" : "Fights up to level " + goal.diary.hardest + ".";
		s.map = null;
		s.hours *= 1 - (double) done / goal.diary.tasks;
	}

	private static boolean isFor(CoachData.Goal goal, PlayerState state)
	{
		return goal.accounts == null || goal.accounts.contains(state.account);
	}

	/** True when the player can have something better by now, such as a jewellery box instead of a teleport that runs out. */
	static boolean isOutgrown(CoachData.Goal goal, PlayerState state)
	{
		return orEmpty(goal.outgrown).entrySet().stream().anyMatch(e -> state.level(e.getKey()) >= e.getValue());
	}

	/** True when there is nothing left to do for it; also for what this kind of account does not need. */
	static boolean isDone(CoachData.Goal goal, PlayerState state)
	{
		if (!isFor(goal, state) || isOutgrown(goal, state))
		{
			return true;
		}
		if (goal.tier > 0)
		{
			return state.achievementTiers >= goal.tier;
		}
		if (goal.boat > 0)
		{
			return state.boats.contains(goal.boat);
		}
		if (goal.proof > 0 && state.varbits.contains(goal.proof))
		{
			return true;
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
		return goal.varbits == null && goal.tier == 0 && goal.boat == 0;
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

	private static void addLevel(Work work, String skill, int level, double value, String reason, int rank)
	{
		final TreeMap<Integer, Demand> wanted = work.levels.computeIfAbsent(skill, k -> new TreeMap<>());
		final int best = wanted.values().stream().mapToInt(demand -> demand.rank).min().orElse(DIARY);
		if (isOwn(best) && rank > best)
		{
			return;
		}
		if (isOwn(rank) && rank < best)
		{
			// Nothing else matters once a goal of the player asks for this skill, and the first of those counts.
			wanted.clear();
		}
		final Demand demand = wanted.computeIfAbsent(level, k -> new Demand());
		demand.level = level;
		demand.add(value, reason, rank);
	}

	/** The nearest level that is wanted for more than diaries, or else the nearest one. Null when nothing is wanted. */
	private static Demand nearest(TreeMap<Integer, Demand> wanted)
	{
		return wanted.values().stream().filter(demand -> demand.rank != DIARY).findFirst().orElse(wanted.isEmpty() ? null : wanted.firstEntry().getValue());
	}

	/**
	 * The level of this skill to go for: the nearest one that is wanted for more than diaries. Another one takes its place
	 * when that is worth more for the time it takes: a stop on the way for a diary, or something further on that matters
	 * more by itself. So something small never hides something big behind it.
	 */
	private static Aim aim(CoachData.SkillPlan plan, Work work)
	{
		final PlayerState state = work.state;
		final int level = state.level(plan.skill);
		final TreeMap<Integer, Demand> wanted = work.levels.getOrDefault(plan.skill, new TreeMap<>());
		Aim best = new Aim();
		final CoachData.Milestone milestone = orEmpty(plan.milestones).stream().filter(next -> next.level > level && next.value > 0).findFirst().orElse(null);
		if (milestone != null)
		{
			best.level = milestone.level;
			best.value = milestone.value;
			best.why = "Level " + milestone.level + ": " + milestone.text + ".";
		}
		final Demand nearest = nearest(wanted);
		if (nearest != null && (isOwn(nearest.rank) || nearest.value > best.value || nearest.level < best.level))
		{
			best = aim(nearest, nearest.value, wanted, state);
		}
		if (isOwn(best.rank))
		{
			return best;
		}
		final double perHour = plan.methods.stream().filter(method -> level >= method.level && (method.until == 0 || level <= method.until))
			.mapToInt(method -> method.xph).max().orElse(BASE_XP_PER_HOUR);
		final int first = best.level;
		double most = worth(best, state, plan.skill, perHour);
		for (Demand demand : wanted.values())
		{
			final Aim other = aim(demand, demand.level < first ? demand.value : demand.best(), wanted, state);
			final double worth = worth(other, state, plan.skill, perHour);
			if (demand.level != first && worth > most)
			{
				best = other;
				most = worth;
			}
		}
		return best;
	}

	private static Aim aim(Demand demand, double value, TreeMap<Integer, Demand> wanted, PlayerState state)
	{
		final double later = wanted.tailMap(demand.level, false).values().stream().mapToDouble(next -> next.value).sum();
		final Aim aim = new Aim();
		aim.level = demand.level;
		// A new account starts with quests; what is far away only counts once it has grown.
		aim.value = value + Math.min(MOST_BACKLOG, BACKLOG * later) * grown(state);
		aim.why = "Level " + demand.level + " for: " + demand.text() + ".";
		aim.rank = demand.rank;
		return aim;
	}

	/** Compares levels of the same skill: value against a rough time. */
	private static double worth(Aim aim, PlayerState state, String skill, double perHour)
	{
		final int level = state.level(skill);
		final int step = Math.min(step(level), aim.level);
		return score(aim.value * nearness(step, aim.level), Math.max(0, xpFor(step) - state.xp.getOrDefault(skill, 0)) / perHour);
	}

	/** An account grows step by step, so a far level first gets a nearer one. */
	private static int step(int level)
	{
		return level >= GROWN ? 99 : level < 10 ? 10 : (level / 10 + 1) * 10;
	}

	/** What is left of the value of a level when only a step towards it is taken. */
	private static double nearness(int step, int level)
	{
		return step < level ? 0.4 + 0.6 * step / level : 1;
	}

	private Suggestion goalSuggestion(CoachData.Goal goal, Work work)
	{
		final PlayerState state = work.state;
		final CoachData.Source source = sources.get(goal.source);
		final List<CoachData.Part> left = missingParts(goal, state);
		final Suggestion s = new Suggestion();
		s.type = goal.diary == null ? Suggestion.Type.ITEM : Suggestion.Type.DIARY;
		s.key = key(goal);
		s.title = goal.name;
		if (goal.parts != null && goal.parts.size() > 1)
		{
			s.title += " (" + (goal.parts.size() - left.size()) + "/" + goal.parts.size() + ")";
			setPart(s, goal.parts.size() - left.size(), goal.parts.size());
		}
		s.where = source == null ? goal.where : source.name + ".";
		s.why = goal.why;
		s.tip = tip(goal, state);
		s.icon = goal.icon;
		s.wiki = goal.wiki == null ? goal.name : goal.wiki;
		s.map = source == null ? goal.map : source.map;
		s.source = goal.source;
		s.hours = goal.hours;
		if (costsPoints(goal, state))
		{
			final SlayerPoints points = new SlayerPoints(data, state);
			final CoachData.Goal first = pointsFirst(goal, work);
			s.kills = points.text(goal.points) + (first == null ? "" : ". Your points are worth more for this first: " + first.name + ", for " + number(first.points));
			s.hours += points.hours(goal.points + (first == null ? 0 : first.points));
			s.map = points.master().map;
		}
		if (goal.tier > 0 && goal.tier <= state.achievementThresholds.size() && state.achievementThresholds.get(goal.tier - 1) > 0)
		{
			final int needed = state.achievementThresholds.get(goal.tier - 1);
			final int points = Math.min(needed, state.achievementPoints);
			s.kills = "You have " + number(points) + " of " + number(needed) + " points";
			setPart(s, points, needed);
			s.hours *= Math.max(0.05, 1 - (double) points / needed);
			if (points == needed)
			{
				s.where = "You have enough points: claim it from Ghommal at the Warriors' Guild.";
			}
		}

		addRisk(death(goal, source), state, s);
		addCosts(goal, state, s);
		double factor = progress(goal, state);
		if (goal.diary != null)
		{
			showTasks(goal, work, s);
		}
		if (source != null)
		{
			final double kills = kills(goal, left);
			final Double own = source.shared ? null : state.pace.get(source.id);
			final double pace = own != null ? own : Damage.perHour(source, state);
			s.ownPace = own != null;
			s.gearPace = own == null && Damage.isLimit(source, state);
			s.wikiPace = source.wiki != null && goal.hours == 0 && !s.gearPace;
			if (kills > 0 && goal.inOrder && source.currency != null)
			{
				final int price = (int) Math.round(kills / source.currency.worth);
				final int have = source.currency.count(state);
				s.saved = "You have " + number(have) + " of " + number(price) + " " + source.currency.name + ".";
				setPart(s, Math.min(have, price), price);
				if (have >= price)
				{
					s.hours += HOURS_TO_COLLECT;
					s.where = "You have enough: buy it from " + source.currency.shop + ".";
					s.map = source.currency.map == null ? s.map : source.currency.map;
				}
				else
				{
					final double open = kills - have * source.currency.worth;
					final Road road = own == null && source.trains != null && source.trains.each ? road(source, open, state) : null;
					s.hours += road != null ? road.hours : open / pace;
					s.after = road == null ? 0 : road.level;
					s.wikiPace &= road == null;
				}
			}
			else if (kills > 0)
			{
				final int points = source.pointsPerWin(state);
				final Road road = own == null && source.trains != null && source.trains.each ? road(source, kills, state) : null;
				s.hours += road != null ? road.hours : kills / (own != null ? own : pace * points);
				s.after = road == null ? 0 : road.level;
				s.wikiPace &= road == null;
				final Integer kc = state.killCounts.get(source.id);
				s.kills = "About " + number(kills) + " " + (source.unit == null ? "kills" : source.unit) + (goal.inOrder && source.unit != null ? " to go" : " on average") + (kc == null ? "" : " (your count: " + number(kc) + ")") + (source.shared ? "" : luck(goal, left, kc));
				final CoachData.Level level = source.level(state);
				if (level != null)
				{
					s.kills += ": " + number(Math.ceil(kills / points)) + " wins on the " + level.name + ", " + points + " points each"
						+ (points > level.points ? " with your Combat Achievements" : "");
				}
				if (s.gearPace)
				{
					s.kills += ". With your gear about " + (pace < 9.5 ? String.format(Locale.ENGLISH, "%.1f", pace) : number(pace)) + " per hour";
				}
			}
			if (source.isLocked(state))
			{
				s.where = "Now: " + source.unlock.name + ". " + source.unlock.text(state) + " Then: " + s.where;
				s.hours += hours(source.unlock, state);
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
				s.map = step.map == null ? s.map : step.map;
				break;
			}
			s.hours = Math.max(Math.min(1, goal.hours / 2), s.hours - step.hours);
			s.kills = costsPoints(goal, state) ? s.kills : null;
		}

		s.score = score(value(goal, work) + work.bonus.getOrDefault(goal.id, 0.0), s.hours) * factor;
		if (s.waiting == null)
		{
			putFirst(s, work.own.getOrDefault(goal.id, OTHER), state);
		}
		return s;
	}

	/** Time to open something that is still closed. */
	static double hours(CoachData.Unlock unlock, PlayerState state)
	{
		return state.owns(unlock.items) ? HOURS_TO_COLLECT : unlock.hours;
	}

	private static void setPart(Suggestion s, double have, double all)
	{
		s.left = number(have) + " of " + number(all);
		s.part = have / all;
	}

	/** What a goal costs in coins, with the time it takes to get what the player does not have. */
	private static void addCosts(CoachData.Goal goal, PlayerState state, Suggestion s)
	{
		if (goal.coins == 0)
		{
			return;
		}
		final int left = Math.max(0, goal.coins - state.coins());
		s.costs = "Costs " + number(goal.coins) + " coins (you have " + number(state.coins()) + ").";
		s.earn = left == 0 ? null : earn(left, state) + ".";
		s.hours += (double) left / state.earner.perHour;
	}

	/** How to get this many coins. */
	static String earn(double coins, PlayerState state)
	{
		final CoachData.Earner way = state.earner;
		return "For the " + number(coins) + " coins you do not have: " + way.how + (way.isOpen(state) ? "" : ", after " + questName(way.quest))
			+ ", " + CoachPanel.time(coins / way.perHour) + " (wiki)";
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
		if (source != null && !state.pace.containsKey(source.id) && Damage.isTooSlow(source, state))
		{
			s.advised.add("better gear");
		}
		return Math.pow(PER_ADVICE_MISSING, s.advised.size());
	}

	private static double checkTask(CoachData.Source source, PlayerState state, Suggestion s)
	{
		if (source.tasks == null)
		{
			return 1;
		}
		if (source.isFor(state.slayerTask))
		{
			s.why = "You are on this Slayer task! " + s.why;
			return ON_TASK;
		}
		if (source.taskOnly)
		{
			s.waiting = "waiting for a " + source.task() + " task";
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
				lead.score += (s.score - s.first) * ALSO;
			}
		}
		return new ArrayList<>(best.values());
	}

	private List<Suggestion> combineLocked(Work work)
	{
		final PlayerState state = work.state;
		final Map<String, Double> times = new HashMap<>();
		work.ready.forEach(s -> times.put(s.key, s.hours));
		for (Suggestion s : work.locked)
		{
			// An item that needs another item first is further away when that one takes long, such as a dragon harpoon.
			s.score /= 1 + orEmpty(goal(s.key).needs).stream().filter(work.open::containsKey)
				.mapToDouble(need -> times.getOrDefault("goal:" + need, FAR_AWAY)).sum() / HOURS_LIKE_ONE_MORE;
		}
		final Map<String, Suggestion> best = new LinkedHashMap<>();
		work.locked.sort(Comparator.comparingDouble((Suggestion s) -> s.score).reversed());
		for (Suggestion s : work.locked)
		{
			final CoachData.Goal goal = goal(s.key);
			final Suggestion lead = best.putIfAbsent(goal.source == null || state.isGoal(s.key) ? s.key : goal.source + s.missing, s);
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
		return isReached(key, state) ? null : name(key);
	}

	/** What a card is called, or null when it no longer exists. */
	String name(String key)
	{
		final String id = key.substring(key.indexOf(':') + 1);
		if (key.startsWith("skill:"))
		{
			return skillName(id);
		}
		if (key.startsWith("quest:"))
		{
			return data.quests.containsKey(id) ? questTitle(id) : null;
		}
		return data.goals.stream().filter(goal -> key(goal).equals(key)).map(goal -> goal.name).findFirst().orElse(null);
	}

	/** True when there is nothing left to do for this. */
	boolean isReached(String key, PlayerState state)
	{
		final String id = key.substring(key.indexOf(':') + 1);
		return key.startsWith("skill:") ? state.level(id) >= 99 : key.startsWith("quest:") ? state.finishedQuests.contains(id)
			: data.goals.stream().anyMatch(goal -> key(goal).equals(key) && isDone(goal, state));
	}

	/** Everything that can be a goal and is not reached yet. */
	List<String> keys(PlayerState state)
	{
		return Stream.of(data.skills.stream().map(plan -> "skill:" + plan.skill), data.quests.keySet().stream().map(quest -> "quest:" + quest), data.goals.stream().map(Advisor::key))
			.flatMap(keys -> keys).filter(key -> !isReached(key, state)).collect(Collectors.toList());
	}

	/** The card of a goal, also when something is still in the way. */
	Suggestion card(CoachData.Goal goal, PlayerState state)
	{
		findEarner(state);
		return goalSuggestion(goal, new Work(data, state, Mode.ALL));
	}

	/** How far away an item is. */
	static class Reach
	{
		/** With the time it takes. */
		Suggestion card;
		/** What is in the way, empty when the player can go and get it now. */
		List<String> missing = Collections.emptyList();
		/** A number that grows with the levels, quests and other items to go. */
		int away;
	}

	/** For every item: whether the player can get it now, and if not what comes first. */
	Map<String, Reach> reach(Collection<CoachData.Goal> goals, PlayerState state)
	{
		findEarner(state);
		final Map<String, CoachData.Goal> open = data.goals.stream().filter(goal -> !isDone(goal, state)).collect(Collectors.toMap(goal -> goal.id, goal -> goal));
		final Map<String, Reach> all = new HashMap<>();
		for (CoachData.Goal goal : goals)
		{
			final Work work = new Work(data, state, Mode.ALL);
			work.open.putAll(open);
			final Reach reach = new Reach();
			if (passOnBlockers(goal, work) && !work.locked.isEmpty())
			{
				reach.missing = work.locked.get(0).missing;
				reach.away = levels(goal, state).entrySet().stream().mapToInt(e -> Math.max(0, e.getValue() - state.level(e.getKey()))).sum()
					+ (int) quests(goal, state).stream().filter(quest -> !state.finishedQuests.contains(quest)).mapToLong(quest -> work.log.chain(quest).size()).sum() * LIKE_A_QUEST
					+ (int) orEmpty(goal.needs).stream().filter(open::containsKey).count() * LIKE_AN_ITEM
					+ Math.max(0, goal.questPoints - state.questPoints) + Math.max(0, Math.max(goal.combat, goal.adviceCombat) - state.combatLevel()) + 1;
			}
			reach.card = goalSuggestion(goal, work);
			all.put(goal.id, reach);
		}
		return all;
	}

	/** The goals this one needs that are not reached, with those that come first at the start and the goal itself at the end. */
	List<CoachData.Goal> inOrder(CoachData.Goal goal, PlayerState state)
	{
		final List<CoachData.Goal> goals = data.goals.stream().filter(other -> orEmpty(goal.needs).contains(other.id) && !isDone(other, state))
			.flatMap(other -> inOrder(other, state).stream()).distinct().collect(Collectors.toList());
		goals.add(goal);
		return goals;
	}

	/** What the player still has to open for this goal, or null. */
	CoachData.Unlock locked(CoachData.Goal goal, PlayerState state)
	{
		final CoachData.Source source = sources.get(goal.source);
		return source != null && source.isLocked(state) ? source.unlock : null;
	}

	/** The levels that a goal cannot do without: to get it and to use it. */
	Map<String, Integer> required(CoachData.Goal goal)
	{
		final Map<String, Integer> levels = toGet(goal);
		orEmpty(goal.wear).forEach((skill, level) -> levels.merge(skill, level, Math::max));
		return levels;
	}

	/** The levels that it takes to get it. */
	Map<String, Integer> toGet(CoachData.Goal goal)
	{
		final CoachData.Source source = sources.get(goal.source);
		final Map<String, Integer> levels = new LinkedHashMap<>(orEmpty(goal.skills));
		if (source != null)
		{
			orEmpty(source.skills).forEach((skill, level) -> levels.merge(skill, level, Math::max));
		}
		return levels;
	}

	/** The same with those that make it doable, when it is still too hard for the player. */
	Map<String, Integer> levels(CoachData.Goal goal, PlayerState state)
	{
		final CoachData.Source source = sources.get(goal.source);
		final Map<String, Integer> levels = required(goal);
		if (goal.sum != null)
		{
			goal.sum.missing(state).forEach((skill, level) -> levels.merge(skill, level, Math::max));
		}
		if (isTooHard(goal, state))
		{
			advice(goal, source).forEach((skill, level) -> levels.merge(skill, level, Math::max));
		}
		return levels;
	}

	/** True when nothing forbids it, but the player is not strong enough for it yet. */
	boolean isTooHard(CoachData.Goal goal, PlayerState state)
	{
		return tooSoon(goal, sources.get(goal.source), state);
	}

	/** The quests a goal asks for itself, finished or not, with those before a quest that only has to be started. */
	Set<String> quests(CoachData.Goal goal, PlayerState state)
	{
		final CoachData.Source source = sources.get(goal.source);
		final QuestLog log = new QuestLog(data, state);
		final Set<String> quests = new LinkedHashSet<>(orEmpty(goal.quests));
		quests.addAll(log.dishes(goal.dishes));
		orEmpty(goal.started).stream().filter(quest -> !log.isStarted(quest)).forEach(quest -> quests.addAll(log.before(quest)));
		if (source != null)
		{
			quests.addAll(orEmpty(source.quests));
		}
		return quests;
	}

	private CoachData.Goal goal(String key)
	{
		return data.goals.stream().filter(goal -> key(goal).equals(key)).findFirst().orElseThrow(IllegalStateException::new);
	}

	private static Suggestion lockedQuest(String quest, Work work)
	{
		final Suggestion s = new Suggestion();
		s.type = Suggestion.Type.LOCKED;
		s.later = Suggestion.Type.QUEST;
		s.key = "quest:" + quest;
		s.title = work.log.name(quest);
		s.wiki = work.log.wiki(quest);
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
		s.why = (pathValue > 0 ? "A good next step for your account. " : "") + (demand == null ? "" : "Needed for: " + demand.text() + ". ")
			+ work.log.rewards(quest);
		s.tip = work.log.tip(quest);
		s.bring.addAll(work.log.bring(quest));
		s.reason = demand == null ? "Next in the quest order for ironmen." : "For: " + demand.start() + ".";
		addRisk(work.log.info(quest).death, work.state, s);
		s.wiki = work.log.wiki(quest);
		s.hours = work.log.info(quest).hours;
		s.score = score(Math.max(pathValue, demand == null ? 0 : demand.value), s.hours);
		putFirst(s, demand == null ? OTHER : demand.rank, work.state);
		return s;
	}

	/** True when this combat skill is better trained with Slayer tasks. */
	private static boolean alongSlayer(String skill, int rank, PlayerState state)
	{
		return MELEE.contains(skill) && state.level(skill) >= SLAYER_FROM && state.level("SLAYER") < state.level(skill) && !state.hidden.contains("skill:SLAYER")
			&& !isOwn(Math.min(rank, rank("skill:" + skill, state)));
	}

	/** Hitpoints come along with every other combat skill, so what goals want from it goes to the one that is trained next. */
	private static void hitpointsToCombat(Work work)
	{
		final PlayerState state = work.state;
		final TreeMap<Integer, Demand> wanted = work.levels.get(HITPOINTS);
		final String with = FIGHTING.stream().filter(skill -> state.level(skill) < 99 && !state.hidden.contains("skill:" + skill))
			.max(Comparator.comparingDouble((String skill) -> work.levels.containsKey(skill) ? nearest(work.levels.get(skill)).value : 0)
				.thenComparingInt(skill -> -state.level(skill))).orElse(null);
		if (wanted == null || with == null || state.isGoal("skill:" + HITPOINTS))
		{
			return;
		}
		work.levels.remove(HITPOINTS);
		final Demand demand = nearest(wanted);
		final int now = state.xp.getOrDefault(with, 0);
		final double needed = PER_HITPOINTS * Math.max(1.0, xpFor(demand.level) - state.xp.getOrDefault(HITPOINTS, 0));
		final Demand next = work.levels.containsKey(with) ? nearest(work.levels.get(with)) : null;
		final int enough = Math.min(99, levelFor((int) (now + needed)) + 1);
		// Training that is needed anyway comes first; what it adds to Hitpoints is worth that part of the value.
		final int level = next == null ? enough : Math.min(enough, next.level);
		addLevel(work, with, level, demand.value * Math.min(1, (xpFor(level) - now) / needed), demand.level + " Hitpoints for " + demand.sorted().get(0), demand.rank);
	}

	/** What goals want most from combat goes to Slayer, once that trains it. */
	private static void combatToSlayer(Work work)
	{
		final PlayerState state = work.state;
		final double most = work.levels.entrySet().stream()
			.filter(e -> alongSlayer(e.getKey(), nearest(e.getValue()).rank, state))
			.mapToDouble(e -> nearest(e.getValue()).value).max().orElse(0);
		if (most > 0)
		{
			final int next = Math.min(99, (state.level("SLAYER") / 10 + 1) * 10);
			addLevel(work, "SLAYER", next, most, "training your combat at the same time", OTHER);
		}
	}

	private Suggestion skillSuggestion(CoachData.SkillPlan plan, Work work, Aim aim, boolean isWanted, Map<String, Suggestion> items)
	{
		final PlayerState state = work.state;
		final Mode mode = work.mode;
		final int level = state.level(plan.skill);
		if (level >= 99)
		{
			return null;
		}

		final List<CoachData.Method> open = plan.methods.stream().filter(method -> unlocked(method, level, state)).collect(Collectors.toList());
		final boolean wanted = isWanted || state.isGoal("skill:" + plan.skill);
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

		final int target = Math.min(step(level), aim.level);
		double value = aim.value * nearness(target, aim.level);
		final String why = target == aim.level ? aim.why : aim.level == 99 ? "Your next step in this skill." : "On the way to l" + aim.why.substring(1);

		final int behind = (int) state.averageLevel() - level - BEHIND;
		if (behind > 0 && KEEP_UP.contains(plan.skill))
		{
			value += behind * PER_LEVEL_BEHIND;
		}
		final boolean along = alongSlayer(plan.skill, aim.rank, state);
		if (along)
		{
			value *= ALONG;
		}

		final boolean locked = !first.isEmpty();
		final Suggestion s = new Suggestion();
		final int xpLeft = Math.max(1, xpFor(target) - state.xp.getOrDefault(plan.skill, 0));
		// Fastest from where the player stands: gathering what is missing counts as well.
		final List<Training> ways = locked ? Collections.singletonList(new Training(methods.get(0), null, xpLeft, state))
			: ways(plan.methods, methods, level, xpLeft, state, mode);
		final double quickest = ways.stream().mapToDouble(way -> way.hours).min().orElse(0);
		final double quick = score(value, quickest);
		// Nothing slows down what the player's own goals ask for.
		final boolean onlyTime = locked || isOwn(Math.min(aim.rank, rank("skill:" + plan.skill, state)));
		final ToDoubleFunction<Training> total = way -> quick * Math.min(1, quickest / way.hours) + (onlyTime ? 0 : alongside(way.method, items));
		// An item that comes along makes a slower way to train the better one. Short runs do not get in the way of anything, so those stay first.
		final boolean runs = ways.stream().anyMatch(way -> way.method.main && way.hours == quickest);
		final List<Training> sorted = ways.stream()
			.sorted(Comparator.comparing((Training way) -> !along || !way.method.name.startsWith("Slayer")).thenComparingDouble(way -> way.hours))
			.collect(Collectors.toList());
		if (!runs && !along)
		{
			final Training lead = Collections.max(sorted, Comparator.comparingDouble(total));
			sorted.remove(lead);
			sorted.add(0, lead);
		}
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
		s.left = number(xpLeft) + " XP to go";
		s.part = 1 - (double) xpLeft / xpFor(target);
		s.tip = s.left + (pace == null ? "." : ", you now get " + number(Math.max(100, Math.round(pace / 100.0) * 100)) + " per hour.");
		s.materials.addAll(best.materials());
		s.stuff.addAll(best.stuff());
		// What would be faster once something else is done, at most one method for each thing to do first.
		final Map<String, CoachData.Method> later = new LinkedHashMap<>();
		plan.methods.stream()
			.filter(method -> !locked && level >= method.level && (method.until == 0 || level <= method.until) && mode.accepts(method.mode))
			.map(method -> new Training(method, null, xpLeft, state))
			.filter(way -> way.hours < Math.min(best.hours, quickest) && (!opened(way.method, state) || hasSkills(way.method, state) && !way.missingLevels().isEmpty()))
			.sorted(Comparator.comparingDouble(way -> way.hours))
			.forEach(way -> later.putIfAbsent(opened(way.method, state) ? way.missingLevels() : needed(way.method, state), way.method));
		later.entrySet().stream().limit(MAX_LATER)
			.forEach(entry -> s.faster.add("Faster after " + entry.getKey() + ": " + name(entry.getValue(), state) + "."));
		s.tip = Stream.concat(Stream.of(s.tip), s.faster.stream()).collect(Collectors.joining(" "));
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
			s.coins.addAll(best.coins());
			final String now = best.now();
			if (now != null && state.isGoal(s.key))
			{
				s.where = now + ". Then: " + s.where;
				s.map = best.nowMap() == null ? s.map : best.nowMap();
			}
		}
		s.score = score(value, s.hours);
		putFirst(s, aim.rank, state);
		final Spot spot = spots.get(best.method);
		final Suggestion item = spot == null ? null : items.get(spot.source);
		final String closer = spot == null ? null : item == null ? work.along.get(spot.source)
			: Stream.concat(Stream.of(item.title), item.also.stream()).map(title -> title.replaceFirst(COUNT, "")).collect(Collectors.joining(", "));
		s.together = closer == null ? null : "You also get closer to: " + closer + ".";
		if (!onlyTime)
		{
			// The slower way is only there for the item, so the skill itself does not become less urgent, or more.
			s.score = item == null ? s.score : quick;
			addTraining(plan, ways, total, items, state);
		}
		if (pace != null)
		{
			// Only the time follows what the player does now; the order of the advice stays as it is.
			s.hours = (double) xpLeft / pace;
			s.ownPace = true;
		}
		return s;
	}

	/** What the items are worth that the player gets at the same time. */
	private double alongside(CoachData.Method method, Map<String, Suggestion> items)
	{
		final Spot spot = spots.get(method);
		final Suggestion item = spot == null ? null : items.get(spot.source);
		return item == null ? 0 : atPace(item, spot.share);
	}

	/** The score of an item in a place where it comes along at this part of the usual pace. */
	private static double atPace(Suggestion item, double share)
	{
		return (item.score - item.first) * score(1, item.hours / share) / score(1, item.hours);
	}

	/** The other way around: for an item the player gets while he trains, that training counts as well. */
	private void addTraining(CoachData.SkillPlan plan, List<Training> ways, ToDoubleFunction<Training> total, Map<String, Suggestion> items, PlayerState state)
	{
		final Map<Suggestion, Training> best = new HashMap<>();
		for (Training way : ways)
		{
			final Spot spot = spots.get(way.method);
			final Suggestion item = spot == null ? null : items.get(spot.source);
			if (item != null)
			{
				best.merge(item, way, (a, b) -> total.applyAsDouble(b) > total.applyAsDouble(a) ? b : a);
			}
		}
		best.forEach((item, way) ->
		{
			final Spot spot = spots.get(way.method);
			final double alone = atPace(item, spot.share);
			item.score = alone + (total.applyAsDouble(way) - alone) * WHILE_TRAINING + item.first;
			item.hours /= spot.share;
			if (sources.get(spot.source).trains.apart)
			{
				item.where = way.method.name + ".";
				item.map = way.method.map;
			}
			final int level = item.after > 0 ? item.after : levelAfter(plan, spot, state, item.hours);
			item.together = "You also train " + skillName(plan.skill) + " here" + (level > state.level(plan.skill) ? ", to about level " + level : "") + ".";
		});
	}

	/** The time to get this much in a place, materials and all, with better ones as the level goes up. Null when the player cannot train there. */
	private Road road(CoachData.Source source, double amount, PlayerState state)
	{
		final String skill = source.trains.skill;
		final CoachData.SkillPlan plan = data.skills.stream().filter(other -> other.skill.equals(skill)).findFirst().orElseThrow(IllegalStateException::new);
		final List<CoachData.Method> here = plan.methods.stream().filter(method -> isIn(source, method) && opened(method, state)).collect(Collectors.toList());
		final Road road = new Road();
		road.level = state.level(skill);
		int xp = Math.max(xpFor(road.level), state.xp.getOrDefault(skill, 0));
		double left = amount;
		while (left > 0)
		{
			final int level = road.level;
			final List<CoachData.Method> open = here.stream().filter(method -> level >= method.level && (method.until == 0 || level <= method.until)).collect(Collectors.toList());
			// Up to the level where something better opens.
			final int next = here.stream().mapToInt(method -> method.level).filter(other -> other > level).min().orElse(100);
			final int step = next > 99 ? xpFor(99) : xpFor(next) - xp;
			final Training way = ways(here, open, level, step, state, Mode.ALL).stream()
				.max(Comparator.comparingDouble(other -> brings(other.method) / other.hours)).orElse(null);
			if (way == null)
			{
				return null;
			}
			final int needed = (int) Math.ceil(Math.min(step, left / brings(way.method)));
			road.hours += new Training(way.method, null, needed, state).hours;
			left -= needed * brings(way.method);
			xp += needed;
			road.level = levelFor(xp);
		}
		return road;
	}

	private boolean isIn(CoachData.Source source, CoachData.Method method)
	{
		return spots.containsKey(method) && spots.get(method).source.equals(source.id);
	}

	/** What one XP of this method brings of the items of its place. */
	private double brings(CoachData.Method method)
	{
		return spots.get(method).brings / (method.xp > 0 ? method.xp : 1);
	}

	/** The level after this many hours in one place, where training gets faster along the way. */
	private int levelAfter(CoachData.SkillPlan plan, Spot spot, PlayerState state, double hours)
	{
		double left = hours;
		int xp = state.xp.getOrDefault(plan.skill, 0);
		int level = state.level(plan.skill);
		while (level < 99)
		{
			final int at = level;
			final int perHour = plan.methods.stream().filter(method -> at >= method.level && spots.containsKey(method) && spots.get(method).source.equals(spot.source)
				&& spots.get(method).share >= spot.share && opened(method, state)).mapToInt(method -> method.xph).max().orElse(0);
			final double next = perHour == 0 ? left : (double) (xpFor(level + 1) - xp) / perHour;
			if (next >= left)
			{
				break;
			}
			left -= next;
			level++;
			xp = xpFor(level);
		}
		return level;
	}

	/** The fastest way to train at this level, or null when there is none. What a goal still has to open counts as well. The amount of XP is only there to compare. */
	Training fastest(CoachData.SkillPlan plan, int level, int xpLeft, PlayerState state)
	{
		final List<CoachData.Method> open = plan.methods.stream().filter(method -> works(method, level, state)).collect(Collectors.toList());
		// Short runs are for next to something else, unless there is nothing else.
		final List<CoachData.Method> main = open.stream().filter(method -> method.main || Mode.ALL.accepts(method.mode)).collect(Collectors.toList());
		return (main.isEmpty() ? open : main).stream().map(method -> new Training(method, null, xpLeft, state))
			.min(Comparator.comparingDouble(way -> way.hours)).orElse(null);
	}

	/** This way to train at another level, or null when it does not work there. */
	Training at(CoachData.Method method, int level, int xpLeft, PlayerState state)
	{
		return works(method, level, state) ? new Training(method, null, xpLeft, state) : null;
	}

	private static boolean works(CoachData.Method method, int level, PlayerState state)
	{
		return level >= method.level && (method.until == 0 || level <= method.until)
			&& method.missing(state.finishedQuests).isEmpty() && hasSkills(method, state);
	}

	/** Everything the player still has to do or reach before he can train like this, or an empty text. */
	String needs(CoachData.Method method, PlayerState state)
	{
		final String gather = new Training(method, null, MUCH_XP, state).missingLevels();
		return Stream.of(needed(method, state), gather).filter(text -> !text.isEmpty()).collect(Collectors.joining(", "));
	}

	/** Ways to train, without those with materials the player cannot gather yet and does not have; a lower kind from the known ways then takes their place. */
	private List<Training> ways(List<CoachData.Method> known, List<CoachData.Method> methods, int level, int xpLeft, PlayerState state, Mode mode)
	{
		final List<Training> all = methods.stream().map(method -> new Training(method, null, xpLeft, state)).collect(Collectors.toList());
		final List<Training> possible = all.stream().filter(way -> way.missingLevels().isEmpty()).collect(Collectors.toList());
		if (possible.size() == all.size())
		{
			return all;
		}
		final List<Training> lower = known.stream()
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

	String nameOf(Training way, PlayerState state)
	{
		return name(way.method, state);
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
		return method.missing(state.finishedQuests).isEmpty() && lock(method, state) == null;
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
		final List<String> parts = method.missing(state.finishedQuests).stream().map(this::questTitle).collect(Collectors.toList());
		final CoachData.Goal lock = lock(method, state);
		if (lock != null)
		{
			parts.add(lock.name + (lock.points == 0 ? "" : " (" + number(lock.points) + " Slayer points, you have " + number(state.slayerPoints) + ")"));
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

	/** The number of this goal in the list of the player, or what is not in there. */
	private static int rank(String key, PlayerState state)
	{
		final int number = state.goals().indexOf(key);
		return number < 0 ? OTHER : number;
	}

	/** Puts a step towards a goal of the player above everything else, with those for his first goal at the top. */
	private static void putFirst(Suggestion s, int rank, PlayerState state)
	{
		final int best = Math.min(rank, rank(s.key, state));
		s.first = isOwn(best) ? FIRST - PER_GOAL * best : 0;
		s.score += s.first;
	}

	private static double score(double value, double hours)
	{
		return value / Math.sqrt(hours + 4);
	}

	/** Total xp needed for a level. */
	static int xpFor(int level)
	{
		return XP[level];
	}

	static String number(double value)
	{
		return String.format(Locale.ENGLISH, "%,d", Math.round(value));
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
		/** Quests to do, with the goal itself when that is one. */
		int quests;
		/** How far a diary is, or null when it is something else. */
		String tasks;
		/** Combat level that is too high for the player now, or 0. */
		int combat;
		/** True when there is nothing in the way. */
		boolean ready;
		boolean done;
	}

	/** Counts what is left for the goal with this key, using the given xp. Null when there is no such goal. */
	Need need(String key, PlayerState state, Map<String, Integer> xp)
	{
		final String id = key.substring(key.indexOf(':') + 1);
		if (key.startsWith("skill:"))
		{
			final Need need = new Need();
			final int next = step(state.level(id));
			need.name = skillName(id) + " to " + next;
			need.xp = Math.max(0, xpFor(next) - xp.getOrDefault(id, 0));
			need.done = isReached(key, state);
			return need;
		}
		final CoachData.Goal goal = data.goals.stream().filter(g -> key(g).equals(key)).findFirst().orElse(null);
		if (goal == null && !data.quests.containsKey(id))
		{
			return null;
		}
		final QuestLog log = new QuestLog(data, state);
		final Map<String, Integer> skills = new HashMap<>();
		final List<String> quests = new ArrayList<>();
		final Set<CoachData.Goal> all = new LinkedHashSet<>();
		if (goal == null)
		{
			quests.add(id);
		}
		else
		{
			addNeeds(goal, state, all);
		}
		for (CoachData.Goal part : all)
		{
			final CoachData.Source source = sources.get(part.source);
			orEmpty(part.skills).forEach((skill, level) -> skills.merge(skill, level, Math::max));
			orEmpty(part.wear).forEach((skill, level) -> skills.merge(skill, level, Math::max));
			if (part.sum != null)
			{
				part.sum.missing(state).forEach((skill, level) -> skills.merge(skill, level, Math::max));
			}
			quests.addAll(orEmpty(part.quests));
			orEmpty(part.started).stream().filter(quest -> !log.isStarted(quest)).forEach(quest -> quests.addAll(log.before(quest)));
			if (source != null)
			{
				orEmpty(source.skills).forEach((skill, level) -> skills.merge(skill, level, Math::max));
				quests.addAll(orEmpty(source.quests));
			}
		}
		// Quests need levels and other quests of their own.
		final Set<String> chain = new LinkedHashSet<>();
		quests.forEach(quest -> chain.addAll(log.chain(quest)));
		chain.forEach(quest -> log.skills(quest).forEach((skill, level) -> skills.merge(skill, level, Math::max)));
		final Need need = new Need();
		need.name = name(key);
		skills.forEach((skill, level) -> need.xp += Math.max(0, xpFor(level) - xp.getOrDefault(skill, 0)));
		need.quests = chain.size();
		need.tasks = goal == null || goal.diary == null ? null : tasks(goal, state);
		need.done = isReached(key, state);
		final int combat = Math.max(all.stream().mapToInt(part -> Math.max(part.combat, part.adviceCombat)).max().orElse(0),
			chain.stream().mapToInt(quest -> log.info(quest).combat).max().orElse(0));
		need.combat = combat > state.combatLevel() ? combat : 0;
		if (need.tasks != null && tasksDone(goal, state) >= goal.diary.tasks)
		{
			// Only the reward is left, whatever the levels are.
			need.xp = need.quests = need.combat = 0;
		}
		need.ready = !need.done && need.xp == 0 && need.combat == 0 && (goal == null ? log.ready(id) : need.quests == 0);
		return need;
	}

	/** This goal and the goals it needs, as far as they are not reached. */
	private void addNeeds(CoachData.Goal goal, PlayerState state, Set<CoachData.Goal> all)
	{
		if (all.add(goal))
		{
			data.goals.stream().filter(other -> orEmpty(goal.needs).contains(other.id) && !isDone(other, state)).forEach(other -> addNeeds(other, state, all));
		}
	}

	static String skillName(String skill)
	{
		return skill.charAt(0) + skill.substring(1).toLowerCase();
	}

	private String questTitle(String quest)
	{
		final CoachData.QuestInfo info = data.quests.get(quest);
		return info == null || info.name == null ? questName(quest) : info.name;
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

	static <T> List<T> orEmpty(List<T> list)
	{
		return list == null ? Collections.emptyList() : list;
	}

	static Map<String, Integer> orEmpty(Map<String, Integer> map)
	{
		return map == null ? Collections.emptyMap() : map;
	}
}
