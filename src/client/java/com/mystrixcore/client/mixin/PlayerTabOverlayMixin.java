package com.mystrixcore.client.mixin;

import com.mystrixcore.client.api.ClientCoreState;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Inject(method = "getPlayerInfos", at = @At("RETURN"), cancellable = true, require = 0)
    private void mystrixcore$filterVanished(CallbackInfoReturnable<List<PlayerInfo>> cir) {
        List<PlayerInfo> filtered = new ArrayList<>(cir.getReturnValue());
        filtered.removeIf(info -> ClientCoreState.isVanished(info.getProfile().getId()));
        cir.setReturnValue(filtered);
    }
}
