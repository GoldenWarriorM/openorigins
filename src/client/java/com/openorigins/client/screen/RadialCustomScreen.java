package com.openorigins.client.screen;

import com.openorigins.client.util.IconImport;
import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.RadialLayout;
import com.openorigins.client.util.RadialPackIcons;
import com.openorigins.client.util.UserIcons;
import com.openorigins.client.util.VersionCompat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Form for a player-made button: name, command, whether it teleports (and so
 * uses the teleport cooldown and the background queue), its fill colour and its
 * picture, either one of the server pack's own icons or a PNG from the
 * player's folder. The same form edits and deletes an existing button.
 */
public final class RadialCustomScreen extends Screen {
  private static final int W = 420;
  private static final int ROW = 28;
  /** Label column, wide enough for "Command" plus the field's own margin. */
  private static final int LABEL_W = 96;
  private static final int PAD = 14;
  private static final int FIELD_H = 18;
  private static final int BUTTON_H = 20;

  /** Form contents kept across a trip to the icon picker. */
  private record State(String name, String command, boolean teleport, String iconFile,
      String iconPack, String color) {}

  private final RadialCustom.Button existing;
  private final State state;
  private EditBox nameBox;
  private EditBox commandBox;
  private EditBox colorBox;
  private boolean teleport;
  private boolean colorError;
  private String iconFile;
  private String iconPack;

  private int panelX;
  private int panelY;
  private int panelH;
  private int contentY;
  private int deleteY;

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

    boolean deletable = this.existing != null;
    // Title strip, six rows, one hint line, Save/Cancel and the optional Delete.
    this.panelH = 30 + ROW * 6 + 16 + BUTTON_H + 12 + (deletable ? 24 : 0);
    this.panelX = (this.width - W) / 2;
    this.panelY = this.height / 2 - this.panelH / 2;
    this.contentY = this.panelY + 30;

    int fieldX = this.panelX + PAD + LABEL_W;
    int fieldW = W - PAD * 2 - LABEL_W;

    this.nameBox = new EditBox(this.font, fieldX, this.contentY, fieldW, FIELD_H,
        Component.translatable("menu.openorigins.custom.name"));
    this.nameBox.setMaxLength(32);
    this.nameBox.setValue(this.state != null ? this.state.name()
        : this.existing == null ? "" : this.existing.label());
    this.addRenderableWidget(this.nameBox);

    this.commandBox = new EditBox(this.font, fieldX, this.contentY + ROW, fieldW, FIELD_H,
        Component.translatable("menu.openorigins.custom.command"));
    this.commandBox.setMaxLength(96);
    this.commandBox.setValue(this.state != null ? this.state.command()
        : this.existing == null ? "" : this.existing.command());
    this.addRenderableWidget(this.commandBox);

    this.addRenderableWidget(Button.builder(this.teleportLabel(), b -> {
      this.teleport = !this.teleport;
      b.setMessage(this.teleportLabel());
    }).bounds(fieldX, this.contentY + ROW * 2 + 2, fieldW, BUTTON_H).build());

    // 24 px colour swatch, a hex field and the wheel picker; empty keeps auto.
    int colorY = this.contentY + ROW * 3;
    String initialColor = this.state != null ? this.state.color()
        : this.existing == null || this.existing.color() == null ? ""
        : RadialCustom.formatColor(this.existing.color());
    int pickW = 92;
    int colorW = fieldW - 30 - 6 - pickW;
    this.colorBox = new EditBox(this.font, fieldX + 30, colorY, colorW, FIELD_H,
        Component.translatable("menu.openorigins.custom.color_hint"));
    this.colorBox.setMaxLength(7);
    this.colorBox.setValue(initialColor);
    this.colorBox.setResponder(value -> this.colorError = false);
    this.addRenderableWidget(this.colorBox);
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.pick"), b -> this.pickColor())
        .bounds(fieldX + 30 + colorW + 6, colorY - 1, pickW, 20).build());

    // 24 px slot with the current picture, then the button that opens the picker.
    int iconY = this.contentY + ROW * 4;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.choose"), b -> this.chooseIcon())
        .bounds(fieldX + 30, iconY + 2, fieldW - 30, BUTTON_H).build());

    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.browse"), b -> this.browse())
        .bounds(fieldX, this.contentY + ROW * 5 + 2, fieldW, BUTTON_H).build());

    int buttonsY = this.contentY + ROW * 6 + 16;
    int half = (W - PAD * 2 - 8) / 2;
    int left = this.panelX + PAD;
    this.addRenderableWidget(Button.builder(Component.translatable("menu.openorigins.custom.save"),
        b -> this.save()).bounds(left, buttonsY, half, BUTTON_H).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.custom.cancel"), b -> this.back())
        .bounds(left + half + 8, buttonsY, half, BUTTON_H).build());

    if (deletable) {
      this.deleteY = buttonsY + 24;
      // The label is drawn in red over an empty button, so it reads as danger.
      this.addRenderableWidget(Button.builder(Component.empty(), b -> this.delete())
          .bounds(left, this.deleteY, W - PAD * 2, BUTTON_H).build());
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

  /** Opens the circular HSV picker; its answer comes back into this form. */
  private void pickColor() {
    if (this.minecraft == null) {
      return;
    }
    String raw = this.colorBox == null ? "" : this.colorBox.getValue().trim();
    Integer parsed = RadialCustom.parseColor(raw);
    String id = this.existing != null ? this.existing.id() : RadialCustom.nextId();
    int rgb = parsed != null ? parsed : RadialCustom.autoColor(id);
    this.minecraft.gui.setScreen(new RadialColorScreen(raw, rgb,
        value -> this.reopenWithColor(value)));
  }

  private void reopenWithColor(String colorText) {
    if (this.minecraft == null) {
      return;
    }
    State kept = new State(this.nameBox.getValue(), this.commandBox.getValue(),
        this.teleport, this.iconFile, this.iconPack, colorText);
    this.minecraft.gui.setScreen(new RadialCustomScreen(this.existing, kept));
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
              this.teleport, this.iconFile, this.iconPack, this.colorBox.getValue());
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
    String rawColor = this.colorBox == null ? "" : this.colorBox.getValue().trim();
    Integer color = null;
    if (!rawColor.isEmpty()) {
      color = RadialCustom.parseColor(rawColor);
      if (color == null) {
        this.colorError = true;
        return;
      }
    }
    String id = this.existing != null ? this.existing.id() : RadialCustom.nextId();
    RadialCustom.add(new RadialCustom.Button(id, label, command, this.teleport,
        this.iconFile, this.iconPack, color));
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

  /**
   * The form sits on the project's usual translucent shade with a hairline
   * border, like the editor's icon slots; it is drawn before the widgets, or a
   * dark overlay would dim the fields and their labels.
   */
  /** 26.2/26.3 Screen passes the mouse coordinates as arguments. */
  public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
        () -> this.extractBackground(graphics));
  }

  @Override
  public void extractBackground(GuiGraphicsExtractor graphics) {
    this.extractTransparentBackground(graphics);
    int right = this.panelX + W;
    int bottom = this.panelY + this.panelH;
    graphics.fill(this.panelX, this.panelY, right, bottom, 0x60000000);
    int edge = 0x40FFFFFF;
    graphics.fill(this.panelX, this.panelY, right, this.panelY + 1, edge);
    graphics.fill(this.panelX, bottom - 1, right, bottom, edge);
    graphics.fill(this.panelX, this.panelY, this.panelX + 1, bottom, edge);
    graphics.fill(right - 1, this.panelY, right, bottom, edge);
    graphics.fill(this.panelX + PAD, this.panelY + 25, right - PAD, this.panelY + 26, edge);
  }

  public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
        () -> this.extractRenderState(graphics));
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor graphics) {
    int mouseX = com.openorigins.client.util.VersionCompat.mouseX(graphics);
    int mouseY = com.openorigins.client.util.VersionCompat.mouseY(graphics);
    float partialTick = com.openorigins.client.util.VersionCompat.partialTicks(graphics);
    com.openorigins.client.util.VersionCompat.superExtractRenderState(this, graphics);

    int edge = 0x40FFFFFF;
    Component title = this.getTitle();
    graphics.text(this.font, title, this.width / 2 - this.font.width(title) / 2,
        this.panelY + 10, 0xFFFFFFFF);

    int labelX = this.panelX + PAD;
    int fieldX = this.panelX + PAD + LABEL_W;
    int labelColor = 0xFFFFFFFF;
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.name"), labelX,
        this.contentY + 5, labelColor);
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.command"), labelX,
        this.contentY + ROW + 5, labelColor);
    int colorY = this.contentY + ROW * 3;
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.color"), labelX,
        colorY + 5, labelColor);
    Integer parsedColor = this.colorBox == null ? null
        : RadialCustom.parseColor(this.colorBox.getValue());
    int previewRgb = parsedColor != null ? parsedColor
        : RadialCustom.autoColor(this.existing != null ? this.existing.id()
            : RadialCustom.nextId());
    graphics.fill(fieldX, colorY + 1, fieldX + 24, colorY + 19, 0xFF000000 | previewRgb);
    graphics.fill(fieldX, colorY + 1, fieldX + 24, colorY + 2, edge);
    graphics.fill(fieldX, colorY + 18, fieldX + 24, colorY + 19, edge);
    graphics.fill(fieldX, colorY + 1, fieldX + 1, colorY + 19, edge);
    graphics.fill(fieldX + 23, colorY + 1, fieldX + 24, colorY + 19, edge);

    int iconY = this.contentY + ROW * 4;
    graphics.text(this.font, Component.translatable("menu.openorigins.custom.icon"), labelX,
        iconY + 8, labelColor);
    // Slot behind the picture so an empty choice still reads as a field.
    graphics.fill(fieldX, iconY + 1, fieldX + 24, iconY + 25, 0x60000000);
    graphics.fill(fieldX, iconY + 1, fieldX + 24, iconY + 2, edge);
    graphics.fill(fieldX, iconY + 24, fieldX + 24, iconY + 25, edge);
    graphics.fill(fieldX, iconY + 1, fieldX + 1, iconY + 25, edge);
    graphics.fill(fieldX + 23, iconY + 1, fieldX + 24, iconY + 25, edge);
    if (this.iconPack != null && !this.iconPack.isBlank()) {
      RadialPackIcons.drawFitted(graphics, this.iconPack, fieldX + 4, iconY + 5, 16);
    } else if (this.iconFile != null && !this.iconFile.isBlank()) {
      var loaded = UserIcons.get(this.iconFile);
      if (loaded.isPresent()) {
        var li = loaded.get();
        VersionCompat.blitFull(graphics, li.textureId(), fieldX + 4, iconY + 5, 0.0F, 0.0F,
            16, 16, li.width(), li.height(), li.width(), li.height());
      }
    }

    int hintColor = this.colorError ? 0xFFFF5A5A : 0xFFAAAAAA;
    Component hint = Component.translatable(this.colorError
        ? "menu.openorigins.custom.color_invalid" : "menu.openorigins.custom.icon_hint");
    graphics.text(this.font, hint, labelX, this.contentY + ROW * 6, hintColor);

    if (this.existing != null) {
      Component label = Component.translatable("menu.openorigins.custom.delete");
      graphics.text(this.font, label, this.width / 2 - this.font.width(label) / 2,
          this.deleteY + 6, 0xFFFF5A5A);
    }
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
