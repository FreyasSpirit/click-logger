package com.clicklogger;

import net.runelite.api.HitsplatID;

/**
 * Tracks whether the player is in combat: within {@code windowTicks} of the last hitsplat we dealt
 * or took, or currently interacting with an attackable NPC.
 */
final class CombatWindow
{
	private static final int NO_HITSPLAT = Integer.MIN_VALUE;

	private int lastHitsplatTick = NO_HITSPLAT;

	/**
	 * @param hitsplatType the hitsplat's type, from {@link HitsplatID}
	 * @param mine         the hitsplat was dealt by us ({@code Hitsplat.isMine()})
	 * @param onUs         the hitsplat landed on us
	 * @return whether the hitsplat starts or extends the combat window. Poison, venom, disease and heals
	 *         that land on us keep ticking long after a fight, so they don't count.
	 */
	static boolean countsForCombat(int hitsplatType, boolean mine, boolean onUs)
	{
		if (mine)
		{
			return true;
		}
		if (!onUs)
		{
			return false;
		}
		switch (hitsplatType)
		{
			case HitsplatID.POISON:
			case HitsplatID.VENOM:
			case HitsplatID.DISEASE:
			case HitsplatID.DISEASE_BLOCKED:
			case HitsplatID.HEAL:
				return false;
			default:
				return true;
		}
	}

	void onHitsplat(int tick)
	{
		lastHitsplatTick = tick;
	}

	void reset()
	{
		lastHitsplatTick = NO_HITSPLAT;
	}

	boolean inCombat(int tick, int windowTicks, boolean interactingWithAttackableNpc)
	{
		if (interactingWithAttackableNpc)
		{
			return true;
		}
		if (lastHitsplatTick == NO_HITSPLAT)
		{
			return false;
		}
		int since = tick - lastHitsplatTick;
		// A negative gap means the tick counter went backwards (e.g. reset by the client): not in combat
		return since >= 0 && since <= windowTicks;
	}
}
