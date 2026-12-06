package com.openorigins.client.screen;

import com.openorigins.client.util.IconImport;
import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.RadialLayout;
import com.openorigins.client.util.UserIcons;
import com.openorigins.client.util.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Form for a player-made button: name, command, whether it teleports (and so
 * uses the teleport cooldown and the background queue) and an icon from the
 * player's PNG folder. The same form edits and deletes an existing button.
 */
public final class RadialCustomScreen extends Screen {
  private static final int W = 380;
  private static final int ROW = 26;
  /** Label column: wide enough for "Command" plus the field's own margin. */
  private static final int LABEL_W = 112;

  private final RadialCustom.Button existing;
  private EditBox nameBox;
  private EditBox commandBox;
  private boolean teleport;
  private final List<String> icons = new ArrayList<>();
  /** -1 means "no icon picked". */
  private int iconIndex = -1;

  public RadialCustomScreen(RadialCustom.Button existing) {
    super(Component.translatable("menu.openorigins.custom.title"));
    this.existing = existing;
  }

  @Override
  protected void init() {
    UserIcons.clearCache();
    this.icons.clear();
    this.icons.addAll(UserIcons.names());
    this.teleport = this.existing != null && this.existing.teleport();
    this.iconIndex = -1;
    if (this.existing != null && this.existing.icon() != null) {
      this.iconIndex = this.icons.indexOf(this.existing.icon());
    }

    int x = (this.width - W) / 2;
    int y = this.height / 2 - 96;

    this.nameBox = new EditBox(this.font, x + LABEL_W, y + 14, W - LABEL_W, 18,
        Component.translatable("menu.openorigins.custom.name"));
    this.nameBox.setMaxLength(32);
    this.nameBox.setValue(this.existing == null ? "" : this.existing.label());
    this.addRenderableWidget(this.nameBox);

    this.commandBox = new EditBox(this.font, x + LABEL_W, y + 14 + ROW, W - LABEL_W, 18,
        Component.translatable("menu.openorigins.custom.command"));
    this.commandBox.setMaxLength(96);
    this.commandBox.setValue(this.existing == null ? "" : this.existing.command());
    this.addRenderableWidget(this.commandBox);

    this.addRenderableWidget(Button.builder(this.teleportLabel(), b -> {
      this.teleport = !this.teleport;
      b.setMessage(this.teleportLabel());
    }).bounds(x + LABEL_W, y + 14 + ROW * 2, W - LABEL_W, 20).build());

    this.addRenderableWidget(Button.builder(Component.literal("<"), b -> this.cycleIcon(-1))
        .bounds(x + LABEL_W, y + 14 + ROW * 3, 20, 20).build());
    this.addRenderableWidget(Button.builder(Component.literal(">"), b -> this.cycleIcon(1))
        .bounds(x + W - 20, y + 14 + ROW * 3, 20, 20).build());

    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.browse"), b -> this.browse())
        .bounds(x + LABEL_W, y + 14 + ROW * 4, W - LABEL_W, 20).build());

    int half = (W - 8) / 2;
    this.addRenderableWidget(Button.builder(Component.translatable("menu.openorigins.custom.save"),
        b -> this.save()).bounds(x, y + 14 + ROW * 6, half, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.cancel"), b -> this.back())
        .bounds(x + half + 8, y + 14 + ROW * 6, half, 20).build());

    if (this.existing != null) {
      this.addRenderableWidget(Button.builder(
          Component.translatable("menu.openorigins.custom.delete"), b -> this.delete())
          .bounds(x, y + 14 + ROW * 6 + 26, W, 20).build());
    }
  }

  private Component teleportLabel() {
    return Component.translatable("menu.openorigins.custom.teleport",
        Component.translatable(this.teleport ? "menu.openorigins.custom.on"
            : "menu.openorigins.custom.off"));
  }

  private String selectedIcon() {
    if (this.iconIndex < 0 || this.iconIndex >= this.icons.size()) {
      return null;
    }
    return this.icons.get(this.iconIndex);
  }

  /** Native file dialog; the chosen PNG is copied into the icon folder. */
  private void browse() {
    IconImport.pick(name -> {
      if (name == null || this.minecraft == null || this.minecraft.gui.screen() != this) {
        return;
      }
      if (!this.icons.contains(name)) {
        this.icons.add(name);
        this.icons.sort(String::compareToIgnoreCase);
      }
      this.iconIndex = this.icons.indexOf(name);
    });
  }

  private void cycleIcon(int step) {
    int n = this.icons.size() + 1;
    int pos = Math.floorMod(this.iconIndex + 1 + step, n);
    this.iconIndex = pos - 1;
  }

  private void save() {
    String command = this.commandBox.getValue().trim();
    while (command.startsWith("/")) {
      command = command.substring(1).trim();
    }
    if (command.isEmpty()) {
      this.commandBox.setValue("");
      return;
    }
    String label = this.nameBox.getValue().trim();
    if (label.isEmpty()) {
      label = command;
    }
    String id = this.existing != null ? this.existing.id() : RadialCustom.nextId();
    RadialCustom.add(new RadialCustom.Button(id, label, command, this.teleport,
        this.selectedIcon()));
    this.back();
  }

  private void delete() {
    if (this.existing != null) {
      RadialCustom.remove(this.existing.id());
      RadialLayout.remove(this.existing.id());
    }
    this.back();
  }

  private void back() {
    if (this.minecraft != null) {
      this.minecraft.gui.setScreen(new RadialEditorScreen());
    }
  }

  @Override
  public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    this.extractTransparentBackground(graphics);
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    int x = (this.width - W) / 2;
    int y = this.height / 2 - 96;
    Component title = this.getTitle();
    graphics.text(this.font, title, this.width / 2 - this.font.width(title) / 2, 16,
        0xFFFFFFFF);
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.name"), x + 4,
        y + 19, 0xFFBFC6D2);
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.command"), x + 4,
        y + 19 + ROW, 0xFFBFC6D2);
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.icon"), x + 4,
        y + 19 + ROW * 3, 0xFFBFC6D2);

    String icon = this.selectedIcon();
    int ix = x + LABEL_W + 26;
    int iy = y + 14 + ROW * 3;
    if (icon == null) {
      Component none = Component.translatable("menu.openorigins.custom.icon_none");
      graphics.text(this.font, none, ix, iy + 6, 0xFF808080);
    } else {
      var loaded = UserIcons.get(icon);
      if (loaded.isPresent()) {
        var li = loaded.get();
        VersionCompat.blitFull(graphics, li.textureId(), ix, iy + 2, 0.0F, 0.0F, 16, 16,
            li.width(), li.height(), li.width(), li.height());
      }
      graphics.text(this.font, icon, ix + 22, iy + 6, 0xFFDDDDDD);
    }

    Component hint = Component.translatable("menu.openorigins.custom.teleport_hint");
    graphics.text(this.font, hint, x, y + 14 + ROW * 4 + 26, 0xFF808080);
    Component files = Component.translatable("menu.openorigins.custom.icon_hint");
    graphics.text(this.font, files, x, y + 14 + ROW * 4 + 38, 0xFF808080);
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }

  @Override
  public void onClose() {
    this.back();
  }
}
