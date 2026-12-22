package com.ik4w4.hermes;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * /hermes — opens the settings screen, and carries the two actions whose keys
 * ship unbound (freeze, resync) so they are reachable without visiting
 * Controls first. A mod-registered command, so it works in singleplayer and on
 * any server; it is never sent to a server.
 */
public final class HermesCommand {
	private HermesCommand() {
	}

	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			dispatcher.register(ClientCommands.literal("hermes")
					.executes(ctx -> openSettings(ctx.getSource()))
					.then(ClientCommands.literal("freeze")
							.executes(ctx -> toggleFreeze(ctx.getSource())))
					.then(ClientCommands.literal("resync")
							.executes(ctx -> resync(ctx.getSource()))));
		});
	}

	private static int toggleFreeze(FabricClientCommandSource source) {
		boolean nowFrozen = HermesMod.CLOCK.toggleFrozen();
		source.sendFeedback(Component.translatable(
				nowFrozen ? "hermes.command.frozen" : "hermes.command.flowing"));
		return 1;
	}

	private static int resync(FabricClientCommandSource source) {
		HermesMod.CLOCK.requestResync();
		source.sendFeedback(Component.translatable("hermes.command.resync"));
		return 1;
	}

	private static int openSettings(FabricClientCommandSource source) {
		Minecraft client = source.getClient();
		// The parent is whatever screen is up — EXCEPT the chat screen
		// the command was typed into: returning there on close would
		// resurrect a dead chat. From chat, closing settings goes
		// straight back to the game.
		net.minecraft.client.gui.screens.Screen parent = HermesMod.currentScreen;
		if (parent instanceof net.minecraft.client.gui.screens.ChatScreen) {
			parent = null;
		}
		// Opening a screen from inside a command callback is deferred by
		// the client to the end of the tick, so this is safe here.
		client.gui.setScreen(new HermesConfigScreen(parent)); // plain setter: setScreenAndShow forces a frame (flicker)
		return 1;
	}
}
