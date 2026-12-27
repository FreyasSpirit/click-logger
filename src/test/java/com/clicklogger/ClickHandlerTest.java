package com.clicklogger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import net.runelite.api.Client;
import net.runelite.api.EntityOps;
import net.runelite.api.GameState;
import net.runelite.api.Hitsplat;
import net.runelite.api.HitsplatID;
import net.runelite.api.ItemComposition;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.events.CommandExecuted;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Sends events to the plugin and checks what reaches the log writer. ClickLineTest covers the redaction rules
 * themselves; this covers whether the click handler applies them, and when it must write nothing at all.
 */
@RunWith(MockitoJUnitRunner.class)
public class ClickHandlerTest
{
	private static final int TICK = 1000;
	private static final int COMBAT_WINDOW_TICKS = 50;
	private static final int OBJECT_ID = 8143;

	// Positions of the tab-separated fields in a click line
	private static final int OPTION_FIELD = 3;
	private static final int TARGET_FIELD = 4;
	private static final int ITEM_ID_FIELD = 6;
	private static final int NPC_FIELD = 7;
	private static final int COMBAT_FIELD = 8;
	private static final int CONSUMED_FIELD = 9;

	@Mock
	private Client client;

	@Mock(answer = CALLS_REAL_METHODS)
	private ClickLoggerConfig config;

	@Mock
	private Player localPlayer;

	@InjectMocks
	private ClickLoggerPlugin plugin;

	private MockedConstruction<ClickLogWriter> writerConstruction;
	private ClickLogWriter writer;

	@Before
	public void logIn()
	{
		// The real writer would create files in the developer's own .runelite folder
		writerConstruction = mockConstruction(ClickLogWriter.class);
		when(client.getLocalPlayer()).thenReturn(localPlayer);
		when(client.getTickCount()).thenReturn(TICK);
		when(localPlayer.getName()).thenReturn("Me");
		when(config.logNonCombatClicks()).thenReturn(true);

		ItemComposition shark = mock(ItemComposition.class);
		when(shark.getName()).thenReturn("Shark");
		when(client.getItemDefinition(385)).thenReturn(shark);

		plugin.startUp();
		writer = writerConstruction.constructed().get(0);
		setGameState(GameState.LOGGED_IN);
		plugin.onGameTick(new GameTick());
	}

	@After
	public void closeWriterConstruction()
	{
		writerConstruction.close();
	}

	// Bank PIN

	@Test
	public void nothingIsLoggedWhilePinKeypadIsOpen()
	{
		setPinKeypadHidden(false);
		click(inventoryEntry());
		assertNothingWritten();
	}

	@Test
	public void clicksAreLoggedWhenPinKeypadIsHidden()
	{
		setPinKeypadHidden(true);
		click(inventoryEntry());
		assertEquals("Eat", writtenFields()[OPTION_FIELD]);
	}

	@Test
	public void clicksOnPinInterfacesAreNotLogged()
	{
		click(widgetEntry(InterfaceID.BANKPIN_KEYPAD, "Select", "", ClickLine.NO_ITEM));
		click(widgetEntry(InterfaceID.BANKPIN_SETTINGS, "Set a PIN", "", ClickLine.NO_ITEM));
		assertNothingWritten();
	}

	// Logged out

	@Test
	public void nothingIsLoggedAfterLoggingOut()
	{
		setGameState(GameState.LOGIN_SCREEN);
		click(inventoryEntry());
		verify(writer).endSession();
		assertNothingWritten();
	}

	@Test
	public void nothingIsLoggedBetweenLoginAndTheFirstTick()
	{
		setGameState(GameState.LOGIN_SCREEN);
		setGameState(GameState.LOGGED_IN);
		click(inventoryEntry());
		assertNothingWritten();
	}

	@Test
	public void nothingIsLoggedWhileConnectionIsLost()
	{
		setGameState(GameState.CONNECTION_LOST);
		click(inventoryEntry());
		assertNothingWritten();
	}

	// Values passed into redaction

	@Test
	public void entryPointingAtPlayerIsRedacted()
	{
		// An action that is otherwise trusted, so only the entry's player can cause the redaction
		MenuEntry entry = entry(MenuAction.NPC_FIRST_OPTION, "Talk-to", "Zezima");
		Player otherPlayer = mock(Player.class);
		when(entry.getPlayer()).thenReturn(otherPlayer);
		click(entry);
		assertEquals("player", writtenFields()[TARGET_FIELD]);
	}

	@Test
	public void entryWithPlayerActorIsRedacted()
	{
		MenuEntry entry = entry(MenuAction.NPC_FIRST_OPTION, "Talk-to", "Zezima");
		Player otherPlayer = mock(Player.class);
		when(entry.getActor()).thenReturn(otherPlayer);
		click(entry);
		assertEquals("player", writtenFields()[TARGET_FIELD]);
	}

	@Test
	public void unsafeInterfaceIsRedactedButKeepsItemId()
	{
		click(widgetEntry(InterfaceID.FRIENDS, "Message Zezima", "<col=ff9040>Zezima</col>", 385));
		String[] fields = writtenFields();
		assertEquals("player", fields[OPTION_FIELD]);
		assertEquals("player", fields[TARGET_FIELD]);
		assertEquals("385", fields[ITEM_ID_FIELD]);
	}

	@Test
	public void spellOnPlayerKeepsOnlyTheSpell()
	{
		selectWidget(InterfaceID.MAGIC_SPELLBOOK, "<col=00ff00>Ice Barrage</col>");
		click(entry(MenuAction.WIDGET_TARGET_ON_PLAYER, "Cast", "<col=00ff00>Ice Barrage</col> -> Zezima (level-126)"));
		assertEquals("Ice Barrage -> player", writtenFields()[TARGET_FIELD]);
	}

	@Test
	public void selectionFromUnsafeInterfaceIsRedacted()
	{
		selectWidget(InterfaceID.FRIENDS, "Zezima");
		click(entry(MenuAction.WIDGET_TARGET_ON_PLAYER, "Use", "Zezima -> Zezima"));
		assertEquals("player -> player", writtenFields()[TARGET_FIELD]);
	}

	@Test
	public void petOwnerAddedToExamineIsRedacted()
	{
		// What the Pet Info plugin does to the game's own entry
		NPC pet = npc("Giant Squirrel", "Pick-up");
		click(npcEntry(MenuAction.EXAMINE_NPC, "Examine Zezima's", "<col=ffff00>Giant Squirrel</col>", pet));
		String[] fields = writtenFields();
		assertEquals("player", fields[OPTION_FIELD]);
		assertEquals("Giant Squirrel", fields[TARGET_FIELD]);
	}

	@Test
	public void rewrittenItemTextIsRedacted()
	{
		MenuEntry entry = inventoryEntry();
		when(entry.getOption()).thenReturn("Give to Zezima");
		when(entry.getTarget()).thenReturn("Zezima's Shark");
		click(entry);
		String[] fields = writtenFields();
		assertEquals("player", fields[OPTION_FIELD]);
		assertEquals("player", fields[TARGET_FIELD]);
		assertEquals("385", fields[ITEM_ID_FIELD]);
	}

	@Test
	public void bankWidgetsWithoutAnItemKeepOnlyTheirOption()
	{
		// Bank tag tabs are named with free text
		click(widgetEntry(InterfaceID.BANKMAIN, "View tag tab", "Zezima", ClickLine.NO_ITEM));
		String[] fields = writtenFields();
		assertEquals("View tag tab", fields[OPTION_FIELD]);
		assertEquals("player", fields[TARGET_FIELD]);
	}

	@Test
	public void pluginTextOnButtonsIsRedacted()
	{
		// The widget itself says "Zezima", as if another plugin had added or changed it
		for (int interfaceId : new int[]{InterfaceID.BANKMAIN, InterfaceID.BANKSIDE, InterfaceID.SEED_VAULT,
			InterfaceID.SHOPMAIN, InterfaceID.GE_OFFERS, InterfaceID.ORBS, InterfaceID.STATS, InterfaceID.TOPLEVEL})
		{
			clearInvocations(writer);
			click(widgetEntry(interfaceId, "Visit Zezima", "Zezima", ClickLine.NO_ITEM));
			String[] fields = writtenFields();
			assertEquals("option in interface " + interfaceId, "player", fields[OPTION_FIELD]);
			assertEquals("target in interface " + interfaceId, "player", fields[TARGET_FIELD]);
		}
	}

	@Test
	public void orbNamesAreKept()
	{
		click(widgetEntry(InterfaceID.ORBS, "Activate", "Quick-prayers", ClickLine.NO_ITEM));
		String[] fields = writtenFields();
		assertEquals("Activate", fields[OPTION_FIELD]);
		assertEquals("Quick-prayers", fields[TARGET_FIELD]);
	}

	@Test
	public void bankItemsKeepTheirNameAndAmount()
	{
		click(widgetEntry(InterfaceID.BANKMAIN, "Withdraw-1", "<col=ff9040>Shark</col>", 385));
		String[] fields = writtenFields();
		assertEquals("Withdraw-1", fields[OPTION_FIELD]);
		assertEquals("Shark", fields[TARGET_FIELD]);
	}

	@Test
	public void spellbookNamesAreKept()
	{
		click(widgetEntry(InterfaceID.MAGIC_SPELLBOOK, "Cast", "<col=00ff00>Ice Barrage</col>", ClickLine.NO_ITEM));
		assertEquals("Ice Barrage", writtenFields()[TARGET_FIELD]);
	}

	@Test
	public void subMenuOptionsAreKept()
	{
		MenuEntry entry = widgetEntry(InterfaceID.INVENTORY, "Teleports", "Shark", 385);
		Widget widget = entry.getWidget();
		when(widget.getSubOps()).thenReturn(new String[][]{null, {"Hosidius"}});
		when(entry.getOption()).thenReturn("Hosidius");
		click(entry);
		assertEquals("Hosidius", writtenFields()[OPTION_FIELD]);
	}

	@Test
	public void objectTextComesFromItsCurrentState()
	{
		ObjectComposition current = mock(ObjectComposition.class);
		when(current.getName()).thenReturn("Irit leaf");
		when(current.getActions()).thenReturn(new String[]{"Pick", null});
		ObjectComposition patch = mock(ObjectComposition.class);
		when(patch.getImpostorIds()).thenReturn(new int[]{1});
		when(patch.getImpostor()).thenReturn(current);
		when(client.getObjectDefinition(OBJECT_ID)).thenReturn(patch);
		MenuEntry entry = entry(MenuAction.GAME_OBJECT_FIRST_OPTION, "Pick", "<col=ffff>Irit leaf");
		when(entry.getIdentifier()).thenReturn(OBJECT_ID);
		click(entry);
		String[] fields = writtenFields();
		assertEquals("Pick", fields[OPTION_FIELD]);
		assertEquals("Irit leaf", fields[TARGET_FIELD]);
	}

	@Test
	public void emptyOptionSlotsAndSubOptionsAreHandled()
	{
		EntityOps teleports = mock(EntityOps.class);
		when(teleports.getNumOps()).thenReturn(1);
		when(teleports.getOp(0)).thenReturn("Weiss");
		// As the real client does: slot 0 is empty, and asking for its sub-options throws
		EntityOps ops = mock(EntityOps.class);
		when(ops.getNumOps()).thenReturn(2);
		lenient().when(ops.getSubOps(0)).thenThrow(new NullPointerException("empty slot"));
		when(ops.getOp(1)).thenReturn("Teleport");
		when(ops.getSubOps(1)).thenReturn(teleports);
		ObjectComposition nexus = mock(ObjectComposition.class);
		when(nexus.getOps()).thenReturn(ops);
		when(nexus.getName()).thenReturn("Portal Nexus");
		when(client.getObjectDefinition(OBJECT_ID)).thenReturn(nexus);
		MenuEntry entry = entry(MenuAction.GAME_OBJECT_FIRST_OPTION, "Weiss", "Portal Nexus");
		when(entry.getIdentifier()).thenReturn(OBJECT_ID);
		click(entry);
		assertEquals("Weiss", writtenFields()[OPTION_FIELD]);
	}

	@Test
	public void groundItemKeepsNameAndQuantity()
	{
		MenuEntry entry = entry(MenuAction.GROUND_ITEM_THIRD_OPTION, "Take", "<col=ff9040>Shark</col> (12)");
		when(entry.getIdentifier()).thenReturn(385);
		click(entry);
		assertEquals("Shark (12)", writtenFields()[TARGET_FIELD]);
	}

	@Test
	public void npcClickKeepsNameAndNpcKey()
	{
		MenuEntry entry = entry(MenuAction.NPC_SECOND_OPTION, "Attack", "<col=ffff00>Goblin<col=ff00> (level-2)");
		NPC npc = npc("Goblin", "Attack");
		when(npc.getId()).thenReturn(3029);
		when(npc.getIndex()).thenReturn(12345);
		when(entry.getNpc()).thenReturn(npc);
		click(entry);
		String[] fields = writtenFields();
		assertEquals("Goblin (level-2)", fields[TARGET_FIELD]);
		assertEquals("3029-12345", fields[NPC_FIELD]);
	}

	// Worn items, whose id is on a child of the clicked slot

	@Test
	public void wornItemKeepsItsNameAndId()
	{
		click(wornEntry("Remove", "<col=ff9040>Shark</col>", 385));
		String[] fields = writtenFields();
		assertEquals("Remove", fields[OPTION_FIELD]);
		assertEquals("Shark", fields[TARGET_FIELD]);
		assertEquals("385", fields[ITEM_ID_FIELD]);
	}

	@Test
	public void wornItemNamedDifferentlyFromItsDefinitionKeepsItsName()
	{
		// The definition of item 385 is named "Shark"
		click(wornEntry("Remove", "<col=ff9040>Worn shark</col>", 385));
		String[] fields = writtenFields();
		assertEquals("Worn shark", fields[TARGET_FIELD]);
		assertEquals("385", fields[ITEM_ID_FIELD]);
	}

	@Test
	public void wornTeleportWithoutTargetKeepsItsItemId()
	{
		click(wornEntry("Home", "", 385));
		String[] fields = writtenFields();
		assertEquals("Home", fields[OPTION_FIELD]);
		assertEquals("", fields[TARGET_FIELD]);
		assertEquals("385", fields[ITEM_ID_FIELD]);
	}

	@Test
	public void wornItemOnTheBankScreenKeepsItsId()
	{
		MenuEntry entry = widgetEntry(InterfaceID.BANKMAIN, "Remove", "<col=ff9040>Shark</col>", ClickLine.NO_ITEM);
		Widget slot = entry.getWidget();
		when(slot.getId()).thenReturn(InterfaceID.Bankmain.WORNSLOT0);
		putItemInSlot(slot, 385);
		click(entry);
		String[] fields = writtenFields();
		// The bank is not trusted to describe itself, and the event has no item to check the name against
		assertEquals("player", fields[OPTION_FIELD]);
		assertEquals("player", fields[TARGET_FIELD]);
		assertEquals("385", fields[ITEM_ID_FIELD]);
	}

	@Test
	public void otherBankWidgetsDoNotTakeAnItemIdFromTheirChildren()
	{
		MenuEntry entry = widgetEntry(InterfaceID.BANKMAIN, "View tab", "", ClickLine.NO_ITEM);
		Widget item = mock(Widget.class);
		// Lenient because the plugin should never look at this child
		lenient().when(item.getItemId()).thenReturn(385);
		lenient().when(entry.getWidget().getChild(1)).thenReturn(item);
		click(entry);
		assertEquals("-1", writtenFields()[ITEM_ID_FIELD]);
	}

	@Test
	public void wornSlotWithoutAnItemWidgetHasNoItemId()
	{
		click(widgetEntry(InterfaceID.WORNITEMS, "Remove", "", ClickLine.NO_ITEM));
		assertEquals("-1", writtenFields()[ITEM_ID_FIELD]);
	}

	@Test
	public void emptyWornSlotHasNoItemId()
	{
		click(wornEntry("Remove", "", ClickLine.NO_ITEM));
		assertEquals("-1", writtenFields()[ITEM_ID_FIELD]);
	}

	@Test
	public void rewrittenWornItemTextIsRedacted()
	{
		MenuEntry entry = wornEntry("Remove", "<col=ff9040>Shark</col>", 385);
		when(entry.getOption()).thenReturn("Give to Zezima");
		when(entry.getTarget()).thenReturn("Zezima's Shark");
		click(entry);
		String[] fields = writtenFields();
		assertEquals("player", fields[OPTION_FIELD]);
		assertEquals("player", fields[TARGET_FIELD]);
		assertEquals("385", fields[ITEM_ID_FIELD]);
	}

	// Settings and combat

	@Test
	public void bothKindsOfClickAreLoggedToSeparateFilesByDefault()
	{
		ClickLoggerConfig defaults = new ClickLoggerConfig()
		{
		};
		assertTrue(defaults.logCombatClicks());
		assertTrue(defaults.logNonCombatClicks());
		assertTrue(defaults.splitNonCombatLog());
	}

	@Test
	public void nonCombatClicksAreNotLoggedWhenTurnedOff()
	{
		when(config.logNonCombatClicks()).thenReturn(false);
		click(inventoryEntry());
		assertNothingWritten();
	}

	@Test
	public void combatClicksAreNotLoggedWhenTurnedOff()
	{
		when(config.logCombatClicks()).thenReturn(false);
		takeDamage();
		click(inventoryEntry());
		assertNothingWritten();
	}

	@Test
	public void nonCombatClicksGoToTheSkillingFile()
	{
		click(inventoryEntry());
		assertEquals("other", writtenFields(true)[COMBAT_FIELD]);
	}

	@Test
	public void nonCombatClicksGoToTheCombatFileWhenNotSplit()
	{
		when(config.splitNonCombatLog()).thenReturn(false);
		click(inventoryEntry());
		assertEquals("other", writtenFields(false)[COMBAT_FIELD]);
	}

	@Test
	public void clicksInsideTheWindowAfterDamageAreCombat()
	{
		takeDamage();
		when(client.getTickCount()).thenReturn(TICK + COMBAT_WINDOW_TICKS);
		click(inventoryEntry());
		assertEquals("combat", writtenFields(false)[COMBAT_FIELD]);
	}

	@Test
	public void clicksPastTheWindowAreNotCombat()
	{
		takeDamage();
		when(client.getTickCount()).thenReturn(TICK + COMBAT_WINDOW_TICKS + 1);
		click(inventoryEntry());
		assertEquals("other", writtenFields(true)[COMBAT_FIELD]);
	}

	@Test
	public void interactingWithAttackableNpcIsCombat()
	{
		interactWithNpcOffering("Attack");
		click(inventoryEntry());
		assertEquals("combat", writtenFields(false)[COMBAT_FIELD]);
	}

	@Test
	public void interactingWithPeacefulNpcIsNotCombat()
	{
		interactWithNpcOffering("Talk-to");
		click(inventoryEntry());
		assertEquals("other", writtenFields(true)[COMBAT_FIELD]);
	}

	@Test
	public void attackClickThatOpensAFightIsCombat()
	{
		NPC npc = mock(NPC.class);
		click(npcEntry(MenuAction.NPC_SECOND_OPTION, "Attack", npc));
		assertEquals("combat", writtenFields(false)[COMBAT_FIELD]);
	}

	@Test
	public void spellThatOpensAFightIsCombat()
	{
		NPC npc = npcOffering("Attack");
		click(npcEntry(MenuAction.WIDGET_TARGET_ON_NPC, "Cast", npc));
		assertEquals("combat", writtenFields(false)[COMBAT_FIELD]);
	}

	@Test
	public void itemUsedOnPeacefulNpcIsNotCombat()
	{
		NPC npc = npcOffering("Exchange");
		click(npcEntry(MenuAction.WIDGET_TARGET_ON_NPC, "Use", npc));
		assertEquals("other", writtenFields(true)[COMBAT_FIELD]);
	}

	@Test
	public void examiningAnAttackableNpcIsNotCombat()
	{
		NPC npc = mock(NPC.class);
		click(npcEntry(MenuAction.EXAMINE_NPC, "Examine", npc));
		assertEquals("other", writtenFields(true)[COMBAT_FIELD]);
	}

	@Test
	public void attackClickIsLoggedWithNonCombatClicksOff()
	{
		// Lenient because a combat click should never get as far as reading this setting
		lenient().when(config.logNonCombatClicks()).thenReturn(false);
		NPC npc = mock(NPC.class);
		click(npcEntry(MenuAction.NPC_SECOND_OPTION, "Attack", npc));
		assertEquals("Attack", writtenFields(false)[OPTION_FIELD]);
	}

	// Read-only behaviour

	@Test
	public void clickIsNeverConsumedOrChanged()
	{
		MenuEntry entry = inventoryEntry();
		MenuOptionClicked event = click(entry);
		assertFalse(event.isConsumed());
		boolean changed = mockingDetails(entry).getInvocations().stream()
			.map(invocation -> invocation.getMethod().getName())
			.anyMatch(name -> name.startsWith("set") || name.equals("onClick"));
		assertFalse("the plugin changed the menu entry", changed);
	}

	@Test
	public void clickConsumedByAnotherPluginIsMarked()
	{
		MenuOptionClicked event = new MenuOptionClicked(inventoryEntry());
		event.consume();
		plugin.onMenuOptionClicked(event);
		assertEquals("consumed", writtenFields()[CONSUMED_FIELD]);
	}

	@Test
	public void overlayMenusAreNotLogged()
	{
		click(entry(MenuAction.RUNELITE_OVERLAY, "Reset", "Overlay"));
		assertNothingWritten();
	}

	// Files

	@Test
	public void newlogStartsNewFilesOnlyWhileLoggedIn()
	{
		plugin.onCommandExecuted(new CommandExecuted("newlog", new String[0]));
		plugin.onCommandExecuted(new CommandExecuted("other", new String[0]));
		setGameState(GameState.LOGIN_SCREEN);
		plugin.onCommandExecuted(new CommandExecuted("newlog", new String[0]));
		// Once from logging in, once from the first ::newlog
		verify(writer, times(2)).startSession(eq("Me"), eq("Me"), anyLong());
	}

	@Test
	public void worldHopKeepsTheSameFiles()
	{
		setGameState(GameState.HOPPING);
		setGameState(GameState.LOGGED_IN);
		plugin.onGameTick(new GameTick());
		verify(writer, times(1)).startSession(anyString(), anyString(), anyLong());
		verify(writer, never()).endSession();
	}

	private void setGameState(GameState state)
	{
		when(client.getGameState()).thenReturn(state);
		GameStateChanged event = new GameStateChanged();
		event.setGameState(state);
		plugin.onGameStateChanged(event);
	}

	private void setPinKeypadHidden(boolean hidden)
	{
		Widget keypad = mock(Widget.class);
		when(keypad.isHidden()).thenReturn(hidden);
		when(client.getWidget(InterfaceID.BANKPIN_KEYPAD, 0)).thenReturn(keypad);
	}

	private void takeDamage()
	{
		Hitsplat hitsplat = mock(Hitsplat.class);
		when(hitsplat.getHitsplatType()).thenReturn(HitsplatID.DAMAGE_ME);
		HitsplatApplied event = new HitsplatApplied();
		event.setActor(localPlayer);
		event.setHitsplat(hitsplat);
		plugin.onHitsplatApplied(event);
	}

	private void interactWithNpcOffering(String action)
	{
		NPC npc = npcOffering(action);
		when(localPlayer.getInteracting()).thenReturn(npc);
	}

	private void selectWidget(int interfaceId, String name)
	{
		Widget selected = mock(Widget.class);
		when(selected.getId()).thenReturn(WidgetUtil.packComponentId(interfaceId, 0));
		// Only read when the interface is safe
		lenient().when(selected.getName()).thenReturn(name);
		lenient().when(selected.getItemId()).thenReturn(ClickLine.NO_ITEM);
		when(client.getSelectedWidget()).thenReturn(selected);
	}

	private static NPC npcOffering(String action)
	{
		return npc("Goblin", action);
	}

	private static NPC npc(String name, String action)
	{
		NPCComposition composition = mock(NPCComposition.class);
		when(composition.getName()).thenReturn(name);
		when(composition.getActions()).thenReturn(new String[]{null, action});
		NPC npc = mock(NPC.class);
		when(npc.getTransformedComposition()).thenReturn(composition);
		return npc;
	}

	private static MenuEntry npcEntry(MenuAction type, String option, NPC npc)
	{
		return npcEntry(type, option, "Goblin", npc);
	}

	private static MenuEntry npcEntry(MenuAction type, String option, String target, NPC npc)
	{
		MenuEntry entry = entry(type, option, target);
		when(entry.getNpc()).thenReturn(npc);
		return entry;
	}

	private MenuOptionClicked click(MenuEntry entry)
	{
		MenuOptionClicked event = new MenuOptionClicked(entry);
		plugin.onMenuOptionClicked(event);
		return event;
	}

	private static MenuEntry inventoryEntry()
	{
		return widgetEntry(InterfaceID.INVENTORY, "Eat", "<col=ff9040>Shark</col>", 385);
	}

	/** A click on a worn equipment slot. As in the real client, only the slot's child has the item id. */
	private static MenuEntry wornEntry(String option, String target, int itemId)
	{
		MenuEntry entry = widgetEntry(InterfaceID.WORNITEMS, option, target, ClickLine.NO_ITEM);
		putItemInSlot(entry.getWidget(), itemId);
		return entry;
	}

	private static void putItemInSlot(Widget slot, int itemId)
	{
		Widget item = mock(Widget.class);
		when(item.getItemId()).thenReturn(itemId);
		when(slot.getChild(1)).thenReturn(item);
	}

	private static MenuEntry widgetEntry(int interfaceId, String option, String target, int itemId)
	{
		Widget widget = mock(Widget.class);
		when(widget.getId()).thenReturn(WidgetUtil.packComponentId(interfaceId, 0));
		when(widget.getActions()).thenReturn(new String[]{null, option});
		when(widget.getName()).thenReturn(target);
		MenuEntry entry = entry(MenuAction.CC_OP, option, target);
		when(entry.getWidget()).thenReturn(widget);
		when(entry.getItemId()).thenReturn(itemId);
		return entry;
	}

	private static MenuEntry entry(MenuAction type, String option, String target)
	{
		MenuEntry entry = mock(MenuEntry.class);
		when(entry.getType()).thenReturn(type);
		when(entry.getOption()).thenReturn(option);
		when(entry.getTarget()).thenReturn(target);
		when(entry.getItemId()).thenReturn(ClickLine.NO_ITEM);
		return entry;
	}

	private void assertNothingWritten()
	{
		verify(writer, never()).write(anyBoolean(), anyString(), anyString());
	}

	/** Returns the fields of the only line written, whichever file it went to. */
	private String[] writtenFields()
	{
		ArgumentCaptor<String> line = ArgumentCaptor.forClass(String.class);
		verify(writer).write(anyBoolean(), anyString(), line.capture());
		return line.getValue().split("\t", -1);
	}

	/** Returns the fields of the only line written, checking which file it went to. */
	private String[] writtenFields(boolean skillingFile)
	{
		verify(writer).write(eq(skillingFile), anyString(), anyString());
		return writtenFields();
	}
}
