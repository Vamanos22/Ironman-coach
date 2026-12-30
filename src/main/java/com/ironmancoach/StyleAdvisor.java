package com.ironmancoach;

import java.util.ArrayList;
import java.util.List;

/** Compares melee, ranged and magic at one boss, each with the best the player owns for it. */
class StyleAdvisor
{
	/** From this share of the best damage a style is as good a choice. */
	private static final double CLOSE = 0.9;
	private static final double SLOW = 0.6;

	enum Verdict
	{
		BEST("Best choice", "best"), GOOD("Also good", "good"), GROUP("Fastest on groups", "groups"), SLOWER("Works, but slower", "slower"), WEAK("Weak with your gear", "weak"),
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
		Option best = null;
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
			if (option.verdict == null && (best == null || option.dps > best.dps))
			{
				best = option;
			}
			options.add(option);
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
