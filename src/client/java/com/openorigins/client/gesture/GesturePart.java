package com.openorigins.client.gesture;

import com.mojang.blaze3d.vertex.PoseStack;
import com.openorigins.client.util.RenderCompat;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import java.util.List;

/**
 * One gesture body part (head, torso, arm or leg) rendered natively instead of the
 * server's player-head stand-in, so shader packs see a normal skinned model.
 */
public final class GesturePart extends Model<Unit> {
  private static final float FIXED_YAW = (float) Math.PI;

  private final ModelPart primary;
  private final List<ModelPart> followers;

  public GesturePart(ModelPart root, String primary, String... followers) {
    super(root, RenderTypes::entityTranslucent);
    this.primary = root.getChild(primary);
    this.followers = java.util.Arrays.stream(followers).map(root::getChild).toList();
  }

  @Override
  public void setupAnim(Unit unit) {
    this.primary.yRot = FIXED_YAW;
    this.primary.xRot = 0.0F;
    for (ModelPart follower : this.followers) {
      copyPose(this.primary, follower);
    }
  }

  private static void copyPose(ModelPart source, ModelPart target) {
    target.x = source.x;
    target.y = source.y;
    target.z = source.z;
    target.xRot = source.xRot;
    target.yRot = source.yRot;
    target.zRot = source.zRot;
    target.xScale = source.xScale;
    target.yScale = source.yScale;
    target.zScale = source.zScale;
  }

  public void openorigins$submit(Identifier texture, PoseStack poseStack, SubmitNodeCollector collector,
      int packedLight, int packedOverlay, int outlineColor) {
    setupAnim(Unit.INSTANCE);
    poseStack.pushPose();
    poseStack.translate(0.5, 0.0, 0.5);
    poseStack.scale(-1.0F, -1.0F, 1.0F);
    RenderCompat.submitModel(collector, this, Unit.INSTANCE, poseStack, renderType(texture),
        packedLight, packedOverlay, outlineColor);
    poseStack.popPose();
  }
}
