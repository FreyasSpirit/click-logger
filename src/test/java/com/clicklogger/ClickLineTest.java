package com.clicklogger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.google.common.collect.ImmutableSet;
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
		assertEquals("player", redactTarget(MenuAction.PLAYER_SECOND_OPTION, "Zezima (level-126)", false, -1));
		assertEquals("player", redactTarget(MenuAction.WALK, "Zezima (level-126)", false, -1));
		assertEquals("player", redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.FRIENDS));
		assertEquals("player", redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.CHATBOX));
		assertEquals("player", redactTarget(MenuAction.CC_OP, "Zezima", true, -1));
		assertEquals("Ice Barrage -> player",
			redactTarget(MenuAction.WIDGET_TARGET_ON_PLAYER, "Ice Barrage -> Zezima (level-126)", false, -1));
	}

	@Test
	public void unlistedInterfacesAreRedacted()
	{
		// Interfaces that list player names but were never on a denylist
		assertEquals("player", redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.TOB_PARTYLIST));
		assertEquals("player", redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.TOA_PARTYDETAILS));
		assertEquals("player", redactTarget(MenuAction.CC_OP, "Zezima", false, InterfaceID.POH_BOARD));
		// An interface id the plugin has never heard of, e.g. one Jagex adds later
		assertEquals("player", redactTarget(MenuAction.CC_OP, "Zezima", false, 99999));
		// Options there are redacted too
		assertEquals("player", redactOption(MenuAction.CC_OP, "Enter Zezima's house", InterfaceID.POH_BOARD));
		assertEquals("player", redactOption(MenuAction.CC_OP, "Kick", 99999));
	}

	@Test
	public void pluginAndWorldEntityEntriesAreRedacted()
	{
		assertEquals("player", redactTarget(MenuAction.RUNELITE, "Zezima", false, -1));
		assertEquals("player", redactOption(MenuAction.RUNELITE, "Lookup Zezima", -1));
		assertEquals("player", redactTarget(MenuAction.RUNELITE_PLAYER, "Zezima", false, -1));
		assertEquals("player", redactOption(MenuAction.RUNELITE_PLAYER, "Lookup", -1));
		assertEquals("player", redactTarget(MenuAction.EXAMINE_WORLD_ENTITY, "Zezima's Boat", false, -1));
		assertEquals("player", redactTarget(null, "Zezima", false, -1));
		// A plugin's own "a -> b" text is not trusted to keep its left side
		assertEquals("player", redactTarget(MenuAction.RUNELITE, "Zezima -> Goblin", false, -1));
	}

	@Test
	public void pluginEntriesInSafeInterfacesAreRedacted()
	{
		// A plugin's own entry in the bank: its text is not the game's, so it is not trusted
		assertEquals("player", redactTarget(MenuAction.RUNELITE_WIDGET, "Zezima", false, InterfaceID.BANKMAIN));
		assertEquals("player", redactOption(MenuAction.RUNELITE_WIDGET, "Tag", InterfaceID.BANKMAIN));
		// The game's own entry in the same interface is kept
		assertEquals("Withdraw-1", redactOption(MenuAction.CC_OP, "Withdraw-1", InterfaceID.BANKMAIN));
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
		assertEquals("Attack", redactOption(MenuAction.PLAYER_SECOND_OPTION, "Attack", -1));
		assertEquals("Walk here", redactOption(MenuAction.WALK, "Walk here", -1));
		assertEquals("Cast", redactOption(MenuAction.WIDGET_TARGET_ON_PLAYER, "Cast", -1));
	}

	@Test
	public void steeringKeepsItsVerbButNeverATarget()
	{
		assertEquals("Set heading", redactOption(MenuAction.SET_HEADING, "Set heading", -1));
		assertEquals("", redactTarget(MenuAction.SET_HEADING, "", false, -1));
		assertEquals("player", redactTarget(MenuAction.SET_HEADING, "Zezima's Boat", false, -1));
	}

	@Test
	public void seedVaultTextIsKept()
	{
		assertEquals("Withdraw-1", redactOption(MenuAction.CC_OP, "Withdraw-1", InterfaceID.SEED_VAULT));
		assertEquals("Snapdragon seed", redactTarget(MenuAction.CC_OP, "Snapdragon seed", false, InterfaceID.SEED_VAULT));
		assertEquals("Snapdragon seed",
			redactTarget(MenuAction.CC_OP, "Snapdragon seed", false, InterfaceID.SEED_VAULT_DEPOSIT));
	}

	@Test
	public void nonPlayerTargetsAreKept()
	{
		assertEquals("Goblin (level-2)", redactTarget(MenuAction.NPC_SECOND_OPTION, "Goblin (level-2)", false, -1));
		assertEquals("Oak tree", redactTarget(MenuAction.GAME_OBJECT_FIRST_OPTION, "Oak tree", false, -1));
		assertEquals("Bones", redactTarget(MenuAction.GROUND_ITEM_THIRD_OPTION, "Bones", false, -1));
		assertEquals("Ice Barrage -> Goblin (level-2)",
			redactTarget(MenuAction.WIDGET_TARGET_ON_NPC, "Ice Barrage -> Goblin (level-2)", false, -1));
		assertEquals("Shark", redactTarget(MenuAction.CC_OP, "Shark", false, InterfaceID.INVENTORY));
		assertEquals("Piety", redactTarget(MenuAction.CC_OP, "Piety", false, InterfaceID.PRAYERBOOK));
		assertEquals("Ice Barrage", redactTarget(MenuAction.WIDGET_TARGET, "Ice Barrage", false, InterfaceID.MAGIC_SPELLBOOK));
		assertEquals("Eat", redactOption(MenuAction.CC_OP, "Eat", InterfaceID.INVENTORY));
		assertEquals("Chop down", redactOption(MenuAction.GAME_OBJECT_FIRST_OPTION, "Chop down", -1));
		assertEquals("", redactTarget(MenuAction.WALK, "", false, -1));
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
	public void rewrittenOptionsAreRedacted()
	{
		GameText squirrel = new GameText(ImmutableSet.of("Pick-up"), ImmutableSet.of("Giant Squirrel"));
		// The Pet Info plugin adds the owner's name to the game's own Examine option
		assertEquals("player", ClickLine.redactOption(MenuAction.EXAMINE_NPC, "Examine Zezima's", -1, squirrel));
		assertEquals("Examine", ClickLine.redactOption(MenuAction.EXAMINE_NPC, "Examine", -1, squirrel));
		assertEquals("Pick-up", ClickLine.redactOption(MenuAction.NPC_FIRST_OPTION, "Pick-up", -1, squirrel));
		assertEquals("player", ClickLine.redactOption(MenuAction.PLAYER_THIRD_OPTION, "Follow Zezima", -1, GameText.NONE));
		assertEquals("player", ClickLine.redactOption(MenuAction.WALK, "Walk to Zezima", -1, GameText.NONE));
		assertEquals("player",
			ClickLine.redactOption(MenuAction.CC_OP, "Eat for Zezima", InterfaceID.INVENTORY, squirrel));
	}

	@Test
	public void bankAmountsAreKeptButNothingElseAfterThem()
	{
		assertEquals("Withdraw-1", bankOption("Withdraw-1"));
		assertEquals("Withdraw-10000", bankOption("Withdraw-10000"));
		assertEquals("Withdraw-All-but-1", bankOption("Withdraw-All-but-1"));
		assertEquals("Deposit-X", bankOption("Deposit-X"));
		assertEquals("Buy 50", bankOption("Buy 50"));
		assertEquals("player", bankOption("Buy Zezima"));
		assertEquals("player", bankOption("Withdraw-Zezima"));
		assertEquals("player", bankOption("Withdraw-1 for Zezima"));
	}

	private static String bankOption(String option)
	{
		return ClickLine.redactOption(MenuAction.CC_OP, option, InterfaceID.BANKMAIN, GameText.NONE);
	}

	@Test
	public void rewrittenTargetsAreRedacted()
	{
		GameText goblin = new GameText(ImmutableSet.of(), ImmutableSet.of("Goblin"));
		GameText barrage = new GameText(ImmutableSet.of(), ImmutableSet.of("Ice Barrage"));
		assertEquals("Goblin (level-2)", target(MenuAction.NPC_SECOND_OPTION, "Goblin (level-2)", goblin, barrage));
		assertEquals("player", target(MenuAction.NPC_SECOND_OPTION, "Goblin (Zezima)", goblin, barrage));
		assertEquals("player", target(MenuAction.NPC_SECOND_OPTION, "Zezima's Goblin", goblin, barrage));
		assertEquals("player", target(MenuAction.NPC_SECOND_OPTION, "Goblin", GameText.NONE, barrage));
		assertEquals("Ice Barrage -> player",
			target(MenuAction.WIDGET_TARGET_ON_NPC, "Ice Barrage -> Zezima's Goblin", goblin, barrage));
		assertEquals("player -> Goblin",
			target(MenuAction.WIDGET_TARGET_ON_NPC, "Zezima's Barrage -> Goblin", goblin, barrage));
	}

	@Test
	public void namesMayBeFollowedByLevelOrQuantityOnly()
	{
		GameText scales = new GameText(ImmutableSet.of(), ImmutableSet.of("Zulrah's scales"));
		assertTrue(scales.hasName("Zulrah's scales"));
		assertTrue(scales.hasName("Zulrah's scales (216)"));
		assertTrue(scales.hasName("Zulrah's scales (1,216) x 3"));
		assertTrue(scales.hasName("Zulrah's scales  (level-725)"));
		assertFalse(scales.hasName("Zulrah's scales (216) Zezima"));
		assertFalse(scales.hasName("Zulrah"));
		assertFalse(GameText.NONE.hasName(""));
	}

	private static String target(MenuAction type, String target, GameText clicked, GameText selection)
	{
		return ClickLine.redactTarget(type, target, false, -1, clicked, selection);
	}

	/** Redacts a target that matches the game's own text, so the result depends only on where it came from. */
	private static String redactTarget(MenuAction type, String target, boolean entryIsPlayer, int interfaceId)
	{
		GameText matching = new GameText(ImmutableSet.of(), ImmutableSet.copyOf(target.split(" -> ")));
		return ClickLine.redactTarget(type, target, entryIsPlayer, interfaceId, matching, matching);
	}

	/** Redacts an option that matches the game's own text, so the result depends only on where it came from. */
	private static String redactOption(MenuAction type, String option, int interfaceId)
	{
		return ClickLine.redactOption(type, option, interfaceId,
			new GameText(ImmutableSet.of(option), ImmutableSet.of()));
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
