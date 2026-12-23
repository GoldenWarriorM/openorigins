package com.openorigins.client.util;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Quaternionf;

/** Small helpers around Minecraft client APIs that are shared by the mod. */
public final class VersionCompat {
  private VersionCompat() {}

  private static volatile Field mappingKeyField;

  /** Primary key object for a key code (SDL key on 26.4). */
  public static InputConstants.Key makeKey(int code) {
    return InputConstants.Type.KEYBOARD.getOrCreate(code);
  }

  /** Fallback key object for auxiliary codes. */
  public static InputConstants.Key makeFallbackKey(int code) {
    return makeKey(code);
  }

  public static boolean isEscape(int keyCode) {
    return keyCode == InputConstants.KEY_ESCAPE;
  }

  /** Unbound key value on this version. */
  public static int unboundValue() {
    return InputConstants.UNKNOWN.getValue();
  }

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

  /** InputConstants int by field name (key/mouse codes). */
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
    return InputConstants.MOUSE_BUTTON_LEFT;
  }

  public static int mouseRight() {
    return InputConstants.MOUSE_BUTTON_RIGHT;
  }

  /**
   * Every resource path of the loaded packs under {@code dir} (namespace
   * {@code minecraft}).
   */
  public static java.util.List<String> listResources(ResourceManager manager, String dir,
      java.util.function.Predicate<Identifier> filter) {
    if (manager == null || dir == null || dir.isBlank() || filter == null) {
      return java.util.List.of();
    }
    try {
      java.util.Map<Identifier, ?> found = manager.listResources(dir, filter::test);
      java.util.List<String> out = new java.util.ArrayList<>(found.size());
      for (Identifier id : found.keySet()) {
        if (id != null && "minecraft".equals(id.getNamespace())) {
          out.add(id.getPath());
        }
      }
      return out;
    } catch (Throwable t) {
      return java.util.List.of();
    }
  }

  public static void blitSprite(GuiGraphicsExtractor gfx, Identifier sprite, int x, int y,
      int w, int h) {
    gfx.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, w, h);
  }

  public static void blit(GuiGraphicsExtractor gfx, Identifier texture, int x, int y, float u,
      float v, int w, int h, int texW, int texH) {
    gfx.blit(GuiPipeline.TEXTURED, texture, x, y, u, v, w, h, texW, texH);
  }

  public static void blitFull(GuiGraphicsExtractor gfx, Identifier texture, int x, int y, float u,
      float v, int w, int h, int a, int b, int c, int d) {
    gfx.blit(GuiPipeline.TEXTURED, texture, x, y, u, v, w, h, a, b, c, d);
  }

  /** Auxiliary event code: keycode on SDL input. */
  public static int auxCode(KeyEvent event) {
    try {
      return event.keycode();
    } catch (Throwable t) {
      return InputConstants.UNKNOWN.getValue();
    }
  }

  public static void rotate(PoseStack poseStack, Quaternionf rotation) {
    poseStack.rotate(rotation);
  }
}
