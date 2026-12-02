package com.ik4w4.hermes.mixin;

import com.ik4w4.hermes.HermesMod;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Per-frame pump: the visual clock advances on real frame time, not ticks. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "renderFrame", at = @At("TAIL"))
	private void hermes$onFrame(boolean tick, CallbackInfo ci) {
		HermesMod.onFrame();
	}

	/**
	 * Pick-block deferral: a middle press might be a wheel hold, so the
	 * pick is held back until the press proves to be a tap. HermesMod
	 * fires it on release (same vanilla method, via MinecraftAccessor)
	 * or drops it when the wheel opens. Game-side input handling only —
	 * nothing is sent anywhere either way.
	 *
	 * <p>require = 0: this is the one auxiliary hook. If another mod
	 * ever reshapes this method, the deferral quietly turns off
	 * (picks fire on press again, the wheel still works) instead of
	 * failing the whole game at startup.
	 */
	@Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true, require = 0)
	private void hermes$deferPick(CallbackInfo ci) {
		if (HermesMod.deferPickIfNeeded()) {
			ci.cancel();
		}
	}
}
