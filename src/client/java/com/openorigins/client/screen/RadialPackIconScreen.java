package com.openorigins.client.screen;

import com.openorigins.client.util.RadialPackIcons;
import com.openorigins.client.util.VersionCompat;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Grid of the server pack's own pictures (badges, menus, items), for picking a
 * radial button's icon. Clicking a cell hands the choice back to the caller; the
 * pack is read at runtime, so the grid follows the current version of the
 * server's resource pack.
 *
 * <p>The grid is paged: one wheel notch or one arrow shows the next whole
 * screenful, never a single row.
 */
public final class RadialPackIconScreen extends Screen {
  private static final int CELL = 30;
  private static final int ICON = 22;
  private static final int GAP = 4;

  private final String subtitle;
  private final String current;
  private final Consumer<String> sink;

  private List<RadialPackIcons.Section> sections = List.of();
  private EditBox searchBox;
  private Button uselessButton;
  /** Lower-cased search text; pictures match by file name and folder. */
  private String query = "";
  private int sectionIndex;
  private int page;
  /** Marked pictures stay out of the grid until the toggle asks for them. */
  private boolean showMarked;
  private int cols = 1;
  private int gridX;
  private int gridTop;
  private int gridBottom;
  private int shownRows;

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
    this.page = 0;
    this.gridTop = 98;
    this.gridBottom = this.height - 46;
    this.cols = Math.max(4, (this.width - 60) / (CELL + GAP));
    this.gridX = this.width / 2 - this.cols * (CELL + GAP) / 2;
    this.shownRows = Math.max(1, (this.gridBottom - this.gridTop) / (CELL + GAP));

    // One tab per section: badges fill several pages, the rest fit one.
    int tabs = Math.max(1, this.sections.size());
    int tabW = Math.min(160, (this.width - 40 - (tabs - 1) * 6) / tabs);
    int totalW = tabW * tabs + (tabs - 1) * 6;
    int tx = this.width / 2 - totalW / 2;
    for (int i = 0; i < tabs; i++) {
      final int index = i;
      this.addRenderableWidget(Button.builder(this.tabLabel(i), b -> this.showSection(index))
          .bounds(tx + i * (tabW + 6), 48, tabW, 20).build());
    }

    this.searchBox = new EditBox(this.font, this.width / 2 - 110, 72, 220, 18,
        Component.translatable("menu.openorigins.icon_picker.pack_search"));
    this.searchBox.setMaxLength(48);
    this.searchBox.setValue(this.query);
    this.searchBox.setResponder(text -> {
      this.query = text == null ? "" : text.strip().toLowerCase(java.util.Locale.ROOT);
      this.page = 0;
    });
    this.addRenderableWidget(this.searchBox);

    int row = this.height - 38;
    int left = this.width / 2 - 164;
    this.addRenderableWidget(Button.builder(Component.literal("<"), b -> this.flip(-1))
        .bounds(left, row, 30, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.done"), b -> this.back())
        .bounds(left + 36, row, 120, 20).build());
    this.addRenderableWidget(Button.builder(Component.literal(">"), b -> this.flip(1))
        .bounds(left + 162, row, 30, 20).build());
    this.uselessButton = this.addRenderableWidget(Button.builder(this.uselessLabel(),
            b -> this.toggleUseless())
        .bounds(left + 198, row, 130, 20).build());
  }

  /** Marked pictures are hidden by default; the toggle brings them back. */
  private Component uselessLabel() {
    Component base = Component.translatable(this.showMarked
        ? "menu.openorigins.icon_picker.pack_hide_useless"
        : "menu.openorigins.icon_picker.pack_show_useless");
    return Component.literal(base.getString() + " " + RadialPackIcons.markedCount());
  }

  private void toggleUseless() {
    this.showMarked = !this.showMarked;
    this.page = 0;
    if (this.uselessButton != null) {
      this.uselessButton.setMessage(this.uselessLabel());
    }
  }

  private Component tabLabel(int index) {
    if (index < 0 || index >= this.sections.size()) {
      return Component.translatable("menu.openorigins.icon_picker.pack_title");
    }
    RadialPackIcons.Section section = this.sections.get(index);
    return Component.translatable(section.titleKey())
        .append(Component.literal(" " + section.paths().size()));
  }

  private void showSection(int index) {
    this.sectionIndex = index;
    this.page = 0;
    if (this.uselessButton != null) {
      this.uselessButton.setMessage(this.uselessLabel());
    }
  }

  /** One wheel notch or arrow button: the next whole page. */
  private void flip(int delta) {
    this.page = Math.max(0, Math.min(this.pageCount() - 1, this.page + delta));
  }

  private List<String> paths() {
    if (this.sectionIndex < 0 || this.sectionIndex >= this.sections.size()) {
      return List.of();
    }
    List<String> all = this.sections.get(this.sectionIndex).paths();
    List<String> useful = new java.util.ArrayList<>(all.size());
    for (String path : all) {
      if (!this.showMarked && RadialPackIcons.isMarked(path)) {
        continue;
      }
      if (!this.matches(path)) {
        continue;
      }
      useful.add(path);
    }
    return useful;
  }

  /** Names are the file names in the pack: "crate key" finds crate_key.png. */
  private boolean matches(String path) {
    if (this.query.isEmpty()) {
      return true;
    }
    return path.toLowerCase(java.util.Locale.ROOT).contains(this.query)
        || RadialPackIcons.label(path).toLowerCase(java.util.Locale.ROOT).contains(this.query);
  }

  private int rowCount() {
    int n = this.paths().size();
    return (n + this.cols - 1) / this.cols;
  }

  private int pageCount() {
    return Math.max(1, (this.rowCount() + this.shownRows - 1) / this.shownRows);
  }

  @Override
  public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
    if (vertical != 0) {
      this.flip((int) -Math.signum(vertical));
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
    }
    return super.mouseClicked(event, doubleClick);
  }

  private int cellAt(double mx, double my) {
    if (my < this.gridTop || my >= this.gridBottom) {
      return -1;
    }
    int col = (int) ((mx - this.gridX) / (CELL + GAP));
    int row = (int) ((my - this.gridTop) / (CELL + GAP));
    if (col < 0 || col >= this.cols || row < 0 || row >= this.shownRows) {
      return -1;
    }
    int index = (this.page * this.shownRows + row) * this.cols + col;
    return index < 0 ? -1 : index;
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
    List<String> paths = this.paths();
    if (paths.isEmpty()) {
      Component empty = Component.translatable(this.query.isEmpty()
          ? "menu.openorigins.icon_picker.pack_empty"
          : "menu.openorigins.icon_picker.pack_no_matches");
      graphics.text(this.font, empty, this.width / 2 - this.font.width(empty) / 2,
          this.height / 2, 0xFFAAAAAA);
      return;
    }
    int hovered = this.cellAt(mouseX, mouseY);
    int first = this.page * this.shownRows * this.cols;
    for (int row = 0; row < this.shownRows; row++) {
      for (int col = 0; col < this.cols; col++) {
        int index = first + row * this.cols + col;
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
        if (RadialPackIcons.isMarked(path)) {
          this.drawCross(graphics, x, y);
        }
      }
    }

    Component pageText = Component.literal((this.page + 1) + "/" + this.pageCount());
    graphics.text(this.font, pageText, this.width - 12 - this.font.width(pageText),
        this.height - 34, 0xFFBFBFBF);
  }

  /** Red frame and cross over a marked picture: it stays visible and clickable. */
  private void drawCross(GuiGraphicsExtractor graphics, int x, int y) {
    int red = 0xFFD03A3A;
    graphics.fill(x - 2, y - 2, x + CELL - 2, y + CELL - 2, 0x33B02020);
    graphics.fill(x - 2, y - 2, x + CELL - 2, y - 1, red);
    graphics.fill(x - 2, y + CELL - 3, x + CELL - 2, y + CELL - 2, red);
    graphics.fill(x - 2, y - 2, x - 1, y + CELL - 2, red);
    graphics.fill(x + CELL - 3, y - 2, x + CELL - 2, y + CELL - 2, red);
    int cx = x + CELL / 2 - 2;
    int cy = y + CELL / 2 - 2;
    for (int i = 0; i < 5; i++) {
      graphics.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, red);
      graphics.fill(cx + 4 - i, cy + i, cx + 5 - i, cy + i + 1, red);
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
