package com.openorigins.client.util;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * Loads images from the currently applied (server) resource packs at runtime
 * and trims transparent margins down to the visible outline.
 *
 * <p>Nothing from the server pack is bundled with the mod, which keeps
 * redistribution clean: pixels are only read from the packs the player
 * already has loaded.
 */
public final class ServerPackIcons {
  private ServerPackIcons() {}

  public record LoadedIcon(Identifier textureId, int width, int height) {}

  private static final Map<String, LoadedIcon> CACHE = new ConcurrentHashMap<>();
  /** Alpha above which a pixel counts as part of the icon. */
  private static final int VISIBLE_ALPHA = 40;

  /**
   * @param packPath path inside {@code assets/<namespace>/}, e.g.
   *                 {@code "textures/custom_ui/transport_menu/button_balloon_blue.png"}
   *                 under the {@code minecraft} namespace.
   * @return trimmed icon, or empty if the pack does not provide it.
   */
  public static Optional<LoadedIcon> get(String packPath) {
    return get(packPath, 0, 0, 0, 0);
  }

  /**
   * Same, but from one tile of a sprite sheet: many pack icons are atlases
   * (a badge sheet holds four 16x16 states), and a whole atlas is useless as
   * a button. Zero size means "the whole image".
   */
  public static Optional<LoadedIcon> get(String packPath, int cropX, int cropY, int cropW,
      int cropH) {
    if (packPath == null || packPath.isBlank()) {
      // A custom button without an icon has no pack texture of its own.
      return Optional.empty();
    }
    boolean cropped = cropW > 0 && cropH > 0;
    String key = cropped
        ? packPath + "#" + cropX + "," + cropY + "," + cropW + "," + cropH
        : packPath;
    LoadedIcon cached = CACHE.get(key);
    if (cached != null) {
      return Optional.of(cached);
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null) {
      return Optional.empty();
    }
    Identifier src = Identifier.fromNamespaceAndPath("minecraft", packPath);
    Optional<Resource> res = mc.getResourceManager().getResource(src);
    if (res.isEmpty()) {
      return Optional.empty();
    }
    try (InputStream in = res.get().open(); NativeImage raw = NativeImage.read(in)) {
      int w = raw.getWidth();
      int h = raw.getHeight();
      int baseX = 0;
      int baseY = 0;
      if (cropped) {
        if (cropX < 0 || cropY < 0 || cropX + cropW > w || cropY + cropH > h) {
          return Optional.empty();
        }
        baseX = cropX;
        baseY = cropY;
        w = cropW;
        h = cropH;
      }
      int minX = w, minY = h, maxX = -1, maxY = -1;
      for (int y = 0; y < h; y++) {
        for (int x = 0; x < w; x++) {
          int alpha = (raw.getPixel(baseX + x, baseY + y) >>> 24) & 0xFF;
          // Faint haze is padding, not art: the transport buttons carry a
          // 2 px sky-blue glow (alpha 26) on each side, which survived the old
          // 8 threshold and showed up as extra blue pixels beside the icon.
          if (alpha > VISIBLE_ALPHA) {
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
          }
        }
      }
      if (maxX < minX || maxY < minY) {
        return Optional.empty();
      }
      int tw = maxX - minX + 1;
      int th = maxY - minY + 1;
      String name = packPath.substring(packPath.lastIndexOf('/') + 1).replace(".png", "_trimmed")
          + Integer.toHexString(key.hashCode());
      Identifier dest = Identifier.fromNamespaceAndPath("openorigins", "pack/" + name);
      TextureResources texture;
      try (NativeImage trimmed = new NativeImage(tw, th, false)) {
        for (int y = 0; y < th; y++) {
          for (int x = 0; x < tw; x++) {
            trimmed.setPixel(x, y, raw.getPixel(baseX + minX + x, baseY + minY + y));
          }
        }
        texture = TextureResources.from2dImage(() -> "openorigins-pack-icon", trimmed);
      }
      try {
        mc.getTextureManager().registerProvider(dest, new ExternalTextureProvider(texture));
      } catch (Throwable t) {
        texture.close();
        throw t;
      }
      LoadedIcon icon = new LoadedIcon(dest, tw, th);
      CACHE.put(key, icon);
      return Optional.of(icon);
    } catch (Exception e) {
      return Optional.empty();
    }
  }

  /**
   * Every PNG of the loaded packs under {@code assets/minecraft/<dir>}, as
   * pack paths ("textures/custom/ui/..."). The list is read from the packs at
   * runtime, so it follows whatever version the server currently ships.
   */
  public static java.util.List<String> list(String dir) {
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || dir == null || dir.isBlank()) {
      return java.util.List.of();
    }
    java.util.List<String> out = new java.util.ArrayList<>();
    try {
      var filter = (java.util.function.Predicate<Identifier>)
          id -> id.getPath().toLowerCase(java.util.Locale.ROOT).endsWith(".png");
      out.addAll(VersionCompat.listResources(mc.getResourceManager(), dir, filter));
      if (out.isEmpty()) {
        // Some versions want the directory with a trailing slash.
        out.addAll(VersionCompat.listResources(mc.getResourceManager(),
            dir.endsWith("/") ? dir : dir + "/", filter));
      }
    } catch (Throwable t) {
      DebugLog.warn("[radial] pack listing failed for '{}'", dir, t);
    }
    if (out.isEmpty()) {
      DebugLog.info("[radial] pack listing empty for '{}'", dir);
    }
    java.util.Collections.sort(out);
    return out;
  }

  public static void clearCache() {
    CACHE.clear();
  }
}
