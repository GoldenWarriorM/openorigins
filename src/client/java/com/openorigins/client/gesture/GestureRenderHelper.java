package com.openorigins.client.gesture;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import com.openorigins.client.mixin.ItemStackRenderStateAccessor;
import com.openorigins.client.mixin.LayerRenderStateAccessor;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ItemDisplayEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState.LayerRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Display.ItemDisplay;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.PlayerHeadBlock;
import org.joml.Vector3f;

/**
 * Origin Realms renders gestures as one item display per body part: a player head
 * whose Y translation carries {@code 512 + 1024 * part}, and whose profile is the
 * player's skin. We recognise those displays and draw a native skinned body part
 * instead of the head item, so gestures look right under shader packs.
 */
public final class GestureRenderHelper {
  private static final double SPACING = 1024.0;
  private static final double OFFSET = 512.0;

  private GestureRenderHelper() {}

  public static void extract(ItemDisplay display, ItemDisplayEntityRenderState state) {
    ItemDisplay.ItemRenderState itemState = display.itemRenderState();
    if (itemState == null) {
      return;
    }
    ItemStack stack = itemState.itemStack();
    if (!(stack.getItem() instanceof BlockItem blockItem)
        || !(blockItem.getBlock() instanceof PlayerHeadBlock)) {
      return;
    }
    ResolvableProfile profile = stack.get(DataComponents.PROFILE);
    if (profile == null) {
      return;
    }
    Display.RenderState displayState = state.renderState;
    if (displayState == null) {
      return;
    }
    Transformation transformation = displayState.transformation().get(state.interpolationProgress);
    int partIndex = (int) -((transformation.translation().y() - OFFSET) / SPACING);
    if (partIndex <= 0) {
      return;
    }
    Supplier<PlayerSkinRenderCache.RenderInfo> skinSupplier =
        Minecraft.getInstance().playerSkinRenderCache().createLookup(profile);
    PlayerSkin skin = skinSupplier.get().playerSkin();
    int modelId = GestureModels.mapPartId(partIndex + 1, skin.model() == PlayerModelType.SLIM);
    if (modelId < 0) {
      return;
    }
    GesturePart part = GestureModels.get(modelId);
    if (part == null) {
      return;
    }

    // Undo the part offset so the re-rendered part sits where the display expects it.
    float correction = (float) (partIndex * SPACING);
    Vector3f translation = new Vector3f(transformation.translation());
    Transformation corrected = new Transformation(
        new Vector3f(translation.x(), translation.y() + correction, translation.z()),
        transformation.leftRotation(), transformation.scale(), transformation.rightRotation());
    state.renderState = new Display.RenderState(
        Display.GenericInterpolator.constant(corrected),
        displayState.billboardConstraints(),
        displayState.brightnessOverride(),
        displayState.shadowRadius(),
        displayState.shadowStrength(),
        displayState.glowColorOverride());

    ItemStackRenderState itemRenderState = state.item;
    ItemStackRenderStateAccessor itemAccessor = (ItemStackRenderStateAccessor) itemRenderState;
    ItemTransform transform = ItemTransform.NO_TRANSFORM;
    LayerRenderState[] layers = itemAccessor.openorigins$getLayers();
    if (itemAccessor.openorigins$getActiveLayerCount() > 0 && layers != null && layers.length > 0) {
      transform = ((LayerRenderStateAccessor) layers[0]).openorigins$getItemTransform();
    }
    ((GestureRenderStateExt) state).openorigins$setGesture(new GestureData(
        part, skinSupplier, transform, itemAccessor.openorigins$getDisplayContext()));
  }

  /** Returns false when the state was a gesture part and vanilla must not draw it. */
  public static boolean submit(ItemDisplayEntityRenderState state, PoseStack poseStack,
      SubmitNodeCollector collector, int packedLight) {
    GestureData data = ((GestureRenderStateExt) state).openorigins$getGesture();
    if (data == null) {
      return true;
    }
    poseStack.pushPose();
    com.openorigins.client.util.VersionCompat.rotate(poseStack, Axis.YP.rotation((float) Math.PI));
    ItemTransform original = data.transform();
    ItemTransform transform = new ItemTransform(original.rotation(), original.translation(),
        new Vector3f(0.9375F, 0.9375F, 0.9375F));
    transform.apply(data.displayContext().leftHand(), poseStack.last());
    Identifier texture = data.skin().get().playerSkin().body().texturePath();
    data.part().openorigins$submit(texture, poseStack, collector, packedLight,
        OverlayTexture.NO_OVERLAY, state.outlineColor);
    poseStack.popPose();
    return false;
  }

  public record GestureData(GesturePart part, Supplier<PlayerSkinRenderCache.RenderInfo> skin,
      ItemTransform transform, ItemDisplayContext displayContext) {}
}
