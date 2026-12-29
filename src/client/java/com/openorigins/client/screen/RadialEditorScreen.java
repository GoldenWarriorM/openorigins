package com.openorigins.client.screen;

import com.openorigins.client.util.HomeInfoCache;
import com.openorigins.client.util.RadialActions;
import com.openorigins.client.util.RadialPackIcons;
import com.openorigins.client.util.RadialCustom;
import com.openorigins.client.util.RadialLayout;
import com.openorigins.client.util.ServerPackIcons;
import com.openorigins.client.util.UserIcons;
import com.openorigins.client.util.VersionCompat;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Editor for the radial transport menu: drag the placed actions around the
 * ring, right-click one to remove it, and add the missing ones from the
 * catalog on the left. Everything is written to the layout file on the spot,
 * so closing the game or crashing loses nothing.
 */
public final class RadialEditorScreen extends Screen {
  private static final int CAT_W = 210;
  private static final int ICON = 44;
  private static final int RING_R = 78;
  private static final int ROW_ICON = 16;
  /** Inner edge of the sector fills: the middle stays free for the hints. */
  private static final double FILL_INNER = 34.0;
  /** Outer edge of the sector fills, just past the icon ring. */
  private static final double FILL_OUTER = RING_R + ICON / 2.0 + 6.0;
  private final List<RadialLayout.Item> items = new ArrayList<>();
  private CatalogList catalog;
  private int dragging = -1;
  /** Press bookkeeping: a release that barely moved counts as a click. */
  private String pressedId;
  private double pressX;
  private double pressY;
  /** True while the empty ring is being spun to rotate the whole menu. */
  private boolean rotating;
  private double rotateLast;
  /** Turn accumulated by the current spin, so the release can snap it once. */
  private double rotateSum;
  private double cx;
  private double cy;

  public RadialEditorScreen() {
    super(Component.translatable("menu.openorigins.radial_editor.title"));
  }

  @Override
  protected void init() {
    this.items.clear();
    this.items.addAll(RadialLayout.items());
    this.normalizeSpacing();
    this.cx = CAT_W + (this.width - CAT_W) / 2.0;
    this.cy = this.height / 2.0 + 4;

    int top = 44;
    // 23, not 22: the command hint ends one pixel above the row frame.
    this.catalog = new CatalogList(this.minecraft, CAT_W - 12, this.height - top - 64, top, 23);
    this.catalog.setX(6);
    this.addRenderableWidget(this.catalog);

    int buttonW = (CAT_W - 20) / 2;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.radial_editor.reset"), button -> {
          RadialLayout.reset();
          this.items.clear();
          this.items.addAll(RadialLayout.items());
          this.refreshCatalog();
        }).bounds(6, this.height - 50, buttonW, 20).build());
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.radial_editor.done"), button -> this.onClose())
        .bounds(6 + buttonW + 6, this.height - 50, buttonW, 20).build());

    this.refreshCatalog();
  }

  private void refreshCatalog() {
    if (this.catalog == null) {
      return;
    }
    List<CatalogRow> rows = new ArrayList<>();
    // Always first, so a new button is one click away.
    rows.add(new CatalogRow(null));
    for (RadialActions.Action action : RadialActions.all()) {
      if (this.indexOf(action.id()) < 0) {
        rows.add(new CatalogRow(action));
      }
    }
    this.catalog.replaceEntries(rows);
  }

  private int indexOf(String id) {
    for (int i = 0; i < this.items.size(); i++) {
      if (this.items.get(i).id().equals(id)) {
        return i;
      }
    }
    return -1;
  }

  private void persist() {
    RadialLayout.save(this.items);
  }

  /**
   * Every icon sits wherever it was dropped: a 15 degree grid gives 24 spots,
   * so two buttons can share the bottom of the ring instead of being forced
   * onto opposite slots. Only the icon under the cursor moves.
   */
  private static final double SNAP_DEG = 15.0;

  private static double snap(double angle) {
    return norm(Math.round(norm(angle) / SNAP_DEG) * SNAP_DEG);
  }

  /**
   * Shortest angle that keeps two 44 px icons apart on this ring, rounded up to
   * the 15 degree grid: 15 degrees is a free position, not a free overlap.
   */
  private static double minGap() {
    double chord = (ICON + 6) / 2.0;
    double deg = 2.0 * Math.toDegrees(Math.asin(Math.min(1.0, chord / RING_R)));
    return Math.max(SNAP_DEG, Math.ceil(deg / SNAP_DEG) * SNAP_DEG);
  }

  /** Nearest spot to {@code wanted} that clears every other icon. */
  private double fitAngle(double wanted, int ignore) {
    double gap = minGap();
    double base = norm(wanted);
    int steps = (int) Math.round(360.0 / SNAP_DEG);
    for (int step = 0; step <= steps / 2; step++) {
      for (int sign = 0; sign < (step == 0 ? 1 : 2); sign++) {
        double candidate = norm(base + (sign == 0 ? 1 : -1) * step * SNAP_DEG);
        if (this.clears(candidate, ignore, gap)) {
          return candidate;
        }
      }
    }
    return base;
  }

  private boolean clears(double angle, int ignore, double gap) {
    for (int i = 0; i < this.items.size(); i++) {
      if (i == ignore) {
        continue;
      }
      if (Math.abs(signed(this.items.get(i).angle() - angle)) < gap) {
        return false;
      }
    }
    return true;
  }

  /** Pushes apart only the icons a saved layout left on top of each other. */
  private void normalizeSpacing() {
    boolean changed = false;
    for (int i = 0; i < this.items.size(); i++) {
      if (this.clears(this.items.get(i).angle(), i, minGap())) {
        continue;
      }
      RadialLayout.Item item = this.items.get(i);
      this.items.set(i, new RadialLayout.Item(item.id(), this.fitAngle(item.angle(), i)));
      changed = true;
    }
    if (changed) {
      this.persist();
    }
  }

  /** Midpoint of the widest empty stretch, so a new icon lands in free space. */
  private double freeAngle() {
    if (this.items.isEmpty()) {
      return 180.0;
    }
    List<Double> angles = new ArrayList<>();
    for (RadialLayout.Item item : this.items) {
      angles.add(norm(item.angle()));
    }
    angles.sort(Comparator.naturalOrder());
    double bestGap = -1.0;
    double bestMid = 180.0;
    for (int i = 0; i < angles.size(); i++) {
      double from = angles.get(i);
      double to = i == angles.size() - 1 ? angles.get(0) + 360.0 : angles.get(i + 1);
      double gap = to - from;
      if (gap > bestGap) {
        bestGap = gap;
        bestMid = norm(from + gap / 2.0);
      }
    }
    return bestMid;
  }

  /** The dragged icon follows the cursor; nothing else on the ring moves. */
  private void dragItem(int index, double angle) {
    if (index < 0 || index >= this.items.size()) {
      return;
    }
    this.items.set(index, new RadialLayout.Item(this.items.get(index).id(), norm(angle)));
  }

  /** Ends a drag: the icon settles on the nearest 15 degree mark. */
  private void dropItem() {
    if (this.dragging < 0 || this.dragging >= this.items.size()) {
      this.dragging = -1;
      return;
    }
    RadialLayout.Item item = this.items.get(this.dragging);
    double angle = this.fitAngle(snap(item.angle()), this.dragging);
    this.items.set(this.dragging, new RadialLayout.Item(item.id(), angle));
    this.dragging = -1;
    this.persist();
  }

  /** Turns the whole menu by {@code delta}, keeping the relative layout. */
  private void rotateBy(double delta) {
    for (int i = 0; i < this.items.size(); i++) {
      RadialLayout.Item item = this.items.get(i);
      this.items.set(i, new RadialLayout.Item(item.id(), norm(item.angle() + delta)));
    }
  }

  /** Spinning is free while dragging; on release the whole turn snaps once. */
  private void finishRotate() {
    this.rotating = false;
    double target = Math.round(this.rotateSum / SNAP_DEG) * SNAP_DEG;
    this.rotateBy(target - this.rotateSum);
    this.rotateSum = 0.0;
    this.persist();
  }

  private static double norm(double deg) {
    double d = deg % 360.0;
    return d < 0.0 ? d + 360.0 : d;
  }

  private double angleAt(double mx, double my) {
    return norm(Math.toDegrees(Math.atan2(my - this.cy, mx - this.cx)));
  }

  /** A turn in (-180, 180], so spinning past 0 keeps following the cursor. */
  private static double signed(double deg) {
    double d = deg % 360.0;
    if (d > 180.0) {
      d -= 360.0;
    } else if (d <= -180.0) {
      d += 360.0;
    }
    return d;
  }

  /** The band where the ring lives: free space between the centre and icons. */
  private boolean inRing(double mx, double my) {
    double dx = mx - this.cx;
    double dy = my - this.cy;
    double dist = Math.sqrt(dx * dx + dy * dy);
    return dist >= FILL_INNER - 10.0 && dist <= FILL_OUTER + 12.0;
  }

  /** Sector lookup resolution: 0.25 degrees per bin, well under one pixel. */
  private static final int ANGLE_BINS = 1440;

  /**
   * One pass over the ring instead of one polygon per sector. Every pixel is
   * classified by its own angle and takes the colour of the nearest icon's
   * direction, so neighbouring sectors share their border exactly: separate
   * polygons left 1-2 px seams wherever their edges were rounded differently.
   */
  private void drawFills(GuiGraphicsExtractor graphics, int hovered) {
    int n = this.items.size();
    if (n == 0) {
      return;
    }
    int[] colors = new int[n];
    double[] angles = new double[n];
    for (int i = 0; i < n; i++) {
      RadialActions.Action action = RadialActions.byId(this.items.get(i).id());
      int alpha = i == hovered || i == this.dragging ? 0x46 : 0x20;
      colors[i] = action == null ? 0 : (alpha << 24) | (action.rgb() & 0xFFFFFF);
      angles[i] = norm(this.items.get(i).angle());
    }
    int[] owner = new int[ANGLE_BINS];
    for (int bin = 0; bin < ANGLE_BINS; bin++) {
      double at = (bin + 0.5) * (360.0 / ANGLE_BINS);
      int best = 0;
      double bestDiff = 361.0;
      for (int i = 0; i < n; i++) {
        double diff = Math.abs(signed(angles[i] - at));
        if (diff < bestDiff) {
          bestDiff = diff;
          best = i;
        }
      }
      owner[bin] = best;
    }

    int px = 2;
    int top = (int) Math.floor(this.cy - FILL_OUTER);
    int bottom = (int) Math.ceil(this.cy + FILL_OUTER);
    for (int by = top; by < bottom; by += px) {
      double dy = by + px / 2.0 - this.cy;
      double outerSq = FILL_OUTER * FILL_OUTER - dy * dy;
      if (outerSq <= 0.0) {
        continue;
      }
      double outer = Math.sqrt(outerSq);
      int xStart = (int) Math.floor(this.cx - outer);
      int xEnd = (int) Math.ceil(this.cx + outer);
      int runStart = -1;
      int runColor = 0;
      for (int bx = xStart; bx <= xEnd; bx += px) {
        double dx = bx + px / 2.0 - this.cx;
        double dist = Math.sqrt(dx * dx + dy * dy);
        int color = 0;
        if (dist >= FILL_INNER && dist <= FILL_OUTER) {
          int bin = (int) Math.floor(norm(Math.toDegrees(Math.atan2(dy, dx)))
              / (360.0 / ANGLE_BINS));
          if (bin >= ANGLE_BINS) {
            bin = ANGLE_BINS - 1;
          }
          color = colors[owner[bin]];
        }
        if (color == runColor) {
          continue;
        }
        if (runStart >= 0) {
          graphics.fill(runStart, by, bx, by + px, runColor);
        }
        runStart = color == 0 ? -1 : bx;
        runColor = color;
      }
      if (runStart >= 0) {
        graphics.fill(runStart, by, xEnd, by + px, runColor);
      }
    }
  }

  private int itemAt(double mx, double my) {
    int best = -1;
    double bestDist = (ICON / 2.0 + 6) * (ICON / 2.0 + 6);
    for (int i = 0; i < this.items.size(); i++) {
      RadialActions.Action action = RadialActions.byId(this.items.get(i).id());
      if (action == null) {
        continue;
      }
      double angle = Math.toRadians(this.items.get(i).angle());
      double ix = this.cx + Math.cos(angle) * RING_R;
      double iy = this.cy + Math.sin(angle) * RING_R;
      double dx = mx - ix;
      double dy = my - iy;
      double dist = dx * dx + dy * dy;
      if (dist <= bestDist) {
        bestDist = dist;
        best = i;
      }
    }
    return best;
  }

  /**
   * Left-click an icon on the ring: edit it right away — the custom button form
   * for a player-made button, the icon picker for a built-in one.
   */
  private void openEditor(String id) {
    if (this.minecraft == null) {
      return;
    }
    RadialActions.Action action = RadialActions.byId(id);
    if (action == null) {
      return;
    }
    if (action.custom()) {
      RadialCustom.Button button = RadialCustom.find(id);
      if (button != null) {
        this.minecraft.gui.setScreen(new RadialCustomScreen(button));
      }
      return;
    }
    this.minecraft.gui.setScreen(new RadialIconScreen(id));
  }

  private void add(RadialActions.Action action) {
    this.items.add(new RadialLayout.Item(action.id(), 0.0));
    int index = this.items.size() - 1;
    this.items.set(index,
        new RadialLayout.Item(action.id(), this.fitAngle(this.freeAngle(), index)));
    this.persist();
    this.refreshCatalog();
  }

  @Override
  public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
      boolean doubleClick) {
    int hit = this.itemAt(event.x(), event.y());
    if (hit >= 0) {
      if (event.button() == VersionCompat.mouseRight()) {
        this.items.remove(hit);
        this.dragging = -1;
        this.persist();
        this.refreshCatalog();
        return true;
      }
      if (event.button() == VersionCompat.mouseLeft()) {
        // Kept as a drag until release: a press that barely moves is a click on
        // the button, and that opens its editor.
        this.dragging = hit;
        this.pressedId = this.items.get(hit).id();
        this.pressX = event.x();
        this.pressY = event.y();
        return true;
      }
    }
    // Empty ring space spins the whole menu, the way a wheel is turned.
    if (event.button() == VersionCompat.mouseLeft() && event.x() >= CAT_W
        && this.inRing(event.x(), event.y())) {
      this.rotating = true;
      this.rotateLast = this.angleAt(event.x(), event.y());
      this.rotateSum = 0.0;
      return true;
    }
    return super.mouseClicked(event, doubleClick);
  }

  @Override
  public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dragX,
      double dragY) {
    if (this.dragging >= 0 && this.dragging < this.items.size()) {
      this.dragItem(this.dragging, this.angleAt(event.x(), event.y()));
      return true;
    }
    if (this.rotating) {
      double angle = this.angleAt(event.x(), event.y());
      // Accumulate: a full turn must keep turning, not wrap back.
      double delta = signed(angle - this.rotateLast);
      this.rotateLast = angle;
      this.rotateSum += delta;
      this.rotateBy(delta);
      return true;
    }
    return super.mouseDragged(event, dragX, dragY);
  }

  @Override
  public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
    if (this.dragging >= 0) {
      double dx = event.x() - this.pressX;
      double dy = event.y() - this.pressY;
      boolean click = dx * dx + dy * dy <= 16.0;
      String id = this.pressedId;
      this.pressedId = null;
      this.dropItem();
      if (click && id != null) {
        this.openEditor(id);
      }
      return true;
    }
    if (this.rotating) {
      this.finishRotate();
      return true;
    }
    return super.mouseReleased(event);
  }

  /** 26.2/26.3 Screen passes the mouse coordinates as arguments. */
  public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
        () -> this.extractBackground(graphics));
  }

  @Override
  public void extractBackground(GuiGraphicsExtractor graphics) {
    this.extractTransparentBackground(graphics);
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
    Minecraft mc = Minecraft.getInstance();

    // Ring: dotted circle, so an empty spot still reads as "put something here".
    for (int deg = 0; deg < 360; deg += 6) {
      double rad = Math.toRadians(deg);
      int px = (int) Math.round(this.cx + Math.cos(rad) * RING_R);
      int py = (int) Math.round(this.cy + Math.sin(rad) * RING_R);
      graphics.fill(px, py, px + 1, py + 1, 0x40FFFFFF);
    }

    // Snap marks: icons and the wheel rest on these 15 degree steps, with the
    // four cardinal turns drawn brighter so "straight down" is easy to hit.
    for (int deg = 0; deg < 360; deg += 15) {
      double rad = Math.toRadians(deg);
      int px = (int) Math.round(this.cx + Math.cos(rad) * (RING_R + 12));
      int py = (int) Math.round(this.cy + Math.sin(rad) * (RING_R + 12));
      boolean cardinal = deg % 90 == 0;
      graphics.fill(px, py, px + 1, py + 1, cardinal ? 0xA0FFFFFF : 0x50FFFFFF);
      if (cardinal) {
        graphics.fill(px - 1, py, px + 2, py + 1, 0xA0FFFFFF);
        graphics.fill(px, py - 1, px + 1, py + 2, 0xA0FFFFFF);
      }
    }

    Component title = Component.translatable("menu.openorigins.radial_editor.ring_title");
    graphics.text(mc.font, title, (int) this.cx - mc.font.width(title) / 2, 16, 0xFFFFFFFF);

    int hovered = this.itemAt(mouseX, mouseY);
    // Sector fills stay on screen: every placed action shows the area it owns,
    // and the one under the cursor or being dragged lights up.
    this.drawFills(graphics, hovered);
    for (int i = 0; i < this.items.size(); i++) {
      RadialLayout.Item item = this.items.get(i);
      RadialActions.Action action = RadialActions.byId(item.id());
      if (action == null) {
        continue;
      }
      double rad = Math.toRadians(item.angle());
      int ix = (int) Math.round(this.cx + Math.cos(rad) * RING_R);
      int iy = (int) Math.round(this.cy + Math.sin(rad) * RING_R);
      int x0 = ix - ICON / 2;
      int y0 = iy - ICON / 2;
      graphics.fill(x0 - 3, y0 - 3, x0 + ICON + 3, y0 + ICON + 3, 0x60000000);
      ItemIcon.draw(graphics, action, x0, y0, ICON);
      if (i == hovered || i == this.dragging) {
        int box = ICON + 6;
        int bx = x0 - 3;
        int by = y0 - 3;
        graphics.fill(bx, by, bx + box, by + 1, 0xFFFFFFFF);
        graphics.fill(bx, by + box - 1, bx + box, by + box, 0xFFFFFFFF);
        graphics.fill(bx, by, bx + 1, by + box, 0xFFFFFFFF);
        graphics.fill(bx + box - 1, by, bx + box, by + box, 0xFFFFFFFF);
      }
      Component label = action.title();
      int lw = mc.font.width(label);
      graphics.text(mc.font, label, ix - lw / 2, y0 + ICON + 4, 0xFFDDDDDD);
    }

    // The hints sit in the bottom-right corner, clear of the icons.
    Component hint1 = Component.translatable("menu.openorigins.radial_editor.hint_drag");
    Component hint2 = Component.translatable("menu.openorigins.radial_editor.hint_edit");
    Component hint3 = Component.translatable("menu.openorigins.radial_editor.hint_remove");
    Component hint4 = Component.translatable("menu.openorigins.radial_editor.hint_rotate");
    int hintY = this.height - 52;
    graphics.text(mc.font, hint1, this.width - 8 - mc.font.width(hint1), hintY,
        0xFFBFC6D2);
    graphics.text(mc.font, hint2, this.width - 8 - mc.font.width(hint2), hintY + 12,
        0xFFBFC6D2);
    graphics.text(mc.font, hint3, this.width - 8 - mc.font.width(hint3), hintY + 24,
        0xFFBFC6D2);
    graphics.text(mc.font, hint4, this.width - 8 - mc.font.width(hint4), hintY + 36,
        0xFFBFC6D2);

    Component header = Component.translatable("menu.openorigins.radial_editor.catalog");
    graphics.text(mc.font, header, 8, 16, 0xFFFFFFFF);
    Component catalogHint = Component.translatable("menu.openorigins.radial_editor.catalog_hint");
    graphics.text(mc.font, catalogHint, 8, 28, 0xFF8A919B);

    if (this.items.isEmpty()) {
      Component empty = Component.translatable("menu.openorigins.radial_editor.ring_empty");
      graphics.text(mc.font, empty, (int) this.cx - mc.font.width(empty) / 2,
          (int) this.cy + 28, 0xFFAAAAAA);
    }
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }

  @Override
  public void onClose() {
    if (this.minecraft != null) {
      this.minecraft.gui.setScreen(new TeleportMenuScreen());
    }
  }

  /** Draws an action's icon with its crop and corner badge applied. */
  static void drawActionIcon(GuiGraphicsExtractor graphics, RadialActions.Action action, int x,
      int y, int size) {
    ItemIcon.draw(graphics, action, x, y, size);
  }

  private static final class ItemIcon {
    static void draw(GuiGraphicsExtractor graphics, RadialActions.Action action, int x, int y,
        int size) {
      Identifier tex;
      int tw;
      int th;
      if (action.hasUserIcon()) {
        var user = UserIcons.get(action.iconFile());
        if (user.isEmpty()) {
          return;
        }
        tex = user.get().textureId();
        tw = user.get().width();
        th = user.get().height();
      } else {
        int[] tile = action.tile();
        var icon = tile == null ? RadialPackIcons.icon(action.packPath())
            : ServerPackIcons.get(action.packPath(), tile[0], tile[1], tile[2], tile[3]);
        if (icon.isEmpty()) {
          return;
        }
        tex = icon.get().textureId();
        tw = icon.get().width();
        th = icon.get().height();
      }
      float aspect = tw / (float) th;
      int dw = size;
      int dh = size;
      // Nearly square art fills the square button: the pack's 42x38 panels
      // otherwise leave side gaps and read as a wide rectangle. Clearly wider
      // or taller art keeps its own shape instead of being squashed flat.
      if (aspect > 1.25F || aspect < 0.8F) {
        if (aspect >= 1.0F) {
          dh = Math.max(1, Math.round(size / aspect));
        } else {
          dw = Math.max(1, Math.round(size * aspect));
        }
      }
      int dx = x + (size - dw) / 2;
      int dy = y + (size - dh) / 2;
      VersionCompat.blitFull(graphics, tex, dx, dy, 0.0F, 0.0F, dw, dh, tw, th, tw, th);
      if (action.overlayPath() == null) {
        return;
      }
      var overlay = ServerPackIcons.get(action.overlayPath());
      if (overlay.isEmpty()) {
        return;
      }
      ServerPackIcons.LoadedIcon ov = overlay.get();
      int badge = Math.max(10, Math.round(size * 0.45F));
      int bx = x + size - badge;
      int by = y + size - badge;
      graphics.fill(bx - 1, by - 1, bx + badge + 1, by + badge + 1, 0xB0101010);
      VersionCompat.blitFull(graphics, ov.textureId(), bx, by, 0.0F, 0.0F, badge, badge,
          ov.width(), ov.height(), ov.width(), ov.height());
    }
  }

  private final class CatalogList extends ObjectSelectionList<CatalogRow> {
    CatalogList(Minecraft mc, int width, int height, int y, int itemHeight) {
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

  private final class CatalogRow extends ObjectSelectionList.Entry<CatalogRow> {
    /** Null means the "new custom button" row. */
    private final RadialActions.Action action;

    CatalogRow(RadialActions.Action action) {
      this.action = action;
    }

    @Override
    public Component getNarration() {
      return this.action == null
          ? Component.translatable("menu.openorigins.radial_editor.custom")
          : this.action.title();
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
        boolean doubleClick) {
      if (this.action == null) {
        if (event.button() != VersionCompat.mouseLeft()) {
          return false;
        }
        RadialEditorScreen.this.minecraft.gui.setScreen(new RadialCustomScreen(null));
        return true;
      }
      if (event.button() == VersionCompat.mouseRight()) {
        // Right-click a row: pick its picture (or edit a custom button).
        if (this.action.custom()) {
          RadialEditorScreen.this.minecraft.gui.setScreen(
              new RadialCustomScreen(RadialCustom.find(this.action.id())));
        } else {
          RadialEditorScreen.this.minecraft.gui.setScreen(new RadialIconScreen(this.action.id()));
        }
        return true;
      }
      if (event.button() != VersionCompat.mouseLeft()) {
        return false;
      }
      add(this.action);
      return true;
    }

    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      com.openorigins.client.util.VersionCompat.withMouse(mouseX, mouseY, partialTick,
          () -> this.extractContent(graphics, hovered));
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
      Minecraft mc = Minecraft.getInstance();
      int x = this.getContentX() + 2;
      // One pixel higher than the old rows: the selection frame sits at the
      // entry's bottom edge, so the command hint needs this gap above it.
      int y = this.getContentY() + 1;
      if (this.action == null) {
        Component name = Component.translatable("menu.openorigins.radial_editor.custom");
        // The pack's own "add" cell from the homes panel, so a new custom button
        // looks like every other empty slot on the server.
        var add = ServerPackIcons.get(HomeInfoCache.PLUS_ICON);
        if (add.isPresent()) {
          ServerPackIcons.LoadedIcon li = add.get();
          VersionCompat.blitFull(graphics, li.textureId(), x, y, 0.0F, 0.0F, ROW_ICON, ROW_ICON,
              li.width(), li.height(), li.width(), li.height());
        } else {
          graphics.text(mc.font, "+", x, y, 0xFF7CFC9B);
        }
        graphics.text(mc.font, name, x + ROW_ICON + 6, y, hovered ? 0xFFFFFF80 : 0xFFDDDDDD);
        Component hint = Component.translatable("menu.openorigins.radial_editor.custom_hint");
        graphics.text(mc.font, hint, x + ROW_ICON + 6, y + 10, 0xFF808080);
        return;
      }
      drawActionIcon(graphics, this.action, x, y, ROW_ICON);
      graphics.text(mc.font, this.action.title(), x + ROW_ICON + 6, y,
          hovered ? 0xFFFFFF80 : 0xFFDDDDDD);
      String plus = "+";
      graphics.text(mc.font, plus, this.getContentX() + this.getContentWidth() - 10, y,
          0xFF7CFC9B);
      String command = "/" + this.action.command().toLowerCase(Locale.ROOT);
      graphics.text(mc.font, command, x + ROW_ICON + 6, y + 10, 0xFF808080);
    }
  }
}
