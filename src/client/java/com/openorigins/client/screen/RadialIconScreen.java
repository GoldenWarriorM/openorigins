package com.openorigins.client.screen;

import com.openorigins.client.util.IconImport;
import com.openorigins.client.util.RadialActions;
import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.UserIcons;
import com.openorigins.client.util.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Icon picker for one radial button: the pack's own picture plus every PNG from
 * {@code config/openorigins/radial_icons/}. Picking a row saves at once.
 */
public final class RadialIconScreen extends Screen {
  private static final int LIST_W = 280;
  private static final int ROW_H = 24;

  private final String actionId;
  private IconList list;
  private boolean hasFiles;

  public RadialIconScreen(String actionId) {
    super(Component.translatable("menu.openorigins.icon_picker.title"));
    this.actionId = actionId;
  }

  private RadialActions.Action action() {
    return RadialActions.byId(this.actionId);
  }

  private boolean isCustom() {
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

    // Import sits on its own row: it is the way in for anyone who has no PNG
    // in the folder yet.
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.browse"), b -> this.browse())
        .bounds(x, this.height - 66, LIST_W, 20).build());

    int buttonW = (LIST_W - 16) / 3;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.default"), b -> {
          RadialCustom.setIcon(this.actionId, null);
          this.back();
        }).bounds(x, this.height - 44, buttonW, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.folder"),
        b -> this.openFolder()).bounds(x + buttonW + 8, this.height - 44, buttonW, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.done"),
        b -> this.back()).bounds(x + (buttonW + 8) * 2, this.height - 44, buttonW, 20).build());

    this.refresh();
  }

  /** Native picker, then the imported PNG becomes this button's icon. */
  private void browse() {
    IconImport.pick(name -> {
      if (name == null || this.minecraft == null || this.minecraft.gui.screen() != this) {
        return;
      }
      RadialCustom.setIcon(this.actionId, name);
      this.refresh();
    });
  }

  private void refresh() {
    if (this.list == null) {
      return;
    }
    List<IconRow> rows = new ArrayList<>();
    if (!this.isCustom()) {
      rows.add(new IconRow(null));
    }
    List<String> files = UserIcons.names();
    this.hasFiles = !files.isEmpty();
    for (String name : files) {
      rows.add(new IconRow(name));
    }
    this.list.replaceEntries(rows);
  }

  private String current() {
    if (this.isCustom()) {
      RadialCustom.Button b = RadialCustom.find(this.actionId);
      return b == null ? null : b.icon();
    }
    return RadialCustom.iconOf(this.actionId);
  }

  private void pick(String fileName) {
    RadialCustom.setIcon(this.actionId, fileName);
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
    RadialActions.Action action = this.action();
    if (action != null) {
      Component name = action.title();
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
    /** Null is "the pack's own picture". */
    private final String file;

    IconRow(String file) {
      this.file = file;
    }

    @Override
    public Component getNarration() {
      return Component.literal(this.file == null ? "default" : this.file);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
        boolean doubleClick) {
      if (event.button() != VersionCompat.mouseLeft()) {
        return false;
      }
      pick(this.file);
      return true;
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      Minecraft mc = Minecraft.getInstance();
      int x = this.getContentX() + 4;
      int y = this.getContentY() + (ROW_H - 16) / 2;
      boolean current = this.file == null ? current() == null
          : this.file.equals(current());
      if (this.file == null) {
        RadialActions.Action base = RadialActions.builtInById(actionId);
        if (base != null) {
          RadialEditorScreen.drawActionIcon(graphics, base, x, y, 16);
        }
        Component label = Component.translatable("menu.openorigins.icon_picker.pack_icon");
        graphics.text(mc.font, label, x + 22, this.getContentY() + 8,
            hovered ? 0xFFFFFF80 : 0xFFDDDDDD);
      } else {
        var icon = UserIcons.get(this.file);
        if (icon.isPresent()) {
          var li = icon.get();
          VersionCompat.blitFull(graphics, li.textureId(), x, y, 0.0F, 0.0F, 16, 16,
              li.width(), li.height(), li.width(), li.height());
        }
        graphics.text(mc.font, this.file, x + 22, this.getContentY() + 8,
            hovered ? 0xFFFFFF80 : 0xFFDDDDDD);
      }
      if (current) {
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
}
