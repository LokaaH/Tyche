[Readme](../README.md) · [Features](../docs/features.md) · [Commands and settings](../docs/commands-and-settings.md) · [How it works](../docs/how-it-works.md) · [Loot data](../docs/loot-data.md) · [Development](../docs/development.md) · **Test kit**

# Tyche Test Kit

Try Tyche without joining Hypixel. This is a second mod that imitates, in a singleplayer world, the Hypixel
menus and chat lines Tyche reads. It does nothing on a real server.

**On this page:** [Set up](#set-up) · [Commands](#commands) · [What it can't tell you](#what-it-cant-tell-you) · [The automatic run-through](#the-automatic-run-through)

---

## Set up

1. In the Minecraft Launcher, copy your Fabric installation for Minecraft 26.3 or 26.2 and give the copy its own **Game Directory**.
   Tyche saves the boosts it reads, so testing in your normal folder would replace your real ones.
2. Put three jars in that folder's `mods`: Fabric API, the Tyche jar you want to try, and the `tyche-testkit` jar.
   All three have to be for that version of Minecraft.
   Use one Tyche jar at a time.
3. Start the game, open any singleplayer world and type `/mock`.

The test kit jar is in the **tyche-testkit-jar** artifact of each pull request's **game-tests** run on GitHub Actions, or build it with
`./gradlew :testkit:build`. With JDK 25, `./gradlew :testkit:runClient` starts Minecraft with both mods and needs no setup.

---

## Commands

### Menus and chests

| Command | What it does |
| --- | --- |
| `/mock` | A menu with everything below |
| `/mock croesus` | Croesus: every dungeon floor and Kuudra tier, with chests you can open and reroll. It keeps one run of each floor until `/mock run` or `/mock reset` |
| `/mock croesus npc` | Puts Croesus himself in front of you, who opens that menu when you click him |
| `/mock croesus 40` | The same with 40 older unopened F7 runs, on pages of 28 as Hypixel has them. `/mock croesus 40 opened` has a chest opened in each of them |
| `/mock emissary` | The Barbarian Emissary's Kuudra Keys, so the mod can read their prices |
| `/mock chest M7` | Straight to a floor's top chest with random loot |
| `/mock chest M7 NECRON_HANDLE RECOMBOBULATOR_3000` | The same with loot you choose (Tab lists it) |
| `/mock chest F6 EMERALD [ITEM_ID ...]` | Another of the floor's chests: WOOD, GOLD, DIAMOND, EMERALD or OBSIDIAN. Works with `reward` too |
| `/mock reward M7 [ITEM_ID ...]` | The same chest as at the end of a run, without a Croesus screen first |
| `/mock kuudra INFERNAL [ITEM_ID ...]` | A Kuudra paid chest. Its **Reroll Shard** button turns the Kraken Shard into another one |
| `/mock goback on` | A reroll goes back to the run's menu, as at Croesus on Hypixel. Off, the open chest shows the new loot |
| `/mock lag 10` | Ticks until a click in a menu does something, as over a slow connection. 0 for none |
| `/mock gap 3` | Ticks between two items of Croesus's or Vesuvius's list, which then come one by one after it opens, the last row first. 0 to have them all at once |
| `/mock tps 5` | Send Hypixel's pings, one for each tick of the server, only this often a second, as if it lagged. 20 for all of them |
| `/mock milestone M7` | Your class milestone is too low for this run at Croesus, so none of its chests opens. Its menu says so from the next time it opens, as on Hypixel. `/mock milestone M7 chat` leaves that to the chat, once you try to open one, and `/mock milestone here` is for the chests of `/mock reward`. A new run ends it |
| `/mock exact M5 3` | A new S+ run at Croesus whose chests hold exactly what a Treasure accessory of 3% gives them with every other boost. With another one saved the mod says that it read a boost wrong |
| `/mock nokey on` | You have no Dungeon Chest Key, so Croesus refuses a run's second chest |
| `/mock nokismet on` | You have no Kismet Feather, so a reroll is refused |
| `/mock nowheel on` | You have no Wheel of Fate, so the **Reroll Shard** button of a Kuudra chest is refused |
| `/mock keys 2` | Adds Dungeon Chest Keys to your inventory |
| `/mock kuudrakeys on` | A Paid Chest needs its Kuudra Key in your inventory. Off, it opens without one, but takes one that is there |
| `/mock kuudrakeys infernal 2` | Adds Kuudra Keys of this tier to your inventory |
| `/mock sackkeys 0` | How many of them `/mock sack` shows |
| `/mock kuudragone` | A Fiery paid chest right after the fight, whose free chest you took. It says so only when you click its button |
| `/mock stars 7` | How many stars the armour in the next Kuudra chests has, 0 to 10 |
| `/mock vesuvius` | Vesuvius's list in the Forgotten Skull: the same Kuudra runs without the dungeons'. Of a run's two chests you can claim one. `/mock vesuvius npc` puts him in front of you |
| `/mock passerby front` or `beside` | After `npc`: another player in front of him or next to him, whose profile opens when you click them |
| `/mock kuudradown` | The chat line of a won Kuudra fight |
| `/mock unknown floor` or `tier` | A chest that doesn't show its floor (it has no essence) or tier. The floor one only works before you open another floor's chests |
| `/mock late` | A Bedrock chest that opens empty. Send it again to fill it |
| `/mock storage` | A player's own chest named Obsidian, which must not get a panel |
| `/mock reopen` | The chest whose rewards you took last, opened again |
| `/mock title <text>` | An F6 chest under any title, with `&` for colours |
| `/mock quiet on` or `off` | Whether the button of a rerolled chest looks as if it was never used |

### Where you are

| Command | What it does |
| --- | --- |
| `/mock sidebar F6`, `hub`, `kuudra [1-5]`, `skull`, `off` or `none` | SkyBlock's sidebar in that dungeon, in the Dungeon Hub, in a Kuudra fight of that tier (5 is Infernal), in the Forgotten Skull, back in the village as when you join, or no sidebar, as anywhere but SkyBlock |
| `/mock tab 12` or `off` | "Unclaimed chests: 12" in the tab list, as in the Dungeon Hub |
| `/mock enter F6` | Start a run: that line, and Mort's first line in chat. `/mock sidebar off` leaves the dungeon |
| `/mock lobby` | Another lobby: the world changes, as it does on Hypixel, but the sidebar stays as it is |
| `/mock profile 2` | The chat line of joining another SkyBlock profile. You start on 1 |
| `/mock run M7 [score]` | The chat of a finished run, score 305 unless you give one. It fills the meter |
| `/mock run M7 drop` | The same, and your selected drop was in it, with the note that Hypixel plays for it |

### RNG meter and dyes

| Command | What it does |
| --- | --- |
| `/rng`, `/rng cata M7` | The RNG meter menus. Click a drop to select or deselect it, or **Reset RNG Drop** to deselect it |
| `/mock meter M7 150000` | Set a floor's stored score and open its meter |
| `/rng slayer`, `/rng slayer zombie` | The slayers' RNG meter menus |
| `/mock slayer zombie stored 2000000` | Set a slayer's stored XP and open its meter |
| `/mock slayer zombie new` | Select a drop that the mod doesn't know, and open the list of slayers, which doesn't say what that one needs |
| `/mock slayer zombie 5` | A tier 5 quest: the boss in the sidebar, and two seconds later the chat of the finished quest. It fills the meter |
| `/mock slayer zombie 5 drop` | The same, and your selected drop fell |
| `/dyes` | Vincent's menu with this SkyBlock year's three dyes |
| `/mock dyes` | The same with Tentacle at 3x, and Livid and Necron at 2x, as if Hypixel had changed its dyes. The mod goes by that until `/dyes` |

### Kismets and items

| Command | What it does |
| --- | --- |
| `/mock helmet double`, `delete` or `off` | A High Class Archfiend Helmet that does that to every item of the chests you buy |
| `/mock kismets 3` | Puts that many Kismet Feathers in your inventory and **clears everything else** in it |
| `/mock sack 12` | The Dungeon Sack's menu with that many Kismet Feathers |
| `/mock sackchat -1` | The chat line for Kismets going in or out of the sack |

### Boosts, shops and warps

| Command | What it does |
| --- | --- |
| `/mock boosts none`, `some` or `max` | What the boost menus show. Then run `/tyche setup` |
| `/mock carry` | A Treasure Artifact in your inventory, where it counts like one in the bag |
| `/accessories`, `/attributemenu`, `/pets`, `/mock community`, `/mock shop` | The boost menus |
| `/sblevels` | Your SkyBlock level. Two menus on are the perks of the Essence Shops, at the level of `/mock boosts` |
| `/mock bossluck hidden` | The menus call Boss Luck something else, so it can't be read. `shown` undoes it |
| `/mock iceshop 5` | The Ice Essence Shop with that level of Cooled Forges |
| `/mock bazaar 1.125` | An item in the Bazaar whose Sell Instantly button names that tax |
| `/mock arrive late`, `pieces`, `old`, `lag` or `at_once` | How the items of the Accessory Bag, the Attribute Menu and Pets come: the last one 2 ticks after the others, row by row, after those of the page before, or all of them after a silence of 12 ticks. With `late` the way on in `/sblevels` comes after 12 ticks. `at_once` undoes it |
| `/call elizabeth` | Rings three times, then opens the Community Shop. With `/mock abiphone busy` nobody answers, with `off` it doesn't ring (`on` to undo) |
| `/warp elizabeth`, `/warp dungeon_hub` | Says where Hypixel would warp you. Elizabeth then stands in front of you, and a right click on her opens her shop |
| `/joininstance <name>` | Says whether Hypixel has that instance, so `/m5` or `/t2` shows where it would send you |

### Reset

| Command | What it does |
| --- | --- |
| `/mock reset` | Empty meters, default boosts and new runs at Croesus |

### Trying the tracker

To see the profit tracker, open a reward chest, finish a run or use `/mock sidebar hub`. After a run it stays until `/mock lobby`. To try it, enter a floor, finish the run with `/mock run F6`, and take the rewards of `/mock reward F6` chests.

It switches to Kuudra with `/mock sidebar skull`, after `/mock kuudradown` and in every Kuudra menu.
Its statistics count these chests like real ones, which is one more reason to test in a separate folder.

---

## What it can't tell you

The titles "Bedrock" and "Obsidian", and where the loot, Close and feather sit in those chests, are from screenshots of a real
F6 run. The rest is written from the same assumptions as the mod: item names, lore, chat wording and the other titles come from
other mods' source code and the wiki. If Hypixel words something differently, the mod works here and fails there.
Loot rolls are only roughly like Hypixel's, meter requirements are worked out from drop chances, and the Crimson
Essence amounts below Infernal are made up. Prices are the real live ones.

---

## The automatic run-through

`./gradlew :testkit:runClientGameTest` starts a real client, clicks through all of this and checks what Tyche
shows. GitHub Actions runs it for every pull request.
