package com.ironmancoach;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** What the player has hidden. A hidden skill comes back once it has the level the card was for. */
class Hidden
{
	private static final String SKILL = "skill:";

	/** Keys of the cards, with the level they come back at, or 0 for only when the player asks. */
	private final Map<String, Integer> until = new TreeMap<>();

	/** Reads "goal:id", "quest:ID", "skill:ID" and "skill:ID:level". The first versions saved no level. */
	static Hidden parse(Collection<String> saved)
	{
		final Hidden hidden = new Hidden();
		for (String entry : saved)
		{
			final String[] parts = entry.split(":");
			if (parts.length == 3 && parts[2].matches("\\d{1,2}"))
			{
				hidden.until.put(parts[0] + ":" + parts[1], Integer.parseInt(parts[2]));
			}
			else
			{
				hidden.until.put(entry, 0);
			}
		}
		return hidden;
	}

	List<String> save()
	{
		return until.entrySet().stream().map(e -> e.getValue() == 0 ? e.getKey() : e.getKey() + ":" + e.getValue()).collect(Collectors.toList());
	}

	void add(String key, int level)
	{
		until.put(key, key.startsWith(SKILL) ? level : 0);
	}

	void remove(String key)
	{
		until.remove(key);
	}

	void clear()
	{
		until.clear();
	}

	/** Brings back the skills that have reached their level. Returns true when there were any. */
	boolean bringBack(Map<String, Integer> levels)
	{
		return until.entrySet().removeIf(e -> e.getValue() > 0
			&& levels.getOrDefault(e.getKey().substring(SKILL.length()), 0) >= e.getValue());
	}

	Map<String, Integer> all()
	{
		return Collections.unmodifiableMap(until);
	}
}
