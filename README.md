# Click Logger

Writes your own menu clicks to a local text log, in the same line format as the
Combat Logger Plugin Hub plugin. Both logs use `client.getTickCount()`, so you can merge them by tick
and see what you clicked on each tick of a fight.

Combat clicks and other clicks, such as skilling and banking, are logged to separate files. Either kind can be turned
off.

## What it never does

- **It never acts for you.** It only reads clicks after you make them. It never consumes, changes, adds or reorders
  menu entries, and it never sends any input to the game.
- **It never tracks other players.** It records nothing about other players: not their actions, names, gear, positions
  or clicks. If you click something that targets a player (for example "Attack", "Trade with", a spell cast on a
  player, or "Walk here" on a player), the name is written as `player`. Menu text is only kept when it comes from a
  source that never shows a player's name: NPCs, objects and ground items, and your own inventory, worn items,
  prayers, spellbook, combat options, orbs, bank, seed vault, shop, Grand Exchange and make-X menus. In every other interface
  (chat, friends, clan, trade, raid parties, house boards and any interface added later), and for menu entries added
  by other plugins, both the option and the target are written as `player`. Item ids are still logged there.
  Even from those sources, text is only kept if it matches what the game itself defines for the thing you clicked,
  because other plugins can rewrite the game's own menu text. For example, Pet Info adds the owner's name to a pet's
  Examine option. Buttons outside the inventory, worn items, prayers, spellbook and combat options are checked against
  a fixed list of words. A harmless label that isn't recognised may therefore also show as `player`.
  Other players' hitsplats are never written. Hitsplats you deal or take are used only to time the combat window.
- It never logs clicks on the Bank PIN interface, and writes nothing while you are not logged in.
- It never uploads anything. The logs stay on your computer.
- It does not record mouse movement, mouse position, keyboard input or map coordinates.

## Settings

| Setting | Default | What it does |
|---|---|---|
| Log combat clicks | on | Log clicks in combat |
| Log non-combat clicks | on | Also log clicks outside combat (skilling, banking). Larger logs: about 0.6-0.9 MB per hour for tick manipulation. |
| Separate skilling log | on | Write non-combat clicks to a separate skilling log |
| Combat window | 50 ticks (10-200) | Ticks after the last hitsplat that still count as combat |

**In combat** means any of these:

- It is within *Combat window* ticks of a hitsplat you dealt, or a hitsplat that landed on you. Poison, venom,
  disease and heal hitsplats on you don't count, because they keep ticking after a fight ends.
- You are interacting with an NPC that has an Attack option.
- The click itself attacks an NPC: its Attack option, or a spell or item used on an attackable NPC.

The window carries across eating, drinking and walking mid-fight. It ends *Combat window* ticks after the last hitsplat.

| In combat? | Log combat clicks | Log non-combat clicks | Separate skilling log | Written to |
|---|---|---|---|---|
| yes | on | any | any | combat file, tagged `combat` |
| yes | off | any | any | nothing |
| no | any | on | on | skilling file, tagged `other` |
| no | any | on | off | combat file, tagged `other` |
| no | any | off | any | nothing (no skilling file is created) |

## Files

```
.runelite/plugin-data/click-logger/<player>/click_log-<epochMs>.txt      combat file
.runelite/plugin-data/click-logger/<player>/skilling_log-<epochMs>.txt   skilling file (only when split is on)
```

`.runelite` is in your user folder (on Windows, `%USERPROFILE%\.runelite`). The folder is `plugin-data/click-logger`
because RuneLite gives Plugin Hub plugins that folder to write in. It is never inside `combat_log`, so tools that scan
`combat_log` don't read these files.

New files start each time you log in (not on world hops), and when you type `::newlog`. `::newlog` is Combat Logger's
command, so both plugins start new files at the same moment. Combat Logger does not start a new file on login, so after
a login one Combat Logger file may span several Click Logger files; merging by tick still works. Click Logger only listens to the command and never consumes it. A file is
created only when its first line is written. Lines are written in the background and flushed every 5 ticks, on logout,
when the plugin is turned off and when the client closes. Lines end with `\n` on every platform, as Combat Logger's do.

## Line format

Every line starts with the same prefix as Combat Logger:

```
<tick> <MM-dd-yyyy HH:mm:ss 'Z'Z>\t
```

For example, `8505 11-29-2026 10:05:09 Z-0700` followed by a tab. The timestamp uses
`SimpleDateFormat("MM-dd-yyyy HH:mm:ss 'Z'Z", Locale.ENGLISH)`.

The first two lines of each file are:

```
<prefix>Click Logger version 1.0.1
<prefix>Logged in player is <your name>
```

Each click is one tab-separated line:

```
<prefix><player>\tMENU\t<option>\t<target>\t<menuActionType>\t<itemId>\t<npc>\t<combat|other>[\tconsumed]
```

| Field | Meaning |
|---|---|
| `player` | Your own name, written exactly as Combat Logger writes it |
| `MENU` | Marks a click line |
| `option` | Menu option, such as `Attack`, `Eat`, `Wield`, `Walk here`, `Chop down`. `player` if it comes from an interface or plugin not known to be free of player names, or doesn't match the game's own text |
| `target` | Menu target with colour tags removed. Other players' names, and any target from an interface or plugin not known to be free of player names or that doesn't match the game's own text, are written as `player` |
| `menuActionType` | RuneLite `MenuAction` name, such as `NPC_SECOND_OPTION`, `CC_OP`, `WALK` |
| `itemId` | Item id for inventory, worn, bank and ground-item clicks, or `-1` |
| `npc` | `<npcId>-<npcIndex>`, as Combat Logger writes NPCs, so clicks join to its NPC lines; `-` if no NPC |
| `combat`/`other` | Whether the click was in combat |
| `consumed` | Added only if another plugin consumed the click. The click is still logged |

Example:

```
8505 11-29-2026 10:05:09 Z-0700	Me	MENU	Attack	Goblin (level-2)	NPC_SECOND_OPTION	-1	3029-12345	combat
8506 11-29-2026 10:05:10 Z-0700	Me	MENU	Eat	Shark	CC_OP	385	-	combat
```

Right-click menus on RuneLite overlays and infoboxes are not logged: they only change the client's display and never
reach the game.

## Merging with Combat Logger

Both logs use the same tick counter, timestamp format and NPC ids, so they merge by tick:

- A click is logged with the tick it was made on. Combat Logger usually logs the result (target changes, animations,
  hits, equipment changes) with the same number, because the result arrives just before the tick counter goes up. So
  put the clicks first within a tick, and Combat Logger's lines after them. Some lines, such as `BOOSTED_STATS` and
  `INVENTORY`, can be from just before a click on the same tick.
- NPC clicks carry `<npcId>-<npcIndex>`, the same key Combat Logger uses, so a click can be joined to the NPC it hit.
- Tick numbers only line up for logs from the same client session. Pick the files to merge by their timestamps.
- Click lines have `MENU` as their event, so merged lines are easy to tell apart.
- Combat Logger lines without a tick (such as its chat messages) have nothing to merge on; the script below drops them.

A stable sort on the tick does this, with the Click Logger files listed first:

```python
import sys

lines = []
for path in sys.argv[1:]:          # click_log-....txt first, then combat_log-....txt
    with open(path, encoding='utf-8', errors='replace') as f:
        lines += [l for l in f if l.split(' ', 1)[0].isdigit()]
lines.sort(key=lambda l: int(l.split(' ', 1)[0]))   # stable: same-tick order is kept
sys.stdout.writelines(lines)
```

## Log sizes

A click line is about 100-120 bytes. These sizes are estimates:

- Combat only: depends on how much you click while fighting. An hour of steady bossing at about one click per
  tick in combat comes to roughly 0.4-0.7 MB.
- With non-combat clicks on: about 0.6-0.9 MB per hour for tick manipulation, and much less for AFK skilling.

## Development

Run `ClickLoggerPluginTest` (in `src/test`) to start a dev client with the plugin loaded. Add `--debug` to the
program arguments to see a `Click Logger probe:` debug line for every logged click, with option, target, menu action,
item id, NPC and tick.

## License

BSD 2-Clause. See [LICENSE](LICENSE).
