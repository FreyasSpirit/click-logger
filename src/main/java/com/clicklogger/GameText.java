package com.clicklogger;

import com.google.common.collect.ImmutableSet;
import java.util.Set;
import java.util.regex.Pattern;
import net.runelite.api.Client;
import net.runelite.api.EntityOps;
import net.runelite.api.ItemComposition;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;

/**
 * The options and names the game itself defines for a clicked thing.
 *
 * Other plugins can rewrite the text of the game's own menu entries. For example, Pet Info adds the owner's name to
 * a pet's Examine option. Such an entry still has the game's menu action, so its text is only kept if it matches
 * what is defined here.
 */
final class GameText
{
	static final GameText NONE = new GameText(ImmutableSet.of(), ImmutableSet.of());

	/** What may follow a name: a combat level, a quantity, or both. Digits only, so it can't hold a player's name. */
	private static final Pattern LEVEL_OR_QUANTITY = Pattern.compile("(\\s*\\((level-)?[\\d,]+\\))*(\\s*x\\s*[\\d,]+)?");

	private static final Set<MenuAction> OBJECT_ACTIONS = ImmutableSet.of(
		MenuAction.GAME_OBJECT_FIRST_OPTION,
		MenuAction.GAME_OBJECT_SECOND_OPTION,
		MenuAction.GAME_OBJECT_THIRD_OPTION,
		MenuAction.GAME_OBJECT_FOURTH_OPTION,
		MenuAction.GAME_OBJECT_FIFTH_OPTION,
		MenuAction.WIDGET_TARGET_ON_GAME_OBJECT,
		MenuAction.EXAMINE_OBJECT
	);

	/**
	 * Interfaces whose widgets are trusted to describe themselves, because their options and names vary too much to
	 * list, such as item teleports and spells. Another plugin could change or add widgets in any interface, so
	 * everywhere else only fixed text is kept: ClickLine's game words, and the names below.
	 */
	private static final Set<Integer> SELF_DESCRIBING_INTERFACES = ImmutableSet.of(
		InterfaceID.INVENTORY,
		InterfaceID.WORNITEMS,
		InterfaceID.EQUIPMENT_SIDE,
		InterfaceID.PRAYERBOOK,
		InterfaceID.QUICKPRAYER,
		InterfaceID.MAGIC_SPELLBOOK,
		InterfaceID.COMBAT_INTERFACE
	);

	/** Names of buttons outside those interfaces, such as the orbs. */
	private static final Set<String> BUTTON_NAMES = ImmutableSet.of("Quick-prayers", "Special Attack");

	private final Set<String> options;
	private final Set<String> names;

	GameText(Set<String> options, Set<String> names)
	{
		this.options = options;
		this.names = names;
	}

	/**
	 * @param npc        the clicked NPC, or null
	 * @param widget     the clicked widget, or null
	 * @param identifier the menu entry's identifier, which is the object id for objects
	 * @param itemId     the clicked item, or {@link ClickLine#NO_ITEM}
	 */
	static GameText ofClick(Client client, MenuAction type, NPC npc, Widget widget, int identifier, int itemId)
	{
		if (widget != null)
		{
			return ofWidget(client, widget, itemId);
		}
		if (npc != null)
		{
			return ofNpc(npc);
		}
		if (OBJECT_ACTIONS.contains(type))
		{
			return ofObject(client.getObjectDefinition(identifier));
		}
		if (itemId != ClickLine.NO_ITEM)
		{
			return new GameText(ImmutableSet.of(), itemNames(client, itemId));
		}
		return NONE;
	}

	/** The spell or item the player has selected, which is the left side of "Ice Barrage -> Goblin". */
	static GameText ofSelection(Client client)
	{
		Widget selected = client.getSelectedWidget();
		if (selected == null || !ClickLine.isSafeInterface(WidgetUtil.componentToInterface(selected.getId())))
		{
			return NONE;
		}
		return ofWidget(client, selected, selected.getItemId());
	}

	boolean hasOption(String option)
	{
		return options.contains(option);
	}

	/** Whether the text is one of the names, optionally followed by a combat level or quantity. */
	boolean hasName(String text)
	{
		return names.stream().anyMatch(name ->
			text.startsWith(name) && LEVEL_OR_QUANTITY.matcher(text.substring(name.length())).matches());
	}

	/** The NPC's current form, such as one of Zulrah's three, or null if it has none. */
	static NPCComposition currentComposition(NPC npc)
	{
		NPCComposition transformed = npc.getTransformedComposition();
		return transformed == null ? npc.getComposition() : transformed;
	}

	private static GameText ofNpc(NPC npc)
	{
		NPCComposition composition = currentComposition(npc);
		if (composition == null)
		{
			return NONE;
		}
		ImmutableSet.Builder<String> options = ImmutableSet.builder();
		addAll(options, composition.getActions());
		addAll(options, composition.getOps());
		return new GameText(options.build(), nameSet(composition.getName()));
	}

	private static GameText ofObject(ObjectComposition composition)
	{
		if (composition != null && composition.getImpostorIds() != null)
		{
			// Objects such as farming patches take their name and options from their current state
			composition = composition.getImpostor();
		}
		if (composition == null)
		{
			return NONE;
		}
		ImmutableSet.Builder<String> options = ImmutableSet.builder();
		addAll(options, composition.getActions());
		addAll(options, composition.getOps());
		return new GameText(options.build(), nameSet(composition.getName()));
	}

	private static GameText ofWidget(Client client, Widget widget, int itemId)
	{
		boolean selfDescribing =
			SELF_DESCRIBING_INTERFACES.contains(WidgetUtil.componentToInterface(widget.getId()));
		Set<String> options = selfDescribing ? widgetOptions(widget) : ImmutableSet.of();
		if (itemId > 0)
		{
			return new GameText(options, itemNames(client, itemId));
		}
		return new GameText(options, selfDescribing ? nameSet(widget.getName()) : BUTTON_NAMES);
	}

	private static Set<String> widgetOptions(Widget widget)
	{
		ImmutableSet.Builder<String> options = ImmutableSet.builder();
		addAll(options, widget.getActions());
		if (widget.getSubOps() != null)
		{
			for (String[] subOptions : widget.getSubOps())
			{
				addAll(options, subOptions);
			}
		}
		return options.build();
	}

	private static Set<String> itemNames(Client client, int itemId)
	{
		ItemComposition item = client.getItemDefinition(itemId);
		return item == null ? ImmutableSet.of() : nameSet(item.getName(), item.getMembersName());
	}

	private static Set<String> nameSet(String... names)
	{
		ImmutableSet.Builder<String> cleaned = ImmutableSet.builder();
		addAll(cleaned, names);
		return cleaned.build();
	}

	private static void addAll(ImmutableSet.Builder<String> builder, EntityOps ops)
	{
		if (ops == null)
		{
			return;
		}
		for (int i = 0; i < ops.getNumOps(); i++)
		{
			String op = ops.getOp(i);
			if (op == null)
			{
				// The client throws a NullPointerException when asked for the sub-options of an empty slot
				continue;
			}
			addAll(builder, op);
			addAll(builder, ops.getSubOps(i));
		}
	}

	/** Adds the non-empty texts, cleaned the same way as the menu text they are compared with. */
	private static void addAll(ImmutableSet.Builder<String> builder, String... texts)
	{
		if (texts == null)
		{
			return;
		}
		for (String text : texts)
		{
			String cleaned = ClickLine.clean(text);
			if (!cleaned.isEmpty())
			{
				builder.add(cleaned);
			}
		}
	}
}
