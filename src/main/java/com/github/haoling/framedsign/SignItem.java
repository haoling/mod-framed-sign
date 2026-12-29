package com.github.haoling.framedsign;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

public final class SignItem extends Item {
    public SignItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(SignDoc doc) {
        ItemStack stack = new ItemStack(FramedSign.ITEM.get());
        if (!doc.equals(SignDoc.EMPTY)) {
            stack.set(FramedSign.CONTENT.get(), CustomData.of(doc.save()));
        }
        return stack;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Direction face = context.getClickedFace();
        BlockPos pos = context.getClickedPos().relative(face);
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        if (face.getAxis().isVertical() || player != null && !player.mayUseItemAt(pos, face, stack)) {
            return InteractionResult.FAIL;
        }
        Level level = context.getLevel();
        CustomData content = stack.get(FramedSign.CONTENT.get());
        SignDoc doc = content == null ? SignDoc.EMPTY : SignDoc.load(content.copyTag());
        SignEntity sign = new SignEntity(level, pos, face, doc);
        if (!sign.fit(doc)) {
            if (level.isClientSide && player != null) {
                player.displayClientMessage(Component.translatable("framedsign.no_room", doc.width(), doc.height()), true);
            }
            return InteractionResult.CONSUME;
        }
        if (!level.isClientSide) {
            sign.playPlacementSound();
            level.gameEvent(player, GameEvent.ENTITY_PLACE, sign.position());
            level.addFreshEntity(sign);
            // バニラの看板と同じく、置いたらすぐ書ける
            if (content == null && player instanceof ServerPlayer sp) {
                PacketDistributor.sendToPlayer(sp, new Net.OpenEditor(sign.getId()));
            }
        }
        stack.shrink(1);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        CustomData content = stack.get(FramedSign.CONTENT.get());
        if (content == null) {
            return;
        }
        SignDoc doc = SignDoc.load(content.copyTag());
        lines.add(Component.translatable("framedsign.tooltip.size", doc.width(), doc.height()).withStyle(ChatFormatting.GRAY));
        String text = doc.plainText().replace('\n', ' ').strip();
        if (!text.isEmpty()) {
            int length = text.codePointCount(0, text.length());
            String head = length > 24 ? text.substring(0, text.offsetByCodePoints(0, 24)) + "…" : text;
            lines.add(Component.literal(head).withStyle(ChatFormatting.WHITE));
        }
    }
}
