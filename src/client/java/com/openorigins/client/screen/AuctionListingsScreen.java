package com.openorigins.client.screen;

import com.openorigins.client.util.AhCapture;
import com.openorigins.client.util.AuctionPriceDb;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Native view of the server's "My Auctions" screen: the same rows, prices and
 * state, without the inventory behind it. A click on a row forwards the vanilla
 * container click for that slot, so collecting works like in the real menu.
 */
public final class AuctionListingsScreen extends Screen {
  private static final int PAD = 4;

  private EditBox search;
  private LotList list;
  private String query = "";
  @org.jetbrains.annotations.Nullable
  private Component hint;

  public AuctionListingsScreen() {
    super(Component.translatable("menu.openorigins.ahlistings.title"));
  }

  @Override
  protected void init() {
    int top = 28;
    this.search = new EditBox(this.font, PAD, top, 180, 20,
        Component.translatable("menu.openorigins.ahlistings.search_hint"));
    this.search.setMaxLength(48);
    this.search.setValue(this.query);
    this.search.setResponder(text -> {
      this.query = text;
      refresh();
    });
    this.addRenderableWidget(this.search);
    this.setInitialFocus(this.search);

    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.ahlistings.refresh"), button -> refresh())
        .bounds(PAD + 186, top, 70, 20).build());

    this.list = new LotList(this.minecraft, this.width - PAD * 2, this.height - top - 34,
        top + 24, 22);
    this.list.setX(PAD);
    this.addRenderableWidget(this.list);
    refresh();
  }

  private void refresh() {
    if (this.list == null) {
      return;
    }
    AhCapture.MenuView view = AhCapture.myAuctions();
    List<AuctionListingsScreen.Row> rows = new ArrayList<>();
    if (view != null) {
      String needle = this.query.strip().toLowerCase(Locale.ROOT);
      for (AhCapture.Lot lot : view.lots()) {
        if (needle.isEmpty() || lot.name().toLowerCase(Locale.ROOT).contains(needle)) {
          rows.add(new Row(lot, view.containerId()));
        }
      }
    }
    this.list.replaceEntries(rows);
    this.hint = rows.isEmpty()
        ? (view == null
            ? Component.translatable("menu.openorigins.ahlistings.empty")
            : Component.translatable("menu.openorigins.ahlistings.nomatch"))
        : null;
  }

  @Override
  public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    if (this.hint != null && this.list != null) {
      graphics.text(this.font, this.hint, PAD + 2, this.list.getY() + 3, 0xFFAAAAAA);
    }
  }

  @Override
  public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
      float partialTick) {
    this.extractTransparentBackground(graphics);
  }

  @Override
  public boolean isPauseScreen() {
    return false;
  }

  private static String timeLeft(long endsAt) {
    long ms = endsAt - System.currentTimeMillis();
    if (ms <= 0) {
      return null;
    }
    long minutes = ms / 60000L;
    long days = minutes / (60 * 24);
    long hours = (minutes / 60) % 24;
    if (days > 0) {
      return days + "d " + hours + "h";
    }
    if (hours > 0) {
      return hours + "h " + (minutes % 60) + "m";
    }
    return Math.max(1, minutes) + "m";
  }

  /** Stand-in text: no capture yet, or the search matched nothing. */
  private static final class HintRow extends ObjectSelectionList.Entry<HintRow> {
    private final Component text;

    HintRow(Component text) {
      this.text = text;
    }

    @Override
    public Component getNarration() {
      return this.text;
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      graphics.text(Minecraft.getInstance().font, this.text, this.getContentX() + 2,
          this.getContentY() + 3, 0xFFAAAAAA);
    }
  }

  private static final class LotList extends ObjectSelectionList<Row> {
    LotList(Minecraft mc, int width, int height, int y, int itemHeight) {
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

  private static final class Row extends ObjectSelectionList.Entry<Row> {
    private final AhCapture.Lot lot;
    private final int containerId;

    Row(AhCapture.Lot lot, int containerId) {
      this.lot = lot;
      this.containerId = containerId;
    }

    @Override
    public Component getNarration() {
      return Component.literal(this.lot.name());
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,
        boolean doubleClick) {
      if (event.button() != com.openorigins.client.util.VersionCompat.mouseLeft()) {
        return false;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null || mc.gameMode == null) {
        return false;
      }
      // Same container still open: forward the click, exactly like the real slot.
      if (mc.player.containerMenu != null
          && mc.player.containerMenu.containerId == this.containerId) {
        mc.gameMode.handleContainerInput(this.containerId, this.lot.slot(), 0,
            net.minecraft.world.inventory.ContainerInput.PICKUP, mc.player);
        return true;
      }
      // Otherwise bring the real menu back so the click can land.
      mc.player.connection.sendCommand("auction");
      if (mc.gui.screen() != null) {
        mc.gui.setScreen(null);
      }
      return true;
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      Minecraft mc = Minecraft.getInstance();
      int x = this.getContentX();
      int y = this.getContentY();
      if (!this.lot.icon().isEmpty()) {
        graphics.item(this.lot.icon(), x, y + 3);
      }
      graphics.text(mc.font, this.lot.name(), x + 22, y + 3, 0xFFFFFFFF);

      int right = this.getContentX() + this.getContentWidth() - 4;
      int left = right;
      String state = timeLeft(this.lot.endsAt());
      if (state == null) {
        state = this.lot.status() == null ? "" : this.lot.status();
      }
      if (!state.isEmpty()) {
        left -= mc.font.width(state) + 10;
        graphics.text(mc.font, state, left, y + 3, 0xFFFFD86B);
      }
      if (this.lot.perItem() != null) {
        String per = "ea " + AuctionPriceDb.format(this.lot.perItem());
        left -= mc.font.width(per) + 10;
        graphics.text(mc.font, per, left, y + 3, 0xFFAAAAAA);
      }
      if (this.lot.price() != null) {
        String total = AuctionPriceDb.format(this.lot.price())
            + (this.lot.count() > 1 ? " x" + this.lot.count() : "");
        graphics.text(mc.font, total, left - mc.font.width(total) - 10, y + 3, 0xFF7CFC9B);
      }
      if (hovered && this.lot.action() != null) {
        graphics.text(mc.font, this.lot.action(), x + 22,
            y + this.getContentHeight() - 2, 0xFF7FD4FF);
      }
    }
  }
}
