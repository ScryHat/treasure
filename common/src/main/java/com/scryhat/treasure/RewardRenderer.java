package com.scryhat.treasure;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.AABB;

final class RewardRenderer extends EntityRenderer<RewardDrop, RewardRenderer.State> {
    private final ItemModelResolver resolver;

    static final class State extends ItemClusterRenderState {
        DungeonLoot.Rarity rarity;
    }

    RewardRenderer(EntityRendererProvider.Context context) {
        super(context);
        resolver = context.getItemModelResolver();
        shadowRadius = 0.13f;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    protected AABB getBoundingBoxForCulling(RewardDrop drop) {
        return drop.getBoundingBox().expandTowards(0, 2.5, 0);
    }

    @Override
    protected boolean shouldShowName(RewardDrop drop, double distance) {
        return distance < 16 * 16 && drop.hasCustomName();
    }

    @Override
    public void extractRenderState(RewardDrop drop, State state, float partialTick) {
        super.extractRenderState(drop, state, partialTick);
        state.extractItemGroupRenderState(drop, drop.stack(), resolver);
        state.rarity = drop.rarity();
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, pose, collector, camera);
        pose.pushPose();
        pose.translate(0, 0.24 + 0.04 * Math.sin(state.ageInTicks * 0.1), 0);
        pose.mulPose(Axis.YP.rotation(state.ageInTicks * 0.045f));
        state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
        var rarity = state.rarity;
        if (rarity == DungeonLoot.Rarity.COMMON || rarity == DungeonLoot.Rarity.MAGIC) return;
        float time = state.ageInTicks * 0.06f;
        collector.submitCustomGeometry(pose, RenderTypes.linesTranslucent(),
                (transform, vertices) -> beam(transform, vertices, rarity, time));
    }

    static void beam(PoseStack.Pose transform, VertexConsumer vertices, DungeonLoot.Rarity rarity, float time) {
        if (rarity == DungeonLoot.Rarity.RARE) {
            segment(transform, vertices, 0, 0.16f, 0, 0, 1.9f, 0, 0xffffe675, 0x20fffac2);
            return;
        }
        int color = rarity == DungeonLoot.Rarity.UNIQUE ? 0xffb046 : 0xdf83ff;
        for (int side = -1; side <= 1; side += 2) {
            float x = 0, z = 0;
            for (int i = 1; i <= 36; i++) {
                double angle = time + i * Math.PI / 9;
                float radius = side * 0.11f * Math.min(1f, i / 5f);
                float nx = (float) Math.cos(angle) * radius;
                float nz = (float) Math.sin(angle) * radius;
                segment(transform, vertices, x, 0.16f + (i - 1) * 0.065f, z,
                        nx, 0.16f + i * 0.065f, nz, color | (252 - 7 * (i - 1)) << 24, color | (252 - 7 * i) << 24);
                x = nx;
                z = nz;
            }
        }
    }

    private static void segment(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z,
                                float u, float v, float w, int start, int end) {
        float dx = u - x, dy = v - y, dz = w - z;
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        out.addVertex(pose, x, y, z).setColor(start).setNormal(pose, dx / length, dy / length, dz / length).setLineWidth(2);
        out.addVertex(pose, u, v, w).setColor(end).setNormal(pose, dx / length, dy / length, dz / length).setLineWidth(2);
    }
}
