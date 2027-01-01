package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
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
 * Puts together one set of gear and switches for a whole raid or all waves. It starts with the gear for the longest
 * fight, makes sure there is a weapon for every style, and then adds whatever saves the most time per slot.
 */
class RunAdvisor
{
	/** Slots left for food, whatever the switches would add. */
	private static final int FOOD = 2;
	private static final int SPECIALS = 2;
	private static final int TRADES = 4;
	/** Upgrades are only looked up for the longest fights, because it takes time. */
	private static final int UPGRADE_FIGHTS = 5;
	/** A piece has to save at least this share of the run to be worth its slot. */
	private static final double WORTH_A_SLOT = 0.003;
	/** A style that is needed anyway is chosen when it is nearly as good. */
	private static final double NEEDED_ANYWAY = 1.08;
	/** A special attack weapon has to be good for at least this share of the damage. */
	private static final double WORTH_A_SPECIAL = 0.004;
	/** A style where the player chose something himself always goes first. */
	private static final double CHOSEN = 1e6;
	/** Another style has to be at least this much better before a fight changes to it. */
	private static final double BETTER_STYLE = 1.03;

	/** A second piece for the same slot and style has to save this share of the run, because nobody changes a helmet for next to nothing. */
	private static final double WORTH_A_SECOND = 0.01;
	/** The same for a second weapon, and when it is only for one fight: nobody brings a whip next to a fang for just that. */
	private static final double WORTH_A_SECOND_WEAPON = 0.015;
	private static final double WORTH_ONE_FIGHT = 0.025;
	private static final List<Integer> ONE_IS_ENOUGH = List.of(Equip.HEAD, Equip.BODY, Equip.LEGS, Equip.HANDS, Equip.FEET);
	/** These also save arrows and darts, so they stay whatever they do for the damage. */
	private static final String SAVES_AMMO = ".*(ava's|assembler|accumulator|dizana's).*";
	/** From this share of the run a fight is long enough to put on the whole set: no robes for melee when the platelegs are there. */
	private static final int LONG = 8;
	/** Changing gear for a fight has to add more than this share of the damage there. */
	private static final double WORTH_A_CHANGE = 0.01;

	/** One fight of the run. */
	static class Part
	{
		CoachData.Fight fight;
		CoachData.Source place;
		GearAdvisor.Choice choice;
		GearAdvisor gear;
		/** The best the player owns for just this fight, and what it is with the items that come along. */
		GearAdvisor.Setup full;
		GearAdvisor.Setup now;
		/** The damage per second of the best style for this fight, also when another one is used. */
		double most;
		/** This fight with every style that works, this one included. */
		List<Part> styles;
		/** True when a style that is only good with certain weapons does not count without them. */
		boolean strict;

		/** The same fight for another try. */
		Part copy()
		{
			final Part part = new Part();
			part.fight = fight;
			part.place = place;
			part.choice = choice;
			part.gear = gear;
			part.full = full;
			part.most = most;
			part.strict = strict;
			return part;
		}

		/** The best setup from these items, or null when there is no good weapon for this style. */
		GearAdvisor.Setup best(Collection<Equip> items)
		{
			final GearAdvisor.Setup setup = gear.best(items);
			if (setup == null || strict && !StyleAdvisor.suits(place, choice, setup))
			{
				return null;
			}
			// A weapon that does not reach far enough is only for who has no other at all.
			final String avoid = place.target.avoid;
			return avoid != null && full != null && setup.worn[Equip.WEAPON].matches(avoid) && !full.worn[Equip.WEAPON].matches(avoid) ? null : setup;
		}
	}

	final List<Part> parts = new ArrayList<>();
	/** Fights the player has no weapon for. */
	final List<String> without = new ArrayList<>();
	/** What to wear for the first fight, or null when nothing works at all. */
	GearAdvisor.Setup start;
	/** Everything else that is worn at some point. */
	final List<Equip> switches = new ArrayList<>();
	/** Weapons that only come along for their special attack, and where to use them. */
	final Map<Equip, String> specials = new LinkedHashMap<>();

	/** Something else for the slot of an item, with the fights where it works and what it does to the damage of the whole run, as a share. */
	static class Change
	{
		Equip item;
		/** What to wear in each of those fights. */
		final Map<Part, GearAdvisor.Setup> setups = new LinkedHashMap<>();
		double more;
	}

	private final Set<Equip> bag = new LinkedHashSet<>();
	/** What is not worth it next to another piece for the same slot. */
	private final Set<Equip> spare = new HashSet<>();
	private final double total;

	/**
	 * The best set for a run. There is no quick way to be sure of that, so a few ways to put it together are tried.
	 * When fights that leave a choice end up with different styles, doing them all in one style is one of those: that
	 * is often better, because a full set for every style does not fit.
	 */
	static RunAdvisor of(CoachData data, PlayerState state, CoachData.Source source, ItemEffects effects)
	{
		final List<List<Part>> fights = source.run.stream().map(fight -> styles(data, state, fight)).collect(Collectors.toList());
		RunAdvisor best = together(data, state, source, fights);
		final Set<GearAdvisor.Book> books = best.books();
		if (books.size() > 1)
		{
			// Nobody can change spellbooks on the way, so the one that is worth the most stays.
			best = books.stream().map(book -> together(data, state, source, fights.stream().map(fight -> with(book, state, fight)).collect(Collectors.toList())))
				.max(Comparator.comparingInt(RunAdvisor::pinned).thenComparingDouble(RunAdvisor::score)).orElse(best);
		}
		if (!best.parts.isEmpty())
		{
			best.addSpecials(state, effects, state.pins.specials(source.id, Pins.RUN));
		}
		return best;
	}

	private static RunAdvisor together(CoachData data, PlayerState state, CoachData.Source source, List<List<Part>> fights)
	{
		RunAdvisor best = new RunAdvisor(data, state, source, fights, null, false);
		best = better(best, new RunAdvisor(data, state, source, fights, null, true));
		final Set<String> needed = needed(source);
		final Set<String> chosen = best.parts.stream().map(part -> part.choice.name())
			.filter(style -> !needed.contains(style) && !style.equals(GearAdvisor.Choice.BARRAGE.name())).collect(Collectors.toSet());
		if (chosen.size() > 1)
		{
			for (String style : chosen)
			{
				best = better(best, new RunAdvisor(data, state, source, fights, style, false));
				best = better(best, new RunAdvisor(data, state, source, fights, style, true));
			}
		}
		return best;
	}

	/** The spellbooks that the setups ask for. */
	private Set<GearAdvisor.Book> books()
	{
		return parts.stream().filter(part -> part.now != null && part.now.spell != null).map(part -> GearAdvisor.Book.of(part.now.spell)).collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/** The same fight with only the spells of this book. */
	private static List<Part> with(GearAdvisor.Book book, PlayerState state, List<Part> styles)
	{
		final List<Part> all = new ArrayList<>();
		for (Part old : styles)
		{
			final Part part = old.copy();
			if (part.choice == GearAdvisor.Choice.MAGIC || part.choice == GearAdvisor.Choice.BARRAGE)
			{
				part.gear = new GearAdvisor(state, part.place, part.choice, book).bare();
				part.full = null;
				part.full = part.best(state.gear);
			}
			if (part.full != null)
			{
				all.add(part);
			}
		}
		return all;
	}

	private static RunAdvisor better(RunAdvisor one, RunAdvisor other)
	{
		return other.start != null && other.quality() > one.quality() ? other : one;
	}

	/** Every style that works for a fight, with the best the player owns for it. */
	private static List<Part> styles(CoachData data, PlayerState state, CoachData.Fight fight)
	{
		final List<Part> good = styles(data, state, fight, true);
		return good.isEmpty() ? styles(data, state, fight, false) : good;
	}

	private static List<Part> styles(CoachData data, PlayerState state, CoachData.Fight fight, boolean strict)
	{
		final List<Part> styles = new ArrayList<>();
		for (String style : fight.styles)
		{
			final Part part = new Part();
			part.fight = fight;
			part.strict = strict;
			part.place = data.place(fight.place);
			part.choice = GearAdvisor.Choice.valueOf(style);
			part.gear = new GearAdvisor(state, part.place, part.choice).bare();
			part.full = part.best(state.gear);
			if (part.full != null)
			{
				styles.add(part);
			}
		}
		// What the player chose himself is compared with the best he could have on.
		final double most = styles.stream().mapToDouble(part -> part.full.pinned.isEmpty() ? part.full.dps : Math.max(part.full.dps, part.gear.free().bare().best(state.gear).dps)).max().orElse(0);
		styles.forEach(part -> part.most = most);
		return styles;
	}

	/** One way to put it together: with the preferred style where that is possible, and changing styles early or only at the end. */
	private RunAdvisor(CoachData data, PlayerState state, CoachData.Source source, List<List<Part>> fights, String prefer, boolean early)
	{
		choose(source, fights, prefer);
		total = parts.stream().mapToDouble(part -> part.fight.share).sum();
		if (parts.isEmpty())
		{
			return;
		}
		final int room = room(data, state, source.kit) - (source.run.stream().allMatch(fight -> fight.noSpecial) ? 0 : SPECIALS);
		final Part longest = Collections.max(parts, Comparator.comparingDouble(part -> part.fight.share));
		bag.addAll(helpful(longest));
		addPinned();
		update();
		addWeapons();
		// What turns out not to be used makes room for something else.
		for (int round = 0; round < 2; round++)
		{
			fill(room);
			prune();
		}
		if (early && !settle())
		{
			// Nothing to change this early, so this would only be the other way once more.
			return;
		}
		improve(room);
		prune();
		fill(room);
		settle();
		prune();
		for (int round = 0; round < 2; round++)
		{
			oneForEveryFight();
			wearOnlyOne();
			keepOn();
			prune();
			// Something that nobody has to bring any more makes room for another item.
			fill(room);
		}
		keepOn();
		prune();
		start = atTheStart();
		// What only protects costs nothing in a slot where nothing else is worn.
		for (Equip item : GearAdvisor.worn(longest.full))
		{
			if (start.worn[item.slot] == null && item.slot != Equip.WEAPON && item.slot != Equip.AMMO && !(item.slot == Equip.SHIELD && start.worn[Equip.WEAPON].twoHanded))
			{
				start.worn[item.slot] = item;
			}
		}
		final List<Equip> worn = GearAdvisor.worn(start);
		bag.stream().filter(item -> !worn.contains(item)).forEach(switches::add);
		switches.sort(Comparator.comparingInt(this::firstUse).thenComparing(item -> item.slot != Equip.WEAPON));
	}

	/** The best setup for a fight without what only protects, such as a faceguard with a bow: that slot is for something that helps in another fight. */
	private static List<Equip> helpful(Part part)
	{
		return GearAdvisor.worn(part.full).stream().filter(item ->
		{
			if (item.slot == Equip.WEAPON || item.slot == Equip.AMMO || part.place.target.mustWear != null && part.place.target.mustWear.items.contains(item.id))
			{
				return true;
			}
			final GearAdvisor.Setup without = new GearAdvisor.Setup();
			System.arraycopy(part.full.worn, 0, without.worn, 0, without.worn.length);
			without.style = part.full.style;
			without.spell = part.full.spell;
			without.worn[item.slot] = null;
			return part.gear.dps(without) < part.full.dps * 0.9999;
		}).collect(Collectors.toList());
	}

	/** Styles that have to come along because some fight has no other. */
	private static Set<String> needed(CoachData.Source source)
	{
		return source.run.stream().filter(fight -> fight.styles.size() == 1 && !fight.optional)
			.map(fight -> fight.styles.get(0)).collect(Collectors.toSet());
	}

	/** Picks the style for every fight, if possible the preferred one when that is given. */
	private void choose(CoachData.Source source, List<List<Part>> fights, String prefer)
	{
		final Set<String> needed = needed(source);
		for (int i = 0; i < fights.size(); i++)
		{
			final List<Part> styles = fights.get(i).stream().map(Part::copy).collect(Collectors.toList());
			styles.forEach(part -> part.styles = styles);
			if (!styles.isEmpty())
			{
				parts.add(Collections.max(styles, Comparator.comparingDouble(part -> part.full.dps * (part.full.pinned.isEmpty() ? 1 : CHOSEN)
					* (part.choice.name().equals(prefer) ? 1000 : needed.contains(part.choice.name()) ? NEEDED_ANYWAY : 1))));
			}
			else if (!source.run.get(i).optional)
			{
				without.add(source.run.get(i).name);
			}
		}
	}

	/** Slots for switches and special attacks, after everything else that has to come along. */
	private static int room(CoachData data, PlayerState state, CoachData.Kit kit)
	{
		// Something handy that the player does not have takes no space.
		final int items = kit.items.stream()
			.filter(item -> !item.optional || data.supplies.get(item.supply).stream().anyMatch(kind -> state.owns(kind.ids)))
			.mapToInt(item -> item.count).sum();
		// Other styles get one potion of their own, and thralls or spells need a book and runes.
		return Math.max(4, InventoryAdvisor.SIZE - items - (kit.boost > 0 ? kit.boost + 1 : 0) - kit.prayer - kit.brew
			- Math.min(FOOD, kit.food) - (kit.thralls ? 2 : 0));
	}

	/** What the player chose himself comes along, whatever it does. */
	private void addPinned()
	{
		for (Part part : parts)
		{
			part.full.pinned.forEach(slot -> bag.add(part.full.worn[slot]));
			if (part.full.pinned.contains(Equip.WEAPON))
			{
				bag.addAll(weapon(part.full));
			}
		}
	}

	/** How much of what the player chose himself is used. */
	private int pinned()
	{
		return parts.stream().mapToInt(part -> part.full.pinned.size()).sum();
	}

	private boolean isPinned(Equip item)
	{
		// The arrows for a bow belong to it.
		return parts.stream().anyMatch(part -> part.full.pinned.contains(item.slot == Equip.AMMO && !part.full.pinned.contains(item.slot) ? Equip.WEAPON : item.slot) && part.full.worn[item.slot] == item);
	}

	/** The best use of the bag in every fight. */
	private void update()
	{
		for (Part part : parts)
		{
			part.now = part.best(bag);
		}
	}

	/** With only the items in the bag another style can be better than the one that was the best with everything. True when that is so. */
	private boolean settle()
	{
		boolean changed = false;
		for (int i = 0; i < parts.size(); i++)
		{
			Part best = parts.get(i);
			if (!best.full.pinned.isEmpty())
			{
				continue;
			}
			for (Part other : best.styles)
			{
				other.now = other.best(bag);
				if (other.now != null && (best.now == null || other.now.dps > best.now.dps * BETTER_STYLE))
				{
					best = other;
				}
			}
			changed |= parts.set(i, best) != best;
		}
		return changed;
	}

	private static double done(Part part, GearAdvisor.Setup setup)
	{
		return setup == null ? 0 : Math.min(1, part.gear.dps(setup) / part.most) * part.fight.share;
	}

	/** For a style without a weapon: the one that does best in all fights with that style together. */
	private void addWeapons()
	{
		for (Part part : parts)
		{
			if (part.now != null || part.fight.optional)
			{
				continue;
			}
			final List<Part> same = parts.stream().filter(other -> other.choice == part.choice).collect(Collectors.toList());
			List<Equip> best = null;
			double most = -1;
			for (Part other : same)
			{
				final List<Equip> weapon = weapon(other.full);
				final Set<Equip> with = new LinkedHashSet<>(bag);
				with.addAll(weapon);
				final double value = same.stream().mapToDouble(p -> done(p, p.best(with))).sum();
				if (value > most && part.best(with) != null)
				{
					most = value;
					best = weapon;
				}
			}
			if (best != null)
			{
				bag.addAll(best);
				update();
			}
		}
	}

	/** The weapon with the ammo or shield that it was chosen with. */
	private static List<Equip> weapon(GearAdvisor.Setup setup)
	{
		final List<Equip> items = new ArrayList<>();
		items.add(setup.worn[Equip.WEAPON]);
		if (GearAdvisor.needsAmmo(setup.worn[Equip.WEAPON], setup.style))
		{
			items.add(setup.worn[Equip.AMMO]);
		}
		return items;
	}

	/** The gear for the first fight. Slots that are empty there hold something for later, so that it takes no space. */
	private GearAdvisor.Setup atTheStart()
	{
		final GearAdvisor.Setup first = parts.stream().filter(part -> part.now != null).findFirst().orElseThrow(IllegalStateException::new).now;
		final GearAdvisor.Setup setup = new GearAdvisor.Setup();
		System.arraycopy(first.worn, 0, setup.worn, 0, setup.worn.length);
		setup.style = first.style;
		setup.dps = first.dps;
		setup.spell = first.spell;
		bag.stream().sorted(Comparator.comparingInt(this::firstUse)).forEach(item ->
		{
			if (setup.worn[item.slot] == null && item.slot != Equip.WEAPON && !(item.slot == Equip.SHIELD && setup.worn[Equip.WEAPON].twoHanded))
			{
				setup.worn[item.slot] = item;
			}
		});
		return setup;
	}

	/**
	 * Leaves one helmet, one body, one pair of gloves and so on for every style, unless the second one saves enough in the
	 * whole run. The piece that matters least goes first.
	 */
	private void oneForEveryFight()
	{
		Equip least;
		do
		{
			least = null;
			double most = 0;
			for (Equip item : bag)
			{
				if (isPinned(item) || !hasOther(item))
				{
					continue;
				}
				final Set<Equip> without = new LinkedHashSet<>(bag);
				without.remove(item);
				final long fights = parts.stream().filter(part -> part.now != null && part.now.worn[item.slot] == item).count();
				final double enough = score() - (item.slot != Equip.WEAPON ? WORTH_A_SECOND : fights > 1 ? WORTH_A_SECOND_WEAPON : WORTH_ONE_FIGHT) * total;
				final double value = scoreWith(parts, without, item, Collections.emptyList(), Math.max(most, enough));
				if (value > most)
				{
					most = value;
					least = item;
				}
			}
			if (least != null)
			{
				bag.remove(least);
				spare.add(least);
				update();
			}
		}
		while (least != null);
	}

	/** True when something else in the bag can do the same job in a fight where this is used. */
	private boolean hasOther(Equip item)
	{
		if (item.slot == Equip.WEAPON)
		{
			return parts.stream().anyMatch(part -> part.now != null && part.now.worn[Equip.WEAPON] == item && parts.stream()
				.anyMatch(other -> other.now != null && other.choice == part.choice && other.now.worn[Equip.WEAPON] != item));
		}
		return ONE_IS_ENOUGH.contains(item.slot) && parts.stream().anyMatch(part -> part.now != null && part.now.worn[item.slot] == item
			&& bag.stream().anyMatch(other -> other != item && other.slot == item.slot && GearAdvisor.helps(other, part.now.style)));
	}

	/**
	 * Drops armour when a piece that comes along anyway is as good in all of its fights. Bandos and oathplate are the same
	 * with a stab weapon, but only oathplate helps with slash, so there is no reason to bring both.
	 */
	private void wearOnlyOne()
	{
		for (Equip item : new ArrayList<>(bag))
		{
			if (item.slot == Equip.WEAPON || item.slot == Equip.AMMO || item.matches(SAVES_AMMO) || isPinned(item))
			{
				continue;
			}
			final Map<Part, GearAdvisor.Setup> others = new HashMap<>();
			for (Part part : parts)
			{
				final Equip worn = part.now == null ? null : part.now.worn[item.slot];
				if (worn != item || part.now.worn[Equip.WEAPON].twoHanded && item.slot == Equip.SHIELD)
				{
					continue;
				}
				bag.stream().filter(other -> other != item && other.slot == item.slot).map(other -> GearAdvisor.with(part.now, other))
					.filter(setup -> part.gear.dps(setup) >= part.gear.dps(part.now) * (1 - WORTH_A_CHANGE))
					.max(Comparator.comparingDouble(setup -> part.gear.dps(setup))).ifPresent(setup -> others.put(part, setup));
			}
			final long used = parts.stream().filter(part -> part.now != null && part.now.worn[item.slot] == item).count();
			if (used > 0 && others.size() == used)
			{
				others.forEach((part, setup) ->
				{
					setup.dps = part.gear.dps(setup);
					part.now = setup;
				});
				bag.remove(item);
			}
		}
	}

	/**
	 * Keeps on what is worn at the start in every fight where another item does next to nothing. Without this a salve
	 * amulet for one undead boss would also be worn for a magic fight, just because it is in the bag.
	 */
	private void keepOn()
	{
		final GearAdvisor.Setup start = atTheStart();
		for (Part part : parts)
		{
			if (part.now == null)
			{
				continue;
			}
			final double enough = part.gear.dps(part.now) * (1 - WORTH_A_CHANGE);
			GearAdvisor.Setup best;
			do
			{
				best = null;
				for (int slot = 0; slot < start.worn.length; slot++)
				{
					final Equip keep = start.worn[slot];
					final Equip old = part.now.worn[slot];
					if (keep == null || old == null || keep == old || slot == Equip.WEAPON || slot == Equip.AMMO || part.full.pinned.contains(slot)
						|| part.fight.share >= LONG && !GearAdvisor.suits(keep, part.now.style) && GearAdvisor.helps(old, part.now.style) || slot == Equip.SHIELD && part.now.worn[Equip.WEAPON].twoHanded)
					{
						continue;
					}
					final List<Equip> items = GearAdvisor.worn(part.now).stream().filter(item -> item != old).collect(Collectors.toList());
					items.add(keep);
					final GearAdvisor.Setup setup = part.best(items);
					// An empty slot means that nothing helps there, so the player can leave on what he has.
					if (setup != null && setup.worn[Equip.WEAPON] == part.now.worn[Equip.WEAPON]
						&& part.gear.dps(setup) >= enough && (best == null || part.gear.dps(setup) > part.gear.dps(best)))
					{
						best = setup;
					}
				}
				part.now = best == null ? part.now : best;
			}
			while (best != null);
		}
	}

	private int slots()
	{
		return bag.size() - GearAdvisor.worn(atTheStart()).size();
	}

	private double score()
	{
		return parts.stream().mapToDouble(part -> done(part, part.now)).sum();
	}

	/** Trades one switch for another when that is better for the run as a whole. */
	private void improve(int room)
	{
		for (int round = 0; round < TRADES; round++)
		{
			final Set<Equip> old = new LinkedHashSet<>(bag);
			// The longest fights first, because a trade that is bad there needs no further look.
			final List<Part> longest = parts.stream().sorted(Comparator.comparingDouble((Part part) -> part.fight.share).reversed()).collect(Collectors.toList());
			Set<Equip> best = null;
			double most = score() + WORTH_A_SLOT * total;
			final List<Collection<Equip>> wanted = candidates().stream().filter(extra -> extra.size() <= 2)
				.sorted(Comparator.comparingDouble(this::gain).reversed()).limit(TRADES).collect(Collectors.toList());
			for (Collection<Equip> extra : wanted)
			{
				for (Equip out : old)
				{
					if (isPinned(out))
					{
						continue;
					}
					final Set<Equip> with = new LinkedHashSet<>(old);
					with.remove(out);
					with.addAll(extra);
					final double value = scoreWith(longest, with, out, extra, most);
					if (value > most)
					{
						bag.clear();
						bag.addAll(with);
						update();
						if (slots() <= room)
						{
							most = value;
							best = with;
						}
						bag.clear();
						bag.addAll(old);
						update();
					}
				}
			}
			if (best == null)
			{
				return;
			}
			bag.clear();
			bag.addAll(best);
			update();
		}
	}

	/** The score after a trade, or 0 when it leaves a fight without a weapon or cannot beat the best one so far. */
	private double scoreWith(List<Part> longest, Set<Equip> with, Equip out, Collection<Equip> extra, double most)
	{
		double possible = total;
		for (Part part : longest)
		{
			final boolean loses = part.now != null && part.now.worn[out.slot] == out;
			final boolean wins = GearAdvisor.worn(part.full).stream().anyMatch(extra::contains);
			final GearAdvisor.Setup setup = loses || wins ? part.best(with) : part.now;
			if (setup == null && !part.fight.optional)
			{
				return 0;
			}
			possible -= part.fight.share - done(part, setup);
			if (possible <= most)
			{
				return 0;
			}
		}
		return possible;
	}

	/** Adds the items, or groups of items, that save the most per slot. */
	private void fill(int room)
	{
		while (slots() < room)
		{
			final int left = room - slots();
			Collection<Equip> best = null;
			double most = WORTH_A_SLOT * total;
			for (Collection<Equip> extra : candidates())
			{
				if (extra.size() > left)
				{
					continue;
				}
				final double gain = gain(extra) / extra.size();
				if (gain > most)
				{
					most = gain;
					best = extra;
				}
			}
			if (best == null)
			{
				return;
			}
			bag.addAll(best);
			update();
		}
	}

	/** Every missing piece of a best setup by itself, and all of them together for sets that need each other. */
	private Set<Collection<Equip>> candidates()
	{
		final Set<Collection<Equip>> all = new LinkedHashSet<>();
		for (Part part : parts)
		{
			final Set<Equip> missing = new LinkedHashSet<>(GearAdvisor.worn(part.full));
			missing.removeAll(bag);
			// What was left out stays out, as long as the other piece is still there.
			missing.removeIf(item -> spare.contains(item) && bag.stream().anyMatch(other -> other.slot == item.slot
				&& (item.slot == Equip.WEAPON ? part.now != null : GearAdvisor.helps(other, part.full.style))));
			missing.stream().filter(item -> item.slot != Equip.WEAPON && item.slot != Equip.AMMO).forEach(item -> all.add(Collections.singleton(item)));
			final Set<Equip> weapon = new LinkedHashSet<>(weapon(part.full));
			weapon.removeAll(bag);
			if (!weapon.isEmpty() && (part.now == null || Collections.disjoint(weapon, spare)))
			{
				all.add(weapon);
			}
			if (missing.size() > 1)
			{
				all.add(missing);
			}
		}
		return all;
	}

	private double gain(Collection<Equip> extra)
	{
		double gain = 0;
		for (Part part : parts)
		{
			final double now = done(part, part.now);
			if (now >= part.fight.share * part.full.dps / part.most * 0.999)
			{
				continue;
			}
			final GearAdvisor.Setup setup;
			if (part.now == null || extra.stream().anyMatch(item -> item.slot == Equip.WEAPON && part.gear.uses(item)))
			{
				final Set<Equip> with = new LinkedHashSet<>(bag);
				with.addAll(extra);
				setup = part.best(with);
			}
			else
			{
				setup = new GearAdvisor.Setup();
				setup.style = part.now.style;
				System.arraycopy(part.now.worn, 0, setup.worn, 0, setup.worn.length);
				for (Equip item : extra)
				{
					if (item.slot != Equip.WEAPON && item.slot != Equip.AMMO && !part.full.pinned.contains(item.slot) && (item.slot != Equip.SHIELD || !setup.worn[Equip.WEAPON].twoHanded))
					{
						setup.worn[item.slot] = item;
					}
				}
			}
			gain += Math.max(0, done(part, setup) - now);
		}
		return gain;
	}

	private void prune()
	{
		final Set<Equip> used = new LinkedHashSet<>();
		parts.stream().filter(part -> part.now != null).forEach(part -> used.addAll(GearAdvisor.worn(part.now)));
		bag.retainAll(used);
	}

	private int firstUse(Equip item)
	{
		for (int i = 0; i < parts.size(); i++)
		{
			if (parts.get(i).now != null && GearAdvisor.worn(parts.get(i).now).contains(item))
			{
				return i;
			}
		}
		return parts.size();
	}

	/** Where an item is worn: every fight with a style, or else the names of the fights. */
	String uses(Equip item)
	{
		final List<Part> used = parts.stream().filter(part -> part.now != null && GearAdvisor.worn(part.now).contains(item)).collect(Collectors.toList());
		final Set<String> text = new LinkedHashSet<>();
		for (Part part : used)
		{
			final List<Part> same = parts.stream().filter(other -> other.choice == part.choice).collect(Collectors.toList());
			// A staff is only half of the story: say which spell it is for.
			final String spell = item.slot == Equip.WEAPON && part.now.spell != null ? " with " + part.now.spell : "";
			final boolean sameSpell = item.slot != Equip.WEAPON || same.stream().allMatch(other -> other.now == null || Objects.equals(other.now.spell, part.now.spell));
			text.add((same.size() > 1 && sameSpell && used.containsAll(same) ? "every " + part.choice.toString().toLowerCase() + " fight" : part.fight.name) + spell);
		}
		return String.join(", ", text);
	}

	private void addSpecials(PlayerState state, ItemEffects effects, List<String> chosen)
	{
		if (chosen != null)
		{
			for (Equip weapon : ofNames(chosen, parts.get(0).gear.wearable(state.gear)))
			{
				final List<String> where = specialFights(weapon, state, effects).keySet().stream().map(part -> part.fight.name).distinct().collect(Collectors.toList());
				if (!where.isEmpty())
				{
					specials.put(weapon, String.join(", ", where));
				}
			}
			if (!specials.isEmpty())
			{
				return;
			}
		}
		final Map<Equip, Double> worth = new HashMap<>();
		final Map<Equip, List<String>> where = new HashMap<>();
		for (Part part : parts)
		{
			if (part.now == null || part.fight.noSpecial || part.choice == GearAdvisor.Choice.BARRAGE)
			{
				continue;
			}
			final SpecialAdvisor.Plan plan = new SpecialAdvisor(part.gear, effects, part.place.target, part.now).plan(part.gear.wearable(state.gear));
			if (plan == null)
			{
				continue;
			}
			for (Equip used : plan.weapons)
			{
				// The same weapon with another look counts as one.
				final Equip weapon = worth.keySet().stream().filter(item -> item.key.equals(used.key)).findFirst().orElse(used);
				worth.merge(weapon, plan.gain / part.place.target.hp * part.fight.share / total / plan.weapons.size(), Double::sum);
				where.computeIfAbsent(weapon, k -> new ArrayList<>()).add(part.fight.name);
			}
		}
		// A weapon that comes along anyway costs no slot.
		final List<Equip> sorted = worth.keySet().stream()
			.sorted(Comparator.comparingDouble((Equip weapon) -> worth.get(weapon)).reversed()).collect(Collectors.toList());
		int extra = 0;
		for (Equip weapon : sorted)
		{
			final boolean carried = bag.stream().anyMatch(item -> item.key.equals(weapon.key));
			if (worth.get(weapon) >= WORTH_A_SPECIAL && (carried || extra < SPECIALS))
			{
				specials.put(weapon, String.join(", ", new LinkedHashSet<>(where.get(weapon))));
				extra += carried ? 0 : 1;
			}
		}
	}

	private static List<Equip> ofNames(List<String> names, List<Equip> items)
	{
		return names.stream().map(name -> items.stream().filter(item -> item.slot == Equip.WEAPON && item.usable() && Pins.name(item).equals(name)).findFirst().orElse(null))
			.filter(Objects::nonNull).collect(Collectors.toList());
	}

	/** The fights where the special attack of this weapon is worth it, with the share of the run that it saves there. */
	private Map<Part, Double> specialFights(Equip weapon, PlayerState state, ItemEffects effects)
	{
		final Map<Part, Double> fights = new LinkedHashMap<>();
		for (Part part : parts)
		{
			if (part.now == null || part.fight.noSpecial || part.choice == GearAdvisor.Choice.BARRAGE)
			{
				continue;
			}
			final List<Equip> items = part.gear.wearable(state.gear).stream().filter(item -> item == weapon || item.slot != Equip.WEAPON).collect(Collectors.toList());
			final SpecialAdvisor.Plan plan = new SpecialAdvisor(part.gear, effects, part.place.target, part.now).plan(items);
			if (plan != null)
			{
				fights.put(part, plan.gain / part.place.target.hp * part.fight.share / total);
			}
		}
		return fights;
	}

	/** Weapons for special attacks that the player can have instead, with what they save in the whole run, best first. */
	List<Change> insteadSpecials(PlayerState state, ItemEffects effects)
	{
		final Set<String> seen = new HashSet<>();
		final List<Change> all = new ArrayList<>();
		for (Equip weapon : parts.get(0).gear.wearable(state.gear))
		{
			if (weapon.slot == Equip.WEAPON && weapon.usable() && effects.of(weapon.key) != null && effects.of(weapon.key).use != null && seen.add(Pins.name(weapon)))
			{
				final Map<Part, Double> fights = specialFights(weapon, state, effects);
				final Change change = new Change();
				change.item = weapon;
				change.more = fights.values().stream().mapToDouble(value -> value).sum();
				all.add(change);
			}
		}
		all.removeIf(change -> change.more <= 0);
		all.sort(Comparator.comparingDouble((Change change) -> change.more).reversed());
		return all;
	}

	/** The fights where this is worn, or where it would be with everything at hand when it only fills a slot at the start. */
	List<Part> fightsWith(Equip item)
	{
		final List<Part> worn = parts.stream().filter(part -> part.now != null && part.now.worn[item.slot] == item).collect(Collectors.toList());
		return !worn.isEmpty() ? worn : parts.stream().filter(part -> part.now != null && part.full.worn[item.slot] == item).collect(Collectors.toList());
	}

	/** What the player can have in place of an item in all fights where he wears that, best first. */
	List<Change> instead(Equip item, Collection<Equip> owned)
	{
		final List<Part> fights = fightsWith(item);
		final Set<String> seen = new HashSet<>();
		seen.add(Pins.name(item));
		final List<Change> all = new ArrayList<>();
		for (Equip other : owned)
		{
			if (other.slot != item.slot || !other.usable() || !seen.add(Pins.name(other)))
			{
				continue;
			}
			final Change change = new Change();
			change.item = other;
			for (Part part : fights)
			{
				final List<Equip> items = new ArrayList<>(item.slot == Equip.WEAPON ? bag : GearAdvisor.worn(part.now));
				items.remove(item);
				items.add(other);
				if (item.slot == Equip.WEAPON)
				{
					owned.stream().filter(ammo -> ammo.slot == Equip.AMMO).forEach(items::add);
				}
				final GearAdvisor.Setup setup = part.gear.with(item.slot, other).bare().best(part.gear.wearable(items));
				if (setup != null && setup.worn[item.slot] == other && (!part.strict || StyleAdvisor.suits(part.place, part.choice, setup)))
				{
					change.setups.put(part, setup);
					change.more += (done(part, setup) - done(part, part.now)) / total;
				}
			}
			if (!change.setups.isEmpty())
			{
				all.add(change);
			}
		}
		all.sort(Comparator.comparing((Change change) -> change.setups.size() < fights.size()).thenComparing(change -> -change.more).thenComparing(change -> -change.item.defence));
		return all;
	}

	/** What would add the most to the run as a whole, best first. */
	List<GearAdvisor.Upgrade> upgrades(Collection<Equip> owned, Map<String, Equip> goals, ItemEffects effects)
	{
		final List<Part> longest = parts.stream().filter(part -> part.choice != GearAdvisor.Choice.BARRAGE)
			.sorted(Comparator.comparingDouble((Part part) -> part.fight.share).reversed()).limit(UPGRADE_FIGHTS).collect(Collectors.toList());
		final Map<String, GearAdvisor.Upgrade> all = new HashMap<>();
		for (Part part : longest)
		{
			for (GearAdvisor.Upgrade upgrade : part.gear.upgrades(owned, goals, part.full, effects))
			{
				upgrade.percent *= part.fight.share / total;
				all.merge(upgrade.name, upgrade, (a, b) ->
				{
					a.percent += b.percent;
					a.special &= b.special;
					return a;
				});
			}
		}
		return all.values().stream().filter(upgrade -> upgrade.percent > 0.5)
			.sorted(Comparator.comparingDouble((GearAdvisor.Upgrade upgrade) -> upgrade.percent).reversed()).collect(Collectors.toList());
	}

	/** How much of the best possible damage is left with only these items, from 0 to 1. */
	double quality()
	{
		return score() / total;
	}
}
