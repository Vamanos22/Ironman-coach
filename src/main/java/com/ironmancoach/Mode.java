package com.ironmancoach;

enum Mode
{
	ALL("Everything"),
	ACTIVE("Active"),
	AFK("AFK"),
	QUICK("Quick (< 15 min)");

	private final String label;

	Mode(String label)
	{
		this.label = label;
	}

	boolean accepts(String mode)
	{
		// Short runs are a break from the main activity, so they only show when asked for.
		return this == ALL ? !QUICK.name().equals(mode) : name().equals(mode);
	}

	@Override
	public String toString()
	{
		return label;
	}
}
