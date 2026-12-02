package com.ik4w4.hermes.mixin;

import com.ik4w4.hermes.HermesMod;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Screen tracking: {@code Gui.setScreen} is the single choke point every
 * screen change goes through, and {@code Minecraft.setScreenAndShow}
 * delegates to it. Hooking it covers every path (title, loading, pause,
 * inventory, death, disconnect), including the world-load clear that
 * bypasses {@code setScreenAndShow}.
 *
 * <p>The handler delegates to {@link HermesMod#onScreenChanged}; the
 * mixin is only the hook.
 *
 * <p>It runs at RETURN and passes the screen the Gui actually
 * holds, NOT the call's argument: {@code setScreen(null)} does not
 * always mean "no screen" — with a live world it can restore a
 * preserved chat screen, and with no world it substitutes the
 * title screen. Tracking the argument desynced Hermes' idea of
 * "a screen is open" from the truth in exactly those cases.
 */
@Mixin(Gui.class)
public abstract class GuiMixin {
	@Inject(method = "setScreen", at = @At("RETURN"))
	private void hermes$trackScreen(Screen screen, CallbackInfo ci) {
		HermesMod.onScreenChanged(((Gui) (Object) this).screen());
	}
}
