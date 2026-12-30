package dev.lokaa.tyche.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The first screen of the boost check: its buttons go to any of the menus. */
final class BoostStartScreen extends Screen {

    BoostStartScreen() {
        super(Component.literal("Boost Check"));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        BoostGuide.drawStart(this, g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubled);
        BoostGuide.onStartClick(event);
        return true;
    }

    @Override
    public void onClose() {
        super.onClose();
        BoostGuide.leave();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
