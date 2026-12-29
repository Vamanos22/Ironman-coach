package com.ironmancoach;

/** What kind of account the player has, in the order of the numbers the game uses. */
enum Account
{
	NORMAL,
	IRONMAN,
	ULTIMATE,
	HARDCORE,
	GROUP,
	HARDCORE_GROUP,
	UNRANKED_GROUP;

	static Account of(int number)
	{
		return number >= 0 && number < values().length ? values()[number] : IRONMAN;
	}

	boolean isHardcore()
	{
		return this == HARDCORE || this == HARDCORE_GROUP;
	}

	/** True when dying costs something that never comes back. A group also loses a life where a death is safe for others. */
	boolean risks(boolean safe)
	{
		return this == HARDCORE_GROUP || this == HARDCORE && !safe;
	}

	/** What a death costs a hardcore. */
	String price()
	{
		return this == HARDCORE_GROUP ? "costs your group a life" : "costs you your hardcore status";
	}
}
