package com.openorigins.client.screen;

import com.openorigins.client.util.IconImport;
import com.openorigins.client.util.RadialActions;
import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.RadialPackIcons;
import com.openorigins.client.util.ServerPackIcons;
import com.openorigins.client.util.UserIcons;
import com.openorigins.client.util.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Icon picker for one radial button: the pack's own picture, the server pack's
 * badges and menu art, and every PNG from {@code config/openorigins/radial_icons/}.
 *
 * <p>Two modes: a built-in button's override, where picking saves at once, and
 * a custom button's form, where the choice is handed back to the caller.
 */
public final class RadialIconScreen extends Screen {
  private static final int LIST_W = 300;
  private static final int ROW_H = 24;

  /** Built-in override mode: the action whose picture is replaced. */
  private final String actionId;
  /** Custom button mode: where the choice goes; null in built-in mode. */
  private final Consumer<String> sink;
  /** Subtitle in custom mode (the button's name). */
  private final String subtitle;
  /** Selection in custom mode, as the same {@code pack:}/{file} value. */
  private String current;

  private IconList list;
  private boolean hasFiles;

  public RadialIconScreen(String actionId) {
    super(Component.translatable("menu.openorigins.icon_picker.title"));
    this.actionId = actionId;
    this.sink = null;
    this.subtitle = null;
    this.current = null;
  }

  private RadialIconScreen(String subtitle, String current, Consumer<String> sink) {
    super(Component.translatable("menu.openorigins.icon_picker.title"));
    this.actionId = null;
    this.sink = sink;
    this.subtitle = subtitle;
    this.current = current;
  }

  /** Picks a picture for a button that is not saved yet; the sink gets the value. */
  public static RadialIconScreen forButton(String subtitle, String current,
      Consumer<String> sink) {
    return new RadialIconScreen(subtitle, current, sink);
  }

  private boolean isCallback() {
    return this.sink != null;
  }

  private RadialActions.Action action() {
    return this.actionId == null ? null : RadialActions.byId(this.actionId);
  }

  private boolean isCustomAction() {
    RadialActions.Action a = this.action();
    return a != null && a.custom();
  }

  @Override
  protected void init() {
    UserIcons.clearCache();
    int top = 52;
    int x = (this.width - LIST_W) / 2;
    this.list = new IconList(this.minecraft, LIST_W, this.height - top - 88, top, ROW_H);
    this.list.setX(x);
    this.addRenderableWidget(this.list);

    // Pack art lives in its own grid; here are the two ways to get a picture:
    // the server's own icons, or a PNG from this computer.
    int halfRow = (LIST_W - 8) / 2;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.grid"), b -> this.openGrid())
        .bounds(x, this.height - 66, halfRow, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.browse"), b -> this.browse())
        .bounds(x + halfRow + 8, this.height - 66, LIST_W - halfRow - 8, 20).build());

    int buttonW = (LIST_W - 16) / 3;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.default"), b -> {
          this.choose(null);
        }).bounds(x, this.height - 44, buttonW, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.folder"),
        b -> this.openFolder()).bounds(x + buttonW + 8, this.height - 44, buttonW, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.done"),
        b -> this.back()).bounds(x + (buttonW + 8) * 2, this.height - 44, buttonW, 20).build());

    this.refresh();
  }

  /** Grid of the server pack's icons (badges first). */
  private void openGrid() {
    if (this.minecraft == null) {
      return;
    }
    String label = this.isCallback() ? this.subtitle
        : this.action() == null ? null : this.action().title().getString();
    this.minecraft.gui.setScreen(
        new RadialPackIconScreen(label, this.selected(), this::choose));
  }

  /** Native picker: the imported PNG becomes the chosen picture. */
  private void browse() {
    IconImport.pick(name -> {
      if (name == null || this.minecraft == null || this.minecraft.gui.screen() != this) {
        return;
      }
      this.choose(name);
    });
  }

  private void refresh() {
    if (this.list == null) {
      return;
    }
    List<IconRow> rows = new ArrayList<>();
    boolean builtInReset = !this.isCallback() && !this.isCustomAction() && this.action() != null;
    if (builtInReset) {
      // "No override": the pack's icon for this very button.
      rows.add(new IconRow(null, null));
    }
    List<String> files = UserIcons.names();
    this.hasFiles = !files.isEmpty();
    if (!files.isEmpty()) {
      rows.add(new IconRow(Component.translatable("menu.openorigins.icon_picker.mine"),
          null));
      for (String name : files) {
        rows.add(new IconRow(null, name));
      }
    }
    // The pack's own pictures are picked in the grid screen, not listed here.
    this.list.replaceEntries(rows);
  }

  /** Raw override value of the current selection, or null. */
  private String selected() {
    if (this.isCallback()) {
      return this.current;
    }
    if (this.isCustomAction()) {
      RadialCustom.Button b = RadialCustom.find(this.actionId);
      if (b != null && b.packIcon() != null) {
        return RadialPackIcons.packValue(b.packIcon());
      }
      return b == null ? null : b.icon();
    }
    return RadialCustom.iconOf(this.actionId);
  }

  private void choose(String value) {
    if (this.isCallback()) {
      this.current = value;
      this.sink.accept(value);
      return;
    }
    RadialCustom.setIcon(this.actionId, value);
    this.back();
  }

  private void back() {
    if (this.minecraft != null) {
      this.minecraft.gui.setScreen(new RadialEditorScreen());
    }
  }

  private void openFolder() {
    try {
      java.nio.file.Files.createDirectories(UserIcons.folder());
      java.awt.Desktop.getDesktop().open(UserIcons.folder().toFile());
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[radial] open icon folder failed", t);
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
    Component title = this.getTitle();
    graphics.text(this.font, title, this.width / 2 - this.font.width(title) / 2, 16,
        0xFFFFFFFF);
    Component name = this.isCallback() ? Component.literal(this.subtitle == null ? "" : this.subtitle)
        : this.action() == null ? null : this.action().title();
    if (name != null) {
      graphics.text(this.font, name, this.width / 2 - this.font.width(name) / 2, 30,
          0xFFBFC6D2);
    }
    if (!this.hasFiles) {
      Component empty = Component.translatable("menu.openorigins.icon_picker.empty");
      graphics.text(this.font, empty, this.width / 2 - this.font.width(empty) / 2,
          this.height / 2, 0xFFAAAAAA);
    }
    Component hint = Component.translatable("menu.openorigins.icon_picker.hint");
    graphics.text(this.font, hint, this.width / 2 - this.font.width(hint) / 2,
        this.height - 20, 0xFF808080);
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }

  @Override
  public void onClose() {
    this.back();
  }

  private final class IconList extends ObjectSelectionList<IconRow> {
    IconList(Minecraft mc, int width, int height, int y, int itemHeight) {
      super(mc, width, height, y, itemHeight);
    }

    @Override
    public int getRowWidth() {
      return this.getWidth() - this.scrollbarWidth();
    }

    @Override
    public int getRowLeft() {
      return this.getX();
    }

    @Override
    protected int scrollBarX() {
      return this.getX() + this.getWidth() - this.scrollbarWidth();
    }
  }

  private final class IconRow extends ObjectSelectionList.Entry<IconRow> {
    /** Separator title, not clickable. */
    private final Component header;
    /** Null is "the pack's own picture of this button". */
    private final String value;

    private IconRow(Component header, String value) {
      this.header = header;
      this.value = value;
    }

    @Override
    public Component getNarration() {
      if (this.header != null) {
        return this.header;
      }
      if (this.value == null) {
        return Component.translatable("menu.openorigins.icon_picker.pack_icon");
      }
      String pack = RadialPackIcons.packPath(this.value);
      return Component.literal(pack == null ? this.value : RadialPackIcons.label(pack));
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
        boolean doubleClick) {
      if (this.header != null || event.button() != VersionCompat.mouseLeft()) {
        return false;
      }
      choose(this.value);
      return true;
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      Minecraft mc = Minecraft.getInstance();
      if (this.header != null) {
        graphics.text(mc.font, this.header, this.getContentX() + 4,
            this.getContentY() + 8, 0xFF7FDBFF);
        return;
      }
      int x = this.getContentX() + 4;
      int y = this.getContentY() + (ROW_H - 16) / 2;
      String label;
      if (this.value == null) {
        RadialActions.Action base = RadialActions.builtInById(actionId);
        if (base != null) {
          RadialEditorScreen.drawActionIcon(graphics, base, x, y, 16);
        }
        label = Component.translatable("menu.openorigins.icon_picker.pack_icon").getString();
      } else {
        drawIcon(graphics, this.value, x, y);
        String pack = RadialPackIcons.packPath(this.value);
        label = pack == null ? this.value : RadialPackIcons.label(pack);
      }
      graphics.text(mc.font, label, x + 22, this.getContentY() + 8,
          hovered ? 0xFFFFFF80 : 0xFFDDDDDD);
      if (java.util.Objects.equals(this.value, selected())) {
        // Drawn, not typed: the default font falls back to a squashed glyph for
        // the checkmark character.
        int cx = this.getContentX() + this.getContentWidth() - 16;
        int cy = this.getContentY() + 6;
        int mark = 0xFF7CFC9B;
        for (int i = 0; i < 3; i++) {
          graphics.fill(cx + i, cy + 4 + i, cx + i + 1, cy + 6 + i, mark);
        }
        for (int i = 0; i < 5; i++) {
          graphics.fill(cx + 2 + i, cy + 7 - i, cx + 3 + i, cy + 9 - i, mark);
        }
      }
    }
  }

  /** Row preview: a pack picture or one of the player's own PNGs, 16 px. */
  private static void drawIcon(GuiGraphicsExtractor graphics, String value, int x, int y) {
    String pack = RadialPackIcons.packPath(value);
    if (pack != null) {
      var icon = RadialPackIcons.icon(pack);
      if (icon.isPresent()) {
        ServerPackIcons.LoadedIcon li = icon.get();
        VersionCompat.blitFull(graphics, li.textureId(), x, y, 0.0F, 0.0F, 16, 16,
            li.width(), li.height(), li.width(), li.height());
      }
      return;
    }
    var icon = UserIcons.get(value);
    if (icon.isPresent()) {
      var li = icon.get();
      VersionCompat.blitFull(graphics, li.textureId(), x, y, 0.0F, 0.0F, 16, 16,
          li.width(), li.height(), li.width(), li.height());
    }
  }
}
