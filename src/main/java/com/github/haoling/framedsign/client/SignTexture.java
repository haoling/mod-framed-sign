package com.github.haoling.framedsign.client;

import com.github.haoling.framedsign.Cell;
import com.github.haoling.framedsign.FramedSign;
import com.github.haoling.framedsign.SignDoc;
import com.github.haoling.framedsign.SignLayout;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** 看板 1 枚分のキャンバスと文字を 1 枚の画像に描いたもの。アイテム絵文字は含まない。 */
final class SignTexture extends AbstractTexture {
    private static int next;

    final SignLayout layout;
    final ResourceLocation location = FramedSign.id("sign/" + next++);
    final RenderType renderType;
    long lastUsed;

    SignTexture(SignDoc doc, Cell.Style tail) {
        layout = new SignLayout(doc, tail, Fonts::advance);
        // 小さい看板は近くで見るので細かく描く
        float scale = doc.width() * doc.height() <= 4 ? 16 : 8;
        int w = Math.round(SignLayout.canvasSize(doc.width(), doc.frame()) * scale);
        int h = Math.round(SignLayout.canvasSize(doc.height(), doc.frame()) * scale);
        try (NativeImage image = new NativeImage(NativeImage.Format.RGBA, w, h, false)) {
            image.fillRect(0, 0, w, h, abgr(doc.canvas()));
            for (int i = 0; i < doc.cells().size(); i++) {
                Cell cell = doc.cells().get(i);
                if (cell.item() == null && !cell.isNewline()) {
                    draw(image, cell, layout.places.get(i), scale);
                }
            }
            int levels = Mth.log2(Math.min(w, h));
            TextureUtil.prepareImage(getId(), Math.min(levels, 6), w, h);
            image.upload(0, 0, 0, false);
        }
        bind();
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        setFilter(true, true);
        Minecraft.getInstance().getTextureManager().register(location, this);
        renderType = Types.sign(location);
    }

    private static void draw(NativeImage image, Cell cell, SignLayout.Place place, float scale) {
        Fonts.Glyph g = Fonts.of(cell.style()).glyph(cell.text().codePointAt(0), Math.round(cell.style().size() * scale));
        int left = Math.round((place.x() + SignLayout.PADDING) * scale) + g.left();
        int top = Math.round((place.baseline() + SignLayout.PADDING) * scale) + g.top();
        int color = abgr(cell.style().color());
        for (int y = Math.max(0, -top); y < g.height() && top + y < image.getHeight(); y++) {
            for (int x = Math.max(0, -left); x < g.width() && left + x < image.getWidth(); x++) {
                int a = g.alpha()[y * g.width() + x] & 0xFF;
                if (a != 0) {
                    int under = image.getPixelRGBA(left + x, top + y);
                    image.setPixelRGBA(left + x, top + y, FastColor.ARGB32.lerp(a / 255F, under, color));
                }
            }
        }
    }

    private static int abgr(int rgb) {
        return 0xFF000000 | (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16 & 0xFF;
    }

    @Override
    public void load(ResourceManager manager) {
    }

    void release() {
        Minecraft.getInstance().getTextureManager().release(location);
    }

    /** バニラの entitySolid と同じで、縮小時になめらかにする設定だけが違う。 */
    private abstract static class Types extends RenderType {
        private Types() {
            super("", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {
            }, () -> {
            });
        }

        static RenderType sign(ResourceLocation texture) {
            return create("framedsign", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false,
                    CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_SOLID_SHADER)
                            .setTextureState(new TextureStateShard(texture, true, true)).setTransparencyState(NO_TRANSPARENCY)
                            .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true));
        }
    }
}
