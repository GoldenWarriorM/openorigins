package com.openorigins.client.util;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/**
 * Player-provided icons: square PNGs dropped into
 * {@code config/openorigins/radial_icons/}. Nothing is bundled with the mod, and
 * the files stay where the player put them.
 */
public final class UserIcons {
  private UserIcons() {}

  public record Icon(Identifier textureId, int width, int height) {}

  private static final Map<String, Icon> CACHE = new ConcurrentHashMap<>();

  public static Path folder() {
    return FabricLoader.getInstance().getConfigDir().resolve("openorigins").resolve("radial_icons");
  }

  /** PNG file names in the folder, sorted, extension included. */
  public static List<String> names() {
    List<String> out = new ArrayList<>();
    Path dir = folder();
    try {
      Files.createDirectories(dir);
      try (var stream = Files.list(dir)) {
        stream.filter(Files::isRegularFile)
            .map(p -> p.getFileName().toString())
            .filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png"))
            .forEach(out::add);
      }
    } catch (Throwable t) {
      DebugLog.warn("[radial] icon folder unreadable", t);
    }
    out.sort(String::compareToIgnoreCase);
    return out;
  }

  public static Optional<Icon> get(String fileName) {
    if (fileName == null || fileName.isBlank()) {
      return Optional.empty();
    }
    Icon cached = CACHE.get(fileName);
    if (cached != null) {
      return Optional.of(cached);
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null) {
      return Optional.empty();
    }
    Path file = folder().resolve(fileName);
    if (!Files.isRegularFile(file)) {
      return Optional.empty();
    }
    try (InputStream in = Files.newInputStream(file); NativeImage img = NativeImage.read(in)) {
      int w = img.getWidth();
      int h = img.getHeight();
      if (w <= 0 || h <= 0) {
        return Optional.empty();
      }
      String name = "user_" + Integer.toHexString(fileName.hashCode())
          + Integer.toHexString((int) Files.getLastModifiedTime(file).toMillis());
      Identifier dest = Identifier.fromNamespaceAndPath("openorigins", "pack/" + name);
      TextureResources texture =
          TextureResources.from2dImage(() -> "openorigins-user-icon", img);
      try {
        mc.getTextureManager().registerProvider(dest, new ExternalTextureProvider(texture));
      } catch (Throwable t) {
        texture.close();
        throw t;
      }
      Icon icon = new Icon(dest, w, h);
      CACHE.put(fileName, icon);
      return Optional.of(icon);
    } catch (Throwable t) {
      DebugLog.warn("[radial] icon '{}' failed", fileName, t);
      return Optional.empty();
    }
  }

  /** Picks up files added since the last look. */
  public static void clearCache() {
    CACHE.clear();
  }
}
