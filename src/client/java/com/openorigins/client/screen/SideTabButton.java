package com.openorigins.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Flat sidebar tab row: label plus a gold accent bar when selected. */
public class SideTabButton extends AbstractWidget {
  private final Runnable onPressAction;
  private boolean selected;

  public SideTabButton(int x, int y, int width, int height, Component label, Runnable onPressAction) {
    super(x, y, width, height, label);
    this.onPressAction = onPressAction;
  }

  public void setSelected(boolean v) {
    this.selected = v;
  }

  @Override
  public void onClick(MouseButtonEvent event, boolean doubleClick) {
    try {
      playButtonClickSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
    } catch (Throwable ignored) {
    }
    if (this.onPressAction != null) {
      this.onPressAction.run();
    }
  }

  /** Enter and Space pick the focused row, like a vanilla button. */
  @Override
  public boolean keyPressed(KeyEvent event) {
    if (!this.isActive() || !this.isFocused() || !event.isSelection()) {
      return false;
    }
    try {
      playButtonClickSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
    } catch (Throwable ignored) {
    }
    if (this.onPressAction != null) {
      this.onPressAction.run();
    }
    return true;
  }

  /** 26.2/26.3 widgets pass the mouse coordinates as arguments. */
  protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
        () -> this.extractWidgetRenderState(graphics));
  }

  @Override
  protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
      int mouseX = com.openorigins.client.util.VersionCompat.mouseX(graphics);
      int mouseY = com.openorigins.client.util.VersionCompat.mouseY(graphics);
      float partialTick = com.openorigins.client.util.VersionCompat.partialTicks(graphics);
    int x = this.getX();
    int y = this.getY();
    int w = this.width;
    int h = this.height;
    // No instant selected fill: selection is shown by the gliding sidebar
    // box and gold bar only (instant fill is reserved for hover).
    graphics.fill(x, y, x + w, y + h, 0x60000000);
    if (this.isFocused() && !this.selected) {
      // Tab focus needs its own mark on unselected rows: hover and selection
      // alone leave a keyboard user unable to see where Tab is. The selected
      // row already has the accent bar and the gliding box.
      graphics.fill(x, y, x + w, y + 1, 0xFFFFFFFF);
      graphics.fill(x, y + h - 1, x + w, y + h, 0xFFFFFFFF);
      graphics.fill(x, y, x + 1, y + h, 0xFFFFFFFF);
      graphics.fill(x + w - 1, y, x + w, y + h, 0xFFFFFFFF);
    }
    net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
    graphics.text(font, this.getMessage().getString(), x + 10, y + (h - 9) / 2,
        this.selected || this.isFocused() ? 0xFFFFFFFF : 0xFFCCCCCC);
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput output) {
    output.add(net.minecraft.client.gui.narration.NarratedElementType.TITLE, this.getMessage());
  }
}
