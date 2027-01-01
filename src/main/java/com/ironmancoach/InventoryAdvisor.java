package com.ironmancoach;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Fills the 28 slots for a boss with what the player owns, next to the gear that is worn. */
class InventoryAdvisor
{
	static final int SIZE = 28;
	/** The player chooses how much food he brings, and not which: that is a setting. */
	static final String FOOD = "Food";
	/** The most of a pile that is added by hand. */
	private static final int PILE = 1000;
	/** Weapons that can fire enchanted sapphire bolts. */
	private static final String FIRES_SAPPHIRE = ".*(mithril|adamant|rune|dragon|hunter|armadyl|zaryte) crossbow.*";
	/** Weapons that kill the flowers of Hespori quickly enough by themselves. */
	private static final String THROWS = ".*(blowpipe|knife|dart|thrownaxe|blisterwood stake).*";
	/** Another piece for a switch has to add at least this share of damage. */
	private static final double WORTH_A_SLOT = 1.015;
	/** Potions that a player goes without when he has none and cannot make them yet. */
	private static final List<String> GOOD_TO_HAVE = Arrays.asList("melee", "ranged", "prayer", "restore", "restore-wild", "brew", "stamina");

	static class Slot
	{
		int icon;
		String name;
		/** More than 1 for something that stacks. */
		int quantity = 1;
		/** False when the player does not have it. */
		boolean owned = true;
		/** What it is for. */
		String why;
		/** Every id that counts as this item, and the one to show in the bank. */
		List<Integer> ids;
		int bankId;
		boolean doses;
		boolean food;
		/** True for gear, which comes from the setup and not from the list of supplies. */
		boolean gear;
		/** True for one slot with a pile, such as runes. */
		boolean pile;
		/** True when the player has more of it. */
		boolean more;
	}

	static class Plan
	{
		final List<Slot> slots = new ArrayList<>();
		/** What is missing, as "Prayer potion(4): you have 3 of 10". */
		final List<String> missing = new ArrayList<>();
		/** Switches and what they are for. */
		final List<String> switches = new ArrayList<>();
		/** True when none of the potions and food was found, so the bank was probably never counted. */
		boolean nothingFound = true;
		/** Spells that need runes. */
		final List<String> spells = new ArrayList<>();
		/** How many times the player can go with what is in the bank, or -1 when nothing is used up. */
		int trips = -1;
		/** What runs out first, and how to get more of it or null. */
		String first;
		String make;
	}

	private final CoachData data;
	private final PlayerState state;
	private final CoachData.Source source;
	private final GearAdvisor.Choice choice;
	private final GearAdvisor.Setup main;
	private final Plan plan = new Plan();
	/** Everything worn or already packed, by name. */
	private final Set<String> packed = new HashSet<>();
	/** Number of slots per supply item that is already used. */
	private final Map<String, Integer> used = new LinkedHashMap<>();
	private boolean casts;
	/** What the player changed here himself: how many of an item to bring, by name. */
	private final Map<String, Integer> own;
	/** The whole run, or null for one boss. */
	private RunAdvisor run;

	InventoryAdvisor(CoachData data, PlayerState state, CoachData.Source source, GearAdvisor.Choice choice, GearAdvisor.Setup main)
	{
		this.data = data;
		this.state = state;
		this.source = source;
		this.choice = choice;
		this.main = main;
		this.own = state.pins.bring(source.id);
	}

	/** The inventory for a whole raid or all waves. */
	Plan plan(RunAdvisor run)
	{
		this.run = run;
		return plan(run.specials.keySet());
	}

	/** The inventory, with these weapons for special attacks. */
	Plan plan(Collection<Equip> specials)
	{
		final CoachData.Kit kit = source.kit;
		GearAdvisor.worn(main).forEach(item -> packed.add(item.name));
		casts = main.spell != null;
		final boolean arceuus = casts && main.spell.contains("Demonbane");
		if (casts)
		{
			plan.spells.add(main.spell);
		}

		final Set<String> boosts = new HashSet<>();
		boosts.add(boost(choice));
		if (run != null)
		{
			addRun(boosts);
		}
		else if (!kit.solo || kit.swaps.stream().anyMatch(swap -> swap.choice.equals(choice.name())))
		{
			kit.swaps.forEach(swap -> addSwitch(swap, boosts));
		}
		// One is enough for a Slayer task, and in the Wilderness it is only more to lose.
		if (!kit.wild && choice != GearAdvisor.Choice.BARRAGE)
		{
			specials.stream().limit(run != null ? specials.size() : "Slayer".equals(source.group) ? 1 : 2).forEach(item -> pack(item, "Special attack"));
		}

		// Things this place asks for.
		kit.items.forEach(this::bring);
		final boolean thralls = kit.thralls && (!casts || arceuus) && state.level("MAGIC") >= 38
			&& state.finishedQuests.contains("A_KINGDOM_DIVIDED") && has("book");
		if (thralls)
		{
			plan.spells.add((state.level("MAGIC") >= 76 ? "Greater" : state.level("MAGIC") >= 57 ? "Superior" : "Lesser") + " thralls");
			supply("book", 1, true, "Thralls: extra damage that never misses");
		}
		if (thralls || casts)
		{
			supply("pouch", 1, true, thralls ? "Runes for thralls" : "Runes for " + plan.spells.get(0));
		}
		if (kit.boost > 0)
		{
			for (String boost : boosts)
			{
				// A heart or a forgotten brew comes along for who has one. A magic potion is not worth a slot.
				supply(boost, boost.equals(boost(choice)) ? kit.boost : 1, boost.equals("magic"), "Boosts your damage");
			}
		}
		final String wild = kit.wild ? "-wild" : "";
		supply(kit.restore || kit.wild ? "restore" + wild : "prayer", kit.prayer, false, "Prayer points");
		supply("brew", kit.brew, false, "Heals above your maximum");
		addOwn();
		if (kit.karambwan > 0 && has("kara" + wild))
		{
			// There has to be other food to eat it with.
			supply("kara" + wild, Math.min(kit.karambwan, (SIZE - plan.slots.size()) / 2), true, "Eat it right after other food: then both heal you at once");
		}
		fillWithFood("food" + wild, Math.min(own.getOrDefault(FOOD, kit.food), SIZE - plan.slots.size()));
		return plan;
	}

	/** What the player wants to bring here and is not in the plan yet. */
	private void addOwn()
	{
		own.forEach((name, count) ->
		{
			if (count == 0 || name.equals(FOOD) || packed.contains(name))
			{
				return;
			}
			final CoachData.Supply item = data.supplies.values().stream().flatMap(List::stream).filter(kind -> kind.name.equals(name)).findFirst().orElse(null);
			if (item == null)
			{
				state.gear.stream().filter(piece -> piece.name.equals(name)).findFirst().ifPresent(piece -> pack(piece, "You added this"));
				return;
			}
			final int have = Math.min(item.stacks ? PILE : count, amount(item));
			if (have == 0 || have < count && !item.stacks)
			{
				plan.missing.add(item.name + (have == 0 ? "" : ": you have " + have + " of " + count));
			}
			packed.add(name);
			add(item, item.stacks ? 1 : count, item.stacks ? Math.min(1, have) : have, item.stacks ? Math.max(1, have) : 1, "You added this");
		});
	}

	/** What to bring to a minigame where fighting is not the point. */
	Plan minigame()
	{
		// What is worn does not have to come along in the inventory as well, whatever version of it that is.
		GearAdvisor.worn(main).forEach(item ->
		{
			packed.add(item.name);
			data.supplies.values().forEach(kinds -> kinds.stream().filter(kind -> kind.ids.contains(item.id)).forEach(kind -> packed.add(kind.name)));
		});
		source.kit.items.forEach(this::bring);
		addOwn();
		final int food = own.getOrDefault(FOOD, source.kit.food);
		if (food > 0)
		{
			fillWithFood("food", Math.min(food, SIZE - plan.slots.size()));
		}
		return plan;
	}

	private void bring(CoachData.KitItem item)
	{
		// Bolts that take prayer away are no use without a crossbow to fire them.
		if (item.supply.equals("sapphirebolts") && packed.stream().noneMatch(name -> name.toLowerCase().matches(FIRES_SAPPHIRE)))
		{
			return;
		}
		// Who throws things at the boss can do that at its flowers as well.
		if (item.supply.equals("flowers") && main.worn[Equip.WEAPON].matches(THROWS))
		{
			return;
		}
		// Something that replaces it may be packed already, and then it does not count as left any more.
		if (item.unless == null || !has(item.unless) && data.supplies.get(item.unless).stream().noneMatch(kind -> packed.contains(kind.name)))
		{
			supply(item.supply, item.count, item.optional, "Needed or useful here");
		}
	}

	/** All switches of the run, that were chosen together. */
	private void addRun(Set<String> boosts)
	{
		for (Equip item : run.switches)
		{
			pack(item, "For " + run.uses(item));
		}
		for (RunAdvisor.Part part : run.parts)
		{
			if (part.now == null)
			{
				continue;
			}
			// A few casts are not worth a potion.
			if (part.choice != GearAdvisor.Choice.BARRAGE && !part.fight.optional)
			{
				boosts.add(boost(part.choice));
			}
			if (part.now.spell != null)
			{
				casts = true;
				if (!plan.spells.contains(part.now.spell))
				{
					plan.spells.add(part.now.spell);
				}
			}
		}
	}

	private static String boost(GearAdvisor.Choice choice)
	{
		return choice == GearAdvisor.Choice.BARRAGE ? "magic" : choice.name().toLowerCase();
	}

	/** The weapon for another style, and then the pieces that add the most damage to it. */
	private void addSwitch(CoachData.Swap swap, Set<String> boosts)
	{
		final GearAdvisor.Choice other = GearAdvisor.Choice.valueOf(swap.choice);
		final CoachData.Source place = data.place(swap.place);
		if (place == null || other == choice && place == source)
		{
			return;
		}
		final GearAdvisor gear = new GearAdvisor(state, place, other);
		final GearAdvisor.Setup full = gear.best(state.gear);
		if (full == null || packed.contains(full.worn[Equip.WEAPON].name) || staysHome(full.worn[Equip.WEAPON].name))
		{
			return;
		}
		final GearAdvisor.Setup setup = gear.swap(main, full.worn[Equip.WEAPON], full.style, gear.wearable(state.gear));
		final List<Equip> pieces = new ArrayList<>();
		pieces.add(setup.worn[Equip.WEAPON]);
		final Equip ammo = setup.worn[Equip.AMMO];
		if (ammo != null && ammo != main.worn[Equip.AMMO])
		{
			pieces.add(ammo);
		}
		double now = gear.dps(setup);
		while (pieces.size() < swap.pieces)
		{
			int best = -1;
			double most = now * WORTH_A_SLOT;
			for (int slot = 0; slot < Equip.SLOTS; slot++)
			{
				final Equip old = setup.worn[slot];
				final Equip item = full.worn[slot];
				if (item == null || item == old || staysHome(item.name) || slot == Equip.WEAPON || slot == Equip.AMMO
					|| slot == Equip.SHIELD && setup.worn[Equip.WEAPON].twoHanded)
				{
					continue;
				}
				setup.worn[slot] = item;
				final double dps = gear.dps(setup);
				setup.worn[slot] = old;
				if (dps > most)
				{
					most = dps;
					best = slot;
				}
			}
			if (best < 0)
			{
				break;
			}
			setup.worn[best] = full.worn[best];
			pieces.add(full.worn[best]);
			now = most;
		}
		gear.dps(setup);
		casts |= setup.spell != null;
		if (setup.spell != null)
		{
			plan.spells.add(setup.spell);
		}
		boosts.add(boost(other));
		final String why = (place == source ? "Switch to " + other.name().toLowerCase() : "For " + place.label());
		pieces.forEach(item -> pack(item, why));
		plan.switches.add(why + ": " + pieces.stream().map(item -> item.name).collect(Collectors.joining(", "))
			+ (setup.spell == null ? "" : ", with " + setup.spell) + ".");
	}

	private void pack(Equip item, String why)
	{
		if (plan.slots.size() < SIZE && (run != null || !staysHome(item.name)) && packed.add(item.name))
		{
			final Slot slot = new Slot();
			slot.icon = item.id;
			slot.name = item.name;
			slot.why = why;
			slot.ids = List.of(item.id);
			slot.bankId = item.id;
			slot.gear = true;
			plan.slots.add(slot);
		}
	}

	/** True when the player does not want to bring this. */
	private boolean staysHome(String name)
	{
		return own.getOrDefault(name, 1) == 0;
	}

	/** True when the player has the levels for it. */
	private boolean usable(CoachData.Supply item)
	{
		return item.needs == null || item.needs.entrySet().stream().allMatch(need -> state.level(need.getKey()) >= need.getValue());
	}

	private boolean has(String supply)
	{
		return data.supplies.get(supply).stream().anyMatch(item -> amount(item) > 0);
	}

	/** Slots the player can fill with it. Potions count per full one, whatever the doses in the bank. */
	private int amount(CoachData.Supply item)
	{
		int total = 0;
		for (int i = 0; i < item.ids.size(); i++)
		{
			total += state.items.getOrDefault(item.ids.get(i), 0) * (item.doses ? item.ids.size() - i : 1);
		}
		final int left = (item.doses ? (total + item.ids.size() - 1) / item.ids.size() : total) - used.getOrDefault(item.name, 0);
		return Math.max(0, left);
	}

	/** The first kind the player has enough of, or else the one with the most. */
	private CoachData.Supply choose(List<CoachData.Supply> kinds, int count)
	{
		return kinds.stream().filter(item -> amount(item) >= count).findFirst()
			.orElse(kinds.stream().filter(item -> amount(item) > 0).max(Comparator.comparingInt(this::amount)).orElse(null));
	}

	private void supply(String key, int normal, boolean optional, String why)
	{
		final List<CoachData.Supply> kinds = data.supplies.get(key).stream().filter(this::usable).collect(Collectors.toList());
		if (normal <= 0 || kinds.isEmpty() || kinds.stream().anyMatch(item -> packed.contains(item.name) || staysHome(item.name)))
		{
			return;
		}
		// The player may want another number, of this kind or of a kind that he likes better.
		final CoachData.Supply chosen = kinds.stream().filter(item -> own.containsKey(item.name) && !item.stacks).findFirst().orElse(null);
		final int count = chosen == null ? normal : own.get(chosen.name);
		final CoachData.Supply found = chosen != null && amount(chosen) > 0 ? chosen : choose(kinds, count);
		if (found == null && (optional || GOOD_TO_HAVE.contains(key) && !canMake(usual(kinds))))
		{
			return;
		}
		final CoachData.Supply item = found == null ? usual(kinds) : found;
		final int have = Math.min(count, found == null ? 0 : amount(item));
		plan.nothingFound &= have == 0;
		if (item.doses)
		{
			countTrips(key, kinds, count);
		}
		if (have < count && !optional)
		{
			plan.missing.add(item.name + (have == 0 ? "" : ": you have " + have + " of " + count));
		}
		packed.add(item.name);
		// Teleports, bait and the like go in one slot.
		add(item, item.stacks ? 1 : optional ? have : count, have, item.stacks ? count : 1, why);
	}

	/** Trips that all kinds of this supply together are good for. */
	private void countTrips(String key, List<CoachData.Supply> kinds, int count)
	{
		final String name = data.consumables.get(key);
		if (name == null)
		{
			return;
		}
		final int stock = kinds.stream().filter(item -> item.doses || !key.matches("melee|ranged|magic")).mapToInt(this::amount).sum();
		if (stock == 0 && key.matches("melee|ranged|magic"))
		{
			// The player goes without; it is in the list of missing things.
			return;
		}
		final int trips = stock / count;
		if (plan.trips < 0 || trips < plan.trips)
		{
			plan.trips = trips;
			plan.first = name;
			plan.make = usual(kinds).make;
		}
	}

	/** True when the player has the levels to make or catch it. */
	private boolean canMake(CoachData.Supply item)
	{
		return Advisor.orEmpty(item.making).entrySet().stream().allMatch(need -> state.level(need.getKey()) >= need.getValue());
	}

	/** What most players bring, or the best that this one can make himself, to show when he has none of them. */
	private CoachData.Supply usual(List<CoachData.Supply> kinds)
	{
		final CoachData.Supply usual = kinds.stream().filter(item -> item.usual).findFirst().orElse(kinds.get(0));
		return canMake(usual) ? usual : kinds.stream().filter(item -> item.making != null && canMake(item)).findFirst().orElse(usual);
	}

	private void add(CoachData.Supply item, int slots, int have, int quantity, String why)
	{
		for (int i = 0; i < slots && plan.slots.size() < SIZE; i++)
		{
			final Slot slot = new Slot();
			slot.icon = item.ids.get(0);
			slot.name = item.name;
			slot.quantity = quantity;
			slot.owned = i < have;
			slot.ids = item.ids;
			slot.doses = item.doses;
			slot.food = FOOD.equals(why);
			slot.pile = item.stacks;
			slot.bankId = item.ids.stream().filter(state.items::containsKey).findFirst().orElse(slot.icon);
			slot.why = why;
			plan.slots.add(slot);
		}
		used.merge(item.name, Math.min(slots, have), Integer::sum);
		final boolean more = amount(item) > 0;
		plan.slots.stream().filter(slot -> slot.ids == item.ids).forEach(slot -> slot.more = more);
	}

	/** The best food first, and the next best for what is left. */
	private void fillWithFood(String key, int count)
	{
		if (count > 0)
		{
			countTrips(key, data.supplies.get(key), count);
		}
		int left = count;
		// The sort keeps the order of the others, so the food that the player chose comes before the best one.
		final List<CoachData.Supply> kinds = data.supplies.get(key).stream()
			.sorted(Comparator.comparing((CoachData.Supply item) -> !item.name.equals(state.food.toString()))).collect(Collectors.toList());
		while (left > 0)
		{
			final CoachData.Supply best = kinds.stream().filter(item -> amount(item) > 0).findFirst().orElse(null);
			if (best == null)
			{
				plan.missing.add("Food: " + left + " more");
				add(usual(kinds), left, 0, 1, FOOD);
				return;
			}
			final int slots = Math.min(left, amount(best));
			plan.nothingFound = false;
			add(best, slots, slots, 1, FOOD);
			left -= slots;
		}
	}
}
