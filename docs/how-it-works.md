[Readme](../README.md) · [Features](features.md) · [Commands and settings](commands-and-settings.md) · **How it works** · [Loot data](loot-data.md) · [Development](development.md) · [Test kit](../testkit/README.md)

# How it works

The reasoning behind the verdicts: the maths, prices, taxes, floor detection and the known limits.

**On this page**

| Topic | Sections |
| :-- | :-- |
| **The maths** | [The calculator page](#the-calculator-page) · [Loot tables](#where-the-loot-tables-come-from) · [A fresh chest](#what-a-fresh-chest-is-worth) · [RNG meter odds](#rng-meter-odds) · [RNG meter advice](#rng-meter-advice) · [Slayer meters](#slayer-meters) · [Dyes](#dyes) · [Kuudra](#kuudra) |
| **Prices and costs** | [Prices](#prices) · [Mayor Paul's discount](#mayor-pauls-discount) · [Kuudra keys](#kuudra-keys) · [Salvaged armour](#salvaged-armour) |
| **In the game** | [Floor detection](#floor-detection) · [What it sends and clicks](#what-it-sends-and-clicks) · [Known limits](#known-limits) |

---

## The calculator page

The mod is a port of the "M4 / M6 / M7 Kismet Feather Profit Calculator" page: same maths, Paul discount, chest-luck multipliers, RNG meter scaling and verdict thresholds, and the page's T5 Kuudra model. "The page" below means that calculator.

Three differences, all about the RNG meter:

- The page multiplies the drop's chance, the mod its weight in every draw (see [RNG meter odds](#rng-meter-odds)).
- At 100% the page still triples the odds of the meter's drop, the mod counts its normal odds. A full meter gives you that drop in the next chest without a Kismet, so a reroll only brings it forward by a run, which is worth about that much.
- Below 100% getting the drop early empties the meter. So the drop counts for its profit less what the progress is worth: how much more of the drop you would get by playing on from here than from an empty meter, worked out run by run like the advice on when to turn the meter off.

  For a Necron's Handle on M7 that makes the drop count 1.14 times its normal amount at 25%, 1.08 times at 50% and 0.31 times at 90%, where the page has 1.5, 2 and 2.8. Common drops lose less, because their meter fills again within a few runs: M6's Recombobulator still counts 0.60 times at 90%. When the score a drop needs isn't known, the filled share of the meter is taken off instead.

---

## Where the loot tables come from

| Chest | Source |
| --- | --- |
| F1-F7, M1-M7 | The [Hypixel SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki) floor pages, "Dungeon Chest Loot" (30 December 2026) |
| Every Kuudra tier | The wiki's [Kuudra/Loot](https://hypixelskyblock.minecraft.wiki/w/Kuudra/Loot) page (30 December 2026). Second source: the "Kuudra Loot Table" tab of the "Kuudra Information" Google Sheet, which is kept on an account of Hypixel's own domain |

### Dungeon chests

For dungeons the mod uses the wiki's "Average Chance (No Bonuses)" as the weight, the S+ max-bonus chance divided by it as the chest-luck multiplier, and base cost plus added cost as the chest cost. The calculator page's prices are no longer counted for any drop. They only tell which drops are costly, so that the panel can say when one of those has no price, and which prices to look up first. Every chest shows "Waiting for live prices..." until the first fetch. The page's Infernal guaranteed drops are still used for a chest that doesn't show its own.

### Kuudra chests

Kuudra's chances are worked out from the wiki's weights, because it rounds the chances themselves so far that a rare book's was 7% off. Infernal's second slot uses its "Kuudra Mandible locked" column, or the "unlocked" one with that setting on. The wiki marks its Kuudra weights as not confirmed. The sheet has the same ones, apart from two that changed since: it lacks the Kuudra Tentacle and has an older weight for the Ananke Feather.

### Loot files

Each chest has a [file of its own](loot-data.md), which the mod checks when the game starts. If one is damaged, the mod says so in the chat and stays off, because a wrong table would only show as wrong advice.

---

## What a fresh chest is worth

### How a chest fills

A chest has no fixed number of slots. It has a quality, and keeps drawing items by weight among those it can still afford until nothing fits. What is left over becomes single essence. So a cheap item with a low weight, like the fish on M7, hardly ever comes first but often comes last.

### Valuing every outcome

For every chest on F1-F7 and M1-M7 the mod works out every set of items this can end with, and how likely each is, at your chest quality. Each set is valued as a whole: all its drops, the essence and the shard, less what the chest costs. That is the base cost plus the added cost of every drop in it.

The wiki lists what each drop adds, not what they do together. An M5 Obsidian chest settled it: with the Shadow Assassin Boots (500,000) and the Shadow Assassin Helmet (1,000,000) it asked for 2,500,000, and its base cost is 1,000,000. Such chests are rare, 2% on F7 and 5% on M7 with every boost, and less elsewhere. A Necron's Handle, a scroll or a Dark Claymore leaves no room for another costly drop. Should two different chests of yours ask for their dearest drop alone, the mod goes by that, and `/tyche status` says which rule it uses.

A set that would lose coins counts as 0, because you can leave the chest closed. The average of all that, less the Kismet and less the best profit you already have, is the Net EV:

```
Net EV = average fresh chest - Kismet - best profit you already have
```

The calculator page instead judged each item as if it paid for the chest alone, which rates a fresh chest too low: by about 200K on M7, 70K on M6 and 90K on F7 with the prices of 26 December 2026, and by a few thousand on most lower chests.

### Score and quality

Only a run that scored S+ has the wiki's 5% better quality. The mod notes the score at the end of the run, and finds the run again at Croesus by floor, party, time and place in his list. Below S+ a fresh chest counts without the bonus, so rerolls pay less often.

When the score wasn't seen, or two runs with different scores can't be told apart, it counts as S+ and the panel says **Score not seen, assuming S+**. When a lower score would turn the KISMET into a DON'T KISMET, it says that too, in amber.

### Checking your boosts

A chest spends its whole quality, so its loot says how much it had: the quality of its drops, 10 for each single Wither Essence and 1 for each single Undead Essence. On top come a few more Undead Essence, most likely from the Catacombs Gobbler, the same number in all chests of a run.

A Treasure accessory adds a share of the quality, more to a better chest. With the wrong one saved, those extra amounts differ from chest to chest, and only the right one makes them equal again. So when you open a run's menu at Croesus, the mod compares its chests once. In one player's log that held for each of the 106 runs with four or more chests: a wrong accessory always showed, and the right one never raised a false alarm.

It says nothing when it can't be sure:

- The menu shows fewer than four chests that weren't opened or rerolled, or one holds something that isn't in its table.
- The run's score wasn't seen, or a boost hasn't been read.
- The run ended before the boosts were last read as something else, because it may rightly have had the old ones.
- **Boss Luck or the Catacombs Box was read too low.** That looks like more from the Gobbler. Too high a one shows only when every chest holds less than it must.

### Kuudra's Paid Chest

Kuudra's Paid Chest has two slots with their own tables, so it is worked out separately.

### RNG meter odds

A selected drop weighs 1 to 3 times as much, in step with how full its meter is. That is its weight in each draw, not its finished chance. A chest draws several times and has room for only so much, so a common drop gains less: at 3 times the weight, M6's Recombobulator goes from 12% to 29% with every loot boost, and not to 35%.

The mod works out the whole chest with the raised weight, for the verdict and for the advice on when to turn the meter off alike. A dye is rolled once and apart from the rest, so there a chance p at w times the weight is p x w / (1 + p x (w - 1)).

That it is the weight comes from a Hypixel developer, who gave the formula for the Frozen Corpses' meter in September 2026:

```
new weight = weight + 0.02 x progress in percent x weight
```

The wiki's [RNG Meters page](https://hypixelskyblock.minecraft.wiki/w/RNG_Meters) quotes it and has the same for the Catacombs. Hypixel's own example fits as well: in the patch of 18 August 2022 a 1% drop has 1.65% at 33% progress, and the weight gives 1.649%.

### RNG meter advice

**Which drop.** The mod compares drops by the coins per run that the meter adds: the extra copies per run, each with what it adds to a run.

That is less than its price less the chest's cost, for three reasons. A chest that is worth opening anyway is paid for without the drop. You claim one of the run's chests, so the drop has to beat what the others make. And a drop takes up room that other loot would have had.

So the mod compares a chest that has the drop with an average one, both next to the run's lower chests. On M6 this matters: by price less cost the Recombobulator looked best at the prices of 28 December 2026, but the Fourth Master Star makes about 20,000 more per run.

How the drop comes matters too. A full meter puts it in the chest before anything else is drawn, and a raised weight brings it somewhere among the draws, often beside loot that is there already. For a drop that takes much room from good loot that makes a difference: at the prices of 30 December 2026 a Recombobulator on M7 adds 3.0M from a full meter and 3.6M as a lucky one. The mod counts each kind at its own worth, from the exact chances of every chest at 2 and at 3 times the weight and a straight line through the two.

**When to deselect.** With the drop selected its odds are better, but getting it early costs the progress. Run by run, the mod works out which of the two brings more copies in the long run.

The point it gives is a whole percentage, so that the advice changes just when the panel's percentage gets there. It goes by runs of 300 points and not by your own average, and by the copies and not by their coins, so no price moves it. That costs next to nothing and keeps the advice from going back and forth: at the prices of 30 December 2026 another point would have earned at most 0.1% more with the best drop of any floor.

**What Hypixel says about the meter:**

- it fills with nothing selected too,
- switching drops keeps the score,
- a drop from a meter that isn't full empties it,
- a full one gives the drop in the next run,
- and what is over the requirement stays.

Two details are unknown: whether the boost already counts the score of the run being played, and whether that score is lost with an early drop. In every combination the point costs a floor's best drop about 1% of the meter's gain or less on average, and turning the meter off beats both never selecting the drop and never deselecting it.

### Slayer meters

Since the autumn of 2026 every slayer drop is rolled on its own, so the maths is shorter than a chest's. The [wiki](https://hypixelskyblock.minecraft.wiki/w/RNG_Meters) has the chance of a selected drop as

```
base chance x (1 + Magic Find / 100) x (1 + 2 x stored XP / needed XP)
```

with the last part at most 3. From there it is the same boss-by-boss calculation as above. It gives the extra copies per boss that the meter brings, times the amount that drops, times the price after tax. The Unfanged Vampire Part has the price of the Vampire Dentist Relic it crafts, and a rune that of its level I, because merged ones are dearer: on 2 January 2027 a Bite Rune sold for 37,499 at level I and for 75,000 over all levels. The other drops come with or without the meter, so they don't count.

A drop needs 500 XP divided by its best chance, so a rarer one needs more in step, and the meter brings about the same share of any drop's normal rate. That is why the pick is mostly the drop with the highest chance times price.

The advice leaves out what a mayor adds, such as Aatrox, and your dye boosts.

### Dyes

The Livid Dye (M5), the Necron Dye (M7) and the Tentacle Dye (Kuudra) are rolled apart from the rest of the chest. Neither chest quality nor Magic Find changes their odds (Lokaa, 28 December 2026). Two things do:

- **Your own boosts** add up: Four-leaf Clover 4%, Bucket of Dye 1%, Miracle Chance 0.1% a level, and a used Refractive Paint Palette 1%. See [Checking your boosts](features.md#checking-your-boosts).
- **Vincent** multiplies the result by 2 or 3 for the three dyes of the SkyBlock year. The [wiki](https://hypixelskyblock.minecraft.wiki/w/Dyes) works it out the same way:

  ```
  0.02% x 3 x 1.06 = 0.0636%
  ```

#### Vincent's three dyes

Hypixel picks the three with Java's own shuffle, from every other dye of its list and with the year as the seed. Lokaa found that rule. It gives exactly what the wiki [lists](https://hypixelskyblock.minecraft.wiki/w/Vincent/Events) for all 47 years from 488 to 534, the 3x included, and not for the years before, when there were other dyes.

So a new list of dyes would break it. Then `/dyes` helps: once it shows one of the known dyes where the mod expects another, the mod stops working them out and counts normal odds, except in a year whose `/dyes` it has read. A dye with a name it doesn't know says nothing, since Hypixel renamed one before (Copper is Brass now).

The advice for an RNG meter counts your own boosts but not Vincent's, because filling a meter for a dye takes thousands of runs and his dyes change after five days.

#### Tentacle Dye

The Tentacle Dye's odds are the ones its tooltip has shown since the patch of 17 November 2026:

| Tier | Basic | Hot | Burning | Fiery | Infernal |
| :-- | --: | --: | --: | --: | --: |
| **1 in** | 50,000 | 40,000 | 30,000 | 20,000 | 10,000 |

It counts in a fresh chest only with `countTentacleDye` on. Then it is taken to be in the Paid Chest and rolled again by a Kismet, as the DyeAddons mod counts it. No source has one in the Free Chest.

#### Dye prices

A dye sells so seldom that a price needs more care. When fewer than 3 sold in a week, the median of the last 30 days counts instead. That goes wherever the sold median is used.

### Kuudra

A Kismet rerolls everything in the Paid Chest, and you can open only one of that chest and the Free Chest in a run (both seen in game by Lokaa, 28 December 2026). So for every pair of rolled drops a fresh chest makes:

```
the larger of (the pair + the guaranteed drops - the key) and what the Free Chest makes
```

The average of those, minus the Kismet, has to beat both this chest and the Free Chest.

- **Guaranteed drops.** Infernal's hold 1 or 2 Kraken Shards and 3 or 4 Kuudra Teeth. A fresh chest counts with the average, 1.5 and 3.5, whatever this one holds. The essence is always the same amount. The wiki doesn't say what the other tiers guarantee, so there a fresh chest counts with what this one shows. If one of Infernal's three is missing from what the mod could read, that one counts as on average. On the other tiers a chest without its essence gets no KISMET.
- **Your Crimson Essence bonus** from a Kuudra pet and Essence of Crimson comes on top of what a Paid Chest shows, on every tier. A Hot chest that showed 250 gave Lokaa 339 with a bonus of 35.6% (30 December 2026).
- **The Free Chest** counts with what the run's menu showed, and otherwise with the wiki's average for the tier, 200 Crimson Essence on Infernal. Whether your essence boosts add to it isn't known, so it counts as shown.
- **A gain of 5% of a Kismet's price** is the least that makes it a KISMET, and the reroll limit has that taken off. When the Kismet, or all the loot, is worth 5% more or less than the mod thinks, an Infernal chest's limit moves by about as much, so for less a verdict could change with the next price. At the prices of 28 December 2026 that is 70,000 coins, and keeping the chests that gain less costs at most about 6,000 coins a run. Dungeons don't have it.

---

## Prices

### Bazaar prices

- Bazaar items and the Kismet Feather: Hypixel's public Bazaar API (`api.hypixel.net/v2/skyblock/bazaar`), no key. The best open sell offer and buy order count. The API's own summary prices average the best 2% of orders, which put a Kismet buy order about 4% too low when checked on 26 December 2026.
- With `SELL_OFFER`, a Bazaar drop never counts for more than its median of the last 7 days (from Coflnet), because one thin or silly sell offer would otherwise decide the verdict.

  It is looked up for drops from 100,000 coins; below that a spike hardly matters. A lasting price rise therefore counts only after a few days. Insta-sell prices, the Kismet's own price and prices you set by hand are not capped.

  There is no verdict until the drops in the chest are checked. While the rest of the table is, a KISMET may still change, but a DON'T KISMET won't, because the cap only makes a fresh chest worth less. The panel says when a price couldn't be checked.

### Fees and taxes

- Auction House fees follow the wiki: listing a BIN costs 1% below 10M, 2% from 10M and 2.5% above 100M. Collecting a sale above 1M costs 1% more, but never leaves less than 1M. They are the same for everyone, so there is no setting for them.
- While Mayor Derpy is in office, his QUAD TAXES!!! perk makes you pay 4 times the Bazaar tax and 4 times the 1% for collecting a sale. The fee for listing stays the same ([wiki](https://hypixelskyblock.minecraft.wiki/w/Auction_House)). The mod sees him in the same election data as Paul, and `/tyche status` names him. The advice on RNG meters leaves him out, because a meter fills over longer than his term.

### Auction House prices

- Auction House items: lowest BIN from Coflnet (`sky.coflnet.com`), the source the calculator page uses. It isn't held against what the item sold for, so one odd listing can move a verdict: on 27 December 2026 the cheapest Bonzo's Mask was listed at 18M, while they sold for 900K.

  So the panel warns when the lowest BIN of a drop in the chest, from 100,000 coins, is over 1.5 times the median of its sales in the last 7 days or below it by as much: `Odd price: Bonzo's Mask's lowest BIN is 18.00M, but it sells for 900.0K`. The verdict doesn't wait for that check, and there is no warning when it fails or fewer than 3 sold. Turn `useAhSoldAverage` on to go by the sales instead.

  A single listing below a third of all others is left out when there are at least three others, because such a mistake sells at once. An item listed as Bazaar that the Bazaar doesn't sell is looked up on the AH instead. The Spirit Pet is looked up as Epic for a Diamond chest and as Legendary for the others, the rarities they drop.
- When nobody lists an auction item, it counts at the median of what it sold for in the last 7 days, if at least 3 did. Without one it counts at the last listing the mod saw, and the panel says how old that is, then at its one or two sales. With none of these it has no price.
- `useAhSoldAverage` counts auction items at that median whatever the lowest BIN is. The panel says when a drop has none and its lowest BIN is used instead. The setting takes hold at once.

### Missing prices

- A drop without any price counts as 0. When a costly one (usually 10M or more) is missing from the average fresh chest, the panel says so and nothing is blocked. In the chest itself it can only make the chest look worse than it is, so a DON'T KISMET stands and a KISMET is held back. The same goes for loot the wiki's tables don't have: its price is looked up, and the verdict counts it even where the Profit doesn't.

### Sale tax and essence

- Every item is taxed as sold on the market its price came from. The menu's "How you sell loot" switches all Bazaar drops between the insta-buy and the insta-sell price.
- Every dungeon chest holds guaranteed essence. The Emerald and Obsidian chests of M1, M2 and M4, and the Emerald, Obsidian and Bedrock chests of M7, also hold a guaranteed shard. They count in this chest and in the average fresh chest. If this chest doesn't show one of them, that one counts as on average, and the panel's details say "partly from the table". "Count Essence" in the menu leaves essence out on both sides; shards always count. Kuudra doesn't follow it: the key costs more than everything but the essence is worth, so every chest would look like a loss and none worth a reroll.

### Averages for the RNG meter

- The RNG meter uses the median of the last 7 days, from Coflnet: of the Bazaar price for Bazaar items, and of the sales of clean items (no stars or enchantments) for Auction House items. If nothing clean sold it takes all sales, and if there were none the current price, which the panel then says. Averages are looked up again after 6 hours. When prices that could change the pick failed to load, the panel says that too, and they are tried again after a minute.

### Loading ahead

- Prices load ahead of time, so that they are there when a chest opens: during a run those for its floor or Kuudra tier, and in the Dungeon Hub those for the dungeon runs that wait at Croesus with no chest opened. A Kuudra run there only counts when the mod saw it end, because the list doesn't name its tier. After starting the game, the prices of the last three floors or tiers whose chests you opened in the past week load once as soon as you are on SkyBlock.

  Croesus's list needs the prices of all that a reroll could bring to a run with one opened chest. While it is open, those that can move a chest's value and aren't there yet load as fast as for an open chest, and the rest ahead of time.

  The lookups ahead of time are spread out, and a chest you open goes before them. Every auction item is its own request, and for a drop in the chest, or with `useAhSoldAverage` on or nothing listed, one or two more every 6 hours for what it sold for, within Coflnet's limit of 30 in 10 seconds and 100 a minute.

  Coflnet blocks an address that asks for too much, whichever program it was. After five such answers in a row the mod asks it for nothing for 5 minutes, and the panel says which prices failed to load. Fewer can be about single items, because each is asked for up to twice.

  Nothing else gives the same prices in one request: its list of all prices at once (`/api/prices/neu`) was over 1% off the lowest BIN for 72 of 81 items when checked on 27 December 2026, and its price changes (`/api/prices/change`) are worked out from other days than the last 7.
- When a chest opens before its prices are there, its own drops are looked up first, and then the ones that can move what a fresh chest is worth most: the drop's chance times the most it can go for. A few requests are always kept free for the next chest.
- The verdict stands as soon as the missing prices can't change it. For that the mod works it out twice: with every missing price at 0, and with each at about the most it can be. That is 5 times its last or usual price, or no limit at all when nothing is known of it.

  For an item that sold at least 10 times in a week, 3 times the median of up to 7 days ago takes the place of that guess. That old median is only ever a limit, never a price. With `useAhSoldAverage` on, the 7-day median is the limit once it is known. An odd listing above the limit can still turn a verdict that stood.

  When both give the same verdict, the panel says `12 prices still loading, the verdict stands` in grey. The Net EV can still move.

### Saving and refreshing

- `config/tyche-prices.json` keeps the medians, the last listings and the floors you opened last, each with its age, so that the first chest after starting the game needs only today's listings. A median counts for 24 hours, as always. An old listing is never a verdict's price while a new one is on its way.
- Prices refresh every 5 minutes while you open chests, and a failed lookup is tried again after a minute. The drops in the open chest go first. Prices over half an hour old aren't trusted for blocking a reroll while newer ones load. No chest gets a verdict before the first fetch lands.

---

## Mayor Paul's discount

Paul's Marauder perk makes dungeon chests 20% cheaper. The cost on "Open Reward Chest" already includes it, but the average fresh chest has to know it too.

With `paulDiscount` on `AUTO` the mod compares the cost a chest shows with the loot table's cost, which settles it for 30 minutes or until the mayor changes. Without such a chest it asks Hypixel's public election API whether the perk is active, for the mayor or the minister. That data can be 15 minutes old or fail to load, which is why a chest goes first.

But a chest that seems to cost the full price only counts when every drop in it is known: on M6, 8M is the full price of one chest and Paul's price of another, so one unknown drop makes it no proof, and the election decides.

`ON` and `OFF` override it, and the panel says so when the chest in front of you shows otherwise.

---

## Kuudra keys

A key's cost is what the Mage or Barbarian Emissary asks for it:

| Tier | Coins | Discount | Enchanted Mycelium or Red Sand | Nether Stars |
| --- | --- | --- | --- | --- |
| Basic | 200K | 0% | 2 | 2 |
| Hot | 400K | 5% | 4 | 2 |
| Burning | 750K | 10% | 16 | 2 |
| Fiery | 1.5M | 15% | 40 | 2 |
| Infernal | 3M | 20% | 80 | 2 |

The discount is on the coins, and is the one that comes with the reputation the tier's key needs. It only counts until you open the Emissary's shop: from then on the mod uses the coins your own shop last showed, which also covers more reputation and the Shady Ring, Crooked Artifact or Seal of the Family (1 to 3% off).

The material is the one your own faction's Emissary takes. The mod sees your faction in that shop or in the tab list on the Crimson Isle, and takes the average of Mycelium and Red Sand until then. Materials count at the live insta-buy price, or at your own from `/tyche price`. Without a live price a built-in one is used. A cost you enter yourself replaces all of this.

---

## Salvaged armour

### What a piece counts as

With **Armour pieces** on Salvage, a piece of Aurora, Crimson, Fervor, Hollow or Terror armour counts as what the salvage menu gives for it. That goes for the chest panel, its verdict, the profits at Croesus and Vesuvius, and the Kuudra tracker:

- **Crimson Essence:** 100 for the piece and half of what its stars cost, 30 for the first up to 90 for the tenth. Cooled Forges then adds 4% a level to all of it. With the perk maxed that is 120 for a piece without stars, 138 with one, 210 with four and 308 with seven.
- **Heavy Pearls:** half of those that its stars cost, which are 2, 3 and 4 for the eighth to the tenth. The perk doesn't add to them.

Fractions are lost. Lokaa read 138, 210 and 308 in the salvage menu on 28 December 2026.

The star costs, the half and the perk's 20% are the wiki's. IQ Addons counts 108 and 63% of other star costs, which gives 15 to 24 less for those three.

The Kuudra Gang bot's sheet has the same star costs, and its costs for the higher tiers fit a reading of 84,722 for a piece that was prestiged to Infernal.

### Stars on dropped pieces

Chests only have the Basic tier's pieces ([wiki](https://hypixelskyblock.minecraft.wiki/w/Crimson_Armor)), some of them with stars. The mod reads how many from the piece in the open chest. A chest you claim before it has loaded counts as something left out, as ever. Sold, a starred piece counts at the lowest BIN of any piece of that name, whatever its stars, so it can be worth more than that.

**In a fresh Infernal chest** a piece counts with 6 stars, 272 essence with the perk maxed. No source says how many stars drops have, so that is from 11 pieces that Lokaa got from Infernal chests: four with 5, four with 6 and three with 7. An Infernal piece that shows no stars counts with 6 as well, because none of those had none. Nobody has counted the drops of the other tiers, so theirs count without stars in a fresh chest.

### Prices and settings

The essence and pearls count like all Bazaar loot: by "How you sell loot", after tax. "Use auction sold average" and the lowest BIN then play no part, and a piece that nobody sells isn't left out.

A price you fixed for a piece with `/tyche price` stays its price. The perk's level is read by `/tyche setup` from your SkyBlock level's tasks, and in the Ice Essence Shop; until then it counts as none. It is kept for each profile.

### Effect on KISMET

Salvaging makes a reroll worth less, because 59% of fresh Infernal chests hold a piece. How often KISMET shows hangs far more on how you sell loot and on the Mandible. These are shares of Infernal chests at the prices of 28 December 2026, with 20% more essence from a pet, Cooled Forges maxed and a Kismet at 1.45M:

| You sell loot with | Kuudra Mandible | Armour on Sell | Armour on Salvage |
| --- | --- | --- | --- |
| Sell offers | unlocked | 7 to 14% | 4 to 9% |
| Sell offers | locked | 0 to 7% | 0 to 4% |
| Insta-sell | unlocked | 0 to 8% | 0 to 4% |
| Insta-sell | locked | never | never |

They are ranges because small price changes move them a lot, and the insta-sell prices are estimated from the ones that the Kuudra Gang bot showed that day. On insta-sell those rerolls gain at most about 10,000 coins a run on average, so it matters little whether you use them. While the perk's level isn't known, the panel says so, and a verdict that hangs on it holds no reroll back.

---

## Floor detection

### Sidebar and Croesus

Inside a dungeon the sidebar names the floor ("The Catacombs (F6)"). A chest opened from a run's menu at Croesus is from the floor in that menu's title, whatever the loot looks like and however long the menu stays open.

### From the loot

For any other chest the mod first looks at the loot: often only one floor can drop everything in the chest, though the cheaper the chest, the less often. M7's Bedrock chest always holds a dragon shard, which tells it from M6's. A chest never holds less Undead Essence than its floor guarantees either. If several floors fit, it takes the run you last opened at Croesus or the run you just finished, whichever came later, for up to 15 minutes, unless that floor can't drop this loot.

### From Undead Essence

Failing that, the amount of Undead Essence gives a guess: leftover quality adds at most 9 and attributes at most 13%, so most amounts fit one floor or two. It is only a guess because a real F6 Obsidian chest had 72, where this allows 62. The Catacombs Gobbler most likely adds the rest: it puts 10% of the essence it ate during the run in the chests, and the mod can't see how much that was. A guessed floor gets the Profit but no verdict. With no guess either, the panel says the floor is unknown and asks for `/tyche floor`; a Bedrock chest still shows the Profit, with the drops of `bedrockDefaultFloor`.

### Checking and overriding

`/tyche status` says how it decided for the last chest. `/tyche floor F3` forces a floor until you restart the game or run `/tyche floor auto`, and the panel says so while it does.

A menu with an "Open Reward Chest" button whose title names no chest the mod knows gets a note, "Couldn't tell which reward chest this is", instead of a verdict. `/tyche debug` then shows what the mod saw.

---

## What it sends and clicks

> [!IMPORTANT]
> It never clicks a slot, moves items or uses the Kismet for you.

The mod reads the items Hypixel sends for the open screen, the chat and the sidebar, and draws text over the screen. The only click it touches is yours on the reroll feather, which it can [hold back](features.md#blocked-rerolls).

Price lookups are plain HTTPS GET requests to public price APIs, not to Hypixel's game server.

It sends a command to the server only when you ask for it:

- the chat [shortcuts](features.md#chat-shortcuts) you type,
- the boost check, which runs a command such as `/pets`, `/sblevels`, `/call elizabeth` or `/warp elizabeth` when you click a button of its panel or in chat,
- the button in an RNG meter message, a floor's or slayer's button on the menu's RNG Meter or Slayers page, or `/tyche rng open M7` or `zombie`, which runs `/rng cata M7` or `/rng slayer zombie`,
- the **Bazaar** button beside your Kismet count in the menu, which runs `/bz Kismet Feather`.

---

## Known limits

### What the mod can't know

- **Odds that nobody has measured.** The [RNG meter's odds](#rng-meter-odds) and the Kuudra weights come from the wiki, which calls the latter unconfirmed itself, as it does that Magic Find multiplies a selected slayer drop's chance. M5's own odds fit 636 chests of one player: of 100 drops in six kinds of chests 5 came more or less often than two standard deviations allow, as many as chance alone gives. That says little about rare drops and nothing about other floors. That a Kismet rolls the Tentacle Dye again isn't documented either, nor whether your dye boosts work on it. Both only count with `countTentacleDye` on. The [chest log](features.md#chest-log) collects what is needed to test more.
- **A loot change on Hypixel.** The tables need an update then. All of them were last compared with the wiki on 30 December 2026, and [a script](loot-data.md#after-a-loot-change-on-hypixel) finds what changed since. M1 and M2 differ from the wiki on purpose, because it has their chests' costs too low.
- **A floor that nothing names.** The sidebar, the end of the run or Croesus always do. Only without all three does the loot have to tell, and most floors share an Obsidian chest's drops. Use `/tyche floor` then.
- **What you haven't shown it.** Boosts count as ones you don't have, and the panel says when having all of them would change the answer. `/tyche setup` reads them. The mod asks once whether the Kuudra Mandible is unlocked, unless the Kuudra Follower Relic is in your Accessory Bag or a chest of yours holds one. Kuudra Keys count at the wiki's price, which can be a few percent more than yours, until you open the Emissary's shop once.
- **Loot it never saw.** A chest from before you installed the mod, one you buy before its contents have loaded, and all but the open one of those that a chat mod folds into "BEDROCK CHEST REWARDS (x3)" count without their loot. A pet whose rarity the chest's odds don't settle adds nothing to the profit. The profit has a star then, and the tracker's last line says how many things are left out.
- **Some of what a High Class Archfiend Helmet does.** A drop that is announced to others, such as a dye, isn't corrected, because its line may be about another player. If two different items have the same name in chat and only one was deleted, nothing says which, so the profit gets a star.

### What isn't checked against the live server

These words come from other mods or the wiki. If Hypixel's differ, only what is named here goes missing.

- Whether the "Open Reward Chest" button also says that your class milestone is too low, as the chest's item in the run's menu does. Without it, and at the end of a run, the mod knows it once the chat answered a click.
- The Ice Essence Shop's own words for your level of Cooled Forges. SkyHanni reads the other Essence Shops the same way. `/tyche setup` goes by the tasks in `/sblevels` instead, whose words are from screenshots for finished perks and from the wiki for the others.
- That Hypixel sends a ping with every tick, never with the number 0 or that of the ping before it, by which the boost check knows that a menu's page is all there. Without one it waits 0.75 seconds. An item that comes later still corrects the saved boost, and the check's result in chat while it is on.
- "RNG Meter - 62,181 Stored XP" at the end of a slayer quest, which SkyHanni reads too. It hides the line while a drop is selected, but only after this mod has heard it. Without it the mod counts each boss's XP, which was exact when checked.
- What a used Wheel of Fate looks like. It counts in the Kuudra tracker once the chest shows another shard after your click on **Reroll Shard**.

A chest is found by its title or by its "Open Reward Chest" button, so either may change, but not both.

If no panel shows on a reward chest, close it and run `/tyche debug`.

### Checked against the live server

From Lokaa's own chat logs, saved files and screenshots, December 2026 and January 2027:

| What | Seen as |
| --- | --- |
| Claimed chests | "OBSIDIAN CHEST REWARDS", "PAID CHEST REWARDS" and "FREE CHEST REWARDS", with one line for each item but none for essence |
| Rerolls | "You used a Kismet Feather!" |
| The High Class Archfiend Helmet | "JACKPOT! You just DOUBLED a ..." and "WOMP WOMP! You just DELETED a ...", before or after the chest's own line |
| The end of a run | "Team Score: 305 (S+)" and "KUUDRA DOWN!" |
| The RNG meter | its menus with your progress, and "RNG METER! Reselected the Second Master Star for Catacombs - Floor 4 (Master Mode)!", "You set your Catacombs (M5) RNG Meter to drop Livid Dye!" and "You reset your selected drop for your Catacombs (M5) RNG Meter!" |
| A slayer quest in the sidebar | "Slayer Quest" and "Revenant Horror V", before the boss and while it is up |
| The end of a slayer quest | "SLAYER QUEST COMPLETE!" and "Zombie Slayer LVL 9 - LVL MAXED OUT!" |
| XP counted boss by boss | 7,107,550 after several tier V Zombie bosses, the same as in the meter's own menu |
| A selected drop in a slayer's meter | "Progress: 13.2%" and "3,301,000/25M", with odds of 0.0037922% in place of 0.003%. That is exactly 1 + 2 x progress as much, on a dye that Vincent had at 3x |
| A slayer drop | "VERY RARE DROP! (3x Foul Flesh) (+170 Magic Find)" and "CRAZY RARE DROP! (Shredded Sinew) (+150✯ Magic Find)" |
| The Dungeon Sack | "[Sacks] +2 items, -48 items. (Last 9s.)", with the names and amounts when hovered |
| A Paid Chest's essence | shown without your bonus: 250 on Hot gave 339 |
| A chest's cost | the wiki's base and added costs in 664 dungeon chests, and two costly drops added up in the one that had them |
| A chest's quality | exact in all 636 M5 chests: the quality of the loot and the single essences add up to what the score and the boosts give, plus 0 to 20 Undead Essence, the same in all chests of a run, most likely from the Catacombs Gobbler |
| The boost menus | all five were read right, a fully upgraded Bazaar Flipper included |
| A run in Croesus's list | "Opened Chest: Wood" and, once it was rerolled, a crossed-out "Kismet Feather" |
| Croesus | the list of runs with its party and times, a dungeon run's menu, and what each chest in it holds and costs. A Kuudra run's menu with its Free and Paid Chest, of which you can open one |
| A class milestone that is too low | "Class milestone too low!" at the end of a chest's item, and in the chat "The class milestone you reached in the dungeon is too low to be qualified for rewards!" (January 2027) |
| The tab list | "Unclaimed chests:", which includes Kuudra runs. They share the 60 places |
| Vesuvius | his list has only Kuudra runs, Croesus's has both kinds |
| The **Reroll Shard** button | beside the feather of a Paid Chest, also without a Wheel of Fate in the inventory: "You may only use a wheel once per Kuudra chest." |
