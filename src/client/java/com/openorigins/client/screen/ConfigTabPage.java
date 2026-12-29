package com.openorigins.client.screen;

import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

/**
 * One config tab page hosting its feature list. Implemented directly instead of
 * extending GridLayoutTab: 26.2/26.3 construct the base with a title component,
 * 26.4 with no arguments, so a subclass cannot run on all three versions.
 */
public class ConfigTabPage implements Tab {
  private final FeatureList list;
  private final HeaderAndFooterLayout layout;
  private final Component title;
  private final GridLayout tabLayout = new GridLayout();

  public ConfigTabPage(ConfigTab tab, Component title, FeatureList list,
      HeaderAndFooterLayout layout) {
    this.title = title;
    this.list = list;
    this.layout = layout;
  }

  public FeatureList list() {
    return this.list;
  }

  /** Required by the 26.2/26.3 Tab interface; unused on 26.4. */
  public Component getTabTitle() {
    return this.title;
  }

  @Override
  public Component getTabExtraNarration() {
    return Component.empty();
  }

  @Override
  public void visitChildren(Consumer<AbstractWidget> childrenConsumer) {
    this.tabLayout.visitChildren(e -> {});
    childrenConsumer.accept(this.list);
  }

  @Override
  public void doLayout(ScreenRectangle rect) {
    this.tabLayout.setX(rect.left());
    this.tabLayout.setY(rect.top());
    this.tabLayout.arrangeElements();
    try {
      this.list.updateSizeAndPosition(rect.width(), this.layout.getContentHeight(),
          rect.left(), this.layout.getHeaderHeight());
    } catch (Throwable t) {
      this.list.updateSize(rect.width(), this.layout);
    }
  }

  @Override
  public Layout getLayout() {
    return this.tabLayout;
  }
}
