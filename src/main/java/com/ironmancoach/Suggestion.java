package com.ironmancoach;

import java.util.ArrayList;
import java.util.List;

class Suggestion
{
	enum Type
	{
		ITEM, QUEST, DIARY, SKILL, LOCKED
	}

	Type type;
	/** What it is once it is possible, for something that is locked. */
	Type later;
	/** Key used to hide the suggestion or set it as goal. */
	String key;
	String title;
	String where;
	String why;
	/** Why a quest is in the list, in a few words, otherwise null. */
	String reason;
	/** What a diary takes besides levels and quests, in a few words. Null when its tasks are done, and for anything else. */
	String rest;
	String tip;
	/** What an ironman still has to get for a quest, and how. */
	final List<String> bring = new ArrayList<>();
	String wiki;
	/** Item id for items, otherwise -1. */
	int icon = -1;
	/** Skill enum name for skills, otherwise null. */
	String skill;
	/** The level the card is for, 0 when it is not a skill. */
	int level;
	/** Hard requirements that are not met. */
	final List<String> missing = new ArrayList<>();
	/** Recommended stats and items that are not met. */
	final List<String> advised = new ArrayList<>();
	/** True when requirements were looked at. */
	boolean checked;
	/** Materials to gather, for skills. */
	final List<String> materials = new ArrayList<>();
	/** Where to get the materials that are missing. */
	final List<String> gathering = new ArrayList<>();
	/** The same two for the card itself: the materials with their numbers, and what it takes in coins. */
	final List<Training.Stuff> stuff = new ArrayList<>();
	final List<String> coins = new ArrayList<>();
	/** What would be faster once something else is done, for skills. */
	final List<String> faster = new ArrayList<>();
	/** How far the player is, such as "23,127 XP to go" or "2 of 6", otherwise null. */
	String left;
	/** The same from 0 to 1, or -1 when there is nothing to count. */
	double part = -1;
	/** Source id the goal comes from, or null. */
	String source;
	/** Other goals that come from the same place. */
	final List<String> also = new ArrayList<>();
	/** What the player gets at the same time, otherwise null. */
	String together;
	/** The level of the skill that comes along after an item for which the materials count, otherwise 0. */
	int after;
	/** How much of the price the player has saved up, otherwise null. */
	String saved;
	/** What it takes in coins, otherwise null. */
	String costs;
	/** How to get the coins the player does not have, or null when he has enough. */
	String earn;
	/** Kill count and expected kills, otherwise null. */
	String kills;
	/** True when it takes the player into the Wilderness. */
	boolean wild;
	/** What dying here costs a hardcore, otherwise null. */
	String risk;
	/** True when that is nothing. */
	boolean safe;
	/** What to wait for before this can be done, otherwise null. */
	String waiting;
	/** World map x and y, or null. */
	List<Integer> map;
	double hours;
	/** True when the time comes from the player's own pace. */
	boolean ownPace;
	/** True when the time is longer than usual because of the gear the player has. */
	boolean gearPace;
	/** True when the time comes from a pace on the wiki; without this and the own pace it is an estimate. */
	boolean wikiPace;
	double score;
	/** The part of the score that is only there because it is a step towards a goal of the player. */
	double first;
}
