[Readme](../README.md) · [Features](features.md) · [Commands and settings](commands-and-settings.md) · [How it works](how-it-works.md) · **Loot data** · [Development](development.md) · [Test kit](../testkit/README.md)

# Loot data

What the mod knows about each reward chest, where the numbers come from, and how to check them.

**On this page:** [Dungeon chests](#dungeon-chests) · [Kuudra's Paid Chest](#kuudras-paid-chest) · [Slayers](#slayers) · [Seen in the game](#seen-in-the-game) · [After a loot change on Hypixel](#after-a-loot-change-on-hypixel)

---

`src/main/resources/tyche/loot` holds what the mod knows about each reward chest, one file per chest: `m7/bedrock.json`,
`f1/wood.json`, `kuudra/infernal.json`. The slayers' drops are beside them, in `slayer/zombie.json` and so on.

- `items.json` has each item's name, market and, for drops of the Catacombs, its rarity once, for all of them. The rarity is only the colour of the name in chat.
- The numbers are the [Hypixel SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki)'s, except the usual prices and Infernal's guaranteed drops, which are
  from the calculator page the mod started from.

`LootData` checks every field when the game starts. The unit tests fail on a missing file, a misspelt field, a drop that `items.json`
doesn't have, or a chance that the drop's quality and weight don't lead to. In the game a damaged file turns the mod off, with a line in the chat.

---

## Dungeon chests

| Field | What it is on the wiki's floor page |
| --- | --- |
| `source`, `checked` | the page, and the day the file was last compared with it |
| `baseCost` | "Base" under Added Cost |
| `quality` | the chest's quality before score and boosts |
| `plainQuality` | the quality in the title of the "No Bonuses" column: `quality`, or on the top chests of F5-F7, M5 and M6 that of an S+. M5's Wood Chest has 135 there, but 140 in the game |
| `essenceWeight` | weight of the row for 1x Wither Essence |
| `undeadEssence`, `witherEssence`, `shards` | the guaranteed rows at the bottom. A chest holds one of its shards |
| `meterDrop` | not on the wiki, and only in a floor's top chest: the RNG meter target the mod starts with |
| `drops` | the other rows, in the order of the page |

### Drops

Each drop has its `id`, and `addedCost`, `quality`, `weight`, `chance` ("No Bonuses") and `maxChance` ("Max Bonuses") as on the page.

- Quality and weight are 0 for a dye, which is rolled apart from the rest.
- `usualPrice` is what the drop usually goes for. It never counts as a price, and only says which drops matter most.
- `key` is only for a drop that players' settings know under another name than its id.

---

## Kuudra's Paid Chest

| Field | What it holds |
| :-- | :-- |
| `slot1`, `slot2` | The `weight` of each drop, the `chance` that the page rounds to two decimals, and a `count` for a stack. The mod works out the exact chance from the weights and only checks it against the rounded one. Infernal's second slot is copied from the "Kuudra Mandible unlocked" column, and the mod works out the "locked" one |
| `guaranteed` | What Infernal's chest holds on average (1.5 for 1 or 2 Kraken Shards); the other tiers' is read from the chest itself |
| `dyes` | What is rolled apart from the two slots, with the game's own odds (`oneIn`) from the dye's tooltip, without any boost |
| `freeEssence` | The average Crimson Essence of the Free Chest, which the page marks as not confirmed for Basic, Hot and Burning |
| `keyCoins`, `keyDiscountPct`, `keyMaterial` | The price of the key ([Kuudra Keys](https://hypixelskyblock.minecraft.wiki/w/Kuudra_Keys)): coins, the least that the reputation it takes gets you off them, and Enchanted Mycelium or Red Sand |

---

## Slayers

What an RNG meter of a slayer offers, for the [advice](how-it-works.md#slayer-meters). The rest of a boss's loot isn't in here.

| Field | What it is on the wiki's page of the boss |
| --- | --- |
| `source`, `checked`, `boss` | the page, the day it was read, and the boss's name in the menus and the sidebar |
| `xp` | the Slayer XP that each tier puts into the meter. Tiers I and II give none |
| `xpPerDrop` | what a drop needs is this x 100 / its best chance in percent: 500, and 225 for the Vampire |
| `drops` | `id`, the Slayer Level it needs, and for each tier its chance in percent and the amount |
| `key` | the id of an Enchanted Book Bundle, whose `id` is that of the book in it |
| `needed` | what a dye needs, which doesn't follow from its chance |
| `unsold` | drops that can't be sold and craft nothing that can, each with its `name` and its best `chance` in percent, from which the XP it needs follows as above |

The Unfanged Vampire Part can't be sold, but it crafts the [Vampire Dentist Relic](https://hypixelskyblock.minecraft.wiki/w/Vampire_Dentist_Relic), which can. Its
line in `items.json` has `crafts` with the relic's id in place of a `market`, and its price is the relic's. That also takes 8 [Bloodbadges](https://hypixelskyblock.minecraft.wiki/w/Bloodbadge),
which have no price: the wiki has them, and the Coven Seals, Cruxmotions and fragments in them, as neither tradeable nor auctionable.

All six were read on 31 December 2026. The wiki's copy of the Blaze's menu is older than its loot table: it asks for 75,000,000 for the Flame Dye
and lacks four drops. The files go by the tables.

---

## Seen in the game

What a real chest showed, where the wiki leaves a doubt:

| Date | Chest | Shown | Compared with its file |
| --- | --- | --- | --- |
| 28 December 2026 | F2 Emerald, with Paul not in office | cost 200,000, and no drop that adds to it | The same. The wiki has 200,000 on the floor's page, but 250,000 on [the one about reward chests](https://hypixelskyblock.minecraft.wiki/w/Dungeon_Reward_Chest) |
| 28 December 2026 | the same one, at quality 325 | 12 Wither and 26 Undead Essence | The Wither Essence fits. The Undead Essence should be 20. The other 6 are most likely from the Catacombs Gobbler, as below |
| 28 December 2026 | M4's RNG meter | the Spirit Mask needs 87,900 | The same: 300 x 293, the weight of everything, over its own weight of 1 |
| 30 December 2026 | M1 Gold, Diamond, Emerald and Obsidian at Croesus, no drop that adds to the cost | 100,000, 250,000, 500,000 and 1,000,000 | The wiki has F1's, such as 25,000 and 50,000 for the first two. M3 to M7 ask for what M1 does, so M1's and M2's files have M3's base costs |
| 30 December 2026 | M2 Gold, Diamond, Emerald and Obsidian at Croesus, no drop that adds to the cost | 100,000, 250,000, 500,000 and 1,000,000 | The same. The wiki has F2's, half as much or less |
| 30 December 2026 | a Basic Free Chest, with every Crimson Essence boost | 12 Crimson Essence | Not the same: the wiki has 1 or 2, not confirmed. One chest isn't enough to say what the average is, so the file still has the wiki's |
| 30 December 2026 | 26 chests of F1, F2 and F6 at Croesus | their costs | The same |
| 30 December 2026 | 10 chests of an M1 and an M2 run with S+, every loot boost read | their Undead and Wither Essence | The Wither Essence fits. Each chest has 4 more Undead Essence than its quality leaves, most likely from the Catacombs Gobbler, as below |
| 30 December 2026 | about 150 dungeon chests, nearly all from S+ runs, every loot boost read | their Undead and Wither Essence | Every chest of a run has the same amount too much, mostly 0 to 7 Undead Essence, and it changes from run to run. The wiki says that the [Catacombs Gobbler](https://hypixelskyblock.minecraft.wiki/w/Catacombs_Gobbler) puts 10% of the essence it ate in the chests, which fits |
| 30 December 2026 | 22 M5 Wood, S+, every loot boost read | 6 more leftover quality than the other chests of their run | The base quality is 140, which gives exactly those 6. The wiki has 140 on [the page about reward chests](https://hypixelskyblock.minecraft.wiki/w/Dungeon_Reward_Chest), but 135 on the floor's page, whose chances go by it |

---

## After a loot change on Hypixel

`python3 tools/check-loot.py` compares every file with the wiki in a few seconds and prints what differs. It knows about M1's and M2's costs and the quality of M5's Wood Chest.
It doesn't look at the slayers, whose pages you have to compare by hand.

1. Compare the chest with its page.
2. Change the numbers and the `checked` date.
3. Run `./gradlew :test`.

A wrong quality, weight or chance fails `DropBoostsTest`. Nothing but the page can tell whether a cost or a guaranteed amount is right.
The score each RNG meter drop needs follows from the weights by itself (`RngMeterTable`).
