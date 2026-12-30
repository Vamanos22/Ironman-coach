package com.ironmancoach;

import java.util.HashMap;
import java.util.Map;

/** How fast an account kills with the best gear it has, for the time that drops take. */
class Damage
{
	/** Part of the usual time for a kill that goes to other things than fighting, such as banking and waiting. */
	private static final double NOT_FIGHTING = 0.3;
	/** From this many times the usual time the gear is not good enough yet. */
	static final double TOO_SLOW = 2.5;

	private Damage()
	{
	}

	/** Damage per second by source, for the places where one fight is all there is to it. This takes a while. */
	static Map<String, Double> of(CoachData data, PlayerState state)
	{
		final Map<String, Double> damage = new HashMap<>();
		for (CoachData.Source source : data.sources)
		{
			if (source.fights > 0)
			{
				StyleAdvisor.compare(state, source).stream()
					.filter(option -> option.setup != null && option.verdict != StyleAdvisor.Verdict.AVOID && option.verdict != StyleAdvisor.Verdict.BLOCKED)
					.mapToDouble(option -> option.dps).max().ifPresent(most -> damage.put(source.id, most));
			}
		}
		return damage;
	}

	/** Completions per hour: what is usual, or less when the gear of the player does not do enough damage for that. */
	static double perHour(CoachData.Source source, PlayerState state)
	{
		return isLimit(source, state) ? 3600 / seconds(source, state) : source.perHour;
	}

	/** True when the damage of the player decides how long it takes. */
	static boolean isLimit(CoachData.Source source, PlayerState state)
	{
		return state.damage.getOrDefault(source.id, 0.0) > 0 && seconds(source, state) > 3600 / source.perHour;
	}

	static boolean isTooSlow(CoachData.Source source, PlayerState state)
	{
		return isLimit(source, state) && seconds(source, state) > TOO_SLOW * 3600 / source.perHour;
	}

	private static double seconds(CoachData.Source source, PlayerState state)
	{
		return seconds(source, state.damage.get(source.id));
	}

	/** The time for one completion with this much damage per second, banking included. */
	static double seconds(CoachData.Source source, double damage)
	{
		return source.fights * source.target.hp / damage + NOT_FIGHTING * 3600 / source.perHour;
	}
}
