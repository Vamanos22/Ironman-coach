package com.ironmancoach;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Whether a boss is worth a try with the gear and levels of the player. It says nothing about how well he knows the
 * fight, so there is no chance in percent, and who has killed it before is never told that it is too early.
 */
class Readiness
{
	/** Up to this many times the usual time a kill still goes well; the usual time is that of players with strong gear. */
	private static final double GOES_WELL = 1.5;
	/** Advised levels that are an estimate only say "not yet" to who has less than this part of them. */
	private static final double FAR_BELOW = 0.6;
	/** From this many kills on the player has shown that he can do it. */
	private static final int KNOWS_IT = 5;
	private static final List<String> SURVIVAL = Arrays.asList("DEFENCE", "HITPOINTS", "PRAYER");
	private static final Map<String, GearAdvisor.Choice> STYLES = new HashMap<>();

	static
	{
		STYLES.put("ATTACK", GearAdvisor.Choice.MELEE);
		STYLES.put("STRENGTH", GearAdvisor.Choice.MELEE);
		STYLES.put("RANGED", GearAdvisor.Choice.RANGED);
		STYLES.put("MAGIC", GearAdvisor.Choice.MAGIC);
	}

	enum Verdict
	{
		READY("Ready"), SLOW("Doable, but slow"), HARD("Doable, but hard"), NOT_YET("Not yet");

		final String text;

		Verdict(String text)
		{
			this.text = text;
		}
	}

	final Verdict verdict;
	/** Why, in short sentences. */
	final List<String> reasons = new ArrayList<>();

	private Readiness(CoachData.Source source, StyleAdvisor.Option option, PlayerState state)
	{
		final Map<String, Integer> low = low(source, option.choice, state);
		final Double own = state.pace.get(source.id);
		final double usual = source.perHour;
		final double pace = own != null ? own : source.fights > 0 ? Math.min(usual, 3600 / Damage.seconds(source, option.dps)) : usual;
		final boolean slow = pace * GOES_WELL < usual;
		final boolean tooSlow = pace * Damage.TOO_SLOW < usual;
		final List<String> gear = source.fights > 0 ? new ArrayList<>() : Advisor.orEmpty(source.adviceGear).stream()
			.filter(advised -> !state.canUse(advised.items)).map(advised -> advised.name).collect(Collectors.toList());
		final int kills = state.killCounts.getOrDefault(source.id, 0);

		if (source.key != null)
		{
			reasons.add((pace < usual ? "A kill takes about " + number(60 / pace) + " minutes. Usual is " : "You kill as fast as usual: ") + "~" + number(60 / usual) + " minutes.");
			reasons.add("Every kill costs " + source.key + ".");
		}
		else if (own != null)
		{
			reasons.add("You do about " + number(own) + " " + kills(source) + " per hour yourself. Usual is " + usual(source) + ".");
		}
		else if (source.fights > 0)
		{
			reasons.add(pace < usual ? "About " + number(pace) + " " + kills(source) + " per hour, with banking. Usual is " + usual(source) + "."
				: "You kill as fast as usual: " + usual(source) + " " + kills(source) + " per hour, with banking.");
		}
		if (!low.isEmpty())
		{
			reasons.add((source.guessed ? "Advised, as an estimate: " : "Advised: ")
				+ low.entrySet().stream().map(e -> e.getValue() + " " + Advisor.skillName(e.getKey()) + " (you have " + state.level(e.getKey()) + ")")
				.collect(Collectors.joining(", ")) + ".");
		}
		if (!gear.isEmpty())
		{
			reasons.add("Advised: " + String.join(", ", gear) + ".");
		}
		if (low.isEmpty() && gear.isEmpty() && source.adviceSkills != null)
		{
			reasons.add("Your levels are high enough.");
		}
		// Who has a pace of his own here already knows how to do it.
		final CoachData.MustWear missing = own != null ? null : new GearAdvisor(state, source, option.choice).missing(option.setup);
		if (missing != null)
		{
			reasons.add(0, missing.text);
			if (kills < KNOWS_IT)
			{
				verdict = Verdict.NOT_YET;
				return;
			}
		}
		final boolean weak = source.guessed ? low.entrySet().stream().anyMatch(advised -> state.level(advised.getKey()) < FAR_BELOW * advised.getValue())
			: Advisor.tooWeak(low, source.death, state);
		if ((weak || tooSlow) && kills < KNOWS_IT)
		{
			verdict = Verdict.NOT_YET;
			if (tooSlow)
			{
				reasons.add("You need more damage first: see Upgrades.");
			}
			return;
		}
		if (weak || tooSlow || missing != null)
		{
			reasons.add("But you have killed it " + Advisor.number(kills) + " times already.");
		}
		verdict = slow ? Verdict.SLOW : low.isEmpty() && gear.isEmpty() ? Verdict.READY : Verdict.HARD;
	}

	/** Null when there is nothing to go by: no levels, no pace, or a style that is a bad idea here anyway. */
	static Readiness of(CoachData.Source source, StyleAdvisor.Option option, PlayerState state)
	{
		return option.verdict == StyleAdvisor.Verdict.AVOID || source.fights == 0 && source.adviceSkills == null ? null : new Readiness(source, option, state);
	}

	/**
	 * The advised levels that are too low. What the attack levels do is already in the damage, so they only count for
	 * another style that is needed too, or when the pace says nothing.
	 */
	private static Map<String, Integer> low(CoachData.Source source, GearAdvisor.Choice shown, PlayerState state)
	{
		final Map<String, Integer> low = new LinkedHashMap<>();
		Advisor.orEmpty(source.adviceSkills).forEach((skill, level) ->
		{
			final GearAdvisor.Choice style = STYLES.get(skill);
			final boolean needed = style != null && source.kit != null && Advisor.orEmpty(source.kit.swaps).stream().anyMatch(swap -> swap.choice.equals(style.name()));
			final boolean counts = SURVIVAL.contains(skill) || (style == shown ? source.fights == 0 : needed);
			if (counts && state.level(skill) < level)
			{
				low.put(skill, level);
			}
		});
		return low;
	}

	private static String kills(CoachData.Source source)
	{
		return source.fights > 2 ? "runs" : "kills";
	}

	/** The usual pace; "~" when it is not from the wiki. */
	private static String usual(CoachData.Source source)
	{
		return (source.wiki == null ? "~" : "") + number(source.perHour);
	}

	private static String number(double pace)
	{
		return String.format(Locale.ENGLISH, pace < 9.95 ? "%.1f" : "%.0f", pace).replaceFirst("\\.0$", "");
	}
}
