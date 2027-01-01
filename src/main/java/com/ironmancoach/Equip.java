package com.ironmancoach;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** An item that can be worn, with the bonuses that matter for choosing it. */
class Equip
{
	static final int HEAD = 0;
	static final int CAPE = 1;
	static final int NECK = 2;
	static final int WEAPON = 3;
	static final int BODY = 4;
	static final int SHIELD = 5;
	static final int LEGS = 7;
	static final int HANDS = 9;
	static final int FEET = 10;
	static final int RING = 12;
	static final int AMMO = 13;
	static final int SLOTS = 14;
	/** Fewer arrows, bolts, knives or darts than this are left out of the gear. */
	static final int HANDFUL = 25;

	/** Words in front of a name that only say what it looks like. */
	private static final String OTHER_COLOUR = "^(radiant (?=oathplate)|sanguine (?=torva|scythe)|holy (?=ghrazi|sanguinesti|scythe)|echo (?=ahrim|virtus|venator)"
		+ "|twisted (?=ancestral)|(volcanic|frozen) (?=abyssal whip)|blessed (?=dizana))";

	private final transient Map<String, Boolean> matched = new ConcurrentHashMap<>();

	int id;
	String name;
	/** The name in lower case and without the word for another colour, which is what the rules look at. */
	String key;
	int slot;
	boolean twoHanded;
	int stab;
	int slash;
	int crush;
	int magic;
	int ranged;
	int strength;
	int rangedStrength;
	double magicDamage;
	/** In kilograms. */
	double weight;
	int prayer;
	int speed;
	/** What it costs on the Grand Exchange, 0 when it is not sold there. */
	long price;
	/** All defence bonuses together. */
	int defence;
	/** The defence bonus against every style, by its name. */
	Map<String, Integer> defences = Collections.emptyMap();

	/** Levels needed to wear it, by skill enum name. */
	Map<String, Integer> needs = Collections.emptyMap();
	/** Quest needed to wield it, and how it is called; null for almost everything. */
	String quest;
	String questName;
	/** Diary needed to wield it, or null. */
	CoachData.WearDiary diary;

	boolean wearable(PlayerState state)
	{
		return questDone(state) && diaryDone(state)
			&& needs.entrySet().stream().allMatch(need -> state.level(need.getKey()) >= need.getValue());
	}

	/** How many levels the player is away from it, all skills together. */
	int levelsMissing(PlayerState state)
	{
		return needs.entrySet().stream().mapToInt(need -> Math.max(0, need.getValue() - state.level(need.getKey()))).sum();
	}

	/** The levels and the quest the player still lacks, for example "75 Ranged". */
	String missing(PlayerState state)
	{
		final Stream<String> levels = needs.entrySet().stream()
			.filter(need -> state.level(need.getKey()) < need.getValue())
			.map(need -> need.getValue() + " " + Advisor.skillName(need.getKey()));
		final Stream<String> others = Stream.of(questDone(state) ? "" : questName, diaryDone(state) ? "" : diary.name)
			.filter(other -> !other.isEmpty());
		return Stream.concat(levels, others).collect(Collectors.joining(", "));
	}

	private boolean questDone(PlayerState state)
	{
		return quest == null || state.finishedQuests.contains(quest);
	}

	private boolean diaryDone(PlayerState state)
	{
		return diary == null || state.varbits.contains(diary.varbit);
	}

	/** Broken and empty items cannot be used as they are, and the silvthrill ballista only fires at the portals of its quest. */
	boolean usable()
	{
		return !matches(".*(\\(uncharged\\)|\\(inactive\\)|\\(broken\\)|\\(empty\\)|\\(damaged\\)| 0$).*|silvthrill (ballista|javelin).*");
	}

	/** The name that the rules know an item by: a radiant oathplate helm does the same as any oathplate helm. */
	static String plain(String name)
	{
		return name.toLowerCase().replaceFirst(OTHER_COLOUR, "").replace("blazing blowpipe", "toxic blowpipe").replaceFirst("^(magma|tanzanite) helm", "serpentine helm");
	}

	/** Whether the whole key fits this pattern. The answers are kept, because the same questions come back all the time. */
	boolean matches(String pattern)
	{
		final Boolean known = matched.get(pattern);
		return known != null ? known : matched.computeIfAbsent(pattern, p -> key.matches(p));
	}
}
