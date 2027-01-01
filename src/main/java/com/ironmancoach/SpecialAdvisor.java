package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Picks which special attacks to open a fight with. Every option is worked out against this boss: what the special
 * does itself, minus the normal attacks it replaces, plus what a lower Defence is worth for the rest of the kill.
 */
class SpecialAdvisor
{
	private static final int FULL = 100;
	/** Below this share of the boss's health it is not worth the switch. */
	private static final double WORTH_IT = 0.01;
	/** Hitpoints from which it is worth it to take a warhammer out for one hit with a bow or staff. */
	private static final int LONG_FIGHT = 200;

	static class Plan
	{
		/** Weapons in the order to use them. */
		final List<Equip> weapons = new ArrayList<>();
		final List<Integer> times = new ArrayList<>();
		/** Extra damage over one kill. */
		double gain;
	}

	/** A special attack weapon with the rest of the main setup. */
	private static class Option
	{
		Equip weapon;
		GearAdvisor.Setup setup;
		CoachData.Use use;
	}

	private final GearAdvisor gear;
	private final ItemEffects effects;
	private final CoachData.Target target;
	private final GearAdvisor.Setup main;
	private final double damagePerSecond;

	SpecialAdvisor(GearAdvisor gear, ItemEffects effects, CoachData.Target target, GearAdvisor.Setup main)
	{
		this.gear = gear;
		this.effects = effects;
		this.target = target;
		this.main = main;
		this.damagePerSecond = gear.dps(main, target.defence, target.magicBonus);
	}

	/** The same with only the weapons that the player chose, by name, as long as he has one of those and it does something here. */
	Plan plan(Collection<Equip> owned, List<String> chosen)
	{
		final Plan own = chosen == null ? null : plan(owned.stream().filter(item -> item.slot != Equip.WEAPON || chosen.contains(Pins.name(item))).collect(Collectors.toList()));
		return own != null ? own : plan(owned);
	}

	/** What every weapon does by itself, best first. Each plan is for one weapon. */
	List<Plan> each(Collection<Equip> owned)
	{
		final Set<String> seen = new HashSet<>();
		return owned.stream().filter(item -> item.slot == Equip.WEAPON && seen.add(Pins.name(item)))
			.map(item -> plan(owned.stream().filter(other -> other == item || other.slot != Equip.WEAPON).collect(Collectors.toList())))
			.filter(Objects::nonNull).sorted(Comparator.comparingDouble((Plan plan) -> plan.gain).reversed()).collect(Collectors.toList());
	}

	/** The best use of one full bar of special attack energy, or null when there is nothing worth it. */
	Plan plan(Collection<Equip> owned)
	{
		final List<Option> options = new ArrayList<>();
		for (Equip item : owned)
		{
			final CoachData.Effect effect = item.slot == Equip.WEAPON && item.usable() ? effects.of(item.key) : null;
			if (effect != null && effect.use != null && (!effect.use.demonOnly || target.is("demon")) && (target.noSpecials == null || !item.matches(target.noSpecials)))
			{
				final Option option = option(item, effect.use, owned);
				if (option != null)
				{
					options.add(option);
				}
			}
		}

		Plan best = null;
		for (Option first : options)
		{
			for (int a = 1; a * first.use.energy <= FULL; a++)
			{
				best = better(best, first, a, null, 0);
				for (Option second : options)
				{
					final int b = (FULL - a * first.use.energy) / second.use.energy;
					// The same weapon with another look is no second one.
					if (second.use != first.use && b > 0)
					{
						best = better(best, first, a, second, b);
					}
				}
			}
		}
		return best != null && best.gain > target.hp * WORTH_IT ? best : null;
	}

	private Option option(Equip weapon, CoachData.Use use, Collection<Equip> owned)
	{
		Option best = null;
		double bestDamage = 0;
		for (GearAdvisor.Style style : gear.specialStyles())
		{
			if (!gear.works(weapon, style) || !gear.isLoaded(weapon, style, owned) || !worthSwitching(style, use) || target.noDrain && drains(use) && weapon != main.worn[Equip.WEAPON])
			{
				continue;
			}
			final GearAdvisor.Setup setup = gear.swap(main, weapon, style, owned);
			final double damage = gear.attack(setup, target.defence, target.magicBonus, use).average;
			if (damage > bestDamage)
			{
				best = new Option();
				best.weapon = weapon;
				best.setup = setup;
				best.use = use;
				bestDamage = damage;
			}
		}
		return best;
	}

	/**
	 * With the gear of another style on, only a special that lowers the Defence is worth it, such as that of a Dragon warhammer, or that of
	 * a Voidwaker, which never misses. A lower Defence has to last for more than a few hits. Nobody takes claws to a fight with a bow, except in a few short fights such as those at Barrows.
	 */
	private boolean worthSwitching(GearAdvisor.Style style, CoachData.Use use)
	{
		return target.meleeSpecials && style.melee() || GearAdvisor.Choice.of(style) == GearAdvisor.Choice.of(main.style) || "SURE".equals(use.kind)
			|| target.hp >= LONG_FIGHT && target.floor < target.defence && drains(use);
	}

	private static boolean drains(CoachData.Use use)
	{
		return use.drain > 0 || use.drainBase > 0 || use.drainByDamage;
	}

	private Plan better(Plan best, Option first, int a, Option second, int b)
	{
		final double[] fight = {target.defence, target.magicBonus, 0};
		use(first, a, fight);
		if (second != null)
		{
			use(second, b, fight);
		}
		// The lower Defence helps for the whole kill, unless it comes back quickly. Then it is half as low on average until it is back.
		final double faster = gear.dps(main, fight[0], fight[1]) - damagePerSecond;
		final double kill = target.hp / damagePerSecond;
		final double lasts = target.recovers > 0 ? Math.min(kill, (target.defence - fight[0]) * target.recovers / 2) : kill;
		final double gain = fight[2] + faster * lasts;
		if (best != null && best.gain >= gain)
		{
			return best;
		}
		final Plan plan = new Plan();
		plan.gain = gain;
		plan.weapons.add(first.weapon);
		plan.times.add(a);
		if (second != null)
		{
			plan.weapons.add(second.weapon);
			plan.times.add(b);
		}
		return plan;
	}

	/** Works out a number of specials in a row. The fight is Defence, magic defence bonus and damage gained. */
	private void use(Option option, int times, double[] fight)
	{
		final CoachData.Use use = option.use;
		for (int i = 0; i < times; i++)
		{
			final GearAdvisor.Attack attack = gear.attack(option.setup, fight[0], fight[1], use);
			final double replaced = gear.dps(main, fight[0], fight[1]) * attack.seconds;
			fight[2] += attack.average - replaced;

			double drain = attack.hit * (use.drain * fight[0] + (target.is("demon") ? use.drainDemon : use.drainBase) * target.defence);
			if (use.drainByDamage)
			{
				drain += attack.average;
			}
			if ("RALOS".equals(use.kind))
			{
				drain += attack.hit * target.magic / 4;
			}
			if ("AYAK".equals(use.kind) && fight[1] > 0)
			{
				fight[1] = Math.max(0, fight[1] - attack.average);
			}
			fight[0] = Math.max(Math.min(target.floor, fight[0]), fight[0] - drain);
		}
	}
}
