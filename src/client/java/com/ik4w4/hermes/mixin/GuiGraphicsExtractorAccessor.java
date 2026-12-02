package com.ik4w4.hermes.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Read access to the extractor's GUI render state, so the wheel
 * can add its geometry element the way vanilla's own elements are
 * added. (GuiGraphicsExtractor exposes no getter in 26.3 —
 * verified against the client jar.)
 */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
	@Accessor("guiRenderState")
	GuiRenderState hermes$guiRenderState();
}
