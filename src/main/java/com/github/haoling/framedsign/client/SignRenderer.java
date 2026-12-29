package com.github.haoling.framedsign.client;

import com.github.haoling.framedsign.Cell;
import com.github.haoling.framedsign.FrameStyle;
import com.github.haoling.framedsign.SignDoc;
import com.github.haoling.framedsign.SignEntity;
import com.github.haoling.framedsign.SignLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** 額縁、キャンバス、アイテム絵文字を描く。描くときの座標は、看板の正面から見て x が右、y が上、z が手前。 */
final class SignRenderer extends EntityRenderer<SignEntity> {
    private static final float FRONT = 1 / 32F;
    /** アイテムを押しつぶした厚み（ブロック）。 */
    private static final float ITEM_DEPTH = 0.02F;

    private final RenderType atlas = RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS);

    SignRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(SignEntity sign) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(SignEntity sign, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        SignDoc doc = sign.doc();
        int w = doc.width();
        int h = doc.height();
        int[] lights = new int[w * h];
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                lights[y * w + x] = light(sign, x + 0.5F - w / 2F, y + 0.5F - h / 2F);
            }
        }
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-sign.getDirection().toYRot()));
        boolean framed = doc.frame() != FrameStyle.NONE;
        if (framed) {
            frame(doc, pose.last(), buffers.getBuffer(atlas), lights);
        }
        float z = framed ? 0 : 0.004F - FRONT;
        SignTexture texture = SignTextures.get(doc);
        if (texture != null) {
            canvas(doc, pose.last(), buffers.getBuffer(texture.renderType), lights, z);
            items(doc, texture.layout, pose, buffers, lights, z, sign);
        }
        pose.popPose();
        super.render(sign, yaw, partialTick, pose, buffers, light);
    }

    private static int light(SignEntity sign, float right, float up) {
        Direction side = sign.getDirection().getCounterClockWise();
        Vec3 at = sign.position().add(side.getStepX() * right, up, side.getStepZ() * right);
        return LevelRenderer.getLightColor(sign.level(), BlockPos.containing(at));
    }

    private static void canvas(SignDoc doc, PoseStack.Pose pose, VertexConsumer out, int[] lights, float z) {
        int w = doc.width();
        int h = doc.height();
        float cw = SignLayout.canvasSize(w, doc.frame()) / 16;
        float ch = SignLayout.canvasSize(h, doc.frame()) / 16;
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                float x0 = Math.max(-cw / 2, x - w / 2F);
                float x1 = Math.min(cw / 2, x + 1 - w / 2F);
                float y0 = Math.max(-ch / 2, y - h / 2F);
                float y1 = Math.min(ch / 2, y + 1 - h / 2F);
                // 法線を上に向けると、壁の向きに関係なく、選んだ色のままの明るさになる
                quad(pose, out, lights[y * w + x], 0, 1, 0,
                        x0, y0, z, x0 / cw + 0.5F, 0.5F - y0 / ch,
                        x1, y0, z, x1 / cw + 0.5F, 0.5F - y0 / ch,
                        x1, y1, z, x1 / cw + 0.5F, 0.5F - y1 / ch,
                        x0, y1, z, x0 / cw + 0.5F, 0.5F - y1 / ch);
            }
        }
    }

    private static void items(SignDoc doc, SignLayout layout, PoseStack pose, MultiBufferSource buffers, int[] lights, float z, SignEntity sign) {
        int w = doc.width();
        int h = doc.height();
        float left = -SignLayout.canvasSize(w, doc.frame()) / 2 + SignLayout.PADDING;
        float top = SignLayout.canvasSize(h, doc.frame()) / 2 - SignLayout.PADDING;
        for (int i = 0; i < doc.cells().size(); i++) {
            Cell cell = doc.cells().get(i);
            SignLayout.Place p = layout.places.get(i);
            if (cell.item() == null || !layout.inside(p)) {
                continue;
            }
            float size = p.size() / 16;
            float x = (left + p.x()) / 16 + size / 2;
            float y = (top - p.y()) / 16 - size / 2;
            int light = lights[Math.clamp((int) (y + h / 2F), 0, h - 1) * w + Math.clamp((int) (x + w / 2F), 0, w - 1)];
            pose.pushPose();
            pose.translate(x, y, z + 0.002F + ITEM_DEPTH / 2);
            pose.scale(size, size, size);
            // 位置だけをつぶし、法線は残す。こうするとブロックの面ごとの明るさが消えない
            pose.last().pose().scale(1, 1, ITEM_DEPTH / size);
            Minecraft.getInstance().getItemRenderer().renderStatic(stack(cell), ItemDisplayContext.GUI, light,
                    OverlayTexture.NO_OVERLAY, pose, buffers, sign.level(), 0);
            pose.popPose();
        }
    }

    /** 無くなった mod のアイテムは、バリアブロックの絵で示す。 */
    static ItemStack stack(Cell cell) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(cell.item()).orElse(net.minecraft.world.item.Items.BARRIER));
    }

    private static void frame(SignDoc doc, PoseStack.Pose pose, VertexConsumer out, int[] lights) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                .apply(ResourceLocation.withDefaultNamespace("block/" + doc.frame().texture));
        int w = doc.width();
        int h = doc.height();
        float b = SignLayout.BORDER / 16;
        float hw = w / 2F;
        float hh = h / 2F;
        for (int x = 0; x < w; x++) {
            float x0 = x - hw;
            float x1 = x0 + 1;
            horizontal(pose, out, sprite, lights[(h - 1) * w + x], x0, x1, hh - b, hh, x == 0 ? b : 0, x == w - 1 ? b : 0, true);
            horizontal(pose, out, sprite, lights[x], x0, x1, -hh, -hh + b, x == 0 ? b : 0, x == w - 1 ? b : 0, false);
        }
        for (int y = 0; y < h; y++) {
            float y0 = y - hh + (y == 0 ? b : 0);
            float y1 = y + 1 - hh - (y == h - 1 ? b : 0);
            vertical(pose, out, sprite, lights[y * w], -hw, -hw + b, y0, y1, y - hh, true);
            vertical(pose, out, sprite, lights[y * w + w - 1], hw - b, hw, y0, y1, y - hh, false);
        }
        // 左右の外側の面は、角まで 1 枚で描く
        for (int y = 0; y < h; y++) {
            float y0 = y - hh;
            float y1 = y0 + 1;
            float u0 = sprite.getU(0);
            float u1 = sprite.getU(b);
            float v0 = sprite.getV(0);
            float v1 = sprite.getV(1);
            quad(pose, out, lights[y * w], -1, 0, 0, -hw, y0, -FRONT, u0, v1, -hw, y0, FRONT, u1, v1, -hw, y1, FRONT, u1, v0, -hw, y1, -FRONT, u0, v0);
            quad(pose, out, lights[y * w + w - 1], 1, 0, 0, hw, y0, FRONT, u0, v1, hw, y0, -FRONT, u1, v1, hw, y1, -FRONT, u1, v0, hw, y1, FRONT, u0, v0);
        }
    }

    /** 上下の横木 1 ブロック分。cut は、内側の面を縦木の分だけ短くする長さ。 */
    private static void horizontal(PoseStack.Pose pose, VertexConsumer out, TextureAtlasSprite s, int light, float x0, float x1,
                                   float y0, float y1, float cut0, float cut1, boolean top) {
        float u0 = s.getU(0);
        float u1 = s.getU(1);
        float v0 = s.getV(0);
        float v1 = s.getV(y1 - y0);
        quad(pose, out, light, 0, 0, 1, x0, y0, FRONT, u0, v1, x1, y0, FRONT, u1, v1, x1, y1, FRONT, u1, v0, x0, y1, FRONT, u0, v0);
        // 上を向く面と下を向く面。外側は全長、内側は縦木を除いた長さ
        float a0 = x0 + (top ? 0 : cut0);
        float a1 = x1 - (top ? 0 : cut1);
        quad(pose, out, light, 0, 1, 0, a0, y1, FRONT, u0, v1, a1, y1, FRONT, u1, v1, a1, y1, -FRONT, u1, v0, a0, y1, -FRONT, u0, v0);
        a0 = x0 + (top ? cut0 : 0);
        a1 = x1 - (top ? cut1 : 0);
        quad(pose, out, light, 0, -1, 0, a0, y0, -FRONT, u0, v1, a1, y0, -FRONT, u1, v1, a1, y0, FRONT, u1, v0, a0, y0, FRONT, u0, v0);
    }

    /** 左右の縦木 1 ブロック分の、正面と内側の面。 */
    private static void vertical(PoseStack.Pose pose, VertexConsumer out, TextureAtlasSprite s, int light, float x0, float x1,
                                 float y0, float y1, float blockY, boolean left) {
        // 木目が縦に流れるように、テクスチャを 90 度回す
        float u0 = s.getU(y0 - blockY);
        float u1 = s.getU(y1 - blockY);
        float v0 = s.getV(0);
        float v1 = s.getV(x1 - x0);
        quad(pose, out, light, 0, 0, 1, x0, y0, FRONT, u0, v0, x1, y0, FRONT, u0, v1, x1, y1, FRONT, u1, v1, x0, y1, FRONT, u1, v0);
        if (left) {
            quad(pose, out, light, 1, 0, 0, x1, y0, FRONT, u0, v0, x1, y0, -FRONT, u0, v1, x1, y1, -FRONT, u1, v1, x1, y1, FRONT, u1, v0);
        } else {
            quad(pose, out, light, -1, 0, 0, x0, y0, -FRONT, u0, v0, x0, y0, FRONT, u0, v1, x0, y1, FRONT, u1, v1, x0, y1, -FRONT, u1, v0);
        }
    }

    /** 頂点は「x, y, z, u, v」を 4 つ、正面から見て反時計回りに並べる。 */
    private static void quad(PoseStack.Pose pose, VertexConsumer out, int light, float nx, float ny, float nz, float... v) {
        for (int i = 0; i < 20; i += 5) {
            out.addVertex(pose, v[i], v[i + 1], v[i + 2]).setColor(-1).setUv(v[i + 3], v[i + 4])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }
    }
}
