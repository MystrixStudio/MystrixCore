package com.mystrixcore.client.mixin;

import com.mystrixcore.client.control.MinecraftControlPolicyClient;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true, require = 0)
    private void mystrixcore$globalVanillaKeyPolicy(
            long windowPointer,
            int key,
            int scanCode,
            int action,
            int modifiers,
            CallbackInfo ci
    ) {
        if (MinecraftControlPolicyClient.shouldBlockRawKey(key, action)) {
            ci.cancel();
        }
    }
}
