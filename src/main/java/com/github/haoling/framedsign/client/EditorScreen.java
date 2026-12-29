package com.github.haoling.framedsign.client;

import com.github.haoling.framedsign.Cell;
import com.github.haoling.framedsign.FrameStyle;
import com.github.haoling.framedsign.Net;
import com.github.haoling.framedsign.SignDoc;
import com.github.haoling.framedsign.SignEntity;
import com.github.haoling.framedsign.SignLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** 看板の編集画面。中央の見本がそのまま入力欄になっている。 */
final class EditorScreen extends Screen {
    private static final int TOP = 64;
    private static final int UNDO_LIMIT = 200;

    /** この画面でコピーした、書式つきの中身。 */
    private static List<Cell> clipboard = List.of();
    private static String clipboardText = "";

    private record Snapshot(SignDoc doc, int cursor, int anchor) {
    }

    private final SignEntity sign;
    private SignDoc doc;
    private Cell.Style style;
    private int cursor;
    private int anchor;
    private final Deque<Snapshot> undo = new ArrayDeque<>();
    private final Deque<Snapshot> redo = new ArrayDeque<>();
    private boolean colorCanvas;
    private boolean dragging;
    private long caretSince = Util.getMillis();

    private SignTexture texture;
    private EditBox sizeBox;
    private EditBox colorBox;
    /** 入力欄の表示を合わせるだけのときに、入力として扱わないための印。 */
    private boolean syncing;
    private float scale;
    private float originX;
    private float originY;

    EditorScreen(SignEntity sign) {
        super(Component.translatable("framedsign.editor.title"));
        this.sign = sign;
        doc = sign.doc();
        cursor = anchor = doc.cells().size();
        style = doc.cells().isEmpty() ? Cell.Style.DEFAULT : doc.cells().getLast().style();
    }

    // ---- 画面の部品 ----

    private int x;

    private FlatButton button(int y, int w, String key, java.util.function.BooleanSupplier on, Runnable action) {
        FlatButton b = new FlatButton(x, y, w, 16, Component.translatable("framedsign." + key), on, action);
        x += w;
        return addRenderableWidget(b);
    }

    private FlatButton symbol(int y, int w, String text, Runnable action) {
        FlatButton b = new FlatButton(x, y, w, 16, Component.literal(text), () -> false, action);
        x += w;
        return addRenderableWidget(b);
    }

    @Override
    protected void init() {
        int left = Math.max(4, (width - 312) / 2);
        x = left;
        button(4, 44, "gothic", () -> !style.mincho(), () -> restyle(s -> s.withMincho(false)));
        button(4, 32, "mincho", () -> style.mincho(), () -> restyle(s -> s.withMincho(true)));
        x += 4;
        symbol(4, 14, "-", () -> resizeText(-1)).tip("framedsign.size.tip");
        sizeBox = new EditBox(font, x + 1, 4, 24, 16, Component.translatable("framedsign.size.tip"));
        sizeBox.setMaxLength(2);
        sizeBox.setFilter(s -> s.chars().allMatch(c -> c >= '0' && c <= '9'));
        sizeBox.setTooltip(Tooltip.create(Component.translatable("framedsign.size.tip")));
        sizeBox.setResponder(s -> {
            if (!syncing && !s.isEmpty() && Integer.parseInt(s) >= Cell.MIN_SIZE) {
                int size = Integer.parseInt(s);
                restyle(st -> st.withSize(size));
            }
        });
        addRenderableWidget(sizeBox);
        x += 26;
        symbol(4, 14, "+", () -> resizeText(1)).tip("framedsign.size.tip");
        x += 4;
        button(4, 30, "bold", () -> style.bold(), this::toggleBold).tip("framedsign.bold.tip");
        x += 4;
        button(4, 18, "left", () -> style.align() == Cell.LEFT, () -> align(Cell.LEFT)).tip("framedsign.align.tip");
        button(4, 18, "center", () -> style.align() == Cell.CENTER, () -> align(Cell.CENTER)).tip("framedsign.align.tip");
        button(4, 18, "right", () -> style.align() == Cell.RIGHT, () -> align(Cell.RIGHT)).tip("framedsign.align.tip");
        x += 4;
        button(4, 60, "item", () -> false, this::openPicker).tip("framedsign.item.tip");

        x = left;
        for (int i = 0; i < 2; i++) {
            boolean w = i == 0;
            x += 26;
            symbol(23, 14, "-", () -> resizeSign(w ? -1 : 0, w ? 0 : -1));
            x += 14;
            symbol(23, 14, "+", () -> resizeSign(w ? 1 : 0, w ? 0 : 1));
            x += 4;
        }
        x += 4;
        button(23, 18, "top", () -> doc.valign() == SignDoc.TOP, () -> change(doc.withValign(SignDoc.TOP))).tip("framedsign.valign.tip");
        button(23, 18, "middle", () -> doc.valign() == SignDoc.MIDDLE, () -> change(doc.withValign(SignDoc.MIDDLE))).tip("framedsign.valign.tip");
        button(23, 18, "bottom", () -> doc.valign() == SignDoc.BOTTOM, () -> change(doc.withValign(SignDoc.BOTTOM))).tip("framedsign.valign.tip");
        x += 4;
        symbol(23, 14, "<", () -> frame(-1));
        x += 80;
        symbol(23, 14, ">", () -> frame(1));

        x = left;
        button(42, 32, "color.text", () -> !colorCanvas, () -> colorCanvas = false);
        button(42, 46, "color.canvas", () -> colorCanvas, () -> colorCanvas = true);
        x += 4;
        colorBox = new EditBox(font, x + 16 * 11 + 3, 42, 52, 16, Component.translatable("framedsign.color.tip"));
        colorBox.setMaxLength(7);
        colorBox.setTooltip(Tooltip.create(Component.translatable("framedsign.color.tip")));
        colorBox.setResponder(s -> {
            if (!syncing && s.matches("#?[0-9a-fA-F]{6}")) {
                color(Integer.parseInt(s.replace("#", ""), 16));
            }
        });
        addRenderableWidget(colorBox);

        x = width - 4 - 104;
        button(height - 20, 50, "cancel", () -> false, () -> minecraft.setScreen(null));
        x += 4;
        button(height - 20, 50, "done", () -> true, this::onClose);
    }

    private int swatchLeft() {
        return Math.max(4, (width - 312) / 2) + 82;
    }

    private static int swatch(int i) {
        return DyeColor.byId(i).getTextureDiffuseColor() & 0xFFFFFF;
    }

    // ---- 編集 ----

    private int from() {
        return Math.min(cursor, anchor);
    }

    private int to() {
        return Math.max(cursor, anchor);
    }

    private void change(SignDoc next) {
        if (next.equals(doc)) {
            return;
        }
        undo.push(new Snapshot(doc, cursor, anchor));
        if (undo.size() > UNDO_LIMIT) {
            undo.removeLast();
        }
        redo.clear();
        doc = next;
        invalidate();
    }

    private void invalidate() {
        if (texture != null) {
            texture.release();
            texture = null;
        }
        caretSince = Util.getMillis();
    }

    private void restore(Deque<Snapshot> source, Deque<Snapshot> other) {
        if (!source.isEmpty()) {
            other.push(new Snapshot(doc, cursor, anchor));
            Snapshot s = source.pop();
            doc = s.doc;
            cursor = s.cursor;
            anchor = s.anchor;
            invalidate();
            pickStyle();
        }
    }

    private void replaceSelection(List<Cell> insert) {
        List<Cell> cells = new ArrayList<>(doc.cells());
        int from = from();
        cells.subList(from, to()).clear();
        List<Cell> fitting = insert.subList(0, Math.min(insert.size(), SignDoc.MAX_CELLS - cells.size()));
        cells.addAll(from, fitting);
        change(doc.withCells(cells));
        cursor = anchor = from + fitting.size();
    }

    private void restyle(UnaryOperator<Cell.Style> f) {
        restyle(from(), to(), f);
    }

    private void restyle(int from, int to, UnaryOperator<Cell.Style> f) {
        List<Cell> cells = new ArrayList<>(doc.cells());
        for (int i = from; i < Math.min(to, cells.size()); i++) {
            cells.set(i, cells.get(i).withStyle(f.apply(cells.get(i).style())));
        }
        style = f.apply(style);
        change(doc.withCells(cells));
        // 文字が無い所でも、カーソルの位置と大きさに反映する
        invalidate();
    }

    private void align(int align) {
        int from = from();
        int to = to();
        if (from == to) {
            // 選択していなければ、カーソルのある行全体（改行まで）を寄せる
            List<Cell> cells = doc.cells();
            while (from > 0 && !cells.get(from - 1).isNewline()) {
                from--;
            }
            while (to < cells.size() && !cells.get(to).isNewline()) {
                to++;
            }
            to++;
        }
        restyle(from, to, s -> s.withAlign(align));
    }

    private void toggleBold() {
        boolean bold = !style.bold();
        restyle(s -> s.withBold(bold));
    }

    private void resizeText(int delta) {
        restyle(s -> s.withSize(s.size() + delta));
    }

    private void resizeSign(int dw, int dh) {
        change(doc.withSize(doc.width() + dw, doc.height() + dh));
    }

    private void frame(int delta) {
        FrameStyle[] all = FrameStyle.values();
        change(doc.withFrame(all[Math.floorMod(doc.frame().ordinal() + delta, all.length)]));
    }

    private void color(int rgb) {
        if (colorCanvas) {
            change(doc.withCanvas(rgb));
        } else {
            restyle(s -> s.withColor(rgb));
        }
    }

    private void openPicker() {
        minecraft.setScreen(new ItemPickerScreen(this, id -> replaceSelection(List.of(Cell.item(id, style)))));
    }

    /** カーソルを動かしたら、直前の文字の書式を引き継ぐ。 */
    private void moveTo(int index, boolean select) {
        cursor = Math.clamp(index, 0, doc.cells().size());
        if (!select) {
            anchor = cursor;
        }
        caretSince = Util.getMillis();
        pickStyle();
    }

    private void pickStyle() {
        List<Cell> cells = doc.cells();
        if (cells.isEmpty()) {
            return;
        }
        int i = from() != to() ? from() : cursor - 1;
        if (i < 0 || from() == to() && cells.get(i).isNewline() && cursor < cells.size()) {
            i = Math.min(i + 1, cells.size() - 1);
        }
        style = cells.get(i).style();
        if (cursor == cells.size()) {
            invalidate();
        }
    }

    private void moveRow(int delta, boolean select) {
        SignLayout layout = texture().layout;
        SignLayout.Place p = layout.places.get(cursor);
        int row = p.row() + delta;
        if (row < 0) {
            moveTo(0, select);
        } else if (row >= layout.rows.size()) {
            moveTo(doc.cells().size(), select);
        } else {
            moveTo(layout.indexAt(p.x(), layout.rows.get(row).y() + 0.01F), select);
        }
    }

    private void copy() {
        if (from() != to()) {
            clipboard = List.copyOf(doc.cells().subList(from(), to()));
            StringBuilder sb = new StringBuilder();
            clipboard.forEach(c -> sb.append(c.plain()));
            clipboardText = sb.toString();
            minecraft.keyboardHandler.setClipboard(clipboardText);
        }
    }

    private void paste() {
        String text = minecraft.keyboardHandler.getClipboard().replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        if (!clipboard.isEmpty() && text.equals(clipboardText)) {
            replaceSelection(clipboard);
        } else {
            replaceSelection(text.codePoints().filter(SignDoc::allowed).mapToObj(cp -> Cell.text(cp, style)).toList());
        }
    }

    // ---- 入力 ----

    private boolean typingInBox() {
        return getFocused() instanceof EditBox;
    }

    private int highSurrogate;

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (typingInBox()) {
            return super.charTyped(c, modifiers);
        }
        if (Character.isHighSurrogate(c)) {
            highSurrogate = c;
            return true;
        }
        int cp = Character.isLowSurrogate(c) && highSurrogate != 0 ? Character.toCodePoint((char) highSurrogate, c) : c;
        highSurrogate = 0;
        if (SignDoc.allowed(cp)) {
            replaceSelection(List.of(Cell.text(cp, style)));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            return super.keyPressed(key, scan, modifiers);
        }
        if (typingInBox()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        boolean shift = hasShiftDown();
        if (isSelectAll(key)) {
            anchor = 0;
            moveTo(doc.cells().size(), true);
        } else if (isCopy(key)) {
            copy();
        } else if (isCut(key)) {
            copy();
            replaceSelection(List.of());
        } else if (isPaste(key)) {
            paste();
        } else if (hasControlDown()) {
            switch (key) {
                case GLFW.GLFW_KEY_Z -> restore(shift ? redo : undo, shift ? undo : redo);
                case GLFW.GLFW_KEY_Y -> restore(redo, undo);
                case GLFW.GLFW_KEY_B -> toggleBold();
                case GLFW.GLFW_KEY_E -> openPicker();
                case GLFW.GLFW_KEY_HOME -> moveTo(0, shift);
                case GLFW.GLFW_KEY_END -> moveTo(doc.cells().size(), shift);
                default -> {
                    return false;
                }
            }
        } else {
            switch (key) {
                case GLFW.GLFW_KEY_LEFT -> moveTo(!shift && from() != to() ? from() : cursor - 1, shift);
                case GLFW.GLFW_KEY_RIGHT -> moveTo(!shift && from() != to() ? to() : cursor + 1, shift);
                case GLFW.GLFW_KEY_UP -> moveRow(-1, shift);
                case GLFW.GLFW_KEY_DOWN -> moveRow(1, shift);
                case GLFW.GLFW_KEY_HOME -> moveTo(row().start(), shift);
                case GLFW.GLFW_KEY_END -> moveTo(row().end() - 1, shift);
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> replaceSelection(List.of(Cell.newline(style)));
                case GLFW.GLFW_KEY_BACKSPACE -> delete(-1);
                case GLFW.GLFW_KEY_DELETE -> delete(1);
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    private SignLayout.Row row() {
        SignLayout layout = texture().layout;
        return layout.rows.get(layout.places.get(cursor).row());
    }

    private void delete(int direction) {
        if (from() == to()) {
            int target = cursor + direction;
            if (target < 0 || target > doc.cells().size()) {
                return;
            }
            anchor = target;
        }
        replaceSelection(List.of());
    }

    private int indexAt(double mouseX, double mouseY) {
        return texture().layout.indexAt((float) (mouseX - originX) / scale, (float) (mouseY - originY) / scale);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int swatch = Math.floorDiv((int) mouseX - swatchLeft(), 11);
        if (mouseY >= 44 && mouseY < 56 && swatch >= 0 && swatch < 16) {
            setFocused(null);
            color(swatch(swatch));
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            // ボタンを押したあとも、そのまま文字を打てるようにする
            if (!typingInBox()) {
                setFocused(null);
            }
            return true;
        }
        setFocused(null);
        if (button == 0 && mouseY >= TOP && mouseY < height - 22) {
            moveTo(indexAt(mouseX, mouseY), hasShiftDown());
            dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (dragging) {
            int index = indexAt(mouseX, mouseY);
            if (index != cursor) {
                moveTo(index, true);
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    // ---- 描画 ----

    private SignTexture texture() {
        if (texture == null) {
            Cell.Style tail = cursor == doc.cells().size() || doc.cells().isEmpty() ? style : doc.cells().getLast().style();
            texture = new SignTexture(doc, tail);
        }
        return texture;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        syncBoxes();
        super.render(g, mouseX, mouseY, partialTick);
        labels(g);
        preview(g);
    }

    private void syncBoxes() {
        syncing = true;
        String size = String.valueOf(style.size());
        if (!sizeBox.isFocused() && !sizeBox.getValue().equals(size)) {
            sizeBox.setValue(size);
        }
        String color = String.format(Locale.ROOT, "#%06X", colorCanvas ? doc.canvas() : style.color());
        if (!colorBox.isFocused() && !colorBox.getValue().equals(color)) {
            colorBox.setValue(color);
        }
        syncing = false;
    }

    private void labels(GuiGraphics g) {
        int left = Math.max(4, (width - 312) / 2);
        for (int i = 0; i < 2; i++) {
            int at = left + i * 72;
            g.drawString(font, Component.translatable(i == 0 ? "framedsign.width" : "framedsign.height"), at + 2, 27, 0xE0E0E0);
            g.drawCenteredString(font, String.valueOf(i == 0 ? doc.width() : doc.height()), at + 47, 27, 0xFFFFFF);
        }
        g.drawCenteredString(font, Component.translatable("framedsign.frame", Component.translatable(doc.frame().key())), left + 260, 27, 0xFFFFFF);
        int current = colorCanvas ? doc.canvas() : style.color();
        for (int i = 0; i < 16; i++) {
            int at = swatchLeft() + i * 11;
            g.fill(at, 44, at + 10, 56, current == swatch(i) ? 0xFFFFFFFF : 0xFF000000);
            g.fill(at + 1, 45, at + 9, 55, 0xFF000000 | swatch(i));
        }
        boolean over = texture().layout.overflows();
        String key = over ? "framedsign.overflow" : "framedsign.help";
        g.drawString(font, font.plainSubstrByWidth(Component.translatable(key).getString(), width - 118), 4, height - 16, over ? 0xFF7070 : 0xB0B0B0);
    }

    private void preview(GuiGraphics g) {
        SignTexture t = texture();
        int w = doc.width() * 16;
        int h = doc.height() * 16;
        scale = Math.min((width - 16F) / w, (height - 24F - TOP) / h);
        float px = (width - w * scale) / 2;
        float py = TOP + (height - 24 - TOP - h * scale) / 2;
        float border = doc.frame() == FrameStyle.NONE ? 0 : SignLayout.BORDER;
        originX = px + (border + SignLayout.PADDING) * scale;
        originY = py + (border + SignLayout.PADDING) * scale;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(px, py, 0);
        pose.scale(scale, scale, 1);
        if (border > 0) {
            ResourceLocation wood = ResourceLocation.withDefaultNamespace("textures/block/" + doc.frame().texture + ".png");
            for (int i = 0; i < doc.width(); i++) {
                g.blit(wood, i * 16, 0, 0, 0, 16, 1, 16, 16);
                g.blit(wood, i * 16, h - 1, 0, 0, 16, 1, 16, 16);
            }
            for (int i = 0; i < doc.height(); i++) {
                g.blit(wood, 0, i * 16, 0, 0, 1, 16, 16, 16);
                g.blit(wood, w - 1, i * 16, 0, 0, 1, 16, 16, 16);
            }
        }
        int b = (int) border;
        g.blit(t.location, b, b, 0, 0, w - b * 2, h - b * 2, w - b * 2, h - b * 2);
        pose.popPose();

        SignLayout layout = t.layout;
        pose.pushPose();
        pose.translate(originX, originY, 0);
        pose.scale(scale, scale, 1);
        for (int i = 0; i < doc.cells().size(); i++) {
            Cell cell = doc.cells().get(i);
            SignLayout.Place p = layout.places.get(i);
            if (cell.item() != null && layout.inside(p)) {
                pose.pushPose();
                pose.translate(p.x(), p.y(), 0);
                pose.scale(p.size() / 16, p.size() / 16, 1);
                g.renderFakeItem(SignRenderer.stack(cell), 0, 0);
                pose.popPose();
            }
        }
        pose.popPose();

        pose.pushPose();
        pose.translate(0, 0, 300);
        g.enableScissor((int) px, (int) py, (int) Math.ceil(px + w * scale), (int) Math.ceil(py + h * scale));
        for (int i = from(); i < to(); i++) {
            SignLayout.Place p = layout.places.get(i);
            SignLayout.Row row = layout.rows.get(p.row());
            int x0 = Math.round(originX + p.x() * scale);
            int x1 = Math.max(x0 + 2, Math.round(originX + (p.x() + p.width()) * scale));
            g.fill(x0, Math.round(originY + row.y() * scale), x1, Math.round(originY + (row.y() + row.height()) * scale), 0x603D8EF0);
        }
        if (!typingInBox() && (Util.getMillis() - caretSince) / 500 % 2 == 0) {
            SignLayout.Place p = layout.places.get(cursor);
            // 改行の手前では、改行ではなく今の書式の大きさでカーソルを見せる
            int size = style.size();
            float baseline = p.baseline();
            int cx = Math.round(originX + p.x() * scale);
            int y0 = Math.round(originY + (baseline - size * 0.88F) * scale);
            int y1 = Math.round(originY + (baseline + size * 0.12F) * scale);
            g.fill(cx - 1, y0, cx + 1, y1, 0xFFFFFFFF);
            g.fill(cx, y0, cx + 1, y1, 0xFF2060E0);
        }
        g.disableScissor();
        pose.popPose();
    }

    @Override
    public void tick() {
        if (sign.isRemoved()) {
            minecraft.setScreen(null);
        }
    }

    /** Esc でも「完了」でも保存する。書いたものを失わないため、捨てるのは「やめる」だけ。 */
    @Override
    public void onClose() {
        if (!doc.equals(sign.doc())) {
            PacketDistributor.sendToServer(Net.Save.of(sign, doc));
        }
        minecraft.setScreen(null);
    }

    @Override
    public void removed() {
        if (texture != null) {
            texture.release();
            texture = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
