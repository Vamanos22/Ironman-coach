package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** One way to train a skill from where the player stands: what he has, what he can make from it, what is missing and how long it takes. */
class Training
{
	/** A material, and where the amount it takes comes from. */
	private static class Need
	{
		final CoachData.Material material;
		double amount;
		/** Made from what the player has, such as planks from logs. */
		double make;
		double buy;
		double gather;

		Need(CoachData.Material material)
		{
			this.material = material;
		}

		double missing()
		{
			return buy + gather;
		}

		/** Hours to make what he can and to get what is left after buying; an unknown pace counts for nothing. */
		double hours()
		{
			return (material.makePerHour > 0 ? make / material.makePerHour : 0) + gatherHours();
		}

		private double gatherHours()
		{
			return material.perHour > 0 ? gather / material.perHour : 0;
		}
	}

	/** Something that goes into the training, to show with a bar. */
	static class Stuff
	{
		final String name;
		final double amount;
		/** How many the player has, or -1 for what is not something to have, such as laps. */
		final int have;
		/** How to get what is missing, or an empty text. */
		final String how;

		Stuff(String name, double amount, int have, String how)
		{
			this.name = name;
			this.amount = amount;
			this.have = have;
			this.how = how;
		}
	}

	final CoachData.Method method;
	/** Things that only need one more step, or null, and how many of them count. */
	final CoachData.HalfMade half;
	final int pieces;
	/** XP that is left for the method itself. */
	final int rest;
	final double hours;
	/** True when the player has the item that makes this faster. */
	private final boolean tool;
	private final int xp;
	private final PlayerState state;
	private final List<Need> needs = new ArrayList<>();
	/** Coins for the sawmill or the furnace. */
	private double fees;
	/** Coins the player does not have, for that and for what can only be bought. */
	private double shortage;
	/** What is used up, or made on the way, while dividing what the player has. */
	private final Map<Integer, Integer> change = new HashMap<>();

	Training(CoachData.Method method, CoachData.HalfMade half, int xp, PlayerState state)
	{
		this.method = method;
		this.half = half;
		this.xp = xp;
		this.state = state;
		pieces = half == null ? 0 : (int) Math.min(state.count(half.items), Math.ceil(xp / half.xp));
		final double done = pieces == 0 ? 0 : pieces * half.xp;
		rest = (int) Math.max(0, Math.ceil(xp - done));
		if (method.materials != null && method.xp > 0)
		{
			method.materials.forEach(material -> need(material, Math.ceil(actions() * material.amount)));
		}
		if (pieces > 0)
		{
			half.materials.forEach(material -> need(material, Math.ceil(pieces * material.amount)));
		}
		divide();
		tool = method.tool != null && state.owns(method.tool);
		hours = (double) rest / (tool ? method.toolXph : method.xph) + (pieces == 0 ? 0 : done / half.xph)
			+ (method.allIn ? 0 : needs.stream().mapToDouble(Need::hours).sum() + (shortage > 0 ? shortage / state.earner.perHour : 0));
	}

	private long actions()
	{
		return (long) Math.ceil(rest / method.xp);
	}

	private void need(CoachData.Material material, double amount)
	{
		if (amount <= 0)
		{
			return;
		}
		Need need = needs.stream().filter(other -> other.material.items.equals(material.items)).findFirst().orElse(null);
		if (need == null)
		{
			need = new Need(material);
			needs.add(need);
		}
		need.amount += amount;
	}

	/** Divides what the player has over what it takes. Nothing counts twice. */
	private void divide()
	{
		if (pieces > 0)
		{
			take(half.items, pieces);
			change.merge(half.product, pieces, Integer::sum);
		}
		for (Need need : needs)
		{
			final double left = need.amount - take(need.material.items, need.amount);
			need.make = make(need.material.from, left);
			need.gather = left - need.make;
			fees += left * need.material.fee;
		}
		if (method.fee != null)
		{
			fees += method.fee.ceilingEntry(Math.min(99, state.level("SMITHING"))).getValue() * (double) rest / method.xph;
		}
		// What cannot be done without coins comes first, and the rest is for buying.
		double coins = Math.max(0, state.coins() - fees);
		shortage = Math.max(0, fees - state.coins());
		for (Need need : needs)
		{
			final CoachData.Material material = need.material;
			if (material.price > 0)
			{
				need.buy = Math.min(need.gather, Math.floor(coins / material.price));
				need.gather -= need.buy;
				coins -= need.buy * material.price;
				shortage += material.perHour > 0 ? 0 : need.gather * material.price;
			}
		}
	}

	private int left(int id)
	{
		return state.items.getOrDefault(id, 0) + change.getOrDefault(id, 0);
	}

	/** Uses up to this many of what the player has. An id that is in the list more than once is worth that many. */
	private double take(List<Integer> ids, double wanted)
	{
		double taken = 0;
		for (int id : new LinkedHashSet<>(ids))
		{
			final int worth = Collections.frequency(ids, id);
			final int used = (int) Math.min(left(id), Math.ceil((wanted - taken) / worth));
			if (used > 0)
			{
				change.merge(id, -used, Integer::sum);
				taken += (double) used * worth;
			}
		}
		return Math.min(wanted, taken);
	}

	private double make(List<CoachData.Ingredient> from, double wanted)
	{
		if (from == null || wanted <= 0)
		{
			return 0;
		}
		double most = wanted;
		for (CoachData.Ingredient part : from)
		{
			most = Math.min(most, Math.floor(part.items.stream().mapToInt(this::left).sum() / part.amount));
		}
		for (CoachData.Ingredient part : from)
		{
			take(part.items, most * part.amount);
		}
		return most;
	}

	/** True when a part of the time goes to getting materials; how fast that goes is always an estimate. */
	boolean gathers()
	{
		return rest > 0 && method.allIn || shortage > 0 || needs.stream().anyMatch(need -> need.hours() > 0);
	}

	/** The levels the player still needs to gather what is missing, or an empty text. */
	String missingLevels()
	{
		return needs.stream().filter(need -> need.gather > 0 && tooLow(need.material))
			.map(need -> Advisor.skillName(need.material.skill) + " " + need.material.level).distinct().collect(Collectors.joining(", "));
	}

	private boolean tooLow(CoachData.Material material)
	{
		return material.skill != null && state.level(material.skill) < material.level;
	}

	String rate()
	{
		final long thousands = Math.round(xp / hours / 1000);
		return Math.max(1, thousands) + "k XP per hour" + (gathers() ? " with gathering" : "") + (isEstimate() ? " (estimate)" : "");
	}

	/** False when the pace comes from the wiki, for the whole of it. */
	boolean isEstimate()
	{
		return method.wiki == null || tool || pieces > 0 || gathers();
	}

	/** What to do, from the first step on. */
	String text(String name)
	{
		if (pieces == 0)
		{
			return name + ", about " + rate() + ".";
		}
		final String first = half.how + " the " + Advisor.number(pieces) + " " + half.name + " you have";
		return rest == 0 ? first + ", about " + rate() + "." : first + ". Then: " + name + ", about " + rate() + ".";
	}

	List<String> materials()
	{
		final List<String> lines = new ArrayList<>();
		if (counts())
		{
			lines.add(count(actions(), method.unit));
		}
		for (Need need : needs)
		{
			final int have = state.count(need.material.items);
			lines.add(count(need.amount, need.material.name) + (have > 0 ? " (you have " + Advisor.number(have) + ")" : ""));
		}
		return lines;
	}

	/** The same as the materials, with how to get what is missing. */
	List<Stuff> stuff()
	{
		final List<Stuff> stuff = new ArrayList<>();
		if (counts())
		{
			stuff.add(new Stuff(method.unit, actions(), -1, ""));
		}
		needs.forEach(need -> stuff.add(new Stuff(need.material.name, need.amount, state.count(need.material.items), String.join(". ", steps(need, true)))));
		return stuff;
	}

	/** True when the number of times to do it says something: "103 logs" does not when the next line is "103 normal logs". */
	private boolean counts()
	{
		return method.xp > 0 && rest > 0 && method.unit != null
			&& needs.stream().noneMatch(need -> need.material.amount == 1 && need.material.name.endsWith(method.unit));
	}

	/** "1 run" and "1 steel bar", not "1 runs" or "1 steel bars". */
	private static String count(double amount, String name)
	{
		return Advisor.number(amount) + " " + (Math.round(amount) == 1 ? name.replaceFirst("(?<=lens)es$|(?<!ie|nse|one|s)s(?= of | at |, |$)", "").replaceFirst("ies$", "y") : name);
	}

	/** Where everything that is missing comes from. */
	List<String> steps()
	{
		final List<String> lines = new ArrayList<>();
		needs.forEach(need -> lines.addAll(steps(need, false)));
		lines.addAll(coins());
		return lines;
	}

	/** Where one of them comes from. Next to its name and number, only what is not all of it needs a number. */
	private List<String> steps(Need need, boolean brief)
	{
		final List<String> lines = new ArrayList<>();
		final CoachData.Material material = need.material;
		if (need.make > 0)
		{
			lines.add("Make " + (brief ? Advisor.number(need.make) : count(need.make, material.name)) + ": " + material.how);
		}
		if (need.missing() <= 0 || material.where == null && material.price == 0)
		{
			return lines;
		}
		final String buy = material.price == 0 ? null : "buy from " + material.shop + ", " + Advisor.number(material.price) + " coins each, "
			+ Advisor.number(need.missing() * material.price) + " in total (you have " + Advisor.number(state.coins()) + ")";
		final String where = state.account == Account.ULTIMATE && material.whereUltimate != null ? material.whereUltimate : material.where;
		final String gather = where == null ? null : where
			+ (tooLow(material) ? ", which takes " + material.level + " " + Advisor.skillName(material.skill) : "")
			+ (material.perHour > 0 ? ", " + CoachPanel.time(need.missing() / material.perHour) + " (estimate)" : "");
		final String get = buy == null ? gather : gather == null ? buy : gather + ". Or " + buy;
		lines.add(!brief ? "Get " + count(need.missing(), material.name) + ": " + get
			: need.missing() < need.amount ? "Get " + Advisor.number(need.missing()) + " more: " + get : CoachPanel.capital(get));
		return lines;
	}

	/** What it takes in coins, for the whole of it. */
	List<String> coins()
	{
		final List<String> lines = new ArrayList<>();
		if (fees > 0)
		{
			lines.add("Takes " + Advisor.number(fees) + " coins for the " + (method.fee == null ? "sawmill" : "furnace") + " (you have " + Advisor.number(state.coins()) + ")");
		}
		if (shortage > 0)
		{
			lines.add(Advisor.earn(shortage, state));
		}
		return lines;
	}

	/** The first thing to get or make before the training can start, or null. */
	String now()
	{
		if (pieces > 0)
		{
			return null;
		}
		for (Need need : needs)
		{
			final CoachData.Material material = need.material;
			if (need.make > 0)
			{
				return "Now: make " + count(need.make, material.name) + " from what you have";
			}
			if (need.missing() > 0 && (material.where != null || material.price > 0))
			{
				return (material.price > 0 && (need.gather == 0 || material.where == null) ? "Now: buy " : "Now: get ") + count(need.missing(), material.name);
			}
		}
		return null;
	}

	/** Where to get the first missing material, or null when that is not one place. */
	List<Integer> nowMap()
	{
		return pieces > 0 ? null : needs.stream().filter(need -> need.make > 0 || need.missing() > 0 && (need.material.where != null || need.material.price > 0))
			.findFirst().map(need -> need.make > 0 ? null : need.material.map).orElse(null);
	}
}
