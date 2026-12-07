package com.openorigins.client.screen;

import com.openorigins.client.util.RadialPackIcons;
import com.openorigins.client.util.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Grid of the server pack's own pictures (badges first, then menu art), for
 * picking a radial button's icon. Clicking a cell hands the choice back to the
 * caller; the pack is read at runtime, so the grid follows the current version
 * of the server's resource pack.
 */
public final class RadialPackIconScreen extends Screen {
  private static final int CELL = 30;
  private static final int ICON = 22;
  private static final int GAP = 4;

  private final String subtitle;
  private final String current;
  private final Consumer<String> sink;

  private List<RadialPackIcons.Section> sections = List.of();
  private final List<Button> tabs = new ArrayList<>();
  private Button hiddenButton;
  private int sectionIndex;
  private int scroll;
  private int cols = 1;
  private int gridX;
  private int gridTop;
  private int gridBottom;
  private int shownRows;
  /** True while the grid lists the pictures the player marked useless. */
  private boolean hiddenOnly;

  public RadialPackIconScreen(String subtitle, String current, Consumer<String> sink) {
    super(Component.translatable("menu.openorigins.icon_picker.pack_title"));
    this.subtitle = subtitle;
    this.current = current;
    this.sink = sink;
  }

  @Override
  protected void init() {
    this.sections = RadialPackIcons.sections();
    this.sectionIndex = Math.min(this.sectionIndex, Math.max(0, this.sections.size() - 1));
    this.scroll = 0;
    this.gridTop = 78;
    this.gridBottom = this.height - 46;
    this.cols = Math.max(4, (this.width - 60) / (CELL + GAP));
    this.gridX = this.width / 2 - this.cols * (CELL + GAP) / 2;
    this.shownRows = Math.max(1, (this.gridBottom - this.gridTop) / (CELL + GAP));

    // One tab per section: badges fill several screens, the rest fit one.
    int tabs = Math.max(1, this.sections.size());
    int tabW = Math.min(160, (this.width - 40 - (tabs - 1) * 6) / tabs);
    int totalW = tabW * tabs + (tabs - 1) * 6;
    int tx = this.width / 2 - totalW / 2;
    this.tabs.clear();
    for (int i = 0; i < tabs; i++) {
      final int index = i;
      Button tab = Button.builder(this.tabLabel(i), b -> this.showSection(index))
          .bounds(tx + i * (tabW + 6), 48, tabW, 20).build();
      this.tabs.add(tab);
      this.addRenderableWidget(tab);
    }

    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.done"), b -> this.back())
        .bounds(this.width / 2 - 60, this.height - 38, 120, 20).build());
    this.hiddenButton = this.addRenderableWidget(Button.builder(this.hiddenLabel(),
            b -> this.toggleHiddenView())
        .bounds(this.width / 2 + 66, this.height - 38, 120, 20).build());
  }

  private Component tabLabel(int index) {
    if (index < 0 || index >= this.sections.size()) {
      return Component.translatable("menu.openorigins.icon_picker.pack_title");
    }
    RadialPackIcons.Section section = this.sections.get(index);
    return Component.translatable(section.titleKey())
        .append(Component.literal(" " + this.visible(section.paths()).size()));
  }

  private Component hiddenLabel() {
    Component base = Component.translatable(this.hiddenOnly
        ? "menu.openorigins.icon_picker.pack_show_all"
        : "menu.openorigins.icon_picker.pack_hidden");
    return Component.literal(base.getString() + " " + RadialPackIcons.hiddenCount());
  }

  private void toggleHiddenView() {
    this.hiddenOnly = !this.hiddenOnly;
    this.scroll = 0;
    this.refreshLabels();
  }

  /** Counts and the Hidden button follow the marks without reopening the screen. */
  private void refreshLabels() {
    for (int i = 0; i < this.tabs.size(); i++) {
      this.tabs.get(i).setMessage(this.tabLabel(i));
    }
    if (this.hiddenButton != null) {
      this.hiddenButton.setMessage(this.hiddenLabel());
    }
  }

  private void showSection(int index) {
    this.hiddenOnly = false;
    this.sectionIndex = index;
    this.scroll = 0;
    this.refreshLabels();
  }

  private List<String> visible(List<String> all) {
    if (RadialPackIcons.hiddenCount() == 0) {
      return all;
    }
    List<String> out = new ArrayList<>(all.size());
    for (String path : all) {
      if (!RadialPackIcons.isHidden(path)) {
        out.add(path);
      }
    }
    return out;
  }

  private List<String> paths() {
    if (this.hiddenOnly) {
      return RadialPackIcons.hiddenPaths();
    }
    if (this.sectionIndex < 0 || this.sectionIndex >= this.sections.size()) {
      return List.of();
    }
    return this.visible(this.sections.get(this.sectionIndex).paths());
  }

  private int maxScroll() {
    return Math.max(0, this.rowCount() - this.shownRows);
  }

  private int rowCount() {
    int n = this.paths().size();
    return (n + this.cols - 1) / this.cols;
  }

  @Override
  public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
    if (vertical != 0) {
      this.scroll = Math.max(0, Math.min(this.maxScroll(),
          this.scroll - (int) Math.signum(vertical)));
      return true;
    }
    return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
  }

  @Override
  public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
      boolean doubleClick) {
    int index = this.cellAt(event.x(), event.y());
    List<String> paths = this.paths();
    if (index >= 0 && index < paths.size()) {
      String path = paths.get(index);
      if (event.button() == VersionCompat.mouseLeft()) {
        this.sink.accept(RadialPackIcons.packValue(path));
        return true;
      }
      // Right-click marks a useless picture: it leaves the grid for good and
      // can be brought back from the Hidden view.
      if (event.button() == VersionCompat.mouseRight()) {
        RadialPackIcons.toggleHidden(path);
        this.scroll = Math.max(0, Math.min(this.maxScroll(), this.scroll));
        this.refreshLabels();
        return true;
      }
    }
    return super.mouseClicked(event, doubleClick);
  }

  private int cellAt(double mx, double my) {
    if (my < this.gridTop || my >= this.gridBottom) {
      return -1;
    }
    int col = (int) ((mx - this.gridX) / (CELL + GAP));
    int row = (int) ((my - this.gridTop) / (CELL + GAP)) + this.scroll;
    if (col < 0 || col >= this.cols || row < 0) {
      return -1;
    }
    return row * this.cols + col;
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
    if (this.subtitle != null && !this.subtitle.isBlank()) {
      graphics.text(this.font, this.subtitle,
          this.width / 2 - this.font.width(this.subtitle) / 2, 30, 0xFFBFC6D2);
    }
    if (this.sections.isEmpty()) {
      Component empty = Component.translatable("menu.openorigins.icon_picker.pack_empty");
      graphics.text(this.font, empty, this.width / 2 - this.font.width(empty) / 2,
          this.height / 2, 0xFFAAAAAA);
      return;
    }
    List<String> paths = this.paths();
    if (paths.isEmpty()) {
      Component empty = Component.translatable(
          "menu.openorigins.icon_picker.pack_empty");
      graphics.text(this.font, empty, this.width / 2 - this.font.width(empty) / 2,
          this.height / 2, 0xFFAAAAAA);
      return;
    }
    int hovered = this.cellAt(mouseX, mouseY);
    for (int row = 0; row < this.shownRows; row++) {
      for (int col = 0; col < this.cols; col++) {
        int index = (this.scroll + row) * this.cols + col;
        if (index >= paths.size()) {
          break;
        }
        String path = paths.get(index);
        int x = this.gridX + col * (CELL + GAP);
        int y = this.gridTop + row * (CELL + GAP);
        boolean selected = RadialPackIcons.packValue(path).equals(this.current);
        if (index == hovered) {
          graphics.fill(x - 2, y - 2, x + CELL - 2, y + CELL - 2, 0x40FFFFFF);
        }
        if (selected) {
          int mark = 0xFF7CFC9B;
          graphics.fill(x - 2, y - 2, x + CELL - 2, y - 1, mark);
          graphics.fill(x - 2, y + CELL - 3, x + CELL - 2, y + CELL - 2, mark);
          graphics.fill(x - 2, y - 2, x - 1, y + CELL - 2, mark);
          graphics.fill(x + CELL - 3, y - 2, x + CELL - 2, y + CELL - 2, mark);
        }
        RadialPackIcons.drawFitted(graphics, path, x + (CELL - ICON) / 2,
            y + (CELL - ICON) / 2, ICON);
      }
    }
    Component hint = Component.translatable("menu.openorigins.icon_picker.pack_hide_hint");
    graphics.text(this.font, hint, 12, this.height - 34, 0xFF808080);
    if (this.maxScroll() > 0) {
      // Rows on screen, not a page number: "1-6 / 10" for the first screenful.
      Component more = Component.literal((this.scroll + 1) + "-"
          + Math.min(this.scroll + this.shownRows, this.rowCount()) + " / " + this.rowCount());
      graphics.text(this.font, more, this.width - 12 - this.font.width(more),
          this.height - 34, 0xFF808080);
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

  private void back() {
    if (this.minecraft != null) {
      this.minecraft.gui.setScreen(new RadialEditorScreen());
    }
  }
}
