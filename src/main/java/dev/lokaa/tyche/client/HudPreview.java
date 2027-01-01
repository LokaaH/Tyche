package dev.lokaa.tyche.client;

import dev.lokaa.tyche.client.draw.Canvas;
import dev.lokaa.tyche.client.menu.Theme;
import dev.lokaa.tyche.core.Settings;
import dev.lokaa.tyche.core.TrackerSpot.Area;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.List;

/** What the mod draws on screen, shown where it will be, for the menu and Edit HUD. The chest panel is a sample. */
public final class HudPreview {

    private HudPreview() {}

    private static final int CHEST_ROWS = 6, CHEST_W = 176, CHEST_H = 114 + CHEST_ROWS * 18;
    private static final List<Overlay.Line> SAMPLE = List.of(
            new Overlay.Line(Component.literal("KISMET").withStyle(ChatFormatting.BOLD), Overlay.GOLD),
            new Overlay.Line(Component.literal("Net EV of rerolling: +2.4M"), Overlay.GREEN),
            new Overlay.Line(Component.literal("Profit: +1.1M"), Overlay.GREEN),
            new Overlay.Line(Component.literal("Reroll any chest under 3.5M"), Overlay.WHITE));

    /** Something the player can move and resize. */
    public enum Element {
        PANEL("Chest panel", "overlayPosition") {
            @Override
            public boolean shown(Settings s) {
                return s.enabled;
            }

            @Override
            public double scale(Settings s) {
                return s.overlayScale;
            }

            @Override
            void set(Settings s, int x, int y, double scale) {
                s.overlayPosition = Settings.OverlayPosition.CUSTOM;
                s.overlayX = x;
                s.overlayY = y;
                s.overlayScale = scale;
            }

            @Override
            public void reset(Settings s) {
                Settings start = new Settings();
                s.overlayPosition = start.overlayPosition;
                s.overlayScale = start.overlayScale;
            }

            @Override
            public Area draw(GuiGraphicsExtractor g, int width, int height) {
                return samplePanel(g, width, height);
            }

            @Override
            double drawn() {
                return panelScale;
            }
        },
        TRACKER("Profit tracker", "trackerShown") {
            @Override
            public boolean shown(Settings s) {
                return s.tracksAny();
            }

            @Override
            public double scale(Settings s) {
                return s.trackerScale;
            }

            @Override
            void set(Settings s, int x, int y, double scale) {
                s.trackerX = x;
                s.trackerY = y;
                s.trackerScale = scale;
            }

            @Override
            public void reset(Settings s) {
                Settings start = new Settings();
                set(s, start.trackerX, start.trackerY, start.trackerScale);
            }

            @Override
            public Area draw(GuiGraphicsExtractor g, int width, int height) {
                return TrackerHud.drawWhole(g, width, height);
            }

            @Override
            double drawn() {
                return TrackerHud.drawnScale();
            }
        },
        UNCLAIMED("Unclaimed chests", "unclaimedShown") {
            @Override
            public boolean shown(Settings s) {
                return s.unclaimedShown;
            }

            @Override
            public double scale(Settings s) {
                return s.unclaimedScale;
            }

            @Override
            void set(Settings s, int x, int y, double scale) {
                s.unclaimedX = x;
                s.unclaimedY = y;
                s.unclaimedScale = scale;
            }

            @Override
            public void reset(Settings s) {
                Settings start = new Settings();
                set(s, start.unclaimedX, start.unclaimedY, start.unclaimedScale);
            }

            @Override
            public Area draw(GuiGraphicsExtractor g, int width, int height) {
                return UnclaimedWidget.drawInMenu(g, width, height);
            }

            @Override
            double drawn() {
                return UnclaimedWidget.drawnScale();
            }
        };

        /** The setting that a right click opens. */
        public final String title, setting;

        Element(String title, String setting) {
            this.title = title;
            this.setting = setting;
        }

        public abstract boolean shown(Settings s);

        public abstract double scale(Settings s);

        abstract void set(Settings s, int x, int y, double scale);

        /** Puts it back where the mod starts with it, at its first size. */
        public abstract void reset(Settings s);

        /** Draws it at its saved place and returns where that is, in GUI pixels. */
        public abstract Area draw(GuiGraphicsExtractor g, int width, int height);

        abstract double drawn();

        /** The size it was last drawn at, which is smaller than {@link #scale} where there was little room. */
        public double shownScale(Settings s) {
            return Math.min(scale(s), drawn() / Hud.scale(1));
        }

        /** Moves and resizes it. The size is kept from 0.5 to 3. */
        public void place(int x, int y, double scale) {
            set(TycheClient.settings(), Math.max(0, x), Math.max(0, y), Math.clamp(Math.round(scale * 10) / 10.0, 0.5, 3.0));
        }
    }

    /** Behind the menu it is as in the game: only what shows where the player is. */
    public static void behindMenu(GuiGraphicsExtractor g, int width, int height) {
        if (TrackerHud.showsElsewhere()) TrackerHud.drawInMenu(g, width, height);
        if (UnclaimedWidget.visible()) UnclaimedWidget.drawInMenu(g, width, height);
    }

    /** What a setting changes, drawn above the menu while its slider is dragged. */
    public static void aboveMenu(GuiGraphicsExtractor g, int width, int height, String setting) {
        g.nextStratum();
        switch (setting) {
            case "overlayScale" -> {
                sampleChest(g, width, height);
                samplePanel(g, width, height);
            }
            case "trackerScale", "trackerBackground" -> TrackerHud.drawInMenu(g, width, height);
            case "unclaimedScale", "unclaimedBackground" -> UnclaimedWidget.drawInMenu(g, width, height);
            default -> {}
        }
    }

    /** Where a reward chest is on the screen. */
    public static Area chest(int width, int height) {
        return new Area((width - CHEST_W) / 2, (height - CHEST_H) / 2, CHEST_W, CHEST_H);
    }

    /** The outline of a reward chest, to place the panel by. */
    public static void sampleChest(GuiGraphicsExtractor g, int width, int height) {
        Area a = chest(width, height);
        Canvas c = new Canvas(g);
        c.fill(a.x(), a.y(), a.w(), a.h(), Canvas.PANEL_RADIUS, 0x60C6C6C6);
        c.outline(a.x(), a.y(), a.w(), a.h(), Canvas.PANEL_RADIUS, 0.8f, 0x90FFFFFF);
        for (int row = 0; row < CHEST_ROWS; row++) slots(c, a.x() + 7, a.y() + 17 + row * 18);
        for (int row = 0; row < 3; row++) slots(c, a.x() + 7, a.y() + CHEST_ROWS * 18 + 30 + row * 18);
        slots(c, a.x() + 7, a.y() + CHEST_ROWS * 18 + 88);
        c.shaded("Reward chest", a.x() + 8, a.y() + 10, Hud.TITLE, true, Theme.TEXT, 0.6f);
    }

    private static void slots(Canvas c, int x, int y) {
        for (int i = 0; i < 9; i++) c.fill(x + i * 18 + 1, y + 1, 16, 16, 2, 0x30000000);
    }

    /** What {@link #samplePanel} drew it at. */
    private static double panelScale = 1;

    private static Area samplePanel(GuiGraphicsExtractor g, int width, int height) {
        Settings s = TycheClient.settings();
        PanelLayout layout = PanelLayout.fit(SAMPLE, width, height, s.overlayScale);
        panelScale = layout.scale();
        int w = Math.round(layout.w() * layout.scale()), h = Math.round(layout.h() * layout.scale());
        Overlay.Place p = Overlay.place(s, width, height, CHEST_ROWS, w, h);
        Canvas c = new Canvas(g);
        c.push(p.x(), p.y(), layout.scale(), 1);
        layout.paint(c, Hud.edge(Overlay.GOLD), null);
        c.pop();
        return new Area(p.x(), p.y(), w, h);
    }
}
