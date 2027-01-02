package dev.lokaa.tyche.testkit;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.lokaa.tyche.core.KuudraTables;
import dev.lokaa.tyche.core.LootItem;
import dev.lokaa.tyche.core.LootTables;
import dev.lokaa.tyche.core.Slayers;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

/**
 * Stands in for Hypixel in a singleplayer world. Everything here runs on the server side, which on your own computer
 * is the world you opened, so on a real server this mod does nothing.
 */
public final class TycheTestKit implements ModInitializer {

    /** Keeps what Tyche learns here apart from your own SkyBlock profiles. */
    private static final String PROFILE = "00000000-0000-4000-8000-000000000001";
    /** In front of a chest's loot: another chest than the floor's top one. */
    private static final Map<String, String> CHESTS = Map.of("WOOD", "Wood", "GOLD", "Gold", "DIAMOND", "Diamond", "EMERALD", "Emerald",
            "OBSIDIAN", "Obsidian");
    private static final Set<String> INSTANCES = instances();

    private interface Action {
        void run(ServerPlayer player);
    }

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> register(dispatcher));
        ServerTickEvents.END_SERVER_TICK.register(Boosts::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> MockMenu.tick());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Npcs.clear());
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                player instanceof ServerPlayer p && Npcs.clicked(p, entity) ? InteractionResult.SUCCESS : InteractionResult.PASS);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Sidebar.village(handler.getPlayer());
            Text.plain(handler.getPlayer(), "Profile ID: " + PROFILE, ChatFormatting.DARK_GRAY);
            Text.kit(handler.getPlayer(), "Type /mock to open the fake Hypixel menus.");
        });
    }

    private static int slayer(CommandContext<CommandSourceStack> c, BiConsumer<ServerPlayer, Slayers.Slayer> what) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "slayer");
        Slayers.Slayer slayer = Slayers.of(name);
        return act(c, p -> {
            if (slayer == null) Text.kit(p, "Hypixel has no slayer called " + name + ".");
            else what.accept(p, slayer);
        });
    }

    private static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("mock")
                .executes(c -> act(c, TycheTestKit::hub))
                .then(Commands.literal("croesus").executes(c -> act(c, Chests::croesus))
                        .then(Commands.literal("npc").executes(c -> act(c, Npcs::croesus)))
                        .then(Commands.argument("older", IntegerArgumentType.integer(0, 41)).executes(c -> {
                            Chests.fill(IntegerArgumentType.getInteger(c, "older"), false);
                            return act(c, Chests::croesus);
                        }).then(Commands.literal("opened").executes(c -> {
                            Chests.fill(IntegerArgumentType.getInteger(c, "older"), true);
                            return act(c, Chests::croesus);
                        }))))
                .then(Commands.literal("chest").then(floor()
                        .executes(c -> chest(c, ""))
                        .then(Commands.argument("loot", StringArgumentType.greedyString())
                                .suggests((c, b) -> {
                                    LootTables.Floor f = LootTables.floor(StringArgumentType.getString(c, "floor"));
                                    return SharedSuggestionProvider.suggest(f == null ? List.<String>of() : Stream.concat(CHESTS.keySet().stream(),
                                            f.items().stream().filter(LootItem::rngEligible).map(LootItem::key)).toList(), b);
                                })
                                .executes(c -> chest(c, StringArgumentType.getString(c, "loot"))))))
                .then(Commands.literal("reward").then(floor()
                        .executes(c -> reward(c, ""))
                        .then(Commands.argument("loot", StringArgumentType.greedyString())
                                .executes(c -> reward(c, StringArgumentType.getString(c, "loot"))))))
                .then(Commands.literal("kuudra").then(Commands.argument("tier", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(KuudraTables.all().keySet(), b))
                        .executes(c -> kuudra(c, ""))
                        .then(Commands.argument("loot", StringArgumentType.greedyString())
                                .executes(c -> kuudra(c, StringArgumentType.getString(c, "loot"))))))
                .then(Commands.literal("kuudragone").executes(c -> act(c, Chests::paidAfterFree)))
                .then(Commands.literal("vesuvius").executes(c -> act(c, Chests::vesuvius))
                        .then(Commands.literal("npc").executes(c -> act(c, Npcs::vesuvius))))
                .then(Commands.literal("passerby")
                        .then(Commands.literal("front").executes(c -> act(c, p -> Npcs.passerby(p, true))))
                        .then(Commands.literal("beside").executes(c -> act(c, p -> Npcs.passerby(p, false)))))
                .then(Commands.literal("kuudradown").executes(c -> act(c, p -> Text.plain(p, "                               KUUDRA DOWN!", ChatFormatting.GOLD))))
                .then(Commands.literal("unknown")
                        .then(Commands.literal("floor").executes(c -> act(c, Chests::unknownFloor)))
                        .then(Commands.literal("tier").executes(c -> act(c, Chests::unknownTier))))
                .then(Commands.literal("sidebar")
                        .then(Commands.literal("off").executes(c -> act(c, Sidebar::village)))
                        .then(Commands.literal("hub").executes(c -> act(c, Sidebar::dungeonHub)))
                        .then(Commands.literal("kuudra").executes(c -> act(c, p -> Sidebar.kuudra(p, 5)))
                                .then(Commands.argument("tier", IntegerArgumentType.integer(1, 5)).executes(c -> act(c, p -> Sidebar.kuudra(p, IntegerArgumentType.getInteger(c, "tier"))))))
                        .then(Commands.literal("skull").executes(c -> act(c, Sidebar::skull)))
                        .then(Commands.literal("none").executes(c -> act(c, Sidebar::hide)))
                        .then(floor().executes(c -> {
                            LootTables.Floor f = floor(c);
                            return f == null ? 0 : act(c, p -> Sidebar.dungeon(p, f.id()));
                        })))
                .then(Commands.literal("tab")
                        .then(Commands.literal("off").executes(c -> act(c, TabList::hide)))
                        .then(Commands.argument("unclaimed", IntegerArgumentType.integer(0, 999))
                                .executes(c -> act(c, p -> TabList.hub(p, IntegerArgumentType.getInteger(c, "unclaimed"))))))
                .then(Commands.literal("enter").then(floor().executes(c -> {
                    LootTables.Floor f = floor(c);
                    return f == null ? 0 : act(c, p -> {
                        Sidebar.dungeon(p, f.id());
                        Text.plain(p, "[NPC] Mort: Here, I found this map when I first entered the dungeon.", ChatFormatting.YELLOW);
                    });
                })))
                .then(Commands.literal("lobby").executes(c -> act(c, TycheTestKit::changeLobby)))
                .then(Commands.literal("reopen").executes(c -> act(c, Chests::reopen)))
                .then(Commands.literal("quiet")
                        .then(Commands.literal("on").executes(c -> act(c, p -> Chests.quiet = true)))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Chests.quiet = false))))
                .then(Commands.literal("goback")
                        .then(Commands.literal("on").executes(c -> act(c, p -> Chests.goBack = true)))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Chests.goBack = false))))
                .then(Commands.literal("lag")
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(0, 100)).executes(c -> act(c, p -> MockMenu.lag = IntegerArgumentType.getInteger(c, "ticks")))))
                .then(Commands.literal("gap")
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(0, 20)).executes(c -> act(c, p -> MockMenu.gap = IntegerArgumentType.getInteger(c, "ticks")))))
                .then(Commands.literal("tps")
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 20)).executes(c -> act(c, p -> MockMenu.tps = IntegerArgumentType.getInteger(c, "ticks")))))
                .then(Commands.literal("milestone")
                        .then(Commands.literal("here").executes(c -> act(c, p -> Chests.tooLow(null, false))))
                        .then(floor().executes(c -> tooLow(c, true)).then(Commands.literal("chat").executes(c -> tooLow(c, false)))))
                .then(Commands.literal("nokey")
                        .then(Commands.literal("on").executes(c -> act(c, p -> Chests.noKey = true)))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Chests.noKey = false))))
                .then(Commands.literal("kuudrakeys")
                        .then(Commands.literal("on").executes(c -> act(c, p -> Chests.kuudraKeys = true)))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Chests.kuudraKeys = false)))
                        .then(Commands.argument("tier", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(KuudraTables.all().keySet(), b))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64)).executes(c -> {
                                    KuudraTables.Tier tier = KuudraTables.tier(StringArgumentType.getString(c, "tier").toUpperCase(Locale.ROOT));
                                    return tier == null ? 0 : act(c, p -> Kismets.kuudraKeys(p, tier, IntegerArgumentType.getInteger(c, "amount")));
                                }))))
                .then(Commands.literal("nokismet")
                        .then(Commands.literal("on").executes(c -> act(c, p -> Chests.noKismet = true)))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Chests.noKismet = false))))
                .then(Commands.literal("nowheel")
                        .then(Commands.literal("on").executes(c -> act(c, p -> Chests.noWheel = true)))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Chests.noWheel = false))))
                .then(Commands.literal("keys").then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                        .executes(c -> act(c, p -> Kismets.keys(p, IntegerArgumentType.getInteger(c, "amount"))))))
                .then(Commands.literal("sackkeys").then(Commands.argument("amount", IntegerArgumentType.integer(0, 20_000))
                        .executes(c -> act(c, p -> Kismets.storedKeys = IntegerArgumentType.getInteger(c, "amount")))))
                .then(Commands.literal("helmet")
                        .then(Commands.literal("double").executes(c -> act(c, p -> Chests.helmet = "JACKPOT! You just DOUBLED")))
                        .then(Commands.literal("delete").executes(c -> act(c, p -> Chests.helmet = "WOMP WOMP! You just DELETED")))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Chests.helmet = null))))
                .then(Commands.literal("kismets").then(Commands.argument("amount", IntegerArgumentType.integer(0, 640))
                        .executes(c -> act(c, p -> Kismets.inventory(p, IntegerArgumentType.getInteger(c, "amount"))))))
                .then(Commands.literal("profile").then(Commands.argument("number", IntegerArgumentType.integer(1, 9))
                        .executes(c -> act(c, p -> Text.plain(p, "Profile ID: " + PROFILE.substring(0, PROFILE.length() - 1)
                                + IntegerArgumentType.getInteger(c, "number"), ChatFormatting.DARK_GRAY)))))
                .then(Commands.literal("sack").then(Commands.argument("amount", IntegerArgumentType.integer(0, 20_000))
                        .executes(c -> act(c, p -> Kismets.sack(p, IntegerArgumentType.getInteger(c, "amount"))))))
                .then(Commands.literal("sackchat").then(Commands.argument("change", IntegerArgumentType.integer(-20_000, 20_000))
                        .executes(c -> act(c, p -> Kismets.chat(p, IntegerArgumentType.getInteger(c, "change"))))))
                .then(Commands.literal("late").executes(c -> act(c, Chests::late)))
                .then(Commands.literal("storage").executes(c -> act(c, Chests::storage)))
                .then(Commands.literal("title").then(Commands.argument("title", StringArgumentType.greedyString())
                        .executes(c -> act(c, p -> Chests.titled(p, StringArgumentType.getString(c, "title").replace('&', '\u00a7'))))))
                .then(Commands.literal("run").then(floor()
                        .executes(c -> run(c, 305, false))
                        .then(Commands.literal("drop").executes(c -> run(c, 305, true)))
                        .then(Commands.argument("score", IntegerArgumentType.integer(0, 320))
                                .executes(c -> run(c, IntegerArgumentType.getInteger(c, "score"), false)))))
                .then(Commands.literal("exact").then(floor().then(Commands.argument("treasure", IntegerArgumentType.integer(0, 3)).executes(c -> {
                    LootTables.Floor f = floor(c);
                    return f == null ? 0 : act(c, p -> Chests.exact(p, f, IntegerArgumentType.getInteger(c, "treasure")));
                }))))
                .then(Commands.literal("carry").executes(c -> act(c, Boosts::carry)))
                .then(Commands.literal("meter").then(floor()
                        .then(Commands.argument("stored", IntegerArgumentType.integer(0)).executes(c -> {
                            LootTables.Floor f = floor(c);
                            if (f == null) return 0;
                            int stored = IntegerArgumentType.getInteger(c, "stored");
                            return act(c, p -> {
                                Meters.setStored(p, f.id(), stored);
                                Meters.floor(p, f, 0);
                            });
                        }))))
                .then(Commands.literal("slayer").then(Commands.argument("slayer", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Slayers.all().stream().map(s -> s.id().toLowerCase(Locale.ROOT)), b))
                        .then(Commands.literal("stored").then(Commands.argument("stored", IntegerArgumentType.integer(0)).executes(c -> slayer(c, (p, s) -> {
                            SlayerMeters.setStored(p, s, IntegerArgumentType.getInteger(c, "stored"));
                            SlayerMeters.open(p, s);
                        }))))
                        .then(Commands.literal("new").executes(c -> slayer(c, SlayerMeters::selectNew)))
                        .then(Commands.argument("tier", IntegerArgumentType.integer(1, 5))
                                .executes(c -> slayer(c, (p, s) -> SlayerMeters.quest(p, s, IntegerArgumentType.getInteger(c, "tier"), false)))
                                .then(Commands.literal("drop").executes(c -> slayer(c, (p, s) -> SlayerMeters.quest(p, s, IntegerArgumentType.getInteger(c, "tier"), true)))))))
                .then(boosts())
                .then(Commands.literal("emissary").executes(c -> act(c, Chests::emissary)))
                .then(Commands.literal("shop").executes(c -> act(c, Boosts::essenceShop)))
                .then(Commands.literal("bossluck")
                        .then(Commands.literal("hidden").executes(c -> act(c, p -> Boosts.hideBossLuck(true))))
                        .then(Commands.literal("shown").executes(c -> act(c, p -> Boosts.hideBossLuck(false)))))
                .then(Commands.literal("iceshop").then(Commands.argument("forges", IntegerArgumentType.integer(0, 5))
                        .executes(c -> act(c, p -> Boosts.iceShop(p, IntegerArgumentType.getInteger(c, "forges"))))))
                .then(Commands.literal("stars").then(Commands.argument("stars", IntegerArgumentType.integer(0, 10))
                        .executes(c -> act(c, p -> Chests.stars = IntegerArgumentType.getInteger(c, "stars")))))
                .then(Commands.literal("bazaar").then(Commands.argument("tax", StringArgumentType.word())
                        .executes(c -> act(c, p -> Boosts.bazaar(p, StringArgumentType.getString(c, "tax"))))))
                .then(Commands.literal("dyes").executes(c -> act(c, p -> Boosts.dyes(p, true))))
                .then(arrivals())
                .then(Commands.literal("abiphone")
                        .then(Commands.literal("on").executes(c -> act(c, p -> Boosts.abiphone(Boosts.Abiphone.ON))))
                        .then(Commands.literal("busy").executes(c -> act(c, p -> Boosts.abiphone(Boosts.Abiphone.BUSY))))
                        .then(Commands.literal("off").executes(c -> act(c, p -> Boosts.abiphone(Boosts.Abiphone.OFF)))))
                .then(Commands.literal("community").executes(c -> act(c, p -> Boosts.communityShop(p, false))))
                .then(Commands.literal("reset").executes(c -> act(c, p -> {
                    Meters.reset(p);
                    SlayerMeters.reset(p);
                    Chests.helmet = null;
                    Chests.goBack = Chests.kuudraKeys = Chests.noKey = Chests.noKismet = Chests.noWheel = false;
                    Kismets.storedKeys = 9;
                    MockMenu.lag = MockMenu.gap = 0;
                    MockMenu.tps = 20;
                    Boosts.reset(p);
                    Npcs.clear();
                    TabList.hide(p);
                    Chests.newRun(null);
                    Text.kit(p, "Meters, boosts and Croesus are back to the start.");
                }))));

        // Hypixel's own commands, for the links and shortcuts in Tyche.
        d.register(Commands.literal("rng").executes(c -> act(c, Meters::floorList))
                .then(Commands.literal("cata").then(Commands.argument("floor", StringArgumentType.word()).executes(c -> {
                    // Hypixel takes 7 for Floor 7 and M7 for Master Mode Floor 7.
                    String name = StringArgumentType.getString(c, "floor");
                    LootTables.Floor floor = LootTables.floor(name.matches("[1-7]") ? "F" + name : name);
                    return act(c, p -> {
                        if (floor == null) Text.kit(p, "Hypixel has no RNG meter called " + name + ".");
                        else Meters.floor(p, floor, 0);
                    });
                })))
                .then(Commands.literal("slayer").executes(c -> act(c, SlayerMeters::list))
                        .then(Commands.argument("slayer", StringArgumentType.word()).executes(c -> slayer(c, SlayerMeters::open)))));
        d.register(Commands.literal("accessories").executes(c -> act(c, p -> Boosts.accessories(p, 1))));
        d.register(Commands.literal("attributemenu").executes(c -> act(c, p -> Boosts.attributes(p, 1))));
        d.register(Commands.literal("dyes").executes(c -> act(c, p -> Boosts.dyes(p, false))));
        d.register(Commands.literal("sblevels").executes(c -> act(c, Boosts::leveling)));
        d.register(Commands.literal("pets").executes(c -> act(c, p -> Boosts.pets(p, 1))));
        d.register(Commands.literal("call").then(Commands.argument("contact", StringArgumentType.word())
                .executes(c -> act(c, p -> Boosts.call(p, StringArgumentType.getString(c, "contact"))))));
        d.register(Commands.literal("warp").then(Commands.argument("place", StringArgumentType.word()).executes(c -> {
            String place = StringArgumentType.getString(c, "place");
            return act(c, p -> {
                Text.kit(p, place.equals("dungeon_hub") ? "Hypixel would now warp you to the Dungeon Hub."
                        : place.equals("elizabeth") ? "Hypixel would now warp you to Elizabeth."
                        : "The test kit knows no warp called " + place + ".");
                if (place.equals("elizabeth")) Npcs.elizabeth(p);
            });
        })));
        d.register(Commands.literal("joininstance").then(Commands.argument("instance", StringArgumentType.word()).executes(c -> {
            String name = StringArgumentType.getString(c, "instance");
            boolean known = INSTANCES.contains(name);
            return act(c, p -> Text.kit(p, known ? "Hypixel would now send you to " + name + "."
                    : "Hypixel has no instance called " + name + "."));
        })));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> boosts() {
        var out = Commands.literal("boosts");
        for (Boosts.Level level : Boosts.Level.values()) {
            out.then(Commands.literal(level.name().toLowerCase(Locale.ROOT)).executes(c -> act(c, p -> {
                Boosts.setLevel(p, level);
                Text.kit(p, "Your fake loot boosts are now: " + Boosts.describe(p) + ". Run /tyche setup to read them.");
            })));
        }
        return out;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> arrivals() {
        var out = Commands.literal("arrive");
        for (Boosts.Arrival arrival : Boosts.Arrival.values()) {
            out.then(Commands.literal(arrival.name().toLowerCase(Locale.ROOT)).executes(c -> act(c, p -> Boosts.arrival(arrival))));
        }
        return out;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> floor() {
        return Commands.argument("floor", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(LootTables.all().keySet(), b));
    }

    private static LootTables.Floor floor(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        LootTables.Floor f = LootTables.floor(StringArgumentType.getString(c, "floor"));
        if (f == null) act(c, p -> Text.kit(p, "Use F1-F7 or M1-M7."));
        return f;
    }

    private static int tooLow(CommandContext<CommandSourceStack> c, boolean says) throws CommandSyntaxException {
        LootTables.Floor f = floor(c);
        return f == null ? 0 : act(c, p -> Chests.tooLow(f, says));
    }

    private static int act(CommandContext<CommandSourceStack> c, Action action) throws CommandSyntaxException {
        action.run(c.getSource().getPlayerOrException());
        return 1;
    }

    /** Opens the run screen and then the chest, as if you had clicked through Croesus, so the mod learns the floor. */
    private static int chest(CommandContext<CommandSourceStack> c, String loot) throws CommandSyntaxException {
        return chest(c, loot, true);
    }

    /** Opens the chest alone, the way it stands at the end of a run. */
    private static int reward(CommandContext<CommandSourceStack> c, String loot) throws CommandSyntaxException {
        return chest(c, loot, false);
    }

    private static int chest(CommandContext<CommandSourceStack> c, String loot, boolean croesus) throws CommandSyntaxException {
        LootTables.Floor top = floor(c);
        if (top == null) return 0;
        List<String> keys = split(loot);
        String named = keys.isEmpty() ? null : CHESTS.get(keys.get(0).toUpperCase(Locale.ROOT));
        LootTables.Floor f = named != null ? LootTables.chest(top.id(), named) : top;
        List<LootItem> items = new ArrayList<>();
        for (String key : named != null ? keys.subList(1, keys.size()) : keys) {
            LootItem it = f.item(key.toUpperCase(Locale.ROOT));
            if (it == null || !it.rngEligible()) return act(c, p -> Text.kit(p, f.id() + " " + f.chestName() + " has no drop called " + key + ". Press Tab for the list."));
            items.add(it);
        }
        return act(c, p -> {
            if (croesus) {
                Chests.newRun(top.id());
                Chests.croesus(p);
                Chests.run(p, top);
            }
            Chests.chest(p, f, items, croesus);
        });
    }

    private static int kuudra(CommandContext<CommandSourceStack> c, String loot) throws CommandSyntaxException {
        KuudraTables.Tier t = KuudraTables.all().get(StringArgumentType.getString(c, "tier").toUpperCase(Locale.ROOT));
        if (t == null) return act(c, p -> Text.kit(p, "Use BASIC, HOT, BURNING, FIERY or INFERNAL."));
        List<KuudraTables.SlotItem> items = new ArrayList<>();
        for (String tag : split(loot)) {
            KuudraTables.SlotItem found = null;
            for (List<KuudraTables.SlotItem> slot : List.of(t.slot1(), t.slot2())) {
                for (KuudraTables.SlotItem it : slot) if (found == null && it.tag().equalsIgnoreCase(tag)) found = it;
            }
            if (found == null) return act(c, p -> Text.kit(p, t.name() + " Kuudra has no drop called " + tag + "."));
            items.add(found);
        }
        return act(c, p -> {
            // Its chest is only reached through the run's screen, which is how the mod tells one run from the next.
            Chests.kuudraRun(p, t);
            Chests.kuudraChest(p, t, items);
        });
    }

    private static List<String> split(String loot) {
        return loot.isBlank() ? List.of() : List.of(loot.trim().split("\\s+"));
    }

    private static int run(CommandContext<CommandSourceStack> c, int score, boolean drop) throws CommandSyntaxException {
        LootTables.Floor f = floor(c);
        return f == null ? 0 : act(c, p -> Meters.finishRun(p, f, score, drop));
    }

    private static void hub(ServerPlayer player) {
        MockMenu menu = new MockMenu("Tyche Test Kit");
        menu.put(10, MockItem.of("ender_chest", "Croesus", ChatFormatting.GOLD, "Reward chests for every floor", "and Kuudra tier."),
                () -> Chests.croesus(player));
        menu.put(12, MockItem.of("painting", "RNG Meter", ChatFormatting.LIGHT_PURPLE, "Same as /rng."), () -> Meters.floorList(player));
        menu.put(14, MockItem.of("wither_skeleton_skull", "Finish an M7 run", ChatFormatting.RED, "Sends the end-of-run chat, score 305.",
                "For another floor: /mock run F7"), () -> {
            player.closeContainer();
            Meters.finishRun(player, LootTables.floor("M7"), 305, false);
        });
        menu.put(16, MockItem.of("soul_sand", "Undead Essence Shop", ChatFormatting.DARK_PURPLE, "Malik's shop, with Boss Luck."),
                () -> Boosts.essenceShop(player));
        int slot = 28;
        for (Boosts.Level level : Boosts.Level.values()) {
            menu.put(slot, MockItem.of("experience_bottle", "Loot boosts: " + level.name().toLowerCase(Locale.ROOT), ChatFormatting.GREEN,
                    "What /accessories, /attributemenu,", "/pets and the shop will show."), () -> {
                Boosts.setLevel(player, level);
                Text.kit(player, "Your fake loot boosts are now: " + Boosts.describe(player) + ".");
            });
            slot += 2;
        }
        menu.put(49, MockItem.of("barrier", "Close", ChatFormatting.RED), player::closeContainer);
        menu.open(player);
    }

    /** Names /joininstance accepts, from the wiki's Commands page. Basic Kuudra is KUUDRA_NORMAL. */
    private static Set<String> instances() {
        Set<String> out = new TreeSet<>(List.of("KUUDRA_NORMAL", "KUUDRA_HOT", "KUUDRA_BURNING", "KUUDRA_FIERY", "KUUDRA_INFERNAL"));
        for (String n : List.of("ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN")) {
            out.add("CATACOMBS_FLOOR_" + n);
            out.add("MASTER_CATACOMBS_FLOOR_" + n);
        }
        return out;
    }

    /** To another world and back to the same place, which looks to the client as a change of lobby does. The sidebar stays as it is. */
    private static void changeLobby(ServerPlayer player) {
        ServerLevel here = player.level(), other = player.level().getServer().getLevel(here.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER);
        double x = player.getX(), y = player.getY(), z = player.getZ();
        player.teleportTo(other, x, 200, z, Set.of(), player.getYRot(), player.getXRot(), true);
        player.teleportTo(here, x, y, z, Set.of(), player.getYRot(), player.getXRot(), true);
    }
}
