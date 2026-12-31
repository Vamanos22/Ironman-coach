package com.ironmancoach;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Notification;

@ConfigGroup(IronmanCoachConfig.GROUP)
public interface IronmanCoachConfig extends Config
{
	String GROUP = "ironman-coach";

	@ConfigItem(
		keyName = "herbNotification",
		name = "Herb run notification",
		description = "Notifies you when all your herbs are fully grown",
		position = 1
	)
	default Notification herbNotification()
	{
		return Notification.ON;
	}

	@ConfigItem(
		keyName = "birdhouseNotification",
		name = "Birdhouse notification",
		description = "Notifies you when all your birdhouses are full",
		position = 2
	)
	default Notification birdhouseNotification()
	{
		return Notification.ON;
	}

	@ConfigItem(
		keyName = "forgottenNotification",
		name = "Forgotten items notification",
		description = "Notifies you when you close your bank without everything for the place you chose with Show in bank",
		position = 3
	)
	default Notification forgottenNotification()
	{
		return Notification.ON;
	}

	@ConfigItem(
		keyName = "food",
		name = "Food to bring",
		description = "What the Gear tab puts in your inventory first. The next best food fills the rest when you do not have enough of it",
		position = 4
	)
	default Food food()
	{
		return Food.BEST;
	}
}
