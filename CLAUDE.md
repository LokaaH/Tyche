# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

A client-only Fabric mod called Tyche (mod id `tyche`) for Hypixel SkyBlock. It draws a panel beside dungeon and Kuudra reward chests that says
whether rerolling with a Kismet Feather makes coins on average. Around that it has RNG meter advice, a guided loot boost check, a dungeon
profit tracker, chat shortcuts and a `/tyche` menu.

## Commands

Needs JDK 25. Keep the leading `:`, because the `testkit` subproject has tasks of the same names.

```
./gradlew :build                                      # mod jar in build/libs, and the unit tests
./gradlew :test --tests '*FloorPickerTest'            # one test class
./gradlew :test --tests '*FloorPickerTest.someMethod' # one test
./gradlew :runClientGameTest                          # real client: clicks through the /tyche menu
./gradlew :testkit:build                              # test kit jar in testkit/build/libs
./gradlew :testkit:runClientGameTest                  # real client: plays through chests, meters, boosts and tracker (about 4 minutes)
./gradlew :testkit:runClient                          # Minecraft with both mods, to try by hand with /mock
./gradlew :checkLivePrices                            # asks Hypixel and Coflnet for a few real prices, only when started by hand
```

All of them build for Minecraft 26.3. Add `-Pminecraft_version=26.2` for 26.2, whose jar ends in `+26.2.jar`.

There is no linter. On a machine without a display, the client tests need `xvfb` and Mesa's software drivers (the packages are in
`.github/workflows/game-tests.yml`), and run as `xvfb-run -a -s "-screen 0 1280x1024x24 +extension GLX" ./gradlew :runClientGameTest`.
That runs on Vulkan. For OpenGL set `SDL_VIDEO_FORCE_EGL=1` and install Mesa's EGL packages.
Run `./gradlew downloadAssets` on its own before starting both at once. Their screenshots land in `build/run/clientGameTest/screenshots` and
`testkit/build/run/clientGameTest/screenshots`. Both take auction prices from
`gametest/resources/tyche-stored-prices.json` (`StoredPrices`, through `SiteMixin`) and never ask Coflnet, which shuts out an address that asks too much. Only `-PlivePrices`
changes that. The Bazaar's prices are real, so they need `api.hypixel.net`. After a change to how prices are fetched, and before a release, run `:checkLivePrices` once.

GitHub Actions runs `build` on pull requests, `main` and `v*` tags, and `game-tests` on pull requests that change more than docs and on `v*` tags, there for 26.2 too. `game-tests` doesn't run on
`main` by itself, but both can be started by hand (`workflow_dispatch`). A `Show: menu-general kit-tracker` line in the
pushed commit's message prints those screenshots to the job log as base64.

## Architecture

Code is in `src/main/java/dev/lokaa/tyche`. Only `client` may touch Minecraft or Fabric classes. `core` (all the maths, detection and text
parsing), `config` and `price` don't import them, which is what lets `src/test` run without a game. Put new logic in `core` and have `client`
hand it plain strings and records.

**Two versions of Minecraft.** One codebase builds a jar for 26.3 and one for 26.2. What the game does differently is in two files with one interface, in
`src/mc26.2` and `src/mc26.3`: `GameInput` (keys, mouse buttons and typing) and `draw/Paint` (the shaders and their vertex formats). Change both together, and use the game's
input or rendering classes nowhere else if they differ. `build.gradle` rewrites the shaders' `#include` and `layout` lines for 26.2. The client tests' `WindowMixin` is in
`gametest/mc26.2` and `gametest/mc26.3`. A change to any of these needs both versions compiled, tests included, and the menu test run on both.

**From an open menu to a verdict.** `TycheClient` hooks every chest screen, since a title or contents can arrive late. `Overlay.draw` runs
every frame but rebuilds the panel only every 250 ms:

1. `ChestScanner` (client) reads titles, names, lore and SkyBlock ids off the slots. `ChestDetector` decides from the title or the
   "Open Reward Chest" button whether this is a known chest, and the result is a `ChestReading`.
2. `FloorPicker` chooses the floor: `/tyche floor`, then the sidebar, then the Croesus run whose menu the chest was opened from, then
   what the loot allows, then `FloorMemory` (last Croesus run or
   finished run). The loot includes the amount of Undead Essence, which differs by floor. `Pick.guessed` marks a floor that nothing
   confirmed; a dungeon chest then gets no verdict, only its profit.
3. `ChestEvaluator` values the loot against its `LootTables.Floor`, and `KismetCalculator` compares it with an average fresh chest. That
   average comes from `FreshChest`, which values every set of items a chest can hold (`ChestRolls.outcomes`) as a whole. `MeterOdds` is the one rule
   for what an RNG meter does to a drop, for the verdict and for `RngMeterAdvisor` alike.
4. `RunChests` adjusts that verdict for the whole run, because a run has one reroll for all its chests, and names the chest to reroll first.
   `RunReroll` tracks which run it is and whether the reroll is used, and holds the run's `RunChests`. The run's grade
   goes there too, from the end of the run or from `CroesusRuns`, because only S+ gives a chest its bonus (`Settings.forGrade`). Without one it counts as S+ and the panel says so.
5. `ChestVerdict` turns the numbers into what the panel says: KISMET, OPEN (a profit, and the best of the run's chests seen), DON'T KISMET or none and why, and whether it is firm enough to block a
   reroll. Every reason to hold a verdict back belongs there, for dungeons and Kuudra alike, and not in `Overlay`. On KISMET `Overlay.drawReroll` marks the reroll button with `BoostGuide.outline`.

Kuudra's Paid Chest branches off after detection to `KuudraCalculator` and `KuudraTables`. `RunReroll` keeps the Free Chest that the run's menu
showed, because you claim one of the two.

**Croesus's menus** have their own path. In a run's menu, `Overlay` hands over to `CroesusScreen`, which lists every chest's profit in the panel
and marks the ones to open. `CroesusReader` reads each chest from the lore of its item there, and `CroesusProfits` values and ranks them with the
same `ChestEvaluator`. The chests also go into the run's `RunChests`, which says which one to reroll first there and beside each open chest.
In the list of runs `CroesusScreen` colours the slots by what `CroesusRuns` knows of a run's chests: one to open, a second one worth a key (`second`) or nothing left. An opened run without all it takes to tell gets no colour, never the one for done.
The colours have two rules of their own, so that they come at once and stay: `CroesusRuns.guess` finds a page's runs before it counts as read, and `RunVerdicts` keeps what a run was while newer prices load, in `tyche-croesus.json` too. Nothing but the colours
goes by either.

**Loot data** is one JSON file per chest in `src/main/resources/tyche/loot`, copied from the Hypixel SkyBlock Wiki. `docs/loot-data.md` has
the fields and how to check a file against the wiki. Nothing in the repo regenerates them, but `tools/check-loot.py` names what differs from the wiki. `LootData` loads and checks them, and
`LootTables`, `ChestRolls`, `ChestQuality`, `GuaranteedLoot` and `KuudraTables` each take their part from it. A missing or wrong file fails
the tests and turns the mod off in the game. Dyes are rolled apart from the rest: `DyeOdds` has their boosts, and `VincentDyes` works out which three drop more often this SkyBlock year, which `VincentMenu` corrects from /dyes. `ChestRolls` works out exact chances for any loot boost from the quality and weights. Only the drops that
Lokaa's original calculator page covered (top chests of M4, M6, M7, and Infernal) and the dyes say what a drop usually goes for (`usualPrice`), which `CostlyDrops` and
`DropWeight` use and which never counts as a price. No chest shows a verdict until live prices load.

**Slayers** have only RNG meter advice. `loot/slayer` has a file for each, which `Slayers` hands out. A slayer's meter is a `LootTables.Floor` of its own (`RngMeterTable.meter`, id `ZOMBIE`), so that the
menus, the advice and the messages treat it like a floor's. It isn't among `LootTables.all()`. A drop that can't be sold but crafts something that can (`crafts` in `items.json`) has its price, so ask for the price of `Slayers.sold`. `SlayerMeter` ranks its drops, `MeterOverview` is what the panel beside the list of slayers says, with the one you are on first, and `SlayerWatch` reads finished quests, the tier and Magic Find.

`Milestone` has what the game says when the class milestone is too low for a run's chests. A chest's `ChestReading.tooLow` is that of its own lore, `RunChests` keeps it for the run that is open, with what the chat said, and `CroesusRuns.Run.tooLow` for the list of runs.

Every costly drop adds to a chest's cost, unless the player's own chests show that only the dearest does, which `ChestCosts` learns. `LootTables.Floor.cost` and `FreshChest` go by it.

**Prices.** `PriceFetcher` fills the shared `PriceBook` in the background, with one class for each source: `BazaarPrices` (one request to
Hypixel for everything), `AuctionPrices` (lowest BIN) and `AveragePrices` (7-day medians), both one item at a time from Coflnet through
`LookupQueue` and one shared `RateLimit`, and `ElectionPerks`. `Need` says who waits for a lookup, and `DropWeight` which of a table's go first.
`PriceRange` tells whether the prices still missing can change a verdict. `SavedPrices` keeps medians and listings for the next session. A median over a day old is never a price there, only a limit
(`PriceBook.soldBefore`). `PricesAhead` picks what `TrackerWatcher` loads before a chest opens, and `LastFloors` what it starts with.
What an item counts at is worked out in `PriceBook` alone: a Bazaar sell offer at most at its 7-day median, an auction item at its lowest BIN, or at the
median when `useAhSoldAverage` is on or nobody lists it. Lokaa wants no check of the
lowest BIN against past sales, only the panel's warning when it is far off (`PriceState.FAR_OFF`). `PriceFetcher.state` gives a
`PriceState` for one item: waiting, priced, not listed or failed, with where its price is from, how old it is and a line for the panel.
There are no built-in prices for drops or for the Kismet Feather, whose last price is kept from the session before with its age; `CostlyDrops` tells which ones matter when they have none. Anything that values loot has to
ask for the medians with `refreshMedians` and wait while `medianLoading`. `ChestDiscount` tells whether Mayor Paul's 20% off applies, from
a chest's shown cost or else Hypixel's election API, unless the player set it. `MayorTaxes` has Mayor Derpy's higher taxes, from the same API.

**Blocked rerolls.** `MultiPlayerGameModeMixin` asks `Overlay.blocksReroll` before a slot click is sent, and tells
`TrackerWatcher` about the clicks that go through.

**Watchers** follow chat, menus and the sidebar whether or not their display is on: `TrackerWatcher` feeds `ProfitTracker` and `KuudraTracker`
(both count with `TrackerCounts`, know a chest again by `SeenChests`, correct what the Archfiend Helmet did with `DoubleOrNothing` and read a chat mod's "(x3)" with `StackedLines`; `ServerWatch` tells when the player left; Kuudra's keeps a sum for each SkyBlock profile, the dungeons' one for all, and `KuudraSalvage` has what armor counts at, there and in `KuudraCalculator`, when the player salvages it),
`RngMeterTracker` feeds `RngMeterAdvisor`, `BoostGuide` feeds `BoostReader`, `BoostWarning` asks `BoostDoubt` once per run's menu at Croesus whether the chests fit the boosts, `BazaarTax` reads the tax off any item in the Bazaar, and `SoundWatcher` feeds `DropSound`, which
knows the selected drop by a sound at the run's end, and `SoundLog`, an optional record of sounds to correct it with. It gets the server's
sounds from `ClientPacketListenerMixin` and looks at them only in a boss fight, unless the record is on. During the boost check
`NpcHighlight` picks the NPC to outline, which `EntityRendererMixin` hands to the game, and `BoostReader` tells from `ServerTicks`, which counts the server's pings, when a menu's page is all there. State is saved in the config folder as
`tyche.json`, `tyche-profiles.json`, `tyche-meters.json`, `tyche-tracker.json`, `tyche-kuudra-tracker.json`, `tyche-croesus.json`, `tyche-prices.json`, `tyche-sounds.json` and
`tyche-menu.json`, always through `JsonFile`. Both of the first two are `Settings`: `ConfigIO` keeps what the mod reads in the game (`READ_IN_GAME`) apart from what the player chose.
`JsonFile.write` takes the value as it is at that moment, and `SaveQueue` puts it on the disk from a thread of its own. `writeNow` waits for it.

The mod was called KismetCalc before. `OldFiles` renames the `kismetcalc` files of that time when the game starts, and the reroll key keeps
its old name because the game saves the player's own key under it.

**The chest log** (`ChestLog`, fed by `ChestLogger`, written by `LineFile` to `tyche-chests.csv`, which sets a full one aside as `tyche-chests-old.csv`) is off by default. While it is off it must not note anything or make a file, which `ChestLogTest` checks.

**Chat.** Every line the mod says goes through `Chat`, which gives them all the same look: `Chat.line` starts one, `more` adds an indented one below it.
The game's lines are heard through `Chat.hear`, before other mods that hide some of them.
`ClickAnywhere` lets a click on nothing in the open chat press the last button there, by the rules in `ChatButton`: never one of two, nor one that erases something. A button whose command can lead to the same button again, such as the boost check's Continue, may be pressed like that only once per step.
`DropNames` finds the drops in a text, for the colour of their rarity.
`BuyButton` puts a button for the Bazaar below the game's line that a key or Kismet is missing, which `MissingItem` reads.

**Settings and commands.** A public number, text, boolean or enum field in `Settings` shows up in `/tyche set` and in the menu
by itself. Give it a category, a name and help in `SettingInfo`, which a test asks for, and limits in `ConfigIO` if it is a number. What is only about Kuudra goes on the page of what it does, as there is none for Kuudra alone. Code outside of `src/` adds its own as `ExtraSetting`s, whose values are in `Settings.others`, and can have a page of their own with `MenuCategory.call`. A new command also needs a line in `CommandInfo`, which feeds the list of commands under General. `/tyche help` lists only those marked `important`.

**The menu** is in `client/menu`: `MenuScreen` is the window with its controls, `PagedMenu` the scrolling list, `TycheMenu` the menu with its categories,
`Rows` what isn't a setting, and `EditHudScreen` the screen that moves things. It draws only through `client/draw/Canvas`,
in units of its own, and each control is drawn and made clickable by one call every frame. What the mod draws over the game goes through `Canvas` too, with
the sizes, buttons and edges in `client/Hud`. `BehindMenu` draws the tracker and the unclaimed chests behind an open menu, so that other mods' fields lie
on top of them. `TrackerBox` is the tracker's box with its buttons, or its thin line, `TrackerPlace` says where it shows, `OpenMenu` which menu is open, `TrackerSwitch` when it goes from the dungeons to Kuudra or back, and `TrackerHud` fills in either's statistics. A button that throws a lot away
goes through `MenuScreen.confirm` (`SafeClick`). `Canvas` hands boxes, outlines and shadows to `Shape` and texts to
`Letters`, each with a shader of its own (`shape`, `letters`), which `Paint` tells the game about. The game compares each new thing on the screen with all that is there already, so draw what lies on each other with one call, such as `framed` or `icon`, which hands over its shapes as a `Shape.Group`. `Canvas.picture` keeps such a group for icons, so what it draws may hang on nothing but the colour and place it is given. Both were written for this mod in place of code from IQ Addons, so don't take any of
theirs back in.

**`testkit/`** is a second mod that imitates Hypixel's menus and chat in a singleplayer world (`/mock`, see `testkit/README.md`). It is written
from the same assumptions as the main mod, so passing there doesn't prove that the wording matches the live server. When the mod starts reading
something new, imitate it in the kit and cover it in `RunThrough.java`.

**The client tests' clock.** `gametest/` and `testclock/` are shared by both client tests. `GameClock` skips the time in which the game
would only wait for its next tick, and puts the clock of Minecraft and the mod forward by it, so 20 ticks are still a second to them.
`ClockAgent` swaps the clock in every class of the mod and the kit as it loads, so new code needs nothing for it. While a price that
something waits for is looked up, or a world loads, the game runs at its normal speed. A test that waits for anything else outside the game
has to do so in `GameClock.inRealTime`. Not every frame gets its pixels, because drawing them without a graphics card took most of the time,
but every new menu and every screenshot does.

## Rules the mod keeps

- It never clicks a slot, moves items or uses a Kismet. It may only hold back the player's own click on the reroll feather, and it sends a
  command to the server only when the player types it or clicks for it.
- It never shows a confident verdict on shaky data. A drop whose price is still loading and a guessed dungeon floor give no verdict, and
  old prices or a guessed tier are named in the panel. A chest with unpriced loot never gets KISMET. Rerolls are not blocked on a guessed
  floor or tier, on missing or old prices, or while unread boosts could change the answer.
- Per-frame drawing never reads slots, lore or item data. That belongs in the 250 ms rebuild, with the result cached.

Player-facing behaviour is described in `README.md` and `docs/`, so change those along with it. `docs/how-it-works.md` has the reasoning
behind prices, taxes, floor detection and the known limits.

## Splitting work

- If a request has two or more independent tasks, give each its own subagent.
  The main thread only plans, delegates and checks results.
- Do small jobs (a few steps, one or two files) directly, without a subagent.
- Give each subagent the goal, the relevant file paths, any decisions already
  made, and how to check its work.
- Subagents return under 200 words: what changed, which files, test results,
  and any problems. No full files or logs.
- Run tasks one after another if they touch the same files or depend on
  each other.
- Use at most 3 subagents at once.
