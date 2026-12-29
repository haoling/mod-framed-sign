package com.github.haoling.framedsign.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/** 小さい平らなボタン。選ばれている状態を枠と色で示せる。 */
final class FlatButton extends AbstractButton {
    private final Runnable action;
    private final BooleanSupplier selected;

    FlatButton(int x, int y, int w, int h, Component text, BooleanSupplier selected, Runnable action) {
        super(x, y, w, h, text);
        this.selected = selected;
        this.action = action;
    }

    FlatButton tip(String key) {
        setTooltip(Tooltip.create(Component.translatable(key)));
        return this;
    }

    @Override
    public void onPress() {
        action.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        boolean on = selected.getAsBoolean();
        g.fill(getX(), getY(), getRight(), getBottom(), on ? 0xFF3D6EA8 : isHoveredOrFocused() ? 0xFF5A5A5A : 0xFF3A3A3A);
        g.renderOutline(getX(), getY(), width, height, on ? 0xFF9CC8FF : 0xFF707070);
        g.drawCenteredString(Minecraft.getInstance().font, getMessage(), getX() + width / 2, getY() + (height - 8) / 2, 0xFFFFFF);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
