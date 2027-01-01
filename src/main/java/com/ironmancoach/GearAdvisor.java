package com.ironmancoach;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Picks the setup with the highest damage per second from the items the player owns. It assumes the best prayer the
 * player has and the best combat potion he has or can make, and knows the set and weapon effects that change which item is best.
 */
class GearAdvisor
{
	/** The varbits PRAYER_ZEAL_UNLOCKED, PRAYER_DEADEYE_UNLOCKED and PRAYER_MYSTIC_VIGOUR_UNLOCKED. */
	private static final int ZEAL_UNLOCKED = 16578;
	private static final int DEADEYE_UNLOCKED = 16097;
	private static final int VIGOUR_UNLOCKED = 16098;
	/** Herblore to make a potion, and every potion that does the same or more. */
	private static final int STRENGTH_POTION = 12;
	private static final int SUPER_STRENGTH = 55;
	private static final int RANGING_POTION = 72;
	private static final List<Integer> STRENGTH_POTIONS = Arrays.asList(113, 115, 117, 119);
	private static final List<Integer> SUPER_POTIONS = Arrays.asList(23685, 23688, 23691, 23694, 12695, 12697, 12699, 12701, 2440, 157, 159, 161);
	private static final List<Integer> RANGING_POTIONS = Arrays.asList(23733, 23736, 23739, 23742, 24635, 24638, 24641, 24644, 22461, 22464, 22467, 22470, 2444, 169, 171, 173);
	private static final List<Integer> SATURATED_HEART = Collections.singletonList(27641);
	private static final List<Integer> IMBUED_HEART = Collections.singletonList(20724);
	private static final List<Integer> FORGOTTEN_BREW = Arrays.asList(27629, 27632, 27635, 27638);
	private static final int ROUNDS = 2;
	/** A burn does its 10 damage in this time. */
	private static final double BURN_SECONDS = 24;
	/** Weapons with a special attack that lowers Defence a lot. */
	private static final String LOWERS_DEFENCE = "(dragon warhammer|elder maul|bandos godsword).*";
	/** With this share of the best damage the slayer helmet is the better choice on a task. */
	private static final double HELMET = 0.95;
	/** From this price on an ironman does not want to lose an item. */
	private static final int EXPENSIVE = 500000;
	/** So many items stay with a player who dies. */
	static final int KEPT = 3;
	/** Two ways to fight that differ less than this are as good. */
	private static final double AS_GOOD = 0.98;
	/** Share of the damage that has to be left with something on that only protects, and the defence that it needs for that. */
	private static final double WORTH_PROTECTION = 0.99;
	private static final int PROTECTS = 10;
	private static final int[] PROTECTION_SLOTS = {Equip.BODY, Equip.LEGS, Equip.HEAD, Equip.SHIELD, Equip.HANDS, Equip.FEET};
	private static final int[] OATHPLATE_SLOTS = {Equip.HEAD, Equip.BODY, Equip.LEGS};
	private static final int WEAPONS_TRIED = 14;
	private static final int CLOSE_WEAPONS = 3;
	private static final double TICK = 0.6;
	private static final double FULL_BAR_SECONDS = 300;
	private static final int SPELL_SPEED = 5;
	private static final int SMASH_SPEED = 3;
	private static final int NORMAL_SPEED = 4;
	/** Ticks between two attacks on a tormented demon without its shield, on average. */
	private static final double SHIELD_DOWN = 40;
	/** Defence and hitpoints in the Tombs of Amascut at raid level 300, compared with level 0. */
	private static final double TOMBS_300 = 2.2;
	/** Zulrah turns every hit above 50 into one of 45 to 50. */
	private static final int ZULRAH_LIMIT = 50;
	private static final double ALMOST_NOTHING = 0.001;
	/** Monsters with less health than this die in a few hits, so it counts how much the last one does too much. */
	private static final int WEAK = 150;
	/** Upgrades that do this much more are all as good, in percent. */
	private static final double MOST = 999;
	/** What rounding down takes off a highest hit, on average. */
	private static final double ROUNDING = 0.5;
	private static final CoachData.Choice NO_NOTES = new CoachData.Choice();
	private static final int[] ARMOUR_SLOTS = {Equip.HEAD, Equip.CAPE, Equip.NECK, Equip.BODY, Equip.SHIELD, Equip.LEGS,
		Equip.HANDS, Equip.FEET, Equip.RING, Equip.AMMO};
	/** Base damage strength given to a blowpipe, since the darts inside cannot be read. Rune darts. */
	private static final int DART_STRENGTH = 26;
	/** The same for the two that take nothing better than adamant darts. */
	private static final String SIMPLE_BLOWPIPES = "(camphor|ironwood) blowpipe.*";
	private static final int SIMPLE_DART_STRENGTH = 17;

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

	private static final List<String> ELEMENTS = Arrays.asList("air", "water", "earth", "fire");
	/** Targets hit by one cast of a multi-target spell, on average. */
	private static final int BARRAGE_TARGETS = 4;
	/** The forms of these two that cast spells from a spellbook, instead of their own. */
	private static final String AUTOCAST = "(thammaron's|accursed) sceptre \\(a\\)";
	/** Weapons that can autocast Ancient Magicks. */
	private static final String ANCIENT = "(kodai wand|master wand|dragon hunter wand|ahrim's staff|blue moon spear|ancient staff|.*ancient sceptre|.*nightmare staff|" + AUTOCAST + ").*";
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

	/** Spellbooks: there is no way to change them during a raid. */
	enum Book
	{
		STANDARD, ANCIENT, ARCEUUS;

		/** The book of a spell by its name, or null for no spell. */
		static Book of(String spell)
		{
			return spell == null ? null : spell.startsWith("Ice ") ? ANCIENT : spell.contains("Demonbane") ? ARCEUUS : STANDARD;
		}
	}

	static class Setup
	{
		final Equip[] worn = new Equip[Equip.SLOTS];
		Style style;
		double dps;
		/** Spell to cast, or null when the weapon does not need one. */
		String spell;
		/** True when something expensive stays in the bank, because this is in the Wilderness. */
		boolean careful;
		/** The slots with something that the player chose himself. */
		Set<Integer> pinned = Collections.emptySet();
	}

	static class Upgrade
	{
		String name;
		int icon;
		int slot;
		double percent;
		/** Levels the player still needs to use it, or an empty text. */
		String needs;
		/** How many levels that is, all skills together. */
		int levels;
		/** True when the player has it already, but not the levels. */
		boolean owned;
		/** True when it is worth it for its special attack. */
		boolean special;
		/** How much less damage the player takes with it, in percent, and how much less he does. */
		double safer;
		double weaker;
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

		Outfit(String weapon, Style style, String head, String body, String legs, String hands, String neck)
		{
			this.weapon = weapon;
			this.style = style;
			items.put(Equip.HEAD, head);
			items.put(Equip.BODY, body);
			items.put(Equip.LEGS, legs);
			items.put(Equip.HANDS, hands);
			items.put(Equip.NECK, neck);
			items.values().removeIf(name -> name == null);
		}

		boolean suits(Equip item, Style used)
		{
			return item.matches(weapon) && (style == null || style == used || style == Style.SLASH && used.melee());
		}
	}

	private static final String DEMONBANE = "(arclight|emberlight|darklight|silverlight|scorching bow|burning claws|bone claws).*";
	private static final String ABYSSAL_OR_DEMONBANE = "(abyssal (whip|tentacle|dagger|bludgeon)|arclight|emberlight|darklight|silverlight|scorching bow|burning claws|bone claws|purging staff).*";
	private static final String CRYSTAL_BOW = "(bow of faerdhinen|crystal bow).*";
	/** Weapons without an aggressive way to attack, and the ones that have it for stabbing. */
	private static final String NEVER_AGGRESSIVE = ".*(abyssal whip|abyssal tentacle|spear|hasta|dragon hunter lance|merfolk trident).*";
	private static final String STABBING = ".*(dagger|rapier|osmumten's fang|keris|harpoon|pickaxe|shortsword|leaf-bladed sword|toktz-xil-ak|swift blade|wolfbane|fang of the hound|belle's folly|tecpatl|secateurs|dual sai).*"
		+ "|\\w+ sword.*";
	/** Weapons with a bonus for a style that they have no way to attack with. */
	private static final String NO_STAB = "(?!.*staff of (the dead|light|balance)).*(staff|sceptre|crozier|banner|cane|mej-tal|(blisterwood|ivandis|hallowed) flail"
		+ "|scythe of vitur|giant bronze dagger|void knight mace|obligator|soulreaper axe|glacial temotli|barronite mace).*";
	private static final String NO_SLASH = ".*(banner|crystal sceptre|hill giant club|barrelchest anchor|lunar staff|(blisterwood|ivandis) flail).*";
	private static final String NO_CRUSH = "(fang of the hound|crystal halberd|blue moon spear).*";
	/** Weapons that do their full damage to the Corporeal Beast. */
	private static final String CORPBANE = "((.* )?(war|sun)?spear|.*halberd|osmumten's fang).*";
	private static final String OBSIDIAN = "(tzhaar-ket-om|toktz-xil-ak|toktz-xil-ek|tzhaar-ket-em|toktz-mej-tal).*";
	private static final String VOID_TOP = "(void knight|elite void) top.*";
	private static final String VOID_ROBE = "(void knight|elite void) robe.*";
	private static final String VOID_GLOVES = "void knight gloves.*";
	private static final String DAMNED = "amulet of the damned.*";
	/** Armour that can do more than its bonuses say. */
	private static final String SPECIAL_ARMOUR = ".*(slayer helmet|black mask|void |crystal (helm|body|legs)|inquisitor's|obsidian|blood moon|eclipse moon|verac's|karil's|ahrim's|virtus"
		+ "|(chaos|confliction) gauntlets|salve amulet|berserker necklace|elemental amulet|amulet of (the damned|air|water|earth|fire)|brimstone ring|lightbearer|bracelet of slaughter|dizana's|tome of).*";
	private static final List<Outfit> OUTFITS = Arrays.asList(
		new Outfit(CRYSTAL_BOW, null, "crystal helm.*", "crystal body.*", "crystal legs.*", null, null),
		new Outfit(OBSIDIAN, null, "obsidian helmet.*", "obsidian platebody.*", "obsidian platelegs.*", null, null),
		new Outfit("dual macuahuitl.*", null, "blood moon helm.*", "blood moon chestplate.*", "blood moon tassets.*", null, null),
		new Outfit("eclipse atlatl.*", null, "eclipse moon helm.*", "eclipse moon chestplate.*", "eclipse moon tassets.*", null, null),
		new Outfit("verac's flail.*", null, "verac's helm.*", "verac's brassard.*", "verac's plateskirt.*", null, null),
		new Outfit("karil's crossbow.*", null, "karil's coif.*", "karil's leathertop.*", "karil's leatherskirt.*", null, DAMNED),
		new Outfit("ahrim's staff.*", null, "ahrim's hood.*", "ahrim's robetop.*", "ahrim's robeskirt.*", null, DAMNED),
		new Outfit(".*", Style.CRUSH, "inquisitor's great helm.*", "inquisitor's hauberk.*", "inquisitor's plateskirt.*", null, null),
		new Outfit(".*", Style.SLASH, "void melee helm.*", VOID_TOP, VOID_ROBE, VOID_GLOVES, null),
		new Outfit(".*", Style.RANGED, "void ranger helm.*", VOID_TOP, VOID_ROBE, VOID_GLOVES, null),
		new Outfit(".*", Style.MAGIC, "void mage helm.*", VOID_TOP, VOID_ROBE, VOID_GLOVES, null));

	private final PlayerState state;
	private final CoachData.Source source;
	private final CoachData.Target target;
	private final boolean onTask;
	/** Weapons tried for the best setup, with the best setup for each. */
	private final Map<Equip, Setup> strongest = new LinkedHashMap<>();
	/** The style the player wants to use, or null for the best one. */
	private final Choice choice;
	private boolean bare;
	private static final Spell IBAN_BLAST = new Spell("Iban Blast", 25, "iban");
	private final List<Spell> spells;
	/** The Defence to choose gear for: lowered by special attacks at a boss where that is what everyone does. */
	private final int defence;
	/** What the player wants to wear here whatever the advice is, by slot, and for which slots he has that now. */
	private final Map<Integer, String> pins;
	private final Set<Integer> pinned = new HashSet<>();

	GearAdvisor(PlayerState state, CoachData.Source source)
	{
		this(state, source, null);
	}

	GearAdvisor(PlayerState state, CoachData.Source source, Choice choice)
	{
		this(state, source, choice, null);
	}

	/** With only the spells of one spellbook, or all of them for null. */
	GearAdvisor(PlayerState state, CoachData.Source source, Choice choice, Book book)
	{
		this.choice = choice;
		this.state = state;
		this.source = source;
		this.target = source.target;
		this.onTask = source.taskOnly || source.assumeTask || source.isFor(state.slayerTask);
		this.spells = spells().stream().filter(spell -> book == null || Book.of(spell.name) == book).collect(Collectors.toList());
		this.defence = target.lowered > 0 && state.gear.stream().anyMatch(item -> item.matches(LOWERS_DEFENCE) && item.wearable(state)) ? target.lowered : target.defence;
		this.pins = choice == null ? Collections.emptyMap() : state.pins.gear(source.id, choice.name());
	}

	/** The same for another form of the target. */
	private GearAdvisor(GearAdvisor other, CoachData.Target target)
	{
		this(other, target, other.pins);
	}

	private GearAdvisor(GearAdvisor other, CoachData.Target target, Map<Integer, String> pins)
	{
		this.pins = pins;
		this.bare = other.bare;
		this.choice = other.choice;
		this.state = other.state;
		this.source = other.source;
		this.target = target;
		this.onTask = other.onTask;
		this.spells = other.spells;
		this.defence = other.defence;
	}

	/** The same with this item in its slot, or with null for what is best there. */
	GearAdvisor with(int slot, Equip item)
	{
		final Map<Integer, String> other = new HashMap<>(pins);
		other.remove(slot);
		if (item != null)
		{
			other.put(slot, Pins.name(item));
			// There is no hand left for the other one.
			if (slot == Equip.WEAPON && item.twoHanded)
			{
				other.remove(Equip.SHIELD);
			}
			if (slot == Equip.SHIELD && state.gear.stream().anyMatch(weapon -> weapon.slot == Equip.WEAPON && weapon.twoHanded && isPin(weapon)))
			{
				other.remove(Equip.WEAPON);
			}
		}
		return new GearAdvisor(this, target, other);
	}

	/** The same without anything that the player pinned. */
	GearAdvisor free()
	{
		return pins.isEmpty() ? this : new GearAdvisor(this, target, Collections.emptyMap());
	}

	/** Leaves only the pinned item in a slot where the player has one that can be used here. Another item can be given to compare it with. */
	private Collection<Equip> keepPinned(Collection<Equip> owned, Equip extra)
	{
		pinned.clear();
		if (pins.isEmpty())
		{
			return owned;
		}
		final boolean oneHand = owned.stream().anyMatch(item -> item.slot == Equip.WEAPON && !item.twoHanded && isReady(item, owned));
		// Nothing goes before what this monster asks for, such as a shield against dragonfire.
		final List<Equip> items = owned.stream().filter(item -> item.slot >= 0 && item.slot < Equip.SLOTS && item.usable() && isPin(item) && fitsRule(item)
			&& (item.slot != Equip.WEAPON || isReady(item, owned) && !(item.twoHanded && oneHand && isRule(Equip.SHIELD)))).collect(Collectors.toList());
		// Of the same item with other charges one is enough.
		items.removeIf(item -> item.slot != Equip.AMMO && !pinned.add(item.slot));
		items.forEach(item -> pinned.add(item.slot));
		final boolean bothHands = Stream.concat(items.stream(), Stream.ofNullable(extra)).anyMatch(item -> item.slot == Equip.WEAPON && item.twoHanded);
		if (bothHands || !oneHand)
		{
			pinned.remove(Equip.SHIELD);
		}
		// Ammo depends on the weapon, so that is looked at later.
		return owned.stream().filter(item -> item == extra || !pinned.contains(item.slot) || item.slot == Equip.AMMO || items.contains(item))
			.filter(item -> item == extra || !pinned.contains(Equip.SHIELD) || item.slot != Equip.WEAPON || !item.twoHanded).collect(Collectors.toList());
	}

	/** True for a weapon that works here, with something to fire when it needs that. */
	private boolean isReady(Equip weapon, Collection<Equip> owned)
	{
		return weapon.usable() && styles().stream().anyMatch(style -> works(weapon, style) && isLoaded(weapon, style, owned));
	}

	private boolean isPin(Equip item)
	{
		return Pins.name(item).equals(pins.get(item.slot));
	}

	/** The pinned ammo when the weapon can fire it, and otherwise all of it. */
	private List<Equip> pinnedAmmo(Equip weapon, Style style, List<Equip> items)
	{
		final List<Equip> own = !pinned.contains(Equip.AMMO) ? Collections.emptyList() : items.stream().filter(item -> isPin(item) && fits(weapon, item, style)).collect(Collectors.toList());
		return own.isEmpty() ? items : own;
	}

	/**
	 * Everything that the player can wear in this slot, best first, each with the setup it gives. Other armour is only compared with the
	 * best weapons, because that is a lot quicker.
	 */
	List<Setup> instead(int slot, Setup now, Collection<Equip> owned)
	{
		final List<Equip> items = wearable(owned);
		final Set<String> seen = new HashSet<>();
		final List<Setup> setups = new ArrayList<>();
		final List<Equip> weapons = ranking().stream().map(setup -> setup.worn[Equip.WEAPON]).limit(slot == Equip.AMMO ? 0 : CLOSE_WEAPONS).collect(Collectors.toList());
		weapons.add(now.worn[Equip.WEAPON]);
		final boolean all = slot == Equip.WEAPON || slot == Equip.SHIELD && now.worn[Equip.WEAPON].twoHanded;
		final List<Equip> others = all ? items : items.stream().filter(item -> item.slot != Equip.WEAPON || weapons.contains(item)).collect(Collectors.toList());
		for (Equip item : items)
		{
			if (item.slot != slot || !item.usable() || !fitsRule(item) || slot == Equip.WEAPON && !uses(item)
				|| slot == Equip.AMMO && !fits(now.worn[Equip.WEAPON], item, now.style) || !seen.add(Pins.name(item)))
			{
				continue;
			}
			final Setup setup = with(slot, item).best(others);
			if (setup != null && setup.worn[slot] != null && Pins.name(setup.worn[slot]).equals(Pins.name(item)))
			{
				setups.add(setup);
			}
		}
		setups.sort(Comparator.comparingDouble((Setup setup) -> setup.dps).reversed().thenComparing(setup -> -setup.worn[slot].defence).thenComparing(setup -> setup.worn[slot].name));
		return setups;
	}

	/** What the best prayer adds in percent, of the three for a stat that come with these levels. */
	private int prayer(int first, int second, int third)
	{
		final int level = state.level("PRAYER");
		return level >= third ? 15 : level >= second ? 10 : level >= first ? 5 : 0;
	}

	/** Attack or Strength with the best potion that the player has or can make. */
	private int meleeLevel(String skill)
	{
		final int level = state.level(skill);
		return state.level("HERBLORE") >= SUPER_STRENGTH || state.owns(SUPER_POTIONS) ? level + 5 + level * 15 / 100
			: state.level("HERBLORE") >= STRENGTH_POTION || state.owns(STRENGTH_POTIONS) ? level + 3 + level / 10 : level;
	}

	/** Magic with the boost of a heart or a forgotten brew. Hardly anyone drinks a magic potion for 4 levels, so that does not count. */
	private int magicLevel()
	{
		final int level = state.level("MAGIC");
		return level + (state.owns(SATURATED_HEART) ? 4 + level / 10 : state.owns(FORGOTTEN_BREW) ? 3 + level * 8 / 100 : state.owns(IMBUED_HEART) ? 1 + level / 10 : 0);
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
				list.add(new Spell("Magic Dart", 10 + (level + 4) / 10, "dart"));
			}
			return list;
		}
		// The weakness of the target first, and then everything the player has a tome or an amulet for.
		final Set<String> elements = new LinkedHashSet<>();
		elements.add(target.element == null ? ELEMENTS.get(0) : target.element);
		ELEMENTS.stream().filter(element -> state.gear.stream().anyMatch(item -> item.matches("(tome|amulet) of " + element + ".*"))).forEach(elements::add);
		// The level for wind, water, earth and fire, the highest hit of the first, and what every next one adds.
		final int[][] tiers = {{81, 85, 90, 95, 21, 1}, {62, 65, 70, 75, 17, 1}, {41, 47, 53, 59, 13, 1}, {17, 23, 29, 35, 9, 1}, {1, 5, 9, 13, 2, 2}};
		final String[] names = {"Surge", "Wave", "Blast", "Bolt", "Strike"};
		// The second kind is only better with some staves and gloves, or when it is the first with the right element.
		for (int i = 0, kinds = 0; i < tiers.length && kinds < 2; i++)
		{
			final int[] tier = tiers[i];
			if (level < tier[0])
			{
				continue;
			}
			kinds++;
			// Within a tier every element hits as hard as the best one the player can cast.
			final int max = tier[4] + tier[5] * (int) Arrays.stream(tier, 1, 4).filter(needed -> level >= needed).count();
			final Set<String> known = elements.stream().filter(element -> level >= tier[ELEMENTS.indexOf(element)]).collect(Collectors.toCollection(LinkedHashSet::new));
			if (level < tier[ELEMENTS.indexOf(elements.iterator().next())])
			{
				known.add(ELEMENTS.get(0));
			}
			for (String element : known)
			{
				list.add(new Spell((element.equals("air") ? "Wind" : element.substring(0, 1).toUpperCase() + element.substring(1)) + " " + names[i], max, element));
			}
		}
		if (level >= 50)
		{
			list.add(IBAN_BLAST);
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

	/** Whether this weapon can be used here with the style that was asked for. */
	boolean uses(Equip weapon)
	{
		return styles().stream().anyMatch(style -> works(weapon, style));
	}

	/** A special attack may use another style, but not one that is a bad idea here. */
	List<Style> specialStyles()
	{
		return Arrays.stream(Style.values())
			.filter(style -> !about(Choice.of(style)).blocked && (!about(Choice.of(style)).avoid || choice == Choice.of(style)))
			.collect(Collectors.toList());
	}

	/** The best setup from what the player owns and can wear, or null when there is no weapon that works here. Weapons to avoid are only for who has nothing else. */
	Setup best(Collection<Equip> owned)
	{
		final Setup setup = find(owned);
		if (setup != null)
		{
			setup.pinned = pinned.stream().filter(slot -> setup.worn[slot] != null && isPin(setup.worn[slot])).collect(Collectors.toSet());
		}
		return setup;
	}

	private Setup find(Collection<Equip> owned)
	{
		final List<Equip> items = wearable(owned);
		keepPinned(items, null);
		if (target.avoid != null && !pinned.contains(Equip.WEAPON))
		{
			final List<Equip> good = items.stream().filter(item -> !item.matches(target.avoid)).collect(Collectors.toList());
			final Setup setup = heaviest(atRisk(helmet(pick(good, null), good), good), good);
			if (setup != null)
			{
				return setup;
			}
		}
		return heaviest(atRisk(helmet(pick(items, null), items), items), items);
	}

	static double weight(Setup setup)
	{
		return worn(setup).stream().mapToDouble(item -> item.weight).sum();
	}

	/** The best setup of all weapons that is heavy enough here, or this one when the player owns nothing heavy enough. */
	private Setup heaviest(Setup best, List<Equip> items)
	{
		if (best == null || target.minWeight == 0)
		{
			return best;
		}
		strongest.replaceAll((weapon, setup) -> heavy(setup, items));
		return Stream.concat(Stream.of(heavy(best, items)), strongest.values().stream()).filter(setup -> weight(setup) >= target.minWeight)
			.max(Comparator.comparingDouble(setup -> setup.dps)).orElse(best);
	}

	/** Swaps in heavier pieces where they cost the least damage, until the weight is enough. The same setup when that cannot be done. */
	private Setup heavy(Setup best, List<Equip> items)
	{
		if (best == null || weight(best) >= target.minWeight)
		{
			return best;
		}
		Setup setup = best;
		while (weight(setup) < target.minWeight)
		{
			final double still = target.minWeight - weight(setup);
			Setup next = null;
			double least = Double.MAX_VALUE;
			for (Equip item : items)
			{
				final Equip old = setup.worn[item.slot];
				final double more = item.weight - (old == null ? 0 : old.weight);
				if (more <= 0 || pinned.contains(item.slot) || !fitsHere(item, setup))
				{
					continue;
				}
				final Setup other = with(setup, item);
				other.dps = dps(other);
				final double price = (Math.max(0, setup.dps - other.dps) + 0.001) / Math.min(more, still);
				if (price < least)
				{
					least = price;
					next = other;
				}
			}
			if (next == null)
			{
				return best;
			}
			setup = next;
		}
		// Some of the first swaps may not be needed any more.
		for (int slot : ARMOUR_SLOTS)
		{
			if (setup.worn[slot] != best.worn[slot])
			{
				final Setup back = with(setup, setup.worn[slot]);
				back.worn[slot] = best.worn[slot];
				back.dps = dps(back);
				setup = back.dps > setup.dps && weight(back) >= target.minWeight ? back : setup;
			}
		}
		return setup;
	}

	private boolean fitsHere(Equip item, Setup setup)
	{
		return item.slot != Equip.WEAPON && item.slot != Equip.AMMO && item.usable() && fitsRule(item) && (item.slot != Equip.SHIELD || !setup.worn[Equip.WEAPON].twoHanded);
	}

	/** What to say about the item that this monster asks for and that is not on, or null. */
	String lacks(Setup setup)
	{
		final CoachData.MustWear must = missing(setup);
		return must == null ? null : must.slot == Equip.SHIELD && wearable(state.gear).stream().anyMatch(item -> must.items.contains(item.id))
			? "You need your shield here, but your only weapons for this style take both hands." : must.text;
	}

	/** What this monster asks for while there is nothing on for it, or null. */
	CoachData.MustWear missing(Setup setup)
	{
		return target.mustWear != null && isRule(target.mustWear.slot) && setup.worn[target.mustWear.slot] == null ? target.mustWear : null;
	}

	/** On a Slayer task the slayer helmet stays on, unless something else is really better, such as a salve amulet with another helmet. */
	private Setup helmet(Setup best, List<Equip> items)
	{
		if (best == null || !onTask || pinned.contains(Equip.HEAD) || isTaskHelmet(best.worn[Equip.HEAD]) || items.stream().noneMatch(GearAdvisor::isTaskHelmet))
		{
			return best;
		}
		final Setup helmet = pick(items.stream().filter(item -> item.slot != Equip.HEAD || isTaskHelmet(item)).collect(Collectors.toList()), null);
		// A black mask is no nose peg, so then there is no helmet left to wear.
		return helmet != null && isTaskHelmet(helmet.worn[Equip.HEAD]) && helmet.dps >= best.dps * HELMET ? helmet : best;
	}

	/** A normal slayer helmet or black mask only helps with melee, and an imbued one with every style. */
	static boolean helpsOnTask(Equip item, Setup setup)
	{
		return isTaskHelmet(item) && (setup.style.melee() || item.key.contains("(i)") || setup.worn[Equip.WEAPON].key.startsWith("eclipse atlatl"));
	}

	static boolean isTaskHelmet(Equip item)
	{
		return item != null && item.matches(".*(slayer helmet|black mask).*");
	}

	/**
	 * Other players can attack in the Wilderness, and who dies only keeps three items. So the weapon and the two expensive
	 * items that do the most stay on, and the others make way for something cheap.
	 */
	private Setup atRisk(Setup best, List<Equip> items)
	{
		if (best == null || !target.wilderness && !target.throughWilderness)
		{
			return best;
		}
		final List<Equip> expensive = worn(best).stream().filter(item -> item.price >= EXPENSIVE).collect(Collectors.toList());
		if (expensive.size() <= KEPT)
		{
			return best;
		}
		final Map<Equip, Double> without = new HashMap<>();
		expensive.forEach(item -> without.put(item, item.slot == Equip.WEAPON ? 0 : pinned.contains(item.slot) ? -1 : score(cheaper(best, item.slot, items))));
		expensive.sort(Comparator.comparingDouble(without::get));
		Setup setup = best;
		for (Equip item : expensive.subList(KEPT, expensive.size()))
		{
			setup = pinned.contains(item.slot) ? setup : cheaper(setup, item.slot, items);
		}
		setup.dps = dps(setup);
		setup.careful = worn(setup).stream().filter(item -> item.price >= EXPENSIVE).count() <= KEPT;
		return setup;
	}

	/** The same with the best cheap item in this slot, or with nothing there. */
	private Setup cheaper(Setup now, int slot, List<Equip> items)
	{
		final Setup empty = with(now, now.worn[slot]);
		empty.worn[slot] = null;
		return Stream.concat(Stream.of(empty), items.stream().filter(item -> item.slot == slot && item.usable() && item.price < EXPENSIVE)
			.filter(item -> slot != Equip.AMMO || fits(now.worn[Equip.WEAPON], item, now.style))
			.filter(this::fitsRule)
			.map(item -> with(now, item))).max(Comparator.comparingDouble(this::score)).orElse(empty);
	}

	List<Equip> wearable(Collection<Equip> items)
	{
		// A salve amulet does nothing for the living, so it is not worn there for its bit of defence.
		return items.stream().filter(item -> item.wearable(state) && (target.is("undead") || !item.key.startsWith("salve amulet"))).collect(Collectors.toList());
	}

	private Setup pick(Collection<Equip> owned, Collection<Equip> only)
	{
		return search(keepPinned(owned, null), only);
	}

	/** When weapons are given, only those are tried. */
	private Setup search(Collection<Equip> owned, Collection<Equip> only)
	{
		final List<List<Equip>> bySlot = new ArrayList<>();
		for (int i = 0; i < Equip.SLOTS; i++)
		{
			bySlot.add(new ArrayList<>());
		}
		owned.stream().filter(e -> e.slot >= 0 && e.slot < Equip.SLOTS && e.usable()).forEach(e -> bySlot.get(e.slot).add(e));

		// Some monsters are only safe with a certain shield, so there has to be a hand for it.
		final boolean needsShield = isRule(Equip.SHIELD);
		final boolean oneHanded = needsShield && styles().stream().anyMatch(style -> bySlot.get(Equip.WEAPON).stream()
			.anyMatch(weapon -> !weapon.twoHanded && weapon.usable() && works(weapon, style) && isLoaded(weapon, style, bySlot.get(Equip.AMMO))));
		Setup best = null;
		for (Style style : styles())
		{
			final List<List<Equip>> useful = useful(bySlot, style);
			final List<Equip> weapons = (only == null || needsShield ? bySlot.get(Equip.WEAPON) : only).stream()
				.filter(weapon -> weapon.usable() && works(weapon, style) && isLoaded(weapon, style, bySlot.get(Equip.AMMO)))
				.distinct().collect(Collectors.toList());
			if (oneHanded)
			{
				weapons.removeIf(weapon -> weapon.twoHanded);
			}
			if (only != null)
			{
				weapons.retainAll(only);
			}
			for (Equip weapon : strongest(weapons, style, useful))
			{
				final Setup setup = dress(weapon, style, useful);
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
		return best == null ? null : fill(slashWithOathplate(best, bySlot), bySlot);
	}

	/**
	 * Nobody leaves a slot empty when something there protects and hardly makes a difference for the damage: a rune platebody with magic at
	 * Barrows, for example. Only for who has nothing that fits the style, and not for a raid, where every slot has to do something.
	 */
	private Setup fill(Setup setup, List<List<Equip>> bySlot)
	{
		if (bare)
		{
			return setup;
		}
		final double enough = setup.dps * WORTH_PROTECTION;
		for (int slot : PROTECTION_SLOTS)
		{
			if (setup.worn[slot] != null || isRule(slot) || slot == Equip.SHIELD && setup.worn[Equip.WEAPON].twoHanded)
			{
				continue;
			}
			bySlot.get(slot).stream().filter(item -> item.defence >= PROTECTS && allowed(slot, item, bySlot))
				.sorted(Comparator.comparingInt((Equip item) -> item.defence).reversed())
				.filter(item -> dps(with(setup, item)) >= enough).findFirst().ifPresent(item -> setup.worn[slot] = item);
		}
		setup.dps = dps(setup);
		return setup;
	}

	/** For raids: leaves slots empty where nothing helps. */
	GearAdvisor bare()
	{
		bare = true;
		return this;
	}

	/**
	 * The guides use slash with oathplate, although stab can be a fraction better on paper: its bonus is for slash, and that
	 * counts for more as soon as a special attack has lowered the defence.
	 */
	private Setup slashWithOathplate(Setup best, List<List<Equip>> bySlot)
	{
		if (best.style != Style.STAB || !works(best.worn[Equip.WEAPON], Style.SLASH))
		{
			return best;
		}
		final Setup slash = with(best, best.worn[Equip.WEAPON]);
		slash.style = Style.SLASH;
		// With a stab weapon other armour can be just as good, so that is not always what is on already.
		for (int slot : OATHPLATE_SLOTS)
		{
			if (!isTaskHelmet(best.worn[slot]))
			{
				bySlot.get(slot).stream().filter(item -> isOathplate(item) && allowed(slot, item, bySlot)).findFirst().ifPresent(item -> slash.worn[slot] = item);
			}
		}
		if (worn(slash).stream().filter(GearAdvisor::isOathplate).count() < 2)
		{
			return best;
		}
		slash.dps = dps(slash);
		return slash.dps >= best.dps * AS_GOOD ? slash : best;
	}

	private static boolean isOathplate(Equip item)
	{
		return item.key.startsWith("oathplate ");
	}

	/** Leaves out armour that is not better in anything than something else for its slot, because a big bank takes long to go through. */
	private List<List<Equip>> useful(List<List<Equip>> bySlot, Style style)
	{
		final List<List<Equip>> useful = new ArrayList<>(bySlot);
		for (int slot : ARMOUR_SLOTS)
		{
			if (slot == Equip.AMMO)
			{
				continue;
			}
			final List<Equip> kept = new ArrayList<>();
			for (Equip item : bySlot.get(slot))
			{
				if (isSpecial(item))
				{
					kept.add(item);
				}
				else if (kept.stream().noneMatch(other -> isAsGood(other, item, style)))
				{
					kept.removeIf(other -> !isSpecial(other) && isAsGood(item, other, style));
					kept.add(item);
				}
			}
			useful.set(slot, kept);
		}
		return useful;
	}

	/** True when something depends on having just this item. */
	private boolean isSpecial(Equip item)
	{
		return item.matches(SPECIAL_ARMOUR) || target.mustWear != null && target.mustWear.items.contains(item.id)
			|| target.fullSet != null && target.fullSet.stream().anyMatch(part -> part.items.contains(item.id));
	}

	private static boolean isAsGood(Equip item, Equip other, Style style)
	{
		return bonus(item, style) >= bonus(other, style) && item.defence >= other.defence && item.prayer >= other.prayer
			&& (style == Style.MAGIC ? item.magicDamage >= other.magicDamage
			: item.strength >= other.strength && (style != Style.RANGED || item.rangedStrength >= other.rangedStrength));
	}

	/** The weapons worth trying with all armour. */
	private List<Equip> strongest(List<Equip> weapons, Style style, List<List<Equip>> bySlot)
	{
		if (weapons.size() == 1)
		{
			return weapons;
		}
		final Map<Equip, Double> bare = weapons.stream().collect(Collectors.toMap(weapon -> weapon, weapon -> bare(weapon, style, bySlot)));
		// The same weapon in another colour is only looked at once. A hasta is no spear in another colour: it leaves a hand for a shield.
		final Set<String> seen = new HashSet<>();
		final List<Equip> sorted = weapons.stream()
			.sorted(Comparator.comparingDouble((Equip weapon) -> bare.get(weapon)).reversed().thenComparing(weapon -> !state.worn.contains(weapon.id)).thenComparingInt(weapon -> weapon.id))
			.filter(weapon -> seen.add(weapon.key.split(" ")[0] + weapon.twoHanded + bare.get(weapon)))
			.collect(Collectors.toList());
		if (sorted.size() <= WEAPONS_TRIED)
		{
			return sorted;
		}
		// Some get more out of good armour than others, so compare them with the armour that suits the first one.
		final Setup armour = dress(sorted.stream().filter(weapon -> !weapon.twoHanded).findFirst().orElse(sorted.get(0)), style, bySlot);
		final Map<Equip, Double> worn = sorted.stream()
			.collect(Collectors.toMap(weapon -> weapon, weapon -> dps(swap(armour, weapon, style, bySlot.get(Equip.AMMO)))));
		return sorted.stream()
			.sorted(Comparator.comparingDouble((Equip weapon) -> worn.get(weapon)).reversed())
			.limit(WEAPONS_TRIED)
			.collect(Collectors.toList());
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
			if (target.avoid != null && item.slot == Equip.WEAPON && item.matches(target.avoid))
			{
				continue;
			}
			final List<Equip> with = new ArrayList<>(usable);
			with.add(item);
			if (item.slot == Equip.WEAPON && needsAmmo(item, Style.RANGED) && ammo(item, Style.RANGED, with) == null)
			{
				// The shop with this weapon sells something to shoot as well.
				candidates.values().stream().filter(other -> other.slot == Equip.AMMO && fits(item, other, Style.RANGED)).forEach(with::add);
			}
			// The spell of this staff comes at the same level as the staff itself, and is the reason to get it.
			final boolean blast = item.key.startsWith("iban's staff") && !target.is("leafy") && choice != Choice.BARRAGE && !spells.contains(IBAN_BLAST);
			if (blast)
			{
				spells.add(IBAN_BLAST);
			}
			// Another weapon only competes with itself, and armour only with the weapons that were close.
			final Setup setup = heavy(atRisk(search(keepPinned(with, item), item.slot == Equip.WEAPON ? Collections.singleton(item) : close), with), with);
			if (blast)
			{
				spells.remove(IBAN_BLAST);
			}
			final double normal = setup == null ? 0 : (setup.dps / now.dps - 1) * 100;
			final double extra = item.slot != Equip.WEAPON ? 0 : (gain(specials.plan(with)) - special) / target.hp * 100 * energyPerKill();
			final Setup armour = item.slot == Equip.WEAPON || item.slot == Equip.AMMO || item.slot == Equip.SHIELD && now.worn[Equip.WEAPON].twoHanded
				|| !fitsRule(item) || !suits(item, now.style) || (target.wilderness || target.throughWilderness) && item.price >= EXPENSIVE ? null : with(now, item);
			final double safer = armour == null || target.attacks == null || weight(armour) < Math.min(target.minWeight, weight(now)) ? 0 : (1 - taken(armour) / taken(now)) * 100;
			if (Math.max(normal, extra) > 0.5 || safer > 0.5)
			{
				final Upgrade upgrade = new Upgrade();
				upgrade.safer = safer;
				upgrade.weaker = armour == null ? 0 : Math.max(0, (1 - dps(armour) / now.dps) * 100);
				upgrade.name = item.name;
				upgrade.icon = item.id;
				upgrade.slot = item.slot;
				upgrade.percent = Math.min(MOST, Math.max(normal, extra));
				upgrade.special = extra > normal;
				upgrade.needs = item.missing(state);
				upgrade.levels = item.levelsMissing(state);
				upgrade.owned = have.contains(item.key);
				upgrades.add(upgrade);
			}
		}
		upgrades.sort(Comparator.comparingDouble((Upgrade u) -> u.percent).reversed());
		return upgrades;
	}

	static Setup with(Setup now, Equip item)
	{
		final Setup setup = new Setup();
		System.arraycopy(now.worn, 0, setup.worn, 0, now.worn.length);
		setup.style = now.style;
		setup.spell = now.spell;
		setup.worn[item.slot] = item;
		return setup;
	}

	/** The share of its attacks that hits this armour without a protection prayer, for the styles it uses taken together. */
	private double taken(Setup setup)
	{
		final int defence = state.level("DEFENCE");
		return target.attacks.entrySet().stream().mapToDouble(attack ->
		{
			final int level = attack.getKey().equals("magic") ? state.level("MAGIC") * 7 / 10 + defence * 3 / 10 : defence;
			final double roll = (level + 8) * (64.0 + worn(setup).stream().mapToInt(item -> item.defences.getOrDefault(attack.getKey(), 0)).sum());
			final double hit = attack.getValue();
			return hit > roll ? 1 - (roll + 2) / (2 * (hit + 1)) : hit / (2 * (Math.max(0, roll) + 1));
		}).average().orElse(1);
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
			setup.worn[Equip.AMMO] = ammo(weapon, style, owned);
		}
		return setup;
	}

	/** Only the weapon, with the strongest ammo for it. */
	private double bare(Equip weapon, Style style, List<List<Equip>> bySlot)
	{
		final Setup setup = new Setup();
		setup.style = style;
		setup.worn[Equip.WEAPON] = weapon;
		setup.worn[Equip.AMMO] = ammo(weapon, style, bySlot.get(Equip.AMMO));
		return dps(setup);
	}

	/** The strongest ammo for this weapon, or null when there is none or the weapon does not need any. */
	private Equip ammo(Equip weapon, Style style, Collection<Equip> items)
	{
		return !needsAmmo(weapon, style) ? null : items.stream()
			.filter(item -> item.slot == Equip.AMMO && fits(weapon, item, style))
			.max(Comparator.comparing((Equip item) -> pinned.contains(Equip.AMMO) && isPin(item)).thenComparingDouble(item -> item.rangedStrength + (item.key.startsWith("ruby") ? 5 : 0)))
			.orElse(null);
	}

	/** Bows and crossbows are no use without something to fire. */
	boolean isLoaded(Equip weapon, Style style, Collection<Equip> items)
	{
		return !needsAmmo(weapon, style) || ammo(weapon, style, items) != null;
	}

	/** True when the player can use a weapon for this style, but has no ammo for it. */
	boolean lacksAmmo(Collection<Equip> owned)
	{
		return styles().stream().anyMatch(style -> wearable(owned).stream()
			.anyMatch(item -> item.slot == Equip.WEAPON && item.usable() && needsAmmo(item, style) && works(item, style)));
	}

	static boolean needsAmmo(Equip weapon, Style style)
	{
		return style == Style.RANGED && !ownsAmmo(weapon);
	}

	private Setup dress(Equip weapon, Style style, List<List<Equip>> bySlot)
	{
		// Against undead a salve amulet beats a slayer helmet, but only with another helmet to go with it.
		final Equip salve = onTask && target.is("undead") ? find(bySlot, Equip.NECK, "salve amulet.*") : null;
		final List<Outfit> outfits = OUTFITS.stream()
			.filter(outfit -> outfit.suits(weapon, style) && outfit.items.entrySet().stream().allMatch(e ->
			{
				final Equip item = find(bySlot, e.getKey(), e.getValue());
				return item != null && allowed(e.getKey(), item, bySlot);
			})).collect(Collectors.toList());
		outfits.add(0, null);
		Setup best = null;
		for (Outfit outfit : outfits)
		{
			for (Equip neck : salve == null ? Collections.<Equip>singletonList(null) : Arrays.asList(null, salve))
			{
				final Setup setup = dress(weapon, style, bySlot, outfit, neck);
				best = best == null || setup.dps > best.dps ? setup : best;
			}
		}
		return best;
	}

	/** Elite Void and the salve amulet (ei) first, since those are the better ones. */
	private static Equip find(List<List<Equip>> bySlot, int slot, String name)
	{
		return bySlot.get(slot).stream().filter(item -> item.matches(name))
			.max(Comparator.comparing((Equip item) -> item.key.startsWith("elite") || item.key.contains("(ei)")).thenComparing(item -> item.key.length())).orElse(null);
	}

	/** The best armour for this weapon, starting with an outfit or an amulet when those are given. */
	private Setup dress(Equip weapon, Style style, List<List<Equip>> bySlot, Outfit outfit, Equip neck)
	{
		final Setup setup = new Setup();
		setup.style = style;
		setup.worn[Equip.WEAPON] = weapon;
		setup.worn[Equip.AMMO] = ammo(weapon, style, bySlot.get(Equip.AMMO));
		setup.worn[Equip.NECK] = neck;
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
				// A facemask or mirror shield can be worse than nothing on paper, but nothing is no option there. The same goes for what the player pinned.
				double pickScore = pick == null && (isRule(slot) || pinned.contains(slot)) ? Double.NEGATIVE_INFINITY : score(setup);
				for (Equip candidate : slot == Equip.AMMO ? pinnedAmmo(weapon, style, bySlot.get(slot)) : bySlot.get(slot))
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

	private static boolean isHelmet(Equip item)
	{
		return item.key.contains("slayer helmet");
	}

	/** True for the slot where this monster asks for something, such as a mirror shield. */
	private boolean isRule(int slot)
	{
		final CoachData.MustWear must = target.mustWear;
		return must != null && must.slot == slot && (must.unlessVarbit == 0 || !state.varbits.contains(must.unlessVarbit)) && (must.unlessItems == null || !state.owns(must.unlessItems));
	}

	/** False for an item in the slot where this monster asks for something else. */
	private boolean fitsRule(Equip item)
	{
		return !isRule(item.slot) || target.mustWear.items.contains(item.id);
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
		// A slayer helmet does what a nose peg or facemask does and protects a lot better, so nobody takes it off for one of those.
		return fitsRule(candidate) && (!isRule(slot) || isHelmet(candidate) || bySlot.get(slot).stream().noneMatch(item -> isHelmet(item) && fitsRule(item)));
	}

	/** Damage first; defence and prayer only decide between items that hit the same. */
	private double score(Setup setup)
	{
		double extra = 0;
		for (Equip item : setup.worn)
		{
			if (item != null)
			{
				// With the same damage, a robe goes before a platebody for magic.
				// A Lightbearer and a bracelet of slaughter have no bonuses, but they are better than nothing. Accuracy for another melee style counts a little:
				// that is for the next fight, or for when the weapon changes.
				extra += item.key.equals("lightbearer") || onTask && item.key.startsWith("bracelet of slaughter") ? 0.00001 : (item.defence * 0.00001 + item.prayer * 0.0004
					+ (setup.style.melee() ? Math.max(0, Math.max(item.stab, Math.max(item.slash, item.crush))) * 0.00006 : 0)) * (suits(item, setup.style) ? 1 : 0.01);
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
			return poweredBase(weapon, 99) > 0 || casts(weapon) && spells.stream().anyMatch(spell -> fits(spell, weapon));
		}
		if (style == Style.RANGED)
		{
			// Darts only have strength.
			return (weapon.ranged > 0 || weapon.rangedStrength > 0) && weapon.speed > 0 && poweredBase(weapon, 99) == 0;
		}
		// These two have no bonuses at all, but are very fast.
		final boolean fast = weapon.key.startsWith("swift blade") && style != Style.CRUSH || weapon.key.startsWith("ham joint") && style == Style.CRUSH;
		return weapon.speed > 0 && (bonus(weapon, style) > 0 || fast) && weapon.ranged <= 0 && weapon.rangedStrength <= 0
			&& !weapon.matches(style == Style.STAB ? NO_STAB : style == Style.SLASH ? NO_SLASH : NO_CRUSH);
	}

	/** A staff or wand for spells from the spellbook. */
	private static boolean casts(Equip weapon)
	{
		// The plainest staff and wand have less magic, but are all that a new player has.
		return (weapon.magic >= 10 || weapon.key.equals("staff") || weapon.key.equals("beginner wand")) && poweredBase(weapon, 99) == 0
			&& weapon.matches(".*(staff|wand|sceptre).*|blue moon spear.*") && !weapon.matches(".*(pharaoh|hiking|bob the cat|crystal|corrupted|bone staff).*");
	}

	private static boolean isCrossbow(Equip weapon)
	{
		return weapon.key.contains("crossbow") || weapon.key.contains("c'bow");
	}

	private static boolean isHeavy(Equip weapon)
	{
		return isCrossbow(weapon) || weapon.key.contains("ballista");
	}

	/** Whether there is an aggressive way to attack with this style, that adds to the damage. */
	private static boolean isAggressive(Equip weapon, Style style)
	{
		return !weapon.matches(NEVER_AGGRESSIVE) && (style != Style.STAB || weapon.matches(STABBING));
	}

	/** Weapons that are thrown, loaded or make their own ammo. */
	private static boolean ownsAmmo(Equip weapon)
	{
		return !weapon.matches(".*(bow|bow \\(\\w+\\)|ballista|atlatl|crossbows?|c'bow)( .*)?|seercull.*") && !isCrossbow(weapon)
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
				return ammo.matches("(bone|bronze|opal|barbed|blurite|jade|iron) bolts.*");
			}
			if (weapon.key.equals("crossbow") || weapon.key.startsWith("phoenix"))
			{
				return ammo.matches("(bronze|opal) bolts.*");
			}
			return ammo.key.contains("bolt") && !ammo.matches(".*(rack|antler|kebbit|bone |castle wars|saradomin|zamorak|guthix).*") && metal(ammo) <= metal(weapon);
		}
		if (weapon.key.contains("ballista"))
		{
			return ammo.key.contains("javelin");
		}
		if (weapon.key.contains("atlatl"))
		{
			return ammo.key.contains("atlatl");
		}
		if (weapon.key.startsWith("training") || !ammo.matches("(seeking )?(bronze|iron|steel|mithril|adamant|rune|amethyst|dragon|broad|ice)( fire)? arrows?.*"))
		{
			return false;
		}
		if (ammo.matches(".*dragon (fire )?arrow.*"))
		{
			return weapon.matches("(twisted bow|dark bow|3rd age bow|(echo )?venator bow|scorching bow).*");
		}
		return metal(ammo) <= wood(weapon);
	}

	/** How strong the metal of bolts, arrows or a crossbow is; weaker crossbows and bows cannot fire stronger ammo. */
	private static int metal(Equip item)
	{
		return item.matches(".*dragon bolts.*|(dragon|dragon hunter|armadyl|zaryte) crossbow.*") ? 8
			: item.matches("(seeking )?(broad|amethyst)( fire)? arrows?.*") ? 8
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

	/**
	 * False for armour that belongs to another style, such as a platebody for magic or a mage's book for melee. Armour that does nothing
	 * for any style, such as void or a shield, suits them all.
	 */
	static boolean suits(Equip item, Style style)
	{
		if (item.slot == Equip.WEAPON)
		{
			return true;
		}
		final int melee = Math.max(Math.max(item.stab, item.slash), Math.max(item.crush, item.strength));
		final int ranged = Math.max(item.ranged, item.rangedStrength);
		if (style.melee())
		{
			// Leather is what melee players wear against magic.
			return melee > 0 || item.magic <= 0 && (ranged <= 0 || item.slot == Equip.BODY || item.slot == Equip.LEGS);
		}
		final int own = bonus(item, style);
		// A helm of Neitiznot is worn with every style, for its prayer bonus.
		return own > 0 || own == 0 && (style == Style.RANGED ? item.magic : ranged) <= 0 && (melee <= 0 || item.prayer > 0);
	}

	/** True when this adds accuracy or damage to attacks with this style. */
	static boolean helps(Equip item, Style style)
	{
		return bonus(item, style) > 0 || (style.melee() ? item.strength : style == Style.RANGED ? item.rangedStrength : item.magicDamage) > 0;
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
		if (weapon.matches(AUTOCAST))
		{
			return 0;
		}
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

	/** True when the gear is chosen for a Defence that special attacks have lowered. */
	boolean isLowered()
	{
		return defence < target.defence;
	}

	double dps(Setup setup)
	{
		return dps(setup, defence, target.magicBonus);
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

		if (needsAmmo(weapon, style) && setup.worn[Equip.CAPE] != null && setup.worn[Equip.CAPE].key.contains("dizana's") && !weapon.matches(".*(ballista|atlatl).*"))
		{
			// The quiver adds this to arrows and bolts only.
			attack += 10;
			strength++;
		}
		if (weapon.key.startsWith("keris partisan of amascut") && !target.tombs)
		{
			// Only as strong as its bonuses say inside the tombs.
			attack -= style == Style.STAB ? 50 : 0;
			strength -= 22;
		}

		final double[] effect = weaponEffect(setup, style);
		double accuracyFactor = effect[0];
		double damageFactor = effect[1];
		double moreMagic = 0;
		// Every bonus on the damage is rounded down apart, but these just hit twice.
		double lost = damageFactor == 1 || weapon.matches("(dark bow|tonalztics of ralos).*") ? 0 : ROUNDING;
		final Equip head = setup.worn[Equip.HEAD];
		final Equip neck = setup.worn[Equip.NECK];
		final boolean helm = onTask && isTaskHelmet(head);
		final boolean imbued = helm && head.key.contains("(i)");
		if (target.is("undead") && neck != null && neck.key.startsWith("salve amulet") && (style.melee() || neck.key.contains("i)")))
		{
			final double salve = neck.key.contains("(e") ? 1.2 : style.melee() ? 7 / 6.0 : 1.15;
			accuracyFactor *= salve;
			if (style == Style.MAGIC)
			{
				// Added to the magic damage of everything worn, but Tumeken's shadow does not multiply it.
				moreMagic = (salve - 1) * 100;
			}
			else
			{
				damageFactor *= salve;
				lost += ROUNDING;
			}
		}
		else if (helm && (style.melee() || atlatl || imbued))
		{
			accuracyFactor *= style.melee() ? 7 / 6.0 : imbued ? 1.15 : 1;
			final double more = style.melee() || atlatl ? 1 / 6.0 : 0.15;
			if (style == Style.RANGED && damageFactor > 1 && weapon.matches("(dragon hunter crossbow|scorching bow|craw's bow|webweaver bow).*"))
			{
				// These add up instead of multiplying.
				damageFactor += more;
			}
			else
			{
				damageFactor *= 1 + more;
				lost += ROUNDING;
			}
		}

		// Bosses that only take a part of the damage of a style round every hit down.
		final double share = about(Choice.of(style)).factor == 0 ? 1 : about(Choice.of(style)).factor;
		final int empty = voidSet(setup, style);
		double seconds = weapon.speed;
		final double roll;
		double max;
		if (style == Style.MAGIC)
		{
			final int level = magicLevel();
			final int times = weapon.key.contains("tumeken's shadow") ? target.tombs ? 4 : 3 : 1;
			final boolean powered = poweredBase(weapon, 99) > 0;
			final int prayer = state.varbits.contains(target.auguryVarbit) && state.level("PRAYER") >= 77 ? 25
				: state.varbits.contains(VIGOUR_UNLOCKED) && state.level("PRAYER") >= 63 ? 18 : prayer(9, 27, 45);
			final double base = (Math.floor(level * (1 + prayer / 100.0)) + (powered ? 11 : 9)) * (empty > 0 ? 1.45 : 1) * (attack * times + 64);
			// The prayer adds to the damage as well.
			magicDamage = Math.min(100, magicDamage * times) + moreMagic + (empty > 1 ? 5 : 0) + (prayer == 25 ? 4 : prayer == 18 ? 3 : Math.max(0, prayer / 5 - 1));
			if (!powered)
			{
				return cast(setup, base, magicDamage, accuracyFactor, damageFactor, magicBonus, share);
			}
			roll = base;
			max = poweredBase(weapon, level) * (1 + magicDamage / 100);
			lost += ROUNDING;
		}
		else if (style == Style.RANGED)
		{
			final int level = state.level("RANGED") + (state.level("HERBLORE") >= RANGING_POTION || state.owns(RANGING_POTIONS) ? 4 + state.level("RANGED") / 10 : 0);
			final int power = atlatl ? meleeLevel("STRENGTH") : level;
			final boolean rigour = state.varbits.contains(target.rigourVarbit) && state.level("PRAYER") >= 74;
			final double lower = state.varbits.contains(DEADEYE_UNLOCKED) && state.level("PRAYER") >= 62 ? 1.18 : 1 + prayer(8, 26, 44) / 100.0;
			if (weapon.key.contains("blowpipe"))
			{
				strength += weapon.matches(SIMPLE_BLOWPIPES) ? SIMPLE_DART_STRENGTH : DART_STRENGTH;
			}
			roll = (Math.floor(level * (rigour ? 1.2 : lower)) + 8) * (empty > 0 ? 1.1 : 1) * (attack + 64);
			max = (Math.floor(power * (rigour ? 1.23 : lower)) + 8) * (empty > 1 ? 1.125 : empty > 0 ? 1.1 : 1) * (strength + 64) / 640;
			if (use != null && "SNAPSHOT".equals(use.kind))
			{
				// Only the level and the arrows count here.
				final Equip arrows = setup.worn[Equip.AMMO];
				max = (level + 10) * ((arrows == null ? 0 : arrows.rangedStrength) + 64) / 640.0;
				damageFactor = 1;
				lost = 0;
			}
			if (weapon.key.equals("bone shortbow"))
			{
				max += 10;
			}
			// Rapid.
			seconds--;
		}
		else
		{
			final int attackLevel = meleeLevel("ATTACK");
			final int strengthLevel = meleeLevel("STRENGTH");
			final boolean piety = state.level("PRAYER") >= 70 && state.level("DEFENCE") >= 70;
			final boolean zeal = piety && state.varbits.contains(ZEAL_UNLOCKED) && state.level("PRAYER") >= 84
				&& state.level("ATTACK") >= 75 && state.level("STRENGTH") >= 75;
			// Five soul stacks.
			final double stacks = weapon.key.startsWith("soulreaper axe") ? 0.3 : 0;
			final boolean aggressive = isAggressive(weapon, style);
			roll = (Math.floor(attackLevel * (zeal ? 1.25 : piety ? 1.2 : 1 + prayer(7, 16, 34) / 100.0)) + (aggressive ? 8 : 9)) * (empty > 0 ? 1.1 : 1) * (attack + 64);
			max = (Math.floor(strengthLevel * ((zeal ? 1.28 : piety ? 1.23 : 1 + prayer(4, 13, 31) / 100.0) + stacks)) + (aggressive ? 11 : 9)) * (empty > 0 ? 1.1 : 1) * (strength + 64) / 640;
			if (weapon.key.equals("bone mace"))
			{
				max += 10;
			}
			if (weapon.key.startsWith("colossal blade"))
			{
				max += Math.min(target.size * 2, 10);
			}
		}
		// Rounding is left out of the highest hit, so that a little more strength always counts for something.
		max = divided(Math.max(1, max * damageFactor - lost), share);
		double through = share;
		if (target.halved && !(style == Style.MAGIC || style == Style.STAB && weapon.matches(CORPBANE) && !weapon.key.startsWith("blue moon")))
		{
			max = divided(max, 1 / 2.0);
			through /= 2;
		}
		if (target.fireOnly && !weapon.matches(DEMONBANE))
		{
			max = divided(max, 1 / 3.0);
			through /= 3;
		}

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
				final double each = 2 * result.average / Math.max(landed, 0.0001);
				// The fang never rolls low enough to lose damage to the bottom of zero.
				final boolean fang = weapon.key.startsWith("osmumten's fang") && each * 0.15 >= target.flat;
				result.average += landed * (1 / (each + 1) - (fang ? target.flat : soaked(each)));
				final Equip ammo = setup.worn[Equip.AMMO];
				if (style == Style.RANGED && ammo != null && ammo.key.startsWith("seeking"))
				{
					// Every hit that lands does at least 3.
					result.average += landed * Math.min(5 / (each / through + 1), 2) * through;
				}
			}
			if (target.shifting)
			{
				final boolean heavy = style == Style.RANGED && isHeavy(weapon);
				// Slow and accurate is the better way to fire that one shot.
				result.average = shifting(result.average, normal(setup, 1, max), seconds, !weapon.matches(ABYSSAL_OR_DEMONBANE),
					style == Style.CRUSH || heavy ? landed(setup, 1) : 0, seconds + (heavy ? 1 : 0));
			}
			if (weapon.key.startsWith("verac's flail") && wears(setup, "verac's"))
			{
				// One in four ignores the defence, and does one more.
				result.average = result.average * 0.75 + ((max + 2) / 2 - soaked(max + 1)) / 4;
			}
			if (weapon.key.startsWith("karil's crossbow") && wears(setup, "karil's") && is(setup, Equip.NECK, "amulet of the damned"))
			{
				// One in four hits again for half.
				result.average *= 1.125;
			}
			if (weapon.key.startsWith("obligator"))
			{
				// Smash is faster, but has nothing of its own. That is better against small targets.
				final double smash = max / effect[1];
				final double average = result.hit * (smash / 2 + 1 / (smash + 1) - soaked(smash));
				if (average / SMASH_SPEED > result.average / seconds)
				{
					result.average = average;
					seconds = SMASH_SPEED;
				}
			}
			if (weapon.key.startsWith("dual macuahuitl") && wears(setup, "blood moon"))
			{
				seconds -= result.hit / 3 + result.hit * result.hit * 2 / 9;
			}
			if (atlatl && wears(setup, "eclipse moon"))
			{
				// One hit in five burns for 10.
				result.average += result.hit * 2 * burns(true) * burnt(target.hp * seconds * TICK / Math.max(result.average, ALMOST_NOTHING));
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
		if (use == null)
		{
			// With two hits at once the second is lost when the first one kills, so they count together.
			result.average *= useful(2 * result.average / Math.max(result.hit, 0.0001));
		}
		// Weak weapons may do nothing at all against heavy armour.
		result.average = Math.max(result.average, ALMOST_NOTHING);
		result.seconds = seconds * TICK;
		return result;
	}

	/** True when this staff or wand can cast the spell by itself. */
	private static boolean fits(Spell spell, Equip weapon)
	{
		return !(spell.kind.equals("ancient") && !weapon.matches(ANCIENT) || spell.kind.equals("iban") && !weapon.key.startsWith("iban's staff"));
	}

	/** One cast of the spell that does the most damage with this setup. */
	private Attack cast(Setup setup, double base, double magicDamage, double accuracy, double damage, double magicBonus, double share)
	{
		final Equip weapon = setup.worn[Equip.WEAPON];
		final Equip shield = setup.worn[Equip.SHIELD];
		final Equip ring = setup.worn[Equip.RING];
		final Equip neck = setup.worn[Equip.NECK];
		final boolean twinflame = weapon.key.startsWith("twinflame staff");
		final boolean smoke = twinflame || weapon.key.contains("smoke battlestaff") || weapon.key.contains("smoke staff");
		final int purging = weapon.key.startsWith("purging staff") ? 2 : 1;
		final double defence = defenceRoll(weapon, Style.MAGIC, 0, magicBonus) * (ring != null && ring.key.startsWith("brimstone ring") ? 0.975 : 1);
		Attack best = null;
		for (Spell spell : spells)
		{
			if (!fits(spell, weapon))
			{
				continue;
			}
			final boolean ancient = spell.kind.equals("ancient");
			final boolean demonbane = spell.kind.equals("demonbane");
			final boolean elemental = ELEMENTS.contains(spell.kind);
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
			final int top = (spell.kind.equals("dart") && onTask && weapon.key.startsWith("slayer's staff (e)") ? 13 + magicLevel() / 6 : spell.max)
				+ (elemental && neck != null && neck.matches("(elemental amulet|amulet of " + spell.kind + ").*") ? 2 : 0)
				+ (spell.name.endsWith("Bolt") && is(setup, Equip.HANDS, "chaos gauntlets") ? 3 : 0);
			// Rounded down once for all magic damage, and once more for the helmet or a special weapon.
			double max = Math.max(top, (top * (1 + bonus / 100) - ROUNDING) * damage - (damage == 1 ? 0 : ROUNDING)) * (demonbane ? bane(0.25 * purging) : 1);
			if (spell.kind.equals(target.element))
			{
				accurate += target.severity / 100.0;
				max += Math.floor(top * target.severity / 100.0);
			}
			if (target.fireOnly && !demonbane && !spell.kind.equals("fire"))
			{
				max = divided(max, 1 / 3.0);
			}
			if (shield != null && shield.key.startsWith("tome of " + spell.kind))
			{
				max *= 1.1;
				accurate *= spell.kind.equals("water") ? 1.2 : 1;
			}
			if (twinflame && elemental && !spell.name.matches(".*(Surge|Strike)"))
			{
				// The second hit.
				max *= 1.4;
			}
			if (weapon.key.startsWith("ahrim's staff") && wears(setup, "ahrim's") && is(setup, Equip.NECK, "amulet of the damned"))
			{
				// One in four does 30% more.
				max *= 1.075;
			}
			max = divided(max, share);
			final Attack attack = new Attack();
			attack.hit = hitChance(base * accurate, defence);
			if (confliction(setup))
			{
				attack.hit = afterMiss(attack.hit, twoRolls(base * accurate, defence));
			}
			// Every hit that lands does at least 1. That counts most for the weakest spells.
			attack.average = attack.hit * (limited(max) + 1 / (max + 1)) * useful(max);
			final int ticks = twinflame ? SPELL_SPEED + 1 : standard && weapon.key.startsWith("harmonised") ? SPELL_SPEED - 1 : SPELL_SPEED;
			if (target.shifting)
			{
				attack.average = shifting(attack.average, max / 2, ticks, !demonbane, 1, ticks);
			}
			attack.seconds = ticks * TICK;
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
		return target.forms.stream().mapToDouble(form -> new GearAdvisor(this, target.as(form)).dps(setup, defence, form.magicBonus)).average().orElse(0);
	}

	/**
	 * Damage of one attack on a tormented demon. Half of the time everything hits. The shield that takes a fifth off
	 * most weapons drops for one attack at the start, and again after every fire bomb. With a crushing or heavy weapon or
	 * a spell every hit of that attack then does more, the slower the better, and the next one comes sooner.
	 */
	private static double shifting(double normal, double open, double ticks, boolean resisted, double strongHits, double slowest)
	{
		final double share = resisted ? 0.8 : 1;
		final double down = open * (1 - share) + strongHits * Math.max(0, slowest * slowest - NORMAL_SPEED * NORMAL_SPEED);
		final double sooner = strongHits == 0 ? 0 : Math.max(0, ticks - NORMAL_SPEED) / SHIELD_DOWN;
		return ((normal + open) / 2 * share + down * ticks / SHIELD_DOWN) * (1 + sooner);
	}

	/** The highest hit when only a part of every hit gets through, with the average of what rounding down takes off. */
	private static double divided(double max, double share)
	{
		return Math.max(0.1, max * share - (1 - share));
	}

	/** The average of a hit from 0 up to max. */
	private double limited(double max)
	{
		return target.forms == null || max <= ZULRAH_LIMIT ? max / 2
			: (ZULRAH_LIMIT * (ZULRAH_LIMIT + 1) / 2.0 + (max - ZULRAH_LIMIT) * (ZULRAH_LIMIT - 2.5)) / (max + 1);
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
			return hit * ((max + 1) * rolls / (rolls + 1) - 0.5);
		}
		if (weapon.key.contains("sanguinesti staff"))
		{
			return hit * (limited(max) + 1.6);
		}
		return isCrossbow(weapon) ? bolts(setup, hit, max, weapon.key.startsWith("ascension") ? 0.5 : 1) : hit * limited(max);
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
		return flat <= 0 ? flat : max <= flat ? max / 2 + 1 / (max + 1) : flat - (flat - 1) * (flat + 2) / 2.0 / (max + 1);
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
					average += hit * Math.pow(miss, i) * (max * (3 - i) / 4 + max / 2 + 5 * burns(false));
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
				return hit * (max / 2 * Math.max(1, use.hits) + use.extra * (use.demonOnly ? burns(false) : 1));
		}
	}

	/**
	 * Share of the damage that counts on weak monsters, when the last hit does more than what is left. Weapons with high
	 * hits waste the most. It comes from the number of hits a kill takes on average, when every hit is anything from 0
	 * up to the highest one.
	 */
	private double useful(double highest)
	{
		if (target.hp >= WEAK)
		{
			return 1;
		}
		final double times = target.hp / Math.max(highest, 0.1);
		return 2 * times / (times < 1 ? Math.exp(times) : 2 * times + 2 / 3.0);
	}

	/** The part of a burn that is done before the target dies, for this many seconds to kill it. What is left then is lost. */
	private static double burnt(double fight)
	{
		return fight > BURN_SECONDS ? 1 - BURN_SECONDS / 2 / fight : fight / BURN_SECONDS / 2;
	}

	/** The part of a burn that gets through here. It counts as ranged damage, whatever the weapon is. */
	private double burns(boolean strong)
	{
		final CoachData.Choice ranged = about(Choice.RANGED);
		return ranged.blocked || target.neverBurns || target.fireproof && !strong ? 0 : ranged.factor == 0 ? 1 : ranged.factor;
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
			bonus = isHeavy(weapon) ? target.heavy : weapon.key.contains("blowpipe") || ownsAmmo(weapon)
				&& !weapon.key.contains("bow") ? target.light : target.standard;
		}
		else
		{
			bonus = style == Style.STAB ? target.stab : style == Style.SLASH ? target.slash : style == Style.CRUSH ? target.crush : magicBonus;
		}
		return (level + 9.0) * (bonus + 64) * (target.tombs ? TOMBS_300 : 1);
	}

	static double hitChance(double attack, double defence)
	{
		if (defence < 0)
		{
			// When both are below zero the one that is the furthest below loses.
			return attack >= 0 ? 1 : hitChance(-defence, -attack);
		}
		return attack <= 0 ? 0 : attack > defence ? 1 - (defence + 2) / (2 * (attack + 1)) : attack / (2 * (defence + 1));
	}

	/** Two attack rolls against one defence roll. */
	static double twoRolls(double attack, double defence)
	{
		return defence < 0 ? attack >= 0 ? 1 : twoRolls(-defence, -attack) : attack <= 0 ? 0 : attack > defence ? 1 - (defence + 2) * (2 * defence + 3) / (attack + 1) / (attack + 1) / 6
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
		if (key.startsWith("barronite mace") && target.is("golem"))
		{
			return new double[]{1, 1.15};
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
			return new double[]{bane(0.6), bane(0.6)};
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
			final double magic = Math.min(target.is("xerician") ? 350 : 250, Math.max(target.magic, target.magicAttack));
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
