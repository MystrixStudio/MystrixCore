package com.mystrixcore.client.mixin;

import com.mystrixcore.client.control.MinecraftControlPolicyClient;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Shadow private int clickCount;

    @Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true, require = 0)
    private void mystrixcore$blockVanillaClick(CallbackInfoReturnable<Boolean> cir) {
        KeyMapping self = (KeyMapping) (Object) this;
        if (MinecraftControlPolicyClient.isKeyMappingBlocked(self)) {
            this.clickCount = 0;
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isDown", at = @At("HEAD"), cancellable = true, require = 0)
    private void mystrixcore$blockVanillaHeldState(CallbackInfoReturnable<Boolean> cir) {
        KeyMapping self = (KeyMapping) (Object) this;
        if (MinecraftControlPolicyClient.isKeyMappingBlocked(self)) {
            cir.setReturnValue(false);
        }
    }
}
