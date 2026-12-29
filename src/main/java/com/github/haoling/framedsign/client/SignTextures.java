package com.github.haoling.framedsign.client;

import com.github.haoling.framedsign.Cell;
import com.github.haoling.framedsign.SignDoc;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;

/** ワールドにある看板の画像。しばらく見えなかったものは捨てる。 */
final class SignTextures {
    private static final long KEEP_NANOS = 30_000_000_000L;
    /** 1 フレームで画像作りに使う時間の目安。超えた分は次のフレームへ回す。 */
    private static final long BUDGET_NANOS = 6_000_000L;
    private static final Map<SignDoc, SignTexture> CACHE = new IdentityHashMap<>();
    private static long spent;

    private SignTextures() {
    }

    static void newFrame() {
        spent = 0;
    }

    @Nullable
    static SignTexture get(SignDoc doc) {
        SignTexture texture = CACHE.get(doc);
        long now = System.nanoTime();
        if (texture == null) {
            if (spent > BUDGET_NANOS) {
                return null;
            }
            texture = new SignTexture(doc, doc.cells().isEmpty() ? Cell.Style.DEFAULT : doc.cells().getLast().style());
            CACHE.put(doc, texture);
            spent += System.nanoTime() - now;
        }
        texture.lastUsed = now;
        return texture;
    }

    static void evict() {
        long now = System.nanoTime();
        CACHE.values().removeIf(t -> {
            if (now - t.lastUsed < KEEP_NANOS) {
                return false;
            }
            t.release();
            return true;
        });
    }

    static void clear() {
        CACHE.values().forEach(SignTexture::release);
        CACHE.clear();
    }
}
