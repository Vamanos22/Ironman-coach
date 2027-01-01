package com.ironmancoach;

/** The food that the player wants to bring, for who keeps the best for harder fights. */
public enum Food
{
	BEST("The best I have"), MARLIN("Marlin"), ANGLERFISH("Anglerfish"), DARK_CRAB("Dark crab"), MANTA_RAY("Manta ray"), HALIBUT("Halibut"), SEA_TURTLE("Sea turtle"),
	SHARK("Shark"), KARAMBWAN("Cooked karambwan"), MONKFISH("Monkfish"), SWORDFISH("Swordfish"), LOBSTER("Lobster");

	private final String label;

	Food(String label)
	{
		this.label = label;
	}

	@Override
	public String toString()
	{
		return label;
	}
}
