package com.github.haoling.framedsign;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

public final class Net {
    /** サーバー行きのパケットの上限は 32767 バイト。 */
    private static final int MAX_BYTES = 30000;

    private Net() {
    }

    /** 編集画面を開かせる。 */
    public record OpenEditor(int entity) implements CustomPacketPayload {
        public static final Type<OpenEditor> TYPE = new Type<>(FramedSign.id("open_editor"));
        public static final StreamCodec<ByteBuf, OpenEditor> CODEC = ByteBufCodecs.VAR_INT.map(OpenEditor::new, OpenEditor::entity);

        @Override
        public Type<OpenEditor> type() {
            return TYPE;
        }
    }

    /** 編集した中身を保存する。data は gzip した NBT。 */
    public record Save(int entity, byte[] data) implements CustomPacketPayload {
        public static final Type<Save> TYPE = new Type<>(FramedSign.id("save"));
        public static final StreamCodec<ByteBuf, Save> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Save::entity, ByteBufCodecs.byteArray(MAX_BYTES), Save::data, Save::new);

        public static Save of(SignEntity sign, SignDoc doc) {
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                NbtIo.writeCompressed(doc.save(), out);
                return new Save(sign.getId(), out.toByteArray());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public Type<Save> type() {
            return TYPE;
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(OpenEditor.TYPE, OpenEditor.CODEC, (p, context) -> {
            if (context.player().level().getEntity(p.entity) instanceof SignEntity sign) {
                com.github.haoling.framedsign.client.SignClient.openEditor(sign);
            }
        });
        registrar.playToServer(Save.TYPE, Save.CODEC, Net::save);
    }

    private static void save(Save p, IPayloadContext context) {
        Player player = context.player();
        if (!(player.level().getEntity(p.entity) instanceof SignEntity sign) || !player.mayBuild()
                || !player.level().mayInteract(player, sign.getPos())
                || !player.canInteractWithEntity(sign.getBoundingBox(), 4)) {
            return;
        }
        CompoundTag tag;
        try {
            tag = NbtIo.readCompressed(new ByteArrayInputStream(p.data), NbtAccounter.create(1 << 20));
        } catch (IOException | RuntimeException e) {
            return;
        }
        SignDoc doc = SignDoc.load(tag);
        if (!sign.edit(doc)) {
            player.displayClientMessage(Component.translatable("framedsign.no_room", doc.width(), doc.height()), true);
        }
    }
}
