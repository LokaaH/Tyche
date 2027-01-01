package dev.lokaa.tyche.client.menu;

import com.google.gson.Gson;
import dev.lokaa.tyche.client.TycheClient;
import dev.lokaa.tyche.config.JsonFile;
import dev.lokaa.tyche.core.MenuCategory;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/** Where the player was in the menu, so that it opens there again. The search is only kept until the game closes. */
final class MenuMemory {

    private static final Gson GSON = new Gson();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(TycheClient.MOD_ID + "-menu.json");
    private static MenuMemory instance = null;

    MenuCategory category = MenuCategory.GENERAL;
    float scroll = 0;
    /** Whether the page of the profit trackers shows Kuudra's statistics. What the tracker on screen shows is apart from it. */
    boolean kuudra = false;
    /** The folded groups that are open. */
    Set<String> open = new TreeSet<>();
    /** The settings whose rows below were folded away by hand. The others show theirs. */
    Set<String> closed = new TreeSet<>();
    transient String search = "";
    private transient String saved = "";

    static MenuMemory get() {
        if (instance == null) {
            instance = JsonFile.read(FILE, GSON, MenuMemory.class, MenuMemory::check);
            if (instance == null) instance = new MenuMemory();
            instance.saved = GSON.toJson(instance);
        }
        return instance;
    }

    private MenuMemory check() {
        if (category == null || !category.shown()) category = MenuCategory.GENERAL;
        if (open == null) open = new TreeSet<>();
        if (closed == null) closed = new TreeSet<>();
        if (!(scroll >= 0)) scroll = 0;
        if (search == null) search = "";
        return this;
    }

    void save() {
        String now = GSON.toJson(this);
        if (now.equals(saved)) return;
        saved = now;
        JsonFile.write(FILE, GSON, this);
    }
}
