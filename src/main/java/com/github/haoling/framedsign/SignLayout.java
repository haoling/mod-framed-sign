package com.github.haoling.framedsign;

import java.util.ArrayList;
import java.util.List;

/**
 * 文字の並べ方。長さの単位は 1/16 ブロック、原点は書ける範囲の左上。
 * 最後に「終わり」を表す幅 0 のマスを 1 つ足すので、places の数は cells + 1。
 */
public final class SignLayout {
    /** 額縁の太さ。 */
    public static final float BORDER = 1;
    /** キャンバスの端から文字までの余白。 */
    public static final float PADDING = 0.75F;
    private static final float ASCENT = 0.88F;
    private static final float LINE = 1.2F;
    private static final String NO_LINE_START = "、。，．,.!?！？」』）】〉》〕］｝)]}ー々ゝゞぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ・：；:;…‥";
    private static final String NO_LINE_END = "「『（【〈《〔［｛([{";

    /** 1 em に対する文字送りの幅。 */
    public interface Metrics {
        float advance(Cell cell);
    }

    public record Row(int start, int end, float y, float height) {
    }

    /** x, y は em の四角の左上。 */
    public record Place(float x, float y, float width, float size, int row) {
        public float baseline() {
            return y + size * ASCENT;
        }
    }

    public final float width;
    public final float height;
    public final List<Row> rows = new ArrayList<>();
    public final List<Place> places = new ArrayList<>();
    public final float contentHeight;

    public static float innerSize(int blocks, FrameStyle frame) {
        return canvasSize(blocks, frame) - PADDING * 2;
    }

    public static float canvasSize(int blocks, FrameStyle frame) {
        return blocks * 16 - (frame == FrameStyle.NONE ? 0 : BORDER * 2);
    }

    public SignLayout(SignDoc doc, Cell.Style tail, Metrics metrics) {
        width = innerSize(doc.width(), doc.frame());
        height = innerSize(doc.height(), doc.frame());
        List<Cell> cells = new ArrayList<>(doc.cells());
        cells.add(Cell.newline(tail));
        float[] w = new float[cells.size()];
        for (int i = 0; i < w.length; i++) {
            Cell c = cells.get(i);
            w[i] = c.isNewline() ? 0 : metrics.advance(c) * c.style().size();
        }

        List<int[]> ranges = new ArrayList<>();
        int start = 0;
        float used = 0;
        for (int i = 0; i < w.length; i++) {
            boolean space = cells.get(i).text().equals(" ");
            if (i > start && !space && used + w[i] > width + 0.01F) {
                int cut = i;
                while (cut > start && !canBreak(cells, cut)) {
                    cut--;
                }
                if (cut == start) {
                    cut = i;
                }
                ranges.add(new int[]{start, cut});
                start = cut;
                used = 0;
                for (int j = start; j < i; j++) {
                    used += w[j];
                }
            }
            used += w[i];
            if (cells.get(i).isNewline()) {
                ranges.add(new int[]{start, i + 1});
                start = i + 1;
                used = 0;
            }
        }

        float[] heights = new float[ranges.size()];
        float total = 0;
        for (int r = 0; r < heights.length; r++) {
            int max = 0;
            int[] range = ranges.get(r);
            for (int i = range[0]; i < range[1]; i++) {
                // 改行の大きさは、空の行の高さにだけ使う
                if (!cells.get(i).isNewline() || range[1] - range[0] == 1) {
                    max = Math.max(max, cells.get(i).style().size());
                }
            }
            heights[r] = max * LINE;
            total += heights[r];
        }
        contentHeight = total;

        float y = switch (doc.valign()) {
            case SignDoc.TOP -> 0;
            case SignDoc.BOTTOM -> height - total;
            default -> (height - total) / 2;
        };
        y = Math.max(0, y);
        for (int r = 0; r < heights.length; r++) {
            int[] range = ranges.get(r);
            rows.add(new Row(range[0], range[1], y, heights[r]));
            float maxSize = heights[r] / LINE;
            float baseline = y + maxSize * ((LINE - 1) / 2 + ASCENT);
            // 同じ行の中の左・中央・右の文字を、それぞれひとかたまりで寄せる
            float[] group = new float[3];
            for (int i = range[0]; i < range[1]; i++) {
                group[cells.get(i).style().align()] += w[i];
            }
            float right = width - group[Cell.RIGHT];
            float center = Math.max(group[Cell.LEFT], Math.min((width - group[Cell.CENTER]) / 2, right - group[Cell.CENTER]));
            float[] x = {0, center, right};
            for (int i = range[0]; i < range[1]; i++) {
                Cell.Style s = cells.get(i).style();
                places.add(new Place(x[s.align()], baseline - s.size() * ASCENT, w[i], s.size(), r));
                x[s.align()] += w[i];
            }
            y += heights[r];
        }
    }

    private static boolean canBreak(List<Cell> cells, int i) {
        String prev = cells.get(i - 1).text();
        String next = cells.get(i).text();
        if (!next.isEmpty() && NO_LINE_START.contains(next) || !prev.isEmpty() && NO_LINE_END.contains(prev)) {
            return false;
        }
        return !(word(prev) && word(next));
    }

    private static boolean word(String s) {
        return s.length() == 1 && s.charAt(0) > ' ' && s.charAt(0) < 0x250;
    }

    public boolean overflows() {
        return contentHeight > height + 0.01F || places.stream().anyMatch(p -> p.width() > width + 0.01F);
    }

    /** 書ける範囲から完全に収まっているか。アイテムは画像と違い切り取れないので、はみ出したら描かない。 */
    public boolean inside(Place p) {
        return p.x() >= -PADDING && p.x() + p.size() <= width + PADDING && p.y() >= -PADDING && p.y() + p.size() <= height + PADDING;
    }

    /** 座標に最も近いカーソル位置。 */
    public int indexAt(float px, float py) {
        Row row = rows.getLast();
        for (Row r : rows) {
            if (py < r.y() + r.height()) {
                row = r;
                break;
            }
        }
        int best = row.start();
        float bestDistance = Float.MAX_VALUE;
        for (int i = row.start(); i < row.end(); i++) {
            Place p = places.get(i);
            float left = Math.abs(px - p.x());
            if (left < bestDistance) {
                bestDistance = left;
                best = i;
            }
            float right = Math.abs(px - p.x() - p.width());
            if (i + 1 < row.end() && right < bestDistance) {
                bestDistance = right;
                best = i + 1;
            }
        }
        return best;
    }
}
