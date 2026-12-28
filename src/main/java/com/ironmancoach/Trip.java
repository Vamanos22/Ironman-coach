package com.ironmancoach;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** What the player wants to bring to one place, to show in the bank and to check when leaving it. */
class Trip
{
	/** The bank has 8 items in a row: 4 for the inventory, and 3 for the gear next to it. */
	private static final int ROW = 8;
	private static final int GEAR_COLUMN = 5;
	/** Where the gear goes, by equipment slot, as row and column like on the equipment screen. */
	private static final int[][] GEAR = {
		{0, 1}, {1, 0}, {1, 1}, {2, 0}, {2, 1}, {2, 2}, null, {3, 1}, null, {4, 0}, {4, 1}, null, {4, 2}, {1, 2}};
	/** Fewer casts than this is not worth leaving with. */
	private static final int CASTS = 20;

	/** Runes that count as two others. */
	private static final Map<Integer, int[]> COMBINED = Map.of(
		4695, new int[]{556, 555}, 4696, new int[]{556, 557}, 4698, new int[]{555, 557}, 4697, new int[]{556, 554},
		4694, new int[]{555, 554}, 4699, new int[]{557, 554}, 28929, new int[]{554}, 30843, new int[]{566, 564});
	private static final Map<Integer, String> RUNES = Map.ofEntries(
		Map.entry(554, "fire"), Map.entry(555, "water"), Map.entry(556, "air"), Map.entry(557, "earth"), Map.entry(558, "mind"),
		Map.entry(560, "death"), Map.entry(562, "chaos"), Map.entry(564, "cosmic"), Map.entry(565, "blood"), Map.entry(566, "soul"),
		Map.entry(21880, "wrath"));

	private static class Need
	{
		String name;
		List<Integer> ids;
		boolean doses;
		int count;
	}

	final String place;
	private final List<Need> needs = new ArrayList<>();
	private final int[] layout = new int[ROW * 7];
	private final Set<Integer> bankIds = new HashSet<>();
	/** Runes for one cast, by spell. */
	private final Map<String, Map<Integer, Integer>> spells = new LinkedHashMap<>();
	private final Set<Integer> elements = new HashSet<>();

	Trip(String place, GearAdvisor.Setup setup, InventoryAdvisor.Plan plan, Map<String, Map<Integer, Integer>> runes)
	{
		this.place = place;
		Arrays.fill(layout, -1);
		for (int slot = 0; slot < Equip.SLOTS; slot++)
		{
			final Equip item = setup.worn[slot];
			if (item != null && GEAR[slot] != null)
			{
				layout[GEAR[slot][0] * ROW + GEAR_COLUMN + GEAR[slot][1]] = item.id;
				need(item.name, List.of(item.id), false, 1);
				addElements(item.key);
			}
		}
		final Map<String, InventoryAdvisor.Slot> kinds = new LinkedHashMap<>();
		final Map<String, Integer> counts = new LinkedHashMap<>();
		for (int i = 0; i < plan.slots.size(); i++)
		{
			final InventoryAdvisor.Slot slot = plan.slots.get(i);
			if (slot.owned)
			{
				layout[i / 4 * ROW + i % 4] = slot.bankId;
				kinds.putIfAbsent(slot.name, slot);
				counts.merge(slot.name, 1, Integer::sum);
				addElements(slot.name.toLowerCase());
			}
		}
		// Food is often eaten or swapped, so only a real shortage counts.
		kinds.forEach((name, slot) -> need(name, slot.ids, slot.doses, slot.food ? Math.max(1, counts.get(name) / 2) : counts.get(name)));
		for (String spell : plan.spells)
		{
			if (runes.containsKey(spell))
			{
				spells.put(spell, runes.get(spell));
			}
		}
	}

	private void need(String name, List<Integer> ids, boolean doses, int count)
	{
		final Need need = new Need();
		need.name = name;
		need.ids = ids;
		need.doses = doses;
		need.count = count;
		needs.add(need);
		bankIds.addAll(ids);
	}

	/** Staves and tomes that replace an elemental rune. */
	private void addElements(String item)
	{
		final boolean staff = item.matches(".*(staff|tome).*");
		final String[] names = {"fire", "water", "air", "earth"};
		for (int i = 0; i < names.length; i++)
		{
			if (staff && item.matches(".*\\b" + names[i] + "\\b.*"))
			{
				elements.add(554 + i);
			}
		}
		if (item.startsWith("kodai wand"))
		{
			elements.add(555);
		}
		final String[][] mixed = {{"lava", "554", "557"}, {"mud", "555", "557"}, {"steam", "554", "555"}, {"smoke", "554", "556"}, {"mist", "555", "556"}, {"dust", "556", "557"}, {"twinflame", "554", "555"}};
		for (String[] mix : mixed)
		{
			if (staff && item.contains(mix[0]))
			{
				elements.add(Integer.valueOf(mix[1]));
				elements.add(Integer.valueOf(mix[2]));
			}
		}
	}

	int[] layout()
	{
		return layout.clone();
	}

	boolean contains(int item)
	{
		return bankIds.contains(item);
	}

	/**
	 * What the player owns but did not take along. Runes in the pouch count as carried.
	 * Returns nothing when hardly anything of the setup is there, because then the player is doing something else.
	 */
	List<String> forgotten(Map<Integer, Integer> carried, Collection<String> names)
	{
		final List<String> missing = new ArrayList<>();
		int found = 0;
		for (Need need : needs)
		{
			int total = 0;
			for (int i = 0; i < need.ids.size(); i++)
			{
				total += carried.getOrDefault(need.ids.get(i), 0) * (need.doses ? need.ids.size() - i : 1);
			}
			// A potion with a sip taken is fine.
			int have = need.doses ? (total + need.ids.size() - 1) / need.ids.size() : total;
			if (have == 0 && names.contains(need.name))
			{
				have = 1;
			}
			if (have > 0)
			{
				found++;
			}
			if (have < need.count)
			{
				missing.add((need.count - have > 1 ? need.count - have + "x " : "") + need.name);
			}
		}
		if (found * 2 < needs.size())
		{
			return new ArrayList<>();
		}
		missing.addAll(missingRunes(carried));
		return missing;
	}

	private List<String> missingRunes(Map<Integer, Integer> carried)
	{
		final Map<Integer, Integer> runes = new LinkedHashMap<>(carried);
		COMBINED.forEach((id, parts) -> Arrays.stream(parts).forEach(part -> runes.merge(part, carried.getOrDefault(id, 0), Integer::sum)));
		final List<String> missing = new ArrayList<>();
		spells.forEach((spell, cost) ->
		{
			final String lacking = cost.entrySet().stream()
				.filter(rune -> !elements.contains(rune.getKey()) && runes.getOrDefault(rune.getKey(), 0) < rune.getValue() * CASTS)
				.map(rune -> RUNES.getOrDefault(rune.getKey(), "other"))
				.collect(Collectors.joining(" and "));
			if (!lacking.isEmpty())
			{
				missing.add(lacking + " runes for " + spell);
			}
		});
		return missing;
	}
}
