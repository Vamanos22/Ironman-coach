package com.ironmancoach;

/** A Combat Achievement, as the game describes it. */
class Achievement
{
	static final String[] TIERS = {"Easy", "Medium", "Hard", "Elite", "Master", "Grandmaster"};

	int id;
	/** Boss or monster in lower case, without "the". */
	String monster;
	String name;
	String description;
	/** 0 for easy up to 5 for grandmaster. */
	int tier;

	static String monsterKey(String name)
	{
		final String key = name.toLowerCase();
		return key.startsWith("the ") ? key.substring(4) : key;
	}

	/** True for this monster and its other modes, such as "tombs of amascut: expert mode". */
	boolean isFor(String wanted)
	{
		return monster.equals(wanted) || monster.startsWith(wanted + ":");
	}
}
