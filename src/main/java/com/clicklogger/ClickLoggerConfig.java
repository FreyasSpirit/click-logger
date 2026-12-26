package com.clicklogger;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(ClickLoggerConfig.GROUP)
public interface ClickLoggerConfig extends Config
{
	String GROUP = "clicklogger";

	@ConfigItem(
		keyName = "logCombatClicks",
		name = "Log combat clicks",
		description = "Log clicks in combat",
		position = 0
	)
	default boolean logCombatClicks()
	{
		return true;
	}

	@ConfigItem(
		keyName = "logNonCombatClicks",
		name = "Log non-combat clicks",
		description = "Also log clicks outside combat (skilling, banking). Makes larger logs: about 0.6-0.9 MB per hour for tick manipulation.",
		position = 1
	)
	default boolean logNonCombatClicks()
	{
		return true;
	}

	@ConfigItem(
		keyName = "splitNonCombatLog",
		name = "Separate skilling log",
		description = "Write non-combat clicks to a separate skilling log",
		position = 2
	)
	default boolean splitNonCombatLog()
	{
		return true;
	}

	@Range(min = 10, max = 200)
	@Units(Units.TICKS)
	@ConfigItem(
		keyName = "combatWindowTicks",
		name = "Combat window",
		description = "Ticks after the last hitsplat that still count as combat",
		position = 3
	)
	default int combatWindowTicks()
	{
		return 50;
	}
}
