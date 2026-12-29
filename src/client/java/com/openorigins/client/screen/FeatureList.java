package com.openorigins.client.screen;

import com.openorigins.client.ConnectionUtil;
import com.openorigins.client.OpenOriginsConfig;
import com.openorigins.client.OriginFeature;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

public class FeatureList extends ContainerObjectSelectionList<FeatureList.Entry> {
  private static final Identifier RESET_ICON =
      Identifier.fromNamespaceAndPath("openorigins", "reset");

  private static final int ROW_H = UiConstants.FEATURE_ROW_H;
  private ConfigTab jumpTab;
  private double jumpScroll;
  private double smoothTarget = Double.NaN;
  private double lastScroll = Double.NaN;
  private long lastFrameNs = 0;
  private boolean rebuildPending = false;
  private double hiY = 0;
  private double hiH = 0;
  private double hiAlpha = 0;
  private static final double HI_SPEED = 14.0;
  private static final double WHEEL_STEP = 24.0;
  private static final double SMOOTH_SPEED = 12.0;
  private static final java.util.Map<String, Boolean> EXPANDED = new java.util.HashMap<>();

  /** Live text from the config search box (trimmed, lower case, may be empty). */
  private static volatile String query = "";

  public static String query() {
    return query;
  }

  /** Sets the filter text; the config screen rebuilds the feeds afterwards. */
  public static void setQuery(String value) {
    query = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
  }

  private static boolean isExpanded(String group) {
    Boolean b = EXPANDED.get(group);
    return b == null || b;
  }

  /** Structural change (toggle, expand/collapse): rebuild entries next frame. */
  public void requestRebuild() {
    this.rebuildPending = true;
  }

  private static volatile ConfigTab spyTab;
  private static volatile java.util.function.Consumer<ConfigTab> spyListener;

  /** Called by the config screen to follow the visible section with tabs. */
  public static void setSpyListener(java.util.function.Consumer<ConfigTab> listener) {
    spyListener = listener;
    spyTab = null;
  }

  /** Section on screen at the current scroll (accumulates real row heights). */
  private ConfigTab tabAtScroll() {
    double y = 0;
    try {
      y = this.scrollAmount();
    } catch (Throwable ignored) {
    }
    ConfigTab found = null;
    double acc = 0;
    try {
      for (Entry e : this.children()) {
        if (e instanceof CategoryEntry ce) {
          for (ConfigTab t : ConfigTab.values()) {
            if (t.getCategories().contains(ce.category)) {
              found = t;
              break;
            }
          }
        }
        try {
          acc += e.getHeight();
        } catch (Throwable ignored) {
        }
        if (acc > y + 2) {
          break;
        }
      }
    } catch (Throwable ignored) {
    }
    return found;
  }

  @Override
  public void setScrollAmount(double d) {
    super.setScrollAmount(d);
    try {
      if (this.jumpTab != null) {
        double now;
        try {
          now = this.scrollAmount();
        } catch (Throwable ignored) {
          now = d;
        }
        // A programmed jump (possibly clamped): hold its highlight until the
        // user actually scrolls away, otherwise deep sections can never win.
        if (Math.abs(now - this.jumpScroll) < 8) {
          return;
        }
        this.jumpTab = null;
      }
      ConfigTab at = tabAtScroll();
      if (at != null && at != spyTab) {
        spyTab = at;
        java.util.function.Consumer<ConfigTab> listener = spyListener;
        if (listener != null) {
          listener.accept(at);
        }
      }
    } catch (Throwable ignored) {
    }
  }

  @Override
  public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
    try {
      if (scrollY == 0 || !this.isMouseOver(mouseX, mouseY)) {
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
      }
      double max;
      try {
        max = this.maxScrollAmount();
      } catch (Throwable t) {
        max = 0;
      }
      if (max <= 0) {
        return false;
      }
      double cur;
      try {
        cur = this.scrollAmount();
      } catch (Throwable t) {
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
      }
      double base = Double.isNaN(this.smoothTarget) ? cur : this.smoothTarget;
      this.smoothTarget = Math.max(0, Math.min(max, base - scrollY * WHEEL_STEP));
      this.lastScroll = cur;
      return true;
    } catch (Throwable t) {
      return false;
    }
  }

  /** 26.2/26.3 AbstractSelectionList passes the mouse coordinates as arguments. */
  public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
        () -> this.extractWidgetRenderState(graphics));
  }

  @Override
  public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
      int mouseX = com.openorigins.client.util.VersionCompat.mouseX(graphics);
      int mouseY = com.openorigins.client.util.VersionCompat.mouseY(graphics);
      float partialTick = com.openorigins.client.util.VersionCompat.partialTicks(graphics);
    long now = System.nanoTime();
    if (this.lastFrameNs == 0) {
      this.lastFrameNs = now;
    }
    double dt = Math.min(0.05, Math.max(0, (now - this.lastFrameNs) / 1_000_000_000.0));
    this.lastFrameNs = now;
    if (this.rebuildPending) {
      this.rebuildPending = false;
      try {
        this.rebuildNow();
      } catch (Throwable ignored) {
      }
    }
    try {
      double max = this.maxScrollAmount();
      if (this.scrollAmount() > max) {
        this.setScrollAmount(max);
      }
    } catch (Throwable ignored) {
    }
    this.advanceSmoothScroll(dt);
    this.advanceHoverHighlight(graphics, mouseX, mouseY, dt);
    com.openorigins.client.util.VersionCompat.superExtractWidgetRenderState(this, graphics);
    this.drawGroupTrees(graphics);
  }

  /** Subtle tree lines linking subgroup rows to the parent +/- glyph. */
  private void drawGroupTrees(GuiGraphicsExtractor graphics) {
    java.util.List<Entry> kids;
    try {
      kids = this.children();
    } catch (Throwable t) {
      return;
    }
    int n = kids.size();
    // O(n) "last in group" pass: the earlier O(n^2) pair compare grew with
    // every feature added.
    String[] groups = new String[n];
    boolean[] last = new boolean[n];
    java.util.HashSet<String> seen = new java.util.HashSet<>();
    for (int i = n - 1; i >= 0; i--) {
      String g;
      try {
        g = kids.get(i).collapseGroup();
      } catch (Throwable t) {
        g = null;
      }
      groups[i] = g;
      last[i] = g != null && !seen.contains(g);
      if (g != null) {
        seen.add(g);
      }
    }
    try {
      this.enableScissor(graphics);
    } catch (Throwable ignored) {
    }
    for (int i = 0; i < n; i++) {
      Entry e = kids.get(i);
      String group = groups[i];
      if (group == null || e.getHeight() < 4) {
        continue;
      }
      boolean groupLast = last[i];
      try {
        int lineX;
        int labelX;
        int y0 = e.getY();
        int y1 = y0 + e.getHeight();
        try {
          labelX = e.getContentX();
        } catch (Throwable t) {
          continue;
        }
        lineX = labelX - 12 - 20;
        try {
          lineX = Math.max(lineX, this.getX() + 2) + 8;
        } catch (Throwable ignored) {
          lineX += 8;
        }
        int yStart = Math.max(0, y0 - 10);
        int yEnd = groupLast ? (y0 + y1) / 2 : y1;
        int mid = (y0 + y1) / 2;
        int gray = 0xFF555555;
        graphics.fill(lineX, yStart, lineX + 1, yEnd, gray);
        graphics.fill(lineX, mid, labelX - 4, mid + 1, gray);
      } catch (Throwable ignored) {
      }
    }
    try {
      graphics.disableScissor();
    } catch (Throwable ignored) {
    }
  }
  /** Cloth-style gliding row highlight, own math, no dependency. */
  private void advanceHoverHighlight(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      double dt) {
    Entry target = null;
    try {
      if (this.isMouseOver(mouseX, mouseY)) {
        Entry e = this.getEntryAtPosition(mouseX, mouseY);
        if (e != null && !(e instanceof CategoryEntry)) target = e;
      }
    } catch (Throwable ignored) {
    }
    double wantY = 0;
    double wantH = 0;
    double wantA = 0;
    if (target != null) {
      try {
        wantY = target.getY();
        wantH = target.getHeight();
        wantA = 1;
      } catch (Throwable ignored) {
      }
    }
    if (hiH <= 0 && wantH > 0 && hiAlpha <= 0) {
      hiY = wantY;
      hiH = wantH;
    }
    double k = Math.min(1.0, dt * HI_SPEED);
    if (target != null) {
      hiY += (wantY - hiY) * k;
      hiH += (wantH - hiH) * k;
    }
    hiAlpha += (wantA - hiAlpha) * Math.min(1.0, dt * HI_SPEED * 0.8);
    if (hiAlpha < 0.02 || hiH < 2) return;
    int x0;
    int rowW;
    try {
      x0 = this.getX();
      rowW = this.getWidth();
    } catch (Throwable t) {
      return;
    }
    int a = (int) Math.round(40 * Math.max(0, Math.min(1, hiAlpha)));
    int y0 = (int) Math.round(hiY);
    int y1 = (int) Math.round(hiY + hiH);
    graphics.fill(x0, y0, x0 + rowW, y1, (a << 24) | 0xFFFFFF);
  }

  private static int animHeight(double p) {
    double e = p <= 0 ? 0 : p >= 1 ? 1
        : (p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2);
    return (int) Math.round(ROW_H * e);
  }

  private double groupOpenTarget(String group) {
    if (!query.isEmpty()) {
      // Searching: show matched sub-rows even if their group is collapsed.
      return 1;
    }
    OpenOriginsConfig cfg = OpenOriginsConfig.getInstance();
    return switch (group) {
      case "badger" ->
        cfg.isEnabled(OriginFeature.BADGER_TASK_HUD) && isExpanded("badger") ? 1 : 0;
      case "extrap" ->
        cfg.isEnabled(OriginFeature.ENTITY_EXTRAPOLATION) && isExpanded("extrap") ? 1 : 0;
      case "servers" -> !cfg.isUseHandshake() && isExpanded("servers") ? 1 : 0;
      default -> 1;
    };
  }

  /** Snaps every collapsible row to its target (open/rebuild/tab switch). */
  public void snapGroups() {
    try {
      for (Entry e : this.children()) {
        if (e.collapseGroup() != null) {
          double t = groupOpenTarget(e.collapseGroup());
          e.animProgress = t;
          try {
            e.setHeight(animHeight(t));
          } catch (Throwable ignored) {
          }
        }
      }
    } catch (Throwable ignored) {
    }
    try {
      // Heights changed: force Y re-layout now, otherwise rows below keep
      // stale positions until the next scroll event.
      this.refreshScrollAmount();
    } catch (Throwable ignored) {
    }
  }

  /** Framerate-independent glide toward the wheel target (softer than Cloth). */
  private void advanceSmoothScroll(double dt) {
    double cur;
    try {
      cur = this.scrollAmount();
    } catch (Throwable t) {
      return;
    }
    if (Double.isNaN(this.smoothTarget)) {
      this.lastScroll = cur;
      return;
    }
    if (!Double.isNaN(this.lastScroll) && Math.abs(cur - this.lastScroll) > 0.75) {
      // Scrollbar drag, key scroll or a programmed jump moved us: yield.
      this.smoothTarget = Double.NaN;
      this.lastScroll = cur;
      return;
    }
    double diff = this.smoothTarget - cur;
    if (Math.abs(diff) < 0.5) {
      try {
        this.setScrollAmount(this.smoothTarget);
      } catch (Throwable ignored) {
      }
      this.smoothTarget = Double.NaN;
      try {
        this.lastScroll = this.scrollAmount();
      } catch (Throwable ignored) {
      }
      return;
    }
    double next = cur + diff * (1.0 - Math.exp(-dt * SMOOTH_SPEED));
    try {
      this.setScrollAmount(next);
    } catch (Throwable ignored) {
      this.smoothTarget = Double.NaN;
      return;
    }
    try {
      this.lastScroll = this.scrollAmount();
    } catch (Throwable ignored) {
    }
  }

  public FeatureList(Minecraft minecraft, int width, int contentHeight, int headerHeight,
      ConfigTab tab) {
    super(minecraft, width, contentHeight, headerHeight, ROW_H);
    for (Entry e : buildFeed()) {
      this.addEntry(e);
    }
    this.snapGroups();
  }

  private static String groupFor(OriginFeature feature) {
    if (feature == OriginFeature.BADGER_TASK_HUD) {
      return "badger";
    }
    if (feature == OriginFeature.ENTITY_EXTRAPOLATION) {
      return "extrap";
    }
    return null;
  }

  /**
   * Full feed in order. Hidden group children are omitted entirely (not
   * zero-height), so scrollbar, spy and scroll math stay exact.
   */
  private java.util.List<Entry> buildFeed() {
    java.util.List<Entry> out = new java.util.ArrayList<>();    // Single feed: every tab page contains all sections; the opener tab only
    // decides the initial scroll position (tabs teleport, nothing is hidden).
    for (ConfigTab t : ConfigTab.values()) {
      for (com.openorigins.client.FeatureCategory category : t.getCategories()) {
        out.add(new CategoryEntry(this, category));
      for (OriginFeature feature : OriginFeature.values()) {
        if (feature.getCategory() == category) {
          if (feature.isHidden()) {
            continue;
          }
          out.add(new FeatureEntry(this, feature, groupFor(feature)));
          if (feature == OriginFeature.BADGER_TASK_HUD) {
            CycleRow posRow = new CycleRow(this, "config.openorigins.position",
                "config.openorigins.hud_position_hint", FeatureList::customizeLabel,
                FeatureList::openPositionEditor,
                () -> {
                  OpenOriginsConfig.getInstance().setBadgerHudCorner(
                      OpenOriginsConfig.HudCorner.TOP_LEFT);
                  OpenOriginsConfig.getInstance().setBadgerHudOffset(4, 4);
                },
                () -> OpenOriginsConfig.getInstance().getBadgerHudCorner()
                    == OpenOriginsConfig.HudCorner.TOP_LEFT
                    && OpenOriginsConfig.getInstance().getBadgerHudDX() == 4
                    && OpenOriginsConfig.getInstance().getBadgerHudDY() == 4);
            posRow.setCollapseGroup("badger");
            posRow.setSuffix(FeatureList::positionSuffix);
            out.add(posRow);
            ToggleRow backdropRow = new ToggleRow(this, "config.openorigins.badger_backdrop",
                "config.openorigins.badger_backdrop_hint",
                () -> OpenOriginsConfig.getInstance().isBadgerHudBackdrop(),
                () -> OpenOriginsConfig.getInstance().setBadgerHudBackdrop(
                    !OpenOriginsConfig.getInstance().isBadgerHudBackdrop()),
                true, v -> OpenOriginsConfig.getInstance().setBadgerHudBackdrop(v));
            backdropRow.setCollapseGroup("badger");
            out.add(backdropRow);
          }
          if (feature == OriginFeature.ENTITY_EXTRAPOLATION) {
            StepperRow extrapRow = new StepperRow(this, "config.openorigins.extrap_ms",
                "config.openorigins.extrap_ms_hint", 0, 1000,
                () -> OpenOriginsConfig.getInstance().getExtrapMs(),
                v -> OpenOriginsConfig.getInstance().setExtrapMs(v), 150);
            extrapRow.setCollapseGroup("extrap");
            out.add(extrapRow);
          }
        }
      }
      if (category == com.openorigins.client.FeatureCategory.SERVERS) {
        addServerRows(out);
      }
      if (category == com.openorigins.client.FeatureCategory.UI) {
        out.add(new ToggleRow(this, "config.openorigins.title_join_button",
            "config.openorigins.title_join_button_hint",
            () -> OpenOriginsConfig.getInstance().isTitleJoinButton(),
            () -> OpenOriginsConfig.getInstance().setTitleJoinButton(
                !OpenOriginsConfig.getInstance().isTitleJoinButton()),
            true, v -> OpenOriginsConfig.getInstance().setTitleJoinButton(v)));
        out.add(new ToggleRow(this, "config.openorigins.pause_config_button",
            "config.openorigins.pause_config_button_hint",
            () -> OpenOriginsConfig.getInstance().isPauseConfigButton(),
            () -> OpenOriginsConfig.getInstance().setPauseConfigButton(
                !OpenOriginsConfig.getInstance().isPauseConfigButton()),
            true, v -> OpenOriginsConfig.getInstance().setPauseConfigButton(v)));
        out.add(new ToggleRow(this, "config.openorigins.ah_auto_expand",
            "config.openorigins.ah_auto_expand_hint",
            () -> OpenOriginsConfig.getInstance().isAhAutoExpand(),
            () -> OpenOriginsConfig.getInstance().setAhAutoExpand(
                !OpenOriginsConfig.getInstance().isAhAutoExpand()),
            true, v -> OpenOriginsConfig.getInstance().setAhAutoExpand(v)));
        CycleRow parseRow = new CycleRow(this, "config.openorigins.homes_parse",
            "config.openorigins.homes_parse_hint",
            () -> net.minecraft.network.chat.Component.translatable(
                "config.openorigins.homes_parse."
                    + OpenOriginsConfig.getInstance().getHomeParseMode().name()
                        .toLowerCase(java.util.Locale.ROOT)).getString(),
            () -> OpenOriginsConfig.getInstance().cycleHomeParseMode(),
            () -> OpenOriginsConfig.getInstance().setHomeParseMode(
                OpenOriginsConfig.HomeParseMode.BACKGROUND),
            () -> OpenOriginsConfig.getInstance().getHomeParseMode()
                == OpenOriginsConfig.HomeParseMode.BACKGROUND);
        // Same colours as the on/off switches: green default, amber middle,
        // red needs the refresh buttons.
        parseRow.withValueStyle(() -> switch (OpenOriginsConfig.getInstance().getHomeParseMode()) {
          case BACKGROUND -> net.minecraft.ChatFormatting.GREEN;
          case MENU_ONLY -> net.minecraft.ChatFormatting.GOLD;
          case MANUAL -> net.minecraft.ChatFormatting.RED;
        });
        out.add(parseRow);
        out.add(new StepperRow(this, "config.openorigins.max_slots",
            "config.openorigins.capacity_hint",
            () -> OpenOriginsConfig.getInstance().getHomeCapacity(),
            v -> OpenOriginsConfig.getInstance().setHomeCapacity(v), 5,
            com.openorigins.client.util.HomeLayout.STEPS));
        out.add(new ToggleRow(this, "config.openorigins.homes_fit",
            "config.openorigins.homes_fit_hint",
            () -> OpenOriginsConfig.getInstance().isHomeFitIcons(),
            () -> OpenOriginsConfig.getInstance().setHomeFitIcons(
                !OpenOriginsConfig.getInstance().isHomeFitIcons()),
            true, v -> OpenOriginsConfig.getInstance().setHomeFitIcons(v)));
        out.add(new StepperRow(this, "config.openorigins.command_gap",
            "config.openorigins.command_gap_hint", 0, 5000,
            () -> OpenOriginsConfig.getInstance().getCommandGapMs(),
            v -> OpenOriginsConfig.getInstance().setCommandGapMs(v), 250, 10));
        CycleRow fillRow = new CycleRow(this, "config.openorigins.radial_fill",
            "config.openorigins.radial_fill_hint",
            () -> OpenOriginsConfig.getInstance().getRadialFill().name(),
            () -> OpenOriginsConfig.getInstance().cycleRadialFill(),
            () -> OpenOriginsConfig.getInstance()
                .setRadialFill(OpenOriginsConfig.RadialFill.ON),
            () -> OpenOriginsConfig.getInstance().getRadialFill()
                == OpenOriginsConfig.RadialFill.ON);
        // Same colours as the on/off switches: green on, amber hidden, red off.
        fillRow.withValueStyle(() -> switch (OpenOriginsConfig.getInstance().getRadialFill()) {
          case ON -> net.minecraft.ChatFormatting.GREEN;
          case HIDDEN -> net.minecraft.ChatFormatting.GOLD;
          case OFF -> net.minecraft.ChatFormatting.RED;
        });
        out.add(fillRow);
      }
      if (category == com.openorigins.client.FeatureCategory.MISC) {
        out.add(new CycleRow(this, "config.openorigins.scan_key",
            "config.openorigins.scan_key_hint",
            () -> com.openorigins.client.HotkeyFeatures.isScanCaptureArmed() ? "..."
                : com.openorigins.client.HotkeyFeatures.scanKeyName(),
            () -> com.openorigins.client.HotkeyFeatures.beginScanCapture(),
            () -> {
              OpenOriginsConfig.getInstance().resetScanKey();
              com.openorigins.client.HotkeyFeatures.reloadScanKey();
            },
            () -> OpenOriginsConfig.getInstance().isScanKeyDefault()));
        for (com.openorigins.client.HotkeyFeatures.Hotkey h
            : com.openorigins.client.HotkeyFeatures.debugHotkeys()) {
          out.add(new CycleRow(this, h.labelKey(), h.labelKey() + ".hint",
              () -> com.openorigins.client.HotkeyFeatures.isCapturing(h.mapping()) ? "..."
                  : com.openorigins.client.HotkeyFeatures.keyName(h.mapping()),
              () -> com.openorigins.client.HotkeyFeatures.beginCapture(h.mapping()),
              () -> h.mapping().setKey(h.mapping().getDefaultKey()),
              () -> h.mapping().isDefault()));
        }
        out.add(new CycleRow(this, "config.openorigins.clear_caches",
            "config.openorigins.clear_caches_hint",
            () -> net.minecraft.network.chat.Component.translatable(
                com.openorigins.client.util.DebugCaches.justCleared()
                    ? "config.openorigins.clear_caches_done"
                    : "config.openorigins.clear_caches_btn").getString(),
            com.openorigins.client.util.DebugCaches::clearAll));
      }
      }
    }
    return filterFeed(out);
  }

  /**
   * Search filter: keeps matching rows, the section headers they belong to and
   * the dependent sub-rows of a matched parent (position, backdrop, servers).
   * One feed per page, so one filter serves every tab.
   */
  private static java.util.List<Entry> filterFeed(java.util.List<Entry> feed) {
    if (query.isEmpty()) {
      return feed;
    }
    java.util.Set<String> groups = new java.util.HashSet<>();
    for (Entry e : feed) {
      String group = e.collapseGroup();
      if (group != null && e.searchText().toLowerCase(java.util.Locale.ROOT).contains(query)) {
        groups.add(group);
      }
    }
    java.util.List<Entry> out = new java.util.ArrayList<>();
    Entry pendingHeader = null;
    for (Entry e : feed) {
      if (e instanceof CategoryEntry) {
        pendingHeader = e;
        continue;
      }
      boolean keep = e.searchText().toLowerCase(java.util.Locale.ROOT).contains(query)
          || (e.collapseGroup() != null && groups.contains(e.collapseGroup()));
      if (!keep) {
        continue;
      }
      if (pendingHeader != null) {
        out.add(pendingHeader);
        pendingHeader = null;
      }
      out.add(e);
    }
    return out;
  }

  /** Rows fit the list: wide enough for long labels, never wider (scissor). */
  @Override
  public int getRowWidth() {
    try {
      return Math.max(UiConstants.ROW_W_MIN, Math.min(UiConstants.ROW_W_MAX, this.getWidth() - 24));
    } catch (Throwable t) {
      return 340;
    }
  }

  /** Jumps the feed to the section a tab points at (real row heights, not estimates). */
  public void scrollToSection(ConfigTab tab) {
    this.smoothTarget = Double.NaN;
    try {
      for (com.openorigins.client.FeatureCategory category : tab.getCategories()) {
        int px = 0;
        for (Entry e : this.children()) {
          if (e instanceof CategoryEntry ce && ce.category == category) {
            this.jumpTab = tab;
            this.setScrollAmount(px);
            try {
              this.jumpScroll = this.scrollAmount();
            } catch (Throwable ignored) {
              this.jumpScroll = px;
            }
            spyTab = tab;
            java.util.function.Consumer<ConfigTab> listener = spyListener;
            if (listener != null) {
              listener.accept(tab);
            }
            return;
          }
          try {
            px += e.getHeight();
          } catch (Throwable ignored) {
          }
        }
      }
    } catch (Throwable ignored) {
    }
  }

  /**
   * Full feed rebuild with scroll anchored to the top visible row, so
   * collapsing a group above the viewport does not jump the view.
   */
  public void rebuildNow() {
    double top = 0;
    try {
      top = this.scrollAmount();
    } catch (Throwable ignored) {
    }
    String anchor = null;
    double anchorOff = 0;
    try {
      double acc = 0;
      for (Entry e : this.children()) {
        double h = ROW_H;
        try {
          h = e.getHeight();
        } catch (Throwable ignored) {
        }
        if (acc + h > top + 1) {
          anchor = e.key();
          anchorOff = top - acc;
          break;
        }
        acc += h;
      }
    } catch (Throwable ignored) {
    }
    try {
      this.replaceEntries(buildFeed());
    } catch (Throwable t) {
      return;
    }
    this.snapGroups();
    try {
      if (anchor != null) {
        double acc = 0;
        for (Entry e : this.children()) {
          if (anchor.equals(e.key())) {
            this.setScrollAmount(acc + anchorOff);
            break;
          }
          try {
            acc += e.getHeight();
          } catch (Throwable ignored) {
          }
        }
      } else {
        this.setScrollAmount(top);
      }
    } catch (Throwable ignored) {
    }
    this.refreshEntries();
  }

  private void addServerRows(java.util.List<Entry> out) {
    out.add(new ServerInfoRow(this));
    out.add(new ToggleRow(this, "config.openorigins.use_handshake",
        "config.openorigins.use_handshake_hint",
        () -> OpenOriginsConfig.getInstance().isUseHandshake(),
        () -> {
          OpenOriginsConfig.getInstance().setUseHandshake(
              !OpenOriginsConfig.getInstance().isUseHandshake());
          this.refreshEntries();
        },
        true,
        v -> {
          OpenOriginsConfig.getInstance().setUseHandshake(v);
          this.refreshEntries();
        }, "servers", () -> !OpenOriginsConfig.getInstance().isUseHandshake()));
    for (String s : OpenOriginsConfig.getInstance().getServers()) {
      out.add(new ServerRow(this, s));
    }
    out.add(new ServerAddRow(this));
  }

  private static String customizeLabel() {
    return net.minecraft.network.chat.Component.translatable("config.openorigins.customize")
        .getString();
  }

  private static net.minecraft.network.chat.Component positionSuffix() {
    OpenOriginsConfig cfg = OpenOriginsConfig.getInstance();
    String key = cfg.getBadgerHudCorner().name() + "|" + cfg.getBadgerHudDX()
        + "," + cfg.getBadgerHudDY();
    if (!key.equals(posSuffixKey)) {
      String corner = net.minecraft.network.chat.Component.translatable(
          "config.openorigins.corner." + cfg.getBadgerHudCorner().name().toLowerCase()).getString();
      posSuffix = net.minecraft.network.chat.Component.literal(
          " (" + corner + " " + cfg.getBadgerHudDX() + ", " + cfg.getBadgerHudDY() + ")")
          .withStyle(net.minecraft.ChatFormatting.GRAY);
      posSuffixKey = key;
    }
    return posSuffix;
  }

  private static volatile String posSuffixKey = "";
  private static volatile net.minecraft.network.chat.Component posSuffix;

  private static void openPositionEditor() {
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    if (mc == null) return;
    net.minecraft.client.gui.screens.Screen parent = mc.gui.screen();
    mc.gui.setScreen(new HudPositionScreen(parent));
  }

  public void refreshEntries() {
    this.children().forEach(FeatureList.Entry::refreshEntry);
    this.snapGroups();
  }

  public abstract static class Entry extends ContainerObjectSelectionList.Entry<Entry> {
    private String collapseGroup;
    private double animProgress = 1.0;

    public abstract void refreshEntry();

    /** Text the search box matches against ("" when the row is not searchable). */
    public String searchText() {
      return "";
    }

    /** Stable id used to anchor the scroll across feed rebuilds. */
    public String key() {
      return "entry";
    }

    /** Dependent-subgroup id, or null for static rows. */
    public String collapseGroup() {
      return this.collapseGroup;
    }

    public void setCollapseGroup(String group) {
      this.collapseGroup = group;
    }

    public boolean isCollapsed() {
      return this.collapseGroup != null && this.animProgress <= 0.0 && query.isEmpty();
    }

    /** Extra clickable gutter left of the row (group +/- glyph). */
    public int gutterWidth() {
      return 0;
    }

    /** 26.4 content draw; the old-version entry method forwards here. */
    public abstract void extractContent(GuiGraphicsExtractor graphics, boolean hovered);

    /** 26.2/26.3 AbstractSelectionList.Entry draws with mouse and partial tick. */
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
          () -> this.extractContent(graphics, hovered));
    }

    /** Subgroup children indent automatically. */
    public static final int GROUP_INDENT = 12;

    @Override
    public int getContentX() {
      int x = super.getContentX();
      try {
        if (this.collapseGroup != null) {
          x += GROUP_INDENT;
        }
      } catch (Throwable ignored) {
      }
      return x;
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
      if (super.isMouseOver(mouseX, mouseY)) {
        return true;
      }
      int gutter = gutterWidth();
      if (gutter <= 0) {
        return false;
      }
      try {
        return mouseX >= this.getX() - gutter - 4 && mouseX < this.getX()
            && mouseY >= this.getY() && mouseY < this.getY() + this.getHeight();
      } catch (Throwable t) {
        return false;
      }
    }
  }

  public static class CategoryEntry extends Entry {    private final FeatureList list;
    private final com.openorigins.client.FeatureCategory category;

    public CategoryEntry(FeatureList list, com.openorigins.client.FeatureCategory category) {
      this.list = list;
      this.category = category;
    }

    public void refreshEntry() {
    }

    @Override
    public String key() {
      return "cat:" + this.category.name();
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
      boolean experimental =
          this.category == com.openorigins.client.FeatureCategory.EXPERIMENTAL;
      Component name = Component.translatable(this.category.getTranslationKey())
          .withStyle(experimental ? net.minecraft.ChatFormatting.YELLOW
              : net.minecraft.ChatFormatting.WHITE,
              net.minecraft.ChatFormatting.BOLD);
      int w = font.width(name);
      int rowW = this.list.getRowRight() - this.getContentX();
      graphics.text(font, name, this.getContentX() + (rowW - w) / 2,
          this.getContentYMiddle() - 4, 0xFFFFFFFF);
    }

    @Override
    public List<? extends GuiEventListener> children() {
      return List.of();
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
      return List.of();
    }
  }

  /** Shared layout for rows shaped like: label left, optional group +/- glyph
   *  in the gutter, right-aligned value toggle + reset sprite. FeatureEntry
   *  and ToggleRow previously duplicated ~60 layout lines here. */
  public abstract static class ToggleRowBase extends Entry {
    protected final FeatureList list;
    protected final Button mainButton;
    protected final Button resetButton;
    protected final GlyphToggleButton expandButton;

    protected ToggleRowBase(FeatureList list, Button mainButton, Button resetButton,
        GlyphToggleButton expandButton) {
      this.list = list;
      this.mainButton = mainButton;
      this.resetButton = resetButton;
      this.expandButton = expandButton;
    }

    /** Row label component (feature name or translatable key). */
    protected abstract net.minecraft.network.chat.Component label();

    @Override
    public String searchText() {
      return this.label().getString();
    }

    /** Group +/- glyph factory shared by both row flavors. */
    protected static GlyphToggleButton groupExpand(String group, FeatureList list) {
      if (group == null) {
        return null;
      }
      return new GlyphToggleButton(() -> {
        EXPANDED.put(group, !isExpanded(group));
        list.refreshEntries();
      }, Component.translatable("config.openorigins.expand"));
    }

    /** Right-aligned reset sprite shared by both row flavors. */
    protected static Button resetButton(FeatureList list, Runnable action) {
      return com.openorigins.client.util.VersionCompat.builderWidth(SpriteIconButton.builder(
          Component.translatable("config.openorigins.reset_row"), b -> {
        action.run();
        list.refreshEntries();
      }, true), 20).sprite(RESET_ICON, 8, 8).withTootip().build();
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      if (this.isCollapsed()) {
        return;
      }
      this.resetButton.setX(this.list.getRowRight() - this.resetButton.getWidth());
      this.resetButton.setY(this.getContentY());
      this.mainButton.setX(this.resetButton.getX() - 4 - this.mainButton.getWidth());
      this.mainButton.setY(this.getContentY());
      int labelX = this.getContentX();
      if (this.expandButton != null) {
        int gx = labelX - 20;
        try {
          int minGx = this.list.getX() + 2;
          if (gx < minGx) {
            labelX += minGx - gx;
            gx = minGx;
          }
        } catch (Throwable ignored) {
        }
        this.expandButton.setX(gx);
        this.expandButton.setY(this.getContentY());
        com.openorigins.client.util.VersionCompat.renderWidget(this.expandButton, graphics);
      }
      com.openorigins.client.util.VersionCompat.renderWidget(this.mainButton, graphics);
      com.openorigins.client.util.VersionCompat.renderWidget(this.resetButton, graphics);
      net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
      graphics.text(font, this.label(), labelX, this.getContentYMiddle() - 4, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() == com.openorigins.client.util.VersionCompat.mouseRight()
          && this.expandButton != null && this.collapseGroup() != null) {
        EXPANDED.put(this.collapseGroup(), !isExpanded(this.collapseGroup()));
        this.list.refreshEntries();
        return true;
      }
      return super.mouseClicked(event, doubleClick);
    }

    @Override
    public List<? extends GuiEventListener> children() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.expandButton != null) {
        return List.of(this.expandButton, this.mainButton, this.resetButton);
      }
      return List.of(this.mainButton, this.resetButton);
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.expandButton != null) {
        return List.of(this.expandButton, this.mainButton, this.resetButton);
      }
      return List.of(this.mainButton, this.resetButton);
    }
  }

  public static class FeatureEntry extends ToggleRowBase {
    private final OriginFeature feature;
    private final String group;

    public FeatureEntry(FeatureList list, OriginFeature feature, String group) {
      super(list, featureToggle(list, feature), featureReset(list, feature),
          groupExpand(group, list));
      this.feature = feature;
      this.group = group;
      this.refreshEntry();
    }

    private static Button featureToggle(FeatureList list, OriginFeature feature) {
      return Button.builder(Component.empty(), button -> {
        OpenOriginsConfig config = OpenOriginsConfig.getInstance();
        config.setEnabled(feature, !config.isEnabled(feature));
        if (feature == com.openorigins.client.OriginFeature.ENHANCED_COSMETICS) {
          com.openorigins.client.util.NativeToast.show(Component.literal("OpenOrigins"),
              Component.translatable("config.openorigins.reconnect_note"));
        }
        list.refreshEntries();
      }).bounds(0, 0, 100, 20)
          .tooltip(net.minecraft.client.gui.components.Tooltip.create(
              featureTooltip(feature)))
          .build();
    }

    private static Button featureReset(FeatureList list, OriginFeature feature) {
      return resetButton(list, () -> {
        OpenOriginsConfig config = OpenOriginsConfig.getInstance();
        config.setEnabled(feature, feature.getDefaultValue());
      });
    }

    public void refreshEntry() {
      boolean on = OpenOriginsConfig.getInstance().isEnabled(this.feature);
      this.mainButton.setMessage(Component.translatable(on ? "options.on" : "options.off")
          .withStyle(on ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
      this.resetButton.active = on != this.feature.getDefaultValue();
      if (this.expandButton != null) {
        boolean exp = isExpanded(this.group);
        this.expandButton.setMessage(Component.literal(exp ? "-" : "+"));
        this.expandButton.setTooltip(Tooltip.create(Component.translatable(
            exp ? "config.openorigins.collapse" : "config.openorigins.expand")));
        this.expandButton.active = on;
      }
    }

    @Override
    public String key() {
      return "feat:" + this.feature.name();
    }

    @Override
    public int gutterWidth() {
      return this.group != null ? 24 : 0;
    }

    private static Component featureTooltip(OriginFeature feature) {
      Component desc = Component.translatable(feature.getDescriptionKey());
      if (feature == OriginFeature.HELMET_COSMETIC_SLOT
          || feature == OriginFeature.ENTITY_EXTRAPOLATION
          || feature == OriginFeature.AH_PRICE_DB) {
        return desc.copy().append("\n")
            .append(Component.translatable("label.openorigins.experimental")
                .withStyle(net.minecraft.ChatFormatting.YELLOW))
            .append("\n")
            .append(Component.translatable(
                "feature.openorigins." + feature.name().toLowerCase() + ".hint")
                .withStyle(net.minecraft.ChatFormatting.ITALIC));
      }
      return desc;
    }

    @Override
    protected Component label() {
      return Component.literal(this.feature.getName());
    }

    @Override
    public String searchText() {
      return this.feature.getName() + " "
          + Component.translatable(this.feature.getDescriptionKey()).getString();
    }
  }

  /** Label left, green/red ON/OFF toggle right. */
  public static class ToggleRow extends ToggleRowBase {
    private final String labelKey;
    private final String tooltipKey;
    private final java.util.function.BooleanSupplier get;
    private final Runnable onPress;
    private final boolean defaultValue;
    private final java.util.function.Consumer<Boolean> set;
    private final String group;
    private final java.util.function.BooleanSupplier groupActive;

    public ToggleRow(FeatureList list, String labelKey, String tooltipKey,
        java.util.function.BooleanSupplier get, Runnable onPress) {
      this(list, labelKey, tooltipKey, get, onPress, false, v -> {}, null, null);
    }

    public ToggleRow(FeatureList list, String labelKey, String tooltipKey,
        java.util.function.BooleanSupplier get, Runnable onPress,
        boolean defaultValue, java.util.function.Consumer<Boolean> set) {
      this(list, labelKey, tooltipKey, get, onPress, defaultValue, set, null, null);
    }

    public ToggleRow(FeatureList list, String labelKey, String tooltipKey,
        java.util.function.BooleanSupplier get, Runnable onPress,
        boolean defaultValue, java.util.function.Consumer<Boolean> set,
        String group, java.util.function.BooleanSupplier groupActive) {
      super(list, featureButton(labelKey, tooltipKey, get, onPress, list),
          buildReset(list, defaultValue, set), groupExpand(group, list));
      this.labelKey = labelKey;
      this.tooltipKey = tooltipKey;
      this.get = get;
      this.onPress = onPress;
      this.defaultValue = defaultValue;
      this.set = set;
      this.group = group;
      this.groupActive = groupActive;
      this.refreshEntry();
    }

    private static Button featureButton(String labelKey, String tooltipKey,
        java.util.function.BooleanSupplier get, Runnable onPress, FeatureList list) {
      return Button.builder(Component.empty(), b -> {
        onPress.run();
        list.refreshEntries();
      }).bounds(0, 0, 100, 20)
          .tooltip(net.minecraft.client.gui.components.Tooltip.create(
              Component.translatable(tooltipKey)))
          .build();
    }

    private static Button buildReset(FeatureList list, boolean defaultValue,
        java.util.function.Consumer<Boolean> set) {
      return resetButton(list, () -> set.accept(defaultValue));
    }

    public void refreshEntry() {
      boolean on = this.get.getAsBoolean();
      this.mainButton.setMessage(Component.translatable(on ? "options.on" : "options.off")
          .withStyle(on ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
      this.resetButton.active = on != this.defaultValue;
      if (this.expandButton != null) {
        boolean exp = isExpanded(this.group);
        this.expandButton.setMessage(Component.literal(exp ? "-" : "+"));
        this.expandButton.setTooltip(Tooltip.create(Component.translatable(
            exp ? "config.openorigins.collapse" : "config.openorigins.expand")));
        this.expandButton.active = this.groupActive == null || this.groupActive.getAsBoolean();
      }
    }

    @Override
    public String key() {
      return "toggle:" + this.labelKey;
    }

    @Override
    public int gutterWidth() {
      return this.group != null ? 24 : 0;
    }

    @Override
    protected Component label() {
      return Component.translatable(this.labelKey);
    }
  }

  /** Label left, single value button right (cycles on click). */
  public static class CycleRow extends Entry {
    private final FeatureList list;
    private final String labelKey;
    private final String tooltipKey;
    private final java.util.function.Supplier<String> value;
    private final Runnable cycle;
    private final Button button;
    private final Runnable reset;
    private final java.util.function.BooleanSupplier isDefault;
    private final Button resetButton;
    private java.util.function.Supplier<net.minecraft.network.chat.Component> suffix;
    /** Optional colour of the value text: green for on, red for off, and so on. */
    private java.util.function.Supplier<net.minecraft.ChatFormatting> valueStyle;

    public CycleRow(FeatureList list, String labelKey, String tooltipKey,
        java.util.function.Supplier<String> value, Runnable cycle) {
      this(list, labelKey, tooltipKey, value, cycle, null, () -> true);
    }

    public CycleRow(FeatureList list, String labelKey, String tooltipKey,
        java.util.function.Supplier<String> value, Runnable cycle,
        Runnable reset, java.util.function.BooleanSupplier isDefault) {
      this.list = list;
      this.labelKey = labelKey;
      this.tooltipKey = tooltipKey;
      this.value = value;
      this.cycle = cycle;
      this.reset = reset;
      this.isDefault = isDefault;
      this.button = Button.builder(Component.empty(), b -> {
        this.cycle.run();
        this.list.refreshEntries();
      }).bounds(0, 0, 100, 20)
          .tooltip(net.minecraft.client.gui.components.Tooltip.create(
              Component.translatable(this.tooltipKey)))
          .build();
      this.resetButton = com.openorigins.client.util.VersionCompat.builderWidth(SpriteIconButton.builder(
          Component.translatable("config.openorigins.reset_row"), b -> {
        if (this.reset != null) {
          this.reset.run();
        }
        this.list.refreshEntries();
      }, true), 20).sprite(RESET_ICON, 8, 8).withTootip().build();
      this.refreshEntry();
    }

    public void refreshEntry() {
      net.minecraft.network.chat.MutableComponent text =
          Component.literal(this.value.get());
      net.minecraft.ChatFormatting style =
          this.valueStyle == null ? null : this.valueStyle.get();
      this.button.setMessage(style == null ? text : text.withStyle(style));
      this.resetButton.active = this.reset != null && !this.isDefault.getAsBoolean();
    }

    public void setSuffix(java.util.function.Supplier<net.minecraft.network.chat.Component> suffix) {
      this.suffix = suffix;
    }

    public CycleRow withValueStyle(
        java.util.function.Supplier<net.minecraft.ChatFormatting> style) {
      this.valueStyle = style;
      this.refreshEntry();
      return this;
    }

    @Override
    public String key() {
      return "cycle:" + this.labelKey;
    }

    @Override
    public String searchText() {
      return Component.translatable(this.labelKey).getString();
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      if (this.isCollapsed()) {
        return;
      }
      if (this.reset != null) {
        this.resetButton.setX(this.list.getRowRight() - this.resetButton.getWidth());
        this.resetButton.setY(this.getContentY());
        com.openorigins.client.util.VersionCompat.renderWidget(this.resetButton, graphics);
        this.button.setX(this.resetButton.getX() - 4 - this.button.getWidth());
      } else {
        this.button.setX(this.list.getRowRight() - this.button.getWidth());
      }
      this.button.setY(this.getContentY());
      com.openorigins.client.util.VersionCompat.renderWidget(this.button, graphics);
      net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
      Component label = Component.translatable(this.labelKey);
      if (this.suffix != null) {
        try {
          label = label.copy().append(this.suffix.get());
        } catch (Throwable ignored) {
        }
      }
      graphics.text(font, label, this.getContentX(),
          this.getContentYMiddle() - 4, 0xFFFFFFFF);
    }

    @Override
    public List<? extends GuiEventListener> children() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.reset != null) {
        return List.of(this.button, this.resetButton);
      }
      return List.of(this.button);
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.reset != null) {
        return List.of(this.button, this.resetButton);
      }
      return List.of(this.button);
    }
  }

  /** Label left, [-] value [+] stepper right. */

  /** Label left, [-] [field] [+] value control right. */
  public static class StepperRow extends Entry {
    private final FeatureList list;
    private final String labelKey;
    private final String tooltipKey;
    private final int min;
    private final int max;
    private final java.util.function.IntSupplier get;
    private final java.util.function.IntConsumer set;
    private final Button minusButton;
    private final Button plusButton;
    private final int defaultValue;
    private final int step;
    /** Explicit values the buttons walk through, or null for arithmetic steps. */
    private final int[] steps;
    private final Button resetButton;
    private net.minecraft.client.gui.components.EditBox field;
    /** Uncommitted typed digits, kept across feed rebuilds; per labelKey. */
    private static final java.util.Map<String, String> DRAFTS =
        new java.util.concurrent.ConcurrentHashMap<>();

    /** Drops queued typing drafts (screen closing / values committed). */
    static void clearStepperDrafts() {
      DRAFTS.clear();
    }

    public StepperRow(FeatureList list, String labelKey, String tooltipKey, int min, int max,
        java.util.function.IntSupplier get, java.util.function.IntConsumer set, int defaultValue) {
      this(list, labelKey, tooltipKey, min, max, get, set, defaultValue, 1, null);
    }

    /** Same, with a wider arithmetic step for the - and + buttons. */
    public StepperRow(FeatureList list, String labelKey, String tooltipKey, int min, int max,
        java.util.function.IntSupplier get, java.util.function.IntConsumer set, int defaultValue,
        int step) {
      this(list, labelKey, tooltipKey, min, max, get, set, defaultValue, step, null);
    }

    /** Steps through an explicit value list instead of a fixed increment. */
    public StepperRow(FeatureList list, String labelKey, String tooltipKey,
        java.util.function.IntSupplier get, java.util.function.IntConsumer set, int defaultValue,
        int[] steps) {
      this(list, labelKey, tooltipKey, steps[0], steps[steps.length - 1], get, set, defaultValue,
          1, steps);
    }

    private StepperRow(FeatureList list, String labelKey, String tooltipKey, int min, int max,
        java.util.function.IntSupplier get, java.util.function.IntConsumer set, int defaultValue,
        int step, int[] steps) {
      this.list = list;
      this.labelKey = labelKey;
      this.tooltipKey = tooltipKey;
      this.min = min;
      this.max = max;
      this.get = get;
      this.set = set;
      this.defaultValue = defaultValue;
      this.step = Math.max(1, step);
      this.steps = steps;
      this.minusButton = Button.builder(Component.literal("-"), b -> {
        this.set.accept(this.stepFrom(this.get.getAsInt(), -1));
        DRAFTS.remove(this.labelKey);
        this.list.refreshEntries();
      }).bounds(0, 0, 20, 20).build();
      this.plusButton = Button.builder(Component.literal("+"), b -> {
        this.set.accept(this.stepFrom(this.get.getAsInt(), 1));
        DRAFTS.remove(this.labelKey);
        this.list.refreshEntries();
      }).bounds(0, 0, 20, 20).build();
      this.resetButton = com.openorigins.client.util.VersionCompat.builderWidth(SpriteIconButton.builder(
          Component.translatable("config.openorigins.reset_row"), b -> {
        this.set.accept(this.defaultValue);
        DRAFTS.remove(this.labelKey);
        this.list.refreshEntries();
      }, true), 20).sprite(RESET_ICON, 8, 8).withTootip().build();
      // The hint key used to be accepted and dropped: a numeric row is only
      // understandable on hover, so every control carries it.
      Tooltip hint = Tooltip.create(Component.translatable(this.tooltipKey));
      this.minusButton.setTooltip(hint);
      this.plusButton.setTooltip(hint);
      this.resetButton.setTooltip(hint);
      this.refreshEntry();
    }

    /** Value one click of the - (dir < 0) or + button lands on. */
    private int stepFrom(int value, int dir) {
      if (this.steps == null) {
        return dir > 0 ? Math.min(this.max, value + this.step)
            : Math.max(this.min, value - this.step);
      }
      if (dir > 0) {
        for (int s : this.steps) {
          if (value < s) {
            return s;
          }
        }
        return this.steps[this.steps.length - 1];
      }
      for (int i = this.steps.length - 1; i >= 0; i--) {
        if (value > this.steps[i]) {
          return this.steps[i];
        }
      }
      return this.steps[0];
    }

    public void refreshEntry() {
      if (this.field != null && !DRAFTS.containsKey(this.labelKey)) {
        String v = Integer.toString(this.get.getAsInt());
        if (!this.field.getValue().equals(v)) {
          this.field.setValue(v);
        }
      }
      this.resetButton.active = this.get.getAsInt() != this.defaultValue;
    }

    @Override
    public String key() {
      return "step:" + this.labelKey;
    }

    @Override
    public String searchText() {
      return Component.translatable(this.labelKey).getString();
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      if (this.isCollapsed()) {
        return;
      }
      int right = this.list.getRowRight();
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      if (this.field == null && mc != null) {
        this.field = new net.minecraft.client.gui.components.EditBox(mc.font, 0, 0, 52, 20,
            Component.translatable(this.labelKey));
        this.field.setTextColor(0x00000000);
        this.field.setTooltip(Tooltip.create(Component.translatable(this.tooltipKey)));
        this.field.setMaxLength(Math.max(2, Integer.toString(this.max).length()));
        String draft = DRAFTS.get(this.labelKey);
        this.field.setValue(draft != null ? draft : Integer.toString(this.get.getAsInt()));
        this.field.setResponder(s -> {
          String digits = s.replaceAll("[^0-9]", "");
          if (!digits.equals(s)) {
            this.field.setValue(digits);
            return;
          }
          DRAFTS.put(this.labelKey, digits);
          if (!digits.isEmpty()) {
            try {
              int v = Integer.parseInt(digits);
              if (v >= this.min && v <= this.max) {
                this.set.accept(v);
                DRAFTS.remove(this.labelKey);
                this.list.refreshEntries();
              }
            } catch (NumberFormatException ignored) {
            }
          }
        });
      }
      this.plusButton.setX(right - 20);
      this.plusButton.setY(this.getContentY());
      this.resetButton.setX(right - this.resetButton.getWidth());
      this.resetButton.setY(this.getContentY());
      this.plusButton.setX(this.resetButton.getX() - 4 - this.plusButton.getWidth());
      if (this.field != null) {
        this.field.setX(this.plusButton.getX() - 4 - 52);
        this.field.setY(this.getContentY());
        try {
          // Our value is drawn manually centered with invisible field text;
          // pin the selection to the cursor so its white box never shows.
          this.field.setHighlightPos(this.field.getCursorPosition());
        } catch (Throwable ignored) {
        }
        com.openorigins.client.util.VersionCompat.renderWidget(this.field, graphics);
        net.minecraft.client.gui.Font ff = net.minecraft.client.Minecraft.getInstance().font;
        String fv = this.field.getValue();
        int fw = ff.width(fv);
        graphics.text(ff, fv, this.field.getX() + (52 - fw) / 2,
            this.getContentYMiddle() - 4, 0xFFFFFFFF);
      }
      this.minusButton.setX(this.field != null
          ? this.field.getX() - 4 - this.minusButton.getWidth()
          : this.plusButton.getX() - 4 - this.minusButton.getWidth());
      this.minusButton.setY(this.getContentY());
      com.openorigins.client.util.VersionCompat.renderWidget(this.plusButton, graphics);
      com.openorigins.client.util.VersionCompat.renderWidget(this.minusButton, graphics);
      com.openorigins.client.util.VersionCompat.renderWidget(this.resetButton, graphics);
      net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
      Component label = Component.translatable(this.labelKey);
      graphics.text(font, label, this.getContentX(),
          this.getContentYMiddle() - 4, 0xFFFFFFFF);
    }

    @Override
    public List<? extends GuiEventListener> children() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.field != null) {
        return List.of(this.minusButton, this.field, this.plusButton, this.resetButton);
      }
      return List.of(this.minusButton, this.plusButton, this.resetButton);
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.field != null) {
        return List.of(this.minusButton, this.field, this.plusButton, this.resetButton);
      }
      return List.of(this.minusButton, this.plusButton, this.resetButton);
    }
  }

  /** Current-server readout for the Servers tab. */
  public static class ServerInfoRow extends Entry {
    private final FeatureList list;
    private String value = "";

    public ServerInfoRow(FeatureList list) {
      this.list = list;
      this.refreshEntry();
    }

    public void refreshEntry() {
      String id = ConnectionUtil.currentServerId();
      this.value = id.isEmpty() ? "-" : id;
    }

    @Override
    public String key() {
      return "servers:info";
    }

    @Override
    public String searchText() {
      return Component.translatable("config.openorigins.servers_current").getString();
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
      graphics.text(font, Component.translatable("config.openorigins.servers_current"),
          this.getContentX(), this.getContentYMiddle() - 4, 0xFFFFFFFF);
      int w = font.width(this.value);
      graphics.text(font, Component.literal(this.value),
          this.list.getRowRight() - w, this.getContentYMiddle() - 4,
          ConnectionUtil.isConnected() ? 0xFF55FF55 : 0xFFFF5555);
    }

    @Override
    public List<? extends GuiEventListener> children() {
      return List.of();
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
      return List.of();
    }
  }

  /** Comma-separated server allowlist editor for the Servers tab. */
  /** One allowlisted address with a red remove button. */
  public static class ServerRow extends Entry {
    private final FeatureList list;
    private final String address;
    private final Button removeButton;

    public ServerRow(FeatureList list, String address) {
      this.list = list;
      this.address = address;
      this.setCollapseGroup("servers");
      this.removeButton = Button.builder(
          Component.literal("-").withStyle(net.minecraft.ChatFormatting.RED), b -> {
            OpenOriginsConfig.getInstance().removeServer(this.address);
            this.list.requestRebuild();
          }).bounds(0, 0, 20, 20).build();
    }

    public void refreshEntry() {
    }

    @Override
    public String key() {
      return "server:" + this.address;
    }

    @Override
    public String searchText() {
      return this.address;
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      if (this.isCollapsed()) {
        return;
      }
      int right = this.list.getRowRight();
      this.removeButton.setX(right - 20);
      this.removeButton.setY(this.getContentY());
      com.openorigins.client.util.VersionCompat.renderWidget(this.removeButton, graphics);
      net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
      graphics.text(font, Component.literal(this.address), this.getContentX(),
          this.getContentYMiddle() - 4, 0xFFFFFFFF);
    }

    @Override
    public List<? extends GuiEventListener> children() {
      if (this.isCollapsed()) {
        return List.of();
      }
      return List.of(this.removeButton);
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
      if (this.isCollapsed()) {
        return List.of();
      }
      return List.of(this.removeButton);
    }
  }

  /** Empty input field with a green plus button appending a new address. */
  public static class ServerAddRow extends Entry {
    private final FeatureList list;
    private final Button addButton;
    private net.minecraft.client.gui.components.EditBox field;

    public ServerAddRow(FeatureList list) {
      this.list = list;
      this.setCollapseGroup("servers");
      this.addButton = Button.builder(
          Component.literal("+").withStyle(net.minecraft.ChatFormatting.GREEN), b -> {
            if (this.field != null
                && OpenOriginsConfig.getInstance().addServer(this.field.getValue())) {
              this.field.setValue("");
            }
            this.list.requestRebuild();
          }).bounds(0, 0, 20, 20).build();
    }

    public void refreshEntry() {
    }

    @Override
    public String key() {
      return "servers:add";
    }

    @Override
    public String searchText() {
      return Component.translatable("config.openorigins.servers_add").getString();
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      if (this.isCollapsed()) {
        return;
      }
      int right = this.list.getRowRight();
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      if (this.field == null && mc != null) {
        this.field = new net.minecraft.client.gui.components.EditBox(mc.font, 0, 0, 220, 20,
            Component.translatable("config.openorigins.servers"));
        this.field.setMaxLength(128);
        this.field.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
            Component.translatable("config.openorigins.servers_hint")));
      }
      this.addButton.setX(right - 20);
      this.addButton.setY(this.getContentY());
      if (this.field != null) {
        this.field.setX(right - 20 - 4 - 220);
        this.field.setY(this.getContentY());
        com.openorigins.client.util.VersionCompat.renderWidget(this.field, graphics);
      }
      com.openorigins.client.util.VersionCompat.renderWidget(this.addButton, graphics);
      net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
      graphics.text(font, Component.translatable("config.openorigins.servers_add"),
          this.getContentX(), this.getContentYMiddle() - 4, 0xFFFFFFFF);
    }

    @Override
    public List<? extends GuiEventListener> children() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.field != null) {
        return List.of(this.field, this.addButton);
      }
      return List.of(this.addButton);
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
      if (this.isCollapsed()) {
        return List.of();
      }
      if (this.field != null) {
        return List.of(this.field, this.addButton);
      }
      return List.of(this.addButton);
    }
  }

}
