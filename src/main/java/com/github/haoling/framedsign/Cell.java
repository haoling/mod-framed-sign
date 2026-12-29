package com.github.haoling.framedsign;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/** 看板の 1 マス。文字（1 コードポイント）、改行、アイテム絵文字のどれか。 */
public record Cell(String text, @Nullable ResourceLocation item, Style style) {
    public static final int LEFT = 0;
    public static final int CENTER = 1;
    public static final int RIGHT = 2;
    public static final int MIN_SIZE = 1;
    public static final int MAX_SIZE = 64;

    /**
     * 1 文字分の書式。
     *
     * @param size 文字の大きさ。16 で 1 ブロック
     */
    public record Style(boolean mincho, int size, boolean bold, int color, int align) {
        public static final Style DEFAULT = new Style(false, 4, false, 0x1D1D21, CENTER);

        public Style {
            size = Math.clamp(size, MIN_SIZE, MAX_SIZE);
            color &= 0xFFFFFF;
            align = Math.clamp(align, LEFT, RIGHT);
        }

        public Style withMincho(boolean v) {
            return new Style(v, size, bold, color, align);
        }

        public Style withSize(int v) {
            return new Style(mincho, v, bold, color, align);
        }

        public Style withBold(boolean v) {
            return new Style(mincho, size, v, color, align);
        }

        public Style withColor(int v) {
            return new Style(mincho, size, bold, v, align);
        }

        public Style withAlign(int v) {
            return new Style(mincho, size, bold, color, v);
        }
    }

    public static Cell text(int codePoint, Style style) {
        return new Cell(Character.toString(codePoint), null, style);
    }

    public static Cell newline(Style style) {
        return new Cell("\n", null, style);
    }

    public static Cell item(ResourceLocation id, Style style) {
        return new Cell("", id, style);
    }

    public boolean isNewline() {
        return item == null && text.equals("\n");
    }

    public Cell withStyle(Style s) {
        return new Cell(text, item, s);
    }

    /** コピーや説明文に使う、書式なしの表記。 */
    public String plain() {
        return item != null ? ":" + item + ":" : text;
    }
}
