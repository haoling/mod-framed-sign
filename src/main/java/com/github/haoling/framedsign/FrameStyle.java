package com.github.haoling.framedsign;

/** 額縁の素材。texture はバニラの block テクスチャ名。順番は保存形式には影響しない（名前で保存する）。 */
public enum FrameStyle {
    OAK("oak_planks"),
    SPRUCE("spruce_planks"),
    BIRCH("birch_planks"),
    JUNGLE("jungle_planks"),
    ACACIA("acacia_planks"),
    DARK_OAK("dark_oak_planks"),
    MANGROVE("mangrove_planks"),
    CHERRY("cherry_planks"),
    CRIMSON("crimson_planks"),
    WARPED("warped_planks"),
    IRON("iron_block"),
    GOLD("gold_block"),
    WHITE("white_concrete"),
    BLACK("black_concrete"),
    NONE(null);

    public final String texture;

    FrameStyle(String texture) {
        this.texture = texture;
    }

    public String key() {
        return "framedsign.frame." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public static FrameStyle byName(String name) {
        for (FrameStyle f : values()) {
            if (f.name().equalsIgnoreCase(name)) {
                return f;
            }
        }
        return BIRCH;
    }
}
