package com.clicklogger;

import com.google.common.collect.ImmutableSet;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Pattern;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.util.Text;

/**
 * Pure formatting and redaction for click lines. No client access, so it is unit tested directly.
 */
final class ClickLine
{
	static final String PLAYER = "player";
	private static final String ARROW = "->";
	/** Interface id of a click that is not on a widget. */
	static final int NO_INTERFACE = -1;
	/** Item id written for a click that is not on an item. */
	static final int NO_ITEM = -1;
	/** NPC field of a click that is not on an NPC. */
	static final String NO_NPC = "-";

	/*
	 * Redaction is an allowlist: a target or option is written as-is only when it comes from a source
	 * known never to show another player's name. Everything else (any other interface, entries added by
	 * other plugins, world entities such as boats, interfaces Jagex adds later) is written as "player".
	 *
	 * A trusted source is not enough on its own, because another plugin can rewrite the text of the game's own
	 * entry. The text must also be one of the words below or match what the game defines (see GameText).
	 */

	/** Options the game uses that are not defined on the clicked thing itself. */
	private static final Set<String> GAME_WORDS = ImmutableSet.of(
		"Walk here", "Cancel", "Set heading", "Use", "Cast", "Examine", "Take",
		// On other players
		"Attack", "Follow", "Trade with", "Challenge", "Fight", "Report",
		// Items, while the bank is open
		"Wear", "Wield", "Equip", "Eat", "Drink", "Fill", "Empty", "Empty-to-bank",
		// Bank, seed vault, shop, Grand Exchange and make-X
		"Deposit inventory", "Deposit worn items", "Search", "View all items", "View tab", "View tag tab",
		"Toggle expanded bank tabs", "Placeholder", "Release", "Take-all", "Value", "Offer", "Collect", "Make",
		// Orbs
		"Activate", "Deactivate", "Toggle Run",
		// Side panel tabs
		"Combat Options", "Skills", "Character Summary", "Quest List", "Inventory", "Worn Equipment", "Prayer",
		"Magic", "Chat-channel", "Your Clan", "Friends List", "Ignore List", "Account Management", "Settings",
		"Emotes", "Music Player", "Logout"
	);

	/** Bank and shop options with an amount. Only an amount may follow, so they can't hold a name. */
	private static final Pattern AMOUNT_OPTION =
		Pattern.compile("(Withdraw|Deposit)-(\\d+|X|All|All-but-1)|(Buy|Sell) \\d+");

	/** Game-defined actions whose option is a game verb (Attack, Trade with) and whose target, if any, is a player's name. */
	private static final Set<MenuAction> PLAYER_TARGET_ACTIONS = EnumSet.of(
		MenuAction.PLAYER_FIRST_OPTION,
		MenuAction.PLAYER_SECOND_OPTION,
		MenuAction.PLAYER_THIRD_OPTION,
		MenuAction.PLAYER_FOURTH_OPTION,
		MenuAction.PLAYER_FIFTH_OPTION,
		MenuAction.PLAYER_SIXTH_OPTION,
		MenuAction.PLAYER_SEVENTH_OPTION,
		MenuAction.PLAYER_EIGHTH_OPTION,
		MenuAction.WIDGET_TARGET_ON_PLAYER,
		// "Walk here" only carries a target when a player stands under the cursor
		MenuAction.WALK,
		// Steering a boat: "Set heading" has no target, so one that ever appeared would not be known to be safe
		MenuAction.SET_HEADING
	);

	/** Non-widget actions whose option and target are game-defined and never a player's name. */
	private static final Set<MenuAction> TRUSTED_WORLD_ACTIONS = EnumSet.of(
		MenuAction.NPC_FIRST_OPTION,
		MenuAction.NPC_SECOND_OPTION,
		MenuAction.NPC_THIRD_OPTION,
		MenuAction.NPC_FOURTH_OPTION,
		MenuAction.NPC_FIFTH_OPTION,
		MenuAction.WIDGET_TARGET_ON_NPC,
		MenuAction.EXAMINE_NPC,
		MenuAction.GAME_OBJECT_FIRST_OPTION,
		MenuAction.GAME_OBJECT_SECOND_OPTION,
		MenuAction.GAME_OBJECT_THIRD_OPTION,
		MenuAction.GAME_OBJECT_FOURTH_OPTION,
		MenuAction.GAME_OBJECT_FIFTH_OPTION,
		MenuAction.WIDGET_TARGET_ON_GAME_OBJECT,
		MenuAction.EXAMINE_OBJECT,
		MenuAction.GROUND_ITEM_FIRST_OPTION,
		MenuAction.GROUND_ITEM_SECOND_OPTION,
		MenuAction.GROUND_ITEM_THIRD_OPTION,
		MenuAction.GROUND_ITEM_FOURTH_OPTION,
		MenuAction.GROUND_ITEM_FIFTH_OPTION,
		MenuAction.WIDGET_TARGET_ON_GROUND_ITEM,
		MenuAction.EXAMINE_ITEM_GROUND,
		MenuAction.CANCEL
	);

	/** Actions whose target is "<selected spell or item> -> <thing>"; the left side is ours and safe to keep. */
	private static final Set<MenuAction> TARGETED_ACTIONS = EnumSet.of(
		MenuAction.WIDGET_TARGET_ON_PLAYER,
		MenuAction.WIDGET_TARGET_ON_NPC,
		MenuAction.WIDGET_TARGET_ON_GAME_OBJECT,
		MenuAction.WIDGET_TARGET_ON_GROUND_ITEM,
		MenuAction.WIDGET_TARGET_ON_WIDGET
	);

	/**
	 * Interfaces whose menu options and targets are only items, spells, prayers or the player's own
	 * controls. A widget click in any other interface has its option and target written as "player";
	 * item clicks there still keep their item id.
	 */
	private static final Set<Integer> SAFE_INTERFACES = ImmutableSet.of(
		InterfaceID.INVENTORY,
		InterfaceID.WORNITEMS,
		InterfaceID.EQUIPMENT_SIDE,
		InterfaceID.PRAYERBOOK,
		InterfaceID.QUICKPRAYER,
		InterfaceID.MAGIC_SPELLBOOK,
		InterfaceID.COMBAT_INTERFACE,
		InterfaceID.ORBS,
		InterfaceID.STATS,
		InterfaceID.BANKMAIN,
		InterfaceID.BANKSIDE,
		InterfaceID.BANK_DEPOSITBOX,
		InterfaceID.SHOPMAIN,
		InterfaceID.SHOPSIDE,
		InterfaceID.GE_OFFERS,
		InterfaceID.GE_OFFERS_SIDE,
		InterfaceID.SEED_VAULT,
		InterfaceID.SEED_VAULT_DEPOSIT,
		InterfaceID.SKILLMULTI,
		InterfaceID.SETTINGS_SIDE,
		InterfaceID.LOGOUT,
		// Side-panel tab buttons in each window mode
		InterfaceID.TOPLEVEL,
		InterfaceID.TOPLEVEL_OSRS_STRETCH,
		InterfaceID.TOPLEVEL_PRE_EOC
	);

	private static final Set<Integer> BANK_PIN_INTERFACES = ImmutableSet.of(
		InterfaceID.BANKPIN_KEYPAD,
		InterfaceID.BANKPIN_SETTINGS
	);

	/** Ground-item clicks carry the item id as the menu identifier, not as the widget item id. */
	private static final Set<MenuAction> GROUND_ITEM_ACTIONS = EnumSet.of(
		MenuAction.GROUND_ITEM_FIRST_OPTION,
		MenuAction.GROUND_ITEM_SECOND_OPTION,
		MenuAction.GROUND_ITEM_THIRD_OPTION,
		MenuAction.GROUND_ITEM_FOURTH_OPTION,
		MenuAction.GROUND_ITEM_FIFTH_OPTION,
		MenuAction.WIDGET_TARGET_ON_GROUND_ITEM,
		MenuAction.EXAMINE_ITEM_GROUND
	);

	private ClickLine()
	{
	}

	/** Removes colour and markup tags, and anything that would break the tab-separated line. */
	static String clean(String text)
	{
		if (text == null)
		{
			return "";
		}
		return lineSafe(Text.removeTags(text)).replace('\u00A0', ' ').trim();
	}

	/**
	 * @param type          the menu action
	 * @param target        the cleaned target
	 * @param entryIsPlayer the menu entry points at a Player actor
	 * @param interfaceId   the clicked widget's interface, or {@link #NO_INTERFACE}
	 * @param clicked       the game's own text for the clicked thing
	 * @param selection     the game's own text for our selected spell or item
	 * @return the target if it comes from a source known never to show a player's name and matches the game's own
	 *         text, otherwise "player". Each side of "Spell -> thing" is checked separately.
	 */
	static String redactTarget(MenuAction type, String target, boolean entryIsPlayer, int interfaceId,
		GameText clicked, GameText selection)
	{
		if (target.isEmpty())
		{
			return target;
		}

		boolean playerTarget = entryIsPlayer
			|| PLAYER_TARGET_ACTIONS.contains(type)
			|| type == MenuAction.RUNELITE_PLAYER;

		boolean trusted = !playerTarget && isTrustedSource(type, interfaceId);

		int arrow = target.lastIndexOf(ARROW);
		if (arrow >= 0 && TARGETED_ACTIONS.contains(type))
		{
			String selected = target.substring(0, arrow).trim();
			String thing = target.substring(arrow + ARROW.length()).trim();
			return (selection.hasName(selected) ? selected : PLAYER)
				+ " " + ARROW + " "
				+ (trusted && clicked.hasName(thing) ? thing : PLAYER);
		}
		return trusted && clicked.hasName(target) ? target : PLAYER;
	}

	/**
	 * @param clicked the game's own text for the clicked thing
	 * @return the option if it is a game verb from a trusted source, otherwise "player". Options in other
	 *         interfaces and options added or rewritten by other plugins could carry a name, so they are not kept.
	 */
	static String redactOption(MenuAction type, String option, int interfaceId, GameText clicked)
	{
		if (option.isEmpty())
		{
			return option;
		}
		boolean trusted = isTrustedSource(type, interfaceId)
			|| (interfaceId == NO_INTERFACE && PLAYER_TARGET_ACTIONS.contains(type));
		boolean gameOption = GAME_WORDS.contains(option)
			|| AMOUNT_OPTION.matcher(option).matches()
			|| clicked.hasOption(option);
		return trusted && gameOption ? option : PLAYER;
	}

	private static boolean isTrustedSource(MenuAction type, int interfaceId)
	{
		if (isPluginEntry(type))
		{
			// Text written by another plugin is never trusted, even inside a safe interface such as the bank
			return false;
		}
		if (interfaceId != NO_INTERFACE)
		{
			return isSafeInterface(interfaceId);
		}
		return TRUSTED_WORLD_ACTIONS.contains(type);
	}

	static boolean isSafeInterface(int interfaceId)
	{
		return SAFE_INTERFACES.contains(interfaceId);
	}

	/** A menu entry added by a RuneLite plugin rather than by the game. */
	private static boolean isPluginEntry(MenuAction type)
	{
		return type != null && type.name().startsWith("RUNELITE");
	}

	/**
	 * Right-click menus on RuneLite overlays and infoboxes. They only change the client's own display and never
	 * reach the game, so they are not logged.
	 */
	static boolean isClientUiClick(MenuAction type)
	{
		return type == MenuAction.RUNELITE_OVERLAY
			|| type == MenuAction.RUNELITE_OVERLAY_CONFIG
			|| type == MenuAction.RUNELITE_INFOBOX;
	}

	/**
	 * @param type       the menu action
	 * @param itemId     the event's item id (set for item widgets such as the inventory)
	 * @param identifier the menu entry's identifier
	 * @param interfaceId the clicked widget's interface, or {@link #NO_INTERFACE}
	 * @return the item id, or {@link #NO_ITEM} if the click is not on an item
	 */
	static int itemId(MenuAction type, int itemId, int identifier, int interfaceId)
	{
		// 0 is a real item, but the client also reports it for clicks on no item, such as "Walk here", "Cancel" and
		// steering a boat. Those are never widget clicks, so 0 only counts as an item on a widget.
		if (itemId > 0 || (itemId == 0 && interfaceId != NO_INTERFACE))
		{
			return itemId;
		}
		if (GROUND_ITEM_ACTIONS.contains(type) && identifier >= 0)
		{
			return identifier;
		}
		return NO_ITEM;
	}

	/** Strips only what would break a tab-separated line. Used for our own name, which Combat Logger writes raw. */
	static String lineSafe(String text)
	{
		if (text == null)
		{
			return "";
		}
		return text.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
	}

	static boolean isBankPinInterface(int interfaceId)
	{
		return BANK_PIN_INTERFACES.contains(interfaceId);
	}

	/** "id-index", as Combat Logger writes NPCs. */
	static String npcField(int npcId, int npcIndex)
	{
		return npcId + "-" + npcIndex;
	}

	/** Joins the already redacted fields into one tab-separated log line. */
	static String formatClickLine(String prefix, String player, String option, String target, String menuActionType,
		int itemId, String npc, boolean combat, boolean consumed)
	{
		StringBuilder line = new StringBuilder()
			.append(prefix)
			.append(player).append('\t')
			.append("MENU").append('\t')
			.append(option).append('\t')
			.append(target).append('\t')
			.append(menuActionType).append('\t')
			.append(itemId).append('\t')
			.append(npc).append('\t')
			.append(combat ? "combat" : "other");
		if (consumed)
		{
			line.append("\tconsumed");
		}
		return line.toString();
	}
}
