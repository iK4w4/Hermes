package com.ik4w4.hermes.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Access to vanilla pick block, so a deferred pick (see HermesMod)
 * can be fired on release exactly as vanilla would have fired it on
 * press — same method, same targeting, same creative/survival rules.
 */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
	@Invoker("pickBlockOrEntity")
	void hermes$pickBlockOrEntity();
}
