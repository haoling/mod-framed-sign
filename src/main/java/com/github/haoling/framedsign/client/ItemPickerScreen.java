package com.github.haoling.framedsign.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** 名前で絞り込んで、一覧からアイテムを選ぶ。 */
final class ItemPickerScreen extends Screen {
    private static final int CELL = 20;
    private static String lastQuery = "";

    private record Entry(ResourceLocation id, ItemStack stack, String name) {
    }

    private final Screen parent;
    private final Consumer<ResourceLocation> onPick;
    private final List<Entry> all = new ArrayList<>();
    private List<Entry> shown = List.of();
    private EditBox search;
    private int left;
    private int top;
    private int columns;
    private int rows;
    private int scroll;
    private int selected;

    ItemPickerScreen(Screen parent, Consumer<ResourceLocation> onPick) {
        super(Component.translatable("framedsign.item.title"));
        this.parent = parent;
        this.onPick = onPick;
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) {
                ItemStack stack = new ItemStack(item);
                all.add(new Entry(BuiltInRegistries.ITEM.getKey(item), stack, normalize(stack.getHoverName().getString())));
            }
        }
    }

    /** 全角と半角、大文字と小文字、カタカナとひらがなを区別しない。 */
    static String normalize(String s) {
        StringBuilder sb = new StringBuilder(Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT));
        for (int i = 0; i < sb.length(); i++) {
            char c = sb.charAt(i);
            if (c >= 'ァ' && c <= 'ヶ') {
                sb.setCharAt(i, (char) (c - 'ァ' + 'ぁ'));
            }
        }
        return sb.toString();
    }

    @Override
    protected void init() {
        columns = Math.min(16, (width - 40) / CELL);
        rows = Math.max(2, (height - 80) / CELL);
        left = (width - columns * CELL) / 2;
        top = 46;
        search = new EditBox(font, left, 22, columns * CELL, 18, Component.translatable("framedsign.item.hint"));
        search.setHint(Component.translatable("framedsign.item.hint"));
        search.setMaxLength(100);
        search.setValue(lastQuery);
        search.setHighlightPos(0);
        search.setResponder(q -> filter());
        addRenderableWidget(search);
        setInitialFocus(search);
        filter();
    }

    private void filter() {
        lastQuery = search.getValue();
        String[] words = normalize(lastQuery).strip().split("\\s+");
        List<Entry> found = new ArrayList<>();
        for (Entry e : all) {
            boolean ok = true;
            for (String w : words) {
                ok &= e.name.contains(w) || e.id.toString().contains(w);
            }
            if (ok) {
                found.add(e);
            }
        }
        if (!words[0].isEmpty()) {
            found.sort(Comparator.comparing((Entry e) -> !e.name.startsWith(words[0])).thenComparing(e -> !e.name.contains(words[0]))
                    .thenComparing(e -> e.name.length()));
        }
        shown = found;
        scroll = 0;
        selected = 0;
    }

    private int maxScroll() {
        return Math.max(0, (shown.size() + columns - 1) / columns - rows);
    }

    private int indexAt(double x, double y) {
        int col = Math.floorDiv((int) x - left, CELL);
        int row = Math.floorDiv((int) y - top, CELL);
        int i = (row + scroll) * columns + col;
        return col >= 0 && col < columns && row >= 0 && row < rows && i < shown.size() ? i : -1;
    }

    private void pick(int i) {
        if (i >= 0 && i < shown.size()) {
            onPick.accept(shown.get(i).id);
            if (!hasShiftDown()) {
                onClose();
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        g.fill(left - 2, top - 2, left + columns * CELL + 2, top + rows * CELL + 2, 0xC0101010);
        int hover = indexAt(mouseX, mouseY);
        for (int i = scroll * columns; i < Math.min(shown.size(), (scroll + rows) * columns); i++) {
            int x = left + i % columns * CELL;
            int y = top + (i / columns - scroll) * CELL;
            if (i == hover || i == selected) {
                g.fill(x, y, x + CELL, y + CELL, i == hover ? 0x80FFFFFF : 0x803D8EF0);
            }
            g.renderFakeItem(shown.get(i).stack, x + 2, y + 2);
        }
        int max = maxScroll();
        if (max > 0) {
            int track = rows * CELL;
            int bar = Math.max(8, track * rows / (max + rows));
            int y = top + (track - bar) * scroll / max;
            g.fill(left + columns * CELL + 3, y, left + columns * CELL + 6, y + bar, 0xFFA0A0A0);
        }
        Component footer = shown.isEmpty() ? Component.translatable("framedsign.item.none")
                : hover < 0 && !lastQuery.isBlank() ? Component.translatable("framedsign.item.enter", shown.get(selected).stack.getHoverName())
                : Component.translatable("framedsign.item.help");
        g.drawCenteredString(font, footer, width / 2, top + rows * CELL + 8, 0xC0C0C0);
        if (hover >= 0) {
            Entry e = shown.get(hover);
            g.renderComponentTooltip(font, List.of(e.stack.getHoverName(), Component.literal(e.id.toString()).withStyle(net.minecraft.ChatFormatting.DARK_GRAY)), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int i = indexAt(x, y);
        if (button == 0 && i >= 0) {
            pick(i);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scroll = Math.clamp(scroll - (int) Math.signum(dy) * 2, 0, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        int move = switch (key) {
            case GLFW.GLFW_KEY_UP -> -columns;
            case GLFW.GLFW_KEY_DOWN -> columns;
            case GLFW.GLFW_KEY_PAGE_UP -> -columns * rows;
            case GLFW.GLFW_KEY_PAGE_DOWN -> columns * rows;
            case GLFW.GLFW_KEY_TAB -> hasShiftDown() ? -1 : 1;
            default -> 0;
        };
        if (move != 0) {
            if (!shown.isEmpty()) {
                selected = Math.clamp(selected + move, 0, shown.size() - 1);
                scroll = Math.clamp(scroll, Math.max(0, selected / columns - rows + 1), selected / columns);
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            pick(selected);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
