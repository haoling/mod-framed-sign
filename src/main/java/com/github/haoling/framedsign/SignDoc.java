package com.github.haoling.framedsign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** 看板 1 枚の中身。変更するときは作り直す（描画側が同一インスタンスかどうかで描き直しを決める）。 */
public record SignDoc(int width, int height, int canvas, FrameStyle frame, int valign, List<Cell> cells) {
    public static final int MAX_WIDTH = 8;
    public static final int MAX_HEIGHT = 6;
    public static final int MAX_CELLS = 512;
    /** 上下の位置。 */
    public static final int TOP = 0;
    public static final int MIDDLE = 1;
    public static final int BOTTOM = 2;

    public static final SignDoc EMPTY = new SignDoc(1, 1, 0xF9F5E7, FrameStyle.BIRCH, MIDDLE, List.of());

    public SignDoc {
        width = Math.clamp(width, 1, MAX_WIDTH);
        height = Math.clamp(height, 1, MAX_HEIGHT);
        canvas &= 0xFFFFFF;
        valign = Math.clamp(valign, TOP, BOTTOM);
        cells = List.copyOf(cells.size() > MAX_CELLS ? cells.subList(0, MAX_CELLS) : cells);
    }

    public SignDoc withSize(int w, int h) {
        return new SignDoc(w, h, canvas, frame, valign, cells);
    }

    public SignDoc withCanvas(int c) {
        return new SignDoc(width, height, c, frame, valign, cells);
    }

    public SignDoc withFrame(FrameStyle f) {
        return new SignDoc(width, height, canvas, f, valign, cells);
    }

    public SignDoc withValign(int v) {
        return new SignDoc(width, height, canvas, frame, v, cells);
    }

    public SignDoc withCells(List<Cell> c) {
        return new SignDoc(width, height, canvas, frame, valign, c);
    }

    public String plainText() {
        StringBuilder sb = new StringBuilder();
        cells.forEach(c -> sb.append(c.plain()));
        return sb.toString();
    }

    /** 同じ書式の続きを 1 つにまとめて保存する。 */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("w", width);
        tag.putInt("h", height);
        tag.putInt("canvas", canvas);
        tag.putString("frame", frame.name().toLowerCase(java.util.Locale.ROOT));
        tag.putInt("valign", valign);
        ListTag runs = new ListTag();
        int i = 0;
        while (i < cells.size()) {
            Cell first = cells.get(i++);
            CompoundTag run = new CompoundTag();
            Cell.Style s = first.style();
            run.putBoolean("mincho", s.mincho());
            run.putByte("size", (byte) s.size());
            run.putBoolean("bold", s.bold());
            run.putInt("color", s.color());
            run.putByte("align", (byte) s.align());
            if (first.item() != null) {
                run.putString("item", first.item().toString());
            } else {
                StringBuilder sb = new StringBuilder(first.text());
                while (i < cells.size() && cells.get(i).item() == null && cells.get(i).style().equals(s)) {
                    sb.append(cells.get(i++).text());
                }
                run.putString("text", sb.toString());
            }
            runs.add(run);
        }
        tag.put("runs", runs);
        return tag;
    }

    /** どんな中身でも、範囲に収めて読む（クライアントから届いたものもここを通す）。 */
    public static SignDoc load(CompoundTag tag) {
        if (tag.isEmpty()) {
            return EMPTY;
        }
        List<Cell> cells = new ArrayList<>();
        for (Tag t : tag.getList("runs", Tag.TAG_COMPOUND)) {
            CompoundTag run = (CompoundTag) t;
            Cell.Style s = new Cell.Style(run.getBoolean("mincho"), run.getByte("size"), run.getBoolean("bold"),
                    run.getInt("color"), run.getByte("align"));
            if (run.contains("item")) {
                ResourceLocation id = ResourceLocation.tryParse(run.getString("item"));
                if (id != null) {
                    cells.add(Cell.item(id, s));
                }
            } else {
                run.getString("text").codePoints().limit(MAX_CELLS).filter(SignDoc::allowed)
                        .forEach(cp -> cells.add(Cell.text(cp, s)));
            }
            if (cells.size() >= MAX_CELLS) {
                break;
            }
        }
        return new SignDoc(tag.getInt("w"), tag.getInt("h"), tag.getInt("canvas"), FrameStyle.byName(tag.getString("frame")),
                tag.getInt("valign"), cells);
    }

    public static boolean allowed(int cp) {
        return cp == '\n' || !(Character.isISOControl(cp) || cp >= 0xD800 && cp <= 0xDFFF);
    }
}
