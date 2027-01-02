[Readme](../README.md) · **Features** · [Commands and settings](commands-and-settings.md) · [How it works](how-it-works.md) · [Loot data](loot-data.md) · [Development](development.md) · [Test kit](../testkit/README.md)

# Features in detail

Everything here works without setting anything up, but read [Checking your boosts](#checking-your-boosts) and
[RNG meter](#rng-meter) once: both make the verdicts more exact. For the maths see [How it works](how-it-works.md).

**On this page**

| | |
| :-- | :-- |
| **The verdict** | [What the panel shows](#what-the-panel-shows) · [One reroll per run](#one-reroll-per-run) · [Blocked rerolls](#blocked-rerolls) |
| **Around the chest** | [At Croesus](#at-croesus) · [Kismets you have](#kismets-you-have) · [Chat messages](#chat-messages) · [Chat shortcuts](#chat-shortcuts) |
| **Set up** | [Checking your boosts](#checking-your-boosts) · [Vincent's dyes](#vincents-dyes) |
| **RNG meter** | [RNG meter](#rng-meter) · [Selected drop alert](#selected-drop-alert) · [Run-end sounds](#run-end-sounds) |
| **Menu and layout** | [The menu](#the-menu) · [Edit HUD](#edit-hud) · [Moving and resizing the panel](#moving-and-resizing-the-panel) |
| **Records** | [Profit tracker](#profit-tracker) · [Kuudra tracker](#kuudra-tracker) · [Chest log](#chest-log) |

---

## What the panel shows

### Dungeons

| Line | What it says |
| :-- | :-- |
| **KISMET** | Rerolling gains coins on average. The calculator page's CONDITIONAL zone around breakeven is not used: the Net EV shows how close it is |
| **OPEN** | It doesn't, and this chest makes coins and is the best of the run's chests you have looked at. A second chest counts with its key |
| **DON'T KISMET** | Any other chest. On one that makes coins the panel says why it isn't **OPEN**, see [below](#one-reroll-per-run) |
| **Net EV of rerolling** | (fresh chest EV - Kismet price) - this chest's profit |
| **Profit** | Value of the chest's table drops, essence and guaranteed shard after tax, minus the cost shown on "Open Reward Chest". It can be negative; the Net EV then counts the chest as 0, because you can leave it closed. Once you claimed another chest of the run, the price of a Dungeon Chest Key is taken off too |
| **Reroll any chest under X** | Fresh chest EV - Kismet price. When that is 0 or less it says **Never reroll this chest**. Other chests of the run can lower it (see [One reroll per run](#one-reroll-per-run)). Where the Profit includes a key, so does this limit |

Your RNG meter is read from the game (see [RNG meter](#rng-meter)) and counted in:

- If the meter is at 100% and the chest holds that drop, the verdict is never KISMET, as on the calculator page. A full meter's drop counts
  at its normal odds, because you get it in your next chest anyway.
- Below that the higher odds count, less the meter progress that getting the drop would cost you.

### Colours

| Border and verdict | When |
| :-- | :-- |
| 🟡 Gold | **KISMET** |
| 🟢 Green | **OPEN**, or **DON'T KISMET** on a chest that makes coins |
| 🔴 Red | **DON'T KISMET**, and the chest loses some |

Nothing in the panel is red on a chest that makes coins. The Profit line is green for a gain and red for a loss. This goes for Kuudra too.

### The button to click

While the panel says **KISMET**, the chest's reroll button has the same green box that the [boost check](#checking-your-boosts) puts on the
item to click next. It is there with no Kismet left too, because the advice is the same. Any other verdict, or none, has no box, and it goes
once the reroll is used or another chest of the run is the one to reroll. Hiding the panel hides it too. The mod never clicks the button itself.

### After a reroll

Once a chest is rerolled, its panel says **ALREADY REROLLED** in white, and the run's other chests say **REROLL USED**. What is left to
decide is which chest to open, so below that come only the Profit and **Open this chest**, **Not worth opening** or the better chest of the
run, such as **Open Obsidian instead: +8.20M**. This goes for Kuudra too, with its Free Chest.

The mod says it as long as it is sure that it is the same run: in the dungeon until you leave, and at Croesus until you go back to the list
of runs, where two runs of a floor look alike.

- A chest that was opened says **DON'T KISMET** and why. One whose RNG meter drop can't be rerolled says why too, under **OPEN** when it is
  the best one.
- A Paid Chest is remembered as rerolled, even if its button doesn't say so, until you open another menu.

### Kuudra

The calculator page's T5 model, for every tier.

| Line | What it says |
| :-- | :-- |
| **KISMET** / **OPEN** / **DON'T KISMET** | **OPEN** is for a Paid Chest that makes coins, and at least as many as the Free Chest. For **KISMET** a reroll has to gain more than 5% of a Kismet's price. See [Kuudra](how-it-works.md#kuudra) for why. When it gains less than that, the panel leaves the Net EV out |
| **Net EV of rerolling** and **Profit** | The two slot items plus the guaranteed essence, teeth and shards, minus the [key cost](how-it-works.md#kuudra-keys). Essence always counts here, whatever "Count Essence" says |
| **Reroll any chest under X (Y before the key)** | Or the limit for a spare Kismet when a bought one doesn't pay for itself. X goes with the Profit. Y is what the chest's loot is worth, which is what Discord bots give their limit in |

- **Two chests:** you claim the Paid Chest or the Free Chest, so a reroll has to beat both. When the Free Chest makes more, the panel says so.
  Once you took the Free Chest, the Paid one says **Can't be opened** and its reroll is blocked, at Vesuvius and right after the fight.
- **Tier:** it comes from the key the chest asks for or the Vitality book's level. Armor doesn't show it: every tier drops the plain pieces.
  A tier you set with `/tyche kuudra tier` counts only for a chest that shows neither, and the panel says when it does or when a chest is
  another tier.
- **Kuudra Mandible unlocked?** The mod knows when `/tyche setup` finds the Kuudra Follower Relic in your Accessory Bag. Otherwise it asks
  once in the chat after your first Infernal chest, with [Yes] and [No]. The answer is kept for each profile, and is also a switch in the
  menu, under Reroll Verdict, in `/tyche setup status` and with `/tyche kuudra mandible`. Until you say yes it is off. It drops only once you own the
  Kuudra Follower Relic and maxed the Kuudra Teeth Plaque. Off, a fresh Infernal chest counts for less, so you see KISMET less often. A chest
  that holds one counts as unlocked.
- **Armour pieces** (`kuudraArmour`) count at their lowest BIN, or on Salvage at the essence and pearls that they
  [salvage into](how-it-works.md#salvaged-armour), in this chest and in a fresh one. While your Cooled Forges level isn't known, it counts
  as none and the panel says so.
- **Count the Tentacle Dye** (`countTentacleDye`, off) adds the dye to what a fresh Kuudra chest is worth. It is a small addition that most
  players will never see: 1 in 10,000 Infernal chests has one. But it is worth so much that KISMET shows more often, so over thousands of
  rerolls it pays, and over a few dozen it most likely costs you the Kismets. One that is in your chest always counts.

### Extra lines

An extra line appears only when something needs you:

- an unchecked boost or RNG meter, or a run whose score wasn't seen
- a floor or tier the mod could only guess, or one you set by hand
- a Mayor Paul override that the chest contradicts
- prices that are loading, old or failed to load
- a drop nobody lists now, or a drop without a price (which counts as 0)
- no reroll button on the screen

While prices of drops that this chest doesn't hold are still loading, the panel says whether they can change the verdict. If not, a grey line
says `12 prices still loading, the verdict stands`, and you can go by it.

### When there is no verdict

There is no verdict, and the panel says why, when it could be wrong by a lot:

- **A drop's price is still loading.** The chest would look worthless until then.
- **A drop has no price.** It counts as 0, so a KISMET could throw away something good. A DON'T KISMET stays, because the drop can only
  make the chest better. `/tyche price` gives it a price of your own.
- **The dungeon floor or Kuudra tier is a guess.** The Profit is still shown, for the one in the settings.
- **It depends on boosts the mod hasn't read.** See [Checking your boosts](#checking-your-boosts).

Loot that isn't in the chest's table, such as a new drop, counts like any other once it has a price. You get it, and a reroll would destroy it.

### The breakdown

**Show the breakdown** in the menu (`/tyche set panelDetails true`) adds how the floor was found and two groups of numbers:

- **This chest** has each drop, the essence and shards, the opening cost and a key if one is due. Together they make the Profit. Where the
  Bazaar's prices are from and how old they are stands once in the heading. A price from elsewhere says so in its own row.
- **Rerolling** has the average fresh chest, the Kismet and the profit you give up. Together they make the Net EV. Once a second chest takes
  a key, or another chest already makes coins, a fresh chest only counts with what it makes above that, and its row says so.

It is off by default. `/tyche status` says which floor or tier the last chest was
taken for, what each drop in it counted for, and its cost. Item tooltips are always drawn on top of the panel.

---

## One reroll per run

A run has one reroll for all its chests. You claim one of them, or two with a Dungeon Chest Key. So the mod remembers each chest
of the run you have looked at, and counts a reroll like this:

- Of the chests worth rerolling, only the one with the highest Net EV says **KISMET**. The others say **DON'T KISMET**, never **OPEN**, and, right under it,
  which chest to use the reroll on and what that gains: **Reroll Bedrock first: +1.20M**. A chest you opened already says so too.
- Claiming a rerolled chest means giving up the run's best other chest, or buying a key for the Bazaar price if that is
  cheaper. The reroll has to make more than that. The Net EV and the reroll limit both count it.
- It always counts a key at its Bazaar price, whether or not you have one already.
  When a **KISMET** only holds if you use a key, the panel also says `Counts on a Dungeon Chest Key:` and its price.
- A chest you bought is no longer a choice. The next one costs a key, and after two there is none left to claim.
  If the first was claimed before the mod could see it, the next chest's button tells, because it asks for a key.
- Once one is rerolled, every other chest of the run says **REROLL USED**, and which chest to open.

So the verdict of a chest can change after you look at another one. When a chest would be worth rerolling on its own but isn't
in this run, the panel says why in place of the reroll limit, such as "Your Obsidian chest already makes +8.20M".

You can't undo opening a chest, so one that makes coins says **DON'T KISMET** instead of **OPEN**, and why, when:
- another chest makes more: `Your Obsidian chest makes more: +8.20M`
- another chest could make more: `Your Emerald chest holds loot without a price`
- boosts the mod hasn't read would make another chest worth the reroll: `With every loot boost: reroll Bedrock first. Run /tyche setup`
- you already claimed two chests of the run
- your class milestone was too low for it. The panel then says only **Can't open: class milestone too low**, see [below](#runs-you-cant-open)
- prices it goes by are missing or old

There is no verdict while the price of a drop in any of the run's chests is loading, and no **KISMET** while another chest of the run
holds a drop without a price, because that chest may be the one to open.

> [!IMPORTANT]
> At Croesus the run's menu lists what is in every chest, so the mod knows them all from there. At the end of a run it only knows chests you
> have opened the menu of, so look at all of them before you reroll. It forgets them when a new run
> ends, when you pick another run at Croesus and when you change servers.

---

## At Croesus

### In a run's menu

The panel lists what every chest makes, most profitable first, before you open any of them. It is the same Profit
the chest shows once it is open.

| Mark | Meaning |
| :-- | :-- |
| **Gold slot** | The chest to reroll first |
| **Green slot** | The chest to open |
| **Light blue slot** | A second chest that pays for its key |
| Star | Some of the chest's loot isn't counted |

- Once a chest of the run was opened, every other one takes a Dungeon Chest Key. Its Profit then includes the key's Bazaar price,
  here and beside the open chest, whether you buy the key or have one.
- The chest to reroll first has a **gold slot**, and the panel says what the reroll gains: **Reroll Bedrock first: +1.20M**. It is there
  while the run's reroll is unused and one of its chests is worth it. Do that before you open anything.
- The chest to open has a **green slot**. When none is worth opening, that is the free Wood Chest. A second chest gets a **light blue** one
  when it makes more than a Dungeon Chest Key costs. After you opened one, the best of the rest is light blue if it still makes coins with
  the key. Their rows in the panel have the same colours, and light blue also marks the runs worth a key in the list of runs.
- When you click a chest, the panel and the slots stay as they are until it opens.
- Nothing is marked while the price of a drop is loading or being checked for a spike ("...") or failed to load
  ("No price"), or when another chest holds something without a price, because that drop could change which chest is best. The panel then
  names that chest.
- A star means some of the chest's loot isn't counted: it has no price, or the mod doesn't know it. Loot that
  the Bazaar lists but nobody pays for, like many cheap books, counts at 0 without a star.
- Opened chests are at the end. The Entrance has no list, because the mod has no loot table for it.

### In a Kuudra run's menu

Its Free and Paid Chest are listed the same way, at Croesus or Vesuvius. The Paid Chest's Profit has its Kuudra Key taken off,
as beside the open chest. The one that makes more has the green slot, and
the Paid Chest a gold one when it is worth a Kismet, by the same rule as beside the open chest.

Once you opened one of them, the other says **Can't open**, because a run gives you only one. Beside the Paid Chest the panel says so too,
and a reroll of it is blocked.

### In the list of runs

<p align="center">
  <img src="images/runs.png" alt="Croesus's list of runs. Most are green, three are light blue and two are red">
</p>

The colour behind a run says what is left to open:

| Colour | Meaning |
| :-- | :-- |
| **Green** | No chest was opened. A Kuudra run is green until you open its chest, then red |
| **Light blue** | One chest was opened, and another is worth a key |
| **Red** | Done: there is nothing left to open, no second chest is worth a key, or your class milestone was too low to open any |
| None | One chest was opened, and the mod can't tell yet whether another is worth a key. Mostly it waits for prices, or it hasn't seen all the run's chests. Open the run's menu once then |

A **feather** marks a run whose reroll is used. The colours can be changed under **Menu and Colours**. When you click a run, they stay as they are until its menu opens.

All colours of a page show at once, as soon as its runs are there. A page with a filter takes about a tenth of a second longer, and so does one with fewer runs than the mod knows of.
While newer prices load, each run keeps its colour, also when you open the list or the game again. It changes once the new prices say something else. After a day without new prices it goes out.
A run that had no colour before gets it as soon as the prices that are still missing can't change it any more.

### Runs worth a key

These are light blue instead of red: you claimed one chest, and another would pay for its Dungeon Chest Key. If the run's
reroll is unused, that counts too: a chest that pays for both the Kismet and the key makes the run light blue. Open the run's menu to see which
chest it is.

- **Profit needed for a key** (`keyMinProfit`) in the menu's settings is what the chest has to make on top of the key's price. At 0,
  any profit will do. It also decides which second chest is light blue in a run's menu. Reroll verdicts don't use it.
- The mod only knows chests it has seen, so open a run's menu at Croesus before you claim its first chest, or look at its chests at the end of the
  run. A claimed run without a colour is one whose other chests weren't all seen, or hold something whose price is missing or loads for the first time.
- The profit uses today's prices, not those from when you looked.
- With **Highlight runs worth a key** off, a run is red after its first chest.
- Runs have no number, so the mod tells them apart by floor, party, time and place in the list. When two could be the same one, it
  forgets their chests, and neither has a colour. That mostly takes a run that you did without the mod, within about an hour of others of the same floor and party. Opening the run's menu again brings the colour back.

### Runs you can't open

With too low a class milestone at the end of a dungeon, the game shows you the run's chests and what is in them, but opens none. Their items in the run's menu then end with
"Class milestone too low!", and a click on one is answered in the chat.

- In the run's menu every such chest says **Can't open**, no slot is marked, and the panel says why: **Can't open: class milestone too low**.
- Beside an open chest the panel says the same. There is no verdict, and its [reroll is blocked](#blocked-rerolls), because a Kismet would be wasted on it.
- In the list of runs such a run is red, like one that is done. The list itself doesn't say it, so a run stays green until you opened its menu once, or tried to open a chest.
- It still counts as unclaimed, as it does for Hypixel, and takes up one of the 60 places. But no warning is about it, because there is nothing in it to lose.
- It only goes for that one run. Another of the same floor and party has its own colour.

### Unclaimed runs

They are counted on screen, as a gold-banded chest with **12/60**. Croesus keeps 60 runs for 72 hours,
dungeon and Kuudra runs together, so the count is of both wherever it shows.

**Where it shows**

- It shows anywhere on SkyBlock. To have it only in some places, turn off the others in the menu, under Croesus: the Dungeon Hub,
  dungeons, Kuudra and everywhere else each have their own switch below **Show unclaimed chests**. The screen where you move it always shows it.
- Drag it in your inventory, in Croesus's menus or beside a reward chest, and scroll over it to resize it. **Edit HUD** in the
  menu moves it too. Beside a chest and in the inventory it steps aside for the menu and the panel.
  What other mods add there, such as a search field, lies on top of it. The same goes for the profit tracker.

**How it counts**

- The count comes from Croesus's list and from "Unclaimed chests" in the Dungeon Hub's tab list, whichever was read last. Runs you
  finish and claim in between are added and taken off. It is `?/60` until the mod has seen one of the two.
- With more than 28 runs the list has several pages. Turn them all once, and the count is exact from then on. Until then it follows the
  Dungeon Hub's tab list, or has a plus, as in `12+/60`, when that wasn't seen yet.
- Vesuvius lists the Kuudra runs of the same 60, with the same colours and count. Opening his list puts the Kuudra part of the count right, and
  leaves the dungeon runs as they are.

**When it turns amber**

- Opened runs take up places too, so what matters is where your oldest unclaimed run is in his list. From number 55 on, the
  count turns amber, the panel beside the list says which number it is, and a chat message after each run says how many more push it out.
- It is also amber when the oldest unclaimed run has less than 12 hours left. The panel beside the list then says how many.

### Turning these off

Each can be turned off under **Croesus** in the menu's settings (`croesusProfits`, `croesusRuns`, `croesusKeys`, `croesusCounter`,
`unclaimedShown`). Hiding the panel hides everything but the count on screen and the chat message.

---

## Kismets you have

The reroll feather of a chest shows how many Kismet Feathers you have, in your inventory and your Dungeon Sack together. It is red at 0, and
goes away once the reroll is used.

> [!TIP]
> Hypixel shows what is in a sack only in the sack's menu, so **open your Dungeon Sack once**.

Until then the number has a plus, such as "3+": those are in your inventory, and the sack may hold more. After that the mod follows Hypixel's
"[Sacks]" chat messages. A reroll takes one off the number at once, although Hypixel's message about it comes up to half a minute later. If
you turned those messages off, open the sack again after you put Kismets in or take some out. Every SkyBlock profile has its own sack, so open
it once on each. A Kismet you get within half a minute of looking into the sack, other than on the Bazaar, such as in a trade, can make the number
wrong until you open the sack again.

The menu shows the same count at the top of **Prices**. The **Bazaar** button beside it sends `/bz Kismet Feather` for you, which opens the
feather in the Bazaar, where you buy as many as you like. Hypixel needs an active Booster Cookie for that command.

To hide it on the feather, turn off **Count your Kismets** in the menu, under Croesus (`kismetCount`). Hiding the panel hides it too.

---

## Blocked rerolls

While the panel says DON'T KISMET, OPEN, ALREADY REROLLED, REROLL USED or that the chest can't be opened, clicks on the reroll feather are held back and the panel says so.

Hold **left Ctrl** while clicking to reroll anyway. The key is **Reroll Anyway** under Tyche in Options > Controls > Key Binds. It can share a
key with sprinting, because it only works in menus.

**Nothing is blocked while the verdict isn't certain:**

- the floor or tier is a guess
- prices that could change it are loading
- prices failed to load
- boosts the mod hasn't read could turn it into a KISMET

> [!IMPORTANT]
> An unread RNG meter does **not** stop the block, though it can do the same. While the
> panel says "For exact odds, run ...", do that first: run `/tyche setup`, and open that floor's meter with `/tyche rng open M7` or `/rng`.

Nothing is blocked while the panel is off either. To turn blocking off, use **Block bad rerolls** in the menu's settings or
`/tyche set blockRerolls false`.

---

## Checking your boosts

Run `/tyche setup` once. A panel lists the five menus to read, and each one you haven't done has a button that opens it. In each menu
the item to click next is outlined, and the mod reads the rest. A page counts once all of its items are there, which is at once for a full
page and takes about a quarter of a second for the last one, so that an item that arrives late isn't missed. If you turn a page before
that, it asks you to go back.

Until then a Paid Chest's Crimson Essence counts without its bonus, which can make the Free Chest look better than it is beside it. The
Kuudra run's menu and the open chest say so with **For exact profits, run /tyche setup**, also once the reroll is used.

The panel stays beside the open menu, so you go on to the next one with its button, without closing the menu first. It names the next
step, but you can take them in any order. Only the panel's buttons open a menu. All other clicks go to the menu as usual.

### Getting to the shops

| Step | How you get there |
| :-- | :-- |
| Community Shop | **Call** calls Elizabeth on your Abiphone (`/call elizabeth`). If she doesn't answer, or nothing happens for 5 seconds, the panel suggests **Warp**, which takes you to her (`/warp elizabeth`). You can also use that at once |
| Essence Shop Tasks | **Open** opens your SkyBlock level (`/sblevels`), which lists the perks of every Essence Shop. Click the two outlined items: **Ways to Level Up**, then **Essence Shop Tasks**. No command opens that menu directly |

After the warp chat says to talk to Elizabeth, with a button to warp again, and she gets a light blue outline that shows through walls. Only you
see it, and it goes away once her shop opens or the check ends. The mod never walks for you.

### Ending and continuing

The check ends by itself when all five menus are read. **Stop** in the panel ends it and leaves the menu open. Closing the menu ends it
too, and so does opening another of these menus yourself instead of the next one, or not getting to the next one within 2 minutes. From then on the
menus show no panel and every click works as usual. **[Continue]** in chat or `/tyche setup continue` goes on where you were, and `/tyche setup`
starts from the beginning. A click on any empty spot in the open chat presses **[Continue]** too, but only for 5 seconds and
once per step: if you stop the check again before it has read another menu, you have to click the button itself.

It works like the Magic Find guide in SkyblockOverhaul. Magic Find itself is not
read, because reward chests don't use it.

### What it reads

| Menu | What it reads | What it changes |
| --- | --- | --- |
| `/accessories` | Treasure Talisman, Ring or Artifact, in the bag or in your inventory | Dungeon chest quality +1%, +2% or +3% |
| `/accessories` | Four-leaf Clover, Bucket of Dye | Dye odds +4% and +1% |
| `/attributemenu` | Catacombs Box, Echo of Boxes, Echo of Echoes | Dungeon chest quality, up to +13 |
| `/attributemenu` | Essence of Crimson, Echo of Essence, Kuudra's Box | Crimson Essence and extra Kuudra Teeth |
| `/attributemenu` | Pity | RNG meters fill up to 10% faster |
| `/attributemenu` | Miracle Chance | Dye odds up to +1% |
| `/pets` | Kuudra pet (it works without being summoned) | Up to +20% Crimson Essence |
| Community Shop (Elizabeth), Account & Profile Upgrades | Bazaar Flipper level | Bazaar tax: 1.25%, 1.125% or 1%. It is written to `bzTaxPct`. Any item you open in the Bazaar says it too |
| `/sblevels`, Ways to Level Up, Essence Shop Tasks. Malik's Undead Essence Shop says it too | Boss Luck | Dungeon chest quality +1, +3, +5 or +10 |
| `/sblevels`, Ways to Level Up, Essence Shop Tasks. Frozen Alex's Ice Essence Shop says it too | Cooled Forges | What Kuudra armour counts at when you [salvage it](how-it-works.md#salvaged-armour) |

The quality formula and the way a chest spends its quality on loot come from the wiki's Dungeon Reward Chest page, with its bonus for an
S+ run only when yours was one ([more](how-it-works.md#what-a-fresh-chest-is-worth)). From the wiki's quality costs and weights the mod works
out each item's chance at your exact quality, and scales the loot table by it. The same maths reproduces the wiki's "no bonuses" and "S+ max
bonuses" columns. The menus are also read whenever you open them yourself.

A Refractive Paint Palette adds another 1% to the dye odds for good once you used it up. No menu is known to show that, so the check asks once
when it is done, with [Yes] and [No]. Without an answer it counts as not used. `/tyche setup palette yes` changes it, and so does its row in
the menu. If you ran the check before the mod read dye boosts, everything it read stays, and **Run setup** in the menu says that they are
missing.

### A boost that was read wrong

When you open a run's menu at Croesus, the mod checks whether its chests fit the boosts it has saved ([how](how-it-works.md#checking-your-boosts)).
If they don't, it says so in the chat, such as **Boost read wrong: this run's chests fit a Treasure Artifact, but I have none saved. Open every page of
your Accessory Bag.** It says that once for each wrong reading and never changes a boost by itself. The button at the end opens the bag. Only a click on
the button itself does that, not one beside it.

### Unread boosts and profiles

A boost that wasn't read counts as one you don't have. The mod also works out the verdict as if you had all of them. When that would be a
KISMET, the panel says so, such as **With every loot boost: KISMET, +310K. Run /tyche setup**, and the reroll isn't blocked. **Run setup** in the
menu, under Reroll Verdict, does the same as `/tyche setup`.

- Every SkyBlock profile has its own boosts, so run the check once on each. What it read stays saved, so run it again only after an upgrade.
  The mod switches with you.
- Your Bazaar Flipper level is the same on all profiles of an account.
- Boosts read by an older version of the mod go to the first profile you play.
- The boosts, the Emissary's key prices and the Kismets in your sack are kept for each profile, in `config/tyche-profiles.json`.

`/tyche setup status` shows what was found and `/tyche setup stop` ends the check.

### Vincent's dyes

Each SkyBlock year, which lasts 5 days and 4 hours, Vincent picks three dyes that drop 2 or 3 times as often for everyone. The mod works out
which ones, and counts that for the Livid, Necron and Tentacle Dye ([more](how-it-works.md#dyes)). The menu and `/tyche setup status` show
this year's. Whenever you open `/dyes`, the mod reads them there too, and what it shows always wins.

---

## RNG meter

<p align="center">
  <img src="images/rng-meter.png" alt="Advice in an RNG meter menu">
</p>

The mod reads your RNG meters itself, so there is nothing to type in. What follows is about the dungeons' meters.
[Slayer meters](#slayer-meters) work the same, with a few differences.

- Opening `/rng` or a floor's RNG meter menu gives it the exact score, the selected drop and the score each drop needs.
- Selecting or resetting a drop counts from Hypixel's chat line, even when you close the menu right after the click.
- Between visits it adds finished runs from the end-of-run chat: all of an S+ score, 70% of an S score, and up to 10% more
  with the Pity attribute, which `/tyche setup` reads. When your selected
  drop falls, it takes the drop's score off as the run ends, by [its sound](#selected-drop-alert). If it missed the sound, it does so at
  the "RNG METER! Reselected ..." line when you claim the chest, unless you opened the meter after the run. The next menu visit replaces the estimate.
- It is saved per SkyBlock profile in `config/tyche-meters.json`.
- The menu lists every floor's meter under **RNG Meter** › **Your meters**. Click a floor's button there, such as **F7**, to open
  that meter.

### Which drop to select

In a floor's meter menu the panel names the most profitable drop and outlines it. That is the one for which the meter adds
the most coins per run: the extra copies per run times what one [adds to a run](how-it-works.md#rng-meter-advice), which counts the chest's
cost and what the run's chests make without it. It goes by average prices over the last 7 days, so a price spike or crash doesn't change the
pick; chests are still judged by current prices.

**With the wrong drop selected** the panel and the chat say only two things: deselect it, and which drop to focus on.

- The panel outlines Hypixel's **Reset RNG Drop** button in amber, or the wrong drop itself if the menu has no such button. When the right
  drop can be selected now, it is outlined in green.
- A drop is wrong when another one earns over 10% more per run, so a drop that is about as good as the best is left alone.
- Once the mod called a drop wrong, a small price change doesn't bring it back.
- A drop without a price is left alone too, and the panel says so.

### Going for the dye

Two switches, both off by default, make the advice always go for a dye, whatever the other drops earn and also without a price for it:
**Prefer Livid Dye** (`preferLividDye`) on M5 and **Prefer Necron Dye** (`preferNecronDye`) on M7.
The other floors have no dye and keep their most profitable drop.

**Prefer slayer dyes** (`preferSlayerDyes`) does the same for the slayers you tick. All six have a dye: Matcha (Zombie), Brick Red (Spider),
Celeste (Wolf), Byzantium (Enderman), Sangria (Vampire) and Flame (Blaze).

**Prefer McGrubber's Burger** (`preferBurger`), on the menu's **Slayers** page, makes the Vampire's advice always go for the burger, which can't be sold and so is
never picked otherwise. If you tick the Vampire's dye too, the burger comes first. Turn it off once you have eaten all 5.

**Keep dyes selected** (`keepDyeSelected`) is for when you only want one. The advice then never says to deselect a dye while its meter fills.
Deselecting it past [some point](#when-to-turn-the-meter-off) brings more dyes over many runs, but none before the meter is full. It counts for
the dyes of M5, M7 and the slayers. Kuudra has no RNG meter, so there is nothing to select for its Tentacle Dye.

### When to turn the meter off

A selected drop's weight rises to at most 3x as the meter fills, but getting it before the
meter is full empties the meter. With nothing selected the score still builds up. So past some point (about 55% for Necron's
Handle, later for commoner drops) it pays to deselect the drop, let the meter fill, and select it again for the guaranteed
drop.

The mod works that point out for each drop and tells you in chat after every run while the drop should be off, and again when the
meter is full. A wrong drop is repeated after every run too. The lines have a chat button that opens that floor's meter (`/rng cata M7`), and the
first of a kind comes with a ding and a title on screen.

| Command | Turns off |
| :-- | :-- |
| `/tyche set rngAlerts false` | The ding and title |
| `/tyche set rngMessages false` | All of it |

The number of runs left goes by your recent scores and your Pity level. Until Pity has been read, the panel asks you to run
`/tyche setup`.

> [!NOTE]
> The advice assumes that you claim one chest per run and doesn't count Kismet rerolls.

Required scores are worked out from the drops' [weights](loot-data.md) and
replaced by the ones in your own menu. That one shortens them, as in "8k", so there the mod only takes a number that contradicts the one it has.

### Slayer meters

The Zombie, Spider, Wolf, Enderman, Vampire and Blaze Slayer meters get the same advice: the best drop outlined in the
meter's menu, when to turn the meter off, the chat lines, and a row for each on the menu's **Slayers** page. `/rng slayer`
opens them, and so does `/tyche rng open zombie`.

**The list of slayers** shows how far all of them are:

<p align="center">
  <img src="images/slayers.png" alt="The panel beside the list of slayers, with the Enderman on top and a percentage with a bar for each of the others">
</p>

- **On top** is the slayer whose quest is in your sidebar, else the one you did last, and before your first quest the one closest to done. It has the
  selected drop, a bar, the XP in the meter and about how much is left.
- **The others** have a line each with a thin bar below it, the closest to done first. A full meter says **Ready** and its bar is green.
- A meter with nothing selected, or with a new drop the mod doesn't know, shows its XP without a bar and comes last.

In a slayer's own menu:

- The best drop is the one for which the meter adds the most coins per boss at average prices. Every slayer drop is rolled on its own and has no
  chest to pay for, so one more counts for all it sells for.
- **Tier:** higher tiers drop more and fill the meter faster, and some drops need them. The mod goes by the tier of your last quest, which it
  reads in the sidebar, and by the highest tier until then. The panel names the tier it counts with.
- **Magic Find** changes when to turn the meter off. The mod takes it from the chat line of your last rare slayer drop, and counts none until then.
- **Slayer Level:** a drop that your level doesn't allow yet is never the best one. Until a quest showed your level, the panel says from which
  level its pick drops, if that is above 3.
- After a boss it takes your stored XP from the chat. Bosses below tier III don't fill the meter, so nothing is said after them.
- A wrong drop, or a meter to turn off, is repeated every 10 bosses and not after each.
- **Unfanged Vampire Part** can't be sold, so it counts as the Vampire Dentist Relic it crafts, after tax. The 8 Bloodbadges that this takes cost no
  coins: neither they nor what they are made of can be bought or sold. Without a price for the relic the part has none either. To set one yourself, set the relic's.
- **McGrubber's Burger** can't be sold either and crafts nothing, so it counts as earning nothing: with it selected, the advice is to go for the most
  profitable drop, unless you turn on [the switch](#going-for-the-dye) that goes for it. How far the meter is for it shows either way.
- For the Vampire's two Enchanted Book Bundles the book in them
  counts. Both have the same name in chat, so after you picked one the mod only knows which when it sees the menu.
- There is no alert for a selected slayer drop, because the chat names it anyway.

**Slayer meter advice** (`slayerMeters`) turns all of this off and leaves the dungeons' meters as they are: no panel or outlines in the slayers'
meter menus, no chat lines after a boss, and no rows for them in the menu. The mod still keeps their XP up to date, so that the advice is right when you turn it on again. While it is on, the chat lines go by the same switches as
the dungeons', on the **RNG Meter** page.

### Selected drop alert

When your selected drop falls, the mod says so as the run ends, before you open a chest: "Necron's Handle dropped, check your
chests", with a ding and a title. It goes by the note block sound that Hypixel plays for it right before the score.

The sound is checked against live runs on F6 only, so a missing alert doesn't mean that the drop isn't there. The mod also
takes the drop's score off your meter at that moment, as Hypixel does.

The mod only checks sounds in a dungeon, from the boss's first chat line until half a second after the score. If it hasn't read which drop
you selected, it says "Your RNG meter drop fell" instead.
`/tyche set rngDropAlert false` turns it off.

### Run-end sounds

If the alert is wrong or missing, a record of the sounds shows why.

1. Turn on `/tyche set recordRunSounds true` and play a few runs. For each, the mod notes the sounds from 8 seconds before to 5 seconds
   after the score: name, pitch, volume, and whether the server sent it or something on your computer played it. It adds how full the meter
   was and what the chests you open in the dungeon held.
2. Use `/tyche sounds` and click **[Copy]** to put it all on the clipboard.

The last 20 runs are kept in `config/tyche-sounds.json`, and nothing is sent anywhere. While it is on, it listens all the time, so turn it off
again afterwards.

---

## Chest log

The chances of drops come from the wiki, and so does what each drop adds to a chest's cost. If you want to
help test both, turn on **Log your reward chests** in the menu under Advanced, or `/tyche set chestLog true`. It is off until you do, and while
it is off nothing is noted and there is no file.

Every reward chest you see then becomes a line in `config/tyche-chests.csv`, which any spreadsheet opens:

- time, floor, chest and score
- your loot boosts
- the selected RNG meter drop and its progress
- the loot, the cost, and which rule that cost follows

A cost that no rule explains says so. What the mod didn't see stays empty. A chest is written once, and once more after a reroll. Chests of a
run at Croesus count too.

The file stays on your computer and is never sent anywhere. `/tyche log` says how many chests are in it and opens it. Delete it whenever you like.

At 5 MB, about 20,000 chests, the file is full. It then becomes `tyche-chests-old.csv`, in place of the full one before it, and a new one
begins. `/tyche log` counts the chests of both and opens the newer one.

---

## The menu

<p align="center">
  <img src="images/menu.png" alt="The /tyche menu">
</p>

`/tyche` or `/ty` opens it where you left it. Every change is saved at once.

### Finding your way

- **Search:** start typing anywhere in the menu. It looks through the names and explanations of every setting, folded groups and the commands.
  Results are under their page and heading, with those whose names match first. Click a heading to go there, or a folded group to open it.
- **Headings:** the buttons under a page's title go to its headings, so you don't have to scroll. A short page has none.
- **More about a setting:** point at one with an ⓘ beside its name.
- **Categories:** General, Reroll Verdict, Prices, Croesus, RNG Meter, Slayers, Profit Trackers, Menu and Colours and Advanced. Settings that belong to a switch show
  below it while it is on, and the arrow beside the switch folds them away without changing them. One that does nothing because of another setting is grey and says which; click it to go there.
- **Back to a default:** the small arrow beside a changed setting that has more than two values, or right-click any setting. **Reset category** at the top and **Reset all settings** under Advanced
  count down from 3 after the first click and take a second one only then. Both can be undone right after. **Reset category** on Reroll Verdict includes your Bazaar tax, and on
  Prices it leaves the item prices you fixed alone. Those have **Clear all** below them.

### What's on the pages

| Page | What it has |
| :-- | :-- |
| **General** | The switch for all panels, the drag button, the chat shortcuts and buttons, and the list of every command |
| **Reroll Verdict** | The loot boost setup and what it found, with your Bazaar tax and the Kuudra Mandible, what counts in a verdict, and the floor and Kuudra tier to assume |
| **Prices** | How many Kismets you have and their price, live or the last one known with its age, how you buy Kismets and sell loot, what Kuudra armour counts at, what Kuudra's keys cost, and prices you fix for an item |
| **Croesus** | The reroll block, the Kismet count on the feather and the panel beside reward chests, the colours in the list of runs, and the unclaimed chests |
| **RNG Meter** | The reminders, which dyes to go for and every floor's drop, progress and score |
| **Slayers** | The switch for the advice on slayer meters, which dyes to go for, the one for the burger, and every slayer's drop, progress and XP |
| **Profit Trackers** | The statistics, one page for **Dungeons** and one for **Kuudra**, below them how the tracker on screen looks, and at the end the resets |
| **Menu and Colours** | The menu's size, opacity, accent colour and animations, and the colours of the marks on slots |
| **Advanced** | The logs, how often prices are refreshed and where they come from, and copying, pasting or resetting all settings |

### Sharing and looks

- **Your settings as text:** **Copy** and **Paste** under Advanced, to keep them or share them. Fixed prices go along. The addresses of the price sources and
  whether you unlocked the Kuudra Mandible don't. Your own Bazaar tax stays too, once your Bazaar Flipper level was read.
- **Menu and Colours**, in the sidebar, sets the menu's size, opacity, accent colour and animations, and the colours of the marks at Croesus
  and in RNG meters. The mod's chat messages have the accent colour too.
- A warning in the chest panel that is about a setting turns white under the mouse. **Click it** to open the menu there. That closes the chest.

### Edit HUD

**Edit HUD** in the menu shows the chest panel, the profit tracker and the unclaimed chests where they will be, around a sample chest.
The tracker is there in full, also with **Slim bar while playing** on.

| Do this | To |
| --- | --- |
| Drag | Move it. It snaps to the chest, the others and the middle of the screen |
| Scroll | Resize it |
| Arrow keys | Move the selected one by a pixel, or by 10 with Shift |
| C, R | Centre it, or put it back where it started |
| Right-click | Open its settings |
| G, S | Turn the grid or the snapping on and off |
| Ctrl+Z | Undo |

---

## Moving and resizing the panel

| To | Do this |
| :-- | :-- |
| Move it | Hold left click on the panel to drag it, and let go to drop it. The position is saved. **Drag button** in the menu changes that to any key or mouse button, for the profit tracker and the unclaimed chests too |
| Resize it | Scroll over the panel to make it bigger or smaller (0.5x to 3x) |
| Place everything at once | Open **Edit HUD** in the menu. It has the panel, the profit tracker and the unclaimed chests on one screen, without needing a chest. See [Edit HUD](#edit-hud) |
| Use commands | `/tyche overlay scale 1.5`, `/tyche overlay left`, `/tyche overlay right`, `/tyche overlay at <x> <y>` and `/tyche overlay reset` |

When there is little room beside the chest, long lines wrap and the text shrinks so that the panel doesn't cover any slots.

Clicks on the panel never reach the chest screen, so they can't take an item or count as a click outside the chest.

---

## Profit tracker

<p align="center">
  <img src="images/profit-tracker.png" alt="The profit tracker as it is with the inventory open">
</p>

A small panel on screen adds up what your dungeon chests made: net profit, runs, chests, rerolls and, once you used one, what your Kismets cost, on
F1-F7 and M1-M7. It does the same for [Kuudra](#kuudra-tracker), whose statistics are apart from those of the dungeons.

### Dungeons or Kuudra

The tracker shows one of the two at a time and switches by itself:

1. **To the chest you look at**, when you open a reward chest or a run's menu at Croesus or Vesuvius.
2. **To what you play**, when you enter a dungeon, a Kuudra fight or the Forgotten Skull.
3. **Otherwise it stays**, so in the Dungeon Hub and in Croesus's list of runs it shows what you did last, also after a restart.

Its name is at the top. With your inventory open, **the arrow button** beside it switches to the other one. What you pick stays until you open a reward chest or play something again.
Both have one place, size, opacity and look. If you had only Kuudra's tracker on in an earlier version, it starts with how that one looked.

**Show Dungeon Tracker** and **Show Kuudra Tracker**, on the Profit Trackers page, turn either off, or both. The tracker is gone while it would show one that is off, and still counts.
With Kuudra off, for example, that is so in the Forgotten Skull and in Kuudra's menus, and in the Dungeon Hub after them, until you open a dungeon chest or a dungeon run's menu at Croesus, or enter a dungeon.
With only one on, it has no arrow button.

### Using it

- **Open your inventory in the Dungeon Hub, in the Forgotten Skull or after a run** to use its buttons: the arrows for Dungeons or Kuudra, Session or Lifetime, all floors or Normal (F) or Master Mode (M) and the ones you pick, and the arrow for Reset Session.
  A click on the arrow does so at once. Rest the mouse on it and **Reset Session** unfolds beside it, which you can click too.
  The arrow isn't there while Lifetime is picked. The other buttons stay where they are while you pick, whether or not what you pick has a line for Kismets.
  Changing what it shows only changes what is shown, never what was counted.
- **Hold left click on it to drag it, and scroll to resize it**, with your inventory open there, in Croesus's menus and beside
  a reward chest. Let go on the chest or the chest panel, it goes to the nearest free place. **Edit HUD** in the menu does that anywhere.
- **Pick several floors** by clicking each one, and click it again to take it away.
  They are all Normal or all Master Mode. **All** adds up every floor of both.
- **Slim bar while playing** in the menu makes it one thin line, with only the profit and counts, until you open your inventory or a chest.
  Which period and floors the tracker covers shows with your inventory open. **Edit HUD** always shows all of it.
- **Only in chest menus** in the menu keeps it to Croesus's and Vesuvius's menus and reward chests. Its buttons are there then.
- **Right-click it** to open its page in the menu, beside a chest too. That closes the chest or your inventory.
- **`/tyche toggle`** shows or hides dungeons in it, and `/tyche kuudra tracker toggle` Kuudra.
- **Profit Trackers** in the menu has the same choices, the loot and chest costs behind the profit, both resets and the size. **Dungeons** and **Kuudra** at its top
  pick whose statistics it lists, and leave the tracker on screen as it is. `/tyche tracker`
  opens it. **Tracker opacity** there makes the background fainter or more solid, down to hidden. The unclaimed
  chests have a slider of their own. While you drag one of those sliders, the menu fades and shows how it will look.
- **To erase the lifetime statistics**, use `/tyche tracker reset lifetime` or **Reset lifetime** on its page. Both ask first.

### Where it shows

It shows in the Dungeon Hub and the Forgotten Skull, beside an open reward chest, in the menus about Kuudra's runs, and from the end of a run (when its score is in chat) or fight until
you leave that lobby. During a run or fight it is hidden. Beside a chest
and in Croesus's menus it moves aside or shrinks so that it covers neither the menu nor the panel beside it. It counts everywhere, whether it is shown or not.

### What counts

| What | When and how it counts |
| :-- | :-- |
| **A chest** | Once, when Hypixel says in chat that you bought it ("BEDROCK CHEST REWARDS"). Looking into a chest, opening it again or rerolling it adds none. Wood to Bedrock all count |
| **A run** | When you buy its first chest, after the run or at Croesus, so a run without one isn't counted. A chest that asks for a Dungeon Chest Key is its run's second, so it adds no run |
| **A reroll** | When Hypixel says "You used a Kismet Feather!", or when the feather changes to "already rerolled", also if you never buy the chest |

- **Profit** is the loot you kept, after tax, minus what the chests cost (with a Dungeon Chest Key where one was needed) and
  every Kismet used. It follows your [price settings](commands-and-settings.md#settings). Each price is taken at that moment and never changes later.
  **How you sell loot** is the exception: the tracker notes what each drop from the Bazaar makes with a sell offer and with an insta-sell, so when you switch, the whole profit
  switches too. Loot from before the tracker noted both stays at the one price it was counted at.
  Kismets and keys count at the Bazaar price even if you got them another way.
- **A High Class Archfiend Helmet** doubles or deletes items as you claim them. The tracker corrects the profit about a second later. Dyes aren't corrected.
- Something the Bazaar has no price for, such as a book nobody trades, counts as 0. If a price hasn't loaded, or is over half an hour
  old, the tracker leaves it out and adds it once it loads. It asks for it for half an hour, and takes it from a later load for up to a day.
- **A star after the profit**, as in `+2.10M*`, means that something isn't in it: loot, a key or a Kismet without a price, or a chest whose
  contents or cost the mod never saw. The last line says how many things that is, and `/tyche status` does too. The star goes away once
  every missing price has come. Missing loot makes the profit shown too low, a missing key or Kismet makes it too high.
- A chest whose floor isn't known counts under All Floors only. The Entrance isn't counted.

### Session and Lifetime

Session means since Minecraft started. Lifetime is saved in `config/tyche-tracker.json`, and covers every account and profile
you play with this Minecraft folder. It is written in the background, so a slow disk doesn't hold up the game. If that file is damaged it is kept aside and not overwritten. Resetting Lifetime copies it to
a `tyche-tracker-before-reset` file of its own first.

---

## Kuudra tracker

The same for Kuudra's chests: net profit, runs, Paid Chests claimed, rerolls, and what the keys and Kismets cost, on all five tiers. It is the
[profit tracker](#profit-tracker) with **Kuudra** picked, by you or [by itself](#dungeons-or-kuudra), and has statistics of its own. What isn't said here is as for the dungeons.

### Its choices

- **Pick tiers** instead of floors: T1 is Basic and T5 Infernal.
- **Profit Trackers** in the menu, with **Kuudra** picked at its top, has the same choices and both resets. `/tyche kuudra tracker` opens it there, and so does a right click on the tracker while it shows Kuudra.

### What counts for Kuudra

- **A run** counts when you claim its Free or its Paid Chest, whether after the fight or days later at Croesus or Vesuvius, and only once. You can
  claim one of the two, so a run is also a chest. A fight whose chests you leave counts nothing until you claim one.
- **The key** counts with the Paid Chest, which is what it unlocks, and not when you join the fight. The Free Chest takes none. It costs what the
  panel says: your own cost, or [the calculated one](how-it-works.md#kuudra-keys) once its materials have live prices.
- **A reroll** and its Kismet count when it is used, also if you then claim the Free Chest.
- **A Wheel of Fate** that you use on the chest's **Reroll Shard** button counts once the shard has changed, at what one costs on the market. The
  tracker then has a line for **Wheels**.
- **Loot** counts just as in the panel beside the chest: after tax, essence always, with your pet's and attributes' bonus on top of what the
  chest shows. If the tier can't be told, the key is left out and the profit has a star.
- **Armour pieces** count at their lowest BIN or at the essence they salvage into, by the setting of that name under Prices, Loot. The panel, its
  verdict and Croesus follow it at once, this tracker from the next chest you claim. For Salvage, run `/tyche setup`, whose last step reads your
  **Cooled Forges** level. See [Salvaged armour](how-it-works.md#salvaged-armour).

### Saved statistics

Each SkyBlock profile has its own statistics, session and lifetime alike. A reset is only for the profile you are on. They are saved in
`config/tyche-kuudra-tracker.json`, and a lifetime reset copies that to a `tyche-kuudra-tracker-before-reset` file first.

---

## Chat messages

What the mod says in chat starts with **[TY]** in the menu's colour. Drops have the colour of their rarity on SkyBlock, and green, amber and red are
only on the words that carry the news. An underlined word in brackets, such as **[Switch]**, can be clicked. Hold the mouse over it to see what it does.

### Chat buttons

You don't have to aim at a button such as **[Deselect]** or **[Select]**: open the chat and click any empty spot, and the newest one is pressed.

- It works once for each button, and for a minute after it came.
- **[Continue]** after a stopped boost check gets only 5 seconds, and only one such click until the check has read another menu. Else it would keep coming back.
- It does nothing while you have typed something.
- Where a line has two buttons, such as Yes and No, or one that erases statistics, you have to click the button itself.

When the game refuses a chest because you have no Dungeon Chest Key, or a reroll because you have no Kismet Feather, a **[Buy one at the Bazaar]** button
comes right below its message, once for each try. It sends `/bz Dungeon Chest Key` or `/bz Kismet Feather` for you, which opens the Bazaar. You buy it there
yourself. Hypixel needs an active Booster Cookie for that command. Kuudra Keys get no button, because the Bazaar doesn't sell them.

**Click anywhere for a chat button** in the menu, under General (`clickAnywhere`) turns it off.

---

## Chat shortcuts

| Command | Takes you to | Sends |
| --- | --- | --- |
| `/dh` | The Dungeon Hub | `/warp dungeon_hub` |
| `/f1` to `/f7` | The Catacombs, Floor I to VII | `/joininstance CATACOMBS_FLOOR_ONE` ... `SEVEN` |
| `/m1` to `/m7` | Master Mode, Floor I to VII | `/joininstance MASTER_CATACOMBS_FLOOR_ONE` ... `SEVEN` |
| `/t1` to `/t5` | Kuudra: Basic, Hot, Burning, Fiery, Infernal | `/joininstance KUUDRA_NORMAL`, `HOT`, `BURNING`, `FIERY`, `INFERNAL` |

Hypixel's own rules still apply (party leader, floor requirements, keys, unlocked warps), and its reply shows in chat as usual.

**Use chat shortcuts** in the menu, under General (`shortcuts`) turns all of them on or off together. While it is off, they are sent to Hypixel as you typed them.
