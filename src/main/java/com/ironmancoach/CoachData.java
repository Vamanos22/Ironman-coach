package com.ironmancoach;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/** The contents of data.json. */
class CoachData
{
	List<Source> sources;
	List<Goal> goals;
	List<Store> stores;
	/** The bolts that fit in a bolt pouch, by the number the game uses for them there. */
	List<Integer> boltPouch;
	List<SkillPlan> skills;
	List<Master> masters;
	/** Pattern for the names of items that need a quest to wield, by quest. */
	Map<String, String> wearQuests;
	List<WearDiary> wearDiaries;
	List<Task> tasks;
	/** More bosses and monsters that gear can be chosen for. */
	List<Source> places;
	List<Effect> effects;
	List<Combo> combos;
	/** Kinds of the same potion, food or tool, the best one first. */
	Map<String, List<Supply>> supplies;
	/** Supplies that get used up, with their name in the plural. */
	Map<String, String> consumables;
	/** Runes for one cast, by spell: item id and amount. */
	Map<String, Map<Integer, Integer>> runes;
	/** Ways to get coins, for what cannot be had without them. */
	List<Earner> earners;
	/** Every quest in the order that suits a growing account, from quests.json. */
	Map<String, QuestInfo> quests = new LinkedHashMap<>();
	/** Strong items that are not a goal of their own. */
	List<Goal> extras;

	/** What dying means for a hardcore. */
	enum Death
	{
		/** Nothing, except for a hardcore group. */
		SAFE,
		UNSAFE,
		/** As unsafe as that, and other players can attack. */
		WILD
	}

	/** A boss or monster that gear can be chosen for, or null. */
	Source place(String id)
	{
		return Stream.concat(sources.stream(), places.stream()).filter(source -> source.id.equals(id)).findFirst().orElse(null);
	}

	/** The contents of quests.json, by quest enum name. */
	static class QuestList extends LinkedHashMap<String, QuestInfo>
	{
	}

	static class QuestInfo
	{
		String name;
		double hours = 1;
		Map<String, Integer> skills;
		List<String> quests;
		/** Quest points to start it. */
		int points;
		/** Combat level that is needed or sensible, 0 when it does not matter. */
		int combat;
		/** Experience it gives, the most first. */
		Map<String, Integer> xp;
		String tip;
		/** Its page on the wiki, when that is not called the same. */
		String wiki;
		/** For what takes the player into the Wilderness, otherwise null. */
		Death death;
		/** What others buy for it, but an ironman has to make, gather or get from an NPC. */
		List<Make> make;
	}

	/** An item for a quest and how an ironman gets it. */
	static class Make
	{
		List<Integer> items;
		/** How many of it, 0 for one. */
		int count;
		/** The levels to make it, which the game itself does not ask for. Null when there is an easy way without them. */
		Map<String, Integer> skills;
		/** The quest that gives it, so that the levels only count for who did not keep it. */
		String given;
		String text;
	}

	/** The contents of wear.json: item ids by the levels they need. */
	static class WearLevels extends LinkedHashMap<String, String>
	{
	}

	/** A place goals come from: a boss, raid or minigame. */
	static class Source
	{
		/** At the start of a task that has to match as a whole: "=rats" is not for brine rats. */
		private static final String WHOLE = "=";

		String id;
		String name;
		/** Name in the gear list, when that is more precise. */
		String gearName;
		/** True to choose gear as if the player is on the task. */
		boolean assumeTask;
		/** Part of the gear list it is in. */
		String group;
		/** Page of the wiki with the completions per hour, or null when they are our own estimate. */
		String wiki;
		/** Completions per hour for a typical player, until the player's own pace is known. */
		double perHour;
		/** Boss name in the game's kill count message, or null when loot has to be counted instead. */
		String kc;
		/** True when a whole world shares one chance on the best drops, so the kills of the player alone say nothing about when he gets them. */
		boolean shared;
		/** Name of the npc whose loot is counted. */
		String npc;
		String mode;
		/** Needed to get in at all. */
		Map<String, Integer> skills;
		List<String> quests;
		/** Those of the quests that only have to be started, or null. */
		List<String> started;
		/** Slayer tasks this belongs to, as parts of the task name in lower case. */
		List<String> tasks;
		/** True when it can only be done on such a task. */
		boolean taskOnly;
		/** What the player has to open once before he can get in, or null. */
		Unlock unlock;
		/** Null when there is nothing to die from. */
		Death death;
		/** Sensible stats and items; not needed to get in. */
		Map<String, Integer> adviceSkills;
		/** True when nobody else says so, and those levels are an estimate. */
		boolean guessed;
		/** What every kill costs, such as a giant key. Then a number of kills per hour says nothing. */
		String key;
		List<Gear> adviceGear;
		/** What the player fights here, or null when gear cannot be chosen. */
		Target target;
		/** How many times the hitpoints of the target have to be taken for one completion, or 0 when there is more to it. */
		int fights;
		/** World map x and y. */
		List<Integer> map;
		/** Name of the monster in the Combat Achievements, in lower case, or null. */
		String achievements;
		/** What to bring in the inventory. */
		Kit kit;
		/** What to wear for a minigame where fighting is not the point, the best item first for every slot; null elsewhere. */
		List<Gear> outfit;
		/** The fights of a whole raid or all waves, in order, to choose one set of gear for; null elsewhere. */
		List<Fight> run;
		/** What the goals here are counted in, or null for kills. */
		String unit;
		/** Levels of a minigame that pay different points, the easiest first; then perHour is the number of games. Null elsewhere. */
		List<Level> levels;
		/** The skill the player trains here while he works on the goals, or null. */
		Trains trains;
		/** What the goals are paid with, or null when the plugin cannot see how much the player has. */
		Currency currency;

		/** The hardest level this player can join, or null when there are no levels. */
		Level level(PlayerState state)
		{
			return levels == null ? null : levels.stream().filter(level -> level.combat <= state.combatLevel()).reduce((a, b) -> b).orElse(levels.get(0));
		}

		/** Points for one win, with the extra ones from Combat Achievements. */
		int pointsPerWin(PlayerState state)
		{
			final Level level = level(state);
			return level == null ? 1 : level.points + Math.min(state.achievementTiers, level.mostExtra);
		}

		String label()
		{
			return gearName == null || run != null ? name : gearName;
		}

		/** The Slayer task that is the most usual for it, such as "blue dragon". */
		String task()
		{
			final String first = tasks.get(0);
			return first.startsWith(WHOLE) ? first.substring(1).replaceFirst("s$", "") : first;
		}

		/** True when it counts for this Slayer task, which may be null. */
		boolean isFor(String task)
		{
			final String name = task == null ? null : task.toLowerCase();
			return name != null && tasks != null && tasks.stream().anyMatch(part -> part.startsWith(WHOLE) ? name.equals(part.substring(1)) : name.contains(part));
		}

		/** True when there is still something to open first. */
		boolean isLocked(PlayerState state)
		{
			return unlock != null && !state.varbits.contains(unlock.varbit);
		}
	}

	/** Something that stays open for good, such as a gate that needs a key once. */
	static class Unlock
	{
		/** On when it is open. */
		int varbit;
		String name;
		/** How to get what opens it. */
		String where;
		/** What opens it, and what to do with it. */
		String key;
		List<Integer> items;
		String use;
		/** Time to get it. */
		double hours;

		String text(PlayerState state)
		{
			return state.owns(items) ? use : where;
		}
	}

	static class Level
	{
		String name;
		int combat;
		int points;
		/** Every tier of Combat Achievements gives one more point, up to this many. */
		int mostExtra;
	}

	/** Training that comes along with the goals of a place. */
	static class Trains
	{
		String skill;
		/** Parts of the names of its methods, and how fast the goals come along there: 1 is the pace of the place. With each it is what one action brings, or one XP for a method that does not count its actions. */
		Map<String, Double> methods;
		/** True where the pace is not the same for everyone, because of the materials or the level, so everything is counted by the action. */
		boolean each;
		/** True when every method is a place of its own, so the card has to tell which one. */
		boolean apart;
	}

	/** What a minigame pays with. */
	static class Currency
	{
		String name;
		/** The item, or 0 when a varbit counts it. */
		int item;
		int varbit;
		/** How many completions one of these is worth. */
		double worth;
		/** Who takes it, and where he is when that is not in the place itself. */
		String shop;
		List<Integer> map;

		int count(PlayerState state)
		{
			return item > 0 ? state.items.getOrDefault(item, 0) : state.points.getOrDefault(varbit, 0);
		}
	}

	/** An inventory, as numbers of slots. */
	static class Kit
	{
		int boost;
		int prayer;
		int brew;
		int karambwan;
		/** The most food to bring; it fills what is left. */
		int food;
		List<KitItem> items;
		List<Swap> swaps;
		/** True for restores instead of prayer potions, because of brews or drained stats. */
		boolean restore;
		boolean wild;
		boolean thralls;
		/** True when a style that is not in the switches is used alone. */
		boolean solo;
		String note;
	}

	static class KitItem
	{
		String supply;
		int count;
		/** True to leave it out when the player does not have it. */
		boolean optional;
		/** Not needed when the player has this supply, or null. */
		String unless;
	}

	/** One fight of a longer run. */
	static class Fight
	{
		String name;
		/** Id of the place with its defence. */
		String place;
		/** Styles that work, by the name of the choice; the strongest one is used. */
		List<String> styles;
		/** Roughly how much of the time goes to it. */
		double share;
		/** True when it is handy, but can be done without. */
		boolean optional;
		/** True when a special attack in another style is a bad idea here. */
		boolean noSpecial;
	}

	/** Gear for another style or another boss on the same trip. */
	static class Swap
	{
		String place;
		String choice;
		int pieces;
	}

	static class Supply
	{
		String name;
		/** Potions from 4 doses to 1, or versions of the same item. */
		List<Integer> ids;
		boolean doses;
		boolean stacks;
		boolean usual;
		/** Levels to make or catch it, or null when that says nothing. */
		Map<String, Integer> making;
		/** Levels to use it, or null. */
		Map<String, Integer> needs;
		/** How to get more, or null. */
		String make;
	}

	/** A way to get coins. */
	static class Earner
	{
		/** Reads well after "coins: ". */
		String how;
		int perHour;
		Map<String, Integer> skills;
		String quest;

		boolean isOpen(PlayerState state)
		{
			return (quest == null || state.finishedQuests.contains(quest))
				&& (skills == null || skills.entrySet().stream().allMatch(e -> state.level(e.getKey()) >= e.getValue()));
		}
	}

	/** Defence of a boss, for choosing gear. */
	static class Target implements Cloneable
	{
		/** What to know about melee, ranged and magic here, by the name of the choice. */
		Map<String, Choice> choices;
		/** Elemental weakness, or null, and how strong it is in percent. */
		String element;
		int severity;
		/** Where to use multi-target spells, or null when that does not work here. */
		String barrage;
		/** Targets for one cast, 0 for the usual number. */
		int barrageTargets;
		boolean wilderness;
		/** The way there goes through the Wilderness, although the fight itself does not. */
		boolean throughWilderness;
		/** True where the guides use the special attack of a melee weapon with magic or ranged gear on. */
		boolean meleeSpecials;
		/** True inside the Tombs of Amascut, where Osmumten's fang is more accurate. */
		boolean tombs;
		/** True for the Corporeal Beast, that halves the damage of most weapons. */
		boolean halved;
		/** True for monsters that only the eclipse atlatl can set on fire. */
		boolean fireproof;
		/** True for monsters that nothing can set on fire. */
		boolean neverBurns;
		/** True for the Ice demon, that takes a third of the damage unless it is a fire spell or demonbane. */
		boolean fireOnly;
		/** Why an item is useful here: the start of its name, and the reason. */
		Map<String, String> itemNotes = new HashMap<>();
		/** True for tormented demons, that resist most weapons and drop their shield now and then. */
		boolean shifting;
		/** Armour to wear together, if the player owns all of it. */
		List<MustWear> fullSet;
		/** Defence of every form, for a boss that keeps changing. */
		List<Form> forms;
		List<String> traits;
		int defence;
		int magic;
		/** Its own magic attack bonus, which the twisted bow looks at. */
		int magicAttack;
		int stab;
		int slash;
		int crush;
		int magicBonus;
		/** Its attack roll in each style it uses, or null when that is not known. */
		Map<String, Integer> attacks;
		int light;
		int standard;
		int heavy;
		int size;
		int hp;
		/** Taken off every hit that lands, so a negative number is extra damage. */
		int flat;
		/** Defence cannot be lowered past this. */
		int floor;
		/** True where no guide takes a weapon along just to lower the Defence. */
		boolean noDrain;
		/** Weapons whose special attack is not worth it here, as an expression, or null. */
		String noSpecials;
		/** Seconds in which one level of Defence comes back, where that is a lot quicker than the usual minute, or 0. */
		double recovers;
		/** The Defence that the guides choose gear for, after the usual special attacks, or 0 when they do not say. */
		int lowered;
		/** Weapons that cannot be used well here, for example because of their range, as an expression, or null. */
		String avoid;
		/** True when every melee hit lands and does the most it can. */
		boolean maxHits;
		/** How well demonbane weapons work here, in percent. */
		int demonbane;
		int rigourVarbit;
		int auguryVarbit;
		MustWear mustWear;
		/** What everything worn has to weigh at least, in kilograms, or 0. */
		int minWeight;
		/** The god whose followers live here, or null. */
		God god;
		String note;

		boolean is(String trait)
		{
			return traits != null && traits.contains(trait);
		}

		/** The same target in another form. */
		Target as(Form form)
		{
			try
			{
				final Target other = (Target) clone();
				other.light = other.standard = other.heavy = form.ranged;
				return other;
			}
			catch (CloneNotSupportedException e)
			{
				throw new IllegalStateException(e);
			}
		}
	}

	static class Choice
	{
		String text;
		/** True when this is the style of the guides, also when another one does more damage. */
		boolean main;
		/** Weapons without which another style is the better choice, as an expression, or null. */
		String only;
		/** True when it can be done, but another style is the better idea. */
		boolean avoid;
		/** True when it cannot be done at all. */
		boolean blocked;
		/** Share of the damage that gets through, 0 when all of it does. */
		double factor;
	}

	static class Form
	{
		int magicBonus;
		int ranged;
	}

	/** An item slot that is not free to choose. */
	static class MustWear
	{
		int slot;
		List<Integer> items;
		/** The one that is easiest to get, to show while it is missing. */
		int icon;
		/** Unlock that lifts the rule, or 0. */
		int unlessVarbit;
		/** Items that make it unnecessary, such as an antifire, or null. */
		List<Integer> unlessItems;
		/** What to say to who does not have it, or null. */
		String text;
	}

	/** Followers of a god leave everyone alone who wears something of that god. */
	static class God
	{
		String name;
		List<Integer> items;
	}

	static class Task
	{
		String name;
		/** Part of the task name in lower case. */
		String match;
		int level;
		/** Combat level from which a master gives this task. */
		int combat;
		/** Other levels it takes to get there, or null. */
		Map<String, Integer> skills;
		/** Quest without which no master gives it, or null, and whether a part of it is enough. */
		String quest;
		boolean started;
		String verdict;
		String why;
		/** True when multi-target spells are the fast way. */
		boolean barrage;
	}

	static class Gear
	{
		String name;
		List<Integer> items;
	}

	static class Goal
	{
		String id;
		String name;
		/** What drops, when that is only a part of the item. */
		String drop;
		int icon;
		String source;
		List<Part> parts;
		/** True when the parts have to be collected one after another. */
		boolean inOrder;
		/** True when it always drops after a number of kills. */
		boolean guaranteed;
		/** Unlocks that are not items; every varbit has to be 1. */
		List<Integer> varbits;
		/** Combat Achievement tier that gives it, 1 for easy; 0 when it does not come from there. */
		int tier;
		/** Unlock that is better and makes this goal pointless, 0 when there is none. */
		int better;
		/** Is 1 once the player had it, even when he threw it away; 0 when nothing says so. */
		int proof;
		/** The boat this goal is about, such as SKIFF, or 0. */
		int boat;
		/** 1 for the first unlocks up to 5 for the end, or 0 for what only helps with one skill. */
		int phase;
		/** Coins it costs, 0 when that is nothing. */
		int coins;
		/** Slayer points it costs, until the varbit says it was bought; 0 when it is not for points. */
		int points;
		int bought;
		/** True when some of the items are better ones that make this goal pointless; only the icon is the goal itself. */
		boolean exact;
		/** Skill this helps to train; it is worth less when there is less left to train. Null for everything else. */
		String training;
		int value;
		/** Time for goals without drop rates, and extra time on top for those with. */
		double hours;
		Map<String, Integer> skills;
		/** Sensible levels for goals without a source; not needed to try. */
		Map<String, Integer> adviceSkills;
		/** Levels to wear or wield it. */
		Map<String, Integer> wear;
		/** Levels from which something better takes its place, or null when nothing does. */
		Map<String, Integer> outgrown;
		/** Combat level that is needed, 0 when it does not matter. */
		int combat;
		/** Combat level from which its fights are doable, 0 when there are none. */
		int adviceCombat;
		/** Levels that have to add up to something, or null. */
		Sum sum;
		int questPoints;
		List<String> quests;
		/** How many parts of Recipe for Disaster have to be done, whichever those are. */
		int dishes;
		/** Quests that only have to be started. */
		List<String> started;
		List<String> needs;
		List<Step> steps;
		/** For goals without a source, or null when there is nothing to die from. */
		Death death;
		/** The kinds of account it is for, or null for all of them. */
		List<Account> accounts;
		/** How much more or less it is worth without a bank, 0 when that makes no difference. */
		double ultimate;
		/** Only for an achievement diary. */
		Diary diary;
		/** Only for goals without a source. */
		String mode;
		String where;
		String why;
		String tip;
		List<Integer> map;
		/** Page on the wiki, null when it is named after the goal. */
		String wiki;
	}

	/** Skills that need a number of levels together, unless one of them is 99. */
	static class Sum
	{
		List<String> skills;
		int level;

		int have(PlayerState state)
		{
			return skills.stream().mapToInt(state::level).sum();
		}

		/** The levels still to train to, where the lowest skill goes first because that is the fastest. Empty when there are enough. */
		Map<String, Integer> missing(PlayerState state)
		{
			final Map<String, Integer> levels = new LinkedHashMap<>();
			if (skills.stream().anyMatch(skill -> state.level(skill) >= 99))
			{
				return levels;
			}
			for (int left = level - have(state); left > 0; left--)
			{
				final String lowest = Collections.min(skills, Comparator.comparingInt(skill -> levels.getOrDefault(skill, state.level(skill))));
				levels.merge(lowest, state.level(lowest) + 1, (now, first) -> now + 1);
			}
			return levels;
		}
	}

	/** One tier of an achievement diary: tasks to do, and then a reward to collect. */
	static class Diary
	{
		int tasks;
		/** Varbit with the number of tasks done, 0 when every task has its own. */
		int count;
		/** A varbit for every task, with the value from which it is done. */
		Map<Integer, Integer> each;
		/** Varbit that tells that all tasks are done. */
		int complete;
		/** Who gives the reward. */
		String npc;
		/** What has to be killed for it, or null. Reads well after "You fight ". */
		String fights;
		/** Combat level of the hardest of those, or 0. */
		int hardest;
		/** The quest it comes after in the ironman guide of the wiki, or null when it comes after all of them. */
		String after;
	}

	/** A place besides the bank that keeps items, and that only tells what is in there when it is opened. */
	static class Store
	{
		/** Reads well after "in your". */
		String name;
		/** The game's number for what is in there. */
		int container;
		/** The place itself, when it is an item. */
		List<Integer> items;
		/** Levels it takes to have one. */
		Map<String, Integer> skills;
		/** Ids of goals that players keep in there. */
		List<String> goals;
		/** The kinds of account that keep things in there for long, or null for all of them. */
		List<Account> accounts;

		boolean isFor(PlayerState state)
		{
			return accounts == null || accounts.contains(state.account);
		}
	}

	/** Owned when any of its item ids is owned. */
	static class Part
	{
		List<Integer> items;
		/** Average number of completions for one, 0 when unknown. */
		double rate;
	}

	/** Something to collect first; the first missing one is what the player is sent to. */
	static class Step
	{
		String name;
		List<Integer> items;
		String where;
		double hours;
		/** Place on the map, or null when that is the same as for the goal. */
		List<Integer> map;
	}

	/** What an item does besides its bonuses. */
	static class Effect
	{
		/** Pattern for the whole item name in lower case. */
		String match;
		String passive;
		String special;
		/** Numbers behind the special attack, or null when it cannot be compared. */
		Use use;
	}

	static class Use
	{
		int energy;
		/** One of BOLT, BURNING, CLAWS, DARKBOW, FANG, INSTANT, RALOS, SNAPSHOT, SURE, SWEEP or AYAK, or null for a plain hit. */
		String kind;
		/** Multipliers, 0 when unchanged. */
		double accuracy;
		double damage;
		/** Average damage added on a hit. */
		double extra;
		int hits;
		/** Style of defence it rolls against, when that differs from the attack. */
		String against;
		/** Share of the current Defence taken away on a hit. */
		double drain;
		/** Share of the starting Defence taken away on a hit. */
		double drainBase;
		double drainDemon;
		boolean drainByDamage;
		boolean demonOnly;
	}

	/** Items that are worth more together. */
	static class Combo
	{
		/** Patterns for item names in lower case. */
		List<String> items;
		/** What to call each of them. */
		List<String> names;
		String text;
		/** MELEE, RANGED or MAGIC, or null when it does not matter. */
		String style;
		/** True when it is only of use with a special attack. */
		boolean special;
	}

	static class SkillPlan
	{
		String skill;
		List<Method> methods;
		List<Milestone> milestones;
		/** Things that still give XP when you finish them, or null. */
		List<HalfMade> halfMade;
	}

	/** Something the player may have that only needs one more step, such as arrow shafts. */
	static class HalfMade
	{
		String name;
		List<Integer> items;
		/** What it becomes. */
		int product;
		/** XP for finishing one, and about how much that gives per hour. */
		double xp;
		int xph;
		int level;
		String quest;
		/** What to do with them, for example "Put feathers on". */
		String how;
		List<Material> materials;
	}

	/** Part of what it takes to make a material. An item id that is in the list more than once is worth that many. */
	static class Ingredient
	{
		List<Integer> items;
		double amount;
	}

	/** Items that need an achievement diary to wield, which a varbit tells. */
	static class WearDiary
	{
		String match;
		int varbit;
		String name;
	}

	static class Master
	{
		/** The number the game uses for this master. */
		int id;
		String name;
		/** Who takes over after a quest, or null. */
		String laterName;
		String laterQuest;
		String where;
		int points;
		/** More points after an elite diary, which this varbit tells. */
		int elitePoints;
		int eliteVarbit;
		/** The first tasks in a row that give no points. */
		int noPoints;
		int combat;
		int slayer;
		String quest;
		/** Points to block a task. */
		int block;
		/** True when tasks have to be done in one given place. */
		boolean places;
		boolean wilderness;
		/** True when this is never the best choice for points. */
		boolean aside;
		/** True when a part of the quest is enough. */
		boolean partly;
		/** Points to skip a task, or 0 for the normal price. */
		int skip;
		/** How it works here, for a master with rules of its own, or null. */
		String about;
		/** What more tasks with this master give, by the number of tasks, or null. */
		TreeMap<Integer, String> unlocks;
		/** Combat level from which this is worth advising. */
		int sensible;
		String note;
		List<Integer> map;
	}

	static class Method
	{
		int level;
		/** Last level at which this still makes sense, or 0. */
		int until;
		String name;
		int xph;
		/** Item that makes this faster, and the XP per hour with it; null and 0 when there is none. */
		List<Integer> tool;
		int toolXph;
		/** Page of the wiki with this rate, or null when it is our own estimate. */
		String wiki;
		String mode;
		String quest;
		/** More quests it takes, and how many of them are enough; 0 for all of them. */
		List<String> quests;
		int enough;
		/** Id of the goal that has to be reached first, or null. */
		String unlock;
		Map<String, Integer> skills;
		/** Coins an hour of this takes, by the last level for which that counts; null when it is free. */
		TreeMap<Integer, Integer> fee;
		/** Xp for one action, 0 when it varies too much to count materials. */
		double xp;
		/** Id of the minigame, or null. */
		String source;
		/** What one action is called, for example "golems". */
		String unit;
		/** True when xph already counts gathering. */
		boolean allIn;
		/** True for short runs that are the usual way to train this skill, such as tree runs. */
		boolean main;
		List<Material> materials;
		List<Integer> map;

		/** The quests that are still in the way. */
		List<String> missing(Set<String> finished)
		{
			final List<String> missing = new ArrayList<>();
			if (quest != null && !finished.contains(quest))
			{
				missing.add(quest);
			}
			if (quests != null)
			{
				final int done = (int) quests.stream().filter(finished::contains).count();
				quests.stream().filter(other -> !finished.contains(other)).limit(Math.max(0, (enough == 0 ? quests.size() : enough) - done)).forEach(missing::add);
			}
			return missing;
		}
	}

	static class Material
	{
		String name;
		List<Integer> items;
		double amount;
		/** How to get it, and about how many per hour; 0 when it comes from runs or shops. */
		String where;
		/** The same without what an ultimate ironman cannot do, or null when he can do all of it. */
		String whereUltimate;
		int perHour;
		/** Skill and level it takes to gather this yourself, or null and 0 when there is none or another way to get it. */
		String skill;
		int level;
		/** What to make one from, and how, when the player already has that; null when there is nothing. */
		List<Ingredient> from;
		String how;
		/** About how many he makes per hour that way; 0 when it takes no time worth counting. */
		int makePerHour;
		/** Coins to have one made at the sawmill, whoever gathers it; 0 when that is not how it is made. */
		int fee;
		/** Coins for one in a shop, and who sells it; 0 when it cannot be bought. */
		int price;
		String shop;
		List<Integer> map;
	}

	static class Milestone
	{
		int level;
		String text;
		/** What it is worth to train for, or 0 when it is only good to know. */
		int value;
	}
}
