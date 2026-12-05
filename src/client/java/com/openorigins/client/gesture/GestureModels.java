package com.openorigins.client.gesture;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.Identifier;

/** Registers and bakes the gesture part models, keyed by the server's part id. */
public final class GestureModels {
  private static final ModelLayerLocation HEAD = layer("gesture_head");
  private static final ModelLayerLocation BODY = layer("gesture_body");
  private static final ModelLayerLocation LEFT_ARM_SLIM = layer("gesture_left_arm_slim");
  private static final ModelLayerLocation RIGHT_ARM_SLIM = layer("gesture_right_arm_slim");
  private static final ModelLayerLocation LEFT_ARM = layer("gesture_left_arm");
  private static final ModelLayerLocation RIGHT_ARM = layer("gesture_right_arm");
  private static final ModelLayerLocation LEFT_LEG = layer("gesture_left_leg");
  private static final ModelLayerLocation RIGHT_LEG = layer("gesture_right_leg");

  private static Int2ObjectMap<GesturePart> models;
  private static EntityModelSet builtFrom;

  private GestureModels() {}

  private static ModelLayerLocation layer(String id) {
    return new ModelLayerLocation(Identifier.fromNamespaceAndPath("openorigins", id), "main");
  }

  public static void registerLayers() {
    ModelLayerRegistry.registerModelLayer(HEAD,
        () -> part("head", 8, 8, 8, 0, 0, "hat", 32, 0, 0.5F));
    ModelLayerRegistry.registerModelLayer(BODY,
        () -> part("body", 8, 12, 4, 16, 16, "jacket", 16, 32, 0.25F));
    ModelLayerRegistry.registerModelLayer(LEFT_ARM_SLIM,
        () -> part("left_arm", 3, 12, 4, 32, 48, "left_sleeve", 48, 48, 0.25F));
    ModelLayerRegistry.registerModelLayer(RIGHT_ARM_SLIM,
        () -> part("right_arm", 3, 12, 4, 40, 16, "right_sleeve", 40, 32, 0.25F));
    ModelLayerRegistry.registerModelLayer(LEFT_ARM,
        () -> part("left_arm", 4, 12, 4, 32, 48, "left_sleeve", 48, 48, 0.25F));
    ModelLayerRegistry.registerModelLayer(RIGHT_ARM,
        () -> part("right_arm", 4, 12, 4, 40, 16, "right_sleeve", 40, 32, 0.25F));
    ModelLayerRegistry.registerModelLayer(LEFT_LEG,
        () -> part("left_leg", 4, 12, 4, 16, 48, "left_pants", 0, 48, 0.25F));
    ModelLayerRegistry.registerModelLayer(RIGHT_LEG,
        () -> part("right_leg", 4, 12, 4, 0, 16, "right_pants", 0, 32, 0.25F));
  }

  /**
   * A single body part, centred on its own axis with the top of the box eight pixels
   * above the origin (the pivot the gesture display transform expects).
   */
  private static LayerDefinition part(String name, int width, int height, int depth, int u, int v,
      String overlay, int overlayU, int overlayV, float inflate) {
    MeshDefinition mesh = new MeshDefinition();
    PartDefinition root = mesh.getRoot();
    root.addOrReplaceChild(name, box(u, v, width, height, depth, CubeDeformation.NONE), PartPose.ZERO);
    root.addOrReplaceChild(overlay,
        box(overlayU, overlayV, width, height, depth, new CubeDeformation(inflate)), PartPose.ZERO);
    return LayerDefinition.create(mesh, 64, 64);
  }

  private static CubeListBuilder box(int u, int v, int width, int height, int depth,
      CubeDeformation deformation) {
    return CubeListBuilder.create().texOffs(u, v)
        .addBox(-width / 2.0F, -8.0F, -depth / 2.0F, width, height, depth, deformation);
  }

  /** Server part id to baked model, rebuilding when the resource pack reloads. */
  public static GesturePart get(int modelId) {
    EntityModelSet set = Minecraft.getInstance().getEntityModels();
    if (models == null || builtFrom != set) {
      rebuild(set);
    }
    return models.get(modelId);
  }

  private static void rebuild(EntityModelSet set) {
    Int2ObjectMap<GesturePart> map = new Int2ObjectOpenHashMap<>();
    map.put(13, new GesturePart(set.bakeLayer(HEAD), "head", "hat"));
    map.put(12, new GesturePart(set.bakeLayer(BODY), "body", "jacket"));
    map.put(9, new GesturePart(set.bakeLayer(LEFT_ARM_SLIM), "left_arm", "left_sleeve"));
    map.put(8, new GesturePart(set.bakeLayer(RIGHT_ARM_SLIM), "right_arm", "right_sleeve"));
    map.put(7, new GesturePart(set.bakeLayer(LEFT_ARM), "left_arm", "left_sleeve"));
    map.put(6, new GesturePart(set.bakeLayer(RIGHT_ARM), "right_arm", "right_sleeve"));
    map.put(5, new GesturePart(set.bakeLayer(LEFT_LEG), "left_leg", "left_pants"));
    map.put(4, new GesturePart(set.bakeLayer(RIGHT_LEG), "right_leg", "right_pants"));
    models = map;
    builtFrom = set;
  }

  /** Part id from the display transform, or -1 when the id is not a known part. */
  public static int mapPartId(int shaderPart, boolean slim) {
    return switch (shaderPart) {
      case 2 -> slim ? 8 : 6;
      case 3 -> slim ? 9 : 7;
      case 4 -> 12;
      case 5 -> 4;
      case 6 -> 5;
      default -> -1;
    };
  }
}
