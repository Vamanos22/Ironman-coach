package com.ironmancoach;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Compares melee, ranged and magic at one boss, each with the best the player owns for it. */
class StyleAdvisor
{
	/** From this share of the best damage a style is as good a choice. */
	private static final double CLOSE = 0.9;
	private static final double SLOW = 0.6;
	private static final String SLAYER = "Slayer";
	/** The style of the guides comes first when it does at least this share of the best damage. */
	private static final double MAIN = 0.5;

	enum Verdict
	{
		BEST("Best choice", "best"), GOOD("Also good", "good"), GROUP("Fastest on groups", "groups"), HARDER("More damage, but harder", "harder"), SLOWER("Works, but slower", "slower"), WEAK("Weak with your gear", "weak"),
		AVOID("Better not", "avoid"), NO_AMMO("No ammo for your weapon", "no ammo"), NO_WEAPON("You have no weapon for this", "no weapon"), BLOCKED("Does not work", "no use");

		final String text;
		/** The same in one or two words. */
		final String brief;

		Verdict(String text, String brief)
		{
			this.text = text;
			this.brief = brief;
		}
	}

	static class Option
	{
		GearAdvisor.Choice choice;
		/** The best setup, or null without a weapon for it. */
		GearAdvisor.Setup setup;
		double dps;
		Verdict verdict;
		/** What to know about it, or null. */
		String text;
	}

	private StyleAdvisor()
	{
	}

	/** Melee, ranged and magic, and a group of targets where that works. */
	static List<Option> compare(PlayerState state, CoachData.Source source)
	{
		final List<Option> options = new ArrayList<>();
		for (GearAdvisor.Choice choice : GearAdvisor.Choice.values())
		{
			if (choice == GearAdvisor.Choice.BARRAGE && source.target.barrage == null)
			{
				continue;
			}
			final CoachData.Choice notes = source.target.choices.get(choice.name());
			final GearAdvisor gear = new GearAdvisor(state, source, choice);
			final Option option = new Option();
			option.choice = choice;
			option.text = choice == GearAdvisor.Choice.BARRAGE ? source.target.barrage : notes == null ? null : notes.text;
			option.setup = gear.best(state.gear);
			option.dps = option.setup == null ? 0 : gear.overall(option.setup);
			option.verdict = notes != null && notes.blocked ? Verdict.BLOCKED
				: option.setup == null ? gear.lacksAmmo(state.gear) ? Verdict.NO_AMMO : Verdict.NO_WEAPON
				: notes != null && notes.avoid ? Verdict.AVOID : null;
			if (choice == GearAdvisor.Choice.BARRAGE && option.setup != null)
			{
				// Hits several targets, so it is not compared with the others.
				option.verdict = Verdict.GROUP;
			}
			options.add(option);
		}
		final Option best = Stream.of(true, false).map(strict -> options.stream().filter(option -> option.verdict == null && (!strict || suits(source, option.choice, option.setup)))
			.max(Comparator.comparingDouble(option -> option.dps))).filter(Optional::isPresent).map(Optional::get).findFirst().orElse(null);
		final Option main = main(source, options, best);
		if (main != null)
		{
			main.verdict = Verdict.BEST;
			options.stream().filter(option -> option.verdict == null && option.dps > main.dps).forEach(option -> option.verdict = Verdict.HARDER);
		}
		else if (best != null && SLAYER.equals(source.group) && source.target.choices.values().stream().noneMatch(choice -> choice.main))
		{
			// On a long task melee is the better choice when it is nearly as fast: it costs no ammo, charges or runes.
			options.stream().filter(option -> option.verdict == null && option != best && option.choice == GearAdvisor.Choice.MELEE && option.dps >= best.dps * CLOSE).findFirst()
				.ifPresent(melee ->
				{
					melee.verdict = Verdict.BEST;
					best.verdict = Verdict.GOOD;
				});
		}
		for (Option option : options)
		{
			if (option.verdict == Verdict.GROUP && best != null && option.dps < best.dps)
			{
				option.verdict = Verdict.SLOWER;
			}
			if (option.verdict == null)
			{
				final double share = option.dps / best.dps;
				option.verdict = option == best ? Verdict.BEST : share >= CLOSE ? Verdict.GOOD : share >= SLOW ? Verdict.SLOWER : Verdict.WEAK;
			}
		}
		return options;
	}

	/** False for a style that is only good here with a weapon that the player does not have. */
	static boolean suits(CoachData.Source source, GearAdvisor.Choice choice, GearAdvisor.Setup setup)
	{
		final CoachData.Choice notes = source.target.choices.get(choice.name());
		return notes == null || notes.only == null || setup.worn[Equip.WEAPON].matches(notes.only);
	}

	/** The style that the guides use here while another one does more damage, or null when there is nothing special. */
	private static Option main(CoachData.Source source, List<Option> options, Option best)
	{
		return options.stream().filter(option -> option.verdict == null && option != best && option.dps >= best.dps * MAIN)
			.filter(option -> source.target.choices.containsKey(option.choice.name()) && source.target.choices.get(option.choice.name()).main).findFirst().orElse(null);
	}

	/** The one to show first, or null when the player has no weapon at all. */
	static Option first(List<Option> options)
	{
		Option first = null;
		for (Option option : options)
		{
			if (option.setup != null && (first == null || option.verdict.compareTo(first.verdict) < 0))
			{
				first = option;
			}
		}
		return first;
	}
}
