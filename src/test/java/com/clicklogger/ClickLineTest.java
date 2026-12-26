package com.clicklogger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import org.junit.Test;

public class ClickLineTest
{
	private static final String PREFIX = "8505 11-29-2026 10:05:09 Z-0700\t";

	@Test
	public void cleanStripsColourTagsAndTabs()
	{
		assertEquals("Goblin (level-2)", ClickLine.clean("<col=ffff00>Goblin<col=ff00>\u00A0(level-2)"));
		assertEquals("a b", ClickLine.clean("a\tb"));
		assertEquals("", ClickLine.clean(null));
	}

	@Test
	public void attackLineMatchesFormat()
	{
		String line = ClickLine.formatClickLine(PREFIX, "Me", "Attack", "Goblin (level-2)", "NPC_SECOND_OPTION",
			-1, ClickLine.npcField(3029, 12345), true, false);
		assertEquals(PREFIX + "Me\tMENU\tAttack\tGoblin (level-2)\tNPC_SECOND_OPTION\t-1\t3029-12345\tcombat", line);
	}

	@Test
	public void eatLineHasItemIdNoNpcAndConsumedFlag()
	{
		String line = ClickLine.formatClickLine(PREFIX, "Me", "Eat", "Shark", "CC_OP",
			385, ClickLine.NO_NPC, false, true);
		assertEquals(PREFIX + "Me\tMENU\tEat\tShark\tCC_OP\t385\t-\tother\tconsumed", line);
	}

	@Test
	public void playerTargetsAreRedacted()
	{
		assertEquals("player", ClickLine.redactTarget(MenuAction.PLAYER_SECOND_OPTION, "Zezima (level-126)", false, -1));
		assertEquals("player", ClickLine.redactTarget(MenuAction.WALK, "Zezima (level-126)", false, -1));
		assertEquals("player", ClickLine.redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.FRIENDS));
		assertEquals("player", ClickLine.redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.CHATBOX));
		assertEquals("player", ClickLine.redactTarget(MenuAction.CC_OP, "Zezima", true, -1));
		assertEquals("Ice Barrage -> player",
			ClickLine.redactTarget(MenuAction.WIDGET_TARGET_ON_PLAYER, "Ice Barrage -> Zezima (level-126)", false, -1));
	}

	@Test
	public void unlistedInterfacesAreRedacted()
	{
		// Interfaces that list player names but were never on a denylist
		assertEquals("player", ClickLine.redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.TOB_PARTYLIST));
		assertEquals("player", ClickLine.redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.TOA_PARTYDETAILS));
		assertEquals("player", ClickLine.redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.POH_BOARD));
		// An interface id the plugin has never heard of, e.g. one Jagex adds later
		assertEquals("player", ClickLine.redactTarget(MenuAction.CC_OP, "Zezima", false, 99999));
		// Options there are redacted too
		assertEquals("player", ClickLine.redactOption(MenuAction.CC_OP, "Enter Zezima's house", InterfaceID.POH_BOARD));
		assertEquals("player", ClickLine.redactOption(MenuAction.CC_OP, "Kick", 99999));
	}

	@Test
	public void pluginAndWorldEntityEntriesAreRedacted()
	{
		assertEquals("player", ClickLine.redactTarget(MenuAction.RUNELITE, "Zezima", false, -1));
		assertEquals("player", ClickLine.redactOption(MenuAction.RUNELITE, "Lookup Zezima", -1));
		assertEquals("player", ClickLine.redactTarget(MenuAction.RUNELITE_PLAYER, "Zezima", false, -1));
		assertEquals("player", ClickLine.redactOption(MenuAction.RUNELITE_PLAYER, "Lookup", -1));
		assertEquals("player", ClickLine.redactTarget(MenuAction.EXAMINE_WORLD_ENTITY, "Zezima's Boat", false, -1));
		assertEquals("player", ClickLine.redactTarget(null, "Zezima", false, -1));
		// A plugin's own "a -> b" text is not trusted to keep its left side
		assertEquals("player", ClickLine.redactTarget(MenuAction.RUNELITE, "Zezima -> Goblin", false, -1));
	}

	@Test
	public void pluginEntriesInSafeInterfacesAreRedacted()
	{
		// A plugin's own entry in the bank: its text is not the game's, so it is not trusted
		assertEquals("player", ClickLine.redactTarget(MenuAction.RUNELITE_WIDGET, "Zezima", false, InterfaceID.BANKMAIN));
		assertEquals("player", ClickLine.redactOption(MenuAction.RUNELITE_WIDGET, "Tag", InterfaceID.BANKMAIN));
		// The game's own entry in the same interface is kept
		assertEquals("Withdraw-1", ClickLine.redactOption(MenuAction.CC_OP, "Withdraw-1", InterfaceID.BANKMAIN));
	}

	@Test
	public void overlayAndInfoboxMenusAreClientOnly()
	{
		assertTrue(ClickLine.isClientUiClick(MenuAction.RUNELITE_OVERLAY));
		assertTrue(ClickLine.isClientUiClick(MenuAction.RUNELITE_OVERLAY_CONFIG));
		assertTrue(ClickLine.isClientUiClick(MenuAction.RUNELITE_INFOBOX));
		assertFalse(ClickLine.isClientUiClick(MenuAction.RUNELITE));
		assertFalse(ClickLine.isClientUiClick(MenuAction.CC_OP));
		assertFalse(ClickLine.isClientUiClick(null));
	}

	@Test
	public void gamePlayerActionsKeepTheirVerb()
	{
		assertEquals("Attack", ClickLine.redactOption(MenuAction.PLAYER_SECOND_OPTION, "Attack", -1));
		assertEquals("Walk here", ClickLine.redactOption(MenuAction.WALK, "Walk here", -1));
		assertEquals("Cast", ClickLine.redactOption(MenuAction.WIDGET_TARGET_ON_PLAYER, "Cast", -1));
	}

	@Test
	public void steeringKeepsItsVerbButNeverATarget()
	{
		assertEquals("Set heading", ClickLine.redactOption(MenuAction.SET_HEADING, "Set heading", -1));
		assertEquals("", ClickLine.redactTarget(MenuAction.SET_HEADING, "", false, -1));
		assertEquals("player", ClickLine.redactTarget(MenuAction.SET_HEADING, "Zezima's Boat", false, -1));
	}

	@Test
	public void seedVaultTextIsKept()
	{
		assertEquals("Withdraw-1", ClickLine.redactOption(MenuAction.CC_OP, "Withdraw-1", InterfaceID.SEED_VAULT));
		assertEquals("Snapdragon seed", ClickLine.redactTarget(MenuAction.CC_OP, "Snapdragon seed", false, InterfaceID.SEED_VAULT));
		assertEquals("Snapdragon seed",
			ClickLine.redactTarget(MenuAction.CC_OP, "Snapdragon seed", false, InterfaceID.SEED_VAULT_DEPOSIT));
	}

	@Test
	public void nonPlayerTargetsAreKept()
	{
		assertEquals("Goblin (level-2)", ClickLine.redactTarget(MenuAction.NPC_SECOND_OPTION, "Goblin (level-2)", false, -1));
		assertEquals("Oak tree", ClickLine.redactTarget(MenuAction.GAME_OBJECT_FIRST_OPTION, "Oak tree", false, -1));
		assertEquals("Bones", ClickLine.redactTarget(MenuAction.GROUND_ITEM_THIRD_OPTION, "Bones", false, -1));
		assertEquals("Ice Barrage -> Goblin (level-2)",
			ClickLine.redactTarget(MenuAction.WIDGET_TARGET_ON_NPC, "Ice Barrage -> Goblin (level-2)", false, -1));
		assertEquals("Shark", ClickLine.redactTarget(MenuAction.CC_OP, "Shark", false, InterfaceID.INVENTORY));
		assertEquals("Piety", ClickLine.redactTarget(MenuAction.CC_OP, "Piety", false, InterfaceID.PRAYERBOOK));
		assertEquals("Ice Barrage", ClickLine.redactTarget(MenuAction.WIDGET_TARGET, "Ice Barrage", false, InterfaceID.MAGIC_SPELLBOOK));
		assertEquals("Eat", ClickLine.redactOption(MenuAction.CC_OP, "Eat", InterfaceID.INVENTORY));
		assertEquals("Chop down", ClickLine.redactOption(MenuAction.GAME_OBJECT_FIRST_OPTION, "Chop down", -1));
		assertEquals("", ClickLine.redactTarget(MenuAction.WALK, "", false, -1));
	}

	@Test
	public void bankPinInterfacesDetected()
	{
		assertTrue(ClickLine.isBankPinInterface(InterfaceID.BANKPIN_KEYPAD));
		assertTrue(ClickLine.isBankPinInterface(InterfaceID.BANKPIN_SETTINGS));
		assertFalse(ClickLine.isBankPinInterface(InterfaceID.INVENTORY));
		assertFalse(ClickLine.isBankPinInterface(-1));
	}

	@Test
	public void folderNameIsSafe()
	{
		assertEquals("Iron Me_1", ClickLoggerPlugin.folderName("Iron Me_1"));
		assertEquals("a_b", ClickLoggerPlugin.folderName("a/b"));
		assertEquals("unknown", ClickLoggerPlugin.folderName("  "));
		// Windows device names are refused by Filepath
		assertEquals("Con_", ClickLoggerPlugin.folderName("Con"));
		assertEquals("aux_", ClickLoggerPlugin.folderName("aux"));
		assertEquals("COM1_", ClickLoggerPlugin.folderName("COM1"));
		assertEquals("Connor", ClickLoggerPlugin.folderName("Connor"));
	}

	@Test
	public void groundItemClicksUseTheIdentifierAsItemId()
	{
		assertEquals(526, ClickLine.itemId(MenuAction.GROUND_ITEM_THIRD_OPTION, -1, 526, ClickLine.NO_INTERFACE));
		assertEquals(385, ClickLine.itemId(MenuAction.CC_OP, 385, 9, InterfaceID.INVENTORY));
		// An NPC's identifier is its index, not an item
		assertEquals(-1, ClickLine.itemId(MenuAction.NPC_SECOND_OPTION, -1, 12345, ClickLine.NO_INTERFACE));
		assertEquals(-1, ClickLine.itemId(null, -1, 5, ClickLine.NO_INTERFACE));
	}

	@Test
	public void itemZeroCountsOnlyOnWidgets()
	{
		// The client reports item id 0 for these, though they are not on an item
		assertEquals(-1, ClickLine.itemId(MenuAction.WALK, 0, 0, ClickLine.NO_INTERFACE));
		assertEquals(-1, ClickLine.itemId(MenuAction.CANCEL, 0, 0, ClickLine.NO_INTERFACE));
		assertEquals(-1, ClickLine.itemId(MenuAction.SET_HEADING, 0, 0, ClickLine.NO_INTERFACE));
		// Item 0 itself is still logged
		assertEquals(0, ClickLine.itemId(MenuAction.CC_OP, 0, 1, InterfaceID.INVENTORY));
	}

	@Test
	public void pluginEntriesKeepTheirItemId()
	{
		assertEquals(385, ClickLine.itemId(MenuAction.RUNELITE, 385, 0, ClickLine.NO_INTERFACE));
	}

	@Test
	public void ownNameKeptAsCombatLoggerWritesIt()
	{
		assertEquals("Iron\u00A0Me", ClickLine.lineSafe("Iron\u00A0Me"));
		assertEquals("a b", ClickLine.lineSafe("a\tb"));
	}
}
