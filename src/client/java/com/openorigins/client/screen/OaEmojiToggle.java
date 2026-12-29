package com.openorigins.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;

/** 16x16 texture toggle for the emoji box (same texture adhere as original). */
public class OaEmojiToggle implements Renderable, GuiEventListener, NarratableEntry {
  private final Runnable onPress;
  private final int x;
  private final int y;
  private boolean focused;

  public OaEmojiToggle(int screenHeight, Runnable onPress) {
    this.x = 4;
    this.y = screenHeight - 16 - 15;
    this.onPress = onPress;
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor gfx) {
    int mouseX = com.openorigins.client.util.VersionCompat.mouseX(gfx);
    int mouseY = com.openorigins.client.util.VersionCompat.mouseY(gfx);
    com.openorigins.client.util.VersionCompat.blit(gfx, OaEmojiPanel.TEX, x, y, 122.0f, 0.0f, 16, 16, OaEmojiPanel.TEX_W, OaEmojiPanel.TEX_H);
  }

  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    if (event.button() != com.openorigins.client.util.VersionCompat.mouseLeft()
        && event.button() != com.openorigins.client.util.VersionCompat.mouseRight()) return false;
    double mx = event.x();
    double my = event.y();
    if (mx < x || mx >= x + 16 || my < y || my >= y + 16) return false;
    try {
      net.minecraft.client.gui.components.AbstractWidget.playButtonClickSound(
          Minecraft.getInstance().getSoundManager());
    } catch (Throwable ignored) {
    }
    onPress.run();
    return true;
  }

  @Override
  public boolean isMouseOver(double mx, double my) {
    return mx >= x && mx < x + 16 && my >= y && my < y + 16;
  }

  @Override
  public void setFocused(boolean focused) {
    this.focused = focused;
  }

  @Override
  public boolean isFocused() {
    return focused;
  }

  /** 26.2/26.3 Renderable passes the mouse coordinates as arguments. */
  public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY,
      float partialTick) {
    com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
        () -> this.extractRenderState(gfx));
  }

  /** 26.2/26.3 NarratableEntry has no trigger argument. */
  public NarratableEntry.NarrationPriority narrationPriority() {
    return NarratableEntry.NarrationPriority.HOVERED;
  }

  @Override
  public NarratableEntry.NarrationPriority narrationPriority(
      net.minecraft.client.gui.narration.NarrationTrigger trigger) {
    return NarratableEntry.NarrationPriority.HOVERED;
  }

  @Override
  public void updateNarration(NarrationElementOutput output) {
  }
}
