package com.openorigins.client.util;

import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;

/**
 * Picks a PNG with the operating system's own file dialog and copies it into
 * {@link UserIcons#folder()}. The dialog runs on its own thread — it is modal
 * and would freeze the game if it blocked the render thread — and the result is
 * handed back on the client thread.
 */
public final class IconImport {
  private IconImport() {}

  /** True while a dialog is open, so a second click cannot stack dialogs. */
  private static volatile boolean open;

  public static boolean busy() {
    return open;
  }

  /**
   * Opens the picker. The callback gets the copied file's name inside the icon
   * folder, or null when nothing was chosen. A non-square or unreadable image
   * is refused and also reported as null.
   */
  public static void pick(Consumer<String> onPicked) {
    if (open) {
      return;
    }
    open = true;
    Thread thread = new Thread(() -> {
      String copyName = null;
      try {
        FileDialog dialog = new FileDialog((Frame) null, "Pick a square PNG",
            FileDialog.LOAD);
        dialog.setFilenameFilter((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".png"));
        dialog.setVisible(true);
        String dir = dialog.getDirectory();
        String file = dialog.getFile();
        dialog.dispose();
        if (dir != null && file != null) {
          copyName = importFile(new File(dir, file));
        }
      } catch (Throwable t) {
        DebugLog.warn("[radial] file picker failed", t);
      } finally {
        String result = copyName;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
          mc.execute(() -> {
            open = false;
            onPicked.accept(result);
          });
        } else {
          open = false;
        }
      }
    }, "openorigins-icon-picker");
    thread.setDaemon(true);
    thread.start();
  }

  /** Copies one file into the folder; returns its name there, or null. */
  private static String importFile(File source) {
    try {
      if (!source.isFile()) {
        return null;
      }
      BufferedImage image = ImageIO.read(source);
      if (image == null || image.getWidth() != image.getHeight() || image.getWidth() < 8) {
        DebugLog.warn("[radial] '{}' is not a square image, ignored", source.getName());
        return null;
      }
      Path dir = UserIcons.folder();
      Files.createDirectories(dir);
      String base = source.getName();
      String stem = base.toLowerCase(Locale.ROOT).endsWith(".png")
          ? base.substring(0, base.length() - 4) : base;
      String name = stem + ".png";
      int n = 2;
      while (Files.exists(dir.resolve(name))) {
        if (Files.mismatch(dir.resolve(name), source.toPath()) == -1L) {
          // Same picture already imported: reuse it instead of duplicating.
          UserIcons.clearCache();
          return name;
        }
        name = stem + "_" + n + ".png";
        n++;
      }
      Files.copy(source.toPath(), dir.resolve(name), StandardCopyOption.COPY_ATTRIBUTES);
      UserIcons.clearCache();
      DebugLog.info("[radial] icon '{}' imported", name);
      return name;
    } catch (Throwable t) {
      DebugLog.warn("[radial] icon import failed", t);
      return null;
    }
  }
}
