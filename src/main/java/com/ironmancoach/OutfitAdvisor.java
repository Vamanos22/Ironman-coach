package com.ironmancoach;

import java.util.ArrayList;
import java.util.List;

/** Chooses what to wear for a minigame from a fixed list, instead of by damage. */
class OutfitAdvisor
{
	final GearAdvisor.Setup setup = new GearAdvisor.Setup();
	/** Parts of the outfit the player has nothing for. */
	final List<String> missing = new ArrayList<>();

	OutfitAdvisor(PlayerState state, CoachData.Source source)
	{
		for (CoachData.Gear part : source.outfit)
		{
			final Equip item = best(state, part);
			if (item == null)
			{
				missing.add(part.name);
			}
			else if (setup.worn[item.slot] == null)
			{
				setup.worn[item.slot] = item;
			}
		}
	}

	/** The first item of the list that the player owns and has the levels for, or null. */
	private static Equip best(PlayerState state, CoachData.Gear part)
	{
		for (int id : part.items)
		{
			for (Equip item : state.gear)
			{
				if (item.id == id && item.wearable(state))
				{
					return item;
				}
			}
		}
		return null;
	}
}
