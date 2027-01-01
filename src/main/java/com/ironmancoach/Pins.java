package com.ironmancoach;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** What the player wants to be different in the Gear tab: other gear or another inventory for a place, and the places he goes to most. */
class Pins
{
	/** The number of the weapon for special attacks, after those of the equipment slots. */
	static final int SPECIAL = Equip.SLOTS;
	/** In place of a style, for what counts for a whole raid. */
	static final String RUN = "RUN";
	/** More than this fits nowhere. */
	static final int MOST = 28;
	private static final String BETWEEN = "|";
	private static final String GEAR = "gear";
	private static final String BRING = "bring";
	private static final String FAVOURITE = "favourite";

	/** The item for a slot, by "place/style/slot". */
	private final Map<String, String> gear = new TreeMap<>();
	/** How many of an item to bring, by place. None means that it stays at home. */
	private final Map<String, Map<String, Integer>> bring = new TreeMap<>();
	private final List<String> favourites = new ArrayList<>();

	/** Reads what save() made. What makes no sense is left out. */
	static Pins parse(String saved)
	{
		final Pins pins = new Pins();
		for (String line : saved == null ? new String[0] : saved.split("\n"))
		{
			final String[] parts = line.split("\t");
			if (parts.length == 3 && parts[0].equals(GEAR) && parts[1].matches("[^/]+/[A-Z]+/\\d{1,2}"))
			{
				pins.gear.put(parts[1], parts[2]);
			}
			else if (parts.length == 4 && parts[0].equals(BRING) && parts[3].matches("\\d{1,2}"))
			{
				pins.setCount(parts[1], parts[2], Integer.parseInt(parts[3]));
			}
			else if (parts.length == 2 && parts[0].equals(FAVOURITE) && !pins.favourites.contains(parts[1]))
			{
				pins.favourites.add(parts[1]);
			}
		}
		return pins;
	}

	String save()
	{
		final List<String> lines = new ArrayList<>();
		gear.forEach((where, item) -> lines.add(String.join("\t", GEAR, where, item)));
		bring.forEach((place, items) -> items.forEach((item, count) -> lines.add(String.join("\t", BRING, place, item, count.toString()))));
		favourites.forEach(place -> lines.add(String.join("\t", FAVOURITE, place)));
		return String.join("\n", lines);
	}

	Pins copy()
	{
		return parse(save());
	}

	/** What a pin knows an item by: its name without the charges that are left, so that it stays pinned when it has been used. */
	static String name(Equip item)
	{
		return item.key.replaceFirst("( ?\\(\\d+\\)| (100|75|50|25))$", "");
	}

	/** The pinned items for a place and a style, by slot. */
	Map<Integer, String> gear(String place, String style)
	{
		if (gear.isEmpty())
		{
			return Collections.emptyMap();
		}
		final String start = place + "/" + style + "/";
		final Map<Integer, String> slots = new HashMap<>();
		gear.forEach((where, item) ->
		{
			if (where.startsWith(start))
			{
				slots.put(Integer.valueOf(where.substring(start.length())), item);
			}
		});
		return slots;
	}

	/** Puts an item in a slot for good, or lets the plugin choose again with null. */
	void setGear(String place, String style, int slot, Equip item)
	{
		final String start = place + "/" + style + "/";
		if (item == null)
		{
			gear.remove(start + slot);
			return;
		}
		gear.put(start + slot, name(item));
		if (slot == Equip.WEAPON && item.twoHanded)
		{
			gear.remove(start + Equip.SHIELD);
		}
	}

	/** Wears what a setup has in this slot from now on, with the weapon that goes with it where that matters. */
	void wear(String place, String style, int slot, GearAdvisor.Setup setup)
	{
		final Equip weapon = setup.worn[Equip.WEAPON];
		if (slot == Equip.AMMO && GearAdvisor.needsAmmo(weapon, setup.style))
		{
			setGear(place, style, Equip.WEAPON, weapon);
		}
		if (slot == Equip.SHIELD && !name(weapon).equals(gear.get(place + "/" + style + "/" + Equip.WEAPON)))
		{
			// The other weapon takes both hands.
			setGear(place, style, Equip.WEAPON, null);
		}
		setGear(place, style, slot, setup.worn[slot]);
	}

	/** Uses only these weapons for special attacks. */
	void setSpecials(String place, String style, List<Equip> weapons)
	{
		gear.put(place + "/" + style + "/" + SPECIAL, weapons.stream().map(Pins::name).collect(Collectors.joining(BETWEEN)));
	}

	/** The weapons for special attacks that the player chose, by name, or null when he leaves that to the plugin. */
	List<String> specials(String place, String style)
	{
		final String names = gear.get(place + "/" + style + "/" + SPECIAL);
		return names == null ? null : Arrays.asList(names.split("\\" + BETWEEN));
	}

	/** How many of each item to bring to a place, for what the player changed there. */
	Map<String, Integer> bring(String place)
	{
		return bring.getOrDefault(place, Collections.emptyMap());
	}

	/** Brings this many of an item, none at all with 0, or what the plugin thinks with null. */
	void setCount(String place, String item, Integer count)
	{
		final Map<String, Integer> items = bring.computeIfAbsent(place, k -> new LinkedHashMap<>());
		if (count == null)
		{
			items.remove(item);
		}
		else
		{
			items.put(item, Math.max(0, Math.min(MOST, count)));
		}
		bring.values().removeIf(Map::isEmpty);
	}

	/** How many things the player changed for these places. The same item in more fights of a raid is one. */
	int count(Collection<String> places)
	{
		return places.stream().mapToInt(place -> bring(place).size()).sum()
			+ (int) gear.entrySet().stream().filter(e -> places.contains(e.getKey().split("/")[0])).map(e -> e.getKey().split("/")[2] + e.getValue()).distinct().count();
	}

	/** Goes back to what the plugin chooses in these places. */
	void clear(Collection<String> places)
	{
		gear.keySet().removeIf(where -> places.contains(where.split("/")[0]));
		bring.keySet().removeAll(places);
	}

	List<String> favourites()
	{
		return Collections.unmodifiableList(favourites);
	}

	void favourite(String place)
	{
		if (!favourites.remove(place))
		{
			favourites.add(place);
		}
	}

	@Override
	public boolean equals(Object other)
	{
		return other instanceof Pins && ((Pins) other).gear.equals(gear) && ((Pins) other).bring.equals(bring);
	}

	@Override
	public int hashCode()
	{
		return Objects.hash(gear, bring);
	}
}
