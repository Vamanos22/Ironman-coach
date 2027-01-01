package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Looks up what items do besides their bonuses, and which of them belong together. */
class ItemEffects
{
	/** A group of items, seen from what the player owns. */
	static class Match
	{
		String text;
		/** What is still missing, or null when the player has everything. */
		String missing;
		/** True when the setup uses all of it. */
		boolean worn;
	}

	/** What the texts call a kind of monster, and the name of that kind in the data. */
	private static final Map<String, String> AGAINST = Map.of("demons", "demon", "dragons", "dragon", "undead", "undead", "kalphites", "kalphite", "turoth", "leafy", "golems", "golem");

	private final List<CoachData.Effect> effects;
	private final List<CoachData.Combo> combos;
	private final List<Pattern> patterns = new ArrayList<>();
	private final List<List<Pattern>> comboPatterns = new ArrayList<>();
	private final Map<String, Optional<CoachData.Effect>> known = new HashMap<>();

	ItemEffects(CoachData data)
	{
		effects = data.effects;
		combos = data.combos;
		effects.forEach(effect -> patterns.add(Pattern.compile(effect.match)));
		for (CoachData.Combo combo : combos)
		{
			final List<Pattern> items = new ArrayList<>();
			combo.items.forEach(item -> items.add(Pattern.compile(item)));
			comboPatterns.add(items);
		}
	}

	/** The effect of an item by its name, or null when it only has bonuses. */
	CoachData.Effect of(String name)
	{
		return known.computeIfAbsent(name.toLowerCase(), key ->
		{
			for (int i = 0; i < patterns.size(); i++)
			{
				if (patterns.get(i).matcher(key).matches())
				{
					return Optional.of(effects.get(i));
				}
			}
			return Optional.empty();
		}).orElse(null);
	}

	/** Groups that matter for this setup: complete ones, and those with one item missing. */
	List<Match> combos(GearAdvisor.Setup setup, Collection<Equip> owned, boolean special)
	{
		final List<Equip> worn = GearAdvisor.worn(setup);
		final String style = setup.style.melee() ? "MELEE" : setup.style.name();
		final List<Match> matches = new ArrayList<>();
		for (int i = 0; i < combos.size(); i++)
		{
			final CoachData.Combo combo = combos.get(i);
			final List<Pattern> items = comboPatterns.get(i);
			if (combo.special && !special || combo.style != null && !combo.style.equals(style) || !has(combo.style == null ? owned : worn, items.get(0)))
			{
				continue;
			}
			final List<String> missing = new ArrayList<>();
			for (int j = 0; j < items.size(); j++)
			{
				if (!has(owned, items.get(j)))
				{
					missing.add(combo.names.get(j));
				}
			}
			if (missing.size() < 2)
			{
				final Match match = new Match();
				match.text = combo.text;
				match.missing = missing.isEmpty() ? null : missing.get(0);
				match.worn = items.stream().allMatch(item -> has(worn, item));
				matches.add(match);
			}
		}
		return matches;
	}

	/** What an item does by itself in this setup, or null. The text of a set only shows when the whole set is worn. */
	String passive(Equip item, GearAdvisor.Setup setup, CoachData.Target target)
	{
		final CoachData.Effect effect = of(item.key);
		if (effect == null || effect.passive == null)
		{
			return null;
		}
		final int needed = effect.passive.startsWith("Full set") ? 4 : effect.passive.startsWith("All three") ? 3 : 0;
		final String set = item.key.split(" ")[0] + " ";
		return GearAdvisor.worn(setup).stream().filter(other -> other.key.startsWith(set)).count() < needed ? null
			: counts(effect.passive, setup, target) ? effect.passive : effect.passive + " That does not count here: you only get its normal bonuses.";
	}

	/** False for a bonus against one kind of monster, or for one kind of spell, that does nothing in this place. */
	private static boolean counts(String passive, GearAdvisor.Setup setup, CoachData.Target target)
	{
		return (!passive.contains("demonbane spells") || setup.spell != null && setup.spell.contains("Demonbane"))
			&& (!passive.contains("only against monsters in the Wilderness") || target.wilderness)
			&& AGAINST.entrySet().stream().noneMatch(kind -> passive.contains("damage against " + kind.getKey()) && !target.is(kind.getValue()));
	}

	private static boolean has(Collection<Equip> items, Pattern pattern)
	{
		return items.stream().anyMatch(item -> pattern.matcher(item.key).matches());
	}
}
