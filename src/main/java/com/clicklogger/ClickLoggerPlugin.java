package com.clicklogger;

import com.google.common.collect.ImmutableSet;
import com.google.inject.Provides;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Hitsplat;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.events.CommandExecuted;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/**
 * Writes the local player's own menu clicks to a text log in Combat Logger's line format.
 *
 * Read-only: it never consumes, changes, adds or reorders menu entries and never acts for the player.
 * It records nothing about other players: a click that targets a player writes "player".
 */
@Slf4j
@PluginDescriptor(
	name = "Click Logger",
	description = "Logs your own menu clicks by game tick, in Combat Logger's line format",
	tags = {"click", "log", "combat", "tick", "apm"},
	internalName = "click-logger"
)
public class ClickLoggerPlugin extends Plugin
{
	static final String VERSION = "1.0.1";
	private static final int FLUSH_EVERY_TICKS = 5;
	private static final String NEWLOG_COMMAND = "newlog";
	/** Windows device names, which RuneLite's Filepath refuses as folder names (any case). */
	private static final Pattern RESERVED_NAME = Pattern.compile("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])");
	/** Index of the child widget that holds the item in a worn equipment slot. */
	private static final int WORN_SLOT_ITEM_CHILD = 1;
	/** The worn equipment slots shown on the bank screen. */
	private static final Set<Integer> BANK_WORN_SLOTS = ImmutableSet.of(
		InterfaceID.Bankmain.WORNSLOT0,
		InterfaceID.Bankmain.WORNSLOT1,
		InterfaceID.Bankmain.WORNSLOT2,
		InterfaceID.Bankmain.WORNSLOT3,
		InterfaceID.Bankmain.WORNSLOT4,
		InterfaceID.Bankmain.WORNSLOT5,
		InterfaceID.Bankmain.WORNSLOT7,
		InterfaceID.Bankmain.WORNSLOT9,
		InterfaceID.Bankmain.WORNSLOT10,
		InterfaceID.Bankmain.WORNSLOT12,
		InterfaceID.Bankmain.WORNSLOT13,
		InterfaceID.Bankmain.EXTRA_QUIVER_SLOT
	);

	@Inject
	private Client client;

	@Inject
	private ClickLoggerConfig config;

	// Used only on the client thread
	private final SimpleDateFormat timestampFormat = new SimpleDateFormat("MM-dd-yyyy HH:mm:ss 'Z'Z", Locale.ENGLISH);
	private final CombatWindow combatWindow = new CombatWindow();

	private volatile ClickLogWriter writer;
	/** The logged-in player's name, as Combat Logger writes it, while a session is open; otherwise null. */
	private volatile String sessionPlayer;
	private int ticksSinceFlush;

	@Provides
	ClickLoggerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ClickLoggerConfig.class);
	}

	@Override
	protected void startUp()
	{
		writer = new ClickLogWriter(this::getPluginDirectory, VERSION);
		sessionPlayer = null;
		ticksSinceFlush = 0;
		combatWindow.reset();
		// If already logged in, the session opens on the next game tick
	}

	@Override
	protected void shutDown()
	{
		sessionPlayer = null;
		ClickLogWriter currentWriter = writer;
		writer = null;
		if (currentWriter != null)
		{
			currentWriter.shutdown();
		}
	}

	@Subscribe
	public void onClientShutdown(ClientShutdown event)
	{
		// The client may exit without stopping plugins: get queued lines onto disk first
		sessionPlayer = null;
		ClickLogWriter currentWriter = writer;
		if (currentWriter != null)
		{
			event.waitFor(currentWriter.closeFiles());
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		switch (event.getGameState())
		{
			case LOGGED_IN:
			case LOADING:
			case HOPPING:
			case CONNECTION_LOST:
				// Same login: keep the session (and its files)
				break;
			default:
				// Login screen and everything before login: close files, write nothing
				if (sessionPlayer != null)
				{
					sessionPlayer = null;
					writer.endSession();
				}
				combatWindow.reset();
				break;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		if (sessionPlayer == null && client.getGameState() == GameState.LOGGED_IN)
		{
			Player local = client.getLocalPlayer();
			// Written as Combat Logger writes it (raw getName()), so the player fields of both logs match
			String name = local == null ? null : ClickLine.lineSafe(local.getName());
			if (name != null && !ClickLine.clean(name).isEmpty())
			{
				openSession(name);
			}
		}

		ClickLogWriter currentWriter = writer;
		if (++ticksSinceFlush >= FLUSH_EVERY_TICKS && currentWriter != null)
		{
			ticksSinceFlush = 0;
			currentWriter.flush();
		}
	}

	@Subscribe
	public void onCommandExecuted(CommandExecuted event)
	{
		// Combat Logger's command. Only listened to, never consumed, so both logs rotate together.
		// Case-sensitive, exactly as Combat Logger checks it, so one never rotates without the other.
		if (NEWLOG_COMMAND.equals(event.getCommand()) && sessionPlayer != null)
		{
			openSession(sessionPlayer);
		}
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		// Used only to time the combat window. Nothing about the hitsplat is written.
		Hitsplat hitsplat = event.getHitsplat();
		boolean onUs = event.getActor() != null && event.getActor() == client.getLocalPlayer();
		if (CombatWindow.countsForCombat(hitsplat.getHitsplatType(), hitsplat.isMine(), onUs))
		{
			combatWindow.onHitsplat(client.getTickCount());
		}
	}

	// Lowest priority, so it runs after other plugins and can see whether one consumed the click
	@Subscribe(priority = -100)
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		String player = sessionPlayer;
		ClickLogWriter currentWriter = writer;
		if (player == null || currentWriter == null || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}

		if (ClickLine.isClientUiClick(event.getMenuAction()))
		{
			return;
		}

		Widget widget = event.getWidget();
		int interfaceId = widget == null ? ClickLine.NO_INTERFACE : WidgetUtil.componentToInterface(widget.getId());
		if (ClickLine.isBankPinInterface(interfaceId) || isBankPinOpen())
		{
			return;
		}

		MenuEntry entry = event.getMenuEntry();
		MenuAction type = event.getMenuAction();
		NPC npc = entry.getNpc();

		int tick = client.getTickCount();
		boolean combat = startsFight(type, event.getMenuOption(), npc)
			|| combatWindow.inCombat(tick, config.combatWindowTicks(), isInteractingWithAttackableNpc());
		boolean shouldLog = combat ? config.logCombatClicks() : config.logNonCombatClicks();
		if (!shouldLog)
		{
			return;
		}

		boolean entryIsPlayer = entry.getPlayer() != null || entry.getActor() instanceof Player;

		int itemId = ClickLine.itemId(type, event.getItemId(), event.getId(), interfaceId);

		GameText clicked = GameText.ofClick(client, type, npc, widget, event.getId(), itemId);
		String option = ClickLine.redactOption(type, ClickLine.clean(event.getMenuOption()), interfaceId, clicked);
		String target = ClickLine.redactTarget(type, ClickLine.clean(event.getMenuTarget()), entryIsPlayer, interfaceId,
			clicked, GameText.ofSelection(client));

		// Only after redaction: with an item id, the target would be compared with the item definition's name instead
		// of the slot's own, and a worn item whose two names differ would be written as "player"
		if (itemId == ClickLine.NO_ITEM && isWornSlot(widget, interfaceId))
		{
			itemId = wornItemId(widget);
		}

		String npcField = npc == null ? ClickLine.NO_NPC : ClickLine.npcField(npc.getId(), npc.getIndex());
		String typeName = type == null ? "UNKNOWN" : type.name();

		String prefix = tick + " " + timestampFormat.format(new Date()) + "\t";
		String line = ClickLine.formatClickLine(prefix, player, option, target, typeName,
			itemId, npcField, combat, event.isConsumed());

		log.debug("Click Logger probe: tick={} option='{}' target='{}' type={} itemId={} npc={} combat={} consumed={}",
			tick, option, target, typeName, itemId, npcField, combat, event.isConsumed());

		currentWriter.write(!combat && config.splitNonCombatLog(), prefix, line);
	}

	private void openSession(String player)
	{
		sessionPlayer = player;
		writer.startSession(player, folderName(ClickLine.clean(player)), System.currentTimeMillis());
	}

	private static boolean isWornSlot(Widget widget, int interfaceId)
	{
		return interfaceId == InterfaceID.WORNITEMS
			|| (widget != null && BANK_WORN_SLOTS.contains(widget.getId()));
	}

	/**
	 * The item in a worn equipment slot, or {@link ClickLine#NO_ITEM} if the slot is empty. The click event has no
	 * item id for these, because the clicked widget is the slot and the item is on one of its children.
	 */
	private static int wornItemId(Widget slot)
	{
		Widget item = slot.getChild(WORN_SLOT_ITEM_CHILD);
		return item == null ? ClickLine.NO_ITEM : item.getItemId();
	}

	private boolean isBankPinOpen()
	{
		Widget pinKeypad = client.getWidget(InterfaceID.BANKPIN_KEYPAD, 0);
		return pinKeypad != null && !pinKeypad.isHidden();
	}

	/**
	 * Whether the click itself attacks an NPC: its Attack option, or a spell or item used on an attackable NPC.
	 * The player only starts interacting with the NPC after the click, so without this the click that opens a
	 * fight would not count as combat.
	 */
	private static boolean startsFight(MenuAction type, String option, NPC npc)
	{
		if (npc == null)
		{
			return false;
		}
		return isAttack(option) || (type == MenuAction.WIDGET_TARGET_ON_NPC && hasAttackOption(npc));
	}

	private boolean isInteractingWithAttackableNpc()
	{
		Player local = client.getLocalPlayer();
		Actor target = local == null ? null : local.getInteracting();
		return target instanceof NPC && hasAttackOption((NPC) target);
	}

	private static boolean hasAttackOption(NPC npc)
	{
		NPCComposition composition = GameText.currentComposition(npc);
		if (composition == null || composition.getActions() == null)
		{
			return false;
		}
		return Arrays.stream(composition.getActions())
			.anyMatch(ClickLoggerPlugin::isAttack);
	}

	private static boolean isAttack(String option)
	{
		return "Attack".equalsIgnoreCase(ClickLine.clean(option));
	}

	/** The player's name made safe as a single folder name. */
	static String folderName(String player)
	{
		String safe = player.replaceAll("[^A-Za-z0-9 _-]", "_").trim();
		if (safe.isEmpty())
		{
			return "unknown";
		}
		// A player called "Con" or "Aux" would otherwise fail to get a folder at all
		return RESERVED_NAME.matcher(safe).matches() ? safe + "_" : safe;
	}
}
