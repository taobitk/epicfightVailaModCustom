package com.taobitk.bountifuldebug.mixin;

import io.ejekta.kambrik.bridge.KambrikSharedApiForge;
import io.ejekta.kambrik.message.INetworkLink;
import io.ejekta.kambrik.message.ServerMsg;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.simple.SimpleChannel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(value = KambrikSharedApiForge.class, remap = false)
public abstract class KambrikNullFixMixin {

    @Shadow
    private Map<INetworkLink<?>, SimpleChannel> channelMap;

    @Shadow
    public abstract SimpleChannel createDummyChannel(ResourceLocation id);

    @Inject(method = "sendMsgToServer", at = @At("HEAD"), cancellable = true)
    private <M extends ServerMsg> void onSendMsgToServer(INetworkLink<M> link, M msg, ResourceLocation id, CallbackInfo ci) {
        SimpleChannel channel = channelMap != null ? channelMap.get(link) : null;
        if (channel == null) {
            System.out.println("[BountifulDebugger] Missing channel for link " + link + " (id=" + id + "). Creating fallback channel!");
            try {
                channel = createDummyChannel(id);
                if (channelMap != null) {
                    channelMap.put(link, channel);
                }
            } catch (Exception e) {
                System.out.println("[BountifulDebugger] Could not create fallback channel: " + e.getMessage());
            }
        }
        if (channel != null) {
            try {
                channel.sendToServer(msg);
            } catch (Exception e) {
                System.out.println("[BountifulDebugger] Error sending msg to server: " + e.getMessage());
            }
        }
        ci.cancel();
    }
}
