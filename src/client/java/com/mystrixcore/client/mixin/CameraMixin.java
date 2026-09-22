package com.mystrixcore.client.mixin;

import com.mystrixcore.client.cinematic.CinematicController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "setup", at = @At("TAIL"))
    private void mystrixcore$applyCinematicCamera(BlockGetter level, Entity focusedEntity, boolean thirdPerson, boolean inverseView, float partialTick, CallbackInfo ci) {
        CinematicController.CameraSample sample = CinematicController.sampleNow();
        if (sample == null) return;
        setPosition(sample.getX(), sample.getY(), sample.getZ());
        setRotation(sample.getYaw(), sample.getPitch());
    }
}
