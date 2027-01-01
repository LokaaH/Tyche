[Readme](../README.md) · [Features](features.md) · **Commands and settings** · [How it works](how-it-works.md) · [Loot data](loot-data.md) · [Development](development.md) · [Test kit](../testkit/README.md)

# Commands and settings

Every setting here is also in the `/tyche` menu, where it has a name and an explanation. See [The menu](features.md#the-menu).

**On this page:** [Commands](#commands) · [Settings](#settings)

<div align="center">

<img src="images/menu.png" alt="The /tyche menu">

</div>

---

## Commands

### Menu and help

| Command | What it does |
| --- | --- |
| `/tyche` or `/ty` | Open the menu. `/ty` is short for `/tyche` in every command here, e.g. `/ty setup` |
| `/tyche status` | Show current settings and prices in chat |
| `/tyche set <setting> <value>` | Change a setting, listed under [Settings](#settings) |
| `/tyche help` | List the main commands in chat, with a button for all of them |
| `/tyche commands` | Open the list of all commands in the menu |
| `/tyche reload` | Reload `config/tyche.json` after editing it. If it has a mistake, your settings stay as they were |
| `/tyche debug` | How the last chest menu you closed was read: title, classes, slots, what it was taken for and why, floor, loot that floor shouldn't have, items and their ids, then the verdict with the numbers behind it. **[Copy]** puts it on the clipboard |

### Panel and verdict

| Command | What it does |
| --- | --- |
| `/tyche floor <F1-F7/M1-M7/auto>` | Force the floor for this session |
| `/tyche overlay scale <0.5-3>` | Panel size |
| `/tyche overlay left`, `right`, `at <x> <y>` or `reset` | Panel place. `reset` puts back the size too |
| `/tyche setup [continue/status/stop]` | [Guided check](features.md#checking-your-boosts) of what boosts your chest loot |
| `/tyche setup palette <yes/no>` | Whether you used up a Refractive Paint Palette on this profile |
| `/tyche log` | How many chests your [chest log](features.md#chest-log) has, with a button that opens it |

### Price commands

| Command | What it does |
| --- | --- |
| `/tyche price <ITEM_ID> <coins/clear>` | Fix one item's price by hand, e.g. `/tyche price NECRON_HANDLE 650m` |
| `/tyche refresh` | Fetch prices now for the floor and Kuudra tier in use |

### RNG meter commands

| Command | What it does |
| --- | --- |
| `/tyche rng` | Show your RNG meters as the mod read them |
| `/tyche rng open <F1-F7/M1-M7>` | Open a floor's RNG meter |
| `/tyche rng open <zombie/spider/wolf/enderman/vampire/blaze>` | Open a slayer's RNG meter |
| `/tyche sounds` | The sounds noted at the end of your last 20 dungeon runs, with `recordRunSounds` on. **[Copy]** puts them on the clipboard. See [Run-end sounds](features.md#run-end-sounds) |

### Dungeon tracker commands

| Command | What it does |
| --- | --- |
| `/tyche toggle` | Show or hide dungeons in the profit tracker. The chest panel is turned off in the menu |
| `/tyche tracker` | Open the profit tracker's page |
| `/tyche tracker session` or `lifetime` | What it shows |
| `/tyche tracker floor <floors>` | Which floors it shows: `all`, one such as `M7`, or several of one mode such as `M1/3/7` |
| `/tyche tracker reset <session/lifetime>` | Start those statistics over. For lifetime it asks first; add `confirm` to go on |

### Kuudra commands

| Command | What it does |
| --- | --- |
| `/tyche kuudra tier <BASIC..INFERNAL/auto>` | The Kuudra tier of chests that don't show theirs, for this session |
| `/tyche kuudra mandible <yes/no>` | Whether you [unlocked the Kuudra Mandible](features.md#what-the-panel-shows) on this profile |
| `/tyche kuudra key <tier> <coins/default>` | Your own cost for that tier's key, instead of the [calculated one](how-it-works.md#kuudra-keys). `default` goes back to it |
| `/tyche kuudra tracker` | Open [Kuudra's statistics](features.md#kuudra-tracker) in the menu. `toggle` shows or hides Kuudra in the profit tracker |
| `/tyche kuudra tracker session` or `lifetime` | What it shows |
| `/tyche kuudra tracker tier <tiers>` | Which tiers it shows: `all`, one such as `T5` or `Infernal`, or several such as `T4/5` |
| `/tyche kuudra tracker reset <session/lifetime>` | Start those statistics of this profile over. For lifetime it asks first; add `confirm` to go on |

### Chat shortcuts

| Command | What it does |
| --- | --- |
| `/dh` | [Warp](features.md#chat-shortcuts) to the Dungeon Hub |
| `/f1`-`/f7`, `/m1`-`/m7`, `/t1`-`/t5` | [Queue](features.md#chat-shortcuts) for a floor or Kuudra tier |

---

## Settings

Change these in the menu or with `/tyche set <setting> <value>`. They are saved in `config/tyche.json`. What the mod reads
in the game, such as your boosts, is in `config/tyche-profiles.json` beside it.

### Panel and verdict settings

| Setting | Default | Meaning |
| --- | --- | --- |
| `enabled` | `true` | Show the panel beside reward chests, and what the mod shows at Croesus |
| `panelDetails` | `false` | Show the breakdown behind the verdict in the panel |
| `blockRerolls` | `true` | Hold back clicks on the reroll feather on DON'T KISMET and OPEN, and once the reroll is used. See [Blocked rerolls](features.md#blocked-rerolls) |
| `kismetCount` | `true` | Show how many Kismets you have on the reroll feather. See [Kismets you have](features.md#kismets-you-have) |
| `bedrockDefaultFloor` | `M7` | Floor whose drops price a Bedrock Chest when its floor is unknown. There is no verdict then |
| `overlayPosition` | `RIGHT` | `RIGHT`, `LEFT` or `CUSTOM` (set by dragging) |
| `dragButton` | `key.mouse.left` | The key or mouse button to hold to drag the panel, the profit trackers and the unclaimed chests. Set it with **Drag button** in the menu, or by Minecraft's name for it, such as `key.keyboard.g` |
| `overlayScale` | `1.0` | Panel size, 0.5 to 3 |
| `chestLog` | `false` | Write every reward chest you see to a file on your computer. See [Chest log](features.md#chest-log) |

### Prices and taxes

| Setting | Default | Meaning |
| --- | --- | --- |
| `kismetMode` | `INSTA_BUY` | `INSTA_BUY` or `BUY_ORDER` for the Kismet price |
| `kismetManualPrice` | none | Fixed Kismet price, e.g. `1.6m`; `clear` to go back to the Bazaar |
| `sellMode` | `SELL_OFFER` | What Bazaar drops count at: `SELL_OFFER` for the insta-buy price, which a sell offer gets you, or `INSTA_SELL` for the insta-sell price. The profit trackers' totals follow it, see [Profit tracker](features.md#profit-tracker). **How you sell loot** in the menu |
| `countEssence` | `true` | Count essence in dungeon chests, in this chest and in the average fresh one. Kuudra always counts it, see [Prices](how-it-works.md#prices) |
| `useAhSoldAverage` | `false` | Price AH loot at its 7-day sold median. Off, it counts at the lowest BIN, and the panel warns when that is far off the median |
| `bzTaxPct` | `1.25` | Bazaar tax %. Follows your Bazaar Flipper level once that is read. A number you type stays until you run `/tyche setup` again, which says so. While Mayor Derpy is in office it counts 4 times |
| `ahTaxPct` | `2.0` | AH tax plus listing fee % for items from 1M to 10M. 1 less up to 1M, 1 more from 10M and 1.5 more above 100M; `0` means no tax. Under Mayor Derpy the 1 for collecting counts 4 times |
| `paulDiscount` | `AUTO` | Mayor Paul's 20% chest discount. `AUTO` reads it from the chests and the election, `ON` or `OFF` override it. See [Mayor Paul's discount](how-it-works.md#mayor-pauls-discount) |
| `priceCacheMinutes` | `5` | Minutes between price refreshes, 1 to 1440 |
| `bazaarUrl`, `coflBaseUrl`, `electionUrl` | Hypixel's and Coflnet's | Where prices and the active mayor perks come from |

### Croesus

| Setting | Default | Meaning |
| --- | --- | --- |
| `croesusProfits` | `true` | List every chest's profit in a dungeon or Kuudra run's menu and mark the one to reroll first and the one to open. See [At Croesus](features.md#at-croesus) |
| `croesusRuns` | `true` | Colour the runs in Croesus's list, with a feather where the reroll is used |
| `bigProfitMin` | `10000000` | Coins above which a chest's profit turns its run gold in Croesus's list, such as `25m`. `0` turns that off |
| `croesusCounter` | `true` | Warn beside Croesus's list and in chat before he throws out an unclaimed run |
| `croesusKeys` | `true` | Colour claimed runs in Croesus's list light blue where a second chest is worth a Dungeon Chest Key |
| `keyMinProfit` | `0` | Coins a second chest has to make on top of its key's price to be worth one, such as `500k` |

### Unclaimed chests

| Setting | Default | Meaning |
| --- | --- | --- |
| `unclaimedShown` | `true` | Show your unclaimed dungeon and Kuudra chests, together out of 60, in the places below |
| `unclaimedInHub`, `unclaimedInDungeons`, `unclaimedInKuudra` | `true` | Show them in the Dungeon Hub, in a dungeon and in a Kuudra fight |
| `unclaimedElsewhere` | `true` | Show them everywhere else on SkyBlock |
| `unclaimedScale` | `1.0` | Its size, 0.5 to 3 |
| `unclaimedBackground` | `70` | How solid its background is, in percent. 0 hides it |

### RNG meter

| Setting | Default | Meaning |
| --- | --- | --- |
| `rngMessages` | `true` | Chat messages about a wrong RNG meter drop, turning the meter off, claiming it or selecting a drop |
| `rngAlerts` | `true` | A ding and an on-screen title with the drop, wrong drop, turn off and meter full messages |
| `rngDropAlert` | `true` | Say when the sound at the end of a run means that your selected drop fell. The meter is lowered either way. See [Selected drop alert](features.md#selected-drop-alert) |
| `recordRunSounds` | `false` | Note the sounds at the end of dungeon runs. See [Run-end sounds](features.md#run-end-sounds) |
| `preferLividDye`, `preferNecronDye` | `false` | In the RNG meter advice, always go for the Livid Dye on M5, or the Necron Dye on M7, whatever the other drops earn. See [Going for the dye](features.md#going-for-the-dye) |
| `slayerMeters` | `true` | The advice on the slayers' RNG meters: the panel and outlines in their menus, the chat messages and their rows in the menu. Off, only the dungeons' meters get advice |
| `preferSlayerDyes` | none | The slayers in whose RNG meter the advice always goes for the dye, such as `zombie,blaze`. `none` for no slayer |
| `preferBurger` | `false` | In the Vampire's RNG meter, always go for McGrubber's Burger, whatever the other drops earn. It comes before the Vampire's dye |
| `keepDyeSelected` | `false` | Never say to deselect a dye while its meter fills, in dungeons and slayers |

### Profit tracker

| Setting | Default | Meaning |
| --- | --- | --- |
| `trackerShown` | `true` | Show dungeons in the profit tracker: after a run until you leave its lobby, in dungeon reward chests and in the Dungeon Hub |
| `kuudraTrackerShown` | `true` | Show Kuudra in it: after a fight until you leave it, in the menus about Kuudra's runs, in the Forgotten Skull, and in the Dungeon Hub if Kuudra came last. The tracker is gone while it would show one that is off |
| `trackerGame` | `DUNGEONS` | Whose statistics it shows now, `DUNGEONS` or `KUUDRA`. It [switches by itself](features.md#dungeons-or-kuudra) |
| `trackerOnlyAtChests` | `false` | Show it only in Croesus's and Vesuvius's menus and in reward chests, with its buttons |
| `trackerSlim` | `false` | Show the profit tracker as one thin line until a menu is open |
| `trackerPeriod` | `SESSION` | `SESSION` or `LIFETIME`, for the dungeons |
| `trackerFloor` | `ALL` | `ALL`, or floors such as `7` or `1/3/7` in the mode `trackerMaster` sets |
| `trackerMaster` | `false` | Master Mode instead of Normal, for the floors in `trackerFloor` |
| `trackerScale` | `1.0` | Profit tracker size, 0.5 to 3 |
| `trackerBackground` | `70` | How solid its background is, in percent. 0 hides it |

### Kuudra

| Setting | Default | Meaning |
| --- | --- | --- |
| `kuudraTier` | `INFERNAL` | Kuudra tier whose key and drops price a Paid Chest that doesn't show its own. There is no verdict then |
| `kuudraMandible` | `false` | You unlocked the Kuudra Mandible as a drop, with the Kuudra Follower Relic and a maxed Kuudra Teeth Plaque. See [Kuudra](how-it-works.md#kuudra) |
| `countTentacleDye` | `false` | Count the Tentacle Dye in fresh Kuudra chests. A tiny addition that most players will never see, though KISMET then shows more often. One in your chest always counts. See [Dyes](how-it-works.md#dyes) |
| `kuudraTrackerPeriod` | `SESSION` | `SESSION` or `LIFETIME`, for Kuudra |
| `kuudraTrackerTier` | `ALL` | The tiers the tracker shows: `ALL`, or tiers such as `5` or `4/5`, from 1 for Basic to 5 for Infernal |
| `kuudraArmour` | `SELL` | What armour from Kuudra's chests counts at, in the panel, its verdict, at Croesus and in the tracker: `SELL` for its auction price or `SALVAGE` for the essence it gives. See [Salvaged armour](how-it-works.md#salvaged-armour) |

### Menu and colours

| Setting | Default | Meaning |
| --- | --- | --- |
| `menuScale` | `1.0` | Size of the menu, 0.8 to 1.6. It is never larger than your screen has room for |
| `menuOpacity` | `96` | How solid the menu's window is, in percent from 50 |
| `menuAccent` | `#8E5CF2` | Colour of the menu's switches and choices |
| `menuMotion` | `FULL` | Animations in the menu: `FULL`, `REDUCED` for short fades only, or `OFF` |
| `markOpen` | `#22C55E` | Colour for a run's best chest, runs you haven't opened and the RNG meter drop to select |
| `markProfit` | `#FFAA00` | Colour for runs with a chest that makes more than `bigProfitMin` |
| `markDone` | `#DC2626` | Colour for runs with nothing left worth opening |
| `markKey` | `#38BDF8` | Colour for runs and chests that are worth a Dungeon Chest Key |

### Chat

| Setting | Default | Meaning |
| --- | --- | --- |
| `clickAnywhere` | `true` | With the chat open, a click on any empty spot presses the last button Tyche put in the chat. See [Chat buttons](features.md#chat-buttons) |
| `shortcuts` | `true` | Have `/dh`, `/f1`-`/f7`, `/m1`-`/m7` and `/t1`-`/t5`. See [Chat shortcuts](features.md#chat-shortcuts) |
