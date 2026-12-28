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

	private final transient Map<String, Boolean> matched = new ConcurrentHashMap<>();

	int id;
	String name;
	/** The name in lower case, which is what the rules look at. */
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
	int prayer;
	int speed;
	/** All defence bonuses together. */
	int defence;

	/** Levels needed to wear it, by skill enum name. */
	Map<String, Integer> needs = Collections.emptyMap();
	/** Quest needed to wield it, and how it is called; null for almost everything. */
	String quest;
	String questName;

	boolean wearable(PlayerState state)
	{
		return (quest == null || state.finishedQuests.contains(quest))
			&& needs.entrySet().stream().allMatch(need -> state.level(need.getKey()) >= need.getValue());
	}

	/** The levels and the quest the player still lacks, for example "75 Ranged". */
	String missing(PlayerState state)
	{
		return Stream.concat(needs.entrySet().stream()
				.filter(need -> state.level(need.getKey()) < need.getValue())
				.map(need -> need.getValue() + " " + Advisor.skillName(need.getKey())),
			quest == null || state.finishedQuests.contains(quest) ? Stream.empty() : Stream.of(questName))
			.collect(Collectors.joining(", "));
	}

	/** Broken and empty items cannot be used as they are. */
	boolean usable()
	{
		return !matches(".*(\\(uncharged\\)|\\(inactive\\)|\\(broken\\)|\\(empty\\)|\\(damaged\\)| 0$).*");
	}

	/** Whether the whole key fits this pattern. The answers are kept, because the same questions come back all the time. */
	boolean matches(String pattern)
	{
		return matched.computeIfAbsent(pattern, p -> key.matches(p));
	}
}
