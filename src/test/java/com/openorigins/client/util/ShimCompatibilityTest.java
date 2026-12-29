package com.openorigins.client.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.component.TooltipDisplay;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Covers every VersionCompat/RenderCompat entry point that can run without a
 * window. Both the current-version path and the legacy paths that are resolved
 * reflectively are exercised through small fake managers/widgets.
 */
public class ShimCompatibilityTest {
  @BeforeAll
  static void bootstrap() {
    net.minecraft.SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
  }

  @Test
  void inputHelpersMatchTheRunningVersion() {
    int escape = VersionCompat.inputCode("KEY_ESCAPE");
    assertNotEquals(-1, escape, "KEY_ESCAPE must exist");
    assertTrue(VersionCompat.isEscape(escape));
    assertFalse(VersionCompat.isEscape(escape + 1));

    InputConstants.Key key = VersionCompat.makeKey(escape);
    assertFalse(VersionCompat.isUnbound(key));
    assertNotNull(VersionCompat.makeFallbackKey(30));
    assertTrue(VersionCompat.isKeyboardType(VersionCompat.keyboardTypeObject()));
    assertFalse(VersionCompat.isKeyboardType(null));
    assertFalse(VersionCompat.isKeyboardType("KEYBOARD"));

    InputConstants.Key unbound = VersionCompat.makeKey(VersionCompat.unboundValue());
    assertTrue(VersionCompat.isUnbound(unbound));
    assertTrue(VersionCompat.isUnbound((InputConstants.Key) null));
    assertTrue(VersionCompat.isUnbound((KeyMapping) null));

    KeyMapping bound = new KeyMapping("key.openorigins.selftest", escape,
        KeyMapping.Category.GAMEPLAY);
    assertNotNull(VersionCompat.mappingKey(bound));
    assertFalse(VersionCompat.isUnbound(bound));

    KeyMapping free = new KeyMapping("key.openorigins.selftest_free",
        VersionCompat.unboundValue(), KeyMapping.Category.GAMEPLAY);
    assertTrue(VersionCompat.isUnbound(free));

    assertNotEquals(-1, VersionCompat.mouseLeft());
    assertNotEquals(-1, VersionCompat.mouseRight());
    assertNotEquals(VersionCompat.mouseLeft(), VersionCompat.mouseRight());

    KeyEvent event = new KeyEvent(escape, 30, 0, false);
    int aux = VersionCompat.auxCode(event);
    assertNotEquals(-1, aux);
  }

  // ---------------------------------------------------------------------------
  // Resource listing through both ResourceManager signatures

  private interface Selector {
    boolean isIncluded(Identifier id);
  }

  public static class PredicateManager {
    public Map<Identifier, String> listResources(String dir, Predicate<Identifier> filter) {
      return Map.of(
          Identifier.fromNamespaceAndPath("minecraft", dir + "/en_us.json"), "ok",
          Identifier.fromNamespaceAndPath("minecraft", dir + "/de_de.json"), "ok",
          Identifier.fromNamespaceAndPath("othermod", dir + "/en_us.json"), "ok")
          .entrySet().stream()
          .filter(e -> filter.test(e.getKey()))
          .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
  }

  public static class SelectorManager {
    public Map<Identifier, String> listResources(String dir, Selector selector) {
      Map<Identifier, String> all = Map.of(
          Identifier.fromNamespaceAndPath("minecraft", dir + "/en_us.json"), "ok",
          Identifier.fromNamespaceAndPath("othermod", dir + "/en_us.json"), "ok");
      Map<Identifier, String> out = new java.util.HashMap<>();
      for (Map.Entry<Identifier, String> e : all.entrySet()) {
        if (selector.isIncluded(e.getKey())) {
          out.put(e.getKey(), e.getValue());
        }
      }
      return out;
    }
  }

  @Test
  void listResourcesResolvesPredicateAndSelectorManagers() {
    Predicate<Identifier> enUs = id -> id.getPath().endsWith("en_us.json");
    assertEquals(List.of("lang/en_us.json"),
        VersionCompat.listResources(new PredicateManager(), "lang", enUs));
    assertEquals(List.of("lang/en_us.json"),
        VersionCompat.listResources(new SelectorManager(), "lang", enUs));
    assertEquals(List.of(), VersionCompat.listResources(null, "lang", enUs));
    assertEquals(List.of(), VersionCompat.listResources(new PredicateManager(), " ", enUs));
    assertEquals(List.of(), VersionCompat.listResources(new PredicateManager(), "lang", null));
  }

  // ---------------------------------------------------------------------------
  // Super-call MethodHandle helpers

  public static class FakeBase {
    final List<String> calls = new ArrayList<>();

    public void extractRenderState(GuiGraphicsExtractor gfx) {
      calls.add("extractRenderState(gfx)");
    }

    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY,
        float partialTick) {
      calls.add("extractRenderState(gfx," + mouseX + "," + mouseY + "," + partialTick + ")");
    }

    public void extractBackground(GuiGraphicsExtractor gfx) {
      calls.add("extractBackground(gfx)");
    }

    public void extractBackground(GuiGraphicsExtractor gfx, int mouseX, int mouseY,
        float partialTick) {
      calls.add("extractBackground(gfx," + mouseX + "," + mouseY + "," + partialTick + ")");
    }

    public void extractWidgetRenderState(GuiGraphicsExtractor gfx) {
      calls.add("extractWidgetRenderState(gfx)");
    }

    public void extractWidgetRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY,
        float partialTick) {
      calls.add("extractWidgetRenderState(gfx," + mouseX + "," + mouseY + "," + partialTick + ")");
    }

    public void extractContents(GuiGraphicsExtractor gfx) {
      calls.add("extractContents(gfx)");
    }

    public void extractContents(GuiGraphicsExtractor gfx, int mouseX, int mouseY,
        float partialTick) {
      calls.add("extractContents(gfx," + mouseX + "," + mouseY + "," + partialTick + ")");
    }

    public void extractSlots(GuiGraphicsExtractor gfx) {
      calls.add("extractSlots(gfx)");
    }

    public void extractSlots(GuiGraphicsExtractor gfx, int mouseX, int mouseY) {
      calls.add("extractSlots(gfx," + mouseX + "," + mouseY + ")");
    }
  }

  public static class FakeChild extends FakeBase {}

  private static void checkSuper(FakeBase child, String name) {
    String expected = VersionCompat.IS_264
        ? name + "(gfx)"
        : name + "(gfx,12,34" + (name.equals("extractSlots") ? ")" : ",0.5)");
    child.calls.clear();
    VersionCompat.withMouse(12, 34, 0.5f, () -> {
      switch (name) {
        case "extractRenderState" -> VersionCompat.superExtractRenderState(child, null);
        case "extractBackground" -> VersionCompat.superExtractBackground(child, null);
        case "extractWidgetRenderState" ->
            VersionCompat.superExtractWidgetRenderState(child, null);
        case "extractContents" -> VersionCompat.superExtractContents(child, null);
        case "extractSlots" -> VersionCompat.superExtractSlots(child, null);
        default -> throw new IllegalArgumentException(name);
      }
    });
    assertEquals(List.of(expected), child.calls, name);
  }

  @Test
  void superHelpersInvokeTheVersionCorrectOverload() {
    FakeChild child = new FakeChild();
    checkSuper(child, "extractRenderState");
    checkSuper(child, "extractBackground");
    checkSuper(child, "extractWidgetRenderState");
    checkSuper(child, "extractContents");
    checkSuper(child, "extractSlots");
  }

  @Test
  void withMouseRunsAndRestoresNestedState() {
    List<String> order = new ArrayList<>();
    VersionCompat.withMouse(5, 6, 0.25f, () -> {
      order.add("outer");
      if (!VersionCompat.IS_264) {
        assertEquals(5, VersionCompat.mouseX(null));
        assertEquals(6, VersionCompat.mouseY(null));
        assertEquals(0.25f, VersionCompat.partialTicks(null));
      }
      VersionCompat.withMouse(7, 8, 0.75f, () -> {
        order.add("inner");
        if (!VersionCompat.IS_264) {
          assertEquals(7, VersionCompat.mouseX(null));
          assertEquals(8, VersionCompat.mouseY(null));
          assertEquals(0.75f, VersionCompat.partialTicks(null));
        }
      });
      if (!VersionCompat.IS_264) {
        assertEquals(5, VersionCompat.mouseX(null));
        assertEquals(6, VersionCompat.mouseY(null));
        assertEquals(0.25f, VersionCompat.partialTicks(null));
      }
      order.add("after");
    });
    assertEquals(List.of("outer", "inner", "after"), order);
  }

  @Test
  void guiPipelineAndRotationAreAvailable() {
    assertNotNull(VersionCompat.guiTexturedPipeline());
    PoseStack poseStack = new PoseStack();
    var before = new org.joml.Matrix4f(poseStack.last().pose());
    VersionCompat.rotate(poseStack, Axis.YP.rotationDegrees(180.0F));
    assertNotEquals(before, new org.joml.Matrix4f(poseStack.last().pose()));
  }

  // ---------------------------------------------------------------------------
  // Widget helpers

  private static class DummyWidget extends AbstractWidget {
    DummyWidget() {
      super(0, 0, 10, 10, Component.literal("selftest"));
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
  }

  @Test
  void setVisibleTogglesWidgetVisibility() throws Exception {
    AbstractWidget widget = new DummyWidget();
    var field = AbstractWidget.class.getDeclaredField("visible");
    field.setAccessible(true);
    assertTrue(field.getBoolean(widget));
    VersionCompat.setVisible(widget, false);
    assertFalse(field.getBoolean(widget));
    VersionCompat.setVisible(widget, true);
    assertTrue(field.getBoolean(widget));
    VersionCompat.setVisible(null, false);
  }

  @Test
  void spriteIconBuilderHelpersBuildButtons() {
    SpriteIconButton.Builder byWidth = VersionCompat.builderWidth(SpriteIconButton.builder(
        Component.literal("width"), b -> {}, true), 20);
    Button widthButton = byWidth.sprite(Identifier.fromNamespaceAndPath("openorigins", "reset"),
        8, 8).withTootip().build();
    assertEquals(20, widthButton.getWidth());
    assertEquals(20, widthButton.getHeight());

    SpriteIconButton.Builder bySize = VersionCompat.builderSize(SpriteIconButton.builder(
        Component.literal("size"), b -> {}, true), 16, 14);
    Button sizeButton = bySize.sprite(Identifier.fromNamespaceAndPath("openorigins", "reset"),
        8, 8).withTootip().build();
    assertEquals(16, sizeButton.getWidth());
    assertEquals(14, sizeButton.getHeight());

    SpriteIconButton.Builder byTooltip = VersionCompat.builderTooltip(
        VersionCompat.builderWidth(SpriteIconButton.builder(
            Component.literal("tip"), b -> {}, true), 20),
        Component.literal("tooltip"));
    Button tooltipButton = byTooltip.sprite(
        Identifier.fromNamespaceAndPath("openorigins", "reset"), 8, 8).withTootip().build();
    assertEquals(20, tooltipButton.getWidth());
  }

  @Test
  void missingScreenInputsAreHandledDefensively() {
    assertFalse(VersionCompat.isLeftMousePressed());
    assertEquals(-1, VersionCompat.hoveredSlotIndex(new Object()));
    assertEquals(-1, VersionCompat.hoveredSlotIndex(null));
  }

  // ---------------------------------------------------------------------------
  // Registry/component shims

  @Test
  void registryAndTooltipShimsRoundTrip() {
    RegistryAccess access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    Object raw = VersionCompat.registryBuf(Unpooled.buffer(), access, access);
    assertTrue(raw instanceof RegistryFriendlyByteBuf);
    RegistryFriendlyByteBuf buf = (RegistryFriendlyByteBuf) raw;
    buf.writeVarInt(42);
    assertEquals(42, buf.readVarInt());

    assertNotNull(VersionCompat.registriesOf(buf));
    Object ids = VersionCompat.idsOf(buf);
    if (VersionCompat.IS_264) {
      assertNotNull(ids);
    } else {
      assertNull(ids);
    }

    RegistryOps<net.minecraft.nbt.Tag> nbtOps = VersionCompat.registryOps(access);
    assertNotNull(nbtOps);
    assertNotNull(VersionCompat.registryOps(JsonOps.INSTANCE, access));

    LinkedHashSet<net.minecraft.core.component.DataComponentType<?>> hidden =
        new LinkedHashSet<>(List.of(DataComponents.ENCHANTMENTS));
    TooltipDisplay display = VersionCompat.tooltipDisplay(true, hidden);
    assertTrue(display.hideTooltip());
    assertTrue(display.hiddenComponents().contains(DataComponents.ENCHANTMENTS));
    TooltipDisplay shown = VersionCompat.tooltipDisplay(false, hidden);
    assertFalse(shown.hideTooltip());
  }

  // ---------------------------------------------------------------------------
  // RenderCompat

  @Test
  void renderCompatInvokesSubmitModelOnACollector() {
    AtomicReference<Method> invoked = new AtomicReference<>();
    SubmitNodeCollector collector = (SubmitNodeCollector) Proxy.newProxyInstance(
        SubmitNodeCollector.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class},
        (proxy, method, args) -> {
          invoked.set(method);
          if (method.getName().equals("equals")) {
            return proxy == (args == null ? null : args[0]);
          }
          if (method.getName().equals("hashCode")) {
            return System.identityHashCode(proxy);
          }
          return null;
        });
    RenderCompat.submitModel(collector, null, new Object(), new PoseStack(), null, 0, 0, 0);
    Method method = invoked.get();
    assertNotNull(method);
    assertEquals("submitModel", method.getName());
    assertTrue(method.getParameterCount() == 7 || method.getParameterCount() == 8);
  }
}
