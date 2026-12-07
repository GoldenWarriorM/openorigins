package com.openorigins.client.screen;

import com.openorigins.client.util.IconImport;
import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.RadialLayout;
import com.openorigins.client.util.RadialPackIcons;
import com.openorigins.client.util.ServerPackIcons;
import com.openorigins.client.util.UserIcons;
import com.openorigins.client.util.VersionCompat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Form for a player-made button: name, command, whether it teleports (and so
 * uses the teleport cooldown and the background queue) and its picture, either
 * one of the server pack's own icons or a PNG from the player's folder. The
 * same form edits and deletes an existing button.
 */
public final class RadialCustomScreen extends Screen {
  private static final int W = 380;
  private static final int ROW = 26;
  /** Label column: wide enough for "Command" plus the field's own margin. */
  private static final int LABEL_W = 112;

  /** Form contents kept across a trip to the icon picker. */
  private record State(String name, String command, boolean teleport, String iconFile,
      String iconPack) {}

  private final RadialCustom.Button existing;
  private final State state;
  private EditBox nameBox;
  private EditBox commandBox;
  private boolean teleport;
  private String iconFile;
  private String iconPack;

  public RadialCustomScreen(RadialCustom.Button existing) {
    this(existing, null);
  }

  private RadialCustomScreen(RadialCustom.Button existing, State state) {
    super(Component.translatable("menu.openorigins.custom.title"));
    this.existing = existing;
    this.state = state;
  }

  @Override
  protected void init() {
    UserIcons.clearCache();
    this.teleport = this.state != null ? this.state.teleport()
        : this.existing != null && this.existing.teleport();
    this.iconFile = this.state != null ? this.state.iconFile()
        : this.existing == null ? null : this.existing.icon();
    this.iconPack = this.state != null ? this.state.iconPack()
        : this.existing == null ? null : this.existing.packIcon();

    int x = (this.width - W) / 2;
    int y = this.height / 2 - 96;

    this.nameBox = new EditBox(this.font, x + LABEL_W, y + 14, W - LABEL_W, 18,
        Component.translatable("menu.openorigins.custom.name"));
    this.nameBox.setMaxLength(32);
    this.nameBox.setValue(this.state != null ? this.state.name()
        : this.existing == null ? "" : this.existing.label());
    this.addRenderableWidget(this.nameBox);

    this.commandBox = new EditBox(this.font, x + LABEL_W, y + 14 + ROW, W - LABEL_W, 18,
        Component.translatable("menu.openorigins.custom.command"));
    this.commandBox.setMaxLength(96);
    this.commandBox.setValue(this.state != null ? this.state.command()
        : this.existing == null ? "" : this.existing.command());
    this.addRenderableWidget(this.commandBox);

    this.addRenderableWidget(Button.builder(this.teleportLabel(), b -> {
      this.teleport = !this.teleport;
      b.setMessage(this.teleportLabel());
    }).bounds(x + LABEL_W, y + 14 + ROW * 2, W - LABEL_W, 20).build());

    // 16 px preview sits left of the button that opens the picker.
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.choose"), b -> this.chooseIcon())
        .bounds(x + LABEL_W + 24, y + 14 + ROW * 3, W - LABEL_W - 24, 20).build());

    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.browse"), b -> this.browse())
        .bounds(x + LABEL_W, y + 14 + ROW * 4, W - LABEL_W, 20).build());

    int half = (W - 8) / 2;
    this.addRenderableWidget(Button.builder(Component.translatable("menu.openorigins.custom.save"),
        b -> this.save()).bounds(x, y + 14 + ROW * 7, half, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.cancel"), b -> this.back())
        .bounds(x + half + 8, y + 14 + ROW * 7, half, 20).build());

    if (this.existing != null) {
      this.addRenderableWidget(Button.builder(
          Component.translatable("menu.openorigins.custom.delete"), b -> this.delete())
          .bounds(x, y + 14 + ROW * 7 + 26, W, 20).build());
    }
  }

  private Component teleportLabel() {
    return Component.translatable("menu.openorigins.custom.teleport",
        Component.translatable(this.teleport ? "menu.openorigins.custom.on"
            : "menu.openorigins.custom.off"));
  }

  /** Current choice as the picker's value: {@code pack:...}, a file name or null. */
  private String currentValue() {
    if (this.iconPack != null && !this.iconPack.isBlank()) {
      return RadialPackIcons.packValue(this.iconPack);
    }
    return this.iconFile == null || this.iconFile.isBlank() ? null : this.iconFile;
  }

  /** Opens the shared picker; its answer comes back into this form, not the editor. */
  private void chooseIcon() {
    if (this.minecraft == null) {
      return;
    }
    String label = this.nameBox == null ? "" : this.nameBox.getValue();
    this.minecraft.gui.setScreen(RadialIconScreen.forButton(label, this.currentValue(),
        value -> {
          String pack = RadialPackIcons.packPath(value);
          this.iconPack = pack;
          this.iconFile = pack == null ? value : null;
          State kept = new State(this.nameBox.getValue(), this.commandBox.getValue(),
              this.teleport, this.iconFile, this.iconPack);
          this.minecraft.gui.setScreen(new RadialCustomScreen(this.existing, kept));
        }));
  }

  /** Native file dialog; the chosen PNG is copied into the icon folder. */
  private void browse() {
    IconImport.pick(name -> {
      if (name == null || this.minecraft == null || this.minecraft.gui.screen() != this) {
        return;
      }
      this.iconFile = name;
      this.iconPack = null;
    });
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
        this.iconFile, this.iconPack));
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

    int ix = x + LABEL_W;
    int iy = y + 14 + ROW * 3 + 2;
    if (this.iconPack != null && !this.iconPack.isBlank()) {
      var pack = RadialPackIcons.icon(this.iconPack);
      if (pack.isPresent()) {
        ServerPackIcons.LoadedIcon li = pack.get();
        VersionCompat.blitFull(graphics, li.textureId(), ix, iy, 0.0F, 0.0F, 16, 16,
            li.width(), li.height(), li.width(), li.height());
      }
    } else if (this.iconFile != null && !this.iconFile.isBlank()) {
      var loaded = UserIcons.get(this.iconFile);
      if (loaded.isPresent()) {
        var li = loaded.get();
        VersionCompat.blitFull(graphics, li.textureId(), ix, iy, 0.0F, 0.0F, 16, 16,
            li.width(), li.height(), li.width(), li.height());
      }
    }

    Component hint = Component.translatable("menu.openorigins.custom.teleport_hint");
    graphics.text(this.font, hint, x, y + 14 + ROW * 5 + 4, 0xFF808080);
    Component files = Component.translatable("menu.openorigins.custom.icon_hint");
    graphics.text(this.font, files, x, y + 14 + ROW * 5 + 16, 0xFF808080);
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
