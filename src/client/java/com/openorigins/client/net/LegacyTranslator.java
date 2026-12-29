package com.openorigins.client.net;

import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Decodes the server's item bytes into a local ItemStack.
 * Wire frame: [count][item-id][added][removed][(type-id, value)].
 * The server numbers items in 1.21 order and components in the order of its own
 * build, which shifts with every release (26.4 inserts dispense_behavior at 45,
 * so firework_explosion moves from 70 to 71). The frame is therefore decoded
 * with each numbering we know and accepted only when the whole frame is
 * consumed. Throws on failure; the caller substitutes EMPTY.
 */
public final class LegacyTranslator {
  private static final Map<Integer, String> ITEMS_121 = new HashMap<>();
  private static final Map<Integer, String> COMPONENTS_262 = new HashMap<>();
  private static final Map<Integer, String> COMPONENTS_263 = new HashMap<>();
  private static final Map<Integer, String> COMPONENTS_264 = new HashMap<>();
  private static final List<String> NUMBERING_NAMES = List.of("26.2", "26.3", "26.4");
  private static final List<Map<Integer, String>> NUMBERING_MAPS =
      List.of(COMPONENTS_262, COMPONENTS_263, COMPONENTS_264);
  private static final java.util.concurrent.atomic.AtomicBoolean loggedNumbering =
      new java.util.concurrent.atomic.AtomicBoolean();
  private static volatile boolean tablesLoaded;

  private LegacyTranslator() {}

  private static synchronized void ensureTables() {
    if (tablesLoaded) return;
    tablesLoaded = true;
    loadIds("reg121.json", "items", ITEMS_121);
    loadIds("components.json", null, COMPONENTS_262);
    loadIds("components263.json", null, COMPONENTS_263);
    loadIds("components264.json", null, COMPONENTS_264);
  }

  private static void loadIds(String file, String section, Map<Integer, String> into) {
    try (InputStream in = LegacyTranslator.class
        .getResourceAsStream("/assets/openorigins/tables/" + file)) {
      if (in == null) {
        com.openorigins.client.util.DebugLog.warn("[OpenOrigins] table " + file + " missing");
        return;
      }
      JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
          .getAsJsonObject();
      if (section != null) {
        root = root.getAsJsonObject(section);
      }
      root.entrySet()
          .forEach(e -> into.put(Integer.parseInt(e.getKey()), e.getValue().getAsString()));
    } catch (Throwable t) {
      com.openorigins.client.util.DebugLog.warn("[OpenOrigins] failed to load " + file, t);
    }
  }

  public static ItemStack decodeItem(RegistryFriendlyByteBuf buf) {
    ensureTables();
    byte[] raw = new byte[buf.readableBytes()];
    buf.readBytes(raw);
    // Same read as Origins Enhanced: the plain client codec over the rest of the frame.
    // The 1.21 item ids and the shifted component ids are only a fallback for the
    // packets that this codec cannot consume completely.
    Object registries = com.openorigins.client.util.VersionCompat.registriesOf(buf);
    Object ids = com.openorigins.client.util.VersionCompat.idsOf(buf);
    ItemStack modern = decodeModern(raw, registries, ids);
    if (modern != null) {
      if (loggedNumbering.compareAndSet(false, true)) {
        com.openorigins.client.util.DebugLog.info(
            "[OpenOrigins] backitem decoded with the client codec: {}",
            BuiltInRegistries.ITEM.getKey(modern.getItem()));
      }
      return withPolymerStack(modern, registries);
    }
    ItemStack legacy = decodeLegacy(raw, registries, ids);
    if (legacy == null) {
      throw new IllegalStateException("no component numbering matches this packet");
    }
    if (loggedNumbering.compareAndSet(false, true)) {
      com.openorigins.client.util.DebugLog.info(
          "[OpenOrigins] backitem decoded with the legacy tables: {}",
          BuiltInRegistries.ITEM.getKey(legacy.getItem()));
    }
    return legacy;
  }

  private static ItemStack decodeLegacy(byte[] raw, Object registries, Object ids) {
    for (Map<Integer, String> numbering : NUMBERING_MAPS) {
      try {
        return decodeRaw(raw, numbering, registries, ids);
      } catch (RuntimeException ignored) {
      }
    }
    return null;
  }

  /** Plain vanilla read, as the current server sends it to Origins Enhanced. */
  private static ItemStack decodeModern(byte[] raw, Object registries, Object ids) {
    try {
      RegistryFriendlyByteBuf buf = (RegistryFriendlyByteBuf)
          com.openorigins.client.util.VersionCompat.registryBuf(
              Unpooled.wrappedBuffer(raw), registries, ids);
      ItemStack stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
      return buf.readableBytes() == 0 ? stack : null;
    } catch (RuntimeException e) {
      return null;
    }
  }

  private static ItemStack decodeRaw(byte[] raw, Map<Integer, String> numbering,
      Object registries, Object ids) {
    RegistryFriendlyByteBuf buf = (RegistryFriendlyByteBuf)
        com.openorigins.client.util.VersionCompat.registryBuf(
            Unpooled.wrappedBuffer(raw), registries, ids);
    int count = buf.readVarInt();
    if (count <= 0) {
      return ItemStack.EMPTY;
    }
    int legacyId = buf.readVarInt();
    String itemKey = ITEMS_121.get(legacyId);
    if (itemKey == null) {
      throw new IllegalStateException("unknown 1.21 item id " + legacyId);
    }
    Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(itemKey));
    int added = buf.readVarInt();
    int removed = buf.readVarInt();
    DataComponentPatch.Builder patch = DataComponentPatch.builder();
    for (int i = 0; i < added; i++) {
      DataComponentType<?> type = componentType(buf.readVarInt(), numbering);
      if (type == DataComponents.FIREWORKS) {
        decodeInto(DataComponentPatch.builder(), type, buf);
        continue;
      }
      if (type == DataComponents.TOOLTIP_DISPLAY && numbering != COMPONENTS_264) {
        // 26.4 added split_lines in front of hide_tooltip and moved hidden
        // component ids to the current registry.
        boolean hideTooltip = buf.readBoolean();
        int hiddenCount = buf.readVarInt();
        var hidden = new it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet<DataComponentType<?>>();
        for (int j = 0; j < hiddenCount; j++) {
          hidden.add(componentType(buf.readVarInt(), numbering));
        }
        patch.set(DataComponents.TOOLTIP_DISPLAY,
            com.openorigins.client.util.VersionCompat.tooltipDisplay(hideTooltip, hidden));
        continue;
      }
      decodeInto(patch, type, buf);
    }
    for (int i = 0; i < removed; i++) {
      patch.remove(componentType(buf.readVarInt(), numbering));
    }
    if (buf.readableBytes() != 0) {
      throw new IllegalStateException(buf.readableBytes() + " bytes left after decoding");
    }
    Holder<Item> holder = item.builtInRegistryHolder();
    return withPolymerStack(new ItemStack(holder, count, patch.build()), registries);
  }

  /**
   * The server shows vanilla clients a stand-in item and puts the real one, with
   * the model the pack draws, into custom data.
   */
  private static ItemStack withPolymerStack(ItemStack outer, Object registries) {
    CustomData data = outer.get(DataComponents.CUSTOM_DATA);
    if (data == null) {
      return outer;
    }
    CompoundTag polymer = data.copyTag().getCompoundOrEmpty("$polymer:stack");
    String id = polymer.getStringOr("id", "");
    if (id.isEmpty()) {
      return outer;
    }
    CompoundTag components = polymer.getCompoundOrEmpty("components");
    CompoundTag stackTag = new CompoundTag();
    stackTag.putString("id", id);
    stackTag.putInt("count", 1);
    stackTag.put("components", components);
    var parsed = ItemStack.CODEC.parse(
        com.openorigins.client.util.VersionCompat.registryOps(registries), stackTag);
    if (parsed.result().isPresent()) {
      return parsed.result().get();
    }
    // One component the client does not know makes the whole stack unparseable;
    // the stand-in would then be shown instead of the cosmetic, so fall back to
    // reading the components one by one and skipping only the unknown ones.
    ItemStack lenient = lenientStack(id, components, registries);
    if (lenient == null) {
      com.openorigins.client.util.DebugLog.warn(
          "[OpenOrigins] polymer stack {} could not be decoded ({}), keeping the stand-in {}: {}",
          id, parsed.error().map(DataResult.Error::message).orElse("?"),
          BuiltInRegistries.ITEM.getKey(outer.getItem()), components);
      return outer;
    }
    com.openorigins.client.util.DebugLog.warn(
        "[OpenOrigins] polymer stack {} needed a lenient decode ({}); kept components {}",
        id, parsed.error().map(DataResult.Error::message).orElse("?"),
        lenient.getComponents().keySet().stream()
            .map(c -> BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(c).toString()).toList());
    return lenient;
  }

  private static ItemStack lenientStack(String id, CompoundTag components,
      Object registries) {
    Identifier name = Identifier.tryParse(id);
    if (name == null || !BuiltInRegistries.ITEM.containsKey(name)) {
      return null;
    }
    ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(name));
    RegistryOps<net.minecraft.nbt.Tag> ops =
        com.openorigins.client.util.VersionCompat.registryOps(registries);
    for (String key : components.keySet()) {
      Identifier componentId = Identifier.tryParse(key);
      if (componentId == null || !BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(componentId)) {
        continue;
      }
      applyComponent(stack, BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(componentId),
          components.get(key), ops);
    }
    return stack;
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static void applyComponent(ItemStack stack, DataComponentType<?> type,
      net.minecraft.nbt.Tag value, RegistryOps<net.minecraft.nbt.Tag> ops) {
    try {
      Object decoded = ((DataComponentType) type).codec().parse(ops, value).result().orElse(null);
      if (decoded != null) {
        ((ItemStack) stack).set((DataComponentType) type, decoded);
      }
    } catch (RuntimeException ignored) {
    }
  }

  static DataComponentType<?> componentType(int id) {
    ensureTables();
    return componentType(id, COMPONENTS_262);
  }

  private static DataComponentType<?> componentType(int id, Map<Integer, String> numbering) {
    String key = numbering.get(id);
    if (key == null) {
      throw new IllegalStateException("unknown component id " + id);
    }
    Identifier name = Identifier.parse(key);
    if (!BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(name)) {
      throw new IllegalStateException("component " + key + " is missing in this client");
    }
    return BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(name);
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static void decodeInto(DataComponentPatch.Builder patch, DataComponentType<?> type,
      RegistryFriendlyByteBuf buf) {
    StreamCodec codec = type.streamCodec();
    Object value = codec.decode(buf);
    ((DataComponentPatch.Builder) patch).set((DataComponentType) type, value);
  }
}
