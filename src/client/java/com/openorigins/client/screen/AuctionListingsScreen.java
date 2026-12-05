package com.openorigins.client.screen;

import com.openorigins.client.util.AuctionPriceDb;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Live auction lots gathered while browsing /ah. Unlike the price database this
 * is a flat board of individual listings: what is on sale, for how much and how
 * long it is still running.
 */
public final class AuctionListingsScreen extends Screen {
  private enum Sort {
    ENDING("menu.openorigins.ahlistings.sort_ending"),
    CHEAP("menu.openorigins.ahlistings.sort_cheap"),
    PRICEY("menu.openorigins.ahlistings.sort_pricey");

    final String labelKey;

    Sort(String labelKey) {
      this.labelKey = labelKey;
    }

    Sort next() {
      return values()[(ordinal() + 1) % values().length];
    }
  }

  private static final int PAD = 4;
  private EditBox search;
  private Button sortButton;
  private ListingList list;
  private String query = "";
  private Sort sort = Sort.ENDING;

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

    this.sortButton = Button.builder(Component.translatable(this.sort.labelKey), button -> {
      this.sort = this.sort.next();
      this.sortButton.setMessage(Component.translatable(this.sort.labelKey));
      refresh();
    }).bounds(PAD + 186, top, 150, 20).build();
    this.addRenderableWidget(this.sortButton);

    this.addRenderableWidget(Button.builder(
        Component.translatable("menu.openorigins.ahlistings.refresh"), button -> refresh())
        .bounds(PAD + 342, top, 70, 20).build());

    this.list = new ListingList(this.minecraft, this.width - PAD * 2, this.height - top - 30,
        top + 24, 22);
    this.list.setX(PAD);
    this.addRenderableWidget(this.list);
    refresh();
  }

  private void refresh() {
    if (this.list == null) {
      return;
    }
    String needle = this.query.strip().toLowerCase(Locale.ROOT);
    List<AuctionPriceDb.Listing> rows = new ArrayList<>();
    for (AuctionPriceDb.Listing listing : AuctionPriceDb.activeListings()) {
      if (needle.isEmpty() || listing.name().toLowerCase(Locale.ROOT).contains(needle)) {
        rows.add(listing);
      }
    }
    Comparator<AuctionPriceDb.Listing> order = switch (this.sort) {
      case ENDING -> Comparator.comparingLong(AuctionPriceDb.Listing::endsAt);
      case CHEAP -> Comparator.comparingDouble(AuctionPriceDb.Listing::unit);
      case PRICEY -> Comparator.comparingDouble(AuctionPriceDb.Listing::unit).reversed();
    };
    rows.sort(order.thenComparing(AuctionPriceDb.Listing::name));
    this.list.replaceEntries(rows.stream().map(row -> new ListingRow(row)).toList());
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

  /** "2d 4h", "17m": coarse remainder, enough to judge a lot. */
  static String timeLeft(long endsAt) {
    long ms = endsAt - System.currentTimeMillis();
    if (ms <= 0) {
      return "-";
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

  private static final class ListingList extends ObjectSelectionList<ListingRow> {
    ListingList(Minecraft mc, int width, int height, int y, int itemHeight) {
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

  private static final class ListingRow extends ObjectSelectionList.Entry<ListingRow> {
    private final AuctionPriceDb.Listing listing;

    ListingRow(AuctionPriceDb.Listing listing) {
      this.listing = listing;
    }

    @Override
    public Component getNarration() {
      return Component.literal(this.listing.name());
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
        boolean hovered, float partialTick) {
      Minecraft mc = Minecraft.getInstance();
      int x = this.getContentX();
      int y = this.getContentY();
      ItemStack icon = AuctionPriceDb.iconFor(this.listing.key());
      if (icon != null && !icon.isEmpty()) {
        graphics.item(icon, x, y + 3);
      }
      Component name = AuctionPriceDb.styledName(this.listing.key());
      graphics.text(mc.font, name != null ? name : Component.literal(this.listing.name()),
          x + 20, y + 3, 0xFFFFFFFF);

      String price = AuctionPriceDb.format(this.listing.unit() * this.listing.count());
      String unit = AuctionPriceDb.format(this.listing.unit());
      int right = this.getContentX() + this.getContentWidth() - 4;
      int left = right;
      String left3 = timeLeft(this.listing.endsAt());
      left -= mc.font.width(left3) + 10;
      graphics.text(mc.font, left3, left, y + 3, 0xFFFFD86B);
      String seller = AuctionPriceDb.sellerNick(this.listing.seller());
      left -= mc.font.width(seller) + 12;
      graphics.text(mc.font, seller, left, y + 3, 0xFFAAAAAA);
      String stack = this.listing.count() > 1
          ? "x" + this.listing.count() + "  " + price + " (" + unit + " ea)"
          : price;
      graphics.text(mc.font, stack, left - mc.font.width(stack) - 12, y + 3, 0xFF7CFC9B);
    }
  }
}
