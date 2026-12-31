#!/usr/bin/env python3
"""Compares the loot files with the Hypixel SkyBlock Wiki and prints what differs.

Run it with:  python3 tools/check-loot.py [loot folder]
The folder defaults to src/main/resources/tyche/loot. Each difference is one line: chest, drop, field, ours, wiki.
It exits with 0 if nothing differs, 1 if something does, and 2 if a page or table could not be read.
It skips usualPrice, meterDrop, Infernal's guaranteed drops, the dyes of Kuudra, the key prices and the slayers.
"""
import json, re, sys, time, urllib.parse, urllib.request
from pathlib import Path

WIKI = "https://hypixelskyblock.minecraft.wiki"
ROOT = Path(__file__).resolve().parent.parent / "src/main/resources/tyche/loot"
differences, failures, pages = [], [], {}
# Where the game showed something else than the wiki has: see "Seen in the game" in docs/loot-data.md. (chest, field): the wiki's number then.
SEEN_OTHERWISE = {(f"{floor}/{tier}", "baseCost"): cost for floor, costs in {"m1": (25000, 50000, 100000, 250000), "m2": (50000, 100000, 200000, 500000)}.items()
                  for tier, cost in zip(("gold", "diamond", "emerald", "obsidian"), costs)}
SEEN_OTHERWISE["m5/wood", "quality"] = 135

def check(chest, drop, field, ours, wiki):
    if ours != wiki and SEEN_OTHERWISE.get((chest, field)) != wiki:
        differences.append(f"{chest}, {drop}, {field}: ours {ours}, wiki {wiki}")

def tabs(page):
    """The page's tabs, as {tab name: wikitext}. Each page is fetched once."""
    if page not in pages:
        query = urllib.parse.urlencode({"action": "parse", "format": "json", "prop": "wikitext", "redirects": 1, "page": page})
        request = urllib.request.Request(f"{WIKI}/api.php?{query}", headers={"User-Agent": "loot-check"})
        time.sleep(0.5)
        with urllib.request.urlopen(request, timeout=30) as response:
            text = json.load(response)["parse"]["wikitext"]["*"]
        parts = re.split(r"^\|-\|\s*([^=\n]+?)\s*=", text, flags=re.M)
        pages[page] = {name.lower(): body for name, body in zip(parts[1::2], parts[2::2])}
    return pages[page]

def number(text):
    """The number in a cell such as 2,000 or {{Chance|1.5%|1|66|runs}}. A cell that says never is 0."""
    found = re.search(r"(?:\{\{\w+\|)?\s*([\d,]*\.?\d+)", text)
    if not found:
        raise ValueError(f"no number in {text!r}")
    value = float(found[1].replace(",", ""))
    return int(value) if value.is_integer() else value

def lookup(items):
    names = {}
    for key, item in items.items():
        for name in [item["name"], *item.get("aliases", [])]:
            names.setdefault(name.lower(), []).append(key)
    return names

def item_id(name, names, ours):
    """The id for a wiki name. Of two items with one name, the one the chest has."""
    book = re.sub(r"^Enchanted Book &(.*)&$", r"\1", name)
    if book != name:
        name = re.sub(r" (\d+)$", lambda m: " " + "I II III IV V VI VII VIII IX X".split()[int(m[1]) - 1], book)
    rarity = re.match(r"\$(\w+)\$ (.*)", name)  # "$epic$ Spirit Pet" and "$legendary$ Spirit Pet"
    if rarity:
        name = "Epic Spirit Pet" if rarity[1] == "epic" and rarity[2] == "Spirit Pet" else rarity[2]
    found = names.get(name.lower()) or names.get(name.lower() + " i") or [name]
    if name.endswith(" Shard") and found == [name]:  # guaranteed shards are not in items.json
        found = ["SHARD_" + name.removesuffix(" Shard").upper().replace(" ", "_")]
    return next((key for key in found if key in ours), found[0])

def compare_rows(chest, ours, wiki, fields):
    for key in sorted(ours.keys() | wiki.keys(), key=str):
        drop = key if isinstance(key, str) else f"{key[0]} x{key[1]:g}"
        if key not in ours or key not in wiki:
            check(chest, drop, "drop", "has it" if key in ours else "missing", "has it" if key in wiki else "missing")
            continue
        for field in fields:
            check(chest, drop, field, ours[key][field], wiki[key][field])

def dungeon(chest, data, text, names):
    base = re.search(r"Base \{\{C\|([\d,]+)\}\}", text)
    plain = re.search(r"No Bonuses, \{\{Aqua\|(\d+)\}\}", text)
    rows = re.findall(r"\{\{Catacombs Chest Loot Table Entry(.*?)\n\}\}", text, flags=re.S)
    if not base or not plain or not rows or len(rows) != text.count("{{Catacombs Chest Loot Table Entry"):
        raise ValueError("chest table not understood")
    ours = {drop["id"]: drop for drop in data["drops"]}
    wiki, shards, essence = {}, [], {"undeadEssence": 0, "witherEssence": 0, "essenceWeight": 0}
    for row in rows:
        cell = dict(re.findall(r"^\|\s*(\w+)\s*=\s*(.*?)\s*$", row, flags=re.M))
        entry = cell["entry"]
        # A shard that the chest holds one of says "drops instead" in place of "guaranteed".
        guaranteed = re.search("guaranteed|drops instead", cell["average_chance_no_bonuses"])
        amount = re.fullmatch(r"(\d+) (Undead|Wither) Essence", entry)
        if amount and guaranteed:
            essence[amount[2].lower() + "Essence"] = int(amount[1])
        elif amount:  # the rows for 1 essence: only Wither's weight is in our files
            if amount[2] == "Wither":
                essence["essenceWeight"] = number(cell["weight"])
        elif guaranteed:
            shards.append(item_id(entry, names, data["shards"]))
        else:
            wiki[item_id(entry, names, ours)] = {
                "addedCost": number(cell["added_cost"]), "quality": number(cell["quality"]),
                "weight": number(cell["weight"]), "chance": number(cell["average_chance_no_bonuses"]),
                "maxChance": number(cell["average_chance_max_bonuses"])}
    check(chest, "chest", "baseCost", data["baseCost"], number(base[1]))
    check(chest, "chest", "plainQuality", data["plainQuality"], number(plain[1]))
    # The page only gives the column's quality: the chest's own, or on some top chests that of an S+ (5% more).
    if data["plainQuality"] not in (data["quality"], data["quality"] * 105 // 100):
        check(chest, "chest", "quality", data["quality"], number(plain[1]))
    for field, value in essence.items():
        check(chest, "chest", field, data[field], value)
    check(chest, "chest", "shards", sorted(data["shards"]), sorted(shards))
    compare_rows(chest, ours, wiki, ["addedCost", "quality", "weight", "chance", "maxChance"])

def kuudra(chest, data, text, names):
    paid = text.partition("Paid Chest (Slot 1 and 2)")[2]
    first, found, second = paid.partition("Second Slot")
    if not found:
        raise ValueError("slot tables not found")
    for slot, table in (("slot1", first), ("slot2", second.partition("\n|}")[0])):
        ours = {(drop["id"], drop.get("count", 1)): drop for drop in data[slot]}
        wiki = {}
        for row in re.split(r"^\|-", table, flags=re.M):
            item = re.search(r"\{\{Item\|([^|}]+)(.*?)\}\}\s*\n\|\{\{aqua\|", row)
            if not item:
                if "{{aqua|" in row:
                    raise ValueError(f"row not understood: {row.strip()[:80]!r}")
                continue
            enchant = re.search(r"enchant=([^|}]+)", item[2])
            amount = re.search(r"amount=(\d+)", item[2])
            name = enchant[1] if enchant else item[1]
            count = int(amount[1]) if amount else 1
            key = item_id(name.strip(), names, [drop["id"] for drop in data[slot]])
            wiki[key, count] = {"weight": number(row.split("{{aqua|")[1]), "chance": number(row[row.index("{{Chance|"):])}
        if not wiki:
            raise ValueError(f"no drops found for {slot}")
        compare_rows(f"{chest} {slot}", ours, wiki, ["weight", "chance"])

def main():
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT
    try:
        names = lookup(json.loads((root / "items.json").read_text()))
    except (OSError, ValueError) as error:
        sys.exit(print(f"FAILED: items.json: {error}") or 2)
    files = sorted(path for path in root.glob("*/*.json") if path.parent.name != "slayer")
    expected = 7 * 5 + 7 * 5 + 6 + 5  # F1-F7 and M1-M7, a Bedrock chest on floors 5-7 of each, and Kuudra
    if len(files) != expected:
        failures.append(f"{root}: found {len(files)} chest files, expected {expected}")
    for path in files:
        chest = f"{path.parent.name}/{path.stem}"
        try:
            data = json.loads(path.read_text())
            page = urllib.parse.unquote(data["source"].split("/w/", 1)[1])
            if path.parent.name != "kuudra":
                page = page.removesuffix("/Loot").removesuffix("/Master_Mode_Loot")
                page += "/Master_Mode_Loot" if path.parent.name.startswith("m") else "/Loot"
            found = tabs(page)
            if path.stem not in found:
                raise ValueError(f"no {path.stem} tab on {page}")
            (kuudra if path.parent.name == "kuudra" else dungeon)(chest, data, found[path.stem], names)
        except Exception as error:  # anything unread is a failure, never "no differences"
            failures.append(f"{chest}: {type(error).__name__}: {error}")
    for line in differences:
        print(line)
    for line in failures:
        print("FAILED:", line)
    if not differences and not failures:
        print(f"No differences: {len(files)} chests match {len(pages)} wiki pages.")
    sys.exit(2 if failures else 1 if differences else 0)

if __name__ == "__main__":
    main()
