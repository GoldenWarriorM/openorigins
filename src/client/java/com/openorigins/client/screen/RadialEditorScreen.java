package com.openorigins.client.screen;

import com.openorigins.client.util.RadialActions;
import com.openorigins.client.util.RadialLayout;
import com.openorigins.client.util.ServerPackIcons;
import com.openorigins.client.util.VersionCompat;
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
  /** Rotation of slot 0, taken from the saved layout when the editor opens. */
  private double ringOffset;
  private int dragging = -1;
  /** True while the empty ring is being spun to rotate the whole menu. */
  private boolean rotating;
  private double rotateLast;
  private double cx;
  private double cy;

  public RadialEditorScreen() {
    super(Component.translatable("menu.openorigins.radial_editor.title"));
  }

  @Override
  protected void init() {
    this.items.clear();
    this.items.addAll(RadialLayout.items());
    this.loadSlots();
    this.cx = CAT_W + (this.width - CAT_W) / 2.0;
    this.cy = this.height / 2.0 + 4;

    int top = 34;
    this.catalog = new CatalogList(this.minecraft, CAT_W - 12, this.height - top - 64, top, 22);
    this.catalog.setX(6);
    this.addRenderableWidget(this.catalog);

    int buttonW = (CAT_W - 20) / 2;
    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.radial_editor.reset"), button -> {
          RadialLayout.reset();
          this.items.clear();
          this.items.addAll(RadialLayout.items());
          this.loadSlots();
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
   * Reads the saved layout as list order and puts it on even slots: a slot per
   * item, 360/N apart. The first saved angle becomes slot 0, so a ring that is
   * already spread evenly does not rotate just because the editor opened.
   */
  private void loadSlots() {
    this.dragging = -1;
    if (this.items.isEmpty()) {
      this.ringOffset = 0.0;
      this.persist();
      return;
    }
    this.items.sort(Comparator.comparingDouble((RadialLayout.Item item) -> norm(item.angle())));
    this.ringOffset = norm(this.items.get(0).angle());
    this.applySlots();
    this.persist();
  }

  private double slotAngle(int index) {
    int n = Math.max(1, this.items.size());
    return norm(this.ringOffset + 360.0 * index / n);
  }

  /** Puts every item on its own slot; nothing can overlap or drift apart. */
  private void applySlots() {
    for (int i = 0; i < this.items.size(); i++) {
      this.items.set(i, new RadialLayout.Item(this.items.get(i).id(), slotAngle(i)));
    }
  }

  /** Slot under the cursor: the insertion index of a sortable list, on a ring. */
  private int slotAt(double angle) {
    int n = Math.max(1, this.items.size());
    double step = 360.0 / n;
    double from = norm(norm(angle) - this.ringOffset);
    int index = (int) Math.round(from / step) % n;
    return index < 0 ? index + n : index;
  }

  /**
   * Sortable-list semantics bent into a circle: the dragged item leaves its
   * slot and follows the cursor, and the item whose slot the cursor reaches
   * takes the vacated slot in one jump. A neighbour never creeps away
   * gradually: it holds its place until the dragged item lands on it.
   */
  private void dragItem(int index, double angle) {
    int n = this.items.size();
    if (n == 0) {
      return;
    }
    // Only the two items involved trade slots: the one the cursor reached drops
    // into the dragged item's vacated slot. Insert-and-shift would move every
    // icon between them, and at the 360/0 seam that reads as the whole ring
    // turning once, which is exactly what a swap avoids.
    int target = this.slotAt(angle);
    if (target != index) {
      java.util.Collections.swap(this.items, index, target);
      this.dragging = target;
    }
    int at = this.dragging;
    this.applySlots();
    // The dragged item alone is off its slot: it hangs under the cursor until
    // it is dropped, so the other icons can be compared against it.
    this.items.set(at, new RadialLayout.Item(this.items.get(at).id(), norm(angle)));
  }

  /** Ends a drag: the item settles into the slot it was dropped on. */
  private void dropItem() {
    if (this.dragging < 0) {
      return;
    }
    this.dragging = -1;
    this.applySlots();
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

  /**
   * Angular span of one item's sector: from the midpoint to its previous
   * neighbour round to the midpoint of its next one.
   */
  private double[] boundsOf(int index) {
    int n = this.items.size();
    if (n == 0) {
      return new double[] {0.0, 0.0};
    }
    if (n == 1) {
      return new double[] {0.0, 360.0};
    }
    List<double[]> sorted = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      sorted.add(new double[] {norm(this.items.get(i).angle()), i});
    }
    sorted.sort(Comparator.comparingDouble(a -> a[0]));
    int at = 0;
    for (int i = 0; i < sorted.size(); i++) {
      if ((int) sorted.get(i)[1] == index) {
        at = i;
        break;
      }
    }
    double self = sorted.get(at)[0];
    double prev = at == 0 ? sorted.get(n - 1)[0] - 360.0 : sorted.get(at - 1)[0];
    double next = at == n - 1 ? sorted.get(0)[0] + 360.0 : sorted.get(at + 1)[0];
    return new double[] {(prev + self) / 2.0, (self + next) / 2.0};
  }

  /** One sector, drawn as a coarse pixel fan so it matches the transport menu. */
  private void drawSector(GuiGraphicsExtractor graphics, double from, double to, int color) {
    int steps = Math.max(2, (int) Math.ceil((to - from) / 2.0));
    double[][] poly = new double[(steps + 1) * 2][];
    int n = 0;
    for (int i = 0; i <= steps; i++) {
      double rad = Math.toRadians(from + (to - from) * i / (double) steps);
      poly[n++] = new double[] {this.cx + Math.cos(rad) * FILL_INNER,
          this.cy + Math.sin(rad) * FILL_INNER};
    }
    for (int i = steps; i >= 0; i--) {
      double rad = Math.toRadians(from + (to - from) * i / (double) steps);
      poly[n++] = new double[] {this.cx + Math.cos(rad) * FILL_OUTER,
          this.cy + Math.sin(rad) * FILL_OUTER};
    }
    double minY = Double.MAX_VALUE;
    double maxY = -Double.MAX_VALUE;
    for (double[] p : poly) {
      minY = Math.min(minY, p[1]);
      maxY = Math.max(maxY, p[1]);
    }
    double[] xs = new double[poly.length];
    int px = 2;
    int rowEnd = (int) Math.ceil(maxY);
    for (int by = (int) Math.floor(minY); by < rowEnd; by += px) {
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
        int x0 = (int) Math.round(xs[i]);
        int x1 = (int) Math.round(xs[i + 1]);
        if (x1 > x0) {
          graphics.fill(x0, by, x1, by + px, color);
        }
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

  private void add(RadialActions.Action action) {
    this.items.add(new RadialLayout.Item(action.id(), 0.0));
    this.applySlots();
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
        this.applySlots();
        this.persist();
        this.refreshCatalog();
        return true;
      }
      if (event.button() == VersionCompat.mouseLeft()) {
        this.dragging = hit;
        return true;
      }
    }
    // Empty ring space spins the whole menu, the way a wheel is turned.
    if (event.button() == VersionCompat.mouseLeft() && event.x() >= CAT_W
        && this.inRing(event.x(), event.y())) {
      this.rotating = true;
      this.rotateLast = this.angleAt(event.x(), event.y());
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
      this.ringOffset = norm(this.ringOffset + signed(angle - this.rotateLast));
      this.rotateLast = angle;
      this.applySlots();
      return true;
    }
    return super.mouseDragged(event, dragX, dragY);
  }

  @Override
  public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
    if (this.dragging >= 0) {
      this.dropItem();
      return true;
    }
    if (this.rotating) {
      // Locked on release: the wheel only rests on whole 90 degree turns.
      this.rotating = false;
      this.ringOffset = norm(Math.round(this.ringOffset / 90.0) * 90.0);
      this.applySlots();
      this.persist();
      return true;
    }
    return super.mouseReleased(event);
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
    Minecraft mc = Minecraft.getInstance();

    // Ring: dotted circle, so an empty spot still reads as "put something here".
    for (int deg = 0; deg < 360; deg += 6) {
      double rad = Math.toRadians(deg);
      int px = (int) Math.round(this.cx + Math.cos(rad) * RING_R);
      int py = (int) Math.round(this.cy + Math.sin(rad) * RING_R);
      graphics.fill(px, py, px + 1, py + 1, 0x40FFFFFF);
    }

    // Cardinal marks: a released wheel locks onto these four turns only.
    for (int deg = 0; deg < 360; deg += 90) {
      double rad = Math.toRadians(deg);
      int px = (int) Math.round(this.cx + Math.cos(rad) * (RING_R + 12));
      int py = (int) Math.round(this.cy + Math.sin(rad) * (RING_R + 12));
      graphics.fill(px - 1, py - 1, px + 2, py + 2, 0xA0FFFFFF);
    }

    Component title = Component.translatable("menu.openorigins.radial_editor.ring_title");
    graphics.text(mc.font, title, (int) this.cx - mc.font.width(title) / 2, 16, 0xFFFFFFFF);

    int hovered = this.itemAt(mouseX, mouseY);
    // Sector fills stay on screen: every placed action shows the area it owns,
    // and the one under the cursor or being dragged lights up.
    for (int i = 0; i < this.items.size(); i++) {
      RadialActions.Action action = RadialActions.byId(this.items.get(i).id());
      if (action == null) {
        continue;
      }
      double[] bounds = this.boundsOf(i);
      int alpha = i == hovered || i == this.dragging ? 0x46 : 0x20;
      this.drawSector(graphics, bounds[0], bounds[1], (alpha << 24) | (action.rgb() & 0xFFFFFF));
    }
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
      Component label = Component.translatable(action.labelKey());
      int lw = mc.font.width(label);
      graphics.text(mc.font, label, ix - lw / 2, y0 + ICON + 4, 0xFFDDDDDD);
    }

    // The hints sit in the bottom-right corner, clear of the icons.
    Component hint1 = Component.translatable("menu.openorigins.radial_editor.hint_drag");
    Component hint2 = Component.translatable("menu.openorigins.radial_editor.hint_remove");
    Component hint3 = Component.translatable("menu.openorigins.radial_editor.hint_rotate");
    int hintY = this.height - 40;
    graphics.text(mc.font, hint1, this.width - 8 - mc.font.width(hint1), hintY,
        0xFFBFC6D2);
    graphics.text(mc.font, hint2, this.width - 8 - mc.font.width(hint2), hintY + 12,
        0xFFBFC6D2);
    graphics.text(mc.font, hint3, this.width - 8 - mc.font.width(hint3), hintY + 24,
        0xFFBFC6D2);

    Component header = Component.translatable("menu.openorigins.radial_editor.catalog");
    graphics.text(mc.font, header, 8, 20, 0xFFFFFFFF);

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
      int[] tile = action.tile();
      var icon = tile == null ? ServerPackIcons.get(action.packPath())
          : ServerPackIcons.get(action.packPath(), tile[0], tile[1], tile[2], tile[3]);
      if (icon.isEmpty()) {
        return;
      }
      ServerPackIcons.LoadedIcon li = icon.get();
      float aspect = li.width() / (float) li.height();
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
      VersionCompat.blitFull(graphics, li.textureId(), dx, dy, 0.0F, 0.0F, dw, dh, li.width(),
          li.height(), li.width(), li.height());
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
    private final RadialActions.Action action;

    CatalogRow(RadialActions.Action action) {
      this.action = action;
    }

    @Override
    public Component getNarration() {
      return Component.translatable(this.action.labelKey());
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
        boolean doubleClick) {
      if (event.button() != VersionCompat.mouseLeft()) {
        return false;
      }
      add(this.action);
      return true;
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      Minecraft mc = Minecraft.getInstance();
      int x = this.getContentX() + 2;
      int y = this.getContentY() + 3;
      drawActionIcon(graphics, this.action, x, y, ROW_ICON);
      Component name = Component.translatable(this.action.labelKey());
      graphics.text(mc.font, name, x + ROW_ICON + 6, y, hovered ? 0xFFFFFF80 : 0xFFDDDDDD);
      String plus = "+";
      graphics.text(mc.font, plus, this.getContentX() + this.getContentWidth() - 10, y,
          0xFF7CFC9B);
      String command = "/" + this.action.command().toLowerCase(Locale.ROOT);
      graphics.text(mc.font, command, x + ROW_ICON + 6, y + 10, 0xFF808080);
    }
  }
}
