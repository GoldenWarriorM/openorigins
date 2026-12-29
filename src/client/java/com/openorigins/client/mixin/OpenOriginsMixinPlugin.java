package com.openorigins.client.mixin;

import java.util.List;
import java.util.Set;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Applies version-specific mixins only where their target class exists:
 * 26.4 moved chat suggestions to ClientSuggestionContext and the helmet tooltip
 * to SlotWidget, while 26.2/26.3 still use the old classes.
 */
public class OpenOriginsMixinPlugin implements IMixinConfigPlugin {
  private static final boolean IS_264 = classExists("net.minecraft.client.gui.GuiPipeline");

  private static boolean classExists(String name) {
    try {
      Class.forName(name, false, OpenOriginsMixinPlugin.class.getClassLoader());
      return true;
    } catch (Throwable t) {
      return false;
    }
  }

  @Override
  public void onLoad(String mixinPackage) {}

  @Override
  public String getRefMapperConfig() {
    return null;
  }

  @Override
  public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
    String name = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
    return switch (name) {
      case "AutoCompletionMixin", "HelmetCosmeticTooltipMixin" -> IS_264;
      case "AutoCompletionLegacyMixin" -> !IS_264;
      default -> true;
    };
  }

  @Override
  public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

  @Override
  public List<String> getMixins() {
    return null;
  }

  @Override
  public void preApply(String targetClassName, org.objectweb.asm.tree.ClassNode targetClass,
      String mixinClassName, IMixinInfo mixinInfo) {}

  @Override
  public void postApply(String targetClassName, org.objectweb.asm.tree.ClassNode targetClass,
      String mixinClassName, IMixinInfo mixinInfo) {}
}
