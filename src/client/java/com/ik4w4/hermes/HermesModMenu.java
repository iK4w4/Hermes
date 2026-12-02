package com.ik4w4.hermes;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * ModMenu entry point (optional dependency — this class is only ever loaded
 * when ModMenu is installed, because Fabric Loader only instantiates the
 * "modmenu" entrypoint when something asks for it. Without ModMenu the class
 * is never touched, so the mod runs fine with no ModMenu present).
 */
public class HermesModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return HermesConfigScreen::new;
	}
}
