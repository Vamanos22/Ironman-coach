package com.ironmancoach;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Picks the setup with the highest damage per second from the items the player owns. It assumes the best prayer the
 * player has and a combat potion, and knows the set and weapon effects that change which item is best.
 */
class GearAdvisor
{
	/** The varbit PRAYER_ZEAL_UNLOCKED. */
	private static final int ZEAL_UNLOCKED = 16578;
	private static final int ROUNDS = 2;
	private static final int WEAPONS_TRIED = 14;
	private static final int CLOSE_WEAPONS = 3;
	private static final double TICK = 0.6;
	private static final double FULL_BAR_SECONDS = 300;
	private static final int SPELL_SPEED = 5;
	private static final CoachData.Choice NO_NOTES = new CoachData.Choice();
	private static final int[] ARMOUR_SLOTS = {Equip.HEAD, Equip.CAPE, Equip.NECK, Equip.BODY, Equip.SHIELD, Equip.LEGS,
		Equip.HANDS, Equip.FEET, Equip.RING, Equip.AMMO};
	/** Base damage strength given to a blowpipe, since the darts inside cannot be read. Rune darts. */
	private static final int DART_STRENGTH = 26;

	enum Style
	{
		STAB, SLASH, CRUSH, RANGED, MAGIC;

		boolean melee()
		{
			return this != RANGED && this != MAGIC;
		}

		@Override
		public String toString()
		{
			return name().charAt(0) + name().substring(1).toLowerCase();
		}
	}

	/** The three styles a player chooses between. */
	enum Choice
	{
		MELEE, RANGED, MAGIC, BARRAGE;

		static Choice of(Style style)
		{
			return style.melee() ? MELEE : style == Style.RANGED ? RANGED : MAGIC;
		}

		@Override
		public String toString()
		{
			return name().charAt(0) + name().substring(1).toLowerCase();
		}
	}

	/** Targets hit by one cast of a multi-target spell, on average. */
	private static final int BARRAGE_TARGETS = 4;
	/** Weapons that can autocast Ancient Magicks. */
	private static final String ANCIENT = "(kodai wand|master wand|dragon hunter wand|ahrim's staff|blue moon spear|ancient staff|.*ancient sceptre|.*nightmare staff).*";
	private static final String MAGIC_DART = "(slayer's staff|staff of the dead|toxic staff of the dead|staff of light|staff of balance).*";

	/** A spell that is worth casting here. */
	private static class Spell
	{
		final String name;
		final int max;
		/** Element, "ancient" or "demonbane". */
		final String kind;

		Spell(String name, int max, String kind)
		{
			this.name = name;
			this.max = max;
			this.kind = kind;
		}
	}

	static class Setup
	{
		final Equip[] worn = new Equip[Equip.SLOTS];
		Style style;
		double dps;
		/** Spell to cast, or null when the weapon does not need one. */
		String spell;
	}

	static class Upgrade
	{
		String name;
		int icon;
		double percent;
		/** Levels the player still needs to use it, or an empty text. */
		String needs;
		/** True when the player has it already, but not the levels. */
		boolean owned;
		/** True when it is worth it for its special attack. */
		boolean special;
	}

	static class Attack
	{
		/** Average damage of one attack. */
		double average;
		double hit;
		double seconds;
	}

	/** Items that do little alone, so the search has to start from the whole group. */
	private static class Outfit
	{
		final String weapon;
		final Style style;
		final Map<Integer, String> items = new HashMap<>();

		Outfit(String weapon, Style style, String head, String body, String legs, String hands)
		{
			this.weapon = weapon;
			this.style = style;
			items.put(Equip.HEAD, head);
			items.put(Equip.BODY, body);
			items.put(Equip.LEGS, legs);
			if (hands != null)
			{
				items.put(Equip.HANDS, hands);
			}
		}

		boolean suits(Equip item, Style used)
		{
			return item.matches(weapon) && (style == null || style == used || style == Style.SLASH && used.melee());
		}
	}

	private static final String DEMONBANE = "(arclight|emberlight|darklight|silverlight|scorching bow|burning claws|bone claws).*";
	private static final String ABYSSAL_OR_DEMONBANE = "(abyssal (whip|tentacle|dagger|bludgeon)|arclight|emberlight|darklight|silverlight|scorching bow|burning claws|bone claws|purging staff).*";
	private static final String CRYSTAL_BOW = "(bow of faerdhinen|crystal bow).*";
	private static final String OBSIDIAN = "(tzhaar-ket-om|toktz-xil-ak|toktz-xil-ek|tzhaar-ket-em).*";
	private static final String VOID_TOP = "(void knight|elite void) top.*";
	private static final String VOID_ROBE = "(void knight|elite void) robe.*";
	private static final String VOID_GLOVES = "void knight gloves.*";
	private static final List<Outfit> OUTFITS = Arrays.asList(
		new Outfit(CRYSTAL_BOW, null, "crystal helm.*", "crystal body.*", "crystal legs.*", null),
		new Outfit(OBSIDIAN, null, "obsidian helmet.*", "obsidian platebody.*", "obsidian platelegs.*", null),
		new Outfit("dual macuahuitl.*", null, "blood moon helm.*", "blood moon chestplate.*", "blood moon tassets.*", null),
		new Outfit("eclipse atlatl.*", null, "eclipse moon helm.*", "eclipse moon chestplate.*", "eclipse moon tassets.*", null),
		new Outfit(".*", Style.SLASH, "void melee helm.*", VOID_TOP, VOID_ROBE, VOID_GLOVES),
		new Outfit(".*", Style.RANGED, "void ranger helm.*", VOID_TOP, VOID_ROBE, VOID_GLOVES),
		new Outfit(".*", Style.MAGIC, "void mage helm.*", VOID_TOP, VOID_ROBE, VOID_GLOVES));

	private final PlayerState state;
	private final CoachData.Source source;
	private final CoachData.Target target;
	private final boolean onTask;
	/** Weapons tried for the best setup, with the best setup for each. */
	private final Map<Equip, Setup> strongest = new HashMap<>();
	/** The style the player wants to use, or null for the best one. */
	private final Choice choice;
	private final List<Spell> spells;

	GearAdvisor(PlayerState state, CoachData.Source source)
	{
		this(state, source, null);
	}

	GearAdvisor(PlayerState state, CoachData.Source source, Choice choice)
	{
		this.choice = choice;
		this.state = state;
		this.source = source;
		this.target = source.target;
		this.onTask = source.tasks != null && (source.taskOnly || source.assumeTask || state.slayerTask != null
			&& source.tasks.stream().anyMatch(state.slayerTask.toLowerCase()::contains));
		this.spells = spells();
	}

	/** The best spells the player can cast. Runes are not looked at. */
	private List<Spell> spells()
	{
		final int level = state.level("MAGIC");
		final List<Spell> list = new ArrayList<>();
		if (choice == Choice.BARRAGE)
		{
			if (state.finishedQuests.contains("DESERT_TREASURE_I") && level >= 70)
			{
				list.add(level >= 94 ? new Spell("Ice Barrage", 30, "ancient") : new Spell("Ice Burst", 22, "ancient"));
			}
			return list;
		}
		if (target.is("leafy"))
		{
			if (level >= 50)
			{
				list.add(new Spell("Magic Dart", 10 + level / 10, "dart"));
			}
			return list;
		}
		final String element = target.element == null ? "air" : target.element;
		final int[][] tiers = {{81, 85, 90, 95, 21}, {62, 65, 70, 75, 17}, {41, 47, 53, 59, 13}};
		final String[] names = {"Surge", "Wave", "Blast"};
		final int index = Arrays.asList("air", "water", "earth", "fire").indexOf(element);
		for (int i = 0; i < tiers.length; i++)
		{
			if (level >= tiers[i][index])
			{
				// Within a tier every element hits as hard as the best one the player can cast.
				final int max = tiers[i][4] + (int) Arrays.stream(tiers[i], 1, 4).filter(needed -> level >= needed).count();
				list.add(new Spell((index == 0 ? "Wind" : element.substring(0, 1).toUpperCase() + element.substring(1)) + " " + names[i], max, element));
				if (i > 0)
				{
					break;
				}
			}
		}
		if (state.finishedQuests.contains("DESERT_TREASURE_I") && level >= 82)
		{
			list.add(level >= 94 ? new Spell("Ice Barrage", 30, "ancient") : new Spell("Ice Blitz", 26, "ancient"));
		}
		if (state.finishedQuests.contains("A_KINGDOM_DIVIDED") && target.is("demon") && level >= 62)
		{
			list.add(new Spell((level >= 82 ? "Dark" : "Superior") + " Demonbane with Mark of Darkness", level >= 82 ? 30 : 23, "demonbane"));
		}
		return list;
	}

	private CoachData.Choice about(Choice style)
	{
		return target.choices.getOrDefault(style.name(), NO_NOTES);
	}

	/** Styles to look at for the main setup. */
	private List<Style> styles()
	{
		return Arrays.stream(Style.values())
			.filter(style -> !about(Choice.of(style)).blocked)
			.filter(style -> choice == null ? !about(Choice.of(style)).avoid : choice == Choice.of(style) || choice == Choice.BARRAGE && style == Style.MAGIC)
			.collect(Collectors.toList());
	}

	/** A special attack may use another style, but not one that is a bad idea here. */
	List<Style> specialStyles()
	{
		return Arrays.stream(Style.values())
			.filter(style -> !about(Choice.of(style)).blocked && (!about(Choice.of(style)).avoid || choice == Choice.of(style)))
			.collect(Collectors.toList());
	}

	/** The best setup from what the player owns and can wear, or null when there is no weapon that works here. */
	Setup best(Collection<Equip> owned)
	{
		return pick(wearable(owned), null);
	}

	List<Equip> wearable(Collection<Equip> items)
	{
		return items.stream().filter(item -> item.wearable(state)).collect(Collectors.toList());
	}

	/** When weapons are given, only those are tried. */
	private Setup pick(Collection<Equip> owned, Collection<Equip> only)
	{
		final List<List<Equip>> bySlot = new ArrayList<>();
		for (int i = 0; i < Equip.SLOTS; i++)
		{
			bySlot.add(new ArrayList<>());
		}
		owned.stream().filter(e -> e.slot >= 0 && e.slot < Equip.SLOTS && e.usable()).forEach(e -> bySlot.get(e.slot).add(e));

		// Some monsters are only safe with a certain shield.
		final boolean shieldFirst = target.mustWear != null && target.mustWear.slot == Equip.SHIELD
			&& bySlot.get(Equip.SHIELD).stream().anyMatch(item -> target.mustWear.items.contains(item.id));
		Setup best = null;
		for (Style style : styles())
		{
			final List<Equip> weapons = bySlot.get(Equip.WEAPON).stream()
				.filter(weapon -> works(weapon, style) && (only == null || only.contains(weapon)) && !(shieldFirst && weapon.twoHanded))
				.sorted(Comparator.comparingDouble((Equip weapon) -> bare(weapon, style, bySlot)).reversed())
				.limit(WEAPONS_TRIED)
				.collect(Collectors.toList());
			for (Equip weapon : weapons)
			{
				final Setup setup = dress(weapon, style, bySlot);
				if (only == null)
				{
					strongest.merge(weapon, setup, (a, b) -> a.dps >= b.dps ? a : b);
				}
				if (best == null || setup.dps > best.dps)
				{
					best = setup;
				}
			}
		}
		return best;
	}

	/** What would add the most here, best first: open goals, and items the player cannot wear yet. */
	List<Upgrade> upgrades(Collection<Equip> owned, Map<String, Equip> goals, Setup now, ItemEffects effects)
	{
		final List<Equip> usable = wearable(owned);
		final Map<String, Equip> candidates = new LinkedHashMap<>();
		owned.stream().filter(item -> item.usable() && !item.wearable(state)).forEach(item -> candidates.put(item.key, item));
		final Set<String> have = new HashSet<>(candidates.keySet());
		goals.values().forEach(item -> candidates.putIfAbsent(item.key, item));

		final SpecialAdvisor specials = new SpecialAdvisor(this, effects, target, now);
		final double special = gain(specials.plan(usable));
		final List<Equip> close = ranking().stream()
			.limit(CLOSE_WEAPONS)
			.map(setup -> setup.worn[Equip.WEAPON])
			.collect(Collectors.toList());
		final List<Upgrade> upgrades = new ArrayList<>();
		for (Equip item : candidates.values())
		{
			final List<Equip> with = new ArrayList<>(usable);
			with.add(item);
			// Another weapon only competes with itself, and armour only with the weapons that were close.
			final Setup setup = pick(with, item.slot == Equip.WEAPON ? Collections.singleton(item) : close);
			final double normal = setup == null ? 0 : (setup.dps / now.dps - 1) * 100;
			final double extra = item.slot != Equip.WEAPON ? 0 : (gain(specials.plan(with)) - special) / target.hp * 100 * energyPerKill();
			if (Math.max(normal, extra) > 0.5)
			{
				final Upgrade upgrade = new Upgrade();
				upgrade.name = item.name;
				upgrade.icon = item.id;
				upgrade.percent = Math.max(normal, extra);
				upgrade.special = extra > normal;
				upgrade.needs = item.missing(state);
				upgrade.owned = have.contains(item.key);
				upgrades.add(upgrade);
			}
		}
		upgrades.sort(Comparator.comparingDouble((Upgrade u) -> u.percent).reversed());
		return upgrades;
	}

	/** The weapons of the last search, each with its best setup, strongest first. */
	List<Setup> ranking()
	{
		return strongest.values().stream()
			.sorted(Comparator.comparingDouble((Setup setup) -> setup.dps).reversed())
			.collect(Collectors.toList());
	}

	/** Share of a full bar that is back for the next kill; quick kills leave little time to recharge. */
	private double energyPerKill()
	{
		return Math.min(1, 3600 / state.pace.getOrDefault(source.id, source.perHour) / FULL_BAR_SECONDS);
	}

	private static double gain(SpecialAdvisor.Plan plan)
	{
		return plan == null ? 0 : plan.gain;
	}

	/** The same setup with another weapon, and ammo for it when needed. */
	Setup swap(Setup main, Equip weapon, Style style, Collection<Equip> owned)
	{
		final Setup setup = new Setup();
		System.arraycopy(main.worn, 0, setup.worn, 0, main.worn.length);
		setup.style = style;
		setup.worn[Equip.WEAPON] = weapon;
		if (weapon.twoHanded)
		{
			setup.worn[Equip.SHIELD] = null;
		}
		if (style == Style.RANGED && weapon != main.worn[Equip.WEAPON])
		{
			setup.worn[Equip.AMMO] = null;
			setup.worn[Equip.AMMO] = owned.stream()
				.filter(item -> item.slot == Equip.AMMO && fits(weapon, item, style))
				.max(Comparator.comparingDouble((Equip item) -> item.rangedStrength + (item.key.startsWith("ruby") ? 5 : 0)))
				.orElse(null);
		}
		return setup;
	}

	/** Only the weapon, with the strongest ammo for it. */
	private double bare(Equip weapon, Style style, List<List<Equip>> bySlot)
	{
		final Setup setup = new Setup();
		setup.style = style;
		setup.worn[Equip.WEAPON] = weapon;
		setup.worn[Equip.AMMO] = style != Style.RANGED ? null : bySlot.get(Equip.AMMO).stream()
			.filter(ammo -> fits(weapon, ammo, style))
			.max(Comparator.comparingInt((Equip ammo) -> ammo.rangedStrength)).orElse(null);
		return dps(setup);
	}

	private Setup dress(Equip weapon, Style style, List<List<Equip>> bySlot)
	{
		Setup best = dress(weapon, style, bySlot, null);
		for (Outfit outfit : OUTFITS)
		{
			if (outfit.suits(weapon, style) && outfit.items.entrySet().stream().allMatch(e ->
			{
				final Equip item = find(bySlot, e.getKey(), e.getValue());
				return item != null && allowed(e.getKey(), item, bySlot);
			}))
			{
				final Setup setup = dress(weapon, style, bySlot, outfit);
				best = setup.dps > best.dps ? setup : best;
			}
		}
		return best;
	}

	/** Elite Void first, since that is the better one. */
	private static Equip find(List<List<Equip>> bySlot, int slot, String name)
	{
		return bySlot.get(slot).stream().filter(item -> item.matches(name))
			.max(Comparator.comparing((Equip item) -> item.key.startsWith("elite"))).orElse(null);
	}

	private Setup dress(Equip weapon, Style style, List<List<Equip>> bySlot, Outfit outfit)
	{
		final Setup setup = new Setup();
		setup.style = style;
		setup.worn[Equip.WEAPON] = weapon;
		if (outfit != null)
		{
			outfit.items.forEach((slot, name) -> setup.worn[slot] = find(bySlot, slot, name));
		}
		for (int round = 0; round < ROUNDS; round++)
		{
			for (int slot : ARMOUR_SLOTS)
			{
				if (slot == Equip.SHIELD && weapon.twoHanded)
				{
					continue;
				}
				Equip pick = setup.worn[slot];
				double pickScore = score(setup);
				for (Equip candidate : bySlot.get(slot))
				{
					if (slot == Equip.AMMO && !fits(weapon, candidate, style) || !allowed(slot, candidate, bySlot))
					{
						continue;
					}
					setup.worn[slot] = candidate;
					final double score = score(setup);
					if (score > pickScore)
					{
						pick = candidate;
						pickScore = score;
					}
				}
				setup.worn[slot] = pick;
			}
		}
		setup.dps = dps(setup);
		return setup;
	}

	private boolean allowed(int slot, Equip candidate, List<List<Equip>> bySlot)
	{
		if (target.fullSet != null && target.fullSet.stream().allMatch(part -> bySlot.get(part.slot).stream().anyMatch(e -> part.items.contains(e.id))))
		{
			for (CoachData.MustWear part : target.fullSet)
			{
				if (part.slot == slot && !part.items.contains(candidate.id))
				{
					return false;
				}
			}
		}
		final CoachData.MustWear must = target.mustWear;
		return must == null || must.slot != slot || must.items.contains(candidate.id)
			|| must.unlessVarbit != 0 && state.varbits.contains(must.unlessVarbit);
	}

	/** Damage first; defence and prayer only decide between items that hit the same. */
	private double score(Setup setup)
	{
		double extra = 0;
		for (Equip item : setup.worn)
		{
			if (item != null)
			{
				extra += item.defence * 0.00001 + item.prayer * 0.0004;
			}
		}
		return dps(setup) * (1 + extra) + extra * 0.001;
	}

	boolean works(Equip weapon, Style style)
	{
		if (target.forms != null && style.melee() && !weapon.key.contains("halberd"))
		{
			// Only Zulrah: anything shorter does not reach.
			return false;
		}
		if (target.is("leafy") && !(style.melee() ? weapon.key.startsWith("leaf-bladed") : style == Style.MAGIC || !ownsAmmo(weapon)))
		{
			return false;
		}
		if (!target.is("rat") && weapon.matches("bone (mace|shortbow|staff)"))
		{
			return false;
		}
		if (style == Style.MAGIC)
		{
			if (target.is("leafy"))
			{
				return !spells.isEmpty() && weapon.matches(MAGIC_DART);
			}
			if (choice == Choice.BARRAGE)
			{
				return !spells.isEmpty() && weapon.matches(ANCIENT);
			}
			return poweredBase(weapon, 99) > 0 || !spells.isEmpty() && casts(weapon);
		}
		if (style == Style.RANGED)
		{
			return weapon.ranged > 0 && weapon.speed > 0 && poweredBase(weapon, 99) == 0;
		}
		final int best = Math.max(weapon.stab, Math.max(weapon.slash, weapon.crush));
		return weapon.speed > 0 && bonus(weapon, style) > 0 && bonus(weapon, style) >= best * 0.6 && weapon.ranged <= 0;
	}

	/** A staff or wand for spells from the spellbook. */
	private static boolean casts(Equip weapon)
	{
		return weapon.magic >= 10 && poweredBase(weapon, 99) == 0
			&& weapon.matches(".*(staff|wand|sceptre).*") && !weapon.matches(".*(pharaoh|hiking|bob the cat|accursed|thammaron|crystal|corrupted|bone staff).*");
	}

	private static boolean isCrossbow(Equip weapon)
	{
		return weapon.key.contains("crossbow") || weapon.key.contains("c'bow");
	}

	/** Weapons that are thrown, loaded or make their own ammo. */
	private static boolean ownsAmmo(Equip weapon)
	{
		return !weapon.matches(".*(bow|bow \\(\\w+\\)|ballista|atlatl|crossbows?|c'bow)( .*)?") && !isCrossbow(weapon)
			|| weapon.matches("(bow of faerdhinen|crystal bow|craw's bow|webweaver bow).*");
	}

	private boolean fits(Equip weapon, Equip ammo, Style style)
	{
		if (style != Style.RANGED || ownsAmmo(weapon))
		{
			// Blessings still help.
			return ammo.rangedStrength == 0;
		}
		if (target.is("leafy") && !ammo.key.contains("broad"))
		{
			return false;
		}
		if (isCrossbow(weapon))
		{
			if (weapon.key.startsWith("ascension") || ammo.key.contains("ascension"))
			{
				return weapon.key.startsWith("ascension") && ammo.key.contains("ascension");
			}
			if (weapon.key.startsWith("karil"))
			{
				return ammo.key.contains("bolt rack");
			}
			if (weapon.key.startsWith("hunters'"))
			{
				return ammo.key.contains(weapon.key.contains("sunlight") ? "antler" : "kebbit");
			}
			if (weapon.key.startsWith("dorgeshuun"))
			{
				return ammo.matches("(bone|bronze|barbed|blurite|iron) bolts.*");
			}
			if (weapon.key.equals("crossbow") || weapon.key.startsWith("phoenix"))
			{
				return ammo.key.startsWith("bronze bolts");
			}
			return ammo.key.contains("bolt") && !ammo.matches(".*(rack|antler|kebbit|bone ).*") && metal(ammo) <= metal(weapon);
		}
		if (weapon.key.contains("ballista"))
		{
			return ammo.key.contains("javelin");
		}
		if (weapon.key.contains("atlatl"))
		{
			return ammo.key.contains("atlatl");
		}
		if (!ammo.matches("(seeking )?(bronze|iron|steel|mithril|adamant|rune|amethyst|dragon|broad|ice) arrows?.*"))
		{
			return false;
		}
		if (ammo.key.contains("dragon arrow"))
		{
			return weapon.matches("(twisted bow|dark bow|3rd age bow|(echo )?venator bow|scorching bow).*");
		}
		return metal(ammo) <= wood(weapon);
	}

	/** How strong the metal of bolts, arrows or a crossbow is; weaker crossbows and bows cannot fire stronger ammo. */
	private static int metal(Equip item)
	{
		return item.matches(".*dragon bolts.*|(dragon|dragon hunter|armadyl|zaryte) crossbow.*") ? 8
			: item.matches("(seeking )?(broad|amethyst) arrows?.*") ? 8
			: item.key.startsWith("ice arrow") || item.matches("(seeking |amethyst )?(rune|runite|broad|amethyst|onyx|dragonstone) .*") ? 7
			: item.matches("(seeking )?(adamant|ruby|diamond) .*") ? 6
			: item.matches("(seeking )?(mithril|sapphire|emerald) .*") ? 5
			: item.matches("(seeking )?(steel|topaz) .*") ? 4
			: item.matches("(seeking )?(iron|pearl|silver|dorgeshuun) .*") ? 3
			: item.matches("(blurite|jade) .*") ? 2 : 1;
	}

	/** The strongest arrows a bow can fire, counted like the metals. */
	private static int wood(Equip bow)
	{
		return bow.matches("(longbow|shortbow|training|painted|starter|rain|cursed goblin).*") ? 3
			: bow.key.contains("ogre") ? 0
			: bow.key.contains("oak") ? 4
			: bow.key.startsWith("willow") ? 5
			: bow.key.startsWith("maple") ? 6
			: bow.key.startsWith("yew") ? 7 : 8;
	}

	private static int bonus(Equip item, Style style)
	{
		switch (style)
		{
			case STAB:
				return item.stab;
			case SLASH:
				return item.slash;
			case CRUSH:
				return item.crush;
			case RANGED:
				return item.ranged;
			default:
				return item.magic;
		}
	}

	/** Highest hit of a powered staff without magic damage, 0 for anything else. */
	private static int poweredBase(Equip weapon, int magic)
	{
		if (weapon.key.startsWith("trident of the seas"))
		{
			return magic / 3 - 5;
		}
		if (weapon.key.startsWith("trident of the swamp"))
		{
			return magic / 3 - 2;
		}
		if (weapon.key.contains("sanguinesti staff"))
		{
			return magic / 3;
		}
		if (weapon.key.startsWith("tumeken's shadow"))
		{
			return magic / 3 + 1;
		}
		if (weapon.key.startsWith("eye of ayak") || weapon.key.startsWith("accursed sceptre"))
		{
			return magic / 3 - 6;
		}
		if (weapon.key.startsWith("zorya's tome"))
		{
			return magic / 3 - 10;
		}
		if (weapon.key.startsWith("thammaron's sceptre"))
		{
			return magic / 3 - 8;
		}
		if (weapon.key.equals("bone staff"))
		{
			return magic / 3 + 5;
		}
		return weapon.key.startsWith("warped sceptre") ? (8 * magic + 96) / 37 : 0;
	}

	double dps(Setup setup)
	{
		return dps(setup, target.defence, target.magicBonus);
	}

	double dps(Setup setup, double defence, double magicBonus)
	{
		final Attack attack = attack(setup, defence, magicBonus, null);
		return attack.average / attack.seconds;
	}

	/** One attack against this target, or one special attack when a use is given. */
	Attack attack(Setup setup, double defence, double magicBonus, CoachData.Use use)
	{
		final Equip weapon = setup.worn[Equip.WEAPON];
		final Style style = setup.style;
		final boolean atlatl = weapon.key.startsWith("eclipse atlatl");
		int attack = 0;
		int strength = 0;
		double magicDamage = 0;
		for (Equip item : setup.worn)
		{
			if (item != null)
			{
				attack += bonus(item, style);
				strength += style == Style.RANGED && !atlatl ? item.rangedStrength : item.strength;
				magicDamage += item.magicDamage;
			}
		}

		final double[] effect = weaponEffect(setup, style);
		double accuracyFactor = effect[0];
		double damageFactor = effect[1];
		final Equip head = setup.worn[Equip.HEAD];
		final Equip neck = setup.worn[Equip.NECK];
		final boolean helm = head != null && head.matches(".*(slayer helmet|black mask).*");
		final double slayer = !onTask || !helm || !style.melee() && !head.key.contains("(i)") ? 0 : style.melee() ? 1 / 6.0 : 0.15;
		if (target.is("undead") && neck != null && neck.key.startsWith("salve amulet") && (style.melee() || neck.key.contains("i)")))
		{
			final double salve = neck.key.contains("(e") ? 1.2 : style.melee() ? 7 / 6.0 : 1.15;
			accuracyFactor *= salve;
			damageFactor *= salve;
		}
		else if (style == Style.RANGED && weapon.matches("(dragon hunter crossbow|scorching bow).*"))
		{
			// These add up instead of multiplying.
			accuracyFactor += slayer;
			damageFactor += slayer;
		}
		else
		{
			accuracyFactor *= 1 + slayer;
			damageFactor *= 1 + slayer;
		}

		final double share = about(Choice.of(style)).factor == 0 ? 1 : about(Choice.of(style)).factor;
		final int empty = voidSet(setup, style);
		double seconds = weapon.speed;
		final double roll;
		double max;
		if (style == Style.MAGIC)
		{
			final int level = state.level("MAGIC") + 4;
			final int times = weapon.key.contains("tumeken's shadow") ? target.tombs ? 4 : 3 : 1;
			final double prayer = state.varbits.contains(target.auguryVarbit) && state.level("PRAYER") >= 77 ? 1.25 : 1.15;
			final double base = (Math.floor(level * prayer) + 9) * (empty > 0 ? 1.45 : 1) * (attack * times + 64);
			magicDamage = magicDamage * times + (empty > 1 ? 5 : 0);
			if (poweredBase(weapon, 99) == 0)
			{
				final Attack cast = cast(setup, base, magicDamage, accuracyFactor, damageFactor, magicBonus);
				cast.average *= share;
				return cast;
			}
			roll = base;
			max = Math.floor(poweredBase(weapon, level) * (1 + Math.min(100, magicDamage) / 100));
		}
		else if (style == Style.RANGED)
		{
			final int level = state.level("RANGED") + 4 + state.level("RANGED") / 10;
			final int power = atlatl ? state.level("STRENGTH") + 5 + state.level("STRENGTH") * 15 / 100 : level;
			final boolean rigour = state.varbits.contains(target.rigourVarbit) && state.level("PRAYER") >= 74;
			if (weapon.key.contains("blowpipe"))
			{
				strength += DART_STRENGTH;
			}
			roll = (Math.floor(level * (rigour ? 1.2 : 1.15)) + 8) * (empty > 0 ? 1.1 : 1) * (attack + 64);
			max = Math.floor(0.5 + (Math.floor(power * (rigour ? 1.23 : 1.15)) + 8) * (empty > 1 ? 1.125 : empty > 0 ? 1.1 : 1) * (strength + 64) / 640);
			if (weapon.key.equals("bone shortbow"))
			{
				max += 10;
			}
			// Rapid.
			seconds--;
		}
		else
		{
			final int attackLevel = state.level("ATTACK") + 5 + state.level("ATTACK") * 15 / 100;
			final int strengthLevel = state.level("STRENGTH") + 5 + state.level("STRENGTH") * 15 / 100;
			final boolean piety = state.level("PRAYER") >= 70 && state.level("DEFENCE") >= 70;
			final boolean zeal = piety && state.varbits.contains(ZEAL_UNLOCKED) && state.level("PRAYER") >= 84
				&& state.level("ATTACK") >= 75 && state.level("STRENGTH") >= 75;
			// Five soul stacks.
			final double stacks = weapon.key.startsWith("soulreaper axe") ? 0.3 : 0;
			roll = (Math.floor(attackLevel * (zeal ? 1.25 : piety ? 1.2 : 1.15)) + 8) * (empty > 0 ? 1.1 : 1) * (attack + 64);
			max = Math.floor(0.5 + (Math.floor(strengthLevel * ((zeal ? 1.28 : piety ? 1.23 : 1.15) + stacks)) + 11) * (empty > 0 ? 1.1 : 1) * (strength + 64) / 640);
			if (weapon.key.equals("bone mace"))
			{
				max += 10;
			}
			if (weapon.key.startsWith("colossal blade"))
			{
				max += Math.min(target.size * 2, 10);
			}
		}
		max *= damageFactor * share;
		if (target.halved && !(style == Style.MAGIC || style == Style.STAB && weapon.matches(".*(spear|hasta|halberd|osmumten's fang).*")))
		{
			max /= 2;
		}
		if (target.fireOnly && !weapon.matches(DEMONBANE))
		{
			max /= 3;
		}
		final boolean resisted = target.shifting && !weapon.matches(ABYSSAL_OR_DEMONBANE);

		final Equip ring = setup.worn[Equip.RING];
		final double brimstone = style == Style.MAGIC && ring != null && ring.key.startsWith("brimstone ring") ? 0.975 : 1;
		final Style against = use != null && use.against != null ? Style.valueOf(use.against) : style;
		final double accuracy = use == null || use.accuracy == 0 ? 1 : use.accuracy;
		final Attack result = new Attack();
		final double attackRoll = roll * accuracyFactor * accuracy;
		final double defenceRoll = defenceRoll(weapon, against, defence, magicBonus) * brimstone;
		result.hit = hitChance(attackRoll, defenceRoll);
		if (weapon.key.startsWith("osmumten's fang") && style == Style.STAB)
		{
			result.hit = target.tombs ? 1 - (1 - result.hit) * (1 - result.hit) : twoRolls(attackRoll, defenceRoll);
		}
		else if (style == Style.MAGIC && confliction(setup))
		{
			result.hit = afterMiss(result.hit, twoRolls(attackRoll, defenceRoll));
		}
		if (target.maxHits && style.melee())
		{
			// Averages count on half of the highest hit. The fang never reaches that.
			result.hit = 1;
			max *= weapon.key.startsWith("osmumten's fang") && use == null ? 1.7 : 2;
		}
		if (use == null)
		{
			result.average = normal(setup, result.hit, max);
			if (style != Style.MAGIC)
			{
				// Every hit that lands does at least 1, and flat armour counts for each hit apart.
				final double landed = landed(setup, result.hit);
				final double each = max * result.hit / Math.max(landed, 0.0001);
				// The fang never rolls low enough to lose damage to the bottom of zero.
				final boolean fang = weapon.key.startsWith("osmumten's fang") && each * 0.15 >= target.flat;
				result.average += landed * (1 / (each + 1) - (fang ? target.flat : soaked(each)));
			}
			if (target.shifting)
			{
				// About a third of the fight its shield is down: everything hits, and nothing is resisted.
				result.average = normal(setup, 1, max) / 3 + result.average * (resisted ? 0.8 : 1) * 2 / 3;
			}
			if (weapon.key.startsWith("dual macuahuitl") && wears(setup, "blood moon"))
			{
				seconds -= result.hit / 3 + result.hit * result.hit * 2 / 9;
			}
			if (atlatl && wears(setup, "eclipse moon"))
			{
				// One hit in five burns for 10.
				result.average += result.hit * 2;
			}
		}
		else
		{
			result.average = special(setup, use, result.hit, max * (use.damage == 0 ? 1 : use.damage));
			if ("INSTANT".equals(use.kind))
			{
				seconds = 0;
			}
		}
		result.seconds = seconds * TICK;
		return result;
	}

	/** One cast of the spell that does the most damage with this setup. */
	private Attack cast(Setup setup, double base, double magicDamage, double accuracy, double damage, double magicBonus)
	{
		final Equip weapon = setup.worn[Equip.WEAPON];
		final Equip shield = setup.worn[Equip.SHIELD];
		final Equip ring = setup.worn[Equip.RING];
		final boolean twinflame = weapon.key.startsWith("twinflame staff");
		final boolean smoke = twinflame || weapon.key.contains("smoke battlestaff") || weapon.key.contains("smoke staff");
		final int purging = weapon.key.startsWith("purging staff") ? 2 : 1;
		final double defence = (target.magic + 9.0) * (magicBonus + 64) * (ring != null && ring.key.startsWith("brimstone ring") ? 0.975 : 1);
		Attack best = null;
		for (Spell spell : spells)
		{
			final boolean ancient = spell.kind.equals("ancient");
			if (ancient && !weapon.matches(ANCIENT))
			{
				continue;
			}
			final boolean demonbane = spell.kind.equals("demonbane");
			final boolean standard = !ancient && !demonbane;
			double accurate = accuracy * (standard && smoke ? 1.1 : 1) * (demonbane ? bane(0.4 * purging) : 1);
			double bonus = magicDamage + (standard && smoke ? 10 : 0);
			if (ancient)
			{
				for (Equip item : setup.worn)
				{
					bonus += item != null && item.key.startsWith("virtus ") ? 3 : 0;
				}
			}
			final int top = spell.kind.equals("dart") && onTask && weapon.key.startsWith("slayer's staff (e)") ? 13 + state.level("MAGIC") / 6 : spell.max;
			double max = Math.floor(top * (1 + bonus / 100)) * damage * (demonbane ? bane(0.25 * purging) : 1);
			if (standard && target.element != null)
			{
				accurate += target.severity / 100.0;
				max += Math.floor(spell.max * target.severity / 100.0);
			}
			if (target.fireOnly && !demonbane && !spell.kind.equals("fire"))
			{
				max /= 3;
			}
			if (shield != null && shield.key.startsWith("tome of " + spell.kind))
			{
				max *= 1.1;
			}
			if (twinflame && standard && !spell.name.endsWith("Surge"))
			{
				// The second hit.
				max *= 1.4;
			}
			final Attack attack = new Attack();
			attack.hit = hitChance(base * accurate, defence);
			if (confliction(setup))
			{
				attack.hit = afterMiss(attack.hit, twoRolls(base * accurate, defence));
			}
			attack.average = attack.hit * max / 2;
			attack.seconds = (standard && weapon.key.startsWith("harmonised") ? SPELL_SPEED - 1 : SPELL_SPEED) * TICK;
			if (best == null || attack.average / attack.seconds > best.average / best.seconds)
			{
				best = attack;
				setup.spell = spell.name;
			}
		}
		return best;
	}

	int barrageTargets()
	{
		return target.barrageTargets == 0 ? BARRAGE_TARGETS : target.barrageTargets;
	}

	/** Damage per second over all forms of a boss that keeps changing, otherwise the usual one. */
	double overall(Setup setup)
	{
		if (target.forms == null)
		{
			return choice == Choice.BARRAGE ? setup.dps * barrageTargets() : setup.dps;
		}
		final int light = target.light;
		final int standard = target.standard;
		final int heavy = target.heavy;
		double total = 0;
		for (CoachData.Form form : target.forms)
		{
			target.light = target.standard = target.heavy = form.ranged;
			total += dps(setup, target.defence, form.magicBonus);
		}
		target.light = light;
		target.standard = standard;
		target.heavy = heavy;
		return total / target.forms.size();
	}

	/** Average number of hits that land in one attack. */
	private double landed(Setup setup, double hit)
	{
		final String key = setup.worn[Equip.WEAPON].key;
		if (setup.worn[Equip.WEAPON].matches("(glacial temotli|sulphur blades|earthbound tecpatl|torag's hammers|tonalztics of ralos|dark bow).*"))
		{
			return hit * 2;
		}
		if (key.startsWith("dual macuahuitl"))
		{
			return hit + hit * hit;
		}
		return key.contains("scythe of vitur") ? hit * Math.min(3, target.size) : hit;
	}

	private double normal(Setup setup, double hit, double max)
	{
		final Equip weapon = setup.worn[Equip.WEAPON];
		if (weapon.key.startsWith("dual macuahuitl"))
		{
			// The second half needs the first to land.
			return hit * max / 4 + hit * hit * max / 4;
		}
		if (weapon.key.startsWith("obligator"))
		{
			// Keeps the best of a number of rolls.
			final int rolls = 2 + (target.stab > target.crush ? 1 : 0) + (target.slash > target.crush ? 1 : 0);
			return hit * max * rolls / (rolls + 1);
		}
		if (weapon.key.contains("sanguinesti staff"))
		{
			return hit * (max / 2 + 1.6);
		}
		return isCrossbow(weapon) ? bolts(setup, hit, max, weapon.key.startsWith("ascension") ? 0.5 : 1) : hit * max / 2;
	}

	/** Average damage with the effect of enchanted bolts, over a whole kill. */
	private double bolts(Setup setup, double hit, double max, double moreOften)
	{
		final double plain = hit * max / 2;
		final Equip ammo = setup.worn[Equip.AMMO];
		if (ammo == null || !ammo.key.endsWith("bolts (e)"))
		{
			return plain;
		}
		final double stronger = setup.worn[Equip.WEAPON].key.startsWith("zaryte crossbow") ? 1.1 : 1;
		final int level = state.level("RANGED");
		if (ammo.key.startsWith("ruby"))
		{
			final double chance = 0.06 * moreOften;
			// A fifth of what is left, up to 100.
			final double average = target.hp <= 500 ? target.hp * 0.1 : (25000 + 100.0 * (target.hp - 500)) / target.hp;
			return chance * average * stronger + (1 - chance) * plain;
		}
		if (ammo.key.startsWith("diamond"))
		{
			final double chance = 0.1 * moreOften;
			return chance * max * 1.15 * stronger / 2 + (1 - chance) * plain;
		}
		if (ammo.key.startsWith("onyx") && !target.is("undead"))
		{
			final double chance = 0.11 * moreOften * hit;
			return plain + chance * max * (1.2 * stronger - 1) / 2;
		}
		if (ammo.key.startsWith("dragonstone") && !target.is("dragon") && !target.is("fiery"))
		{
			return plain + 0.06 * moreOften * hit * level / 5 * stronger;
		}
		if (ammo.key.startsWith("opal"))
		{
			return plain + 0.05 * moreOften * level / 10 * stronger;
		}
		return ammo.key.startsWith("pearl") ? plain + 0.06 * moreOften * level / 20 * stronger : plain;
	}

	/** Why this item is useful at this place, or null. */
	static String noteFor(CoachData.Target target, Equip item)
	{
		return target.itemNotes.entrySet().stream().filter(note -> item.key.startsWith(note.getKey())).map(Map.Entry::getValue).findFirst().orElse(null);
	}

	/** Average damage of a special attack. */
	private double special(Setup setup, CoachData.Use use, double hit, double max)
	{
		return Math.max(0, unarmoured(setup, use, hit, max) - specialSoaked(use, hit, max));
	}

	/** Damage that flat armour takes off a hit that lands, for a hit of 0 up to max. A hit never goes below 0. */
	private double soaked(double max)
	{
		final int flat = target.flat;
		return flat <= 0 ? flat : Math.min(max / 2, flat - (flat - 1) * (flat + 2) / 2.0 / (max + 1));
	}

	/** The same for a whole special attack, that can have several hits. */
	private double specialSoaked(CoachData.Use use, double hit, double max)
	{
		final double miss = 1 - hit;
		double total = 0;
		switch (use.kind == null ? "" : use.kind)
		{
			case "SURE":
				// Magic damage.
				return 0;
			case "KISTEN":
				return (1 - Math.pow(miss, 4)) * target.flat;
			case "CLAWS":
				final double[][] claws = {{0.5, 0.25, 0.125, 0.125}, {0.5, 0.25, 0.25}, {0.5, 0.5}, {1}};
				for (int i = 0; i < claws.length; i++)
				{
					total += hit * Math.pow(miss, i) * soaked(claws[i], max * (4 - i) / 4 + max / 2);
				}
				return total;
			case "BURNING":
				final double[][] burning = {{0.5, 0.25, 0.25}, {0.5, 0.5}, {1}};
				for (int i = 0; i < burning.length; i++)
				{
					total += hit * Math.pow(miss, i) * soaked(burning[i], max * (3 - i) / 4 + max / 2);
				}
				return total;
			case "FANG":
				return hit * target.flat;
			case "SWEEP":
				return hit * soaked(max) * (target.size > 1 ? 1.75 : 1);
			case "DARKBOW":
				return hit * soaked(max / 2) * 2;
			default:
				return hit * soaked(max) * Math.max(1, use.hits);
		}
	}

	private double soaked(double[] parts, double damage)
	{
		double total = 0;
		for (double part : parts)
		{
			total += Math.min(target.flat, damage * part);
		}
		return total;
	}

	private double unarmoured(Setup setup, CoachData.Use use, double hit, double max)
	{
		final double miss = 1 - hit;
		double average = 0;
		switch (use.kind == null ? "" : use.kind)
		{
			case "KISTEN":
				final double[] ways = {4, 6, 4, 1};
				for (int i = 0; i < 4; i++)
				{
					// From 70 to 110% of the max hit, and 20% more for every extra success.
					average += ways[i] * Math.pow(hit, i + 1) * Math.pow(miss, 3 - i) * max * (0.9 + 0.2 * i);
				}
				return average;
			case "SURE":
				return max;
			case "CLAWS":
				for (int i = 0; i < 4; i++)
				{
					average += hit * Math.pow(miss, i) * (max * (4 - i) / 4 + max / 2);
				}
				return average;
			case "BURNING":
				for (int i = 0; i < 3; i++)
				{
					// The burn adds about 5.
					average += hit * Math.pow(miss, i) * (max * (3 - i) / 4 + max / 2 + 5);
				}
				return average;
			case "FANG":
				return hit * max * 0.575;
			case "SWEEP":
				return hit * max / 2 * (target.size > 1 ? 1.75 : 1);
			case "BOLT":
				final Equip ammo = setup.worn[Equip.AMMO];
				if (ammo != null && ammo.key.endsWith("bolts (e)"))
				{
					// Used at the start, when ruby bolts hit hardest.
					return hit * (ammo.key.startsWith("ruby") ? Math.min(110, target.hp * 0.22)
						: ammo.key.startsWith("diamond") ? max * 0.63 : ammo.key.startsWith("onyx") && !target.is("undead") ? max * 0.66 : max / 2);
				}
				return hit * max / 2;
			case "DARKBOW":
				final Equip arrows = setup.worn[Equip.AMMO];
				return hit * max / 2 * (arrows != null && arrows.key.startsWith("dragon arrow") ? 1.5 / 1.3 : 1);
			default:
				if (use.accuracy == 2 && isCrossbow(setup.worn[Equip.WEAPON]))
				{
					return bolts(setup, hit, max, 2);
				}
				return hit * (max / 2 * Math.max(1, use.hits) + use.extra);
		}
	}

	/** 0 without the Void set for this style, 1 with it and 2 with the elite one. */
	private static int voidSet(Setup setup, Style style)
	{
		final String helm = style == Style.MAGIC ? "void mage helm" : style == Style.RANGED ? "void ranger helm" : "void melee helm";
		if (!is(setup, Equip.HEAD, helm) || !is(setup, Equip.HANDS, "void knight gloves"))
		{
			return 0;
		}
		final boolean eliteTop = is(setup, Equip.BODY, "elite void top");
		final boolean eliteRobe = is(setup, Equip.LEGS, "elite void robe");
		if (!eliteTop && !is(setup, Equip.BODY, "void knight top") || !eliteRobe && !is(setup, Equip.LEGS, "void knight robe"))
		{
			return 0;
		}
		return eliteTop && eliteRobe ? 2 : 1;
	}

	private static boolean wears(Setup setup, String set)
	{
		return is(setup, Equip.HEAD, set) && is(setup, Equip.BODY, set) && is(setup, Equip.LEGS, set);
	}

	private static boolean is(Setup setup, int slot, String name)
	{
		return setup.worn[slot] != null && setup.worn[slot].key.startsWith(name);
	}

	private double defenceRoll(Equip weapon, Style style, double defence, double magicBonus)
	{
		final double level = style == Style.MAGIC ? target.magic : defence;
		final double bonus;
		if (style == Style.RANGED)
		{
			bonus = isCrossbow(weapon) || weapon.key.contains("ballista") ? target.heavy : weapon.key.contains("blowpipe") || ownsAmmo(weapon)
				&& !weapon.key.contains("bow") ? target.light : target.standard;
		}
		else
		{
			bonus = style == Style.STAB ? target.stab : style == Style.SLASH ? target.slash : style == Style.CRUSH ? target.crush : magicBonus;
		}
		return (level + 9.0) * (bonus + 64);
	}

	static double hitChance(double attack, double defence)
	{
		return attack > defence ? 1 - (defence + 2) / (2 * (attack + 1)) : attack / (2 * (defence + 1));
	}

	/** Two attack rolls against one defence roll. */
	static double twoRolls(double attack, double defence)
	{
		return attack > defence ? 1 - (defence + 2) * (2 * defence + 3) / (attack + 1) / (attack + 1) / 6
			: attack * (4 * attack + 5) / 6 / (attack + 1) / (defence + 1);
	}

	private static boolean confliction(Setup setup)
	{
		return is(setup, Equip.HANDS, "confliction gauntlets") && !setup.worn[Equip.WEAPON].twoHanded;
	}

	/** Average chance to hit when only a cast after a miss rolls twice. */
	private static double afterMiss(double once, double twice)
	{
		return twice / (1 + twice - once);
	}

	/** Accuracy and damage factors that the bonuses do not show. */
	private double[] weaponEffect(Setup setup, Style style)
	{
		final String key = setup.worn[Equip.WEAPON].key;
		if (key.startsWith("dragon hunter lance") && target.is("dragon"))
		{
			return new double[]{1.2, 1.2};
		}
		if (target.wilderness && setup.worn[Equip.WEAPON].matches("(craw's bow|webweaver bow|viggora's chainmace|ursine chainmace|thammaron's sceptre|accursed sceptre).*"))
		{
			return new double[]{1.5, 1.5};
		}
		if (key.startsWith("obligator"))
		{
			return new double[]{1, target.size >= 3 ? 1.4 : target.size == 2 ? 1.2 : 1};
		}
		if (key.startsWith("granite hammer") && target.is("golem"))
		{
			return new double[]{1.3, 1.3};
		}
		if (key.startsWith("leaf-bladed battleaxe") && target.is("leafy"))
		{
			return new double[]{1, 1.175};
		}
		if (key.startsWith("keris") && target.is("kalphite"))
		{
			// With a one in 51 chance of triple damage.
			final double keris = key.contains("amascut") ? 1.15 : 1.33;
			return new double[]{key.contains("breaching") ? 1.33 : 1, keris * 53 / 51};
		}
		if (key.startsWith("dragon hunter wand") && target.is("dragon"))
		{
			return new double[]{1.75, 1.4};
		}
		if (key.startsWith("dragon hunter crossbow") && target.is("dragon"))
		{
			return new double[]{1.3, 1.25};
		}
		if ((key.startsWith("arclight") || key.startsWith("emberlight")) && target.is("demon"))
		{
			return new double[]{bane(0.7), bane(0.7)};
		}
		if (key.startsWith("scorching bow") && target.is("demon"))
		{
			return new double[]{bane(0.3), bane(0.3)};
		}
		if ((key.startsWith("silverlight") || key.startsWith("darklight")) && target.is("demon"))
		{
			return new double[]{1, bane(0.6)};
		}
		if ((key.startsWith("burning claws") || key.startsWith("bone claws")) && target.is("demon"))
		{
			return new double[]{bane(0.05), bane(0.05)};
		}
		if (setup.worn[Equip.WEAPON].matches(OBSIDIAN))
		{
			final double set = wears(setup, "obsidian") ? 1.1 : 1;
			return new double[]{set, set * (is(setup, Equip.NECK, "berserker necklace") ? 1.2 : 1)};
		}
		if (key.startsWith("dark bow"))
		{
			return new double[]{1, 2};
		}
		if (key.startsWith("tonalztics of ralos"))
		{
			return new double[]{1, 1.5};
		}
		if (key.contains("scythe of vitur"))
		{
			return new double[]{1, target.size >= 3 ? 1.75 : target.size == 2 ? 1.5 : 1};
		}
		if (key.startsWith("twisted bow"))
		{
			final double magic = Math.min(target.raid ? 350 : 250, Math.max(target.magic, target.magicAttack));
			final double accuracy = 140 + (30 * magic / 10 - 10) / 100 - Math.pow(3 * magic / 10 - 100, 2) / 100;
			final double damage = 250 + (30 * magic / 10 - 14) / 100 - Math.pow(3 * magic / 10 - 140, 2) / 100;
			return new double[]{Math.min(140, accuracy) / 100, Math.min(250, damage) / 100};
		}
		if (key.startsWith("bow of faerdhinen") || key.startsWith("crystal bow"))
		{
			final double set = (is(setup, Equip.HEAD, "crystal helm") ? 1 : 0) + (is(setup, Equip.LEGS, "crystal legs") ? 2 : 0) + (is(setup, Equip.BODY, "crystal body") ? 3 : 0);
			return new double[]{1 + set * 0.05, 1 + set * 0.025};
		}
		if (style == Style.CRUSH)
		{
			final double set = (is(setup, Equip.HEAD, "inquisitor's") ? 1 : 0) + (is(setup, Equip.BODY, "inquisitor's") ? 2 : 0) + (is(setup, Equip.LEGS, "inquisitor's") ? 2 : 0);
			return new double[]{1 + set * 0.005, 1 + set * 0.005};
		}
		return new double[]{1, 1};
	}

	private double bane(double bonus)
	{
		return 1 + bonus * target.demonbane / 100;
	}

	static List<Equip> worn(Setup setup)
	{
		return Arrays.stream(new int[]{Equip.WEAPON, Equip.SHIELD, Equip.HEAD, Equip.NECK, Equip.CAPE, Equip.BODY, Equip.LEGS, Equip.HANDS, Equip.FEET, Equip.RING, Equip.AMMO})
			.mapToObj(slot -> setup.worn[slot])
			.filter(item -> item != null)
			.collect(Collectors.collectingAndThen(Collectors.toList(), Collections::unmodifiableList));
	}
}
