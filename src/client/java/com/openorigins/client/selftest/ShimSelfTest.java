package com.openorigins.client.selftest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.JsonOps;
import com.openorigins.client.screen.AuctionDbScreen;
import com.openorigins.client.screen.ConfigScreen;
import com.openorigins.client.screen.HudPositionScreen;
import com.openorigins.client.screen.OaEmojiPanel;
import com.openorigins.client.screen.RadialColorScreen;
import com.openorigins.client.screen.RadialCustomScreen;
import com.openorigins.client.screen.RadialEditorScreen;
import com.openorigins.client.screen.RadialIconScreen;
import com.openorigins.client.screen.SetHomeScreen;
import com.openorigins.client.screen.TeleportMenuScreen;
import com.openorigins.client.util.RenderCompat;
import com.openorigins.client.util.VersionCompat;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.component.TooltipDisplay;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Automated in-game check for every API that goes through VersionCompat /
 * RenderCompat. Enabled with -Dopenorigins.selftest=true. Runs after the title
 * screen appears, walks the shim-dependent screens and writes a PASS/FAIL report
 * to logs/openorigins_shim_selftest.txt.
 */
public final class ShimSelfTest {
  private static final Logger LOG = LoggerFactory.getLogger("openorigins-selftest");
  private static final String PROP = "openorigins.selftest";
  private static final String ENV = "OPENORIGINS_SELFTEST";

  private enum Status { PASS, FAIL, SKIP }

  private record Result(String name, Status status, String detail) {}

  private record SmokeCase(String name, Supplier<Screen> supplier, boolean cycleTabs) {}

  private static final List<Result> results = new ArrayList<>();
  private static boolean installed;
  private static int phase; // 0 wait, 1 scene, 2 smoke screens, 3 done
  private static int readyTicks;
  private static int waitTicks;
  private static boolean oobeDismissed;
  private static int phaseTicks;
  private static long startedAt;
  private static boolean sceneDone;
  private static List<SmokeCase> smokeCases = List.of();
  private static int smokeIndex;
  private static int smokeTicks;
  private static SmokeCase currentCase;
  private static Screen currentScreen;
  private static int configTabTotal;
  private static int configTabCursor;

  private ShimSelfTest() {}

  public static void registerIfEnabled() {
    if (installed) {
      return;
    }
    String prop = System.getProperty(PROP);
    String env = System.getenv(ENV);
    boolean enabled = isOn(prop) || isOn(env);
    if (!enabled) {
      return;
    }
    installed = true;
    LOG.info("[openorigins-selftest] enabled");
    ClientTickEvents.END_CLIENT_TICK.register(ShimSelfTest::tick);
  }

  private static boolean isOn(String value) {
    return value != null && (value.equalsIgnoreCase("true") || value.equals("1")
        || value.equalsIgnoreCase("yes") || value.equalsIgnoreCase("on"));
  }

  private static void tick(Minecraft mc) {
    try {
      switch (phase) {
        case 0 -> tickWait(mc);
        case 1 -> tickScene(mc);
        case 2 -> tickSmoke(mc);
        default -> {}
      }
    } catch (Throwable t) {
      record("selftest-harness", Status.FAIL, message(t));
      LOG.error("[openorigins-selftest] harness failure", t);
      finish(mc);
    }
  }

  private static void tickWait(Minecraft mc) {
    waitTicks++;
    Screen current = mc.gui.screen();
    if (current != null && current.getClass().getName()
        .equals("net.minecraft.client.gui.screens.AccessibilityOnboardingScreen")) {
      if (!oobeDismissed) {
        oobeDismissed = true;
        try {
          Method onClose = current.getClass().getMethod("onClose");
          onClose.invoke(current);
          LOG.info("[openorigins-selftest] pressed Continue on accessibility onboarding");
        } catch (Throwable t) {
          record("accessibility-onboarding", Status.FAIL, message(t));
        }
      }
      readyTicks = 0;
      if (waitTicks >= 1200) {
        record("wait-title-screen", Status.FAIL, "title screen did not appear in 1200 ticks");
        finish(mc);
      }
      return;
    }
    if (mc.font == null || mc.getWindow() == null || mc.getResourceManager() == null
        || current == null
        || !current.getClass().getName()
            .equals("net.minecraft.client.gui.screens.TitleScreen")) {
      readyTicks = 0;
      if (waitTicks == 1200) {
        record("wait-title-screen", Status.FAIL, "title screen did not appear in 1200 ticks");
        finish(mc);
      }
      return;
    }
    if (++readyTicks < 10) {
      return;
    }
    startedAt = System.currentTimeMillis();
    runDirectChecks(mc);
    phase = 1;
    phaseTicks = 0;
    sceneDone = false;
    try {
      mc.gui.setScreen(new ShimSceneScreen());
    } catch (Throwable t) {
      record("scene:open", Status.FAIL, message(t));
      finish(mc);
    }
  }

  private static void tickScene(Minecraft mc) {
    phaseTicks++;
    if (sceneDone && phaseTicks >= 3) {
      startSmoke(mc);
    }
  }

  // ---------------------------------------------------------------------------
  // Direct (API-level) checks

  private static void runDirectChecks(Minecraft mc) {
    check("version-flags", () -> {
      boolean guiPipeline = classExists("net.minecraft.client.gui.GuiPipeline");
      require(VersionCompat.IS_264 == guiPipeline,
          "IS_264=" + VersionCompat.IS_264 + " guiPipeline=" + guiPipeline);
      boolean hasKeyboard;
      try {
        com.mojang.blaze3d.platform.InputConstants.Type.valueOf("KEYBOARD");
        hasKeyboard = true;
      } catch (Throwable t) {
        hasKeyboard = false;
      }
      require(VersionCompat.IS_SDL == hasKeyboard,
          "IS_SDL=" + VersionCompat.IS_SDL + " KEYBOARD=" + hasKeyboard);
      require(VersionCompat.isKeyboardType(VersionCompat.keyboardTypeObject()),
          "keyboardTypeObject is not a keyboard type");
      LOG.info("[openorigins-selftest] mc={} openorigins={} loader={} IS_264={} IS_SDL={}",
          modVersion("minecraft"), modVersion("openorigins"), modVersion("fabricloader"),
          VersionCompat.IS_264, VersionCompat.IS_SDL);
    });

    check("input-helpers", () -> {
      int escape = VersionCompat.inputCode("KEY_ESCAPE");
      require(escape != -1, "KEY_ESCAPE missing");
      require(VersionCompat.isEscape(escape), "isEscape(KEY_ESCAPE) false");
      require(!VersionCompat.isEscape(escape + 1), "isEscape(KEY_ESCAPE+1) true");
      var key = VersionCompat.makeKey(escape);
      require(!VersionCompat.isUnbound(key), "makeKey(KEY_ESCAPE) unbound");
      require(VersionCompat.makeFallbackKey(30) != null, "makeFallbackKey null");
      require(VersionCompat.isKeyboardType(VersionCompat.keyboardTypeObject()),
          "keyboard type check failed");
      require(!VersionCompat.isKeyboardType(null), "isKeyboardType(null) true");
      int unbound = VersionCompat.unboundValue();
      require(VersionCompat.isUnbound(VersionCompat.makeKey(unbound)),
          "makeKey(unboundValue) not unbound");
      require(VersionCompat.isUnbound((net.minecraft.client.KeyMapping) null),
          "isUnbound(null KeyMapping) false");
      KeyMapping bound = new KeyMapping("key.openorigins.selftest", escape,
          KeyMapping.Category.GAMEPLAY);
      require(VersionCompat.mappingKey(bound) != null, "mappingKey null");
      require(!VersionCompat.isUnbound(bound), "bound KeyMapping reported unbound");
      KeyMapping free = new KeyMapping("key.openorigins.selftest_free", unbound,
          KeyMapping.Category.GAMEPLAY);
      require(VersionCompat.isUnbound(free), "unbound KeyMapping reported bound");
      require(VersionCompat.mouseLeft() != -1 && VersionCompat.mouseRight() != -1,
          "mouse codes are -1");
      require(VersionCompat.mouseLeft() != VersionCompat.mouseRight(),
          "mouseLeft == mouseRight");
    });

    check("key-event-aux", () -> {
      KeyEvent event = null;
      for (Constructor<?> c : KeyEvent.class.getConstructors()) {
        Class<?>[] p = c.getParameterTypes();
        if (p.length == 4 && p[0] == int.class && p[1] == int.class && p[2] == int.class
            && p[3] == boolean.class) {
          event = (KeyEvent) c.newInstance(VersionCompat.inputCode("KEY_ESCAPE"), 30, 0, false);
          break;
        }
        if (p.length == 3 && p[0] == int.class && p[1] == int.class && p[2] == int.class) {
          event = (KeyEvent) c.newInstance(VersionCompat.inputCode("KEY_ESCAPE"), 30, 0);
          break;
        }
      }
      require(event != null, "no KeyEvent constructor found");
      int aux = VersionCompat.auxCode(event);
      require(aux == 30, "auxCode=" + aux + " expected 30");
    });

    check("list-resources-real", () -> {
      require(mc.getResourceManager() != null, "resource manager null");
      List<String> found = VersionCompat.listResources(mc.getResourceManager(), "lang",
          id -> "minecraft".equals(id.getNamespace()) && id.getPath().endsWith("en_us.json"));
      require(!found.isEmpty() && found.stream().anyMatch(p -> p.endsWith("en_us.json")),
          "lang/en_us.json not found: " + found);
    });

    check("gui-pipeline", () -> require(VersionCompat.guiTexturedPipeline() != null,
        "guiTexturedPipeline null"));

    check("rotate", () -> {
      PoseStack poseStack = new PoseStack();
      var before = new org.joml.Matrix4f(poseStack.last().pose());
      VersionCompat.rotate(poseStack, Axis.YP.rotationDegrees(180.0F));
      require(!before.equals(new org.joml.Matrix4f(poseStack.last().pose())),
          "pose was not changed");
    });

    check("with-mouse", () -> {
      List<String> calls = new ArrayList<>();
      VersionCompat.withMouse(123, 45, 0.5f, () -> {
        calls.add("outer");
        if (!VersionCompat.IS_264) {
          eq(123, VersionCompat.mouseX(null), "mouseX");
          eq(45, VersionCompat.mouseY(null), "mouseY");
          eq(0.5f, VersionCompat.partialTicks(null), "partialTicks");
        }
        VersionCompat.withMouse(7, 8, 0.25f, () -> {
          calls.add("inner");
          if (!VersionCompat.IS_264) {
            eq(7, VersionCompat.mouseX(null), "nested mouseX");
            eq(8, VersionCompat.mouseY(null), "nested mouseY");
            eq(0.25f, VersionCompat.partialTicks(null), "nested partialTicks");
          }
        });
        if (!VersionCompat.IS_264) {
          eq(123, VersionCompat.mouseX(null), "restored mouseX");
          eq(45, VersionCompat.mouseY(null), "restored mouseY");
        }
        calls.add("after");
      });
      eq(List.of("outer", "inner", "after"), calls, "withMouse order");
    });

    check("super-helpers", () -> {
      SuperChild child = new SuperChild();
      for (String name : List.of("extractRenderState", "extractBackground",
          "extractWidgetRenderState", "extractContents", "extractSlots")) {
        child.calls.clear();
        VersionCompat.withMouse(12, 34, 0.5f, () -> invokeSuper(child, name));
        String expected = VersionCompat.IS_264
            ? name + "(gfx)"
            : name + "(gfx,12,34" + (name.equals("extractSlots") ? ")" : ",0.5)");
        eq(List.of(expected), child.calls, name);
      }
    });

    check("set-visible", () -> {
      Button button = Button.builder(Component.literal("visibility"),
          b -> {}).bounds(0, 0, 20, 20).build();
      Field visible = AbstractWidget.class.getDeclaredField("visible");
      visible.setAccessible(true);
      require(visible.getBoolean(button), "button initially hidden");
      VersionCompat.setVisible(button, false);
      require(!visible.getBoolean(button), "setVisible(false) had no effect");
      VersionCompat.setVisible(button, true);
      require(visible.getBoolean(button), "setVisible(true) had no effect");
      VersionCompat.setVisible(null, false);
    });

    check("sprite-icon-builders", () -> {
      Identifier icon = Identifier.fromNamespaceAndPath("openorigins", "reset");
      Button byWidth = VersionCompat.builderWidth(SpriteIconButton.builder(
          Component.literal("width"), b -> {}, true), 20)
          .sprite(icon, 8, 8).withTootip().build();
      eq(20, byWidth.getWidth(), "builderWidth width");
      eq(20, byWidth.getHeight(), "builderWidth height");
      Button bySize = VersionCompat.builderSize(SpriteIconButton.builder(
          Component.literal("size"), b -> {}, true), 16, 14)
          .sprite(icon, 8, 8).withTootip().build();
      eq(16, bySize.getWidth(), "builderSize width");
      eq(14, bySize.getHeight(), "builderSize height");
      Button byTooltip = VersionCompat.builderTooltip(
          VersionCompat.builderWidth(SpriteIconButton.builder(
              Component.literal("tip"), b -> {}, true), 20),
          Component.literal("tooltip"))
          .sprite(icon, 8, 8).withTootip().build();
      eq(20, byTooltip.getWidth(), "builderTooltip width");
    });

    check("is-left-mouse-pressed", () ->
        VersionCompat.isLeftMousePressed());

    check("hovered-slot-index", () -> {
      eq(-1, VersionCompat.hoveredSlotIndex(new Object()), "random object");
      eq(-1, VersionCompat.hoveredSlotIndex(null), "null screen");
    });

    check("register-texture", () -> {
      Identifier id = Identifier.fromNamespaceAndPath("openorigins", "shim_selftest_tex");
      NativeImage image = new NativeImage(4, 4, false);
      image.fillRect(0, 0, 4, 4, 0xFFFFFFFF);
      VersionCompat.registerTexture(mc, id, "shim-selftest", image);
      Method get = mc.getTextureManager().getClass().getMethod("getTexture", Identifier.class);
      Object texture = get.invoke(mc.getTextureManager(), id);
      require(texture != null, "getTexture returned null after registerTexture");
      try {
        Method release = mc.getTextureManager().getClass().getMethod("release", Identifier.class);
        release.invoke(mc.getTextureManager(), id);
      } catch (Throwable ignored) {
      }
    });

    check("registry-shims", () -> {
      Object access = null;
      for (Method m : RegistryAccess.class.getMethods()) {
        if (m.getName().equals("fromRegistryOfRegistries") && m.getParameterCount() == 1) {
          access = m.invoke(null, BuiltInRegistries.REGISTRY);
          break;
        }
      }
      require(access != null, "RegistryAccess.fromRegistryOfRegistries missing");
      Object raw = VersionCompat.registryBuf(Unpooled.buffer(), access, access);
      require(raw instanceof RegistryFriendlyByteBuf, "registryBuf returned " + raw);
      RegistryFriendlyByteBuf buf = (RegistryFriendlyByteBuf) raw;
      buf.writeVarInt(42);
      eq(42, buf.readVarInt(), "buffer round trip");
      require(VersionCompat.registriesOf(buf) != null, "registriesOf null");
      Object ids = VersionCompat.idsOf(buf);
      if (VersionCompat.IS_264) {
        require(ids != null, "idsOf null on 26.4");
      } else {
        require(ids == null, "idsOf non-null before 26.4");
      }
      RegistryOps<net.minecraft.nbt.Tag> nbtOps = VersionCompat.registryOps(access);
      require(nbtOps != null, "registryOps(nbt) null");
      require(VersionCompat.registryOps(JsonOps.INSTANCE, access) != null,
          "registryOps(json) null");
      LinkedHashSet<net.minecraft.core.component.DataComponentType<?>> hidden =
          new LinkedHashSet<>(List.of(DataComponents.ENCHANTMENTS));
      TooltipDisplay display = VersionCompat.tooltipDisplay(true, hidden);
      require(display.hideTooltip(), "hideTooltip not set");
      require(display.hiddenComponents().contains(DataComponents.ENCHANTMENTS),
          "hidden component missing");
      require(!VersionCompat.tooltipDisplay(false, hidden).hideTooltip(),
          "hideTooltip false not preserved");
    });

    check("render-compat-submit-model", () -> {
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
      require(method != null && method.getName().equals("submitModel"),
          "submitModel not invoked: " + method);
    });
  }

  private static void invokeSuper(SuperBase target, String name) {
    switch (name) {
      case "extractRenderState" -> VersionCompat.superExtractRenderState(target, null);
      case "extractBackground" -> VersionCompat.superExtractBackground(target, null);
      case "extractWidgetRenderState" ->
          VersionCompat.superExtractWidgetRenderState(target, null);
      case "extractContents" -> VersionCompat.superExtractContents(target, null);
      case "extractSlots" -> VersionCompat.superExtractSlots(target, null);
      default -> throw new IllegalArgumentException(name);
    }
  }

  // ---------------------------------------------------------------------------
  // Scene: real GuiGraphicsExtractor checks

  private static final class ShimSceneScreen extends Screen {
    private boolean ranChecks;
    private EditBox probeInput;
    private OaEmojiPanel probePanel;

    ShimSceneScreen() {
      super(Component.literal("OpenOrigins shim self-test"));
    }

    @Override
    protected void init() {
      this.probeInput = new EditBox(this.font, 4, this.height - 60, 120, 12,
          Component.literal(":smile:"));
      this.probePanel = new OaEmojiPanel(this.probeInput, this.height);
      this.addRenderableWidget(this.probeInput);
      this.addRenderableWidget(this.probePanel);
      this.addRenderableWidget(Button.builder(Component.literal("probe"), b -> {})
          .bounds(this.width / 2 - 30, 4, 60, 16).build());
    }

    /** 26.2/26.3 Screen passes the mouse coordinates as arguments. */
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY,
        float partialTick) {
      VersionCompat.withMouse(mouseX, mouseY, partialTick, () -> this.extractRenderState(gfx));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx) {
      if (!ranChecks) {
        ranChecks = true;
        runSceneChecks(gfx, this.probePanel);
        sceneDone = true;
      }
      VersionCompat.superExtractRenderState(this, gfx);
    }

    @Override
    public boolean isPauseScreen() {
      return false;
    }
  }

  private static void runSceneChecks(GuiGraphicsExtractor gfx, OaEmojiPanel panel) {
    check("scene:gui-pipeline", () -> require(VersionCompat.guiTexturedPipeline() != null,
        "pipeline null with real graphics"));

    check("scene:mouse-and-partial", () -> {
      VersionCompat.withMouse(11, 22, 0.5f, () -> {
        if (VersionCompat.IS_264) {
          eq(gfx.mouseX(), VersionCompat.mouseX(gfx), "mouseX");
          eq(gfx.mouseY(), VersionCompat.mouseY(gfx), "mouseY");
          eq(gfx.partialTicks(), VersionCompat.partialTicks(gfx), "partialTicks");
        } else {
          eq(11, VersionCompat.mouseX(gfx), "legacy mouseX");
          eq(22, VersionCompat.mouseY(gfx), "legacy mouseY");
          eq(0.5f, VersionCompat.partialTicks(gfx), "legacy partialTicks");
        }
      });
    });

    check("scene:extract-without-mouse", () -> {
      boolean[] ran = {false};
      VersionCompat.extractWithoutMouse(gfx, () -> ran[0] = true);
      require(ran[0], "body did not run");
    });

    check("scene:blit-targets", () -> {
      Object pipeline = VersionCompat.guiTexturedPipeline();
      require(hasBlitMethod(gfx, pipeline, "blit", 9),
          "no blit(pipeline, texture, ... 9 args) on " + gfx.getClass().getName());
      require(hasBlitMethod(gfx, pipeline, "blit", 11),
          "no blitFull-style 11-arg blit on " + gfx.getClass().getName());
      require(hasBlitMethod(gfx, pipeline, "blitSprite", 5),
          "no blitSprite(pipeline, ... 5 args) on " + gfx.getClass().getName());
    });

    check("scene:blit-and-blit-sprite", () -> {
      Identifier texture =
          Identifier.fromNamespaceAndPath("openorigins", "textures/gui/sprites/mod_icon.png");
      VersionCompat.blit(gfx, texture, 8, 28, 0.0f, 0.0f, 16, 16, 16, 16);
      VersionCompat.blitFull(gfx, texture, 28, 28, 0.0f, 0.0f, 16, 16, 16, 16, 16, 16);
      VersionCompat.blitSprite(gfx, Identifier.fromNamespaceAndPath("openorigins", "reset"),
          48, 28, 16, 16);
      VersionCompat.blitSprite(gfx, Identifier.withDefaultNamespace("container/slot"),
          68, 28, 16, 16);
    });

    check("scene:render-widget", () -> {
      Button probe = Button.builder(Component.literal("render-widget"), b -> {})
          .bounds(4, 4, 70, 16).build();
      VersionCompat.renderWidget(probe, gfx);
    });

    check("scene:emoji-panel-shim", () -> {
      require(panel != null, "emoji panel was not created");
      panel.extractRenderState(gfx);
    });
  }

  private static boolean hasBlitMethod(GuiGraphicsExtractor gfx, Object pipeline, String name,
      int argsAfterPipeline) {
    if (pipeline == null) {
      return false;
    }
    for (Method m : gfx.getClass().getMethods()) {
      if (m.getName().equals(name) && m.getParameterCount() == argsAfterPipeline + 1
          && m.getParameterTypes()[0].isInstance(pipeline)) {
        return true;
      }
    }
    return false;
  }

  // ---------------------------------------------------------------------------
  // Smoke test of every screen that draws through the shim

  private static void startSmoke(Minecraft mc) {
    smokeCases = List.of(
        new SmokeCase("ConfigScreen", () -> new ConfigScreen(null), true),
        new SmokeCase("HudPositionScreen", () -> new HudPositionScreen(null), false),
        new SmokeCase("TeleportMenuScreen", TeleportMenuScreen::new, false),
        new SmokeCase("RadialEditorScreen", RadialEditorScreen::new, false),
        new SmokeCase("RadialIconScreen",
            () -> RadialIconScreen.forButton("self-test", null, value -> {}), false),
        new SmokeCase("RadialCustomScreen", () -> new RadialCustomScreen(null), false),
        new SmokeCase("RadialColorScreen",
            () -> new RadialColorScreen("#5FB2FF", 0x5FB2FF, value -> {}), false),
        new SmokeCase("AuctionDbScreen", AuctionDbScreen::new, false),
        new SmokeCase("SetHomeScreen", SetHomeScreen::new, false));
    smokeIndex = 0;
    smokeTicks = 0;
    currentCase = null;
    currentScreen = null;
    phase = 2;
    openNextSmoke(mc);
  }

  private static void openNextSmoke(Minecraft mc) {
    while (smokeIndex < smokeCases.size()) {
      SmokeCase c = smokeCases.get(smokeIndex);
      try {
        Screen s = c.supplier.get();
        mc.gui.setScreen(s);
        currentCase = c;
        currentScreen = s;
        smokeTicks = 0;
        configTabTotal = 0;
        configTabCursor = 0;
        if (c.cycleTabs) {
          Field pages = ConfigScreen.class.getDeclaredField("pages");
          pages.setAccessible(true);
          Object value = pages.get(s);
          configTabTotal = value != null && value.getClass().isArray()
              ? java.lang.reflect.Array.getLength(value) : 0;
        }
        LOG.info("[openorigins-selftest] screen {}", c.name);
        return;
      } catch (Throwable t) {
        record("screen:" + c.name, Status.FAIL, message(t));
        smokeIndex++;
      }
    }
    finish(mc);
  }

  private static void tickSmoke(Minecraft mc) {
    if (currentCase == null) {
      openNextSmoke(mc);
      return;
    }
    smokeTicks++;
    if (currentCase.cycleTabs) {
      if (configTabTotal > 1 && smokeTicks % 2 == 0 && configTabCursor < configTabTotal - 1) {
        configTabCursor++;
        try {
          Method selectTab = ConfigScreen.class.getDeclaredMethod("selectTab", int.class);
          selectTab.setAccessible(true);
          selectTab.invoke(currentScreen, configTabCursor);
        } catch (Throwable t) {
          throw new IllegalStateException("ConfigScreen tab " + configTabCursor + ": "
              + message(t), t);
        }
      }
      int hold = 2 * Math.max(1, configTabTotal) + 2;
      if (smokeTicks >= hold) {
        record("screen:" + currentCase.name, Status.PASS, "tabs=" + configTabTotal);
        smokeIndex++;
        currentCase = null;
        currentScreen = null;
        openNextSmoke(mc);
      }
    } else if (smokeTicks >= 4) {
      record("screen:" + currentCase.name, Status.PASS, "");
      smokeIndex++;
      currentCase = null;
      currentScreen = null;
      openNextSmoke(mc);
    }
  }

  private static void finish(Minecraft mc) {
    if (phase == 3) {
      return;
    }
    phase = 3;
    writeReport(true);
    long passed = results.stream().filter(r -> r.status == Status.PASS).count();
    long failed = results.stream().filter(r -> r.status == Status.FAIL).count();
    long skipped = results.stream().filter(r -> r.status == Status.SKIP).count();
    LOG.info("[openorigins-selftest] DONE pass={} fail={} skip={} report={}",
        passed, failed, skipped, reportPath());
    try {
      mc.gui.setScreen(new ResultScreen());
    } catch (Throwable t) {
      LOG.error("[openorigins-selftest] cannot open result screen", t);
    }
  }

  // ---------------------------------------------------------------------------
  // Report and result screen

  private static Path reportPath() {
    return FabricLoader.getInstance().getGameDir().resolve("logs")
        .resolve("openorigins_shim_selftest.txt");
  }

  private static void record(String name, Status status, String detail) {
    String text = detail == null ? "" : detail.replace('\n', ' ').replace('\r', ' ');
    Result result = new Result(name, status, text);
    results.add(result);
    if (status == Status.FAIL) {
      LOG.warn("[openorigins-selftest] FAIL {} {}", name, text);
    } else {
      LOG.info("[openorigins-selftest] {} {}{}", status, name,
          text.isEmpty() ? "" : " (" + text + ")");
    }
    writeReport(false);
  }

  private static synchronized void writeReport(boolean finished) {
    try {
      Path path = reportPath();
      Files.createDirectories(path.getParent());
      StringBuilder sb = new StringBuilder();
      sb.append("OpenOrigins shim self-test\n");
      sb.append("finished=").append(finished).append('\n');
      sb.append("minecraft=").append(modVersion("minecraft")).append('\n');
      sb.append("openorigins=").append(modVersion("openorigins")).append('\n');
      sb.append("fabricloader=").append(modVersion("fabricloader")).append('\n');
      sb.append("IS_264=").append(VersionCompat.IS_264)
          .append(" IS_SDL=").append(VersionCompat.IS_SDL).append('\n');
      if (startedAt > 0) {
        sb.append("elapsed_ms=")
            .append(System.currentTimeMillis() - startedAt).append('\n');
      }
      long passed = results.stream().filter(r -> r.status == Status.PASS).count();
      long failed = results.stream().filter(r -> r.status == Status.FAIL).count();
      long skipped = results.stream().filter(r -> r.status == Status.SKIP).count();
      sb.append("passed=").append(passed).append(" failed=").append(failed)
          .append(" skipped=").append(skipped).append('\n');
      for (Result r : results) {
        sb.append(r.status).append(' ').append(r.name);
        if (!r.detail.isEmpty()) {
          sb.append(" - ").append(r.detail);
        }
        sb.append('\n');
      }
      Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
    } catch (Throwable t) {
      LOG.warn("[openorigins-selftest] cannot write report: {}", message(t));
    }
  }

  private static String modVersion(String id) {
    try {
      return FabricLoader.getInstance().getModContainer(id)
          .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    } catch (Throwable t) {
      return "?";
    }
  }

  private static final class ResultScreen extends Screen {
    private static final int LINE_H = 10;

    ResultScreen() {
      super(Component.literal("OpenOrigins shim self-test"));
    }

    @Override
    protected void init() {
      this.addRenderableWidget(Button.builder(Component.literal("Close"),
          b -> this.onClose()).bounds(this.width / 2 - 60, this.height - 32, 120, 20).build());
    }

    /** 26.2/26.3 Screen passes the mouse coordinates as arguments. */
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY,
        float partialTick) {
      VersionCompat.withMouse(mouseX, mouseY, partialTick, () -> this.extractRenderState(gfx));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx) {
      gfx.fill(0, 0, this.width, this.height, 0xD0000000);
      VersionCompat.superExtractRenderState(this, gfx);
      long passed = results.stream().filter(r -> r.status == Status.PASS).count();
      long failed = results.stream().filter(r -> r.status == Status.FAIL).count();
      int color = failed == 0 ? 0xFF55FF55 : 0xFFFF5555;
      String summary = "Shim self-test: " + passed + " passed, " + failed + " failed";
      gfx.text(this.font, Component.literal(summary), 16, 12, color);
      String report = "Report: logs/openorigins_shim_selftest.txt";
      gfx.text(this.font, Component.literal(report), 16, 24, 0xFFAAAAAA);
      int y = 42;
      int maxY = this.height - 40;
      int shown = 0;
      for (Result r : results) {
        if (y > maxY) {
          break;
        }
        int c = switch (r.status) {
          case PASS -> 0xFF55FF55;
          case FAIL -> 0xFFFF5555;
          case SKIP -> 0xFFFFFF55;
        };
        String line = r.status + " " + r.name + (r.detail.isEmpty() ? "" : " - " + r.detail);
        if (line.length() > 90) {
          line = line.substring(0, 90) + "...";
        }
        gfx.text(this.font, Component.literal(line), 16, y, c);
        y += LINE_H;
        shown++;
      }
      if (shown < results.size()) {
        gfx.text(this.font, Component.literal("... " + (results.size() - shown)
            + " more in the report file"), 16, y, 0xFFAAAAAA);
      }
    }

    @Override
    public boolean isPauseScreen() {
      return false;
    }

    @Override
    public void onClose() {
      if (this.minecraft != null) {
        this.minecraft.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
      }
    }
  }

  // ---------------------------------------------------------------------------
  // Helpers

  private interface Check {
    void run() throws Exception;
  }

  private static void check(String name, Check body) {
    try {
      body.run();
      record(name, Status.PASS, "");
    } catch (Throwable t) {
      record(name, Status.FAIL, message(t));
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new AssertionError(message);
    }
  }

  private static void eq(Object expected, Object actual, String what) {
    if (expected == null ? actual != null : !expected.equals(actual)) {
      throw new AssertionError(what + ": expected " + expected + " but was " + actual);
    }
  }

  private static String message(Throwable t) {
    String m = t.getMessage();
    return t.getClass().getSimpleName() + (m == null ? "" : ": " + m);
  }

  private static boolean classExists(String name) {
    try {
      Class.forName(name, false, ShimSelfTest.class.getClassLoader());
      return true;
    } catch (Throwable t) {
      return false;
    }
  }

  public static class SuperBase {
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

  public static class SuperChild extends SuperBase {}
}
