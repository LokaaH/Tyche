<div align="center">

<img src="src/main/resources/assets/tyche/icon.png" width="96" alt="The Tyche icon">

# Tyche

**Should you use a Kismet on this chest?**<br>
A client-side Fabric mod for Hypixel SkyBlock that answers right beside your dungeon or Kuudra reward chest.

![Minecraft 26.2 and 26.3](https://img.shields.io/badge/Minecraft-26.2%20%7C%2026.3-8E5CF2?style=flat-square)
![Fabric](https://img.shields.io/badge/Loader-Fabric-8E5CF2?style=flat-square)
![Client side only](https://img.shields.io/badge/Side-client_only-8E5CF2?style=flat-square)
![MIT license](https://img.shields.io/badge/License-MIT-8E5CF2?style=flat-square)

[**Install**](#install) · [**Features**](docs/features.md) · [**Commands**](docs/commands-and-settings.md) · [**How it works**](docs/how-it-works.md)

<br>

<img src="docs/images/panel.png" width="600" alt="A Bedrock chest with Necron's Handle. The panel beside it says OPEN, with the profit and the reroll limit">

</div>

> [!NOTE]
> Tyche never clicks or moves items for you. It isn't fully tested on live Hypixel yet, so please
> [report what looks wrong](#if-something-looks-wrong).

## Read it at a glance

| Verdict | What to do |
| :-- | :-- |
| 🟡 &nbsp;**KISMET** | Use a Kismet. A reroll gains coins on average |
| 🟢 &nbsp;**OPEN** | Open it. It makes coins, and no other chest of the run you looked at makes more |
| 🟢 &nbsp;**DON'T KISMET** | Don't reroll. The chest makes coins, but the panel says why it isn't the one to open, such as another that pays more |
| 🔴 &nbsp;**DON'T KISMET** | Don't reroll, but this chest loses coins |

| Line | Meaning |
| :-- | :-- |
| **Net EV of rerolling** | Coins a reroll gains or loses on average, with the Kismet paid for |
| **Profit** | What the loot is worth after tax, minus the cost of opening the chest or your Kuudra key |
| **Reroll any chest under X** | Reroll when the profit is lower than this. Kuudra also shows it before the key, which is how Discord bots give their limit |

Yellow and grey lines are things to know or do, such as a price still loading.

## Features

### At the chest

| Feature | What it does |
| :-- | :-- |
| **Reroll verdict** | Every chest a Kismet can reroll: Wood to Obsidian on F1-F7 and M1-M7, Bedrock from floor 5 up, and Kuudra's Paid Chest on all five tiers |
| **Whole-run judging** | A dungeon run has one reroll, so its chests are judged together. Look at all of them first, or pick the run at Croesus |
| **Blocked bad rerolls** | On DON'T KISMET and OPEN, clicks on the reroll feather are held back. Hold left Ctrl to reroll anyway |
| **Your own numbers** | Your loot boosts, taxes, how you buy Kismets and how you sell loot. Dyes count with your dye boosts and Vincent's picks of the year |
| **Kuudra your way** | Your key costs, the Mandible once you unlocked it, and armour at its lowest BIN or at what it [salvages for](docs/how-it-works.md#salvaged-armour) |
| **Kismet count** | Shown on the reroll feather, with those in your Dungeon Sack |

### Around the chest

| Feature | What it does |
| :-- | :-- |
| **Croesus at a glance** | A run's menu lists what every chest makes and marks the one to reroll and the one to open. The list of runs shows which still have chests and which are worth a Dungeon Chest Key. Kuudra is covered too, there and at Vesuvius |
| **Unclaimed chests** | On screen as **12/60**, with a warning before Croesus throws a run out |
| **RNG meter advice** | Outlines the drop that adds the most coins per run, says when to turn the meter off, and alerts you when your selected drop falls |
| **Profit tracker** | What your dungeon and Kuudra chests made, this session or all time, by floor or tier. It switches between the two with what you play |
| **Chat shortcuts** | `/f1`-`/f7`, `/m1`-`/m7` and `/t1`-`/t5` queue for a floor or Kuudra tier, `/dh` warps to the Dungeon Hub |

Everything in detail: **[Features](docs/features.md)**

## Gallery

<table>
  <tr>
    <td width="50%" align="center"><img src="docs/images/croesus.png" alt="Every chest's profit in a run's menu at Croesus"><br><b>Croesus</b></td>
    <td width="50%" align="center"><img src="docs/images/rng-meter.png" alt="Advice in an RNG meter menu"><br><b>RNG meter</b></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><img src="docs/images/kuudra.png" alt="A Paid Chest between the Kuudra tracker and the panel, which says OPEN"><br><b>Kuudra</b></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/menu.png" alt="The /tyche menu"><br><b>The menu</b></td>
    <td align="center"><img src="docs/images/profit-tracker.png" width="220" alt="The profit tracker"><br><b>Profit tracker</b></td>
  </tr>
</table>

## Install

1. **Get Fabric.** Install [Fabric Loader](https://fabricmc.net/use/) 0.19.5 or newer for Minecraft 26.3 or 26.2, and put
   [Fabric API](https://modrinth.com/mod/fabric-api) for that version in `.minecraft/mods`: at least 0.169.0 for 26.3, or 0.161.2 for 26.2.
2. **Download the mod.** Sign in to a GitHub account that can see this repository, open the
   [latest release](https://github.com/LokaaH/Tyche/releases/latest) and download the jar for your Minecraft version under
   Assets: `tyche-1.0.1+26.3.jar` for 26.3, or `tyche-1.0.1+26.2.jar` for 26.2. The game doesn't start with the other one.
3. **Add it.** Put it in the same `mods` folder. Delete any older `tyche` or `kismetcalc` jar there (the mod's old name), above all
   `tyche-1.1.0.jar`: that was a test build from before 1.0.0, and Fabric would load it instead. Your settings and statistics carry over.
4. **Play.** Start the game and join SkyBlock. The panel works right away.

### For exact odds, do these once

- [ ] Run `/tyche setup`, open each menu with its button and click the outlined items. It reads what boosts your chest loot.
- [ ] Open the RNG meter of each floor you play. `/rng` opens them.
- [ ] Under **Prices** in the menu, pick how you buy Kismets and sell loot. It starts with insta-buy and sell offers. With Insta-sell loot counts for less, so
      KISMET shows less often.
- [ ] If you salvage Kuudra armour, set **Armour pieces** to Salvage under Prices, Loot, and run `/tyche setup`, which reads your Cooled Forges level.

## Commands

| Command | What it does |
| :-- | :-- |
| `/tyche` or `/ty` | Open the menu, with every setting |
| `/tyche setup` | Check your loot boosts |
| `/tyche floor M7` | Set the floor when the mod can't tell. `/tyche floor auto` undoes it |
| `/tyche toggle` | Show or hide dungeons in the profit tracker. `/tyche kuudra tracker toggle` does it for Kuudra |
| `/tyche kuudra tracker` | Open Kuudra's statistics in the menu |

Drag the panel to move it, scroll over it to resize it. **Edit HUD** in the menu places everything on one screen.
Full list: **[Commands and settings](docs/commands-and-settings.md)**

## If something looks wrong

| You see | Do this |
| :-- | :-- |
| **No panel on a reward chest, or the wrong floor** | Close the chest, run `/tyche debug` and click **[Copy]**. Send that text with your report |
| **An odd verdict** | Turn on **Show the breakdown** in the menu, under Croesus, to see every price and cost behind it |
| **You play another profile** | Run `/tyche setup` once on each. The mod keeps their boosts apart |

What is still unconfirmed is under [known limits](docs/how-it-works.md#known-limits).

## More

[How it works](docs/how-it-works.md) · [Development](docs/development.md) · [Loot data](docs/loot-data.md) · [Test kit](testkit/README.md), to try the mod in singleplayer

---

<sub>Prices come from Hypixel's Bazaar API and [Coflnet](https://sky.coflnet.com) and drop chances from the
[Hypixel SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki).
The menu's layout was inspired by that of [IQ Addons](https://github.com/iqaddons/IQ). Its font is [Inter](https://rsms.me/inter/) (SIL Open Font License).
[MIT license](LICENSE).</sub>
