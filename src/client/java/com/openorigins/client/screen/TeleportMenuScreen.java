package com.openorigins.client.screen;

import com.openorigins.client.util.CommandDebounce;
import com.openorigins.client.util.HomeFetch;
import com.openorigins.client.util.HomeInfoCache;
import com.openorigins.client.util.OpenWorldCache;
import com.openorigins.client.util.ServerPackIcons;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Radial teleport menu with icons loaded at runtime from the server resource pack,
 * plus a homes panel docked to the right edge (5, 6, 12, 15, 18 or 21 slots,
 * paged by whole columns when they do not fit the window).
 * The radial part renders instantly; the homes section fills in async.
 */
public class TeleportMenuScreen extends Screen implements HomePanelHost {
  /** Same sprite as the reset-to-default buttons in the settings rows. */
  private static final Identifier REFRESH_ICON =
      Identifier.fromNamespaceAndPath("openorigins", "reset");
  /**
   * Square, 14x14: the vanilla button sprite keeps a 3-pixel border, so the
   * 8-pixel icon gets exactly 3 pixels of frame on every side.
   */
  private static final int REFRESH_W = 14;
  private static final int REFRESH_H = 14;
  /** Keeps a refresh button centred on its header line. */
  private static final int REFRESH_Y_OFFSET = 19;
  /** {@code tile} picks one tile out of a pack sprite sheet ({x, y, w, h}), or
   *  null for the whole texture. */
  private record Entry(String labelKey, String label, String command, boolean isTeleport,
      double angleDeg, String packPath, String iconFile, int yOff, int rgb, int[] tile,
      String overlayPath) {

    Component title() {
      if (this.labelKey != null) {
        return Component.translatable(this.labelKey);
      }
      return Component.literal(this.label != null && !this.label.isBlank() ? this.label
          : this.command);
    }

    static Entry of(com.openorigins.client.util.RadialActions.Action action, double angleDeg) {
      return new Entry(action.labelKey(), action.label(), action.command(), action.isTeleport(),
          angleDeg, action.packPath(), action.iconFile(), action.yOff(), action.rgb(),
          action.tile(), action.overlayPath());
    }
  }

  /** The placed buttons, straight from the player's saved layout. */
  private Entry[] entries = new Entry[0];

  /** Rebuilds the ring from the layout file; unknown ids are dropped. */
  private void loadEntries() {
    java.util.List<Entry> list = new java.util.ArrayList<>();
    for (com.openorigins.client.util.RadialLayout.Item item
        : com.openorigins.client.util.RadialLayout.items()) {
      com.openorigins.client.util.RadialActions.Action action =
          com.openorigins.client.util.RadialActions.byId(item.id());
      if (action != null) {
        list.add(Entry.of(action, item.angle()));
      }
    }
    this.entries = list.toArray(new Entry[0]);
  }
  private static final int ICON_SIZE = 56;
  /** Label drawn under an entry that has no picture, centred on this x. */
  private record TextLabel(Component text, int centerX, int y) {}

  private final java.util.List<TextLabel> textLabels = new ArrayList<>();
  private static final int RADIUS = 95;
  static final int HOME_ICON = 40;
  static final int HOME_GAP = 8;
  static final int HOME_LABEL_H = 12;
  static final int HOME_MAX = com.openorigins.client.util.HomeLayout.MAX;
  /** Right edge inset of the homes panel. */
  private static final int PANEL_MARGIN = 10;
  /** Clearance kept between the radial ring and the homes panel. */
  private static final int RING_CLEARANCE = 34;
  private static final int SCROLLBAR_H = 8;
  /** Smallest home cell; below it the grid wraps instead of shrinking further. */
  private static final int MIN_CELL = 24;
  /** Vertical room kept for the header title and the bottom margin. */
  private static final int PANEL_V_MARGIN = 28;
  /** Inner edge of the fill, outside the centre: a sector spans up to ninety
   *  degrees here, so a wedge reaching the middle converges to a point and
   *  reads as a diamond. A band that starts away from the centre keeps the
   *  curved shape of the icon ring. */
  private static final double FILL_INNER = 56.0;
  /** Invisible click circle: starts exactly where the fill starts, so the
   *  empty middle of the ring never teleports, and ends before the side panels
   *  (their nearest edge stays outside HIT_RADIUS). */
  private static final double HIT_INNER = FILL_INNER;
  /** Cap for the click circle; the real radius shrinks to clear the panels. */
  private static final double HIT_RADIUS_MAX = RADIUS + ICON_SIZE;
  /** Alpha of the hover fill; its hue comes from the hovered entry. */
  private static final int HOVER_ALPHA = 0x3A;
  /** Pixel size of the hover fill: the sector sits on a coarse grid, so its
   *  border reads as chunky pixels instead of a smooth vector fan. */
  private static final int HOVER_PIXEL = 3;
  /** Coverage steps: quantised alpha plus a per-pixel dither, no smooth ramp. */
  private static final double ALPHA_STEPS = 4.0;
  /** Visible fade at the border, in pixels: inner arc, outer arc, radial edges.
   *  Kept short: a long ramp paints concentric alpha rings around the centre
   *  and eats the border that the rim light is supposed to sit on. */
  private static final double INNER_RAMP = 6.0;
  private static final double OUTER_RAMP = 2.0;
  private static final double EDGE_RAMP = 4.0;
  /** Rim light: brightest on the outline itself and fading inward over RIM_PX.
   *  The light has to sit on the border, otherwise the sheen reads as a stripe
   *  floating beside it; the falloff keeps the edge convex, not framed. */
  private static final double RIM_PX = 12.0;
  /** Only the outermost pixels next to a radial side lose the sheen: the light
   *  has to run along the straight edges too, or the outline reads as broken. */
  private static final double RIM_SIDE_FADE = 2.5;
  private static final int RIM_ALPHA = 0x5A;
  /** Barely visible grain: a few alpha units and a few RGB units per pixel. */
  private static final double NOISE_ALPHA = 3.0;
  private static final double NOISE_TINT = 5.0;
  /** Fade of the hover fill, both ways: the sector grows out of nothing under
   *  the cursor and melts away again when it leaves. Switching sectors
   *  restarts the fade-in. */
  private static final long HOVER_FADE_MS = 140L;

  private List<String> homes;
  private int panelX;
  private int panelY;
  private int panelCount;
  /** Grid shape of the panel (rows x columns) as HomeLayout gives it. */
  private int panelRows;
  private int panelCols;
  /** Width of the visible grid window; the columns beyond it scroll. */
  private int panelViewW;
  private int visibleCols;
  /** Cell size and row pitch after the shrink-to-fit pass. */
  private int homeCell = HOME_ICON;
  private int panelCellH = HOME_ICON + HOME_LABEL_H + HOME_GAP;
  /** Current page (a page is a window of whole columns) and how many there are. */
  private int page;
  private int pages = 1;
  /** Page to show once a screen opened from this one hands control back. */
  private static int pendingPage = -1;
  /** True while the little homes bar is being dragged. */
  private boolean draggingScrollbar;
  /** Home cells with their column, so scrolling only moves their x. */
  private final java.util.List<PlacedCell> homeCells = new java.util.ArrayList<>();

  private record PlacedCell(net.minecraft.client.gui.components.AbstractWidget widget, int col) {}
  private int worldPanelX;
  private int worldPanelY;
  private int worldPanelCount;
  private long retryAt;
  private int retries;
  /** Home teleport the player clicked, held until the background fetch ends. */
  private String pendingTeleport;
  /** Radial centre in screen space, so sector clicks follow the drawn icons. */
  private double radialX;
  private double radialY;
  /** Sector the running fade belongs to; null when nothing is drawn at all. */
  private Entry fadeEntry;
  private long fadeStartMs;
  /** True while the sector fades out after the cursor left it. */
  private boolean fadingOut;
  /** Eased 0..1 fade of the hover fill for the frame being drawn. */
  private float hoverAlpha = 1.0F;
  /** Fill of the sector being drawn, hue of the hovered entry. */
  private int fillColor = (HOVER_ALPHA << 24) | 0xFF8C00;
  /** Lightened version of the same hue, used for the rim sheen. */
  private int rimTint = 0xFFD9A0;

  /** Radial center: screen center unless a side panel would overlap it. */
  private double radialCx() {
    double cx = this.width / 2.0;
    int panelW = homePanelWidth();
    if (panelW > 0) {
      double panelLeft = this.width - panelW - 10;
      double needRight = RADIUS + 34;
      if (cx + needRight > panelLeft) {
        cx = Math.max(RADIUS + 40, panelLeft - needRight - 6);
      }
    }
    int worldW = worldPanelWidth();
    if (worldW > 0) {
      double panelRight = 10 + worldW;
      double needLeft = RADIUS + 34;
      if (cx - needLeft < panelRight) {
        cx = Math.min(this.width - RADIUS - 40, panelRight + needLeft + 6);
      }
    }
    return cx;
  }

  private int homePanelWidth() {
    return this.panelCount > 0 ? this.panelViewW : 0;
  }

  /** Width the homes panel may use before its columns start scrolling. */
  private int panelBudgetWidth() {
    int ringEdge = this.width / 2 + RADIUS + RING_CLEARANCE;
    return Math.max(HOME_ICON, this.width - PANEL_MARGIN - ringEdge);
  }

  private int worldPanelWidth() {
    int n = com.openorigins.client.util.OpenWorldCache.worlds().size();
    if (n == 0) {
      return 0;
    }
    int cols = Math.min(2, (n + 2) / 3);
    return cols * (HOME_ICON + HOME_GAP) - HOME_GAP;
  }

  public TeleportMenuScreen() {
    super(Component.translatable("menu.openorigins.teleport.title"));
  }

  @Override
  protected void init() {
    HomeInfoCache.backfillResets();
    if (this.homes == null && this.minecraft != null && this.minecraft.player != null) {
      this.homes = new ArrayList<>(HomeInfoCache.names());
    }
    this.loadEntries();
    this.buildAll();
    HomeFetch.ensureFresh();
    // Audit 38: arm the retry clock when the panel is empty, so a failed or
    // lag-swallowed silent fetch retries itself instead of leaving the
    // placeholder grid until a manual reopen. Capped to avoid loops.
    if (HomeInfoCache.names().isEmpty()) {
      if (this.retries < 3) {
        this.retryAt = System.currentTimeMillis() + 5000L;
      }
    } else {
      this.retries = 0;
    }
  }

  @Override
  public void rebuildHomeWidgets() {
    this.clearWidgets();
    this.buildAll();
  }

  @Override
  public void forgetHome(String name) {
    if (this.homes != null) {
      this.homes.removeIf(n -> n.equalsIgnoreCase(name));
    }
    this.clearWidgets();
    this.buildAll();
  }

  @Override
  public void addHome(String name) {
    if (this.homes == null) {
      this.homes = new ArrayList<>();
    }
    boolean known = false;
    for (String n : this.homes) {
      if (n.equalsIgnoreCase(name)) {
        known = true;
        break;
      }
    }
    if (!known) {
      this.homes.add(name);
    }
    this.clearWidgets();
    this.buildAll();
  }

  @Override
  public void tick() {
    super.tick();
    // Release can be missed on some inputs; the button state is the truth.
    if (this.draggingScrollbar && !this.leftDown()) {
      this.draggingScrollbar = false;
    }
    // The panel stays open while the press waits: the bottom line tells the
    // player what is happening, and closing happens only once it is sent.
    if (this.pendingTeleport != null
        && !com.openorigins.client.util.BackgroundMenu.hasQueuedUserCommand()) {
      this.pendingTeleport = null;
      this.onClose();
      return;
    }
    if (this.retryAt > 0 && System.currentTimeMillis() >= this.retryAt) {
      this.retryAt = 0;
      this.retries++;
      this.homes = null;
      HomeFetch.forceRefresh();
      this.init();
    }
  }

  private void buildAll() {
    this.textLabels.clear();
    double cx = this.radialCx();
    double cy = this.height / 2.0;
    this.radialX = cx;
    this.radialY = cy;
    // Added first, so the icons stay on top of the click disc.
    int disc = (int) Math.round(this.hitRadius());
    this.addRenderableWidget(new SectorCatcher((int) Math.round(cx) - disc,
        (int) Math.round(cy) - disc, disc * 2, disc * 2));
    double iconRadius = this.iconRadius();
    for (Entry entry : this.entries) {
      double angle = Math.toRadians(entry.angleDeg);
      int x = (int) Math.round(cx + Math.cos(angle) * iconRadius) - ICON_SIZE / 2;
      int y = (int) Math.round(cy + Math.sin(angle) * iconRadius) - ICON_SIZE / 2 + entry.yOff;
      net.minecraft.resources.Identifier tex = null;
      int texW = 0;
      int texH = 0;
      if (entry.iconFile != null && !entry.iconFile.isBlank()) {
        var user = com.openorigins.client.util.UserIcons.get(entry.iconFile);
        if (user.isPresent()) {
          tex = user.get().textureId();
          texW = user.get().width();
          texH = user.get().height();
        }
      } else {
        int[] tile = entry.tile;
        Optional<ServerPackIcons.LoadedIcon> icon = tile == null
            ? com.openorigins.client.util.RadialPackIcons.icon(entry.packPath)
            : ServerPackIcons.get(entry.packPath, tile[0], tile[1], tile[2], tile[3]);
        if (icon.isPresent()) {
          tex = icon.get().textureId();
          texW = icon.get().width();
          texH = icon.get().height();
        }
      }
      if (tex != null) {
        ServerPackIcons.LoadedIcon overlay = entry.overlayPath == null ? null
            : ServerPackIcons.get(entry.overlayPath).orElse(null);
        this.addRenderableWidget(new PackIconButton(x, y, ICON_SIZE, entry.title(), tex, texW,
            texH, overlay, () -> this.activate(entry, "icon"),
            (mx, my) -> this.entryAt(mx, my) == entry && this.sectorClicksEnabled()));
      } else {
        // No picture to draw: keep the ring's footprint anyway — a square of the
        // same size as an icon, with the label underneath, instead of a wide
        // vanilla button that broke the row.
        this.addRenderableWidget(Button.builder(Component.empty(), button -> {
          this.activate(entry, "icon");
        }).bounds(x, y, ICON_SIZE, ICON_SIZE).build());
        this.textLabels.add(new TextLabel(entry.title(), x + ICON_SIZE / 2,
            y + ICON_SIZE + 3));
      }
    }
    this.buildHomePanel();
    this.buildWorldPanel();
    this.buildRefreshButtons();
  }

  /**
   * Refresh buttons: the reset sprite from the settings rows, one beside each
   * panel header. Always drawn, so a fetch can be asked for in every mode.
   */
  private void buildRefreshButtons() {
    if (this.panelCount > 0) {
      // Left of the label: the panel touches the right edge, so a button after
      // the text runs off the screen.
      Component header = Component.translatable("menu.openorigins.homes.title");
      int hw = this.font.width(header);
      this.addRenderableWidget(refreshButton(this.panelX + this.panelViewW / 2 - hw / 2 - 4
          - REFRESH_W, this.panelY - REFRESH_Y_OFFSET, "menu.openorigins.refresh_homes",
          HomeFetch::refreshNow));
    }
    Component wheader = Component.translatable("menu.openorigins.worlds.title");
    int ww = this.font.width(wheader);
    this.addRenderableWidget(refreshButton(this.worldPanelX + worldsGridWidth() / 2 + ww / 2 + 4,
        this.worldPanelY - REFRESH_Y_OFFSET, "menu.openorigins.refresh_worlds",
        com.openorigins.client.util.OpenWorldCache::refreshNow));
  }

  /** Reset-style sprite button: same look as the settings rows, 14x14. */
  private Button refreshButton(int x, int y, String tooltip, Runnable action) {
    Button button = com.openorigins.client.util.VersionCompat.builderSize(SpriteIconButton.builder(
        Component.translatable(tooltip), b -> action.run(), true), REFRESH_W, REFRESH_H)
        .sprite(REFRESH_ICON, 8, 8).withTootip().build();
    button.setX(x);
    button.setY(y);
    return button;
  }

  /** Grid width of the worlds panel: one column until four worlds are known. */
  private int worldsGridWidth() {
    int cols = Math.min(2, (Math.max(1, this.worldPanelCount) + 2) / 3);
    return cols * (HOME_ICON + HOME_GAP) - HOME_GAP;
  }

  private void buildHomePanel() {
    this.panelCount = 0;
    this.panelViewW = 0;
    this.page = 0;
    this.pages = 1;
    this.homeCells.clear();
    java.util.List<HomeInfoCache.Cell> cells;
    if (this.homes == null) {
      return;
    } else if (this.homes.isEmpty()) {
      cells = HomeInfoCache.cellsFor(this.homes);
      if (cells.isEmpty()) {
        cells = new ArrayList<>(List.of(new HomeInfoCache.Cell("", "", true)));
      }
    } else {
      cells = HomeInfoCache.cellsFor(this.homes);
    }
    int manual = com.openorigins.client.OpenOriginsConfig.getInstance().getHomeCapacity();
    int target = manual > 0 ? Math.min(manual, HOME_MAX)
        : HomeInfoCache.capacity() > 0 ? HomeInfoCache.capacity()
        : Math.max(5, cells.size());
    while (cells.size() < target && cells.size() < HOME_MAX) {
      cells.add(new HomeInfoCache.Cell("", "", true));
    }
    if (cells.isEmpty()) {
      return;
    }
    java.util.Map<String, ServerPackIcons.LoadedIcon> icons = new java.util.HashMap<>();
    for (HomeInfoCache.Cell c : cells) {
      if (!c.plus()) {
        ServerPackIcons.get(HomeInfoCache.iconPath(c.label())).ifPresent(li -> icons.put(c.label(), li));
      }
    }
    ServerPackIcons.get(HomeInfoCache.PLUS_ICON).ifPresent(li -> icons.put("\0plus", li));
    int slots = cells.size();
    int rows = com.openorigins.client.util.HomeLayout.rows(slots);
    int cols = com.openorigins.client.util.HomeLayout.cols(slots);
    // The shape comes first: on a short window the cells shrink so that the
    // rows still fit. Only when even the smallest cell is too tall does the
    // grid wrap into more (then sideways scrolling) columns.
    boolean fitIcons = com.openorigins.client.OpenOriginsConfig.getInstance().isHomeFitIcons();
    int icon = HOME_ICON;
    int cellH = icon + HOME_LABEL_H + HOME_GAP;
    while (fitIcons && icon > MIN_CELL && (this.height - PANEL_V_MARGIN) / cellH < rows) {
      icon -= 4;
      cellH = icon + HOME_LABEL_H + HOME_GAP;
    }
    int maxRows = Math.max(1, (this.height - PANEL_V_MARGIN) / cellH);
    if (rows > maxRows) {
      rows = maxRows;
      cols = Math.max(1, (slots + rows - 1) / rows);
    }
    this.panelRows = rows;
    this.panelCols = cols;
    this.homeCell = icon;
    this.panelCellH = cellH;
    int cellW = icon + HOME_GAP;
    this.visibleCols = Math.max(1, Math.min(this.panelCols, this.panelBudgetWidth() / cellW));
    this.panelViewW = this.visibleCols * cellW - HOME_GAP;
    int panelH = rows * cellH - HOME_GAP;
    this.panelX = this.width - this.panelViewW - PANEL_MARGIN;
    // Centre what is actually drawn: a trailing row of "+" cells draws no
    // label under the icons, so its empty label band is not content and must
    // not push the grid upwards.
    boolean labelledLastRow = false;
    for (int i = rows - 1; i < slots; i += rows) {
      if (!cells.get(i).plus()) {
        labelledLastRow = true;
        break;
      }
    }
    this.pages = Math.max(1,
        (this.panelCols + this.visibleCols - 1) / this.visibleCols);
    int visualH = panelH - (labelledLastRow ? 0 : HOME_LABEL_H + HOME_GAP);
    // Leave room for the scrollbar under the grid so it never sits on a row.
    int bottomReserve = this.pages > 1 ? SCROLLBAR_H + 10 : 8;
    int top = Math.min((this.height - visualH) / 2, this.height - panelH - bottomReserve);
    this.panelY = Math.max(18, top);
    this.panelCount = slots;
    com.openorigins.client.util.DebugLog.info("[homes] teleport cells: {}",
        cells.stream().map(c -> c.plus() ? "+" : c.label() + "->" + c.command())
            .collect(java.util.stream.Collectors.joining(", ")));
    for (int i = 0; i < slots; i++) {
      HomeInfoCache.Cell cell = cells.get(i);
      int col = i / this.panelRows;
      int row = i % this.panelRows;
      int y = this.panelY + row * cellH;
      net.minecraft.client.gui.components.AbstractWidget widget;
      if (!cell.plus()) {
        String name = cell.label();
        String cmd = cell.command();
        widget = makeHomeCell(this.minecraft, this.panelX, y, this.homeCell, name,
            () -> teleportHome(cmd), () -> deleteHome(cmd));
      } else {
        widget = makePlusCell(this.panelX, y, this.homeCell, () -> {
          if (this.minecraft != null) {
            pendingPage = this.page;
            SetHomeScreen.returnTo = TeleportMenuScreen::new;
            this.minecraft.gui.setScreen(new SetHomeScreen());
          }
        });
      }
      this.addRenderableWidget(widget);
      this.homeCells.add(new PlacedCell(widget, col));
    }
    this.layoutHomeCells();
    int wanted = pendingPage;
    pendingPage = -1;
    if (wanted > 0) {
      this.setPage(wanted);
    }
  }

  /** Places the cells for the current page; off-page columns are hidden. */
  private void layoutHomeCells() {
    int cellW = this.homeCell + HOME_GAP;
    for (PlacedCell p : this.homeCells) {
      int offset = p.col() - this.page * this.visibleCols;
      p.widget().setX(this.panelX + offset * cellW);
      com.openorigins.client.util.VersionCompat.setVisible(p.widget(),
          offset >= 0 && offset < this.visibleCols);
    }
  }

  private void setPage(int value) {
    int clamped = Math.max(0, Math.min(this.pages - 1, value));
    if (clamped != this.page) {
      this.page = clamped;
      this.layoutHomeCells();
    }
  }

  /**
   * Horizontal scrollbar under the grid. Clamped into the screen: a tall grid
   * centred near the bottom edge used to push the bar off-screen, where there
   * was nothing left to grab.
   */
  private int scrollbarY() {
    int below = this.panelY + this.panelRows * this.panelCellH - HOME_GAP + 6;
    return Math.min(below, this.height - SCROLLBAR_H - 4);
  }

  /** Thumb width: one page of the track. */
  private int thumbWidth() {
    return Math.max(12, this.panelViewW / Math.max(1, this.pages));
  }

  private void drawHomeScrollbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    if (this.pages <= 1 || this.panelViewW <= 0) {
      return;
    }
    int y = this.scrollbarY();
    boolean hover = this.overScrollbar(mouseX, mouseY) || this.draggingScrollbar;
    g.fill(this.panelX, y, this.panelX + this.panelViewW, y + SCROLLBAR_H,
        hover ? 0xFF444444 : 0xFF1E1E1E);
    int tw = this.thumbWidth();
    int travel = Math.max(1, this.panelViewW - tw);
    int tx = this.panelX + Math.round(travel * (this.page / (float) (this.pages - 1)));
    g.fill(tx, y, tx + tw, y + SCROLLBAR_H, hover ? 0xFFFFFFFF : 0xFFC8C8C8);
  }

  /** Draggable band around the bar; generous so the thumb is easy to grab. */
  private boolean overScrollbar(double mx, double my) {
    if (this.pages <= 1 || this.panelViewW <= 0) {
      return false;
    }
    int y = this.scrollbarY();
    return mx >= this.panelX - 4 && mx <= this.panelX + this.panelViewW + 4
        && my >= y - 6 && my <= y + SCROLLBAR_H + 6;
  }

  /** Swipes the thumb page by page: the cursor picks the page it points at. */
  private void scrollToThumb(double mx) {
    if (this.pages <= 1) {
      return;
    }
    int tw = this.thumbWidth();
    int travel = Math.max(1, this.panelViewW - tw);
    double rel = (mx - this.panelX - tw / 2.0) / travel;
    rel = Math.max(0.0, Math.min(1.0, rel));
    this.setPage((int) Math.round(rel * (this.pages - 1)));
  }

  /** True while the cursor is over the homes panel window. */
  private boolean overHomePanel(double mx, double my) {
    if (this.panelViewW <= 0) {
      return false;
    }
    return mx >= this.panelX - 4 && mx <= this.panelX + this.panelViewW + 4
        && my >= this.panelY - 18 && my <= this.scrollbarY() + SCROLLBAR_H + 4;
  }

  private void buildWorldPanel() {
    this.worldPanelCount = 0;
    // Default spot for the header and its refresh button: they stay on screen
    // even before the first answer, so the fetch can be asked for.
    this.worldPanelX = 10;
    this.worldPanelY = Math.max(48, (this.height - 120) / 2);
    java.util.List<com.openorigins.client.util.OpenWorldCache.WorldEntry> worlds =
        com.openorigins.client.util.OpenWorldCache.worlds();
    if (worlds.isEmpty()) {
      return;
    }
    com.openorigins.client.util.OpenWorldCache.ensureWorlds();
    int cellW = HOME_ICON + HOME_GAP;
    int cols = Math.min(2, (worlds.size() + 2) / 3);
    int rows = Math.min(3, worlds.size());
    int panelW = cols * cellW - HOME_GAP;
    int panelH = rows * (HOME_ICON + HOME_LABEL_H + HOME_GAP) - HOME_GAP;
    this.worldPanelX = 10;
    this.worldPanelY = Math.max(48, (this.height - panelH) / 2);
    this.worldPanelCount = worlds.size();
    for (int i = 0; i < worlds.size(); i++) {
      com.openorigins.client.util.OpenWorldCache.WorldEntry w = worlds.get(i);
      int col = i / 3;
      int row = i % 3;
      int x = this.worldPanelX + col * cellW;
      int y = this.worldPanelY + row * (HOME_ICON + HOME_LABEL_H + HOME_GAP);
      String shortName = w.name().replace(" Open World", "");
      final String color = w.color();
      // Read per frame: the panel can stay open for hours and an answer can
      // land after it was built, so a captured string would freeze (or keep
      // the "..." placeholder forever).
      java.util.function.Supplier<String> sub =
          () -> countdownText(color);
      java.util.function.IntSupplier subColor = () -> countdownColor(color);
      String cd = countdownText(color);
      net.minecraft.network.chat.Component tip = net.minecraft.network.chat.Component.literal(w.name());
      if (cd != null) {
        tip = tip.copy().append(net.minecraft.network.chat.Component.literal("\n"))
            .append(net.minecraft.network.chat.Component.translatable(
                "menu.openorigins.homes.reset", cd).withStyle(net.minecraft.ChatFormatting.GRAY));
      }
      Optional<ServerPackIcons.LoadedIcon> icon = ServerPackIcons.get(
          "textures/custom/ui/homes/open_world_" + color + ".png");
      if (icon.isPresent()) {
        ServerPackIcons.LoadedIcon li = icon.get();
        this.addRenderableWidget(new HomeIconButton(x, y, HOME_ICON,
            Component.literal(shortName), li.textureId(), li.width(), li.height(),
            false, shortName, sub, subColor, tip,
            () -> {
              com.openorigins.client.util.OpenWorldCache.teleportTo(color);
              this.onClose();
            },
            () -> {
              com.openorigins.client.util.OpenWorldCache.teleportTo(color);
              this.onClose();
            }));
      }
    }
  }

  /** Eased 0..1 progress of the fade started at fadeStartMs. */
  private float fadeCurve() {
    float t = (System.currentTimeMillis() - this.fadeStartMs) / (float) HOVER_FADE_MS;
    t = Math.max(0.0F, Math.min(1.0F, t));
    return t * t * (3.0F - 2.0F * t);
  }

  /** Live world countdown, "..." while no timer is known. */
  private static String countdownText(String color) {
    String cd = com.openorigins.client.util.OpenWorldCache.countdown(color);
    return cd != null ? cd : "...";
  }

  /** Grey normally, orange under an hour, red under half an hour left. */
  private static int countdownColor(String color) {
    long left = com.openorigins.client.util.OpenWorldCache.remaining(color);
    if (left > 0 && left < 30 * 60000L) {
      return 0xFFFF5555;
    }
    if (left > 0 && left < 60 * 60000L) {
      return 0xFFFFAA00;
    }
    return 0xFFAAAAAA;
  }

  private void teleportHome(String name) {
    if (this.minecraft == null || this.minecraft.player == null) {
      this.onClose();
      return;
    }
    // Server home ids use underscores; display names use spaces.
    String command = "home " + name.replace(' ', '_');
    if (!CommandDebounce.accept(command)) {
      return;
    }
    if (com.openorigins.client.util.BackgroundMenu.sendOrQueueUserCommand(command)) {
      this.onClose();
    } else {
      this.pendingTeleport = command;
    }
  }

  private void deleteHome(String name) {
    if (this.minecraft != null && this.minecraft.player != null) {
      this.minecraft.player.connection.sendCommand("delhome " + name.replace(' ', '_'));
      com.openorigins.client.util.OutboxStats.record("menu /delhome " + name);
      com.openorigins.client.util.HomeListFetcher.noteMutation();
    }
    com.openorigins.client.util.HomeFetch.requestIdleRefresh();
    if (this.minecraft != null) {
      this.minecraft.gui.setScreen(new TeleportMenuScreen());
    }
  }

  /** 26.2/26.3 Screen passes the mouse coordinates as arguments. */
  public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY,
      float partialTick) {
    com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
        () -> this.extractRenderState(extractor));
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor extractor) {
    int mouseX = com.openorigins.client.util.VersionCompat.mouseX(extractor);
    int mouseY = com.openorigins.client.util.VersionCompat.mouseY(extractor);
    extractor.fill(0, 0, this.width, this.height, 0xA0000000);
    this.drawHoverHighlight(extractor, mouseX, mouseY);
    com.openorigins.client.util.VersionCompat.superExtractRenderState(this, extractor);
    for (TextLabel label : this.textLabels) {
      int tw = this.font.width(label.text());
      extractor.text(this.font, label.text(), label.centerX() - tw / 2, label.y(),
          0xFFFFFFFF);
    }
    int titleWidth = this.font.width(this.title);
    double tcx = this.radialCx();
    extractor.text(this.font, this.title, (int) tcx - titleWidth / 2, 20, 0xFFFFFFFF);
    if (this.entries.length > 0) {
      // Bottom edge, centred on the screen.
      Component editHint = Component.translatable("menu.openorigins.teleport.edit_hint");
      extractor.text(this.font, editHint, this.width / 2 - this.font.width(editHint) / 2,
          this.height - 12, 0xFF9AA3AE);
    }
    if (this.panelCount > 0) {
      Component header = Component.translatable("menu.openorigins.homes.title");
      int hw = this.font.width(header);
      extractor.text(this.font, header, this.panelX + this.panelViewW / 2 - hw / 2,
          this.panelY - 16, 0xFFFFFFFF);
      this.drawHomeScrollbar(extractor, mouseX, mouseY);
    }
    Component wheader = Component.translatable("menu.openorigins.worlds.title");
    int hww = this.font.width(wheader);
    extractor.text(this.font, wheader,
        this.worldPanelX + worldsGridWidth() / 2 - hww / 2, this.worldPanelY - 16, 0xFFFFFFFF);
    Component status = this.statusLine();
    if (status != null) {
      extractor.text(this.font, status, 10, this.height - 16, 0xFFAAAAAA);
    }
  }

  /** Bottom-left progress line: the background work the panel is waiting on. */
  private Component statusLine() {
    String inFlight = com.openorigins.client.util.BackgroundMenu.inFlightCommand();
    if (inFlight != null) {
      return Component.translatable("menu.openorigins.status.fetching", inFlight);
    }
    if (this.pendingTeleport != null) {
      return Component.translatable("menu.openorigins.status.teleporting");
    }
    return null;
  }

  /**
   * Runs a radial command. Teleports go through the background queue, so they
   * never race an answer window; chest-UI commands are sent at once, outside
   * the queue, because waiting behind a fetch only delays the menu the player
   * asked for.
   */
  private void activate(Entry entry, String source) {
    if (this.minecraft == null || this.minecraft.player == null) {
      this.onClose();
      return;
    }
    String command = entry.command();
    if (!CommandDebounce.accept(command)) {
      return;
    }
    com.openorigins.client.util.DebugLog.info("[homes] {} '{}' clicked (teleport={})", source,
        command, entry.isTeleport());
    if (!entry.isTeleport()) {
      this.minecraft.player.connection.sendCommand(command);
      com.openorigins.client.util.OutboxStats.record("menu /" + command);
      this.onClose();
      return;
    }
    if (com.openorigins.client.util.BackgroundMenu.sendOrQueueUserCommand(command)) {
      this.onClose();
    } else {
      this.pendingTeleport = command;
    }
  }

  /** Nearest radial entry to the cursor, or null outside the invisible circle. */
  private Entry entryAt(double mx, double my) {
    double dx = mx - this.radialX;
    double dy = my - this.radialY;
    double dist = Math.sqrt(dx * dx + dy * dy);
    if (dist < HIT_INNER || dist > this.hitRadius()) {
      return null;
    }
    double angle = Math.toDegrees(Math.atan2(dy, dx));
    Entry best = null;
    double bestDiff = 361.0;
    for (Entry e : this.entries) {
      double diff = Math.abs(angleDiff(angle, e.angleDeg()));
      if (diff < bestDiff) {
        bestDiff = diff;
        best = e;
      }
    }
    return best;
  }

  private static double angleDiff(double a, double b) {
    double d = (a - b) % 360.0;
    if (d > 180.0) {
      d -= 360.0;
    } else if (d < -180.0) {
      d += 360.0;
    }
    return d;
  }

  /**
   * A click anywhere in a sector counts as that button. Checked before the
   * widget pass: a screen-level handler that runs after super never sees the
   * empty space between widgets, only the widgets themselves.
   */
  @Override
  public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
      boolean doubleClick) {
    // Empty middle: right-click opens the radial editor.
    if (event.button() == com.openorigins.client.util.VersionCompat.mouseRight()) {
      double dx = event.x() - this.radialX;
      double dy = event.y() - this.radialY;
      if (dx * dx + dy * dy <= FILL_INNER * FILL_INNER) {
        com.openorigins.client.util.DebugLog.info("[homes] radial editor opened");
        if (this.minecraft != null) {
          this.minecraft.gui.setScreen(new RadialEditorScreen());
        }
        return true;
      }
    }
    if (event.button() == com.openorigins.client.util.VersionCompat.mouseLeft()
        && this.overScrollbar(event.x(), event.y())) {
      this.draggingScrollbar = true;
      this.scrollToThumb(event.x());
      com.openorigins.client.util.DebugLog.info(
          "[homes] scrollbar press x={} page={}/{} barY={} w={} leftDown={}",
          (int) event.x(), this.page + 1, this.pages, this.scrollbarY(), this.panelViewW,
          this.leftDown());
      return true;
    }
    if (event.button() == com.openorigins.client.util.VersionCompat.mouseLeft()) {
      Entry entry = this.entryAt(event.x(), event.y());
      if (entry != null) {
        boolean over = this.overWidget(event.x(), event.y());
        com.openorigins.client.util.DebugLog.info(
            "[homes] click ({}, {}) sector='{}' widget={}", (int) event.x(), (int) event.y(),
            entry.command(), over);
        if (!over) {
          this.activate(entry, "sector");
          return true;
        }
      }
    }
    return super.mouseClicked(event, doubleClick);
  }

  @Override
  public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,
      double dragX, double dragY) {
    if (this.draggingScrollbar) {
      this.scrollToThumb(event.x());
      com.openorigins.client.util.DebugLog.info("[homes] scrollbar drag x={} page={}/{}",
          (int) event.x(), this.page + 1, this.pages);
      return true;
    }
    return super.mouseDragged(event, dragX, dragY);
  }

  /**
   * Drags the thumb through plain movement as well: mouseDragged is only
   * dispatched while the button state looks held, and that has proven
   * unreliable for this screen. mouseMoved always fires.
   */
  @Override
  public void mouseMoved(double mx, double my) {
    if (this.draggingScrollbar) {
      if (this.leftDown()) {
        this.scrollToThumb(mx);
      } else {
        this.draggingScrollbar = false;
      }
    }
    super.mouseMoved(mx, my);
  }

  private boolean leftDown() {
    return com.openorigins.client.util.VersionCompat.isLeftMousePressed();
  }

  @Override
  public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
    if (this.draggingScrollbar) {
      this.draggingScrollbar = false;
      com.openorigins.client.util.DebugLog.info("[homes] scrollbar release x={} page={}/{}",
          (int) event.x(), this.page + 1, this.pages);
      return true;
    }
    return super.mouseReleased(event);
  }

  /** Wheel over the panel scrolls its columns; elsewhere the wheel is free. */
  @Override
  public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
    if (this.pages > 1 && this.overHomePanel(mouseX, mouseY)) {
      double delta = scrollX != 0 ? scrollX : scrollY;
      if (delta != 0) {
        this.setPage(this.page - (int) Math.signum(delta));
        return true;
      }
    }
    return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
  }

  /**
   * Clickable circle: the icon ring plus its size, clamped so it always ends
   * before the homes and worlds panels (whatever the window width).
   */
  /** Icons sit a little inside the click disc: when the side panels squeeze
   *  the disc, the icons must follow it instead of hanging outside. */
  private double iconRadius() {
    return Math.max(ICON_SIZE * 0.6, Math.min(RADIUS, this.hitRadius() - ICON_SIZE / 2.0 - 4.0));
  }

  private double hitRadius() {
    double r = HIT_RADIUS_MAX;
    int panelW = this.homePanelWidth();
    if (panelW > 0) {
      r = Math.min(r, this.width - panelW - 10.0 - this.radialX - 6.0);
    }
    int worldW = this.worldPanelWidth();
    if (worldW > 0) {
      r = Math.min(r, this.radialX - 10.0 - worldW - 6.0);
    }
    r = Math.min(r, this.radialX - 6.0);
    r = Math.min(r, this.width - this.radialX - 6.0);
    r = Math.min(r, this.radialY - 6.0);
    r = Math.min(r, this.height - this.radialY - 6.0);
    return Math.max(HIT_INNER + 1.0, r);
  }

  /** Sector clicks (and their outline) exist everywhere except in "Off". */
  private boolean sectorClicksEnabled() {
    return com.openorigins.client.OpenOriginsConfig.getInstance().getRadialFill()
        != com.openorigins.client.OpenOriginsConfig.RadialFill.OFF;
  }

  /** True when the cursor is on a button: those keep their own handling. */
  private boolean overWidget(double mx, double my) {
    for (net.minecraft.client.gui.components.events.GuiEventListener child : this.children()) {
      if (child.isMouseOver(mx, my)) {
        return true;
      }
    }
    return false;
  }

  /** Hovered sector: soft fill, dithered edges, rim light just inside the edge. */
  private void drawHoverHighlight(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    if (com.openorigins.client.OpenOriginsConfig.getInstance().getRadialFill()
        != com.openorigins.client.OpenOriginsConfig.RadialFill.ON) {
      return;
    }
    Entry hovered = this.entryAt(mouseX, mouseY);
    Entry shown;
    if (hovered != null) {
      if (hovered != this.fadeEntry || this.fadingOut) {
        this.fadeEntry = hovered;
        this.fadeStartMs = System.currentTimeMillis();
        this.fadingOut = false;
      }
      this.hoverAlpha = this.fadeCurve();
      shown = hovered;
    } else if (this.fadeEntry == null) {
      return;
    } else {
      // Cursor left the sector: keep drawing the last one while it melts.
      if (!this.fadingOut) {
        this.fadingOut = true;
        this.fadeStartMs = System.currentTimeMillis();
      }
      this.hoverAlpha = 1.0F - this.fadeCurve();
      if (this.hoverAlpha <= 0.0F) {
        this.fadeEntry = null;
        this.fadingOut = false;
        return;
      }
      shown = this.fadeEntry;
    }
    // Colour of the hovered teleport: blue balloon lights up blue, spawn red.
    this.fillColor = (HOVER_ALPHA << 24) | shown.rgb();
    this.rimTint = mixRgb(shown.rgb(), 0xFFFFFF, 0.45);
    double[] bounds = this.sectorBounds(shown);
    double r0 = HIT_INNER;
    double r1 = this.hitRadius();
    // Normals of the two radial edges: distance to them fades the sector sides.
    double a0 = Math.toRadians(bounds[0]);
    double a1 = Math.toRadians(bounds[1]);
    double n0x = -Math.sin(a0);
    double n0y = Math.cos(a0);
    double n1x = -Math.sin(a1);
    double n1y = Math.cos(a1);
    int steps = Math.max(2, (int) Math.ceil((bounds[1] - bounds[0]) / 2.0));
    double[][] poly = new double[(steps + 1) * 2][];
    int n = 0;
    for (int i = 0; i <= steps; i++) {
      double rad = Math.toRadians(bounds[0] + (bounds[1] - bounds[0]) * i / (double) steps);
      poly[n++] = new double[] {this.radialX + Math.cos(rad) * r0,
          this.radialY + Math.sin(rad) * r0};
    }
    for (int i = steps; i >= 0; i--) {
      double rad = Math.toRadians(bounds[0] + (bounds[1] - bounds[0]) * i / (double) steps);
      poly[n++] = new double[] {this.radialX + Math.cos(rad) * r1,
          this.radialY + Math.sin(rad) * r1};
    }
    double minY = Double.MAX_VALUE;
    double maxY = -Double.MAX_VALUE;
    for (double[] p : poly) {
      minY = Math.min(minY, p[1]);
      maxY = Math.max(maxY, p[1]);
    }
    double[] xs = new double[poly.length];
    int px = HOVER_PIXEL;
    int rowEnd = (int) Math.ceil(maxY / px) * px;
    for (int by = (int) Math.floor(minY / px) * px; by < rowEnd; by += px) {
      double scan = by + px / 2.0;
      int count = 0;
      for (int i = 0; i < poly.length; i++) {
        double[] a = poly[i];
        double[] b = poly[(i + 1) % poly.length];
        if ((a[1] <= scan) == (b[1] <= scan)) {
          continue;
        }
        xs[count++] = a[0] + (scan - a[1]) * (b[0] - a[0]) / (b[1] - a[1]);
      }
      java.util.Arrays.sort(xs, 0, count);
      for (int i = 0; i + 1 < count; i += 2) {
        this.drawHoverBand(g, by, xs[i], xs[i + 1], FILL_INNER, r1, n0x, n0y, n1x, n1y);
      }
    }
  }

  /**
   * One row of hover pixels. Coverage comes from the arcs and the radial edges,
   * is quantised to a few alpha steps, jittered by a stable per-pixel hash and
   * lifted by the rim light near the border. Neighbours of equal colour go out
   * as one fill.
   */
  private void drawHoverBand(GuiGraphicsExtractor g, int by, double left, double right,
      double r0, double r1, double n0x, double n0y, double n1x, double n1y) {
    int px = HOVER_PIXEL;
    int xStart = (int) Math.floor(left / px) * px;
    int xEnd = (int) Math.ceil(right / px) * px;
    int runStart = -1;
    int runColor = 0;
    for (int x = xStart; x <= xEnd; x += px) {
      int color = x < xEnd ? this.hoverColor(x, by, r0, r1, n0x, n0y, n1x, n1y) : 0;
      if (color == runColor) {
        continue;
      }
      if (runStart >= 0) {
        g.fill(runStart, by, x, by + px, runColor);
      }
      runStart = color == 0 ? -1 : x;
      runColor = color;
    }
  }

  /** Colour of the hover pixel whose top-left corner is (bx, by). */
  private int hoverColor(int bx, int by, double r0, double r1,
      double n0x, double n0y, double n1x, double n1y) {
    double px = HOVER_PIXEL;
    double dx = bx + px / 2.0 - this.radialX;
    double dy = by + px / 2.0 - this.radialY;
    double dist = Math.sqrt(dx * dx + dy * dy);
    double edge = Math.min(Math.abs(dx * n0x + dy * n0y), Math.abs(dx * n1x + dy * n1y));
    double coverage = Math.min(1.0, edge / EDGE_RAMP);
    coverage = Math.min(coverage, (r1 - dist) / OUTER_RAMP);
    coverage = Math.min(coverage, (dist - r0) / INNER_RAMP);
    if (coverage <= 0.0) {
      return 0;
    }
    // Pixel silhouette: a few coarse alpha steps instead of a vector ramp.
    coverage = Math.round(Math.min(1.0, coverage) * ALPHA_STEPS) / ALPHA_STEPS;
    if (coverage <= 0.0) {
      return 0;
    }
    int hash = pixelHash(bx / HOVER_PIXEL, by / HOVER_PIXEL);
    int fill = this.fillColor;
    int alpha = (int) Math.round(((fill >>> 24) & 0xFF) * coverage)
        + (int) Math.round(((hash & 0xFF) - 127.5) / 127.5 * NOISE_ALPHA);
    int rgb = fill & 0xFFFFFF;
    // Rim light: a smooth sheen standing back from the arc. It is added,
    // never stamped over the fill, so the edge keeps its soft falloff.
    // Distance to the nearest border of any kind: an arc or a radial edge.
    double border = Math.min(Math.min(r1 - dist, dist - r0), edge);
    double rim = Math.max(0.0, Math.min(1.0, 1.0 - border / RIM_PX));
    rim = rim * rim * (3.0 - 2.0 * rim);
    // Fades just at the very corner where a radial edge meets an arc.
    rim *= Math.min(1.0, edge / RIM_SIDE_FADE);
    if (rim > 0.0) {
      // Not scaled by coverage: the inner arc has only a short fade, and tying
      // the sheen to it dimmed that arc into nothing.
      alpha += (int) Math.round(RIM_ALPHA * rim);
      rgb = mixRgb(rgb, this.rimTint, 0.75 * rim);
    }
    rgb = shade(rgb, (int) Math.round(
        (((hash >>> 8) & 0xFF) - 127.5) / 127.5 * NOISE_TINT));
    alpha = Math.round(alpha * this.hoverAlpha);
    alpha = Math.max(0, Math.min(255, alpha));
    if (alpha <= 2) {
      return 0;
    }
    return (alpha << 24) | (rgb & 0xFFFFFF);
  }

  /** Mixes two RGB colours; t runs from the first to the second. */
  private static int mixRgb(int from, int to, double t) {
    double k = Math.max(0.0, Math.min(1.0, t));
    int r = (int) Math.round(((from >>> 16) & 0xFF) + (((to >>> 16) & 0xFF) - ((from >>> 16) & 0xFF)) * k);
    int g = (int) Math.round(((from >>> 8) & 0xFF) + (((to >>> 8) & 0xFF) - ((from >>> 8) & 0xFF)) * k);
    int b = (int) Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * k);
    return (r << 16) | (g << 8) | b;
  }

  /** Adds a brightness delta to an RGB colour, channels clamped. */
  private static int shade(int rgb, int delta) {
    int r = Math.max(0, Math.min(255, ((rgb >>> 16) & 0xFF) + delta));
    int g = Math.max(0, Math.min(255, ((rgb >>> 8) & 0xFF) + delta));
    int b = Math.max(0, Math.min(255, (rgb & 0xFF) + delta));
    return (r << 16) | (g << 8) | b;
  }

  /** Stable per-pixel noise: the fill must not shimmer between frames. */
  private static int pixelHash(int x, int y) {
    int h = x * 374761393 + y * 668265263;
    h = (h ^ (h >>> 13)) * 1274126177;
    return h ^ (h >>> 16);
  }

  /** Angular span of the hovered button: halfway to its neighbours. */
  private double[] sectorBounds(Entry entry) {
    double[] angles = new double[this.entries.length];
    for (int i = 0; i < this.entries.length; i++) {
      angles[i] = normDeg(this.entries[i].angleDeg());
    }
    if (angles.length == 0) {
      return new double[] {0.0, 0.0};
    }
    java.util.Arrays.sort(angles);
    double self = normDeg(entry.angleDeg());
    int idx = 0;
    double best = 361.0;
    for (int i = 0; i < angles.length; i++) {
      double diff = Math.abs(angleDiff(angles[i], self));
      if (diff < best) {
        best = diff;
        idx = i;
      }
    }
    double prev = idx == 0 ? angles[angles.length - 1] - 360.0 : angles[idx - 1];
    double next = idx == angles.length - 1 ? angles[0] + 360.0 : angles[idx + 1];
    return new double[] {(prev + angles[idx]) / 2.0, (angles[idx] + next) / 2.0};
  }

  private static double normDeg(double deg) {
    double d = deg % 360.0;
    return d < 0.0 ? d + 360.0 : d;
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }

  @Override
  public void onClose() {
    if (this.minecraft != null) {
      this.minecraft.gui.setScreen(null);
    }
    // A fetch armed for this menu stops with it: the server chest and the
    // inventory swap it causes must not outlive the screen the player closed.
    com.openorigins.client.util.BackgroundMenu.cancelForClosedMenu();
    // Any screen blocks a background fetch, so the panel cannot refresh the
    // world timers it drew as "..." while it was open: ask once we are out.
    com.openorigins.client.util.OpenWorldCache.ensureWorlds();
  }

  /**
   * Invisible disc under the icons: a click anywhere in a sector runs that
   * button, and the widget path is used because it is the one the screen
   * definitely dispatches (the buttons themselves answer the same way).
   */
  private final class SectorCatcher extends net.minecraft.client.gui.components.AbstractWidget {
    SectorCatcher(int x, int y, int w, int h) {
      super(x, y, w, h, Component.empty());
    }

    @Override
    public boolean isMouseOver(double mx, double my) {
      // "Off" takes the sector clicks away with the fill; "hidden" keeps them.
      if (!TeleportMenuScreen.this.sectorClicksEnabled()) {
        return false;
      }
      return TeleportMenuScreen.this.entryAt(mx, my) != null;
    }

    @Override
    public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
      Entry entry = TeleportMenuScreen.this.entryAt(event.x(), event.y());
      if (entry != null) {
        TeleportMenuScreen.this.activate(entry, "sector");
      }
    }

    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        float partialTick) {
      com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
          () -> this.extractWidgetRenderState(graphics));
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
      int mouseX = com.openorigins.client.util.VersionCompat.mouseX(graphics);
      int mouseY = com.openorigins.client.util.VersionCompat.mouseY(graphics);
      float partialTick = com.openorigins.client.util.VersionCompat.partialTicks(graphics);
      // Nothing to draw: the hover fill and the icons are drawn elsewhere.
    }

    @Override
    protected void updateWidgetNarration(
        net.minecraft.client.gui.narration.NarrationElementOutput output) {
      this.defaultButtonNarrationText(output);
    }
  }

  private static final class PackIconButton extends AbstractButton {
    private final Identifier textureId;
    private final int texW;
    private final int texH;
    /** Optional corner badge drawn over the icon, e.g. a gear on the realm art. */
    @org.jetbrains.annotations.Nullable
    private final ServerPackIcons.LoadedIcon overlay;
    private final Runnable action;
    /** True while the cursor is anywhere in this button's sector, not just on
     *  the icon: the frame marks the whole activation area, the tooltip does
     *  not (that one stays on the icon rectangle). */
    private final java.util.function.BiPredicate<Double, Double> sectorHover;

    PackIconButton(int x, int y, int size, Component message, Identifier textureId,
        int texW, int texH, ServerPackIcons.LoadedIcon overlay, Runnable action,
        java.util.function.BiPredicate<Double, Double> sectorHover) {
      super(x, y, size, size, message);
      this.textureId = textureId;
      this.texW = texW;
      this.texH = texH;
      this.overlay = overlay;
      this.action = action;
      this.sectorHover = sectorHover;
      this.setTooltip(Tooltip.create(message));
    }

    @Override
    public void onPress(InputWithModifiers input) {
      this.action.run();
    }

    @Override
    protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
      this.defaultButtonNarrationText(output);
    }

    public void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        float partialTick) {
      com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
          () -> this.extractContents(graphics));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
      float aspect = this.texW / (float) this.texH;
      int dw = this.getWidth();
      int dh = this.getHeight();
      // Nearly square art fills the square button (the pack ships 42x38
      // panels, which would otherwise sit as a wide rectangle in the frame).
      if (aspect > 1.25F || aspect < 0.8F) {
        if (aspect >= 1.0F) {
          dh = Math.max(1, Math.round(dw / aspect));
        } else {
          dw = Math.max(1, Math.round(dh * aspect));
        }
      }
      int dx = this.getX() + (this.getWidth() - dw) / 2;
      int dy = this.getY() + (this.getHeight() - dh) / 2;
      com.openorigins.client.util.VersionCompat.blitFull(graphics, this.textureId, dx, dy, 0.0F, 0.0F, dw, dh, this.texW, this.texH, this.texW, this.texH);
      if (this.overlay != null) {
        // Bottom-right corner, with a dark plate so it reads on any backdrop.
        int badge = Math.max(12, Math.round(this.getWidth() * 0.38F));
        int bx = this.getX() + this.getWidth() - badge + 2;
        int by = this.getY() + this.getHeight() - badge + 2;
        graphics.fill(bx - 1, by - 1, bx + badge + 1, by + badge + 1, 0xC0101010);
        com.openorigins.client.util.VersionCompat.blitFull(graphics,
            this.overlay.textureId(), bx, by, 0.0F, 0.0F, badge, badge,
            this.overlay.width(), this.overlay.height(), this.overlay.width(),
            this.overlay.height());
      }
      boolean inSector = this.sectorHover != null
          && this.sectorHover.test((double) com.openorigins.client.util.VersionCompat.mouseX(graphics), (double) com.openorigins.client.util.VersionCompat.mouseY(graphics));
      if (this.isHovered() || this.isFocused() || inSector) {
        int x0 = this.getX() - 1;
        int y0 = this.getY() - 1;
        int x1 = this.getX() + this.getWidth() + 1;
        int y1 = this.getY() + this.getHeight() + 1;
        graphics.fill(x0, y0, x1, y0 + 1, 0xFFFFFFFF);
        graphics.fill(x0, y0, x0 + 1, y1, 0xFFFFFFFF);
        graphics.fill(x1 - 1, y0, x1, y1, 0xFFFFFFFF);
        graphics.fill(x0, y1 - 1, x1, y1, 0xFFFFFFFF);
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc != null) {
        String s = this.getMessage().getString();
        int tw = mc.font.width(s);
        graphics.text(mc.font, s, this.getX() + this.getWidth() / 2 - tw / 2,
            this.getY() + this.getHeight() + 3, 0xFFFFFFFF);
      }
    }
  }

  static AbstractButton makeHomeCell(
      Minecraft mc, int x, int y, int size, String name,
      Runnable teleport, Runnable delete) {
    ServerPackIcons.LoadedIcon li =
        ServerPackIcons.get(HomeInfoCache.iconPath(name)).orElse(null);
    Component tip = HomeInfoCache.tooltip(name);
    if (li != null) {
      return new HomeIconButton(x, y, size,
          Component.literal(name), li.textureId(), li.width(), li.height(), false, name, tip,
          teleport, delete);
    } else if (mc != null && mc.player != null) {
      Identifier skin = mc.player.getSkin().body().texturePath();
      return new HomeIconButton(x, y, size,
          Component.literal(name), skin, 64, 64, true, name, tip, teleport, delete);
    } else {
      return Button.builder(Component.literal(name), b -> teleport.run()).bounds(x, y, size, 20).build();
    }
  }

  static AbstractButton makePlusCell(
      int x, int y, int size, Runnable openInput) {
    ServerPackIcons.LoadedIcon li = ServerPackIcons.get(HomeInfoCache.PLUS_ICON).orElse(null);
    Component tip = Component.translatable("menu.openorigins.homes.new_hint");
    if (li != null) {
      return new HomeIconButton(x, y, size,
          Component.translatable("menu.openorigins.homes.new"), li.textureId(),
          li.width(), li.height(), false, "", tip, openInput, openInput);
    } else {
      return Button.builder(Component.translatable("menu.openorigins.homes.new"),
          b -> openInput.run()).bounds(x, y, size, 20).build();
    }
  }
}