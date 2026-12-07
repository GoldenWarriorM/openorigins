package com.openorigins.client.screen;

import com.openorigins.client.util.IconImport;
import com.openorigins.client.util.RadialActions;
import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.RadialPackIcons;
import com.openorigins.client.util.UserIcons;
import com.openorigins.client.util.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * One picker for every picture a radial button can wear: the player's own PNGs
 * and the server pack's badges, menus and items, all in the same paged grid.
 *
 * <p>Styled like the settings screen: a shaded panel, a text tab strip with the
 * project's orange selection accent, a search bar and vanilla buttons in the
 * footer. Tabs are the only hierarchy — there is no second screen. Clicking a
 * cell answers immediately: in built-in mode it saves the override, in the
 * custom button form it hands the value back to the caller.
 */
public final class RadialIconScreen extends Screen {
  private static final int CELL = 30;
  private static final int ICON = 22;
  private static final int GAP = 4;
  private static final int TAB_H = 18;

  /** Project accents, same as the settings screen. */
  private static final int ACCENT = 0xFFFFAA00;
  private static final int TEXT = 0xFFFFFFFF;
  private static final int TEXT_DIM = 0xFFAAAAAA;
  private static final int HAIRLINE = 0x40FFFFFF;

  /** One grid cell: a pack picture, a player's PNG, or the pack's own icon. */
  private record Cell(String pack, String file) {}

  /** A tab and the cells it lists. */
  private record Tab(Component label, List<Cell> cells) {}

  /** Built-in override mode: the action whose picture is replaced. */
  private final String actionId;
  /** Custom button mode: where the choice goes; null in built-in mode. */
  private final Consumer<String> sink;
  /** Subtitle in custom mode (the button's name). */
  private final String subtitle;
  /** Selection in custom mode, as the same {@code pack:}/{file} value. */
  private String current;

  private List<Tab> tabs = List.of();
  private int tabIndex;
  private int page;
  private int cols = 1;

  private int panelX;
  private int panelY;
  private int panelW;
  private int panelH;
  private int tabY;
  private int[] tabX = new int[0];
  private int[] tabW = new int[0];
  private int gridX;
  private int gridTop;
  private int gridBottom;
  private int shownRows;

  private EditBox searchBox;
  private int searchW = 360;
  private Button browseButton;
  private Button folderButton;
  private Button uselessButton;
  private String query = "";
  /** Marked pack pictures stay out of the grid until the toggle asks for them. */
  private boolean showMarked;

  /**
   * The filtered grid is built once per tab, search text or toggle and reused
   * for every frame and hit test: rebuilding it per call meant thousands of
   * allocations and list walks per frame, which made the screen lag.
   */
  private List<Cell> cellsCache = List.of();
  private int cellsTab = -1;
  private String cellsQuery = "\u0000";
  private boolean cellsShowMarked;
  /** Tab captions and the library line, built when the data changes. */
  private String[] tabTexts = new String[0];
  private Component statusText = Component.empty();

  public RadialIconScreen(String actionId) {
    super(Component.translatable("menu.openorigins.icon_picker.title"));
    this.actionId = actionId;
    this.sink = null;
    this.subtitle = null;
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

  /** True when the pack's own icon can be restored for this button. */
  private boolean canReset() {
    return !this.isCallback() && !this.isCustomAction() && this.action() != null;
  }

  @Override
  protected void init() {
    UserIcons.clearCache();
    this.buildTabs();

    // Panel geometry: a shaded sheet between the header and the footer buttons.
    this.panelX = 18;
    this.panelY = 42;
    this.panelW = this.width - 36;
    this.panelH = this.height - 78 - this.panelY;
    this.tabY = this.panelY + 8;

    this.layoutTabs();
    // Search sits centred in its own shaded row, the way the settings screen does it.
    this.searchW = Math.min(360, this.panelW - 40);
    this.searchBox = new EditBox(this.font, this.width / 2 - this.searchW / 2,
        this.panelY + 31, this.searchW, 18,
        Component.translatable("menu.openorigins.icon_picker.pack_search"));
    this.searchBox.setMaxLength(48);
    this.searchBox.setValue(this.query);
    this.searchBox.setResponder(text -> {
      this.query = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
      this.page = 0;
      this.layoutTabs();
    });
    this.addRenderableWidget(this.searchBox);

    this.gridTop = this.panelY + 62;
    // Leave the library line its own strip along the panel's bottom edge.
    this.gridBottom = this.panelY + this.panelH - 24;
    this.gridTop = Math.min(this.gridTop, this.gridBottom - CELL);
    this.cols = Math.max(4, (this.panelW - 24) / (CELL + GAP));
    this.gridX = this.width / 2 - this.cols * (CELL + GAP) / 2;
    this.shownRows = Math.max(1, (this.gridBottom - this.gridTop) / (CELL + GAP));

    // Contextual row: own-PNG actions on the first tab, the marked toggle on the
    // pack tabs. All of them exist once; the tab only flips visibility.
    int contextY = this.height - 64;
    int mineW = 150;
    int mineLeft = this.width / 2 - (mineW * 2 + 8) / 2;
    this.browseButton = this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.browse"), b -> this.browse())
        .bounds(mineLeft, contextY, mineW, 20).build());
    this.folderButton = this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.folder"),
        b -> this.openFolder()).bounds(mineLeft + mineW + 8, contextY, mineW, 20).build());
    this.uselessButton = this.addRenderableWidget(Button.builder(this.uselessLabel(),
            b -> this.toggleUseless())
        .bounds(18, this.height - 40, 160, 20).build());

    int left = this.width / 2 - 96;
    int row = this.height - 40;
    this.addRenderableWidget(Button.builder(Component.literal("<"), b -> this.flip(-1))
        .bounds(left, row, 30, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.icon_picker.done"), b -> this.back())
        .bounds(left + 36, row, 120, 20).build());
    this.addRenderableWidget(Button.builder(Component.literal(">"), b -> this.flip(1))
        .bounds(left + 162, row, 30, 20).build());
    this.syncContextButtons();
  }

  /** Tab widths follow their text, centred in the panel like the settings strip. */
  private void layoutTabs() {
    int n = Math.max(1, this.tabs.size());
    this.tabX = new int[n];
    this.tabW = new int[n];
    int total = 0;
    for (int i = 0; i < n; i++) {
      int text = this.font.width(this.tabText(i));
      this.tabW[i] = text + 22;
      total += this.tabW[i];
    }
    total += (n - 1) * 10;
    int x = this.width / 2 - total / 2;
    for (int i = 0; i < n; i++) {
      this.tabX[i] = x;
      x += this.tabW[i] + 10;
    }
    this.tabTexts = new String[n];
    for (int i = 0; i < n; i++) {
      this.tabTexts[i] = this.tabText(i);
    }
    this.statusText = this.statusLine();
  }

  private void buildTabs() {
    List<Tab> list = new ArrayList<>();
    List<Cell> mine = new ArrayList<>();
    if (this.canReset()) {
      mine.add(new Cell(null, null));
    }
    for (String name : UserIcons.names()) {
      mine.add(new Cell(null, name));
    }
    list.add(new Tab(Component.translatable("menu.openorigins.icon_picker.mine"), mine));
    for (RadialPackIcons.Section section : RadialPackIcons.sections()) {
      List<Cell> cells = new ArrayList<>(section.paths().size());
      for (String path : section.paths()) {
        cells.add(new Cell(path, null));
      }
      list.add(new Tab(Component.translatable(section.titleKey()), cells));
    }
    this.tabs = List.copyOf(list);
    this.tabIndex = Math.min(this.tabIndex, Math.max(0, this.tabs.size() - 1));
    this.page = 0;
  }

  private String tabText(int index) {
    Tab tab = this.tabs.get(index);
    int count = index == this.tabIndex ? this.cells().size() : this.countCells(index);
    return tab.label().getString() + " " + count;
  }

  /** Counts one tab without building its list (tabs other than the current one). */
  private int countCells(int index) {
    if (index < 0 || index >= this.tabs.size()) {
      return 0;
    }
    if (index == this.tabIndex) {
      return this.cells().size();
    }
    int n = 0;
    for (Cell cell : this.tabs.get(index).cells()) {
      if (cell.pack() != null && !this.showMarked && RadialPackIcons.isMarked(cell.pack())) {
        continue;
      }
      if (this.matches(cell)) {
        n++;
      }
    }
    return n;
  }

  private void showTab(int index) {
    this.tabIndex = index;
    this.page = 0;
    this.syncContextButtons();
  }

  private void syncContextButtons() {
    boolean mine = this.isMine();
    if (this.browseButton != null) {
      this.browseButton.visible = mine;
      this.folderButton.visible = mine;
      this.uselessButton.visible = !mine;
    }
  }

  private void toggleUseless() {
    this.showMarked = !this.showMarked;
    this.page = 0;
    if (this.uselessButton != null) {
      this.uselessButton.setMessage(this.uselessLabel());
    }
    this.layoutTabs();
  }

  private Component uselessLabel() {
    Component base = Component.translatable(this.showMarked
        ? "menu.openorigins.icon_picker.pack_hide_useless"
        : "menu.openorigins.icon_picker.pack_show_useless");
    return Component.literal(base.getString() + " " + RadialPackIcons.markedCount());
  }

  private boolean isMine() {
    return this.tabIndex == 0;
  }

  private List<Cell> cells(int index) {
    if (index < 0 || index >= this.tabs.size()) {
      return List.of();
    }
    List<Cell> out = new ArrayList<>();
    for (Cell cell : this.tabs.get(index).cells()) {
      if (cell.pack() != null && !this.showMarked && RadialPackIcons.isMarked(cell.pack())) {
        continue;
      }
      if (!this.matches(cell)) {
        continue;
      }
      out.add(cell);
    }
    return out;
  }

  private List<Cell> cells() {
    if (this.cellsTab == this.tabIndex && this.cellsShowMarked == this.showMarked
        && this.cellsQuery.equals(this.query)) {
      return this.cellsCache;
    }
    this.cellsCache = List.copyOf(this.cells(this.tabIndex));
    this.cellsTab = this.tabIndex;
    this.cellsQuery = this.query;
    this.cellsShowMarked = this.showMarked;
    return this.cellsCache;
  }

  /** Names are file names: "crate key" finds crate_key.png once spaces are removed. */
  private boolean matches(Cell cell) {
    if (this.query.isEmpty()) {
      return true;
    }
    String haystack;
    if (cell.pack() != null) {
      haystack = cell.pack() + " " + RadialPackIcons.label(cell.pack());
    } else if (cell.file() != null) {
      haystack = cell.file();
    } else {
      haystack = Component.translatable("menu.openorigins.icon_picker.pack_icon")
          .getString();
    }
    haystack = haystack.toLowerCase(Locale.ROOT);
    return haystack.contains(this.query) || haystack.replace('_', ' ').contains(this.query);
  }

  private int rowCount() {
    int n = this.cells().size();
    return (n + this.cols - 1) / this.cols;
  }

  private int pageCount() {
    return Math.max(1, (this.rowCount() + this.shownRows - 1) / this.shownRows);
  }

  /** One wheel notch or arrow button: the next whole page. */
  private void flip(int delta) {
    this.page = Math.max(0, Math.min(this.pageCount() - 1, this.page + delta));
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
    if (event.button() == VersionCompat.mouseLeft()) {
      int tab = this.tabAt(event.x(), event.y());
      if (tab >= 0) {
        this.showTab(tab);
        return true;
      }
      int index = this.cellAt(event.x(), event.y());
      List<Cell> cells = this.cells();
      if (index >= 0 && index < cells.size()) {
        Cell cell = cells.get(index);
        this.choose(cell.pack() != null ? RadialPackIcons.packValue(cell.pack()) : cell.file());
        return true;
      }
    }
    return super.mouseClicked(event, doubleClick);
  }

  private int tabAt(double mx, double my) {
    if (my < this.tabY || my >= this.tabY + TAB_H) {
      return -1;
    }
    for (int i = 0; i < this.tabX.length; i++) {
      if (mx >= this.tabX[i] && mx < this.tabX[i] + this.tabW[i]) {
        return i;
      }
    }
    return -1;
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
    return (this.page * this.shownRows + row) * this.cols + col;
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

  private void browse() {
    IconImport.pick(name -> {
      if (name == null || this.minecraft == null || this.minecraft.gui.screen() != this) {
        return;
      }
      this.choose(name);
    });
  }

  private void openFolder() {
    try {
      java.nio.file.Files.createDirectories(UserIcons.folder());
      java.awt.Desktop.getDesktop().open(UserIcons.folder().toFile());
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[radial] open icon folder failed", t);
    }
  }

  private void back() {
    if (this.minecraft != null) {
      this.minecraft.gui.setScreen(new RadialEditorScreen());
    }
  }

  /** Panel, header hairline and the search bar's own shade, behind the widgets. */
  @Override
  public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    this.extractTransparentBackground(graphics);
    int right = this.panelX + this.panelW;
    int bottom = this.panelY + this.panelH;
    graphics.fill(this.panelX, this.panelY, right, bottom, 0x60000000);
    graphics.fill(this.panelX, this.panelY, right, this.panelY + 1, HAIRLINE);
    graphics.fill(this.panelX, bottom - 1, right, bottom, HAIRLINE);
    graphics.fill(this.panelX, this.panelY, this.panelX + 1, bottom, HAIRLINE);
    graphics.fill(right - 1, this.panelY, right, bottom, HAIRLINE);
    graphics.fill(this.panelX + 8, this.tabY + TAB_H + 4, right - 8, this.tabY + TAB_H + 5,
        HAIRLINE);
    graphics.fill(this.panelX + 8, this.panelY + 29, right - 8, this.panelY + 51,
        0x40000000);
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);

    Component title = this.getTitle();
    graphics.text(this.font, title, this.width / 2 - this.font.width(title) / 2, 14, TEXT);
    Component name = this.isCallback()
        ? Component.literal(this.subtitle == null ? "" : this.subtitle)
        : this.action() == null ? null : this.action().title();
    if (name != null && !name.getString().isBlank()) {
      graphics.text(this.font, name, this.width / 2 - this.font.width(name) / 2, 26,
          TEXT_DIM);
    }

    this.drawTabs(graphics, mouseX, mouseY);

    List<Cell> cells = this.cells();
    if (cells.isEmpty()) {
      Component empty = Component.translatable(this.isMine()
          ? "menu.openorigins.icon_picker.empty"
          : this.query.isEmpty() ? "menu.openorigins.icon_picker.pack_empty"
              : "menu.openorigins.icon_picker.pack_no_matches");
      graphics.text(this.font, empty, this.width / 2 - this.font.width(empty) / 2,
          this.gridTop + 40, TEXT_DIM);
    } else {
      this.drawGrid(graphics, mouseX, mouseY, cells);
    }

    Component pageText = Component.literal((this.page + 1) + "/" + this.pageCount());
    graphics.text(this.font, pageText, this.width - 12 - this.font.width(pageText),
        this.height - 34, TEXT_DIM);

    // Library line along the panel's lower edge: what is loaded where.
    graphics.text(this.font, this.statusText, this.panelX + 8,
        this.panelY + this.panelH - 14, 0xFF777777);
  }

  /** One line describing the library behind the tabs, and the current tab's count. */
  private Component statusLine() {
    StringBuilder out = new StringBuilder();
    if (this.isMine()) {
      int own = this.tabs.isEmpty() ? 0 : this.tabs.get(0).cells().size();
      if (this.canReset() && own > 0) {
        own--;
      }
      out.append("Your PNGs ").append(own)
          .append(" · config/openorigins/radial_icons");
    } else {
      out.append("Library ");
      boolean first = true;
      for (RadialPackIcons.Section section : RadialPackIcons.sections()) {
        if (!first) {
          out.append(" · ");
        }
        out.append(shortName(section.titleKey())).append(' ').append(section.paths().size());
        first = false;
      }
      int marked = RadialPackIcons.markedCount();
      if (marked > 0) {
        out.append(" · ").append(marked).append(" useless");
      }
    }
    return Component.literal(out.toString());
  }

  /** "Pack: badges 163" reads as just "badges" in the status line. */
  private String shortName(String titleKey) {
    String text = Component.translatable(titleKey).getString();
    int cut = text.lastIndexOf(": ");
    return cut >= 0 ? text.substring(cut + 2) : text;
  }

  /** Settings-style tab strip: text, hairlines between, orange underline when picked. */
  private void drawTabs(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    int hovered = this.tabAt(mouseX, mouseY);
    for (int i = 0; i < this.tabX.length; i++) {
      boolean active = i == this.tabIndex;
      int color = active ? TEXT : i == hovered ? TEXT : TEXT_DIM;
      Component text = Component.literal(i < this.tabTexts.length ? this.tabTexts[i]
          : this.tabText(i));
      graphics.text(this.font, text, this.tabX[i] + (this.tabW[i] - this.font.width(text)) / 2,
          this.tabY + 5, color);
      if (active) {
        graphics.fill(this.tabX[i], this.tabY + TAB_H, this.tabX[i] + this.tabW[i],
            this.tabY + TAB_H + 2, ACCENT);
      }
    }
  }

  private void drawGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      List<Cell> cells) {
    int hovered = this.cellAt(mouseX, mouseY);
    int first = this.page * this.shownRows * this.cols;
    String current = this.selected();
    for (int row = 0; row < this.shownRows; row++) {
      for (int col = 0; col < this.cols; col++) {
        int index = first + row * this.cols + col;
        if (index >= cells.size()) {
          break;
        }
        Cell cell = cells.get(index);
        int x = this.gridX + col * (CELL + GAP);
        int y = this.gridTop + row * (CELL + GAP);
        String value = cell.pack() != null ? RadialPackIcons.packValue(cell.pack())
            : cell.file();
        boolean selected = value == null ? current == null : value.equals(current);
        // Frame and picture share one 28 px box centred on the 30 px cell,
        // otherwise the artwork sits 2 px off against its own highlight.
        int fx = x;
        int fy = y;
        int fs = CELL - 2;
        if (index == hovered) {
          graphics.fill(fx, fy, fx + fs, fy + fs, 0x30FFFFFF);
        }
        if (selected) {
          graphics.fill(fx, fy, fx + fs, fy + 1, ACCENT);
          graphics.fill(fx, fy + fs - 1, fx + fs, fy + fs, ACCENT);
          graphics.fill(fx, fy, fx + 1, fy + fs, ACCENT);
          graphics.fill(fx + fs - 1, fy, fx + fs, fy + fs, ACCENT);
        }
        if (cell.pack() != null) {
          RadialPackIcons.drawFitted(graphics, cell.pack(), x + (CELL - ICON) / 2,
              y + (CELL - ICON) / 2, ICON);
        } else if (cell.file() != null) {
          this.drawUserIcon(graphics, cell.file(), x + (CELL - ICON) / 2,
              y + (CELL - ICON) / 2);
        } else {
          RadialActions.Action base = RadialActions.builtInById(this.actionId);
          if (base != null) {
            RadialEditorScreen.drawActionIcon(graphics, base, x + (CELL - ICON) / 2,
                y + (CELL - ICON) / 2, ICON);
          }
        }
      }
    }
  }

  private void drawUserIcon(GuiGraphicsExtractor graphics, String file, int x, int y) {
    var icon = UserIcons.get(file);
    if (icon.isEmpty()) {
      return;
    }
    var li = icon.get();
    VersionCompat.blitFull(graphics, li.textureId(), x, y, 0.0F, 0.0F, ICON, ICON,
        li.width(), li.height(), li.width(), li.height());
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
