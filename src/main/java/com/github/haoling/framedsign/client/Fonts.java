package com.github.haoling.framedsign.client;

import com.github.haoling.framedsign.Cell;
import com.github.haoling.framedsign.FramedSign;
import net.minecraft.client.Minecraft;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** 同梱の明朝とゴシックを読み、1 文字ずつ濃淡の画像にする。描画スレッドだけで使う。 */
final class Fonts {
    private static final int CACHE = 2000;
    private static final Map<String, Fonts> LOADED = new HashMap<>();

    /** left, top は、文字の左端とベースラインから見た画像の左上（ピクセル、下向きが正）。 */
    record Glyph(int left, int top, int width, int height, byte[] alpha) {
    }

    private record Key(int codePoint, int pixels) {
    }

    private final ByteBuffer data;
    private final STBTTFontinfo info = STBTTFontinfo.create();
    private final Map<Integer, Float> advances = new HashMap<>();
    private final Map<Key, Glyph> glyphs = new LinkedHashMap<>(256, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Glyph> eldest) {
            return size() > CACHE;
        }
    };

    private Fonts(String name) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(FramedSign.id("fonts/" + name + ".otf"))) {
            byte[] bytes = in.readAllBytes();
            data = MemoryUtil.memAlloc(bytes.length);
            data.put(bytes).flip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (!STBTruetype.stbtt_InitFont(info, data)) {
            throw new IllegalStateException("フォントを読めない: " + name);
        }
    }

    static Fonts of(Cell.Style style) {
        return LOADED.computeIfAbsent((style.mincho() ? "mincho" : "gothic") + (style.bold() ? "_bold" : "_regular"), Fonts::new);
    }

    /** SignLayout に渡す文字送り。アイテムは正方形。 */
    static float advance(Cell cell) {
        return cell.item() != null ? 1 : of(cell.style()).advance(cell.text().codePointAt(0));
    }

    private float advance(int codePoint) {
        return advances.computeIfAbsent(codePoint, cp -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer advance = stack.mallocInt(1);
                STBTruetype.stbtt_GetCodepointHMetrics(info, cp, advance, null);
                return advance.get(0) * STBTruetype.stbtt_ScaleForMappingEmToPixels(info, 1);
            }
        });
    }

    Glyph glyph(int codePoint, int pixels) {
        return glyphs.computeIfAbsent(new Key(codePoint, pixels), k -> {
            float scale = STBTruetype.stbtt_ScaleForMappingEmToPixels(info, pixels);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer x0 = stack.mallocInt(1);
                IntBuffer y0 = stack.mallocInt(1);
                IntBuffer x1 = stack.mallocInt(1);
                IntBuffer y1 = stack.mallocInt(1);
                STBTruetype.stbtt_GetCodepointBitmapBox(info, codePoint, scale, scale, x0, y0, x1, y1);
                int w = x1.get(0) - x0.get(0);
                int h = y1.get(0) - y0.get(0);
                if (w <= 0 || h <= 0) {
                    return new Glyph(0, 0, 0, 0, new byte[0]);
                }
                ByteBuffer out = MemoryUtil.memCalloc(w * h);
                try {
                    STBTruetype.stbtt_MakeCodepointBitmap(info, out, w, h, w, scale, scale, codePoint);
                    byte[] alpha = new byte[w * h];
                    out.get(alpha);
                    return new Glyph(x0.get(0), y0.get(0), w, h, alpha);
                } finally {
                    MemoryUtil.memFree(out);
                }
            }
        });
    }
}
