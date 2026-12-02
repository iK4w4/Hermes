package com.ik4w4.hermes.mixin;

import com.ik4w4.hermes.HermesMod;
import com.ik4w4.hermes.HermesTrackSamplerAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.world.clock.ClockInstance;
import net.minecraft.world.timeline.AttributeTrackSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The time offset point: add the visual offset to the tick a timeline
 * track is sampled at, but only for samplers tagged visual by
 * {@link AttributeTrackMixin}. Gameplay tracks sample the real tick,
 * untouched. {@code getOverworldClockTime()} is never modified, so the
 * clock item and F3 keep real time.
 *
 * <p>Render-thread guard: in singleplayer the integrated server runs in
 * the same process and samples the same timeline layers (its
 * {@code skyDarken} feeds gameplay such as phantom spawning). The offset
 * therefore applies only on the render thread, where all game-side
 * sampling runs; any other thread always samples the real tick.
 *
 * <p>{@code @WrapOperation}, not {@code @Redirect} — wraps chain with
 * other mods instead of hard-conflicting. The wrap only ever ADDS the
 * offset to the original call's result for a visual sampler on the
 * render thread; every other path returns the original value unchanged.
 */
@Mixin(AttributeTrackSampler.class)
public abstract class AttributeTrackSamplerMixin implements HermesTrackSamplerAccess {
	@Unique
	private boolean hermes$visual;

	@Override
	public void hermes$setVisual(boolean visual) {
		this.hermes$visual = visual;
	}

	@WrapOperation(method = "applyTimeBased",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/clock/ClockInstance;totalTicks()J"))
	private long hermes$offsetTicks(ClockInstance instance, Operation<Long> original) {
		long ticks = original.call(instance);
		if (this.hermes$visual && RenderSystem.isOnRenderThread()) {
			return ticks + HermesMod.CLOCK.offsetTicks();
		}
		return ticks;
	}
}
