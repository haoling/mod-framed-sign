package com.github.haoling.framedsign.client;

import com.github.haoling.framedsign.FramedSign;
import com.github.haoling.framedsign.SignEntity;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid = FramedSign.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SignClient {
    private static int ticks;

    private SignClient() {
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FramedSign.ENTITY.get(), SignRenderer::new);
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> SignTextures.newFrame());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            if (++ticks % 100 == 0) {
                SignTextures.evict();
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> SignTextures.clear());
    }

    public static void openEditor(SignEntity sign) {
        Minecraft.getInstance().setScreen(new EditorScreen(sign));
    }
}
