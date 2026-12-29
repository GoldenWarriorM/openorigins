package com.openorigins.client.util;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.Screen;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;

/**
 * Single-jar support for Minecraft 26.2 (GLFW input), 26.3 (SDL input, old render
 * signatures) and 26.4 (new render signatures, GuiPipeline, texture providers).
 * Every API that changed between the versions is resolved reflectively once and
 * cached. Main code calls the helpers instead of the divergent members directly.
 */
public final class VersionCompat {
  private VersionCompat() {}

  /** True on 26.4+ (GuiPipeline and the new render signatures). */
  public static final boolean IS_264 = classExists("net.minecraft.client.gui.GuiPipeline");
  /** True on 26.3+ (SDL input, KEYBOARD/MOUSE types only). */
  public static final boolean IS_SDL = detectSdl();

  private static boolean classExists(String name) {
    try {
      Class.forName(name, false, VersionCompat.class.getClassLoader());
      return true;
    } catch (Throwable t) {
      return false;
    }
  }

  private static boolean detectSdl() {
    try {
      InputConstants.Type.valueOf("KEYBOARD");
      return true;
    } catch (Throwable t) {
      return false;
    }
  }

  // ---------------------------------------------------------------------------
  // Input helpers (GLFW on 26.2, SDL on 26.3+)

  private static volatile Object keyboardType;
  private static volatile Method getOrCreate;
  private static volatile Method auxMethod;
  private static volatile Method rotateMethod;

  private static Object keyboardType() {
    Object t = keyboardType;
    if (t == null) {
      synchronized (VersionCompat.class) {
        t = keyboardType;
        if (t == null) {
          t = InputConstants.Type.valueOf(IS_SDL ? "KEYBOARD" : "KEYSYM");
          keyboardType = t;
        }
      }
    }
    return t;
  }

  private static Method getOrCreateMethod() throws Exception {
    Method m = getOrCreate;
    if (m == null) {
      synchronized (VersionCompat.class) {
        m = getOrCreate;
        if (m == null) {
          m = InputConstants.Type.class.getMethod("getOrCreate", int.class);
          getOrCreate = m;
        }
      }
    }
    return m;
  }

  /** Primary key object for a key code (keysym on 26.2, SDL key on 26.3+). */
  public static InputConstants.Key makeKey(int code) {
    try {
      return (InputConstants.Key) getOrCreateMethod().invoke(keyboardType(), code);
    } catch (Throwable t) {
      return InputConstants.UNKNOWN;
    }
  }

  /** Fallback key object for auxiliary codes (scancode on 26.2, keycode on 26.3+). */
  public static InputConstants.Key makeFallbackKey(int code) {
    if (IS_SDL) {
      return makeKey(code);
    }
    try {
      Object scancode = scanCodeType();
      return (InputConstants.Key) getOrCreateMethod().invoke(scancode, code);
    } catch (Throwable t) {
      return InputConstants.UNKNOWN;
    }
  }

  private static volatile Object scanCodeType;

  private static Object scanCodeType() {
    Object t = scanCodeType;
    if (t == null) {
      synchronized (VersionCompat.class) {
        t = scanCodeType;
        if (t == null) {
          t = InputConstants.Type.valueOf("SCANCODE");
          scanCodeType = t;
        }
      }
    }
    return t;
  }

  /** Keyboard type object for persistence (MOUSE is referenced directly). */
  public static Object keyboardTypeObject() {
    return keyboardType();
  }

  public static boolean isKeyboardType(Object type) {
    if (type == null) {
      return false;
    }
    String n;
    try {
      n = ((Enum<?>) type).name();
    } catch (Throwable t) {
      return false;
    }
    return "KEYBOARD".equals(n) || "KEYSYM".equals(n) || "SCANCODE".equals(n);
  }

  public static boolean isEscape(int keyCode) {
    return keyCode == inputCode("KEY_ESCAPE");
  }

  /** Unbound key value on this version (26.2: -1, 26.3+: 0). */
  public static int unboundValue() {
    try {
      return InputConstants.UNKNOWN.getValue();
    } catch (Throwable t) {
      return -1;
    }
  }

  private static volatile Field mappingKeyField;

  /** Key object behind a KeyMapping via its protected field. */
  public static InputConstants.Key mappingKey(KeyMapping mapping) {
    if (mapping == null) {
      return null;
    }
    try {
      Field f = mappingKeyField;
      if (f == null) {
        synchronized (VersionCompat.class) {
          f = mappingKeyField;
          if (f == null) {
            f = KeyMapping.class.getDeclaredField("key");
            f.setAccessible(true);
            mappingKeyField = f;
          }
        }
      }
      Object k = f.get(mapping);
      return k instanceof InputConstants.Key key ? key : null;
    } catch (Throwable t) {
      return null;
    }
  }

  /** True for null or UNKNOWN-valued keys (shows vanilla "Not Bound"). */
  public static boolean isUnbound(InputConstants.Key key) {
    if (key == null) {
      return true;
    }
    try {
      return key.getValue() == InputConstants.UNKNOWN.getValue();
    } catch (Throwable t) {
      return false;
    }
  }

  public static boolean isUnbound(KeyMapping mapping) {
    return mapping == null || isUnbound(mappingKey(mapping));
  }

  /** Version-correct InputConstants int (key/mouse codes differ: GLFW vs SDL). */
  public static int inputCode(String field) {
    return codeCache.computeIfAbsent(field, f -> {
      try {
        return InputConstants.class.getField(f).getInt(null);
      } catch (Throwable ignored) {
        return -1;
      }
    });
  }

  private static final java.util.Map<String, Integer> codeCache =
      new java.util.concurrent.ConcurrentHashMap<>();

  public static int mouseLeft() {
    return inputCode("MOUSE_BUTTON_LEFT");
  }

  public static int mouseRight() {
    return inputCode("MOUSE_BUTTON_RIGHT");
  }

  /** Auxiliary event code: scancode() on 26.2, keycode() on 26.3+. */
  public static int auxCode(KeyEvent event) {
    try {
      Method m = auxMethod;
      if (m == null) {
        synchronized (VersionCompat.class) {
          m = auxMethod;
          if (m == null) {
            String name = IS_SDL ? "keycode" : "scancode";
            m = KeyEvent.class.getMethod(name);
            auxMethod = m;
          }
        }
      }
      Object v = m.invoke(event);
      return v instanceof Integer i ? i : InputConstants.UNKNOWN.getValue();
    } catch (Throwable t) {
      return InputConstants.UNKNOWN.getValue();
    }
  }

  // ---------------------------------------------------------------------------
  // Resource listing

  /**
   * Every resource path of the loaded packs under {@code dir} (namespace
   * {@code minecraft}). 26.3 replaced the {@link java.util.function.Predicate}
   * argument of {@code ResourceManager.listResources} with its own Selector
   * interface, so the call is resolved by reflection at runtime.
   */
  public static java.util.List<String> listResources(Object manager, String dir,
      java.util.function.Predicate<Identifier> filter) {
    if (manager == null || dir == null || dir.isBlank() || filter == null) {
      return java.util.List.of();
    }
    for (Method m : manager.getClass().getMethods()) {
      if (!m.getName().equals("listResources") || m.getParameterCount() != 2
          || m.getParameterTypes()[0] != String.class) {
        continue;
      }
      Class<?> selector = m.getParameterTypes()[1];
      Object argument = selectorArgument(selector, filter);
      if (argument == null) {
        continue;
      }
      try {
        Object result = m.invoke(manager, dir, argument);
        if (result instanceof java.util.Map<?, ?> map) {
          java.util.List<String> out = new java.util.ArrayList<>(map.size());
          for (Object key : map.keySet()) {
            if (key instanceof Identifier id && "minecraft".equals(id.getNamespace())) {
              out.add(id.getPath());
            }
          }
          return out;
        }
      } catch (Throwable ignored) {
        // Try the other signature.
      }
    }
    return java.util.List.of();
  }

  /** The predicate itself, or a proxy of the version's own selector interface. */
  private static Object selectorArgument(Class<?> type,
      java.util.function.Predicate<Identifier> filter) {
    if (!type.isInterface()) {
      return null;
    }
    if (type.isInstance(filter)) {
      return filter;
    }
    try {
      return java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(),
          new Class<?>[] {type}, (proxy, method, args) -> {
            String name = method.getName();
            if ((name.equals("isIncluded") || name.equals("test")) && args != null
                && args.length == 1 && args[0] instanceof Identifier id) {
              return filter.test(id);
            }
            return switch (name) {
              case "equals" -> proxy == (args == null ? null : args[0]);
              case "hashCode" -> System.identityHashCode(proxy);
              case "toString" -> "openorigins-resource-selector";
              default -> null;
            };
          });
    } catch (Throwable t) {
      return null;
    }
  }

  // ---------------------------------------------------------------------------
  // GUI drawing (pipeline moved to GuiPipeline on 26.4)

  private static volatile Object guiTexturedPipeline;
  private static final java.util.Map<String, Method> blitMethods =
      new java.util.concurrent.ConcurrentHashMap<>();

  /** GUI_TEXTURED/TEXTURED pipeline object of this version. */
  public static Object guiTexturedPipeline() {
    Object p = guiTexturedPipeline;
    if (p == null) {
      synchronized (VersionCompat.class) {
        p = guiTexturedPipeline;
        if (p == null) {
          try {
            p = Class.forName("net.minecraft.client.gui.GuiPipeline")
                .getField("TEXTURED").get(null);
          } catch (Throwable t) {
            try {
              p = Class.forName("net.minecraft.client.renderer.RenderPipelines")
                  .getField("GUI_TEXTURED").get(null);
            } catch (Throwable t2) {
              return null;
            }
          }
          guiTexturedPipeline = p;
        }
      }
    }
    return p;
  }

  private static Method blitMethod(Object gfx, String name, Object[] args) {
    String key = name + "#" + args.length + "@" + gfx.getClass().getName();
    Method m = blitMethods.get(key);
    if (m != null) {
      return m;
    }
    Object pipe = guiTexturedPipeline();
    if (pipe == null) {
      return null;
    }
    for (Method cand : gfx.getClass().getMethods()) {
      if (!cand.getName().equals(name)
          || cand.getParameterCount() != args.length + 1) {
        continue;
      }
      if (!cand.getParameterTypes()[0].isInstance(pipe)) {
        continue;
      }
      if (!matchesRest(cand.getParameterTypes(), args)) {
        continue;
      }
      blitMethods.put(key, cand);
      return cand;
    }
    return null;
  }

  private static boolean matchesRest(Class<?>[] params, Object[] args) {
    for (int i = 0; i < args.length; i++) {
      Class<?> p = params[i + 1];
      Object a = args[i];
      if (a == null) {
        if (p.isPrimitive()) {
          return false;
        }
        continue;
      }
      if (p.isInstance(a)) {
        continue;
      }
      if (!p.isPrimitive()) {
        return false;
      }
      if ((p == int.class && a instanceof Integer)
          || (p == float.class && (a instanceof Float || a instanceof Integer))
          || (p == double.class && (a instanceof Double || a instanceof Float
              || a instanceof Integer))
          || (p == long.class && (a instanceof Long || a instanceof Integer))
          || (p == boolean.class && a instanceof Boolean)) {
        continue;
      }
      return false;
    }
    return true;
  }

  private static void invokeBlit(String name, Object gfx, Object[] args) {
    try {
      Object pipe = guiTexturedPipeline();
      Method m = blitMethod(gfx, name, args);
      if (pipe == null || m == null) {
        return;
      }
      Object[] full = new Object[args.length + 1];
      full[0] = pipe;
      System.arraycopy(args, 0, full, 1, args.length);
      m.invoke(gfx, full);
    } catch (Throwable ignored) {
    }
  }

  public static void blitSprite(GuiGraphicsExtractor gfx, Identifier sprite, int x, int y,
      int w, int h) {
    invokeBlit("blitSprite", gfx, new Object[]{sprite, x, y, w, h});
  }

  public static void blit(GuiGraphicsExtractor gfx, Identifier texture, int x, int y, float u,
      float v, int w, int h, int texW, int texH) {
    invokeBlit("blit", gfx, new Object[]{texture, x, y, u, v, w, h, texW, texH});
  }

  public static void blitFull(GuiGraphicsExtractor gfx, Identifier texture, int x, int y, float u,
      float v, int w, int h, int a, int b, int c, int d) {
    invokeBlit("blit", gfx, new Object[]{texture, x, y, u, v, w, h, a, b, c, d});
  }

  /** Rotation that works on all versions (rotate on 26.3+, mulPose on 26.2). */
  public static void rotate(PoseStack poseStack, Quaternionf rotation) {
    try {
      Method m = rotateMethod;
      if (m == null) {
        synchronized (VersionCompat.class) {
          m = rotateMethod;
          if (m == null) {
            m = findRotate();
            rotateMethod = m;
          }
        }
      }
      if (m != null) {
        m.invoke(poseStack, rotation);
      }
    } catch (Throwable ignored) {
    }
  }

  /** 26.3 renamed mulPose to rotate; both take a Quaternionfc. */
  private static Method findRotate() {
    for (String name : new String[] {"rotate", "mulPose"}) {
      try {
        return PoseStack.class.getMethod(name, org.joml.Quaternionfc.class);
      } catch (NoSuchMethodException ignored) {
      }
    }
    return null;
  }

  // ---------------------------------------------------------------------------
  // 26.4 render signature compatibility (mouse/partial live on the graphics
  // object on 26.4; older versions pass them as method arguments)

  private static final ThreadLocal<float[]> MOUSE_STATE = new ThreadLocal<>();

  /** Runs {@code body} while the old-style mouse coordinates are available. */
  public static void withMouse(int mouseX, int mouseY, float partialTick, Runnable body) {
    float[] prev = MOUSE_STATE.get();
    MOUSE_STATE.set(new float[] {mouseX, mouseY, partialTick});
    try {
      body.run();
    } finally {
      if (prev == null) {
        MOUSE_STATE.remove();
      } else {
        MOUSE_STATE.set(prev);
      }
    }
  }

  public static int mouseX(GuiGraphicsExtractor gfx) {
    if (IS_264) {
      return gfx.mouseX();
    }
    float[] s = MOUSE_STATE.get();
    return s == null ? 0 : (int) s[0];
  }

  public static int mouseY(GuiGraphicsExtractor gfx) {
    if (IS_264) {
      return gfx.mouseY();
    }
    float[] s = MOUSE_STATE.get();
    return s == null ? 0 : (int) s[1];
  }

  public static float partialTicks(GuiGraphicsExtractor gfx) {
    if (IS_264) {
      return gfx.partialTicks();
    }
    float[] s = MOUSE_STATE.get();
    return s == null ? 0.0f : s[2];
  }

  public static void extractWithoutMouse(GuiGraphicsExtractor gfx, Runnable body) {
    if (IS_264) {
      gfx.extractWithoutMouse(body);
    } else {
      body.run();
    }
  }

  // ---------------------------------------------------------------------------
  // Super calls for the old render signatures. Compiled against 26.4 the old
  // methods do not exist, so they are resolved at runtime through MethodHandles.

  private static final java.util.Map<String, MethodHandle> SUPER_HANDLES =
      new ConcurrentHashMap<>();

  private static void invokeSuper(Object self, String name, Class<?>[] params, Object... args) {
    try {
      Class<?> selfClass = self.getClass();
      String key = selfClass.getName() + "#" + name + "#" + params.length;
      MethodHandle mh = SUPER_HANDLES.get(key);
      if (mh == null) {
        Class<?> declaring = null;
        for (Class<?> c = selfClass.getSuperclass(); c != null; c = c.getSuperclass()) {
          try {
            c.getDeclaredMethod(name, params);
            declaring = c;
            break;
          } catch (NoSuchMethodException ignored) {
          }
        }
        if (declaring == null) {
          return;
        }
        MethodHandles.Lookup lookup =
            MethodHandles.privateLookupIn(selfClass, MethodHandles.lookup());
        mh = lookup.findSpecial(declaring, name,
            MethodType.methodType(void.class, params), selfClass);
        SUPER_HANDLES.put(key, mh);
      }
      mh.invokeWithArguments(prepend(self, args));
    } catch (Throwable ignored) {
    }
  }

  private static Object[] prepend(Object self, Object[] args) {
    Object[] all = new Object[args.length + 1];
    all[0] = self;
    System.arraycopy(args, 0, all, 1, args.length);
    return all;
  }

  public static void superExtractRenderState(Object self, GuiGraphicsExtractor gfx) {
    if (IS_264) {
      invokeSuper(self, "extractRenderState",
          new Class<?>[] {GuiGraphicsExtractor.class}, gfx);
    } else {
      invokeSuper(self, "extractRenderState",
          new Class<?>[] {GuiGraphicsExtractor.class, int.class, int.class, float.class},
          gfx, mouseX(gfx), mouseY(gfx), partialTicks(gfx));
    }
  }

  public static void superExtractBackground(Object self, GuiGraphicsExtractor gfx) {
    if (IS_264) {
      invokeSuper(self, "extractBackground",
          new Class<?>[] {GuiGraphicsExtractor.class}, gfx);
    } else {
      invokeSuper(self, "extractBackground",
          new Class<?>[] {GuiGraphicsExtractor.class, int.class, int.class, float.class},
          gfx, mouseX(gfx), mouseY(gfx), partialTicks(gfx));
    }
  }

  public static void superExtractWidgetRenderState(Object self, GuiGraphicsExtractor gfx) {
    if (IS_264) {
      invokeSuper(self, "extractWidgetRenderState",
          new Class<?>[] {GuiGraphicsExtractor.class}, gfx);
    } else {
      invokeSuper(self, "extractWidgetRenderState",
          new Class<?>[] {GuiGraphicsExtractor.class, int.class, int.class, float.class},
          gfx, mouseX(gfx), mouseY(gfx), partialTicks(gfx));
    }
  }

  public static void superExtractContents(Object self, GuiGraphicsExtractor gfx) {
    if (IS_264) {
      invokeSuper(self, "extractContents",
          new Class<?>[] {GuiGraphicsExtractor.class}, gfx);
    } else {
      invokeSuper(self, "extractContents",
          new Class<?>[] {GuiGraphicsExtractor.class, int.class, int.class, float.class},
          gfx, mouseX(gfx), mouseY(gfx), partialTicks(gfx));
    }
  }

  public static void superExtractSlots(Object self, GuiGraphicsExtractor gfx) {
    if (IS_264) {
      invokeSuper(self, "extractSlots",
          new Class<?>[] {GuiGraphicsExtractor.class}, gfx);
    } else {
      invokeSuper(self, "extractSlots",
          new Class<?>[] {GuiGraphicsExtractor.class, int.class, int.class},
          gfx, mouseX(gfx), mouseY(gfx));
    }
  }

  // ---------------------------------------------------------------------------
  // Widget helpers

  private static volatile Field visibleField;

  /** Sets a widget's visibility through the 26.4 setter or the old field. */
  public static void setVisible(AbstractWidget widget, boolean visible) {
    if (widget == null) {
      return;
    }
    if (IS_264) {
      widget.setVisible(visible);
      return;
    }
    try {
      Field f = visibleField;
      if (f == null) {
        synchronized (VersionCompat.class) {
          f = visibleField;
          if (f == null) {
            f = AbstractWidget.class.getDeclaredField("visible");
            f.setAccessible(true);
            visibleField = f;
          }
        }
      }
      f.setBoolean(widget, visible);
    } catch (Throwable ignored) {
    }
  }

  private static volatile Method oldWidgetRender;

  /** Renders a widget with the right render signature for this version. */
  public static void renderWidget(AbstractWidget widget, GuiGraphicsExtractor gfx) {
    if (widget == null) {
      return;
    }
    if (IS_264) {
      widget.extractRenderState(gfx);
      return;
    }
    try {
      Method m = oldWidgetRender;
      if (m == null) {
        synchronized (VersionCompat.class) {
          m = oldWidgetRender;
          if (m == null) {
            m = AbstractWidget.class.getMethod("extractRenderState",
                GuiGraphicsExtractor.class, int.class, int.class, float.class);
            oldWidgetRender = m;
          }
        }
      }
      m.invoke(widget, gfx, mouseX(gfx), mouseY(gfx), partialTicks(gfx));
    } catch (Throwable ignored) {
    }
  }

  public static boolean isLeftMousePressed() {
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.mouseHandler == null) {
      return false;
    }
    if (IS_264) {
      try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
        java.nio.FloatBuffer x = stack.mallocFloat(1);
        java.nio.FloatBuffer y = stack.mallocFloat(1);
        int state = org.lwjgl.sdl.SDLMouse.SDL_GetMouseState(x, y);
        return (state & org.lwjgl.sdl.SDLMouse.SDL_BUTTON_LMASK) != 0;
      }
    }
    try {
      Method m = mc.mouseHandler.getClass().getMethod("isLeftPressed");
      Object v = m.invoke(mc.mouseHandler);
      return v instanceof Boolean b && b;
    } catch (Throwable t) {
      return false;
    }
  }

  /** Index of the hovered slot on a container screen, or -1. */
  public static int hoveredSlotIndex(Object screen) {
    try {
      Field f = AbstractContainerSlotSupport.hoveredSlotField();
      if (f == null) {
        return -1;
      }
      Object slot = f.get(screen);
      if (slot instanceof net.minecraft.world.inventory.Slot s) {
        return s.index;
      }
    } catch (Throwable ignored) {
    }
    return -1;
  }

  private static final class AbstractContainerSlotSupport {
    static volatile Field field;
    static boolean looked;

    static Field hoveredSlotField() {
      if (!looked) {
        synchronized (AbstractContainerSlotSupport.class) {
          if (!looked) {
            try {
              field = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class
                  .getDeclaredField("hoveredSlot");
              field.setAccessible(true);
            } catch (Throwable t) {
              field = null;
            }
            looked = true;
          }
        }
      }
      return field;
    }
  }

  // ---------------------------------------------------------------------------
  // Textures (26.4 uses TextureResources + ExternalTextureProvider)

  @SuppressWarnings("unchecked")
  public static void registerTexture(Minecraft mc, Identifier dest, String name,
      NativeImage image) {
    if (IS_264) {
      Object texture = null;
      try {
        Class<?> resCls = Class.forName("net.minecraft.client.renderer.texture.TextureResources");
        try (NativeImage img = image) {
          texture = resCls.getMethod("from2dImage", java.util.function.Supplier.class,
              NativeImage.class).invoke(null, (java.util.function.Supplier<String>) () -> name, img);
        }
        Class<?> providerCls =
            Class.forName("net.minecraft.client.renderer.texture.ExternalTextureProvider");
        Object provider = providerCls.getConstructor(resCls).newInstance(texture);
        for (Method m : mc.getTextureManager().getClass().getMethods()) {
          if (m.getName().equals("registerProvider") && m.getParameterCount() == 2
              && m.getParameterTypes()[0] == Identifier.class
              && m.getParameterTypes()[1].isInstance(provider)) {
            m.invoke(mc.getTextureManager(), dest, provider);
            return;
          }
        }
        throw new IllegalStateException("registerProvider not found");
      } catch (Throwable t) {
        if (texture != null) {
          try {
            texture.getClass().getMethod("close").invoke(texture);
          } catch (Throwable ignored) {
          }
        } else {
          try {
            image.close();
          } catch (Throwable ignored) {
          }
        }
        if (t instanceof RuntimeException re) {
          throw re;
        }
        throw new RuntimeException(t);
      }
    }
    try {
      Class<?> dynCls = Class.forName("net.minecraft.client.renderer.texture.DynamicTexture");
      Object dyn = dynCls
          .getConstructor(java.util.function.Supplier.class, NativeImage.class)
          .newInstance((java.util.function.Supplier<String>) () -> name, image);
      Method reg = null;
      for (Method m : mc.getTextureManager().getClass().getMethods()) {
        if (m.getName().equals("register") && m.getParameterCount() == 2
            && m.getParameterTypes()[0] == Identifier.class
            && m.getParameterTypes()[1].isInstance(dyn)) {
          reg = m;
          break;
        }
      }
      if (reg == null) {
        throw new IllegalStateException("texture register method not found");
      }
      reg.invoke(mc.getTextureManager(), dest, dyn);
    } catch (Throwable t) {
      try {
        image.close();
      } catch (Throwable ignored) {
      }
      if (t instanceof RuntimeException re) {
        throw re;
      }
      throw new RuntimeException(t);
    }
  }

  /**
   * Builds a RegistryFriendlyByteBuf for the running version. On 26.4 the buffer
   * takes the registries and the id map separately; on 26.2/26.3 it takes the
   * RegistryAccess.
   */
  public static Object registryBuf(io.netty.buffer.ByteBuf wire, Object registries, Object ids) {
    try {
      for (java.lang.reflect.Constructor<?> c :
          net.minecraft.network.RegistryFriendlyByteBuf.class.getConstructors()) {
        Class<?>[] p = c.getParameterTypes();
        if (p.length == 3 && p[0].isInstance(wire) && p[1].isInstance(registries)
            && p[2].isInstance(ids)) {
          return c.newInstance(wire, registries, ids);
        }
        if (p.length == 2 && p[0].isInstance(wire) && p[1].isInstance(registries)) {
          return c.newInstance(wire, registries);
        }
      }
    } catch (Throwable ignored) {
    }
    throw new IllegalStateException("no RegistryFriendlyByteBuf constructor");
  }

  /** Registry source of a RegistryFriendlyByteBuf (registryAccess on old versions). */
  public static Object registriesOf(net.minecraft.network.RegistryFriendlyByteBuf buf) {
    try {
      try {
        Object v = buf.getClass().getMethod("registries").invoke(buf);
        if (v != null) {
          return v;
        }
      } catch (NoSuchMethodException ignored) {
      }
      return buf.getClass().getMethod("registryAccess").invoke(buf);
    } catch (Throwable t) {
      return null;
    }
  }

  public static Object idsOf(net.minecraft.network.RegistryFriendlyByteBuf buf) {
    try {
      return buf.getClass().getMethod("ids").invoke(buf);
    } catch (Throwable t) {
      return null;
    }
  }

  /** RegistryOps.create against the registry source of this version (NBT ops). */
  public static net.minecraft.resources.RegistryOps<net.minecraft.nbt.Tag> registryOps(
      Object registries) {
    return registryOps(net.minecraft.nbt.NbtOps.INSTANCE, registries);
  }

  /** RegistryOps.create with the given ops; the registry parameter type differs by version. */
  @SuppressWarnings("unchecked")
  public static <T> net.minecraft.resources.RegistryOps<T> registryOps(
      com.mojang.serialization.DynamicOps<T> ops, Object registries) {
    try {
      for (Method m : net.minecraft.resources.RegistryOps.class.getMethods()) {
        if (!m.getName().equals("create") || m.getParameterCount() != 2) {
          continue;
        }
        Class<?> p0 = m.getParameterTypes()[0];
        Class<?> p1 = m.getParameterTypes()[1];
        if (p0.isInstance(ops) && p1.isInstance(registries)) {
          return (net.minecraft.resources.RegistryOps<T>) m.invoke(null, ops, registries);
        }
      }
    } catch (Throwable ignored) {
    }
    throw new IllegalStateException("RegistryOps.create not found");
  }

  /** TooltipDisplay has an extra splitLines flag on 26.4. */
  public static net.minecraft.world.item.component.TooltipDisplay tooltipDisplay(
      boolean hideTooltip, java.util.SequencedSet<net.minecraft.core.component.DataComponentType<?>> hidden) {
    if (IS_264) {
      return new net.minecraft.world.item.component.TooltipDisplay(true, hideTooltip, hidden);
    }
    try {
      for (java.lang.reflect.Constructor<?> c :
          net.minecraft.world.item.component.TooltipDisplay.class.getConstructors()) {
        Class<?>[] p = c.getParameterTypes();
        if (p.length == 2 && p[0] == boolean.class && p[1].isInstance(hidden)) {
          return (net.minecraft.world.item.component.TooltipDisplay) c.newInstance(hideTooltip, hidden);
        }
      }
    } catch (Throwable ignored) {
    }
    throw new IllegalStateException("no TooltipDisplay constructor");
  }

  /** SpriteIconButton builder methods return a different type on 26.4 than on 26.2/26.3. */
  @SuppressWarnings("rawtypes")
  private static SpriteIconButton.Builder spriteBuilderCall(Object builder, String name,
      Class<?>[] params, Object... args) {
    try {
      Method m = builder.getClass().getMethod(name, params);
      return (SpriteIconButton.Builder) m.invoke(builder, args);
    } catch (Throwable t) {
      throw new RuntimeException("SpriteIconButton builder " + name, t);
    }
  }

  @SuppressWarnings("rawtypes")
  public static SpriteIconButton.Builder builderWidth(Object builder, int width) {
    return spriteBuilderCall(builder, "width", new Class<?>[] {int.class}, width);
  }

  @SuppressWarnings("rawtypes")
  public static SpriteIconButton.Builder builderSize(Object builder, int width, int height) {
    return spriteBuilderCall(builder, "size", new Class<?>[] {int.class, int.class}, width, height);
  }

  @SuppressWarnings("rawtypes")
  public static SpriteIconButton.Builder builderTooltip(Object builder,
      net.minecraft.network.chat.Component tooltip) {
    return spriteBuilderCall(builder, "tooltip",
        new Class<?>[] {net.minecraft.network.chat.Component.class}, tooltip);
  }
}
