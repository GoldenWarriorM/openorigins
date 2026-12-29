package com.openorigins.client.screen;

import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.VersionCompat;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Circular HSV colour picker for a custom radial button's fill. The disc picks
 * hue (angle) and saturation (distance from the centre), the bar below picks
 * brightness. Auto clears the override so the id colour comes back.
 */
public final class RadialColorScreen extends Screen {
  private static final int W = 360;
  private static final int H = 304;
  private static final int PAD = 14;
  private static final int RADIUS = 88;
  private static final int CELL = 4;

  private final String originalText;
  private final Consumer<String> result;
  private float hue;
  private float saturation;
  private float value;
  private boolean draggingWheel;
  private boolean draggingValue;
  private boolean finished;

  private int panelX;
  private int panelY;
  private int wheelCx;
  private int wheelCy;
  private int sliderX;
  private int sliderY;
  private int sliderW;
  private int sliderH;

  public RadialColorScreen(String originalText, int initialRgb, Consumer<String> result) {
    super(Component.translatable("menu.openorigins.custom.color"));
    this.originalText = originalText == null ? "" : originalText;
    this.result = result;
    float[] hsv = RadialCustom.rgbToHsv(initialRgb);
    this.hue = hsv[0];
    this.saturation = hsv[1];
    this.value = hsv[2];
  }

  @Override
  protected void init() {
    this.panelX = (this.width - W) / 2;
    this.panelY = (this.height - H) / 2;
    this.wheelCx = this.width / 2;
    this.wheelCy = this.panelY + 34 + RADIUS;
    this.sliderX = this.panelX + 104;
    this.sliderY = this.panelY + 222;
    this.sliderW = W - 104 - 24;
    this.sliderH = 14;

    int buttonsY = this.panelY + H - 30;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.auto"), b -> this.finish(""))
        .bounds(this.panelX + 24, buttonsY, 80, 20).build());
    int okW = 84;
    int okX = this.panelX + W - 24 - okW;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.cancel"),
        b -> this.finish(this.originalText))
        .bounds(okX - 8 - 84, buttonsY, 84, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.ok"),
        b -> this.finish(RadialCustom.formatColor(this.currentRgb())))
        .bounds(okX, buttonsY, okW, 20).build());
  }

  private int currentRgb() {
    return RadialCustom.hsvToRgb(this.hue, this.saturation, this.value);
  }

  private void finish(String colorText) {
    if (this.finished) {
      return;
    }
    this.finished = true;
    if (this.result != null) {
      this.result.accept(colorText);
    }
  }

  private boolean overWheel(double mx, double my) {
    double dx = mx - this.wheelCx;
    double dy = my - this.wheelCy;
    return dx * dx + dy * dy <= (RADIUS + 2.0) * (RADIUS + 2.0);
  }

  private boolean overSlider(double mx, double my) {
    return mx >= this.sliderX - 4 && mx <= this.sliderX + this.sliderW + 4
        && my >= this.sliderY - 4 && my <= this.sliderY + this.sliderH + 4;
  }

  private void updateWheel(double mx, double my) {
    double dx = mx - this.wheelCx;
    double dy = my - this.wheelCy;
    double dist = Math.sqrt(dx * dx + dy * dy);
    if (dist > 0.5) {
      float h = (float) (Math.atan2(dy, dx) / (Math.PI * 2.0));
      if (h < 0.0F) {
        h += 1.0F;
      }
      this.hue = h;
    }
    this.saturation = (float) Math.max(0.0, Math.min(1.0, dist / RADIUS));
  }

  private void updateValue(double mx) {
    this.value = (float) Math.max(0.0, Math.min(1.0, (mx - this.sliderX) / this.sliderW));
  }

  @Override
  public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
      boolean doubleClick) {
    if (event.button() == VersionCompat.mouseLeft()) {
      if (this.overWheel(event.x(), event.y())) {
        this.draggingWheel = true;
        this.updateWheel(event.x(), event.y());
        return true;
      }
      if (this.overSlider(event.x(), event.y())) {
        this.draggingValue = true;
        this.updateValue(event.x());
        return true;
      }
    }
    return super.mouseClicked(event, doubleClick);
  }

  @Override
  public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dragX,
      double dragY) {
    if (this.draggingWheel) {
      this.updateWheel(event.x(), event.y());
      return true;
    }
    if (this.draggingValue) {
      this.updateValue(event.x());
      return true;
    }
    return super.mouseDragged(event, dragX, dragY);
  }

  @Override
  public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
    if (this.draggingWheel || this.draggingValue) {
      this.draggingWheel = false;
      this.draggingValue = false;
      return true;
    }
    return super.mouseReleased(event);
  }

  /** 26.2/26.3 Screen passes the mouse coordinates as arguments. */
  public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    VersionCompat.withMouse(mouseX, mouseY, partialTick, () -> this.extractBackground(graphics));
  }

  @Override
  public void extractBackground(GuiGraphicsExtractor graphics) {
    this.extractTransparentBackground(graphics);
    int right = this.panelX + W;
    int bottom = this.panelY + H;
    graphics.fill(this.panelX, this.panelY, right, bottom, 0x60000000);
    int edge = 0x40FFFFFF;
    graphics.fill(this.panelX, this.panelY, right, this.panelY + 1, edge);
    graphics.fill(this.panelX, bottom - 1, right, bottom, edge);
    graphics.fill(this.panelX, this.panelY, this.panelX + 1, bottom, edge);
    graphics.fill(right - 1, this.panelY, right, bottom, edge);
    graphics.fill(this.panelX + PAD, this.panelY + 25, right - PAD, this.panelY + 26, edge);
  }

  /** 26.2/26.3 Screen passes the mouse coordinates as arguments. */
  public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    VersionCompat.withMouse(mouseX, mouseY, partialTick, () -> this.extractRenderState(graphics));
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor graphics) {
    VersionCompat.superExtractRenderState(this, graphics);
    Component title = this.getTitle();
    graphics.text(this.font, title, this.width / 2 - this.font.width(title) / 2,
        this.panelY + 10, 0xFFFFFFFF);

    drawWheel(graphics);
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.brightness"),
        this.panelX + 24, this.sliderY + 3, 0xFFFFFFFF);
    drawSlider(graphics);

    int rgb = this.currentRgb();
    int previewX = this.panelX + 24;
    int previewY = this.panelY + 246;
    graphics.fill(previewX, previewY, previewX + 40, previewY + 20, 0xFF000000 | rgb);
    int edge = 0x80FFFFFF;
    graphics.fill(previewX, previewY, previewX + 40, previewY + 1, edge);
    graphics.fill(previewX, previewY + 19, previewX + 40, previewY + 20, edge);
    graphics.fill(previewX, previewY, previewX + 1, previewY + 20, edge);
    graphics.fill(previewX + 39, previewY, previewX + 40, previewY + 20, edge);
    graphics.text(this.font, Component.literal(RadialCustom.formatColor(rgb)),
        previewX + 50, previewY + 6, 0xFFFFFFFF);
  }

  private void drawWheel(GuiGraphicsExtractor graphics) {
    int r = RADIUS;
    int cx = this.wheelCx;
    int cy = this.wheelCy;
    for (int dy = -r; dy < r; dy += CELL) {
      for (int dx = -r; dx < r; dx += CELL) {
        double cdx = dx + CELL / 2.0;
        double cdy = dy + CELL / 2.0;
        double dist = Math.sqrt(cdx * cdx + cdy * cdy);
        if (dist > r) {
          continue;
        }
        float sat = (float) (dist / r);
        float h = (float) (Math.atan2(cdy, cdx) / (Math.PI * 2.0));
        if (h < 0.0F) {
          h += 1.0F;
        }
        int rgb = RadialCustom.hsvToRgb(h, sat, this.value);
        graphics.fill(cx + dx, cy + dy, cx + dx + CELL, cy + dy + CELL, 0xFF000000 | rgb);
      }
    }
    double angle = this.hue * Math.PI * 2.0;
    int mx = (int) Math.round(cx + Math.cos(angle) * this.saturation * r);
    int my = (int) Math.round(cy + Math.sin(angle) * this.saturation * r);
    graphics.fill(mx - 4, my - 4, mx + 4, my + 4, 0xFF000000);
    graphics.fill(mx - 3, my - 3, mx + 3, my + 3, 0xFFFFFFFF);
    graphics.fill(mx - 2, my - 2, mx + 2, my + 2, 0xFF000000 | this.currentRgb());
  }

  private void drawSlider(GuiGraphicsExtractor graphics) {
    for (int x = 0; x < this.sliderW; x += 2) {
      float v = (x + 1.0F) / this.sliderW;
      int rgb = RadialCustom.hsvToRgb(this.hue, this.saturation, v);
      graphics.fill(this.sliderX + x, this.sliderY, this.sliderX + Math.min(x + 2, this.sliderW),
          this.sliderY + this.sliderH, 0xFF000000 | rgb);
    }
    int edge = 0x80FFFFFF;
    graphics.fill(this.sliderX, this.sliderY, this.sliderX + this.sliderW, this.sliderY + 1, edge);
    graphics.fill(this.sliderX, this.sliderY + this.sliderH - 1,
        this.sliderX + this.sliderW, this.sliderY + this.sliderH, edge);
    graphics.fill(this.sliderX, this.sliderY, this.sliderX + 1,
        this.sliderY + this.sliderH, edge);
    graphics.fill(this.sliderX + this.sliderW - 1, this.sliderY,
        this.sliderX + this.sliderW, this.sliderY + this.sliderH, edge);
    int handleX = this.sliderX + Math.round(this.value * (this.sliderW - 1));
    graphics.fill(handleX - 2, this.sliderY - 2, handleX + 3,
        this.sliderY + this.sliderH + 2, 0xFFFFFFFF);
    graphics.fill(handleX - 1, this.sliderY - 1, handleX + 2,
        this.sliderY + this.sliderH + 1, 0xFF000000);
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }

  @Override
  public void onClose() {
    this.finish(this.originalText);
  }
}
