package com.ik4w4.hermes.mixin;

import com.ik4w4.hermes.HermesTrackSamplerAccess;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.timeline.AttributeTrack;
import net.minecraft.world.timeline.AttributeTrackSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Tags each timeline sampler at bake time with whether its attribute is
 * visual. The sampler itself does not retain its attribute, so the tag has
 * to be set here, where the attribute is known.
 */
@Mixin(AttributeTrack.class)
public abstract class AttributeTrackMixin {
	@Inject(method = "bakeSampler", at = @At("RETURN"))
	private void hermes$tagSampler(EnvironmentAttribute attribute, Holder clock,
			Optional periodTicks, ClockManager clockManager,
			CallbackInfoReturnable<AttributeTrackSampler> cir) {
		AttributeTrackSampler sampler = cir.getReturnValue();
		if (sampler instanceof HermesTrackSamplerAccess access) {
			access.hermes$setVisual(isVisualAttribute(attribute));
		}
	}

	/**
	 * Visual attributes live under {@code visual/} in the registry. Plus
	 * {@code gameplay/sky_light_level}: its only consumer is
	 * the render lightmap (via {@code Level.updateSkyBrightness()}), and
	 * the sampler guard keeps the offset off the server thread. Every
	 * other gameplay/audio attribute (bees, monsters burning, patrols,
	 * slime spawns, fireflies) stays on real time.
	 */
	private static boolean isVisualAttribute(EnvironmentAttribute attribute) {
		if (attribute == EnvironmentAttributes.SKY_LIGHT_LEVEL) {
			return true;
		}
		Identifier id = BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getKey(attribute);
		return id != null && id.getPath().startsWith("visual/");
	}
}
