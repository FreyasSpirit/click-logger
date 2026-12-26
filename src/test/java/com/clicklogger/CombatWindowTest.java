package com.clicklogger;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import net.runelite.api.HitsplatID;
import org.junit.Test;

public class CombatWindowTest
{
	@Test
	public void notInCombatBeforeAnyHitsplat()
	{
		assertFalse(new CombatWindow().inCombat(100, 50, false));
	}

	@Test
	public void windowCarriesThenEnds()
	{
		CombatWindow combatWindow = new CombatWindow();
		combatWindow.onHitsplat(1000);
		assertTrue(combatWindow.inCombat(1000, 50, false));
		// eating or walking mid-fight, no new hitsplat
		assertTrue(combatWindow.inCombat(1030, 50, false));
		assertTrue(combatWindow.inCombat(1050, 50, false));
		assertFalse(combatWindow.inCombat(1051, 50, false));
	}

	@Test
	public void newHitsplatExtendsWindow()
	{
		CombatWindow combatWindow = new CombatWindow();
		combatWindow.onHitsplat(1000);
		combatWindow.onHitsplat(1040);
		assertTrue(combatWindow.inCombat(1090, 50, false));
	}

	@Test
	public void interactingWithAttackableNpcIsCombat()
	{
		assertTrue(new CombatWindow().inCombat(5, 50, true));
	}

	@Test
	public void tickCounterGoingBackwardsIsNotCombat()
	{
		CombatWindow combatWindow = new CombatWindow();
		combatWindow.onHitsplat(5000);
		assertFalse(combatWindow.inCombat(10, 50, false));
	}

	@Test
	public void damageOverTimeOnUsDoesNotCount()
	{
		assertFalse(CombatWindow.countsForCombat(HitsplatID.VENOM, false, true));
		assertFalse(CombatWindow.countsForCombat(HitsplatID.POISON, false, true));
		assertFalse(CombatWindow.countsForCombat(HitsplatID.DISEASE, false, true));
		assertFalse(CombatWindow.countsForCombat(HitsplatID.HEAL, false, true));
		assertTrue(CombatWindow.countsForCombat(HitsplatID.DAMAGE_OTHER, false, true));
		assertTrue(CombatWindow.countsForCombat(HitsplatID.BLOCK_OTHER, false, true));
		assertTrue(CombatWindow.countsForCombat(HitsplatID.DAMAGE_ME, true, false));
		// Someone else's hitsplat on someone else
		assertFalse(CombatWindow.countsForCombat(HitsplatID.DAMAGE_OTHER, false, false));
	}

	@Test
	public void resetEndsCombat()
	{
		CombatWindow combatWindow = new CombatWindow();
		combatWindow.onHitsplat(10);
		combatWindow.reset();
		assertFalse(combatWindow.inCombat(11, 50, false));
	}
}
