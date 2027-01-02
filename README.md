<div align="center">

<img src="src/main/resources/assets/tyche/icon.png" width="96" alt="The Tyche icon">

# Tyche

**Should you use a Kismet on this chest?**<br>
Tyche answers right beside your dungeon or Kuudra chest. A client-side Fabric mod for Hypixel SkyBlock.

![Minecraft 26.2 and 26.3](https://img.shields.io/badge/Minecraft-26.2%20%7C%2026.3-8E5CF2?style=flat-square)
![Fabric](https://img.shields.io/badge/Loader-Fabric-8E5CF2?style=flat-square)
![Client side only](https://img.shields.io/badge/Side-client_only-8E5CF2?style=flat-square)
![MIT license](https://img.shields.io/badge/License-MIT-8E5CF2?style=flat-square)

[**Install**](#install) · [**Features**](docs/features.md) · [**Commands**](docs/commands-and-settings.md) · [**How it works**](docs/how-it-works.md)

<br>

<img src="docs/images/panel.png" width="640" alt="An Obsidian chest. The panel beside it says KISMET, with what a reroll gains on average, and the reroll button is green">

</div>

> [!NOTE]
> Tyche never clicks or moves items for you. It isn't fully tested on live Hypixel yet, so please
> [report what looks wrong](#if-something-looks-wrong).

## Read it at a glance

| Verdict | What to do |
| :-- | :-- |
| 🟡&nbsp;**KISMET** | Use a Kismet. A reroll gains coins on average |
| 🟢&nbsp;**OPEN** | Open it. It makes coins, and no other chest of the run you looked at makes more |
| 🟢&nbsp;**DON'T&nbsp;KISMET** | Don't reroll. It makes coins, but the panel says why it isn't the one to open |
| 🔴&nbsp;**DON'T&nbsp;KISMET** | Don't reroll, but this chest loses coins |

Below the verdict:

- **Net EV of rerolling** is what a reroll gains or loses on average, with the Kismet paid for.
- **Profit** is what the loot is worth after tax, minus the cost of the chest or your Kuudra key.
- **Reroll any chest under X** is your limit: reroll when the profit is lower than that.
- Yellow and grey lines are things to know or do, such as a price that is still loading.

## At the chest

- **Every chest a Kismet can reroll:** Wood to Obsidian on F1-F7 and M1-M7, Bedrock from floor 5 up, and Kuudra's Paid Chest on all five tiers.
- **The whole run counts.** A dungeon run has one reroll, so its chests are judged together. Look at all of them first, or pick the run at Croesus.
- **The button to click is marked.** On KISMET the reroll button turns green. On DON'T KISMET and OPEN your clicks on it are held back, unless you hold left Ctrl.
- **Your own numbers:** your loot boosts, your Bazaar tax, how you buy Kismets and how you sell loot. Dyes count with your dye boosts and Vincent's picks of the year.
- **Chests you can't open** because of your class milestone say so, so you don't waste a Kismet on them.
- **Your Kismets** are counted on the reroll button, with those in your Dungeon Sack. When one or a Dungeon Chest Key is missing, a button in chat opens the Bazaar for it.

### Kuudra

Kuudra counts with your key costs, the Mandible once you unlocked it, and armour at its lowest BIN or at what it [salvages for](docs/how-it-works.md#salvaged-armour).

<p align="center"><img src="docs/images/kuudra.png" width="640" alt="Kuudra's Paid Chest. The panel beside it says OPEN"></p>

## At Croesus and Vesuvius

A run's menu lists what every chest makes. It marks the one to reroll, the one to open and a second one that is worth a Dungeon Chest Key.

<p align="center"><img src="docs/images/croesus.png" width="640" alt="Every chest's profit beside a run's menu at Croesus"></p>

The list of runs has a colour for each run:

<p align="center"><img src="docs/images/runs.png" width="320" alt="Croesus's list of runs. Most are green, three are light blue and two are red"></p>

| Colour | What it means |
| :-- | :-- |
| 🟢&nbsp;**Green** | Nothing opened yet |
| 🔵&nbsp;**Light&nbsp;blue** | A second chest is worth a Dungeon Chest Key |
| 🔴&nbsp;**Red** | Done: nothing left that is worth opening |

Your unclaimed chests are on screen as **12/60**, with a warning before Croesus throws a run out.

## RNG meters

For every floor and all six slayers, Tyche outlines the drop that adds the most coins and says when to turn the meter off. In dungeons it also alerts you when your selected drop falls.

<p align="center"><img src="docs/images/rng-meter.png" width="640" alt="Advice beside an RNG meter's menu"></p>

Beside the list of slayers you see how far each meter is, with the slayer you are on first.

<p align="center"><img src="docs/images/slayers.png" width="640" alt="The panel beside the list of slayers, with the Enderman on top and a percentage with a bar for each of the others"></p>

## Profit tracker and menu

The tracker adds up what your dungeon and Kuudra chests made, this session or all time, by floor or tier. It switches between the two with what you play.

<p align="center"><img src="docs/images/profit-tracker.png" width="275" alt="The profit tracker"></p>

`/tyche` opens the menu with every setting. **Edit HUD** there places everything on one screen.

<p align="center"><img src="docs/images/menu.png" width="640" alt="The /tyche menu"></p>

Everything in detail: **[Features](docs/features.md)**

## Install

1. **Get Fabric.** Install [Fabric Loader](https://fabricmc.net/use/) 0.19.5 or newer for your Minecraft version.
2. **Download two jars** for that version:

   | Minecraft | [Tyche](https://github.com/LokaaH/Tyche/releases/latest), under Assets | [Fabric API](https://modrinth.com/mod/fabric-api) |
   | :-- | :-- | :-- |
   | 26.3 | the jar that ends in `+26.3.jar` | 0.169.0 or newer |
   | 26.2 | the jar that ends in `+26.2.jar` | 0.161.2 or newer |

3. **Put both in** `.minecraft/mods`. Delete any older `tyche` jar there. Your settings and statistics carry over.
4. **Play.** Join SkyBlock, and the panel works right away.

### For exact odds, do these once

1. Run `/tyche setup`, open each menu with its button and click the outlined items. It reads what boosts your chest loot.
2. Open the RNG meter of each floor and slayer you play. `/rng` and `/rng slayer` open them.
3. Under **Prices** in the menu, pick how you buy Kismets and sell loot. It starts with insta-buy and sell offers.
4. If you salvage Kuudra armour, set **Armour pieces** to Salvage there too, before you run `/tyche setup`.

## Commands

| Command | What it does |
| :-- | :-- |
| `/tyche` or `/ty` | Open the menu |
| `/tyche setup` | Check your loot boosts |
| `/tyche floor M7` | Set the floor when the mod can't tell. `/tyche floor auto` undoes it |
| `/tyche toggle` | Show or hide the dungeon tracker |
| `/tyche kuudra tracker toggle` | Show or hide the Kuudra tracker |
| `/f1`-`/f7`, `/m1`-`/m7`, `/t1`-`/t5` | Queue for a floor or Kuudra tier |
| `/dh` | Warp to the Dungeon Hub |

Drag the panel to move it, and scroll over it to resize it. Full list: **[Commands and settings](docs/commands-and-settings.md)**

## If something looks wrong

- **No panel on a reward chest, or the wrong floor:** close the chest, run `/tyche debug` and click **[Copy]**.
- **An odd verdict:** turn on **Show the breakdown** in the menu, under Croesus, to see every price and cost behind it.
- **You play another profile:** run `/tyche setup` once on each. The mod keeps their boosts apart.

Then [open an issue](https://github.com/LokaaH/Tyche/issues) with the copied text or a screenshot. What is still unconfirmed is under [known limits](docs/how-it-works.md#known-limits).

## More

[How it works](docs/how-it-works.md) · [Development](docs/development.md) · [Loot data](docs/loot-data.md) · [Test kit](testkit/README.md), to try the mod in singleplayer

---

<sub>Prices come from Hypixel's Bazaar API and [Coflnet](https://sky.coflnet.com), and drop chances from the
[Hypixel SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki).
The menu's layout was inspired by that of [IQ Addons](https://github.com/iqaddons/IQ). Its font is [Inter](https://rsms.me/inter/) (SIL Open Font License).
The item textures in the pictures are Hypixel's. Tyche is not made or endorsed by Hypixel.
[MIT license](LICENSE).</sub>
